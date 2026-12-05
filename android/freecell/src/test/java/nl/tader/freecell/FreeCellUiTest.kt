package nl.tader.freecell

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import nl.tader.toolkit.*
import org.junit.Assert.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(sdk = [27])
class FreeCellUiTest {
    private lateinit var activity: EpocActivity
    private lateinit var workspace: FreeCellWorkspace
    @Before fun setup() {
        activity = Robolectric.buildActivity(EpocActivity::class.java).setup().visible().get()
        activity.getSharedPreferences("freecell", 0).edit().clear().commit()
        Ui.setLanguage(activity, "en")
        workspace = FreeCellWorkspace(activity)
        activity.setContentView(workspace)
    }
    @After fun finish() { PopupRegistry.active().reversed().forEach { it.dismiss() }; activity.finish() }
    private fun key(code: Int) = workspace.board.onKeyDown(code, KeyEvent(KeyEvent.ACTION_DOWN, code))
    private fun paint(width: Int = 720, height: Int = 300) {
        workspace.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        workspace.layout(0, 0, width, height)
        workspace.draw(Canvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)))
    }
    @Test fun keyboardSelectionMovesToCellAndUndoRedoAreAvailable() {
        val original = workspace.game.state
        assertTrue(key(KeyEvent.KEYCODE_1)); key(KeyEvent.KEYCODE_ENTER)
        assertNotNull(workspace.selected)
        key(KeyEvent.KEYCODE_A); key(KeyEvent.KEYCODE_ENTER)
        assertEquals(original.columns[0].last(), workspace.game.state.cells[0]); assertEquals(1, workspace.game.state.moves)
        assertTrue(workspace.menuCommands().first { it.id == "freecell.undo" }.enabledNow!!.invoke())
        workspace.undo(); assertEquals(original, workspace.game.state); workspace.redo(); assertEquals(1, workspace.game.state.moves)
    }
    @Test fun cancelAndInvalidMovesDoNotChangeTheGame() {
        val original = workspace.game.state
        key(KeyEvent.KEYCODE_1); key(KeyEvent.KEYCODE_ENTER); key(KeyEvent.KEYCODE_ESCAPE)
        assertNull(workspace.selected); assertEquals(original, workspace.game.state)
        workspace.activate(Position(Area.COLUMN, 0, 6)); workspace.activate(Position(Area.FOUNDATION, (Cards.suit(original.columns[0].last()) + 1) % 4))
        assertEquals(original, workspace.game.state)
    }
    @Test fun activityRecreationResumesTheSameGameAndUndoHistory() {
        key(KeyEvent.KEYCODE_1); key(KeyEvent.KEYCODE_ENTER); key(KeyEvent.KEYCODE_A); key(KeyEvent.KEYCODE_ENTER)
        val restored = FreeCellWorkspace(activity)
        assertEquals(workspace.game.state, restored.game.state); assertTrue(restored.game.canUndo)
    }
    @Test fun hintDoesNotPlayOrChangeTheBoardAndLocalisationKeepsProgress() {
        val original = workspace.game.state; workspace.hint(); assertEquals(original, workspace.game.state)
        Ui.setLanguage(activity, "nl"); assertEquals(original, workspace.game.state)
        assertEquals("Nieuw spel", workspace.menuCommands().first { it.id == "freecell.new" }.label)
        Ui.setLanguage(activity, "en"); assertEquals("New game", workspace.menuCommands().first { it.id == "freecell.new" }.label)
    }
    @Test fun newGameRequiresConfirmationAndCancelKeepsTheSession() {
        key(KeyEvent.KEYCODE_1); key(KeyEvent.KEYCODE_ENTER); key(KeyEvent.KEYCODE_A); key(KeyEvent.KEYCODE_ENTER)
        val original = workspace.game.state
        workspace.menuCommands().first { it.id == "freecell.new" }.action()
        val dialog = PopupRegistry.active().last() as android.app.AlertDialog
        dialog.getButton(-2).performClick(); assertEquals(original, workspace.game.state)
    }
    @Test fun cardTableProvidesActionableAccessibilityNodesAtBothSizes() {
        for ((width, height) in listOf(720 to 300, 360 to 480)) {
            paint(width, height)
            val provider = workspace.board.accessibilityNodeProvider
            val root = requireNotNull(provider.createAccessibilityNodeInfo(View.NO_ID))
            assertTrue(root.childCount >= 60)
            val cell = requireNotNull(provider.createAccessibilityNodeInfo(0))
            assertTrue(cell.isClickable); assertTrue(cell.contentDescription.toString().contains("Free cell"))
            // Four cells, four foundations, then the seven cards in column one.
            assertTrue(provider.performAction(14, AccessibilityNodeInfo.ACTION_CLICK, null))
            assertTrue(provider.performAction(0, AccessibilityNodeInfo.ACTION_CLICK, null))
            assertNotNull(workspace.game.state.cells[0]); workspace.undo()
        }
    }
    @Test fun aFreshDealIsSavedEvenBeforeTheFirstMove() {
        assertEquals(workspace.game.state, FreeCellWorkspace(activity).game.state)
    }

}
