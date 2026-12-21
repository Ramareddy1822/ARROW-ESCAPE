package com.sr.arrowescape.engine

import com.sr.arrowescape.model.ArrowPiece
import com.sr.arrowescape.model.DifficultyTier
import com.sr.arrowescape.model.Direction
import com.sr.arrowescape.model.GridCell
import com.sr.arrowescape.model.PuzzleBoard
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
                rowDotCountsOverride.map { it.coerceIn(1, 200) }
            gridRowsOverride != null && gridColsOverride != null -> null
            else -> autoRowDots
        }

        val rows = (rowDotCounts?.size ?: gridRowsOverride ?: autoRows).coerceIn(3, 200)
        val cols = (rowDotCounts?.maxOrNull() ?: gridColsOverride ?: autoCols).coerceIn(3, 200)
        val baseSeed = seedOverride ?: computeSeedForLevel(level, (rows.toLong() shl 16) xor cols.toLong())

        val activeArea = rowDotCounts?.sum() ?: (rows * cols)
        val targetCoveredCells = when {
            activeArea <= 36 -> (activeArea * 0.92).toInt().coerceAtLeast(activeArea - 2)
            activeArea <= 400 -> (activeArea * 0.90).toInt()
            else -> (activeArea * 0.92).toInt()
        }
        val maxPathLen = computeScaledPathLength(rows, cols, tier)

        var bestFallback: PuzzleBoard? = null
        var bestFallbackScore = Int.MIN_VALUE
        val maxAttempts = when {
            rows * cols >= 900 -> 4
            level >= 31 -> 28
            else -> MAX_GENERATION_ATTEMPTS
        }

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
            val qualityScore = depth * 160 - initialFree * 85 + coveredCount
            if (bestFallback == null || qualityScore > bestFallbackScore) {
                bestFallback = verified
                bestFallbackScore = qualityScore
            }

            val enoughCoverage = coveredCount >= (targetCoveredCells * 0.85).toInt()
            val minDepth = if (attempt > 12) maxOf(1, tier.minDependencyDepth - 2) else tier.minDependencyDepth
            val enoughDepth = depth >= minOf(minDepth, verified.arrows.size)
            val maxAllowedInitialFree = when {
                isMilestone -> 1
                level >= 81 -> if (rows * cols >= 400) 2 else 1
                level >= 31 -> if (verified.arrows.size >= 14) 2 else 1
                tier == DifficultyTier.EASY -> maxOf(2, minOf(3, verified.arrows.size / 5))
                else -> maxOf(2, verified.arrows.size / 2)
            }
            val tightOpening = initialFree <= maxAllowedInitialFree || attempt > 20

            if (validation.isValid && enoughCoverage && enoughDepth && tightOpening) {
                return verified
            }
        }

        if (bestFallback != null) {
            return bestFallback
        }

        return buildGuaranteedSimplePuzzle(level, baseSeed, tier, rows, cols)
    }

    val ALL_SYMBOL_NAMES = listOf(
        "Heart", "Diamond", "Hourglass", "Cross", "Hexagon",
        "Star", "Crown", "Tree", "Rocket", "Shield", "Butterfly", "Arrowhead"
    )

    fun symbolShapeProfile(shapeName: String): List<Int> = when (shapeName) {
        "Heart" -> listOf(6, 9, 10, 10, 9, 7, 5, 3, 1)
        "Diamond" -> listOf(1, 3, 5, 7, 9, 7, 5, 3, 1)
        "Hourglass" -> listOf(9, 7, 5, 3, 1, 3, 5, 7, 9)
        "Cross" -> listOf(3, 3, 3, 9, 9, 9, 3, 3, 3)
        "Hexagon" -> listOf(5, 7, 9, 9, 9, 9, 7, 5)
        "Star" -> listOf(1, 3, 9, 7, 5, 7, 9, 3, 1)
        "Crown" -> listOf(7, 9, 9, 7, 9, 9, 9)
        "Tree" -> listOf(1, 3, 5, 7, 5, 7, 9, 3, 3)
        "Rocket" -> listOf(1, 3, 5, 5, 7, 7, 9, 7, 3)
        "Shield" -> listOf(9, 9, 9, 9, 7, 5, 3, 1)
        "Butterfly" -> listOf(8, 10, 6, 4, 6, 10, 8)
        "Arrowhead" -> listOf(1, 3, 5, 7, 9, 5, 5, 5)
        else -> listOf(9, 8, 6, 7, 1, 4, 5, 5, 3, 2, 5, 7, 4, 8, 8, 4)
    }

    private fun computeAutoShapeForLevel(level: Int, tier: DifficultyTier): Triple<Int, Int, List<Int>?> {
        val (rows, cols) = computeAutoDimensionsForLevel(level, tier)
        // Sprinkle recognizable symbol boards in between normal levels (every 4th level from Level 5+)
        if (level >= 5 && level % 4 == 0 && rows in 5..20 && cols in 5..20) {
            val picked = ALL_SYMBOL_NAMES[(level / 4) % ALL_SYMBOL_NAMES.size]
            val baseProfile = symbolShapeProfile(picked)
            val maxW = (baseProfile.maxOrNull() ?: cols).coerceAtLeast(cols)
            return Triple(baseProfile.size, maxW, baseProfile)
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
                val options = listOf(5 to 5, 5 to 6, 6 to 5, 6 to 6)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.EASY -> {
                val options = listOf(9 to 9, 10 to 8, 8 to 10, 10 to 9, 9 to 10, 10 to 10)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.NORMAL -> {
                val options = listOf(10 to 10, 11 to 10, 10 to 11, 11 to 11, 12 to 10, 12 to 11)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.CHALLENGING -> {
                val options = listOf(12 to 12, 13 to 11, 11 to 13, 13 to 12, 14 to 12)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.ADVANCED -> {
                val options = listOf(13 to 13, 14 to 13, 13 to 14, 14 to 14, 15 to 14)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.EXPERT -> {
                val options = listOf(15 to 15, 16 to 15, 15 to 16, 17 to 16, 18 to 16)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.MASTER -> {
                val options = listOf(18 to 18, 19 to 18, 18 to 19, 20 to 18, 20 to 20)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.GRANDMASTER -> {
                val options = listOf(20 to 20, 22 to 20, 20 to 22, 23 to 22, 24 to 22)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.GENIUS -> {
                val options = listOf(24 to 24, 26 to 24, 24 to 26, 28 to 25, 28 to 26)
                options[dimRng.nextInt(options.size)]
            }
            DifficultyTier.INFINITE_MASTER -> {
                val r = dimRng.nextInt(25, 46)
                val c = dimRng.nextInt(25, 46)
                r to c
            }
        }
    }

    private fun computeScaledPathLength(rows: Int, cols: Int, tier: DifficultyTier): Int {
        val maxDim = maxOf(rows, cols)
        val areaCap = ((rows * cols) / 4).coerceAtLeast(4)
        val scaled = when {
            maxDim <= 5 -> 4
            maxDim <= 9 -> 6
            maxDim <= 16 -> 8
            maxDim <= 25 -> 11
            else -> 11 + ((maxDim - 25) * 3) / 10
        }
        return scaled.coerceIn(4, minOf(64, areaCap))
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
        val jitterScale = maxOf(2.0, minOf(6.0, maxOf(rows, cols) * 0.08))
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (!isCellActive(r, c, rows, cols, rowDotCounts)) continue
                val dr = kotlin.math.abs(r - centerR)
                val dc = kotlin.math.abs(c - centerC)
                // Chebyshev + Euclidean blend fills corners cleanly on large square boards (200x200)
                val ringDist = maxOf(dr, dc) * 1.4 + (dr + dc) * 0.25 + rng.nextDouble() * jitterScale
                cellsWithDist.add(GridCell(r, c) to ringDist)
            }
        }
        // Always fill strictly center-outward (onion order) so outer layers never seal off
        // the interior and leave hollow center pockets on large boards (e.g. 45x45, 90x90, 200x200).
        val cellsOrdered: List<GridCell> = cellsWithDist.sortedBy { it.second }.map { it.first }

        val placedReverseOrder = ArrayList<ArrowPiece>()
        val existingRays = HashMap<Int, Set<GridCell>>()
        var coveredCells = 0
        var arrowId = 1
        var cursor = 0
        var singleCellCount = 0
        val maxSingleCells = (targetCoveredCells / 120).coerceAtLeast(1)

        while (cursor < cellsOrdered.size && coveredCells < targetCoveredCells) {
            // Advance cursor past occupied cells
            while (cursor < cellsOrdered.size) {
                val c = cellsOrdered[cursor]
                if (occupancy[c.row][c.col] == -1) break
                cursor++
            }
            if (cursor >= cellsOrdered.size) break

            // Collect up to 36 unoccupied cells from cursor for deeper blocking choices
            val sampleLimit = if (level >= 15 && rows * cols < 900) 36 else 24
            val sampleHeads = ArrayList<GridCell>(sampleLimit)
            var scan = cursor
            while (scan < cellsOrdered.size && sampleHeads.size < sampleLimit) {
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
                val blockScore = if (existingRays.isEmpty()) 0 else if (blockedExistingCount > 0) blockedExistingCount * 185 else -140
                val lengthBonus = if (bodyCells.size >= 4) 75 else if (bodyCells.size >= 3) 40 else 0
                val outwardPenalty = when {
                    rayDist == 0 -> -900
                    rayDist == 1 -> -450
                    rayDist == 2 && maxOf(rows, cols) >= 20 -> -200
                    else -> 0
                }
                val score = blockScore +
                    rayDist * 24 +
                    outwardPenalty +
                    lengthBonus +
                    bodyCells.size * 18 +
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
