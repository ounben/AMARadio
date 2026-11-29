package com.ounben.amaradio.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import coil.imageLoader
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.future

/**
 * A Media3 [BitmapLoader] implementation that uses Coil for efficient image loading,
 * caching, and memory management.
 */
@UnstableApi
class CoilBitmapLoader(context: Context) : BitmapLoader {
    companion object {
        private const val TAG = "CoilBitmapLoader"
    }

    private val appContext = context.applicationContext ?: context
    private val scope = CoroutineScope(
        Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Uncaught exception in CoilBitmapLoader scope", throwable)
        }
    )

    override fun supportsMimeType(mimeType: String): Boolean = true

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        return scope.future {
            try {
                val request = ImageRequest.Builder(appContext)
                    .data(data)
                    .allowHardware(false)
                    .build()
                val result = appContext.imageLoader.execute(request)
                if (result is SuccessResult) {
                    extractBitmap(result.drawable)
                } else {
                    val throwable = (result as? ErrorResult)?.throwable
                    Log.w(TAG, "Failed to decode bitmap (${data.size} bytes)", throwable)
                    throw (throwable as? Exception) ?: IllegalStateException("Failed to decode bitmap", throwable)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "decodeBitmap failed (${data.size} bytes)", t)
                throw (t as? Exception) ?: IllegalStateException("decodeBitmap failed", t)
            }
        }
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        return scope.future {
            try {
                val request = ImageRequest.Builder(appContext)
                    .data(uri)
                    .allowHardware(false)
                    .build()
                val result = appContext.imageLoader.execute(request)
                if (result is SuccessResult) {
                    extractBitmap(result.drawable)
                } else {
                    val throwable = (result as? ErrorResult)?.throwable
                    Log.w(TAG, "Failed to load bitmap from $uri", throwable)
                    throw (throwable as? Exception) ?: IllegalStateException("Failed to load bitmap from $uri", throwable)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "loadBitmap failed for $uri", t)
                throw (t as? Exception) ?: IllegalStateException("loadBitmap failed for $uri", t)
            }
        }
    }

    @OptIn(UnstableApi::class)
    override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap>? {
        return try {
            val artworkData = metadata.artworkData
            if (artworkData != null) {
                return decodeBitmap(artworkData)
            }
            val artworkUri = metadata.artworkUri
            if (artworkUri != null) {
                return loadBitmap(artworkUri)
            }
            null
        } catch (t: Throwable) {
            Log.e(TAG, "loadBitmapFromMetadata failed", t)
            null
        }
    }

    private fun extractBitmap(drawable: Drawable): Bitmap {
        return (drawable as? BitmapDrawable)?.bitmap ?: drawable.toBitmap()
    }
}
