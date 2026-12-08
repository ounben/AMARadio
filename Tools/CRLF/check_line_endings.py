#!/usr/bin/env python3
"""Cross-platform LF line-ending checker and optional normalizer for Git repositories."""

from __future__ import annotations

import argparse
import os
import subprocess
import sys
from dataclasses import dataclass
from pathlib import Path

BINARY_EXTENSIONS = frozenset(
    {
        ".png",
        ".jpg",
        ".jpeg",
        ".gif",
        ".webp",
        ".ico",
        ".bmp",
        ".avif",
        ".db",
        ".sqlite",
        ".sqlite3",
        ".gz",
        ".zip",
        ".7z",
        ".tar",
        ".xz",
        ".jar",
        ".aar",
        ".apk",
        ".aab",
        ".dex",
        ".class",
        ".so",
        ".dll",
        ".exe",
        ".jks",
        ".keystore",
        ".p12",
        ".bin",
        ".dat",
        ".pdf",
        ".ttf",
        ".otf",
        ".woff",
        ".woff2",
        ".mp3",
        ".ogg",
        ".aac",
        ".m4a",
        ".wav",
        ".flac",
        ".mp4",
        ".mkv",
    }
)

BAT_EXTENSIONS = frozenset({".bat", ".cmd"})


@dataclass
class LineEndingIssue:
    path: str
    kind: str
    crlf: int
    lf: int
    cr: int
    fixed: bool = False


def get_repo_root() -> Path:
    try:
        result = subprocess.run(
            ["git", "rev-parse", "--show-toplevel"],
            capture_output=True,
            check=True,
        )
    except (OSError, subprocess.CalledProcessError) as exc:
        print(f"Fehler: Konnte Git-Repository-Root nicht ermitteln: {exc}", file=sys.stderr)
        sys.exit(2)

    raw_root = result.stdout.decode("utf-8", errors="surrogateescape").strip()
    if not raw_root:
        print("Fehler: Leerer Git-Repository-Root.", file=sys.stderr)
        sys.exit(2)
    return Path(raw_root).resolve()


def list_repo_files(repo_root: Path, tracked_only: bool) -> list[str]:
    cmd = ["git", "-C", str(repo_root), "ls-files", "-z"]
    if not tracked_only:
        cmd.extend(["--cached", "--others", "--exclude-standard"])

    try:
        result = subprocess.run(cmd, capture_output=True, check=True)
    except (OSError, subprocess.CalledProcessError) as exc:
        stderr_text = ""
        if isinstance(exc, subprocess.CalledProcessError) and exc.stderr:
            stderr_text = exc.stderr.decode("utf-8", errors="replace").strip()
        msg = f"Fehler: git ls-files fehlgeschlagen ({exc})"
        if stderr_text:
            msg = f"{msg}: {stderr_text}"
        print(msg, file=sys.stderr)
        sys.exit(2)

    raw_entries = result.stdout.split(b"\x00")
    seen: set[str] = set()
    files: list[str] = []
    for entry in raw_entries:
        if not entry:
            continue
        rel_path = entry.decode("utf-8", errors="surrogateescape")
        if rel_path not in seen:
            seen.add(rel_path)
            files.append(rel_path)
    files.sort()
    return files


def analyze_file(full_path: Path, rel_path: str, fix: bool) -> tuple[str, LineEndingIssue | None]:
    """Returns ('binary' | 'ok' | 'issue', optional LineEndingIssue)."""
    with open(full_path, "rb") as fh:
        data = fh.read()

    if not data:
        return "ok", None

    if b"\x00" in data:
        return "binary", None

    if b"\r" not in data:
        return "ok", None

    crlf_count = data.count(b"\r\n")
    cr_only_count = data.count(b"\r") - crlf_count
    lf_only_count = data.count(b"\n") - crlf_count

    if crlf_count > 0 and lf_only_count == 0 and cr_only_count == 0:
        kind = "CRLF"
    elif cr_only_count > 0 and crlf_count == 0 and lf_only_count == 0:
        kind = "CR"
    else:
        kind = "MIXED"

    fixed = False
    if fix:
        normalized = data.replace(b"\r\n", b"\n").replace(b"\r", b"\n")
        with open(full_path, "wb") as fh:
            fh.write(normalized)
        fixed = True

    return "issue", LineEndingIssue(
        path=rel_path,
        kind=kind,
        crlf=crlf_count,
        lf=lf_only_count,
        cr=cr_only_count,
        fixed=fixed,
    )


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Prueft alle Git-Dateien im Repository auf LF-Zeilenenden (kein CRLF/CR)."
    )
    parser.add_argument(
        "--fix",
        action="store_true",
        help="Wandelt gefundene CRLF/CR-Zeilenenden verlustfrei im Rohbyte-Modus in LF um.",
    )
    parser.add_argument(
        "--include-bat",
        action="store_true",
        help="Prueft bzw. konvertiert zusaetzlich .bat- und .cmd-Dateien.",
    )
    parser.add_argument(
        "--tracked-only",
        action="store_true",
        help="Prueft nur bereits in Git getrackte Dateien.",
    )
    parser.add_argument(
        "paths",
        nargs="*",
        help="Optionale einzelne Dateipfade (ohne Angabe werden alle Git-Dateien geprueft).",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    if hasattr(sys.stdout, "reconfigure"):
        try:
            sys.stdout.reconfigure(encoding="utf-8", errors="replace")
        except Exception:
            pass
    if hasattr(sys.stderr, "reconfigure"):
        try:
            sys.stderr.reconfigure(encoding="utf-8", errors="replace")
        except Exception:
            pass

    args = parse_args(argv)
    repo_root = get_repo_root()
    if args.paths:
        files = args.paths
    else:
        files = list_repo_files(repo_root, tracked_only=args.tracked_only)

    checked_count = 0
    skipped_binary = 0
    skipped_bat = 0
    issues: list[LineEndingIssue] = []

    for rel_path in files:
        candidate = Path(rel_path)
        full_path = candidate if candidate.is_absolute() else (repo_root / candidate)
        if not full_path.is_file() or full_path.is_symlink():
            continue

        ext = os.path.splitext(rel_path)[1].lower()
        if ext in BINARY_EXTENSIONS:
            skipped_binary += 1
            continue

        if not args.include_bat and ext in BAT_EXTENSIONS:
            skipped_bat += 1
            continue

        status, issue = analyze_file(full_path, rel_path, fix=args.fix)
        if status == "binary":
            skipped_binary += 1
            continue

        checked_count += 1
        if issue is not None:
            issues.append(issue)

    print(f"Repository: {repo_root}")
    print(
        f"Gepruefte Textdateien: {checked_count} "
        f"(Binaer uebersprungen: {skipped_binary}, .bat/.cmd uebersprungen: {skipped_bat})"
    )

    if not issues:
        print("OK: Alle geprueften Textdateien verwenden ausschliesslich LF.")
        return 0

    print()
    if args.fix:
        print(f"Auf LF konvertierte Dateien: {len(issues)}")
    else:
        print(f"Dateien mit CRLF/CR gefunden: {len(issues)}")

    path_width = max(len("Path"), *(len(i.path) for i in issues))
    header = f"{'Path':<{path_width}}  {'Type':<5}  {'CRLF':>6}  {'LF':>6}  {'CR':>4}  {'Fixed'}"
    print(header)
    print("-" * len(header))
    for item in issues:
        print(
            f"{item.path:<{path_width}}  {item.kind:<5}  {item.crlf:>6}  {item.lf:>6}  {item.cr:>4}  {item.fixed}"
        )

    if not args.fix:
        print()
        print("Hinweis: Mit 'python Tools/CRLF/check_line_endings.py --fix' auf LF umwandeln.")
        return 1

    return 0


if __name__ == "__main__":
    sys.exit(main())
