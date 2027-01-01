package io.github.ronyeh2.couchpad.adb

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.math.BigInteger

class AdbKeyTest {
    @get:Rule val folder = TemporaryFolder()

    /** The expected text is what "adb pubkey" prints for a key with this modulus. */
    @Test fun publicKeyMatchesAdb() {
        val modulus = BigInteger("9B61E8222AC3A79BCE75B704754B33868F73C9C8B6828D454FB1F1385B9AFAB144B1990D5D7A845344BE86B5FDA6AFA1B90CE3EB4A06A3AEBA2D67E99A0AA55516B059D56AEF584D4BD9BED3303A0E9EC185C2A44474A6ED21782D9DEC1AD27A1B87957C70E08CEFE5F9FF8E8E724E8BC1964B81B155560F1C86EA0A55EE6B5ED700787BC76993C5F96201F854706A2DA23DEB0F057846DF550DC9E905B0F3CB43B3EE27AC92E73B96042072189F74EE97F4A211E9B4B9F05EAE991B62552896F6EAFECD1C5350463B8069F2CEB06F1DD33B2188C1BF959CD5786D4EC96BF6E0BB3E4CA631C7A46C53CDF35CD22450AB93BCEAA3E04864061142558C0B8F59EB", 16)
        assertEquals("QAAAAD35pgbrWY8LjFVCEQZkSOCj6ryTq1Ak0lzzzVNspMcxpkw+u+D2a8lObXjVnJW/wYghO9Mdb7DO8mmAO0ZQUxzN/ur2lihVYhuZrl7wubTpEaL0l+50nxhyIASWO+eSrCfus0PL87AF6ckNVd9GeAUP6z2iLWpwVPgBYvnFk2nHe3gA115r7lUK6oYcD1ZVsYFLlsGLTnKOjv/55e+M4HB8lYcbetIa7J0teCHtpnREpMKFwZ4OOjDTvtlLTVjvatVZsBZVpQqa6Wctuq6jBkrr4wy5oa+m/bWGvkRThHpdDZmxRLH6mls48bFPRY2CtsjJc4+GM0t1BLd1zpunwyoi6GGbPbV1hR4aJqSGlOR40yrVRY+S4LEbmu9pEg6hqYAQN4OrqAohyYOQ8f8B83e6N1N7ndiJ4HcOXA4X/frUo0F0bS0xNtplvZQItwXyjtzCWzlr43h1XMn3syxfalqi3OemfAV1aCIq3l8ul5JfxHedL5he0C2cRjcuz3F29pGuZTefA/PmDCEOnOBOI9Vgjko7gTlZ6tT1OJXy6Z3dRy54MT1Cn+huI90yxSH1N6dNu1QTrPpMwSGuVga2kxcGpUyvqa5rSDJ17ogKDUWKCjgYnuHL7Jy29EBnRAwuzJSj2AQgWUNOZLL5ljCb1XgxEjNCeG9KQlh1MYGyjxKIBHDnkwEAAQA=", AdbKey.encode(modulus, BigInteger.valueOf(65537)))
    }

    /** Android's approval window shows the same letters and numbers. */
    @Test fun fingerprintIsTheOneAndroidShows() {
        val key = AdbKey.load(folder.root); val md5 = java.security.MessageDigest.getInstance("MD5").digest(java.util.Base64.getDecoder().decode(key.publicKey.substringBefore(' ')))
        assertEquals(md5.joinToString(":") { "%02X".format(it) }, key.fingerprint); assertTrue(key.isNew); assertFalse(AdbKey.load(folder.root).isNew)
    }

    /** Android 11 reads a saved key back as one that doesn't know its public exponent. */
    @Test fun aKeyWithoutItsPublicExponentIsEnough() {
        val full = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().private as java.security.interfaces.RSAPrivateCrtKey
        val plain = object : java.security.interfaces.RSAPrivateKey by full {}; assertFalse(plain is java.security.interfaces.RSAPrivateCrtKey)
        assertEquals(AdbKey(full).publicKey, AdbKey(plain).publicKey)
    }

    @Test fun keyIsKeptBetweenStarts() {
        val first = AdbKey.load(folder.root)
        assertEquals(first.publicKey, AdbKey.load(folder.root).publicKey)
        assertTrue(first.publicKey.endsWith(" couchpad"))
    }

    /** Another key would have to be approved on the screen again. */
    @Test fun keyThatCannotBeReadIsKept() {
        AdbKey.load(folder.root); val file = folder.root.listFiles()!!.single(); val saved = file.readBytes()
        assertTrue(file.setReadable(false)); assertThrows(IOException::class.java) { AdbKey.load(folder.root) }
        assertTrue(file.setReadable(true)); assertArrayEquals(saved, file.readBytes())
    }

    @Test fun damagedKeyIsReplaced() {
        AdbKey.load(folder.root)
        folder.root.listFiles()!!.forEach { it.writeText("nonsense") }
        assertTrue(AdbKey.load(folder.root).publicKey.length > 600)
    }
}
