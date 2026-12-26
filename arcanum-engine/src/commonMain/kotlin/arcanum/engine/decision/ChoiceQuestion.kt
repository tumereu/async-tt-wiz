package arcanum.engine.decision

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Effect
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.query.Evaluator
import arcanum.engine.state.StackItem

/**
 * The question of a choice of objects made as a spell or ability resolves (CR 608.2c, 608.2d): the sentence of its text that asks for it ("That player
 * chooses one of those creatures.", "Put one of them into your hand and the rest on the bottom of your library in any order."), so the player reads
 * what the card says there, not another choice's words nor a bare "Choose".
 *
 * Only the part of the text the choice is in is read: its mode's line, or what stands outside the modes (CR 700.2). Its sentences that choose
 * objects go with its choices in printed order; when there aren't as many, those that pick objects in other words are counted too ("Return up to
 * two creature cards from your graveyard to your hand."), and of more sentences than choices those that fit the choice: where its objects are,
 * made on an "if" or not, one that may be declined.
 */
internal object ChoiceQuestion {
    /** The question of [step], a choice of objects [item] makes as it resolves. */
    fun of(item: StackItem?, step: Step.Choose): String = of(item?.ability, item?.modes.orEmpty(), step)

    /** The question of [step], a choice of objects made as [ability] resolves with its modes [modes] chosen; "Choose" when its text asks for none. */
    fun of(ability: Ability?, modes: List<Int>, step: Step.Choose): String = question(ability, modes, step) ?: "Choose"

    // cr 42
    /** The question of which cards to cast, the choice [effect] makes itself as [item] resolves ([Effect.Cast.upTo], [Effect.Cast.anyNumber]): "You may cast a
     * spell from among them without paying its mana cost." (CR 608.2g). For one that isn't a step of its own (a die's result) the first sentence that
     * allows a cast. */
    fun of(item: StackItem?, effect: Effect.Cast): String =
        question(item?.ability, item?.modes.orEmpty(), effect) ?: Texts.sentence(item, "may (?:cast|play)", "Choose a card to cast")

    /** The question of the choice [asks] makes, a [Step.Choose] or an [Effect.Cast]; null when the text asks for none. */
    private fun question(ability: Ability?, modes: List<Int>, asks: Any): String? {
        val instructions = Texts.instructionsOf(ability)
        val options = instructions?.modes?.options.orEmpty()
        val mode = modes.firstNotNullOfOrNull { options.getOrNull(it)?.takeIf { m -> asked(m.instructions.steps).any { a -> a.asks === asks } } }
        val modeLines = options.mapNotNull { it.text }.flatMap(Texts::sentences).toSet()
        val part = mode?.text?.let(Texts::sentences) ?: Texts.sentences(Texts.of(ability).orEmpty()).filter { it !in modeLines && !it.endsWith("—") }
        val asked = asked(mode?.instructions?.steps ?: instructions?.steps.orEmpty())
        val at = asked.indexOfFirst { it.asks === asks }.takeIf { it >= 0 } ?: asked.indexOfFirst { it.asks == asks }
        if (at < 0 && asks is Effect.Cast) return null
        return sentence(part, asked, at, modal = mode == null && options.isNotEmpty())?.let(::withoutSearch)
    }

    /** The question of a vote (CR 701.38) [ability]'s text calls for: "Vote for a nonland permanent you don't control."; for a voter other than
     * the text's "you" ([theirs]), "… they don't control.", "they" being that player ([Decision.ChooseObjects.they]). */
    fun vote(ability: Ability?, theirs: Boolean): String {
        val what = Texts.sentences(Texts.of(ability).orEmpty()).firstNotNullOfOrNull { VOTES_FOR.find(it) }?.groupValues?.get(1) ?: return "Vote"
        return "Vote for " + if (theirs) what.replace(YOUR, "their").replace(YOU, "they") else what
    }

    private val VOTES_FOR = Regex("""\bvotes? for (.+)""")
    private val YOU = Regex("""\byou\b""")
    private val YOUR = Regex("""\byour\b""")

    /** The sentence of [part] that asks for the choice at [at] among [asked]; [modal]: "Choose one." there chooses modes. */
    private fun sentence(part: List<String>, asked: List<Asked>, at: Int, modal: Boolean): String? {
        fun chooses(s: String) = CHOOSES.containsMatchIn(s) && !(modal && CHOOSES_MODES.containsMatchIn(s))
        val choosing = part.filter(::chooses)
        if (at >= 0 && choosing.size == asked.size) return choosing[at]
        val picking = part.filter { chooses(it) || picks(it) }
        if (picking.isEmpty()) return part.firstOrNull { Texts.MAY.containsMatchIn(it) } ?: part.singleOrNull()
        val own = asked.getOrNull(at) ?: return picking.first()
        if (picking.size == asked.size) return picking[at]
        var fit = picking
        for (words in listOfNotNull(CASTS.takeIf { own.casts }, own.where, CONDITION.takeIf { own.conditional }, Texts.MAY.takeIf { own.optional }))
            fit = fit.filter { words.containsMatchIn(it) }.ifEmpty { fit }
        if (own.optional && fit.none { Texts.MAY.containsMatchIn(it) }) fit = part.filter { Texts.MAY.containsMatchIn(it) }.ifEmpty { fit }
        return fit[asked.take(at).count { it.like(own) }.coerceAtMost(fit.lastIndex)]
    }

    /** Whether [sentence] picks objects without saying "choose". */
    private fun picks(sentence: String): Boolean = PICKS.containsMatchIn(NOT_PICKED.replace(sentence, ""))

    /** [sentence] without the library search in it, whose cards were found before or are found after: the part before it ("Sacrifice any number of lands
     * you control.") or the one that says where the found cards go ("Put one onto the battlefield tapped and the other into your hand, then
     * shuffle."); null when neither asks. */
    private fun withoutSearch(sentence: String): String? {
        if (!SEARCH.containsMatchIn(sentence)) return sentence
        val before = THEN_SEARCH.find(sentence)?.let { sentence.substring(0, it.range.first) }
        if (before != null && picks(before)) return "$before."
        return PUTS_FOUND.find(sentence)?.groupValues?.get(1)?.replaceFirstChar { it.uppercase() }
    }

    /** A choice of objects among an ability's steps whose words are the text's own, which [asks] makes, a [Step.Choose] or (cr 42) an [Effect.Cast]:
     * whether it may be declined ("you may", none of them) and is made on an "if", and what a sentence about it speaks of ([where]): objects already
     * in hand ("one of them", "milled this way"; no [filter]) or their zone. */
    private class Asked(val asks: Any, filter: ObjectFilter?, val optional: Boolean, val conditional: Boolean) {
        val where: Regex? = if (filter == null) AMONG else ZONES[zone(filter)]
        val casts: Boolean get() = asks is Effect.Cast

        fun like(other: Asked) = where === other.where && optional == other.optional && conditional == other.conditional && casts == other.casts

        /** The hand, graveyard or exile the objects are in; null for anywhere else, or several of these. */
        private fun zone(filter: ObjectFilter): Zone? = Evaluator.zonesIn(filter).filter { it in ZONES }.singleOrNull()
    }

    /** The choices of objects among [steps] and the steps inside them, in printed order. */
    private fun asked(steps: List<Step>, may: Boolean = false, on: Boolean = false): List<Asked> = steps.flatMap { s ->
        val inside = may || Texts.optional(s)
        when (s) {
            is Step.Choose -> {
                val objects = s.choice as? Choice.Objects
                if (objects == null || s.text != null || s.atRandom) emptyList()
                else listOf(Asked(s, objects.filter.takeIf { objects.from == null }, optional = may || objects.min == Value.Fixed(0), conditional = on))
            }
            // cr 42: which of several cards to cast ("You may cast one of those two cards"), or none of them
            is Step.Do -> {
                val cast = s.effect as? Effect.Cast
                if (cast == null || cast.upTo == null && !cast.anyNumber) emptyList()
                else listOf(Asked(cast, (cast.objects as? Objects.Each)?.filter, optional = true, conditional = on))
            }
            is Step.If -> asked(s.then, may, on = true) + asked(s.otherwise, may, on = true)
            is Step.May -> asked(s.steps, inside, on)
            is Step.Pay -> asked(s.steps, inside, on)
            is Step.Simultaneously -> asked(s.steps, may, on)
            is Step.ForEach -> asked(s.steps, may, on)
            is Step.Repeat -> asked(s.steps, may, on)
            is Step.RepeatWhile -> asked(s.steps, may, on)
            else -> emptyList()
        }
    }

    /** "Choose a creature you control", "chooses two of those cards", "choose from it a nonland card". Not of targets, chosen before (CR 601.2c), nor
     * of modes, a colour, a type, a name, a number, a player, a counter or a pile. */
    private val CHOOSES = Regex("""\bchooses? (?:and \w+ )?(?:from |the permanents |(?:up to )?""" +
        """(?:any number of|a number of|that many|another|an?|one|two|three|four|five|six|x)\b(?! or more\b| instead\b| and\b| if\b|\s*[—)]|""" +
        """(?: (?:other|additional|new|basic|nonbasic|nonland|nonartifact,|creature|artifact|land|card|permanent|counters?|of|those|the|them|\{P\}|worth))* """ +
        """(?:targets?|colou?rs?|types?|names?|numbers?|players?|opponents?|counters?|kinds?|modes?|costs?|chapters?|piles?)\b))""", RegexOption.IGNORE_CASE)

    /** "Choose one.": modes, on a spell or ability that has them. */
    private val CHOOSES_MODES = Regex("""\bchooses? (?:one|two|three|x)\.""", RegexOption.IGNORE_CASE)

    /** "a creature card", "up to two other lands", "an Elf", "one of them", "from among", "put one into": some objects. */
    private val PICKS = Regex("""\b(?:[Aa]ny number of|a number of|up to \w+|that many|[Aa]nother|half the|[Aa]n?|[Oo]ne|two|three|four|five|six|X|thirteen)""" +
        """(?: (?!(?:of|that|with|from|on|to|until|copy|counters?|targets?|this|it|its)\b|\S*[\dX]/)[\w/,’'+-]+){0,8} """ +
        """(?:cards?|creatures?|artifacts?|enchantments?|lands?|permanents?|planeswalkers?|battles?|spells?|sources?|copies|tokens?|[A-Z][a-z][\w-]*)\b""" +
        """|\b(?:[Oo]ne|two|three|four|five|X|up to \w+|any number|either|that many|another) of (?:them|those|these|the)\b|\bfrom among\b""" +
        """|\b[Pp]uts? (?:up to )?(?:one|two|three) (?:into|onto|on|back)\b|\b[Ee]xiles? cards\b""")

    /** Objects a sentence names without anyone picking them: an activation cost, reminder text, conditions and amounts, cards drawn, milled, discarded, looked
     * at, searched for, revealed or exiled from the top or at random, targets chosen before, tokens created, what something is or becomes. */
    private val NOT_PICKED = Regex("""^[^:"]*: |\([^)]*(?:\)|$)""" +
        """|\b(?:[Ii]f|[Uu]nless|as long as|where|[Ff]or each|equal to|[Ww]hen|[Ww]henever|[Aa]t the beginning of)\b[^,.:]*""" +
        """|\b(?:[Dd]raws?|[Mm]ills?|[Ss]earch(?:es)?|[Ll]ooks? at)\b[^,.:]*?(?=,|\.|:| then\b| and\b|$)""" +
        """|\b[Dd]iscards?\b(?! any number| up to)[^,.:]*?(?=,|\.|:| then\b| and\b|$)|\b[Cc]hooses?\b[^,.:]*|\b[Cc]reates?\b[^,.:]*?\btokens?\b""" +
        """|\b(?:[Rr]eveals?|[Ee]xiles?) (?:the top\b|[^,.:]*\bfrom the top of\b)[^,.:]*?(?=,|\.|:| then\b| and\b|$)|[^,.:|]*\bat random\b[^,.:]*""" +
        """|\b(?:[Ii]t's|is|are|becomes?)\b(?! a copy\b)[^,.:]*|\bas a sorcery\b""")

    /** Said of objects the text already has in hand. */
    private val AMONG = Regex("""\bof (?:them|those|these|the)\b|\bamong\b|\bthis way\b|\bexiled with\b|\b[Pp]uts? (?:up to )?(?:one|two|three) (?:into|onto|on|back)\b""")
    private val ZONES = mapOf<Zone, Regex>(Zone.Hand to Regex("""\b[Hh]ands?\b"""), Zone.Graveyard to Regex("""\b[Gg]raveyards?\b"""), Zone.Exile to Regex("""\b[Ee]xiled?\b"""))
    private val CONDITION = Regex("""^(?:Then )?(?:[Ii]f|Otherwise)\b""")
    private val CASTS = Regex("""\bmay (?:cast|play)\b""", RegexOption.IGNORE_CASE)
    private val SEARCH = Regex("""\bsearch\b""", RegexOption.IGNORE_CASE)
    private val THEN_SEARCH = Regex(""",? then search\b""")
    private val PUTS_FOUND = Regex(""", (puts? (?:up to )?(?:one|two|three)\b.*)""")
}
