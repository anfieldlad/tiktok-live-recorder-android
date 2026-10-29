package com.stillhere.app.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstagramStoryParserTest {

    private fun image(url: String, w: Int) = """{"url":"$url","width":$w,"height":${w * 16 / 9}}"""

    private val photo =
        """{"pk":"111","id":"111_42","image_versions2":{"candidates":[${image("small.jpg", 320)},${image("big.jpg", 1080)}]}}"""
    private val video =
        """{"pk":222,"id":"222_42","image_versions2":{"candidates":[${image("cover.jpg", 1080)}]},""" +
            """"video_versions":[{"url":"clip.mp4","width":720,"height":1280}]}"""

    @Test
    fun readsTheUserIdFromTheProfileAnswer() =
        assertEquals("42", InstagramStoryParser.userId("""{"data":{"user":{"id":"42","username":"someone"}},"status":"ok"}"""))

    @Test
    fun noUserIsNull() = assertNull(InstagramStoryParser.userId("""{"data":{"user":null}}"""))

    @Test
    fun searchFindsTheUserByExactName() = assertEquals(
        "42",
        InstagramStoryParser.userIdFromSearch(
            """{"users":[{"user":{"pk":"7","username":"someone_else"}},{"user":{"pk":"42","username":"SomeOne"}}]}""",
            "someone",
        ),
    )

    @Test
    fun searchWithoutTheUserIsNull() =
        assertNull(InstagramStoryParser.userIdFromSearch("""{"users":[{"user":{"pk":"7","username":"other"}}]}""", "someone"))

    @Test
    fun theMediaApiAnswerIsOneStory() = assertEquals(
        listOf(RemoteMedia("clip.mp4", "222", ".mp4")),
        InstagramStoryParser.media("""{"items":[$video]}""", "222"),
    )

    @Test
    fun everyStoryInTheReelWithTheBestFileOfEach() = assertEquals(
        listOf(RemoteMedia("big.jpg", "111", ".jpg"), RemoteMedia("clip.mp4", "222", ".mp4")),
        InstagramStoryParser.parse("""{"reels":{"42":{"id":"42","items":[$photo,$video]}}}""", "42", null),
    )

    @Test
    fun aNamedStoryIsTheOnlyOneSaved() = assertEquals(
        listOf(RemoteMedia("clip.mp4", "222", ".mp4")),
        InstagramStoryParser.parse("""{"reels":{"42":{"items":[$photo,$video]}}}""", "42", "222"),
    )

    @Test
    fun theOlderListShapeIsReadToo() = assertEquals(
        listOf(RemoteMedia("big.jpg", "111", ".jpg")),
        InstagramStoryParser.parse("""{"reels_media":[{"id":"highlight:9","items":[$photo]}]}""", "highlight:9", null),
    )

    @Test
    fun aStoryThatIsGoneLeavesNothing() = assertEquals(
        emptyList<RemoteMedia>(),
        InstagramStoryParser.parse("""{"reels":{"42":{"items":[$photo]}}}""", "42", "999"),
    )
}
