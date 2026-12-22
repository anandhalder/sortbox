package app.sortbox.core

/** The inbox tabs a message can land in. */
enum class Category {
    /** People you talk to: contacts and ordinary phone numbers. */
    PERSONAL,

    /** Bank alerts, bills, orders, deliveries, bookings and other service messages. */
    TRANSACTIONS,

    /** Marketing, offers and other bulk messages. */
    PROMOTIONS,

    /** One-time passwords and verification codes. */
    OTP,
}

/** Why the classifier chose a category, so the UI and tests can explain a decision. */
enum class Reason {
    SAVED_CONTACT,
    USER_RULE,
    OTP_PATTERN,
    SENDER_SUFFIX,
    TRANSACTION_KEYWORDS,
    PROMOTION_KEYWORDS,
    BUSINESS_SENDER_DEFAULT,
    PHONE_NUMBER_DEFAULT,
}

data class Classification(
    val category: Category,
    val reason: Reason,
    /** The one-time code, when [category] is [Category.OTP]. */
    val otp: String? = null,
)
