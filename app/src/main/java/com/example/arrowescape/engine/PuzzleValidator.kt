package com.example.arrowescape.engine

import com.example.arrowescape.model.DifficultyMetrics
import com.example.arrowescape.model.DifficultyTier
import com.example.arrowescape.model.PuzzleBoard
import kotlin.math.abs

data class ValidationResult(
    val isValid: Boolean,
    val reasons: List<String>,
    val solutionOrder: List<Int>?,
    val metrics: DifficultyMetrics
)

object PuzzleValidator {

    fun validate(
        board: PuzzleBoard,
        recentSignatures: Set<Long> = emptySet(),
        enforceDifficulty: Boolean = true,
        enforceDuplicateCheck: Boolean = true
    ): ValidationResult {
        val reasons = ArrayList<String>()

        // 1. Valid arrow geometry
        if (board.arrows.isEmpty()) {
            reasons.add("Empty board has no arrows")
        } else {
            val seenIds = HashSet<Int>(board.arrows.size)
            val occupiedCells = HashSet<Pair<Int, Int>>()
            for (arrow in board.arrows) {
                if (!seenIds.add(arrow.id)) {
                    reasons.add("Duplicate arrow id ${arrow.id}")
                }
                if (arrow.cells.isEmpty()) {
                    reasons.add("Arrow ${arrow.id} has empty cell path")
                    continue
                }
                for (i in arrow.cells.indices) {
                    val cell = arrow.cells[i]
                    if (!board.isCellActive(cell.row, cell.col)) {
                        reasons.add("Arrow ${arrow.id} cell (${cell.row},${cell.col}) is outside active grid")
                    }
                    if (!occupiedCells.add(cell.row to cell.col)) {
                        reasons.add("Overlapping cell (${cell.row},${cell.col}) on arrow ${arrow.id}")
                    }
                    if (i > 0) {
                        val prev = arrow.cells[i - 1]
                        val dist = abs(cell.row - prev.row) + abs(cell.col - prev.col)
                        if (dist != 1) {
                            reasons.add("Non-orthogonal step on arrow ${arrow.id}")
                        }
                    }
                }
                if (arrow.cells.size >= 2) {
                    val neck = arrow.cells[arrow.cells.size - 2]
                    val head = arrow.head
                    if (head.row - neck.row != arrow.direction.dr || head.col - neck.col != arrow.direction.dc) {
                        reasons.add("Arrow ${arrow.id} neck is not collinear with head direction")
                    }
                }

                // 2. Valid collision detection (no self-blocking forward ray)
                var r = arrow.head.row + arrow.direction.dr
                var c = arrow.head.col + arrow.direction.dc
                while (r in 0 until board.gridRows && c in 0 until board.gridCols) {
                    if (arrow.cells.any { it.row == r && it.col == c }) {
                        reasons.add("Arrow ${arrow.id} blocks itself")
                        break
                    }
                    r += arrow.direction.dr
                    c += arrow.direction.dc
                }
            }
        }

        // 3. Solvability verification
        val solution = if (reasons.isEmpty()) {
            PuzzleSolver.solvePuzzle(board.arrows, board.gridRows, board.gridCols)
        } else {
            null
        }
        if (solution == null || solution.size != board.arrows.size) {
            reasons.add("Puzzle is not 100% solvable")
        }

        // 4. Minimum gameplay complexity & 5. Difficulty verification
        val metrics = DifficultyEvaluator.evaluate(board)
        if (board.arrows.size < 2) {
            reasons.add("Too few arrows (${board.arrows.size})")
        }
        if (metrics.dependencyDepth < 1 || metrics.initialAvailableMoves < 1) {
            reasons.add("Invalid dependency graph (depth=${metrics.dependencyDepth}, free=${metrics.initialAvailableMoves})")
        }

        if (enforceDifficulty) {
            val activeCells = board.rowDotCounts?.sum() ?: (board.gridRows * board.gridCols)
            val minExpectedScore = when {
                activeCells <= 25 -> 10
                board.tier == DifficultyTier.BEGINNER -> 10
                board.tier == DifficultyTier.EASY -> 20
                board.tier == DifficultyTier.NORMAL -> 32
                board.tier == DifficultyTier.ADVANCED -> 42
                board.tier == DifficultyTier.EXPERT -> 50
                else -> 56
            }
            if (metrics.solutionComplexityScore < minExpectedScore) {
                reasons.add("Complexity score ${metrics.solutionComplexityScore} below target $minExpectedScore for ${board.tier.title}")
            }
        }

        // 6. Duplicate layout detection
        if (enforceDuplicateCheck && board.layoutSignature() in recentSignatures) {
            reasons.add("Duplicate layout signature detected")
        }

        return ValidationResult(
            isValid = reasons.isEmpty(),
            reasons = reasons,
            solutionOrder = solution,
            metrics = metrics
        )
    }
}
