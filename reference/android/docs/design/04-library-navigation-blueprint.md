# Library Navigation Blueprint — Velvet Gallery 2.0

**Status:** Implemented foundation (`9e43be3`) · **Reference:** PO-approved navigation blueprint, 2026-11-30.

Plexflix has two navigation levels. The 38 dp floating global capsule remains the only global navigation object: `Home`, `Mediatheken`, `Entdecken`, `Suche`, plus a separate Settings control. Its Libraries panel is anchored below the trigger, 208 dp wide, with 44 dp icon-and-name rows.

Each selected Plex library owns three independent routes: `library/{sectionId}/home`, `library/{sectionId}/browse`, and `library/{sectionId}/collections`. The contextual line appears at 76 dp from the top and 44 dp from the left: library name, divider, then Home / Browse / Collections. It is intentionally a quiet line rather than a second capsule.

## Focus and memory

- `UP` from the library context line returns to the global Libraries trigger; `DOWN` moves to the route’s content anchor.
- Library Home anchors Play/Resume, Browse anchors the first poster, Collections anchors the first collection or empty state.
- The Libraries panel closes before any route change and restores its anchor on dismissal.
- A session-only `LibraryDestinationMemory` remembers the last destination independently for each library. A cold start defaults to Library Home; deep scroll positions are intentionally not persisted.
- Returning from a library top-level route navigates to global Home; detail/player return remains owned by the existing back stack.

## Layout contract (1080p / 960×540 dp)

- Global capsule: y `18–56 dp`.
- Context line: y `76–106 dp`, `30 dp` tall.
- Library Home hero: maximum `268 dp`; copy starts around `124 dp`, with maximum `500 dp` copy width.
- Continue Watching: `216 dp` wide 16:9 cards, `14 dp` gap, 3 dp Crimson progress.
- Browse: six equal poster columns, 12 dp gap, exact 2:3 images.
- Collections: three-column 16:9 collection treatment and a contextual empty state.

## Current data boundary

Browse and Library Home use real `getLibrarySectionItems(sectionId)` data. The first implementation shows Collections only for media carrying an existing `collectionTag`; when no collection metadata is available it renders the specified empty state. A follow-up Plex repository/API addition is required before this can claim complete PMS collection enumeration and collection-child browsing.
