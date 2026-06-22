package com.example.game

import android.app.Application
import android.os.VibrationEffect
import android.os.Vibrator
import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.GameStats
import com.example.data.StatsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class CarromViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val repository = StatsRepository(db.statsDao())
    private val soundManager = CarromSoundManager(application)

    // UI state flows
    val statsFlow = repository.statsFlow

    private val _gameMode = MutableStateFlow(GameMode.MENU)
    val gameMode: StateFlow<GameMode> = _gameMode.asStateFlow()

    private val _ruleType = MutableStateFlow(RuleType.CARROM)
    val ruleType: StateFlow<RuleType> = _ruleType.asStateFlow()

    private val _pucks = MutableStateFlow<List<Puck>>(emptyList())
    val pucks: StateFlow<List<Puck>> = _pucks.asStateFlow()

    private val _currentTurn = MutableStateFlow(0) // 0 for Player 1, 1 for Player 2 / CPU
    val currentTurn: StateFlow<Int> = _currentTurn.asStateFlow()

    private val _p1Score = MutableStateFlow(0)
    val p1Score: StateFlow<Int> = _p1Score.asStateFlow()

    private val _p2Score = MutableStateFlow(0)
    val p2Score: StateFlow<Int> = _p2Score.asStateFlow()

    private val _p1PocketedCount = MutableStateFlow(0)
    val p1PocketedCount: StateFlow<Int> = _p1PocketedCount.asStateFlow()

    private val _p2PocketedCount = MutableStateFlow(0)
    val p2PocketedCount: StateFlow<Int> = _p2PocketedCount.asStateFlow()

    // Physics parameters & states
    val pockets = listOf(
        Pocket(85f, 85f),
        Pocket(915f, 85f),
        Pocket(85f, 915f),
        Pocket(915f, 915f)
    )

    private val drag = 0.987f // Championship ultra-smooth powered board
    private val restitution = 0.88f

    // Active strike states
    private val _strikerX = MutableStateFlow(500f)
    val strikerX: StateFlow<Float> = _strikerX.asStateFlow()

    private val _strikerY = MutableStateFlow(800f)
    val strikerY: StateFlow<Float> = _strikerY.asStateFlow()

    private val _isSimulationRunning = MutableStateFlow(false)
    val isSimulationRunning: StateFlow<Boolean> = _isSimulationRunning.asStateFlow()

    private val _pullBackX = MutableStateFlow(0f)
    val pullBackX: StateFlow<Float> = _pullBackX.asStateFlow()

    private val _pullBackY = MutableStateFlow(0f)
    val pullBackY: StateFlow<Float> = _pullBackY.asStateFlow()

    private val _isAiming = MutableStateFlow(false)
    val isAiming: StateFlow<Boolean> = _isAiming.asStateFlow()

    private val _foulMessage = MutableStateFlow<String?>(null)
    val foulMessage: StateFlow<String?> = _foulMessage.asStateFlow()

    private val _winnerMessage = MutableStateFlow<String?>(null)
    val winnerMessage: StateFlow<String?> = _winnerMessage.asStateFlow()

    // Game variables
    var currentDifficulty = BotDifficulty.MEDIUM
    var matchStake = 400
    var p2Name = "Kirsten"
    private var puckIdCounter = 1

    // Game loop control
    private var physicsJob: Job? = null
    private var pucksInPocketThisTurn = mutableListOf<PieceType>()
    private var hasPocketedOwnPieceThisTurn = false
    private var strikerPocketedThisTurn = false
    private var coverRequired = false
    private var queenSunkThisTurn = false
    private var queenPocketedPlayer = 0 // Tracks which player (0 or 1) pocketed the Queen

    init {
        // Prepare initial stats in room if empty
        viewModelScope.launch {
            val s = repository.getStatsDirect()
            if (s.playerName.isEmpty()) {
                repository.updateStats(GameStats())
            }
        }
    }

    fun selectGameMode(mode: GameMode) {
        _gameMode.value = mode
        if (mode == GameMode.MENU || mode == GameMode.STATS_CUSTOM) {
            stopGameAndReset()
        }
    }

    private fun stopGameAndReset() {
        physicsJob?.cancel()
        _isSimulationRunning.value = false
        _isAiming.value = false
        _foulMessage.value = null
        _winnerMessage.value = null
        _p1Score.value = 0
        _p2Score.value = 0
        _p1PocketedCount.value = 0
        _p2PocketedCount.value = 0
        _pucks.value = emptyList()
    }

    fun startNewGame(mode: GameMode, rule: RuleType = RuleType.CARROM, difficulty: BotDifficulty = BotDifficulty.MEDIUM, stake: Int = 400, secondPlayerName: String = "Kirsten") {
        stopGameAndReset()
        _gameMode.value = mode
        _ruleType.value = rule
        currentDifficulty = difficulty
        matchStake = stake
        p2Name = if (mode == GameMode.VS_BOT) "CPU (Bot)" else secondPlayerName

        puckIdCounter = 1
        val items = mutableListOf<Puck>()

        // Put Queen in very center ONLY for CARROM or FREESTYLE (Disc pool has no Queen)
        if (rule == RuleType.CARROM || rule == RuleType.FREESTYLE) {
            items.add(Puck(puckIdCounter++, PieceType.QUEEN, 500f, 500f, radius = 24f, mass = 1.0f))
        }

        // Inner circle pattern (6 pucks at mathematically perfect radius 49.0f so they touch touch but never overlap)
        val innerRadius = 49.0f
        for (i in 0 until 6) {
            val angle = (i * Math.PI / 3).toFloat()
            val px = 500f + innerRadius * cos(angle)
            val py = 500f + innerRadius * sin(angle)
            val type = if (i % 2 == 0) PieceType.WHITE else PieceType.BLACK
            items.add(Puck(puckIdCounter++, type, px, py, radius = 24f, mass = 1.0f))
        }

        // Outer circle pattern (12 pucks packed perfectly with alternating diagonal & intermediate touch radiuses to eliminate overlaps!)
        for (i in 0 until 12) {
            val angle = (i * Math.PI / 6).toFloat()
            val radiusForOuter = if (i % 2 == 0) 98.0f else 85.0f
            val px = 500f + radiusForOuter * cos(angle)
            val py = 500f + radiusForOuter * sin(angle)
            // alternate White and Black matching the standard geometry
            val type = if (i % 2 == 0) PieceType.BLACK else PieceType.WHITE
            items.add(Puck(puckIdCounter++, type, px, py, radius = 24f, mass = 1.0f))
        }

        // Add Premium Striker with professional 3.2f championship mass for powerful solid hits
        resetStrikerToBaseline()
        items.add(Puck(0, PieceType.STRIKER, _strikerX.value, _strikerY.value, radius = 31f, mass = 3.2f))

        _pucks.value = items
        _currentTurn.value = 0 // Player 1 (White) goes first
        coverRequired = false
        _foulMessage.value = null
        _winnerMessage.value = null
        _p1Score.value = 0
        _p2Score.value = 0
        _p1PocketedCount.value = 0
        _p2PocketedCount.value = 0

        // Deduct match entry coins
        viewModelScope.launch {
            if (mode != GameMode.PRACTICE) {
                repository.addCoins(-matchStake)
            }
        }

        soundManager.playGameStart()
        startPhysicsLoop()
    }

    private fun resetStrikerToBaseline() {
        val yBaseline = if (_currentTurn.value == 0 || _gameMode.value == GameMode.PRACTICE) 800f else 200f
        _strikerX.value = 500f
        _strikerY.value = yBaseline

        // Update striker position inside pucks list
        val currentPucks = _pucks.value.map { puck ->
            if (puck.type == PieceType.STRIKER) {
                puck.copy(x = 500f, y = yBaseline, vx = 0f, vy = 0f, isPocketed = false, scale = 1.0f)
            } else puck
        }
        _pucks.value = currentPucks
    }

    fun updateStrikerBaselinePosition(x: Float) {
        if (_isSimulationRunning.value || _isAiming.value) return
        val clampedX = x.coerceIn(220f, 780f)
        _strikerX.value = clampedX

        val currentPucks = _pucks.value.map { puck ->
            if (puck.type == PieceType.STRIKER) {
                puck.copy(x = clampedX)
            } else puck
        }
        _pucks.value = currentPucks
    }

    fun startAiming() {
        if (_isSimulationRunning.value) return
        // Do not allow player to aim during Bot turn
        if (_gameMode.value == GameMode.VS_BOT && _currentTurn.value == 1) return
        _isAiming.value = true
        _pullBackX.value = 0f
        _pullBackY.value = 0f
    }

    fun updateAimVector(dx: Float, dy: Float) {
        if (!_isAiming.value) return
        // Map drag gesture strength
        _pullBackX.value = dx.coerceIn(-180f, 180f)
        _pullBackY.value = dy.coerceIn(-180f, 180f)
    }

    fun releaseAndFire() {
        if (!_isAiming.value) return
        _isAiming.value = false

        val pbX = _pullBackX.value
        val pbY = _pullBackY.value
        val speedFactor = 0.12f // Scaled down for beautifully smooth, professional, premium velocity glides

        // Strike direction is opposite to pullback (slingshot)
        val fireVx = -pbX * speedFactor
        val fireVy = -pbY * speedFactor

        // Minimum speed trigger
        if (fireVx * fireVx + fireVy * fireVy > 0.4f) {
            triggerStrike(fireVx, fireVy)
        } else {
            _pullBackX.value = 0f
            _pullBackY.value = 0f
        }
    }

    private fun triggerStrike(vx: Float, vy: Float) {
        pucksInPocketThisTurn.clear()
        hasPocketedOwnPieceThisTurn = false
        strikerPocketedThisTurn = false
        queenSunkThisTurn = false

        val speedVal = kotlin.math.sqrt(vx * vx + vy * vy)
        val powerRatio = (speedVal / 50f).coerceIn(0f, 1f)
        soundManager.playStrikerFlick(powerRatio)

        _pucks.value = _pucks.value.map { puck ->
            if (puck.type == PieceType.STRIKER) {
                puck.vx = vx
                puck.vy = vy
            }
            puck
        }
        _isSimulationRunning.value = true

        // Execute first strike physics step INSTANTLY in the same callstack to eliminate any lag or frame delays!
        runPhysicsStep()

        startPhysicsLoop()
    }

    private fun startPhysicsLoop() {
        physicsJob?.cancel()
        physicsJob = viewModelScope.launch {
            // Highly-responsive game loop operating at ultra-high priority
            while (_isSimulationRunning.value) {
                runPhysicsStep()
                delay(12) // High frequency tickrate of 12ms (approx 83 FPS) for perfect physics tracking
            }
        }
    }

    fun runPhysicsStep() {
        val currentList = _pucks.value
        val active = currentList.filter { !it.isPocketed && it.targetPocketX == null }
        val pocketing = currentList.filter { it.targetPocketX != null && !it.isPocketed }

        // Perform 4 sub-steps per frame tick for extreme physics precision & ultra-smooth motion
        val subSteps = 4
        val dt = 1f / subSteps

        for (step in 0 until subSteps) {
            // 1. Position update and drag friction application
            for (p in active) {
                if (p.targetPocketX != null) continue
                p.x += p.vx * dt
                p.y += p.vy * dt

                // Apply drag fractionally
                val currentDrag = java.lang.Math.pow(drag.toDouble(), dt.toDouble()).toFloat()
                p.vx *= currentDrag
                p.vy *= currentDrag

                if (p.speedSq < 0.08f) {
                    p.vx = 0f
                    p.vy = 0f
                }
            }

            // 2. Wall impact cushions check (boundary: 70f to 930f)
            for (p in active) {
                if (p.targetPocketX != null) continue
                val r = p.radius
                if (p.x < 70f + r) {
                    p.x = 70f + r
                    p.vx = -p.vx * restitution
                    if (p.speed > 1f) {
                        triggerVibe(p.speed)
                        soundManager.playWallCollision(p.speed * 0.7f)
                    }
                }
                if (p.x > 930f - r) {
                    p.x = 930f - r
                    p.vx = -p.vx * restitution
                    if (p.speed > 1f) {
                        triggerVibe(p.speed)
                        soundManager.playWallCollision(p.speed * 0.7f)
                    }
                }
                if (p.y < 70f + r) {
                    p.y = 70f + r
                    p.vy = -p.vy * restitution
                    if (p.speed > 1f) {
                        triggerVibe(p.speed)
                        soundManager.playWallCollision(p.speed * 0.7f)
                    }
                }
                if (p.y > 930f - r) {
                    p.y = 930f - r
                    p.vy = -p.vy * restitution
                    if (p.speed > 1f) {
                        triggerVibe(p.speed)
                        soundManager.playWallCollision(p.speed * 0.7f)
                    }
                }
            }

            // 3. Circle-to-Circle Elastic Collisions with overlap resolution
            for (i in 0 until active.size) {
                val p1 = active[i]
                if (p1.targetPocketX != null) continue
                for (j in i + 1 until active.size) {
                    val p2 = active[j]
                    if (p2.targetPocketX != null) continue

                    val dx = p2.x - p1.x
                    val dy = p2.y - p1.y
                    val dist = sqrt(dx * dx + dy * dy)
                    val minDist = p1.radius + p2.radius

                    if (dist < minDist && dist > 0.01f) {
                        // Push apart proportionally based on mass to prevent intersection sinks
                        val overlap = minDist - dist
                        val nx = dx / dist
                        val ny = dy / dist

                        val totalMass = p1.mass + p2.mass
                        val ratio1 = p2.mass / totalMass
                        val ratio2 = p1.mass / totalMass

                        p1.x -= nx * overlap * ratio1
                        p1.y -= ny * overlap * ratio1
                        p2.x += nx * overlap * ratio2
                        p2.y += ny * overlap * ratio2

                        // Relative velocity along collision axis
                        val rvx = p2.vx - p1.vx
                        val rvy = p2.vy - p1.vy
                        val normalVel = rvx * nx + rvy * ny

                        if (normalVel < 0f) {
                            val impulse = -(1f + restitution) * normalVel / (1f / p1.mass + 1f / p2.mass)

                            p1.vx -= impulse * nx / p1.mass
                            p1.vy -= impulse * ny / p1.mass
                            p2.vx += impulse * nx / p2.mass
                            p2.vy += impulse * ny / p2.mass

                            // Play piece collision sound
                            val relativeVelocity = abs(normalVel)
                            if (relativeVelocity > 0.5f) {
                                if (p1.type == PieceType.STRIKER || p2.type == PieceType.STRIKER) {
                                    soundManager.playStrikerCoinCollision(relativeVelocity)
                                } else {
                                    soundManager.playCoinCollision(relativeVelocity)
                                }
                            }

                            // Trigger subtle vibration for heavy hit
                            if (abs(normalVel) > 4f) {
                                triggerVibe(abs(normalVel))
                            }
                        }
                    }
                }
            }

            // 4. Checking pocket entry (must be closer to center or deep enough inside)
            for (p in active) {
                if (p.targetPocketX != null) continue
                for (pocket in pockets) {
                    val dx = p.x - pocket.cx
                    val dy = p.y - pocket.cy
                    val dist = sqrt(dx * dx + dy * dy)
                    if (dist < pocket.radius * 0.75f) {
                        p.targetPocketX = pocket.cx
                        p.targetPocketY = pocket.cy
                        p.scale = 1.0f
                        // Absorb most velocity instantly so standard coins stay perfectly focused on pocket hole area
                        p.vx *= 0.08f
                        p.vy *= 0.08f
                        soundManager.playPocketDrop()
                    }
                }
            }
        }

        // 4.5 Slide and scale down pocketing pucks smoothly synchronous in the physics tick
        for (p in pocketing) {
            val targetX = p.targetPocketX!!
            val targetY = p.targetPocketY!!

            // Approach the absolute center smoothly to show a beautiful localized descent
            val centerApproachSpeed = 0.22f
            p.x += (targetX - p.x) * centerApproachSpeed
            p.y += (targetY - p.y) * centerApproachSpeed

            p.vx = 0f
            p.vy = 0f

            // Scale down gradually for a gorgeous, satisfying, premium visual swallowing effect
            val previousScale = p.scale
            p.scale = (p.scale - 0.038f).coerceAtLeast(0f)

            if (p.scale <= 0f && previousScale > 0f) {
                p.isPocketed = true
                p.vx = 0f
                p.vy = 0f
                p.x = targetX
                p.y = targetY
                puckPocketedPostSync(p)
            }
        }

        // Determine if any pieces are still in motion on the board
        var anyMoving = false
        for (p in currentList) {
            if (!p.isPocketed) {
                if (p.targetPocketX != null) {
                    anyMoving = true // keep simulation active during pocketing scale-down slide!
                } else if (p.vx * p.vx + p.vy * p.vy > 0.08f) {
                    anyMoving = true
                }
            }
        }

        // 5. Update state
        _pucks.value = currentList.map { it.copy() }

        // If nothing is moving, shot is completed
        if (!anyMoving && _isSimulationRunning.value) {
            for (p in currentList) {
                p.vx = 0f
                p.vy = 0f
            }
            _pucks.value = currentList.map { it.copy() }
            _isSimulationRunning.value = false
            handleTurnEnded()
        }
    }

    private fun puckPocketedPostSync(puck: Puck) {
        val type = puck.type
        pucksInPocketThisTurn.add(type)

        // Register rule logic
        val ownColor = if (_currentTurn.value == 0) PieceType.WHITE else PieceType.BLACK

        if (type == PieceType.STRIKER) {
            strikerPocketedThisTurn = true
        } else if (_ruleType.value == RuleType.FREESTYLE) {
            hasPocketedOwnPieceThisTurn = true // Always shoot again on pocketing any piece in freestyle
            val pts = when (type) {
                PieceType.WHITE -> 10
                PieceType.BLACK -> 5
                PieceType.QUEEN -> 50
                else -> 0
            }
            if (_currentTurn.value == 0) {
                _p1Score.value += pts
                _p1PocketedCount.value += 1
            } else {
                _p2Score.value += pts
                _p2PocketedCount.value += 1
            }
        } else {
            // DISC_POOL or CARROM
            if (type == ownColor) {
                hasPocketedOwnPieceThisTurn = true
                if (_currentTurn.value == 0) {
                    _p1Score.value += 10
                    _p1PocketedCount.value += 1
                } else {
                    _p2Score.value += 10
                    _p2PocketedCount.value += 1
                }
            } else if (type == PieceType.QUEEN) {
                queenSunkThisTurn = true
                queenPocketedPlayer = _currentTurn.value
            } else {
                // Pocketed opponent color
                if (_currentTurn.value == 0) {
                    _p2Score.value += 10
                    _p2PocketedCount.value += 1
                } else {
                    _p1Score.value += 10
                    _p1PocketedCount.value += 1
                }
            }
        }
    }

    private fun handleTurnEnded() {
        viewModelScope.launch {
            delay(500) // visual breath room

            val activePucks = _pucks.value.filter { !it.isPocketed && it.type != PieceType.STRIKER }
            val countWhite = activePucks.count { it.type == PieceType.WHITE }
            val countBlack = activePucks.count { it.type == PieceType.BLACK }

            val pName = if (_currentTurn.value == 0) "Player 1" else p2Name

            if (strikerPocketedThisTurn) {
                soundManager.playFoul()
                _foulMessage.value = "Foul! Striker Pocketed. Penalty coin returned!"
                if (_currentTurn.value == 0) {
                    _p1Score.value = (_p1Score.value - 10).coerceAtLeast(0)
                    if (_p1PocketedCount.value > 0) {
                        _p1PocketedCount.value -= 1
                        returnPieceToCenter(PieceType.WHITE)
                    }
                } else {
                    _p2Score.value = (_p2Score.value - 10).coerceAtLeast(0)
                    if (_p2PocketedCount.value > 0) {
                        _p2PocketedCount.value -= 1
                        returnPieceToCenter(PieceType.BLACK)
                    }
                }

                // If player sunk Queen and then pocketed striker, spawn Queen back
                if (queenSunkThisTurn) {
                    returnQueenToCenter()
                    queenSunkThisTurn = false
                    coverRequired = false
                }

                delay(1600)
                _foulMessage.value = null
                switchTurn()
            } else {
                // If Queen pocketed:
                if (queenSunkThisTurn) {
                    queenSunkThisTurn = false
                    if (hasPocketedOwnPieceThisTurn) {
                        // Sunk AND covered in same turn!
                        coverRequired = false
                        soundManager.playQueenCoveredSuccess()
                        _foulMessage.value = "$pName pocketed & COVERED Red Queen! (+50 Points)"
                        if (_currentTurn.value == 0) {
                            _p1Score.value += 50
                        } else {
                            _p2Score.value += 50
                        }
                    } else {
                        // Requires cover in the next shot
                        coverRequired = true
                        _foulMessage.value = "Red Queen Pocketed! Pocket your cover piece next shot!"
                    }
                    delay(1600)
                    _foulMessage.value = null

                    // Give same player a visual reset & next shot to try to cover!
                    resetStrikerToBaseline()
                    if (_currentTurn.value == 1 && _gameMode.value == GameMode.VS_BOT) {
                        triggerBotTurn()
                    }
                } else if (coverRequired) {
                    // This shot was the cover attempt!
                    if (hasPocketedOwnPieceThisTurn) {
                        coverRequired = false
                        soundManager.playQueenCoveredSuccess()
                        _foulMessage.value = "Queen COVERED successfully! (+50 Points)"
                        if (queenPocketedPlayer == 0) {
                            _p1Score.value += 50
                        } else {
                            _p2Score.value += 50
                        }
                        delay(1400)
                        _foulMessage.value = null

                        // Continued turn since cover succeeded
                        resetStrikerToBaseline()
                        if (_currentTurn.value == 1 && _gameMode.value == GameMode.VS_BOT) {
                            triggerBotTurn()
                        }
                    } else {
                        coverRequired = false
                        soundManager.playFoul()
                        _foulMessage.value = "Failed to cover Queen! Returned to center."
                        returnQueenToCenter()
                        delay(1600)
                        _foulMessage.value = null

                        // Lost cover, shift turn
                        switchTurn()
                    }
                } else {
                    // Standard turn progression
                    if (hasPocketedOwnPieceThisTurn) {
                        // Shoot again
                        resetStrikerToBaseline()
                        if (_currentTurn.value == 1 && _gameMode.value == GameMode.VS_BOT) {
                            triggerBotTurn()
                        }
                    } else {
                        switchTurn()
                    }
                }
            }

            // Check game end conditions
            if (_ruleType.value == RuleType.FREESTYLE) {
                val totalRemaining = activePucks.size
                if (totalRemaining == 0) {
                    declareWinner(_p1Score.value >= _p2Score.value)
                } else if (_p1Score.value >= 160) {
                    declareWinner(true)
                } else if (_p2Score.value >= 160) {
                    declareWinner(false)
                }
            } else {
                if (countWhite == 0 || countBlack == 0) {
                    declareWinner(countWhite == 0)
                }
            }
        }
    }

    private fun findEmptyCenterPosition(currentPucks: List<Puck>, radius: Float): Pair<Float, Float> {
        val cx = 500f
        val cy = 500f
        var angle = 0.0
        var distance = 0f

        while (true) {
            val potentialX = cx + distance * cos(angle).toFloat()
            val potentialY = cy + distance * sin(angle).toFloat()

            // Check if any active piece overlaps this position significantly
            val overlaps = currentPucks.any { other ->
                if (other.isPocketed || other.type == PieceType.STRIKER) {
                    false
                } else {
                    val dx = other.x - potentialX
                    val dy = other.y - potentialY
                    val d = sqrt(dx * dx + dy * dy)
                    d < (radius + other.radius - 2f) // keep them distinct with a tiny buffer
                }
            }
            if (!overlaps) {
                return Pair(potentialX, potentialY)
            }

            // Spiral outward
            angle += 0.53 // ~30 degrees
            distance += 4.5f // Expand slightly
            if (distance > 300f) {
                // Emergency fallback if board is extremely crowded
                return Pair(500f + (Math.random() * 20 - 10).toFloat(), 500f + (Math.random() * 20 - 10).toFloat())
            }
        }
    }

    private fun returnPieceToCenter(type: PieceType) {
        val current = _pucks.value.toMutableList()
        val index = current.indexOfFirst { it.type == type && it.isPocketed }
        if (index != -1) {
            val targetRadius = current[index].radius
            val (freeX, freeY) = findEmptyCenterPosition(current, targetRadius)
            current[index] = current[index].copy(
                x = freeX,
                y = freeY,
                vx = 0f,
                vy = 0f,
                isPocketed = false,
                scale = 1.0f,
                targetPocketX = null,
                targetPocketY = null
            )
            _pucks.value = current
        }
    }

    private fun returnQueenToCenter() {
        val current = _pucks.value.toMutableList()
        val index = current.indexOfFirst { it.type == PieceType.QUEEN }
        if (index != -1) {
            val targetRadius = current[index].radius
            val (freeX, freeY) = findEmptyCenterPosition(current, targetRadius)
            current[index] = current[index].copy(
                x = freeX,
                y = freeY,
                vx = 0f,
                vy = 0f,
                isPocketed = false,
                scale = 1.0f,
                targetPocketX = null,
                targetPocketY = null
            )
            _pucks.value = current
        }
    }

    private fun switchTurn() {
        _currentTurn.value = if (_currentTurn.value == 0) 1 else 0
        resetStrikerToBaseline()

        if (_currentTurn.value == 1 && _gameMode.value == GameMode.VS_BOT) {
            triggerBotTurn()
        }
    }

    private fun triggerBotTurn() {
        viewModelScope.launch {
            delay(1200) // Bot is thinking...

            // Identify a target puck
            val activeOpponentPucks = _pucks.value.filter {
                if (_ruleType.value == RuleType.FREESTYLE) {
                    !it.isPocketed && it.type != PieceType.STRIKER
                } else if (_ruleType.value == RuleType.DISC_POOL) {
                    !it.isPocketed && it.type == PieceType.BLACK
                } else {
                    !it.isPocketed && (it.type == PieceType.BLACK || it.type == PieceType.QUEEN)
                }
            }

            if (activeOpponentPucks.isNotEmpty()) {
                // Find a logical piece to hit (preferring queen or pieces that are easy to target)
                val target = activeOpponentPucks.random()

                // Striker position for bot is set at y = 200f baseline
                // Slide striker horizontally near the target's x to align the shot
                val targetX = target.x
                val botStrikerX = targetX.coerceIn(240f, 760f)
                updateStrikerBaselinePosition(botStrikerX)

                delay(800) // slider visual slide delay

                // Aim vector calculated from bot position towards the piece
                val dx = target.x - botStrikerX
                val dy = target.y - 200f // bot is at top line

                // Normalize direction vector
                val angle = atan2(dy, dx)

                // Adjust strength based on distance and standard difficulty level
                val distance = sqrt(dx*dx + dy*dy)
                val powerBase = when (currentDifficulty) {
                    BotDifficulty.EASY -> 7f
                    BotDifficulty.MEDIUM -> 11f
                    BotDifficulty.HARD -> 16f
                }

                // Add slight random errors under easy/medium
                val randomOffset = when (currentDifficulty) {
                    BotDifficulty.EASY -> (Math.random() - 0.5) * 0.4
                    BotDifficulty.MEDIUM -> (Math.random() - 0.5) * 0.2
                    BotDifficulty.HARD -> (Math.random() - 0.5) * 0.05
                }.toFloat()

                val finalAngle = angle + randomOffset
                val fx = cos(finalAngle) * powerBase
                val fy = sin(finalAngle) * powerBase

                triggerStrike(fx, fy)
            } else {
                // No target, just shoot forward
                triggerStrike(0f, 15f)
            }
        }
    }

    private fun declareWinner(allWhiteCleared: Boolean) {
        val p1Won = if (allWhiteCleared) _p1Score.value >= _p2Score.value else _p1Score.value > _p2Score.value
        val recordWins = p1Won
        _isSimulationRunning.value = false

        if (p1Won || _gameMode.value == GameMode.PRACTICE) {
            soundManager.playVictory()
        } else {
            soundManager.playFoul()
        }

        viewModelScope.launch {
            if (_gameMode.value == GameMode.PRACTICE) {
                val finalScore = _p1Score.value
                _winnerMessage.value = "Practice Ended! Pocketed all discs. Score: $finalScore"
                repository.updatePracticeHighScore(finalScore)
            } else {
                val text = if (p1Won) "Match Winner: P1 (Jack)! (+${matchStake * 2} Coins)" else "Match Winner: ${p2Name}!"
                _winnerMessage.value = text

                // update Room persistence
                val difficultyString = if (_gameMode.value == GameMode.VS_BOT) currentDifficulty.name else null
                val coinsGained = if (p1Won) matchStake * 2 else 0
                val queenSunkByP1 = _pucks.value.any { it.type == PieceType.QUEEN && it.isPocketed } && p1Won

                repository.recordMatch(
                    won = p1Won,
                    difficulty = difficultyString,
                    coinsGained = coinsGained,
                    pocketedQueen = queenSunkByP1
                )
            }
        }
    }

    // Custom updates
    fun updatePlayerConfig(name: String, avatarIdx: Int, skinIdx: Int) {
        viewModelScope.launch {
            val s = repository.getStatsDirect()
            repository.updateStats(s.copy(
                playerName = name,
                playerAvatarIndex = avatarIdx,
                strikerSkinIndex = skinIdx
            ))
        }
    }

    fun spendCoinsForSkin(cost: Int, index: Int) {
        viewModelScope.launch {
            val current = repository.getStatsDirect()
            if (current.coins >= cost) {
                repository.updateStats(current.copy(
                    coins = current.coins - cost,
                    strikerSkinIndex = index
                ))
            }
        }
    }

    fun buyCoinsOption(amount: Int) {
        viewModelScope.launch {
            repository.addCoins(amount)
        }
    }

    private fun triggerVibe(force: Float) {
        // Disabled to prevent E/AppOps attributionTag warnings in standard/cloud test environment.
    }
}
