package arcanum.engine.sets.khm

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.Ecl.bolt
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertTrue

/** KHM fixes: "another" in a dies trigger never offers the dead card itself, ... */
class KhmFixesScenariosTest {
    private val marshal = Cards.invent("Khmfx Gleaming Marshal", "{1}{W}{W}", "Creature — Angel Warrior",
        "Flying\nWhen this creature enters or dies, you may exile another creature card from your graveyard. When you do, put a +1/+1 counter on each creature you control other than this creature that shares a creature type with the exiled card.", "3/3")
    private val devotee = Cards.invent("Khmfx Grove Devotee", "{1}{B}{G}", "Creature — Elf Warrior",
        "When this creature dies, return another target Elf card from your graveyard to your hand.", "3/2")
    private val warrior = Cards.invent("Khmfx Shield Warrior", "{1}{W}", "Creature — Human Warrior", "", "2/2")
    private val elf = Cards.invent("Khmfx Moss Elf", "{G}", "Creature — Elf", "", "1/1")

    // CR 400.7, 603.10a: the dies trigger's "another creature card from your graveyard" is any card but the one this creature became
    @Test
    fun marshalDyingCantExileItself() = scenario {
        alice.battlefield("Mountain", marshal, warrior)
        alice.graveyard(elf)
        alice.hand(bolt)
        alice.casts(bolt, target = marshal)
        resolveAll()
        answer(Answer.YesNo(true))
        // the Elf is the only other creature card, so nothing is left to choose
        assertTrue(pending !is Decision.ChooseObjects, "$pending")
        resolveAll()
        expect {
            alice.exile has elf
            alice.graveyard has marshal
        }
    }

    // CR 400.7, 603.10a, 115.1: "another target Elf card from your graveyard" can't target the card this creature became
    @Test
    fun devoteeDyingCantReturnItself() = scenario {
        alice.battlefield("Mountain", devotee)
        alice.hand(bolt)
        alice.casts(bolt, target = devotee)
        resolveAll()
        expect {
            alice.graveyard has devotee
            alice.hand.size shouldBe 0
        }
    }

    private val reflection = Cards.invent("Khmfx Glass Omen", "{1}{U}", "Instant", """
        Choose target nonlegendary creature. The next time one or more creatures or planeswalkers enter this turn, they enter as copies of the chosen creature.
        Foretell {U} (During your turn, you may pay {2} and exile this card from your hand face down. Cast it on a later turn for its foretell cost.)
    """)
    private val bear = Cards.invent("Khmfx Plain Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Khmfx Plain Ogre", "{2}{G}", "Creature — Ogre", "", "4/4")

    // CR 608.2h, 707.2: the chosen creature has left the battlefield before the next creature enters: it still enters as a copy of the
    // chosen creature as it last existed
    @Test
    fun reflectionCopiesTheChosenCreatureAsItLastExisted() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(bear, "Island", "Island", "Mountain")
        bob.battlefield("Forest", "Forest", "Forest")
        alice.hand(reflection, bolt)
        bob.hand(ogre)
        alice.casts(reflection, target = bear)
        allPass()
        bob.casts(ogre)
        bob.passes()
        carol.passes()
        alice.casts(bolt, target = bear)
        allPass()
        expect { alice.graveyard has bear }
        allPass()
        expect {
            ogre.power shouldBe 2
            ogre.subtypes shouldBe listOf(arcanum.api.Subtype("Bear"))
            ogre.controller shouldBe bob.id
        }
    }
}
