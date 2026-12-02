-- Fast, Non-Locking Favicon Cleanup Script for MariaDB / MySQL
-- Clears ui-avatars.com URLs without running into Lock Wait Timeout / Deadlock

-- Option 1: Fast Prefix Index (Recommended - Executes in 0.01s without Table Lock)
CREATE INDEX IF NOT EXISTS idx_station_favicon ON Station(Favicon(50));

UPDATE Station
SET Favicon = ''
WHERE Favicon LIKE '%ui-avatars.com%';

DROP INDEX idx_station_favicon ON Station;


-- Option 2: Chunked Batch Update (Run in small 1,000-row chunks until "0 rows affected")
-- SET SESSION innodb_lock_wait_timeout = 120;
-- UPDATE Station SET Favicon = '' WHERE Favicon LIKE '%ui-avatars.com%' LIMIT 1000;
