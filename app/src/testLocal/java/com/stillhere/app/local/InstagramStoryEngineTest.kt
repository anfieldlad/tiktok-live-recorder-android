package com.stillhere.app.local

import com.stillhere.app.domain.UrlRouter
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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

    private fun routed(url: String) = UrlRouter.route(url)!!

    private fun fetch(url: String, session: Session? = session()) =
        runBlocking { engine().fetchInto(routed(url), temp.newFolder(), session) }

    private fun item(pk: String) =
        """{"pk":"$pk","image_versions2":{"candidates":[{"url":"${server.url("/media/$pk")}","width":1080,"height":1920}]}}"""

    private fun mediaInfo(vararg pks: String) =
        MockResponse().setBody(pks.joinToString(",", """{"items":[""", "]}") { item(it) })

    private fun search() = MockResponse().setBody("""{"users":[{"position":0,"user":{"pk":"42","username":"someone"}}]}""")

    private fun reel(vararg pks: String) =
        MockResponse().setBody(pks.joinToString(",", """{"reels":{"42":{"items":[""", "]}}}") { item(it) })

    private fun jpeg() = MockResponse().setHeader("Content-Type", "image/jpeg").setBody("jpeg")

    @Test
    fun aStoryLinkWithAnIdAsksForThatStoryAlone() {
        server.enqueue(mediaInfo("222"))
        server.enqueue(jpeg())
        val out = temp.newFolder("out")

        runBlocking { engine().fetchInto(routed("https://www.instagram.com/stories/someone/222?utm_source=x"), out, session()) }

        assertEquals(listOf("222.jpg"), out.list()!!.sorted())
        val info = server.takeRequest()
        assertEquals("/api/v1/media/222/info/", info.path)
        assertEquals("sessionid=the-session-id", info.getHeader("Cookie"))
        assertEquals("936619743392459", info.getHeader("X-IG-App-ID"))
        assertEquals("/media/222", server.takeRequest().path)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun whenTheMediaApiWontSayTheReelIsRead() {
        server.enqueue(MockResponse().setResponseCode(400))
        server.enqueue(search())
        server.enqueue(reel("111", "222"))
        server.enqueue(jpeg())
        val out = temp.newFolder("out")

        runBlocking { engine().fetchInto(routed("https://www.instagram.com/stories/someone/222"), out, session()) }

        assertEquals(listOf("222.jpg"), out.list()!!.sorted())
        server.takeRequest()
        assertEquals("/web/search/topsearch/?query=someone", server.takeRequest().path)
        assertEquals("/api/v1/feed/reels_media/?reel_ids=42", server.takeRequest().path)
    }

    @Test
    fun aRateLimitIsNotAnsweredWithMoreRequests() {
        server.enqueue(MockResponse().setResponseCode(429))

        val e = assertThrows(EngineFailure::class.java) { fetch("https://www.instagram.com/stories/someone/222") }

        assertEquals("Instagram answered HTTP 429", e.raw)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun withoutAnIdEveryStoryUpIsSaved() {
        server.enqueue(search())
        server.enqueue(reel("111", "222"))
        repeat(2) { server.enqueue(jpeg()) }
        val out = temp.newFolder("out")

        runBlocking { engine().fetchInto(routed("https://www.instagram.com/stories/someone/"), out, session()) }

        assertEquals(listOf("111.jpg", "222.jpg"), out.list()!!.sorted())
    }

    @Test
    fun whenSearchDoesNotListTheUserTheProfileIsAsked() {
        server.enqueue(MockResponse().setBody("""{"users":[]}"""))
        server.enqueue(MockResponse().setBody("""{"data":{"user":{"id":"42"}}}"""))
        server.enqueue(reel("111"))
        server.enqueue(jpeg())

        fetch("https://www.instagram.com/stories/someone/")

        server.takeRequest()
        assertEquals("/api/v1/users/web_profile_info/?username=someone", server.takeRequest().path)
        assertEquals("/api/v1/feed/reels_media/?reel_ids=42", server.takeRequest().path)
    }

    @Test
    fun aHighlightNeedsNoLookup() {
        server.enqueue(MockResponse().setBody("""{"reels":{"highlight:9":{"items":[]}}}"""))

        assertThrows(EngineFailure::class.java) { fetch("https://www.instagram.com/stories/highlights/9/") }

        assertEquals("/api/v1/feed/reels_media/?reel_ids=highlight%3A9", server.takeRequest().path)
    }

    @Test
    fun aStoryThatIsGoneSaysSo() {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(search())
        server.enqueue(reel("111"))

        val e = assertThrows(EngineFailure::class.java) { fetch("https://www.instagram.com/stories/someone/999") }

        assertEquals("This story is no longer available.", e.raw)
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
