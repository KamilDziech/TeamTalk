package com.ekotak.teamtalk.data.protocol

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ZDJĘCIA I NAGRANIA DOWODÓW (moduł Protokoły).
 *
 *  • Aparat zapisuje do `filesDir/protocol/capture` (udostępnione FileProviderem
 *    do zapisu); stamtąd [stamp] robi kopię Z NADRUKIEM (data i godzina, GPS,
 *    budowa, punkt, autor), a oryginał bez nadruku idzie obok (wymóg z koncepcji).
 *  • Obie wersje zmniejszamy do 2560 px dłuższego boku i JPEG 85 — dowód ma
 *    być czytelny, ale nie ważyć 8 MB przy wysyłce przez komórkę.
 *  • Plik z galerii dostaje ten sam nadruk, a zdarzenie niesie `source=gallery`.
 */
@Singleton
class ProtocolMedia @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val captureDir: File by lazy { File(File(context.filesDir, "protocol"), "capture").apply { mkdirs() } }

    fun newCaptureFile(ext: String): File = File(captureDir, "${UUID.randomUUID()}.$ext")

    /** Kopia pliku z galerii/aparatu (content://) do katalogu roboczego. */
    suspend fun copyFromUri(uri: Uri, ext: String): File? = withContext(Dispatchers.IO) {
        runCatching {
            val out = newCaptureFile(ext)
            context.contentResolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } }
                ?: return@withContext null
            out
        }.getOrNull()
    }

    /**
     * Zdjęcie gotowe do kolejki: (z nadrukiem, oryginał). `null`, gdy pliku nie
     * da się zdekodować (aparat przerwany, pusty plik).
     */
    suspend fun stamp(raw: File, lines: List<String>): Pair<File, File>? = withContext(Dispatchers.IO) {
        val bitmap = decode(raw) ?: return@withContext null
        val original = newCaptureFile("jpg")
        original.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        val stamped = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        bitmap.recycle()
        drawStamp(stamped, lines)
        val out = newCaptureFile("jpg")
        out.outputStream().use { stamped.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        stamped.recycle()
        raw.delete()
        out to original
    }

    /** Wiersze nadruku: czas, GPS, budowa i etap, punkt, autor. */
    fun stampLines(
        client: String,
        pair: String,
        point: String,
        author: String,
        lat: Double?,
        lng: Double?,
        gallery: Boolean,
    ): List<String> {
        val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss", Locale("pl", "PL")))
        val gps = if (lat != null && lng != null) {
            String.format(Locale.ROOT, "GPS %.5f N %.5f E", lat, lng)
        } else {
            "GPS: brak odczytu"
        }
        return listOfNotNull(
            "$now · $gps",
            "Budowa: $client · $pair",
            "Punkt: $point",
            "Autor: $author" + if (gallery) " · z galerii" else "",
        )
    }

    private fun drawStamp(b: Bitmap, lines: List<String>) {
        val canvas = Canvas(b)
        val size = (b.width.coerceAtMost(b.height) / 34f).coerceIn(18f, 64f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = size
            typeface = Typeface.MONOSPACE
        }
        val pad = size * 0.6f
        val lineH = size * 1.3f
        val boxH = lineH * lines.size + pad * 2
        val bg = Paint().apply { color = Color.argb(150, 0, 0, 0) }
        canvas.drawRect(0f, b.height - boxH, b.width.toFloat(), b.height.toFloat(), bg)
        lines.forEachIndexed { i, line ->
            canvas.drawText(line, pad, b.height - boxH + pad + lineH * (i + 1) - size * 0.3f, paint)
        }
    }

    private fun decode(file: File): Bitmap? {
        if (!file.isFile || file.length() == 0L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_PX) sample *= 2
        val raw = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val scale = MAX_PX.toFloat() / maxOf(raw.width, raw.height)
        val rotation = when (
            runCatching { ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)
        ) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (scale >= 1f && rotation == 0f) return raw
        val m = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotation != 0f) postRotate(rotation)
        }
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also { if (it != raw) raw.recycle() }
    }

    private companion object {
        const val MAX_PX = 2560
        const val QUALITY = 85
    }
}
