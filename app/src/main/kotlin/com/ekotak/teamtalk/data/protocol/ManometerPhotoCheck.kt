package com.ekotak.teamtalk.data.protocol

import android.graphics.BitmapFactory
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Czy na zdjęciu widać czerwony manometr UT336P (decyzja usera 2026-12-09:
 * „tylko kolor czerwony", offline, bez AI). Liczymy udział nasyconych
 * czerwonych pikseli na pomniejszonym zdjęciu.
 *
 * Świadomie prosto: czerwona rura PEX albo rozdzielacz też przejdą — kontrola
 * łapie zdjęcia „nie tego" (podłoga, ściana, sam rozdzielacz bez manometru),
 * a nie celowe oszustwo. Zdjęcie robione z dalsza (manometr + opisana rura),
 * więc próg jest niski.
 */
object ManometerPhotoCheck {

    /** Najmniejszy udział czerwieni w kadrze — manometr z ~1–1,5 m zajmuje kilka procent. */
    const val MIN_RED_SHARE = 0.008

    suspend fun redShare(file: File): Double = withContext(Dispatchers.Default) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) return@withContext 0.0
        var sample = 1
        while (longest / (sample * 2) >= 320) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return@withContext 0.0
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        bmp.recycle()
        val hsv = FloatArray(3)
        var red = 0
        for (c in px) {
            Color.colorToHSV(c, hsv)
            val hue = hsv[0]
            if ((hue <= 14f || hue >= 345f) && hsv[1] >= 0.5f && hsv[2] >= 0.3f) red++
        }
        red.toDouble() / px.size
    }

    suspend fun looksLikeUt336p(file: File): Boolean = redShare(file) >= MIN_RED_SHARE
}
