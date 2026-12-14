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
