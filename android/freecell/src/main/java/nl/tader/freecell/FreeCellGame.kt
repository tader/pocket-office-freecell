package nl.tader.freecell

import java.util.ArrayDeque
import java.util.Random

enum class Area { COLUMN, CELL, FOUNDATION }
data class Position(val area: Area, val index: Int, val row: Int = 0)
data class CardMove(val from: Position, val to: Position)

/** Card IDs: clubs, diamonds, spades, hearts; Ace through King within each suit. */
object Cards {
    fun rank(card: Int) = card % 13 + 1
    fun suit(card: Int) = card / 13
    fun red(card: Int) = suit(card) % 2 == 1
    fun label(card: Int): String = when (rank(card)) { 1 -> "A"; 11 -> "J"; 12 -> "Q"; 13 -> "K"; else -> rank(card).toString() } + suitLabel(suit(card))
    fun suitLabel(suit: Int) = listOf("♣", "♦", "♠", "♥")[suit] + "\uFE0E"
}

data class FreeCellState(
    val seed: Int,
    val columns: List<List<Int>>,
    val cells: List<Int?> = List(4) { null },
    val foundations: List<Int> = List(4) { 0 },
    val moves: Int = 0
) {
    val won get() = foundations.all { it == 13 }
    fun valid(): Boolean {
        if (seed <= 0 || moves < 0 || columns.size != 8 || cells.size != 4 || foundations.size != 4 || foundations.any { it !in 0..13 }) return false
        val all = columns.flatten() + cells.filterNotNull() + foundations.flatMapIndexed { suit, rank -> (0 until rank).map { suit * 13 + it } }
        return all.size == 52 && all.all { it in 0..51 } && all.toSet().size == 52
    }
    fun encode() = listOf("fc1", seed.toString(), moves.toString(), cells.joinToString(",") { (it ?: -1).toString() }, foundations.joinToString(","), columns.joinToString(";") { it.joinToString(",") }).joinToString("|")
    companion object {
        /** Stable Pocket Office deals, not Microsoft-compatible deal numbers. */
        fun deal(seed: Int): FreeCellState {
            require(seed > 0)
            val cards = (0..51).toMutableList()
            val random = Random(seed.toLong())
            for (i in cards.lastIndex downTo 1) { val j = random.nextInt(i + 1); val old = cards[i]; cards[i] = cards[j]; cards[j] = old }
            return FreeCellState(seed, List(8) { col -> cards.filterIndexed { index, _ -> index % 8 == col } })
        }
        fun decode(encoded: String): FreeCellState? = try {
            if (encoded.length > 1024) null else {
                val p = encoded.split('|')
                require(p.size == 6 && p[0] == "fc1")
                val cells = p[3].split(',').map { it.toInt().also { n -> require(n in -1..51) }.takeUnless { n -> n == -1 } }
                FreeCellState(p[1].toInt(), p[5].split(';').map { col -> if (col.isEmpty()) emptyList() else col.split(',').map(String::toInt) }, cells, p[4].split(',').map(String::toInt), p[2].toInt()).takeIf { it.valid() }
            }
        } catch (_: IllegalArgumentException) { null }
    }
}

/** Immutable board snapshots keep rejected moves atomic and make compound home moves undoable. */
class FreeCellGame(initial: FreeCellState) {
    init { require(initial.valid()) }
    var state = initial; private set
    private val past = ArrayDeque<FreeCellState>()
    private val future = ArrayDeque<FreeCellState>()
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()
    fun cards(position: Position): List<Int> = when (position.area) {
        Area.COLUMN -> state.columns.getOrNull(position.index)?.let { if (position.row in it.indices) it.drop(position.row) else emptyList() }.orEmpty()
        Area.CELL -> if (position.row == 0) listOfNotNull(state.cells.getOrNull(position.index)) else emptyList()
        Area.FOUNDATION -> emptyList()
    }
    fun ordered(cards: List<Int>) = cards.isNotEmpty() && cards.zipWithNext().all { (a, b) -> Cards.rank(a) == Cards.rank(b) + 1 && Cards.red(a) != Cards.red(b) }
    fun capacity(destination: Int): Int {
        val columns = state.columns.indices.count { state.columns[it].isEmpty() && it != destination }
        return (state.cells.count { it == null } + 1) * (1 shl columns)
    }
    fun canMove(move: CardMove): Boolean {
        val (from, to) = move
        if (from.area == to.area && from.index == to.index) return false
        val run = cards(from)
        if (!ordered(run)) return false
        return when (to.area) {
            Area.CELL -> to.index in 0..3 && state.cells[to.index] == null && run.size == 1
            Area.FOUNDATION -> to.index in 0..3 && run.size == 1 && Cards.suit(run[0]) == to.index && Cards.rank(run[0]) == state.foundations[to.index] + 1
            Area.COLUMN -> to.index in 0..7 && run.size <= capacity(to.index) && state.columns[to.index].lastOrNull().let { top -> top == null || Cards.rank(top) == Cards.rank(run[0]) + 1 && Cards.red(top) != Cards.red(run[0]) }
        }
    }
    private fun remember(before: FreeCellState) {
        past.addLast(before)
        if (past.size > 200) past.removeFirst()
        future.clear()
    }
    private fun apply(move: CardMove) {
        val cards = cards(move.from)
        val columns = state.columns.map { it.toMutableList() }
        val cells = state.cells.toMutableList()
        val foundations = state.foundations.toMutableList()
        if (move.from.area == Area.COLUMN) repeat(cards.size) { columns[move.from.index].removeAt(columns[move.from.index].lastIndex) } else cells[move.from.index] = null
        when (move.to.area) {
            Area.COLUMN -> columns[move.to.index].addAll(cards)
            Area.CELL -> cells[move.to.index] = cards.single()
            Area.FOUNDATION -> foundations[move.to.index]++
        }
        state = state.copy(columns = columns.map { it.toList() }, cells = cells.toList(), foundations = foundations.toList(), moves = state.moves + 1)
    }
    fun move(move: CardMove): Boolean {
        if (!canMove(move)) return false
        remember(state)
        apply(move)
        return true
    }
    fun undo(): Boolean { if (!canUndo) return false; future.addLast(state); state = past.removeLast(); return true }
    fun redo(): Boolean { if (!canRedo) return false; past.addLast(state); state = future.removeLast(); return true }
    fun home(position: Position): CardMove? = cards(position).singleOrNull()?.let { CardMove(position, Position(Area.FOUNDATION, Cards.suit(it))) }?.takeIf(::canMove)
    private fun exposed() = state.columns.indices.mapNotNull { c -> state.columns[c].lastIndex.takeIf { it >= 0 }?.let { Position(Area.COLUMN, c, it) } } + state.cells.indices.filter { state.cells[it] != null }.map { Position(Area.CELL, it) }
    private fun safe(card: Int): Boolean {
        val rank = Cards.rank(card)
        return rank <= 2 || state.foundations.indices.all { suit ->
            if (suit == Cards.suit(card)) true else state.foundations[suit] >= rank - if (suit % 2 != Cards.suit(card) % 2) 1 else 2
        }
    }
    /** Only conservative safe moves, on explicit request; the entire batch is one Undo step. */
    fun safeHome(): Int {
        val before = state
        var count = 0
        while (true) {
            val move = exposed().firstNotNullOfOrNull { p -> home(p)?.takeIf { safe(cards(p).single()) } } ?: break
            apply(move); count++
        }
        if (count > 0) remember(before)
        return count
    }
    /** A legal-move suggestion, not a solver or a solvability claim. */
    fun hint(): CardMove? {
        exposed().firstNotNullOfOrNull(::home)?.let { return it }
        for (c in 0..7) for (row in state.columns[c].indices) for (dest in 0..7) {
            if (row == 0 && state.columns[dest].isEmpty()) continue // Merely renaming an entire column is not a useful hint.
            val move = CardMove(Position(Area.COLUMN, c, row), Position(Area.COLUMN, dest))
            if (canMove(move)) return move
        }
        for (from in exposed().filter { it.area == Area.CELL }) for (dest in 0..7) {
            val move = CardMove(from, Position(Area.COLUMN, dest)); if (canMove(move)) return move
        }
        val cell = state.cells.indexOfFirst { it == null }
        return if (cell >= 0) exposed().firstOrNull { it.area == Area.COLUMN }?.let { CardMove(it, Position(Area.CELL, cell)) } else null
    }
    fun save(): String = (listOf("session1", state.encode(), past.size.toString()) + past.map { it.encode() } + listOf(future.size.toString()) + future.map { it.encode() }).joinToString("\n")
    companion object {
        fun restore(saved: String): FreeCellGame? = try {
            require(saved.length <= 250000)
            val lines = saved.split('\n'); require(lines[0] == "session1")
            val current = requireNotNull(FreeCellState.decode(lines[1]))
            val game = FreeCellGame(current)
            val n = lines[2].toInt(); require(n in 0..200)
            val redo = lines[3 + n].toInt(); require(redo in 0..200 && n + redo <= 200 && lines.size == 4 + n + redo)
            for (i in 0 until n) game.past.addLast(requireNotNull(FreeCellState.decode(lines[3 + i])).also { require(it.seed == current.seed) })
            for (i in 0 until redo) game.future.addLast(requireNotNull(FreeCellState.decode(lines[4 + n + i])).also { require(it.seed == current.seed) })
            game
        } catch (_: IllegalArgumentException) { null } catch (_: IndexOutOfBoundsException) { null }
    }
}
