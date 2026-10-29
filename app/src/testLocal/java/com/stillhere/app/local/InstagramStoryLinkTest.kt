package com.stillhere.app.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstagramStoryLinkTest {

    @Test
    fun aSharedStoryLinkNamesTheOwnerAndTheStory() = assertEquals(
        InstagramStoryLink("ramadhaniabakrie", null, "4018382379445142926"),
        InstagramStoryLink.fromUrl(
            "https://www.instagram.com/stories/ramadhaniabakrie/4018382379445142926?utm_source=ig_story_item_share&obrf=x",
        ),
    )

    @Test
    fun withoutAnIdItMeansEveryStoryUp() = assertEquals(
        InstagramStoryLink("some.one_1", null, null),
        InstagramStoryLink.fromUrl("https://instagram.com/stories/some.one_1/"),
    )

    @Test
    fun aHighlightIsItsOwnReel() {
        val link = InstagramStoryLink.fromUrl("https://www.instagram.com/stories/highlights/17912345678901234/")!!
        assertEquals(InstagramStoryLink(null, "17912345678901234", null), link)
        assertEquals("highlight:17912345678901234", link.reelId(userId = null))
    }

    @Test
    fun aStoryReelIsTheOwnersUserId() =
        assertEquals("42", InstagramStoryLink("someone", null, null).reelId(userId = "42"))

    @Test
    fun aPostIsNotAStory() = assertNull(InstagramStoryLink.fromUrl("https://www.instagram.com/p/Cabc123/"))
}
