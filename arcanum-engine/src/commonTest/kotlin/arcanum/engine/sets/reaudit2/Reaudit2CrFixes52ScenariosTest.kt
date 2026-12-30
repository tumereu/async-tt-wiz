package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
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
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.state.protector
import arcanum.parser.OracleCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 52, played: an assisting player who leaves (CR 800.4f), a card with two harmonize abilities (702.180a),
 * what looks back at attacks, blocks and damage (608.2i, 508.6), who puts a Saga's lore counters (122.6a), a borrowed enlist trigger (607.5), opponents who
 * lose the game together (608.2f, 104.5), choices of state-based actions in turn order (101.4) and discovering a negative X (107.1b). The cards are
 * invented, with real cards' wordings.
 */
class Reaudit2CrFixes52ScenariosTest {
    private val cub = Cards.invent("Hollow Cub C52", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Gully Ogre C52", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val seize = Cards.invent("Lasting Betrayal C52", "{2}{R}", "Sorcery", "Gain control of target creature.")
    private val tadpole = Cards.invent("Sudden Tadpole C52", "{U}", "Instant",
        "Until end of turn, target creature loses all abilities and becomes a blue Frog with base power and toughness 1/1.")
    private val slay = Cards.invent("Blunt Slaying C52", "{1}{B}", "Instant", "Destroy target creature.")

    private fun Scenario.libraries(count: Int = 10) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.concedes(player: ScenarioPlayer) = perform(Input.Concede(player.id))
    private fun Scenario.lost(player: ScenarioPlayer) = state.player(player.id).lost

    // ---- 1. The player chosen to assist leaves while a spell is cast during a resolution

    private val vision = Cards.invent("Stray Vision C52", "{1}{R}", "Sorcery",
        "Exile the top card of your library. You may cast that card. If you don't, Stray Vision C52 deals 2 damage to each opponent.")
    private val troll = Cards.invent("Causeway Troll C52", "{4}{G}", "Creature — Troll", "Assist (Another player can pay up to {4} of this spell's cost.)", "4/4")

    /** Alice, with [lands], casts the Troll as the Vision resolves and chooses Bob to assist, who is asked how much he pays. */
    private fun Scenario.asksBob(lands: Int) {
        alice.library(troll, "Island")
        alice.battlefield(*Array(lands) { "Forest" })
        alice.hand(vision)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        carol.battlefield("Mountain", "Mountain", "Mountain")
        alice.castsWithoutCosts(vision)
        resolve()
        answer(Answer.YesNo(true))
        answer(Answer.Option("bob"))
        assertEquals(bob.id, decision<Decision.ChooseNumber>().player)
    }

    // CR 800.4f, 702.132a: Bob's part isn't paid; the caster pays the whole cost, and nobody else is asked
    @Test
    fun theCasterPaysAllWhenTheAssistingPlayerLeaves() = scenario(players = 3) {
        asksBob(lands = 5)
        concedes(bob)
        val paying = decision<Decision.ManaPayment>()
        assertEquals(alice.id, paying.player)
        assertEquals("{4}{G}", paying.cost.toString())
        playOut()
        expect {
            alice.battlefield has troll
            carol.life shouldBe 20
        }
    }

    @Test
    fun theCasterPaysAllWhenTheAssistingPlayerLeavesAskedToPay() = scenario(players = 3) {
        asksBob(lands = 5)
        answer(Answer.Number(3))
        assertEquals(bob.id, decision<Decision.ManaPayment>().player)
        concedes(bob)
        val paying = decision<Decision.ManaPayment>()
        assertEquals(alice.id, paying.player)
        assertEquals("{4}{G}", paying.cost.toString())
        playOut()
        expect { alice.battlefield has troll }
    }

    // CR 118.3, 601.2h: Alice can't pay it all, so the spell isn't cast; the Vision goes on
    @Test
    fun theSpellIsntCastWhenTheCasterCantPayAlone() = scenario(players = 3) {
        asksBob(lands = 2)
        concedes(bob)
        playOut()
        expect {
            alice.exile has troll
            carol.life shouldBe 18
        }
    }

    // ---- 2. Two harmonize abilities, one creature tapped for one of them

    private val murmur = Cards.invent("Murmur of Embers C52", "{5}{R}", "Sorcery", "Murmur of Embers C52 deals 5 damage to any target.\nHarmonize {7}{R}")
    private val tutor = Cards.invent("Hymn Tutor C52", "{2}{U}", "Creature — Human Bard",
        "When this creature enters, target instant or sorcery card in your graveyard gains harmonize until end of turn. Its harmonize cost is equal to its mana cost.", "1/1")

    /** The mana paid for the Murmur with a 2/2 tapped, by its [index]th way to be cast, with [lands]. */
    private fun harmonizedFor(lands: Int, index: Int): Int {
        var paid = 0
        scenario {
            libraries()
            alice.battlefield(*Array(lands) { "Mountain" })
            alice.battlefield(cub)
            alice.graveyard(murmur)
            alice.hand(tutor)
            alice.castsWithoutCosts(tutor)
            playOut(murmur)
            val ways = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { it.card == card(murmur) }.map { it.way }.distinct()
            alice.casts(murmur, target = "bob", way = ways[index], choosing = listOf(cub))
            playOut()
            expect { bob.life shouldBe 15 }
            paid = state.battlefield.count { state.objOrThrow(it).tapped } - 1
        }
        return paid
    }

    // CR 702.180a, 607.5: {5}{R} or {7}{R}, less 2 once
    @Test
    fun theTappedCreatureReducesTheCostOnceWithTwoHarmonizes() {
        assertEquals(4, harmonizedFor(lands = 4, index = 0))
        assertEquals(setOf(4, 6), setOf(harmonizedFor(lands = 8, index = 0), harmonizedFor(lands = 8, index = 1)))
    }

    // ---- 3. "You attacked this turn" is about the attack as it was declared

    private val reaver = Cards.invent("Moor Reaver C52", "{2}{R}", "Creature — Ogre Warrior", "", "3/3")
    private val looter = Cards.invent("Harbor Looter C52", "{1}{U}", "Creature — Human Pirate", "When this creature enters, if you attacked this turn, draw two cards.", "2/1")
    private val herald = Cards.invent("War Herald C52", "{1}{R}", "Creature — Human", "When this creature enters, if you attacked with a Warrior this turn, draw a card.", "2/1")
    private val drafted = Cards.invent("Drafted Service C52", "{R}", "Enchantment — Aura",
        "Enchant creature\nEnchanted creature gets +2/+2, has first strike, and is a Warrior in addition to its other types.")

    /** Alice attacked Bob with [attacker], on which he then cast [reply], and she (or he, [byBob]) cast [spell]: how many cards it drew its caster. */
    private fun drawn(attacker: String, spell: String, reply: String? = null, byBob: Boolean = false): Int {
        var drawn = 0
        scenario(players = 3) {
            libraries()
            alice.battlefield(attacker)
            val player = if (byBob) bob else alice
            player.hand(spell)
            if (reply != null) bob.hand(reply)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(attacker, defender = "bob")
            advanceTo(TurnStep.PostcombatMain)
            if (reply != null) bob.castsWithoutCosts(reply, target = attacker)
            playOut()
            val before = state.zone(Zone.Hand, player.id).size - 1
            player.castsWithoutCosts(spell)
            playOut()
            drawn = state.zone(Zone.Hand, player.id).size - before
        }
        return drawn
    }

    // CR 508.6, 608.2i
    @Test
    fun aPlayerAttackedThoughTheAttackerIsAnothersNow() {
        assertEquals(2, drawn(reaver, looter, reply = seize))
        assertEquals(0, drawn(reaver, looter, reply = seize, byBob = true), "Bob declared no attackers")
        assertEquals(1, drawn(reaver, herald, reply = seize))
    }

    @Test
    fun theAttackerCountsAsWhatItWas() {
        assertEquals(1, drawn(reaver, herald))
        assertEquals(1, drawn(reaver, herald, reply = tadpole))
        assertEquals(0, drawn(ogre, herald, reply = drafted))
    }

    private val goblin = Cards.invent("Ditch Goblin C52", "{R}", "Creature — Goblin", "", "0/4")
    private val grudge = Cards.invent("Old Grudge C52", "{B}", "Instant", "Destroy target creature that blocked or was blocked by a Goblin this turn.")

    // CR 608.2i, 608.2b: the Ogre was blocked by a Goblin, whatever that is now
    @Test
    fun aBlockerCountsAsWhatItWas() = scenario {
        alice.battlefield(ogre)
        bob.battlefield(goblin)
        bob.hand(tadpole, grudge)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(goblin to ogre)
        bob.castsWithoutCosts(tadpole, target = goblin)
        playOut()
        bob.castsWithoutCosts(grudge, target = ogre)
        playOut()
        expect { alice.graveyard has ogre }
    }

    // ---- 4. Excess damage dealt to what an opponent controlled then

    private val sentinel = Cards.invent("Stone Sentinel C52", "{2}", "Artifact Creature — Golem", "Indestructible", "2/2")
    private val lance = Cards.invent("Flame Lance C52", "{R}", "Instant", "Flame Lance C52 deals 5 damage to target creature.")
    private val tally = Cards.invent("Ember Tally C52", "{1}{R}", "Sorcery",
        "Draw a card. If a creature or planeswalker an opponent controlled was dealt excess damage this turn, draw two cards instead.")

    /** The cards Alice's Tally draws after the Sentinel, [bobs] or hers, was dealt excess damage, and then taken by the other player when [taken]. */
    private fun tallied(bobs: Boolean, taken: Boolean): Int {
        var drawn = 0
        scenario(players = 3) {
            libraries()
            (if (bobs) bob else alice).battlefield(sentinel)
            alice.hand(lance, tally)
            val taker = if (bobs) alice else bob
            if (taken) taker.hand(seize)
            alice.castsWithoutCosts(lance, target = sentinel)
            playOut()
            if (taken) taker.castsWithoutCosts(seize, target = sentinel)
            playOut()
            val before = state.zone(Zone.Hand, alice.id).size - 1
            alice.castsWithoutCosts(tally)
            playOut()
            drawn = state.zone(Zone.Hand, alice.id).size - before
        }
        return drawn
    }

    // CR 608.2i, 120.4a
    @Test
    fun excessDamageCountsByWhoControlledTheCreatureThen() {
        assertEquals(2, tallied(bobs = true, taken = false))
        assertEquals(2, tallied(bobs = true, taken = true))
        assertEquals(1, tallied(bobs = false, taken = false))
        assertEquals(1, tallied(bobs = false, taken = true))
    }

    // ---- 5. "For the first time each turn" counts the turn's earlier damage by what dealt it then

    private val drums = Cards.invent("Warren Drums C52", "{2}{R}", "Enchantment",
        "Whenever one or more Goblins you control deal combat damage to a player for the first time each turn, draw a card.")
    private val quick = Cards.invent("Quick Goblin C52", "{1}{R}", "Creature — Goblin", "First strike", "1/1")
    private val slow = Cards.invent("Plodding Goblin C52", "{1}{R}", "Creature — Goblin", "", "2/2")

    /** The cards Alice draws when Bob casts [spell] on the first striker between the two damage steps. */
    private fun drummed(spell: String?): Int {
        var drawn = 0
        scenario(players = 3) {
            libraries()
            alice.battlefield(drums, quick, slow)
            if (spell != null) bob.hand(spell)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(quick, slow, defender = "bob")
            var guard = 20
            while (state.player(bob.id).life == 20 && guard-- > 0) passPriority()
            assertEquals(19, state.player(bob.id).life)
            playOut()
            if (spell != null) bob.castsWithoutCosts(spell, target = quick)
            playOut()
            advanceTo(TurnStep.PostcombatMain)
            playOut()
            assertEquals(17, state.player(bob.id).life)
            drawn = state.zone(Zone.Hand, alice.id).size
        }
        return drawn
    }

    // CR 603.2, 608.2i
    @Test
    fun theFirstDamageOfTheTurnStaysTheFirst() {
        assertEquals(1, drummed(null))
        assertEquals(1, drummed(tadpole), "a Goblin dealt damage, a Frog now")
        assertEquals(1, drummed(seize), "Alice's Goblin, Bob's now")
        assertEquals(1, drummed(slay), "a Goblin that is gone")
    }

    // ---- 6. A Saga's lore counters are put by its controller

    private val archive = Cards.invent("Twofold Archive C52", "{4}{G}", "Creature — Archon",
        "If you would put one or more counters on a permanent or player, put twice that many of each of those kinds of counters on that permanent or player instead.", "6/6")
    private val blink = Cards.invent("Brief Absence C52", "{1}{W}", "Instant", "Exile target permanent, then return that card to the battlefield under its owner's control.")
    private val saga = Cards.invent("The Slow Tale C52", "{2}{W}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after IV.)
        I, II, III, IV — You gain 1 life.
    """.trimIndent())

    private fun Scenario.returnsTheSaga(archives: ScenarioPlayer) {
        libraries()
        archives.battlefield(archive)
        alice.battlefield(saga)
        bob.hand(blink)
        bob.castsWithoutCosts(blink, target = saga)
        playOut()
    }

    // CR 122.6a, 715.3a, b: Bob's spell returns it, Alice controls it and puts its lore counter
    @Test
    fun theSagasControllerPutsItsLoreCounter() = scenario(players = 3) {
        returnsTheSaga(alice)
        expect {
            saga.counters(CounterKind.Lore) shouldBe 2
            alice.life shouldBe 22
        }
    }

    @Test
    fun theEffectsControllerDoesntPutTheLoreCounter() = scenario(players = 3) {
        returnsTheSaga(bob)
        expect {
            saga.counters(CounterKind.Lore) shouldBe 1
            alice.life shouldBe 21
        }
    }

    // ---- 7. An enlist trigger gained without the ability it is linked to

    private val rider = Cards.invent("Vanguard Rider C52", "{1}{W}", "Creature — Human Knight",
        "Enlist (As this creature attacks, you may tap a nonattacking creature you control without summoning sickness. When you do, add its power to this creature's until end of turn.)", "2/2")
    private val horn = Cards.invent("Muster Horn C52", "{2}", "Artifact", "Creatures you control have enlist.")
    private val mask = Cards.invent("Sorrel, the Many Masks C52", "{4}{B}{B}", "Legendary Creature — Shapeshifter Spirit", """
        When Sorrel enters, exile up to one other target creature.
        Pay 1 life: Choose a creature card exiled with Sorrel.
        Sorrel has all activated and triggered abilities of the last chosen card.
    """.trimIndent(), "6/6")

    // CR 702.154d, 607.2h, 607.5: only the Horn's enlist triggers
    @Test
    fun aBorrowedEnlistTriggerIsLinkedToNoCost() = scenario {
        libraries()
        alice.battlefield(horn, ogre)
        bob.battlefield(rider)
        alice.hand(mask)
        alice.castsWithoutCosts(mask)
        playOut(rider)
        expect { rider.zone shouldBe Zone.Exile }
        alice.activates(mask)
        playOut(rider)
        advanceTo(TurnStep.PrecombatMain, turn = state.turn.number + 2)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(mask), TargetRef.Player(bob.id), listOf(card(ogre))))))
        playOut()
        assertEquals(9, view()[card(mask)]!!.characteristics!!.power)
    }

    // ---- 8. "Each opponent who doesn't control … loses the game" finds them all before any has lost

    private val verdict = Cards.invent("Wyrm Verdict C52", "{6}{B}", "Sorcery", "Each opponent who doesn't control a legendary creature or planeswalker loses the game.")
    private val queen = Cards.invent("Queen Ysolde C52", "{1}{W}", "Legendary Creature — Human Noble", "", "2/2")
    private val marshal = Cards.invent("Marshal Odrun C52", "{1}{R}", "Legendary Creature — Human Soldier", "", "2/2")

    // CR 608.2f, 608.2h, 104.5: Carol controls Bob's Queen as the players who lose are determined
    @Test
    fun whoLosesIsKnownBeforeAnyLeaves() = scenario(players = 4) {
        bob.battlefield(queen)
        dave.battlefield(marshal)
        carol.hand(seize)
        alice.hand(verdict)
        carol.castsWithoutCosts(seize, target = queen)
        playOut()
        alice.castsWithoutCosts(verdict)
        playOut()
        assertEquals(listOf(false, true, false, false), players.map { lost(it) })
        assertTrue(state.battlefield.none { it == card(queen) }, "she left with Bob, her owner (CR 800.4a)")
    }

    @Test
    fun severalOpponentsLoseTogether() = scenario(players = 4) {
        dave.battlefield(marshal)
        alice.hand(verdict)
        alice.castsWithoutCosts(verdict)
        playOut()
        assertEquals(listOf(false, true, true, false), players.map { lost(it) })
    }

    // ---- 9. The choices of one check of state-based actions are made in turn order

    private val farhold = Cards.inventFaces("Normal", OracleCard("Siege of Farhold C52", "{2}{R}", "Battle — Siege", "", defense = "4"))
    private val lowmere = Cards.inventFaces("Normal", OracleCard("Siege of Lowmere C52", "{2}{G}", "Battle — Siege", "", defense = "4"))
    private val gallery = Cards.invent("Hall of Likenesses C52", "{3}", "Artifact", "The \"legend rule\" doesn't apply to permanents you control.")
    private val borrow = Cards.invent("Borrowed Hall C52", "{2}{U}", "Sorcery", "Gain control of target artifact.")

    private fun Scenario.besieges(player: ScenarioPlayer, siege: String) {
        player.castsWithoutCosts(siege)
        playOut()
        if (pending is Decision.ChoosePlayer) answer(Answer.Player(carol.id))
        playOut()
        assertEquals(carol.id, state.objOrThrow(card(siege)).protector)
    }

    /** Who is asked, in order, each answering with the first option. */
    private fun Scenario.asked(): List<PlayerId> = buildList {
        while (true) when (val d = pending) {
            is Decision.ChoosePlayer -> { add(d.player); answer(Answer.Player(d.options.first())) }
            is Decision.LegendRule -> { add(d.player); answer(Answer.Keep(d.among.first())) }
            else -> return@buildList
        }
    }

    // CR 101.4, 101.4b, 704.3: Alice, the active player, chooses first, though Bob's Siege is older
    @Test
    fun newProtectorsAreChosenInTurnOrder() = scenario(players = 4) {
        bob.hand(farhold)
        alice.hand(lowmere)
        besieges(bob, farhold)
        besieges(alice, lowmere)
        concedes(carol)
        assertEquals(listOf(alice.id, bob.id), asked())
    }

    // The legend rule's choice and a protector's belong to the same event: with Carol goes her Hall, which Alice had taken, and her protecting Bob's Siege
    @Test
    fun protectorsAndLegendsAreChosenInOneTurnOrder() = scenario(players = 4) {
        carol.battlefield(gallery)
        alice.hand(borrow, marshal, marshal)
        bob.hand(farhold)
        alice.castsWithoutCosts(borrow, target = gallery)
        playOut()
        repeat(2) { alice.castsWithoutCosts(marshal); playOut() }
        besieges(bob, farhold)
        concedes(carol)
        assertEquals(listOf(alice.id, bob.id), asked())
    }

    // ---- 10. "Discover X" with a negative X

    private val egg = Cards.invent("Dappled Saurian Egg C52", "{1}{G}", "Creature — Dinosaur Egg", "When this creature dies, you may discover X, where X is its toughness.", "0/3")
    private val wither = Cards.invent("Deep Withering C52", "{1}{B}", "Instant", "Target creature gets -4/-4 until end of turn.")
    private val trinket = Cards.invent("Bronze Trinket C52", "{0}", "Artifact", "")

    // CR 107.1b, 701.57a: discover 0
    @Test
    fun aNegativeDiscoverIsDiscoverZero() = scenario {
        alice.battlefield(egg)
        alice.library("Island", "Island", trinket, "Swamp", "Swamp")
        alice.hand(wither)
        alice.castsWithoutCosts(wither, target = egg)
        playOut()
        expect { alice.battlefield has trinket }
        assertFalse(state.zone(Zone.Library, alice.id).size != 4)
        assertEquals(listOf("Swamp", "Swamp"), state.zone(Zone.Library, alice.id).take(2).map { nameOf(state.objOrThrow(it)) })
    }
}
