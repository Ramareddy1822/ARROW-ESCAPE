package com.sr.arrowescape

import com.sr.arrowescape.engine.DifficultyEvaluator
import com.sr.arrowescape.engine.PuzzleGenerator
import com.sr.arrowescape.engine.PuzzleSolver
import com.sr.arrowescape.engine.PuzzleValidator
import com.sr.arrowescape.i18n.AppLanguage
import com.sr.arrowescape.i18n.AppStrings
import com.sr.arrowescape.model.DifficultyTier
import com.sr.arrowescape.model.MoveRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PuzzleEngineTest {

    @Test
    fun level1IsPlayableAndSolvable() {
        val board = PuzzleGenerator.generatePuzzle(level = 1)
        assertTrue("Level 1 must have arrows", board.arrows.isNotEmpty())
        assertEquals(DifficultyTier.BEGINNER, board.tier)
        val validation = PuzzleValidator.validate(board)
        assertTrue("Level 1 must pass PuzzleValidator: ${validation.reasons}", validation.isValid)
        assertEquals(board.arrows.size, validation.solutionOrder!!.size)
    }

    @Test
    fun infiniteProgressionAt1_100_1000_10000_15000Plus() {
        val testLevels = listOf(
            1, 10, 30, 60, 100, 250, 500, 1000, 5000, 10000, 15000, 25000
        )

        for (lvl in testLevels) {
            val board = PuzzleGenerator.generatePuzzle(level = lvl)
            assertTrue("Level $lvl must have arrows", board.arrows.isNotEmpty())
            val validation = PuzzleValidator.validate(
                board = board,
                enforceDifficulty = false,
                enforceDuplicateCheck = false
            )
            assertTrue("Level $lvl failed validation: ${validation.reasons}", validation.isValid)
        }

        // Milestone flags
        assertTrue(PuzzleGenerator.isMilestoneLevel(100))
        assertTrue(PuzzleGenerator.isMilestoneLevel(250))
        assertTrue(PuzzleGenerator.isMilestoneLevel(500))
        assertTrue(PuzzleGenerator.isMilestoneLevel(1000))
        assertTrue(PuzzleGenerator.isMilestoneLevel(5000))
        assertTrue(PuzzleGenerator.isMilestoneLevel(10000))
        assertTrue(PuzzleGenerator.isMilestoneLevel(15000))
        assertFalse(PuzzleGenerator.isMilestoneLevel(101))
    }

    @Test
    fun difficultyClassificationScalesWithComplexity() {
        val easyBoard = PuzzleGenerator.generatePuzzle(level = 2)
        val expertBoard = PuzzleGenerator.generatePuzzle(level = 120)
        val easyMetrics = DifficultyEvaluator.evaluate(easyBoard)
        val expertMetrics = DifficultyEvaluator.evaluate(expertBoard)

        assertTrue(
            "Expert complexity (${expertMetrics.solutionComplexityScore}) should exceed Beginner (${easyMetrics.solutionComplexityScore})",
            expertMetrics.solutionComplexityScore > easyMetrics.solutionComplexityScore
        )
        assertTrue(
            "Expert dependency depth (${expertMetrics.dependencyDepth}) should exceed Beginner (${easyMetrics.dependencyDepth})",
            expertMetrics.dependencyDepth > easyMetrics.dependencyDepth
        )
    }

    @Test
    fun collisionDetectionAndUndoRestartInvariants() {
        val board = PuzzleGenerator.generatePuzzle(level = 45)
        val active = board.arrows.toMutableList()
        val undoStack = mutableListOf<MoveRecord>()

        // Verify blocked arrows actually have a blocker and clear arrows do not
        val escapable = PuzzleSolver.findEscapableArrows(active, board.gridRows, board.gridCols)
        assertTrue(escapable.isNotEmpty())
        val blocked = active.filter { it !in escapable }
        for (b in blocked) {
            assertNotNull("Blocked arrow must have a blocking arrow", PuzzleSolver.findBlockingArrow(b, active, board.gridRows, board.gridCols))
        }

        // Remove 3 arrows via valid moves, then Undo all 3 and verify exact restoration
        val originalSnapshot = active.toList()
        repeat(minOf(3, active.size)) {
            val next = PuzzleSolver.findEscapableArrows(active, board.gridRows, board.gridCols).first()
            active.removeAll { it.id == next.id }
            undoStack.add(MoveRecord(next))
        }
        while (undoStack.isNotEmpty()) {
            active.add(undoStack.removeAt(undoStack.lastIndex).arrow)
        }
        assertEquals(originalSnapshot.map { it.id }.toSet(), active.map { it.id }.toSet())

        // Restart restores full original board
        val restarted = board.arrows.toList()
        assertEquals(originalSnapshot, restarted)
    }

    @Test
    fun duplicateDetectionRejectsRepeatedSignature() {
        val board = PuzzleGenerator.generatePuzzle(level = 25)
        val sig = board.layoutSignature()
        val res = PuzzleValidator.validate(board, recentSignatures = setOf(sig), enforceDuplicateCheck = true)
        assertFalse("Validator must reject duplicate layout signature", res.isValid)
        assertTrue(res.reasons.any { it.contains("Duplicate", ignoreCase = true) })
    }

    @Test
    fun dailyPuzzleIsDeterministicForSameDateAndDiffersAcrossDates() {
        val day1A = PuzzleGenerator.generateDailyPuzzle("2026-12-19", gameVersion = 1)
        val day1B = PuzzleGenerator.generateDailyPuzzle("2026-12-19", gameVersion = 1)
        val day2 = PuzzleGenerator.generateDailyPuzzle("2026-12-20", gameVersion = 1)

        assertEquals(day1A.seed, day1B.seed)
        assertEquals(day1A.arrows, day1B.arrows)
        assertNotEquals(day1A.seed, day2.seed)
        assertNotEquals(day1A.arrows, day2.arrows)
        assertTrue(PuzzleValidator.validate(day1A, enforceDifficulty = false).isValid)
    }

    @Test
    fun rectangularAndLargeBoardsUpTo90x90GenerateSolvablePuzzles() {
        val sizes = listOf(9 to 4, 4 to 9, 8 to 9, 9 to 8, 9 to 9, 15 to 10, 20 to 20, 45 to 45, 90 to 90)
        for ((rows, cols) in sizes) {
            val board = PuzzleGenerator.generatePuzzle(
                level = 150,
                gridRowsOverride = rows,
                gridColsOverride = cols
            )
            assertEquals(rows, board.gridRows)
            assertEquals(cols, board.gridCols)
            assertTrue(PuzzleValidator.validate(board, enforceDifficulty = false).isValid)

            val coveredCells = board.arrows.sumOf { it.cells.size }
            val coverage = coveredCells.toDouble() / (rows * cols).toDouble()
            assertTrue(
                "Board ${rows}x${cols} coverage ($coverage) should cover most dots",
                coverage >= 0.70
            )
        }
    }

    @Test
    fun irregularRowDotProfileGeneratesValidDenseSolvablePuzzle() {
        val profile = listOf(9, 8, 6, 7, 1, 4, 5, 5, 3, 2, 5, 7, 4, 8, 8, 4)
        val board = PuzzleGenerator.generatePuzzle(
            level = 1,
            rowDotCountsOverride = profile
        )
        assertEquals(profile.size, board.gridRows)
        assertEquals(9, board.gridCols)
        assertTrue(PuzzleValidator.validate(board, enforceDifficulty = false).isValid)
    }

    @Test
    fun seedReproducibilityProducesIdenticalPuzzle() {
        val boardA = PuzzleGenerator.generatePuzzle(level = 245)
        val boardB = PuzzleGenerator.generatePuzzle(level = 245, seedOverride = boardA.seed)
        assertEquals(boardA.gridRows, boardB.gridRows)
        assertEquals(boardA.gridCols, boardB.gridCols)
        assertEquals(boardA.arrows, boardB.arrows)
    }

    @Test
    fun allIndianLanguagesProvideCoreTranslations() {
        val previous = AppStrings.currentLanguage
        try {
            val keys = listOf(
                "app_title", "infinite_adventure", "endless_challenge", "daily_puzzle",
                "settings", "language", "score", "mistakes", "next_level", "press_back_exit"
            )
            assertEquals(15, AppLanguage.entries.size)
            for (lang in AppLanguage.entries) {
                AppStrings.currentLanguage = lang
                for (key in keys) {
                    val value = AppStrings.get(key)
                    assertTrue("Missing translation for $lang/$key", value.isNotBlank() && value != key)
                }
                assertTrue(AppStrings.get("level_n", 42).contains("42"))
            }
        } finally {
            AppStrings.currentLanguage = previous
        }
    }

    @Test
    fun largeSelectedRowsAdaptMaxArrowLength() {
        val board90 = PuzzleGenerator.generatePuzzle(
            level = 1,
            gridRowsOverride = 90,
            gridColsOverride = 90
        )
        assertTrue(PuzzleValidator.validate(board90, enforceDifficulty = false).isValid)
        val maxLen90 = board90.arrows.maxOf { it.cells.size }
        assertTrue("Expected 90x90 max arrow length > 15, got $maxLen90", maxLen90 > 15)

        val board200 = PuzzleGenerator.generatePuzzle(
            level = 1,
            gridRowsOverride = 200,
            gridColsOverride = 200
        )
        assertTrue(PuzzleValidator.validate(board200, enforceDifficulty = false).isValid)
        val maxLen200 = board200.arrows.maxOf { it.cells.size }
        assertTrue("Expected 200x200 max arrow length > $maxLen90, got $maxLen200", maxLen200 > maxLen90)
        val centerCells = board200.arrows.sumOf { arrow ->
            arrow.cells.count { it.row in 75..124 && it.col in 75..124 }
        }
        assertTrue("Expected dense center in 200x200 (got $centerCells / 2500)", centerCells >= 1800)

        for (salt in listOf(111L, 222L, 333L, 444L, 555L)) {
            val b = PuzzleGenerator.generatePuzzle(
                level = 1,
                gridRowsOverride = 200,
                gridColsOverride = 200,
                seedOverride = PuzzleGenerator.computeSeedForLevel(1, salt)
            )
            val c = b.arrows.sumOf { arrow ->
                arrow.cells.count { it.row in 75..124 && it.col in 75..124 }
            }
            assertTrue("Expected dense center for salt=$salt (got $c / 2500, arrows=${b.arrows.size})", c >= 1800)
        }
    }

    @Test
    fun findBestHintReturnsValidEscapableArrowOnLargeBoard() {
        val board = PuzzleGenerator.generatePuzzle(
            level = 1,
            gridRowsOverride = 90,
            gridColsOverride = 90
        )
        val hint = PuzzleSolver.findBestHint(board.arrows, board.gridRows, board.gridCols)
        assertNotNull(hint)
        assertTrue(PuzzleSolver.isArrowClear(hint!!, board.arrows, board.gridRows, board.gridCols))
    }
}
