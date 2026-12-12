import QRCode from "qrcode";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { createRoot } from "react-dom/client";
import { type Attempt, type Failure, type Profile, type Snapshot, asFailure, call } from "./api";
import { I18n, type Language, describe, initialLanguage, translator, useI18n } from "./i18n";
import { LoadingScreen, Wordmark } from "./brand";
import { Shell } from "./shell";
import { applyTheme, storedTheme } from "./theme";
import "./style.css";

/** Errors after which the session itself must be read again. */
const SESSION_CODES = new Set(["expired", "signedOut", "selectProfile", "selectServer", "profileReselect", "profileChanged"]);
/** Revalidate at most this often on focus or visibility changes. */
const FOCUS_INTERVAL = 30_000;
/** A gap this long between timer ticks means the PC slept. */
const SLEEP_GAP = 90_000;

function Plexflix() {
  const [language, setLanguage] = useState<Language>(initialLanguage);
  const i18n = useMemo(() => ({ language, t: translator(language) }), [language]);
  const { t } = i18n;
  const [session, setSession] = useState<Snapshot | null>(null);
  const [attempt, setAttempt] = useState<Attempt | null>(null);
  const [qr, setQr] = useState<string>();
  const [deadline, setDeadline] = useState(0);
  const [remaining, setRemaining] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<Failure | null>(null);
  const [profile, setProfile] = useState<Profile>();
  const [pin, setPin] = useState("");
  /** Changes when catalog views should load again, e.g. after the server came back. */
  const [epoch, setEpoch] = useState(0);
  const autoServer = useRef<string | null>(null);
  const lastCheck = useRef(0);
  const reachable = useRef(true);

  useEffect(() => {
    document.documentElement.lang = language;
    localStorage.setItem("plexflix.language", language);
  }, [language]);

  useEffect(() => {
    void call<Snapshot>("snapshot").then(async (initial) => {
      setSession(initial);
      if (initial.signedIn) {
        try {
          setSession(await call<Snapshot>("resume_session"));
        } catch (failure) {
          setSession(await call<Snapshot>("snapshot"));
          throw failure;
        }
      }
    }).catch((failure) => setError(asFailure(failure)));
  }, []);

  useEffect(() => { reachable.current = session?.serverReachable ?? true; }, [session?.serverReachable]);

  const reloadSession = useCallback(async () => {
    try { setSession(await call<Snapshot>("snapshot")); } catch { /* keep the last state */ }
  }, []);

  /** Catalog errors that mean the session changed underneath the view. */
  const sessionFailure = useCallback((failure: Failure) => {
    if (SESSION_CODES.has(failure.code)) {
      if (failure.code !== "profileChanged") setError(failure);
    }
    // The snapshot also carries whether the server is reachable.
    void reloadSession();
  }, [reloadSession]);

  const revalidate = useCallback(async (force: boolean) => {
    if (!force && Date.now() - lastCheck.current < FOCUS_INTERVAL) return;
    lastCheck.current = Date.now();
    const wasReachable = reachable.current;
    try {
      const next = await call<Snapshot>("revalidate");
      setSession(next);
      if (force || (!wasReachable && next.serverReachable)) setEpoch((value) => value + 1);
    } catch (failure) {
      const reason = asFailure(failure);
      // While the network is not back yet the banner already says so.
      if (reason.code !== "plexUnreachable" && reason.code !== "serverUnreachable") setError(reason);
      await reloadSession();
    }
  }, [reloadSession]);

  // Revalidate after sleep, a network change or returning to the window.
  useEffect(() => {
    if (!session?.signedIn) return;
    let tick = Date.now();
    const onFocus = () => void revalidate(false);
    const onVisible = () => { if (document.visibilityState === "visible") void revalidate(false); };
    const onOnline = () => void revalidate(true);
    const timer = setInterval(() => {
      const now = Date.now();
      if (now - tick > SLEEP_GAP) void revalidate(true);
      tick = now;
    }, 15_000);
    window.addEventListener("focus", onFocus);
    window.addEventListener("online", onOnline);
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      clearInterval(timer);
      window.removeEventListener("focus", onFocus);
      window.removeEventListener("online", onOnline);
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, [session?.signedIn, revalidate]);

  useEffect(() => {
    if (!attempt) return;
    let active = true;
    let next: ReturnType<typeof setTimeout>;
    setQr(undefined);
    if (attempt.qrUrl) {
      void QRCode.toDataURL(attempt.qrUrl, { width: 224, margin: 3 }).then((image) => {
        if (active) setQr(image);
      }).catch(() => { if (active) setError({ code: "qrFallback", message: "" }); });
    }
    async function poll() {
      try {
        const result = await call<Snapshot | null>("poll_sign_in", { id: attempt?.id });
        if (!active) return;
        if (result) {
          setSession(result);
          setAttempt(null);
          setError(null);
        } else {
          next = setTimeout(() => void poll(), 3000);
        }
      } catch (failure) {
        if (!active) return;
        setError(asFailure(failure));
        setAttempt(null);
        void reloadSession();
      }
    }
    next = setTimeout(() => void poll(), 2500);
    const timer = setInterval(() => setRemaining(Math.max(0, Math.ceil((deadline - Date.now()) / 1000))), 1000);
    return () => { active = false; clearTimeout(next); clearInterval(timer); };
  }, [attempt, deadline, reloadSession]);

  const perform = useCallback(async (action: () => Promise<void>) => {
    setBusy(true);
    setError(null);
    try { await action(); } catch (failure) { setError(asFailure(failure)); }
    finally { setBusy(false); }
  }, []);

  function signIn(method: "qr" | "browser") {
    setAttempt(null);
    void perform(async () => {
      const next = await call<Attempt>("begin_sign_in", { method });
      setRemaining(next.expiresIn);
      setDeadline(Date.now() + next.expiresIn * 1000);
      setAttempt(next);
    });
  }

  const sessionAction = useCallback((command: string, args?: Record<string, unknown>) => {
    void perform(async () => {
      try {
        setSession(await call<Snapshot>(command, args));
        setProfile(undefined);
      } catch (failure) {
        setSession(await call<Snapshot>("snapshot"));
        throw failure;
      } finally {
        setPin("");
      }
    });
  }, [perform]);

  // Single-PMS deployment: open the one server without asking, once per profile.
  useEffect(() => {
    if (!session?.activeProfile || session.activeServer || session.servers.length !== 1 || busy) return;
    if (autoServer.current === session.activeProfile) return;
    autoServer.current = session.activeProfile;
    sessionAction("select_server", { id: session.servers[0].id });
  }, [session, busy, sessionAction]);

  const screen = !session ? "opening"
    : !session.signedIn ? "signin"
    : !session.activeProfile ? "profile"
    : !session.activeServer ? "server"
    : "shell";

  const notice = error && <p className="notice" role="alert" data-code={error.code}>
    <span>{error.code === "qrFallback" ? t("signin.qrFallback") : describe(t, error)}</span>
    <button className="link" onClick={() => setError(null)} aria-label={t("common.close")}>×</button>
  </p>;

  if (session && screen === "shell") {
    return <I18n.Provider value={i18n}>
      <Shell session={session} epoch={epoch} busy={busy} notice={notice} language={language} setLanguage={setLanguage}
        onSession={sessionAction} onFailure={sessionFailure} onRevalidate={() => void revalidate(true)} />
    </I18n.Provider>;
  }

  if (!session) {
    return <I18n.Provider value={i18n}>
      <LoadingScreen text={t("app.opening")}>{notice}</LoadingScreen>
    </I18n.Provider>;
  }

  return (
    <I18n.Provider value={i18n}>
      <header className="top">
        <strong className="brand"><Wordmark /></strong>
        {session?.signedIn && <button className="quiet" disabled={busy} onClick={() => sessionAction("sign_out")}>{t("settings.disconnect")}</button>}
      </header>
      <main className="center" data-screen={screen}>
        {notice}
        {session && !session.signedIn && <section className="card">
          <h1>{t("signin.title")}</h1>
          <p>{t("signin.text")}</p>
          <div className="actions">
            <button data-action="browser" disabled={busy} onClick={() => signIn("browser")}>{t("signin.browser")}</button>
            <button data-action="qr" className="quiet" disabled={busy} onClick={() => signIn("qr")}>{t("signin.qr")}</button>
          </div>
          {attempt && <div className="attempt">
            {attempt.shortCode ? <>
              {qr && <img width="224" height="224" src={qr} alt={t("signin.qrAlt")} />}
              <p>{attempt.qrUrl ? t("signin.scanOrEnter") : t("signin.enter")} <strong>{attempt.shortCode}</strong> {t("signin.at")}</p>
            </> : <p>{t("signin.browserOnly")}</p>}
            <p>{t("signin.expires", { time: `${Math.floor(remaining / 60)}:${String(remaining % 60).padStart(2, "0")}` })}</p>
            <button data-action="cancel" className="quiet" disabled={busy} onClick={() => {
              const id = attempt.id;
              setAttempt(null);
              void perform(async () => {
                await call("cancel_sign_in", { id });
                setSession(await call<Snapshot>("snapshot"));
              });
            }}>{t("common.cancel")}</button>
          </div>}
        </section>}
        {session && screen === "profile" && <section className="card" aria-busy={busy}>
          <h1>{t("profile.title")}</h1>
          <div className="profiles">
            {session.profiles.map((item) => <button key={item.uuid} className="profile quiet" disabled={busy} onClick={() => {
              setPin("");
              if (item.protected) setProfile(item);
              else sessionAction("switch_profile", { id: item.uuid, pin: "" });
            }}>
              <span className="avatar" aria-hidden="true">{item.title.slice(0, 1).toUpperCase()}</span>
              <span>{item.title}</span>
              {item.protected && <small>PIN</small>}
            </button>)}
            {session.profiles.length === 0 && <button disabled={busy} onClick={() => sessionAction("refresh_session")}>{t("profile.load")}</button>}
          </div>
          {profile && <form onSubmit={(event) => {
            event.preventDefault();
            sessionAction("switch_profile", { id: profile.uuid, pin });
          }}>
            <label htmlFor="pin">{t("profile.pinFor", { name: profile.title })}</label>
            <input id="pin" inputMode="numeric" autoComplete="off" type="password" maxLength={4} autoFocus
              pattern="[0-9]{4}" required value={pin} onChange={(event) => setPin(event.target.value)} />
            <button disabled={busy}>{t("profile.unlock")}</button>
          </form>}
        </section>}
        {session && screen === "server" && <ServerChoice session={session} busy={busy} onSession={sessionAction} />}
      </main>
    </I18n.Provider>
  );
}

function ServerChoice({ session, busy, onSession }: {
  session: Snapshot;
  busy: boolean;
  onSession: (command: string, args?: Record<string, unknown>) => void;
}) {
  const { t } = useI18n();
  return <section className="card" aria-busy={busy}>
    <div className="heading">
      <h1>{t("server.choose")}</h1>
      <button className="quiet" disabled={busy} onClick={() => onSession("sign_out_profile")}>{t("profile.switch")}</button>
    </div>
    {session.servers.length === 0 && <p>{t("server.none")}</p>}
    <div className="actions">
      {session.servers.map((server) => <button key={server.id} disabled={busy} onClick={() => onSession("select_server", { id: server.id })}>{server.name}</button>)}
    </div>
  </section>;
}

// The stored theme preset applies before the first paint, so nothing changes colour on start.
applyTheme(storedTheme(), false);
createRoot(document.getElementById("root")!).render(<Plexflix />);
