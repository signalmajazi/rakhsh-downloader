#!/usr/bin/env python3
"""Keep docs/ROADMAP.md's build log fresh without scanning the whole project.

The roadmap itself is written by hand; this tool only maintains a small generated block at
the end of the file that records which version was built and from which commit. It reads
exactly three cheap things — the version fields in app/build.gradle.kts, the current commit,
and the existing roadmap file — so it never walks the source tree and stays fast on every
build.
"""

from __future__ import annotations

import datetime
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
GRADLE = ROOT / "app" / "build.gradle.kts"
ROADMAP = ROOT / "docs" / "ROADMAP.md"
START = "<!-- AUTO-BUILD-LOG:START -->"
END = "<!-- AUTO-BUILD-LOG:END -->"
MAX_ROWS = 30


def read_version() -> tuple[str, int]:
    text = GRADLE.read_text(encoding="utf-8")
    name = re.search(r'versionName\s*=\s*"([^"]+)"', text)
    code = re.search(r"versionCode\s*=\s*(\d+)", text)
    if not name or not code:
        raise SystemExit("versionName/versionCode not found in app/build.gradle.kts")
    return name.group(1), int(code.group(1))


def git(*args: str) -> str:
    return subprocess.run(
        ["git", *args], cwd=ROOT, check=True, capture_output=True, text=True
    ).stdout.strip()


def read_commit() -> str:
    try:
        return git("rev-parse", "--short=7", "HEAD")
    except Exception:
        return "local"


def read_build_date() -> str:
    try:
        return git("show", "-s", "--format=%cs", "HEAD")
    except Exception:
        return datetime.date.today().isoformat()


def main() -> int:
    version, code = read_version()
    commit = read_commit()
    date = read_build_date()

    if ROADMAP.exists():
        text = ROADMAP.read_text(encoding="utf-8")
    else:
        ROADMAP.parent.mkdir(parents=True, exist_ok=True)
        text = "# نقشهٔ راه رخش\n"

    if START in text and END in text:
        before, rest = text.split(START, 1)
        _, after = rest.split(END, 1)
    else:
        before, after = text.rstrip("\n") + "\n\n", "\n"

    rows: list[str] = []
    if START in text and END in text:
        block = rest.split(END, 1)[0]
        rows = [
            line for line in block.splitlines()
            if line.startswith("| ")
            and not line.startswith("| نسخه")
            and not line.startswith("| ---")
        ]

    entry = f"| {version} | {code} | `{commit}` | {date} |"
    # One row per version/code: a re-run of the same build refreshes its row in place while
    # older versions (even from the same day) stay listed.
    prefix = f"| {version} | {code} |"
    rows = [row for row in rows if not row.startswith(prefix)]
    rows.insert(0, entry)

    table = [
        START,
        "",
        "### آخرین بیلدها (خودکار)",
        "",
        "این جدول در پایان هر بیلد توسط `tools/update-roadmap.py` به‌روز می‌شود.",
        "",
        "| نسخه | versionCode | کامیت | تاریخ |",
        "| --- | --- | --- | --- |",
        *rows[:MAX_ROWS],
        "",
        END,
    ]
    new_text = before + "\n".join(table) + after
    if new_text != text:
        ROADMAP.write_text(new_text, encoding="utf-8")
        print(f"roadmap updated: {version} ({code}) from {commit}")
    else:
        print("roadmap already up to date")
    return 0


if __name__ == "__main__":
    sys.exit(main())