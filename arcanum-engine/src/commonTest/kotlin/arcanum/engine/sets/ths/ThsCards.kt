package arcanum.engine.sets.ths

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario

/** Plain supporting cards shared by the Theros (THS) card scenarios (invented, D15). */
internal object ThsPlain {
    val calf = Cards.invent("Meletian Calf", "{1}{G}", "Creature — Ox", "", "2/2")
    val ogre = Cards.invent("Akrosan Ogre", "{3}{R}", "Creature — Ogre", "", "4/4")
    val behemoth = Cards.invent("Crag Behemoth Ths", "{4}{G}", "Creature — Beast", "", "5/5")
    /** One blue mana symbol (devotion to blue, CR 700.5). */
    val votary = Cards.invent("Shore Votary", "{U}", "Creature — Human Cleric", "", "1/1")
    /** Three blue mana symbols (devotion to blue, CR 700.5). */
    val seal = Cards.invent("Tidebound Seal", "{U}{U}{U}", "Enchantment", "You have no maximum hand size.")
    val salve = Cards.invent("Barkmend Salve", "{G}", "Instant", "Regenerate target creature.")
    val veil = Cards.invent("Veil of Meletia", "{W}", "Instant", "Prevent all damage that would be dealt to target creature this turn.")
    val unmaking = Cards.invent("Plain Unmaking", "{1}{B}", "Instant", "Destroy target creature.")
}

/** Players pass, without further attacks or blocks and dividing damage as suggested, until combat's last step or a decision of another kind. */
internal fun Scenario.fightOut() {
    var guard = 60
    while (state.turn.step != TurnStep.EndOfCombat && guard-- > 0) {
        when {
            pending is Decision.Divide -> divideAsSuggested()
            pending != null -> return
            state.priority.holder == null -> declareNone()
            else -> passPriority()
        }
    }
}
