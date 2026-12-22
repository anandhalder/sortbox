package app.sortbox.core

/**
 * Clean names for common Indian sender headers, so the inbox shows "HDFC Bank" rather than
 * "VM-HDFCBK-S". Matching is on the header without its operator prefix and DLT suffix, so every
 * variant a brand texts from lands on one name (and, in the inbox, one chat).
 */
object Brands {
    private val names = linkedMapOf(
        "HDFCBK" to "HDFC Bank", "HDFCBN" to "HDFC Bank", "HDFCCC" to "HDFC Bank Cards",
        "ICICIB" to "ICICI Bank", "ICICIT" to "ICICI Bank", "ICICIO" to "ICICI Bank",
        "SBIINB" to "SBI", "SBIPSG" to "SBI", "CBSSBI" to "SBI", "SBICRD" to "SBI Card", "SBMSMS" to "SBI",
        "AXISBK" to "Axis Bank", "AXISMR" to "Axis Bank", "KOTAKB" to "Kotak Bank", "KOTAK" to "Kotak Bank",
        "YESBNK" to "Yes Bank", "INDUSB" to "IndusInd Bank", "IDFCFB" to "IDFC First Bank", "PNBSMS" to "PNB",
        "BOIIND" to "Bank of India", "BOBTXN" to "Bank of Baroda", "CANBNK" to "Canara Bank", "UNIONB" to "Union Bank",
        "FEDBNK" to "Federal Bank", "AUBANK" to "AU Bank", "RBLBNK" to "RBL Bank", "AMEXIN" to "American Express",
        "PAYTM" to "Paytm", "PYTMBK" to "Paytm", "PHONPE" to "PhonePe", "GPAY" to "Google Pay", "MOBIKW" to "MobiKwik",
        "CREDIN" to "CRED", "AMAZON" to "Amazon", "AMZNIN" to "Amazon", "FLPKRT" to "Flipkart", "FLIPKT" to "Flipkart",
        "MYNTRA" to "Myntra", "MEESHO" to "Meesho", "SWIGGY" to "Swiggy", "ZOMATO" to "Zomato", "BLINKT" to "Blinkit",
        "ZEPTON" to "Zepto", "BBNOW" to "bigbasket", "UBER" to "Uber", "OLACAB" to "Ola", "RAPIDO" to "Rapido",
        "IRCTC" to "IRCTC", "IRCTCI" to "IRCTC", "INDIGO" to "IndiGo", "AIRIND" to "Air India", "MMTRIP" to "MakeMyTrip",
        "AIRTEL" to "Airtel", "ARTLTV" to "Airtel", "JIOINF" to "Jio", "JIOCOM" to "Jio", "VIINFO" to "Vi", "BSNLIN" to "BSNL",
        "TATAPL" to "Tata Play", "BESCOM" to "BESCOM", "TPDDL" to "Tata Power", "ADANIE" to "Adani Electricity",
        "LICIND" to "LIC", "ZERODH" to "Zerodha", "GROWWS" to "Groww", "UIDAI" to "UIDAI (Aadhaar)", "EPFOHO" to "EPFO",
        "BLUDRT" to "Blue Dart", "DELHVY" to "Delhivery", "BMSHOW" to "BookMyShow", "NETFLX" to "Netflix",
    )

    /** The brand behind [address], or null when it isn't a known one. */
    fun nameFor(address: String): String? {
        val header = SenderId.parse(address).header ?: return null
        return names[header] ?: names.entries.firstOrNull { header.startsWith(it.key) && it.key.length >= 5 }?.value
    }

    /** Chats from the same business share this key; null for people and group texts. */
    fun mergeKey(address: String): String? {
        if (',' in address) return null
        val sender = SenderId.parse(address)
        return if (sender.header != null) SenderKeys.of(address) else null
    }
}
