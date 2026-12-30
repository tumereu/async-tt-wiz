package arcanum.engine.sets.ths

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.sets.ths.ThsPlain.votary
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Chunk 9 of THS: a creature that blocks only fliers, devotion counted by enters triggers, a planeswalker, divided damage, sacrifice costs, damage to a
 * land's controller, forced attacks and a condition asked only on resolution. */
class ThsChunk09CounterTokensDamageDestroyDrawScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val wisp = Cards.invent("Mistborne Wisp", "{1}{U}", "Creature — Elemental", """
        Flying
        This creature can block only creatures with flying.
    """, "2/1")
    private val tyrant = Cards.invent("Harpyhost Tyrant", "{5}{B}{B}", "Creature — Demon", """
        Flying
        When this creature enters, create a number of 1/1 black Harpy creature tokens with flying equal to your devotion to black.
        At the beginning of your upkeep, sacrifice a creature.
    """, "6/6")
    private val ismene = Cards.invent("Ismene, Dawn's Vanguard", "{4}{W}{W}", "Legendary Planeswalker — Elspeth", """
        [+1]: Create three 1/1 white Soldier creature tokens.
        [−3]: Destroy all creatures with power 4 or greater.
        [−7]: You get an emblem with "Creatures you control get +2/+2 and have flying."
    """, loyalty = "4")
    private val barrage = Cards.invent("Cragfall Barrage", "{6}{R}{R}", "Instant",
        "Cragfall Barrage deals 5 damage divided as you choose among any number of targets.")
    private val zealot = Cards.invent("Zealot of the Forge Pits", "{3}{R}", "Creature — Minotaur Shaman",
        "When this creature enters, it deals damage to each opponent equal to your devotion to red.", "4/2")
    private val tyrrhemon = Cards.invent("Tyrrhemon, the Slayer King", "{B}{R}", "Legendary Creature — Zombie Warrior", """
        {1}{R}, Sacrifice another creature: Tyrrhemon deals 2 damage to target player or planeswalker.
        {1}{B}, Sacrifice a creature: Return this card from your graveyard to your hand.
    """, "2/2")
    private val outburst = Cards.invent("Summit Outburst", "{2}{R}", "Sorcery",
        "Destroy target Mountain. Summit Outburst deals 3 damage to that land's controller.")
    private val bident = Cards.invent("Bident of the Deep Mother", "{2}{U}{U}", "Legendary Enchantment Artifact", """
        Whenever a creature you control deals combat damage to a player, you may draw a card.
        {1}{U}, {T}: Creatures your opponents control attack this turn if able.
    """)
    private val annalist = Cards.invent("Annalist of Great Deeds", "{1}{G}{W}", "Creature — Centaur Wizard",
        "When this creature enters, draw a card if you control a creature with a +1/+1 counter on it.", "3/3")

    private val heron = Cards.invent("Cloudline Heron", "{U}", "Creature — Bird", "Flying", "1/1")
    /** Two black mana symbols (devotion to black, CR 700.5). */
    private val banner = Cards.invent("Gravemark Banner", "{B}{B}", "Enchantment", "")
    /** Two hybrid symbols, each both red and green (CR 107.4e, 700.5). */
    private val dryad = Cards.invent("Emberleaf Dryad", "{R/G}{R/G}", "Creature — Dryad", "", "2/2")
    private val sage = Cards.invent("Wayside Sage", "{2}{G}", "Legendary Planeswalker — Sage", "[+1]: You gain 1 life.", loyalty = "4")
    private val peak = Cards.invent("Adamant Peak", null, "Land — Mountain", "Indestructible")
    private val colt = Cards.invent("Quicksilver Colt", "{1}{R}", "Creature — Horse", "Haste", "2/1")
    private val growth = Cards.invent("Plain Growth", "{G}", "Instant", "Put a +1/+1 counter on target creature.")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(8) { "Forest" }) }
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // ---- Mistborne Wisp

    // CR 509.1b: the Wisp may block the Heron, not the Calf
    @Test
    fun theWispBlocksOnlyFliers() = scenario {
        alice.battlefield(calf, heron)
        bob.battlefield(wisp)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf, heron)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(wisp to calf) }
        bob.blocks(wisp to heron)
        fightOut()
        expect {
            bob.life shouldBe 18
            alice.graveyard has heron
        }
    }

    // ---- Harpyhost Tyrant

    // CR 700.5, 701.21a: two symbols of the Tyrant's own and two of Alice's Banner, none of Bob's; at Alice's upkeep she sacrifices one of her own
    // creatures, the Tyrant itself if she likes
    @Test
    fun theTyrantCountsItselfAndMayBeItsOwnSacrifice() = scenario {
        libraries()
        alice.battlefield(banner, calf)
        alice.hand(tyrant)
        bob.battlefield(banner, ogre)
        alice.castsWithoutCosts(tyrant)
        resolveAll()
        assertEquals(4, tokens("Harpy Token").size)
        expect { "Harpy Token" hasKeyword Keyword.Flying.kind }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals((tokens("Harpy Token") + card(tyrant) + card(calf)).toSet(), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(tyrant)
        expect {
            alice.graveyard has tyrant
            alice.battlefield has calf
            bob.battlefield has ogre
        }
        assertEquals(4, tokens("Harpy Token").size)
    }

    // ---- Ismene, Dawn's Vanguard

    // CR 701.8a, 613.4c, 606.4: every player's creatures, their power as it is now: Bob's Calf with two counters goes, Carol's stays
    @Test
    fun ismeneDestroysEveryPlayersBigCreatures() = scenario(players = 3) {
        alice.battlefield(ismene, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(ogre, votary)
        bob.battlefield(calf, counters = listOf(p1p1 to 2))
        bob.battlefield(behemoth)
        carol.battlefield(calf)
        alice.activates(ismene, ability = 1)
        resolveAll()
        expect {
            alice.graveyard has ogre
            alice.battlefield has votary
            bob.graveyard has calf
            bob.graveyard has behemoth
            carol.battlefield has calf
            ismene.counters(CounterKind.Loyalty) shouldBe 1
        }
    }

    // CR 114.1, 114.4, 611.3a: the emblem stays after Ismene has gone (CR 704.5i) and covers a creature that comes later, not Bob's
    @Test
    fun ismenesEmblemOutlivesHerAndLiftsLaterCreatures() = scenario {
        alice.battlefield(ismene, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield(calf)
        alice.hand(votary)
        bob.battlefield(ogre)
        alice.activates(ismene, ability = 2)
        resolveAll()
        alice.castsWithoutCosts(votary)
        resolveAll()
        expect {
            alice.graveyard has ismene
            calf.power shouldBe 4
            calf.toughness shouldBe 4
            calf hasKeyword Keyword.Flying.kind
            votary.power shouldBe 3
            votary hasKeyword Keyword.Flying.kind
            ogre.power shouldBe 4
            ogre lacksKeyword Keyword.Flying.kind
        }
    }

    // ---- Cragfall Barrage

    // CR 601.2d, 608.2b, 120.3c: divided as it is cast among a creature, a planeswalker and a player; the Calf's share is lost with it, the others stay
    @Test
    fun theBarragesDivisionStaysWhenATargetHasGone() = scenario(players = 3) {
        alice.battlefield(*Array(8) { "Mountain" })
        alice.hand(barrage)
        bob.battlefield(calf)
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 4))
        bob.hand(unmaking)
        alice.casts(barrage)
        assertEquals(0, decision<Decision.Targets>().min)
        assertEquals(5, decision<Decision.Targets>().max)
        answer(Answer.Targets(listOf(target(calf), target(sage), target("carol"))))
        answer(Answer.Division(listOf(Share(target(calf), 2), Share(target(sage), 1), Share(target("carol"), 2))))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        bob.castsWithoutCosts(unmaking, target = calf)
        resolveAll()
        expect {
            alice.graveyard has barrage
            bob.graveyard has calf
            sage.counters(CounterKind.Loyalty) shouldBe 3
            carol.life shouldBe 18
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // ---- Zealot of the Forge Pits

    // CR 700.5, 608.2h, 113.7a: the devotion is counted as the trigger resolves: the Zealot's own symbol, the Ogre's and the Dryad's two hybrid ones,
    // not Bob's Ogre; with the Zealot gone its own is missing, and it still deals the damage
    @Test
    fun theZealotBurnsEachOpponentForTheDevotionAtResolution() {
        for ((killed, life) in listOf(false to 16, true to 17)) scenario(players = 3) {
            alice.battlefield(ogre, dryad)
            alice.hand(zealot)
            bob.battlefield(ogre)
            bob.hand(unmaking)
            alice.castsWithoutCosts(zealot)
            resolve()
            // the history names a permanent that has gone by its id
            val source = if (killed) card(zealot).toString() else zealot
            if (killed) bob.castsWithoutCosts(unmaking, target = zealot)
            playOut()
            expect {
                bob.life shouldBe life
                carol.life shouldBe life
                alice.life shouldBe 20
                log mentions "$source dealt ${20 - life} damage"
            }
        }
    }

    // ---- Tyrrhemon, the Slayer King

    /** Audit (unsure) of the sacrifice costs' missing "you control", a false alarm. */
    // CR 701.21a: only creatures Alice controls pay, and "another" leaves Tyrrhemon out
    @Test
    fun tyrrhemonsCostTakesOnlyAlicesOtherCreatures() = scenario {
        alice.battlefield(tyrrhemon, calf, votary, "Mountain", "Mountain")
        bob.battlefield(behemoth)
        alice.activates(tyrrhemon, target = "bob")
        assertEquals(setOf(card(calf), card(votary)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(calf)
        playOut()
        expect {
            alice.graveyard has calf
            alice.battlefield has tyrrhemon
            bob.battlefield has behemoth
            bob.life shouldBe 18
        }
    }

    // CR 601.2h, 602.2b: with no other creature of Alice's own the cost can't be paid, whatever Bob has
    @Test
    fun tyrrhemonAloneCantSacrificeBobsCreature() {
        for (company in listOf(true, false)) scenario {
            alice.battlefield(tyrrhemon, "Mountain", "Swamp")
            if (company) alice.battlefield(calf)
            bob.battlefield(behemoth, ogre)
            assertEquals(company, canActivate(alice, tyrrhemon))
        }
    }

    // CR 113.6m, 602.2b: from the graveyard, for a creature Alice controls
    @Test
    fun tyrrhemonReturnsFromTheGraveyardForAlicesOwnCreature() = scenario {
        alice.battlefield(calf, votary, "Swamp", "Swamp")
        alice.graveyard(tyrrhemon)
        bob.battlefield(behemoth)
        alice.activates(tyrrhemon, ability = 1)
        assertEquals(setOf(card(calf), card(votary)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(votary)
        playOut()
        expect {
            alice.hand has tyrrhemon
            alice.graveyard has votary
            alice.battlefield has calf
        }
    }

    // ---- Summit Outburst

    // CR 205.3i, 608.2c, 702.12b: any land with the type Mountain, no Island; "that land's controller" is dealt the damage though the land wasn't destroyed
    @Test
    fun theOutburstBurnsAnIndestructibleMountainsController() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(outburst)
        bob.battlefield(peak, "Island")
        alice.casts(outburst)
        assertEquals((0..2).map { TargetRef.Object(card("Mountain", it)) }.toSet<TargetRef>() + target(peak), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(peak))))
        playOut()
        expect {
            alice.graveyard has outburst
            bob.battlefield has peak
            bob.life shouldBe 17
            alice.life shouldBe 20
        }
    }

    // CR 608.2h: the destroyed Mountain's last controller
    @Test
    fun theOutburstBurnsADestroyedMountainsController() = scenario(players = 3) {
        alice.hand(outburst)
        carol.battlefield("Mountain")
        alice.castsWithoutCosts(outburst, target = "Mountain")
        resolveAll()
        expect {
            carol.graveyard has "Mountain"
            carol.life shouldBe 17
            bob.life shouldBe 20
        }
    }

    // ---- Bident of the Deep Mother

    // CR 510.3a, 603.2: one trigger for each creature that hit a player, none for the Ogre that was blocked; each may be declined
    @Test
    fun theBidentDrawsForEachCreatureThatHitAPlayer() {
        for ((may, drawn) in listOf(true to 2, false to 0)) scenario {
            libraries()
            alice.battlefield(bident, calf, votary, ogre)
            bob.battlefield(behemoth)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(calf, votary, ogre)
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(behemoth to ogre)
            fightOut()
            playOut(may = may)
            expect {
                bob.life shouldBe 17
                alice.hand.size shouldBe drawn
            }
        }
    }

    // CR 508.1d, 611.2c: a rule for the turn, not a change of characteristics: Bob's untapped creatures must attack somebody, the Colt that comes after
    // the ability resolved too, the tapped Behemoth not; Carol's Heron is free in her own turn, after it has ended
    @Test
    fun theBidentSendsEveryOpponentsCreatureThatCanAttack() = scenario(players = 3) {
        libraries()
        alice.battlefield(bident, votary, "Island", "Island")
        bob.battlefield(calf, ogre)
        bob.battlefield(behemoth, tapped = true)
        bob.hand(colt)
        carol.battlefield(heron)
        turn(number = 2, active = bob, priority = alice)
        alice.activates(bident)
        resolveAll()
        bob.castsWithoutCosts(colt)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { bob.attacks(calf, ogre, defender = "carol") }
        bob.attacks(calf, ogre, colt, defender = "carol")
        fightOut()
        expect { carol.life shouldBe 12 }
        advanceTo(TurnStep.PostcombatMain, turn = 3)
        expect {
            heron.tapped shouldBe false
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    // ---- Annalist of Great Deeds

    // CR 608.2c: a creature with a counter that Alice controls, not Bob's
    @Test
    fun theAnnalistDrawsOnlyForAlicesCreatureWithACounter() {
        for ((mine, drawn) in listOf(true to 1, false to 0)) scenario {
            libraries()
            (if (mine) alice else bob).battlefield(calf, counters = listOf(p1p1 to 1))
            alice.hand(annalist)
            alice.castsWithoutCosts(annalist)
            resolveAll()
            expect {
                annalist.zone shouldBe Zone.Battlefield
                alice.hand.size shouldBe drawn
            }
        }
    }

    // CR 603.4: no intervening "if": it triggers without a counter anywhere, and one put on the Annalist in response is enough
    @Test
    fun theAnnalistAsksOnlyAsTheTriggerResolves() = scenario {
        libraries()
        alice.hand(annalist, growth)
        alice.castsWithoutCosts(annalist)
        resolve()
        assertTrue(state.stack.isNotEmpty())
        alice.castsWithoutCosts(growth, target = annalist)
        playOut()
        expect {
            annalist.counters(p1p1) shouldBe 1
            alice.hand.names shouldBe listOf("Forest")
        }
    }
}
