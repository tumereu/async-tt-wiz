package org.asyncttwiz.automatum

import arcanum.engine.Inspect
import org.asyncttwiz.protocol.Faults
import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Layer
import arcanum.api.Zone
import arcanum.engine.state.GameState
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityInstance
import arcanum.engine.view.AbilityOrigin
import arcanum.engine.view.Characteristics
import arcanum.engine.view.EffectSource
import arcanum.engine.view.ExplainedEffect
import arcanum.engine.view.View
import org.asyncttwiz.protocol.BoardState
import org.asyncttwiz.protocol.CardVisibility
import org.asyncttwiz.protocol.PlayState
import org.asyncttwiz.protocol.PlayZone
import org.asyncttwiz.protocol.SubmittedDefinition

/**
 * What a card on the Battlefield shows while Automatum is on (integration spec §3 I1): the engine's view of it next to
 * its values after layer 1 (printed, copied or face down, [arcanum.engine.view.ObjectView.base]).
 *
 * - [power]/[toughness]: after every continuous effect; null when the engine gives it none (not a creature, CR 208.3).
 * - [untilEndOfTurn]: an until-end-of-turn effect changes its power or toughness.
 * - [gained]/[lost]: keyword abilities it has that its base values don't, and the other way round (layer 6).
 * - [typeLine]/[colors]: its type line and colours when an effect changed them (layers 4, 5); null when unchanged.
 * - [counters]: its typed counters (§4.2), each kind once ([ShownCounter]).
 * - [primary]: TBL-021: the counter its rules make primary, for a permanent without P/T: a planeswalker's loyalty, a battle's
 *   defense, a Saga's lore (count 0 when it has none); null for one with P/T or with no such counter kind.
 * - [keywords]: every keyword ability it has.
 * - [states]: TBL-133: the states the rules keep on it ("Ring-bearer", "Goaded", "Monstrous", [CardStates.words]).
 * - [crew]: TBL-137: an uncrewed Vehicle's crew amount (CR 702.122a: it has crew and is no creature now); null otherwise.
 * - [cardTypes]: TBL-233: its card types now ("Artifact", "Creature"), after type-changing effects (layer 4).
 * - [tags]: TBL-234: its subtypes the cards the viewer can see refer to ([RelevantSubtypes]), in its type line's order, then
 *   those it has only as every creature type (changeling, CR 702.73a) by name.
 * - [frame]: TBL-245: the faint colour its frame takes from its colours now ([CardFrames.tint]); null when not worked out.
 * - [manaCost]: TBL-246: its mana cost as its symbols' text ("{2}{W/U}"); null without one.
 * - [wards]: CMB-103: each ward it has as its keyword badge says it: "Ward {2}" for a ward whose cost is mana, else "Ward".
 */
@kotlinx.serialization.Serializable
data class ComputedCard(
    val cardId: String,
    val power: Int?,
    val toughness: Int?,
    val basePower: Int?,
    val baseToughness: Int?,
    val untilEndOfTurn: Boolean = false,
    val gained: List<String> = emptyList(),
    val lost: List<String> = emptyList(),
    val typeLine: String? = null,
    val colors: String? = null,
    val counters: List<ShownCounter> = emptyList(),
    val primary: ShownCounter? = null,
    /** Every keyword ability it has now ("Flying", "First strike"), as the engine works them out (layer 6). */
    val keywords: List<String> = emptyList(),
    val states: List<String> = emptyList(),
    val crew: Int? = null,
    val cardTypes: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val frame: FrameTint? = null,
    val manaCost: String? = null,
    val wards: List<String> = emptyList(),
) {
    /** The computed P/T as the corner shows it ("3/3"); for a permanent without P/T its primary counter's count (TBL-021:
     * "4" loyalty); null when it has neither. */
    val corner: String? get() = if (power != null && toughness != null) "$power/$toughness" else primary?.count?.toString()

    /** The counters shown as bubbles on its art (owner, 2026-11-11): every kind but the one its corner shows. */
    val bubbles: List<ShownCounter> get() = counters.filter { primary == null || it.kind != primary.kind }

    /** Up (1) when the computed P/T is above the base in one value and below it in none, down (-1) the other way
     * round, 0 unchanged, null when it went up in one and down in the other (a switch). */
    val trend: Int?
        get() {
            val p = (power ?: return 0) - (basePower ?: return 0)
            val t = (toughness ?: return 0) - (baseToughness ?: return 0)
            return when {
                p == 0 && t == 0 -> 0
                p >= 0 && t >= 0 -> 1
                p <= 0 && t <= 0 -> -1
                else -> null
            }
        }

    /** The short marks the card shows besides its P/T: its states first (the chip is cut short, TBL-113, TBL-133), then
     * changed types and colours, keywords gained and lost (its counters are bubbles, [bubbles]). */
    val marks: List<String> get() = states + listOfNotNull(typeLine, colors) + gained + lost.map { "no $it" }
}

/**
 * [count] counters of one kind on a card as the table shows them (owner, 2026-11-11: counters as visuals): [kind] the engine's
 * kind (null when it can't be read), [name] as players read it ("+1/+1", "loyalty", "Flying counter", "charge").
 */
@kotlinx.serialization.Serializable
data class ShownCounter(val kind: CounterKind?, val name: String, val count: Int) {
    /** The words Inspect lists it with ("+1/+1 counter ×2", "loyalty counter"). */
    val words: String get() = (if (name.endsWith(" counter")) name else "$name counter").let { if (count == 1) it else "$it ×$count" }
}

/** One continuous effect on a card as Inspect lists it ([ComputedBoard.effects]): what it does ("+3/+3 until end of
 * turn") and, when known, the name of what it comes from ([source]). */
data class EffectChange(val text: String, val source: String? = null)

/** TBL-241, TBL-242: one section of the cards linked to a card as Inspect shows it ([ComputedBoard.links]): its [title] ("Exiled
 * with it", "Exiled by Banisher Cub until it leaves the battlefield") and the linked cards, by ATW card id. */
data class CardLink(val title: String, val cardIds: List<String>)

/**
 * The engine's view of a game's board (I1): [cards] by ATW card id for the Battlefield cards the engine gives values,
 * from the game's own engine state and view ([of]). When the device couldn't work the board out ([failed], the reason in
 * [unsupported]) nothing is computed and every card keeps its plain display. [explain] says where a card's values come from (Inspect).
 */
class ComputedBoard private constructor(
    val cards: Map<String, ComputedCard>,
    val unsupported: List<String>,
    /** Abilities the engine leaves to the players (unparsed, I-D21) of the cards [viewer] may see (I-D27), in all. */
    val manualAbilities: Int,
    /** The cards with manual abilities [viewer] may see (I-D27), by name, with how many each has. */
    val manualCards: List<Pair<String, Int>>,
    private val state: GameState?,
    private val givenView: View?,
    private val ids: CardIds?,
    /** ZON-094: the states of cards in exile the rules keep ("Plotted", "Foretold", "Warped"), by ATW card id; each is public
     * even for a card exiled face down. */
    val exileStates: Map<String, List<String>> = emptyMap(),
    /** ZON-079 (owner, 2026-11-12): the cards outside the viewer's hand a permission lets them cast or play from where they are,
     * or with an ability or special action they may use there, usable now or not, that they may see ([OffZoneCards.permitted]), by ATW card id, in their hand row's order. */
    val handRow: List<String> = emptyList(),
    /** ZON-136 (owner playtest 2026-11-19, N17): what the viewer may know of each other player's hand-row cards
     * ([OffZoneCards.playableBy]), by account; players with none left out. */
    val othersPlayable: Map<String, List<OtherPlayable>> = emptyMap(),
    /** A board restored on the page from the engine side's values ([restored]), whose view is worked out
     * on the page when an explanation first needs it. */
    private val restoredView: Boolean = false,
    /** Web client (web frame rate, 2026-11-15): a restored board's [withEffects] as the engine side worked them out with its own
     * view, so the page doesn't run the layers for each board it receives; null: worked out here when first read. */
    private val givenWithEffects: Set<String>? = null,
    /**
     * TBL-239 (owner, 2026-11-22; every small card, owner 2026-11-29): the cards outside the Battlefield the table and panels
     * draw with the battlefield's bottom row, by ATW card id, with their card types, [ComputedCard.corner] (a creature's P/T, a
     * planeswalker's loyalty, a battle's defense), frame tint and mana cost: those the viewer may see (their hand, hand row
     * [handRow], the Stack, graveyards, exile) and the cards of a choice they make now.
     */
    val offBattlefield: Map<String, ComputedCard> = emptyMap(),
) {
    /** The view worked out on the page for a restored board ([restoredView]). */
    private var workedView: View? = null

    /** The board's view: the engine side's own, or on a restored board the page's, worked out when first read. */
    private val view: View?
        get() = givenView ?: if (!restoredView || state == null) null else workedView ?: arcanum.engine.Engine.view(state).also { workedView = it }

    /** What the page receives of these values ([restored] makes them again on the page's copy of the
     * state); the explanations are worked out on the page when asked. */
    @kotlinx.serialization.Serializable
    class Wire(val cards: Map<String, ComputedCard> = emptyMap(), val unsupported: List<String> = emptyList(),
        val manualAbilities: Int = 0, val manualCards: List<Pair<String, Int>> = emptyList(),
        val exileStates: Map<String, List<String>> = emptyMap(), val handRow: List<String> = emptyList(),
        /** Whether the values were worked out from a state (false: [NONE] or [failed]). */
        val computed: Boolean = false,
        /** [withEffects] as the engine side worked them out (null: none sent, worked out on the page). */
        val withEffects: Set<String>? = null,
        val othersPlayable: Map<String, List<OtherPlayable>> = emptyMap(),
        val offBattlefield: Map<String, ComputedCard> = emptyMap())

    /** These values as the page receives them ([Wire]), with [withEffects] worked out here (where the board's view is) rather
     * than on the page (web frame rate, 2026-11-15: the page ran the layers again for each board it drew). */
    fun wire(): Wire = Wire(cards, unsupported, manualAbilities, manualCards, exileStates, handRow, state != null,
        withEffects.takeIf { state != null }, othersPlayable, offBattlefield)
    /**
     * TBL-136 effects marker (owner, 2026-11-12; 2026-11-19: only effects the board doesn't show otherwise): the Battlefield cards
     * (by ATW card id) a continuous effect other than counters applies to that can't be seen without Inspect: those Inspect lists
     * an effect for ([effects]: a copy, gained or lost abilities, a changed P/T, type, colour or controller) or a rule an effect
     * puts on them ([restrictions]: "can't block"), leaving out what the table already shows ([shownOnBoard]). Worked out once
     * per board, when first asked (one run of the layers for all of them).
     */
    val withEffects: Set<String> by lazy {
        givenWithEffects?.let { return@lazy it }
        val ids = cards.keys.toList()
        if (state == null || ids.isEmpty()) emptySet()
        else effects(ids, "", shown = false, unseenOnly = true).keys + restrictions(ids, "", shown = false, unseenOnly = true).keys
    }

    /**
     * TBL-136 (owner, 2026-11-19): whether an effect on [id] made by [madeBy], lasting [duration], changing [layers] (null: not a
     * characteristic change, a restriction), is already told on the table without Inspect: one made by a card attached to [id]
     * (an Aura or Equipment, drawn under the card), or an until-end-of-turn change of only power and toughness (TBL-112: the P/T
     * changes, with its ⌛).
     */
    private fun shownOnBoard(state: GameState, id: ObjectId, madeBy: ObjectId?, duration: Duration?, layers: List<Layer>?): Boolean {
        val host = madeBy?.let { state.obj(it) }?.takeIf { it.zone == Zone.Battlefield }?.attachedTo as? TargetRef.Object
        if (host != null && host.id == id) return true
        return layers != null && layers.isNotEmpty() && duration == Duration.EndOfTurn && layers.all { it in PT_LAYERS }
    }

    /**
     * Where [cardId]'s values come from, one line each, for Inspect (spec §7.1): its power and toughness as
     * "2/2 printed, +1/+1 Glorious Anthem, +3/+3 Giant Growth until end of turn", then the other changes ("Flying —
     * Sky Banner"). Empty when nothing is computed for the card. Names only what [viewer] may see (I-D27).
     */
    fun explain(cardId: String, viewer: String): List<String> {
        val state = state ?: return emptyList()
        val view = view ?: return emptyList()
        cards[cardId] ?: return emptyList()
        val id = objectOf(cardId) ?: return emptyList()
        val explanation = Inspect.explain(state, id) ?: return emptyList()
        fun name(source: ObjectId?): String? {
            if (source == null) return null
            val obj = state.obj(source) ?: (source as? ObjectId.Card)?.let { c ->
                state.objects.values.lastOrNull { (it.id as? ObjectId.Card)?.card == c.card } }
                ?: return Inspect.lastKnown(state, source)?.characteristics?.name?.takeIf { LastKnown.public(state, source) }
            if (obj.faceDown || obj.zone !in PUBLIC) return "a card"
            return view[obj.id]?.name ?: obj.definition?.faces?.getOrNull(obj.face)?.name
        }
        fun source(step: ExplainedEffect): String = when (val s = step.source) {
            is EffectSource.StaticAbility -> if (s.obj == id) "its own ability" else name(s.obj)
                ?: Faults.placeholder("ComputedBoard", "static ability without its source", "an ability", mapOf("object" to id.toString(), "source" to s.obj.toString()))
            is EffectSource.EffectObject -> {
                val effect = state.effects[s.effect]
                val by = name(effect?.source) ?: if (effect?.source == null) "an effect"
                    else Faults.placeholder("ComputedBoard", "effect without its source's name", "an effect",
                        mapOf("object" to id.toString(), "effect" to s.effect.toString()))
                listOfNotNull(by, effect?.let { DurationText(state, view, viewer).of(it, id) }).joinToString(" ")
            }
            is EffectSource.Counters -> "counters"
        }
        val lines = mutableListOf<String>()
        val base = explanation.base
        val ptSteps = explanation.steps.filter { it.layer in PT_LAYERS }
        val final = explanation.characteristics
        if (final.power != null && final.toughness != null) {
            val parts = mutableListOf("${pt(base.power, base.toughness)} ${if (state.obj(id)?.faceDown == true) "face down" else "printed"}")
            for (step in ptSteps) parts += when (step.layer) {
                Layer.PowerToughnessDefining -> "${pt(step.after.power, step.after.toughness)} ${source(step)}"
                Layer.PowerToughnessSet -> "set to ${pt(step.after.power, step.after.toughness)} ${source(step)}"
                Layer.PowerToughnessSwitch -> "switched ${source(step)}"
                else -> "${signed((step.after.power ?: 0) - (step.before.power ?: 0))}/" +
                    "${signed((step.after.toughness ?: 0) - (step.before.toughness ?: 0))} ${source(step)}"
            }
            lines += "${final.power}/${final.toughness}: " + parts.joinToString(", ")
        }
        for (step in explanation.steps.filter { it.layer !in PT_LAYERS }) {
            val change = when (step.layer) {
                Layer.Type -> typeLine(step.after)
                Layer.Color -> colors(step.after)
                Layer.Ability -> {
                    val (gained, lost) = keywordChange(step.before, step.after)
                    (gained + lost.map { "no $it" }).ifEmpty {
                        listOf(if (step.after.abilities.size > step.before.abilities.size) "an ability" else "loses abilities")
                    }.joinToString(", ")
                }
                Layer.Control -> "controlled by ${step.controllerAfter?.value?.let { if (it == viewer) "you" else "the opponent" } ?: "nobody"}"
                else -> continue
            }
            lines += "$change — ${source(step)}"
        }
        return lines
    }

    /**
     * TBL-104 (owner, 2026-11-06): what continuous effects changed on each of [cardIds] (Battlefield cards the board
     * computes), one [EffectChange] per effect in the order applied: first what it copies ("Copy of Ember Cub", layer 1),
     * then the others ("+3/+3, trample until end of turn", "Flying", "Becomes blue", "Has the activated abilities of Ember
     * Cub", owner 2026-11-12: every effect, from the engine's [arcanum.engine.view.Explanation]), each with its source's name
     * as [viewer] may see it; counters and a card's own characteristic-defining ability aren't changes here. [names] names
     * the players by account. Cards with no changes are left out; one run of the layers for all of them. [shown]: the texts
     * are for a player (a stand-in in them is reported, LOB-090), not only which cards have changes.
     */
    fun effects(cardIds: List<String>, viewer: String, names: Map<String, String> = emptyMap(), shown: Boolean = true,
        unseenOnly: Boolean = false): Map<String, List<EffectChange>> {
        val state = state ?: return emptyMap()
        val view = view ?: return emptyMap()
        val objects = cardIds.filter { it in cards }.mapNotNull { card -> objectOf(card)?.let { card to it } }
        if (objects.isEmpty()) return emptyMap()
        val explanations = Inspect.explain(state, objects.map { it.second })
        val durations = DurationText(state, view, viewer, names, shown)
        // TBL-254: an effect that colors every card reads in words of its own
        val colored = if (shown) objects.associate { (card, id) -> card to explanations[id]?.let { colorsWithAll(state, view, id, it) }.orEmpty() } else emptyMap()
        return objects.mapNotNull { (card, id) ->
            val explanation = explanations[id] ?: return@mapNotNull null
            val copies = explanation.copies.filter { !unseenOnly || !shownOnBoard(state, id, it.madeBy, it.duration, null) }.map { copy ->
                val made = (copy.source as? EffectSource.EffectObject)?.let { state.effects[it.effect] }
                val lasts = copy.duration?.let { durations.of(it, made, id) }
                val what = copy.name ?: copy.original?.let { visibleName(state, view, it) }
                    ?: Faults.placeholder("ComputedBoard", "copy effect without what it copies", "a card", mapOf("object" to id.toString()))
                val from = (copy.source as? EffectSource.StaticAbility)?.takeIf { it.obj == id }?.let { "Its own ability" }
                    ?: visibleName(state, view, copy.madeBy)
                EffectChange("Copy of $what" + (lasts?.let { " $it" } ?: ""), from)
            }
            val changes = copies + explanation.effects.mapNotNull { effect ->
                val source = effect.source
                if (source is EffectSource.Counters) return@mapNotNull null
                if (source is EffectSource.StaticAbility && source.characteristicDefining && source.obj == id) return@mapNotNull null
                if (unseenOnly && shownOnBoard(state, id, effect.madeBy, effect.duration, effect.steps.map { it.layer })) return@mapNotNull null
                // TBL-254 (owner, 2026-12-27): the sparkle of an effect that colors every card is on its own permanent only
                if (unseenOnly && effect.madeBy != id && view[id]?.coloredWithAll?.by?.contains(effect.madeBy) == true &&
                    effect.steps.all { it.layer == Layer.Color }) return@mapNotNull null
                colored[card]?.let { if (effect in it) return@mapNotNull it.getValue(effect) }
                val parts = effect.steps.flatMap { step -> stepParts(state, view, step, viewer, names, shown) }.distinct()
                if (parts.isEmpty()) return@mapNotNull null
                val made = (source as? EffectSource.EffectObject)?.let { state.effects[it.effect] }
                val lasts = effect.duration?.let { durations.of(it, made, id) }
                val text = (parts.joinToString(", ") + (lasts?.let { " $it" } ?: ""))
                    .replaceFirstChar { it.uppercase() }
                val from = when {
                    source is EffectSource.StaticAbility && source.obj == id -> "Its own ability"
                    else -> visibleName(state, view, effect.madeBy)
                }
                EffectChange(text, from)
            }
            changes.takeIf { it.isNotEmpty() }?.let { card to it }
        }.toMap()
    }

    /**
     * TBL-254 (owner, 2026-12-25): the lines of an effect that colors every card ([arcanum.engine.view.ColoredWithAll]: "All cards that
     * aren't on the battlefield, spells, and permanents are the chosen color in addition to their other colors") on the object [id]
     * explained by [explanation]: the colors it had and the one added, with what adds it ("White, also blue: Straw Tinter"); null for one that
     * adds nothing (the object is that color already).
     */
    private fun colorsWithAll(state: GameState, view: View, id: ObjectId, explanation: arcanum.engine.view.Explanation): Map<arcanum.engine.view.AppliedEffect, EffectChange?> {
        val by = view[id]?.coloredWithAll?.by ?: return emptyMap()
        return explanation.effects.filter { it.madeBy in by && it.steps.all { step -> step.layer == Layer.Color } }.associateWith { effect ->
            val before = effect.steps.first().before
            val after = effect.steps.last().after
            val more = after.colors - before.colors.toSet()
            if (more.isEmpty()) return@associateWith null
            val added = colors(after.copy(colors = more))
            val text = (if (before.colors.isEmpty()) "Also " else "${colors(before)}, also ") + added
            val source = visibleName(state, view, effect.madeBy)
            EffectChange(text.replaceFirstChar { it.uppercase() } + source?.let { ": $it" }.orEmpty(), source)
        }
    }

    /**
     * TBL-254: what an effect that colors every card adds to each of [cardIds] that isn't on the Battlefield (a hand, a graveyard, exile, a
     * library, a spell or a copy of one on the Stack), one line each as [effects] lists it for a permanent; empty, with nothing
     * worked out, when no such effect applies. The caller passes only cards [viewer] may see.
     */
    fun addedColors(cardIds: List<String>): Map<String, List<EffectChange>> {
        val state = state ?: return emptyMap()
        if (cardIds.isEmpty()) return emptyMap()
        val view = view ?: return emptyMap()
        val ids = ids ?: return emptyMap()
        val objects = cardIds.mapNotNull { card ->
            val engine = ids.engine(card)
            (state.objects.values.firstOrNull { (it.id as? ObjectId.Card)?.card == engine && it.zone != Zone.Battlefield }?.id ?: spellCopyOf(card))
                ?.takeIf { view[it]?.coloredWithAll != null }?.let { card to it }
        }
        if (objects.isEmpty()) return emptyMap()
        val explanations = Inspect.explain(state, objects.map { it.second })
        return objects.mapNotNull { (card, id) ->
            explanations[id]?.let { colorsWithAll(state, view, id, it).values.filterNotNull() }?.takeIf { it.isNotEmpty() }?.let { card to it }
        }.toMap()
    }

    /**
     * TBL-133: [cardIds]' states as Inspect lists them ([CardStates.lines]), in [viewer]'s words; [names] names the players
     * by account. Only what the state holds; nothing is worked out.
     */
    fun states(cardIds: List<String>, viewer: String, names: Map<String, String> = emptyMap()): Map<String, List<EffectChange>> {
        val state = state ?: return emptyMap()
        return cardIds.filter { it in cards }.mapNotNull { card ->
            val o = objectOf(card)?.let { state.obj(it) } ?: return@mapNotNull null
            CardStates.lines(state, o, view?.get(o.id)?.statuses ?: o.statuses, viewer, names,
                objectName = { id -> view?.let { visibleName(state, it, id) } ?: state.obj(id)?.let { it.definition.faces.getOrNull(it.face)?.name } })
                .takeIf { it.isNotEmpty() }?.let { card to it }
        }.toMap()
    }

    /** TBL-133, for problem reports only (hidden information may be logged): [cardIds]' secret choices with their values and who
     * knows them ("type=Goblin known by [alice]"), whoever the viewer is. */
    fun secrets(cardIds: List<String>): Map<String, String> {
        val state = state ?: return emptyMap()
        return cardIds.filter { it in cards }.mapNotNull { card ->
            val o = objectOf(card)?.let { state.obj(it) } ?: return@mapNotNull null
            o.linked.values.keys.filter { !SecretChoices.isMarker(it) && arcanum.engine.state.Secrets.isSecret(o, it) }
                .joinToString { key -> "$key=${o.linked[key]} known by ${arcanum.engine.state.Secrets.knownBy(o, key)?.map { it.value }}" }
                .takeIf { it.isNotEmpty() }?.let { card to it }
        }.toMap()
    }

    /**
     * TBL-241, TBL-242 (owner, 2026-11-29): the cards the rules link to each of [cardIds], wherever it is, as Inspect shows them
     * (the engine's [arcanum.engine.view.ObjectView.links]), one [CardLink] per section, the linked cards by ATW card id. On the
     * card that holds them: "Exiled with it" (cards exiled until it leaves the battlefield, CR 610.3, and every card in exile its
     * linked abilities remember, CR 607.2a: "exiled with", imprint, hideaway), "Crafted from" (the cards used to craft it, CR
     * 702.167c), "Haunted by" (CR 702.55b), "Paired with" (CR 702.95b). On a linked card, what holds it, named as [viewer] may see
     * it: "Exiled by Banisher Cub until it leaves the battlefield", "Exiled with Ember Lens", "Used to craft Ember Lens",
     * "Haunting Ember Cub". A chosen object stays a chosen value ([states]); what phases
     * out until a permanent leaves isn't shown.
     */
    fun links(cardIds: List<String>, viewer: String): Map<String, List<CardLink>> {
        val state = state ?: return emptyMap()
        val view = view ?: return emptyMap()
        val ids = ids ?: return emptyMap()
        fun atw(id: ObjectId): String? = (id as? ObjectId.Card)?.let { ids.atw(it.card) }
        fun name(id: ObjectId): String = visibleName(state, view, id) ?: "a card"
        fun shown(key: String) = !key.startsWith("chosen") && !SecretChoices.isMarker(key)
        fun inExile(id: ObjectId) = state.obj(id)?.zone == Zone.Exile
        return cardIds.distinct().mapNotNull { card ->
            val engine = ids.engine(card)
            val id = state.objects.keys.firstOrNull { (it as? ObjectId.Card)?.card == engine } ?: return@mapNotNull null
            val links = view[id]?.links.orEmpty()
            fun of(kind: (arcanum.engine.view.LinkKind) -> Boolean) = links.filter { kind(it.kind) }.flatMap { it.objects }.distinct()
            // TBL-241, TBL-242 (owner, 2026-12-01): the cards used to craft it are its own section, "Crafted from" (CR 702.167c)
            val craft = arcanum.api.Keyword.Craft.Kind.id
            val craftedFrom = of { it is arcanum.engine.view.LinkKind.Remembers && it.key == craft }.filter(::inExile)
            val exiledWith = of { it is arcanum.engine.view.LinkKind.Holds && !it.phasedOut ||
                it is arcanum.engine.view.LinkKind.Remembers && shown(it.key) && it.key != craft }.filter(::inExile) - craftedFrom.toSet()
            val heldBy = of { it is arcanum.engine.view.LinkKind.HeldBy && !it.phasedOut }
            val craftedInto = if (!inExile(id)) emptyList() else of { it is arcanum.engine.view.LinkKind.RememberedBy && it.key == craft }
            val keptBy = if (!inExile(id)) emptyList() else of { it is arcanum.engine.view.LinkKind.RememberedBy && shown(it.key) && it.key != craft } -
                heldBy.toSet() - craftedInto.toSet()
            val sections = buildList {
                add(CardLink("Exiled with it", exiledWith.mapNotNull(::atw)))
                add(CardLink("Crafted from", craftedFrom.mapNotNull(::atw)))
                add(CardLink("Haunted by", of { it == arcanum.engine.view.LinkKind.HauntedBy }.mapNotNull(::atw)))
                add(CardLink("Paired with", of { it == arcanum.engine.view.LinkKind.PairedWith }.mapNotNull(::atw)))
                heldBy.forEach { add(CardLink("Exiled by ${name(it)} until it leaves the battlefield", listOfNotNull(atw(it)))) }
                keptBy.forEach { add(CardLink("Exiled with ${name(it)}", listOfNotNull(atw(it)))) }
                craftedInto.forEach { add(CardLink("Used to craft ${name(it)}", listOfNotNull(atw(it)))) }
                of { it == arcanum.engine.view.LinkKind.Haunts }.forEach { add(CardLink("Haunting ${name(it)}", listOfNotNull(atw(it)))) }
            }.filter { it.cardIds.isNotEmpty() }
            sections.takeIf { it.isNotEmpty() }?.let { card to it }
        }.toMap()
    }

    /**
     * TBL-134: what continuous effects tell each of [cardIds] (on the Battlefield, or a spell or a copy of one on the Stack) it can't
     * or must do, from the board's own view ([Inspect.restrictions]): "Can't block until end of turn", with its source as [viewer] may see
     * it. A Ring-bearer's rule from the Ring is its own line ([states]). [shown] as for [effects].
     */
    fun restrictions(cardIds: List<String>, viewer: String, names: Map<String, String> = emptyMap(), shown: Boolean = true,
        unseenOnly: Boolean = false): Map<String, List<EffectChange>> {
        val state = state ?: return emptyMap()
        val view = view ?: return emptyMap()
        val durations = DurationText(state, view, viewer, names, shown)
        return cardIds.mapNotNull { card ->
            val id = ids?.engine(card)?.let { engine -> state.objects.keys.firstOrNull {
                (it as? ObjectId.Card)?.card == engine && state.objects[it]?.zone.let { z -> z == Zone.Battlefield || z == Zone.Stack } } }
                ?: spellCopyOf(card) ?: return@mapNotNull null
            val changes = Inspect.restrictions(state, view, id).mapNotNull { restriction ->
                val from = restriction.madeBy?.let { state.obj(it) }
                if (from?.zone == Zone.Command && from.definition?.faces?.firstOrNull()?.name == CardStates.RING) return@mapNotNull null
                if (unseenOnly && shownOnBoard(state, id, restriction.madeBy, restriction.duration, null)) return@mapNotNull null
                val made = restriction.effect?.let { state.effects[it] }
                val lasts = restriction.duration?.let { durations.of(it, made, id) }
                // Owner, 2026-12-01: the card's player words stay as printed, the players they resolve to in brackets by name, the
                // same for every viewer ("Attacks a player other than you (Alice) if able")
                val text = restriction.named { p -> if (shown) PlayerNames.of(names, p.value, "a player", "ComputedBoard") else names[p.value] ?: "a player" }
                EffectChange(text + (lasts?.let { " $it" } ?: ""), visibleName(state, view, restriction.madeBy))
            }
            changes.takeIf { it.isNotEmpty() }?.let { card to it }
        }.toMap()
    }

    /** What one layer step changed, in a few words each ("+3/+3", "trample", "loses flying", "becomes blue", "has the
     * activated abilities of Ember Cub", "gains \"{T}: Add {G}.\""). */
    private fun stepParts(state: GameState, view: View, step: ExplainedEffect, viewer: String, names: Map<String, String>,
        shown: Boolean): List<String> = when (step.layer) {
        Layer.PowerToughnessDefining, Layer.PowerToughnessSet -> listOf("base ${pt(step.after.power, step.after.toughness)}")
        Layer.PowerToughnessModify -> listOf("${signed((step.after.power ?: 0) - (step.before.power ?: 0))}/" +
            signed((step.after.toughness ?: 0) - (step.before.toughness ?: 0)))
        Layer.PowerToughnessSwitch -> listOf("power and toughness switched")
        Layer.Type -> listOf("becomes ${typeLine(step.after)}")
        Layer.Color -> listOf("becomes ${colors(step.after)}")
        Layer.Ability -> {
            val (gained, lost) = keywordChange(step.before, step.after)
            // Abilities other than keywords (a keyword's own expansion goes with its keyword), each by its words; what one
            // has "all the abilities of" by that object's name
            fun others(of: Characteristics) = of.abilities.filter { it.ability !is Keyword && it.origin !is AbilityOrigin.Expansion }
            val had = step.before.abilities.map { it.origin }.toSet()
            val has = step.after.abilities.map { it.origin }.toSet()
            val new = others(step.after).filter { it.origin !in had }
            val gone = others(step.before).filter { it.origin !in has }
            val (borrowed, granted) = new.partition { it.origin is AbilityOrigin.Borrowed }
            val lender = borrowed.groupBy { (it.origin as AbilityOrigin.Borrowed).from }.map { (from, abilities) ->
                val what = if (abilities.all { it.ability is Ability.Activated }) "the activated abilities" else "the abilities"
                "has $what of " + (visibleName(state, view, from)
                    ?: Faults.placeholder("ComputedBoard", "borrowed ability without its object's name", "another permanent", mapOf("from" to from.toString())))
            }
            val words = { a: AbilityInstance -> "\"" + AbilityText.shown(a.ability, "ComputedBoard").removeSuffix(".") + ".\"" }
            val lostAll = step.after.abilities.isEmpty() && step.before.abilities.isNotEmpty()
            (gained.map { it.lowercase() } + lender + granted.map { "gains " + words(it) } +
                if (lostAll) listOf("loses all abilities") else lost.map { "loses ${it.lowercase()}" } + gone.map { "loses " + words(it) })
        }
        Layer.Control -> listOf("controlled by " + (step.controllerAfter?.value?.let { when {
            it == viewer -> "you"
            shown -> PlayerNames.of(names, it, "the opponent", "ComputedBoard")
            else -> names[it] ?: "the opponent"
        } } ?: "nobody"))
        Layer.Text -> listOf("text changed")
        else -> emptyList()
    }

    /** The name of [source] (an object or its card's latest object) as [viewer] may see it: "a card" when hidden. */
    private fun visibleName(state: GameState, view: View, source: ObjectId?): String? {
        if (source == null) return null
        val obj = state.obj(source) ?: (source as? ObjectId.Card)?.let { c ->
            state.objects.values.lastOrNull { (it.id as? ObjectId.Card)?.card == c.card } } ?: return null
        if (obj.faceDown || obj.zone !in PUBLIC) return "a card"
        return view[obj.id]?.name ?: obj.definition?.faces?.getOrNull(obj.face)?.name
    }

    private fun objectOf(cardId: String): ObjectId? {
        val state = state ?: return null
        val engine = ids?.engine(cardId) ?: return null
        return state.objects.keys.firstOrNull { (it as? ObjectId.Card)?.card == engine && state.objects[it]?.zone == Zone.Battlefield }
    }

    /** The copy of a spell on the Stack (CR 707.10: a spell without a card) the board shows as the card [cardId]; null for any other card. */
    private fun spellCopyOf(cardId: String): ObjectId? = state?.stackItems?.values
        ?.firstOrNull { it.kind is arcanum.engine.state.StackItemKind.SpellCopy && EngineProjection.ownCardId(it.id) == cardId }?.id

    companion object {
        private val PUBLIC = setOf(Zone.Battlefield, Zone.Graveyard, Zone.Exile, Zone.Stack, Zone.Command)
        private val PT_LAYERS = setOf<Layer>(Layer.PowerToughnessDefining, Layer.PowerToughnessSet, Layer.PowerToughnessModify,
            Layer.PowerToughnessSwitch)

        /** [wire]'s values made again on the page, on its own copy of the board's [state] (the same
         * state the engine side worked them out from); the view is worked out on the page when an explanation needs it. */
        fun restored(wire: Wire, state: GameState): ComputedBoard = if (!wire.computed)
            ComputedBoard(wire.cards, wire.unsupported, wire.manualAbilities, wire.manualCards, null, null, null, wire.exileStates, wire.handRow,
                wire.othersPlayable, offBattlefield = wire.offBattlefield)
            else ComputedBoard(wire.cards, wire.unsupported, wire.manualAbilities, wire.manualCards, state, null, CardIds(), wire.exileStates,
                wire.handRow, wire.othersPlayable, restoredView = true, givenWithEffects = wire.withEffects, offBattlefield = wire.offBattlefield)

        /** Nothing computed (Automatum off, or the board not built yet). */
        val NONE = ComputedBoard(emptyMap(), emptyList(), 0, emptyList(), null, null, null)

        /** Nothing computed because [reason] (the device couldn't work the board out): every card stays manual. */
        fun failed(reason: String) = ComputedBoard(emptyMap(), listOf(reason), 0, emptyList(), null, null, null)

        /**
         * [of] for a game on engine state (I-D56): [board] is the board shown of [state]
         * ([EngineProjection]) with its card data [submitted], [state] the game's own state (full information; kept for
         * [explain], so never changed afterwards) and [view] its view, which the caller already has (the engine thread's
         * one view of the state), so nothing is copied or worked out again.
         */
        fun of(board: BoardState, submitted: List<SubmittedDefinition>, definitions: Map<String, CardDefinition>, viewer: String,
            state: GameState, view: View): ComputedBoard {
            val (manualAbilities, manualCards) = manual(board, submitted, definitions, viewer)
            return computed(board, manualAbilities, manualCards, state, view, viewer)
        }

        private fun computed(board: BoardState, manualAbilities: Int, manualCards: List<Pair<String, Int>>, state: GameState,
            view: View, viewer: String): ComputedBoard {
            val ids = CardIds()
            val battlefield = board.containers.filter { it.zone == PlayZone.BATTLEFIELD }.flatMap { it.cards }.toSet()
            val cards = LinkedHashMap<String, ComputedCard>()
            // TBL-234: the subtypes the viewer's visible cards refer to, once for the board
            val relevant = RelevantSubtypes.of(state, view, viewer)
            for (card in board.cards) {
                if (card.id !in battlefield) continue
                val id = ObjectId.Card(ids.engine(card.id), card.zoneChanges)
                val o = view[id] ?: continue
                val chars = o.characteristics ?: continue
                val base = o.base ?: chars
                val (gained, lost) = keywordChange(base, chars)
                val chosenForAll = chosenForAll(o)
                val eot = state.effects.values.any { e ->
                    e.duration == Duration.EndOfTurn && e.locked?.contains(id) == true && e.mechanics.any { it.layer in PT_LAYERS }
                }
                cards[card.id] = ComputedCard(
                    cardId = card.id, power = chars.power, toughness = chars.toughness,
                    basePower = base.power, baseToughness = base.toughness, untilEndOfTurn = eot,
                    gained = gained, lost = lost,
                    typeLine = typeLine(chars).takeIf { it != typeLine(base) },
                    // TBL-254 (owner, 2026-12-27): what an effect that colors every card adds is on no permanent's chip but its own, as the color chosen
                    colors = ownColors(o, chars).takeIf { it != base.colors }?.let { colors(chars.copy(colors = it)) },
                    counters = shownCounters(card.typedCounters),
                    primary = primaryCounter(chars, shownCounters(card.typedCounters)),
                    keywords = chars.keywords.map(Keyword::text),
                    states = o.obj?.let { CardStates.words(it, o.statuses, CardStates.voted(state, it.id)) }.orEmpty() + listOfNotNull(chosenForAll),
                    crew = if (chars.power != null) null else chars.keywords.filterIsInstance<Keyword.Crew>().firstOrNull()?.amount,
                    cardTypes = chars.types.map(CardType::toString),
                    // its own subtypes in type-line order, then those it has as every creature type (a changeling), by name
                    tags = if (relevant.isEmpty()) emptyList()
                        else (chars.subtypes.filter { it in relevant } + relevant.filter { it !in chars.subtypes && chars.hasSubtype(it) }
                            .sortedBy { it.name }).map { it.name },
                    // TBL-245: an effect that changes its colours changes its frame's tint
                    frame = CardFrames.tint(chars.copy(colors = ownColors(o, chars))),
                    manaCost = CardFrames.manaCost(chars),
                    // CMB-103 (owner, 2026-12-14): a ward's badge carries its cost when that is mana ("Ward {2}")
                    wards = chars.keywords.filterIsInstance<Keyword.Ward>().map { AtwTokens.text(it) ?: it.text }.distinct(),
                )
            }
            val exile = board.containers.filter { it.zone == PlayZone.EXILE }.flatMap { it.cards }.toSet()
            val exileStates = board.cards.filter { it.id in exile }.mapNotNull { card ->
                val o = state.obj(ObjectId.Card(ids.engine(card.id), card.zoneChanges)) ?: return@mapNotNull null
                if (o.marks.isEmpty()) null else CardStates.words(o, view[o.id]?.statuses ?: o.statuses).takeIf { it.isNotEmpty() }?.let { card.id to it }
            }.toMap()
            // ZON-079: the cards from other zones the viewer's hand row shows, worked out with the board
            val handRow = OffZoneCards.permitted(state, view, viewer)
            return ComputedBoard(cards, emptyList(), manualAbilities, manualCards, state, view, ids, exileStates,
                handRow = handRow,
                othersPlayable = board.players.filter { it.accountId != viewer }
                    .associate { it.accountId to OffZoneCards.playableBy(state, view, it.accountId, viewer) }.filterValues { it.isNotEmpty() },
                offBattlefield = offBattlefield(board, state, view, viewer, ids, handRow))
        }

        /** TBL-254: [chars]' colours without what an effect that colors every card adds ([arcanum.engine.view.ColoredWithAll]). */
        private fun ownColors(o: arcanum.engine.view.ObjectView, chars: Characteristics): List<arcanum.api.Color> = o.coloredWithAll?.otherwise ?: chars.colors

        /** TBL-254 (owner, 2026-12-25): the chip of a permanent whose chosen color every card is now: the color alone ("Blue"), as "Chosen:"
         * would leave no room for it on a small card (Inspect lists the choice, TBL-192); null for any other permanent, and once its effect is gone. */
        private fun chosenForAll(o: arcanum.engine.view.ObjectView): String? {
            if (o.coloredWithAll?.by?.contains(o.id) != true) return null
            val colors = o.obj?.linked?.values?.values?.filterIsInstance<arcanum.engine.state.NamedValue.Colors>()?.firstOrNull() ?: return null
            return CardStates.chosenValue("chosen", colors, { null })?.replaceFirstChar { it.uppercase() }
        }

        /**
         * TBL-239 (owner, 2026-11-22; every small card, owner 2026-11-29): [offBattlefield]'s values: every card outside the
         * battlefield the viewer may see (their hand and hand row, [handRow], the Stack, graveyards, exile, revealed cards) and the
         * cards of a choice the viewer makes now (a search's library cards), with their card types and P/T, or a planeswalker's
         * loyalty or a battle's defense (the printed number, as no counters are on it there), their frame's tint (TBL-245) and
         * mana cost (TBL-246).
         */
        private fun offBattlefield(board: BoardState, state: GameState, view: View, viewer: String, ids: CardIds,
            handRow: List<String>): Map<String, ComputedCard> {
            // a spell's card stays in the zone it was cast from (STK-001): the Stack's cards are those the engine has there
            val battlefield = board.containers.filter { it.zone == PlayZone.BATTLEFIELD }.flatMap { it.cards }.toSet()
            val rowCards = handRow.toSet()
            val choosing = choiceCards(state, viewer)
            val shown = LinkedHashMap<String, ComputedCard>()
            for (card in board.cards) {
                if (card.id in battlefield) continue
                val id = ObjectId.Card(ids.engine(card.id), card.zoneChanges)
                val o = view[id] ?: continue
                if (card.id !in rowCards && id !in choosing && !CardVisibility.isVisibleFaceUp(board, card, viewer)) continue
                val chars = o.characteristics ?: continue
                val base = o.base ?: chars
                val pt = chars.power != null && chars.toughness != null
                fun counted(kind: CounterKind, count: Int?) = count?.let { ShownCounter(kind, counterName(EngineCodec.counterName(kind)), it) }
                shown[card.id] = ComputedCard(cardId = card.id,
                    power = chars.power.takeIf { pt }, toughness = chars.toughness.takeIf { pt },
                    basePower = base.power.takeIf { pt }, baseToughness = base.toughness.takeIf { pt },
                    primary = if (pt) null else when {
                        chars.isType(CardType.Planeswalker) -> counted(CounterKind.Loyalty, chars.loyalty)
                        chars.isType(CardType.Battle) -> counted(CounterKind.Defense, chars.defense)
                        else -> null
                    },
                    cardTypes = chars.types.map(CardType::toString),
                    frame = CardFrames.tint(chars.copy(colors = ownColors(o, chars))), manaCost = CardFrames.manaCost(chars))
            }
            return shown
        }

        /** TBL-239: the cards of the choice [viewer] makes now (D60: the chooser sees them, a search's library cards too): the
         * options and the cards beside them of a choice of cards, the face-up piles of a pile choice. */
        private fun choiceCards(state: GameState, viewer: String): Set<ObjectId> {
            val decision = state.pending?.decision?.takeIf { it.player == PlayerId(viewer) } ?: return emptySet()
            return when (decision) {
                is arcanum.engine.decision.Decision.ChooseObjects -> (decision.options + decision.others).toSet()
                is arcanum.engine.decision.Decision.ChooseOption -> decision.piles?.let { piles ->
                    (piles.first + if (piles.secondFaceDown) emptyList() else piles.second).toSet() }.orEmpty()
                else -> emptySet()
            }
        }

        private fun manual(board: BoardState, submitted: List<SubmittedDefinition>, definitions: Map<String, CardDefinition>,
            viewer: String): Pair<Int, List<Pair<String, Int>>> {
            val byDigest = submitted.associateBy { it.digest }
            var total = 0
            val seen = mutableSetOf<String>()
            val shown = LinkedHashMap<String, Int>()
            for (card in board.cards) {
                // I-D27: only cards the viewer may see count, so the number tells nothing of hidden ones
                if (!CardVisibility.isVisibleFaceUp(board, card, viewer)) continue
                val definition = definitions[card.definition] ?: byDigest[card.definition]?.definition?.let(PrintedCards::definition) ?: continue
                val count = definition.faces.sumOf { face -> face.abilities.count { it is Ability.Unparsed } }
                if (count == 0) continue
                if (seen.add(card.definition)) total += count
                shown[definition.faces.firstOrNull()?.name ?: Faults.placeholder("ComputedBoard", "card definition without a face", "A card",
                    mapOf("card" to card.id))] = count
            }
            return total to shown.entries.map { it.key to it.value }.sortedBy { it.first }
        }

        private fun keywordChange(before: Characteristics, after: Characteristics): Pair<List<String>, List<String>> {
            val had = before.keywords.map(Keyword::text).toSet()
            val has = after.keywords.map(Keyword::text).toSet()
            return (has - had).toList() to (had - has).toList()
        }

        private fun typeLine(c: Characteristics): String {
            val front = (c.supertypes.map { it.toString() } + c.types.map(CardType::toString)).joinToString(" ")
            val subtypes = if (c.allCreatureTypes) "every creature type" else c.subtypes.joinToString(" ") { it.name }
            return if (subtypes.isEmpty()) front else "$front — $subtypes"
        }

        private fun colors(c: Characteristics): String =
            c.colors.joinToString(" and ") { COLOR_NAMES.getValue(it.symbol) }.ifEmpty { "colorless" }

        private val COLOR_NAMES = mapOf('W' to "white", 'U' to "blue", 'B' to "black", 'R' to "red", 'G' to "green")

        private fun pt(power: Int?, toughness: Int?) = "${power ?: 0}/${toughness ?: 0}"
        private fun signed(n: Int) = if (n < 0) "−${-n}" else "+$n"

        /** A typed counter kind as players read it: "+1/+1", "Flying counter", "charge". */
        fun counterName(kind: String): String = runCatching { EngineCodec.counterKind(kind) }.getOrNull()?.let { counterName(it) } ?: kind

        /** [kind] as players read it, for an engine question about counters of that kind (STK-061). */
        fun counterName(kind: CounterKind): String = when (kind) {
            is CounterKind.Keyword -> "${kind.keyword.text} counter"
            is CounterKind.Named -> kind.name
            else -> EngineCodec.counterName(kind)
        }

        /** A card's counters, each kind once, as the table shows them: bubbles on the battlefield and in exile (owner,
         * 2026-11-11; ZON-091), lines in Inspect (TBL-104). */
        fun shownCounters(counters: List<org.asyncttwiz.protocol.TypedCounter>): List<ShownCounter> = counters.filter { it.count != 0 }
            .map { ShownCounter(runCatching { EngineCodec.counterKind(it.kind) }.getOrNull(), counterName(it.kind), it.count) }

        /** TBL-021 (owner, 2026-11-11): the counter a permanent without P/T shows in its corner, the one its rules make primary:
         * a planeswalker's loyalty (CR 306.5c), a battle's defense (CR 310.4c), a Saga's lore (CR 715.2b); with its count, 0
         * when it has none. Null for a permanent with P/T (its corner is the P/T, the counter a bubble) or none of these. */
        fun primaryCounter(chars: Characteristics, counters: List<ShownCounter>): ShownCounter? {
            if (chars.power != null && chars.toughness != null) return null
            val kind = when {
                chars.isType(CardType.Planeswalker) -> CounterKind.Loyalty
                chars.isType(CardType.Battle) -> CounterKind.Defense
                chars.subtypes.any { it.name == "Saga" } -> CounterKind.Lore
                else -> return null
            }
            return counters.firstOrNull { it.kind == kind } ?: ShownCounter(kind, counterName(EngineCodec.counterName(kind)), 0)
        }
    }
}
