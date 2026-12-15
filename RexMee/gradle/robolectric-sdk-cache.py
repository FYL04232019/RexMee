#!/usr/bin/env python3
"""Stage only pinned Robolectric 4.14.1 SDK jars; never trust arbitrary PR files."""
import argparse
import hashlib
import shutil
import tempfile
from pathlib import Path
from zipfile import ZipFile

EXPECTED = {
    "android-all-instrumented-14-robolectric-10818077-i7.jar":
        "3fdac2d463f431c6b8d83b9d0ca739e795de75fffedee648c6761bd4bd864701",
    "android-all-instrumented-15-robolectric-12650502-i7.jar":
        "33c2d7cc4186d4605269d5d411fa1818972c5b30a9f70bfbbd3d430b076af52f",
}
MAX_JAR_BYTES = 256 * 1024 * 1024


def verify(directory):
    if directory.is_symlink() or {entry.name for entry in directory.iterdir()} != EXPECTED.keys():
        raise ValueError("Robolectric SDK cache must contain only the two pinned jars")
    for name, digest in EXPECTED.items():
        jar = directory / name
        if jar.is_symlink() or not jar.is_file() or not 0 < jar.stat().st_size <= MAX_JAR_BYTES:
            raise ValueError(f"Invalid SDK cache file: {name}")
        with jar.open("rb") as stream:
            if hashlib.file_digest(stream, "sha256").hexdigest() != digest:
                raise ValueError(f"Robolectric SDK checksum mismatch: {name}")


def stage(source, destination, archive):
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=destination.parent) as temp:
        staged = Path(temp) / "sdk"
        staged.mkdir()
        if archive:
            with ZipFile(source) as bundle:
                members = bundle.infolist()
                if len(members) != len(EXPECTED) or set(bundle.namelist()) != EXPECTED.keys():
                    raise ValueError("Unexpected SDK artifact inventory")
                for member in members:
                    if not 0 < member.file_size <= MAX_JAR_BYTES:
                        raise ValueError("Invalid SDK artifact entry size")
                    # Use fixed names only, never extract arbitrary archive paths.
                    with bundle.open(member) as inp, (staged / member.filename).open("xb") as out:
                        shutil.copyfileobj(inp, out)
        else:
            verify(source)
            for name in EXPECTED:
                shutil.copyfile(source / name, staged / name)
        verify(staged)
        staged.rename(destination)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("mode", choices=("verify", "stage", "unpack"))
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path, nargs="?")
    args = parser.parse_args()
    if args.mode == "verify" and args.destination is None:
        verify(args.source)
    elif args.mode != "verify" and args.destination is not None:
        stage(args.source, args.destination, args.mode == "unpack")
    else:
        parser.error("destination is required only for stage/unpack")
    print("Verified both pinned Robolectric SDK jars")


if __name__ == "__main__":
    main()
