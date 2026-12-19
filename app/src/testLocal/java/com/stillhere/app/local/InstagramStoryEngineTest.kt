package com.stillhere.app.local

import com.stillhere.app.domain.UrlRouter
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InstagramStoryEngineTest {

    @get:Rule val temp = TemporaryFolder()
    private val server = MockWebServer()

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun engine() = InstagramStoryEngine(
        OkHttpClient(),
        RemoteDownloader(OkHttpClient(), guard = {}),
        apiBase = server.url("/").toString().trimEnd('/'),
    )

    private fun session() = Session("the-session-id", temp.newFile("cookies.txt"))

    private fun fetch(url: String, session: Session? = session()) =
        runBlocking { engine().fetchInto(UrlRouter.route(url)!!, temp.newFolder(), session) }

    private fun mediaInfo(pk: String) = MockResponse().setBody(
        """{"items":[{"pk":"$pk","image_versions2":{"candidates":[{"url":"${server.url("/media/$pk")}","width":1080,"height":1920}]}}]}""",
    )

    @Test
    fun aStoryLinkIsOneCallForTheStoryAndOneForItsFile() {
        server.enqueue(mediaInfo("222"))
        server.enqueue(MockResponse().setHeader("Content-Type", "image/jpeg").setBody("jpeg"))
        val out = temp.newFolder("out")

        runBlocking {
            engine().fetchInto(UrlRouter.route("https://www.instagram.com/stories/someone/222?utm_source=x")!!, out, session())
        }

        assertEquals(listOf("222.jpg"), out.list()!!.sorted())
        val info = server.takeRequest()
        assertEquals("/api/v1/media/222/info/", info.path)
        assertEquals("sessionid=the-session-id", info.getHeader("Cookie"))
        assertEquals("936619743392459", info.getHeader("X-IG-App-ID"))
        assertEquals("/media/222", server.takeRequest().path)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun aGuardedStoryAnswerStillSaves() {
        server.enqueue(MockResponse().setBody("for (;;);" + mediaInfo("222").getBody()!!.readUtf8()))
        server.enqueue(MockResponse().setHeader("Content-Type", "image/jpeg").setBody("jpeg"))
        val out = temp.newFolder("out")

        runBlocking { engine().fetchInto(UrlRouter.route("https://www.instagram.com/stories/someone/222")!!, out, session()) }

        assertEquals(listOf("222.jpg"), out.list()!!.sorted())
    }

    private fun profilePage(userId: String) = MockResponse().setBody(
        """<html><script>{"profile_id":"$userId"}</script><script>["LSD",[],{"token":"the-lsd"},1],""" +
            """["DTSGInitialData",[],{"token":"the-dtsg"},2]</script></html>""",
    )

    private fun tray(userId: String, vararg pks: String) = MockResponse().setBody(
        "for (;;);" +
            """{"data":{"xdt_api__v1__feed__reels_media__connection":{"edges":[{"node":{"id":"$userId","items":[""" +
            pks.joinToString(",") {
                """{"pk":"$it","image_versions2":{"candidates":[{"url":"${server.url("/media/$it")}","width":1080,"height":1920}]}}"""
            } + "]}}]}}}",
    )

    @Test
    fun aProfilesStoriesAreItsPageThenTheTrayQueryThenEachFile() {
        server.enqueue(profilePage("42"))
        server.enqueue(tray("42", "301", "302"))
        server.enqueue(MockResponse().setHeader("Content-Type", "image/jpeg").setBody("one"))
        server.enqueue(MockResponse().setHeader("Content-Type", "image/jpeg").setBody("two"))
        val out = temp.newFolder("out")

        runBlocking { engine().fetchInto(UrlRouter.route("https://www.instagram.com/stories/someone/")!!, out, session()) }

        assertEquals(listOf("301.jpg", "302.jpg"), out.list()!!.sorted())
        val page = server.takeRequest()
        assertEquals("/someone/", page.path)
        assertEquals("sessionid=the-session-id", page.getHeader("Cookie"))

        val query = server.takeRequest()
        assertEquals("POST", query.method)
        assertEquals("/graphql/query", query.path)
        assertEquals("the-lsd", query.getHeader("X-FB-LSD"))
        val csrf = query.getHeader("X-CSRFToken")!!
        assertEquals("sessionid=the-session-id; csrftoken=$csrf", query.getHeader("Cookie"))
        val form = query.body.readUtf8()
        assertTrue(form, "doc_id=${InstagramStoryEngine.TRAY_DOC_ID}" in form)
        assertTrue(form, "fb_dtsg=the-dtsg" in form)
        assertTrue(form, "lsd=the-lsd" in form)
        assertTrue(form, "%22reel_ids%22%3A%5B%2242%22%5D" in form)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun aProfileWithNoStoryUpSaysSo() {
        server.enqueue(profilePage("42"))
        server.enqueue(tray("42"))

        val e = assertThrows(EngineFailure::class.java) { fetch("https://www.instagram.com/stories/someone/") }

        assertEquals(InstagramStoryEngine.NO_STORIES, e.raw)
    }

    @Test
    fun aRefusedTrayQueryIsNotMistakenForAnEmptyTray() {
        server.enqueue(profilePage("42"))
        server.enqueue(MockResponse().setBody("""for (;;);{"errors":[{"message":"execution error"}]}"""))

        val e = assertThrows(EngineFailure::class.java) { fetch("https://www.instagram.com/stories/someone/") }

        assertEquals(InstagramStoryEngine.TRAY_REFUSED, e.raw)
    }

    @Test
    fun aMissingAccountStopsBeforeTheQuery() {
        server.enqueue(MockResponse().setResponseCode(404))

        val e = assertThrows(EngineFailure::class.java) { fetch("https://www.instagram.com/stories/nobody.here/") }

        assertEquals("Couldn't find that Instagram account.", e.raw)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aHighlightThatNamesNoStoryAsksForOneWithoutCallingInstagram() {
        val e = assertThrows(EngineFailure::class.java) {
            fetch("https://www.instagram.com/stories/highlights/17912345678901234/")
        }

        assertEquals(InstagramStoryEngine.NEEDS_ONE_STORY, e.raw)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aStoryThatIsGoneSaysSo() {
        server.enqueue(MockResponse().setResponseCode(404))

        val e = assertThrows(EngineFailure::class.java) { fetch("https://www.instagram.com/stories/someone/999") }

        assertEquals("This story is no longer available.", e.raw)
    }

    @Test
    fun aRateLimitIsReportedAsOne() {
        server.enqueue(MockResponse().setResponseCode(429))

        val e = assertThrows(EngineFailure::class.java) { fetch("https://www.instagram.com/stories/someone/222") }

        assertEquals("Instagram answered HTTP 429", e.raw)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aRedirectIsAnExpiredSessionAndNeverFollowed() {
        server.enqueue(
            MockResponse().setResponseCode(302).setHeader("Location", "https://login.example.com/accounts/login/"),
        )

        val e = assertThrows(EngineFailure::class.java) { fetch("https://www.instagram.com/stories/someone/1") }

        assertEquals("Your Instagram sign-in has expired. Sign in again.", e.raw)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun withoutASessionItAsksForOne() {
        val e = assertThrows(EngineFailure::class.java) { fetch("https://www.instagram.com/stories/someone/1", session = null) }

        assertEquals("Sign in to Instagram to save stories.", e.raw)
        assertEquals(0, server.requestCount)
    }
}
