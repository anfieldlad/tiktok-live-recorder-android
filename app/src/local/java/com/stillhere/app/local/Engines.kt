package com.stillhere.app.local

import com.stillhere.app.domain.UrlRouter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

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
    fun get(path: String, session: Session): String {
        val request = Request.Builder()
            .url(apiBase + path)
            .header("Cookie", "sessionid=${session.sessionId}")
            .header("X-IG-App-ID", WEB_APP_ID)
            .header("X-ASBD-ID", "359341")
            .header("X-IG-WWW-Claim", "0")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("User-Agent", RemoteDownloader.USER_AGENT)
            .header("Referer", "https://www.instagram.com/")
            .build()
        return engineCall {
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
    }

    private companion object {
        const val EXPIRED = "Your Instagram sign-in has expired. Sign in again."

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
 * Instagram stories and highlights, one at a time. Needs a session.
 *
 * yt-dlp reads the owner's id out of the story page, and Instagram only serves
 * that page in full to a browser it can't tell apart from Chrome — which yt-dlp
 * on Android can't impersonate. So it reports a login wall even when signed in.
 *
 * A story's id is a media id, and the media API answers for it as for a post.
 * Every way to list a whole tray without one is closed to a plain client:
 * web_profile_info answers 429 on first use, topsearch is gone, and
 * feed/reels_media answers 500. So a link has to name its story.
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
            val storyId = InstagramStoryLink.fromUrl(routed.url)?.storyId ?: throw EngineFailure(NEEDS_ONE_STORY)
            val body = try {
                api.get("/api/v1/media/$storyId/info/", session)
            } catch (e: EngineFailure) {
                if ("HTTP Error 404" in e.raw) throw EngineFailure(GONE)
                throw e
            }
            val media = InstagramStoryParser.media(body, storyId)
            if (media.isEmpty()) throw EngineFailure(GONE)
            media.forEach { engineCall { downloader.download(it, outDir, "https://www.instagram.com/") } }
        }

    companion object {
        const val NEEDS_ONE_STORY =
            "Open the story itself and share that link — Still Here Local saves stories one at a time."
        private const val GONE = "This story is no longer available."
    }
}
