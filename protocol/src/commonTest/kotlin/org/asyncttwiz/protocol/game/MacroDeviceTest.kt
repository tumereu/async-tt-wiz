package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.asyncttwiz.protocol.GameAction

/**
 * Macros (owner, 2026-12-06): a round of Alice's own actions recorded and repeated as a shortcut (CR 733.2a), Bob's passes assumed
 * as premoves; each round worked out before it is made, stopping before the first that differs; Undo takes a repeat back whole.
 * Owner, 2026-12-23: Alice is asked what she means by a choice as she makes it, where it can be meant in several ways; Bob is told
 * of the repeat at its first point, skips rounds, goes back in it and responds where he wants. A repeat runs deterministically
 * (owner, 2026-12-12): where a round would wait (Bob's question, remembered or not, a step the information rule holds back) it
 * stops before that round.
 */
class MacroDeviceTest {
    private val revenant = Cards.invent("Opal Revenant", "{0}", "Creature — Spirit",
        "Persist (When this creature dies, if it had no -1/-1 counters on it, return it to the battlefield under its owner's control with a -1/-1 counter on it.)", "2/2")
    private val altar = Cards.invent("Opal Altar", "{0}", "Artifact", "Sacrifice a creature: You gain 1 life.")
    private val mender = Cards.invent("Opal Mender", "{0}", "Artifact", "{1}: Remove a -1/-1 counter from target creature.")
    private val freeMender = Cards.invent("Opal Salvemender", "{0}", "Artifact", "{0}: Remove a -1/-1 counter from target creature.")
    private val well = Cards.invent("Opal Well", "{0}", "Artifact", "{T}: Add {C}.")
    private val pup = Cards.invent("Opal Cub", "{0}", "Creature — Dog", "", "1/1")
    private val witness = Cards.invent("Opal Witness", "{0}", "Enchantment", "Whenever a creature enters, you may gain 1 life.")
    private val station = Cards.invent("Opal Station", "{0}", "Artifact",
        "{T}, Sacrifice an artifact: You gain 1 life.\nWhenever an artifact you control enters, you may untap this artifact.")
    private val recycler = Cards.invent("Opal Recycler", "{0}", "Artifact",
        "Whenever an artifact you control is put into a graveyard from the battlefield, create a 1/1 colorless Thopter artifact creature token with flying.")
    private val crane = Cards.invent("Opal Crane", "{0}", "Artifact", "{1}: Return target artifact card from your graveyard to the battlefield.")
    private val trinket = Cards.invent("Opal Trinket", "{0}", "Artifact", "")
    private val ruins = Cards.invent("Opal Ruins", null, "Land", "{T}: Add {R}.")
    private val pit = Cards.invent("Opal Pit", "{0}", "Artifact", "Sacrifice a land: You gain 1 life.")
    private val excavator = Cards.invent("Opal Excavator", "{0}", "Artifact", "{1}: Return target land card from your graveyard to the battlefield.")
    private val lens = Cards.invent("Opal Lens", "{0}", "Artifact", "{0}: Target player reveals their hand.")
    private val snare = Cards.invent("Opal Snare", "{0}", "Instant", "Destroy target artifact.")
    private val herald = Cards.invent("Opal Herald", "{0}", "Artifact", "{0}: Reveal a card from your hand.")
    private val ember = Cards.invent("Opal Ember", "{0}", "Artifact", "{0}: Put a +1/+1 counter on target creature.")
    private val press = Cards.invent("Opal Press", "{0}", "Artifact", "Sacrifice two creatures: You gain 1 life.")
    private val chime = Cards.invent("Opal Chime", "{0}", "Artifact", "{0}: You gain 1 life.")
    private val brand = Cards.invent("Opal Brand", "{0}", "Artifact", "{0}: Each opponent loses 4 life.")
    private val vial = Cards.invent("Opal Vial", "{0}", "Artifact", "{T}, Sacrifice this artifact: You gain 1 life.")
    private val forge = Cards.invent("Opal Forge", "{0}", "Artifact", "Sacrifice an artifact: You gain 1 life.")
    private val golem = Cards.invent("Opal Golem", "{0}", "Artifact Creature — Golem", "", "1/1")
    private val mourner = Cards.invent("Opal Mourner", "{0}", "Enchantment", "Whenever a creature you control dies, you gain 1 life.")
    private val kiln = Cards.invent("Opal Kiln", "{0}", "Artifact", "Discard a card: You gain 1 life.")
    private val cradle = Cards.invent("Opal Cradle", "{0}", "Artifact",
        "{T}: Create a 1/1 colorless Thopter artifact creature token with flying.\nWhenever a creature enters, you may untap this artifact.")
    private val banner = Cards.invent("Opal Banner", "{0}", "Enchantment", "Whenever a creature you control dies, put a +1/+1 counter on each creature you control.")
    private val phantom = Cards.invent("Opal Phantom", "{0}", "Creature — Spirit", "You may cast this card from your graveyard.", "1/1")
    private val lender = Cards.invent("Opal Lender", "{0}", "Artifact", "{0}: Until end of turn, target creature gains \"Sacrifice this creature: You gain 1 life.\"")
    private val nest = Cards.invent("Opal Nest", "{0}", "Artifact", "{0}: Create two 1/1 green Dog creature tokens.")
    private val spark = Cards.invent("Opal Spark", "{0}", "Artifact", "{0}: This artifact deals 3 damage divided as you choose among one, two, or three targets.")
    private val drums = Cards.invent("Opal Drums", "{0}", "Artifact",
        "{0}: Untap all creatures you control. After this main phase, there is an additional combat phase followed by an additional main phase. Activate only as a sorcery.")
    private val racer = Cards.invent("Opal Racer", "{0}", "Creature — Dog", "Haste", "1/1")
    private val gift = Cards.invent("Opal Gift", "{0}", "Artifact", "{0}: Target opponent creates a 1/1 colorless Spirit creature token.")
    private val tower = Cards.invent("Opal Tower", "{0}", "Artifact", "{33}: You gain 1 life.")
    private val spring = Cards.invent("Opal Spring", "{0}", "Artifact", "{0}: Untap all nonland permanents you control.")
    private val keener = Cards.invent("Opal Keener", "{0}", "Creature — Spirit", "Whenever another creature you control dies, you may gain 1 life.", "1/1")
    private val reaver = Cards.invent("Opal Reaver", "{0}", "Creature — Spirit", "Whenever another creature you control dies, you may draw a card.", "1/1")

    private val rouser = Cards.invent("Opal Rouser", "{0}", "Creature — Dog", "Haste\nWhenever this creature deals combat damage to a player, untap all nonland permanents you control.", "1/1")
    private val seer = Cards.invent("Opal Seer", "{0}", "Creature — Spirit", "Haste\nWhenever this creature deals combat damage to a player, draw a card.", "1/1")
    private val chanter = Cards.invent("Opal Chanter", "{0}", "Artifact", "{1}: You gain 1 life.")
    private val surge = Cards.invent("Opal Surge", "{X}", "Sorcery", "You gain X life.")
    private val wall = Cards.invent("Opal Wall", "{0}", "Creature — Wall", "Defender, haste", "0/4")
    private val shade = Cards.invent("Opal Shade", "{0}", "Creature — Spirit",
        "Persist (When this creature dies, if it had no -1/-1 counters on it, return it to the battlefield under its owner's control with a -1/-1 counter on it.)", "2/2")
    private val scales = Cards.invent("Opal Scales", "{0}", "Enchantment",
        "If one or more +1/+1 counters would be put on a creature you control, that many plus one +1/+1 counters are put on it instead.")
    private val grove = Cards.invent("Opal Grove", "{0}", "Enchantment",
        "If one or more +1/+1 counters would be put on a creature you control, twice that many +1/+1 counters are put on that creature instead.")
    private val marshal = Cards.invent("Opal Marshal", "{0}", "Enchantment",
        "Whenever a Golem you control dies, tap target creature.\nWhenever a Dog you control dies, untap target creature.")
    private val loaner = Cards.invent("Opal Loaner", "{0}", "Artifact",
        "{0}: Until end of turn, target creature gains \"{1}, Sacrifice this creature: You gain 1 life.\"")
    private val swarm = Cards.invent("Opal Swarm", "{0}", "Artifact", "{0}: Create twenty 1/1 green Dog creature tokens. Activate only as a sorcery.")
    private val cheer = Cards.invent("Opal Cheer", "{0}", "Enchantment", "Whenever a creature you control enters, you gain 1 life.")
    private val breeder = Cards.invent("Opal Breeder", "{0}", "Enchantment", "Whenever a Dog you control enters, you may create a 1/1 green Dog creature token.")
    private val ledger = Cards.invent("Opal Ledger", "{0}", "Enchantment", "Whenever you gain life, you may draw a card.")
    private val demand = Cards.invent("Opal Demand", "{0}", "Sorcery", "Target player discards a card.")
    private val crucible = Cards.invent("Opal Crucible", "{0}", "Artifact", "Sacrifice a creature: Add {C}.")
    private val tinker = Cards.invent("Opal Tinker", "{0}", "Artifact Creature — Construct", "Modular 1", "0/0")
    private val glider = Cards.invent("Opal Glider", "{0}", "Artifact Creature — Thopter", "Flying\nModular 1", "0/0")
    private val piper = Cards.invent("Opal Piper", "{0}", "Creature — Dog", "Whenever a creature you control dies, put a +1/+1 counter on each creature you control.", "1/1")
    private val carver = Cards.invent("Opal Carver", "{0}", "Creature — Dog", "Whenever a creature you control dies, create a 1/1 green Dog creature token.", "1/1")
    private val envoy = Cards.invent("Opal Envoy", "{1}", "Creature — Human", "Cascade", "1/1")

    private fun names(sim: DeviceSim, p: PlayerId): List<String> = sim.device(p).model.let { m ->
        m.engine.player(p).hand.map { Macros.nameOf(m, it) } }

    private fun onField(m: GameModel, name: String): ObjectId = m.engine.battlefield.first { Macros.nameOf(m, it) == name }

    private fun mainOf(sim: DeviceSim, p: PlayerId) = sim.server.state().engine.let {
        it.turn.active == p && it.turn.step == TurnStep.PrecombatMain && it.stack.isEmpty() && it.pending == null }

    /** A game where Alice holds every card of [needed] (the first seed that deals them), both kept, in Alice's turn 1. */
    private fun game(alice: List<String>, needed: List<String>, bob: List<String> = List(30) { pup }, hand: Int = alice.size - 3): DeviceSim {
        for (seed in 1L..200L) {
            val sim = DeviceSim(EngineGames(seed, alice to bob))
            sim.start(sim.alice, handSizes = mapOf(sim.alice to hand))
            val held = names(sim, sim.alice).toMutableList()
            if (!needed.all { held.remove(it) }) continue
            for (p in listOf(sim.alice, sim.bob)) { assertIs<GameDevice.Acted.Sent>(sim.device(p).act(sim.keep(p))); sim.settle() }
            assertTrue(mainOf(sim, sim.alice), "Alice's main")
            return sim
        }
        error("No seed deals $needed")
    }

    private fun cast(sim: DeviceSim, name: String) {
        val d = sim.device(sim.alice)
        val card = d.model.engine.player(sim.alice).hand.first { Macros.nameOf(d.model, it) == name }
        assertIs<GameDevice.Acted.Sent>(d.act(Input.Cast(sim.alice, card)), "cast $name: ${d.recentRecord(4)}")
        sim.settle()
        resolve(sim)
    }

    /** Alice presses Resolve over her spells, abilities and triggers where her device doesn't pass by itself, answering her own
     * "you may" yes; Bob answers his question. */
    private fun resolve(sim: DeviceSim) {
        val d = sim.device(sim.alice)
        repeat(20) {
            bobAnswers(sim)
            while (asked(sim) != null) says(sim)
            // Her own "you may untap" answered yes
            (d.model.engine.pending?.decision as? Decision.May)?.takeIf { it.player == sim.alice }?.let { may ->
                assertIs<GameDevice.Acted.Sent>(d.act(Input.Answer(may.id, Answer.YesNo(true))), "may: ${d.status} ${d.recentRecord(5)}"); sim.settle(); return@repeat }
            val st = d.model.engine
            if (st.stack.isEmpty() || st.pending != null || st.priority.holder != sim.alice || d.status != GameDevice.Status.YourMove) return
            assertIs<GameDevice.Acted.Sent>(d.act(Input.PassPriority(sim.alice)), "pass: ${d.recentRecord(5)}")
            sim.settle()
        }
    }

    /** What Alice is asked about her recording now. */
    private fun asked(sim: DeviceSim): MacroAsk? = sim.device(sim.alice).macroShown()?.recording?.takeIf { !it.reviewing }?.ask

    /** The readings offered for what she is asked about. */
    private fun readings(sim: DeviceSim): List<List<Qualifier>> = assertNotNull(sim.device(sim.alice).macroShown()?.recording).let { draft ->
        val ask = assertNotNull(draft.ask, "asked: ${sim.device(sim.alice).recentRecord(5)}")
        draft.steps[ask.step].picks.single { it.slots == ask.slots }.readings }

    /** Alice says what she means by the choice she is asked about: the reading said as [meaning]. */
    private fun says(sim: DeviceSim, meaning: String? = this.meaning) {
        val d = sim.device(sim.alice)
        val ask = assertNotNull(asked(sim))
        val said = readings(sim).let { all -> if (meaning == null) all.first() else assertNotNull(all.firstOrNull { Macros.label(it) == meaning }, "$meaning in ${all.map(Macros::label)}") }
        assertTrue(d.macro(MacroCommand.SetQualifier(ask.step, ask.slots, said)), "${d.recentRecord(5)}")
        sim.settle()
    }

    /** What Alice means where she is asked as a test plays on (null: the reading offered first). */
    private var meaning: String? = null

    /** The words Alice's band has for her repeat ended. */
    private fun ended(sim: DeviceSim): String? = sim.device(sim.alice).macroShown()?.run?.let { Macros.ended(it, sim.alice) { _ -> "Bob" } }

    /** The review's reason why the repeat asked for couldn't begin, as Alice reads it. */
    private fun refused(sim: DeviceSim): String? = sim.device(sim.alice).macroShown()?.recording?.refused?.let { Macros.why(it, sim.alice) { _ -> "Bob" } }

    /** Alice's answers in her flows: the Revenant to sacrifice or target, the suggested payment. */
    private fun answers(sim: DeviceSim, target: String = "Opal Revenant"): (GameModel) -> Input? = { m ->
        val d = m.engine.pending?.decision
        fun named(id: ObjectId) = Macros.nameOf(m, id).startsWith(target)
        if (d == null || d.player != sim.alice || d is Decision.Random) null else when (d) {
            is Decision.ChooseObjects -> Input.Answer(d.id, Answer.Objects(listOf(d.options.first(::named))))
            is Decision.Targets -> Input.Answer(d.id, Answer.Targets(listOf(d.options.filterIsInstance<TargetRef.Object>().first { named(it.id) })))
            is Decision.ManaPayment -> Input.Answer(d.id, Answer.ManaPayment(d.suggestion))
            else -> null
        }
    }

    private fun activate(sim: DeviceSim, source: String, follow: (GameModel) -> Input?) {
        use(sim, source, follow = follow)
        // A question that comes once the ability is on the Stack (the order of triggers)
        val d = sim.device(sim.alice)
        follow(d.model)?.let { assertIs<GameDevice.Acted.Sent>(d.act(it, follow = follow), "$it: ${d.recentRecord(5)}"); sim.settle() }
        resolve(sim)
    }

    /** Alice activates [source]'s ability and presses nothing more ([only]: whose devices go on then). */
    private fun use(sim: DeviceSim, source: String, only: List<PlayerId> = listOf(sim.alice, sim.bob), follow: (GameModel) -> Input?) {
        val d = sim.device(sim.alice)
        val s = d.model.engine
        val id = onField(d.model, source)
        val input = Engine.options(s, sim.alice, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().first { it.source == id }
        assertIs<GameDevice.Acted.Sent>(d.act(input, follow = follow), "activate $source")
        sim.settle(only = only)
    }

    private fun life(sim: DeviceSim, p: PlayerId) = sim.server.state().engine.player(p).life

    /** [p]'s device shown up to the head, confirming the other player's assumptions about them on the way. */
    private fun catchUp(sim: DeviceSim, p: PlayerId) {
        val d = sim.device(p)
        repeat(50) {
            if (!d.session.behind) return
            if (d.status == GameDevice.Status.CatchUp) d.play()
            (d.status as? GameDevice.Status.Stopped)?.let { d.act(it.assumed) } ?: d.playToStop()
            sim.settle()
        }
    }

    /** Bob's device waits for him wherever he could pass, so Alice's assumes his pass only where her own setting says so. */
    private fun bobInControl(sim: DeviceSim) {
        val bobs = sim.device(sim.bob)
        bobs.settings(bobs.settings.copy(mode = ResponseMode.FullControl)); sim.settle()
        assertEquals(ResponseMode.FullControl, sim.device(sim.alice).opponentMode)
    }

    /** Bob passes by hand where he stands, his device again by itself from there on. */
    private fun bobPasses(sim: DeviceSim) {
        val bobs = sim.device(sim.bob)
        bobs.settings(bobs.settings.copy(mode = ResponseMode.AutoSkip)); sim.settle()
        catchUp(sim, sim.bob)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PassPriority(sim.bob)), "${bobs.status} ${bobs.recentRecord(5)}"); sim.settle()
        catchUp(sim, sim.alice)
    }

    /** Bob answers his Witness's "you may gain 1 life" yes with Remember on, when it is asked. */
    private fun bobAnswers(sim: DeviceSim) {
        val bobs = sim.device(sim.bob)
        val asked = (bobs.model.engine.pending?.decision as? Decision.May)?.takeIf { it.player == sim.bob } ?: return
        val entry = assertNotNull(Autoplays.entry(bobs.model, asked, Answer.YesNo(true)))
        bobs.settings(bobs.settings.copy(autoplay = bobs.settings.autoplay.with(entry)))
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Answer(asked.id, Answer.YesNo(true))))
        sim.settle()
        catchUp(sim, sim.alice)
        sim.settle()
    }

    /** The persist loop's game: Alice casts the Revenant, the Altar, the Mender and [wells] Wells, then records one round:
     * the Altar sacrificing the Revenant (it persists back with a -1/-1 counter), the Mender removing the counter. */
    private fun recorded(wells: Int, bob: List<String> = List(30) { pup }, beforeRecording: (DeviceSim) -> Unit = {}): DeviceSim {
        // A Cub beside the Revenant makes the Altar's sacrifice a choice
        val cards = listOf(revenant, altar, mender, pup) + List(wells) { well }
        val sim = game(cards + List(8) { pup }, cards, bob)
        for (name in cards) cast(sim, name)
        beforeRecording(sim)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(6)}")
        activate(sim, altar, answers(sim))
        bobAnswers(sim)
        assertTrue(mainOf(sim, sim.alice), "back at Alice's main after the Altar: stack ${sim.server.state().engine.stack}, " +
            "priority ${sim.server.state().engine.priority}, ${alices.status}, ${alices.recentRecord(8)}")
        activate(sim, mender, answers(sim))
        bobAnswers(sim)
        assertTrue(mainOf(sim, sim.alice), "back at Alice's main after the Mender")
        assertTrue(alices.macro(MacroCommand.StopRecording), "${alices.recentRecord(6)}")
        assertNull(alices.macroShown()?.recording?.ask)
        return sim
    }

    // STK-246, STK-247, STK-249, STK-266, CR 733.2a, CR 400.7 (owner, 2026-12-23): the recorded round's steps; a card with no other copy to choose
    // beside it is "Exactly this one" with no question (the Revenant's card followed through its persist return), the payment
    // "Anything that fits"
    @Test
    fun aCardWithNoOtherCopyIsNotAskedAbout() {
        val sim = recorded(wells = 2)
        val draft = assertNotNull(sim.device(sim.alice).macroShown()?.recording)
        assertTrue(draft.reviewing)
        val kinds = draft.steps.map { it.kind }
        assertEquals("Activate", kinds.first())
        assertTrue("ChooseObjects" in kinds && "Targets" in kinds, "$kinds")
        val objects = draft.steps.flatMap { it.slots }
        assertTrue(objects.isNotEmpty() && objects.all { it.qualifier is Qualifier.ThisExact }, "${objects.map { "${it.name} ${it.qualifier}" }}")
        // CR 400.7: the Revenant sacrificed and the one targeted after its return are two objects of one card
        val revenants = objects.filter { it.name == revenant }.map { it.recorded as ObjectId.Card }
        assertEquals(2, revenants.size)
        assertEquals(revenants[0].card, revenants[1].card)
        assertTrue(revenants[0] != revenants[1])
        // The Cub beside it at the sacrifice is another card, not another way to mean the Revenant
        assertTrue(objects.none { it.asks }, "${objects.filter { it.asks }}")
        draft.steps.firstOrNull { it.kind == "ManaPayment" }?.let { assertEquals(Qualifier.AnyFits, it.answer) }
        // STK-249: a step says what it does; a pass what it lets happen
        assertTrue("Pass: ${altar}'s ability resolves" in draft.steps.map { it.text }, "${draft.steps.map { it.text }}")
        assertTrue("Choose a target for $mender" in draft.steps.map { it.text }, "${draft.steps.map { it.text }}")
    }

    /** Alice sacrifices exactly [ids] to [source]'s ability, and it resolves. */
    private fun sacrifices(sim: DeviceSim, source: String, ids: List<ObjectId>) = activate(sim, source, sacrificing(sim, ids))

    private fun sacrificing(sim: DeviceSim, ids: List<ObjectId>): (GameModel) -> Input? = { m ->
        (m.engine.pending?.decision as? Decision.ChooseObjects)?.takeIf { it.player == sim.alice }?.let { Input.Answer(it.id, Answer.Objects(ids)) } }

    /** Alice's creatures named [name], the one that entered first first. */
    private fun byAge(sim: DeviceSim, name: String): List<ObjectId> = sim.device(sim.alice).model.let { m ->
        m.engine.battlefield.filter { Macros.nameOf(m, it) == name && m.engine.obj(it)?.owner == sim.alice }.sortedBy { m.engine.obj(it)!!.timestamp } }

    // STK-247, STK-248, STK-268 (owner, 2026-12-23: "this token exactly, kth newest copy, pth oldest copy, the system should ask what you mean ...
    // as you are making the choice"): the Thopter sacrificed is asked about as it is chosen, before the game goes on; her device
    // makes nothing by itself until she says, and what she says is the step's meaning
    @Test
    fun aChoiceMeantInSeveralWaysIsAskedAboutAsItIsMade() {
        val cards = listOf(station, recycler, crane, trinket, well)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, station, answers(sim, trinket))
        assertNull(asked(sim), "the Trinket has no other copy")
        use(sim, station, only = listOf(sim.alice), follow = answers(sim, "Thopter"))
        val ask = assertNotNull(asked(sim))
        val step = assertNotNull(alices.macroShown()?.recording).steps[ask.step]
        assertEquals("ChooseObjects", step.kind)
        val name = step.slots.single().name
        assertEquals(listOf("The newest", "The oldest", "Exactly this one", "Any $name", "Anything that fits"), readings(sim).map(Macros::label).drop(1))
        assertTrue(Macros.label(readings(sim).first()).startsWith("Made this round, by step "), "${readings(sim).map(Macros::label)}")
        // Her device makes nothing for her: the ability and the trigger of its cost wait on the Stack, the priority hers
        sim.server.state().engine.let { held -> assertEquals(2 to sim.alice, held.stack.size to held.priority.holder) }
        assertNull(sim.server.line().last().assumed)
        assertTrue(!alices.ownStepNext && !alices.ownStepHeld)
        // What Bob's device makes at his table goes on, the question stays
        sim.settle()
        assertEquals(ask, asked(sim))
        // Not a way to mean it
        assertTrue(!alices.macro(MacroCommand.SetQualifier(ask.step, ask.slots, listOf(Qualifier.Newest(3, name)))))
        assertEquals(ask, asked(sim))
        says(sim, "The newest")
        assertNull(asked(sim))
        resolve(sim)
        assertTrue(mainOf(sim, sim.alice))
        assertEquals(Qualifier.Newest(1, name), assertNotNull(alices.macroShown()?.recording).steps[ask.step].slots.single().qualifier)
    }

    // STK-247, STK-267 (owner, 2026-12-23: "kth newest copy, pth oldest copy"): the middle one of three Cubs, unlike the others by its counter,
    // sacrificed: the 2nd newest or the 2nd oldest of those there in each later round; with only one left there is none, and the
    // repeat says so
    @Test
    fun theKthNewestAndThePthOldestCopy() {
        for ((word, left) in listOf("The 2nd newest" to 1, "The 2nd oldest" to 0)) {
            val cards = listOf(altar, ember, revenant, pup, pup, pup)
            val sim = game(cards + List(6) { pup }, cards)
            for (name in cards) cast(sim, name)
            val cubs = byAge(sim, pup)
            assertEquals(3, cubs.size)
            activate(sim, ember) { m -> (m.engine.pending?.decision as? Decision.Targets)?.takeIf { it.player == sim.alice }?.let {
                Input.Answer(it.id, Answer.Targets(listOf(TargetRef.Object(cubs[1])))) } }
            val alices = sim.device(sim.alice)
            assertTrue(alices.macro(MacroCommand.Record))
            meaning = word
            sacrifices(sim, altar, listOf(cubs[1]))
            val step = assertNotNull(alices.macroShown()?.recording).steps.indexOfFirst { it.kind == "ChooseObjects" }
            assertEquals(3, assertNotNull(alices.macroShown()?.recording).steps[step].picks.single().copies)
            assertTrue(alices.macro(MacroCommand.StopRecording))
            val life = life(sim, sim.alice)
            assertTrue(alices.macro(MacroCommand.Repeat(5)), "${alices.recentRecord(5)}")
            sim.settle()
            assertEquals(life + 1, life(sim, sim.alice))
            assertEquals(listOf(listOf(cubs[0], cubs[2])[left]), byAge(sim, pup), word)
            assertEquals("Stopped after 1 of 5: step ${step + 1}, there is no ${word.removePrefix("The ")} $pup to choose", ended(sim))
        }
    }

    // STK-247, STK-267, SYS-208 (owner, 2026-12-23): copies the rules can't tell apart: whichever is taken, it is the newest and the oldest of them
    @Test
    fun copiesAlikeInEverythingCountAsTheNewestAndTheOldest() {
        val cards = listOf(altar, pup, pup, pup)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val cubs = byAge(sim, pup)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        use(sim, altar, follow = sacrificing(sim, listOf(cubs[1])))
        assertEquals(listOf("The newest", "The oldest", "Exactly this one", "Any $pup", "Anything that fits"), readings(sim).map(Macros::label))
    }

    // STK-247 (owner, 2026-12-23): objects of one name chosen together are asked about once, and chosen together in each later round
    @Test
    fun objectsChosenTogetherAreAskedAboutOnce() {
        val cards = listOf(press) + List(6) { pup }
        val sim = game(cards + List(6) { pup }, cards)
        for (name in cards) cast(sim, name)
        val cubs = byAge(sim, pup)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        meaning = "The 2 newest"
        sacrifices(sim, press, cubs.takeLast(2))
        val pick = assertNotNull(alices.macroShown()?.recording).steps.flatMap { it.picks }.single { it.asks }
        assertEquals(listOf(0, 1), pick.slots)
        assertEquals(6, pick.copies)
        assertEquals(listOf("The 2 newest", "The 2 oldest", "Exactly these 2", "Any 2 named $pup", "Any 2 that fit"), pick.readings.map(Macros::label))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val life = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(1)), "${alices.recentRecord(5)}")
        sim.settle()
        assertEquals(life + 1, life(sim, sim.alice))
        assertEquals(cubs.take(2), byAge(sim, pup))
    }

    // STK-246, STK-247, STK-268 (owner, 2026-12-23): a choice undone while recording takes its answer with it: the choice made in its place is asked about
    // anew, however the step is numbered; one left to answer at Stop recording is asked before the macro can be repeated
    @Test
    fun anUndoneChoiceIsAskedAboutAgain() {
        val cards = listOf(altar, pup, pup, pup)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val cubs = byAge(sim, pup)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        meaning = "Any $pup"
        sacrifices(sim, altar, listOf(cubs[0]))
        val step = assertNotNull(alices.macroShown()?.recording).steps.indexOfFirst { it.kind == "ChooseObjects" }
        assertEquals(Qualifier.Named(pup), assertNotNull(alices.macroShown()?.recording).steps[step].slots.single().qualifier)
        // The very same choice too: undone, it is no longer the one she said it of
        for (cub in listOf(cubs[0], cubs[2])) {
            assertIs<GameDevice.Undo.Free>(alices.undo())
            sim.settle()
            assertTrue(assertNotNull(alices.macroShown()?.recording).steps.isEmpty())
            use(sim, altar, follow = sacrificing(sim, listOf(cub)))
            assertEquals(step, assertNotNull(asked(sim), "${alices.recentRecord(5)}").step)
        }
        // Stop recording is never refused: the question goes with it to the review
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val review = assertNotNull(alices.macroShown()?.recording)
        assertTrue(review.reviewing)
        val ask = assertNotNull(review.ask)
        assertTrue(!alices.macro(MacroCommand.Repeat(1)), "not before she says what she means")
        assertTrue(alices.macro(MacroCommand.SetQualifier(ask.step, ask.slots, listOf(Qualifier.Oldest(1, pup)))))
        assertNull(assertNotNull(alices.macroShown()?.recording).ask)
        assertEquals(Qualifier.Oldest(1, pup), draft(sim)[step].slots.single().qualifier)
    }

    // STK-246, STK-275 (owner, 2026-12-23): the game loaded again while recording (a lost connection): the recording goes on where it was, though the
    // loaded line begins after its start, and the review stays open
    @Test
    fun theRecordingGoesOnInAGameLoadedAgain() {
        val whole = draft(recorded(wells = 2)).map { it.text }
        val cards = listOf(revenant, altar, mender, pup, well, well)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        fun loadedAgain() { val old = sim.device(sim.alice); sim.load(sim.alice).carryMacros(old); sim.settle() }
        assertTrue(sim.device(sim.alice).macro(MacroCommand.Record))
        activate(sim, altar, answers(sim))
        val start = sim.device(sim.alice).session.events.size
        loadedAgain()
        assertTrue(sim.device(sim.alice).session.events.size < start, "the line loaded begins later")
        activate(sim, mender, answers(sim))
        assertTrue(sim.device(sim.alice).macro(MacroCommand.StopRecording))
        assertEquals(whole, draft(sim).map { it.text })
        loadedAgain()
        assertEquals(whole, draft(sim).map { it.text })
        assertTrue(sim.device(sim.alice).macro(MacroCommand.Repeat(1)), "${sim.device(sim.alice).recentRecord(5)}")
    }

    // STK-246, STK-275 (owner, 2026-12-23): why nothing came of a recording is told: nothing done in it, its start taken back, a round of more steps
    // than a macro holds (told while it is recorded too, never cut short)
    @Test
    fun aRecordingThatCameToNothingSaysWhy() {
        val cards = listOf(chime, altar, pup)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        fun told() = assertNotNull(alices.macroShown()?.notice).let { Macros.said(it, sim.alice) { _ -> "Bob" } }
        assertTrue(alices.macro(MacroCommand.Record))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals("Nothing recorded: you did nothing in between", told())
        assertTrue(alices.macro(MacroCommand.StopRun), "closed")
        assertNull(alices.macroShown())

        activate(sim, chime) { null }
        assertTrue(alices.macro(MacroCommand.Record))
        assertIs<GameDevice.Undo.Free>(alices.undo())
        sim.settle()
        assertEquals("Recording ended: the point it began at was taken back", told())
        assertNull(alices.macroShown()?.recording)

        assertTrue(alices.macro(MacroCommand.Record))
        assertNull(alices.macroShown()?.notice, "a new recording closes it")
        repeat(Macros.MAX_STEPS / 2) { activate(sim, chime) { null } }
        assertTrue(!assertNotNull(alices.macroShown()?.recording).tooLong)
        activate(sim, chime) { null }
        assertTrue(assertNotNull(alices.macroShown()?.recording).tooLong)
        assertEquals(Macros.MAX_STEPS, assertNotNull(alices.macroShown()?.recording).steps.size)
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals("Nothing recorded: the round is too long (a macro holds at most 64 steps)", told())
        assertTrue(alices.settings.macros.isEmpty())
    }

    // STK-275, SYS-077 (owner, 2026-12-23): a recording begun just after Bob's pass as Alice's device assumed it: his own pass, crossing it on the wire, takes
    // that event's place, the board the same, and the recording goes on from there
    @Test
    fun theRecordingGoesOnWhenBobsOwnPassTakesThePlaceOfItsStart() {
        val sim = game(listOf(chime) + List(9) { pup }, listOf(chime))
        cast(sim, chime)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        // Her phone passes on it itself, then assumes Bob's pass
        use(sim, chime, only = emptyList()) { null }
        assertEquals(sim.bob, alices.model.engine.priority.holder, "${alices.recentRecord(5)}")
        sim.flush(sim.alice)
        alices.advance(sim.now)
        val assumed = assertNotNull(alices.session.pending.lastOrNull()?.takeIf { it.assumed?.assumedBy == sim.alice }, "Bob's pass, assumed: ${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(5)}")
        sim.deliver(sim.bob)
        bobs.playToStop()
        bobs.advance(sim.now)
        sim.flush(sim.bob)
        sim.deliver(sim.alice)
        assertEquals(sim.server.line().last { it.author == sim.bob.value }.id, alices.adoptedAs(assumed.id), "his own pass in its place")
        sim.settle()
        assertNotNull(alices.macroShown()?.recording, "${alices.macroShown()?.notice}")
        activate(sim, chime) { null }
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals(listOf("Activate", "Pass"), draft(sim).map { it.kind })
        assertTrue(alices.macro(MacroCommand.Repeat(2)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 2 times", ended(sim))
    }

    // STK-251, STK-248, STK-252, HIS-280, CR 733.2a, CR 400.7 (spec points 6, 10): repeated to the end: each round sacrifices the same Revenant card and removes
    // its counter; every event carries the repeat's mark, the last one "Repeated 3 times"
    @Test
    fun repeatedToTheEnd() {
        val sim = recorded(wells = 4)
        val alices = sim.device(sim.alice)
        val before = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${alices.recentRecord(6)}")
        sim.settle()
        assertEquals(before + 3, life(sim, sim.alice))
        val marked = sim.server.line().filter { it.macro != null }
        assertTrue(marked.isNotEmpty())
        assertEquals(setOf(1, 2, 3), marked.map { it.macro!!.round }.toSet())
        assertEquals(MacroEnd.Done, marked.last().macro!!.end)
        assertEquals("Repeated 3 times", Macros.ended(marked.last().macro!!, sim.bob) { _ -> "Alice" })
        assertEquals(1, sim.device(sim.alice).settings.macros.size, "saved for the game")
        assertNull(alices.macroShown()?.recording)
        assertEquals("Repeated 3 times", ended(sim))
        assertTrue(sim.leaks.isEmpty(), "${sim.leaks}")
    }

    // STK-251, STK-252, HIS-280, spec point 6: stopped by a changed state: the Wells run out, so the round after the last payable one isn't made; the
    // round before it says why on its last event ("Stopped after 2 of 10: step …, not enough mana for Opal Mender's ability")
    @Test
    fun stoppedWhenTheCostCanNoLongerBePaid() {
        // One Well pays the recorded round; two more pay two rounds
        val sim = recorded(wells = 3)
        val alices = sim.device(sim.alice)
        val before = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(10)))
        sim.settle()
        assertEquals(before + 2, life(sim, sim.alice))
        val last = sim.server.line().last { it.macro != null }.macro!!
        val ended = assertNotNull(Macros.ended(last, sim.bob) { _ -> "Alice" })
        assertTrue(ended.startsWith("Stopped after 2 of 10: step ") && ended.endsWith(", not enough mana for $mender's ability"), ended)
        assertEquals(ended, ended(sim))
    }

    // STK-272, STK-246, STK-252 (owner, 2026-12-23): a pass is a step where she could have done something else. In the last round these Vials allow she can't, her
    // hand empty, so the pass there is one the game would make: it is that step still, and no other is made for it, which would move the turn on
    @Test
    fun aPassForcedOnlyInALaterRoundIsStillItsStep() {
        val cards = List(4) { vial }
        val sim = game(cards + List(2) { pup }, cards, hand = 4)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        meaning = "Any $vial"
        activate(sim, vial) { null }
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals(listOf("Activate", "Pass"), draft(sim).map { it.kind })
        val life = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(10)), "${refused(sim)}")
        sim.settle()
        assertEquals(life + 3, life(sim, sim.alice))
        assertTrue(mainOf(sim, sim.alice), "the turn stays where it was: ${sim.server.state().engine.turn}")
        assertEquals("Stopped after 3 of 10: step 1, there is no $vial to choose", ended(sim))
        // The last round's pass was one the game would make
        val last = sim.server.line().first { e -> e.macro?.round == 3 && e.engine?.steps.orEmpty().any { it.input is Input.Activate } }
        val m = sim.server.stateAt(last.parentId).copy()
        for (step in assertNotNull(last.engine).steps) {
            m.changing()
            step.changes.forEach { m.engine.apply(it) }
            if (step.input is Input.Activate) break
        }
        assertTrue(Stops.forcedPass(m, sim.alice))
    }

    // STK-272, STK-246 (owner, 2026-12-23): the other way round: with nothing in her hand and no creature for the Altar, the game passes over her Cradle's ability
    // for her as she records (no step). In the later rounds a Thopter is there to sacrifice, so she could do something else at that pass:
    // it is made all the same, and the Cradle's trigger is passed over too before its "you may"
    @Test
    fun aPassForcedInTheRecordedRoundIsMadeInEveryRound() {
        val cards = listOf(altar, cradle)
        val sim = game(cards + List(3) { pup }, cards, hand = 2)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        fun thopters() = sim.server.state().let { m -> m.engine.battlefield.count { Macros.nameOf(m, it).startsWith("Thopter") } }
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, cradle) { null }
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals(listOf("Activate", "Pass", "May"), draft(sim).map { it.kind }, "the pass over the trigger only")
        assertEquals(1, thopters())
        assertTrue(alices.macro(MacroCommand.Repeat(2)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 2 times", ended(sim))
        assertEquals(3, thopters())
        assertTrue(mainOf(sim, sim.alice), "the turn stays where it was: ${sim.server.state().engine.turn}")
    }

    // STK-272, STK-251, CR 117.4 (owner, 2026-12-23): the recorded round sacrificed a creature, whose dying triggered; the later ones sacrifice another artifact and nothing
    // triggers: the pass that let the trigger resolve is left out, so the next one lets the ability resolve and the turn doesn't move on
    @Test
    fun aPassOverATriggerThatDoesNotComeIsLeftOut() {
        val cards = listOf(trinket, trinket, golem, mourner, forge)
        val sim = game(cards + List(7) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        val before = life(sim, sim.alice)
        activate(sim, forge, answers(sim, golem))
        assertEquals(before + 2, life(sim, sim.alice), "the ability and the trigger")
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals(listOf("Activate", "ChooseObjects", "Pass", "Pass"), draft(sim).map { it.kind })
        assertTrue(alices.macro(MacroCommand.SetQualifier(1, listOf(0), listOf(Qualifier.AnyFits))))
        assertTrue(alices.macro(MacroCommand.Repeat(2)), "${refused(sim)}")
        sim.settle()
        assertEquals(before + 4, life(sim, sim.alice))
        assertTrue(sim.server.state().let { m -> m.engine.battlefield.none { Macros.nameOf(m, it) == trinket } }, "a Trinket a round")
        assertTrue(mainOf(sim, sim.alice), "the turn stays where it was: ${sim.server.state().engine.turn}")
        assertEquals("Repeated 2 times", ended(sim))
    }

    // STK-272 (owner, 2026-12-23): a recording begun with her ability on the Stack passes over it first; repeated with nothing there, that pass
    // is left out rather than moving the turn on
    @Test
    fun aPassWithNothingToLetResolveIsLeftOut() {
        val sim = game(listOf(chime) + List(9) { pup }, listOf(chime))
        cast(sim, chime)
        val alices = sim.device(sim.alice)
        alices.settings(alices.settings.copy(mode = ResponseMode.FullControl))
        sim.settle()
        use(sim, chime) { null }
        assertTrue(alices.macro(MacroCommand.Record))
        resolve(sim)
        use(sim, chime) { null }
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals(listOf("Pass", "Activate"), draft(sim).map { it.kind })
        resolve(sim)
        assertTrue(mainOf(sim, sim.alice))
        val life = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(2)), "${refused(sim)}")
        sim.settle()
        // Each round ends as the recorded one did, its ability on the Stack: the second round's pass let the first one's resolve
        assertEquals("Repeated 2 times", ended(sim))
        assertEquals(life + 1, life(sim, sim.alice))
        assertEquals(1, sim.server.state().engine.stack.size)
        resolve(sim)
        assertEquals(life + 2, life(sim, sim.alice))
        assertTrue(mainOf(sim, sim.alice), "the turn stays where it was: ${sim.server.state().engine.turn}")
    }

    // STK-272, STK-269 (owner, 2026-12-23): a round none of whose steps has anything to do now isn't one repeated: here all it did was to pass over her ability
    @Test
    fun aRoundWithNothingToDoDoesNotBegin() {
        val sim = game(listOf(chime) + List(9) { pup }, listOf(chime))
        cast(sim, chime)
        val alices = sim.device(sim.alice)
        alices.settings(alices.settings.copy(mode = ResponseMode.FullControl))
        sim.settle()
        use(sim, chime) { null }
        assertTrue(alices.macro(MacroCommand.Record))
        resolve(sim)
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals(listOf("Pass"), draft(sim).map { it.kind })
        assertTrue(mainOf(sim, sim.alice))
        val head = sim.server.head
        assertTrue(!alices.macro(MacroCommand.Repeat(10)))
        assertEquals("step 1, “${draft(sim).single().text}” isn't possible", refused(sim))
        sim.settle()
        assertEquals(head, sim.server.head, "nothing made")
        // Nor with another ability she has passed over, only Bob still to pass: his pass is no round of hers
        alices.settings(alices.settings.assuming(AssumeResolves.Never))
        bobInControl(sim)
        use(sim, chime) { null }
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice)), "${alices.recentRecord(5)}")
        sim.settle(only = listOf(sim.alice))
        alices.settings(alices.settings.assuming(AssumeResolves.Always))
        assertEquals(1, alices.model.engine.stack.size, "${alices.status}")
        assertTrue(!alices.macro(MacroCommand.Repeat(10)))
        assertEquals("step 1, “${draft(sim).single().text}” isn't possible", refused(sim))
    }

    // STK-272, STK-246, CR 117.4 (owner, 2026-12-23): the recording begun while Bob was still to pass over the upper of two triggers: the game passed over the lower one for her, so her
    // first step was made with nothing on the Stack. A round that begins there again lets both resolve first
    @Test
    fun whatLayOnTheStackAsTheRecordingBeganResolvesFirst() {
        val cards = listOf(crucible, revenant, mourner, freeMender)
        val sim = game(cards + List(2) { pup }, cards, hand = cards.size)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        alices.settings(alices.settings.assuming(AssumeResolves.Never))
        fun sacrifice() {
            bobInControl(sim)
            val order = resolvingFirst(sim, mourner) { null }
            use(sim, crucible, only = listOf(sim.alice), follow = order)
            order(alices.model)?.let { assertIs<GameDevice.Acted.Sent>(alices.act(it), "${alices.recentRecord(5)}"); sim.settle(only = listOf(sim.alice)) }
            assertEquals(2, alices.model.engine.stack.size, "her triggers, Bob to pass: ${alices.status} ${alices.recentRecord(5)}")
        }
        sacrifice()
        assertTrue(alices.macro(MacroCommand.Record))
        bobPasses(sim)
        assertTrue(mainOf(sim, sim.alice), "${alices.status} ${alices.recentRecord(5)}")
        activate(sim, freeMender, answers(sim))
        sacrifice()
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals("Activate" to -1, draft(sim).first().let { it.kind to it.before }, "${draft(sim).map { it.text }}")
        val life = life(sim, sim.alice)
        alices.settings(alices.settings.assuming(AssumeResolves.Always))
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 3 times", ended(sim))
        assertTrue(mainOf(sim, sim.alice), "${alices.status} ${alices.recentRecord(5)}")
        assertEquals(life + 4, life(sim, sim.alice), "the recorded round's Mourner and three more")
        assertEquals(1, byAge(sim, revenant).size)
    }

    // STK-252, HIS-280 (owner, 2026-12-23): Bob reads why her repeat stopped too, so a card he couldn't see as she chose it (here in her hand) isn't
    // named in it
    @Test
    fun aCardChosenInTheHandIsNotNamedInTheReason() {
        val cards = listOf(kiln, pup, pup, pup, trinket, trinket)
        val sim = game(cards + List(6) { well }, cards)
        cast(sim, kiln)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        meaning = "Any $pup"
        activate(sim, kiln, answers(sim, pup))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        // The very card discarded: it lies in her graveyard now
        fun means(way: String) = draft(sim)[1].picks.single().let { pick ->
            assertTrue(alices.macro(MacroCommand.SetQualifier(1, pick.slots, pick.readings.single { Macros.label(it) == way })), way) }
        means("Exactly this one")
        assertTrue(!alices.macro(MacroCommand.Repeat(10)))
        assertEquals("step 2, the card can't be chosen", refused(sim))
        means("Any $pup")
        assertTrue(alices.macro(MacroCommand.Repeat(10)), "${refused(sim)}")
        sim.settle()
        assertEquals("Stopped after 2 of 10: step 2, there is no such card to choose", ended(sim))
        assertEquals(ended(sim), Macros.ended(sim.server.line().last { it.macro != null }.macro!!, sim.bob) { _ -> "Alice" })
    }

    // HIS-281, STK-250, spec point 8: Undo takes back the whole repeat as one step, to just before its first round
    @Test
    fun undoTakesBackTheWholeRepeat() {
        val sim = recorded(wells = 4)
        val alices = sim.device(sim.alice)
        val start = sim.server.head
        val before = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${alices.recentRecord(6)}")
        sim.settle()
        assertEquals(before + 3, life(sim, sim.alice))
        assertEquals(start, alices.undoTarget())
        assertIs<GameDevice.Undo.Free>(alices.undo())
        sim.settle()
        assertEquals(start, sim.server.head)
        assertEquals(before, life(sim, sim.alice))
        // STK-250: repeated again from the saved macros on the line the undo left due (its first event starts it, reshuffling)
        assertTrue(alices.macro(MacroCommand.RepeatSaved(alices.settings.macros.single().id, 2)), "${alices.recentRecord(4)}")
        sim.settle()
        assertEquals(before + 2, life(sim, sim.alice))
        assertEquals(MacroEnd.Done, sim.server.line().last { it.macro != null }.macro!!.end)
    }

    // HIS-281 (owner, 2026-12-23): Undo while the repeat's events are still on their way takes back the whole of it, as after: with none, some or
    // all of them on the server, and with rounds still to make (no more are made)
    @Test
    fun undoWhileTheRepeatIsStillBeingSent() {
        for (taken in listOf(0, 1, 3)) {
            val cards = listOf(revenant, altar, freeMender)
            val sim = game(cards + List(10) { pup }, cards)
            for (name in cards) cast(sim, name)
            val alices = sim.device(sim.alice)
            assertTrue(alices.macro(MacroCommand.Record))
            activate(sim, altar, answers(sim))
            activate(sim, freeMender, answers(sim))
            assertTrue(alices.macro(MacroCommand.StopRecording))
            val start = sim.server.head
            val before = life(sim, sim.alice)
            assertTrue(alices.macro(MacroCommand.Repeat(100)), "${alices.recentRecord(5)}")
            alices.advance(sim.now)
            repeat(taken) { sim.flush(sim.alice); sim.deliver(sim.alice, 1) }
            assertTrue(alices.session.pending.isNotEmpty(), "events on their way")
            val undo = alices.undoTap()
            assertTrue(undo is GameDevice.Undo.Free || undo is GameDevice.Undo.Queued, "$undo ${alices.recentRecord(5)}")
            sim.settle(rounds = 200)
            assertEquals(start, sim.server.head, "all of it taken back ($taken taken by the server)")
            assertEquals(before, life(sim, sim.alice))
            assertTrue(alices.model.engine.player(sim.alice).life == before && !alices.needsReload)
            assertNull(alices.macroShown()?.run?.takeIf { it.ended == null }, "no more rounds")
            assertNull(ended(sim), "nothing of it left to tell of")
        }
    }

    // STK-252, HIS-280 (owner, 2026-12-23): a repeat stopped by hand, or by another action of hers, after some rounds: the game log and her band
    // say so, each player reads it from their side
    @Test
    fun stoppedByHandOrByAnotherAction() {
        for (acts in listOf(false, true)) {
            val cards = listOf(revenant, altar, freeMender, chime)
            val sim = game(cards + List(10) { pup }, cards)
            for (name in cards) cast(sim, name)
            val alices = sim.device(sim.alice)
            assertTrue(alices.macro(MacroCommand.Record))
            activate(sim, altar, answers(sim))
            activate(sim, freeMender, answers(sim))
            assertTrue(alices.macro(MacroCommand.StopRecording))
            val before = life(sim, sim.alice)
            assertTrue(alices.macro(MacroCommand.Repeat(100)))
            alices.advance(sim.now)
            val made = assertNotNull(alices.macroShown()?.run).round - 1
            assertTrue(made in 1..99, "$made rounds made so far")
            if (acts) activate(sim, chime) { null } else assertTrue(alices.macro(MacroCommand.StopRun))
            sim.settle(rounds = 200)
            val mark = sim.server.line().mapNotNull { it.macro }.last()
            val why = if (acts) "did something else" else "stopped it"
            assertEquals("Stopped after $made of 100: you $why", Macros.ended(mark, sim.alice) { _ -> "Bob" })
            assertEquals("Stopped after $made of 100: Alice $why", Macros.ended(mark, sim.bob) { _ -> "Alice" })
            assertEquals("Stopped after $made of 100: you $why", ended(sim))
            assertEquals(before + made + (if (acts) 1 else 0), life(sim, sim.alice))
            assertTrue(alices.macro(MacroCommand.StopRun), "closed")
            assertNull(alices.macroShown())
        }
    }

    // STK-252, HIS-280 (owner, 2026-12-23): the game loaded again in the middle of a repeat (a lost connection), a part of a round never sent: the
    // repeat ends there, her band and the game log say so, and Bob isn't left waiting for its other rounds
    @Test
    fun theGameLoadedAgainInTheMiddleOfARepeat() {
        for (sent in listOf(6, 7)) {
            val cards = listOf(revenant, altar, freeMender)
            val sim = game(cards + List(10) { pup }, cards)
            for (name in cards) cast(sim, name)
            val old = sim.device(sim.alice)
            assertTrue(old.macro(MacroCommand.Record))
            activate(sim, altar, answers(sim))
            activate(sim, freeMender, answers(sim))
            assertTrue(old.macro(MacroCommand.StopRecording))
            assertTrue(old.macro(MacroCommand.Repeat(100)))
            old.advance(sim.now)
            // Only the first events of its rounds reach the server
            old.take(sim.now).filterIsInstance<org.asyncttwiz.protocol.GameAction.Submit>().take(sent).forEach { sim.handleFor(sim.alice, it) }
            val marks = sim.server.line().mapNotNull { it.macro }
            assertEquals(sent, marks.size)
            val whole = old.session.shownView().mapNotNull { it.macro }.count { it.round == marks.last().round } == marks.count { it.round == marks.last().round }
            val made = if (whole) marks.last().round else marks.last().round - 1
            val alices = sim.load(sim.alice)
            alices.carryMacros(old)
            sim.settle()
            val told = "Stopped after $made of 100: the game was loaded again"
            assertEquals(told, ended(sim))
            val end = sim.server.line().mapNotNull { it.macro }.last()
            assertEquals(told, Macros.ended(end, sim.bob) { _ -> "Alice" })
            assertEquals(1, sim.server.line().count { it.macro?.end != null }, "told once")
            // Bob stands at its first point; past it nothing more is to come
            catchUp(sim, sim.bob)
            assertNull(sim.device(sim.bob).macroShown()?.playback, "nothing more to wait for: ${sim.device(sim.bob).recentRecord(5)}")
            assertTrue(!alices.needsReload, "${alices.recentRecord(5)}")
        }
    }

    // STK-250, STK-270, STK-247 (owner, 2026-12-23): a saved macro opened for review: what a choice means is corrected there and kept, its place in the
    // list with it; one repeated from the list that can't begin says why in the band
    @Test
    fun aSavedMacroIsReviewedAndCorrected() {
        val sim = artifacts(wells = 5)
        val alices = sim.device(sim.alice)
        val i = thopterChoice(sim)
        assertTrue(alices.macro(MacroCommand.Repeat(1)), "${alices.recentRecord(5)}")
        sim.settle()
        // Another macro after it in the list
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, station, answers(sim, trinket))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertTrue(!alices.macro(MacroCommand.Repeat(1)), "the Trinket is in the graveyard")
        assertNotNull(refused(sim))
        assertTrue(alices.macro(MacroCommand.CancelRecording))
        activate(sim, crane, answers(sim, trinket))
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, station, answers(sim, "Thopter"))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertTrue(alices.macro(MacroCommand.Repeat(1)), "${refused(sim)}")
        sim.settle()
        assertTrue(alices.macro(MacroCommand.StopRun))
        val (first, second) = alices.settings.macros
        assertTrue(alices.macro(MacroCommand.Review(first.id)))
        val shown = assertNotNull(alices.macroShown()?.recording)
        assertEquals(first.id, shown.saved)
        assertTrue(shown.reviewing && shown.ask == null)
        val pick = shown.steps[i].picks.single()
        val newest = pick.readings.first { Macros.label(it) == "The newest" }
        assertTrue(alices.macro(MacroCommand.SetQualifier(i, pick.slots, newest)))
        sim.settle()
        assertEquals(listOf(first.id, second.id), alices.settings.macros.map { it.id })
        assertEquals(newest.single(), alices.settings.macros.first().steps[i].slots.single().qualifier)
        assertTrue(alices.macro(MacroCommand.CancelRecording))
        assertNull(alices.macroShown())
        // Its Trinket gone: from the list, the band says why
        activate(sim, station, answers(sim, trinket))
        assertTrue(!alices.macro(MacroCommand.RepeatSaved(first.id, 3)))
        val notice = assertIs<MacroNotice.CantRepeat>(alices.macroShown()?.notice)
        assertTrue(Macros.said(notice, sim.alice) { _ -> "Bob" }.startsWith("Can't repeat it now: step "), "$notice")
        assertTrue(alices.macro(MacroCommand.StopRun), "closed")
        assertNull(alices.macroShown())
    }

    /** Alice's persist loop repeated [rounds] times while Bob, holding [bob]'s cards and in [mode], was away; then everything reaches him. */
    private fun repeatedWhileAway(rounds: Int, mode: ResponseMode, bob: List<String> = List(30) { snare }): DeviceSim {
        val sim = recorded(wells = rounds + 1, bob = bob)
        val bobs = sim.device(sim.bob)
        // He has seen all that came before it
        catchUp(sim, sim.bob)
        assertTrue(!bobs.session.behind, "${bobs.recentRecord(5)}")
        bobs.settings(bobs.settings.copy(mode = mode))
        sim.settle()
        assertTrue(sim.device(sim.alice).macro(MacroCommand.Repeat(rounds)))
        sim.settle(only = listOf(sim.alice))
        sim.flush(sim.bob)
        sim.deliver(sim.bob)
        return sim
    }

    /** What Bob's device sends goes to the server and its answers come back to him. */
    private fun bobSends(sim: DeviceSim) { sim.flush(sim.bob); sim.deliver(sim.bob) }

    /** Bob's stop now: the assumed event he stands before. */
    private fun bobAt(sim: DeviceSim): GameEvent = sim.device(sim.bob).let { d ->
        assertIs<GameDevice.Status.Stopped>(d.status, "${d.recentRecord(5)}").event }

    /** Bob presses Resolve where he stands and plays on to his next stop. */
    private fun bobResolves(sim: DeviceSim) {
        val d = sim.device(sim.bob)
        assertIs<GameDevice.Acted.Confirmed>(d.act(Input.PassPriority(sim.bob)))
        d.playToStop()
        bobSends(sim)
    }

    /** The events of [round] of the repeat assumed about Bob, in order: his points of it. */
    private fun points(sim: DeviceSim, round: Int) = sim.server.line().filter { it.macro?.round == round && it.assumed?.assumedBy == sim.alice }

    // HIS-279, HIS-095, CR 733.2a (owner, 2026-12-23): Bob is told of the repeat at its first point of his, where his playback stops
    // whatever his response mode, Quick with nothing to respond with included, and the server names it as his next stop; pressing
    // Resolve there he goes on as in normal play: every point in Control, none in Quick with nothing to respond with
    @Test
    fun theOtherPlayersRepeatStopsAtItsFirstPoint() {
        for (mode in listOf(ResponseMode.AutoSkip, ResponseMode.Normal, ResponseMode.FullControl)) {
            val sim = repeatedWhileAway(4, mode, bob = List(30) { pup })
            val bobs = sim.device(sim.bob)
            val local = sim.server.heads.getValue(sim.bob)
            val next = NextStop.of(sim.server.stateAt(local), local, sim.server.line().dropWhile { it.id != local }.drop(1), sim.bob, mode)
            bobs.playToStop()
            val first = bobAt(sim)
            assertEquals(points(sim, 1).first().id, first.id, "$mode")
            assertTrue(first.macro!!.first)
            assertEquals(first.id, next?.event, "$mode: his next stop on the server")
            assertEquals(1, sim.server.line().count { it.macro?.first == true }, "told once")
            val told = assertNotNull(bobs.macroShown()?.playback)
            assertEquals(listOf(4, 1), listOf(told.rounds, told.round))
            assertEquals(sim.alice.value, told.author)
            bobResolves(sim)
            if (mode == ResponseMode.AutoSkip) {
                assertEquals(sim.server.head, bobs.session.localHead, "nothing to respond with: Quick goes on by itself")
                assertNull(bobs.macroShown())
            } else assertEquals(points(sim, 1)[1].id, bobAt(sim).id, "$mode: his next point, as in normal play")
        }
    }

    // HIS-279, HIS-095 (owner, 2026-12-23): live at the table on Quick, his device doesn't pass for him at the repeat's first point
    // before he was told of it
    @Test
    fun aLivePlayerOnQuickIsToldFirst() {
        val sim = recorded(wells = 4)
        assertTrue(sim.device(sim.alice).macro(MacroCommand.Repeat(3)))
        // Each of Alice's events reaches Bob on its own, his device making its own steps after each
        sim.device(sim.alice).advance(0)
        for (action in sim.device(sim.alice).take(0)) {
            sim.handleFor(sim.alice, action)
            sim.deliver(sim.bob)
            sim.device(sim.bob).playToStop()
            sim.automatically { sim.device(sim.bob).advance(0) }
        }
        assertTrue(bobAt(sim).macro!!.first)
        sim.flush(sim.bob)
        assertEquals(0, sim.confirmations, "nothing passed for him")
    }

    // HIS-279, HIS-292 (owner, 2026-12-23): Skip N goes N rounds on to the same point of the round and stops there, on Quick too, where
    // the mode would go on; past the last round it goes to the repeat's end; the server's local head follows in one step
    @Test
    fun skipGoesToTheSamePointRoundsOn() {
        val sim = repeatedWhileAway(8, ResponseMode.AutoSkip, bob = List(30) { pup })
        val bobs = sim.device(sim.bob)
        bobs.playToStop()
        for ((i, skip) in listOf(3, 2).withIndex()) {
            assertTrue(bobs.macro(MacroCommand.Skip(skip)))
            assertTrue(bobs.jumped(), "shown at once, not played")
            val round = if (i == 0) 4 else 6
            assertEquals(points(sim, round).first().id, bobAt(sim).id)
            assertEquals(round, bobs.macroShown()?.playback?.round)
            bobSends(sim)
            assertEquals(bobs.session.localHead, sim.server.heads[sim.bob])
        }
        // From the second point of a round to the second point of a later one
        bobs.settings(bobs.settings.copy(mode = ResponseMode.FullControl))
        bobResolves(sim)
        assertEquals(points(sim, 6)[1].id, bobAt(sim).id)
        assertTrue(bobs.macro(MacroCommand.Skip(1)))
        assertEquals(points(sim, 7)[1].id, bobAt(sim).id)
        assertTrue(!bobs.macro(MacroCommand.Skip(0)) && !bobs.macro(MacroCommand.Skip(Macros.MAX_ROUNDS + 1)), "1 to 200 rounds")
        assertTrue(bobs.macro(MacroCommand.Skip(10)))
        assertEquals(sim.server.line().last { it.macro != null }.id, bobs.session.localHead, "past the last round: the repeat's end")
        assertNull(bobs.macroShown())
        assertTrue(!bobs.macro(MacroCommand.Skip(1)), "nothing left to skip")
    }

    /** Bob, at the first point of a repeat Alice's device is still making, skipped 34 rounds on: his skip waits for the rounds to come. */
    private fun skipWaiting(): DeviceSim {
        val cards = listOf(revenant, altar, freeMender)
        val sim = game(cards + List(10) { pup }, cards, bob = List(30) { snare })
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, altar, answers(sim))
        activate(sim, freeMender, answers(sim))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        catchUp(sim, sim.bob)
        assertTrue(alices.macro(MacroCommand.Repeat(50)))
        alices.advance(0)
        sim.flush(sim.alice)
        sim.deliver(sim.bob)
        bobs.playToStop()
        val made = sim.server.line().last { it.macro != null }.macro!!.round
        assertTrue(made in 1..30, "$made rounds so far")
        assertTrue(bobs.macro(MacroCommand.Skip(34)))
        assertEquals(sim.server.head, bobs.session.localHead)
        assertEquals(true, bobs.macroShown()?.playback?.skipping, "the skip goes on")
        return sim
    }

    // HIS-279, HIS-293 (owner, 2026-12-23): a skip past the rounds Alice's device has made so far goes on as more arrive, and lands where it was asked to; so it does
    // when his game was loaded again meanwhile with no new round come
    @Test
    fun skipWaitsForRoundsStillToCome() {
        for (loadedAgain in listOf(false, true)) {
            val sim = skipWaiting()
            // His device makes nothing by itself meanwhile
            sim.automatically { sim.device(sim.bob).advance(0) }
            val sent = sim.device(sim.bob).take(0)
            assertTrue(sent.none { it is org.asyncttwiz.protocol.GameAction.Submit })
            sent.forEach { sim.handleFor(sim.bob, it) }
            sim.deliver(sim.bob)
            if (loadedAgain) {
                val old = sim.device(sim.bob)
                val again = sim.load(sim.bob)
                assertEquals(sim.server.head, again.session.localHead)
                again.carryMacros(old)
                assertEquals(true, again.macroShown()?.playback?.skipping, "still waiting: ${again.recentRecord(3)}")
            }
            sim.settle(only = listOf(sim.alice))
            sim.deliver(sim.bob)
            assertEquals(points(sim, 35).first().id, bobAt(sim).id)
            assertEquals(false, sim.device(sim.bob).macroShown()?.playback?.skipping)
        }
    }

    // HIS-293, HIS-279, HIS-281 (owner, 2026-12-23): a waiting skip ends when Alice takes her repeat back. The one she then begins from the same place, which goes by
    // the same event, isn't the one Bob skipped rounds of: he is told of it at its first point, also when his game was loaded again meanwhile
    @Test
    fun aRepeatBegunAnewIsNotSkipped() {
        for (loadedAgain in listOf(false, true)) {
            val sim = skipWaiting()
            val alices = sim.device(sim.alice)
            bobSends(sim)
            sim.deliver(sim.alice)
            val run = sim.server.line().last { it.macro != null }.macro!!.run
            assertEquals(GameDevice.Undo.Free(run), alices.undoTap())
            sim.settle(only = listOf(sim.alice))
            assertEquals(run, sim.server.head)
            if (!loadedAgain) {
                sim.deliver(sim.bob)
                assertNull(sim.device(sim.bob).macroShown(), "${sim.device(sim.bob).recentRecord(5)}")
            }
            assertTrue(alices.macro(MacroCommand.RepeatSaved(alices.settings.macros.single().id, 5)), "${alices.recentRecord(5)}")
            sim.settle(only = listOf(sim.alice))
            assertEquals(run, sim.server.line().last { it.macro != null }.macro!!.run, "the same place")
            if (loadedAgain) {
                val old = sim.device(sim.bob)
                val again = sim.load(sim.bob)
                again.play()
                again.showAlreadySeen(old)
                again.carryMacros(old)
            } else sim.deliver(sim.bob)
            val bobs = sim.device(sim.bob)
            bobs.playToStop()
            assertEquals(points(sim, 1).first().id, bobAt(sim).id, "${bobs.recentRecord(5)}")
            assertEquals(false, bobs.macroShown()?.playback?.skipping)
            assertEquals(5, bobs.macroShown()?.playback?.rounds)
        }
    }

    // HIS-279, HIS-294, HIS-084 (owner, 2026-12-23): Undo inside the other player's repeat takes only Bob's view back, to where he last
    // pressed Resolve or a skip, one press at a time, without asking: the line stays, the server's local head goes back with him, Alice's
    // line is tentative again, and he stands at his decision there whatever his response mode
    @Test
    fun undoGoesBackToTheLatestPress() {
        val sim = repeatedWhileAway(6, ResponseMode.FullControl)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        val line = sim.server.line().map { it.id }
        bobs.playToStop()
        bobResolves(sim)
        val second = bobAt(sim)
        val lifeThere = bobs.model.engine.player(sim.alice).life
        assertTrue(bobs.macro(MacroCommand.Skip(null)))
        bobSends(sim)
        sim.deliver(sim.alice)
        assertEquals(sim.server.head, sim.server.heads[sim.bob])
        assertTrue(!alices.tentative(), "Bob confirmed it all")
        // Quick from here on: his mode doesn't pass for him where he goes back to
        bobs.settings(bobs.settings.copy(mode = ResponseMode.AutoSkip))
        assertEquals(second.parentId, bobs.undoTarget())
        assertEquals(GameDevice.Undo.Free(second.parentId), bobs.undoTap())
        assertEquals(second.id, bobAt(sim).id)
        assertEquals(lifeThere, bobs.model.engine.player(sim.alice).life)
        bobSends(sim)
        sim.deliver(sim.alice)
        assertEquals(second.parentId, sim.server.heads[sim.bob])
        assertTrue(alices.tentative(), "he may still respond")
        assertEquals(GameDevice.Undo.Free(points(sim, 1).first().parentId), bobs.undoTap())
        assertEquals(points(sim, 1).first().id, bobAt(sim).id)
        bobSends(sim)
        assertEquals(line, sim.server.line().map { it.id }, "the line as it was")
        assertEquals(listOf(2, 0), listOf(sim.stepsBack, sim.rewinds))
        assertNull(sim.server.request)
        // At its first point Undo is the ordinary one again
        assertTrue(bobs.undoTarget() !in points(sim, 1).map { it.parentId })
        // On from here as before, the points gone back over stopping him again
        bobs.settings(bobs.settings.copy(mode = ResponseMode.FullControl))
        bobResolves(sim)
        assertEquals(second.id, bobAt(sim).id)
        assertEquals(second.parentId, sim.server.heads[sim.bob], "the server follows him forward again")
        assertTrue(!bobs.needsReload && !alices.needsReload)
    }

    // HIS-279, HIS-292, HIS-294, HIS-097, CR 117.3b (owner, 2026-12-23: "after k times I will do X at step Y"): Bob skips to the end, goes back, skips to the
    // round he wants and responds there: the rounds up to it stand, the rest go, and Alice's repeat is over
    @Test
    fun bobRespondsAtTheRoundHeWants() {
        val sim = repeatedWhileAway(6, ResponseMode.FullControl)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        val start = life(sim, sim.alice) - 6
        bobs.playToStop()
        assertTrue(bobs.macro(MacroCommand.Skip(null)))
        assertIs<GameDevice.Undo.Free>(bobs.undoTap())
        assertTrue(bobs.macro(MacroCommand.Skip(3)))
        assertEquals(4, bobAt(sim).macro!!.round)
        val held = bobs.model.engine.player(sim.bob).hand.first { Macros.nameOf(bobs.model, it) == snare }
        val target = onField(bobs.model, altar)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(sim.bob, held)) { m ->
            (m.engine.pending?.decision as? Decision.Targets)?.takeIf { it.player == sim.bob }?.let { d ->
                Input.Answer(d.id, Answer.Targets(listOf(TargetRef.Object(target)))) } })
        sim.settle()
        // In Control he presses Resolve over each thing on the Stack himself
        repeat(4) {
            val s = bobs.model.engine
            if (s.stack.isNotEmpty() && s.pending == null && s.priority.holder == sim.bob && bobs.status == GameDevice.Status.YourMove) {
                assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PassPriority(sim.bob)), "${bobs.recentRecord(5)}")
                sim.settle()
            }
            resolve(sim)
            catchUp(sim, sim.bob)
            sim.settle()
        }
        assertTrue(sim.branches > 0)
        assertEquals(4, sim.server.line().maxOf { it.macro?.round ?: 0 }, "the rounds after his gone")
        assertTrue(sim.server.state().let { m -> m.engine.battlefield.none { Macros.nameOf(m, it) == altar } }, "his response took place")
        // Three whole rounds, and the fourth's ability still resolves
        assertEquals(start + 4, life(sim, sim.alice))
        // STK-252: her band says so
        assertEquals("Bob responded in round 4 of 6", ended(sim))
        assertTrue(!bobs.needsReload && !alices.needsReload)
        assertTrue(sim.leaks.isEmpty(), "${sim.leaks}")
    }

    // HIS-279, HIS-294, HIS-295 (owner, 2026-12-23): his own response there taken back lands him at the same point, and Undo goes on back from it; once
    // he has seen what Alice did after the repeat, Undo is the ordinary one (HIS-087)
    @Test
    fun undoAfterAResponseAndAfterTheRepeat() {
        val sim = repeatedWhileAway(5, ResponseMode.FullControl)
        val bobs = sim.device(sim.bob)
        bobs.playToStop()
        bobResolves(sim)
        val at = bobAt(sim)
        val held = bobs.model.engine.player(sim.bob).hand.first { Macros.nameOf(bobs.model, it) == snare }
        val target = onField(bobs.model, altar)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(sim.bob, held)) { m ->
            (m.engine.pending?.decision as? Decision.Targets)?.takeIf { it.player == sim.bob }?.let { d ->
                Input.Answer(d.id, Answer.Targets(listOf(TargetRef.Object(target)))) } })
        bobSends(sim)
        assertEquals(GameDevice.Undo.Free(at.parentId), bobs.undoTap())
        bobSends(sim)
        assertEquals(at.parentId, sim.server.head)
        assertEquals(1, sim.rewinds)
        val first = sim.server.line().first { it.macro?.first == true }
        assertEquals(first.parentId, bobs.undoTarget())
        assertEquals(GameDevice.Undo.Free(first.parentId), bobs.undoTap())
        assertEquals(first.id, bobAt(sim).id)
        bobSends(sim)

        val after = repeatedWhileAway(2, ResponseMode.FullControl)
        val seen = after.device(after.bob)
        seen.playToStop()
        assertTrue(seen.macro(MacroCommand.Skip(null)))
        bobSends(after)
        assertNotNull(seen.undoTarget()).let { assertEquals(points(after, 1).first().parentId, it) }
        activate(after, altar, answers(after, pup))
        catchUp(after, after.bob)
        assertTrue(seen.undoTarget() != points(after, 1).first().parentId, "Alice acted since")
    }

    // HIS-279, HIS-294, HIS-295 (owner, 2026-12-23): the game opened again inside the repeat: this device no longer knows where he pressed, so Undo
    // goes back his points one by one; another device of his goes back with him
    @Test
    fun undoInsideTheRepeatOnAnotherDevice() {
        val sim = repeatedWhileAway(6, ResponseMode.FullControl)
        sim.device(sim.bob).playToStop()
        assertTrue(sim.device(sim.bob).macro(MacroCommand.Skip(3)))
        bobSends(sim)
        val opened = sim.load(sim.bob)
        assertEquals(points(sim, 4).first().id, bobAt(sim).id, "where he was")
        val before = points(sim, 3).last()
        // A second device of his, at the same place
        val other = sim.load(sim.bob)
        sim.devices[sim.bob] = opened
        assertEquals(GameDevice.Undo.Free(before.parentId), opened.undoTap())
        val sent = opened.take(0)
        assertEquals(listOf(org.asyncttwiz.protocol.GameAction.EngineStepBack(before.parentId)), sent)
        for (action in sent) sim.handleFor(sim.bob, action)
        val update = org.asyncttwiz.protocol.EngineUpdate(localHeads = sim.server.heads.mapKeys { it.key.value }, lines = sim.server.lines,
            steppedBack = sim.bob.value)
        other.revision(emptyList(), update)
        assertEquals(before.parentId, other.session.localHead)
        assertEquals(before.id, assertIs<GameDevice.Status.Stopped>(other.status).event.id)
        opened.revision(emptyList(), update)
        assertEquals(before.parentId, opened.session.localHead)
        assertTrue(!other.needsReload && !opened.needsReload)
    }

    // HIS-294, HIS-006 (owner, 2026-12-23): Bob's other device shows on and reports it before it hears of his Undo: that report doesn't take him forward again, on
    // the server or here; from where he went back to its reports count as ever. One that loads the game again after the Undo stays there too, rather than
    // showing again at once what it had shown
    @Test
    fun anotherDevicesReportDoesNotTakeAnUndoBack() {
        val sim = repeatedWhileAway(6, ResponseMode.FullControl)
        sim.device(sim.bob).playToStop()
        assertTrue(sim.device(sim.bob).macro(MacroCommand.Skip(3)))
        bobSends(sim)
        val here = sim.load(sim.bob)
        val other = sim.load(sim.bob)
        val third = sim.load(sim.bob)
        sim.devices[sim.bob] = here
        val stood = other.session.localHead
        val back = points(sim, 3).last().parentId
        assertIs<GameDevice.Acted.Confirmed>(other.act(Input.PassPriority(sim.bob)))
        other.playToStop()
        // His press there reaches the server before his Undo here, the report of where it led only after it
        val (press, reports) = other.take(0).partition { it is org.asyncttwiz.protocol.GameAction.Submit }
        press.forEach { sim.handleFor(sim.bob, it) }
        val report = reports.single()
        assertEquals(stood, assertIs<org.asyncttwiz.protocol.GameAction.EngineSeen>(report).from)
        assertEquals(GameDevice.Undo.Free(back), here.undoTap())
        sim.flush(sim.bob)
        sim.handleFor(sim.bob, report)
        assertEquals(back, sim.server.heads[sim.bob], "he stays where he went back to")
        sim.deliver(sim.bob)
        assertEquals(back, here.session.localHead)
        other.revision(emptyList(), org.asyncttwiz.protocol.EngineUpdate(localHeads = sim.server.heads.mapKeys { it.key.value }, lines = sim.server.lines,
            steppedBack = sim.bob.value))
        other.refused(report, "stale")
        assertEquals(back, other.session.localHead)
        assertIs<GameDevice.Acted.Confirmed>(other.act(Input.PassPriority(sim.bob)))
        other.playToStop()
        val again = sim.load(sim.bob)
        assertEquals(0, again.showAlreadySeen(third))
        assertEquals(back, again.session.localHead)
        sim.flushOther(sim.bob, other)
        assertEquals(other.session.localHead, sim.server.heads[sim.bob], "his way on from there counts")
        assertTrue(!here.needsReload && !other.needsReload)
    }

    // HIS-296, HIS-294, HIS-200, TRN-137, TRN-065 (owner, 2026-12-23): the repeat's last round ended the game and Bob pressed OK: his Undo takes him back inside it and his OK
    // with it, so Alice's own OK doesn't end the game while he looks for his response; at the result again he is asked for his OK anew
    @Test
    fun theOkOnTheResultGoesWithTheStepBack() {
        val cards = listOf(brand)
        val sim = game(cards + List(10) { pup }, cards, bob = List(30) { snare })
        cast(sim, brand)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(4)}")
        activate(sim, brand) { null }
        assertTrue(alices.macro(MacroCommand.StopRecording), "${alices.recentRecord(4)}")
        catchUp(sim, sim.bob)
        assertEquals(16, life(sim, sim.bob))
        assertTrue(alices.macro(MacroCommand.Repeat(10)), "${alices.recentRecord(4)}")
        sim.settle(only = listOf(sim.alice))
        sim.deliver(sim.bob)
        assertEquals(0, life(sim, sim.bob), "CR 704.5a: the fourth of ten rounds ends it")
        bobs.playToStop()
        assertTrue(bobs.macro(MacroCommand.Skip(null)))
        assertIs<GameDevice.Status.Over>(bobs.status, "${bobs.recentRecord(5)}")
        assertIs<GameDevice.Acted.Sent>(bobs.confirmResult())
        bobSends(sim)
        assertEquals(setOf(sim.bob), sim.server.state().table.resultOks)
        val line = sim.server.line().filter { it.engine != null }.map { it.id }
        val first = points(sim, 1).first()
        assertEquals(GameDevice.Undo.Free(first.parentId), bobs.undoTap())
        assertEquals(first.id, bobAt(sim).id)
        bobSends(sim)
        assertEquals(first.parentId, sim.server.heads[sim.bob], "${bobs.recentRecord(8)}")
        assertEquals(emptySet(), sim.server.state().table.resultOks, "his OK went with it")
        assertEquals(line, sim.server.line().filter { it.engine != null }.map { it.id }, "the game as it was")
        sim.deliver(sim.alice)
        assertIs<GameDevice.Acted.Sent>(alices.confirmResult(), "${alices.status}")
        sim.flush(sim.alice)
        sim.deliver(sim.alice)
        sim.deliver(sim.bob)
        assertEquals(setOf(sim.alice), sim.server.state().table.resultOks, "not final without his")
        assertEquals(first.id, bobAt(sim).id)
        assertTrue(bobs.macro(MacroCommand.Skip(null)))
        val over = assertIs<GameDevice.Status.Over>(bobs.status, "${bobs.recentRecord(5)}")
        assertEquals(listOf(true, false, false), listOf(over.confirmable, over.ownOk, over.final))
        assertTrue(!bobs.needsReload && !alices.needsReload)
    }

    // HIS-296, HIS-294, HIS-084, TRN-046 (owner, 2026-12-23): after the repeat Bob suggested a draw: Undo takes that back first, his latest action, and the next one goes back
    // inside the repeat; a point of it chosen in the Undo dialog takes an open suggestion with it, so Alice can't accept it meanwhile
    @Test
    fun anOpenSuggestionGoesFirst() {
        val sim = repeatedWhileAway(3, ResponseMode.FullControl)
        val bobs = sim.device(sim.bob)
        bobs.playToStop()
        assertTrue(bobs.macro(MacroCommand.Skip(null)))
        bobSends(sim)
        val end = sim.server.head
        val first = points(sim, 1).first()
        assertIs<GameDevice.Acted.Sent>(bobs.suggest(arcanum.engine.setup.GameResult.Draw))
        bobSends(sim)
        assertEquals(sim.bob, sim.server.state().table.suggestion?.by)
        assertEquals(GameDevice.Undo.Free(end), bobs.undoTap())
        bobSends(sim)
        assertNull(sim.server.state().table.suggestion)
        assertEquals(end, bobs.session.localHead)
        assertEquals(first.parentId, bobs.undoTarget())
        assertIs<GameDevice.Acted.Sent>(bobs.suggest(arcanum.engine.setup.GameResult.Draw))
        bobSends(sim)
        assertTrue(bobs.stepsBack(first.parentId))
        assertEquals(GameDevice.Undo.Free(first.parentId), bobs.undo(first.parentId))
        bobSends(sim)
        assertNull(sim.server.state().table.suggestion, "nothing left for Alice to accept")
        assertEquals(first.parentId, sim.server.heads[sim.bob], "${bobs.recentRecord(8)}")
        assertEquals(first.id, bobAt(sim).id)
        assertEquals(listOf(1, 1), listOf(sim.rewinds, sim.stepsBack))
        assertTrue(!bobs.needsReload)
    }

    // HIS-296, HIS-279, TRN-057 (owner, 2026-12-23): End turn pressed at the repeat's first point goes on from there through all of it; Undo comes back to that point
    // and the End turn with it, so the points gone back over stop Bob again
    @Test
    fun endTurnInsideTheRepeatAndBack() {
        val sim = repeatedWhileAway(4, ResponseMode.FullControl)
        val bobs = sim.device(sim.bob)
        bobs.playToStop()
        val first = bobAt(sim)
        bobs.endTurn(0)
        bobs.playToStop()
        bobSends(sim)
        assertEquals(sim.server.line().last { it.macro != null }.id, bobs.session.localHead, "${bobs.recentRecord(5)}")
        assertEquals(GameDevice.Undo.Free(first.parentId), bobs.undoTap())
        bobs.playToStop()
        assertEquals(first.id, bobAt(sim).id)
        bobResolves(sim)
        assertEquals(points(sim, 1)[1].id, bobAt(sim).id, "each point stops him again")
    }

    // HIS-279, HIS-294 (owner, 2026-12-23): presses crossing on the wire: Resolve, Undo, a different answer there, all sent before the server
    // answers the first; and a step back whose place Alice's own Undo took away meanwhile is refused with nothing to load again
    @Test
    fun stepsBackCrossingOnTheWire() {
        val sim = repeatedWhileAway(4, ResponseMode.FullControl)
        val bobs = sim.device(sim.bob)
        bobs.playToStop()
        val first = bobAt(sim)
        assertIs<GameDevice.Acted.Confirmed>(bobs.act(Input.PassPriority(sim.bob)))
        bobs.playToStop()
        assertIs<GameDevice.Undo.Free>(bobs.undoTap())
        assertEquals(first.id, bobAt(sim).id)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Concede(sim.bob)))
        bobSends(sim)
        assertTrue(!bobs.needsReload, "${bobs.recentRecord(8)}")
        assertEquals(1, sim.branches)

        val late = repeatedWhileAway(4, ResponseMode.FullControl)
        val alices = late.device(late.alice)
        val his = late.device(late.bob)
        his.playToStop()
        bobResolves(late)
        assertIs<GameDevice.Undo.Free>(alices.undoTap())
        late.flush(late.alice)
        assertIs<GameDevice.Undo.Free>(his.undoTap())
        late.flush(late.bob)
        late.deliver(late.bob)
        assertTrue(!his.needsReload, "${his.recentRecord(8)}")
        assertEquals(late.server.head, his.session.localHead)
        assertEquals(late.server.head, late.server.heads[late.bob])
    }

    // HIS-279, HIS-293, HIS-110 (owner, 2026-12-23): a skip stops at a reveal panel of the repeat and goes on once it is closed; going back over it and on
    // again doesn't open a closed panel a second time
    @Test
    fun aRevealHoldsASkip() {
        val cards = listOf(herald, pup)
        val sim = game(cards + List(12) { pup }, cards, bob = List(30) { snare })
        cast(sim, herald)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        bobs.settings(bobs.settings.copy(mode = ResponseMode.FullControl))
        sim.settle()
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(4)}")
        val follow = { m: GameModel -> (m.engine.pending?.decision as? Decision.ChooseObjects)?.takeIf { it.player == sim.alice }?.let {
            Input.Answer(it.id, Answer.Objects(it.options.take(1))) } }
        activate(sim, herald, follow)
        catchUp(sim, sim.bob)
        while (bobs.dismissReveal()) sim.settle()
        catchUp(sim, sim.bob)
        assertTrue(mainOf(sim, sim.alice), "back at Alice's main after the Herald: ${alices.recentRecord(4)}")
        assertTrue(alices.macro(MacroCommand.StopRecording), "${alices.recentRecord(4)}")
        assertTrue(alices.macro(MacroCommand.Repeat(4)), "${alices.recentRecord(4)}")
        sim.settle(only = listOf(sim.alice))
        assertEquals(4, sim.server.line().maxOf { it.macro?.round ?: 0 }, "${alices.recentRecord(6)}")
        sim.deliver(sim.bob)
        bobs.playToStop()
        val first = bobAt(sim)
        assertTrue(bobs.macro(MacroCommand.Skip(2)))
        var panels = 0
        while (bobs.reveal != null) { panels++; assertTrue(bobs.session.behind); bobs.dismissReveal() }
        assertEquals(2, panels, "each round's reveal shown")
        assertEquals(points(sim, 3).first().id, bobAt(sim).id)
        assertIs<GameDevice.Undo.Free>(bobs.undoTap())
        assertEquals(first.id, bobAt(sim).id)
        assertTrue(bobs.macro(MacroCommand.Skip(2)))
        assertNull(bobs.reveal)
        assertEquals(points(sim, 3).first().id, bobAt(sim).id)
    }

    // STK-251, STK-237, STK-269 (owner, 2026-12-12: the other player's decisions are left out of macros): Bob's Witness asks "you may gain
    // 1 life" as the Revenant returns; whether he remembered his yes (autoplay) or not, his question would stop the first round: the
    // repeat doesn't begin (owner, 2026-12-23), the review says why, and nothing goes on the line
    @Test
    fun theOtherPlayersQuestionStopsTheRepeat() {
        for (remembered in listOf(true, false)) {
            val sim = recorded(wells = 4, bob = List(30) { witness }) { s ->
                // Alice ends her turn; Bob casts his Witness in his turn; back to Alice's turn 3
                s.device(s.alice).endTurn(s.now); s.settle()
                assertTrue(mainOf(s, s.bob), "Bob's main: ${s.server.state().engine.turn}")
                val bobs = s.device(s.bob)
                val w = bobs.model.engine.player(s.bob).hand.first()
                assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(s.bob, w))); s.settle()
                bobs.endTurn(s.now); s.settle()
                catchUp(s, s.alice)
                assertTrue(mainOf(s, s.alice), "Alice's main again: ${s.server.state().engine.turn}")
            }
            val alices = sim.device(sim.alice)
            val bobs = sim.device(sim.bob)
            // During the recording Bob was asked as the Revenant returned, and remembered his yes
            assertTrue(bobs.settings.autoplay.remembered.isNotEmpty(), "Bob remembered his yes")
            if (!remembered) { bobs.settings(bobs.settings.copy(autoplay = Autoplay())); sim.settle() }
            val aliceLife = life(sim, sim.alice)
            val bobLife = life(sim, sim.bob)
            val head = sim.server.head
            assertTrue(!alices.macro(MacroCommand.Repeat(3)), "${alices.recentRecord(6)}")
            sim.settle(only = listOf(sim.alice))
            assertEquals(head, sim.server.head, "nothing of the round made (remembered: $remembered)")
            assertEquals(aliceLife, life(sim, sim.alice))
            assertEquals(bobLife, life(sim, sim.bob))
            val why = assertNotNull(refused(sim))
            assertTrue(why.startsWith("after step ") && why.endsWith(", Bob would have a choice to make"), why)
            assertTrue(alices.settings.macros.isEmpty(), "not saved")
        }
    }

    // STK-251, STK-252, STK-269, TRN-067 (owner, 2026-12-12): a round the information rule holds back (the Lens makes Bob reveal his hand
    // after his pass is assumed, so his cards would show while that line is tentative) isn't made: the repeat stops before it
    @Test
    fun aStepTheInformationRuleHoldsBackStops() {
        val cards = listOf(lens)
        val sim = game(cards + List(12) { pup }, cards)
        cast(sim, lens)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(4)}")
        activate(sim, lens) { m -> (m.engine.pending?.decision as? Decision.Targets)?.takeIf { it.player == sim.alice }?.let {
            Input.Answer(it.id, Answer.Targets(listOf(TargetRef.Player(sim.bob)))) } }
        assertTrue(mainOf(sim, sim.alice), "back at Alice's main after the Lens")
        assertTrue(alices.macro(MacroCommand.StopRecording), "${alices.recentRecord(4)}")
        val head = sim.server.head
        assertTrue(!alices.macro(MacroCommand.Repeat(3)), "${alices.recentRecord(4)}")
        sim.settle(only = listOf(sim.alice))
        assertEquals(head, sim.server.head, "nothing of the round made")
        val why = assertNotNull(refused(sim))
        assertTrue(why.endsWith("it would reveal something while Bob can still respond"), why)
    }

    /** Alice puts her triggers on the Stack so that [first]'s resolves first (CR 603.3b), [others] her other answers. */
    private fun resolvingFirst(sim: DeviceSim, first: String, others: (GameModel) -> Input?): (GameModel) -> Input? = { m ->
        (m.engine.pending?.decision as? Decision.OrderTriggers)?.takeIf { it.player == sim.alice }?.let { d ->
            Input.Answer(d.id, Answer.Order(d.triggers.sortedBy { t -> t.source?.let { Macros.nameOf(m, it) } == first }.map { it.index })) } ?: others(m) }

    // STK-273, STK-249, CR 603.3b, CR 704.5q (owner, 2026-12-23): the Revenant persists before the Banner's counter comes, which takes its -1/-1 counter away. The game
    // lists the two triggers by what is on the battlefield, the other way round once the Revenant has returned: each round keeps the
    // recorded order, or the third would leave it in the graveyard
    @Test
    fun theTriggersKeepTheRecordedOrder() {
        val cards = listOf(revenant, banner, altar, pup)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, altar, resolvingFirst(sim, revenant, answers(sim)))
        assertTrue(mainOf(sim, sim.alice), "${sim.server.state().engine.pending?.decision}")
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertTrue("Order the triggers: $revenant resolves first, then $banner" in draft(sim).map { it.text }, "${draft(sim).map { it.text }}")
        val life = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(5)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 5 times", ended(sim))
        assertEquals(life + 5, life(sim, sim.alice))
        val back = assertNotNull(sim.server.state().let { m -> m.engine.obj(onField(m, revenant)) })
        assertTrue(back.counters.isEmpty(), "${back.counters}")
        // The game listed them otherwise in some round, so the answers differ where the order doesn't
        val orders = sim.server.line().flatMap { it.engine?.steps.orEmpty() }.mapNotNull { ((it.input as? Input.Answer)?.answer as? Answer.Order)?.order }
        assertEquals(6, orders.size)
        assertTrue(orders.distinct().size > 1, "$orders")
    }

    // STK-251, STK-252, STK-273 (owner, 2026-12-23): another question of the same kind isn't the one answered in the recorded round: with the Reaver in the Keener's place the
    // game asks "you may draw a card", and her recorded yes isn't given to it
    @Test
    fun anotherQuestionOfTheSameKindStops() {
        val cards = listOf(altar, keener, pup, pup, pup, reaver)
        val sim = game(cards + List(6) { pup }, cards)
        for (name in cards - reaver) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        meaning = "Any $pup"
        activate(sim, altar, answers(sim, pup))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val may = draft(sim).indexOfFirst { it.kind == "May" }
        assertTrue(draft(sim)[may].text.endsWith("gain 1 life: Yes"), draft(sim)[may].text)
        activate(sim, altar, answers(sim, keener))
        cast(sim, reaver)
        assertTrue(!alices.macro(MacroCommand.Repeat(2)))
        val why = assertNotNull(refused(sim))
        assertTrue(why.startsWith("step ${may + 1}, the game asks for “") && why.endsWith("draw a card” at this point, which it didn't in the recorded round"), why)
    }

    /** Alice casts [name] out of her graveyard, and it resolves. */
    private fun recast(sim: DeviceSim, name: String) {
        val d = sim.device(sim.alice)
        val s = d.model.engine
        val input = Engine.options(s, sim.alice, EnginePreferences.of(s)).filterIsInstance<Input.Cast>()
            .first { s.obj(it.card)?.zone == Zone.Graveyard && Macros.nameOf(d.model, it.card) == name }
        assertIs<GameDevice.Acted.Sent>(d.act(input), "cast $name again: ${d.recentRecord(4)}")
        sim.settle()
        resolve(sim)
    }

    // STK-273, STK-248, STK-247, CR 400.7, CR 601.3 (owner, 2026-12-23): a card cast from the graveyard by its own words, a new object with a new permission each time:
    // the round repeats; with another copy lying there she is asked which she means
    @Test
    fun aCardCastFromTheGraveyardIsCastAgain() {
        val cards = listOf(altar, phantom, phantom)
        val sim = game(cards + List(8) { pup }, cards)
        cast(sim, altar)
        cast(sim, phantom)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, altar, answers(sim, phantom))
        recast(sim, phantom)
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertTrue(draft(sim).flatMap { it.picks }.none { it.asks }, "one Phantom only")
        val life = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 3 times", ended(sim))
        assertEquals(life + 3, life(sim, sim.alice))
        assertEquals(1, byAge(sim, phantom).size)

        // One lies in the graveyard already, the other is sacrificed and comes back
        activate(sim, altar, answers(sim, phantom))
        cast(sim, phantom)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, altar, answers(sim, phantom))
        val step = assertNotNull(alices.macroShown()?.recording).steps.size
        meaning = "Any $phantom"
        recast(sim, phantom)
        val pick = assertNotNull(alices.macroShown()?.recording).steps[step].also { assertEquals("Cast", it.kind) }.picks.single()
        assertTrue(pick.asks)
        assertEquals(2, pick.copies)
        assertTrue(alices.macro(MacroCommand.StopRecording))
    }

    // STK-273, CR 400.7 (owner, 2026-12-23): an ability a new effect gives each round is found again by its words, on the token made that round
    @Test
    fun anAbilityGivenAnewEachRoundIsFoundAgain() {
        val cards = listOf(nest, lender)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, nest) { null }
        val dog = assertNotNull(sim.server.state().let { m -> m.engine.battlefield.firstOrNull { m.engine.obj(it)?.token == true } })
        val name = Macros.nameOf(sim.server.state(), dog)
        activate(sim, lender, answers(sim, name))
        val s = alices.model.engine
        val given = Engine.options(s, sim.alice, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().single { s.obj(it.source)?.token == true }
        assertIs<GameDevice.Acted.Sent>(alices.act(given), "${alices.recentRecord(5)}")
        sim.settle()
        resolve(sim)
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertTrue(draft(sim).last { it.kind == "Activate" }.slots.single().qualifier is Qualifier.MadeThisRound, "${draft(sim).last { it.kind == "Activate" }}")
        val life = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 3 times", ended(sim))
        assertEquals(life + 3, life(sim, sim.alice))
    }

    // STK-273, STK-248 (owner, 2026-12-23): "Anything that fits" for an activation is anything with that ability: the Brand's, at the same place on its card and listed
    // first, is another
    @Test
    fun anythingThatFitsHasTheSameAbility() {
        val cards = listOf(brand, vial, vial, vial)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        meaning = "Anything that fits"
        activate(sim, vial) { null }
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val alice = life(sim, sim.alice)
        val bob = life(sim, sim.bob)
        assertTrue(alices.macro(MacroCommand.Repeat(10)), "${refused(sim)}")
        sim.settle()
        assertEquals(bob, life(sim, sim.bob), "the Brand isn't used")
        assertEquals(alice + 2, life(sim, sim.alice))
        assertEquals("Stopped after 2 of 10: step 1, there is nothing to choose", ended(sim))
    }

    // STK-273, STK-247, STK-249, CR 601.2c, CR 601.2d (owner, 2026-12-23): she says which targets she means once: the damage is divided among those of the round, and no
    // question comes of it
    @Test
    fun aDivisionGoesToTheTargetsOfItsRound() {
        val cards = listOf(nest, spark)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        activate(sim, nest) { null }
        activate(sim, nest) { null }
        fun dogs() = sim.server.state().let { m -> m.engine.battlefield.filter { m.engine.obj(it)?.token == true }.sortedBy { m.engine.obj(it)!!.timestamp } }
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, nest) { null }
        val before = dogs()
        assertEquals(6, before.size)
        meaning = "The 2 oldest"
        activate(sim, spark) { m -> when (val d = m.engine.pending?.decision?.takeIf { it.player == sim.alice }) {
            is Decision.Targets -> Input.Answer(d.id, Answer.Targets(before.take(2).map { TargetRef.Object(it) }))
            is Decision.Divide -> Input.Answer(d.id, Answer.Division(listOf(Share(TargetRef.Object(before[0]), 2), Share(TargetRef.Object(before[1]), 1))))
            else -> null
        } }
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val targets = draft(sim).indexOfFirst { it.kind == "Targets" }
        val division = draft(sim).single { it.kind == "Divide" }
        assertEquals(listOf(0, 1).map { Qualifier.AsChosen(targets, it) }, division.slots.map { it.qualifier })
        assertTrue(division.picks.isEmpty())
        assertEquals("Divide 3 for $spark: 2 and 1", division.text)
        assertEquals(before.drop(2), dogs())
        assertTrue(alices.macro(MacroCommand.Repeat(2)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 2 times", ended(sim))
        assertEquals(4, dogs().size)
        assertTrue(dogs().none { it in before }, "the two oldest of each round")
    }

    /** Alice goes from her main phase to combat, attacks Bob with [name], and is at her next main phase. */
    private fun attacks(sim: DeviceSim, name: String) {
        val d = sim.device(sim.alice)
        assertIs<GameDevice.Acted.Sent>(d.act(Input.PassPriority(sim.alice)), "${d.recentRecord(5)}")
        sim.settle()
        assertEquals(TurnStep.DeclareAttackers, d.model.engine.turn.step, "${d.recentRecord(5)}")
        assertIs<GameDevice.Acted.Sent>(d.act(Input.DeclareAttackers(sim.alice, listOf(Attack(onField(d.model, name), TargetRef.Player(sim.bob))))), "${d.recentRecord(5)}")
        sim.settle()
        // Her phone waits for her on the way (once no more blocks can come)
        repeat(5) {
            if (d.model.engine.turn.step == TurnStep.PostcombatMain || d.status != GameDevice.Status.YourMove) return@repeat
            assertIs<GameDevice.Acted.Sent>(d.act(Input.PassPriority(sim.alice)), "${d.recentRecord(5)}")
            sim.settle()
        }
        assertEquals(TurnStep.PostcombatMain, d.model.engine.turn.step, "${d.status} ${d.recentRecord(5)}")
    }

    // STK-274, STK-251, CR 500.8, CR 508.1, CR 509.1 (owner, 2026-12-23): a round through a combat phase, the attack one of its steps; once Bob has a creature that could block, the
    // blocks would be his to choose, so the repeat doesn't begin
    @Test
    fun aRoundWithAnAttackIsRepeated() {
        val cards = listOf(drums, racer, gift)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, drums) { null }
        attacks(sim, racer)
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val attack = draft(sim).indexOfFirst { it.kind == "Attack" }
        assertTrue(attack > 0, "${draft(sim).map { it.text }}")
        val life = life(sim, sim.bob)
        assertTrue(alices.macro(MacroCommand.Repeat(5)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 5 times", ended(sim))
        assertEquals(life - 5, life(sim, sim.bob))
        assertTrue(sim.server.state().engine.turn.let { it.active == sim.alice && it.step == TurnStep.PostcombatMain }, "${sim.server.state().engine.turn}")

        activate(sim, gift) { m -> (m.engine.pending?.decision as? Decision.Targets)?.takeIf { it.player == sim.alice }?.let {
            Input.Answer(it.id, Answer.Targets(listOf(TargetRef.Player(sim.bob)))) } }
        val head = sim.server.head
        assertTrue(!alices.macro(MacroCommand.RepeatSaved(alices.settings.macros.single().id, 3)))
        val told = assertNotNull(alices.macroShown()?.notice).let { Macros.said(it, sim.alice) { _ -> "Bob" } }
        assertTrue(told.startsWith("Can't repeat it now: after step ") && told.endsWith(", Bob would have a choice to make"), told)
        assertEquals(head, sim.server.head, "nothing of the round made")
    }

    /** The turn step each of Alice's activations of [source] was made in, in the order made. */
    private fun activatedIn(sim: DeviceSim, source: String): List<TurnStep> = sim.server.line().flatMap { e ->
        val steps = e.engine?.steps.orEmpty()
        if (steps.none { it.input is Input.Activate }) return@flatMap emptyList()
        val before = sim.server.stateAt(e.parentId)
        val s = before.engine.deepCopy()
        steps.mapNotNull { step ->
            val by = (step.input as? Input.Activate)?.source
            s.turn.step.takeIf { by != null && Macros.nameOf(before, by) == source }.also { step.changes.forEach { s.apply(it) } }
        }
    }

    // STK-276, STK-272, CR 500.1, CR 500.8, CR 117.1 (owner, 2026-12-23): each step is made in the turn step it was made in, whoever could do what on the way there. In the recorded
    // round she can do nothing before the damage (both Wells tapped); in the later ones a Well is untapped from the start, so the passes before the
    // damage are no longer the game's: they aren't taken for those she made after it, nor is the Chanter used earlier
    @Test
    fun eachStepIsMadeInItsTurnStep() {
        val cards = listOf(drums, chanter, well, well, rouser)
        val sim = game(cards, cards, hand = cards.size)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        alices.settings(alices.settings.copy(mode = ResponseMode.FullControl)); sim.settle()
        repeat(2) { activate(sim, chanter, answers(sim)) }
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, drums) { null }
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice))); sim.settle()
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.DeclareAttackers(sim.alice, listOf(Attack(onField(alices.model, rouser), TargetRef.Player(sim.bob)))))); sim.settle()
        assertEquals(TurnStep.CombatDamage, alices.model.engine.turn.step, "her first stop after the attack, the Wells untapped: ${alices.recentRecord(5)}")
        assertTrue(alices.model.engine.stack.isEmpty())
        activate(sim, chanter, answers(sim))
        repeat(5) {
            if (alices.model.engine.turn.step == TurnStep.PostcombatMain) return@repeat
            assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice)), "${alices.recentRecord(5)}"); sim.settle()
        }
        assertEquals(TurnStep.PostcombatMain, alices.model.engine.turn.step, "${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val gain = draft(sim).indexOfLast { it.kind == "Activate" }
        assertEquals(TurnStep.CombatDamage, draft(sim)[gain].came.last(), "${draft(sim).map { "${it.text} ${it.came}" }}")
        val alice = life(sim, sim.alice)
        val bob = life(sim, sim.bob)
        assertTrue(alices.macro(MacroCommand.Repeat(4)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 4 times", ended(sim))
        assertEquals(alice + 4, life(sim, sim.alice))
        assertEquals(bob - 4, life(sim, sim.bob))
        assertEquals(List(2) { TurnStep.PrecombatMain } + List(5) { TurnStep.CombatDamage }, activatedIn(sim, chanter))
        assertEquals(TurnStep.PostcombatMain, sim.server.state().engine.turn.step)
    }

    // STK-276, STK-246 (owner, 2026-12-23): the same with her hand: empty until the first damage draws a card, never after it
    @Test
    fun aRoundThatBeganWithAnEmptyHandIsRepeatedWithCards() {
        val cards = listOf(drums, seer)
        val sim = game(cards + List(5) { pup }, cards, hand = cards.size)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, drums) { null }
        attacks(sim, seer)
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals(1, alices.model.engine.player(sim.alice).hand.size)
        val bob = life(sim, sim.bob)
        assertTrue(alices.macro(MacroCommand.Repeat(4)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 4 times", ended(sim))
        assertEquals(bob - 4, life(sim, sim.bob))
        assertEquals(5, sim.server.state().engine.player(sim.alice).hand.size)
    }

    // STK-276, STK-251, STK-269 (owner, 2026-12-23): where a round can't be the recorded one because it is another part of the turn, the reason says so: the game goes on
    // to another step than it did (no second combat), or the round would begin where the recorded one didn't
    @Test
    fun anotherPartOfTheTurnIsSaid() {
        val cards = listOf(drums, racer)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        attacks(sim, racer)
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val head = sim.server.head
        assertTrue(!alices.macro(MacroCommand.Repeat(3)))
        assertEquals("after step 1, the game would go on to the next step (End step)", refused(sim))
        assertEquals(head, sim.server.head, "nothing of the round made")
        assertTrue(alices.macro(MacroCommand.CancelRecording))

        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, drums) { null }
        attacks(sim, racer)
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertTrue(alices.macro(MacroCommand.Repeat(1)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 1 time", ended(sim))
        activate(sim, drums) { null }
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice))); sim.settle()
        assertEquals(TurnStep.DeclareAttackers, alices.model.engine.turn.step)
        assertTrue(!alices.macro(MacroCommand.RepeatSaved(alices.settings.macros.single().id, 3)))
        assertEquals("Can't repeat it now: a round begins in Postcombat main, and this is Declare attackers",
            assertNotNull(alices.macroShown()?.notice).let { Macros.said(it, sim.alice) { _ -> "Bob" } })

        // Recorded from the attack on
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(5)}")
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.DeclareAttackers(sim.alice, listOf(Attack(onField(alices.model, racer), TargetRef.Player(sim.bob))))), "${alices.recentRecord(5)}")
        sim.settle()
        repeat(5) {
            if (alices.model.engine.turn.step == TurnStep.PostcombatMain) return@repeat
            assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice)), "${alices.recentRecord(5)}"); sim.settle()
        }
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals("Attack", draft(sim).first().kind)
        assertTrue(!alices.macro(MacroCommand.Repeat(3)))
        assertEquals("a round begins in Declare attackers, and this is Postcombat main", refused(sim))
    }

    // STK-276, STK-272, CR 505.1, CR 506.1 (owner, 2026-12-23): she stopped recording in the combat phase, before its end: the next round goes out of it to the main phase the recorded
    // one began in, though she could do something else on the way
    @Test
    fun aRoundStoppedInCombatGoesOnToWhereItBegan() {
        val cards = listOf(drums, racer)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        alices.settings(alices.settings.copy(mode = ResponseMode.FullControl)); sim.settle()
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, drums) { null }
        repeat(10) {
            val s = alices.model.engine
            if (s.turn.step == TurnStep.CombatDamage) return@repeat
            val input = if (s.priority.holder == null) Input.DeclareAttackers(sim.alice, listOf(Attack(onField(alices.model, racer), TargetRef.Player(sim.bob)))) else Input.PassPriority(sim.alice)
            assertIs<GameDevice.Acted.Sent>(alices.act(input), "$input in ${s.turn.step}: ${alices.recentRecord(5)}"); sim.settle()
        }
        assertEquals(TurnStep.CombatDamage, alices.model.engine.turn.step, "${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val life = life(sim, sim.bob)
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 3 times", ended(sim))
        assertEquals(life - 3, life(sim, sim.bob))
        assertEquals(TurnStep.CombatDamage, sim.server.state().engine.turn.step)
        assertEquals(listOf(TurnStep.PrecombatMain) + List(3) { TurnStep.PostcombatMain }, activatedIn(sim, drums))
    }

    // STK-272, STK-276, CR 117.4, CR 500.2 (owner, 2026-12-23): she stopped with the Drums' ability on the Stack, and the round begins with the pass out of her main phase: that is made
    // once what lies there has resolved, not to let it resolve
    @Test
    fun whatLiesOnTheStackResolvesBeforeTheTurnGoesOn() {
        val cards = listOf(drums, racer)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        attacks(sim, racer)
        alices.settings(alices.settings.copy(mode = ResponseMode.FullControl))
        use(sim, drums) { null }
        assertEquals(1, alices.model.engine.stack.size, "${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals("Pass" to true, draft(sim).first().let { it.kind to it.idle })
        val life = life(sim, sim.bob)
        assertTrue(alices.macro(MacroCommand.Repeat(3)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 3 times", ended(sim))
        assertEquals(life - 3, life(sim, sim.bob))
        assertEquals(1, sim.server.state().engine.stack.size)
    }

    // STK-276 (owner, 2026-12-23): a round made in one turn step has no place of its own in the turn, wherever she pressed Record: begun in Bob's main phase, its one activation made
    // in his end step, it is repeated in her own main phase
    @Test
    fun aRoundMadeInOneTurnStepIsRepeatedInAnother() {
        val sim = game(listOf(chime) + List(9) { pup }, listOf(chime))
        cast(sim, chime)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        /** Both watch what came and pass wherever their device waits for them, until [there]. */
        fun on(there: () -> Boolean) {
            repeat(20) {
                for (p in listOf(sim.alice, sim.bob)) catchUp(sim, p)
                if (there()) return
                val p = listOf(sim.alice, sim.bob).firstOrNull { sim.device(it).status == GameDevice.Status.YourMove }
                assertNotNull(p, "${alices.status} ${bobs.status} ${sim.server.state().engine.turn} ${alices.recentRecord(5)}")
                assertIs<GameDevice.Acted.Sent>(sim.device(p).act(Input.PassPriority(p)), "$p ${sim.device(p).recentRecord(5)}"); sim.settle()
            }
            assertTrue(there(), "${alices.status} ${sim.server.state().engine.turn}")
        }
        alices.endTurn(sim.now); sim.settle()
        assertTrue(mainOf(sim, sim.bob), "${sim.server.state().engine.turn}")
        // A card fewer in his hand: nothing to discard as his turn ends
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(sim.bob, bobs.model.engine.player(sim.bob).hand.first()))); sim.settle()
        on { mainOf(sim, sim.bob) }
        alices.settings(alices.settings.copy(mode = ResponseMode.Normal)); sim.settle()
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(5)}")
        bobs.endTurn(sim.now); sim.settle()
        assertEquals(TurnStep.End to sim.bob, alices.model.engine.turn.let { it.step to it.active }, "her pause in his end step: ${alices.status} ${alices.recentRecord(5)}")
        activate(sim, chime) { null }
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertTrue(draft(sim).first().came.let { it.size > 1 && it.last() == TurnStep.End }, "${draft(sim).map { "${it.text} ${it.came}" }}")
        on { mainOf(sim, sim.alice) }
        val life = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(2)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 2 times", ended(sim))
        assertEquals(life + 2, life(sim, sim.alice))
        assertTrue(mainOf(sim, sim.alice))
    }

    /** Alice at her Breeder's "you may create a Dog", which comes again for each Dog her yes makes; [held]: the cards left in her hand. */
    private fun asking(held: Int): DeviceSim {
        val cards = listOf(breeder, pup)
        val sim = game(cards + List(held + 5) { racer }, cards, hand = cards.size + held)
        cast(sim, breeder)
        val alices = sim.device(sim.alice)
        val cub = alices.model.engine.player(sim.alice).hand.first { Macros.nameOf(alices.model, it) == pup }
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.Cast(sim.alice, cub))); sim.settle()
        return sim
    }

    private fun answersMay(sim: DeviceSim, yes: Boolean, only: List<PlayerId> = listOf(sim.alice, sim.bob)) {
        val d = sim.device(sim.alice)
        val may = assertIs<Decision.May>(d.model.engine.pending?.decision, "${d.status} ${d.recentRecord(5)}")
        assertIs<GameDevice.Acted.Sent>(d.act(Input.Answer(may.id, Answer.YesNo(yes))), "${d.recentRecord(5)}"); sim.settle(only = only)
    }

    private fun tokens(sim: DeviceSim) = sim.server.state().let { m -> m.engine.battlefield.count { m.engine.obj(it)?.token == true } }

    // STK-251, STK-272 (owner, 2026-12-23): a round of nothing but her answer: recorded from the game's question to the next one, it ends at the question each
    // time, whether the passes in between were hers (with cards in her hand) or the game's
    @Test
    fun aRoundFromAQuestionToTheNextIsRepeated() {
        for (held in listOf(0, 3)) {
            val sim = asking(held)
            val alices = sim.device(sim.alice)
            assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(5)}")
            answersMay(sim, true)
            assertIs<Decision.May>(alices.model.engine.pending?.decision, "${alices.recentRecord(5)}")
            assertTrue(alices.macro(MacroCommand.StopRecording))
            assertEquals(if (held == 0) listOf("May") else listOf("May", "Pass"), draft(sim).map { it.kind })
            assertNotNull(draft(sim).last().ends)
            assertEquals(1, tokens(sim))
            assertTrue(alices.macro(MacroCommand.Repeat(5)), "$held held: ${refused(sim)}")
            sim.settle()
            assertEquals("Repeated 5 times", ended(sim))
            assertEquals(6, tokens(sim))
            answersMay(sim, false)
            assertTrue(mainOf(sim, sim.alice))
        }
    }

    // STK-272, STK-251 (owner, 2026-12-23): where she pressed Stop makes no difference to it: with Bob still to pass over the next trigger, or before she passed herself, the
    // question isn't there yet. It is let come, and each round answers it once
    @Test
    fun aRoundOfAnswersIsRepeatedWhereverItWasStopped() {
        for (passed in listOf(true, false)) {
            val sim = asking(held = 3)
            val alices = sim.device(sim.alice)
            bobInControl(sim)
            alices.settings(alices.settings.copy(mode = if (passed) ResponseMode.AutoSkip else ResponseMode.FullControl).assuming(AssumeResolves.Never))
            assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(5)}")
            answersMay(sim, true, only = listOf(sim.alice))
            assertTrue(alices.macro(MacroCommand.StopRecording))
            assertEquals(if (passed) listOf("May", "Pass") else listOf("May"), draft(sim).map { it.kind })
            assertNull(draft(sim).last().ends, "$passed")
            alices.settings(alices.settings.assuming(AssumeResolves.Always))
            assertTrue(alices.macro(MacroCommand.Repeat(5)), "$passed: ${refused(sim)}")
            sim.settle()
            assertEquals("Repeated 5 times", ended(sim))
            assertEquals(6, tokens(sim), "$passed")
        }
    }

    // STK-272, STK-251 (owner, 2026-12-23): recorded from the trigger on, its first step the pass that lets the question come, and stopped at the next question or with Bob still to
    // pass: a later round begins at the question, its first pass made by the round before
    @Test
    fun aRoundRecordedFromThePassBeforeItsQuestionIsRepeated() {
        for (asked in listOf(true, false)) {
            val sim = asking(held = 3)
            val alices = sim.device(sim.alice)
            bobInControl(sim)
            alices.settings(alices.settings.copy(mode = ResponseMode.FullControl)); sim.settle()
            fun passes(only: List<PlayerId> = listOf(sim.alice, sim.bob)) {
                assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice)), "${alices.status} ${alices.recentRecord(5)}"); sim.settle(only = only) }
            answersMay(sim, true)
            assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(5)}")
            passes()
            answersMay(sim, true)
            if (!asked) alices.settings(alices.settings.assuming(AssumeResolves.Never))
            passes(if (asked) listOf(sim.alice, sim.bob) else listOf(sim.alice))
            assertTrue(alices.macro(MacroCommand.StopRecording))
            assertEquals(listOf("Pass", "May", "Pass"), draft(sim).map { it.kind })
            assertEquals(asked, draft(sim).last().ends != null)
            assertEquals(2, tokens(sim))
            alices.settings(alices.settings.assuming(AssumeResolves.Always))
            assertTrue(alices.macro(MacroCommand.Repeat(5)), "$asked: ${refused(sim)}")
            sim.settle()
            assertEquals("Repeated 5 times", ended(sim))
            assertEquals(7, tokens(sim), "$asked")
        }
    }

    // STK-252, STK-251 (owner, 2026-12-23): a question that comes after the round's last step, where the recorded round had ended, stops it before it is made
    @Test
    fun aNewQuestionAfterTheLastStepStops() {
        val cards = listOf(altar, pup, pup, pup, ledger)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards - ledger) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        meaning = "Any $pup"
        activate(sim, altar, answers(sim, pup))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val steps = draft(sim).size
        cast(sim, ledger)
        val head = sim.server.head
        assertTrue(!alices.macro(MacroCommand.Repeat(2)))
        val why = assertNotNull(refused(sim))
        assertTrue(why.startsWith("after step $steps, the game asks for “") && why.endsWith("draw a card” at this point, which it didn't in the recorded round"), why)
        assertEquals(head, sim.server.head, "nothing of the round made")
    }

    // STK-252, STK-251 (owner, 2026-12-23): Bob reads why a repeat stopped too, so it names no card he can't see: the third Surge, still in Alice's hand
    @Test
    fun noReasonNamesACardStillInTheHand() {
        val cards = listOf(well, well, surge, surge, surge)
        val sim = game(cards + List(4) { pup }, cards)
        repeat(2) { cast(sim, well) }
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        meaning = "Any $surge"
        val card = alices.model.engine.player(sim.alice).hand.first { Macros.nameOf(alices.model, it) == surge }
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.Cast(sim.alice, card)) { m -> when (val d = m.engine.pending?.decision?.takeIf { it.player == sim.alice }) {
            is Decision.Announce -> Input.Answer(d.id, Answer.Number(1))
            else -> answers(sim)(m)
        } }, "${alices.recentRecord(5)}")
        sim.settle()
        resolve(sim)
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertTrue(draft(sim).any { it.text.startsWith("X = 1") }, "${draft(sim).map { it.text }}")
        val life = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(10)), "${refused(sim)}")
        sim.settle()
        assertEquals(life + 1, life(sim, sim.alice))
        val end = assertNotNull(sim.server.line().last { it.macro != null }.macro)
        for (viewer in listOf(sim.alice, sim.bob)) {
            val told = assertNotNull(Macros.ended(end, viewer) { "the other player" })
            assertTrue(told.startsWith("Stopped after 1 of 10: ") && surge !in told, told)
        }
    }

    // STK-252, STK-251, CR 702.85a (owner, 2026-12-23): nor a card in a library, which nobody has seen: the one the cascade of the next Envoy, still in her hand, would come to
    @Test
    fun noReasonNamesACardInTheLibrary() {
        val cards = listOf(well, well, envoy, envoy)
        val sim = game(cards + listOf(pup, racer), cards, hand = cards.size)
        repeat(2) { cast(sim, well) }
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        meaning = "Any $envoy"
        val card = alices.model.engine.player(sim.alice).hand.first { Macros.nameOf(alices.model, it) == envoy }
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.Cast(sim.alice, card), follow = answers(sim)), "${alices.recentRecord(5)}")
        sim.settle()
        resolve(sim)
        assertTrue(mainOf(sim, sim.alice), "${alices.model.engine.pending?.decision} ${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals(1, sim.server.state().engine.player(sim.alice).library.size, "${draft(sim).map { it.text }}")
        assertTrue(!alices.macro(MacroCommand.Repeat(1)))
        val why = assertNotNull(refused(sim))
        assertTrue(why.endsWith("the game asks for a choice at this point, which it didn't in the recorded round"), why)
        assertTrue(listOf(pup, racer, envoy).none { it in why }, why)
    }

    // STK-273, CR 508.1c, CR 702.3b (owner, 2026-12-23): "Anything that fits" for an attack is a creature that can attack: not the Wall with defender listed first
    @Test
    fun anythingThatFitsAttacksWithWhatCan() {
        val cards = listOf(drums, wall, racer)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, drums) { null }
        attacks(sim, racer)
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val attack = draft(sim).indexOfFirst { it.kind == "Attack" }
        assertTrue(alices.macro(MacroCommand.SetQualifier(attack, listOf(0), listOf(Qualifier.AnyFits))), "${alices.recentRecord(3)}")
        val bob = life(sim, sim.bob)
        assertTrue(alices.macro(MacroCommand.Repeat(2)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 2 times", ended(sim))
        assertEquals(bob - 2, life(sim, sim.bob))
    }

    /** Alice records the Altar sacrificing the Revenant, whose Banner then puts a counter on each of her three creatures: of the Scales' effect (one more) and the Grove's (twice
     * that many) the one [first] says for each creature's name applies to it first. */
    private fun counted(first: (String) -> String): DeviceSim {
        val cards = listOf(altar, banner, scales, grove, revenant, shade, pup)
        val sim = game(cards, cards, hand = cards.size)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        val effects: (GameModel) -> Input? = { m -> (m.engine.pending?.decision as? Decision.ChooseReplacement)?.takeIf { it.player == sim.alice }?.let { d ->
            val source = first(d.source?.let { Macros.nameOf(m, it) }.orEmpty())
            Input.Answer(d.id, Answer.Replacement(d.options.first { o -> o.source?.let { Macros.nameOf(m, it) } == source }.index)) } }
        activate(sim, altar, resolvingFirst(sim, revenant) { m -> effects(m) ?: answers(sim)(m) })
        while (true) {
            val next = effects(alices.model) ?: break
            assertIs<GameDevice.Acted.Sent>(alices.act(next), "${alices.recentRecord(5)}"); sim.settle(); resolve(sim)
        }
        assertTrue(mainOf(sim, sim.alice), "${alices.model.engine.pending?.decision}")
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertEquals(3, draft(sim).count { it.kind == "ChooseReplacement" }, "${draft(sim).map { it.text }}")
        return sim
    }

    private fun counters(sim: DeviceSim, name: String) = sim.server.state().let { m -> assertNotNull(m.engine.obj(onField(m, name))).counters.sumOf { it.count } }

    /** The Altar's sacrifice of the round just recorded meant as anything that fits: the Shade, the first there is now, in the Revenant's place. */
    private fun sacrificesAnything(sim: DeviceSim) = draft(sim).indexOfFirst { it.kind == "ChooseObjects" }.let { step ->
        assertTrue(sim.device(sim.alice).macro(MacroCommand.SetQualifier(step, listOf(0), listOf(Qualifier.AnyFits))), "${sim.device(sim.alice).recentRecord(3)}") }

    // STK-273, CR 616.1, CR 603.3b (owner, 2026-12-23): which of two effects applies first is asked creature by creature, as they lie on the battlefield: with the
    // Shade sacrificed in the Revenant's place they lie otherwise, and its own trigger is the one ordered where the Revenant's was
    @Test
    fun whichEffectAppliesFirstIsAnsweredInAnyOrder() {
        val sim = counted { scales }
        val alices = sim.device(sim.alice)
        // One counter, one more, twice that many
        assertEquals(4, counters(sim, pup))
        sacrificesAnything(sim)
        assertTrue(alices.macro(MacroCommand.Repeat(1)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 1 time", ended(sim))
        assertEquals(8, counters(sim, pup))
        assertEquals(3, counters(sim, shade), "back with a -1/-1 counter, then four +1/+1 ones")
    }

    // STK-273, CR 616.1 (owner, 2026-12-23): the Cub's counters go through the Grove's effect first, the others' through the Scales': each creature keeps its own answer. Asked in
    // another order, with the Shade sacrificed in the Revenant's place, none is given another one's: the repeat doesn't begin
    @Test
    fun eachCreatureKeepsItsOwnFirstEffect() {
        fun game() = counted { if (it == pup) grove else scales }
        val same = game()
        // Twice one, and one more
        assertEquals(3, counters(same, pup))
        assertTrue(same.device(same.alice).macro(MacroCommand.Repeat(1)), "${refused(same)}")
        same.settle()
        assertEquals("Repeated 1 time", ended(same))
        assertEquals(6, counters(same, pup))

        val other = game()
        sacrificesAnything(other)
        val first = draft(other).indexOfFirst { it.kind == "ChooseReplacement" }
        assertTrue(!other.device(other.alice).macro(MacroCommand.Repeat(1)))
        val why = assertNotNull(refused(other))
        assertTrue(why.startsWith("step ${first + 1}, the game asks for which effect applies first for $pup at this point"), why)
        assertEquals(3, counters(other, pup), "nothing of the round made")
    }

    // STK-273, STK-248, CR 702.43a, CR 113.7a (owner, 2026-12-23): a keyword's question is known by the keyword: the Glider sacrificed in the Tinker's place has Modular second on
    // its card, not first, and asks the same
    @Test
    fun aKeywordsQuestionIsTheSameOnAnotherCard() {
        val cards = listOf(altar, tinker, glider, golem, golem)
        val sim = game(cards + List(6) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        meaning = "Exactly this one"
        val chosen = byAge(sim, golem).first()
        activate(sim, altar) { m -> when (val d = m.engine.pending?.decision?.takeIf { it.player == sim.alice }) {
            is Decision.ChooseObjects -> answers(sim, tinker)(m)
            is Decision.Targets -> Input.Answer(d.id, Answer.Targets(listOf(TargetRef.Object(chosen))))
            else -> null
        } }
        assertTrue(mainOf(sim, sim.alice), "${alices.model.engine.pending?.decision} ${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertTrue(draft(sim).any { it.kind == "Targets" }, "${draft(sim).map { it.text }}")
        fun counters() = sim.server.state().engine.obj(chosen)?.counters.orEmpty().sumOf { it.count }
        assertEquals(1, counters())
        sacrificesAnything(sim)
        assertTrue(alices.macro(MacroCommand.Repeat(1)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 1 time", ended(sim))
        assertEquals(2, counters())
        assertTrue(byAge(sim, glider).isEmpty())
    }

    // STK-273, STK-248, CR 603.3b, CR 603.10a (owner, 2026-12-23): the Carver sacrificed in a Piper's place, both with triggers then and now, each twice for the two creatures sacrificed:
    // the Carver's are its own still and resolve first as they did, so the new Dogs get the Piper's counters
    @Test
    fun theTriggersOfWhatStandsInAreItsOwn() {
        val cards = listOf(press, carver, piper, piper, pup, pup)
        val sim = game(cards + List(5) { trinket }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        meaning = "Anything that fits"
        val two = byAge(sim, piper).take(1) + byAge(sim, pup).take(1)
        activate(sim, press, resolvingFirst(sim, carver) { m -> (m.engine.pending?.decision as? Decision.ChooseObjects)?.takeIf { it.player == sim.alice }?.let {
            Input.Answer(it.id, Answer.Objects(two)) } })
        assertTrue(mainOf(sim, sim.alice), "${alices.model.engine.pending?.decision} ${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.StopRecording))
        assertTrue(draft(sim).any { it.kind == "OrderTriggers" }, "${draft(sim).map { it.text }}")
        fun dogs() = sim.server.state().let { m -> m.engine.battlefield.mapNotNull { m.engine.obj(it) }.filter { it.token }.sortedBy { it.timestamp }.map { o -> o.counters.sumOf { it.count } } }
        assertEquals(listOf(4, 4), dogs())
        assertTrue(alices.macro(MacroCommand.Repeat(1)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 1 time", ended(sim))
        assertTrue(byAge(sim, carver).isEmpty(), "the first that fits")
        assertEquals(listOf(6, 6, 2, 2), dogs())
    }

    // STK-273, STK-251 (owner, 2026-12-23): the triggers to order aren't those of the recorded round (the Banner's is new): it is the same question, with other choices
    @Test
    fun aNewTriggerToOrderIsSaidAsOtherChoices() {
        val cards = listOf(revenant, mourner, altar, freeMender, banner)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards - banner) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, altar, resolvingFirst(sim, revenant, answers(sim)))
        activate(sim, freeMender, answers(sim))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val order = draft(sim).indexOfFirst { it.kind == "OrderTriggers" }
        assertTrue(order > 0, "${draft(sim).map { it.text }}")
        cast(sim, banner)
        assertTrue(!alices.macro(MacroCommand.Repeat(2)))
        assertEquals("step ${order + 1}, the game offers other choices for the order of triggers than in the recorded round", refused(sim))
    }

    // STK-273, STK-252 (owner, 2026-12-23): a card's two abilities ask alike, each for a target creature: the other one's question isn't the recorded one
    @Test
    fun theOtherAbilitysQuestionStops() {
        val cards = listOf(altar, marshal, golem, golem, pup, revenant, wall)
        val sim = game(cards + List(2) { racer }, cards, hand = 8)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        meaning = "Anything that fits"
        val golems = byAge(sim, golem)
        activate(sim, altar) { m -> (m.engine.pending?.decision as? Decision.ChooseObjects)?.takeIf { it.player == sim.alice }?.let { Input.Answer(it.id, Answer.Objects(golems.take(1))) }
            ?: answers(sim)(m) }
        assertTrue(mainOf(sim, sim.alice), "${alices.model.engine.pending?.decision}")
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val targets = draft(sim).indexOfFirst { it.kind == "Targets" }
        assertTrue(targets > 0, "${draft(sim).map { it.text }}")
        assertTrue(alices.macro(MacroCommand.Repeat(10)), "${refused(sim)}")
        sim.settle()
        assertEquals("Stopped after 1 of 10: step ${targets + 1}, the game asks for targets for $marshal at this point, which it didn't in the recorded round", ended(sim))
        assertEquals(1, byAge(sim, pup).size, "the Cub isn't sacrificed")
    }

    // STK-273, STK-249, CR 602.2b (owner, 2026-12-23): an ability given anew that costs mana, with none left, is told as that
    @Test
    fun noManaForAnAbilityGivenAnew() {
        val cards = listOf(nest, loaner, well, well)
        val sim = game(cards + List(8) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, nest) { null }
        val dog = assertNotNull(sim.server.state().let { m -> m.engine.battlefield.firstOrNull { m.engine.obj(it)?.token == true } })
        val name = Macros.nameOf(sim.server.state(), dog)
        activate(sim, loaner, answers(sim, name))
        val s = alices.model.engine
        val given = Engine.options(s, sim.alice, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().single { s.obj(it.source)?.token == true }
        assertIs<GameDevice.Acted.Sent>(alices.act(given, follow = answers(sim)), "${alices.recentRecord(5)}")
        sim.settle()
        resolve(sim)
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val step = draft(sim).indexOfLast { it.kind == "Activate" }
        assertTrue(alices.macro(MacroCommand.Repeat(5)), "${refused(sim)}")
        sim.settle()
        assertEquals("Stopped after 1 of 5: step ${step + 1}, not enough mana for $name's ability", ended(sim))
    }

    // STK-250, STK-252, CR 603.3b (owner, 2026-12-23): a round is as long as it takes: one activation with sixty triggers, each resolved by the game's own passes. Between
    // rounds this long the board is shown, so the count goes on and Stop is heard
    @Test
    fun aRoundOfManyTriggersIsRepeated() {
        val cards = listOf(swarm, cheer, cheer, cheer)
        val sim = game(cards, cards, hand = cards.size)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, swarm) { m -> (m.engine.pending?.decision as? Decision.OrderTriggers)?.takeIf { it.player == sim.alice }?.let { d ->
            Input.Answer(d.id, Answer.Order(d.triggers.map { it.index })) } }
        assertTrue(mainOf(sim, sim.alice), "${alices.status} ${alices.recentRecord(5)}")
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val life = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(4)), "${refused(sim)}")
        alices.advance(sim.now)
        assertTrue(assertNotNull(alices.macroShown()?.run).let { it.ended == null && it.round > 1 }, "${alices.macroShown()?.run}")
        sim.settle()
        assertEquals("Repeated 4 times", ended(sim))
        assertEquals(life + 240, life(sim, sim.alice))
    }

    // STK-268, STK-247, SYS-011, SYS-077 (owner, 2026-12-23): her discard on its way as Bob's phone assumed her pass before it: the server refuses it, her phone makes it again by
    // itself, and what she said she means by it stands: she isn't asked twice
    @Test
    fun aChoiceMadeAgainByItselfIsNotAskedAboutTwice() {
        val sim = game(List(20) { pup }, emptyList(), bob = List(30) { demand }, hand = 5)
        val alices = sim.device(sim.alice)
        val bobs = sim.device(sim.bob)
        alices.endTurn(sim.now); sim.settle()
        assertTrue(mainOf(sim, sim.bob), "${sim.server.state().engine.turn}")
        for (d in listOf(alices, bobs)) d.settings(PlaySettings(mode = ResponseMode.Normal).assuming(AssumeResolves.Never))
        sim.settle()
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(5)}")
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(sim.bob, bobs.model.engine.player(sim.bob).hand.first())) { m ->
            (m.engine.pending?.decision as? Decision.Targets)?.takeIf { it.player == sim.bob }?.let { Input.Answer(it.id, Answer.Targets(listOf(TargetRef.Player(sim.alice)))) } })
        sim.flush(sim.bob)
        sim.deliver(sim.alice)
        alices.playToStop()
        alices.advance(sim.now)
        assertEquals(GameDevice.Status.YourMove, alices.status, "her pause at his Demand")
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.PassPriority(sim.alice)))
        val discard = assertIs<Decision.ChooseObjects>(alices.model.engine.pending?.decision)
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.Answer(discard.id, Answer.Objects(discard.options.take(1)))))
        val ask = assertNotNull(asked(sim), "which card she means")
        val meant = readings(sim).last()
        assertTrue(alices.macro(MacroCommand.SetQualifier(ask.step, ask.slots, meant)))
        assertNull(asked(sim))
        // His phone assumes her pass; the server refuses her pass and her discard, both on their way
        sim.deliver(sim.bob)
        bobs.advance(sim.now)
        assertIs<GameDevice.Acted.Sent>(bobs.assume(), "${bobs.status}")
        sim.flush(sim.bob)
        val sent = alices.take(sim.now).filterIsInstance<GameAction.Submit>()
        assertEquals(2, sent.size)
        sim.deliver(sim.alice)
        for (action in sent) alices.refused(action, "stale")
        // Her table shows the recording without the discard for a moment
        assertEquals(ask.step, assertNotNull(alices.macroShown()?.recording).steps.size)
        alices.advance(sim.now)
        assertTrue(alices.notes().none { it is GameDevice.Note.Refused }, "no note")
        assertEquals(ask.step + 1, draft(sim).size, "her discard made again: ${alices.recentRecord(8)}")
        assertNull(asked(sim), "not asked about it again")
        assertEquals(meant, draft(sim)[ask.step].slots.map { it.qualifier })
        sim.settle()
        assertEquals(1, sim.server.state().engine.player(sim.alice).graveyard.size)
    }

    // STK-275, STK-251 (owner, 2026-12-23): a step may name as many objects as it takes: a cost paid from 33 sources repeats, from the same ones or by autotap
    @Test
    fun aCostPaidFromManySourcesIsRepeated() {
        val cards = List(33) { well } + listOf(tower, spring)
        val sim = game(cards + pup, cards, hand = cards.size + 1)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, tower, answers(sim))
        activate(sim, spring) { null }
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val payment = draft(sim).indexOfFirst { it.kind == "ManaPayment" }
        assertEquals(33, draft(sim)[payment].slots.size)
        val life = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.SetQualifier(payment, emptyList(), listOf(Qualifier.SameAnswer))))
        assertTrue(alices.macro(MacroCommand.Repeat(2)), "${refused(sim)}")
        sim.settle()
        assertEquals("Repeated 2 times", ended(sim))
        assertEquals(life + 2, life(sim, sim.alice))
    }

    /** The artifact loop's game: Alice casts the Station, the Recycler, the Crane, the Trinket and [wells] Wells, then records one
     * round: the Station sacrificing the Trinket (the Recycler makes a Thopter, whose entering untaps the Station), the Station
     * sacrificing that Thopter (another one made), the Crane returning the Trinket from her graveyard. */
    private fun artifacts(wells: Int, meaning: String? = null): DeviceSim {
        this.meaning = meaning
        val cards = listOf(station, recycler, crane, trinket) + List(wells) { well }
        val sim = game(cards + List(6) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(6)}")
        activate(sim, station, answers(sim, trinket))
        activate(sim, station, answers(sim, "Thopter"))
        activate(sim, crane, answers(sim, trinket))
        assertTrue(mainOf(sim, sim.alice), "back at Alice's main")
        assertTrue(alices.macro(MacroCommand.StopRecording), "${alices.recentRecord(6)}")
        return sim
    }

    private fun thopters(sim: DeviceSim) = sim.server.state().let { m -> m.engine.battlefield.count { Macros.nameOf(m, it).startsWith("Thopter") } }

    /** The steps of the recording under review. */
    private fun draft(sim: DeviceSim) = assertNotNull(sim.device(sim.alice).macroShown()?.recording).steps

    /** The step sacrificing the Thopter and its slot. */
    private fun thopterChoice(sim: DeviceSim): Int = draft(sim).indexOfFirst { s -> s.kind == "ChooseObjects" && s.slots.single().token }

    // STK-247, STK-248, STK-249, CR 733.2a, CR 400.7 (spec point 3): several cards and tokens in a round: the Thopter the first Station activation made
    // meant as "Made this round", the Trinket returned from the graveyard "Exactly this one"; repeated, each round makes a Thopter
    // more and gains 2 life
    @Test
    fun artifactLoopMadeThisRound() {
        val sim = artifacts(wells = 4)
        val steps = draft(sim)
        // STK-249: a "you may" step reads its question without its full stop, then the answer
        assertTrue(steps.any { it.kind == "May" && it.text.endsWith("untap this artifact: Yes") } && steps.none { ".:" in it.text }, "${steps.map { it.text }}")
        val sacrifice = steps[thopterChoice(sim)].slots.single()
        assertIs<Qualifier.MadeThisRound>(sacrifice.qualifier)
        assertTrue(sacrifice.asks)
        val returned = steps.last { it.kind == "Targets" }.slots.single()
        assertEquals(trinket, returned.name)
        assertIs<Qualifier.ThisExact>(returned.qualifier)
        val life = life(sim, sim.alice)
        val tokens = thopters(sim)
        assertTrue(sim.device(sim.alice).macro(MacroCommand.Repeat(2)))
        sim.settle()
        assertEquals(life + 4, life(sim, sim.alice))
        assertEquals(tokens + 2, thopters(sim))
        assertEquals(MacroEnd.Done, sim.server.line().last { it.macro != null }.macro!!.end)
    }

    // STK-248, STK-249, spec point 3: "The newest" and "Any Thopter Token", said as it was chosen or on its chip in the review, choose a Thopter
    // as well
    @Test
    fun artifactLoopNewestAndNamed() {
        for (pick in listOf<(String) -> Qualifier>({ Qualifier.Newest(1, it) }, { Qualifier.Named(it) })) for (asked in listOf(true, false)) {
            val name = "Thopter Token"
            val sim = artifacts(wells = 3, meaning = if (asked) Macros.label(pick(name)) else null)
            val i = thopterChoice(sim)
            assertEquals(name, draft(sim)[i].slots.single().name)
            val q = pick(name)
            if (!asked) assertTrue(sim.device(sim.alice).macro(MacroCommand.SetQualifier(i, listOf(0), listOf(q))))
            assertEquals(q, draft(sim)[i].slots.single().qualifier)
            val life = life(sim, sim.alice)
            assertTrue(sim.device(sim.alice).macro(MacroCommand.Repeat(2)))
            sim.settle()
            assertEquals(life + 4, life(sim, sim.alice), "with $q")
        }
    }

    // STK-248, STK-249, STK-269, CR 704.5d, CR 400.7 (spec point 3): "Exactly this one" on the Thopter the recorded round sacrificed: a token that left the
    // battlefield ceased to exist, so the first round can't be made: the review says so at that step (owner, 2026-12-23) and stays open to
    // say something else
    @Test
    fun aTokenThatLeftIsGone() {
        val sim = artifacts(wells = 3)
        val i = thopterChoice(sim)
        val slot = draft(sim)[i].slots.single()
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.SetQualifier(i, listOf(0), listOf(Qualifier.ThisExact(slot.recorded)))))
        val life = life(sim, sim.alice)
        val head = sim.server.head
        assertTrue(!alices.macro(MacroCommand.Repeat(5)))
        sim.settle()
        assertEquals(head, sim.server.head, "nothing of the round made")
        assertEquals("step ${i + 1}, the ${slot.name} is gone", refused(sim))
        assertTrue(alices.settings.macros.isEmpty() && alices.macroShown()?.run == null)
        assertTrue(alices.macro(MacroCommand.SetQualifier(i, listOf(0), listOf(assertNotNull(slot.made)))))
        assertNull(refused(sim), "the reason goes with the change")
        assertTrue(alices.macro(MacroCommand.Repeat(1)), "${refused(sim)}")
        sim.settle()
        assertEquals(life + 2, life(sim, sim.alice))
    }

    // STK-248, CR 400.7 (spec point 3): a land sacrificed and returned from the graveyard: "This exact one" follows the Ruins card
    @Test
    fun landLoopThisExactOne() {
        val cards = listOf(pit, excavator, ruins) + List(4) { well }
        val sim = game(cards + List(6) { pup }, cards)
        for (name in cards - ruins) cast(sim, name)
        val alices = sim.device(sim.alice)
        val r = alices.model.engine.player(sim.alice).hand.first { Macros.nameOf(alices.model, it) == ruins }
        assertIs<GameDevice.Acted.Sent>(alices.act(Input.PlayLand(sim.alice, r)))
        sim.settle()
        assertTrue(alices.macro(MacroCommand.Record))
        activate(sim, pit, answers(sim, ruins))
        activate(sim, excavator, answers(sim, ruins))
        assertTrue(alices.macro(MacroCommand.StopRecording))
        val target = draft(sim).last { it.kind == "Targets" }.slots.single()
        assertEquals(ruins, target.name)
        assertIs<Qualifier.ThisExact>(target.qualifier)
        val life = life(sim, sim.alice)
        assertTrue(alices.macro(MacroCommand.Repeat(3)))
        sim.settle()
        assertEquals(life + 3, life(sim, sim.alice))
        assertTrue(sim.server.state().let { m -> m.engine.battlefield.any { Macros.nameOf(m, it) == ruins } }, "the Ruins back on the battlefield")
    }

    // STK-251, STK-249 (spec point 6): a question no longer asked: with the Cub gone the Altar's sacrifice has one choice (the engine makes
    // it), so the recorded step answering it finds no question: the repeat doesn't begin and the review says why
    @Test
    fun aQuestionNoLongerAskedStops() {
        val sim = recorded(wells = 4)
        val alices = sim.device(sim.alice)
        val choice = draft(sim).indexOfFirst { it.kind == "ChooseObjects" }
        activate(sim, altar, answers(sim, pup))
        val head = sim.server.head
        assertTrue(!alices.macro(MacroCommand.Repeat(3)))
        sim.settle()
        assertEquals(head, sim.server.head, "nothing of the round made")
        assertEquals("step ${choice + 1}, the game doesn't ask for “${draft(sim)[choice].text}” this time", refused(sim))
    }

    // STK-253, STK-251 (spec points 10, 11): a repeat of 200 rounds (the most; 201 refused) made and played back on the other
    // device, its size and time measured for the log (no timing asserted): the events it makes and what they cost
    @Test
    fun twoHundredRounds() {
        val cards = listOf(revenant, altar, freeMender)
        val sim = game(cards + List(10) { pup }, cards)
        for (name in cards) cast(sim, name)
        val alices = sim.device(sim.alice)
        assertTrue(alices.macro(MacroCommand.Record), "${alices.recentRecord(4)}")
        activate(sim, altar, answers(sim))
        activate(sim, freeMender, answers(sim))
        assertTrue(alices.macro(MacroCommand.StopRecording), "${alices.recentRecord(4)}")
        assertTrue(!alices.macro(MacroCommand.Repeat(Macros.MAX_ROUNDS + 1)), "201 rounds refused")
        val life = life(sim, sim.alice)
        val events = sim.server.line().size
        val clock = kotlin.time.TimeSource.Monotonic
        val start = clock.markNow()
        assertTrue(alices.macro(MacroCommand.Repeat(Macros.MAX_ROUNDS)), "${alices.recentRecord(4)}")
        // Each event reaches Bob as it is made, faster than his playback shows them, and what his table needs is worked out after each, as in the
        // app. He resolves at the first point; on Quick with nothing to respond with his playback goes on from there
        val bobs = sim.device(sim.bob)
        var hers = kotlin.time.Duration.ZERO
        var his = kotlin.time.Duration.ZERO
        var arrived = 0
        var told = false
        while (true) {
            val making = clock.markNow()
            sim.automatically { alices.advance(sim.now) }
            val sent = alices.take(sim.now)
            hers += making.elapsedNow()
            if (sent.isEmpty()) break
            for (action in sent) {
                sim.handleFor(sim.alice, action)
                val at = clock.markNow()
                sim.deliver(sim.bob)
                if ((bobs.status as? GameDevice.Status.Stopped)?.event?.macro?.first == true) {
                    assertIs<GameDevice.Acted.Confirmed>(bobs.act(Input.PassPriority(sim.bob)))
                    told = true
                } else if (++arrived % 3 == 0) bobs.step()
                assertNotNull(bobs.move)
                val rest = bobs.rest()
                if (told && bobs.session.behind) assertEquals(sim.server.head, rest?.at, "${bobs.recentRecord(3)}")
                his += at.elapsedNow()
            }
            sim.deliver(sim.alice)
        }
        val made = clock.markNow()
        assertEquals(life + Macros.MAX_ROUNDS, life(sim, sim.alice))
        val count = sim.server.line().size - events
        val bytes = sim.server.line().takeLast(count).sumOf { sim.server.history.codec.encodeEvent(it).toString().length }
        sim.flush(sim.bob)
        sim.deliver(sim.bob)
        assertTrue(bobs.session.buffered.size > count / 2, "${bobs.session.buffered.size} of $count events still to show")
        val back = clock.markNow()
        assertTrue(bobs.macro(MacroCommand.Skip(null)))
        val shown = clock.markNow()
        assertEquals(sim.server.head, bobs.session.localHead, "Bob's playback skipped to its end")
        assertIs<GameDevice.Undo.Free>(bobs.undoTap())
        assertIs<GameDevice.Undo.Free>(bobs.undoTap())
        val undone = clock.markNow()
        assertEquals(1, bobAt(sim).macro!!.round, "back at its first point")
        println("Macro 200 rounds: $count events (${count / Macros.MAX_ROUNDS} a round), $bytes bytes encoded; made, taken by the simulated server and " +
            "followed on the other device in ${made - start}, $hers of it making them, $his following; there the rest skipped to its end in " +
            "${shown - back}, gone back over twice in ${undone - shown}")
    }
}
