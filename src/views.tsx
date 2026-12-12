import { type KeyboardEvent, type ReactNode, useCallback, useEffect, useLayoutEffect, useRef, useState } from "react";
import {
  type Browse, type Choice, type Credits, type Details, type Discover, type Failure, type Filters, type Home, type Hub, type Item, type Library,
  type MediaType, type Outcome, type Page, type RequestSeason, type RequestTitle, type TitlePage, type Trending, type TrendingSource,
  SORTS, artwork, asFailure, call, playable, watched,
} from "./api";
import { useEnvironment } from "./environment";
import { ROUTE_ENVIRONMENTS } from "./artwork";
import { type Translate, describe, useI18n } from "./i18n";
import { exactMatch, qualityBadges, requestBadge, requestableSeasons, searchOrder, titleLogo, toggleSeason, unique } from "./media";
import { Card, type Context, type MenuAction } from "./shell";

const PAGE = 60;
/** Most items a grid reloads at once to restore the scroll position after going back. */
const RESTORE_LIMIT = 600;

/** Loads data for a view, ignores results that arrive after the view changed. */
function useLoad<T>(load: () => Promise<T>, deps: unknown[], context: Context) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<Failure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const shown = useRef(false);
  const identity = useRef(context.identity);
  useEffect(() => {
    let active = true;
    setError(null);
    // After a profile or server change the old data belongs to someone else.
    if (identity.current !== context.identity) { identity.current = context.identity; setData(null); }
    load().then((value) => {
      if (!active) return;
      setData(value);
      if (!shown.current) { shown.current = true; context.ready(); }
    }).catch((failure) => { if (active) setError(context.fail(failure)); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, attempt, context.epoch, context.identity, context.changed]);
  return { data, error, retry: () => setAttempt((value) => value + 1) };
}

/** Per-view state that survives going to details and back. */
function useRemembered<T extends object>(key: string, initial: T): [T, (update: (previous: T) => T) => void] {
  const [value, setValue] = useState<T>(() => {
    try {
      const saved = sessionStorage.getItem(key);
      return saved ? { ...initial, ...JSON.parse(saved) } as T : initial;
    } catch {
      return initial;
    }
  });
  useEffect(() => { sessionStorage.setItem(key, JSON.stringify(value)); }, [key, value]);
  return [value, setValue];
}

function Problem({ error, retry }: { error: Failure; retry: () => void }) {
  const { t } = useI18n();
  return <p className="notice" role="alert"><span>{describe(t, error)}</span>
    <button className="quiet" onClick={retry}>{t("common.retry")}</button></p>;
}

function Empty({ children }: { children: ReactNode }) {
  return <div className="empty"><p>{children}</p></div>;
}

function RowSkeleton({ wide, count = 7 }: { wide?: boolean; count?: number }) {
  return <section className="row" aria-hidden="true">
    <span className="skeleton skeleton-title" />
    <div className="row-items">
      {Array.from({ length: count }, (_, index) => <span key={index} className={wide ? "skeleton card-skeleton wide" : "skeleton card-skeleton"} />)}
    </div>
  </section>;
}

function GridSkeleton({ count = 12 }: { count?: number }) {
  return <div className="grid" aria-hidden="true">
    {Array.from({ length: count }, (_, index) => <span key={index} className="skeleton card-skeleton grid-skeleton" />)}
  </div>;
}

function Loading({ children }: { children: ReactNode }) {
  const { t } = useI18n();
  return <div role="status" aria-live="polite"><span className="visually-hidden">{t("common.loading")}</span>{children}</div>;
}

/** A horizontal row with arrow-key navigation and scroll buttons for the mouse. */
function Row({ title, children, error, retry, empty, emptyText }: {
  title: string;
  children: ReactNode;
  error?: Failure;
  retry?: () => void;
  empty?: boolean;
  emptyText?: string;
}) {
  const { t } = useI18n();
  const strip = useRef<HTMLDivElement>(null);
  const [edges, setEdges] = useState({ start: true, end: true });
  const update = useCallback(() => {
    const element = strip.current;
    if (!element) return;
    setEdges({ start: element.scrollLeft <= 4, end: element.scrollLeft + element.clientWidth >= element.scrollWidth - 4 });
  }, []);
  useEffect(() => {
    const element = strip.current;
    if (!element) return;
    update();
    const observer = new ResizeObserver(update);
    observer.observe(element);
    return () => observer.disconnect();
  }, [update, children]);
  function scroll(direction: number) {
    const element = strip.current;
    if (!element) return;
    const smooth = !window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    element.scrollBy({ left: direction * element.clientWidth * 0.85, behavior: smooth ? "smooth" : "auto" });
  }
  return <section className="row">
    <h2>{title}</h2>
    {error && retry ? <Problem error={error} retry={retry} /> : empty
      ? <p className="muted">{emptyText ?? t("home.empty")}</p>
      : <div className="row-frame">
        {!edges.start && <button className="row-scroll start" tabIndex={-1} aria-label={t("common.scrollLeft")} onClick={() => scroll(-1)}>‹</button>}
        <div className="row-items" ref={strip} data-nav-group="row" onScroll={update}>{children}</div>
        {!edges.end && <button className="row-scroll end" tabIndex={-1} aria-label={t("common.scrollRight")} onClick={() => scroll(1)}>›</button>}
      </div>}
  </section>;
}

/** The title logo of an item, with the title as text when there is none or it fails to load. */
function TitleLogo({ item, title }: { item: Item; title: string }) {
  const logo = titleLogo(item);
  const [failed, setFailed] = useState(false);
  useEffect(() => setFailed(false), [logo]);
  if (!logo || failed) return <>{title}</>;
  return <img className="title-logo" src={artwork(logo, 560, 220)} alt={title} onError={() => setFailed(true)} />;
}

function minutes(milliseconds: number | null | undefined) {
  return milliseconds ? Math.round(milliseconds / 60_000) : 0;
}

function displayTitle(item: Item) {
  return item.type === "episode" ? item.grandparentTitle ?? item.title : item.type === "season" ? item.parentTitle ?? item.title : item.title;
}

function episodeLabel(item: Item, t: Translate) {
  return [
    item.parentIndex != null && t("details.season", { n: item.parentIndex }),
    item.index != null && t("details.episode", { n: item.index }),
    item.title,
  ].filter(Boolean).join(" · ");
}

function Hero({ item, context }: { item: Item; context: Context }) {
  const { t } = useI18n();
  const title = displayTitle(item);
  const left = item.viewOffset && item.duration ? minutes(item.duration - item.viewOffset) : 0;
  const key = item.ratingKey;
  const meta = [
    item.type === "episode" && episodeLabel(item, t),
    item.type !== "episode" && item.year,
    item.contentRating,
    item.type === "movie" && minutes(item.duration) > 0 && t("details.minutes", { n: minutes(item.duration) }),
    item.genres.slice(0, 3).map((genre) => genre.tag).join(", "),
  ].filter(Boolean).join(" · ");
  return <section className="hero" aria-label={t("home.featured")}>
    <div className="hero-body">
      <p className="eyebrow">{t("home.featured")}</p>
      <h2 className="hero-title"><TitleLogo item={item} title={title} /></h2>
      {meta && <p className="meta">{meta}</p>}
      {item.summary && <p className="hero-summary">{item.summary}</p>}
      <div className="actions">
        <button disabled title={t("details.playPending")}>
          ▶ {left > 0 ? `${t("details.resume")} · ${t("details.left", { n: left })}` : t("details.play")}
        </button>
        {key && <button className="quiet" data-key={`hero-${key}`} onClick={() => context.open({ name: "details", key })}>{t("home.details")}</button>}
      </div>
    </div>
  </section>;
}

export function HomeView({ context }: { context: Context }) {
  const { t, language } = useI18n();
  const { data, error, retry } = useLoad(() => call<Home>("home"), [], context);
  // The hero comes from trending (Seerr, then Plex Discover) and falls back to
  // the local choice when neither has a title with a backdrop.
  const [trending, setTrending] = useState<Trending | null>(null);
  useEffect(() => {
    let active = true;
    setTrending(null);
    call<Trending>("trending", { language })
      .then((value) => { if (active) setTrending(value); })
      .catch(() => { if (active) setTrending({ items: [], source: null }); });
    return () => { active = false; };
  }, [language, context.epoch, context.identity]);
  const trendingHero = trending?.items.find((item) => item.backdrop) ?? null;
  // A failed row may mean the server went offline; let the session show it.
  useEffect(() => {
    const failed = data?.continueWatching.error ?? data?.recentlyAdded.error;
    if (failed) context.fail(failed);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [data, trending]);
  // The room follows the hero's artwork; while the hero is unknown the page keeps the room it stands in.
  const heroArt = !data || !trending ? undefined : trendingHero ? { backdrop: trendingHero.backdrop, poster: trendingHero.poster }
    : data.hero ? { backdrop: data.hero.art, poster: data.hero.thumb } : null;
  useEnvironment(heroArt);
  return <>
    <h1 className="visually-hidden" tabIndex={-1}>{t("nav.home")}</h1>
    {error && <Problem error={error} retry={retry} />}
    {!data && !error && <Loading><span className="skeleton hero-skeleton" /><RowSkeleton wide /><RowSkeleton /></Loading>}
    {data && <>
      {!trending && <Loading><span className="skeleton hero-skeleton" /></Loading>}
      {trendingHero && <TrendingHero title={trendingHero} source={trending?.source ?? null} context={context} />}
      {trending && !trendingHero && data.hero && <Hero item={data.hero} context={context} />}
      <Row title={t("home.continue")} error={data.continueWatching.error} retry={retry} empty={data.continueWatching.items.length === 0}>
        {data.continueWatching.items.map((item) => <Card key={item.ratingKey} item={item} context={context} wide continueWatching />)}
      </Row>
      <Row title={t("home.recent")} error={data.recentlyAdded.error} retry={retry} empty={data.recentlyAdded.items.length === 0}>
        {data.recentlyAdded.items.map((item) => <Card key={item.ratingKey} item={item} context={context} />)}
      </Row>
      {data.recommendations.map((hub) => <Row key={hub.identifier || hub.title} title={hub.title}>
        {hub.items.map((item) => <Card key={item.ratingKey} item={item} context={context} />)}
      </Row>)}
    </>}
  </>;
}

/** A grid that loads further pages as its end comes into view. */
function PagedGrid({ fetch, resetKey, context, start = 0, onOpen, onTotal }: {
  fetch: (start: number, size: number) => Promise<Page>;
  resetKey: string;
  context: Context;
  start?: number;
  onOpen?: (item: Item) => (() => void) | undefined;
  onTotal?: (total: number | null) => void;
}) {
  const { t } = useI18n();
  const [items, setItems] = useState<Item[]>([]);
  const [next, setNext] = useState(start);
  const [total, setTotal] = useState<number | null>(null);
  const [error, setError] = useState<Failure | null>(null);
  const [loading, setLoading] = useState(false);
  const sentinel = useRef<HTMLDivElement>(null);
  const generation = useRef(0);
  const shown = useRef(false);
  const memory = `plexflix.grid.${resetKey}|${start}`;

  /** Loads from `from` until at least `target` items are there or the listing ends. */
  const load = useCallback(async (from: number, replace: boolean, target = PAGE) => {
    const current = ++generation.current;
    setLoading(true);
    setError(null);
    let loaded: Item[] = [];
    let position = from;
    try {
      for (;;) {
        const page = await fetch(position, Math.min(200, Math.max(PAGE, target - loaded.length)));
        if (current !== generation.current) return;
        loaded = [...loaded, ...page.items];
        position += page.items.length;
        const end = page.items.length === 0 || (page.total != null && position >= page.total);
        setTotal(page.total ?? (end ? position : null));
        onTotal?.(page.total ?? null);
        if (end || loaded.length >= target) break;
      }
      // A title added or removed while paging shifts later pages; keep each item once.
      setItems((previous) => unique(replace ? loaded : [...previous, ...loaded]));
      setNext(position + (loaded.length === 0 ? PAGE : 0));
      if (!shown.current) { shown.current = true; requestAnimationFrame(() => context.ready()); }
    } catch (failure) {
      if (current === generation.current) setError(context.fail(failure));
    } finally {
      if (current === generation.current) setLoading(false);
    }
  }, [fetch, context, onTotal]);

  useEffect(() => {
    setItems([]);
    setTotal(null);
    setNext(start);
    const saved = Number(sessionStorage.getItem(memory) ?? 0) || 0;
    void load(start, true, Math.min(RESTORE_LIMIT, Math.max(PAGE, saved)));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [resetKey, start, context.epoch, context.changed]);

  useEffect(() => { if (items.length) sessionStorage.setItem(memory, String(items.length)); }, [items.length, memory]);

  const done = total != null && next >= total;
  useEffect(() => {
    const element = sentinel.current;
    if (!element || done || loading || error) return;
    const observer = new IntersectionObserver((entries) => {
      if (entries.some((entry) => entry.isIntersecting)) void load(next, false);
    }, { rootMargin: "800px" });
    observer.observe(element);
    return () => observer.disconnect();
  }, [done, loading, error, next, load]);

  return <>
    {items.length === 0 && loading && !error && <Loading><GridSkeleton /></Loading>}
    <div className="grid" data-nav-group="grid">
      {items.map((item, index) => <Card key={`${item.ratingKey}-${index}`} item={item} context={context} onOpen={onOpen?.(item)} />)}
    </div>
    {error && <Problem error={error} retry={() => void load(next, items.length === 0)} />}
    {!error && loading && items.length > 0 && <p className="muted small" role="status">{t("common.loading")}</p>}
    {!error && !loading && done && items.length === 0 && <Empty>{t("library.empty")}</Empty>}
    <div ref={sentinel} className="sentinel" />
  </>;
}

type LibraryTab = "overview" | "all" | "collections";
type LibraryState = { tab: LibraryTab; browse: Browse; start: number; chosen: boolean };

export function LibraryView({ context, library }: { context: Context; library?: Library }) {
  const { t, language } = useI18n();
  const section = library?.id ?? "";
  const video = library && (library.kind === "movie" || library.kind === "show");
  const [state, setState] = useRemembered<LibraryState>(`plexflix.library.${section}`, {
    tab: "overview", browse: { sort: "titleSort", genre: null, unwatched: false }, start: 0, chosen: false,
  });
  const { tab, browse, start } = state;
  const [filters, setFilters] = useState<Filters | null>(null);
  const [hubs, setHubs] = useState<Hub[] | null>(null);
  const [hubError, setHubError] = useState<Failure | null>(null);
  const [total, setTotal] = useState<number | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEnvironment(null, { route: ROUTE_ENVIRONMENTS.libraries });

  useEffect(() => {
    if (!video) { context.ready(); return; }
    let active = true;
    call<Filters>("library_filters", { section, browse })
      .then((value) => { if (active) setFilters(value); })
      .catch(() => { if (active) setFilters(null); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [section, browse, video, context.epoch]);

  useEffect(() => {
    if (!video || tab !== "overview") return;
    let active = true;
    setHubError(null);
    call<Hub[]>("library_hubs", { section }).then((value) => {
      if (!active) return;
      setHubs(value);
      // A server without a library home opens the full listing instead.
      if (value.length === 0 && !state.chosen) setState((previous) => ({ ...previous, tab: "all" }));
      else context.ready();
    }).catch((failure) => { if (active) setHubError(context.fail(failure)); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [section, tab, video, attempt, context.epoch, context.changed]);

  const fetchItems = useCallback((from: number, size: number) =>
    call<Page>("library_items", { section, browse, start: from, size }), [section, browse]);
  const fetchCollections = useCallback((from: number, size: number) =>
    call<Page>("library_collections", { section, start: from, size }), [section]);

  if (!library) return <Empty>{t("library.empty")}</Empty>;

  const letters = browse.sort === "titleSort" ? filters?.letters ?? [] : [];
  function jump(index: number) {
    setState((previous) => ({ ...previous, start: letters.slice(0, index).reduce((sum, letter) => sum + (letter.size ?? 0), 0) }));
  }
  function update(change: Partial<Browse>) {
    setState((previous) => ({ ...previous, start: 0, browse: { ...previous.browse, ...change } }));
  }
  function choose(next: LibraryTab) {
    setState((previous) => ({ ...previous, tab: next, chosen: true }));
  }
  const tabs: [LibraryTab, string][] = [["overview", t("library.overview")], ["all", t("library.all")], ["collections", t("library.collections")]];

  return <section className="library">
    <div className="heading">
      <div>
        <h1 tabIndex={-1}>{library.title}</h1>
        {tab === "all" && total != null && <p className="muted count">{t("library.count", { n: total.toLocaleString(language) })}</p>}
      </div>
      {video && <div className="tabs" role="tablist">
        {tabs.map(([name, label]) => <button key={name} role="tab" aria-selected={tab === name}
          className={tab === name ? "tab active" : "tab"} onClick={() => choose(name)}>{label}</button>)}
      </div>}
    </div>
    {!video && <Empty>{t("library.notVideo")}</Empty>}
    {video && tab === "overview" && <>
      {hubError && <Problem error={hubError} retry={() => setAttempt((value) => value + 1)} />}
      {!hubs && !hubError && <Loading><RowSkeleton /><RowSkeleton /></Loading>}
      {hubs?.length === 0 && <Empty>{t("library.hubsEmpty")}</Empty>}
      {hubs?.map((hub) => <Row key={hub.identifier || hub.title} title={hub.title}>
        {hub.items.map((item) => <Card key={item.ratingKey} item={item} context={context} />)}
      </Row>)}
    </>}
    {video && tab === "all" && <>
      <div className="filters">
        <label>{t("library.sort")}
          <select value={browse.sort} onChange={(event) => update({ sort: event.target.value })}>
            {SORTS.map((sort) => <option key={sort} value={sort}>{t(`sort.${sort}` as Parameters<Translate>[0])}</option>)}
          </select>
        </label>
        <label>{t("library.genre")}
          <select value={browse.genre ?? ""} onChange={(event) => update({ genre: event.target.value || null })}>
            <option value="">{t("library.allGenres")}</option>
            {filters?.genres.filter((genre: Choice) => genre.key).map((genre) => <option key={genre.key} value={genre.key!}>{genre.title}</option>)}
          </select>
        </label>
        <label className="check"><input type="checkbox" checked={browse.unwatched} onChange={(event) => update({ unwatched: event.target.checked })} />{t("library.unwatched")}</label>
      </div>
      <div className="browse">
        <div className="browse-grid">
          <PagedGrid fetch={fetchItems} resetKey={`${section}|${JSON.stringify(browse)}`} context={context} start={start} onTotal={setTotal} />
        </div>
        {letters.length > 0 && <nav className="letters" aria-label={t("library.letters")}>
          {letters.map((letter, index) => <button key={letter.title} className="letter" onClick={() => jump(index)}>{letter.title}</button>)}
        </nav>}
      </div>
    </>}
    {video && tab === "collections" && <PagedGrid fetch={fetchCollections} resetKey={`${section}|collections`} context={context}
      onOpen={(item) => item.ratingKey ? () => context.open({ name: "collection", key: item.ratingKey!, title: item.title }) : undefined} />}
  </section>;
}

export function CollectionView({ context, collection, title }: { context: Context; collection: string; title: string }) {
  const fetch = useCallback((from: number, size: number) =>
    call<Page>("collection_items", { key: collection, start: from, size }), [collection]);
  useEnvironment(null, { route: ROUTE_ENVIRONMENTS.libraries });
  return <section>
    <h1 tabIndex={-1}>{title}</h1>
    <PagedGrid fetch={fetch} resetKey={collection} context={context} />
  </section>;
}

/** A synopsis cut to a few lines that expands in place. */
function Synopsis({ text }: { text: string }) {
  const { t } = useI18n();
  const paragraph = useRef<HTMLParagraphElement>(null);
  const [open, setOpen] = useState(false);
  const [overflow, setOverflow] = useState(false);
  useLayoutEffect(() => {
    const element = paragraph.current;
    if (!element) return;
    const measure = () => setOverflow(element.scrollHeight > element.clientHeight + 2);
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    return () => observer.disconnect();
  }, [text, open]);
  return <div className="synopsis">
    <p ref={paragraph} className={open ? "summary open" : "summary"} id="synopsis">{text}</p>
    {(overflow || open) && <button className="text-button" aria-expanded={open} aria-controls="synopsis" onClick={() => setOpen(!open)}>
      {open ? t("common.less") : t("common.more")}
    </button>}
  </div>;
}

const EXTRA_KINDS = ["trailer", "behindTheScenes", "deletedScene", "featurette", "interview", "sceneOrSample", "short"];

function Extra({ item }: { item: Item }) {
  const { t } = useI18n();
  const kind = item.subtype && EXTRA_KINDS.includes(item.subtype) ? item.subtype : "clip";
  return <div className="extra" tabIndex={0} data-nav title={t("details.playPending")}>
    <span className="poster wide-ratio">
      {item.thumb ? <img loading="lazy" alt="" src={artwork(item.thumb, 320, 180)} /> : <span className="placeholder" aria-hidden="true">▶</span>}
    </span>
    <span className="card-title">{item.title}</span>
    <span className="card-subtitle">{[t(`extra.${kind}` as Parameters<Translate>[0]), minutes(item.duration) > 0 && t("details.minutes", { n: minutes(item.duration) })].filter(Boolean).join(" · ")}</span>
  </div>;
}

function NextUp({ episode, context }: { episode: Item; context: Context }) {
  const { t } = useI18n();
  const key = episode.ratingKey;
  const progress = episode.viewOffset && episode.duration ? Math.min(100, (episode.viewOffset / episode.duration) * 100) : 0;
  return <button className="next-up" data-key={key ? `next-${key}` : undefined} disabled={!key} onClick={() => key && context.open({ name: "details", key })}>
    <span className="next-thumb">
      {episode.thumb ? <img alt="" src={artwork(episode.thumb, 240, 135)} /> : <span className="thumb-placeholder" />}
      {progress > 0 && <span className="progress"><span style={{ width: `${progress}%` }} /></span>}
    </span>
    <span>
      <small>{t("details.nextUp")}</small>
      <strong>{episodeLabel(episode, t)}</strong>
    </span>
  </button>;
}

export function DetailsView({ context, itemKey, onAction }: { context: Context; itemKey: string; onAction: (item: Item, action: MenuAction) => void }) {
  const { t, language } = useI18n();
  const { data, error, retry } = useLoad(() => call<Details>("details", { key: itemKey }), [itemKey], context);
  const item = data?.item;
  useEnvironment(item ? { backdrop: item.art, poster: item.type === "episode" ? item.thumb : item.thumb ?? item.parentThumb } : error ? null : undefined, { posterOnStage: false });
  if (error) return <Problem error={error} retry={retry} />;
  if (!data || !item) return <Loading><div className="details-skeleton"><span className="skeleton details-poster-skeleton" /><span className="skeleton skeleton-lines" /></div></Loading>;
  const { children, similar, extras, nextUp } = data;
  const isWatched = watched(item);
  const left = item.viewOffset && item.duration ? minutes(item.duration - item.viewOffset) : 0;
  const title = item.title;
  const released = item.originallyAvailableAt && !Number.isNaN(Date.parse(item.originallyAvailableAt))
    ? new Date(item.originallyAvailableAt).toLocaleDateString(language, { year: "numeric", month: "long", day: "numeric" }) : null;
  const meta = [
    item.type === "season" && item.parentTitle,
    item.type === "episode" && item.grandparentTitle,
    item.type === "episode" && item.parentIndex != null && item.index != null && `${t("details.season", { n: item.parentIndex })} · ${t("details.episode", { n: item.index })}`,
    item.year,
    item.contentRating,
    minutes(item.duration) > 0 && t("details.minutes", { n: minutes(item.duration) }),
    item.type === "show" && item.childCount && t("details.seasonsCount", { n: item.childCount }),
    item.leafCount && item.type !== "episode" && t("details.episodesCount", { n: item.leafCount }),
    item.leafCount && item.type !== "episode" && item.leafCount > (item.viewedLeafCount ?? 0) && (item.viewedLeafCount ?? 0) > 0
      && t("details.unwatchedCount", { n: item.leafCount - (item.viewedLeafCount ?? 0) }),
  ].filter(Boolean).join(" · ");
  const badges = [...qualityBadges(item), ...(item.versions.length > 1 ? [`${item.versions.length} ${t("details.versions")}`] : [])];
  const facts: [string, string][] = [
    [t("library.genre"), item.genres.map((genre) => genre.tag).join(", ")],
    [t("details.director"), item.directors.map((director) => director.tag).join(", ")],
    [t("details.writer"), item.writers.map((writer) => writer.tag).join(", ")],
    [t("details.studio"), item.studio ?? ""],
    [t("details.country"), item.countries.map((country) => country.tag).join(", ")],
    [t("details.released"), released ?? ""],
    [t("details.rating"), [item.audienceRating != null && `★ ${item.audienceRating.toFixed(1)}`, item.rating != null && item.rating.toFixed(1)].filter(Boolean).join(" · ")],
  ];
  const poster = item.type === "episode" ? item.thumb : item.thumb ?? item.parentThumb;

  return <article className="details">
    <div className="details-head">
      {poster ? <img className={item.type === "episode" ? "details-poster still" : "details-poster"} alt=""
        src={artwork(poster, 300, item.type === "episode" ? 169 : 450)} /> : <span className="details-poster placeholder" aria-hidden="true">{title.slice(0, 1)}</span>}
      <div className="details-main">
        <h1 tabIndex={-1} className="details-title"><TitleLogo item={item} title={title} /></h1>
        {item.originalTitle && item.originalTitle !== item.title && <p className="muted">{item.originalTitle}</p>}
        <p className="meta">{meta}</p>
        {badges.length > 0 && <ul className="badges" aria-label={t("details.versions")}>{badges.map((badge) => <li key={badge}>{badge}</li>)}</ul>}
        {item.tagline && <p className="tagline">{item.tagline}</p>}
        <div className="actions">
          {(playable(item) || item.type === "show" || item.type === "season") &&
            <button disabled title={t("details.playPending")} aria-describedby="play-pending">
              ▶ {left > 0 ? `${t("details.resume")} · ${t("details.left", { n: left })}` : t("details.play")}
            </button>}
          <button className="quiet" onClick={() => onAction(item, isWatched ? "unwatched" : "watched")}>
            {isWatched ? t("details.markUnwatched") : t("details.markWatched")}
          </button>
          {item.grandparentRatingKey && <button className="quiet" onClick={() => onAction(item, "show")}>{t("details.goToShow")}</button>}
          {item.type === "episode" && item.parentRatingKey && <button className="quiet" onClick={() => onAction(item, "season")}>{t("details.goToSeason")}</button>}
        </div>
        <p id="play-pending" className="muted small">{t("details.playPending")}</p>
        {nextUp && <NextUp episode={nextUp} context={context} />}
        {item.summary && <Synopsis text={item.summary} />}
        <dl className="facts">
          {facts.filter(([, value]) => value).map(([label, value]) => <div key={label}><dt>{label}</dt><dd>{value}</dd></div>)}
        </dl>
      </div>
    </div>
    {item.type === "show" && children.length > 0 && <Row title={t("details.seasons")}>
      {children.map((season) => <Card key={season.ratingKey} item={season} context={context} />)}
    </Row>}
    {item.type === "season" && children.length > 0 && <section className="episodes">
      <h2>{t("details.episodes")}</h2>
      <ol data-nav-group="list">
        {children.map((episode) => <li key={episode.ratingKey}>
          <button className={episode.ratingKey === nextUp?.ratingKey ? "episode next" : "episode"} data-key={episode.ratingKey ?? undefined} data-nav
            onClick={() => episode.ratingKey && context.open({ name: "details", key: episode.ratingKey })}
            onContextMenu={(event) => { event.preventDefault(); context.menu(episode, { x: event.clientX, y: event.clientY }); }}
            onKeyDown={(event) => {
              if (event.key === "ContextMenu" || (event.shiftKey && event.key === "F10")) {
                event.preventDefault();
                const box = event.currentTarget.getBoundingClientRect();
                context.menu(episode, { x: box.left + 12, y: box.top + 24 });
              }
            }}>
            <span className="episode-thumb">
              {episode.thumb ? <img loading="lazy" alt="" src={artwork(episode.thumb, 240, 135)} /> : <span className="thumb-placeholder" />}
              {episode.viewOffset && episode.duration && !watched(episode)
                ? <span className="progress"><span style={{ width: `${Math.min(100, (episode.viewOffset / episode.duration) * 100)}%` }} /></span> : null}
            </span>
            <span>
              <strong>{episode.index != null ? `${episode.index}. ` : ""}{episode.title}</strong>
              <small>{[minutes(episode.duration) > 0 && t("details.minutes", { n: minutes(episode.duration) }), watched(episode) && "✓"].filter(Boolean).join(" · ")}</small>
              {episode.summary && <span className="episode-summary">{episode.summary}</span>}
            </span>
          </button>
        </li>)}
      </ol>
    </section>}
    {item.cast.length > 0 && <Row title={t("details.cast")}>
      {item.cast.slice(0, 40).map((person, index) => {
        const id = person.id;
        const body = <>
          {person.thumb ? <img loading="lazy" alt="" src={artwork(person.thumb, 160, 160)} /> : <span className="avatar">{person.tag.slice(0, 1)}</span>}
          <strong>{person.tag}</strong>
          {person.role && <small>{person.role}</small>}
        </>;
        return id
          ? <button className="person" key={`${id}-${index}`} data-key={`person-${id}`} data-nav
            onClick={() => context.open({ name: "person", id, title: person.tag, thumb: person.thumb })}>{body}</button>
          : <div className="person" key={`${person.tag}-${index}`}>{body}</div>;
      })}
    </Row>}
    {extras.length > 0 && <Row title={t("details.extras")}>
      {extras.map((extra) => <Extra key={extra.ratingKey} item={extra} />)}
    </Row>}
    {item.versions.length > 0 && <section className="versions">
      <h2>{t("details.versions")}</h2>
      <ul>
        {item.versions.map((version, index) => <li key={version.id ?? index}>
          {[version.videoResolution && (/^\d+$/.test(version.videoResolution) ? `${version.videoResolution}p` : version.videoResolution.toUpperCase()),
            version.videoDynamicRange, version.videoCodec?.toUpperCase(), version.audioCodec?.toUpperCase(),
            version.audioChannels && `${version.audioChannels} ch`, version.container?.toUpperCase(),
            version.bitrate && `${(version.bitrate / 1000).toFixed(1)} Mbit/s`].filter(Boolean).join(" · ")}
        </li>)}
      </ul>
    </section>}
    {similar.length > 0 && <Row title={t("details.similar")}>
      {similar.map((other) => <Card key={other.ratingKey} item={other} context={context} />)}
    </Row>}
  </article>;
}

export function PersonView({ context, id, title, thumb }: { context: Context; id: string; title: string; thumb: string | null }) {
  const { t } = useI18n();
  const { data, error, retry } = useLoad(() => call<Credits[]>("person", { id }), [id], context);
  // The person page stands in the room it was opened from.
  useEnvironment(null);
  return <section className="person-page">
    <div className="person-head">
      {thumb ? <img className="portrait" alt="" src={artwork(thumb, 240, 240)} /> : <span className="portrait avatar">{title.slice(0, 1)}</span>}
      <div>
        <h1 tabIndex={-1}>{title}</h1>
        <p className="muted">{t("person.biography")}</p>
      </div>
    </div>
    {error && <Problem error={error} retry={retry} />}
    {!data && !error && <Loading><RowSkeleton /></Loading>}
    {data?.length === 0 && <Empty>{t("person.none", { name: title })}</Empty>}
    {data?.map((credits) => <section key={credits.library}>
      <h2>{t("person.credits")} · {credits.title}</h2>
      <div className="grid" data-nav-group="grid">
        {credits.items.map((item) => <Card key={item.ratingKey} item={item} context={context} />)}
      </div>
    </section>)}
  </section>;
}

/** A Seerr title as a poster card with its request status; opens the request page. */
function RequestCard({ title, context }: { title: RequestTitle; context: Context }) {
  const { t } = useI18n();
  const badge = requestBadge(title);
  const status = badge ? t(`request.badge.${badge}` as Parameters<Translate>[0]) : "";
  const kind = t(title.mediaType === "movie" ? "request.movie" : "request.tv");
  return <button className="card-item" data-key={`request-${title.mediaType}-${title.id}`}
    aria-label={[title.title, title.year, kind, status].filter(Boolean).join(", ")}
    onClick={() => context.open({ name: "request", mediaType: title.mediaType, id: title.id, title: title.title })}>
    <span className="poster" style={{ aspectRatio: "200 / 300" }}>
      {title.poster ? <img loading="lazy" decoding="async" alt="" src={artwork(title.poster, 200, 300)} />
        : <span className="placeholder" aria-hidden="true">{title.title.slice(0, 1)}</span>}
      {badge && <span className={`request-badge ${badge}`} aria-hidden="true">{status}</span>}
    </span>
    <span className="card-title">{title.title}</span>
    <span className="card-subtitle">{[title.year, kind].filter(Boolean).join(" · ")}</span>
  </button>;
}

/** The Discover hero: the first trending title with a backdrop. */
function TrendingHero({ title, source, context }: { title: RequestTitle; source: TrendingSource | null; context: Context }) {
  const { t } = useI18n();
  const meta = [title.year, t(title.mediaType === "movie" ? "request.movie" : "request.tv")].filter(Boolean).join(" · ");
  const libraryKey = title.libraryKey;
  return <section className="hero" aria-label={t("discover.trending")}>
    <div className="hero-body">
      <p className="eyebrow">{source === "plexDiscover" ? `${t("discover.trending")} · ${t("discover.fromPlex")}` : t("discover.trending")}</p>
      <h2 className="hero-title">{title.title}</h2>
      <p className="meta">{meta}</p>
      <RequestStatus value={title} />
      {title.overview && <p className="hero-summary">{title.overview}</p>}
      <div className="actions">
        <button data-key={`hero-request-${title.mediaType}-${title.id}`}
          onClick={() => context.open({ name: "request", mediaType: title.mediaType, id: title.id, title: title.title })}>{t("home.details")}</button>
        {libraryKey && <button className="quiet" onClick={() => context.open({ name: "details", key: libraryKey })}>{t("request.openInPlex")}</button>}
      </div>
    </div>
  </section>;
}

/** Discover: trending hero, popular films and My Requests from the connected Seerr. */
export function DiscoverView({ context }: { context: Context }) {
  const { t, language } = useI18n();
  const { data, error, retry } = useLoad(() => call<Discover>("seerr_discover", { language }), [language], context);
  const hero = data?.trending.items.find((item) => item.backdrop) ?? null;
  // Discover keeps its route room; only the stage image and its scrim follow the hero.
  useEnvironment(hero ? { backdrop: hero.backdrop, poster: hero.poster } : data || error ? null : undefined, { route: ROUTE_ENVIRONMENTS.discover });
  const rows: [string, "trending" | "popular" | "requests", Parameters<Translate>[0]][] = [
    [t("discover.trending"), "trending", "discover.emptyTrending"],
    [t("discover.popular"), "popular", "discover.emptyPopular"],
    [t("discover.requests"), "requests", "discover.emptyRequests"],
  ];
  return <section className="discover">
    <h1 tabIndex={-1}>{t("nav.discover")}</h1>
    <p className="muted">{t("discover.intro")}</p>
    {error && <Problem error={error} retry={retry} />}
    {!data && !error && <Loading><RowSkeleton /><RowSkeleton /><RowSkeleton /></Loading>}
    {hero && <TrendingHero title={hero} source={data?.trendingSource ?? null} context={context} />}
    {data && rows.map(([title, key, empty], index) => data[key].error?.code === "seerrNotConfigured"
      // Without a Requests connection the section says where its content comes from.
      ? <section key={key} className="row">
        <h2>{title}</h2>
        <div className="source-state">
          <p>{t("discover.notConnected")}</p>
          {rows.findIndex(([, other]) => data[other].error?.code === "seerrNotConfigured") === index &&
            <button className="quiet" onClick={() => context.open({ name: "settings", section: "connections" })}>{t("discover.openSettings")}</button>}
        </div>
      </section>
      : <Row key={key} title={key === "trending" && data.trendingSource === "plexDiscover" ? `${title} · ${t("discover.fromPlex")}` : title}
        error={data[key].error} retry={retry} empty={data[key].items.length === 0} emptyText={t(empty)}>
        {data[key].items.map((item) => <RequestCard key={`${item.mediaType}-${item.id}`} title={item} context={context} />)}
      </Row>)}
  </section>;
}

/** Status chip of a title or season, or nothing when it can still be requested. */
function RequestStatus({ value }: { value: Parameters<typeof requestBadge>[0] }) {
  const { t } = useI18n();
  const badge = requestBadge(value);
  return badge ? <span className={`request-status ${badge}`}>{t(`request.badge.${badge}` as Parameters<Translate>[0])}</span> : null;
}

function seasonLabel(season: RequestSeason, t: Translate) {
  return season.number === 0 ? t("request.specials") : season.name || t("details.season", { n: season.number });
}

/** The request page of a Seerr title: status, request flow, cast and similar titles. */
export function RequestView({ context, mediaType, id, title }: { context: Context; mediaType: MediaType; id: number; title: string }) {
  const { t, language } = useI18n();
  const [version, setVersion] = useState(0);
  const { data, error, retry } = useLoad(() => call<TitlePage>("seerr_title", { mediaType, id, language }), [mediaType, id, language, version], context);
  const [selected, setSelected] = useState<number[]>([]);
  const [confirming, setConfirming] = useState(false);
  const [sending, setSending] = useState(false);
  const [result, setResult] = useState<{ text: string } | { error: Failure } | null>(null);
  const detail = data?.detail;
  useEnvironment(detail ? { backdrop: detail.backdrop, poster: detail.poster } : error ? null : undefined, { posterOnStage: false });
  // After a reload only seasons that are still open stay selected.
  useEffect(() => {
    if (!detail) return;
    const open = new Set(requestableSeasons(detail.seasons));
    setSelected((previous) => previous.filter((number) => open.has(number)));
  }, [detail]);

  if (error?.code === "seerrNotConfigured") return <section className="details">
    <h1 tabIndex={-1}>{title}</h1>
    <div className="source-state">
      <p>{t("discover.notConnected")}</p>
      <button className="quiet" onClick={() => context.open({ name: "settings", section: "connections" })}>{t("discover.openSettings")}</button>
    </div>
  </section>;
  if (error) return <Problem error={error} retry={retry} />;
  if (!data || !detail) return <Loading><div className="details-skeleton"><span className="skeleton details-poster-skeleton" /><span className="skeleton skeleton-lines" /></div></Loading>;

  const series = detail.mediaType === "tv";
  const open = requestableSeasons(detail.seasons);
  const quota = data.quota;
  const limited = quota?.restricted ?? false;
  const canSend = detail.requestable && !limited && !sending && (!series || selected.length > 0);
  const meta = [
    detail.year,
    t(series ? "request.tv" : "request.movie"),
    !series && detail.runtime && t("details.minutes", { n: detail.runtime }),
    series && detail.seasons.some((season) => season.number > 0) && t("details.seasonsCount", { n: detail.seasons.filter((season) => season.number > 0).length }),
    detail.genres.slice(0, 3).join(", "),
  ].filter(Boolean).join(" · ");

  async function submit() {
    setSending(true);
    setResult(null);
    try {
      const outcome = await call<Outcome>("seerr_request", { mediaType, id, seasons: series ? selected : [] });
      setResult({ text: outcome.kind === "created"
        ? t("request.sent", { state: t(`request.state.${outcome.state}` as Parameters<Translate>[0]) }) : t("request.nothing") });
      setSelected([]);
      setVersion((value) => value + 1);
    } catch (failure) {
      const reason = asFailure(failure);
      setResult({ error: reason });
      // The status may have changed on the server; show what Seerr knows now.
      if (reason.code === "seerrDuplicate" || reason.code === "seerrRequestUnclear") setVersion((value) => value + 1);
    } finally {
      setSending(false);
      setConfirming(false);
    }
  }

  return <article className="details request-page">
    <div className="details-head">
      {detail.poster ? <img className="details-poster" alt="" src={artwork(detail.poster, 300, 450)} />
        : <span className="details-poster placeholder" aria-hidden="true">{(detail.title || title).slice(0, 1)}</span>}
      <div className="details-main">
        <p className="eyebrow">{t("request.eyebrow")}</p>
        <h1 tabIndex={-1} className="details-title">{detail.title || title}</h1>
        <p className="meta">{meta}</p>
        <RequestStatus value={detail} />
        {detail.tagline && <p className="tagline">{detail.tagline}</p>}
        <div className="actions">
          {detail.libraryKey && <button onClick={() => detail.libraryKey && context.open({ name: "details", key: detail.libraryKey })}>{t("request.openInPlex")}</button>}
          {!series && detail.requestable && !confirming &&
            <button className={detail.libraryKey ? "quiet" : undefined} disabled={!canSend} onClick={() => { setResult(null); setConfirming(true); }}>
              {t("request.requestMovie")}</button>}
          {series && detail.requestable && !confirming &&
            <button className={detail.libraryKey ? "quiet" : undefined} disabled={!canSend} onClick={() => { setResult(null); setConfirming(true); }}>
              {selected.length > 0 ? t("request.requestSeasons", { n: selected.length }) : t("request.chooseSeasons")}</button>}
        </div>
        {confirming && <div className="state warn request-confirm" role="group" aria-label={t("request.confirm", { title: detail.title })}>
          <p>{t("request.confirm", { title: detail.title })}</p>
          {series && <p className="muted small">{selected.map((number) => seasonLabel(detail.seasons.find((season) => season.number === number)!, t)).join(", ")}</p>}
          <div className="actions">
            <button autoFocus disabled={!canSend} onClick={() => void submit()}>{sending ? t("request.sending") : t("request.send")}</button>
            <button className="quiet" disabled={sending} onClick={() => setConfirming(false)}>{t("common.cancel")}</button>
          </div>
        </div>}
        {sending && <p className="muted small" role="status">{t("request.sending")}</p>}
        {result && ("text" in result
          ? <p className="state ok" role="status">{result.text}</p>
          : <p className="state error" role="alert">{describe(t, result.error)}</p>)}
        {!detail.requestable && !detail.libraryKey && <p className="muted small">{t(series ? "request.notRequestable.tv" : "request.notRequestable.movie")}</p>}
        {quota && limited && <p className="muted small">{t("request.quotaUsed")}</p>}
        {quota && !limited && quota.limit != null && quota.remaining != null &&
          <p className="muted small">{t("request.quota", { remaining: quota.remaining, limit: quota.limit, days: quota.days ?? "" })}</p>}
        {detail.overview && <Synopsis text={detail.overview} />}
      </div>
    </div>
    {series && detail.seasons.length > 0 && <section className="request-seasons">
      <h2>{t("request.seasons")}</h2>
      {open.length > 1 && <label className="check season-all">
        <input type="checkbox" checked={open.every((number) => selected.includes(number))} disabled={limited || sending}
          onChange={(event) => setSelected(event.target.checked ? open : [])} />{t("request.allSeasons")}
      </label>}
      <ul>
        {detail.seasons.map((season) => <li key={season.number}>
          <label className={season.requestable ? "check" : "check disabled"}>
            <input type="checkbox" disabled={!season.requestable || limited || sending} checked={selected.includes(season.number)}
              onChange={() => setSelected((previous) => toggleSeason(previous, season.number, detail.seasons))} />
            <span>{seasonLabel(season, t)}</span>
            {season.episodes != null && <small className="muted">{t("details.episodesCount", { n: season.episodes })}</small>}
          </label>
          <RequestStatus value={{ availability: season.availability, request: season.request, presence: "unknown" }} />
        </li>)}
      </ul>
    </section>}
    {detail.cast.length > 0 && <Row title={t("details.cast")}>
      {detail.cast.map((person, index) => <div className="person" key={`${person.name}-${index}`}>
        {person.photo ? <img loading="lazy" alt="" src={artwork(person.photo, 160, 160)} /> : <span className="avatar">{person.name.slice(0, 1)}</span>}
        <strong>{person.name}</strong>
        {person.character && <small>{person.character}</small>}
      </div>)}
    </Row>}
    {data.similar.length > 0 && <Row title={t("details.similar")}>
      {data.similar.map((other) => <RequestCard key={`${other.mediaType}-${other.id}`} title={other} context={context} />)}
    </Row>}
  </article>;
}

export function SearchView({ context }: { context: Context }) {
  const { t, language } = useI18n();
  const [query, setQuery] = useState(() => sessionStorage.getItem("plexflix.search") ?? "");
  const [hubs, setHubs] = useState<Hub[] | null>(null);
  const [error, setError] = useState<Failure | null>(null);
  const [loading, setLoading] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const [requests, setRequests] = useState<RequestTitle[] | null>(null);
  const [requestError, setRequestError] = useState<Failure | null>(null);
  const shown = useRef(false);

  useEnvironment(null, { route: ROUTE_ENVIRONMENTS.search });
  // Requests results come from Seerr on their own; a Seerr error never hides the Plex results.
  useEffect(() => {
    const text = query.trim();
    setRequestError(null);
    if (!text) { setRequests(null); return; }
    let active = true;
    const timer = setTimeout(() => {
      call<RequestTitle[]>("seerr_search", { query: text, language })
        .then((value) => { if (active) setRequests(value); })
        .catch((failure) => {
          if (!active) return;
          const reason = asFailure(failure);
          setRequests(null);
          if (reason.code !== "seerrNotConfigured") setRequestError(reason);
        });
    }, 300);
    return () => { active = false; clearTimeout(timer); };
  }, [query, attempt, language, context.identity]);
  useEffect(() => {
    sessionStorage.setItem("plexflix.search", query);
    const text = query.trim();
    if (!text) { setHubs(null); setLoading(false); if (!shown.current) { shown.current = true; context.ready(); } return; }
    let active = true;
    setLoading(true);
    const timer = setTimeout(() => {
      setError(null);
      call<Hub[]>("search", { query: text })
        .then((value) => {
          if (!active) return;
          setHubs(value);
          if (!shown.current) { shown.current = true; context.ready(); }
        })
        .catch((failure) => { if (active) setError(context.fail(failure)); })
        .finally(() => { if (active) setLoading(false); });
    }, 300);
    return () => { active = false; clearTimeout(timer); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [query, attempt, context.epoch, context.changed]);

  const ordered = hubs ? searchOrder(hubs) : null;
  const top = ordered ? exactMatch(ordered.flatMap((hub) => hub.items), query) : null;
  const input = useRef<HTMLInputElement>(null);
  const results = useRef<HTMLDivElement>(null);
  const heading = (hub: Hub) => {
    const known: Record<string, Parameters<Translate>[0]> = { movie: "search.movies", show: "search.shows", season: "search.seasons", episode: "search.episodes" };
    return known[hub.kind] ? t(known[hub.kind]) : hub.title;
  };
  const count = ordered?.reduce((sum, hub) => sum + hub.items.length, 0) ?? 0;

  function onKey(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key === "Escape" && query) { event.preventDefault(); setQuery(""); }
    else if (event.key === "ArrowDown") {
      const first = results.current?.querySelector<HTMLElement>(".card-item");
      if (first) { event.preventDefault(); first.focus(); }
    } else if (event.key === "Enter") {
      const target = top ?? ordered?.[0]?.items[0];
      if (target?.ratingKey) { event.preventDefault(); context.open({ name: "details", key: target.ratingKey }); }
    }
  }

  return <section className="search">
    <h1 className="visually-hidden" tabIndex={-1}>{t("nav.search")}</h1>
    <div className="search-field">
      <input ref={input} className="search-box" type="search" autoFocus value={query} placeholder={t("search.placeholder")}
        aria-label={t("nav.search")} aria-describedby="search-help" onChange={(event) => setQuery(event.target.value)} onKeyDown={onKey} />
      {loading && <span className="spinner" aria-hidden="true" />}
    </div>
    <p id="search-help" className="muted small">{t("search.keys")}</p>
    {error && <Problem error={error} retry={() => setAttempt((value) => value + 1)} />}
    {!query.trim() && <p className="muted">{t("search.hint")}</p>}
    {loading && !hubs && <Loading><RowSkeleton /></Loading>}
    {ordered && ordered.length === 0 && !loading && !requests?.length && <Empty>{t("search.none", { query: query.trim() })}</Empty>}
    {ordered && count > 0 && <p className="visually-hidden" role="status">{t("search.count", { n: count })}</p>}
    <div ref={results} className={loading ? "results stale" : "results"}>
      {top && <section className="top-result">
        <h2>{t("search.top")}</h2>
        <TopResult item={top} context={context} />
      </section>}
      {ordered?.map((hub) => <Row key={`${hub.kind}-${hub.title}`} title={`${heading(hub)} · ${hub.items.length}`}>
        {hub.items.map((item) => <Card key={item.ratingKey} item={item} context={context} wide={item.type === "episode"} />)}
      </Row>)}
      {query.trim() && (requestError || (requests && requests.length > 0)) &&
        <Row title={requests?.length ? `${t("search.requests")} · ${requests.length}` : t("search.requests")}
          error={requestError ?? undefined} retry={() => setAttempt((value) => value + 1)}>
          {requests?.map((item) => <RequestCard key={`${item.mediaType}-${item.id}`} title={item} context={context} />)}
        </Row>}
    </div>
  </section>;
}

/** The exact title match, larger, with its summary. */
function TopResult({ item, context }: { item: Item; context: Context }) {
  const { t } = useI18n();
  const key = item.ratingKey;
  const meta = [item.year, item.type === "movie" ? t("search.movie") : item.type === "show" ? t("search.show") : null,
    item.contentRating].filter(Boolean).join(" · ");
  return <button className="top-card" data-key={key ? `top-${key}` : undefined} disabled={!key}
    onClick={() => key && context.open({ name: "details", key })}
    onContextMenu={(event) => { event.preventDefault(); context.menu(item, { x: event.clientX, y: event.clientY }); }}>
    <span className="poster">{item.thumb ? <img alt="" src={artwork(item.thumb, 200, 300)} /> : <span className="placeholder" aria-hidden="true">{item.title.slice(0, 1)}</span>}</span>
    <span className="top-text">
      <strong>{item.title}</strong>
      {meta && <span className="meta">{meta}</span>}
      {item.summary && <span className="top-summary">{item.summary}</span>}
    </span>
  </button>;
}
