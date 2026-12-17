package id.libratamentum.app.sync

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * Bingkai data untuk sinkronisasi jaringan lokal: 4 byte panjang (big endian),
 * lalu isi JSON. Tanpa HTTP dan tanpa TLS, karena hanya dipakai di jaringan rumah.
 */
internal object Frames {
    const val MAX_BYTES = 32 * 1024 * 1024

    fun write(out: OutputStream, payload: ByteArray) {
        require(payload.size <= MAX_BYTES) { "Data terlalu besar untuk dikirim." }
        out.write(ByteBuffer.allocate(4).putInt(payload.size).array())
        out.write(payload)
        out.flush()
    }

    fun read(input: InputStream): ByteArray {
        val length = ByteBuffer.wrap(readFully(input, 4)).int
        require(length in 1..MAX_BYTES) { "Bingkai data tidak valid." }
        return readFully(input, length)
    }

    private fun readFully(input: InputStream, size: Int): ByteArray {
        val buffer = ByteArrayOutputStream(size)
        val chunk = ByteArray(16 * 1024)
        var remaining = size
        while (remaining > 0) {
            val read = input.read(chunk, 0, minOf(chunk.size, remaining))
            if (read < 0) throw IllegalArgumentException("Sambungan terputus di tengah data.")
            buffer.write(chunk, 0, read)
            remaining -= read
        }
        return buffer.toByteArray()
    }
}
