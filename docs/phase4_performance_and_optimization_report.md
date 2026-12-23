# Phase 4 — Performance, Stability, and Reliability Optimization Report

## 1. Scope & Measurement Honesty

This optimization pass preserves all Phase 1 (Chaquopy/`yt-dlp` extraction), Phase 2 (local downloading, FFmpegKit muxing/audio conversion, foreground service, MediaStore storage), and Phase 3 (Room media library, history, favorites, Media3 playback, storage management) functionality.

> **Important profiling note:** This build environment does not have an attached physical Android device, streaming emulator ADB access, or Macrobenchmark runtime. **No runtime CPU, frame-time, startup latency, memory-footprint, or battery mAh benchmark figures have been fabricated.** All code-level bottlenecks were identified through static architectural audit and verified via Gradle compilation and JVM/Robolectric unit tests. Follow Section 6 below to collect baseline and post-optimization hardware measurements in Android Studio Profiler.

---

## 2. Bottlenecks Identified & Optimizations Applied

| Area | Baseline Issue (Audited) | Optimization Applied |
| --- | --- | --- |
| **Python / `yt-dlp` extraction** | Repeated analysis re-invoked Chaquopy + `yt-dlp`; unbounded format lists; pretty-spaced JSON; repeated `shutil.which` JS-runtime scans. | Added thread-safe bounded LRU TTL cache (`ExtractionCache`: 20 entries, 5-min TTL) + per-URL in-flight `Mutex` guard in `DefaultVideoExtractionRepository`. Switched Python outputs to compact JSON (`separators=(",",":")`), capped normalized formats at `MAX_NORMALIZED_FORMATS = 250` preserving highest-quality video/audio, cached JS runtime detection results, and added `trim_memory()` (`gc.collect()`). |
| **FFmpeg execution** | `executeTracked()` busy-waited in a `Thread.sleep(60L)` loop; multiple concurrent downloads could launch overlapping native FFmpeg runs. | Replaced polling with event-driven `suspendCancellableCoroutine` completion callback inside `FFmpegKit.executeWithArgumentsAsync` (canceling the FFmpeg session immediately on coroutine cancellation) and gated executions with `Semaphore(1)`. |
| **Battery & WakeLock** | `DownloadService.onCreate()` unconditionally acquired a 30-min `PARTIAL_WAKE_LOCK` even while queued/paused/idle. | Changed `DownloadService` to acquire the `PARTIAL_WAKE_LOCK` only while an active task (`PREPARING`/`DOWNLOADING`/`MERGING`) is running and release it immediately when idle, queued, paused, or stopped. |
| **Room DB & Compose churn** | Every ~250ms Python progress callback triggered an immediate `taskDao.updateProgress(...)` SQLite write. | Throttled progress writes in `DownloadManagerRepository` to `>= 500ms` interval, stage transitions, `>= 2%` delta, or terminal state. |
| **Memory & Thumbnails** | Default Coil loader without explicit thumbnail RAM/disk caps or low-memory hooks. | Implemented `ImageLoaderFactory` on `SocialVideoDownloaderApp` with `allowRgb565(true)`, 20% RAM cache cap, and 64 MB disk cache cap. Implemented `onTrimMemory()` and `onLowMemory()` to clear `ExtractionCache`, Coil memory cache, FFmpeg status cache, and trigger `PythonEngineManager.trimMemoryAsync()` (only if Python is already initialized). |
| **Network resilience** | No configurable retry/backoff policy; HTTP 429 grouped under generic errors. | Added pure-JVM `RetryPolicy` (`maxRetries = 3`, exponential backoff `1.5s..30s`, jitter, `2x` multiplier for HTTP 429 `RATE_LIMITED`). Transient errors retry only when online and not paused/cancelled; permanent errors (`INVALID_URL`, `EXPIRED_OR_FORBIDDEN_URL`, `VIDEO_UNAVAILABLE`, `INSUFFICIENT_STORAGE`, `FFMPEG_UNAVAILABLE`) fail immediately without looping. |
| **Startup crash recovery** | `recoverInterruptedTasksOnStartup()` blindly set `canResume = true` without verifying temp files. | Updated recovery to inspect each interrupted task's temp directory via `MediaStorageManager.inspectTaskTempDir()`, persist real `downloadedBytes` and computed progress percentage, and set `canResume = false` when no source URL is available or link expired. |
| **Duplicate task protection** | Concurrent calls with the same `taskId` were not guarded inside the Python bridge. | Added `activeDownloadTaskIds` (`ConcurrentHashMap.newKeySet`) inside `PythonEngineManager.downloadMedia()`. |
| **Local diagnostics** | No persistent structured diagnostics for user troubleshooting. | Upgraded Room schema to **v4** with `diagnostic_events` table (`MIGRATION_3_4`, capped at 200 rows), `DiagnosticLogger` redacting auth headers/cookies/tokens/query params, and `DiagnosticReportSheet` in Settings (view, manually share via `ACTION_SEND`, clear logs). Zero third-party analytics/crash reporting. |

---

## 3. Security Review Summary

- **URL Validation (`UrlValidator.kt` & `downloader_engine.py`)**: Allows only `http`/`https`, rejects whitespace/control chars, rejects embedded credentials (`user:pass@host`), normalizes trailing dots (`localhost.`), rejects `.local` / `.localhost` / private IPv4 / carrier-grade NAT (`100.64.0.0/10`) / IPv6 loopback & unique local (`fc00::/7`) / IPv4-mapped IPv6 (`::ffff:127.0.0.1`, `::ffff:192.168.1.10`).
- **Path Containment (`MediaStorageManager.kt` & `downloader_service.py`)**: Enforces `canonicalFile` prefix containment with trailing `File.separator` on temp directories and legacy `FileProvider` renames; resolves `os.path.realpath()` and blocks `..` / null bytes in `downloader_service.py`.
- **Android Manifest & Provider**: `android:allowBackup="false"`, `android:usesCleartextTraffic="false"`, `DownloadService` is `exported="false"`, `FileProvider` is `exported="false"` with `grantUriPermissions="true"`, and `file_paths.xml` exposes only scoped app directories.
- **No Sensitive Logging**: `yt-dlp` uses `_SilentLogger()`, `UrlValidator.sanitizeForLog()` strips paths/query strings, and `DiagnosticLogger.redactSensitiveText()` scrubs Authorization/Bearer/Cookie/Token/API-key/query-signature parameters.

---

## 4. Android Compatibility Matrix (API 26–37)

| Android Version | Key Behavior / Policy | Status |
| --- | --- | --- |
| API 26–28 (8.0–9) | Legacy app-private external `Movies`/`Music` dir shared via `FileProvider`. | Supported |
| API 29 (10) | Scoped storage via `MediaStore` with `IS_PENDING = 1` until copy verified. | Supported |
| API 33 (13) | Runtime `POST_NOTIFICATIONS` permission flow (graceful fallback if denied). | Supported |
| API 34 (14) | Explicit `foregroundServiceType="dataSync"` on `DownloadService`. | Supported |
| API 35–37 (15–17) | `DownloadService.onTimeout()` pauses active tasks cleanly, releases WakeLock, and calls `stopSelf()`. `ffmpeg-kit-16kb` aligned for 16 KB page sizes. | Supported |

---

## 5. Core Dependency Compatibility Matrix

| Component | Version |
| --- | --- |
| Android Gradle Plugin (AGP) | `9.1.1` |
| Kotlin | `2.4.21` |
| Compose BOM | `2026.06.01` |
| Chaquopy / Python | `17.2.0` / Python `3.11` |
| `yt-dlp` / `yt-dlp-ejs` / `certifi` | `2026.12.12` / `0.9.0` / `2026.11.20` |
| `ffmpeg-kit-16kb` | `6.1.1` |
| Room | `2.7.0` (Schema v4, `MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`) |
| WorkManager | `2.12.0` |
| Media3 | `1.11.1` |
| Coil | `2.7.0` |

---

## 6. How to Run Hardware Profiling & Benchmarks

1. Build a profileable/release build on a physical `arm64-v8a` device (recommended API 29+ and API 35+).
2. **Startup & UI Jank**: Use Android Studio Profiler → **CPU / System Trace** and `adb shell am start -W` to record cold-start TTID, verifying Python initializes lazily on first extraction rather than on app launch.
3. **Memory**: Use **Memory Profiler** across 10+ repeated extractions and large format lists, then send `adb shell am send-trim-memory <package> RUNNING_LOW` to confirm `ExtractionCache` and Coil memory cache release cleanly.
4. **Battery & WakeLock**: Use **Power Profiler / Battery Historian** during a multi-file queue and while paused to confirm `SocialVideoDownloader::DownloadWakeLock` is only held during active transfer/mux stages.
5. **Network Resilience**: Test with Android Network Link Conditioner / airplane-mode toggling and verify transient retries stop at `maxRetries = 3` and permanent errors (403/404) fail immediately.

---

## 7. Known Limitations

- Signed CDN URLs from some platforms expire after short TTLs; resuming after expiration requires re-analyzing the original URL.
- Live hardware profiling numbers and real-world YouTube JS challenge behavior depend on whether a local JS runtime binary (e.g., QuickJS) is present on the target device.
- Robolectric unit tests run pinned to SDK 36 because Robolectric 4.16.1 does not yet emulate API 37.
