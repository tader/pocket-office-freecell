package nl.tader.freecell

import android.text.InputType
import android.view.*
import android.view.accessibility.*
import android.widget.*
import nl.tader.toolkit.*

class FreeCellApp : EpocApp {
    override val name = "FreeCell"
    override fun create(host: EpocHost): View {
        val workspace = FreeCellWorkspace(host)
        host.commands(emptyList())
        return host.shell(name, workspace, workspace.railCommands(), workspace)
    }
}

internal class FreeCellWorkspace(private val host: EpocHost) : LinearLayout(host.activity), EpocCommandProvider, EpocStatusProvider {
    private val preferences = context.getSharedPreferences("freecell", 0)
    private val saved = preferences.getString("session", null)
    internal var game = saved?.let(FreeCellGame::restore) ?: FreeCellGame(FreeCellState.deal(nextSeed())); private set
    internal var selected: Position? = null; private set
    internal var cursor = Position(Area.COLUMN, 0, game.state.columns[0].lastIndex.coerceAtLeast(0)); private set
    internal var suggested: CardMove? = null; private set
    private var notice = if (saved != null && FreeCellGame.restore(saved) == null) t("Opgeslagen spel kon niet worden hersteld; nieuw spel gestart.", "Saved game could not be restored; started a new deal.") else ""
    private val footer = TextView(context)
    internal val board = FreeCellBoard(this)
    init {
        orientation = VERTICAL
        val scroll = ScrollView(context).apply { isFillViewport = true; addView(board, LayoutParams(-1, -2)) }
        addView(scroll, LayoutParams(-1, 0, 1f))
        addView(footer, LayoutParams(-1, dp(30)))
        footer.apply { textSize = 12f; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), 0, dp(8), 0); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; isFocusable = false }
        UiStyle.watch(this, "freecell-theme") { setBackgroundColor(UiStyle.current().paper); footer.setTextColor(UiStyle.current().ink); footer.setBackgroundColor(UiStyle.current().surface); board.invalidate() }
        Ui.watch(this, "freecell-language") { refresh(false, false) }
        refresh()
    }
    internal fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()
    internal fun t(nl: String, en: String) = UiStyle.label(en, nl)
    private fun nextSeed() = kotlin.random.Random.nextInt(1, Int.MAX_VALUE)
    override fun onAttachedToWindow() { super.onAttachedToWindow(); board.requestFocus() }
    internal fun location(p: Position): String = when (p.area) {
        Area.COLUMN -> t("Kolom", "Column") + " ${p.index + 1}"
        Area.CELL -> t("Vrij vak", "Free cell") + " ${('A'.code + p.index).toChar()}"
        Area.FOUNDATION -> t("Speelstapel", "Foundation") + " ${Cards.suitLabel(p.index)}"
    }
    internal fun describe(p: Position): String {
        val cards = game.cards(p)
        return location(p) + if (p.area == Area.FOUNDATION) " ${game.state.foundations[p.index]}/13" else if (cards.isEmpty()) " · " + t("Leeg", "Empty") else " · " + Cards.label(cards.first()) + if (cards.size > 1) " · ${cards.size} " + t("kaarten", "cards") else ""
    }
    private fun refresh(save: Boolean = true, commands: Boolean = true) {
        if (save) preferences.edit().putString("session", game.save()).apply()
        footer.text = when {
            game.state.won -> t("Gewonnen! Alle 52 kaarten zijn opgeruimd.", "You won! All 52 cards are home.")
            notice.isNotEmpty() -> notice
            selected != null -> describe(selected!!) + " · " + t("Kies een bestemming · Esc annuleert", "Choose a destination · Esc cancels")
            else -> t("Spel", "Deal") + " ${game.state.seed} · ${game.state.moves} " + t("zetten", "moves") + " · " + t("Pijlen + Enter · H voor hint", "Arrows + Enter · H for hint")
        }
        footer.contentDescription = footer.text
        board.requestLayout(); board.invalidate(); board.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        if (commands) NativeToolbar.refresh(this)
    }
    internal fun activate(position: Position) {
        cursor = position
        val source = selected
        if (source != null) {
            if (source == position) { selected = null; suggested = null; notice = ""; refresh(false); return }
            if (game.move(CardMove(source, position))) {
                selected = null; suggested = null; notice = ""
                if (position.area == Area.COLUMN) cursor = position.copy(row = game.state.columns[position.index].lastIndex.coerceAtLeast(0))
                refresh()
                if (game.state.won) board.announceForAccessibility(footer.text)
            } else {
                notice = t("Deze zet is niet toegestaan. Kies een ander vak of druk Esc.", "That move is not legal. Choose another destination or press Esc.")
                board.announceForAccessibility(notice); refresh(false)
            }
        } else {
            val cards = game.cards(position)
            if (game.ordered(cards)) { selected = position; suggested = null; notice = "" }
            else if (cards.isNotEmpty()) notice = t("Kies één vrije kaart of een dalende reeks in afwisselende kleuren.", "Choose an exposed card or a descending run in alternating colours.")
            refresh(false)
        }
    }
    internal fun pick(position: Position): Boolean {
        if (!game.ordered(game.cards(position))) return false
        selected = position; cursor = position; suggested = null; notice = ""; refresh(false); return true
    }
    internal fun cancel() { if (cursor.area == Area.COLUMN) cursor = cursor.copy(row = cursor.row.coerceIn(0, game.state.columns[cursor.index].lastIndex.coerceAtLeast(0))); selected = null; suggested = null; notice = ""; refresh(false) }
    internal fun undo() { if (game.undo()) { cancel(); refresh() } }
    internal fun redo() { if (game.redo()) { cancel(); refresh() } }
    internal fun hint() {
        selected = null; suggested = game.hint()
        notice = suggested?.let { "${Cards.label(game.cards(it.from).first())}: ${location(it.from)} → ${location(it.to)}" } ?: t("Geen voortgangszet gevonden. Probeer Ongedaan maken.", "No progress move found. Try Undo.")
        suggested?.let { cursor = it.from }; refresh(false); board.announceForAccessibility(notice); board.revealCursor()
    }
    internal fun home() {
        val source = selected ?: cursor
        val move = game.home(source)
        if (move != null && game.move(move)) { cancel(); refresh() } else { notice = t("Deze kaart kan nog niet naar een speelstapel.", "This card cannot go to a foundation yet."); refresh(false) }
    }
    private fun safeHome() { val count = game.safeHome(); cancel(); if (count == 0) notice = t("Er zijn geen veilige kaarten om op te ruimen.", "No safe cards can go home yet."); refresh() }
    private fun start(seed: Int) { game = FreeCellGame(FreeCellState.deal(seed)); cursor = Position(Area.COLUMN, 0, game.state.columns[0].lastIndex); cancel(); refresh(); board.requestFocus() }
    private fun confirm(restart: Boolean) {
        val action = { start(if (restart) game.state.seed else nextSeed()) }
        if (game.state.moves == 0 || game.state.won) { action(); return }
        EpocDialogBuilder(context).titleUi { if (restart) t("Spel opnieuw delen?", "Restart this deal?") else t("Nieuw spel?", "New deal?") }
            .messageUi { t("De huidige voortgang wordt vervangen.", "This replaces your current progress.") }
            .negativeUi("Annuleren", null).positiveUi("OK") { _, _ -> action() }.showUi()
    }
    private fun chooseDeal() {
        val field = EditText(context).apply { inputType = InputType.TYPE_CLASS_NUMBER; setSingleLine(true); setText(game.state.seed.toString()); selectAll(); contentDescription = t("Spelnummer", "Deal number"); UiStyle.bindText(this) }
        val dialog = EpocDialogBuilder(context).titleUi { t("Spelnummer (1–2147483647)", "Deal number (1–2147483647)") }.setView(field).negativeUi("Annuleren", null).positiveUi("OK", null).showUi()
        dialog.getButton(-1).setOnClickListener {
            val seed = field.text.toString().toIntOrNull()
            if (seed == null || seed <= 0) field.error = t("Voer een geldig positief spelnummer in.", "Enter a valid positive deal number.") else {
                dialog.dismiss()
                if (game.state.moves > 0 && !game.state.won) EpocDialogBuilder(context).titleUi { t("Huidig spel vervangen?", "Replace the current deal?") }.negativeUi("Annuleren", null).positiveUi("OK") { _, _ -> start(seed) }.showUi() else start(seed)
            }
        }
    }
    private fun help() {
        EpocDialogBuilder(context).titleUi { "FreeCell" }.messageUi {
            t("Bouw kolommen aflopend in afwisselende kleuren. Elk vrij vak bewaart één kaart. Bouw de vier speelstapels per kleur van aas tot koning. Reeksen mogen alleen verplaatst worden als vrije vakken en lege kolommen genoeg tijdelijke ruimte bieden.\n\nTik een kaart/reeks en daarna de bestemming, of sleep. Pijlen: cursor; Enter/Spatie: kiezen/plaatsen; 1–8: kolom; A–D: vrij vak; F: kaart naar speelstapel; H: hint; Esc: annuleren. Ctrl+Z/Y: ongedaan/opnieuw; Ctrl+N: nieuw spel; Ctrl+R: opnieuw delen; Ctrl+H: veilig opruimen.\n\nSpel en maximaal 200 ongedaan-stappen worden automatisch bewaard. Spelnummers gebruiken de eigen Pocket Office-verdeling; ze komen niet overeen met Microsoft-spelnummers.",
              "Build columns down in alternating colours. Each free cell holds one card. Build the four foundations by suit from Ace to King. Runs may move only when free cells and empty columns provide enough temporary space.\n\nTap a card/run, then its destination, or drag. Arrows: cursor; Enter/Space: pick/place; 1–8: column; A–D: free cell; F: card to foundation; H: hint; Esc: cancel. Ctrl+Z/Y: undo/redo; Ctrl+N: new deal; Ctrl+R: restart; Ctrl+H: safe home.\n\nYour game and up to 200 undo steps save automatically. Deal numbers use Pocket Office's own shuffle; they do not match Microsoft deal numbers.")
        }.positiveUi("Sluiten", null).showUi()
    }
    private fun command(nl: String, en: String, id: String, group: String, key: Int = 0, shortcut: String? = null, enabled: () -> Boolean = { true }, action: () -> Unit) = EpocCommand(t(nl, en), group = group, id = "freecell.$id", shortcutKey = key, shortcutLabel = shortcut, enabledNow = enabled, action = action)
    override fun menuOrder() = listOf("Bestand", "Bewerken", "Extra")
    override fun menuCommands() = listOf(
        command("Nieuw spel", "New game", "new", "Bestand", KeyEvent.KEYCODE_N, "Ctrl+N") { confirm(false) },
        command("Opnieuw delen", "Restart deal", "restart", "Bestand", KeyEvent.KEYCODE_R, "Ctrl+R") { confirm(true) },
        command("Spel kiezen…", "Choose deal…", "deal", "Bestand", KeyEvent.KEYCODE_D, "Ctrl+D") { chooseDeal() },
        command("Ongedaan maken", "Undo", "undo", "Bewerken", KeyEvent.KEYCODE_Z, "Ctrl+Z", { game.canUndo }) { undo() },
        command("Opnieuw uitvoeren", "Redo", "redo", "Bewerken", KeyEvent.KEYCODE_Y, "Ctrl+Y", { game.canRedo }) { redo() },
        command("Hint", "Hint", "hint", "Extra", shortcut = "H", enabled = { !game.state.won }) { hint() },
        command("Veilig opruimen", "Safe home", "home", "Extra", KeyEvent.KEYCODE_H, "Ctrl+H", { !game.state.won }) { safeHome() },
        command("Spelregels", "How to play", "help", "Extra", shortcut = "F1") { help() })
    fun railCommands() = menuCommands().filter { it.id in setOf("freecell.new", "freecell.undo", "freecell.hint") }
    override fun statusText(): CharSequence = "FreeCell · ${t("Spel", "Deal")} ${game.state.seed}\n${game.state.moves} ${t("zetten", "moves")} · ${game.state.foundations.sum()}/52\n${footer.text}"
    internal fun key(code: Int, event: KeyEvent): Boolean {
        if (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return false
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val step = if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                val index = if (cursor.area == Area.COLUMN) cursor.index else if (cursor.area == Area.CELL) cursor.index else cursor.index + 4
                val next = (index + step + 8) % 8
                cursor = if (cursor.area == Area.COLUMN) Position(Area.COLUMN, next, game.state.columns[next].lastIndex.coerceAtLeast(0)) else if (next < 4) Position(Area.CELL, next) else Position(Area.FOUNDATION, next - 4)
            }
            KeyEvent.KEYCODE_DPAD_UP -> cursor = if (cursor.area != Area.COLUMN) cursor else if (cursor.row > 0) cursor.copy(row = cursor.row - 1) else if (cursor.index < 4) Position(Area.CELL, cursor.index) else Position(Area.FOUNDATION, cursor.index - 4)
            KeyEvent.KEYCODE_DPAD_DOWN -> cursor = if (cursor.area != Area.COLUMN) { val c = if (cursor.area == Area.CELL) cursor.index else cursor.index + 4; Position(Area.COLUMN, c, 0) } else cursor.copy(row = (cursor.row + 1).coerceAtMost(game.state.columns[cursor.index].lastIndex.coerceAtLeast(0)))
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_DPAD_CENTER -> if (event.repeatCount == 0) activate(cursor)
            KeyEvent.KEYCODE_ESCAPE -> cancel()
            KeyEvent.KEYCODE_H -> if (event.repeatCount == 0) hint()
            KeyEvent.KEYCODE_F -> if (event.repeatCount == 0) home()
            KeyEvent.KEYCODE_F1 -> if (event.repeatCount == 0) help()
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_8 -> { val c = code - KeyEvent.KEYCODE_1; cursor = Position(Area.COLUMN, c, game.state.columns[c].lastIndex.coerceAtLeast(0)) }
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_D -> cursor = Position(Area.CELL, code - KeyEvent.KEYCODE_A)
            else -> return false
        }
        board.invalidate(); board.revealCursor(); return true
    }
}
