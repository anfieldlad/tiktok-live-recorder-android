package com.stillhere.app.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstagramStoryLinkTest {

    @Test
    fun aSharedStoryLinkNamesItsStory() = assertEquals(
        InstagramStoryLink("4018382379445142926"),
        InstagramStoryLink.fromUrl(
            "https://www.instagram.com/stories/ramadhaniabakrie/4018382379445142926?utm_source=ig_story_item_share&obrf=x",
        ),
    )

    @Test
    fun aProfilesStoriesNameNone() =
        assertEquals(InstagramStoryLink(null), InstagramStoryLink.fromUrl("https://instagram.com/stories/some.one_1/"))

    @Test
    fun aSharedHighlightNamesItsStoryInTheQuery() = assertEquals(
        InstagramStoryLink("3512345678901234567"),
        InstagramStoryLink.fromUrl(
            "https://www.instagram.com/s/aGlnaGxpZ2h0OjE3OTEyMzQ1Njc4OTAxMjM0?story_media_id=3512345678901234567_42&igsh=x",
        ),
    )

    @Test
    fun aHighlightWithoutOneNamesNone() = assertEquals(
        InstagramStoryLink(null),
        InstagramStoryLink.fromUrl("https://www.instagram.com/stories/highlights/17912345678901234/"),
    )

    @Test
    fun aPostIsNotAStory() = assertNull(InstagramStoryLink.fromUrl("https://www.instagram.com/p/Cabc123/"))
}
