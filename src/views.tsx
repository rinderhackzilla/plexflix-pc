import { type ReactNode, useCallback, useEffect, useRef, useState } from "react";
import {
  type Browse, type Choice, type Details, type Failure, type Filters, type Home, type Hub, type Item, type Library, type Page,
  SORTS, artwork, call, playable, watched,
} from "./api";
import { describe, useI18n } from "./i18n";
import { Card, type Context, type MenuAction } from "./shell";

const PAGE = 60;

/** Loads data for a view, ignores results that arrive after the view changed. */
function useLoad<T>(load: () => Promise<T>, deps: unknown[], context: Context) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<Failure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const shown = useRef(false);
  useEffect(() => {
    let active = true;
    setError(null);
    load().then((value) => {
      if (!active) return;
      setData(value);
      if (!shown.current) { shown.current = true; context.ready(); }
    }).catch((failure) => { if (active) setError(context.fail(failure)); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, attempt, context.epoch, context.changed]);
  return { data, error, retry: () => setAttempt((value) => value + 1) };
}

function Problem({ error, retry }: { error: Failure; retry: () => void }) {
  const { t } = useI18n();
  return <p className="notice" role="alert"><span>{describe(t, error)}</span>
    <button className="quiet" onClick={retry}>{t("common.retry")}</button></p>;
}

function Row({ title, children, error, retry }: { title: string; children: ReactNode; error?: Failure; retry?: () => void }) {
  const { t } = useI18n();
  return <section className="row">
    <h2>{title}</h2>
    {error && retry ? <Problem error={error} retry={retry} /> : <div className="row-items">{children}</div>}
    {!error && Array.isArray(children) && children.length === 0 && <p className="muted">{t("home.empty")}</p>}
  </section>;
}

export function HomeView({ context }: { context: Context }) {
  const { t } = useI18n();
  const { data, error, retry } = useLoad(() => call<Home>("home"), [], context);
  // A failed row may mean the server went offline; let the session show it.
  useEffect(() => {
    const failed = data?.continueWatching.error ?? data?.recentlyAdded.error;
    if (failed) context.fail(failed);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [data]);
  return <>
    <h1 tabIndex={-1}>{t("nav.home")}</h1>
    {error && <Problem error={error} retry={retry} />}
    {!data && !error && <p role="status">{t("common.loading")}</p>}
    {data && <>
      <Row title={t("home.continue")} error={data.continueWatching.error} retry={retry}>
        {data.continueWatching.items.map((item) => <Card key={item.ratingKey} item={item} context={context} wide continueWatching />)}
      </Row>
      <Row title={t("home.recent")} error={data.recentlyAdded.error} retry={retry}>
        {data.recentlyAdded.items.map((item) => <Card key={item.ratingKey} item={item} context={context} />)}
      </Row>
    </>}
  </>;
}

/** A grid that loads further pages as the end comes into view. */
function PagedGrid({ fetch, resetKey, context, start = 0, onOpen }: {
  fetch: (start: number, size: number) => Promise<Page>;
  resetKey: string;
  context: Context;
  start?: number;
  onOpen?: (item: Item) => (() => void) | undefined;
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

  const load = useCallback((from: number, replace: boolean) => {
    const current = ++generation.current;
    setLoading(true);
    setError(null);
    fetch(from, PAGE).then((page) => {
      if (current !== generation.current) return;
      setItems((previous) => replace ? page.items : [...previous, ...page.items]);
      setTotal(page.total);
      setNext(from + page.items.length + (page.items.length === 0 ? PAGE : 0));
      if (page.items.length === 0 && page.total == null) setTotal(from);
      if (!shown.current) { shown.current = true; context.ready(); }
    }).catch((failure) => {
      if (current === generation.current) setError(context.fail(failure));
    }).finally(() => { if (current === generation.current) setLoading(false); });
  }, [fetch, context]);

  useEffect(() => {
    setItems([]);
    setTotal(null);
    setNext(start);
    load(start, true);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [resetKey, start, context.epoch, context.changed]);

  const done = total != null && next >= total;
  useEffect(() => {
    const element = sentinel.current;
    if (!element || done || loading || error) return;
    const observer = new IntersectionObserver((entries) => {
      if (entries.some((entry) => entry.isIntersecting)) load(next, false);
    }, { rootMargin: "600px" });
    observer.observe(element);
    return () => observer.disconnect();
  }, [done, loading, error, next, load]);

  return <>
    <div className="grid">
      {items.map((item, index) => <Card key={`${item.ratingKey}-${index}`} item={item} context={context} onOpen={onOpen?.(item)} />)}
    </div>
    {error && <Problem error={error} retry={() => load(next, items.length === 0)} />}
    {!error && loading && <p role="status">{t("common.loading")}</p>}
    {!error && !loading && done && items.length === 0 && <p className="muted">{t("library.empty")}</p>}
    <div ref={sentinel} className="sentinel" />
  </>;
}

export function LibraryView({ context, library }: { context: Context; library?: Library }) {
  const { t } = useI18n();
  const [tab, setTab] = useState<"all" | "collections">("all");
  const [browse, setBrowse] = useState<Browse>({ sort: "titleSort", genre: null, unwatched: false });
  const [filters, setFilters] = useState<Filters | null>(null);
  const [start, setStart] = useState(0);
  const section = library?.id ?? "";
  const video = library && (library.kind === "movie" || library.kind === "show");

  useEffect(() => {
    if (!video) { context.ready(); return; }
    let active = true;
    call<Filters>("library_filters", { section, browse })
      .then((value) => { if (active) setFilters(value); })
      .catch(() => { if (active) setFilters(null); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [section, browse, video, context.epoch]);

  const fetchItems = useCallback((from: number, size: number) =>
    call<Page>("library_items", { section, browse, start: from, size }), [section, browse]);
  const fetchCollections = useCallback((from: number, size: number) =>
    call<Page>("library_collections", { section, start: from, size }), [section]);

  if (!library) return <p className="muted">{t("library.empty")}</p>;

  const letters = browse.sort === "titleSort" ? filters?.letters ?? [] : [];
  function jump(index: number) {
    setStart(letters.slice(0, index).reduce((sum, letter) => sum + (letter.size ?? 0), 0));
  }
  function update(change: Partial<Browse>) {
    setStart(0);
    setBrowse((value) => ({ ...value, ...change }));
  }

  return <section className="library">
    <div className="heading">
      <h1 tabIndex={-1}>{library.title}</h1>
      {video && <div className="tabs" role="tablist">
        <button role="tab" aria-selected={tab === "all"} className={tab === "all" ? "tab active" : "tab"} onClick={() => setTab("all")}>{t("library.all")}</button>
        <button role="tab" aria-selected={tab === "collections"} className={tab === "collections" ? "tab active" : "tab"} onClick={() => setTab("collections")}>{t("library.collections")}</button>
      </div>}
    </div>
    {!video && <p className="muted">{t("library.notVideo")}</p>}
    {video && tab === "all" && <>
      <div className="filters">
        <label>{t("library.sort")}
          <select value={browse.sort} onChange={(event) => update({ sort: event.target.value })}>
            {SORTS.map((sort) => <option key={sort} value={sort}>{t(`sort.${sort}`)}</option>)}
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
          <PagedGrid fetch={fetchItems} resetKey={`${section}|${JSON.stringify(browse)}`} context={context} start={start} />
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
  return <section>
    <h1 tabIndex={-1}>{title}</h1>
    <PagedGrid fetch={fetch} resetKey={collection} context={context} />
  </section>;
}

function minutes(milliseconds: number | null | undefined) {
  return milliseconds ? Math.round(milliseconds / 60_000) : 0;
}

export function DetailsView({ context, itemKey, onAction }: { context: Context; itemKey: string; onAction: (item: Item, action: MenuAction) => void }) {
  const { t } = useI18n();
  const { data, error, retry } = useLoad(() => call<Details>("details", { key: itemKey }), [itemKey], context);
  if (error) return <Problem error={error} retry={retry} />;
  if (!data) return <p role="status">{t("common.loading")}</p>;
  const { item, children, similar } = data;
  const isWatched = watched(item);
  const left = item.viewOffset && item.duration ? minutes(item.duration - item.viewOffset) : 0;
  const meta = [
    item.type === "season" && item.parentTitle,
    item.type === "episode" && item.grandparentTitle,
    item.type === "episode" && item.parentIndex != null && item.index != null && `${t("details.season", { n: item.parentIndex })} · ${t("details.episode", { n: item.index })}`,
    item.year,
    item.contentRating,
    minutes(item.duration) > 0 && t("details.minutes", { n: minutes(item.duration) }),
    item.leafCount && item.type !== "episode" && t("details.episodesCount", { n: item.leafCount }),
    item.audienceRating != null && `★ ${item.audienceRating.toFixed(1)}`,
  ].filter(Boolean).join(" · ");

  return <article className="details">
    {item.art && <div className="backdrop" style={{ backgroundImage: `url("${artwork(item.art, 1280, 720)}")` }} aria-hidden="true" />}
    <div className="details-head">
      <img className="details-poster" alt="" src={artwork(item.type === "episode" ? item.thumb : item.thumb ?? item.parentThumb, 300, item.type === "episode" ? 169 : 450)} />
      <div>
        <h1 tabIndex={-1}>{item.title}</h1>
        {item.originalTitle && item.originalTitle !== item.title && <p className="muted">{item.originalTitle}</p>}
        <p className="meta">{meta}</p>
        {item.tagline && <p className="tagline">{item.tagline}</p>}
        <div className="actions">
          {(playable(item) || item.type === "show" || item.type === "season") &&
            <button disabled title={t("details.playPending")} aria-describedby="play-pending">
              {left > 0 ? `${t("details.resume")} · ${t("details.left", { n: left })}` : t("details.play")}
            </button>}
          <button className="quiet" onClick={() => onAction(item, isWatched ? "unwatched" : "watched")}>
            {isWatched ? t("details.markUnwatched") : t("details.markWatched")}
          </button>
          {item.grandparentRatingKey && <button className="quiet" onClick={() => onAction(item, "show")}>{t("details.goToShow")}</button>}
          {item.type === "episode" && item.parentRatingKey && <button className="quiet" onClick={() => onAction(item, "season")}>{t("details.goToSeason")}</button>}
        </div>
        <p id="play-pending" className="muted small">{t("details.playPending")}</p>
        {item.summary && <p className="summary">{item.summary}</p>}
        <dl className="facts">
          {item.genres.length > 0 && <><dt>{t("library.genre")}</dt><dd>{item.genres.map((genre) => genre.tag).join(", ")}</dd></>}
          {item.directors.length > 0 && <><dt>{t("details.director")}</dt><dd>{item.directors.map((director) => director.tag).join(", ")}</dd></>}
        </dl>
      </div>
    </div>
    {item.type === "show" && children.length > 0 && <Row title={t("details.seasons")}>
      {children.map((season) => <Card key={season.ratingKey} item={season} context={context} />)}
    </Row>}
    {item.type === "season" && children.length > 0 && <section className="episodes">
      <h2>{t("details.episodes")}</h2>
      <ol>
        {children.map((episode) => <li key={episode.ratingKey}>
          <button className="episode" data-key={episode.ratingKey ?? undefined}
            onClick={() => episode.ratingKey && context.open({ name: "details", key: episode.ratingKey })}
            onContextMenu={(event) => { event.preventDefault(); context.menu(episode, { x: event.clientX, y: event.clientY }); }}
            onKeyDown={(event) => {
              if (event.key === "ContextMenu" || (event.shiftKey && event.key === "F10")) {
                event.preventDefault();
                const box = event.currentTarget.getBoundingClientRect();
                context.menu(episode, { x: box.left + 12, y: box.top + 24 });
              }
            }}>
            {episode.thumb ? <img loading="lazy" alt="" src={artwork(episode.thumb, 240, 135)} /> : <span className="thumb-placeholder" />}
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
      {item.cast.slice(0, 30).map((person, index) => <div className="person" key={`${person.id ?? person.tag}-${index}`}>
        {person.thumb ? <img loading="lazy" alt="" src={artwork(person.thumb, 120, 120)} /> : <span className="avatar">{person.tag.slice(0, 1)}</span>}
        <strong>{person.tag}</strong>
        {person.role && <small>{person.role}</small>}
      </div>)}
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

export function SearchView({ context }: { context: Context }) {
  const { t } = useI18n();
  const [query, setQuery] = useState(() => sessionStorage.getItem("plexflix.search") ?? "");
  const [hubs, setHubs] = useState<Hub[] | null>(null);
  const [error, setError] = useState<Failure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const shown = useRef(false);

  useEffect(() => {
    sessionStorage.setItem("plexflix.search", query);
    const text = query.trim();
    if (!text) { setHubs(null); if (!shown.current) { shown.current = true; context.ready(); } return; }
    let active = true;
    const timer = setTimeout(() => {
      setError(null);
      call<Hub[]>("search", { query: text })
        .then((value) => {
          if (!active) return;
          setHubs(value);
          if (!shown.current) { shown.current = true; context.ready(); }
        })
        .catch((failure) => { if (active) setError(context.fail(failure)); });
    }, 300);
    return () => { active = false; clearTimeout(timer); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [query, attempt, context.epoch, context.changed]);

  return <section className="search">
    <h1 className="visually-hidden" tabIndex={-1}>{t("nav.search")}</h1>
    <input className="search-box" type="search" autoFocus value={query} placeholder={t("search.placeholder")}
      aria-label={t("nav.search")} onChange={(event) => setQuery(event.target.value)} />
    {error && <Problem error={error} retry={() => setAttempt((value) => value + 1)} />}
    {!query.trim() && <p className="muted">{t("search.hint")}</p>}
    {hubs && hubs.length === 0 && <p className="muted">{t("search.none", { query: query.trim() })}</p>}
    {hubs?.map((hub) => <Row key={`${hub.kind}-${hub.title}`} title={hub.title}>
      {hub.items.map((item) => <Card key={item.ratingKey} item={item} context={context} />)}
    </Row>)}
  </section>;
}
