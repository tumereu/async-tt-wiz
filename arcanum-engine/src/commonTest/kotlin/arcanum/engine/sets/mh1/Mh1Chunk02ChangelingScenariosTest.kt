package arcanum.engine.sets.mh1

import arcanum.api.Subtype
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/** MH1 chunk 02, played: a spell cheaper per creature type among your creatures (a changeling has every type, so only the cap stops it),
 * a legend that makes spells of a chosen type cheaper in coloured mana only, and a changeling that taxes targeting of you or your permanents. */
class Mh1Chunk02ChangelingScenariosTest {
    private val valiant = Cards.invent("Stalwart Shapeshifter", "{5}{W}{W}", "Creature — Shapeshifter", """
        This spell costs {1} less to cast for each creature type among creatures you control. This effect can't reduce the amount of mana this spell costs by more than {5}.
        Changeling (This card is every creature type.)
        Double strike
    """, "3/3")
    private val morophon = Cards.invent("Boundless Mimic", "{7}", "Legendary Creature — Shapeshifter", """
        Changeling (This card is every creature type.)
        As this creature enters, choose a creature type.
        Spells of the chosen type you cast cost {W}{U}{B}{R}{G} less to cast. This effect reduces only the amount of colored mana you pay.
        Other creatures you control of the chosen type get +1/+1.
    """, "6/6")
    private val mariner = Cards.invent("Wary Shifter", "{W}{U}", "Creature — Shapeshifter", """
        Changeling (This card is every creature type.)
        Whenever you or a permanent you control becomes the target of a spell or ability an opponent controls, counter that spell or ability unless its controller pays {1}.
    """, "2/2")
    private val bear = Cards.invent("Mh1c2 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Mh1c2 Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val shock = Cards.invent("Mh1c2 Shock", "{R}", "Instant", "Mh1c2 Shock deals 2 damage to any target.")

    // CR 601.2f, 118.7a: a Bear and an Ogre are two creature types, so {2} less: {3}{W}{W} remain
    @Test
    fun twoCreatureTypesReduceTheCostByTwo() = scenario {
        alice.battlefield(bear, ogre, "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(valiant)
        alice.casts(valiant)
        allPass()
        expect { valiant.zone shouldBe Zone.Battlefield }
    }

    // CR 702.73a, 205.3m, 601.2f: a changeling is every creature type, but the reduction stops at {5}, leaving {W}{W}
    @Test
    fun aChangelingReducesByAtMostFive() = scenario {
        alice.battlefield(mariner, "Plains", "Plains")
        alice.hand(valiant)
        alice.casts(valiant)
        allPass()
        expect { valiant.zone shouldBe Zone.Battlefield }
    }

    // CR 614.12, 607.2d, 601.2f, 118.7: the chosen type's spells lose only their coloured {G}, the generic {1} stays; 613.4c: +1/+1 for others
    @Test
    fun chosenTypeSpellsCostLessColoredManaOnly() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(morophon, bear)
        alice.casts(morophon)
        allPass()
        decision<Decision.ChooseSubtype>()
        alice.answers(Answer.SubtypeChoice(Subtype("Bear")))
        alice.casts(bear)
        allPass()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.power shouldBe 3
            morophon.power shouldBe 6
        }
    }

    // CR 115.10, 118.12, 603.2: a permanent that has changeling is itself one "you control": targeting it is countered unless paid; 3 players
    @Test
    fun targetingTheChangelingItselfIsCounteredUnlessPaid() = scenario(players = 3) {
        alice.battlefield(mariner)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(shock)
        turn(number = 2, active = bob)
        bob.casts(shock, target = mariner, paying = listOf("Mountain"))
        playOut(may = false)
        expect {
            mariner.view.obj?.damage shouldBe 0
            shock.zone shouldBe Zone.Graveyard
        }
    }
}
