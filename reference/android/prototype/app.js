(function () {
  const data = window.PLEXFLIX_DATA;
  const params = new URLSearchParams(window.location.search);

  const state = {
    variant: ["a", "b", "c"].includes(params.get("variant")) ? params.get("variant") : "a",
    screen: params.get("screen") || "home",
    history: [],
    selectedId: params.get("item") || "m1",
    libraryFilter: "all",
    selectedSeasonIdx: 0,
    searchQuery: "",
    requestedIds: new Set(),
    focusIndex: 0
  };

  if (params.get("capture") === "1") {
    document.body.classList.add("capture-mode");
  }

  const viewport = document.getElementById("tvViewport");
  const screenSelect = document.getElementById("screenSelect");
  const variantNotes = document.getElementById("variantNotes");
  const splashOverlay = document.getElementById("splashOverlay");
  const replaySplashBtn = document.getElementById("replaySplashBtn");

  function playSplash() {
    splashOverlay.classList.add("visible");
    setTimeout(() => splashOverlay.classList.remove("visible"), 1500);
  }

  function setVariant(v) {
    state.variant = v;
    document.documentElement.setAttribute("data-variant", v);
    document.querySelectorAll("[data-variant-choice]").forEach((b) => {
      b.classList.toggle("active", b.dataset.variantChoice === v);
    });
    render();
  }

  function navigate(screen, push = true) {
    if (push && state.screen !== screen) state.history.push(state.screen);
    state.screen = screen;
    screenSelect.value = screen;
    state.focusIndex = 0;
    render();
  }

  function goBack() {
    if (state.history.length > 0) navigate(state.history.pop(), false);
    else if (state.screen !== "home") navigate("home", false);
  }

  function effStatus(item) {
    return state.requestedIds.has(item.id) ? "PENDING" : item.status;
  }

  function statusBadge(item) {
    const s = effStatus(item);
    if (s === "AVAILABLE") return "";
    if (s === "PROCESSING") return `<span class="status-dot-pill proc">Lädt</span>`;
    if (s === "PENDING") return `<span class="status-dot-pill proc">Angefragt</span>`;
    if (s === "PARTIALLY_AVAILABLE") return `<span class="status-dot-pill proc">Teilweise</span>`;
    return `<span class="status-dot-pill req">Anfragen</span>`;
  }

  function renderNavTop() {
    const links = [
      { id: "home", label: "Home" },
      { id: "library", label: "Meine Bibliothek" },
      { id: "discover", label: "Entdecken" },
      { id: "search", label: "Suche" },
      { id: "settings", label: "Einstellungen" }
    ];
    return `
      <header class="frameless-topnav">
        <div class="brand-wordmark">PLEX<span>FLIX</span></div>
        <nav class="nav-links-row" aria-label="Hauptnavigation">
          ${links.map((l) => `
            <button class="nav-link focusable ${state.screen === l.id ? "active" : ""}" data-nav="${l.id}">${l.label}</button>
          `).join("")}
        </nav>
        <div class="muted" style="font-size:12px;">${state.variant === "c" ? "EDITORIAL EDITION" : "4K MAX"}</div>
      </header>
    `;
  }

  function renderRail() {
    const links = [
      { id: "home", icon: "⌂", label: "Home" },
      { id: "library", icon: "▤", label: "Meine Bibliothek" },
      { id: "discover", icon: "✦", label: "Entdecken" },
      { id: "search", icon: "⌕", label: "Suche" },
      { id: "settings", icon: "⚙", label: "Einstellungen" }
    ];
    return `
      <aside class="slim-rail" aria-label="Seitennavigation">
        <div class="brand-wordmark">PLEX<span>FLIX</span></div>
        ${links.map((l) => `
          <button class="rail-link focusable ${state.screen === l.id ? "active" : ""}" data-nav="${l.id}">
            <span>${l.icon}</span><span>${l.label}</span>
          </button>
        `).join("")}
      </aside>
    `;
  }

  function renderPosterCard(item, wide = false) {
    const img = wide ? item.backdrop : item.poster;
    return `
      <div class="poster-card ${wide ? "wide" : ""} card-focusable focusable" tabindex="0" data-open-id="${item.id}">
        <div class="poster-shell">
          <img class="poster-img" src="${img}" alt="${item.title}" />
          <div class="poster-gradient-overlay"></div>
          ${statusBadge(item)}
          ${item.progress ? `<div class="progress-track"><div class="progress-fill" style="width:${item.progress}%"></div></div>` : ""}
        </div>
        <div>
          <div class="poster-title">${item.title}</div>
          <div class="poster-sub">${wide && item.runtime ? item.runtime : item.year}</div>
        </div>
      </div>
    `;
  }

  function renderHome() {
    const hero = state.variant === "b" ? data.items[1] : data.items[0];
    const continueItems = data.items.filter((x) => x.progress > 0);
    const recentItems = data.items.filter((x) => x.status === "AVAILABLE" || x.status === "PARTIALLY_AVAILABLE");
    const discoverItems = data.items.filter((x) => x.status !== "AVAILABLE");

    let heroHtml = "";
    if (state.variant === "a") {
      heroHtml = `
        <section class="hero-fullbleed">
          <div class="backdrop-layer"><img class="backdrop-img" src="${hero.backdrop}" alt="${hero.title}" /></div>
          <div class="vignette"></div>
          <div class="hero-copy">
            <div class="hero-kicker">Ausgewähltes Kino</div>
            <h1 class="hero-title">${hero.title}</h1>
            <div class="hero-meta-line">${hero.metaLine}</div>
            <p class="hero-desc">${hero.overview}</p>
            <div class="action-row">
              <button class="pill-play btn-focusable focusable" data-open-id="${hero.id}">▶ Fortsetzen</button>
              <button class="pill-ghost btn-focusable focusable" data-open-id="${hero.id}">Details</button>
            </div>
          </div>
        </section>
      `;
    } else if (state.variant === "b") {
      heroHtml = `
        <section class="hero-compact">
          <div class="backdrop-layer"><img class="backdrop-img" src="${hero.backdrop}" alt="${hero.title}" /></div>
          <div class="vignette"></div>
          <div class="hero-copy">
            <div class="hero-kicker">Aktuell im Heimkino · ${hero.runtime}</div>
            <h1 class="hero-title">${hero.title}</h1>
            <div class="hero-meta-line">${hero.metaLine}</div>
            <div class="action-row">
              <button class="pill-play crimson btn-focusable focusable" data-open-id="${hero.id}">▶ Fortsetzen</button>
              <button class="pill-ghost btn-focusable focusable" data-open-id="${hero.id}">Details</button>
            </div>
          </div>
        </section>
      `;
    } else {
      heroHtml = `
        <section class="hero-editorial">
          <div>
            <div class="hero-kicker">Kuratiert · Velvet Edition</div>
            <h1 class="hero-title">${hero.title}</h1>
            <div class="hero-meta-line">${hero.metaLine}</div>
            <p class="hero-desc">${hero.overview}</p>
            <div class="action-row">
              <button class="pill-play crimson btn-focusable focusable" data-open-id="${hero.id}">▶ Fortsetzen (${hero.progress}%)</button>
              <button class="pill-ghost btn-focusable focusable" data-open-id="${hero.id}">Filmwelt öffnen</button>
            </div>
          </div>
          <div class="hero-editorial-art">
            <img class="backdrop-img" src="${hero.backdrop}" alt="${hero.title}" />
          </div>
        </section>
      `;
    }

    const editorialRow = state.variant === "c"
      ? `
        <div class="row-heading">Kuratiert · Top Picks</div>
        <div class="editorial-picks-row">
          ${recentItems.slice(0, 4).map((it, idx) => `
            <div class="editorial-pick-item card-focusable focusable" tabindex="0" data-open-id="${it.id}">
              <div class="editorial-rank">${idx + 1}</div>
              <div class="poster-shell">
                <img class="poster-img" src="${it.poster}" alt="${it.title}" />
              </div>
            </div>
          `).join("")}
        </div>
      `
      : "";

    return `
      ${heroHtml}
      <div class="rows-wrap">
        <div class="row-heading">Weiterschauen</div>
        <div class="media-strip">${continueItems.map((c) => renderPosterCard(c, true)).join("")}</div>

        ${editorialRow}

        <div class="row-heading">Neu in deiner Bibliothek</div>
        <div class="media-strip">${recentItems.map((m) => renderPosterCard(m, false)).join("")}</div>

        <div class="row-heading">Für dich entdecken</div>
        <div class="media-strip">${discoverItems.map((d) => renderPosterCard(d, false)).join("")}</div>
      </div>
    `;
  }

  function renderLibrary() {
    const pool = data.items.filter((x) => x.status === "AVAILABLE" || x.status === "PARTIALLY_AVAILABLE");
    const filtered = state.libraryFilter === "all" ? pool : pool.filter((x) => x.type === state.libraryFilter);
    return `
      <div class="page-padded">
        <div class="hero-kicker">Persönliche Sammlung</div>
        <h1 class="hero-title" style="font-size:28px; margin-bottom:14px;">Meine Bibliothek</h1>
        <div class="filter-tabs">
          <button class="filter-tab focusable ${state.libraryFilter === "all" ? "active" : ""}" data-lib-filter="all">Alle (${pool.length})</button>
          <button class="filter-tab focusable ${state.libraryFilter === "movie" ? "active" : ""}" data-lib-filter="movie">Filme</button>
          <button class="filter-tab focusable ${state.libraryFilter === "series" ? "active" : ""}" data-lib-filter="series">Serien</button>
        </div>
        <div class="poster-grid">${filtered.map((m) => renderPosterCard(m, false)).join("")}</div>
      </div>
    `;
  }

  function renderDiscover() {
    const discover = data.items.filter((x) => x.status !== "AVAILABLE");
    return `
      <div class="page-padded">
        <div class="hero-kicker">Seerr · Plex-SSO</div>
        <h1 class="hero-title" style="font-size:28px; margin-bottom:16px;">Für dich entdecken</h1>
        <div class="poster-grid">${discover.map((m) => renderPosterCard(m, false)).join("")}</div>
      </div>
    `;
  }

  function renderDetail(forceSeries = false) {
    const item = forceSeries
      ? data.items.find((x) => x.type === "series") || data.items[1]
      : data.items.find((x) => x.id === state.selectedId) || data.items[0];
    const isSeries = item.type === "series";
    const status = effStatus(item);
    const similar = data.items.filter((x) => x.id !== item.id).slice(0, 4);

    const primaryAction = status === "AVAILABLE" || status === "PARTIALLY_AVAILABLE"
      ? `<button class="pill-play ${state.variant !== "a" ? "crimson" : ""} btn-focusable focusable">▶ ${item.progress ? "Fortsetzen" : "Abspielen"}</button>`
      : `<button class="pill-play crimson btn-focusable focusable" data-req="${item.id}">＋ Über Seerr anfragen</button>`;

    let topSection = "";
    if (state.variant === "c") {
      topSection = `
        <section class="detail-fullbleed">
          <div class="backdrop-layer"><img class="backdrop-img" src="${item.backdrop}" alt="${item.title}" /></div>
          <div class="vignette"></div>
          <div class="detail-bottom-split">
            <div class="detail-editorial-grid">
              <div class="detail-poster-stand"><img class="poster-img" src="${item.poster}" alt="${item.title}" /></div>
              <div>
                <div class="hero-kicker">${isSeries ? "Serie" : "Film"} · Velvet Edition</div>
                <h1 class="hero-title">${item.title}</h1>
                <div class="hero-meta-line">${item.metaLine}</div>
                <p class="hero-desc">${item.overview}</p>
                <div class="action-row">
                  ${primaryAction}
                  <button class="pill-ghost btn-focusable focusable" data-nav="home">◀ Zurück</button>
                </div>
              </div>
            </div>
            <div class="detail-starring"><strong>Besetzung</strong>${item.cast.join("<br/>")}</div>
          </div>
        </section>
      `;
    } else {
      topSection = `
        <section class="detail-fullbleed">
          <div class="backdrop-layer"><img class="backdrop-img" src="${item.backdrop}" alt="${item.title}" /></div>
          <div class="vignette"></div>
          <div class="detail-bottom-split">
            <div class="hero-copy">
              <div class="hero-kicker">${isSeries ? "Serie" : "Film"}</div>
              <h1 class="hero-title">${item.title}</h1>
              <div class="hero-meta-line">${item.metaLine}</div>
              <p class="hero-desc">${item.overview}</p>
              <div class="action-row">
                ${primaryAction}
                <button class="pill-ghost btn-focusable focusable">Audio &amp; Untertitel</button>
                <button class="pill-ghost btn-focusable focusable" data-nav="home">◀ Zurück</button>
              </div>
            </div>
            <div class="detail-starring"><strong>Besetzung</strong>${item.cast.join("<br/>")}</div>
          </div>
        </section>
      `;
    }

    const seasonsHtml = isSeries
      ? `
        <div class="row-heading">Staffeln &amp; Episoden</div>
        <div class="season-pills">
          ${data.seriesSeasons.map((s, idx) => `
            <button class="pill-ghost btn-focusable focusable" style="${idx === state.selectedSeasonIdx ? "border-color: var(--crimson);" : ""}" data-season="${idx}">${s.title}</button>
          `).join("")}
        </div>
        ${data.seriesSeasons[state.selectedSeasonIdx].episodes.map((ep) => `
          <div class="episode-row focusable btn-focusable" tabindex="0">
            <div><strong>${ep.code} · ${ep.title}</strong><div class="muted">${ep.duration}</div></div>
            <div style="color:${ep.missing ? "#fda4af" : "#6ee7b7"}; font-size:12px; font-weight:700;">
              ${ep.missing ? "Über Seerr anfragen" : (ep.watched ? "Gesehen" : "Abspielen")}
            </div>
          </div>
        `).join("")}
      `
      : "";

    return `
      ${topSection}
      <div class="rows-wrap">
        ${seasonsHtml}
        <div class="row-heading">Ähnliche Inhalte</div>
        <div class="media-strip">${similar.map((s) => renderPosterCard(s, false)).join("")}</div>
      </div>
    `;
  }

  function renderSearch() {
    const q = state.searchQuery.toLowerCase();
    const hits = data.items.filter((x) => !q || x.title.toLowerCase().includes(q));
    return `
      <div class="page-padded">
        <div class="hero-kicker">Bibliothek &amp; Seerr</div>
        <h1 class="hero-title" style="font-size:28px; margin-bottom:14px;">Suche</h1>
        <div class="search-input-wrap">
          <span>⌕</span>
          <input id="searchInput" class="focusable" value="${state.searchQuery}" placeholder="Film, Serie oder Besetzung suchen..." />
        </div>
        <div class="poster-grid">${hits.map((m) => renderPosterCard(m, false)).join("")}</div>
      </div>
    `;
  }

  function renderSettings() {
    return `
      <div class="page-padded">
        <div class="hero-kicker">Plexflix</div>
        <h1 class="hero-title" style="font-size:28px; margin-bottom:16px;">Einstellungen</h1>
        <div class="settings-list">
          <div class="settings-row focusable btn-focusable" tabindex="0">
            <div><h3>Darstellung · Velvet Gallery</h3><p>OLED-Schwarz, dezente Akzente und ruhige Kino-Übergänge</p></div>
            <div class="settings-value">${data.variants[state.variant].name}</div>
          </div>
          <div class="settings-row focusable btn-focusable" tabindex="0">
            <div><h3>Wiedergabe &amp; Audio</h3><p>Amazon Fire TV Stick 4K Max → Amazon Home Theater (2 × Echo Studio)</p></div>
            <div class="settings-value">DD+ / Atmos</div>
          </div>
          <div class="settings-row focusable btn-focusable" tabindex="0">
            <div><h3>Server &amp; Konto</h3><p>Verschlüsselte Plex-Verbindung (plex.direct) bevorzugt · Seerr via Plex-SSO</p></div>
            <div class="settings-value">Konfiguration ausstehend</div>
          </div>
          <div class="settings-row focusable btn-focusable" tabindex="0" data-nav="diagnostics">
            <div><h3>Entwicklerdiagnose</h3><p>Separater Bereich für ADR-005 (DNS/TLS), ADR-006 (Keystore-Persistenz) und Logs</p></div>
            <div class="settings-value" style="color:var(--crimson-bright);">Öffnen ▶</div>
          </div>
        </div>
      </div>
    `;
  }

  function renderDiagnostics() {
    return `
      <div class="page-padded">
        <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:14px;">
          <div>
            <div class="hero-kicker">Separater Technikbereich</div>
            <h1 class="hero-title" style="font-size:26px;">Entwicklerdiagnose</h1>
          </div>
          <button class="pill-ghost btn-focusable focusable" data-nav="settings">◀ Zurück zu Einstellungen</button>
        </div>
        <div class="diag-card">
          <strong>ADR-005 · plex.direct DNS-/TLS-Prüfung</strong><br/>
          Aktuell ausgelesene Einstellung: <code>plex_direct_preferred = true</code> (unverändert)<br/>
          DNS: <span class="diag-status-pend">AUSSTEHEND (reale PMS-Adresse erforderlich)</span> ·
          TCP: <span class="diag-status-pend">AUSSTEHEND</span> ·
          TLS: <span class="diag-status-pend">AUSSTEHEND</span> ·
          HTTPS: <span class="diag-status-pend">AUSSTEHEND</span>
        </div>
        <div class="diag-card">
          <strong>ADR-006 · Keystore &amp; Redaction</strong><br/>
          AES-GCM Roundtrip: <span class="diag-status-ok">ERFOLGREICH</span> ·
          Persistenz nach Prozessneustart: <span class="diag-status-ok">ERFOLGREICH</span> ·
          Redaction Header &amp; Query: <span class="diag-status-ok">ERFOLGREICH</span>
        </div>
      </div>
    `;
  }

  function render() {
    const vMeta = data.variants[state.variant];
    variantNotes.innerHTML = `<strong>${vMeta.name}</strong><br/><span class="muted">${vMeta.description}</span>`;

    let content = "";
    if (state.screen === "home") content = renderHome();
    else if (state.screen === "library") content = renderLibrary();
    else if (state.screen === "discover") content = renderDiscover();
    else if (state.screen === "detail") content = renderDetail(false);
    else if (state.screen === "series") content = renderDetail(true);
    else if (state.screen === "search") content = renderSearch();
    else if (state.screen === "settings") content = renderSettings();
    else if (state.screen === "diagnostics") content = renderDiagnostics();

    if (state.variant === "b") {
      viewport.innerHTML = `
        <div class="rail-layout">
          ${renderRail()}
          <div class="stage-scroll">${content}</div>
        </div>
      `;
    } else {
      viewport.innerHTML = `
        <div class="stage-scroll">
          ${renderNavTop()}
          ${content}
        </div>
      `;
    }

    bindEvents();
    applyFocus(0);
  }

  function bindEvents() {
    viewport.querySelectorAll("[data-nav]").forEach((el) => {
      el.addEventListener("click", () => navigate(el.dataset.nav));
    });
    viewport.querySelectorAll("[data-open-id]").forEach((el) => {
      el.addEventListener("click", () => {
        state.selectedId = el.dataset.openId;
        const found = data.items.find((x) => x.id === state.selectedId);
        navigate(found && found.type === "series" ? "series" : "detail");
      });
    });
    viewport.querySelectorAll("[data-lib-filter]").forEach((el) => {
      el.addEventListener("click", () => { state.libraryFilter = el.dataset.libFilter; render(); });
    });
    viewport.querySelectorAll("[data-season]").forEach((el) => {
      el.addEventListener("click", () => { state.selectedSeasonIdx = Number(el.dataset.season); render(); });
    });
    viewport.querySelectorAll("[data-req]").forEach((el) => {
      el.addEventListener("click", () => { state.requestedIds.add(el.dataset.req); render(); });
    });
    const inp = document.getElementById("searchInput");
    if (inp) {
      inp.addEventListener("input", (e) => {
        state.searchQuery = e.target.value;
        render();
        const f = document.getElementById("searchInput");
        if (f) { f.focus(); f.setSelectionRange(f.value.length, f.value.length); }
      });
    }
  }

  function applyFocus(index) {
    const els = Array.from(viewport.querySelectorAll(".focusable"));
    if (!els.length) return;
    state.focusIndex = Math.max(0, Math.min(index, els.length - 1));
    els.forEach((el, idx) => el.classList.toggle("is-focused", idx === state.focusIndex));
    els[state.focusIndex].scrollIntoView({ block: "nearest", inline: "nearest", behavior: "smooth" });
  }

  function handleKey(key) {
    if (key === "1") return setVariant("a");
    if (key === "2") return setVariant("b");
    if (key === "3") return setVariant("c");
    if (key === "Escape" || key === "Backspace") {
      if (document.activeElement && document.activeElement.id === "searchInput") return;
      return goBack();
    }
    const els = Array.from(viewport.querySelectorAll(".focusable"));
    if (!els.length) return;
    if (key === "ArrowRight" || key === "ArrowDown") applyFocus(state.focusIndex + (key === "ArrowDown" ? 3 : 1));
    else if (key === "ArrowLeft" || key === "ArrowUp") applyFocus(state.focusIndex - (key === "ArrowUp" ? 3 : 1));
    else if (key === "Enter") els[state.focusIndex].click();
  }

  document.querySelectorAll("[data-variant-choice]").forEach((b) => {
    b.addEventListener("click", () => setVariant(b.dataset.variantChoice));
  });
  screenSelect.addEventListener("change", (e) => navigate(e.target.value));
  replaySplashBtn.addEventListener("click", playSplash);
  document.querySelectorAll(".remote-panel [data-key]").forEach((btn) => {
    btn.addEventListener("click", () => handleKey(btn.dataset.key));
  });
  document.querySelectorAll(".remote-panel [data-action]").forEach((btn) => {
    btn.addEventListener("click", () => {
      if (btn.dataset.action === "home") navigate("home");
      if (btn.dataset.action === "detail") navigate("detail");
    });
  });

  window.addEventListener("keydown", (e) => {
    if (["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight"].includes(e.key)) e.preventDefault();
    handleKey(e.key);
  });

  setVariant(state.variant);
  if (params.get("nosplash") !== "1") playSplash();
})();
