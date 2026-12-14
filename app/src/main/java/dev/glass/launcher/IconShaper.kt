package dev.glass.launcher

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/** Turns any app icon into the same rounded square, so the grid looks uniform. */
object IconShaper {
    private const val CORNER = 0.225f

    fun shape(icon: Drawable, size: Int): ImageBitmap {
        val raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(raw)

        if (icon is AdaptiveIconDrawable) {
            // Adaptive layers are 108dp with a 72dp visible area: overflow by 1/4 per side.
            val o = size / 4
            val bg = icon.background
            if (bg != null) {
                bg.setBounds(-o, -o, size + o, size + o)
                bg.draw(canvas)
            } else {
                canvas.drawColor(Color.WHITE)
            }
            icon.foreground?.let {
                it.setBounds(-o, -o, size + o, size + o)
                it.draw(canvas)
            }
        } else {
            // Legacy icon: centre it on a white tile.
            canvas.drawColor(Color.WHITE)
            val pad = (size * 0.12f).toInt()
            icon.setBounds(pad, pad, size - pad, size - pad)
            icon.draw(canvas)
        }

        // Anti-aliased rounded mask (clipPath on a software canvas would leave jagged edges).
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val r = size * CORNER
        Canvas(out).drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), r, r, paint)
        raw.recycle()
        return out.asImageBitmap()
    }
}
