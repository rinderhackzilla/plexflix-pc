# Windows playback spike

## Environment and artifact

Windows 11 Pro x64 build 26300, NVIDIA GeForce RTX 4070 Ti driver 32.0.16.1714, AMD Radeon Graphics driver 32.0.21042.62, libmpv 0.42.0 and PMS 1.43.6.11212. The probe used the upstream `libmpv-v0.42.0-x86_64-w64-mingw32-lgpl.zip` asset. SHA-256 `8e5f77430efc53ef175804ba6618527e3af0448a0dcabf04d3cc72659d1a6fce` matched the published digest. The archive is 56.3 MB and the DLL is 125.8 MB uncompressed. Probe binaries, synthetic samples and the DLL stayed outside the app and its bundle. [mpv release and Windows assets](https://github.com/mpv-player/mpv/releases/tag/v0.42.0)

## Evidence

| Area | Observed result | Remaining acceptance |
| --- | --- | --- |
| PMS Direct Play transport | The isolated probe verified PMS identity over HTTPS, forwarded authenticated Range requests to an original MKV part, received HTTP 206 and played HEVC with DTS 5.1. Exact seek passed. The probe used original bytes and omitted Plex progress/session reporting to preserve library watch state. | Verify PMS session classification and timeline/teardown with a dedicated test profile. Verify Direct Stream and transcode manifests, segments and stop behavior. |
| Hardware decoding and formats | D3D11VA and a D3D11 pixel surface were observed for H.264/AAC MP4, HEVC/AC-3 MKV, AV1/E-AC-3 MKV, and HEVC with TrueHD and DTS decoding. The short synthetic runs reported zero dropped frames and passed seek. HEVC Main10 with BT.2020/PQ was detected and hardware-decoded. | Longer runs across GPUs, physical HDR output, Dolby Vision profiles, E-AC-3 JOC and broader codec/container coverage. Zero drops describes these short runs. |
| Native rendering | The `wid` child surface and app-owned D3D11 render API both ran. The render API probe read back distinct pixel values from a D3D11 render target while D3D11VA was active. | Swap-chain presentation alongside WebView controls, resize, mixed DPI, fullscreen, focus, sleep and display changes. |
| Subtitles | A sidecar SRT, sidecar WebVTT and selected embedded SRT returned the expected caption via libmpv during playback. | Visual placement and sizing, delay, PGS and styled subtitles, forced tracks and server burn-in. |
| Audio | A 5.1 AC-3 source decoded through WASAPI to stereo PCM on the default endpoint. TrueHD and DTS decoded to 5.1 PCM using the null output. AC-3 passthrough attempts did not reach sustained playback on the default endpoint or on the selected NVIDIA display endpoint with WASAPI exclusive mode. | Receiver-confirmed HDMI bitstreams and fallback on device changes. Monitor endpoints do not establish receiver compatibility. |

## Packaging and licensing

Upstream labels the tested Windows binary LGPLv3. The archive includes a license file and a large DLL with bundled dependencies. The release plan needs a pinned source revision and build recipe, exact dependency licenses and corresponding source, notices, verification that a compatible replacement library works, and signed Windows installer and upgrade checks. Package the DLL separately from the Rust executable and load it from a controlled application resource directory by absolute path. Validate installer size, architecture and runtime imports on a clean Windows 11 x64 machine. The test tools and sample media belong outside the installer. [Upstream build and licensing](https://github.com/mpv-player/mpv/blob/v0.42.0/Copyright) · [Windows build instructions](https://github.com/mpv-player/mpv/blob/v0.42.0/DOCS/compile-windows.md)

## Reproduce

Use the verified DLL, a Windows x64 Python interpreter, FFmpeg with NVENC or equivalent encoders, and an x64 MSVC developer shell for the C++ render probe. Use six-second synthetic media. The following example generates the H.264 case and exercises both native paths. The other cases use `hevc_nvenc` and `av1_nvenc` with the codecs listed above. Audio test files can use `anullsrc=r=48000:cl=5.1` to exercise negotiation silently.

```powershell
ffmpeg -f lavfi -i "testsrc2=s=1280x720:r=30:d=6" -f lavfi -i "sine=440:r=48000:d=6" -c:v h264_nvenc -pix_fmt yuv420p -c:a aac "$spikeDir/h264.mp4"
python spikes/playback/probe.py "$spikeDir/libmpv-2.dll" "$spikeDir/h264.mp4" --subtitle "$spikeDir/probe.srt"
cl.exe /nologo /EHsc /std:c++17 "/I$spikeDir/include" "/Fo$spikeDir/render_d3d11.obj" "/Fe$spikeDir/render_d3d11.exe" spikes/playback/render_d3d11.cpp d3d11.lib
& "$spikeDir/render_d3d11.exe" "$spikeDir/libmpv-2.dll" "$spikeDir/h264.mp4"
python spikes/playback/pms_probe.py "$spikeDir/libmpv-2.dll" --rating-key 12345
```

Set `$spikeDir` to the unpacked DLL directory and use a subtitle with text showing at 1.5 seconds. Adjust the include directory to the directory containing the archive’s `mpv` headers. The authenticated run requires the test item’s actual rating key and a `PLEX_TOKEN` provided through the environment. The probe prints media capabilities and status codes, while the credential stays in the upstream request header.

## Decision submitted for separate review

[ADR-007](decisions.md#adr-007--proposed-windows-playback-architecture) proposes libmpv with the D3D11 render API and Rust-owned Plex playback and audio policy. The present evidence supports advancing the proposal. Approval and outstanding acceptance checks govern production integration.
