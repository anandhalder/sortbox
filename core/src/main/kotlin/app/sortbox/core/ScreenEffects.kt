package app.sortbox.core

/** Full-screen celebrations played over a chat. */
enum class ScreenEffect(val label: String) {
    CONFETTI("Confetti"),
    BALLOONS("Balloons"),
    HEARTS("Hearts"),
    FIREWORKS("Fireworks"),
}

/**
 * Picks an effect for a text, like Google Messages' screen effects: "Happy birthday" sends up
 * balloons, "Congrats" throws confetti. Runs on the phone; nothing is added to the SMS itself.
 */
object ScreenEffects {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    /** Most specific first; the first match wins. */
    private val rules: List<Pair<Regex, ScreenEffect>> = listOf(
        rx("""\b(happy (?:birthday|bday|b'day)|hbd|many happy returns|janamdin mubarak)\b""") to ScreenEffect.BALLOONS,
        rx("""\b(happy new year|happy diwali|shubh deepavali|happy deepavali|fireworks)\b""") to ScreenEffect.FIREWORKS,
        rx("""(\b(love you|luv u|luv you|love u|miss you|miss u)\b|❤️|😍|🥰|😘)""") to ScreenEffect.HEARTS,
        rx("""\b(congrat(?:s|ulations)?|well done|you did it|got the job|i passed|promoted|cheers)\b""") to ScreenEffect.CONFETTI,
        rx("""\b(happy (?:holi|eid|christmas|anniversary|navratri|pongal|onam|lohri|raksha bandhan)|merry christmas|eid mubarak)\b""") to ScreenEffect.CONFETTI,
    )

    /** The effect for [text], or null when it is an ordinary text. Long texts never trigger one. */
    fun forText(text: String): ScreenEffect? {
        if (text.length > 300) return null
        return rules.firstOrNull { (pattern, _) -> pattern.containsMatchIn(text) }?.second
    }
}
