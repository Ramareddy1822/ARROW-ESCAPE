package com.sr.arrowescape.model

enum class Direction(val dr: Int, val dc: Int, val label: String) {
    UP(-1, 0, "UP"),
    DOWN(1, 0, "DOWN"),
    LEFT(0, -1, "LEFT"),
    RIGHT(0, 1, "RIGHT");

    fun opposite(): Direction = when (this) {
        UP -> DOWN
        DOWN -> UP
        LEFT -> RIGHT
        RIGHT -> LEFT
    }

    companion object {
        fun fromOrdinalSafe(ordinal: Int): Direction =
            entries.getOrElse(ordinal) { UP }
    }
}

data class GridCell(val row: Int, val col: Int)

/**
 * Represents a single arrow on the puzzle board.
 * [cells] is ordered from tail -> ... -> head, where [cells.last()] is the head cell
 * pointing in [direction].
 */
data class ArrowPiece(
    val id: Int,
    val cells: List<GridCell>,
    val direction: Direction
) {
    val head: GridCell
        get() = cells.last()

    val tail: GridCell
        get() = cells.first()
}

enum class GameMode {
    INFINITE_ADVENTURE,
    ENDLESS_CHALLENGE,
    DAILY_PUZZLE,
    CUSTOM_BOARD
}

enum class BoardTheme(val title: String) {
    CLASSIC_LIGHT("Classic Light"),
    MIDNIGHT_NAVY("Midnight Navy"),
    SKY_BLUEPRINT("Sky Blueprint");

    companion object {
        fun fromNameSafe(name: String?): BoardTheme =
            entries.firstOrNull { it.name == name } ?: CLASSIC_LIGHT
    }
}

enum class DifficultyTier(
    val title: String,
    val gridRows: Int,
    val gridCols: Int,
    val minArrows: Int,
    val maxArrows: Int,
    val maxPathLength: Int,
    val minDependencyDepth: Int
) {
    BEGINNER("Beginner", 5, 5, 4, 8, 3, 2),
    EASY("Easy", 9, 9, 14, 22, 6, 5),
    NORMAL("Normal", 11, 11, 22, 34, 7, 9),
    CHALLENGING("Challenging", 13, 12, 30, 44, 8, 12),
    ADVANCED("Advanced", 14, 14, 38, 54, 8, 14),
    EXPERT("Expert", 16, 16, 46, 66, 9, 16),
    MASTER("Master", 19, 18, 56, 80, 10, 18),
    GRANDMASTER("Grandmaster", 22, 20, 68, 96, 11, 20),
    GENIUS("Genius", 25, 24, 80, 115, 12, 22),
    INFINITE_MASTER("Infinite Master", 30, 30, 95, 150, 14, 24);

    companion object {
        fun forLevel(level: Int): DifficultyTier = when {
            level <= 10 -> BEGINNER
            level <= 30 -> EASY
            level <= 50 -> NORMAL
            level <= 80 -> CHALLENGING
            level <= 120 -> ADVANCED
            level <= 200 -> EXPERT
            level <= 350 -> MASTER
            level <= 600 -> GRANDMASTER
            level <= 1000 -> GENIUS
            else -> INFINITE_MASTER
        }
    }
}

data class DifficultyMetrics(
    val dependencyDepth: Int,
    val blockingRelationships: Int,
    val initialAvailableMoves: Int,
    val arrowPathComplexity: Double,
    val gridDensity: Double,
    val solutionComplexityScore: Int,
    val evaluatedTier: DifficultyTier
)

enum class AchievementId(
    val title: String,
    val description: String
) {
    FIRST_PUZZLE("First Escape", "Complete your first puzzle"),
    PUZZLES_10("Warming Up", "Complete 10 puzzles"),
    PUZZLES_25("Maze Runner", "Complete 25 puzzles"),
    PUZZLES_50("Puzzle Adept", "Complete 50 puzzles"),
    PUZZLES_100("Century Solver", "Complete 100 puzzles"),
    PUZZLES_500("Master Tactician", "Complete 500 puzzles"),
    PUZZLES_1000("Grandmaster", "Complete 1,000 puzzles"),
    PUZZLES_10000("Infinite Legend", "Complete 10,000 puzzles"),
    PERFECT_PUZZLE("Flawless", "Clear Level 15+ with zero mistakes"),
    PERFECT_10("Flawless Ten", "Complete 10 puzzles with zero mistakes"),
    PERFECT_25("Surgical Precision", "Complete 25 puzzles with zero mistakes"),
    NO_HINT_CLEAR("Pure Logic", "Clear Level 10+ without using hints"),
    FAST_COMPLETION("Speed Runner", "Clear Level 10+ well under par time"),
    LONG_STREAK("Unbroken Chain", "Reach a winning streak of 10 or more"),
    STREAK_15("Unstoppable", "Reach a winning streak of 15 or more"),
    STREAK_25("Iron Will", "Reach a winning streak of 25 or more"),
    STREAK_50("Untouchable", "Reach a winning streak of 50 or more"),
    ARROWS_1000("Arrow Sweeper", "Remove 1,000 total arrows"),
    ARROWS_10000("Maze Titan", "Remove 10,000 total arrows"),
    DAILY_FIRST("Daily Challenger", "Complete your first Daily Puzzle"),
    DAILY_7("Weekly Devotee", "Complete 7 Daily Puzzles"),
    TIER_EASY("Easy Explorer", "Advance to Easy difficulty (Level 11+)"),
    TIER_NORMAL("Normal Navigator", "Advance to Normal difficulty (Level 31+)"),
    TIER_CHALLENGING("Challenger", "Advance to Challenging difficulty (Level 51+)"),
    TIER_ADVANCED("Advanced Strategist", "Advance to Advanced difficulty (Level 81+)"),
    TIER_EXPERT("Expert Tactician", "Advance to Expert difficulty (Level 121+)"),
    TIER_MASTER("Master Architect", "Advance to Master difficulty (Level 201+)"),
    TIER_GRANDMASTER("Grandmaster Mind", "Advance to Grandmaster difficulty (Level 351+)"),
    TIER_GENIUS("Genius Mind", "Advance to Genius difficulty (Level 601+)"),
    TIER_INFINITE("Infinite Ascendant", "Advance to Infinite Master (Level 1,001+)")
}

data class TierPerformanceStats(
    val completed: Int = 0,
    val totalTimeMillis: Long = 0L,
    val fastestTimeMillis: Long = 0L,
    val mistakes: Int = 0,
    val perfectClears: Int = 0
) {
    val averageTimeMillis: Long
        get() = if (completed > 0) totalTimeMillis / completed else 0L
}

data class PuzzleBoard(
    val level: Int,
    val seed: Long,
    val gridRows: Int,
    val gridCols: Int,
    val tier: DifficultyTier,
    val arrows: List<ArrowPiece>,
    val verifiedSolutionOrder: List<Int>,
    val rowDotCounts: List<Int>? = null,
    val isMilestone: Boolean = false,
    val variationName: String = "Standard",
    val difficultyMetrics: DifficultyMetrics? = null
) {
    val gridSize: Int get() = maxOf(gridRows, gridCols)

    fun isCellActive(row: Int, col: Int): Boolean {
        if (row !in 0 until gridRows || col !in 0 until gridCols) return false
        val counts = rowDotCounts ?: return true
        val count = counts.getOrNull(row)?.coerceIn(1, gridCols) ?: return false
        val startCol = (gridCols - count) / 2
        return col in startCol until (startCol + count)
    }

    fun layoutSignature(): Long {
        var hash = 1125899906842597L
        hash = hash * 31L + gridRows
        hash = hash * 31L + gridCols
        for (arrow in arrows) {
            hash = hash * 31L + arrow.direction.ordinal
            for (cell in arrow.cells) {
                hash = hash * 31L + (cell.row * 97 + cell.col)
            }
        }
        return hash
    }
}

data class MoveRecord(
    val arrow: ArrowPiece
)

data class LevelCompletionSummary(
    val level: Int,
    val mode: GameMode,
    val tier: DifficultyTier,
    val arrowsRemoved: Int,
    val timeMillis: Long,
    val mistakes: Int,
    val hintsUsed: Int,
    val pointsEarned: Int,
    val perfectBonus: Int,
    val speedBonus: Int,
    val noHintBonus: Int,
    val streakBonus: Int,
    val currentStreak: Int,
    val newlyUnlockedAchievements: List<AchievementId> = emptyList(),
    val isNewBestStreak: Boolean = false,
    val isNewFastestTime: Boolean = false,
    val isNewBestScore: Boolean = false
)

data class PlayerStats(
    val currentAdventureLevel: Int = 1,
    val highestUnlockedLevel: Int = 1,
    val totalScore: Long = 0L,
    val bestScore: Long = 0L,
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val totalPuzzlesCompleted: Int = 0,
    val totalArrowsRemoved: Int = 0,
    val totalMistakes: Int = 0,
    val totalHintsUsed: Int = 0,
    val totalSolveTimeMillis: Long = 0L,
    val fastestSolveTimeMillis: Long = 0L,
    val perfectClears: Int = 0,
    val hintCredits: Int = 5,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val darkMode: Boolean = false,
    val boardTheme: BoardTheme = BoardTheme.CLASSIC_LIGHT,
    val endlessPuzzlesCompleted: Int = 0,
    val endlessBestStreak: Int = 0,
    val endlessTotalTimeMillis: Long = 0L,
    val endlessTotalTaps: Int = 0,
    val endlessSuccessfulTaps: Int = 0,
    val unlockedAchievements: Set<AchievementId> = emptySet(),
    val tierStats: Map<DifficultyTier, TierPerformanceStats> = emptyMap(),
    val completedDailyDates: Set<String> = emptySet()
) {
    val averageSolveTimeMillis: Long
        get() = if (totalPuzzlesCompleted > 0) totalSolveTimeMillis / totalPuzzlesCompleted else 0L
}
