package nl.tader.freecell.play

import android.os.Bundle
import nl.tader.freecell.FreeCellApp
import nl.tader.toolkit.EpocActivity

/** Optional offline host; the same feature module is also assembled by Pocket Office. */
class FreeCellActivity : EpocActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val game = FreeCellApp()
        apps.add(game)
        open(game)
    }
}
