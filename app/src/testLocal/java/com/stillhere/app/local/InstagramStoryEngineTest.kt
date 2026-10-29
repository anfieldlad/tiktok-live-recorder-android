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

    private fun profile() = MockResponse().setBody("""{"data":{"user":{"id":"42"}}}""")

    private fun reel(vararg pks: String) = MockResponse().setBody(
        pks.joinToString(",", """{"reels":{"42":{"items":[""", "]}}}") { pk ->
            """{"pk":"$pk","image_versions2":{"candidates":[{"url":"${server.url("/media/$pk")}","width":1080,"height":1920}]}}"""
        },
    )

    private fun jpeg() = MockResponse().setHeader("Content-Type", "image/jpeg").setBody("jpeg")

    @Test
    fun aStoryLinkWithAnIdSavesOnlyThatStory() {
        server.enqueue(profile())
        server.enqueue(reel("111", "222"))
        server.enqueue(jpeg())
        val out = temp.newFolder("out")

        runBlocking { engine().fetchInto(routed("https://www.instagram.com/stories/someone/222?utm_source=x"), out, session()) }

        assertEquals(listOf("222.jpg"), out.list()!!.sorted())
        val lookup = server.takeRequest()
        assertEquals("/api/v1/users/web_profile_info/?username=someone", lookup.path)
        assertEquals("sessionid=the-session-id", lookup.getHeader("Cookie"))
        assertEquals("936619743392459", lookup.getHeader("X-IG-App-ID"))
        assertEquals("/api/v1/feed/reels_media/?reel_ids=42", server.takeRequest().path)
        assertEquals("/media/222", server.takeRequest().path)
    }

    @Test
    fun withoutAnIdEveryStoryUpIsSaved() {
        server.enqueue(profile())
        server.enqueue(reel("111", "222"))
        repeat(2) { server.enqueue(jpeg()) }
        val out = temp.newFolder("out")

        runBlocking { engine().fetchInto(routed("https://www.instagram.com/stories/someone/"), out, session()) }

        assertEquals(listOf("111.jpg", "222.jpg"), out.list()!!.sorted())
    }

    @Test
    fun aHighlightSkipsTheProfileLookup() {
        server.enqueue(MockResponse().setBody("""{"reels":{"highlight:9":{"items":[]}}}"""))

        assertThrows(EngineFailure::class.java) {
            runBlocking {
                engine().fetchInto(routed("https://www.instagram.com/stories/highlights/9/"), temp.newFolder("out"), session())
            }
        }

        assertEquals("/api/v1/feed/reels_media/?reel_ids=highlight%3A9", server.takeRequest().path)
    }

    @Test
    fun aStoryThatIsGoneSaysSo() {
        server.enqueue(profile())
        server.enqueue(reel("111"))

        val e = assertThrows(EngineFailure::class.java) {
            runBlocking {
                engine().fetchInto(routed("https://www.instagram.com/stories/someone/999"), temp.newFolder("out"), session())
            }
        }

        assertEquals("This story is no longer available.", e.raw)
    }

    @Test
    fun aRedirectIsAnExpiredSessionAndNeverFollowed() {
        server.enqueue(
            MockResponse().setResponseCode(302).setHeader("Location", "https://login.example.com/accounts/login/"),
        )

        val e = assertThrows(EngineFailure::class.java) {
            runBlocking {
                engine().fetchInto(routed("https://www.instagram.com/stories/someone/1"), temp.newFolder("out"), session())
            }
        }

        assertEquals("Your Instagram sign-in has expired. Sign in again.", e.raw)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun withoutASessionItAsksForOne() {
        val e = assertThrows(EngineFailure::class.java) {
            runBlocking {
                engine().fetchInto(routed("https://www.instagram.com/stories/someone/1"), temp.newFolder("out"), null)
            }
        }

        assertEquals("Sign in to Instagram to save stories.", e.raw)
        assertEquals(0, server.requestCount)
    }
}
