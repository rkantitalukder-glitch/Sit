package com.example

import com.example.data.gmail.GmailGenerator
import com.example.data.model.AppSettings
import com.example.data.model.CountryCatalog
import com.example.data.model.GmailMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GmailAndExtensionTest {

    @Test
    fun `initial gmail uses gmail domain and not tempmail`() {
        val randomGmail = GmailGenerator.nextInitialGmail(AppSettings(gmailMode = GmailMode.RANDOM_GMAIL))
        assertTrue(randomGmail.endsWith("@gmail.com"))

        val dotGmail = GmailGenerator.nextInitialGmail(
            AppSettings(gmailMode = GmailMode.DOT_TRICK, baseGmail = "alexmason@gmail.com")
        )
        assertTrue(dotGmail.endsWith("@gmail.com"))

        val poolGmail = GmailGenerator.nextInitialGmail(
            AppSettings(gmailMode = GmailMode.CUSTOM_POOL, customGmailPool = "first.pool@gmail.com")
        )
        assertEquals("first.pool@gmail.com", poolGmail)
    }

    @Test
    fun `country catalog supports all 42 countries and phone generation`() {
        assertEquals(42, CountryCatalog.specificCountries.size)
        assertEquals("All (42)", CountryCatalog.allOption.chipLabel)
        val usPhone = GmailGenerator.generatePhoneNumberForCountry("US")
        assertEquals(10, usPhone.length)
        val bdPhone = GmailGenerator.generatePhoneNumberForCountry("BD")
        assertEquals(11, bdPhone.length)
    }

    @Test
    fun `muse checkpoint script includes human verification captcha selfie and waitlist checks`() {
        val checkpointJs = com.example.engine.DomScripts.getMuseCheckpointStateScript()
        assertTrue(checkpointJs.contains("needsHumanConfirm"))
        assertTrue(checkpointJs.contains("needsSelfieUpload"))
        assertTrue(checkpointJs.contains("captchaSolved"))
        assertTrue(checkpointJs.contains("join the waiting list for muse"))
        assertTrue(checkpointJs.contains("hasUploadedPreview"))
    }
}
