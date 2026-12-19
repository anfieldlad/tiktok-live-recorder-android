package com.stillhere.app.local

import com.stillhere.app.domain.UrlRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.SecureRandom

/** yt-dlp, with the server's arguments. */
class YtDlpEngine(private val ytDlp: YtDlp) : MediaEngine {
    override suspend fun fetchInto(routed: UrlRouter.Routed, outDir: File, session: Session?) {
        ytDlp.run(routed.url, YtDlpArgs.build(routed.platform, outDir, session?.cookieFile))
    }
}

/** tikwm, for whatever the native TikTok reader could not read. */
class TikwmEngine(
    private val client: OkHttpClient,
    private val downloader: RemoteDownloader,
) : MediaEngine {

    override suspend fun fetchInto(routed: UrlRouter.Routed, outDir: File, session: Session?) =
        withContext(Dispatchers.IO) {
            val url = API.toHttpUrl().newBuilder().addQueryParameter("url", routed.url).build()
            val body = get(Request.Builder().url(url).header("User-Agent", RemoteDownloader.USER_AGENT).build())
            val media = TikwmParser.parse(body)
            if (media.isEmpty()) throw EngineFailure("This post is unavailable")
            media.forEach { engineCall { downloader.download(it, outDir, "https://www.tiktok.com/") } }
        }

    private fun get(request: Request): String = engineCall {
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw EngineFailure("tikwm answered HTTP ${response.code}")
            response.body?.string().orEmpty()
        }
    }

    private companion object {
        const val API = "https://www.tikwm.com/api/"
    }
}

/**
 * GETs on Instagram's web API as the signed-in user.
 *
 * A hand-set Cookie header survives a cross-host redirect under OkHttp's default
 * follower, and an expired session usually shows up as a 302 to the login page —
 * which would otherwise carry the sessionid to whatever host it redirects to.
 * Redirects are refused outright and treated the same as an expired session.
 */
class InstagramApi(client: OkHttpClient, private val apiBase: String = "https://www.instagram.com") {

    private val noRedirectClient = client.newBuilder().followRedirects(false).followSslRedirects(false).build()

    /** The body of `apiBase + path`. Throws [EngineFailure] for anything but a 2xx. */
    fun get(path: String, session: Session): String = call(
        Request.Builder().url(apiBase + path)
            .header("Cookie", "sessionid=${session.sessionId}")
            .header("X-IG-App-ID", WEB_APP_ID)
            .header("X-ASBD-ID", ASBD_ID)
            .header("X-IG-WWW-Claim", "0")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("User-Agent", RemoteDownloader.USER_AGENT)
            .header("Referer", "https://www.instagram.com/")
            .build(),
    )

    /** The HTML page at `apiBase + path`, as a signed-in browser would load it. */
    fun page(path: String, session: Session): String = call(
        Request.Builder().url(apiBase + path)
            .header("Cookie", "sessionid=${session.sessionId}")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Sec-Fetch-Dest", "document")
            .header("Sec-Fetch-Mode", "navigate")
            .header("Sec-Fetch-Site", "none")
            .header("User-Agent", RemoteDownloader.USER_AGENT)
            .build(),
    )

    /**
     * A persisted GraphQL query, as Instagram's own web client posts it. The CSRF
     * token only has to match its cookie, so a fresh one is made per call.
     */
    fun graphql(
        docId: String,
        name: String,
        variables: String,
        tokens: InstagramProfilePage,
        referer: String,
        session: Session,
    ): String {
        val csrf = csrfToken()
        val form = FormBody.Builder()
            .add("lsd", tokens.lsd)
            .apply { tokens.dtsg?.let { add("fb_dtsg", it) } }
            .add("fb_api_caller_class", "RelayModern")
            .add("fb_api_req_friendly_name", name)
            .add("server_timestamps", "true")
            .add("variables", variables)
            .add("doc_id", docId)
            .build()
        return call(
            Request.Builder().url("$apiBase/graphql/query").post(form)
                .header("Cookie", "sessionid=${session.sessionId}; csrftoken=$csrf")
                .header("X-CSRFToken", csrf)
                .header("X-FB-LSD", tokens.lsd)
                .header("X-FB-Friendly-Name", name)
                .header("X-IG-App-ID", WEB_APP_ID)
                .header("X-ASBD-ID", ASBD_ID)
                .header("User-Agent", RemoteDownloader.USER_AGENT)
                .header("Origin", "https://www.instagram.com")
                .header("Referer", "https://www.instagram.com$referer")
                .build(),
        )
    }

    private fun call(request: Request): String = engineCall {
        noRedirectClient.newCall(request).execute().use { response ->
            when {
                response.code == 401 || response.code == 403 || response.code in 300..399 ->
                    throw EngineFailure(EXPIRED)
                response.code == 404 -> throw EngineFailure("ERROR: HTTP Error 404: Not Found")
                !response.isSuccessful -> throw EngineFailure("Instagram answered HTTP ${response.code}")
                else -> response.body?.string().orEmpty()
            }
        }
    }

    private fun csrfToken(): String {
        val bytes = ByteArray(16).also { random.nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val EXPIRED = "Your Instagram sign-in has expired. Sign in again."
        const val ASBD_ID = "359341"
        val random = SecureRandom()

        // Instagram's own web client id; the API refuses requests without one.
        const val WEB_APP_ID = "936619743392459"
    }
}

/** Instagram's media API, for photo posts and carousels. Needs a session. */
class InstagramEngine(
    client: OkHttpClient,
    private val downloader: RemoteDownloader,
    apiBase: String = "https://www.instagram.com",
) : MediaEngine {

    private val api = InstagramApi(client, apiBase)

    override suspend fun fetchInto(routed: UrlRouter.Routed, outDir: File, session: Session?) =
        withContext(Dispatchers.IO) {
            if (session == null) throw EngineFailure("Sign in to Instagram to save photo posts.")
            val shortcode = InstagramShortcode.fromUrl(routed.url)
                ?: throw EngineFailure("ERROR: Unsupported URL: ${routed.url}")
            val body = api.get("/api/v1/media/${InstagramShortcode.toMediaId(shortcode)}/info/", session)
            val media = InstagramMediaParser.parse(body, shortcode)
            if (media.isEmpty()) throw EngineFailure("Instagram returned nothing to save for this post.")
            media.forEach { engineCall { downloader.download(it, outDir, "https://www.instagram.com/") } }
        }
}

/**
 * Instagram stories and highlights. Needs a session.
 *
 * yt-dlp reads the owner's id out of the story page, and Instagram only serves
 * that page in full to a browser it can't tell apart from Chrome — which yt-dlp
 * on Android can't impersonate. So it reports a login wall even when signed in.
 *
 * A link that names a story is one call: a story's id is a media id, and the
 * media API answers for it as for a post.
 *
 * A profile's stories (`/stories/USER/`) take two, the way gallery-dl reads them:
 * the profile page for the account id and the GraphQL tokens (web_profile_info
 * answers 429 on first use, topsearch is gone, the REST feed/reels_media answers
 * 500), then the web client's own stories query for the whole tray.
 *
 * A highlight without a named story still has no way in, so it asks for one.
 */
class InstagramStoryEngine(
    client: OkHttpClient,
    private val downloader: RemoteDownloader,
    apiBase: String = "https://www.instagram.com",
) : MediaEngine {

    private val api = InstagramApi(client, apiBase)

    override suspend fun fetchInto(routed: UrlRouter.Routed, outDir: File, session: Session?) =
        withContext(Dispatchers.IO) {
            if (session == null) throw EngineFailure("Sign in to Instagram to save stories.")
            val link = InstagramStoryLink.fromUrl(routed.url) ?: throw EngineFailure(NEEDS_ONE_STORY)
            val media = when {
                link.storyId != null -> named(link.storyId, session)
                link.username != null -> tray(link.username, session)
                else -> throw EngineFailure(NEEDS_ONE_STORY)
            }
            media.forEach { engineCall { downloader.download(it, outDir, "https://www.instagram.com/") } }
        }

    private fun named(storyId: String, session: Session): List<RemoteMedia> {
        val body = try {
            api.get("/api/v1/media/$storyId/info/", session)
        } catch (e: EngineFailure) {
            if ("HTTP Error 404" in e.raw) throw EngineFailure(GONE)
            throw e
        }
        return InstagramStoryParser.media(body, storyId).ifEmpty { throw EngineFailure(GONE) }
    }

    private fun tray(username: String, session: Session): List<RemoteMedia> {
        val html = try {
            api.page("/$username/", session)
        } catch (e: EngineFailure) {
            if ("HTTP Error 404" in e.raw) throw EngineFailure(NO_SUCH_ACCOUNT)
            throw e
        }
        val page = InstagramProfilePage.parse(html) ?: throw EngineFailure(NO_SUCH_ACCOUNT)
        val variables = """{"initial_reel_id":"${page.userId}","reel_ids":["${page.userId}"],"first":3,"last":2}"""
        val body = api.graphql(TRAY_DOC_ID, TRAY_QUERY, variables, page, "/stories/$username/", session)
        val media = InstagramStoryParser.tray(body, page.userId) ?: throw EngineFailure(TRAY_REFUSED)
        return media.ifEmpty { throw EngineFailure(NO_STORIES) }
    }

    companion object {
        const val NEEDS_ONE_STORY =
            "Open the story itself and share that link — Still Here Local can't list a highlight's stories."
        const val NO_STORIES = "This account has no story to save right now."
        private const val GONE = "This story is no longer available."
        const val TRAY_REFUSED = "Instagram did not return this account's stories."
        private const val NO_SUCH_ACCOUNT = "Couldn't find that Instagram account."

        // The web client's stories query, as gallery-dl 1.32.22 names it. Instagram
        // rotates these ids now and then; gallery-dl's QUERIES table tracks them.
        const val TRAY_QUERY = "PolarisStoriesV3ReelPageGalleryQuery"
        const val TRAY_DOC_ID = "29306733562261201"
    }
}
