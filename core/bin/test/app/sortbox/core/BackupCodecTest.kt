package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupCodecTest {
    private val sample = Backup(
        exportedAt = 1_766_000_000_000,
        messages = listOf(
            BackupMessage("+919800000001", "Hi there ₹500 \"quoted\"\nnew line", 1_000, 1, read = false),
            BackupMessage("VM-HDFCBK", "Rs 100 debited", 2_000, 1),
        ),
        rules = listOf(BackupRule("HDFCBK", Category.TRANSACTIONS)),
        blockedSenders = listOf(BackupBlockedSender("9800000002", "Spammer")),
        blockedKeywords = listOf("lottery"),
    )

    @Test fun roundTrips() {
        assertEquals(sample, BackupCodec.decode(BackupCodec.encode(sample)))
    }

    @Test fun ignoresFieldsFromNewerMinorVersions() {
        val text = """{"version":1,"exportedAt":5,"futureField":true,"messages":[]}"""
        assertEquals(Backup(exportedAt = 5), BackupCodec.decode(text))
    }

    @Test fun rejectsOtherFilesAndNewerVersions() {
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.decode("hello") }
        assertThrows(IllegalArgumentException::class.java) {
            BackupCodec.decode("""{"version":99,"exportedAt":5}""")
        }
    }

    @Test fun importSkipsMessagesAlreadyOnThePhone() {
        val existing = setOf(sample.messages[0].dedupeKey)
        assertEquals(listOf(sample.messages[1]), BackupCodec.newMessages(sample, existing))
        val twice = sample.copy(messages = sample.messages + sample.messages)
        assertEquals(2, BackupCodec.newMessages(twice, emptySet()).size)
    }
}
