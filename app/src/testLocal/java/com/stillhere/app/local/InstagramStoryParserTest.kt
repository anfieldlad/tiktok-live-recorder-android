package com.stillhere.app.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstagramStoryParserTest {

    private fun image(url: String, w: Int) = """{"url":"$url","width":$w,"height":${w * 16 / 9}}"""

    @Test
    fun aPhotoStoryIsItsLargestImage() = assertEquals(
        listOf(RemoteMedia("big.jpg", "111", ".jpg")),
        InstagramStoryParser.media(
            """{"items":[{"pk":"111","product_type":"story","image_versions2":{"candidates":[${image("small.jpg", 320)},${image("big.jpg", 1080)}]}}],"status":"ok"}""",
            "111",
        ),
    )

    @Test
    fun aVideoStoryIsTheVideoNotItsCover() = assertEquals(
        listOf(RemoteMedia("clip.mp4", "222", ".mp4")),
        InstagramStoryParser.media(
            """{"items":[{"pk":222,"image_versions2":{"candidates":[${image("cover.jpg", 1080)}]},""" +
                """"video_versions":[{"url":"clip.mp4","width":720,"height":1280}]}]}""",
            "222",
        ),
    )

    @Test
    fun noItemsIsNothing() =
        assertEquals(emptyList<RemoteMedia>(), InstagramStoryParser.media("""{"items":[],"status":"ok"}""", "1"))

    @Test
    fun aGuardedStoryAnswerParsesLikeAnUnguardedOne() = assertEquals(
        listOf(RemoteMedia("big.jpg", "111", ".jpg")),
        InstagramStoryParser.media(
            """for (;;);{"items":[{"pk":"111","image_versions2":{"candidates":[${image("big.jpg", 1080)}]}}]}""",
            "111",
        ),
    )

    private fun trayBody(reelId: String, items: String) =
        """{"data":{"xdt_api__v1__feed__reels_media__connection":{"edges":[""" +
            """{"node":{"id":"$reelId","items":[$items]}}],"page_info":{"has_next_page":false}}}}"""

    private val twoStories =
        """{"pk":"301","id":"301_42","image_versions2":{"candidates":[${image("one.jpg", 1080)}]}},""" +
            """{"pk":"302","id":"302_42","image_versions2":{"candidates":[${image("cover.jpg", 1080)}]},""" +
            """"video_versions":[{"url":"two.mp4","width":720,"height":1280}]}"""

    @Test
    fun aTrayIsEveryStoryNamedAfterItsOwnId() = assertEquals(
        listOf(RemoteMedia("one.jpg", "301", ".jpg"), RemoteMedia("two.mp4", "302", ".mp4")),
        InstagramStoryParser.tray(trayBody("42", twoStories), "42"),
    )

    @Test
    fun aGuardedTrayParsesLikeAnUnguardedOne() = assertEquals(
        InstagramStoryParser.tray(trayBody("42", twoStories), "42"),
        InstagramStoryParser.tray("for (;;);" + trayBody("42", twoStories), "42"),
    )

    @Test
    fun anotherAccountsTrayIsNotThisOnes() =
        assertEquals(emptyList<RemoteMedia>(), InstagramStoryParser.tray(trayBody("7", twoStories), "42"))

    @Test
    fun anErrorAnswerIsNoTrayAtAll() = assertNull(
        InstagramStoryParser.tray("""for (;;);{"errors":[{"message":"execution error"}],"data":null}""", "42"),
    )
}
