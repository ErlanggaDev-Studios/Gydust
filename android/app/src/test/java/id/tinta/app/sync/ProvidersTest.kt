package id.tinta.app.sync

import id.tinta.app.data.SyncSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProvidersTest {
    @Test
    fun `parent url keeps the folder`() {
        assertEquals(
            "https://cloud.example.com/a/Tinta/",
            Providers.parentUrl("https://cloud.example.com/a/Tinta/tinta.json"),
        )
        assertEquals(
            "https://cloud.example.com/",
            Providers.parentUrl("https://cloud.example.com/tinta.json"),
        )
        assertEquals(
            "https://cloud.example.com/a/",
            Providers.parentUrl("https://cloud.example.com/a/tinta.json?x=1"),
        )
    }

    @Test
    fun `repo must be owner slash name`() {
        assertEquals("aku/tinta", Providers.repoPath("aku/tinta"))
        assertEquals("aku/tinta", Providers.repoPath("/aku/tinta/"))
        assertThrows(SyncException::class.java) { Providers.repoPath("tinta") }
        assertThrows(SyncException::class.java) { Providers.repoPath("a/b/c") }
        assertThrows(SyncException::class.java) { Providers.repoPath("") }
    }

    @Test
    fun `empty path falls back to the default file`() {
        assertEquals("tinta.json", Providers.filePath(""))
        assertEquals("tinta.json", Providers.filePath("/"))
        assertEquals("sub/tinta.json", Providers.filePath("/sub/tinta.json"))
    }

    @Test
    fun `webdav rejects a url without scheme`() {
        assertThrows(SyncException::class.java) {
            WebDavFile("cloud.example.com/tinta.json", "a", "b")
        }
    }

    @Test
    fun `github needs a token`() {
        assertThrows(SyncException::class.java) {
            GitHubFile(repo = "a/b", path = "tinta.json", branch = "main", token = "")
        }
    }

    @Test
    fun `unknown provider is reported`() {
        val settings = SyncSettings(provider = "off")
        assertThrows(SyncException::class.java) {
            Providers.of(settings, object : TokenSource {
                override fun accessToken(force: Boolean): String = "t"
                override fun invalidate() = Unit
            })
        }
    }

    @Test
    fun `bearer header uses the token`() {
        assertEquals("Bearer abc", Providers.bearer("abc")["Authorization"])
    }

    @Test
    fun `error body message is extracted`() {
        assertEquals(
            "Bad credentials",
            Net.describe("""{"message":"Bad credentials","documentation_url":"x"}"""),
        )
        assertEquals(
            "Something broke",
            Net.describe("""{"error":{"code":500,"message":"Something broke"}}"""),
        )
        assertEquals("plain", Net.describe("plain"))
    }
}
