package com.fortind.zenith.auth

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface BlobCipher {
    fun seal(plain: ByteArray): ByteArray

    fun open(sealed: ByteArray): ByteArray
}

class UnreadableBlobException(cause: Throwable? = null) : IOException("The stored blob can't be decrypted", cause)

class KeystoreBlobCipher(private val alias: String) : BlobCipher {
    override fun seal(plain: ByteArray): ByteArray = try {
        val cipher = Cipher.getInstance(AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, androidKeystoreAesKey(alias))
        cipher.iv + cipher.doFinal(plain)
    } catch (e: GeneralSecurityException) {
        throw IOException("Could not encrypt", e)
    } catch (e: ProviderException) {
        throw IOException("Could not encrypt", e)
    }

    override fun open(sealed: ByteArray): ByteArray {
        if (sealed.size <= AES_GCM_IV_BYTES) throw UnreadableBlobException()
        return try {
            val key = existingAndroidKeystoreAesKey(alias) ?: throw UnreadableBlobException()
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(AES_GCM_TAG_BITS, sealed, 0, AES_GCM_IV_BYTES))
            cipher.doFinal(sealed, AES_GCM_IV_BYTES, sealed.size - AES_GCM_IV_BYTES)
        } catch (e: GeneralSecurityException) {
            if (isPermanentKeyFailure(e)) throw UnreadableBlobException(e) else throw IOException("Keystore unavailable", e)
        } catch (e: ProviderException) {
            throw IOException("Keystore unavailable", e)
        }
    }
}

internal const val AES_GCM = "AES/GCM/NoPadding"
internal const val AES_GCM_IV_BYTES = 12
internal const val AES_GCM_TAG_BITS = 128
private const val ANDROID_KEYSTORE = "AndroidKeyStore"

internal fun existingAndroidKeystoreAesKey(alias: String): SecretKey? {
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    return keyStore.getKey(alias, null) as? SecretKey
}

internal fun androidKeystoreAesKey(alias: String): SecretKey {
    existingAndroidKeystoreAesKey(alias)?.let { return it }
    val spec = KeyGenParameterSpec.Builder(
        alias,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        .apply { init(spec) }
        .generateKey()
}
