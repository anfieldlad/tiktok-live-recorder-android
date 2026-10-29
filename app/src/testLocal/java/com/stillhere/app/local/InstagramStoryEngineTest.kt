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
    fun aLinkThatNamesNoStoryAsksForOneWithoutCallingInstagram() {
        val e = assertThrows(EngineFailure::class.java) { fetch("https://www.instagram.com/stories/someone/") }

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
