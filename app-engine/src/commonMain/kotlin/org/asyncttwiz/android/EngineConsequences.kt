package org.asyncttwiz.android

import arcanum.api.CounterKind
import arcanum.api.Zone
import arcanum.engine.change.Change
import arcanum.engine.change.Meaning
import arcanum.engine.change.Move
import arcanum.engine.state.GameObject
import arcanum.engine.state.GameState
import arcanum.engine.state.NamedValue
import arcanum.engine.state.ObjectId
import arcanum.engine.state.PlayerId
import arcanum.engine.state.StackItem
import arcanum.engine.state.StackItemKind
import arcanum.engine.state.TargetRef
import org.asyncttwiz.protocol.game.GameEvent

/**
 * HIS-246–HIS-249 (owner 2026-11-22, F6): the game log's smaller, indented lines under an event's line, for what it caused,
 * one line per kind (and destination) in the order things happened: triggers put on the Stack, permanents leaving the
 * battlefield and where to, life changes with the total after, tokens created, cards drawn by a spell or ability (the other
 * player's as a count), discarded and milled, counters put on or removed with the count after. Each line in pieces, each
 * name with whose it is (an account id; null for words that stay plain, HIS-240). Never names what the viewer couldn't see
 * (HIS-062).
 */
object EngineConsequences {
    /** One indented line: its words in pieces, each with whose name it is (an account id) or nobody's. */
    data class Line(val pieces: List<Pair<String, String?>>) {
        val text: String get() = pieces.joinToString("") { it.first }
    }

    /** Which of an event's changes a set of indented lines is made from. */
    sealed interface Part {
        /** All of them (HIS-246). */
        data object All : Part
        /** Only the triggers put on the Stack: an event the log shows no line for (HIS-248). */
        data object Triggers : Part
        /** Those before its combat damage ([combatDamageStart]): its own line's, HIS-247. */
        data object BeforeCombatDamage : Part
        /** Its combat damage and what followed: the log's combat damage line's (HIS-247). */
        data object CombatDamage : Part
    }

    /**
     * HIS-246: the indented lines under [event]'s line for [viewer], named as [state] lets them see, from the [part] of its
     * changes asked for.
     */
    fun of(event: GameEvent, state: GameState?, viewer: String, names: Map<String, String>, departed: Departed,
        sight: EngineEventText.Sight? = null, part: Part = Part.All): List<Line> {
        val all = event.engine?.changes.orEmpty()
        val start = if (part == Part.BeforeCombatDamage || part == Part.CombatDamage) combatDamageStart(all) else null
        val triggersOnly = part == Part.Triggers
        val changes = effective(when {
            start == null -> all
            part == Part.BeforeCombatDamage -> all.subList(0, start)
            else -> all.subList(start, all.size)
        })
        if (changes.isEmpty()) return emptyList()
        val reader = Reader(changes, state, viewer, names, sight, departed, event.id)
        // HIS-246 (owner 2026-11-29): a cast's or an activation's line says first what paid its mana
        val paidIds = if (part == Part.All || part == Part.BeforeCombatDamage) paidSources(event, changes, reader) else emptyList()
        val paid = paidWith(event, paidIds, reader)
        // HIS-246, HIS-254 (owner 2026-11-29: "drop duplicates for sacrifice, life pay etc"): a mana source its own mana ability
        // sacrificed (a Treasure) is in the "Paid with" line: no "Treasure Token died" under it again
        val paidAndGone = paidIds.toSet()
        // HIS-246 (owner 2026-11-29): what its costs did, its line says (HIS-253: "sacrificed Ash Pup", "paid 2 life"), so no
        // indented line repeats it ("Ash Pup died", "You paid 2 life (18)")
        val costs = if (part == Part.All || part == Part.BeforeCombatDamage) acting(event)?.let { a ->
            costUses(a, castFacts(a.item, changes, state), changes) } else null
        costs?.takeIf { it.life.isNotEmpty() || it.objects.isNotEmpty() }?.let { c ->
            AppLog.debug("game", "Consequences of ${event.id}: its line says its costs, not repeated: ${c.life.size} life payment(s); " +
                c.objects.filter { it.what is Move }.joinToString { "${it.verb} ${(it.what as Move).before.id}" })
        }
        val groups = LinkedHashMap<Any, Group>()
        fun <G : Group> group(key: Any, make: () -> G): G {
            @Suppress("UNCHECKED_CAST")
            return groups.getOrPut(key, make) as G
        }
        for (change in changes) when (change) {
            is Change.StackItemAdded -> if (change.item.kind is StackItemKind.Triggered)
                group("triggered") { Group.Triggered() }.names += reader.ability(change.item)
            is Change.ZoneChange -> if (!triggersOnly) for (move in change.moves) {
                if (costs?.has(move) == true) continue
                when {
                    move.from == Zone.Battlefield && move.to != Zone.Battlefield && Meaning.Sacrificed in move.meanings &&
                        move.before.id in paidAndGone -> AppLog.debug("game", "Consequences of ${event.id}: ${move.before.id} " +
                            "sacrificed for its mana is in its Paid with line, not a line of its own")
                    move.from == Zone.Battlefield && move.to != Zone.Battlefield -> {
                        val owner = move.after.owner.takeIf { move.to == Zone.Hand || move.to == Zone.Library }
                        group(Triple("left", move.to, owner)) { Group.Left(move.to, owner) }.names += reader.leaving(move)
                    }
                    Meaning.Drew in move.meanings && change.by != null ->
                        group("drew" to move.after.owner) { Group.Drew(move.after.owner) }.cards += reader.drawn(move)
                    Meaning.Discarded in move.meanings && Meaning.Cycled !in move.meanings ->
                        group("discarded" to move.before.owner) { Group.Cards(move.before.owner, "discarded") }.names += reader.public(move)
                    Meaning.Milled in move.meanings ->
                        group("milled" to move.before.owner) { Group.Cards(move.before.owner, "milled") }.names += reader.public(move)
                }
            }
            is Change.Life -> if (!triggersOnly && change.before != change.after && costs?.has(change) != true) {
                val verb = when {
                    Meaning.LifePaid in change.meanings -> "paid"
                    change.after > change.before -> "gained"
                    else -> "lost"
                }
                val g = group(Triple("life", change.player, verb)) { Group.Life(change.player, verb) }
                g.amount += kotlin.math.abs(change.after - change.before)
                g.after = change.after
            }
            is Change.Created -> if (!triggersOnly) for (placed in change.objects) {
                val token = placed.obj
                if (!token.token || token.zone != Zone.Battlefield) continue
                val g = group("token" to token.ctl) { Group.Tokens(token.ctl) }
                val name = reader.objectName(token) ?: reader.missing("token without a name", "token", token.id)
                g.counts[name] = (g.counts[name] ?: 0) + 1
            }
            is Change.Counters -> if (!triggersOnly) {
                val before = change.before?.count ?: 0
                val after = change.after?.count ?: 0
                if (before == after) continue
                val g = group(Triple("counters", change.holder, change.kind to (after > before))) {
                    Group.Counters(change.holder, change.kind, after > before) }
                g.amount += kotlin.math.abs(after - before)
                g.after = after
            }
            else -> {}
        }
        return listOfNotNull(paid) + render(groups.values.toList(), reader)
    }

    /**
     * HIS-243 (owner 2026-11-29): what was chosen while [event]'s spell was cast or its ability activated (CR 601.2b–h,
     * 602.2b), each a part of its line after its targets, in the order the rules make them: the modes as the Stack list words
     * them (STK-050), the optional costs paid ("kicked", "with offspring"), the life paid ("paid 2 life") and the objects
     * that paid its other costs ("sacrificed Ash Pup", "discarded Ember Cub", "exiled …", "tapped …", "returned …"). Names in
     * their players' colours (HIS-240), never what [viewer] couldn't see (HIS-062: "a card"); of a spell hidden from [viewer]
     * only what its costs did in the open. Empty for any other event.
     */
    fun choices(event: GameEvent, state: GameState?, viewer: String, names: Map<String, String>, departed: Departed,
        sight: EngineEventText.Sight? = null): List<Line> {
        val acting = acting(event) ?: return emptyList()
        val changes = effective(event.engine?.changes.orEmpty())
        val reader = Reader(changes, state, viewer, names, sight, departed, event.id)
        val item = acting.item
        val facts = castFacts(item, changes, state)
        val lines = ArrayList<Line>()
        val shown = acting.spell == null || EngineEventText.visibleName(acting.spell, state, viewer, sight) != null
        if (item != null && shown) {
            // STK-050, STK-220: each chosen mode as the Stack list says it, the other player's "you" with their name in brackets
            for (mode in org.asyncttwiz.automatum.StackAbilityText.modes(item)) {
                val text = mode.trim().removeSuffix(".")
                lines += if (item.controller.value == viewer) Line(listOf(text to null))
                    else Line(org.asyncttwiz.automatum.ControllerWords.parts(text, reader.player(item.controller)).map { part ->
                        when (part) {
                            is org.asyncttwiz.automatum.ControllerWords.Part.Plain -> part.text to null
                            is org.asyncttwiz.automatum.ControllerWords.Part.Name -> part.text to item.controller.value
                        }
                    })
            }
            // CR 601.2b, 118.9 (owner, 2026-12-01): the alternative cost it was cast for ("evoked", "with flashback", "without paying
            // its mana cost")
            facts?.let(::alternativeWords)?.let { lines += Line(listOf(it to null)) }
            // CR 601.2b, 702.33d: the optional costs paid, by keyword (multikicker is a kicker, CR 702.33c)
            for (paid in facts?.paid.orEmpty()) {
                val keyword = paid.keyword ?: continue
                val times = if (paid.times > 1) " ${paid.times} times" else ""
                lines += Line(listOf((if (keyword == arcanum.api.Keyword.Kicker.Kind) "kicked$times" else "with ${keyword.text.lowercase()}$times") to null))
            }
        }
        val uses = costUses(acting, facts, changes)
        val life = uses.life.sumOf { it.before - it.after }
        if (life > 0) lines += Line(listOf("paid $life life" to null))
        val verbs = LinkedHashMap<String, MutableList<Named>>()
        for (use in uses.objects) verbs.getOrPut(use.verb) { ArrayList() } += when (val what = use.what) {
            is Move -> when (use.verb) {
                "discarded" -> reader.public(what)
                "exiled" -> reader.exiled(what)
                else -> reader.leaving(what)
            }
            else -> reader.holder(TargetRef.Object((what as Change.Status).id))
        }
        for ((verb, named) in verbs) {
            val pieces = ArrayList<Pair<String, String?>>()
            pieces += "$verb " to null
            listInto(pieces, named)
            lines += Line(joined(pieces))
        }
        return lines
    }

    /**
     * HIS-253 (owner, 2026-12-01: name the alternative costs after " · " as the optional costs): the alternative cost a spell was
     * cast for ([facts], CR 118.9) as its line says it: "without paying its mana cost" (a permission or effect saying so), a
     * keyword's own word where it has one ("evoked", "dashed", "face down" for morph and disguise), else "with <keyword>" ("with
     * flashback", "with madness"), and "for an alternative cost" for one without a keyword. Null when it was cast for its mana cost.
     */
    fun alternativeWords(facts: arcanum.engine.state.CastFacts): String? {
        if (facts.withoutPayingManaCost) return "without paying its mana cost"
        val alternative = facts.alternative ?: return null
        val name = alternative.keyword?.text?.lowercase() ?: return "for an alternative cost"
        return ALTERNATIVE_WORDS[name] ?: "with $name"
    }

    /** HIS-253: the alternative cost keywords whose cast has a word of its own ([alternativeWords]). */
    private val ALTERNATIVE_WORDS = mapOf("evoke" to "evoked", "overload" to "overloaded", "bestow" to "bestowed", "dash" to "dashed",
        "blitz" to "blitzed", "escape" to "escaped", "prowl" to "prowled", "surge" to "surged", "emerge" to "emerged", "cleave" to "cleaved",
        "warp" to "warped", "disturb" to "disturbed", "foretell" to "foretold", "morph" to "face down",
        "megamorph" to "face down", "disguise" to "face down")

    /** What [Acting]'s costs did as its line says it (HIS-253): the life paid, and each object its costs moved or tapped with
     * the verb its line uses ("sacrificed", "discarded", "returned", "exiled": a [Move]; "tapped": a [Change.Status]). */
    private class CostUses(val life: List<Change.Life>, val objects: List<Use>) {
        class Use(val verb: String, val what: Any)

        /** Whether [change] is one of these (HIS-246: its indented line would only repeat the cast's line). */
        fun has(change: Change.Life) = life.any { it === change }
        fun has(move: Move) = objects.any { it.what === move }
    }

    private fun costUses(acting: Acting, facts: arcanum.engine.state.CastFacts?, changes: List<Change>): CostUses {
        // CR 601.2h, 119.4: life paid as a cost (an additional cost, Phyrexian mana), not by a mana ability (CR 605.3a)
        val manaSources = manaAbilitySources(changes).mapNotNull { it.card }.toSet()
        val life = changes.filterIsInstance<Change.Life>().filter { c ->
            Meaning.LifePaid in c.meanings && c.before > c.after && c.by?.item == null && c.by?.source?.card !in manaSources
        }
        // CR 601.2h: the objects its costs moved or tapped; a mana ability's own costs (a Treasure sacrificed) are its "Paid with"
        val source = acting.source
        val special = facts?.paidWith?.values?.values.orEmpty().flatMap { (it as? NamedValue.Objects)?.ids.orEmpty() }.toSet()
        val objects = ArrayList<CostUses.Use>()
        for (change in changes) when (change) {
            is Change.ZoneChange -> {
                // Costs are the player's own action, with no cause (CR 601.2h) or the spell or ability itself as its cause
                val by = change.by
                if (source == null || (by != null && (by.item != null || by.source?.card != source))) continue
                for (move in change.moves) {
                    if (move.before.id.card == source || move.before.id.card in manaSources) continue
                    when {
                        Meaning.Sacrificed in move.meanings -> objects += CostUses.Use("sacrificed", move)
                        Meaning.Discarded in move.meanings -> objects += CostUses.Use("discarded", move)
                        Meaning.ReturnedToHand in move.meanings -> objects += CostUses.Use("returned", move)
                        move.to == Zone.Exile -> objects += CostUses.Use("exiled", move)
                    }
                }
            }
            is Change.Status -> {
                if (change.flag != arcanum.engine.state.StatusFlag.Tapped || !change.after || change.before || change.by != null) continue
                if (Meaning.ManaAdded in change.meanings || change.id.card == source || change.id in special || change.id.card in manaSources) continue
                objects += CostUses.Use("tapped", change)
            }
            else -> {}
        }
        return CostUses(life, objects)
    }

    /**
     * HIS-246 (owner 2026-11-29): the indented line under a cast's or an activation's line saying what paid its mana: "Paid
     * with Forest, Mountain and a Treasure", the sources of the mana spent (pool mana by the source that made it, CR 106.3)
     * and the permanents tapped to pay (convoke, improvise, CR 702.51a, 702.126a), each once ("2 Forests"); null when no
     * mana was paid, and for any other event (a mana ability used on its own says its mana in its own line).
     */
    private fun paidWith(event: GameEvent, ids: List<ObjectId>, reader: Reader): Line? {
        if (ids.isEmpty()) return null
        // HIS-254 (fault 2CYVZ5): each source as it produced its mana (CR 106.3), for one gone before the loaded events
        val then = acting(event)?.let { castFacts(it.item, reader.changes, reader.state) }?.let { it.manaSources.zip(it.manaSourcesThen).toMap() }.orEmpty()
        // Each source once, counted: a card by its name ("Forest", "2 Forests"), a token as a token ("a Treasure", "2 Treasures")
        val counted = LinkedHashMap<Pair<String, Boolean>, Pair<Int, String?>>()
        for (id in ids.distinct()) {
            val obj = reader.objectOf(id)
            val name = reader.name(id) ?: obj?.takeIf { !it.faceDown }?.let(reader::objectName)
                ?: then[id]?.name?.takeIf { obj == null && it.isNotEmpty() }?.also { EngineEventText.noteSnapshot(event.id, id, it, "as it produced its mana") }
                ?: reader.missing("mana source without a name", "a source", id)
            val token = obj?.token == true
            // A token by its kind, as "You created a Treasure token" says it ("Treasure Token" → "a Treasure")
            val key = (if (token) name.removeSuffix(" Token").removeSuffix(" token") else name) to token
            val before = counted[key]
            counted[key] = ((before?.first ?: 0) + 1) to (before?.second ?: obj?.ctl?.value)
        }
        val named = counted.map { (key, value) ->
            val (name, token) = key
            val (n, whose) = value
            when {
                n == 1 && token -> Named(name, whose, prefix = "a${if (name.first().lowercaseChar() in "aeiou") "n" else ""} ")
                n == 1 -> Named(name, whose)
                else -> Named(plural(name), whose, prefix = "$n ")
            }
        }
        AppLog.debug("game", "Paid with of ${event.id}: ${ids.joinToString()} -> ${named.joinToString { it.prefix + it.text }}")
        val pieces = ArrayList<Pair<String, String?>>()
        pieces += "Paid with " to null
        listInto(pieces, named)
        return Line(joined(pieces))
    }

    /** The sources of the mana [event]'s cast or activation spent and the permanents tapped to pay it ([paidWith]'s), in order;
     * none for any other event. */
    private fun paidSources(event: GameEvent, changes: List<Change>, reader: Reader): List<ObjectId> {
        val acting = acting(event) ?: return emptyList()
        val facts = castFacts(acting.item, changes, reader.state)
        return if (facts != null) facts.manaSources + facts.paidWith.values.values.flatMap { (it as? NamedValue.Objects)?.ids.orEmpty() }
            // A special action (plot, unlock) keeps no facts: the mana abilities activated to pay it
            else if (acting.item == null) manaAbilitySources(changes) else emptyList()
    }

    /** [name] for several of it: "Forests", "Treasures"; a name ending in "s" ("Plains") stays. */
    private fun plural(name: String): String = when {
        name.endsWith("s") -> name
        name.endsWith("x") || name.endsWith("ch") || name.endsWith("sh") -> name + "es"
        else -> name + "s"
    }

    /** The spell or ability [event] cast or activated: its Stack item (null for a special action), the card it comes from
     * ([source]: a spell's own card, an ability's source) and, for a spell, its card as cast ([spell]). */
    private class Acting(val item: StackItem?, val source: arcanum.engine.state.CardId?, val spell: ObjectId?)

    /** [Acting] of [event]'s cast or activation; null for any other event and for a mana ability used on its own. */
    private fun acting(event: GameEvent): Acting? = when (val input = event.engine?.steps?.firstOrNull { it.input != null }?.input) {
        is arcanum.engine.input.Input.Cast -> Acting(EngineEventText.spell(event, input), (input.card as? ObjectId.Card)?.card, input.card)
        is arcanum.engine.input.Input.Activate -> {
            val item = EngineEventText.activated(event, input)
            if (item == null && EngineEventText.manaAbility(event, input)) null else Acting(item, (input.source as? ObjectId.Card)?.card, null)
        }
        else -> null
    }

    /** How [item] was cast or paid for: a spell's facts as its card got them in [changes] (or has them now), an ability's own. */
    private fun castFacts(item: StackItem?, changes: List<Change>, state: GameState?): arcanum.engine.state.CastFacts? {
        item ?: return null
        if (item.kind !is StackItemKind.Spell) return item.cast
        return changes.filterIsInstance<Change.CastFactsChanged>().lastOrNull { it.id == item.id }?.after ?: state?.objects?.get(item.id)?.cast
    }

    /** The sources of the mana abilities activated in [changes], in order (CR 605.3a). */
    private fun manaAbilitySources(changes: List<Change>): List<ObjectId> = changes.mapNotNull { c ->
        ((c as? Change.Happened)?.event as? arcanum.engine.change.GameEvent.Activated)?.takeIf { it.manaAbility }?.source
    }

    private val ObjectId.card: arcanum.engine.state.CardId? get() = (this as? ObjectId.Card)?.card

    /** [names] into [pieces] as a natural list, past three the first three and "and N more" (HIS-246). */
    private fun listInto(pieces: MutableList<Pair<String, String?>>, names: List<Named>) {
        val shown = if (names.size > 3) names.take(3) else names
        shown.forEachIndexed { i, n ->
            if (i > 0) pieces += (if (i == shown.size - 1 && names.size <= 3) " and " else ", ") to null
            if (n.prefix.isNotEmpty()) pieces += n.prefix to null
            pieces += n.text to n.whose
            if (n.suffix.isNotEmpty()) pieces += n.suffix to null
        }
        if (names.size > 3) pieces += " and ${names.size - 3} more" to null
    }

    /** [pieces] with plain neighbours joined. */
    private fun joined(pieces: List<Pair<String, String?>>): List<Pair<String, String?>> =
        pieces.fold(ArrayList()) { acc, p ->
            val last = acc.lastOrNull()
            if (last != null && last.second == null && p.second == null) acc[acc.size - 1] = (last.first + p.first) to null else acc += p
            acc
        }

    /**
     * HIS-247 (owner 2026-11-22): the log-only line of an event the timeline doesn't show that dealt combat damage: "Combat
     * damage", "First-strike damage" when all of it was dealt in a first-strike damage step (CR 510.4); null for any other
     * event.
     */
    fun combatDamage(event: GameEvent): String? {
        val changes = event.engine?.changes.orEmpty()
        val damage = changes.indices.filter { i -> (changes[i] as? Change.Damage)?.dealt?.any { it.combat } == true }
        if (damage.isEmpty()) return null
        val firstStrike = damage.all { i ->
            // The combat as it stood when the damage was dealt: the latest change of it before, else the next one's start
            val earlier = (i downTo 0).firstNotNullOfOrNull { (changes[it] as? Change.Combat)?.after }
            val combat = earlier ?: (i until changes.size).firstNotNullOfOrNull { (changes[it] as? Change.Combat)?.before }
            combat?.firstStrikeStep == true
        }
        return if (firstStrike) "First-strike damage" else "Combat damage"
    }

    /**
     * HIS-247: where [event]'s combat damage begins among its changes: the step change into the combat damage step it was
     * dealt in, else the damage itself; null when it dealt none.
     */
    fun combatDamageStart(event: GameEvent): Int? = combatDamageStart(event.engine?.changes.orEmpty())

    private fun combatDamageStart(changes: List<Change>): Int? {
        val damage = changes.indexOfFirst { (it as? Change.Damage)?.dealt?.any { d -> d.combat } == true }
        if (damage < 0) return null
        val step = (damage downTo 0).firstOrNull { i -> (changes[i] as? Change.Step)?.after?.step == arcanum.api.TurnStep.CombatDamage }
        return step ?: damage
    }

    /** [changes] without those a later [Change.Reverted] took back (a cancelled cast, D58). */
    private fun effective(changes: List<Change>): List<Change> {
        if (changes.none { it is Change.Reverted }) return changes
        val kept = ArrayList<Change>(changes.size)
        for (c in changes) {
            if (c is Change.Reverted) { val i = kept.lastIndexOf(c.change); if (i >= 0) kept.removeAt(i) } else kept += c
        }
        return kept
    }

    /** A name in a line ([text]) with whose it is ([whose]; null stays plain), and plain words before and after it. */
    private data class Named(val text: String, val whose: String?, val prefix: String = "", val suffix: String = "")

    private sealed class Group {
        class Triggered : Group() { val names = ArrayList<Named>() }
        class Left(val to: Zone, val owner: PlayerId?) : Group() { val names = ArrayList<Named>() }
        class Drew(val player: PlayerId) : Group() { val cards = ArrayList<Named?>() }
        class Cards(val player: PlayerId, val verb: String) : Group() { val names = ArrayList<Named>() }
        class Life(val player: PlayerId, val verb: String) : Group() { var amount = 0; var after = 0 }
        class Tokens(val controller: PlayerId) : Group() { val counts = LinkedHashMap<String, Int>() }
        class Counters(val holder: TargetRef, val kind: CounterKind, val added: Boolean) : Group() { var amount = 0; var after = 0 }
    }

    private fun render(groups: List<Group>, reader: Reader): List<Line> {
        val lines = ArrayList<Line>()
        // HIS-246: counters of one kind put on (or removed from) several by the same amount share a line, each with its count
        val counterLines = LinkedHashMap<Triple<CounterKind, Boolean, Int>, MutableList<Group.Counters>>()
        val order = ArrayList<Any>()
        for (g in groups) {
            if (g is Group.Counters) {
                val key = Triple(g.kind, g.added, g.amount)
                counterLines.getOrPut(key) { mutableListOf<Group.Counters>().also { order += key } } += g
            } else order += g
        }
        for (item in order) {
            val pieces = ArrayList<Pair<String, String?>>()
            fun plain(text: String) { pieces += text to null }
            fun named(n: Named) { if (n.prefix.isNotEmpty()) plain(n.prefix); pieces += n.text to n.whose; if (n.suffix.isNotEmpty()) plain(n.suffix) }
            fun list(names: List<Named>) {
                val shown = if (names.size > 3) names.take(3) else names
                shown.forEachIndexed { i, n ->
                    if (i > 0) plain(if (i == shown.size - 1 && names.size <= 3) " and " else ", ")
                    named(n)
                }
                if (names.size > 3) plain(" and ${names.size - 3} more")
            }
            fun who(player: PlayerId) = named(reader.who(player))
            when (item) {
                is Group.Triggered -> { list(item.names); plain(" triggered") }
                is Group.Left -> {
                    // HIS-062, CR 401.4 (push review 2026-12-24): a library's owner doesn't reveal the order cards went into it: by name, not as they moved
                    list(if (item.to == Zone.Library) item.names.sortedBy { it.text } else item.names)
                    val many = item.names.size > 1
                    when (item.to) {
                        Zone.Graveyard -> plain(" died")
                        Zone.Exile -> plain(if (many) " were exiled" else " was exiled")
                        Zone.Hand -> { plain(" returned to "); named(reader.whose(item.owner!!)); plain(" hand") }
                        Zone.Library -> { plain(if (many) " were put into " else " was put into "); named(reader.whose(item.owner!!)); plain(" library") }
                        else -> plain(" left the battlefield")
                    }
                }
                is Group.Drew -> {
                    who(item.player); plain(" drew ")
                    val seen = item.cards.filterNotNull()
                    if (seen.size == item.cards.size) list(seen)
                    else plain(if (item.cards.size == 1) "a card" else "${item.cards.size} cards")
                }
                is Group.Cards -> { who(item.player); plain(" ${item.verb} "); list(item.names) }
                is Group.Life -> { who(item.player); plain(" ${item.verb} ${item.amount} life (${item.after})") }
                is Group.Tokens -> {
                    who(item.controller); plain(" created ")
                    list(item.counts.map { (name, n) ->
                        val token = if (name.endsWith(" Token") || name.endsWith(" token")) name.dropLast(6) else name
                        Named(token, item.controller.value, prefix = if (n == 1) "a " else "$n ", suffix = if (n == 1) " token" else " tokens")
                    })
                }
                is Triple<*, *, *> -> {
                    @Suppress("UNCHECKED_CAST") val key = item as Triple<CounterKind, Boolean, Int>
                    val shared = counterLines.getValue(key)
                    val single = shared.size == 1
                    list(shared.map { g -> reader.holder(g.holder).let { if (single) it else it.copy(suffix = it.suffix + " (${g.after})") } })
                    val first = shared.first()
                    val counter = counterName(first.kind)
                    val amount = if (first.amount == 1) "a${if (counter.first().lowercaseChar() in "aeiou") "n" else ""} $counter counter"
                        else "${first.amount} $counter counters"
                    plain(if (first.added) " got $amount" else " lost $amount")
                    if (single) plain(" (${first.after})")
                }
                else -> continue
            }
            val joined = pieces.fold(ArrayList<Pair<String, String?>>()) { acc, p ->
                val last = acc.lastOrNull()
                if (last != null && last.second == null && p.second == null) acc[acc.size - 1] = (last.first + p.first) to null else acc += p
                acc
            }
            // A line starts with a capital ("Copy of Storm Spark triggered")
            joined.firstOrNull()?.let { (t, w) -> joined[0] = t.replaceFirstChar { it.uppercaseChar() } to w }
            lines += Line(joined)
        }
        return lines
    }

    /** A counter kind as players read it: "+1/+1", "loyalty", "flying", "charge" (followed by "counter"). */
    private fun counterName(kind: CounterKind): String = when (kind) {
        is CounterKind.PowerToughness -> "${signed(kind.power)}/${signed(kind.toughness)}"
        is CounterKind.Keyword -> kind.keyword.text.lowercase()
        is CounterKind.Named -> kind.name
        CounterKind.Shield -> "shield"
        CounterKind.Stun -> "stun"
        CounterKind.Finality -> "finality"
        CounterKind.Rad -> "rad"
        CounterKind.Hone -> "hone"
        CounterKind.Time -> "time"
        CounterKind.Level -> "level"
        CounterKind.Loyalty -> "loyalty"
        CounterKind.Lore -> "lore"
        CounterKind.Defense -> "defense"
        CounterKind.Poison -> "poison"
        CounterKind.Energy -> "energy"
    }

    private fun signed(n: Int) = if (n < 0) "$n" else "+$n"

    /** Its controller on the battlefield or the Stack, who may have gained control of it since it came there (CR 613.1b), else its owner (CR 108.4a). */
    private val GameObject.ctl: PlayerId get() = heldBy

    /** Names what an event's changes are about as [viewer] may see them. */
    private class Reader(val changes: List<Change>, val state: GameState?, val viewer: String, val names: Map<String, String>,
        val sight: EngineEventText.Sight?,
        /** HIS-254, HIS-062 (problem report 2R59LS): the objects that left in the loaded events, for one older than the engine's
         * last known information; [event] the event read. */
        val departed: Departed, val event: String) {
        val seen: Set<ObjectId> by lazy {
            val s = state ?: return@lazy emptySet()
            sight?.takeIf { it.state === s && it.viewer == viewer }?.ids ?: arcanum.engine.Host.visible(s, PlayerId(viewer))
        }

        fun player(id: PlayerId) = org.asyncttwiz.automatum.PlayerNames.of(names, id.value, "the other player", "EngineConsequences")
        fun who(id: PlayerId) = Named(if (id.value == viewer) "You" else player(id), id.value)
        fun whose(id: PlayerId) = Named(if (id.value == viewer) "your" else "${player(id)}'s", id.value)

        /** Owner rule (2026-11-11): a stand-in shown because something couldn't be named is a fault. */
        fun missing(what: String, standIn: String, id: Any?) =
            org.asyncttwiz.protocol.Faults.placeholder("EngineConsequences", what, standIn, mapOf("id" to id.toString()))

        fun objectName(o: GameObject): String? = o.definition?.faces?.getOrNull(o.face)?.name?.takeIf { it.isNotEmpty() }
        private fun seenName(m: Move): String? = m.seen?.characteristics?.name?.takeIf { it.isNotEmpty() } ?: objectName(m.before)

        /** A triggered ability put on the Stack, by its source ("Ember Herald's ability", "Shattered Reason's cycling trigger"). */
        fun ability(item: StackItem): Named {
            val label = org.asyncttwiz.automatum.StackAbilityText.kind(item)
                ?.takeIf { it != "Activated ability" && it != "Triggered ability" }?.replaceFirstChar { it.lowercase() } ?: "ability"
            val sourceSnapshot = item.snapshots.firstOrNull { it.id == item.source }
            // A source hidden from the viewer (a face-down permanent, a card in a hand or library) is never named
            val hidden = sourceSnapshot?.let { snap ->
                (snap.zone == Zone.Hand && snap.owner.value != viewer) || snap.zone == Zone.Library ||
                    (snap.characteristics != null && snap.characteristics?.name.isNullOrEmpty() && (snap.controller ?: snap.owner).value != viewer)
            } ?: false
            val name = if (hidden) null else sourceSnapshot?.characteristics?.name?.takeIf { it.isNotEmpty() }
                ?: item.source?.let { name(it) } ?: org.asyncttwiz.automatum.StackAbilityText.ruleName(item)
            if (name != null) return Named("$name's $label", item.controller.value)
            return Named(when {
                hidden && sourceSnapshot?.zone == Zone.Battlefield -> "${whose(sourceSnapshot.controller ?: sourceSnapshot.owner).text} face-down creature's $label"
                hidden -> "a hidden card's $label"
                else -> missing("trigger source without a name", "an ability", item.id)
            }, null)
        }

        /** A permanent leaving the battlefield in [m]: by its name, in its controller's colour; a face-down one the viewer
         * couldn't see and that stays hidden where it went as "Bob's face-down creature". */
        fun leaving(m: Move): Named {
            val controller = m.seen?.controller ?: m.before.ctl
            val revealed = !m.before.faceDown || controller.value == viewer ||
                (m.to in setOf(Zone.Graveyard, Zone.Exile, Zone.Stack) && !m.after.faceDown) || (m.to == Zone.Hand && m.after.owner.value == viewer)
            val name = seenName(m)?.takeIf { revealed }
                ?: objectName(m.after)?.takeIf { revealed }
            return if (name != null) Named(name, controller.value)
                else Named("${whose(controller).text} face-down creature", null)
        }

        /** A card drawn: named for its owner, a count for anyone else (HIS-062); named to everyone in a replay (HIS-263). */
        fun drawn(m: Move): Named? = if (m.after.owner.value != viewer && sight?.replay != true) null
            else Named(objectName(m.after) ?: objectName(m.before) ?: missing("drawn card without a name", "a card", m.after.id), m.after.owner.value)

        /** A card exiled to pay a cost: named for everyone unless it went face down, then "a card" (HIS-062). */
        fun exiled(m: Move): Named {
            val name = if (!m.after.faceDown) seenName(m) ?: objectName(m.after) else null
            return Named(name ?: "a card", m.before.ctl.value.takeIf { name != null })
        }

        /** [id]'s object: as it is now, as it left in these changes, as it left in a later loaded event, else null. */
        fun objectOf(id: ObjectId): GameObject? = state?.objects?.get(id) ?: movedFrom(id) ?: departed[id]?.obj

        /** A card discarded or milled: public where it went (a graveyard), so named for everyone. */
        fun public(m: Move): Named {
            val name = if (!m.after.faceDown) objectName(m.after) ?: objectName(m.before) else null
            return Named(name ?: "a card", m.before.owner.value.takeIf { name != null })
        }

        /** What got or lost counters: a player, or an object by its name as the viewer may see it. */
        fun holder(ref: TargetRef): Named = when (ref) {
            is TargetRef.Player -> who(ref.id)
            is TargetRef.Object -> name(ref.id)?.let { n ->
                Named(n, controllerOf(ref.id)?.value) } ?: hiddenObject(ref.id)
        }

        private fun hiddenObject(id: ObjectId): Named {
            val o = state?.objects?.get(id) ?: movedFrom(id) ?: departed[id]?.obj
            return if (o != null && o.zone == Zone.Battlefield) Named("${whose(o.ctl).text} face-down creature", null) else Named("a card", null)
        }

        private fun movedFrom(id: ObjectId): GameObject? = changes.asSequence().filterIsInstance<Change.ZoneChange>()
            .flatMap { it.moves }.firstOrNull { it.before.id == id }?.before

        private fun controllerOf(id: ObjectId): PlayerId? = (state?.objects?.get(id)?.takeIf { it.controller != null } ?: movedFrom(id)?.takeIf { it.controller != null })?.ctl
            ?: state?.let { arcanum.engine.Inspect.lastKnown(it, id) }?.let { it.controller ?: it.owner } ?: departed[id]?.obj?.ctl

        /**
         * [id] by name as the viewer may see it: as it is now when it's still there, else as it was when it left in this event,
         * by its last known information or as it left in a later loaded event ([departed]), only where that was public
         * (HIS-062); null when hidden.
         */
        fun name(id: ObjectId): String? {
            val s = state
            s?.objects?.get(id)?.let { o ->
                if (o.faceDown && o.ctl.value != viewer) return null
                val n = objectName(o) ?: return null
                if (o.id !in seen) return null
                return if (o.faceDown) "face-down $n" else n
            }
            movedFrom(id)?.let { o ->
                if (o.zone == Zone.Battlefield && (!o.faceDown || o.ctl.value == viewer)) return objectName(o)
                if (o.zone in setOf(Zone.Graveyard, Zone.Exile, Zone.Stack) && !o.faceDown) return objectName(o)
                if (o.zone == Zone.Hand && o.owner.value == viewer) return objectName(o)
                return null
            }
            val known = s?.let { arcanum.engine.Inspect.lastKnown(it, id) } ?: return if (departed[id] != null) departedName(id) else snapshotName(id)
            val n = known.characteristics?.name?.takeIf { it.isNotEmpty() } ?: return null
            return when (known.zone) {
                Zone.Hand -> n.takeIf { known.owner.value == viewer }
                Zone.Library -> null
                else -> n
            }
        }

        /** HIS-246, HIS-062 (faults XHRUM5, 2CYVZ5): [id], gone before the loaded events, as a spell or ability of theirs kept it, named only
         * from a zone everyone sees (a face-down object has no name there). */
        private fun snapshotName(id: ObjectId): String? {
            val snap = departed.snapshot(id)?.takeIf { it.zone in setOf(Zone.Battlefield, Zone.Stack, Zone.Graveyard) } ?: return null
            return snap.characteristics?.name?.takeIf { it.isNotEmpty() }
                ?.also { EngineEventText.noteSnapshot(event, id, it, "as a Stack item kept it, zone ${snap.zone}") }
        }

        /** [id] as it left in a later loaded event, where it was then, named only where the viewer could see it (HIS-062). */
        private fun departedName(id: ObjectId): String? {
            val gone = departed[id] ?: return null
            EngineEventText.noteDeparted(event, id, gone)
            return gone.name?.takeIf { EngineEventText.departedVisible(gone.obj, viewer) }
        }
    }
}
