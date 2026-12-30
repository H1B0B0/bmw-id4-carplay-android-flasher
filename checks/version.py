"""Strict mapping shared with the Android updater, beta 1..98 precede stable."""
import hashlib
import pathlib
import re
import sys


def code(tag):
    if tag.startswith("lab-v"):
        if "-beta." not in tag:
            raise ValueError("Lab requires a beta tag")
        tag = tag[4:]
    match = re.fullmatch(r'v(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]{0,2})(?:-beta\.([1-9][0-9]?))?', tag)
    if not match or match[4] == "99":
        raise ValueError("Unsupported version")
    major, minor, patch, build = map(int, match.groups("99"))
    return major * 10000000 + minor * 100000 + patch * 100 + build


def plan(tag, prior):
    """Only one migration from the original one-off signers, independently per app."""
    lab = tag.startswith("lab-")
    boundary = "lab-v0.1.0-beta.4" if lab else "v0.1.0-beta.1"
    if boundary not in prior:
        raise ValueError("Missing published baseline")
    channel = {item: code(item) for item in prior if item.startswith("lab-") == lab}
    previous = max(channel, key=channel.get)
    if code(tag) <= channel[previous]:
        raise ValueError("Refuse repeat or downgrade")
    return {
        "tag": tag, "code": code(tag),
        "previous": previous, "previous_code": channel[previous],
        "migration": "yes" if previous == boundary else "no",
    }


if __name__ == "__main__":
    if len(sys.argv) == 2:
        print(code(sys.argv[1]))
    else:
        history = pathlib.Path(sys.argv[2]).read_bytes()
        for key, value in plan(sys.argv[1], history.decode().splitlines()).items():
            print(f"{key}={value}")
        print("history=" + hashlib.sha256(history).hexdigest())
