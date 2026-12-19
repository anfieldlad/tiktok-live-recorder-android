package com.stillhere.app.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstagramJsonTest {

    @Test
    fun aGuardedBodyLosesItsGuard() =
        assertEquals("""{"status":"ok"}""", InstagramJson.unguard("""for (;;);{"status":"ok"}"""))

    @Test
    fun anUnguardedBodyIsLeftAlone() =
        assertEquals("""{"status":"ok"}""", InstagramJson.unguard("""{"status":"ok"}"""))

    @Test
    fun aGuardAfterLeadingWhitespaceIsStillStripped() =
        assertEquals("""{"a":1}""", InstagramJson.unguard("\n  for (;;);{\"a\":1}"))

    @Test
    fun theGuardTextInsideAValueIsNotTouched() {
        val body = """{"caption":"for (;;); is a loop"}"""
        assertEquals(body, InstagramJson.unguard(body))
    }

    @Test
    fun guardedAndUnguardedParseAlike() = assertEquals(
        InstagramJson.parseObject("""{"items":[]}"""),
        InstagramJson.parseObject("""for (;;);{"items":[]}"""),
    )

    @Test
    fun somethingThatIsNotAnObjectIsNull() {
        assertNull(InstagramJson.parseObject("for (;;);"))
        assertNull(InstagramJson.parseObject("<html>login</html>"))
    }
}
