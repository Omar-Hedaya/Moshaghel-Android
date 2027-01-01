package dev.anilbeesetti.nextplayer.feature.videopicker.moshaghel

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryTools2Test {
    @Test
    fun naturalSortOrdersNumericTokensCorrectly() {
        val items = listOf(
            "Lecture 10",
            "Lecture 2",
            "Lecture 1",
            "Lecture 20",
        )
        assertEquals(
            listOf(
                "Lecture 1",
                "Lecture 2",
                "Lecture 10",
                "Lecture 20",
            ),
            items.sortedWith(NaturalNumericComparator),
        )
    }
}
