package com.stillhere.app.local

import org.junit.Assert.assertEquals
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
}
