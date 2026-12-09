package com.ekotak.teamtalk.domain.montaz

import kotlin.math.abs

/**
 * PRÓBA SZCZELNOŚCI PODŁOGÓWKI z manometru UT336P — kryteria ustalone
 * z userem 2026-10-05 (próba powietrzem):
 *
 *  - trwa [DURATION_MS] (40 min) od kliknięcia „Start”,
 *  - ciśnienie na starcie między [START_MIN_BAR] a [START_MAX_BAR],
 *  - na koniec nie niższe niż start − [MAX_DROP_BAR],
 *  - żadnego skoku w górę ani w dół ([JUMP_BAR] w ciągu [JUMP_WINDOW_MS]) —
 *    dobicie kompresorem albo odkręcony zawór unieważnia próbę,
 *  - bez przerwy w odczycie dłuższej niż [MAX_GAP_MS]: w dziurze mógł się
 *    schować właśnie taki skok.
 *
 * Ciśnienie startowe i końcowe to MEDIANA z [EDGE_MS] — jeden odczyt
 * waha się o setne bara, więc porównanie dwóch pojedynczych punktów
 * oblewałoby szczelne instalacje.
 */
object LeakTest {
    const val DURATION_MS = 40 * 60_000L
    const val START_MIN_BAR = 4.0
    const val START_MAX_BAR = 6.0
    const val MAX_DROP_BAR = 0.05
    const val JUMP_BAR = 0.1
    const val JUMP_WINDOW_MS = 10_000L
    const val MAX_GAP_MS = 60_000L
    const val EDGE_MS = 10_000L

    /** Czas trwania w godzinach — tak pyta protokół (`ufh-proba-czas`, jednostka h). */
    const val DURATION_HOURS = 0.67

    data class Sample(
        /** Milisekundy od startu próby. */
        val atMs: Long,
        val bar: Double,
        /** Temperatura z czujnika UT336P (°C); null — czujnik niepodłączony albo odczyt nieważny. */
        val tempC: Double? = null,
    )

    data class Jump(val atMs: Long, val deltaBar: Double)

    data class Verdict(
        val passed: Boolean,
        /** Próba dobiegła 40 minut (albo przerwał ją skok/przerwa — wtedy też jest rozstrzygnięta). */
        val finished: Boolean,
        val startBar: Double?,
        val endBar: Double?,
        val dropBar: Double?,
        val jumps: List<Jump>,
        /** Najdłuższa dziura w odczycie. */
        val maxGapMs: Long,
        /** Powody niezaliczenia, po polsku, do uwagi w protokole. */
        val reasons: List<String>,
    )

    /**
     * Ocena na podstawie zebranych próbek. Wołana co odczyt w trakcie (żeby
     * skok przerwał próbę od razu) i raz na końcu.
     */
    fun evaluate(samples: List<Sample>, elapsedMs: Long): Verdict {
        val reasons = mutableListOf<String>()
        val start = median(samples.filter { it.atMs <= EDGE_MS })
        val endWindow = samples.filter { it.atMs >= elapsedMs - EDGE_MS }
        val end = if (elapsedMs >= EDGE_MS * 2) median(endWindow) else null
        val drop = if (start != null && end != null) start - end else null

        if (start != null && (start < START_MIN_BAR || start > START_MAX_BAR)) {
            reasons += "ciśnienie startowe ${fmt(start)} bar poza zakresem " +
                "${fmt(START_MIN_BAR)}–${fmt(START_MAX_BAR)} bar"
        }

        val jumps = findJumps(samples)
        jumps.firstOrNull()?.let { j ->
            val dir = if (j.deltaBar > 0) "w górę" else "w dół"
            reasons += "skok ciśnienia $dir o ${fmt(abs(j.deltaBar))} bar w ${clock(j.atMs)}"
        }

        var maxGap = 0L
        var prev = 0L
        for (s in samples) {
            maxGap = maxOf(maxGap, s.atMs - prev)
            prev = s.atMs
        }
        maxGap = maxOf(maxGap, elapsedMs - prev)
        if (maxGap > MAX_GAP_MS) {
            reasons += "przerwa w odczycie z miernika ${maxGap / 1000} s"
        }

        val timeUp = elapsedMs >= DURATION_MS
        if (timeUp && drop != null && drop > MAX_DROP_BAR) {
            reasons += "spadek ciśnienia o ${fmt(drop)} bar (dopuszczalne ${fmt(MAX_DROP_BAR)} bar)"
        }
        if (timeUp && start == null) reasons += "brak odczytu na starcie próby"

        return Verdict(
            passed = timeUp && reasons.isEmpty(),
            finished = timeUp || reasons.isNotEmpty(),
            startBar = start,
            endBar = end,
            dropBar = drop,
            jumps = jumps,
            maxGapMs = maxGap,
            reasons = reasons,
        )
    }

    /**
     * Skok = rozpiętość ≥ [JUMP_BAR] w dowolnym oknie [JUMP_WINDOW_MS].
     * Powolne stygnięcie powietrza tego nie da (setne bara na minutę),
     * dobicie z kompresora albo upust — tak.
     */
    private fun findJumps(samples: List<Sample>): List<Jump> {
        val out = mutableListOf<Jump>()
        var from = 0
        var lastJumpAt = -JUMP_WINDOW_MS
        for (i in samples.indices) {
            val s = samples[i]
            while (samples[from].atMs < s.atMs - JUMP_WINDOW_MS) from++
            if (s.atMs - lastJumpAt < JUMP_WINDOW_MS) continue
            for (k in from until i) {
                val delta = s.bar - samples[k].bar
                if (abs(delta) >= JUMP_BAR) {
                    out += Jump(s.atMs, delta)
                    lastJumpAt = s.atMs
                    break
                }
            }
        }
        return out
    }

    private fun median(samples: List<Sample>): Double? {
        if (samples.isEmpty()) return null
        val sorted = samples.map { it.bar }.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }

    fun fmt(bar: Double): String = String.format(java.util.Locale.ROOT, "%.2f", bar).replace('.', ',')

    /** „12:05” — minuty i sekundy od startu. */
    fun clock(ms: Long): String {
        val s = ms / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }
}
