package kr.co.takeaseat.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 모바일 access 토큰 보관 — iOS `KeychainTokenStore` 자리.
 * 키는 Android Keystore(기기 밖으로 못 꺼냄)에 두고, 토큰은 그 키로 AES-GCM 암호화해 SharedPreferences 에 둔다.
 * (EncryptedSharedPreferences 는 지원 중단이라 쓰지 않는다.) 앱은 allowBackup=false 라 백업으로 새지 않는다.
 */
class TokenStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("session", Context.MODE_PRIVATE)

    val token: String?
        get() = prefs.getString(KEY_TOKEN, null)?.let { stored ->
            // 키가 지워졌거나(기기 초기화·잠금 변경) 망가진 값이면 없는 것으로 — 다시 로그인하면 된다
            runCatching { decrypt(stored) }.getOrElse { clear(); null }
        }

    fun save(token: String) {
        prefs.edit().putString(KEY_TOKEN, encrypt(token)).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_TOKEN).apply()
    }

    /** 로그인 시작 때 만든 nonce — 브라우저에 가 있는 동안 앱 프로세스가 죽어도 돌아와서 교환할 수 있게 남긴다. */
    var pendingNonce: String?
        get() = prefs.getString(KEY_NONCE, null)
        set(value) { prefs.edit().apply { if (value == null) remove(KEY_NONCE) else putString(KEY_NONCE, value) }.apply() }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
        }.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(sealed, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val sealed = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, IV_SIZE))
        }
        return String(cipher.doFinal(sealed, IV_SIZE, sealed.size - IV_SIZE), Charsets.UTF_8)
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "tas-mobile-access"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val KEY_TOKEN = "access"
        const val KEY_NONCE = "nonce"
    }
}
