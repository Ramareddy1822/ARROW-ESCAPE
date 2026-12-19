package com.example.arrowescape.engine

import com.example.arrowescape.model.ArrowPiece
import com.example.arrowescape.model.DifficultyMetrics
import com.example.arrowescape.model.DifficultyTier
import com.example.arrowescape.model.PuzzleBoard

object DifficultyEvaluator {

    fun evaluate(board: PuzzleBoard): DifficultyMetrics =
        evaluate(
            arrows = board.arrows,
            gridRows = board.gridRows,
            gridCols = board.gridCols,
            activeCellCount = board.rowDotCounts?.sum() ?: (board.gridRows * board.gridCols)
        )

    fun evaluate(
        arrows: List<ArrowPiece>,
        gridRows: Int,
        gridCols: Int,
        activeCellCount: Int = gridRows * gridCols
    ): DifficultyMetrics {
        if (arrows.isEmpty()) {
            return DifficultyMetrics(
                dependencyDepth = 0,
                blockingRelationships = 0,
                initialAvailableMoves = 0,
                arrowPathComplexity = 0.0,
                gridDensity = 0.0,
                solutionComplexityScore = 0,
                evaluatedTier = DifficultyTier.BEGINNER
            )
        }

        val occupancy = PuzzleSolver.buildOccupancyGrid(arrows, gridRows, gridCols)
        val depth = PuzzleSolver.computeDependencyDepth(arrows, gridRows, gridCols).coerceAtLeast(0)
        val initialFree = PuzzleSolver.findEscapableArrows(arrows, gridRows, gridCols).size

        var totalBlockingEdges = 0
        var totalTurns = 0
        var totalCells = 0
        val seenBlockers = HashSet<Int>()

        for (arrow in arrows) {
            totalCells += arrow.cells.size
            totalTurns += countPathTurns(arrow)

            seenBlockers.clear()
            var r = arrow.head.row + arrow.direction.dr
            var c = arrow.head.col + arrow.direction.dc
            while (r in 0 until gridRows && c in 0 until gridCols) {
                val occ = occupancy[r][c]
                if (occ != -1 && occ != arrow.id) {
                    seenBlockers.add(occ)
                }
                r += arrow.direction.dr
                c += arrow.direction.dc
            }
            totalBlockingEdges += seenBlockers.size
        }

        val arrowCount = arrows.size.toDouble()
        val avgTurns = totalTurns / arrowCount
        val avgLen = totalCells / arrowCount
        val pathComplexity = avgTurns * 0.7 + (avgLen - 1.0) * 0.3
        val density = (totalCells.toDouble() / activeCellCount.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        val blockingPerArrow = totalBlockingEdges / arrowCount
        val lockedOpeningRatio = (1.0 - (initialFree / arrowCount)).coerceIn(0.0, 1.0)

        // Structural complexity score (0..100) driven by dependency depth, blocking graph,
        // tight opening, and path bends rather than board size alone.
        val depthPart = (depth / 16.0).coerceIn(0.0, 1.0) * 38.0
        val blockingPart = (blockingPerArrow / 2.5).coerceIn(0.0, 1.0) * 26.0
        val openingPart = lockedOpeningRatio * 20.0
        val pathPart = (pathComplexity / 2.2).coerceIn(0.0, 1.0) * 10.0
        val densityPart = density * 6.0

        val score = (depthPart + blockingPart + openingPart + pathPart + densityPart)
            .toInt()
            .coerceIn(1, 100)

        val evaluatedTier = when {
            score < 22 -> DifficultyTier.BEGINNER
            score < 36 -> DifficultyTier.EASY
            score < 50 -> DifficultyTier.NORMAL
            score < 62 -> DifficultyTier.ADVANCED
            score < 74 -> DifficultyTier.EXPERT
            score < 84 -> DifficultyTier.MASTER
            score < 92 -> DifficultyTier.GENIUS
            else -> DifficultyTier.INFINITE_MASTER
        }

        return DifficultyMetrics(
            dependencyDepth = depth,
            blockingRelationships = totalBlockingEdges,
            initialAvailableMoves = initialFree,
            arrowPathComplexity = pathComplexity,
            gridDensity = density,
            solutionComplexityScore = score,
            evaluatedTier = evaluatedTier
        )
    }

    private fun countPathTurns(arrow: ArrowPiece): Int {
        if (arrow.cells.size < 3) return 0
        var turns = 0
        var prevDr = arrow.cells[1].row - arrow.cells[0].row
        var prevDc = arrow.cells[1].col - arrow.cells[0].col
        for (i in 2 until arrow.cells.size) {
            val dr = arrow.cells[i].row - arrow.cells[i - 1].row
            val dc = arrow.cells[i].col - arrow.cells[i - 1].col
            if (dr != prevDr || dc != prevDc) {
                turns++
            }
            prevDr = dr
            prevDc = dc
        }
        return turns
    }
}
