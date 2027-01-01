package io.github.ronyeh2.couchpad.adb

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAKeyGenParameterSpec
import java.util.Base64
import javax.crypto.Cipher

/** The key this app is approved by. It stays in the app's private storage. */
class AdbKey internal constructor(private val key: RSAPrivateKey, val isNew: Boolean = false, /** why a saved key couldn't be used */ val problem: String? = null) {
    val modulus: BigInteger get() = key.modulus
    val publicKey: String = encode(key.modulus, RSAKeyGenParameterSpec.F4) + " couchpad"
    val fingerprint get() = MessageDigest.getInstance("MD5").digest(Base64.getDecoder().decode(publicKey.substringBefore(' '))).joinToString(":") { "%02X".format(it) }

    fun sign(token: ByteArray): ByteArray =
        Cipher.getInstance("RSA/ECB/PKCS1Padding").apply { init(Cipher.ENCRYPT_MODE, key) }.doFinal(SHA1_HEADER + token)

    companion object {
        private const val BYTES = 256
        private val SHA1_HEADER = byteArrayOf(0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14)

        fun load(dir: File): AdbKey {
            val file = File(dir, "adbkey")
            val bytes = if (file.exists()) file.readBytes() else null   // one that can't be read now may be readable later, so it isn't replaced
            var problem: String? = null; val saved = bytes?.let { runCatching { KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(it)) as RSAPrivateKey }.onFailure { e -> problem = "${bytes.size} bytes, $e" }.getOrNull() }
            return AdbKey(saved ?: (KeyPairGenerator.getInstance("RSA").apply { initialize(RSAKeyGenParameterSpec(BYTES * 8, RSAKeyGenParameterSpec.F4)) }.generateKeyPair().private as RSAPrivateKey).also { store(file, it.encoded) }, isNew = saved == null, problem)
        }

        private fun store(file: File, bytes: ByteArray) {
            val new = File(file.path + ".new"); FileOutputStream(new).use { it.write(bytes); it.fd.sync() }; if (!new.renameTo(file)) throw IOException("cannot save the key")
        }

        /** Android's own public key layout: word count, -1/n mod 2^32, n, 2^4096 mod n, exponent, all little endian. */
        fun encode(modulus: BigInteger, exponent: BigInteger): String {
            val word = BigInteger.ONE.shiftLeft(32)
            fun little(n: BigInteger) = ByteArray(BYTES).also { out -> n.toByteArray().reversed().take(BYTES).forEachIndexed { i, b -> out[i] = b } }
            fun int(n: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array()
            val out = ByteArrayOutputStream()
            out.write(int(BYTES / 4)); out.write(int(word.subtract(modulus.modInverse(word)).toInt()))
            out.write(little(modulus)); out.write(little(BigInteger.ONE.shiftLeft(BYTES * 16).mod(modulus))); out.write(int(exponent.toInt()))
            return Base64.getEncoder().encodeToString(out.toByteArray())
        }
    }
}
