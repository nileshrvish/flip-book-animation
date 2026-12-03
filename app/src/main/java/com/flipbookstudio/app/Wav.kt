package com.flipbookstudio.app

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Minimal 16-bit mono PCM WAV reader/writer for the generated voiceovers. */
object Wav {
    fun write(file: File, speech: Speech) {
        val n = speech.samples.size
        val buf = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(speech.sampleRate).putInt(speech.sampleRate * 2).putShort(2).putShort(16)
        buf.put("data".toByteArray()).putInt(n * 2)
        for (s in speech.samples) buf.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(buf.array())
        tmp.renameTo(file)
    }

    fun read(file: File): Speech? {
        if (!file.exists() || file.length() < 44) return null
        val buf = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val rate = buf.getInt(24)
        val bits = buf.getShort(34).toInt()
        if (bits != 16) return null
        // find the "data" chunk
        var pos = 12
        while (pos + 8 <= buf.limit()) {
            val id = String(ByteArray(4) { buf.get(pos + it) })
            val size = buf.getInt(pos + 4)
            if (id == "data") {
                val n = minOf(size, buf.limit() - pos - 8) / 2
                val out = FloatArray(n) { buf.getShort(pos + 8 + it * 2) / 32768f }
                return Speech(out, rate)
            }
            pos += 8 + size
        }
        return null
    }
}
