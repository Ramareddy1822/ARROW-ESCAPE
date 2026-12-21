package com.sr.arrowescape.storage

import android.content.Context
import com.sr.arrowescape.model.AchievementId
import com.sr.arrowescape.model.BoardTheme
import com.sr.arrowescape.model.DifficultyTier
import com.sr.arrowescape.model.GameMode
import com.sr.arrowescape.model.PlayerStats
import com.sr.arrowescape.model.TierPerformanceStats
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SavedSessionState(
    val mode: GameMode,
    val level: Int,
    val gridRows: Int,
    val gridCols: Int,
    val seed: Long,
    val remainingArrowIds: List<Int>,
    val removedHistoryIds: List<Int>,
    val mistakes: Int,
    val hintsUsed: Int,
    val elapsedMillis: Long,
    val rowDotCounts: List<Int>? = null
)

class GameStorage(private val context: Context) {

    private val prefs = context.getSharedPreferences("arrow_escape_prefs", Context.MODE_PRIVATE)
    private val historyFile = File(context.filesDir, "arrow_escape_history.json")
    private var cachedHistory: JSONObject? = null

    init {
        migrateLegacyStorageIfNeeded()
    }

    private fun migrateLegacyStorageIfNeeded() {
        val currentVersion = prefs.getInt(KEY_SCHEMA_VERSION, 1)
        if (currentVersion >= CURRENT_SCHEMA_VERSION && historyFile.exists()) return

        val historyObj = loadHistoryJson()

        // Migrate legacy level_seeds from SharedPreferences -> local JSON file
        val legacySeeds = prefs.getString(KEY_LEVEL_SEEDS, null)
        if (legacySeeds != null && !historyObj.has("levelSeeds")) {
            try {
                historyObj.put("levelSeeds", JSONObject(legacySeeds))
            } catch (_: Exception) {
            }
        }

        // Migrate legacy recent_signatures from SharedPreferences -> local JSON file
        val legacySigs = prefs.getString(KEY_RECENT_SIGNATURES, null)
        if (legacySigs != null && !historyObj.has("recentSignatures")) {
            try {
                historyObj.put("recentSignatures", JSONArray(legacySigs))
            } catch (_: Exception) {
            }
        }

        // Retroactively unlock milestone achievements if upgrading from v1 with existing progress
        val totalDone = prefs.getInt(KEY_TOTAL_PUZZLES, 0)
        val bestStreak = prefs.getInt(KEY_BEST_STREAK, 0)
        if (totalDone > 0) {
            val achArr = historyObj.optJSONArray("achievements") ?: JSONArray()
            val existing = HashSet<String>()
            for (i in 0 until achArr.length()) existing.add(achArr.getString(i))
            if (totalDone >= 1 && existing.add(AchievementId.FIRST_PUZZLE.name)) achArr.put(AchievementId.FIRST_PUZZLE.name)
            if (totalDone >= 100 && existing.add(AchievementId.PUZZLES_100.name)) achArr.put(AchievementId.PUZZLES_100.name)
            if (totalDone >= 500 && existing.add(AchievementId.PUZZLES_500.name)) achArr.put(AchievementId.PUZZLES_500.name)
            if (totalDone >= 1000 && existing.add(AchievementId.PUZZLES_1000.name)) achArr.put(AchievementId.PUZZLES_1000.name)
            if (totalDone >= 10000 && existing.add(AchievementId.PUZZLES_10000.name)) achArr.put(AchievementId.PUZZLES_10000.name)
            if (bestStreak >= 5 && existing.add(AchievementId.LONG_STREAK.name)) achArr.put(AchievementId.LONG_STREAK.name)
            historyObj.put("achievements", achArr)
        }

        saveHistoryJson(historyObj)
        prefs.edit().putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION).apply()
    }

    private fun loadHistoryJson(): JSONObject {
        cachedHistory?.let { return it }
        val loaded = if (historyFile.exists()) {
            try {
                JSONObject(historyFile.readText())
            } catch (_: Exception) {
                JSONObject()
            }
        } else {
            JSONObject()
        }
        cachedHistory = loaded
        return loaded
    }

    private fun saveHistoryJson(obj: JSONObject) {
        cachedHistory = obj
        try {
            val tmp = File(context.filesDir, "arrow_escape_history.json.tmp")
            tmp.writeText(obj.toString())
            if (!tmp.renameTo(historyFile)) {
                historyFile.writeText(obj.toString())
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun loadStats(): PlayerStats {
        val history = loadHistoryJson()

        val achievements = HashSet<AchievementId>()
        val achArr = history.optJSONArray("achievements")
        if (achArr != null) {
            for (i in 0 until achArr.length()) {
                AchievementId.entries.firstOrNull { it.name == achArr.getString(i) }?.let {
                    achievements.add(it)
                }
            }
        }

        val tierStats = LinkedHashMap<DifficultyTier, TierPerformanceStats>()
        val tierObj = history.optJSONObject("tierStats")
        if (tierObj != null) {
            for (tier in DifficultyTier.entries) {
                val tJson = tierObj.optJSONObject(tier.name) ?: continue
                tierStats[tier] = TierPerformanceStats(
                    completed = tJson.optInt("completed", 0),
                    totalTimeMillis = tJson.optLong("totalTimeMillis", 0L),
                    fastestTimeMillis = tJson.optLong("fastestTimeMillis", 0L),
                    mistakes = tJson.optInt("mistakes", 0),
                    perfectClears = tJson.optInt("perfectClears", 0)
                )
            }
        }

        val dailyDates = HashSet<String>()
        val dailyArr = history.optJSONArray("completedDailyDates")
        if (dailyArr != null) {
            for (i in 0 until dailyArr.length()) {
                dailyDates.add(dailyArr.getString(i))
            }
        }

        return PlayerStats(
            currentAdventureLevel = prefs.getInt(KEY_CURRENT_LEVEL, 1),
            highestUnlockedLevel = prefs.getInt(KEY_HIGHEST_UNLOCKED, 1),
            totalScore = prefs.getLong(KEY_TOTAL_SCORE, 0L),
            bestScore = prefs.getLong(KEY_BEST_SCORE, 0L),
            currentStreak = prefs.getInt(KEY_CURRENT_STREAK, 0),
            bestStreak = prefs.getInt(KEY_BEST_STREAK, 0),
            totalPuzzlesCompleted = prefs.getInt(KEY_TOTAL_PUZZLES, 0),
            totalArrowsRemoved = prefs.getInt(KEY_TOTAL_ARROWS, 0),
            totalMistakes = prefs.getInt(KEY_TOTAL_MISTAKES, 0),
            totalHintsUsed = prefs.getInt(KEY_TOTAL_HINTS, 0),
            totalSolveTimeMillis = prefs.getLong(KEY_TOTAL_SOLVE_TIME, 0L),
            fastestSolveTimeMillis = prefs.getLong(KEY_FASTEST_SOLVE_TIME, 0L),
            perfectClears = prefs.getInt(KEY_PERFECT_CLEARS, 0),
            hintCredits = prefs.getInt(KEY_HINT_CREDITS, 5),
            soundEnabled = prefs.getBoolean(KEY_SOUND_ENABLED, true),
            vibrationEnabled = prefs.getBoolean(KEY_VIBRATION_ENABLED, true),
            darkMode = prefs.getBoolean(KEY_DARK_MODE, false),
            boardTheme = BoardTheme.fromNameSafe(prefs.getString(KEY_BOARD_THEME, null)),
            endlessPuzzlesCompleted = prefs.getInt(KEY_ENDLESS_COMPLETED, 0),
            endlessBestStreak = prefs.getInt(KEY_ENDLESS_BEST_STREAK, 0),
            endlessTotalTimeMillis = prefs.getLong(KEY_ENDLESS_TIME, 0L),
            endlessTotalTaps = prefs.getInt(KEY_ENDLESS_TAPS, 0),
            endlessSuccessfulTaps = prefs.getInt(KEY_ENDLESS_SUCCESS_TAPS, 0),
            unlockedAchievements = achievements,
            tierStats = tierStats,
            completedDailyDates = dailyDates
        )
    }

    fun saveStats(stats: PlayerStats) {
        prefs.edit()
            .putInt(KEY_CURRENT_LEVEL, stats.currentAdventureLevel)
            .putInt(KEY_HIGHEST_UNLOCKED, stats.highestUnlockedLevel)
            .putLong(KEY_TOTAL_SCORE, stats.totalScore)
            .putLong(KEY_BEST_SCORE, stats.bestScore)
            .putInt(KEY_CURRENT_STREAK, stats.currentStreak)
            .putInt(KEY_BEST_STREAK, stats.bestStreak)
            .putInt(KEY_TOTAL_PUZZLES, stats.totalPuzzlesCompleted)
            .putInt(KEY_TOTAL_ARROWS, stats.totalArrowsRemoved)
            .putInt(KEY_TOTAL_MISTAKES, stats.totalMistakes)
            .putInt(KEY_TOTAL_HINTS, stats.totalHintsUsed)
            .putLong(KEY_TOTAL_SOLVE_TIME, stats.totalSolveTimeMillis)
            .putLong(KEY_FASTEST_SOLVE_TIME, stats.fastestSolveTimeMillis)
            .putInt(KEY_PERFECT_CLEARS, stats.perfectClears)
            .putInt(KEY_HINT_CREDITS, stats.hintCredits)
            .putBoolean(KEY_SOUND_ENABLED, stats.soundEnabled)
            .putBoolean(KEY_VIBRATION_ENABLED, stats.vibrationEnabled)
            .putBoolean(KEY_DARK_MODE, stats.darkMode)
            .putString(KEY_BOARD_THEME, stats.boardTheme.name)
            .putInt(KEY_ENDLESS_COMPLETED, stats.endlessPuzzlesCompleted)
            .putInt(KEY_ENDLESS_BEST_STREAK, stats.endlessBestStreak)
            .putLong(KEY_ENDLESS_TIME, stats.endlessTotalTimeMillis)
            .putInt(KEY_ENDLESS_TAPS, stats.endlessTotalTaps)
            .putInt(KEY_ENDLESS_SUCCESS_TAPS, stats.endlessSuccessfulTaps)
            .apply()

        val history = loadHistoryJson()
        val achArr = JSONArray()
        for (a in stats.unlockedAchievements) achArr.put(a.name)
        history.put("achievements", achArr)

        val tierObj = JSONObject()
        for ((tier, tStats) in stats.tierStats) {
            tierObj.put(
                tier.name,
                JSONObject().apply {
                    put("completed", tStats.completed)
                    put("totalTimeMillis", tStats.totalTimeMillis)
                    put("fastestTimeMillis", tStats.fastestTimeMillis)
                    put("mistakes", tStats.mistakes)
                    put("perfectClears", tStats.perfectClears)
                }
            )
        }
        history.put("tierStats", tierObj)

        val dailyArr = JSONArray()
        for (d in stats.completedDailyDates) dailyArr.put(d)
        history.put("completedDailyDates", dailyArr)

        saveHistoryJson(history)
    }

    fun saveLevelSeed(level: Int, seed: Long) {
        val history = loadHistoryJson()
        val seeds = history.optJSONObject("levelSeeds") ?: JSONObject()
        seeds.put(level.toString(), seed)
        history.put("levelSeeds", seeds)
        saveHistoryJson(history)
    }

    fun getLevelSeed(level: Int): Long? {
        val history = loadHistoryJson()
        val seeds = history.optJSONObject("levelSeeds") ?: return null
        return if (seeds.has(level.toString())) seeds.optLong(level.toString()) else null
    }

    fun recordRecentSignature(signature: Long) {
        val list = loadRecentSignatures().toMutableList()
        if (signature !in list) {
            list.add(signature)
        }
        while (list.size > 60) {
            list.removeAt(0)
        }
        val arr = JSONArray()
        for (sig in list) arr.put(sig)
        val history = loadHistoryJson()
        history.put("recentSignatures", arr)
        saveHistoryJson(history)
    }

    fun loadRecentSignatures(): Set<Long> {
        val history = loadHistoryJson()
        val arr = history.optJSONArray("recentSignatures") ?: return emptySet()
        val set = LinkedHashSet<Long>()
        for (i in 0 until arr.length()) {
            set.add(arr.getLong(i))
        }
        return set
    }

    fun saveActiveSession(session: SavedSessionState) {
        val obj = JSONObject().apply {
            put("mode", session.mode.name)
            put("level", session.level)
            put("gridRows", session.gridRows)
            put("gridCols", session.gridCols)
            put("seed", session.seed)
            put("remaining", JSONArray(session.remainingArrowIds))
            put("history", JSONArray(session.removedHistoryIds))
            put("mistakes", session.mistakes)
            put("hintsUsed", session.hintsUsed)
            put("elapsedMillis", session.elapsedMillis)
            if (!session.rowDotCounts.isNullOrEmpty()) {
                put("rowDotCounts", JSONArray(session.rowDotCounts))
            }
        }
        prefs.edit().putString(KEY_ACTIVE_SESSION, obj.toString()).apply()
    }

    fun loadActiveSession(): SavedSessionState? {
        val raw = prefs.getString(KEY_ACTIVE_SESSION, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val mode = GameMode.valueOf(obj.getString("mode"))
            val level = obj.getInt("level")
            val gridRows = obj.optInt("gridRows", 0)
            val gridCols = obj.optInt("gridCols", 0)
            val seed = obj.getLong("seed")
            val remArr = obj.getJSONArray("remaining")
            val histArr = obj.getJSONArray("history")
            val remaining = List(remArr.length()) { remArr.getInt(it) }
            val history = List(histArr.length()) { histArr.getInt(it) }
            val rowDotsArr = obj.optJSONArray("rowDotCounts")
            val rowDotCounts = if (rowDotsArr != null && rowDotsArr.length() > 0) {
                List(rowDotsArr.length()) { rowDotsArr.getInt(it) }
            } else {
                null
            }
            SavedSessionState(
                mode = mode,
                level = level,
                gridRows = gridRows,
                gridCols = gridCols,
                seed = seed,
                remainingArrowIds = remaining,
                removedHistoryIds = history,
                mistakes = obj.optInt("mistakes", 0),
                hintsUsed = obj.optInt("hintsUsed", 0),
                elapsedMillis = obj.optLong("elapsedMillis", 0L),
                rowDotCounts = rowDotCounts
            )
        } catch (_: Exception) {
            null
        }
    }

    fun clearActiveSession() {
        prefs.edit().remove(KEY_ACTIVE_SESSION).apply()
    }

    fun saveLanguageCode(code: String) {
        prefs.edit().putString(KEY_LANGUAGE_CODE, code).apply()
    }

    fun loadLanguageCode(): String? = prefs.getString(KEY_LANGUAGE_CODE, null)

    fun resetAllProgress() {
        val sound = prefs.getBoolean(KEY_SOUND_ENABLED, true)
        val vib = prefs.getBoolean(KEY_VIBRATION_ENABLED, true)
        val theme = prefs.getString(KEY_BOARD_THEME, BoardTheme.CLASSIC_LIGHT.name)
        val lang = prefs.getString(KEY_LANGUAGE_CODE, null)
        prefs.edit().clear()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putBoolean(KEY_SOUND_ENABLED, sound)
            .putBoolean(KEY_VIBRATION_ENABLED, vib)
            .putString(KEY_BOARD_THEME, theme)
            .apply {
                if (lang != null) putString(KEY_LANGUAGE_CODE, lang)
            }
            .apply()
        cachedHistory = JSONObject()
        if (historyFile.exists()) {
            historyFile.delete()
        }
    }

    companion object {
        private const val CURRENT_SCHEMA_VERSION = 2
        private const val KEY_SCHEMA_VERSION = "storage_schema_version"
        private const val KEY_CURRENT_LEVEL = "current_adventure_level"
        private const val KEY_HIGHEST_UNLOCKED = "highest_unlocked_level"
        private const val KEY_TOTAL_SCORE = "total_score"
        private const val KEY_BEST_SCORE = "best_score"
        private const val KEY_CURRENT_STREAK = "current_streak"
        private const val KEY_BEST_STREAK = "best_streak"
        private const val KEY_TOTAL_PUZZLES = "total_puzzles_completed"
        private const val KEY_TOTAL_ARROWS = "total_arrows_removed"
        private const val KEY_TOTAL_MISTAKES = "total_mistakes"
        private const val KEY_TOTAL_HINTS = "total_hints_used"
        private const val KEY_TOTAL_SOLVE_TIME = "total_solve_time_ms"
        private const val KEY_FASTEST_SOLVE_TIME = "fastest_solve_time_ms"
        private const val KEY_PERFECT_CLEARS = "perfect_clears"
        private const val KEY_HINT_CREDITS = "hint_credits"
        private const val KEY_SOUND_ENABLED = "sound_enabled"
        private const val KEY_VIBRATION_ENABLED = "vibration_enabled"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_BOARD_THEME = "board_theme"
        private const val KEY_ENDLESS_COMPLETED = "endless_completed"
        private const val KEY_ENDLESS_BEST_STREAK = "endless_best_streak"
        private const val KEY_ENDLESS_TIME = "endless_total_time"
        private const val KEY_ENDLESS_TAPS = "endless_total_taps"
        private const val KEY_ENDLESS_SUCCESS_TAPS = "endless_success_taps"
        private const val KEY_LEVEL_SEEDS = "level_seeds"
        private const val KEY_RECENT_SIGNATURES = "recent_signatures"
        private const val KEY_ACTIVE_SESSION = "active_session"
        private const val KEY_LANGUAGE_CODE = "app_language_code"
    }
}
