package com.stillhere.app.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstagramProfilePageTest {

    @Test
    fun aSignedInPageHasTheIdAndBothTokens() = assertEquals(
        InstagramProfilePage("25025320", "AdQ-lsd", "NAc-dtsg"),
        InstagramProfilePage.parse(
            """<script>{"require":[["X",[],{"profile_id":"25025320"}]],""" +
                """"define":[["LSD",[],{"token":"AdQ-lsd"},323],["DTSGInitialData",[],{"token":"NAc-dtsg"},258]]}</script>""",
        ),
    )

    @Test
    fun aSignedOutPageHasNoDtsg() = assertEquals(
        InstagramProfilePage("42", "lsd-token", null),
        InstagramProfilePage.parse("""{"props":{"id":"42","username":"x"}} {"lsd":"lsd-token"}"""),
    )

    @Test
    fun aPageWithoutAnAccountIsNothing() =
        assertNull(InstagramProfilePage.parse("""<html>{"LSD",[],{"token":"t"}}Page not found</html>"""))
}
