package arcanum.engine.sets.thb

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.spm.loreChapter
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Chunk 8b of THB: a creature shrinking for each card in its controller's opponents' hands, a pump that targets only enchanted or enchantment
 * creatures, a Saga's forced attacks and tapped creatures damaging themselves, a target opponent splitting your cards into piles, a tax on
 * opponents' loyalty abilities and escape given to every nonland card in a graveyard. */
class ThbChunk08bEffectsScenariosTest {
    private val enemy = Cards.invent("Thb Enemy of Insight", "{5}{B}", "Enchantment Creature — Demon", """
        Flying
        This creature gets -1/-1 for each card in your opponents' hands.
        At the beginning of your upkeep, each player discards a card.
    """.trimIndent(), "5/5")
    private val herald = Cards.invent("Thb Nyx Proclaimer", "{2}{G}", "Enchantment Creature — Centaur Shaman",
        "At the beginning of combat on your turn, target enchanted creature or enchantment creature you control gets +1/+1 and gains trample until end of turn.",
        "2/3")
    private val siege = Cards.invent("Thb Akroan Siege", "{3}{R}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — Gain control of target creature for as long as this Saga remains on the battlefield.
        II — Until your next turn, creatures your opponents control attack each combat if able.
        III — Each tapped creature deals damage to itself equal to its power.
    """.trimIndent())
    private val serpent = Cards.invent("Thb Serpent of the Deep Gulf", "{4}{U}{U}", "Enchantment Creature — Serpent",
        "Krakens, Leviathans, Octopuses, and Serpents you control can't be blocked except by Krakens, Leviathans, Octopuses, and Serpents.", "6/6")
    private val atrix = Cards.invent("Thb Atrix, Oracle of Half-Lies", "{2}{U}{B}", "Legendary Creature — Human Advisor", """
        Menace
        When Thb Atrix enters, target opponent looks at the top three cards of your library and separates them into a face-down pile and a face-up pile. Put one pile into your hand and the other into your graveyard.
    """.trimIndent(), "3/2")
    private val eidolon = Cards.invent("Thb Eidolon of Hindrance", "{1}{W}", "Enchantment Creature — Spirit", """
        First strike
        Loyalty abilities of planeswalkers your opponents control cost {1} more to activate.
    """.trimIndent(), "2/1")
    private val rupture = Cards.invent("Thb Underworld Rupture", "{1}{R}", "Enchantment", """
        Each nonland card in your graveyard has escape. The escape cost is equal to the card's mana cost plus exile three other cards from your graveyard. (You may cast cards from your graveyard for their escape cost.)
        At the beginning of the end step, sacrifice this enchantment.
    """.trimIndent())

    private val bear = Cards.invent("Thb Chunk08b Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Thb Chunk08b Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val giant = Cards.invent("Thb Chunk08b Giant", "{3}{R}", "Creature — Giant", "", "3/4")
    private val octopus = Cards.invent("Thb Chunk08b Octopus", "{1}{U}", "Creature — Octopus", "", "2/2")
    private val kraken = Cards.invent("Thb Chunk08b Kraken", "{1}{U}", "Creature — Kraken", "", "2/2")
    private val aura = Cards.invent("Thb Chunk08b Aura", "{W}", "Enchantment — Aura", "Enchant creature")
    private val oracle = Cards.invent("Thb Chunk08b Oracle", "{1}{W}", "Enchantment Creature — Human", "", "1/1")
    private val walker = Cards.invent("Thb Chunk08b Walker", "{2}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "4")
    private val shock = Cards.invent("Thb Chunk08b Shock", "{R}", "Sorcery", "Thb Chunk08b Shock deals 2 damage to target player.")

    // CR 613.4c: -1/-1 for each card in Bob's and Carol's hands together (three), not Alice's own
    @Test
    fun enemyShrinksForEachCardInEveryOpponentsHand() = scenario(players = 3) {
        alice.battlefield(enemy)
        alice.hand("Island", "Island")
        bob.hand("Plains", "Plains")
        carol.hand("Forest")
        expect {
            enemy.power shouldBe 2
            enemy.toughness shouldBe 2
        }
    }

    // CR 303.4 + 115.1: the enchanted Bear and the enchantment creatures Alice controls are legal targets, the plain Ogre and Bob's enchantment
    // creature aren't; CR 611.2c: the chosen one gets +1/+1 and trample until end of turn
    @Test
    fun proclaimerTargetsOnlyEnchantedOrEnchantmentCreaturesYouControl() = scenario {
        alice.battlefield(herald, bear, ogre, aura, oracle)
        attach(aura, bear)
        bob.battlefield(enemy)
        advanceTo(TurnStep.BeginningOfCombat)
        while (pending !is Decision.Targets) allPass()
        val options = decision<Decision.Targets>().options
        assertEquals(setOf(card(herald), card(bear), card(oracle)).map { TargetRef.Object(it) }.toSet(), options.toSet())
        answer(Answer.Targets(listOf(TargetRef.Object(card(bear)))))
        allPass()
        expect {
            bear.power shouldBe 3
            bear.toughness shouldBe 3
            bear hasKeyword arcanum.api.Keyword.Trample.kind
            herald.power shouldBe 2
        }
    }

    // CR 714.2b, 508.1d: after chapter II, Bob's creature must attack on his turn (until Alice's next turn)
    @Test
    fun siegeChapterTwoMakesOpponentsCreaturesAttack() = scenario {
        bob.battlefield(bear)
        loreChapter(siege, 2)
        playOut()
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        assertFails { perform(Input.DeclareAttackers(bob.id, emptyList())) }
        bob.attacks(bear)
        expect { bear.tapped shouldBe true }
    }

    // CR 714.2b, 120.3: each tapped creature deals damage equal to its power to itself, all at once (CR 608.2f): the tapped 2/2 dies, the
    // tapped 3/4 survives with 3 damage, the untapped Ogre takes none
    @Test
    fun siegeChapterThreeHurtsOnlyTappedCreatures() = scenario {
        alice.battlefield(bear, tapped = true)
        bob.battlefield(giant, tapped = true)
        bob.battlefield(ogre)
        loreChapter(siege, 3)
        playOut()
        expect {
            alice.graveyard has bear
            giant.view.obj?.damage shouldBe 3
            ogre.view.obj?.damage shouldBe 0
        }
    }

    // CR 509.1b: Alice's Serpent and Octopus can be blocked by Bob's Kraken but not by his Ogre
    @Test
    fun serpentLetsOnlySeaMonstersBlockSeaMonsters() = scenario {
        alice.battlefield(serpent, octopus)
        bob.battlefield(ogre, kraken)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(serpent, octopus)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(ogre to serpent) }
        assertFails { bob.blocks(ogre to octopus) }
        bob.blocks(kraken to octopus)
    }

    // CR 700.3 + 115.1: Carol, the target opponent, separates the top three cards; Alice puts the face-up pile into her hand, the other into her
    // graveyard; Bob takes no part
    @Test
    fun atrixLetsTheTargetOpponentSeparateThePiles() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Swamp", "Swamp")
        alice.hand(atrix)
        alice.library("Forest", "Plains", bear)
        alice.casts(atrix)
        while (pending !is Decision.Targets) allPass()
        answer(Answer.Targets(listOf(TargetRef.Player(carol.id))))
        while (pending !is Decision.ChooseObjects) allPass()
        assertEquals(carol.id, pending!!.player)
        carol.chooses("Forest")
        assertEquals(alice.id, pending!!.player)
        alice.answers(Answer.Option("second"))
        playOut()
        expect {
            alice.hand has "Plains"
            alice.hand has bear
            alice.graveyard has "Forest"
        }
    }

    // CR 601.2f + 606.3: Bob's loyalty ability costs {1} more while Alice controls the Eidolon: his Plains pays it
    @Test
    fun eidolonTaxesAnOpponentsLoyaltyAbility() = scenario {
        alice.battlefield(eidolon)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 4))
        bob.battlefield("Plains")
        turn(number = 2, active = bob)
        bob.activates(walker, ability = 0)
        playOut()
        expect {
            bob.life shouldBe 21
            walker.counters(CounterKind.Loyalty) shouldBe 5
            "Plains".tapped shouldBe true
        }
    }

    // CR 601.2f: without mana Bob can't pay the tax; Alice's own loyalty abilities cost nothing more
    @Test
    fun eidolonLeavesItsControllersLoyaltyAbilitiesFree() = scenario {
        alice.battlefield(eidolon)
        alice.battlefield(walker, counters = listOf(CounterKind.Loyalty to 4))
        alice.activates(walker, ability = 0)
        playOut()
        expect {
            alice.life shouldBe 21
            walker.counters(CounterKind.Loyalty) shouldBe 5
        }
    }

    // CR 702.138a: the Shock is cast from the graveyard for {R} plus exiling three other cards, then goes back to the graveyard; CR 513.1a: the
    // Rupture is sacrificed at the beginning of the end step
    @Test
    fun ruptureGivesEscapeAndIsSacrificedAtTheEndStep() = scenario {
        alice.battlefield(rupture, "Mountain")
        alice.graveyard(shock, "Island", "Island", "Island")
        alice.library("Island")
        bob.library("Island")
        assertTrue(castable(shock))
        alice.casts(shock, target = "bob")
        playOut()
        expect {
            bob.life shouldBe 18
            alice.graveyard has shock
            alice.exile.size shouldBe 3
        }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.graveyard has rupture }
    }

    // CR 702.138a, 601.2h: with only two other cards in the graveyard the escape cost can't be paid
    @Test
    fun ruptureNeedsThreeOtherCards() = scenario {
        alice.battlefield(rupture, "Mountain")
        alice.graveyard(shock, "Island", "Island")
        assertFalse(castable(shock))
    }

    private fun Scenario.castable(name: String): Boolean =
        Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(name) }
}
