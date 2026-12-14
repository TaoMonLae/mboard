"""Check the MBoard Play upload assets locally with Python 3."""
from hashlib import sha256
from html.parser import HTMLParser
from pathlib import Path
from struct import unpack
from urllib.parse import urlsplit
from zlib import crc32

root = Path(__file__).resolve().parent


def check(ok, detail):
    if not ok:
        raise SystemExit(f"Check {detail}")


def check_png(path, sizes, *, icon=False):
    raw = path.read_bytes()
    check(raw[:8] == b"\x89PNG\r\n\x1a\n", path)
    check(len(raw) <= (1024 if icon else 8192) * 1024, path)
    width, height, depth, mode = unpack(">IIBB", raw[16:26])
    check((width, height) in sizes and depth == 8 and mode == (6 if icon else 2), path)
    pos = 8
    while pos < len(raw):
        length = int.from_bytes(raw[pos:pos + 4], "big")
        end = pos + 8 + length
        kind = raw[pos + 4:pos + 8]
        check(kind not in (b"eXIf", b"tRNS", b"acTL"), path)
        check(crc32(raw[pos + 4:end]) == int.from_bytes(raw[end:end + 4], "big"), path)
        pos = end + 4
    check(pos == len(raw) and kind == b"IEND", path)
    return sha256(raw).digest()


class Links(HTMLParser):
    def handle_starttag(self, tag, attrs):
        for key, value in attrs:
            if key in ("src", "href") and not urlsplit(value).scheme:
                check((self.page.parent / value).is_file(), value)


check_png(root / "art/icon.png", {(512, 512)}, icon=True)
check_png(root / "art/feature.png", {(1024, 500)})
check((root / "web/icon.png").read_bytes() == (root / "art/icon.png").read_bytes(), "web icon")
seen = set()
for group in ("phone", "tablet-7", "tablet-10"):
    sizes = {(1080, 1920)} if group == "phone" else {(1440, 2560), (2560, 1440)}
    images = sorted((root / "screenshots" / group).glob("*.png"))
    check(len(images) == 6, group)
    for index, path in enumerate(images, 1):
        digest = check_png(path, sizes)
        check(digest not in seen and path.name.startswith(f"{index:02}-"), path)
        seen.add(digest)
for locale in ("en-US", "my-MM"):
    folder = root / "listing" / locale
    for name, maximum in (("title", 30), ("short-description", 80),
                          ("full-description", 4000), ("release-notes", 500)):
        text = (folder / f"{name}.txt").read_text(encoding="utf-8").strip()
        check(0 < len(text) <= maximum and "\ufffd" not in text, (locale, name))
        print(locale, name, f"{len(text)}/{maximum}")
    lines = (folder / "alt-text.txt").read_text(encoding="utf-8").splitlines()
    check(len(lines) == 8 and all(0 < len(s) <= 140 for s in lines), locale)
for page in (root / "preview.html", root / "web/privacy.html", root / "web/index.html"):
    parser = Links()
    parser.page = page
    parser.feed(page.read_text(encoding="utf-8"))
    parser.close()
print("PASS icon, graphic, 18 screenshots, both locales and local HTML links")
