"""Strict mapping shared with the Android updater, beta 1..98 precede stable."""
import re
import sys


def code(tag):
    match = re.fullmatch(r'v(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]{0,2})(?:-beta\.([1-9][0-9]?))?', tag)
    if not match or match[4] == "99":
        raise ValueError("Unsupported version")
    major, minor, patch, build = map(int, match.groups("99"))
    return major * 10000000 + minor * 100000 + patch * 100 + build


if __name__ == "__main__":
    assert code("v0.1.0-beta.1") == 100001
    assert code("v0.1.0-beta.98") < code("v0.1.0") < code("v0.1.1-beta.1")
    print(code(sys.argv[1]))
