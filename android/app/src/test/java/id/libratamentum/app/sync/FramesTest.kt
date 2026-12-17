package id.libratamentum.app.sync

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

class FramesTest {
    @Test
    fun `frame round trip keeps bytes`() {
        val payload = "halo Libratamentum — é".toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        Frames.write(out, payload)
        val decoded = Frames.read(ByteArrayInputStream(out.toByteArray()))
        assertArrayEquals(payload, decoded)
    }

    @Test
    fun `empty frame is rejected`() {
        val out = ByteArrayOutputStream()
        out.write(ByteBuffer.allocate(4).putInt(0).array())
        assertThrows(IllegalArgumentException::class.java) {
            Frames.read(ByteArrayInputStream(out.toByteArray()))
        }
    }

    @Test
    fun `oversized frame is rejected before reading`() {
        val out = ByteArrayOutputStream()
        out.write(ByteBuffer.allocate(4).putInt(Frames.MAX_BYTES + 1).array())
        assertThrows(IllegalArgumentException::class.java) {
            Frames.read(ByteArrayInputStream(out.toByteArray()))
        }
    }

    @Test
    fun `truncated frame is rejected`() {
        val out = ByteArrayOutputStream()
        Frames.write(out, "abcdef".toByteArray())
        val bytes = out.toByteArray()
        assertThrows(IllegalArgumentException::class.java) {
            Frames.read(ByteArrayInputStream(bytes.copyOf(bytes.size - 2)))
        }
    }

    @Test
    fun `oversized payload is not written`() {
        val out = ByteArrayOutputStream()
        assertThrows(IllegalArgumentException::class.java) {
            Frames.write(out, ByteArray(Frames.MAX_BYTES + 1))
        }
    }
}
