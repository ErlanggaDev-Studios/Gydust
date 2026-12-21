package id.libratamentum.app.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Tempat menyimpan token OAuth. Implementasi Android memakai Android Keystore. */
internal interface TokenVault {
    fun read(): OAuthTokens?
    fun write(tokens: OAuthTokens)
    fun clear()
}

/** Penyimpanan kunci/nilai kecil untuk revisi Drive (etag) dan mode cadangan. */
internal interface KeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
}

internal class PrefsStore(context: Context, name: String) : KeyValueStore {
    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    override fun get(key: String): String? = prefs.getString(key, null)

    override fun put(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }
}

/**
 * Token OAuth disimpan terenkripsi AES-GCM dengan kunci di Android Keystore.
 * Yang ditulis ke SharedPreferences privat hanya base64 dari IV + ciphertext,
 * bukan di `libratamentum.json` dan tidak ikut ekspor cadangan.
 */
internal class TokenStore(context: Context) : TokenVault {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun read(): OAuthTokens? {
        val packed = prefs.getString(KEY, null) ?: return null
        return runCatching {
            val bytes = Base64.decode(packed, Base64.NO_WRAP)
            if (bytes.size <= IV_BYTES) return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            val plain = cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
            val parts = String(plain, Charsets.UTF_8).split('\n')
            if (parts.size < 3) return null
            OAuthTokens(parts[0], parts[1], parts[2].toLongOrNull() ?: 0L)
        }.getOrNull()
    }

    override fun write(tokens: OAuthTokens) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val data = "${tokens.accessToken}\n${tokens.refreshToken}\n${tokens.expiresAt}".toByteArray(Charsets.UTF_8)
        val encrypted = cipher.doFinal(data)
        prefs.edit().putString(KEY, Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)).apply()
    }

    override fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "libratamentum-oauth"
        const val PREFS = "libratamentum-tokens"
        const val KEY = "google"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/** Cabut token di Google (upaya terbaik). Mengembalikan true bila Google membalas sukses. */
internal fun revokeGoogleToken(transport: HttpTransport, token: String): Boolean {
    if (token.isBlank()) return false
    return runCatching {
        transport.call(
            "POST",
            "https://oauth2.googleapis.com/revoke?token=${Net.encode(token)}",
            emptyMap(),
            null,
        ).ok
    }.getOrDefault(false)
}

/**
 * Sumber token akses untuk Drive: baca dari [vault], perbarui lewat [refresh]
 * bila kedaluwarsa atau dipaksa setelah balasan 401.
 */
internal class VaultTokenSource(
    private val vault: TokenVault,
    private val refresh: (String) -> OAuthTokens,
    private val clock: () -> Long = System::currentTimeMillis,
) : TokenSource {
    override fun accessToken(force: Boolean): String {
        val tokens = vault.read()
            ?: throw SyncException("Akun Google belum tersambung. Tekan Masuk dengan Google.")
        if (!force && tokens.accessToken.isNotBlank() && clock() < tokens.expiresAt - 120_000L) {
            return tokens.accessToken
        }
        if (tokens.refreshToken.isBlank()) {
            throw SyncException("Sesi Google habis. Tekan Masuk ulang.", 401)
        }
        val fresh = refresh(tokens.refreshToken)
        vault.write(
            OAuthTokens(
                accessToken = fresh.accessToken,
                refreshToken = fresh.refreshToken.ifBlank { tokens.refreshToken },
                expiresAt = fresh.expiresAt,
            ),
        )
        return fresh.accessToken
    }

    override fun invalidate() = Unit
}
