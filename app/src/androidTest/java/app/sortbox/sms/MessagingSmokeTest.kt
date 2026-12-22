package app.sortbox.sms

import android.os.ParcelFileDescriptor
import app.sortbox.core.mms.MmsPart
import app.sortbox.core.mms.MmsPdu
import app.sortbox.sms.telephony.MmsTransport
import app.sortbox.sms.settings.Maintenance
import app.sortbox.sms.backup.PasswordRequiredException
import app.sortbox.core.WrongPasswordException
import app.sortbox.core.BackupCrypto
import app.sortbox.sms.security.AppLock
import app.sortbox.sms.settings.ThemeMode
import android.provider.Telephony
import android.util.Log
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextClearance
import app.sortbox.core.SenderKeys
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.assertIsEnabled
import app.sortbox.sms.insights.Upcoming
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import app.sortbox.core.RuleType
import app.sortbox.sms.money.MoneySummaries
import app.sortbox.sms.widget.InboxWidget
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.rules.Timeout
import java.util.concurrent.TimeUnit
import org.junit.runner.RunWith
import org.junit.runners.model.Statement

/**
 * End-to-end checks on an emulator, run by CI on every pull request. Each step saves a
 * screenshot to /data/local/tmp/sortbox-shots, which CI collects and publishes with the build.
 */
@RunWith(AndroidJUnit4::class)
class MessagingSmokeTest {

    // A stuck test fails with its stack instead of hanging the whole run until CI kills it.
    @get:Rule(order = 0) val timeout: Timeout = Timeout.builder()
        .withTimeout(180, TimeUnit.SECONDS).withLookingForStuckThread(true).build()

    @get:Rule(order = 1) val diagnostics = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                try {
                    base.evaluate()
                } catch (t: Throwable) {
                    runCatching { shell("screencap -p $SHOTS_DIR/failure.png") }
                    throw AssertionError("${t.message}\n${describeScreen()}", t)
                } finally {
                    scenario?.close()
                }
            }
        }
    }

    @get:Rule(order = 2) val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app get() = instrumentation.targetContext.applicationContext as SortboxApp
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before fun wakeScreen() {
        device.wakeUp()
        shell("wm dismiss-keyguard")
        device.pressHome()
    }

    @Test fun incomingMessagesAreSortedIntoTabsAndNotified() {
        val repository = app.container.messageRepository()
        val now = System.currentTimeMillis()
        runBlocking {
            repository.recordIncomingSms("+15550001111", "Hey, are we still meeting at 6?", now - 4_000)
            repository.recordIncomingSms(
                "AD-HDFCBK-S",
                "Rs 2,500.00 debited from A/c XX1234 on 17-12-26. Avl Bal Rs 10,000.00",
                now - 3_000,
            )
            repository.recordIncomingSms("VM-SHOPKR-P", "Flat 50% off on electronics. Shop now! T&C apply", now - 2_000)
            repository.recordIncomingSms("JD-GOOGLE", "G-482913 is your Google verification code.", now - 1_000)
        }

        val notifications = app.getSystemService(android.app.NotificationManager::class.java)
        val deadline = System.currentTimeMillis() + 15_000
        var posted = false
        while (!posted && System.currentTimeMillis() < deadline) {
            // Extras come back parcelled, so match on the one-time-code channel instead of text.
            posted = notifications.activeNotifications.any { it.notification.channelId == "otp" }
            if (!posted) Thread.sleep(250)
        }
        assertTrue("OTP notification should be posted", posted)
        device.openNotification()
        device.wait(Until.hasObject(By.textContains("verification code")), 5_000)
        screenshot("01-notifications")
        device.pressBack()

        launchApp()
        waitForText("meeting at 6", substring = true)
        screenshot("02-inbox-personal")

        compose.onNodeWithText("Transactions", substring = true).performScrollTo().performClick()
        waitForText("debited", substring = true)
        screenshot("03-inbox-transactions")

        compose.onNodeWithText("Promotions", substring = true).performScrollTo().performClick()
        waitForText("50% off", substring = true)
        screenshot("04-inbox-promotions")

        // Long-press to move the shop to Transactions; the rule should take effect at once.
        compose.onNodeWithText("50% off", substring = true).performTouchInput { longClick() }
        compose.onNodeWithText("Move to Transactions").performClick()
        compose.onNodeWithText("Transactions", substring = true).performScrollTo().performClick()
        waitForText("50% off", substring = true)
        screenshot("04b-moved-to-transactions")

        compose.onNodeWithText("OTP", substring = true).performScrollTo().performClick()
        waitForText("verification code", substring = true)
        screenshot("05-inbox-otp")

        compose.onNodeWithText("verification code", substring = true).performClick()
        waitForText("Copy 482913")
        screenshot("06-conversation-otp")
    }

    @Test fun upcomingBillShowsAndReminds() {
        val due = java.time.LocalDate.now().plusDays(1)
        val dueText = due.format(java.time.format.DateTimeFormatter.ofPattern("dd-MMM-yy", java.util.Locale.ENGLISH))
        runBlocking {
            app.container.messageRepository().recordIncomingSms(
                "VM-AIRTEL",
                "Your Airtel bill of Rs 599.00 for 9800000001 is due on $dueText. Pay now at airtel.in/pay",
                System.currentTimeMillis(),
            )
            // The reminder itself is posted by a background worker, so check the card list here.
            val upcoming = app.container.insights.upcoming()
            assertTrue(
                "Airtel bill should be upcoming, got $upcoming",
                upcoming.any { it is app.sortbox.sms.insights.Upcoming.BillDue && it.bill.biller == "Airtel" },
            )
        }
        launchApp()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("more").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("more").performClick()
        compose.onNodeWithText("Upcoming bills and trips").performClick()
        waitForText("Airtel bill", substring = true)
        waitForText("₹599", substring = true)
        screenshot("14-upcoming")
        compose.onNodeWithText("Mark paid").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Airtel bill", substring = true).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test fun receivesGroupPictureMessage() {
        val bitmap = android.graphics.Bitmap.createBitmap(64, 48, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.rgb(255, 140, 0))
        val png = java.io.ByteArrayOutputStream().also {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        val pdu = MmsPdu.encodeRetrieveConf(
            from = "+15550007777",
            to = listOf("+15550001000", "+15550008888"),
            date = System.currentTimeMillis() / 1000,
            parts = listOf(
                MmsPart("text/plain", "Group hello with a picture".toByteArray()),
                MmsPart("image/png", png, "sunset.png"),
            ),
        )
        val file = java.io.File(app.cacheDir, "mms").apply { mkdirs() }.let { java.io.File(it, "test.pdu") }
        file.writeBytes(pdu)
        runBlocking { MmsTransport.onDownloaded(app, file, null, null) }

        launchApp()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Personal", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Personal", substring = true).performScrollTo().performClick()
        waitForText("Group hello", substring = true)
        compose.onNodeWithText("Group hello", substring = true).performClick()
        waitForText("Group hello with a picture", substring = true)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Picture").fetchSemanticsNodes().isNotEmpty()
        }
        screenshot("15-group-mms")
    }

    @Test fun settingsCleanupAndAutoBackup() {
        val settings = app.container.settings
        val now = System.currentTimeMillis()
        val day = 24L * 60 * 60 * 1000
        runBlocking {
            val repository = app.container.messageRepository()
            repository.recordIncomingSms("JD-AMAZON", "987654 is your Amazon OTP. Do not share it.", now - 3 * day)
            repository.recordIncomingSms("JD-PAYTMB", "112233 is your OTP for login. Valid 10 mins.", now - 1_000)
            repository.recordIncomingSms("+15550006666", "Old chat we must keep", now - 3 * day)
        }

        // Settings screen: pick dark theme and a one-day OTP limit.
        launchApp()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("more").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("more").performClick()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithTag("settings_APPEARANCE").performClick()
        compose.onNodeWithTag("theme_DARK").performScrollTo().performClick()
        device.pressBack()
        compose.onNodeWithTag("settings_STORAGE").performClick()
        compose.onNodeWithTag("otp_1").performScrollTo().performClick()
        screenshot("16-settings-dark")
        assertTrue(settings.theme.value == ThemeMode.DARK)
        assertTrue(settings.otpDays.value == 1)

        val backup = java.io.File(app.cacheDir, "auto-backup.json").apply { delete(); createNewFile() }
        settings.setAutoBackupUri(android.net.Uri.fromFile(backup).toString())
        runBlocking {
            val deleted = Maintenance.cleanUp(app)
            assertTrue("one old OTP should be deleted, got $deleted", deleted == 1)
            assertTrue("auto backup should succeed", Maintenance.autoBackup(app))
        }
        val bodies = app.container.messageRepository().let { r -> runBlocking { r.search("OTP") + r.search("Old chat") } }
        assertTrue(bodies.none { it.body.contains("Amazon OTP") })
        assertTrue(bodies.any { it.body.contains("OTP for login") })
        assertTrue(bodies.any { it.body.contains("Old chat we must keep") })
        assertTrue(backup.readText().contains("Old chat we must keep"))

        settings.setTheme(ThemeMode.SYSTEM)
        settings.setOtpDays(0)
        settings.setAutoBackupUri(null)
    }

    @Test fun starAndScheduleMessages() {
        shell("appops set app.sortbox.sms SCHEDULE_EXACT_ALARM allow")
        val repository = app.container.messageRepository()
        val address = "+15550009999"
        runBlocking { repository.recordIncomingSms(address, "Remember the milk", System.currentTimeMillis()) }

        // Star from the long-press menu; it shows in the Starred list.
        launchApp()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Personal", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Personal", substring = true).performScrollTo().performClick()
        waitForText("Remember the milk", substring = true)
        compose.onNodeWithText("Remember the milk", substring = true).performClick()
        waitForText("Remember the milk")
        compose.onNodeWithText("Remember the milk").performTouchInput { longClick() }
        compose.onNodeWithText("Star").performClick()
        waitForText("★", substring = true)

        // Long-press Send to schedule, then cancel it.
        compose.onNodeWithTag("composer").performTextInput("Later text")
        compose.onNodeWithTag("send").performTouchInput { longClick() }
        compose.onNodeWithText("Send later").performClick()
        compose.onAllNodesWithTag("schedule_option")[0].performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("scheduled_row").fetchSemanticsNodes().isNotEmpty() }
        screenshot("17-scheduled")
        compose.onNodeWithText("Cancel").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("scheduled_row").fetchSemanticsNodes().isEmpty() }

        // The back arrow, not the system Back, which would only close the keyboard.
        compose.onAllNodesWithContentDescription("Back")[0].performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("more").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("more").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Starred").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        compose.onNodeWithText("Starred").performClick()
        waitForText("Remember the milk", substring = true)
        screenshot("18-starred")

        // A message scheduled a few seconds ahead goes out on its own.
        runBlocking {
            repository.schedule(repository.threadIdFor(address), address, "Scheduled hello", System.currentTimeMillis() + 3_000)
        }
        val deadline = System.currentTimeMillis() + 60_000
        var sent = false
        while (!sent && System.currentTimeMillis() < deadline) {
            sent = runBlocking { repository.search("Scheduled hello") }.any { !it.isIncoming }
            if (!sent) Thread.sleep(1_000)
        }
        assertTrue("scheduled message should be sent within a minute", sent)
    }

    @Test fun moneySummaryAndEventCard() {
        val repository = app.container.messageRepository()
        val now = System.currentTimeMillis()
        val tomorrow = java.time.LocalDate.now().plusDays(1)
            .format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy", java.util.Locale.ENGLISH))
        runBlocking {
            repository.recordIncomingSms(
                "VM-SBIINB",
                "INR 45,000.00 credited to your A/c No XXXXXX5678 by NEFT from ACME PVT LTD. Available Balance: INR 61,250.50",
                now - 2_000,
            )
            repository.recordIncomingSms("JM-ICICIB", "INR 1,299.00 spent on ICICI Bank Card XX4321 at AMAZON.", now - 1_000)
            repository.recordIncomingSms(
                "VM-BMSHOW",
                "Your tickets are booked for Galaxy Quest 2 on $tomorrow at PVR Phoenix Mall, 07:30 PM. Booking ID: BMS8X2K9",
                now,
            )
        }
        launchApp()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("more").fetchSemanticsNodes().isNotEmpty() }
        openMenuItem("Money")
        // Balances start hidden; a tap shows them.
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("balance_masked", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(compose.onAllNodesWithText("₹61,250.5", substring = true).fetchSemanticsNodes().isEmpty())
        compose.onAllNodesWithTag("balance_masked", useUnmergedTree = true)[0].performClick()
        waitForText("₹61,250.5", substring = true)
        waitForText("AMAZON", substring = true)
        screenshot("19-money")
        device.pressBack()

        compose.onNodeWithTag("more").performClick()
        compose.onNodeWithText("Upcoming bills and trips").performClick()
        waitForText("Galaxy Quest 2", substring = true)
        screenshot("20-upcoming-event")
    }

    @Test fun spamWarningRepliesAndDeliveries() {
        val repository = app.container.messageRepository()
        val friend = "+15550007777"
        val scammer = "+919812300001"
        val now = System.currentTimeMillis()
        val inThreeDays = java.time.LocalDate.now().plusDays(3)
            .format(java.time.format.DateTimeFormatter.ofPattern("dd MMM yyyy", java.util.Locale.ENGLISH))
        runBlocking {
            repository.recordIncomingSms(friend, "Are you free tonight?", now - 4_000)
            repository.recordIncomingSms(
                scammer,
                "Dear customer your KYC has expired, account will be blocked today. Update now http://kyc-update.xyz/u",
                now - 3_000,
            )
            repository.recordIncomingSms(
                "VM-AMAZON-S",
                "Shipped: Your Amazon order #408-1111111-2222222 for Desk Lamp will be delivered by $inThreeDays. Track: https://amzn.in/d/test1",
                now - 2_000,
            )
            repository.recordIncomingSms("AD-DELHVY", "Your Amazon package for order #408-1111111-2222222 is out for delivery today.", now)
        }

        // Smart replies and quick replies for a friend's question.
        scenario = ActivityScenario.launch(threadIntent(friend))
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("smart_reply").fetchSemanticsNodes().isNotEmpty() }
        screenshot("22-smart-replies")
        compose.onNodeWithText("Yes, I'm free").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("smart_reply").fetchSemanticsNodes().isEmpty() }
        waitForText("Yes, I'm free")
        compose.onNodeWithTag("composer").performTextClearance()
        compose.onNodeWithTag("quick_replies").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("quick_reply_sheet").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("On my way").performClick()
        waitForText("On my way")
        compose.onNodeWithTag("composer").performTextClearance()
        scenario?.close()

        // The scam text gets a warning, and reporting it blocks the sender.
        scenario = ActivityScenario.launch(threadIntent(scammer))
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("spam_banner").fetchSemanticsNodes().isNotEmpty() }
        screenshot("23-spam-warning")
        compose.onNodeWithText("Report spam").performClick()
        compose.onNodeWithTag("report_trai").performClick()
        compose.onNodeWithTag("report_confirm").performClick()
        compose.waitUntil(10_000) {
            runBlocking { repository.observeBlockedSenders().first() }.any { it.senderKey == SenderKeys.of(scammer) }
        }
        scenario?.close()

        // The parcel shows its latest status on Upcoming.
        launchApp()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("more").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("more").performClick()
        compose.onNodeWithText("Upcoming bills and trips").performClick()
        // Cards from earlier tests can push it below the fold, and lazy lists only build what's on screen.
        compose.waitUntil(15_000) {
            runCatching { compose.onNodeWithTag("upcoming").performScrollToNode(hasText("Out for delivery")) }.isSuccess
        }
        waitForText("Out for delivery")
        waitForText("Amazon order", substring = true)
        screenshot("24-delivery")
    }

    @Test fun reactionsSwipeReplyStyleAndWidget() {
        val repository = app.container.messageRepository()
        val friend = "+15550008888"
        runBlocking { repository.recordIncomingSms(friend, "Dinner at 8?", System.currentTimeMillis()) }
        app.container.settings.setBubbleColor("purple")
        app.container.settings.setWallpaper("dots")
        try {
            scenario = ActivityScenario.launch(threadIntent(friend))
            waitForText("Dinner at 8?")
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("bg_dots").fetchSemanticsNodes().isNotEmpty() }

            // React from the long-press menu: the reaction goes out as a text but shows as a badge.
            compose.onNodeWithText("Dinner at 8?").performTouchInput { longClick() }
            compose.onNodeWithTag("react_❤️").performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithTag("reaction_badge", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(compose.onAllNodesWithText("Reacted", substring = true).fetchSemanticsNodes().isEmpty())
            // An iPhone-style tapback from them lands on the same bubble.
            runBlocking { repository.recordIncomingSms(friend, "Laughed at “Dinner at 8?”", System.currentTimeMillis()) }
            compose.waitUntil(10_000) { compose.onAllNodesWithText("❤️😂", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("😂❤️", substring = true).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(compose.onAllNodesWithText("Laughed at", substring = true).fetchSemanticsNodes().isEmpty())

            // Swipe right to reply with a quote.
            compose.onNodeWithText("Dinner at 8?").performTouchInput { swipeRight() }
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("reply_preview").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("composer").performTextInput("Yes, see you there")
            compose.onNodeWithTag("send").performClick()
            compose.waitUntil(15_000) { compose.onAllNodesWithTag("quoted", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            waitForText("Yes, see you there")
            screenshot("25-reactions-reply-style")
            scenario?.close()
        } finally {
            app.container.settings.setBubbleColor("default")
            app.container.settings.setWallpaper("none")
        }

        // The widget layout fills in from the inbox.
        val conversations = runBlocking { repository.observeSortedInbox().first() }
        val views = InboxWidget.build(app, conversations)
        var personal = ""
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val root = views.apply(app, android.widget.FrameLayout(app))
            personal = root.findViewById<android.widget.TextView>(R.id.widget_personal).text.toString()
        }
        assertTrue(personal, personal.contains("Yes, see you there") || personal.contains("8888"))
    }

    @Test fun expenseChartsCsvAndBulkActions() {
        val repository = app.container.messageRepository()
        val now = System.currentTimeMillis()
        runBlocking {
            repository.recordIncomingSms("VM-HDFCBK", "Rs 450.00 debited from A/c XX1234 to SWIGGY on 20-12-26. Avl Bal Rs 9,550.00", now - 5_000)
            repository.recordIncomingSms("VM-HDFCBK", "Rs 1,200.00 spent on HDFC Bank Card XX1234 at AMAZON on 20-12-26.", now - 4_000)
            listOf("+15550000901", "+15550000902", "+15550000903").forEachIndexed { i, a ->
                repository.recordIncomingSms(a, "Bulk test message $i", now - 3_000 + i)
            }
        }

        // Spending by category, filtering by a tap, and the CSV file.
        launchApp()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("more").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("more").performClick()
        compose.onNodeWithText("Money").performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("category_chart").fetchSemanticsNodes().isNotEmpty() }
        waitForText("Food & dining")
        waitForText("Shopping")
        screenshot("26-expense-charts")
        compose.onNodeWithText("Food & dining").performClick()
        waitForText("Recent: Food & dining")
        val summary = MoneySummaries.build(app.container.reader.loadIncomingSince(now - 60_000))
        val file = java.io.File(app.cacheDir, "tx.csv").apply { delete(); createNewFile() }
        MoneySummaries.writeCsv(app, android.net.Uri.fromFile(file), summary.all)
        val csv = file.readText()
        assertTrue(csv, csv.startsWith("Date,Type,Amount,Category") && csv.contains("450.00,Food & dining,SWIGGY"))
        device.pressBack()

        // Select two chats and archive them together.
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Personal", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Personal", substring = true).performScrollTo().performClick()
        waitForText("Bulk test message 0")
        compose.onNodeWithText("Bulk test message 0").performTouchInput { longClick() }
        compose.onNodeWithText("Select").performClick()
        compose.onNodeWithText("Bulk test message 1").performClick()
        waitForText("2 selected")
        screenshot("27-bulk-select")
        compose.onNodeWithTag("bulk_archive").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Bulk test message 0").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("Bulk test message 1").fetchSemanticsNodes().isEmpty()
        }
        waitForText("Bulk test message 2")
    }

    @Test fun mergedSendersCustomTabsAndTabLock() {
        val repository = app.container.messageRepository()
        val now = System.currentTimeMillis()
        val folderId = runBlocking {
            repository.recordIncomingSms("VM-HDFCBK", "Your HDFC Bank statement for Nov is ready", now - 5_000)
            repository.recordIncomingSms("AD-HDFCBK-S", "Rs 500.00 credited to A/c XX9876 on 20-12-26", now - 4_000)
            val id = repository.addFolder("Work")
            repository.addFolderRule(id, RuleType.KEYWORD, "sprint")
            repository.recordIncomingSms("+15550001234", "Sprint review moved to 4pm", now - 3_000)
            id
        }

        // Both HDFC sender IDs show as one "HDFC Bank" chat holding both texts.
        launchApp()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Transactions", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Transactions", substring = true)[0].performScrollTo().performClick()
        waitForText("HDFC Bank", substring = true)
        assertTrue(compose.onAllNodesWithText("VM-HDFCBK").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("AD-HDFCBK-S").fetchSemanticsNodes().isEmpty())
        // The list can still be settling as the merged rows arrive, so retry the tap.
        var opened = false
        repeat(3) {
            if (opened) return@repeat
            compose.waitForIdle()
            compose.onAllNodesWithText("HDFC Bank", substring = true)[0].performClick()
            opened = runCatching { waitForText("statement for Nov", substring = true) }.isSuccess
        }
        assertTrue("merged HDFC Bank chat should open", opened)
        waitForText("credited to A/c XX9876", substring = true)
        screenshot("28-merged-sender")
        device.pressBack()

        // The custom tab holds the matching chat, which leaves Personal.
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("folder_tab").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("folder_tab").performScrollTo().performClick()
        waitForText("Sprint review", substring = true)
        screenshot("29-custom-tab")
        compose.onAllNodesWithText("Personal", substring = true)[0].performScrollTo().performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Sprint review", substring = true).fetchSemanticsNodes().isEmpty() }
        scenario?.close()

        // A locked tab stays covered until the screen lock opens it.
        shell("locksettings set-pin 1111")
        try {
            app.container.settings.setTabLocked("folder:$folderId", true)
            AppLock.onBackground()
            launchApp()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("folder_tab").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("folder_tab").performScrollTo().performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("tab_locked").fetchSemanticsNodes().isNotEmpty() }
            assertTrue(compose.onAllNodesWithText("Sprint review", substring = true).fetchSemanticsNodes().isEmpty())
            screenshot("30-locked-tab")
            compose.onNodeWithTag("unlock_tab").performClick()
            assertTrue("system unlock prompt should show", device.wait(Until.hasObject(By.text("Open locked tab")), 20_000))
            var unlocked = false
            repeat(4) {
                if (unlocked) return@repeat
                Thread.sleep(1_500)
                shell("input text 1111")
                shell("input keyevent 66")
                unlocked = runCatching {
                    compose.waitUntil(8_000) { compose.onAllNodesWithText("Sprint review", substring = true).fetchSemanticsNodes().isNotEmpty() }
                }.isSuccess
            }
            assertTrue("locked tab should open after entering the PIN", unlocked)
        } finally {
            app.container.settings.setTabLocked("folder:$folderId", false)
            shell("locksettings clear --old 1111")
        }
    }

    @Test fun landingTabSwipeActionsUndoSendAndPins() {
        val repository = app.container.messageRepository()
        val settings = app.container.settings
        val now = System.currentTimeMillis()
        runBlocking {
            repository.recordIncomingSms("+15550000771", "Swipe me to archive", now - 3_000)
            repository.recordIncomingSms("+15550000772", "Swipe me to read", now - 2_000)
            repository.recordIncomingSms("+15550000773", "Pin me please", now - 1_000)
            repository.recordIncomingSms("JM-AXISBK-T", "Rs 99.00 debited from A/c XX4444 to NETFLIX", now)
        }
        try {
            // Opens on the chosen tab, with tabs at the bottom.
            settings.setLandingTab("TRANSACTIONS")
            settings.setBottomTabs(true)
            launchApp()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("bottom_tabs").fetchSemanticsNodes().isNotEmpty() }
            waitForText("NETFLIX", substring = true)
            screenshot("31-bottom-tabs")
            compose.onNodeWithText("Personal").performClick()
            waitForText("Swipe me to archive")

            // Swipe right archives, swipe left marks read.
            compose.onNodeWithText("Swipe me to archive").performTouchInput { swipeRight() }
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Swipe me to archive").fetchSemanticsNodes().isEmpty() }
            val readThread = runBlocking { repository.threadIdFor("+15550000772") }
            compose.onNodeWithText("Swipe me to read").performTouchInput { swipeLeft() }
            compose.waitUntil(10_000) {
                runBlocking { repository.observeSortedInbox().first() }.first { it.threadId == readThread }.unreadCount == 0
            }

            // Pin from the long-press menu.
            compose.onNodeWithText("Pin me please").performTouchInput { longClick() }
            compose.onNodeWithText("Pin").performClick()
            waitForText("📌", substring = true)
            scenario?.close()
        } finally {
            settings.setLandingTab("PERSONAL")
            settings.setBottomTabs(false)
        }

        // Undo send: the text waits, Undo brings it back, and it never goes out.
        settings.setUndoSeconds(5)
        try {
            scenario = ActivityScenario.launch(threadIntent("+15550000773"))
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("composer").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("composer").performTextInput("Oops wrong chat")
            compose.onNodeWithTag("send").performClick()
            compose.waitUntil(3_000) { compose.onAllNodesWithTag("undo_send_row").fetchSemanticsNodes().isNotEmpty() }
            screenshot("32-undo-send")
            compose.onNodeWithTag("undo_send").performClick()
            waitForText("Oops wrong chat")
            Thread.sleep(6_000)
            assertTrue(messagesWithBody("Oops wrong chat") == 0)
            compose.onNodeWithTag("composer").performTextClearance()
            compose.onNodeWithTag("composer").performTextInput("Right chat this time")
            compose.onNodeWithTag("send").performClick()
            compose.waitUntil(30_000) { messagesWithBody("Right chat this time") > 0 }
        } finally {
            settings.setUndoSeconds(0)
        }
    }

    private fun messagesWithBody(body: String): Int =
        instrumentation.targetContext.contentResolver.query(
            Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms._ID), "${Telephony.Sms.BODY} = ?", arrayOf(body), null,
        )?.use { it.count } ?: 0

    @Test fun renewalsDeliveryNotificationAndCleanup() {
        val repository = app.container.messageRepository()
        val now = System.currentTimeMillis()
        val inTwoDays = java.time.LocalDate.now().plusDays(2)
            .format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yy", java.util.Locale.ENGLISH))
        runBlocking {
            repository.recordIncomingSms(
                "VM-HDFCBK",
                "UPI AutoPay: Rs 649.00 for Netflix will be debited from your A/c XX1234 on $inTwoDays. To cancel visit your UPI app.",
                now - 3_000,
            )
            repository.recordIncomingSms("AD-DELHVY", "Your Amazon order #408-7777777-1111111 is out for delivery today.", now - 2_000)
            repository.recordIncomingSms("VM-OTPSRV", "Your OTP is 551234. Do not share it with anyone.", now - 1_000)
            repository.recordIncomingSms("VM-OTPSRV", "Your OTP is 667812. Do not share it with anyone.", now)
            repository.markRead(repository.threadIdFor("VM-OTPSRV"))
        }

        // The parcel gets its own live notification on the Deliveries channel.
        val notifications = app.getSystemService(android.app.NotificationManager::class.java)
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline &&
            notifications.activeNotifications.none { it.notification.channelId == "deliveries" }
        ) Thread.sleep(250)
        assertTrue(notifications.activeNotifications.any { it.notification.channelId == "deliveries" })

        // The AutoPay renewal shows on Upcoming.
        assertTrue(runBlocking { app.container.insights.upcoming() }.any { it is Upcoming.RenewalDue })
        launchApp()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("more").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("more").performClick()
        compose.onNodeWithText("Upcoming bills and trips").performClick()
        compose.waitUntil(15_000) {
            runCatching { compose.onNodeWithTag("upcoming").performScrollToNode(hasText("Netflix", substring = true)) }.isSuccess
        }
        waitForText("Netflix", substring = true)
        screenshot("33-renewal")
        device.pressBack()

        // Clean up read codes in one go.
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("more").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("more").performClick()
        compose.onNodeWithText("Clean up").performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Delete", substring = true).fetchSemanticsNodes().size >= 1 &&
            compose.onAllNodesWithTag("otp_delete").fetchSemanticsNodes().isNotEmpty() &&
            runCatching { compose.onNodeWithTag("otp_delete").assertIsEnabled() }.isSuccess }
        screenshot("34-cleanup")
        compose.onNodeWithTag("otp_delete").performClick()
        compose.onNodeWithTag("cleanup_confirm").performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("cleanup_result").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(messagesWithBody("Your OTP is 551234. Do not share it with anyone.") == 0)
        assertTrue(messagesWithBody("Your OTP is 667812. Do not share it with anyone.") == 0)
    }

    @Test fun hindiInterface() {
        val localeManager = app.getSystemService(android.app.LocaleManager::class.java)
        val repository = app.container.messageRepository()
        runBlocking { repository.recordIncomingSms("JD-SBIINB", "आपके खाते XX1234 से रु.500.00 डेबिट किए गए हैं। उपलब्ध शेष रु.9,500.00", System.currentTimeMillis()) }
        try {
            instrumentation.runOnMainSync { localeManager.applicationLocales = android.os.LocaleList.forLanguageTags("hi") }
            launchApp()
            compose.waitUntil(15_000) { compose.onAllNodesWithText("निजी", substring = true).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodesWithText("लेनदेन", substring = true)[0].performClick()
            waitForText("डेबिट", substring = true)
            screenshot("35-hindi")
            scenario?.close()
        } finally {
            instrumentation.runOnMainSync { localeManager.applicationLocales = android.os.LocaleList.getEmptyLocaleList() }
        }
    }

    private fun threadIntent(address: String): android.content.Intent {
        val threadId = runBlocking { app.container.messageRepository().threadIdFor(address) }
        return android.content.Intent(app, MainActivity::class.java)
            .setAction(MainActivity.ACTION_VIEW_THREAD)
            .putExtra(MainActivity.EXTRA_THREAD_ID, threadId)
            .putExtra(MainActivity.EXTRA_ADDRESS, address)
    }

    @Test fun encryptedBackupHiddenChatsAndAppLock() {
        val repository = app.container.messageRepository()
        val address = "+15550004242"
        runBlocking { repository.recordIncomingSms(address, "Secret plans for Friday", System.currentTimeMillis()) }

        // Encrypted backup: unreadable without the password, restorable with it.
        val file = java.io.File(app.cacheDir, "encrypted-backup.json").apply { delete(); createNewFile() }
        val uri = android.net.Uri.fromFile(file)
        runBlocking {
            app.container.backupManager.export(uri, "open sesame".toCharArray())
            assertTrue(BackupCrypto.isEncrypted(file.readBytes()))
            assertTrue(runCatching { app.container.backupManager.import(uri) }.exceptionOrNull() is PasswordRequiredException)
            assertTrue(runCatching { app.container.backupManager.import(uri, "nope".toCharArray()) }.exceptionOrNull() is WrongPasswordException)
            app.container.backupManager.import(uri, "open sesame".toCharArray())
        }

        // Hide and mute from the inbox's long-press menu.
        launchApp()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Personal", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Personal", substring = true).performScrollTo().performClick()
        waitForText("Secret plans", substring = true)
        compose.onNodeWithText("Secret plans", substring = true).performTouchInput { longClick() }
        compose.onNodeWithText("Mute").performClick()
        compose.onNodeWithText("Secret plans", substring = true).performTouchInput { longClick() }
        compose.onNodeWithText("Hide chat").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Secret plans", substring = true).fetchSemanticsNodes().isEmpty()
        }
        val threadId = runBlocking { repository.threadIdFor(address) }
        assertTrue(runBlocking { repository.flags(threadId) }.let { it.hidden && it.muted })
        compose.onNodeWithTag("more").performClick()
        compose.onNodeWithText("Hidden chats").performClick()
        waitForText("Secret plans", substring = true)
        screenshot("21-hidden-chats")
        scenario?.close()

        // App lock with a PIN: the app opens locked and unlocks with the screen lock.
        shell("locksettings set-pin 1111")
        try {
            app.container.settings.setAppLock(true)
            AppLock.lockNow()
            launchApp()
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("lock_screen").fetchSemanticsNodes().isNotEmpty() }
            // The system PIN pad can take a while to come up on a busy emulator, so wait
            // for it and type again if the first attempt landed before it took focus.
            assertTrue("system unlock prompt should show", device.wait(Until.hasObject(By.text("Unlock Sortbox")), 20_000))
            var unlocked = false
            repeat(4) {
                if (unlocked) return@repeat
                Thread.sleep(1_500)
                shell("input text 1111")
                shell("input keyevent 66")
                unlocked = runCatching {
                    compose.waitUntil(8_000) { compose.onAllNodesWithTag("more").fetchSemanticsNodes().isNotEmpty() }
                }.isSuccess
            }
            assertTrue("app should unlock after entering the PIN", unlocked)
        } finally {
            app.container.settings.setAppLock(false)
            shell("locksettings clear --old 1111")
        }
    }

    @Test fun archiveBlockAndSearch() {
        val repository = app.container.messageRepository()
        val now = System.currentTimeMillis()
        runBlocking {
            repository.recordIncomingSms("+15550003333", "Lunch tomorrow at the usual place?", now - 2_000)
            repository.recordIncomingSms("+15550004444", "Congrats you have won a free cruise, reply YES", now - 1_000)
        }
        launchApp()
        compose.onNodeWithText("Personal", substring = true).performScrollTo().performClick()

        // Archive: the conversation leaves the inbox and shows under Archived.
        waitForText("Lunch tomorrow", substring = true)
        compose.onNodeWithText("Lunch tomorrow", substring = true).performTouchInput { longClick() }
        compose.onNodeWithText("Archive").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Lunch tomorrow", substring = true).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("more").performClick()
        compose.onNodeWithText("Archived", substring = true).performClick()
        waitForText("Lunch tomorrow", substring = true)
        screenshot("10-archived")
        device.pressBack()

        // Block: the sender's conversation moves to Spam.
        waitForText("free cruise", substring = true)
        compose.onNodeWithText("free cruise", substring = true).performTouchInput { longClick() }
        compose.onNodeWithText("Block sender").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("free cruise", substring = true).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("more").performClick()
        compose.onNodeWithText("Spam", substring = true).performClick()
        waitForText("free cruise", substring = true)
        screenshot("11-spam")
        device.pressBack()

        // Search finds text in any conversation, archived ones included.
        compose.onNodeWithTag("search").performClick()
        compose.onNodeWithTag("search_field").performTextInput("usual place")
        waitForText("Lunch tomorrow", substring = true)
        screenshot("12-search")
    }

    @Test fun backupAndRestoreRoundTrip() {
        val repository = app.container.messageRepository()
        val backup = app.container.backupManager
        val address = "+15550005555"
        runBlocking {
            repository.recordIncomingSms(address, "Remember to back me up", System.currentTimeMillis())
            repository.addBlockedKeyword("restorecheck")
        }
        val file = java.io.File(instrumentation.targetContext.cacheDir, "backup-test.json")
        val uri = android.net.Uri.fromFile(file)
        val exported = runBlocking { backup.export(uri) }
        assertTrue("Export should include messages", exported > 0)

        // Delete the conversation, then restore it from the file.
        runBlocking { repository.deleteThread(repository.threadIdFor(address)) }
        assertTrue(messagesFrom(address) == 0)
        val result = runBlocking { backup.import(uri) }
        assertTrue("The deleted message should come back", messagesFrom(address) == 1)
        assertTrue("Nothing else should be duplicated", result.messagesAdded == 1)

        // Restoring the same file again adds nothing.
        assertTrue(runBlocking { backup.import(uri) }.messagesAdded == 0)
    }

    private fun messagesFrom(address: String): Int {
        instrumentation.targetContext.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms._ID),
            "${Telephony.Sms.ADDRESS} = ?",
            arrayOf(address),
            null,
        )?.use { return it.count }
        return 0
    }

    @Test fun sendsATextFromNewMessage() {
        launchApp()
        compose.onNodeWithTag("new_message").performClick()
        compose.onNodeWithTag("recipient").performTextInput(EMULATOR_NUMBER)
        compose.onNodeWithText("Send to $EMULATOR_NUMBER").performClick()
        // Opening the thread looks up its id off the main thread first.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("composer").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("composer").performTextInput("Hello from CI")
        screenshot("07-compose")
        compose.onNodeWithTag("send").performClick()

        // The emulator's modem reports back on its own, so the text should leave the outbox.
        compose.waitUntil(30_000) {
            compose.onAllNodesWithText("· Sent", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("· Delivered", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                compose.onAllNodesWithText("Not sent", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        screenshot("08-sent")
        assertTrue(
            "Message should be marked sent, not failed",
            compose.onAllNodesWithText("Not sent", substring = true).fetchSemanticsNodes().isEmpty(),
        )
        assertTrue("Message should be stored as sent", sentMessageCount("Hello from CI") == 1)

        // A text to the emulator's own number loops back as an incoming message. Not every
        // emulator image does this, so it's logged rather than asserted.
        val looped = runCatching {
            compose.waitUntil(20_000) {
                compose.onAllNodesWithText("Hello from CI").fetchSemanticsNodes().size >= 2
            }
        }.isSuccess
        Log.i(TAG, "Loopback message received: $looped")
        screenshot("09-conversation")
    }

    /** Launches the app and waits until its first screen is composed and can be queried. */
    private fun launchApp() {
        launchApp()
        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            val ready = runCatching {
                compose.onAllNodesWithTag("more").fetchSemanticsNodes().isNotEmpty() ||
                    compose.onAllNodesWithTag("lock_screen").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
            if (ready) return
            Thread.sleep(250)
        }
    }

    /** Opens the overflow menu and taps [text], retrying if the menu was still animating in. */
    private fun openMenuItem(text: String) {
        repeat(3) {
            compose.waitUntil(10_000) { compose.onAllNodesWithTag("more").fetchSemanticsNodes().isNotEmpty() }
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()) compose.onNodeWithTag("more").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            compose.onNodeWithText(text).performClick()
            val closed = runCatching {
                val probe = if (text == "Archived") "Spam" else "Archived"
                compose.waitUntil(3_000) { compose.onAllNodesWithText(probe).fetchSemanticsNodes().isEmpty() }
            }.isSuccess
            if (closed) return
        }
    }

    private fun waitForText(text: String, substring: Boolean = false) {
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** What is on screen and the SMS role state, so a CI failure explains itself in the log. */
    private fun describeScreen(): String {
        val out = java.io.ByteArrayOutputStream()
        runCatching { device.dumpWindowHierarchy(out) }
        val labels = Regex("""(?:text|content-desc)="([^"]+)"""").findAll(out.toString())
            .map { it.groupValues[1] }.toList()
        return "Setup: $setupLog\nSMS role holders: ${shell("cmd role get-role-holders android.app.role.SMS").trim()}" +
            "\nActivity state: ${scenario?.state}" +
            "\nOn screen (package ${device.currentPackageName}): $labels"
    }

    private fun sentMessageCount(body: String): Int {
        val resolver = instrumentation.targetContext.contentResolver
        resolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms._ID),
            "${Telephony.Sms.BODY} = ? AND ${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_SENT}",
            arrayOf(body),
            null,
        )?.use { return it.count }
        return 0
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        Thread.sleep(500)
        shell("screencap -p $SHOTS_DIR/$name.png")
    }

    companion object {
        private const val TAG = "MessagingSmokeTest"
        private const val SHOTS_DIR = "/data/local/tmp/sortbox-shots"

        /** The number of an emulator on the default console port 5554. */
        private const val EMULATOR_NUMBER = "15555215554"

        private var setupLog = ""

        @BeforeClass @JvmStatic fun makeDefaultSmsApp() {
            val pkg = InstrumentationRegistry.getInstrumentation().targetContext.packageName
            setupLog = listOf(
                "mkdir -p $SHOTS_DIR",
                "cmd role add-role-holder android.app.role.SMS $pkg",
                "pm grant $pkg android.permission.POST_NOTIFICATIONS",
                "pm grant $pkg android.permission.READ_CONTACTS",
                "pm grant $pkg android.permission.READ_PHONE_STATE",
            ).joinToString("; ") { "$it -> '${shell(it).trim()}'" }
        }

        private fun shell(command: String): String {
            val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
            return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
        }
    }
}
