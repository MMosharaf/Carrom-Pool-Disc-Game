package com.example.game

import androidx.compose.ui.graphics.Color

enum class PieceType {
    WHITE,
    BLACK,
    QUEEN,
    STRIKER
}

data class Puck(
    val id: Int,
    val type: PieceType,
    var x: Float,
    var y: Float,
    var vx: Float = 0f,
    var vy: Float = 0f,
    val radius: Float,
    val mass: Float = 1.0f,
    var isPocketed: Boolean = false,
    var scale: Float = 1.0f, // Scale animation when falling into a pocket
    var targetPocketX: Float? = null,
    var targetPocketY: Float? = null
) {
    val speedSq: Float
        get() = vx * vx + vy * vy

    val speed: Float
        get() = kotlin.math.sqrt(speedSq)
}

data class Pocket(
    val cx: Float,
    val cy: Float,
    val radius: Float = 48f
)

enum class GameMode {
    MENU,
    PRACTICE,
    PASS_PLAY,
    VS_BOT,
    STATS_CUSTOM
}

enum class RuleType {
    DISC_POOL,
    CARROM,
    FREESTYLE
}

enum class BotDifficulty {
    EASY,
    MEDIUM,
    HARD
}

data class Avatar(
    val name: String,
    val hexColor: String,
    val labelLetter: String,
    val level: Int
)

val AVATAR_OPTIONS = listOf(
    Avatar("Jack", "#FF3B30", "J", 26),
    Avatar("Kirsten", "#FF9500", "K", 23),
    Avatar("John", "#AF52DE", "HN", 17),
    Avatar("Isabella", "#34C759", "I", 33),
    Avatar("Tom", "#5AC8FA", "T", 14),
    Avatar("Ann", "#FF2D55", "A", 28)
)

data class StrikerSkin(
    val name: String,
    val primaryColor: Color,
    val accentColor: Color,
    val cost: Int
)

val STRIKER_SKINS = listOf(
    StrikerSkin("Classic Star", Color(0xFF007AFF), Color(0xFFFFCC00), 0),
    StrikerSkin("Crimson Sun", Color(0xFFFF3B30), Color(0xFFFFCC00), 200),
    StrikerSkin("Neon Storm", Color(0xFF34C759), Color(0xFF007AFF), 500),
    StrikerSkin("Golden Emperor", Color(0xFFFFCC00), Color(0xFFFF9500), 1000)
)
