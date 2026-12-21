package com.sr.arrowescape

import android.animation.ValueAnimator
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.text.NumberFormat
import java.util.concurrent.Executors
import com.sr.arrowescape.audio.SoundManager
import com.sr.arrowescape.engine.PuzzleGenerator
import com.sr.arrowescape.engine.PuzzleSolver
import com.sr.arrowescape.i18n.AppLanguage
import com.sr.arrowescape.i18n.AppStrings
import com.sr.arrowescape.model.AchievementId
import com.sr.arrowescape.model.ArrowPiece
import com.sr.arrowescape.model.BoardTheme
import com.sr.arrowescape.model.DifficultyTier
import com.sr.arrowescape.model.GameMode
import com.sr.arrowescape.model.LevelCompletionSummary
import com.sr.arrowescape.model.MoveRecord
import com.sr.arrowescape.model.PlayerStats
import com.sr.arrowescape.model.PuzzleBoard
import com.sr.arrowescape.model.TierPerformanceStats
import com.sr.arrowescape.storage.GameStorage
import com.sr.arrowescape.storage.SavedSessionState
import com.sr.arrowescape.ui.IconType
import com.sr.arrowescape.ui.LevelMapView
import com.sr.arrowescape.ui.PuzzleBoardView
import com.sr.arrowescape.ui.SleekProgressView
import com.sr.arrowescape.ui.TierPerformanceChartView
import com.sr.arrowescape.ui.TierPromotionEmblemView
import com.sr.arrowescape.ui.TierRoadmapView
import com.sr.arrowescape.ui.ToggleSwitchView
import com.sr.arrowescape.ui.UiColors
import com.sr.arrowescape.ui.VectorIconView
import com.sr.arrowescape.ui.attachSpringTouch
import com.sr.arrowescape.ui.dp
import com.sr.arrowescape.ui.formatDuration
import com.sr.arrowescape.ui.makeCircleIconButton
import com.sr.arrowescape.ui.makeDockActionItem
import com.sr.arrowescape.ui.makeModeCard
import com.sr.arrowescape.ui.makePrimaryButton
import com.sr.arrowescape.ui.makeRoundedBg
import com.sr.arrowescape.ui.makeSecondaryButton
import com.sr.arrowescape.ui.makeStatRow
import com.sr.arrowescape.ui.makeStyledInput
import com.sr.arrowescape.ui.pulseView
import com.sr.arrowescape.ui.shakeView
import com.sr.arrowescape.ui.spinView

class MainActivity : ComponentActivity() {

    private enum class Screen {
        HOME, GAME, LEVEL_SELECT, STATS, ACHIEVEMENTS, SETTINGS
    }

    private lateinit var storage: GameStorage
    private lateinit var soundManager: SoundManager
    private lateinit var stats: PlayerStats

    private lateinit var rootContainer: FrameLayout
    private lateinit var screenHost: FrameLayout
    private lateinit var modalHost: FrameLayout
    private var currentScreen: Screen = Screen.HOME
    private var subScreenReturnToSettings: Boolean = false
    private var settingsReturnToGame: Boolean = false

    // Active game state
    private var activeMode: GameMode = GameMode.INFINITE_ADVENTURE
    private var activeDailyDateKey: String? = null
    private var selectedGridRows: Int? = null
    private var selectedGridCols: Int? = null
    private var selectedRowDotCounts: List<Int>? = null
    private var currentBoard: PuzzleBoard? = null
    private var activeArrows: MutableList<ArrowPiece> = mutableListOf()
    private val undoStack: MutableList<MoveRecord> = mutableListOf()
    private var levelMistakes: Int = 0
    private var levelHintsUsed: Int = 0
    private var levelCombo: Int = 0
    private var accumulatedElapsedMillis: Long = 0L
    private var sessionStartTimestamp: Long = 0L
    private var isPaused: Boolean = false
    private var isLevelCompleted: Boolean = false
    private var endlessSessionCompleted: Int = 0
    private var endlessSessionStreak: Int = 0

    // Solution preview state
    private var solutionPreviewActive: Boolean = false

    // UI references for Game screen
    private var boardView: PuzzleBoardView? = null
    private var topLevelText: TextView? = null
    private var topTierText: TextView? = null
    private var topScoreText: TextView? = null
    private var topMistakesText: TextView? = null
    private var endlessBarText: TextView? = null
    private var feedbackBanner: TextView? = null
    private var bottomLevelLabel: TextView? = null
    private var bottomRemainingLabel: TextView? = null
    private var bottomProgressLabel: TextView? = null
    private var progressBar: SleekProgressView? = null
    private var hintButton: LinearLayout? = null
    private var hintLabelView: TextView? = null
    private var undoButton: LinearLayout? = null
    private var restartButton: LinearLayout? = null
    private var solutionButton: LinearLayout? = null
    private var solutionLabelView: TextView? = null
    private var autoCheckButton: LinearLayout? = null
    private var homeLogoAnimator: ValueAnimator? = null
    private val puzzleExecutor = Executors.newSingleThreadExecutor()
    private var generationRequestId: Long = 0L

    private val timerHandler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            if (currentScreen == Screen.GAME && !isPaused && !isLevelCompleted) {
                updateEndlessBar()
                timerHandler.postDelayed(this, 1000L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        storage = GameStorage(this)
        soundManager = SoundManager(this)
        stats = storage.loadStats()
        AppStrings.currentLanguage = AppLanguage.fromCode(storage.loadLanguageCode())
            ?: AppLanguage.fromSystemLocale()
        soundManager.soundEnabled = stats.soundEnabled
        soundManager.vibrationEnabled = stats.vibrationEnabled
        UiColors.applyDarkMode(stats.darkMode)

        rootContainer = FrameLayout(this).apply {
            setBackgroundColor(UiColors.BG_WHITE)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        applyStatusBarTheme(stats.darkMode)
        screenHost = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        modalHost = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(Color.argb(145, 15, 23, 42))
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        rootContainer.addView(screenHost)
        rootContainer.addView(modalHost)
        setContentView(rootContainer)

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            screenHost.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            modalHost.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            private var lastBackPressedAtMillis = 0L
            private var exitToast: Toast? = null

            override fun handleOnBackPressed() {
                if (modalHost.visibility == View.VISIBLE && !isLevelCompleted) {
                    if (isPaused) resumeGame() else dismissModal()
                    return
                }
                when (currentScreen) {
                    Screen.HOME -> {
                        val now = System.currentTimeMillis()
                        if (now - lastBackPressedAtMillis <= 2000L) {
                            exitToast?.cancel()
                            finish()
                        } else {
                            lastBackPressedAtMillis = now
                            exitToast?.cancel()
                            exitToast = Toast.makeText(
                                this@MainActivity,
                                AppStrings.get("press_back_exit"),
                                Toast.LENGTH_SHORT
                            ).also { it.show() }
                        }
                    }
                    Screen.GAME -> {
                        if (isLevelCompleted) {
                            dismissModal()
                            showHomeScreen()
                        } else if (isPaused) {
                            resumeGame()
                        } else {
                            pauseGame()
                        }
                    }
                    Screen.LEVEL_SELECT, Screen.STATS, Screen.ACHIEVEMENTS -> {
                        if (subScreenReturnToSettings) {
                            showSettingsScreen(settingsReturnToGame)
                        } else {
                            showHomeScreen()
                        }
                    }
                    Screen.SETTINGS -> {
                        if (settingsReturnToGame && currentBoard != null) {
                            renderGameScreen()
                        } else {
                            showHomeScreen()
                        }
                    }
                }
            }
        })

        showSplashScreen()
    }

    private fun showSplashScreen() {
        dismissModal()
        screenHost.removeAllViews()

        val splashLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(UiColors.BG_WHITE)
            setPadding(dp(32), dp(32), dp(32), dp(32))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val emblem = FrameLayout(this).apply {
            background = makeRoundedBg(UiColors.NAVY, 24, context = this@MainActivity)
            elevation = dp(6).toFloat()
            layoutParams = LinearLayout.LayoutParams(dp(80), dp(80)).apply {
                bottomMargin = dp(18)
            }
            addView(VectorIconView(this@MainActivity, IconType.LOGO_ARROW, UiColors.PRIMARY_BTN_TEXT, strokeDp = 3f).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            })
            scaleX = 0.65f
            scaleY = 0.65f
            alpha = 0f
        }
        splashLayout.addView(emblem)

        val title = TextView(this).apply {
            text = "ARROW ESCAPE"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            letterSpacing = 0.08f
            gravity = Gravity.CENTER
            alpha = 0f
        }
        splashLayout.addView(title)

        val subtitle = TextView(this).apply {
            text = "Clear the Arrows. Escape the Maze."
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(24))
            alpha = 0f
        }
        splashLayout.addView(subtitle)

        val loader = SleekProgressView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(140), dp(4))
        }
        splashLayout.addView(loader)

        screenHost.addView(splashLayout)

        emblem.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(420L)
            .setInterpolator(OvershootInterpolator(1.4f))
            .start()
        title.animate().alpha(1f).setStartDelay(140L).setDuration(360L).start()
        subtitle.animate().alpha(1f).setStartDelay(220L).setDuration(360L).start()
        loader.setProgressSmooth(100)

        timerHandler.postDelayed({
            if (!isFinishing && !isDestroyed) {
                showHomeScreen()
            }
        }, 1250L)
    }

    override fun onResume() {
        super.onResume()
        if (currentScreen == Screen.GAME && !isPaused && !isLevelCompleted) {
            sessionStartTimestamp = System.currentTimeMillis()
        }
    }

    override fun onPause() {
        super.onPause()
        if (currentScreen == Screen.GAME && !isLevelCompleted) {
            captureElapsedTime()
            persistActiveSession()
        }
        storage.saveStats(stats)
    }

    override fun onDestroy() {
        super.onDestroy()
        timerHandler.removeCallbacks(timerRunnable)
        homeLogoAnimator?.cancel()
        puzzleExecutor.shutdownNow()
        soundManager.release()
    }

    private fun captureElapsedTime() {
        if (sessionStartTimestamp > 0L && !isPaused && !isLevelCompleted) {
            val now = System.currentTimeMillis()
            accumulatedElapsedMillis += (now - sessionStartTimestamp).coerceAtLeast(0L)
            sessionStartTimestamp = now
        }
    }

    private fun currentElapsedMillis(): Long {
        return if (sessionStartTimestamp > 0L && !isPaused && !isLevelCompleted) {
            accumulatedElapsedMillis + (System.currentTimeMillis() - sessionStartTimestamp).coerceAtLeast(0L)
        } else {
            accumulatedElapsedMillis
        }
    }

    // =========================================================================
    // HOME SCREEN
    // =========================================================================

    private fun showHomeScreen() {
        timerHandler.removeCallbacks(timerRunnable)
        if (currentScreen == Screen.GAME && !isLevelCompleted) {
            captureElapsedTime()
            persistActiveSession()
        }
        homeLogoAnimator?.cancel()
        dismissModal()
        currentScreen = Screen.HOME
        screenHost.removeAllViews()

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(UiColors.BG_WHITE)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(16), dp(20), dp(20))
        }

        // Hero Logo & Top-Right Help Button
        val topBar = FrameLayout(this).apply {
            layoutParams = fullWidthParams(bottomMarginDp = 4)
        }
        val logoBadge = FrameLayout(this).apply {
            background = makeRoundedBg(UiColors.NAVY, 18, context = this@MainActivity)
            elevation = dp(4).toFloat()
            layoutParams = FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER)
            addView(VectorIconView(this@MainActivity, IconType.LOGO_ARROW, UiColors.PRIMARY_BTN_TEXT, strokeDp = 2.6f).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            })
            setOnClickListener {
                soundManager.playArrowEscape()
                spinView(this, 360f)
            }
        }
        val helpBtn = makeCircleIconButton(this, IconType.HINT, UiColors.BG_SOFT, UiColors.NAVY) {
            soundManager.playButtonClick()
            showHowToPlayModal()
        }.apply {
            layoutParams = FrameLayout.LayoutParams(dp(38), dp(38), Gravity.START or Gravity.CENTER_VERTICAL)
        }
        val settingsTopBtn = makeCircleIconButton(this, IconType.SETTINGS, UiColors.BG_SOFT, UiColors.NAVY) {
            soundManager.playButtonClick()
            showSettingsScreen()
        }.apply {
            layoutParams = FrameLayout.LayoutParams(dp(38), dp(38), Gravity.END or Gravity.CENTER_VERTICAL)
        }
        topBar.addView(helpBtn)
        topBar.addView(logoBadge)
        topBar.addView(settingsTopBtn)
        container.addView(topBar)
        homeLogoAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1400L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { anim ->
                val v = anim.animatedValue as Float
                logoBadge.translationX = (v - 0.5f) * dp(6).toFloat()
                logoBadge.scaleX = 1f + v * 0.05f
                logoBadge.scaleY = 1f + v * 0.05f
            }
            start()
        }

        val titleText = TextView(this).apply {
            text = "ARROW ESCAPE"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            gravity = Gravity.CENTER
            letterSpacing = 0.06f
        }
        container.addView(titleText)

        val tagline = TextView(this).apply {
            text = "Clear the Arrows. Escape the Maze. Challenge Your Mind!"
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(20))
        }
        container.addView(tagline)

        // Player Summary Card (3-column clean stats)
        val tier = DifficultyTier.forLevel(stats.currentAdventureLevel)
        val summaryCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(UiColors.BG_SOFT, 20, UiColors.BORDER_LIGHT, context = this@MainActivity)
            elevation = dp(1).toFloat()
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(18) }
        }

        val summaryTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
        }
        val levelLabel = TextView(this).apply {
            text = "Current Progress"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tierBadge = TextView(this).apply {
            text = "${tier.title} (${tierRangeText(tier)}) ▾"
            setTextColor(UiColors.LIGHT_BLUE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            background = makeRoundedBg(UiColors.LIGHT_BLUE_SOFT, 12, context = this@MainActivity)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener {
                soundManager.playButtonClick()
                showTierRoadmapModal()
            }
        }
        summaryTop.addView(levelLabel)
        summaryTop.addView(tierBadge)
        summaryCard.addView(summaryTop)

        val statsGrid = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        fun makeMiniStat(label: String, value: String): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = makeRoundedBg(UiColors.BG_WHITE, 12, UiColors.BORDER_LIGHT, context = this@MainActivity)
            setPadding(dp(8), dp(10), dp(8), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            addView(TextView(this@MainActivity).apply {
                text = value
                setTextColor(UiColors.NAVY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.DEFAULT_BOLD
            })
            addView(TextView(this@MainActivity).apply {
                text = label
                setTextColor(UiColors.MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            })
        }
        statsGrid.addView(makeMiniStat("Level", "${stats.currentAdventureLevel}").apply {
            setOnClickListener {
                soundManager.playButtonClick()
                showLevelSelectScreen()
            }
        })
        statsGrid.addView(makeMiniStat("Score", NumberFormat.getIntegerInstance().format(stats.totalScore)).apply {
            setOnClickListener {
                soundManager.playButtonClick()
                showStatsScreen()
            }
        })
        statsGrid.addView(makeMiniStat("Best Streak", "${stats.bestStreak}").apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = 0
            setOnClickListener {
                soundManager.playButtonClick()
                showAchievementsScreen()
            }
        })
        summaryCard.addView(statsGrid)
        container.addView(summaryCard)

        val savedSession = storage.loadActiveSession()

        // Single Focused Primary CTA (Continue or Play Level)
        val primaryLabel = if (savedSession != null) {
            "Continue  (${if (savedSession.mode == GameMode.ENDLESS_CHALLENGE) "Endless" else "Level ${savedSession.level}"})"
        } else {
            "${AppStrings.get("infinite_adventure")}  •  Level ${stats.currentAdventureLevel}"
        }
        val primaryPlayBtn = makePrimaryButton(
            this,
            primaryLabel,
            fillColor = UiColors.NAVY
        ) {
            soundManager.playButtonClick()
            if (savedSession != null) {
                resumeSavedSession(savedSession)
            } else {
                startLevel(stats.currentAdventureLevel, GameMode.INFINITE_ADVENTURE)
            }
        }.apply {
            layoutParams = fullWidthParams(bottomMarginDp = 12)
        }
        container.addView(primaryPlayBtn)

        // Vertical Stacked Mode Cards: Daily Puzzle & Endless Challenge
        val todayKey = PuzzleGenerator.getTodayDateKey()
        val dailyDone = todayKey in stats.completedDailyDates
        val dailyCard = makeModeCard(
            this,
            title = if (dailyDone) "${AppStrings.get("daily_puzzle")} • ${AppStrings.get("daily_done")}" else AppStrings.get("daily_puzzle"),
            subtitle = "$todayKey • Same global puzzle for everyone today",
            accentColor = if (dailyDone) UiColors.SUCCESS_GREEN else UiColors.AMBER
        ) {
            soundManager.playButtonClick()
            startDailyPuzzle(todayKey)
        }.apply {
            layoutParams = fullWidthParams(bottomMarginDp = 10)
        }
        container.addView(dailyCard)

        val endlessCard = makeModeCard(
            this,
            title = AppStrings.get("endless_challenge"),
            subtitle = "Continuous puzzles • Track speed, streak & accuracy",
            accentColor = UiColors.LIGHT_BLUE
        ) {
            soundManager.playButtonClick()
            endlessSessionCompleted = 0
            endlessSessionStreak = 0
            val startLvl = maxOf(1, stats.currentAdventureLevel)
            startLevel(startLvl, GameMode.ENDLESS_CHALLENGE, forceNewSeed = true)
        }.apply {
            layoutParams = fullWidthParams(bottomMarginDp = 8)
        }
        container.addView(endlessCard)

        // Staggered entrance animation for Home elements
        val animTargets = listOf(summaryCard, primaryPlayBtn, dailyCard, endlessCard)
        animTargets.forEachIndexed { idx, v ->
            v.alpha = 0f
            v.translationY = dp(14).toFloat()
            v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay((idx * 55L))
                .setDuration(240L)
                .start()
        }

        scroll.addView(container)
        screenHost.addView(scroll)
        animateScreenEntrance()
    }

    // =========================================================================
    // GAMEPLAY SCREEN
    // =========================================================================

    private fun startDailyPuzzle(dateKey: String) {
        activeMode = GameMode.DAILY_PUZZLE
        activeDailyDateKey = dateKey
        val board = PuzzleGenerator.generateDailyPuzzle(dateKey)
        currentBoard = board
        activeArrows = board.arrows.toMutableList()
        undoStack.clear()
        levelMistakes = 0
        levelHintsUsed = 0
        levelCombo = 0
        accumulatedElapsedMillis = 0L
        sessionStartTimestamp = System.currentTimeMillis()
        isPaused = false
        isLevelCompleted = false
        solutionPreviewActive = false
        renderGameScreen()
    }

    private fun startLevel(
        level: Int,
        mode: GameMode,
        forceNewSeed: Boolean = false,
        replaySameSeed: Long? = null
    ) {
        activeMode = mode
        val recentSigs = storage.loadRecentSignatures()
        val storedSeed = if (!forceNewSeed && replaySameSeed == null) storage.getLevelSeed(level) else null
        val seedToUse = replaySameSeed ?: storedSeed ?: if (forceNewSeed) {
            PuzzleGenerator.computeSeedForLevel(level, System.nanoTime())
        } else {
            null
        }

        val useCustomOverrides = (mode == GameMode.CUSTOM_BOARD)
        val rowsArg = if (useCustomOverrides) selectedGridRows else null
        val colsArg = if (useCustomOverrides) selectedGridCols else null
        val dotsArg = if (useCustomOverrides) selectedRowDotCounts else null
        val expectedArea = when {
            dotsArg != null -> dotsArg.sum()
            rowsArg != null && colsArg != null -> rowsArg * colsArg
            level >= 1000 -> 1600
            else -> 0
        }

        val applyGeneratedBoard: (PuzzleBoard) -> Unit = { board ->
            if (mode == GameMode.INFINITE_ADVENTURE) {
                storage.saveLevelSeed(level, board.seed)
            }
            storage.recordRecentSignature(board.layoutSignature())

            currentBoard = board
            activeArrows = board.arrows.toMutableList()
            undoStack.clear()
            levelMistakes = 0
            levelHintsUsed = 0
            levelCombo = 0
            accumulatedElapsedMillis = 0L
            sessionStartTimestamp = System.currentTimeMillis()
            isPaused = false
            isLevelCompleted = false
            solutionPreviewActive = false

            persistActiveSession()
            renderGameScreen()
        }

        if (expectedArea >= 900) {
            val reqId = ++generationRequestId
            val displayRows = dotsArg?.size ?: rowsArg ?: 45
            val displayCols = dotsArg?.maxOrNull() ?: colsArg ?: 45
            showGenerationLoadingModal(displayRows, displayCols)
            puzzleExecutor.execute {
                val board = PuzzleGenerator.generatePuzzle(
                    level = level,
                    gridRowsOverride = rowsArg,
                    gridColsOverride = colsArg,
                    rowDotCountsOverride = dotsArg,
                    seedOverride = seedToUse,
                    recentSignatures = recentSigs
                )
                runOnUiThread {
                    if (isFinishing || isDestroyed || reqId != generationRequestId) return@runOnUiThread
                    dismissModal()
                    applyGeneratedBoard(board)
                }
            }
        } else {
            val reqId = ++generationRequestId
            val board = PuzzleGenerator.generatePuzzle(
                level = level,
                gridRowsOverride = rowsArg,
                gridColsOverride = colsArg,
                rowDotCountsOverride = dotsArg,
                seedOverride = seedToUse,
                recentSignatures = recentSigs
            )
            if (reqId == generationRequestId) {
                applyGeneratedBoard(board)
            }
        }
    }

    private fun showGenerationLoadingModal(rows: Int, cols: Int) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = makeRoundedBg(UiColors.BG_WHITE, 24, UiColors.BORDER_LIGHT, 1, this@MainActivity)
            setPadding(dp(28), dp(24), dp(28), dp(24))
            addView(ProgressBar(this@MainActivity).apply {
                isIndeterminate = true
            }, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                bottomMargin = dp(14)
            })
            addView(TextView(this@MainActivity).apply {
                text = "Generating ${rows}×${cols} Maze…"
                setTextColor(UiColors.NAVY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                gravity = Gravity.CENTER
            })
            addView(TextView(this@MainActivity).apply {
                text = "Verifying 100% solvable paths"
                setTextColor(UiColors.MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, 0)
            })
        }
        showModalCard(card, dismissOnOutsideTap = false)
    }

    private fun resumeSavedSession(session: SavedSessionState) {
        activeMode = session.mode
        val rowsArg = if (session.gridRows > 0) session.gridRows else null
        val colsArg = if (session.gridCols > 0) session.gridCols else null
        val dotsArg = session.rowDotCounts
        val expectedArea = dotsArg?.sum() ?: ((rowsArg ?: 0) * (colsArg ?: 0))

        val applyResumedBoard: (PuzzleBoard) -> Unit = { board ->
            val byId = board.arrows.associateBy { it.id }
            val remaining = session.remainingArrowIds.mapNotNull { byId[it] }

            if (remaining.isEmpty() ||
                remaining.size != session.remainingArrowIds.size ||
                (session.remainingArrowIds.size + session.removedHistoryIds.size) != board.arrows.size
            ) {
                storage.clearActiveSession()
                if (session.mode == GameMode.CUSTOM_BOARD) {
                    if (session.gridRows > 0) selectedGridRows = session.gridRows
                    if (session.gridCols > 0) selectedGridCols = session.gridCols
                    selectedRowDotCounts = session.rowDotCounts
                    startLevel(session.level, GameMode.CUSTOM_BOARD, forceNewSeed = true)
                } else {
                    startLevel(stats.currentAdventureLevel, GameMode.INFINITE_ADVENTURE)
                }
            } else {
                currentBoard = board
                activeArrows = remaining.toMutableList()
                undoStack.clear()
                for (id in session.removedHistoryIds) {
                    byId[id]?.let { undoStack.add(MoveRecord(it)) }
                }
                levelMistakes = session.mistakes
                levelHintsUsed = session.hintsUsed
                accumulatedElapsedMillis = session.elapsedMillis
                sessionStartTimestamp = System.currentTimeMillis()
                isPaused = false
                isLevelCompleted = false
                solutionPreviewActive = false

                renderGameScreen()
            }
        }

        if (expectedArea >= 900) {
            val reqId = ++generationRequestId
            showGenerationLoadingModal(dotsArg?.size ?: rowsArg ?: 45, dotsArg?.maxOrNull() ?: colsArg ?: 45)
            puzzleExecutor.execute {
                val board = PuzzleGenerator.generatePuzzle(
                    level = session.level,
                    gridRowsOverride = rowsArg,
                    gridColsOverride = colsArg,
                    rowDotCountsOverride = dotsArg,
                    seedOverride = session.seed
                )
                runOnUiThread {
                    if (isFinishing || isDestroyed || reqId != generationRequestId) return@runOnUiThread
                    dismissModal()
                    applyResumedBoard(board)
                }
            }
        } else {
            val board = PuzzleGenerator.generatePuzzle(
                level = session.level,
                gridRowsOverride = rowsArg,
                gridColsOverride = colsArg,
                rowDotCountsOverride = dotsArg,
                seedOverride = session.seed
            )
            applyResumedBoard(board)
        }
    }

    private fun renderGameScreen() {
        dismissModal()
        currentScreen = Screen.GAME
        screenHost.removeAllViews()

        val board = currentBoard ?: return

        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiColors.BG_WHITE)
            setPadding(dp(14), dp(10), dp(14), dp(12))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // TOP SECTION
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = fullWidthParams(bottomMarginDp = 8)
        }

        val levelCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        topLevelText = TextView(this).apply {
            text = "LEVEL ${board.level}"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.DEFAULT_BOLD
        }
        topTierText = TextView(this).apply {
            text = "${board.tier.title} • ${board.gridRows}×${board.gridCols}"
            setTextColor(UiColors.LIGHT_BLUE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener {
                soundManager.playButtonClick()
                showGridSizePicker(restartCurrentLevel = true)
            }
        }
        levelCol.addView(topLevelText)
        levelCol.addView(topTierText)
        topBar.addView(levelCol)

        topScoreText = TextView(this).apply {
            text = "Score\n${stats.totalScore}"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = makeRoundedBg(UiColors.BG_SOFT, 12, UiColors.BORDER_LIGHT, context = this@MainActivity)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
        }
        topBar.addView(topScoreText)

        topMistakesText = TextView(this).apply {
            text = "Mistakes\n$levelMistakes"
            setTextColor(UiColors.NAVY_SOFT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = makeRoundedBg(UiColors.BG_SOFT, 12, UiColors.BORDER_LIGHT, context = this@MainActivity)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
        }
        topBar.addView(topMistakesText)

        val pauseBtn = makeCircleIconButton(this, IconType.PAUSE) {
            soundManager.playButtonClick()
            pauseGame()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6)
        }
        topBar.addView(pauseBtn)

        val settingsBtn = makeCircleIconButton(this, IconType.SETTINGS) {
            soundManager.playButtonClick()
            captureElapsedTime()
            persistActiveSession()
            showSettingsScreen(returnToGame = true)
        }
        topBar.addView(settingsBtn)

        mainLayout.addView(topBar)

        // Optional Endless Challenge HUD bar
        if (activeMode == GameMode.ENDLESS_CHALLENGE) {
            endlessBarText = TextView(this).apply {
                setTextColor(UiColors.NAVY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = makeRoundedBg(UiColors.LIGHT_BLUE_SOFT, 10, context = this@MainActivity)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                layoutParams = fullWidthParams(bottomMarginDp = 6)
            }
            mainLayout.addView(endlessBarText)
            updateEndlessBar()
        } else {
            endlessBarText = null
        }

        // Feedback Banner
        feedbackBanner = TextView(this).apply {
            text = "Tap an arrow with a clear path to escape"
            setTextColor(UiColors.NAVY_SOFT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = makeRoundedBg(UiColors.BG_SOFT, 12, UiColors.BORDER_LIGHT, context = this@MainActivity)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            layoutParams = fullWidthParams(bottomMarginDp = 8)
        }
        mainLayout.addView(feedbackBanner)

        // CENTER SECTION: Large Interactive Puzzle Board + Floating Zoom Controls
        val boardFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val zoomBadge = TextView(this).apply {
            text = "1.0×"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener {
                soundManager.playButtonClick()
                boardView?.resetZoom()
            }
        }
        val pView = PuzzleBoardView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBoardTheme(stats.boardTheme)
            setPuzzleState(board.gridRows, board.gridCols, activeArrows, board.rowDotCounts)
            onArrowTapped = { arrow -> handleArrowTap(arrow) }
            onZoomChanged = { scale ->
                zoomBadge.text = String.format("%.1f×", scale)
            }
        }
        boardView = pView
        boardFrame.addView(pView)

        val zoomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeRoundedBg(UiColors.CARD_BG, 14, UiColors.BORDER_LIGHT, context = this@MainActivity)
            elevation = dp(3).toFloat()
            setPadding(dp(6), dp(4), dp(6), dp(4))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            ).apply {
                marginEnd = dp(10)
                bottomMargin = dp(10)
            }
        }
        zoomBar.addView(VectorIconView(this, IconType.MINUS, UiColors.NAVY, strokeDp = 2f).apply {
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(26))
            setOnClickListener {
                soundManager.playButtonClick()
                boardView?.zoomOut()
            }
        })
        zoomBar.addView(zoomBadge)
        zoomBar.addView(VectorIconView(this, IconType.PLUS, UiColors.NAVY, strokeDp = 2f).apply {
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(26))
            setOnClickListener {
                soundManager.playButtonClick()
                boardView?.zoomIn()
            }
        })
        boardFrame.addView(zoomBar)
        mainLayout.addView(boardFrame)

        // BOTTOM SECTION: Progress + Controls
        val progressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(4))
        }
        bottomLevelLabel = TextView(this).apply {
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
        }
        bottomRemainingLabel = TextView(this).apply {
            setTextColor(UiColors.NAVY_SOFT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        bottomProgressLabel = TextView(this).apply {
            setTextColor(UiColors.LIGHT_BLUE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
        }
        progressRow.addView(bottomLevelLabel)
        progressRow.addView(bottomRemainingLabel)
        progressRow.addView(bottomProgressLabel)
        mainLayout.addView(progressRow)

        progressBar = SleekProgressView(this).apply {
            layoutParams = fullWidthParams(bottomMarginDp = 12).apply {
                height = dp(5)
            }
        }
        mainLayout.addView(progressBar)

        // Single clean 5-action studio dock
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeRoundedBg(UiColors.BG_SOFT, 16, UiColors.BORDER_LIGHT, 2, context = this@MainActivity)
            setPadding(dp(6), dp(4), dp(6), dp(4))
            layoutParams = fullWidthParams(bottomMarginDp = 0)
        }
        hintButton = makeDockActionItem(this, IconType.HINT, "Hint (${stats.hintCredits})", highlight = true) {
            soundManager.playButtonClick()
            hintButton?.let { pulseView(it) }
            triggerHint()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            hintLabelView = getChildAt(1) as? TextView
        }
        undoButton = makeDockActionItem(this, IconType.UNDO, "Undo") {
            soundManager.playButtonClick()
            undoButton?.let { spinView(it.getChildAt(0), -360f) }
            triggerUndo()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        restartButton = makeDockActionItem(this, IconType.RESTART, "Restart") {
            soundManager.playButtonClick()
            restartButton?.let { spinView(it.getChildAt(0), 360f) }
            triggerRestart()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        solutionButton = makeDockActionItem(this, IconType.SOLVE, "Solve") {
            soundManager.playButtonClick()
            solutionButton?.let { pulseView(it) }
            triggerSolutionPreview()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            solutionLabelView = getChildAt(1) as? TextView
        }
        autoCheckButton = makeDockActionItem(this, IconType.CHECK, "Check") {
            soundManager.playButtonClick()
            autoCheckButton?.let { pulseView(it) }
            triggerAutoCheck()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        dock.addView(hintButton)
        dock.addView(undoButton)
        dock.addView(restartButton)
        dock.addView(solutionButton)
        mainLayout.addView(dock)

        screenHost.addView(mainLayout)

        updateGameHud()
        timerHandler.removeCallbacks(timerRunnable)
        timerHandler.postDelayed(timerRunnable, 1000L)
    }

    private fun handleArrowTap(arrow: ArrowPiece) {
        val board = currentBoard ?: return
        if (isPaused || isLevelCompleted) return
        if (boardView?.isInputLocked == true) return

        if (activeMode == GameMode.ENDLESS_CHALLENGE) {
    stats = stats.copy(endlessTotalTaps = stats.endlessTotalTaps + 1)
        }

        val blocker = PuzzleSolver.findBlockingArrow(arrow, activeArrows, board.gridRows, board.gridCols)
        if (blocker == null) {
            // Path is clear -> animate escape!
            levelCombo++
            soundManager.playArrowEscape()
            val comboMsg = when {
                levelCombo >= 5 -> "Unstoppable ×$levelCombo"
                levelCombo >= 3 -> "Combo ×$levelCombo"
                levelCombo == 2 -> "Nice ×2"
                else -> "Cleared"
            }
            showFeedback(comboMsg, UiColors.SUCCESS_GREEN)

            val earned = 2L + (if (levelCombo >= 4) 1L else 0L) + (if (levelCombo >= 8) 1L else 0L)
            val popupText = if (levelCombo >= 3) "+$earned • ${levelCombo}x!" else "+$earned"
            val popupColor = if (levelCombo >= 3) UiColors.AMBER else UiColors.SUCCESS_GREEN
            boardView?.showFloatingText(arrow.head.row, arrow.head.col, popupText, popupColor)

            boardView?.animateEscape(arrow) {
                activeArrows.removeAll { it.id == arrow.id }
                undoStack.add(MoveRecord(arrow))
                boardView?.updateArrows(activeArrows)

        stats = stats.copy(
                    totalScore = stats.totalScore + earned,
                    totalArrowsRemoved = stats.totalArrowsRemoved + 1,
                    endlessSuccessfulTaps = if (activeMode == GameMode.ENDLESS_CHALLENGE) {
                        stats.endlessSuccessfulTaps + 1
                    } else {
                        stats.endlessSuccessfulTaps
                    }
                )
                if (stats.totalScore > stats.bestScore) {
            stats = stats.copy(bestScore = stats.totalScore)
                }

                updateGameHud()
                topScoreText?.let { pulseView(it, 1.14f) }

                if (solutionPreviewActive && activeArrows.isNotEmpty()) {
                    val nextHint = PuzzleSolver.findBestHint(activeArrows, board.gridRows, board.gridCols)
                    boardView?.highlightSolutionStep(nextHint?.id)
                }

                if (activeArrows.isEmpty()) {
                    onPuzzleCompleted()
                } else {
                    val freeCount = PuzzleSolver.findEscapableArrows(activeArrows, board.gridRows, board.gridCols).size
                    if (activeArrows.size in 2..12 && freeCount == activeArrows.size) {
                        feedbackBanner?.apply {
                            text = "All paths clear — Tap here to Auto-Clear"
                            setTextColor(UiColors.LIGHT_BLUE)
                            background = makeRoundedBg(UiColors.LIGHT_BLUE_SOFT, 12, UiColors.LIGHT_BLUE, 1, context = this@MainActivity)
                            setOnClickListener {
                                setOnClickListener(null)
                                triggerAutoClearRemaining()
                            }
                        }
                    } else {
                        feedbackBanner?.setOnClickListener(null)
                    }
                    persistActiveSession()
                }
            }
        } else {
            // Path is blocked -> shake + highlight blocker!
            levelCombo = 0
            soundManager.playArrowBlocked()
            levelMistakes++
    stats = stats.copy(totalMistakes = stats.totalMistakes + 1)
            boardView?.animateBlocked(arrow, blocker)
            showFeedback("Path Blocked!", UiColors.ERROR_RED)
            topMistakesText?.let { shakeView(it) }
            updateGameHud()
            persistActiveSession()
        }
    }

    private fun triggerHint() {
        val board = currentBoard ?: return
        if (isPaused || isLevelCompleted || boardView?.isInputLocked == true) return
        if (stats.hintCredits <= 0) {
            showFeedback("No hint credits left! Clear levels to earn more.", UiColors.AMBER)
            return
        }
        val hintArrow = PuzzleSolver.findBestHint(activeArrows, board.gridRows, board.gridCols)
        if (hintArrow == null) {
            showFeedback("No valid moves! Use Undo or Restart.", UiColors.ERROR_RED)
            return
        }
        levelHintsUsed++
stats = stats.copy(
            hintCredits = stats.hintCredits - 1,
            totalHintsUsed = stats.totalHintsUsed + 1
        )
        boardView?.highlightHint(hintArrow.id)
        showFeedback("Hint: Tap the light blue arrow", UiColors.LIGHT_BLUE)
        updateGameHud()
        persistActiveSession()
    }

    private fun triggerSolutionPreview() {
        val board = currentBoard ?: return
        if (isPaused || isLevelCompleted || boardView?.isInputLocked == true) return
        if (solutionPreviewActive) {
            solutionPreviewActive = false
            boardView?.clearHighlights()
            showFeedback("Solution preview closed", UiColors.MUTED)
            return
        }
        if (stats.hintCredits <= 0) {
            showFeedback("Need 1 hint credit for Solution Preview!", UiColors.AMBER)
            return
        }
        val next = PuzzleSolver.findBestHint(activeArrows, board.gridRows, board.gridCols)
        if (next == null) {
            showFeedback("Deadlock detected! Tap Undo or Restart.", UiColors.ERROR_RED)
            return
        }
        levelHintsUsed++
stats = stats.copy(
            hintCredits = stats.hintCredits - 1,
            totalHintsUsed = stats.totalHintsUsed + 1
        )
        solutionPreviewActive = true
        boardView?.highlightSolutionStep(next.id)
        showFeedback("Solution Preview: follow the blue arrows", UiColors.LIGHT_BLUE)
        updateGameHud()
        persistActiveSession()
    }

    private fun triggerUndo() {
        val board = currentBoard ?: return
        if (isPaused || isLevelCompleted || boardView?.isInputLocked == true) return
        if (undoStack.isEmpty()) {
            showFeedback("Nothing to undo", UiColors.MUTED)
            return
        }
        val last = undoStack.removeAt(undoStack.lastIndex)
        activeArrows.add(last.arrow)
        solutionPreviewActive = false
        boardView?.clearHighlights()
        boardView?.updateArrows(activeArrows)
        boardView?.animateUndoRestore(last.arrow.id)
        showFeedback("Restored arrow", UiColors.NAVY_SOFT)
        updateGameHud()
        persistActiveSession()
    }

    private fun triggerRestart() {
        val board = currentBoard ?: return
        if (boardView?.isInputLocked == true) return
        isPaused = false
        isLevelCompleted = false
        solutionPreviewActive = false
        dismissModal()
        activeArrows = board.arrows.toMutableList()
        undoStack.clear()
        levelMistakes = 0
        levelHintsUsed = 0
        levelCombo = 0
        accumulatedElapsedMillis = 0L
        sessionStartTimestamp = System.currentTimeMillis()
        boardView?.setPuzzleState(board.gridRows, board.gridCols, activeArrows, board.rowDotCounts)
        showFeedback("Puzzle restarted", UiColors.NAVY_SOFT)
        updateGameHud()
        persistActiveSession()
    }

    private fun triggerAutoClearRemaining() {
        val board = currentBoard ?: return
        if (isPaused || isLevelCompleted || activeArrows.isEmpty()) return
        if (boardView?.isInputLocked == true) {
            timerHandler.postDelayed({ triggerAutoClearRemaining() }, 60L)
            return
        }
        val next = PuzzleSolver.findEscapableArrows(activeArrows, board.gridRows, board.gridCols).firstOrNull()
            ?: return
        soundManager.playArrowEscape()
        boardView?.animateEscape(next) {
            activeArrows.removeAll { it.id == next.id }
            undoStack.add(MoveRecord(next))
            boardView?.updateArrows(activeArrows)
    stats = stats.copy(
                totalScore = stats.totalScore + 10L,
                totalArrowsRemoved = stats.totalArrowsRemoved + 1
            )
            if (stats.totalScore > stats.bestScore) {
        stats = stats.copy(bestScore = stats.totalScore)
            }
            updateGameHud()
            if (activeArrows.isEmpty()) {
                onPuzzleCompleted()
            } else {
                triggerAutoClearRemaining()
            }
        }
    }

    private fun triggerAutoCheck() {
        val board = currentBoard ?: return
        if (isPaused || isLevelCompleted) return
        val hasMove = PuzzleSolver.hasAnyValidMove(activeArrows, board.gridRows, board.gridCols)
        val solvable = PuzzleSolver.solvePuzzle(activeArrows, board.gridRows, board.gridCols) != null
        if (hasMove && solvable) {
            val count = PuzzleSolver.findEscapableArrows(activeArrows, board.gridRows, board.gridCols).size
            showFeedback("Auto-Check: $count valid move(s) available ✓", UiColors.SUCCESS_GREEN)
        } else {
            showFeedback("Auto-Check: No valid moves — use Undo or Restart", UiColors.ERROR_RED)
        }
    }

    private fun onPuzzleCompleted() {
        val board = currentBoard ?: return
        captureElapsedTime()
        isLevelCompleted = true
        timerHandler.removeCallbacks(timerRunnable)
        soundManager.playLevelComplete()
        boardView?.triggerCelebrationBurst()

        val timeMs = currentElapsedMillis()
        val baseClearPoints = 25 + board.tier.ordinal * 15
        val perfectBonus = if (levelMistakes == 0) 25 else 0
        val noHintBonus = if (levelHintsUsed == 0) 15 else 0
        val speedBonus = if (timeMs < (board.arrows.size * 1800L).coerceAtLeast(10000L)) 20 else 5
        val newStreak = if (levelMistakes == 0) stats.currentStreak + 1 else 1
        val streakBonus = if (levelMistakes == 0) (newStreak - 1).coerceAtMost(10) * 5 else 0
        val mistakePenalty = levelMistakes * 5
        val totalEarned = (baseClearPoints + perfectBonus + noHintBonus + speedBonus + streakBonus - mistakePenalty).coerceAtLeast(10)

        val nextLevel = board.level + 1
        val earnedHintCredit = if (levelMistakes == 0 && levelHintsUsed == 0) 1 else 0

        if (activeMode == GameMode.ENDLESS_CHALLENGE) {
            endlessSessionCompleted++
            endlessSessionStreak = if (levelMistakes == 0) endlessSessionStreak + 1 else 1
        }

        val newTotalCompleted = stats.totalPuzzlesCompleted + 1
        val newFastest = if (stats.fastestSolveTimeMillis == 0L) {
            timeMs
        } else {
            minOf(stats.fastestSolveTimeMillis, timeMs)
        }
        val newPerfectClears = stats.perfectClears + (if (levelMistakes == 0) 1 else 0)

        // Update per-tier performance stats
        val updatedTierStats = stats.tierStats.toMutableMap()
        val prevTier = updatedTierStats[board.tier] ?: TierPerformanceStats()
        updatedTierStats[board.tier] = TierPerformanceStats(
            completed = prevTier.completed + 1,
            totalTimeMillis = prevTier.totalTimeMillis + timeMs,
            fastestTimeMillis = if (prevTier.fastestTimeMillis == 0L) timeMs else minOf(prevTier.fastestTimeMillis, timeMs),
            mistakes = prevTier.mistakes + levelMistakes,
            perfectClears = prevTier.perfectClears + (if (levelMistakes == 0) 1 else 0)
        )

        val updatedDailyDates = if (activeMode == GameMode.DAILY_PUZZLE && activeDailyDateKey != null) {
            stats.completedDailyDates + activeDailyDateKey!!
        } else {
            stats.completedDailyDates
        }

        // Evaluate achievements (earned, non-trivial milestones)
        val parFastMs = (board.arrows.size * 1100L).coerceAtLeast(8000L)
        val newlyUnlocked = ArrayList<AchievementId>()
        val allUnlocked = stats.unlockedAchievements.toMutableSet()
        fun checkAch(id: AchievementId, condition: Boolean) {
            if (condition && allUnlocked.add(id)) {
                newlyUnlocked.add(id)
            }
        }
        val nextTier = DifficultyTier.forLevel(nextLevel)
        val effectiveHighestLevel = maxOf(board.level, stats.highestUnlockedLevel, nextLevel)
        checkAch(AchievementId.FIRST_PUZZLE, newTotalCompleted >= 1)
        checkAch(AchievementId.PUZZLES_10, newTotalCompleted >= 10)
        checkAch(AchievementId.PUZZLES_25, newTotalCompleted >= 25)
        checkAch(AchievementId.PUZZLES_50, newTotalCompleted >= 50)
        checkAch(AchievementId.PUZZLES_100, newTotalCompleted >= 100)
        checkAch(AchievementId.PUZZLES_500, newTotalCompleted >= 500)
        checkAch(AchievementId.PUZZLES_1000, newTotalCompleted >= 1000)
        checkAch(AchievementId.PUZZLES_10000, newTotalCompleted >= 10000)
        checkAch(AchievementId.PERFECT_PUZZLE, board.level >= 15 && levelMistakes == 0)
        checkAch(AchievementId.PERFECT_10, newPerfectClears >= 10)
        checkAch(AchievementId.PERFECT_25, newPerfectClears >= 25)
        checkAch(AchievementId.NO_HINT_CLEAR, board.level >= 10 && levelHintsUsed == 0)
        checkAch(AchievementId.FAST_COMPLETION, board.level >= 10 && timeMs <= parFastMs)
        checkAch(AchievementId.LONG_STREAK, newStreak >= 10)
        checkAch(AchievementId.STREAK_15, newStreak >= 15)
        checkAch(AchievementId.STREAK_25, newStreak >= 25)
        checkAch(AchievementId.STREAK_50, newStreak >= 50)
        checkAch(AchievementId.ARROWS_1000, stats.totalArrowsRemoved >= 1000)
        checkAch(AchievementId.ARROWS_10000, stats.totalArrowsRemoved >= 10000)
        checkAch(AchievementId.DAILY_FIRST, updatedDailyDates.isNotEmpty())
        checkAch(AchievementId.DAILY_7, updatedDailyDates.size >= 7)
        checkAch(AchievementId.TIER_EASY, effectiveHighestLevel >= 11 || nextTier.ordinal >= DifficultyTier.EASY.ordinal)
        checkAch(AchievementId.TIER_NORMAL, effectiveHighestLevel >= 31 || nextTier.ordinal >= DifficultyTier.NORMAL.ordinal)
        checkAch(AchievementId.TIER_CHALLENGING, effectiveHighestLevel >= 51 || nextTier.ordinal >= DifficultyTier.CHALLENGING.ordinal)
        checkAch(AchievementId.TIER_ADVANCED, effectiveHighestLevel >= 81 || nextTier.ordinal >= DifficultyTier.ADVANCED.ordinal)
        checkAch(AchievementId.TIER_EXPERT, effectiveHighestLevel >= 121 || nextTier.ordinal >= DifficultyTier.EXPERT.ordinal)
        checkAch(AchievementId.TIER_MASTER, effectiveHighestLevel >= 201 || nextTier.ordinal >= DifficultyTier.MASTER.ordinal)
        checkAch(AchievementId.TIER_GRANDMASTER, effectiveHighestLevel >= 351 || nextTier.ordinal >= DifficultyTier.GRANDMASTER.ordinal)
        checkAch(AchievementId.TIER_GENIUS, effectiveHighestLevel >= 601 || nextTier.ordinal >= DifficultyTier.GENIUS.ordinal)
        checkAch(AchievementId.TIER_INFINITE, effectiveHighestLevel >= 1001 || nextTier.ordinal >= DifficultyTier.INFINITE_MASTER.ordinal)

        val isNewBestStreak = newStreak > stats.bestStreak && newStreak >= 2
        val isNewFastestTime = stats.fastestSolveTimeMillis > 0L && timeMs < stats.fastestSolveTimeMillis
        val isNewBestScore = (stats.totalScore + totalEarned) > stats.bestScore && stats.bestScore > 0L

stats = stats.copy(
            currentAdventureLevel = if (activeMode == GameMode.INFINITE_ADVENTURE) {
                maxOf(stats.currentAdventureLevel, nextLevel)
            } else {
                stats.currentAdventureLevel
            },
            highestUnlockedLevel = if (activeMode == GameMode.INFINITE_ADVENTURE) {
                maxOf(stats.highestUnlockedLevel, nextLevel)
            } else {
                stats.highestUnlockedLevel
            },
            totalScore = stats.totalScore + totalEarned,
            bestScore = maxOf(stats.bestScore, stats.totalScore + totalEarned),
            currentStreak = newStreak,
            bestStreak = maxOf(stats.bestStreak, newStreak),
            totalPuzzlesCompleted = newTotalCompleted,
            totalSolveTimeMillis = stats.totalSolveTimeMillis + timeMs,
            fastestSolveTimeMillis = newFastest,
            perfectClears = newPerfectClears,
            hintCredits = (stats.hintCredits + earnedHintCredit).coerceAtMost(99),
            endlessPuzzlesCompleted = if (activeMode == GameMode.ENDLESS_CHALLENGE) {
                stats.endlessPuzzlesCompleted + 1
            } else {
                stats.endlessPuzzlesCompleted
            },
            endlessBestStreak = if (activeMode == GameMode.ENDLESS_CHALLENGE) {
                maxOf(stats.endlessBestStreak, endlessSessionStreak)
            } else {
                stats.endlessBestStreak
            },
            endlessTotalTimeMillis = if (activeMode == GameMode.ENDLESS_CHALLENGE) {
                stats.endlessTotalTimeMillis + timeMs
            } else {
                stats.endlessTotalTimeMillis
            },
            unlockedAchievements = allUnlocked,
            tierStats = updatedTierStats,
            completedDailyDates = updatedDailyDates
        )
        storage.saveStats(stats)
        storage.clearActiveSession()

        val summary = LevelCompletionSummary(
            level = board.level,
            mode = activeMode,
            tier = board.tier,
            arrowsRemoved = board.arrows.size,
            timeMillis = timeMs,
            mistakes = levelMistakes,
            hintsUsed = levelHintsUsed,
            pointsEarned = totalEarned,
            perfectBonus = perfectBonus,
            speedBonus = speedBonus,
            noHintBonus = noHintBonus,
            streakBonus = streakBonus,
            currentStreak = newStreak,
            newlyUnlockedAchievements = newlyUnlocked,
            isNewBestStreak = isNewBestStreak,
            isNewFastestTime = isNewFastestTime,
            isNewBestScore = isNewBestScore
        )
        showLevelCompletedOverlay(summary)
    }

    private fun updateGameHud() {
        val board = currentBoard ?: return
        val total = board.arrows.size.coerceAtLeast(1)
        val remaining = activeArrows.size
        val removed = (total - remaining).coerceAtLeast(0)
        val pct = ((removed * 100f) / total).toInt().coerceIn(0, 100)

        topLevelText?.text = when (activeMode) {
            GameMode.DAILY_PUZZLE -> AppStrings.get("daily_puzzle").uppercase()
            GameMode.CUSTOM_BOARD -> "CUSTOM BOARD"
            else -> AppStrings.get("level_n", board.level)
        }
        val tagPrefix = when {
            activeMode == GameMode.DAILY_PUZZLE -> activeDailyDateKey ?: "Daily"
            activeMode == GameMode.CUSTOM_BOARD -> "Custom Mode"
            board.isMilestone -> "Milestone • ${board.tier.title}"
            else -> board.tier.title
        }
        topTierText?.text = "$tagPrefix • ${board.gridRows}×${board.gridCols}"
        topScoreText?.text = "${AppStrings.get("score")}\n${NumberFormat.getIntegerInstance().format(stats.totalScore)}"
        topMistakesText?.text = "${AppStrings.get("mistakes")}\n$levelMistakes"
        topMistakesText?.setTextColor(if (levelMistakes > 0) UiColors.ERROR_RED else UiColors.NAVY_SOFT)

        bottomLevelLabel?.text = if (activeMode == GameMode.CUSTOM_BOARD) "CUSTOM" else AppStrings.get("level_n", board.level)
        bottomRemainingLabel?.text = AppStrings.get("left_n", remaining)
        bottomProgressLabel?.text = "$pct%"
        progressBar?.setProgressSmooth(pct)

        hintLabelView?.text = "Hint (${stats.hintCredits})"
        undoButton?.alpha = if (undoStack.isEmpty()) 0.45f else 1f
        solutionLabelView?.text = if (solutionPreviewActive) "Hide" else "Solve"
        updateEndlessBar()
    }

    private fun updateEndlessBar() {
        val bar = endlessBarText ?: return
        val acc = if (stats.endlessTotalTaps > 0) {
            (stats.endlessSuccessfulTaps * 100) / stats.endlessTotalTaps
        } else {
            100
        }
        bar.text = "Endless: $endlessSessionCompleted cleared  •  Streak: $endlessSessionStreak  •  Acc: $acc%  •  ${formatDuration(currentElapsedMillis())}"
    }

    private fun showFeedback(msg: String, color: Int) {
        val banner = feedbackBanner ?: return
        banner.text = msg
        banner.setTextColor(color)
        val bg = when (color) {
            UiColors.ERROR_RED -> UiColors.ERROR_BG
            UiColors.SUCCESS_GREEN -> UiColors.SUCCESS_BG
            UiColors.LIGHT_BLUE -> UiColors.LIGHT_BLUE_SOFT
            UiColors.AMBER -> UiColors.AMBER_BG
            else -> UiColors.BG_SOFT
        }
        banner.background = makeRoundedBg(bg, 12, context = this)
    }

    private fun persistActiveSession() {
        val board = currentBoard ?: return
        if (isLevelCompleted) return
        storage.saveActiveSession(
            SavedSessionState(
                mode = activeMode,
                level = board.level,
                gridRows = board.gridRows,
                gridCols = board.gridCols,
                seed = board.seed,
                remainingArrowIds = activeArrows.map { it.id },
                removedHistoryIds = undoStack.map { it.arrow.id },
                mistakes = levelMistakes,
                hintsUsed = levelHintsUsed,
                elapsedMillis = currentElapsedMillis(),
                rowDotCounts = board.rowDotCounts
            )
        )
    }

    // =========================================================================
    // OVERLAYS: PAUSE & LEVEL COMPLETED
    // =========================================================================

    private fun showModalCard(
        content: View,
        dismissOnOutsideTap: Boolean = true,
        onDismissed: (() -> Unit)? = null
    ) {
        modalHost.removeAllViews()
        modalHost.visibility = View.VISIBLE
        modalHost.setOnClickListener {
            if (dismissOnOutsideTap) {
                soundManager.playButtonClick()
                dismissModal()
                onDismissed?.invoke()
            }
        }

        val maxModalWidth = minOf(
            resources.displayMetrics.widthPixels - dp(40),
            dp(460)
        )
        val cardWrapper = FrameLayout(this).apply {
            background = makeRoundedBg(UiColors.BG_WHITE, 22, UiColors.BORDER_LIGHT, 2, context = this@MainActivity)
            elevation = dp(12).toFloat()
            isClickable = true
            isFocusable = true
            layoutParams = FrameLayout.LayoutParams(
                maxModalWidth,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply {
                topMargin = dp(16)
                bottomMargin = dp(16)
            }
        }
        val modalScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(content)
        }
        cardWrapper.addView(modalScroll)
        modalHost.addView(cardWrapper)

        cardWrapper.scaleX = 0.90f
        cardWrapper.scaleY = 0.90f
        cardWrapper.alpha = 0f
        cardWrapper.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(220L)
            .setInterpolator(OvershootInterpolator(1.2f))
            .start()
    }

    private fun dismissModal() {
        modalHost.visibility = View.GONE
        modalHost.removeAllViews()
    }

    private fun showHowToPlayModal() {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
        }
        card.addView(TextView(this).apply {
            text = "How to Play"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(12))
        })
        val steps = listOf(
            Triple("01", "Direction", "Each arrow points Up, Down, Left, or Right."),
            Triple("02", "Clear Path", "Tap an arrow to slide it off the board if nothing blocks its forward path."),
            Triple("03", "Chain Reaction", "Removing an arrow opens lanes for others — clear every arrow to win.")
        )
        val pinColors = listOf(UiColors.AMBER, UiColors.LIGHT_BLUE, UiColors.SUCCESS_GREEN)
        for (i in steps.indices) {
            val (num, title, desc) = steps[i]
            val pinColor = pinColors[i]
            val stepRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeRoundedBg(UiColors.BG_SOFT, 14, UiColors.BORDER_LIGHT, 1, context = this@MainActivity)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = fullWidthParams(if (i < steps.lastIndex) 8 else 6)
            }
            val pinBadge = TextView(this).apply {
                text = num
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = makeRoundedBg(pinColor, 17, Color.WHITE, 2, context = this@MainActivity)
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                    marginEnd = dp(12)
                }
            }
            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            textCol.addView(TextView(this).apply {
                text = title
                setTextColor(UiColors.NAVY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.DEFAULT_BOLD
            })
            textCol.addView(TextView(this).apply {
                text = desc
                setTextColor(UiColors.MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(0, dp(2), 0, 0)
            })
            stepRow.addView(pinBadge)
            stepRow.addView(textCol)
            card.addView(stepRow)
        }
        card.addView(makePrimaryButton(this, "Got It", UiColors.NAVY) {
            soundManager.playButtonClick()
            dismissModal()
        }.apply { layoutParams = fullWidthParams(0).apply { topMargin = dp(6) } })

        showModalCard(card)
    }

    private fun pauseGame() {
        if (isPaused || isLevelCompleted) return
        captureElapsedTime()
        isPaused = true
        timerHandler.removeCallbacks(timerRunnable)
        persistActiveSession()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(22), dp(22), dp(22))
        }

        card.addView(TextView(this).apply {
            text = "PAUSED"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
        })
        currentBoard?.let { b ->
            val seedTag = java.lang.Long.toHexString(b.seed).uppercase().take(8)
            card.addView(TextView(this).apply {
                text = "Level ${b.level} • ${b.gridRows}×${b.gridCols} • Seed #$seedTag"
                setTextColor(UiColors.MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, dp(4), 0, dp(16))
            })
        }

        card.addView(makePrimaryButton(this, "Resume", UiColors.LIGHT_BLUE) {
            soundManager.playButtonClick()
            resumeGame()
        }.apply { layoutParams = fullWidthParams(10) })

        card.addView(makeSecondaryButton(this, "Restart Level") {
            soundManager.playButtonClick()
            triggerRestart()
        }.apply { layoutParams = fullWidthParams(10) })

        card.addView(makeSecondaryButton(this, "Check Moves") {
            soundManager.playButtonClick()
            resumeGame()
            triggerAutoCheck()
        }.apply { layoutParams = fullWidthParams(10) })

        card.addView(makeSecondaryButton(this, "Settings") {
            soundManager.playButtonClick()
            dismissModal()
            showSettingsScreen(returnToGame = true)
        }.apply { layoutParams = fullWidthParams(10) })

        card.addView(makeSecondaryButton(this, "Home Menu") {
            soundManager.playButtonClick()
            showHomeScreen()
        }.apply { layoutParams = fullWidthParams(0) })

        showModalCard(card, dismissOnOutsideTap = true) { resumeGame() }
    }

    private fun resumeGame() {
        isPaused = false
        sessionStartTimestamp = System.currentTimeMillis()
        dismissModal()
        timerHandler.postDelayed(timerRunnable, 1000L)
    }

    private fun showLevelCompletedOverlay(summary: LevelCompletionSummary) {
        val hasCelebrationMilestone = summary.newlyUnlockedAchievements.isNotEmpty() ||
            summary.isNewBestStreak || summary.isNewFastestTime || summary.isNewBestScore
        if (hasCelebrationMilestone) {
            boardView?.triggerCelebrationBurst()
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(22), dp(22), dp(22))
        }

        val headerView = TextView(this).apply {
            text = AppStrings.get("level_completed")
            setTextColor(UiColors.SUCCESS_GREEN)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.06f
            scaleX = 0.85f
            scaleY = 0.85f
            alpha = 0f
        }
        card.addView(headerView)

        val perfMsg = when {
            summary.mistakes == 0 && summary.hintsUsed == 0 -> "Flawless Escape (+1 Hint)"
            summary.mistakes == 0 -> "Perfect Precision"
            else -> "Puzzle Cleared"
        }
        card.addView(TextView(this).apply {
            text = "Level ${summary.level} • ${summary.tier.title} • $perfMsg"
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(12))
        })

        // Animated Record Callout Pills (Best Streak / Fastest Clear / Best Score)
        val recordBadges = ArrayList<String>()
        if (summary.isNewBestStreak) recordBadges.add("🔥 NEW BEST STREAK: ${summary.currentStreak}")
        if (summary.isNewFastestTime) recordBadges.add("⚡ FASTEST CLEAR!")
        if (summary.isNewBestScore) recordBadges.add("🏆 NEW BEST SCORE!")

        val animatedMilestoneViews = ArrayList<View>()
        if (recordBadges.isNotEmpty()) {
            val recordBanner = TextView(this).apply {
                text = recordBadges.joinToString("  •  ")
                setTextColor(UiColors.AMBER)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = makeRoundedBg(UiColors.AMBER_BG, 12, UiColors.AMBER, 2, context = this@MainActivity)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = fullWidthParams(10)
                alpha = 0f
                scaleX = 0.8f
                scaleY = 0.8f
            }
            card.addView(recordBanner)
            animatedMilestoneViews.add(recordBanner)
        }

        // Animated Achievement Unlocked Showcase Card
        if (summary.newlyUnlockedAchievements.isNotEmpty()) {
            val achShowcase = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeRoundedBg(UiColors.AMBER_BG, 14, UiColors.AMBER, 2, context = this@MainActivity)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = fullWidthParams(10)
                alpha = 0f
                scaleX = 0.82f
                scaleY = 0.82f
            }
            achShowcase.addView(TierPromotionEmblemView(this, UiColors.AMBER).apply {
                layoutParams = LinearLayout.LayoutParams(dp(64), dp(64)).apply {
                    marginEnd = dp(10)
                }
            })
            val achCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            achCol.addView(TextView(this).apply {
                text = if (summary.newlyUnlockedAchievements.size == 1) "BADGE UNLOCKED!" else "${summary.newlyUnlockedAchievements.size} BADGES UNLOCKED!"
                setTextColor(UiColors.AMBER)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.DEFAULT_BOLD
                letterSpacing = 0.06f
            })
            achCol.addView(TextView(this).apply {
                text = summary.newlyUnlockedAchievements.joinToString(", ") { it.title }
                setTextColor(UiColors.NAVY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dp(2), 0, 0)
            })
            achShowcase.addView(achCol)
            card.addView(achShowcase)
            animatedMilestoneViews.add(achShowcase)
        }

        val rows = listOf(
            AppStrings.get("arrows_removed") to "${summary.arrowsRemoved}",
            AppStrings.get("time_taken") to formatDuration(summary.timeMillis),
            AppStrings.get("mistakes") to "${summary.mistakes}",
            AppStrings.get("hints_used") to "${summary.hintsUsed}",
            AppStrings.get("points_earned") to "+${summary.pointsEarned}",
            AppStrings.get("winning_streak") to "${summary.currentStreak}"
        )
        val rowViews = ArrayList<View>(rows.size)
        for ((label, value) in rows) {
            val r = makeStatRow(this, label, value).apply {
                layoutParams = fullWidthParams(6)
                alpha = 0f
                translationY = dp(8).toFloat()
            }
            card.addView(r)
            rowViews.add(r)
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = fullWidthParams(0).apply { topMargin = dp(10) }
        }
        btnRow.addView(makeSecondaryButton(this, "REPLAY") {
            soundManager.playButtonClick()
            val board = currentBoard ?: return@makeSecondaryButton
            if (activeMode == GameMode.DAILY_PUZZLE && activeDailyDateKey != null) {
                startDailyPuzzle(activeDailyDateKey!!)
            } else {
                startLevel(board.level, activeMode, replaySameSeed = board.seed)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        })
        if (summary.mode == GameMode.DAILY_PUZZLE) {
            btnRow.addView(makePrimaryButton(this, AppStrings.get("home"), UiColors.NAVY) {
                soundManager.playButtonClick()
                showHomeScreen()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f)
            })
        } else if (summary.mode == GameMode.CUSTOM_BOARD) {
            btnRow.addView(makePrimaryButton(this, "NEW BOARD", UiColors.NAVY) {
                soundManager.playButtonClick()
                startLevel(1, GameMode.CUSTOM_BOARD, forceNewSeed = true)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f)
            })
        } else {
            btnRow.addView(makePrimaryButton(this, "NEXT LEVEL", UiColors.NAVY) {
                soundManager.playButtonClick()
                val next = summary.level + 1
                val nextTier = DifficultyTier.forLevel(next)
                if (nextTier != summary.tier) {
                    showTierPromotionOverlay(
                        fromTier = summary.tier,
                        toTier = nextTier,
                        nextLevel = next,
                        mode = activeMode
                    )
                } else {
                    startLevel(next, activeMode, forceNewSeed = (activeMode == GameMode.ENDLESS_CHALLENGE))
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f)
            })
        }
        card.addView(btnRow)

        showModalCard(card, dismissOnOutsideTap = false)

        headerView.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(300L)
            .setInterpolator(OvershootInterpolator(1.5f)).start()
        animatedMilestoneViews.forEachIndexed { idx, v ->
            v.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(120L + idx * 90L).setDuration(340L)
                .setInterpolator(OvershootInterpolator(1.6f)).start()
        }
        rowViews.forEachIndexed { idx, v ->
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(100L + idx * 35L).setDuration(200L).start()
        }
    }

    private fun showTierPromotionOverlay(
        fromTier: DifficultyTier,
        toTier: DifficultyTier,
        nextLevel: Int,
        mode: GameMode
    ) {
        soundManager.playLevelComplete()
        boardView?.triggerCelebrationBurst()

        val tierColor = when (toTier) {
            DifficultyTier.EASY -> UiColors.SUCCESS_GREEN
            DifficultyTier.NORMAL -> UiColors.LIGHT_BLUE
            DifficultyTier.CHALLENGING -> Color.parseColor("#0EA5E9")
            DifficultyTier.ADVANCED -> Color.parseColor("#6366F1")
            DifficultyTier.EXPERT -> UiColors.AMBER
            DifficultyTier.MASTER -> Color.parseColor("#EC4899")
            DifficultyTier.GRANDMASTER -> Color.parseColor("#F43F5E")
            DifficultyTier.GENIUS -> Color.parseColor("#8B5CF6")
            else -> UiColors.NAVY
        }

        val tierTagline = when (toTier) {
            DifficultyTier.EASY -> "Longer paths & clever intersections await!"
            DifficultyTier.NORMAL -> "Multi-step chains & deeper blocking patterns!"
            DifficultyTier.CHALLENGING -> "Tighter bottlenecks & tricky symbol boards!"
            DifficultyTier.ADVANCED -> "Dense grids & strategic sequence planning!"
            DifficultyTier.EXPERT -> "Extreme single-key locks for sharp minds!"
            DifficultyTier.MASTER -> "Intricate interlocking arrow architectures!"
            DifficultyTier.GRANDMASTER -> "Master-class multi-layered puzzle structures!"
            DifficultyTier.GENIUS -> "Elite brain-bending mazes await!"
            DifficultyTier.INFINITE_MASTER -> "Endless mastery beyond Level 1,000!"
            else -> "New challenges unlocked!"
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(24), dp(24), dp(22))
        }

        card.addView(TextView(this).apply {
            text = "RANK UP! • NEW TIER UNLOCKED"
            setTextColor(tierColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            gravity = Gravity.CENTER
        })

        // Animated sunburst + shockwave + spring hexagonal crest
        val emblem = TierPromotionEmblemView(this, tierColor).apply {
            layoutParams = LinearLayout.LayoutParams(dp(136), dp(136)).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
        }
        card.addView(emblem)

        // Tier progression pill: Easy → Normal
        val pillRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = makeRoundedBg(UiColors.BG_SOFT, 14, UiColors.BORDER_LIGHT, 2, this@MainActivity)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
            alpha = 0f
            translationY = dp(12).toFloat()
        }
        pillRow.addView(TextView(this).apply {
            text = fromTier.title
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
        })
        pillRow.addView(TextView(this).apply {
            text = "  →  "
            setTextColor(tierColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
        })
        pillRow.addView(TextView(this).apply {
            text = toTier.title
            setTextColor(tierColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
        })
        card.addView(pillRow)

        val titleView = TextView(this).apply {
            text = "${toTier.title} Tier"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            alpha = 0f
            translationY = dp(10).toFloat()
        }
        card.addView(titleView)

        val subView = TextView(this).apply {
            text = "Level $nextLevel  •  $tierTagline"
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(18))
            alpha = 0f
            translationY = dp(10).toFloat()
        }
        card.addView(subView)

        val ctaBtn = makePrimaryButton(this, "ENTER ${toTier.title.uppercase()}", tierColor) {
            soundManager.playButtonClick()
            startLevel(nextLevel, mode, forceNewSeed = (mode == GameMode.ENDLESS_CHALLENGE))
        }.apply {
            layoutParams = fullWidthParams(0)
            alpha = 0f
            scaleX = 0.92f
            scaleY = 0.92f
        }
        card.addView(ctaBtn)

        showModalCard(card, dismissOnOutsideTap = false)

        // Staggered entrance choreography
        pillRow.animate().alpha(1f).translationY(0f).setStartDelay(160L).setDuration(260L).start()
        titleView.animate().alpha(1f).translationY(0f).setStartDelay(240L).setDuration(260L).start()
        subView.animate().alpha(1f).translationY(0f).setStartDelay(320L).setDuration(260L).start()
        ctaBtn.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(400L).setDuration(280L)
            .setInterpolator(OvershootInterpolator(1.2f)).start()
    }

    // =========================================================================
    // LEVEL SELECT, STATISTICS, SETTINGS
    // =========================================================================

    private fun tierRangeText(tier: DifficultyTier): String = when (tier) {
        DifficultyTier.BEGINNER -> "1–10"
        DifficultyTier.EASY -> "11–30"
        DifficultyTier.NORMAL -> "31–50"
        DifficultyTier.CHALLENGING -> "51–80"
        DifficultyTier.ADVANCED -> "81–120"
        DifficultyTier.EXPERT -> "121–200"
        DifficultyTier.MASTER -> "201–350"
        DifficultyTier.GRANDMASTER -> "351–600"
        DifficultyTier.GENIUS -> "601–1,000"
        DifficultyTier.INFINITE_MASTER -> "1,001–∞"
    }

    private fun showTierRoadmapModal() {
        val currentTier = DifficultyTier.forLevel(stats.currentAdventureLevel)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(14))
        }
        card.addView(TextView(this).apply {
            text = "LEVEL ROADMAP (1 – ∞)"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            letterSpacing = 0.04f
        })
        card.addView(TextView(this).apply {
            text = "Level ${stats.currentAdventureLevel} • ${currentTier.title} Tier"
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(10))
        })

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(420)
            )
        }
        scroll.addView(TierRoadmapView(this, stats.currentAdventureLevel).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        })
        card.addView(scroll)

        card.addView(makePrimaryButton(this, AppStrings.get("got_it"), UiColors.NAVY) {
            soundManager.playButtonClick()
            dismissModal()
        }.apply {
            layoutParams = fullWidthParams(0).apply { topMargin = dp(10) }
        })

        showModalCard(card, dismissOnOutsideTap = true)
    }

    private fun showLevelSelectScreen(fromSettings: Boolean = false) {
        dismissModal()
        subScreenReturnToSettings = fromSettings
        currentScreen = Screen.LEVEL_SELECT
        screenHost.removeAllViews()

        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiColors.BG_WHITE)
            setPadding(dp(20), dp(24), dp(20), dp(20))
        }

        outer.addView(makeHeaderBar(AppStrings.get("select_level")) {
            if (fromSettings) showSettingsScreen(settingsReturnToGame) else showHomeScreen()
        })

        // Hero Progress + Tier Roadmap Card
        val currentTier = DifficultyTier.forLevel(stats.currentAdventureLevel)
        val heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeRoundedBg(UiColors.BG_SOFT, 16, UiColors.BORDER_LIGHT, 1, context = this@MainActivity)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = fullWidthParams(10)
        }
        val heroTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        heroTextCol.addView(TextView(this).apply {
            text = "Level ${stats.currentAdventureLevel} • ${currentTier.title}"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
        })
        heroTextCol.addView(TextView(this).apply {
            text = "Unlocked: 1–${stats.highestUnlockedLevel}  •  Infinite (∞)"
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dp(2), 0, 0)
        })
        val roadmapChip = TextView(this).apply {
            text = "Roadmap ▸"
            setTextColor(UiColors.LIGHT_BLUE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            background = makeRoundedBg(UiColors.LIGHT_BLUE_SOFT, 12, context = this@MainActivity)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            setOnClickListener {
                soundManager.playButtonClick()
                showTierRoadmapModal()
            }
        }
        heroCard.addView(heroTextCol)
        heroCard.addView(roadmapChip)
        outer.addView(heroCard)

        // Jump to any unlocked level (supports 1,000+ / 10,000+ effortlessly!)
        val jumpRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = fullWidthParams(12)
        }
        val jumpInput = EditText(this).apply {
            hint = "Jump to level (1..${stats.highestUnlockedLevel})"
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(UiColors.NAVY)
            setHintTextColor(UiColors.MUTED)
            background = makeRoundedBg(UiColors.BG_SOFT, 12, UiColors.BORDER_LIGHT, context = this@MainActivity)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        }
        val goBtn = makePrimaryButton(this, "Go", UiColors.NAVY) {
            soundManager.playButtonClick()
            val num = jumpInput.text.toString().toIntOrNull()
            if (num != null && num in 1..stats.highestUnlockedLevel) {
                startLevel(num, GameMode.INFINITE_ADVENTURE)
            }
        }
        jumpRow.addView(jumpInput)
        jumpRow.addView(goBtn)
        outer.addView(jumpRow)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val mapContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Horizontal Tier Tabs (shows all levels in any tier on a winding snake path!)
        var selectedTier = currentTier
        val tierTabsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = fullWidthParams(10)
        }
        val tierTabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val tierTabButtons = ArrayList<TextView>(DifficultyTier.entries.size)

        fun renderTierMap(tier: DifficultyTier) {
            selectedTier = tier
            for (i in DifficultyTier.entries.indices) {
                val active = DifficultyTier.entries[i] == selectedTier
                tierTabButtons[i].background = makeRoundedBg(
                    fillColor = if (active) UiColors.NAVY else UiColors.BG_SOFT,
                    radiusDp = 14,
                    strokeColor = if (active) UiColors.NAVY else UiColors.BORDER_LIGHT,
                    strokeWidthPx = 1,
                    context = this@MainActivity
                )
                tierTabButtons[i].setTextColor(if (active) Color.WHITE else UiColors.NAVY)
            }

            mapContainer.removeAllViews()
            val (rangeStart, rangeEnd) = when (tier) {
                DifficultyTier.BEGINNER -> 1 to 10
                DifficultyTier.EASY -> 11 to 30
                DifficultyTier.NORMAL -> 31 to 50
                DifficultyTier.CHALLENGING -> 51 to 80
                DifficultyTier.ADVANCED -> 81 to 120
                DifficultyTier.EXPERT -> 121 to 200
                DifficultyTier.MASTER -> 201 to 350
                DifficultyTier.GRANDMASTER -> 351 to 600
                DifficultyTier.GENIUS -> 601 to 1000
                DifficultyTier.INFINITE_MASTER -> {
                    val base = maxOf(1001, ((stats.currentAdventureLevel - 1001).coerceAtLeast(0) / 50) * 50 + 1001)
                    base to (base + 49)
                }
            }
            // Show up to 50 nodes per page on large tiers so scrolling stays snappy
            val pageStart = if (tier == currentTier && (rangeEnd - rangeStart + 1) > 50) {
                val offset = ((stats.currentAdventureLevel - rangeStart).coerceAtLeast(0) / 50) * 50
                rangeStart + offset
            } else {
                rangeStart
            }
            val pageEnd = minOf(rangeEnd, pageStart + 49)

            mapContainer.addView(TextView(this@MainActivity).apply {
                text = "${tier.title} • Levels $pageStart–$pageEnd"
                setTextColor(UiColors.MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(4), dp(2), 0, dp(4))
            })

            mapContainer.addView(
                LevelMapView(
                    context = this@MainActivity,
                    startLevel = pageStart,
                    endLevel = pageEnd,
                    currentLevel = stats.currentAdventureLevel,
                    highestUnlocked = stats.highestUnlockedLevel
                ) { tappedLvl ->
                    soundManager.playButtonClick()
                    startLevel(tappedLvl, GameMode.INFINITE_ADVENTURE)
                }.apply {
                    layoutParams = fullWidthParams(8)
                }
            )
        }

        for (t in DifficultyTier.entries) {
            val chip = TextView(this).apply {
                text = "${t.title} (${tierRangeText(t)})"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(12), dp(8), dp(12), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                setOnClickListener {
                    soundManager.playButtonClick()
                    renderTierMap(t)
                }
            }
            tierTabButtons.add(chip)
            tierTabsRow.addView(chip)
        }
        tierTabsScroll.addView(tierTabsRow)
        // Insert tier tabs right above the map scroll
        outer.addView(tierTabsScroll)

        renderTierMap(currentTier)
        scroll.addView(mapContainer)
        outer.addView(scroll)

        screenHost.addView(outer)
        animateScreenEntrance()
    }

    private fun showStatsScreen(fromSettings: Boolean = false) {
        dismissModal()
        subScreenReturnToSettings = fromSettings
        currentScreen = Screen.STATS
        screenHost.removeAllViews()

        val scroll = ScrollView(this).apply {
            setBackgroundColor(UiColors.BG_WHITE)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }

        container.addView(makeHeaderBar(AppStrings.get("statistics_title")) {
            if (fromSettings) showSettingsScreen(settingsReturnToGame) else showHomeScreen()
        })

        val endlessAcc = if (stats.endlessTotalTaps > 0) {
            "${(stats.endlessSuccessfulTaps * 100) / stats.endlessTotalTaps}%"
        } else {
            "100%"
        }

        fun makeKpiCard(title: String, value: String, accentColor: Int): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(UiColors.BG_SOFT, 16, UiColors.BORDER_LIGHT, 1, context = this@MainActivity)
            setPadding(dp(14), dp(14), dp(14), dp(14))
            addView(View(this@MainActivity).apply {
                background = makeRoundedBg(accentColor, 4, context = this@MainActivity)
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(4)).apply { bottomMargin = dp(8) }
            })
            addView(TextView(this@MainActivity).apply {
                text = value
                setTextColor(UiColors.NAVY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
                typeface = Typeface.DEFAULT_BOLD
            })
            addView(TextView(this@MainActivity).apply {
                text = title
                setTextColor(UiColors.MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, dp(2), 0, 0)
            })
        }

        // 2x2 Hero KPI Grid
        val kpiRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = fullWidthParams(10)
        }
        kpiRow1.addView(makeKpiCard("Puzzles Solved", "${stats.totalPuzzlesCompleted}", UiColors.LIGHT_BLUE).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        })
        kpiRow1.addView(makeKpiCard("Best Streak", "${stats.bestStreak}", UiColors.AMBER).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        container.addView(kpiRow1)

        val kpiRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = fullWidthParams(12)
        }
        val fastestText = if (stats.fastestSolveTimeMillis > 0L) formatDuration(stats.fastestSolveTimeMillis) else "--:--"
        kpiRow2.addView(makeKpiCard("Fastest Clear", fastestText, UiColors.SUCCESS_GREEN).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        })
        kpiRow2.addView(makeKpiCard("Best Score", NumberFormat.getIntegerInstance().format(stats.bestScore), UiColors.NAVY).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        container.addView(kpiRow2)

        // 3-Column Mode & Precision Strip
        val stripCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = makeRoundedBg(UiColors.BG_SOFT, 16, UiColors.BORDER_LIGHT, 1, context = this@MainActivity)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = fullWidthParams(14)
        }
        fun addStripCol(label: String, value: String) {
            stripCard.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                addView(TextView(this@MainActivity).apply {
                    text = value
                    setTextColor(UiColors.NAVY)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    typeface = Typeface.DEFAULT_BOLD
                })
                addView(TextView(this@MainActivity).apply {
                    text = label
                    setTextColor(UiColors.MUTED)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                })
            })
        }
        addStripCol("Perfect Clears", "${stats.perfectClears}")
        addStripCol("Daily Solved", "${stats.completedDailyDates.size}")
        addStripCol("Endless Acc.", endlessAcc)
        container.addView(stripCard)

        // Difficulty-wise Performance Chart Card
        container.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(UiColors.BG_SOFT, 16, UiColors.BORDER_LIGHT, 1, context = this@MainActivity)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = fullWidthParams(14)
            addView(TextView(this@MainActivity).apply {
                text = "Tier Performance"
                setTextColor(UiColors.NAVY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = Typeface.DEFAULT_BOLD
            })
            addView(TextView(this@MainActivity).apply {
                text = "Completed count & average clear time per difficulty"
                setTextColor(UiColors.MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setPadding(0, dp(2), 0, dp(10))
            })
            addView(TierPerformanceChartView(this@MainActivity, stats.tierStats).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(205)
                )
            })
        })

        // Grouped Summary Details Card
        val detailCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(UiColors.BG_SOFT, 16, UiColors.BORDER_LIGHT, 1, context = this@MainActivity)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = fullWidthParams(14)
        }
        val extraItems = listOf(
            "Highest Level" to "${stats.highestUnlockedLevel}",
            "Total Arrows Removed" to NumberFormat.getIntegerInstance().format(stats.totalArrowsRemoved),
            "Average Solve Time" to formatDuration(stats.averageSolveTimeMillis),
            "Total Score" to NumberFormat.getIntegerInstance().format(stats.totalScore),
            "Endless Cleared" to "${stats.endlessPuzzlesCompleted}",
            "Total Mistakes / Hints" to "${stats.totalMistakes} / ${stats.totalHintsUsed}"
        )
        for ((label, value) in extraItems) {
            detailCard.addView(makeStatRow(this, label, value).apply {
                layoutParams = fullWidthParams(6)
            })
        }
        container.addView(detailCard)

        // Badges Progress Card
        val unlockedCount = stats.unlockedAchievements.size
        val totalBadges = AchievementId.entries.size
        val badgePct = ((unlockedCount * 100f) / totalBadges.coerceAtLeast(1)).toInt()
        container.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(UiColors.BG_SOFT, 16, UiColors.BORDER_LIGHT, 1, context = this@MainActivity)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = fullWidthParams(12)
            addView(TextView(this@MainActivity).apply {
                text = "${AppStrings.get("badges")} ($unlockedCount / $totalBadges)"
                setTextColor(UiColors.NAVY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.DEFAULT_BOLD
            })
            addView(SleekProgressView(this@MainActivity).apply {
                setProgressSmooth(badgePct)
                layoutParams = fullWidthParams(10).apply {
                    topMargin = dp(8)
                    height = dp(6)
                }
            })
            addView(makePrimaryButton(this@MainActivity, "View All Badges", UiColors.NAVY) {
                soundManager.playButtonClick()
                showAchievementsScreen(fromSettings)
            }.apply { layoutParams = fullWidthParams(0) })
        })

        scroll.addView(container)
        screenHost.addView(scroll)
        animateScreenEntrance()
    }

    private fun showAchievementsScreen(fromSettings: Boolean = false) {
        dismissModal()
        subScreenReturnToSettings = fromSettings
        currentScreen = Screen.ACHIEVEMENTS
        screenHost.removeAllViews()

        val scroll = ScrollView(this).apply {
            setBackgroundColor(UiColors.BG_WHITE)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(36), dp(20), dp(24))
        }

        container.addView(makeHeaderBar("${AppStrings.get("achievements_title")} (${stats.unlockedAchievements.size}/${AchievementId.entries.size})") {
            if (fromSettings) showSettingsScreen(settingsReturnToGame) else showHomeScreen()
        })

        for (ach in AchievementId.entries) {
            val unlocked = ach in stats.unlockedAchievements
            val rowCard = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeRoundedBg(
                    fillColor = if (unlocked) UiColors.SUCCESS_BG else UiColors.BG_SOFT,
                    radiusDp = 14,
                    strokeColor = if (unlocked) UiColors.SUCCESS_GREEN else UiColors.BORDER_LIGHT,
                    strokeWidthPx = 2,
                    context = this@MainActivity
                )
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = fullWidthParams(10)

                val iconPill = FrameLayout(this@MainActivity).apply {
                    background = makeRoundedBg(
                        fillColor = if (unlocked) UiColors.BG_WHITE else UiColors.BG_WHITE,
                        radiusDp = 12,
                        strokeColor = if (unlocked) UiColors.SUCCESS_GREEN else UiColors.BORDER_LIGHT,
                        strokeWidthPx = 2,
                        context = this@MainActivity
                    )
                    layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                        marginEnd = dp(12)
                    }
                    addView(VectorIconView(
                        this@MainActivity,
                        IconType.BADGE_TROPHY,
                        if (unlocked) UiColors.AMBER else UiColors.MUTED,
                        strokeDp = 2f
                    ))
                }
                addView(iconPill)

                val textCol = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                textCol.addView(TextView(this@MainActivity).apply {
                    text = ach.title
                    setTextColor(UiColors.NAVY)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    typeface = Typeface.DEFAULT_BOLD
                })
                textCol.addView(TextView(this@MainActivity).apply {
                    text = ach.description
                    setTextColor(UiColors.MUTED)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(0, dp(2), 0, 0)
                })
                addView(textCol)

                addView(TextView(this@MainActivity).apply {
                    text = if (unlocked) AppStrings.get("unlocked") else AppStrings.get("locked")
                    setTextColor(if (unlocked) UiColors.SUCCESS_GREEN else UiColors.MUTED)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.DEFAULT_BOLD
                    background = makeRoundedBg(UiColors.BG_WHITE, 10, context = this@MainActivity)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                })
            }
            container.addView(rowCard)
        }

        scroll.addView(container)
        screenHost.addView(scroll)
        animateScreenEntrance()
    }

    private fun showSettingsScreen(returnToGame: Boolean = false) {
        dismissModal()
        settingsReturnToGame = returnToGame
        currentScreen = Screen.SETTINGS
        screenHost.removeAllViews()

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(UiColors.BG_WHITE)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(UiColors.BG_WHITE)
            setPadding(dp(20), dp(16), dp(20), dp(20))
        }

        container.addView(makeHeaderBar(AppStrings.get("settings")) {
            if (returnToGame && currentBoard != null) {
                renderGameScreen()
            } else {
                showHomeScreen()
            }
        })

        // Quick Player Hub: Levels, Stats, Badges (moved cleanly from Home bottom)
        val hubRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = fullWidthParams(12)
        }
        hubRow.addView(makeSecondaryButton(this, AppStrings.get("levels")) {
            soundManager.playButtonClick()
            showLevelSelectScreen(fromSettings = true)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        })
        hubRow.addView(makeSecondaryButton(this, AppStrings.get("stats")) {
            soundManager.playButtonClick()
            showStatsScreen(fromSettings = true)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
        })
        hubRow.addView(makeSecondaryButton(this, AppStrings.get("badges")) {
            soundManager.playButtonClick()
            showAchievementsScreen(fromSettings = true)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        container.addView(hubRow)

        // Language Picker Card (All Indian Languages + English)
        val langSection = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeRoundedBg(UiColors.BG_SOFT, 14, UiColors.BORDER_LIGHT, context = this@MainActivity)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = fullWidthParams(12)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                soundManager.playButtonClick()
                showLanguagePickerModal(returnToGame)
            }
        }
        val langTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        langTextCol.addView(TextView(this).apply {
            text = AppStrings.get("language")
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
        })
        langTextCol.addView(TextView(this).apply {
            val cur = AppStrings.currentLanguage
            text = if (cur == AppLanguage.ENGLISH) cur.nativeName else "${cur.nativeName} (${cur.englishName})"
            setTextColor(UiColors.LIGHT_BLUE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(2), 0, 0)
        })
        langSection.addView(langTextCol)
        langSection.addView(VectorIconView(this, IconType.CHEVRON_RIGHT, UiColors.MUTED, strokeDp = 2f).apply {
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
        })
        container.addView(langSection)

        // Board Size & Shape Selector (moved here from Home to keep Home clean)
        val gridLabel = when {
            selectedRowDotCounts != null -> "Shape: ${selectedRowDotCounts!!.size}R"
            selectedGridRows != null && selectedGridCols != null -> "${selectedGridRows}×${selectedGridCols}"
            else -> "Auto (Progressive)"
        }
        val boardSizeSection = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = makeRoundedBg(UiColors.BG_SOFT, 14, UiColors.BORDER_LIGHT, context = this@MainActivity)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = fullWidthParams(12)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                soundManager.playButtonClick()
                showGridSizePicker()
            }
        }
        val boardSizeCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        boardSizeCol.addView(TextView(this).apply {
            text = "Board Size & Shape"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
        })
        boardSizeCol.addView(TextView(this).apply {
            text = gridLabel
            setTextColor(UiColors.LIGHT_BLUE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(2), 0, 0)
        })
        boardSizeSection.addView(boardSizeCol)
        boardSizeSection.addView(VectorIconView(this, IconType.CHEVRON_RIGHT, UiColors.MUTED, strokeDp = 2f).apply {
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
        })
        container.addView(boardSizeSection)

        // App Theme Segmented Control (Light | Dark)
        val appThemeSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(UiColors.BG_SOFT, 14, UiColors.BORDER_LIGHT, context = this@MainActivity)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = fullWidthParams(12)
        }
        appThemeSection.addView(TextView(this).apply {
            text = "App Theme"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(10))
        })
        val appSegRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = makeRoundedBg(UiColors.CARD_BG, 12, context = this@MainActivity)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val lightBtn = TextView(this).apply {
            text = "Light"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = if (!stats.darkMode) makeRoundedBg(UiColors.BG_WHITE, 10, UiColors.BORDER_LIGHT, 1, context = this@MainActivity) else null
            setTextColor(if (!stats.darkMode) UiColors.NAVY else UiColors.MUTED)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (stats.darkMode) {
                    soundManager.playButtonClick()
            stats = stats.copy(darkMode = false)
                    storage.saveStats(stats)
                    applyAppTheme(false)
                    showSettingsScreen(returnToGame)
                }
            }
        }
        val darkBtn = TextView(this).apply {
            text = "Dark"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = if (stats.darkMode) makeRoundedBg(UiColors.BG_WHITE, 10, UiColors.BORDER_LIGHT, 1, context = this@MainActivity) else null
            setTextColor(if (stats.darkMode) UiColors.NAVY else UiColors.MUTED)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                if (!stats.darkMode) {
                    soundManager.playButtonClick()
            stats = stats.copy(darkMode = true)
                    storage.saveStats(stats)
                    applyAppTheme(true)
                    showSettingsScreen(returnToGame)
                }
            }
        }
        appSegRow.addView(lightBtn)
        appSegRow.addView(darkBtn)
        appThemeSection.addView(appSegRow)
        container.addView(appThemeSection)

        container.addView(makeToggleRow(AppStrings.get("sound_effects"), stats.soundEnabled) { checked ->
    stats = stats.copy(soundEnabled = checked)
            soundManager.soundEnabled = checked
            storage.saveStats(stats)
            if (checked) soundManager.playButtonClick()
        }.apply { layoutParams = fullWidthParams(12) })

        container.addView(makeToggleRow(AppStrings.get("vibration_haptics"), stats.vibrationEnabled) { checked ->
    stats = stats.copy(vibrationEnabled = checked)
            soundManager.vibrationEnabled = checked
            storage.saveStats(stats)
        }.apply { layoutParams = fullWidthParams(12) })

        // Board Theme Segmented Selector
        val themeSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeRoundedBg(UiColors.BG_SOFT, 14, UiColors.BORDER_LIGHT, context = this@MainActivity)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = fullWidthParams(24)
        }
        themeSection.addView(TextView(this).apply {
            text = AppStrings.get("board_theme")
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(10))
        })
        val segRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = makeRoundedBg(UiColors.CARD_BG, 12, context = this@MainActivity)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val themeLabels = listOf("Light", "Midnight", "Blueprint")
        val themeButtons = ArrayList<TextView>(3)
        fun refreshThemeSeg() {
            for (i in BoardTheme.entries.indices) {
                val active = BoardTheme.entries[i] == stats.boardTheme
                themeButtons[i].background = if (active) {
                    makeRoundedBg(UiColors.BG_WHITE, 10, UiColors.BORDER_LIGHT, 1, context = this@MainActivity)
                } else {
                    null
                }
                themeButtons[i].setTextColor(if (active) UiColors.NAVY else UiColors.MUTED)
            }
        }
        for (i in BoardTheme.entries.indices) {
            val btn = TextView(this).apply {
                text = themeLabels[i]
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(8), dp(8), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    soundManager.playButtonClick()
            stats = stats.copy(boardTheme = BoardTheme.entries[i])
                    storage.saveStats(stats)
                    refreshThemeSeg()
                }
            }
            themeButtons.add(btn)
            segRow.addView(btn)
        }
        refreshThemeSeg()
        themeSection.addView(segRow)
        container.addView(themeSection)

        container.addView(makeSecondaryButton(
            this,
            "${AppStrings.get("privacy_policy")}  •  SR",
            fillColor = UiColors.BG_SOFT,
            textColor = UiColors.NAVY,
            strokeColor = UiColors.BORDER_LIGHT
        ) {
            soundManager.playButtonClick()
            showPrivacyPolicyModal()
        }.apply { layoutParams = fullWidthParams(12) })

        container.addView(makeSecondaryButton(
            this,
            AppStrings.get("reset_progress"),
            fillColor = UiColors.ERROR_BG,
            textColor = UiColors.ERROR_RED,
            strokeColor = UiColors.ERROR_RED
        ) {
            soundManager.playButtonClick()
            showResetProgressModal()
        }.apply { layoutParams = fullWidthParams(12) })

        scroll.addView(container)
        screenHost.addView(scroll)
        animateScreenEntrance()
    }

    private fun showLanguagePickerModal(returnToGame: Boolean) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(16))
        }
        card.addView(TextView(this).apply {
            text = AppStrings.get("language")
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(12))
        })

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(360)
            )
        }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        for (lang in AppLanguage.entries) {
            val selected = lang == AppStrings.currentLanguage
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = makeRoundedBg(
                    fillColor = if (selected) UiColors.LIGHT_BLUE_SOFT else UiColors.BG_SOFT,
                    radiusDp = 12,
                    strokeColor = if (selected) UiColors.LIGHT_BLUE else UiColors.BORDER_LIGHT,
                    strokeWidthPx = 2,
                    context = this@MainActivity
                )
                setPadding(dp(14), dp(11), dp(14), dp(11))
                layoutParams = fullWidthParams(8)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    soundManager.playButtonClick()
                    AppStrings.currentLanguage = lang
                    storage.saveLanguageCode(lang.code)
                    dismissModal()
                    showSettingsScreen(returnToGame)
                }
            }
            item.addView(TextView(this).apply {
                text = if (lang == AppLanguage.ENGLISH) lang.nativeName else "${lang.nativeName}  •  ${lang.englishName}"
                setTextColor(if (selected) UiColors.LIGHT_BLUE else UiColors.NAVY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (selected) {
                item.addView(VectorIconView(this, IconType.CHECK, UiColors.LIGHT_BLUE, strokeDp = 2.2f).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                })
            }
            list.addView(item)
        }
        scroll.addView(list)
        card.addView(scroll)

        card.addView(makeSecondaryButton(this, AppStrings.get("cancel")) {
            soundManager.playButtonClick()
            dismissModal()
        }.apply {
            layoutParams = fullWidthParams(0).apply { topMargin = dp(10) }
        })

        showModalCard(card, dismissOnOutsideTap = true)
    }

    private fun showPrivacyPolicyModal() {
        val policyUrl = "https://ramareddy1822.github.io/ARROW-ESCAPE/privacy-policy.html"
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
        }
        card.addView(TextView(this).apply {
            text = "${AppStrings.get("privacy_policy")} • SR"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
        })
        card.addView(TextView(this).apply {
            text = "Arrow Escape (${BuildConfig.VERSION_NAME}) is developed by SR.\n\n" +
                "• 100% Offline: No personal data is collected, transmitted, or shared.\n" +
                "• No Ads or Trackers: Zero analytics SDKs or third-party tracking.\n" +
                "• Local Storage Only: Your levels, scores, badges, and settings stay strictly on your device."
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setPadding(0, dp(10), 0, dp(16))
        })

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = fullWidthParams(0)
        }
        btnRow.addView(makeSecondaryButton(this, "Close") {
            soundManager.playButtonClick()
            dismissModal()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        })
        btnRow.addView(makePrimaryButton(this, "Open Web Page", UiColors.LIGHT_BLUE) {
            soundManager.playButtonClick()
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(policyUrl)))
            } catch (_: Exception) {
                Toast.makeText(this@MainActivity, policyUrl, Toast.LENGTH_LONG).show()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f)
        })
        card.addView(btnRow)

        showModalCard(card, dismissOnOutsideTap = true)
    }

    private fun showResetProgressModal() {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
        }
        card.addView(TextView(this).apply {
            text = "Reset Progress?"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
        })
        card.addView(TextView(this).apply {
            text = "This will clear your levels, scores, and statistics locally."
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setPadding(0, dp(8), 0, dp(18))
        })
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        btnRow.addView(makeSecondaryButton(this, "Cancel") {
            soundManager.playButtonClick()
            dismissModal()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        })
        btnRow.addView(makePrimaryButton(this, "Reset", UiColors.ERROR_RED) {
            soundManager.playButtonClick()
            storage.resetAllProgress()
            stats = storage.loadStats()
            dismissModal()
            showHomeScreen()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        card.addView(btnRow)
        showModalCard(card)
    }

    private fun makeHeaderBar(title: String, onBack: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = fullWidthParams(18)

            addView(makeCircleIconButton(this@MainActivity, IconType.BACK) {
                soundManager.playButtonClick()
                onBack()
            }.apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(12)
            })

            addView(TextView(this@MainActivity).apply {
                text = title
                setTextColor(UiColors.NAVY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                typeface = Typeface.DEFAULT_BOLD
            })
        }
    }

    private fun makeToggleRow(label: String, initial: Boolean, onToggle: (Boolean) -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = makeRoundedBg(UiColors.BG_SOFT, 14, UiColors.BORDER_LIGHT, context = this@MainActivity)

            addView(TextView(this@MainActivity).apply {
                text = label
                setTextColor(UiColors.NAVY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })

            addView(ToggleSwitchView(this@MainActivity, initial) { isChecked ->
                onToggle(isChecked)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(50), dp(28))
            })
        }
    }

    private fun applyAppTheme(dark: Boolean) {
        UiColors.applyDarkMode(dark)
        rootContainer.setBackgroundColor(UiColors.BG_WHITE)
        applyStatusBarTheme(dark)
    }

    private fun applyStatusBarTheme(dark: Boolean) {
        try {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        } catch (_: Exception) {
        }
    }

    private fun animateScreenEntrance() {
        screenHost.alpha = 0f
        screenHost.animate().alpha(1f).setDuration(170L).start()
    }

    private fun showGridSizePicker(restartCurrentLevel: Boolean = false) {
        val symbolEntries = listOf(
            "♥ Heart Symbol" to "Heart",
            "◆ Diamond Symbol" to "Diamond",
            "⏳ Hourglass Symbol" to "Hourglass",
            "✚ Cross Symbol" to "Cross",
            "⬡ Hexagon Symbol" to "Hexagon",
            "★ Star Symbol" to "Star",
            "♛ Crown Symbol" to "Crown",
            "🌲 Tree Symbol" to "Tree",
            "🚀 Rocket Symbol" to "Rocket",
            "🛡 Shield Symbol" to "Shield",
            "🦋 Butterfly Symbol" to "Butterfly",
            "➤ Arrowhead Symbol" to "Arrowhead"
        )
        val rectDims = listOf(
            9 to 4, 4 to 9, 8 to 9, 9 to 8, 9 to 9,
            10 to 6, 12 to 12, 15 to 10, 20 to 20, 45 to 45, 90 to 90,
            120 to 120, 150 to 150, 200 to 200
        )

        val presets = ArrayList<String>()
        presets.add("Auto (Progressive + In-Between Symbols)")
        for ((label, _) in symbolEntries) presets.add(label)
        for ((r, c) in rectDims) presets.add("$r × $c")
        presets.add("Custom (Rows × Cols)")
        presets.add("Custom Row Dots")

        val symbolProfiles = HashMap<Int, List<Int>>()
        for (idx in symbolEntries.indices) {
            symbolProfiles[1 + idx] = PuzzleGenerator.symbolShapeProfile(symbolEntries[idx].second)
        }
        val rectOffset = 1 + symbolEntries.size

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(16))
        }
        card.addView(TextView(this).apply {
            text = "Board Size & Shape"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(12))
        })

        val maxListHeight = minOf(dp(340), (resources.displayMetrics.heightPixels * 0.45f).toInt().coerceAtLeast(dp(160)))
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                maxListHeight
            )
        }
        val listCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        for (i in presets.indices) {
            listCol.addView(makeSecondaryButton(this, presets[i], UiColors.BG_SOFT, UiColors.NAVY) {
                soundManager.playButtonClick()
                dismissModal()
                when {
                    i == presets.size - 2 -> showCustomGridSizeDialog(restartCurrentLevel)
                    i == presets.size - 1 -> showCustomRowDotsDialog(restartCurrentLevel)
                    i == 0 -> {
                        selectedGridRows = null
                        selectedGridCols = null
                        selectedRowDotCounts = null
                        if (restartCurrentLevel && currentBoard != null) {
                            startLevel(stats.currentAdventureLevel, GameMode.INFINITE_ADVENTURE)
                        } else if (currentScreen == Screen.SETTINGS) {
                            showSettingsScreen(settingsReturnToGame)
                        } else if (currentScreen == Screen.HOME) {
                            showHomeScreen()
                        }
                    }
                    symbolProfiles.containsKey(i) -> {
                        selectedGridRows = null
                        selectedGridCols = null
                        selectedRowDotCounts = symbolProfiles[i]
                        startLevel(1, GameMode.CUSTOM_BOARD, forceNewSeed = true)
                    }
                    else -> {
                        val chosen = rectDims[i - rectOffset]
                        selectedGridRows = chosen.first
                        selectedGridCols = chosen.second
                        selectedRowDotCounts = null
                        startLevel(1, GameMode.CUSTOM_BOARD, forceNewSeed = true)
                    }
                }
            }.apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                layoutParams = fullWidthParams(6)
            })
        }
        scroll.addView(listCol)
        card.addView(scroll)

        card.addView(makeSecondaryButton(this, "Cancel", UiColors.BG_WHITE) {
            soundManager.playButtonClick()
            dismissModal()
        }.apply { layoutParams = fullWidthParams(0).apply { topMargin = dp(10) } })

        showModalCard(card)
    }

    private fun showCustomRowDotsDialog(restartCurrentLevel: Boolean) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
        }
        card.addView(TextView(this).apply {
            text = "Custom Row Dot Counts"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
        })
        card.addView(TextView(this).apply {
            text = "Enter comma-separated dot counts per row (3+ rows, 1–200 dots each)."
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(0, dp(4), 0, dp(12))
        })
        val input = makeStyledInput(
            this,
            "e.g. 6, 8, 10, 8, 6",
            selectedRowDotCounts?.joinToString(",") ?: ""
        ).apply {
            layoutParams = fullWidthParams(16)
        }
        card.addView(input)

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(makeSecondaryButton(this, "Cancel") {
            soundManager.playButtonClick()
            dismissModal()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        })
        btnRow.addView(makePrimaryButton(this, "Apply", UiColors.NAVY) {
            soundManager.playButtonClick()
            val counts = input.text.toString()
                .split(",", " ")
                .mapNotNull { it.trim().toIntOrNull()?.coerceIn(1, 200) }
            if (counts.size >= 3) {
                selectedRowDotCounts = counts
                selectedGridRows = null
                selectedGridCols = null
                dismissModal()
                startLevel(1, GameMode.CUSTOM_BOARD, forceNewSeed = true)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        card.addView(btnRow)
        showModalCard(card)
    }

    private fun showCustomGridSizeDialog(restartCurrentLevel: Boolean) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(20))
        }
        card.addView(TextView(this).apply {
            text = "Custom Board Size"
            setTextColor(UiColors.NAVY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
        })
        card.addView(TextView(this).apply {
            text = "Choose any Rows × Columns between 3 and 200."
            setTextColor(UiColors.MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(0, dp(4), 0, dp(12))
        })
        val rowsInput = makeStyledInput(this, "Rows (3–200)", (selectedGridRows ?: 9).toString()).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            layoutParams = fullWidthParams(10)
        }
        val colsInput = makeStyledInput(this, "Columns (3–200)", (selectedGridCols ?: 9).toString()).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            layoutParams = fullWidthParams(16)
        }
        card.addView(rowsInput)
        card.addView(colsInput)

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnRow.addView(makeSecondaryButton(this, "Cancel") {
            soundManager.playButtonClick()
            dismissModal()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        })
        btnRow.addView(makePrimaryButton(this, "Apply", UiColors.NAVY) {
            soundManager.playButtonClick()
            val r = rowsInput.text.toString().toIntOrNull()?.coerceIn(3, 200) ?: 9
            val c = colsInput.text.toString().toIntOrNull()?.coerceIn(3, 200) ?: 9
            selectedGridRows = r
            selectedGridCols = c
            selectedRowDotCounts = null
            dismissModal()
            startLevel(1, GameMode.CUSTOM_BOARD, forceNewSeed = true)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        card.addView(btnRow)
        showModalCard(card)
    }

    private fun fullWidthParams(bottomMarginDp: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(bottomMarginDp)
        }
    }
}
