"""Validate only the public site. No upload, network request or email."""
import argparse
from datetime import date
import zipfile
import re
import sys
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urlsplit

parser = argparse.ArgumentParser()
parser.add_argument("--draft", action="store_true", help="Allow a blank effective date in local previews")
parser.add_argument("--pack", type=Path, help="Create a new local ZIP from the allowlist, without publishing")
args = parser.parse_args()
root = Path("docs").resolve()
allowed = {"catbit.svg", "index.html", "privasi/index.html", "hapus-akun/index.html", "syarat/index.html", "unduh/index.html", ".nojekyll", "site.css", "site-config.js"}
files = {p.relative_to(root).as_posix() for p in root.rglob("*") if p.is_file()}
errors = []
if files != allowed or any(p.is_symlink() for p in root.rglob("*")):
    errors.append("Unexpected, linked or missing site file")
config = (root / "site-config.js").read_text(encoding="utf-8")
details = dict(re.findall(r'^\s*(\w+): "([^"]*)",', config, re.M))
for field in ("privacyEmail", "effectiveDate", "firestoreLocation", "diagnostics", "supportRetention"):
    if not details.get(field, "").strip() and not (args.draft and field == "effectiveDate"):
        errors.append("Missing " + field)
for page in ("index.html", "privasi/index.html", "syarat/index.html", "unduh/index.html"):
    markup = (root / page).read_text(encoding="utf-8")
    if "data-ai-status" not in markup or "site-config.js" not in markup:
        errors.append("Missing live AI disclosure in " + page)
    if re.search(r"vikey|deepseek", markup, re.I):
        errors.append("Hardcoded AI provider in " + page)
    if page == "privasi/index.html" and "data-ai-profile" not in markup:
        errors.append("Missing privacy details")
if details.get("privacyEmail") != "admin@yasin-anr.my.id":
    errors.append("Review recipient")
effective_date = details.get("effectiveDate", "")
if effective_date:
    months = "Januari Februari Maret April Mei Juni Juli Agustus September Oktober November Desember".split()
    try:
        d, m, y = effective_date.split(" ")
        date(int(y), months.index(m) + 1, int(d))
        if not re.fullmatch(r"\d{1,2} [A-Za-z]+ \d{4}", effective_date):
            errors.append("Invalid effective date")
    except (ValueError, OverflowError):
        errors.append("Invalid effective date")

class Page(HTMLParser):
    def __init__(self, path):
        super().__init__()
        self.ids, self.links, self.subjects = set(), [], []
        self.h1 = 0
        self.feed(path.read_text(encoding="utf-8"))
        if self.h1 != 1:
            errors.append("Heading count " + str(path))
    def handle_starttag(self, tag, attrs):
        d = dict(attrs)
        if tag == "h1":
            self.h1 += 1
        if "id" in d:
            if d["id"] in self.ids:
                errors.append("Duplicate anchor")
            self.ids.add(d["id"])
        if "data-detail" in d and d["data-detail"] not in details:
            errors.append("Unknown config field")
        if "data-email-subject" in d:
            self.subjects.append(d["data-email-subject"])
        for attr in ("href", "src"):
            if attr in d:
                self.links.append(d[attr])

pages = {root / p: Page(root / p) for p in allowed if p.endswith(".html")}
for path, page in pages.items():
    for link in page.links:
        u = urlsplit(link)
        if u.scheme == "https" and u.hostname:
            continue
        if u.scheme or u.netloc or u.path.startswith("/"):
            errors.append("Unsafe or root-relative URL")
            continue
        target = (path.parent / u.path).resolve() if u.path else path
        if target.is_dir():
            target /= "index.html"
        if not target.is_relative_to(root) or not target.is_file():
            errors.append("Broken link " + link)
        elif u.fragment and (target not in pages or u.fragment not in pages[target].ids):
            errors.append("Unknown anchor " + link)
if pages[root / "hapus-akun/index.html"].subjects != ["Permintaan hapus akun Catbit"]:
    errors.append("Invalid deletion request")
if args.pack:
    target = args.pack.resolve()
    if target.suffix.lower() != ".zip" or target.is_relative_to(root) or target.exists():
        errors.append("Use a new .zip outside docs")
    if args.draft and "draft" not in target.stem.lower():
        errors.append("Label the preview archive with 'draft'")
if errors:
    sys.exit("\n".join(errors))
print("OK", len(files), "files,", len(pages), "pages,", sum(len(p.links) for p in pages.values()), "links. Mode:", "draft" if args.draft else "publication")
if args.pack:
    with zipfile.ZipFile(target, "x", zipfile.ZIP_DEFLATED) as archive:
        for path in sorted(allowed):
            archive.write(root / path, arcname=path)
    with zipfile.ZipFile(target) as archive:
        if set(archive.namelist()) != allowed or archive.testzip() is not None:
            sys.exit("Could not validate archive")
    print("Local preview only" if args.draft else "Validated package, no upload", target.name)
