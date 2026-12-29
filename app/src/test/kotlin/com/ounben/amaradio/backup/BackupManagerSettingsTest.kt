package com.ounben.amaradio.backup

import android.content.SharedPreferences
import com.ounben.amaradio.alarm.RadioAlarm
import com.ounben.amaradio.database.user.StationAudioEntity
import com.ounben.amaradio.recorder.schedule.RecordingSchedule
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupManagerSettingsTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private class FakeEditor : SharedPreferences.Editor {
        val values = LinkedHashMap<String, Any?>()

        override fun putString(key: String, value: String?): SharedPreferences.Editor = apply { values[key] = value }
        override fun putStringSet(key: String, valuesSet: MutableSet<String>?): SharedPreferences.Editor = apply {
            values[key] = valuesSet?.toSet()
        }
        override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { values[key] = value }
        override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { values[key] = value }
        override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { values[key] = value }
        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { values[key] = value }
        override fun remove(key: String): SharedPreferences.Editor = apply { values.remove(key) }
        override fun clear(): SharedPreferences.Editor = apply { values.clear() }
        override fun commit(): Boolean = true
        override fun apply() {}
    }

    @Test
    fun `exportPreferencesMap excludes device-specific and runtime keys and preserves types`() {
        val raw = mapOf<String, Any>(
            "ui_scale_level" to "125",
            "theme_name" to "dark",
            "settings_language" to "de",
            "pause_when_noisy" to false,
            "stream_connect_timeout" to 12,
            "in_app_eq_enabled" to true,
            "in_app_eq_preset" to 3,
            "in_app_eq_bands" to "100,200,0,-100,50",
            "settings_shake_action" to "random",
            "settings_shake_in_background" to true,
            "custom_long_pref" to 1766000000000L,
            "custom_float_pref" to 1.75f,
            "custom_set_pref" to setOf("alpha", "beta"),
            // Must be excluded:
            "proxySettings" to "{\"host\":\"127.0.0.1\",\"port\":8080}",
            "last_db_sync_time" to "2026-12-17",
            "last_view_route" to "favorites",
            "last_played_station_uuid" to "abc",
            "filter_selected_index" to 2,
            "player_last_tab_index" to 1,
            "recording_saf_tree_uri" to "content://com.android.externalstorage.documents/tree/primary%3AMusic",
            "user_db_migrated_v1" to true,
            "review_action_count" to 42,
            "review_last_time" to 1766000000000L,
            "review_completed" to true,
            "favourites" to "[]",
            "history" to "[]",
            "filter_tabs_json" to "[]"
        )

        val exported = BackupManager.exportPreferencesMap(raw)

        // Excluded keys must not appear
        listOf(
            "last_db_sync_time",
            "last_view_route",
            "last_played_station_uuid",
            "filter_selected_index",
            "player_last_tab_index",
            "recording_saf_tree_uri",
            "user_db_migrated_v1",
            "review_action_count",
            "review_last_time",
            "review_completed",
            "favourites",
            "history",
            "filter_tabs_json",
            "proxySettings"
        ).forEach { excludedKey ->
            assertFalse("Expected $excludedKey to be excluded", exported.settings.containsKey(excludedKey))
            assertFalse("Expected $excludedKey type to be excluded", exported.settingTypes.containsKey(excludedKey))
        }

        // Real settings preserved with exact types
        assertEquals("125", exported.settings["ui_scale_level"])
        assertEquals(BackupManager.TYPE_STRING, exported.settingTypes["ui_scale_level"])
        assertEquals(BackupManager.TYPE_BOOLEAN, exported.settingTypes["pause_when_noisy"])
        assertEquals(BackupManager.TYPE_INT, exported.settingTypes["stream_connect_timeout"])
        assertEquals(BackupManager.TYPE_LONG, exported.settingTypes["custom_long_pref"])
        assertEquals(BackupManager.TYPE_FLOAT, exported.settingTypes["custom_float_pref"])
        assertEquals(BackupManager.TYPE_STRING_SET, exported.settingTypes["custom_set_pref"])

        // Round-trip restore on a brand-new device (existingValue == null)
        val editor = FakeEditor()
        exported.settings.forEach { (key, strValue) ->
            val type = BackupManager.resolveSettingType(
                key = key,
                explicitType = exported.settingTypes[key],
                existingValue = null,
                strValue = strValue
            )
            BackupManager.applyRestoredSetting(editor, key, strValue, type)
        }

        assertEquals("125", editor.values["ui_scale_level"])
        assertTrue(editor.values["ui_scale_level"] is String)
        assertEquals(false, editor.values["pause_when_noisy"])
        assertEquals(12, editor.values["stream_connect_timeout"])
        assertEquals(1766000000000L, editor.values["custom_long_pref"])
        assertEquals(1.75f, editor.values["custom_float_pref"])
        assertEquals(setOf("alpha", "beta"), editor.values["custom_set_pref"])
    }

    @Test
    fun `legacy v4 backup without settingTypes restores ui_scale_level as String on fresh device`() {
        val legacyType = BackupManager.resolveSettingType(
            key = "ui_scale_level",
            explicitType = null,
            existingValue = null,
            strValue = "125"
        )
        assertEquals(BackupManager.TYPE_STRING, legacyType)

        val editor = FakeEditor()
        BackupManager.applyRestoredSetting(editor, "ui_scale_level", "125", legacyType)
        assertEquals("125", editor.values["ui_scale_level"])
        assertTrue("ui_scale_level must be String, not Int", editor.values["ui_scale_level"] is String)
    }

    @Test
    fun `legacy v4 backup json parses cleanly with empty alarms and schedules`() {
        val v4Json = """
            {
              "version": 4,
              "createdAt": 1700000000000,
              "favorites": [],
              "settings": {
                "ui_scale_level": "115",
                "theme_name": "dark"
              }
            }
        """.trimIndent()

        val decoded = json.decodeFromString<BackupData>(v4Json)
        assertEquals(4, decoded.version)
        assertEquals("115", decoded.settings["ui_scale_level"])
        assertTrue(decoded.settingTypes.isEmpty())
        assertTrue(decoded.radioAlarms.isEmpty())
        assertTrue(decoded.recordingSchedules.isEmpty())
    }

    @Test
    fun `v5 backup zip round-trips alarms schedules and filtered settings count in inspectBackup`() = runBlocking {
        val alarm = RadioAlarm(
            id = "alarm-1",
            stationUuid = "u1",
            stationName = "Morning FM",
            streamUrl = "https://example.com/morning.mp3",
            hour = 7,
            minute = 30,
            repeatDays = setOf(2, 3, 4, 5, 6),
            nextTriggerTimeMs = 1900000000000L,
            enabled = true
        )
        val schedule = RecordingSchedule(
            id = "sched-1",
            stationUuid = "u1",
            stationName = "Morning FM",
            streamUrl = "https://example.com/morning.mp3",
            startTimeMs = 1900000000000L,
            endTimeMs = 1900003600000L,
            startHour = 8,
            startMinute = 0,
            endHour = 9,
            endMinute = 0,
            repeatDays = setOf(2),
            playAudio = false,
            enabled = true
        )
        val data = BackupData(
            version = 5,
            settings = mapOf(
                "ui_scale_level" to "110",
                "recording_saf_tree_uri" to "content://ignored"
            ),
            settingTypes = mapOf("ui_scale_level" to BackupManager.TYPE_STRING),
            radioAlarms = listOf(alarm),
            recordingSchedules = listOf(schedule)
        )

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("backup.json"))
            zos.write(json.encodeToString(data).toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val inspection = BackupManager.inspectBackup(ByteArrayInputStream(baos.toByteArray()))
        assertNotNull(inspection)
        assertEquals(5, inspection?.version)
        assertEquals(1, inspection?.settingsCount)
        assertEquals(1, inspection?.radioAlarmsCount)
        assertEquals(1, inspection?.recordingSchedulesCount)
    }

    @Test
    fun `mergeStationAudioEntity restores manual gain EQ and DRC while preserving existing learnedGainDb`() {
        val existing = StationAudioEntity(
            stationUuid = "u1",
            manualGainDb = 0f,
            learnedGainDb = -3.5f,
            eqEnabled = null,
            eqPresetIndex = null,
            eqBands = null,
            drcMode = null
        )
        val incoming = StationAudioEntity(
            stationUuid = "u1",
            manualGainDb = 2.5f,
            learnedGainDb = null,
            eqEnabled = true,
            eqPresetIndex = 2,
            eqBands = "200,100,0,100,200",
            drcMode = "medium"
        )

        val merged = BackupManager.mergeStationAudioEntity(existing, incoming)
        assertEquals(2.5f, merged.manualGainDb)
        assertEquals(-3.5f, merged.learnedGainDb)
        assertEquals(true, merged.eqEnabled)
        assertEquals(2, merged.eqPresetIndex)
        assertEquals("200,100,0,100,200", merged.eqBands)
        assertEquals("medium", merged.drcMode)
    }
}
