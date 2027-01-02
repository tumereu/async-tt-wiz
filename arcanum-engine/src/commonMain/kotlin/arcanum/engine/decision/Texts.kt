package arcanum.engine.decision

import arcanum.api.Ability
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Step
import arcanum.engine.view.AbilityInstance
import arcanum.engine.view.AbilityOrigin
import arcanum.engine.view.Characteristics

/**
 * Text for people in decisions (API review 3): what an ability says as printed (the parser keeps each ability's lines,
 * [Ability.Triggered.text] and the like, and each mode's line), the sentence of it a decision is about, and plain words
 * when there is no printed text (hand-made definitions). Never the engine's data as Kotlin text.
 */
internal object Texts {
    /** The text players read for [ability]: its printed text, a keyword's name ("Flying"), unparsed text as printed. */
    fun of(ability: Ability?): String? = when (ability) {
        is Ability.Spell -> ability.text
        is Ability.Activated -> ability.text
        is Ability.Triggered -> ability.text
        is Ability.Static -> ability.text
        is Ability.SpecialAction -> ability.text
        is Ability.Unparsed -> ability.text
        is Keyword -> ability.text
        else -> null
    }

    /** The text of [ability] with [origin] on an object with [characteristics]: its own, else the printed ability at
     * [origin], else the keyword whose expansion it is ("Prowess" for prowess's trigger, D23). */
    fun of(ability: Ability?, origin: AbilityOrigin?, characteristics: Characteristics?): String? {
        of(ability)?.let { return it }
        val abilities = characteristics?.abilities.orEmpty()
        fun at(o: AbilityOrigin?): String? = o?.let { wanted -> of(abilities.firstOrNull { it.origin == wanted }?.ability) }
        return at(origin) ?: (origin as? AbilityOrigin.Expansion)?.let { at(it.keyword) }
    }

    /**
     * The words of [creator] (the spell or ability creating a delayed triggered ability, CR 603.7a) that say the delayed
     * trigger with [trigger]: the sentence of its effect naming a step ("at the beginning of the next end step", "at end of combat") for a
     * step's trigger, else one saying "when", "whenever" or "the next time"; the whole effect when no sentence does. Its own trigger
     * condition (a triggered ability's "When …, ") and an activated ability's cost are left out. Of a modal one the [modes] chosen (their indexes) say it,
     * not another; of several sentences naming a step the one naming the trigger's. Null without printed text.
     */
    fun delayedTrigger(creator: Ability?, trigger: arcanum.api.Trigger, modes: List<Int> = emptyList()): String? {
        val printed = of(creator)?.trim()?.takeIf { it.isNotEmpty() && !isKeywordLine(it) } ?: return null
        val effect = creator?.let(::effectText) ?: printed
        val options = instructionsOf(creator)?.modes?.options.orEmpty()
        val chosen = modes.distinct().mapNotNull { options.getOrNull(it)?.text }.flatMap(::sentences)
        val other = options.mapNotNull { it.text }.flatMap(::sentences).toSet() - chosen.toSet()
        val all = (chosen + sentences(effect).filter { modes.isEmpty() || it !in other }).distinct()
        val begins = (trigger as? arcanum.api.Trigger.On)?.events.orEmpty().filterIsInstance<arcanum.api.EventPattern.StepBegins>()
        val step = begins.isNotEmpty()
        val found = all.firstOrNull { said -> STEP_WORDS.containsMatchIn(said) && begins.any { b -> STEP_NAMES[b.step]?.let { said.contains(it, ignoreCase = true) } == true } }
            ?: all.firstOrNull { (if (step) STEP_WORDS else EVENT_WORDS).containsMatchIn(it) }
            ?: all.firstOrNull { STEP_WORDS.containsMatchIn(it) || EVENT_WORDS.containsMatchIn(it) }
        return (found ?: effect).replaceFirstChar { it.uppercase() }.takeIf { it.isNotEmpty() }
    }

    /**
     * frf sweep: the words of the reflexive or linked trigger doing [made] (CR 603.12, 603.11) that [creator] says: its sentence "When you do, …" with those
     * after it that belong to it, when it is the last thing [creator] does. Of several such sentences the one in [made]'s place among [creator]'s
     * reflexive triggers. Null when no sentence begins with "When" once [creator]'s own trigger condition is left out.
     */
    fun reflexive(creator: Ability?, made: Instructions): String? {
        val instructions = instructionsOf(creator)
        val mode = instructions?.modes?.options?.firstOrNull { made in reflexives(it.instructions.steps) }
        val lines = (mode?.text ?: creator?.let(::effectText) ?: return null).lines().map(::sentences)
        val places = lines.flatMapIndexed { l, all -> all.indices.filter { REFLEXIVE.containsMatchIn(all[it]) }.map { l to it } }
        val own = reflexives(mode?.instructions?.steps ?: instructions?.steps.orEmpty())
        val at = (if (places.size == own.size) places.getOrNull(own.indexOf(made)) else places.firstOrNull { (l, i) -> DONE.containsMatchIn(lines[l][i]) })
            ?: places.firstOrNull() ?: return null
        val rest = lines[at.first].drop(at.second)
        val last = (own.isEmpty() || own.last() == made) && places.last() == at
        return (if (last) rest else rest.take(1)).joinToString(" ")
    }

    private val REFLEXIVE = Regex("^When(?:ever)?\\b", RegexOption.IGNORE_CASE)

    private val DONE = Regex("\\b(?:do|does|don't|doesn't|this way)\\b", RegexOption.IGNORE_CASE)

    /** What the reflexive triggers among [steps] and the steps inside them do, in printed order. */
    private fun reflexives(steps: List<Step>): List<Instructions> = steps.flatMap { s ->
        when (s) {
            is Step.Do -> listOfNotNull((s.effect as? Effect.ReflexiveTrigger)?.instructions)
            is Step.May -> reflexives(s.steps)
            is Step.Pay -> reflexives(s.steps)
            is Step.Simultaneously -> reflexives(s.steps)
            is Step.If -> reflexives(s.then) + reflexives(s.otherwise)
            is Step.ForEach -> reflexives(s.steps)
            is Step.Repeat -> reflexives(s.steps)
            is Step.RepeatWhile -> reflexives(s.steps)
            else -> emptyList()
        }
    }

    /** A triggered ability's own condition in front of its effect ("When this creature enters, "; an ability word before it). */
    private val OWN_CONDITION = Regex("^(?:[^—\\n]+ — )?(?:When|Whenever|At)\\b[^,]*,\\s*")
    /** A chapter ability's numbers ("I, II — "): what follows is all its effect, a delayed trigger's "Whenever …" too (CR 715.2b). */
    private val CHAPTER = Regex("^[IVX]+(?:, [IVX]+)* — ")
    private val STEP_NAMES = mapOf(arcanum.api.TurnStep.Upkeep to "upkeep", arcanum.api.TurnStep.Draw to "draw step", arcanum.api.TurnStep.End to "end step",
        arcanum.api.TurnStep.EndOfCombat to "end of combat", arcanum.api.TurnStep.Cleanup to "cleanup step", arcanum.api.TurnStep.Untap to "untap step")
    private val STEP_WORDS = Regex("\\bat the beginning of\\b|\\bat (?:this turn's next )?end of combat\\b", RegexOption.IGNORE_CASE)
    private val EVENT_WORDS = Regex("\\b(?:when|whenever|the next time)\\b", RegexOption.IGNORE_CASE)

    // ktk fixes, frf fixes
    /**
     * The words of what [cause] does (a spell or ability creating a replacement or prevention effect as it resolves, CR 614, 615) that say that effect: its
     * sentences about what "would" happen ("The next time target creature would deal damage this turn, prevent that damage."), else those saying "instead"
     * or "the next time", each with an "If you do, …" after it, else those saying how something enters, else all of them; of its chosen modes if it is
     * modal, without a triggered ability's own condition or an activated ability's cost. Null without printed text.
     */
    fun replacement(cause: arcanum.engine.action.Cause): String? {
        val ability = cause.words
        val options = instructionsOf(ability)?.modes?.options.orEmpty()
        val chosen = cause.item?.modes.orEmpty().distinct().mapNotNull { options.getOrNull(it)?.text }.flatMap(::sentences)
        val other = options.mapNotNull { it.text }.flatMap(::sentences).toSet() - chosen.toSet()
        val all = (chosen + sentences(ability?.let(::effectText) ?: return null)).distinct().filter { it !in other }
        fun saying(what: Regex) = all.filterIndexed { i, it -> what.containsMatchIn(it) || AFTER.containsMatchIn(it) && i > 0 && what.containsMatchIn(all[i - 1]) }
        val said = saying(WOULD).ifEmpty { saying(INSTEAD) }.ifEmpty { all.filter { ENTERS.containsMatchIn(it) } }.ifEmpty { chosen }.ifEmpty { all }
        return said.joinToString(" ") { it.replaceFirstChar(Char::uppercase) }.ifEmpty { null }
    }

    /** What [ability]'s printed text has it do: without its trigger condition or its cost. */
    private fun effectText(ability: Ability): String? = of(ability)?.trim()?.let { printed ->
        when (ability) {
            is Ability.Triggered -> CHAPTER.find(printed)?.let { printed.substring(it.value.length) } ?: printed.replaceFirst(OWN_CONDITION, "")
            is Ability.Activated -> printed.substringAfter(": ", printed)
            else -> printed
        }.trim()
    }?.takeIf { it.isNotEmpty() && !isKeywordLine(it) }

    private val WOULD = Regex("\\bwould\\b", RegexOption.IGNORE_CASE)
    private val INSTEAD = Regex("\\b(?:instead|the next time)\\b", RegexOption.IGNORE_CASE)
    private val AFTER = Regex("^(?:If|When) you do\\b", RegexOption.IGNORE_CASE)
    private val ENTERS = Regex("\\benters?\\b", RegexOption.IGNORE_CASE)

    /** The sentences of [text], one line or sentence each, a mode's bullet left out. */
    fun sentences(text: String): List<String> =
        text.lines().flatMap { line -> line.removePrefix("• ").split(Regex("""(?<=[.!?])\s+(?=[A-Z])""")) }
            .map { it.trim() }.filter { it.isNotEmpty() }

    val MAY = Regex("""\bmay\b""", RegexOption.IGNORE_CASE)

    // dka
    /** The words of an ability with [origin] among [abilities] that a keyword stands for, on an object that doesn't have the keyword: the keyword's line as its
     * object prints it ("Equip {2}", "Equip legendary creature {3}", "Equip {3}. This ability costs {1} less to activate for each other Equipment you control.",
     * "Crew 2. Activate only once each turn.", "Ward—Pay 2 life."). */
    fun lent(origin: AbilityOrigin, abilities: List<AbilityInstance>): String? {
        val keyword = (origin as? AbilityOrigin.Expansion)?.let { o -> abilities.firstOrNull { it.origin == o.keyword }?.ability as? Keyword } ?: return null
        val equip = keyword as? Keyword.Equip
        // CR 702.6d, 702.6e: what it may be attached to
        val name = if (equip?.planeswalker == true) "Equip planeswalker" else listOfNotNull(keyword.text, equip?.onto?.let(CostWords::noun)).joinToString(" ")
        val amount = (keyword as? arcanum.api.HasAmount)?.amount
        val named = listOfNotNull(name, amount?.toString()).joinToString(" ")
        val cost = (keyword as? arcanum.api.HasCost)?.cost
        val mana = cost?.let(CostWords::mana)
        val line = when {
            mana != null -> if (amount != null) "$named—$mana" else "$named $mana"
            else -> cost?.let(CostWords::printed)?.let { "$named—$it." } ?: named
        }
        val perTurn = equip?.perTurn ?: (keyword as? Keyword.Crew)?.perTurn
        // CR 601.2f, 602.5b: the sentences after it
        val more = listOfNotNull(equip?.costChange?.let(CostWords::equipChange), "Activate only once each turn.".takeIf { perTurn == 1 })
        return if (more.isEmpty()) line else (listOf(line.removeSuffix(".") + ".") + more).joinToString(" ")
    }

    /** dka: whether [text] is a keyword's line ("Myriad", "Ward—Pay 2 life.": what [lent] says of an ability another object lent) and not an ability's own words: it
     * names what the ability does and doesn't say it, so what is asked or made as the ability resolves says what it would for the object's own keyword. */
    private fun isKeywordLine(text: String): Boolean = ": " !in text && !TRIGGERS.containsMatchIn(text) && !MAY.containsMatchIn(text) &&
        arcanum.api.KeywordKind.all.any { kind -> text.startsWith(kind.text) && text.getOrNull(kind.text.length).let { it == null || it == ' ' || it == '—' } }

    private val TRIGGERS = Regex("\\b(?:When|Whenever|At)\\b")

    /** What [ability]'s text tells to do; null without text and for a keyword's line ("Myriad", of a trigger another object lent), which doesn't say it. */
    fun sentencesOf(ability: Ability?): String? = of(ability)?.takeIf { ('.' in it || MAY.containsMatchIn(it)) && !isKeywordLine(it) }

    /** Whether [step] is one of [ability]'s own optional steps, not one a keyword action expands into (discover's cast, CR 701.57a). */
    fun printedMay(ability: Ability?, step: Step): Boolean {
        val optional = instructionsOf(ability)?.let { optionalSteps(it) }.orEmpty()
        return optional.any { it === step } || step in optional
    }

    /**
     * The prompt of the "you may" [step] of [ability] (CR 608.2d): its sentence of the ability's text when the text has
     * one "may" sentence for each optional step, else the one whose "may" does what the step does ("you may cast …" of a cast), else the
     * whole text; plain words for what it does when there is no text.
     */
    fun may(ability: Ability?, step: Step): String {
        val text = sentencesOf(ability) ?: return "You may: ${describe(maySteps(step))}"
        val mays = sentences(text).filter { MAY.containsMatchIn(it) }
        val optional = instructionsOf(ability)?.let { optionalSteps(it) }.orEmpty()
        val index = optional.indexOfFirst { it === step }.takeIf { it >= 0 } ?: optional.indexOf(step)
        if (mays.size == optional.size && index >= 0) return mays[index]
        return mays.singleOrNull() ?: mays.singleOrNull { sentence -> MAY_DO.findAll(sentence).any { it.groupValues[1].lowercase() in verbs(step) } } ?: text
    }

    /** The word after "may" ("you may instead create …": create). */
    private val MAY_DO = Regex("""\bmay (?:(?:instead|also|then|still) )?([a-z]+)""", RegexOption.IGNORE_CASE)

    /** The printed verbs of what the optional [step] does. */
    private fun verbs(step: Step): Set<String> = maySteps(step).flatMap { s ->
        when (val effect = (s as? Step.Do)?.effect) {
            null -> emptyList()
            is Effect.Cast -> listOf("cast", "play")
            is Effect.CopySpell -> listOf("copy")
            is Effect.Move -> listOf("exile", "put", "return")
            is Effect.PutCounters -> listOf("put")
            is Effect.Draw -> listOf("draw")
            is Effect.Transform -> listOf("transform")
            is Effect.Sacrifice -> listOf("sacrifice")
            else -> emptyList()
        }
    }.toSet()

    private val PAY = Regex("""\bpay""", RegexOption.IGNORE_CASE)

    /** A sentence telling what follows a choice to pay ("If you do, …", "When you do, …", "If they don't, …"; aer chunk 02: "If you pay, …"; pcube sweep:
     * "If the player does, …"). */
    private val FOLLOW = Regex("""^(If|When)\s+(you|they|that player|the player)\s+(do|does|don't|doesn't|did|didn't|pay|pays)\b""")

    /** A triggered ability's trigger condition before its first comma ("When this creature enters, "). */
    private val CONDITION = Regex("""^(When|Whenever|At)\b[^,]*,\s+""")

    /**
     * The prompt of a cost paid on resolution (CR 118.12): the sentence of [ability]'s text that says "pay", else its
     * "may" sentence ("you may forage"), a triggered ability's trigger condition left out, followed by the sentences
     * that say what paying does ("If you do, put two +1/+1 counters on it."): "You may forage. If you do, put two +1/+1
     * counters on it." With no "pay", an "unless you [action]" sentence asks that action ("Discard an artifact card?").
     * [otherwise] when the text has none of these. Every sentence after the first "If you do" up to the next
     * choice belongs to what paying does ("If you do, create a 1/1 red Goblin creature token. It gains haste until end of turn.").
     */
    fun pay(ability: Ability?, otherwise: String): String {
        val all = sentences(of(ability) ?: return otherwise)
        if (all.none { PAY.containsMatchIn(it) }) all.firstNotNullOfOrNull { unless(it) }?.let { return it }
        val at = all.indexOfFirst { PAY.containsMatchIn(it) }.takeIf { it >= 0 }
            ?: all.indexOfFirst { MAY.containsMatchIn(it) }.takeIf { it >= 0 } ?: return otherwise
        val first = all[at].let { if (ability is Ability.Triggered) it.replace(CONDITION, "").replaceFirstChar(Char::uppercaseChar) else it }
        val rest = all.drop(at + 1)
        val follows = if (rest.firstOrNull()?.let { FOLLOW.containsMatchIn(it) } == true)
            listOf(rest.first()) + rest.drop(1).takeWhile { FOLLOW.containsMatchIn(it) || !(PAY.containsMatchIn(it) || MAY.containsMatchIn(it)) }
        else emptyList()
        return (listOf(first) + follows).joinToString(" ")
    }

    /** "… unless you discard an artifact card." / "… unless that player sacrifices a creature." (CR 118.12a). */
    private val UNLESS = Regex("""\bunless (you|they|that player|its controller|an opponent|any player) (\w+) ([^.;]+)""")

    /** Verbs of an "unless" condition rather than an action ("unless you control a Wizard", "unless you cast it"). */
    private val STATES = setOf("control", "controls", "have", "has", "had", "cast", "casts", "revealed", "did", "do", "does", "are", "is", "were", "attacked")

    /** The action of an "unless [player] [action]" sentence as a question, verb in plain form: "Discard an artifact card?". */
    private fun unless(sentence: String): String? {
        val m = UNLESS.find(sentence) ?: return null
        val (who, verb, rest) = m.destructured
        if (verb in STATES) return null
        val plain = if (who != "you" && who != "they" && verb.length > 3 && verb.endsWith("s")) verb.dropLast(1) else verb
        return "${plain.replaceFirstChar(Char::uppercaseChar)} $rest?"
    }

    /** The sentence of [ability]'s text that says [verb] ("search", "choose"), else [otherwise]. */
    fun sentence(ability: Ability?, verb: String, otherwise: String): String {
        val text = of(ability) ?: return otherwise
        val word = Regex("""\b$verb""", RegexOption.IGNORE_CASE)
        return sentences(text).firstOrNull { word.containsMatchIn(it) } ?: otherwise
    }

    /**
     * The sentence of [cause]'s text that says [verb], for a step it runs, a spell's or ability's as it resolves. A modal spell or ability (CR 700.2)
     * runs only its chosen modes ([StackItem.modes]): the sentence is looked for in their lines, then in the text's other
     * lines (what follows the modes); else, with one chosen mode, that mode's line ("Target opponent exiles an enchantment
     * they control."), else [otherwise]. Never the modal header ("Choose one —") or a mode not chosen (problem report PKSNR3).
     */
    fun sentence(cause: arcanum.engine.action.Cause, verb: String, otherwise: String): String {
        val item = cause.item ?: return sentence(cause.says, verb, otherwise)
        val ability = item.ability
        val options = instructionsOf(ability)?.modes?.options ?: return sentence(ability, verb, otherwise)
        val word = Regex("""\b$verb""", RegexOption.IGNORE_CASE)
        val chosen = item.modes.distinct().mapNotNull { options.getOrNull(it)?.text?.takeIf(String::isNotBlank) }
        chosen.flatMap(::sentences).firstOrNull { word.containsMatchIn(it) }?.let { return it }
        val modeLines = options.mapNotNull { it.text }.flatMap(::sentences).toSet()
        of(ability)?.let { text -> sentences(text).firstOrNull { it !in modeLines && !it.trimEnd().endsWith("—") && word.containsMatchIn(it) } }
            ?.let { return it }
        return chosen.singleOrNull()?.let { line -> sentences(line).joinToString(" ") } ?: otherwise
    }

    /** [labels] of a choice's options, those that read alike with their place ("sacrifice (1)", "sacrifice (2)"). */
    fun toldApart(labels: List<String>): List<String> = labels.mapIndexed { i, t -> if (labels.count { it == t } > 1) "$t (${i + 1})" else t }

    /** Whether [step] is optional: a "you may", or a cost paid by choice. */
    fun optional(step: Step): Boolean = step is Step.May || step is Step.Pay && !step.mandatory && step.cost == null

    private fun maySteps(step: Step): List<Step> = when (step) {
        is Step.May -> step.steps
        is Step.Pay -> step.steps
        else -> listOf(step)
    }

    fun instructionsOf(ability: Ability?): Instructions? = when (ability) {
        is Ability.Spell -> ability.instructions
        is Ability.Activated -> ability.instructions
        is Ability.Triggered -> ability.instructions
        is Ability.SpecialAction -> ability.instructions
        else -> null
    }

    /** The optional steps ("you may", a cost paid by choice) of [instructions], in printed order: modes first. */
    private fun optionalSteps(instructions: Instructions): List<Step> {
        val all = instructions.modes?.options.orEmpty().flatMap { it.instructions.steps } + instructions.steps + instructions.spliced.flatMap { it.steps }
        val found = mutableListOf<Step>()
        fun walk(s: Step) {
            if (optional(s)) found += s
            when (s) {
                is Step.May -> s.steps.forEach(::walk)
                is Step.Pay -> s.steps.forEach(::walk)
                is Step.Simultaneously -> s.steps.forEach(::walk)
                is Step.If -> { s.then.forEach(::walk); s.otherwise.forEach(::walk) }
                is Step.ForEach -> s.steps.forEach(::walk)
                is Step.Repeat -> s.steps.forEach(::walk)
                is Step.RepeatWhile -> s.steps.forEach(::walk)
                else -> {}
            }
        }
        all.forEach(::walk)
        return found
    }

    /** Plain words for what [steps] do, by kind ("copy spell; draw"), for definitions without printed text. */
    fun describe(steps: List<Step>): String = steps.joinToString("; ") { s ->
        when (s) {
            is Step.Do -> words(effectName(s.effect))
            is Step.Manual -> s.text
            else -> words(className(s) ?: "step")
        }
    }.ifEmpty { "do it" }

    private fun effectName(effect: Effect): String = className(effect) ?: "effect"

    /**
     * [value]'s class name without its outer classes ("Draw" for `Effect.Draw`), for texts only: a shrunk Android build
     * may name a nested class "Effect$Draw" where the JVM says "Draw". Never for ids, keys or answers: those write their
     * names out ([costName], [arcanum.engine.decision.Decision.kind]).
     */
    fun className(value: Any): String? = value::class.simpleName?.substringAfterLast('$')

    /**
     * A cost part's kind in words ("TapObjects"), written out because cost descriptions are choices a player answers
     * ([arcanum.engine.decision.Decision.ChooseOption]) and a device and a server must offer the same ones.
     */
    fun costName(part: CostPart): String = when (part) {
        is CostPart.Mana -> "Mana"
        CostPart.ItsManaCost -> "ItsManaCost"
        is CostPart.ItsManaCostLess -> "ItsManaCostLess"
        is CostPart.ManaCostOf -> "ManaCostOf"
        CostPart.TapSelf -> "TapSelf"
        CostPart.UntapSelf -> "UntapSelf"
        is CostPart.TapObjects -> "TapObjects"
        is CostPart.UntapObjects -> "UntapObjects"
        is CostPart.Sacrifice -> "Sacrifice"
        is CostPart.Discard -> "Discard"
        is CostPart.Exile -> "Exile"
        is CostPart.OneOf -> "OneOf"
        is CostPart.Repeated -> "Repeated"
        is CostPart.Action -> "Action"
        is CostPart.ReturnToHand -> "ReturnToHand"
        is CostPart.PutOnBottomOfLibrary -> "PutOnBottomOfLibrary"
        is CostPart.PutIntoGraveyard -> "PutIntoGraveyard"
        is CostPart.Reveal -> "Reveal"
        is CostPart.PayLife -> "PayLife"
        is CostPart.PayEnergy -> "PayEnergy"
        is CostPart.RemoveCounters -> "RemoveCounters"
        is CostPart.PutCounters -> "PutCounters"
        is CostPart.Loyalty -> "Loyalty"
        is CostPart.Mill -> "Mill"
        is CostPart.ChoosePlayer -> "ChoosePlayer"
        is CostPart.Choose -> "Choose"
        is CostPart.GetCounters -> "GetCounters"
        is CostPart.Waterbend -> "Waterbend"
        is CostPart.Manual -> "Manual"
        is CostPart.RevealChoice -> "RevealChoice"
    }

    /** aer chunk 01: the number chosen objects must add up to, in words, for a refusal about it: crew's and saddle's is power (CR 702.122a,
     * 702.171a), whatever each creature counts for. */
    fun property(property: arcanum.api.NumericProperty): String = when (property) {
        arcanum.api.NumericProperty.Power, arcanum.api.NumericProperty.BasePower, is arcanum.api.NumericProperty.PowerFor -> "power"
        arcanum.api.NumericProperty.Toughness -> "toughness"
        arcanum.api.NumericProperty.ManaValue -> "mana value"
        arcanum.api.NumericProperty.Loyalty -> "loyalty"
        // aer fixes: "remove two +1/+1 counters from among creatures you control"
        is arcanum.api.NumericProperty.Counters -> property.kind?.let { "${arcanum.engine.resolution.Effects.counterLabel(it)} counters" } ?: "counters"
        else -> "number"
    }

    /** "CopySpell" → "copy spell". */
    fun words(name: String): String = name.replace(Regex("([a-z])([A-Z])"), "$1 $2").lowercase()
}
