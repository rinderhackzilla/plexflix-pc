"""M0 Chromatic Velvet: measurement driver for the authorised Fire TV (AFTKRT).

Drives the debug-only ChromaticSpikeActivity through adb. It never clears app data, never starts
playback and touches no server. Results are appended as JSON lines, screenshots go to --out.

    python scripts/m0-chromatic-firetv.py perf|shots|blur|egl|gradients --out DIR [--reps 5]
    python scripts/m0-chromatic-firetv.py report --out DIR

Needs adb on PATH; gradients/shots analysis needs numpy and Pillow.
"""
import argparse
import io
import json
import os
import re
import statistics
import subprocess
import sys
import time
import zlib

PKG = "com.plexcinema.tv"
ACT = PKG + "/com.plexcinema.debug.chromatic.ChromaticSpikeActivity"
SERIAL = os.environ.get("M0_SERIAL", "192.168.250.104:5555")


def adb(*args, binary=False, timeout=600):
    r = subprocess.run(["adb", "-s", SERIAL, *args], capture_output=True, timeout=timeout)
    if r.returncode != 0:
        raise RuntimeError(f"adb {args[:3]} failed: {r.stderr.decode(errors='replace')[:300]}")
    return r.stdout if binary else r.stdout.decode("utf-8", "replace").replace("\r", "")


def sh(cmd, **kw):
    return adb("shell", cmd, **kw)


def start_cmd(cfg):
    parts = [f"am start -W -n {ACT}"]
    for k, v in cfg.items():
        if isinstance(v, bool):
            parts.append(f"--ez {k} {'true' if v else 'false'}")
        elif isinstance(v, int):
            parts.append(f"--ei {k} {v}")
        else:
            parts.append(f"--es {k} {v}")
    return " ".join(parts) + " >/dev/null"


def parse_gfx(text):
    out = {}
    for key, pat in {
        "frames": r"Total frames rendered: (\d+)",
        "janky": r"Janky frames: (\d+)",
        "p50": r"\n50th percentile: (\d+)ms",
        "p90": r"\n90th percentile: (\d+)ms",
        "p95": r"\n95th percentile: (\d+)ms",
        "p99": r"\n99th percentile: (\d+)ms",
        "missedVsync": r"Number Missed Vsync: (\d+)",
    }.items():
        m = re.search(pat, text)
        out[key] = int(m.group(1)) if m else None
    out["jankPct"] = round(100 * out["janky"] / out["frames"], 2) if out["frames"] else None
    m = re.search(r"(?<!GPU )HISTOGRAM: (.+)", text)
    pairs = [(int(a), int(b)) for a, b in re.findall(r"(\d+)ms=(\d+)", m.group(1))] if m else []
    n = sum(b for _, b in pairs)
    out["totalMean"] = round(sum(a * b for a, b in pairs) / n, 2) if n else None
    out["over16Pct"] = round(100 * sum(b for a, b in pairs if a > 16) / n, 1) if n else None
    out.update(parse_framestats(text))
    return out


def parse_framestats(text):
    """GPU time per frame of the last ~120 frames.

    The gfxinfo GPU histogram overflows (4950 ms) as soon as the GPU queue is saturated. Frames are
    processed in order, so the GPU time is bounded by GpuCompleted - max(SwapBuffers, previous
    GpuCompleted). Work started before SwapBuffers is not included: treat it as a lower bound below 60 fps load.
    """
    gpu, prev, cols = [], None, None
    for line in text.splitlines():
        if line.startswith("Flags,IntendedVsync"):
            cols = line.split(",")
            prev = None
        elif cols and re.match(r"\d+,\d+,", line):
            row = dict(zip(cols, line.split(",")))
            if row["Flags"] != "0":
                continue
            done, swap = int(row["GpuCompleted"]), int(row["SwapBuffers"])
            if not 0 < done < 2 ** 62:
                continue
            if prev is not None:
                gpu.append((done - max(swap, prev)) / 1e6)
            prev = done
        elif line.startswith("---PROFILEDATA"):
            cols = None
    gpu = sorted(g for g in gpu if g > 0)
    if not gpu:
        return {"gpuFrames": 0, "gpuMs50": None, "gpuMs95": None}
    return {"gpuFrames": len(gpu), "gpuMs50": round(gpu[len(gpu) // 2], 1), "gpuMs95": round(gpu[int(len(gpu) * 0.95)], 1)}


def parse_mem(text):
    out = {}
    for key, pat in {
        "pssKb": r"TOTAL(?: PSS)?:\s+(\d+)",
        "graphicsKb": r"Graphics:\s+(\d+)",
        "nativeKb": r"Native Heap:\s+(\d+)",
        "javaKb": r"Java Heap:\s+(\d+)",
        "eglKb": r"EGL mtrack\s+(\d+)",
        "glKb": r"GL mtrack\s+(\d+)",
    }.items():
        m = re.search(pat, text)
        out[key] = int(m.group(1)) if m else None
    return out


def window_script(seconds):
    """Resets gfxinfo, waits, then dumps frames, CPU jiffies, memory and temperature."""
    return (
        f"P=$(pidof {PKG}); dumpsys gfxinfo {PKG} reset >/dev/null; "
        f"echo CPU0 $(cut -d' ' -f14,15 /proc/$P/stat) $(cut -d' ' -f1 /proc/uptime); sleep {seconds}; "
        f"echo CPU1 $(cut -d' ' -f14,15 /proc/$P/stat) $(cut -d' ' -f1 /proc/uptime); "
        f"dumpsys gfxinfo {PKG} framestats; echo ==MEM; dumpsys meminfo {PKG}; echo ==TH; dumpsys thermalservice"
    )


def parse_window(text):
    gfx, rest = text.split("==MEM")
    mem, thermal = rest.split("==TH")
    c0 = [float(x) for x in re.search(r"CPU0 (\d+) (\d+) ([\d.]+)", gfx).groups()]
    c1 = [float(x) for x in re.search(r"CPU1 (\d+) (\d+) ([\d.]+)", gfx).groups()]
    res = parse_gfx(gfx)
    wall = c1[2] - c0[2]
    res["seconds"] = round(wall, 2)
    res["fps"] = round((res["frames"] or 0) / wall, 1)
    res["cpuPctOneCore"] = round((c1[0] + c1[1] - c0[0] - c0[1]) / wall, 1)  # 100 jiffies/s
    res.update(parse_mem(mem))
    t = re.findall(r"mValue=([\d.]+), mType=\d+, mName=(CPU|GPU)", thermal)
    res["tempC"] = {n: float(v) for v, n in t}
    return res


def logs(kind=None):
    text = adb("logcat", "-d", "-v", "raw", "-s", "M0Spike:I")
    out = []
    for line in text.splitlines():
        m = re.match(r"M0_(\w+) ?(\{.*\})?", line)
        if m and (kind is None or m.group(1) == kind):
            out.append((m.group(1), json.loads(m.group(2)) if m.group(2) else None))
    return out


def wait_done(timeout):
    end = time.time() + timeout
    while time.time() < end:
        if logs("DONE"):
            return
        time.sleep(1)
    raise TimeoutError("M0_DONE not seen")


def fresh(cfg, settle):
    sh(f"am force-stop {PKG}; sleep 1")
    adb("logcat", "-c")
    sh(start_cmd(cfg) + f"; sleep {settle}")


def save(args, name, rec):
    with open(os.path.join(args.out, name + ".jsonl"), "a", encoding="utf-8") as f:
        f.write(json.dumps(rec) + "\n")
    print(name, json.dumps(rec)[:400], flush=True)


def screencap(path):
    data = adb("exec-out", "screencap", "-p", binary=True)
    with open(path, "wb") as f:
        f.write(data)
    return data


def baseline(args):
    """M0.1: today's production Home. The operator must already have Home open; only D-pad UP, DOWN,
    LEFT and RIGHT/BACK are sent, never CENTER, so nothing is opened, played or requested."""
    if PKG not in sh("dumpsys window | grep mCurrentFocus"):
        sys.exit("Plexflix is not in the foreground")
    # One "input" process with several keys keeps the key cadence independent of adb latency.
    down = "input keyevent " + " ".join(["DPAD_DOWN"] * 5) + "; sleep 1; "
    up = "input keyevent " + " ".join(["DPAD_UP"] * 5) + "; sleep 1; "
    actions = {
        "home-idle": "sleep 10",
        "home-scroll": (down + up) * 3 + "true",
        "sidebar-open-live8": "input keyevent DPAD_DOWN; sleep 2; input keyevent DPAD_LEFT; sleep 10; input keyevent DPAD_RIGHT; sleep 2; "
                              "input keyevent DPAD_UP; sleep 1",
    }
    for rep in range(args.reps):
        for label, action in actions.items():
            script = window_script(0).replace("sleep 0;", action + ";")
            save(args, "baseline", {"rep": rep, "label": label, **parse_window(sh(script))})
            time.sleep(2)


def m4(args):
    """M4: production Home with the Chromatic Environment. Same rules as baseline: the operator has
    Home open with the hero focused; only D-pad keys, never CENTER. Also collects the resolver timings
    (needs `setprop log.tag.ChromaticEnv DEBUG`)."""
    if PKG not in sh("dumpsys window | grep mCurrentFocus"):
        sys.exit("Plexflix is not in the foreground")
    down = "input keyevent " + " ".join(["DPAD_DOWN"] * 5) + "; sleep 1; "
    up = "input keyevent " + " ".join(["DPAD_UP"] * 5) + "; sleep 1; "
    actions = {
        "home-idle": "sleep 10",
        "home-scroll": (down + up) * 3 + "true",
        "slide-change": "input keyevent DPAD_RIGHT; sleep 2; " * 5 + "true",
        "slide-fast10": "input keyevent " + " ".join(["DPAD_RIGHT"] * 10) + "; sleep 3",
        "sidebar-open-live8": "input keyevent DPAD_DOWN; sleep 2; input keyevent DPAD_LEFT; sleep 10; input keyevent DPAD_RIGHT; sleep 2; "
                              "input keyevent DPAD_UP; sleep 1",
    }
    adb("logcat", "-c")
    for rep in range(args.reps):
        for label, action in actions.items():
            script = window_script(0).replace("sleep 0;", action + ";")
            save(args, "m4", {"rep": rep, "label": label, "variant": getattr(args, "variant", ""), **parse_window(sh(script))})
            time.sleep(2)
        screencap(os.path.join(args.out, f"m4-after-fast10-rep{rep}.png"))
    for line in adb("logcat", "-d", "-v", "raw", "-s", "ChromaticEnv:D").splitlines():
        m = re.search(r"load=(\d+)ms sample\+palette=(\d+)ms", line)
        if m:
            save(args, "m4-resolve", {"loadMs": int(m.group(1)), "sampleMs": int(m.group(2)), "line": line.strip()})


MAIN = PKG + "/com.plexcinema.MainActivity"


def gpu_cache(text):
    """HWUI GPU cache summary from `dumpsys gfxinfo` (Skia pipeline): total, purgeable, image textures
    and scratch render targets."""
    out = {}
    unit = {"bytes": 1 / 2 ** 20, "KB": 1 / 1024, "MB": 1}
    m = re.search(r"Total GPU memory usage:\s*\d+ bytes, ([\d.]+) MB \(([\d.]+) (bytes|KB|MB) is purgeable\)", text)
    if m:
        out["gpuCacheMB"] = float(m.group(1))
        out["gpuPurgeableMB"] = round(float(m.group(2)) * unit[m.group(3)], 1)
    for key, pat in {"image": r"Image:\s*Texture: ([\d.]+) (bytes|KB|MB) \((\d+) entr",
                     "rendertarget": r"Scratch:[\s\S]*?RenderTarget: ([\d.]+) (bytes|KB|MB) \((\d+) entr"}.items():
        m = re.search(pat, text)
        if m:
            out[key + "MB"] = round(float(m.group(1)) * unit[m.group(2)], 1)
            out[key + "Entries"] = int(m.group(3))
    return out


def snapshot(args, label, t0):
    text = sh(f"dumpsys meminfo {PKG}; echo ==GFX; dumpsys gfxinfo {PKG}")
    mem, gfx = text.split("==GFX")
    rec = {"variant": args.variant, "label": label, "t": round(time.time() - t0, 1), **parse_mem(mem), **gpu_cache(gfx)}
    save(args, "spike-mem", rec)
    with open(os.path.join(args.out, "spike-gfxinfo.txt"), "a", encoding="utf-8") as f:
        f.write(f"\n===== {label} t={rec['t']}\n" + gfx[gfx.find("GPU"):][:6000])


def fresh_home(args):
    """Cold start into Home. The profile picker focuses the last used profile (Rinderhack); the screenshot
    before CENTER is kept as evidence. Aborts if Home is not reached."""
    sh(f"am force-stop {PKG}; sleep 1")
    adb("logcat", "-c")
    sh(f"am start -W -n {MAIN} >/dev/null; sleep 12")
    screencap(os.path.join(args.out, "spike-profile.png"))
    sh("input keyevent DPAD_CENTER; sleep 15")
    screencap(os.path.join(args.out, "spike-home-start.png"))
    mode = adb("logcat", "-d", "-v", "raw", "-s", "ChromaticEnv:I")
    m = re.search(r"stage mode=(\w+) hardwareScenes=(\w+)", mode)
    if not m:
        sys.exit("stage mode log missing (wrong build?)")
    print("mode", m.group(0), flush=True)
    return m.group(0)


def raw_cap(cmd=""):
    """Raw RGBA screencap (faster than PNG). [cmd] runs on the device right before the capture."""
    data = adb("exec-out", (cmd + "; " if cmd else "") + "screencap", binary=True)
    w, h = int.from_bytes(data[0:4], "little"), int.from_bytes(data[4:8], "little")
    off = len(data) - w * h * 4
    return w, h, data[off:]


def spike(args):
    """M4 performance spike, one variant (selected beforehand with setprop debug.plexflix.stage/hwscene):
    memory timeline from a cold start, transition captures for the artefact check, then the m4 cases."""
    from PIL import Image
    t0 = time.time()
    args.mode = fresh_home(args)
    th = time.time()  # Home shown (fresh_home waited 15 s after the profile)
    for at in (5, 25, 65):
        time.sleep(max(0, at - (time.time() - th)))
        snapshot(args, f"home+{at}s", t0)
    w, h, px = raw_cap()
    Image.frombytes("RGBA", (w, h), px).save(os.path.join(args.out, "spike-rest-slide0.png"))
    # Transitions: rest before, one capture at a varying delay after RIGHT, rest after. `input` needs about
    # 0.5 s to start, so the capture runs concurrently and the delays sweep across the 500 ms transition.
    for i, d in enumerate([0.5, 0.6, 0.7, 0.8, 0.9, 1.0, 1.1, 0.55, 0.65, 0.75, 0.85, 0.95]):
        caps = [raw_cap(), raw_cap(f"(sleep {d}; screencap) & input keyevent DPAD_RIGHT; wait; true #")]
        time.sleep(1.5)
        caps.append(raw_cap())
        for name, (w, h, px) in zip(("from", "mid", "to"), caps):
            Image.frombytes("RGBA", (w, h), px).convert("RGB").save(os.path.join(args.out, f"spike-xfade{i}-{name}.png"))
        time.sleep(1)
    snapshot(args, "after-8-changes", t0)
    sh("input keyevent " + " ".join(["DPAD_RIGHT"] * 10) + "; sleep 1")
    snapshot(args, "after-fast10+1s", t0)
    tf = time.time()
    for idle in (35, 95, 185):  # rotation keeps running (7 s) while idle on Home
        time.sleep(max(0, idle - (time.time() - tf)))
        snapshot(args, f"idle+{idle}s", t0)
    m4(args)
    snapshot(args, "after-m4-cases", t0)


# (mode, animation, room). "flat" isolates the stage cost, "live" and "baked" add the room layer.
PERF = [("env", "scroll", r) for r in ("flat", "live", "baked")]
PERF += [(m, a, "baked") for a in ("scroll", "scale", "xfade") for m in ("plain", "scrim", "dstin", "premask")]
PERF += [(m, "scroll", r) for r in ("flat", "live") for m in ("plain", "dstin", "premask")]
PERF += [("dstin", "xfade", "flat"), ("dstin", "xfade", "live"), ("dstin", "idle", "live")]
PERF += [("env", "scroll", "layer"), ("dstin", "scroll", "layer"), ("env", "scroll", "bakedx")]
PERF += [("dstin", "xfade", "bakedx"), ("premask", "xfade", "bakedx")]


def perf(args):
    """M0.2 frame cost. Modes are interleaved per repetition to spread thermal drift."""
    for rep in range(args.reps):
        for mode, anim, room in PERF:
            if args.only and f"{mode}-{anim}-{room}" not in args.only.split(","):
                continue
            fresh({"scene": "stage", "mode": mode, "anim": anim, "room": room, "stageDp": args.stage}, 4)
            res = parse_window(sh(window_script(args.seconds)))
            save(args, "perf", {"rep": rep, "mode": mode, "anim": anim, "room": room, "stageDp": args.stage, **res})


def shots(args):
    """M0.2 seams and scaling, deterministic still frames."""
    for art in ("white", "detail"):
        for mode in ("env", "scrim", "dstin", "premask"):
            for offset, scale in ((0, "1.0"), (333, "1.0"), (0, "1.04")):
                if mode == "env" and (art == "detail" or scale != "1.0"):
                    continue
                fresh({"scene": "stage", "mode": mode, "art": art, "offset": offset, "scale": scale}, 4)
                screencap(os.path.join(args.out, f"stage-{art}-{mode}-o{offset}-s{scale}.png"))


def gradients(args):
    """M0.3: still frames of each gradient variant plus a PixelCopy checksum."""
    for pal in ("DISCOVER", "MEDIATHEKEN", "SINTEL"):
        for veil in (False, True):
            for mode in ("compose", "native", "nativeoff", "bakeddither", "bakedflat"):
                for rep in range(args.reps):
                    fresh({"scene": "gradient", "mode": mode, "palette": pal, "veil": veil, "pixelCopy": True}, 7)
                    name = f"grad-{pal}-{'veil' if veil else 'plain'}-{mode}-r{rep}.png"
                    data = screencap(os.path.join(args.out, name))
                    from PIL import Image
                    img = Image.open(io.BytesIO(data)).convert("RGB")
                    pc = logs("PIXELCOPY")
                    crc = zlib.crc32(img.tobytes())
                    save(args, "gradcrc", {"file": name, "size": img.size, "screencapCrc": crc,
                                           "pixelCopy": pc[0][1] if pc else None,
                                           "identical": bool(pc) and pc[0][1]["crc"] == crc})


def blur_run(args, label, cfg, settle, rep):
    fresh({"scene": "blur", **cfg}, settle)
    wait_done(240)
    ev = logs()
    save(args, "blur", {"label": label, "rep": rep, "cfg": cfg,
                        "first": [d for k, d in ev if k == "FIRSTFRAME"],
                        "decision": [d for k, d in ev if k == "DECISION"],
                        "visible": [d for k, d in ev if k == "VISIBLE"],
                        "held": [d for k, d in ev if k == "HELD"],
                        "open": next((d for k, d in ev if k == "OPEN_STATE"), None),
                        "final": next((d for k, d in ev if k == "FINAL"), None)})


def blur(args):
    """M0.4 / M0.5. A long deadline is used wherever the raw first-frame time is of interest."""
    still = {"radius": "14", "live": False, "deadlineMs": 3000, "cycles": 5}
    cases = {
        "still14": still,
        "still14-prewarm": {**still, "prewarm": True},
        "still14-alpha0": {**still, "hiddenAlpha": "0.0"},
        "still14-flatroom": {**still, "room": "flat"},
        "still14-premount": {**still, "premount": True},
        "live8-today": {**still, "radius": "8", "live": True},
        "still14-50ms": {**still, "deadlineMs": 50},
        "fault-glerror": {**still, "deadlineMs": 50, "fault": "glerror", "cycles": 3},
        "fault-slow": {**still, "deadlineMs": 50, "fault": "slow", "cycles": 3},
        "fault-unavailable": {**still, "deadlineMs": 50, "fault": "unavailable", "cycles": 3},
        # Moving background, panel stays open 10 s: counts captures and frames at rest.
        "rest-still14": {**still, "cycles": 1, "holdMs": 10000, "rotate": True},
        "rest-live8": {**still, "radius": "8", "live": True, "cycles": 1, "holdMs": 10000, "rotate": True},
    }
    for rep in range(args.reps):
        for label, cfg in cases.items():
            if args.only and label not in args.only.split(","):
                continue
            blur_run(args, label, cfg, 4, rep)


def blur50(args):
    """50 open/close cycles in one process, memory before, after and after 10 s of rest."""
    for rep in range(args.reps):
        for label, extra in (("still14", {"radius": "14", "live": False}), ("live8", {"radius": "8", "live": True})):
            cfg = {"scene": "blur", "cycles": 50, "holdMs": 500, "deadlineMs": 3000, **extra}
            sh(f"am force-stop {PKG}; sleep 1")
            adb("logcat", "-c")
            sh(start_cmd(cfg) + "; sleep 1")
            before = parse_mem(sh(f"dumpsys meminfo {PKG}"))
            wait_done(180)
            after = parse_mem(sh(f"dumpsys meminfo {PKG}"))
            time.sleep(10)
            rest = parse_mem(sh(f"dumpsys meminfo {PKG}"))
            ev = logs()
            first = [d["ms"] for k, d in ev if k == "FIRSTFRAME"]
            save(args, "blur50", {"label": label, "rep": rep, "before": before, "after": after, "rest": rest,
                                  "first": first, "final": next(d for k, d in ev if k == "FINAL")})


def blurperf(args):
    """Frame cost, CPU and memory with an open panel over still or moving content."""
    cases = {"closed": None, "still14": {"radius": "14", "live": False}, "live8": {"radius": "8", "live": True},
             "tinted": {"fault": "unavailable"}}
    for rep in range(args.reps):
        for rotate in (True, False):
            for label, extra in cases.items():
                cfg = {"scene": "blur", "rotate": rotate, "anim": "stayopen", "holdMs": 1500, "deadlineMs": 3000,
                       "cycles": 0 if extra is None else 1, **(extra or {})}
                fresh(cfg, 7)
                res = parse_window(sh(window_script(args.seconds)))
                save(args, "blurperf", {"rep": rep, "label": label, "moving": rotate, **res})


def egl(args):
    """Raw EGL/shader initialisation. Index 0 is the first context of a new process."""
    for rep in range(args.reps):
        for cache in (False, True):
            for bg in (False, True):
                fresh({"scene": "egl", "cycles": 5, "binaryCache": cache, "background": bg}, 4)
                wait_done(60)
                save(args, "egl", {"rep": rep, "cache": cache, "background": bg,
                                   "runs": [d for _, d in logs("EGL")]})


def readiness(args):
    """Follow-up to M0: on-demand blur prototype, plan-B crossfade and the measurements left open."""
    od = {"scene": "ondemand", "radius": "14", "deadlineMs": 180, "cycles": 5, "holdMs": 1200}
    for rep in range(args.reps):
        for label, cfg in (("ondemand", od), ("ondemand-glerror", {**od, "fault": "glerror", "cycles": 3})):
            fresh(cfg, 4)
            wait_done(120)
            ev = logs()
            save(args, "ondemand", {"label": label, "rep": rep, "first": [d for k, d in ev if k == "FIRSTFRAME"],
                                    "decision": [d for k, d in ev if k == "DECISION"],
                                    "held": [d for k, d in ev if k == "HELD"],
                                    "final": next((d for k, d in ev if k == "FINAL"), None)})
        # Standing cost of a hidden, mounted BlurView while content moves.
        for label, cfg in (("closed", {"scene": "blur", "cycles": 0}),
                           ("premounted", {"scene": "blur", "cycles": 0, "premount": True})):
            fresh({**cfg, "rotate": True, "room": "baked"}, 9)
            save(args, "premount", {"rep": rep, "label": label, **parse_window(sh(window_script(args.seconds)))})
        for stage in (430, 480):
            for scene, mode, anim in (("stage", "dstin", "scroll"), ("stage", "dstin", "xfade"),
                                      ("premaskx", "over", "xfade"), ("premaskx", "plus", "xfade")):
                fresh({"scene": scene, "mode": mode, "anim": anim, "room": "baked", "stageDp": stage}, 4)
                bake = [d["ms"] for _, d in logs("BAKE")]
                save(args, "stage480", {"rep": rep, "stageDp": stage, "scene": scene, "mode": mode, "anim": anim,
                                        "bakeMs": bake, **parse_window(sh(window_script(args.seconds)))})
    # One still frame each: coverage at t = 0.5 and capture contamination.
    for mode in ("single", "over", "plus"):
        fresh({"scene": "premaskx", "mode": mode, "art": "white", "room": "flat", "mix": "0.5"}, 4)
        screencap(os.path.join(args.out, f"premaskx-{mode}.png"))
    for exclude in (True, False):
        fresh({**od, "cycles": 1, "anim": "stayopen", "deadlineMs": 3000, "tint": "0.0", "contamination": True,
               "exclude": exclude}, 6)
        screencap(os.path.join(args.out, f"ondemand-exclude-{str(exclude).lower()}.png"))


def med(values):
    v = [x for x in values if x is not None]
    if not v:
        return "n/a"
    return f"{statistics.median(v):g} [{min(v):g}-{max(v):g}]"


def report(args):
    def load(name):
        p = os.path.join(args.out, name + ".jsonl")
        return [json.loads(x) for x in open(p, encoding="utf-8")] if os.path.exists(p) else []

    def table(rows, keyf, cols):
        groups = {}
        for r in rows:
            groups.setdefault(keyf(r), []).append(r)
        print("| Fall | n | " + " | ".join(cols) + " |\n|" + "---|" * (len(cols) + 2))
        for k, g in groups.items():
            print(f"| {k} | {len(g)} | " + " | ".join(med([r.get(c) for r in g]) for c in cols) + " |")
        print()

    cols = ["fps", "p50", "p95", "p99", "jankPct", "missedVsync", "gpuMs50", "gpuMs95", "cpuPctOneCore",
            "pssKb", "graphicsKb"]
    table(load("perf"), lambda r: f"{r['anim']}/{r['room']}/{r['mode']}", cols)
    table(load("blurperf"), lambda r: f"{'moving' if r['moving'] else 'rest'}/{r['label']}", cols)
    table(load("baseline"), lambda r: r["label"], cols)
    groups = {}
    for r in load("blur"):
        groups.setdefault(r["label"], []).append(r)
    for k, g in groups.items():
        cold = [r["first"][0]["ms"] for r in g if r["first"]]
        warm = [f["ms"] for r in g for f in r["first"][1:]]
        pipe = [r["first"][0]["pipelineMs"] for r in g if r["first"]]
        modes = sorted({d["mode"] + ":" + d["reason"] for r in g for d in r["decision"]})
        held = sorted({f"{h['mode']}/late={h['ignoredLate']}" for r in g for h in r["held"]})
        rend = [r["final"]["blur"]["renderedFrames"] for r in g]
        print(f"- {k}: n={len(g)} cold={med(cold)} warm={med(warm)} pipelineCold={med(pipe)} "
              f"rendered={med(rend)} decisions={modes} held={held}")
    print()
    for r in load("egl"):
        runs = r["runs"]
        print(f"- egl cache={r['cache']} bg={r['background']} first={runs[0]['prepareMs']} "
              f"next={med([x['prepareMs'] for x in runs[1:]])} ok={all(x['ok'] for x in runs)}")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["baseline", "m4", "spike", "readiness", "perf", "shots", "gradients", "blur", "blur50", "blurperf", "egl", "report"])
    ap.add_argument("--out", required=True)
    ap.add_argument("--reps", type=int, default=5)
    ap.add_argument("--seconds", type=int, default=10)
    ap.add_argument("--stage", type=int, default=430)
    ap.add_argument("--only")
    ap.add_argument("--variant", default="")
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    if a.cmd != "report" and "AFTKRT" not in adb("shell", "getprop ro.product.model"):
        sys.exit("Refusing to run: target is not the authorised AFTKRT")
    globals()[a.cmd](a)
