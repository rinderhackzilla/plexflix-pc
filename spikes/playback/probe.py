"""Isolated Windows libmpv smoke probe. Uses synthetic media and owns a hidden HWND."""

import argparse
import ctypes as c
from ctypes import wintypes as w
import json
from pathlib import Path
import time


def bind(dll, name, result, *args):
    func = getattr(dll, name)
    func.restype = result
    func.argtypes = args
    return func


class Event(c.Structure):
    _fields_ = [("event_id", c.c_int), ("error", c.c_int), ("userdata", c.c_uint64), ("data", c.c_void_p)]


def probe(dll_path, media, subtitle, audio_device, passthrough, embedded_subtitle=None):
    dll = c.CDLL(str(dll_path.resolve()))
    user32 = c.WinDLL("user32", use_last_error=True)
    create_window = bind(user32, "CreateWindowExW", w.HWND, w.DWORD, w.LPCWSTR, w.LPCWSTR, w.DWORD,
                         c.c_int, c.c_int, c.c_int, c.c_int, w.HWND, w.HMENU, w.HINSTANCE, c.c_void_p)
    destroy_window = bind(user32, "DestroyWindow", w.BOOL, w.HWND)
    peek = bind(user32, "PeekMessageW", w.BOOL, c.POINTER(w.MSG), w.HWND, w.UINT, w.UINT, w.UINT)
    dispatch = bind(user32, "DispatchMessageW", w.LPARAM, c.POINTER(w.MSG))
    hwnd = create_window(0, "STATIC", "Plexflix libmpv probe", 0x80000000, 0, 0, 800, 450,
                         None, None, None, None)
    if not hwnd:
        raise c.WinError(c.get_last_error())

    create = bind(dll, "mpv_create", c.c_void_p)
    destroy = bind(dll, "mpv_terminate_destroy", None, c.c_void_p)
    initialize = bind(dll, "mpv_initialize", c.c_int, c.c_void_p)
    option = bind(dll, "mpv_set_option_string", c.c_int, c.c_void_p, c.c_char_p, c.c_char_p)
    command = bind(dll, "mpv_command", c.c_int, c.c_void_p, c.POINTER(c.c_char_p))
    wait_event = bind(dll, "mpv_wait_event", c.POINTER(Event), c.c_void_p, c.c_double)
    get = bind(dll, "mpv_get_property_string", c.c_void_p, c.c_void_p, c.c_char_p)
    free = bind(dll, "mpv_free", None, c.c_void_p)
    api_version = bind(dll, "mpv_client_api_version", c.c_ulong)

    handle = create()
    if not handle:
        destroy_window(hwnd)
        raise RuntimeError("mpv_create failed")

    def checked(result, operation):
        if result < 0:
            raise RuntimeError(f"{operation}: mpv error {result}")

    def run(*values):
        args = (c.c_char_p * (len(values) + 1))(*(value.encode() for value in values), None)
        checked(command(handle, args), values[0])

    def prop(name):
        result = get(handle, name.encode())
        if not result:
            return None
        try:
            return c.string_at(result).decode("utf-8", errors="replace")
        finally:
            free(result)

    try:
        settings = {"config": "no", "load-scripts": "no", "wid": str(hwnd), "vo": "gpu",
                    "gpu-api": "d3d11", "hwdec": "d3d11va",
                    "ao": "wasapi" if audio_device else "null", "keep-open": "yes"}
        if audio_device:
            settings["audio-device"] = audio_device
        if passthrough:
            settings["audio-spdif"] = passthrough
            settings["audio-exclusive"] = "yes"
        for name, value in settings.items():
            checked(option(handle, name.encode(), value.encode()), name)
        checked(initialize(handle), "initialize")
        source = str(media.resolve()) if isinstance(media, Path) else media
        run("loadfile", source)
        loaded = False
        deadline = time.monotonic() + 15
        msg = w.MSG()
        while time.monotonic() < deadline:
            while peek(c.byref(msg), None, 0, 0, 1):
                dispatch(c.byref(msg))
            event = wait_event(handle, 0.02).contents
            if event.event_id == 8:  # MPV_EVENT_FILE_LOADED
                loaded = True
                if subtitle:
                    run("sub-add", str(subtitle.resolve()), "select")
                elif embedded_subtitle:
                    run("set", "sid", embedded_subtitle)
            position = prop("time-pos") if loaded else None
            if position and float(position) >= 1.5:
                break
        else:
            raise RuntimeError("Did not observe decoded playback within 15 seconds")
        results = {name: prop(name) for name in (
            "mpv-version", "video-codec", "audio-codec-name", "hwdec-current", "current-ao",
            "audio-params/format", "audio-out-params/format", "audio-out-params/channels",
            "sub-text", "sid", "video-params/pixelformat", "video-params/primaries",
            "video-params/gamma", "frame-drop-count", "avsync",
        )}
        results["client_api"] = api_version()
        run("seek", "3", "absolute+exact")
        deadline = time.monotonic() + 5
        while time.monotonic() < deadline:
            while peek(c.byref(msg), None, 0, 0, 1):
                dispatch(c.byref(msg))
            wait_event(handle, 0.02)
            if float(prop("time-pos") or 0) >= 3:
                results["seek"] = "passed"
                break
        else:
            raise RuntimeError("Did not observe playback at the seek target")
        run("stop")
        return results
    finally:
        destroy(handle)
        destroy_window(hwnd)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dll", type=Path)
    parser.add_argument("media", type=Path)
    parser.add_argument("--subtitle", type=Path)
    parser.add_argument("--embedded-subtitle")
    parser.add_argument("--audio-device")
    parser.add_argument("--passthrough")
    args = parser.parse_args()
    if args.passthrough and not args.audio_device:
        parser.error("--passthrough requires an explicitly selected audio device")
    print(json.dumps(probe(args.dll, args.media, args.subtitle, args.audio_device, args.passthrough,
                           args.embedded_subtitle), indent=2))
