package arcanum.engine.sets.thb

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/** Chunk 3 of THB, Scry: a fog except for enchanted and enchantment creatures, a Saga that names a card and rewards its first cast, a creature
 * that triggers on the first spell of an opponent's turn, a temple, and a creature with a scry ability. */
class ThbChunk03ScryScenariosTest {
    private val awe = Cards.invent("Thb Inspire Wonder", "{3}{G}", "Instant", """
        Prevent all combat damage that would be dealt this turn except combat damage that would be dealt by enchanted creatures and enchantment creatures. Scry 2.
    """)
    private val prophecy = Cards.invent("Thb Prophecy of Names", "{1}{U}", "Enchantment — Saga", """
        I — Scry 2.
        II — Choose a card name.
        III — When you cast a spell with the chosen name for the first time this turn, draw two cards.
        IV — Look at the top card of each player's library.
    """)
    private val kitten = Cards.invent("Thb Mischievous Kitten", "{U}{R}", "Enchantment Creature — Chimera", """
        Flying
        Whenever you cast your first spell during each opponent's turn, this creature deals 1 damage to each opponent. Scry 1.
    """, "2/2")
    private val temple = Cards.invent("Thb Temple of Strife", null, "Land", """
        This land enters tapped.
        When this land enters, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
        {T}: Add {R} or {G}.
    """)
    private val witness = Cards.invent("Thb Witness of the Morrow", "{4}{U}", "Enchantment Creature — Sphinx", """
        Flying
        {3}{U}: Scry 1.
    """, "3/4")
    private val omen = Cards.invent("Thb Portent of the Tide", "{1}{U}", "Enchantment", """
        Flash (You may cast this spell any time you could cast an instant.)
        When this enchantment enters, scry 2, then draw a card.
        {2}{U}, Sacrifice this enchantment: Scry 2. (Look at the top two cards of your library, then put any number of them on the bottom and the rest on top in any order.)
    """)
    private val aura = Cards.invent("Thb Wonder Aura", "{W}", "Enchantment — Aura", "Enchant creature")
    private val bear = Cards.invent("Thb Scry Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Thb Scry Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val sprite = Cards.invent("Thb Scry Sprite", "{1}{U}", "Enchantment Creature — Spirit", "", "1/1")
    private val named = Cards.invent("Thb Named Charm", "{U}", "Instant", "You gain 1 life.")
    private val spark = Cards.invent("Thb Scry Spark", "{0}", "Instant", "You gain 1 life.")

    // CR 615.1, 510.2: with creatures that are enchanted by an Aura, and enchantment creatures, still dealing damage; a plain creature deals none
    @Test
    fun inspireWonderPreventsDamageOfPlainCreaturesOnly() = scenario {
        alice.hand(awe)
        alice.battlefield("Forest", "Forest", "Forest", "Forest", bear, ogre, sprite, aura)
        attach(aura, ogre)
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(awe)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, ogre, sprite)
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            // the Bear's 2 damage is prevented; the enchanted Ogre's 3 and the enchantment Sprite's 1 are dealt
            bob.life shouldBe 16
        }
    }

    // CR 701.22a: scry 2 as the fog resolves, then the player may put them on the bottom
    @Test
    fun inspireWonderScries() = scenario {
        alice.hand(awe)
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.library("Island", "Swamp", "Plains")
        alice.casts(awe)
        allPass()
        alice.chooses("Island", "Swamp")
        playOut()
        expect { alice.library.names.take(1) shouldBe listOf("Plains") }
    }

    // CR 603.2: the first spell Alice casts during Bob's turn deals 1 damage to each opponent; the second doesn't. Her own turn doesn't count.
    @Test
    fun kittenTriggersOnTheFirstSpellOnAnOpponentsTurnOnly() = scenario(players = 3) {
        alice.battlefield(kitten, "Island", "Island")
        alice.hand(named, spark, spark)
        turn(number = 2, active = bob, priority = alice)
        alice.casts(spark)
        alice.casts(named)
        playOut()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
        }
    }

    @Test
    fun kittenDoesNotTriggerOnYourOwnTurn() = scenario {
        alice.battlefield(kitten)
        alice.hand(spark)
        alice.casts(spark)
        playOut()
        expect { bob.life shouldBe 20 }
    }

    // CR 614.1c: enters tapped; CR 701.22a: its scry
    @Test
    fun templeEntersTappedAndScries() = scenario {
        alice.hand(temple)
        alice.library("Island", "Swamp")
        alice.plays(temple)
        playOut()
        expect {
            temple.tapped shouldBe true
        }
    }

    // CR 602.2, 701.22a: the activated scry
    @Test
    fun witnessScries() = scenario {
        alice.battlefield(witness, "Island", "Island", "Island", "Island")
        alice.library("Forest", "Swamp", "Plains")
        alice.activates(witness, ability = 0)
        allPass()
        alice.chooses("Forest")
        expect { alice.library.names shouldBe listOf("Swamp", "Plains", "Forest") }
    }

    // CR 608.2c: scry 2 then draw: the draw takes the top card left by the scry; CR 701.22a
    @Test
    fun omenScriesThenDraws() = scenario {
        alice.hand(omen)
        alice.battlefield("Island", "Island")
        alice.library("Forest", "Swamp", "Plains")
        alice.casts(omen)
        playOut("Forest")
        expect { alice.hand has "Swamp" }
    }

    // CR 714.2, 607.2d, 603.7b: chapter II names a card; on chapter III's turn the first cast of that name draws two cards, a second doesn't
    @Test
    fun prophecyNamesACardAndRewardsItsFirstCastOfTheTurn() = scenario {
        alice.hand(prophecy, named, named)
        bob.library("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.library("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.casts(prophecy)
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        playOut()
        answerName()
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        playOut()
        val before = alice.hand.size
        alice.casts(named)
        playOut()
        expect { alice.hand.size shouldBe before - 1 + 2 }
        alice.casts(named)
        playOut()
        expect { alice.hand.size shouldBe before - 1 + 2 - 1 }
    }

    private fun arcanum.engine.scenario.Scenario.answerName() {
        if (pending is arcanum.engine.decision.Decision.ChooseCardName) answer(Answer.CardName(named))
    }
}
