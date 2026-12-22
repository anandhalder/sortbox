package app.sortbox.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldersAndBrandsTest {
    @Test
    fun namesBrandsAcrossDltVariants() {
        assertEquals("HDFC Bank", Brands.nameFor("VM-HDFCBK"))
        assertEquals("HDFC Bank", Brands.nameFor("AD-HDFCBK-S"))
        assertEquals("Swiggy", Brands.nameFor("JD-SWIGGY-P"))
        assertNull(Brands.nameFor("+919876543210"))
        assertEquals(Brands.mergeKey("VM-HDFCBK"), Brands.mergeKey("JM-HDFCBK-T"))
        assertNull(Brands.mergeKey("+919876543210"))
        assertNull(Brands.mergeKey("+911111111111,+912222222222"))
    }

    @Test
    fun matchesFolderRules() {
        val school = Folder(1, "School", listOf(FolderRule(RuleType.KEYWORD, "parent-teacher"), FolderRule(RuleType.SENDER, "DPSSCH")))
        val work = Folder(2, "Work", listOf(FolderRule(RuleType.REGEX, """\b(standup|sprint)\b""")))
        val folders = listOf(school, work)
        assertEquals(school, FolderMatcher.folderFor(folders, "VM-DPSSCH-S", "Holiday tomorrow"))
        assertEquals(school, FolderMatcher.folderFor(folders, "+919876543210", "Parent-Teacher meeting on Saturday"))
        assertEquals(work, FolderMatcher.folderFor(folders, "+919876543210", "Sprint review moved to 4pm"))
        assertNull(FolderMatcher.folderFor(folders, "+919876543210", "Dinner?"))
        assertFalse(FolderMatcher.matches(FolderRule(RuleType.REGEX, "(unclosed"), "x", "anything"))
        assertTrue(FolderMatcher.matches(FolderRule(RuleType.SENDER, "+91 98765 43210"), "09876543210", "hi"))
    }
}
