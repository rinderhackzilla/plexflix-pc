# Velvet Gallery production overlay sidebar

## Status

*Code state checked on 2026-12-07.*

Implemented as the production global navigation presentation. It replaces the
visible floating top navigation and does not change the existing route contract.

## Behaviour

- `LEFT` from a top-level content destination opens the overlay; the underlying
  layout remains in place.
- The overlay is a floating, rounded smoked-glass island (`SidebarOverlayPolicy`,
  256 dp navigation width). Only focused/selected rows receive restrained local
  surfaces.
- Opening/closing uses alpha only, no horizontal slide: glass 180 ms and content
  140 ms on enter, content 90 ms and glass 140 ms on exit (`UX-002`; a slide-in
  was tried as `UX-012` and reverted).
- `RIGHT` or `BACK` closes the overlay; BACK is consumed before route back
  handling. The existing content anchor is requested after close.
- The menu lists Home, Discover, Search, pinned Plex libraries and Settings.
  When a library route is active it also lists that library's independent Home,
  Browse and Collections routes.

## Backdrop treatment

On ordinary Compose routes the island's backdrop region uses a live Kawase blur
(`BlurView.kawase`, radius 14 as measured in the M0.4 spike on AFTKRT,
downsample 4, no tint; `MainActivity`). It is composed only
while the sidebar is visible, so the actual content beneath the floating menu is
softened rather than covered by a filled drawer. This is a live capture path;
the earlier physical investigation measured a material UI/thermal cost, so the
production implementation must be re-verified on AFTKRT after each renderer or
device-image change.

The player route does not render this global sidebar and remains capture-free:
the existing Media3 SurfaceView, playback configuration and lifecycle are
unchanged. Neither the player nor DRM/protected surfaces claim live blur.

## Limits

The library contextual line is hidden while this sidebar is the global
navigation surface, avoiding two simultaneous navigation systems. Existing
library route memory remains owned by `LibraryDestinationMemory`.
