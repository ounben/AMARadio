#!/usr/bin/env python3
"""
Export MariaDB Radio-Browser Database to Optimized SQLite (.db.gz)
===================================================================
Connects to MariaDB using credentials from a .env file, extracts all active
stations, creates the exact Room-compatible SQLite database structure for
AMARadio with all required indexes and cache tables (TagCache, LanguageCache),
runs ANALYZE/VACUUM, and compresses the result into a .db.gz archive ready for CDN distribution.

Prerequisites:
  pip install pymysql python-dotenv
"""

import gzip
import os
import sqlite3
import sys
import time
from pathlib import Path
import pymysql
from dotenv import load_dotenv

# Load environment variables from .env in current folder or script folder
script_dir = Path(__file__).parent.resolve()
env_file = script_dir / ".env"
if env_file.exists():
    load_dotenv(env_file)
else:
    load_dotenv()

DB_HOST = os.getenv("DB_HOST", "localhost")
DB_PORT = int(os.getenv("DB_PORT", "3306"))
DB_USER = os.getenv("DB_USER", "root")
DB_PASSWORD = os.getenv("DB_PASSWORD", "")
DB_NAME = os.getenv("DB_NAME", "radiobrowser")

OUTPUT_DB_NAME = os.getenv("OUTPUT_DB_NAME", "stations.db")
OUTPUT_DB_PATH = script_dir / OUTPUT_DB_NAME
OUTPUT_GZ_PATH = script_dir / f"{OUTPUT_DB_NAME}.gz"

# Complete MariaDB to SQLite column mapping (exact match for AMARadio StationEntity)
COLUMNS = [
    "StationID", "Name", "Url", "Homepage", "Favicon", "Creation",
    "Country", "Language", "Tags", "Votes", "Subcountry", "clickcount",
    "ClickTrend", "ClickTimestamp", "Codec", "LastCheckOK", "LastCheckTime",
    "Bitrate", "UrlCache", "LastCheckOkTime", "Hls", "ChangeUuid",
    "StationUuid", "CountryCode", "LastLocalCheckTime", "CountrySubdivisionCode",
    "GeoLat", "GeoLong", "SslError", "LanguageCodes", "ExtendedInfo",
    "ServerUuid", "LastChangeTime"
]


def create_sqlite_schema(conn: sqlite3.Connection):
    cursor = conn.cursor()

    # 1. Main Station Table
    cursor.execute("""
        CREATE TABLE IF NOT EXISTS `Station` (
            `StationID` INTEGER,
            `Name` TEXT,
            `Url` TEXT,
            `Homepage` TEXT,
            `Favicon` TEXT,
            `Creation` TEXT NOT NULL,
            `Country` TEXT,
            `Language` TEXT,
            `Tags` TEXT,
            `Votes` INTEGER,
            `Subcountry` TEXT,
            `clickcount` INTEGER NOT NULL,
            `ClickTrend` INTEGER,
            `ClickTimestamp` TEXT,
            `Codec` TEXT,
            `LastCheckOK` INTEGER NOT NULL,
            `LastCheckTime` TEXT,
            `Bitrate` INTEGER NOT NULL,
            `UrlCache` TEXT NOT NULL,
            `LastCheckOkTime` TEXT,
            `Hls` INTEGER NOT NULL,
            `ChangeUuid` TEXT,
            `StationUuid` TEXT PRIMARY KEY NOT NULL,
            `CountryCode` TEXT,
            `LastLocalCheckTime` TEXT,
            `CountrySubdivisionCode` TEXT,
            `GeoLat` REAL,
            `GeoLong` REAL,
            `SslError` INTEGER NOT NULL,
            `LanguageCodes` TEXT,
            `ExtendedInfo` INTEGER NOT NULL,
            `ServerUuid` TEXT,
            `LastChangeTime` TEXT
        );
    """)

    # 2. Tag Cache Table
    cursor.execute("""
        CREATE TABLE IF NOT EXISTS `TagCache` (
            `TagName` TEXT NOT NULL,
            `StationCount` INTEGER DEFAULT 0,
            `StationCountWorking` INTEGER DEFAULT 0,
            PRIMARY KEY(`TagName`)
        );
    """)

    # 3. Language Cache Table
    cursor.execute("""
        CREATE TABLE IF NOT EXISTS `LanguageCache` (
            `LanguageName` TEXT NOT NULL,
            `StationCount` INTEGER DEFAULT 0,
            `StationCountWorking` INTEGER DEFAULT 0,
            PRIMARY KEY(`LanguageName`)
        );
    """)
            PRIMARY KEY(`LanguageName`)
        );
    """)

    # 4. Room Required Indexes
    cursor.execute("CREATE UNIQUE INDEX IF NOT EXISTS `index_Station_ChangeUuid` ON `Station` (`ChangeUuid`);")
    cursor.execute("CREATE INDEX IF NOT EXISTS `index_Station_CountryCode` ON `Station` (`CountryCode`);")
    cursor.execute("CREATE INDEX IF NOT EXISTS `index_Station_Language` ON `Station` (`Language`);")
    cursor.execute("CREATE INDEX IF NOT EXISTS `index_Station_Votes` ON `Station` (`Votes`);")
    cursor.execute("CREATE INDEX IF NOT EXISTS `index_Station_clickcount` ON `Station` (`clickcount`);")
    cursor.execute("CREATE INDEX IF NOT EXISTS `index_Station_LastChangeTime` ON `Station` (`LastChangeTime`);")
    cursor.execute("CREATE INDEX IF NOT EXISTS `index_Station_Bitrate` ON `Station` (`Bitrate`);")
    cursor.execute("CREATE INDEX IF NOT EXISTS `index_Station_Hls` ON `Station` (`Hls`);")

    cursor.execute("CREATE INDEX IF NOT EXISTS `index_TagCache_StationCount` ON `TagCache` (`StationCount` DESC);")
    cursor.execute("CREATE INDEX IF NOT EXISTS `index_LanguageCache_StationCount` ON `LanguageCache` (`StationCount` DESC);")

    conn.commit()


def main():
    print("=" * 65)
    print(" MariaDB -> SQLite Exporter for AMARadio")
    print("=" * 65)
    print(f"Connecting to MariaDB at {DB_HOST}:{DB_PORT} (DB: {DB_NAME}, User: {DB_USER})...")

    start_time = time.time()

    # Remove existing temporary SQLite files if present
    if OUTPUT_DB_PATH.exists():
        OUTPUT_DB_PATH.unlink()
    if OUTPUT_GZ_PATH.exists():
        OUTPUT_GZ_PATH.unlink()

    # 1. Connect to MariaDB
    try:
        mariadb_conn = pymysql.connect(
            host=DB_HOST,
            port=DB_PORT,
            user=DB_USER,
            password=DB_PASSWORD,
            database=DB_NAME,
            cursorclass=pymysql.cursors.DictCursor,
            connect_timeout=10
        )
    except Exception as e:
        print(f"ERROR: Failed connecting to MariaDB: {e}")
        sys.exit(1)

    print("Connected successfully to MariaDB.")

    # 2. Fetch all stations from MariaDB 1-to-1 (excluding LastChangeTime from SQL query)
    mariadb_cols = [c for c in COLUMNS if c != "LastChangeTime"]
    select_fields = ", ".join([f"`{col}`" for col in mariadb_cols])
    query = f"SELECT {select_fields} FROM `Station` WHERE `StationUuid` IS NOT NULL AND `StationUuid` != ''"

    print("Fetching stations 1-to-1 from MariaDB...")
    with mariadb_conn.cursor() as cursor:
        cursor.execute(query)
        stations = cursor.fetchall()

    print(f"Fetched {len(stations):,} stations.")

    # 3. Create SQLite Database
    sqlite_conn = sqlite3.connect(str(OUTPUT_DB_PATH))
    sqlite_conn.execute("PRAGMA page_size = 4096;")
    sqlite_conn.execute("PRAGMA journal_mode = OFF;")
    sqlite_conn.execute("PRAGMA synchronous = OFF;")

    create_sqlite_schema(sqlite_conn)

    # 4. Bulk Insert Stations into SQLite
    print("Inserting stations into SQLite...")
    insert_sql = f"INSERT OR REPLACE INTO `Station` ({', '.join(['`' + c + '`' for c in COLUMNS])}) VALUES ({', '.join(['?'] * len(COLUMNS))});"

    rows_to_insert = []
    tag_counts = {}
    lang_counts = {}

    def sanitize_favicon(url):
        if not url:
            return ""
        url_lower = str(url).strip().lower()
        if "ui-avatars.com" in url_lower:
            return ""
        return str(url).strip()

    null_columns = {
        "LastCheckTime",
        "LastCheckOkTime",
        "LastLocalCheckTime",
        "ClickTimestamp",
        "ChangeUuid",
        "ServerUuid",
        "ClickTrend"
    }

    def format_cell(col_name, val):
        if col_name in null_columns:
            return None

        if col_name == "Favicon":
            return sanitize_favicon(val)

        if col_name in ("Creation", "LastChangeTime"):
            if not val:
                return "1970-01-01 00:00:00"
            if hasattr(val, "strftime"):
                return val.strftime("%Y-%m-%d %H:%M:%S")
            return str(val)

        if hasattr(val, "strftime"):
            return val.strftime("%Y-%m-%d %H:%M:%S")

        return val

    for s in stations:
        row = [
            format_cell(col, s.get("Creation") if col == "LastChangeTime" else s.get(col))
            for col in COLUMNS
        ]
        rows_to_insert.append(row)

    sqlite_conn.executemany(insert_sql, rows_to_insert)
    print(f"Inserted {len(rows_to_insert):,} station rows.")

    # 5. Fetch and insert TagCache & LanguageCache directly 1-to-1 from MariaDB
    print("Fetching TagCache & LanguageCache 1-to-1 from MariaDB...")
    with mariadb_conn.cursor() as cursor:
        try:
            cursor.execute("SELECT `TagName`, `StationCount`, `StationCountWorking` FROM `TagCache` WHERE `TagName` IS NOT NULL AND `TagName` != ''")
            tag_rows = [(r["TagName"], int(r.get("StationCount") or 0), int(r.get("StationCountWorking") or 0)) for r in cursor.fetchall()]
            if tag_rows:
                sqlite_conn.executemany("INSERT OR REPLACE INTO `TagCache` (`TagName`, `StationCount`, `StationCountWorking`) VALUES (?, ?, ?);", tag_rows)
                print(f"Inserted {len(tag_rows):,} TagCache rows.")
        except Exception as e:
            print(f"Notice: TagCache fetch from MariaDB skipped: {e}")

        try:
            cursor.execute("SELECT `LanguageName`, `StationCount`, `StationCountWorking` FROM `LanguageCache` WHERE `LanguageName` IS NOT NULL AND `LanguageName` != ''")
            lang_rows = [(r["LanguageName"], int(r.get("StationCount") or 0), int(r.get("StationCountWorking") or 0)) for r in cursor.fetchall()]
            if lang_rows:
                sqlite_conn.executemany("INSERT OR REPLACE INTO `LanguageCache` (`LanguageName`, `StationCount`, `StationCountWorking`) VALUES (?, ?, ?);", lang_rows)
                print(f"Inserted {len(lang_rows):,} LanguageCache rows.")
        except Exception as e:
            print(f"Notice: LanguageCache fetch from MariaDB skipped: {e}")

        # Count languages for LanguageCache
        langs_raw = s.get("Language") or ""
        for lang in langs_raw.split(","):
            clean_lang = lang.strip()
            if clean_lang:
                lang_counts[clean_lang] = lang_counts.get(clean_lang, 0) + 1

    sqlite_conn.executemany(insert_sql, rows_to_insert)
    print(f"Inserted {len(rows_to_insert):,} station rows.")

    # 5. Populate TagCache & LanguageCache
    print("Populating TagCache & LanguageCache...")
    tag_rows = [(tag, count, count) for tag, count in tag_counts.items()]
    sqlite_conn.executemany("INSERT OR REPLACE INTO `TagCache` (`TagName`, `StationCount`, `StationCountWorking`) VALUES (?, ?, ?);", tag_rows)

    lang_rows = [(lang, count, count) for lang, count in lang_counts.items()]
    sqlite_conn.executemany("INSERT OR REPLACE INTO `LanguageCache` (`LanguageName`, `StationCount`, `StationCountWorking`) VALUES (?, ?, ?);", lang_rows)

    # 6. Run ANALYZE and VACUUM
    print("Running SQLite ANALYZE & VACUUM optimization...")
    sqlite_conn.commit()
    sqlite_conn.execute("ANALYZE;")
    sqlite_conn.execute("VACUUM;")
    sqlite_conn.close()
    mariadb_conn.close()

    raw_size_mb = OUTPUT_DB_PATH.stat().st_size / (1024 * 1024)
    print(f"Uncompressed SQLite DB size: {raw_size_mb:.2f} MB")

    # 7. Compress into .db.gz archive
    print(f"Compressing into GZIP archive ({OUTPUT_GZ_PATH.name})...")
    with open(OUTPUT_DB_PATH, "rb") as f_in:
        with gzip.open(OUTPUT_GZ_PATH, "wb", compresslevel=9) as f_out:
            f_out.writelines(f_in)

    gz_size_mb = OUTPUT_GZ_PATH.stat().st_size / (1024 * 1024)
    elapsed = time.time() - start_time

    print("=" * 65)
    print(" EXPORT COMPLETE!")
    print("=" * 65)
    print(f" Output DB File : {OUTPUT_DB_PATH}")
    print(f" Output GZ File : {OUTPUT_GZ_PATH}")
    print(f" Final GZ Size  : {gz_size_mb:.2f} MB (compressed from {raw_size_mb:.2f} MB)")
    print(f" Total Time     : {elapsed:.2f} seconds")
    print("=" * 65)


if __name__ == "__main__":
    main()
