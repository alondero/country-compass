#!/usr/bin/env python3
"""Pack the app's binary assets into text chunks for the `assets` branch.

The GitHub App that seeded this repository cannot push binary files, so the flag images and the
map file live on an orphan `assets` branch as base64 chunks of one reproducible tar.gz.
`tools/unpack_assets.py` restores them into app/src/main/assets; the release workflow runs it
before building.

  python3 tools/pack_assets.py        # writes build/assets-branch/assets/chunk_NNN.txt + manifest.json
"""
import base64
import gzip
import hashlib
import io
import json
import tarfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app" / "src" / "main" / "assets"
OUT = ROOT / "build" / "assets-branch" / "assets"
CHUNK = 300_000


def build_archive() -> bytes:
    raw = io.BytesIO()
    with tarfile.open(fileobj=raw, mode="w") as tar:
        for path in sorted(p for p in SRC.rglob("*") if p.is_file()):
            data = path.read_bytes()
            info = tarfile.TarInfo("assets/" + path.relative_to(SRC).as_posix())
            info.size = len(data)
            info.mtime = 0
            info.mode = 0o644
            info.uid = info.gid = 0
            info.uname = info.gname = ""
            tar.addfile(info, io.BytesIO(data))
    gz = io.BytesIO()
    with gzip.GzipFile(fileobj=gz, mode="wb", mtime=0) as f:
        f.write(raw.getvalue())
    return gz.getvalue()


def main() -> int:
    archive = build_archive()
    b64 = base64.b64encode(archive).decode("ascii")
    chunks = [b64[i:i + CHUNK] for i in range(0, len(b64), CHUNK)]
    OUT.mkdir(parents=True, exist_ok=True)
    for old in OUT.glob("chunk_*.txt"):
        old.unlink()
    for n, chunk in enumerate(chunks):
        (OUT / f"chunk_{n:03d}.txt").write_text(chunk, encoding="utf-8")
    files = sum(1 for p in SRC.rglob("*") if p.is_file())
    manifest = {
        "format": "base64 chunks of a tar.gz of app/src/main/assets",
        "sha256": hashlib.sha256(archive).hexdigest(),
        "bytes": len(archive),
        "files": files,
        "chunks": len(chunks),
        "chunk_size": CHUNK,
    }
    (OUT / "manifest.json").write_text(json.dumps(manifest, indent=1) + "\n", encoding="utf-8")
    print(f"{files} files, {len(archive) / 1e6:.1f} MB -> {len(chunks)} chunks in {OUT}")
    print(f"sha256 {manifest['sha256']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
