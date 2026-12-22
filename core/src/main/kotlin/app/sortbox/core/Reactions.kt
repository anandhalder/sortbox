package app.sortbox.core

/** A reaction sent as a text, the way phones without RCS send them: `Loved "See you at 8"`. */
data class Reaction(val emoji: String, val quoted: String, val removed: Boolean = false)

/**
 * Reads and writes reactions sent as plain texts, so a ❤️ on a bubble survives SMS. Understands
 * iPhone tapback texts ("Loved “…”"), Google Messages ("Reacted 😂 to “…”") and our own.
 */
object Reactions {
    val choices = listOf("❤️", "👍", "😂", "😮", "😢", "🙏")

    private val verbs = mapOf(
        "loved" to "❤️", "liked" to "👍", "disliked" to "👎", "laughed at" to "😂",
        "emphasized" to "‼️", "emphasised" to "‼️", "questioned" to "❓",
    )
    private const val QUOTE = "[\"“”„«»]"
    private val tapback = Regex("""^(loved|liked|disliked|laughed at|emphasi[sz]ed|questioned)\s+$QUOTE(.+?)$QUOTE\s*$""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val reacted = Regex("""^reacted\s+(\S+)\s+to\s+$QUOTE(.+?)$QUOTE\s*$""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val removedTapback = Regex("""^removed\s+(?:a\s+)?(heart|like|dislike|laugh|exclamation|question mark)\s+from\s+$QUOTE(.+?)$QUOTE\s*$""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val removedReaction = Regex("""^removed\s+(\S+)\s+from\s+$QUOTE(.+?)$QUOTE\s*$""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val removedNames = mapOf(
        "heart" to "❤️", "like" to "👍", "dislike" to "👎", "laugh" to "😂", "exclamation" to "‼️", "question mark" to "❓",
    )

    /** The reaction in [body], or null when it is an ordinary text. */
    fun parse(body: String): Reaction? {
        val text = body.trim()
        tapback.find(text)?.let { return Reaction(verbs.getValue(it.groupValues[1].lowercase()), it.groupValues[2]) }
        reacted.find(text)?.let { return Reaction(it.groupValues[1], it.groupValues[2]) }
        removedTapback.find(text)?.let { return Reaction(removedNames.getValue(it.groupValues[1].lowercase()), it.groupValues[2], removed = true) }
        removedReaction.find(text)?.let { return Reaction(it.groupValues[1], it.groupValues[2], removed = true) }
        return null
    }

    /** The text to send for [emoji] on a message reading [target]. */
    fun compose(emoji: String, target: String): String = "Reacted $emoji to “${snippet(target)}”"

    /** True when a reaction quoting [quoted] is about a message reading [body]. */
    fun matches(quoted: String, body: String): Boolean {
        val q = quoted.trim().removeSuffix("…").removeSuffix("...").trim()
        // The quote is a one-line snippet, so line breaks and runs of spaces in the body count as one space.
        val b = body.trim().replace(Regex("""\s+"""), " ")
        return q.isNotEmpty() && (b == q || b.startsWith(q))
    }

    internal fun snippet(text: String): String {
        val one = text.trim().replace(Regex("""\s+"""), " ")
        return if (one.length <= 60) one else one.take(57).trimEnd() + "…"
    }
}

/** Swipe-to-reply: a reply carries the text it answers as a first line starting with "> ". */
object Quotes {
    fun compose(quoted: String, reply: String): String = "> ${Reactions.snippet(quoted)}\n$reply"

    /** The quoted line and the reply, or null when [body] doesn't quote anything. */
    fun split(body: String): Pair<String, String>? {
        if (!body.startsWith("> ")) return null
        val end = body.indexOf('\n')
        if (end < 0) return null
        val rest = body.substring(end + 1)
        if (rest.isBlank()) return null
        return body.substring(2, end) to rest
    }
}
