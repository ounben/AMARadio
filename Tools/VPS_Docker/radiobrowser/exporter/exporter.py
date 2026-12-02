import datetime
import decimal
import gzip
import io
import json
import os
import sqlite3
import time
from pathlib import Path
import pymysql
import pymysql.cursors

DB_HOST = os.environ.get("DB_HOST", "")
DB_USER = os.environ.get("DB_USER", "")
DB_PASSWORD = os.environ.get("DB_PASSWORD", "")
DB_NAME = os.environ.get("DB_NAME", "")
INTERVAL_SECONDS = int(os.environ.get("INTERVAL_SECONDS", "1800"))

EXPORT_DIR = Path(os.environ.get("EXPORT_DIR", "/export"))

# 1. JSON Snapshot Export Paths
OUTPUT_GZ = EXPORT_DIR / "stations.json.gz"
TEMP_GZ = EXPORT_DIR / "stations.json.gz.tmp"

# 2. SQLite Pre-populated Database Export Paths
OUTPUT_DB_GZ = EXPORT_DIR / "stations.db.gz"
TEMP_DB = EXPORT_DIR / "stations.db.tmp"
TEMP_DB_GZ = EXPORT_DIR / "stations.db.gz.tmp"

SQL_QUERY = """
SELECT 
    StationID,
    Name,
    Url,
    Homepage,
    Favicon,
    Creation,
    Country,
    Language,
    Tags,
    Votes,
    Subcountry,
    clickcount,
    ClickTrend,
    ClickTimestamp,
    Codec,
    LastCheckOK,
    LastCheckTime,
    Bitrate,
    UrlCache,
    LastCheckOkTime,
    Hls,
    ChangeUuid,
    StationUuid,
    CountryCode,
    LastLocalCheckTime,
    CountrySubdivisionCode,
    GeoLat,
    GeoLong,
    SslError,
    LanguageCodes,
    ExtendedInfo,
    ServerUuid
FROM Station
"""

SQLITE_COLUMNS = [
    "StationID", "Name", "Url", "Homepage", "Favicon", "Creation",
    "Country", "Language", "Tags", "Votes", "Subcountry", "clickcount",
    "ClickTrend", "ClickTimestamp", "Codec", "LastCheckOK", "LastCheckTime",
    "Bitrate", "UrlCache", "LastCheckOkTime", "Hls", "ChangeUuid",
    "StationUuid", "CountryCode", "LastLocalCheckTime", "CountrySubdivisionCode",
    "GeoLat", "GeoLong", "SslError", "LanguageCodes", "ExtendedInfo",
    "ServerUuid", "LastChangeTime"
]


def parse_datetime(dt):
    if not dt:
        return "", None
    if isinstance(dt, (datetime.datetime, datetime.date)):
        return dt.strftime("%Y-%m-%d %H:%M:%S"), dt.strftime("%Y-%m-%dT%H:%M:%SZ")
    return str(dt), None


def map_station_json(row):
    creation_std, creation_iso = parse_datetime(row.get("Creation"))
    click_std, click_iso = parse_datetime(row.get("ClickTimestamp"))
    check_std, check_iso = parse_datetime(row.get("LastCheckTime"))
    checkok_std, checkok_iso = parse_datetime(row.get("LastCheckOkTime"))
    local_std, local_iso = parse_datetime(row.get("LastLocalCheckTime"))

    lat = row.get("GeoLat")
    if isinstance(lat, (decimal.Decimal, float)):
        lat = float(lat)

    lon = row.get("GeoLong")
    if isinstance(lon, (decimal.Decimal, float)):
        lon = float(lon)

    return {
        "changeuuid": row.get("ChangeUuid") or "",
        "stationuuid": row.get("StationUuid") or "",
        "serveruuid": row.get("ServerUuid"),
        "name": row.get("Name") or "",
        "url": row.get("Url") or "",
        "url_resolved": row.get("UrlCache") or "",
        "homepage": row.get("Homepage") or "",
        "favicon": sanitize_favicon(row.get("Favicon")),
        "tags": row.get("Tags") or "",
        "country": row.get("Country") or "",
        "countrycode": row.get("CountryCode") or "",
        "iso_3166_2": row.get("CountrySubdivisionCode") or "",
        "state": row.get("Subcountry") or "",
        "language": row.get("Language") or "",
        "languagecodes": row.get("LanguageCodes") or "",
        "votes": int(row.get("Votes") or 0),
        "lastchangetime": creation_std,
        "lastchangetime_iso8601": creation_iso,
        "codec": row.get("Codec") or "",
        "bitrate": int(row.get("Bitrate") or 0),
        "hls": int(row.get("Hls") or 0),
        "lastcheckok": int(row.get("LastCheckOK") or 0),
        "lastchecktime": check_std,
        "lastchecktime_iso8601": check_iso,
        "lastcheckoktime": checkok_std,
        "lastcheckoktime_iso8601": checkok_iso,
        "lastlocalchecktime": local_std,
        "lastlocalchecktime_iso8601": local_iso,
        "clicktimestamp": click_std,
        "clicktimestamp_iso8601": click_iso,
        "clickcount": int(row.get("clickcount") or 0),
        "clicktrend": int(row.get("ClickTrend") or 0),
        "ssl_error": int(row.get("SslError") or 0),
        "geo_lat": lat,
        "geo_long": lon,
        "geo_distance": None,
        "has_extended_info": bool(row.get("ExtendedInfo", False)),
    }


def create_sqlite_schema(conn: sqlite3.Connection):
    cursor = conn.cursor()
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

    cursor.execute("""
        CREATE TABLE IF NOT EXISTS `TagCache` (
            `TagName` TEXT NOT NULL,
            `StationCount` INTEGER DEFAULT 0,
            `StationCountWorking` INTEGER DEFAULT 0,
            PRIMARY KEY(`TagName`)
        );
    """)

    cursor.execute("""
        CREATE TABLE IF NOT EXISTS `LanguageCache` (
            `LanguageName` TEXT NOT NULL,
            `StationCount` INTEGER DEFAULT 0,
            `StationCountWorking` INTEGER DEFAULT 0,
            PRIMARY KEY(`LanguageName`)
        );
    """)

    # Room Required Indexes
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


def sanitize_favicon(url):
    if not url:
        return ""
    url_lower = str(url).strip().lower()
    if "ui-avatars.com" in url_lower:
        return ""
    return str(url).strip()


NULL_COLUMNS = {
    "LastCheckTime",
    "LastCheckOkTime",
    "LastLocalCheckTime",
    "ClickTimestamp",
    "ChangeUuid",
    "ServerUuid",
    "ClickTrend"
}


def format_sqlite_cell(col_name, val):
    if col_name in NULL_COLUMNS:
        return None

    if col_name == "Favicon":
        return sanitize_favicon(val)

    if col_name in ("Creation", "LastChangeTime"):
        if not val:
            return "1970-01-01 00:00:00"
        if isinstance(val, (datetime.datetime, datetime.date)):
            return val.strftime("%Y-%m-%d %H:%M:%S")
        return str(val)

    if isinstance(val, (datetime.datetime, datetime.date)):
        return val.strftime("%Y-%m-%d %H:%M:%S")

    return val


def execute_export():
    EXPORT_DIR.mkdir(parents=True, exist_ok=True)
    timestamp = time.strftime("%Y-%m-%d %H:%M:%S")
    print(f"[{timestamp}] Starte Dual-Export (JSON + SQLite DB) aus {DB_NAME} auf {DB_HOST}...", flush=True)

    try:
        connection = pymysql.connect(
            host=DB_HOST,
            user=DB_USER,
            password=DB_PASSWORD,
            database=DB_NAME,
            cursorclass=pymysql.cursors.SSDictCursor,
            charset="utf8mb4",
        )

        record_count = 0
        sqlite_rows = []
        tag_counts = {}
        lang_counts = {}

        with connection.cursor() as cursor:
            cursor.execute(SQL_QUERY)

            # --- 1. Export JSON GZIP ---
            fd = os.open(str(TEMP_GZ), os.O_WRONLY | os.O_CREAT | os.O_TRUNC)
            with io.FileIO(fd, mode="wb") as raw_file:
                with gzip.GzipFile(filename="stations.json", mode="wb", fileobj=raw_file, mtime=0.0) as gz_out:
                    with io.TextIOWrapper(gz_out, encoding="utf-8") as writer:
                        writer.write("[")
                        is_first = True

                        while True:
                            row = cursor.fetchone()
                            if row is None:
                                break

                            # Collect JSON data
                            station_data = map_station_json(row)
                            serialized = json.dumps(station_data, ensure_ascii=False)

                            if not is_first:
                                writer.write(",")
                            else:
                                is_first = False

                            writer.write(serialized)
                            record_count += 1

                            # Collect SQLite data 1-to-1 (all stations)
                            if row.get("StationUuid"):
                                sqlite_row = [
                                    format_sqlite_cell(col, row.get("Creation") if col == "LastChangeTime" else row.get(col))
                                    for col in SQLITE_COLUMNS
                                ]
                                sqlite_rows.append(sqlite_row)

                        writer.write("]")

            # Fetch TagCache directly from MariaDB 1-to-1
            tag_rows = []
            try:
                with connection.cursor() as cursor_tags:
                    cursor_tags.execute("SELECT `TagName`, `StationCount`, `StationCountWorking` FROM `TagCache` WHERE `TagName` IS NOT NULL AND `TagName` != ''")
                    tag_rows = [(r["TagName"], int(r.get("StationCount") or 0), int(r.get("StationCountWorking") or 0)) for r in cursor_tags.fetchall()]
            except Exception as e_tag:
                print(f"Hinweis: TagCache direkt aus MariaDB lesen fehlgeschlagen ({e_tag}), verwende leere Liste", flush=True)

            # Fetch LanguageCache directly from MariaDB 1-to-1
            lang_rows = []
            try:
                with connection.cursor() as cursor_langs:
                    cursor_langs.execute("SELECT `LanguageName`, `StationCount`, `StationCountWorking` FROM `LanguageCache` WHERE `LanguageName` IS NOT NULL AND `LanguageName` != ''")
                    lang_rows = [(r["LanguageName"], int(r.get("StationCount") or 0), int(r.get("StationCountWorking") or 0)) for r in cursor_langs.fetchall()]
            except Exception as e_lang:
                print(f"Hinweis: LanguageCache direkt aus MariaDB lesen fehlgeschlagen ({e_lang}), verwende leere Liste", flush=True)

        connection.close()

        # Atomic replace for stations.json.gz
        os.replace(str(TEMP_GZ), str(OUTPUT_GZ))
        json_size_mb = OUTPUT_GZ.stat().st_size / (1024 * 1024)
        print(f"JSON-Export erfolgreich: {record_count:,} Stationen | Dateigroesse: {json_size_mb:.2f} MB", flush=True)

        # --- 2. Export SQLite DB GZIP ---
        if TEMP_DB.exists():
            TEMP_DB.unlink()
        if TEMP_DB_GZ.exists():
            TEMP_DB_GZ.unlink()

        sqlite_conn = sqlite3.connect(str(TEMP_DB))
        sqlite_conn.execute("PRAGMA page_size = 4096;")
        sqlite_conn.execute("PRAGMA journal_mode = OFF;")
        sqlite_conn.execute("PRAGMA synchronous = OFF;")

        create_sqlite_schema(sqlite_conn)

        insert_sql = f"INSERT OR REPLACE INTO `Station` ({', '.join(['`' + c + '`' for c in SQLITE_COLUMNS])}) VALUES ({', '.join(['?'] * len(SQLITE_COLUMNS))});"
        sqlite_conn.executemany(insert_sql, sqlite_rows)

        if tag_rows:
            sqlite_conn.executemany("INSERT OR REPLACE INTO `TagCache` (`TagName`, `StationCount`, `StationCountWorking`) VALUES (?, ?, ?);", tag_rows)

        if lang_rows:
            sqlite_conn.executemany("INSERT OR REPLACE INTO `LanguageCache` (`LanguageName`, `StationCount`, `StationCountWorking`) VALUES (?, ?, ?);", lang_rows)

        sqlite_conn.commit()
        sqlite_conn.execute("ANALYZE;")
        sqlite_conn.execute("VACUUM;")
        sqlite_conn.close()

        # Compress SQLite DB into .db.gz
        with open(TEMP_DB, "rb") as f_in:
            with gzip.open(TEMP_DB_GZ, "wb", compresslevel=9) as f_out:
                f_out.writelines(f_in)

        if TEMP_DB.exists():
            TEMP_DB.unlink()

        os.replace(str(TEMP_DB_GZ), str(OUTPUT_DB_GZ))
        db_size_mb = OUTPUT_DB_GZ.stat().st_size / (1024 * 1024)
        print(f"SQLite DB-Export erfolgreich: {len(sqlite_rows):,} aktive Stationen | Dateigroesse: {db_size_mb:.2f} MB", flush=True)

    except Exception as err:
        if TEMP_GZ.exists():
            try:
                TEMP_GZ.unlink()
            except OSError:
                pass
        if TEMP_DB.exists():
            try:
                TEMP_DB.unlink()
            except OSError:
                pass
        if TEMP_DB_GZ.exists():
            try:
                TEMP_DB_GZ.unlink()
            except OSError:
                pass
        print(f"Fehler beim Dual-Export: {err}", flush=True)


if __name__ == "__main__":
    execute_export()
    while True:
        time.sleep(INTERVAL_SECONDS)
        execute_export()
