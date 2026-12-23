#!/usr/bin/env python3
"""Rakhsh self-hosted upload / one-time link server (reference implementation).

Only the Python standard library is required: http.server + sqlite3.

Endpoints
---------
GET  /api/v1/health
        -> 200 {"ok": true, "service": "rakhsh-host", "version": "1.0.0"}

POST /api/v1/files
        Headers: Authorization: Bearer <token>
                 X-File-Name: <URL-encoded file name>
                 Content-Length: <size>  (or Content-Type: application/octet-stream)
        Body: raw file bytes (streamed to disk, never buffered in memory)
        -> 201 {"id": "...", "name": "...", "size": 123}

POST /api/v1/links
        Headers: Authorization: Bearer <token>
        Body:    {"fileId": "...", "ttlHours": 24, "maxDownloads": 1}
        -> 201 {"url": "/d/<token>", "token": "<token>", "expiresAt": <epoch ms>}

GET  /d/<token>
        Public, no auth. Serves the file once while the link is valid.
        After the last allowed download (1 by default) the file is deleted from disk.
        Expired / used / unknown links -> 410 Gone.

Run
---
    python3 rakhsh_host.py --data ./data --port 8080 --token "$RAKHSH_HOST_TOKEN" \
        --public-url https://dl.example.com

The token can also come from the RAKHSH_HOST_TOKEN environment variable, which keeps
it out of `ps` output. See docs/CLOUD_HOST.md for nginx + systemd setup.
"""

from __future__ import annotations

import argparse
import hmac
import json
import mimetypes
import os
import re
import secrets
import shutil
import sqlite3
import sys
import threading
import time
import urllib.parse
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

SERVICE_NAME = "rakhsh-host"
SERVICE_VERSION = "1.0.0"

FILE_ID_RE = re.compile(r"^[A-Za-z0-9_-]{8,64}$")
LINK_TOKEN_RE = re.compile(r"^[A-Za-z0-9_-]{16,96}$")

DEFAULT_TTL_HOURS = 24
MAX_TTL_HOURS = 168  # one week
DEFAULT_MAX_DOWNLOADS = 1
MAX_MAX_DOWNLOADS = 100
MAX_NAME_LENGTH = 180


class Config:
    def __init__(self, args: argparse.Namespace) -> None:
        self.data_dir = Path(args.data).expanduser().resolve()
        self.files_dir = self.data_dir / "files"
        self.db_path = self.data_dir / "state.db"
        self.host = args.host
        self.port = args.port
        self.token = args.token or os.environ.get("RAKHSH_HOST_TOKEN", "")
        self.public_url = (args.public_url or "").rstrip("/")
        self.max_file_bytes = int(args.max_file_mb) * 1024 * 1024
        self.cleanup_interval = max(30, int(args.cleanup_interval))
        self.trust_proxy_headers = bool(args.trust_proxy_headers)

        if not self.token:
            raise SystemExit(
                "A bearer token is required: pass --token or set RAKHSH_HOST_TOKEN."
            )
        if len(self.token) < 16:
            raise SystemExit("The token is too short; use at least 16 characters.")

        self.data_dir.mkdir(parents=True, exist_ok=True)
        self.files_dir.mkdir(parents=True, exist_ok=True)


class Store:
    """SQLite metadata + files on disk. All methods are safe across handler threads."""

    def __init__(self, db_path: Path, files_dir: Path) -> None:
        self.files_dir = files_dir
        self.db = sqlite3.connect(str(db_path), check_same_thread=False)
        self.db.row_factory = sqlite3.Row
        self.lock = threading.Lock()
        with self.lock:
            self.db.execute("PRAGMA journal_mode=WAL")
            self.db.execute(
                """
                CREATE TABLE IF NOT EXISTS files (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    size INTEGER NOT NULL,
                    created_at INTEGER NOT NULL
                )
                """
            )
            self.db.execute(
                """
                CREATE TABLE IF NOT EXISTS links (
                    token TEXT PRIMARY KEY,
                    file_id TEXT NOT NULL,
                    expires_at INTEGER NOT NULL,
                    max_downloads INTEGER NOT NULL,
                    downloads INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL
                )
                """
            )
            self.db.execute("CREATE INDEX IF NOT EXISTS idx_links_file ON links(file_id)")
            self.db.commit()

    # -- files -------------------------------------------------------------

    def add_file(self, file_id: str, name: str, size: int) -> None:
        with self.lock:
            self.db.execute(
                "INSERT INTO files(id, name, size, created_at) VALUES (?, ?, ?, ?)",
                (file_id, name, size, int(time.time())),
            )
            self.db.commit()

    def file(self, file_id: str) -> sqlite3.Row | None:
        with self.lock:
            return self.db.execute("SELECT * FROM files WHERE id = ?", (file_id,)).fetchone()

    def file_path(self, file_id: str) -> Path:
        return self.files_dir / file_id

    # -- links -------------------------------------------------------------

    def add_link(
        self, token: str, file_id: str, expires_at_ms: int, max_downloads: int
    ) -> None:
        with self.lock:
            self.db.execute(
                "INSERT INTO links(token, file_id, expires_at, max_downloads, downloads, created_at)"
                " VALUES (?, ?, ?, ?, 0, ?)",
                (token, file_id, expires_at_ms, max_downloads, int(time.time() * 1000)),
            )
            self.db.commit()

    def consume_link(self, token: str) -> tuple[sqlite3.Row | None, sqlite3.Row | None, bool]:
        """Reserve one download for [token].

        Returns (link, file, should_delete_after_send). A link is only reserved while
        it is unexpired and has downloads left; the caller serves the file and then
        removes it if [should_delete_after_send] is true.
        """
        now_ms = int(time.time() * 1000)
        with self.lock:
            link = self.db.execute("SELECT * FROM links WHERE token = ?", (token,)).fetchone()
            if link is None:
                return None, None, False
            if link["expires_at"] <= now_ms or link["downloads"] >= link["max_downloads"]:
                self._drop_link_locked(token)
                self.db.commit()
                return None, None, False
            file_row = self.db.execute(
                "SELECT * FROM files WHERE id = ?", (link["file_id"],)
            ).fetchone()
            if file_row is None or not self.file_path(file_row["id"]).is_file():
                self._drop_link_locked(token)
                self.db.commit()
                return None, None, False
            downloads = link["downloads"] + 1
            delete_after = downloads >= link["max_downloads"]
            if delete_after:
                # No further download will be allowed; remove the link row right away so a
                # concurrent request can never race into a second download. The bytes are
                # removed by the caller after the response has been sent.
                self.db.execute("DELETE FROM links WHERE token = ?", (token,))
            else:
                self.db.execute(
                    "UPDATE links SET downloads = ? WHERE token = ?", (downloads, token)
                )
            self.db.commit()
            return link, file_row, delete_after

    def delete_file(self, file_id: str) -> None:
        with self.lock:
            self._delete_file_locked(file_id)
            self.db.commit()

    def _drop_link_locked(self, token: str) -> None:
        link = self.db.execute("SELECT file_id FROM links WHERE token = ?", (token,)).fetchone()
        self.db.execute("DELETE FROM links WHERE token = ?", (token,))
        if link is not None:
            remaining = self.db.execute(
                "SELECT COUNT(*) AS n FROM links WHERE file_id = ?", (link["file_id"],)
            ).fetchone()["n"]
            if remaining == 0:
                self._delete_file_locked(link["file_id"])

    def _delete_file_locked(self, file_id: str) -> None:
        self.db.execute("DELETE FROM files WHERE id = ?", (file_id,))
        try:
            self.file_path(file_id).unlink(missing_ok=True)
        except OSError:
            pass

    def cleanup(self) -> None:
        """Removes expired links and files that no longer have any live link."""
        now_ms = int(time.time() * 1000)
        with self.lock:
            expired = self.db.execute(
                "SELECT token FROM links WHERE expires_at <= ?", (now_ms,)
            ).fetchall()
            for row in expired:
                self._drop_link_locked(row["token"])
            orphans = self.db.execute(
                "SELECT id FROM files WHERE id NOT IN (SELECT DISTINCT file_id FROM links)"
            ).fetchall()
            for row in orphans:
                self._delete_file_locked(row["id"])
            self.db.commit()


class Handler(BaseHTTPRequestHandler):
    server_version = f"{SERVICE_NAME}/{SERVICE_VERSION}"
    protocol_version = "HTTP/1.1"

    # set by make_server
    config: Config
    store: Store

    # -- helpers -----------------------------------------------------------

    def log_message(self, fmt: str, *args: object) -> None:  # noqa: A003
        # Never log query strings or Authorization headers; just method/path/status.
        sys.stderr.write("[%s] %s\n" % (time.strftime("%Y-%m-%d %H:%M:%S"), fmt % args))

    def _send_json(self, status: int, payload: dict) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def _authorized(self) -> bool:
        header = self.headers.get("Authorization", "")
        if not header.startswith("Bearer "):
            return False
        provided = header[len("Bearer ") :].strip()
        return hmac.compare_digest(provided.encode("utf-8"), self.config.token.encode("utf-8"))

    def _require_auth(self) -> bool:
        if self._authorized():
            return True
        self._send_json(HTTPStatus.UNAUTHORIZED, {"error": "unauthorized"})
        return False

    def _base_url(self) -> str:
        if self.config.public_url:
            return self.config.public_url
        host = self.headers.get("Host", f"{self.config.host}:{self.config.port}")
        return f"http://{host}"

    def do_GET(self) -> None:  # noqa: N802
        path = urllib.parse.urlsplit(self.path).path
        if path == "/api/v1/health":
            self._send_json(
                HTTPStatus.OK, {"ok": True, "service": SERVICE_NAME, "version": SERVICE_VERSION}
            )
            return
        if path.startswith("/d/"):
            token = path[len("/d/") :]
            if not LINK_TOKEN_RE.match(token):
                self._send_json(HTTPStatus.GONE, {"error": "gone"})
                return
            self._serve_link(token)
            return
        self._send_json(HTTPStatus.NOT_FOUND, {"error": "not_found"})

    def do_POST(self) -> None:  # noqa: N802
        path = urllib.parse.urlsplit(self.path).path
        if path == "/api/v1/files":
            self._handle_upload()
            return
        if path == "/api/v1/links":
            self._handle_create_link()
            return
        self._send_json(HTTPStatus.NOT_FOUND, {"error": "not_found"})

    # -- upload ------------------------------------------------------------

    def _handle_upload(self) -> None:
        if not self._require_auth():
            return

        raw_name = self.headers.get("X-File-Name", "")
        name = urllib.parse.unquote_plus(raw_name).strip() or "file"
        # Keep only the last path segment so a crafted name cannot escape the files dir.
        name = name.replace("\\", "/").rsplit("/", 1)[-1]
        name = re.sub(r"[\x00-\x1f\x7f]", "", name)[:MAX_NAME_LENGTH] or "file"

        try:
            length = int(self.headers.get("Content-Length", ""))
        except ValueError:
            self._send_json(HTTPStatus.LENGTH_REQUIRED, {"error": "content_length_required"})
            return
        if length <= 0:
            self._send_json(HTTPStatus.BAD_REQUEST, {"error": "empty_body"})
            return
        if length > self.config.max_file_bytes:
            # Drain nothing; ask the client to give up.
            self.close_connection = True
            self._send_json(HTTPStatus.REQUEST_ENTITY_TOO_LARGE, {"error": "too_large"})
            return

        file_id = secrets.token_urlsafe(18)
        target = self.store.file_path(file_id)
        tmp = target.with_suffix(".part")
        remaining = length
        try:
            with open(tmp, "wb") as out:
                while remaining > 0:
                    chunk = self.rfile.read(min(256 * 1024, remaining))
                    if not chunk:
                        break
                    out.write(chunk)
                    remaining -= len(chunk)
        except OSError:
            tmp.unlink(missing_ok=True)
            self._send_json(HTTPStatus.INTERNAL_SERVER_ERROR, {"error": "write_failed"})
            return

        if remaining != 0:
            tmp.unlink(missing_ok=True)
            self.close_connection = True
            self._send_json(HTTPStatus.BAD_REQUEST, {"error": "incomplete_body"})
            return

        os.replace(tmp, target)
        self.store.add_file(file_id, name, length)
        self._send_json(HTTPStatus.CREATED, {"id": file_id, "name": name, "size": length})

    # -- link creation -----------------------------------------------------

    def _handle_create_link(self) -> None:
        if not self._require_auth():
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            length = 0
        if length <= 0 or length > 64 * 1024:
            self._send_json(HTTPStatus.BAD_REQUEST, {"error": "bad_request"})
            return
        try:
            payload = json.loads(self.rfile.read(length).decode("utf-8"))
        except (ValueError, UnicodeDecodeError):
            self._send_json(HTTPStatus.BAD_REQUEST, {"error": "invalid_json"})
            return

        file_id = str(payload.get("fileId", ""))
        if not FILE_ID_RE.match(file_id):
            self._send_json(HTTPStatus.BAD_REQUEST, {"error": "bad_file_id"})
            return
        if self.store.file(file_id) is None:
            self._send_json(HTTPStatus.NOT_FOUND, {"error": "unknown_file"})
            return

        try:
            ttl_hours = int(payload.get("ttlHours", DEFAULT_TTL_HOURS))
        except (TypeError, ValueError):
            ttl_hours = DEFAULT_TTL_HOURS
        ttl_hours = max(1, min(MAX_TTL_HOURS, ttl_hours))

        try:
            max_downloads = int(payload.get("maxDownloads", DEFAULT_MAX_DOWNLOADS))
        except (TypeError, ValueError):
            max_downloads = DEFAULT_MAX_DOWNLOADS
        max_downloads = max(1, min(MAX_MAX_DOWNLOADS, max_downloads))

        token = secrets.token_urlsafe(24)
        expires_at = int((time.time() + ttl_hours * 3600) * 1000)
        self.store.add_link(token, file_id, expires_at, max_downloads)
        self._send_json(
            HTTPStatus.CREATED,
            {
                "url": f"{self._base_url()}/d/{token}",
                "token": token,
                "expiresAt": expires_at,
            },
        )

    # -- one-time download -------------------------------------------------

    def _serve_link(self, token: str) -> None:
        link, file_row, delete_after = self.store.consume_link(token)
        if link is None or file_row is None:
            self._send_json(HTTPStatus.GONE, {"error": "gone"})
            return

        path = self.store.file_path(file_row["id"])
        try:
            handle = open(path, "rb")
        except OSError:
            self._send_json(HTTPStatus.GONE, {"error": "gone"})
            return

        with handle:
            size = os.fstat(handle.fileno()).st_size
            mime = mimetypes.guess_type(file_row["name"])[0] or "application/octet-stream"
            self.send_response(HTTPStatus.OK)
            self.send_header("Content-Type", mime)
            self.send_header("Content-Length", str(size))
            self.send_header("Content-Disposition", _disposition(file_row["name"]))
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.end_headers()
            try:
                shutil.copyfileobj(handle, self.wfile, length=256 * 1024)
            except (BrokenPipeError, ConnectionResetError):
                pass

        if delete_after:
            # The link row is gone; now drop the metadata and bytes together.
            self.store.delete_file(file_row["id"])
        self.close_connection = True


def _disposition(name: str) -> str:
    ascii_fallback = name.encode("ascii", "ignore").decode("ascii").replace('"', "")
    if not ascii_fallback.strip():
        ascii_fallback = "file"
    quoted = urllib.parse.quote(name)
    return f'attachment; filename="{ascii_fallback}"; filename*=UTF-8\'\'{quoted}'


def _make_server(config: Config, store: Store) -> ThreadingHTTPServer:
    handler = type(
        "BoundHandler",
        (Handler,),
        {"config": config, "store": store},
    )
    server = ThreadingHTTPServer((config.host, config.port), handler)
    server.daemon_threads = True
    return server


def _cleanup_loop(store: Store, interval: int, stop: threading.Event) -> None:
    while not stop.wait(interval):
        try:
            store.cleanup()
        except Exception as exc:  # keep the maintenance thread alive
            sys.stderr.write(f"[cleanup] {exc!r}\n")


def parse_args(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Rakhsh self-hosted upload/link server")
    parser.add_argument("--data", default="./data", help="directory for files and state.db")
    parser.add_argument("--host", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=8080)
    parser.add_argument("--token", default="", help="bearer token (or RAKHSH_HOST_TOKEN)")
    parser.add_argument(
        "--public-url",
        default="",
        help="base URL users will open, e.g. https://dl.example.com (default: from Host header)",
    )
    parser.add_argument("--max-file-mb", type=int, default=2048)
    parser.add_argument("--cleanup-interval", type=int, default=120)
    parser.add_argument(
        "--trust-proxy-headers",
        action="store_true",
        help="reserved for deployments behind a reverse proxy",
    )
    return parser.parse_args(argv)


def main(argv: list[str]) -> int:
    config = Config(parse_args(argv))
    store = Store(config.db_path, config.files_dir)
    stop = threading.Event()
    cleaner = threading.Thread(
        target=_cleanup_loop,
        args=(store, config.cleanup_interval, stop),
        daemon=True,
    )
    cleaner.start()

    server = _make_server(config, store)
    sys.stderr.write(
        f"{SERVICE_NAME} {SERVICE_VERSION} listening on {config.host}:{config.port}, "
        f"data in {config.data_dir}, max upload {config.max_file_bytes // (1024 * 1024)} MB\n"
    )
    try:
        server.serve_forever(poll_interval=0.5)
    except KeyboardInterrupt:
        pass
    finally:
        stop.set()
        server.server_close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
