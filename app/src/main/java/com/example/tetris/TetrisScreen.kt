package com.example.tetris

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
// ...existing code...
import kotlin.math.min

// Temporary tetrimino color definitions (replace with project's palette or centralized colors)
private val TetriminoCyan = Color(0xFF00FFFF)
private val TetriminoYellow = Color(0xFFFFE35C)
private val TetriminoPurple = Color(0xFF9B59B6)
private val TetriminoGreen = Color(0xFF2ECC71)
private val TetriminoRed = Color(0xFFE74C3C)
private val TetriminoBlue = Color(0xFF3498DB)
private val TetriminoOrange = Color(0xFFF39C12)

/**
 * Écran principal du jeu contenant le plateau, la sidebar et les contrôles tactiles.
 */
@Composable
fun TetrisScreen(viewModel: TetrisViewModel) {
    val state by viewModel.state.collectAsState()
    val paused by viewModel.paused.collectAsState()

    val clearAnim = remember { Animatable(0f) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(state.recentClearedAt) {
        if (state.recentClearedRows.isNotEmpty()) {
            clearAnim.snapTo(1f)
            clearAnim.animateTo(0f, animationSpec = tween(durationMillis = GameConfig.LINE_CLEAR_ANIM_MS.toInt()))
            // Haptic when lines cleared
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    MaterialTheme {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
            val isWide = maxWidth > 720.dp
            val density = LocalDensity.current
            // flash animation placeholder (can be triggered by explicit hard-drop action)
            val flashAnim = remember { Animatable(0f) }

            if (isWide) {
                // For wide layout we reserve a fixed width for the sidebar and give the grid the remaining width
                val sidebarWidth = 160.dp
                val spacing = 12.dp
                val leftWidth = maxWidth - sidebarWidth - spacing
                Row(modifier = Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    // compute cell size in pixels for gesture threshold
                    val playAreaWidthDp = leftWidth
                    val cellSizePx = with(density) { (playAreaWidthDp / state.grid.width).toPx() }
                    // Main play area that receives gestures: detectDragGestures for horizontal moves,
                    // detectTapGestures for tap/long-press (rotation / start soft-drop),
                    // and a pointerInput awaitPointerEventScope to observe release and stop soft-drop.
                    Box(
                        modifier = Modifier
                            .width(leftWidth)
                            .fillMaxHeight()
                            // Horizontal drag: aggregate dragAmount.x and fire MoveLeft/MoveRight when threshold reached
                            .pointerInput(cellSizePx) {
                                val horizThreshold = cellSizePx * 1.5f
                                detectDragGestures(
                                    onDrag = { change, dragAmount ->
                                        // use dragAmount (delta) to compute accumulated movement
                                        val accX = dragAmount.x
                                        if (kotlin.math.abs(accX) >= horizThreshold) {
                                            if (accX > 0f) viewModel.onAction(TetrisViewModel.UserAction.MoveRight)
                                            else viewModel.onAction(TetrisViewModel.UserAction.MoveLeft)
                                            try { change.consume() } catch (_: Throwable) {}
                                        }
                                    }
                                )
                            }
                            // Tap / LongPress: tap -> rotate, long press -> enable soft drop
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = {
                                        viewModel.onAction(TetrisViewModel.UserAction.Rotate(clockwise = true))
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    },
                                    onLongPress = {
                                        viewModel.startSoftDrop()
                                    }
                                )
                            }
                            // Listen for pointer release to stop soft drop (compatible approach)
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        // Wait until a pointer is pressed
                                        val ev = awaitPointerEvent()
                                        if (!ev.changes.any { it.pressed }) continue

                                        // Now wait until all pointers are released
                                        do {
                                            val ev2 = awaitPointerEvent()
                                            if (!ev2.changes.any { it.pressed }) break
                                        } while (true)

                                        // Pointer released -> stop soft drop
                                        viewModel.stopSoftDrop()
                                    }
                                }
                            }
                    ) {
                        TetrisGridCanvas(state = state, modifier = Modifier.fillMaxSize(), flash = flashAnim.value)
                    }
                    Sidebar(state = state)
                }
            } else {
                // Narrow layout: compact sidebar on top, grid fills remaining space
                val sidebarHeight = 140.dp
                val spacing = 8.dp
                Column(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(spacing)) {
                    // Compact layout: top HUD area and play area below. Play area receives gestures.
                    Box(modifier = Modifier.height(sidebarHeight)) { /* HUD area shown separately */ }
                    // Compute cell size for narrow layout
                    val playAreaWidthDp = this@BoxWithConstraints.maxWidth
                    val cellSizePx = with(density) { (playAreaWidthDp / state.grid.width).toPx() }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(cellSizePx) {
                                var accX = 0f
                                val horizThreshold = cellSizePx * 1.5f
                                detectDragGestures(
                                    onDrag = { change, dragAmount ->
                                        accX += dragAmount.x
                                        if (kotlin.math.abs(accX) >= horizThreshold) {
                                            if (accX > 0f) viewModel.onAction(TetrisViewModel.UserAction.MoveRight)
                                            else viewModel.onAction(TetrisViewModel.UserAction.MoveLeft)
                                            accX = 0f
                                            try { change.consume() } catch (_: Throwable) {}
                                        }
                                    },
                                    onDragEnd = { accX = 0f }
                                )
                            }
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onTap = {
                                        viewModel.onAction(TetrisViewModel.UserAction.Rotate(clockwise = true))
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    },
                                    onLongPress = {
                                        viewModel.startSoftDrop()
                                    }
                                )
                            }
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        if (!ev.changes.any { it.pressed }) continue
                                        // wait for release
                                        do {
                                            val ev2 = awaitPointerEvent()
                                            if (!ev2.changes.any { it.pressed }) break
                                        } while (true)
                                        viewModel.stopSoftDrop()
                                    }
                                }
                            }
                    ) {
                        TetrisGridCanvas(state = state, modifier = Modifier.fillMaxSize(), flash = flashAnim.value)
                    }
                }
            }
            // Controls removed: input is via gestures on the play area (tap/drag/long press)

            // Floating HUD: Score top-left, Next piece top-right
            Box(modifier = Modifier.fillMaxSize()) {
                // Score
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(12.dp),
                    color = Color(0xAA000000),
                    shape = RoundedCornerShape(8.dp),
                    tonalElevation = 4.dp
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Text("Score", color = Color.White, style = MaterialTheme.typography.bodySmall)
                        Text(state.score.toString(), color = Color.White, style = MaterialTheme.typography.titleMedium)
                    }
                }

                // Next piece
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(12.dp),
                    color = Color(0xAA000000),
                    shape = RoundedCornerShape(8.dp),
                    tonalElevation = 4.dp
                ) {
                    Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Next", color = Color.White, style = MaterialTheme.typography.bodySmall)
                        NextPiecePreview(tetrimino = state.next, modifier = Modifier.size(64.dp))
                    }
                }
            }

            // Overlays
            if (paused && !state.isGameOver) {
                OverlayMessage(text = "Paused")
            }

            if (state.isGameOver) {
                OverlayMessage(text = "Game Over")
            }
        }
    }
}


@Composable
private fun OverlayMessage(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x88000000))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(shape = RoundedCornerShape(8.dp), tonalElevation = 4.dp) {
            Text(text = text, modifier = Modifier.padding(24.dp), style = MaterialTheme.typography.titleLarge)
        }
    }
}

/** Preview minimal de la prochaine pièce. */
@Composable
private fun NextPiecePreview(tetrimino: Tetrimino, modifier: Modifier = Modifier) {
    // On affiche l'état spawn (rotation 0)
    Canvas(modifier = modifier) {
        val cell = size.minDimension / 4f
        val offsetX = (size.width - cell * 4f) / 2f
        val offsetY = (size.height - cell * 4f) / 2f
        val cells = tetrimino.cells(0)
        for (p in cells) {
            val x = offsetX + (p.x + 1) * cell
            val y = offsetY + (p.y + 1) * cell
            drawRect(color = tetrimino.color, topLeft = Offset(x, y), size = Size(cell - 2f, cell - 2f))
        }
    }
}

/**
 * Canvas qui dessine la grille Tetris, les blocs fixés, la pièce active et la ghost piece.
 * Optimisations : minimise les allocations dans la boucle de rendu.
 */
@Composable
fun TetrisGridCanvas(state: GameState, modifier: Modifier = Modifier, flash: Float = 0f) {
    // capture la valeur d'animation via remember pour éviter accès non résolu
    val clearAnim = remember { Animatable(0f) }
    Canvas(modifier = modifier) {
        val boardWidth = size.width
        val boardHeight = size.height
        val cellW = boardWidth / state.grid.width.toFloat()
        val cellH = boardHeight / state.grid.height.toFloat()
        val cellSize = min(cellW, cellH)

        // Radial gradient background (gamer neon feel)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF050505), Color.Black),
                center = Offset(boardWidth / 2f, boardHeight / 3f),
                radius = maxOf(boardWidth, boardHeight)
            ),
            size = Size(cellSize * state.grid.width, cellSize * state.grid.height)
        )

        // Helper: map tetrimino type to theme color
        fun themedColorFor(type: Tetrimino.Type): Color = when (type) {
            Tetrimino.Type.I -> TetriminoCyan
            Tetrimino.Type.O -> TetriminoYellow
            Tetrimino.Type.T -> TetriminoPurple
            Tetrimino.Type.S -> TetriminoGreen
            Tetrimino.Type.Z -> TetriminoRed
            Tetrimino.Type.J -> TetriminoBlue
            Tetrimino.Type.L -> TetriminoOrange
        }

        // Draw fixed blocks
        for (y in 0 until state.grid.height) {
            for (x in 0 until state.grid.width) {
                val c = state.grid.cells[y][x]
                if (c != null) {
                    val left = x * cellSize
                    val top = y * cellSize
                    // Neon block with rounded corners and stroke border
                    val corner = 4.dp.toPx()
                    drawRoundRect(color = c, topLeft = Offset(left, top), size = Size(cellSize - 1f, cellSize - 1f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner))
                    // Neon stroke (lighter variant)
                    val strokeColor = lerp(c.copy(alpha = 0.9f), Color.White, 0.15f)
                    drawRoundRect(color = strokeColor, topLeft = Offset(left, top), size = Size(cellSize - 1f, cellSize - 1f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner), style = Stroke(width = 2.dp.toPx()))
                }
            }
        }

        // Compute ghost position
        val activeBlocks = state.active.cells(state.activeRotation)
        var ghostY = state.activePosition.y
        run {
            var testY = ghostY
            while (true) {
                val candidate = Point(state.activePosition.x, testY + 1)
                if (state.grid.isValidPosition(activeBlocks, candidate)) {
                    testY += 1
                } else break
            }
            ghostY = testY
        }

        // Draw ghost piece as translucent outline
        for (b in activeBlocks) {
            val gx = state.activePosition.x + b.x
            val gy = ghostY + b.y
            if (gy >= 0) {
                val left = gx * cellSize
                val top = gy * cellSize
                val tColor = themedColorFor(state.active.type)
                val corner = 4.dp.toPx()
                // ghost as translucent rounded rect with stroke
                drawRoundRect(color = tColor.copy(alpha = 0.12f), topLeft = Offset(left, top), size = Size(cellSize - 1f, cellSize - 1f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner))
                drawRoundRect(color = tColor.copy(alpha = 0.25f), topLeft = Offset(left, top), size = Size(cellSize - 1f, cellSize - 1f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner), style = Stroke(width = 2.dp.toPx()))
            }
        }

        // Draw active piece
        for (b in activeBlocks) {
            val ax = state.activePosition.x + b.x
            val ay = state.activePosition.y + b.y
            if (ay >= 0) {
                val left = ax * cellSize
                val top = ay * cellSize
                val tColor = themedColorFor(state.active.type)
                val corner = 4.dp.toPx()
                drawRoundRect(color = tColor, topLeft = Offset(left, top), size = Size(cellSize - 1f, cellSize - 1f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner))
                val strokeColor = lerp(tColor.copy(alpha = 0.9f), Color.White, 0.15f)
                drawRoundRect(color = strokeColor, topLeft = Offset(left, top), size = Size(cellSize - 1f, cellSize - 1f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner), style = Stroke(width = 2.dp.toPx()))
            }
        }

        // Animated highlight for recently cleared rows (visual only)
        if (state.recentClearedRows.isNotEmpty()) {
            val alpha = clearAnim.value * 0.35f
            val highlightColor = Color.White.copy(alpha = alpha)
            for (rowIdx in state.recentClearedRows) {
                if (rowIdx in 0 until state.grid.height) {
                    val top = rowIdx * cellSize
                    drawRect(color = highlightColor, topLeft = Offset(0f, top), size = Size(cellSize * state.grid.width, cellSize))
                }
            }
        }

        // Flash overlay on hard drop
        if (flash > 0f) {
            drawRect(color = Color.White.copy(alpha = flash * 0.6f), topLeft = Offset(0f, 0f), size = Size(cellSize * state.grid.width, cellSize * state.grid.height))
        }
    }
}

@Composable
private fun Sidebar(state: GameState, compact: Boolean = false) {
    val widthModifier = if (compact) Modifier.fillMaxWidth() else Modifier.width(160.dp)
    Surface(shape = RoundedCornerShape(8.dp), tonalElevation = 2.dp, modifier = widthModifier) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = "Score", style = MaterialTheme.typography.titleSmall)
            Text(text = state.score.toString(), style = MaterialTheme.typography.bodyLarge)
            Text(text = "Level", style = MaterialTheme.typography.titleSmall)
            Text(text = state.level.toString(), style = MaterialTheme.typography.bodyLarge)
            Text(text = "Next", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(4.dp))
            NextPiecePreview(tetrimino = state.next, modifier = Modifier.size(80.dp))
        }
    }
}