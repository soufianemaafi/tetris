package com.example.tetris

import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test

/** Unit tests for pure game logic in GameController. */
class GameControllerTest {

    @Test
    fun move_respectsGridBounds() {
        val grid = TetrisGrid()
        val state = GameState(
            grid = grid,
            active = Tetrimino.T,
            activeRotation = 0,
            activePosition = Point(0, 0),
            next = Tetrimino.I
        )

        // Attempt to move left at x=0 -> should be invalid
        val left = GameController.move(state, Point(-1, 0))
        assertNull("Moving left out of bounds should return null", left)

        // Move right should be valid (within bounds)
        val right = GameController.move(state, Point(1, 0))
        assertNotNull("Moving right inside bounds should succeed", right)
        assertEquals(1, right!!.activePosition.x)
    }

    @Test
    fun rotate_appliesWallKickAgainstLeftWall() {
        val grid = TetrisGrid()
        // Place Tetrimino T near left wall at x=0
        val state = GameState(
            grid = grid,
            active = Tetrimino.T,
            activeRotation = 0,
            activePosition = Point(0, 0),
            next = Tetrimino.I
        )

        val rotated = GameController.rotate(state, clockwise = true)

        // SRS default kicks include a +1 x offset; rotation should succeed and move x to 1
        assertEquals("Wall kick should shift piece right", 1, rotated.activePosition.x)
        // rotation index should have advanced
        assertNotEquals(state.activeRotation, rotated.activeRotation)
    }

    @Test
    fun resolveTick_locksAndClearsLine_andScores() {
        // Build a grid where bottom row is filled except columns 0..3
        val height = GameConfig.GRID_HEIGHT
        val width = GameConfig.GRID_WIDTH
        val rows = MutableList(height) { MutableList<Color?>(width) { Color.Gray } }
        // make bottom row partially empty at 0..3
        val bottom = height - 1
        for (x in 0 until 4) rows[bottom][x] = null

        val grid = TetrisGrid(width = width, height = height, cells = rows.map { it.toList() })

        val state = GameState(
            grid = grid,
            active = Tetrimino.I,
            activeRotation = 0, // horizontal
            activePosition = Point(1, bottom), // will occupy columns 0..3 on lock
            next = Tetrimino.O,
            score = 0
        )

        val result = GameController.resolveTick(state) { Tetrimino.O }

        // After resolveTick, the bottom line should have been cleared and score increased by 100
        assertTrue("Score should increase after clearing one line", result.score >= 100)
        assertTrue("recentClearedRows should record at least one cleared row", result.recentClearedRows.isNotEmpty())
    }
}

