"""
Social Video Downloader - Local yt-dlp Download Engine (Phase 2)

Extends Phase 1 extraction without breaking downloader_engine.py.
Runs entirely on-device inside Android via Chaquopy (Python 3.11).

Key guarantees:
- Uses yt-dlp progress_hooks to push throttled thread-safe updates to Kotlin.
- Never logs cookies, auth headers, or sensitive URL query parameters.
- Supports cooperative pause (preserving .part files for HTTP Range resume) and
  cancel (cleaning up partial temporary files).
- Supports downloading progressive streams, audio-only streams, or separate
  video-only + audio-only streams for native in-process FFmpegKit muxing.
"""

from __future__ import annotations

import json
import os
import shutil
import socket
import threading
import time
from typing import Any, Callable, Dict, List, Optional, Tuple

import downloader_engine as _core

try:
    import yt_dlp
    from yt_dlp.utils import DownloadError, ExtractorError, UnsupportedError
except Exception:
    yt_dlp = None  # type: ignore[assignment]
    DownloadError = Exception  # type: ignore[misc,assignment]
    ExtractorError = Exception  # type: ignore[misc,assignment]
    UnsupportedError = Exception  # type: ignore[misc,assignment]


DEFAULT_DOWNLOAD_TIMEOUT_SECONDS = 600
PROGRESS_EMIT_INTERVAL_SEC = 0.25

_control_lock = threading.Lock()
_pause_events: Dict[str, threading.Event] = {}
_cancel_events: Dict[str, threading.Event] = {}


class _DownloadPaused(Exception):
    """Sentinel raised inside yt-dlp progress hook to halt safely while keeping .part files."""


class _DownloadCancelled(Exception):
    """Sentinel raised inside yt-dlp progress hook to abort and remove temp files."""


class _DownloadBlockedContent(Exception):
    """Sentinel raised inside yt-dlp match_filter when adult/explicit metadata is detected."""


_JSON_SEPARATORS = (",", ":")


def _emit_progress(callback: Any, payload: Dict[str, Any]) -> None:
    """Safely invoke Kotlin callback bridge with UTF-8 JSON payload."""
    if callback is None:
        return
    try:
        serialized = json.dumps(payload, ensure_ascii=False, separators=_JSON_SEPARATORS)
        if callable(callback):
            callback(serialized)
        elif hasattr(callback, "onProgress"):
            callback.onProgress(serialized)
    except Exception:
        # Never crash download engine because a UI/listener callback threw
        pass


def _safe_int(value: Any) -> Optional[int]:
    if isinstance(value, bool) or value is None:
        return None
    try:
        iv = int(value)
        return iv if iv >= 0 else None
    except (ValueError, TypeError):
        return None


def _safe_float(value: Any) -> Optional[float]:
    if isinstance(value, bool) or value is None:
        return None
    try:
        fv = float(value)
        return fv if fv >= 0.0 else None
    except (ValueError, TypeError):
        return None


def _result_json(
    success: bool,
    status: str,
    *,
    video_path: Optional[str] = None,
    audio_path: Optional[str] = None,
    single_path: Optional[str] = None,
    detected_ext: Optional[str] = None,
    downloaded_bytes: int = 0,
    total_bytes: Optional[int] = None,
    can_resume: bool = False,
    error_code: Optional[str] = None,
    error: Optional[str] = None,
) -> str:
    return json.dumps(
        {
            "success": success,
            "status": status,
            "video_path": video_path,
            "audio_path": audio_path,
            "single_path": single_path,
            "detected_ext": detected_ext,
            "downloaded_bytes": max(0, int(downloaded_bytes or 0)),
            "total_bytes": total_bytes,
            "can_resume": can_resume,
            "error_code": error_code,
            "error": error,
        },
        ensure_ascii=False,
        separators=_JSON_SEPARATORS,
    )


def _classify_download_error(exc: BaseException) -> Tuple[str, str, bool]:
    """Return (error_code, sanitized_message, can_resume)."""
    msg = (str(exc) or type(exc).__name__).lower()

    if isinstance(exc, UnsupportedError) or "unsupported url" in msg:
        return ("UNSUPPORTED_URL", "Unsupported URL or platform.", False)

    if (
        "http error 429" in msg
        or "too many requests" in msg
        or "rate limit" in msg
        or "rate-limit" in msg
    ):
        return (
            "RATE_LIMITED",
            "Platform rate-limited the download (HTTP 429). Retry with backoff.",
            True,
        )

    if "http error 403" in msg or "403" in msg or "expired" in msg or "410" in msg:
        return (
            "EXPIRED_OR_FORBIDDEN_URL",
            "Media stream link expired or access was forbidden (HTTP 403/410).",
            False,
        )

    if "http error 404" in msg or "404" in msg or "video unavailable" in msg or "private video" in msg:
        return (
            "VIDEO_UNAVAILABLE",
            "The video is private, removed, or unavailable.",
            False,
        )

    if "requested format is not available" in msg or "no video formats found" in msg:
        return (
            "UNSUPPORTED_FORMAT",
            "Selected format is no longer available from the source.",
            False,
        )

    if "no space left" in msg or "enospc" in msg or "disk full" in msg:
        return (
            "INSUFFICIENT_STORAGE",
            "Not enough free storage space to complete the download.",
            False,
        )

    if "js challenge" in msg or "no supported javascript runtime" in msg:
        return (
            "JS_RUNTIME_UNAVAILABLE",
            "A local JavaScript runtime (e.g., QuickJS) is required for this source.",
            False,
        )

    if (
        isinstance(exc, (socket.timeout, TimeoutError))
        or "timed out" in msg
        or "network is unreachable" in msg
        or "connection reset" in msg
        or "connection refused" in msg
        or "failed to resolve" in msg
        or "temporary failure" in msg
        or "unable to download" in msg
        or "read timed out" in msg
    ):
        return (
            "NETWORK_INTERRUPTED",
            "Network interrupted while downloading media.",
            True,
        )

    if "http error 5" in msg or "502" in msg or "503" in msg or "504" in msg:
        return (
            "SERVER_UNAVAILABLE",
            "Remote server is temporarily unavailable.",
            True,
        )

    if "http error" in msg:
        return ("HTTP_ERROR", "Remote server returned an HTTP error.", True)

    safe_text = (str(exc) or "Download failed.").split("http")[0].strip()[:220]
    return ("DOWNLOAD_FAILED", safe_text or "Download failed.", True)


def _find_downloaded_file(task_dir: str, prefix: str, preferred_path: Optional[str] = None) -> Optional[str]:
    if preferred_path and os.path.isfile(preferred_path) and not preferred_path.endswith(".part"):
        return preferred_path

    if not os.path.isdir(task_dir):
        return None

    candidates: List[str] = []
    for name in os.listdir(task_dir):
        if name.endswith(".part") or name.endswith(".ytdl") or name.endswith(".temp"):
            continue
        if name.startswith(prefix):
            full = os.path.join(task_dir, name)
            if os.path.isfile(full) and os.path.getsize(full) > 0:
                candidates.append(full)

    if not candidates:
        return None
    candidates.sort(key=lambda p: os.path.getsize(p), reverse=True)
    return candidates[0]


def _sum_dir_bytes(task_dir: str) -> int:
    if not os.path.isdir(task_dir):
        return 0
    total = 0
    for name in os.listdir(task_dir):
        full = os.path.join(task_dir, name)
        if os.path.isfile(full):
            try:
                total += os.path.getsize(full)
            except OSError:
                pass
    return total


def _has_partial_files(task_dir: str) -> bool:
    if not os.path.isdir(task_dir):
        return False
    return any(
        name.endswith(".part") or (os.path.isfile(os.path.join(task_dir, name)) and os.path.getsize(os.path.join(task_dir, name)) > 0)
        for name in os.listdir(task_dir)
    )


def _cleanup_dir(task_dir: str) -> None:
    try:
        if os.path.isdir(task_dir):
            shutil.rmtree(task_dir, ignore_errors=True)
    except Exception:
        pass


def pause_download(task_id: str) -> bool:
    """Signal an active download to pause safely, preserving .part files for resume."""
    if not task_id:
        return False
    with _control_lock:
        ev = _pause_events.get(task_id)
        if ev is not None:
            ev.set()
            return True
    return False


def cancel_download(task_id: str) -> bool:
    """Signal an active download to cancel and clean up partial files."""
    if not task_id:
        return False
    with _control_lock:
        ev = _cancel_events.get(task_id)
        if ev is not None:
            ev.set()
            return True
    return False


def _download_single_stream(
    url: str,
    format_expr: str,
    task_dir: str,
    file_prefix: str,
    stream_role: str,
    pause_event: threading.Event,
    cancel_event: threading.Event,
    callback: Any,
    task_id: str,
    progress_offset: float,
    progress_weight: float,
    cumulative_base_bytes: int,
    estimated_overall_total: Optional[int],
    custom_js_runtime_path: Optional[str],
    allow_resume: bool,
    socket_timeout: int,
) -> Tuple[str, Optional[str], int, Optional[int]]:
    """
    Download one stream (progressive, audio-only, or one leg of a video+audio pair).
    Returns (file_path, ext, downloaded_bytes, total_bytes).
    """
    runtime_name, runtime_path = _core._detect_js_runtime(custom_js_runtime_path)
    last_emit = [0.0]
    stream_downloaded = [0]
    stream_total: List[Optional[int]] = [None]
    captured_filename: List[Optional[str]] = [None]

    def _progress_hook(d: Dict[str, Any]) -> None:
        if cancel_event.is_set():
            raise _DownloadCancelled("Cancelled by user.")
        if pause_event.is_set():
            raise _DownloadPaused("Paused by user.")

        status = d.get("status")
        filename = d.get("filename")
        if isinstance(filename, str) and filename:
            captured_filename[0] = filename

        downloaded = _safe_int(d.get("downloaded_bytes")) or 0
        total = _safe_int(d.get("total_bytes")) or _safe_int(d.get("total_bytes_estimate"))
        speed = _safe_float(d.get("speed"))
        eta = _safe_int(d.get("eta"))

        stream_downloaded[0] = downloaded
        if total is not None and total > 0:
            stream_total[0] = total

        now = time.monotonic()
        if status == "downloading":
            if now - last_emit[0] < PROGRESS_EMIT_INTERVAL_SEC:
                return
            last_emit[0] = now

            if total and total > 0:
                stream_ratio = min(1.0, max(0.0, downloaded / float(total)))
            else:
                stream_ratio = 0.0
            overall_pct = min(99.0, max(0.0, (progress_offset + stream_ratio * progress_weight) * 100.0))

            overall_downloaded = cumulative_base_bytes + downloaded
            overall_total = estimated_overall_total
            if overall_total is None and total is not None and progress_weight >= 0.99:
                overall_total = total

            _emit_progress(
                callback,
                {
                    "task_id": task_id,
                    "stage": "DOWNLOADING",
                    "stream_role": stream_role,
                    "percent": round(overall_pct, 1),
                    "downloaded_bytes": overall_downloaded,
                    "total_bytes": overall_total,
                    "speed_bps": speed,
                    "eta_seconds": eta,
                },
            )
        elif status == "finished":
            last_emit[0] = now
            finished_pct = min(99.0, (progress_offset + progress_weight) * 100.0)
            _emit_progress(
                callback,
                {
                    "task_id": task_id,
                    "stage": "DOWNLOADING",
                    "stream_role": stream_role,
                    "percent": round(finished_pct, 1),
                    "downloaded_bytes": cumulative_base_bytes + max(downloaded, total or 0),
                    "total_bytes": estimated_overall_total or total,
                    "speed_bps": None,
                    "eta_seconds": 0,
                },
            )

    outtmpl = os.path.join(task_dir, f"{file_prefix}.%(ext)s")

    def _content_safety_filter(info_dict: Dict[str, Any], *, incomplete: bool = False) -> Optional[str]:
        if isinstance(info_dict, dict):
            ext_name = info_dict.get("extractor_key") or info_dict.get("extractor")
            reason = _core._check_adult_content(info_dict, ext_name)
            if reason is not None:
                raise _DownloadBlockedContent(reason)
        return None

    ydl_opts: Dict[str, Any] = {
        "format": format_expr,
        "outtmpl": outtmpl,
        "noplaylist": True,
        "quiet": True,
        "no_warnings": True,
        "color": "no_color",
        "continuedl": bool(allow_resume),
        "nopart": False,
        "retries": 3,
        "fragment_retries": 3,
        "socket_timeout": max(10, min(socket_timeout, 30)),
        "cachedir": False,
        "no_check_certificate": False,
        "concurrent_fragment_downloads": 1,
        "logger": _core._SilentLogger(),
        "progress_hooks": [_progress_hook],
        "match_filter": _content_safety_filter,
        "http_headers": {
            "Accept-Language": "en-US,en;q=0.9,ar;q=0.8",
        },
        # Disable internal yt-dlp postprocessors; native FFmpegKit handles mux/convert in Kotlin
        "postprocessors": [],
    }

    if runtime_name and runtime_path:
        ydl_opts["js_runtimes"] = {runtime_name: {"path": runtime_path}}

    with yt_dlp.YoutubeDL(ydl_opts) as ydl:
        ydl.download([url])

    if cancel_event.is_set():
        raise _DownloadCancelled("Cancelled by user.")
    if pause_event.is_set():
        raise _DownloadPaused("Paused by user.")

    final_path = _find_downloaded_file(task_dir, file_prefix, captured_filename[0])
    if not final_path or not os.path.isfile(final_path):
        raise RuntimeError("Downloaded stream file could not be located.")

    file_size = os.path.getsize(final_path)
    if file_size <= 0:
        raise RuntimeError("Downloaded stream file is empty.")

    _, ext = os.path.splitext(final_path)
    detected_ext = ext.lstrip(".").lower() if ext else None
    return final_path, detected_ext, file_size, stream_total[0] or file_size


def download_media(
    url: str,
    format_expression: str,
    task_dir: str,
    task_id: str,
    callback: Any = None,
    separate_video_id: Optional[str] = None,
    separate_audio_id: Optional[str] = None,
    expected_total_bytes: Optional[int] = None,
    allow_resume: bool = True,
    custom_js_runtime_path: Optional[str] = None,
    socket_timeout: int = 25,
) -> str:
    """
    Download selected video/audio stream(s) into app-private task_dir.

    Returns JSON describing either:
    - single_path (progressive video or audio-only), or
    - video_path + audio_path (for Kotlin FFmpegKit muxing).
    """
    if yt_dlp is None:
        return _result_json(
            False,
            "FAILED",
            error_code="YTDLP_INIT_ERROR",
            error="yt-dlp engine failed to initialize.",
            can_resume=False,
        )

    cleaned_url, validation_error = _core._validate_url(url)
    if validation_error or cleaned_url is None:
        return _result_json(
            False,
            "FAILED",
            error_code="INVALID_URL",
            error=validation_error or "Invalid URL.",
            can_resume=False,
        )

    if not task_dir or not isinstance(task_dir, str):
        return _result_json(
            False,
            "FAILED",
            error_code="INVALID_OUTPUT_DIR",
            error="Invalid temporary download directory.",
            can_resume=False,
        )

    resolved_task_dir = os.path.realpath(task_dir)
    if "\x00" in resolved_task_dir or ".." in os.path.normpath(task_dir).split(os.sep):
        return _result_json(
            False,
            "FAILED",
            error_code="INVALID_OUTPUT_DIR",
            error="Invalid temporary download directory.",
            can_resume=False,
        )
    task_dir = resolved_task_dir
    os.makedirs(task_dir, exist_ok=True)

    pause_event = threading.Event()
    cancel_event = threading.Event()
    with _control_lock:
        _pause_events[task_id] = pause_event
        _cancel_events[task_id] = cancel_event

    _emit_progress(
        callback,
        {
            "task_id": task_id,
            "stage": "PREPARING",
            "stream_role": "single",
            "percent": 0.0,
            "downloaded_bytes": _sum_dir_bytes(task_dir),
            "total_bytes": expected_total_bytes if expected_total_bytes and expected_total_bytes > 0 else None,
            "speed_bps": None,
            "eta_seconds": None,
        },
    )

    try:
        video_id = separate_video_id.strip() if isinstance(separate_video_id, str) and separate_video_id.strip() else None
        audio_id = separate_audio_id.strip() if isinstance(separate_audio_id, str) and separate_audio_id.strip() else None
        est_total = expected_total_bytes if expected_total_bytes and expected_total_bytes > 0 else None

        if video_id and audio_id:
            # Separate adaptive streams -> download video leg (0%..75%) then audio leg (75%..100%)
            video_path, video_ext, video_bytes, _ = _download_single_stream(
                url=cleaned_url,
                format_expr=video_id,
                task_dir=task_dir,
                file_prefix="stream_video",
                stream_role="video",
                pause_event=pause_event,
                cancel_event=cancel_event,
                callback=callback,
                task_id=task_id,
                progress_offset=0.0,
                progress_weight=0.75,
                cumulative_base_bytes=0,
                estimated_overall_total=est_total,
                custom_js_runtime_path=custom_js_runtime_path,
                allow_resume=allow_resume,
                socket_timeout=socket_timeout,
            )

            audio_path, _, audio_bytes, _ = _download_single_stream(
                url=cleaned_url,
                format_expr=audio_id,
                task_dir=task_dir,
                file_prefix="stream_audio",
                stream_role="audio",
                pause_event=pause_event,
                cancel_event=cancel_event,
                callback=callback,
                task_id=task_id,
                progress_offset=0.75,
                progress_weight=0.25,
                cumulative_base_bytes=video_bytes,
                estimated_overall_total=est_total,
                custom_js_runtime_path=custom_js_runtime_path,
                allow_resume=allow_resume,
                socket_timeout=socket_timeout,
            )

            return _result_json(
                True,
                "DOWNLOADED",
                video_path=video_path,
                audio_path=audio_path,
                detected_ext=video_ext,
                downloaded_bytes=video_bytes + audio_bytes,
                total_bytes=video_bytes + audio_bytes,
                can_resume=False,
            )
        else:
            safe_expr = (format_expression or "best[ext=mp4]/best").strip()
            single_path, single_ext, single_bytes, _ = _download_single_stream(
                url=cleaned_url,
                format_expr=safe_expr,
                task_dir=task_dir,
                file_prefix="stream_single",
                stream_role="single",
                pause_event=pause_event,
                cancel_event=cancel_event,
                callback=callback,
                task_id=task_id,
                progress_offset=0.0,
                progress_weight=1.0,
                cumulative_base_bytes=0,
                estimated_overall_total=est_total,
                custom_js_runtime_path=custom_js_runtime_path,
                allow_resume=allow_resume,
                socket_timeout=socket_timeout,
            )

            return _result_json(
                True,
                "DOWNLOADED",
                single_path=single_path,
                detected_ext=single_ext,
                downloaded_bytes=single_bytes,
                total_bytes=single_bytes,
                can_resume=False,
            )

    except _DownloadPaused:
        current_bytes = _sum_dir_bytes(task_dir)
        has_part = _has_partial_files(task_dir)
        return _result_json(
            False,
            "PAUSED",
            downloaded_bytes=current_bytes,
            total_bytes=expected_total_bytes if expected_total_bytes and expected_total_bytes > 0 else None,
            can_resume=has_part or True,
            error_code="PAUSED",
            error="Download paused; partial data preserved for resume where supported.",
        )

    except _DownloadCancelled:
        _cleanup_dir(task_dir)
        return _result_json(
            False,
            "CANCELLED",
            downloaded_bytes=0,
            can_resume=False,
            error_code="CANCELLED",
            error="Download cancelled and temporary files removed.",
        )

    except _DownloadBlockedContent as exc:
        _cleanup_dir(task_dir)
        return _result_json(
            False,
            "FAILED",
            downloaded_bytes=0,
            can_resume=False,
            error_code="RESTRICTED_ADULT_CONTENT",
            error=f"Blocked adult or sexually explicit content ({str(exc)}).",
        )

    except Exception as exc:
        if cancel_event.is_set():
            _cleanup_dir(task_dir)
            return _result_json(
                False,
                "CANCELLED",
                downloaded_bytes=0,
                can_resume=False,
                error_code="CANCELLED",
                error="Download cancelled and temporary files removed.",
            )
        if pause_event.is_set():
            return _result_json(
                False,
                "PAUSED",
                downloaded_bytes=_sum_dir_bytes(task_dir),
                total_bytes=expected_total_bytes if expected_total_bytes and expected_total_bytes > 0 else None,
                can_resume=True,
                error_code="PAUSED",
                error="Download paused.",
            )

        code, msg, can_resume = _classify_download_error(exc)
        current_bytes = _sum_dir_bytes(task_dir)
        if not can_resume:
            _cleanup_dir(task_dir)
            current_bytes = 0
        return _result_json(
            False,
            "FAILED",
            downloaded_bytes=current_bytes,
            total_bytes=expected_total_bytes if expected_total_bytes and expected_total_bytes > 0 else None,
            can_resume=can_resume,
            error_code=code,
            error=msg,
        )

    finally:
        with _control_lock:
            _pause_events.pop(task_id, None)
            _cancel_events.pop(task_id, None)
