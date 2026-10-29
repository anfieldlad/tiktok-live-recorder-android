package com.stillhere.app.auth

import com.stillhere.app.domain.Platform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LoginCaptureTest {

    private val signedIn = "csrftoken=x; ds_user_id=42; sessionid=42%3Aabcdefgh%3A1"

    @Test
    fun aFinishedInstagramLoginIsKept() =
        assertEquals("42%3Aabcdefgh%3A1", LoginCapture.sessionId(Platform.INSTAGRAM, "https://www.instagram.com/", signedIn))

    @Test
    fun theSaveLoginPromptAfterwardsCountsAsFinished() = assertEquals(
        "42%3Aabcdefgh%3A1",
        LoginCapture.sessionId(Platform.INSTAGRAM, "https://www.instagram.com/accounts/onetap/?next=%2F", signedIn),
    )

    @Test
    fun aSessionStillOnACaptchaIsNotKept() = assertNull(
        LoginCapture.sessionId(Platform.INSTAGRAM, "https://www.instagram.com/challenge/action/AXG/", signedIn),
    )

    @Test
    fun norOneWaitingForATwoFactorCode() = assertNull(
        LoginCapture.sessionId(Platform.INSTAGRAM, "https://www.instagram.com/accounts/login/two_factor?next=%2F", signedIn),
    )

    @Test
    fun norOneOnTheCodeEntryPage() = assertNull(
        LoginCapture.sessionId(Platform.INSTAGRAM, "https://www.instagram.com/auth_platform/codeentry/?apc=x", signedIn),
    )

    @Test
    fun aSessionWithoutTheAccountCookieIsNotKept() = assertNull(
        LoginCapture.sessionId(Platform.INSTAGRAM, "https://www.instagram.com/", "sessionid=42%3Aabcdefgh%3A1"),
    )

    @Test
    fun noSessionNoCapture() =
        assertNull(LoginCapture.sessionId(Platform.INSTAGRAM, "https://www.instagram.com/", "csrftoken=x; ds_user_id=42"))

    @Test
    fun tiktokIsTakenAsSoonAsItsSessionIsSet() = assertEquals(
        "abcdefghijk",
        LoginCapture.sessionId(Platform.TIKTOK, "https://www.tiktok.com/login", "sessionid=abcdefghijk"),
    )
}
