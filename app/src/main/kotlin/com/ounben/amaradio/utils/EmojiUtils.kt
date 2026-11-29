package com.ounben.amaradio.utils

import android.util.Log
import java.util.Locale

object EmojiUtils {
    private const val TAG = "EmojiUtils"

    /**
     * Converts a 2-letter country code to a flag emoji.
     * Example: "US" -> 🇺🇸
     */
    fun getFlagEmoji(countryCode: String?): String? {
        if (countryCode == null || countryCode.length != 2) return null
        return try {
            // Country codes are ASCII identifiers: never let the device locale turn 'i' into 'İ'.
            val code = countryCode.uppercase(Locale.ROOT)
            if (code[0] !in 'A'..'Z' || code[1] !in 'A'..'Z') return null

            val firstChar = Character.codePointAt(code, 0) - 0x41 + 0x1F1E6
            val secondChar = Character.codePointAt(code, 1) - 0x41 + 0x1F1E6

            String(Character.toChars(firstChar)) + String(Character.toChars(secondChar))
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to build flag emoji for countryCode='$countryCode'", t)
            null
        }
    }
}
