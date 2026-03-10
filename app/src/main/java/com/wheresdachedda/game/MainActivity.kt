package com.wheresdachedda.game

import android.app.Activity
import android.content.pm.ActivityInfo
import android.media.MediaPlayer
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import android.graphics.BitmapFactory
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.games.PlayGames
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.random.Random

enum class GameState {
    TITLE,
    PLAYING,
    GAME_OVER
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CupGame() }
    }
}

@Composable
fun TitleScreen(onStartClick: () -> Unit, onShowLeaderboardClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(painter = painterResource(id = R.drawable.title), contentDescription = "Game Title")
        Spacer(modifier = Modifier.height(32.dp))
        Button(onClick = onStartClick) {
            Text("Start Game")
        }
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onShowLeaderboardClick) {
            Text("Show Leaderboard")
        }
    }
}

@Composable
fun GameOverScreen(bestLevel: Int, onNewGameClick: () -> Unit, onShowLeaderboardClick: () -> Unit) {
    val activity = LocalContext.current as Activity
    var scoreSubmitted by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Best Level: $bestLevel", style = MaterialTheme.typography.headlineLarge)
        Spacer(modifier = Modifier.height(32.dp))
        Button(onClick = onNewGameClick) {
            Text("New Game")
        }
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onShowLeaderboardClick) {
            Text("Show Leaderboard")
        }
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = {
                val gamesSignInClient = PlayGames.getGamesSignInClient(activity)

                val submitAndShow = {
                    PlayGames.getLeaderboardsClient(activity)
                        .submitScore("CgkIkeC5jMEFEAIQAQ", bestLevel.toLong())
                    scoreSubmitted = true
                    onShowLeaderboardClick()
                }

                gamesSignInClient.isAuthenticated.addOnCompleteListener { isAuthenticatedTask ->
                    val isSignedIn = isAuthenticatedTask.isSuccessful && isAuthenticatedTask.result.isAuthenticated
                    if (isSignedIn) {
                        submitAndShow()
                    } else {
                        gamesSignInClient.signIn().addOnCompleteListener { signInTask ->
                            if (signInTask.isSuccessful) {
                                submitAndShow()
                            } else {
                                // Handle sign-in failure if needed
                            }
                        }
                    }
                }
            },
            enabled = !scoreSubmitted
        ) {
            Text(if (scoreSubmitted) "Score Submitted" else "Submit Score")
        }
    }
}

@Composable
fun CupGame() {
    var gameState by remember { mutableStateOf(GameState.TITLE) }
    var bestLevel by remember { mutableStateOf(1) }
    val activity = LocalContext.current as Activity
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    }
    val TAG = "Leaderboard"

    val showLeaderboard: () -> Unit = {
        val gamesSignInClient = PlayGames.getGamesSignInClient(activity)
        gamesSignInClient.isAuthenticated.addOnCompleteListener { isAuthenticatedTask ->
            val isSignedIn = isAuthenticatedTask.isSuccessful && isAuthenticatedTask.result.isAuthenticated
            if (isSignedIn) {
                PlayGames.getLeaderboardsClient(activity)
                    .getLeaderboardIntent("CgkIkeC5jMEFEAIQAQ")
                    .addOnCompleteListener { task ->
                        if (task.isSuccessful) {
                            task.result?.let { intent ->
                                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                launcher.launch(intent)
                            }
                        } else {
                            Log.e(TAG, "Failed to get leaderboard intent.", task.exception ?: Exception("Unknown error on get leaderboard intent"))
                        }
                    }
            } else {
                gamesSignInClient.signIn().addOnCompleteListener { signInTask ->
                    if (signInTask.isSuccessful) {
                        PlayGames.getLeaderboardsClient(activity)
                            .getLeaderboardIntent("CgkIkeC5jMEFEAIQAQ")
                            .addOnCompleteListener { task ->
                                if (task.isSuccessful) {
                                    task.result?.let { intent ->
                                        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                        launcher.launch(intent)
                                    }
                                } else {
                                    Log.e(TAG, "Failed to get leaderboard intent after sign-in.", task.exception ?: Exception("Unknown error on get leaderboard intent"))
                                }
                            }
                    } else {
                        Log.e(TAG, "Sign-in failed.", signInTask.exception ?: Exception("Unknown error on sign-in"))
                    }
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f)) {
            when (gameState) {
                GameState.TITLE -> TitleScreen(
                    onStartClick = { gameState = GameState.PLAYING },
                    onShowLeaderboardClick = showLeaderboard
                )
                GameState.PLAYING -> GameScreen(onGameOver = { finalLevel ->
                    if (finalLevel > bestLevel) {
                        bestLevel = finalLevel
                    }
                    gameState = GameState.GAME_OVER
                })
                GameState.GAME_OVER -> GameOverScreen(
                    bestLevel = bestLevel,
                    onNewGameClick = {
                        gameState = GameState.PLAYING
                    },
                    onShowLeaderboardClick = showLeaderboard
                )
            }
        }

        if (gameState == GameState.PLAYING) {
            AdvertView()
        }
    }
}

@Composable
fun GameScreen(onGameOver: (Int) -> Unit) {
    // Scratch variables (mirrored)
    var level by remember { mutableStateOf(1) }
    var speed by remember { mutableStateOf(0.5f) }      // larger = faster shuffles
    var canClick by remember { mutableStateOf(false) }
    var roundWon by remember { mutableStateOf(false) }
    var whereIsTheLady by remember { mutableStateOf(0) } // 0..2 index
    val scope = rememberCoroutineScope()
    var isRevealing by remember { mutableStateOf(false) }
    var numberOfSwaps by remember { mutableStateOf(3) }

    // Cup and ball images
    val context = LocalContext.current
    val cupImg = remember(R.drawable.cup) {
        BitmapFactory.decodeResource(context.resources, R.drawable.cup).asImageBitmap()
    }
    // Make sure you have a drawable resource named 'cup_open'
    val cupOpenImg = remember(R.drawable.cup_open) {
        BitmapFactory.decodeResource(context.resources, R.drawable.cup_open).asImageBitmap()
    }

    // X positions for 3 cups (animated)
    val cupX = remember { listOf(Animatable(0f), Animatable(0f), Animatable(0f)) }
    val baseY = 550f

    // Layout constants
    var canvasWidth by remember { mutableStateOf(0f) }
    val spacing = 620f
    val startX = (canvasWidth - spacing * 2) / 2

    // Initialize positions
    LaunchedEffect(startX) {
        if (startX <= 0) return@LaunchedEffect

        for (i in 0..2) {
            cupX[i].snapTo(startX + i * spacing)
        }
        // Ball starts under a known cup (e.g., middle)
        whereIsTheLady = 1
        // Intro pause
        canClick = false
        delay(800)

        // Reveal the chedda
        isRevealing = true
        MediaPlayer.create(context, R.raw.psst).apply {
            start()
            setOnCompletionListener { mp -> mp.release() }
        }
        delay(1000)
        isRevealing = false

        shuffleLoop(
            cupX = cupX,
            startX = startX,
            spacing = spacing,
            speed = { speed },
            swaps = numberOfSwaps,
            onDone = { canClick = true }
        )
    }

    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            // HUD
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Level: $level")
                Text(if (roundWon) "✅" else "❓")
            }

            // Playfield
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { canvasWidth = it.width.toFloat() }
                    .pointerInput(canClick) {
                        if (!canClick) return@pointerInput


                        // We are now in a suspendable PointerInputScope.
                        // This scope is also a CoroutineScope.
                        awaitPointerEventScope {
                            while (true) { // Loop forever to listen for new taps
                                // Wait for a press event.
                                val down = awaitFirstDown()

                                // After a press, call handleTap which will suspend until the release.
                                handleTap(down, cupX) { guess ->
                                    // The onGuess lambda is called upon release.
                                    // Launch the game logic.
                                    scope.launch {
                                        canClick = false
                                        val win = guess == whereIsTheLady
                                        roundWon = win

                                        // Reveal to show result
                                        isRevealing = true
                                        val soundToPlay = if (win) R.raw.yaaaay else R.raw.boo
                                        suspendCancellableCoroutine<Unit> { cont ->
                                            val player = MediaPlayer.create(context, soundToPlay)
                                            player.setOnCompletionListener {
                                                it.release()
                                                if (cont.isActive) {
                                                    cont.resume(Unit)
                                                }
                                            }
                                            player.setOnErrorListener { mp, _, _ ->
                                                mp.release()
                                                if(cont.isActive) {
                                                    cont.resume(Unit) // Don't crash
                                                }
                                                true
                                            }
                                            cont.invokeOnCancellation {
                                                player.release()
                                            }
                                            player.start()
                                        }
                                        isRevealing = false

                                        if (win) {
                                            level += 1
                                            numberOfSwaps += 1

                                            speed = (0.5f + (level - 1) * (0.5f / 45.0f)).coerceAtMost(1.0f)

                                            // Reset positions & choose a new hidden cup
                                            for (i in 0..2) cupX[i].snapTo(startX + i * spacing)
                                            whereIsTheLady = Random.nextInt(0, 3)
                                            roundWon = false
                                            delay(500)

                                            // Reveal for new round
                                            isRevealing = true
                                            MediaPlayer.create(context, R.raw.psst).apply {
                                                start()
                                                setOnCompletionListener { mp -> mp.release() }
                                            }
                                            delay(1000)
                                            isRevealing = false

                                            shuffleLoop(
                                                cupX = cupX,
                                                startX = startX,
                                                spacing = spacing,
                                                speed = { speed },
                                                swaps = numberOfSwaps,
                                                onDone = { canClick = true }
                                            )
                                        } else {
                                            onGameOver(level)
                                        }
                                    }
                                }
                            }
                        }
                    }
            ) {
                // Draw cups
                for (i in 0..2) {
                    val x = cupX[i].value
                    val image = if (isRevealing && i == whereIsTheLady) cupOpenImg else cupImg
                    drawImage(
                        image,
                        Offset(x - image.width / 2f, baseY - image.height / 2f)
                    )
                }
            }
        }
    }
}

@Composable
fun AdvertView() {
    AndroidView(
        modifier = Modifier.fillMaxWidth().height(50.dp),
        factory = { context ->
            AdView(context).apply {
                adUnitId = "ca-app-pub-3940256099942544/6300978111" // Test ad unit ID
                setAdSize(AdSize.BANNER)
                val adRequest = AdRequest.Builder().build()
                loadAd(adRequest)
            }
        }
    )
}

private suspend fun shuffleLoop(
    cupX: List<Animatable<Float, *>>,
    startX: Float,
    spacing: Float,
    speed: () -> Float,
    swaps: Int,
    onDone: () -> Unit
) {
    val dur = (220 / speed()).toInt().coerceAtLeast(60)

    // Use coroutineScope to manage concurrent animations
    coroutineScope {
        repeat(swaps) {
            val a = (0..2).random()
            var b = (0..2).random()
            while (b == a) b = (0..2).random()

            val ax = cupX[a].value
            val bx = cupX[b].value

            // Launch both animations concurrently
            val jobA = launch { cupX[a].animateTo(bx, animationSpec = tween(dur)) }
            val jobB = launch { cupX[b].animateTo(ax, animationSpec = tween(dur)) }

            // Wait for THIS PAIR of animations to finish before the next swap
            joinAll(jobA, jobB)

            // Small pause between swaps
            delay((120 / speed()).toLong().coerceAtLeast(16))
        }
    } // The coroutineScope block will not complete until all swaps are done

    onDone()
}

// The canClick parameter is removed
private suspend fun AwaitPointerEventScope.handleTap(
    down: PointerInputChange,
    cupX: List<Animatable<Float, *>>,
    onGuess: (Int) -> Unit
) {
    // ... function body remains the same
    var released = false
    while (!released) {
        val ev = awaitPointerEvent()
        val change = ev.changes.first()
        if (!change.pressed) {
            released = true
            val x = change.position.x
            val guess = cupX.indices.minByOrNull { i -> kotlin.math.abs(cupX[i].value - x) } ?: 0
            onGuess(guess)
        }
    }
}
