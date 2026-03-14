package com.example.tetris

/**
 * Configuration centrale des constantes du jeu.
 * Toutes les valeurs magiques (dimension de la grille, délais, etc.) doivent être définies ici.
 */
object GameConfig {
    const val GRID_WIDTH: Int = 10
    const val GRID_HEIGHT: Int = 20

    const val BASE_TICK_DELAY: Long = 1000L

    // Delay used when soft-drop is active (very short to speed the fall)
    const val SOFT_DROP_DELAY: Long = 50L

    const val DAS_INITIAL_DELAY: Long = 200L
    const val DAS_REPEAT_DELAY: Long = 50L
    // Duration of line-clear animation in milliseconds
    const val LINE_CLEAR_ANIM_MS: Long = 300L
}

