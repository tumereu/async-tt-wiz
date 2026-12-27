package arcanum.engine.sets.soi

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import arcanum.engine.setup.GameResult
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Shadows over Innistrad chunk 15 in play: blockers that fight, skulk, mana abilities and madness given to others, life at exactly 13,
 * bonuses for nontoken creatures and Wolves, a creature that shrinks with the hand and returns from the graveyard, and +1/+1 counters.
 */
class SoiChunk15FightLifePtCountersScenariosTest {
    private val strife = Cards.invent("Strife in the Shieldwall", "{3}{R}{R}", "Instant",
        "Target blocking creature fights another target blocking creature.")
    private val slip = Cards.invent("Slip Between Lanterns", "{2}{B}", "Enchantment", """
        Creatures you control have skulk. (They can't be blocked by creatures with greater power.)
        {4}{W}: Creatures you control get +1/+1 until end of turn.
    """)
    private val dolmenRite = Cards.invent("Runed Dolmen Rite", "{1}{G}", "Enchantment", "Creatures you control have \"{T}: Add one mana of any color.\"")
    private val gorgemaw = Cards.invent("Scarlet Gorgemaw", "{R}", "Creature — Vampire Berserker",
        "Each Vampire creature card you own that isn't on the battlefield has madness. The madness cost is equal to its mana cost. " +
            "(If you discard a card with madness, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)", "2/1")
    private val shade = Cards.invent("Tincture Shade", "{3}{W}", "Creature — Spirit", """
        Flying
        When this creature enters, if you control another Spirit, you gain 3 life.
    """, "2/3")
    private val cavalry = Cards.invent("Drowned Marsh Cavalry", "{5}{W}{W}", "Creature — Spirit Knight", """
        Flying
        Whenever another Spirit you control enters, you gain 2 life.
        {3}{W}: Create a 1/1 white Spirit creature token with flying.
    """, "4/4")
    private val burrower = Cards.invent("Barrow Burrower", "{2}{G}", "Creature — Mole Beast", "Whenever you sacrifice a Clue, you gain 3 life.", "2/4")
    private val dread = Cards.invent("Dread of Thirteen", "{3}{B}", "Enchantment", """
        At the beginning of your upkeep, choose one —
        • Each player with exactly 13 life loses the game, then each player gains 1 life.
        • Each player with exactly 13 life loses the game, then each player loses 1 life.
    """)
    private val vigil = Cards.invent("Sleepless Vigil", "{1}{W}{W}", "Enchantment", "Nontoken creatures you control get +1/+1 and have vigilance.")
    private val patchwork = Cards.invent("Alchemist's Patchwork", "{3}{U}{U}", "Creature — Zombie Horror", """
        Flying
        This creature gets -1/-1 for each card in your hand.
        {3}{U}, Discard three cards: Return this card from your graveyard to the battlefield tapped.
    """, "7/7")
    private val howls = Cards.invent("Howls of the Denwood", "{2}{G}", "Enchantment", """
        Flash
        Each creature you control that's a Wolf or a Werewolf gets +1/+1 and has trample.
    """)
    private val heiress = Cards.invent("Spoiled Heiress", "{B}", "Creature — Vampire Noble", """
        Lifelink
        {2}, Sacrifice a creature: Put a +1/+1 counter on each Vampire you control.
    """, "1/1")
    private val ilvana = Cards.invent("Ilvana, Roused for Battle", "{1}{B}{R}", "Legendary Creature — Vampire Knight", """
        Flying
        Whenever another creature you control enters, you may discard a card. If you do, put a +1/+1 counter on that creature, it gains haste until end of turn, and it becomes a Vampire in addition to its other types.
    """, "3/3")
    private val hound = Cards.invent("Ember-Mane Hound", "{3}{R}", "Creature — Elemental Dog", """
        Trample
        Whenever you cast an instant or sorcery spell, put a +1/+1 counter on this creature.
    """, "2/3")
    private val adjutant = Cards.invent("Sigarda's Adjutant", "{1}{W}", "Creature — Human Soldier", """
        When this creature enters, put a +1/+1 counter on each other Human you control.
        Whenever another Human you control enters, put a +1/+1 counter on this creature.
    """, "1/1")

    private val cinders = Cards.invent("Stray Cinders", "{R}", "Instant", "Stray Cinders deals 3 damage to any target.")
    private val apprentice = Cards.invent("Reckless Apprentice", "{1}{R}", "Creature — Human", "Discard a card: This creature gets +1/+1 until end of turn.", "1/1")
    private val tracks = Cards.invent("Follow Muddy Tracks", "{U}", "Instant", "Investigate.")
    private val spitfire = Cards.invent("Ashmouth Spitfire", "{2}{R}", "Creature — Devil", "", "4/2")
    private val militiaman = Cards.invent("Village Militiaman", "{2}{W}", "Creature — Human", "", "3/3")
    private val page = Cards.invent("Bloodhall Page", "{1}{R}", "Creature — Vampire", "", "2/2")
    private val pageantry = Cards.invent("Crimson Pageantry", "{R}", "Kindred Enchantment — Vampire", "")
    private val packmate = Cards.invent("Moonlit Packmate", "{1}{G}", "Creature — Wolf Werewolf", "", "2/2")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }
    private fun Scenario.activatableIn(player: ScenarioPlayer, name: String): List<Zone> =
        Engine.options(state, player.id).filterIsInstance<Input.Activate>().mapNotNull { state.obj(it.source) }
            .filter { nameOf(it) == name }.map { it.zone }.distinct()

    // ---- Blockers that fight

    /** Alice attacks Bob with a Drudge and Carol with a Militiaman; Bob's Spitfire and Carol's Hauler block. Bob's Heron doesn't. */
    private fun Scenario.twoPlayersBlock() {
        alice.battlefield(drudge, militiaman, *lands("Mountain", 6))
        alice.hand(strife, cinders)
        bob.battlefield(spitfire, fenHeron)
        carol.battlefield(hauler)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(drudge), TargetRef.Player(bob.id)), Attack(card(militiaman), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(spitfire to drudge)
        carol.blocks(hauler to militiaman)
    }

    // CR 701.14a, 115.3, 509.1g: only blockers are targets, a different one each time, also two players'; each deals damage equal to its power
    @Test
    fun twoPlayersBlockersFight() = scenario(players = 3) {
        twoPlayersBlock()
        alice.casts(strife)
        assertEquals(setOf(target(spitfire), target(hauler)), decision<Decision.Targets>().options.toSet())
        targets(spitfire)
        // the other one is the only target left: it may be taken without asking
        (pending as? Decision.Targets)?.let {
            assertEquals(listOf(target(hauler)), it.options)
            targets(hauler)
        }
        playOutPayment()
        resolve()
        expect {
            bob.graveyard has spitfire
            carol.graveyard has hauler
            alice.battlefield has drudge
            alice.battlefield has militiaman
        }
    }

    // CR 701.14b, 608.2b: one of the two is gone, so neither deals or is dealt damage
    @Test
    fun noFightWithOneBlockerGone() = scenario(players = 3) {
        twoPlayersBlock()
        alice.casts(strife, targets = listOf(spitfire, hauler))
        alice.casts(cinders, target = spitfire)
        resolve()
        resolve()
        expect {
            bob.graveyard has spitfire
            alice.graveyard has strife
            carol.battlefield has hauler
            hauler.view.obj?.damage shouldBe 0
        }
    }

    private fun Scenario.playOutPayment() {
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
    }

    // ---- Abilities given to others

    private fun Scenario.drudgeAttacksWithSkulk(pumped: Boolean) {
        alice.battlefield(slip, drudge, *lands("Plains", 5))
        bob.battlefield(hauler, militiaman)
        if (pumped) {
            alice.activates(slip)
            resolve()
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge)
        advanceTo(TurnStep.DeclareBlockers)
    }

    // CR 702.118b: greater power can't block, equal power can
    @Test
    fun skulkStopsGreaterPower() = scenario {
        drudgeAttacksWithSkulk(pumped = false)
        assertFails { bob.blocks(militiaman to drudge) }
    }

    @Test
    fun skulkLetsEqualPowerBlock() = scenario {
        drudgeAttacksWithSkulk(pumped = false)
        bob.blocks(hauler to drudge)
        expect { drudge hasKeyword Keyword.Skulk.kind }
    }

    // CR 702.118b, 613.4c: with +1/+1 the Drudge's power is 3, no longer less than the Militiaman's
    @Test
    fun theBonusMakesASkulkingCreatureBlockable() = scenario {
        drudgeAttacksWithSkulk(pumped = true)
        bob.blocks(militiaman to drudge)
        expect { drudge.power shouldBe 3 }
    }

    // CR 605.1a, 302.6: any colour, from your creatures only, and not from one that came under your control this turn
    @Test
    fun theRiteMakesManaDorksOfReadyCreatures() = scenario {
        alice.battlefield(dolmenRite, hauler)
        alice.battlefield(drudge, sick = true)
        alice.hand(fenHeron)
        bob.battlefield(militiaman)
        assertTrue(canActivate(alice, hauler))
        assertFalse(canActivate(alice, drudge))
        alice.activates(hauler, color = Color.Blue)
        expect {
            alice.pool.size shouldBe 1
            hauler.tapped shouldBe true
        }
        alice.casts(fenHeron)
        playOut()
        alice.passes()
        assertFalse(canActivate(bob, militiaman))
        expect { alice.battlefield has fenHeron }
    }

    // CR 702.35a: a Vampire creature card has madness for its mana cost; one that is no creature, or no Vampire, has none
    @Test
    fun onlyVampireCreatureCardsHaveMadness() = scenario {
        alice.battlefield(gorgemaw, apprentice, *lands("Mountain", 3))
        alice.hand(page, pageantry, hauler)
        listOf(page, pageantry, hauler).forEach {
            alice.activates(apprentice, choosing = listOf(it))
            playOut()
        }
        expect {
            alice.battlefield has page
            alice.graveyard has pageantry
            alice.graveyard has hauler
            state.battlefield.count { id -> state.objOrThrow(id).tapped } shouldBe 2
        }
    }

    // CR 113.6, 108.3: it works from the battlefield, for its controller's own cards: neither itself in hand nor an opponent's Vampire gets it
    @Test
    fun theGorgemawGivesItselfNothingFromTheHand() = scenario {
        alice.battlefield(apprentice, "Mountain")
        alice.hand(gorgemaw)
        alice.activates(apprentice, choosing = listOf(gorgemaw))
        playOut()
        expect {
            alice.graveyard has gorgemaw
            alice.exile.isEmpty()
        }
    }

    @Test
    fun anOpponentsVampireHasNoMadness() = scenario(players = 3) {
        alice.battlefield(gorgemaw)
        carol.battlefield(apprentice, "Mountain", "Mountain")
        carol.hand(page)
        while (state.priority.holder != carol.id) passPriority()
        carol.activates(apprentice, choosing = listOf(page))
        playOut()
        expect { carol.graveyard has page }
    }

    // CR 702.35a, 113.7a: discarded into exile with the trigger on the Stack, the card is still cast when the Gorgemaw is gone by then
    @Test
    fun madnessOutlivesTheGorgemaw() = scenario {
        alice.battlefield(gorgemaw, apprentice, *lands("Mountain", 3))
        alice.hand(page, cinders)
        alice.activates(apprentice, choosing = listOf(page))
        expect { alice.exile has page }
        alice.casts(cinders, target = gorgemaw)
        resolve()
        expect { alice.graveyard has gorgemaw }
        playOut()
        expect { alice.battlefield has page }
    }

    // ---- Life

    private fun Scenario.shadeEnters(spirits: ScenarioPlayer?) {
        alice.battlefield(*lands("Plains", 4), "Mountain")
        alice.hand(shade, cinders)
        spirits?.battlefield(spiritFriend)
        alice.casts(shade)
        resolve()
    }
    private val spiritFriend = Cards.invent("Lamplit Wisp", "{W}", "Creature — Spirit", "", "1/1")

    // CR 603.4: another Spirit you control, when it enters and when the ability resolves; an opponent's doesn't count
    @Test
    fun theShadeNeedsAnotherSpirit() = scenario {
        shadeEnters(spirits = alice)
        playOut()
        expect { alice.life shouldBe 23 }
    }

    @Test
    fun theShadeIgnoresAnOpponentsSpirit() = scenario {
        shadeEnters(spirits = bob)
        assertTrue(state.stack.isEmpty())
        expect { alice.life shouldBe 20 }
    }

    @Test
    fun theShadeGainsNothingWhenTheOtherSpiritDies() = scenario {
        shadeEnters(spirits = alice)
        assertEquals(1, state.stack.size)
        alice.casts(cinders, target = spiritFriend)
        playOut()
        expect { alice.life shouldBe 20 }
    }

    // CR 603.6a, 111.1: a token is another Spirit entering; CR 613.4c: it isn't nontoken, so the Vigil gives it nothing
    @Test
    fun aSpiritTokenGainsLifeButKeepsNoVigil() = scenario {
        alice.battlefield(cavalry, vigil, *lands("Plains", 4))
        bob.battlefield(militiaman)
        alice.activates(cavalry)
        playOut()
        expect {
            alice.life shouldBe 22
            "Spirit Token".power shouldBe 1
            "Spirit Token".toughness shouldBe 1
            "Spirit Token" lacksKeyword Keyword.Vigilance.kind
            cavalry.power shouldBe 5
            cavalry.toughness shouldBe 5
            cavalry hasKeyword Keyword.Vigilance.kind
            militiaman.power shouldBe 3
        }
    }

    // CR 701.21a, 603.2: the Clue is a cost, so the life comes before the card; an opponent's Clue gives nothing
    @Test
    fun theBurrowerGainsLifeForYourClues() = scenario {
        alice.battlefield(burrower, *lands("Island", 3))
        bob.battlefield(*lands("Island", 3))
        alice.hand(tracks)
        bob.hand(tracks)
        alice.library("Swamp")
        bob.library("Swamp")
        alice.casts(tracks)
        playOut()
        alice.activates("Clue Token")
        resolve()
        expect {
            alice.life shouldBe 23
            alice.hand lacks "Swamp"
        }
        playOut()
        expect { alice.hand has "Swamp" }
        alice.passes()
        bob.casts(tracks)
        playOut()
        alice.passes()
        bob.activates("Clue Token")
        playOut()
        expect {
            bob.hand has "Swamp"
            alice.life shouldBe 23
            bob.life shouldBe 20
        }
    }

    private fun Scenario.dreadTriggers(mode: Int) {
        libraries()
        alice.battlefield(dread)
        advanceTo(TurnStep.Upkeep, turn = 4)
        modes(mode)
        playOut()
    }

    // CR 104.3e, 608.2c: only those at 13 as it starts lose; Bob comes to 13 by the life loss after it and stays in the game
    @Test
    fun reachingThirteenAfterwardsIsSafe() = scenario(players = 3) {
        bob.life = 14
        carol.life = 13
        dreadTriggers(mode = 1)
        assertTrue(state.player(carol.id).lost)
        assertFalse(state.player(bob.id).lost)
        assertEquals(null, Engine.result(state))
        expect {
            alice.life shouldBe 19
            bob.life shouldBe 13
        }
    }

    // CR 104.4a: all the players lose at once: a draw
    @Test
    fun everyoneAtThirteenIsADraw() = scenario(players = 3) {
        listOf(alice, bob, carol).forEach { it.life = 13 }
        dreadTriggers(mode = 0)
        assertEquals<GameResult?>(GameResult.Draw, Engine.result(state))
    }

    // ---- The Patchwork (audit false alarm: the ability needn't say where it functions)

    // CR 613.4c: your hand only, and at once as a card leaves it
    @Test
    fun thePatchworkShrinksWithYourHand() = scenario {
        alice.battlefield(patchwork, "Mountain")
        alice.hand(cinders, hauler, drudge)
        bob.hand(hauler, drudge)
        expect {
            patchwork.power shouldBe 4
            patchwork.toughness shouldBe 4
        }
        alice.casts(cinders, target = "bob")
        expect { patchwork.power shouldBe 5 }
    }

    // CR 113.6m, 602.2, 118.3: only from its owner's graveyard, only with three cards to discard; it returns tapped
    @Test
    fun thePatchworkReturnsFromTheGraveyardOnly() = scenario {
        alice.battlefield(*lands("Island", 4))
        alice.battlefield(patchwork)
        alice.graveyard(patchwork)
        alice.hand(hauler, drudge, fenHeron)
        assertEquals(listOf(Zone.Graveyard), activatableIn(alice, patchwork))
        val buried = card(patchwork, zone = Zone.Graveyard)
        val offered = Engine.options(state, alice.id).filterIsInstance<Input.Activate>().first { it.source == buried }
        perform(offered)
        playOut(hauler, drudge, fenHeron)
        expect {
            alice.graveyard lacks patchwork
            alice.hand.isEmpty()
            state.battlefield.map { state.objOrThrow(it) }.filter { nameOf(it) == patchwork }.map { it.tapped }.toSet() shouldBe setOf(false, true)
        }
    }

    @Test
    fun twoCardsDontBringThePatchworkBack() = scenario {
        alice.battlefield(*lands("Island", 4))
        alice.graveyard(patchwork)
        alice.hand(hauler, drudge)
        assertEquals(emptyList<Zone>(), activatableIn(alice, patchwork))
    }

    // CR 704.5f: with seven cards left in hand it comes back as a 0/0 and dies
    @Test
    fun thePatchworkDiesAgainBesideAFullHand() = scenario {
        alice.battlefield(*lands("Island", 4))
        alice.graveyard(patchwork)
        alice.hand(hauler, drudge, fenHeron, *lands("Swamp", 7))
        alice.activates(patchwork, choosing = listOf(hauler, drudge, fenHeron))
        playOut()
        expect {
            alice.graveyard has patchwork
            alice.battlefield lacks patchwork
            alice.graveyard has hauler
            alice.hand.size shouldBe 7
        }
    }

    // ---- Wolves

    // CR 702.8a, 613.4c, 702.19b: cast after blocks; a creature that is both a Wolf and a Werewolf gets it once
    @Test
    fun theHowlsPumpAWolfWerewolfOnceInCombat() = scenario {
        alice.battlefield(packmate, drudge, *lands("Forest", 3))
        alice.hand(howls)
        bob.battlefield(fenHeron)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(packmate)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(fenHeron to packmate)
        alice.casts(howls)
        resolve()
        expect {
            packmate.power shouldBe 3
            packmate.toughness shouldBe 3
            drudge.power shouldBe 2
            drudge lacksKeyword Keyword.Trample.kind
        }
        while (pending !is Decision.Divide) passPriority()
        divideAsSuggested()
        expect { bob.life shouldBe 18 }
    }

    // ---- +1/+1 counters

    // CR 602.2b, 122.1a: sacrificed as the cost, the Heiress gets none herself; other Vampires of yours do
    @Test
    fun theHeiressSacrificesHerself() = scenario {
        alice.battlefield(heiress, page, drudge, "Swamp", "Swamp")
        bob.battlefield(gorgemaw)
        alice.activates(heiress, choosing = listOf(heiress))
        playOut()
        expect {
            alice.graveyard has heiress
            page.counters(p1p1) shouldBe 1
            drudge.counters(p1p1) shouldBe 0
            gorgemaw.counters(p1p1) shouldBe 0
        }
    }

    private fun Scenario.haulerEntersBesideIlvana(vararg hand: String) {
        libraries()
        alice.battlefield(ilvana, *lands("Plains", 3), "Mountain")
        alice.hand(hauler, *hand)
        alice.casts(hauler)
        resolve()
    }

    // CR 205.1b, 611.2a, 514.2: a Vampire and still a Human creature, for good, whatever becomes of Ilvana; the haste ends with the turn
    @Test
    fun ilvanaMakesALastingVampire() = scenario {
        haulerEntersBesideIlvana(drudge, cinders)
        playOut(drudge)
        expect {
            alice.graveyard has drudge
            hauler.counters(p1p1) shouldBe 1
            hauler hasKeyword Keyword.Haste.kind
            hauler.types shouldBe listOf(CardType.Creature)
            hauler.subtypes.toSet() shouldBe setOf(Subtype("Human"), Subtype("Vampire"))
        }
        alice.casts(cinders, target = ilvana)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            alice.graveyard has ilvana
            hauler lacksKeyword Keyword.Haste.kind
            hauler.subtypes.toSet() shouldBe setOf(Subtype("Human"), Subtype("Vampire"))
            hauler.power shouldBe 3
        }
    }

    // CR 118.12: nothing discarded, nothing done
    @Test
    fun ilvanaDeclined() = scenario {
        haulerEntersBesideIlvana(drudge)
        playOut(may = false)
        expect {
            alice.hand has drudge
            hauler.counters(p1p1) shouldBe 0
            hauler lacksKeyword Keyword.Haste.kind
            hauler.subtypes shouldBe listOf(Subtype("Human"))
        }
    }

    // CR 608.2h, 400.7: the creature died first: a card may still be discarded, to no effect on the card in the graveyard
    @Test
    fun ilvanasCreatureDiedFirst() = scenario {
        haulerEntersBesideIlvana(drudge, cinders)
        alice.casts(cinders, target = hauler)
        playOut(drudge)
        expect {
            alice.graveyard has hauler
            alice.graveyard has drudge
            hauler.counters(p1p1) shouldBe 0
        }
    }

    // CR 601.2i, 603.3: a counter as the spell is cast, before it resolves; none for an artifact or an opponent's instant
    @Test
    fun theHoundGrowsBeforeTheSpellResolves() = scenario {
        alice.battlefield(hound, "Mountain", "Mountain")
        alice.hand(cinders, lantern)
        bob.battlefield("Mountain")
        bob.hand(cinders)
        alice.casts(cinders, target = "bob")
        resolve()
        expect {
            hound.counters(p1p1) shouldBe 1
            bob.life shouldBe 20
        }
        playOut()
        alice.casts(lantern)
        playOut()
        alice.passes()
        bob.casts(cinders, target = "alice")
        playOut()
        expect {
            alice.life shouldBe 17
            bob.life shouldBe 17
            hound.counters(p1p1) shouldBe 1
        }
    }

    // CR 603.6a: the first Adjutant gets one from its own trigger and one from the second's; the second none; not Bob's Human
    @Test
    fun twoAdjutants() = scenario {
        alice.battlefield(adjutant, hauler, drudge, "Plains", "Plains")
        alice.hand(adjutant)
        bob.battlefield(militiaman)
        alice.casts(adjutant)
        playOut()
        expect {
            alice.battlefield.names.count { it == adjutant } shouldBe 2
            listOf(card(adjutant, 0).counters(p1p1), card(adjutant, 1).counters(p1p1)).sorted() shouldBe listOf(0, 2)
            hauler.counters(p1p1) shouldBe 1
            drudge.counters(p1p1) shouldBe 0
            militiaman.counters(p1p1) shouldBe 0
        }
    }
}
