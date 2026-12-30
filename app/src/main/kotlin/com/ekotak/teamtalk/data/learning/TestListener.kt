package com.ekotak.teamtalk.data.learning

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import kotlin.concurrent.thread
import kotlin.math.log10

/**
 * Nasłuch w teście. Dźwięk zostaje w pamięci telefonu, dopóki nie słychać mowy; wtedy
 * krótki fragment idzie na serwer, który sprawdza, czy rozmowa dotyczy pytania.
 * Progi takie same jak w panelu (`useListening.ts`).
 */
class TestListener @Inject constructor(@ApplicationContext private val context: Context) {

    private class Clip(val entryId: String, val frames: MutableList<ShortArray>)

    /** Jedno nagrywanie; po [active] = false wątek sam sprząta. */
    private class Session(val recorder: AudioRecord) {
        @Volatile var active = true
    }

    private var session: Session? = null

    /** Pytanie na ekranie; null = nie słuchamy (przerwa, wynik). */
    @Volatile var entryId: String? = null

    /** Fragment WAV z mową i pytanie, przy którym padła. Wołane z wątku nagrywania. */
    @Volatile var onClip: ((String, ByteArray) -> Unit)? = null

    /** Rozmowa telefoniczna albo przez internet, już odebrana. */
    fun inCall(): Boolean = audio.mode == AudioManager.MODE_IN_CALL || audio.mode == AudioManager.MODE_IN_COMMUNICATION

    /** Telefon dzwoni albo trwa rozmowa. */
    fun callActive(): Boolean = inCall() || audio.mode == AudioManager.MODE_RINGTONE

    private val audio get() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** `false` = brak zgody na mikrofon albo zajmuje go inna aplikacja. */
    @Synchronized
    fun start(): Boolean {
        if (session != null) return true
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(min, FRAME * 2 * 10),
            )
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return false
        }
        recorder.startRecording()
        if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            recorder.release()
            return false
        }
        val s = Session(recorder)
        session = s
        thread(name = "test-listener", isDaemon = true) { loop(s) }
        return true
    }

    @Synchronized
    fun stop() {
        session?.active = false
        session = null
    }

    private fun loop(s: Session) {
        var before = ArrayDeque<ShortArray>()
        var clip: Clip? = null
        var noise = -45.0
        var speech = 0
        var quiet = 0

        fun flush() {
            clip?.let { if (speech >= MIN_SPEECH) onClip?.invoke(it.entryId, wav(it.frames)) }
            clip = null
        }
        try {
            while (s.active) {
                val frame = ShortArray(FRAME)
                var read = 0
                while (read < FRAME) {
                    val n = s.recorder.read(frame, read, FRAME - read)
                    if (n <= 0) return
                    read += n
                }
                val entry = entryId
                // Mowa tuż przed wysłaniem odpowiedzi należy jeszcze do poprzedniego pytania.
                if (clip != null && clip?.entryId != entry) flush()
                if (entry == null) {
                    before.clear()
                    continue
                }
                val power = frame.sumOf { (it / 32768.0) * (it / 32768.0) } / FRAME
                val db = 10 * log10(power + 1e-10)
                noise = if (db < noise) noise + (db - noise) * 0.3 else noise + 0.03
                val loud = db > noise + ABOVE_NOISE_DB && db > FLOOR_DB
                val current = clip
                if (current == null) {
                    before.addLast(frame)
                    if (before.size > PRE_FRAMES) before.removeFirst()
                    if (loud) {
                        clip = Clip(entry, before.toMutableList())
                        before = ArrayDeque()
                        speech = 1
                        quiet = 0
                    }
                    continue
                }
                current.frames += frame
                if (loud) {
                    speech++
                    quiet = 0
                } else {
                    quiet++
                }
                if (quiet >= QUIET_FRAMES || current.frames.size >= MAX_FRAMES) flush()
            }
        } finally {
            flush()
            runCatching { s.recorder.stop() }
            s.recorder.release()
            synchronized(this) { if (session === s) session = null }
        }
    }

    /** WAV 16 kHz, 16 bitów, mono. */
    private fun wav(frames: List<ShortArray>): ByteArray {
        val size = frames.size * FRAME * 2
        val out = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16)
        out.putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
        out.put("data".toByteArray()).putInt(size)
        frames.forEach { f -> f.forEach { out.putShort(it) } }
        return out.array()
    }

    private companion object {
        const val RATE = 16_000

        /** 100 ms. */
        const val FRAME = 1_600

        /** Fragment kończy się po ciszy albo po tylu ramkach. */
        const val MAX_FRAMES = 100
        const val QUIET_FRAMES = 8
        const val PRE_FRAMES = 5

        /** Tyle ramek mowy musi być w fragmencie, żeby warto było go sprawdzać. */
        const val MIN_SPEECH = 12
        const val ABOVE_NOISE_DB = 10
        const val FLOOR_DB = -60
    }
}
