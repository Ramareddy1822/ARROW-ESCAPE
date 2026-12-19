package com.example.arrowescape.engine

import com.example.arrowescape.model.ArrowPiece
import com.example.arrowescape.model.DifficultyTier
import com.example.arrowescape.model.Direction
import com.example.arrowescape.model.GridCell
import com.example.arrowescape.model.PuzzleBoard
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.random.Random

object PuzzleGenerator {

    private const val MAX_GENERATION_ATTEMPTS = 16
    private val MILESTONE_LEVELS = setOf(100, 250, 500, 1000, 5000, 10000)

    fun isMilestoneLevel(level: Int): Boolean =
        level in MILESTONE_LEVELS || (level > 10000 && level % 5000 == 0)

    fun getTodayDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun computeDailySeed(dateKey: String, gameVersion: Int = 1): Long {
        var h = 0x517cc1b727220a95L xor (gameVersion.toLong() shl 32)
        for (ch in dateKey) {
            h = (h * 31L) xor ch.code.toLong()
        }
        return computeSeedForLevel(dateKey.hashCode(), h)
    }

    fun generateDailyPuzzle(dateKey: String = getTodayDateKey(), gameVersion: Int = 1): PuzzleBoard {
        val dailySeed = computeDailySeed(dateKey, gameVersion)
        val board = generatePuzzle(
            level = 150,
            gridRowsOverride = 10,
            gridColsOverride = 10,
            seedOverride = dailySeed
        )
        return board.copy(
            isMilestone = true,
            variationName = "Daily Challenge • $dateKey"
        )
    }

    fun computeSeedForLevel(level: Int, salt: Long = 0x5EED_BEEFL): Long {
        var z = level.toLong() * 0x9E3779B97F4A7C15uL.toLong() xor salt
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    fun generatePuzzle(
        level: Int,
        gridRowsOverride: Int? = null,
        gridColsOverride: Int? = null,
        rowDotCountsOverride: List<Int>? = null,
        seedOverride: Long? = null,
        recentSignatures: Set<Long> = emptySet()
    ): PuzzleBoard {
        val tier = DifficultyTier.forLevel(level)
        val (autoRows, autoCols, autoRowDots) = computeAutoShapeForLevel(level, tier)

        val rowDotCounts: List<Int>? = when {
            rowDotCountsOverride != null && rowDotCountsOverride.isNotEmpty() ->
                rowDotCountsOverride.map { it.coerceIn(1, 90) }
            gridRowsOverride != null && gridColsOverride != null -> null
            else -> autoRowDots
        }

        val rows = (rowDotCounts?.size ?: gridRowsOverride ?: autoRows).coerceIn(3, 90)
        val cols = (rowDotCounts?.maxOrNull() ?: gridColsOverride ?: autoCols).coerceIn(3, 90)
        val baseSeed = seedOverride ?: computeSeedForLevel(level, (rows.toLong() shl 16) xor cols.toLong())

        val activeArea = rowDotCounts?.sum() ?: (rows * cols)
        val targetCoveredCells = when {
            activeArea <= 36 -> (activeArea * 0.92).toInt().coerceAtLeast(activeArea - 2)
            activeArea <= 400 -> (activeArea * 0.90).toInt()
            else -> (activeArea * 0.85).toInt()
        }
        val maxPathLen = computeScaledPathLength(rows, cols, tier)

        var bestFallback: PuzzleBoard? = null
        var bestFallbackScore = Int.MIN_VALUE
        val maxAttempts = if (rows * cols >= 900) 4 else MAX_GENERATION_ATTEMPTS

        val isMilestone = isMilestoneLevel(level)
        val variationName = when {
            isMilestone -> "Milestone $level"
            rowDotCounts != null -> "Shaped Maze"
            level >= 31 && level % 4 == 0 -> "Perimeter Lock"
            level >= 15 && level % 3 == 0 -> "Cross-Lane"
            else -> "Standard"
        }

        for (attempt in 0 until maxAttempts) {
            val attemptSeed = baseSeed + attempt * 0x9E3779B9L
            val rng = Random(attemptSeed)
            val result = tryBuildDenseReversePuzzle(
                level = level,
                seed = attemptSeed,
                tier = tier,
                rows = rows,
                cols = cols,
                rowDotCounts = rowDotCounts,
                targetCoveredCells = targetCoveredCells,
                maxPathLength = maxPathLen,
                rng = rng
            ) ?: continue

            val candidate = result.first
            val coveredCount = result.second

            val validation = PuzzleValidator.validate(
                board = candidate,
                recentSignatures = recentSignatures,
                enforceDifficulty = (attempt <= 10 && gridRowsOverride == null && gridColsOverride == null && rowDotCountsOverride == null),
                enforceDuplicateCheck = (seedOverride == null && attempt <= 12)
            )
            val solution = validation.solutionOrder ?: continue
            val verified = candidate.copy(
                verifiedSolutionOrder = solution,
                isMilestone = isMilestone,
                variationName = variationName,
                difficultyMetrics = validation.metrics
            )

            if (seedOverride != null) {
                return verified
            }

            val depth = validation.metrics.dependencyDepth
            val initialFree = validation.metrics.initialAvailableMoves

            // Higher depth + fewer initial free moves = genuinely challenging puzzle
            val qualityScore = depth * 100 - initialFree * 35 + coveredCount
            if (bestFallback == null || qualityScore > bestFallbackScore) {
                bestFallback = verified
                bestFallbackScore = qualityScore
            }

            val enoughCoverage = coveredCount >= (targetCoveredCells * 0.85).toInt()
            val minDepth = if (attempt > 10) maxOf(1, tier.minDependencyDepth - 2) else tier.minDependencyDepth
            val enoughDepth = depth >= minOf(minDepth, verified.arrows.size)
            val maxAllowedInitialFree = when {
                isMilestone -> maxOf(2, verified.arrows.size / 6)
                tier == DifficultyTier.BEGINNER || tier == DifficultyTier.EASY -> Int.MAX_VALUE
                tier == DifficultyTier.NORMAL -> maxOf(4, verified.arrows.size / 3)
                tier == DifficultyTier.ADVANCED -> maxOf(3, verified.arrows.size / 4)
                else -> maxOf(2, verified.arrows.size / 5)
            }
            val tightOpening = initialFree <= maxAllowedInitialFree || attempt > 12

            if (validation.isValid && enoughCoverage && enoughDepth && tightOpening) {
                return verified
            }
        }

        if (bestFallback != null) {
            return bestFallback
        }

        return buildGuaranteedSimplePuzzle(level, baseSeed, tier, rows, cols)
    }

    private fun computeAutoShapeForLevel(level: Int, tier: DifficultyTier): Triple<Int, Int, List<Int>?> {
        val (rows, cols) = computeAutoDimensionsForLevel(level, tier)
        // From level 6 onward, ~1 in 3 levels features an organic shaped dot profile!
        if (level >= 6 && level % 3 == 0 && rows in 5..20 && cols in 5..20) {
            val shapeRng = Random(computeSeedForLevel(level, 0x54A9_E111L))
            val counts = List(rows) { r ->
                val minDots = maxOf(1, cols / 4)
                when (level % 6) {
                    0 -> {
                        // Organic wave / irregular dot counts per row
                        shapeRng.nextInt(minDots, cols + 1)
                    }
                    else -> {
                        // Diamond / hourglass silhouette
                        val distFromMid = kotlin.math.abs(r - (rows - 1) / 2.0) / ((rows - 1) / 2.0).coerceAtLeast(1.0)
                        val span = cols - minDots
                        (cols - (distFromMid * span).toInt()).coerceIn(1, cols)
                    }
                }
            }
            return Triple(rows, counts.maxOrNull() ?: cols, counts)
        }
        return Triple(rows, cols, null)
    }

    private fun isCellActive(row: Int, col: Int, rows: Int, cols: Int, rowDotCounts: List<Int>?): Boolean {
        if (row !in 0 until rows || col !in 0 until cols) return false
        val counts = rowDotCounts ?: return true
        val count = counts.getOrNull(row)?.coerceIn(1, cols) ?: return false
        val startCol = (cols - count) / 2
        return col in startCol until (startCol + count)
    }

    private fun computeAutoDimensionsForLevel(level: Int, tier: DifficultyTier): Pair<Int, Int> {
        if (level == 1) return tier.gridRows to tier.gridCols
        val dimRng = Random(computeSeedForLevel(level, 0xD1A3_512EL))
        return when (tier) {
            DifficultyTier.BEGINNER -> {
                val options = listOf(4 to 4, 4 to 5, 5 to 4, 5 to 5)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.EASY -> {
                val options = listOf(5 to 5, 5 to 6, 6 to 5, 6 to 6, 7 to 4)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.NORMAL -> {
                val options = listOf(6 to 6, 6 to 7, 7 to 6, 8 to 5, 9 to 4, 4 to 9)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.ADVANCED -> {
                val options = listOf(7 to 7, 8 to 9, 9 to 8, 9 to 5, 10 to 6)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.EXPERT -> {
                val options = listOf(8 to 8, 9 to 8, 8 to 9, 10 to 7, 11 to 8)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.MASTER -> {
                val options = listOf(9 to 9, 10 to 8, 8 to 10, 12 to 8, 10 to 10)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.GENIUS -> {
                val options = listOf(12 to 12, 14 to 10, 10 to 14, 15 to 11, 16 to 12)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.INFINITE_MASTER -> {
                val r = dimRng.nextInt(14, 31)
                val c = dimRng.nextInt(14, 31)
                r to c
            }
        }
    }

    private fun computeScaledPathLength(rows: Int, cols: Int, tier: DifficultyTier): Int {
        val maxDim = maxOf(rows, cols)
        return when {
            maxDim <= 5 -> 3
            maxDim <= 9 -> 4
            maxDim <= 16 -> 5
            maxDim <= 25 -> 8
            else -> 12
        }
    }

    private fun tryBuildDenseReversePuzzle(
        level: Int,
        seed: Long,
        tier: DifficultyTier,
        rows: Int,
        cols: Int,
        rowDotCounts: List<Int>?,
        targetCoveredCells: Int,
        maxPathLength: Int,
        rng: Random
    ): Pair<PuzzleBoard, Int>? {
        val occupancy = Array(rows) { IntArray(cols) { -1 } }
        val centerR = (rows - 1) / 2.0
        val centerC = (cols - 1) / 2.0

        // Order active cells from center outward (with slight jitter) so we fill like an onion
        // and never seal off empty interior pockets.
        val cellsWithDist = ArrayList<Pair<GridCell, Double>>(rows * cols)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (!isCellActive(r, c, rows, cols, rowDotCounts)) continue
                val dr = r - centerR
                val dc = c - centerC
                cellsWithDist.add(GridCell(r, c) to (dr * dr + dc * dc + rng.nextDouble() * 2.5))
            }
        }
        // For Normal+ levels (31+), lock ~30% of outer perimeter pointing INWARD first,
        // then fill center-outward so the outer edges cannot be trivially tapped first!
        val cellsOrdered: List<GridCell> = if (level >= 31 && rows >= 6 && cols >= 6) {
            val outsideIn = cellsWithDist.sortedByDescending { it.second }.map { it.first }
            val insideOut = cellsWithDist.sortedBy { it.second }.map { it.first }
            val perimeterCount = (outsideIn.size * 0.30).toInt()
            val combined = ArrayList<GridCell>(outsideIn.size)
            combined.addAll(outsideIn.take(perimeterCount))
            combined.addAll(insideOut)
            combined
        } else {
            cellsWithDist.sortedBy { it.second }.map { it.first }
        }

        val placedReverseOrder = ArrayList<ArrowPiece>()
        val existingRays = HashMap<Int, Set<GridCell>>()
        var coveredCells = 0
        var arrowId = 1
        var cursor = 0
        var singleCellCount = 0
        val maxSingleCells = (targetCoveredCells / 25).coerceAtLeast(1)

        while (cursor < cellsOrdered.size && coveredCells < targetCoveredCells) {
            // Advance cursor past occupied cells
            while (cursor < cellsOrdered.size) {
                val c = cellsOrdered[cursor]
                if (occupancy[c.row][c.col] == -1) break
                cursor++
            }
            if (cursor >= cellsOrdered.size) break

            // Collect up to 24 unoccupied cells from cursor
            val sampleHeads = ArrayList<GridCell>(24)
            var scan = cursor
            while (scan < cellsOrdered.size && sampleHeads.size < 24) {
                val c = cellsOrdered[scan]
                if (occupancy[c.row][c.col] == -1) {
                    sampleHeads.add(c)
                }
                scan++
            }

            var candidate = findDenseReverseCandidate(
                arrowId = arrowId,
                rows = rows,
                cols = cols,
                rowDotCounts = rowDotCounts,
                maxPathLength = maxPathLength,
                occupancy = occupancy,
                sampleHeads = sampleHeads,
                existingRays = existingRays,
                allowSingleCell = false,
                rng = rng
            )

            // Allow a small number of 1-cell arrows only when no multi-cell arrow fits
            if (candidate == null && singleCellCount < maxSingleCells) {
                candidate = findDenseReverseCandidate(
                    arrowId = arrowId,
                    rows = rows,
                    cols = cols,
                    rowDotCounts = rowDotCounts,
                    maxPathLength = maxPathLength,
                    occupancy = occupancy,
                    sampleHeads = sampleHeads,
                    existingRays = existingRays,
                    allowSingleCell = true,
                    rng = rng
                )
            }

            if (candidate == null) {
                cursor++
                continue
            }
            if (candidate.cells.size == 1) {
                singleCellCount++
            }

            for (cell in candidate.cells) {
                occupancy[cell.row][cell.col] = arrowId
                coveredCells++
            }

            placedReverseOrder.add(candidate)
            if (rows * cols <= 900 || existingRays.size < 60) {
                existingRays[arrowId] = computeForwardRay(candidate.head, candidate.direction, rows, cols)
            }
            arrowId++
        }

        if (placedReverseOrder.isEmpty()) return null

        val finalArrows = placedReverseOrder.reversed().mapIndexed { index, arrow ->
            arrow.copy(id = index + 1)
        }

        val board = PuzzleBoard(
            level = level,
            seed = seed,
            gridRows = rows,
            gridCols = cols,
            tier = tier,
            arrows = finalArrows,
            verifiedSolutionOrder = emptyList(),
            rowDotCounts = rowDotCounts
        )
        return board to coveredCells
    }

    private fun findDenseReverseCandidate(
        arrowId: Int,
        rows: Int,
        cols: Int,
        rowDotCounts: List<Int>?,
        maxPathLength: Int,
        occupancy: Array<IntArray>,
        sampleHeads: List<GridCell>,
        existingRays: Map<Int, Set<GridCell>>,
        allowSingleCell: Boolean,
        rng: Random
    ): ArrowPiece? {
        if (sampleHeads.isEmpty()) return null

        val directions = Direction.entries.toMutableList()
        var bestArrow: ArrowPiece? = null
        var bestScore = Int.MIN_VALUE

        for (head in sampleHeads) {
            directions.shuffle(rng)
            for (dir in directions) {
                if (!isRayClearOfOccupancy(head, dir, occupancy, rows, cols)) continue

                val desiredLen = if (maxPathLength <= 2) 2 else rng.nextInt(3, maxPathLength + 1)
                val bodyCells = growBodyBackward(head, dir, desiredLen, occupancy, rows, cols, rowDotCounts, rng)
                if (!allowSingleCell && bodyCells.size < 2) continue
                val arrow = ArrowPiece(id = arrowId, cells = bodyCells, direction = dir)

                var blockedExistingCount = 0
                if (existingRays.isNotEmpty()) {
                    for ((_, existingRay) in existingRays) {
                        if (bodyCells.any { it in existingRay }) {
                            blockedExistingCount++
                        }
                    }
                }

                val rayDist = when (dir) {
                    Direction.UP -> head.row
                    Direction.DOWN -> (rows - 1) - head.row
                    Direction.LEFT -> head.col
                    Direction.RIGHT -> (cols - 1) - head.col
                }

                // Strongly reward blocking existing arrows & long cross-board rays
                // so higher tiers have deep dependency chains and few initial free moves.
                val blockScore = if (existingRays.isEmpty()) 0 else if (blockedExistingCount > 0) blockedExistingCount * 110 else -60
                val lengthBonus = if (bodyCells.size >= 3) 40 else 0
                val score = blockScore +
                    rayDist * 16 +
                    lengthBonus +
                    bodyCells.size * 12 +
                    rng.nextInt(0, 6)

                if (score > bestScore) {
                    bestScore = score
                    bestArrow = arrow
                }
            }
        }

        return bestArrow
    }

    private fun isRayClearOfOccupancy(
        head: GridCell,
        dir: Direction,
        occupancy: Array<IntArray>,
        rows: Int,
        cols: Int
    ): Boolean {
        var r = head.row + dir.dr
        var c = head.col + dir.dc
        while (r in 0 until rows && c in 0 until cols) {
            if (occupancy[r][c] != -1) return false
            r += dir.dr
            c += dir.dc
        }
        return true
    }

    private fun computeForwardRay(
        head: GridCell,
        dir: Direction,
        rows: Int,
        cols: Int
    ): Set<GridCell> {
        val ray = HashSet<GridCell>()
        var r = head.row + dir.dr
        var c = head.col + dir.dc
        while (r in 0 until rows && c in 0 until cols) {
            ray.add(GridCell(r, c))
            r += dir.dr
            c += dir.dc
        }
        return ray
    }

    private fun isCellOnForwardRay(
        cell: GridCell,
        head: GridCell,
        dir: Direction
    ): Boolean {
        val dr = cell.row - head.row
        val dc = cell.col - head.col
        return when (dir) {
            Direction.UP -> dc == 0 && dr < 0
            Direction.DOWN -> dc == 0 && dr > 0
            Direction.LEFT -> dr == 0 && dc < 0
            Direction.RIGHT -> dr == 0 && dc > 0
        }
    }

    private fun growBodyBackward(
        head: GridCell,
        dir: Direction,
        targetLength: Int,
        occupancy: Array<IntArray>,
        rows: Int,
        cols: Int,
        rowDotCounts: List<Int>?,
        rng: Random
    ): List<GridCell> {
        if (targetLength <= 1) return listOf(head)

        val reversedPath = ArrayList<GridCell>(targetLength)
        reversedPath.add(head)
        val visited = HashSet<GridCell>()
        visited.add(head)

        var current = head
        for (step in 1 until targetLength) {
            val preferredDir = if (step == 1) dir.opposite() else null
            val neighbors = Direction.entries
                .map { d -> GridCell(current.row + d.dr, current.col + d.dc) }
                .filter { cell ->
                    isCellActive(cell.row, cell.col, rows, cols, rowDotCounts) &&
                        occupancy[cell.row][cell.col] == -1 &&
                        cell !in visited &&
                        !isCellOnForwardRay(cell, head, dir)
                }

            if (neighbors.isEmpty()) break

            val nextCell = if (preferredDir != null) {
                val preferred = GridCell(current.row + preferredDir.dr, current.col + preferredDir.dc)
                if (preferred in neighbors) {
                    preferred
                } else {
                    break
                }
            } else {
                neighbors[rng.nextInt(neighbors.size)]
            }

            reversedPath.add(nextCell)
            visited.add(nextCell)
            current = nextCell
        }

        return reversedPath.reversed()
    }

    private fun buildGuaranteedSimplePuzzle(
        level: Int,
        seed: Long,
        tier: DifficultyTier,
        rows: Int,
        cols: Int
    ): PuzzleBoard {
        val arrows = mutableListOf<ArrowPiece>()
        var id = 1
        for (r in 0 until min(rows, 4)) {
            arrows.add(
                ArrowPiece(
                    id = id++,
                    cells = listOf(GridCell(r, 0)),
                    direction = Direction.RIGHT
                )
            )
        }
        val solution = PuzzleSolver.solvePuzzle(arrows, rows, cols) ?: arrows.map { it.id }
        return PuzzleBoard(level, seed, rows, cols, tier, arrows, solution, null)
    }
}
