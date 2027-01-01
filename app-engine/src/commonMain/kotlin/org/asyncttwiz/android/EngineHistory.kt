package org.asyncttwiz.android

import arcanum.engine.Host
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import org.asyncttwiz.automatum.ObjectAnswers
import arcanum.engine.input.Input
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import arcanum.engine.state.status
import org.asyncttwiz.protocol.HistoryIcon
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.TurnPosition
import org.asyncttwiz.protocol.game.EntryStep
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.MainPress
import org.asyncttwiz.protocol.game.StackControl
import org.asyncttwiz.protocol.game.TableChange as GameTableChange
import org.asyncttwiz.appui.bigIntegerOf
import org.asyncttwiz.appui.minus
import org.asyncttwiz.appui.toBigIntegerOrNull

/**
 * Short texts of engine events (I-D56 step D: the strip, the timeline, the event chip, the Undo dialog and the notes):
 * who did what, from the viewer's side (HIS-091), never naming what the viewer can't see in [state] (HIS-062: hidden
 * cards read "a card").
 */
object EngineEventText {
    fun of(event: GameEvent, state: GameState?, viewer: String, names: Map<String, String>, departed: Departed, sight: Sight? = null): String =
        withMacro(plain(event, state, viewer, names, departed, sight), event, viewer, names)

    /**
     * Macros (owner 2026-12-06, spec point 6): [text] of an event of a repeat with, on its first event, who repeats what ("Alice repeats a
     * 6-step macro ×100") and, on its last one, how it ended, from the viewer's side ("Stopped after 37 of 100: step 3, …", "Stopped after 12 of
     * 100: Alice stopped it", "Repeated 100 times").
     */
    private fun withMacro(text: String, event: GameEvent, viewer: String, names: Map<String, String>): String {
        val mark = event.macro ?: return text
        fun named(id: String) = org.asyncttwiz.automatum.PlayerNames.of(names, id, "The other player", "EngineEventText")
        val who = if (event.author == viewer) "You" else named(event.author)
        val parts = listOfNotNull(text.takeIf { it.isNotEmpty() },
            "$who ${if (event.author == viewer) "repeat" else "repeats"} ${org.asyncttwiz.protocol.game.Macros.sized(mark.steps)} ×${mark.rounds}".takeIf { event.parentId == mark.run },
            org.asyncttwiz.protocol.game.Macros.ended(mark, PlayerId(viewer)) { named(it.value) })
        return parts.joinToString(" · ")
    }

    private fun plain(event: GameEvent, state: GameState?, viewer: String, names: Map<String, String>, departed: Departed, sight: Sight?): String {
        val text = pilePicks(coinFlips(libraryExiles(acted(event, state, viewer, names, departed, sight), event, viewer, names), event, viewer, names),
            event, viewer, names)
        // HIS-091, TBL-133 (owner 2026-11-16): a secret choice the event revealed is named to everyone, after what was done
        // ("Bob activated Ember Lineup's ability · Bob revealed: Goblin"); before it, nobody but its chooser read its value
        val reveals = org.asyncttwiz.automatum.SecretChoices.revealed(event.engine?.changes.orEmpty(), state)
        if (reveals.isEmpty()) return text
        val revealed = reveals.map { org.asyncttwiz.automatum.SecretChoices.text(it, state, viewer, names) }
        val shown = (listOf(text).filter { it.isNotEmpty() } + revealed).joinToString(" · ")
        // Once per event and viewer: the texts are asked for again and again (the strip, the chip, the Undo dialog)
        if (firstReveal("${event.id}/$viewer")) {
            AppLog.info("game", "Secret choice revealed in ${event.id} by ${event.author.take(8)}: " +
                reveals.joinToString { "${it.source} ${it.key}=${it.value} known by ${it.player?.value?.take(8)}" } + "; reads \"$shown\" for ${viewer.take(8)}")
        }
        return shown
    }

    /**
     * HIS-234 (owner 2026-11-19, N18): [text] with the cards [event] exiled face up from a library after it, by library
     * ("Bob's Bre of Clan Stoutarm's ability resolved · Exiled from Bob's library: Plains, Mountain"): they are public once
     * there, so every player reads them (HIS-062).
     */
    private fun libraryExiles(text: String, event: GameEvent, viewer: String, names: Map<String, String>): String {
        val lists = org.asyncttwiz.protocol.game.GameDevice.libraryExileTexts(event, viewer, names)
        if (lists.isEmpty()) return text
        return (listOf(text).filter { it.isNotEmpty() } + lists).joinToString(" · ")
    }

    /**
     * HIS-283 (problem report FGB6Z9, owner 2026-12-12): [text] with each coin flip [event] made after it, in order, by who flipped
     * and how it came out ("Bob's Ember Reliquary's ability resolved · Bob lost the flip", "You won the flip"; a flip nobody calls, "Bob
     * flipped a coin: heads"), for both players.
     */
    private fun coinFlips(text: String, event: GameEvent, viewer: String, names: Map<String, String>): String {
        val flips = EngineChanges.coinFlips(event)
        if (flips.isEmpty()) return text
        return (listOf(text).filter { it.isNotEmpty() } + flips.map { coinFlipText(it, viewer, names) }).joinToString(" · ")
    }

    /** HIS-302: [text] with each pile [event] picked at random after it, in order ([PileWords.pickedText]), for every player. */
    private fun pilePicks(text: String, event: GameEvent, viewer: String, names: Map<String, String>): String =
        (listOf(text).filter { it.isNotEmpty() } + picks(event).map { PileWords.pickedText(it, event, viewer, names) }).joinToString(" · ")

    private fun picks(event: GameEvent) = event.engine?.changes.orEmpty()
        .mapNotNull { (it as? Change.Happened)?.event as? arcanum.engine.change.GameEvent.PilePicked }

    /** HIS-283: one coin flip's words from [viewer]'s side: "You won the flip", "Bob lost the flip"; (owner, 2026-12-23) a flip that only
     * asks heads or tails, which nobody wins or loses (CR 705.2), how it came up: "Bob flipped a coin: heads", "You flipped a coin: tails". */
    fun coinFlipText(flip: CoinFlip, viewer: String, names: Map<String, String>): String =
        if (flip.called) "${coinFlipper(flip, viewer, names)} ${if (flip.won) "won" else "lost"} the flip"
        else "${coinFlipper(flip, viewer, names)} flipped a coin: ${coinSide(flip)}"

    /** HIS-283, TBL-249: the side a flip nobody calls came up (CR 705.2): "heads" or "tails". */
    fun coinSide(flip: CoinFlip): String = if (flip.won) "heads" else "tails"

    /** TBL-249: who flipped, as the event texts name players: "You" for [viewer], else the player's name. */
    fun coinFlipper(flip: CoinFlip, viewer: String, names: Map<String, String>): String =
        if (flip.player == viewer) "You" else org.asyncttwiz.automatum.PlayerNames.of(names, flip.player, "The other player", "EngineEventText")

    /** The events (by event and viewer) whose reveal was logged ([of]), the latest 64; read from any thread. */
    @OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
    private val revealsLogged = kotlin.concurrent.atomics.AtomicReference(emptyList<String>())

    /** Whether [key]'s reveal is logged for the first time now (remembering it). */
    @OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
    private fun firstReveal(key: String): Boolean {
        while (true) {
            val logged = revealsLogged.load()
            if (key in logged) return false
            if (revealsLogged.compareAndSet(logged, (logged + key).takeLast(64))) return true
        }
    }

    /** What [event]'s acting input did, from [viewer]'s side (HIS-091). */
    private fun acted(event: GameEvent, state: GameState?, viewer: String, names: Map<String, String>, departed: Departed, sight: Sight?): String {
        fun who(player: PlayerId) = if (player.value == viewer) "You" else org.asyncttwiz.automatum.PlayerNames.of(names, player.value, "The other player", "EngineEventText")
        // HIS-298: the server's admin is no player, so no name is looked for
        adminRewind(event)?.let { return adminRewindText(it) }
        fun author() = if (event.author == viewer) "You" else org.asyncttwiz.automatum.PlayerNames.of(names, event.author, "A player", "EngineEventText")
        fun card(id: ObjectId?): String = name(id, state, viewer, sight) ?: "a card"
        val step = event.engine?.steps?.firstOrNull { it.input != null }
        // HIS-091 (owner playtest 2026-11-04 #1, #2): only the player who assumed an answer reads it as assumed; to the
        // player it was assumed about it reads as their own answer, the same as if they had made it (passes read as
        // what they led to, §29.2)
        val assumed = if (step?.assumedBy?.value == viewer) " (assumed)" else ""
        // An assumed input is the other player's (§14: "Bob passes (assumed)"); an answer names no player, its event's author made it
        fun actor(): String = step?.assumedBy?.let { by -> names.keys.firstOrNull { it != by.value }?.let { who(PlayerId(it)) } }
            ?: author()
        val input = step?.input
        val text = firstInputText(event, input, step, state, viewer, names, departed, sight, ::who, ::author, ::actor, ::card, assumed)
        // HIS-288 (owner, 2026-12-15): the answers after the acting input, and what an answer's resolution ended in
        val (resolving, placing) = laterAnswers(event, state, viewer, names, departed, sight)
        val resolved = event.engine?.changes.orEmpty().any { it is Change.StackItemRemoved }
        val parts = when {
            input is Input.PassPriority && resolved -> resolving + text + placing
            input is Input.Answer -> listOf(text) + resolving + resolutionEnd(event, state, viewer, sight) + placing
            else -> listOf(text) + resolving + placing
        }
        return parts.filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private fun firstInputText(event: GameEvent, input: Input?, step: org.asyncttwiz.protocol.game.EngineStep?, state: GameState?, viewer: String,
        names: Map<String, String>, departed: Departed, sight: Sight?, who: (PlayerId) -> String, author: () -> String, actor: () -> String,
        card: (ObjectId?) -> String, assumed: String): String {
        return when (input) {
            null -> tableText(event, author())
            is Input.StartGame -> "The game began"
            // HIS-243 (owner 2026-11-21): a spell or ability names what it targeted as it went on the Stack; (owner 2026-11-29)
            // its announced values after its name and what was chosen as it was cast after its targets
            is Input.Cast -> spell(event, input).let { item ->
                "${who(input.player)} cast ${card(input.card)}" + announced(item.takeIf { name(input.card, state, viewer, sight) != null }) +
                    targeting(targets(item, state, viewer, names, input.player, departed, sight, event.id)) + chosen(event, state, viewer, names, departed, sight)
            }
            is Input.PlayLand -> "${who(input.player)} played ${card(input.card)}"
            // STK-046: an ability is named as its source's ability, never as if the card were cast; HIS-091 (owner playtest
            // 2026-11-07): cycling reads as cycling ("Bob cycled Fractured Sanity"), another keyword's ability by its keyword
            is Input.Activate -> activated(event, input).let { item ->
                activation(event, input, state, viewer, who(input.player), sight) + announced(item) +
                    targeting(targets(item, state, viewer, names, input.player, departed, sight, event.id)) + chosen(event, state, viewer, names, departed, sight)
            }
            // §29.2 (owner 2026-11-04): passes are implied: a pass reads only as what it led to ("Storm Spark resolved",
            // "Turn 3 → Bob", the new step); one that led to nothing shows nowhere ([hidden])
            is Input.PassPriority -> passOutcome(event, state, viewer, names, sight).orEmpty()
            // HIS-245 (owner 2026-11-21): what was attacked, with how many: "You attacked Bob with 2", "Bob attacked you with 1
            // and your Ember Sage with 1"
            is Input.DeclareAttackers -> if (input.attacks.isEmpty()) "${who(input.player)}: no attack"
                else "${who(input.player)} attacked " + listed(attacked(input, state, viewer, names, departed, sight, event.id).map { (target, count) -> "${target.text} with $count" })
            is Input.DeclareBlockers -> {
                // CMB-108: another player chose them ("you choose how those creatures block")
                val by = if (step?.assumedBy == null && event.author != input.player.value)
                    " (chosen by ${who(PlayerId(event.author)).let { if (it == "You") "you" else it }})" else ""
                if (input.blocks.isEmpty()) "${who(input.player)}: no blocks$assumed$by" else "${who(input.player)} blocked with ${input.blocks.size}$assumed$by"
            }
            is Input.SetupAnswer -> if (noCompanionOfAnother(event, viewer)) "" else when (input.answer) {
                Answer.Option("Keep") -> "${who(input.player)} kept$assumed"
                Answer.Option("Mulligan") -> "${who(input.player)} took a mulligan"
                else -> companionAhead(input, step, who(input.player)) { name(it, state, viewer, sight) } ?: "${who(input.player)} chose"
            }
            is Input.Answer -> if (noCompanionOfAnother(event, viewer)) "" else when (input.answer) {
                Answer.Option("Keep") -> "${actor()} kept$assumed"
                else -> answerText(event, input, step, state, viewer, names, departed, sight,
                    answerer(step, input)?.let { who(PlayerId(it)) } ?: actor(), assumed).text
            }
            is Input.Concede -> "${who(input.player)} conceded"
            is Input.AgreedResult -> "The result was agreed"
            else -> "${author()} acted"
        }
    }

    /**
     * Autoplay (owner 2026-12-06), SYS-063: who answered with [input], [step]'s own (not assumed) answer: the player whose decision
     * it answered, whichever device made it (a remembered answer or a Quick one-answer reply the other player's device gave for
     * them reads as theirs), or null when the step doesn't say ([acted] then names its author).
     */
    private fun answerer(step: org.asyncttwiz.protocol.game.EngineStep?, input: Input.Answer): String? {
        if (step == null || step.assumedBy != null) return null
        return step.changes.firstNotNullOfOrNull { (it as? Change.PendingSet)?.before?.decision?.takeIf { d -> d.id == input.decision }?.player }?.value
    }

    /** An answer's words ([answerText]) and the names in them with whose they are, which colour them (HIS-240). */
    private data class Answered(val text: String, val named: List<Named>)

    /**
     * HIS-288 (problem report 6QKG9L, owner 2026-12-14: choices are shown in the log): what [input] answered, by [who] (with
     * [assumed] after the words that say it): "Bob paid 4 life", "Bob didn't pay {1}", "Bob chose yes · You may draw a card.",
     * "Bob chose Pile 2", "Bob chose 3", "Bob chose X = 3", "Bob chose blue", "Bob chose Goblin", "Bob chose your Ember Cub",
     * "Bob targeted your Ember Cub", "Bob kept Ember Cub", "Bob divided: 2 to your Ember Cub and 1 to you". A decision asked once
     * per object ([ObjectAnswers]) names each object with its answer: while its step still asks, those this event answered
     * ("Bob chose · Bob's Ember Cub: pay 4 life"); in the event that ends it, every object's ("You chose · Bob's Ember Cub: paid 4
     * life · your Ember Sage: sacrificed"). A secret choice's answer is read only by its chooser (TBL-193), and so are a "you may" of a
     * card the reader couldn't see, declined (HIS-062, [hiddenSource]), and the order of a library's cards ("Bob ordered the cards",
     * [hiddenOrder]); "<who> chose" without the decision in [step].
     */
    private fun answerText(event: GameEvent, input: Input.Answer, step: org.asyncttwiz.protocol.game.EngineStep?, state: GameState?,
        viewer: String, names: Map<String, String>, departed: Departed, sight: Sight?, who: String, assumed: String): Answered {
        val before = step?.changes?.firstNotNullOfOrNull { (it as? Change.PendingSet)?.before?.takeIf { p -> p.decision.id == input.decision } }
            ?: return Answered("$who chose$assumed", emptyList())
        val decision = before.decision
        val seen = lazy { seen(state, viewer, sight) }
        val named = ArrayList<Named>()
        val merged = mergedCards(decision, event, state, viewer, names, departed)
        // HIS-288, HIS-062: a card of a library its chooser picked they saw in that choice, though it is hidden from them again since (a search, the order
        // cards go on top in): by name to them alone
        fun looked(id: ObjectId, shown: Named): Named {
            if (shown.card != null || decision.player.value != viewer || id !in (decision as? Decision.ChooseObjects)?.options.orEmpty()) return shown
            val library = arcanum.api.Zone.Library
            val now = state?.obj(id)
            val known = state?.let { arcanum.engine.Inspect.lastKnown(it, id) }
            val (name, owner) = when {
                now != null -> (now.definition?.faces?.getOrNull(now.face)?.name to now.owner).takeIf { now.zone == library }
                known != null -> (known.characteristics?.name?.takeIf { it.isNotEmpty() } to known.owner).takeIf { known.zone == library }
                else -> departed[id]?.takeIf { it.obj.zone == library }?.let { it.name to it.obj.owner }
            } ?: return shown
            return if (name == null || !shown.text.startsWith(HIDDEN_CARD)) shown else Named(name + shown.text.removePrefix(HIDDEN_CARD), owner.value, name)
        }
        fun obj(id: ObjectId) = (merged[id] ?: looked(id, target(TargetRef.Object(id), state, viewer, names, decision.player, seen, departed, event.id))).also { named += it }
        // HIS-062, CR 401.4 (Doomsday): cards the reader can't see, or of a library, read to everyone but their chooser by name, then the hidden
        // ones as a count, never in the order they were picked in: that is the order they are offered in to go on top of the library
        fun objects(ids: List<ObjectId>): String {
            val read = ids.map { it to obj(it) }
            val unordered = decision.player.value != viewer && ids.size > 1 &&
                read.any { (id, n) -> n.text.startsWith(HIDDEN_CARD) || state?.obj(id)?.zone == arcanum.api.Zone.Library }
            if (!unordered) return if (ids.isEmpty()) "nothing" else listed(read.map { it.second.text })
            val (hidden, known) = read.map { it.second.text }.sorted().partition { it.startsWith(HIDDEN_CARD) }
            return listed(known + hidden.groupingBy { it }.eachCount().map { (text, n) -> if (n == 1) text else "$n cards" + text.removePrefix(HIDDEN_CARD) })
        }
        val item = ObjectAnswers.item(before, state) ?: removedItem(event, before)
        fun player(id: PlayerId) = target(TargetRef.Player(id), state, viewer, names, decision.player, seen, departed, event.id).also { named += it }.text
        if (before.about.isNotEmpty()) return perObject(event, before, viewer, item, who, assumed, ::obj, ::player, named)
        if (before.secret && decision.player.value != viewer) return Answered("$who chose$assumed", emptyList())
        // HIS-062, CR 402.3 (push review 2026-12-24): declining a "you may" of a card the reader couldn't see ("You may reveal this card as
        // you draw it.", miracle, CR 702.94a) says only that a choice was made: the card's own words would tell what kind of card it is
        if (who != "You" && decision.player.value != viewer && decision is Decision.May && decision.cost == null &&
            (input.answer as? Answer.YesNo)?.yes == false && sight?.replay != true &&
            hiddenSource(decision.source, event, state, viewer, seen, departed)) {
            if (firstReveal("hidden/${event.id}/$viewer")) AppLog.info("game", "Declined \"${decision.text}\" in ${event.id} reads as a choice only " +
                "for ${viewer.take(8)}: its card ${decision.source} is hidden from them")
            return Answered("$who chose$assumed", emptyList())
        }
        // HIS-062, HIS-288 (owner, 2026-12-24), CR 401.4: the order of a library's cards only their chooser may know, in a replay too (HIS-263)
        if (decision.player.value != viewer && hiddenOrder(decision)) return Answered("$who ordered the cards$assumed", emptyList())
        // STK-289, CR 404.3: the graveyard's order from the top down, everyone's to read: "Bob ordered the cards going to their graveyard, from the
        // top: Ember Cub, Hill Giant"
        if (graveyardOrder(decision)) (input.answer as? Answer.Objects)?.let { a ->
            return Answered("$who ordered the cards going to ${if (who == "You") "your" else "their"} graveyard$assumed, from the top: " +
                a.chosen.joinToString { obj(it).card ?: "a card" }, named)
        }
        // HIS-300 (owner, 2026-12-25), CR 701.38a: "Bob voted for Ember Cub"
        if (before.voting != null) (input.answer as? Answer.Objects)?.let { a -> return Answered("$who voted for ${objects(a.chosen)}$assumed", named) }
        // HIS-302, CR 700.3: "Bob separated their permanents into Pile 1 (Ember Cub), Pile 2 (Goblin ×2), Pile 3 (no cards)"
        if (before.separating != null) (input.answer as? Answer.Objects)?.let { a ->
            return Answered("$who separated ${if (who == "You") "your" else "their"} permanents into " +
                PileWords.listed(PileWords.made(event, before, a)) { obj(it).card ?: PileWords.FACE_DOWN } + assumed, named)
        }
        // LOB-297, CR 103.2b: "Bob revealed Ember Stowaway as their companion"
        if (decision is Decision.ChooseObjects && decision.revealsCompanion) (input.answer as? Answer.Objects)?.let { a ->
            return Answered(companionWords(who, a.chosen.map { obj(it).text }) + assumed, named)
        }
        val secretly = if (before.secret) " (secret)" else ""
        val text = when (val a = input.answer) {
            is Answer.YesNo -> when {
                decision is Decision.May && decision.cost != null ->
                    "$who ${if (a.yes) "paid" else "didn't pay"} ${ObjectAnswers.costWords(decision.cost!!, item)}$assumed"
                // HIS-288 (owner, 2026-12-15): a "you may" declined in the card's words ("Bob didn't draw a card")
                decision is Decision.May && !a.yes -> declined(decision.text, who == "You")?.let { "$who didn't $it$assumed" }
                    ?: "$who chose no$assumed · ${decision.text}"
                decision is Decision.May -> "$who chose yes$assumed · ${decision.text}"
                else -> "$who chose ${if (a.yes) "yes" else "no"}$assumed"
            }
            // HIS-288 (owner, 2026-12-15): the top or the bottom of a library by where the card went ("Bob put Ember Cub on the bottom of
            // their library", a card the reader couldn't see as "a card"); a pile with its cards
            is Answer.Option -> libraryPlace(event, step, decision, a.chosen, who, viewer, names)?.let { it + assumed }
                ?: pileWords(event, decision, a.chosen, state, viewer, sight)?.let { "$who chose $it$secretly$assumed" }
                // A player among the options (assist, CR 702.132a) by name, never their account id
                ?: state?.players?.firstOrNull { it.id.value == a.chosen }?.let { "$who chose ${player(it.id)}$secretly$assumed" }
                // STK-182: a way to pay a cost by what its payer does: "Bob chose to sacrifice a creature"
                ?: wayWords(a.chosen, who == "You")?.let { "$who chose to $it$secretly$assumed" }
                ?: "$who chose ${chosenWords(decision, a, ::objects, ::player)}$secretly$assumed"
            is Answer.ManaPayment -> "$who paid ${(decision as? Decision.ManaPayment)?.let { arcanum.engine.CastScreen.paidCost(it, a, step.changes) } ?: "mana"}$assumed"
            is Answer.Targets -> if (a.chosen.isEmpty()) "$who chose no targets$assumed"
                else "$who targeted ${listed(a.chosen.map { t -> target(t, state, viewer, names, decision.player, seen, departed, event.id).also { named += it }.text })}$assumed"
            is Answer.Keep -> "$who kept ${obj(a.kept).text}$assumed"
            // "You ordered your triggers" to their chooser, "Bob ordered their triggers" to everyone else
            is Answer.Order -> "$who ordered ${if (who == "You") "your" else "their"} triggers$assumed"
            is Answer.Division -> "$who divided$assumed: " + listed(a.shares.map { s ->
                "${s.amount} to ${target(s.target, state, viewer, names, decision.player, seen, departed, event.id).also { named += it }.text}" })
            is Answer.Done -> "$who chose$assumed"
            else -> "$who chose ${chosenWords(decision, a, ::objects, ::player)}$secretly$assumed"
        }
        return Answered(text, named)
    }

    /** How [target] begins to say a card the reader can't see ("a card in Bob's library"). */
    private const val HIDDEN_CARD = "a card"

    /**
     * HIS-062, HIS-288 (CR 401.4): whether [decision] puts cards in an order the other players may not know: every order the engine asks (cards
     * going into a library or lying in one: scry, "in any order", a cost), but for the orders spells are cast and copies go on the Stack in and
     * cards lie in a graveyard in (STK-289).
     */
    private fun hiddenOrder(decision: Decision): Boolean = decision is Decision.ChooseObjects && decision.text.startsWith("Order") &&
        !decision.text.startsWith("Order to cast") && !decision.text.startsWith("Order the copies") &&
        decision.text != Decision.ChooseObjects.ORDER_SPLICED && !graveyardOrder(decision)

    /** STK-289, CR 404.3: whether [decision] orders the cards going to its player's graveyard at the same time. */
    private fun graveyardOrder(decision: Decision): Boolean =
        (decision as? Decision.ChooseObjects)?.text == Decision.ChooseObjects.ORDER_INTO_GRAVEYARD

    /**
     * HIS-288 (CR 731.3a, 713.8a; push review 2026-12-24): when [decision] offers the cards of one merged or melded permanent, as its owner
     * orders them while they go into a library, each by its own card's name: the permanent's own card has the permanent's id (whose name is its
     * topmost card's), and the others are objects only once they have left. The permanent as [event] moved it, as it is on the board, or as
     * it left later ([departed]). Empty for any other choice.
     */
    private fun mergedCards(decision: Decision, event: GameEvent, state: GameState?, viewer: String, names: Map<String, String>,
        departed: Departed): Map<ObjectId, Named> {
        val options = (decision as? Decision.ChooseObjects)?.options?.takeIf { it.size > 1 } ?: return emptyMap()
        val moved = event.engine?.changes.orEmpty().filterIsInstance<Change.ZoneChange>().flatMap { it.moves }.associate { it.before.id to it.before }
        val cards = HashMap<ObjectId, Named>()
        for (id in options) {
            val whole = moved[id] ?: state?.objects?.get(id) ?: departed[id]?.obj ?: continue
            val merged = whole.statuses.status<arcanum.engine.state.ObjectStatus.Merged>() ?: continue
            val parts = (merged.above + merged.below).filter { it.id in options }
            if (parts.isEmpty()) continue
            val holder = whole.heldBy.value
            val whose = if (holder == viewer) "your" else org.asyncttwiz.automatum.PlayerNames.of(names, holder, "the other player", "EngineEventText") + "'s"
            // CR 731.2e: each card of it face up or down by itself
            fun named(card: arcanum.api.CardDefinition, faceDown: Boolean): Named =
                if (faceDown && holder != viewer) Named("a card", null) else Named("$whose ${card.faces.first().name}", holder)
            cards[id] = named(whole.definition, whole.ownCardFaceDown)
            parts.forEach { cards[it.id] = named(it.definition, whole.faceDown(it)) }
        }
        return cards
    }

    /**
     * HIS-062: whether the card a question came from ([source]) was hidden from [viewer] when it was asked: in a library, in another player's
     * hand, or face down under another player ([departedVisible]). Looked up where it left in [event] itself (a card drawn as the question
     * was answered), on the board ([state]), then as it was when it left later ([departed]).
     */
    private fun hiddenSource(source: ObjectId?, event: GameEvent, state: GameState?, viewer: String, seen: Lazy<Set<ObjectId>>, departed: Departed): Boolean {
        val id = source as? ObjectId.Card ?: return false
        event.engine?.changes.orEmpty().asSequence().filterIsInstance<Change.ZoneChange>().flatMap { it.moves }
            .firstOrNull { it.before.id == id }?.let { return !departedVisible(it.before, viewer) }
        state?.objects?.get(id)?.let { return it.id !in seen.value }
        state?.let { arcanum.engine.Inspect.lastKnown(it, id) }?.let { known ->
            return known.zone == arcanum.api.Zone.Library || known.zone == arcanum.api.Zone.Hand && known.owner.value != viewer }
        return departed[id]?.let { !departedVisible(it.obj, viewer) } ?: false
    }

    /**
     * HIS-288 (owner, 2026-12-15): what a declined "you may" ([text], the card's sentence) would have done, from the reader's side, as
     * "<who> didn't …" ends: "draw a card" of "You may draw a card.", "put it into their graveyard" of "… you may put it into your
     * graveyard." for another player ([reader] false; "your" to the reader); null when the sentence says no "you may".
     */
    internal fun declined(text: String, reader: Boolean): String? {
        val m = Regex("""(?:^|[,.;—]\s*)[Yy]ou may (.+)""").find(text.trim()) ?: return null
        val rest = m.groupValues[1].substringBefore(". ").trim().removeSuffix(".").trim().takeIf { it.isNotEmpty() } ?: return null
        return theirs(rest, reader)
    }

    /** [words] said to "you" from the reader's side: the [reader]'s own as they are, another player's with their words for "you" (the subject
     * before control, own, cast…; else the object). */
    private fun theirs(words: String, reader: Boolean): String = if (reader) words
        else words.replace(Regex("""\byourself\b"""), "themselves").replace(Regex("""\byour\b"""), "their")
            .replace(Regex("""\byou (control|own|cast|controlled|owned|do|did|don't|didn't|may|can|would|could|had|have|draw|drew)\b""")) { "they ${it.groupValues[1]}" }
            .replace(Regex("""\byou\b"""), "them")

    /**
     * STK-182, HIS-288 (owner, 2026-12-24): an option that says what its chooser does, as a way to pay a cost does ("Sacrifice a creature", "Pay 5
     * life"), as "<who> chose to …" ends, from the reader's side: "tap an untapped artifact they control" of another player's; null for any other
     * option ("trample").
     */
    private fun wayWords(option: String, reader: Boolean): String? =
        if (WAY.containsMatchIn(option)) theirs(option.replaceFirstChar { it.lowercase() }, reader) else null

    private val WAY = Regex("""^(?:pay|sacrifice|discard|exile|tap|untap|return|reveal|put|remove|get|mill) \S""", RegexOption.IGNORE_CASE)

    /**
     * HIS-288 (owner, 2026-12-15): an answer putting a card on the top or the bottom of a library ("Its owner puts it on their choice of the
     * top or bottom of their library"), by where [step] moved it: "Bob put Ember Cub on the bottom of their library", "You put Ember Cub on
     * top of your library"; a card the reader couldn't see where it came from (a hand, a library) as "a card"; null for any other answer.
     */
    private fun libraryPlace(event: GameEvent, step: org.asyncttwiz.protocol.game.EngineStep?, decision: Decision, chosen: String, who: String,
        viewer: String, names: Map<String, String>): String? {
        if (decision !is Decision.ChooseOption || decision.options.none { "bottom" in it }) return null
        val place = when {
            "second from the top" in chosen -> "second from the top of"
            "bottom" in chosen -> "on the bottom of"
            "top" in chosen -> "on top of"
            else -> return null
        }
        val move = (step ?: event.engine?.steps?.firstOrNull { it.input != null })?.changes.orEmpty().filterIsInstance<Change.ZoneChange>()
            .flatMap { it.moves }.lastOrNull { it.to == arcanum.api.Zone.Library } ?: return null
        val before = move.before
        val open = !before.faceDown && (before.zone in setOf(arcanum.api.Zone.Battlefield, arcanum.api.Zone.Graveyard, arcanum.api.Zone.Stack,
            arcanum.api.Zone.Exile) || before.owner.value == viewer)
        val card = (move.seen?.characteristics?.name ?: before.shownFace?.name)?.takeIf { open } ?: "a card"
        val owner = move.after.owner
        val whose = when {
            owner.value == viewer -> "your"
            owner == decision.player -> "their"
            else -> org.asyncttwiz.automatum.PlayerNames.of(names, owner.value, "the other player", "EngineEventText") + "'s"
        }
        // Once per event and reader: the texts are asked for again and again (the strip, the chip, the log)
        if (firstReveal("place/${event.id}/$viewer")) AppLog.info("game", "Library place answered in ${event.id}: \"$chosen\" for " +
            "${before.id} (${if (open) "seen" else "hidden"} by ${viewer.take(8)}) into the library of ${owner.value.take(8)}")
        return "$who put $card $place $whose library"
    }

    /**
     * HIS-288 (owner, 2026-12-15): a pile chosen ([Decision.ChooseOption.piles]) with what is in it, as every player saw it: "Pile 2: Ember
     * Cub and Island" (the piles were shown to all); the face-down pile by how many cards it held, "the face-down pile (2 cards)", its
     * cards hidden. Null for any other answer.
     */
    private fun pileWords(event: GameEvent, decision: Decision, chosen: String, state: GameState?, viewer: String, sight: Sight?): String? {
        val piles = (decision as? Decision.ChooseOption)?.piles ?: return null
        val pile = when (chosen) { "first" -> piles.first; "second" -> piles.second; else -> return null }
        val label = when (chosen) {
            "first" -> if (piles.secondFaceDown) "the face-up pile" else "Pile 1"
            else -> if (piles.secondFaceDown) "the face-down pile" else "Pile 2"
        }
        if (pile.isEmpty()) return "$label (no cards)"
        if (chosen == "second" && piles.secondFaceDown) return "$label (${pile.size} ${if (pile.size == 1) "card" else "cards"})"
        val moves = event.engine?.changes.orEmpty().filterIsInstance<Change.ZoneChange>().flatMap { it.moves }.associateBy { it.before.id }
        val cards = pile.map { id -> moves[id]?.before?.let { it.definition?.faces?.getOrNull(it.face)?.name }
            ?: state?.obj(id)?.definition?.faces?.firstOrNull()?.name ?: name(id, state, viewer, sight) ?: "a card" }
        return "$label: ${listed(cards)}"
    }

    /** HIS-288: an answer in a few words, as "<who> chose …" ends: an option, a number, a colour, a type, a name, a player, cards. */
    fun chosenWords(decision: Decision, answer: Answer, objects: (List<ObjectId>) -> String, player: (PlayerId) -> String): String = when (answer) {
        is Answer.YesNo -> if (answer.yes) "yes" else "no"
        is Answer.Objects -> objects(answer.chosen)
        is Answer.RandomObjects -> objects(answer.chosen)
        // STK-229: a pile by the name its panel gives it
        is Answer.Option -> (decision as? Decision.ChooseOption)?.piles?.let { piles ->
            when (answer.chosen) {
                "first" -> if (piles.secondFaceDown) "the face-up pile" else "Pile 1"
                "second" -> if (piles.secondFaceDown) "the face-down pile" else "Pile 2"
                else -> null
            }
        } ?: answer.chosen
        is Answer.Number -> (decision as? Decision.Announce)?.let { "${it.name} = ${answer.value}" } ?: "${answer.value}"
        is Answer.ColorChoice -> answer.color.toString().lowercase()
        // STK-287, CR 106.7: "Bob chose colorless"
        is Answer.Colorless -> "colorless"
        // STK-263: "Bob chose red and green", every colour named (five at most)
        is Answer.Colors -> answer.chosen.map { it.toString().lowercase() }.let { c ->
            if (c.size <= 1) c.firstOrNull() ?: "no colour" else c.dropLast(1).joinToString(", ") + " and " + c.last() }
        is Answer.SubtypeChoice -> answer.subtype.name
        is Answer.CardTypeChoice -> answer.cardType.toString().lowercase()
        is Answer.CardName -> answer.name
        is Answer.NamedCard -> answer.definition.faces.firstOrNull()?.name ?: "a card"
        is Answer.Player -> player(answer.player)
        is Answer.Modes -> (decision as? Decision.Modes)?.let { d -> answer.chosen.mapNotNull { i -> d.options.firstOrNull { it.index == i }?.text?.trim() } }
            ?.takeIf { it.isNotEmpty() }?.joinToString(" · ") ?: "${answer.chosen.size} modes"
        is Answer.Replacement -> (decision as? Decision.ChooseReplacement)?.options?.firstOrNull { it.index == answer.index }?.text ?: "a replacement"
        is Answer.CoinFlip -> if (answer.won) "won" else "lost"
        is Answer.DieRolls -> answer.results.joinToString(", ")
        else -> "an answer"
    }

    /**
     * HIS-289 (problem report 6QKG9L): the answers of a decision asked once per object ([before]'s, [ObjectAnswers]) in [event]: "<who>
     * chose" with each object and its answer after " · ". While the step still asks, the answers made in this event, as chosen ("pay 4
     * life", "don't pay"); in the event that ends it, every object's, as it came out ("paid 4 life", "sacrificed" for one sacrificed
     * because nothing was paid, "didn't pay"). A secret one reads "a secret choice" to all but its chooser.
     */
    private fun perObject(event: GameEvent, first: arcanum.engine.Pending, viewer: String, item: StackItem?, who: String, assumed: String,
        obj: (ObjectId) -> Named, player: (PlayerId) -> String, named: List<Named>): Answered {
        val made = event.engine?.steps.orEmpty().mapNotNull { s ->
            val answer = s.input as? Input.Answer ?: return@mapNotNull null
            s.changes.firstNotNullOfOrNull { (it as? Change.PendingSet)?.before?.takeIf { p -> p.decision.id == answer.decision } }
                ?.takeIf { it.about.isNotEmpty() }?.let { it to answer.answer }
        }
        val (last, answer) = made.lastOrNull() ?: (first to Answer.Done)
        val entries = ObjectAnswers.answered(last, answer)
        val after = event.engine?.changes.orEmpty().lastOrNull { it is Change.PendingSet }?.let { (it as Change.PendingSet).after }
        val done = !ObjectAnswers.sameStep(last, after)
        val secret = (last.answered.filter { it.secret }.map { it.decision.id } + listOfNotNull(last.decision.id.takeIf { last.secret })).toSet()
        val shown = if (done) entries else entries.drop(first.answered.size)
        val sacrificed = event.engine?.changes.orEmpty().filterIsInstance<Change.ZoneChange>().flatMap { it.moves }
            .filter { arcanum.engine.change.Meaning.Sacrificed in it.meanings }.map { it.before.id }.toSet()
        val parts = shown.map { e ->
            val objects = listed(e.about.map { obj(it).text })
            val a = e.answer ?: return@map "$objects: no answer yet"
            val words = objectAnswerWords(e.decision, a, done, e.about.any { it in sacrificed },
                e.decision.id in secret && e.decision.player.value != viewer, item,
                { ids -> if (ids.isEmpty()) "nothing" else listed(ids.map { obj(it).text }) }, player)
            "$objects: $words"
        }
        return Answered("$who chose$assumed" + parts.joinToString("") { " · $it" }, named)
    }

    /**
     * HIS-289, STK-254, STK-257: one object's answer to a question asked once per object, in a few words: a cost to pay while its step
     * still asks ([done] false) as chosen ("pay 4 life", "don't pay"), once the step is done as it came out ("paid 4 life", "sacrificed"
     * when the object was [sacrificed], "didn't pay"); any other answer as [chosenWords] says it; [hidden]: a secret choice the reader
     * may not know, "a secret choice". [item]: the spell or ability that asks, for its announced X.
     */
    fun objectAnswerWords(decision: Decision, answer: Answer, done: Boolean, sacrificed: Boolean, hidden: Boolean, item: StackItem?,
        objects: (List<ObjectId>) -> String, player: (PlayerId) -> String): String = when {
        hidden -> "a secret choice"
        decision is Decision.May && answer is Answer.YesNo && decision.cost != null -> {
            val cost = ObjectAnswers.costWords(decision.cost!!, item)
            when {
                answer.yes -> if (done) "paid $cost" else "pay $cost"
                done && sacrificed -> "sacrificed"
                done -> "didn't pay"
                else -> "don't pay"
            }
        }
        else -> chosenWords(decision, answer, objects, player)
    }

    /** The Stack item [pending] was resolving as it left the Stack in [event] (its resolution ended there). */
    private fun removedItem(event: GameEvent, pending: arcanum.engine.Pending): StackItem? {
        val id = (pending.continuation as? arcanum.engine.decision.Continuation.Resolving)?.item ?: return null
        return event.engine?.changes.orEmpty().filterIsInstance<Change.StackItemRemoved>().firstOrNull { it.item.id == id }?.item
    }

    /**
     * HIS-091: an activation's text, by [who]: "Bob cycled Fractured Sanity" for cycling (CR 702.29a), "You activated Ember
     * Blade's equip ability" for another keyword's ability, else "You activated Ember Herald's ability" (STK-046); the
     * ability as it went on the Stack in [event] tells which (a mana ability, which doesn't, reads as an ability).
     */
    private fun activation(event: GameEvent, input: Input.Activate, state: GameState?, viewer: String, who: String,
        sight: Sight? = null): String {
        val name = name(input.source, state, viewer, sight)
        val item = activated(event, input)
        // HIS-091 (prod faults 9SF97R, P86WUK, owner 2026-11-19: an unlock showed nowhere): a special action reads as what it
        // did, "Bob unlocked Prop Room", "You turned Ember Mask face up"
        if (item == null) {
            val definition = (input.source as? ObjectId.Card)?.card?.let { card ->
                state?.let { s -> s.objects[input.source] ?: s.objects.values.lastOrNull { it.card == card } }?.definition }
            org.asyncttwiz.automatum.CastFlow.specialActionDone(definition, input.ability, name, own = input.player.value == viewer)?.let { return "$who $it" }
        }
        // HIS-091 (owner 2026-11-29): a mana ability used on its own says what was done and the mana it made: "You tapped Forest
        // for {G}"
        if (item == null && manaAbility(event, input)) return "$who ${manaUse(event, input, state, viewer, sight)}"
        if (name != null && item != null && org.asyncttwiz.automatum.StackAbilityText.cycling(item)) return "$who cycled $name"
        val kind = item?.let { org.asyncttwiz.automatum.StackAbilityText.kind(it) }?.takeIf { it != "Activated ability" }
        return "$who activated ${name?.let { "$it's ${kind?.replaceFirstChar { c -> c.lowercase() } ?: "ability"}" } ?: "an ability"}"
    }

    /**
     * HIS-091 (owner 2026-11-29): what a mana ability used on its own did, by its cost (CR 605.3a): "tapped Forest for {G}"
     * when it tapped its source, "sacrificed Ember Pup for {R}" when it sacrificed it, else "used Ember Urn for {G}{G}"; its
     * mana as the app draws mana symbols, in the order it was made.
     */
    private fun manaUse(event: GameEvent, input: Input.Activate, state: GameState?, viewer: String, sight: Sight?): String {
        val changes = event.engine?.changes.orEmpty()
        val card = (input.source as? ObjectId.Card)?.card
        val tapped = changes.any { it is Change.Status && it.flag == arcanum.engine.state.StatusFlag.Tapped && it.after && !it.before &&
            (it.id as? ObjectId.Card)?.card == card }
        val sacrificed = changes.filterIsInstance<Change.ZoneChange>().flatMap { it.moves }
            .firstOrNull { it.before.id.let { id -> (id as? ObjectId.Card)?.card == card } && arcanum.engine.change.Meaning.Sacrificed in it.meanings }
        val name = name(input.source, state, viewer, sight)
            ?: sacrificed?.let { m -> m.seen?.characteristics?.name ?: m.before.definition?.faces?.getOrNull(m.before.face)?.name }
            ?: org.asyncttwiz.protocol.Faults.placeholder("EngineEventText", "mana source without a name", "a source", mapOf("source" to input.source.toString()))
        val mana = changes.filterIsInstance<Change.ManaPool>().filter { arcanum.engine.change.Meaning.ManaAdded in it.meanings && it.after.size > it.before.size }
            .flatMap { it.after.drop(it.before.size) }.joinToString("") { unit -> "{${unit.color?.symbol ?: 'C'}}" }
        val verb = when {
            tapped -> "tapped"
            sacrificed != null -> "sacrificed"
            else -> "used"
        }
        return "$verb $name" + if (mana.isEmpty()) "" else " for $mana"
    }

    /** Whether [input] in [event] was a mana ability's activation (CR 605): it put nothing on the Stack and made mana. */
    internal fun manaAbility(event: GameEvent, input: Input.Activate): Boolean = event.engine?.changes.orEmpty().any { c ->
        ((c as? Change.Happened)?.event as? arcanum.engine.change.GameEvent.Activated)?.let { it.manaAbility && it.source == input.source } == true
    } && activated(event, input) == null

    /** HIS-243 (owner 2026-11-29): the values [item] announced (CR 107.3, 601.2b) after its name: " (X = 3)"; nothing without any. */
    private fun announced(item: StackItem?): String {
        val values = item?.announced.orEmpty()
        if (values.isEmpty()) return ""
        return values.entries.joinToString(", ", prefix = " (", postfix = ")") { (name, value) -> "$name = $value" }
    }

    /** HIS-243 (owner 2026-11-29): what was chosen as [event]'s spell was cast or its ability activated
     * ([EngineConsequences.choices]), each after " · "; nothing when nothing was. */
    private fun chosen(event: GameEvent, state: GameState?, viewer: String, names: Map<String, String>, departed: Departed, sight: Sight?): String {
        val choices = EngineConsequences.choices(event, state, viewer, names, departed, sight)
        if (choices.isEmpty()) return ""
        return choices.joinToString("") { " · " + it.text }
    }

    /** The ability [input] put on the Stack in [event], or null (a mana ability, a special action). */
    internal fun activated(event: GameEvent, input: Input.Activate): StackItem? =
        event.engine?.changes.orEmpty().filterIsInstance<Change.StackItemAdded>().map { it.item }
            .firstOrNull { it.kind is StackItemKind.Activated && it.origin == input.ability }

    /** The spell [input] put on the Stack in [event], or null. */
    internal fun spell(event: GameEvent, input: Input.Cast): StackItem? {
        val card = (input.card as? ObjectId.Card)?.card ?: return null
        return event.engine?.changes.orEmpty().filterIsInstance<Change.StackItemAdded>().map { it.item }
            .firstOrNull { it.kind is StackItemKind.Spell && (it.id as? ObjectId.Card)?.card == card }
    }

    /** A target named in an event text as the viewer may see it ([text]), with whose its name is ([whose], an account id;
     * null for a hidden card, whose words stay plain, HIS-240) and the [card]'s name alone where it is known to the viewer. */
    private data class Named(val text: String, val whose: String?, val card: String? = null)

    /** HIS-243 (owner 2026-11-21): " targeting <targets>" after what was done, or nothing without targets. */
    private fun targeting(targets: List<Named>): String = if (targets.isEmpty()) "" else " targeting " + listed(targets.map { it.text })

    /** [parts] as a natural list ("A", "A and B", "A, B and C"); past three, the first three and "and N more". */
    private fun listed(parts: List<String>): String = when {
        parts.size <= 1 -> parts.firstOrNull().orEmpty()
        parts.size <= 3 -> parts.dropLast(1).joinToString(", ") + " and " + parts.last()
        else -> parts.take(3).joinToString(", ") + " and ${parts.size - 3} more"
    }

    /** The targets [item] went on the Stack with (CR 601.2c: those of every chosen mode, in order, each once), as [viewer]
     * may see them; [actor] cast or activated it. */
    private fun targets(item: StackItem?, state: GameState?, viewer: String, names: Map<String, String>, actor: PlayerId,
        departed: Departed, sight: Sight?, event: String): List<Named> {
        val refs = item?.targets?.values?.flatten()?.distinct().orEmpty()
        if (refs.isEmpty()) return emptyList()
        val seen = lazy { seen(state, viewer, sight) }
        return refs.map { target(it, state, viewer, names, actor, seen, departed, event) }
    }

    /** HIS-245: what [input] attacked (CR 508.1b: a player, a planeswalker or a battle) with how many, in the order declared. */
    private fun attacked(input: Input.DeclareAttackers, state: GameState?, viewer: String, names: Map<String, String>,
        departed: Departed, sight: Sight?, event: String): List<Pair<Named, Int>> {
        val seen = lazy { seen(state, viewer, sight) }
        return input.attacks.groupBy { it.target }.map { (target, attacks) -> target(target, state, viewer, names, input.player, seen, departed, event) to attacks.size }
    }

    /** What [viewer] may see in [state] ([Host.visible]; [sight]'s when of the same state and viewer). */
    private fun seen(state: GameState?, viewer: String, sight: Sight?): Set<ObjectId> =
        if (state == null) emptySet() else sight?.takeIf { it.state === state && it.viewer == viewer }?.ids ?: Host.visible(state, PlayerId(viewer))

    /**
     * HIS-243, HIS-244, HIS-062 (owner 2026-11-21): a target as [viewer] may see it: a player as "you" ("yourself" when [actor] is
     * [viewer] too) or by name; a card by where it was when targeted, with whose it is: "Bob's Ember Cub" on the battlefield
     * or the Stack (its controller's), "Ember Cub in your graveyard", "Ember Cub in exile"; a card [viewer] can't see as
     * "Bob's face-down creature", "a card in Bob's hand"; an ability or a copy on the Stack by its source ("Ember Herald's
     * ability"). A card that has left that zone since reads as it was there, from its last known information (CR 608.2h), or
     * once that is forgotten, as it left in a later loaded event ([departed], problem report CEAT8F).
     */
    private fun target(ref: TargetRef, state: GameState?, viewer: String, names: Map<String, String>, actor: PlayerId,
        seen: Lazy<Set<ObjectId>>, departed: Departed, event: String): Named {
        fun player(id: PlayerId) = org.asyncttwiz.automatum.PlayerNames.of(names, id.value, "the other player", "EngineEventText")
        fun whose(id: PlayerId) = if (id.value == viewer) "your" else "${player(id)}'s"
        fun placed(zone: arcanum.api.Zone, owner: PlayerId, name: String?, faceDown: Boolean): Named {
            val of = whose(owner)
            val text = when (zone) {
                arcanum.api.Zone.Battlefield -> name?.let { "$of ${if (faceDown) "face-down " else ""}$it" } ?: "$of face-down creature"
                arcanum.api.Zone.Stack -> name?.let { "$of $it" } ?: "$of face-down spell"
                arcanum.api.Zone.Graveyard -> "${name ?: "a card"} in $of graveyard"
                arcanum.api.Zone.Hand -> "${name ?: "a card"} in $of hand"
                arcanum.api.Zone.Library -> "${name ?: "a card"} in $of library"
                arcanum.api.Zone.Exile -> name?.let { "$it in exile" } ?: "a face-down card in exile"
                else -> name?.let { "$of $it" } ?: "a card"
            }
            return Named(text, owner.value.takeIf { name != null }, name)
        }
        // Owner rule (2026-11-11): a stand-in shown because the target couldn't be named is a fault
        fun missing(what: String, standIn: String) = Named(org.asyncttwiz.protocol.Faults.placeholder("EngineEventText", what, standIn,
            mapOf("target" to ref.toString())), null)
        val id = when (ref) {
            is TargetRef.Player -> return Named(when {
                ref.id.value != viewer -> player(ref.id)
                actor.value == viewer -> "yourself"
                else -> "you"
            }, ref.id.value)
            is TargetRef.Object -> ref.id
        }
        val s = state ?: return missing("target without a board", "a card")
        if (id !is ObjectId.Card) {
            // An ability or a copy on the Stack, by its source; once it has left, as the turns the engine keeps recorded it
            val recent = s.stackItems[id] ?: arcanum.engine.Inspect.events(s).asReversed().firstNotNullOfOrNull { logged ->
                when (val c = logged.change) {
                    is Change.StackItemAdded -> c.item.takeIf { it.id == id }
                    is Change.StackItemRemoved -> c.item.takeIf { it.id == id }
                    else -> null
                }
            }
            // HIS-244 (fault PHKN2U: a trigger targeted two turns before the text was made): older than the turns the engine
            // keeps, as it was on the Stack in the loaded events; its source named from them too once it has left
            val item = recent ?: departed.item(id)
            val shown = item?.let { i -> org.asyncttwiz.automatum.ShownNames.of(s, i) { source ->
                name(source, s, viewer) ?: source?.let { departed[it] }?.takeIf { departedVisible(it.obj, viewer) }?.name } }
            if (recent == null && item != null) noteOnce("$event/$id") { "${event.take(8)}: Stack target $id named from the loaded " +
                "events: ${item.kind} of ${item.source}, shown as ${shown ?: "nothing"}" }
            return if (item != null && shown != null) Named(shown, (departed.controllerAt(id, event) ?: StackControl.of(s, id) ?: item.controller).value)
                else missing("Stack target without a name", "a spell or ability")
        }
        // CR 613.1b, 112.2 (push review 2026-12-24): its controller at [event]: the player it was taken from there or later, else [controller], who
        // controls it now or did as it left
        fun whoseThere(zone: arcanum.api.Zone, owner: PlayerId, controller: PlayerId?) =
            if (zone == arcanum.api.Zone.Battlefield || zone == arcanum.api.Zone.Stack) departed.controllerAt(id, event) ?: controller ?: owner else owner
        s.objects[id]?.let { obj ->
            val name = obj.shownFace?.name?.takeIf { obj.id in seen.value }
            val controller = if (obj.zone == arcanum.api.Zone.Stack) StackControl.of(s, id) else obj.heldBy
            return placed(obj.zone, whoseThere(obj.zone, obj.owner, controller), name, obj.faceDown)
        }
        // Where it was when targeted, as it was there; a hand's card only to its owner, a library's to nobody (HIS-062)
        arcanum.engine.Inspect.lastKnown(s, id)?.let { known ->
            val name = known.characteristics?.name?.takeIf { it.isNotEmpty() }?.takeIf {
                when (known.zone) {
                    arcanum.api.Zone.Hand -> known.owner.value == viewer
                    arcanum.api.Zone.Library -> false
                    else -> true
                }
            }
            return placed(known.zone, whoseThere(known.zone, known.owner, known.controller), name, faceDown = false)
        }
        // HIS-244, HIS-062 (problem report CEAT8F): older than the turns the engine keeps, as it left in a later loaded event,
        // where it was then; a hand's card only to its owner, a library's to nobody, a face-down one only to its controller
        departed[id]?.let { gone ->
            val o = gone.obj
            val name = gone.name?.takeIf { departedVisible(o, viewer) }
            noteDeparted(event, id, gone)
            return placed(o.zone, whoseThere(o.zone, o.owner, gone.seen?.controller ?: o.heldBy), name, o.faceDown)
        }
        return missing("target that is nowhere", "a card")
    }

    /** Whether [viewer] may read the name of [o] as it was where it left (HIS-062): the battlefield and the Stack face up (or
     * theirs), a graveyard and exile face up, a hand only its owner's, a library never. */
    internal fun departedVisible(o: arcanum.engine.state.GameObject, viewer: String): Boolean = when (o.zone) {
        arcanum.api.Zone.Battlefield, arcanum.api.Zone.Stack -> !o.faceDown || o.heldBy.value == viewer
        arcanum.api.Zone.Graveyard, arcanum.api.Zone.Exile -> !o.faceDown
        arcanum.api.Zone.Hand -> o.owner.value == viewer
        else -> false
    }

    /** The objects named from [Departed] lately (by event and id), each logged once: texts are asked for again and again. */
    @OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
    private val departedLogged = kotlin.concurrent.atomics.AtomicReference(emptyList<String>())

    /** HIS-244 (problem reports CEAT8F, 2R59LS): one `D/game` line per event text naming an object from [Departed]. */
    @OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
    internal fun noteDeparted(event: String, id: ObjectId, gone: Departed.Entry) = noteOnce("$event/$id") {
        "${event.take(8)}: $id named from its leaving at event ${gone.event.take(8)}, zone ${gone.obj.zone} " +
            "(${gone.name}${if (gone.obj.faceDown) ", face down" else ""})"
    }

    /** HIS-246, HIS-254 (faults XHRUM5, 2CYVZ5): one `D/game` line per event text naming [id], gone before the loaded events, as [name]
     * from a snapshot ([how]). */
    internal fun noteSnapshot(event: String, id: ObjectId, name: String, how: String) = noteOnce("$event/$id") {
        "${event.take(8)}: $id, gone before the loaded events, named $how ($name)"
    }

    /** One `D/game` line ([message]) per [key] lately ([departedLogged]). */
    @OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)
    private fun noteOnce(key: String, message: () -> String) {
        while (true) {
            val logged = departedLogged.load()
            if (key in logged) return
            if (departedLogged.compareAndSet(logged, (logged + key).takeLast(64))) break
        }
        AppLog.debug("game", message())
    }

    /** HIS-298: the admin's rewind [event] records, or null. */
    fun adminRewind(event: GameEvent): GameTableChange.AdminRewind? = event.table.firstNotNullOfOrNull { it as? GameTableChange.AdminRewind }

    /** HIS-298: "The game was rewound to T7 · Combat by the admin", the turn and step as the timeline's separators name them. */
    private fun adminRewindText(rewind: GameTableChange.AdminRewind): String =
        "The game was rewound to ${if (rewind.turn <= 0) "the opening" else separatorLabel(rewind.turn, rewind.step)} by the admin"

    /** What the table part of a table-only event says. */
    private fun tableText(event: GameEvent, author: String): String {
        val attack = event.table.firstNotNullOfOrNull { it as? GameTableChange.AttackDraft }
        val block = event.table.firstNotNullOfOrNull { it as? GameTableChange.BlockDraft }
        return tableText(event, author, attack, block)
    }

    private fun tableText(event: GameEvent, author: String, attack: GameTableChange.AttackDraft?,
        block: GameTableChange.BlockDraft?): String = when {
        attack != null -> attack.after
            ?.let { "$author staged ${it.size} ${if (it.size == 1) "attacker" else "attackers"}" } ?: "$author cleared the attack staging"
        block != null -> block.after
            ?.let { "$author arranged ${it.size} ${if (it.size == 1) "block" else "blocks"}" } ?: "$author cleared the blocks"
        event.table.any { it is GameTableChange.EarlyAnswered } ->
            if (event.table.any { it is GameTableChange.EarlyAnswered && it.after != null }) "$author answered early" else "$author withdrew an early answer"
        event.table.any { it is GameTableChange.Suggestion && it.after != null } -> "A result was suggested"
        event.table.any { it is GameTableChange.Suggestion } -> "The suggested result was answered"
        event.table.any { it is GameTableChange.ResultOk && it.ok } -> "$author pressed OK on the result"
        event.table.any { it is GameTableChange.ResultOk } -> "$author took back their OK on the result"
        else -> "$author acted"
    }

    /** Shown nowhere (the strip, the timeline, the event chip): HIS-086: a rewind's line start that older games stored as
     * an event of its own (an undo only pops events; the new line starts with the next event); §29.2: a pass that led to
     * no resolution, step or turn (passes are implied); LOB-297 (owner, 2026-12-31): another player's choice of no companion. */
    fun hidden(event: GameEvent, viewer: String): Boolean = noCompanionOfAnother(event, viewer) || (event.engine?.steps.orEmpty().none { it.input != null } &&
        event.table.isNotEmpty() && event.table.all { it is GameTableChange.LineMoved }) ||
        (pass(event) && !passLeads(event))

    /**
     * Whether a pass led to something [passOutcome] names (a resolution, a new turn or step), without naming it: LOB-090
     * (prod faults DBNFDN, GBWJEV): asking for the words with no viewer and no names reported every turn passed to as "a
     * player without a name".
     */
    private fun passLeads(event: GameEvent): Boolean {
        val changes = event.engine?.changes.orEmpty()
        if (changes.any { it is Change.StackItemRemoved }) return true
        val steps = changes.filterIsInstance<Change.Step>()
        val last = steps.lastOrNull()?.after ?: return false
        val first = steps.first().before
        return last.number != first.number || last.step != first.step
    }

    /** Whether [event]'s acting input is a priority pass (§29.2: passes are implied). */
    fun pass(event: GameEvent): Boolean = event.engine?.steps?.firstOrNull { it.input != null }?.input is Input.PassPriority

    /**
     * HIS-005, HIS-101: whether [event] is one of the timeline's events, which are also exactly the Undo dialog's points
     * (HIS-099): every event not [hidden], except passes, which show only when they resolved a spell or ability ("Storm
     * Spark resolved") or is [viewer]'s own main button press ([ownPress]: "You ended the turn", "You went to combat"); a
     * pass that led only to a new step or turn shows as the separator before the next event instead.
     */
    fun onTimeline(event: GameEvent, viewer: String, entries: Map<String, EntryStep> = emptyMap()): Boolean =
        if (pass(event)) ownPress(event, viewer) != null || event.id in entries || event.engine?.changes.orEmpty().any { it is Change.StackItemRemoved }
        else !hidden(event, viewer)

    /** HIS-119, HIS-273: whether [event] has words of the viewer's own on the timeline: their main button press
     * ([ownPress]), or their pass that took them into a step where their turn-based action followed ([entries]). */
    fun ownText(event: GameEvent, viewer: String, entries: Map<String, EntryStep> = emptyMap()): Boolean =
        ownPress(event, viewer) != null || event.id in entries

    /**
     * HIS-119, HIS-274 to HIS-278 (owner 2026-12-04, question A): where the viewer's own pass took them when their turn-based
     * action followed, shown only to them: "went to blockers". The words live here alone.
     */
    fun wentInto(step: EntryStep): String = when (step) {
        EntryStep.Attackers -> "went to attackers"
        EntryStep.Blockers -> "went to blockers"
        EntryStep.Damage -> "went to damage"
        EntryStep.Cleanup -> "went to cleanup"
        EntryStep.Untap -> "went to your turn"
    }

    /** HIS-101: the main button press [event] records, when it is [viewer]'s own: the other player's shows to them only as
     * what it led to. */
    fun ownPress(event: GameEvent, viewer: String): MainPress? = event.press?.takeIf { event.author == viewer }

    /** The timeline's text of [event] (HIS-061, HIS-099): an own End turn that began with a pass reads "You ended the
     * turn", a press leaving an own main phase "You went to combat" ("You went to the end step"); any other event its
     * [of] text. */
    fun timelineText(event: GameEvent, state: GameState?, viewer: String, names: Map<String, String>, departed: Departed,
        entries: Map<String, EntryStep> = emptyMap()): String =
        when (val press = ownPress(event, viewer)) {
            null -> entries[event.id]?.let { "You ${wentInto(it)}" } ?: of(event, state, viewer, names, departed)
            MainPress.EndTurn -> "You ended the turn"
            MainPress.ToCombat, MainPress.ToEndStep -> "You ${wentTo(press)}"
        }

    /** HIS-101: what a tap of the main button leaving a main phase does: on to combat from the first, on to the end step from
     * the second (Control's "End step"; in the other modes that tap is End turn); null for any other [press]. */
    private fun wentTo(press: MainPress?): String? = when (press) {
        MainPress.ToCombat -> "went to combat"
        MainPress.ToEndStep -> "went to the end step"
        MainPress.EndTurn, null -> null
    }

    /** HIS-005: a separator's label: "T3 · Combat" ("Opening" before the first turn). */
    fun separatorLabel(turn: arcanum.engine.state.TurnState): String = separatorLabel(turn.number, turn.step)

    private fun separatorLabel(turn: Int, step: arcanum.api.TurnStep): String = if (turn <= 0) "Opening"
        else "T$turn · ${separatorStep(org.asyncttwiz.automatum.EngineProjection.position(step))}"

    private fun separatorStep(position: org.asyncttwiz.protocol.TurnPosition): String = when (position) {
        org.asyncttwiz.protocol.TurnPosition.BEGIN_COMBAT -> "Combat"
        org.asyncttwiz.protocol.TurnPosition.END_COMBAT -> "End of combat"
        org.asyncttwiz.protocol.TurnPosition.END_STEP -> "End step"
        else -> stepLabel(position)
    }

    /**
     * §29.4: the words of an undo (only logged: an undo shows no text at the top, HIS-168, owner 2026-11-22 and 2026-11-23):
     * "Undid: cast Storm Spark" for the player who undid ([by] is [viewer]), "Alice undid: cast Storm Spark" for the other
     * player, naming [event], the first action taken back, as [viewer] saw it
     * on [state] (the board before the undo). An End turn's first pass reads "End turn", a press leaving a main phase
     * ([GameEvent.press]) "went to combat"; with no event, just who undid.
     */
    fun undid(event: GameEvent?, state: GameState?, viewer: String, by: String, names: Map<String, String>, entry: EntryStep? = null): String {
        // HIS-299: the server's admin took it back
        if (by == GameTableChange.AdminRewind.AUTHOR) return "The admin rewound the game"
        val subject = if (by == viewer) "You" else org.asyncttwiz.automatum.PlayerNames.of(names, by, "The other player", "EngineEventText")
        val head = if (by == viewer) "Undid" else "$subject undid"
        val e = event ?: return head
        wentTo(e.press)?.let { return "$head: $it" }
        // HIS-273: a pass that took them into a step where their turn-based action followed (theirs: no step known here)
        entry?.let { return "$head: ${wentInto(it)}" }
        // The other player's entry: where their pass took them ("passed on to T3 · Blockers")
        if (pass(e) && e.press == null) return "$head: passed" +
            ((e.engine?.changes?.lastOrNull { it is Change.Step } as? Change.Step)?.after?.let { " on to ${separatorLabel(it)}" } ?: "")
        val text = if (pass(e)) "End turn" else of(e, state, viewer, names, Departed.NONE)
        val action = when {
            text.startsWith("$subject: ") -> text.removePrefix("$subject: ")
            text.startsWith("$subject ") -> text.removePrefix("$subject ")
            text.startsWith("You") -> "you" + text.removePrefix("You")
            else -> text
        }
        return "$head: $action"
    }

    /**
     * HIS-168, HIS-042 (owner 2026-11-19, playtest N4): an undo's logged words for [viewer] ([undid]'s), with, after a
     * free undo whose events taken back touched library cards ([EngineGame.Undone.libraries]), a second line saying so
     * ([reshuffled]); an approved request's dialogs said it already.
     */
    fun undoNote(undone: EngineGame.Undone, viewer: String, names: Map<String, String>): String {
        val text = undid(undone.event, undone.state, viewer, undone.by, names, undone.entry)
        if (undone.requested) return text
        return reshuffled(undone.libraries, viewer, names)?.let { "$text\n$it" } ?: text
    }

    /** HIS-042 (owner 2026-11-19): the Undo and undo request dialogs' line when the events taken back touched the library
     * cards of [libraries] (account ids): "Undoing this reshuffles your library: the next cards drawn may change." ("Bob's
     * library", "both libraries"); null when they touched none. */
    fun reshuffleWarning(libraries: Set<String>, viewer: String, names: Map<String, String>): String? =
        whose(libraries, viewer, names)?.let { "Undoing this reshuffles $it: the next cards drawn may change." }

    /** HIS-042: the same after the undo, as the second line of its top text: "Your library reshuffled: the next draws may
     * change."; null when the events taken back touched no library cards. */
    fun reshuffled(libraries: Set<String>, viewer: String, names: Map<String, String>): String? =
        whose(libraries, viewer, names)?.let { "${it.replaceFirstChar(Char::uppercaseChar)} reshuffled: the next draws may change." }

    private fun whose(libraries: Set<String>, viewer: String, names: Map<String, String>): String? = when {
        libraries.isEmpty() -> null
        libraries.size == 2 -> "both libraries"
        libraries.size > 2 -> "the libraries"
        libraries.single() == viewer -> "your library"
        else -> org.asyncttwiz.automatum.PlayerNames.of(names, libraries.single(), "the other player", "EngineEventText") + "'s library"
    }

    /**
     * HIS-185 (owner, problem report DY6VCM; shown nowhere since 2026-11-22, only logged): the branch's words for [by] (the
     * other player's name) whose real answer differed
     * from the assumed one ([discarded], the first event of the line it discarded): "Bob responded" ("blocked
     * differently", "took a mulligan"), and when the branch took back actions of [viewer]'s own ([actions], as Undo counts
     * them: never their phone's own passes and assumptions, HIS-109), the first one named as HIS-091 names it: "Bob
     * responded — your attack was taken back" (an End turn's first pass: "your End turn").
     */
    fun branched(by: String, discarded: GameEvent, actions: List<GameEvent>, state: GameState?, viewer: String): String {
        val answer = when (discarded.assumed?.input) {
            is Input.DeclareBlockers -> "blocked differently"
            is Input.SetupAnswer, is Input.Answer -> "took a mulligan"
            else -> "responded"
        }
        val action = actions.firstOrNull() ?: return "$by $answer"
        val what = if (pass(action)) "your End turn was" else yourAction(action, state, viewer)
        return "$by $answer — $what taken back"
    }

    /** [event], an action of [viewer]'s own, as "your …" with its verb's number ("your attack was", "your blocks were"). */
    private fun yourAction(event: GameEvent, state: GameState?, viewer: String): String {
        fun card(id: ObjectId?): String = name(id, state, viewer) ?: "card"
        return when (val input = event.engine?.steps?.firstOrNull { it.input != null }?.input) {
            null -> when {
                event.table.any { it is GameTableChange.AttackDraft } -> "your attack staging was"
                event.table.any { it is GameTableChange.BlockDraft } -> "your block arrangement was"
                event.table.any { it is GameTableChange.EarlyAnswered } -> "your early answer was"
                event.table.any { it is GameTableChange.Suggestion } -> "your result suggestion was"
                else -> "your action was"
            }
            is Input.Cast -> "your ${card(input.card)} was"
            is Input.PlayLand -> "your ${card(input.card)} was"
            is Input.Activate -> activation(event, input, state, viewer, "You").removePrefix("You ").let { text ->
                when {
                    text.startsWith("cycled ") -> "your cycling of ${text.removePrefix("cycled ")} was"
                    text.startsWith("activated ") -> "your ${text.removePrefix("activated ").removePrefix("an ")} was"
                    else -> "your ability was"
                }
            }
            is Input.DeclareAttackers -> if (input.attacks.isEmpty()) "your choice not to attack was" else "your attack was"
            is Input.DeclareBlockers -> if (input.blocks.isEmpty()) "your choice not to block was" else "your blocks were"
            is Input.SetupAnswer -> when (input.answer) {
                Answer.Option("Keep") -> "your keep was"
                Answer.Option("Mulligan") -> "your mulligan was"
                else -> "your choice was"
            }
            is Input.Answer -> if (input.answer == Answer.Option("Keep")) "your keep was" else "your choice was"
            is Input.Concede -> "your concession was"
            else -> "your action was"
        }
    }

    /** A Stack item as the log names it resolving ("Storm Spark", "Ember Herald's ability", "Copy of Storm Spark"). */
    private fun itemName(item: StackItem, state: GameState?, viewer: String, sight: Sight?): String {
        // STK-046: an ability resolving reads as its source's ability ("Ember Herald's ability resolved")
        val ability = item.kind is StackItemKind.Activated || item.kind is StackItemKind.Triggered
        // HIS-091 (owner playtest 2026-11-07): a keyword's ability or trigger by its kind ("Fractured Sanity's cycling
        // trigger resolved")
        val kind = org.asyncttwiz.automatum.StackAbilityText.kind(item)
            ?.takeIf { it != "Activated ability" && it != "Triggered ability" }?.replaceFirstChar { it.lowercase() } ?: "ability"
        // D7 (owner 2026-11-19): a copy by what it copies: "Copy of Storm Spark resolved", "Copy of Bre of Clan Stoutarm's
        // triggered ability resolved"
        if (item.copyOf != null || item.kind is StackItemKind.SpellCopy) {
            val copy = state?.let { s -> org.asyncttwiz.automatum.ShownNames.of(s, item) { name(it, s, viewer, sight) } }
            return copy?.replaceFirstChar { it.uppercase() } ?: "A copy"
        }
        val shown = when (val id = item.id) {
            is ObjectId.Card -> name(id, state, viewer, sight)
            else -> (item.snapshots.firstOrNull { it.id == item.source }?.characteristics?.name ?: name(item.source, state, viewer, sight)
                ?: org.asyncttwiz.automatum.StackAbilityText.ruleName(item))
                ?.let { if (ability) "$it's $kind" else it }
        }
        return shown ?: if (ability) "an ability" else "a spell"
    }

    /**
     * HIS-288 (owner, 2026-12-15): what [event]'s answers ended, after them: the Stack items they countered ("Storm Spark was
     * countered": a spell put into its graveyard as countered, or an ability removed by another's resolution) and the one whose
     * resolution they finished ("Killing Wave resolved", leaving the Stack last, CR 608.2n), as a pass's resolution reads (HIS-101).
     */
    private fun resolutionEnd(event: GameEvent, state: GameState?, viewer: String, sight: Sight?): List<String> {
        val changes = event.engine?.changes.orEmpty()
        val removed = changes.filterIsInstance<Change.StackItemRemoved>().map { it.item }
        if (removed.isEmpty()) return emptyList()
        val countered = changes.filterIsInstance<Change.ZoneChange>().flatMap { it.moves }
            .filter { arcanum.engine.change.Meaning.Countered in it.meanings }.mapTo(HashSet()) { it.before.id }
        val last = removed.last()
        return removed.dropLast(1).filter { it.id in countered || it.id !is ObjectId.Card }.map { "${itemName(it, state, viewer, sight)} was countered" } +
            "${itemName(last, state, viewer, sight)} resolved"
    }

    /**
     * HIS-288 (owner, 2026-12-15): the answers [event] holds after its acting input (engine-automatic answers any device gives, I-D56 §6: an
     * unpayable "you may pay" declined, a trigger's only target; a Quick one-answer reply, SYS-063), each said as an answer of its own is
     * ("Bob didn't pay {2}", "Bob targeted your Ember Cub"), in order; those [skipObjects] when the event's own answer already named every
     * object of its step (HIS-289). Neither a random answer (said as a flip or roll, HIS-283) nor a mana payment (its "you may pay" says
     * it), nor one made while casting or activating (its cast's line says those, HIS-243).
     */
    private fun laterAnswers(event: GameEvent, state: GameState?, viewer: String, names: Map<String, String>, departed: Departed,
        sight: Sight?, named: MutableList<Named>? = null): Pair<List<String>, List<String>> {
        val steps = event.engine?.steps.orEmpty()
        val first = steps.indexOfFirst { it.input != null }
        if (first < 0) return emptyList<String>() to emptyList()
        var objectsSaid = steps[first].let { s -> (s.input as? Input.Answer)?.let { a -> beforeOf(s, a)?.about?.isNotEmpty() } } == true
        // Whose piles the answer before made one of
        var piling = steps[first].let { s -> (s.input as? Input.Answer)?.let { a -> beforeOf(s, a)?.takeIf { it.separating != null }?.decision?.player } }
        val resolving = ArrayList<String>()
        val placing = ArrayList<String>()
        for (step in steps.drop(first + 1)) {
            val input = step.input as? Input.Answer ?: continue
            val before = beforeOf(step, input) ?: continue
            if (before.decision is Decision.Random || before.decision is Decision.ManaPayment || input.answer == Answer.Option("Keep")) continue
            if (before.continuation is arcanum.engine.decision.Continuation.Announcing) continue
            if (before.about.isNotEmpty()) { if (objectsSaid) continue; objectsSaid = true }
            // HIS-302: the first of one player's piles made in this event already said them all ([PileWords.made])
            val player = before.decision.player
            if (before.separating?.now?.isNotEmpty() == true && piling == player) continue
            piling = player.takeIf { before.separating != null }
            val who = step.assumedBy?.let { by -> names.keys.firstOrNull { it != by.value } } ?: before.decision.player.value
            val whoText = if (who == viewer) "You" else org.asyncttwiz.automatum.PlayerNames.of(names, who, "The other player", "EngineEventText")
            val assumed = if (step.assumedBy?.value == viewer) " (assumed)" else ""
            val answered = answerText(event, input, step, state, viewer, names, departed, sight, whoText, assumed)
            named?.addAll(answered.named)
            (if (before.continuation is arcanum.engine.decision.Continuation.PlacingTriggers) placing else resolving) += answered.text
        }
        if ((resolving.isNotEmpty() || placing.isNotEmpty()) && firstReveal("later/${event.id}/$viewer"))
            AppLog.info("game", "Answers after the acting input of ${event.id} (${event.author.take(8)}), read by ${viewer.take(8)}: " +
                (resolving + placing).joinToString(" | "))
        return resolving to placing
    }

    /** The decision [answer] answered in [step], as it was open. */
    private fun beforeOf(step: org.asyncttwiz.protocol.game.EngineStep, answer: Input.Answer): arcanum.engine.Pending? =
        step.changes.firstNotNullOfOrNull { (it as? Change.PendingSet)?.before?.takeIf { p -> p.decision.id == answer.decision } }

    /** What a pass led to (the most telling of: a spell or ability resolved, a new turn, a new step). */
    private fun passOutcome(event: GameEvent, state: GameState?, viewer: String, names: Map<String, String>,
        sight: Sight? = null): String? {
        val changes = event.engine?.changes.orEmpty()
        // The spell or ability that resolved leaves the Stack last (CR 608.2n): what it countered left before it
        changes.lastOrNull { it is Change.StackItemRemoved }?.let { it as Change.StackItemRemoved }?.let { removed ->
            return "${itemName(removed.item, state, viewer, sight)} resolved"
        }
        val steps = changes.filterIsInstance<Change.Step>()
        val last = steps.lastOrNull()?.after ?: return null
        val first = steps.first().before
        if (last.number != first.number) return "Turn ${last.number} → ${if (last.active.value == viewer) "you" else org.asyncttwiz.automatum.PlayerNames.of(names, last.active.value, "the other player", "EngineEventText")}"
        return if (last.step != first.step) org.asyncttwiz.automatum.EngineProjection.position(last.step).label else null
    }

    /**
     * What [viewer] may see in [state] ([Host.visible]), worked out once for all the texts made from one state ([of]'s
     * sight): web frame rate (owner, 2026-11-20: the desktop table stutters when plays happen), each card a text named
     * worked the whole layers out again, on the page's thread, for every new event of the timeline.
     */
    class Sight(val state: GameState, val viewer: String,
        /** HIS-263 (owner, 2026-12-01): the texts are a replay's, which shows anything either player could see: the other
         * player's draws are named too ([EngineConsequences]). */
        val replay: Boolean = false) {
        val ids: Set<ObjectId> by lazy { Host.visible(state, PlayerId(viewer)) }
    }

    /** [name] for the game log's other texts ([EngineConsequences.choices]). */
    internal fun visibleName(id: ObjectId?, state: GameState?, viewer: String, sight: Sight? = null): String? = name(id, state, viewer, sight)

    /** The name of [id] as [viewer] may see it in [state] (the card's latest object), or null; [sight], when of the same
     * state and viewer, says what they see. */
    private fun name(id: ObjectId?, state: GameState?, viewer: String, sight: Sight? = null): String? {
        val card = (id as? ObjectId.Card)?.card ?: return null
        val s = state ?: return null
        val obj = s.objects[id] ?: s.objects.values.lastOrNull { it.card == card } ?: return null
        if (obj.faceDown) return null
        val seen = sight?.takeIf { it.state === s && it.viewer == viewer }?.ids ?: Host.visible(s, PlayerId(viewer))
        if (obj.id !in seen) return null
        return obj.shownFace?.name
    }

    /**
     * HIS-240 (owner 2026-11-20, the game log: "let's keep the colors"): the names [event]'s text ([of]) may hold, each
     * with whose it is (an account id): the players ("You" and "you" for [viewer], the others by their names), the card
     * cast or played and an ability's source by the player who did it, what resolved by its controller, and cards exiled
     * face up from a library by that library's owner. Only names [viewer] may see: a hidden card gives none (HIS-062).
     */
    fun marks(event: GameEvent, state: GameState?, viewer: String, names: Map<String, String>, departed: Departed, sight: Sight? = null): List<EventTextMark> {
        val marks = ArrayList<EventTextMark>()
        marks += EventTextMark("You", viewer)
        marks += EventTextMark("you", viewer)
        marks += EventTextMark("yourself", viewer)
        for ((account, name) in names) if (account != viewer && name.isNotBlank()) marks += EventTextMark(name, account)
        fun card(id: ObjectId?, whose: PlayerId) { name(id, state, viewer, sight)?.let { marks += EventTextMark(it, whose.value) } }
        // HIS-302: the picked piles' permanents by whose piles they are
        for (pick in picks(event)) pick.names.filterNotNull().distinct().forEach { marks += EventTextMark(it, pick.separated.player.value) }
        // HIS-240, HIS-244 (owner 2026-11-21): a target seen by its whole words ("Bob's Ember Cub", "Ember Cub in your graveyard") in its
        // controller's colour (its owner's off the battlefield and the Stack); a hidden one ("a card in Bob's hand") stays plain
        fun targets(named: List<Named>) { named.forEach { n -> n.whose?.let { marks += EventTextMark(n.text, it) } } }
        // HIS-243, HIS-240 (owner 2026-11-29): the names in what was chosen as it was cast ("sacrificed Ash Pup")
        fun choices() = EngineConsequences.choices(event, state, viewer, names, departed, sight).forEach { line ->
            line.pieces.forEach { (text, whose) -> if (whose != null) marks += EventTextMark(text, whose) }
        }
        when (val input = event.engine?.steps?.firstOrNull { it.input != null }?.input) {
            is Input.Cast -> { card(input.card, input.player); targets(targets(spell(event, input), state, viewer, names, input.player, departed, sight, event.id)); choices() }
            is Input.PlayLand -> card(input.card, input.player)
            is Input.Activate -> { card(input.source, input.player); targets(targets(activated(event, input), state, viewer, names, input.player, departed, sight, event.id)); choices() }
            is Input.DeclareAttackers -> targets(attacked(input, state, viewer, names, departed, sight, event.id).map { it.first })
            // HIS-288: the cards and players an answer names
            is Input.Answer -> targets(answerText(event, input, event.engine?.steps?.firstOrNull { it.input != null }, state, viewer, names,
                departed, sight, "", "").named)
            else -> {}
        }
        // HIS-288 (owner, 2026-12-15): the cards and players the answers after the acting input name
        ArrayList<Named>().also { later -> laterAnswers(event, state, viewer, names, departed, sight, later); targets(later) }
        val changes = event.engine?.changes.orEmpty()
        // What resolved, and (HIS-288, owner 2026-12-15) what an answer's resolution countered, by its controller
        changes.filterIsInstance<Change.StackItemRemoved>().forEach { removed ->
            val item = removed.item
            val shown = when (val id = item.id) {
                is ObjectId.Card -> name(id, state, viewer, sight)
                else -> item.snapshots.firstOrNull { it.id == item.source }?.characteristics?.name ?: name(item.source, state, viewer, sight)
            } ?: item.copyOf?.let { name(it, state, viewer, sight) }
            // CR 112.2: its controller as it left the Stack, who may have gained control of the spell, or of a copy of one, since it was put there
            val controller = changes.asSequence().filterIsInstance<Change.ZoneChange>().flatMap { it.moves }
                .firstOrNull { it.before.id == item.id }?.seen?.controller ?: removed.seen?.controller ?: item.controller
            shown?.let { marks += EventTextMark(it, controller.value) }
        }
        // HIS-234: the cards exiled face up from a library are public: their owner's
        changes.filterIsInstance<Change.ZoneChange>().flatMap { it.moves }
            .filter { it.from == arcanum.api.Zone.Library && it.to == arcanum.api.Zone.Exile && !it.after.faceDown && !it.before.token }
            .forEach { m -> m.after.definition?.faces?.getOrNull(m.after.face)?.name?.let { marks += EventTextMark(it, m.before.owner.value) } }
        return marks.distinct()
    }

    /**
     * HIS-240: [text] cut into pieces, each name of [marks] found in it as a whole word (the longest first) with whose it
     * is, the rest with nobody's. The pieces' words joined are [text].
     */
    fun pieces(text: String, marks: List<EventTextMark>): List<Pair<String, String?>> {
        if (marks.isEmpty() || text.isEmpty()) return listOf(text to null)
        val sorted = marks.filter { it.text.isNotEmpty() }.sortedByDescending { it.text.length }
        fun wordChar(c: Char) = c.isLetterOrDigit()
        val pieces = ArrayList<Pair<String, String?>>()
        val plain = StringBuilder()
        var i = 0
        while (i < text.length) {
            val atStart = i == 0 || !wordChar(text[i - 1])
            val mark = if (!atStart) null else sorted.firstOrNull { m ->
                text.startsWith(m.text, i) && (i + m.text.length == text.length || !wordChar(text[i + m.text.length]))
            }
            if (mark == null) { plain.append(text[i]); i++; continue }
            if (plain.isNotEmpty()) { pieces += plain.toString() to null; plain.clear() }
            pieces += mark.text to mark.owner
            i += mark.text.length
        }
        if (plain.isNotEmpty()) pieces += plain.toString() to null
        return pieces
    }

    /** HIS-070 on engine events: the event's icon. */
    fun icon(event: GameEvent): HistoryIcon {
        val input = event.engine?.steps?.firstOrNull { it.input != null }?.input
        return when (input) {
            null -> when {
                event.table.any { it is GameTableChange.AttackDraft || it is GameTableChange.BlockDraft } -> HistoryIcon.GPS_FIXED
                event.table.any { it is GameTableChange.EarlyAnswered } -> HistoryIcon.STICKY_NOTE_2
                event.table.any { it is GameTableChange.Suggestion || it is GameTableChange.ResultOk } -> HistoryIcon.EMOJI_EVENTS
                else -> HistoryIcon.SETTINGS_BACKUP_RESTORE
            }
            is Input.StartGame -> HistoryIcon.FLAG
            is Input.Cast -> HistoryIcon.LAYERS
            is Input.PlayLand -> HistoryIcon.SPACE_DASHBOARD
            is Input.Activate -> HistoryIcon.ADS_CLICK
            is Input.PassPriority -> {
                val steps = event.engine?.changes.orEmpty().filterIsInstance<Change.Step>()
                when {
                    event.engine?.changes.orEmpty().any { it is Change.StackItemRemoved } -> HistoryIcon.CHECK
                    steps.isNotEmpty() && steps.first().before.number != steps.last().after.number -> HistoryIcon.SKIP_NEXT
                    else -> HistoryIcon.ARROW_FORWARD
                }
            }
            is Input.DeclareAttackers, is Input.DeclareBlockers -> HistoryIcon.SWORDS
            is Input.SetupAnswer, is Input.Answer -> if ((input as? Input.SetupAnswer)?.answer == Answer.Option("Mulligan") ||
                (input as? Input.Answer)?.answer == Answer.Option("Mulligan")) HistoryIcon.SHUFFLE else HistoryIcon.CHECK
            is Input.Concede -> HistoryIcon.OUTLINED_FLAG
            is Input.AgreedResult -> HistoryIcon.EMOJI_EVENTS
            else -> HistoryIcon.ADS_CLICK
        }
    }

    /** LOB-297: a companion chosen ahead of the open decision ([Input.SetupAnswer]), told from the cards a mulligan puts on the bottom (never none)
     * by what it did; null for those. */
    private fun companionAhead(input: Input.SetupAnswer, step: org.asyncttwiz.protocol.game.EngineStep?, who: String, name: (ObjectId) -> String?): String? {
        val chosen = (input.answer as? Answer.Objects)?.chosen ?: return null
        if (chosen.isNotEmpty() && step?.changes.orEmpty().none { it is Change.ObjectStatusChanged && it.id in chosen }) return null
        return companionWords(who, chosen.map { name(it) ?: "a card" })
    }

    /**
     * LOB-297 (owner, 2026-12-31): whether [event] is another player than [viewer] choosing no companion on the table (a stand-in answer assumed for them
     * too): shown to [viewer] nowhere, as they aren't told that there was one to reveal.
     */
    fun noCompanionOfAnother(event: GameEvent, viewer: String): Boolean {
        val step = event.engine?.steps?.firstOrNull { it.input != null } ?: return false
        return when (val input = step.input) {
            // Cards put on the bottom ahead of the open decision are never none ([companionAhead])
            is Input.SetupAnswer -> input.player.value != viewer && (input.answer as? Answer.Objects)?.chosen?.isEmpty() == true
            is Input.Answer -> (input.answer as? Answer.Objects)?.chosen?.isEmpty() == true && step.changes.any { c ->
                val asked = (c as? Change.PendingSet)?.before?.decision
                asked is Decision.ChooseObjects && asked.id == input.decision && asked.revealsCompanion && asked.player.value != viewer
            }
            else -> false
        }
    }

    /** LOB-297: a companion chosen on the table: "You revealed Ember Stowaway as your companion"; none: read by its player only
     * ([noCompanionOfAnother]). */
    private fun companionWords(who: String, revealed: List<String>): String = when {
        revealed.isNotEmpty() -> "$who revealed ${revealed.joinToString()} as ${if (who == "You") "your" else "their"} companion"
        else -> "$who chose no companion"
    }

    /** Whose colour an event shows in (HIS-005): an assumed input is the other player's (I-D56 §14); the server's own
     * events (the game's start) are the system's. */
    fun colourOf(event: GameEvent, players: List<String>): String? {
        val step = event.engine?.steps?.firstOrNull { it.input != null }
        if (step?.input is Input.StartGame) return null
        step?.assumedBy?.let { by -> return players.firstOrNull { it != by.value } }
        return event.author.takeIf { it in players }
    }
}

/** HIS-283, TBL-249: a coin flip an event made: [player] (an account id) flipped and [won] or lost the flip (CR 705); not [called], a
 * flip that only asks heads or tails, which nobody wins or loses (CR 705.2): [won] then says it came up heads. */
data class CoinFlip(val player: String, val won: Boolean, val called: Boolean = true)

/** HIS-240: a name in an event text ([EngineEventText.marks]) and whose it is ([owner], an account id), which colours it. */
data class EventTextMark(val text: String, val owner: String)

/**
 * HIS-031 on engine state: the change flashes and delta tags between two boards shown one after the other by the events
 * that led from one to the other (live, playback, the player's own actions, take-backs): life, P/T, step and turn, face
 * and control; library shuffles for their animation. Never on a load (a jump).
 */
object EngineChanges {
    /** HIS-031 (playtest Q): the kinds of change whose delta tags add up and pop with each board that brings one
     * ([EngineGame.Transition.stepChanges]). */
    val STEPPED: Set<TableChangeKind> = setOf(TableChangeKind.LIFE, TableChangeKind.PLAYER_COUNTER, TableChangeKind.CORNER,
        TableChangeKind.DIES, TableChangeKind.COUNTER, TableChangeKind.TEXT_MARK, TableChangeKind.PLAYER_STATE, TableChangeKind.DAY_NIGHT)

    /** HIS-284 (owner, 2026-12-14): the player states whose gaining shows a chip by the player's life square. */
    val PLAYER_STATES: Set<String> = setOf("Monarch", "Initiative")

    /**
     * HIS-284, HIS-285: what the change chips compare between two boards besides the board itself: the battlefield cards the
     * viewer sees ([cards]: their state words, TBL-190, their counters by name and the one their corner shows, TBL-021), each
     * player's [designations] among [PLAYER_STATES] and the game's day or night ([dayNight]: "Day", "Night", null while neither).
     */
    data class ChipFacts(val cards: Map<String, CardFacts> = emptyMap(), val designations: Map<String, Set<String>> = emptyMap(),
        val dayNight: String? = null)

    /** A battlefield card's [states] (TBL-133's words), its [counters] by the name players read ("+1/+1", "lore") and the counter
     * its corner shows ([primary], TBL-021), null for one whose corner is its P/T or nothing. */
    data class CardFacts(val states: List<String> = emptyList(), val counters: Map<String, Int> = emptyMap(), val primary: String? = null)

    /** HIS-284, HIS-285: [ChipFacts] of [board], from its computed values (null without them: nothing compared) and its engine state. */
    fun facts(board: TableBoard): ChipFacts? {
        val computed = board.values?.computed ?: return null
        return facts(computed.cards.values, board.engine?.state)
    }

    /** [ChipFacts] of the battlefield's [cards] as worked out and of [state]'s players and day or night. */
    fun facts(cards: Collection<org.asyncttwiz.automatum.ComputedCard>, state: GameState?): ChipFacts = ChipFacts(
        cards.associate { c -> c.cardId to CardFacts(c.states, c.counters.associate { it.name to it.count }, c.primary?.name) },
        state?.players.orEmpty().associate { p ->
            p.id.value to org.asyncttwiz.automatum.PlayerStates.of(state!!, p.id.value).map { it.label }.filterTo(LinkedHashSet()) { it in PLAYER_STATES }
        }.filterValues { it.isNotEmpty() },
        state?.let { org.asyncttwiz.automatum.PlayerStates.dayOrNight(it)?.label })

    /** HIS-285: a P/T counter's name as players read it ("+1/+1", "-1/-1", "+1/+0"). */
    private val PT_COUNTER = Regex("[+-]\\d+/[+-]\\d+")

    /** HIS-284: a state word as its chip says it: a Room's doors (TBL-190: "Left unlocked", "Right unlocked") read "Unlocked". */
    fun chipWord(word: String): String = if (word.endsWith("unlocked")) "Unlocked" else word

    /**
     * HIS-284, HIS-285 (owner, 2026-12-14; prod report 6Z2TFD: a Room cast as a door showed no unlock): the chips from [before] to
     * [after] ([was] and [now] their facts): a card's counter changed by a number on its bubble (the counter its corner shows on
     * its corner, as P/T's, [TableChangeKind.CORNER]), on a card already on the battlefield; a player's counter changed on its chip;
     * and, with [words] (forward: never on a take-back), a card's new state words (one entering with them too: a Room cast as a door
     * enters with it unlocked), a player become the monarch or taken the initiative, the day or night begun. HIS-285 (owner,
     * 2026-12-15): a P/T counter ("+1/+1", "-1/-1") of a card in [powerToughness] (its P/T changed with it) shows only the P/T's own
     * tag; a card's last counter of a kind removed carries its card's bubbles as they were ([TableChange.bubblesBefore]). HIS-285
     * (owner, 2026-12-17): a player's counter fallen to 0 carries where its chip was among [playerChips], each player's state chip
     * labels before ([TableChange.chipBefore]).
     */
    fun chips(before: org.asyncttwiz.protocol.BoardState, after: org.asyncttwiz.protocol.BoardState, was: ChipFacts, now: ChipFacts,
        words: Boolean = true, powerToughness: Set<String> = emptySet(),
        playerChips: Map<String, List<String>> = emptyMap()): List<TableChange> = buildList {
        val controllers = after.containers.associate { it.id to it.accountId }
        val owners = after.cards.associate { it.id to controllers[it.containerId] }
        // HIS-062, CR 400.7: a card that lies there hidden as another object than before is a new one: nothing of the old is compared
        val hiddenAnew = hiddenAnew(before, after)
        for ((card, facts) in now.cards) {
            val old = was.cards[card]?.takeIf { card !in hiddenAnew }
            if (old != null) for (name in (old.counters.keys + facts.counters.keys)) {
                val delta = (facts.counters[name] ?: 0) - (old.counters[name] ?: 0)
                if (delta == 0) continue
                val kind = if (name == facts.primary) TableChangeKind.CORNER else TableChangeKind.COUNTER
                if (kind == TableChangeKind.COUNTER && card in powerToughness && PT_COUNTER.matches(name)) continue
                val gone = kind == TableChangeKind.COUNTER && (facts.counters[name] ?: 0) == 0
                add(TableChange(TableChangeKey(card, kind, name = name.takeIf { kind == TableChangeKind.COUNTER }),
                    listOf(bigIntegerOf(delta.toLong())), owner = owners[card],
                    bubblesBefore = if (gone) old.counters.filter { it.key != old.primary }.toList() else null))
            }
            if (!words) continue
            val fresh = (facts.states - old?.states.orEmpty().toSet()).map(::chipWord).distinct()
            if (fresh.isNotEmpty()) add(TableChange(TableChangeKey(card, TableChangeKind.TEXT_MARK), owner = owners[card],
                text = fresh.joinToString(", ")))
        }
        for (p in after.players) {
            val old = before.players.firstOrNull { it.accountId == p.accountId } ?: continue
            val counts = p.typedCounters.associate { org.asyncttwiz.automatum.ComputedBoard.counterName(it.kind) to it.count }
            val oldCounts = old.typedCounters.associate { org.asyncttwiz.automatum.ComputedBoard.counterName(it.kind) to it.count }
            for (name in oldCounts.keys + counts.keys) {
                val delta = (counts[name] ?: 0) - (oldCounts[name] ?: 0)
                if (delta == 0) continue
                val fallen = (counts[name] ?: 0) == 0
                add(TableChange(TableChangeKey(p.accountId, TableChangeKind.PLAYER_COUNTER, name = name),
                    listOf(bigIntegerOf(delta.toLong())), owner = p.accountId,
                    chipBefore = if (!fallen) null else playerChips[p.accountId]?.indexOfFirst {
                        org.asyncttwiz.automatum.PlayerStates.saysCounter(it, name) }?.takeIf { it >= 0 }))
            }
            if (words) for (state in now.designations[p.accountId].orEmpty() - was.designations[p.accountId].orEmpty())
                add(TableChange(TableChangeKey(p.accountId, TableChangeKind.PLAYER_STATE, name = state), owner = p.accountId, text = state))
        }
        if (words && now.dayNight != null && now.dayNight != was.dayNight)
            add(TableChange(TableChangeKey("table", TableChangeKind.DAY_NIGHT), text = "It became ${now.dayNight.lowercase()}"))
    }

    /** TBL-038 (playtest Q): the cards (ATW card ids) [change] puts into a graveyard from the battlefield (they die, CR 700.4:
     * destroyed, sacrificed, a creature with lethal damage or no toughness, a token too). */
    fun died(change: Change): List<String> = if (change !is Change.ZoneChange) emptyList() else change.moves
        .filter { it.before.zone == arcanum.api.Zone.Battlefield && it.after.zone == arcanum.api.Zone.Graveyard }.map { it.before.id.card.value }

    /** TBL-038 (playtest Q): the cards [events] put into a graveyard from the battlefield ([died]). */
    fun died(events: List<GameEvent>): Set<String> = events.flatMapTo(LinkedHashSet()) { e -> e.engine?.changes.orEmpty().flatMap(::died) }

    /** TBL-125 (owner, 2026-12-01): the cards on the battlefield of [before] that are in a graveyard on [after] (they died on
     * the way: a sacrifice paid as a cost of the player's own action, its early board [EngineGame.preview] made before its event). */
    fun died(before: org.asyncttwiz.protocol.BoardState, after: org.asyncttwiz.protocol.BoardState): Set<String> {
        fun zones(board: org.asyncttwiz.protocol.BoardState): Map<String, org.asyncttwiz.protocol.PlayZone?> {
            val zone = board.containers.associate { it.id to it.zone }
            return board.cards.associate { it.id to zone[it.containerId] }
        }
        val now = zones(after)
        return zones(before).filter { (id, zone) -> zone == org.asyncttwiz.protocol.PlayZone.BATTLEFIELD &&
            now[id] == org.asyncttwiz.protocol.PlayZone.GRAVEYARD }.keys
    }

    /**
     * HIS-062, CR 400.7, 701.40e (set frf): the cards that lie hidden (face down) on [after]'s battlefield as another object than on
     * [before], such as those exiled in a shuffled face-down pile and manifested or cloaked: which of them is which card isn't
     * known to the other player, so no change chip compares them with what they were.
     */
    fun hiddenAnew(before: org.asyncttwiz.protocol.BoardState, after: org.asyncttwiz.protocol.BoardState): Set<String> {
        val was = before.cards.associate { it.id to it.zoneChanges }
        val battlefield = after.containers.filter { it.zone == PlayZone.BATTLEFIELD }.mapTo(HashSet()) { it.id }
        return after.cards.filter { it.covered && it.containerId in battlefield && (was[it.id] ?: it.zoneChanges) != it.zoneChanges }
            .mapTo(HashSet()) { it.id }
    }

    /** P/T of the battlefield's creatures by card id, as the table shows them: from [model]'s view (worked out once per
     * state). */
    fun powerToughness(model: org.asyncttwiz.protocol.game.GameModel): Map<String, Pair<Int, Int>> {
        val state = model.engine
        val view = runCatching { model.view() }.getOrNull() ?: return emptyMap()
        return state.battlefield.mapNotNull { id ->
            val v = view[id] ?: return@mapNotNull null
            val p = v.power ?: return@mapNotNull null
            val t = v.toughness ?: return@mapNotNull null
            ((id as? ObjectId.Card)?.card?.value ?: return@mapNotNull null) to (p to t)
        }.toMap()
    }

    fun between(before: TableBoard, after: TableBoard, ptBefore: Map<String, Pair<Int, Int>>, ptAfter: Map<String, Pair<Int, Int>>,
        events: List<GameEvent>, words: Boolean = true): List<TableChange> = buildList {
        for (p in after.board.players) {
            val old = before.board.players.firstOrNull { it.accountId == p.accountId }?.life?.toBigIntegerOrNull() ?: continue
            val new = p.life.toBigIntegerOrNull() ?: continue
            if (old != new) add(TableChange(TableChangeKey(p.accountId, TableChangeKind.LIFE), listOf(new - old)))
        }
        // HIS-062: a "-1/-1" by a creature just manifested from a shuffled pile would tell which card it is
        val hiddenAnew = hiddenAnew(before.board, after.board)
        for ((card, pt) in ptAfter) {
            if (card in hiddenAnew) continue
            val old = ptBefore[card] ?: continue
            if (old != pt) add(TableChange(TableChangeKey(card, TableChangeKind.CORNER),
                listOf(bigIntegerOf((pt.first - old.first).toLong()), bigIntegerOf((pt.second - old.second).toLong()))))
        }
        val bt = before.board.turn; val at = after.board.turn
        if (bt.number != at.number || bt.phase != at.phase || bt.step != at.step) add(TableChange(TableChangeKey("turn", TableChangeKind.STEP)))
        val beforeCards = before.board.cards.associateBy { it.id }
        val battlefield = after.board.containers.filter { it.zone == PlayZone.BATTLEFIELD }.map { it.id }.toSet()
        for (card in after.board.cards) {
            val old = beforeCards[card.id]?.takeIf { card.id !in hiddenAnew } ?: continue
            if (card.containerId in battlefield && old.containerId in battlefield && card.containerId != old.containerId)
                add(TableChange(TableChangeKey(card.id, TableChangeKind.OWNER), owner = card.controllerOf(after)))
            if (old.containerId == card.containerId && (old.faceId != card.faceId || old.covered != card.covered))
                add(TableChange(TableChangeKey(card.id, TableChangeKind.FACE)))
        }
        // HIS-031 (owner 2026-11-19, prod faults 9SF97R, P86WUK: unlocking a door showed nothing): a Room on the battlefield
        // whose door was unlocked pulses as a control change does, in its controller's colour
        val unlocked = events.flatMap { e -> e.engine?.changes.orEmpty().filterIsInstance<Change.Happened>() }
            .mapNotNull { (it.event as? arcanum.engine.change.GameEvent.Unlocked)?.id as? ObjectId.Card }.map { it.card.value }.toSet()
        for (card in after.board.cards) {
            if (card.id !in unlocked || card.containerId !in battlefield) continue
            if (beforeCards[card.id]?.containerId == card.containerId)
                add(TableChange(TableChangeKey(card.id, TableChangeKind.UNLOCK), owner = card.controllerOf(after)))
        }
        // HIS-284, HIS-285: counters, state words, the monarch and the initiative, day and night
        val was = facts(before)
        val now = facts(after)
        // HIS-285 (owner, 2026-12-17): the players' state chips before, for a counter fallen to 0
        val playerChips = before.engine?.state?.let { state -> before.board.players.associate { p ->
            p.accountId to org.asyncttwiz.automatum.PlayerStates.of(state, p.accountId).map { it.label } } }.orEmpty()
        if (was != null && now != null) addAll(chips(before.board, after.board, was, now, words,
            ptAfter.keys.filterTo(HashSet()) { ptBefore[it] != null && ptBefore[it] != ptAfter[it] }, playerChips))
    }.distinctBy { it.key }

    /** HIS-283, TBL-249 (problem report FGB6Z9): the coins [event] flipped, in order: who flipped (an account id) and whether they won
     * (a flip nobody calls: whether it came up heads, CR 705.2). */
    fun coinFlips(event: GameEvent): List<CoinFlip> = event.engine?.changes.orEmpty().mapNotNull { c ->
        ((c as? Change.Happened)?.event as? arcanum.engine.change.GameEvent.CoinFlipped)?.let { CoinFlip(it.player.value, it.won, it.called) }
    }

    /**
     * TBL-249, HIS-283 (problem report FGB6Z9: the flipper's own End turn resolved the flip on a tentative line, the other player's
     * real events came first and the board was corrected, so the flip shown never reached the table): the flips of [events] (new to
     * the player after their own move lost a race, shown before at [shownAt] on [shownLine]) less those of the player's own events
     * dropped for them (the shown line's events after its last one still on [line]: published already, the same flips made
     * again), one of the same player and result for each. [CorrectedFlips.ended]: the dropped events' flips the new ones don't make
     * again: their chips end, while every other chip shows on for its time.
     */
    fun correctedFlips(shownLine: List<GameEvent>, shownAt: String, line: List<GameEvent>, events: List<GameEvent>): CorrectedFlips {
        val at = shownLine.indexOfFirst { it.id == shownAt }
        val ids = line.mapTo(HashSet()) { it.id }
        val dropped = if (at < 0) emptyList() else shownLine.subList(0, at + 1).takeLastWhile { it.id !in ids }
        val left = dropped.flatMap(::coinFlips).toMutableList()
        val fresh = events.flatMap(::coinFlips).filter { !left.remove(it) }
        return CorrectedFlips(fresh, left)
    }

    /** [correctedFlips]: the flips [fresh] to the player, and those shown that were taken back ([ended]). */
    class CorrectedFlips(val fresh: List<CoinFlip>, val ended: List<CoinFlip>)

    /** The libraries the events shuffled (their containers), for the shuffle animation. */
    fun shuffled(play: TableBoard, events: List<GameEvent>): Set<String> {
        val players = events.flatMap { e -> e.engine?.changes.orEmpty().filterIsInstance<Change.Shuffle>().map { it.player.value } }.toSet()
        return play.board.containers.filter { it.zone == PlayZone.LIBRARY && !it.temp && it.accountId in players }.map { it.id }.toSet()
    }

    private fun org.asyncttwiz.protocol.PlayCard.controllerOf(play: TableBoard): String? =
        play.board.containers.firstOrNull { it.id == containerId }?.accountId
}

/** The one short, one-line step vocabulary shared by the step button (TRN-007), the phase dialog's step squares
 *  (TRN-008) and the step arrow (TRN-017); the phase label or dialog title gives the rest. */
fun stepLabel(position: TurnPosition): String = when (position) {
    TurnPosition.PRECOMBAT_MAIN -> "Main 1"
    TurnPosition.BEGIN_COMBAT -> "Begin"
    TurnPosition.DECLARE_ATTACKERS -> "Attackers"
    TurnPosition.DECLARE_BLOCKERS -> "Blockers"
    TurnPosition.FIRST_STRIKE_DAMAGE -> "1st strike"
    TurnPosition.COMBAT_DAMAGE -> "Damage"
    TurnPosition.END_COMBAT, TurnPosition.END_STEP -> "End"
    TurnPosition.POSTCOMBAT_MAIN -> "Main 2"
    else -> position.label
}
