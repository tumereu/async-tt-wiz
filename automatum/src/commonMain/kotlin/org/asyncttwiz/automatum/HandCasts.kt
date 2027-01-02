package org.asyncttwiz.automatum

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CostPart
import arcanum.api.Mechanic
import arcanum.engine.AnnouncedRefusal
import arcanum.engine.CastScreen
import arcanum.engine.Engine
import arcanum.engine.decision.AnnounceStage
import arcanum.engine.decision.Announced
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Continuation
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.state.ObjectStatus
import arcanum.engine.view.AbilityInstance

/**
 * One way to cast or play a hand card (integration spec I-D50), a "way" chip above the raised card: the regular cast
 * (or a land's play) first, then the other ways the engine offers (another face or an Adventure, flashback, evoke,
 * other alternative costs, both halves fused). One way is chosen at a time.
 */
@kotlinx.serialization.Serializable
data class CastWayChip(
    /** The engine's [Input.Cast] or [Input.PlayLand]. */
    val input: Input,
    /** What the chip says: "Cast", "Play", a face's name, "Flashback", "Evoke", "Reel // Rend (fused)". */
    val name: String,
    /** The mana it costs now, in printed symbols ("{2}{R}"), without extras (X at its least); null when it costs none. */
    val cost: String?,
    /** The printed text of its alternative cost ("Evoke {R/G}{R/G}"), for the chip's details; null for the others. */
    val text: String?,
    /** Whether the engine sees a way to do it now (with the extras chosen so far when it is the chosen way). */
    val affordable: Boolean,
)

/**
 * An optional additional cost of the spell (I-D50), an "extra" chip ("+ Kicker {4}"): kicker, multikicker, buyback,
 * offspring, gift, teamwork and the others the rules call optional additional costs (CR 601.2b, 702.33). Extras add to any
 * way; each is on or off, a [repeatable] one (multikicker) counts how often it is paid.
 */
@kotlinx.serialization.Serializable
data class CastExtraChip(
    /** "Kicker", "Buyback", "Offspring", "Gift"; a cost without a keyword by what it costs ("Pay 2 life", "Pay {2}"), else
     * "Optional cost". */
    val name: String,
    /** Its mana in printed symbols ("{4}"); null when it costs no mana (a gift, tapping creatures). */
    val cost: String?,
    /** Its printed text ("Kicker {4}"), for the chip's details. */
    val text: String?,
    val repeatable: Boolean,
    /** Whether what the player has now pays the chosen way with this extra on (once more, for a repeatable one). */
    val affordable: Boolean,
    /** ZON-108 (owner 2026-11-29): an extra another permanent gives the spell (the Defilers' "you may pay 2 life"), as the panels
     * show it: its whole printed line with that permanent ("From Vahor's Ember Defiler: As an additional cost …"); null for
     * the card's own. */
    val full: String? = null,
    /** STK-140 (problem report 9RSRF5): which extra it is, as the engine names it: its ability's origin (printed on the card at
     * a place, or granted by another permanent's ability) and its place among that ability's optional costs. A tap waiting its
     * turn finds its extra by it, also when the extras before it changed meanwhile (a Defiler entering or leaving). */
    val key: String,
)

/**
 * The cost chips of a raised hand card (I-D50) for one choice ([way], [times]): the ways, the chosen way's extras, and
 * what Autotap would tap for it ([sources], ATW card ids; mana in the pool is spent first and taps nothing).
 */
@kotlinx.serialization.Serializable
data class HandCastOptions(
    val cardId: String,
    val ways: List<CastWayChip>,
    /** The chosen way, an index of [ways]. */
    val way: Int,
    val extras: List<CastExtraChip>,
    /** How often each of [extras] is paid (0: off), by index. */
    val times: List<Int>,
    val sources: Set<String>,
    /** Whether the choice can be paid now (the card is cast with it on its next tap). */
    val affordable: Boolean,
    /** The mana the choice costs in all, its extras included (X at its least); null when it costs none. */
    val total: String? = null,
) {
    val chosen: CastWayChip get() = ways[way]
}

/**
 * One complete way to cast or play a hand card (ZON-080, owner 2026-11-07), a chip above the raised card: a way of
 * [HandCastOptions.ways] with every optional extra decided ("Cast {1}{G}", "Cast with offspring {3}{G}"). A tap casts it at
 * once.
 */
@kotlinx.serialization.Serializable
data class CastChip(
    /** The way, an index of the card's ways ([HandCastOptions.ways]). */
    val way: Int,
    /** How often each optional extra of the way is paid (0: not), in the engine's order. */
    val times: List<Int>,
    /** The engine's [Input.Cast], [Input.PlayLand] or [Input.Activate]. */
    val input: Input,
    /** What the chip says: the way's name, with the extras paid ("Cast with kicker and offspring"). */
    val name: String,
    /** The smallest mana it can cost in all, extras included (an X as {X}); null when it costs none. */
    val cost: String?,
    /** The printed text of its alternative cost and extras, for the chip's details; null when none. */
    val text: String?,
    /** Whether the engine sees a way to do it now: the same verdict as [Engine.options] (castability §1.4). */
    val affordable: Boolean,
    /** The sources Autotap would tap for its smallest cost (ATW card ids). */
    val sources: Set<String>,
    /** Whether the cast asks anything before its payment (modes, X, targets, another choice). */
    val asks: Boolean,
    /** Castability §2: it can have other costs than [cost], or the search couldn't finish: shown as "cost + {?}". */
    val more: Boolean = false,
    /** TBL-212: the way as the card menu lists it, with why it can't be done now ([CardPlay.refusal]); null while it can be. */
    val refused: CardPlay? = null,
) {
    /** What the chip shows: its [cost], and with [more] "+ {?}" (our own notation, not MTG's). */
    val shownCost: String? get() = HandCasts.shownCost(cost, more)
}

/**
 * The chips of a raised hand card (ZON-080, owner 2026-11-07): one per complete way ([CastChip]) when it has at most
 * [HandCasts.MAX_CHIPS]; with more, [chips] is empty and the hand shows a single "Cast…" chip with the [cheapest] cost
 * that opens the cast panel.
 */
@kotlinx.serialization.Serializable
data class HandCastChips(
    val cardId: String,
    /** Every complete way, in the ways' order, each way's extras off first; empty when there are more than [HandCasts.MAX_CHIPS]. */
    val chips: List<CastChip>,
    /** How many complete ways the card has. */
    val count: Int,
    /** The cheapest cost among the card's ways (the "Cast…" chip's): the cheapest one the player can pay now, else the
     * cheapest; null when it costs none. */
    val cheapest: String?,
    /** Whether the engine sees a way to do any of them now. */
    val affordable: Boolean,
    /** The sources Autotap would tap for the regular way's smallest cost (ZON-079, outlined while the card is raised). */
    val sources: Set<String>,
    /** TBL-212: the card as [CastChip.refused], when none of its ways can be done now, with the reason its casts have in common
     * ([CardPlays.ofWays]; a land's play its own); null while one can. */
    val refused: CardPlay? = null,
) {
    /** More complete ways than chips: a single "Cast…" chip. */
    val more: Boolean get() = count > HandCasts.MAX_CHIPS
    /** Whether the card has any choice: several complete ways it can be cast now, or only another way than the regular
     * cast (cycling, evoke), or a regular cast that asks something before its payment. A card with none (the regular cast
     * is all it can do now, a greyed way beside it is no choice) is cast on its raised card's tap. */
    val choice: Boolean get() = more || chips.count { it.affordable } != 1 || chips.firstOrNull()?.let { !it.affordable || it.asks } != false
}

/**
 * Works out a hand card's cost chips (I-D50) by asking the engine of each choice: the cast is begun ([CastFlow]) with the extras
 * answered as chosen, and [CastScreen.castCosts] says its smallest cost, whether it can have others, whether it can be done (the same
 * verdict as [Engine.options]: a chip never denies what the engine lists, castability §1.4) and which sources Autotap would
 * tap for the smallest. Blocking; the app runs it on the Automatum worker.
 */
object HandCasts {
    /**
     * The chips of [cardId] for [viewer]'s choice [way] and [times], given its [offered] plays ([HandPlays.of]), of a cast
     * run on [source] ([CastFlow.Source.engine]); [definitions]: the game's card definitions by ATW definition digest (the
     * chips' names and texts). Null when the engine offers no way to cast or play it now (or [way] is out of range). [keys]: which
     * extra each of [times] counts ([CastExtraChip.key], STK-140: the counts reach their own extras also where the extras before
     * them changed with the board); null: by place.
     */
    fun options(source: CastFlow.Source, definitions: Map<String, CardDefinition>, viewer: String,
        cardId: String, offered: List<Input>, way: Int = 0, times: List<Int> = emptyList(),
        seeds: CastFlow.Seeds = CastFlow.Seeds { error("No randomness before a cast") }, keys: List<String>? = null): HandCastOptions? {
        fun start(input: Input, chosen: List<Int>, by: List<String>?): CastFlow =
            CastFlow.start(source, viewer, input, seeds, extras = chosen, extraKeys = by)
        val plays = ways(source, viewer, cardId, offered)
        if (plays.isEmpty() || way !in plays.indices) return null
        // A way the engine won't begin now (a cost it can't pay, not now) is still a chip, greyed (ZON-080)
        val first = try { start(plays[way], times, keys) } catch (_: IllegalArgumentException) { null }
        val extras = first?.let(::extrasOf).orEmpty()
        val named = extraKeys(extras)
        val chosen = extras.indices.map { i -> counted(times, keys, named[i], i).coerceAtLeast(0).let { if (extras[i].second.repeatable) it else minOf(it, 1) } }
        val current = probe { if (chosen == times && (keys == null || keys == named) && first != null) first else start(plays[way], chosen, named) }
        val cardDefinition = definitionOf(source, definitions, cardId, plays)
        val granted = grantedOf(source, plays)
        val printed = printedCosts(source, plays)
        val ways = plays.mapIndexed { i, input ->
            val probe = if (i == way) current else probe { start(input, emptyList(), null) }
            val plain = if (i == way && chosen.any { it > 0 }) probe { start(input, emptyList(), null) } else probe
            CastWayChip(input, wayName(cardDefinition, input, granted), shownCost(plain.cost, plain.more) ?: printed[i].takeIf { !plain.affordable || free(input) },
                wayText(cardDefinition, input, ownCost(source, input), granted),
                probe.affordable || (i == way && chosen.none { it > 0 } && input in offered))
        }
        val extraChips = extras.mapIndexed { i, (instance, mechanic) ->
            val more = chosen.toMutableList().also { it[i] = if (mechanic.repeatable) it[i] + 1 else 1 }
            val affordable = if (more == chosen) current.affordable else probe { start(plays[way], more, named) }.affordable
            val text = extraText(cardDefinition, instance)
            CastExtraChip(keywordName(mechanic) ?: paying(mechanic.cost)?.let { "Pay $it" } ?: "Optional cost", manaOf(mechanic),
                text, mechanic.repeatable, affordable, first?.let { granted(it, instance, text) },
                key = named[i])
        }
        return HandCastOptions(cardId, ways, way, extraChips, chosen, current.sources, current.affordable, current.cost)
    }

    /**
     * ZON-113 (owner, 2026-12-24): how often each extra of way [way] is paid as the cast panel of [from] changes to it: an extra both ways have
     * (the same ability) stays on, as often as it can still be paid beside those before it, and the others are off. [times]: how often each of
     * [from]'s own is paid, given back when [way] is its own. Blocking (a replay per try); the app runs it on the Automatum worker.
     */
    fun keptExtras(source: CastFlow.Source, viewer: String, offered: List<Input>, from: CastFlow, way: Int, times: List<Int>,
        seeds: CastFlow.Seeds = CastFlow.Seeds { error("No randomness before a cast") }): List<Int> {
        val input = ways(source, viewer, from.cardId, offered).getOrNull(way) ?: return emptyList()
        if (input == from.begin) return times
        fun start(chosen: List<Int>): CastFlow = CastFlow.start(source, viewer, input, seeds, extras = chosen)
        fun key(extra: Pair<AbilityInstance, Mechanic.AdditionalCost>) = extra.first.origin to extra.second
        val on = extrasOf(from).mapIndexed { i, extra -> key(extra) to times.getOrElse(i) { 0 } }.filter { it.second > 0 }.toMap()
        if (on.isEmpty()) return emptyList()
        val extras = try { extrasOf(start(emptyList())) } catch (_: IllegalArgumentException) { return emptyList() }
        return extras.foldIndexed(List(extras.size) { 0 }) { i, kept, extra ->
            ((on[key(extra)] ?: 0) downTo 1).map { n -> kept.toMutableList().also { it[i] = n } }.firstOrNull { probe { start(it) }.affordable } ?: kept
        }
    }

    /**
     * The chips of [cardId] (ZON-080, owner 2026-11-07): one per complete way, each way of the card ([options]) with each
     * combination of its optional extras on or off (a repeatable one paid at most once here; more is chosen in the cast
     * panel), in the ways' order, extras off first. With more than [MAX_CHIPS] only the ways' own costs are worked out (the
     * "Cast…" chip's [HandCastChips.cheapest]). Null when the engine offers no way to cast or play it now. Blocking (one
     * replay per question of each complete way); the app runs it on the Automatum worker.
     */
    fun chips(source: CastFlow.Source, definitions: Map<String, CardDefinition>, viewer: String, cardId: String,
        offered: List<Input>, seeds: CastFlow.Seeds = CastFlow.Seeds { error("No randomness before a cast") }): HandCastChips? {
        val plays = ways(source, viewer, cardId, offered)
        if (plays.isEmpty()) return null
        fun start(input: Input, chosen: List<Int>): CastFlow = CastFlow.start(source, viewer, input, seeds, extras = chosen)
        val cardDefinition = definitionOf(source, definitions, cardId, plays)
        val granted = grantedOf(source, plays)
        val printed = printedCosts(source, plays)
        // Each way begun plainly: its own cost and payment, and the extras it has; the engine's words for one it won't begin
        val unbegun = arrayOfNulls<String>(plays.size)
        val begun = plays.mapIndexed { i, input -> try { start(input, emptyList()) } catch (e: IllegalArgumentException) { unbegun[i] = e.message; null } }
        val plain = plays.indices.map { i -> probe { begun[i] ?: throw IllegalArgumentException(unbegun[i]) }.let { p ->
            // Castability §1.4: what the engine lists, the app doesn't deny again
            if (plays[i] in offered && !p.affordable) Probe(p.cost, p.sources, true, p.asks, p.more) else p
        } }
        val extras = begun.map { flow -> flow?.let(::extrasOf).orEmpty() }
        val combos = extras.map { list -> combinations(list.size) }
        val count = combos.sumOf { it.size }
        // A way the engine won't begin now shows its printed cost (no payment says it); a free one none
        val costs = plays.indices.map { i -> plain[i].cost ?: printed[i].takeIf { !plain[i].affordable || free(plays[i]) } }
        // TBL-212 (review 2026-12-24; owner, 2026-12-24): a greyed way says the engine's own reason, as the card menu does
        val state by lazy { source.run { error("No randomness while asking why a way can't be done") }.working }
        val view by lazy { Engine.view(state) }
        fun refused(input: Input, refusal: CardPlay.Refusal) =
            CardPlay(menuKind(cardDefinition, input), wayText(cardDefinition, input, ownCost(source, input), granted) ?: wayName(cardDefinition, input, granted), null, refusal)
        // The card's own reason, once nothing of it can be done: what its casts have in common, a land's play its own
        fun cardRefused(): CardPlay {
            val casts = plays.filterIsInstance<Input.Cast>()
            if (casts.isEmpty()) return refused(plays[0], CardPlays.refusal(state, view, plays[0], known = plain[0].why))
            return refused(casts[0], CardPlays.ofWays(state, view, casts, plays.indices.mapNotNull { i -> plain[i].why?.let { plays[i] to it } }.toMap()))
        }
        if (count > MAX_CHIPS) {
            val payable = plays.indices.filter { plain[it].affordable }
            val cheapest = (payable.ifEmpty { plays.indices.toList() }).minByOrNull { manaValue(costs[it]) }?.let { shownCost(costs[it], plain[it].more) }
            return HandCastChips(cardId, emptyList(), count, cheapest, payable.isNotEmpty(), plain[0].sources, if (payable.isEmpty()) cardRefused() else null)
        }
        val chips = plays.indices.flatMap { i ->
            combos[i].map { times ->
                val probe = if (times.none { it > 0 }) plain[i] else probe { start(plays[i], times) }
                val on = extras[i].filterIndexed { e, _ -> times[e] > 0 }
                val name = chipName(wayName(cardDefinition, plays[i], granted), on.map { it.second })
                val texts = listOfNotNull(wayText(cardDefinition, plays[i], ownCost(source, plays[i]), granted)) + on.mapNotNull { (instance, _) ->
                    val text = extraText(cardDefinition, instance)
                    begun[i]?.let { granted(it, instance, text) } ?: text
                }
                CastChip(i, times, plays[i], name, probe.cost ?: costs[i].takeIf { times.none { it > 0 } }, texts.joinToString("\n").ifEmpty { null },
                    probe.affordable, probe.sources, probe.asks, probe.more,
                    if (probe.affordable) null else refused(plays[i], CardPlays.refusal(state, view, plays[i], known = probe.why)))
            }
        }
        val payable = chips.filter { it.affordable }
        val cheapest = payable.ifEmpty { chips }.minByOrNull { manaValue(it.cost) }?.shownCost
        return HandCastChips(cardId, chips, count, cheapest, payable.isNotEmpty(), chips.first().sources, if (payable.isEmpty()) cardRefused() else null)
    }

    /**
     * ZON-108 (owner 2026-11-29): a complete way's chip name, [way] with the extras [on] paid: those of a keyword after "with"
     * ("Cast with kicker and offspring"), one without a keyword by what it costs after "paying" ("Cast paying 2 life"; after the
     * keywords' "Cast with kicker, paying 2 life"); one whose cost can't be said in a few words as "with optional cost".
     */
    internal fun chipName(way: String, on: List<Mechanic.AdditionalCost>): String {
        if (on.isEmpty()) return way
        val with = on.mapNotNull { m -> keywordName(m)?.lowercase() ?: "optional cost".takeIf { paying(m.cost) == null } }
        val paying = on.filter { it.keyword == null }.mapNotNull { paying(it.cost) }
        return way + (if (with.isEmpty()) "" else " with " + with.joinToString(" and ")) +
            (if (paying.isEmpty()) "" else (if (with.isEmpty()) "" else ",") + " paying " + paying.joinToString(" and "))
    }

    /**
     * The keyword of optional additional cost [m] as the card prints it, for its chips: "Kicker", "Offspring"; a multikicker
     * (CR 702.33c, a kicker of its kind, paid any number of times) "Multikicker" (owner 2026-12-01: card-derived text uses the
     * card's wording; it read "Kicker {R}"); null for a cost without a keyword.
     */
    internal fun keywordName(m: Mechanic.AdditionalCost): String? =
        if (m.repeatable && m.keyword == arcanum.api.Keyword.Kicker.Kind) arcanum.api.Keyword.Multikicker(m.cost).text else m.keyword?.text

    /** What a cost without a keyword costs in a few words, for its chip ("2 life", "{2}", "{2} and 2 life"); null when it is
     * anything else (a sacrifice, a blight: its chip keeps "optional cost"). */
    internal fun paying(cost: arcanum.api.Cost): String? {
        if (cost.parts.isEmpty()) return null
        val words = cost.parts.map { part ->
            when (part) {
                is CostPart.PayLife -> (part.amount as? arcanum.api.Value.Fixed)?.value?.let { "$it life" } ?: return null
                is CostPart.Mana -> part.cost.toString()
                else -> return null
            }
        }
        return words.joinToString(" and ")
    }

    /** An extra's printed text: its line on the card, else its own words (a granted one's whole printed line). */
    private fun extraText(definition: CardDefinition?, instance: AbilityInstance): String? =
        CastFlow.abilityText(definition, instance.origin)?.takeIf { it.isNotBlank() } ?: CastFlow.text(instance.ability)

    /**
     * ZON-108 (owner 2026-11-29): [text] of an extra another permanent gives the spell cast in [flow] (CR 613.1f: an ability a
     * static ability grants), with that permanent: "From Vahor's Ember Defiler: As an additional cost …"; null for the card's own.
     */
    private fun granted(flow: CastFlow, instance: AbilityInstance, text: String?): String? {
        val origin = instance.origin as? arcanum.engine.view.AbilityOrigin.FromAbility ?: return null
        val name = flow.state.obj(origin.source)?.let { o -> Engine.view(flow.state)[o.id]?.characteristics?.name ?: o.definition.faces.getOrNull(o.face)?.name }
            ?: return text
        return text?.let { "From $name: $it" }
    }

    /** Every combination of [size] extras on (1) or off (0): none first, then the first alone, the second alone, both, … */
    private fun combinations(size: Int): List<List<Int>> =
        (0 until (1 shl minOf(size, 4))).map { bits -> List(size) { e -> if (e < 4 && bits and (1 shl e) != 0) 1 else 0 } }

    /** The mana value of printed mana [cost] (X as 0), to find the cheapest; 0 for none. */
    private fun manaValue(cost: String?): Int = cost?.let(arcanum.api.ManaCost::parse)?.symbols.orEmpty().sumOf { symbol ->
        when (symbol) {
            is arcanum.api.ManaSymbol.Generic -> symbol.amount
            is arcanum.api.ManaSymbol.GenericHybrid -> symbol.amount
            is arcanum.api.ManaSymbol.Variable -> 0
            else -> 1
        }
    }

    /**
     * The open cast [flow] taken on to its payment (STK-024, owner 2026-11-07: the cast panel shows and lets the player
     * choose what pays while earlier questions are open): every question before it answered as the chips are worked out
     * (the way to its smallest cost, [CastScreen.castCosts]: X at its least), the open one with [open] when given (STK-024,
     * owner 2026-11-14: the X being set in the panel; the smallest way when the engine refuses it). [flow] itself when its payment
     * is open; null when it reaches no payment (a free spell, or a question without a listed answer). Blocking (one replay per
     * question).
     */
    fun ahead(flow: CastFlow, open: Answer? = null): CastFlow? {
        val pending = flow.pending ?: return null
        if (pending is Decision.ManaPayment) return flow
        var at = flow
        if (open != null) {
            at = try { flow.answer(open) } catch (_: IllegalArgumentException) { return ahead(flow) }
            if (at.pending is Decision.ManaPayment) return at
            at.pending ?: return null
        }
        for (answer in CastScreen.castCosts(at.state).answers) {
            at = try { at.answer(answer) } catch (_: IllegalArgumentException) { return null }
        }
        return at.takeIf { it.pending is Decision.ManaPayment }
    }

    /** The card's definition: the game's card data, else the engine's own object (its definition is always there). */
    private fun definitionOf(source: CastFlow.Source, definitions: Map<String, CardDefinition>, cardId: String, plays: List<Input>): CardDefinition? =
        source.board.cards.singleOrNull { it.id == cardId }?.let { definitions[it.definition] }
            ?: plays.firstNotNullOfOrNull { input ->
                val obj = when (input) { is Input.Cast -> input.card; is Input.Activate -> input.source; is Input.PlayLand -> input.card; else -> null }
                obj?.let { source.run { error("No randomness while naming ways") }.working.obj(it)?.definition }
            }

    /** The abilities the card of [plays] has now ([GrantedAbilities]). */
    private fun grantedOf(source: CastFlow.Source, plays: List<Input>): GrantedAbilities {
        val card = plays.firstNotNullOfOrNull { input -> when (input) { is Input.Cast -> input.card; is Input.Activate -> input.source; else -> null } }
        return GrantedAbilities { card?.let { Engine.view(source.run { error("No randomness while naming ways") }.working)[it] }?.characteristics?.abilities.orEmpty() }
    }

    /**
     * Every way to cast [cardId] the card has (ZON-080, owner playtest 2026-11-05 evening: the list comes from the card, the
     * engine only greys a way it can't begin or pay now), worked out as the engine lists them (CR 601.3: the castable
     * faces, each plainly and with each of its alternative costs, then both halves fused): each face that isn't a land,
     * plainly, the front face with each of its alternative costs (bestow, evoke, dash, blitz, overload, disguise,
     * prototype, mutate, …), another face with each of its own, and a split card's halves fused, always. A land's play
     * ("Play", greyed while it can't be played now). Then the card's special actions from the hand (foretell, plot) and
     * its abilities that work in the hand (cycling and its kinds, channel, ninjutsu, …), each a way of its own. In the
     * engine's order, the plain cast of the front face (or a land's play) first. A card of the hand row from another zone
     * (ZON-079), its ways from there ([elsewhere]).
     */
    private fun ways(source: CastFlow.Source, viewer: String, cardId: String, offered: List<Input>): List<Input> {
        val call = source.run { error("No randomness while listing ways") }
        val state = call.working
        fun named(id: arcanum.engine.state.ObjectId) = (id as? arcanum.engine.state.ObjectId.Card)?.let { call.ids.atw(it.card) } == cardId
        val card = state.players.firstOrNull { it.id.value == viewer }?.hand.orEmpty().firstOrNull(::named)
            ?: return elsewhere(state, viewer, state.objects.keys.firstOrNull(::named), offered)
        val definition = state.obj(card)?.definition ?: return offered
        val player = arcanum.engine.state.PlayerId(viewer)
        val abilities = Engine.view(state)[card]?.characteristics?.abilities.orEmpty()
        // The special actions the card offers from the hand: its own (plot) and foretell (a rule of the engine's for a
        // card with foretell, CR 702.143b); then its activated abilities that work in the hand (CR 113.6j: cycling, channel)
        val front = definition.faces.firstOrNull()
        val instantOrSorcery = front?.types.orEmpty().any { it == arcanum.api.CardType.Instant || it == arcanum.api.CardType.Sorcery }
        val actions = abilities.filter { (it.ability as? Ability.SpecialAction)?.functionsIn.orEmpty().contains(arcanum.api.Zone.Hand) }
            .map { it.origin } +
            listOfNotNull(FORETELL.takeIf { abilities.any { it.ability is arcanum.api.Keyword.Foretell } }) +
            abilities.filter { it.ability is Ability.Activated &&
                arcanum.api.Zone.Hand in arcanum.engine.view.Functioning.zones(it.ability, instantOrSorcery) }.map { it.origin }
        val activations = actions.distinct().flatMap { CastScreen.activations(state, player, card, it, Engine.view(state)) }
        // A land: its play (the engine's, or greyed when it can't be played now), then the rest
        if (offered.any { it is Input.PlayLand } || arcanum.api.CardType.Land in front?.types.orEmpty())
            return costsInOrder(offered.ifEmpty { listOf(Input.PlayLand(player, card)) } + activations.filter { it !in offered }, activations)
        val all = castWays(Engine.view(state), player, card, definition)
        return costsInOrder(all + offered.filter { it !in all } + listOfNotNull(state.obj(card)?.let { barredLand(state, Engine.view(state), player, it) }) +
            activations.filter { it !in offered }, activations)
    }

    /** [ways] with those of one ability for its several costs ([Input.Activate.paying]) together, in [activations]' order (its own cost first), whichever can
     * be done now: a chip keeps its place as the other becomes payable. */
    private fun costsInOrder(ways: List<Input>, activations: List<Input.Activate>): List<Input> {
        val done = mutableSetOf<arcanum.engine.view.AbilityOrigin>()
        return ways.flatMap { way ->
            if (way !is Input.Activate || way.paying == null) listOf(way)
            else if (!done.add(way.ability)) emptyList()
            else activations.filter { it.ability == way.ability }
        }
    }

    /**
     * TBL-252 (owner, 2026-12-31): the play of [o], a card in [player]'s hand or one they may play from where it is, as its face that is a land, where an
     * effect keeps that land from entering the battlefield (CR 116.2a); null where nothing does.
     */
    internal fun barredLand(state: arcanum.engine.state.GameState, view: arcanum.engine.view.View, player: arcanum.engine.state.PlayerId,
        o: arcanum.engine.state.GameObject): Input.PlayLand? {
        if (o.zone == arcanum.api.Zone.Battlefield || o.zone == arcanum.api.Zone.Stack) return null
        val face = landFace(o.definition) ?: return null
        val mine = o.zone == arcanum.api.Zone.Hand && o.owner == player
        if (!mine && view[o.id]?.statuses.orEmpty().filterIsInstance<ObjectStatus.Playable>().flatMap { it.by }
                .none { it.player == player && it.how != null && it.how != arcanum.api.PlayKind.Cast }) return null
        val play = Input.PlayLand(player, o.id, face)
        return play.takeIf { CastScreen.refusal(state, it, view)?.contains(CardPlays.CANT_ENTER) == true }
    }

    /** The ways to cast [card], a card with [definition] in [player]'s hand, whether or not it can be cast that way now ([ways]): each face that
     * isn't a land with each of its alternative costs, then a split card's halves fused. */
    internal fun castWays(view: arcanum.engine.view.View, player: arcanum.engine.state.PlayerId, card: arcanum.engine.state.ObjectId,
        definition: CardDefinition): List<Input.Cast> {
        val faces = when (definition.layout) {
            arcanum.api.Layout.Split, arcanum.api.Layout.Adventure, arcanum.api.Layout.ModalDoubleFaced, arcanum.api.Layout.Omen ->
                definition.faces.indices.toList()
            else -> listOf(0)
        }.filter { face -> arcanum.api.CardType.Land !in definition.faces.getOrNull(face)?.types.orEmpty() }
        // The front face's alternative costs as the card in the hand has them (granted ones too); another face's, its own
        val alternatives = view[card]?.characteristics?.abilities.orEmpty()
            .filter { instance -> (instance.ability as? Ability.Static)?.mechanics.orEmpty().any { it is Mechanic.AlternativeCost } }
            .map { it.origin }
        fun alternativesOf(face: Int): List<arcanum.engine.view.AbilityOrigin?> =
            listOf(null) + if (face == faces.firstOrNull()) alternatives else printedAlternatives(definition, face)
        // Fused only for a split card (no refused probe, "it has no fuse", for every other card's menu)
        return faces.flatMap { face -> alternativesOf(face).map { Input.Cast(player, card, arcanum.engine.input.CastWay(face, it)) } } +
            listOfNotNull(Input.Cast(player, card, arcanum.engine.input.CastWay(fused = true)).takeIf { definition.layout == arcanum.api.Layout.Split })
    }

    /**
     * ZON-079 (owner, 2026-11-12): the ways of [card], a card of [viewer]'s hand row outside their hand, as a hand card's: what
     * the engine lists now ([offered]) first, then each use the engine's [ObjectStatus.Playable] names for [viewer] that isn't
     * listed now, greyed: a cast under the card's own permission (flashback, escape; else a plain cast under whichever
     * permission applies, [plainWay]), the play of its face that is a land ([landFace]), then its activated abilities and special actions
     * usable from its zone (unearth, embalm, "Return this card from your graveyard to your hand"), in the status's order. [offered] alone
     * without [card].
     */
    private fun elsewhere(state: arcanum.engine.state.GameState, viewer: String, card: arcanum.engine.state.ObjectId?,
        offered: List<Input>): List<Input> {
        val o = card?.let(state::obj) ?: return offered
        val player = arcanum.engine.state.PlayerId(viewer)
        val shown = Engine.view(state)[card] ?: return offered
        val by = shown.statuses.filterIsInstance<ObjectStatus.Playable>().firstOrNull()?.by?.firstOrNull { it.player == player }
            ?: return offered
        val own = when (by.how) {
            // a card one may play that is no land is cast (CR 701.18b)
            arcanum.api.PlayKind.Play, arcanum.api.PlayKind.Land -> listOfNotNull(landFace(o.definition)?.let { Input.PlayLand(player, card, it) })
            arcanum.api.PlayKind.Cast -> ownPermissions(Engine.view(state), player, o)
            null -> emptyList()
        }
        val casts = (own + offered.filter { it !is Input.Activate && it !in own })
            .ifEmpty { if (by.how != null) listOf(Input.Cast(player, card, plainWay(o.definition, shown.characteristics?.abilities.orEmpty()))) else emptyList() }
        val activations = by.abilities.flatMap { CastScreen.activations(state, player, card, it, Engine.view(state)) }
        val barred = barredLand(state, Engine.view(state), player, o).takeIf { casts.none { it is Input.PlayLand } }
        return casts + listOfNotNull(barred) + activations + offered.filterIsInstance<Input.Activate>().filter { it !in activations }
    }

    /** The face a card of [definition] is played as a land with: its front, or a modal double-faced card's other face (CR 712.9); null when it
     * can't be played as a land. */
    internal fun landFace(definition: CardDefinition): Int? = definition.faces.indices.firstOrNull { face ->
        arcanum.api.CardType.Land in definition.faces[face].types && (face == 0 || definition.layout == arcanum.api.Layout.ModalDoubleFaced) }

    /** The plain way to cast a card of [definition] with [abilities] where it is: as its front face; a land, never cast itself (CR 305.9), as its
     * Adventure (CR 716.3a) or its other half or face that isn't one, else face down for its disguise or the like (CR 702.168b). */
    internal fun plainWay(definition: CardDefinition, abilities: List<AbilityInstance>): arcanum.engine.input.CastWay {
        fun land(face: Int) = arcanum.api.CardType.Land in definition.faces.getOrNull(face)?.types.orEmpty()
        if (!land(0)) return arcanum.engine.input.CastWay()
        val others = when (definition.layout) {
            arcanum.api.Layout.Split, arcanum.api.Layout.Adventure, arcanum.api.Layout.ModalDoubleFaced, arcanum.api.Layout.Omen -> definition.faces.indices.drop(1)
            else -> emptyList()
        }
        others.firstOrNull { !land(it) }?.let { return arcanum.engine.input.CastWay(it) }
        return arcanum.engine.input.CastWay(alternative = abilities.firstOrNull { instance ->
            (instance.ability as? Ability.Static)?.mechanics.orEmpty().any { it is Mechanic.AlternativeCost && it.faceDown } }?.origin)
    }

    /** [player]'s casts of their card [o] under its own permissions to be cast from where it is (flashback, escape; CR 601.3a), whether or not
     * it can be now ([elsewhere]). */
    internal fun ownPermissions(view: arcanum.engine.view.View, player: arcanum.engine.state.PlayerId, o: arcanum.engine.state.GameObject): List<Input.Cast> =
        view[o.id]?.mechanics.orEmpty().filter { applied ->
            val m = applied.mechanic as? Mechanic.MayPlay
            applied.source == o.id && o.owner == player && m != null && m.from == o.zone && m.how == arcanum.api.PlayKind.Cast
        }.map { Input.Cast(player, o.id, arcanum.engine.input.CastWay(permission = arcanum.engine.input.Permission(it.source, it.origin, it.effect))) }

    /** The alternative costs printed on face [face] of [definition] (CR 118.9), as the engine names them: a static ability
     * by its place, a keyword's (evoke, dash, …) by its expansion's. */
    private fun printedAlternatives(definition: CardDefinition, face: Int): List<arcanum.engine.view.AbilityOrigin> =
        definition.faces.getOrNull(face)?.abilities.orEmpty().flatMapIndexed { i, ability ->
            val printed = arcanum.engine.view.AbilityOrigin.Printed(face, i)
            fun alternative(a: Ability?) = (a as? Ability.Static)?.mechanics.orEmpty().any { it is Mechanic.AlternativeCost }
            when {
                alternative(ability) -> listOf(printed)
                ability is arcanum.api.Keyword -> arcanum.api.KeywordExpansions.expand(ability).orEmpty()
                    .mapIndexedNotNull { j, a -> arcanum.engine.view.AbilityOrigin.Expansion(printed, j).takeIf { alternative(a) } }
                else -> emptyList()
            }
        }

    /** The engine's foretell special action (CR 702.143b), a rule rather than an ability of the card. */
    private val FORETELL = arcanum.engine.view.AbilityOrigin.Rule("foretell")

    /** The printed mana of each of [plays] (its alternative cost's, its face's, its special action's), shown on a way the
     * engine won't begin now (so no payment says it). */
    private fun printedCosts(source: CastFlow.Source, plays: List<Input>): List<String?> {
        val state = source.run { error("No randomness while listing ways") }.working
        return plays.map { input ->
            when (input) {
                is Input.Cast -> {
                    val o = state.obj(input.card)
                    val alternative = input.way.alternative
                    // ZON-079: a permission with a cost of its own (flashback, escape) shows that cost
                    val permitted = input.way.permission?.let { p -> Engine.view(state)[input.card]?.mechanics.orEmpty()
                        .firstOrNull { it.source == p.source && it.origin == p.ability && it.effect == p.effect }
                        ?.let { (it.mechanic as? Mechanic.MayPlay)?.cost } }
                    if (alternative != null) Engine.view(state)[input.card]?.characteristics?.abilities.orEmpty()
                        .firstOrNull { it.origin == alternative }?.let { (it.ability as? Ability.Static)?.mechanics.orEmpty()
                            .filterIsInstance<Mechanic.AlternativeCost>().firstOrNull()?.cost }?.let(::manaOf)
                    else if (permitted != null) manaOf(permitted)
                    else o?.definition?.faces?.getOrNull(input.way.face)?.manaCost?.toString()?.ifEmpty { null }
                }
                is Input.Activate -> input.paying.let { paying -> if (paying != null) manaOf(paying) else if (input.ability == FORETELL) "{2}" else Engine.view(state)[input.source]?.characteristics?.abilities.orEmpty()
                    .firstOrNull { it.origin == input.ability }?.let { (it.ability as? Ability.SpecialAction)?.cost ?: (it.ability as? Ability.Activated)?.cost }
                    ?.let(::manaOf) }
                else -> null
            }
        }
    }

    /** The mana of [cost] as printed ("{0}" too), or null when it has none. */
    internal fun manaOf(cost: arcanum.api.Cost): String? = cost.parts.filterIsInstance<CostPart.Mana>().joinToString("") { it.cost.toString() }.ifEmpty { null }

    /** What a way is in the card menu ([CardPlay.kind]). */
    private fun menuKind(definition: CardDefinition?, input: Input): CardPlay.Kind = when (input) {
        is Input.PlayLand -> CardPlay.Kind.Play
        is Input.Activate -> if (CastFlow.specialActionText(definition, input.ability) != null) CardPlay.Kind.Special else CardPlay.Kind.Ability
        else -> CardPlay.Kind.Cast
    }

    /** The printed text of a way, for its chip's details: its alternative cost's or special action's; null for a face. */
    private fun wayText(definition: CardDefinition?, input: Input, own: arcanum.api.Cost?, granted: GrantedAbilities): String? = when (input) {
        is Input.Cast -> input.way.alternative?.let { CastFlow.abilityText(definition, it, granted) }
        // TBL-115: a special action as an ability reads ("{1}{R}: Plot", "{2}: Foretell")
        is Input.Activate -> (CastFlow.specialActionText(definition, input.ability) ?: CastFlow.abilityText(definition, input.ability, granted))
            ?.let { CastFlow.payingText(it, own, input.paying) }
        else -> null
    }

    /** The own cost of the ability [input] activates where it says which it is paid with ([Input.Activate.paying]); null otherwise. */
    private fun ownCost(source: CastFlow.Source, input: Input): arcanum.api.Cost? {
        if (input !is Input.Activate || input.paying == null) return null
        val state = source.run { error("No randomness while naming ways") }.working
        val ability = Engine.view(state)[input.source]?.characteristics?.abilities.orEmpty().firstOrNull { it.origin == input.ability }?.ability
        return (ability as? Ability.Activated)?.cost ?: (ability as? Ability.SpecialAction)?.cost
    }

    /** ZON-108 (owner, 2026-12-31): whether [input] activates an ability for {0}: its chip says "{0}". */
    private fun free(input: Input): Boolean = (input as? Input.Activate)?.paying?.let { manaOf(it) } == "{0}"

    /**
     * STK-023 (owner playtest 2026-11-05 evening): the most the announcement open in [flow] ([Decision.Announce], an X)
     * may be so that the cast can still be finished, given the cheapest targets still to come (CR 601.2b before 601.2c:
     * [CastScreen.finishableWith], so an earlier choice is never a dead end); one less than its least when even that can't be
     * paid; at most [cap] (and the decision's own most). Null when no announcement is open. Blocking (a look-ahead per value
     * tried); the app runs it on the Automatum worker.
     */
    fun mostAnnounced(flow: CastFlow, cap: Int = MAX_ANNOUNCED): Int? = announceable(flow, cap)?.most

    /** What the X stepper offers for the announcement open in a cast: up to [most] ([mostAnnounced]), with [unpayable] the
     * values up to it known not to be payable (the gaps a reduction leaves, CR 601.2f), [untargeted] those with nothing to
     * target ("target permanent with mana value X", CR 601.2c, STK-138) and [prohibited] those a rule forbids the spell with ("can't cast spells with mana value 3 or less", CR 601.2e): Cast is greyed on
     * them (STK-052). */
    data class Announceable(val most: Int, val unpayable: Set<Int> = emptySet(), val untargeted: Set<Int> = emptySet(), val prohibited: Set<Int> = emptySet())

    /** [mostAnnounced] with the values that can't be taken ([Announceable]). Where a reduction may apply with a bigger one,
     * mana be spent on it only then, or X say what may be chosen or whether a rule forbids it ([CastScreen.payableWithGaps]), each value is tried; a run of [GAP_TRIED] that can't be paid ends the look
     * without answering "no": the stepper then stays open up to the top (STK-052: the payment's final check is exact). */
    fun announceable(flow: CastFlow, cap: Int = MAX_ANNOUNCED): Announceable? {
        val open = flow.pending as? Decision.Announce ?: return null
        val top = minOf(open.max ?: cap, cap).coerceAtLeast(open.min)
        fun pays(value: Int) = CastScreen.finishableWith(flow.state, Answer.Number(value))
        // CR 106.6, 202.3e, 601.2f: a reduction may start to apply as X grows, or mana be spent on it only then: what can be paid has gaps, so each value is tried, up to a run of those that can't.
        // STK-138, CR 601.2c, 601.2e: so has "target permanent with mana value X", and a rule about spells of some mana values
        if (CastScreen.payableWithGaps(flow.state)) {
            var most = open.min - 1
            var value = open.min
            var proven = false
            var run = 0
            val unpayable = mutableSetOf<Int>()
            val untargeted = mutableSetOf<Int>()
            val prohibited = mutableSetOf<Int>()
            while (value <= top && run < GAP_TRIED) {
                // STK-023: a value that can't be paid even at the most every reduction could take, with all that mana, or that asks more of something else than there is, ends the look exactly
                if (!CastScreen.announcedMayPay(flow.state, value)) { proven = true; break }
                // What X itself rules out is known for sure, and doesn't count towards the run: "target permanent with mana value X" with twenty and more mana
                when (CastScreen.announcedRefusal(flow.state, value)) {
                    AnnouncedRefusal.Targets -> untargeted += value
                    AnnouncedRefusal.Prohibited -> prohibited += value
                    AnnouncedRefusal.Objects -> unpayable += value
                    null -> if (pays(value)) { most = value; run = 0 } else { unpayable += value; run++ }
                }
                value++
            }
            // The run of values that can't be paid ran out before the top without that proof: unknown beyond it, so open up to the top
            if (!proven && value <= top) return Announceable(top, unpayable, untargeted, prohibited)
            fun Set<Int>.below(): Set<Int> = filterTo(mutableSetOf()) { it < most }
            return Announceable(most, unpayable.below(), untargeted.below(), prohibited.below())
        }
        return Announceable(mostWithoutGaps(open, top, ::pays))
    }

    /** The most of an announcement whose cost only grows with it: one less than its least when even that can't be paid. */
    private fun mostWithoutGaps(open: Decision.Announce, top: Int, pays: (Int) -> Boolean): Int {
        if (!pays(open.min)) return open.min - 1
        // Doubling steps up to the first value that can't be paid, then halving between it and the last that can
        var good = open.min
        var bad: Int? = null
        var step = 1
        while (good < top) {
            val next = minOf(good + step, top)
            if (pays(next)) { good = next; step *= 2 } else { bad = next; break }
        }
        var high = bad ?: return good
        while (high - good > 1) {
            val middle = (good + high) / 2
            if (pays(middle)) good = middle else high = middle
        }
        return good
    }

    /** The spell's optional additional costs as it is cast in [flow] (CR 601.2b), in the order the engine asks them. */
    internal fun extrasOf(flow: CastFlow): List<Pair<AbilityInstance, Mechanic.AdditionalCost>> {
        if (flow.begin !is Input.Cast) return emptyList()
        // The spell on the Stack (a new object, CR 400.7): the cast's own, or the top of the Stack once nothing is asked. ZON-108
        // (owner 2026-11-29): its view has those other objects give it as a spell too (the Defilers', CR 601.2a, 613.1)
        val spell = ((flow.call.pending?.continuation as? Continuation.Announcing)?.what as? Announced.Spell)?.card
            ?: flow.state.stack.lastOrNull() ?: return emptyList()
        return optionalCosts(Engine.view(flow.state)[spell]?.characteristics?.abilities.orEmpty())
    }

    private fun optionalCosts(abilities: List<AbilityInstance>): List<Pair<AbilityInstance, Mechanic.AdditionalCost>> =
        abilities.flatMap { instance ->
            (instance.ability as? Ability.Static)?.mechanics.orEmpty().filterIsInstance<Mechanic.AdditionalCost>()
                .filter { it.optional }.map { instance to it }
        }

    /**
     * STK-140 (problem report 9RSRF5): each of [extras]' name as the engine gives it, for [CastExtraChip.key]: its ability's origin
     * (printed on the card at a place, or granted by another permanent's ability, ZON-108) and its place among that ability's
     * optional costs.
     */
    internal fun extraKeys(extras: List<Pair<AbilityInstance, Mechanic.AdditionalCost>>): List<String> =
        extras.mapIndexed { i, (instance, _) -> "${instance.origin.key}#${extras.take(i).count { it.first.origin.key == instance.origin.key }}" }

    /** The count of the extra named [key] at place [place] among [times] chosen for the extras named [keys] (by place without
     * names); 0 for one not among them. */
    private fun counted(times: List<Int>, keys: List<String>?, key: String, place: Int): Int =
        if (keys == null) times.getOrElse(place) { 0 } else keys.indexOf(key).takeIf { it >= 0 }?.let { times.getOrElse(it) { 0 } } ?: 0

    /**
     * Answers the optional additional costs [call]'s cast asks now with [extras] (times paid, by index; missing: not
     * paid), as the cost chips chose them (I-D50): while the open question is the spell's next optional cost (CR 601.2b:
     * the engine asks them in order, after its modes, before splicing). Anything else is left open.
     */
    internal fun answerExtras(call: EngineRun, extras: List<Int>, keys: List<String>? = null) {
        repeat(MAX_EXTRAS) {
            val pending = call.pending ?: return
            val announcing = pending.continuation as? Continuation.Announcing ?: return
            val spell = announcing.what as? Announced.Spell ?: return
            if (announcing.stage != AnnounceStage.Modes) return
            val decision = pending.decision
            if (decision !is Decision.May && decision !is Decision.ChooseNumber) return
            val asked = announcing.choices.costs.values.keys.count { it.startsWith(OPTIONAL_KEY) }
            // Those other objects give the spell too, in its view, as the engine asks them (ZON-108)
            val optional = optionalCosts(Engine.view(call.working)[spell.card]?.characteristics?.abilities.orEmpty())
            // Every optional cost answered: a "splice onto it?" question follows (not an extra)
            if (asked >= optional.size) return
            val times = counted(extras, keys, if (keys == null) "" else extraKeys(optional)[asked], asked).coerceAtLeast(0)
            call.perform(Input.Answer(decision.id, when (decision) {
                is Decision.ChooseNumber -> Answer.Number(times)
                else -> Answer.YesNo(times > 0)
            }))
        }
    }

    /** The name of [input] on its chip: "Play" (or "Play <face>") for a land, "Cast" for the plain cast, else the way
     * ([CastFlow.wayLabel]) with its mana symbols left to the chip's cost. [granted]: the card's abilities now, naming what an effect gave it. */
    fun wayName(definition: CardDefinition?, input: Input, granted: GrantedAbilities = GrantedAbilities.None): String = when (input) {
        is Input.PlayLand -> if (input.face == 0) "Play" else definition?.faces?.getOrNull(input.face)?.name?.let { "Play $it" }
            ?: org.asyncttwiz.protocol.Faults.placeholder("CastFlow", "land face without its name", "Play",
                mapOf("card" to (definition?.faces?.joinToString(" // ") { it.name } ?: "?"), "face" to "${input.face}"))
        is Input.Cast -> {
            val way = input.way
            val parts = mutableListOf<String>()
            if (way.fused) CastFlow.fusedName(definition)?.let { parts += it }
            else if (way.face != 0) definition?.faces?.getOrNull(way.face)?.name?.let { parts += it }
            if (way.prototyped) CastFlow.prototypeText(definition)?.let(::withoutSymbols)?.let { parts += it }
            way.alternative?.let { origin -> parts += CastFlow.abilityText(definition, origin, granted)?.let(::withoutSymbols)?.ifBlank { null }
                ?: CastFlow.unnamedWay("alternative cost without its ability's text", definition, input, granted) }
            // ZON-107, ZON-108 (owner playtest 2026-11-19, N9): a card's own permission by its keyword ("Flashback"); any other
            // (an Adventure's card cast from exile, another object's permission) adds nothing: a plain "Cast" from that zone
            CastFlow.permissionPart(definition, input, granted)?.let { parts += withoutSymbols(it).ifBlank { it } }
            parts.joinToString(" · ").ifEmpty { "Cast" }
        }
        // A special action or an ability from the hand: its keyword ("Plot", "Foretell", "Cycling", "Swampcycling") or the
        // word before its dash ("Channel"); a plain "cost: effect" ability is "Activate"
        is Input.Activate -> if (input.ability == FORETELL) "Foretell"
            else if (CastFlow.companionAction(definition, input.ability)) CastFlow.COMPANION
            else CastFlow.abilityText(definition, input.ability, granted)?.let { text ->
                // ZON-108 (owner, 2026-12-31): beside its {0}, a cost without mana by its words ("Cycling—Pay 2 life"): the chip's cost says none
                if (input.paying?.let { manaOf(it) == null } == true) CastFlow.payingText(text, input.paying, input.paying).substringBefore('(').trim().trimEnd('.') else
                if (':' in text.substringBefore('(') && '—' !in text.substringBefore(':')) "Activate" else withoutSymbols(text).ifBlank { null }
            } ?: "Activate"
        else -> "Cast"
    }

    /** [text] without its mana symbols and the dash or reminder that follows a keyword ("Evoke {R/G}{R/G}" → "Evoke",
     * "Flashback—Sacrifice a Mountain." → "Flashback"). */
    internal fun withoutSymbols(text: String): String =
        text.substringBefore('(').substringBefore('—').replace(SYMBOL, "").trim().trimEnd('.', ',', ' ', '-')

    private fun manaOf(mechanic: Mechanic.AdditionalCost): String? = manaOf(mechanic.cost)

    /** What the engine says of a choice ([CastScreen.castCosts]): its smallest [cost], whether it can have [more], the [sources] Autotap
     * would tap for that, whether it can be done, whether it [asks] anything before the payment, and [why] it can't be done, in the engine's words
     * ([CastScreen.leftOut]'s). */
    private class Probe(val cost: String?, val sources: Set<String>, val affordable: Boolean, val asks: Boolean = false, val more: Boolean = false,
        val why: String? = null)

    /** Asks the engine of the choice [start] begins (see [HandCasts]). A choice the engine refuses to begin can't be done. */
    private fun probe(start: () -> CastFlow): Probe {
        val flow = try { start() } catch (e: IllegalArgumentException) { return Probe(null, emptySet(), false, why = e.message) }
        val open = flow.pending ?: return Probe(null, emptySet(), true)
        val costs = CastScreen.castCosts(flow.state)
        return Probe(costs.least?.shown()?.toString()?.ifEmpty { null }, sources(flow, costs.suggestion), costs.castable, costs.asks || open !is Decision.ManaPayment, costs.several,
            costs.refusal)
    }

    /** Castability §2: [cost], and "+ {?}" when it [more] can have other costs (our UI's own, not real MTG notation). */
    fun shownCost(cost: String?, more: Boolean): String? = when {
        !more -> cost
        cost == null -> "{0} + {?}"
        else -> "$cost + {?}"
    }

    private fun sources(flow: CastFlow, uses: List<ManaUse>): Set<String> = uses.flatMap { use ->
        when (use) {
            is ManaUse.Ability -> listOfNotNull(flow.atwCard(use.source))
            is ManaUse.Special -> use.objects.mapNotNull(flow::atwCard)
            else -> emptyList()
        }
    }.toSet()

    private const val OPTIONAL_KEY = "opt:"
    private const val MAX_EXTRAS = 16
    /** How many values in a row that can't be paid end the look for the most an X may be. */
    private const val GAP_TRIED = 20
    /** The most chips above a raised hand card; a card with more complete ways shows one "Cast…" chip ([HandCastChips.more]). */
    const val MAX_CHIPS = 4
    /** The most an X is ever offered ([mostAnnounced]). */
    const val MAX_ANNOUNCED = 99
    private val SYMBOL = Regex("""\{[^{}]+\}""")
}
