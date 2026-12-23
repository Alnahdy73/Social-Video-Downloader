# Technical Notes — Phase 1 & Phase 2

## 1. YouTube Compatibility (`yt-dlp-ejs` & JavaScript Runtimes)

- `yt-dlp`, `yt-dlp-ejs`, and `certifi` are packaged inside the APK via **Chaquopy 17.2.0** (Python **3.11**).
- Standard Android devices do **not** ship Node.js, Deno, or QuickJS binaries. Without a bundled QuickJS binary, YouTube may return partial formats or fail with `JS_RUNTIME_UNAVAILABLE`.
- The app **never** downloads or executes remote binaries/scripts; it reports JS runtime status transparently in both the warning banner and Engine Diagnostics sheet.

## 2. FFmpeg Integration (Phase 2)

- The original `com.arthenica:ffmpeg-kit-*` artifacts were retired from Maven Central.
- Phase 2 integrates **`com.moizhassan.ffmpeg:ffmpeg-kit-16kb:6.1.1`**, a community-maintained FFmpegKit build aligned for **16 KB ELF memory pages** (`arm64-v8a`, required on modern Android 15+ devices).
- **Why in-process FFmpegKit instead of Python `ffmpeg-python`?**
  - Python wrappers do not include an Android FFmpeg executable.
  - Android 10+ enforces W^X rules restricting `execve()` from writable app directories (`filesDir`).
  - Executing `FFmpegKit` in-process via JNI cleanly avoids W^X blocks and reports real native library availability via `FFmpegKitConfig.getFFmpegVersion()`.
- **Lossless muxing strategy**:
  1. First attempts `-map 0:v:0 -map 1:a:0 -c copy` (plus `-movflags +faststart` for MP4).
  2. If MP4 stream copy fails (e.g., Opus audio in MP4), automatically retries with `-c:v copy -c:a aac -b:a 192k -movflags +faststart`.
  3. Audio extraction supports lossless M4A copy (with AAC fallback) and MP3 via `libmp3lame -q:a 2`.
- **Missing FFmpeg handling**: `FFmpegStreamMuxer.getStatus()` probes the actual native library at runtime; if unavailable on a specific CPU ABI, video-only merge options are disabled cleanly and the user is prompted to choose a progressive stream.

## 3. Background Execution & Android 14–16 Compliance

- **`DownloadService`** declares `android:foregroundServiceType="dataSync"` with `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_DATA_SYNC` permissions.
- **Android 15+ `onTimeout()`**: Implements `Service.onTimeout(startId, fgsType)` to gracefully pause active transfers (preserving `.part` files) and call `stopSelf()` before the OS raises `RemoteServiceException` for the rolling 6-hour `dataSync` quota.
- **`POST_NOTIFICATIONS`**: Requested via Compose runtime permission launcher on Android 13+ before starting downloads; downloads still proceed cleanly if denied.
- **WorkManager (`DownloadMaintenanceWorker`)**: Handles deferred periodic cleanup of orphaned temp directories older than 24 hours without consuming foreground service quota.

## 4. Pause / Resume Honesty

- Pause signals a cooperative `threading.Event` inside `downloader_service.py`'s yt-dlp progress hook, halting transfer safely while keeping `.part` files (`continuedl: True`, `nopart: False`).
- Resume re-queues the task and lets yt-dlp send HTTP Range headers where the remote server supports partial content (`Accept-Ranges: bytes`). If a server or expired signed URL does not support resuming, yt-dlp restarts cleanly from the beginning.
- Cancel signals both Python and active `FFmpegKit` sessions and deletes all incomplete temp files.

## 5. Scoped Storage & Privacy

- Uses **Android MediaStore** (`Movies/SocialVideoDownloader`, `Music/SocialVideoDownloader`) with `IS_PENDING = 1` during copy -> size verification -> `IS_PENDING = 0`. Incomplete files never appear in Gallery or Music apps.
- **No** `MANAGE_EXTERNAL_STORAGE` or broad `READ_MEDIA_*` permissions.
- **Privacy minimization**: Raw `sourceUrl` is stored locally in Room strictly while a task is `QUEUED` / `ACTIVE` / `PAUSED` / `FAILED` (for resume/retry) and cleared to `""` immediately upon `COMPLETED`. Cookies and auth headers are never logged or stored.
- **Legal compliance**: Never bypasses DRM or protected access controls. Only download media you are authorized to download.

## 6. Real-Device Phase 2 Testing Guide

1. **Progressive Download**: Analyze an authorized public HTTPS MP4 link -> pick a Video+Audio format -> **Download Options** -> verify **Movies** destination -> **Start Download**. Confirm notification appears, progress updates live, and file appears in Android Gallery / Photos after completion.
2. **Adaptive Video + Audio FFmpeg Merge**: Select a **Video only** format -> verify auto-paired compatible audio track & FFmpeg ready indicator -> download -> verify stage transitions `DOWNLOADING` -> `MERGING` -> `COMPLETED` with playable audio and video.
3. **Audio Extraction**: Select an **Audio only** format -> test `M4A` and `MP3` -> confirm file lands in **Music/SocialVideoDownloader** and opens in a media player.
4. **Background & Notification Controls**: Start a large authorized test download -> press Home -> verify notification progress continues -> tap **Pause** in notification -> reopen app -> tap **Resume**.
5. **Queue & Concurrency**: Enqueue 2–3 distinct downloads with default concurrency `1` -> confirm only 1 runs actively while others show `Queue #1`, `Queue #2`. Test switching concurrency to `2`. Verify duplicate enqueue shows the duplicate snackbar.
6. **Completed Actions**: Tap **Open**, **Share**, **Details**, and **Delete** (test both *List only* and *Delete file*).
7. **Arabic RTL & Dark Mode**: Switch to **العربية (RTL)** and **Dark** theme -> verify all sheets, progress bars, badges, filters, and dialogs mirror cleanly.
