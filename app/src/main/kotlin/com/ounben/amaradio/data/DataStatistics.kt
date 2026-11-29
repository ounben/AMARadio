package com.ounben.amaradio.data

import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
class DataStatistics {
    var Name: String = ""
    var Value: String = ""

    companion object {
        private const val TAG = "DataStatistics"
        private val jsonConfig = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        @JvmStatic
        fun DecodeJson(result: String?): Array<DataStatistics> {
            if (result.isNullOrBlank()) return emptyArray()
            val aList = ArrayList<DataStatistics>()
            try {
                val trimmed = result.trim()
                if (trimmed.startsWith("<html", ignoreCase = true) ||
                    trimmed.startsWith("<!DOCTYPE", ignoreCase = true)
                ) {
                    Log.w(TAG, "DecodeJson: Received HTML instead of JSON")
                    return emptyArray()
                }

                val element = jsonConfig.parseToJsonElement(trimmed)
                val jsonObject = element as? JsonObject
                if (jsonObject == null) {
                    Log.w(TAG, "DecodeJson: Expected JSON object, got ${element::class.simpleName}")
                    return emptyArray()
                }

                for ((key, valueElement) in jsonObject) {
                    val aData = DataStatistics()
                    aData.Name = key
                    aData.Value = when (valueElement) {
                        is JsonNull -> ""
                        is JsonPrimitive -> valueElement.content
                        else -> valueElement.toString()
                    }
                    aList.add(aData)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "DecodeJson error", t)
            }
            return aList.toTypedArray()
        }
    }
}
