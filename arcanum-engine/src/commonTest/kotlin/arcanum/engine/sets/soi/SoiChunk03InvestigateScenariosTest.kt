package arcanum.engine.sets.soi

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.decision.Share
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Shadows over Innistrad chunk 03 in play: investigating several times is one investigation after another (CR 701.16a), a source's damage to several
 * creatures at once is one event (CR 603.2c), and Clues sacrificed one by one or all at once.
 */
class SoiChunk03InvestigateScenariosTest {
    private val clueText = "(Create a Clue token. It's an artifact with \"{2}, Sacrifice this token: Draw a card.\")"
    private val patrol = Cards.invent("Brackenford Patrol", "{3}{G}", "Creature — Human Warrior", """
        Whenever this creature deals damage to one or more creatures, investigate. $clueText
        At the beginning of each end step, if you sacrificed three or more Clues this turn, you may put a creature card from your hand onto the battlefield.
    """, "3/3")
    private val misgivings = Cards.invent("Confirmed Misgivings", "{3}{U}{U}", "Instant", """
        Counter target spell.
        Investigate three times. (To investigate, create a Clue token. It's an artifact with "{2}, Sacrifice this token: Draw a card.")
    """)
    private val verdict = Cards.invent("Verdict in Granite", "{1}{W}", "Sorcery",
        "Exile target creature and all other creatures its controller controls with the same name as that creature. That player investigates for each nontoken creature exiled this way. $clueText")
    private val lamplighter = Cards.invent("Erdmoor Lamplighter", "{1}{U}", "Creature — Spirit", """
        Flying
        Whenever you investigate for the first time each turn, investigate an additional time.
    """, "1/3")
    private val messenger = Cards.invent("Byroad Messenger", "{2}{G}", "Creature — Human Scout", "When this creature dies, investigate. $clueText", "3/2")
    private val unexplained = Cards.invent("Face the Unexplained", "{G}", "Instant",
        "Investigate, then target creature gets +1/+1 until end of turn for each Clue you control. $clueText")
    private val sleuth = Cards.inventFaces("Transform",
        face("Reckless Sleuth", "{1}{U}", "Creature — Human Rogue", "When you sacrifice a Clue, transform this creature.", "2/1", null, null),
        face("Keeper of Crushing Truths", null, "Creature — Human Wizard", """
            Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
            Whenever this creature deals combat damage to a player, investigate. $clueText
        """, "3/2", null, "U"))
    private val recollections = Cards.invent("Fading Recollections", "{2}{U}", "Enchantment", """
        When this enchantment enters, investigate. $clueText
        Whenever you sacrifice a Clue, target player mills three cards.
    """)
    private val scrutiny = Cards.invent("Adept's Scrutiny", "{1}{U}", "Instant", """
        Target creature gets -4/-0 until end of turn.
        Investigate. $clueText
    """)
    private val lens = Cards.invent("Inspector's Lens", "{3}", "Artifact", """
        {T}: Add {C}.
        {4}, {T}: Investigate. $clueText
    """)
    private val inquiry = Cards.invent("Open Inquiry", "{1}{U}", "Enchantment", """
        Whenever one or more creatures you control deal combat damage to a player, investigate. $clueText
        {1}{G}, Exile a creature card from your graveyard: Investigate. You gain 2 life.
    """)
    private val journal = Cards.invent("Moonfolk Journal", "{5}", "Legendary Artifact — Book", """
        At the beginning of your upkeep, investigate. $clueText
        {T}, Sacrifice three Clues: Search your library for a card, put that card into your hand, then shuffle.
    """)
    private val mysteries = Cards.invent("Ulvenmoor Mysteries", "{2}{G}", "Enchantment", """
        Whenever a nontoken creature you control dies, investigate. $clueText
        Whenever you sacrifice a Clue, create a 1/1 white Human Soldier creature token.
    """)

    // The same wordings with other words (SoiChunk03InvestigateTest)
    private val backlog = Cards.invent("Casework Backlog", "{X}{U}", "Instant", "Investigate X times. $clueText")
    private val archivist = Cards.invent("Backlog Archivist", "{3}{U}", "Creature — Spirit Detective", """
        When this creature enters, investigate X times, where X is the number of opponents you have. $clueText
        Whenever this creature deals combat damage to a player, investigate that many times.
    """, "2/2")
    private val zealot = Cards.invent("Ember Quarter Zealot", "{2}{R}", "Creature — Human Warrior", """
        Whenever a red source you control deals damage to one or more permanents and/or players, put a +1/+1 counter on this creature.
        Whenever a source you control deals noncombat damage to one or more of your opponents, you gain 1 life.
        Whenever another creature you control deals damage to one or more creatures, untap it.
    """, "2/2")

    private val evidence = Cards.invent("Pocket Evidence", "{1}", "Artifact — Clue", "{2}, Sacrifice this artifact: Draw a card.")
    private val pit = Cards.invent("Bracken Pit", "{1}", "Artifact", "Sacrifice an artifact: You gain 1 life.")
    private val registrar = Cards.invent("Quarter Registrar", "{1}{W}", "Enchantment", "Whenever one or more tokens you control enter, you gain 1 life.")
    private val steward = Cards.invent("Larder Steward", "{2}{G}", "Creature — Halfling Citizen",
        "If one or more tokens would be created under your control, those tokens plus an additional Food token are created instead.", "3/3")
    private val double = Cards.invent("Stone Quarter Double", "{U}", "Instant", "Create a token that's a copy of target creature you control.")
    private val gallows = Cards.invent("Quarter Gallows", "{B}", "Instant", "Destroy target creature.")
    private val bell = Cards.invent("Quarter Watch Bell", "{2}", "Artifact",
        "Whenever one or more creatures you control deal combat damage to one or more players, you gain 1 life.")
    private val blaze = Cards.invent("Quarter Blaze", "{R}", "Sorcery", "Quarter Blaze deals 1 damage to each creature and each player.")
    private val clapper = Cards.invent("Clapper of the Quarter", "{1}", "Artifact", "{T}: This artifact deals 1 damage to each opponent.")
    private val colossus = Cards.invent("Quarter Colossus", "{5}", "Artifact Creature — Golem", pt = "4/6")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.libraries() = players.forEach { it.library(*lands("Plains", 4)) }
    private fun Scenario.clues(player: ScenarioPlayer): Int = player.battlefield.names.count { it == "Clue Token" }
    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face

    /** Alice attacks each named player with the creature named with it; nobody blocks, and what the combat damage triggers resolves. */
    private fun Scenario.hits(vararg attacks: Pair<String, ScenarioPlayer>) {
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, attacks.map { (name, player) -> Attack(card(name), TargetRef.Player(player.id)) }))
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
    }

    /** Alice attacks Bob with [attacker]; [first] and [second] block it and are dealt [damage]. */
    private fun Scenario.blockedByTwo(attacker: String, first: String, second: String, damage: Pair<Int, Int>) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(attacker)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(first to attacker, second to attacker)
        var guard = 10
        while (pending !is Decision.Divide && guard-- > 0) allPass()
        answer(Answer.Division(listOf(Share(target(first), damage.first), Share(target(second), damage.second))))
    }

    // CR 510.2, 603.2c: its damage to both blockers is dealt at the same time: one trigger, though it died of theirs (CR 603.3a)
    @Test
    fun thePatrolBlockedByTwoCreaturesInvestigatesOnce() = scenario {
        alice.battlefield(patrol)
        bob.battlefield(drudge, hauler)
        blockedByTwo(patrol, drudge, hauler, 2 to 1)
        resolveAll()
        assertEquals(1, clues(alice))
        expect {
            alice.graveyard has patrol
            bob.graveyard has drudge
            bob.battlefield has hauler
        }
    }

    // CR 120.1: damage to a player isn't damage to a creature
    @Test
    fun thePatrolUnblockedDoesNotInvestigate() = scenario {
        alice.battlefield(patrol)
        hits(patrol to bob)
        assertEquals(0, clues(alice))
        expect { bob.life shouldBe 17 }
    }

    // CR 603.4, 608.2i: "each end step", another player's too; three Clue tokens sacrificed one by one, though they no longer exist; only a creature card may
    // be put onto the battlefield
    @Test
    fun thePatrolBringsAFriendOnAnotherPlayersEndStep() = scenario(players = 3) {
        turn(number = 2, active = bob)
        libraries()
        alice.battlefield(patrol, *lands("Forest", 6))
        alice.hand(hauler, lantern, backlog)
        alice.castsWithoutCosts(backlog, x = 3)
        resolve()
        assertEquals(3, clues(alice))
        bob.passes()
        carol.passes()
        repeat(3) { alice.activates("Clue Token") }
        resolveAll()
        assertEquals(0, clues(alice))
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals(listOf(card(hauler)), decision<Decision.ChooseObjects>().options)
        alice.chooses(hauler)
        resolveAll()
        expect {
            alice.battlefield has hauler
            alice.hand.names.toSet() shouldBe setOf<String?>(lantern, "Plains")
        }
    }

    // CR 603.4, 701.21a: two Clues and another artifact of yours, and a Clue an opponent sacrificed, aren't three Clues you sacrificed
    @Test
    fun thePatrolCountsOnlyCluesYouSacrificed() = scenario {
        libraries()
        alice.battlefield(patrol, evidence, evidence, lantern, pit, *lands("Forest", 4))
        alice.hand(hauler)
        bob.battlefield(evidence, *lands("Forest", 2))
        repeat(2) { alice.activates(evidence) }
        alice.activates(pit, choosing = listOf(lantern))
        alice.passes()
        bob.activates(evidence)
        resolveAll()
        advanceTo(TurnStep.End)
        expect {
            stack.isEmpty()
            alice.graveyard.names.toSet() shouldBe setOf<String?>(evidence, lantern)
            alice.hand has hauler
        }
    }

    // CR 701.16a, 608.2c, 603.2c: three investigations, one after another: "one or more tokens enter" happens three times
    @Test
    fun misgivingsInvestigatesThreeTimesOneAfterAnother() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(registrar, *lands("Island", 5))
        alice.hand(misgivings)
        bob.battlefield(*lands("Swamp", 2))
        bob.hand(drudge)
        bob.casts(drudge)
        bob.passes()
        alice.casts(misgivings, target = drudge)
        resolveAll()
        assertEquals(3, clues(alice))
        expect {
            bob.graveyard has drudge
            alice.life shouldBe 23
        }
    }

    // CR 701.16a, 614.1a, 614.5: each of them creates its own token, so what replaces creating tokens applies to each: a Food with each Clue
    @Test
    fun eachOfTheThreeInvestigationsIsReplacedOnItsOwn() = scenario {
        alice.battlefield(steward)
        alice.hand(misgivings)
        bob.hand(gallows)
        bob.castsWithoutCosts(gallows, target = steward)
        alice.castsWithoutCosts(misgivings, target = gallows)
        resolve()
        assertEquals(3, clues(alice))
        expect {
            alice.battlefield has steward
            alice.battlefield.names.count { it == "Food Token" } shouldBe 3
        }
    }

    // CR 603.2, 701.16a: only the first of the three is the first of the turn: four Clues in all
    @Test
    fun theLamplighterMakesThreeInvestigationsFour() = scenario {
        alice.battlefield(lamplighter)
        alice.hand(misgivings)
        bob.hand(gallows)
        bob.castsWithoutCosts(gallows, target = lamplighter)
        alice.castsWithoutCosts(misgivings, target = gallows)
        resolve()
        assertEquals(3, clues(alice))
        expect { stack.names shouldBe listOf("ability of $lamplighter") }
        resolveStack()
        assertEquals(4, clues(alice))
    }

    // CR 603.2: a second investigation of the turn adds nothing, nor does the additional one itself; CR 613.4c: each -4/-0 applies
    @Test
    fun theLamplighterAddsNothingToTheSecondInvestigation() = scenario {
        alice.battlefield(lamplighter, *lands("Island", 4))
        alice.hand(scrutiny, scrutiny)
        bob.battlefield(hauler)
        alice.casts(scrutiny, target = hauler)
        resolveAll()
        assertEquals(2, clues(alice))
        alice.casts(scrutiny, target = hauler)
        resolveAll()
        assertEquals(3, clues(alice))
        expect {
            hauler.power shouldBe -6
            hauler.toughness shouldBe 3
        }
    }

    // CR 603.2, 701.16a: investigating no times isn't investigating: the next investigation is still the first of the turn
    @Test
    fun investigatingNoTimesIsNoInvestigation() = scenario {
        alice.battlefield(lamplighter, *lands("Island", 3))
        alice.hand(backlog, scrutiny)
        bob.battlefield(hauler)
        alice.casts(backlog, x = 0)
        resolveAll()
        assertEquals(0, clues(alice))
        alice.casts(scrutiny, target = hauler)
        resolveAll()
        assertEquals(2, clues(alice))
    }

    // CR 201.2a: the creatures of that name Bob controls, not Alice's own or Carol's; CR 608.2i, 111.1: he investigates for each that wasn't a token
    @Test
    fun theVerdictTakesOnePlayersNamesakes() = scenario(players = 3) {
        bob.battlefield(drudge, drudge, hauler, "Island")
        bob.hand(double)
        alice.battlefield(drudge, *lands("Plains", 2))
        alice.hand(verdict)
        carol.battlefield(drudge)
        alice.passes()
        bob.casts(double, target = drudge)
        resolveAll()
        expect { bob.battlefield.names.count { it == drudge } shouldBe 3 }
        alice.casts(verdict, target = drudge)
        resolveAll()
        expect {
            bob.exile.names shouldBe listOf(drudge, drudge)
            bob.battlefield.names shouldBe listOf(hauler, "Island", "Clue Token", "Clue Token")
            alice.battlefield.names shouldBe listOf(drudge, "Plains", "Plains")
            carol.battlefield.names shouldBe listOf(drudge)
        }
    }

    // CR 608.2h: "that player" controlled it as it was exiled, and isn't its owner
    @Test
    fun theVerdictOnABorrowedCreatureGivesItsControllerTheClue() = scenario(players = 3) {
        carol.battlefield(hauler)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(hauler))
        alice.battlefield(*lands("Plains", 2))
        alice.hand(verdict)
        alice.casts(verdict, target = hauler)
        resolveAll()
        expect {
            carol.exile.names shouldBe listOf(hauler)
            carol.battlefield.isEmpty()
            bob.battlefield.names shouldBe listOf("Clue Token")
        }
    }

    // CR 708.2a, 201.2a: face down it has no name, so nothing has the same name as it; it was a nontoken creature, whatever the card is (CR 608.2i)
    @Test
    fun theVerdictOnAFaceDownCreatureTakesItAlone() = scenario {
        bob.battlefield(lantern, lantern, faceDown = true)
        alice.battlefield(*lands("Plains", 2))
        alice.hand(verdict)
        alice.casts(verdict, target = lantern)
        resolveAll()
        expect {
            bob.exile.names shouldBe listOf(lantern)
            bob.battlefield.names shouldBe listOf(lantern, "Clue Token")
        }
    }

    // CR 603.3a, 603.10a, 700.4: whoever controlled it as it died investigates
    @Test
    fun theMessengersLastControllerInvestigates() = scenario(players = 3) {
        alice.battlefield(messenger, "Swamp")
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(messenger))
        alice.hand(gallows)
        alice.casts(gallows, target = messenger)
        resolveAll()
        expect {
            alice.graveyard has messenger
            alice.battlefield.names shouldBe listOf("Swamp")
            bob.battlefield.names shouldBe listOf("Clue Token")
        }
    }

    // CR 608.2c: the Clue it makes counts, and any Clue you control, token or not; CR 608.2h: counted once: a Clue used later changes nothing
    @Test
    fun faceTheUnexplainedCountsTheNewClueOnce() = scenario {
        libraries()
        alice.battlefield(hauler, evidence, "Forest", *lands("Island", 2))
        alice.hand(unexplained)
        bob.battlefield(evidence)
        alice.casts(unexplained, target = hauler)
        resolveAll()
        expect {
            hauler.power shouldBe 4
            hauler.toughness shouldBe 5
        }
        alice.activates("Clue Token")
        resolveAll()
        assertEquals(0, clues(alice))
        expect { hauler.power shouldBe 4 }
    }

    // CR 701.27a, 712.6d: a Clue sacrificed turns it over; then it has its back face's ability, which investigates
    @Test
    fun theSleuthTurnsAndFindsAnotherClue() = scenario(players = 3) {
        libraries()
        alice.battlefield(sleuth, evidence, *lands("Island", 2))
        alice.activates(evidence)
        resolveAll()
        assertEquals(1, face(sleuth))
        expect {
            sleuth.power shouldBe 3
            sleuth.colors shouldBe listOf(Color.Blue)
            sleuth hasKeyword Keyword.Prowess.kind
        }
        hits(sleuth to carol)
        assertEquals(1, clues(alice))
        expect { carol.life shouldBe 17 }
    }

    // CR 603.2c: three Clues sacrificed at once for one cost are three times "whenever you sacrifice a Clue"; CR 701.23d: with a library to search, a card is found
    @Test
    fun theJournalSacrificesThreeCluesAtOnce() = scenario(players = 3) {
        alice.battlefield(journal, recollections, evidence, evidence, evidence)
        alice.library(hauler, "Plains")
        bob.library(*lands("Plains", 7))
        carol.library(*lands("Plains", 7))
        alice.activates(journal, choosing = listOf(evidence, evidence, evidence))
        resolveAll()
        targets("bob")
        targets("bob")
        targets("carol")
        resolveAll()
        assertFailsWith<IllegalArgumentException> { alice.chooses() }
        alice.chooses(hauler)
        resolveAll()
        expect {
            alice.graveyard.names shouldBe listOf(evidence, evidence, evidence)
            alice.hand.names shouldBe listOf(hauler)
            journal.tapped shouldBe true
            bob.graveyard.size shouldBe 6
            carol.graveyard.size shouldBe 3
        }
    }

    // CR 118.3, 701.21a: a Clue an opponent controls can't be sacrificed for the cost
    @Test
    fun theJournalNeedsThreeCluesOfYourOwn() = scenario {
        alice.battlefield(journal, evidence, evidence)
        alice.library(hauler, "Plains")
        bob.battlefield(evidence)
        assertFailsWith<IllegalArgumentException> { alice.activates(journal) }
    }

    // CR 503.1a, 111.10f: your upkeep only
    @Test
    fun theJournalInvestigatesAtYourUpkeep() = scenario {
        libraries()
        alice.battlefield(journal)
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertEquals(0, clues(alice))
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals(1, clues(alice))
        expect {
            "Clue Token".types shouldBe listOf(CardType.Artifact)
            bob.battlefield.isEmpty()
        }
    }

    // CR 601.2g–h, 602.2b: tapping it is part of the cost, so it can't also give mana towards it: with three lands the {4} can't be paid
    @Test
    fun theLensCantPayForItsOwnInvestigation() = scenario {
        alice.battlefield(lens, *lands("Island", 3))
        val itself = card(lens)
        alice.activates(lens, ability = 1)
        val payment = decision<Decision.ManaPayment>()
        assertTrue(payment.suggestion.isEmpty())
        assertTrue(payment.options.none { (it as? ManaUse.Ability)?.source == itself })
    }

    @Test
    fun theLensInvestigatesWithFourLands() = scenario {
        alice.battlefield(lens, *lands("Island", 4))
        alice.activates(lens, ability = 1)
        resolveAll()
        assertEquals(1, clues(alice))
        expect { lens.tapped shouldBe true }
    }

    // CR 510.2, 603.2c: "to a player" happens once for each player dealt damage, "to one or more players" once for all of them
    @Test
    fun combatDamageToPlayersCountsPerPlayerOrOnce() = scenario(players = 3) {
        alice.battlefield(inquiry, bell, drudge, hauler, fenHeron)
        hits(drudge to bob, hauler to bob, fenHeron to carol)
        assertEquals(2, clues(alice))
        expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(21, 16, 19) }
    }

    // CR 118.3, 602.2b: "from your graveyard": a creature card in another player's graveyard can't pay
    @Test
    fun theInquiryCantExileAnotherPlayersCreatureCard() = scenario(players = 3) {
        alice.battlefield(inquiry, "Island", "Forest")
        alice.graveyard(lantern)
        bob.graveyard(drudge)
        carol.graveyard(hauler)
        assertFailsWith<IllegalArgumentException> { alice.activates(inquiry) }
    }

    @Test
    fun theInquiryExilesYourCreatureCard() = scenario(players = 3) {
        alice.battlefield(inquiry, "Island", "Forest")
        alice.graveyard(lantern, hauler)
        bob.graveyard(drudge)
        alice.activates(inquiry, choosing = listOf(hauler))
        resolveAll()
        assertEquals(1, clues(alice))
        expect {
            alice.exile.names shouldBe listOf(hauler)
            alice.graveyard.names shouldBe listOf(lantern)
            alice.life shouldBe 22
        }
    }

    // CR 700.4, 111.1: neither an opponent's creature nor your token; the Clue is spent for a token, whose death finds nothing
    @Test
    fun theMysteriesFollowYourNontokenCreatures() = scenario(players = 3) {
        alice.battlefield(mysteries, drudge, *lands("Swamp", 3), *lands("Forest", 2))
        alice.hand(gallows, gallows, gallows)
        alice.library("Plains", "Plains")
        carol.battlefield(hauler)
        alice.casts(gallows, target = hauler)
        resolveAll()
        assertEquals(0, clues(alice))
        alice.casts(gallows, target = drudge)
        resolveAll()
        assertEquals(1, clues(alice))
        alice.activates("Clue Token", paying = listOf("Forest", "Forest"))
        resolveAll()
        expect {
            "Human Soldier Token".power shouldBe 1
            "Human Soldier Token".colors shouldBe listOf(Color.White)
        }
        alice.casts(gallows, target = "Human Soldier Token")
        resolveAll()
        assertEquals(0, clues(alice))
        expect { alice.battlefield lacks "Human Soldier Token" }
    }

    // CR 608.2h: X is worked out once, as the ability resolves; CR 701.16a, 603.2c: two investigations, two token events
    @Test
    fun theArchivistInvestigatesForEachOpponent() = scenario(players = 3) {
        alice.battlefield(registrar, *lands("Island", 4))
        alice.hand(archivist)
        alice.casts(archivist)
        resolveAll()
        assertEquals(2, clues(alice))
        expect { alice.life shouldBe 22 }
    }

    // CR 608.2c: "that many" is the damage dealt
    @Test
    fun theArchivistInvestigatesForTheDamageItDealt() = scenario(players = 3) {
        alice.battlefield(archivist, counters = listOf(p1p1 to 1))
        hits(archivist to carol)
        assertEquals(3, clues(alice))
        expect { carol.life shouldBe 17 }
    }

    // CR 120.7, 603.2c: a red spell you control is the source: all it deals at once is one event, whoever and whatever it hits
    @Test
    fun theZealotCountsASweepOnce() = scenario(players = 3) {
        alice.battlefield(zealot, colossus, "Mountain")
        alice.hand(blaze)
        bob.battlefield(hauler)
        alice.casts(blaze)
        resolveAll()
        expect {
            zealot.counters(p1p1) shouldBe 1
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 19, 19)
        }
    }

    // CR 105.2c, 603.2c: a colorless source isn't red; its damage to two opponents at once is one event
    @Test
    fun theZealotIgnoresAColorlessSourceButItsDamageGainsLife() = scenario(players = 3) {
        alice.battlefield(zealot, clapper)
        alice.activates(clapper)
        resolveAll()
        expect {
            zealot.counters(p1p1) shouldBe 0
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(21, 19, 19)
        }
    }

    // CR 603.2c, 608.2c: "untap it": the creature that dealt the damage to both, once
    @Test
    fun theZealotUntapsTheCreatureThatDealtTheDamage() = scenario {
        alice.battlefield(zealot, colossus)
        bob.battlefield(drudge, hauler)
        blockedByTwo(colossus, drudge, hauler, 2 to 2)
        expect {
            stack.names shouldBe listOf("ability of $zealot")
            colossus.tapped shouldBe true
        }
        resolveAll()
        expect {
            colossus.tapped shouldBe false
            drudge.zone shouldBe Zone.Graveyard
        }
    }
}
