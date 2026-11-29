package com.ounben.amaradio.station.live

import android.os.Parcelable
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.icy.IcyHeaders
import com.ounben.amaradio.Utils.parseIntWithDefault
import kotlinx.parcelize.Parcelize
import okhttp3.Response

@UnstableApi
@Parcelize
class ShoutcastInfo(
    @JvmField var metadataOffset: Int = 0,
    @JvmField var bitrate: Int = 0,
    @JvmField var audioInfo: String? = null,
    @JvmField var audioDesc: String? = null,
    @JvmField var audioGenre: String? = null,
    @JvmField var audioName: String? = null,
    @JvmField var audioHomePage: String? = null,
    @JvmField var serverName: String? = null,
    @JvmField var serverPublic: Boolean = false,
    @JvmField var channels: Int = 0,
    @JvmField var sampleRate: Int = 0
) : Parcelable {

    constructor(icyHeaders: IcyHeaders) : this(
        bitrate = icyHeaders.bitrate,
        audioGenre = icyHeaders.genre,
        serverPublic = icyHeaders.isPublic,
        audioName = icyHeaders.name,
        audioHomePage = icyHeaders.url
    )

    companion object {
        private const val TAG = "ShoutcastInfo"

        @JvmStatic
        fun Decode(response: Response): ShoutcastInfo? {
            return try {
                val info = ShoutcastInfo()
                info.metadataOffset = parseIntWithDefault(response.header("icy-metaint"), 0)
                info.bitrate = parseIntWithDefault(response.header("icy-br"), 0)
                info.audioInfo = response.header("ice-audio-info")
                info.audioDesc = response.header("icy-description")
                info.audioGenre = response.header("icy-genre")
                info.audioName = response.header("icy-name")
                info.audioHomePage = response.header("icy-url")
                info.serverName = response.header("Server")
                info.serverPublic = parseIntWithDefault(response.header("icy-pub"), 0) > 0

                info.audioInfo?.let {
                    val audioInfoParams = splitAudioInfo(it)
                    info.channels = parseIntWithDefault(audioInfoParams["ice-channels"], 0)
                    if (info.channels == 0) {
                        info.channels = parseIntWithDefault(audioInfoParams["channels"], 0)
                    }

                    info.sampleRate = parseIntWithDefault(audioInfoParams["ice-samplerate"], 0)
                    if (info.sampleRate == 0) {
                        info.sampleRate = parseIntWithDefault(audioInfoParams["samplerate"], 0)
                    }

                    if (info.bitrate == 0) {
                        info.bitrate = parseIntWithDefault(audioInfoParams["ice-bitrate"], 0)
                        if (info.bitrate == 0) {
                            info.bitrate = parseIntWithDefault(audioInfoParams["bitrate"], 0)
                        }
                    }
                }

                info
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to decode ShoutcastInfo from response", t)
                null
            }
        }

        private fun splitAudioInfo(audioInfo: String): Map<String, String> {
            val params = LinkedHashMap<String, String>()
            val pairs = audioInfo.split(";")
            for (pair in pairs) {
                val idx = pair.indexOf("=")
                if (idx > 0) {
                    val key = pair.substring(0, idx).trim()
                    val value = pair.substring(idx + 1).trim()
                    if (key.isNotEmpty()) {
                        params[key] = value
                    }
                }
            }
            return params
        }
    }
}
