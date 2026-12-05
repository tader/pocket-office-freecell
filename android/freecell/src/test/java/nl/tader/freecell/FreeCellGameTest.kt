package nl.tader.freecell

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

class FreeCellGameTest {
    private fun board(columns: List<List<Int>>, cells: List<Int?> = List(4) { null }, foundations: List<Int> = List(4) { 0 }): FreeCellState {
        val foundationCards = foundations.flatMapIndexed { s, n -> (0 until n).map { s * 13 + it } }
        val used = columns.flatten() + cells.filterNotNull() + foundationCards
        val result = columns.map { it.toMutableList() }
        result[7].addAll((0..51).filter { it !in used })
        return FreeCellState(1, result, cells, foundations).also { assertTrue(it.valid()) }
    }
    private fun columns() = listOf(listOf(5, 17, 29), listOf(19), listOf(8), listOf(9), listOf(10), listOf(11), listOf(12), emptyList())
    @Test fun dealsAreReproducibleAndContainExactlyOneDeck() {
        for (seed in 1..100) {
            val state = FreeCellState.deal(seed)
            assertEquals(state, FreeCellState.deal(seed)); assertTrue(state.valid())
            assertEquals(listOf(7, 7, 7, 7, 6, 6, 6, 6), state.columns.map { it.size })
        }
        assertNotEquals(FreeCellState.deal(1), FreeCellState.deal(2))
    }
    @Test fun alternatingRunsMoveOntoTheNextHigherOppositeColour() {
        val game = FreeCellGame(board(columns()))
        assertTrue(game.move(CardMove(Position(Area.COLUMN, 0), Position(Area.COLUMN, 1))))
        assertEquals(listOf(19, 5, 17, 29), game.state.columns[1]); assertTrue(game.state.valid())
    }
    @Test fun insufficientFreeCellsRejectASequenceWithoutMutatingAnything() {
        val state = board(columns(), listOf(0, 13, 26, 39)); val game = FreeCellGame(state)
        assertFalse(game.move(CardMove(Position(Area.COLUMN, 0), Position(Area.COLUMN, 1))))
        assertEquals(state, game.state); assertFalse(game.canUndo)
    }
    @Test fun emptyDestinationIsNotAvailableAsTemporaryStorage() {
        val cols = columns().toMutableList().apply { set(1, emptyList()) }
        val game = FreeCellGame(board(cols, listOf(0, 13, 26, null)))
        assertEquals(2, game.capacity(1))
        assertFalse(game.move(CardMove(Position(Area.COLUMN, 0), Position(Area.COLUMN, 1))))
    }
    @Test fun anotherEmptyColumnDoublesCapacity() {
        val cols = columns().toMutableList().apply { set(1, emptyList()); set(2, emptyList()) }
        val game = FreeCellGame(board(cols, listOf(0, 13, 26, null)))
        assertEquals(4, game.capacity(1)); assertTrue(game.move(CardMove(Position(Area.COLUMN, 0), Position(Area.COLUMN, 1))))
    }
    @Test fun cellsHoldOnlyOneExposedCard() {
        val game = FreeCellGame(FreeCellState.deal(5)); val top = Position(Area.COLUMN, 0, 6)
        assertFalse(game.move(CardMove(Position(Area.COLUMN, 0, 5), Position(Area.CELL, 0))))
        assertTrue(game.move(CardMove(top, Position(Area.CELL, 0))))
        assertFalse(game.move(CardMove(Position(Area.COLUMN, 1, 6), Position(Area.CELL, 0))))
        assertTrue(game.state.valid())
    }
    @Test fun foundationsEnforceSuitAndRankAndDoNotAllowTakingCardsBack() {
        val game = FreeCellGame(board(listOf(listOf(0), listOf(1), listOf(13), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())))
        assertFalse(game.move(CardMove(Position(Area.COLUMN, 1), Position(Area.FOUNDATION, 0))))
        assertFalse(game.move(CardMove(Position(Area.COLUMN, 0), Position(Area.FOUNDATION, 1))))
        assertTrue(game.move(CardMove(Position(Area.COLUMN, 0), Position(Area.FOUNDATION, 0))))
        assertTrue(game.move(CardMove(Position(Area.COLUMN, 1), Position(Area.FOUNDATION, 0))))
        assertFalse(game.move(CardMove(Position(Area.FOUNDATION, 0), Position(Area.COLUMN, 0))))
    }
    @Test fun invalidSameColumnOutOfRangeAndUnorderedMovesAreRejected() {
        val game = FreeCellGame(FreeCellState.deal(4))
        assertFalse(game.canMove(CardMove(Position(Area.COLUMN, 0, 6), Position(Area.COLUMN, 0))))
        assertFalse(game.canMove(CardMove(Position(Area.COLUMN, -1), Position(Area.CELL, 0))))
        assertFalse(game.canMove(CardMove(Position(Area.CELL, 9), Position(Area.COLUMN, 0))))
        assertFalse(game.canMove(CardMove(Position(Area.COLUMN, 0, 6), Position(Area.COLUMN, 8))))
        assertFalse(game.ordered(listOf(5, 4))); assertFalse(game.ordered(listOf(5, 16)))
    }
    @Test fun safeHomeDoesNotSendAnUnsafeHighCardAway() {
        val game = FreeCellGame(board(listOf(listOf(3), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()), foundations = listOf(3, 0, 0, 0)))
        val before = game.state; game.safeHome()
        assertEquals(3, game.state.foundations[0]); assertTrue(game.state.valid())
        if (game.canUndo) { game.undo(); assertEquals(before, game.state) }
    }
    @Test fun winningSafeHomeBatchIsOneUndoStepAndCanBeRedone() {
        val state = board(listOf(listOf(12), listOf(25), listOf(38), listOf(51), emptyList(), emptyList(), emptyList(), emptyList()), foundations = List(4) { 12 })
        val game = FreeCellGame(state)
        assertEquals(4, game.safeHome()); assertTrue(game.state.won); assertEquals(4, game.state.moves)
        assertTrue(game.undo()); assertEquals(state, game.state); assertFalse(game.canUndo)
        assertTrue(game.redo()); assertTrue(game.state.won)
    }
    @Test fun savedSessionsKeepUndoAndRedoAndRejectCorruption() {
        val game = FreeCellGame(FreeCellState.deal(7)); val initial = game.state
        game.move(CardMove(Position(Area.COLUMN, 0, 6), Position(Area.CELL, 0))); game.undo()
        val restored = requireNotNull(FreeCellGame.restore(game.save()))
        assertEquals(initial, restored.state); assertTrue(restored.canRedo); restored.redo(); assertTrue(restored.canUndo)
        assertNull(FreeCellGame.restore("garbage")); assertNull(FreeCellGame.restore("session1\n")); assertNull(FreeCellGame.restore(game.save().replace("session1", "session99")))
        assertNull(FreeCellState.decode(initial.encode().replace("fc1", "fc99")))
    }
    @Test fun duplicateMissingOrInvalidCardsAreNotRestored() {
        val state = FreeCellState.deal(8)
        val bad = state.copy(cells = listOf(state.columns[0][0], null, null, null))
        assertFalse(bad.valid()); assertNull(FreeCellState.decode(bad.encode()))
        assertNull(FreeCellState.decode(state.encode().replace("|-1,-1,-1,-1|", "|-2,-1,-1,-1|")))
    }
    @Test fun aNewMoveAfterUndoClearsRedo() {
        val game = FreeCellGame(FreeCellState.deal(3))
        game.move(CardMove(Position(Area.COLUMN, 0, 6), Position(Area.CELL, 0))); game.undo()
        game.move(CardMove(Position(Area.COLUMN, 0, 6), Position(Area.CELL, 1))); assertFalse(game.canRedo)
    }
    @Test fun legalMoveExplorationPreservesTheDeckAndUndoRestoresEveryCard() {
        val game = FreeCellGame(FreeCellState.deal(23)); val initial = game.state; val random = Random(5)
        repeat(100) {
            val sources = game.state.columns.flatMapIndexed { c, cards -> cards.indices.map { Position(Area.COLUMN, c, it) } } + (0..3).map { Position(Area.CELL, it) }
            val destinations = (0..7).map { Position(Area.COLUMN, it) } + (0..3).flatMap { listOf(Position(Area.CELL, it), Position(Area.FOUNDATION, it)) }
            val legal = sources.flatMap { from -> destinations.map { CardMove(from, it) } }.filter(game::canMove)
            if (legal.isNotEmpty()) assertTrue(game.move(legal[random.nextInt(legal.size)]))
            assertTrue(game.state.valid())
            game.hint()?.let { assertTrue(game.canMove(it)) }
        }
        while (game.canUndo) game.undo()
        assertEquals(initial, game.state)
    }
    @Test fun boundedHistoryCanBeSavedAndRestoredAfterMoreThanTwoHundredMoves() {
        val game = FreeCellGame(FreeCellState.deal(12))
        game.move(CardMove(Position(Area.COLUMN, 0, 6), Position(Area.CELL, 0)))
        repeat(249) { n -> game.move(CardMove(Position(Area.CELL, n % 2), Position(Area.CELL, 1 - n % 2))) }
        val restored = requireNotNull(FreeCellGame.restore(game.save()))
        var undos = 0
        while (restored.undo()) undos++
        assertEquals(200, undos); assertEquals(50, restored.state.moves); assertTrue(restored.state.valid())
    }

}
