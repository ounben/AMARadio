package com.ounben.amaradio.data

import android.util.Log
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json

@Serializable
class DataCategory : Comparable<DataCategory> {
    @SerialName("name") var Name: String = ""
    @SerialName("stationcount") var UsedCount: Int = 0

    @Transient var Label: String? = null

    val sortField: String
        get() = Label ?: Name

    override fun compareTo(other: DataCategory): Int {
        return sortField.compareTo(other.sortField, ignoreCase = true)
    }

    companion object {
        private const val TAG = "DataCategory"
        private val jsonConfig = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }

        @JvmStatic
        fun DecodeJson(result: String?): Array<DataCategory> {
            if (result.isNullOrBlank()) return emptyArray()
            return try {
                val trimmedResult = result.trim()
                when {
                    trimmedResult.startsWith("[") -> {
                        jsonConfig.decodeFromString<List<DataCategory>>(trimmedResult).toTypedArray()
                    }
                    trimmedResult.startsWith("<html", ignoreCase = true) ||
                        trimmedResult.startsWith("<!DOCTYPE", ignoreCase = true) -> {
                        Log.w(TAG, "DecodeJson: Received HTML instead of JSON")
                        emptyArray()
                    }
                    else -> {
                        Log.w(TAG, "DecodeJson: Unexpected non-array payload: ${trimmedResult.take(120)}")
                        emptyArray()
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "DecodeJson error", t)
                emptyArray()
            }
        }
    }
}
