package com.ekotak.teamtalk.presentation.installations

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import com.ekotak.teamtalk.domain.montaz.LeakTest
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Wspólna skala wykresu dla ekranu i dla PNG: oś czasu zawsze pełne 40 minut
 * (widać, ile zostało), oś ciśnienia wokół startu z marginesem — tak, żeby
 * dopuszczalny spadek 0,05 bar był widoczny, a nie zlewał się z linią.
 */
internal data class LeakChartScale(val minBar: Double, val maxBar: Double) {
    companion object {
        fun of(samples: List<LeakTest.Sample>, startBar: Double?): LeakChartScale {
            if (samples.isEmpty()) return LeakChartScale(0.0, 6.0)
            val lo = samples.minOf { it.bar }
            val hi = samples.maxOf { it.bar }
            val center = startBar ?: ((lo + hi) / 2)
            val half = max(0.15, max(hi - center, center - lo) * 1.2)
            return LeakChartScale(center - half, center + half)
        }
    }
}

/**
 * Wykres próby jako PNG — idzie do protokołu jako zdjęcie przy pytaniu
 * o ciśnienie, w miejsce zdjęcia manometru. Rysowany na jasnym tle, bo trafia
 * do PDF-u protokołu, a nie na ekran.
 */
object LeakTestChart {

    fun renderPng(
        samples: List<LeakTest.Sample>,
        verdict: LeakTest.Verdict,
        startedAt: Long,
        meterAddress: String?,
        cancelled: Boolean = false,
    ): ByteArray {
        val w = 1400
        val h = 900
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)

        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 30, 30); textSize = 38f }
        val bold = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD; textSize = 46f }
        val small = Paint(text).apply { textSize = 28f; color = Color.rgb(90, 90, 90) }
        val day = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("pl", "PL"))
        val hour = SimpleDateFormat("HH:mm", Locale("pl", "PL"))

        c.drawText("Próba szczelności — manometr UT336P", 50f, 70f, bold)
        val end = startedAt + LeakTest.DURATION_MS
        c.drawText(
            "${day.format(Date(startedAt))} – ${hour.format(Date(end))} · 40 min · próba powietrzem",
            50f, 120f, text,
        )
        val line = listOf(
            "start ${verdict.startBar?.let { LeakTest.fmt(it) } ?: "—"} bar",
            "koniec ${verdict.endBar?.let { LeakTest.fmt(it) } ?: "—"} bar",
            "spadek ${verdict.dropBar?.let { LeakTest.fmt(it) } ?: "—"} bar (dop. ${LeakTest.fmt(LeakTest.MAX_DROP_BAR)})",
        ).joinToString("   ·   ")
        c.drawText(line, 50f, 170f, text)
        val result = Paint(bold).apply {
            color = if (verdict.passed) Color.rgb(30, 140, 60) else Color.rgb(200, 40, 45)
        }
        c.drawText(if (verdict.passed && !cancelled) "ZALICZONA" else if (cancelled) "PRZERWANA" else "NIEZALICZONA", 50f, 225f, result)
        if (!verdict.passed && verdict.reasons.isNotEmpty()) {
            c.drawText(verdict.reasons.joinToString("; "), 360f, 225f, small)
        }

        // ── Pole wykresu ──
        val left = 140f
        val top = 270f
        val right = w - 130f
        val bottom = h - 90f
        val scale = LeakChartScale.of(samples, verdict.startBar)
        fun x(ms: Long) = left + (right - left) * (ms.toFloat() / LeakTest.DURATION_MS)
        fun y(bar: Double) = bottom - (bottom - top) * ((bar - scale.minBar) / (scale.maxBar - scale.minBar)).toFloat()

        val grid = Paint().apply { color = Color.rgb(225, 225, 225); strokeWidth = 2f }
        for (m in 0..40 step 5) {
            val gx = x(m * 60_000L)
            c.drawLine(gx, top, gx, bottom, grid)
            c.drawText("$m min", gx - 30f, bottom + 40f, small)
        }
        val steps = 6
        for (i in 0..steps) {
            val bar = scale.minBar + (scale.maxBar - scale.minBar) * i / steps
            val gy = y(bar)
            c.drawLine(left, gy, right, gy, grid)
            c.drawText(LeakTest.fmt(bar), 30f, gy + 10f, small)
        }

        verdict.startBar?.let { start ->
            val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(200, 40, 45); strokeWidth = 3f
                style = Paint.Style.STROKE; pathEffect = DashPathEffect(floatArrayOf(18f, 12f), 0f)
            }
            val ly = y(start - LeakTest.MAX_DROP_BAR)
            c.drawLine(left, ly, right, ly, dash)
            c.drawText("granica spadku", right - 230f, ly - 12f, small)
        }

        if (samples.isNotEmpty()) {
            val path = Path()
            samples.forEachIndexed { i, s ->
                val px = x(min(s.atMs, LeakTest.DURATION_MS))
                val py = y(s.bar)
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(30, 110, 200); strokeWidth = 5f; style = Paint.Style.STROKE
                strokeJoin = Paint.Join.ROUND
            }
            c.drawPath(path, stroke)
        }
        val jumpPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(200, 40, 45) }
        verdict.jumps.forEach { j ->
            val near = samples.minByOrNull { kotlin.math.abs(it.atMs - j.atMs) } ?: return@forEach
            c.drawCircle(x(j.atMs), y(near.bar), 12f, jumpPaint)
        }

        // ── Temperatura (prawa oś, pomarańczowa) — wymóg od 2026-12-09 ──
        val temps = samples.filter { it.tempC != null }
        val tempPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(230, 120, 20); strokeWidth = 4f; style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
        }
        val tempText = Paint(small).apply { color = Color.rgb(200, 100, 10) }
        if (temps.isNotEmpty()) {
            val tLo = temps.minOf { it.tempC!! }
            val tHi = temps.maxOf { it.tempC!! }
            val tMid = (tLo + tHi) / 2
            val tHalf = max(1.0, (tHi - tLo) / 2 * 1.3)
            fun ty(t: Double) = bottom - (bottom - top) * ((t - (tMid - tHalf)) / (2 * tHalf)).toFloat()
            for (i in 0..steps) {
                val t = tMid - tHalf + 2 * tHalf * i / steps
                c.drawText("%.1f°".format(Locale("pl", "PL"), t), right + 12f, ty(t) + 10f, tempText)
            }
            val tp = Path()
            temps.forEachIndexed { i, s ->
                val px = x(min(s.atMs, LeakTest.DURATION_MS))
                val py = ty(s.tempC!!)
                if (i == 0) tp.moveTo(px, py) else tp.lineTo(px, py)
            }
            c.drawPath(tp, tempPaint)
            c.drawText(
                "temperatura %.1f → %.1f °C".format(Locale("pl", "PL"), temps.first().tempC, temps.last().tempC),
                right - 420f, top - 20f, tempText,
            )
        } else {
            c.drawText("brak odczytu temperatury", right - 360f, top - 20f, tempText)
        }
        c.drawText("ciśnienie [bar]", left, top - 20f, Paint(small).apply { color = Color.rgb(30, 110, 200) })

        meterAddress?.let { c.drawText("miernik $it · ${samples.size} pomiarów", left, h - 25f, small) }

        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return out.toByteArray()
    }
}
