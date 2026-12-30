package id.gydust.app.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class DriveFileTest {
    private val tokens = object : TokenSource {
        override fun accessToken(force: Boolean): String = "akses"
        override fun invalidate() = Unit
    }

    private fun response(code: Int, text: String) =
        Net.Response(code, text.toByteArray(Charsets.UTF_8))

    @Test
    fun `listItems mengurutkan modifiedDate terbaru dan offset zona waktu`() {
        val urls = mutableListOf<String>()
        val transport = HttpTransport { _, url, _, _ ->
            urls += url
            if (url.contains("pageToken=hal2")) {
                response(
                    200,
                    """{"items":[
                        {"id":"c","title":"libratamentum.json","etag":"e3","modifiedDate":"2026-01-02T01:00:00+07:00"},
                        {"id":"d","title":"libratamentum.json","etag":"e4","modifiedDate":""}
                    ]}""",
                )
            } else {
                response(
                    200,
                    """{"nextPageToken":"hal2","items":[
                        {"id":"b","title":"libratamentum.json","etag":"e2","modifiedDate":"2026-01-01T10:00:00Z"},
                        {"id":"a","title":"libratamentum.json","etag":"e1","modifiedDate":"2026-01-02T00:00:00Z"}
                    ]}""",
                )
            }
        }
        val file = DriveFile(transport, tokens)
        val items = file.listItems()
        // a = 2026-01-02 00:00 UTC, c = 2026-01-01 18:00 UTC, b = 2026-01-01 10:00 UTC.
        // Tanggal kosong selalu di belakang.
        assertEquals(listOf("a", "c", "b", "d"), items.map { it.id })
        assertEquals(2, urls.size)
    }

    @Test
    fun `readAll mempertahankan urutan terbaru dari listItems`() {
        val transport = HttpTransport { _, url, _, _ ->
            when {
                url.contains("/drive/v2/files?") -> response(
                    200,
                    """{"items":[
                        {"id":"lama","title":"libratamentum.json","etag":"e1","modifiedDate":"2026-01-01T01:00:00Z"},
                        {"id":"baru","title":"libratamentum.json","etag":"e2","modifiedDate":"2026-01-03T01:00:00Z"}
                    ]}""",
                )
                url.contains("/drive/v2/files/lama?") -> response(200, "isi-lama")
                url.contains("/drive/v2/files/baru?") -> response(200, "isi-baru")
                else -> response(404, "")
            }
        }
        val files = DriveFile(transport, tokens).readAll()
        assertEquals(listOf("baru", "lama"), files.map { it.id })
        assertEquals("isi-baru", files.first().text)
    }
}
