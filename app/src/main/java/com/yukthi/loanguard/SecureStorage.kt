package com.yukthi.loanguard

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

sealed interface ReadResult {
    data object Empty : ReadResult
    data class Ok(val text: String) : ReadResult

    /** Could not be read this time. Nothing is known to be wrong with the file. */
    data object TemporaryFailure : ReadResult

    /** The file is damaged: the key is present and the content does not check out. */
    data object Corrupted : ReadResult

    /** The file exists but its key does not, for example on a restored phone. */
    data object KeyLost : ReadResult
}

/** Only a failed authentication tag proves damage. Every other error may pass. */
fun decryptFailure(error: Exception): ReadResult =
    if (error is AEADBadTagException) ReadResult.Corrupted else ReadResult.TemporaryFailure

/**
 * Evidence file encrypted with a non-exportable AES-256-GCM key held in AndroidKeyStore.
 * File layout: 12-byte IV, then ciphertext with the GCM tag.
 */
object SecureStorage {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "loanguard_evidence_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val FILE_NAME = "evidence.bin"
    private const val DAMAGED = ".damaged-"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    /** Throws if the data cannot be saved. The previous file is left as it was. */
    fun write(context: Context, plaintext: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // The Keystore picks a fresh random 12-byte IV for every encryption.
        cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: createKey())
        val iv = cipher.iv
        check(iv.size == IV_BYTES)
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

        val target = File(context.filesDir, FILE_NAME)
        val temp = File(context.filesDir, "$FILE_NAME.tmp")
        try {
            FileOutputStream(temp).use {
                it.write(iv)
                it.write(encrypted)
                it.fd.sync()
            }
        } catch (e: IOException) {
            // For example, storage is full.
            temp.delete()
            throw e
        }
        if (!temp.renameTo(target)) {
            temp.delete()
            throw IOException("Could not replace the evidence file")
        }
    }

    /** Never creates a key and never changes the file. */
    fun read(context: Context): ReadResult = readFile(File(context.filesDir, FILE_NAME))

    private fun readFile(file: File): ReadResult {
        if (!file.exists()) return ReadResult.Empty
        return try {
            val data = file.readBytes()
            val key = existingKey() ?: return ReadResult.KeyLost
            if (data.size < IV_BYTES + TAG_BITS / 8) return ReadResult.Corrupted
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES))
            val plain = cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
            ReadResult.Ok(String(plain, Charsets.UTF_8))
        } catch (e: Exception) {
            decryptFailure(e)
        }
    }

    /** Sets the unreadable or changed file aside. It is never removed automatically. */
    fun quarantine(context: Context, stamp: Long): String? {
        val file = File(context.filesDir, FILE_NAME)
        val name = "$FILE_NAME$DAMAGED$stamp"
        return if (file.renameTo(File(context.filesDir, name))) name else null
    }

    fun damagedNames(context: Context): List<String> =
        context.filesDir.list().orEmpty().filter { it.startsWith(FILE_NAME + DAMAGED) }.sorted()

    fun readDamaged(context: Context, name: String): ReadResult = readFile(File(context.filesDir, name))

    /** Only after the user has confirmed the files by name. */
    fun deleteDamaged(context: Context): Boolean =
        damagedNames(context).map { File(context.filesDir, it).delete() }.all { it }

    /** Only for an explicit "Delete all" by the user. */
    fun delete(context: Context): Boolean {
        File(context.filesDir, "$FILE_NAME.tmp").delete()
        val file = File(context.filesDir, FILE_NAME)
        return !file.exists() || file.delete()
    }

    private fun existingKey(): SecretKey? {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        return store.getKey(KEY_ALIAS, null) as SecretKey?
    }

    private fun createKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }
}
