"""Play original PMS bytes without exporting tokens or reporting watch progress."""

import argparse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import secrets
from threading import Thread
from urllib.parse import urljoin, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener
from uuid import uuid4

from probe import probe


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, request, file, code, message, headers, url):
        return None


def main(args):
    account_token = os.environ.get("PLEX_TOKEN")
    if not account_token:
        raise RuntimeError("PLEX_TOKEN is required for this read-only probe")
    client_headers = {
        "Accept": "application/json",
        "X-Plex-Client-Identifier": str(uuid4()),
        "X-Plex-Product": "Plexflix spike",
    }
    http = build_opener(NoRedirect())

    def get(url, token):
        return http.open(Request(url, headers={**client_headers, "X-Plex-Token": token}), timeout=8)

    def data(url, token):
        with get(url, token) as response:
            return json.load(response)

    resources = data("https://clients.plex.tv/api/v2/resources?includeHttps=1&includeRelay=1", account_token)
    for resource in resources:
        token = resource.get("accessToken")
        if "server" not in (resource.get("provides") or "").split(",") or not token:
            continue
        candidates = sorted(resource.get("connections", []), key=lambda item: (item.get("relay", False), not item.get("local", False)))
        for candidate in candidates:
            origin = candidate["uri"]
            parts = urlsplit(origin)
            if parts.scheme != "https" or not parts.hostname or parts.path not in ("", "/") or parts.username or parts.password:
                continue
            try:
                info = data(urljoin(origin, "/"), token)["MediaContainer"]
                if info.get("machineIdentifier") != resource["clientIdentifier"]:
                    continue
                if args.first_movie:
                    section_list = data(urljoin(origin, "/library/sections"), token)["MediaContainer"]
                    section = next(entry for entry in section_list["Directory"] if entry["type"] == "movie")
                    section_id = int(section["key"])
                    path = f"/library/sections/{section_id}/all?X-Plex-Container-Start=0&X-Plex-Container-Size=15"
                    listings = data(urljoin(origin, path), token)["MediaContainer"]["Metadata"]
                    movies = [item for item in listings if item.get("duration", 0) > 10_000 and item.get("Media")]
                    item = min(movies, key=lambda movie: movie["Media"][0].get("bitrate", float("inf")))
                    rating_key = int(item["ratingKey"])
                else:
                    rating_key = args.rating_key
                metadata = data(urljoin(origin, f"/library/metadata/{rating_key}"), token)["MediaContainer"]
            except (OSError, ValueError, KeyError):
                continue
            media = metadata["Metadata"][0]["Media"][0]
            key = media["Part"][0]["key"]
            if not key.startswith("/library/parts/") or urlsplit(key).netloc:
                raise RuntimeError("PMS did not provide an original part path")
            return play_range_proxy(args.dll, http, origin, key, token, info.get("version"), media.get("container"))
    raise RuntimeError("No verified HTTPS PMS could serve the requested test item")


def play_range_proxy(dll, http, origin, key, token, version, container):
    challenge = "/" + secrets.token_urlsafe(24)
    range_responses = []

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass

        def do_GET(self):
            if self.path != challenge:
                self.send_error(404)
                return
            headers = {"X-Plex-Token": token}
            if self.headers.get("Range"):
                headers["Range"] = self.headers["Range"]
            try:
                with http.open(Request(urljoin(origin, key), headers=headers), timeout=12) as response:
                    range_responses.append(response.status)
                    self.send_response(response.status)
                    for field in ("Content-Range", "Content-Length", "Content-Type", "Accept-Ranges"):
                        if response.headers.get(field):
                            self.send_header(field, response.headers[field])
                    self.end_headers()
                    while chunk := response.read(64 * 1024):
                        self.wfile.write(chunk)
            except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
                pass
            except OSError:
                self.close_connection = True

    with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
        thread = Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            results = probe(dll, f"http://127.0.0.1:{server.server_port}{challenge}", None, None, None)
            return {"pms_version": version, "container": container, "upstream_statuses": sorted(set(range_responses)), **results}
        finally:
            server.shutdown()
            thread.join()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dll", type=Path)
    sample = parser.add_mutually_exclusive_group(required=True)
    sample.add_argument("--rating-key", type=int)
    sample.add_argument("--first-movie", action="store_true", help="Use a low-bitrate movie from the first authorized library page")
    params = parser.parse_args()
    try:
        print(json.dumps(main(params), indent=2))
    except Exception as error:
        raise SystemExit(f"PMS probe failed ({type(error).__name__})") from None
