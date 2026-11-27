package com.ekotak.teamtalk.data.ble

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Protokół manometru UNI-T UT336P po BLE — zdjęty z aplikacji producenta
 * (iENV2.0 3.8.16, pakiet `com.unitrend.ut336p`), bo nigdzie nie jest opisany.
 *
 * Ramka w obie strony: `AA 55` · długość (2 B, big-endian, = całość − 4) ·
 * komenda (1 B) · dane · suma kontrolna (2 B, big-endian, suma bajtów przed nią).
 * Miernik sam z siebie milczy — dane na żywo puszcza dopiero po komendzie
 * „ustawienia panelu” z zapalonym bitem PrintOutLive.
 */
object Ut336pProtocol {
    /** Nazwa, którą miernik rozgłasza — po niej filtrujemy skan. */
    const val DEVICE_NAME = "UT336P"

    val SERVICE: UUID = UUID.fromString("0000ff12-0000-1000-8000-00805f9b34fb")
    val CHAR_WRITE: UUID = UUID.fromString("0000ff01-0000-1000-8000-00805f9b34fb")
    val CHAR_NOTIFY: UUID = UUID.fromString("0000ff02-0000-1000-8000-00805f9b34fb")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private const val HEAD_0 = 0xAA
    private const val HEAD_1 = 0x55

    /** Komenda setPanelSettings_B. */
    private const val CMD_SET_PANEL = 0x43

    /** Odpowiedź z pomiarem na żywo. */
    const val CMD_LIVE = 0x01

    /** Dane na żywo: 4 B ciśnienie + 4 B temperatura + ważność temp. + tryb LP/HP. */
    private const val LIVE_FRAME_SIZE = 17

    /** Włącza strumień pomiarów na żywo. */
    fun startLive(): ByteArray = panelPrintOut(on = true)

    /** Wyłącza strumień — miernik wraca do pracy bez telefonu. */
    fun stopLive(): ByteArray = panelPrintOut(on = false)

    /**
     * Ustawienia panelu niosą dziesięć pól naraz; dwubajtowa maska mówi, które
     * miernik ma przyjąć. Zapalamy tylko bit PrintOutLive (najmłodszy bit
     * drugiego bajtu maski), więc jednostki, wyłączanie i podświetlenie zostają,
     * jak ustawił je montażysta.
     */
    private fun panelPrintOut(on: Boolean): ByteArray = frame(
        CMD_SET_PANEL,
        byteArrayOf(
            0x00, 0x01, // maska: tylko PrintOutLive
            if (on) 0x01 else 0x00, // PrintOutLive
            0x00, // Hold
            0x00, // BLE
            0x00, // automatyczne wyłączanie
            0x00, // zapis do pamięci
            0x00, 0x00, // interwał zapisu
            0x00, // jednostka temperatury
            0x00, // podświetlenie
            0x00, // jednostka ciśnienia
        ),
    )

    fun frame(cmd: Int, payload: ByteArray): ByteArray {
        val total = 2 + 2 + 1 + payload.size + 2
        val out = ByteArray(total)
        out[0] = HEAD_0.toByte()
        out[1] = HEAD_1.toByte()
        val length = total - 4
        out[2] = (length shr 8).toByte()
        out[3] = length.toByte()
        out[4] = cmd.toByte()
        payload.copyInto(out, 5)
        var sum = 0
        for (i in 0 until total - 2) sum += out[i].toInt() and 0xFF
        out[total - 2] = (sum shr 8).toByte()
        out[total - 1] = sum.toByte()
        return out
    }

    /** Jeden pomiar z miernika. */
    data class Reading(
        /** Ciśnienie manometryczne w barach — miernik podaje bar niezależnie od jednostki na ekranie. */
        val bar: Double,
        /** Temperatura z sondy zaciskowej; `null`, gdy sonda niepodłączona albo poza zakresem. */
        val tempC: Double?,
    )

    /**
     * Składa ramki z kawałków powiadomień. BLE tnie dłuższe odpowiedzi na
     * pakiety po MTU, a jeden pakiet bywa końcem jednej ramki i początkiem
     * następnej — dlatego bufor, a nie parsowanie każdego powiadomienia osobno.
     */
    class FrameAssembler {
        private val buffer = ByteArrayOutputStream()

        /** Dokłada kawałek i oddaje wszystkie ramki, które się już domknęły. */
        fun push(chunk: ByteArray): List<ByteArray> {
            buffer.write(chunk)
            val frames = mutableListOf<ByteArray>()
            val data = buffer.toByteArray()
            var start = 0
            while (true) {
                // Szukamy nagłówka — śmieci przed nim (urwana ramka) wyrzucamy.
                while (start + 1 < data.size &&
                    !((data[start].toInt() and 0xFF) == HEAD_0 && (data[start + 1].toInt() and 0xFF) == HEAD_1)
                ) start++
                if (data.size - start < 5) break
                val length = ((data[start + 2].toInt() and 0xFF) shl 8) or (data[start + 3].toInt() and 0xFF)
                if (length <= 0 || length >= 1000) {
                    start += 2 // fałszywy nagłówek w środku danych
                    continue
                }
                val total = length + 4
                if (data.size - start < total) break
                frames += data.copyOfRange(start, start + total)
                start += total
            }
            buffer.reset()
            if (start < data.size) buffer.write(data, start, data.size - start)
            return frames
        }

        fun clear() = buffer.reset()
    }

    fun command(frame: ByteArray): Int = if (frame.size > 4) frame[4].toInt() and 0xFF else -1

    /** Pomiar z ramki [CMD_LIVE]; `null` dla innych ramek albo uszkodzonych. */
    fun parseLive(frame: ByteArray): Reading? {
        if (frame.size < LIVE_FRAME_SIZE || command(frame) != CMD_LIVE) return null
        val buf = ByteBuffer.wrap(frame, 5, 8).order(ByteOrder.LITTLE_ENDIAN)
        val press = buf.float
        val temp = buf.float
        // Sumy kontrolnej nie sprawdzamy: iENV też tego nie robi, a kolejność jej
        // bajtów przy odbiorze jest niepewna. BLE i tak ma CRC na łączu, więc
        // przed śmieciami z rozjechanego bufora chroni zakres miernika (−1…60 bar).
        if (press.isNaN() || press.isInfinite() || press < -1.5f || press > 70f) return null
        val tempOk = (frame[13].toInt() and 0xFF) == 0 && !temp.isNaN() && !temp.isInfinite()
        return Reading(bar = press.toDouble(), tempC = if (tempOk) temp.toDouble() else null)
    }

}
