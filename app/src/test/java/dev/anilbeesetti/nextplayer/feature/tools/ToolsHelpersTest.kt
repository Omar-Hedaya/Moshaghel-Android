package dev.anilbeesetti.nextplayer.feature.tools

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolsHelpersTest {
    @Test
    fun batchRenamerAppliesPrefixSuffixReplaceAndNumbering() {
        val result = BatchRenamerHelper.previewNewName(
            originalFileName = "old_lecture.mp4",
            index = 2,
            rule = BatchRenameRule(
                prefix = "CS_",
                suffix = "_final",
                replaceFrom = "old_",
                replaceTo = "new_",
                addNumbering = true,
            ),
        )
        assertEquals(
            "03_CS_new_lecture_final.mp4",
            result,
        )
    }

    @Test
    fun autoFolderRulesMatchKeywordCaseInsensitively() {
        val rules = listOf(
            AutoFolderRule(
                id = "1",
                keyword = "physics",
                targetFolder = "College/Physics",
            ),
        )
        assertEquals(
            "College/Physics",
            AutoFolderRulesStore.matchTargetFolder(
                fileName = "Lecture_01_PHYSICS.mp4",
                rules = rules,
            ),
        )
        assertNull(
            AutoFolderRulesStore.matchTargetFolder(
                fileName = "Movie.mp4",
                rules = rules,
            ),
        )
    }

    @Test
    fun duplicateFinderMatchesIdenticalFilesByPartialHash() {
        val a = File.createTempFile("dup_a_", ".mp4")
        val b = File.createTempFile("dup_b_", ".mp4")
        try {
            val content = "moshaghel-duplicate-check".repeat(100)
            a.writeText(content)
            b.writeText(content)
            assertEquals(
                DuplicateFinderHelper.partialSha256(a),
                DuplicateFinderHelper.partialSha256(b),
            )
        } finally {
            a.delete()
            b.delete()
        }
    }
}
