package org.asyncttwiz.automatum

import arcanum.api.Door
import arcanum.api.ObjectMark
import arcanum.api.RulesGlossary
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectStatus
import arcanum.engine.state.PlayerStatus
import arcanum.engine.state.playerStatus

/**
 * TBL-133: the states the rules keep on a card that its picture doesn't show, in the same words everywhere: [words] for its
 * chip (TBL-113), [lines] for Inspect (TBL-104). A face-down permanent's manifested or cloaked mark isn't among them: the
 * table shows it as face down, nothing more.
 */
internal object CardStates {
    /** The Ring emblem's name, as the engine gives it: its "can't be blocked" is the Ring-bearer's line ([lines]). */
    const val RING = "The Ring"

    /** What [statuses] (an object's, as its view has them: [arcanum.engine.view.ObjectView.statuses]) show of it: who goaded it, a
     * battle's protector, a Class's level. */
    private class Shown(statuses: List<ObjectStatus>) {
        var goadedBy: List<arcanum.engine.state.PlayerId> = emptyList()
        var protector: arcanum.engine.state.PlayerId? = null
        var level: Int? = null
        var echo = false

        init {
            for (status in statuses) when (status) {
                is ObjectStatus.Goaded -> goadedBy = status.by
                is ObjectStatus.Protector -> protector = status.player
                is ObjectStatus.ClassLevel -> level = status.level
                ObjectStatus.EchoDue -> echo = true
                // Shown otherwise (a Ring-bearer by its mark, a dungeon's room by its chip) or not a state a player sees on the card
                is ObjectStatus.RingBearer, is ObjectStatus.VentureRoom, ObjectStatus.CopyOfCard, is ObjectStatus.PrepareSpellOf,
                ObjectStatus.DeathtouchDamage, is ObjectStatus.Merged, ObjectStatus.Flipped, is ObjectStatus.GainedInCopying,
                is ObjectStatus.FixedCopies, ObjectStatus.DealtCombatDamage, ObjectStatus.DealtDamage, ObjectStatus.HeldPhasedOut,
                is ObjectStatus.HeldPhasedOutWhile, ObjectStatus.PhasedOutIndirectly, is ObjectStatus.PhasedOutUnder, is ObjectStatus.PhasedOutAs,
                is ObjectStatus.MarksGained, ObjectStatus.TurnedFaceUp, is ObjectStatus.TurnedUpX, is ObjectStatus.FaceDownAs, is ObjectStatus.PairedWith, is ObjectStatus.LastTransformed,
                ObjectStatus.RevealedCompanion, ObjectStatus.ForecastRevealed, is ObjectStatus.LookedAtBy,
                // ZON-079: shown by the card's place in its player's hand row
                is ObjectStatus.Playable, is ObjectStatus.ComponentOf, is ObjectStatus.CreatedBy, is ObjectStatus.ExiledBy, is ObjectStatus.FaceDownPile,
                is ObjectStatus.FaceParts -> Unit
            }
        }
    }

    /** TBL-253 (owner, 2026-12-25): what a permanent someone voted for in the vote being taken says (CR 701.38). */
    const val VOTED = "Voted"

    /** Whether [id] has a vote in the vote being taken on [state]. */
    fun voted(state: GameState, id: arcanum.engine.state.ObjectId): Boolean = state.pending?.voting?.votes.orEmpty().any { it.choice == id }

    /** [o]'s states as the chip reads them, the most telling first; [statuses] its statuses as its view has them, [voted] as [voted] says. */
    fun words(o: GameObject, statuses: List<ObjectStatus>, voted: Boolean = false): List<String> = words(o, Shown(statuses), voted)

    private fun words(o: GameObject, shown: Shown, voted: Boolean): List<String> = buildList {
        if (voted) add(VOTED)
        if (ObjectMark.RingBearer in o.marks) add("Ring-bearer")
        if (shown.goadedBy.isNotEmpty()) add("Goaded")
        if (o.phasedOut) add("Phased out")
        for (mark in o.marks) word(mark)?.let(::add)
        if (shown.echo) add("Echo")
        doors(o)?.let(::add)
        shown.level?.takeIf { it > 1 }?.let { add("Level $it") }
    }

    private fun word(mark: ObjectMark): String? = when (mark) {
        ObjectMark.Monstrous -> "Monstrous"
        ObjectMark.Renowned -> "Renowned"
        ObjectMark.Suspected -> "Suspected"
        ObjectMark.Saddled -> "Saddled"
        ObjectMark.Solved -> "Solved"
        ObjectMark.Prepared -> "Prepared"
        ObjectMark.Harnessed -> "Harnessed"
        ObjectMark.Warped -> "Warped"
        ObjectMark.Foretold -> "Foretold"
        ObjectMark.Plotted -> "Plotted"
        is ObjectMark.Named -> mark.name.replaceFirstChar { it.uppercase() }
        // Shown otherwise: as its own word first, by [doors], or as a face-down permanent
        ObjectMark.RingBearer, is ObjectMark.Unlocked, ObjectMark.Manifested, ObjectMark.Cloaked -> null
        // Not shown: being embalmed (CR 702.128b) matters only to the copy exceptions its own card states
        ObjectMark.Embalmed -> null
    }

    /** A Room's doors (CR 709.5): nothing while both are locked. */
    private fun doors(o: GameObject): String? {
        val unlocked = o.marks.filterIsInstance<ObjectMark.Unlocked>().map { it.door }
        return when {
            unlocked.isEmpty() -> null
            unlocked.size > 1 -> "Unlocked"
            unlocked.single() == Door.Left -> "Left unlocked"
            else -> "Right unlocked"
        }
    }

    /**
     * [o]'s states as Inspect lists them, one line each, as [viewer] may see them: "Ring-bearer: legendary, can't be blocked by
     * creatures with greater power" and what the Ring's level adds; "Goaded by Bob: …"; a Room's doors, a Class's level and
     * the other marks by their word; "Protector: Bob" for a battle; what was chosen for it ("Chosen: blue", "Chosen: Ember Cub"
     * for a chosen permanent, named by [objectName] as the viewer may see it). [names] names the players by account; a face-down
     * permanent's chosen values are its controller's to see. [statuses]: its statuses as its view has them.
     */
    fun lines(state: GameState, o: GameObject, statuses: List<ObjectStatus>, viewer: String, names: Map<String, String>,
        objectName: (arcanum.engine.state.ObjectId) -> String? = { id -> state.obj(id)?.shownFace?.name }): List<EffectChange> = buildList {
        fun who(id: String) = if (id == viewer) "you" else PlayerNames.of(names, id, "the opponent", "CardStates")
        val shown = Shown(statuses)
        for (word in words(o, shown, voted(state, o.id))) when (word) {
            "Ring-bearer" -> {
                val tempted = state.player(o.controller ?: o.owner).statuses.playerStatus<PlayerStatus.RingTempted>()?.times ?: 0
                val level = tempted.coerceIn(1, RulesGlossary.ringLevels.size)
                add(EffectChange("Ring-bearer: " + RulesGlossary.ringLevels.take(level).joinToString("; "), RING))
            }
            "Goaded" -> {
                val goaders = shown.goadedBy.joinToString(" and ") { who(it.value) }
                add(EffectChange("Goaded by $goaders: attacks each combat if able, and not $goaders if it can"))
            }
            else -> add(EffectChange(word))
        }
        shown.protector?.let { add(EffectChange("Protector: ${who(it.value)}")) }
        if (!o.faceDown || o.heldBy.value == viewer) chosen(o, viewer, names, objectName).forEach { add(EffectChange(it)) }
    }

    /** What was chosen for [o] and stays with it (CR 607.2d): a colour, a creature or card type, a card name, a permanent ("As
     * this enters, choose a nonland permanent", owner 2026-11-12: Scheming Fence; the parser's "chosen" memory). TBL-133: a
     * secret choice ("secretly choose", [SecretChoices]) reads "Secret choice" to a player who doesn't know it and "Chosen:
     * Goblin (secret)" to one who does, until it is revealed. */
    private fun chosen(o: GameObject, viewer: String, names: Map<String, String>,
        objectName: (arcanum.engine.state.ObjectId) -> String?): List<String> =
        o.linked.values.filterKeys { !it.startsWith("$") && !SecretChoices.isMarker(it) }.mapNotNull { (key, value) ->
            fun line(text: String) = (if (value is NamedValue.Name) "Named: " else "Chosen: ") + text
            // TBL-192 (owner, 2026-12-15): a number noted by the card ("Note your life total") isn't a choice
            if (value is NamedValue.Number && key in noted(o.definition)) return@mapNotNull null
            when {
                !arcanum.engine.state.Secrets.isSecret(o, key) -> chosenValue(key, value, objectName) { p ->
                    if (p.value == viewer) "you" else PlayerNames.of(names, p.value, "the opponent", "CardStates") }?.let(::line)
                !SecretChoices.knows(o, key, viewer) -> SecretChoices.HIDDEN
                else -> SecretChoices.valueText(key, value, names, objectName)?.let { line(it) + " (secret)" }
            }
        }

    /** The keys [definition] notes values under itself ("Note your life total", [arcanum.api.Effect.Note]): memories, not choices. */
    private fun noted(definition: arcanum.api.CardDefinition): Set<String> {
        val found = HashSet<String>()
        fun visit(e: kotlinx.serialization.json.JsonElement) {
            when (e) {
                is kotlinx.serialization.json.JsonObject -> {
                    if ((e["type"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "note")
                        (e["key"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.let(found::add)
                    e.values.forEach(::visit)
                }
                is kotlinx.serialization.json.JsonArray -> e.forEach(::visit)
                else -> {}
            }
        }
        visit(kotlinx.serialization.json.Json.encodeToJsonElement(arcanum.api.CardDefinition.serializer(), definition))
        return found
    }

    /** [value], a chosen value kept under [key], in Inspect's words ("blue", "Goblin", "Ember Cub"; TBL-192, owner 2026-12-15: "odd",
     * "3", a player by [player]: "Bob", "you"), or null for a memory that isn't a choice to show. */
    internal fun chosenValue(key: String, value: NamedValue, objectName: (arcanum.engine.state.ObjectId) -> String?,
        player: ((arcanum.engine.state.PlayerId) -> String)? = null): String? =
        when (value) {
            is NamedValue.Objects -> if (!key.startsWith("chosen")) null
                else value.ids.mapNotNull(objectName).takeIf { it.isNotEmpty() }?.joinToString(" and ")
            is NamedValue.Colors -> value.colors.joinToString(" and ") { color ->
                when (color.symbol) { 'W' -> "white"; 'U' -> "blue"; 'B' -> "black"; 'R' -> "red"; else -> "green" }
            }.takeIf { it.isNotEmpty() }
            is NamedValue.SubtypeValue -> value.subtype.name
            is NamedValue.CardTypeValue -> value.cardType.toString().lowercase()
            is NamedValue.Name -> value.name
            is NamedValue.Option -> value.option
            is NamedValue.Number -> value.value.toString()
            is NamedValue.Players -> player?.let { name -> value.ids.map(name).takeIf { it.isNotEmpty() }?.joinToString(" and ") }
            else -> null
        }
}
