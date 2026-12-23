package com.fortind.zenith.notifications

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.withTimeoutOrNull

class NotificationAvatars(private val context: Context) {
    suspend fun load(url: String?): Bitmap? = loadSquare(url, AVATAR_PX)?.let(::circleCrop)

    suspend fun loadSquare(url: String?, sizePx: Int): Bitmap? {
        if (url == null) return null
        val request = ImageRequest.Builder(context)
            .data(url)
            .size(sizePx, sizePx)
            .allowHardware(false)
            .build()
        val result = withTimeoutOrNull(AVATAR_TIMEOUT_MS) { SingletonImageLoader.get(context).execute(request) }
        val image = (result as? SuccessResult)?.image ?: return null
        return image.toBitmap().scale(sizePx, sizePx)
    }

    private fun circleCrop(source: Bitmap): Bitmap {
        val output = createBitmap(AVATAR_PX, AVATAR_PX)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val radius = AVATAR_PX / 2f
        Canvas(output).drawCircle(radius, radius, radius, paint)
        return output
    }

    private companion object {
        const val AVATAR_PX = 128
        const val AVATAR_TIMEOUT_MS = 5_000L
    }
}
