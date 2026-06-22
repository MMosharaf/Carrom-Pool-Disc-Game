package com.example

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.GameStats
import com.example.game.*
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                CarromApp()
            }
        }
    }
}

// Arena themes supporting the different screenshot backgrounds
data class ArenaTheme(
    val name: String,
    val primaryColor: Color,
    val secondaryColor: Color,
    val woodRimColor: Color,
    val boardColor: Color,
    val glowColor: Color
)

val ARENA_THEMES = listOf(
    ArenaTheme("Bengal Crimson", Color(0xFF5E0B0B), Color(0xFF2B0000), Color(0xFF532E16), Color(0xFFE6C9A2), Color(0xFFFF4D4D)),
    ArenaTheme("Violet Sunset", Color(0xFF4A148C), Color(0xFF1F003C), Color(0xFF42210B), Color(0xFFEDDDC4), Color(0xFFE040FB)),
    ArenaTheme("Emerald Oasis", Color(0xFF004D40), Color(0xFF001F1A), Color(0xFF4E2C15), Color(0xFFE2D6BB), Color(0xFF1DE9B6)),
    ArenaTheme("Sapphire London", Color(0xFF0D47A1), Color(0xFF001233), Color(0xFF3B1E0A), Color(0xFFE8DCC4), Color(0xFF29B6F6))
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarromApp() {
    val viewModel: CarromViewModel = viewModel()
    val gameMode = viewModel.gameMode.collectAsState().value
    val stats = viewModel.statsFlow.collectAsState(initial = null).value

    var activeArenaIndex by remember { mutableStateOf(0) }
    val activeArena = ARENA_THEMES[activeArenaIndex]

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        val appBackground = if (gameMode == GameMode.MENU || gameMode == GameMode.STATS_CUSTOM) {
            Brush.verticalGradient(colors = listOf(Color(0xFF0F172A), Color(0xFF1E293B)))
        } else {
            Brush.verticalGradient(colors = listOf(activeArena.primaryColor, activeArena.secondaryColor))
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(appBackground)
        ) {
            val currentStats = stats ?: GameStats()
            when (gameMode) {
                GameMode.MENU -> {
                    MainMenuScreen(
                        stats = currentStats,
                        onPlayVSBot = { rule, diff, stake ->
                            viewModel.startNewGame(GameMode.VS_BOT, rule = rule, difficulty = diff, stake = stake)
                        },
                        onPlayPassAndPlay = { rule, p2Name, stake ->
                            viewModel.startNewGame(GameMode.PASS_PLAY, rule = rule, stake = stake, secondPlayerName = p2Name)
                        },
                        onPlayPractice = { rule ->
                            viewModel.startNewGame(GameMode.PRACTICE, rule = rule)
                        },
                        onNavigateToCustom = {
                            viewModel.selectGameMode(GameMode.STATS_CUSTOM)
                        },
                        activeArenaIdx = activeArenaIndex,
                        onSelectArena = { activeArenaIndex = it }
                    )
                }
                GameMode.STATS_CUSTOM -> {
                    StatsAndCustomizeScreen(
                        viewModel = viewModel,
                        stats = currentStats,
                        onBack = { viewModel.selectGameMode(GameMode.MENU) }
                    )
                }
                GameMode.PRACTICE, GameMode.PASS_PLAY, GameMode.VS_BOT -> {
                    GameScreen(
                        viewModel = viewModel,
                        stats = currentStats,
                        arena = activeArena,
                        onQuit = { viewModel.selectGameMode(GameMode.MENU) }
                    )
                }
            }
        }
    }
}

@Composable
fun MainMenuScreen(
    stats: GameStats,
    onPlayVSBot: (RuleType, BotDifficulty, Int) -> Unit,
    onPlayPassAndPlay: (RuleType, String, Int) -> Unit,
    onPlayPractice: (RuleType) -> Unit,
    onNavigateToCustom: () -> Unit,
    activeArenaIdx: Int,
    onSelectArena: (Int) -> Unit
) {
    val activeAvatar = AVATAR_OPTIONS.getOrElse(stats.playerAvatarIndex) { AVATAR_OPTIONS[0] }
    
    // Game selection configurations
    var showMatchSetupByRule by remember { mutableStateOf<RuleType?>(null) }
    var showPracticeModeMenu by remember { mutableStateOf(false) }
    
    // In-match setups
    var playVsBotSelected by remember { mutableStateOf(true) }
    var selectedStakes by remember { mutableStateOf(400) }
    var selectedDifficulty by remember { mutableStateOf(BotDifficulty.MEDIUM) }
    var p2InputName by remember { mutableStateOf("Kirsten") }
    var isConnected by remember { mutableStateOf(true) } // Green connect toggle inspired by video bar

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // 1. TOP STATS BAR & CONNECT BUTTON
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Profile Info
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onNavigateToCustom() }
                    .background(Color(0x33000000))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(android.graphics.Color.parseColor(activeAvatar.hexColor))),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = activeAvatar.labelLetter,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = stats.playerName,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "⭐ Lvl ${activeAvatar.level}",
                        color = Color(0xFFFFD700),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Pulsing Green Connect button inspired by video header
            Button(
                onClick = { isConnected = !isConnected },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isConnected) Color(0xFF34C759) else Color(0x66FFFFFF),
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isConnected) Color.White else Color.Red)
                    )
                    Text(
                        text = if (isConnected) "Connected" else "Connect",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Coins Wallet
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x55000000))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🪙 ${stats.coins}",
                    color = Color.White,
                    fontWeight = FontWeight.Black,
                    fontSize = 13.sp
                )
            }
        }

        // 2. BRANDING BANNER
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 10.dp)
        ) {
            Text(
                text = "CARROM POOL",
                fontSize = 32.sp,
                color = Color.White,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.5.sp,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Premium 2D Physics Disc Arena",
                fontSize = 12.sp,
                color = Color(0xCCFFFFFF),
                fontWeight = FontWeight.Light,
                textAlign = TextAlign.Center
            )
        }

        // 3. SELECTION CARDS INSPIRED BY VIDEO VERTICAL MENU STACK
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Play Disc Pool Card (Green Theme)
            CarromMenuStackedCard(
                title = "Play Disc Pool",
                subtitle = "Sunk all pucks first to win matches!",
                iconMarker = "🟢",
                gradientBg = Brush.horizontalGradient(colors = listOf(Color(0xFF003C1F), Color(0xFF008947))),
                onClick = { showMatchSetupByRule = RuleType.DISC_POOL }
            )

            // Play Carrom Card (Classic - Purple Theme)
            CarromMenuStackedCard(
                title = "Play Carrom",
                subtitle = "Pocket the Red Queen & cover to win classic game!",
                iconMarker = "🔮",
                gradientBg = Brush.horizontalGradient(colors = listOf(Color(0xFF32004D), Color(0xFF6B00A3))),
                onClick = { showMatchSetupByRule = RuleType.CARROM }
            )

            // Play Freestyle Card (Orange/Red Theme)
            CarromMenuStackedCard(
                title = "Play Freestyle",
                subtitle = "Point based mode: first P1/P2/CPU to 160 wins!",
                iconMarker = "🔥",
                gradientBg = Brush.horizontalGradient(colors = listOf(Color(0xFF421200), Color(0xFF9E2A00))),
                onClick = { showMatchSetupByRule = RuleType.FREESTYLE }
            )

            // Practice Mode Card (Sky/Target Blue Theme)
            CarromMenuStackedCard(
                title = "Practice Mode",
                subtitle = "Select from 4 practice modes to hone your trickshots!",
                iconMarker = "🎯",
                gradientBg = Brush.horizontalGradient(colors = listOf(Color(0xFF002E4E), Color(0xFF006CA1))),
                onClick = { showPracticeModeMenu = true }
            )
        }

        // 4. ARENA THEME SELECTOR BAR (Bottom UI Element)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "SELECT BOARD ARENA",
                color = Color(0xEFFFFFFF),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                ARENA_THEMES.forEachIndexed { idx, theme ->
                    val isCurrent = activeArenaIdx == idx
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .size(32.dp)
                            .clip(CircleShape)
                            .border(
                                2.dp,
                                if (isCurrent) Color.White else Color.Transparent,
                                CircleShape
                            )
                            .background(theme.primaryColor)
                            .clickable { onSelectArena(idx) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            TextButton(
                onClick = { onNavigateToCustom() }
            ) {
                Text(
                    text = "🛠️ CUSTOMIZE STRIKER SKINS & STATS",
                    color = Color(0xFFFF9500),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    // A. GAME RULES MATCH PLAY CONFIG OVERLAY DIALOG (For Disc Pool, Carrom, Freestyle)
    if (showMatchSetupByRule != null) {
        val rule = showMatchSetupByRule!!
        val ruleTitle = when (rule) {
            RuleType.DISC_POOL -> "Disc Pool Match"
            RuleType.CARROM -> "Classic Carrom Match"
            RuleType.FREESTYLE -> "Freestyle Match"
        }
        val cardAccentColor = when (rule) {
            RuleType.DISC_POOL -> Color(0xFF008947)
            RuleType.CARROM -> Color(0xFF6B00A3)
            RuleType.FREESTYLE -> Color(0xFF9E2A00)
        }

        AlertDialog(
            onDismissRequest = { showMatchSetupByRule = null },
            modifier = Modifier.border(2.dp, cardAccentColor, RoundedCornerShape(24.dp)),
            containerColor = Color(0xFF1E293B),
            titleContentColor = Color.White,
            textContentColor = Color.LightGray,
            title = {
                Text(
                    text = ruleTitle,
                    fontWeight = FontWeight.Black,
                    fontSize = 19.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // TABS FOR Bot vs local 2P
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0F172A))
                            .padding(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (playVsBotSelected) cardAccentColor else Color.Transparent)
                                .clickable { playVsBotSelected = true }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "🤖 VS BOT",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (!playVsBotSelected) cardAccentColor else Color.Transparent)
                                .clickable { playVsBotSelected = false }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "👥 PASS & PLAY",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    if (playVsBotSelected) {
                        // Difficulty selection
                        Column {
                            Text("Bot Difficulty:", color = Color.Gray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                BotDifficulty.values().forEach { diff ->
                                    val isSel = selectedDifficulty == diff
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isSel) cardAccentColor else Color(0xFF334155))
                                            .clickable { selectedDifficulty = diff }
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            diff.name,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Player 2 name input
                        Column {
                            Text("Opponent Name (Player 2):", color = Color.Gray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            OutlinedTextField(
                                value = p2InputName,
                                onValueChange = { p2InputName = it },
                                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 13.sp),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color(0xFF0F172A),
                                    unfocusedContainerColor = Color(0xFF0F172A),
                                    focusedIndicatorColor = cardAccentColor
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }
                    }

                    // Betted match chips Stakes configuration
                    Column {
                        Text("Match Entry Stakes:", color = Color.Gray, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(400, 1000, 5000, 20000).forEach { stake ->
                                val isSel = selectedStakes == stake
                                val hasCoins = stats.coins >= stake
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (isSel) cardAccentColor
                                            else if (hasCoins) Color(0xFF334155)
                                            else Color(0xFF1E293B)
                                        )
                                        .clickable(enabled = hasCoins) { selectedStakes = stake }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "🪙 $stake",
                                        color = if (hasCoins) Color.White else Color.DarkGray,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val finalRule = showMatchSetupByRule!!
                        showMatchSetupByRule = null
                        if (playVsBotSelected) {
                            onPlayVSBot(finalRule, selectedDifficulty, selectedStakes)
                        } else {
                            onPlayPassAndPlay(finalRule, p2InputName, selectedStakes)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = cardAccentColor),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("START MATCH", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showMatchSetupByRule = null }) {
                    Text("CANCEL", color = Color.Gray)
                }
            }
        )
    }

    // B. PRACTICE SPECIAL "SELECT MODE" popup (Visually matches 00:03 video screen popup!)
    if (showPracticeModeMenu) {
        AlertDialog(
            onDismissRequest = { showPracticeModeMenu = false },
            modifier = Modifier.border(2.dp, Color(0xFFFF9500), RoundedCornerShape(24.dp)),
            containerColor = Color(0xFF231200), // Rich dark orange board-themed popup back
            titleContentColor = Color.White,
            textContentColor = Color.LightGray,
            title = {
                Text(
                    text = "Select Mode",
                    fontWeight = FontWeight.Black,
                    fontSize = 20.sp,
                    color = Color(0xFFFF9500),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // 1. Disc Pool Practice
                    PracticeMenuRowButton(
                        label = "Disc Pool",
                        icon = "🟢",
                        onClick = {
                            showPracticeModeMenu = false
                            onPlayPractice(RuleType.DISC_POOL)
                        }
                    )

                    // 2. Freestyle Disc Pool
                    PracticeMenuRowButton(
                        label = "Freestyle Disc Pool",
                        icon = "🔥",
                        onClick = {
                            showPracticeModeMenu = false
                            onPlayPractice(RuleType.FREESTYLE) // Sinks anything pool
                        }
                    )

                    // 3. Carrom classic
                    PracticeMenuRowButton(
                        label = "Carrom",
                        icon = "🔮",
                        onClick = {
                            showPracticeModeMenu = false
                            onPlayPractice(RuleType.CARROM)
                        }
                    )

                    // 4. Freestyle Carrom
                    PracticeMenuRowButton(
                        label = "Freestyle Carrom",
                        icon = "🎯",
                        onClick = {
                            showPracticeModeMenu = false
                            onPlayPractice(RuleType.FREESTYLE)
                        }
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showPracticeModeMenu = false }) {
                    Text("CLOSE", color = Color(0xFFFF9500), fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

// PREMIUM BUTTON COMPONENT FOR PRACTICE SELECTION (00:03 MATCH!)
@Composable
fun PracticeMenuRowButton(
    label: String,
    icon: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF421C00)), // rich board orange brown
        border = BorderStroke(1.dp, Color(0xFFFFCC00))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(icon, fontSize = 20.sp)
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = label,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
            Text("▶", color = Color(0xFFFFCC00), fontSize = 12.sp)
        }
    }
}

// REUSABLE VERTICAL STACK CARD COMPONENT MATCHING THE VIDEO TILES
@Composable
fun CarromMenuStackedCard(
    title: String,
    subtitle: String,
    iconMarker: String,
    gradientBg: Brush,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(78.dp)
            .shadow(4.dp, RoundedCornerShape(16.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(gradientBg)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        fontSize = 17.sp,
                        letterSpacing = 0.5.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        color = Color(0xE6FFFFFF),
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.sp
                    )
                }

                // Stylized coin or target representation circle mimicking game layout
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color(0x2BFFFFFF)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = iconMarker,
                        fontSize = 20.sp
                    )
                }
            }
        }
    }
}

@Composable
fun StatsAndCustomizeScreen(
    viewModel: CarromViewModel,
    stats: GameStats,
    onBack: () -> Unit
) {
    var pName by remember { mutableStateOf(stats.playerName) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(
                "Customizations & Stats",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // CHIP BALANCE SHOP CARD
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0x33000000)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("My Chip stash", color = Color(0xCCFFFFFF), fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🪙 ${stats.coins}", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    }
                }

                Button(
                    onClick = { viewModel.buyCoinsOption(2000) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34C759))
                ) {
                    Text("+2000 chips (FREE)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // PROFILE CONFIG CARD
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0x1AFFFFFF)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Edit Profile Details", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = pName,
                    onValueChange = {
                        pName = it
                        viewModel.updatePlayerConfig(it, stats.playerAvatarIndex, stats.strikerSkinIndex)
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFFF9500),
                        unfocusedBorderColor = Color.White
                    ),
                    label = { Text("Player Name", color = Color(0xCCFFFFFF)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                // AVATAR OPTION SELECTOR
                Text("Select Profile Character", color = Color(0xB3FFFFFF), fontSize = 12.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AVATAR_OPTIONS.forEachIndexed { idx, av ->
                        val isSelected = stats.playerAvatarIndex == idx
                        Box(
                            modifier = Modifier
                                .size(45.dp)
                                .clip(CircleShape)
                                .background(Color(android.graphics.Color.parseColor(av.hexColor)))
                                .border(
                                    3.dp,
                                    if (isSelected) Color.White else Color.Transparent,
                                    CircleShape
                                )
                                .clickable {
                                    viewModel.updatePlayerConfig(stats.playerName, idx, stats.strikerSkinIndex)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(av.labelLetter, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // STRIKER SKINS UNLOCKS
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0x1AFFFFFF)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Striker Skins Club", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(modifier = Modifier.height(10.dp))

                STRIKER_SKINS.forEachIndexed { index, skin ->
                    val isEquipped = stats.strikerSkinIndex == index

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isEquipped) Color(0x33FFFFFF) else Color.Transparent)
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Mini canvas circle representation of striker skin
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(skin.primaryColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(skin.accentColor)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(skin.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                if (skin.cost > 0 && !isEquipped) {
                                    Text("Cost: ${skin.cost} chips", color = Color(0xFFFFD700), fontSize = 11.sp)
                                }
                            }
                        }

                        if (isEquipped) {
                            Text("Equipped ✔", color = Color(0xFF34C759), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Button(
                                onClick = {
                                    if (stats.coins >= skin.cost) {
                                        viewModel.spendCoinsForSkin(skin.cost, index)
                                    }
                                },
                                enabled = stats.coins >= skin.cost,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF9500)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                            ) {
                                Text(if (skin.cost == 0) "Equip" else "Unlock", fontSize = 11.sp, color = Color.Black)
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // PERSISTED GAME STATISTICS
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            colors = CardDefaults.cardColors(containerColor = Color(0x33000000)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Text(
                    "Statistical Records",
                    color = Color(0xFFFFCC00),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total Matches Played:", color = Color.White, fontSize = 13.sp)
                    Text("${stats.totalMatches}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.height(6.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total Matches Won:", color = Color.White, fontSize = 13.sp)
                    Text("${stats.totalWins}", color = Color(0xFF34C759), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.height(6.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Win Rate:", color = Color.White, fontSize = 13.sp)
                    val rate = if (stats.totalMatches == 0) 0 else (stats.totalWins * 100) / stats.totalMatches
                    Text("$rate%", color = Color(0xFF007AFF), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.height(6.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Practice Mode High Score:", color = Color.White, fontSize = 13.sp)
                    Text("${stats.practiceHighScore} pts", color = Color(0xFFFF9500), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.height(6.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("CPU Easy/Med/Hard Victories:", color = Color.White, fontSize = 13.sp)
                    Text("${stats.easyWins}/${stats.mediumWins}/${stats.hardWins}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.height(6.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Queen Sunk Milestone:", color = Color.White, fontSize = 13.sp)
                    Text("${stats.queensPocketed} Queens", color = Color(0xFFFF2D55), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun GameScreen(
    viewModel: CarromViewModel,
    stats: GameStats,
    arena: ArenaTheme,
    onQuit: () -> Unit
) {
    val pucks = viewModel.pucks.collectAsState().value
    val currentTurn = viewModel.currentTurn.collectAsState().value
    val p1Score = viewModel.p1Score.collectAsState().value
    val p2Score = viewModel.p2Score.collectAsState().value
    val p1Count = viewModel.p1PocketedCount.collectAsState().value
    val p2Count = viewModel.p2PocketedCount.collectAsState().value
    val mainGameMode = viewModel.gameMode.collectAsState().value

    val strikerX = viewModel.strikerX.collectAsState().value
    val strikerY = viewModel.strikerY.collectAsState().value
    val pullBackX = viewModel.pullBackX.collectAsState().value
    val pullBackY = viewModel.pullBackY.collectAsState().value
    val isAiming = viewModel.isAiming.collectAsState().value
    val isSimulationRunning = viewModel.isSimulationRunning.collectAsState().value

    val foulMessage = viewModel.foulMessage.collectAsState(initial = null).value
    val winnerMessage = viewModel.winnerMessage.collectAsState(initial = null).value



    val p1Avatar = AVATAR_OPTIONS.getOrElse(stats.playerAvatarIndex) { AVATAR_OPTIONS[0] }
    val p2Avatar = AVATAR_OPTIONS[1] // Kirsten index

    // Dialogue Chat Bubble overlay states
    var p1ChatText by remember { mutableStateOf<String?>(null) }
    var p2ChatText by remember { mutableStateOf<String?>(null) }
    var showChatDialog by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()

    // Triggering random CPU chat bubbles in CPU mode to match real online feel!
    LaunchedEffect(currentTurn) {
        if (currentTurn == 1 && mainGameMode == GameMode.VS_BOT) {
            delay(1000)
            if (p2ChatText == null && Math.random() < 0.3) {
                val cpuPhrases = listOf("খেলা হবে! 🔥", "দারুণ শট! 🎯", "দারুণ খেলছিস!", "Oops! 😅", "Haha, nice trial! 👍")
                p2ChatText = cpuPhrases.random()
                delay(2800)
                p2ChatText = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // --- 1. PLAYER VS HEADER --- (Matches exactly the golden top panel layout in reference picture)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Player 1 (Jack)
            Box(contentAlignment = Alignment.TopStart) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(30.dp))
                        .background(if (currentTurn == 0) Color(0x66FFCC00) else Color(0x2B000000))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    // Profile frame with glowing borders
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(android.graphics.Color.parseColor(p1Avatar.hexColor)))
                            .border(2.dp, if (currentTurn == 0) Color(0xFFFFCC00) else Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(p1Avatar.labelLetter, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Column {
                        Text(
                            text = stats.playerName,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("⭐ lvl ${p1Avatar.level}", color = Color(0xFFFFD700), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Chat bubble overlay P1
                if (p1ChatText != null) {
                    Box(
                        modifier = Modifier
                            .offset(y = 48.dp, x = 12.dp)
                            .shadow(8.dp, RoundedCornerShape(8.dp))
                            .background(Color.White, RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        Text(p1ChatText!!, color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // MIDDLE BETTING GOLD COINS STAKES INFO
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = if (mainGameMode == GameMode.PRACTICE) "Practice" else "🪙 ${viewModel.matchStake}",
                    color = Color.White,
                    fontWeight = FontWeight.Black,
                    fontSize = 18.sp
                )
            }

            // Player 2 / Bot (Kirsten / CPU)
            Box(contentAlignment = Alignment.TopEnd) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(30.dp))
                        .background(if (currentTurn == 1) Color(0x66FFCC00) else Color(0x2B000000))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = viewModel.p2Name,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("⭐ lvl ${p2Avatar.level}", color = Color(0xFFFFD700), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (mainGameMode == GameMode.VS_BOT) Color(0xFF607D8B) else Color(android.graphics.Color.parseColor(p2Avatar.hexColor)))
                            .border(2.dp, if (currentTurn == 1) Color(0xFFFFCC00) else Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (mainGameMode == GameMode.VS_BOT) "🤖" else p2Avatar.labelLetter,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    }
                }

                // Chat bubble overlay P2
                if (p2ChatText != null) {
                    Box(
                        modifier = Modifier
                            .offset(y = 48.dp, x = (-12).dp)
                            .shadow(8.dp, RoundedCornerShape(8.dp))
                            .background(Color.White, RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        Text(p2ChatText!!, color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // TURN SCORES ROW
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Pocketed", color = Color(0xB3FFFFFF), fontSize = 9.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color.White))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("$p1Count / 9", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Text("Score: $p1Score", color = Color(0xFFFFD700), fontWeight = FontWeight.Black, fontSize = 11.sp)
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFFFF9500))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (currentTurn == 0) "YOUR TURN" else "${viewModel.p2Name.uppercase()}'S TURN",
                    color = Color.Black,
                    fontWeight = FontWeight.Black,
                    fontSize = 10.sp
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Pocketed", color = Color(0xB3FFFFFF), fontSize = 9.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White, CircleShape))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("$p2Count / 9", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Text("Score: $p2Score", color = Color(0xFFFFD700), fontWeight = FontWeight.Black, fontSize = 11.sp)
            }
        }

        // FOUL / WARNING NOTICES OVERLAYS
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp),
            contentAlignment = Alignment.Center
        ) {
            if (foulMessage != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xE6FF3B30))
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Text(foulMessage!!, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // --- 1.5. TOP PLAYER STRIKER POSITIONING SLIDER (SHOWS ONLY WHEN ACTIVE PLAYER IS TOP PLAYER) ---
        if (mainGameMode == GameMode.PASS_PLAY && currentTurn == 1) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "TOP PLAYER: SLIDE TO POSITION STRIKER",
                    fontSize = 9.sp,
                    color = Color(0xFFFF9500),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(2.dp))

                val topStrikerSkin = STRIKER_SKINS.getOrElse(1) { STRIKER_SKINS[0] }
                CarromStrikerSlider(
                    value = strikerX,
                    onValueChange = { viewModel.updateStrikerBaselinePosition(it) },
                    valueRange = 220f..780f,
                    enabled = !isSimulationRunning && !isAiming,
                    equippedSkin = topStrikerSkin
                )
            }
        }

        // --- 2. THE REAL INTERACTIVE CARROM BOARD VIEW --- (Custom layout drawing with physics guides)
        var boardWidth by remember { mutableStateOf(1000f) }
        var boardHeight by remember { mutableStateOf(1000f) }
        val equippedStrikerSkin = STRIKER_SKINS.getOrElse(stats.strikerSkinIndex) { STRIKER_SKINS[0] }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(16.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .background(arena.boardColor)
                .border(8.dp, arena.woodRimColor, RoundedCornerShape(12.dp))
                .onSizeChanged { size ->
                    boardWidth = size.width.toFloat()
                    boardHeight = size.height.toFloat()
                }
        ) {
            var startTouch by remember { mutableStateOf<Offset?>(null) }
            var activeDrag by remember { mutableStateOf<Offset?>(null) }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isSimulationRunning, currentTurn, mainGameMode) {
                        if (isSimulationRunning) return@pointerInput
                        // Reject drag if it is the Computer/AI's turn
                        if (mainGameMode == GameMode.VS_BOT && currentTurn == 1) return@pointerInput

                        detectDragGestures(
                            onDragStart = { pos: Offset ->
                                val vx = pos.x / boardWidth * 1000f
                                val vy = pos.y / boardHeight * 1000f

                                val dx = vx - strikerX
                                val dy = vy - strikerY
                                // Player must touch inside a logical circular radius around striker
                                if (sqrt(dx * dx + dy * dy) < 70f) {
                                    startTouch = pos
                                    activeDrag = pos
                                    viewModel.startAiming()
                                }
                            },
                            onDrag = { change: PointerInputChange, amt: Offset ->
                                change.consume()
                                val start = startTouch ?: return@detectDragGestures
                                activeDrag = (activeDrag ?: start) + amt
                                val current = activeDrag ?: start

                                val pDx = (current.x - start.x) / boardWidth * 1000f
                                val pDy = (current.y - start.y) / boardHeight * 1000f
                                viewModel.updateAimVector(pDx, pDy)
                            },
                            onDragEnd = {
                                startTouch = null
                                activeDrag = null
                                viewModel.releaseAndFire()
                            },
                            onDragCancel = {
                                startTouch = null
                                activeDrag = null
                                viewModel.releaseAndFire()
                            }
                        )
                    }
            ) {
                val scaleX = size.width / 1000f
                val scaleY = size.height / 1000f

                fun vToP(vx: Float, vy: Float): Offset = Offset(vx * scaleX, vy * scaleY)

                val lineInSienna = Color(0x4D3E2723)

                // 2A. Board Background designs (Circles, tracks, diagonal lines matching screenshots)
                // Diagonal guidelines from corner pocket holes inside
                drawLine(lineInSienna, vToP(70f, 70f), vToP(300f, 300f), strokeWidth = 2f)
                drawLine(lineInSienna, vToP(930f, 70f), vToP(700f, 300f), strokeWidth = 2f)
                drawLine(lineInSienna, vToP(70f, 930f), vToP(300f, 700f), strokeWidth = 2f)
                drawLine(lineInSienna, vToP(930f, 930f), vToP(700f, 700f), strokeWidth = 2f)

                // Striker baselines with red target rings
                val rRing = 14f * scaleX
                listOf(200f, 800f).forEach { yBaseline ->
                    drawLine(lineInSienna, vToP(220f, yBaseline), vToP(780f, yBaseline), strokeWidth = 3f)
                    drawLine(lineInSienna, vToP(220f, yBaseline + 14f), vToP(780f, yBaseline + 14f), strokeWidth = 1f)
                    drawLine(lineInSienna, vToP(220f, yBaseline - 14f), vToP(780f, yBaseline - 14f), strokeWidth = 1f)

                    // Baseline end-circles with concentric styles
                    listOf(220f, 780f).forEach { x ->
                        drawCircle(Color(0x33FF3B30), radius = rRing * 1.5f, center = vToP(x, yBaseline))
                        drawCircle(Color(0xFFFF3B30), radius = rRing * 0.6f, center = vToP(x, yBaseline))
                    }
                }

                // Center concentric rings
                drawCircle(lineInSienna, radius = 135f * scaleX, center = vToP(500f, 500f), style = Stroke(width = 3f))
                drawCircle(lineInSienna, radius = 42f * scaleX, center = vToP(500f, 500f), style = Stroke(width = 2f))

                // Center floral aesthetic mandala lines drawing loops
                for (p in 0 until 8) {
                    val ang = (p * Math.PI / 4).toFloat()
                    val cx = 500f + 60f * cos(ang)
                    val cy = 500f + 60f * sin(ang)
                    drawCircle(lineInSienna, radius = 32f * scaleX, center = vToP(cx, cy), style = Stroke(width = 1f))
                }

                // 2B. Aiming guidelines during active dragging
                if (isAiming) {
                    val fireDirectionX = -pullBackX
                    val fireDirectionY = -pullBackY
                    val dragPowerSq = fireDirectionX * fireDirectionX + fireDirectionY * fireDirectionY
                    val dragPower = sqrt(dragPowerSq)

                    // Draw beautiful golden glowing halo around striker origin during aiming state
                    drawCircle(
                        color = Color(0x33FF9500),
                        radius = 45f * scaleX,
                        center = vToP(strikerX, strikerY)
                    )

                    if (dragPower > 5f) {
                        // Normalize fire direction
                        val dx = fireDirectionX / dragPower
                        val dy = fireDirectionY / dragPower

                        // Draw launching direction dashed pointer with high-precision dotted laser
                        var guideSegment = 1f
                        val maxSegments = 26f
                        while (guideSegment < maxSegments) {
                            val dotDist = 32f * guideSegment
                            val gx = strikerX + dx * dotDist
                            val gy = strikerY + dy * dotDist
                            if (gx in 70f..930f && gy in 70f..930f) {
                                val radiusDot = if (guideSegment % 2 == 0f) 5.5f else 3.5f
                                val alphaDot = (1f - (guideSegment / maxSegments)).coerceIn(0.2f, 0.9f)
                                drawCircle(
                                    Color.White.copy(alpha = alphaDot),
                                    radius = radiusDot * scaleX,
                                    center = vToP(gx, gy)
                                )
                            }
                            guideSegment++
                        }

                        // Draw pullback elastic tension string with premium dual-color gradient
                        drawLine(
                            brush = Brush.linearGradient(
                                colors = listOf(Color(0xFFFF3B30), Color(0xFFFFCC00))
                            ),
                            start = vToP(strikerX, strikerY),
                            end = vToP(strikerX + pullBackX, strikerY + pullBackY),
                            strokeWidth = 6.5f * scaleX
                        )
                    }
                }

                // 2C. Draw corner pockets with black core & gold outer rims
                viewModel.pockets.forEach { pocket ->
                    // gold pocket outer ring
                    drawCircle(
                        color = Color(0xFFFFCC00),
                        radius = pocket.radius * scaleX,
                        center = vToP(pocket.cx, pocket.cy),
                        style = Stroke(width = 4f)
                    )
                    // metallic black inner pocket void
                    drawCircle(
                        color = Color(0xFF151515),
                        radius = (pocket.radius - 2f) * scaleX,
                        center = vToP(pocket.cx, pocket.cy)
                    )
                    // pocket deep hole shade
                    drawCircle(
                        color = Color.Black,
                        radius = (pocket.radius - 12f) * scaleX,
                        center = vToP(pocket.cx, pocket.cy)
                    )
                }

                // 2D. Draw all active games coins/pucks
                pucks.forEach { puck ->
                    if (puck.scale > 0f) {
                        val pSize = puck.radius * scaleX * puck.scale
                        val pCenter = vToP(puck.x, puck.y)

                        // 3D Drop Shadow
                        drawCircle(
                            color = Color(0x66000000),
                            radius = pSize * 1.05f,
                            center = Offset(pCenter.x + pSize * 0.08f, pCenter.y + pSize * 0.08f)
                        )

                        when (puck.type) {
                            PieceType.WHITE -> {
                                // 3D warm ivory / beige concentric piece
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(Color(0xFFFFFFFF), Color(0xFFEADBBE), Color(0xFFB5A17A)),
                                        center = Offset(pCenter.x - pSize * 0.2f, pCenter.y - pSize * 0.2f),
                                        radius = pSize
                                    ),
                                    radius = pSize,
                                    center = pCenter
                                )
                                // Concentric bronze rings
                                drawCircle(Color(0x998E7E4D), radius = pSize * 0.75f, center = pCenter, style = Stroke(width = pSize * 0.05f))
                                drawCircle(Color(0x998E7E4D), radius = pSize * 0.52f, center = pCenter, style = Stroke(width = pSize * 0.04f))
                                // Central wooden button
                                drawCircle(Color(0xFF8E7E4D), radius = pSize * 0.33f, center = pCenter)
                                drawCircle(Color(0xE6FFFFFF), radius = pSize * 0.12f, center = pCenter)
                            }
                            PieceType.BLACK -> {
                                // 3D black obsidian / graphite metallic piece
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(Color(0xFF7A7A7A), Color(0xFF2C2C2C), Color(0xFF121212)),
                                        center = Offset(pCenter.x - pSize * 0.2f, pCenter.y - pSize * 0.2f),
                                        radius = pSize
                                    ),
                                    radius = pSize,
                                    center = pCenter
                                )
                                // Concentric silver/gray grooves
                                drawCircle(Color(0xAA444444), radius = pSize * 0.75f, center = pCenter, style = Stroke(width = pSize * 0.05f))
                                drawCircle(Color(0xAA444444), radius = pSize * 0.52f, center = pCenter, style = Stroke(width = pSize * 0.04f))
                                // Central glass button
                                drawCircle(Color(0xFF0D0D0D), radius = pSize * 0.33f, center = pCenter)
                                drawCircle(Color(0x4DFFFFFF), radius = pSize * 0.12f, center = pCenter)
                            }
                            PieceType.QUEEN -> {
                                // 3D spectacular ruby crimson Queen piece
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(Color(0xFFFF5252), Color(0xFFD50000), Color(0xFF6E0202)),
                                        center = Offset(pCenter.x - pSize * 0.2f, pCenter.y - pSize * 0.2f),
                                        radius = pSize
                                    ),
                                    radius = pSize,
                                    center = pCenter
                                )
                                // Concentric luxury golden rings
                                drawCircle(Color(0xFFFFD700), radius = pSize * 0.75f, center = pCenter, style = Stroke(width = pSize * 0.06f))
                                drawCircle(Color(0xFFFFD700), radius = pSize * 0.52f, center = pCenter, style = Stroke(width = pSize * 0.04f))
                                // Central golden crown button
                                drawCircle(Color(0xFFFFCC00), radius = pSize * 0.33f, center = pCenter)
                                drawCircle(Color(0xFFD50000), radius = pSize * 0.12f, center = pCenter)
                            }
                            PieceType.STRIKER -> {
                                // 3D glowing metallic customization Striker piece
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            equippedStrikerSkin.accentColor,
                                            equippedStrikerSkin.primaryColor,
                                            equippedStrikerSkin.primaryColor.copy(alpha = 0.8f)
                                        ),
                                        center = Offset(pCenter.x - pSize * 0.2f, pCenter.y - pSize * 0.2f),
                                        radius = pSize
                                    ),
                                    radius = pSize,
                                    center = pCenter
                                )
                                // Outer chrome rings
                                drawCircle(Color.White.copy(alpha = 0.4f), radius = pSize * 0.85f, center = pCenter, style = Stroke(width = pSize * 0.06f))
                                drawCircle(equippedStrikerSkin.accentColor.copy(alpha = 0.6f), radius = pSize * 0.7f, center = pCenter, style = Stroke(width = pSize * 0.05f))
                                // Custom emblem / core
                                drawCircle(equippedStrikerSkin.accentColor, radius = pSize * 0.42f, center = pCenter)
                                drawCircle(equippedStrikerSkin.primaryColor, radius = pSize * 0.33f, center = pCenter)
                                // Draw an elegant star vector emblem inside the striker
                                val starPoints = 5
                                val innerRad = pSize * 0.11f
                                val outerRad = pSize * 0.26f
                                val path = Path()
                                for (i in 0 until 2 * starPoints) {
                                    val r = if (i % 2 == 0) outerRad else innerRad
                                    val angle = (i * Math.PI / starPoints - Math.PI / 2).toFloat()
                                    val px = pCenter.x + r * cos(angle)
                                    val py = pCenter.y + r * sin(angle)
                                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                                }
                                path.close()
                                drawPath(path, color = equippedStrikerSkin.accentColor)
                            }
                        }

                        // 3D Glass Specular Reflection Highlight (crescent flare in upper-left quadrant)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.1f), Color.Transparent),
                                center = Offset(pCenter.x - pSize * 0.35f, pCenter.y - pSize * 0.35f),
                                radius = pSize * 0.35f
                            ),
                            radius = pSize * 0.35f,
                            center = Offset(pCenter.x - pSize * 0.35f, pCenter.y - pSize * 0.35f)
                        )

                        // 3D Outer rim highlighting (bottom-right reflection)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.15f),
                            radius = pSize * 0.92f,
                            center = pCenter,
                            style = Stroke(width = pSize * 0.07f)
                        )
                    }
                }
            }
        }

        // --- 3. DYNAMIC CONTROL PANEL --- (Matches the reference picture bottom slider interface)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Horizontal sliding positioner baseline bar
            if (mainGameMode == GameMode.PASS_PLAY && currentTurn == 1) {
                // Completely hide the bottom slider during the top player's active turn
                Spacer(modifier = Modifier.height(12.dp))
            } else if (mainGameMode == GameMode.VS_BOT && currentTurn == 1) {
                // Show thinking status when CPU is active
                Text(
                    text = "🤖 CPU IS THINKING & AIMING...",
                    fontSize = 11.sp,
                    color = Color(0xFF00E676),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                // Player 1's turn (currentTurn == 0) or PRACTICE mode
                val bottomLabel = if (mainGameMode == GameMode.PRACTICE) {
                    "PRACTICE BASELINE: SLIDE TO POSITION STRIKER"
                } else {
                    "BOTTOM PLAYER (YOU): SLIDE TO POSITION STRIKER"
                }
                Text(
                    text = bottomLabel,
                    fontSize = 10.sp,
                    color = Color(0xFFFF9500),
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.height(4.dp))

                CarromStrikerSlider(
                    value = strikerX,
                    onValueChange = { viewModel.updateStrikerBaselinePosition(it) },
                    valueRange = 220f..780f,
                    enabled = !isSimulationRunning && !isAiming,
                    equippedSkin = equippedStrikerSkin
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // BOTTOM GAME NAVIGATION BUTTONS
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Chat bubbles trigger button
                IconButton(
                    onClick = { showChatDialog = true },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0x33FFFFFF))
                ) {
                    Text("💬", fontSize = 20.sp)
                }

                // Return / Restart buttons
                TextButton(
                    onClick = {
                        if (mainGameMode == GameMode.PRACTICE) {
                            viewModel.startNewGame(GameMode.PRACTICE)
                        } else {
                            viewModel.selectGameMode(GameMode.MENU)
                        }
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0x33FFFFFF))
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (mainGameMode == GameMode.PRACTICE) "RESET" else "MENU",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                // Quit button
                IconButton(
                    onClick = onQuit,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0x1AFF3B30))
                ) {
                    Text("🚪", fontSize = 20.sp)
                }
            }
        }
    }

    // CHAT PHRASES OVERLAYS INPUT SELECTOR
    if (showChatDialog) {
        val phrases = listOf(
            "দারুণ শট! 🎯",
            "খেলা হবে! 🔥",
            "দারুণ খেলছিস!",
            "অভিনন্দন! 👏",
            "Oops! 😅",
            "গেম ওভার ভাই!",
            "Good game! 🤝",
            "Best of luck! 👍",
            "Nice try! 😉"
        )
        AlertDialog(
            onDismissRequest = { showChatDialog = false },
            title = { Text("পাঠান চ্যাট মেসেজ (Send Chat)") },
            text = {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(200.dp)
                ) {
                    itemsIndexed(phrases) { _, phrase ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xF0EEEEEE))
                                .clickable {
                                    p1ChatText = phrase
                                    showChatDialog = false
                                    coroutineScope.launch {
                                        delay(3000)
                                        p1ChatText = null
                                    }
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(phrase, color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showChatDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    // WINNER ANNOUNCEMENT NOTIFIER OVERLAYS
    if (winnerMessage != null) {
        AlertDialog(
            onDismissRequest = { viewModel.selectGameMode(GameMode.MENU) },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("👑 MATCH ENDED!", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
            },
            text = {
                Text(
                    text = winnerMessage!!,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.selectGameMode(GameMode.MENU) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF9500))
                ) {
                    Text("Return to Menu", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
fun CarromStrikerSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 220f..780f,
    enabled: Boolean,
    equippedSkin: StrikerSkin
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp)
            .height(50.dp)
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        // Wooden backpanel styled as a polished visual capsule
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(25.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF5A3825), Color(0xFF381F10))
                    )
                )
                .border(2.5.dp, Color(0xFF8C5E3F), RoundedCornerShape(25.dp))
        ) {
            // Shiny metallic highlights along center
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .height(6.dp)
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0x33FFFFFF))
            )
        }

        // Slide drag handler
        val density = androidx.compose.ui.platform.LocalDensity.current
        val paddingOffset = with(density) { 20.dp.toPx() }
        val rangeWidth = widthPx - 2 * paddingOffset

        // Normalized thumb calculation
        val rangeMin = valueRange.start
        val rangeMax = valueRange.endInclusive
        val currentFraction = ((value - rangeMin) / (rangeMax - rangeMin)).coerceIn(0f, 1f)
        val handleTranslation = paddingOffset + (currentFraction * rangeWidth)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val currentX = change.position.x
                        val relativeFraction = ((currentX - paddingOffset) / rangeWidth).coerceIn(0f, 1f)
                        val newValue = rangeMin + relativeFraction * (rangeMax - rangeMin)
                        onValueChange(newValue)
                    }
                }
        ) {
            // Draw custom thumb handle resembling the striker!
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .offset(
                        x = with(density) { (handleTranslation - paddingOffset).toDp() },
                        y = 4.dp
                    )
                    .clip(CircleShape)
                    .shadow(6.dp, CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(equippedSkin.accentColor, equippedSkin.primaryColor, equippedSkin.primaryColor.copy(alpha = 0.8f))
                        )
                    )
                    .border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                // Outer chrome rings
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                ) {
                    // Star design
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        modifier = Modifier
                            .size(16.dp)
                            .align(Alignment.Center),
                        tint = equippedSkin.accentColor
                    )
                }
            }
        }
    }
}
