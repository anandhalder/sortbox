package app.sortbox.core

/**
 * Suggests up to three short replies to a text from a person, like Google Messages does.
 * Everything is worked out on the phone from the words of the text: several rules can match
 * and their suggestions are blended, "A or B?" questions offer A and B, and any other text
 * from a person still gets a neutral set.
 */
object SmartReplies {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private const val MAX = 3

    /** Most specific first. The first match leads; later matches add one reply each. */
    private val rules: List<Pair<Regex, List<String>>> = listOf(
        rx("""\b(thank you|thanks|thx|thnx|ty|shukriya|dhanyavad)\b""") to listOf("You're welcome!", "Anytime 😊", "No problem"),
        rx("""\b(happy (?:birthday|bday|anniversary)|hbd)\b""") to listOf("Thank you so much! 🙏", "Thanks a lot!", "❤️"),
        rx("""\b(happy (?:diwali|holi|eid|new year|navratri|pongal|onam|christmas)|merry christmas|eid mubarak)\b""") to listOf("Same to you! 🎉", "Thank you, to you too!", "Wishing you the same 🙏"),
        rx("""\b(congrat(?:s|ulations)?|well done|great job)\b""") to listOf("Thank you!", "Thanks a lot! 😊", "🙏"),
        rx("""\b(love you|miss you|luv u)\b""") to listOf("Love you too ❤️", "Miss you too!", "❤️"),
        rx("""\b(call me|give me a call|can you call|call back|ring me|pick up)\b""") to listOf("Calling you now", "Will call you shortly", "Can't talk now, text me?"),
        rx("""\b(on my way|omw|leaving now|leaving soon|coming now|i'?m coming)\b""") to listOf("Okay, see you soon", "Drive safe!", "Take your time"),
        rx("""\b(running late|i'?m late|will be late|stuck in traffic|got stuck)\b""") to listOf("No problem", "Okay, take your time", "How long?"),
        rx("""\b(where are you|where r u|wru|reached\??|reached home|are you there yet)\b""") to listOf("On my way", "Almost there", "Reached 👍"),
        rx("""\bwhere\b.*\?""") to listOf("I'll send the location", "Let me check", "Not sure yet"),
        rx("""\b(are you free|r u free|free (?:today|tonight|tomorrow|now)|can we meet|shall we meet|let'?s meet|catch up)\b""") to listOf("Yes, I'm free", "Sorry, busy today", "What time?"),
        rx("""\b(dinner|lunch|breakfast|coffee|chai|tea|drinks|movie|party|plan)\b.*\?""") to listOf("Sounds good!", "Sure, what time?", "Can't make it, sorry"),
        rx("""\b(what time|when)\b.*\?""") to listOf("In 10 minutes", "Later today", "Will let you know"),
        rx("""\b(how are you|how r u|how're you|how have you been|kaise ho|kya haal|how'?s it going)\b""") to listOf("I'm good, you?", "All good! 😊", "Doing well, thanks"),
        rx("""\b(what'?s up|wassup|sup|kya kar rahe|kya kar raha|kya chal raha)\b""") to listOf("Not much, you?", "Just chilling", "Kuch nahi, tum batao"),
        rx("""\b(khana khaya|have you eaten|did you eat)\b""") to listOf("Yes, just had", "Not yet", "About to eat"),
        rx("""\b(good morning|gm|suprabhat)\b""") to listOf("Good morning! ☀️", "Morning!", "Have a great day"),
        rx("""\b(good night|gn|sweet dreams|shubh ratri)\b""") to listOf("Good night! 🌙", "Sweet dreams", "Night!"),
        rx("""\b(good evening|good afternoon)\b""") to listOf("Good evening!", "Hey! How are you?", "Hello 👋"),
        rx("""\b(bye|ttyl|talk (?:to you )?later|see you (?:later|soon|tomorrow)|cya|gotta go)\b""") to listOf("Bye!", "Talk soon", "Take care 👋"),
        rx("""\bsee you\b""") to listOf("See you!", "Okay, see you there", "👍"),
        rx("""\b(sorry|my bad|apologies|forgive me)\b""") to listOf("No worries", "It's okay", "All good"),
        rx("""\b(bad news|passed away|not well|sick|ill|hospital|accident|died)\b""") to listOf("I'm so sorry to hear that", "Take care", "Let me know if I can help"),
        rx("""\b(good news|great news|got the job|i passed|selected|promoted)\b""") to listOf("That's great news! 🎉", "So happy for you!", "Congratulations!"),
        rx("""\b(lol|haha+|hehe+|lmao|rofl|😂|🤣)\b""") to listOf("😂", "Haha", "That's funny"),
        rx("""\b(please|pls|plz|can you|could you|would you|will you)\b.*\b(send|share|forward|bring|get|pick|buy|book|check|confirm|remind)\b""") to listOf("Sure, will do", "Give me a minute", "Sorry, can't right now"),
        rx("""\b(remind|don'?t forget|do not forget|reminder)\b""") to listOf("Thanks for the reminder", "Will do", "Got it 👍"),
        rx("""\b(can you|could you|would you|will you)\b.*\?""") to listOf("Sure", "Sorry, can't", "Let me check"),
        // Common Hinglish, so casual texts don't all fall through to the neutral set.
        rx("""\b(kaha|kahan|kidhar) (ho|hai|h)\b""") to listOf("Ghar pe hoon", "Raste mein hoon", "Bas pahunch raha hoon"),
        rx("""\b(kab|kitne baje) (aa|aaoge|aayega|aaogi|milenge|milte|niklega|nikloge)""") to listOf("10 min mein", "Shaam ko", "Batata hoon"),
        rx("""\b(kya hua|kya baat|sab theek|sab thik|all ok)\b""") to listOf("Kuch nahi, sab theek", "Baad mein batata hoon", "Call karta hoon"),
        rx("""\b(aa ja|aaja|aa jao|chalo|chale|chalein|chalna)\b""") to listOf("Haan, chalo", "Aata hoon", "Aaj nahi ho payega"),
        rx("""\b(kar (do|dena|du|doge|diya)|bhej (do|dena|diya)|le (aana|lena))\b""") to listOf("Haan, kar deta hoon", "Thodi der mein", "Abhi nahi ho payega"),
        rx("""\b(theek hai|thik hai|thik h|ok ji|achha|accha|acha)\b\W*$""") to listOf("👍", "Haan", "Chalo theek hai"),
        rx("""\b(haan|ha|nahi|nahin|na)\b\W*$""") to listOf("Okay", "Theek hai", "👍"),
        rx("""\b(do you|did you|have you|are you|is it|is there|was it|were you|does it|shall we|should we)\b.*\?""") to listOf("Yes", "No", "Not sure"),
        rx("""\b(ok|okay|done|sure|cool|noted|alright|fine)\b\W*$""") to listOf("👍", "Great", "Thanks!"),
        rx("""^(hi|hello|hey|hii+|namaste|hola)\b""") to listOf("Hi!", "Hey, what's up?", "Hello 👋"),
        rx("""\?\s*$""") to listOf("Yes", "No", "Will let you know"),
    )

    /** "tea or coffee?" gives "Tea" and "Coffee". */
    private val choice = rx("""(\p{L}[\p{L}']*(?: \p{L}[\p{L}']*)?) or (\p{L}[\p{L}']*(?: \p{L}[\p{L}']*)?)\s*\?\s*$""")

    private fun choiceReplies(text: String): List<String> {
        val m = choice.find(text) ?: return emptyList()
        return listOf(m.groupValues[1], m.groupValues[2]).map { it.trim().replaceFirstChar(Char::uppercase) }
    }

    /** Used only when nothing else fits; questions and long texts get their own sets. */
    private fun fallback(text: String): List<String> = when {
        text.trimEnd().endsWith("?") -> listOf("Yes", "No", "Let me check")
        text.length > 120 -> listOf("Okay, noted", "Thanks for letting me know", "👍")
        else -> listOf("Okay", "Got it", "👍")
    }

    /** Replies from the keyword rules and "A or B?" for one text; empty when nothing matches. */
    private fun ruleReplies(text: String): List<String> {
        val out = LinkedHashSet<String>()
        out += choiceReplies(text)
        val matches = rules.filter { (pattern, _) -> pattern.containsMatchIn(text) }.map { it.second }
        when {
            matches.isEmpty() -> Unit
            // One clear match gives all its replies; several share the slots, best match first.
            matches.size == 1 -> out += matches.first()
            else -> {
                out += matches.first().take(2)
                matches.drop(1).forEach { out += it.first() }
                out += matches.first()
            }
        }
        return out.toList()
    }

    /** One message in a conversation, oldest first. */
    data class Turn(val text: String, val fromMe: Boolean, val at: Long)

    private val stopWords = setOf(
        "the", "an", "is", "are", "to", "of", "and", "in", "on", "for", "you", "me", "my", "it", "this",
        "that", "be", "at", "so", "do", "we", "ho", "hai", "ka", "ki", "ke", "se", "ko", "na", "hi", "bhi",
    )

    private fun words(text: String): Set<String> =
        text.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length > 1 && it !in stopWords }.toSet()

    /**
     * What you replied before to texts like [text] in this conversation: each earlier text of
     * theirs that you answered (within six hours, briefly) is compared word by word with the new
     * one, and your answers to the closest matches come back, best first.
     */
    private fun learnedReplies(conversation: List<Turn>, text: String): List<String> {
        val target = words(text)
        if (target.isEmpty()) return emptyList()
        val scored = mutableListOf<Pair<Double, String>>()
        for (i in 0 until conversation.size - 1) {
            val theirs = conversation[i]
            val mine = conversation[i + 1]
            if (theirs.fromMe || !mine.fromMe) continue
            if (mine.at - theirs.at > 6 * 60 * 60_000L) continue
            val reply = mine.text.trim()
            if (reply.isEmpty() || reply.length > 60 || OtpExtractor.extract(reply) != null) continue
            val seen = words(theirs.text)
            val shared = seen.intersect(target).size
            if (shared == 0) continue
            val similarity = shared.toDouble() / (seen.size + target.size - shared)
            if (similarity >= 0.34) scored += similarity to reply
        }
        // Most similar first; among equals, the most recent reply wins.
        return scored.withIndex()
            .sortedWith(compareByDescending<IndexedValue<Pair<Double, String>>> { it.value.first }.thenByDescending { it.index })
            .map { it.value.second }
            .distinctBy { it.lowercase() }
    }

    /**
     * Up to three replies to the conversation, like Google Messages: none unless the latest text
     * is theirs. Your own past replies to similar texts come first, then replies for the latest
     * text, then for the other texts they sent since you last replied. The text you just sent is
     * never suggested again. Business senders and one-time codes get nothing.
     */
    fun suggest(address: String, conversation: List<Turn>): List<String> {
        if (!SenderId.parse(address).isPhoneNumber) return emptyList()
        val latest = conversation.lastOrNull() ?: return emptyList()
        if (latest.fromMe) return emptyList()
        val text = latest.text.trim()
        if (text.isEmpty() || text.length > 300 || OtpExtractor.extract(text) != null) return emptyList()

        val earlierUnanswered = conversation.dropLast(1).takeLastWhile { !it.fromMe }
            .asReversed().map { it.text.trim() }.filter { it.isNotEmpty() && it.length <= 300 }.take(3)
        val forLatest = ruleReplies(text)
        val forEarlier = earlierUnanswered.mapNotNull { ruleReplies(it).firstOrNull() }
        val out = LinkedHashSet<String>()
        out += learnedReplies(conversation.dropLast(1), text).take(2)
        // Keep a slot for the earlier texts, so "Thanks! … Haha" still offers a thank-you reply.
        out += forLatest.take(if (forEarlier.isEmpty()) MAX else MAX - 1)
        out += forEarlier
        out += forLatest
        val lastMine = conversation.lastOrNull { it.fromMe }?.text?.trim()
        if (lastMine != null) out.removeAll { it.equals(lastMine, ignoreCase = true) }
        if (out.isEmpty()) out += fallback(text)
        return out.take(MAX)
    }

    /** Up to three replies for a single text [body]. */
    fun suggest(address: String, body: String): List<String> =
        suggest(address, listOf(Turn(body, fromMe = false, at = 0L)))
}
