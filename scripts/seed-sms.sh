#!/usr/bin/env bash
# Sends realistic test texts to a running Android emulator so every Sortbox feature has data:
# bank alerts, OTPs, bills, trips, bookings, renewals, promotions, spam, personal chats, parcels.
# Needs: an emulator running, and Sortbox set as the default SMS app (so it receives them).
# Usage: scripts/seed-sms.sh [emulator-serial]      (default: emulator-5554)
set -euo pipefail

ADB="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb"
SERIAL="${1:-emulator-5554}"

send() {
  timeout 20 "$ADB" -s "$SERIAL" emu sms send "$1" "$2" >/dev/null
  echo "sent from $1"
  sleep 1.5
}

# --- Transactions: bank and card alerts, UPI ---
send "VM-HDFCBK" "Rs 1,250.00 debited from a/c XX1234 on 22-Dec-26 at SWIGGY. Avl bal Rs 18,430.55"
send "AX-SBIINB" "Rs 45,000.00 credited to a/c XX5678 on 22-Dec-26 by NEFT SALARY ACME CORP. Avl bal Rs 63,430.55"
send "VM-ICICIB" "Rs 799.00 spent on ICICI Bank Card XX4321 at NETFLIX on 21-Dec-26. Avl limit Rs 1,24,201."
send "VK-PAYTMB" "UPI: Rs 320.00 paid to Zomato via UPI on 20-Dec-26. Ref 603412345678."
send "VM-HDFCBK" "Rs 2,100.00 debited from a/c XX1234 on 15-Dec-26 at AMAZON PAY. Avl bal Rs 19,680.55"
send "VM-HDFCBK" "Rs 449.00 debited from a/c XX1234 on 10-Dec-26 at SWIGGY. Avl bal Rs 21,780.55"

# --- Bills and renewals ---
send "JM-TATAPW" "Dear customer, your electricity bill of Rs 2,340.00 is due on 26-Dec-26. Pay now to avoid late fee."
send "VM-AIRTEL" "Your Airtel postpaid bill of Rs 749.00 is due on 28-Dec-26. Pay on the Airtel Thanks app."
send "VM-HDFCBK" "Your AutoPay mandate for Spotify of Rs 119.00 is scheduled on 24-Dec-26. Maintain sufficient balance."

# --- Trips and bookings ---
send "IR-IRCTC" "IRCTC: Booking confirmed. PNR 4521367890, Train 12951 Mumbai Rajdhani, 25-Dec-2026, MMCT to NDLS, Dep 17:00."
send "AD-INDIGO" "IndiGo: Your flight 6E 2134 from DEL to BOM on 29-Dec-26 departs 08:15. PNR XK4F9Z. Web check-in opens 48 hrs before."
send "VM-BMSHOW" "BookMyShow: Booking confirmed for Pushpa 2 on 27-Dec-26 at 7:30 PM, PVR Phoenix, Seats F10 F11. Booking ID ABCD1234."

# --- Parcels: a full journey, a failed attempt, a return, a pickup point, a delivered one ---
send "VM-AMAZON" "Thank you for your order! Your Amazon order #408-1234567-7654321 is confirmed."
send "VM-AMAZON" "Shipped: Your Amazon order #408-1234567-7654321 will be delivered by 24 Dec."
send "VM-AMAZON" "Your Amazon order #408-1234567-7654321 is out for delivery today. Share OTP 4821 with the delivery partner."
send "AD-DELHVY" "Delivery attempt unsuccessful for your Delhivery parcel with AWB 1234567890123. We will retry tomorrow."
send "AD-BLUDRT" "Your Blue Dart parcel AWB 5566778899001 is being returned to seller (RTO)."
send "VM-AMAZON" "Your Amazon package for order #402-9988776-1122334 is ready for pickup at the locker. Use OTP 905511 to collect it."
send "JD-FLPKRT-S" "Delivered: Your Flipkart order OD123456789012 has been delivered. Rate your experience."

# --- One-time passwords ---
send "VM-HDFCBK" "482913 is your OTP for HDFC Bank NetBanking. Valid for 10 minutes. Do not share it with anyone."
send "AX-AMAZON" "718204 is your Amazon OTP. Do not share it with anyone, including delivery agents."

# --- Promotions ---
send "JD-MYNTRA-P" "FLAT 60% OFF on the Myntra End of Reason Sale! Shop now: https://myntr.it/abc Use code EOR60. T&C apply."
send "AD-ZOMATO-P" "Hungry? Get 50% off up to Rs 100 on your next order. Use code WELCOME50. Offer ends tonight."

# --- Scam, to see the warning ---
send "+919812345678" "Dear customer your SBI KYC has expired, account will be blocked today. Update now http://sbi-kyc.xyz/u"

# --- Personal chats ---
send "+919876543210" "Hey, are we still on for dinner tomorrow?"
send "+919876543210" "Also can you share the Wi-Fi password?"
send "+919811122233" "Happy birthday! Have a great year ahead."

echo "Done. Open Sortbox to see the data."
