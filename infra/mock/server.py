"""Development-only mock for optional product information."""
import json
import os
import re
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

MODE_FILE = Path(os.environ.get("MOCK_MODE_FILE", "/settings/mode"))


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        if not re.fullmatch(r"/products/[1-9][0-9]*", self.path):
            self.send_error(404)
            return
        try:
            mode = MODE_FILE.read_text().strip()
        except FileNotFoundError:
            mode = "ok"
        if mode == "delay":
            time.sleep(1)
        if mode == "error":
            self.send_error(503)
            return

        body = json.dumps({"note": "공급처 안내는 상품 선택 전에 확인해 주세요."}).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            pass


if __name__ == "__main__":
    ThreadingHTTPServer((os.environ.get("MOCK_HOST", "0.0.0.0"), int(os.environ.get("MOCK_PORT", "8095"))), Handler).serve_forever()
