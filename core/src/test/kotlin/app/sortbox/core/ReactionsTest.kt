package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReactionsTest {
    @Test
    fun readsReactionTexts() {
        assertEquals(Reaction("❤️", "See you at 8"), Reactions.parse("Loved “See you at 8”"))
        assertEquals(Reaction("👍", "ok done"), Reactions.parse("Liked \"ok done\""))
        assertEquals(Reaction("😂", "lol"), Reactions.parse("Laughed at “lol”"))
        assertEquals(Reaction("‼️", "Call me"), Reactions.parse("Emphasized “Call me”"))
        assertEquals(Reaction("🥰", "Dinner?"), Reactions.parse("Reacted 🥰 to “Dinner?”"))
        assertEquals(Reaction("❤️", "See you", removed = true), Reactions.parse("Removed a heart from “See you”"))
        assertNull(Reactions.parse("I loved the movie"))
        assertNull(Reactions.parse("Liked it a lot"))
    }

    @Test
    fun roundTripsOurOwnReactions() {
        val text = Reactions.compose("😂", "That was the funniest thing I've heard all week, honestly can't stop laughing")
        val reaction = Reactions.parse(text)!!
        assertEquals("😂", reaction.emoji)
        assertTrue(Reactions.matches(reaction.quoted, "That was the funniest thing I've heard all week, honestly can't stop laughing"))
        assertFalse(Reactions.matches(reaction.quoted, "Something else"))
    }

    @Test
    fun matchesMessagesWithLineBreaks() {
        val body = "Meet at 6\nnear the  main gate\n\nbring the tickets please, both of them"
        val reaction = Reactions.parse(Reactions.compose("👍", body))!!
        assertTrue(Reactions.matches(reaction.quoted, body))
    }

    @Test
    fun quotesReplies() {
        val sent = Quotes.compose("Are you coming tonight?", "Yes, at 8")
        assertEquals("> Are you coming tonight?\nYes, at 8", sent)
        assertEquals("Are you coming tonight?" to "Yes, at 8", Quotes.split(sent))
        assertNull(Quotes.split("> just a quote"))
        assertNull(Quotes.split("Plain text"))
    }
}
