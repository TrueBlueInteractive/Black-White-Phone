/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.domain

internal object FeedReflection {
    const val passage = "Reels have no natural stopping point. As soon as one ends, another is ready. " +
        "The algorithm learns from what I watch, replay and skip, then uses those signals to keep me scrolling. " +
        "Every time I reach for my phone to fill a quiet moment, I practice that habit. " +
        "A few minutes can turn into time I meant to spend sleeping, moving or talking to someone I care about. " +
        "If I turn off this block, the feed will keep offering me another video. " +
        "I am choosing to let it back in, and I will have to decide when to stop."

    // Allow word suggestions and corrections while rejecting a whole passage inserted in one edit.
    fun acceptsEdit(before: String, after: String): Boolean {
        val prefix = before.commonPrefixWith(after).length
        val suffix = before.commonSuffixWith(after).length.coerceAtMost(before.length - prefix)
        return after.length - prefix - suffix <= 24
    }

    enum class Mark { PLAIN, MATCH, ERROR }

    data class Progress(val reference: List<Mark>, val typed: List<Mark>, val next: Int, val firstError: Int?) {
        val hasErrors get() = firstError != null
        val complete = !hasErrors && next == passage.length
    }

    // Preserve original offsets for highlighting. Only word boundaries matter between letters.
    private class Normalized(raw: String) {
        val offsets = mutableListOf<Int>()
        val text = buildString {
            for ((index, c) in raw.withIndex()) {
                if (!c.isLetterOrDigit()) continue
                if (offsets.isNotEmpty() && index > offsets.last() + 1) {
                    append(' ')
                    offsets.add(offsets.last() + 1)
                }
                offsets.add(index)
                append(c.lowercaseChar())
            }
        }
    }

    private val target = Normalized(passage)

    fun progress(input: String): Progress {
        val draft = Normalized(input)
        val reference = MutableList(passage.length) { Mark.PLAIN }
        val typed = MutableList(input.length) { Mark.PLAIN }
        val common = target.text.commonPrefixWith(draft.text).length
        for (i in 0 until common) {
            reference[target.offsets[i]] = Mark.MATCH
            typed[draft.offsets[i]] = Mark.MATCH
        }

        val firstError = draft.offsets.getOrNull(common)
        val consumed = if (firstError == null) common else alignSuffix(common, draft, reference, typed)
        val next = if (target.text.getOrNull(consumed) == ' ') consumed + 1 else consumed
        return Progress(reference, typed, target.offsets.getOrNull(next) ?: passage.length, firstError)
    }

    // Find the closest prefix by edit distance so a skipped or extra letter doesn't turn every later word red.
    private fun alignSuffix(common: Int, draft: Normalized, reference: MutableList<Mark>, typed: MutableList<Mark>): Int {
        val expected = target.text.drop(common)
        val actual = draft.text.drop(common)
        // Bound the matrix even if someone keeps typing past the end. Matching more than twice
        // the input length would cost more deletions than marking the entire input incorrect.
        val rows = minOf(actual.length, target.text.length)
        for (i in rows until actual.length) typed[draft.offsets[common + i]] = Mark.ERROR
        val cols = minOf(expected.length, rows * 2)
        val cost = Array(rows + 1) { IntArray(cols + 1) }
        for (j in 0..cols) cost[0][j] = j
        for (i in 1..rows) {
            cost[i][0] = i
            for (j in 1..cols) {
                cost[i][j] = if (actual[i - 1] == expected[j - 1]) cost[i - 1][j - 1]
                    else 1 + minOf(cost[i - 1][j - 1], cost[i - 1][j], cost[i][j - 1])
            }
        }
        var j = minOf(rows, cols)
        for (candidate in 0..cols) if (cost[rows][candidate] < cost[rows][j]) j = candidate
        val consumed = common + j
        var i = rows
        while (i > 0 || j > 0) {
            val match = i > 0 && j > 0 && actual[i - 1] == expected[j - 1]
            when {
                match || i > 0 && j > 0 && cost[i][j] == cost[i - 1][j - 1] + 1 -> {
                    val mark = if (match) Mark.MATCH else Mark.ERROR
                    typed[draft.offsets[common + --i]] = mark
                    reference[target.offsets[common + --j]] = mark
                }
                i > 0 && cost[i][j] == cost[i - 1][j] + 1 ->
                    typed[draft.offsets[common + --i]] = Mark.ERROR
                else -> reference[target.offsets[common + --j]] = Mark.ERROR
            }
        }
        return consumed
    }
}
