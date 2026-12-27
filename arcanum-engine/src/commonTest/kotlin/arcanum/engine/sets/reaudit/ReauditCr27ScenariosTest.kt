package arcanum.engine.sets.reaudit

import arcanum.api.CounterKind
import arcanum.api.Designation
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.parser.OracleCard
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import arcanum.engine.state.protector
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 27 (push 2026-12-22), played: whom melee counts (CR 702.121a, 508.6), two emerge abilities (CR 702.119a, 607.5),
 * ascend on a modal spell (CR 702.131a, 608.2c), what an assisting player's mana does (CR 702.132a, 106.6) and assist for a spell cast while
 * something resolves (CR 608.2g); and the defending player of a Siege that left (CR 508.5, 702.116a, 702.130a), right before this batch. The
 * cards are invented, with real cards' oracle wording.
 */
class ReauditCr27ScenariosTest {
    private val bear = Cards.invent("Mossback Bear C27", "{1}{G}", "Creature — Bear", "", "2/2")
    private val smite = Cards.invent("Sudden Smite C27", "{1}{B}", "Instant", "Destroy target creature.")
    private val unsummon = Cards.invent("Swept Ashore C27", "{U}", "Instant", "Return target nonland permanent to its owner's hand.")
    private val pw = Cards.invent("Oathbound Seer C27", "{2}{W}", "Legendary Planeswalker — Seer", "[+1]: You gain 1 life.", loyalty = "4")
    private val siege = Cards.inventFaces("Transform",
        OracleCard("Siege of Emberfall C27", "{2}{R}", "Battle — Siege", "", defense = "3"),
        OracleCard("Emberfall Warden C27", null, "Creature — Elemental", "", power = "4", toughness = "4", colorIndicator = "R"),
    )
    private val defense = listOf(CounterKind.Defense to 3)

    private fun Scenario.libraries(count: Int = 10) = players.forEach { p -> p.library(*Array(count) { "Island" }) }

    /** Alice's Siege, protected by Bob; the last of the setup. */
    private fun Scenario.siegeOfAlice() {
        alice.battlefield(siege, counters = defense)
        settle()
        if (pending is Decision.ChoosePlayer) answer(Answer.Player(bob.id))
        assertEquals(bob.id, state.objOrThrow(card(siege)).protector)
    }

    private fun Scenario.power(name: String) = view()[card(name)]!!.characteristics!!.power

    // ---- 3, 11. The defending player of a Siege that left (right before this batch)

    private val lancer = Cards.invent("Echoing Lancer C27", "{3}{R}", "Creature — Human Knight", "Myriad", "3/3")
    private val tormentor = Cards.invent("Grim Tormentor C27", "{3}{B}", "Creature — Zombie", "Afflict 2", "3/3")

    // CR 508.5, 702.116a: Bob, who protected the Siege, is the defending player: with two players no token is offered
    @Test
    fun myriadAgainstASiegeThatLeftOffersNoToken() = scenario {
        alice.battlefield(lancer)
        bob.hand(unsummon)
        siegeOfAlice()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lancer, defender = siege)
        bob.castsWithoutCosts(unsummon, target = siege)
        resolve()
        allPass()
        assertEquals(null, pending)
        assertTrue(state.stack.isEmpty())
        assertEquals(0, state.battlefield.count { state.objOrThrow(it).token })
    }

    // CR 508.5, 702.130a: Bob loses the 2 life, not Alice, who controlled the Siege
    @Test
    fun afflictAgainstASiegeThatLeft() = scenario {
        alice.battlefield(tormentor)
        bob.battlefield(bear)
        bob.hand(unsummon)
        siegeOfAlice()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(tormentor, defender = siege)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to tormentor)
        assertEquals(1, state.stack.size)
        bob.castsWithoutCosts(unsummon, target = siege)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
        }
    }

    // ---- 4, 5. Melee (CR 702.121a, 508.6)

    private val duelist = Cards.invent("Crownsworn Duelist C27", "{1}{R}", "Creature — Human Knight", "Melee", "2/2")
    private val caller = Cards.invent("Horde Caller C27", "{1}{R}", "Creature — Orc Warrior", """
        Mobilize 2 (Whenever this creature attacks, create two tapped and attacking 1/1 red Warrior creature tokens. Sacrifice them at the beginning of the next end step.)
    """, "2/2")

    // CR 508.6, 508.1b: attacking a planeswalker isn't attacking its controller
    @Test
    fun meleeCountsNoPlaneswalkersController() = scenario(players = 3) {
        alice.battlefield(duelist)
        bob.battlefield(pw, counters = listOf(CounterKind.Loyalty to 4))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(duelist, defender = pw)
        playOut()
        assertEquals(2, power(duelist))
    }

    // CR 508.6, 508.1b: nor is attacking a battle attacking its protector
    @Test
    fun meleeCountsNoBattlesProtector() = scenario {
        alice.battlefield(duelist)
        siegeOfAlice()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(duelist, defender = siege)
        playOut()
        assertEquals(2, power(duelist))
    }

    private fun Scenario.declares(vararg attacks: Pair<String, ScenarioPlayer>) {
        perform(Input.DeclareAttackers(alice.id, attacks.map { (name, at) -> Attack(card(name), TargetRef.Player(at.id)) }))
    }

    // CR 508.4: the Warriors put onto the battlefield attacking Carol never "attacked" her: only Bob counts
    @Test
    fun meleeCountsNoCreaturesPutOntoTheBattlefieldAttacking() = scenario(players = 3) {
        alice.battlefield(duelist, caller)
        advanceTo(TurnStep.DeclareAttackers)
        declares(duelist to bob, caller to bob)
        // mobilize resolves first: it is put on the Stack last
        val order = decision<Decision.OrderTriggers>()
        answer(Answer.Order(order.triggers.sortedBy { it.source != card(duelist) }.map { it.index }))
        var guard = 20
        while (guard-- > 0 && (state.stack.isNotEmpty() || pending != null)) when (val d = pending) {
            null -> allPass()
            is Decision.ChooseOption -> answer(Answer.Option(d.options.first { "carol" in it.lowercase() }))
            is Decision.Targets -> answer(Answer.Targets(listOf(TargetRef.Player(carol.id))))
            is Decision.ChoosePlayer -> answer(Answer.Player(carol.id))
            else -> error("Not expected: $d")
        }
        assertEquals(setOf<TargetRef>(TargetRef.Player(bob.id), TargetRef.Player(carol.id)), state.combat!!.attackers.map { it.target }.toSet())
        assertEquals(3, power(duelist))
    }

    // CR 508.6: Bob was attacked, whatever became of the creature that attacked him
    @Test
    fun meleeCountsAPlayerWhoseAttackerDied() = scenario(players = 3) {
        alice.battlefield(duelist, bear)
        bob.hand(smite)
        advanceTo(TurnStep.DeclareAttackers)
        declares(duelist to carol, bear to bob)
        bob.castsWithoutCosts(smite, target = bear)
        playOut()
        expect { alice.graveyard has bear }
        assertEquals(4, power(duelist))
    }

    // ---- 6. A spell with two emerge abilities (CR 702.119a, 607.5, 113.2c)

    private val herald = Cards.invent("Nullwyrm Herald C27", "{3}{R}", "Creature — Eldrazi",
        "Each creature spell you cast has emerge. The emerge cost is equal to its mana cost.", "3/3")
    private val abomination = Cards.invent("Tidal Abomination C27", "{5}{U}{U}{U}", "Creature — Eldrazi Crab",
        "Emerge {5}{U}{U} (You may cast this spell by sacrificing a creature and paying the emerge cost reduced by that creature's mana value.)", "7/7")
    private val brute = Cards.invent("Quarry Brute C27", "{2}{R}", "Creature — Ogre", "", "3/3")

    private fun Scenario.emergeWays(name: String) = arcanum.engine.Engine.options(state, alice.id).filterIsInstance<Input.Cast>()
        .filter { it.card == card(name, zone = Zone.Hand) && it.way.alternative != null }.map { it.way }

    // {5}{U}{U} (or {5}{U}{U}{U}) less the 3 of the creature sacrificed, once
    @Test
    fun eachEmergeReducesOnlyItsOwnCost() {
        val costs = (0..1).map { i ->
            var cost = ""
            scenario(players = 3) {
                alice.battlefield(herald, brute, *Array(8) { "Island" })
                alice.hand(abomination)
                val ways = emergeWays(abomination)
                assertEquals(2, ways.size, "$ways")
                perform(Input.Cast(alice.id, card(abomination), ways[i]))
                answer(Answer.Objects(listOf(card(brute))))
                cost = decision<Decision.ManaPayment>().cost.toString()
            }
            cost
        }
        assertEquals(setOf("{2}{U}{U}", "{2}{U}{U}{U}"), costs.toSet())
    }

    // ---- 7. Ascend before the modes of a modal spell (CR 702.131a, 608.2c)

    private val rite = Cards.invent("Rite of the Gilded Gate C27", "{1}{U}", "Sorcery", """
        Ascend (If you control ten or more permanents, you get the city's blessing for the rest of the game.)
        Choose one —
        • Draw a card. If you have the city's blessing, draw two cards instead.
        • You gain 3 life.
    """)

    @Test
    fun ascendComesBeforeTheModesOfItsSpell() = scenario(players = 3) {
        libraries()
        alice.battlefield(*Array(10) { "Island" })
        alice.hand(rite)
        alice.casts(rite, modes = listOf(0))
        playOut()
        assertTrue(Designation.CitysBlessing in state.player(alice.id).designations)
        expect { alice.hand.size shouldBe 2 }
    }

    // ---- 9. The assisting player's mana is spent to cast the spell (CR 702.132a, 106.6, 601.2h)

    private val pooled = Cards.invent("Pooled Insight C27", "{4}{U}", "Sorcery", """
        Assist (Another player can pay up to {4} of this spell's cost.)
        Converge — You draw X cards and you lose X life, where X is the number of colors of mana spent to cast this spell.
    """)
    private val gleaning = Cards.invent("Shared Gleaning C27", "{4}{U}", "Sorcery", "Assist (Another player can pay up to {4} of this spell's cost.)\nDraw a card.")
    private val troll = Cards.invent("Causeway Troll C27", "{4}{G}", "Creature — Troll", "Assist (Another player can pay up to {4} of this spell's cost.)", "4/4")
    private val sanctum = Cards.invent("Shared Sanctum C27", null, "Land",
        "{T}: Add one mana of any color. Spend this mana only to cast a creature spell, and that spell can't be countered.")
    private val negate = Cards.invent("Flat Denial C27", "{1}{U}", "Instant", "Counter target spell.")
    private val prism = Cards.invent("Ruddy Prism C27", "{2}", "Artifact",
        "{T}: Add {R}. When that mana is spent to cast a sorcery spell, copy that spell and you may choose new targets for the copy.")

    private fun Scenario.pay() = answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))

    /** Bob says he pays [amount] of [name]'s cost and pays it, then Alice the rest. */
    private fun Scenario.assistedBy(name: String, amount: Int) {
        alice.casts(name, option = "bob")
        bob.answers(Answer.Number(amount))
        assertEquals(bob.id, decision<Decision.ManaPayment>().player)
        pay()
        assertEquals(alice.id, decision<Decision.ManaPayment>().player)
        pay()
    }

    // CR 700.14: and each player's own mana counts for them alone
    @Test
    fun theAssistingPlayersColorsAreSpentOnTheSpell() = scenario(players = 3) {
        libraries()
        alice.battlefield("Island", "Island")
        alice.hand(pooled)
        bob.battlefield("Mountain", "Forest", "Swamp")
        assistedBy(pooled, 3)
        assertEquals(listOf(2, 3, null), players.map { state.spent[it.id]?.amount })
        playOut()
        expect { alice.hand.size shouldBe 4 }
    }

    // CR 106.6: what the assisting player's mana gives the spell
    @Test
    fun theAssistingPlayersManaKeepsTheSpellFromBeingCountered() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.hand(troll)
        bob.battlefield(sanctum)
        carol.hand(negate)
        assistedBy(troll, 1)
        carol.castsWithoutCosts(negate, target = troll)
        playOut()
        expect { alice.battlefield has troll }
    }

    // CR 603.7d: the trigger of the assisting player's mana is theirs: Bob controls the copy and draws for it
    @Test
    fun theAssistingPlayersManaTriggersForThem() = scenario(players = 3) {
        libraries()
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(gleaning)
        bob.battlefield(prism)
        assistedBy(gleaning, 1)
        playOut()
        assertEquals(listOf(1, 1, 0), players.map { state.player(it.id).hand.size })
    }

    // CR 118.3: a payment that isn't what they said they'd pay is refused as they answer, not as the caster pays the rest
    @Test
    fun theAssistingPlayerPaysWhatTheySaid() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(pooled)
        bob.battlefield("Mountain", "Forest", "Swamp")
        alice.casts(pooled, option = "bob")
        bob.answers(Answer.Number(3))
        val d = decision<Decision.ManaPayment>()
        assertFailsWith<IllegalArgumentException> { answer(Answer.ManaPayment(d.suggestion.drop(1))) }
        pay()
        assertEquals(alice.id, decision<Decision.ManaPayment>().player)
    }

    // ---- 10. Assist for a spell cast while something resolves (CR 702.132a, 608.2g)

    private val glimpse = Cards.invent("Stray Vision C27", "{1}{R}", "Sorcery",
        "Exile the top card of your library. You may cast that card. If you don't, Stray Vision C27 deals 2 damage to each opponent.")

    private fun Scenario.glimpses(lands: Int) {
        alice.library(troll, "Island")
        alice.battlefield(*Array(lands) { "Forest" })
        alice.hand(glimpse)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        alice.castsWithoutCosts(glimpse)
        resolve()
        assertTrue(pending is Decision.May)
        answer(Answer.YesNo(true))
    }

    @Test
    fun assistHelpsCastASpellWhileAnotherResolves() = scenario(players = 3) {
        glimpses(lands = 2)
        val who = decision<Decision.ChooseOption>()
        assertEquals(alice.id, who.player)
        // nobody else can help: without Bob the spell can't be cast, so it is refused while he can
        answer(Answer.Option("bob"))
        // four is more than he has
        assertFailsWith<IllegalArgumentException> { bob.answers(Answer.Number(4)) }
        bob.answers(Answer.Number(3))
        assertEquals(bob.id, decision<Decision.ManaPayment>().player)
        pay()
        assertEquals(alice.id, decision<Decision.ManaPayment>().player)
        assertEquals("{1}{G}", decision<Decision.ManaPayment>().cost.toString())
        pay()
        playOut()
        expect {
            alice.battlefield has troll
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
        assertEquals(5, state.battlefield.count { state.objOrThrow(it).tapped })
    }

    // CR 118.3, 601.2h: when nobody could help enough, nothing is asked and the spell isn't cast
    @Test
    fun assistIsNotAskedWhenNobodyCanHelpEnough() = scenario(players = 3) {
        glimpses(lands = 1)
        assertEquals(null, pending)
        expect {
            alice.exile has troll
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }
}
