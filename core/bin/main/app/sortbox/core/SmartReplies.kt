package app.sortbox.core

/** Suggests short replies to a text from a person, all worked out on the phone. */
object SmartReplies {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private val rules: List<Pair<Regex, List<String>>> = listOf(
        rx("""\b(thank you|thanks|thx|thnx|ty)\b""") to listOf("You're welcome!", "Anytime 😊", "No problem"),
        rx("""\b(happy (?:birthday|bday|anniversary)|hbd)\b""") to listOf("Thank you so much! 🙏", "Thanks a lot!", "❤️"),
        rx("""\b(congrat(?:s|ulations)?)\b""") to listOf("Thank you!", "Thanks a lot! 😊", "🙏"),
        rx("""\b(call me|give me a call|can you call|call back|ring me)\b""") to listOf("Calling you now", "Will call you shortly", "Can't talk now, text me?"),
        rx("""\b(where are you|where r u|wru|reached\??|reached home)\b""") to listOf("On my way", "Almost there", "Reached 👍"),
        rx("""\b(are you free|r u free|free (?:today|tonight|tomorrow|now)|can we meet|shall we meet|let'?s meet)\b""") to listOf("Yes, I'm free", "Sorry, busy today", "What time?"),
        rx("""\b(what time|when)\b.*\?""") to listOf("In 10 minutes", "Later today", "Will let you know"),
        rx("""\b(how are you|how r u|how're you|kaise ho|kya haal)\b""") to listOf("I'm good, you?", "All good! 😊", "Doing well, thanks"),
        rx("""\b(good morning|gm)\b""") to listOf("Good morning! ☀️", "Morning!", "Have a great day"),
        rx("""\b(good night|gn)\b""") to listOf("Good night! 🌙", "Sweet dreams", "Night!"),
        rx("""\b(sorry|my bad)\b""") to listOf("No worries", "It's okay", "All good"),
        rx("""\b(ok|okay|done|sure|cool|noted)\b\W*$""") to listOf("👍", "Great", "Thanks!"),
        rx("""^(hi|hello|hey|hii+|namaste)\b""") to listOf("Hi!", "Hey, what's up?", "Hello 👋"),
        rx("""\?\s*$""") to listOf("Yes", "No", "Will let you know"),
    )

    /** Up to three replies for [body], or none for business texts and codes. */
    fun suggest(address: String, body: String): List<String> {
        if (!SenderId.parse(address).isPhoneNumber) return emptyList()
        if (OtpExtractor.extract(body) != null) return emptyList()
        val text = body.trim()
        if (text.isEmpty() || text.length > 300) return emptyList()
        return rules.firstOrNull { (pattern, _) -> pattern.containsMatchIn(text) }?.second.orEmpty()
    }
}
