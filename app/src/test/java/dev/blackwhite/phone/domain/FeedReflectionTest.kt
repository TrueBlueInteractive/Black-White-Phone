/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

import dev.blackwhite.phone.domain.FeedReflection.Mark
import org.junit.Assert.*
import org.junit.Test

class FeedReflectionTest {
    private val passage = FeedReflection.passage

    @Test fun requiresTheWholePassageWithoutExtraWords() {
        val empty = FeedReflection.progress("")
        assertFalse(empty.complete)
        assertFalse(empty.hasErrors)
        assertEquals(0, empty.next)
        assertTrue(empty.reference.all { it == Mark.PLAIN })
        assertTrue(empty.typed.isEmpty())

        assertFalse(FeedReflection.progress(passage.dropLast(2)).complete)
        assertFalse(FeedReflection.progress(passage.substringAfter(' ')).complete)
        val extra = FeedReflection.progress("$passage again")
        assertFalse(extra.complete)
        assertTrue(extra.hasErrors)
        assertTrue(extra.typed.takeLast(5).all { it == Mark.ERROR })
        assertFalse(Mark.ERROR in extra.reference)

        val done = FeedReflection.progress(passage)
        assertTrue(done.complete)
        assertFalse(done.hasErrors)
        assertEquals(passage.length, done.next)
        assertEquals(done.reference, done.typed)
    }

    @Test fun capitalizationPunctuationAndExtraWhitespacePreserveOriginalHighlightOffsets() {
        val plain = passage.lowercase().replace(",", "").replace(".", "").replace(" ", "   \n")
        val draft = "  “$plain”  "
        val result = FeedReflection.progress(draft)
        assertTrue(result.complete)
        assertEquals(passage.length, result.reference.size)
        assertEquals(draft.length, result.typed.size)
        assertTrue(result.typed.take(3).all { it == Mark.PLAIN })
        assertTrue(result.typed.takeLast(3).all { it == Mark.PLAIN })
        for (i in draft.indices) {
            if (draft[i].isLetter()) assertEquals(Mark.MATCH, result.typed[i])
        }
        assertFalse(FeedReflection.progress(passage.replaceFirst("Reels have", "Reelshave")).complete)
    }

    @Test fun partialWordHighlightsOnlyMatchedLettersAndTracksTheNextLetter() {
        val draft = "reels have no nat"
        val result = FeedReflection.progress(draft)
        assertFalse(result.complete)
        assertFalse(result.hasErrors)
        assertEquals(draft.length, result.next)
        assertTrue(result.typed.all { it == Mark.MATCH })
        assertEquals(result.typed, result.reference.take(draft.length))
        assertTrue(result.reference.drop(draft.length).all { it == Mark.PLAIN })
        assertEquals(passage.indexOf("have"), FeedReflection.progress("Reels").next)
    }

    @Test fun correctingASingleTypoClearsBothErrorHighlights() {
        val draft = passage.replaceFirst("Reels", "Reexs")
        val typo = FeedReflection.progress(draft)
        assertFalse(typo.complete)
        assertTrue(typo.hasErrors)
        assertEquals(listOf(3), typo.typed.indices.filter { typo.typed[it] == Mark.ERROR })
        assertEquals(typo.typed, typo.reference)
        assertEquals(Mark.MATCH, typo.typed[4])
        val corrected = FeedReflection.progress(draft.replaceFirst('x', 'l'))
        assertTrue(corrected.complete)
        assertNull(corrected.firstError)
        assertEquals(Mark.MATCH, corrected.typed[3])
        assertEquals(Mark.MATCH, corrected.reference[3])
    }

    @Test fun missingLetterMarksOnlyTheReferenceAndLaterLettersStillMatch() {
        val result = FeedReflection.progress("Rees have no")
        assertEquals(3, result.firstError)
        assertFalse(result.complete)
        assertTrue(result.hasErrors)
        assertEquals(Mark.ERROR, result.reference[3])
        assertTrue(result.typed.all { it == Mark.MATCH })
        assertTrue(result.reference.slice(4..12).all { it == Mark.MATCH })
        assertEquals(passage.indexOf("natural"), result.next)
    }

    @Test fun insertedLetterMarksOnlyTheDraftAndLaterLettersStillMatch() {
        val draft = "Reexls have no"
        val result = FeedReflection.progress(draft)
        assertFalse(result.complete)
        assertTrue(result.hasErrors)
        assertEquals(Mark.ERROR, result.typed[3])
        assertTrue(result.typed.drop(4).all { it == Mark.MATCH })
        assertTrue(result.reference.take(13).all { it == Mark.MATCH })
        assertEquals(passage.indexOf("natural"), result.next)
    }

    @Test fun findMovesToTheFirstErrorInTheOriginalInput() {
        val draft = "   reels   haVe,   no natxral stopping poimt"
        val first = FeedReflection.progress(draft)
        assertEquals(draft.indexOf('x'), first.firstError)
        val fixed = draft.replace('x', 'u')
        assertEquals(fixed.lastIndexOf('m'), FeedReflection.progress(fixed).firstError)
    }

    @Test fun bulkInsertionIsRejectedButTypingSuggestionsAndCorrectionsWork() {
        assertFalse(FeedReflection.acceptsEdit("", passage))
        assertFalse(FeedReflection.acceptsEdit(passage.take(10), passage))
        assertFalse(FeedReflection.acceptsEdit("x".repeat(passage.length), passage))
        assertFalse(FeedReflection.acceptsEdit("Reels stop.", passage))
        assertTrue(FeedReflection.acceptsEdit("", passage.take(24)))
        assertFalse(FeedReflection.acceptsEdit("", passage.take(25)))
        var before = ""
        for (word in passage.split(' ')) {
            val next = if (before.isEmpty()) word else "$before $word"
            assertTrue(FeedReflection.acceptsEdit(before, next))
            before = next
        }
        assertTrue(FeedReflection.acceptsEdit(passage, ""))
        assertTrue(FeedReflection.acceptsEdit(passage.replace("algorithm", "algoritm"), passage))
    }
}
