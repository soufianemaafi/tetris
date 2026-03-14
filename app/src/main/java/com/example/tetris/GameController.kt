package com.example.tetris

import android.util.Log

/**
 * Contrôleur pur contenant la logique du jeu (sans side-effects).
 * Toutes les fonctions prennent un GameState immutable et retournent un nouveau GameState
 * ou null en cas d'échec (pour move). Les algorithmes sont optimisés pour minimiser
 * les allocations dans la boucle de jeu.
 */
object GameController {

    /**
     * Tente de déplacer la pièce active par le vecteur `direction`.
     * Retourne le nouveau GameState si le mouvement est valide, sinon null.
     */
    fun move(state: GameState, direction: Point): GameState? {
        if (state.isGameOver) return null
        val newPos = Point(state.activePosition.x + direction.x, state.activePosition.y + direction.y)
        val blocks = state.active.cells(state.activeRotation)
        return if (state.grid.isValidPosition(blocks, newPos)) {
            state.copy(activePosition = newPos)
        } else null
    }

    /**
     * Tente de faire une rotation (clockwise si true) en appliquant les kicks SRS.
     * Retourne un nouveau GameState (même si la rotation ne change rien).
     */
    fun rotate(state: GameState, clockwise: Boolean): GameState {
        if (state.isGameOver) return state
        val newRot = state.active.nextRotationIndex(state.activeRotation, clockwise)
        val blocks = state.active.cells(newRot)
        val kicks = SRS.kicksFor(state.active)

        // Tester chaque kick; la première valide est appliquée.
        for (k in kicks) {
            val candidatePos = Point(state.activePosition.x + k.x, state.activePosition.y + k.y)
            if (state.grid.isValidPosition(blocks, candidatePos)) {
                return state.copy(activeRotation = newRot, activePosition = candidatePos)
            }
        }

        // Aucune position valide trouvée: retour de l'état inchangé.
        return state
    }

    /**
     * Effectue un 'hard drop' : projette la pièce active vers le bas autant que possible
     * et retourne le nouvel état avec la position finale. Ne fusionne pas la pièce.
     */
    fun hardDrop(state: GameState): GameState {
        if (state.isGameOver) return state
        val blocks = state.active.cells(state.activeRotation)
        var y = state.activePosition.y
        var candidatePos = Point(state.activePosition.x, y + 1)
        // Descendre jusqu'à collision
        Log.d("TetrisDebug", "HardDrop start at=${state.activePosition}")
        var iterations = 0
        val maxIter = GameConfig.GRID_HEIGHT + 5
        while (candidatePos.y < GameConfig.GRID_HEIGHT && state.grid.isValidPosition(blocks, candidatePos)) {
            y = candidatePos.y
            candidatePos = Point(state.activePosition.x, y + 1)
            iterations++
            if (iterations > maxIter) {
                Log.w("TetrisDebug", "HardDrop abort: exceeded max iterations=$iterations")
                break
            }
        }
        Log.d("TetrisDebug", "HardDrop end y=$y")
        return state.copy(activePosition = Point(state.activePosition.x, y))
    }

    /**
     * Résout un tick de descente automatique.
     * nextProvider est appelé uniquement si la pièce se locke et qu'une nouvelle pièce doit
     * être fournie — cela permet au caller (ViewModel) de contrôler la génération (7-bag).
     */
    fun resolveTick(state: GameState, nextProvider: () -> Tetrimino): GameState {
        if (state.isGameOver) return state

        val down = Point(0, 1)
        // Essayer de descendre
        val moved = move(state, down)
        if (moved != null) return moved

        // Collision en bas: fusionner la pièce
        val blocks = state.active.cells(state.activeRotation)
        val mergedGrid = try {
            Log.d("TetrisDebug", "Merging piece at=${state.activePosition}")
            state.grid.withBlocksMerged(blocks, state.activePosition, state.active.color)
        } catch (ex: Exception) {
            Log.e("TetrisDebug", "Exception during merge: ${ex.message}", ex)
            // If merge fails unexpectedly, treat as game over to avoid crash
            return state.copy(isGameOver = true)
        }

        // Nettoyer les lignes complètes
        val (clearedGrid, clearedIndices) = mergedGrid.clearFullLines()
        Log.d("TetrisDebug", "Lines cleared: ${clearedIndices.size} indices=${clearedIndices}")

        // Calcul du score simplifié: 100 pts par ligne
        val cleared = clearedIndices.size
        val gained = cleared * 100

        // Nouvelle pièce spawnée au spawn position (spawn x = center of GRID_WIDTH)
        val spawnPos = Point(GameConfig.GRID_WIDTH / 2, 0)
        val newActive = state.next
        val newNext = nextProvider()

        val newStateBase = state.copy(
            grid = clearedGrid,
            score = state.score + gained,
            level = state.level, // niveau inchangé pour l'instant
            active = newActive,
            activeRotation = 0,
            activePosition = spawnPos,
            next = newNext,
            recentClearedRows = clearedIndices,
            recentClearedAt = System.currentTimeMillis()
        )


        // Si la nouvelle pièce ne peut pas apparaître -> essayer y = -1 avant de déclarer Game Over
        var canSpawn = newStateBase.grid.isValidPosition(newStateBase.active.cells(0), newStateBase.activePosition)
        Log.d("TetrisDebug", "Spawn valid: $canSpawn at=$spawnPos")

        if (!canSpawn) {
            val tryPos1 = Point(spawnPos.x, spawnPos.y - 1)
            if (newStateBase.grid.isValidPosition(newStateBase.active.cells(0), tryPos1)) {
                Log.d("TetrisDebug", "Spawn adjusted to $tryPos1")
                return newStateBase.copy(activePosition = tryPos1)
            }

            // If grid is empty we can try one more step higher (rare case at very start)
            val gridHasBlocks = newStateBase.grid.cells.any { row -> row.any { it != null } }
            if (!gridHasBlocks) {
                val tryPos2 = Point(spawnPos.x, spawnPos.y - 2)
                if (newStateBase.grid.isValidPosition(newStateBase.active.cells(0), tryPos2)) {
                    Log.d("TetrisDebug", "Spawn adjusted to $tryPos2 on empty grid")
                    return newStateBase.copy(activePosition = tryPos2)
                }
            }

            // Dump top rows for debugging and return Game Over
            val dump = newStateBase.grid.dumpTopRows(8)
            Log.d("TetrisDebug", "Grid top rows on spawn failure:\n$dump")
            return newStateBase.copy(isGameOver = true)
        }

        return newStateBase
    }

    // NOTE: la génération de la pièce suivante est gérée par le ViewModel (7-bag). Aucun RNG ici.
}

