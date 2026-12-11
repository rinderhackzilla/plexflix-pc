import { type KeyboardEvent as KeyEvent, type ReactNode, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { type Failure, type Item, type Snapshot, artwork, asFailure, call, playable, watched } from "./api";
import { type Language, describe, useI18n } from "./i18n";
import { CollectionView, DetailsView, HomeView, LibraryView, SearchView } from "./views";

export type View =
  | { name: "home" }
  | { name: "library"; id: string }
  | { name: "collection"; key: string; title: string }
  | { name: "details"; key: string }
  | { name: "search"; query?: string }
  | { name: "settings" };

/** Where to return to: the view plus its scroll position and focused card. */
type Entry = { view: View; scroll: number; focus: string | null };

export type MenuAction = "watched" | "unwatched" | "removeContinue" | "show" | "season";

export type Context = {
  epoch: number;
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
  const [stack, setStack] = useState<Entry[]>([{ view: { name: "home" }, scroll: 0, focus: null }]);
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
      const base = ["home", "library", "search", "settings"].includes(view.name) ? [] : [...entries.slice(0, -1), top];
      return [...base, { view, scroll: 0, focus: null }];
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
    if (!entry) return;
    restoring.current = null;
    requestAnimationFrame(() => {
      content.current?.scrollTo({ top: entry.scroll });
      const target = entry.focus && content.current?.querySelector<HTMLElement>(`[data-key="${CSS.escape(entry.focus)}"]`);
      (target || content.current?.querySelector<HTMLElement>("h1"))?.focus({ preventScroll: true });
    });
  }, []);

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
    if (action === "show" && item.grandparentRatingKey) return open({ name: "details", key: item.grandparentRatingKey });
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

  // Windows navigation: Alt+Left, the mouse back button and Backspace go back; Ctrl+F searches.
  useEffect(() => {
    function onKey(event: KeyboardEvent) {
      const typing = (event.target as HTMLElement | null)?.closest("input, textarea, select");
      if ((event.altKey && event.key === "ArrowLeft") || event.key === "BrowserBack" || (event.key === "Backspace" && !typing)) {
        event.preventDefault();
        back();
      } else if ((event.ctrlKey && event.key.toLowerCase() === "f") || event.key === "BrowserSearch") {
        event.preventDefault();
        open({ name: "search" });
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
    () => ({ epoch: props.epoch, open, fail, menu: showMenu, changed, ready }),
    [props.epoch, open, fail, showMenu, changed, ready],
  );
  const view = current.view;
  const viewKey = JSON.stringify(view);
  const libraryActive = (id: string) => view.name === "library" && view.id === id;

  return <div className="shell" data-screen="shell">
    <nav className="sidebar" aria-label="Plexflix">
      <strong className="brand">Plex<span>flix</span></strong>
      <button className={view.name === "home" ? "nav active" : "nav"} onClick={() => open({ name: "home" })}>{t("nav.home")}</button>
      <button className={view.name === "search" ? "nav active" : "nav"} onClick={() => open({ name: "search" })}>{t("nav.search")}</button>
      <p className="nav-heading">{t("nav.libraries")}</p>
      {session.libraries.map((library) => <button key={library.id} className={libraryActive(library.id) ? "nav active" : "nav"}
        onClick={() => open({ name: "library", id: library.id })}>{library.title}</button>)}
      <span className="spacer" />
      <button className={view.name === "settings" ? "nav active" : "nav"} onClick={() => open({ name: "settings" })}>{t("nav.settings")}</button>
    </nav>
    <main className="content" ref={content} tabIndex={-1}>
      {!session.serverReachable && <p className="notice offline" role="status">
        <span>{t("server.offline")}</span>
        <button className="quiet" onClick={props.onRevalidate}>{t("common.retry")}</button>
      </p>}
      {props.notice}
      {actionError && <p className="notice" role="alert"><span>{describe(t, actionError)}</span>
        <button className="link" onClick={() => setActionError(null)} aria-label={t("common.close")}>×</button></p>}
      {stack.length > 1 && <button className="quiet back" onClick={back}>← {t("common.back")}</button>}
      <div key={viewKey}>
        {view.name === "home" && <HomeView context={context} />}
        {view.name === "library" && <LibraryView context={context} library={session.libraries.find((library) => library.id === view.id)} />}
        {view.name === "collection" && <CollectionView context={context} collection={view.key} title={view.title} />}
        {view.name === "details" && <DetailsView context={context} itemKey={view.key} onAction={act} />}
        {view.name === "search" && <SearchView context={context} />}
        {view.name === "settings" && <Settings {...props} />}
      </div>
    </main>
    {menu && <ContextMenu menu={menu} onClose={() => { const focus = menu.returnFocus; setMenu(null); focus?.focus(); }}
      onAction={(action) => { const item = menu.item; setMenu(null); void act(item, action); }} />}
  </div>;
}

function Settings(props: Parameters<typeof Shell>[0]) {
  const { t } = useI18n();
  const { session } = props;
  const profile = session.profiles.find((item) => item.uuid === session.activeProfile);
  const server = session.servers.find((item) => item.id === session.activeServer);
  return <section className="settings">
    <h1 tabIndex={-1}>{t("settings.title")}</h1>
    <dl>
      <dt>{t("settings.profile")}</dt>
      <dd>{profile?.title} <button className="quiet" disabled={props.busy} onClick={() => props.onSession("sign_out_profile")}>{t("profile.switch")}</button></dd>
      <dt>{t("settings.server")}</dt>
      <dd>
        {session.servers.length > 1
          ? <select aria-label={t("server.label")} disabled={props.busy} value={session.activeServer ?? ""}
            onChange={(event) => props.onSession("select_server", { id: event.target.value })}>
            {session.servers.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
          </select>
          : server?.name}
        {" "}<button className="quiet" disabled={props.busy} onClick={props.onRevalidate}>{t("settings.revalidate")}</button>
      </dd>
      <dt><label htmlFor="language">{t("settings.language")}</label></dt>
      <dd>
        <select id="language" value={props.language} onChange={(event) => props.setLanguage(event.target.value as Language)}>
          <option value="de">Deutsch</option>
          <option value="en">English</option>
        </select>
      </dd>
    </dl>
    <button className="quiet" disabled={props.busy} onClick={() => props.onSession("sign_out")}>{t("settings.disconnect")}</button>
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
  if (item.grandparentRatingKey) actions.push(["show", t("details.goToShow")]);
  if (item.type === "episode" && item.parentRatingKey) actions.push(["season", t("details.goToSeason")]);

  useEffect(() => {
    list.current?.querySelector<HTMLElement>("button")?.focus();
    const close = (event: MouseEvent) => { if (!list.current?.contains(event.target as Node)) onClose(); };
    window.addEventListener("mousedown", close);
    return () => window.removeEventListener("mousedown", close);
  }, [onClose]);

  function onKey(event: KeyEvent) {
    const buttons = [...(list.current?.querySelectorAll<HTMLElement>("button") ?? [])];
    const index = buttons.indexOf(document.activeElement as HTMLElement);
    if (event.key === "Escape" || event.key === "Tab") { event.preventDefault(); onClose(); }
    else if (event.key === "ArrowDown") { event.preventDefault(); buttons[(index + 1) % buttons.length]?.focus(); }
    else if (event.key === "ArrowUp") { event.preventDefault(); buttons[(index - 1 + buttons.length) % buttons.length]?.focus(); }
  }

  const x = Math.min(menu.x, window.innerWidth - 260);
  const y = Math.min(menu.y, window.innerHeight - 48 * Math.max(actions.length, 1) - 16);
  return <div className="menu" role="menu" aria-label={t("menu.label", { title: item.title })} ref={list}
    style={{ left: x, top: y }} onKeyDown={onKey}>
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
  const title = item.type === "episode" ? item.grandparentTitle ?? item.title : item.title;
  const subtitle = item.type === "episode"
    ? `${item.parentIndex != null ? `S${item.parentIndex} · ` : ""}${item.index != null ? `E${item.index} · ` : ""}${item.title}`
    : item.type === "season" ? item.parentTitle ?? "" : item.year ? String(item.year) : "";
  const progress = item.viewOffset && item.duration ? Math.min(100, (item.viewOffset / item.duration) * 100) : 0;
  const unwatchedCount = item.leafCount ? item.leafCount - (item.viewedLeafCount ?? 0) : 0;

  function openMenu(target: HTMLElement, at?: { x: number; y: number }) {
    const box = target.getBoundingClientRect();
    context.menu(item, at ?? { x: box.left + 12, y: box.top + 24 }, { continueWatching });
  }

  return <button className={wide ? "card-item wide" : "card-item"} data-key={key ?? undefined} disabled={!key}
    onClick={() => { if (onOpen) onOpen(); else if (key) context.open({ name: "details", key }); }}
    onContextMenu={(event) => { event.preventDefault(); openMenu(event.currentTarget, { x: event.clientX, y: event.clientY }); }}
    onKeyDown={(event) => {
      if (event.key === "ContextMenu" || (event.shiftKey && event.key === "F10")) { event.preventDefault(); openMenu(event.currentTarget); }
    }}>
    <span className="poster" style={{ aspectRatio: `${width} / ${height}` }}>
      {source && <img loading="lazy" decoding="async" alt="" src={artwork(source, width, height)} />}
      {!source && <span className="placeholder" aria-hidden="true">{title.slice(0, 1)}</span>}
      {watched(item) && <span className="badge" title={t("details.markUnwatched")}>✓</span>}
      {!watched(item) && unwatchedCount > 0 && <span className="badge count">{unwatchedCount}</span>}
      {progress > 0 && <span className="progress"><span style={{ width: `${progress}%` }} /></span>}
    </span>
    <span className="card-title">{title}</span>
    {subtitle && <span className="card-subtitle">{subtitle}</span>}
  </button>;
}
