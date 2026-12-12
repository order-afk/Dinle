#!/usr/bin/env python3
"""Regenerate the README's SVGs in docs/assets/: banners, switcher pills, the metaphor card and the architecture.

Every image comes in a light and a dark version for GitHub's <picture> switching, and uses system font stacks only
(GitHub shows SVGs through <img>, which loads no web fonts). Copy lives in the generator modules next to this file:
edit it there, never in the SVGs, then run (from the repository root; Python 3, tested on 3.11 to 3.13, standard
library only):

    python3 scripts/readme_svgs/build.py            # writes docs/assets/
    python3 scripts/readme_svgs/build.py /tmp/svgs  # or anywhere else, to compare first

Each file written is parsed back as XML and must carry a viewBox. Check the result visually on a white and on a
#0d1117 page before committing: text width depends on the fonts of whoever views it.
"""
from __future__ import annotations

import sys
import xml.dom.minidom
from pathlib import Path

import architecture
import banners
import metaphor

ROOT = Path(__file__).resolve().parents[2]


def main(argv: list[str]) -> int:
    out = Path(argv[1]) if len(argv) > 1 else ROOT / "docs" / "assets"
    out.mkdir(parents=True, exist_ok=True)
    paths = banners.write_all(out) + metaphor.write_all(out) + architecture.write_all(out)
    bad = 0
    for path in paths:
        try:
            root = xml.dom.minidom.parse(str(path)).documentElement
            if root.tagName != "svg" or not root.getAttribute("viewBox"):
                raise ValueError("not an <svg> with a viewBox")
            print(f"{path}  {root.getAttribute('viewBox')}")
        except Exception as e:  # report every file, then fail
            print(f"{path}: INVALID: {e}", file=sys.stderr)
            bad += 1
    print(f"{len(paths)} SVGs written, {bad} invalid")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
