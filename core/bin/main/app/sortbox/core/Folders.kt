package app.sortbox.core

enum class RuleType { SENDER, KEYWORD, REGEX }

data class FolderRule(val type: RuleType, val pattern: String)

/** A tab the user made, e.g. "Work" or "Kids' school", filled by its rules. */
data class Folder(val id: Long, val name: String, val rules: List<FolderRule>)

/** Decides which custom tab, if any, a chat belongs in. The first folder with a matching rule wins. */
object FolderMatcher {
    private const val MAX_TEXT = 2_000

    fun folderFor(folders: List<Folder>, address: String, body: String): Folder? =
        folders.firstOrNull { folder -> folder.rules.any { matches(it, address, body) } }

    fun matches(rule: FolderRule, address: String, body: String): Boolean {
        val pattern = rule.pattern.trim()
        if (pattern.isEmpty()) return false
        return when (rule.type) {
            RuleType.SENDER -> {
                val wanted = SenderKeys.of(pattern)
                SenderKeys.of(address).equals(wanted, ignoreCase = true) ||
                    address.contains(pattern, ignoreCase = true)
            }
            RuleType.KEYWORD -> body.contains(pattern, ignoreCase = true)
            RuleType.REGEX -> {
                val regex = compile(pattern) ?: return false
                // Bounded input keeps a careless pattern from freezing the inbox.
                regex.containsMatchIn(body.take(MAX_TEXT)) || regex.containsMatchIn(address)
            }
        }
    }

    /** The compiled pattern, or null when it isn't a valid regular expression. */
    fun compile(pattern: String): Regex? = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()
}
