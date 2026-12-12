package dev.aura.music

import dev.aura.music.auth.AccountSessionRules
import org.junit.Assert.*
import org.junit.Test

class AccountSessionRulesTest {
    @Test
    fun onlyYouTubePagesCanSupplySessionContext() {
        assertTrue(AccountSessionRules.isYouTubePage("https://music.youtube.com/"))
        assertFalse(AccountSessionRules.isYouTubePage("https://accounts.google.com/"))
        listOf(
                "http://music.youtube.com/",
                "https://youtube.com.evil.test/",
                "https://evil.test/youtube.com",
                "https://user@youtube.com/",
                "https://youtube.com:444/",
                "javascript:alert(1)",
            )
            .forEach { assertFalse(it, AccountSessionRules.isYouTubePage(it)) }
    }

    @Test
    fun loginNavigationAllowsGoogleAndRejectsLookalikes() {
        assertTrue(AccountSessionRules.allowedLoginPage("https://accounts.google.com/ServiceLogin"))
        assertTrue(AccountSessionRules.allowedLoginPage("https://consent.youtube.com/"))
        assertFalse(AccountSessionRules.allowedLoginPage("https://accounts.google.com.evil.test/"))
        assertFalse(AccountSessionRules.allowedLoginPage("intent://accounts.google.com/"))
        assertFalse(AccountSessionRules.allowedLoginPage("https://attacker.example/"))
    }

    @Test
    fun cookiesAreMergedByNameWithoutTruncatingTheirValues() {
        val merged =
            AccountSessionRules.mergeCookies(
                listOf("SID=old; SAPISID=a=b=", "SID=new; OTHER=value")
            )
        assertTrue(merged.contains("SID=new"))
        assertFalse(merged.contains("SID=old"))
        assertTrue(merged.contains("SAPISID=a=b="))
    }

    @Test
    fun allowsGoogleToYouTubeCookieHandoffButDoesNotExtractContextThere() {
        val handoff =
            "https://accounts.youtube.com/accounts/SetSID?continue=https%3A%2F%2Fmusic.youtube.com"
        assertTrue(AccountSessionRules.allowedLoginPage(handoff))
        assertFalse(AccountSessionRules.isYouTubePage(handoff))
        assertFalse(
            AccountSessionRules.allowedLoginPage(
                "https://accounts.youtube.com.evil.test/accounts/SetSID"
            )
        )
        assertFalse(
            AccountSessionRules.allowedLoginPage("http://accounts.youtube.com/accounts/SetSID")
        )
        assertFalse(
            AccountSessionRules.allowedLoginPage(
                "https://credentials@accounts.youtube.com/accounts/SetSID"
            )
        )
    }
}
