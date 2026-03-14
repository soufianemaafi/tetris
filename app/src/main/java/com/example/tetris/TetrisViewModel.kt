package com.example.tetris

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random
import kotlin.math.max
import javax.inject.Inject

/**
 * ViewModel du jeu Tetris. Prêt pour l'injection Hilt.
 * Expose l'état via StateFlow<GameState> et contient la boucle de jeu.
 */
@HiltViewModel
class TetrisViewModel @Inject constructor(
    private val userPrefs: com.example.tetris.data.UserPreferencesRepository
) : ViewModel() {

    // We initialize _state after we have guaranteed the bag and tetriminos are available
    private lateinit var _stateMutable: MutableStateFlow<GameState>
    val state: StateFlow<GameState>
        get() = _stateMutable.asStateFlow()

    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    // 7-bag RNG
    private val bag: MutableList<Tetrimino> = mutableListOf()
    private val rng = Random(System.currentTimeMillis())

    private val mutex = Mutex()
    private var loopJob: Job? = null
    // DAS (Delayed Auto Shift) job
    private var dasJob: Job? = null


    // Soft drop state: true when player holds to speed up fall
    private val _isSoftDropActive = MutableStateFlow(false)
    val isSoftDropActive: StateFlow<Boolean> = _isSoftDropActive.asStateFlow()
    // Temporary block after a piece locks to avoid accidental immediate soft-drop on the new piece
    private val _softDropBlocked = MutableStateFlow(false)

    fun startSoftDrop() {
        if (_softDropBlocked.value) return
        _isSoftDropActive.value = true
    }

    fun stopSoftDrop() {
        _isSoftDropActive.value = false
    }

    /** Remplit et mélange le sac de 7 pièces. */
    private fun refillBag() {
        bag.clear()
        // Safety: if Tetrimino.all somehow empty (init order issues), provide a fallback piece
        if (Tetrimino.all.isEmpty()) {
            android.util.Log.w("TetrisDebug", "Tetrimino.all is empty — using fallback Tetrimino.T")
            bag.add(Tetrimino.T)
        } else {
            bag.addAll(Tetrimino.all)
        }
        bag.shuffle(rng)
    }

    /** Retourne la prochaine pièce depuis le sac (7-bag). */
    private fun nextFromBag(): Tetrimino {
        if (bag.isEmpty()) refillBag()
        return try {
            if (bag.isEmpty()) {
                // Try to return a piece from Tetrimino.all as a fallback, else Tetrimino.I
                val fallback = Tetrimino.all.firstOrNull() ?: Tetrimino.I
                android.util.Log.e("TetrisDebug", "nextFromBag: bag still empty after refill — returning fallback $fallback")
                fallback
            } else {
                bag.removeAt(bag.lastIndex)
            }
        } catch (ex: Exception) {
            android.util.Log.e("TetrisDebug", "Exception in nextFromBag: ${ex.message}", ex)
            Tetrimino.I
        }
    }

    /**
     * Démarre la boucle de jeu si elle n'est pas déjà en cours.
     */
    fun startLoop() {
        if (loopJob != null) return
        loopJob = viewModelScope.launch {
            while (isActive) {
                if (_stateMutable.value.isGameOver) break
                if (_paused.value) {
                    delay(100L)
                    continue
                }

                // Résoudre un tick dans une section critique
                mutex.withLock {
                    val prev = _stateMutable.value
                    val nextState = GameController.resolveTick(_stateMutable.value) { nextFromBag() }
                    _stateMutable.value = adjustLevel(nextState)
                    // detect lock: active piece changed -> previous piece locked
                    if (prev.active != nextState.active) {
                        // Temporarily disable soft drop to avoid immediate acceleration of the new piece
                        if (_isSoftDropActive.value) {
                            _isSoftDropActive.value = false
                            _softDropBlocked.value = true
                            // unblock after short delay
                            viewModelScope.launch {
                                delay(300L)
                                _softDropBlocked.value = false
                            }
                        }
                    }
                    // Si on vient d'entrer en GameOver, mettre à jour le high score
                    if (!prev.isGameOver && _stateMutable.value.isGameOver) {
                        viewModelScope.launch { userPrefs.updateHighScoreIfHigher(_stateMutable.value.score) }
                    }
                }

                val delayMs = computeDelayMs(_stateMutable.value.level)
                delay(delayMs)
            }
        }
    }

    /** Calcule le délai entre ticks en fonction du niveau. */
    private fun computeDelayMs(level: Int): Long {
        val base = GameConfig.BASE_TICK_DELAY
        val step = 100L
        val normal = max(100L, base - (level - 1) * step)
        // When soft drop is active, use a much shorter delay to accelerate the fall.
        return if (_isSoftDropActive.value) GameConfig.SOFT_DROP_DELAY else normal
    }

    /** Met à jour le level en fonction du score (1000 pts par niveau) */
    private fun adjustLevel(state: GameState): GameState {
        val newLevel = 1 + (state.score / 1000)
        return if (newLevel != state.level) state.copy(level = newLevel) else state
    }

    /** Met le jeu en pause. */
    fun pause() { _paused.value = true }

    /** Reprend le jeu depuis la pause. */
    fun resume() { _paused.value = false }

    /** Arrête la boucle de jeu proprement. */
    fun stopLoop() {
        loopJob?.cancel()
        loopJob = null
    }

    /** Réinitialise la partie. */
    fun resetGame() = viewModelScope.launch {
        mutex.withLock {
            refillBag()
            val first = nextFromBag()
            val second = nextFromBag()
            _stateMutable.value = GameState(grid = TetrisGrid(), active = first, next = second, score = 0, level = 1, isGameOver = false)
            _paused.value = false
        }
    }

    /**
     * Centralise les actions utilisateur et les applique sur l'état du jeu.
     */
    fun onAction(action: UserAction) {
        if (_stateMutable.value.isGameOver) return
        when (action) {
            is UserAction.MoveLeft -> performMove(Point(-1, 0))
            is UserAction.MoveRight -> performMove(Point(1, 0))
            is UserAction.Rotate -> performRotate(action.clockwise)
            is UserAction.SoftDrop -> performSoftDrop()
            is UserAction.HardDrop -> performHardDrop()
            is UserAction.Pause -> pause()
            is UserAction.Resume -> resume()
        }
    }

    private fun performMove(direction: Point) = viewModelScope.launch {
        mutex.withLock {
            val res = GameController.move(_stateMutable.value, direction)
            if (res != null) _stateMutable.value = res
        }
    }

    private fun performRotate(clockwise: Boolean) = viewModelScope.launch {
        mutex.withLock {
            val res = GameController.rotate(_stateMutable.value, clockwise)
            _stateMutable.value = res
        }
    }

    private fun performSoftDrop() = viewModelScope.launch {
        mutex.withLock {
            val res = GameController.move(_stateMutable.value, Point(0, 1))
            if (res != null) {
                // Score simplifié pour soft drop
                _stateMutable.value = res.copy(score = res.score + 1)
                _stateMutable.value = adjustLevel(_stateMutable.value)
            }
        }
    }

    private fun performHardDrop() = viewModelScope.launch {
        mutex.withLock {
            try {
                android.util.Log.d("TetrisDebug", "performHardDrop start pos=${_stateMutable.value.activePosition}")
                val dropped = GameController.hardDrop(_stateMutable.value)
                android.util.Log.d("TetrisDebug", "performHardDrop droppedPos=${dropped.activePosition}")
                val after = GameController.resolveTick(dropped) { nextFromBag() }
                android.util.Log.d("TetrisDebug", "performHardDrop after.isGameOver=${after.isGameOver}")
                _stateMutable.value = adjustLevel(after)
                if (after.isGameOver) {
                    userPrefs.updateHighScoreIfHigher(after.score)
                }
            } catch (ex: Exception) {
                android.util.Log.e("TetrisDebug", "Exception in performHardDrop: ${ex.message}", ex)
                _stateMutable.value = _stateMutable.value.copy(isGameOver = true)
            }
        }
    }

    /**
     * Démarre le DAS (Delayed Auto Shift) pour la direction fournie.
     * Effectue un déplacement immédiat puis, après le délai initial, répète le déplacement.
     */
    fun startDAS(direction: Point, initialDelayMs: Long = GameConfig.DAS_INITIAL_DELAY, repeatMs: Long = GameConfig.DAS_REPEAT_DELAY) {
        // Cancel existing
        stopDAS()
        // Immediate move
        performMove(direction)
        dasJob = viewModelScope.launch {
            delay(initialDelayMs)
            while (isActive) {
                performMove(direction)
                delay(repeatMs)
            }
        }
    }

    /** Stoppe le DAS en cours. */
    fun stopDAS() {
        dasJob?.cancel()
        dasJob = null
    }

    override fun onCleared() {
        super.onCleared()
        stopLoop()
        stopDAS()
    }

    /** Actions utilisateur exposées au ViewModel. */
    sealed class UserAction {
        object MoveLeft : UserAction()
        object MoveRight : UserAction()
        data class Rotate(val clockwise: Boolean) : UserAction()
        object SoftDrop : UserAction()
        object HardDrop : UserAction()
        object Pause : UserAction()
        object Resume : UserAction()
    }

    // Initialization block placed at the end so all properties and functions are declared above.
    init {
        // Ensure bag is filled before any calls to nextFromBag
        refillBag()
        // Pick initial pieces synchronously to avoid races
        val firstPiece = nextFromBag()
        val secondPiece = nextFromBag()
        // Initialize the MutableStateFlow now that we have concrete Tetriminos
        _stateMutable = MutableStateFlow(GameState(grid = TetrisGrid(), active = firstPiece, next = secondPiece, score = 0, level = 1, isGameOver = false))
        // Start the game loop after state is fully initialized
        startLoop()
    }
}

