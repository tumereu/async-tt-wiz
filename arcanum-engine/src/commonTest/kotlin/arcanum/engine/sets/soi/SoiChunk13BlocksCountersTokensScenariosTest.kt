package arcanum.engine.sets.soi

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Block
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.soi.Soi.damp
import arcanum.engine.sets.soi.Soi.dirge
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Shadows over Innistrad chunk 13 in play: conditions on attacking and blocking, a spell that can't be countered, hexproof for a player
 * and some of their creatures, and tokens for what died, transformed or lies in the graveyard.
 */
class SoiChunk13BlocksCountersTokensScenariosTest {
    private val colossus = Cards.invent("Webbed Colossus", "{4}{G}", "Creature — Spider", """
        Reach (This creature can block creatures with flying.)
        This creature can block an additional seven creatures each combat.
    """, "2/5")
    private val webspinner = Cards.invent("Thicket Webspinner", "{2}{G}", "Creature — Spider", """
        Reach
        This creature can block only creatures with flying.
    """, "3/3")
    private val snapper = Cards.invent("Silt Snapper", "{5}{U}", "Creature — Turtle",
        "This creature can't attack unless you've cast a noncreature spell this turn.", "6/6")
    private val countenance = Cards.invent("Stolen Countenance", "{X}{2}{G}{U}", "Creature — Shapeshifter", """
        This spell can't be countered.
        You may have this creature enter as a copy of any creature on the battlefield, except it enters with X additional +1/+1 counters on it.
    """, "0/0")
    private val aurelle = Cards.invent("Aurelle, Dawn's Mercy", "{3}{G}{W}", "Legendary Creature — Angel", """
        Flying
        You and Humans you control have hexproof.
        {2}, Exile a card from your graveyard: Create a 1/1 white Human Soldier creature token.
    """, "4/5")
    private val wolf = Cards.invent("Denwood Wolf", "{2}{R}", "Creature — Wolf",
        "This creature can't block unless you control another Wolf or Werewolf.", "3/3")
    private val pledged = Cards.invent("Hestrel's Pledged", "{1}{B}", "Creature — Vampire Soldier", """
        Flying
        This creature can't block.
        {R}: Target Vampire gains haste until end of turn.
    """, "2/1")
    private val unwrite = Cards.invent("Unwrite Being", "{2}{U}", "Instant",
        "Counter target creature spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.")
    private val rite = Cards.invent("Rite of the Scarlet Line", "{1}{B}", "Enchantment",
        "{1}, Discard a card: Create a 1/1 black Vampire Knight creature token with lifelink. Activate only once each turn.")
    private val coven = Cards.invent("Coven of the Swelling Moon", "{4}{G}", "Creature — Human Shaman",
        "Whenever a permanent you control transforms into a non-Human creature, create a 2/2 green Wolf creature token.", "5/4")
    private val corpseHauler = Cards.invent("Mudflat Corpse Hauler", "{3}{U}", "Creature — Zombie", """
        When this creature enters, create a 2/2 black Zombie creature token.
        {2}{B}: Target Zombie gains deathtouch until end of turn.
    """, "1/1")
    private val herald = Cards.invent("Herald of the Restless", "{4}{W}", "Creature — Spirit", """
        Flying
        When this creature enters, if a creature died this turn, create a 1/1 white Spirit creature token with flying.
    """, "2/4")
    private val surge = Cards.invent("Surge of the Drowned", "{5}{U}", "Sorcery",
        "Create a tapped 2/2 black Zombie creature token for each instant and sorcery card in your graveyard.")

    private val cinders = Cards.invent("Stray Cinders", "{R}", "Instant", "Stray Cinders deals 3 damage to any target.")
    private val shapeling = Cards.invent("Grizzled Shapeling", "{2}{G}", "Creature — Human Werewolf", "", "2/2")
    private val farrier = Cards.inventFaces("Transform",
        face("Moonstirred Farrier", "{1}{R}", "Creature — Human Werewolf", "{1}: Transform this creature.", "2/1", null, null),
        face("Moonmad Farrier", null, "Creature — Werewolf", "{1}: Transform this creature.", "3/3", null, "R"))
    private val reliquary = Cards.inventFaces("Transform",
        face("Latched Reliquary", "{2}", "Artifact", "{1}: Transform this artifact.", null, null, null),
        face("Opened Reliquary", null, "Artifact", "{T}: Add {C}.", null, null, null))

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }
    private fun Scenario.offered(): Set<TargetRef> = decision<Decision.Targets>().options.toSet()

    private fun Scenario.faceOf(name: String): Int? = state.obj(card(name))?.face

    /** Alice attacks Bob with nine Drudges; Bob's Colossus blocks the first [count]. */
    private fun Scenario.blockDrudges(count: Int) {
        perform(Input.DeclareBlockers(bob.id, (0 until count).map { Block(card(colossus), card(drudge, it)) }))
    }
    private fun Scenario.nineDrudgesAttack() {
        alice.battlefield(*lands(drudge, 9))
        bob.battlefield(colossus)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, (0 until 9).map { Attack(card(drudge, it), TargetRef.Player(bob.id)) }))
        advanceTo(TurnStep.DeclareBlockers)
    }

    // CR 509.1a, 509.1b: one creature and seven more; the ninth Drudge gets through
    @Test
    fun theColossusBlocksEightCreatures() = scenario {
        nineDrudgesAttack()
        blockDrudges(8)
        while (pending !is Decision.Divide) passPriority()
        divideAsSuggested()
        expect {
            bob.life shouldBe 18
            bob.graveyard has colossus
        }
    }

    // CR 509.1b
    @Test
    fun theColossusCantBlockNineCreatures() = scenario {
        nineDrudgesAttack()
        assertFails { blockDrudges(9) }
    }

    // CR 509.1b: the restriction is on what it blocks; a creature without flying isn't something it can block
    @Test
    fun theWebspinnerBlocksOnlyFlyingCreatures() = scenario {
        alice.battlefield(drudge, fenHeron)
        bob.battlefield(webspinner)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge, fenHeron)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(webspinner to drudge) }
        bob.blocks(webspinner to fenHeron)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has fenHeron
            bob.life shouldBe 18
        }
    }

    // CR 508.1c: neither your creature spell nor an opponent's noncreature spell lets it attack
    @Test
    fun theSnapperWaitsForYourOwnNoncreatureSpell() = scenario(players = 3) {
        alice.battlefield(snapper, "Swamp", "Swamp")
        alice.hand(drudge)
        bob.battlefield("Mountain")
        bob.hand(cinders)
        alice.casts(drudge)
        playOut()
        alice.passes()
        bob.casts(cinders, target = "carol")
        playOut()
        expect {
            alice.battlefield has drudge
            carol.life shouldBe 17
        }
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { alice.attacks(snapper, defender = "bob") }
    }

    // CR 508.1c
    @Test
    fun theSnapperAttacksAfterANoncreatureSpell() = scenario {
        alice.battlefield(snapper, "Island")
        alice.hand(lantern)
        alice.casts(lantern)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(snapper)
        expect { snapper.tapped shouldBe true }
    }

    /** Alice casts the Countenance for X = 3 (a Drudge on the battlefield) and Bob tries to counter it. */
    private fun Scenario.countenanceCast() {
        alice.battlefield(*lands("Forest", 4), *lands("Island", 3), drudge)
        alice.hand(countenance)
        bob.battlefield(*lands("Island", 3))
        bob.hand(unwrite)
        alice.casts(countenance, x = 3)
        alice.passes()
        bob.casts(unwrite, target = countenance)
    }

    // CR 113.6g, 101.2: it is a legal target, isn't countered, so isn't exiled either; CR 107.3m: X counters on the copy
    @Test
    fun theCountenanceCantBeCounteredNorExiled() = scenario {
        countenanceCast()
        playOut(drudge)
        expect {
            bob.graveyard has unwrite
            alice.exile.isEmpty()
            countenance.zone shouldBe Zone.Battlefield
            countenance.counters(CounterKind.PowerToughness(1, 1)) shouldBe 3
            countenance.power shouldBe 5
        }
    }

    // CR 707.9: the counters are part of entering as a copy; declined, it is a 0/0 without them (CR 704.5f)
    @Test
    fun theCountenanceThatCopiesNothingDies() = scenario {
        countenanceCast()
        playOut(may = false)
        expect { alice.graveyard has countenance }
    }

    // CR 701.6a, 614.6: countered, a creature spell goes to its owner's exile
    @Test
    fun theUnwrittenCreatureIsExiled() = scenario {
        alice.battlefield(*lands("Plains", 3))
        alice.hand(hauler)
        bob.battlefield(*lands("Island", 3))
        bob.hand(unwrite)
        alice.casts(hauler)
        alice.passes()
        bob.casts(unwrite, target = hauler)
        playOut()
        expect {
            alice.exile has hauler
            alice.graveyard.isEmpty()
        }
    }

    // CR 702.11b, 702.11c: no opponent can target Alice or her Human; Aurelle herself, an Angel, and the Drudge can be
    @Test
    fun aurelleShieldsYouAndYourHumansFromOpponents() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(aurelle, hauler, drudge)
        bob.battlefield("Mountain", shapeling)
        bob.hand(cinders)
        bob.casts(cinders)
        expect {
            offered() shouldBe setOf(target("bob"), target("carol"), target(aurelle), target(drudge), target(shapeling))
        }
    }

    // CR 702.11b, 702.11c
    @Test
    fun aurellesControllerMayTargetHerselfAndHerHumans() = scenario {
        alice.battlefield(aurelle, hauler, "Mountain")
        alice.hand(cinders)
        alice.casts(cinders)
        expect { offered() shouldBe setOf(target("alice"), target("bob"), target(aurelle), target(hauler)) }
    }

    // CR 118.3: only a card in the payer's own graveyard pays (audit false alarm); the new Human has hexproof (CR 611.3a)
    @Test
    fun aurelleExilesOnlyFromHerControllersGraveyard() = scenario(players = 3) {
        alice.battlefield(aurelle, drudge, "Plains", "Plains")
        bob.graveyard(lantern)
        carol.graveyard(damp)
        assertFalse(canActivate(alice, aurelle))
        move(drudge, Zone.Graveyard)
        assertTrue(canActivate(alice, aurelle))
        alice.activates(aurelle)
        playOut(drudge)
        expect {
            alice.exile has drudge
            bob.graveyard has lantern
            carol.graveyard has damp
            "Human Soldier Token" hasKeyword Keyword.Hexproof.kind
        }
        assertEquals(1, tokens("Human Soldier Token").size)
    }

    // CR 509.1b: it isn't "another" itself, and Alice's Werewolf isn't Bob's
    @Test
    fun theLoneWolfCantBlock() = scenario {
        alice.battlefield(drudge, shapeling)
        bob.battlefield(wolf, hauler)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(wolf to drudge) }
    }

    // CR 509.1b
    @Test
    fun theWolfBlocksBesideAWerewolf() = scenario {
        alice.battlefield(drudge)
        bob.battlefield(wolf, shapeling)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(wolf to drudge)
        advanceTo(TurnStep.EndOfCombat)
        expect { alice.graveyard has drudge }
    }

    // CR 702.10b: the Vampire that came this turn gives itself haste; the Drudge is no Vampire
    @Test
    fun thePledgedRushesInAtOnce() = scenario {
        alice.battlefield(drudge, "Mountain")
        alice.battlefield(pledged, sick = true)
        alice.activates(pledged)
        expect { offered() shouldBe setOf(target(pledged)) }
        playOut(pledged)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(pledged)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // CR 509.1b
    @Test
    fun thePledgedCantBlock() = scenario {
        alice.battlefield(drudge)
        bob.battlefield(pledged, hauler)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(pledged to drudge) }
    }

    // CR 602.5b: once each turn, an opponent's turn being another one; its cost can still be paid when the second is refused
    @Test
    fun theRiteMakesOneKnightEachTurn() = scenario {
        alice.battlefield(rite, "Swamp", "Swamp", "Swamp")
        alice.hand(damp, lantern, dirge)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        alice.activates(rite)
        playOut(damp)
        expect {
            alice.graveyard has damp
            "Vampire Knight Token" hasKeyword Keyword.Lifelink.kind
        }
        assertFalse(canActivate(alice, rite))
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.passes()
        assertTrue(canActivate(alice, rite))
        alice.activates(rite)
        playOut(lantern)
        assertEquals(2, tokens("Vampire Knight Token").size)
    }

    // CR 701.27f: into a Werewolf that is no Human, yes; back into a Human, into an artifact, or an opponent's permanent, no
    @Test
    fun theCovenCallsAWolfOnlyForANonHumanCreatureOfYours() = scenario {
        alice.battlefield(coven, farrier, reliquary, *lands("Forest", 3))
        bob.battlefield(shapeling)
        alice.activates(farrier)
        playOut()
        assertEquals(1, tokens("Wolf Token").size)
        alice.activates(farrier)
        playOut()
        alice.activates(reliquary)
        playOut()
        expect {
            faceOf(farrier) shouldBe 0
            faceOf(reliquary) shouldBe 1
        }
        assertEquals(1, tokens("Wolf Token").size)
    }

    // CR 701.27f, 109.5
    @Test
    fun theCovenIgnoresAnOpponentsWerewolf() = scenario(players = 3) {
        alice.battlefield(coven)
        bob.battlefield(farrier, "Mountain")
        alice.passes()
        bob.activates(farrier)
        playOut()
        expect { faceOf(farrier) shouldBe 1 }
        assertEquals(0, tokens("Wolf Token").size)
    }

    // CR 115.1, 702.2b: any Zombie, whoever controls it, and it kills what it damages
    @Test
    fun theCorpseHaulerPoisonsAZombie() = scenario {
        val tuskbeast = Cards.invent("Hulking Tuskbeast", "{5}{G}", "Creature — Beast", "", "6/6")
        alice.battlefield(corpseHauler, hauler, *lands("Swamp", 3))
        bob.battlefield(drudge, tuskbeast)
        alice.activates(corpseHauler)
        expect { offered() shouldBe setOf(target(corpseHauler), target(drudge)) }
        playOut(corpseHauler)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(corpseHauler)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(tuskbeast to corpseHauler)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has corpseHauler
            bob.graveyard has tuskbeast
        }
    }

    // CR 603.4, 700.4: an opponent's creature that died before counts
    @Test
    fun theHeraldBringsASpiritForTheDead() = scenario {
        alice.battlefield("Mountain", *lands("Plains", 5))
        alice.hand(cinders, herald)
        bob.battlefield(fenHeron)
        alice.casts(cinders, target = fenHeron)
        playOut()
        alice.casts(herald)
        playOut()
        expect {
            bob.graveyard has fenHeron
            "Spirit Token" hasKeyword Keyword.Flying.kind
            "Spirit Token".controller shouldBe alice.id
        }
    }

    // CR 603.4, 700.4: a creature card put into a graveyard from elsewhere didn't die
    @Test
    fun theHeraldBringsNothingWhenNoCreatureDied() = scenario {
        alice.battlefield(*lands("Plains", 5))
        alice.hand(herald, drudge)
        move(drudge, Zone.Graveyard)
        alice.casts(herald)
        playOut()
        expect { alice.battlefield has herald }
        assertEquals(0, tokens("Spirit Token").size)
    }

    // CR 608.2n: the Surge itself is still on the Stack as it counts; a creature card and an opponent's sorcery don't count
    @Test
    fun theSurgeCountsInstantsAndSorceriesButNotItself() = scenario {
        alice.battlefield(*lands("Island", 6))
        alice.hand(surge)
        alice.graveyard(dirge, cinders, hauler)
        bob.graveyard(unwrite)
        alice.casts(surge)
        playOut()
        expect {
            alice.graveyard has surge
            "Zombie Token".tapped shouldBe true
        }
        assertEquals(2, tokens("Zombie Token").size)
    }
}
