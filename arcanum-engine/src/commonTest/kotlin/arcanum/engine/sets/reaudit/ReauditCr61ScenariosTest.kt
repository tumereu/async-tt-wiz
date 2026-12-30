package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.action.Knowledge
import arcanum.engine.cards.Cards
import arcanum.parser.OracleCard
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.state.protector
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 61 (from an independent review), played: the hosts of Auras put onto the battlefield (CR 303.4f, 101.4), base power (CR 208.4b), a
 * token Siege (CR 310.12b, 111.8), a battle that is only a planeswalker now (CR 310.9, 506.4), who may go on looking at a card exiled face down (CR 406.3),
 * additional phases (CR 500.8, 500.10a) and what a permanent could produce by an ability that does something first (CR 106.7). The cards are invented, with real
 * cards' oracle wording; one whose wording the parser doesn't read is written in the model.
 */
class ReauditCr61ScenariosTest {
    private val bear = Cards.invent("Ridge Bear C61", "{1}{G}", "Creature — Bear", "", "2/2")
    private val sting = Cards.invent("Sharp Retort C61", "{R}", "Instant", "Sharp Retort C61 deals 3 damage to any target.")

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }

    // ---- 1. An Aura entering as a copy, or under another player, is judged as the Aura it will be (CR 303.4f, 614.12, 702.16c)

    private val shroud = Cards.invent("Mimic Shroud C61", "{2}{U}", "Enchantment", "You may have this enchantment enter as a copy of any enchantment on the battlefield.")
    private val blessing = Cards.invent("Pale Blessing C61", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val warded = Cards.invent("Warded Knight C61", "{1}{G}", "Creature — Human Knight", "Protection from white", "2/2")
    private val tideproof = Cards.invent("Tideproof Bear C61", "{1}{G}", "Creature — Bear", "Protection from blue", "2/2")

    // The copy is white, not blue as the card is
    @Test
    fun aCopiedAurasHostIsJudgedWithTheCopysColors() = scenario {
        bob.battlefield(bear, blessing)
        attach(blessing, bear)
        alice.battlefield(warded, tideproof)
        alice.hand(shroud)
        alice.castsWithoutCosts(shroud)
        playOut(blessing)
        val d = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, d.player)
        assertEquals(setOf(card(tideproof), card(bear)), d.options.toSet())
        answer(Answer.Objects(listOf(card(tideproof))))
        playOut()
        expect { shroud.zone shouldBe Zone.Battlefield }
        assertEquals(target(tideproof), state.objOrThrow(card(shroud)).attachedTo)
        assertEquals(3, view()[card(tideproof)]!!.power)
    }

    private val shelter = Cards.invent("Shelter Oath C61", "{2}{W}", "Enchantment", "You have protection from each of your opponents.")
    private val mark = Cards.invent("Hexing Mark C61", "{B}", "Enchantment — Aura Curse", "Enchant player\nAt the beginning of enchanted player's upkeep, that player loses 1 life.")
    private val whisper = Cards.invent("Grave Whisper C61", "{2}{B}", "Sorcery", "Put target enchantment card from an opponent's graveyard onto the battlefield under your control.")

    // CR 702.16c: under Alice's control the Aura is an opponent's of Bob, whose card it is
    @Test
    fun anAurasHostIsJudgedWithThePlayerItEntersUnder() = scenario(players = 3) {
        bob.battlefield(shelter)
        bob.graveyard(mark)
        alice.hand(whisper)
        alice.castsWithoutCosts(whisper, target = mark)
        playOut()
        val d = decision<Decision.ChoosePlayer>()
        assertEquals(alice.id, d.player)
        assertEquals(setOf(alice.id, carol.id), d.options.toSet())
    }

    // ---- 2. Auras entering together: each player chooses the host of theirs in turn order (CR 303.4f, 101.4)

    private val rekindling = Cards.invent("Shared Rekindling C61", "{4}{W}", "Sorcery", "Each player returns to the battlefield all enchantment cards in their graveyard that were put there from the battlefield this turn.")

    @Test
    fun hostsAreChosenInTurnOrder() = scenario(players = 3) {
        alice.battlefield(bear, tideproof)
        players.forEach { it.battlefield(blessing) }
        carol.hand(rekindling)
        turn(number = 3, active = carol)
        change(arcanum.engine.change.Changes.move(state, cards(blessing).map { it.id }, Zone.Graveyard))
        carol.castsWithoutCosts(rekindling)
        allPass()
        val asked = mutableListOf<PlayerId>()
        while (true) { val d = pending as? Decision.ChooseObjects ?: break; asked += d.player; answer(Answer.Objects(d.options.take(1))) }
        assertEquals(listOf(carol.id, alice.id, bob.id), asked)
        assertEquals(3, cards(blessing, zone = Zone.Battlefield).size)
    }

    // ---- 3. Base power while a spell is cast, and as it last existed (CR 208.4b, 608.2h)

    private val plusOne = CounterKind.PowerToughness(1, 1)
    /** "Destroy target creature with power greater than its base power." */
    private val comparing = ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Creature),
        ObjectFilter.Power(Comparison.Greater, Value.Of(NumericProperty.BasePower, Objects.Tested, Combine.Single))))
    private val cutDown = Cards.define("Cut Down to Size C61", CardDefinition(Layout.Normal, listOf(FaceDefinition("Cut Down to Size C61", ManaCost.parse("{1}{W}"),
        types = listOf(CardType.Instant), abilities = listOf(Ability.Spell(Instructions(targets = listOf(TargetSlot("creature", TargetKind.Objects(comparing), Value.Fixed(1), Value.Fixed(1))),
            steps = listOf(Step.Do(Effect.Destroy(Objects.Target("creature")))))))))))

    @Test
    fun aTargetIsJudgedByItsBasePower() = scenario {
        alice.battlefield("Plains", "Plains", bear)
        bob.battlefield(tideproof, counters = listOf(plusOne to 2))
        alice.hand(cutDown)
        alice.casts(cutDown, paying = listOf("Plains", "Plains"))
        assertEquals(listOf(target(tideproof)), decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(target(tideproof))))
        playOut()
        expect { bob.graveyard has tideproof }
    }

    /** "Whenever another creature dies, you gain life equal to its base power." */
    private val dirge = Cards.define("Measured Insight C61", CardDefinition(Layout.Normal, listOf(FaceDefinition("Measured Insight C61", ManaCost.parse("{1}{W}"),
        types = listOf(CardType.Enchantment), abilities = listOf(Ability.Triggered(Trigger.On(EventPattern.ZoneChange(ObjectFilter.Type(CardType.Creature), from = Zone.Battlefield, to = Zone.Graveyard)),
            Instructions(steps = listOf(Step.Do(Effect.GainLife(Players.You, Value.Of(NumericProperty.BasePower, Objects.EventObject(EventRole.Object), Combine.Single)))))))))))

    @Test
    fun aCreatureThatDiedIsReadByTheBasePowerItHad() = scenario {
        alice.battlefield(dirge)
        bob.battlefield(bear, counters = listOf(plusOne to 1))
        alice.hand(sting)
        alice.castsWithoutCosts(sting, target = bear)
        playOut()
        expect {
            bob.graveyard has bear
            alice.life shouldBe 22
        }
    }

    // ---- 4. Nothing is cast for a token Siege (CR 310.12b, 111.8)

    private val raid = Cards.inventFaces("Transform", OracleCard("Raid on Emberfall C61", "{2}{R}", "Battle — Siege", "", defense = "3"),
        OracleCard("Emberfall Titan C61", null, "Creature — Giant", "", "4", "4", colorIndicator = "R"))
    private val twinning = Cards.invent("Twinning Rite C61", "{3}{U}", "Sorcery", "Create a token that's a copy of target permanent.")
    private val herald = Cards.invent("Titan Herald C61", "{1}{W}", "Enchantment", "Whenever you cast a creature spell, you gain 1 life.")

    private fun Scenario.defeats(token: Boolean) {
        alice.battlefield(herald)
        alice.hand(raid.substringBefore(" //"), twinning, sting)
        alice.castsWithoutCosts(raid)
        playOut()
        if (token) {
            alice.castsWithoutCosts(twinning, target = raid)
            playOut()
            move(raid, Zone.Hand)
        }
        val siege = state.battlefield.single { view()[it]!!.characteristics!!.isType(CardType.Battle) }
        assertEquals(token, state.objOrThrow(siege).token)
        drive { r ->
            arcanum.engine.action.Actions.removeCounters(arcanum.engine.action.Act(r, arcanum.engine.action.Asker.NONE), TargetRef.Object(siege), CounterKind.Defense, 3)
            arcanum.engine.Progress.Done
        }
        if (state.stack.isNotEmpty()) resolve()
    }

    @Test
    fun aTokenSiegeIsntCast() {
        scenario {
            defeats(token = false)
            assertTrue(pending is Decision.May)
            playOut()
            expect { alice.life shouldBe 21 }
        }
        scenario {
            defeats(token = true)
            assertNull(pending)
            assertTrue(state.stack.isEmpty())
            assertTrue(state.exile.isEmpty())
            expect { alice.life shouldBe 20 }
        }
    }

    // ---- 5. A battle that is only a planeswalker now (CR 310.9b, d, g, 506.2, 506.4, 506.4e, 508.5)

    private val sage = Cards.invent("Tovan, Quiet Sage C61", "{2}{U}", "Planeswalker — Tovan", "[+1]: You gain 1 life.", loyalty = "4")
    private val fate = Cards.invent("Mirrored Fate C61", "{3}{U}", "Sorcery", "Target permanent you control becomes a copy of another target permanent you control.")
    private val oath = Cards.invent("Undying Oath C61", "{2}{W}", "Enchantment", "Planeswalkers you control aren't put into their owners' graveyards for having 0 loyalty.")
    private val reeds = Cards.inventFaces("Normal", OracleCard("Siege of Reeds C61", "{2}{G}", "Battle — Siege", "", defense = "4"))
    private val bastion = Cards.inventFaces("Normal", OracleCard("Bastion of Reeds C61", "{2}{G}", "Battle", "", defense = "4"))

    /** Alice controls [battle], protected by [protector], and what makes it a planeswalker. */
    private fun Scenario.besieged(battle: String, protector: ScenarioPlayer) {
        libraries()
        alice.battlefield(oath)
        alice.battlefield(sage, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(warded)
        bob.battlefield(bear)
        carol.battlefield(tideproof)
        alice.hand(battle, fate)
        turn(1)
        alice.castsWithoutCosts(battle)
        playOut()
        if (pending is Decision.ChoosePlayer) answer(Answer.Player(protector.id))
        playOut()
        assertEquals(protector.id, state.objOrThrow(card(battle)).protector)
    }
    private fun Scenario.becomesTheSage(battle: String) {
        alice.castsWithoutCosts(fate, targets = listOf(battle, sage))
        playOut()
        assertEquals(listOf(CardType.Planeswalker), view()[card(battle)]!!.characteristics!!.types)
    }
    private fun Scenario.attacking(player: ScenarioPlayer, attacker: String, defender: String) {
        advanceTo(TurnStep.DeclareAttackers, turn = players.indexOf(player) + 1)
        player.attacks(attacker, defender = defender)
    }

    @Test
    fun aPlaneswalkerThatWasABattleIsDefendedByItsController() = scenario(players = 3) {
        besieged(reeds, bob)
        becomesTheSage(reeds)
        attacking(bob, bear, reeds)
        assertEquals(alice.id, state.combat!!.attackers.single().defender)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(warded to bear)
        assertTrue(state.combat!!.isBlocked(card(bear)))
    }

    // CR 506.4: it stops being a battle
    @Test
    fun anAttackedBattleThatBecomesAPlaneswalkerIsRemovedFromCombat() = scenario(players = 3) {
        besieged(reeds, bob)
        attacking(carol, tideproof, reeds)
        assertFalse(state.combat!!.attackers.single().targetRemoved)
        becomesTheSage(reeds)
        assertTrue(state.combat!!.attackers.single().targetRemoved)
        // CR 802.2a
        assertEquals(bob.id, state.combat!!.attackers.single().defender)
    }

    // CR 506.4e: one that was both stays, as a planeswalker, while its protector controls it
    @Test
    fun whatWasBothStaysInCombatAsAPlaneswalkerItsProtectorControls() {
        for (both in listOf(true, false)) scenario(players = 3) {
            besieged(bastion, alice)
            if (both) change(arcanum.engine.change.Change.EffectAdded(arcanum.engine.state.EffectObject(id = arcanum.engine.state.EffectId("both"), controller = alice.id, source = null, affects = null,
                mechanics = listOf(Mechanic.SetTypes(add = listOf(CardType.Planeswalker))), locked = listOf(card(bastion)), duration = arcanum.api.Duration.Indefinitely,
                timestamp = state.nextTimestamp(), createdTurn = state.turn.number)))
            attacking(bob, bear, bastion)
            assertEquals(alice.id, state.combat!!.attackers.single().defender)
            becomesTheSage(bastion)
            assertEquals(!both, state.combat!!.attackers.single().targetRemoved)
        }
    }

    // ---- 7. Who was allowed to look at a card exiled face down goes on looking at it (CR 406.3)

    private val appraiser = Cards.invent("Alley Appraiser C61", "{1}{U}{B}", "Creature — Human Rogue", """
        {T}: Draw a card, then exile a card from your hand face down.
        You may look at cards exiled with this creature.
        {U}{B}, {T}: Return a card exiled with this creature to its owner's hand.
    """, "0/3")
    private val annexation = Cards.invent("Border Annexation C61", "{2}{U}{U}", "Enchantment — Aura", "Enchant permanent\nYou control enchanted permanent.")

    private fun Scenario.lookers() = players.filter { card(bear, zone = Zone.Exile) in Knowledge.visible(state, view(), it.id) }.map { it.id }

    @Test
    fun lookingGoesOnOnceThePermissionIsGone() = scenario(players = 3) {
        libraries()
        alice.battlefield(appraiser)
        alice.hand(bear)
        bob.hand(annexation)
        alice.activates(appraiser)
        playOut(bear)
        assertTrue(state.objOrThrow(card(bear, zone = Zone.Exile)).faceDown)
        assertEquals(listOf(alice.id), lookers())
        // under Bob's control he may look too
        bob.castsWithoutCosts(annexation, target = appraiser)
        playOut()
        assertEquals(listOf(alice.id, bob.id), lookers())
        move(appraiser, Zone.Graveyard)
        assertEquals(listOf(alice.id, bob.id), lookers())
    }

    // ---- 8–10. Additional phases (CR 500.8, 500.10, 500.10a)

    private val onslaught = Cards.invent("Sudden Onslaught C61", "{3}{R}{R}", "Instant",
        "Untap all creatures that attacked this turn. After this main phase, there is an additional combat phase followed by an additional main phase.")
    private val dawn = Cards.invent("Second Dawn C61", "{3}{U}", "Instant", "There is an additional beginning phase after this phase.")
    private val pursuit = Cards.invent("Late Pursuit C61", "{2}{R}", "Instant", "After this phase, there is an additional combat phase.")
    private val surge = Cards.invent("Brief Growth C61", "{G}", "Instant", "Target creature gets +3/+3 until end of turn.")

    /** The steps players get priority in from now until the next turn, each time one begins; [at] does something in each. */
    private fun Scenario.restOfTurn(at: (TurnStep) -> Unit = {}): List<TurnStep> = buildList {
        val turn = state.turn.number
        var guard = 60
        var last: Any? = state.turn.step to state.turn.extraPhases
        while (guard-- > 0) {
            if (state.priority.holder == null) declareNone() else allPass()
            if (state.turn.number != turn) return@buildList
            val now = state.turn.step to state.turn.extraPhases
            if (now != last) { add(state.turn.step); at(state.turn.step) }
            last = now
        }
    }

    // CR 500.8: with no main phase under way there is no phase to add them after
    @Test
    fun nothingComesAfterThisMainPhaseOutsideOne() {
        for (step in listOf(TurnStep.Upkeep, TurnStep.BeginningOfCombat)) scenario(players = 3) {
            libraries()
            alice.battlefield(bear)
            alice.hand(onslaught)
            turn(1, step = step)
            alice.castsWithoutCosts(onslaught)
            resolve()
            assertTrue(state.turn.extraPhases.isEmpty())
        }
        scenario(players = 3) {
            libraries()
            alice.hand(onslaught)
            alice.castsWithoutCosts(onslaught)
            resolve()
            assertEquals(listOf(TurnStep.BeginningOfCombat, TurnStep.PostcombatMain), state.turn.extraPhases)
        }
    }

    // CR 500.8: after the ending phase, before the next turn
    @Test
    fun aBeginningPhaseAfterTheEndingPhase() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear, tapped = true)
        alice.hand(dawn)
        turn(2, step = TurnStep.End)
        alice.castsWithoutCosts(dawn)
        resolve()
        allPass()
        assertEquals(TurnStep.Upkeep, state.turn.step)
        assertEquals(2, state.turn.number)
        assertFalse(state.objOrThrow(card(bear)).tapped)
        allPass()
        assertEquals(TurnStep.Draw, state.turn.step)
        expect { alice.hand.size shouldBe 1 }
        allPass()
        assertEquals(3, state.turn.number)
        assertEquals(bob.id, state.turn.active)
        assertEquals(TurnStep.Upkeep, state.turn.step)
    }

    // CR 500.8, 611.2a: and what lasts until the end of the turn made in it ends with the turn
    @Test
    fun aCombatPhaseAfterTheEndingPhase() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear)
        alice.hand(pursuit, surge)
        turn(2, step = TurnStep.End)
        alice.castsWithoutCosts(pursuit)
        resolve()
        allPass()
        assertEquals(TurnStep.BeginningOfCombat, state.turn.step)
        assertEquals(2, state.turn.number)
        alice.castsWithoutCosts(surge, target = bear)
        resolve()
        assertEquals(5, view()[card(bear)]!!.power)
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        alice.attacks(bear, defender = null)
        advanceTo(TurnStep.EndOfCombat, turn = 2)
        assertEquals(15, state.player(bob.id).life)
        allPass()
        assertEquals(3, state.turn.number)
        assertEquals(bob.id, state.turn.active)
        assertEquals(2, view()[card(bear)]!!.power)
    }

    private val hourwarden = Cards.invent("Hourwarden C61", "{3}{B}", "Creature — Human Wizard", "Whenever this creature deals damage to a player, you get that many additional upkeep steps after this phase.", "3/3")
    private val strike = Cards.invent("Borrowed Strike C61", "{1}{R}", "Instant", "Target creature you control deals damage equal to its power to any target.")

    // CR 500.10a: "you get" them only in your own turn
    @Test
    fun youGetNoUpkeepsInAnotherPlayersTurn() {
        for (own in listOf(true, false)) scenario(players = 3) {
            libraries()
            alice.battlefield(hourwarden)
            alice.hand(strike)
            turn(number = if (own) 4 else 5, active = if (own) alice else bob)
            alice.castsWithoutCosts(strike, targets = listOf(hourwarden, carol.id.value))
            playOut()
            assertEquals(17, state.player(carol.id).life)
            assertEquals(if (own) List(3) { TurnStep.Upkeep } else emptyList(), state.turn.extraPhases)
        }
    }

    // ---- Extra a. What an ability that does something before it adds mana could produce (CR 106.7, 608.2c)

    private val grove = Cards.invent("Waking Grove C61", null, "Land",
        "{T}: Put a charge counter on this land. Add X mana of any one color, where X is the number of charge counters on this land.")
    private val mere = Cards.invent("Mirror Mere C61", null, "Land", "{T}: Add one mana of any type that a land you control could produce.")

    @Test
    fun whatAnAbilityDoesFirstCountsForWhatItCouldProduce() = scenario(players = 3) {
        alice.battlefield(grove, mere)
        alice.activates(mere)
        val d = decision<Decision.ChooseColor>()
        assertEquals(setOf(Color.White, Color.Blue, Color.Black, Color.Red, Color.Green), d.among.toSet())
        answer(Answer.ColorChoice(Color.Red))
        assertEquals(listOf<Color?>(Color.Red), alice.pool.map { it.color })
        // nothing was done to the land that was only read
        assertEquals(0, state.objOrThrow(card(grove)).counters(CounterKind.Named("charge")))
    }
}
