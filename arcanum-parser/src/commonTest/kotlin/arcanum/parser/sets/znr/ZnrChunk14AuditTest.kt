package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ZNR chunk 14: the two cards an audit doubted (Fissure Wizard, basic Forest). Invented names, the real cards' oracle text. */
class ZnrChunk14AuditTest {
    // CR 603.5, 608.2d: "you may discard a card. If you do, draw a card": the discard is optional (Step.Pay is not mandatory) and the draw
    // happens only if it was paid. Audit (missing may) was a false alarm.
    @Test
    fun riftSpellslinger() = card(name = "Rift Spellslinger", cost = "{1}{R}", type = "Creature — Goblin Wizard", pt = "2/1", text = """
        When this creature enters, you may discard a card. If you do, draw a card.
    """) parsesTo abilities(
        triggered(entersSelf, Step.Pay(cost(discardACard), payer = Players.You, mandatory = false, bind = "paid"), ifThen(Condition.Did("paid"), draw(1))),
    )

    // CR 305.6: a basic land's mana ability is intrinsic to its land type, not printed: the reminder text reads as nothing and the engine
    // grants {T}: Add {G} from the Forest subtype
    @Test
    fun verdantHomestead() = card(name = "Verdant Homestead", cost = null, type = "Basic Land — Forest", text = """
        ({T}: Add {G}.)
    """) parsesTo abilities()
}
