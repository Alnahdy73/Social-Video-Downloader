"""
Social Video Downloader - Local yt-dlp Extraction Engine (Phase 1)

Runs entirely locally inside Android via Chaquopy (Python 3.11).
Extracts video metadata and format lists WITHOUT downloading media files.
Never logs cookies, auth headers, or sensitive URL query parameters.
"""

from __future__ import annotations

import gc
import ipaddress
import importlib.util
import json
import os
import re
import shutil
import socket
import sys
import threading
from typing import Any, Dict, List, Optional, Tuple
from urllib.parse import urlsplit, urlunsplit

# Configure CA certificates for HTTPS on Android before importing networking libraries.
try:
    import certifi

    _ca_bundle = certifi.where()
    if _ca_bundle and os.path.isfile(_ca_bundle):
        os.environ.setdefault("SSL_CERT_FILE", _ca_bundle)
        os.environ.setdefault("REQUESTS_CA_BUNDLE", _ca_bundle)
except Exception:
    _ca_bundle = None

try:
    import yt_dlp
    from yt_dlp.utils import DownloadError, ExtractorError, UnsupportedError

    _YTDLP_IMPORT_ERROR: Optional[str] = None
except Exception as exc:
    yt_dlp = None  # type: ignore[assignment]
    DownloadError = Exception  # type: ignore[misc,assignment]
    ExtractorError = Exception  # type: ignore[misc,assignment]
    UnsupportedError = Exception  # type: ignore[misc,assignment]
    _YTDLP_IMPORT_ERROR = f"{type(exc).__name__}"


MAX_URL_LENGTH = 2048
MAX_NORMALIZED_FORMATS = 250
DEFAULT_TIMEOUT_SECONDS = 30
ALLOWED_SCHEMES = {"http", "https"}
CONTROL_CHARS_RE = re.compile(r"[\x00-\x1f\x7f\s]")
_JSON_SEPARATORS = (",", ":")

# Thread-safe map of active extraction cancellation events keyed by request_id.
_cancel_lock = threading.Lock()
_cancel_events: Dict[str, threading.Event] = {}

# Cached JS runtime detection result keyed by custom_path (avoids repeated shutil.which scans).
_js_cache_lock = threading.Lock()
_js_runtime_cache: Dict[str, Tuple[Optional[str], Optional[str]]] = {}

# Known local JS runtimes supported by modern yt-dlp EJS challenge solving.
_SUPPORTED_JS_RUNTIMES: Tuple[Tuple[str, Tuple[str, ...]], ...] = (
    ("quickjs", ("qjs", "quickjs", "quickjs-ng")),
    ("deno", ("deno",)),
    ("node", ("node",)),
    ("bun", ("bun",)),
)

# Content safety filter limits & compiled patterns (English + normalized Arabic)
ADULT_AGE_LIMIT_THRESHOLD = 18
MAX_METADATA_LIST_ITEMS = 30
MAX_METADATA_ITEM_LEN = 64
MAX_DESCRIPTION_LEN = 500

_ADULT_EXTRACTOR_TOKENS = (
    "pornhub",
    "xvideos",
    "xnxx",
    "xhamster",
    "redtube",
    "youporn",
    "tube8",
    "spankbang",
    "stripchat",
    "chaturbate",
    "onlyfans",
    "fansly",
    "brazzers",
    "eporner",
    "hqporner",
    "txxx",
    "beeg",
    "motherless",
    "tnaflix",
    "drtuber",
    "porntrex",
    "pornone",
    "rule34",
    "e621",
    "hentaihaven",
    "nhentai",
    "hanime",
    "cam4",
    "bongacams",
    "myfreecams",
    "livejasmin",
    "manyvids",
    "clips4sale",
    "fapello",
    "coomer",
    "kemono",
    "adultswim_xxx",
)

_ARABIC_DIACRITICS_RE = re.compile(r"[\u064B-\u065F\u0670\u0640]")
_SEPARATORS_RE = re.compile(r"[_\-#/.,;:!?()\[\]{}\"'«»|*+~`^=<>]+")
_MULTISPACE_RE = re.compile(r"\s+")

_EXPLICIT_EN_TERMS_RE = re.compile(
    r"(?<![a-z0-9])(?:"
    r"porn|porno|pornography|pornographic|xxx|nsfw|hentai|rule34|"
    r"pornhub|xvideos|xnxx|xhamster|redtube|youporn|spankbang|onlyfans|"
    r"chaturbate|stripchat|brazzers|bangbros|naughtyamerica|"
    r"camgirl|camshow|blowjob|handjob|footjob|deepthroat|creampie|"
    r"cumshot|gangbang|bukkake|threesome|foursome|milf|dildo|vibrator|"
    r"masturbat(?:e|ion|ing)|orgasm|ejaculat(?:e|ion)|softcore|hardcore\s+porn|"
    r"sex\s+tape|sextape|sex\s+video|sex\s+clip|full\s+sex|hot\s+sex|"
    r"anal\s+sex|oral\s+sex|group\s+sex|sex\s+scene|porn\s+video|"
    r"nude\s+video|naked\s+girls?|erotic\s+video|explicit\s+sex|"
    r"pussy|boobs|boobies|tits|titties"
    r")(?![a-z0-9])",
    re.IGNORECASE,
)

_EXPLICIT_TAG_EN_RE = re.compile(
    r"(?<![a-z0-9])(?:"
    r"adult|erotica|erotic|sex|sexy|nude|nudes|naked|lewd|fetish|bdsm|18plus|r18"
    r")(?![a-z0-9])",
    re.IGNORECASE,
)

_EXPLICIT_18_PLUS_RE = re.compile(r"(?:^|[\s\[\(\-_#])\+?\s*18\s*\+(?:$|[\s\]\)\-_#])")

_EXPLICIT_AR_TERMS_RE = re.compile(
    r"(?:^|\s)(?:ال|و|ب|ل)?"
    r"(?:"
    r"سكس|سيكس|سكسي|سكسيه|اباحي|اباحيه|اباحيات|بورن|بورنو|هنتاي|"
    r"نيك|ينيك|منيك|شرموطه|شرموط|قحبه|دعاره|تعري|"
    r"مقاطع\s+جنسيه|مقطع\s+جنسي|فيديو\s+جنسي|فيديوهات\s+جنسيه|"
    r"افلام\s+جنسيه|فيلم\s+جنسي|افلام\s+سكس|مقطع\s+سكس|فيديو\s+سكس|"
    r"ممارسه\s+الجنس|علاقه\s+جنسيه|جنس\s+صريح|محتوي\s+جنسي|"
    r"محتوي\s+اباحي|محتوي\s+للبالغين|للكبار\s+فقط|اغراء\s+جنسي|"
    r"مشاهد\s+جنسيه|مشهد\s+جنسي|مقاطع\s+فاضحه|فيديو\s+فاضح|"
    r"مص\s+زب|طيز"
    r")(?:\s|$)"
)

_EXPLICIT_TAG_AR_RE = re.compile(
    r"(?:^|\s)(?:ال|و)?"
    r"(?:"
    r"جنسي|جنسيه|جنس|للبالغين|عري|عاري|عاريه|فاضح|فاضحه|مثيره"
    r")(?:\s|$)"
)


def _normalize_text_for_safety(text: str) -> str:
    """Lowercase and normalize Arabic diacritics, alef variants, yaa/taa-marbuta, and separators."""
    cleaned = _ARABIC_DIACRITICS_RE.sub("", text).lower()
    cleaned = (
        cleaned.replace("أ", "ا")
        .replace("إ", "ا")
        .replace("آ", "ا")
        .replace("ٱ", "ا")
        .replace("ى", "ي")
        .replace("ة", "ه")
    )
    cleaned = _SEPARATORS_RE.sub(" ", cleaned)
    return _MULTISPACE_RE.sub(" ", cleaned).strip()


def _safe_str_list(raw: Any, max_items: int = MAX_METADATA_LIST_ITEMS) -> List[str]:
    if not isinstance(raw, list):
        return []
    out: List[str] = []
    for item in raw:
        s = _safe_str(item)
        if s:
            out.append(s[:MAX_METADATA_ITEM_LEN])
            if len(out) >= max_items:
                break
    return out


def _check_adult_content(info: Dict[str, Any], extractor_name: Optional[str]) -> Optional[str]:
    """
    Inspect yt-dlp metadata for adult / sexually explicit content signals.
    Returns a short reason string if blocked, or None if allowed.
    """
    age_limit = _safe_int(info.get("age_limit"))
    if age_limit is not None and age_limit >= ADULT_AGE_LIMIT_THRESHOLD:
        return "AGE_LIMIT_18_PLUS"

    ext_combined = " ".join(
        part for part in (
            _safe_str(extractor_name) or "",
            _safe_str(info.get("extractor")) or "",
            _safe_str(info.get("extractor_key")) or "",
        ) if part
    ).lower()
    if ext_combined:
        if any(token in ext_combined for token in _ADULT_EXTRACTOR_TOKENS):
            return "ADULT_EXTRACTOR"
        if re.search(r"(?<![a-z])(?:porn|hentai|nsfw|xxx)(?![a-z])", ext_combined):
            return "ADULT_EXTRACTOR"

    categories = _safe_str_list(info.get("categories"), max_items=20)
    tags = _safe_str_list(info.get("tags"), max_items=50)
    for meta_value in categories + tags:
        if _EXPLICIT_18_PLUS_RE.search(meta_value):
            return "ADULT_TAG_OR_CATEGORY"
        norm_meta = _normalize_text_for_safety(meta_value)
        if not norm_meta:
            continue
        if (
            _EXPLICIT_EN_TERMS_RE.search(norm_meta)
            or _EXPLICIT_TAG_EN_RE.search(norm_meta)
            or _EXPLICIT_AR_TERMS_RE.search(norm_meta)
            or _EXPLICIT_TAG_AR_RE.search(norm_meta)
        ):
            return "ADULT_TAG_OR_CATEGORY"

    title = _safe_str(info.get("title")) or ""
    description = (_safe_str(info.get("description")) or "")[:MAX_DESCRIPTION_LEN]
    for text_field in (title, description):
        if not text_field:
            continue
        if _EXPLICIT_18_PLUS_RE.search(text_field):
            return "EXPLICIT_TEXT_METADATA"
        norm_text = _normalize_text_for_safety(text_field)
        if norm_text and (
            _EXPLICIT_EN_TERMS_RE.search(norm_text)
            or _EXPLICIT_AR_TERMS_RE.search(norm_text)
        ):
            return "EXPLICIT_TEXT_METADATA"

    return None



def _sanitize_url_for_error(url: str) -> str:
    """Return scheme + host only to avoid leaking tokens/query params."""
    try:
        parts = urlsplit(url)
        if not parts.scheme or not parts.netloc:
            return "<invalid>"
        return urlunsplit((parts.scheme, parts.hostname or "", "", "", ""))
    except Exception:
        return "<invalid>"


def _error_response(
    error_code: str,
    message: str,
    *,
    js_runtime_available: bool = False,
    js_runtime_name: Optional[str] = None,
    retryable: bool = False,
) -> str:
    return json.dumps(
        {
            "success": False,
            "error_code": error_code,
            "error": message,
            "retryable": retryable,
            "engine": {
                "js_runtime_available": js_runtime_available,
                "js_runtime": js_runtime_name,
            },
        },
        ensure_ascii=False,
        separators=_JSON_SEPARATORS,
    )


def _validate_url(raw_url: str) -> Tuple[Optional[str], Optional[str]]:
    """Validate URL format, scheme, length, and reject local/private hosts."""
    if not isinstance(raw_url, str):
        return None, "URL must be a string."

    cleaned = raw_url.strip()
    if not cleaned:
        return None, "URL cannot be empty."

    if len(cleaned) > MAX_URL_LENGTH:
        return None, f"URL exceeds maximum length of {MAX_URL_LENGTH} characters."

    if CONTROL_CHARS_RE.search(cleaned):
        return None, "URL contains invalid whitespace or control characters."

    try:
        parsed = urlsplit(cleaned)
    except ValueError:
        return None, "Malformed URL syntax."

    scheme = (parsed.scheme or "").lower()
    if scheme not in ALLOWED_SCHEMES:
        return None, "Only http and https URLs are supported."

    if parsed.username is not None or parsed.password is not None:
        return None, "URLs containing embedded credentials are not supported."

    host = parsed.hostname
    if not host:
        return None, "URL must include a valid public domain name."

    lower_host = host.lower().rstrip(".")
    if not lower_host or "." not in lower_host:
        # Also catch bare hostnames like 'localhost'
        return None, "URL must include a valid public domain name."

    if (
        lower_host in {"localhost", "localhost.localdomain"}
        or lower_host.endswith(".localhost")
        or lower_host.endswith(".local")
    ):
        return None, "Local addresses are not permitted."

    try:
        ip_obj = ipaddress.ip_address(lower_host)
        if isinstance(ip_obj, ipaddress.IPv6Address) and ip_obj.ipv4_mapped is not None:
            ip_obj = ip_obj.ipv4_mapped
        if (
            ip_obj.is_private
            or ip_obj.is_loopback
            or ip_obj.is_link_local
            or ip_obj.is_multicast
            or ip_obj.is_reserved
            or ip_obj.is_unspecified
        ):
            return None, "Private or reserved IP addresses are not permitted."
    except ValueError:
        # Not an IP literal; normal domain name.
        pass

    return cleaned, None


def _is_ejs_available() -> bool:
    """Check whether yt-dlp-ejs package is installed and importable."""
    try:
        return importlib.util.find_spec("yt_dlp_ejs") is not None
    except Exception:
        return False


def _detect_js_runtime(custom_path: Optional[str] = None) -> Tuple[Optional[str], Optional[str]]:
    """
    Detect an available executable JavaScript runtime WITHOUT downloading scripts.
    Results are cached per custom_path to avoid repeated filesystem PATH scans.
    Returns (runtime_name, executable_path) or (None, None).
    """
    cache_key = (custom_path or "").strip()
    with _js_cache_lock:
        if cache_key in _js_runtime_cache:
            return _js_runtime_cache[cache_key]

    result: Tuple[Optional[str], Optional[str]] = (None, None)
    if cache_key:
        if os.path.isfile(cache_key) and os.access(cache_key, os.X_OK):
            basename = os.path.basename(cache_key).lower()
            if "qjs" in basename or "quickjs" in basename:
                result = ("quickjs", cache_key)
            elif "deno" in basename:
                result = ("deno", cache_key)
            elif "node" in basename:
                result = ("node", cache_key)
            elif "bun" in basename:
                result = ("bun", cache_key)

    if result == (None, None):
        for runtime_name, binaries in _SUPPORTED_JS_RUNTIMES:
            for binary in binaries:
                found = shutil.which(binary)
                if found and os.access(found, os.X_OK):
                    result = (runtime_name, found)
                    break
            if result != (None, None):
                break

    with _js_cache_lock:
        if len(_js_runtime_cache) > 8:
            _js_runtime_cache.clear()
        _js_runtime_cache[cache_key] = result
    return result


def trim_memory() -> None:
    """Release temporary Python caches and run cyclic garbage collection under memory pressure."""
    with _js_cache_lock:
        _js_runtime_cache.clear()
    gc.collect()


def _clean_codec(value: Any) -> Optional[str]:
    if not isinstance(value, str):
        return None
    stripped = value.strip()
    if not stripped or stripped.lower() == "none":
        return None
    return stripped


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
        return fv if fv >= 0 else None
    except (ValueError, TypeError):
        return None


def _safe_str(value: Any) -> Optional[str]:
    if not isinstance(value, str):
        return None
    stripped = value.strip()
    return stripped if stripped else None


def _safe_http_url(value: Any) -> Optional[str]:
    """Only expose http/https thumbnail URLs."""
    text = _safe_str(value)
    if not text:
        return None
    try:
        parsed = urlsplit(text)
        if parsed.scheme.lower() in ALLOWED_SCHEMES and parsed.netloc:
            return text
    except ValueError:
        return None
    return None


def _normalize_format(raw: Dict[str, Any]) -> Optional[Dict[str, Any]]:
    """
    Convert a raw yt-dlp format dictionary into the Phase 1 JSON schema.
    Never invents missing resolutions, codecs, or file sizes.
    """
    format_id = _safe_str(raw.get("format_id"))
    ext = _safe_str(raw.get("ext"))
    if not format_id or not ext:
        return None

    # Skip storyboard / mhtml image-only preview sheets that are not playable media
    protocol = _safe_str(raw.get("protocol"))
    vcodec = _clean_codec(raw.get("vcodec"))
    acodec = _clean_codec(raw.get("acodec"))
    if ext.lower() in {"mhtml"} and vcodec is None and acodec is None:
        return None
    if vcodec is None and acodec is None and (raw.get("format_note") or "").lower() == "storyboard":
        return None

    exact_size = _safe_int(raw.get("filesize"))
    approx_size = _safe_int(raw.get("filesize_approx"))
    filesize = exact_size if exact_size is not None else approx_size
    is_approx = exact_size is None and approx_size is not None

    return {
        "format_id": format_id,
        "ext": ext.lower(),
        "height": _safe_int(raw.get("height")),
        "width": _safe_int(raw.get("width")),
        "filesize": filesize,
        "is_approx_filesize": is_approx,
        "vcodec": vcodec,
        "acodec": acodec,
        "format_note": _safe_str(raw.get("format_note")),
        "fps": _safe_float(raw.get("fps")),
        "tbr": _safe_float(raw.get("tbr")),
        "abr": _safe_float(raw.get("abr")),
        "vbr": _safe_float(raw.get("vbr")),
        "asr": _safe_int(raw.get("asr")),
        "protocol": protocol,
    }


def _classify_exception(exc: BaseException, js_runtime_available: bool) -> Tuple[str, str, bool]:
    """Map yt-dlp / network exceptions into structured error codes (sanitized)."""
    raw_msg = str(exc) or type(exc).__name__
    # Never echo back raw query params or auth tokens from URLs
    lower_msg = raw_msg.lower()

    if isinstance(exc, UnsupportedError) or "unsupported url" in lower_msg:
        return (
            "UNSUPPORTED_URL",
            "This website or link format is not supported by the local extraction engine.",
            False,
        )

    if isinstance(exc, (socket.timeout, TimeoutError)) or "timed out" in lower_msg:
        return (
            "EXTRACTION_TIMEOUT",
            "Extraction timed out while waiting for the remote host.",
            True,
        )

    if (
        "no supported javascript runtime" in lower_msg
        or "js challenge" in lower_msg
        or "n challenge" in lower_msg
        or "signature extraction failed" in lower_msg
        or ("challenge" in lower_msg and "youtube" in lower_msg)
    ):
        return (
            "JS_RUNTIME_UNAVAILABLE",
            "A local JavaScript runtime is required for this platform's signature challenge.",
            False,
        )

    if (
        "http error 429" in lower_msg
        or "too many requests" in lower_msg
        or "rate limit" in lower_msg
        or "rate-limit" in lower_msg
    ):
        return (
            "RATE_LIMITED",
            "The video platform temporarily limited requests (HTTP 429). Please retry shortly.",
            True,
        )

    if (
        "network is unreachable" in lower_msg
        or "temporary failure in name resolution" in lower_msg
        or "failed to resolve" in lower_msg
        or "name or service not known" in lower_msg
        or "connection refused" in lower_msg
        or "connection reset" in lower_msg
        or "unable to download webpage" in lower_msg
        or "ssl" in lower_msg and "certificate" in lower_msg
    ):
        return (
            "NETWORK_UNAVAILABLE",
            "Network error occurred while reaching the video source.",
            True,
        )

    if (
        "private video" in lower_msg
        or "this video is private" in lower_msg
        or "sign in to confirm" in lower_msg
        or "login required" in lower_msg
        or "members-only" in lower_msg
        or "video unavailable" in lower_msg
        or "has been removed" in lower_msg
        or "account associated with this video has been terminated" in lower_msg
        or "age-restricted" in lower_msg
        or "403" in lower_msg
        or "404" in lower_msg
    ):
        return (
            "VIDEO_PRIVATE_OR_UNAVAILABLE",
            "The video is private, restricted, removed, or unavailable.",
            False,
        )

    if "requested format is not available" in lower_msg or "no video formats found" in lower_msg:
        if not js_runtime_available and "youtube" in lower_msg:
            return (
                "JS_RUNTIME_UNAVAILABLE",
                "Formats could not be decoded without a local JavaScript runtime.",
                False,
            )
        return (
            "UNSUPPORTED_FORMAT",
            "No compatible downloadable formats were found for this video.",
            False,
        )

    # Generic sanitized fallback
    safe_summary = raw_msg.split("http")[0].strip()[:220]
    if not safe_summary:
        safe_summary = "Video metadata extraction failed."
    return ("EXTRACTION_FAILED", safe_summary, True)


class _SilentLogger:
    """Suppresses yt-dlp stdout/stderr so private headers/URLs never hit Logcat."""

    def debug(self, msg: str) -> None:
        pass

    def info(self, msg: str) -> None:
        pass

    def warning(self, msg: str) -> None:
        pass

    def error(self, msg: str) -> None:
        pass


def get_engine_status(custom_js_runtime_path: Optional[str] = None) -> str:
    """Return diagnostic status JSON for the embedded Python/yt-dlp runtime."""
    runtime_name, _ = _detect_js_runtime(custom_js_runtime_path)
    ytdlp_version = getattr(getattr(yt_dlp, "version", None), "__version__", None) if yt_dlp else None
    return json.dumps(
        {
            "python_version": f"{sys.version_info.major}.{sys.version_info.minor}.{sys.version_info.micro}",
            "yt_dlp_available": yt_dlp is not None,
            "yt_dlp_version": ytdlp_version,
            "yt_dlp_init_error": _YTDLP_IMPORT_ERROR,
            "ejs_available": _is_ejs_available(),
            "certifi_available": _ca_bundle is not None,
            "js_runtime_available": runtime_name is not None,
            "js_runtime": runtime_name,
        },
        ensure_ascii=False,
        separators=_JSON_SEPARATORS,
    )


def cancel_extraction(request_id: str) -> bool:
    """Signal an in-flight extraction task to abort cooperatively."""
    if not request_id:
        return False
    with _cancel_lock:
        ev = _cancel_events.get(request_id)
        if ev is not None:
            ev.set()
            return True
    return False


def extract_video_info(
    url: str,
    timeout_seconds: int = DEFAULT_TIMEOUT_SECONDS,
    request_id: str = "",
    custom_js_runtime_path: Optional[str] = None,
) -> str:
    """
    Extract metadata and available formats from a video URL using local yt-dlp.
    Returns a UTF-8 JSON string matching the Phase 1 extraction contract.
    """
    runtime_name, runtime_path = _detect_js_runtime(custom_js_runtime_path)
    js_available = runtime_name is not None
    ejs_available = _is_ejs_available()

    if yt_dlp is None:
        return _error_response(
            "YTDLP_INIT_ERROR",
            f"yt-dlp engine failed to initialize ({_YTDLP_IMPORT_ERROR or 'unknown'}).",
            js_runtime_available=js_available,
            js_runtime_name=runtime_name,
            retryable=False,
        )

    cleaned_url, validation_error = _validate_url(url)
    if validation_error or cleaned_url is None:
        return _error_response(
            "INVALID_URL",
            validation_error or "Invalid URL.",
            js_runtime_available=js_available,
            js_runtime_name=runtime_name,
            retryable=False,
        )

    safe_timeout = max(5, min(int(timeout_seconds or DEFAULT_TIMEOUT_SECONDS), 90))
    cancel_event = threading.Event()
    if request_id:
        with _cancel_lock:
            _cancel_events[request_id] = cancel_event

    result_box: Dict[str, Any] = {}

    def _run_extraction() -> None:
        try:
            if cancel_event.is_set():
                result_box["json"] = _error_response(
                    "CANCELLED",
                    "Extraction was cancelled.",
                    js_runtime_available=js_available,
                    js_runtime_name=runtime_name,
                )
                return

            ydl_opts: Dict[str, Any] = {
                "skip_download": True,
                "noplaylist": True,
                "extract_flat": False,
                "quiet": True,
                "no_warnings": True,
                "color": "no_color",
                "socket_timeout": min(safe_timeout, 20),
                "retries": 1,
                "extractor_retries": 1,
                "cachedir": False,
                "no_check_certificate": False,
                "logger": _SilentLogger(),
                "http_headers": {
                    "Accept-Language": "en-US,en;q=0.9,ar;q=0.8",
                },
            }

            if runtime_name and runtime_path:
                ydl_opts["js_runtimes"] = {
                    runtime_name: {"path": runtime_path},
                }

            with yt_dlp.YoutubeDL(ydl_opts) as ydl:
                info = ydl.extract_info(cleaned_url, download=False)

            if cancel_event.is_set():
                result_box["json"] = _error_response(
                    "CANCELLED",
                    "Extraction was cancelled.",
                    js_runtime_available=js_available,
                    js_runtime_name=runtime_name,
                )
                return

            if not isinstance(info, dict):
                result_box["json"] = _error_response(
                    "MISSING_METADATA",
                    "Extractor returned no metadata for this link.",
                    js_runtime_available=js_available,
                    js_runtime_name=runtime_name,
                    retryable=True,
                )
                return

            # If a playlist slipped through, inspect the first concrete entry.
            if info.get("_type") == "playlist" and isinstance(info.get("entries"), list):
                first_entry = next(
                    (entry for entry in info["entries"] if isinstance(entry, dict)),
                    None,
                )
                if first_entry is None:
                    result_box["json"] = _error_response(
                        "MISSING_METADATA",
                        "No playable video entries were found at this link.",
                        js_runtime_available=js_available,
                        js_runtime_name=runtime_name,
                    )
                    return
                info = first_entry

            title = _safe_str(info.get("title"))
            raw_formats = info.get("formats")
            if not isinstance(raw_formats, list):
                raw_formats = []

            normalized_formats: List[Dict[str, Any]] = []
            seen_ids = set()
            for item in raw_formats:
                if not isinstance(item, dict):
                    continue
                norm = _normalize_format(item)
                if norm is not None and norm["format_id"] not in seen_ids:
                    seen_ids.add(norm["format_id"])
                    normalized_formats.append(norm)

            if len(normalized_formats) > MAX_NORMALIZED_FORMATS:
                # Preserve highest-quality video and audio formats while bounding JNI JSON size.
                normalized_formats.sort(
                    key=lambda f: (
                        f.get("height") or 0,
                        f.get("tbr") or 0.0,
                        f.get("abr") or 0.0,
                    ),
                    reverse=True,
                )
                normalized_formats = normalized_formats[:MAX_NORMALIZED_FORMATS]

            if not title and not normalized_formats:
                result_box["json"] = _error_response(
                    "MISSING_METADATA",
                    "The page did not expose valid video metadata or formats.",
                    js_runtime_available=js_available,
                    js_runtime_name=runtime_name,
                )
                return

            extractor_name = (
                _safe_str(info.get("extractor_key"))
                or _safe_str(info.get("extractor"))
                or _sanitize_url_for_error(cleaned_url)
            )

            # Block adult / sexually explicit content before returning thumbnails or format URLs.
            blocked_reason = _check_adult_content(info, extractor_name)
            if blocked_reason is not None:
                result_box["json"] = _error_response(
                    "RESTRICTED_ADULT_CONTENT",
                    f"Blocked adult or sexually explicit content ({blocked_reason}).",
                    js_runtime_available=js_available,
                    js_runtime_name=runtime_name,
                    retryable=False,
                )
                return

            # Check if YouTube returned limited formats because no JS runtime is present.
            warnings: List[str] = []
            is_youtube = "youtube" in (extractor_name or "").lower()
            if is_youtube and not js_available:
                warnings.append("JS_RUNTIME_UNAVAILABLE")

            safe_description = (_safe_str(info.get("description")) or "")[:MAX_DESCRIPTION_LEN] or None

            payload: Dict[str, Any] = {
                "success": True,
                "title": title or "Untitled Video",
                "thumbnail": _safe_http_url(info.get("thumbnail")),
                "duration": _safe_int(info.get("duration")),
                "uploader": _safe_str(info.get("uploader")) or _safe_str(info.get("channel")),
                "extractor": extractor_name,
                "age_limit": _safe_int(info.get("age_limit")),
                "categories": _safe_str_list(info.get("categories"), max_items=20),
                "tags": _safe_str_list(info.get("tags"), max_items=30),
                "description": safe_description,
                "formats": normalized_formats,
                "warnings": warnings,
                "engine": {
                    "yt_dlp_version": getattr(getattr(yt_dlp, "version", None), "__version__", None),
                    "ejs_available": ejs_available,
                    "js_runtime_available": js_available,
                    "js_runtime": runtime_name,
                },
            }
            result_box["json"] = json.dumps(payload, ensure_ascii=False, separators=_JSON_SEPARATORS)

        except Exception as exc:
            if cancel_event.is_set():
                result_box["json"] = _error_response(
                    "CANCELLED",
                    "Extraction was cancelled.",
                    js_runtime_available=js_available,
                    js_runtime_name=runtime_name,
                )
                return
            code, msg, retryable = _classify_exception(exc, js_available)
            result_box["json"] = _error_response(
                code,
                msg,
                js_runtime_available=js_available,
                js_runtime_name=runtime_name,
                retryable=retryable,
            )

    worker = threading.Thread(target=_run_extraction, name="ytdlp-extract", daemon=True)
    worker.start()
    worker.join(timeout=float(safe_timeout))

    if request_id:
        with _cancel_lock:
            _cancel_events.pop(request_id, None)

    if worker.is_alive():
        cancel_event.set()
        return _error_response(
            "EXTRACTION_TIMEOUT",
            f"Extraction exceeded the {safe_timeout}s timeout.",
            js_runtime_available=js_available,
            js_runtime_name=runtime_name,
            retryable=True,
        )

    if cancel_event.is_set() and "json" not in result_box:
        return _error_response(
            "CANCELLED",
            "Extraction was cancelled.",
            js_runtime_available=js_available,
            js_runtime_name=runtime_name,
        )

    return result_box.get(
        "json",
        _error_response(
            "EXTRACTION_FAILED",
            "No response produced by extraction worker.",
            js_runtime_available=js_available,
            js_runtime_name=runtime_name,
            retryable=True,
        ),
    )
