"""Fail CI if a synthetic signing password or a private key reaches a staged archive or log."""
import io
import lzma
import os
import sys
import zipfile
from pathlib import Path


def check(data, marker, depth=0):
    if depth > 8:
        raise ValueError("Archive nesting exceeds the verification limit")
    if marker in data or b"-----BEGIN PGP PRIVATE KEY BLOCK-----" in data:
        raise ValueError("Signing material found in build output")
    if data.startswith(b"\xfd7zXZ\x00"):
        check(lzma.decompress(data), marker, depth + 1)
    elif data.startswith(b"PK\x03\x04"):
        with zipfile.ZipFile(io.BytesIO(data)) as archive:
            for entry in archive.infolist():
                if not entry.is_dir():
                    check(archive.read(entry), marker, depth + 1)


if __name__ == "__main__":
    token = os.environ["DBFLOW_SIGNING_PASSWORD"].encode()
    if len(token) < 32:
        raise ValueError("Expected a random CI marker")
    for item in sys.argv[1:]:
        path = Path(item)
        if not path.exists():
            raise ValueError("Missing verification input")
        for file in path.rglob("*") if path.is_dir() else [path]:
            if file.is_file():
                check(file.read_bytes(), token)
