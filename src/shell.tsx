import { type KeyboardEvent as KeyEvent, type ReactNode, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { type Assessment, type Failure, type Item, type MediaType, type SeerrSnapshot, type Snapshot, artwork, asFailure, call, playable, watched } from "./api";
import { type Language, describe, useI18n } from "./i18n";
import { EnvironmentOwner, RoomSurface, StageSurface, environment } from "./environment";
import { gridStep, versionLabels } from "./media";
import { Mark, Wordmark } from "./brand";
import { THEMES, applyTheme, storedTheme, themeSwatches } from "./theme";
import { CollectionView, DetailsView, DiscoverView, HomeView, LibraryView, PersonView, RequestView, SearchView } from "./views";

export type SettingsSection = "account" | "connections" | "player" | "theme" | "about";

export type View =
  | { name: "home" }
  | { name: "discover" }
  | { name: "library"; id: string }
  | { name: "collection"; key: string; title: string }
  | { name: "details"; key: string }
  | { name: "person"; id: string; title: string; thumb: string | null }
  | { name: "request"; mediaType: MediaType; id: number; title: string }
  | { name: "search"; query?: string }
  | { name: "settings"; section?: SettingsSection };

/** Where to return to: the view plus its scroll position and focused card. `id` owns the entry's room. */
type Entry = { id: string; view: View; scroll: number; focus: string | null };

let entryCount = 0;
const entry = (view: View): Entry => ({ id: `entry-${++entryCount}`, view, scroll: 0, focus: null });

/** Views that stand in the Chromatic Environment (Android ENVIRONMENT_ROUTES); Settings is opaque. */
const ENVIRONMENT_VIEWS: View["name"][] = ["home", "discover", "search", "library", "collection", "details", "request", "person"];

export type MenuAction = "watched" | "unwatched" | "removeContinue" | "show" | "season";

export type Context = {
  epoch: number;
  /** Profile and server the views read for; data of another identity is never shown. */
  identity: string;
  open: (view: View) => void;
  /** Reports a failed catalog read; returns the text to show. */
  fail: (failure: unknown) => Failure;
  /** Opens the context menu for an item at a point or below an element. */
  menu: (item: Item, at: { x: number; y: number }, options?: { continueWatching?: boolean }) => void;
  /** Bumps after a watched-state change so views read again. */
  changed: number;
  /** Called by a view once its first data is shown, to restore scroll and focus. */
  ready: () => void;
};

type Menu = { item: Item; x: number; y: number; continueWatching: boolean; returnFocus: HTMLElement | null };

const TOP_LEVEL = ["home", "discover", "library", "search", "settings"];

function Icon({ name }: { name: "home" | "discover" | "search" | "movie" | "show" | "library" | "settings" }) {
  const paths: Record<typeof name, string> = {
    home: "M4 11.5 12 5l8 6.5V20a1 1 0 0 1-1 1h-4.5v-6h-5v6H5a1 1 0 0 1-1-1z",
    discover: "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Zm3.8 5.2-2.3 5.3-5.3 2.3 2.3-5.3z",
    search: "M10.5 4a6.5 6.5 0 1 0 4 11.6l4.2 4.2 1.4-1.4-4.2-4.2A6.5 6.5 0 0 0 10.5 4Zm0 2a4.5 4.5 0 1 1 0 9 4.5 4.5 0 0 1 0-9Z",
    movie: "M4 5h16v14H4zM4 9h16M4 15h16M8 5v4M12 5v4M16 5v4M8 15v4M12 15v4M16 15v4",
    show: "M3 6h18v11H3zM8 21h8M12 17v4",
    library: "M5 4h3v16H5zM10 4h3v16h-3zM15.5 4.5l2.9-.8 3.9 15.4-2.9.8z",
    settings: "M12 8.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7Zm8 3.5-2.1-.6-.5-1.3 1-1.9-1.6-1.6-1.9 1-1.3-.5L13 4h-2l-.6 2.1-1.3.5-1.9-1-1.6 1.6 1 1.9-.5 1.3L4 11v2l2.1.6.5 1.3-1 1.9 1.6 1.6 1.9-1 1.3.5L11 20h2l.6-2.1 1.3-.5 1.9 1 1.6-1.6-1-1.9.5-1.3L20 13z",
  };
  const outline = name === "movie" || name === "show";
  return <svg className="icon" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
    <path d={paths[name]} fill={outline ? "none" : "currentColor"} stroke={outline ? "currentColor" : "none"} strokeWidth="1.8" strokeLinejoin="round" fillRule="evenodd" />
  </svg>;
}

/**
 * Arrow-key focus movement between cards (the desktop form of the TV's
 * directional focus): left and right within a row or grid, up and down
 * within a grid or to the nearest card of the row above or below.
 */
function moveFocus(event: KeyboardEvent, root: HTMLElement) {
  const target = event.target as HTMLElement | null;
  if (!target || target.closest("input, select, textarea, [role=menu]")) return;
  const item = target.closest<HTMLElement>(".card-item, [data-nav]");
  const group = item?.parentElement?.closest<HTMLElement>("[data-nav-group]") ?? null;
  if (!item || !group || event.altKey || event.ctrlKey || event.metaKey) return;
  const members = [...group.querySelectorAll<HTMLElement>(":scope > .card-item, :scope > [data-nav], :scope > li > [data-nav]")]
    .filter((element) => !(element as HTMLButtonElement).disabled);
  const index = members.indexOf(item);
  if (index < 0) return;
  const kind = group.dataset.navGroup;
  const columns = kind === "grid"
    ? members.filter((element) => element.offsetTop === members[0].offsetTop).length
    : kind === "list" ? 1 : 0;
  const horizontal = event.key === "ArrowLeft" || event.key === "ArrowRight";
  if (kind === "list" && horizontal) return;
  let destination: HTMLElement | undefined;
  const step = gridStep(event.key, index, members.length, columns);
  if (step != null && step !== index) destination = members[step];
  if (!destination && (event.key === "ArrowDown" || event.key === "ArrowUp")) {
    const groups = [...root.querySelectorAll<HTMLElement>("[data-nav-group]")];
    const neighbour = groups[groups.indexOf(group) + (event.key === "ArrowDown" ? 1 : -1)];
    const box = item.getBoundingClientRect();
    const centre = box.left + box.width / 2;
    const candidates = neighbour ? [...neighbour.querySelectorAll<HTMLElement>(".card-item, [data-nav]")] : [];
    destination = candidates.sort((a, b) => {
      const distance = (element: HTMLElement) => { const other = element.getBoundingClientRect(); return Math.abs(other.left + other.width / 2 - centre); };
      return distance(a) - distance(b);
    })[0];
  }
  if (!destination) return;
  event.preventDefault();
  destination.focus();
  const smooth = !window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  destination.scrollIntoView({ block: "nearest", inline: "nearest", behavior: smooth ? "smooth" : "auto" });
}

export function Shell(props: {
  session: Snapshot;
  epoch: number;
  busy: boolean;
  notice: ReactNode;
  language: Language;
  setLanguage: (language: Language) => void;
  onSession: (command: string, args?: Record<string, unknown>) => void;
  onFailure: (failure: Failure) => void;
  onRevalidate: () => void;
}) {
  const { session, onFailure } = props;
  const { t } = useI18n();
  const [stack, setStack] = useState<Entry[]>(() => [entry({ name: "home" })]);
  const [menu, setMenu] = useState<Menu | null>(null);
  const [changed, setChanged] = useState(0);
  const [actionError, setActionError] = useState<Failure | null>(null);
  const content = useRef<HTMLElement>(null);
  const restoring = useRef<Entry | null>(null);
  const current = stack[stack.length - 1];

  const open = useCallback((view: View) => {
    const element = content.current;
    const focused = (document.activeElement as HTMLElement | null)?.closest<HTMLElement>("[data-key]")?.dataset.key ?? null;
    setStack((entries) => {
      const top = { ...entries[entries.length - 1], scroll: element?.scrollTop ?? 0, focus: focused };
      // Top-level destinations replace the history instead of growing it.
      const base = TOP_LEVEL.includes(view.name) ? [] : [...entries.slice(0, -1), top];
      return [...base, entry(view)];
    });
    restoring.current = null;
    element?.scrollTo({ top: 0 });
  }, []);

  const back = useCallback(() => {
    setStack((entries) => {
      if (entries.length < 2) return entries;
      restoring.current = entries[entries.length - 2];
      return entries.slice(0, -1);
    });
  }, []);

  const ready = useCallback(() => {
    const entry = restoring.current;
    if (!entry) {
      // A new view: move focus to its heading so screen readers announce it.
      requestAnimationFrame(() => {
        if (!content.current?.contains(document.activeElement)) content.current?.querySelector<HTMLElement>("h1")?.focus({ preventScroll: true });
      });
      return;
    }
    restoring.current = null;
    requestAnimationFrame(() => {
      content.current?.scrollTo({ top: entry.scroll });
      const target = entry.focus && content.current?.querySelector<HTMLElement>(`[data-key="${CSS.escape(entry.focus)}"]`);
      (target || content.current?.querySelector<HTMLElement>("h1"))?.focus({ preventScroll: true });
    });
  }, []);

  // A profile or server change starts over at Home: the history, library state
  // and search text belonged to the previous context. (A reconnect bumps only the epoch.)
  const identity = `${session.activeProfile ?? ""}|${session.activeServer ?? ""}`;
  useEffect(() => {
    // Also covers a new sign-in after a profile switch, when the shell mounts again.
    if (sessionStorage.getItem("plexflix.identity") === identity) return;
    for (const key of Object.keys(sessionStorage)) if (key.startsWith("plexflix.")) sessionStorage.removeItem(key);
    sessionStorage.setItem("plexflix.identity", identity);
    restoring.current = null;
    setMenu(null);
    setStack((entries) => entries.length === 1 && entries[0].view.name === "home" ? entries : [entry({ name: "home" })]);
  }, [identity]);

  const fail = useCallback((error: unknown) => {
    const failure = asFailure(error);
    onFailure(failure);
    return failure;
  }, [onFailure]);

  const showMenu = useCallback((item: Item, at: { x: number; y: number }, options?: { continueWatching?: boolean }) => {
    setMenu({ item, x: at.x, y: at.y, continueWatching: options?.continueWatching ?? false, returnFocus: document.activeElement as HTMLElement | null });
  }, []);

  async function act(item: Item, action: MenuAction) {
    const key = item.ratingKey;
    if (action === "show") {
      const show = item.type === "season" ? item.parentRatingKey : item.grandparentRatingKey;
      if (show) open({ name: "details", key: show });
      return;
    }
    if (action === "season" && item.parentRatingKey) return open({ name: "details", key: item.parentRatingKey });
    if (!key) return;
    setActionError(null);
    try {
      if (action === "removeContinue") await call("remove_from_continue_watching", { key });
      else await call("set_watched", { key, watched: action === "watched" });
      setChanged((value) => value + 1);
    } catch (error) {
      setActionError(fail(error));
    }
  }

  // Windows navigation: Alt+Left, the mouse back button and Backspace go back; Ctrl+F searches;
  // arrow keys move between cards.
  useEffect(() => {
    function onKey(event: KeyboardEvent) {
      const typing = (event.target as HTMLElement | null)?.closest("input, textarea, select");
      if ((event.altKey && event.key === "ArrowLeft") || event.key === "BrowserBack" || (event.key === "Backspace" && !typing)) {
        event.preventDefault();
        back();
      } else if ((event.ctrlKey && event.key.toLowerCase() === "f") || event.key === "BrowserSearch") {
        event.preventDefault();
        open({ name: "search" });
      } else if (["ArrowLeft", "ArrowRight", "ArrowUp", "ArrowDown", "Home", "End"].includes(event.key) && content.current) {
        moveFocus(event, content.current);
      }
    }
    function onMouse(event: MouseEvent) {
      if (event.button === 3) { event.preventDefault(); back(); }
    }
    window.addEventListener("keydown", onKey);
    window.addEventListener("mouseup", onMouse);
    return () => { window.removeEventListener("keydown", onKey); window.removeEventListener("mouseup", onMouse); };
  }, [back, open]);

  const context = useMemo<Context>(
    () => ({ epoch: props.epoch, identity, open, fail, menu: showMenu, changed, ready }),
    [props.epoch, identity, open, fail, showMenu, changed, ready],
  );
  const view = current.view;
  const viewKey = JSON.stringify(view);
  const inEnvironment = ENVIRONMENT_VIEWS.includes(view.name);
  // Each history entry owns its room; only the visible one may change it, popped entries are forgotten.
  useEffect(() => {
    if (inEnvironment) environment.activate(current.id);
    environment.retainOnly(stack.map((item) => item.id));
  }, [current.id, inEnvironment, stack]);
  const libraryActive = (id: string) => view.name === "library" && view.id === id;
  const profile = session.profiles.find((item) => item.uuid === session.activeProfile);
  const nav = (name: View["name"], label: string, icon: Parameters<typeof Icon>[0]["name"], target: View) =>
    <button className={view.name === name ? "nav active" : "nav"} aria-current={view.name === name ? "page" : undefined} onClick={() => open(target)}>
      <Icon name={icon} /><span>{label}</span>
    </button>;

  return <div className="shell" data-screen="shell">
    <RoomSurface visible={inEnvironment} />
    <nav className="sidebar" aria-label="Plexflix">
      <strong className="brand"><Wordmark /><Mark /></strong>
      {nav("home", t("nav.home"), "home", { name: "home" })}
      {nav("discover", t("nav.discover"), "discover", { name: "discover" })}
      {nav("search", t("nav.search"), "search", { name: "search" })}
      <p className="nav-heading">{t("nav.libraries")}</p>
      {session.libraries.map((library) => <button key={library.id} className={libraryActive(library.id) ? "nav active" : "nav"}
        aria-current={libraryActive(library.id) ? "page" : undefined} onClick={() => open({ name: "library", id: library.id })}>
        <Icon name={library.kind === "movie" ? "movie" : library.kind === "show" ? "show" : "library"} /><span>{library.title}</span>
      </button>)}
      <span className="spacer" />
      {nav("settings", t("nav.settings"), "settings", { name: "settings" })}
      {profile && <button className="nav profile-chip" onClick={() => open({ name: "settings", section: "account" })}>
        <span className="avatar small" aria-hidden="true">{profile.title.slice(0, 1)}</span><span>{profile.title}</span>
      </button>}
    </nav>
    <main className="content" ref={content} tabIndex={-1}>
      {inEnvironment && <StageSurface />}
      {!session.serverReachable && <p className="notice offline" role="status">
        <span>{t("server.offline")}</span>
        <button className="quiet" onClick={props.onRevalidate}>{t("common.retry")}</button>
      </p>}
      {props.notice}
      {actionError && <p className="notice" role="alert"><span>{describe(t, actionError)}</span>
        <button className="link" onClick={() => setActionError(null)} aria-label={t("common.close")}>×</button></p>}
      {stack.length > 1 && <button className="quiet back" onClick={back}>← {t("common.back")}</button>}
      <EnvironmentOwner.Provider value={current.id}><div key={viewKey} className="view">
        {view.name === "home" && <HomeView context={context} />}
        {view.name === "discover" && <DiscoverView context={context} />}
        {view.name === "library" && <LibraryView context={context} library={session.libraries.find((library) => library.id === view.id)} />}
        {view.name === "collection" && <CollectionView context={context} collection={view.key} title={view.title} />}
        {view.name === "details" && <DetailsView context={context} itemKey={view.key} onAction={act} />}
        {view.name === "person" && <PersonView context={context} id={view.id} title={view.title} thumb={view.thumb} />}
        {view.name === "request" && <RequestView context={context} mediaType={view.mediaType} id={view.id} title={view.title} />}
        {view.name === "search" && <SearchView context={context} />}
        {view.name === "settings" && <Settings {...props} initial={view.section} ready={ready} />}
      </div></EnvironmentOwner.Provider>
    </main>
    {menu && <ContextMenu menu={menu} onClose={() => { const focus = menu.returnFocus; setMenu(null); focus?.focus(); }}
      onAction={(action) => { const item = menu.item; setMenu(null); void act(item, action); }} />}
  </div>;
}

/** Connects Seerr or Jellyseerr: the address check of ADR-006, then a Plex sign-in for this profile. */
function RequestsSettings() {
  const { t } = useI18n();
  const [status, setStatus] = useState<SeerrSnapshot | null>(null);
  const [address, setAddress] = useState("");
  const [assessment, setAssessment] = useState<Assessment | null>(null);
  const [confirmed, setConfirmed] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<Failure | null>(null);
  useEffect(() => {
    let active = true;
    call<SeerrSnapshot>("seerr_status").then((value) => { if (active) setStatus(value); }).catch(() => undefined);
    return () => { active = false; };
  }, []);
  async function check() {
    setConfirmed(false);
    setError(null);
    setAssessment(await call<Assessment>("seerr_endpoint", { url: address }));
  }
  async function connect() {
    setBusy(true);
    setError(null);
    try {
      setStatus(await call<SeerrSnapshot>("seerr_connect", { url: address, confirm: assessment?.kind === "privateHttp" && confirmed }));
      setAddress("");
      setAssessment(null);
      setConfirmed(false);
    } catch (failure) {
      setError(asFailure(failure));
    } finally {
      setBusy(false);
    }
  }
  async function disconnect() {
    setBusy(true);
    setError(null);
    try { setStatus(await call<SeerrSnapshot>("seerr_disconnect")); } catch (failure) { setError(asFailure(failure)); } finally { setBusy(false); }
  }
  const ready = assessment?.kind === "secure" || (assessment?.kind === "privateHttp" && confirmed);
  return <section className="settings-group">
    <h2>{t("settings.requests")}</h2>
    {status?.endpoint ? <div className={status.secure ? "state ok" : "state warn"} role="status">
      <p>{status.connected && status.user
        ? t("settings.requestsConnected", { endpoint: status.endpoint, user: status.user })
        : t("settings.requestsConfigured", { endpoint: status.endpoint })}</p>
      {status.version && <p className="muted small">{t("settings.requestsVersion", { version: status.version })}</p>}
      <button className="quiet" disabled={busy} onClick={() => void disconnect()}>{t("settings.requestsDisconnect")}</button>
    </div> : <>
      <form onSubmit={(event) => { event.preventDefault(); void (ready ? connect() : check()); }}>
        <label htmlFor="seerr">{t("settings.requestsUrl")}</label>
        <input id="seerr" type="url" inputMode="url" spellCheck={false} autoComplete="off" value={address} disabled={busy}
          placeholder="https://requests.example.com" onChange={(event) => { setAddress(event.target.value); setAssessment(null); setError(null); }} />
        <button className="quiet" type="button" disabled={!address.trim() || busy} onClick={() => void check()}>{t("settings.requestsCheck")}</button>
        <button type="submit" disabled={!ready || busy}>{busy ? t("settings.requestsConnecting") : t("settings.requestsConnect")}</button>
      </form>
      {assessment?.kind === "secure" && <p className="state ok">{t("settings.requestsSecure")} <code>{assessment.endpoint}</code></p>}
      {assessment?.kind === "privateHttp" && <div className="state warn" role="alert">
        <p>{t("settings.requestsHttp")} <code>{assessment.endpoint}</code></p>
        {assessment.resolves && <p>{t("settings.requestsHttpHost")}</p>}
        <label className="check"><input type="checkbox" checked={confirmed} onChange={(event) => setConfirmed(event.target.checked)} />{t("settings.requestsConfirm")}</label>
      </div>}
      {assessment?.kind === "rejected" && <p className="state error" role="alert">{t(`settings.requestsReject.${assessment.reason}`)}</p>}
    </>}
    {error && <p className="state error" role="alert">{describe(t, error)}</p>}
    <p className="muted small">{t("settings.requestsSession")}</p>
  </section>;
}

/**
 * The five Android theme presets (Settings > Theme on Android): a check mark on the chosen one, its name and two
 * swatches (accent and elevated surface). A choice applies at once and is kept for the Windows user.
 */
function ThemeChoice() {
  const { t, language } = useI18n();
  const [chosen, setChosen] = useState(() => storedTheme().id);
  return <>
    <h3 className="settings-heading" id="theme-heading">{t("settings.palette")}</h3>
    <ul className="theme-list" role="radiogroup" aria-labelledby="theme-heading">
      {THEMES.map((theme) => {
        const selected = theme.id === chosen;
        return <li key={theme.id}>
          <button className="theme-row" role="radio" aria-checked={selected} title={theme.description[language]} data-theme-id={theme.id}
            onClick={() => { applyTheme(theme); setChosen(theme.id); }}>
            <span className="theme-check" aria-hidden="true">{selected ? "✓" : ""}</span>
            <span className="theme-name">{theme.name}</span>
            <span className="theme-swatches" aria-hidden="true">
              {themeSwatches(theme).map((colour) => <span key={colour} className="swatch" style={{ background: colour }} />)}
            </span>
          </button>
        </li>;
      })}
    </ul>
  </>;
}

function Settings(props: Parameters<typeof Shell>[0] & { initial?: SettingsSection; ready: () => void }) {
  const { t } = useI18n();
  const { session, ready } = props;
  const [section, setSection] = useState<SettingsSection>(props.initial ?? "account");
  useEffect(() => { ready(); }, [ready]);
  const profile = session.profiles.find((item) => item.uuid === session.activeProfile);
  const server = session.servers.find((item) => item.id === session.activeServer);
  const sections: [SettingsSection, string][] = [
    ["account", t("settings.account")], ["connections", t("settings.connections")], ["player", `${t("settings.player")} · ${t("settings.audio")}`],
    ["theme", t("settings.theme")], ["about", t("settings.about")],
  ];
  return <section className="settings">
    <h1 tabIndex={-1}>{t("settings.title")}</h1>
    <div className="settings-layout">
      <nav className="settings-nav" aria-label={t("settings.title")}>
        {sections.map(([name, label]) => <button key={name} className={section === name ? "nav active" : "nav"}
          aria-current={section === name ? "page" : undefined} onClick={() => setSection(name)}>{label}</button>)}
      </nav>
      <div className="settings-body">
        {section === "account" && <section className="settings-group">
          <h2>{t("settings.account")}</h2>
          <dl>
            <dt>{t("settings.profile")}</dt>
            <dd>{profile?.title} <button className="quiet" disabled={props.busy} onClick={() => props.onSession("sign_out_profile")}>{t("profile.switch")}</button></dd>
          </dl>
          <button className="quiet danger" disabled={props.busy} onClick={() => props.onSession("sign_out")}>{t("settings.disconnect")}</button>
        </section>}
        {section === "connections" && <>
          <section className="settings-group">
            <h2>Plex</h2>
            <dl>
              <dt>{t("settings.server")}</dt>
              <dd>
                {session.servers.length > 1
                  ? <select aria-label={t("server.label")} disabled={props.busy} value={session.activeServer ?? ""}
                    onChange={(event) => props.onSession("select_server", { id: event.target.value })}>
                    {session.servers.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
                  </select>
                  : server?.name}
                <span className={session.serverReachable ? "dot ok" : "dot warn"} aria-hidden="true" />
                <button className="quiet" disabled={props.busy} onClick={props.onRevalidate}>{t("settings.revalidate")}</button>
              </dd>
            </dl>
          </section>
          <RequestsSettings />
        </>}
        {section === "player" && <section className="settings-group">
          <h2>{t("settings.player")} · {t("settings.audio")}</h2>
          <p className="muted">{t("settings.playerPending")}</p>
        </section>}
        {section === "theme" && <section className="settings-group">
          <h2>{t("settings.theme")}</h2>
          <dl>
            <dt><label htmlFor="language">{t("settings.language")}</label></dt>
            <dd>
              <select id="language" value={props.language} onChange={(event) => props.setLanguage(event.target.value as Language)}>
                <option value="de">Deutsch</option>
                <option value="en">English</option>
              </select>
            </dd>
          </dl>
          <ThemeChoice />
          <p className="muted small">{t("settings.motion")}</p>
        </section>}
        {section === "about" && <section className="settings-group">
          <h2>{t("settings.about")}</h2>
          <p><strong className="wordmark"><Wordmark /></strong></p>
          <p>{t("settings.parity")}</p>
          <dl><dt>{t("settings.version")}</dt><dd>0.1.0</dd></dl>
        </section>}
      </div>
    </div>
  </section>;
}

function ContextMenu({ menu, onClose, onAction }: { menu: Menu; onClose: () => void; onAction: (action: MenuAction) => void }) {
  const { t } = useI18n();
  const list = useRef<HTMLDivElement>(null);
  const { item } = menu;
  const actions: [MenuAction, string][] = [];
  if (playable(item) || item.type === "show" || item.type === "season") {
    actions.push(watched(item) ? ["unwatched", t("details.markUnwatched")] : ["watched", t("details.markWatched")]);
  }
  if (menu.continueWatching) actions.push(["removeContinue", t("details.removeContinue")]);
  if (item.grandparentRatingKey || (item.type === "season" && item.parentRatingKey)) actions.push(["show", t("details.goToShow")]);
  if (item.type === "episode" && item.parentRatingKey) actions.push(["season", t("details.goToSeason")]);

  useEffect(() => {
    list.current?.querySelector<HTMLElement>("button")?.focus();
    const close = (event: MouseEvent) => { if (!list.current?.contains(event.target as Node)) onClose(); };
    const blur = () => onClose();
    window.addEventListener("mousedown", close);
    window.addEventListener("blur", blur);
    window.addEventListener("resize", blur);
    return () => { window.removeEventListener("mousedown", close); window.removeEventListener("blur", blur); window.removeEventListener("resize", blur); };
  }, [onClose]);

  function onKey(event: KeyEvent) {
    const buttons = [...(list.current?.querySelectorAll<HTMLElement>("button") ?? [])];
    const index = buttons.indexOf(document.activeElement as HTMLElement);
    if (event.key === "Escape" || event.key === "Tab") { event.preventDefault(); onClose(); }
    else if (event.key === "ArrowDown") { event.preventDefault(); buttons[(index + 1) % buttons.length]?.focus(); }
    else if (event.key === "ArrowUp") { event.preventDefault(); buttons[(index - 1 + buttons.length) % buttons.length]?.focus(); }
    else if (event.key === "Home") { event.preventDefault(); buttons[0]?.focus(); }
    else if (event.key === "End") { event.preventDefault(); buttons[buttons.length - 1]?.focus(); }
  }

  const x = Math.max(8, Math.min(menu.x, window.innerWidth - 268));
  const y = Math.max(8, Math.min(menu.y, window.innerHeight - 48 * Math.max(actions.length, 1) - 24));
  return <div className="menu" role="menu" aria-label={t("menu.label", { title: item.title })} ref={list}
    style={{ left: x, top: y }} onKeyDown={onKey}>
    <p className="menu-title" aria-hidden="true">{item.type === "episode" ? item.grandparentTitle ?? item.title : item.title}</p>
    {actions.map(([action, label]) => <button key={action} role="menuitem" onClick={() => onAction(action)}>{label}</button>)}
    {actions.length === 0 && <button role="menuitem" onClick={onClose}>{t("common.close")}</button>}
  </div>;
}

/** A poster card. Right-click, the context-menu key or Shift+F10 open the actions. */
export function Card({ item, context, wide, continueWatching, onOpen }: {
  item: Item;
  context: Context;
  wide?: boolean;
  continueWatching?: boolean;
  /** Replaces opening the details, e.g. for collections. */
  onOpen?: () => void;
}) {
  const { t } = useI18n();
  const key = item.ratingKey;
  const width = wide ? 320 : 200;
  const height = wide ? 180 : 300;
  const source = wide ? (item.art ?? item.thumb) : (item.type === "episode" ? item.grandparentThumb ?? item.thumb : item.thumb ?? item.parentThumb);
  const title = item.type === "episode" ? item.grandparentTitle ?? item.title : item.type === "season" ? item.parentTitle ?? item.title : item.title;
  const subtitle = item.type === "episode"
    ? `${item.parentIndex != null ? `S${item.parentIndex} · ` : ""}${item.index != null ? `E${item.index} · ` : ""}${item.title}`
    : item.type === "season" ? (item.newEpisodes ? `${item.title} · ${t("home.newEpisodes", { n: item.newEpisodes })}` : item.title)
    : item.year ? String(item.year) : "";
  const progress = item.viewOffset && item.duration ? Math.min(100, (item.viewOffset / item.duration) * 100) : 0;
  const left = item.viewOffset && item.duration ? Math.max(1, Math.round((item.duration - item.viewOffset) / 60000)) : 0;
  const detail = continueWatching && left > 0 ? [subtitle, t("details.left", { n: left })].filter(Boolean).join(" · ") : subtitle;
  const unwatchedCount = item.leafCount ? item.leafCount - (item.viewedLeafCount ?? 0) : 0;
  const labels = versionLabels(item);

  function openMenu(target: HTMLElement, at?: { x: number; y: number }) {
    const box = target.getBoundingClientRect();
    context.menu(item, at ?? { x: box.left + 12, y: box.top + 24 }, { continueWatching });
  }

  return <button className={wide ? "card-item wide" : "card-item"} data-key={key ?? undefined} disabled={!key}
    aria-label={[title, detail, watched(item) ? t("card.watched") : "", labels.length ? labels.join(", ") : ""].filter(Boolean).join(", ")}
    onClick={() => { if (onOpen) onOpen(); else if (key) context.open({ name: "details", key }); }}
    onContextMenu={(event) => { event.preventDefault(); openMenu(event.currentTarget, { x: event.clientX, y: event.clientY }); }}
    onKeyDown={(event) => {
      if (event.key === "ContextMenu" || (event.shiftKey && event.key === "F10")) { event.preventDefault(); openMenu(event.currentTarget); }
    }}>
    <span className="poster" style={{ aspectRatio: `${width} / ${height}` }}>
      {source && <img loading="lazy" decoding="async" alt="" src={artwork(source, width, height)} />}
      {!source && <span className="placeholder" aria-hidden="true">{title.slice(0, 1)}</span>}
      {watched(item) && <span className="badge" aria-hidden="true">✓</span>}
      {!watched(item) && unwatchedCount > 0 && <span className="badge count" aria-hidden="true">{unwatchedCount}</span>}
      {labels.length > 0 && <span className="versions-badge" aria-hidden="true">{labels.join(" · ")}</span>}
      {progress > 0 && <span className="progress"><span style={{ width: `${progress}%` }} /></span>}
    </span>
    <span className="card-title">{title}</span>
    {detail && <span className="card-subtitle">{detail}</span>}
  </button>;
}
