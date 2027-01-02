package arcanum.engine.sets.m12

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * Magic 2012 chunk 03a in play: the invented names carry the oracle text of Belltower Sphinx, Jace's Erasure, Gideon Jura, Timely Reinforcements,
 * Druidic Satchel, Goblin Bangchuckers and Alluring Siren. Jace, Memory Adept is played in M14Chunk02EquipIslandwalkMillAndUnreadScenariosTest.
 */
class M12Chunk03aUnreadScenariosTest {
    private val ox = Cards.invent("Meadow Ox of Brull", "{2}{G}", "Creature — Ox", "", "3/3")
    private val boar = Cards.invent("Broadback Plains Boar", "{1}{G}", "Creature — Boar", "", "2/2")
    private val giantess = Cards.invent("Iron Hill Giantess", "{4}{R}", "Creature — Giant", "", "5/5")
    private val raider = Cards.invent("Headlong Raider of Kesh", "{1}{R}", "Creature — Human Warrior", "Haste", "1/1")
    private val kite = Cards.invent("Tundra Gale Kite", "{1}{W}", "Creature — Bird", "Flying", "1/1")
    private val spider = Cards.invent("Snapping Root Spider", "{2}{G}", "Creature — Spider", "Reach", "2/4")
    private val idol = Cards.invent("Glowing Brass Idol", "{2}", "Artifact", "")
    private val dryad = Cards.invent("Wakeful Grove Dryad", null, "Land Creature — Forest Dryad", "", "1/1")
    private val lance = Cards.invent("Searing Triple Lance", "{2}{R}", "Instant", "Searing Triple Lance deals 3 damage to any target.")
    private val cataclysm = Cards.invent("Cataclysmic Fivefold Bolt", "{4}{R}", "Instant", "Cataclysmic Fivefold Bolt deals 5 damage to any target.")
    private val drill = Cards.invent("Twofold Insight Drill", "{2}{U}", "Instant", "Draw two cards.")

    private val riddler = Cards.invent("Obelisk Riddler", "{4}{U}", "Creature — Sphinx", """
        Flying
        Whenever a source deals damage to this creature, that source's controller mills that many cards.
    """, "2/5")
    private val recollection = Cards.invent("Musty Recollection", "{1}{U}", "Enchantment",
        "Whenever you draw a card, you may have target player mill a card.")
    private val corvin = Cards.invent("Corvin Ashguard", "{3}{W}{W}", "Legendary Planeswalker — Gideon", """
        [+2]: During target opponent's next turn, creatures that player controls attack Corvin Ashguard if able.
        [−2]: Destroy target tapped creature.
        [0]: Until end of turn, Corvin Ashguard becomes a 6/6 Human Soldier creature that's still a planeswalker. Prevent all damage that would be dealt to him this turn.
    """, loyalty = "6")
    private val column = Cards.invent("Steadfast Relief Column", "{2}{W}", "Sorcery",
        "If you have less life than an opponent, you gain 6 life. If you control fewer creatures than an opponent, create three 1/1 white Soldier creature tokens.")
    private val pouch = Cards.invent("Overgrown Pilgrim's Pouch", "{3}", "Artifact",
        "{2}, {T}: Reveal the top card of your library. If it's a creature card, create a 1/1 green Saproling creature token. If it's a land card, put that card onto the battlefield under your control. If it's a noncreature, nonland card, you gain 2 life.")
    private val goblin = Cards.invent("Bombtossing Goblin", "{2}{R}{R}", "Creature — Goblin Warrior",
        "{T}: Flip a coin. If you win the flip, this creature deals 2 damage to any target. If you lose the flip, this creature deals 2 damage to itself.", "2/2")
    private val singer = Cards.invent("Beckoning Reef Singer", "{1}{U}", "Creature — Siren",
        "{T}: Target creature an opponent controls attacks you this turn if able.", "1/1")

    private fun Scenario.fullLibraries() = listOf(alice, bob, carol).forEach { it.library(*Array(8) { "Plains" }) }
    private fun Scenario.declares(player: ScenarioPlayer, vararg attacks: Pair<String, TargetRef>) =
        perform(Input.DeclareAttackers(player.id, attacks.map { (name, at) -> Attack(card(name), at) }))
    private val loyalty = CounterKind.Loyalty

    // ---- Obelisk Riddler (Belltower Sphinx)

    // CR 120.7, 701.17a: Carol's spell is the source, so she mills; lethal damage doesn't stop the trigger (it triggers
    // as the damage is dealt, CR 603.2)
    @Test
    fun theSourcesControllerMillsAsMuchAsItDealt() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(riddler)
        carol.hand(cataclysm)
        carol.castsWithoutCosts(cataclysm, target = riddler)
        playOut()
        expect {
            alice.graveyard has riddler
            carol.library.size shouldBe 3
            bob.library.size shouldBe 8
            alice.library.size shouldBe 8
        }
    }

    // CR 109.5: your own source makes you mill
    @Test
    fun yourOwnSourceMakesYouMill() = scenario {
        alice.library("Plains", "Plains", "Plains", "Plains")
        alice.battlefield(riddler)
        alice.hand(lance)
        alice.castsWithoutCosts(lance, target = riddler)
        playOut()
        expect { alice.library.size shouldBe 1 }
    }

    // CR 510.2, 603.2c: two blockers deal their damage at once, each a source of its own: two triggers, 1 and 2 cards
    @Test
    fun eachOfTwoBlockersTriggersItOnce() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(riddler)
        bob.battlefield(kite, spider)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(riddler, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(kite to riddler, spider to riddler)
        while (pending !is Decision.Divide) passPriority()
        divideAsSuggested()
        assertEquals(2, (pending as? Decision.OrderTriggers)?.triggers?.size ?: state.stack.size)
        playOut()
        expect {
            bob.library.size shouldBe 5
            alice.library.size shouldBe 8
            carol.library.size shouldBe 8
        }
    }

    // ---- Musty Recollection (Jace's Erasure)

    // CR 121.2, 603.2c: two cards drawn one at a time are two triggers, each with its own target and choice; another player's draws are none
    @Test
    fun eachCardYouDrawMayMillOne() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(recollection)
        alice.hand(drill)
        bob.hand(drill)
        alice.castsWithoutCosts(drill)
        playOut("carol")
        expect { carol.library.size shouldBe 6 }
        bob.castsWithoutCosts(drill)
        playOut("carol")
        expect {
            carol.library.size shouldBe 6
            alice.library.size shouldBe 6
            bob.library.size shouldBe 6
        }
    }

    // CR 608.2d: declined as it resolves
    @Test
    fun theMillMayBeDeclined() = scenario {
        alice.library("Plains", "Plains", "Plains")
        bob.library("Plains", "Plains")
        alice.battlefield(recollection)
        alice.hand(drill)
        alice.castsWithoutCosts(drill)
        playOut("bob", may = false)
        expect { bob.library.size shouldBe 2 }
    }

    // ---- Corvin Ashguard (Gideon Jura)

    // CR 508.1d, 611.2a, 611.2c: every creature Carol controls in her next turn, one that came later too, must attack him and nobody else; Bob's
    // turn before it and Carol's turn after it are free
    @Test
    fun theTargetsCreaturesAttackHimInTheirNextTurn() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(corvin, counters = listOf(loyalty to 6))
        bob.battlefield(ox)
        carol.battlefield(boar)
        carol.hand(raider)
        alice.activates(corvin, ability = 0, target = "carol")
        playOut()
        expect { corvin.counters(loyalty) shouldBe 8 }
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        carol.castsWithoutCosts(raider)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        val him = TargetRef.Object(card(corvin))
        assertFails("no attack") { carol.attacks() }
        assertFails("the newcomer stays home") { declares(carol, boar to him) }
        assertFails("his controller instead of him") { declares(carol, boar to him, raider to TargetRef.Player(alice.id)) }
        assertFails("another opponent") { declares(carol, boar to TargetRef.Player(bob.id), raider to him) }
        declares(carol, boar to him, raider to him)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            corvin.counters(loyalty) shouldBe 5
            alice.life shouldBe 20
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 6)
        carol.attacks()
    }

    // CR 508.1d: with him gone there is nothing to attack
    @Test
    fun withHimGoneNothingMustAttack() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(corvin, counters = listOf(loyalty to 2))
        carol.battlefield(boar)
        carol.hand(cataclysm)
        alice.activates(corvin, ability = 0, target = "carol")
        playOut()
        carol.castsWithoutCosts(cataclysm, target = corvin)
        playOut()
        expect { alice.graveyard has corvin }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        carol.attacks()
    }

    // CR 205.1b, 615.1, 306.8: a 6/6 creature that is still a planeswalker; the prevented damage removes no loyalty
    @Test
    fun heFightsAsACreatureAndTakesNoDamage() = scenario {
        alice.battlefield(corvin, counters = listOf(loyalty to 6))
        bob.battlefield(giantess)
        alice.activates(corvin, ability = 2)
        playOut()
        expect {
            corvin.power shouldBe 6
            corvin.types.toSet() shouldBe setOf(CardType.Planeswalker, CardType.Creature)
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(corvin)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(giantess to corvin)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            corvin.counters(loyalty) shouldBe 6
            bob.graveyard has giantess
        }
    }

    // ---- Steadfast Relief Column (Timely Reinforcements)

    // CR 102.3, 608.2c: Bob alone has more life and Carol alone more creatures: both are "an opponent"
    @Test
    fun eachConditionLooksAtAnyOneOpponent() = scenario(players = 3) {
        alice.hand(column)
        alice.battlefield(boar)
        alice.life = 15
        bob.life = 16
        carol.life = 3
        carol.battlefield(ox, kite)
        alice.castsWithoutCosts(column)
        playOut()
        expect {
            alice.life shouldBe 21
            alice.battlefield.size shouldBe 4
        }
    }

    // CR 608.2c: equal isn't less or fewer, and the opponents aren't added up
    @Test
    fun equalNumbersGiveNothing() = scenario(players = 3) {
        alice.hand(column)
        alice.battlefield(boar)
        bob.battlefield(ox)
        carol.battlefield(kite)
        alice.castsWithoutCosts(column)
        playOut()
        expect {
            alice.life shouldBe 20
            alice.battlefield.size shouldBe 1
        }
    }

    // CR 608.2c: each instruction has its own condition
    @Test
    fun lessLifeAloneGivesOnlyLife() = scenario {
        alice.hand(column)
        alice.battlefield(boar)
        bob.life = 21
        alice.castsWithoutCosts(column)
        playOut()
        expect {
            alice.life shouldBe 26
            alice.battlefield.size shouldBe 1
        }
    }

    // ---- Overgrown Pilgrim's Pouch (Druidic Satchel)

    private fun Scenario.opensPouch(top: String) {
        alice.battlefield(pouch, "Plains", "Plains")
        alice.library(top, "Island")
        alice.activates(pouch)
        playOut()
    }

    // CR 701.20b: the revealed creature card stays on top
    @Test
    fun aRevealedCreatureGivesASaproling() = scenario {
        opensPouch(ox)
        expect {
            alice.battlefield has "Saproling Token"
            alice.library.names shouldBe listOf(ox, "Island")
            alice.life shouldBe 20
        }
    }

    // CR 608.2h: the land put onto the battlefield is still judged as the land card it was: no life
    @Test
    fun aRevealedLandEntersUntappedAndGivesNoLife() = scenario {
        opensPouch("Forest")
        expect {
            alice.battlefield has "Forest"
            "Forest".tapped shouldBe false
            alice.battlefield lacks "Saproling Token"
            alice.library.names shouldBe listOf("Island")
            alice.life shouldBe 20
        }
    }

    // CR 205.2b: a card that is both satisfies both instructions
    @Test
    fun aRevealedLandCreatureGivesASaprolingAndEnters() = scenario {
        opensPouch(dryad)
        expect {
            alice.battlefield has "Saproling Token"
            alice.battlefield has dryad
            alice.life shouldBe 20
        }
    }

    @Test
    fun anyOtherCardGivesLifeAndStays() = scenario {
        opensPouch(idol)
        expect {
            alice.life shouldBe 22
            alice.library.names shouldBe listOf(idol, "Island")
            alice.battlefield.size shouldBe 3
        }
    }

    // ---- Bombtossing Goblin (Goblin Bangchuckers)

    // CR 705.2, 120.3
    @Test
    fun aWonFlipHitsTheTarget() = scenario {
        alice.battlefield(goblin)
        random(Answer.CoinFlip(true))
        alice.activates(goblin, target = "bob")
        playOut()
        expect {
            bob.life shouldBe 18
            alice.battlefield has goblin
        }
    }

    @Test
    fun aLostFlipHitsTheGoblinItself() = scenario {
        alice.battlefield(goblin)
        random(Answer.CoinFlip(false))
        alice.activates(goblin, target = "bob")
        playOut()
        expect {
            bob.life shouldBe 20
            alice.graveyard has goblin
        }
    }

    // CR 608.2b: with its only target gone the ability doesn't resolve: no flip, which would be lost here
    @Test
    fun withItsTargetGoneNothingIsFlipped() = scenario {
        alice.battlefield(goblin)
        bob.battlefield(boar)
        bob.hand(lance)
        random(Answer.CoinFlip(false))
        alice.activates(goblin, target = boar)
        bob.castsWithoutCosts(lance, target = boar)
        playOut()
        expect {
            bob.graveyard has boar
            alice.battlefield has goblin
        }
    }

    // CR 113.7a, 608.2h: the Goblin killed in response still deals the damage of a won flip
    @Test
    fun theGoblinGoneStillDealsTheDamage() = scenario {
        alice.battlefield(goblin)
        bob.hand(lance)
        random(Answer.CoinFlip(true))
        alice.activates(goblin, target = "bob")
        bob.castsWithoutCosts(lance, target = goblin)
        playOut()
        expect {
            alice.graveyard has goblin
            bob.life shouldBe 18
        }
    }

    // ---- Beckoning Reef Singer (Alluring Siren)

    // CR 508.1d, 506.3: Bob's creature must attack Alice herself: not Carol, not Alice's planeswalker; the Siren's death changes nothing
    // (CR 611.2a)
    @Test
    fun theLuredCreatureAttacksTheSingersController() = scenario(players = 3) {
        alice.battlefield(singer)
        alice.battlefield(corvin, counters = listOf(loyalty to 6))
        bob.battlefield(boar, ox)
        bob.hand(lance)
        turn(number = 2, active = bob, priority = alice)
        alice.activates(singer, target = boar)
        playOut()
        bob.castsWithoutCosts(lance, target = singer)
        playOut()
        expect { alice.graveyard has singer }
        advanceTo(TurnStep.DeclareAttackers)
        assertFails("no attack") { bob.attacks() }
        assertFails("another player") { declares(bob, boar to TargetRef.Player(carol.id)) }
        assertFails("her planeswalker") { declares(bob, boar to TargetRef.Object(card(corvin))) }
        declares(bob, boar to TargetRef.Player(alice.id), ox to TargetRef.Player(carol.id))
    }

    // CR 508.1a, 508.1d: a tapped or summoning-sick creature isn't able to
    @Test
    fun aCreatureUnableToAttackStaysHome() {
        for (tapped in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(singer)
            // the turn first: a summoning-sick creature came under its controller's control in the turn under way
            turn(number = 2, active = bob, priority = alice)
            bob.battlefield(boar, tapped = tapped, sick = !tapped)
            // able to attack, so that Bob is asked; nothing requires it to
            bob.battlefield(ox)
            alice.activates(singer, target = boar)
            playOut()
            advanceTo(TurnStep.DeclareAttackers)
            bob.attacks()
        }
    }

    // CR 611.2a: "this turn" ends with Alice's own turn
    @Test
    fun luredInYourOwnTurnItIsFreeInItsControllers() = scenario(players = 3) {
        fullLibraries()
        alice.battlefield(singer)
        bob.battlefield(boar)
        alice.activates(singer, target = boar)
        playOut()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks()
    }
}
