package arcanum.engine.sets.m12

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.PlayerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Magic 2012 chunk 04a in play: the invented names carry the oracle text of Sorin Markov, Sutured Ghoul, Blood Seeker, Smallpox, Call to the Grave
 * and Doubling Chant.
 */
class M12Chunk04aUnreadScenariosTest {
    private val ox = Cards.invent("Ashen Hill Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val boar = Cards.invent("Marsh Path Boar", "{1}{G}", "Creature — Boar", "", "2/2")
    private val kite = Cards.invent("Gale Ridge Kite", "{1}{W}", "Creature — Bird", "Flying", "1/1")
    private val mammoth = Cards.invent("Pale Steppe Mammoth", "{4}{W}", "Creature — Elephant", "", "4/5")
    private val dead = Cards.invent("Plodding Dead of Orl", "{2}{B}", "Creature — Zombie", "", "2/3")
    private val viper = Cards.invent("Nightcoil Viper of Orl", "{1}{G}", "Creature — Snake", "Flash", "2/1")
    private val grove = Cards.invent("Mossroot Grove Dryad", null, "Land Creature — Forest Dryad", "", "1/1")
    private val giant = Cards.invent("Acreborn Giant of Orl", "{3}{G}", "Creature — Giant",
        "Acreborn Giant of Orl's power and toughness are each equal to the number of lands you control.", "*/*")
    private val drifter = Cards.invent("Twinface Drifter of Orl", "{3}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val waking = Cards.invent("Second Waking of Orl", "{3}{B}", "Sorcery", "Put target creature card from a graveyard onto the battlefield under your control.")
    private val spareHour = Cards.invent("Spare Hour of Orl", "{3}{U}{U}", "Sorcery", "Take an extra turn after this one.")
    private val quietEnd = Cards.invent("Quiet End of Orl", "{B}", "Instant", "Destroy target creature.")
    private val lure = Cards.invent("Beckoning Hand of Orl", "{2}{U}", "Instant", "Gain control of target creature.")
    private val hearth = Cards.invent("Warm Hearth Shrine of Orl", "{W}", "Enchantment", "Whenever one or more creatures you control enter, you gain 1 life.")
    private val draught = Cards.invent("Glad Draught Shrine of Orl", "{W}", "Enchantment", "Whenever you gain life, draw a card.")
    private val owl = Cards.invent("Ledgerwatch Owl of Orl", "{2}{U}", "Creature — Owl", "Whenever an opponent searches their library, put a +1/+1 counter on this creature.", "1/1")

    private val vesh = Cards.invent("Sablethorn Vesh", "{3}{B}{B}{B}", "Legendary Planeswalker — Sorin", """
        [+2]: Sablethorn Vesh deals 2 damage to any target and you gain 2 life.
        [−3]: Target opponent's life total becomes 10.
        [−7]: You control target player during that player's next turn.
    """, loyalty = "4")
    private val hulk = Cards.invent("Patchwork Gravehulk", "{4}{B}{B}{B}", "Creature — Zombie", """
        Trample
        As this creature enters, exile any number of creature cards from your graveyard.
        Patchwork Gravehulk's power is equal to the total power of the exiled cards and its toughness is equal to their total toughness.
    """, "*/*")
    private val watcher = Cards.invent("Tallow Street Watcher", "{1}{B}", "Creature — Vampire Shaman",
        "Whenever a creature an opponent controls enters, you may have that player lose 1 life.", "1/1")
    private val reaping = Cards.invent("Pocked Reaping", "{B}{B}", "Sorcery",
        "Each player loses 1 life, discards a card, sacrifices a creature of their choice, then sacrifices a land of their choice.")
    private val barrow = Cards.invent("Call of the Drowned Barrow", "{4}{B}", "Enchantment", """
        At the beginning of each player's upkeep, that player sacrifices a non-Zombie creature of their choice.
        At the beginning of the end step, if no creatures are on the battlefield, sacrifice this enchantment.
    """)
    private val canticle = Cards.invent("Herdcall Canticle", "{5}{G}", "Sorcery",
        "For each creature you control, you may search your library for a creature card with the same name as that creature. Put those cards onto the battlefield, then shuffle.")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(8) { "Plains" }) }
    private fun Scenario.deciders(): List<PlayerId> = players.map { Host.decider(state, it.id) }
    /** The names of the cards the open choice offers. */
    private fun Scenario.offered(): List<String?> = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.sortedBy { it }
    /** Passes until the Stack is empty or something is asked. */
    private fun Scenario.untilAsked() { while (pending == null && state.stack.isNotEmpty()) if (state.priority.holder == null) resolve() else allPass() }

    // ---- Sablethorn Vesh (Sorin Markov)

    // CR 120.3, 119.3: 2 damage to any target, and 2 life
    @Test
    fun veshsFirstAbilityDrains() = scenario(players = 3) {
        alice.battlefield(vesh, counters = listOf(CounterKind.Loyalty to 4))
        alice.activates(vesh, ability = 0, target = "carol")
        playOut()
        expect {
            carol.life shouldBe 18
            alice.life shouldBe 22
            vesh.loyalty shouldBe 6
        }
    }

    // CR 119.5: from 20 Bob loses 10; from 4 he gains 6, which is life gained (his Shrine draws a card)
    @Test
    fun aLifeTotalBecomesTenFromAboveOrBelow() {
        for ((before, drawn) in listOf(20 to 0, 4 to 1)) scenario(players = 3) {
            libraries()
            alice.battlefield(vesh, counters = listOf(CounterKind.Loyalty to 4))
            bob.battlefield(draught)
            bob.life = before
            alice.activates(vesh, ability = 1, target = "bob")
            playOut()
            expect {
                bob.life shouldBe 10
                bob.hand.size shouldBe drawn
                carol.life shouldBe 20
                vesh.loyalty shouldBe 1
            }
        }
    }

    // CR 724.1, 724.3, 724.5: Carol stays the active player and controls her permanents, but Alice decides for her: what Carol sacrifices, and whom
    // she attacks; Bob's own choices stay his
    @Test
    fun theTurnsDecisionsAreAlices() = scenario(players = 3) {
        libraries()
        alice.battlefield(vesh, counters = listOf(CounterKind.Loyalty to 7))
        bob.battlefield(barrow, dead)
        carol.battlefield(ox, boar)
        alice.activates(vesh, ability = 2, target = "carol")
        playOut()
        expect { alice.graveyard has vesh }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(players.map { it.id }, deciders())
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(carol.id, state.turn.active)
        assertEquals(listOf(alice.id, bob.id, alice.id), deciders())
        untilAsked()
        // the choice is Carol's by the rules, and Alice makes it
        assertEquals(carol.id, pending!!.player)
        assertEquals(alice.id, Host.decider(state, pending!!.player))
        assertEquals(listOf<String?>(ox, boar).sortedBy { it }, offered())
        carol.chooses(ox)
        playOut()
        expect { carol.graveyard has ox }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        carol.attacks(boar, defender = "bob")
        advanceTo(TurnStep.End, turn = 3)
        expect { bob.life shouldBe 18 }
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(players.map { it.id }, deciders())
    }

    // CR 724.1, 500.7: the next turn Carol takes is an extra one right after this; the control is over when it ends, so her usual turn is her own
    @Test
    fun anExtraTurnIsTheNextTurn() = scenario(players = 3) {
        libraries()
        alice.battlefield(vesh, counters = listOf(CounterKind.Loyalty to 7))
        carol.hand(spareHour)
        alice.activates(vesh, ability = 2, target = "carol")
        playOut()
        carol.castsWithoutCosts(spareHour)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(carol.id, state.turn.active)
        assertEquals(listOf(alice.id, bob.id, alice.id), deciders())
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(bob.id, state.turn.active)
        assertEquals(players.map { it.id }, deciders())
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(carol.id, state.turn.active)
        assertEquals(players.map { it.id }, deciders())
    }

    // CR 724.1, 500.7: an extra turn Carol takes after the controlled one is her own
    @Test
    fun anExtraTurnAfterTheControlledOneIsHerOwn() = scenario(players = 3) {
        libraries()
        alice.battlefield(vesh, counters = listOf(CounterKind.Loyalty to 7))
        carol.hand(spareHour)
        alice.activates(vesh, ability = 2, target = "carol")
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(alice.id, Host.decider(state, carol.id))
        carol.castsWithoutCosts(spareHour)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(carol.id, state.turn.active)
        assertEquals(players.map { it.id }, deciders())
    }

    // ---- Patchwork Gravehulk (Sutured Ghoul)

    // CR 614.12a, 607.2a: two of Alice's three creature cards, a 3/3 and a 4/5: a 7/8; Bob's card and the land card aren't offered
    @Test
    fun theHulkIsAsBigAsWhatItExiled() = scenario {
        alice.graveyard(ox, boar, mammoth, "Plains")
        bob.graveyard(kite)
        alice.hand(hulk)
        alice.castsWithoutCosts(hulk)
        untilAsked()
        assertEquals(listOf<String?>(ox, boar, mammoth).sortedBy { it }, offered())
        alice.chooses(ox, mammoth)
        // it's that big as it enters: nobody could respond in between (a replacement effect, CR 614.1c)
        expect {
            hulk.zone shouldBe Zone.Battlefield
            hulk.power shouldBe 7
            hulk.toughness shouldBe 8
            boar.zone shouldBe Zone.Graveyard
            stack.isEmpty()
        }
        // CR 400.7: a card that left exile is no longer one of them
        move(ox, Zone.Graveyard)
        settle()
        expect {
            hulk.power shouldBe 4
            hulk.toughness shouldBe 5
        }
        move(mammoth, Zone.Graveyard)
        settle()
        expect { hulk.zone shouldBe Zone.Graveyard }
    }

    // CR 107.1c, 704.5f: none at all is allowed: a 0/0 that dies
    @Test
    fun theHulkMayExileNothing() = scenario {
        alice.graveyard(ox)
        alice.hand(hulk)
        alice.castsWithoutCosts(hulk)
        untilAsked()
        alice.answers(Answer.Objects(emptyList()))
        expect {
            hulk.zone shouldBe Zone.Graveyard
            ox.zone shouldBe Zone.Graveyard
        }
    }

    // CR 614.13a: returned from the graveyard it isn't among the cards it can exile
    @Test
    fun theHulkCantExileItself() = scenario {
        alice.graveyard(hulk, boar)
        alice.hand(waking)
        alice.castsWithoutCosts(waking, target = hulk)
        untilAsked()
        assertEquals(listOf<String?>(boar), offered())
        alice.chooses(boar)
        expect {
            hulk.power shouldBe 2
            hulk.toughness shouldBe 2
        }
    }

    // CR 604.3: an exiled card's own characteristic-defining ability still works, so the size follows its owner's lands
    @Test
    fun theHulkCountsACardWhoseSizeChanges() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.graveyard(giant, boar)
        alice.hand(hulk, "Forest")
        alice.castsWithoutCosts(hulk)
        playOut(giant, boar)
        expect { hulk.power shouldBe 4 }
        alice.plays("Forest")
        expect {
            hulk.power shouldBe 5
            hulk.toughness shouldBe 5
        }
    }

    // CR 707.5, 607.2a: a copy entering exiles cards of its own and is as big as those
    @Test
    fun aCopyOfTheHulkHasItsOwnCards() = scenario {
        alice.graveyard(ox, boar)
        alice.hand(hulk, drifter)
        alice.castsWithoutCosts(hulk)
        playOut(ox)
        alice.castsWithoutCosts(drifter)
        playOut(hulk, boar)
        expect {
            hulk.power shouldBe 3
            drifter.power shouldBe 2
            boar.zone shouldBe Zone.Exile
        }
    }

    // ---- Tallow Street Watcher (Blood Seeker)

    // CR 603.2, 608.2d: Bob's creature: Alice is asked, and Bob alone loses 1 life, or nobody
    @Test
    fun theWatcherMakesThatPlayerLoseLifeIfAliceWants() {
        for (yes in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(watcher)
            bob.hand(ox)
            bob.castsWithoutCosts(ox)
            untilAsked()
            assertEquals(alice.id, decision<Decision.May>().player)
            answer(Answer.YesNo(yes))
            expect {
                players.map { it.life } shouldBe listOf(20, if (yes) 19 else 20, 20)
                stack.isEmpty()
            }
        }
    }

    // CR 110.2a: a creature Bob puts onto the battlefield from Carol's graveyard under his control: Bob loses the life; Alice's own sets nothing off
    @Test
    fun theWatcherLooksAtTheController() = scenario(players = 3) {
        alice.battlefield(watcher)
        alice.hand(boar)
        bob.hand(waking)
        carol.graveyard(ox)
        bob.castsWithoutCosts(waking, target = ox)
        playOut()
        expect { players.map { it.life } shouldBe listOf(20, 19, 20) }
        alice.castsWithoutCosts(boar)
        playOut()
        expect {
            boar.zone shouldBe Zone.Battlefield
            players.map { it.life } shouldBe listOf(20, 19, 20)
        }
    }

    // CR 603.2, 110.2a: "that player" is the one who controlled it as it entered, though Carol gains control of it before the ability resolves
    @Test
    fun theWatchersPlayerStaysTheOneItEnteredUnder() = scenario(players = 3) {
        alice.battlefield(watcher)
        bob.hand(ox)
        carol.hand(lure)
        bob.castsWithoutCosts(ox)
        while (card(ox) !in state.battlefield) if (state.priority.holder == null) resolve() else allPass()
        assertEquals(1, state.stack.size)
        carol.castsWithoutCosts(lure, target = ox)
        playOut()
        expect {
            ox.controller shouldBe carol.id
            players.map { it.life } shouldBe listOf(20, 19, 20)
        }
    }

    // ---- Pocked Reaping (Smallpox)

    /** Resolves the Stack, each player choosing what [picks] has of what they're offered; gives who chose what, in order. */
    private fun Scenario.choices(vararg picks: String): List<Pair<PlayerId, String>> {
        val made = mutableListOf<Pair<PlayerId, String>>()
        untilAsked()
        while (pending is Decision.ChooseObjects) {
            val name = picks.first { it in offered() }
            made += pending!!.player to name
            player(pending!!.player).chooses(name)
            untilAsked()
        }
        assertEquals(null, pending)
        return made
    }

    // CR 608.2e, 101.4: each action in turn order from the active player (Bob), finished by all before the next one's choices; Bob, at 1 life, still does
    // all of it and loses afterwards (CR 704.3)
    @Test
    fun theReapingGoesActionByActionInTurnOrder() = scenario(players = 3) {
        turn(2, bob)
        bob.life = 1
        alice.hand(kite, "Plains")
        alice.battlefield(ox, boar, "Mountain", "Swamp")
        bob.hand(reaping, kite, "Plains")
        bob.battlefield(ox, mammoth, "Mountain", "Swamp")
        carol.battlefield(boar, mammoth, "Island", "Forest")
        bob.castsWithoutCosts(reaping)
        assertEquals(listOf(
            bob.id to kite, alice.id to kite,
            bob.id to mammoth, carol.id to mammoth, alice.id to boar,
            bob.id to "Mountain", carol.id to "Island", alice.id to "Mountain",
        ), choices(kite, mammoth, boar, "Mountain", "Island"))
        expect {
            alice.life shouldBe 19
            carol.life shouldBe 19
            state.player(bob.id).lost shouldBe true
            alice.graveyard.names.toSet() shouldBe setOf(kite, boar, "Mountain")
            carol.graveyard.names.toSet() shouldBe setOf(mammoth, "Island")
        }
    }

    // CR 608.2c, 609.3: a player with no hand and no creature still sacrifices a land; a land sacrificed as the creature leaves another land for the last action
    @Test
    fun theReapingTakesWhatEachPlayerHas() = scenario(players = 3) {
        alice.hand(reaping)
        bob.battlefield("Plains")
        carol.battlefield(grove, "Island")
        alice.castsWithoutCosts(reaping)
        playOut()
        expect {
            players.map { it.life } shouldBe listOf(19, 19, 19)
            bob.graveyard has "Plains"
            carol.graveyard has grove
            carol.graveyard has "Island"
            carol.battlefield.isEmpty()
        }
    }

    // ---- Call of the Drowned Barrow (Call to the Grave)

    // CR 101.4, 701.21a: in Bob's upkeep Bob chooses, his Zombie not among them; Carol, with only a Zombie, sacrifices nothing in hers
    @Test
    fun theBarrowTakesANonZombieOfTheActivePlayer() = scenario(players = 3) {
        libraries()
        alice.battlefield(barrow, kite)
        bob.battlefield(ox, boar, dead)
        carol.battlefield(dead)
        advanceTo(TurnStep.Upkeep, turn = 2)
        untilAsked()
        assertEquals(bob.id, pending!!.player)
        assertEquals(listOf<String?>(ox, boar).sortedBy { it }, offered())
        bob.chooses(boar)
        expect { bob.battlefield.names shouldBe listOf(ox, dead) }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect {
            carol.battlefield.names shouldBe listOf(dead)
            alice.battlefield.names shouldBe listOf(barrow, kite)
        }
    }

    // CR 603.4: any player's end step with no creature at all: it's sacrificed; a Zombie, whoever has it, keeps it
    @Test
    fun theBarrowGoesWhenNoCreatureIsLeft() {
        for (left in listOf(true, false)) scenario(players = 3) {
            libraries()
            alice.battlefield(barrow)
            if (left) carol.battlefield(dead)
            turn(2, bob)
            advanceTo(TurnStep.End)
            assertEquals(!left, state.stack.isNotEmpty())
            playOut()
            expect { barrow.zone shouldBe if (left) Zone.Battlefield else Zone.Graveyard }
        }
    }

    // CR 603.4: checked again as it resolves: a creature that entered meanwhile keeps it
    @Test
    fun aCreatureInResponseKeepsTheBarrow() = scenario(players = 3) {
        libraries()
        alice.battlefield(barrow)
        bob.hand(viper)
        advanceTo(TurnStep.End)
        bob.castsWithoutCosts(viper)
        playOut()
        expect {
            viper.zone shouldBe Zone.Battlefield
            barrow.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.4: the last creature gone only after the end step began: it didn't trigger
    @Test
    fun aCreatureDyingInTheEndStepIsTooLate() = scenario(players = 3) {
        libraries()
        alice.battlefield(barrow)
        alice.hand(quietEnd)
        bob.battlefield(ox)
        advanceTo(TurnStep.End)
        alice.castsWithoutCosts(quietEnd, target = ox)
        playOut()
        expect {
            ox.zone shouldBe Zone.Graveyard
            barrow.zone shouldBe Zone.Battlefield
        }
    }

    // ---- Herdcall Canticle (Doubling Chant)

    /** Casts the Canticle and answers the question about each creature with [wanted] of its name, finding one card where one is offered; gives the questions'
     * creatures in order. */
    private fun Scenario.canticle(by: ScenarioPlayer = alice, wanted: (String?) -> Boolean): List<String?> {
        by.hand(canticle)
        by.castsWithoutCosts(canticle)
        untilAsked()
        val asked = mutableListOf<String?>()
        while (pending is Decision.May) {
            val about = nameOf(state.objOrThrow(state.pending!!.about.single()))
            asked += about
            answer(Answer.YesNo(wanted(about)))
            (pending as? Decision.ChooseObjects)?.let { d ->
                // CR 201.2a: only cards with that creature's name
                assertTrue(offered().all { it == about }, "offered for $about: ${offered()}")
                answer(Answer.Objects(d.options.take(1)))
            }
            untilAsked()
        }
        assertEquals(null, pending)
        return asked
    }

    // CR 701.23h, 608.2c: one card for each Boar and one for the Kite, no card twice, the others left; together one search for the opponents' Owls
    // and one arrival for the Shrine
    @Test
    fun theCanticleFindsOneForEachCreature() = scenario(players = 3) {
        alice.battlefield(boar, boar, kite, hearth)
        alice.library(boar, kite, ox, boar, boar, "Forest")
        bob.battlefield(owl)
        carol.battlefield(ox)
        assertEquals(listOf<String?>(boar, boar, kite), canticle { true })
        expect {
            alice.battlefield.names.groupingBy { it }.eachCount() shouldBe mapOf<String?, Int>(boar to 4, kite to 2, hearth to 1)
            alice.library.names.groupingBy { it }.eachCount() shouldBe mapOf<String?, Int>(ox to 1, boar to 1, "Forest" to 1)
            alice.life shouldBe 21
            owl.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            log mentions "Shuffle(player=${alice.id}"
        }
    }

    // CR 608.2d: each search is a choice of its own: none for the Kite
    @Test
    fun theCanticleMaySkipACreature() = scenario {
        alice.battlefield(boar, kite)
        alice.library(boar, kite, "Forest")
        canticle { it == boar }
        expect {
            alice.battlefield.names.count { it == boar } shouldBe 2
            alice.battlefield.names.count { it == kite } shouldBe 1
            alice.library has kite
        }
    }

    // CR 608.2c: nothing searched for, so no opponent sees a search, but the shuffle is no part of that choice
    @Test
    fun theCanticleShufflesWithoutASearch() = scenario {
        alice.battlefield(boar)
        alice.library(boar, "Forest")
        bob.battlefield(owl)
        canticle { false }
        expect {
            alice.battlefield.names shouldBe listOf(boar)
            owl.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
            log mentions "Shuffle(player=${alice.id}"
        }
    }

    // CR 201.2a: a face-down creature has no name, so nothing has the same one
    @Test
    fun theCanticleFindsNothingForAFaceDownCreature() = scenario {
        alice.battlefield(boar, faceDown = true)
        alice.library(boar, "Forest")
        canticle { true }
        expect { alice.battlefield.names.size shouldBe 1 }
    }
}
