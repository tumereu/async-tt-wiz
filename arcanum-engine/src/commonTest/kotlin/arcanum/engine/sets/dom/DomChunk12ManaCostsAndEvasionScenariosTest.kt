package arcanum.engine.sets.dom

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dsk.grantedWay
import arcanum.engine.sets.spm.loreChapter
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The DOM cards of chunk 12 that give the engine something new, played: the invented names carry the oracle text of The Mending of
 * Dominaria, Cabal Stronghold, Chandra, Bold Pyromancer, Elfhame Druid, Skirk Prospector, Jodah, Archmage Eternal, Baird, Steward of
 * Argive, Relic Runner and Tetsuko Umezawa, Fugitive (the Knights, the mill and scry cards and Zahid play exactly as earlier sets' scenarios).
 */
class DomChunk12ManaCostsAndEvasionScenariosTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val mending = Cards.invent("The Renewal of the Wildlands", "{3}{G}{G}", "Enchantment — Saga", """
        $sagaReminder
        I, II — Mill two cards, then you may return a creature card from your graveyard to your hand.
        III — Return all land cards from your graveyard to the battlefield, then shuffle your graveyard into your library.
    """.trimIndent())
    private val fortress = Cards.invent("Cult Fortress", null, "Land", """
        {T}: Add {C}.
        {3}, {T}: Add {B} for each basic Swamp you control.
    """.trimIndent())
    private val mire = Cards.invent("Cult Mire", null, "Land — Swamp", "({T}: Add {B}.)")
    private val kessa = Cards.invent("Kessa, Fearless Firebrand", "{4}{R}{R}", "Legendary Planeswalker — Chandra", """
        [+1]: Add {R}{R}. Kessa deals 2 damage to target player.
        [−3]: Kessa deals 3 damage to target creature or planeswalker.
        [−7]: Kessa deals 10 damage to target player and each creature and planeswalker they control.
    """.trimIndent(), loyalty = "5")
    private val blast = Cards.invent("Firebrand Blast", "{R}{R}", "Sorcery", "Firebrand Blast deals 3 damage to any target.")
    private val druid = Cards.invent("Thornhall Druid", "{1}{G}", "Creature — Elf Druid", """
        {T}: Add {G}.
        {T}: Add {G}{G}. Spend this mana only to cast kicked spells.
    """.trimIndent(), "0/2")
    private val thornhallBear = Cards.invent("Thornhall Bear", "{G}", "Creature — Bear", """
        Kicker {G}{G} (You may pay an additional {G}{G} as you cast this spell.)
        If this creature was kicked, it enters with two +1/+1 counters on it.
    """.trimIndent(), "1/1")
    private val prospector = Cards.invent("Cinderpit Prospector", "{R}", "Creature — Goblin", "Sacrifice a Goblin: Add {R}.", "1/1")
    private val goblin = Cards.invent("Cinderpit Goblin", "{R}", "Creature — Goblin", "", "1/1")
    private val spark = Cards.invent("Cinderpit Spark", "{R}", "Instant", "Cinderpit Spark deals 1 damage to any target.")
    private val velmir = Cards.invent("Velmir, Eternal Archmage", "{1}{U}{R}{W}", "Legendary Creature — Human Wizard", """
        Flying
        You may pay {W}{U}{B}{R}{G} rather than pay the mana cost for spells you cast.
    """.trimIndent(), "4/3")
    private val behemoth = Cards.invent("Velmir Behemoth", "{7}{G}{G}", "Creature — Beast", "", "9/9")
    private val ostrem = Cards.invent("Ostrem, Warden of Argive", "{2}{W}{W}", "Legendary Creature — Human Soldier", """
        Vigilance
        Creatures can't attack you or planeswalkers you control unless their controller pays {1} for each of those creatures.
    """.trimIndent(), "2/4")
    private val runner = Cards.invent("Ruin Runner", "{1}{U}", "Creature — Human Rogue",
        "This creature can't be blocked if you've cast a historic spell this turn. (Artifacts, legendaries, and Sagas are historic.)", "2/1")
    private val shiori = Cards.invent("Shiori Takeda, Fugitive", "{1}{U}", "Legendary Creature — Human Rogue",
        "Creatures you control with power or toughness 1 or less can't be blocked.", "1/3")
    private val brute = Cards.invent("Shiori Brute", "{2}{R}", "Creature — Ogre", "", "3/1")

    private val loyalty = CounterKind.Loyalty

    // CR 715.2b, 400.3: chapter III returns only the land cards, then the rest of the graveyard is shuffled into the library (CR 701.24a);
    // the Saga is sacrificed after its last chapter has resolved (CR 714.4)
    @Test
    fun mendingReturnsLandsThenShufflesTheRestIn() = scenario {
        alice.graveyard("Forest", "Swamp", Plain.bear, Plain.study)
        loreChapter(mending, 3)
        resolveAll()
        expect {
            alice.battlefield has "Forest"
            alice.battlefield has "Swamp"
            alice.library has Plain.bear
            alice.library has Plain.study
            alice.graveyard.names shouldBe listOf<String?>(mending)
        }
    }

    // CR 106.1, 205.4a: two basic Swamps give {B}{B}; the nonbasic Swamp doesn't count (it still taps for {B}, CR 305.6)
    @Test
    fun fortressCountsOnlyBasicSwamps() = scenario {
        alice.battlefield(fortress, "Swamp", "Swamp", mire, "Plains", "Plains", "Plains")
        alice.activates(fortress, ability = 1, paying = listOf("Plains", "Plains#1", "Plains#2"))
        expect {
            alice.pool.size shouldBe 2
            fortress.tapped shouldBe true
        }
    }

    // CR 606.4, 605.1a: the +1 uses the Stack (it has a target); its {R}{R} stays in the pool and pays a sorcery in the same phase (CR 106.4)
    @Test
    fun kessaPlusOneAddsManaAndDealsDamage() = scenario {
        alice.battlefield(kessa, counters = listOf(loyalty to 5))
        alice.hand(blast)
        alice.activates(kessa, ability = 0, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 18
            kessa.counters(loyalty) shouldBe 6
            alice.pool.size shouldBe 2
        }
        alice.casts(blast, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 15 }
    }

    // CR 606.4, 608.2h, 3 players: "they" is the target player: only Bob and his creatures and planeswalkers are dealt 10, not Carol's
    @Test
    fun kessaMinusSevenHitsOnlyTheTargetPlayersPermanents() = scenario(players = 3) {
        alice.battlefield(kessa, counters = listOf(loyalty to 7))
        alice.battlefield(Plain.giant)
        bob.battlefield(Plain.giant)
        bob.battlefield(Plain.walker, counters = listOf(loyalty to 3))
        carol.battlefield(Plain.ogre)
        alice.activates(kessa, ability = 2, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 10
            carol.life shouldBe 20
            bob.graveyard has Plain.giant
            bob.graveyard has Plain.walker
            carol.battlefield has Plain.ogre
            alice.battlefield has Plain.giant
            alice.graveyard has kessa
        }
    }

    // CR 106.6, 601.2b, 702.33d: the kicked spell's kicker is announced before the mana is paid, so the {G}{G} pays for it
    @Test
    fun druidManaPaysForAKickedSpell() = scenario {
        alice.battlefield(druid, "Forest")
        alice.hand(thornhallBear)
        alice.activates(druid, ability = 1)
        alice.casts(thornhallBear, kicked = 1)
        resolveAll()
        expect {
            alice.battlefield has thornhallBear
            thornhallBear.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
        }
    }

    // CR 106.6: the same spell not kicked can't be paid with it
    @Test
    fun druidManaCantPayForAnUnkickedSpell() = scenario {
        alice.battlefield(druid)
        alice.hand(thornhallBear)
        alice.activates(druid, ability = 1)
        alice.casts(thornhallBear, kicked = 0)
        assertTrue(decision<Decision.ManaPayment>().options.none { it is ManaUse.Pool })
    }

    // CR 605.1a, 118.3: a mana ability whose cost sacrifices another Goblin; the Prospector stays and the {R} pays a spell
    @Test
    fun prospectorSacrificesAnotherGoblinForMana() = scenario {
        alice.battlefield(prospector, goblin)
        alice.hand(spark)
        alice.activates(prospector, choosing = listOf(goblin))
        expect {
            alice.graveyard has goblin
            alice.battlefield has prospector
            alice.pool.size shouldBe 1
        }
        alice.casts(spark, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 19 }
    }

    // CR 118.3: it may sacrifice itself
    @Test
    fun prospectorSacrificesItself() = scenario {
        alice.battlefield(prospector)
        alice.activates(prospector)
        expect {
            alice.graveyard has prospector
            alice.pool.size shouldBe 1
        }
    }

    // CR 118.9: its controller casts a spell for {W}{U}{B}{R}{G} instead of its mana cost
    @Test
    fun velmirLetsItsControllerPayFiveColors() = scenario {
        alice.battlefield(velmir, "Plains", "Island", "Swamp", "Mountain", "Forest")
        alice.hand(behemoth)
        val way = grantedWay(behemoth)
        assertNotNull(way)
        alice.casts(behemoth, way = way)
        resolveAll()
        expect { alice.battlefield has behemoth }
    }

    // CR 118.9, 3 players: "spells you cast" are only its controller's: an opponent with the same five lands can't use it
    // (Audit (unsure) "affects each was-cast, no controller": false alarm, the engine judges the spell as cast by the static's controller)
    @Test
    fun velmirDoesNotHelpAnOpponent() = scenario(players = 3) {
        alice.battlefield(velmir)
        bob.battlefield("Plains", "Island", "Swamp", "Mountain", "Forest")
        bob.hand(behemoth)
        turn(number = 2, active = bob)
        assertTrue(Engine.options(state, bob.id).filterIsInstance<Input.Cast>()
            .none { it.card == card(behemoth) && it.way.alternative is AbilityOrigin.FromAbility })
    }

    // CR 508.1h, 3 players: one attacker at Ostrem's controller and one at his planeswalker cost {2}; Carol's planeswalker is free
    @Test
    fun ostremTaxesAttacksOnItsControllerAndPlaneswalkers() = scenario(players = 3) {
        alice.battlefield(Plain.bear, Plain.ogre, Plain.giant, "Forest", "Forest", "Forest")
        bob.battlefield(ostrem)
        bob.battlefield(Plain.walker, counters = listOf(loyalty to 3))
        carol.battlefield(Plain.walker, counters = listOf(loyalty to 3))
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(Plain.bear), target("bob")),
            Attack(card(Plain.ogre), TargetRef.Object(card(Plain.walker, owner = bob))),
            Attack(card(Plain.giant), TargetRef.Object(card(Plain.walker, owner = carol))),
        )))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        expect {
            (0..2).count { card("Forest", it).tapped } shouldBe 2
            Plain.giant.tapped shouldBe true
        }
    }

    // CR 509.1b, 700.6: after Alice casts an artifact spell this turn the Runner can't be blocked
    @Test
    fun runnerUnblockableAfterAHistoricSpell() = scenario {
        alice.battlefield(runner, "Plains", "Plains")
        alice.hand(Plain.idol)
        bob.battlefield(Plain.bear)
        alice.casts(Plain.idol)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(runner)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // CR 509.1b: without a historic spell this turn (a nonhistoric creature spell doesn't count) it can be blocked
    @Test
    fun runnerBlockableWithoutAHistoricSpell() = scenario {
        alice.battlefield(runner, "Forest", "Forest")
        alice.hand(Plain.bear)
        bob.battlefield(Plain.turtle)
        alice.casts(Plain.bear)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(runner)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.turtle to runner)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 20 }
    }

    // CR 509.1b: power 1 or less (Shiori, the 1/1) or toughness 1 or less (the 3/1) can't be blocked; the 2/2 can
    @Test
    fun shioriMakesSmallPowerOrToughnessUnblockable() = scenario {
        alice.battlefield(shiori, Plain.elf, brute, Plain.bear)
        bob.battlefield(Plain.wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(shiori, Plain.elf, brute, Plain.bear)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.wall to brute) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.wall to Plain.elf) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.wall to shiori) }
        bob.blocks(Plain.wall to Plain.bear)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 15 }
    }
}
