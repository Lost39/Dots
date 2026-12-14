package dev.example.dots.settings

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidKeystoreCipherTest {

    @Test
    fun encryptAndDecrypt_roundTripsWithRandomIv() {
        val cipher = AndroidKeystoreCipher(keyAlias = "dots_android_test_key")
        val apiKey = "sk-test-android-keystore-123456"

        val encrypted1 = cipher.encrypt(apiKey)
        val encrypted2 = cipher.encrypt(apiKey)

        assertFalse(encrypted1.contains(apiKey))
        assertNotEquals(encrypted1, encrypted2)
        assertEquals(apiKey, cipher.decrypt(encrypted1))
        assertEquals(apiKey, cipher.decrypt(encrypted2))
        assertEquals("", cipher.encrypt(""))
        assertEquals("", cipher.decrypt(""))
    }
}
