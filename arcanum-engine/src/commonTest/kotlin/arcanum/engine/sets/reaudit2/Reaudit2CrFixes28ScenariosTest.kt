package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.OracleCard
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 28, played: copies of blitzed and dashed spells (CR 608.3f, g), enlist abilities (CR 702.154d), read
 * ahead after a change of control (CR 702.155a), freerunning and prowl judging the damage's source as it was (CR 702.173a, 702.76a). The scenarios
 * marked "already worked" guard what earlier batches fixed. The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes28ScenariosTest {
    private val p1p1: CounterKind = CounterKind.PowerToughness(1, 1)
    private val bear = Cards.invent("Thicket Bear C28", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Furrow Ox C28", "{2}{G}", "Creature — Ox", "", "3/3")
    private val twin = Cards.invent("Twinned Ambition C28", "{1}{U}{U}", "Instant", "Copy target creature spell you control.")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(6) { "Island" }) }
    private fun Scenario.tokens() = state.battlefield.map { state.objOrThrow(it) }.filter { it.isToken }
    private fun Scenario.ways(player: ScenarioPlayer, name: String): List<CastWay> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way }
    private fun Scenario.lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })
    private fun Scenario.fight(attacker: String, defender: ScenarioPlayer, by: ScenarioPlayer = alice) {
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(by.id, listOf(Attack(card(attacker), TargetRef.Player(defender.id)))))
        playOut()
        advanceTo(TurnStep.CombatDamage)
        playOut()
    }

    // ---- 1. A disturbed card is judged by its back face (CR 702.146a, 712.8c), already worked (CR fixes 04)

    private val keeper = Cards.inventFaces("Transform",
        OracleCard("Lantern Keeper C28", "{2}{W}{W}", "Creature — Human Cleric", "Disturb {1}{W} (You may cast this card transformed from your graveyard for its disturb cost.)", power = "2", toughness = "2"),
        OracleCard("Keeper's Glow C28", null, "Enchantment — Aura", """
            Enchant creature
            Enchanted creature gets +1/+1 and has flying.
            If Keeper's Glow C28 would be put into a graveyard from anywhere, exile it instead.
        """.trimIndent(), colorIndicator = "W"))
    private val herald = Cards.invent("Wildwood Herald C28", "{2}{G}{G}", "Creature — Elf Druid", "You may cast creature spells as though they had flash.", "3/3")
    private val shroud = Cards.invent("Aether Shroud C28", "{2}{U}", "Enchantment", "Each opponent can't cast creature spells with mana value greater than the number of lands that player controls.")
    private val ban = Cards.invent("Weighty Ban C28", "{2}{W}", "Enchantment", "Each opponent can't cast noncreature spells with mana value greater than the number of lands that player controls.")

    private fun Scenario.keeperBuried() {
        libraries()
        lands(alice, "Plains", 2)
        alice.battlefield(bear)
        alice.graveyard(keeper)
    }

    @Test
    fun flashForCreatureSpellsDoesntHelpAnAuraBackFace() = scenario {
        keeperBuried()
        alice.battlefield(herald)
        assertEquals(1, ways(alice, keeper).size)
        advanceTo(TurnStep.End)
        assertEquals(emptyList(), ways(alice, keeper))
    }

    @Test
    fun prohibitionsLookAtTheBackFaceWithTheFrontsManaValue() {
        listOf(shroud to 1, ban to 0).forEach { (enchantment, offered) ->
            scenario {
                keeperBuried()
                bob.battlefield(enchantment)
                assertEquals(offered, ways(alice, keeper).size, enchantment)
            }
        }
    }

    // ---- 2, 10. One alternative cost for a spell (CR 118.9a, 601.2b, 702.148a, 702.170d), already worked (CR fixes 02)

    private val insight = Cards.invent("Boundless Insight C28", "{7}{U}{U}{U}", "Enchantment", "You may cast spells from your hand without paying their mana costs.")
    private val verdict = Cards.invent("Severing Verdict C28", "{1}{W}", "Instant",
        "Cleave {5}{W} (You may cast this spell for its cleave cost. If you do, remove the words in square brackets.)\nDestroy target [attacking] creature.")
    private val squall = Cards.invent("Gunpowder Squall C28", "{1}{R}", "Sorcery", """
        Gunpowder Squall C28 deals 3 damage to target creature you don't control.
        Overload {4}{R}{R} (You may cast this spell for its overload cost. If you do, change "target" in its text to "each.")
        Plot {R} (You may pay {R} and exile this card from your hand. Cast it as a sorcery on a later turn without paying its mana cost. Plot only as a sorcery.)
    """)
    private val lunge = Cards.invent("Rooftop Lunge C28", "{3}{B}", "Instant",
        "Freerunning {1}{B} (You may cast this spell for its freerunning cost if you dealt combat damage to a player this turn with an Assassin or commander.)\nDestroy target creature.\nFlashback {4}{B}{B}")

    @Test
    fun aFreeCastIsntCleaved() = scenario {
        alice.battlefield(insight)
        lands(alice, "Plains", 6)
        bob.battlefield(bear)
        alice.hand(verdict)
        val ways = ways(alice, verdict)
        // paid for its cleave cost only
        assertTrue(ways.any { it.alternative != null && it.permission == null }, "$ways")
        assertTrue(ways.none { it.alternative != null && it.permission != null }, "$ways")
    }

    @Test
    fun aPlottedCardIsntOverloaded() = scenario {
        libraries()
        lands(alice, "Mountain", 7)
        bob.battlefield(bear, ox)
        alice.hand(squall)
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(squall) })
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        expect { alice.exile has squall }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(listOf(null), ways(alice, squall).map { it.alternative })
    }

    @Test
    fun aFlashedBackSpellIsntCastForFreerunning() = scenario {
        libraries()
        lands(alice, "Swamp", 6)
        alice.battlefield(assassin)
        bob.battlefield(bear)
        alice.graveyard(lunge)
        fight(assassin, bob)
        assertEquals(listOf(null), ways(alice, lunge).map { it.alternative })
    }

    // ---- 3. Each casualty triggers for its own payment (CR 702.153b), already worked (CR fixes 18)

    private val quillmaw = Cards.invent("Quillmaw, the Debater C28", "{2}{W}{B}", "Legendary Creature — Elder Dragon",
        "Flying\nEach instant and sorcery spell you cast has casualty 1.", "4/4")
    private val lash = Cards.invent("Ledger Lash C28", "{1}{R}", "Instant",
        "Casualty 1 (As you cast this spell, you may sacrifice a creature with power 1 or greater. When you do, copy this spell and you may choose a new target for the copy.)\nLedger Lash C28 deals 1 damage to any target.")

    private fun lashed(pays: List<Boolean>): Int {
        var life = 0
        scenario {
            alice.battlefield(quillmaw, bear, ox)
            lands(alice, "Mountain", 2)
            alice.hand(lash)
            alice.casts(lash)
            pays.forEach { pay ->
                assertTrue(pending is Decision.May, "each casualty cost is asked for: $pending")
                answer(Answer.YesNo(pay))
            }
            if (pending is Decision.Targets) answer(Answer.Targets(listOf(target("bob"))))
            playOut(bear, ox, may = false)
            assertTrue(state.stack.isEmpty() && pending == null, "$pending")
            life = bob.life
        }
        return life
    }

    @Test
    fun onlyThePaidCasualtyCopies() {
        assertEquals(18, lashed(listOf(true, false)))
        assertEquals(18, lashed(listOf(false, true)))
        assertEquals(17, lashed(listOf(true, true)))
    }

    // ---- 4. A copy of a blitzed or dashed spell gets the delayed trigger too (CR 608.3f, g, 707.10)

    private val bruiser = Cards.invent("Alley Bruiser C28", "{2}{R}", "Creature — Human Warrior",
        "Blitz {1}{R} (If you cast this spell for its blitz cost, it gains haste and \"When this creature dies, draw a card.\" Sacrifice it at the beginning of the next end step.)", "3/3")
    private val raider = Cards.invent("Gale Raider C28", "{2}{R}", "Creature — Human Warrior",
        "Dash {1}{R} (You may cast this spell for its dash cost. If you do, it gains haste, and it's returned from the battlefield to its owner's hand at the beginning of the next end step.)", "3/1")

    private fun Scenario.copied(name: String, way: Scenario.() -> CastWay) {
        libraries()
        lands(alice, "Mountain", 3)
        alice.hand(name, twin)
        alice.casts(name, way = way())
        alice.castsWithoutCosts(twin, target = name)
        playOut()
        assertEquals(1, tokens().size)
    }

    @Test
    fun aCopyOfABlitzedCreatureIsSacrificedToo() = scenario(players = 3) {
        copied(bruiser) { alternativeOf(bruiser, Keyword.Blitz.Kind) }
        assertEquals(0, alice.hand.size)
        advanceTo(TurnStep.End)
        playOut()
        assertTrue(tokens().isEmpty(), "the token is sacrificed")
        expect {
            alice.graveyard has bruiser
            alice.hand.size shouldBe 2
        }
    }

    // CR 603.7c, 111.7: the token is returned to its owner's hand and ceases to exist
    @Test
    fun aCopyOfADashedCreatureLeavesToo() = scenario {
        copied(raider) { alternativeOf(raider, Keyword.Dash.Kind) }
        advanceTo(TurnStep.End)
        playOut()
        assertTrue(tokens().isEmpty(), "the token is returned")
        expect { alice.hand has raider }
    }

    private val drifter = Cards.invent("Starlane Drifter C28", "{4}{R}", "Creature — Human Pilot",
        "Warp {1}{R} (You may cast this card from your hand for its warp cost. Exile this creature at the beginning of the next end step, then you may cast it from exile on a later turn.)", "3/2")

    // CR 702.185a, 608.3g: and a warped one's
    @Test
    fun aCopyOfAWarpedCreatureIsExiledToo() = scenario {
        copied(drifter) { alternativeOf(drifter, Keyword.Warp.Kind) }
        advanceTo(TurnStep.End)
        playOut()
        assertTrue(tokens().isEmpty(), "the token is exiled")
        expect { alice.exile has drifter }
    }

    // cast for its mana cost there is no such trigger, for the copy either
    @Test
    fun aCopyOfAnOrdinaryCastStays() = scenario {
        copied(bruiser) { CastWay() }
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(1, tokens().size)
        expect { alice.battlefield has bruiser }
    }

    // ---- 6. A copied X creature spell's token enters with its X counters (CR 702.156a, 107.3m, 707.10), already worked (CR fixes 03, 19)

    private val brood = Cards.invent("Brood Ravager C28", "{X}{G}{G}", "Creature — Tyranid",
        "Ravenous (This creature enters with X +1/+1 counters on it. If X is 5 or more, draw a card when it enters.)", "0/0")
    private val hydra = Cards.invent("Budding Hydra C28", "{X}{G}{G}", "Creature — Hydra", "This creature enters with X +1/+1 counters on it.", "0/0")

    @Test
    fun aCopiedXCreatureHasItsCounters() {
        listOf(brood to 2, hydra to 0).forEach { (name, drawn) ->
            scenario {
                libraries()
                lands(alice, "Forest", 7)
                alice.hand(name, twin)
                alice.casts(name, x = 5)
                alice.castsWithoutCosts(twin, target = name)
                playOut()
                assertEquals(5, tokens().single().counters(p1p1), name)
                assertEquals(drawn, alice.hand.size, name)
            }
        }
    }

    // ---- 7. Each enlist ability triggers for the creature enlisted for it (CR 702.154d, 607.2h)

    private val horn = Cards.invent("Muster Horn C28", "{2}", "Artifact", "Creatures you control have enlist.")
    private val rider = Cards.invent("Vanguard Rider C28", "{1}{W}", "Creature — Human Knight",
        "Enlist (As this creature attacks, you may tap a nonattacking creature you control without summoning sickness. When you do, add its power to this creature's until end of turn.)", "2/2")

    private fun ridersPower(vararg enlisted: String): Int? {
        var power: Int? = null
        scenario {
            alice.battlefield(horn, rider, bear, ox)
            advanceTo(TurnStep.DeclareAttackers)
            perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(rider), TargetRef.Player(bob.id), enlisted.map { card(it) }))))
            assertEquals(enlisted.size, state.stack.size + ((pending as? Decision.OrderTriggers)?.triggers?.size ?: 0), "one trigger for each creature enlisted")
            playOut()
            power = view()[card(rider)]!!.characteristics!!.power
        }
        return power
    }

    @Test
    fun eachEnlistTriggersForItsOwnCreature() {
        assertEquals(2, ridersPower())
        assertEquals(5, ridersPower(ox))
        assertEquals(7, ridersPower(ox, bear))
    }

    // ---- 8. Read ahead's limit is for the turn the Saga entered, not the turn its control changed (CR 702.155a, 715.2b)

    private val chronicle = Cards.invent("Chronicle of Embers C28", "{2}{B}", "Enchantment — Saga", """
        Read ahead (Choose a chapter and start with that many lore counters. Add one after your draw step. Skipped chapters don't trigger. Sacrifice after III.)
        I — Draw a card.
        II — Each opponent loses 2 life.
        III — You gain 4 life.
    """)
    private val legacy = Cards.invent("Borrowed Legacy C28", "{2}{U}", "Sorcery", "Gain control of target enchantment.")
    private val surge = Cards.invent("Tale Surge C28", "{U}", "Instant", "Put two lore counters on target Saga.")

    @Test
    fun aStolenReadAheadSagaTriggersEveryChapterPassed() = scenario(players = 3) {
        libraries()
        bob.battlefield(chronicle, counters = listOf(CounterKind.Lore to 1))
        alice.hand(legacy, surge)
        alice.castsWithoutCosts(legacy, target = chronicle)
        playOut()
        alice.castsWithoutCosts(surge, target = chronicle)
        playOut()
        expect {
            alice.life shouldBe 24
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // the turn it entered, only the chapter of exactly its number triggers
    @Test
    fun theTurnItEnteredTheLimitHolds() = scenario {
        libraries()
        alice.hand(chronicle, surge)
        alice.castsWithoutCosts(chronicle)
        playOut()
        answer(Answer.Number(1))
        playOut()
        alice.castsWithoutCosts(surge, target = chronicle)
        playOut()
        expect {
            alice.life shouldBe 24
            bob.life shouldBe 20
        }
    }

    // ---- 9. Each squad ability counts its own payments (CR 702.157b), already worked (CR fixes 18)

    private val captain = Cards.invent("Twinbanner Captain C28", "{2}{W}", "Creature — Human Soldier", "Squad {2}\nSquad {1}{W}", "2/2")

    @Test
    fun eachSquadCountsItsOwnPayments() = scenario {
        lands(alice, "Plains", 9)
        alice.hand(captain)
        alice.casts(captain)
        val times = ArrayDeque(listOf(2, 1))
        while (times.isNotEmpty()) answer(when (val d = pending) {
            is Decision.ChooseNumber -> Answer.Number(times.removeFirst())
            else -> error("$d")
        })
        playOut()
        assertEquals(3, tokens().size)
    }

    // ---- 11, 12. Freerunning and prowl: the caster's own source, as it was when it dealt the damage (CR 702.173a, 702.76a)

    private val assassin = Cards.invent("Cutpurse Shadow C28", "{1}{B}", "Creature — Human Assassin", "", "2/1")
    private val thief = Cards.invent("Vault Shadow C28", "{1}{B}", "Creature — Human Assassin",
        "Whenever this creature deals combat damage to a player, exile the top card of that player's library. You may cast that card for as long as it remains exiled, and mana of any type can be spent to cast that spell.", "2/1")
    private val takedown = Cards.invent("Silent Takedown C28", "{3}{B}", "Instant",
        "Freerunning {1}{B} (You may cast this spell for its freerunning cost if you dealt combat damage to a player this turn with an Assassin or commander.)\nDestroy target creature.")
    private val courier = Cards.invent("Rooftop Courier C28", "{1}{W}", "Creature — Human Warrior", "", "2/2")
    private val cowl = Cards.invent("Brotherhood Cowl C28", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0 and is an Assassin in addition to its other types.\nEquip {1}")
    private val frog = Cards.invent("Sudden Tadpole C28", "{U}", "Instant", "Until end of turn, target creature loses all abilities and becomes a blue Frog with base power and toughness 1/1.")
    private val treason = Cards.invent("Lasting Betrayal C28", "{2}{R}", "Instant", "Gain control of target creature.")
    private val pickpocket = Cards.invent("Quayside Pickpocket C28", "{3}{B}", "Creature — Goblin Warrior",
        "Prowl {1}{B} (You may cast this for its prowl cost if you dealt combat damage to a player this turn with a Goblin or Warrior.)", "2/2")

    private fun Scenario.freerunning(player: ScenarioPlayer, name: String = takedown): Boolean = ways(player, name).any { it.alternative != null }

    // already worked (CR fixes 10): "you" is the player casting it, not its owner
    @Test
    fun anothersCardIsJudgedByTheCastersAssassins() = scenario(players = 3) {
        carol.battlefield(bear)
        lands(alice, "Swamp", 2)
        alice.battlefield(thief)
        bob.library(takedown, "Island", "Island")
        fight(thief, bob)
        expect { bob.exile has takedown }
        assertTrue(freerunning(alice))
    }

    @Test
    fun anAssassinSinceTheDamageDoesntCount() = scenario {
        libraries()
        lands(alice, "Swamp", 4)
        alice.battlefield(courier, cowl)
        alice.hand(takedown)
        fight(courier, bob)
        advanceTo(TurnStep.PostcombatMain)
        assertFalse(freerunning(alice))
        alice.activatesWithoutCosts(cowl, target = courier)
        playOut()
        assertTrue(view()[card(courier)]!!.characteristics!!.subtypes.any { it.name == "Assassin" })
        assertFalse(freerunning(alice), "it was no Assassin as it dealt the damage")
    }

    @Test
    fun anAssassinThatBecameAFrogStillCounts() = scenario {
        libraries()
        lands(alice, "Swamp", 2)
        alice.battlefield(assassin)
        alice.hand(takedown)
        bob.hand(frog)
        fight(assassin, bob)
        bob.castsWithoutCosts(frog, target = assassin)
        playOut()
        assertTrue(freerunning(alice))
    }

    // three players: only the player who controlled it then
    @Test
    fun aStolenAssassinCountsForItsControllerThen() = scenario(players = 3) {
        libraries()
        listOf(alice, bob).forEach { lands(it, "Swamp", 2) }
        val other = Cards.invent("Hushed Takedown C28", "{3}{B}", "Instant", "Freerunning {1}{B}\nDestroy target creature.")
        alice.battlefield(assassin)
        alice.hand(takedown)
        bob.hand(treason, other)
        fight(assassin, carol)
        bob.castsWithoutCosts(treason, target = assassin)
        playOut()
        assertEquals(bob.id, view()[card(assassin)]!!.controller)
        assertTrue(freerunning(alice))
        allPassUntil(bob)
        assertFalse(freerunning(bob, other))
    }

    // CR 702.76a: prowl the same; a source that died since still counts
    @Test
    fun prowlLooksAtTheSourceAsItWas() = scenario {
        libraries()
        lands(alice, "Swamp", 2)
        alice.battlefield(courier)
        alice.hand(pickpocket)
        bob.hand(frog)
        fight(courier, bob)
        bob.castsWithoutCosts(frog, target = courier)
        playOut()
        advanceTo(TurnStep.PostcombatMain)
        assertTrue(freerunning(alice, pickpocket))
    }

    /** Priority passed until [player] has it. */
    private fun Scenario.allPassUntil(player: ScenarioPlayer) {
        var guard = 5
        while (state.priority.holder != player.id && guard-- > 0) perform(Input.PassPriority(state.priority.holder!!))
        assertEquals(player.id, state.priority.holder)
    }
}
