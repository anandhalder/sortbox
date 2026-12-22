package app.sortbox.core

/**
 * What we can tell from the "from" address alone.
 *
 * Commercial senders in India use registered alphanumeric headers such as `VM-HDFCBK`.
 * Under TRAI's 2025 rules, many headers also carry a suffix that marks the kind of message:
 * `-P` promotional, `-S` service, `-T` transactional and `-G` government. When present, the
 * suffix is the most reliable signal we have, so it is parsed here. Other countries mostly
 * use short codes or plain alphanumeric names, which we treat as business senders.
 */
data class SenderInfo(
    val raw: String,
    val isPhoneNumber: Boolean,
    val isBusiness: Boolean,
    /** Header without the operator prefix and category suffix, e.g. `HDFCBK`. */
    val header: String?,
    val suffix: SenderSuffix?,
)

enum class SenderSuffix { PROMOTIONAL, SERVICE, TRANSACTIONAL, GOVERNMENT }

object SenderId {
    private val phoneChars = Regex("""^\+?[0-9][0-9 ()\-]*$""")
    private val indianHeader = Regex("""^[A-Z0-9]{2}-([A-Z0-9]{3,9})(?:-([PSTG]))?$""")

    /** Numbers with this many digits or fewer are short codes, which businesses use. */
    private const val SHORT_CODE_MAX_DIGITS = 6

    fun parse(address: String): SenderInfo {
        val trimmed = address.trim()
        val upper = trimmed.uppercase()

        if (phoneChars.matches(trimmed)) {
            val digits = trimmed.count { it.isDigit() }
            val isShortCode = digits <= SHORT_CODE_MAX_DIGITS
            return SenderInfo(
                raw = address,
                isPhoneNumber = !isShortCode,
                isBusiness = isShortCode,
                header = null,
                suffix = null,
            )
        }

        val match = indianHeader.matchEntire(upper)
        val suffix = when (match?.groupValues?.get(2)) {
            "P" -> SenderSuffix.PROMOTIONAL
            "S" -> SenderSuffix.SERVICE
            "T" -> SenderSuffix.TRANSACTIONAL
            "G" -> SenderSuffix.GOVERNMENT
            else -> null
        }
        return SenderInfo(
            raw = address,
            isPhoneNumber = false,
            isBusiness = true,
            header = match?.groupValues?.get(1) ?: upper,
            suffix = suffix,
        )
    }
}
