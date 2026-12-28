"""Local debug fixture. Toggle offline with touch .offline and remove it to recover."""
import argparse
import hashlib
import http.server
import pathlib
import time

args = argparse.ArgumentParser()
args.add_argument("--drop", action="store_true")
args.add_argument("--delay", type=float, default=.08)
options = args.parse_args()
audio = pathlib.Path("app/src/test/resources/both.m4b").read_bytes()
# MP4 free box keeps the file playable while giving lock-screen tests time.
size = 16 * 1024 * 1024
audio += size.to_bytes(4, "big") + b"free" + bytes(size - 8)
tag = '"' + hashlib.sha256(audio).hexdigest() + '"'
print(len(audio), tag, flush=True)


class Handler(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        if pathlib.Path(".offline").exists():
            return self.send_error(503)
        offset = 0
        if self.headers.get("If-Range") == tag:
            offset = int(self.headers["Range"][6:-1])
        print("offset", offset, flush=True)
        self.send_response(206 if offset else 200)
        if offset:
            self.send_header("Content-Range", f"bytes {offset}-{len(audio)-1}/{len(audio)}")
        self.send_header("ETag", tag)
        self.send_header("Content-Type", "audio/mp4")
        self.send_header("Content-Length", str(len(audio)-offset))
        self.end_headers()
        end = len(audio)
        if options.drop:
            options.drop = False
            end = end * 37 // 100
        for pos in range(offset, end, 65536):
            if pathlib.Path(".offline").exists():
                break
            self.wfile.write(audio[pos:min(pos+65536, end)])
            time.sleep(options.delay)


http.server.ThreadingHTTPServer(("127.0.0.1", 8787), Handler).serve_forever()
