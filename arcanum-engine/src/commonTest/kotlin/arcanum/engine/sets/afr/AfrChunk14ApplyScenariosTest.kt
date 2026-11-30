package arcanum.engine.sets.afr

import arcanum.api.CardDefinition
import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.PredefinedTokens
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertTrue

/** AFR chunk 14: a creature that gains keywords when it enters only if Treasure mana was spent to cast it. */
class AfrChunk14ApplyScenariosTest {
    private val mercenary = Cards.invent("Opportune Mercenary", "{R}", "Creature — Dragon Warrior",
        "When this creature enters, if mana from a Treasure was spent to cast it, it gains first strike and haste until end of turn.", "4/3")
    private val treasure = Cards.define("Afr14 Treasure Proxy", CardDefinition(Layout.Normal, listOf(PredefinedTokens.face("Treasure")!!.copy(name = "Afr14 Treasure Proxy"))))

    // CR 106.3, 603.4: Treasure mana was spent on the spell that became this permanent
    @Test
    fun treasureManaGivesFirstStrikeAndHaste() = scenario {
        alice.battlefield(treasure)
        alice.hand(mercenary)
        alice.activates(treasure, color = Color.Red)
        alice.casts(mercenary)
        resolveAll()
        expect { mercenary hasKeyword Keyword.FirstStrike.kind; mercenary hasKeyword Keyword.Haste.kind }
    }

    // CR 603.4: without Treasure mana the condition fails
    @Test
    fun landManaGivesNothing() = scenario {
        alice.battlefield("Mountain")
        alice.hand(mercenary)
        alice.casts(mercenary)
        resolveAll()
        expect { assertTrue(!mercenary.view.characteristics!!.hasKeyword(Keyword.Haste.kind), "no haste") }
    }
}
