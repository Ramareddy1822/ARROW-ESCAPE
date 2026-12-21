package com.sr.arrowescape.engine

import com.sr.arrowescape.model.ArrowPiece

object PuzzleSolver {

    fun buildOccupancyGrid(arrows: List<ArrowPiece>, gridRows: Int, gridCols: Int): Array<IntArray> {
        val grid = Array(gridRows) { IntArray(gridCols) { -1 } }
        for (arrow in arrows) {
            for (cell in arrow.cells) {
                if (cell.row in 0 until gridRows && cell.col in 0 until gridCols) {
                    grid[cell.row][cell.col] = arrow.id
                }
            }
        }
        return grid
    }

    fun findBlockingArrowId(
        arrow: ArrowPiece,
        occupancy: Array<IntArray>,
        gridRows: Int,
        gridCols: Int
    ): Int? {
        var r = arrow.head.row + arrow.direction.dr
        var c = arrow.head.col + arrow.direction.dc
        while (r in 0 until gridRows && c in 0 until gridCols) {
            val occupant = occupancy[r][c]
            if (occupant != -1 && occupant != arrow.id) {
                return occupant
            }
            r += arrow.direction.dr
            c += arrow.direction.dc
        }
        return null
    }

    fun findBlockingArrow(
        arrow: ArrowPiece,
        activeArrows: List<ArrowPiece>,
        gridRows: Int,
        gridCols: Int
    ): ArrowPiece? {
        val occupancy = buildOccupancyGrid(activeArrows, gridRows, gridCols)
        val blockerId = findBlockingArrowId(arrow, occupancy, gridRows, gridCols) ?: return null
        return activeArrows.firstOrNull { it.id == blockerId }
    }

    fun isArrowClear(
        arrow: ArrowPiece,
        activeArrows: List<ArrowPiece>,
        gridRows: Int,
        gridCols: Int
    ): Boolean {
        val occupancy = buildOccupancyGrid(activeArrows, gridRows, gridCols)
        return findBlockingArrowId(arrow, occupancy, gridRows, gridCols) == null
    }

    fun findEscapableArrows(
        activeArrows: List<ArrowPiece>,
        gridRows: Int,
        gridCols: Int
    ): List<ArrowPiece> {
        val occupancy = buildOccupancyGrid(activeArrows, gridRows, gridCols)
        return activeArrows.filter { findBlockingArrowId(it, occupancy, gridRows, gridCols) == null }
    }

    fun solvePuzzle(arrows: List<ArrowPiece>, gridRows: Int, gridCols: Int): List<Int>? {
        if (arrows.isEmpty()) return emptyList()
        val remaining = arrows.associateBy { it.id }.toMutableMap()
        val occupancy = buildOccupancyGrid(arrows, gridRows, gridCols)
        val solution = ArrayList<Int>(arrows.size)

        while (remaining.isNotEmpty()) {
            // Peel all currently clear arrows in this wave for O(N) performance even on 90x90
            val clearArrows = remaining.values
                .filter { findBlockingArrowId(it, occupancy, gridRows, gridCols) == null }

            if (clearArrows.isEmpty()) {
                return null
            }

            for (chosen in clearArrows) {
                remaining.remove(chosen.id)
                for (cell in chosen.cells) {
                    if (cell.row in 0 until gridRows && cell.col in 0 until gridCols) {
                        occupancy[cell.row][cell.col] = -1
                    }
                }
                solution.add(chosen.id)
            }
        }

        return solution
    }

    fun computeDependencyDepth(arrows: List<ArrowPiece>, gridRows: Int, gridCols: Int): Int {
        if (arrows.isEmpty()) return 0
        val remaining = arrows.associateBy { it.id }.toMutableMap()
        val occupancy = buildOccupancyGrid(arrows, gridRows, gridCols)
        var waves = 0

        while (remaining.isNotEmpty()) {
            val clearBatch = remaining.values
                .filter { findBlockingArrowId(it, occupancy, gridRows, gridCols) == null }
            if (clearBatch.isEmpty()) return -1
            waves++
            for (arrow in clearBatch) {
                remaining.remove(arrow.id)
                for (cell in arrow.cells) {
                    if (cell.row in 0 until gridRows && cell.col in 0 until gridCols) {
                        occupancy[cell.row][cell.col] = -1
                    }
                }
            }
        }
        return waves
    }

    fun findBestHint(activeArrows: List<ArrowPiece>, gridRows: Int, gridCols: Int): ArrowPiece? {
        val occupancy = buildOccupancyGrid(activeArrows, gridRows, gridCols)
        val clear = activeArrows.filter { findBlockingArrowId(it, occupancy, gridRows, gridCols) == null }
        if (clear.isEmpty()) return null
        if (clear.size == 1) return clear.first()

        var best = clear.first()
        var bestUnblockedCount = -1
        for (candidate in clear.take(16)) {
            for (cell in candidate.cells) {
                if (cell.row in 0 until gridRows && cell.col in 0 until gridCols) {
                    occupancy[cell.row][cell.col] = -1
                }
            }
            var nextClearCount = 0
            for (other in activeArrows) {
                if (other.id != candidate.id && findBlockingArrowId(other, occupancy, gridRows, gridCols) == null) {
                    nextClearCount++
                }
            }
            for (cell in candidate.cells) {
                if (cell.row in 0 until gridRows && cell.col in 0 until gridCols) {
                    occupancy[cell.row][cell.col] = candidate.id
                }
            }
            if (nextClearCount > bestUnblockedCount) {
                bestUnblockedCount = nextClearCount
                best = candidate
            }
        }
        return best
    }

    fun hasAnyValidMove(activeArrows: List<ArrowPiece>, gridRows: Int, gridCols: Int): Boolean {
        val occupancy = buildOccupancyGrid(activeArrows, gridRows, gridCols)
        return activeArrows.any { findBlockingArrowId(it, occupancy, gridRows, gridCols) == null }
    }
}
