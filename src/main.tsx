import { invoke } from "@tauri-apps/api/core";
import QRCode from "qrcode";
import { useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import "./style.css";

type Profile = { uuid: string; title: string; protected: boolean };
type Server = { id: string; name: string };
type Library = { id: string; title: string; kind: string };
type Snapshot = {
  signedIn: boolean;
  profiles: Profile[];
  activeProfile: string | null;
  servers: Server[];
  activeServer: string | null;
  libraries: Library[];
};
type Attempt = { id: string; shortCode: string | null; qrUrl: string | null; expiresIn: number };

function Plexflix() {
  const [session, setSession] = useState<Snapshot | null>(null);
  const [attempt, setAttempt] = useState<Attempt | null>(null);
  const [qr, setQr] = useState<string>();
  const [deadline, setDeadline] = useState(0);
  const [remaining, setRemaining] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [profile, setProfile] = useState<Profile>();
  const [pin, setPin] = useState("");

  useEffect(() => {
    void invoke<Snapshot>("snapshot").then(async (initial) => {
      setSession(initial);
      if (initial.signedIn) {
        try {
          setSession(await invoke<Snapshot>("refresh_session"));
        } catch (failure) {
          setSession(await invoke<Snapshot>("snapshot"));
          throw failure;
        }
      }
    }).catch((failure) => setError(String(failure)));
  }, []);

  useEffect(() => {
    if (!attempt) return;
    let active = true;
    let next: ReturnType<typeof setTimeout>;
    setQr(undefined);
    if (attempt.qrUrl) {
      void QRCode.toDataURL(attempt.qrUrl, { width: 224, margin: 3 }).then((image) => {
        if (active) setQr(image);
      }).catch(() => { if (active) setError("Use the code at plex.tv/link to finish signing in."); });
    }
    async function poll() {
      try {
        const result = await invoke<Snapshot | null>("poll_sign_in", { id: attempt?.id });
        if (!active) return;
        if (result) {
          setSession(result);
          setAttempt(null);
          setError("");
        } else {
          next = setTimeout(() => void poll(), 3000);
        }
      } catch (failure) {
        if (!active) return;
        setError(String(failure));
        setAttempt(null);
        void invoke<Snapshot>("snapshot").then(setSession).catch(() => {});
      }
    }
    next = setTimeout(() => void poll(), 2500);
    const timer = setInterval(() => setRemaining(Math.max(0, Math.ceil((deadline - Date.now()) / 1000))), 1000);
    return () => { active = false; clearTimeout(next); clearInterval(timer); };
  }, [attempt, deadline]);

  async function perform(action: () => Promise<void>) {
    setBusy(true);
    setError("");
    try { await action(); } catch (failure) { setError(String(failure)); }
    finally { setBusy(false); }
  }

  function signIn(method: "qr" | "browser") {
    setAttempt(null);
    void perform(async () => {
      const next = await invoke<Attempt>("begin_sign_in", { method });
      setRemaining(next.expiresIn);
      setDeadline(Date.now() + next.expiresIn * 1000);
      setAttempt(next);
    });
  }

  function sessionAction(command: string, args?: Record<string, unknown>) {
    void perform(async () => {
      try {
        setSession(await invoke<Snapshot>(command, args));
        setProfile(undefined);
      } catch (failure) {
        setSession(await invoke<Snapshot>("snapshot"));
        throw failure;
      } finally {
        setPin("");
      }
    });
  }

  return (
    <>
      <header>
        <strong className="brand">Plex<span>flix</span></strong>
        {session?.signedIn && <button className="quiet" disabled={busy} onClick={() => sessionAction("sign_out")}>Disconnect Plex</button>}
      </header>
      <main>
        {error && <p className="notice" role="alert">{error}</p>}
        {!session && <p role="status">Opening Plexflix…</p>}
        {session && !session.signedIn && <section className="card">
          <h1>Connect to Plex</h1>
          <p>Sign in to choose a profile and open your Plex libraries.</p>
          <div className="actions">
            <button disabled={busy} onClick={() => signIn("browser")}>Open Plex link page</button>
            <button className="quiet" disabled={busy} onClick={() => signIn("qr")}>Scan QR code</button>
          </div>
          {attempt && <div className="attempt">
            {attempt.shortCode ? <>
              {qr && <img width="224" height="224" src={qr} alt="Scan to open the Plex account link" />}
              <p>{attempt.qrUrl ? "Scan the QR code or enter " : "Enter "}<strong>{attempt.shortCode}</strong> at plex.tv/link.</p>
            </> : <p>Complete sign-in in your browser.</p>}
            <p>Expires in {Math.floor(remaining / 60)}:{String(remaining % 60).padStart(2, "0")}</p>
            <button className="quiet" disabled={busy} onClick={() => {
              const id = attempt.id;
              setAttempt(null);
              void perform(async () => {
                await invoke("cancel_sign_in", { id });
                setSession(await invoke<Snapshot>("snapshot"));
              });
            }}>Cancel</button>
          </div>}
        </section>}
        {session?.signedIn && <section className="card" aria-busy={busy}>
          <div className="heading">
            <h1>{session.activeProfile ? "Your libraries" : "Choose a profile"}</h1>
            {session.activeProfile && <button className="quiet" disabled={busy} onClick={() => sessionAction("sign_out_profile")}>Switch profile</button>}
          </div>
          {!session.activeProfile && <div className="actions">
            {session.profiles.map((item) => <button key={item.uuid} disabled={busy} onClick={() => {
              setPin("");
              if (item.protected) setProfile(item);
              else sessionAction("switch_profile", { id: item.uuid, pin: "" });
            }}>{item.title}</button>)}
            {session.profiles.length === 0 && <button disabled={busy} onClick={() => sessionAction("refresh_session")}>Load Plex profiles</button>}
          </div>}
          {!session.activeProfile && profile && <form onSubmit={(event) => {
            event.preventDefault();
            sessionAction("switch_profile", { id: profile.uuid, pin });
          }}>
            <label htmlFor="pin">Plex Home PIN for {profile.title}</label>
            <input id="pin" inputMode="numeric" autoComplete="off" type="password" maxLength={4}
              pattern="[0-9]{4}" required value={pin} onChange={(event) => setPin(event.target.value)} />
            <button disabled={busy}>Unlock</button>
          </form>}
          {session.activeProfile && session.servers.length === 0 && <p>No Plex servers are available to this profile.</p>}
          {session.activeProfile && session.servers.length > 0 && <>
            <label htmlFor="server">Plex server</label>
            <select id="server" disabled={busy} value={session.activeServer ?? ""} onChange={(event) => sessionAction("select_server", { id: event.target.value })}>
              <option value="" disabled>Choose a server</option>
              {session.servers.map((server) => <option key={server.id} value={server.id}>{server.name}</option>)}
            </select>
            {session.activeServer && (session.libraries.length > 0
              ? <ul className="libraries">{session.libraries.map((library) => <li key={library.id}>{library.title} <small>{library.kind}</small></li>)}</ul>
              : <p>This server has no visible libraries.</p>)}
          </>}
        </section>}
      </main>
    </>
  );
}

createRoot(document.getElementById("root")!).render(<Plexflix />);
