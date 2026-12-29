package tz.co.ravu.rider.identity

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SessionStorage {
    fun read(): RiderSession?
    fun save(session: RiderSession)
    fun clear()
}

/** The token pair and its deadlines are one encrypted, atomically committed record. */
class EncryptedSessionStorage(context: Context, environment: String) : SessionStorage {
    private val prefs = context.getSharedPreferences("ravu_identity_$environment", Context.MODE_PRIVATE)
    private val alias = "ravu_rider_${environment}_session_v1"
    private val aad = alias.toByteArray(Charsets.UTF_8)
    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(create: Boolean): SecretKey {
        val ks = keyStore()
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) throw IdentityException(IdentityError.Storage)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
        }.generateKey()
    }

    override fun read(): RiderSession? {
        val record = prefs.getString("encrypted_session", null) ?: return null
        try {
            val packed = Base64.decode(record, Base64.NO_WRAP)
            require(packed.size > 12)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
            cipher.updateAAD(aad)
            return RiderSession.decode(cipher.doFinal(packed.copyOfRange(12, packed.size)).toString(Charsets.UTF_8))
        } catch (_: Exception) {
            clear()
            throw IdentityException(IdentityError.Storage)
        }
    }

    override fun save(session: RiderSession) {
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(true))
            cipher.updateAAD(aad)
            require(cipher.iv.size == 12)
            val encrypted = cipher.iv + cipher.doFinal(session.encode().toByteArray(Charsets.UTF_8))
            if (!prefs.edit().putString("encrypted_session", Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit()) {
                throw IdentityException(IdentityError.Storage)
            }
        } catch (_: Exception) {
            clear()
            throw IdentityException(IdentityError.Storage)
        }
    }

    override fun clear() {
        val removed = prefs.edit().clear().commit()
        val deleted = runCatching { keyStore().deleteEntry(alias) }.isSuccess
        if (!removed && !deleted) throw IdentityException(IdentityError.Storage)
    }
}
