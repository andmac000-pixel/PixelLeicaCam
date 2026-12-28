package com.pixel.leicacam

import android.graphics.*
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult

object LeicaFrameProcessor {

    fun applyLookAndFrame(
        source: Bitmap,
        lens: PixelLens,
        look: LeicaLook,
        captureResult: TotalCaptureResult?
    ): Bitmap {
        val barHeight = (source.height * 0.10f).toInt().coerceAtLeast(180)
        val resultBitmap = Bitmap.createBitmap(source.width, source.height + barHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(resultBitmap)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.colorFilter = ColorMatrixColorFilter(buildColorMatrix(look))
        canvas.drawBitmap(source, 0f, 0f, paint)

        val bgPaint = Paint().apply { color = Color.WHITE }
        canvas.drawRect(0f, source.height.toFloat(), source.width.toFloat(), resultBitmap.height.toFloat(), bgPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = barHeight * 0.24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = barHeight * 0.17f
            typeface = Typeface.create(Typeface.SANS_SERIF)
        }
        val pad = barHeight * 0.35f
        val centerY = source.height + barHeight / 2f

        canvas.drawText("PIXEL 11 PRO", pad, centerY - barHeight * 0.04f, titlePaint)
        canvas.drawText(look.title.uppercase(), pad, centerY + barHeight * 0.22f, subPaint)

        val iso = captureResult?.get(CaptureResult.SENSOR_SENSITIVITY) ?: 100
        val expNs = captureResult?.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 10_000_000L
        val shutter = if (expNs > 0) "1/${(1_000_000_000L / expNs)}" else "1/100"
        val exifText = "${lens.focalMm}mm  ${lens.aperture}  ${shutter}s  ISO$iso"

        val exifPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = barHeight * 0.19f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val rightEdge = resultBitmap.width - pad
        canvas.drawText(exifText, rightEdge, centerY + barHeight * 0.07f, exifPaint)

        val textWidth = exifPaint.measureText(exifText)
        val dotRadius = barHeight * 0.14f
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E30613") }
        canvas.drawCircle(rightEdge - textWidth - dotRadius * 2.5f, centerY, dotRadius, dotPaint)

        return resultBitmap
    }

    private fun buildColorMatrix(look: LeicaLook): ColorMatrix {
        return ColorMatrix().apply {
            when (look) {
                LeicaLook.AUTHENTIC -> {
                    setSaturation(0.92f)
                    postConcat(contrastMatrix(1.18f, -12f))
                }
                LeicaLook.VIBRANT -> {
                    setSaturation(1.22f)
                    postConcat(contrastMatrix(1.08f, -4f))
                }
                LeicaLook.MONOCHROM -> {
                    setSaturation(0f)
                    postConcat(contrastMatrix(1.35f, -18f))
                }
                LeicaLook.CLASSIC_FILM -> {
                    setSaturation(0.88f)
                    postConcat(contrastMatrix(1.12f, 4f))
                }
            }
        }
    }

    private fun contrastMatrix(contrast: Float, brightness: Float): ColorMatrix {
        return ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, brightness,
                0f, contrast, 0f, 0f, brightness,
                0f, 0f, contrast, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }
}
