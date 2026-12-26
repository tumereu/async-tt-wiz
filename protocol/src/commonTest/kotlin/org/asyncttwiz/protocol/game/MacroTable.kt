package org.asyncttwiz.protocol.game

import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The table the macros' device tests play on: the invented cards of their loops, and Alice's and Bob's hands on [DeviceSim]. */
internal abstract class MacroTable {
    protected val revenant = Cards.invent("Opal Revenant", "{0}", "Creature — Spirit",
        "Persist (When this creature dies, if it had no -1/-1 counters on it, return it to the battlefield under its owner's control with a -1/-1 counter on it.)", "2/2")
    protected val altar = Cards.invent("Opal Altar", "{0}", "Artifact", "Sacrifice a creature: You gain 1 life.")
    protected val mender = Cards.invent("Opal Mender", "{0}", "Artifact", "{1}: Remove a -1/-1 counter from target creature.")
    protected val freeMender = Cards.invent("Opal Salvemender", "{0}", "Artifact", "{0}: Remove a -1/-1 counter from target creature.")
    protected val well = Cards.invent("Opal Well", "{0}", "Artifact", "{T}: Add {C}.")
    protected val pup = Cards.invent("Opal Cub", "{0}", "Creature — Dog", "", "1/1")
    protected val witness = Cards.invent("Opal Witness", "{0}", "Enchantment", "Whenever a creature enters, you may gain 1 life.")
    protected val station = Cards.invent("Opal Station", "{0}", "Artifact",
        "{T}, Sacrifice an artifact: You gain 1 life.\nWhenever an artifact you control enters, you may untap this artifact.")
    protected val recycler = Cards.invent("Opal Recycler", "{0}", "Artifact",
        "Whenever an artifact you control is put into a graveyard from the battlefield, create a 1/1 colorless Thopter artifact creature token with flying.")
    protected val crane = Cards.invent("Opal Crane", "{0}", "Artifact", "{1}: Return target artifact card from your graveyard to the battlefield.")
    protected val trinket = Cards.invent("Opal Trinket", "{0}", "Artifact", "")
    protected val ruins = Cards.invent("Opal Ruins", null, "Land", "{T}: Add {R}.")
    protected val pit = Cards.invent("Opal Pit", "{0}", "Artifact", "Sacrifice a land: You gain 1 life.")
    protected val excavator = Cards.invent("Opal Excavator", "{0}", "Artifact", "{1}: Return target land card from your graveyard to the battlefield.")
    protected val lens = Cards.invent("Opal Lens", "{0}", "Artifact", "{0}: Target player reveals their hand.")
    protected val snare = Cards.invent("Opal Snare", "{0}", "Instant", "Destroy target artifact.")
    protected val herald = Cards.invent("Opal Herald", "{0}", "Artifact", "{0}: Reveal a card from your hand.")
    protected val ember = Cards.invent("Opal Ember", "{0}", "Artifact", "{0}: Put a +1/+1 counter on target creature.")
    protected val press = Cards.invent("Opal Press", "{0}", "Artifact", "Sacrifice two creatures: You gain 1 life.")
    protected val chime = Cards.invent("Opal Chime", "{0}", "Artifact", "{0}: You gain 1 life.")
    protected val brand = Cards.invent("Opal Brand", "{0}", "Artifact", "{0}: Each opponent loses 4 life.")
    protected val vial = Cards.invent("Opal Vial", "{0}", "Artifact", "{T}, Sacrifice this artifact: You gain 1 life.")
    protected val forge = Cards.invent("Opal Forge", "{0}", "Artifact", "Sacrifice an artifact: You gain 1 life.")
    protected val golem = Cards.invent("Opal Golem", "{0}", "Artifact Creature — Golem", "", "1/1")
    protected val mourner = Cards.invent("Opal Mourner", "{0}", "Enchantment", "Whenever a creature you control dies, you gain 1 life.")
    protected val kiln = Cards.invent("Opal Kiln", "{0}", "Artifact", "Discard a card: You gain 1 life.")
    protected val cradle = Cards.invent("Opal Cradle", "{0}", "Artifact",
        "{T}: Create a 1/1 colorless Thopter artifact creature token with flying.\nWhenever a creature enters, you may untap this artifact.")
    protected val banner = Cards.invent("Opal Banner", "{0}", "Enchantment", "Whenever a creature you control dies, put a +1/+1 counter on each creature you control.")
    protected val phantom = Cards.invent("Opal Phantom", "{0}", "Creature — Spirit", "You may cast this card from your graveyard.", "1/1")
    protected val lender = Cards.invent("Opal Lender", "{0}", "Artifact", "{0}: Until end of turn, target creature gains \"Sacrifice this creature: You gain 1 life.\"")
    protected val nest = Cards.invent("Opal Nest", "{0}", "Artifact", "{0}: Create two 1/1 green Dog creature tokens.")
    protected val spark = Cards.invent("Opal Spark", "{0}", "Artifact", "{0}: This artifact deals 3 damage divided as you choose among one, two, or three targets.")
    protected val drums = Cards.invent("Opal Drums", "{0}", "Artifact",
        "{0}: Untap all creatures you control. After this main phase, there is an additional combat phase followed by an additional main phase. Activate only as a sorcery.")
    protected val racer = Cards.invent("Opal Racer", "{0}", "Creature — Dog", "Haste", "1/1")
    protected val gift = Cards.invent("Opal Gift", "{0}", "Artifact", "{0}: Target opponent creates a 1/1 colorless Spirit creature token.")
    protected val tower = Cards.invent("Opal Tower", "{0}", "Artifact", "{33}: You gain 1 life.")
    protected val spring = Cards.invent("Opal Spring", "{0}", "Artifact", "{0}: Untap all nonland permanents you control.")
    protected val keener = Cards.invent("Opal Keener", "{0}", "Creature — Spirit", "Whenever another creature you control dies, you may gain 1 life.", "1/1")
    protected val reaver = Cards.invent("Opal Reaver", "{0}", "Creature — Spirit", "Whenever another creature you control dies, you may draw a card.", "1/1")

    protected val rouser = Cards.invent("Opal Rouser", "{0}", "Creature — Dog", "Haste\nWhenever this creature deals combat damage to a player, untap all nonland permanents you control.", "1/1")
    protected val seer = Cards.invent("Opal Seer", "{0}", "Creature — Spirit", "Haste\nWhenever this creature deals combat damage to a player, draw a card.", "1/1")
    protected val chanter = Cards.invent("Opal Chanter", "{0}", "Artifact", "{1}: You gain 1 life.")
    protected val surge = Cards.invent("Opal Surge", "{X}", "Sorcery", "You gain X life.")
    protected val wall = Cards.invent("Opal Wall", "{0}", "Creature — Wall", "Defender, haste", "0/4")
    protected val shade = Cards.invent("Opal Shade", "{0}", "Creature — Spirit",
        "Persist (When this creature dies, if it had no -1/-1 counters on it, return it to the battlefield under its owner's control with a -1/-1 counter on it.)", "2/2")
    protected val scales = Cards.invent("Opal Scales", "{0}", "Enchantment",
        "If one or more +1/+1 counters would be put on a creature you control, that many plus one +1/+1 counters are put on it instead.")
    protected val grove = Cards.invent("Opal Grove", "{0}", "Enchantment",
        "If one or more +1/+1 counters would be put on a creature you control, twice that many +1/+1 counters are put on that creature instead.")
    protected val marshal = Cards.invent("Opal Marshal", "{0}", "Enchantment",
        "Whenever a Golem you control dies, tap target creature.\nWhenever a Dog you control dies, untap target creature.")
    protected val loaner = Cards.invent("Opal Loaner", "{0}", "Artifact",
        "{0}: Until end of turn, target creature gains \"{1}, Sacrifice this creature: You gain 1 life.\"")
    protected val swarm = Cards.invent("Opal Swarm", "{0}", "Artifact", "{0}: Create twenty 1/1 green Dog creature tokens. Activate only as a sorcery.")
    protected val cheer = Cards.invent("Opal Cheer", "{0}", "Enchantment", "Whenever a creature you control enters, you gain 1 life.")
    protected val breeder = Cards.invent("Opal Breeder", "{0}", "Enchantment", "Whenever a Dog you control enters, you may create a 1/1 green Dog creature token.")
    protected val ledger = Cards.invent("Opal Ledger", "{0}", "Enchantment", "Whenever you gain life, you may draw a card.")
    protected val demand = Cards.invent("Opal Demand", "{0}", "Sorcery", "Target player discards a card.")
    protected val crucible = Cards.invent("Opal Crucible", "{0}", "Artifact", "Sacrifice a creature: Add {C}.")
    protected val tinker = Cards.invent("Opal Tinker", "{0}", "Artifact Creature — Construct", "Modular 1", "0/0")
    protected val glider = Cards.invent("Opal Glider", "{0}", "Artifact Creature — Thopter", "Flying\nModular 1", "0/0")
    protected val piper = Cards.invent("Opal Piper", "{0}", "Creature — Dog", "Whenever a creature you control dies, put a +1/+1 counter on each creature you control.", "1/1")
    protected val carver = Cards.invent("Opal Carver", "{0}", "Creature — Dog", "Whenever a creature you control dies, create a 1/1 green Dog creature token.", "1/1")
    protected val fen = Cards.invent("Opal Fen", null, "Land", "{T}: Add {C}.\n{T}: Add {G}.")
    protected val prism = Cards.invent("Opal Prism", "{0}", "Artifact", "{T}: Add one mana of any type that a land you control could produce.")
    protected val envoy = Cards.invent("Opal Envoy", "{1}", "Creature — Human", "Cascade", "1/1")

    protected fun names(sim: DeviceSim, p: PlayerId): List<String> = sim.device(p).model.let { m ->
        m.engine.player(p).hand.map { Macros.nameOf(m, it) } }

    protected fun onField(m: GameModel, name: String): ObjectId = m.engine.battlefield.first { Macros.nameOf(m, it) == name }

    protected fun mainOf(sim: DeviceSim, p: PlayerId) = sim.server.state().engine.let {
        it.turn.active == p && it.turn.step == TurnStep.PrecombatMain && it.stack.isEmpty() && it.pending == null }

    /** A game where Alice holds every card of [needed] (the first seed that deals them), both kept, in Alice's turn 1. */
    protected fun game(alice: List<String>, needed: List<String>, bob: List<String> = List(30) { pup }, hand: Int = alice.size - 3): DeviceSim {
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

    protected fun cast(sim: DeviceSim, name: String) {
        val d = sim.device(sim.alice)
        val card = d.model.engine.player(sim.alice).hand.first { Macros.nameOf(d.model, it) == name }
        assertIs<GameDevice.Acted.Sent>(d.act(Input.Cast(sim.alice, card)), "cast $name: ${d.recentRecord(4)}")
        sim.settle()
        resolve(sim)
    }

    /** Alice presses Resolve over her spells, abilities and triggers where her device doesn't pass by itself, answering her own
     * "you may" yes; Bob answers his question. */
    protected fun resolve(sim: DeviceSim) {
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

    /** Alice presses Resolve where she stands: sent, or confirmed where Bob's phone had assumed her pass already (it does where she began the point herself, HIS-096). */
    protected fun passes(sim: DeviceSim) {
        val d = sim.device(sim.alice)
        val acted = d.act(Input.PassPriority(sim.alice))
        assertTrue(acted is GameDevice.Acted.Sent || acted == GameDevice.Acted.Confirmed, "$acted: ${d.status} ${d.recentRecord(5)}")
        sim.settle()
    }

    /** What Alice is asked about her recording now. */
    protected fun asked(sim: DeviceSim): MacroAsk? = sim.device(sim.alice).macroShown()?.recording?.takeIf { !it.reviewing }?.ask

    /** The readings offered for what she is asked about. */
    protected fun readings(sim: DeviceSim): List<List<Qualifier>> = assertNotNull(sim.device(sim.alice).macroShown()?.recording).let { draft ->
        val ask = assertNotNull(draft.ask, "asked: ${sim.device(sim.alice).recentRecord(5)}")
        draft.steps[ask.step].picks.single { it.slots == ask.slots }.readings }

    /** Alice says what she means by the choice she is asked about: the reading said as [meaning]. */
    protected fun says(sim: DeviceSim, meaning: String? = this.meaning) {
        val d = sim.device(sim.alice)
        val ask = assertNotNull(asked(sim))
        val said = readings(sim).let { all -> if (meaning == null) all.first() else assertNotNull(all.firstOrNull { Macros.label(it) == meaning }, "$meaning in ${all.map(Macros::label)}") }
        assertTrue(d.macro(MacroCommand.SetQualifier(ask.step, ask.slots, said)), "${d.recentRecord(5)}")
        sim.settle()
    }

    /** What Alice means where she is asked as a test plays on (null: the reading offered first). */
    protected var meaning: String? = null

    /** The words Alice's band has for her repeat ended. */
    protected fun ended(sim: DeviceSim): String? = sim.device(sim.alice).macroShown()?.run?.let { Macros.ended(it, sim.alice) { _ -> "Bob" } }

    /** The review's reason why the repeat asked for couldn't begin, as Alice reads it. */
    protected fun refused(sim: DeviceSim): String? = sim.device(sim.alice).macroShown()?.recording?.refused?.let { Macros.why(it, sim.alice) { _ -> "Bob" } }

    /** Alice's answers in her flows: the Revenant to sacrifice or target, the suggested payment. */
    protected fun answers(sim: DeviceSim, target: String = "Opal Revenant"): (GameModel) -> Input? = { m ->
        val d = m.engine.pending?.decision
        fun named(id: ObjectId) = Macros.nameOf(m, id).startsWith(target)
        if (d == null || d.player != sim.alice || d is Decision.Random) null else when (d) {
            is Decision.ChooseObjects -> Input.Answer(d.id, Answer.Objects(listOf(d.options.first(::named))))
            is Decision.Targets -> Input.Answer(d.id, Answer.Targets(listOf(d.options.filterIsInstance<TargetRef.Object>().first { named(it.id) })))
            is Decision.ManaPayment -> Input.Answer(d.id, Answer.ManaPayment(d.suggestion))
            else -> null
        }
    }

    protected fun activate(sim: DeviceSim, source: String, follow: (GameModel) -> Input?) {
        use(sim, source, follow = follow)
        // A question that comes once the ability is on the Stack (the order of triggers)
        val d = sim.device(sim.alice)
        follow(d.model)?.let { assertIs<GameDevice.Acted.Sent>(d.act(it, follow = follow), "$it: ${d.recentRecord(5)}"); sim.settle() }
        resolve(sim)
    }

    /** Alice activates [source]'s ability and presses nothing more ([only]: whose devices go on then). */
    protected fun use(sim: DeviceSim, source: String, only: List<PlayerId> = listOf(sim.alice, sim.bob), follow: (GameModel) -> Input?) {
        val d = sim.device(sim.alice)
        val s = d.model.engine
        val id = onField(d.model, source)
        val input = Engine.options(s, sim.alice, EnginePreferences.of(s)).filterIsInstance<Input.Activate>().first { it.source == id }
        assertIs<GameDevice.Acted.Sent>(d.act(input, follow = follow), "activate $source")
        sim.settle(only = only)
    }

    protected fun life(sim: DeviceSim, p: PlayerId) = sim.server.state().engine.player(p).life

    /** [p]'s device shown up to the head, confirming the other player's assumptions about them on the way. */
    protected fun catchUp(sim: DeviceSim, p: PlayerId) {
        val d = sim.device(p)
        repeat(50) {
            if (!d.session.behind) return
            if (d.status == GameDevice.Status.CatchUp) d.play()
            (d.status as? GameDevice.Status.Stopped)?.let { d.act(it.assumed) } ?: d.playToStop()
            sim.settle()
        }
    }

    /** Bob's device waits for him wherever he could pass, so Alice's assumes his pass only where her own setting says so. */
    protected fun bobInControl(sim: DeviceSim) {
        val bobs = sim.device(sim.bob)
        bobs.settings(bobs.settings.copy(mode = ResponseMode.FullControl)); sim.settle()
        assertEquals(ResponseMode.FullControl, sim.device(sim.alice).opponentMode)
    }

    /** Bob passes by hand where he stands, his device again by itself from there on. */
    protected fun bobPasses(sim: DeviceSim) {
        val bobs = sim.device(sim.bob)
        sim.deliver(sim.bob)
        catchUp(sim, sim.bob)
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.PassPriority(sim.bob)), "${bobs.status} ${bobs.recentRecord(5)}")
        bobs.settings(bobs.settings.copy(mode = ResponseMode.AutoSkip)); sim.settle()
        catchUp(sim, sim.alice)
    }

    /** Alice and Bob pass by hand, each where their phone waits for them, until [done] (nothing is left on the Stack): at a point where Bob did something last,
     * her phone waits for his own passes (HIS-096). */
    protected fun bothPass(sim: DeviceSim, done: (GameModel) -> Boolean = { it.engine.stack.isEmpty() }) {
        repeat(12) {
            for (p in listOf(sim.alice, sim.bob)) {
                val d = sim.device(p)
                if (!done(sim.server.state()) && d.status == GameDevice.Status.YourMove) {
                    assertIs<GameDevice.Acted.Sent>(d.act(Input.PassPriority(p)), "${d.recentRecord(5)}"); sim.settle()
                }
            }
        }
        assertTrue(done(sim.server.state()), "stack ${sim.server.state().engine.stack}; Alice ${sim.device(sim.alice).status}, Bob ${sim.device(sim.bob).status}")
    }

    /** Bob answers his Witness's "you may gain 1 life" yes with Remember on, when it is asked. */
    protected fun bobAnswers(sim: DeviceSim) {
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
    protected fun recorded(wells: Int, bob: List<String> = List(30) { pup }, beforeRecording: (DeviceSim) -> Unit = {}): DeviceSim {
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

    /** Alice sacrifices exactly [ids] to [source]'s ability, and it resolves. */
    protected fun sacrifices(sim: DeviceSim, source: String, ids: List<ObjectId>) = activate(sim, source, sacrificing(sim, ids))

    protected fun sacrificing(sim: DeviceSim, ids: List<ObjectId>): (GameModel) -> Input? = { m ->
        (m.engine.pending?.decision as? Decision.ChooseObjects)?.takeIf { it.player == sim.alice }?.let { Input.Answer(it.id, Answer.Objects(ids)) } }

    /** Alice's creatures named [name], the one that entered first first. */
    protected fun byAge(sim: DeviceSim, name: String): List<ObjectId> = sim.device(sim.alice).model.let { m ->
        m.engine.battlefield.filter { Macros.nameOf(m, it) == name && m.engine.obj(it)?.owner == sim.alice }.sortedBy { m.engine.obj(it)!!.timestamp } }

    /** Alice's persist loop repeated [rounds] times while Bob, holding [bob]'s cards and in [mode], was away; then everything reaches him. */
    protected fun repeatedWhileAway(rounds: Int, mode: ResponseMode, bob: List<String> = List(30) { snare }, beforeRecording: (DeviceSim) -> Unit = {}): DeviceSim {
        val sim = recorded(wells = rounds + 1, bob = bob, beforeRecording = beforeRecording)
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

    /** Bob casts [spell] from his hand where he stands, at [target] when it has one; nothing is sent yet. */
    protected fun bobCasts(sim: DeviceSim, spell: String, target: String? = null) {
        val bobs = sim.device(sim.bob)
        val held = bobs.model.engine.player(sim.bob).hand.first { Macros.nameOf(bobs.model, it) == spell }
        val at = target?.let { onField(bobs.model, it) }
        assertIs<GameDevice.Acted.Sent>(bobs.act(Input.Cast(sim.bob, held)) { m ->
            (m.engine.pending?.decision as? Decision.Targets)?.takeIf { it.player == sim.bob && at != null }?.let { d ->
                Input.Answer(d.id, Answer.Targets(listOf(TargetRef.Object(at!!)))) } }, "$spell: ${bobs.status} ${bobs.recentRecord(5)}")
    }

    /** Both devices show the server's line as it is there and neither had to load the game again; the line is what the engine makes of its inputs, and it showed
     * nobody a card before its time. */
    protected fun sound(sim: DeviceSim) {
        for (p in listOf(sim.alice, sim.bob)) {
            val d = sim.device(p)
            assertTrue(!d.needsReload, "${p.value} loads again: ${d.recentRecord(12)}")
            assertEquals(sim.server.heads[p], d.session.localHead, "${p.value} stands where the server has them: ${d.recentRecord(8)}")
            assertTrue(d.model.sameAs(sim.server.stateAt(d.session.localHead)), "${p.value}'s board: ${d.recentRecord(8)}")
        }
        assertEquals(emptyList(), sim.equivalence())
        assertEquals(emptyList(), sim.leaks)
    }

    /** What Bob's device sends goes to the server and its answers come back to him. */
    protected fun bobSends(sim: DeviceSim) { sim.flush(sim.bob); sim.deliver(sim.bob) }

    /** Bob's stop now: the assumed event he stands before. */
    protected fun bobAt(sim: DeviceSim): GameEvent = sim.device(sim.bob).let { d ->
        assertIs<GameDevice.Status.Stopped>(d.status, "${d.recentRecord(5)}").event }

    /** Bob presses Resolve where he stands and plays on to his next stop. */
    protected fun bobResolves(sim: DeviceSim) {
        val d = sim.device(sim.bob)
        assertIs<GameDevice.Acted.Confirmed>(d.act(Input.PassPriority(sim.bob)))
        d.playToStop()
        bobSends(sim)
    }

    /** The events of [round] of the repeat assumed about Bob, in order: his points of it. */
    protected fun points(sim: DeviceSim, round: Int) = sim.server.line().filter { it.macro?.round == round && it.assumed?.assumedBy == sim.alice }

    /** Alice puts her triggers on the Stack so that [first]'s resolves first (CR 603.3b), [others] her other answers. */
    protected fun resolvingFirst(sim: DeviceSim, first: String, others: (GameModel) -> Input?): (GameModel) -> Input? = { m ->
        (m.engine.pending?.decision as? Decision.OrderTriggers)?.takeIf { it.player == sim.alice }?.let { d ->
            Input.Answer(d.id, Answer.Order(d.triggers.sortedBy { t -> t.source?.let { Macros.nameOf(m, it) } == first }.map { it.index })) } ?: others(m) }

    /** Alice goes from her main phase to combat, attacks Bob with [name], and is at her next main phase. */
    protected fun attacks(sim: DeviceSim, name: String) {
        val d = sim.device(sim.alice)
        /** She passes wherever her phone waits for her on the way, as it does while she records. */
        fun on(to: TurnStep) {
            repeat(10) {
                if (d.model.engine.turn.step == to || d.status != GameDevice.Status.YourMove) return@repeat
                assertIs<GameDevice.Acted.Sent>(d.act(Input.PassPriority(sim.alice)), "${d.recentRecord(5)}")
                sim.settle()
            }
            assertEquals(to, d.model.engine.turn.step, "${d.status} ${d.recentRecord(5)}")
        }
        on(TurnStep.DeclareAttackers)
        assertIs<GameDevice.Acted.Sent>(d.act(Input.DeclareAttackers(sim.alice, listOf(Attack(onField(d.model, name), TargetRef.Player(sim.bob))))), "${d.recentRecord(5)}")
        sim.settle()
        on(TurnStep.PostcombatMain)
    }

    /** The artifact loop's game: Alice casts the Station, the Recycler, the Crane, the Trinket and [wells] Wells, then records one
     * round: the Station sacrificing the Trinket (the Recycler makes a Thopter, whose entering untaps the Station), the Station
     * sacrificing that Thopter (another one made), the Crane returning the Trinket from her graveyard. */
    protected fun artifacts(wells: Int, meaning: String? = null): DeviceSim {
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

    protected fun thopters(sim: DeviceSim) = sim.server.state().let { m -> m.engine.battlefield.count { Macros.nameOf(m, it).startsWith("Thopter") } }

    /** The steps of the recording under review. */
    protected fun draft(sim: DeviceSim) = assertNotNull(sim.device(sim.alice).macroShown()?.recording).steps

    /** The step sacrificing the Thopter and its slot. */
    protected fun thopterChoice(sim: DeviceSim): Int = draft(sim).indexOfFirst { s -> s.kind == "ChooseObjects" && s.slots.single().token }

    protected fun answersMay(sim: DeviceSim, yes: Boolean, only: List<PlayerId> = listOf(sim.alice, sim.bob)) {
        val d = sim.device(sim.alice)
        val may = assertIs<Decision.May>(d.model.engine.pending?.decision, "${d.status} ${d.recentRecord(5)}")
        assertIs<GameDevice.Acted.Sent>(d.act(Input.Answer(may.id, Answer.YesNo(yes))), "${d.recentRecord(5)}"); sim.settle(only = only)
    }

    protected fun tokens(sim: DeviceSim) = sim.server.state().let { m -> m.engine.battlefield.count { m.engine.obj(it)?.token == true } }
}
