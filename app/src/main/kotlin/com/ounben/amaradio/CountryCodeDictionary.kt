package com.ounben.amaradio

import android.content.Context
import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class CountryCodeDictionary private constructor() {
    @Serializable
    private class Country {
        val name: String? = null
        val code: String? = null
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val codeToCountry = ConcurrentHashMap<String, String>()

    fun load(context: Context) {
        try {
            val jsonContent = context.resources.openRawResource(R.raw.countries).use { inputStream ->
                BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { it.readText() }
            }

            val countries = try {
                json.decodeFromString<List<Country>>(jsonContent)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to decode countries.json", t)
                emptyList()
            }

            for (country in countries) {
                val code = country.code?.trim()
                val name = country.name?.trim()
                if (!code.isNullOrEmpty() && !name.isNullOrEmpty()) {
                    codeToCountry[code.lowercase(Locale.ENGLISH)] = name
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load countries raw resource", t)
        }
    }

    fun getCountryByCode(code: String): String? {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) return null
        val lowerCode = trimmed.lowercase(Locale.ENGLISH)

        val locale = try {
            Locale.Builder().setRegion(trimmed).build()
        } catch (_: Throwable) {
            try {
                Locale.Builder().setLanguage("").setRegion(trimmed).build()
            } catch (t: Throwable) {
                Log.w(TAG, "Invalid region code for Locale.Builder: $trimmed", t)
                null
            }
        }

        val displayCountry = try {
            locale?.getDisplayCountry(Locale.getDefault()).orEmpty()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve display country for $trimmed", t)
            ""
        }

        return if (displayCountry.isNotEmpty() && !displayCountry.equals(trimmed, ignoreCase = true)) {
            displayCountry
        } else {
            codeToCountry[lowerCode]
        }
    }

    companion object {
        private const val TAG = "CountryCodeDict"

        @JvmStatic
        val instance = CountryCodeDictionary()
    }
}
