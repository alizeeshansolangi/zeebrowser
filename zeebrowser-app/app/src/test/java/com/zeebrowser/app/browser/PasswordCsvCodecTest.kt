package com.zeebrowser.app.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordCsvCodecTest {

    @Test
    fun `exports and imports Chrome compatible CSV with quoting`() {
        val items = listOf(
            PlainLoginEntry("reddit.com", "https://www.reddit.com/login", "user@example.com", "P@ss,123\"xyz", "main"),
            PlainLoginEntry("github.com", "https://github.com/login", "dev", "secret999", "")
        )
        val csv = PasswordCsvCodec.toChromeCsv(items)
        val parsed = PasswordCsvCodec.parseChromeCsv(csv)
        assertEquals(2, parsed.size)
        assertEquals("user@example.com", parsed[0].username)
        assertEquals("P@ss,123\"xyz", parsed[0].password)
        assertEquals("github.com", parsed[1].name)
        assertEquals("secret999", parsed[1].password)
    }

    @Test
    fun `encrypts and decrypts backup with passphrase and rejects wrong passphrase`() {
        val secretJson = """[{"host":"example.com","password":"abc"}]"""
        val blob = PasswordCrypto.encryptWithPassphrase(secretJson, "myMasterKey99")
        assertTrue(blob.startsWith("ZEEVAULT1:"))
        assertEquals(secretJson, PasswordCrypto.decryptWithPassphrase(blob, "myMasterKey99"))
        assertNull(PasswordCrypto.decryptWithPassphrase(blob, "wrongPassphrase"))
    }

    @Test
    fun `generateStrongPassword meets length and character complexity`() {
        val pw = PasswordCrypto.generateStrongPassword(18)
        assertEquals(18, pw.length)
        assertTrue(pw.any { it.isUpperCase() })
        assertTrue(pw.any { it.isLowerCase() })
        assertTrue(pw.any { it.isDigit() })
    }
}
