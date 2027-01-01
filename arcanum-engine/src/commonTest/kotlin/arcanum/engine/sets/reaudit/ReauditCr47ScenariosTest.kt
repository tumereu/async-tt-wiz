package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.option
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.state.ObjectId
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Re-audit CR fixes, batch 47 (from an independent review of the week's fixes), played: a copy of a spell chosen as a source of damage (CR 609.7a), two
 * effects replacing one untap (CR 616.1f), an optional cost whose counters a replacement takes away (CR 118.11), the triggers of several defending players'
 * blocks (CR 802.4, 603.3b), "as though it had flash" with an {X} (CR 601.3b) and for whoever casts (CR 109.5), the {X} that takes a fused or bestowed spell
 * out of a prohibition (CR 601.3a), a "next combat phase" the turn's end cuts short (CR 725.1d), what a token enters as when its enters triggers look
 * (CR 603.6a), the costs of a card exiled face down (CR 406.3a) and hybrid symbols of a cost reduced on resolution (CR 118.7e). The cards are invented, with
 * real cards' oracle wording.
 */
class ReauditCr47ScenariosTest {
    private val bear = Cards.invent("Moor Bear C47", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Moor Ogre C47", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Swamp" }) }
    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })
    private fun Scenario.castsOf(name: String, player: ScenarioPlayer = alice): List<CastWay> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way }

    // ---- 1. A copy of a spell as "a source of your choice"

    private val rebuke = Cards.invent("Mirrored Rebuke C47", "{1}{W}", "Instant",
        "The next time a source of your choice would deal damage to you this turn, prevent that damage. When damage is prevented this way, Mirrored Rebuke C47 deals that much damage to that source's controller and you draw that many cards.")
    private val jolt = Cards.invent("Searing Jolt C47", "{R}", "Instant", "Searing Jolt C47 deals 4 damage to any target.")
    private val twinEcho = Cards.invent("Twin Echo C47", "{U}{R}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val twinShape = Cards.invent("Twin Shape C47", "{U}{U}", "Instant", "Copy target creature spell you control.")
    private val herald = Cards.invent("Ember Herald C47", "{R}", "Creature — Elemental", "When this creature enters, it deals 3 damage to target opponent.", "1/1")

    private fun Scenario.copyOnTheStack(): ObjectId = state.stack.single { state.stackItems[it]?.kind is StackItemKind.SpellCopy }

    // CR 609.7a, 707.10: the copy of Bob's Jolt is a spell: chosen, its 4 damage goes back to him; the Jolt itself still hits
    @Test
    fun aCopyOfASpellIsASource() = scenario(players = 3) {
        libraries()
        bob.hand(jolt, twinEcho)
        alice.hand(rebuke)
        bob.castsWithoutCosts(jolt, target = "alice")
        bob.castsWithoutCosts(twinEcho, target = jolt)
        resolve()
        answer(Answer.YesNo(true))
        bob.answers(Answer.Targets(listOf(TargetRef.Player(alice.id))))
        val copy = copyOnTheStack()
        alice.castsWithoutCosts(rebuke)
        resolve()
        assertTrue(copy in decision<Decision.ChooseObjects>().options, "the copy among ${decision<Decision.ChooseObjects>().options}")
        alice.answers(Answer.Objects(listOf(copy)))
        resolveAll()
        expect {
            alice.life shouldBe 16
            bob.life shouldBe 16
            alice.hand.size shouldBe 4
        }
    }

    // CR 609.7a, 608.3f, 400.7c: a copy of a permanent spell chosen: the token it becomes is the source, not the Herald that resolves after it
    @Test
    fun aCopyOfAPermanentSpellCoversTheTokenItBecomes() = scenario(players = 3) {
        libraries()
        bob.hand(herald, twinShape)
        alice.hand(rebuke)
        bob.castsWithoutCosts(herald)
        bob.castsWithoutCosts(twinShape, target = herald)
        resolve()
        val copy = copyOnTheStack()
        alice.castsWithoutCosts(rebuke)
        resolve()
        alice.answers(Answer.Objects(listOf(copy)))
        playOut("alice")
        expect {
            alice.life shouldBe 17
            bob.life shouldBe 17
            alice.hand.size shouldBe 3
        }
    }

    // ---- 2. Two effects replacing one untap

    private val rootText = "Enchant creature\nEnchanted creature has \"If this creature would untap during your untap step, remove a +1/+1 counter from it instead. If you do, untap it.\""
    private val rootbinding = Cards.invent("Rootbinding Spell C47", "{1}{U}", "Enchantment — Aura", rootText)
    private val vinebinding = Cards.invent("Vinebinding Spell C47", "{1}{U}", "Enchantment — Aura", rootText)

    // CR 616.1f, 614.5: the untap the first leaves is replaced by the second: two counters go and it untaps; with one counter it stays tapped
    @Test
    fun twoUntapReplacementsBothApply() = listOf(3 to 1, 2 to 0, 1 to 0).forEach { (counters, left) ->
        scenario(players = 3) {
            libraries()
            alice.battlefield(bear, tapped = true, counters = listOf(p1p1 to counters))
            bob.battlefield(rootbinding, vinebinding)
            attach(rootbinding, bear)
            attach(vinebinding, bear)
            advanceTo(TurnStep.Upkeep, turn = 4)
            expect {
                bear.counters(p1p1) shouldBe left
                bear.tapped shouldBe (counters < 2)
            }
        }
    }

    // ---- 3. "If you do" of counters a replacement takes away

    private val raider = Cards.invent("Lopsided Raider C47", "{3}{B}", "Creature — Phyrexian",
        "If an opponent would put one or more counters on a permanent or player, they put half that many of each of those kinds of counters on that permanent or player instead, rounded down.", "4/3")
    private val reader = Cards.invent("Withering Reader C47", "{1}{B}", "Creature — Human Cleric",
        "When this creature enters, target creature you control gets +1/+1 until end of turn. You may put a -1/-1 counter on it. If you do, draw a card.", "2/2")
    private val stasis = Cards.invent("Counterless Ward C47", "{1}{U}", "Enchantment — Aura", "Enchant creature\nEnchanted creature can't become untapped and can't have counters put on it.")

    private fun Scenario.carolReads(may: Boolean = true) {
        libraries()
        carol.battlefield(bear)
        carol.hand(reader)
        carol.castsWithoutCosts(reader)
        playOut(bear, may = may)
    }

    // CR 118.11, 118.12: Carol chose to put the counter; that Alice's Raider halves it to none doesn't matter
    @Test
    fun aCostWhoseCountersAreReplacedToNoneIsPaid() = scenario(players = 3) {
        alice.battlefield(raider)
        carolReads()
        expect {
            bear.counters(CounterKind.PowerToughness(-1, -1)) shouldBe 0
            carol.hand.size shouldBe 1
        }
    }

    // CR 118.12: declined, or with a creature that can't have counters (CR 118.3), nothing was paid
    @Test
    fun aCostNotPaidDrawsNothing() {
        scenario(players = 3) {
            alice.battlefield(raider)
            carolReads(may = false)
            expect { carol.hand.size shouldBe 0 }
        }
        scenario(players = 3) {
            carol.battlefield(ogre)
            alice.battlefield(stasis)
            attach(stasis, ogre)
            libraries()
            carol.hand(reader)
            carol.castsWithoutCosts(reader)
            playOut(ogre)
            expect { carol.hand.size shouldBe 0 }
        }
    }

    // ---- 4. Triggers of several defending players' blocks

    private val boar = Cards.invent("Thorn Boar C47", "{1}{G}", "Creature — Boar", "Whenever this creature becomes blocked, it gets +2/+2 until end of turn.", "2/2")
    private val guard = Cards.invent("Lash Guard C47", "{1}{R}", "Creature — Human Warrior", "Whenever this creature blocks, it deals 2 damage to target attacking creature.", "1/4")

    private fun Scenario.bobBlocksTheBoar() {
        libraries()
        alice.battlefield(boar, ogre)
        bob.battlefield(guard)
        carol.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(boar), TargetRef.Player(bob.id)), Attack(card(ogre), TargetRef.Player(carol.id)))))
        while (state.turn.step == TurnStep.DeclareAttackers) passPriority()
        bob.blocks(guard to boar)
    }

    // CR 802.4, 509.2a, 603.3b: nothing goes on the Stack until Carol declared too; then Alice's trigger first and Bob's above it, so the Boar dies
    @Test
    fun blockTriggersWaitForEveryDefendingPlayer() = scenario(players = 3) {
        bobBlocksTheBoar()
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        assertTrue(Engine.options(state, carol.id).any { it is Input.DeclareBlockers })
        carol.blocks()
        assertEquals(bob.id, decision<Decision.Targets>().player)
        bob.answers(Answer.Targets(listOf(target(boar))))
        assertEquals(listOf(alice.id, bob.id), state.stack.map { state.stackItems[it]?.controller })
        resolveAll()
        expect { boar.zone shouldBe Zone.Graveyard }
    }

    // CR 800.4a: Carol leaves instead of declaring: Bob's was the last declaration, and the triggers go on the Stack
    @Test
    fun blockTriggersDontWaitForAPlayerWhoLeft() = scenario(players = 3) {
        bobBlocksTheBoar()
        perform(Input.Concede(carol.id))
        assertEquals(bob.id, decision<Decision.Targets>().player)
        bob.answers(Answer.Targets(listOf(target(boar))))
        assertEquals(listOf(alice.id, bob.id), state.stack.map { state.stackItems[it]?.controller })
    }

    // ---- 5. "As though they had flash" and an announced X

    private val sage = Cards.invent("Longview Sage C47", "{3}{U}", "Creature — Human Wizard", "You may cast spells with mana value 4 or greater as though they had flash.", "2/4")
    private val guide = Cards.invent("Quickbrush Guide C47", "{2}{G}", "Creature — Elf Scout", "You may cast creature spells with mana value 3 or less as though they had flash.", "2/2")
    private val torrent = Cards.invent("Flare Torrent C47", "{X}{R}", "Sorcery", "Flare Torrent C47 deals X damage to any target.")
    private val hydra = Cards.invent("Swelling Hydra C47", "{X}{G}{G}", "Creature — Hydra", "This creature enters with X +1/+1 counters on it.", "0/0")

    // CR 601.3b, 601.2e: in Bob's turn the Torrent may be begun, as X = 3 makes it mana value 4; X = 2 is refused
    @Test
    fun aSpellSomeXGivesFlashMayBeBegun() = scenario(players = 3) {
        alice.battlefield(sage)
        lands(alice, "Mountain", 6)
        alice.hand(torrent)
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = alice)
        perform(Input.Cast(alice.id, card(torrent), castsOf(torrent).single()))
        decision<Decision.Announce>()
        assertFailsWith<IllegalArgumentException> { alice.answers(Answer.Number(2)) }
        alice.answers(Answer.Number(3))
        playOut("bob")
        expect { bob.life shouldBe 17 }
    }

    // CR 601.2e: X = 2 makes the Hydra mana value 4, which the Guide doesn't cover
    @Test
    fun anXThatTakesTheSpellOutOfFlashIsRefused() = scenario(players = 3) {
        alice.battlefield(guide)
        lands(alice, "Forest", 6)
        alice.hand(hydra)
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = alice)
        perform(Input.Cast(alice.id, card(hydra), castsOf(hydra).single()))
        assertFailsWith<IllegalArgumentException> { alice.answers(Answer.Number(2)) }
        alice.answers(Answer.Number(1))
        playOut()
        expect { hydra.power shouldBe 1 }
    }

    private val surge = Cards.invent("Patient Surge C47", "{X}{R}", "Sorcery",
        "You may cast this spell as though it had flash if X is 4 or more.\nPatient Surge C47 deals X damage to any target.")

    // CR 601.3b, 601.2e: its own words about X count the same way: begun as X = 4 makes them true, X = 3 is refused
    @Test
    fun aSpellsOwnFlashForSomeXIsJudgedByTheXAnnounced() = scenario(players = 3) {
        lands(alice, "Mountain", 6)
        alice.hand(surge)
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = alice)
        perform(Input.Cast(alice.id, card(surge), castsOf(surge).single()))
        assertFailsWith<IllegalArgumentException> { alice.answers(Answer.Number(3)) }
        alice.answers(Answer.Number(4))
        playOut("bob")
        expect { bob.life shouldBe 16 }
    }

    // CR 601.3b: with too few lands for an X that helps she can't begin to cast it
    @Test
    fun withoutManaForSuchAnXItIsNotOffered() = scenario(players = 3) {
        alice.battlefield(sage)
        lands(alice, "Mountain", 3)
        alice.hand(torrent)
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = alice)
        assertEquals(emptyList(), castsOf(torrent))
    }

    // ---- 6. An X that takes a fused or bestowed spell out of a prohibition

    private val hush = Cards.invent("Hush Warden C47", "{2}{W}", "Creature — Angel", "Your opponents can't cast spells with mana value 3 or less.", "3/3")
    private val fuse = "Fuse (You may cast one or both halves of this card from your hand.)"
    private val singe = Cards.inventFaces("Split",
        face("Singe C47", "{R}", "Instant", "Singe C47 deals 1 damage to any target.\n$fuse", null, null, null),
        face("Outburst C47", "{X}{R}", "Instant", "Outburst C47 deals X damage to any target.\n$fuse", null, null, null))
    private val vine = Cards.invent("Wreathing Vine C47", "{X}{G}", "Enchantment Creature — Plant", """
        Bestow {X}{2}{G} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached.)
        Enchanted creature gets +2/+2.
    """, "2/2")

    // CR 601.3a, 702.102b, 202.3e: the right half's X counts in the fused spell's mana value: 2 with X = 0, 4 with X = 2
    @Test
    fun theRightHalfsXTakesAFusedSpellOutOfAProhibition() = scenario(players = 3) {
        bob.battlefield(hush)
        lands(alice, "Mountain", 6)
        alice.hand(singe)
        perform(Input.Cast(alice.id, card(singe), castsOf(singe).single { it.fused }))
        assertFailsWith<IllegalArgumentException> { alice.answers(Answer.Number(1)) }
        alice.answers(Answer.Number(2))
        playOut("carol")
        assertTrue(card(singe).let { state.objOrThrow(it).zone } in listOf(Zone.Stack, Zone.Graveyard))
    }

    // CR 601.3a, 702.103b: a bestowed spell's mana value is its mana cost's, with X: X = 3 makes it 4, X = 2 is refused
    @Test
    fun anXTakesABestowedSpellOutOfAProhibition() = scenario(players = 3) {
        bob.battlefield(hush)
        alice.battlefield(bear)
        lands(alice, "Forest", 6)
        alice.hand(vine)
        val way = alternativeOf(vine, Keyword.Bestow.Kind)
        assertTrue(way in castsOf(vine), "bestow is offered: ${castsOf(vine)}")
        perform(Input.Cast(alice.id, card(vine), way))
        assertFailsWith<IllegalArgumentException> { alice.answers(Answer.Number(2)) }
        alice.answers(Answer.Number(3))
        playOut(bear)
        expect { bear.power shouldBe 4 }
    }

    private val numberWarden = Cards.invent("Number Warden C47", "{1}{W}{W}", "Creature — Human Cleric",
        "As this creature enters, choose a number.\nNoncreature spells with mana value equal to the chosen number can't be cast.", "2/2")
    private val freeOpening = Cards.invent("Open Study C47", "{1}{R}", "Sorcery", "You may cast a sorcery spell from your hand without paying its mana cost.")
    /** "You may cast a sorcery spell from your hand.", its costs paid: no card says so yet, so the free cast's model with that taken away. */
    private val opening = Cards.definition(freeOpening).let { base ->
        val face = base.faces.single()
        val spell = face.abilities.filterIsInstance<Ability.Spell>().single()
        val steps = spell.instructions.steps.map { step ->
            val cast = (step as Step.Do).effect as Effect.Cast
            Step.Do(cast.copy(withoutPaying = false))
        }
        Cards.define("Sudden Opening C47", CardDefinition(base.layout, listOf(face.copy(name = "Sudden Opening C47",
            abilities = listOf(Ability.Spell(spell.instructions.copy(steps = steps)))))))
    }
    private val scorch = Cards.inventFaces("Split",
        face("Scorch C47", "{X}{R}", "Sorcery", "Scorch C47 deals X damage to any target.\n$fuse", null, null, null),
        face("Mend C47", "{1}{W}", "Sorcery", "You gain 2 life.\n$fuse", null, null, null))

    // CR 601.3a, 702.102a: with 3 chosen, X = 0 is prohibited, X = 2 isn't: an effect lets her cast both halves too
    @Test
    fun anEffectsFusedSpellMayBeBegunWhenSomeXHelps() = scenario(players = 3) {
        bob.hand(numberWarden)
        lands(alice, "Mountain", 3)
        lands(alice, "Plains", 3)
        alice.hand(opening, scorch)
        bob.castsWithoutCosts(numberWarden)
        playOut()
        bob.answers(Answer.Number(3))
        playOut()
        alice.castsWithoutCosts(opening)
        playOut(scorch)
        option("Scorch C47 // Mend C47")
        decision<Decision.Announce>()
        assertFailsWith<IllegalArgumentException> { alice.answers(Answer.Number(0)) }
        alice.answers(Answer.Number(2))
        playOut("carol")
        expect {
            carol.life shouldBe 18
            alice.life shouldBe 22
        }
    }

    // ---- 7. "During its controller's next combat phase" when the turn ends in it

    private val decree = Cards.invent("Taunting Decree C47", "{R}", "Instant", "Target creature attacks during its controller's next combat phase if able.")
    private val snap = Cards.invent("Hourglass Snap C47", "{U}", "Instant", "End the turn.")

    // CR 725.1d, 500.5: the combat phase that ended in its beginning was Bob's next one: in the turn after he needn't attack
    @Test
    fun aCombatPhaseTheTurnsEndCutsShortWasTheNextOne() = scenario(players = 3) {
        libraries()
        bob.battlefield(ogre)
        alice.hand(decree, snap)
        alice.castsWithoutCosts(decree, target = ogre)
        resolveAll()
        advanceTo(TurnStep.BeginningOfCombat, turn = 2)
        alice.castsWithoutCosts(snap)
        allPass()
        advanceTo(TurnStep.DeclareAttackers, turn = 5)
        bob.attacks()
        expect { ogre.tapped shouldBe false }
    }

    // CR 508.1d: ended before combat, that turn had no combat phase: his next one is still to come
    @Test
    fun aTurnEndedBeforeCombatLeavesTheNextOneToCome() = scenario(players = 3) {
        libraries()
        bob.battlefield(ogre)
        alice.hand(decree, snap)
        alice.castsWithoutCosts(decree, target = ogre)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        alice.castsWithoutCosts(snap)
        allPass()
        advanceTo(TurnStep.DeclareAttackers, turn = 5)
        assertFailsWith<IllegalArgumentException> { bob.attacks() }
    }

    // ---- 8. What a token enters as, and its enters triggers

    private val boss = Cards.invent("Riotcaller Boss C47", "{2}{R}", "Creature — Goblin",
        "Riot (This creature enters with your choice of a +1/+1 counter or haste.)\nOther Goblins you control have riot.", "2/2")
    private val drummer = Cards.invent("Gate Drummer C47", "{1}{R}", "Creature — Human", "Whenever a creature you control with haste enters, draw a card.", "1/1")
    private val rally = Cards.invent("Goblin Ruckus C47", "{R}", "Sorcery", "Create two 1/1 red Goblin creature tokens.")

    // CR 603.6a, 614.12, 702.136a: a token whose riot gives it haste has it as it enters, so the Drummer triggers for it; with the counter it doesn't
    @Test
    fun aTokensRiotHasteIsThereAsItEnters() = listOf("Haste" to 2, "+1/+1" to 0).forEach { (choice, cards) ->
        scenario(players = 3) {
            libraries()
            alice.battlefield(boss, drummer)
            alice.hand(rally)
            alice.castsWithoutCosts(rally)
            resolve()
            repeat(2) {
                val open = decision<Decision.ChooseOption>()
                answer(Answer.Option(open.options.first { it.contains(choice, ignoreCase = true) }))
            }
            resolveAll()
            expect { alice.hand.size shouldBe cards }
        }
    }

    // ---- 9. "You may cast this spell as though it had flash if you control a Wizard", cast by another player

    private val pilferer = Cards.invent("Harbor Pilferer C47", "{1}{U}", "Creature — Human Rogue",
        "Whenever this creature deals combat damage to a player, exile the top card of that player's library. You may cast that card for as long as it remains exiled, and mana of any type can be spent to cast that spell.", "2/1")
    private val wizard = Cards.invent("Tide Wizard C47", "{1}{U}", "Creature — Human Wizard", "", "1/3")
    private val undertow = Cards.invent("Tidal Undertow C47", "{2}{U}", "Sorcery",
        "You may cast this spell as though it had flash if you control a Wizard.\nReturn target creature to its owner's hand.")

    // CR 109.5, 601.3d: "you" is Alice, who casts Bob's card: her Wizard counts, Bob's doesn't
    @Test
    fun conditionalFlashIsJudgedForWhoeverCasts() = listOf(true, false).forEach { hers ->
        scenario(players = 3) {
            alice.battlefield(pilferer, "Island", "Island", "Island")
            (if (hers) alice else bob).battlefield(wizard)
            carol.battlefield(bear)
            bob.library(undertow, "Island")
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(pilferer, defender = "bob")
            while (state.turn.step != TurnStep.CombatDamage) if (state.priority.holder == null) declareNone() else passPriority()
            resolveAll()
            assertEquals(Zone.Exile, state.objOrThrow(card(undertow)).zone)
            assertEquals(hers, castsOf(undertow).isNotEmpty(), "Alice's Wizard: $hers")
            if (hers) {
                alice.casts(undertow, target = bear)
                playOut()
                expect { bear.zone shouldBe Zone.Hand }
            }
        }
    }

    // ---- 10. A card exiled face down and its own costs

    private val raid = Cards.invent("Glimmer Raid C47", "{U}", "Sorcery",
        "Exile the top two cards of target opponent's library face down. You may look at and play those cards for as long as they remain exiled.")
    private val sentry = Cards.invent("Cowled Sentry C47", "{4}{G}", "Creature — Elf Warrior",
        "Disguise {2}{G} (You may cast this card face down for {3} as a 2/2 creature with ward {2}. Turn it face up any time for its disguise cost.)", "5/5")
    private val stalker = Cards.invent("Cowled Stalker C47", "{3}{G}{G}", "Creature — Beast",
        "Morph {2}{G} (You may cast this card face down as a 2/2 creature for {3}. Turn it face up any time for its morph cost.)", "5/4")
    private val drake = Cards.invent("Gust Drake C47", "{4}{U}", "Creature — Drake",
        "Flying\nWhen this creature enters, draw a card.\nEvoke {1}{U} (You may cast this spell for its evoke cost. If you do, it's sacrificed when it enters.)", "3/3")
    private val hulk = Cards.invent("Clockwork Hulk C47", "{7}", "Artifact Creature — Construct", "Prototype {1}{B}{B} — 3/3", "6/6")

    private fun Scenario.raids(card: String, land: String) {
        libraries()
        lands(alice, land, 3)
        bob.library(card, "Swamp")
        alice.hand(raid)
        alice.castsWithoutCosts(raid, target = "bob")
        playOut()
        assertTrue(state.objOrThrow(card(card)).faceDown)
    }

    // CR 406.3a, 702.168b, 702.37c: cast face down for {3}, it isn't turned face up first
    @Test
    fun aCardExiledFaceDownMayBeCastFaceDown() = listOf(sentry, stalker).forEach { hidden ->
        scenario(players = 3) {
            raids(hidden, "Forest")
            alice.casts(hidden, way = castsOf(hidden).single())
            playOut()
            expect {
                hidden.zone shouldBe Zone.Battlefield
                hidden.power shouldBe 2
            }
            assertTrue(state.objOrThrow(card(hidden)).faceDown)
        }
    }

    // CR 406.3a, 601.2b, 702.74a: turned face up before it's cast, it has its evoke cost
    @Test
    fun aCardExiledFaceDownMayBeEvoked() = scenario(players = 3) {
        raids(drake, "Island")
        alice.casts(drake, way = castsOf(drake).single())
        playOut()
        expect {
            drake.zone shouldBe Zone.Graveyard
            alice.hand.size shouldBe 1
        }
    }

    // CR 406.3a, 719.3: and it may be cast prototyped
    @Test
    fun aCardExiledFaceDownMayBeCastPrototyped() = scenario(players = 3) {
        raids(hulk, "Swamp")
        alice.casts(hulk, way = castsOf(hulk).single())
        playOut()
        expect { hulk.power shouldBe 3 }
    }

    // ---- Extra: hybrid symbols of "its mana cost reduced by {2}"

    private val gorger = Cards.invent("Vision Gorger C47", "{1}{B}", "Creature — Demon Cleric",
        "Each nonland card in your hand without foretell has foretell. Its foretell cost is equal to its mana cost reduced by {2}. (During your turn, you may pay {2} and exile it from your hand face down. Cast it on a later turn for its foretell cost.)", "0/3")
    private val balm = Cards.invent("Twofold Balm C47", "{2/W}{2/U}", "Sorcery", "You gain 4 life.")
    private val blink = Cards.invent("Blink Into Shape C47", "{1}{U}", "Instant",
        "You may put a creature card from your hand onto the battlefield. If you do, sacrifice it unless you pay its mana cost reduced by {2}.")
    private val sentinel = Cards.invent("Twofold Sentinel C47", "{2/W}{2/U}", "Artifact Creature — Golem", "", "2/2")

    // CR 601.2b, 601.2f, 118.13a: whichever symbol is announced as {2} is what the reduction takes off, so the other colour pays the rest
    @Test
    fun aForetellCostReducedByTwoLeavesEitherHybridSymbol() = listOf("Plains", "Island").forEach { land ->
        scenario {
            libraries()
            alice.battlefield(gorger, land, "Swamp")
            alice.hand(balm)
            alice.takesSpecialAction(balm, "foretell")
            advanceTo(TurnStep.PrecombatMain, turn = 3)
            alice.casts(balm, way = castsOf(balm).single(), paying = listOf(land))
            playOut()
            expect { alice.life shouldBe 24 }
        }
    }

    // CR 118.12, 118.13b: the same for a cost paid as a spell resolves; a Swamp pays neither {2/W} nor {2/U} (CR 118.3), and two pay either
    @Test
    fun aCostReducedOnResolutionLeavesEitherHybridSymbol() =
        listOf(listOf("Plains") to true, listOf("Island") to true, listOf("Swamp") to false, listOf("Swamp", "Swamp") to true).forEach { (lands, paid) ->
            scenario {
                alice.battlefield(*lands.toTypedArray())
                alice.hand(blink, sentinel)
                alice.castsWithoutCosts(blink)
                playOut(sentinel)
                expect { sentinel.zone shouldBe (if (paid) Zone.Battlefield else Zone.Graveyard) }
                if (paid) assertTrue(state.battlefield.map { state.objOrThrow(it) }.filter { nameOf(it) in lands }.all { it.tapped })
            }
        }

    // CR 118.12, 118.13a (owner, 2026-12-31): which of the costs was paid, as a host's history says it: {2/W}{2/U} less {2} is {2/U}, or {W} with the {2} taken off the other
    @Test
    fun theCostPaidOnResolutionIsTold() = listOf("Plains" to "{W}", "Island" to "{2/U}").forEach { (land, cost) ->
        scenario {
            alice.battlefield(land)
            alice.hand(blink, sentinel)
            alice.castsWithoutCosts(blink)
            while (pending !is Decision.ManaPayment) when (val d = pending) {
                null -> allPass()
                is Decision.May -> answer(Answer.YesNo(true))
                is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(1)))
                else -> fail("$d")
            }
            val payment = decision<Decision.ManaPayment>()
            assertEquals(1, payment.orCosts.size, "$payment")
            val paid = Answer.ManaPayment(payment.suggestion)
            assertEquals(cost, arcanum.engine.CastScreen.paidCost(payment, paid, answer(paid).changes).toString(), land)
        }
    }
}
