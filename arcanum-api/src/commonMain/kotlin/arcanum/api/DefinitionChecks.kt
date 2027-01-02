package arcanum.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Checks for definitions that the types allow but the model forbids. Run on hand-written definitions and on the
 * parser's output. Reported:
 * - a keyword-only mechanic used directly ([Mechanic.KeywordOnly]), also in mana riders;
 * - a single object's number read from something that can be several objects ([Combine.Single] over a group, union,
 *   "except", library cards);
 * - a target slot, bound name or announced value used in an ability but defined nowhere in it; names live in the
 *   Stack item, so the card's abilities also see the names of its additional and alternative costs, and those costs
 *   see the spell's target slots; abilities granted by the ability or on a token it creates are their own scope
 *   (seeing the names frozen when granted); X of the card's own spell elsewhere is [Value.CastX];
 * - [Value.DividedShare] without a divided target slot;
 * - an event role that the trigger's events don't have, each trigger (delayed ones too) checked against its own; with several events, a
 *   role every one of them has (grn sweep: one event that lacks it would name nothing, CR 603.2);
 * - "as enters" steps other than pay, choose, if and modify (CR 614.12), or with no pay or choose (then it is a plain
 *   modification with the static ability's condition);
 * - a pay with both or neither of a cost and steps; an "any target" slot not read whole with `Recipients.target`, or
 *   `target` used for another slot; a repeat around a single effect that has its own count;
 * - canonical forms: `Exists` and `HappenedThisTurn` rather than comparing counts with a number; `withoutPaying` rather
 *   than an empty cost; keyword costs only from keywords; counters divided among targets on casting; "each player
 *   [does]" loops together; boast, exhaust and power-up labels only on activated abilities;
 * - a replacement that neither replaces nor modifies; target, mode and choice counts that can't be met; one object per
 *   value ([Choice.Objects.onePer]) in a choice of at most one or with [Choice.Objects.distinct];
 * - a chapter trigger on a face that isn't a Saga; a characteristic-defining ability with a condition or other scope;
 * - event-scoped mechanics (replacement, prevention, cost change, extra triggers) given an `affects`, in static
 *   abilities and in effects;
 * - the "affected object/player" reference outside a static ability's or effect's mechanics;
 * - a target slot declared in an ability that nothing in it reads ([unusedTargetSlots]);
 * - an event's player read in a spell or activated ability, which has no event ([readsEventPlayerWithoutEvent]).
 *
 * The checks walk the definition's JSON form, so they see every nested part without a visitor per type.
 */
object DefinitionChecks {
    /** Every [Mechanic.KeywordOnly] kind; a JVM test checks the list is complete. */
    val keywordOnly: List<Mechanic.KeywordOnly> = listOf(
        Mechanic.Deathtouch, Mechanic.Lifelink, Mechanic.FirstStrike, Mechanic.DoubleStrike, Mechanic.Trample(),
        Mechanic.Indestructible, Mechanic.Infect, Mechanic.Wither, Mechanic.Toxic(1), Mechanic.Protection(ObjectFilter.Any),
        Mechanic.Phasing, Mechanic.CanEnchant(TargetKind.Objects(ObjectFilter.Any)),
    )

    private val json = Json
    private val keywordOnlyNames: Set<String> = keywordOnly.mapTo(mutableSetOf()) {
        json.encodeToJsonElement(Mechanic.serializer(), it).jsonObject.getValue("type").jsonPrimitive.content
    }

    /** Roles each event pattern has (by its JSON type); patterns not listed have only [EventRole.Object]. */
    private val roles: Map<String, Set<String>> = mapOf(
        // grn chunk 04: the object the pattern tests, the new permanent or the one that left (CR 603.6a, 603.10a)
        "zone-change" to setOf("object", "before", "after"),
        "damage" to setOf("object", "source"),
        "block" to setOf("object", "other-combatant"),
        "becomes-blocked" to setOf("object", "other-combatant"),
        "becomes-target" to setOf("object", "source"),
        "attack" to setOf("object", "defender"),
        // pcube fixes: and the spell or ability that caused it ("that player" of "a spell or ability an opponent controls causes you to discard this card")
        "discard" to setOf("before", "after", "source"),
        // inr chunk 06: the permanent sacrificed and the card it became in the graveyard (CR 701.21a, 400.7)
        "sacrifice" to setOf("object", "before", "after"),
        "unattach" to setOf("object", "from"),
        // otj, one: the attachment and what it became attached to (CR 701.3a)
        "attach" to setOf("object", "to"),
        // CR 701.62a, b: the manifested permanent and the cards put into the graveyard
        "manifest-dread" to setOf("object", "rest"),
        // dft: tapped to crew or saddle: the Vehicle or Mount (CR 702.122b, 702.171c)
        "tap" to setOf("object", "source"),
        // dmu fixes: the spell cast and the objects it targeted (CR 601.2c)
        "cast" to setOf("object", "targeted"),
        // vcube sweep: the ability activated, its source and the objects it targeted (CR 602.2b, 113.7)
        "activate" to setOf("object", "source", "targeted"),
        // pcube sweep: a step or phase beginning is about no object
        "step-begins" to emptySet(),
    )
    /** grn sweep: the roles the event [pattern] matches gives its objects, which [Objects.EventObject] in a trigger on it may name (CR 603.2; the
     * parser picks the role "it" names in a trigger on several events by them). */
    fun eventRoles(pattern: EventPattern): Set<EventRole> {
        return rolesOf(json.encodeToJsonElement(EventPattern.serializer(), pattern).jsonObject).mapTo(mutableSetOf()) { json.decodeFromJsonElement(EventRole.serializer(), JsonObject(mapOf("type" to JsonPrimitive(it)))) }
    }

    /** The roles (by name) of the event pattern written as [event]: those of its type, and the object it is attached to for something entering
     * attached to an object ("When this Aura enters attached to a creature", CR 303.4a). */
    private fun rolesOf(event: JsonObject): Set<String> {
        val own = roles[event.typeName()] ?: setOf("object")
        if (event.typeName() != "zone-change" || event.typeOf("to") != "battlefield") return own
        val objects = event["objects"] as? JsonObject ?: return own
        val each = if (objects.typeName() == "and") (objects["all"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject } else listOf(objects)
        return if (each.any { it.typeName() == "attached" && it["to"] is JsonObject }) own + "to" else own
    }

    private val selfAffected = json.encodeToJsonElement(Affected.serializer(), Affected.Objects(Objects.Self))
    private val eventScoped =setOf("replacement", "prevention", "cost-change", "triggers-additional-time", "damage-cant-be-prevented")
    private val manyObjects = setOf("each", "union", "except", "library-cards", "remembered", "where")
    private val asEntersSteps = setOf("pay", "choose", "if", "modify")
    private val nameKeys = listOf("bind", "preBind", "postBind", "foundBind", "restBind", "chosenBind", "otherBind", "payerBind", "onTop", "timesChosenAs", "countBind", "headsBind", "tailsBind", "amountBind", "lostBind", "arrivedBind") // inr chunk 08: payerBind; lci chunk 04: onTop (surveil); mid chunk 10: timesChosenAs; reaudit2 fixes 05: countBind (draw); rna chunk 09: amountBind (damage)

    /** Problems in [card], one readable line each; empty when it is fine. [keywordTable]: [card] holds abilities from
     * [KeywordExpansions], where keyword costs and keyword-only mechanics belong. */
    fun problems(card: CardDefinition, keywordTable: Boolean = false): List<String> {
        val found = mutableListOf<String>()
        val tree = json.encodeToJsonElement(CardDefinition.serializer(), card)
        walk(tree, inMechanics = false, found)
        if (keywordTable) found.removeAll { it.startsWith("keyword-only mechanic") || it.startsWith("a keyword's cost") }
        tree.jsonObject.getValue("faces").jsonArray.forEach { checkFace(it.jsonObject, found) }
        return found
    }

    /** The target slots declared in [ability] (in its instructions, modes and the instructions nested in them) that nothing in it reads: a slot
     * a reading declared and then didn't use. A target identifies something the spell or ability will affect (CR 115.1a, c, d); an unused slot would still have to be chosen and could make the spell or ability fail to resolve (CR 608.2b).
     * Reads are [Objects.Target], [Players.Target], [Recipients.target], [Condition.TargetsLegal] and a keyword action's slot. */
    fun unusedTargetSlots(ability: Ability): List<String> =
        unusedSlots(json.encodeToJsonElement(Ability.serializer(), ability))

    /** war fixes: whether [ability], a spell or activated ability (it has no trigger event), reads the event's player ([Players.EventPlayer] or [Players.EventController],
     * a triggered ability's "that player") outside the parts nested in it that have an event of their own (a trigger it creates or grants; a
     * replacement, prevention or other mechanic watching an event). With no event, "that player" means a player its text named before (a
     * target's controller, each opponent in turn, CR 608.2c), never an event's (CR 603.2): such a reading names nobody. */
    fun readsEventPlayerWithoutEvent(ability: Ability): Boolean =
        (ability is Ability.Spell || ability is Ability.Activated) && readsEventPlayer(json.encodeToJsonElement(Ability.serializer(), ability))

    /** pcube sweep: whether [ability], or a trigger it creates or grants, triggers as a step or phase begins and reads an object of that event
     * ([Objects.EventObject], a triggered ability's "that creature"): a step has none (CR 603.2), so such a reading names nothing. */
    fun readsObjectOfStep(ability: Ability): Boolean {
        val found = mutableListOf<String>()
        visitAll(json.encodeToJsonElement(Ability.serializer(), ability)) { element ->
            val events = (element["trigger"] as? JsonObject)?.get("events") as? JsonArray
            if (events != null && events.any { (it as? JsonObject)?.typeName() == "step-begins" })
                checkRoles(element["trigger"], listOfNotNull(element["instructions"], element["interveningIf"], element["triggersOnlyIf"]), found)
        }
        return found.isNotEmpty()
    }

    private val eventPlayers: List<JsonElement> by lazy { listOf(Players.EventPlayer, Players.EventController).map { json.encodeToJsonElement(Players.serializer(), it) } }

    private fun readsEventPlayer(e: JsonElement): Boolean = when {
        e in eventPlayers -> true
        e is JsonObject -> "trigger" !in e && "event" !in e && e.values.any(::readsEventPlayer)
        e is JsonArray -> e.any(::readsEventPlayer)
        else -> false
    }

    private fun unusedSlots(tree: JsonElement): List<String> {
        val declared = mutableListOf<String>()
        val used = mutableSetOf<String>()
        visitAll(tree) { o ->
            if (o.typeName() == null && "what" in o) o.string("name")?.let { declared += it }
            o.string("slot")?.let { used += it }
            if (o.typeName() == null) o.string("target")?.let { used += it } // Recipients(target = …)
            (o["slots"] as? JsonArray)?.forEach { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.let { p -> used += p.content } }
        }
        return declared.filter { it !in used }.distinct()
    }

    /** [affected]: the affects of the nearest effect (ApplyMechanics) around [element], when there is one (fra). */
    private fun walk(element: JsonElement, inMechanics: Boolean, found: MutableList<String>, affected: JsonElement? = null) {
        when (element) {
            is JsonArray -> {
                element.forEach { walk(it, inMechanics, found, affected) }
            }
            is JsonObject -> {
                val type = element.typeName()
                if (inMechanics && type in keywordOnlyNames)
                    found += "keyword-only mechanic \"$type\" used directly; grant the keyword ability instead (CR 613.1f)"
                if (type == "of" && element.typeOf("how") == "single" && element.typeOf("objects") in manyObjects)
                    found += "a single object's number read from several objects; say total, greatest or least"
                // khm, vcube: only a number, an option or a player is chosen at random (Step.Choose.atRandom)
                if (type == "choose" && element.boolean("atRandom") && element.typeOf("choice") !in setOf("number", "option", "player"))
                    found += "only a number, an option or a player can be chosen at random, not \"${element.typeOf("choice")}\""
                if (type == "triggered") checkRoles(element["trigger"], listOfNotNull(element["instructions"], element["interveningIf"], element["triggersOnlyIf"]), found)
                if (type == "delayed-trigger") checkRoles(element["trigger"], listOfNotNull(element["instructions"]), found)
                if (type == "as-enters") {
                    // Deep: steps nested in an If are steps of the entering too.
                    visitAll(element["steps"] ?: JsonArray(emptyList())) { step ->
                        // spm: looking at cards changes nothing ("As this creature enters, look at an opponent's hand, then choose …"); bro:
                        // nor does revealing them ("As this land enters, you may reveal a Soldier card from your hand", CR 614.12); dmu:
                        // milling as it enters is part of the replacement ("As this creature enters, mill three cards for each time it was
                        // kicked.", CR 614.1c); mid: the game's designation set as it enters ("If it's neither day nor night, it becomes
                        // day as this creature enters", CR 732.1, not on the Stack); mid chunk 09: a number noted as it enters ("As this
                        // enchantment enters, note your life total", CR 607.1); khm fixes: an emblem its controller gets as it enters ("As
                        // Tibalt enters, you get an emblem with …", part of the replacement, CR 614.1c, 114.2); m19 chunk 02: a counter put on
                        // another permanent as it enters ("As this creature enters, put a phylactery counter on an artifact you control", CR 614.1c)
                        if (step.typeName() == "do" && ((step["effect"] as? JsonObject)?.typeName() !in
                                setOf("look", "reveal", "mill", "day-night", "note", "emblem", "put-counters")))
                            found += "\"as enters\" may only pay, choose, check or modify how it enters, not do effects (CR 614.12)"
                    }
                    visitShallow(element["steps"]) { step ->
                        if (step.typeName() !in asEntersSteps && step.typeName() != "do") found += "\"as enters\" may only pay, choose, check or modify how it enters, not \"${step.typeName()}\" (CR 614.12)"
                    }
                    var decides = false
                    visitAll(element["steps"] ?: JsonArray(emptyList())) { if (it.typeName() in setOf("pay", "choose") ||
                        it.typeName() == "do" && (it["effect"] as? JsonObject)?.typeName() in setOf("mill", "day-night", "note", "emblem")) decides = true }
                    if (!decides) found += "\"as enters\" without a payment or choice: write the modification directly, with the static ability's condition"
                }
                if (type == "pay" && ((element["cost"] != null) == ((element["steps"] as? JsonArray)?.isNotEmpty() == true)))
                    found += "a pay needs exactly one of a cost or steps"
                if (type == "repeat") {
                    val steps = (element["steps"] as? JsonArray).orEmpty()
                    val effect = (steps.singleOrNull() as? JsonObject)?.takeIf { it.typeName() == "do" }?.get("effect") as? JsonObject
                    if (effect?.typeName() in setOf("create-token", "draw", "mill", "put-counters", "damage", "gain-life", "lose-life",
                            "discard", "scry", "surveil"))
                        found += "repeat around \"${effect?.typeName()}\": use its own count (one event, not several)"
                }
                if (type == "apply" && element["affects"].let { it != null && it !is kotlinx.serialization.json.JsonNull } &&
                    element.typeOf("affects") != "next-spells" &&
                    (element["mechanics"] as? JsonArray).orEmpty().any { (it as? JsonObject)?.typeName() in eventScoped })
                    found += "an effect with event-scoped mechanics changes the rules of the game; leave its affects empty (CR 611.2c)"
                if (type == "compare" && element.typeOf("right") == "fixed" && element.typeOf("comparison") in setOf("ge", "gt")) {
                    val left = element["left"] as? JsonObject
                    // eoe: objects all opponents control together ("your opponents control three or more creatures") are a count compared with the
                    // number, since Exists of objects opponents control is read per opponent (below)
                    if (left?.typeName() == "count" && left.typeOf("objects") == "each" && !controlledByOpponents(left["objects"]))
                        found += "a count of matching objects compared with a number: use Exists"
                    if (left?.typeName() == "events-this-turn") found += "a count of this turn's events compared with a number: use HappenedThisTurn"
                }
                if ((type == "may-play" || type == "alternative-cost") && !element.boolean("withoutPaying") && (element["cost"] as? JsonObject)?.let { (it["parts"] as? JsonArray)?.isEmpty() } == true)
                    found += "an empty cost: write \"without paying its mana cost\" as withoutPaying"
                if ((type == "additional-cost" || type == "alternative-cost") && element["keyword"] != null)
                    found += "a keyword's cost comes from its keyword ability; write the keyword, not the cost"
                if (type == "put-counters" && element.boolean("distributed") && element.typeOf("objects") == "target")
                    found += "counters divided among targets are divided on casting: use the target slot's divided amount (CR 601.2d)"
                // bng: "Starting with you, each player separates …": only choices, a player making all of theirs before the next one chooses (CR 101.4)
                val choosesInTurn = type == "for-each" && element["startingWith"].let { it != null && it !is kotlinx.serialization.json.JsonNull } &&
                    (element["steps"] as? JsonArray).orEmpty().all { (it as? JsonObject)?.typeName() == "choose" }
                if (type == "for-each" && element.typeOf("each") == "players" && !element.boolean("together") && !choosesInTurn)
                    found += "\"each player/opponent [does]\" happens together (CR 101.4, 608.2e): set together"
                if (type in setOf("static", "triggered") && element.typeOf("label") in setOf("exhaust", "boast", "power-up"))
                    found += "the ${element.typeOf("label")} label belongs on an activated ability"
                // rna: "the next time target creature adapts this turn, it adapts as though …" is used up by that adapt (CR 701.46a); rna chunk
                // 07b: "that player skips their next untap step" by the step it skips (CR 614.10a)
                if (type == "apply" && element["uses"] != null && (element["mechanics"] as? JsonArray).orEmpty()
                        .none { (it as? JsonObject)?.typeName() in setOf("replacement", "prevention", "adapts-as-though-no-counters", "skip-step", "skip-combat-phase") })
                    found += "uses counts down a replacement or prevention shield; \"the next spell\" is Affected.NextSpells"
                if (type == "exists" && (element.int("atLeast") ?: 1) > 1 && controlledByOpponents(element["filter"]))
                    found += "\"an opponent controls N or more\" is per opponent: PlayerExists(Where(…)) (CR 102.3)"
                if (type == "discard" && element.typeOf("count") == "hand-size")
                    found += "\"discard your hand\" is Discard(objects = the cards in that hand)"
                if (type == "choose" && "filter" in element && element.typeOf("count") == "hand-size")
                    found += "\"discard your hand\" as a cost is CostObjects.These(the cards in your hand)"
                if (type == "difference" && (element["from"] as? JsonObject)?.let { it.typeName() == "fixed" && it.int("value") == 0 } == true)
                    found += "−X is Times(X, -1)"
                if (type == "color" && element.typeOf("color") == "of")
                    found += "\"shares a colour with\" is ObjectFilter.Shares; ColorRef.Of is for mana and colour-setting"
                if (type == "for-each" && element.typeOf("each") == "players") {
                    val body = (element["steps"] as? JsonArray).orEmpty()
                    // blb chunk 11: a loop whose one effect also uses that player elsewhere (an amount counted per player,
                    // "equal to the number of nonbasic lands that player controls") stays a loop
                    val bind = (element["bind"] as? JsonPrimitive)?.content
                    val uses = bind?.let { b -> Regex(""""name":"${Regex.escape(b)}"""").findAll(body.toString()).count() } ?: 0
                    // hob chunk 03: a keyword action has no players to give ("its controller amasses Goblins X"): it stays a loop
                    val action = ((body.getOrNull(0) as? JsonObject)?.get("effect") as? JsonObject)?.typeName() == "keyword-action"
                    // tdm chunk 02: a token attacking that player ("for each opponent, create a token … attacking that opponent") has one
                    // attack target each: it stays a loop
                    val effect = (body.getOrNull(0) as? JsonObject)?.get("effect") as? JsonObject
                    val attacksThem = effect?.typeName() == "create-token" && bind != null && effect["attacking"].toString().contains("\"$bind\"")
                    // vow chunk 05: a lasting effect naming that player ("that creature's controller may play that card until end of turn")
                    // keeps the player found as it resolves (CR 608.2h, 611.2c): it stays a loop
                    val lastingForThem = effect?.typeName() == "apply" && uses >= 1
                    if (body.size == 1 && (body[0] as? JsonObject)?.typeName() == "do" && uses <= 1 && !action && !attacksThem && !lastingForThem)
                        found += "a single effect for each player: give the effect the players (one event); loops are for several steps"
                }
                if (type == "each" && (element["filter"] as? JsonObject)?.typeName() == "is")
                    found += "objects narrowed from a reference are Objects.Where (Each looks at the battlefield)"
                if (type == "may") (element["steps"] as? JsonArray)?.firstOrNull()?.let { first ->
                    val choose = (first as? JsonObject)?.takeIf { it.typeName() == "choose" }
                    val choice = choose?.get("choice") as? JsonObject
                    // only when the one who may is the one who chooses: "you may have target opponent sacrifice a creature" is May (CR 608.2d)
                    if (choice?.typeName() == "objects" && choice.fixed("min") == 1 && choice.fixed("max") == 1 && choose["chooser"] == element["player"])
                        found += "\"you may choose one\" is a choice of zero or one, not May"
                }
                if (type == "pay" && element.string("bind") == null)
                    found += "a Pay that nothing reads is a May; give it a bind for \"if you do\""
                // mh3 chunk 17: a count of cards bound earlier ("draw cards …, then discard that many") is a number, not the hand
                // ala chunk 01: so is a count of objects remembered ("discards a card for each creature it devoured", CR 702.82b)
                if (type == "discard" && element.typeOf("count") == "count" &&
                    ((element["count"] as? JsonObject)?.typeOf("objects") !in setOf("bound", "remembered")))
                    found += "\"discard your hand\" is Discard(objects = the cards in that hand)"
                if (type == "cast" && "objects" in element && element.boolean("withoutPaying") && element["cost"] != null)
                    found += "cast either without paying or for a cost, not both"
                if (type == "sacrifice" && "what" in element && element.typeOf("what") == "self" && element["preBind"] != null)
                    found += "the sacrificed source is Objects.Self (its last known information, CR 113.7a)"
                if (type == "modify" && element.typeOf("modification") == "destination")
                    found += "\"if it would enter, … instead\" is a replacement's instead, not an \"as enters\" modification"
                if (type == "delayed-trigger" && element.boolean("repeats") && element["duration"] == null)
                    found += "a repeating delayed trigger needs a duration"
                if (type == "as-long-as") (element["condition"] as? JsonObject)?.let { c ->
                    // fra: an effect on other objects lasting while this one stays in a zone ("until this card is cast from exile")
                    val onOthers = (affected as? JsonObject)?.get("objects")?.let { it != c["objects"] } == true
                    if (!onOthers && c.typeName() == "object-is" && c.typeOf("objects") in setOf("bound", "target") && c.typeOf("filter") == "in-zone")
                        found += "\"for as long as it remains there\" is Indefinitely: it is a new object once it leaves (CR 400.7)"
                }
                if (type == "if") {
                    fun damage(branch: JsonElement?) = ((branch as? JsonArray)?.singleOrNull() as? JsonObject)?.takeIf { it.typeName() == "do" }
                        ?.get("effect") as? JsonObject
                    val a = damage(element["then"]); val b = damage(element["otherwise"])
                    if (a?.typeName() == "damage" && b?.typeName() == "damage" && JsonObject(a - "cantBePrevented") == JsonObject(b - "cantBePrevented"))
                        found += "conditional \"the damage can't be prevented\" is a static DamageCantBePrevented with that condition"
                }
                if (type == "objects" && "filter" in element && "min" in element) {
                    val min = element.fixed("min"); val max = element.fixed("max")
                    if (min != null && max != null) checkCounts("choice", min, max, found)
                    // blb gaps: one object per value matters only when several may be chosen, and "distinct" is stricter
                    if (element["onePer"] != null && (max == 1 || element["distinct"] != null))
                        found += "one object per value needs a choice of several and no distinct (which already allows one of each)"
                }
                if (type == "replacement" && element["instead"] == null && element["modify"] == null)
                    found += "a replacement that neither replaces nor modifies the event"
                if (type == "static") checkStatic(element, found)
                if (type == null && element["options"] is JsonArray) {
                    val options = (element["options"] as JsonArray).size
                    val min = element.int("min") ?: 1
                    val max = element.int("max") ?: 1
                    checkCounts("modes", min, max, found)
                    if (!element.boolean("repeatable") && max > options) found += "modes: maximum $max is more than the $options options"
                }
                if ("what" in element && type == null) {
                    // Null max means any number; a computed value isn't checked.
                    val min = if ("min" in element) element.fixed("min") else 1
                    val max = if ("max" in element) element.fixed("max") else 1
                    if (min != null && max != null) checkCounts("target slot", min, max, found)
                }
                // Mechanic lists: "mechanics" (static abilities, ApplyMechanics) and "spellGets" (mana riders).
                element.forEach { (key, value) -> walk(value, key == "mechanics" || key == "spellGets", found, if (type == "apply") element["affects"] else affected) }
            }
            is JsonPrimitive -> Unit
        }
    }

    private fun checkStatic(ability: JsonObject, found: MutableList<String>) {
        val mechanics = (ability["mechanics"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.typeName() }
        val ownObject = ability["affects"] == selfAffected
        if (!ownObject && mechanics.any { it in eventScoped })
            found += "event-scoped mechanics carry their own scope; the static ability's affects stays Objects(Self)"
        if (ability.boolean("characteristicDefining") && (ability["condition"] != null || !ownObject))
            found += "a characteristic-defining ability affects only its own object and has no condition (CR 604.3a)"
    }

    /** The names the costs of keyword expansions make, by the keyword's JSON type name. */
    private val keywordCostNames = mapOf("web-slinging" to KeywordExpansions.WEB_SLINGING_RETURNED, "sneak" to KeywordExpansions.SNEAK_RETURNED,
        "casualty-x" to KeywordExpansions.CASUALTY_SACRIFICED)
        // stx chunk 08: and the one a card's own additional cost makes (named by that cost, visible as any cost name below)
        .also { check(it.values.toSet() + KeywordExpansions.ADDITIONAL_COST_SACRIFICED == KeywordExpansions.COST_NAMES) }

    private fun checkCounts(what: String, min: Int, max: Int, found: MutableList<String>) {
        if (min > max) found += "$what: minimum $min is more than maximum $max"
    }

    private fun checkFace(face: JsonObject, found: MutableList<String>) {
        val name = face.string("name")
        val abilities = (face["abilities"] as? JsonArray).orEmpty().map { it.jsonObject }
        val subtypes = (face["subtypes"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.string("name") ?: (it as? JsonPrimitive)?.content }
        // Names made by the card's additional and alternative costs are visible to its spell (they share the Stack item).
        val costNames = mutableSetOf<String>()
        abilities.filter { it.typeName() == "static" }.forEach { static ->
            (static["mechanics"] as? JsonArray).orEmpty().filter { (it as? JsonObject)?.typeName() in setOf("additional-cost", "alternative-cost") }
                .forEach { collectNames(it, costNames) }
        }
        // spm: the names a keyword's alternative cost makes ("the returned creature" of web-slinging, sneak)
        abilities.forEach { a -> keywordCostNames[a.typeName()]?.let { costNames += it } }
        fun check(ability: JsonObject, extra: Set<String>, extraSlots: Set<String> = emptySet(), extraAnnounced: Set<String> = emptySet()) {
            val scope = Scope()
            scope.named += extra
            scope.slots += extraSlots
            scope.announced += extraAnnounced
            scope.visit(ability, root = true)
            (scope.usedNames - scope.named).forEach { found += "$name: \"$it\" is used but never named in its ability" }
            (scope.usedSlots - scope.slots).forEach { found += "$name: target slot \"$it\" is used but not declared in its ability" }
            (scope.usedAnnounced - scope.announced).forEach { found += "$name: \"$it\" is used but never announced" }
            if (scope.usesDividedShare && scope.dividedSlots.isEmpty()) found += "$name: a divided share is read without a divided target slot"
            if (scope.usesCastX && ability.typeName() == "spell") found += "$name: inside the spell's own instructions X is Announced"
            if (scope.usesAffected && ability.typeName() != "static") found += "$name: \"the affected object/player\" outside a static ability or effect"
            // one fixes: a declared target nothing reads (CR 115.1a, c, d)
            unusedSlots(ability).forEach { found += "$name: target slot \"$it\" is declared but nothing in its ability reads it" }
            scope.recipientUses.forEach { (slot, halves, byTarget) ->
                val either = slot in scope.eitherSlots
                if (byTarget && !either) found += "$name: Recipients(target = \"$slot\") is for \"any target\" slots; name the objects or players"
                if (!byTarget && either) found += "$name: \"any target\" slot \"$slot\" must be read whole with Recipients(target = …)"
            }
            // Abilities granted by this one see its names, frozen when the effect is created (D37).
            scope.nested.forEach { check(it, scope.named + extra) }
            if (ability.typeName() == "triggered" && (ability["trigger"] as? JsonObject)?.typeName() == "chapter" && "Saga" !in subtypes)
                found += "$name: chapter abilities belong to Sagas"
        }
        // Targets are chosen before costs are determined (CR 601.2c, 601.2f): the card's costs see the spell's slots.
        val spellSlots = mutableSetOf<String>()
        val spellAnnounced = abilities.filter { it.typeName() == "spell" }.flatMap { spell ->
            ((spell["instructions"] as? JsonObject)?.get("announced") as? JsonArray).orEmpty().map { it.jsonPrimitive.content } }.toSet()
        abilities.filter { it.typeName() == "spell" }.forEach { spell -> visitAll(spell) { o ->
            if (o.typeName() == null && "what" in o) o.string("name")?.let { spellSlots += it } } }
        // tla: an Aura spell targets through its enchant keyword (CR 303.4a)
        if (abilities.any { it.typeName() == "enchant" }) spellSlots += Keyword.Enchant.SLOT
        // A cost reduction of the spell is applied after its targets are chosen too ("costs {3} less if it targets a tapped
        // creature", CR 601.2f).
        // vow chunk 04: an alternative cost with {X} in it ("Cleave {X}{R}{W}") has X announced as the spell is cast for it (CR 107.3, 601.2b)
        val alternativeX = abilities.any { a ->
            val ability = runCatching { json.decodeFromJsonElement(Ability.serializer(), a) }.getOrNull()
            // khm chunk 01: a foretell cost with {X} ("Foretell {X}{X}{W}") is paid as an alternative cost (CR 702.143a, 601.2b)
            // soi chunk 04: so is a madness or miracle cost with {X} ("Madness {X}{R}"), by the effect of its own triggered ability (CR 702.35a-b, 702.94a, 107.3a)
            ((ability is Keyword.Foretell || ability is Keyword.Madness || ability is Keyword.Miracle) &&
                (ability as HasCost).cost.parts.any { p -> p is CostPart.Mana && p.cost.symbols.any { it is ManaSymbol.Variable } }) ||
            ((ability as? Keyword)?.let { KeywordExpansions.expand(it) } ?: listOfNotNull(ability)).any { e ->
                e is Ability.Static && e.mechanics.any { m -> m is Mechanic.AlternativeCost &&
                    m.cost.parts.any { p -> p is CostPart.Mana && p.cost.symbols.any { it is ManaSymbol.Variable } } }
            }
        }
        fun isCostStatic(a: JsonObject) = a.typeName() == "static" && (a["mechanics"] as? JsonArray).orEmpty()
            .any { (it as? JsonObject)?.typeName() in setOf("additional-cost", "alternative-cost", "cost-change") }
        abilities.forEach { ability ->
            when {
                ability.typeName() == "spell" -> check(ability, costNames, extraAnnounced = if (alternativeX) setOf("X") else emptySet())
                // sos: "As an additional cost to cast this spell, pay X life." reads the X announced for the spell (CR 601.2b)
                isCostStatic(ability) -> check(ability, costNames, spellSlots, spellAnnounced)
                // fra: an equip ability's cost change reads the creature it targets, the slot its expansion declares (CR 702.6a)
                ability.typeName() == "equip" -> check(ability, costNames, setOf("creature"))
                // The Stack item holds the cost names: a cost reduction can read them ("for each card exiled this way").
                else -> check(ability, costNames)
            }
            // war fixes: an event's player in the card's own spell or activated ability, which has no event (CR 603.2, 608.2c); an ability a
            // triggered ability grants may keep its event's player (the names frozen when granted)
            if (ability.typeName() in setOf("spell", "activated") && readsEventPlayer(ability))
                found += "$name: \"that player\" is an event's player in an ability with no event"
        }
    }

    /** Names, slots and references in one ability; granted abilities and token faces are collected as their own scopes. */
    private class Scope {
        val named = mutableSetOf<String>()
        val slots = mutableSetOf<String>()
        val dividedSlots = mutableSetOf<String>()
        val announced = mutableSetOf<String>()
        val usedNames = mutableSetOf<String>()
        val usedSlots = mutableSetOf<String>()
        val usedAnnounced = mutableSetOf<String>()
        var usesDividedShare = false
        var usesAffected = false
        var usesCastX = false
        val nested = mutableListOf<JsonObject>()
        val eitherSlots = mutableSetOf<String>()
        /** Recipients naming a target slot: slot, uses objects, uses players, written with `target`. */
        val recipientUses = mutableListOf<Triple<String, Pair<Boolean, Boolean>, Boolean>>()

        fun visit(element: JsonElement, root: Boolean = false, inMechanics: Boolean = false) {
            when (element) {
                is JsonArray -> element.forEach { visit(it, inMechanics = inMechanics) }
                is JsonObject -> {
                    nameKeys.forEach { key -> element.string(key)?.let { named += it } }
                    // snc: a move's whenReturned names the returned objects (Effect.Move.whenReturned)
                    if (element.typeName() == "move" && "whenReturned" in element) named += "returned"
                    // neo chunk 05: an exile cost's kept cards are named by its key for the ability too, several exile parts adding up there
                    // ("Exile this Vehicle and four other …", CR 607.2a)
                    if (element.typeName() == "exile" && "what" in element && "from" in element) element.string("remember")?.let { named += it }
                    if (element.typeName() == null && "what" in element) element.string("name")?.let {
                        slots += it
                        if (element["divided"] != null) dividedSlots += it
                        if (element.typeOf("what") == "either") eitherSlots += it
                    }
                    if (element.typeName() == null && ("objects" in element || "players" in element || "target" in element) && "what" !in element) {
                        val objectSlot = (element["objects"] as? JsonObject)?.takeIf { it.typeName() == "target" }?.string("slot")
                        val playerSlot = (element["players"] as? JsonObject)?.takeIf { it.typeName() == "target" }?.string("slot")
                        element.string("target")?.let { recipientUses += Triple(it, true to true, true) }
                        (objectSlot ?: playerSlot)?.let { recipientUses += Triple(it, (objectSlot != null) to (playerSlot != null), false) }
                    }
                    (element["announced"] as? JsonArray)?.forEach { announced += it.jsonPrimitive.content }
                    // An X nothing defines in a cost paid on resolution ("you may pay {X}. If you do, you gain X life") is chosen as it is
                    // paid, and the rest of the resolution reads it as X (CR 107.3f, 118.12)
                    if (element.typeName() == "pay") visitAll(element["cost"] ?: JsonArray(emptyList())) { part ->
                        if (part.typeName() == "mana" && "x" !in part && part.string("cost")?.contains("{X}") == true) announced += "X"
                        // rix sweep: also as an amount of something else ("you may pay X life", "sacrifice X lands")
                        listOf("amount", "count").mapNotNull { part[it] as? JsonObject }.filter { it.typeName() == "announced" }.forEach { announced += it.string("name") ?: "X" }
                    }
                    when (element.typeName()) {
                        "bound", "excess", "did", "could-not", "won-flip", "non-empty", "chose", "chosen", "chosen-name", "searched" ->
                            element.string("name")?.let { usedNames += it }
                        "targets-legal" -> (element["slots"] as? JsonArray)?.forEach { usedSlots += it.jsonPrimitive.content }
                        "cast-x" -> if (element["of"] == null) usesCastX = true
                        "target" -> element.string("slot")?.let { usedSlots += it }
                        "announced" -> usedAnnounced += element.string("name") ?: "X"
                        "divided-share" -> usesDividedShare = true
                        "affected" -> if (!inMechanics) usesAffected = true
                    }
                    element.forEach { (key, value) ->
                        when {
                            // Abilities granted by this one, and a created token's abilities, are their own scopes.
                            key == "abilities" && !root -> (value as? JsonArray)?.forEach { (it as? JsonObject)?.let(nested::add) }
                            // grn chunk 04: what mana gives the spell it is spent on ([ManaProduction.spellGets]) are an effect's mechanics
                            // on that spell and the permanent it becomes, its affected objects (CR 106.6)
                            else -> visit(value, inMechanics = inMechanics || key == "mechanics" || key == "spellGets" ||
                                key == "condition" && element.typeName() == "static")
                        }
                    }
                }
                is JsonPrimitive -> Unit
            }
        }
    }

    private fun collectNames(element: JsonElement, into: MutableSet<String>) = visitAll(element) { obj ->
        nameKeys.forEach { key -> obj.string(key)?.let { into += it } }
    }

    private fun checkRoles(trigger: JsonElement?, parts: List<JsonElement>, found: MutableList<String>) {
        val events = ((trigger as? JsonObject)?.get("events") as? JsonArray)?.mapNotNull { it as? JsonObject } ?: return
        checkRoles(events, parts, found)
    }

    private fun checkRoles(events: List<JsonObject>, parts: List<JsonElement>, found: MutableList<String>) {
        // grn sweep: a role every event has: one an event lacks names nothing when that event triggers it ("Whenever a Detective you control
        // enters or is turned face up, put a +1/+1 counter on it": turning face up makes no new object, CR 603.2, 708.8)
        val allowed = events.map { rolesOf(it) }.reduceOrNull { a, b -> a intersect b }.orEmpty()
        val used = mutableSetOf<String>()
        fun visit(element: JsonElement) {
            when (element) {
                is JsonArray -> element.forEach(::visit)
                is JsonObject -> {
                    if (element.typeName() == "event") used += element.typeOf("role") ?: "object"
                    // A nested delayed trigger, or abilities granted here, have their own events.
                    if (element.typeName() == "delayed-trigger") return
                    // war chunk 03: so do a replacement's "instead" instructions, run with the event it replaces (CR 614.1a, 614.6): Feather's
                    // "exile that card instead … as it resolves", given to the spell its trigger saw cast, moves the replaced event's card.
                    // war sweep: and the rest of what reads that event: a replacement's condition (checked with the event as the trigger event)
                    // and linked "when … this way" trigger (CR 603.11), and a prevention's additional instructions (CR 615.5)
                    // ktk chunk 01: a replacement of the instructions themselves ([Instructions.replacements], CR 614.15) is written without its type
                    val untypedReplacement = "event" in element && ("instead" in element || "modify" in element || "whenApplied" in element)
                    val own = when (element.typeName() ?: "replacement".takeIf { untypedReplacement }) {
                        "replacement" -> setOf("instead", "whenApplied", "condition")
                        "prevention" -> setOf("additional")
                        else -> emptySet()
                    }
                    val replaced = if (own.isNotEmpty()) (element["event"] as? JsonObject)?.takeIf { it.typeName() != null } else null
                    if (replaced != null) own.forEach { key -> element[key]?.let { checkRoles(listOf(replaced), listOf(it), found) } }
                    element.forEach { (key, value) -> if (key != "abilities" && (replaced == null || key !in own)) visit(value) }
                }
                is JsonPrimitive -> Unit
            }
        }
        parts.forEach(::visit)
        (used - allowed).forEach { found += "event role \"$it\" is not part of the trigger's events $events" }
    }

    /** The filter limits to objects controlled by "an opponent" (the whole group of opponents). */
    private fun controlledByOpponents(filter: JsonElement?): Boolean {
        var hit = false
        if (filter != null) visitAll(filter) { o ->
            if (o.typeName() == "controlled-by" && (o["players"] as? JsonObject)?.typeName() == "opponent") hit = true
        }
        return hit
    }

    private fun visitShallow(element: JsonElement?, action: (JsonObject) -> Unit) {
        (element as? JsonArray)?.forEach { (it as? JsonObject)?.let(action) }
    }

    private fun visitAll(element: JsonElement, action: (JsonObject) -> Unit) {
        when (element) {
            is JsonArray -> element.forEach { visitAll(it, action) }
            is JsonObject -> { action(element); element.values.forEach { visitAll(it, action) } }
            is JsonPrimitive -> Unit
        }
    }

    private fun JsonObject.typeName(): String? = (this["type"] as? JsonPrimitive)?.content
    private fun JsonObject.typeOf(key: String): String? = (this[key] as? JsonObject)?.typeName()
    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.boolean(key: String): Boolean = (this[key] as? JsonPrimitive)?.content == "true"
    /** A [Value.Fixed] number under [key], or null when it is absent or computed. */
    private fun JsonObject.fixed(key: String): Int? =
        (this[key] as? JsonObject)?.takeIf { it.typeName() == "fixed" }?.let { (it["value"] as? JsonPrimitive)?.int }
}
