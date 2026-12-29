"""Check one user-supplied HTTPS file link without printing or saving the URL."""
import getpass
import http.client
import re
import sys
import warnings
from urllib.parse import urlsplit


def request(url, offset, tag=None):
    target = urlsplit(url)
    if target.scheme != "https" or not target.hostname or target.username is not None:
        raise ValueError()
    path = target.path or "/"
    if target.query:
        path += "?" + target.query
    headers = {"Range": f"bytes={offset}-{offset+15}", "Accept-Encoding": "identity"}
    if tag:
        headers["If-Range"] = tag
    conn = http.client.HTTPSConnection(target.hostname, target.port, timeout=15)
    try:
        conn.request("GET", path, headers=headers)
        response = conn.getresponse()
        return response.status, response.headers, response.read(16)
    finally:
        conn.close()


def check(url, fetch=request):
    tag = total = kind = None
    for offset in (0, 16):
        status, headers, data = fetch(url, offset, tag)
        if 300 <= status < 400:
            return "Redirect. Use the final file link if available. No redirect followed."
        if status in (401, 403):
            return f"HTTP {status}. Access denied without cookies or link expired."
        if status not in (200, 206):
            return f"HTTP {status}. Unable to confirm file access."
        if headers.get("Content-Type", "").lower().startswith("text/") or data.lstrip().startswith(b"<"):
            return "Webpage or text response. Use the file download link."
        if offset == 0:
            if data[4:8] == b"ftyp":
                kind = "MP4 family (possible M4B)"
            elif data.startswith(b"PK\x03\x04"):
                kind = "ZIP"
            elif data.startswith(b"ID3"):
                kind = "ID3 (possible MP3)"
            else:
                kind = "unknown file format"
        if status == 200:
            return f"{kind}. Full response only. Resume unconfirmed."
        match = re.fullmatch(r"bytes (\d+)-(\d+)/(\d+)", headers.get("Content-Range", ""))
        if (not match or tuple(map(int, match.groups()[:2])) != (offset, offset + 15)
                or int(match[3]) < 32 or len(data) != 16
                or headers.get("Content-Encoding", "identity") != "identity"):
            return "Unexpected range response. Resume unconfirmed."
        current = headers.get("ETag", "")
        if not re.fullmatch(r'"[!#-~]*"', current):
            return f"{kind}. Range served without a strong ETag. Expect restart."
        if offset and (tag != current or total != match[3]):
            return "Representation changed. Expect restart."
        tag, total = current, match[3]
    return f"{kind}. Two cookie-free ranges matched with a strong ETag. Resume looks possible."


if __name__ == "__main__":
    if not sys.stdin.isatty():
        sys.exit("Run interactively. Do not put the link in a command.")
    warnings.simplefilter("error", getpass.GetPassWarning)
    try:
        print(check(getpass.getpass("Paste a direct HTTPS file link (hidden): ").strip()))
    except (ValueError, OSError, http.client.HTTPException, getpass.GetPassWarning, EOFError):
        sys.exit("Could not read the link or complete the HTTPS request.")
