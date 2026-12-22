package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Typical Indian service and marketing texts, written in the style banks, wallets, telecoms
 * and shops use. All are made up; none are real messages. Headers carry no TRAI suffix here,
 * so the body has to decide.
 */
class IndianSmsCorpusTest {
    private val classifier = MessageClassifier()

    private fun check(expected: Category, address: String, body: String, otp: String? = null) {
        val result = classifier.classify(address, body)
        assertEquals("$address: $body", expected, result.category)
        if (otp != null) assertEquals("$address: $body", otp, result.otp)
    }

    @Test fun bankDebitsAndCredits() {
        check(Category.TRANSACTIONS, "VM-SBIINB", "Dear UPI user A/C X4321 debited by 250.0 on date 18Dec26 trf to SWIGGY Refno 634512987654. If not u? call 1800111109. -SBI")
        check(Category.TRANSACTIONS, "AD-HDFCBK", "Sent Rs.1499.00\nFrom HDFC Bank A/C *4321\nTo AMAZON PAY\nOn 18/12/26\nRef 634512987655\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808")
        check(Category.TRANSACTIONS, "JM-ICICIT", "ICICI Bank Acct XX321 credited with Rs 25,000.00 on 18-Dec-26 by NEFT; UTR No ICIC12345678. Available Balance is Rs 41,230.55.")
        check(Category.TRANSACTIONS, "BZ-AXISBK", "INR 3,450.00 spent on AXIS Bank Card no. XX9876 at ZOMATO on 18-12-26 19:42:11. Avl Lmt: INR 96,550.00. Not you? SMS BLOCK 9876 to 919951860002")
        check(Category.TRANSACTIONS, "VK-KOTAKB", "Rs 2000 withdrawn at ATM from Kotak Bank a/c x1122 on 18-12-26. Bal Rs 8,812.30")
        check(Category.TRANSACTIONS, "AX-PAYTMB", "Received Rs.500 in your Paytm Payments Bank a/c from Rahul via UPI. UPI Ref: 634512987656")
    }

    @Test fun transactionMessagesThatMentionOtpAreNotOtp() {
        check(Category.TRANSACTIONS, "VM-HDFCBK", "Rs 999.00 debited from a/c **4321 on 18-12-26. Never share your OTP, PIN or password with anyone. -HDFC Bank")
    }

    @Test fun otps() {
        check(Category.OTP, "VM-SBIOTP", "OTP for online purchase of Rs. 1,499.00 at AMAZON thru State Bank Debit Card ending 4321 is 583920. Do not share this with anyone.", otp = "583920")
        check(Category.OTP, "AD-SWIGGY", "Your Swiggy verification code is 4821. Do not share it with anyone.", otp = "4821")
        check(Category.OTP, "JD-AMAZON", "482913 is your Amazon OTP. Do not share it with anyone.", otp = "482913")
        check(Category.OTP, "VM-IRCTCS", "Use OTP 739201 to verify your IRCTC account. Valid for 10 min.", otp = "739201")
        check(Category.OTP, "AX-ZOMATO", "<#> 6612 is your login OTP for Zomato. Valid for 5 mins. dFh3kD9xLqZ", otp = "6612")
        check(Category.OTP, "+919800000003", "Your WhatsApp code: 123-456. Don't share this code with others", otp = "123456")
    }

    @Test fun billsDeliveriesAndBookings() {
        check(Category.TRANSACTIONS, "VM-AIRTEL", "Your Airtel bill of Rs 599.00 for 9800000001 is due on 25-Dec-26. Pay now at airtel.in/pay")
        check(Category.TRANSACTIONS, "JD-JIOINF", "Recharge successful! Plan Rs 299 is active on Jio number 9800000002 till 17-Jan-27.")
        check(Category.TRANSACTIONS, "VM-BESCOM", "Electricity bill for RR no 123456 is Rs 1,240 for Nov-26. Due date 28-12-26.")
        check(Category.TRANSACTIONS, "AD-AMAZON", "Delivered: Your package with boAt Airdopes was delivered. Track at amzn.in/d/abc")
        check(Category.TRANSACTIONS, "VM-FLPKRT", "Your order for Samsung Galaxy M35 has been shipped and will be delivered by Sat, 21 Dec.")
        check(Category.TRANSACTIONS, "VM-IRCTCS", "PNR:4523456789,TRN:12951,DOJ:22-12-26,3A,NDLS-MMCT,Dep:16:55,\nRAHUL K,B2 34,\nFare:3,245,C Fee:35.4+PG")
        check(Category.TRANSACTIONS, "BP-INDIGO", "Your IndiGo flight 6E 2134 BLR-DEL on 24 Dec is confirmed. Web check-in is now open.")
        check(Category.TRANSACTIONS, "VM-LICIND", "Premium of Rs 12,345 for policy 123456789 is due on 05-01-27. Pay via LIC app.")
        check(Category.TRANSACTIONS, "AD-HDFCBK", "HDFC Bank Credit Card XX4321 statement: Total due Rs 18,240.00, Min due Rs 912.00, due by 02-JAN-27.")
    }

    @Test fun promotions() {
        check(Category.PROMOTIONS, "VM-MYNTRA", "End of Reason Sale is LIVE! Flat 50-80% off on 1L+ styles. Shop now: myntr.it/abc")
        check(Category.PROMOTIONS, "AD-JIOMRT", "Get FREE delivery + extra 10% cashback on groceries this weekend only. Order on JioMart!")
        check(Category.PROMOTIONS, "BZ-HDFCBK", "Congratulations! You are pre-approved for a Personal Loan of Rs 5,00,000 at attractive rates. Click hdfcbk.io/x to apply. T&C")
        check(Category.PROMOTIONS, "VM-AIRTEL", "Upgrade to Airtel Black and get Netflix, Prime & more at Rs 699/month. Call 121 to know more.")
        check(Category.PROMOTIONS, "AD-DOMINO", "Craving pizza? Buy 1 Get 1 FREE on medium pizzas today. Use code BOGO. Order now!")
        check(Category.PROMOTIONS, "VK-PVRCIN", "New releases this Friday! Book your tickets now and get 20% off with code FRI20.")
    }
}
