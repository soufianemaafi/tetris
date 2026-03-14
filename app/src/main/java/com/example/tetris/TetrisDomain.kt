package com.example.tetris

import androidx.compose.ui.graphics.Color

/**
 * Domaine (domain): définitions immuables et types utilisés par la logique du jeu.
 * Contient les Tetriminos, la grille et l'état global du jeu. Utilisé par le GameController
 * et exposé via le ViewModel.
 */
/** Petite représentation d'un point sur la grille. */
data class Point(val x: Int, val y: Int)

// Helpers de rotation placés en niveau fichier pour être accessibles lors de la déclaration
// des objets Tetrimino afin que `Tetrimino.I` soit résoluble directement.
private fun Array<Point>.rotateCW(): Array<Point> = map { p -> Point(p.y, -p.x) }.toTypedArray()

private fun generateRotationsFromSpawn(spawn: Array<Point>): Array<Array<Point>> {
    val r0 = spawn
    val r1 = r0.rotateCW()
    val r2 = r1.rotateCW()
    val r3 = r2.rotateCW()
    return arrayOf(r0, r1, r2, r3)
}

/**
 * Sealed class représentant les 7 Tetriminos standard.
 * Chaque Tetrimino expose:
 * - type: énumération du type
 * - color: couleur utilisée pour le rendu
 * - rotations: Array de 4 états de rotation; chaque état est un Array de coordonnées (Point)
 *
 * Les matrices de rotation sont générées à partir de la configuration "spawn" via
 * une rotation géométrique 90° (CW) appliquée successivement.
 */
sealed class Tetrimino(
    val type: Type,
    val color: Color,
    val rotations: Array<Array<Point>>
) {
    enum class Type { I, O, T, S, Z, J, L }

    val rotationCount: Int get() = rotations.size

    @Suppress("unused")
    private val _rotationCountHelper = rotationCount

    /** Retourne les blocs (coordonnées relatives) pour un index de rotation donné. */
    fun cells(rotationIndex: Int): Array<Point> = rotations[rotationIndex.mod(4)]

    /** Retourne l'index suivant de rotation (horloge / anti-horloge). */
    fun nextRotationIndex(current: Int, clockwise: Boolean): Int =
        if (clockwise) (current + 1) % 4 else (current + 3) % 4

    // Déclarations des pièces (spawn states). Les coordonnées sont relatives au centre
    // de rotation choisi (simplifié). Les rotations sont générées par rotation géométrique.
    object I : Tetrimino(
        Type.I,
        Color(0xFF00FFFF), // Cyan
        generateRotationsFromSpawn(arrayOf(
            Point(-1, 0), Point(0, 0), Point(1, 0), Point(2, 0)
        ))
    ) {}

    object O : Tetrimino(
        Type.O,
        Color(0xFFFFEB3B), // Yellow
        // O est invariant par rotation: carré 2x2
        arrayOf(
            arrayOf(Point(0, 0), Point(1, 0), Point(0, 1), Point(1, 1)),
            arrayOf(Point(0, 0), Point(1, 0), Point(0, 1), Point(1, 1)),
            arrayOf(Point(0, 0), Point(1, 0), Point(0, 1), Point(1, 1)),
            arrayOf(Point(0, 0), Point(1, 0), Point(0, 1), Point(1, 1))
        )
    ) {}

    object T : Tetrimino(
        Type.T,
        Color(0xFF9C27B0), // Purple/Magenta
        generateRotationsFromSpawn(arrayOf(
            Point(-1, 0), Point(0, 0), Point(1, 0), Point(0, 1)
        ))
    ) {}

    object S : Tetrimino(
        Type.S,
        Color(0xFF4CAF50), // Green
        generateRotationsFromSpawn(arrayOf(
            Point(0, 0), Point(1, 0), Point(-1, 1), Point(0, 1)
        ))
    ) {}

    object Z : Tetrimino(
        Type.Z,
        Color(0xFFF44336), // Red
        generateRotationsFromSpawn(arrayOf(
            Point(-1, 0), Point(0, 0), Point(0, 1), Point(1, 1)
        ))
    ) {}

    object J : Tetrimino(
        Type.J,
        Color(0xFF2196F3), // Blue
        generateRotationsFromSpawn(arrayOf(
            Point(-1, 0), Point(0, 0), Point(1, 0), Point(-1, 1)
        ))
    ) {}

    object L : Tetrimino(
        Type.L,
        Color(0xFFFF9800), // Orange
        generateRotationsFromSpawn(arrayOf(
            Point(-1, 0), Point(0, 0), Point(1, 0), Point(1, 1)
        ))
    ) {}

    companion object {
        val all: List<Tetrimino> = listOf(I, O, T, S, Z, J, L)
    }
}

/**
 * SRS (simplifié) : fournit une liste d'offsets (kicks) à tester lors d'une rotation.
 * Ici nous utilisons un jeu réduit d'offsets adapté pour la majorité des cas et
 * simple à comprendre. Le système réel (guideline SRS) différencie I et les autres,
 * mais pour l'objectif de ce module nous proposons une version compacte.
 */
object SRS {
    // Ensemble d'offsets à tester pour une rotation: (dx, dy)
    val defaultKicks: Array<Point> = arrayOf(
        Point(0, 0), Point(1, 0), Point(-1, 0), Point(0, 1), Point(0, -1)
    )

    val iKicks: Array<Point> = arrayOf(
        Point(0, 0), Point(2, 0), Point(-2, 0), Point(0, 1), Point(0, -1)
    )

    fun kicksFor(piece: Tetrimino): Array<Point> = when (piece.type) {
        Tetrimino.Type.I -> iKicks
        Tetrimino.Type.O -> arrayOf(Point(0, 0))
        else -> defaultKicks
    }
}

/**
 * Représentation immuable de la grille Tetris standard 10x20.
 * Les cellules sont stockées comme List<List<Color?>> où null signifie vide.
 */
data class TetrisGrid(
    val width: Int = 10,
    val height: Int = 20,
    val cells: List<List<Color?>> = List(20) { List<Color?>(10) { null } }
) {
    init {
        require(cells.size == height) { "cells.height must equal height" }
        require(cells.all { it.size == width }) { "each row must have width elements" }
    }

    fun isInside(x: Int, y: Int): Boolean = x in 0 until width && y in 0 until height

    fun isCellEmpty(x: Int, y: Int): Boolean = isInside(x, y) && cells[y][x] == null

    /**
     * Vérifie qu'un ensemble de positions relatives (Points) translatées par basePos
     * tiennent dans la grille et n'entrent pas en collision avec des cellules occupées.
     */
    fun isValidPosition(blocks: Array<Point>, basePos: Point): Boolean {
        for (b in blocks) {
            val x = basePos.x + b.x
            val y = basePos.y + b.y
            // x must be inside horizontally
            if (x !in 0 until width) return false
            // allow blocks above the visible grid (y < 0) during spawn/rotation
            if (y < 0) continue
            // but blocks below the bottom are invalid
            if (y >= height) return false
            if (!isCellEmpty(x, y)) return false
        }
        return true
    }

    /**
     * Retourne une nouvelle grille avec les positions fournies remplies par la couleur.
     */
    fun withBlocksMerged(blocks: Array<Point>, basePos: Point, color: Color): TetrisGrid {
        val newRows = cells.mapIndexed { _, row ->
            row.toMutableList()
        }.toMutableList()

        for (b in blocks) {
            val x = basePos.x + b.x
            val y = basePos.y + b.y
            if (isInside(x, y)) {
                newRows[y][x] = color
            } else {
                // Defensive log: attempted to merge outside the grid — shouldn't happen if callers validate positions
                android.util.Log.w("TetrisDebug", "withBlocksMerged: attempted merge out-of-bounds at x=$x y=$y base=$basePos block=$b")
            }
        }

        // Convert back to immutable lists
        val immutableRows = newRows.map { it.toList() }
        return copy(cells = immutableRows)
    }

    /**
     * Supprime les lignes complètes et retourne la nouvelle grille ainsi que le nombre de lignes nettoyées.
     */
    fun clearFullLines(): Pair<TetrisGrid, List<Int>> {
        val clearedIndices = mutableListOf<Int>()
        val restRows = mutableListOf<List<Color?>>()
        for ((idx, row) in cells.withIndex()) {
            if (row.all { it != null }) clearedIndices.add(idx) else restRows.add(row)
        }
        if (clearedIndices.isEmpty()) return this to emptyList()
        val newRows = List(clearedIndices.size) { List<Color?>(width) { null } } + restRows
        return copy(cells = newRows) to clearedIndices
    }

    /**
     * Utility to produce a small textual dump of the top N rows for debugging.
     * '#' denotes filled cell, '.' denotes empty.
     */
    fun dumpTopRows(n: Int = 6): String {
        val use = cells.take(n)
        return use.joinToString(separator = "\n") { row ->
            row.joinToString(separator = "") { if (it == null) "." else "#" }
        }
    }
}

// KDoc expliquant la matrice de rotation utilisée:
//
// Les rotations sont générées à partir d'un état "spawn" (liste de 4 coordonnées relatives)
// en appliquant la transformation géométrique 90° sens horaire n fois pour produire les 4
// états de rotation (0, 90, 180, 270). Formellement, la rotation CW d'un point (x, y) est
// (x', y') = (y, -x). Cette représentation est suffisante pour un SRS simplifié où
// le centre de rotation est choisi de manière cohérente pour chaque pièce.


/**
 * État global du jeu. Immutable.
 * Note: `active` et `next` sont requis afin d'éviter la création d'un GameState avec
 * des références nulles aux pièces au moment du démarrage.
 */
data class GameState(
    val grid: TetrisGrid = TetrisGrid(),
    val active: Tetrimino,
    val activeRotation: Int = 0,
    val activePosition: Point = Point(4, 0), // spawn near top-middle
    val next: Tetrimino,
    val score: Int = 0,
    val level: Int = 1,
    /** Indique si la partie est terminée (Game Over) */
    val isGameOver: Boolean = false,
    /** Indices des lignes récemment effacées (pour animation UI) */
    val recentClearedRows: List<Int> = emptyList(),
    /** Horodatage (millis) du dernier clear pour déclencher les animations */
    val recentClearedAt: Long = 0L
)
