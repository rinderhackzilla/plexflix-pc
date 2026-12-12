# Debug backdrop-blur probe

This is a debug-only measurement harness for the Android source-port experiment.
It is not included in release artifacts and is not the production sidebar.

## Controls

With a debug build installed on the authorized Fire TV, use explicit broadcasts:

```text
adb shell am broadcast -n com.plexcinema.tv/com.plexcinema.features.player.DebugBlurProbeReceiver -a com.plexcinema.tv.debug.BLUR_PROBE_RESET
adb shell am broadcast -n com.plexcinema.tv/com.plexcinema.features.player.DebugBlurProbeReceiver -a com.plexcinema.tv.debug.BLUR_PROBE_OPEN
adb shell am broadcast -n com.plexcinema.tv/com.plexcinema.features.player.DebugBlurProbeReceiver -a com.plexcinema.tv.debug.BLUR_PROBE_CLOSE
adb shell am broadcast -n com.plexcinema.tv/com.plexcinema.features.player.DebugBlurProbeReceiver -a com.plexcinema.tv.debug.BLUR_PROBE_SNAPSHOT
adb logcat -d -v brief | grep BLUR_PROBE_JSON
```

`OPEN` mounts the 8 px, transparent-tint `BlurView`; `CLOSE` removes it from the
Compose hierarchy. `RESET` clears cumulative measurement counters without
changing the open/closed state. `SNAPSHOT` emits one JSON document under log tag
`BlurProbe`; it does not request an extra capture or write a file.

## Schema and definitions

`pixelCopy.requests` is the number of requests issued by the real SurfaceView
capture path. `successes` and `failures` are callback results. `skipped` counts a
callback that arrived after the view/generation became inactive. Latency starts
immediately before `PixelCopy.request` and ends in its callback, using monotonic
time. P50/P90/P95 use a bounded 1 ms histogram with a 255 ms overflow bucket.
Rates are count divided by elapsed time since `RESET`; zero-duration windows
report `0.000`.

`blur.frameCallbacks` counts dispatcher callbacks and `renderedFrames` counts
successful controller updates. Lifecycle totals are cumulative. `active` values
are the current blur-view, capture-loop, EGL-context, output-surface, and
controller counts. A closed, settled probe must report all five as zero.

`memory.processPssKb`, native heap and Java heap are snapshot-only process
observations. Android API 30 does not expose a reliable per-app graphics-memory
metric to this app, so `graphicsMemory` is explicitly `"unavailable"`.

## Benchmark preparation

Do not use launch/startup samples. Start the same Plex item, allow playback to
stabilize, issue `RESET`, then collect a `SNAPSHOT` after the controlled window.
For the later A/B/C benchmark, preserve the same device, playback configuration,
video, and measurement duration for each state.
