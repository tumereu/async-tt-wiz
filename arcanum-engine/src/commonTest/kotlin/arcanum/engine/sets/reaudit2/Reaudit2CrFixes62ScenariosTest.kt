package arcanum.engine.sets.reaudit2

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
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import arcanum.parser.OracleCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 62, played: permanents tapped or untapped together are one event (CR 502.3, 508.1f, 603.2c), creatures put onto
 * the battlefield attacking before attackers are declared, or that can't be attacking (506.3a, b, 508.4, 508.8), a blocker gone to pay for its block (509.1g),
 * flash whose condition ends as the spell is cast (601.6a), random costs paid last (601.2h), what an additional trigger is caused by (603.2d) and the limits of
 * triggered abilities whose source left (603.2h, 603.10a).
 * The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes62ScenariosTest {
    private val bear = Cards.invent("Marsh Bear C62", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Placid Ox C62", "{4}{W}", "Creature — Ox", "Vigilance", "5/5")
    private val wolf = Cards.invent("Fen Wolf C62", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val crab = Cards.invent("Shoal Crab C62", "{1}{U}", "Creature — Crab", "", "1/3")
    private val relic = Cards.invent("Dusty Relic C62", "{1}", "Artifact", "")

    private fun Scenario.libraries(count: Int = 10) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.idOf(name: String): ObjectId = (target(name) as TargetRef.Object).id
    private fun Scenario.token(): ObjectId = state.battlefield.single { state.objOrThrow(it).isToken }

    // ---- 1. Tapped and untapped together

    private val orders = Cards.invent("Marching Orders C62", "{2}{U}", "Enchantment", "Whenever one or more creatures you control become tapped, draw a card.")
    private val each = Cards.invent("Marching Tithe C62", "{2}{W}", "Enchantment", "Whenever a creature you control becomes tapped, you gain 1 life.")
    private val chime = Cards.invent("Dawn Chime C62", "{1}", "Artifact", "Whenever you untap one or more permanents during your untap step, you gain 1 life.")
    private val lull = Cards.invent("Sudden Lull C62", "{W}", "Sorcery", "Tap all creatures.")

    // CR 508.1f, 603.2c: three attackers become tapped in one event; an ability that triggers on each triggers three times
    @Test
    fun attackersBecomeTappedTogether() = scenario(players = 3) {
        libraries()
        alice.battlefield(orders, each, bear, wolf, crab, ox)
        turn(step = TurnStep.DeclareAttackers, priority = null)
        alice.attacks(bear, wolf, crab, ox)
        playOut()
        assertEquals(1, alice.hand.size)
        assertEquals(23, alice.life)
    }

    // CR 502.3: so is what untaps in the untap step, once for all of it
    @Test
    fun theUntapStepUntapsAllAtOnce() = scenario(players = 3) {
        libraries()
        alice.battlefield(chime)
        alice.battlefield("Plains", "Plains", "Plains", "Plains", bear, tapped = true)
        turn(number = 3, active = players[2], step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, 4)
        playOut()
        assertEquals(21, alice.life)
        assertFalse(state.objOrThrow(idOf(bear)).tapped)
    }

    // One instruction taps them all together, each player's trigger seeing its own
    @Test
    fun oneInstructionTapsTogether() = scenario(players = 3) {
        libraries()
        alice.battlefield(orders, bear, bear)
        bob.battlefield(orders, bear, ox)
        alice.hand(lull)
        alice.castsWithoutCosts(lull)
        playOut()
        assertEquals(listOf(1, 1), listOf(alice.hand.size, bob.hand.size))
    }

    // ---- 2. Attacking before attackers are declared

    private val vanguard = Cards.invent("Vanguard Call C62", "{2}{R}", "Instant", "Create a 3/1 red Warrior creature token that's tapped and attacking.")
    private val whenever = Cards.invent("War Banner C62", "{2}{R}", "Enchantment", "Whenever a creature you control attacks, you gain 1 life.")
    private val loner = Cards.invent("Lone Prowler C62", "{1}{R}", "Creature — Cat", "Whenever this creature attacks alone, you gain 10 life.", "2/2")

    // CR 506.1, 508.4, 508.8: in her beginning of combat step the token attacks the player she chooses, and deals its damage though nothing else is declared
    @Test
    fun aTokenAttacksFromTheBeginningOfCombat() = scenario(players = 3) {
        libraries()
        alice.battlefield(whenever, bear)
        alice.hand(vanguard)
        turn(step = TurnStep.BeginningOfCombat)
        alice.castsWithoutCosts(vanguard)
        resolve()
        answer(Answer.Targets(listOf(TargetRef.Player(bob.id))))
        assertEquals(listOf(token()), state.combat?.attackers?.map { it.id })
        assertFalse(state.attackersDeclared)
        advanceTo(TurnStep.DeclareAttackers)
        assertTrue(Engine.options(state, alice.id).any { it is Input.DeclareAttackers })
        declareNone()
        assertTrue(state.attackersDeclared)
        advanceTo(TurnStep.EndOfCombat)
        assertEquals(listOf(20, 17), listOf(alice.life, bob.life))
    }

    // CR 506.5, 508.1k: it goes on attacking beside those declared, which alone "attacked"; it isn't one to declare
    @Test
    fun attackersAreDeclaredBesideIt() = scenario(players = 3) {
        libraries()
        alice.battlefield(whenever, loner)
        alice.hand(vanguard)
        turn(step = TurnStep.BeginningOfCombat)
        alice.castsWithoutCosts(vanguard)
        resolve()
        answer(Answer.Targets(listOf(TargetRef.Player(bob.id))))
        advanceTo(TurnStep.DeclareAttackers)
        val token = token()
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.DeclareAttackers>().none { d -> d.attacks.any { it.attacker == token } })
        alice.attacks(loner, defender = null)
        assertEquals(2, state.combat?.attackers?.size)
        playOut()
        assertEquals(31, alice.life)
        advanceTo(TurnStep.EndOfCombat)
        assertEquals(15, bob.life)
    }

    // ---- 3. What can't be attacking

    private val ambush = Cards.invent("Ambush Party C62", "{1}{W}", "Instant", "Create a 1/1 white Soldier creature token that's tapped and attacking.")

    // CR 506.3b, 508.8: under a player other than the attacking player it is never attacking, and with no attackers there are no blocks and no damage
    @Test
    fun anotherPlayersTokenIsNeverAttacking() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear)
        bob.hand(ambush)
        turn(step = TurnStep.DeclareAttackers, priority = null)
        declareNone()
        bob.castsWithoutCosts(ambush)
        resolve()
        assertNull(pending)
        assertTrue(state.objOrThrow(token()).tapped)
        assertEquals(false, state.combat?.hadAttackers)
        assertEquals(emptyList(), state.combat?.attackers)
        allPass()
        assertEquals(TurnStep.EndOfCombat, state.turn.step)
    }

    // CR 506.3a: nor is a permanent that isn't a creature there
    @Test
    fun aNoncreatureIsNeverAttacking() = scenario(players = 3) {
        val summons = Cards.invent("Hasty Forgery C62", "{1}{R}", "Instant", "Create a tapped and attacking token that's a copy of target artifact you control.")
        libraries()
        alice.battlefield(relic)
        alice.hand(summons)
        turn(step = TurnStep.DeclareAttackers, priority = null)
        declareNone()
        alice.castsWithoutCosts(summons, target = relic)
        playOut("bob")
        assertEquals(2, state.battlefield.count { nameOf(state.objOrThrow(it)) == relic })
        assertEquals(false, state.combat?.hadAttackers)
    }

    // ---- 4. A blocker sacrificed to pay for blocking

    private val bodyguard = Cards.invent("Reluctant Bodyguard C62", "{W}", "Creature — Human", "This creature can't block unless you sacrifice a creature.", "1/4")
    private val brawler = Cards.invent("Alley Brawler C62", "{4}{R}", "Creature — Ogre", "Whenever this creature becomes blocked, you gain 10 life.\nWhenever this creature attacks and isn't blocked, you gain 1 life.", "5/5")

    // CR 509.1g, h: only a creature still controlled becomes a blocking creature: the attacker is unblocked
    @Test
    fun aBlockerSacrificedForItsBlockDoesntBlock() = scenario(players = 3) {
        libraries()
        alice.battlefield(brawler)
        bob.battlefield(bodyguard, bear)
        turn(step = TurnStep.DeclareAttackers, priority = null)
        alice.attacks(brawler)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bodyguard to brawler)
        if (pending != null) bob.chooses(bodyguard)
        playOut()
        assertEquals(21, alice.life)
        advanceTo(TurnStep.EndOfCombat)
        assertEquals(15, bob.life)
        expect { bob.graveyard has bodyguard }
    }

    // Another creature sacrificed leaves it blocking
    @Test
    fun anotherSacrificeLeavesItBlocking() = scenario(players = 3) {
        libraries()
        alice.battlefield(brawler)
        bob.battlefield(bodyguard, bear)
        turn(step = TurnStep.DeclareAttackers, priority = null)
        alice.attacks(brawler)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bodyguard to brawler)
        if (pending != null) bob.chooses(bear)
        playOut()
        assertEquals(30, alice.life)
        advanceTo(TurnStep.EndOfCombat)
        assertEquals(20, bob.life)
    }

    // ---- 5. Flash whose condition ends as the spell is cast

    private val insight = Cards.invent("Hoarded Insight C62", "{U}", "Sorcery", "If you have seven or more cards in hand, you may cast this spell as though it had flash.\nDraw two cards.")
    private val lesson = Cards.invent("Final Lesson C62", "{U}", "Sorcery — Lesson",
        "If there are three or more Lesson cards in your graveyard, you may cast this spell as though it had flash.\nDraw a card.\nFlashback {U}")
    private val primer = Cards.invent("Dull Primer C62", "{U}", "Sorcery — Lesson", "Draw a card.")
    private val xBolt = Cards.invent("Measured Bolt C62", "{X}{R}", "Sorcery", "You may cast this spell as though it had flash if X is 2 or less.\nYou gain X life.")

    // CR 601.3d, 601.6a: seven cards in hand as she begins; the spell on the Stack leaves six, and the cast goes on
    @Test
    fun flashOutlastsItsCondition() = scenario(players = 3) {
        libraries()
        alice.battlefield("Island")
        alice.hand(insight, *Array(6) { "Forest" })
        turn(active = bob, step = TurnStep.Upkeep, priority = alice)
        alice.casts(insight)
        playOut()
        assertEquals(8, alice.hand.size)
    }

    @Test
    fun withoutItsConditionThereIsNoFlash() = scenario(players = 3) {
        libraries()
        alice.battlefield("Island")
        alice.hand(insight, *Array(5) { "Forest" })
        turn(active = bob, step = TurnStep.Upkeep, priority = alice)
        assertTrue(Engine.options(state, alice.id).none { it is Input.Cast })
    }

    // The same cast from the graveyard as the third Lesson there
    @Test
    fun theThirdLessonItselfIsCast() = scenario(players = 3) {
        libraries()
        alice.battlefield("Island")
        alice.graveyard(lesson, primer, primer)
        turn(active = bob, step = TurnStep.Upkeep, priority = alice)
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().single())
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        playOut()
        assertEquals(1, alice.hand.size)
        expect { alice.exile has lesson }
    }

    // CR 601.2e, 601.3b: a condition on the X announced is still judged with that X
    @Test
    fun aConditionOnXIsJudgedAsAnnounced() = scenario(players = 3) {
        alice.battlefield(*Array(5) { "Mountain" })
        alice.hand(xBolt)
        turn(active = bob, step = TurnStep.Upkeep, priority = alice)
        alice.casts(xBolt, x = 2)
        playOut()
        assertEquals(22, alice.life)
    }

    // ---- 6. Random costs are paid last

    private val rite = Cards.invent("Reckless Rite C62", "{R}", "Sorcery", "As an additional cost to cast this spell, discard a card at random.\nYou gain 3 life.\nJump-start")

    // CR 601.2h: the card chosen for jump-start is discarded first, so the random one is among the others: with two cards it is the other
    @Test
    fun theRandomDiscardComesAfterTheChosenOne() = listOf(bear to ox, ox to bear).forEach { (chosen, other) ->
        (1L..4L).forEach { seed -> scenario(players = 3, seed = seed) {
            libraries()
            alice.battlefield("Mountain")
            alice.graveyard(rite)
            alice.hand(chosen, other)
            perform(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().single())
            var guard = 6
            while (pending != null && guard-- > 0) when (val d = pending) {
                is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
                else -> alice.chooses(chosen)
            }
            playOut()
            assertEquals(23, alice.life)
            assertEquals(0, alice.hand.size)
            expect { alice.graveyard has chosen; alice.graveyard has other }
        } }
    }

    // With one card in hand both discards can't be paid
    @Test
    fun oneCardDoesntPayBothDiscards() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.graveyard(rite)
        alice.hand(bear)
        assertTrue(Engine.options(state, alice.id).none { it is Input.Cast && nameOf(state.objOrThrow(it.card)) == rite })
    }

    // ---- 8. What "triggers an additional time" is caused by

    private val echo = Cards.invent("Echo of Graves C62", "{3}{B}", "Enchantment",
        "If a creature dying causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.")
    private val ledger = Cards.invent("Scrap Ledger C62", "{1}{B}", "Enchantment", "Whenever a noncreature artifact is put into a graveyard from the battlefield, each opponent loses 1 life.")
    private val mourner = Cards.invent("Grave Mourner C62", "{1}{B}", "Enchantment", "Whenever a creature dies, you gain 1 life.")
    private val either = Cards.invent("Ruin Counter C62", "{1}{B}", "Enchantment", "Whenever one or more permanents are put into a graveyard from the battlefield, you gain 10 life.")
    private val ruin = Cards.invent("General Ruin C62", "{4}{B}", "Sorcery", "Destroy all artifacts and creatures.")

    // CR 603.2d: the artifact's death triggers once, though a creature dies in the same event; the creature's twice, and so does one ability for both
    @Test
    fun onlyWhatTheEventCausedTriggersAgain() = scenario(players = 3) {
        libraries()
        alice.battlefield(echo, ledger, mourner, either, relic, bear)
        alice.hand(ruin)
        alice.castsWithoutCosts(ruin)
        playOut()
        assertEquals(listOf(42, 19, 19), players.map { it.life })
    }

    private val panharm = Cards.invent("Chorus of Arrivals C62", "{4}", "Artifact",
        "If a creature entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.")
    private val landfall = Cards.invent("Field Tender C62", "{1}{G}", "Enchantment", "Whenever a land you control enters, you gain 1 life.")
    private val welcome = Cards.invent("Hearth Welcome C62", "{1}{W}", "Enchantment", "Whenever a creature you control enters, you gain 10 life.")
    private val revival = Cards.invent("Great Return C62", "{4}{W}", "Sorcery", "Return all permanent cards from your graveyard to the battlefield.")

    @Test
    fun aLandEnteringWithACreatureTriggersOnce() = scenario(players = 3) {
        libraries()
        alice.battlefield(panharm, landfall, welcome)
        alice.graveyard("Forest", bear)
        alice.hand(revival)
        alice.castsWithoutCosts(revival)
        playOut()
        assertEquals(41, alice.life)
    }

    // ---- 9. "Triggers only once each turn" of a source that left

    private val opportunist = Cards.invent("Grim Opportunist C62", "{2}{B}", "Creature — Vampire",
        "Whenever one or more other creatures die, draw a card. This ability triggers only once each turn.", "1/3")
    private val slay = Cards.invent("Clean Slaying C62", "{B}", "Instant", "Destroy target creature.")

    // CR 603.10a: the ability is judged as it was just before the event, having triggered already this turn
    @Test
    fun aDyingSourceHasTriggeredAlready() = listOf(true to 1, false to 1).forEach { (earlier, drawn) -> scenario(players = 3) {
        libraries()
        alice.battlefield(opportunist)
        bob.battlefield(bear, ox)
        bob.hand(slay, ruin)
        if (earlier) {
            bob.castsWithoutCosts(slay, target = ox)
            playOut()
        }
        bob.castsWithoutCosts(ruin)
        playOut()
        assertEquals(drawn, alice.hand.size)
    } }

    // ---- 10. "Do this only once each turn" of a source that left

    private val scribe = Cards.invent("Thrifty Scribe C62", "{1}{U}", "Creature — Human", "Whenever another creature you control enters, you may pay {1}. If you do, draw a card. Do this only once each turn.", "1/1")
    private val pair = Cards.invent("Twin Arrivals C62", "{2}{W}", "Sorcery", "Create two 1/1 white Soldier creature tokens.")

    // CR 603.2h, 113.7a: both abilities resolve after the Scribe died, and the action is taken once; also when the first resolved before
    @Test
    fun theActionIsTakenOnceThoughItsSourceLeft() = (0..2).forEach { diesAfter -> scenario(players = 3) {
        libraries()
        alice.battlefield(scribe, "Island", "Island", "Island")
        alice.hand(pair)
        bob.hand(slay)
        fun kill() {
            bob.castsWithoutCosts(slay, target = scribe)
            resolve()
        }
        alice.castsWithoutCosts(pair)
        resolve()
        while (pending is Decision.OrderTriggers) answer(Answer.Order((pending as Decision.OrderTriggers).triggers.map { it.index }))
        assertEquals(2, state.stack.size)
        if (diesAfter == 0) kill()
        resolve()
        pays()
        assertEquals(1, alice.hand.size)
        if (diesAfter == 1) kill()
        resolve()
        assertNull(pending, "$diesAfter")
        playOut()
        assertEquals(1, alice.hand.size)
    } }

    private fun Scenario.pays() {
        var guard = 5
        while (pending != null && guard-- > 0) when (val d = pending) {
            is Decision.May -> answer(Answer.YesNo(true))
            is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
            else -> error("$d")
        }
    }

    // ---- A card exiled from the battlefield with its back up is copied as its front

    private val spire = Cards.inventFaces("ModalDoubleFaced",
        OracleCard(name = "Tidal Rebuff C62", manaCost = "{1}{U}", typeLine = "Creature — Fish", text = "", power = "3", toughness = "1"),
        OracleCard(name = "Rebuff Lagoon C62", manaCost = null, typeLine = "Land", text = "{T}: Add {U}."))
    private val imprint = Cards.invent("Land Imprint C62", "{2}{G}", "Sorcery", "Exile target land. Create a token that's a copy of that card.")

    // CR 712.8a, 707.2: the card in exile has only its front face's characteristics
    @Test
    fun aCardExiledWithItsBackUpIsCopiedAsItsFront() = scenario(players = 3) {
        libraries()
        alice.hand(spire, imprint)
        alice.plays(spire, face = 1)
        alice.castsWithoutCosts(imprint, target = "Rebuff Lagoon C62")
        playOut()
        val token = state.objOrThrow(token())
        assertEquals(0, token.face)
        expect { alice.exile has spire }
    }
}
