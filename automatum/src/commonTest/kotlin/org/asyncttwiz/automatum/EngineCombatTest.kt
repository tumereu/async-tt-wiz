@file:OptIn(arcanum.engine.state.ArcanumTestSetup::class)

package org.asyncttwiz.automatum

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.CounterEntry
import arcanum.engine.state.GameState
import arcanum.engine.state.PlayerId
import arcanum.engine.state.setup
import arcanum.parser.OracleCard
import org.asyncttwiz.protocol.CombatStackRules
import org.asyncttwiz.protocol.EngineRecordKind
import org.asyncttwiz.protocol.MtgRef
import org.asyncttwiz.protocol.PlayAction
import org.asyncttwiz.protocol.MtgAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Combat through the engine on a game's own engine state ([CombatFlow], [EngineProjection]'s lanes). */
class EngineCombatTest {
    init {
        Cards.invent("Ironhide Brute", "{3}{G}", "Creature — Beast", "Trample", "5/5")
        Cards.invent("Stout Bear", "{1}{G}", "Creature — Bear", "", "2/2")
        Cards.invent("Hill Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    }
    private val table = EngineTable().apply { turn = 3; step = TurnStep.DeclareAttackers; priority = null }
    private val alice get() = table.alice
    private val bob get() = table.bob

    private fun run(state: GameState, board: org.asyncttwiz.protocol.BoardState = table.board(state)) =
        EngineRun.of(state, board, "game", table::seed)

    /** Every player passes in turn until [done] holds of the state. */
    private fun passUntil(start: GameState, done: (GameState) -> Boolean): GameState {
        var state = start
        repeat(40) {
            if (done(state)) return state
            val holder = assertNotNull(state.priority.holder, "nobody holds priority at ${state.turn.step}")
            state = run(state).also { it.perform(Input.PassPriority(holder)) }.working
        }
        error("never reached")
    }

    private fun declaredAttackers(attacks: List<LaneAttack>, state: GameState = table.state()): GameState =
        run(state).also { CombatFlow.declareAttackers(it, attacks) }.working

    private fun toBlockers(state: GameState) = passUntil(state) { it.turn.step == TurnStep.DeclareBlockers && it.priority.holder == null }

    /** [card]'s engine definition can block an additional creature (CR 509.1a). */
    private fun blocksTwo(state: GameState, card: String) {
        val obj = table.obj(card)
        val o = state.objects.getValue(obj)
        val face = o.definition!!.faces.single()
        state.setup.objects[obj] = o.copy(definition = o.definition!!.copy(faces = listOf(face.copy(abilities = face.abilities +
            Ability.Static(listOf(Mechanic.CanBlockAdditional(1)), Affected.Objects(Objects.Self))))))
    }

    // CMB-029 (I-D29): in the declare blockers step the combat shows what damage would do if nobody does anything more,
    // with the blocks being arranged: an unblocked attacker's damage to the player, a blocked one dying
    @Test fun theDamagePreviewFollowsTheBlocksBeingArranged() {
        val (bear) = table.put(alice, Zone.Battlefield, "Stout Bear")
        val (ogre) = table.put(bob, Zone.Battlefield, "Hill Ogre")
        val blockers = toBlockers(declaredAttackers(listOf(LaneAttack(bear))))
        val shown = run(blockers)
        val unblocked = assertNotNull(CombatFlow.preview(shown, emptyList()))
        assertEquals(mapOf(bob to -2), unblocked.life)
        val blocked = assertNotNull(CombatFlow.preview(shown, listOf(LaneBlock(ogre, bear))))
        assertEquals(listOf(bear), blocked.dies, "the Ogre (3/3) kills the Bear (2/2)")
        assertTrue(blocked.life.isEmpty())
    }

    /** [card]'s engine definition has: "Creatures your opponents control block each combat if able, and you choose how those creatures block." */
    private fun commandsBlocks(state: GameState, card: String) {
        val obj = table.obj(card)
        val o = state.objects.getValue(obj)
        val face = o.definition!!.faces.single()
        val opponents = arcanum.api.Players.Each(arcanum.api.PlayerFilter.Opponent)
        val theirs = arcanum.api.ObjectFilter.And(listOf(arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Creature), arcanum.api.ObjectFilter.ControlledBy(arcanum.api.PlayerFilter.Opponent)))
        state.setup.objects[obj] = o.copy(definition = o.definition!!.copy(faces = listOf(face.copy(abilities = face.abilities +
            Ability.Static(listOf(Mechanic.MustBlock(arcanum.api.ObjectFilter.Any)), Affected.Objects(Objects.Each(theirs))) +
            Ability.Static(listOf(Mechanic.YouChooseTheirBlocks), Affected.Players(opponents))))))
    }

    // CMB-108 (CR 509.1a, c): the attacker chooses the defender's blocks: the declaration is hers, over his creatures, each of which has to block; it is made
    // as his, and then the game is as after blocks of his own
    @Test fun theAttackerChoosesTheDefendersBlocks() {
        val (brute, bear) = table.put(alice, Zone.Battlefield, "Ironhide Brute", "Stout Bear")
        val (ogre, second) = table.put(bob, Zone.Battlefield, "Hill Ogre", "Stout Bear")
        val start = table.state().also { commandsBlocks(it, brute) }
        val blocking = toBlockers(declaredAttackers(listOf(LaneAttack(brute), LaneAttack(bear)), start))
        val choices = CombatFlow.choices(run(blocking))
        assertEquals(listOf(alice, bob, bob), listOf(choices.declaring, choices.creaturesOf, choices.side))
        assertEquals(setOf(ogre, second), choices.blocks.keys)
        assertEquals(setOf(ogre, second), choices.must)
        assertEquals(alice, SharedFlow.of(blocking, table.board(blocking), "game", table::seed).declaring)
        assertNotNull(CombatFlow.blockRefusal(run(blocking), listOf(LaneBlock(ogre, bear))), "his Bear can block too")
        val declared = run(blocking).also { CombatFlow.declareBlockers(it, listOf(LaneBlock(ogre, bear), LaneBlock(second, bear))) }.working
        assertEquals(listOf(PlayerId(bob), PlayerId(bob)), declared.combat!!.blockers.map { it.player })
        assertEquals(CombatChoices.NONE, CombatFlow.choices(run(declared)))
    }

    // CMB-031 (CR 509.1a): a blocker blocking two attackers is one copy in the pair of the first attacker it blocks, also
    // blocking the other's pair; STK-034 (I-D33): the defender's division of that blocker's damage given early is applied
    // when its decision opens
    @Test fun aBlockerOfTwoAttackersAndItsEarlyDivision() {
        val (brute, bear) = table.put(alice, Zone.Battlefield, "Ironhide Brute", "Stout Bear")
        val (ogre, second) = table.put(bob, Zone.Battlefield, "Hill Ogre", "Hill Ogre")
        val attacked = table.state().also { blocksTwo(it, ogre) }
        val blocking = toBlockers(declaredAttackers(listOf(LaneAttack(brute), LaneAttack(bear)), attacked))
        val declared = run(blocking).also {
            CombatFlow.declareBlockers(it, listOf(LaneBlock(ogre, brute), LaneBlock(ogre, bear), LaneBlock(second, brute)))
        }.working
        val area = assertNotNull(table.board(declared).combat)
        val ogreCopy = area.pairs.flatMap { it.blockers }.single { it.sourceId == ogre }
        assertEquals(EngineProjection.pairId(brute), area.pairs.single { p -> p.blockers.any { it.sourceId == ogre } }.id)
        assertEquals(listOf(EngineProjection.pairId(bear)), ogreCopy.alsoBlocks)
        assertEquals(setOf(LaneBlock(ogre, brute), LaneBlock(ogre, bear), LaneBlock(second, brute)),
            CombatFlow.lanes(area).second.toSet())
        // To the damage: Alice divides the Brute's damage first
        val damage = passUntil(declared) { it.pending != null }
        val open = assertNotNull(CombatFlow.division(run(damage)))
        assertEquals(alice to brute, open.player to open.source)
        // Bob's division of the Ogre's 3 damage, given early: all to the Bear
        val early = PreAnswer.Division(bob, MtgRef.Card(ogre, 0), listOf(PreShare(MtgRef.Card(bear, 0), 3), PreShare(MtgRef.Card(brute, 0), 0)))
        val record = assertNotNull((PreAnswers.set(table.board(damage), early) as PlayAction.Mtg).action as? MtgAction.SetRecord).after!!
        assertEquals(EngineRecordKind.PreAnswer, record.kind)
        val board = table.board(damage).let { it.copy(engineRecords = it.engineRecords + record) }
        val divided = run(damage, board).also { CombatFlow.divide(it) }
        assertNull(CombatFlow.division(divided), "Bob's decision was answered with his early division")
        assertTrue(divided.working.objects.keys.none { it is arcanum.engine.state.ObjectId.Card && it.card.value == bear &&
            divided.working.objects[it]?.zone == Zone.Battlefield }, "the Bear took the Ogre's 3 damage")
    }

    // STK-033, CMB-092 (CR 702.19c): trample over planeswalkers past a blocker: the planeswalker gets damage only once the blocker has lethal damage, its
    // controller only once the planeswalker has its loyalty too; "In order" keeps to that wherever the planeswalker is in the order
    @Test fun aPlaneswalkerIsTrampledOverAfterTheBlocker() {
        Cards.invent("Lone Keeper", "{4}{W}", "Planeswalker — Keeper", "[+1]: You gain 1 life.", loyalty = "2")
        Cards.invent("Horned Charger", "{4}{G}", "Creature — Beast",
            "Trample over planeswalkers (This creature can deal excess combat damage to the controller of the planeswalker it's attacking.)", "6/6")
        val (charger) = table.put(alice, Zone.Battlefield, "Horned Charger")
        val (ogre, keeper) = table.put(bob, Zone.Battlefield, "Hill Ogre", "Lone Keeper")
        table.update(keeper) { it.copy(counters = listOf(CounterEntry(CounterKind.Loyalty, 2, 1))) }
        val blocking = toBlockers(declaredAttackers(listOf(LaneAttack(charger, keeper))))
        val declared = run(blocking).also { CombatFlow.declareBlockers(it, listOf(LaneBlock(ogre, charger))) }.working
        val open = assertNotNull(CombatFlow.division(run(passUntil(declared) { it.pending != null })))
        val blocker = MtgRef.Card(ogre, 0)
        val walker = assertIs<MtgRef.Card>(open.walker)
        val player = MtgRef.Player(bob)
        assertEquals(keeper, walker.cardId)
        assertEquals(mapOf<MtgRef, Int>(blocker to 3, walker to 2), open.lethal)
        assertEquals("Every blocker needs lethal damage before the planeswalker gets any.", Divisions.refusal(open, mapOf(blocker to 2, walker to 4)))
        assertNotNull(Divisions.refusal(open, mapOf(blocker to 4, walker to 1, player to 1)))
        assertNull(Divisions.refusal(open, mapOf(blocker to 3, walker to 3)))
        val inOrder = mapOf<MtgRef, Int>(blocker to 3, walker to 2, player to 1)
        assertEquals(inOrder, Divisions.inOrder(open, listOf(blocker, walker)))
        assertEquals(inOrder, Divisions.inOrder(open, listOf(walker, blocker)))
        assertEquals(inOrder, open.suggested)
    }

    // STK-033 (CR 702.19b, c): a planeswalker that is a creature blocking the attacker trampling over it gets damage as any blocker does, before the
    // others have lethal damage
    @Test fun aPlaneswalkerBlockingItsAttackerIsDividedToAsABlocker() {
        Cards.invent("Lone Vigilant", "{4}{W}", "Planeswalker — Keeper", "[+1]: You gain 1 life.", loyalty = "2")
        // "Planeswalkers you control are 4/4 creatures in addition to their other types."
        Cards.define("Vigil Awakening", arcanum.api.CardDefinition(arcanum.api.Layout.Normal, listOf(arcanum.api.FaceDefinition("Vigil Awakening",
            types = listOf(arcanum.api.CardType.Enchantment), abilities = listOf(Ability.Static(listOf(Mechanic.SetTypes(add = listOf(arcanum.api.CardType.Creature)),
                Mechanic.SetPowerToughness(arcanum.api.Value.Fixed(4), arcanum.api.Value.Fixed(4))), affects = Affected.Objects(Objects.Each(arcanum.api.ObjectFilter.And(listOf(
                    arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Planeswalker), arcanum.api.ObjectFilter.ControlledBy(arcanum.api.PlayerFilter.You)))))))))))
        Cards.invent("Horned Trampler", "{4}{G}", "Creature — Beast",
            "Trample over planeswalkers (This creature can deal excess combat damage to the controller of the planeswalker it's attacking.)", "8/8")
        val (charger) = table.put(alice, Zone.Battlefield, "Horned Trampler")
        val (ogre, keeper) = table.put(bob, Zone.Battlefield, "Hill Ogre", "Lone Vigilant", "Vigil Awakening")
        table.update(keeper) { it.copy(counters = listOf(CounterEntry(CounterKind.Loyalty, 2, 1))) }
        val blocking = toBlockers(declaredAttackers(listOf(LaneAttack(charger, keeper))))
        val declared = run(blocking).also { CombatFlow.declareBlockers(it, listOf(LaneBlock(ogre, charger), LaneBlock(keeper, charger))) }.working
        val open = assertNotNull(CombatFlow.division(run(passUntil(declared) { it.pending != null })))
        val blocker = MtgRef.Card(ogre, 0)
        val walker = open.lethal.keys.single { (it as? MtgRef.Card)?.cardId == keeper }
        assertNull(open.walker)
        assertEquals(mapOf(blocker to 3, walker to 4), open.lethal)
        assertNull(Divisions.refusal(open, mapOf(blocker to 2, walker to 6)))
        assertNotNull(Divisions.refusal(open, mapOf(blocker to 2, walker to 5, MtgRef.Player(bob) to 1)))
    }

    // CMB-109 (CR 510.1c, 702.19c): "as though it weren't blocked": all of it past the blocker, with trample over planeswalkers the planeswalker's loyalty
    // first, or all of it to the blocker; nothing between
    @Test fun damageAsThoughUnblockedGoesPastTheBlocker() = pastTheBlocker(over = false)

    // CMB-109 (CR 702.19c)
    @Test fun damageAsThoughUnblockedTramplesOverThePlaneswalker() = pastTheBlocker(over = true)

    private fun pastTheBlocker(over: Boolean) {
        val asUnblocked = "You may have this creature assign its combat damage as though it weren't blocked."
        Cards.invent("Lone Harborer", "{4}{W}", "Planeswalker — Keeper", "[+1]: You gain 1 life.", loyalty = "2")
        Cards.invent("Towering Charger", "{4}{G}", "Creature — Beast",
            "Trample over planeswalkers (This creature can deal excess combat damage to the controller of the planeswalker it's attacking.)\n$asUnblocked", "3/3")
        Cards.invent("Towering Thornback", "{4}{G}", "Creature — Beast", asUnblocked, "3/3")
        val player = MtgRef.Player(bob)
        val (charger) = table.put(alice, Zone.Battlefield, if (over) "Towering Charger" else "Towering Thornback")
        val (ogre, keeper) = table.put(bob, Zone.Battlefield, "Hill Ogre", "Lone Harborer")
        table.update(keeper) { it.copy(counters = listOf(CounterEntry(CounterKind.Loyalty, 2, 1))) }
        val blocking = toBlockers(declaredAttackers(listOf(if (over) LaneAttack(charger, keeper) else LaneAttack(charger))))
        val declared = run(blocking).also { CombatFlow.declareBlockers(it, listOf(LaneBlock(ogre, charger))) }.working
        val damage = passUntil(declared) { it.pending != null }
        val open = assertNotNull(CombatFlow.division(run(damage)))
        val blocker = MtgRef.Card(ogre, 0)
        val past: Map<MtgRef, Int> = if (over) mapOf(assertIs<MtgRef.Card>(open.walker) to 2, player to 1) else mapOf(player to 3)
        assertEquals(player, open.trampleTo)
        assertEquals(mapOf<MtgRef, Int>(blocker to 3), open.suggested)
        assertEquals(3, Divisions.inOrder(open, Divisions.creatures(open))[blocker])
        assertTrue(Divisions.orderFree(open))
        assertNull(Divisions.refusal(open, open.suggested))
        assertNull(Divisions.refusal(open, past))
        assertEquals("Either all of the damage goes past the blockers or none of it.", Divisions.refusal(open, mapOf(blocker to 2, player to 1)))
        if (over) assertNotNull(Divisions.refusal(open, mapOf(open.walker!! to 1, player to 2)))
        assertEquals(if (over) 19 else 17, run(damage).also { CombatFlow.divide(it, past) }.working.players.single { it.id.value == bob }.life)
    }

    // CR 508.4: a creature put onto the battlefield attacking in the beginning of combat step attacks already; attackers are still declared, the lanes
    // showing the attack staged meanwhile, and then all of them
    @Test fun attackersAreDeclaredBesideOneThatAttacksAlready() {
        val (bear, ogre) = table.put(alice, Zone.Battlefield, "Stout Bear", "Hill Ogre")
        table.update(bear) { it.copy(tapped = true) }
        val state = table.state()
        state.setup.combat = arcanum.engine.state.CombatState(undeclared = true, hadAttackers = true,
            attackers = listOf(arcanum.engine.state.Attacker(table.obj(bear), arcanum.engine.state.TargetRef.Player(PlayerId(bob)))))
        assertEquals(alice, CombatFlow.choices(run(state)).declaring)
        assertNull(table.board(state).combat)
        val declared = declaredAttackers(listOf(LaneAttack(ogre)), state)
        assertNull(CombatFlow.choices(run(declared)).declaring)
        assertEquals(setOf(bear, ogre), CombatFlow.lanes(table.board(declared).combat).first.map { it.cardId }.toSet())
    }

    // CMB-050, CMB-088, CMB-089 (owner playtest 2026-11-10; CR 510.2, 702.15b): the combat damage dealt stays readable until the combat ends:
    // the defending player's net total (life lost to it minus life gained at the same moment), what each attacker dealt to
    // its own target (not to its blockers), and the life each player gained with it
    @Test fun theCombatDamageDealtIsKeptUntilTheCombatEnds() {
        Cards.invent("Dawn Lancer", "{1}{W}", "Creature — Human Knight", "Lifelink", "2/2")
        Cards.invent("Vigil Bear", "{1}{W}", "Creature — Bear", "Lifelink", "2/2")
        val (ogre, lancer, bear) = table.put(alice, Zone.Battlefield, "Hill Ogre", "Dawn Lancer", "Stout Bear")
        val (vigil) = table.put(bob, Zone.Battlefield, "Vigil Bear")
        val blocking = toBlockers(declaredAttackers(listOf(LaneAttack(ogre), LaneAttack(lancer), LaneAttack(bear))))
        assertNull(CombatFlow.dealt(blocking), "nothing dealt yet")
        val blocked = run(blocking).also { CombatFlow.declareBlockers(it, listOf(LaneBlock(vigil, ogre))) }.working
        val damage = passUntil(blocked) { it.turn.step == TurnStep.CombatDamage }
        val dealt = assertNotNull(CombatFlow.dealt(damage))
        assertEquals(mapOf<String?, Int>(null to 2), dealt.targets, "Bob lost 4 and gained 2 (the Vigil Bear's lifelink)")
        assertEquals(mapOf(lancer to 2, bear to 2), dealt.attackers, "the blocked Ogre dealt nothing to Bob")
        assertEquals(mapOf(alice to 2, bob to 2), dealt.gained)
        val end = passUntil(damage) { it.turn.step == TurnStep.EndOfCombat }
        assertEquals(dealt, CombatFlow.dealt(end), "kept until the combat ends")
        assertNull(CombatFlow.dealt(passUntil(end) { it.turn.step == TurnStep.PostcombatMain }), "gone with the combat")
    }

    // CMB-050, CMB-090, HIS-113, HIS-147 (owner notes 2026-11-14 evening: the damage's hold showed no splashes or skulls on the creatures; CR 510.2,
    // 704.5g): right after the damage, before the state-based actions, each creature dealt combat damage has its amount and those
    // with lethal damage are dying; once they are gone the survivors keep their amounts until the combat ends
    @Test fun theCreaturesDealtCombatDamageAndThoseDying() {
        val (ogre, cub) = table.put(alice, Zone.Battlefield, "Hill Ogre", "Stout Bear")
        val (bear) = table.put(bob, Zone.Battlefield, "Stout Bear")
        val blocking = toBlockers(declaredAttackers(listOf(LaneAttack(ogre), LaneAttack(cub))))
        val blocked = run(blocking).also { CombatFlow.declareBlockers(it, listOf(LaneBlock(bear, ogre))) }.working
        // The damage's hold (as the table's motion splits it): the passes made change by change until the combat damage and its
        // results (damage marked, life) are applied, before what follows them (the state-based actions moving the dying)
        val held = blocked.deepCopy()
        var dealing = false
        hold@ while (true) {
            val holder = assertNotNull(held.priority.holder, "nobody holds priority at ${held.turn.step}")
            val out = arcanum.engine.Engine.perform(held, Input.PassPriority(holder), org.asyncttwiz.protocol.game.EnginePreferences.of(held))
            for (c in out.changes) {
                if (dealing && (c is arcanum.engine.change.Change.ZoneChange || c is arcanum.engine.change.Change.Step ||
                        c is arcanum.engine.change.Change.Priority || c is arcanum.engine.change.Change.PendingSet)) break@hold
                held.apply(c)
                if (c is arcanum.engine.change.Change.Damage && c.dealt.any { it.combat }) dealing = true
            }
            if (dealing) break
        }
        val dealt = assertNotNull(CombatFlow.dealt(held))
        assertEquals(mapOf(bear to 3, ogre to 2), dealt.creatures, "the Bear took the Ogre's 3, the Ogre the Bear's 2; Alice's Bear hit Bob")
        assertEquals(setOf(bear), dealt.dying, "the 2/2 Bear has lethal damage, the 3/3 Ogre doesn't")
        val after = passUntil(blocked) { it.turn.step == TurnStep.CombatDamage }
        assertEquals(setOf(), assertNotNull(CombatFlow.dealt(after)).dying, "the Bear is gone")
        assertEquals(2, CombatFlow.dealt(after)?.creatures?.get(ogre))
    }

    // CMB-044, CMB-075 (CR 508.1h): a cost to attack shows on the staged attacker ("{2}"); declared with Autotap its mana is paid
    // by itself, otherwise the payment is the attacker's open choice
    @Test fun aManaCostToAttackIsShownAndAutotapped() {
        val prison = Cards.invent("Mistward Prison", "{2}{W}", "Enchantment",
            "Creatures can't attack you unless their controller pays {2} for each creature they control that's attacking you.")
        val (bear) = table.put(alice, Zone.Battlefield, "Stout Bear")
        val plains = table.put(alice, Zone.Battlefield, "Plains", "Plains")
        table.put(bob, Zone.Battlefield, prison)
        val state = table.state()
        val staged = table.board(state).let { board ->
            board.copy(combat = org.asyncttwiz.protocol.CombatArea(EngineProjection.COMBAT_ID, listOf(
                org.asyncttwiz.protocol.CombatPair(EngineProjection.pairId(bear), listOf(org.asyncttwiz.protocol.CombatOccurrence(EngineProjection.attackId(bear), bear))))))
        }
        val shown = CombatFlow.shown(state, staged, "game")
        assertNull(shown.draftRefusal)
        assertEquals(listOf("{2}"), shown.costs.getValue(bear).map { it.label })
        assertIs<Decision.ManaPayment>(run(state, staged).also { CombatFlow.declareAttackers(it, listOf(LaneAttack(bear))) }.pending?.decision)
        val paid = run(state, staged).also { CombatFlow.declareAttackers(it, listOf(LaneAttack(bear)), autotap = true) }.working
        assertTrue(plains.all { paid.objects.getValue(table.obj(it)).tapped }, "both Plains pay")
    }

    /** [state]'s board with [attacks] staged on the lanes: each creature with the card it attacks, null for the player. */
    private fun staged(state: GameState, vararg attacks: Pair<String, String?>) = table.board(state).copy(combat = org.asyncttwiz.protocol.CombatArea(
        EngineProjection.COMBAT_ID, attacks.map { (card, target) -> org.asyncttwiz.protocol.CombatPair(EngineProjection.pairId(card),
            listOf(org.asyncttwiz.protocol.CombatOccurrence(EngineProjection.attackId(card), card)), attackTarget = target) }))

    private fun named(text: String?): String? = text?.let { t -> CombatFlow.playersNamed(t, listOf(alice, bob)) { if (it == alice) "Alice" else "Bob" } }

    // TBL-212, TRN-116 (independent review, 2026-12-24: "Reckless Hound attacks each combat if able: 0 of the 1 requirements that can be obeyed are (CR
    // 508.1d)"): an attack that isn't allowed says in plain words which creature must attack, whom when it attacks something else, and
    // how many can attack (CR 508.1c, 508.1d)
    @Test fun anAttackThatIsntAllowedSaysWhyInPlainWords() {
        Cards.invent("Reckless Hound", "{1}{R}", "Creature — Dog", "This creature attacks each combat if able.", "2/1")
        Cards.invent("Bait of the Crowd", "{1}{R}", "Enchantment — Aura", "Enchant creature\nAll creatures attack enchanted creature's controller each combat if able.")
        Cards.invent("Lone Warden", "{4}{W}", "Planeswalker — Warden", "[+1]: You gain 1 life.", loyalty = "5")
        val (hound, bear) = table.put(alice, Zone.Battlefield, "Reckless Hound", "Stout Bear")
        val state = table.state()
        val none = CombatFlow.shown(state, table.board(state), "game")
        assertEquals("Reckless Hound must attack if able.", named(none.noneRefusal))
        assertEquals("Reckless Hound must attack if able.", named(CombatFlow.shown(state, staged(state, bear to null), "game").draftRefusal))
        assertNull(CombatFlow.shown(state, staged(state, hound to null), "game").draftRefusal)
        // An Aura that makes every creature attack Bob: attacking his planeswalker isn't that
        val (ogre) = table.put(bob, Zone.Battlefield, "Hill Ogre")
        val (bait) = table.put(alice, Zone.Battlefield, "Bait of the Crowd")
        table.update(bait) { it.copy(attachedTo = arcanum.engine.state.TargetRef.Object(table.obj(ogre))) }
        val (warden) = table.put(bob, Zone.Battlefield, "Lone Warden")
        table.update(warden) { it.copy(counters = listOf(CounterEntry(CounterKind.Loyalty, 5, 1))) }
        val baited = table.state()
        assertEquals("Stout Bear must attack Bob if able.", named(CombatFlow.shown(baited, staged(baited, hound to null, bear to warden), "game").draftRefusal))
        assertNull(CombatFlow.shown(baited, staged(baited, hound to null, bear to null), "game").draftRefusal)
    }

    // TBL-212, TRN-116 (CR 508.1c): too many attackers
    @Test fun tooManyAttackersSaysHowManyCan() {
        Cards.invent("Narrow Gate", "{2}{W}", "Enchantment", "No more than two creatures can attack you each combat.")
        val (bear, brute, ogre) = table.put(alice, Zone.Battlefield, "Stout Bear", "Ironhide Brute", "Hill Ogre")
        table.put(bob, Zone.Battlefield, "Narrow Gate")
        val state = table.state()
        assertEquals("Only 2 creatures can attack Bob.",
            named(CombatFlow.shown(state, staged(state, bear to null, brute to null, ogre to null), "game").draftRefusal))
        assertNull(CombatFlow.shown(state, staged(state, bear to null, brute to null), "game").draftRefusal)
    }

    // TBL-212, TRN-116 (CR 509.1a, 509.1c): a block that isn't allowed says which creature must block, whom when it blocks another, and which
    // attacker must be blocked
    @Test fun aBlockThatIsntAllowedSaysWhyInPlainWords() {
        Cards.invent("Eager Sentry", "{1}{W}", "Creature — Human Soldier", "This creature attacks or blocks each combat if able.", "1/3")
        Cards.invent("Baited Boar", "{2}{G}", "Creature — Boar", "This creature must be blocked if able.", "3/3")
        val (bear, boar) = table.put(alice, Zone.Battlefield, "Stout Bear", "Baited Boar")
        val (sentry) = table.put(bob, Zone.Battlefield, "Eager Sentry")
        val alone = toBlockers(declaredAttackers(listOf(LaneAttack(bear))))
        fun why(state: GameState, vararg blocks: LaneBlock) = run(state).let { CombatFlow.blockRefusal(it, blocks.toList()) }
        assertEquals("Eager Sentry must block if able.", why(alone))
        assertNull(why(alone, LaneBlock(sentry, bear)))
        val both = toBlockers(declaredAttackers(listOf(LaneAttack(bear), LaneAttack(boar))))
        assertEquals("Baited Boar must be blocked if able.", why(both, LaneBlock(sentry, bear)))
        assertEquals("Eager Sentry can block only one creature.", why(both, LaneBlock(sentry, bear), LaneBlock(sentry, boar)))
        assertNull(why(both, LaneBlock(sentry, boar)))
    }

    // TBL-212, CMB-028 (owner, 2026-12-24: the player's name and the engine's reason; CR 302.6, 508.1a, 509.1a, 702.3b, 702.9b): a creature that can't
    // attack or block says why when it is tapped, came under your control this turn, has defender, or the attacker has flying; else that it
    // can't attack that player, or block that attacker
    @Test fun aCreatureThatCantAttackOrBlockSaysWhy() {
        Cards.invent("Moss Rampart", "{1}{G}", "Creature — Wall", "Defender", "0/4")
        Cards.invent("Dawn Heron", "{2}{U}", "Creature — Bird", "Flying", "2/2")
        Cards.invent("Sly Dunewalker", "{2}{B}", "Creature — Rogue", "This creature can't be blocked by creatures with power 2 or less.", "2/2")
        Cards.invent("Closed Gate", "{4}{W}", "Enchantment", "Creatures can't attack you.")
        val (heron, dunewalker, bear, rampart) = table.put(alice, Zone.Battlefield, "Dawn Heron", "Sly Dunewalker", "Stout Bear", "Moss Rampart")
        val (bobBear, bobOgre) = table.put(bob, Zone.Battlefield, "Stout Bear", "Hill Ogre")
        table.update(bobOgre) { it.copy(tapped = true) }
        val blocking = toBlockers(declaredAttackers(listOf(LaneAttack(heron), LaneAttack(dunewalker), LaneAttack(bear))))
        fun block(blocker: String, attacker: String) = named(CombatFlow.blockRefusal(run(blocking), listOf(LaneBlock(blocker, attacker))))
        assertEquals("Hill Ogre is tapped.", block(bobOgre, bear))
        assertEquals("Dawn Heron has flying.", block(bobBear, heron))
        assertEquals("Stout Bear can't block Sly Dunewalker.", block(bobBear, dunewalker))
        assertNull(block(bobBear, bear))
        table.update(dunewalker) { it.copy(tapped = true) }
        table.update(bear) { it.copy(controlSince = arcanum.engine.state.ControlSince(PlayerId(alice), table.turn)) }
        table.put(bob, Zone.Battlefield, "Closed Gate")
        val state = table.state()
        fun attack(attacker: String) = named(CombatFlow.attackRefusal(run(state), listOf(LaneAttack(attacker))))
        assertEquals("Sly Dunewalker is tapped.", attack(dunewalker))
        assertEquals("Stout Bear came under your control this turn.", attack(bear))
        assertEquals("Moss Rampart has defender.", attack(rampart))
        assertEquals("Dawn Heron can't attack Bob now.", attack(heron))
    }

    // CMB-028, CMB-034 (CR 508.1c, 509.1b): a creature that can't attack or block alone may be staged when another may join it (it was in no list, so
    // it could never attack or block); alone it is refused, saying so
    @Test fun aCreatureThatCantAttackOrBlockAloneMayJoinAnother() {
        Cards.invent("Craven Packmate", "{1}{R}", "Creature — Wolf", "This creature can't attack or block alone.", "3/2")
        val (packmate, bear) = table.put(alice, Zone.Battlefield, "Craven Packmate", "Stout Bear")
        val (bobPackmate, bobBear) = table.put(bob, Zone.Battlefield, "Craven Packmate", "Stout Bear")
        val state = table.state()
        assertEquals(mapOf(packmate to listOf<String?>(null), bear to listOf<String?>(null)), CombatFlow.choices(run(state)).attacks)
        assertEquals("Craven Packmate can't attack alone.", CombatFlow.attackRefusal(run(state), listOf(LaneAttack(packmate))))
        val blocking = toBlockers(declaredAttackers(listOf(LaneAttack(packmate), LaneAttack(bear))))
        val both = setOf(packmate, bear)
        assertEquals(mapOf(bobPackmate to both, bobBear to both), CombatFlow.choices(run(blocking)).blocks.mapValues { it.value.toSet() })
        assertEquals("Craven Packmate can't block alone.", CombatFlow.blockRefusal(run(blocking), listOf(LaneBlock(bobPackmate, bear))))
    }

    // CMB-034 (CR 509.1b): every creature may be staged against an attacker that only all of them together can block; too few are refused, saying so.
    // With one of them tapped none can block it
    @Test fun anAttackerThatAllCreaturesHaveToBlockIsOfferedToAll() {
        Cards.invent("Looming Leviathan", "{5}{U}{U}", "Creature — Leviathan",
            "This creature can't be blocked unless all creatures defending player controls block it.", "8/8")
        val (leviathan, bear) = table.put(alice, Zone.Battlefield, "Looming Leviathan", "Stout Bear")
        val (ogre, bobBear) = table.put(bob, Zone.Battlefield, "Hill Ogre", "Stout Bear")
        val attacks = listOf(LaneAttack(leviathan), LaneAttack(bear))
        val blocking = toBlockers(declaredAttackers(attacks))
        val both = setOf(leviathan, bear)
        assertEquals(mapOf(ogre to both, bobBear to both), CombatFlow.choices(run(blocking)).blocks.mapValues { it.value.toSet() })
        assertEquals("Looming Leviathan can't be blocked unless all creatures defending player controls block it.",
            CombatFlow.blockRefusal(run(blocking), listOf(LaneBlock(ogre, leviathan))))
        assertEquals(null, CombatFlow.blockRefusal(run(blocking), listOf(LaneBlock(ogre, leviathan), LaneBlock(bobBear, leviathan))))
        table.update(ogre) { it.copy(tapped = true) }
        assertEquals(mapOf(bobBear to setOf(bear)), CombatFlow.choices(run(toBlockers(declaredAttackers(attacks)))).blocks.mapValues { it.value.toSet() })
    }

    // CMB-107 (owner, 2026-12-24; CR 508.1d, 701.15b): the creatures that must attack are named: as their own text says, or goaded; not a tapped
    // one, one that only keeps another company, or any while attacking costs something; with room for fewer of them, each that could
    @Test fun theCreaturesThatMustAttackAreNamed() {
        Cards.invent("Reckless Hound", "{1}{R}", "Creature — Dog", "This creature attacks each combat if able.", "2/1")
        Cards.invent("Craven Raider", "{1}{B}", "Creature — Orc", "This creature can't attack or block alone.\nThis creature attacks each combat if able.", "3/2")
        val (bear, raider) = table.put(alice, Zone.Battlefield, "Stout Bear", "Craven Raider")
        fun must() = CombatFlow.choices(run(table.state())).must
        assertEquals(setOf(raider), must(), "the Bear is only its company")
        val (hound, tired, ogre) = table.put(alice, Zone.Battlefield, "Reckless Hound", "Reckless Hound", "Hill Ogre")
        table.update(tired) { it.copy(tapped = true) }
        table.update(ogre) { it.copy(statuses = it.statuses + arcanum.engine.state.ObjectStatus.Goaded(listOf(PlayerId(bob)))) }
        assertEquals(setOf(raider, hound, ogre), must())
        table.put(bob, Zone.Battlefield, Cards.invent("Narrow Gate", "{2}{W}", "Enchantment", "No more than two creatures can attack you each combat."))
        assertEquals(setOf(raider, hound, ogre), must(), "two of the three")
        // Enough for two attackers: the Raider can't attack alone
        table.put(alice, Zone.Battlefield, "Plains", "Plains", "Plains", "Plains")
        table.put(bob, Zone.Battlefield, Cards.invent("Mistward Prison", "{2}{W}", "Enchantment",
            "Creatures can't attack you unless their controller pays {2} for each creature they control that's attacking you."))
        assertEquals(emptySet(), must(), "none has to pay")
        assertEquals(setOf(bear, raider, hound, ogre), CombatFlow.choices(run(table.state())).attacks.keys, "each may")
    }

    // CMB-107 (owner, 2026-12-24; CR 509.1c): the creatures that must block are named, not a tapped one, nor any for an attacker that must
    // be blocked by one of them
    @Test fun theCreaturesThatMustBlockAreNamed() {
        Cards.invent("Eager Sentry", "{1}{W}", "Creature — Human Soldier", "This creature attacks or blocks each combat if able.", "1/3")
        Cards.invent("Baited Boar", "{2}{G}", "Creature — Boar", "This creature must be blocked if able.", "3/3")
        val (boar) = table.put(alice, Zone.Battlefield, "Baited Boar")
        val (sentry) = table.put(bob, Zone.Battlefield, "Eager Sentry", "Hill Ogre")
        fun must() = CombatFlow.choices(run(toBlockers(declaredAttackers(listOf(LaneAttack(boar)))))).must
        assertEquals(setOf(sentry), must(), "the Ogre may block the Boar instead")
        table.update(sentry) { it.copy(tapped = true) }
        assertEquals(emptySet(), must(), "a tapped one can't")
    }

    // CMB-034 (CR 509.1c): a creature that must block may be given any attacker, and an attacker that must be blocked leaves the others their blocks
    // (only the blocks of the least declaration were offered)
    @Test fun aRequirementLeavesTheChoiceOfBlocks() {
        Cards.invent("Eager Sentry", "{1}{W}", "Creature — Human Soldier", "This creature attacks or blocks each combat if able.", "1/3")
        Cards.invent("Baited Boar", "{2}{G}", "Creature — Boar", "This creature must be blocked if able.", "3/3")
        val (bear, boar) = table.put(alice, Zone.Battlefield, "Stout Bear", "Baited Boar")
        val (sentry, ogre) = table.put(bob, Zone.Battlefield, "Eager Sentry", "Hill Ogre")
        val blocking = toBlockers(declaredAttackers(listOf(LaneAttack(bear), LaneAttack(boar))))
        val both = setOf(bear, boar)
        assertEquals(mapOf(sentry to both, ogre to both), CombatFlow.choices(run(blocking)).blocks.mapValues { it.value.toSet() })
    }

    // CMB-034 (CR 702.111b, 509.1a): an attacker with menace is offered to each creature that can block it beside another, not to a tapped one
    @Test fun anAttackerWithMenaceIsOfferedToCreaturesAbleToBlock() {
        Cards.invent("Grim Marauder", "{2}{B}", "Creature — Orc", "Menace", "3/2")
        val (marauder) = table.put(alice, Zone.Battlefield, "Grim Marauder")
        val (bear, ogre) = table.put(bob, Zone.Battlefield, "Stout Bear", "Hill Ogre")
        table.put(bob, Zone.Battlefield, "Ironhide Brute", tapped = true)
        val blocking = toBlockers(declaredAttackers(listOf(LaneAttack(marauder))))
        assertEquals(mapOf(bear to listOf(marauder), ogre to listOf(marauder)), CombatFlow.choices(run(blocking)).blocks)
    }

    // CMB-098 (CR 508.1h, 508.1i, 508.1j): before anything is declared, the flow of a board awaiting attackers holds the payment the
    // lanes' declaration asks (the costs panel's): {2} for the staged Bear, nothing declared by looking; picks are filled and checked
    // around it, and the declaration made with the panel's payment pays with exactly those sources
    @Test fun theCostsPanelPaysTheDeclarationBeforeItIsMade() {
        val prison = Cards.invent("Mistward Prison", "{2}{W}", "Enchantment",
            "Creatures can't attack you unless their controller pays {2} for each creature they control that's attacking you.")
        val (bear) = table.put(alice, Zone.Battlefield, "Stout Bear")
        val plains = table.put(alice, Zone.Battlefield, "Plains", "Plains", "Plains")
        table.put(bob, Zone.Battlefield, prison)
        val state = table.state()
        val staged = table.board(state).copy(combat = org.asyncttwiz.protocol.CombatArea(EngineProjection.COMBAT_ID, listOf(
            org.asyncttwiz.protocol.CombatPair(EngineProjection.pairId(bear), listOf(org.asyncttwiz.protocol.CombatOccurrence(EngineProjection.attackId(bear), bear))))))
        val flow = SharedFlow.of(state, staged, "game", table::seed)
        assertNull(flow.decision, "nothing is asked: attackers are awaited")
        assertEquals(alice, flow.declaring)
        val payment = assertNotNull(flow.payment, "the declaration's payment")
        assertEquals("{2}", payment.cost.toString())
        assertNull(state.combat, "looking declared nothing")
        // Two of the three Plains picked by hand pay it; one alone doesn't
        val uses = payment.options.filterIsInstance<arcanum.engine.decision.ManaUse.Ability>()
            .filter { it.source in plains.map(table::obj) }.distinctBy { it.source }
        assertEquals(3, uses.size, "each Plains can pay")
        assertTrue(flow.pays(uses.take(2)), "two Plains pay {2}")
        assertTrue(!flow.pays(uses.take(1)), "one doesn't")
        assertEquals(2, flow.fill(uses.take(1), emptyList()).size, "Autotap fills in the rest around a pick")
        val chosen = uses.drop(1)
        val declared = flow.declare(paying = chosen).working
        assertEquals(listOf(table.obj(bear)), declared.combat?.attackers?.map { it.id }, "the Bear attacks")
        assertEquals(listOf(false, true, true), plains.map { declared.objects.getValue(table.obj(it)).tapped }, "exactly the Plains picked paid")
        assertNull(declared.pending, "nothing more is asked")
    }

    // CMB-098 (CR 509.1d): a cost to block is paid the same way before the blockers are declared
    @Test fun theCostsPanelPaysABlockBeforeItIsMade() {
        val seraph = Cards.invent("Tollward Seraph", "{2}{W}", "Creature — Angel",
            "As long as this creature is attacking, creatures can't block unless their controller pays {1} for each of those creatures.", "2/5")
        val (bear) = table.put(alice, Zone.Battlefield, seraph)
        val (ogre) = table.put(bob, Zone.Battlefield, "Hill Ogre")
        val mountains = table.put(bob, Zone.Battlefield, "Mountain", "Mountain")
        val blocking = toBlockers(declaredAttackers(listOf(LaneAttack(bear))))
        val board = table.board(blocking).let { b ->
            val pair = b.combat!!.pairs.single()
            b.copy(combat = b.combat!!.copy(pairs = listOf(pair.copy(blockers = listOf(org.asyncttwiz.protocol.CombatOccurrence("block-$ogre", ogre))))))
        }
        assertEquals(listOf(LaneBlock(ogre, bear)), CombatFlow.lanes(board.combat).second)
        val flow = SharedFlow.of(blocking, board, "game", table::seed)
        assertEquals(bob, flow.declaring)
        val payment = assertNotNull(flow.payment, "the block's payment")
        assertEquals("{1}", payment.cost.toString())
        val second = payment.options.filterIsInstance<arcanum.engine.decision.ManaUse.Ability>().last { it.source == table.obj(mountains[1]) }
        val declared = flow.declare(paying = listOf(second)).working
        assertEquals(listOf(table.obj(ogre)), declared.combat?.blockers?.map { it.id })
        assertEquals(listOf(false, true), mountains.map { declared.objects.getValue(table.obj(it)).tapped })
    }

    // CMB-044, CMB-074 (owner-reported 2026-11-11; CR 508.1h): a cost whose X the board defines shows its amount, worked out again
    // when the board changes it: {2} with two enchantments, {3} with three, never "{X}"; the defender reads the same
    @Test fun aCostToAttackWithXShowsItsAmount() {
        val bulwark = Cards.invent("Sanctum Bulwark", "{4}{W}", "Enchantment",
            "Creatures can't attack you unless their controller pays {X} for each creature they control that's attacking you, where X is the number of enchantments you control.")
        val sigil = Cards.invent("Quiet Sigil", "{1}", "Enchantment")
        val (bear) = table.put(alice, Zone.Battlefield, "Stout Bear")
        table.put(bob, Zone.Battlefield, bulwark, sigil)
        fun staged(state: arcanum.engine.state.GameState) = table.board(state).copy(combat = org.asyncttwiz.protocol.CombatArea(EngineProjection.COMBAT_ID, listOf(
            org.asyncttwiz.protocol.CombatPair(EngineProjection.pairId(bear), listOf(org.asyncttwiz.protocol.CombatOccurrence(EngineProjection.attackId(bear), bear))))))
        val two = table.state()
        assertEquals(listOf("{2}"), CombatFlow.shown(two, staged(two), "game").costs.getValue(bear).map { it.label })
        table.put(bob, Zone.Battlefield, sigil)
        val three = table.state()
        assertEquals(listOf("{3}"), CombatFlow.shown(three, staged(three), "game").costs.getValue(bear).map { it.label })
    }

    // CMB-039 (CR 310.9b, 310.6): Alice attacks her own Siege, which Bob protects: Bob blocks for it, and unblocked damage
    // to it is shown against the Siege
    @Test fun aSiegeIsAttackedAndItsProtectorBlocks() {
        val siegeName = Cards.inventFaces("Transform",
            OracleCard("Siege of Emberfall", "{2}{R}", "Battle — Siege", "(As a Siege enters, choose an opponent to protect it. " +
                "You and others can attack it. When it's defeated, exile it, then cast it transformed.)", defense = "3"),
            OracleCard("Emberfall Warden", null, "Creature — Elemental", "", power = "4", toughness = "4", colorIndicator = "R"))
        val (siege, bear, ogre) = table.put(alice, Zone.Battlefield, siegeName, "Stout Bear", "Hill Ogre")
        val (bobBear) = table.put(bob, Zone.Battlefield, "Stout Bear")
        val state = table.state()
        val siegeObj = table.obj(siege)
        state.setup.objects[siegeObj] = state.objects.getValue(siegeObj).copy(statuses = listOf(arcanum.engine.state.ObjectStatus.Protector(PlayerId(bob))),
            counters = listOf(CounterEntry(CounterKind.Defense, 3, 1)))
        val choices = CombatFlow.choices(run(state))
        assertEquals(listOf(null, siege), choices.attacks.getValue(bear), "the player and the Siege")
        val blocking = toBlockers(declaredAttackers(listOf(LaneAttack(bear, siege), LaneAttack(ogre, siege)), state))
        val blocks = CombatFlow.choices(run(blocking))
        assertEquals(bob, blocks.declaring, "the protector blocks for it")
        assertEquals(setOf(bear, ogre), blocks.blocks.getValue(bobBear).toSet())
        val declared = run(blocking).also { CombatFlow.declareBlockers(it, listOf(LaneBlock(bobBear, bear))) }.working
        assertEquals(3, assertNotNull(CombatFlow.preview(run(declared))).damage[siege])
        assertEquals(1, CombatStackRules.blocks(table.board(declared).combat).size)
    }

    // CMB-046, CR 400.7, CR 310.12b (fault reports 2LK8Q4, 47JVMQ): a Siege with 1 defense is attacked and defeated; its trigger
    // exiles it and casts it transformed; while the combat is still shown its lane is named by the Siege's front face, not
    // left unnamed because its card is now a new object (on the Stack as its back face)
    @Test fun aDefeatedSiegeCastTransformedKeepsItsFrontNameOnItsLane() {
        val siegeName = Cards.inventFaces("Transform",
            OracleCard("Siege of Cinderfall", "{0}", "Battle — Siege", "(As a Siege enters, choose an opponent to protect it. " +
                "You and others can attack it. When it's defeated, exile it, then cast it transformed.)", defense = "1"),
            OracleCard("Cinderfall Warden", null, "Creature — Elemental", "", power = "4", toughness = "4", colorIndicator = "R"))
        val (siege, bear) = table.put(alice, Zone.Battlefield, siegeName, "Stout Bear")
        val state = table.state()
        val siegeObj = table.obj(siege)
        state.setup.objects[siegeObj] = state.objects.getValue(siegeObj).copy(statuses = listOf(arcanum.engine.state.ObjectStatus.Protector(PlayerId(bob))),
            counters = listOf(CounterEntry(CounterKind.Defense, 1, 1)))
        var s = declaredAttackers(listOf(LaneAttack(bear, siege)), state)
        // Everyone passes (no blocks), answering yes to the cast, until the Siege's card is cast as its back face
        repeat(60) {
            if (s.stack.any { id -> s.stackItems[id]?.let { it.kind == arcanum.engine.state.StackItemKind.Spell } == true }) return@repeat
            val decision = s.pending?.decision
            s = run(s).also { flow ->
                when {
                    decision == null && s.turn.step == TurnStep.DeclareBlockers && s.priority.holder == null -> CombatFlow.declareBlockers(flow, emptyList())
                    else -> when (decision) {
                    is Decision.May -> flow.perform(Input.Answer(decision.id, arcanum.engine.decision.Answer.YesNo(true)))
                    is Decision.ManaPayment -> flow.perform(Input.Answer(decision.id, arcanum.engine.decision.Answer.ManaPayment(decision.suggestion)))
                    null -> flow.perform(Input.PassPriority(assertNotNull(s.priority.holder, "nobody holds priority at ${s.turn.step}")))
                    else -> error("unexpected decision $decision")
                    }
                }
            }.working
        }
        val spell = s.objects.values.single { it.id.card.value == siege }
        assertEquals(Zone.Stack, spell.zone, "the Siege's card cast transformed")
        assertEquals(1, spell.face)
        val combat = assertNotNull(table.board(s).combat, "the combat still shown")
        assertEquals("Siege of Cinderfall", combat.goneTargets[siege])
    }

    // CMB-102 (problem report EZZ6PF): a first-strike attacker's "deals combat damage to a player, you may draw" trigger comes
    // after all the combat damage the preview shows: the preview has the damage and doesn't depend on that choice
    @Test fun aChoiceAfterAllTheDamageIsNotAssumed() {
        val striker = Cards.invent("Ember Duelist", "{1}{R}", "Creature — Human Warrior",
            "First strike\nWhenever this creature deals combat damage to a player, you may draw a card.", "2/2")
        val (duelist) = table.put(alice, Zone.Battlefield, striker)
        table.put(alice, Zone.Library, "Stout Bear", "Stout Bear")
        table.put(bob, Zone.Battlefield, "Hill Ogre")
        val preview = assertNotNull(CombatFlow.preview(run(toBlockers(declaredAttackers(listOf(LaneAttack(duelist)))))))
        assertEquals(mapOf(bob to -2), preview.life)
        assertEquals(false, preview.assumed, "${preview.assumedChoices}")
        assertEquals(emptyList(), preview.assumedChoices)
    }

    // CMB-102: an attack trigger's target, chosen before the damage, pumps a combatant: the preview depends on it and names it
    @Test fun aTargetBeforeTheDamageIsAssumedAndNamed() {
        val rallier = Cards.invent("Ember Rallier", "{1}{R}", "Creature — Human Warrior",
            "Whenever this creature attacks, target creature gets +1/+0 until end of turn.", "2/2")
        val (attacker) = table.put(alice, Zone.Battlefield, rallier)
        table.put(bob, Zone.Battlefield, "Hill Ogre")
        val declared = declaredAttackers(listOf(LaneAttack(attacker)))
        assertIs<Decision.Targets>(declared.pending?.decision, "the trigger's target asked")
        val preview = assertNotNull(CombatFlow.preview(run(declared)))
        assertTrue(preview.assumed)
        val choice = preview.assumedChoices.single()
        assertEquals("Targets", choice.kind)
        assertEquals(alice, choice.player)
        assertEquals("Ember Rallier", choice.source)
        assertEquals("trigger", choice.ability)
    }

    // CMB-102, CR 310.12b: a first-strike attacker defeats a Siege; its "you may cast it transformed" comes after all the damage
    @Test fun aSiegeDefeatedByFirstStrikeIsNotAssumed() {
        val siegeName = Cards.inventFaces("Transform",
            OracleCard("Siege of Ashfall", "{0}", "Battle — Siege", "(As a Siege enters, choose an opponent to protect it. " +
                "You and others can attack it. When it's defeated, exile it, then cast it transformed.)", defense = "1"),
            OracleCard("Ashfall Warden", null, "Creature — Elemental", "", power = "4", toughness = "4", colorIndicator = "R"))
        val striker = Cards.invent("Ember Lancer", "{1}{R}", "Creature — Human Knight", "First strike", "2/2")
        val (siege, lancer) = table.put(alice, Zone.Battlefield, siegeName, striker)
        table.put(bob, Zone.Battlefield, "Hill Ogre")
        val state = table.state()
        val siegeObj = table.obj(siege)
        state.setup.objects[siegeObj] = state.objects.getValue(siegeObj).copy(statuses = listOf(arcanum.engine.state.ObjectStatus.Protector(PlayerId(bob))),
            counters = listOf(CounterEntry(CounterKind.Defense, 1, 1)))
        val preview = assertNotNull(CombatFlow.preview(run(toBlockers(declaredAttackers(listOf(LaneAttack(lancer, siege)), state)))))
        assertEquals(2, preview.damage[siege])
        assertEquals(false, preview.assumed, "${preview.assumedChoices}")
    }

    // CMB-036 (CR 702.154a): an attacker with enlist may enlist the attacking player's untapped creatures without summoning
    // sickness; CMB-038, CMB-073 (CR 702.22): a creature with banding may attack in a band
    @Test fun enlistAndBandingAreTheAttackersChoices() {
        val sergeant = Cards.invent("Drillmaster Vey", "{1}{W}", "Creature — Human Soldier",
            "Enlist (As this creature attacks, you may tap a nonattacking creature you control without summoning sickness. " +
                "When you do, add its power to this creature's until end of turn.)", "2/2")
        val knight = Cards.invent("Shieldwall Knight", "{1}{W}", "Creature — Human Knight", "Banding", "2/2")
        val (vey, bear, shieldwall) = table.put(alice, Zone.Battlefield, sergeant, "Stout Bear", knight)
        val choices = CombatFlow.choices(run(table.state()))
        assertEquals(alice, choices.declaring)
        assertEquals(1, choices.enlist[vey])
        assertTrue(bear in choices.enlistable)
        assertEquals(setOf(shieldwall), choices.banding)
    }

    // CMB-034 (problem reports WCRF3Q, R8XVPA): a block staging left on the table from an earlier combat (a declaration made
    // at an assumption can't end it) shows only blocks of creatures on the battlefield and of attackers in this combat; its
    // blocker that is gone (a token that died) is no combat copy the board can't show
    @Test fun aLeftoverBlockStagingShowsOnlyCreaturesThatAreThere() {
        val (bear) = table.put(alice, Zone.Battlefield, "Stout Bear")
        val (ogre) = table.put(bob, Zone.Battlefield, "Hill Ogre")
        val blockers = toBlockers(declaredAttackers(listOf(LaneAttack(bear))))
        val gone = arcanum.engine.state.ObjectId.Card(arcanum.engine.state.CardId("bob.gone"), 0)
        fun board(draft: List<arcanum.engine.input.Block>) = EngineProjection.project(table.base(),
            org.asyncttwiz.protocol.game.GameModel(blockers.deepCopy(), org.asyncttwiz.protocol.game.TableState(blockDraft = draft)),
            bob, "node").board
        val stale = board(listOf(arcanum.engine.input.Block(gone, table.obj(bear))))
        val pair = assertNotNull(stale.combat).pairs.single()
        assertTrue(pair.blockers.isEmpty(), "no blocker that is gone: ${pair.blockers}")
        for (occurrence in CombatStackRules.occurrences(stale.combat))
            assertNotNull(CombatStackRules.inspection(stale, occurrence.id), "combat copy ${occurrence.id}")
        // The Ogre's staged block still shows
        val staged = board(listOf(arcanum.engine.input.Block(table.obj(ogre), table.obj(bear))))
        assertEquals(listOf(ogre), assertNotNull(staged.combat).pairs.single().blockers.map { it.sourceId })
    }
}
