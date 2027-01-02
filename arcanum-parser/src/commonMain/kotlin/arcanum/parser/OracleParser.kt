package arcanum.parser

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.FaceDefinition
import arcanum.api.HasAmount
import arcanum.api.HasCost
import arcanum.api.Keyword
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.ManaCost
import arcanum.api.Objects

/**
 * Parses one card face's oracle text into a [FaceDefinition]. Reads only the text (no card-data keyword lists), so it
 * works on any card, including custom ones. What it can't read is kept as [Ability.Unparsed], never guessed.
 *
 * Understood: keyword lines for the keywords in [KeywordSyntax.all], and the sentence wordings in [Sentences] (the
 * cube chunk tests list them). Reminder text in parentheses is ignored. An instant or sorcery with any unread line keeps
 * all its spell text unparsed (CR 608.2b).
 */
object OracleParser {
    /**
     * The parser's output version. Bump it with every change that changes what the parser returns for any card (a
     * wording newly read, a definition shaped differently, a fix), so stored definitions made by an older parser are
     * parsed again.
     */
    const val VERSION: Int = 452
    /**
     * Every subtype the pinned Comprehensive Rules list (CR 205.3g–m, 205.3q), as the parser reads them: what a host
     * offers when a player chooses a subtype from no given list (CR 205.3m: "choose a creature type" may name any creature
     * type, whether or not an object in the game has it). Not a parse result: it doesn't change [VERSION].
     */
    val subtypes: Set<String> get() = RulesWords.subtypes

    /** Parses a whole face: its printed characteristics and its rules text. */
    fun parse(printed: OracleCard): FaceDefinition = parse(printed, linkedExile = false)

    /** [parse], where [linkedExile] says another face of the same object refers to cards "exiled with" it (CR 607.1b). */
    private fun parse(printed: OracleCard, linkedExile: Boolean): FaceDefinition {
        val card = printed.copy(text = joinBrokenReminders(printed.text))
        val face = characteristics(card)
        // CR 309.4: a dungeon card's text is its rooms
        if (arcanum.api.CardType.Dungeon in face.types) {
            val self = selfNames(card.name, face)
            MechanicWordings.rooms(card.text) { Sentences(self, true).instructions(it) }?.let { d ->
                return face.copy(rooms = d.rooms, abilities = listOfNotNull(d.only))
            }
            return face.copy(abilities = listOf(Ability.Unparsed(card.text)))
        }
        val isSpell = face.types.any { it == arcanum.api.CardType.Instant || it == arcanum.api.CardType.Sorcery }
        // mh3 chunk 06: a bestow card calls itself "this Aura" (it is one when cast bestowed, CR 702.103b)
        val self = selfNames(card.name, face).let { names -> if (BESTOW_LINE.containsMatchIn(card.text)) names + "this Aura" else names }
        var abilities = abilities(card.text, self, isSpell, linkedElsewhere = linkedExile,
            // rix sweep, CR 107.3m: an X chosen as the spell was cast, in its mana cost or another cost it may be cast with
            castWithX = face.manaCost?.symbols?.any { it is arcanum.api.ManaSymbol.Variable } == true || Rix.CASTING_COST_X.containsMatchIn(card.text))
        val hasX = face.manaCost?.symbols?.any { it is arcanum.api.ManaSymbol.Variable } == true ||
            // ecl chunk 13: "As an additional cost to cast this spell, blight X." (X announced as it is cast, CR 601.2b)
            abilities.any { a -> a is Ability.Static && a.mechanics.any { it is arcanum.api.Mechanic.XAtMost } } ||
            // sos chunk 08, tla chunk 01, isd chunk 10: "As an additional cost to cast this spell, pay X life | waterbend {X} | exile X cards from your
            // graveyard." (X announced as it is cast, CR 601.2b, 107.3a); not "collect evidence X, where X is …" (defined by the text, CR 107.3c)
            // one chunk 14: "As an additional cost to cast this spell, sacrifice an artifact or creature with mana value X." (X in an additional
            // cost, not defined by the text: announced as it is cast, CR 107.3a)
            (isSpell && ADDITIONAL_COST_X.containsMatchIn(card.text))
        if (hasX) abilities = abilities.map { if (it is Ability.Spell) it.copy(instructions = it.instructions.copy(announced = listOf("X"))) else it }
        // Overload (CR 702.96b): the spell's text with "target" replaced by "each". Splice: the same for a text with targets, as it is spliced
        // onto an overloaded spell (CR 702.47c, 613.8a); cr 58: wherever in its text the word is ("When you do, … target creature.", a mode's)
        val splicesTargets = abilities.any { it is Keyword.Splice } &&
            abilities.any { it is Ability.Spell && (it.instructions.targets.isNotEmpty() || (it.text ?: card.text).contains("target", ignoreCase = true)) }
        if (splicesTargets || abilities.any { it is Keyword.Overload }) {
            // rtr chunk 03: the spell ability's own text, not its static lines ("This spell can't be countered.")
            val printedText = abilities.filterIsInstance<Ability.Spell>().singleOrNull()?.text
            val spellText = printedText?.replace("\n", " ")
                ?: card.text.split('\n').map { REMINDER.replace(it, "").trim() }
                    .filter { it.isNotEmpty() && keywordLine(it) == null }.joinToString(" ")
            // rtr chunk 08: a sentence starting with "Target" becomes "Each"
            fun toEach(text: String) = text.replace("target ", "each ").replace("Target ", "Each ")
            val overloaded = (Sentences(self, isSpell).instructions(toEach(spellText))
                // cr 58: a modal text line by line
                ?: printedText?.takeIf { '\n' in it }?.let { text -> (abilities(toEach(text), self, isSpell).singleOrNull() as? Ability.Spell)?.instructions })
                // rtr chunk 03: X announced for the overloaded spell as for the spell (CR 107.3a)
                ?.let { if (hasX) it.copy(announced = listOf("X")) else it }
            abilities = abilities.map {
                if (it is Keyword.Overload && overloaded != null) it.copy(instructions = overloaded)
                else if (it is Keyword.Splice && splicesTargets && overloaded?.targets?.isEmpty() == true) it.copy(overloaded = overloaded)
                else it
            }
        }
        // CR 702.55c: "the creature it haunts" triggers in exile, a modal one too
        abilities = abilities.map { MechanicWordings.haunting(it) ?: it }
        // spm chunk 06: "It gains this card's other abilities." (CR 113.10): the face's other abilities written into the effect
        abilities = abilities.map { a -> if (a is Ability.Activated && a.text?.contains("this card's other abilities") == true) withOtherAbilities(a, abilities.filter { it !== a }) else a }
        // eoe chunk 01: a station card's P/T box (CR 722.2b)
        return withStationPowerToughness(face.copy(abilities = separateProtections(abilities, card.text)), card.text)
    }

    /**
     * m15 fixes, CR 702.16h: "protection from each color" is five protection abilities ("loses protection from black" takes one of them), wherever
     * one stands in [abilities]. It is read as one keyword, from what has a color; here, through the JSON form, each list that holds it holds the
     * five instead. Their colors aren't words of the text (CR 612.2).
     */
    private fun separateProtections(abilities: List<Ability>, text: String): List<Ability> {
        if (!text.contains("from each color")) return abilities
        val json = kotlinx.serialization.json.Json
        fun enc(f: arcanum.api.ObjectFilter) = json.encodeToJsonElement(arcanum.api.ObjectFilter.serializer(), f)
        val type = kotlinx.serialization.json.JsonPrimitive(Keyword.Protection.serializer().descriptor.serialName)
        val colored = enc(arcanum.api.ObjectFilter.Not(arcanum.api.ObjectFilter.Colorless))
        val each = arcanum.api.Color.all.map { enc(arcanum.api.ObjectFilter.OfColor(arcanum.api.ColorRef.Literal(it, word = false))) }
        fun walk(e: kotlinx.serialization.json.JsonElement): kotlinx.serialization.json.JsonElement = when (e) {
            is kotlinx.serialization.json.JsonObject -> kotlinx.serialization.json.JsonObject(e.mapValues { walk(it.value) })
            is kotlinx.serialization.json.JsonArray -> kotlinx.serialization.json.JsonArray(e.flatMap { item ->
                if (item is kotlinx.serialization.json.JsonObject && item["type"] == type && item["from"] == colored)
                    each.map { kotlinx.serialization.json.JsonObject(item + ("from" to it)) }
                else listOf(walk(item))
            })
            else -> e
        }
        val list = kotlinx.serialization.builtins.ListSerializer(Ability.serializer())
        return json.decodeFromJsonElement(list, walk(json.encodeToJsonElement(list, abilities)))
    }

    /** spm: [ability] with the empty "gains abilities" its "this card's other abilities" was read as filled with [others]. */
    private fun withOtherAbilities(ability: Ability.Activated, others: List<Ability>): Ability.Activated =
        ability.copy(instructions = ability.instructions.copy(steps = ability.instructions.steps.map { step ->
            val apply = (step as? arcanum.api.Step.Do)?.effect as? arcanum.api.Effect.ApplyMechanics ?: return@map step
            step.copy(effect = apply.copy(mechanics = apply.mechanics.map { m ->
                if (m is arcanum.api.Mechanic.GainAbilities && m.abilities.isEmpty()) arcanum.api.Mechanic.GainAbilities(others) else m }))
        }))

    fun parse(name: String, text: String): FaceDefinition = FaceDefinition(name = name, abilities = separateProtections(abilities(text, setOf(name)), text))

    /**
     * chunk 56: a whole card: each printed face (a split card's halves, a double-faced card's faces, an adventurer card's
     * creature and Adventure, CR 709, 712, 716) parsed on its own with [parse], in printed order, under [layout].
     */
    fun parseCard(layout: arcanum.api.Layout, faces: List<OracleCard>): arcanum.api.CardDefinition =
        arcanum.api.CardDefinition(layout, faces.mapIndexed { i, face ->
            // mid chunk 08, mid fixes: a transforming card's faces are one object, so every exile instruction on one face is linked to
            // "exiled with it" on the other (CR 607.1b, 607.2a, 712.15), also when that face exiles cards itself (Hauken's Insight plays the
            // cards both faces exiled)
            parse(face, linkedExile = layout == arcanum.api.Layout.Transform &&
                faces.filterIndexed { j, _ -> j != i }.any { other ->
                    EXILED_WITH_IT.containsMatchIn(other.text) || other.text.contains("exiled with ${other.name.substringBefore(',')}") ||
                        // rix sweep: or to "the exiled card(s)", exiling none itself (CR 607.1b, 607.2a names both wordings)
                        (Rix.THE_EXILED_CARDS.containsMatchIn(other.text) && !Rix.EXILES.containsMatchIn(other.text)) })
        })

    private val EXILED_WITH_IT = Regex("""exiled with (?:it|this \w+)\b""")

    /**
     * The [arcanum.api.Layout] of a card printed with [faces] (in printed order) under the card-data layout name [name]
     * (Scryfall's and MTGJSON's: "split", "transform", "modal_dfc", ...), for [parseCard]; null where the parser has no
     * layout for it. One face is always [arcanum.api.Layout.Normal].
     */
    fun layout(name: String, faces: List<OracleCard>): arcanum.api.Layout? = if (faces.size == 1) arcanum.api.Layout.Normal else when (name) {
        // An aftermath card is a split card whose second half has aftermath (CR 702.127).
        "split", "aftermath" -> arcanum.api.Layout.Split
        "flip" -> arcanum.api.Layout.Flip
        "transform" -> arcanum.api.Layout.Transform
        "modal_dfc" -> arcanum.api.Layout.ModalDoubleFaced
        // set check (TDM): card data names an Omen card's layout "adventure"; its inset spell is an Omen (CR 721)
        "adventure" -> if (faces.getOrNull(1)?.let { TypeLine.parse(it.typeLine)?.subtypes?.contains(omen) } == true) arcanum.api.Layout.Omen
            else arcanum.api.Layout.Adventure
        "omen" -> arcanum.api.Layout.Omen
        // set check (SOS, FRA): a preparation card (CR 723)
        "prepare" -> arcanum.api.Layout.Prepare
        // set check (FIN): a meld card's front and the back face it shares with its partner (CR 713.1)
        "meld" -> meldPartner(faces[0].text)?.let { arcanum.api.Layout.Meld(it) }
        else -> null
    }

    private val omen = arcanum.api.Subtype("Omen")

    /** The other card of a meld pair, from its front face's text: "(Melds with X.)" or the meld ability's "a creature
     * named X, … meld them into" (CR 701.42a). */
    private fun meldPartner(text: String): String? =
        (MELDS_WITH.find(text) ?: NAMED_PARTNER.find(text)?.takeIf { "meld them into" in text })?.groupValues?.get(1)

    private val EMERGE_FROM = Regex("""Emerge from (\w+) ((?:\{[^}]+\})+)""")
    private val ADDITIONAL_COST_X = Regex("""As an additional cost to cast this spell, (?![^.\n]*\bwhere X is\b)[^.\n]*\bX\b""")
    private val MELDS_WITH = Regex("""\(Melds with (.+?)\.\)""")
    private val REGNAL_NUMBER = Regex("""(.+) [IVXLC]+""")
    private val NAMED_PARTNER =Regex("""and (?:a|an) [a-z ]*?named (.+?), (?:you may|exile them)""")

    /** What the card calls itself: its name, a legendary card's short name ("Thalia"), "this [type]", "this [subtype]"
     * ("this Equipment", "this Vehicle"). */
    private val NICKNAME = Regex(""" "[^"]+" """)

    /** mh1 sweep: a choice among card types named without an article ("choose artifact, creature, or land", CR 205.2a). */
    private val CHOOSE_LISTED_CARD_TYPES = Regex("""[Cc]hoose (?:(?:artifact|battle|creature|enchantment|instant|kindred|land|planeswalker|sorcery),? )+or """ +
        """(?:artifact|battle|creature|enchantment|instant|kindred|land|planeswalker|sorcery)\b""")

    private fun selfNames(name: String, face: FaceDefinition): Set<String> =
        (setOf(name, name.substringBefore(',')) + face.types.map { "this " + it.toString().lowercase() } +
            listOf("this card", "this permanent", "this spell") +
            // chunk 26: a legendary card's first name ("Kaito" of "Kaito Shizuki", CR 201.5c)
            listOfNotNull(name.substringBefore(' ').takeIf { arcanum.api.Supertype.Legendary in face.supertypes && ',' !in name && it != "The" }) +
            // set check (LTR): a legendary card's name before " of " ("Rosie Cotton" of "Rosie Cotton of South Lane", CR 201.5c)
            listOfNotNull(name.substringBefore(" of ").takeIf { arcanum.api.Supertype.Legendary in face.supertypes && ',' !in name && it != name }) +
            // dmu chunk 07: a legendary name without its regnal number ("King Darien" of "King Darien XLVIII", CR 201.5c)
            listOfNotNull(REGNAL_NUMBER.matchEntire(name)?.groupValues?.get(1)?.takeIf { arcanum.api.Supertype.Legendary in face.supertypes }) +
            // trk chunk 07: a legendary three-word name's first and last words ("Captain Archer" of "Captain Jonathan Archer", CR 201.5c)
            // trk chunk 10: also with a nickname in quotes left out ("Dr. McCoy" of "Dr. Leonard "Bones" McCoy")
            // trk chunk 12: also of a longer name ("Captain Kirk" of "Captain James T. Kirk")
            name.replace(NICKNAME, " ").let { plain ->
                listOfNotNull(plain.split(' ').takeIf { arcanum.api.Supertype.Legendary in face.supertypes && ',' !in plain && it.size >= 3 }
                    ?.let { "${it.first()} ${it.last()}" }) } +
            // chunk 20
            face.subtypes.map { "this " + it.name }).let { names ->
            // msh: dotless aliases ("MODOK" for "M.O.D.O.K.", "Ms Marvel"), which [dotless] writes the lines with
            names + names.filter { it.contains('.') }.map { it.replace(".", "") } }

    /** msh: [line] with each of [self]'s names that has a full stop written as its dotless alias (also a name of [self]). */
    private val THOUSANDS_SEPARATOR = Regex("""(?<=\b\d{1,3}),(?=\d{3}\b)""")

    /** lci chunk 06: a number with thousands separators ("1,000") is read as its digits; an ability word before " — " keeps its printed
     * form ("10,000 Needles"). */
    private fun plainNumbers(line: String): String {
        val body = line.indexOf(" — ").let { if (it < 0) 0 else it }
        return line.substring(0, body) + line.substring(body).replace(THOUSANDS_SEPARATOR, "")
    }

    private fun dotless(line: String, self: Set<String>): String =
        self.filter { it.contains('.') }.sortedByDescending { it.length }.fold(line) { l, name -> l.replace(name, name.replace(".", "")) }

    /** Lines that are only reminder text ("({W/P} can be paid with either {W} or 2 life.)") give no ability. */
    private fun abilities(text: String, self: Set<String>, isSpell: Boolean = false, linkedElsewhere: Boolean = false,
                          castWithX: Boolean = false): List<Ability> {
        // chunks 21, 26: abilities that exile are linked to "cards exiled with [this]" (CR 607.2a)
        // dsk chunk 09: "each card exiled with it"
        // mid chunk 08: also when the other face of a transforming card refers to them (CR 607.1b: both faces' abilities are printed on the object)
        val linkedExile = linkedElsewhere || self.any { text.contains("exiled with $it") } || text.contains("exiled with it ") || text.contains("exiled with it.")
        val sentences = Sentences(self, isSpell, linkedExile = linkedExile,
            // mh1 sweep: also card types listed ("choose artifact, creature, enchantment, instant, or sorcery", CR 205.2a)
            chosenCardType = text.contains("choose a card type") || CHOOSE_LISTED_CARD_TYPES.containsMatchIn(text)) // dmu chunk 06
        // chunk 33: "the exiled card" in a later ability refers to the cards an earlier ability exiled (linked
        // abilities, CR 607.2a): hideaway's card, or the cards an exile instruction keeps as card memory.
        // dsk chunk 11: "the discarded card" is the card discarded to pay the additional cost
        sentences.discardedCard = text.contains("the discarded card")
        // rix sweep: the triggers in which X already has a value, so "you may pay {X}" there isn't a choice of X (CR 107.3m, 702.37f, 702.168e, 701.37c, 107.3a)
        sentences.castWithX = castWithX
        sentences.turnedUpWithX = Rix.TURN_UP_COST_X.containsMatchIn(text)
        sentences.monstrousWithX = text.contains("Monstrosity X")
        sentences.cycledWithX = Rix.CYCLING_COST_X.containsMatchIn(text)
        sentences.discardedCards = text.contains("the discarded cards") // emn chunk 03
        // mh3 chunk 11: tokens defined only by reminder text
        sentences.reminderTokens = Mh3.REMINDER_TOKEN_IN_TEXT.findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
        // tla chunk 02: an Aura's spell targets through its enchant slot (CR 303.4a)
        sentences.enchantSlot = text.lines().any { it.startsWith("Enchant ") }
        // fin chunk 05: "When the chosen creature leaves the battlefield" links to the creature an earlier ability chose (CR 607.2a)
        sentences.finChosenCreatureLinked = text.contains("When the chosen creature leaves the battlefield")
        // dom chunk 05: "As this creature enters, choose another creature you control." with "The chosen creature …" in another ability (CR 607.2d)
        sentences.domChosenObject = Dom.AS_ENTERS_CHOOSE_OBJECT.containsMatchIn(text)
        // m13 chunk 02b: "As this creature enters, choose a player." with "the chosen player" in another ability (CR 607.2d)
        sentences.m13ChosenPlayer = M13.AS_ENTERS_CHOOSE_PLAYER.containsMatchIn(text)
        // mh3 chunk 08: "kicked with its {1}{U} kicker" names one of the costs of "Kicker {G} and/or {1}{U}" (CR 702.33f)
        sentences.hasKicker = Emn.KICKER_LINE.containsMatchIn(text)
        sentences.kickerCosts = text.lines().firstNotNullOfOrNull { KICKER_AND_OR.matchEntire(it.trim()) }?.let { listOf(it.groupValues[1], it.groupValues[2]) }.orEmpty()
        sentences.exiledCard = when {
            text.lines().any { it.trim().startsWith("Hideaway ") } -> arcanum.api.Objects.LinkedTo(Keyword.Hideaway.Kind)
            // mh3 chunk 10: "Imprint — When this land enters, you may exile a … card from your hand.": the card it remembers as imprinted is "the
            // exiled card" (CR 607.2a)
            text.lines().any { Mh3.IMPRINT_FROM_HAND.containsMatchIn(it) } -> arcanum.api.Objects.Remembered(Mh3.IMPRINTED)
            text.contains("the exiled card", ignoreCase = true) -> arcanum.api.Objects.Remembered(EXILED_WITH)
            // dsk chunk 09: an exile effect of a card that refers to the cards "exiled with it" keeps them
            text.contains("exiled with it ") -> arcanum.api.Objects.Remembered(EXILED_WITH)
            else -> null
        }
        val result = mutableListOf<Ability>()
        val raws = mutableListOf<String>()
        val lines = text.split('\n').filter { REMINDER.replace(it, "").isNotBlank() }
        var i = 0
        while (i < lines.size) {
            val raw = lines[i++]
            // msh: a name with full stops ("M.O.D.O.K.", "Ms. Marvel") is read as its dotless alias, so sentences split right
            val line = plainNumbers(dotless(REMINDER.replace(raw, "").trim(), self))
            // blb chunk 05: a class level bar "[cost]: Level N" with the abilities of its section, up to the next bar (CR 717.2a).
            // A section with an unread line stays printed text as a whole.
            val classLevel = CLASS_LEVEL.matchEntire(line)
            if (classLevel != null) {
                val section = mutableListOf<String>()
                while (i < lines.size && !CLASS_LEVEL.matches(REMINDER.replace(lines[i], "").trim())) section += lines[i++].trim()
                val printed = (listOf(raw.trim()) + section).joinToString("\n")
                result += classLevel(classLevel, section, sentences) ?: Ability.Unparsed(printed)
                raws += printed
                continue
            }
            // CR 702.172a, 702.183a: spree's and tiered's "+ [cost] — [effect]" lines: modes whose costs are additional costs of the spell
            // when chosen ([arcanum.api.Mode.extraCost]); spree chooses one or more, tiered exactly one
            if (isSpell && COST_MODE.matches(line)) {
                val modeLines = mutableListOf(line)
                while (i < lines.size && COST_MODE.matches(REMINDER.replace(lines[i], "").trim())) modeLines += REMINDER.replace(lines[i++], "").trim()
                val tiered = result.any { it == Keyword.Tiered }
                val options = modeLines.map { ml ->
                    val m = COST_MODE.matchEntire(ml)!!
                    val cost = ManaCost.parse(m.groupValues[1])
                    val instructions = sentences.instructions(m.groupValues[2].replaceFirstChar { it.uppercase() })
                    if (cost == null || instructions == null) null else arcanum.api.Mode(instructions, extraCost = Cost.mana(cost), text = ml)
                }
                val printed = modeLines.joinToString("\n")
                result += if (options.all { it != null } && (tiered || result.any { it == Keyword.Spree })) Ability.Spell(arcanum.api.Instructions(
                    modes = arcanum.api.Modes(options.filterNotNull(), min = 1, max = if (tiered) 1 else options.size, chooser = arcanum.api.Players.You)))
                    else Ability.Unparsed(printed)
                raws += printed
                continue
            }
            // chunk 55: a leveler band (CR 711.2a, b): "LEVEL N1-N2" or "LEVEL N3+", its P/T box and the abilities printed
            // with it, up to the next band. A band with an unread line stays printed text as a whole.
            if (LEVEL_BAND.matches(line)) {
                val band = mutableListOf(raw.trim())
                while (i < lines.size && !LEVEL_BAND.matches(REMINDER.replace(lines[i], "").trim())) band += lines[i++].trim()
                val printed = band.joinToString("\n")
                result += levelBand(line, band.drop(1), sentences) ?: Ability.Unparsed(printed)
                raws += printed
                continue
            }
            // afr chunk 02: a die roll and its results table, "N1—N2 | [effect]", "N | [effect]" or "N+ | [effect]" lines: one ability (CR 706.3a, b)
            if (i < lines.size && DIE_ROLLED.containsMatchIn(line) && Afr.DIE_RESULT.matches(REMINDER.replace(lines[i], "").trim())) {
                val rows = mutableListOf<String>()
                while (i < lines.size && Afr.DIE_RESULT.matches(REMINDER.replace(lines[i], "").trim())) rows += REMINDER.replace(lines[i++], "").trim()
                val printed = (listOf(raw.trim()) + rows).joinToString("\n")
                result += sentences.dieResults(line, rows) ?: Ability.Unparsed(printed)
                raws += printed
                continue
            }
            // afr chunk 02: Wild Shape's "Choose one. Until end of turn, target creature you control has that base power and toughness, …" and its
            // "• 1/3 Turtle with hexproof." modes (CR 700.2)
            if (isSpell && i < lines.size && lines[i].startsWith("• ") && Afr.CHOOSE_ONE_BECOMES_THAT.matches(line)) {
                val modeLines = mutableListOf<String>()
                while (i < lines.size && lines[i].startsWith("• ")) modeLines += REMINDER.replace(lines[i++].removePrefix("• "), "").trim()
                val printed = (listOf(raw.trim()) + modeLines.map { "• $it" }).joinToString("\n")
                result += sentences.becomesThatModes(line, modeLines)?.let { Ability.Spell(it) } ?: Ability.Unparsed(printed)
                raws += printed
                continue
            }
            // eoe chunk 01: a station symbol and the abilities of its striation, "N+ | [abilities]" (CR 722.2a): "As long as this permanent
            // has N or more charge counters on it, it has [abilities]." Its P/T box is added by [parse]. An unread line stays printed text.
            // reaudit2: the lines printed after it, up to the next station symbol, are abilities of its striation too (CR 722.2, 722.4: only an
            // ability not preceded by a station symbol is treated normally); a striation with an unread line stays printed text as a whole.
            STATION_SYMBOL.matchEntire(line)?.let { m ->
                val more = mutableListOf<String>()
                while (i < lines.size && !STATION_SYMBOL.matches(REMINDER.replace(lines[i], "").trim())) more += lines[i++].trim()
                val printed = (listOf(raw.trim()) + more).joinToString("\n")
                val bodies = listOf(m.groupValues[2] to null) + more.map { plainNumbers(dotless(REMINDER.replace(it, "").trim(), self)) to it }
                result += stationSymbol(m.groupValues[1].toInt(), bodies, sentences) ?: Ability.Unparsed(printed)
                raws += printed
                continue
            }
            // blb chunk 06: "Choose up to five {P} worth of modes. You may choose the same mode more than once." and its
            // "{P} — " modes: any modes whose pawprints add up to at most five (CR 700.2i)
            val pawprints = PAWPRINT_CHOOSE.matchEntire(line)
            if (pawprints != null && isSpell) {
                val modeLines = mutableListOf<String>()
                while (i < lines.size && PAWPRINT_MODE.matches(REMINDER.replace(lines[i], "").trim())) modeLines += REMINDER.replace(lines[i++], "").trim()
                val printed = (listOf(raw.trim()) + modeLines).joinToString("\n")
                val limit = Numbers.count(pawprints.groupValues[1])
                val options = modeLines.map { modeLine ->
                    val m = PAWPRINT_MODE.matchEntire(modeLine)!!
                    sentences.instructions(m.groupValues[2])?.let { arcanum.api.Mode(it, text = modeLine, pawprints = m.groupValues[1].length / 3) }
                }
                // reaudit: "any number of modes" within the limit, none included (CR 700.2i, 107.1c)
                result += if (limit != null && options.isNotEmpty() && options.all { it != null }) Ability.Spell(arcanum.api.Instructions(modes = arcanum.api.Modes(
                    options.filterNotNull(), min = 0, max = limit, repeatable = true, pawprintLimit = limit, chooser = arcanum.api.Players.You)))
                    else Ability.Unparsed(printed)
                raws += printed
                continue
            }
            // sos chunk 12: "Choose up to four. You may choose the same mode more than once." and its "• " modes (CR 700.2, 700.2d)
            if (isSpell && i < lines.size && lines[i].startsWith("• ")) Sos.CHOOSE_UP_TO_SAME_MODE.matchEntire(line)?.let { m ->
                val modeLines = mutableListOf<String>()
                var j = i
                while (j < lines.size && lines[j].startsWith("• ")) modeLines += REMINDER.replace(lines[j++].removePrefix("• "), "").trim()
                val n = Numbers.count(m.groupValues[1])
                val options = modeLines.map { modeLine -> sentences.instructions(modeLine)?.let { arcanum.api.Mode(it, text = modeLine) } }
                if (n != null && options.all { it != null }) {
                    i = j
                    result += Ability.Spell(arcanum.api.Instructions(modes = arcanum.api.Modes(options.filterNotNull(), min = 0, max = n, repeatable = true,
                        chooser = arcanum.api.Players.You)))
                    raws += (listOf(raw) + modeLines.map { "• $it" }).joinToString("\n")
                    continue
                }
            }
            // msh chunk 08: "Choose up to two. Return those cards from your graveyard to your hand." and its "• Target …" modes
            if (isSpell && i < lines.size && lines[i].startsWith("• ") && line.startsWith("Choose up to ")) {
                val modeLines = mutableListOf<String>()
                var j = i
                while (j < lines.size && lines[j].startsWith("• ")) modeLines += REMINDER.replace(lines[j++].removePrefix("• "), "").trim()
                sentences.mshModes(line, modeLines)?.let { spell ->
                    i = j
                    result += spell
                    raws += (listOf(raw) + modeLines.map { "• $it" }).joinToString("\n")
                    continue
                }
            }
            // dsk chunk 07: "Delirium — Choose one. If …, choose one or more instead." and its "• " modes (CR 700.2)
            if (isSpell && i < lines.size && lines[i].startsWith("• ") && line.contains(" instead.")) {
                val modeLines = mutableListOf<String>()
                var j = i
                while (j < lines.size && lines[j].startsWith("• ")) modeLines += REMINDER.replace(lines[j++].removePrefix("• "), "").trim()
                sentences.modesWithMaxIf(line, modeLines)?.let { spell ->
                    i = j
                    result += spell
                    raws += (listOf(raw) + modeLines.map { "• $it" }).joinToString("\n")
                    continue
                }
            }
            // fin: "Tiered" and its "• [name] — [cost] — [effect]" modes, perhaps after a paragraph the modes complete: choose one, its cost an
            // additional cost of the spell (CR 702.183a, 700.2)
            if (isSpell && line == "Tiered" && i < lines.size) {
                var j = i
                val body = if (!lines[j].startsWith("• ")) REMINDER.replace(lines[j++], "").trim() else null
                val modeLines = mutableListOf<String>()
                while (j < lines.size && lines[j].startsWith("• ")) modeLines += REMINDER.replace(lines[j++].removePrefix("• "), "").trim()
                sentences.finTiered(body, modeLines)?.let { spell ->
                    i = j
                    result += Keyword.Tiered
                    raws += raw.trim()
                    result += spell
                    raws += (listOfNotNull(body) + modeLines.map { "• $it" }).joinToString("\n")
                    continue
                }
            }
            // tdm chunk 02: "As this enchantment enters, choose Abzan or Mardu." and its "• Abzan — [ability]" lines (CR 614.12, 607.2a)
            if (!isSpell && i < lines.size && lines[i].startsWith("• ") && Tdm.AS_ENTERS_CHOOSE_A_OR_B.matches(line)) {
                val bullets = mutableListOf<String>()
                var j = i
                while (j < lines.size && lines[j].startsWith("• ")) bullets += REMINDER.replace(lines[j++], "").trim()
                sentences.tdmChosenOption(line, bullets)?.let { abilities ->
                    i = j
                    result += abilities
                    raws += raw.trim()
                    bullets.forEach { raws += it }
                    continue
                }
            }
            // "Choose one —" and its "• " modes (CR 700.2)
            val choose = CHOOSE.matchEntire(line)
            if (choose != null && isSpell) {
                val modeLines = mutableListOf<String>()
                while (i < lines.size && lines[i].startsWith("• ")) modeLines += REMINDER.replace(lines[i++].removePrefix("• "), "").trim()
                val modes = sentences.modes(choose, modeLines)
                result += if (modes != null) Ability.Spell(arcanum.api.Instructions(modes = modes))
                    else Ability.Unparsed((listOf(raw) + modeLines.map { "• $it" }).joinToString("\n"))
                raws += (listOf(raw) + modeLines.map { "• $it" }).joinToString("\n")
                continue
            }
            // dsk chunk 12: an activated ability with modes ("[cost]: Choose one —", CR 700.2)
            val activatedChoose = if (!isSpell && line.contains(": ")) CHOOSE.matchEntire(line.substringAfter(": ")) else null
            // m12 chunk 03b: "{G}: Choose one. Activate only once each turn." with the restriction before the modes (CR 602.5b)
            val onceEachTurn = if (!isSpell && activatedChoose == null && line.contains(": "))
                M12.CHOOSE_ACTIVATE_ONCE_EACH_TURN.matchEntire(line.substringAfter(": "))?.let { CHOOSE.matchEntire("Choose ${it.groupValues[1]} —") } else null
            val chooseModes = activatedChoose ?: onceEachTurn
            if (chooseModes != null && i < lines.size && lines[i].startsWith("• ")) {
                val modeLines = mutableListOf<String>()
                while (i < lines.size && lines[i].startsWith("• ")) modeLines += REMINDER.replace(lines[i++].removePrefix("• "), "").trim()
                val printed = (listOf(raw.trim()) + modeLines.map { "• $it" }).joinToString("\n")
                result += sentences.modalActivated(line.substringBefore(": "), chooseModes, modeLines, perTurn = 1.takeIf { onceEachTurn != null }) ?: Ability.Unparsed(printed)
                raws += printed
                continue
            }
            // chunk 21: a triggered ability with modes ("Whenever …, choose one that hasn't been chosen this turn —", CR 700.2)
            // tmt chunk 02: "…, choose one that hasn't been chosen this turn." with a period before the modes
            if (!isSpell && (line.endsWith(" —") || line.endsWith(" hasn't been chosen this turn.") || line.endsWith(", choose both instead.") /* mh2 chunk 12 */ || line.endsWith(", choose one or more instead.") /* trk chunk 12 */ || Mh3.CHOOSE_CREATE_WITH_THOSE_CHARACTERISTICS.matches(line) /* mh3 chunk 11 */ ||
                    Eld.CHOOSE_AT_RANDOM_CREATE_WITH_THOSE_CHARACTERISTICS.matches(line) /* eld chunk 04c */ ||
                    Ltr.CHOOSE_ONE_AND_GETS.matches(line) /* ltr chunk 09 */ || Stx.MAY_CHOOSE_EACH_MODE_DIFFERENT_PLAYER.matches(line) /* stx chunk 06 */) &&
                i < lines.size && lines[i].startsWith("• ")) {
                val modeLines = mutableListOf<String>()
                while (i < lines.size && lines[i].startsWith("• ")) modeLines += REMINDER.replace(lines[i++].removePrefix("• "), "").trim()
                val printed = (listOf(raw.trim()) + modeLines.map { "• $it" }).joinToString("\n")
                result += sentences.modalTrigger(line, modeLines) ?: Ability.Unparsed(printed)
                raws += printed
                continue
            }
            val previous = result.lastOrNull()
            // dsk chunk 07: "If …, instead …" replaces the whole spell
            val instead = if (previous is Ability.Spell) sentences.insteadOf(line, previous) ?: sentences.insteadAll(line, previous)
                ?: sentences.allOfTheAbove(line, previous) /* stx chunk 03 */ else null
            var parsed = if (instead == null) keywordLine(line) ?: flavorKeywordLine(line) ?: sentences.multi(line) ?: sentences.line(line)?.let(::listOf) ?: keywordThenSentence(line, sentences)
                ?: sentences.finMulti(line) /* fin */ else null
            // msh: a legendary creature's "he"/"she"/"him"/"her" read as "it" when the line can't be read as written
            if (instead == null && parsed == null) ungendered(line, self).takeIf { it != line }?.let { u ->
                parsed = sentences.multi(u) ?: sentences.line(u)?.let(::listOf)
            }
            // rvr fixes: "return target creature card of an opponent's choice from your graveyard": read without the phrase; an opponent
            // chooses that target, the controller picking which opponent when there are several (CR 601.2c; CR 801.5a's example)
            if (instead == null && parsed == null) OPPONENTS_CHOICE.find(line)?.let { m ->
                val stripped = line.removeRange(m.range)
                val index = TARGET_WORD.findAll(line.substring(0, m.range.first)).count() - 1
                parsed = (sentences.multi(stripped) ?: sentences.line(stripped)?.let(::listOf))?.singleOrNull()
                    ?.let { chosenByOpponent(it, index, TARGET_WORD.findAll(stripped).count()) }?.let(::listOf)
            }
            // dsk chunk 07: a later paragraph of a spell that refers to its earlier targets is read with them (CR 113.3a)
            if (instead == null && parsed == null && isSpell && previous is Ability.Spell) {
                val before = raws.last().split('\n').map { plainNumbers(dotless(REMINDER.replace(it, "").trim(), self)) }
                sentences.continuation(line, previous.instructions, before)?.let { joined ->
                    result[result.size - 1] = previous.copy(instructions = joined)
                    raws[raws.size - 1] += "\n" + raw.trim()
                    continue
                }
            }
            // ori chunk 07: "Spell mastery — If …, also regenerate each other creature you control.": other than what an earlier paragraph named
            if (previous is Ability.Spell) (parsed?.singleOrNull() as? Ability.Spell)?.let { later ->
                sentences.otherThanEarlier(previous.instructions.join(later.instructions))?.let { joined ->
                    result[result.size - 1] = previous.copy(instructions = joined)
                    raws[raws.size - 1] += "\n" + raw.trim()
                    continue
                }
            }
            when {
                instead != null -> { result[result.size - 1] = instead; raws[raws.size - 1] += "\n" + raw.trim() }
                // An instant's or sorcery's text is one spell ability (CR 113.3a): join its lines.
                previous is Ability.Spell && parsed?.singleOrNull() is Ability.Spell && (parsed.single() as Ability.Spell).abilityWord == null ->
                {
                    result[result.size - 1] = previous.copy(instructions = previous.instructions.join((parsed.single() as Ability.Spell).instructions))
                    raws[raws.size - 1] += "\n" + raw.trim()
                }
                else -> {
                    val added = parsed ?: listOf(Ability.Unparsed(raw.trim()))
                    result += added
                    added.forEach { _ -> raws += raw.trim() }
                }
            }
        }
        // ori sweep: "other" in a mode is other than the mode's own target or group, as in a spell without modes (CR 608.2c, 700.2)
        if (isSpell) result.indices.forEach { i -> (result[i] as? Ability.Spell)?.takeIf { it.instructions.modes != null }?.let {
            result[i] = it.copy(instructions = sentences.otherInSpell(it.instructions)) } }
        // one fixes: a target slot nothing reads (a rule declared it before giving up, and another reading took the text) would still have to be
        // chosen (CR 115.1a, c, d: a target is something the ability affects): such a reading isn't one, the line stays unread
        result.indices.forEach { i -> if (arcanum.api.DefinitionChecks.unusedTargetSlots(result[i]).isNotEmpty()) result[i] = Ability.Unparsed(raws[i]) }
        // war fixes: a spell or activated ability has no event, so its "that player" is never an event's player: the controller of the one
        // target that names it ("target creature an opponent controls"; a spell's is found as it is read), else the line stays unread (CR 603.2,
        // 608.2c)
        result.indices.forEach { i ->
            val ability = result[i]
            if (!arcanum.api.DefinitionChecks.readsEventPlayerWithoutEvent(ability)) return@forEach
            val read = if (ability is Ability.Activated) ability.copy(instructions = thatPlayerOfTheTarget(ability.instructions)) else ability
            result[i] = read.takeUnless(arcanum.api.DefinitionChecks::readsEventPlayerWithoutEvent) ?: Ability.Unparsed(raws[i])
        }
        // pcube sweep: a step has no object (CR 603.2): a trigger on one whose "that creature" wasn't found in the text before it stays unread
        result.indices.forEach { i -> if (raws[i].contains("at the beginning of", ignoreCase = true) && arcanum.api.DefinitionChecks.readsObjectOfStep(result[i]))
            result[i] = Ability.Unparsed(raws[i]) }
        // A spell resolves as one object (CR 608.2b): if any of its lines can't be read, none of its spell text or
        // casting costs is automated; they stay as printed for the players.
        if (isSpell && result.any { it is Ability.Unparsed }) {
            return result.mapIndexed { index, ability ->
                if (ability is Ability.Spell || ability.isCastingCost()) Ability.Unparsed(raws[index]) else ability.withText(raws[index])
            }.distinct()
        }
        // tdm chunk 02: "exile … until this creature leaves the battlefield" and a later "the exiled card": the exile keeps the card as card memory
        // (linked abilities, CR 607.2a)
        val referred = sentences.exiledCard == arcanum.api.Objects.Remembered(EXILED_WITH)
        val linked = (if (referred) result.map(::rememberUntilLeaves) else result)
            // rix batch check: and on a card that refers to "the exiled cards" as on one that names cards "exiled with" it (CR 607.2a names both)
            .let { abilities -> if ((linkedExile || referred) &&
                // rix sweep: the reference may be on the other face (CR 607.1b)
                (linkedElsewhere || abilities.any { it.toString().contains("Remembered(key=$EXILED_WITH,") }))
                abilities.map(::rememberLinkedExiles) else abilities }
            // cr 73, CR 702.37f, 702.168e: X in any other ability of a permanent turned face up for a cost with X is that X
            .let { abilities -> if (sentences.turnedUpWithX) abilities.map { it.withXOfTurningUp() } else abilities }
        return dftCostTargetYouControl(dftSacrificedCost(finCostTargets(linked))).mapIndexed { index, ability -> stillA(otherThanTheSubject(ability.withText(raws[index])), raws[index]) }
    }

    /** afr sweep: "target creature gets +1/+1 for each other creature you control", "Enchanted creature gets +1/+1 for each other creature you
     * control": "other" is other than the subject of the sentence (the target, the enchanted or equipped creature), not this object (CR 109.5:
     * the text names no other object; generalises afr chunk 08's reading to every wording). Through the JSON form: in a P/T change applied to
     * a target, a count's "not this object" becomes "not that target"; applied to the creature this object is attached to, only when the count
     * is of creatures (this Aura or Equipment isn't one, so "other" can only set the enchanted creature apart). */
    private fun otherThanTheSubject(ability: Ability): Ability {
        val json = kotlinx.serialization.json.Json
        fun enc(o: arcanum.api.Objects) = json.encodeToJsonElement(arcanum.api.Objects.serializer(), o)
        val notSelf = json.encodeToJsonElement(arcanum.api.ObjectFilter.serializer(), arcanum.api.ObjectFilter.Not(arcanum.api.ObjectFilter.Is(arcanum.api.Objects.Self)))
        val creature = json.encodeToJsonElement(arcanum.api.ObjectFilter.serializer(), arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Creature))
        val attached = json.encodeToJsonElement(arcanum.api.Affected.serializer(), arcanum.api.Affected.Objects(arcanum.api.Objects.AttachedTo(arcanum.api.Objects.Self)))
        val targetAffected = json.encodeToJsonElement(arcanum.api.Affected.serializer(), arcanum.api.Affected.Objects(arcanum.api.Objects.Target("x")))
        val ptType = arcanum.api.Mechanic.ModifyPowerToughness.serializer().descriptor.serialName
        fun type(e: kotlinx.serialization.json.JsonElement) = ((e as? kotlinx.serialization.json.JsonObject)?.get("type") as? kotlinx.serialization.json.JsonPrimitive)?.content
        // the subject a P/T change's "other" sets apart, or null
        fun subject(affects: kotlinx.serialization.json.JsonElement?): Pair<kotlinx.serialization.json.JsonElement, Boolean>? = when {
            affects == attached -> enc(arcanum.api.Objects.AttachedTo(arcanum.api.Objects.Self)) to true
            affects is kotlinx.serialization.json.JsonObject && type(affects) == type(targetAffected) &&
                type(affects["objects"] ?: return null) == type((targetAffected as kotlinx.serialization.json.JsonObject)["objects"]!!) -> affects["objects"]!! to false
            else -> null
        }
        fun swap(e: kotlinx.serialization.json.JsonElement, not: kotlinx.serialization.json.JsonElement, creaturesOnly: Boolean): kotlinx.serialization.json.JsonElement = when (e) {
            is kotlinx.serialization.json.JsonObject -> {
                val all = e["all"] as? kotlinx.serialization.json.JsonArray
                if (all != null && notSelf in all && (!creaturesOnly || creature in all))
                    kotlinx.serialization.json.JsonObject(e + ("all" to kotlinx.serialization.json.JsonArray(all.map { if (it == notSelf) not else it })))
                else kotlinx.serialization.json.JsonObject(e.mapValues { swap(it.value, not, creaturesOnly) })
            }
            is kotlinx.serialization.json.JsonArray -> kotlinx.serialization.json.JsonArray(e.map { swap(it, not, creaturesOnly) })
            else -> e
        }
        var changed = false
        fun walk(e: kotlinx.serialization.json.JsonElement): kotlinx.serialization.json.JsonElement = when (e) {
            is kotlinx.serialization.json.JsonObject -> {
                val subject = e["mechanics"]?.let { subject(e["affects"]) }
                if (subject == null) kotlinx.serialization.json.JsonObject(e.mapValues { walk(it.value) })
                else {
                    val not = json.encodeToJsonElement(arcanum.api.ObjectFilter.serializer(), arcanum.api.ObjectFilter.Not(arcanum.api.ObjectFilter.Is(
                        json.decodeFromJsonElement(arcanum.api.Objects.serializer(), subject.first))))
                    val mechanics = (e["mechanics"] as kotlinx.serialization.json.JsonArray).map { m ->
                        if (type(m) != ptType) m else swap(m, not, subject.second).also { if (it != m) changed = true }
                    }
                    kotlinx.serialization.json.JsonObject(e + ("mechanics" to kotlinx.serialization.json.JsonArray(mechanics)))
                }
            }
            is kotlinx.serialization.json.JsonArray -> kotlinx.serialization.json.JsonArray(e.map { walk(it) })
            else -> e
        }
        val walked = walk(json.encodeToJsonElement(Ability.serializer(), ability))
        return if (changed) json.decodeFromJsonElement(Ability.serializer(), walked) else ability
    }

    /** woe fixes, rvr fixes: an object that becomes something but "is still a [type]" ("It's still a land.", "that's still a planeswalker";
     * lci: "It's still a Cave land.", a subtype too)
     * keeps all its prior card types, supertypes and subtypes (CR 205.1b), creature types included, so no type-setting in that ability
     * replaces any of them; except that the rule's more specific case, becoming a "[creature type] artifact creature", still replaces
     * creature types. Through the ability's JSON form, so every wording that sets types is handled alike. */
    private fun stillA(ability: Ability, raw: String): Ability {
        if (!STILL_A.containsMatchIn(REMINDER.replace(raw, ""))) return ability
        val json = kotlinx.serialization.json.Json
        fun keep(e: kotlinx.serialization.json.JsonElement): kotlinx.serialization.json.JsonElement = when (e) {
            is kotlinx.serialization.json.JsonObject -> {
                val mapped = e.mapValues { (_, v) -> keep(v) }
                val setsTypes = (e["type"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "types" && ("add" in e || "addSubtypes" in e)
                val add = (e["add"] as? kotlinx.serialization.json.JsonArray)?.map { it.toString() }.orEmpty()
                val artifactCreatureOfType = add.any { "\"artifact\"" in it } && add.any { "\"creature\"" in it } &&
                    (e["addSubtypes"] as? kotlinx.serialization.json.JsonArray)?.isNotEmpty() == true
                kotlinx.serialization.json.JsonObject(if (!setsTypes) mapped else if (artifactCreatureOfType) mapped - "replaceTypes" else mapped - "replaceTypes" - "replaceSubtypes")
            }
            is kotlinx.serialization.json.JsonArray -> kotlinx.serialization.json.JsonArray(e.map(::keep))
            else -> e
        }
        val element = json.encodeToJsonElement(Ability.serializer(), ability)
        val kept = keep(element)
        return if (kept == element) ability else json.decodeFromJsonElement(Ability.serializer(), kept)
    }
    private val STILL_A = Regex("""\b(?:[Ii]t's|[Tt]hat's|[Hh]e's|[Ss]he's|[Tt]hey're|that are) still (?:an? )?(?:[A-Z][a-z]+ )*(?:land|artifact|creature|enchantment|planeswalker|battle)s?\b""")

    /** dft chunk 14: "This spell costs {1} less to cast if it targets a Mount or Vehicle you control": the spell's first target you control. */
    private fun dftCostTargetYouControl(abilities: List<Ability>): List<Ability> {
        val slots = abilities.filterIsInstance<Ability.Spell>().flatMap { it.instructions.targets }
        return abilities.map { ability ->
            val static = ability as? Ability.Static ?: return@map ability
            val condition = static.condition as? arcanum.api.Condition.ObjectMatches ?: return@map ability
            if ((condition.objects as? arcanum.api.Objects.Target)?.slot != "dft: target you control") return@map ability
            // afr chunk 07: "you don't control": the target whose filter has that control
            val control = (condition.filter as? arcanum.api.ObjectFilter.And)?.all?.lastOrNull { it is arcanum.api.ObjectFilter.ControlledBy }
                ?: arcanum.api.ObjectFilter.ControlledBy(arcanum.api.PlayerFilter.You)
            val slot = slots.firstOrNull { s -> ((s.what as? arcanum.api.TargetKind.Objects)?.filter as? arcanum.api.ObjectFilter.And)?.all?.contains(control) == true }
            if (slot != null) return@map static.copy(condition = condition.copy(objects = arcanum.api.Objects.Target(slot.name)))
            // otj chunk 15: "if it targets a permanent you control" with "up to two target nonland permanents": the spell's only object slot, true
            // when any chosen target is yours (CR 601.2f); a slot of exactly one target is tested directly
            val only = slots.singleOrNull()?.takeIf { it.what is arcanum.api.TargetKind.Objects } ?: return@map ability
            val target = arcanum.api.Objects.Target(only.name)
            if (only.max == arcanum.api.Value.Fixed(1)) return@map static.copy(condition = condition.copy(objects = target))
            static.copy(condition = arcanum.api.Condition.Compare(arcanum.api.Value.Count(arcanum.api.Objects.Where(target, condition.filter)),
                arcanum.api.Comparison.AtLeast, arcanum.api.Value.Fixed(1)))
        }
    }

    /** dft chunk 12: a spell that reads "the sacrificed permanent" names the permanent its additional cost sacrifices (CR 608.2h); isd chunk 07:
     * one that reads "the exiled card" (bound as "exiled") names the card its additional cost exiles (CR 601.2h, 400.7). */
    private fun dftSacrificedCost(abilities: List<Ability>): List<Ability> {
        val json = kotlinx.serialization.json.Json
        fun reads(name: String) = abilities.filterIsInstance<Ability.Spell>().any {
            json.encodeToString(Ability.serializer(), it).contains("{\"type\":\"bound\",\"name\":\"$name\"}")
        }
        val sacrificed = reads(SACRIFICED)
        val exiled = reads("exiled")
        // iko chunk 05b: "the revealed card's power" names the card its additional cost reveals (CR 601.2h)
        val revealed = reads("revealed")
        // iko chunk 06b: "the creature tapped to pay this spell's additional cost"
        val tapped = reads(TAPPED_FOR_COST)
        // ths chunk 06a: "return … the sacrificed card": the card the sacrificed permanent became (CR 400.7j)
        val sacrificedCard = reads(SACRIFICED_CARD)
        if (!sacrificed && !sacrificedCard && !exiled && !revealed && !tapped) return abilities
        return abilities.map { ability ->
            val static = ability as? Ability.Static ?: return@map ability
            val additional = static.mechanics.singleOrNull() as? arcanum.api.Mechanic.AdditionalCost ?: return@map ability
            // mh3 chunk 10: "sacrifice a creature or sacrifice a modified creature": each option names what it sacrifices
            val options = (additional.cost.parts.singleOrNull() as? arcanum.api.CostPart.OneOf)?.options
            if (sacrificed && options != null && options.all { (it.parts.singleOrNull() as? arcanum.api.CostPart.Sacrifice)?.let { p -> p.preBind == null } == true })
                return@map static.copy(mechanics = listOf(additional.copy(cost = arcanum.api.Cost(listOf(arcanum.api.CostPart.OneOf(options.map { o ->
                    o.copy(parts = listOf((o.parts.single() as arcanum.api.CostPart.Sacrifice).copy(preBind = SACRIFICED))) }))))))
            val named = when (val part = additional.cost.parts.singleOrNull()) {
                is arcanum.api.CostPart.Sacrifice -> part.copy(preBind = part.preBind ?: SACRIFICED.takeIf { sacrificed },
                    postBind = part.postBind ?: SACRIFICED_CARD.takeIf { sacrificedCard })
                is arcanum.api.CostPart.Exile -> part.takeIf { exiled && it.preBind == null && it.postBind == null && it.remember == null }?.copy(postBind = "exiled")
                is arcanum.api.CostPart.Reveal -> part.takeIf { revealed && it.bind == null && it.what is arcanum.api.CostObjects.Choose }?.copy(bind = "revealed")
                is arcanum.api.CostPart.TapObjects -> part.takeIf { tapped && it.bind == null }?.copy(bind = TAPPED_FOR_COST)
                else -> null
            } ?: return@map ability
            static.copy(mechanics = listOf(additional.copy(cost = arcanum.api.Cost(listOf(named)))))
        }
    }

    /** fin chunk 07: "This spell costs {2} less to cast if it targets a tapped creature." read before the spell's "target nonland permanent":
     * the condition names a slot the spell doesn't have; it is the spell's only object target, which must also be that noun (CR 601.2f). */
    private fun finCostTargets(abilities: List<Ability>): List<Ability> {
        val slots = abilities.filterIsInstance<Ability.Spell>().flatMap { it.instructions.targets }
        val only = slots.singleOrNull()?.takeIf { it.what is arcanum.api.TargetKind.Objects } ?: return abilities
        return abilities.map { ability ->
            val static = ability as? Ability.Static ?: return@map ability
            val condition = static.condition as? arcanum.api.Condition.ObjectMatches ?: return@map ability
            val target = condition.objects as? arcanum.api.Objects.Target ?: return@map ability
            if (target.slot == only.name || static.mechanics.none { it is arcanum.api.Mechanic.CostChange }) return@map ability
            val noun = Filters.noun(target.slot) ?: return@map ability
            static.copy(condition = arcanum.api.Condition.ObjectMatches(arcanum.api.Objects.Target(only.name), Filters.all(condition.filter, noun)))
        }
    }

    /** vow sweep: on a card that refers to cards "exiled with" it (rix batch check: or to "the exiled cards"), every activated or triggered
     * ability that exiles cards is linked to that reference (CR 607.2a): an exile (other than of this object) in an ability that keeps nothing
     * as card memory yet keeps the cards it exiled ("Exile target player's graveyard.", "Exile the top card of each player's library.", "Each
     * opponent exiles a card from their hand.", "exile all cards from your hand"), whichever sentence rule read it. Only when the card's
     * abilities read that card memory; an ability that keeps its cards some other way (imprint) is left as it is. */
    private fun rememberLinkedExiles(ability: Ability): Ability {
        val instructions = when (ability) {
            is Ability.Activated -> ability.instructions
            is Ability.Triggered -> ability.instructions
            // mid chunk 10: Gisa, "If a creature an opponent controls would die, exile it instead.": the replacement's exile is linked too
            is Ability.Static -> return ability.copy(mechanics = ability.mechanics.map { m ->
                // cr 46: abilities given together are linked to each other (CR 607.5)
                if (m is arcanum.api.Mechanic.GainAbilities && ability.mechanics.any {
                        it is arcanum.api.Mechanic.GainAbilities && it.toString().contains("Remembered(key=$EXILED_WITH,") })
                    m.copy(abilities = m.abilities.map(::rememberLinkedExiles))
                else if (m !is arcanum.api.Mechanic.Replacement) m else m.copy(modify = m.modify.map { mod ->
                    if (mod is arcanum.api.Modification.ChangeDestination && mod.to.zone == arcanum.api.Zone.Exile && mod.remember == null)
                        mod.copy(remember = EXILED_WITH) else mod
                })
            })
            else -> return ability
        }
        fun keeps(steps: List<arcanum.api.Step>): Boolean = steps.any { step ->
            when (step) {
                is arcanum.api.Step.Do -> step.effect is arcanum.api.Effect.Remember
                is arcanum.api.Step.May -> keeps(step.steps)
                is arcanum.api.Step.If -> keeps(step.then) || keeps(step.otherwise)
                is arcanum.api.Step.ForEach -> keeps(step.steps)
                is arcanum.api.Step.Repeat -> keeps(step.steps)
                is arcanum.api.Step.RepeatWhile -> keeps(step.steps)
                is arcanum.api.Step.Simultaneously -> keeps(step.steps)
                else -> false
            }
        }
        if (keeps(instructions.steps)) return ability
        val self = setOf<arcanum.api.Objects>(arcanum.api.Objects.Self, arcanum.api.Objects.SelfAfter)
        fun link(steps: List<arcanum.api.Step>): List<arcanum.api.Step> = steps.flatMap { step ->
            when (step) {
                is arcanum.api.Step.Do -> {
                    val move = step.effect as? arcanum.api.Effect.Move
                    // aer fixes: this card "from your graveyard" ([whileInYourGraveyard]) is this card too
                    val itself = move != null && ((move.objects as? arcanum.api.Objects.Where)?.objects ?: move.objects) in self
                    if (move == null || move.to.zone != arcanum.api.Zone.Exile || itself) listOf(step) else {
                        val bind = move.postBind ?: LINKED_EXILE
                        listOf(arcanum.api.Step.Do(move.copy(postBind = bind)), arcanum.api.Step.Do(arcanum.api.Effect.Remember(EXILED_WITH, arcanum.api.Objects.Bound(bind))))
                    }
                }
                is arcanum.api.Step.May -> listOf(step.copy(steps = link(step.steps)))
                is arcanum.api.Step.If -> listOf(step.copy(then = link(step.then), otherwise = link(step.otherwise)))
                is arcanum.api.Step.ForEach -> listOf(step.copy(steps = link(step.steps)))
                is arcanum.api.Step.Repeat -> listOf(step.copy(steps = link(step.steps)))
                is arcanum.api.Step.RepeatWhile -> listOf(step.copy(steps = link(step.steps)))
                else -> listOf(step)
            }
        }
        val steps = link(instructions.steps)
        if (steps == instructions.steps) return ability
        return when (ability) {
            is Ability.Activated -> ability.copy(instructions = instructions.copy(steps = steps))
            is Ability.Triggered -> ability.copy(instructions = instructions.copy(steps = steps))
            else -> ability
        }
    }
    private const val LINKED_EXILE = "linked-exiled"

    /** iko chunk 06b: the name a spell's "tap an untapped creature you control" additional cost binds what it taps by, for "the creature tapped to
     * pay this spell's additional cost" (CR 601.2h). */
    internal const val TAPPED_FOR_COST = "tapped for cost"

    /** tdm: [ability] with each top-level "exile … until … leaves" kept as card memory (when nothing keeps it already). */
    private fun rememberUntilLeaves(ability: Ability): Ability {
        val triggered = ability as? Ability.Triggered ?: return ability
        val steps = triggered.instructions.steps
        if (steps.any { ((it as? arcanum.api.Step.Do)?.effect as? arcanum.api.Effect.Remember)?.key == EXILED_WITH }) return ability
        val linked = steps.flatMap { step ->
            val move = (step as? arcanum.api.Step.Do)?.effect as? arcanum.api.Effect.Move
            if (move?.untilLeaves == null || move.to.zone != arcanum.api.Zone.Exile) listOf(step)
            else listOf(arcanum.api.Step.Do(move.copy(postBind = move.postBind ?: "exiled")),
                arcanum.api.Step.Do(arcanum.api.Effect.Remember(EXILED_WITH, arcanum.api.Objects.Bound(move.postBind ?: "exiled"))))
        }
        return if (linked == steps) ability else triggered.copy(instructions = triggered.instructions.copy(steps = linked))
    }

    /** The ability with its printed [raw] lines as its text, reminder text left out (shown to players: "you may"
     * prompts, which of two triggers is which; an emblem's quoted ability, CR 114.2). Keywords have their own; unparsed
     * text stays as printed. Each target slot gets the place of its phrase in that text ([TargetSpans]), and each cost
     * part its phrase's, a keyword's cost in its line ([CostSpans]); the mana it adds gets its riders' printed words ([ManaWords]);
     * what it asks about one card milled is asked of each when it became several ([MilledCards]). */
    internal fun Ability.withText(raw: String): Ability {
        val text = raw.lines().map { REMINDER.replace(it, "").trim() }.filter { it.isNotEmpty() }.joinToString("\n")
        return MilledCards.placed(ManaWords.placed(CostSpans.placed(TargetSpans.placed(when (this) {
            is Ability.Spell -> copy(text = text)
            is Ability.Activated -> copy(text = text)
            is Ability.Triggered -> copy(text = text)
            is Ability.Static -> copy(text = text)
            is Ability.SpecialAction -> copy(text = text)
            else -> this
        }), text), text), text)
    }

    /**
     * chunk 55: one leveler band as the static ability its level symbol stands for (CR 711.2a, b): "As long as this
     * creature has at least N1 level counters on it, but no more than N2, it has base power and toughness [P/T] and has
     * [abilities]." Null when its P/T box or one of its abilities can't be read.
     */
    private fun levelBand(header: String, lines: List<String>, sentences: Sentences): Ability? {
        val m = LEVEL_BAND.matchEntire(header) ?: return null
        val pt = LEVEL_PT.matchEntire(lines.firstOrNull() ?: return null) ?: return null
        val granted = lines.drop(1).map { REMINDER.replace(it, "").trim() }.flatMap { line ->
            keywordLine(line) ?: sentences.multi(line) ?: listOf(sentences.line(line) ?: return null)
        }
        if (granted.any { it is Ability.Unparsed }) return null
        // cr 04: level counters, not a Class's level (CR 711.7, 717.4)
        fun counters(n: Int) = arcanum.api.Condition.ObjectMatches(Objects.Self, arcanum.api.ObjectFilter.HasCounter(arcanum.api.CounterKind.Level, atLeast = n))
        val atLeast = counters(m.groupValues[1].toInt())
        val condition = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { most ->
            arcanum.api.Condition.And(listOf(atLeast, arcanum.api.Condition.Not(counters(most.toInt() + 1))))
        } ?: atLeast
        val mechanics = listOf<arcanum.api.Mechanic>(arcanum.api.Mechanic.SetPowerToughness(
            arcanum.api.Value.Fixed(pt.groupValues[1].toInt()), arcanum.api.Value.Fixed(pt.groupValues[2].toInt()))) +
            (if (granted.isEmpty()) emptyList() else listOf(arcanum.api.Mechanic.GainAbilities(granted)))
        return Ability.Static(mechanics, condition = condition, affects = Affected.Objects(Objects.Self))
    }

    /** eoe chunk 01: a station symbol's static ability (CR 722.2a) granting the abilities of its striation, [bodies] one line each, read
     * and, for a line of its own, as printed (its abilities keep that text, as a line of their own would; the static keeps the printed
     * lines as its text); null when one can't be read. */
    private fun stationSymbol(threshold: Int, bodies: List<Pair<String, String?>>, sentences: Sentences): Ability? {
        val granted = bodies.flatMap { (body, printed) ->
            val parsed = keywordLine(body) ?: sentences.multi(body) ?: listOf(sentences.line(body) ?: return null)
            if (printed == null) parsed else parsed.map { it.withText(printed) }
        }
        if (granted.any { it is Ability.Unparsed }) return null
        return Ability.Static(listOf(arcanum.api.Mechanic.GainAbilities(granted)), affects = Affected.Objects(Objects.Self),
            condition = stationed(threshold))
    }

    /** eoe: "this permanent has N or more charge counters on it" (CR 722.2a). */
    private fun stationed(threshold: Int): arcanum.api.Condition = arcanum.api.Condition.ObjectMatches(Objects.Self,
        arcanum.api.ObjectFilter.HasCounter(arcanum.api.KeywordExpansions.CHARGE, atLeast = threshold))

    /** eoe chunk 01: a station card's P/T box is part of the static ability of its striation (CR 722.2b): "… and is a creature with base
     * power and toughness [P/T] in addition to its other types". The striation is the one the station reminder names ("It's an artifact
     * creature at 12+."), else the highest. Being part of that ability, it isn't the face's power and toughness: off the battlefield the
     * card has none (CR 208.3). */
    private fun withStationPowerToughness(face: FaceDefinition, text: String): FaceDefinition {
        val power = (face.power as? arcanum.api.PrintedNumber.Fixed)?.value ?: return face
        val toughness = (face.toughness as? arcanum.api.PrintedNumber.Fixed)?.value ?: return face
        if (face.abilities.none { it == Keyword.Station }) return face
        val thresholds = face.abilities.mapNotNull { a -> a.stationThreshold() }
        // reaudit2: with no striation read, the P/T box is in one kept as printed text: still not the face's (CR 722.2b, 208.3)
        val threshold = STATION_CREATURE_AT.find(text)?.groupValues?.get(1)?.toInt() ?: thresholds.maxOrNull()
            ?: return face.copy(power = null, toughness = null)
        return face.copy(power = null, toughness = null, abilities = face.abilities.map { a ->
            if (a !is Ability.Static || a.stationThreshold() != threshold) a
            else a.copy(mechanics = listOf(arcanum.api.Mechanic.SetTypes(add = listOf(arcanum.api.CardType.Creature)),
                arcanum.api.Mechanic.SetPowerToughness(arcanum.api.Value.Fixed(power), arcanum.api.Value.Fixed(toughness))) + a.mechanics)
        })
    }

    private fun Ability.stationThreshold(): Int? = ((this as? Ability.Static)?.condition as? arcanum.api.Condition.ObjectMatches)
        ?.takeIf { it.objects == Objects.Self }?.let { (it.filter as? arcanum.api.ObjectFilter.HasCounter) }
        ?.takeIf { it.kind == arcanum.api.KeywordExpansions.CHARGE }?.atLeast

    /** blb chunk 05: a class level bar and its section's abilities (CR 717.2a), each with its printed line; null when the
     * cost or a line can't be read. */
    private fun classLevel(m: MatchResult, section: List<String>, sentences: Sentences): Ability? {
        val cost = sentences.cost(m.groupValues[1]) ?: return null
        val abilities = section.flatMap { raw ->
            val line = REMINDER.replace(raw, "").trim()
            val parsed = keywordLine(line) ?: sentences.multi(line) ?: listOf(sentences.line(line) ?: return null)
            if (parsed.any { it is Ability.Unparsed }) return null
            parsed.map { it.withText(raw) }
        }
        return Keyword.ClassLevel(cost, m.groupValues[2].toInt(), abilities)
    }

    /**
     * A keyword line is a list of keywords separated by ", " (or "; " when a keyword's own text has commas). It is
     * recognised by its first part being a known keyword and by not being a sentence: it has no final period, except
     * after an em dash cost ("Ward—Pay 3 life."). Further parts that aren't known keywords stay unparsed one by one.
     */
    private fun keywordLine(line: String): List<Ability>? {
        if (line.isEmpty() || (line.endsWith(".") && !line.contains('—'))) return null
        // CR 702.124j: "Partner with [name]", a name that may have a comma, alone on its line
        PARTNER_WITH.matchEntire(line)?.let { return listOf(Keyword.PartnerWith(it.groupValues[1])) }
        // fdn chunk 02: "Enchant creature, land, or planeswalker": one list of what it can enchant, not several keywords (CR 702.5a)
        if (line.startsWith("Enchant ")) keyword(line)?.let { return listOf(it) }
        // lci chunk 02: "Craft with a Dinosaur, a Merfolk, a Pirate, and a Vampire {4}": one keyword, its commas the materials' (CR 702.167a)
        if (line.startsWith("Craft with ")) keyword(line)?.let { return listOf(it) }
        // A keyword with an em-dash cost ("Flashback—{1}{U}, Pay 3 life.") is alone on its line; its commas are the cost's.
        val parts = when {
            line.contains("; ") -> line.split("; ")
            line.contains('—') -> listOf(line)
            else -> line.split(", ")
        }
        // dgm: "protection from white and from black" is two protection abilities (CR 702.16g); mh2 chunk 02: also first on its line
        val split = parts.flatMap { p ->
            PROTECTION_FROM_AND_FROM.matchEntire(p)?.let { m -> listOf("protection from " + m.groupValues[1], "protection from " + m.groupValues[2]) } ?: listOf(p)
        }.fold(mutableListOf<String>()) { out, p ->
            // isd chunk 06: "Protection from Vampires, from Werewolves, and from Zombies": one protection ability each (CR 702.16g)
            val more = PROTECTION_LIST_ITEM.matchEntire(p)?.takeIf { out.lastOrNull()?.let { PROTECTION.matchEntire(it) } != null }
            out += more?.let { "protection from " + it.groupValues[1] } ?: p
            out
        }
        val first = keyword(split.first()) ?: return null
        return listOf(first) + split.drop(1).map { keyword(it) ?: Ability.Unparsed(it) }
    }

    /** fin: "Gae Bolg — Equip {4}": a keyword line after a flavor word (CR 207.2d), which has no rules meaning. */
    private fun flavorKeywordLine(line: String): List<Ability>? {
        val m = FLAVOR_WORD.matchEntire(line)?.takeIf { RulesWords.isAbilityOrFlavorWord(it.groupValues[1]) } ?: return null
        return keywordLine(m.groupValues[2])?.takeIf { parts -> parts.none { it is Ability.Unparsed } }
    }

    /** chunk 33: "Kicker {X}. X can't be 0.": a keyword line, then a sentence about it on the same line. */
    private fun keywordThenSentence(line: String, sentences: Sentences): List<Ability>? {
        val dot = line.indexOf(". ").takeIf { it > 0 } ?: return null
        val keywords = keywordLine(line.substring(0, dot))?.takeIf { parts -> parts.none { it is Ability.Unparsed } } ?: return null
        // mid chunk 01: "Flashback—{3}{R}, Remove X loyalty counters from among planeswalkers you control. If you cast this spell this way, X can't be 0."
        // (only a spell cast with that keyword, CR 107.3)
        if (line.substring(dot + 2) == "If you cast this spell this way, X can't be 0.") {
            val keyword = keywords.singleOrNull() as? arcanum.api.Keyword ?: return null
            return keywords + Ability.Static(listOf(arcanum.api.Mechanic.XAtLeast(1, castWith = keyword.kind)), affects = arcanum.api.Affected.Objects(arcanum.api.Objects.Self))
        }
        return keywords + (sentences.line(line.substring(dot + 2)) ?: return null)
    }

    /** One keyword with its values, or null when [part] isn't exactly a known keyword written in its form. */
    fun keyword(part: String): Keyword? {
        // mh2 chunk 02: "Vanishing" without a number (CR 702.63b), read as 0
        if (part == "Vanishing") return Keyword.Vanishing(0)
        // mh2 chunk 11: "Protection from permanents with corruption counters on them" (CR 702.16a)
        Mh2.PROTECTION_FROM_WITH_COUNTERS.matchEntire(part)?.let { m ->
            val noun = Filters.noun(m.groupValues[1].removeSuffix("s")) ?: return null
            return Keyword.Protection(Filters.all(noun, arcanum.api.ObjectFilter.HasCounter(Counters.kind(m.groupValues[2]) ?: return null, atLeast = 1)))
        }
        // mh2 chunk 12: "Echo—Discard a card." (CR 702.30a): a cost that isn't mana
        Mh2.ECHO_COST.matchEntire(part)?.let { m -> return Keyword.Echo(Sentences(setOf("this card")).cost(m.groupValues[1]) ?: return null) }
        // ltr chunk 14: "nonbasic landwalk" (CR 702.14c)
        if (Ltr.NONBASIC_LANDWALK.matches(part))
            return Keyword.Landwalk(Filters.all(arcanum.api.ObjectFilter.Not(arcanum.api.ObjectFilter.Super(arcanum.api.Supertype.Basic)), arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Land)), part)
        // mh2 chunk 13: "artifact landwalk" (CR 702.14c); "Artifact landcycling {2}" (CR 702.29e)
        if (Mh2.ARTIFACT_LANDWALK.matches(part))
            return Keyword.Landwalk(Filters.all(arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Artifact), arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Land)), part)
        if (part.startsWith("Artifact landcycling ")) return Keyword.Typecycling(Filters.all(arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Artifact),
            arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Land)), "Artifact landcycling", Cost.mana(ManaCost.parse(part.removePrefix("Artifact landcycling ")) ?: return null))
        // mh2 chunk 10: "Reinforce X—{X}{G}{G}" (CR 702.77a)
        if (part.startsWith("Reinforce X—")) return Keyword.ReinforceX(Cost.mana(ManaCost.parse(part.removePrefix("Reinforce X—")) ?: return null))
        // tdm chunk 12: "hexproof from monocolored" (CR 702.11d)
        Tdm.HEXPROOF_FROM.matchEntire(part)?.let { m ->
            return Keyword.HexproofFrom(when (m.groupValues[1]) {
                "monocolored" -> arcanum.api.ObjectFilter.Monocolored
                "multicolored" -> arcanum.api.ObjectFilter.Multicolored
                // mh3 chunk 06: "hexproof from each color": from every object that has a colour (CR 702.11d, 105.2)
                "each color" -> arcanum.api.ObjectFilter.Not(arcanum.api.ObjectFilter.Colorless)
                // mh3 chunk 08: "hexproof from activated and triggered abilities": a quality of the abilities themselves (CR 702.11d, 702.11f)
                "activated abilities", "triggered abilities", "activated and triggered abilities" -> {
                    fun ability(kind: arcanum.api.AbilityKind) = arcanum.api.ObjectFilter.And(listOf(arcanum.api.ObjectFilter.Category(arcanum.api.ObjectCategory.StackAbility),
                        arcanum.api.ObjectFilter.AbilityOf(kind = kind)))
                    val kinds = listOfNotNull(arcanum.api.AbilityKind.Activated.takeIf { m.groupValues[1].startsWith("activated") },
                        arcanum.api.AbilityKind.Triggered.takeIf { m.groupValues[1].contains("triggered") }).map(::ability)
                    kinds.singleOrNull() ?: arcanum.api.ObjectFilter.Or(kinds)
                }
                // fdn chunk 05: "hexproof from black", "hexproof from instants" (a colour or a card type)
                else -> Filters.noun(m.groupValues[1].removeSuffix("s")) ?: return null
            })
        }
        // "Flashback—Sacrifice a Mountain." (CR 702.34a): a cost that isn't only mana.
        // spm: "Mayhem" without a cost (CR 702.187c)
        if (part == "Mayhem") return Keyword.Mayhem(null)
        FLASHBACK_COST.matchEntire(part)?.let { m ->
            return Keyword.Flashback(Sentences(setOf("this card")).cost(m.groupValues[1]) ?: return null)
        }
        // chunk 13: "Escalate—Discard a card." (CR 702.120a): a cost that isn't only mana.
        ESCALATE_COST.matchEntire(part)?.let { m ->
            return Keyword.Escalate(Sentences(setOf("this card")).cost(m.groupValues[1]) ?: return null)
        }
        // "Splice onto Arcane {1}{R}" (CR 702.47a): a quality, then a cost; mh1 chunk 05: a spell kind, "Splice onto instant or sorcery {2}{U}"
        SPLICE.matchEntire(part)?.let { m ->
            val cost = ManaCost.parse(m.groupValues[2]) ?: return null
            val onto = if (SPLICE_SUBTYPE.matches(m.groupValues[1])) arcanum.api.ObjectFilter.Sub(arcanum.api.Subtype(m.groupValues[1]))
                else Filters.spellKind(m.groupValues[1]) ?: return null
            return Keyword.Splice(onto, Cost.mana(cost))
        }
        // mh3 chunk 07: "Emerge from artifact {5}{B}{B}" (CR 702.119b): a permanent of that quality is sacrificed
        EMERGE_FROM.matchEntire(part)?.let { m ->
            val from = Filters.noun(m.groupValues[1]) ?: return null
            return Keyword.Emerge(Cost.mana(ManaCost.parse(m.groupValues[2]) ?: return null), from = from)
        }
        // mh3 chunk 06: "Prototype {3}{R} — 2/2" (CR 702.160a): the prototype's mana cost, power and toughness
        PROTOTYPE.matchEntire(part)?.let { m ->
            return Keyword.Prototype(Cost.mana(ManaCost.parse(m.groupValues[1]) ?: return null), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        // chunk 45: "Bestow—{R}, Collect evidence 6." (CR 702.103a): a cost that isn't only mana.
        BESTOW_COST.matchEntire(part)?.let { m ->
            return Keyword.Bestow(Sentences(setOf("this card")).cost(m.groupValues[1]) ?: return null)
        }
        // chunk 45: "Companion — Each permanent card in your starting deck has mana value 2 or less." (CR 702.139a)
        COMPANION.matchEntire(part)?.let { m ->
            return Keyword.CompanionAbility(m.groupValues[1], eachCard = companionCards(m.groupValues[1]), deck = companionDeck(m.groupValues[1]))
        }
        // blb chunk 02: "Gift a card", "Gift a tapped Fish" (CR 702.174d–i)
        GIFT.matchEntire(part)?.let { m ->
            return Keyword.Gift(when (m.groupValues[1]) {
                "a Food" -> arcanum.api.Gifted.Food
                "a card" -> arcanum.api.Gifted.Card
                "a tapped Fish" -> arcanum.api.Gifted.TappedFish
                "an extra turn" -> arcanum.api.Gifted.ExtraTurn
                "a Treasure" -> arcanum.api.Gifted.Treasure
                "an Octopus" -> arcanum.api.Gifted.Octopus
                else -> return null
            })
        }
        // chunk 25: "Enchant creature or Vehicle", "Enchant player" (CR 702.5a)
        ENCHANT.matchEntire(part)?.let { m ->
            return Keyword.Enchant(when (m.groupValues[1]) {
                "player" -> arcanum.api.TargetKind.Players(arcanum.api.PlayerFilter.Any)
                "opponent" -> arcanum.api.TargetKind.Players(arcanum.api.PlayerFilter.Opponent)
                else -> arcanum.api.TargetKind.Objects(Filters.noun(m.groupValues[1]) ?: return null)
            })
        }
        // mh3 chunk 08: "Kicker {G} and/or {1}{U}": two kicker costs, either, both or neither paid (CR 702.33b)
        KICKER_AND_OR.matchEntire(part)?.let { m ->
            return Keyword.Kicker(listOf(m.groupValues[1], m.groupValues[2]).map { Cost.mana(ManaCost.parse(it) ?: return null) })
        }
        // lci chunk 02: "Craft with artifact {5}{W}{W}" (CR 702.167a)
        Lci.CRAFT.matchEntire(part)?.let { m ->
            return Keyword.Craft(LciPhrases.craftMaterials(m.groupValues[1]) ?: return null, Cost.mana(ManaCost.parse(m.groupValues[2]) ?: return null), m.groupValues[1])
        }
        // chunk 30: "Affinity for artifacts" (CR 702.41a): a quality, kept as printed too.
        AFFINITY.matchEntire(part)?.let { m -> return Keyword.Affinity(Filters.noun(m.groupValues[1]) ?: return null, m.groupValues[1]) }
        // chunk 30: "Evoke—Exile a white card from your hand.", "Escape—{R}{R}, Exile eight other cards from your graveyard."
        // (CR 702.74a, 702.138a): a cost that isn't only mana.
        // eoe chunk 11: "Devour land 3": devour of another quality (CR 702.82c)
        Eoe.DEVOUR_QUALITY.matchEntire(part)?.let { m ->
            return Keyword.Devour(m.groupValues[2].toInt(), what = Filters.noun(m.groupValues[1]) ?: return null)
        }
        DASH_COST.matchEntire(part)?.let { m ->
            val cost = Sentences(setOf("this card")).cost(m.groupValues[2]) ?: return null
            // dsk chunk 06: "Equip—Sacrifice a creature." (CR 702.6a), "Ward—Discard a card." (CR 702.21a)
            return when (m.groupValues[1]) {
                "Evoke" -> Keyword.Evoke(cost)
                "Equip" -> Keyword.Equip(cost)
                "Ward", "ward" -> Keyword.Ward(cost)
                // eoe chunk 09: "Warp—{B}, Pay 2 life." (CR 702.185a)
                "Warp" -> Keyword.Warp(cost)
                // snc chunk 01: "Blitz—{2}{B}{B}, Pay 2 life." (CR 702.152a)
                "Blitz" -> Keyword.Blitz(cost)
                // dmr chunk 01: "Cycling—Pay 2 life." (CR 702.29a): a cost that isn't only mana
                "Cycling" -> Keyword.Cycling(cost)
                // dmr chunk 04: "Cumulative upkeep—Discard a card." (CR 702.24a): a cost that isn't mana
                "Cumulative upkeep" -> Keyword.CumulativeUpkeep(cost)
                // mh3 chunk 11: "Madness—Pay six {C}." (CR 702.35a)
                "Madness" -> Keyword.Madness(cost)
                // hou chunk 05: "Eternalize—{3}{U}{U}, Discard a card." (CR 702.129a): a cost that isn't only mana
                "Eternalize" -> Keyword.Eternalize(cost)
                // ktk chunk 01: "Morph—Reveal a white card in your hand." (CR 702.37a, c): what turning it face up costs, not only mana
                "Morph" -> Keyword.Morph(cost)
                "Megamorph" -> Keyword.Megamorph(cost)
                "Disguise" -> Keyword.Disguise(cost)
                else -> Keyword.Escape(cost)
            }
        }
        // hob chunk 06: "Equip Wizard {1}": attaches only to a creature of that subtype (CR 702.6a, 702.6e)
        // bro chunk 04: "Equip {2} or {B}": one equip ability, its cost either one (CR 702.6a, 601.2f)
        EQUIP_EITHER.matchEntire(part)?.let { m ->
            val options = listOf(m.groupValues[1], m.groupValues[2]).map { Cost.mana(ManaCost.parse(it) ?: return null) }
            return Keyword.Equip(Cost(listOf(arcanum.api.CostPart.OneOf(options))))
        }
        // snc chunk 05: "Equip planeswalker {1}" (CR 702.6e)
        EQUIP_PLANESWALKER.matchEntire(part)?.let { m ->
            return Keyword.Equip(Cost.mana(ManaCost.parse(m.groupValues[1]) ?: return null), planeswalker = true)
        }
        EQUIP_SUBTYPE.matchEntire(part)?.let { m ->
            if (m.groupValues[1] !in RulesWords.subtypes) return null
            return Keyword.Equip(Cost.mana(ManaCost.parse(m.groupValues[2]) ?: return null), onto = arcanum.api.ObjectFilter.Sub(arcanum.api.Subtype(m.groupValues[1])))
        }
        // stx chunk 04: "Equip creature token {1}", "Equip legendary creature {3}" ("Equip [quality] creature", CR 702.6c)
        EQUIP_QUALITY_CREATURE.matchEntire(part)?.let { m ->
            val onto = Filters.noun(m.groupValues[1]) ?: return null
            return Keyword.Equip(Cost.mana(ManaCost.parse(m.groupValues[2]) ?: return null), onto = onto)
        }
        // dsk chunk 06: "Plainscycling {2}", "Basic landcycling {1}" (CR 702.29e)
        TYPECYCLING.matchEntire(part)?.let { m ->
            val cost = ManaCost.parse(m.groupValues[2]) ?: return null
            val cards = when (val type = m.groupValues[1]) {
                "Basic land" -> Filters.noun("basic land") ?: return null
                else -> if (type in RulesWords.subtypes) arcanum.api.ObjectFilter.Sub(arcanum.api.Subtype(type)) else return null
            }
            return Keyword.Typecycling(cards, part.substringBefore(' ' + m.groupValues[2]), Cost.mana(cost))
        }
        // dmu chunk 01: "Kicker {B} and/or {R}": two kicker costs (CR 702.33b, d)
        Dmu.KICKER_AND_OR.matchEntire(part)?.let { m ->
            return Keyword.Kicker(m.groupValues.drop(1).map { Cost.mana(ManaCost.parse(it) ?: return null) })
        }
        // chunk 40: "Forestwalk", "Islandwalk" (CR 702.14a): a land type, then "walk"
        // m15 chunk 04: also inside a sentence, "with islandwalk"
        LANDWALK.matchEntire(part)?.let { m ->
            val type = m.groupValues[1].replaceFirstChar { it.uppercase() }
            if (type !in RulesWords.subtypes) return null
            return Keyword.Landwalk(arcanum.api.ObjectFilter.Sub(arcanum.api.Subtype(type)), type + "walk")
        }
        // chunk 50: "protection from blue", "protection from multicolored" (CR 702.16a)
        PROTECTION.matchEntire(part)?.let { m ->
            return Keyword.Protection(when (val quality = m.groupValues[1]) {
                "multicolored" -> arcanum.api.ObjectFilter.Multicolored
                "monocolored" -> arcanum.api.ObjectFilter.Monocolored
                "everything" -> arcanum.api.ObjectFilter.Any
                // m15 chunk 02: from every object that has a colour (CR 702.16h, 105.2); [separateProtections] makes it one ability for each colour
                "each color" -> arcanum.api.ObjectFilter.Not(arcanum.api.ObjectFilter.Colorless)
                // dmr chunk 06: "protection from the chosen color" (the color chosen as this permanent entered, CR 607.2a)
                "the chosen color" -> arcanum.api.ObjectFilter.OfColor(arcanum.api.ColorRef.Remembered("color"))
                // thb chunk 07b: Haktos: "protection from each mana value other than the chosen number" (the number chosen as it entered, CR 607.2d;
                // every object has a mana value, 0 for tokens and lands, CR 202.3)
                "each mana value other than the chosen number" -> arcanum.api.ObjectFilter.Not(
                    arcanum.api.ObjectFilter.ManaValue(arcanum.api.Comparison.Equal, arcanum.api.Value.Remembered("number")))
                // iko chunk 06a: "protection from each mana value of the chosen quality" (odd or even, chosen as it entered; zero is even, CR 702.16a)
                "each mana value of the chosen quality" -> arcanum.api.Value.Of(arcanum.api.NumericProperty.ManaValue, arcanum.api.Objects.Tested, arcanum.api.Combine.Single)
                    .let { arcanum.api.Condition.Odd(it) }.let { odd ->
                        arcanum.api.ObjectFilter.Where(arcanum.api.Condition.Or(listOf(
                            arcanum.api.Condition.And(listOf(arcanum.api.Condition.RememberedOption("quality", "odd"), odd)),
                            arcanum.api.Condition.And(listOf(arcanum.api.Condition.RememberedOption("quality", "even"), arcanum.api.Condition.Not(odd))))))
                    }
                // mh3 chunk 11: "protection from spells and from permanents that were cast this turn" (either quality, CR 702.16a; a
                // permanent was cast this turn when it entered this turn as a cast spell, CR 400.7d)
                else -> quality.split(" and from ").map { q ->
                    CAST_THIS_TURN.matchEntire(q)?.let { c -> Filters.all(Filters.noun(c.groupValues[1]) ?: return null, arcanum.api.ObjectFilter.WasCast(),
                        arcanum.api.ObjectFilter.ThisTurn(arcanum.api.EventPattern.ZoneChange(arcanum.api.ObjectFilter.Any, to = arcanum.api.Zone.Battlefield)))
                    } ?: Filters.noun(q) ?: return null
                }.let { if (it.size == 1) it.single() else arcanum.api.ObjectFilter.Or(it) }
            })
        }
        val lower = part.lowercase()
        val syntax = BY_LENGTH.firstOrNull { k ->
            lower.startsWith(k.lowercase) && (lower.length == k.lowercase.length || lower[k.lowercase.length] in " —")
        } ?: return null
        val rest = part.substring(syntax.text.length)
        return when (syntax) {
            is KeywordSyntax.None -> if (rest.isEmpty()) syntax.keyword else null
            is KeywordSyntax.Amount -> AMOUNT.matchEntire(rest)?.let { syntax.build(it.groupValues[1].toInt()) }
            is KeywordSyntax.Cost -> if (rest.startsWith(" ")) ManaCost.parse(rest.substring(1))?.let(syntax.build) else null
            is KeywordSyntax.AmountAndCost -> AMOUNT_AND_COST.matchEntire(rest)?.let { m ->
                ManaCost.parse(m.groupValues[2])?.let { syntax.build(m.groupValues[1].toInt(), it) }
            }
        }
    }

    /** chunk 45: "Each permanent card in your starting deck has mana value 2 or less": every card of the deck is either not
     * such a card or has that mana value. */
    private fun companionCards(condition: String): arcanum.api.ObjectFilter? {
        // iko chunk 03: "Your starting deck contains only cards with even mana values." / "… only cards with odd mana values and land cards."
        STARTING_DECK_CONTAINS_ONLY.matchEntire(condition)?.let { m ->
            val kinds = m.groupValues[1].split(" and ").map { Filters.noun(it) ?: return null }
            return if (kinds.size == 1) kinds.single() else arcanum.api.ObjectFilter.Or(kinds)
        }
        // iko chunk 03: "No card in your starting deck has more than one of the same mana symbol in its mana cost."
        if (condition == "No card in your starting deck has more than one of the same mana symbol in its mana cost.")
            return arcanum.api.ObjectFilter.Not(arcanum.api.ObjectFilter.RepeatedManaSymbol)
        val m = EACH_CARD_IN_STARTING_DECK.matchEntire(condition) ?: return null
        val cards = Filters.noun(m.groupValues[1]) ?: return null
        val quality = when {
            m.groupValues[2].isNotEmpty() -> arcanum.api.ObjectFilter.ManaValue(arcanum.api.Comparison.AtMost, arcanum.api.Value.Fixed(m.groupValues[2].toInt()))
            // iko chunk 03: "Each creature card in your starting deck is a Cat, Elemental, Nightmare, Dinosaur, or Beast card."
            m.groupValues[3].isNotEmpty() -> m.groupValues[3].split(LazyRegexes.OR_LIST).map { Filters.noun(it) ?: return null }
                .let { if (it.size == 1) it.single() else arcanum.api.ObjectFilter.Or(it) }
            // iko chunk 03: "Each permanent card in your starting deck has an activated ability." (keyword ones too: equip, cycling, CR 602.1)
            else -> arcanum.api.ObjectFilter.HasAbilityKind(arcanum.api.AbilityKind.Activated)
        }
        return arcanum.api.ObjectFilter.Or(listOf(arcanum.api.ObjectFilter.Not(cards), quality))
    }

    /** iko fixes: a companion condition on the starting deck as a whole (CR 702.139a): "Your starting deck contains at least twenty
     * cards more than the minimum deck size.", "Each nonland card in your starting deck has a different name." / "… shares a card type." */
    private fun companionDeck(condition: String): arcanum.api.DeckCondition? {
        STARTING_DECK_MORE_THAN_MINIMUM.matchEntire(condition)?.let { m ->
            return arcanum.api.DeckCondition.MoreThanMinimumSize(Numbers.count(m.groupValues[1]) ?: return null)
        }
        val m = EACH_CARD_IN_STARTING_DECK_TOGETHER.matchEntire(condition) ?: return null
        val cards = Filters.noun(m.groupValues[1]) ?: return null
        return if (m.groupValues[2] == "has a different name") arcanum.api.DeckCondition.DifferentNames(cards)
            else arcanum.api.DeckCondition.ShareACardType(cards)
    }

    /** Longest names first, so "Double strike" or "Multikicker" is never read as a shorter name. */
    private val KICKER_AND_OR = Regex("""Kicker ((?:\{[^}]+\})+) and/or ((?:\{[^}]+\})+)""")
    private val BY_LENGTH = KeywordSyntax.all.sortedByDescending { it.lowercase.length }
    private val LEVEL_BAND = Regex("""LEVEL (\d+)(?:-(\d+)|\+)""")
    /** A spree or tiered mode (CR 702.172a, 702.183a): "+ {1} — Counter target spell." */
    private val COST_MODE = Regex("""\+ ((?:\{[^}]+\})+) — (.+)""")
    private val PARTNER_WITH = Regex("""Partner with (.+)""")
    // woe chunk 08: "Choose one that hasn't been chosen —" (for this object)
    // znr chunk 05: "{1}: Choose one that hasn't been chosen this turn —"
    private val CHOOSE = Regex("""Choose (one|two|three|four)( or more| or both)?(?: that hasn't been chosen(?: this turn)?)?(?: —|\. You may choose the same mode more than once\.)""")
    private val FLASHBACK_COST = Regex("""Flashback—(.+?)\.?""")
    private val SPLICE = Regex("""Splice onto (.+?) (\{.+\})""")
    private val SPLICE_SUBTYPE = Regex("""[A-Z]\w*""")
    /** trk chunk 11: a reminder text broken over two lines ("(As this Saga enters and after your draw" / "step, add a lore counter. …)") is one
     * line, so the parenthesis is read as reminder text. */
    private fun joinBrokenReminders(text: String): String {
        if ('(' !in text) return text
        val out = mutableListOf<String>()
        for (line in text.split('\n')) {
            val last = out.lastOrNull()
            if (last != null && last.count { it == '(' } > last.count { it == ')' }) out[out.size - 1] = "$last $line" else out += line
        }
        return out.joinToString("\n")
    }

    private val REMINDER = Regex("""\s*\([^)]*\)""")
    private val AMOUNT = Regex(""" (\d+)""")
    private val AMOUNT_AND_COST = Regex(""" (\d+)—(.+)""")
    // chunk 25
    private val ENCHANT = Regex("""Enchant (.+)""")
    // chunk 13
    private val ESCALATE_COST = Regex("""Escalate—(.+?)\.?""")
    // chunk 30
    // trk chunk 06: also two words ("Affinity for artifact creatures")
    private val AFFINITY = Regex("""Affinity for (\w+(?: \w+)?)""")
    private val CAST_THIS_TURN = Regex("""(permanents|creatures) that were cast this turn""")
    private val DASH_COST = Regex("""(Evoke|Escape|Equip|Ward|ward|Warp|Blitz|Cycling|Cumulative upkeep|Madness|Eternalize|Morph|Megamorph|Disguise)—(.+?)\.?""")
    // dsk chunk 06
    private val TYPECYCLING = Regex("""([A-Z][a-z]+(?: land)?)cycling (\{.+\})""")
    // hob chunk 06
    private val EQUIP_PLANESWALKER = Regex("""Equip planeswalker (\{.+\})""")
    private val EQUIP_SUBTYPE = Regex("""Equip ([A-Z][a-z]+) (\{.+\})""")
    private val EQUIP_QUALITY_CREATURE = Regex("""Equip ([a-z]+ creature|creature token) (\{.+\})""")
    private val EQUIP_EITHER = Regex("""Equip ((?:\{[^}]+\})+) or ((?:\{[^}]+\})+)""")
    // chunk 40
    private val LANDWALK = Regex("""([A-Za-z][a-z]+)walk""")
    // chunk 45
    private val BESTOW_LINE = Regex("""(?m)^Bestow\b""")
    private val PROTOTYPE = Regex("""Prototype ((?:\{[^}]+\})+) — (\d+)/(\d+)""")
    private val BESTOW_COST = Regex("""Bestow—(.+?)\.?""")
    private val COMPANION = Regex("""Companion — (.+)""")
    private val EACH_CARD_IN_STARTING_DECK = Regex("""Each (.+?) in your starting deck (?:has mana value (\d+) or less|is an? (.+?) card|(has an activated ability))\.""")
    private val STARTING_DECK_CONTAINS_ONLY = Regex("""Your starting deck contains only (.+?)\.""")
    private val STARTING_DECK_MORE_THAN_MINIMUM = Regex("""Your starting deck contains at least (\w+) cards more than the minimum deck size\.""")
    private val EACH_CARD_IN_STARTING_DECK_TOGETHER = Regex("""Each (.+?) in your starting deck (has a different name|shares a card type)\.""")
    // chunk 50
    // isd chunk 06, otj chunk 12: also a creature type, "protection from Zombies", "protection from Coyotes" (CR 702.16a)
    // isd chunk 07: "protection from non-Human creatures"
    // mh3 chunk 11: "protection from spells and from permanents that were cast this turn": one ability of either quality
    // khm chunk 10: also "protection from God creatures" (a creature type and a card type, CR 702.16a)
    // vcube chunk 05: Emrakul, "protection from spells that are one or more colors" (only spells, not permanents, CR 702.16a)
    private val PROTECTION = Regex("""[Pp]rotection from ([A-Za-z]+(?: and from [a-z ]+)?|(?:non-)?[A-Z][a-z]+ [a-z]+|the chosen color|each color|each mana value other than the chosen number|each mana value of the chosen quality|[a-z]+ of the chosen type|[a-z]+ that are one or more colors|[a-z]+ (?:your opponents control|you control))""") // bng chunk 05a, thb chunk 07b, iko chunk 06a, vcube chunk 05, avr chunk 04b
    private val PROTECTION_LIST_ITEM = Regex("""(?:and )?from ([A-Za-z]+)""")
    // chunk 55
    private val LEVEL_PT = Regex("""(\d+)/(\d+)""")
    // blb chunk 06
    private val PAWPRINT_CHOOSE = Regex("""Choose up to (\w+) \{P\} worth of modes\. You may choose the same mode more than once\.""")
    private val PAWPRINT_MODE = Regex("""((?:\{P\})+) — (.+)""")
    // blb chunk 05
    // eoe chunk 01
    /** afr chunk 02: a line that rolls a die (CR 706.1a), before its results table. */
    private val DIE_ROLLED = Regex("""\b[Rr]oll an? d\d+\b""")
    private val STATION_SYMBOL = Regex("""(\d+)\+ \| (.+)""")
    private val STATION_CREATURE_AT = Regex("""It's an artifact creature at (\d+)\+\.""")
    private val CLASS_LEVEL = Regex("""((?:\{[^}]+\})+): Level (\d+)""")
    // fin
    private val FLAVOR_WORD = Regex("""([A-Z0-9][A-Za-z0-9,'!?\- ]+) — (.+)""")
    // blb chunk 02
    private val GIFT =Regex("""Gift (a Food|a card|a tapped Fish|an extra turn|a Treasure|an Octopus)""")
    /** "target creature card of an opponent's choice" (CR 601.2c). */
    private val OPPONENTS_CHOICE = Regex(""" of an opponent's choice\b""")
    private val TARGET_WORD = Regex("""\btargets?\b""")

    /** rvr fixes: [ability] with its target slot number [index] chosen by an opponent ([TargetSlot.chosenBy]); null unless the ability
     * has one slot for each of the [count] "target" words of its text, so the slot is known. */
    private fun chosenByOpponent(ability: Ability, index: Int, count: Int): Ability? {
        fun mark(i: arcanum.api.Instructions) = i.takeIf { it.targets.size == count && index in it.targets.indices }
            ?.let { it.copy(targets = it.targets.mapIndexed { n, slot -> if (n == index) slot.copy(chosenBy = arcanum.api.PlayerFilter.Opponent) else slot }) }
        return when (ability) {
            is Ability.Spell -> mark(ability.instructions)?.let { ability.copy(instructions = it) }
            is Ability.Triggered -> mark(ability.instructions)?.let { ability.copy(instructions = it) }
            is Ability.Activated -> mark(ability.instructions)?.let { ability.copy(instructions = it) }
            else -> null
        }
    }
}

/** Writes definitions back as oracle-style English, for checking parses against the original text. */
object OracleRenderer {
    fun render(ability: Ability): String = when (ability) {
        is Ability.Unparsed -> ability.text
        is Keyword.Kicker -> "Kicker " + ability.costs.joinToString(" and/or ") { cost(it) }
        is Keyword -> buildString {
            append(ability.text)
            if (ability is HasAmount) append(' ').append(ability.amount)
            if (ability is HasCost) append(if (ability is HasAmount) "—" else " ").append(cost(ability.cost))
            if (ability is Keyword.Mayhem) ability.cost?.let { append(' ').append(cost(it)) } // spm
        }
        else -> error("Rendering ${ability::class.simpleName} is not written yet")
    }

    /** Mana-only costs as printed; other costs are not rendered yet. */
    private fun cost(cost: Cost): String = cost.parts.joinToString(", ") { part ->
        (part as? CostPart.Mana)?.cost?.toString() ?: error("Rendering cost part $part is not written yet")
    }
}

// dgm
private val PROTECTION_FROM_AND_FROM = Regex("""[Pp]rotection from (\w+) and from (\w+)""")

private fun arcanum.api.Instructions.join(next: arcanum.api.Instructions): arcanum.api.Instructions {
    // rtr chunk 08: a later line's target named as an earlier one is a target of its own (CR 115.3): "second creature"
    var steps2 = next.steps
    val targets2 = next.targets.map { slot ->
        if (targets.none { it.name == slot.name }) slot else {
            val renamed = nextTargetName(slot.name, (targets + next.targets).map { it.name })
            steps2 = steps2.map { renameTargetSlot(it, slot.name, renamed) }
            slot.copy(name = renamed)
        }
    }
    return copy(targets = targets + targets2, steps = steps + steps2, replacements = replacements + next.replacements,
        announced = (announced + next.announced).distinct())
}

private fun Ability.isCastingCost() = this is Ability.Static &&
    mechanics.any { it is arcanum.api.Mechanic.AdditionalCost || it is arcanum.api.Mechanic.AlternativeCost }
