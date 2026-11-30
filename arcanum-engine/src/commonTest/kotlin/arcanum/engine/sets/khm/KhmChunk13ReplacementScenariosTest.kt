package arcanum.engine.sets.khm

import arcanum.api.Subtype
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** KHM chunk 13: "as this enchantment enters, choose a creature type" with a static and a cast trigger. Invented cards with the real cards' oracle text. */
class KhmChunk13ReplacementScenariosTest {
    private val banner = Cards.invent("Khm13 Muster Banner", "{1}{W}", "Enchantment", """
        As this enchantment enters, choose a creature type.
        Creatures you control of the chosen type get +1/+1.
    """)
    private val mirror = Cards.invent("Khm13 Mirror of Littjara", "{4}{U}", "Enchantment", """
        As this enchantment enters, choose a creature type.
        Whenever you cast a spell of the chosen type, copy that spell. (A copy of a permanent spell becomes a token.)
    """)
    private val elf = Cards.invent("Khm13 Glade Elf", "{G}", "Creature — Elf Warrior", "", "1/1")
    private val ogre = Cards.invent("Khm13 Hill Ogre", "{G}", "Creature — Ogre", "", "3/3")

    private fun Scenario.chooseType(name: String) {
        if (pending is Decision.ChooseSubtype) answer(Answer.SubtypeChoice(Subtype(name)))
    }

    // CR 614.12 (chosen as it enters), 613.4c (+1/+1 to creatures of the chosen type only)
    @Test
    fun bannerPumpsOnlyTheChosenType() = scenario {
        alice.battlefield("Plains", "Plains", elf, ogre)
        alice.hand(banner)
        alice.casts(banner)
        resolveAll()
        chooseType("Elf")
        resolveAll()
        expect {
            elf.view.characteristics?.power shouldBe 2
            ogre.view.characteristics?.power shouldBe 3
        }
    }

    // CR 603.2, 707.10, 707.10a: a copy of a creature spell of the chosen type becomes a token; another type is not copied
    @Test
    fun mirrorCopiesOnlySpellsOfTheChosenType() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Forest", "Forest")
        alice.hand(mirror, elf, ogre)
        alice.casts(mirror)
        resolveAll()
        chooseType("Elf")
        resolveAll()
        alice.casts(ogre)
        resolveAll()
        expect { state.battlefield.count { state.obj(it)?.token == true } shouldBe 0 }
        alice.casts(elf)
        resolveAll()
        expect { state.battlefield.count { state.obj(it)?.token == true } shouldBe 1 }
    }
}
