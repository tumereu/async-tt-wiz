package arcanum.parser

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Measure
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.SharedQuality
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.TokenSpec
import arcanum.api.Value
import arcanum.api.Zone

/** Number words ("a", "two", "seven") and ordinals. */
internal object Numbers {
    fun count(word: String): Int? = WORDS[word.lowercase()] ?: word.toIntOrNull()
    /** chunks 47, 50, 52: "first", "second", "third" ("your second card", "the third time"). */
    fun ordinal(word: String): Int? = ORDINALS[word.lowercase()]

    private val WORDS = mapOf("a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
        "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
        // snc fixes: "Untap fifteen tapped creatures you control"
        "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17,
        "eighteen" to 18, "nineteen" to 19,
        // gtc chunk 09
        "twenty" to 20,
        // ths chunk 05: "can block an additional ninety-nine creatures each combat"
        "ninety-nine" to 99,
        // hob chunk 10
        "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15)
    /** isd chunk 01: every counted number word above, for a regex alternation ("thirteen tapped 2/2 … tokens"). */
    val WORD_PATTERN: String = WORDS.keys.sortedByDescending { it.length }.joinToString("|")
    private val ORDINALS = mapOf("first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5,
        // msh
        "sixth" to 6, "seventh" to 7, "eighth" to 8, "ninth" to 9, "tenth" to 10,
        // eld chunk 06b: "the twelfth hour counter"
        "eleventh" to 11, "twelfth" to 12, "thirteenth" to 13, "fourteenth" to 14, "fifteenth" to 15, "sixteenth" to 16,
        "seventeenth" to 17, "eighteenth" to 18, "nineteenth" to 19, "twentieth" to 20)
}

/** Noun phrases naming objects and players ("nonbasic land", "a Mountain or Plains card", "creature you control"). */
private val HALF_ROUNDED = Regex("""half (.+), rounded (up|down)""")
private val TIMES = Regex("""(\w+) times (.+)""")
// znr chunk 06
private val PLUS_NUMBER = Regex("""(.+) plus (\w+)""")
private val NUMBER_PLUS = Regex("""(\w+) plus (.+)""")

internal object Filters {
    /**
     * "land", "nonbasic land", "Mountain or Plains", "basic land", "artifact, enchantment, or nonbasic land an opponent
     * controls", "land card with a basic land type", "legendary creature you control".
     */
    fun noun(phrase: String): ObjectFilter? = nounOf(phrase)?.let(::permanentOutsideBattlefield)

    /**
     * m19 chunk 06: the card a search looks for, without its article ("permanent card", "creature card", "card"): the cards are in a library,
     * graveyard or hand, so "permanent" there names the permanent types (CR 110.4a), never the battlefield category (Tezzeret, Artifice
     * Master's emblem: "search your library for a permanent card").
     */
    fun searchedCard(phrase: String): ObjectFilter? =
        noun(phrase.removeSuffix(" card").ifEmpty { "card" })?.let { permanentAsTypes(it, spell = false) }

    /**
     * lci sweep: "permanent" next to "spell" or a zone other than the battlefield names permanent types, not the battlefield
     * category (which never matches there): a "permanent spell" is an artifact, battle, creature, enchantment, or planeswalker spell
     * (CR 110.4b), a permanent card in a graveyard, hand, library or exile one of those or a land card (CR 110.4a): "counter target
     * noncreature permanent spell", "return a permanent card from your graveyard". Only filters that could never match change.
     */
    private fun permanentOutsideBattlefield(filter: ObjectFilter): ObjectFilter {
        val parts = (filter as? ObjectFilter.And)?.all ?: return filter
        return when {
            ObjectFilter.Category(arcanum.api.ObjectCategory.Spell) in parts -> permanentAsTypes(filter, spell = true)
            parts.any { it is ObjectFilter.InZone && it.zone != Zone.Battlefield } ->
                permanentAsTypes(filter, spell = false)
            else -> filter
        }
    }

    /** [filter] with "permanent" (on its own or in an "and") as the permanent types: of a spell (no land, CR 110.4b) or a card (CR 110.4a). */
    private fun permanentAsTypes(filter: ObjectFilter, spell: Boolean): ObjectFilter {
        val permanent = ObjectFilter.Category(arcanum.api.ObjectCategory.Permanent)
        val types = ObjectFilter.Or(PERMANENT_TYPES.filter { !spell || it != CardType.Land }.map { ObjectFilter.Type(it) })
        fun one(f: ObjectFilter): ObjectFilter = when (f) {
            permanent -> types
            ObjectFilter.Not(permanent) -> ObjectFilter.Not(types)
            else -> f
        }
        return if (filter is ObjectFilter.And) ObjectFilter.And(filter.all.map(::one)) else one(filter)
    }

    private fun nounOf(phrase: String): ObjectFilter? {
        // CR 701.54e: "your Ring-bearer"
        if (phrase == "your Ring-bearer" || phrase == "Your Ring-bearer") return MechanicWordings.yourRingBearer
        // m20 chunk 02a: Cerulean Drake: "spell that targets you", Hindering Light: "spell that targets you or a permanent you control" (one of its
        // targets is you or such a permanent, CR 115.1); read before "or" splits the phrase
        SPELL_THAT_TARGETS_YOU.matchEntire(phrase)?.let { m ->
            val objects = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { arcanum.api.Objects.Each(noun(it) ?: return null) }
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Targets(objects = objects, players = arcanum.api.Players.You))
        }
        // avr chunk 04c: Second Guess: "spell that's the second spell cast this turn": all players' spells counted together, in the order they were cast
        // (CR 601.2i); a copy isn't cast (CR 707.10)
        Avr.NTH_SPELL_CAST_THIS_TURN.matchEntire(phrase)?.let { m ->
            val earlier = (Numbers.ordinal(m.groupValues[2]) ?: return null) - 1
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.WasCast(),
                ObjectFilter.Where(Condition.Compare(Value.SpellsCastBefore(Objects.Tested), Comparison.Equal, Value.Fixed(earlier))))
        }
        // m19 chunk 02: Druid of Horns: "Aura spell that targets this creature" (an Aura spell targets what it will enchant, CR 303.4a, 115.1)
        SPELL_THAT_TARGETS_THIS.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Targets(objects = arcanum.api.Objects.Self))
        }
        LtrPhrases.noun(phrase)?.let { return it } // ltr
        Mh2Phrases.noun(phrase)?.let { return it } // mh2
        DftPhrases.noun(phrase)?.let { return it } // dft
        FinPhrases.noun(phrase)?.let { return it } // fin
        RvrPhrases.noun(phrase)?.let { return it } // rvr
        TdmPhrases.noun(phrase)?.let { return it } // tdm
        EoePhrases.noun(phrase)?.let { return it } // eoe
        SpmPhrases.noun(phrase)?.let { return it } // spm
        EclPhrases.noun(phrase)?.let { return it } // ecl
        SosPhrases.noun(phrase)?.let { return it } // sos
        TmtPhrases.noun(phrase)?.let { return it } // tmt
        MshPhrases.noun(phrase)?.let { return it } // msh
        FraPhrases.noun(phrase)?.let { return it } // fra
        InrPhrases.noun(phrase)?.let { return it } // inr
        MomPhrases.noun(phrase)?.let { return it } // mom
        OtjPhrases.noun(phrase)?.let { return it } // otj
        LciPhrases.noun(phrase)?.let { return it } // lci
        WoePhrases.noun(phrase)?.let { return it } // woe
        IsdPhrases.noun(phrase)?.let { return it } // isd
        NeoPhrases.noun(phrase)?.let { return it } // neo
        KhmPhrases.noun(phrase)?.let { return it } // khm
        IkoPhrases.noun(phrase)?.let { return it } // iko
        HouPhrases.noun(phrase)?.let { return it } // hou
        FrfPhrases.noun(phrase)?.let { return it } // frf
        // fdn chunk 08: "Kithkin spells and Soldier spells you cast": a spell of either kind (CR 601.2f)
        Fdn.X_SPELLS_AND_Y_SPELLS.matchEntire(phrase)?.let { m ->
            return ObjectFilter.Or(listOf(noun("${m.groupValues[1]} spells${m.groupValues[3]}") ?: return null, noun("${m.groupValues[2]} spells${m.groupValues[3]}") ?: return null))
        }
        // fdn chunk 11c: "red instant or sorcery spell": the colour describes both kinds (CR 202.2)
        Fdn.COLOR_TYPE_OR_TYPE.matchEntire(phrase)?.let { m ->
            return ObjectFilter.Or(listOf(noun("${m.groupValues[1]} ${m.groupValues[2]}${m.groupValues[4]}") ?: return null,
                noun("${m.groupValues[1]} ${m.groupValues[3]}${m.groupValues[4]}") ?: return null))
        }
        gtcNoun(phrase)?.let { return it }
        // dmr chunk 06: "permanent of that color" (the color this ability's "choose a color" named)
        OF_THAT_COLOR.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.OfColor(arcanum.api.ColorRef.Chosen("color")))
        }
        // fdn chunk 10a: "creatures you control of the chosen color" (the color chosen as this permanent entered, CR 105.1)
        OF_CHOSEN_COLOR.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.OfColor(arcanum.api.ColorRef.Remembered("color")))
        }
        // blb chunk 12: "creatures you control of the chosen type" (the creature type chosen as this permanent entered)
        OF_CHOSEN_TYPE.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Sub(arcanum.api.SubtypeRef.Remembered("type")))
        }
        // trk chunk 12: "a spell with the chosen name", "a source with the chosen name" (the name chosen as this permanent entered, CR 607.2d)
        WITH_CHOSEN_NAME.matchEntire(phrase)?.let { m ->
            val head = m.groupValues[1].removeArticle()
            val name = ObjectFilter.RememberedName("name")
            return if (head == "source") name else all(noun(head) ?: return null, name)
        }
        // trk chunk 06: "another creature with a Communicator attached to it" (an attachment of that kind, CR 301.5, 303.4)
        WITH_ATTACHED.matchEntire(phrase)?.let { m ->
            val attachment = noun(m.groupValues[2]) ?: return@let
            return all(noun(m.groupValues[1]) ?: return@let, ObjectFilter.Attached(attachments = attachment))
        }
        // one chunk 04: "creatures you control that are equipped" (have an Equipment attached, CR 301.5)
        THAT_ARE_EQUIPPED.matchEntire(phrase)?.let { m ->
            // khm chunk 04: also "that are enchanted" (an Aura attached) and "that are enchanted or equipped" (either, CR 303.4, 301.5)
            val kinds = listOf("equipped" to "Equipment", "enchanted" to "Aura").filter { it.first in m.groupValues[2] }.sortedBy { m.groupValues[2].indexOf(it.first) }.map {
                ObjectFilter.Attached(attachments = ObjectFilter.Sub(arcanum.api.Subtype(it.second)))
            }
            return all(noun(m.groupValues[1]) ?: return null, if (kinds.size == 1) kinds[0] else ObjectFilter.Or(kinds))
        }
        // snc chunk 05: "creature that's blocking this creature" (CR 509.1h)
        SNC_BLOCKING_THIS_CREATURE.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Blocking(Objects.Self))
        }
        // xln chunk 04: Admiral Beckett Brass, "nonland permanent controlled by a player who was dealt combat damage by three or more Pirates this
        // turn": that player was dealt combat damage this turn by that many different such sources, each counted once however often it dealt
        // damage, whoever controlled it (CR 120.1, 510.2)
        XLN_CONTROLLED_BY_PLAYER_DEALT_COMBAT_DAMAGE_BY.matchEntire(phrase)?.let { m ->
            val sources = noun(m.groupValues[3]) ?: return@let
            val atLeast = Numbers.count(m.groupValues[2]) ?: return@let
            val damage = EventPattern.Damage(sources, arcanum.api.RecipientFilter(players = PlayerFilter.Is(Players.Tested)), combat = true)
            val dealt = PlayerFilter.Where(Condition.HappenedThisTurn(damage, atLeast = atLeast, measure = Measure.Sources))
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.ControlledBy(dealt))
        }
        // xln chunk 04: "creature blocking or blocked by this creature" (either relation, CR 509.1h)
        XLN_BLOCKING_OR_BLOCKED_BY_THIS_CREATURE.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Or(listOf(ObjectFilter.Blocking(Objects.Self), ObjectFilter.BlockedBy(Objects.Self))))
        }
        // thb sweep: and the mirror, "creature blocked by this creature" (CR 509.1h)
        THB_BLOCKED_BY_THIS_CREATURE.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.BlockedBy(Objects.Self))
        }
        // blb chunk 12: "other creature you control that's a token or a Rabbit"; rvr chunk 02: "card that's an instant or sorcery"
        // iko chunk 03: also a list ("creature you control that's a Cat, Elemental, Nightmare, Dinosaur, or Beast")
        THATS_A_OR_A.matchEntire(phrase)?.let { m ->
            val kinds = m.groupValues[2].split(LazyRegexes.OR_LIST).map { noun(it.removePrefix("an ").removePrefix("a ")) ?: return null }
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Or(kinds))
        }
        OriPhrases.noun(phrase)?.let { return it } // ori
        // blb chunk 11: "creature you control with toughness greater than its power"
        // bro chunk 09: "creature you control with power equal to its toughness"
        TOUGHNESS_GREATER_THAN_POWER.matchEntire(phrase)?.let { m ->
            if (m.groupValues[2].startsWith("power")) return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Power(Comparison.Equal,
                Value.Of(arcanum.api.NumericProperty.Toughness, Objects.Tested, Combine.Single)))
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Toughness(Comparison.Greater,
                Value.Of(arcanum.api.NumericProperty.Power, Objects.Tested, Combine.Single)))
        }
        // blb chunk 09: "creature card you own in exile and in your graveyard"
        OWN_IN_EXILE_AND_GRAVEYARD.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.OwnedBy(PlayerFilter.You),
                ObjectFilter.Or(listOf(ObjectFilter.InZone(Zone.Exile), ObjectFilter.InZone(Zone.Graveyard))))
        }
        // stx chunk 07: "nonland cards you own in exile" (Kianne, Imbraham; with study counters on them: [WITH_COUNTERS] around it)
        OWN_IN_EXILE.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.OwnedBy(PlayerFilter.You), ObjectFilter.InZone(Zone.Exile))
        }
        // dsk chunk 01: "a Room card that doesn't have the same name as a Room you control" (CR 709.4a: either name)
        NOT_SAME_NAME_AS.matchEntire(phrase)?.let { m ->
            // cr 58, CR 201.2c: what has no name has no different name than anything, though it doesn't have the same name either
            if (m.groupValues[2] == "with a different name than each") return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.HasName,
                ObjectFilter.Not(ObjectFilter.SameNameAs(Objects.Each(noun(m.groupValues[3].removeArticle()) ?: return null))))
            // woe chunk 05: "another permanent you control": any permanent but the one tested (CR 201.2a)
            if (m.groupValues[3].startsWith("another ")) return all(noun(m.groupValues[1]) ?: return null,
                ObjectFilter.Not(ObjectFilter.SameNameAs(Objects.Each(noun(m.groupValues[3].removePrefix("another ")) ?: return null), other = true)))
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Not(ObjectFilter.SameNameAs(Objects.Each(noun(m.groupValues[3].removeArticle()) ?: return null))))
        }
        // dka chunk 02: "Curse attached to enchanted player": whoever controls it, the Aura that says it included (CR 303.4b); after the names above,
        // whose "a Curse attached to enchanted player" says what the name is compared with
        ATTACHED_TO_ENCHANTED_PLAYER.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Attached(toPlayers = Players.AttachedTo(Objects.Self)))
        }
        // m20 chunk 03c: Pattern Matcher: "a card with the same name as another creature you control" (shares a name with one of them, CR 201.2)
        SAME_NAME_AS_ONE.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.SameNameAs(Objects.Each(noun(m.groupValues[2].removeArticle()) ?: return null)))
        }
        // vow chunk 09: "basic land card that doesn't share a land type with a land you control" (with none of them, CR 205.3i)
        // afr chunk 12: "creature spell that doesn't share a creature type with a creature you control or a creature card in your graveyard"
        // (CR 205.3d)
        // avr chunk 03: "creature card that shares a creature type with a creature you control" (with any of them, CR 205.3m)
        SHARING_A_TYPE.matchEntire(phrase)?.let { m ->
            val quality = if (m.groupValues[3] == "land") arcanum.api.SharedQuality.LandType else arcanum.api.SharedQuality.CreatureType
            // "a creature you control or a creature card in your graveyard": two nouns, each with its own zone
            val alternatives = m.groupValues[4].split(Regex(""" or (?=an? )""")).map { noun(it.removeArticle()) }
            val with = if (alternatives.size > 1 && alternatives.all { it != null }) ObjectFilter.Or(alternatives.filterNotNull())
                else noun(m.groupValues[4].removeArticle()) ?: return null
            val shares = ObjectFilter.Shares(quality, Objects.Each(with))
            return all(noun(m.groupValues[1]) ?: return null, if (m.groupValues[2] == "shares") shares else ObjectFilter.Not(shares))
        }
        // stx chunk 03: "an instant or sorcery card that shares a color with this planeswalker" (its colors as the ability resolves, or as it last
        // existed, CR 105.4, 608.2h)
        SHARING_WITH_THIS.matchEntire(phrase)?.let { m ->
            val quality = when (m.groupValues[2]) {
                "color" -> arcanum.api.SharedQuality.Color
                "card type" -> arcanum.api.SharedQuality.CardType
                else -> arcanum.api.SharedQuality.CreatureType
            }
            // dka chunk 02: "… that shares a creature type with enchanted creature" (the one this is attached to, or was as it last existed)
            val with = if (m.groupValues[3].startsWith("this ")) Objects.Self else Objects.AttachedTo(Objects.Self)
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Shares(quality, with))
        }
        // mkm chunk 08: "creatures that don't have a name" (a face-down permanent has none, CR 708.2a)
        WITHOUT_A_NAME.matchEntire(phrase)?.let { m -> return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Not(ObjectFilter.HasName)) }
        // dsk chunk 08: "an instant or sorcery spell that targets only a single creature you control" (CR 115.7)
        TARGETS_ONLY_A_SINGLE.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.SingleTarget(noun(m.groupValues[2]) ?: return null, distinct = true)) // cr 05: CR 115.9c
        }
        // stx chunk 05: Killian, Ink Duelist: "spells you cast that target a creature" (any of its targets, CR 115.1)
        SPELLS_THAT_TARGET.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Targets(objects = Objects.Each(noun(m.groupValues[2]) ?: return null)))
        }
        // dsk chunk 07: "Insects and Spiders": either of two plural subtypes
        PLURAL_SUBTYPES_AND.matchEntire(phrase)?.let { m ->
            val a = noun(m.groupValues[1]); val b = noun(m.groupValues[2])
            if (a != null && b != null) return ObjectFilter.Or(listOf(a, b))
        }
        // dsk chunk 07: "any card" (CR 701.23a: a search for any card)
        if (phrase == "any card") return ObjectFilter.Category(arcanum.api.ObjectCategory.Card)
        // snc chunk 08: "spell you control that wasn't cast" (a copy, or a card put on the Stack, CR 707.10, 601.2a)
        // vow chunk 04: "spell that wasn't cast from its owner's hand" (a card is only ever in its owner's hand, CR 400.3)
        if (phrase.endsWith(" that wasn't cast from its owner's hand"))
            return all(noun(phrase.removeSuffix(" that wasn't cast from its owner's hand")) ?: return null, ObjectFilter.Not(ObjectFilter.WasCast(Zone.Hand)))
        if (phrase.endsWith(" that wasn't cast")) return all(noun(phrase.removeSuffix(" that wasn't cast")) ?: return null, ObjectFilter.Not(ObjectFilter.WasCast()))
        // mh3 chunk 05: "noncreature spells you cast from exile": cast from that zone (CR 601.2a); reaudit2: "from your hand/graveyard" is a card
        // you own (CR 400.3), not one cast from another player's hand or graveyard
        SPELLS_YOU_CAST_FROM.matchEntire(phrase)?.let { m ->
            val zone = when (m.groupValues[2]) { "exile" -> Zone.Exile; "your hand" -> Zone.Hand; else -> Zone.Graveyard }
            val owned = if (zone == Zone.Exile) null else ObjectFilter.OwnedBy(PlayerFilter.You)
            return all(*listOfNotNull(noun(m.groupValues[1]) ?: return null, ObjectFilter.WasCast(from = zone), owned).toTypedArray())
        }
        // dsk chunk 01: "creature spells you cast": spells a player cast are spells they control (CR 112.2)
        SPELLS_YOU_CAST.matchEntire(phrase)?.let { m -> return all(noun(m.groupValues[1] + " spell") ?: return null, ObjectFilter.ControlledBy(PlayerFilter.You)) }
        // blb gaps 2: "instant and sorcery spells you cast": each spell of either type
        // dom chunk 04: Jaya Ballard's emblem, "instant and sorcery spells" alone, also "Aura and Equipment spells" (types or subtypes; "colorless
        // spells and artifact spells" is read elsewhere)
        fun typeWord(word: String) = word in CARD_TYPES || word.first().isUpperCase()
        SPELLS_OF_TYPES_YOU_CAST.matchEntire(phrase)?.takeIf { it.groupValues[3].isNotEmpty() || (typeWord(it.groupValues[1]) && typeWord(it.groupValues[2])) }?.let { m ->
            val spells = noun(m.groupValues[1] + " or " + m.groupValues[2] + " spell") ?: return null
            return if (m.groupValues[3].isEmpty()) spells else all(spells, ObjectFilter.ControlledBy(PlayerFilter.You))
        }
        // blb gaps 2: "creature spells with {X} in their mana costs" (CR 107.3)
        WITH_X_IN_MANA_COST.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m -> return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.XInManaCost) }
        // m19 chunk 02: Sarkhan's Unsealing: "creature spell with power 4, 5, or 6": any of those, as "with mana value 4, 5, or 6"
        WITH_POWER_LIST.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            val each = m.groupValues[3].split(", ", "or ").filter { it.isNotBlank() }.map { Value.Fixed(it.trim().toInt()) }
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Or(each.map {
                if (m.groupValues[2] == "power") ObjectFilter.Power(Comparison.Equal, it) else ObjectFilter.Toughness(Comparison.Equal, it) }))
        }
        // dsk chunk 01: "creatures with power 3 or greater"
        WITH_POWER_OR_GREATER.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            val n = Value.Fixed(m.groupValues[3].toInt())
            val test = if (m.groupValues[2] == "power") ObjectFilter.Power(Comparison.AtLeast, n) else ObjectFilter.Toughness(Comparison.AtLeast, n)
            return all(noun(m.groupValues[1]) ?: return null, test)
        }
        // mkm chunk 07: "creature you control other than enchanted creature": any but the one this Aura or Equipment is attached to
        OTHER_THAN_ATTACHED.matchEntire(phrase)?.let { m ->
            return all(ObjectFilter.Not(ObjectFilter.Is(Objects.AttachedTo(of = Objects.Self))), noun(m.groupValues[1]) ?: return null)
        }
        // chunk 40: "another creature", "other Elves you control": any but this object
        OTHER.matchEntire(phrase)?.let { m ->
            val rest = noun(m.groupValues[1]) ?: return null
            // reaudit: "another creature or a token": the second alternative has its own article, so "another" belongs to the first
            // only (rules of English, CR 608.2c): a token copy of the card may pick itself as "a token"
            if (phrase.startsWith("another ") && ANOTHER_OR_ARTICLE.matches(phrase)) {
                val alternatives = (rest as? ObjectFilter.Or)
                    ?: ((rest as? ObjectFilter.And)?.all?.firstOrNull() as? ObjectFilter.Or)
                if (alternatives != null) {
                    val split = ObjectFilter.Or(listOf(all(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)), alternatives.any.first())) + alternatives.any.drop(1))
                    return if (rest is ObjectFilter.And) ObjectFilter.And(listOf(split) + rest.all.drop(1)) else split
                }
            }
            return all(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)), rest)
        }
        // chunks 31, 42: "creature card in your graveyard", "instant or sorcery card in your graveyard"
        // otj chunk 04: "black card from your graveyard" (a target slot of "exile up to one target … from your graveyard")
        IN_YOUR_GRAVEYARD.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))
        }
        // one chunk 10: "permanent cards in graveyards" (any player's)
        IN_GRAVEYARDS.matchEntire(phrase)?.let { m -> return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.InZone(Zone.Graveyard)) }
        // chunk 51: "artifact card with mana value equal to 1 plus the sacrificed artifact's mana value" (its last known
        // information, CR 608.2h)
        MANA_VALUE_PLUS_SACRIFICED.matchEntire(phrase)?.let { m ->
            val sacrificed = Value.Of(arcanum.api.NumericProperty.ManaValue, Objects.Bound(SACRIFICED), Combine.Single)
            return all(noun(m.groupValues[1]) ?: return null,
                ObjectFilter.ManaValue(Comparison.Equal, Value.Sum(listOf(Value.Fixed(m.groupValues[2].toInt()), sacrificed))))
        }
        // chunk 14: "instant or sorcery spell": the head noun covers both alternatives.
        OR_SPELL.matchEntire(phrase)?.let { m -> return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Category(arcanum.api.ObjectCategory.Spell)) }
        // chunk 14: "permanent card" (CR 110.4a): an artifact, battle, creature, enchantment, land, or planeswalker card.
        if (phrase == "permanent card" || phrase == "permanent cards") return ObjectFilter.Or(PERMANENT_TYPES.map { ObjectFilter.Type(it) })
        // woe chunk 07, dmu chunk 05: "permanent spell" (CR 110.4b): an artifact, battle, creature, enchantment, or planeswalker spell (a spell
        // isn't a permanent)
        if (phrase == "permanent spell" || phrase == "permanent spells")
            return all(ObjectFilter.Or(PERMANENT_TYPES.filter { it != CardType.Land }.map { ObjectFilter.Type(it) }), ObjectFilter.Category(arcanum.api.ObjectCategory.Spell))
        // chunk 42: "nonland permanent card"
        QUALIFIED_PERMANENT_CARD.matchEntire(phrase)?.let { m -> return all(noun(m.groupValues[1]) ?: return null, noun("permanent card")!!) }
        // dmu chunk 05: "white permanent spell": a spell of a permanent type (CR 110.4b), not a permanent (one on the battlefield)
        QUALIFIED_PERMANENT_SPELL.matchEntire(phrase)?.let { m -> return all(noun(m.groupValues[1]) ?: return null, noun("permanent spell")!!) }
        ON_THE_BATTLEFIELD.matchEntire(phrase)?.let { m -> return noun(m.groupValues[1]) }

        // blb chunk 08: "creature you control without flying", "… that entered the battlefield this turn"
        WITHOUT_KEYWORD.matchEntire(phrase)?.let { m ->
            // afr chunk 10: also a list, "without first strike, double strike, or vigilance" (none of them)
            val keywords = m.groupValues[2].split(WITHOUT_KEYWORD_LIST).map { OracleParser.keyword(it.replaceFirstChar { c -> c.uppercase() }) }
            if (keywords.all { it != null }) {
                val base = noun(m.groupValues[1]) ?: return null
                return all(base, *keywords.map { ObjectFilter.Not(hasKeyword(it!!)) }.toTypedArray())
            }
        }
        ENTERED_THIS_TURN.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, to = Zone.Battlefield)))
        }
        // rtr chunk 05: "creature that dealt damage this turn" (the source of a damage event)
        DEALT_DAMAGE_THIS_TURN_AS_SOURCE.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Any, arcanum.api.RecipientFilter()),
                role = arcanum.api.EventRole.Source))
        }
        // blb chunk 06: "creature an opponent controls that was dealt damage this turn"
        DEALT_DAMAGE_THIS_TURN.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Any, arcanum.api.RecipientFilter()),
                // fin chunk 02: the creature dealt the damage, not one that dealt it
                role = arcanum.api.EventRole.Object))
        }
        // blb chunk 05: "equipped creatures you control" (plural: every creature with an Equipment; "equipped creature" is the
        // one this Equipment is attached to, CR 301.5)
        // thb chunk 12: "enchanted creatures or enchantment creatures" lists alternatives: "enchanted" belongs to the first one only
        EQUIPPED_PLURAL.matchEntire(phrase)?.takeUnless { " or " in it.groupValues[2] && !CONTROLLED.containsMatchIn(it.groupValues[2]) }?.let { m ->
            val attachment = ObjectFilter.Sub(Subtype(if (m.groupValues[1] == "equipped") "Equipment" else "Aura"))
            return all(ObjectFilter.Attached(attachments = attachment), noun(m.groupValues[2]) ?: return null)
        }
        // blb chunk 05: "permanents you control with counters on them" (any kind)
        WITH_ANY_COUNTERS.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m -> return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.HasCounter(null, atLeast = 1)) }
        // tla chunk 03: "creature with no counters on it"
        WITH_NO_COUNTERS.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m -> return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.Not(ObjectFilter.HasCounter(null, atLeast = 1))) }
        // chunk 21: "creatures you control with +1/+1 counters on them"
        WITH_COUNTERS.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            val kind = Counters.kind(m.groupValues[2]) ?: return null
            return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.HasCounter(kind, atLeast = 1))
        }
        // rna chunk 05: "land with an activated ability that isn't a mana ability" (one ability both activated and not a mana ability, CR 605.1a)
        WITH_A_NON_MANA_ACTIVATED_ABILITY.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.HasAbilityKind(arcanum.api.AbilityKind.Activated, except = arcanum.api.AbilityKind.Mana))
        }
        // mid chunk 10: "artifact card with a mana ability" (CR 605.1a); "card with flashback or disturb" (either keyword)
        WITH_A_MANA_ABILITY.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.HasAbilityKind(arcanum.api.AbilityKind.Mana))
        }
        // znr chunk 01: "card with a kicker ability" (a keyword ability, CR 702.33a)
        WITH_A_KEYWORD_ABILITY.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            val keyword = KEYWORDS_NAMED_WITHOUT_COST[m.groupValues[2]]?.let { ObjectFilter.HasKeyword(it) } ?: OracleParser.keyword(m.groupValues[2])?.let(::hasKeyword) ?: return@let
            return and(noun(m.groupValues[1]) ?: return null, keyword)
        }
        WITH_KEYWORD_OR_KEYWORD.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            // m15 sweep: "flying or islandwalk" is no other landwalk (CR 702.14a)
            fun has(word: String) = OracleParser.keyword(word)?.let(::hasKeyword) ?: KEYWORDS_NAMED_WITHOUT_COST[word]?.let { ObjectFilter.HasKeyword(it) }
            val first = has(m.groupValues[2]) ?: return@let
            val second = has(m.groupValues[3]) ?: return@let
            return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.Or(listOf(first, second)))
        }
        // chunk 47: "creatures with decayed": a keyword ability (CR 702)
        // fdn chunk 22: not "an instant card or a card with flash": the alternative after " or a" has its own noun, the " or " split owns it
        WITH_KEYWORD.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            OracleParser.keyword(m.groupValues[2])?.let { keyword -> return and(noun(m.groupValues[1]) ?: return null, hasKeyword(keyword)) }
            // mkm chunk 07: "creatures you control with disguise": a keyword that has a cost, named without it (CR 702.168a)
            KEYWORDS_NAMED_WITHOUT_COST[m.groupValues[2]]?.let { kind -> return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.HasKeyword(kind)) }
            // one chunk 02: "creature you control with toxic": a keyword that takes a number, named alone (any toxic value, CR 702.164)
            AMOUNT_KEYWORD_KINDS.firstOrNull { it.text.equals(m.groupValues[2], ignoreCase = true) }
                ?.let { kind -> return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.HasKeyword(kind)) }
        }
        // chunk 20: "artifact and/or enchantment" is either of them
        if (phrase.contains(" and/or ")) return noun(phrase.replace(" and/or ", " or "))
        // chunk 31: "card from a graveyard"
        // snc chunk 14: "spell, nonland permanent, or card in a graveyard": the zone belongs to the last alternative only when the
        // alternatives before it are complete nouns of their own (a spell and a permanent are never in a graveyard, CR 110.1, 405.1)
        // stx close: "nonland permanent or card in a graveyard with mana value 2 or less" too (the "with" applies to both, CR 109.2)
        FROM_A_GRAVEYARD_LAST_ALTERNATIVE.matchEntire(phrase)?.let { m ->
            val earlier = m.groupValues[1].split(", ").map { noun(it) ?: return null }
            val last = noun(m.groupValues[2]) ?: return null
            return ObjectFilter.Or(earlier + all(last, ObjectFilter.InZone(Zone.Graveyard)))
        }
        FROM_A_GRAVEYARD.matchEntire(phrase)?.let { m -> return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.InZone(Zone.Graveyard)) }
        // chunk 32: "creature card with power 2 or less", "… with toughness 2 or less"
        // bro chunk 05: not "a Plains card or a creature card with mana value 3 or less": an alternative after " or a" has its own noun and
        // its own "with", the " or " split owns it
        WITH_POWER_OR_TOUGHNESS.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            val n = Value.Fixed(m.groupValues[3].toInt())
            // blb chunk 01: "… or greater"
            val comparison = if (m.groupValues[4] == "greater") Comparison.AtLeast else Comparison.AtMost
            val test = if (m.groupValues[2] == "power") ObjectFilter.Power(comparison, n) else ObjectFilter.Toughness(comparison, n)
            return all(noun(m.groupValues[1]) ?: return null, test)
        }
        // dmu chunk 06: "creature with total power and toughness 5 or less" (its power plus its toughness)
        WITH_TOTAL_POWER_AND_TOUGHNESS.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            val total = Value.Sum(listOf(Value.Of(arcanum.api.NumericProperty.Power, Objects.Tested, arcanum.api.Combine.Single),
                Value.Of(arcanum.api.NumericProperty.Toughness, Objects.Tested, arcanum.api.Combine.Single)))
            val comparison = if (m.groupValues[3] == "greater") Comparison.AtLeast else Comparison.AtMost
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Where(Condition.Compare(total, comparison, Value.Fixed(m.groupValues[2].toInt()))))
        }
        // iko chunk 03: "creature card with an even mana value", "cards with odd mana values" (zero is even)
        WITH_ODD_OR_EVEN_MANA_VALUE.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            val odd = Condition.Odd(Value.Of(arcanum.api.NumericProperty.ManaValue, Objects.Tested, Combine.Single))
            val parity = ObjectFilter.Where(if (m.groupValues[2] == "odd") odd else Condition.Not(odd))
            // "a source with an odd mana value": any object (CR 609.7)
            return if (m.groupValues[1] == "source") parity else and(noun(m.groupValues[1]) ?: return null, parity)
        }
        WITH_MANA_VALUE.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            // mh3 chunk 01: "with mana value 4, 5, or 6": any of those; dmu chunk 04: "with mana value 1 or 2"
            if (m.groupValues[2].contains(" or ")) return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.Or(m.groupValues[2].split(", ", "or ")
                .filter { it.isNotBlank() }.map { ObjectFilter.ManaValue(arcanum.api.Comparison.Equal, Value.Fixed(it.trim().toInt())) }))
            val value = if (m.groupValues[2] == "X") Value.Announced(name = "X") else Value.Fixed(m.groupValues[2].toInt())
            // blb gaps 2: "… or greater"
            val comparison = when (m.groupValues[3]) { "" -> arcanum.api.Comparison.Equal; " or greater" -> arcanum.api.Comparison.AtLeast; else -> arcanum.api.Comparison.AtMost }
            return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.ManaValue(comparison, value))
        }
        WITH_POWER_OR_TOUGHNESS_AT_MOST.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            val n = Value.Fixed(m.groupValues[2].toInt())
            // blb chunk 10: "… or greater"
            val c = if (m.groupValues[3] == "greater") arcanum.api.Comparison.AtLeast else arcanum.api.Comparison.AtMost
            return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.Or(listOf(ObjectFilter.Power(c, n), ObjectFilter.Toughness(c, n))))
        }
        // blb chunk 10: "attacking, blocking, or tapped creature": statuses as alternatives, the noun for all of them
        STATUS_ALTERNATIVES.matchEntire(phrase)?.let { m ->
            val statuses = m.groupValues[1].split(LazyRegexes.OR_LIST).map { word(it) ?: return null }
            return all(ObjectFilter.Or(statuses), noun(m.groupValues[2]) ?: return null)
        }
        // iko chunk 03: "other nonland permanents you own and control" (CR 108.3, 108.4)
        OWNED_AND_CONTROLLED.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.OwnedBy(PlayerFilter.You), ObjectFilter.ControlledBy(PlayerFilter.You))
        }
        // otj chunk 11: "creatures you control but don't own" (CR 108.3, 108.4)
        CONTROLLED_NOT_OWNED.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.ControlledBy(PlayerFilter.You), ObjectFilter.Not(ObjectFilter.OwnedBy(PlayerFilter.You)))
        }
        // m20 chunk 03c: Agent of Treachery: "permanents you don't own" (CR 108.3)
        NOT_OWNED.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Not(ObjectFilter.OwnedBy(PlayerFilter.You)))
        }
        // mkm chunk 01: "permanent you own but don't control"
        Mkm.OWNED_NOT_CONTROLLED.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.OwnedBy(PlayerFilter.You), ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))
        }
        // dsk chunk 09: "creatures and/or enchantments you own"
        // ktk chunk 04: "a nontoken creature an opponent owns" (CR 108.3)
        OWNED.matchEntire(phrase)?.let { m ->
            val owner = if (m.groupValues[2] == "you own") PlayerFilter.You else PlayerFilter.Opponent
            noun(m.groupValues[1].replace(" and/or ", " or "))?.let { return and(it, ObjectFilter.OwnedBy(owner)) }
        }
        // akh sweep: not when "you control" ends the number the last alternative is compared with ("a land card or a creature card with mana value less
        // than or equal to the number of creatures you control"): the " or " split below owns it
        CONTROLLED.matchEntire(phrase)?.takeUnless { m -> GTC_WITH_POWER_AT_MOST_VALUE.matchEntire(m.groupValues[1])?.let { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) } == true }?.let { m ->
            val who = when (m.groupValues[2]) {
                "you control" -> PlayerFilter.You
                "an opponent controls" -> PlayerFilter.Opponent
                "you don't control" -> PlayerFilter.Not(PlayerFilter.You) // chunk 33
                "your opponents control" -> PlayerFilter.Opponent // dsk chunk 06
                "that player controls" -> PlayerFilter.Is(Players.EventPlayer) // dsk chunk 07: in a trigger, the event's player
                // dsk chunk 09: in an attack trigger of this creature (CR 506.2)
                "defending player controls" -> PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))
                // isd chunk 03: the player a Curse enchants (CR 303.4e)
                "enchanted player controls" -> PlayerFilter.Is(Players.AttachedTo(Objects.Self))
                else -> return null
            }
            return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.ControlledBy(who))
        }
        WITH_BASIC_LAND_TYPE.matchEntire(phrase)?.let { m ->
            return and(noun(m.groupValues[1]) ?: return null, ObjectFilter.Or(BASIC_LAND_TYPES.map { ObjectFilter.Sub(Subtype(it)) }))
        }
        // m21 chunk 04a: "a card named A and/or a card named B" is two names, never one
        NAMED.matchEntire(phrase)?.takeIf { !it.groupValues[1].contains(" and/or a card named ") }?.let { m ->
            val zone = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { if (it == " in each graveyard") ObjectFilter.InZone(Zone.Graveyard) else return null }
            return listOfNotNull(ObjectFilter.Named(m.groupValues[1]), zone).let { it.singleOrNull() ?: all(*it.toTypedArray()) }
        }
        // cr 43: Pyromancer's Gauntlet: "red instant or sorcery spell you control or a red planeswalker": an alternative with an article of its own is
        // a noun of its own; what stands beside the other alternatives' "or" (a colour, "spell", "you control") describes each of those, and only
        // those (CR 105.2). A list with commas alone ("an artifact, an enchantment, or a land") is split below
        if (phrase.contains(" or ")) {
            val own = phrase.split(OR_WITH_ARTICLE)
            if (own.size > 1 && own.any { " or " in it } && own.all { ", " !in it || " or " in it }) {
                val nouns = own.map { noun(it.removeArticle()) }
                if (null !in nouns) return ObjectFilter.Or(nouns.flatMap { (it as? ObjectFilter.Or)?.any ?: listOfNotNull(it) })
            }
        }
        // chunk 26: "blue or black creature": colours as alternatives, the noun for all of them
        COLOR_ALTERNATIVES.matchEntire(phrase)?.let { m ->
            val colors = m.groupValues[1].split(LazyRegexes.OR_LIST).map { ObjectFilter.OfColor(COLORS[it] ?: return null) }
            return all(ObjectFilter.Or(colors), noun(m.groupValues[2]) ?: return null)
        }
        // chunk 20: "1/1 creature": power and toughness as printed in the phrase
        WITH_POWER_TOUGHNESS.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[3]) ?: return null,
                ObjectFilter.Power(arcanum.api.Comparison.Equal, Value.Fixed(m.groupValues[1].toInt())),
                ObjectFilter.Toughness(arcanum.api.Comparison.Equal, Value.Fixed(m.groupValues[2].toInt())))
        }
        // chunk 32: "instant or sorcery spell": the alternatives share the noun "spell".
        if (phrase.contains(" or ") && phrase.endsWith(" spell"))
            return all(noun(phrase.removeSuffix(" spell")) ?: return null, ObjectFilter.Category(arcanum.api.ObjectCategory.Spell))
        // chunk 36: "creatures with flying or reach": keyword abilities as alternatives
        WITH_KEYWORDS.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            val keywords = m.groupValues[2].split(LazyRegexes.OR_LIST).map { OracleParser.keyword(it) }
            if (keywords.all { it != null }) {
                val has = keywords.map { hasKeyword(it!!) }
                return all(noun(m.groupValues[1]) ?: return null, has.singleOrNull() ?: ObjectFilter.Or(has))
            }
        }
        // inr chunk 10: "attacking Wolf or Werewolf": a leading status or colour describes every creature-type alternative
        if (phrase.contains(" or ")) {
            val list = phrase.split(LazyRegexes.OR_LIST).filter { it.isNotEmpty() }.map { it.removeArticle() }
            val first = list.first().split(' ')
            val modifiers = first.dropLast(1)
            if (list.size > 1 && modifiers.isNotEmpty() && modifiers.all { it[0].isLowerCase() && it !in CARD_TYPES } &&
                (listOf(first.last()) + list.drop(1)).all { it in RulesWords.subtypes && it[0].isUpperCase() })
                return all(ObjectFilter.Or((listOf(first.last()) + list.drop(1)).map { ObjectFilter.Sub(Subtype(it)) }),
                    *modifiers.map { word(it) ?: return null }.toTypedArray())
        }
        // otj chunk 01: "multicolored instant or sorcery": a leading colour word describes every card-type alternative (CR 105.2)
        // m21 chunk 02: also before a plural noun: "red instant or sorcery cards" (from "red instant and/or sorcery cards")
        if (phrase.contains(" or ")) {
            val list = phrase.removeSuffix(" cards").split(LazyRegexes.OR_LIST).filter { it.isNotEmpty() }.map { it.removeArticle() }
            val first = list.first().split(' ')
            // eld chunk 13: also "Adventure instant or sorcery" (Adventure is a subtype of instant and sorcery cards only, CR 716.1): both alternatives are Adventures
            // eld sweep: also a status, "token" or "snow" ("tapped artifact or creature", "snow artifact or creature"): like a colour, it
            // describes every alternative, as "nontoken creature or planeswalker" already reads
            if (list.size > 1 && first.size == 2 && (first[0] == "multicolored" || first[0] == "monocolored" || first[0] in COLORS || first[0] == "Adventure" ||
                    first[0] in LEADING_OVER_OR) && (listOf(first[1]) + list.drop(1)).all { it in CARD_TYPES })
                return all(ObjectFilter.Or((listOf(first[1]) + list.drop(1)).map { word(it) ?: return null }), word(first[0]) ?: return null)
        }
        // mh1 fixes: such a leading word describes every alternative also when they aren't all card types: "attacking creature or Vehicle",
        // "tapped Merfolk or Kithkin creature" (creature types sharing a card-type noun, CR 205.3m), "tapped Pirates or Vehicles" (from
        // "tapped Pirates and/or Vehicles"); an alternative with an article of its own ("tapped creature or a Vehicle") is a noun of its own
        if (phrase.contains(" or ") && !OR_AN_ALTERNATIVE.containsMatchIn(phrase)) {
            val leading = phrase.substringBefore(' ')
            val rest = phrase.substringAfter(' ')
            val alternatives = rest.split(LazyRegexes.OR_LIST).filter { it.isNotEmpty() }
            fun head(word: String) = singular(word).let { it in CARD_TYPES || (it in RulesWords.subtypes && it[0].isUpperCase()) }
            val last = alternatives.last().split(' ')
            if ((leading in LEADING_OVER_OR || leading in COLORS || leading == "multicolored" || leading == "monocolored") && alternatives.size > 1 &&
                alternatives.dropLast(1).all { ' ' !in it && head(it) } && head(last[0]) && (last.size == 1 || (last.size == 2 && singular(last[1]) in CARD_TYPES)))
                return all(noun(rest) ?: return null, word(leading) ?: return null)
        }
        // inr chunk 07: "Angel or Human creature card": the creature types are the alternatives, the rest describes both (CR 205.3m)
        // khm fixes: also a supertype or colour before the creature type next to the noun: "snow or Zombie creatures" are creatures that are
        // snow or Zombies, not snow permanents or Zombie creatures (CR 205.4a); "a Bird, Chocobo, or basic land card" lists nouns (unchanged)
        if (phrase.contains(" or ")) {
            val list = phrase.split(LazyRegexes.OR_LIST).filter { it.isNotEmpty() }
            val last = list.last().split(' ')
            val alternatives = list.dropLast(1).map { it.removeArticle() } + last.first()
            if (list.size > 1 && last.size > 1 && singular(last[1]) in CARD_TYPES && alternatives.last().let { it in RulesWords.subtypes && it[0].isUpperCase() } &&
                alternatives.all { (it in RulesWords.subtypes && it[0].isUpperCase()) || it in SUPERTYPES || it in COLORS })
                return all(ObjectFilter.Or(alternatives.map { if (it[0].isUpperCase()) ObjectFilter.Sub(Subtype(it)) else word(it) ?: return null }),
                    noun(last.drop(1).joinToString(" ")) ?: return null)
        }
        // "artifact, enchantment, or nonbasic land": alternatives. "nonartifact, nonland card": all of them.
        // bro chunk 05: "3 or less" inside an alternative isn't one
        if (phrase.contains(" or ")) {
            val list = phrase.split(OR_LIST_NOT_COMPARISON).filter { it.isNotEmpty() }
            if (list.size < 2) return null
            // thb chunk 08b: "enchanted creature or enchantment creature": beside bare class nouns, "enchanted X" is any X with an Aura attached
            // (CR 303.4), not the one this object enchants; "this creature or enchanted creature" and "equipped creature or a creature …" stay
            val indefinite = list.any { Thb.ATTACHED_ADJECTIVE.matches(it) } && list.none { DEFINITE_OR_ARTICLE.containsMatchIn(it) }
            return ObjectFilter.Or(list.map { alternative ->
                // jou chunk 05: "an enchantment or an enchanted permanent": with an article of its own, any such permanent whatever stands beside it
                val own = INDEFINITE_ATTACHED.matchEntire(alternative)?.groupValues?.get(1)
                Thb.ATTACHED_ADJECTIVE.matchEntire(own ?: alternative)?.takeIf { indefinite || own != null }?.let { a ->
                    all(noun(a.groupValues[2]) ?: return null,
                        ObjectFilter.Attached(attachments = ObjectFilter.Sub(Subtype(if (a.groupValues[1] == "equipped") "Equipment" else "Aura"))))
                } ?: noun(alternative.removeArticle()) ?: return null
            })
        }
        // blb chunk 08: "Rabbits, Bats, Birds, and Mice": a list of creature types is any of them (CR 205.3m)
        if (phrase.contains(", and ")) {
            val items = phrase.split(LazyRegexes.AND_LIST).map { singular(it) }
            if (items.all { it in RulesWords.subtypes }) return ObjectFilter.Or(items.map { ObjectFilter.Sub(Subtype(it)) })
        }
        if (phrase.contains(", ")) {
            val modifiers = phrase.split(", ")
            return all(*modifiers.map { noun(it) ?: return null }.toTypedArray())
        }
        val trimmed = phrase.removeSuffix(" cards").let { if (it.contains(' ')) it.removeSuffix(" card") else it }
        val words = trimmed.split(' ').map { singular(it) }
        val parts = words.map { word(it) ?: return null }
        return parts.singleOrNull() ?: all(*parts.toTypedArray())
    }

    /** gtc: the Gatecrash and Dragon's Maze noun phrases. */
    private fun gtcNoun(phrase: String): ObjectFilter? {
        // gtc chunk 03: "artifacts and creatures your opponents control": each object of either type
        GTC_TYPES_AND.matchEntire(phrase)?.let { m ->
            val leading = m.groupValues[2].split(", ").filter { it.isNotEmpty() }.map { CARD_TYPES[it.removeSuffix("s")] }
            val a = CARD_TYPES[m.groupValues[3]]; val b = CARD_TYPES[m.groupValues[4]]
            // inr chunk 09: "creatures and nonbasic lands your opponents control" (the second type with a supertype negated)
            val bFilter = b?.let { ObjectFilter.Type(it) } ?: m.groupValues[4].takeIf { it.startsWith("non") && ' ' in it }?.let { noun(it) }
            if (a != null && bFilter != null && leading.all { it != null }) {
                val types = ObjectFilter.Or(leading.map { ObjectFilter.Type(it!!) } + listOf(ObjectFilter.Type(a), bFilter))
                // dom chunk 03: Mox Amber, "legendary creatures and planeswalkers you control" (legendary ones of each type, CR 205.4e)
                val either = m.groupValues[1].takeIf { it.isNotEmpty() }?.let { all(types, word(it) ?: return null) } ?: types
                return if (m.groupValues[5].isEmpty()) either else all(either, noun("permanents" + m.groupValues[5])?.let { p ->
                    (p as? ObjectFilter.And)?.all?.firstOrNull { it is ObjectFilter.ControlledBy } } ?: return null)
            }
        }
        // dgm: "instant and sorcery" (cards of either type, "instant and sorcery spells")
        GTC_TYPE_AND_TYPE.matchEntire(phrase)?.let { m ->
            val a = CARD_TYPES[m.groupValues[1]]; val b = CARD_TYPES[m.groupValues[2]]
            if (a != null && b != null) return ObjectFilter.Or(listOf(ObjectFilter.Type(a), ObjectFilter.Type(b)))
        }
        // gtc chunk 08: "creature cards in your opponents' graveyards", "cards in your opponents' graveyards"
        GTC_IN_OPPONENTS_GRAVEYARDS.matchEntire(phrase)?.let { m ->
            val kind = if (m.groupValues[1].isEmpty()) ObjectFilter.Category(arcanum.api.ObjectCategory.Card) else noun(m.groupValues[1] + " card") ?: return null
            return all(kind, ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent))
        }
        // gtc chunk 10: "creatures with no +1/+1 counters on them"
        GTC_WITH_NO_COUNTERS.matchEntire(phrase)?.let { m ->
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Not(ObjectFilter.HasCounter(Counters.kind(m.groupValues[2]) ?: return null, atLeast = 1)))
        }
        // gtc chunk 08: "creature with power X or less" (X announced, CR 107.3a)
        // neo chunk 10: also "creature with toughness X or less"
        GTC_WITH_POWER_X.matchEntire(phrase)?.let { m ->
            val x = Value.Announced(name = "X")
            return all(noun(m.groupValues[1]) ?: return null,
                if (m.groupValues[2] == "power") ObjectFilter.Power(Comparison.AtMost, x) else ObjectFilter.Toughness(Comparison.AtMost, x))
        }
        // gtc chunk 11: "creature that dealt damage this turn": the source of damage this turn
        GTC_DEALT_DAMAGE_THIS_TURN.matchEntire(phrase)?.let { m ->
            // ths chunk 06b: "creature that dealt damage to you this turn" (damage to its controller now, not to an earlier one, CR 109.5)
            val to = if (m.groupValues[2].isEmpty()) arcanum.api.RecipientFilter() else arcanum.api.RecipientFilter(players = PlayerFilter.You)
            return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Any, to), role = arcanum.api.EventRole.Source))
        }
        // gtc chunk 04: "creature with power less than or equal to the number of +1/+1 counters removed this way"
        // one chunk 10: also "with mana value less than or equal to the mana value of the discarded card"; mh3 chunk 12: "… to your devotion to black"
        // neo chunk 09: "creature with mana value less than X" (X announced, CR 107.3a)
        // akh chunk 06: not "a land card or a creature card with mana value less than or equal to …" (as bro chunk 05's "… 3 or less" above: the
        // last alternative's own "with", the " or " split owns it)
        GTC_WITH_POWER_AT_MOST_VALUE.matchEntire(phrase)?.takeUnless { OR_AN_ALTERNATIVE.containsMatchIn(it.groupValues[1]) }?.let { m ->
            // eld chunk 04c: "its" in the number is the object the filter tests ("… less than or equal to the number of cards in its controller's
            // graveyard")
            // hou chunk 05: "… less than or equal to this creature's power" (this object's number, not the tested one's)
            val value = (if (m.groupValues[5] == "X") Value.Announced(name = "X") else Values.value(m.groupValues[5], its = Objects.Tested)
                ?: HouPhrases.selfNumber(m.groupValues[5])) ?: return null
            val comparison = when {
                m.groupValues[3] == "less" -> if (m.groupValues[4].isEmpty()) Comparison.Less else Comparison.AtMost
                else -> if (m.groupValues[4].isEmpty()) Comparison.Greater else Comparison.AtLeast
            }
            return all(noun(m.groupValues[1]) ?: return null, when (m.groupValues[2]) {
                "power" -> ObjectFilter.Power(comparison, value)
                "toughness" -> ObjectFilter.Toughness(comparison, value)
                else -> ObjectFilter.ManaValue(comparison, value)
            })
        }
        // dgm: "creatures named Biovisionary" (CR 201.2)
        GTC_NAMED.matchEntire(phrase)?.let { m ->
            val named = all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Named(m.groupValues[2]))
            return if (m.groupValues[3].isEmpty()) named else all(named, ObjectFilter.ControlledBy(PlayerFilter.You))
        }
        // afr chunk 07: "a creature not named Ebondeath, Dracolich" (CR 201.2)
        AFR_NOT_NAMED.matchEntire(phrase)?.let { m -> return all(noun(m.groupValues[1]) ?: return null, ObjectFilter.Not(ObjectFilter.Named(m.groupValues[2]))) }
        return null
    }

    // gtc
    private val GTC_TYPE_AND_TYPE = Regex("""([a-z]+) and ([a-z]+)""")
    // one chunk 01: three or more ("artifacts, creatures, and planeswalkers you control")
    // dom chunk 03: a leading word describes every type of the list ("legendary creatures and planeswalkers you control", CR 205.4e) (group 1)
    private val GTC_TYPES_AND = Regex("""(?:(legendary|nonlegendary|tapped|untapped|snow|attacking|blocking) )?((?:[a-z]+s, )*)([a-z]+)s,? and ((?:non[a-z]+ )?[a-z]+)s(| you control| your opponents control| an opponent controls)""")
    private val GTC_IN_OPPONENTS_GRAVEYARDS = Regex("""(?:(.+) )?cards? in your opponents' graveyards""")
    private val GTC_WITH_NO_COUNTERS = Regex("""(.+) with no (\S+) counters on (?:them|it)""")
    private val GTC_WITH_POWER_X = Regex("""(.+) with (power|toughness) X or less""")
    // dmu chunk 02: also "with toughness less than the number of basic land types among lands you control"
    // rix chunk 03: also "greater than or equal to" (Blazing Hope, "creature with power greater than or equal to your life total")
    private val GTC_WITH_POWER_AT_MOST_VALUE = Regex("""(.+) with (power|toughness|mana value) (less|greater) than (or equal to )?(.+)""")
    private val GTC_DEALT_DAMAGE_THIS_TURN = Regex("""(.+) that dealt damage( to you)? this turn""")
    // afr chunk 08: also "Dragon card not named Tiamat" (a subtype's cards)
    private val AFR_NOT_NAMED = Regex("""((?:an? )?(?:other )?(?:[A-Z]\w+ )?(?:creatures?|permanents?|cards?)) not named ((?:(?! that ).)+)""")
    // dom chunk 03: also other card types ("artifact you control named Powerstone Shard")
    private val GTC_NAMED = Regex("""((?:other )?(?:creatures?|permanents?|artifacts?|enchantments?|lands?|planeswalkers?)(?: you control)?) named (.+?)( you control)?""")

    /** "creature you control" → every such object; "card named [this card] in each graveyard". */
    fun objects(phrase: String, self: Set<String> = emptySet()): Objects? = MomPhrases.objects(phrase) ?: noun(phrase)?.let { Objects.Each(it) }

    /** The name of a target slot: its noun ("nonbasic land" → "land"), "permanent" for a list of permanent types. */
    // neo chunk 03: "creature you control that doesn't have a +1/+1 counter on it" is named "creature" (not "… the same name as …": woe's names stay)
    // hou chunk 03: also "creatures that have -1/-1 counters on them" ("creatures")
    private val WITHOUT_A_COUNTER_SUFFIX = Regex(""" that (?:doesn't have|don't have|has|have) (?:an? )?\S+ counters? on (?:it|them)""")

    fun slotName(phrase: String): String {
        // chunk 21: "permanent an opponent controls with mana value 2 or less": drop the "with" part first
        // blb chunk 06: "… that was dealt damage this turn" is not part of the name; blb chunk 10: nor statuses as alternatives
        // mom chunk 05: "planeswalker that was activated this turn or tapped creature" names both kinds ("permanent")
        val core = (STATUS_ALTERNATIVES.matchEntire(phrase)?.groupValues?.get(2) ?: phrase).replace(" that was activated this turn", "").substringBefore(" that was ").substringBefore(" that targets ").substringBefore(" whose power and toughness ").substringBefore(" that crewed ").substringBefore(" that saddled ") /* tmt chunks 09, 14 */.substringBefore(" that dealt ").substringBefore(" that attacked ").replace(" that blocked this turn", "") /* znr chunk 06 */.substringBefore(" that isn't exactly ").substringBefore(" that's exactly ") /* mom chunk 01 */.substringBefore(" that entered ").substringBefore(" that has ") /* rvr chunk 05 */.replace(WITHOUT_A_COUNTER_SUFFIX, "") /* neo chunk 03 */.substringBefore(" without ").substringBefore(" with ").substringBefore(" other than ") /* lci chunk 04 */.substringBefore(" not named ") /* afr chunk 10 */
            .let { Avr.NTH_SPELL_CAST_THIS_TURN.matchEntire(it)?.groupValues?.get(1) ?: it } // avr chunk 04c
            .let { Mkm.OWNED_NOT_CONTROLLED.matchEntire(it)?.groupValues?.get(1) ?: it } // mkm chunk 01
            .let { CONTROLLED.matchEntire(it)?.groupValues?.get(1) ?: it }
            .substringBefore(" in your graveyard").substringBefore(" from a graveyard").substringBefore(" from your graveyard").substringBefore(" in a graveyard") // chunk 31, otj chunk 04, mkm chunk 09
            .substringBefore(" from graveyards").substringBefore(" blocking or blocked by ").substringBefore(" controlled by a player who ") // xln chunk 04
            .substringBefore(" that's blocking ") /* snc chunk 05 */.replace(Hou.THATS_STATUS_SUFFIX, "") /* hou chunk 06 */.substringBefore(" that has an Adventure").substringBefore(" you own in exile").substringBefore(" you don't own in exile") // woe chunk 08
        // chunk 31: "instant or sorcery card" is a card, "instant or sorcery spell" a spell
        if ((core.contains(" or ") || core.contains(", ")) && core.split(' ').last() in setOf("card", "spell")) return core.split(' ').last()
        // rvr chunk 04, lci chunk 10: "activated or triggered ability" (abilities on the Stack)
        if (core == "activated or triggered ability") return "ability"
        // inr chunk 07: "spell, activated ability, or triggered ability" is named for the spell, as "…, or noncreature spell" is
        if (core.contains(", ") && core.endsWith(" triggered ability") && core.split(", ").first().endsWith("spell")) return "spell"
        // bro chunk 07: "activated or triggered ability" is an ability
        if (core == "activated or triggered ability") return "ability"
        return if (core.contains(" or ") || core.contains(", ")) "permanent" else core.split(' ').last()
    }

    private fun and(a: ObjectFilter, b: ObjectFilter) = all(a, b)

    /** m19 chunk 02: the source in "an ability of a creature or land": a description with a card type but without "card", "spell" or "source"
     * is a permanent (CR 109.2), so an ability of a creature card in a hand or graveyard (cycling, unearth) isn't one. */
    fun abilitySource(phrase: String): ObjectFilter? = noun(phrase)?.let { abilitySourceOf(phrase, it) }

    /** m19 sweep: [filter], read from [phrase], as the source of an ability, wherever a rule names one ("Activated abilities of artifacts
     * can't be activated", "… of creatures you control cost {1} less", "Spend this mana only to … activate abilities of creatures", "a
     * triggered ability of a creature you control"): a permanent unless [phrase] says "card", "spell", "source" or "permanent" (CR 109.2). */
    fun abilitySourceOf(phrase: String, filter: ObjectFilter): ObjectFilter =
        if (ABILITY_SOURCE_ANY_ZONE.containsMatchIn(phrase)) filter else all(filter, ObjectFilter.Category(arcanum.api.ObjectCategory.Permanent))

    private val ABILITY_SOURCE_ANY_ZONE = Regex("""\b(?:cards?|spells?|sources?|permanents?)\b""")

    /** All of [filters], nested "and"s flattened into one (one canonical form). */
    /** "with flying", "without islandwalk": a landwalk counts by the kind of land it names (m15 chunk 04, CR 702.14a). */
    fun hasKeyword(keyword: arcanum.api.Keyword): ObjectFilter = ObjectFilter.HasKeyword(keyword.kind, keyword.quality)

    fun all(vararg filters: ObjectFilter): ObjectFilter =
        permanentOutsideBattlefield(ObjectFilter.And(otherThanAttached(filters.flatMap { if (it is ObjectFilter.And) it.all else listOf(it) })))

    /** dka sweep: "each other creature that shares a creature type with enchanted creature", "another target creature that shares a color with equipped creature":
     * other than that creature, not than this Aura or Equipment, which is none (CR 303.4, 608.2c). */
    private fun otherThanAttached(parts: List<ObjectFilter>): List<ObjectFilter> {
        val attached = Objects.AttachedTo(Objects.Self)
        if (parts.none { it is ObjectFilter.Shares && it.objects == attached }) return parts
        return parts.map { if (it == ObjectFilter.Not(ObjectFilter.Is(Objects.Self))) ObjectFilter.Not(ObjectFilter.Is(attached)) else it }
    }

    /** cr 50: [spells] "you cast", read as spells you control, as the spells you cast (CR 601.2i): not a copy of one (CR 707.10), nor a spell another player
     * cast that you gained control of. */
    fun castByYou(spells: ObjectFilter): ObjectFilter {
        val parts = (spells as? ObjectFilter.And)?.all ?: return spells
        if (ObjectFilter.ControlledBy(PlayerFilter.You) !in parts || parts.none { it is ObjectFilter.Category && it.category == arcanum.api.ObjectCategory.Spell }) return spells
        val from = parts.filterIsInstance<ObjectFilter.WasCast>().firstOrNull()
        return ObjectFilter.And(parts.mapNotNull { when (it) {
            ObjectFilter.ControlledBy(PlayerFilter.You) -> ObjectFilter.WasCast(from?.from, PlayerFilter.You)
            from -> null
            else -> it
        } })
    }

    /** xln fixes: [spell] cast from a hand, graveyard or library of [owner]'s ("you cast a spell from your hand", "from their hand"): a card
     * there is in its owner's (CR 400.3), so not one cast from another player's. */
    fun castFromOwn(spell: ObjectFilter, owner: PlayerFilter = PlayerFilter.You): ObjectFilter =
        if (spell == ObjectFilter.Any) ObjectFilter.OwnedBy(owner) else all(spell, ObjectFilter.OwnedBy(owner))

    /** xln fixes: the player a rule affects, the one casting the spell a prohibition tests ("players can't cast spells from anywhere other than
     * their hands", CR 601.2a). */
    val AFFECTED: PlayerFilter get() = PlayerFilter.Is(Players.Affected)

    /** xln fixes: owned by the player who casts it, a spell's controller as it is cast (CR 601.2a): "from their hand". */
    val CASTERS: PlayerFilter get() = PlayerFilter.Is(Players.ControllerOf(Objects.Tested))

    /** xln fixes: "a spell from anywhere other than your (their) hand": not cast from a hand of [owner]'s (CR 601.2a, 400.3), so a card
     * cast from another player's hand is one. */
    fun notFromOwnHand(owner: PlayerFilter = PlayerFilter.You): ObjectFilter =
        ObjectFilter.Not(ObjectFilter.And(listOf(ObjectFilter.WasCast(Zone.Hand), ObjectFilter.OwnedBy(owner))))

    internal fun singular(word: String): String = when {
        word.endsWith("s") && word.dropLast(1).lowercase() in SINGULAR_NOUNS -> word.dropLast(1)
        word.first().isUpperCase() && word !in RulesWords.subtypes ->
            IRREGULAR_PLURALS[word] ?: word.removeSuffix("s").takeIf { word.endsWith("s") && it in RulesWords.subtypes }
                // otj chunk 11: "Mercenaries"
                ?: (word.removeSuffix("ies") + "y").takeIf { word.endsWith("ies") && it in RulesWords.subtypes }
                // thb chunk 08b: "Octopuses"
                ?: word.removeSuffix("es").takeIf { word.endsWith("es") && it in RulesWords.subtypes } ?: word
        else -> word
    }

    private fun word(word: String): ObjectFilter? {
        // chunk 56: "non-Horror"
        if (word.startsWith("non")) return word(word.removePrefix("non").removePrefix("-"))?.let { ObjectFilter.Not(it) }
        when (word) {
            "spell" -> return ObjectFilter.Category(arcanum.api.ObjectCategory.Spell)
            "token" -> return ObjectFilter.Category(arcanum.api.ObjectCategory.Token)
            "permanent" -> return ObjectFilter.Category(arcanum.api.ObjectCategory.Permanent)
            "card" -> return ObjectFilter.Category(arcanum.api.ObjectCategory.Card)
            "attacking" -> return ObjectFilter.HasStatus(arcanum.api.Status.Attacking) // chunk 32
            // znr chunk 05: "an unblocked attacking Rogue" (an attacking creature no creature blocks once blockers are declared, CR 509.1h)
            "unblocked" -> return ObjectFilter.HasStatus(arcanum.api.Status.Unblocked)
            // chunk 40: "spell or ability" (an ability on the Stack, CR 113.1)
            "ability" -> return ObjectFilter.Category(arcanum.api.ObjectCategory.StackAbility)
            // chunk 41: "a tapped land"
            "tapped" -> return ObjectFilter.HasStatus(arcanum.api.Status.Tapped)
            "blocking" -> return ObjectFilter.HasStatus(arcanum.api.Status.Blocking) // blb chunk 10
            // neo chunk 08: "attacking modified creature" (CR 700.9)
            "modified" -> return ObjectFilter.Modified
            // dsk chunk 06: "a face-down permanent" (CR 708)
            "face-down" -> return ObjectFilter.HasStatus(arcanum.api.Status.FaceDown)
            // mkm chunk 07: "face-up creatures you control with disguise" (CR 708)
            "face-up" -> return ObjectFilter.Not(ObjectFilter.HasStatus(arcanum.api.Status.FaceDown))
            "untapped" -> return ObjectFilter.Not(ObjectFilter.HasStatus(arcanum.api.Status.Tapped))
            // rtr chunk 05: "monocolored creature", "multicolored spell" (CR 105.2)
            "monocolored" -> return ObjectFilter.Monocolored
            "multicolored" -> return ObjectFilter.Multicolored
            // otj chunk 12r: "a modal spell" (CR 700.2)
            "modal" -> return ObjectFilter.Modal
            // gtc chunk 06: "blocked creature" (CR 509.1h)
            "blocked" -> return ObjectFilter.HasStatus(arcanum.api.Status.Blocked)
            // mom chunk 02: "transformed permanent": a double-faced permanent with its back face up (CR 701.27h)
            "transformed" -> return ObjectFilter.HasStatus(arcanum.api.Status.Transformed)
            // mom chunk 09: "a land or double-faced card" (CR 712.1)
            "double-faced" -> return ObjectFilter.DoubleFaced
            // mkm chunk 04: "suspected creatures" (CR 701.60a)
            "suspected" -> return ObjectFilter.HasStatus(arcanum.api.Status.Marked(arcanum.api.ObjectMark.Suspected))
            // khm chunk 07: "each foretold card you own in exile" (exiled face down by foretell, CR 702.143a)
            "foretold" -> return ObjectFilter.HasStatus(arcanum.api.Status.Marked(arcanum.api.ObjectMark.Foretold))
            // znr chunk 03: "kicked spells", "the first kicked spell" (its kicker cost was paid, CR 702.33d)
            "kicked" -> return ObjectFilter.WasPaid(arcanum.api.Keyword.Kicker.Kind, times = 1)
        }
        COLORS[word]?.let { return ObjectFilter.OfColor(it) }
        // otj chunk 02: "outlaw": an Assassin, Mercenary, Pirate, Rogue and/or Warlock (CR 700.12)
        if (word == "outlaw") return ObjectFilter.Or(listOf("Assassin", "Mercenary", "Pirate", "Rogue", "Warlock").map { ObjectFilter.Sub(Subtype(it)) })
        // chunk 50: "historic": artifacts, legendaries and Sagas (CR 700.6)
        if (word == "historic") return ObjectFilter.Or(listOf(ObjectFilter.Type(CardType.Artifact), ObjectFilter.Super(Supertype.Legendary),
            ObjectFilter.Sub(Subtype("Saga"))))
        CARD_TYPES[word]?.let { return ObjectFilter.Type(it) }
        SUPERTYPES[word]?.let { return ObjectFilter.Super(it) }
        // Only subtypes the rules list (CR 205.3); "X", plurals left over and other words stay unparsed.
        if (word in RulesWords.subtypes) return ObjectFilter.Sub(Subtype(word))
        return null
    }

    fun players(phrase: String): Players? = when (phrase) {
        // mkm chunk 10: "each of your opponents"
        "Each opponent", "each opponent", "each of your opponents" -> Players.Each(PlayerFilter.Opponent)
        "You", "you" -> Players.You
        "Each player", "each player" -> Players.Each(PlayerFilter.Any)
        // dmr chunk 06: every player but you, opponents or not (CR 102.2, 102.3)
        "Each other player", "each other player" -> Players.Each(PlayerFilter.Not(PlayerFilter.You))
        else -> OnePhrases.eachWho(phrase) // one chunk 03
    }

    // trk chunk 11: also "cards named …"
    private val NAMED = Regex("""cards? named (.+?)( in each graveyard)?""")
    // dsk chunk 08
    private val SPELL_THAT_TARGETS_YOU = Regex("""(.*?spells?(?: or abilit(?:y|ies))?) that targets? you(?: or (?:an? )?(.+))?""") // xln chunk 03: "spell or ability"
    private val SPELL_THAT_TARGETS_THIS = Regex("""(.*?spells?) that targets? this (?:creature|permanent)""")
    private val SPELLS_THAT_TARGET = Regex("""((?:.+ )?[Ss]pells you cast) that target an? (.+)""")
    private val TARGETS_ONLY_A_SINGLE = Regex("""(.+ spell) that targets only a single (.+)""")
    // dsk chunk 07
    private val PLURAL_SUBTYPES_AND = Regex("""([A-Z][a-z]+s) and ([A-Z][a-z]+s)""")
    // dsk chunk 01
    private val WITHOUT_A_NAME = Regex("""(.+) that (?:don't|doesn't) have a name""")
    // stx chunk 03: "an instant or sorcery card that shares a color with this planeswalker"
    private val SHARING_WITH_THIS = Regex("""(.+) that shares an? (color|card type|creature type) with (this (?:creature|planeswalker|artifact|enchantment|permanent|land)|enchanted creature|equipped creature)""")
    private val SHARING_A_TYPE = Regex("""(.+) that (doesn't share|shares) a (land|creature) type with (an? .+)""")
    // neo chunk 08: "Aura card with a different name than each Aura you control" (no name shared with any of them, CR 201.2)
    private val ATTACHED_TO_ENCHANTED_PLAYER = Regex("""(.+) attached to enchanted player""") // dka chunk 02
    private val NOT_SAME_NAME_AS = Regex("""(.+) (that doesn't have the same name as|with a different name than each) (.+)""")
    // (also "Kithkin or Soldier spells you cast": "you cast" belongs to every alternative, CR 601.2f)
    private val SPELLS_YOU_CAST_FROM = Regex("""(.+ spells you cast) from (exile|your hand|your graveyard)""")
    private val SPELLS_YOU_CAST = Regex("""([\w-]+(?:(?:,| or|, or) [\w-]+)*) spells you cast""")
    private val WITH_POWER_OR_GREATER = Regex("""(.+) with (power|toughness) (\d+) or greater""")
    // m19 chunk 02: "with power 4, 5, or 6"
    private val WITH_POWER_LIST = Regex("""(.+) with (power|toughness) ((?:\d+, )+or \d+|\d+ or \d+)""")
    // chunk 26
    private val COLOR_ALTERNATIVES = Regex("""((?:white|blue|black|red|green)(?:, (?:white|blue|black|red|green))*,? or (?:white|blue|black|red|green)) (.+)""")
    // mh3 chunk 01: "4, 5, or 6"; dmu chunk 04: "1 or 2"
    private val OWNED_AND_CONTROLLED = Regex("""(.+) you own and control""")
    private val WITH_ODD_OR_EVEN_MANA_VALUE = Regex("""(.+) with (?:an )?(odd|even) mana values?""")
    private val WITH_MANA_VALUE = Regex("""(.+) with mana value (\d+|X|(?:\d+, )+or \d+|\d+ or \d+)( or less| or greater)?""")
    // blb gaps 2
    private val SPELLS_OF_TYPES_YOU_CAST = Regex("""(\w+) and (\w+) spells( you cast)?""") // dom chunk 04: also without "you cast"
    // mh1 chunk 06b: also "permanent spell with a mana cost that contains {X}"
    private val WITH_X_IN_MANA_COST = Regex("""(.+) with (?:\{X\} in (?:its|their) mana costs?|a mana cost that contains \{X\})""")
    private val WITH_POWER_OR_TOUGHNESS_AT_MOST = Regex("""(.+) with power or toughness (\d+) or (less|greater)""")
    // blb chunk 10
    private val STATUS_ALTERNATIVES = Regex("""((?:attacking|blocking|tapped|untapped)(?:(?:, |,? or )(?:attacking|blocking|tapped|untapped))+) (.+)""")
    private val ON_THE_BATTLEFIELD = Regex("""(.+) on the battlefield""")
    private val CONTROLLED = Regex("""(.+) (you control|an opponent controls|you don't control|your opponents control|that player controls|defending player controls|enchanted player controls)""")
    // dsk chunk 09
    private val OWNED = Regex("""(.+) (you own|an opponent owns|your opponents own)""")
    private val CONTROLLED_NOT_OWNED = Regex("""(.+) you control but don't own""")
    // m20 chunk 03c
    private val NOT_OWNED = Regex("""(.+) (?:you don't own|owned by another player)""") // ori chunk 04: Kothophed
    private val SAME_NAME_AS_ONE = Regex("""(.+?) with the same name as ((?:an?|another) .+)""")
    // dmu chunk 02: also "land cards that each have a basic land type"
    private val WITH_BASIC_LAND_TYPE = Regex("""(.+?) (?:with a|that (?:each )?ha(?:s|ve) a) basic land type""")
    private val COLORS = mapOf("white" to Color.White, "blue" to Color.Blue, "black" to Color.Black, "red" to Color.Red, "green" to Color.Green)
    /** eld sweep: words before an or-list of card types that describe every alternative ("tapped artifact or creature"). mh1 sweep: also
     * "legendary" ("a legendary creature or planeswalker" is a legendary creature or a legendary planeswalker, CR 205.4e) and "nonlegendary". */
    private val LEADING_OVER_OR = setOf("tapped", "untapped", "attacking", "blocking", "token", "snow", "legendary", "nonlegendary")
    val BASIC_LAND_TYPES = listOf("Plains", "Island", "Swamp", "Mountain", "Forest")
    /** The land types (CR 205.3i). */
    val LAND_TYPES = setOf("Cave", "Desert", "Forest", "Gate", "Island", "Lair", "Locus", "Mine", "Mountain", "Plains", "Planet", "Power-Plant",
        "Sphere", "Swamp", "Tower", "Town", "Urza's")
    /** Plural creature types as printed ("Elves you control"); regular plurals are only read where the text needs them. */
    // thb chunk 08b: an alternative that is definite or has an article
    private val INDEFINITE_ATTACHED = Regex("""an ((?:enchanted|equipped) .+)""")
    private val DEFINITE_OR_ARTICLE = Regex("""^(?:an?|this|that|the|its|their|another|each) """)
    private val IRREGULAR_PLURALS = mapOf("Elves" to "Elf", "Dwarves" to "Dwarf", "Wolves" to "Wolf", "Goblins" to "Goblin",
        "Zombies" to "Zombie", "Humans" to "Human", "Spirits" to "Spirit", "Merfolk" to "Merfolk", "Soldiers" to "Soldier",
        // blb chunk 04
        "Mice" to "Mouse",
        // otj chunk 12
        "Oxen" to "Ox",
        // msh
        "Heroes" to "Hero",
        // tla chunk 02
        "Allies" to "Ally",
        // inr chunk 01
        "Werewolves" to "Werewolf",
        // lci chunk 11
        "Fungi" to "Fungus")
    // chunk 31
    private val IN_YOUR_GRAVEYARD = Regex("""(.+) (?:in|from) your graveyard""") // otj chunk 04: "from"
    private val IN_GRAVEYARDS = Regex("""(.+) in graveyards""")
    // stx close: also two alternatives without a comma ("nonland permanent or card in a graveyard")
    private val FROM_A_GRAVEYARD_LAST_ALTERNATIVE = Regex("""(.+(?: spell| permanent| ability))(?:, (?:or )?| or )((?:\w+ )?card) (?:from|in) a graveyard""")
    private val FROM_A_GRAVEYARD = Regex("""(.+) (?:from|in) (?:a graveyard|graveyards)""") // mkm chunk 09: "nonland card in a graveyard"; xln chunk 04: "creature cards from graveyards"
    // chunk 32
    // dmu chunk 06
    private val WITH_TOTAL_POWER_AND_TOUGHNESS = Regex("""(.+) with total power and toughness (\d+) or (less|greater)""")
    private val WITH_POWER_OR_TOUGHNESS = Regex("""(.+) with (power|toughness) (\d+) or (less|greater)""")
    private val SINGULAR_NOUNS = setOf("land", "creature", "artifact", "enchantment", "planeswalker", "instant", "sorcery", "card",
        "permanent", "spell", "token", "outlaw")
    val CARD_TYPES = mapOf<String, CardType>("artifact" to CardType.Artifact, "creature" to CardType.Creature, "enchantment" to CardType.Enchantment,
        "instant" to CardType.Instant, "land" to CardType.Land, "planeswalker" to CardType.Planeswalker, "sorcery" to CardType.Sorcery,
        "battle" to CardType.Battle)
    private val SUPERTYPES = mapOf<String, Supertype>("basic" to Supertype.Basic, "legendary" to Supertype.Legendary, "snow" to Supertype.Snow)
    // chunk 14
    private val OR_SPELL = Regex("""(\w+ or \w+) spells?""")
    private val PERMANENT_TYPES = listOf<CardType>(CardType.Artifact, CardType.Battle, CardType.Creature, CardType.Enchantment, CardType.Land, CardType.Planeswalker)

    /** lci chunk 01: the kind a cast names before "spell" ("you cast a creature spell"); a "permanent spell" is an artifact, battle,
     * creature, enchantment, or planeswalker spell (CR 110.4b), not a permanent on the battlefield. */
    // lci sweep: also qualified ("noncreature permanent", "permanent … with mana value 4 or greater")
    fun spellKind(text: String): ObjectFilter? = noun(text)?.let { permanentAsTypes(it, spell = true) }
    // chunk 20
    private val WITH_POWER_TOUGHNESS = Regex("""(\d+)/(\d+) (.+)""")
    // chunk 21
    private val WITH_NO_COUNTERS = Regex("""(.+) with no counters on (?:it|them)""") // tla chunk 03
    private val WITH_COUNTERS = Regex("""(.+) with (?:an? )?(\S+) counters? on (?:it|them)""")
    // blb chunk 12
    private val OF_CHOSEN_TYPE = Regex("""(.+) of the chosen type""")
    private val WITH_CHOSEN_NAME = Regex("""(.+?) with the chosen name""")
    private val OF_CHOSEN_COLOR = Regex("""(.+) of the chosen color""")
    private val OF_THAT_COLOR = Regex("""(.+) of that color""")
    private val THAT_ARE_EQUIPPED = Regex("""(.+) that (?:are|is) (equipped|enchanted|enchanted or equipped|equipped or enchanted)""")
    private val WITH_ATTACHED = Regex("""(.+?) with an? ([A-Z]\w+) attached to (?:it|them)""")
    private val SNC_BLOCKING_THIS_CREATURE = Regex("""(.+?) (?:that's )?blocking this creature""")
    private val THB_BLOCKED_BY_THIS_CREATURE = Regex("""(.+?) blocked by this creature""")
    private val XLN_BLOCKING_OR_BLOCKED_BY_THIS_CREATURE = Regex("""(.+?) blocking or blocked by this creature""")
    private val XLN_CONTROLLED_BY_PLAYER_DEALT_COMBAT_DAMAGE_BY = Regex("""(.+?) controlled by a player who was dealt combat damage by (\w+) or more (.+?) this turn""")
    private val THATS_A_OR_A = Regex("""(.+) that's an? ((?:\w+, (?:an? )?)*\w+,? or (?:an? )?\w+)""")
    // blb chunk 11
    // vow chunk 01: also "creatures that each have toughness greater than their power"
    private val TOUGHNESS_GREATER_THAN_POWER = Regex("""(.+) (?:with|that each have) (toughness greater than (?:its|their) power|power equal to its toughness)""")
    // blb chunk 09
    private val OWN_IN_EXILE_AND_GRAVEYARD = Regex("""(.+) you own in exile and in your graveyard""")
    private val OWN_IN_EXILE = Regex("""(.+) you own in exile""") // stx chunk 07
    // blb chunk 08
    // rix chunk 03: also "creature that doesn't have first strike, double strike, vigilance, or haste" (Path of Mettle)
    private val WITHOUT_KEYWORD = Regex("""(.+) (?:without|that (?:doesn't|don't) have) ([a-z ]+(?:, [a-z ]+)*(?:,? or [a-z ]+)?)""")
    private val WITHOUT_KEYWORD_LIST = Regex(""",? or |, """)
    private val ENTERED_THIS_TURN = Regex("""(.+) that entered the battlefield this turn""")
    // rtr chunk 05
    private val DEALT_DAMAGE_THIS_TURN_AS_SOURCE = Regex("""(.+) that dealt damage this turn""")
    // blb chunk 06
    private val DEALT_DAMAGE_THIS_TURN = Regex("""(.+) that was dealt damage this turn""")
    // blb chunk 05
    private val WITH_ANY_COUNTERS = Regex("""(.+) with counters on (?:it|them)""")
    // znr chunk 06: also a creature type, "equipped Warriors you control"
    private val EQUIPPED_PLURAL = Regex("""(equipped|enchanted) ((?:creatures|[A-Z][a-z]+s)\b.*)""")
    // chunk 40
    private val OTHER = Regex("""(?:an)?other (.+)""")
    // reaudit: "another creature or a token", "another creature or an artifact" (an article of its own on the second alternative)
    private val ANOTHER_OR_ARTICLE = Regex("""another [^,]+? or an? .+""")
    /** Keywords with a cost, as a filter names them ("with disguise"). */
    // mid chunk 09: also "creature with disturb" (CR 702.146a), "card with flashback" (CR 702.34a)
    private val KEYWORDS_NAMED_WITHOUT_COST: Map<String, arcanum.api.KeywordKind> = mapOf("disguise" to arcanum.api.Keyword.Disguise.Kind,
        "disturb" to arcanum.api.Keyword.Disturb.Kind, "flashback" to arcanum.api.Keyword.Flashback.Kind,
        "foretell" to arcanum.api.Keyword.Foretell.Kind, // khm chunk 10: "card with foretell" (CR 702.143a)
        "emerge" to arcanum.api.Keyword.Emerge.Kind, // emn chunk 03: "a spell with emerge" (CR 702.119a)
        "kicker" to arcanum.api.Keyword.Kicker.Kind, // znr chunk 01: "card with a kicker ability" (CR 702.33a)
        "awaken" to arcanum.api.Keyword.Awaken.Kind, // bfz chunk 06: "card with awaken" (CR 702.113a)
        "cycling" to arcanum.api.Keyword.Cycling.Kind, // iko chunk 01: "card with a cycling ability" (typecycling too, CR 702.29f)
        // hou chunk 07: Vizier of the Anointed, "a creature card with eternalize or embalm" (CR 702.128a, 702.129a)
        "eternalize" to arcanum.api.Keyword.Eternalize.Kind, "embalm" to arcanum.api.Keyword.Embalm.Kind)
    private val OTHER_THAN_ATTACHED = Regex("""(.+) other than (?:enchanted|equipped) creature""")
    // chunk 42
    private val QUALIFIED_PERMANENT_CARD = Regex("""(.+) permanent cards?""")
    private val QUALIFIED_PERMANENT_SPELL = Regex("""(.+) permanent spells?""")
    // chunk 36
    // trk chunk 05: also "a Plains card or nonland permanent card with …": a repeated "card" starts an alternative of its own
    // trk sweep: every "with …" qualifier, not only mana value, power or toughness and keywords (counters, {X}, total power and toughness)
    val OR_AN_ALTERNATIVE = Regex(" or an? | card or ")
    // akh chunk 06: nor "less than or equal to"
    private val OR_LIST_NOT_COMPARISON = Regex(""",? or (?!less\b|greater\b|more\b|fewer\b|equal\b)|, """)
    private val OR_WITH_ARTICLE = Regex(""",? or (?=an? )""") // cr 43
    // vow chunk 01: also "with flying, deathtouch, or lifelink"
    // rix chunk 03: also "creatures that have first strike, double strike, vigilance, and/or haste" (Path of Mettle)
    private val WITH_KEYWORDS = Regex("""(.+?) (?:with|that have|that has) ([a-z ]+(?:(?:,| or|, or) [a-z ]+)+|[a-z]+)""")
    // chunk 47
    private val WITH_KEYWORD = Regex("""(.+) with (\w+|first strike|double strike)""") // dom chunk 04: two-word keywords
    // mid chunk 10
    private val WITH_A_MANA_ABILITY = Regex("""(.+) with an? mana ability""")
    // rna chunk 05
    private val WITH_A_NON_MANA_ACTIVATED_ABILITY = Regex("""(.+) with an activated ability that isn't a mana ability""")
    private val WITH_A_KEYWORD_ABILITY = Regex("""(.+) with an? ([a-z]+) ability""")
    private val WITH_KEYWORD_OR_KEYWORD = Regex("""(.+) with (\w+) or (\w+)""")
    /** Keywords named by a bare word in "with <keyword>" though written with a number ("toxic 1"). */
    val AMOUNT_KEYWORD_KINDS: List<arcanum.api.KeywordKind> = listOf(arcanum.api.Keyword.Toxic.Kind)
    // chunk 51
    private val MANA_VALUE_PLUS_SACRIFICED = Regex("""(.+) with mana value equal to (\d+) plus the sacrificed \w+'s mana value""")
}

/** Trigger events ("this land or another land you control enters", "the beginning of your upkeep"). */
internal object Events {
    /** One or more events of one trigger ("this artifact enters or leaves the battlefield", "attacks or blocks"). */
    // chunk 21
    fun events(text: String, self: Set<String>): List<EventPattern>? {
        MechanicWordings.events(text, self)?.let { return it }
        EoePhrases.events(text, self)?.let { return it } // eoe
        EclPhrases.events(text, self)?.let { return it } // ecl
        FraPhrases.events(text, self)?.let { return it } // fra
        // mh3 chunk 03: "you cast or cycle Drownyard Lurker": one ability, two events: the cast (it triggers from the stack, CR 603.6) and the
        // cycling (from wherever the card ends up, CR 702.29c)
        YOU_CAST_OR_CYCLE.matchEntire(text)?.takeIf { subject(it.groupValues[1], self) == ObjectFilter.Is(Objects.Self) }?.let {
            return listOf(EventPattern.Cast(ObjectFilter.Is(Objects.Self), PlayerFilter.You), EventPattern.Cycle(ObjectFilter.Is(Objects.Self), PlayerFilter.You))
        }
        // mh1 chunk 01: "you cycle this card or cycle another card while this enchantment is on the battlefield": the first part works from where the
        // card winds up (CR 702.29c), the second only while this is on the battlefield (the engine drops it elsewhere, CR 113.6)
        YOU_CYCLE_THIS_OR_ANOTHER_WHILE_ON_BATTLEFIELD.matchEntire(text)?.takeIf { subject(it.groupValues[1], self) == ObjectFilter.Is(Objects.Self) }?.let {
            return listOf(EventPattern.Cycle(ObjectFilter.Is(Objects.Self), PlayerFilter.You),
                EventPattern.Cycle(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)), PlayerFilter.You))
        }
        // blb chunk 03: "this artifact enters and when you sacrifice it" (only its controller sacrifices it, CR 701.21a)
        ENTERS_AND_WHEN_YOU_SACRIFICE_IT.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            return listOf(EventPattern.ZoneChange(subject, to = Zone.Battlefield), EventPattern.Sacrifice(subject))
        }
        // trk chunk 12: "an opponent casts a spell with the chosen name or activates an ability of a source with the chosen name" (one ability,
        // two events; mana abilities are activated abilities too, CR 602.1, 605)
        CASTS_OR_ACTIVATES_ABILITY_OF.matchEntire(text)?.let { m ->
            val cast = event("${m.groupValues[1]} casts ${m.groupValues[2]}", self) as? EventPattern.Cast ?: return null
            return listOf(cast, EventPattern.Activate(Filters.noun(m.groupValues[3]) ?: return null, cast.by, manaAbilities = true))
        }
        // blb chunk 07: "you gain or lose life" (one ability, two events)
        if (text == "you gain or lose life") return listOf(EventPattern.GainLife(PlayerFilter.You), EventPattern.LoseLife(PlayerFilter.You))
        // blb chunk 04: "this enchantment enters and whenever you expend 4"
        ENTERS_AND_WHENEVER.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            // vcube chunk 06: "When [this] enters and whenever it deals combat damage to a player": "it" is this object
            val second = m.groupValues[2].let { if (it.startsWith("it ") && subject == ObjectFilter.Is(Objects.Self)) m.groupValues[1] + it.removePrefix("it") else it }
            return listOf(EventPattern.ZoneChange(subject, to = Zone.Battlefield), event(second, self) ?: return null)
        }
        // dsk chunk 01: "an enchantment you control enters and whenever you fully unlock a Room": one ability, two events
        if (text.contains(" and whenever ")) return text.split(" and whenever ").flatMap { events(it, self) ?: return null }
        // eld chunk 02: "this creature dies and when you discard this card": one ability, two events ("When X and when Y")
        if (text.contains(" and when ")) return text.split(" and when ").flatMap { events(it, self) ?: return null }
        ENTERS_OR_LEAVES.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            val second = if (m.groupValues[2] == "leaves the battlefield") EventPattern.ZoneChange(subject, from = Zone.Battlefield)
                else EventPattern.ZoneChange(subject, from = Zone.Battlefield, to = Zone.Graveyard)
            return listOf(EventPattern.ZoneChange(subject, to = Zone.Battlefield), second)
        }
        // chunk 31: "this creature enters or dies"; "one or more artifacts you control enter" (one trigger for a batch)
        // mom chunk 01: "this creature transforms into Blightsower Thallid or dies" (one ability that triggers on either event, CR 603.2)
        Mom.TRANSFORMS_INTO_OR_DIES.matchEntire(text)?.let { m ->
            val transforms = event("${m.groupValues[1]} transforms into ${m.groupValues[2]}", self) ?: return null
            val subject = subject(m.groupValues[1], self) ?: return null
            return listOf(transforms, EventPattern.ZoneChange(subject, from = Zone.Battlefield, to = Zone.Graveyard))
        }
        // mom chunk 03: "a permanent you control transforms or a permanent you control enters transformed" (CR 701.27a, 712.11)
        Mom.TRANSFORMS_OR_ENTERS_TRANSFORMED.matchEntire(text)?.let { m ->
            val transforms = subject(m.groupValues[1], self) ?: return null
            val enters = subject(m.groupValues[2], self) ?: return null
            return listOf(EventPattern.Transform(transforms),
                EventPattern.ZoneChange(Filters.all(enters, ObjectFilter.HasStatus(arcanum.api.Status.Transformed)), to = Zone.Battlefield))
        }
        ENTERS_OR_DIES.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            return listOf(EventPattern.ZoneChange(subject, to = Zone.Battlefield), EventPattern.ZoneChange(subject, from = Zone.Battlefield, to = Zone.Graveyard))
        }
        ONE_OR_MORE_ENTER.matchEntire(text)?.let { m -> return listOf(EventPattern.ZoneChange(Filters.noun(m.groupValues[1]) ?: return null, to = Zone.Battlefield)) }
        ATTACKS_OR_BLOCKS.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            return listOf(EventPattern.Attack(subject), EventPattern.Block(subject, attacker = ObjectFilter.Any))
        }
        // neo chunk 10: "this creature blocks or becomes blocked" (once each combat either way, CR 509.3a, 509.3c)
        BLOCKS_OR_BECOMES_BLOCKED.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            return listOf(EventPattern.Block(subject, attacker = ObjectFilter.Any), EventPattern.BecomesBlocked(subject, ObjectFilter.Any))
        }
        // bfz sweep: "this creature blocks or becomes blocked by one or more red creatures" (once each combat either way, CR 509.3a, 509.3e)
        BLOCKS_OR_BECOMES_BLOCKED_BY_ONE_OR_MORE.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            val others = Filters.noun(m.groupValues[2]) ?: return null
            return listOf(EventPattern.Block(subject, attacker = others), EventPattern.BecomesBlocked(subject, others))
        }
        // mkm chunk 01: "this creature enters or is turned face up" (CR 702.168d: turning it face up isn't entering)
        Mkm.ENTERS_OR_TURNED_FACE_UP.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            return listOf(EventPattern.ZoneChange(subject, to = Zone.Battlefield), EventPattern.TurnedFaceUp(subject))
        }
        // one chunk 10: "an equipped creature you control other than Rhuk attacks or dies"
        ATTACKS_OR_DIES.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            return listOf(EventPattern.Attack(subject), EventPattern.ZoneChange(subject, from = Zone.Battlefield, to = Zone.Graveyard))
        }
        // chunk 36: "Korvold enters or attacks"
        ENTERS_OR_ATTACKS.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            return listOf(EventPattern.ZoneChange(subject, to = Zone.Battlefield), EventPattern.Attack(subject))
        }
        // rvr chunk 05: "Ilharg dies or is put into exile from the battlefield" (two zone changes of one object)
        DIES_OR_EXILED_FROM_BATTLEFIELD.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            return listOf(EventPattern.ZoneChange(subject, from = Zone.Battlefield, to = Zone.Graveyard), EventPattern.ZoneChange(subject, from = Zone.Battlefield, to = Zone.Exile))
        }
        // chunk 35: "this creature dies or another artifact you control is put into a graveyard from the battlefield"
        DIES_OR_PUT_INTO_GRAVEYARD.matchEntire(text)?.let { m ->
            return listOf(m.groupValues[1], m.groupValues[2]).map {
                EventPattern.ZoneChange(subject(it, self) ?: return null, from = Zone.Battlefield, to = Zone.Graveyard)
            }
        }
        event(text, self)?.let { return listOf(it) }
        // vow chunk 03: "this creature enters or becomes the target of an Aura spell", "this Aura enters or enchanted creature becomes the
        // target of an Aura spell" (one ability, two events, CR 603.2): the second event of the same object or of its own subject
        Vow.ENTERS_OR.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            val second = event("${m.groupValues[1]} ${m.groupValues[3]}", self) ?: event(m.groupValues[3], self) ?: return null
            val first = if (m.groupValues[2] == "attacks") EventPattern.Attack(subject) else EventPattern.ZoneChange(subject, to = Zone.Battlefield)
            return listOf(first, second)
        }
        // m15 chunk 04: Staff of the Death Magus: "you cast a black spell or a Swamp you control enters" (one ability, two events, CR 603.2)
        M15.CAST_OR_ENTERS.matchEntire(text)?.let { m ->
            return m.groupValues.drop(1).map { event(it, self) ?: return null }
        }
        // mid chunk 08: "a creature dies or a creature card is put into a graveyard from a library" (one ability, two events of their own
        // subjects, CR 603.2, 700.4)
        DIES_OR_OTHER_EVENT.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            val second = event(m.groupValues[2], self) ?: return null
            return listOf(EventPattern.ZoneChange(subject, from = Zone.Battlefield, to = Zone.Graveyard), second)
        }
        // eld chunk 03: Syr Konrad, "another creature dies, or a creature card is put into a graveyard from anywhere other than the battlefield, or
        // a creature card leaves your graveyard" (one ability, three events of their own subjects, CR 603.2)
        if (", or " in text) {
            val parts = text.split(", or ")
            if (parts.size >= 3) return parts.flatMap { part -> events(part, self) ?: return null }
        }
        // eld chunk 03: "a creature card is put into a graveyard from anywhere other than the battlefield" (from any zone but the battlefield,
        // a dying creature not included, CR 700.4)
        PUT_INTO_GRAVEYARD_FROM_ANYWHERE_BUT_BATTLEFIELD.matchEntire(text)?.let { m ->
            return listOf(EventPattern.ZoneChange(Filters.all(Filters.noun(m.groupValues[1]) ?: return null, ObjectFilter.Category(arcanum.api.ObjectCategory.Card)),
                to = Zone.Graveyard, notFrom = Zone.Battlefield))
        }
        return null
    }

    fun event(text: String, self: Set<String>): EventPattern? {
        ActionWordings.event(text) { subject(it, self) }?.let { return it }
        MechanicWordings.event(text)?.let { return it }
        MechanicWordings.subjectEvent(text) { subject(it, self) }?.let { return it }
        EclPhrases.event(text, self)?.let { return it } // ecl
        FraPhrases.event(text, self)?.let { return it } // fra
        Dmu.event(text, self)?.let { return it } // dmu
        LciPhrases.event(text, self)?.let { return it } // lci
        DomPhrases.event(text)?.let { return it } // dom
        AerPhrases.event(text)?.let { return it } // aer
        VcubePhrases.event(text) { subject(it, self) }?.let { return it } // vcube
        SoiPhrases.event(text, self)?.let { return it } // soi
        HouPhrases.event(text, self)?.let { return it } // hou
        // bro chunk 05: "you choose to put one or more cards on the bottom of your library while scrying" (CR 701.22a)
        Bro.SCRIED_TO_BOTTOM.matchEntire(text)?.let { m -> return EventPattern.ScriedToBottom(when (m.groupValues[1]) {
            "you" -> PlayerFilter.You
            "an opponent" -> PlayerFilter.Opponent
            else -> PlayerFilter.Any
        }) }
        // gtc chunk 01: battalion, "this creature and at least two other creatures attack": declared as attackers together
        // (CR 508.1a)
        AND_AT_LEAST_OTHERS_ATTACK.matchEntire(text)?.let { m ->
            return EventPattern.Attack(subject(m.groupValues[1], self) ?: return null, withOthers = Numbers.count(m.groupValues[2]) ?: return null)
        }
        gtcEvent(text, self)?.let { return it }
        // blb chunk 11: "one or more other creatures you control leave the battlefield without dying" (CR 700.4: dying is
        // going to a graveyard from the battlefield)
        LEAVES_WITHOUT_DYING.matchEntire(text)?.let { m ->
            return EventPattern.ZoneChange(subject(m.groupValues[1], self) ?: return null, from = Zone.Battlefield, notTo = Zone.Graveyard)
        }
        // blb chunk 11: "this creature deals damage to an opponent"
        // zen chunk 03: "a source you control deals damage to an opponent" is SOURCE_DEALS_DAMAGE_TO's, below
        DEALS_DAMAGE_TO_AN_OPPONENT.matchEntire(text)?.let { m ->
            return EventPattern.Damage(subject(m.groupValues[1], self) ?: return@let, arcanum.api.RecipientFilter(players = PlayerFilter.Opponent))
        }
        // dsk chunk 12: "this creature becomes the target of a spell or ability an opponent controls"
        BECOMES_TARGET_OF_OPPONENTS.matchEntire(text)?.let { m ->
            // m19 chunk 02: Amulet of Safekeeping: "you become the target of …": only you, no permanent (CR 115.10)
            if (m.groupValues[1] == "you") return EventPattern.BecomesTarget(ObjectFilter.Not(ObjectFilter.Any), ObjectFilter.ControlledBy(PlayerFilter.Opponent),
                players = PlayerFilter.You)
            if (!text.contains(" becomes ")) return null
            // khm chunk 08: "you or another permanent you control becomes the target of …" (you too, CR 115.10)
            val you = m.groupValues[1].startsWith("you or ")
            return EventPattern.BecomesTarget(subject(m.groupValues[1].removePrefix("you or "), self) ?: return null, ObjectFilter.ControlledBy(PlayerFilter.Opponent),
                players = PlayerFilter.You.takeIf { you })
        }
        // dsk chunk 12: "one or more land cards are put into your graveyard from your library" (a batch)
        // rvr chunk 05: "this card is put into your graveyard from your library" (Narcomoeba)
        PUT_INTO_YOUR_GRAVEYARD_FROM_LIBRARY.matchEntire(text)?.let { m ->
            val subject = subject(m.groupValues[1], self) ?: return null
            // mid chunk 08: "into a graveyard from a library": any player's card (CR 404.1)
            if (m.groupValues[2] == "a") return EventPattern.ZoneChange(subject, from = Zone.Library, to = Zone.Graveyard)
            val owner = if (m.groupValues[2] == "your") PlayerFilter.You else PlayerFilter.Opponent
            // rvr chunk 05: this card goes only to its owner's graveyard, yours (CR 400.3, 108.3)
            if (subject == ObjectFilter.Is(Objects.Self) && owner == PlayerFilter.You)
                return EventPattern.ZoneChange(subject, from = Zone.Library, to = Zone.Graveyard)
            return EventPattern.ZoneChange(Filters.all(subject, ObjectFilter.OwnedBy(owner)),
                from = Zone.Library, to = Zone.Graveyard)
        }
        // dsk chunk 11: "a creature you control becomes blocked" (once per combat each, CR 509.3c)
        // mom chunk 02, isd chunk 04: "this creature becomes blocked by a creature", "… by a Vampire" (once per blocker, CR 509.3d)
        BECOMES_BLOCKED_BY.matchEntire(text)?.let { m ->
            return EventPattern.BecomesBlocked(subject(m.groupValues[1], self) ?: return null, Filters.noun(m.groupValues[2]) ?: return null, perBlocker = true)
        }
        // bfz chunk 06: "equipped creature becomes blocked by one or more colorless creatures" (once, however many of them block it, CR 509.3e)
        BECOMES_BLOCKED_BY_ONE_OR_MORE.matchEntire(text)?.let { m ->
            return EventPattern.BecomesBlocked(subject(m.groupValues[1], self) ?: return null, Filters.noun(m.groupValues[2]) ?: return null)
        }
        BECOMES_BLOCKED.matchEntire(text)?.let { m -> return EventPattern.BecomesBlocked(subject(m.groupValues[1], self) ?: return null, ObjectFilter.Any) }
        // dsk chunk 11: "one or more creatures die" (a batch), "an opponent draws a card"
        DIE_PLURAL.matchEntire(text)?.let { m -> return EventPattern.ZoneChange(subject(m.groupValues[1], self) ?: return null, from = Zone.Battlefield, to = Zone.Graveyard) }
        // neo chunk 10: "one or more noncreature permanents are returned to hand" (from the battlefield to their owners' hands, CR 400.3)
        RETURNED_TO_HAND.matchEntire(text)?.let { m -> return EventPattern.ZoneChange(subject(m.groupValues[1], self) ?: return null, from = Zone.Battlefield, to = Zone.Hand) }
        if (text == "an opponent draws a card") return EventPattern.Draw(PlayerFilter.Opponent)
        if (text == "a player draws a card") return EventPattern.Draw(PlayerFilter.Any) // bfz chunk 06
        // dsk chunk 10: "enchanted creature is dealt damage", "enchanted player is dealt damage", "this creature is dealt damage"
        // one chunk 10: "a source deals damage to this creature": the recipient of "is dealt damage", but once for each source's
        // damage (CR 603.2c), unlike "is dealt damage"
        A_SOURCE_DEALS_DAMAGE_TO.matchEntire(text)?.let { m ->
            val dealt = event("${m.groupValues[1]} is dealt damage", self) as? EventPattern.Damage ?: return null
            return dealt.copy(per = arcanum.api.DamageOccurrence.SourceAndRecipient)
        }
        // m14 chunk 03: Chandra's Phoenix, "an opponent is dealt damage by a red instant or sorcery spell you control or by a red planeswalker you
        // control": those sources' damage to an opponent (CR 120.1, 603.2)
        M14.OPPONENT_IS_DEALT_DAMAGE_BY.matchEntire(text)?.let { m ->
            return EventPattern.Damage(Filters.noun(m.groupValues[1].replace(" or by ", " or ")) ?: return null, arcanum.api.RecipientFilter(players = PlayerFilter.Opponent))
        }
        // rvr fixes: once for all the damage the recipient is dealt at once, from any number of sources (CR 603.2c)
        IS_DEALT_DAMAGE.matchEntire(text)?.let { m ->
            if (m.groupValues[1] == "enchanted player")
                return EventPattern.Damage(ObjectFilter.Any, arcanum.api.RecipientFilter(players = PlayerFilter.Is(Players.AttachedTo(Objects.Self))), per = arcanum.api.DamageOccurrence.Recipient)
            return EventPattern.Damage(ObjectFilter.Any, arcanum.api.RecipientFilter(objects = subject(m.groupValues[1], self) ?: return null),
                excess = m.groupValues[2] == "excess ",
                // m15 chunk 04: Wall of Essence: "this creature is dealt combat damage" (CR 510.2)
                combat = when (m.groupValues[2]) { "combat " -> true; "noncombat " -> false; else -> null }, per = arcanum.api.DamageOccurrence.Recipient)
        }
        // dsk chunk 08: "you cast an instant or sorcery spell that targets only a single creature you control", "you gain life",
        // "you lose life"
        // iko chunk 06c: Slitherwisp: "you cast another spell that has flash" (not this card itself, CR 109.1)
        YOU_CAST_SPELL_THAT.matchEntire(text)?.let { m ->
            val spell = Filters.noun(m.groupValues[2]) ?: return null
            return EventPattern.Cast(if (m.groupValues[1] == "another") Filters.all(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)), spell) else spell, by = PlayerFilter.You)
        }
        // blb gaps 2: "you cast a creature spell with mana value 4 or greater" (the event's object is a spell: the filter names its kind)
        YOU_CAST_SPELL_WITH.matchEntire(text)?.let { m -> return EventPattern.Cast(Filters.spellKind(m.groupValues[1] + " " + m.groupValues[2]) ?: return null, by = PlayerFilter.You) }
        if (text == "you gain life") return EventPattern.GainLife(PlayerFilter.You)
        if (text == "you lose life") return EventPattern.LoseLife(PlayerFilter.You)
        // rna chunk 07b: Font of Agonies: "you pay life" (as a cost or for an effect, its amount the life paid, CR 119.4)
        if (text == "you pay life") return EventPattern.PayLife(PlayerFilter.You)
        // mom chunk 02: "a source deals damage to Rona" (any source, CR 120.1)
        A_SOURCE_DEALS_DAMAGE_TO_OBJECT.matchEntire(text)?.let { m ->
            subject(m.groupValues[1], self)?.let { return EventPattern.Damage(ObjectFilter.Any, arcanum.api.RecipientFilter(objects = it)) }
        }
        // dsk chunk 07: "a source you control deals noncombat damage to an opponent"
        SOURCE_DEALS_DAMAGE_TO.matchEntire(text)?.let { m ->
            // mom chunk 03: "a source an opponent controls deals damage to you or a permanent you control" (either recipient)
            val source = if (m.groupValues[1] == "a source you control") ObjectFilter.ControlledBy(PlayerFilter.You)
                else if (m.groupValues[1] == "a source an opponent controls") ObjectFilter.ControlledBy(PlayerFilter.Opponent) else subject(m.groupValues[1], self) ?: return@let
            val combat = when (m.groupValues[2]) { "noncombat " -> false; "combat " -> true; else -> null }
            val to = when (m.groupValues[3]) {
                "an opponent" -> arcanum.api.RecipientFilter(players = PlayerFilter.Opponent)
                "a player" -> arcanum.api.RecipientFilter(players = PlayerFilter.Any)
                "you" -> arcanum.api.RecipientFilter(players = PlayerFilter.You)
                "you or a permanent you control" -> arcanum.api.RecipientFilter(objects = Filters.noun("permanent you control"), players = PlayerFilter.You)
                // mom chunk 13: "an opponent or battle" (any battle, CR 310.6)
                "an opponent or battle" -> arcanum.api.RecipientFilter(objects = ObjectFilter.Type(arcanum.api.CardType.Battle), players = PlayerFilter.Opponent)
                "a player or battle" -> arcanum.api.RecipientFilter(objects = ObjectFilter.Type(arcanum.api.CardType.Battle), players = PlayerFilter.Any)
                // otj chunk 12r: "a source you control deals noncombat damage to a creature" (a permanent dealt damage, CR 120.3)
                else -> arcanum.api.RecipientFilter(objects = Filters.noun(m.groupValues[3].removePrefix("a ").removePrefix("an ")) ?: return@let)
            }
            return EventPattern.Damage(source, to, combat = combat)
        }
        // dsk chunk 06: "this creature or another permanent you control is turned face up", "you turn a permanent face up"
        // (CR 708.8: its controller turns it), "you sacrifice this enchantment"
        IS_TURNED_FACE_UP.matchEntire(text)?.let { m -> return EventPattern.TurnedFaceUp(subject(m.groupValues[1], self) ?: return null) }
        YOU_TURN_FACE_UP.matchEntire(text)?.let { m ->
            return EventPattern.TurnedFaceUp(Filters.all(Filters.noun(m.groupValues[1]) ?: return null, ObjectFilter.ControlledBy(PlayerFilter.You)))
        }
        // emn chunk 03: Foul Emissary, "you sacrifice this creature while casting a spell with emerge" (CR 601.2, 702.119)
        YOU_SACRIFICE_SELF_WHILE_CASTING.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let { m ->
            return EventPattern.Sacrifice(ObjectFilter.Is(Objects.Self), whileCasting = Filters.noun(m.groupValues[2]) ?: return null)
        }
        YOU_SACRIFICE_SELF.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let { return EventPattern.Sacrifice(ObjectFilter.Is(Objects.Self)) }
        // dsk chunk 05: "you manifest dread" (CR 701.62b); "the beginning of each opponent's upkeep"
        if (text == "you manifest dread") return EventPattern.ManifestDread(PlayerFilter.You)
        if (text == "the beginning of each opponent's upkeep") return EventPattern.StepBegins(arcanum.api.TurnStep.Upkeep, PlayerFilter.Opponent)
        // dsk chunk 01: unlocking a door of a Room (CR 709.5h, i); only its controller unlocks it
        if (text == "you unlock this door") return EventPattern.Unlock(ObjectFilter.Is(Objects.Self), thisDoor = true)
        YOU_FULLY_UNLOCK.matchEntire(text)?.let { m ->
            return EventPattern.Unlock(Filters.noun(m.groupValues[1] + " you control") ?: return null, fully = true)
        }
        // chunk 20
        DIES.matchEntire(text)?.let { m ->
            return EventPattern.ZoneChange(subject(m.groupValues[1], self) ?: return null, from = Zone.Battlefield, to = Zone.Graveyard)
        }
        // trk chunk 12: a plural name of this object ("When The Duras Sisters die", CR 700.4)
        SELF_DIE.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let {
            return EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard)
        }
        // otj chunk 08, one chunk 04: "this Equipment becomes attached to a creature" (CR 701.3a; the attachment is the event's object)
        BECOMES_ATTACHED.matchEntire(text)?.let { m ->
            // m15 chunk 04: Brood Keeper: "an Aura becomes attached to this creature"
            val to = if (m.groupValues[2].isNotEmpty()) Filters.noun(m.groupValues[3]) ?: return null
                else subject(m.groupValues[3], self)?.takeIf { it == ObjectFilter.Is(Objects.Self) } ?: return null
            return EventPattern.Attach(subject(m.groupValues[1], self) ?: return null, to = to)
        }
        BECOMES_UNATTACHED.matchEntire(text)?.let { m ->
            val from = Filters.noun(m.groupValues[2]) ?: return null
            return EventPattern.Unattach(subject(m.groupValues[1], self) ?: return null, from = from)
        }
        // chunk 21
        // lci chunk 05: also "an opponent discards a land card"
        // m15 chunk 04: Waste Not: "an opponent discards a noncreature, nonland card": not read before its noun is there ("a noncreature")
        YOU_DISCARD.matchEntire(text)?.takeIf { WORD_CARD.containsMatchIn(it.groupValues[2]) }?.let { m ->
            val cards = if (m.groupValues[2] == "card") ObjectFilter.Any else Filters.noun(m.groupValues[2]) ?: return null
            return EventPattern.Discard(cards, players = if (m.groupValues[1] == "you discard") PlayerFilter.You else PlayerFilter.Opponent)
        }
        BEGINNING_OF_YOUR.matchEntire(text)?.let { m ->
            val step = STEPS[m.groupValues[1]] ?: return null
            return EventPattern.StepBegins(step, PlayerFilter.You)
        }
        // chunks 45, 46: "at the beginning of combat on your turn"
        if (text == "the beginning of combat on your turn") return EventPattern.StepBegins(arcanum.api.TurnStep.BeginningOfCombat, PlayerFilter.You)
        // trk chunk 12: "at the beginning of combat on each player's turn" (CR 507.1)
        if (text == "the beginning of combat on each player's turn") return EventPattern.StepBegins(arcanum.api.TurnStep.BeginningOfCombat, PlayerFilter.Any)
        // ori chunk 04: "at the beginning of combat on each opponent's turn"
        if (text == "the beginning of combat on each opponent's turn") return EventPattern.StepBegins(arcanum.api.TurnStep.BeginningOfCombat, PlayerFilter.Opponent)
        // chunk 47: "a player sacrifices a permanent"
        // mkm chunk 10: "an opponent sacrifices an artifact" (only a permanent's controller sacrifices it, CR 701.21a)
        PLAYER_SACRIFICES.matchEntire(text)?.let { m ->
            val kind = Filters.noun(m.groupValues[2]) ?: return null
            return EventPattern.Sacrifice(if (m.groupValues[1] == "a player") kind else Filters.all(kind, ObjectFilter.ControlledBy(PlayerFilter.Opponent)))
        }
        // trk chunk 01: "this land enters untapped" / "a creature enters tapped": the permanent as it entered (CR 603.6a, 603.10)
        ENTERS_TAPPED_OR_UNTAPPED.matchEntire(text)?.let { m ->
            val tapped = ObjectFilter.HasStatus(arcanum.api.Status.Tapped)
            val status = if (m.groupValues[2] == "untapped") ObjectFilter.Not(tapped) else tapped
            return EventPattern.ZoneChange(Filters.all(subject(m.groupValues[1], self) ?: return null, status), to = Zone.Battlefield)
        }
        // avr chunk 01: "this Aura enters attached to a creature" (CR 303.4a, 603.6a)
        Avr.ENTERS_ATTACHED_TO.matchEntire(text)?.let { m ->
            return EventPattern.ZoneChange(Filters.all(subject(m.groupValues[1], self) ?: return null,
                ObjectFilter.Attached(to = Objects.Each(Filters.noun(m.groupValues[2]) ?: return null))), to = Zone.Battlefield)
        }
        ENTERS.matchEntire(text)?.let { m -> return EventPattern.ZoneChange(subject(m.groupValues[1], self) ?: return null, to = Zone.Battlefield) }
        PUT_INTO_GRAVEYARD_FROM_BATTLEFIELD.matchEntire(text)?.let { m ->
            // bro chunk 07: also "is put into exile from the battlefield" (a leaves-the-battlefield trigger, CR 603.10a)
            return EventPattern.ZoneChange(subject(m.groupValues[1], self) ?: return null, from = Zone.Battlefield,
                to = if (m.groupValues[2] == "exile") Zone.Exile else Zone.Graveyard)
        }
        // kld chunk 04: Aetherworks Marvel, "a permanent you control is put into a graveyard": with no zone named, still from the battlefield (only
        // a permanent is one, CR 110.1; a token too, CR 111.7), judged as it last existed there (CR 603.10a)
        Kld.PUT_INTO_A_GRAVEYARD.matchEntire(text)?.takeIf { Kld.ONLY_A_PERMANENT.containsMatchIn(it.groupValues[1]) }?.let { m ->
            return EventPattern.ZoneChange(subject(m.groupValues[1], self) ?: return null, from = Zone.Battlefield, to = Zone.Graveyard)
        }
        // aer chunk 01: "enchanted artifact is put into a graveyard": without "from the battlefield", as what an Aura or Equipment is attached to is
        // on it (CR 303.4b, 301.5a, 603.6e)
        ATTACHED_PUT_INTO_GRAVEYARD.matchEntire(text)?.let { m ->
            return EventPattern.ZoneChange(subject(m.groupValues[1], self) ?: return null, from = Zone.Battlefield, to = Zone.Graveyard)
        }
        // chunk 12
        // "you cast a creature spell": the event's object is always a spell, so the filter names only its kind.
        // fdn chunk 11c: "you cast a spell of the chosen color" (the color an as-enters choice remembered)
        YOU_CAST_OF_CHOSEN.matchEntire(text)?.let { m ->
            return EventPattern.Cast(spell = Filters.noun(m.groupValues[1]) ?: return null, by = PlayerFilter.You)
        }
        // inr chunk 09: "you cast another Vampire spell" (not this card itself, CR 109.1)
        YOU_CAST_ANOTHER.matchEntire(text)?.let { m ->
            return EventPattern.Cast(spell = Filters.all(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)), Filters.spellKind(m.groupValues[1]) ?: return null), by = PlayerFilter.You)
        }
        YOU_CAST.matchEntire(text)?.let { m ->
            // znr chunk 01: "you cast a kicked spell" (its kicker cost was paid, CR 702.33d)
            if (m.groupValues[1] == "kicked") return EventPattern.Cast(spell = ObjectFilter.WasPaid(arcanum.api.Keyword.Kicker.Kind, times = 1), by = PlayerFilter.You)
            val kind = m.groupValues[1].takeIf { it.isNotEmpty() }?.let { Filters.spellKind(it) ?: return null } ?: ObjectFilter.Any
            return EventPattern.Cast(spell = kind, by = PlayerFilter.You)
        }
        // chunk 25: "a creature is put into your graveyard from the battlefield": a card goes to its owner's graveyard
        PUT_INTO_OWNERS_GRAVEYARD.matchEntire(text)?.let { m ->
            val owner = if (m.groupValues[2] == "your") PlayerFilter.You else PlayerFilter.Opponent
            return EventPattern.ZoneChange(Filters.all(subject(m.groupValues[1], self) ?: return null, ObjectFilter.OwnedBy(owner)),
                from = Zone.Battlefield, to = Zone.Graveyard)
        }
        // chunk 26: "one or more creature cards leave your graveyard" (looks back in time, CR 603.10a)
        LEAVE_YOUR_GRAVEYARD.matchEntire(text)?.let { m ->
            return EventPattern.ZoneChange(Filters.all(subject(m.groupValues[1], self) ?: return null, ObjectFilter.OwnedBy(PlayerFilter.You)),
                from = Zone.Graveyard)
        }
        // chunk 26: "a creature you control deals combat damage to a player"
        // isd chunk 03: "a creature deals combat damage to enchanted player" (a Curse's player, CR 303.4e)
        DEALS_COMBAT_DAMAGE_TO_A_PLAYER.matchEntire(text)?.let { m ->
            val to = if (m.groupValues[2] == "enchanted player") PlayerFilter.Is(Players.AttachedTo(Objects.Self)) else PlayerFilter.Any
            return EventPattern.Damage(subject(m.groupValues[1], self) ?: return null, arcanum.api.RecipientFilter(players = to), combat = true)
        }
        // chunk 25: "you play a land" (CR 305.1)
        if (text == "you play a land") return EventPattern.PlayLand(players = PlayerFilter.You, lands = ObjectFilter.Any)
        // vcube chunk 07: City of Traitors, "you play another land" (not this land itself; a land put onto the battlefield isn't played, CR 305.4)
        if (text == "you play another land") return EventPattern.PlayLand(players = PlayerFilter.You, lands = ObjectFilter.Not(ObjectFilter.Is(Objects.Self)))
        // chunk 14: "a player casts an instant or sorcery spell", "a player taps an Island for mana", "an opponent gains life"
        // neo chunk 10: "you activate a ninjutsu ability" (an ability of that keyword's expansion, granted ones too, CR 702.49a)
        // hou chunk 07: Vizier of the Anointed, "you activate an eternalize or embalm ability" (an ability of either keyword's expansion)
        ACTIVATES_KEYWORD_ABILITY.matchEntire(text)?.let { m ->
            val abilities = listOf(m.groupValues[2], m.groupValues[3]).filter { it.isNotEmpty() }
                .map { ObjectFilter.AbilityOf(keyword = arcanum.api.KeywordKind.byId(it) ?: return@let) }
            return EventPattern.Activate(ObjectFilter.Any, if (m.groupValues[1] == "you") PlayerFilter.You else PlayerFilter.Opponent,
                ability = abilities.singleOrNull() ?: ObjectFilter.Or(abilities))
        }
        PLAYER_CASTS.matchEntire(text)?.let { m ->
            // dka chunk 02: "enchanted player casts an instant or sorcery spell" (a Curse's player, CR 303.4b)
            val kind = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { Filters.spellKind(it) ?: return null } ?: ObjectFilter.Any
            return EventPattern.Cast(kind, by = if (m.groupValues[1] == "enchanted") PlayerFilter.Is(Players.AttachedTo(Objects.Self)) else PlayerFilter.Any)
        }
        PLAYER_TAPS_FOR_MANA.matchEntire(text)?.let { m -> return EventPattern.Tap(Filters.noun(m.groupValues[1].removeArticle()) ?: return null, forMana = true) }
        // dsk chunk 02: "a creature you control attacks alone" (CR 506.5)
        ATTACKS_ALONE.matchEntire(text)?.let { m -> return EventPattern.Attack(subject(m.groupValues[1], self) ?: return null, alone = true) }
        // mom chunk 08: "this creature attacks a battle": only an attack on a battle (CR 506.2, 508.1b)
        ATTACKS_A_PERMANENT.matchEntire(text)?.let { m ->
            val type = if (m.groupValues[2] == "battle") arcanum.api.CardType.Battle else arcanum.api.CardType.Planeswalker
            return EventPattern.Attack(subject(m.groupValues[1], self) ?: return null,
                target = arcanum.api.RecipientFilter(objects = ObjectFilter.Type(type)))
        }
        // chunk 36: "this creature attacks"
        ATTACKS.matchEntire(text)?.let { m -> return EventPattern.Attack(subject(m.groupValues[1], self) ?: return null) }
        // chunk 35: "you sacrifice a permanent": only a permanent's controller can sacrifice it (CR 701.21a), and what is
        // sacrificed is always a permanent, so the filter names only its kind and its controller.
        YOU_SACRIFICE.matchEntire(text)?.let { m ->
            val kind = if (m.groupValues[1] == "permanent") null else Filters.noun(m.groupValues[1]) ?: return null
            val yours = ObjectFilter.ControlledBy(PlayerFilter.You)
            return EventPattern.Sacrifice(if (kind == null) yours else Filters.all(kind, yours))
        }
        if (text == "an opponent gains life") return EventPattern.GainLife(PlayerFilter.Opponent)
        // dka chunk 05: a player losing for any reason (CR 104.3)
        if (text == "a player loses the game") return EventPattern.LoseGame(PlayerFilter.Any)
        if (text == "an opponent loses the game") return EventPattern.LoseGame(PlayerFilter.Opponent)
        // blb chunk 01
        if (text == "you gain life") return EventPattern.GainLife(PlayerFilter.You)
        // blb chunk 05: "this Class becomes level 2" (CR 717.2a)
        BECOMES_LEVEL.matchEntire(text)?.let { m -> return EventPattern.BecomesLevel(subject(m.groupValues[1], self) ?: return null, m.groupValues[2].toInt()) }
        // blb chunk 05: "one or more creatures you control die"
        ONE_OR_MORE_DIE.matchEntire(text)?.let { m ->
            return EventPattern.ZoneChange(Filters.noun(m.groupValues[1]) ?: return null, from = Zone.Battlefield, to = Zone.Graveyard)
        }
        // otj chunk 04: "you commit a crime" (CR 700.13)
        if (text == "you commit a crime") return EventPattern.CommitCrime(PlayerFilter.You)
        // trk chunk 06: "you face a dilemma" (CR 700.17)
        if (text == "you face a dilemma") return EventPattern.FaceDilemma(PlayerFilter.You)
        // otj chunk 06: "you activate an ability that targets a creature or player" (the ability on the Stack; a mana ability
        // doesn't target, CR 605.1a, 115.1b)
        Otj.ACTIVATE_ABILITY_THAT_TARGETS.matchEntire(text)?.let { m ->
            val player = m.groupValues[2].isNotEmpty()
            val objects = Filters.noun(m.groupValues[1]) ?: return null
            return EventPattern.Activate(ObjectFilter.Any, PlayerFilter.You,
                ability = ObjectFilter.Targets(objects = Objects.Each(objects), players = if (player) arcanum.api.Players.Each(PlayerFilter.Any) else null))
        }
        // blb chunk 04: "you expend 4" (CR 700.14)
        YOU_EXPEND.matchEntire(text)?.let { m -> return EventPattern.Expend(m.groupValues[1].toInt(), PlayerFilter.You) }
        // blb chunk 01: "a creature you control becomes the target of a spell or ability an opponent controls" (CR 115.10)
        // mom chunk 13: an ability from that keyword's expansion (CR 702.165a: backup's triggered ability)
        BECOMES_TARGET_OF_KEYWORD_ABILITY.matchEntire(text)?.let { m ->
            val keyword = arcanum.api.KeywordKind.byId(m.groupValues[2]) ?: return@let
            return EventPattern.BecomesTarget(subject(m.groupValues[1], self) ?: return null, by = ObjectFilter.AbilityOf(keyword = keyword))
        }
        // one chunk 02: "a creature you control becomes the target of a spell" (any player's spell, not an ability)
        BECOMES_TARGET.matchEntire(text)?.let { m ->
            // mh3 chunk 11: no controller, "this creature becomes the target of a spell or ability" (anyone's)
            val controller = when (m.groupValues[4]) {
                "you control" -> ObjectFilter.ControlledBy(PlayerFilter.You)
                "an opponent controls" -> ObjectFilter.ControlledBy(PlayerFilter.Opponent)
                else -> null
            }
            // vow chunk 03: "the target of an Aura spell" (CR 303.4a: an Aura spell targets what it will enchant)
            val spell = when {
                m.groupValues[3].isNotEmpty() -> Filters.noun(m.groupValues[2]) ?: return@let
                m.groupValues[2] == "spell" -> ObjectFilter.Category(arcanum.api.ObjectCategory.Spell)
                else -> null
            }
            val by = listOfNotNull(spell, controller).let { if (it.isEmpty()) ObjectFilter.Any else it.singleOrNull() ?: ObjectFilter.And(it) }
            return EventPattern.BecomesTarget(subject(m.groupValues[1], self) ?: return null, by = by)
        }
        // chunk 33: leaves-the-battlefield (CR 603.6c)
        LEAVES_THE_BATTLEFIELD.matchEntire(text)?.let { m ->
            return EventPattern.ZoneChange(subject(m.groupValues[1], self) ?: return null, from = Zone.Battlefield)
        }
        // chunk 32: "this creature enters from your hand"
        ENTERS_FROM_YOUR_HAND.matchEntire(text)?.let { m ->
            return EventPattern.ZoneChange(subject(m.groupValues[1], self) ?: return null, from = Zone.Hand, to = Zone.Battlefield)
        }
        // chunk 42: "you sacrifice a land": only its controller sacrifices a permanent (CR 701.21a)
        YOU_SACRIFICE.matchEntire(text)?.let { m ->
            return EventPattern.Sacrifice(Filters.all(Filters.noun(m.groupValues[1]) ?: return null, ObjectFilter.ControlledBy(PlayerFilter.You)))
        }
        // chunk 50: "a land card is put into your graveyard from anywhere": a card goes to its owner's graveyard; tokens
        // aren't cards (CR 108.2b)
        PUT_INTO_YOUR_GRAVEYARD_FROM_ANYWHERE.matchEntire(text)?.let { m ->
            val cards = listOfNotNull(subject(m.groupValues[1], self) ?: return null,
                ObjectFilter.Category(arcanum.api.ObjectCategory.Card).takeIf { m.groupValues[1].contains("card") })
            // mid chunk 04: "one or more creature cards are put into graveyards from anywhere" (any player's graveyard)
            val owner = if (m.groupValues[2] == "your graveyard") listOf(ObjectFilter.OwnedBy(PlayerFilter.You)) else emptyList()
            return EventPattern.ZoneChange(Filters.all(*cards.toTypedArray(), *owner.toTypedArray()), to = Zone.Graveyard)
        }
        // chunk 50: "you cast a spell from anywhere other than your hand" (CR 601.2a: cast from where it was)
        YOU_CAST_NOT_FROM_HAND.matchEntire(text)?.let { m ->
            val notFromHand = Filters.notFromOwnHand(if (m.groupValues[1] == "you") PlayerFilter.You else Filters.CASTERS)
            val spell = m.groupValues[2].takeIf { it.isNotEmpty() }?.let { Filters.all(Filters.noun(it) ?: return null, notFromHand) } ?: notFromHand
            return EventPattern.Cast(spell = spell, by = if (m.groupValues[1] == "you") PlayerFilter.You else PlayerFilter.Opponent)
        }
        // chunk 36: "the beginning of each end step": every player's
        BEGINNING_OF_EACH.matchEntire(text)?.let { m -> return EventPattern.StepBegins(STEPS[m.groupValues[1]] ?: return null, whose = PlayerFilter.Any) }
        // blb chunk 05: "the beginning of each opponent's upkeep"
        // fdn chunk 11c: "the beginning of each player's draw step" (every turn's step, CR 503.1)
        BEGINNING_OF_EACH_PLAYERS.matchEntire(text)?.let { m -> return EventPattern.StepBegins(STEPS[m.groupValues[1]] ?: return null, whose = PlayerFilter.Any) }
        BEGINNING_OF_EACH_OPPONENTS.matchEntire(text)?.let { m -> return EventPattern.StepBegins(STEPS[m.groupValues[1]] ?: return null, whose = PlayerFilter.Opponent) }
        // mh3 chunk 07: "the beginning of enchanted player's upkeep", "… of each of enchanted player's postcombat main phases" (an Aura enchanting a
        // player, CR 303.4; every postcombat main phase of their turns, additional ones included, CR 505.1a)
        BEGINNING_OF_ENCHANTED_PLAYERS.matchEntire(text)?.let { m ->
            val step = STEPS[m.groupValues[1]] ?: if (m.groupValues[1] == "postcombat main phases") arcanum.api.TurnStep.PostcombatMain else return null
            return EventPattern.StepBegins(step, whose = PlayerFilter.Is(Players.AttachedTo(Objects.Self)))
        }
        // chunk 52: "a creature is exiled from the battlefield"
        EXILED_FROM_THE_BATTLEFIELD.matchEntire(text)?.let { m ->
            return EventPattern.ZoneChange(subject(m.groupValues[1], self) ?: return null, from = Zone.Battlefield, to = Zone.Exile)
        }
        // stx chunk 01: "this creature is put into exile" (CR 406.1); cr 46: a permanent is put there from the battlefield, so it is a
        // leaves-the-battlefield ability (CR 109.2, 603.6c); a card from anywhere
        STX_PUT_INTO_EXILE.matchEntire(text)?.let { m ->
            return EventPattern.ZoneChange(subject(m.groupValues[1], self) ?: return null, from = Zone.Battlefield.takeIf { "card" !in m.groupValues[1] }, to = Zone.Exile)
        }
        // chunk 56: "this creature transforms into [its back face's name]": it transforms and then has that name (CR 701.27f)
        TRANSFORMS_INTO.matchEntire(text)?.let { m ->
            // mom chunk 04: "a permanent you control transforms into a Phyrexian": it is one after transforming (CR 701.27a; not a look-back
            // trigger, CR 603.10)
            val into = m.groupValues[2].takeIf { it.startsWith("a ") || it.startsWith("an ") }?.let { Filters.noun(it.substringAfter(' ')) }
            if (into != null) return EventPattern.Transform(Filters.all(subject(m.groupValues[1], self) ?: return null, into))
            if (m.groupValues[2] !in self) return null
            return EventPattern.Transform(Filters.all(subject(m.groupValues[1], self) ?: return null, ObjectFilter.Named(m.groupValues[2])))
        }
        // inr chunk 05: "equipped creature transforms" (CR 701.27a)
        TRANSFORMS.matchEntire(text)?.let { m -> return EventPattern.Transform(subject(m.groupValues[1], self) ?: return null) }
        return null
    }

    /** gtc: the Gatecrash and Dragon's Maze trigger events. */
    private fun gtcEvent(text: String, self: Set<String>): EventPattern? {
        // dmu chunk 03: "this creature enlists a creature" (CR 702.154c)
        DMU_ENLISTS.matchEntire(text)?.let { m -> return EventPattern.Enlists(subject(m.groupValues[1], self) ?: return null) }
        // dtk chunk 07: "a creature you control fights" (CR 701.14a)
        Dtk.FIGHTS.matchEntire(text)?.let { m -> return EventPattern.Fights(subject(m.groupValues[1], self) ?: return null) }
        // gtc chunk 06: "this creature blocks" (once per combat, CR 509.3a); "a creature blocks"
        // bfz sweep: "this creature blocks one or more colorless creatures" (once, however many it blocks, CR 509.3a, 509.3f)
        BLOCKS_ONE_OR_MORE.matchEntire(text)?.let { m ->
            return EventPattern.Block(subject(m.groupValues[1], self) ?: return null, attacker = Filters.noun(m.groupValues[2]) ?: return null)
        }
        GTC_BLOCKS.matchEntire(text)?.let { m -> return EventPattern.Block(subject(m.groupValues[1], self) ?: return null, attacker = ObjectFilter.Any) }
        // gtc chunk 04: "a +1/+1 counter is put on this creature" (one event per counter put, CR 122.6); "this creature evolves"
        // (CR 702.100b: +1/+1 counters put on it by its evolve ability resolving)
        GTC_COUNTER_PUT_ON.matchEntire(text)?.let { m ->
            return EventPattern.CountersPut(subject(m.groupValues[2], self) ?: return null, Counters.kind(m.groupValues[1]) ?: return null)
        }
        GTC_EVOLVES.matchEntire(text)?.let { m ->
            return EventPattern.CountersPut(subject(m.groupValues[1], self) ?: return null, arcanum.api.CounterKind.PowerToughness(1, 1),
                causedBy = ObjectFilter.AbilityOf(keyword = arcanum.api.Keyword.Evolve))
        }
        // gtc chunk 03: "you tap a Swamp for mana", "you tap this creature for mana" (only a permanent's controller taps it for mana)
        GTC_YOU_TAP_FOR_MANA.matchEntire(text)?.let { m ->
            val what = if (m.groupValues[1] in self || m.groupValues[1].replaceFirstChar { it.lowercase() } in self) ObjectFilter.Is(Objects.Self)
                else Filters.all(Filters.noun(m.groupValues[1].removeArticle()) ?: return null, ObjectFilter.ControlledBy(PlayerFilter.You))
            return EventPattern.Tap(what, forMana = true)
        }
        // gtc chunk 08: "enchanted land becomes tapped"; gtc chunk 10: "enchanted land is tapped for mana"
        GTC_BECOMES_TAPPED.matchEntire(text)?.let { m -> return EventPattern.Tap(subject(m.groupValues[1], self) ?: return null) }
        // neo chunk 05: "this Vehicle becomes crewed" (its crew ability resolves, CR 702.122e)
        BECOMES_CREWED.matchEntire(text)?.let { m -> return EventPattern.Crewed(subject(m.groupValues[1], self) ?: return null) }
        // fdn chunk 03: "equipped creature becomes untapped" (CR 701.26)
        Fdn.BECOMES_UNTAPPED.matchEntire(text)?.let { m -> return EventPattern.Untap(subject(m.groupValues[1], self) ?: return null) }
        // dmr chunk 07: "a basic land is tapped for mana of the chosen color" (CR 106.12a)
        DMR_IS_TAPPED_FOR_MANA_OF_CHOSEN.matchEntire(text)?.let { m ->
            val what = subject(m.groupValues[1], self) ?: Filters.noun(m.groupValues[1].removeArticle()) ?: return null
            return EventPattern.Tap(what, forMana = true, producingColor = arcanum.api.ColorRef.Remembered("color")) // Sentences.CHOSEN_COLOR
        }
        GTC_IS_TAPPED_FOR_MANA.matchEntire(text)?.let { m -> return EventPattern.Tap(subject(m.groupValues[1], self) ?: return null, forMana = true) }
        // gtc chunk 07: "this creature deals combat damage" (to any player or permanent); dmr chunk 02: "enchanted creature deals damage"
        // (combat or not, CR 120.1); rvr fixes: once for all it deals at once (CR 603.2c)
        GTC_DEALS_COMBAT_DAMAGE.matchEntire(text)?.let { m ->
            return EventPattern.Damage(subject(m.groupValues[1], self) ?: return null, arcanum.api.RecipientFilter(), combat = true.takeIf { m.groupValues[2].isNotEmpty() },
                per = arcanum.api.DamageOccurrence.Source)
        }
        // dmr chunk 04: "this creature deals damage to a creature" (combat or not, CR 120.1; to any one creature)
        DMR_DEALS_DAMAGE_TO_A.matchEntire(text)?.let { m ->
            val to = when (m.groupValues[3]) {
                "player" -> arcanum.api.RecipientFilter(players = PlayerFilter.Any)
                "opponent" -> arcanum.api.RecipientFilter(players = PlayerFilter.Opponent)
                else -> arcanum.api.RecipientFilter(objects = Filters.noun(m.groupValues[3]) ?: return null)
            }.let { r ->
                // dmr chunk 07: "a creature or opponent"
                when (m.groupValues[4]) { "player" -> r.copy(players = PlayerFilter.Any); "opponent" -> r.copy(players = PlayerFilter.Opponent); else -> r }
            }
            return EventPattern.Damage(subject(m.groupValues[1], self) ?: return null, to, combat = true.takeIf { m.groupValues[2].isNotEmpty() })
        }
        // dgm: "a creature deals combat damage to you"
        GTC_DEALS_COMBAT_DAMAGE_TO_YOU.matchEntire(text)?.let { m ->
            return EventPattern.Damage(subject(m.groupValues[1], self) ?: return null, arcanum.api.RecipientFilter(players = PlayerFilter.You), combat = true)
        }
        // gtc chunk 15: "an ability of equipped creature is activated, if it isn't a mana ability" (mana abilities aren't on the
        // Stack, CR 605.3b, so they can't be copied)
        Gtc.ABILITY_OF_IS_ACTIVATED_NOT_MANA.matchEntire(text)?.let { m ->
            return EventPattern.Activate(subject(m.groupValues[1], self) ?: return null, by = PlayerFilter.Any, manaAbilities = false)
        }
        // dgm: "this creature attacks a player and isn't blocked" (CR 509.1h); "a player casts a spell from their hand"; "you cast an
        // instant or sorcery spell from your library" (CR 601.2a: from where it was)
        // hou chunk 04: "this creature attacks and isn't blocked": no creature declared as a blocker for it, whatever it attacks (a player, a
        // planeswalker or a battle, CR 509.3g)
        Gtc.ATTACKS_A_PLAYER_AND_ISNT_BLOCKED.matchEntire(text)?.let { m ->
            return EventPattern.AttacksUnblocked(subject(m.groupValues[1], self) ?: return null,
                target = arcanum.api.RecipientFilter(players = PlayerFilter.Any).takeIf { m.groupValues[2].isNotEmpty() })
        }
        if (Gtc.PLAYER_CASTS_FROM_HAND.matches(text)) return EventPattern.Cast(Filters.castFromOwn(ObjectFilter.Any, Filters.CASTERS), by = PlayerFilter.Any, from = Zone.Hand)
        Gtc.OPPONENT_CASTS.matchEntire(text)?.let { m ->
            val kind = m.groupValues[1].takeIf { it.isNotEmpty() }?.let { Filters.spellKind(it.trim()) ?: return null } ?: ObjectFilter.Any
            return EventPattern.Cast(kind, by = PlayerFilter.Opponent)
        }
        Gtc.YOU_CAST_FROM_YOUR_LIBRARY.matchEntire(text)?.let { m ->
            val spell = if (m.groupValues[1].isEmpty()) ObjectFilter.Any else Filters.noun(m.groupValues[1] + " spell") ?: return null
            return EventPattern.Cast(Filters.castFromOwn(spell), by = PlayerFilter.You, from = if (m.groupValues[2] == "library") Zone.Library else Zone.Graveyard)
        }
        // gtc chunk 06: "the beginning of the end step", "the beginning of each combat": every player's (CR 513.1, 507.1)
        when (text) {
            "the beginning of the end step" -> return EventPattern.StepBegins(arcanum.api.TurnStep.End, PlayerFilter.Any)
            "the beginning of each combat" -> return EventPattern.StepBegins(arcanum.api.TurnStep.BeginningOfCombat, PlayerFilter.Any)
            // afr fixes: 'it has "At end of combat, exile this token."': as every end of combat step begins (CR 511.2)
            "end of combat" -> return EventPattern.StepBegins(arcanum.api.TurnStep.EndOfCombat, PlayerFilter.Any)
            // gtc chunk 11: the upkeep of the player who controls the enchanted creature
            "the beginning of the upkeep of enchanted creature's controller" ->
                return EventPattern.StepBegins(arcanum.api.TurnStep.Upkeep, PlayerFilter.Is(Players.ControllerOf(Objects.AttachedTo(Objects.Self))))
            // isd chunk 03: a Curse's enchanted player's upkeep (CR 303.4e: an Aura that enchants a player)
            "the beginning of enchanted player's upkeep" ->
                return EventPattern.StepBegins(arcanum.api.TurnStep.Upkeep, PlayerFilter.Is(Players.AttachedTo(Objects.Self)))
        }
        // gtc chunk 11: "a creature card is put into an opponent's graveyard from anywhere": a card goes to its owner's graveyard
        GTC_PUT_INTO_OPPONENTS_GRAVEYARD.matchEntire(text)?.let { m ->
            val cards = if (m.groupValues[1] == "a card") ObjectFilter.Category(arcanum.api.ObjectCategory.Card)
                else Filters.all(subject(m.groupValues[1], self) ?: return null, ObjectFilter.Category(arcanum.api.ObjectCategory.Card))
            return EventPattern.ZoneChange(Filters.all(cards, ObjectFilter.OwnedBy(PlayerFilter.Opponent)), to = Zone.Graveyard)
        }
        // dgm: "an instant or sorcery spell you control deals damage"; rvr fixes: once per spell for all it deals at once (CR 603.2c)
        GTC_SPELL_DEALS_DAMAGE.matchEntire(text)?.let { m ->
            return EventPattern.Damage(Filters.noun(m.groupValues[1]) ?: return null, arcanum.api.RecipientFilter(), per = arcanum.api.DamageOccurrence.Source)
        }
        return null
    }

    // gtc
    private val DMU_ENLISTS = Regex("""(.+) enlists an? creature""")
    private val GTC_BLOCKS = Regex("""(.+) blocks""")
    private val GTC_COUNTER_PUT_ON = Regex("""an? (\S+) counter is put on (.+)""")
    private val GTC_EVOLVES = Regex("""(.+) evolves""")
    private val GTC_YOU_TAP_FOR_MANA = Regex("""you tap (.+) for mana""")
    private val GTC_BECOMES_TAPPED = Regex("""(.+) becomes tapped""")
    private val BECOMES_CREWED = Regex("""(.+) becomes crewed""")
    private val GTC_IS_TAPPED_FOR_MANA = Regex("""(.+) is tapped for mana""")
    private val DMR_IS_TAPPED_FOR_MANA_OF_CHOSEN = Regex("""(.+) is tapped for mana of the chosen colou?r""")
    private val ENCHANTED_SUBTYPE = Regex("""enchanted [A-Z][a-z]+""")
    private val GTC_DEALS_COMBAT_DAMAGE = Regex("""(.+) deals (combat )?damage""")
    private val DMR_DEALS_DAMAGE_TO_A = Regex("""(.+) deals (combat )?damage to an? (creature|player|opponent|planeswalker|permanent)(?: or (player|opponent))?""")
    private val GTC_DEALS_COMBAT_DAMAGE_TO_YOU = Regex("""(.+) deals combat damage to you""")
    private val GTC_PUT_INTO_OPPONENTS_GRAVEYARD = Regex("""(.+) is put into an opponent's graveyard from anywhere""")
    private val GTC_SPELL_DEALS_DAMAGE = Regex("""an? (.+ spell you control) deals damage""")

    /** "this land", "this land or another land you control", "equipped creature", "a nontoken creature". */
    /** ecl: [subject] for the set's phrases ([EclPhrases]). */
    fun subjectOf(text: String, self: Set<String>): ObjectFilter? = subject(text, self)

    /** "this creature or equipped creature", "this creature or enchanted creature": this object, or the one it is attached to. */
    fun selfOrAttached(text: String, self: Set<String>): ObjectFilter? = SELF_OR_ATTACHED.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let {
        ObjectFilter.Or(listOf(ObjectFilter.Is(Objects.Self), ObjectFilter.Is(Objects.AttachedTo(of = Objects.Self))))
    }

    private fun subject(text: String, self: Set<String>): ObjectFilter? {
        if (text in self || text.replaceFirstChar { it.lowercase() } in self) return ObjectFilter.Is(Objects.Self)
        // chunk 20
        // aer chunk 01: also "enchanted artifact" (an Aura with "Enchant artifact")
        if (text == "equipped creature" || text == "enchanted creature" || text == "enchanted artifact") return ObjectFilter.Is(Objects.AttachedTo(of = Objects.Self))
        // CR 701.54e
        if (text == "your Ring-bearer" || text == "Your Ring-bearer") return MechanicWordings.yourRingBearer
        // eld chunk 06b: "Whenever your commander enters or attacks" (CR 903.3)
        if (text == "your commander" || text == "Your commander") return ObjectFilter.CommanderOf(PlayerFilter.You)
        // gtc chunk 08
        // rvr chunk 01: "enchanted Forest" (an Aura with "Enchant Forest")
        if (text == "enchanted land" || ENCHANTED_SUBTYPE.matches(text)) return ObjectFilter.Is(Objects.AttachedTo(of = Objects.Self))
        // neo chunk 04: "this creature or equipped creature" (a reconfigure Equipment: itself, or the creature it is attached to)
        selfOrAttached(text, self)?.let { return it }
        SELF_OR_ANOTHER.matchEntire(text)?.let { m ->
            if (m.groupValues[1] !in self) return null
            val other = Filters.noun(m.groupValues[2]) ?: return null
            return ObjectFilter.Or(listOf(ObjectFilter.Is(Objects.Self),
                Filters.all(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)), other)))
        }
        // neo fixes: "this creature or a Dragon you control" (itself, or any such permanent, itself included)
        SELF_OR_A.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let { m ->
            return ObjectFilter.Or(listOf(ObjectFilter.Is(Objects.Self), Filters.noun(m.groupValues[2]) ?: return null))
        }
        // one chunk 10: "an equipped creature you control other than Rhuk" (any but this object)
        OTHER_THAN.matchEntire(text)?.takeIf { it.groupValues[2] in self }?.let { m ->
            return Filters.all(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)), subject(m.groupValues[1], self) ?: return null)
        }
        // chunk 40: "another nontoken creature you control"
        if (text.startsWith("another ")) return Filters.noun(text)
        // chunk 25: "a creature", "a land you control", "one or more creature cards"
        ARTICLE_NOUN.matchEntire(text)?.let { m ->
            Filters.noun(m.groupValues[1])?.let { return it }
            // thb chunk 09b: "an enchanted creature" (indefinite: any creature with an Aura attached, not the one this object enchants, CR 303.4)
            Thb.ATTACHED_ADJECTIVE.matchEntire(m.groupValues[1])?.let { a ->
                return Filters.all(Filters.noun(a.groupValues[2]) ?: return null,
                    ObjectFilter.Attached(attachments = ObjectFilter.Sub(Subtype(if (a.groupValues[1] == "equipped") "Equipment" else "Aura"))))
            }
            return null
        }
        // chunk 30: "another creature or artifact you control"
        ANOTHER.matchEntire(text)?.let { m ->
            return Filters.all(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)), Filters.noun(m.groupValues[1]) ?: return null)
        }
        return null
    }

    private val ENTERS = Regex("""(.+) enters?""")
    private val ENTERS_TAPPED_OR_UNTAPPED = Regex("""(.+) enters? (tapped|untapped)""")
    // gtc chunk 01
    private val AND_AT_LEAST_OTHERS_ATTACK = Regex("""(.+?) and at least (\w+) other creatures attack""")
    // blb chunk 11
    private val LEAVES_WITHOUT_DYING = Regex("""(.+) leaves? the battlefield without dying""")
    private val DEALS_DAMAGE_TO_AN_OPPONENT = Regex("""(.+) deals damage to an opponent""")
    // dsk chunk 01
    private val YOU_FULLY_UNLOCK = Regex("""you fully unlock an? (\w+)""")
    // dsk chunk 11
    private val DIE_PLURAL = Regex("""(one or more .+) die""")
    private val RETURNED_TO_HAND = Regex("""(one or more .+) are returned to hand""")
    private val BECOMES_BLOCKED_BY_ONE_OR_MORE = Regex("""(.+) becomes blocked by one or more (.+)""")
    private val BECOMES_BLOCKED = Regex("""(.+) becomes blocked""")
    private val BECOMES_BLOCKED_BY = Regex("""(.+) becomes blocked by an? (.+)""")
    // dsk chunk 12
    // m19 chunk 02: also "you become the target of …"
    private val BECOMES_TARGET_OF_OPPONENTS = Regex("""(.+?) becomes? the target of a spell or ability an opponent controls""")
    // isd chunk 05: also "a creature card is put into an opponent's graveyard from their library" (each card, its owner's graveyard and library)
    // mid chunk 08: also "a creature card is put into a graveyard from a library" (anyone's)
    private val PUT_INTO_YOUR_GRAVEYARD_FROM_LIBRARY = Regex("""(.+) (?:is|are) put into (your|an opponent's|a) graveyard from (?:your|their|a) library""")
    // dsk chunk 10
    private val IS_DEALT_DAMAGE = Regex("""(.+) is dealt (excess |combat |noncombat )?damage""") // khm chunk 11: Aegar, "is dealt excess damage" (CR 120.4a)
    private val A_SOURCE_DEALS_DAMAGE_TO = Regex("""a source deals damage to (.+)""")
    // dsk chunk 08
    private val YOU_CAST_SPELL_THAT = Regex("""you cast (an?|another) ((?:.+ )?spell that(?: |'s ).+)""") // mom chunk 01: also "a spell that's exactly two colors"; woe chunk 10: "spell that's white, blue, black, or red"
    // blb gaps 2
    private val YOU_CAST_SPELL_WITH = Regex("""you cast an? (.+) spell (with .+)""")
    // dsk chunk 07
    private val A_SOURCE_DEALS_DAMAGE_TO_OBJECT = Regex("""a source deals damage to (.+)""")
    private val SOURCE_DEALS_DAMAGE_TO = Regex("""(.+?) deals (noncombat |combat )?damage to (an opponent|a player|you|you or a permanent you control|an? [a-z ]+)""")
    // dsk chunk 06
    private val IS_TURNED_FACE_UP = Regex("""(.+) is turned face up""")
    private val YOU_TURN_FACE_UP = Regex("""you turn an? (.+) face up""")
    private val YOU_SACRIFICE_SELF = Regex("""you sacrifice (.+)""")
    private val YOU_SACRIFICE_SELF_WHILE_CASTING = Regex("""you sacrifice (.+?) while casting an? (.+)""") // emn chunk 03
    // dsk chunk 02
    private val ATTACKS_ALONE = Regex("""(.+) attacks alone""")
    // blb chunk 04: "your second main phase"
    // mh3 chunk 09: "the beginning of each of your postcombat main phases" (every one of them, additional ones included, CR 505.1a)
    private val BEGINNING_OF_YOUR = Regex("""the beginning of (?:each of )?your (upkeep|draw step|end step|first main phase|second main phase|precombat main phase|postcombat main phases?)""")
    private val STEPS = mapOf<String, arcanum.api.TurnStep>("upkeep" to arcanum.api.TurnStep.Upkeep, "draw step" to arcanum.api.TurnStep.Draw, "end step" to arcanum.api.TurnStep.End,
        // dsk chunk 02: the first main phase is the precombat main phase (CR 505.1a)
        "first main phase" to arcanum.api.TurnStep.PrecombatMain, "second main phase" to arcanum.api.TurnStep.PostcombatMain,
        "precombat main phase" to arcanum.api.TurnStep.PrecombatMain, "postcombat main phase" to arcanum.api.TurnStep.PostcombatMain,
        "postcombat main phases" to arcanum.api.TurnStep.PostcombatMain)
    // mom chunk 10: "one or more artifacts and/or creatures you control are put into a graveyard from the battlefield" (a batch); bro chunk 07:
    // also "into exile"
    private val PUT_INTO_GRAVEYARD_FROM_BATTLEFIELD = Regex("""(.+) (?:is|are) put into (a graveyard|exile) from the battlefield""")
    private val ATTACHED_PUT_INTO_GRAVEYARD = Regex("""((?:enchanted|equipped) \w+) is put into a graveyard""") // aer chunk 01
    private val SELF_OR_ANOTHER = Regex("""(.+) or another (.+)""")
    private val SELF_OR_A = Regex("""(.+?) or an? (.+)""")
    private val SELF_OR_ATTACHED = Regex("""(.+) or (?:equipped|enchanted) creature""")
    private val DIES = Regex("""(.+) dies""")
    private val SELF_DIE = Regex("""(.+) die""")
    private val CASTS_OR_ACTIVATES_ABILITY_OF = Regex("""(an opponent|a player) casts (an? .+?) or activates an ability of (an? .+)""")
    // chunk 12
    private val YOU_CAST_OF_CHOSEN = Regex("""you cast an? ((?:\w+ )?spell of the chosen \w+)""") // xln chunk 04: "a creature spell of the chosen type"
    private val YOU_CAST = Regex("""you cast an? (?:(.+) )?spell""")
    private val YOU_CAST_ANOTHER = Regex("""you cast another (.+) spell""")
    // chunk 25
    private val PUT_INTO_OWNERS_GRAVEYARD = Regex("""(.+) is put into (your|an opponent's) graveyard from the battlefield""")
    private val ARTICLE_NOUN = Regex("""(?:an?|one or more) (.+)""")
    // chunk 26
    private val LEAVE_YOUR_GRAVEYARD = Regex("""(.+) leaves? your graveyard""")
    private val DEALS_COMBAT_DAMAGE_TO_A_PLAYER = Regex("""(.+) deals combat damage to (a player|enchanted player)""")
    // chunk 14
    private val PLAYER_CASTS = Regex("""(a|enchanted) player casts an? (?:(.+) )?spell""")
    private val ACTIVATES_KEYWORD_ABILITY = Regex("""(you|an opponent) activates? an? ([a-z]+)(?: or ([a-z]+))? ability""")
    private val PLAYER_TAPS_FOR_MANA = Regex("""a player taps (.+) for mana""")
    // chunk 20
    private val BECOMES_UNATTACHED = Regex("""(.+) becomes unattached from an? (.+)""")
    private val BECOMES_ATTACHED = Regex("""(.+) becomes attached to (an? )?(.+)""")
    // chunk 21
    private val ENTERS_OR_LEAVES = Regex("""(.+) enters or (leaves the battlefield|is put into a graveyard from the battlefield)""")
    private val ATTACKS_OR_BLOCKS = Regex("""(.+) attacks or blocks""")
    private val BLOCKS_OR_BECOMES_BLOCKED = Regex("""(.+) blocks or becomes blocked""")
    private val BLOCKS_OR_BECOMES_BLOCKED_BY_ONE_OR_MORE = Regex("""(.+) blocks or becomes blocked by one or more (.+)""")
    private val BLOCKS_ONE_OR_MORE = Regex("""(.+) blocks one or more (.+)""")
    private val WORD_CARD = Regex("""\bcards?\b""")
    private val YOU_DISCARD = Regex("""(you discard|an opponent discards) an? (.+)""")
    // chunk 30
    private val ANOTHER = Regex("""another (.+)""")
    // chunk 31
    private val ENTERS_OR_DIES = Regex("""(.+) enters or dies""")
    private val ONE_OR_MORE_ENTER = Regex("""one or more (.+) enter""")
    // chunk 32
    private val ENTERS_FROM_YOUR_HAND = Regex("""(.+) enters from your hand""")
    // chunk 33
    private val LEAVES_THE_BATTLEFIELD = Regex("""(.+) leaves the battlefield""")
    // chunk 42
    private val YOU_SACRIFICE = Regex("""you sacrifice an? (.+)""")
    // chunk 35
    // rvr chunk 05
    // eld chunk 03
    private val PUT_INTO_GRAVEYARD_FROM_ANYWHERE_BUT_BATTLEFIELD = Regex("""an? (.+?) card is put into a graveyard from anywhere other than the battlefield""")
    private val DIES_OR_OTHER_EVENT = Regex("""(.+?) dies or (.+)""")
    private val DIES_OR_EXILED_FROM_BATTLEFIELD = Regex("""(.+) dies or is put into exile from the battlefield""")
    private val DIES_OR_PUT_INTO_GRAVEYARD = Regex("""(.+) dies or (.+) is put into a graveyard from the battlefield""")
    // chunk 36
    private val ENTERS_OR_ATTACKS = Regex("""(.+) enters or attacks""")
    private val ATTACKS_OR_DIES = Regex("""(.+) attacks or dies""")
    private val OTHER_THAN = Regex("""(.+) other than (.+)""")
    private val ATTACKS = Regex("""(.+) attacks""")
    private val ATTACKS_A_PERMANENT = Regex("""(.+) attacks an? (battle|planeswalker)""")
    // chunk 46
    // chunk 47
    private val PLAYER_SACRIFICES = Regex("""(a player|an opponent) sacrifices an? (.+)""")
    // chunk 50
    // m21 chunk 04b: also "an opponent casts a spell from anywhere other than their hand"
    private val YOU_CAST_NOT_FROM_HAND = Regex("""(you|an opponent) casts? an? (?:(.+) )?spell from anywhere other than (?:your|their) hand""")
    private val BEGINNING_OF_EACH = Regex("""the beginning of each (upkeep|end step)""")
    private val PUT_INTO_YOUR_GRAVEYARD_FROM_ANYWHERE = Regex("""(.+) (?:is|are) put into (your graveyard|graveyards) from anywhere""")
    // chunk 52
    private val STX_PUT_INTO_EXILE = Regex("""(.+) is put into exile""")
    private val EXILED_FROM_THE_BATTLEFIELD = Regex("""(.+) is exiled from the battlefield""")
    // chunk 56
    private val TRANSFORMS_INTO = Regex("""(.+) transforms into (.+)""")
    private val TRANSFORMS = Regex("""(.+) transforms""")
    // blb chunk 01
    // mom chunk 13: Mirror-Shield Hoplite "a creature you control becomes the target of a backup ability"
    private val BECOMES_TARGET_OF_KEYWORD_ABILITY = Regex("""(.+) becomes the target of an? ([a-z]+) ability""")
    // vow chunk 03: also "an Aura spell" (a spell of that kind); soi chunk 07: "an instant or sorcery spell"
    private val BECOMES_TARGET = Regex("""(.+) becomes the target of an? (spell or ability|(?:(\S+|\S+ or \S+) )?spell)(?: (you control|an opponent controls))?""")
    // blb chunk 05
    private val BEGINNING_OF_EACH_OPPONENTS = Regex("""the beginning of each opponent's (upkeep|end step)""")
    private val BEGINNING_OF_ENCHANTED_PLAYERS = Regex("""the beginning of (?:each of )?enchanted player's (upkeep|draw step|end step|postcombat main phases)""")
    private val BEGINNING_OF_EACH_PLAYERS = Regex("""the beginning of each player's (upkeep|draw step|end step)""")
    private val BECOMES_LEVEL = Regex("""(.+) becomes level (\d+)""")
    private val ONE_OR_MORE_DIE = Regex("""one or more (.+) die""")
    // blb chunk 04
    private val YOU_EXPEND = Regex("""you expend (\d+)""")
    private val ENTERS_AND_WHENEVER = Regex("""(.+) enters and whenever (.+)""")
    // blb chunk 03
    private val ENTERS_AND_WHEN_YOU_SACRIFICE_IT = Regex("""(.+) enters and when you sacrifice it""")
    // mh3 chunk 03
    private val YOU_CAST_OR_CYCLE = Regex("""you cast or cycle (.+)""")
    // mh1 chunk 01
    private val YOU_CYCLE_THIS_OR_ANOTHER_WHILE_ON_BATTLEFIELD = Regex("""you cycle this card or cycle another card while (.+) is on the battlefield""")
}

/** Conditions ("if you control seven or more lands with different names"). */
internal object Conditions {
    /** mkm: "N or more sources you controlled dealt damage this turn", "N or more creatures attacked this turn", "N or more creature cards were put
     * into graveyards from anywhere this turn". */
    private fun mkmCondition(text: String): Condition? {
        Mkm.N_SOURCES_DEALT_DAMAGE_THIS_TURN.matchEntire(text)?.let { m ->
            return Condition.HappenedThisTurn(EventPattern.Damage(ObjectFilter.ControlledBy(PlayerFilter.You), arcanum.api.RecipientFilter()),
                atLeast = Numbers.count(m.groupValues[1]) ?: return null, measure = Measure.Sources)
        }
        Mkm.N_ATTACKED_THIS_TURN.matchEntire(text)?.let { m ->
            return Condition.HappenedThisTurn(EventPattern.Attack(Filters.noun(m.groupValues[2]) ?: return null),
                atLeast = Numbers.count(m.groupValues[1]) ?: return null, measure = Measure.Objects)
        }
        Mkm.N_PUT_INTO_GRAVEYARDS_THIS_TURN.matchEntire(text)?.let { m ->
            // "creature cards": a token put into a graveyard isn't a card (CR 108.2, 111.7)
            val noun = Filters.noun(m.groupValues[2]) ?: return null
            val cards = if (m.groupValues[2].endsWith("cards") || m.groupValues[2].endsWith("card")) Filters.all(noun, ObjectFilter.Category(
                arcanum.api.ObjectCategory.Card)) else noun
            // "your graveyard": a card goes to its owner's graveyard (CR 404.2)
            val moved = if (m.groupValues[3] == "your graveyard") Filters.all(cards, ObjectFilter.OwnedBy(PlayerFilter.You)) else cards
            val atLeast = if (m.groupValues[1].isEmpty()) 1 else Numbers.count(m.groupValues[1]) ?: return null
            return Condition.HappenedThisTurn(EventPattern.ZoneChange(moved, to = Zone.Graveyard), atLeast = atLeast, measure = Measure.Objects)
        }
        return null
    }

    fun condition(text: String, self: Set<String> = emptySet()): Condition? {
        MechanicWordings.condition(text, self)?.let { return it }
        // trk chunk 03: "[you] haven't begun an extra turn this game" (CR 500.7)
        if (text == "haven't begun an extra turn this game" || text == "you haven't begun an extra turn this game")
            return Condition.Not(Condition.BegunExtraTurnThisGame(PlayerFilter.You))
        // trk chunk 08: "this spell is the first spell you've cast this game": judged as it is cast, counting itself (CR 601.2i)
        if (text == "this spell is the first spell you've cast this game")
            return Condition.AsCast(Condition.Compare(Value.SpellsCastThisGame(Players.You), arcanum.api.Comparison.Equal, Value.Fixed(1)))
        // m13 chunk 02a: Vampire Nocturnus: "the top card of your library is black", "… is a creature card": whichever card is on top now (CR 611.3a), and
        // no card at all is neither
        M13.TOP_CARD_OF_YOUR_LIBRARY_IS.matchEntire(text)?.let { m ->
            return Condition.ObjectMatches(Objects.LibraryCards(Players.You, Value.Fixed(1), fromTop = true), Filters.searchedCard(m.groupValues[1]) ?: return@let)
        }
        // akh chunk 06: Approach of the Second Sun: "this spell was cast from your hand and you've cast another spell named Approach of the Second Sun
        // this game" (another: besides this one, counted as its casting finished, CR 601.2i; one countered or cast from anywhere counts too)
        Akh.CAST_FROM_HAND_AND_ANOTHER_NAMED.matchEntire(text)?.let { m ->
            return Condition.And(listOf(Condition.CastFrom(Zone.Hand, Objects.Self),
                Condition.Compare(Value.SpellsCastThisGame(Players.You, named = m.groupValues[1]), Comparison.AtLeast, Value.Fixed(2))))
        }
        LtrPhrases.condition(text)?.let { return it } // ltr
        VcubePhrases.condition(text)?.let { return it } // vcube
        Mh2Phrases.condition(text, self)?.let { return it } // mh2
        DftPhrases.condition(text)?.let { return it } // dft
        ZnrPhrases.condition(text)?.let { return it } // znr
        // m21 chunk 04b: "you control two or more nonland, nontoken permanents with the same name as one another": one of them shares a name with
        // another (CR 201.2, 201.2a: an object doesn't share a name with itself)
        // aer chunk 01: Mechanized Production, "you control eight or more artifacts with the same name as one another": more than two, the most of
        // them that share one name (CR 201.2a)
        M21.CONTROL_WITH_SAME_NAME.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            val yours = Filters.all(Filters.noun(m.groupValues[2]) ?: return null, ObjectFilter.ControlledBy(PlayerFilter.You))
            return if (n == 2) Condition.Exists(Filters.all(yours, ObjectFilter.SameNameAs(arcanum.api.Objects.Each(yours), other = true)), atLeast = 1)
                else Condition.Compare(Value.MostSharing(Objects.Each(yours), SharedQuality.Name), Comparison.AtLeast, Value.Fixed(n))
        }
        TdmPhrases.condition(text)?.let { return it } // tdm
        EoePhrases.condition(text, self)?.let { return it } // eoe
        FinPhrases.condition(text, self)?.let { return it } // fin
        SpmPhrases.condition(text, self)?.let { return it } // spm
        TlaPhrases.condition(text, self)?.let { return it } // tla
        EclPhrases.condition(text, self)?.let { return it } // ecl
        SosPhrases.condition(text, self)?.let { return it } // sos
        TmtPhrases.condition(text, self)?.let { return it } // tmt
        MshPhrases.condition(text, self)?.let { return it } // msh
        LciPhrases.condition(text)?.let { return it } // lci
        HobPhrases.condition(text)?.let { return it } // hob
        FraPhrases.condition(text, self)?.let { return it } // fra
        InrPhrases.condition(text, self)?.let { return it } // inr
        AfrPhrases.condition(text)?.let { return it } // afr
        StxPhrases.condition(text)?.let { return it } // stx
        DomPhrases.condition(text, self)?.let { return it } // dom
        HouPhrases.condition(text)?.let { return it } // hou
        OgwKeyword.condition(text)?.let { return it } // ogw
        // vow chunk 06: "an Equipment named Groom's Finery is attached to a creature you control" (any such permanent, CR 201.2, 301.5)
        Vow.NAMED_IS_ATTACHED_TO.matchEntire(text)?.let { m ->
            val to = Filters.noun(m.groupValues[3]) ?: return@let
            return Condition.Exists(Filters.all(Filters.noun(m.groupValues[1]) ?: return@let, ObjectFilter.Named(m.groupValues[2]),
                ObjectFilter.Attached(to = Objects.Each(to))), atLeast = 1)
        }
        // mh3 chunk 10: "you've paid or lost four or more {E} this turn" (energy counters removed from you, CR 107.14)
        Mh3.PAID_OR_LOST_ENERGY_THIS_TURN.matchEntire(text)?.let { m ->
            return Condition.HappenedThisTurn(EventPattern.PlayerCountersRemoved(PlayerFilter.You, arcanum.api.CounterKind.Energy),
                atLeast = Numbers.count(m.groupValues[1]) ?: return null, measure = arcanum.api.Measure.Amount)
        }
        MomPhrases.condition(text, self)?.let { return it } // mom
        OtjPhrases.condition(text)?.let { return it } // otj
        WoePhrases.condition(text, self)?.let { return it } // woe
        mkmCondition(text)?.let { return it } // mkm
        // fra chunk 06: "this creature isn't prepared" (CR 723.3a); mkm chunk 05: any mark, "this creature is suspected", "it's not suspected"
        // (about this object, CR 701.60a)
        MARKED.matchEntire(text)?.takeIf { it.groupValues[1] == "it" || it.groupValues[1] in self || it.groupValues[1].replaceFirstChar { c -> c.lowercase() } in self }?.let { m ->
            val marked = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasStatus(arcanum.api.Status.Marked(ActionWordings.mark(m.groupValues[3]) ?: return@let)))
            return if (m.groupValues[2].isEmpty()) marked else Condition.Not(marked)
        }
        RvrPhrases.condition(text, self)?.let { return it } // rvr
        OnePhrases.condition(text, self)?.let { return it } // one
        NeoPhrases.condition(text, self)?.let { return it } // neo
        // trk chunk 09: "you control five or more differently named lands" (CR 201.2)
        Trk.CONTROL_N_DIFFERENTLY_NAMED.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            val among = Filters.noun(m.groupValues[2].removeSuffix("s") + " you control") ?: return null
            return Condition.Compare(Value.CountDiffering(Objects.Each(among), arcanum.api.SharedQuality.Name), arcanum.api.Comparison.AtLeast, Value.Fixed(n))
        }
        IsdPhrases.condition(text, self)?.let { return it } // isd
        BroPhrases.condition(text, self)?.let { return it } // bro
        // dmr chunk 01: "this permanent is an enchantment" (CR 205.2, 603.4): the permanent has the type right now
        Dmr.SELF_IS_A.matchEntire(text)?.takeIf { it.groupValues[1] in self || it.groupValues[1].replaceFirstChar { c -> c.lowercase() } in self }?.let { m ->
            return Condition.ObjectMatches(Objects.Self, Filters.noun(m.groupValues[2]) ?: return@let)
        }
        Dmu.condition(text)?.let { return it } // dmu
        // khm chunk 05: "you control three or more creatures that share a creature type"
        Khm.CONTROL_N_SHARE_CREATURE_TYPE.matchEntire(text)?.let { m ->
            val creatures = Filters.all(Filters.noun(m.groupValues[2].removeSuffix("s")) ?: return@let, ObjectFilter.ControlledBy(PlayerFilter.You))
            return Condition.Compare(Value.MostSharing(Objects.Each(creatures), SharedQuality.CreatureType), Comparison.AtLeast,
                Value.Fixed(Numbers.count(m.groupValues[1]) ?: return@let))
        }
        // khm chunk 05: "it targets one or more other permanents you control": the spell of a cast trigger targets one of them
        Khm.IT_TARGETS_ONE_OR_MORE_OTHER.matchEntire(text)?.let { m ->
            val others = Filters.all(Filters.noun(m.groupValues[1].removeSuffix("s").replace("permanents", "permanent")) ?: return@let,
                ObjectFilter.Not(ObjectFilter.Is(Objects.Self)), ObjectFilter.TargetedBy(Objects.EventObject(arcanum.api.EventRole.Object)))
            return Condition.Exists(others, 1)
        }
        // dgm: "this creature isn't a token" (CR 111.1)
        GTC_ISNT_A_TOKEN.matchEntire(text)?.takeIf { it.groupValues[1] in self || it.groupValues[1].replaceFirstChar { c -> c.lowercase() } in self }?.let {
            return Condition.Not(Condition.ObjectMatches(Objects.Self, ObjectFilter.Category(arcanum.api.ObjectCategory.Token)))
        }
        // blb chunk 12: "an opponent controls more lands than you", "an opponent has more life than you", "… more cards in hand
        // than you": some opponent compared with you (CR 102.3); m12 chunk 03a: the same said of you, "you control fewer creatures than an opponent",
        // "you have less life than an opponent"
        OPPONENT_CONTROLS_MORE.matchEntire(text)?.let { m ->
            val noun = Filters.noun(m.groupValues[1].ifEmpty { m.groupValues[2] }) ?: return null
            fun count(of: PlayerFilter) = Value.Count(Objects.Each(Filters.all(noun, ObjectFilter.ControlledBy(of))))
            return Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Compare(
                count(PlayerFilter.Is(Players.Tested)), Comparison.Greater, count(PlayerFilter.You))))), atLeast = 1)
        }
        if (text == "an opponent has more life than you" || text == "you have less life than an opponent")
            return Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Life(Comparison.Greater, Value.LifeOf(Players.You)))), atLeast = 1)
        // dmr chunk 01: "a player has more life than each other player" (CR 102.1): exactly one player has the greatest life total
        if (text == "a player has more life than each other player") return Condition.Compare(
            Value.CountPlayers(Dmr.playersWithMostLife), Comparison.Equal, Value.Fixed(1))
        // stx chunk 06: "an opponent has at least four more cards in hand than you" (that opponent's hand size at least yours plus four)
        Stx.OPPONENT_HAS_AT_LEAST_MORE_CARDS_IN_HAND.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            return Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Compare(
                Value.HandSize(Players.Tested), Comparison.AtLeast, Value.Sum(listOf(Value.HandSize(Players.You), Value.Fixed(n))))))), atLeast = 1)
        }
        if (text == "an opponent has more cards in hand than you")
            return Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Compare(
                Value.HandSize(Players.Tested), Comparison.Greater, Value.HandSize(Players.You))))), atLeast = 1)
        // blb chunk 12: "creatures you control have total power 10 or greater"
        TOTAL_POWER.matchEntire(text)?.let { m ->
            return Condition.Compare(Value.Of(arcanum.api.NumericProperty.Power, Filters.objects(m.groupValues[1]) ?: return null, Combine.Total),
                Comparison.AtLeast, Value.Fixed(m.groupValues[2].toInt()))
        }
        // blb chunk 12: "Kitsa's power is 3 or greater"
        // m14 chunk 01: also "enchanted creature's power is 4 or greater"
        SELF_POWER_AT_LEAST.matchEntire(text)?.let { m -> tappedSubject(m.groupValues[1], self)?.let { it to m } }?.let { (of, m) ->
            return Condition.ObjectMatches(of, ObjectFilter.Power(Comparison.AtLeast, Value.Fixed(m.groupValues[2].toInt())))
        }
        // blb chunk 11: "another creature entered the battlefield under your control this turn" (looks back over the turn)
        if (text == "another creature entered the battlefield under your control this turn")
            return Condition.HappenedThisTurn(EventPattern.ZoneChange(ObjectFilter.And(listOf(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)),
                ObjectFilter.Type(arcanum.api.CardType.Creature), ObjectFilter.ControlledBy(PlayerFilter.You))), to = Zone.Battlefield), atLeast = 1, measure = Measure.Events)
        // blb chunk 09: "there are four or more card types among cards exiled with this creature" (CR 607.2a)
        CARD_TYPES_EXILED_WITH.matchEntire(text)?.takeIf { it.groupValues[2] in self }?.let { m ->
            return Condition.Compare(Value.CountDistinct(Objects.Remembered(EXILED_WITH), SharedQuality.CardType), Comparison.AtLeast,
                Value.Fixed(Numbers.count(m.groupValues[1]) ?: return null))
        }
        // blb chunk 09: "it's not your turn"
        if (text == "it's not your turn") return Condition.Not(Condition.YourTurn)
        // vow chunk 07: "it's night", "it's day" (the game's designation, CR 732.1; neither: both false)
        if (text == "it's night") return Condition.IsNight
        if (text == "it's day") return Condition.IsDay
        // mid chunk 07: "it's neither day nor night" (the game has neither designation yet, CR 732.1)
        if (text == "it's neither day nor night") return Condition.And(listOf(Condition.Not(Condition.IsDay), Condition.Not(Condition.IsNight)))
        // mid chunk 09: "your life total is greater than or equal to the last noted life total for this enchantment" (the number this object noted
        // last, CR 607.1)
        Mid.LIFE_TOTAL_COMPARED_TO_NOTED.matchEntire(text)?.takeIf { it.groupValues[2] in self || it.groupValues[2].startsWith("this ") }?.let { m ->
            val comparison = when (m.groupValues[1]) {
                "greater than or equal to" -> arcanum.api.Comparison.AtLeast
                "less than or equal to" -> arcanum.api.Comparison.AtMost
                "greater than" -> arcanum.api.Comparison.Greater
                else -> arcanum.api.Comparison.Less
            }
            return Condition.Compare(Value.LifeOf(Players.You), comparison, Value.Remembered(NOTED_LIFE_TOTAL))
        }
        // dsk chunk 14: "a player has 13 or less life"
        A_PLAYER_HAS_LIFE_OR_LESS.matchEntire(text)?.let { m ->
            return Condition.PlayerExists(PlayerFilter.Life(arcanum.api.Comparison.AtMost, Value.Fixed(m.groupValues[1].toInt())), atLeast = 1)
        }
        // dsk chunk 13: "Kaiden has one or more loyalty counters on him" (this object)
        // fdn chunk 06: "this creature has three or more +1/+1 counters on it"
        // dmr chunk 07: "Dark Depths has no ice counters on it" (this object)
        HAS_NO_COUNTERS_ON.matchEntire(text)?.takeIf { it.groupValues[1] in self || it.groupValues[1].replaceFirstChar { c -> c.lowercase() } in self }?.let { m ->
            return Condition.Not(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(Counters.kind(m.groupValues[2]) ?: return null, atLeast = 1)))
        }
        // grn chunk 04: "this creature has fewer than three +1/+1 counters on it" (this object)
        HAS_FEWER_THAN_COUNTERS_ON.matchEntire(text)?.takeIf { it.groupValues[1] in self || it.groupValues[1].replaceFirstChar { c -> c.lowercase() } in self }?.let { m ->
            val n = Numbers.count(m.groupValues[2]) ?: return null
            return Condition.Not(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(Counters.kind(m.groupValues[3]) ?: return null, atLeast = n)))
        }
        HAS_N_OR_MORE_COUNTERS_ON.matchEntire(text)?.takeIf { it.groupValues[1] in self || it.groupValues[1].replaceFirstChar { c -> c.lowercase() } in self }?.let { m ->
            // iko chunk 05b: without a number the word before "counters" must be a kind ("has no counters" is not this)
            val kind = if (m.groupValues[3].isEmpty()) null else Counters.kind(m.groupValues[3]) ?: if (m.groupValues[2].isEmpty()) return@let else return null
            // iko chunk 05b: "The Ozolith has counters on it" (one or more, of any kind)
            return Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(kind, atLeast = if (m.groupValues[2].isEmpty()) 1 else Numbers.count(m.groupValues[2]) ?: return null))
        }
        SoiPhrases.condition(text)?.let { return it } // soi
        OriPhrases.condition(text, self)?.let { return it } // ori
        Soi06.condition(text, self)?.let { return it } // soi chunk 06
        ZenPhrases.condition(text)?.let { return it } // zen
        // dsk chunk 13: "a land entered the battlefield under your control this turn"; afr chunk 01: "you had a land enter the battlefield under
        // your control this turn"
        // blb chunk 08: "a Bird, Frog, Otter, or Rat entered the battlefield under your control this turn"; bng chunk 05b: "you had another creature
        // enter the battlefield under your control last turn" (Ephara, God of the Polis): the game's previous turn, whoever's it was
        ENTERED_UNDER_YOUR_CONTROL_THAT_TURN.matchEntire(text)?.let { m ->
            val noun = Filters.noun(m.groupValues[2]) ?: return null
            val entered = EventPattern.ZoneChange(Filters.all(*listOfNotNull(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)).takeIf { m.groupValues[1] == "another" },
                noun, ObjectFilter.ControlledBy(PlayerFilter.You)).toTypedArray()), to = Zone.Battlefield)
            return if (m.groupValues[3] == "last") Condition.HappenedLastTurn(entered, atLeast = 1, measure = arcanum.api.Measure.Events)
            else Condition.HappenedThisTurn(entered, atLeast = 1, measure = arcanum.api.Measure.Events)
        }
        // dsk chunk 13: "you control a prime number of lands"
        YOU_CONTROL_PRIME_NUMBER_OF.matchEntire(text)?.let { m ->
            return Condition.Prime(Value.Count(Filters.objects(m.groupValues[1] + " you control") ?: return null))
        }
        // dsk chunk 11: "there are seven or more time counters on it" (this object), "the discarded card wasn't a land card"
        COUNTERS_ON_IT_AT_LEAST.matchEntire(text)?.takeIf { it.groupValues[3] == "it" || it.groupValues[3] in self }?.let { m -> // fdn chunk 01: "on this artifact"
            return Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(Counters.kind(m.groupValues[2]) ?: return null, atLeast = Numbers.count(m.groupValues[1]) ?: return null))
        }
        // neo chunk 05: "there are no charge counters on this Vehicle" (this object)
        NO_COUNTERS_ON_IT.matchEntire(text)?.takeIf { it.groupValues[2] == "it" || it.groupValues[2] in self }?.let { m ->
            return Condition.Not(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(Counters.kind(m.groupValues[1]) ?: return null, atLeast = 1)))
        }
        THE_DISCARDED_CARD_WAS.matchEntire(text)?.let { m ->
            val matches = Condition.ObjectMatches(Objects.Bound("discarded"), Filters.noun(m.groupValues[2]) ?: return null)
            return if (m.groupValues[1] == "was") matches else Condition.Not(matches)
        }
        // trk chunk 11: "this card is exiled" (in exile, CR 406.1)
        if (text.endsWith(" is exiled") && text.removeSuffix(" is exiled") in self)
            return Condition.ObjectMatches(Objects.Self, ObjectFilter.InZone(Zone.Exile))
        // trk chunk 11: "all cards exiled with this Saga share a card type": its card memory still in exile (CR 607.2a), every one of them having
        // one type in common (true when there are none: no card lacks it)
        ALL_EXILED_WITH_SHARE.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let { m ->
            val cards = Objects.Where(Objects.Remembered(EXILED_WITH), ObjectFilter.InZone(Zone.Exile))
            val quality = if (m.groupValues[2] == "color") SharedQuality.Color else SharedQuality.CardType
            return Condition.Compare(Value.MostSharing(cards, quality), Comparison.Equal, Value.Count(cards))
        }
        // dsk chunk 04: "there are three or more cards exiled with this creature": its card memory still in exile (CR 607.2a)
        EXILED_WITH_AT_LEAST.matchEntire(text)?.takeIf { it.groupValues[2] in self }?.let { m ->
            return Condition.Compare(Value.Count(Objects.Where(Objects.Remembered(EXILED_WITH), ObjectFilter.InZone(Zone.Exile))), Comparison.AtLeast,
                Value.Fixed(Numbers.count(m.groupValues[1]) ?: return null))
        }
        // rix chunk 03: Azor's Gateway, "cards with five or more different mana values are exiled with Azor's Gateway": its card memory still in
        // exile, each mana value once (a land's 0 too, CR 202.3, 607.2a)
        Rix.DIFFERENT_MANA_VALUES_EXILED_WITH.matchEntire(text)?.takeIf { it.groupValues[2] in self }?.let { m ->
            return Condition.Compare(Value.CountDistinct(Objects.Where(Objects.Remembered(EXILED_WITH), ObjectFilter.InZone(Zone.Exile)),
                SharedQuality.Number(arcanum.api.NumericProperty.ManaValue)), Comparison.AtLeast, Value.Fixed(Numbers.count(m.groupValues[1]) ?: return null))
        }
        // dsk chunk 03: "there are two or more unlocked doors among Rooms you control" (CR 709.5c)
        UNLOCKED_DOORS_AT_LEAST.matchEntire(text)?.let { m ->
            return Condition.Compare(Values.value("the number of unlocked doors among " + m.groupValues[2]) ?: return null, Comparison.AtLeast,
                Value.Fixed(Numbers.count(m.groupValues[1]) ?: return null))
        }
        // dsk chunk 01: a Room on the battlefield has only its unlocked doors' names (CR 709.5), so these are the names among
        // the Rooms
        NAMES_AMONG_UNLOCKED_DOORS.matchEntire(text)?.let { m ->
            return Condition.Compare(Value.CountDistinct(Objects.Each(Filters.noun("Room you control")!!), SharedQuality.Name),
                Comparison.AtLeast, Value.Fixed(Numbers.count(m.groupValues[1]) ?: return null))
        }
        CONTROL_A.matchEntire(text)?.let { m -> return Condition.Exists(Filters.noun(m.groupValues[1] + " you control") ?: return null, atLeast = 1) }
        // chunk 30: "you control at least three other snow permanents"
        CONTROL_AT_LEAST.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            val filter = Filters.noun(m.groupValues[3] + " you control") ?: return null
            return Condition.Exists(if (m.groupValues[2].isEmpty()) filter else Filters.all(ObjectFilter.Not(ObjectFilter.Is(Objects.Self)), filter), atLeast = n)
        }
        // chunk 30: "this card is in your graveyard"
        SELF_IN_YOUR_GRAVEYARD.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let {
            return Condition.ObjectMatches(Objects.Self, ObjectFilter.InZone(Zone.Graveyard))
        }
        // chunk 32: "{R}{R} was spent to cast it" (at least that much mana of that colour)
        // mh3 chunk 01: "{C} was spent to cast it", "{C} wasn't spent to cast it" (colorless mana, CR 106.1b)
        MANA_WAS_SPENT.matchEntire(text)?.let { m ->
            val symbols = arcanum.api.ManaCost.parse(m.groupValues[1])?.symbols ?: return null
            // iko chunk 04: "{R}{G} was spent to cast this spell" (Mythos): at least that much of each colour named (CR 601.2h, 106.1)
            val was = if (symbols.all { it == arcanum.api.ManaSymbol.Colorless })
                Condition.Compare(Value.ManaSpent(colorless = true, of = Objects.Self), Comparison.AtLeast, Value.Fixed(symbols.size)) else {
                val colors = symbols.map { (it as? arcanum.api.ManaSymbol.Colored)?.color ?: return null }
                val each = colors.distinct().map { c -> Condition.Compare(Value.ManaSpent(color = c, of = Objects.Self), Comparison.AtLeast, Value.Fixed(colors.count { it == c })) }
                each.singleOrNull() ?: Condition.And(each)
            }
            return if (m.groupValues[2] == "wasn't") Condition.Not(was) else was
        }
        // chunk 32: "you've discarded a card this turn"
        // vow chunk 01: also "you discarded a card this turn"
        if (text == "you've discarded a card this turn" || text == "you discarded a card this turn") return Condition.HappenedThisTurn(EventPattern.Discard(players = PlayerFilter.You, cards = ObjectFilter.Any), atLeast = 1, measure = Measure.Events)
        // dmu chunk 06: "a player discarded a card this turn" (any player)
        if (text == "a player discarded a card this turn") return Condition.HappenedThisTurn(EventPattern.Discard(players = PlayerFilter.Any, cards = ObjectFilter.Any), atLeast = 1, measure = Measure.Events)
        // chunk 33: "it was kicked", "this creature was kicked" (CR 702.33d); dmu chunk 01: "it was kicked twice" (both of two kicker costs, CR 702.33b, d)
        // dom chunk 01: "this creature wasn't kicked" (its spell's kicker not paid, judged on the permanent)
        WAS_KICKED.matchEntire(text)?.takeIf { it.groupValues[1] == "it" || it.groupValues[1] in self }?.let {
            val paid = Condition.Paid(arcanum.api.Keyword.Kicker.Kind, times = if (it.groupValues[3].isEmpty()) 1 else 2, of = Objects.Self)
            return if (it.groupValues[2] == "wasn't") Condition.Not(paid) else paid
        }
        // khm chunk 01: "this spell was foretold": a foretold card before it was cast, whatever cost it was cast for (CR 702.143c)
        WAS_FORETOLD.matchEntire(text)?.takeIf { it.groupValues[1] == "it" || it.groupValues[1] in self }?.let {
            return Condition.ObjectMatches(Objects.Self, ObjectFilter.CastMarked(arcanum.api.ObjectMark.Foretold))
        }
        // mh3 chunk 08: "it escaped", "Phlage escaped": cast with its escape cost (CR 702.138c)
        ESCAPED.matchEntire(text)?.takeIf { it.groupValues[1] == "it" || it.groupValues[1] in self }?.let {
            return Condition.Paid(arcanum.api.Keyword.Escape.Kind, times = 1, of = Objects.Self)
        }
        // avr chunk 03: "unless it's paired with a creature with soulbond" (about this permanent; what the other one has now, CR 702.95b)
        Avr.PAIRED_WITH_SOULBOND.matchEntire(text)?.let { m ->
            return Condition.ObjectMatches(Objects.PairedWith(Objects.Self), Filters.noun(m.groupValues[1]) ?: return null)
        }
        // chunk 32: "it's attacking" (about this permanent)
        // bng chunk 05a: "unless it's attacking or blocking"
        if (text == "it's attacking or blocking") return Condition.ObjectMatches(Objects.Self, ObjectFilter.Or(listOf(
            ObjectFilter.HasStatus(arcanum.api.Status.Attacking), ObjectFilter.HasStatus(arcanum.api.Status.Blocking))))
        if (text == "it's attacking") return Condition.ObjectMatches(Objects.Self, ObjectFilter.HasStatus(arcanum.api.Status.Attacking))
        CARD_TYPES_IN_GRAVEYARD.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            val graveyard = ObjectFilter.And(listOf(ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)))
            // eld chunk 06b: "among permanents you control and/or cards in your graveyard": both together (CR 205.2a)
            val among = if (m.groupValues[3].isEmpty()) graveyard else ObjectFilter.Or(listOf(ObjectFilter.And(listOf(
                ObjectFilter.Category(arcanum.api.ObjectCategory.Permanent), ObjectFilter.ControlledBy(PlayerFilter.You))), graveyard))
            return Condition.Compare(Value.CountDistinct(Objects.Each(among), when (m.groupValues[2]) {
                    "card types" -> SharedQuality.CardType
                    "permanent types" -> SharedQuality.PermanentType
                    else -> SharedQuality.Number(arcanum.api.NumericProperty.ManaValue)
                }),
                Comparison.AtLeast, Value.Fixed(n))
        }
        // trk chunk 11: "a permanent was returned to your hand from the battlefield this turn" (a hand is its owner's, CR 400.3; looked back
        // at as it left, CR 603.10a)
        // m21 chunk 03b: also "… was put into your hand from the battlefield this turn" (the same move)
        if (text == "a permanent was returned to your hand from the battlefield this turn" || text == "a permanent was put into your hand from the battlefield this turn")
            return Condition.HappenedThisTurn(EventPattern.ZoneChange(ObjectFilter.And(listOf(
                ObjectFilter.Category(arcanum.api.ObjectCategory.Permanent), ObjectFilter.OwnedBy(PlayerFilter.You))), from = Zone.Battlefield, to = Zone.Hand),
                atLeast = 1, measure = Measure.Events)
        if (text == "a permanent left the battlefield under your control this turn")
            return Condition.HappenedThisTurn(EventPattern.ZoneChange(ObjectFilter.And(listOf(
                ObjectFilter.Category(arcanum.api.ObjectCategory.Permanent), ObjectFilter.ControlledBy(PlayerFilter.You))), from = Zone.Battlefield), atLeast = 1, measure = Measure.Events)
        // chunk 21
        // rvr chunk 01: also "equipped creature is untapped" (false while it is attached to nothing)
        SELF_IS_UNTAPPED.matchEntire(text)?.let { tappedSubject(it.groupValues[1], self) }?.let {
            return Condition.ObjectMatches(it, ObjectFilter.Not(ObjectFilter.HasStatus(arcanum.api.Status.Tapped)))
        }
        // chunk 20: "the sacrificed creature's toughness was 4 or greater" (its last known information, CR 608.2h)
        SACRIFICED_AT_LEAST.matchEntire(text)?.let { m ->
            val n = Value.Fixed(m.groupValues[3].toInt())
            val filter = if (m.groupValues[2] == "power") ObjectFilter.Power(Comparison.AtLeast, n) else ObjectFilter.Toughness(Comparison.AtLeast, n)
            return Condition.ObjectMatches(Objects.Bound(SACRIFICED), filter)
        }
        // mkm chunk 10: "Tolsimir attacked this combat" (declared as an attacker, even if removed from combat since, CR 506.4)
        // aer chunk 01: "this Vehicle attacked or blocked this combat" (or declared as a blocker, CR 509.1g; as "… this turn" in [LtrPhrases])
        Mkm.ATTACKED_THIS_COMBAT.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let {
            return Condition.ObjectMatches(Objects.Self, if (it.groupValues[2].isEmpty()) ObjectFilter.AttackedThisCombat else ObjectFilter.Or(listOf(
                ObjectFilter.AttackedThisCombat, ObjectFilter.ThisCombat(EventPattern.Block(ObjectFilter.Is(Objects.Self), ObjectFilter.Any), role = arcanum.api.EventRole.Object))))
        }
        SELF_IS_TAPPED.matchEntire(text)?.let { tappedSubject(it.groupValues[1], self) }?.let {
            return Condition.ObjectMatches(it, ObjectFilter.HasStatus(arcanum.api.Status.Tapped))
        }
        CARDS_IN_YOUR_GRAVEYARD.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            if (m.groupValues[2] == "a single graveyard") return Condition.PlayerExists(PlayerFilter.Where(Condition.Exists(ObjectFilter.And(listOf(
                ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested)))), atLeast = n)), atLeast = 1)
            // m13 chunk 03a: Battle of Wits: "you have 200 or more cards in your library" (CR 401.1)
            val zone = if (m.groupValues[2] == "your library") Zone.Library else Zone.Graveyard
            return Condition.Exists(ObjectFilter.And(listOf(ObjectFilter.InZone(zone), ObjectFilter.OwnedBy(PlayerFilter.You))), atLeast = n)
        }
        CONTROL_N_OR_MORE.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            val filter = Filters.noun(m.groupValues[2] + " you control") ?: return null
            return Condition.Exists(filter, atLeast = n)
        }
        CONTROL_N_WITH_DIFFERENT_NAMES.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            val filter = Filters.noun(m.groupValues[2] + " you control") ?: return null
            // chunk 45: "with different powers" (coven)
            // cr 40, CR 201.2b: as many objects, not names
            val differing = if (m.groupValues[3] == "powers") Value.CountDistinct(Objects.Each(filter), SharedQuality.Number(arcanum.api.NumericProperty.Power))
                else Value.CountDiffering(Objects.Each(filter), SharedQuality.Name)
            return Condition.Compare(differing, Comparison.AtLeast, Value.Fixed(n))
        }
        // chunk 56: "you control five or more Blood tokens"
        // vow chunk 09: "you control exactly thirteen permanents" (counted as it is checked)
        CONTROL_EXACTLY_N.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            return Condition.Compare(Value.Count(Objects.Each(Filters.noun(m.groupValues[2] + " you control") ?: return null)), Comparison.Equal, Value.Fixed(n))
        }
        CONTROL_N_OR_MORE_PHRASE.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            return Condition.Exists(Filters.noun(m.groupValues[2] + " you control") ?: return null, atLeast = n)
        }
        // chunk 26: "this card is in your graveyard"
        IS_IN_YOUR_GRAVEYARD.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let {
            return Condition.ObjectMatches(Objects.Self, ObjectFilter.InZone(Zone.Graveyard))
        }
        // mh3 chunk 12: "you have the city's blessing" (CR 702.131c)
        if (text == "you have the city's blessing") return Condition.PlayerMatches(Players.You, PlayerFilter.Has(arcanum.api.Designation.CitysBlessing))
        // chunk 26: "Kaito entered this turn"
        ENTERED_THIS_TURN.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let {
            return Condition.ObjectMatches(Objects.Self, ObjectFilter.ThisTurn(EventPattern.ZoneChange(to = Zone.Battlefield, objects = ObjectFilter.Any)))
        }
        // chunk 26: "there are cards exiled with this enchantment": its card memory (CR 607.2a); false when there are none
        EXILED_WITH_SELF.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let {
            return Condition.ObjectMatches(Objects.Remembered(EXILED_WITH), ObjectFilter.InZone(Zone.Exile))
        }
        // chunk 45: "you attacked this turn" (raid); rix chunk 02: "you didn't attack with a creature this turn" (Curious Obsession, See Red:
        // its opposite, as only creatures attack, CR 508.1a)
        YOU_ATTACKED_THIS_TURN.matchEntire(text)?.let { m ->
            val attacked = Condition.HappenedThisTurn(EventPattern.Attack(ObjectFilter.ControlledBy(PlayerFilter.You)), atLeast = 1, measure = Measure.Events)
            return if (m.groupValues[1] == "attacked") attacked else Condition.Not(attacked)
        }
        // chunk 45: "this card is suspended": in exile, with suspend and a time counter (CR 702.62b)
        IS_SUSPENDED.matchEntire(text)?.takeIf { it.groupValues[1] in self }?.let {
            return Condition.ObjectMatches(Objects.Self, Filters.all(ObjectFilter.InZone(Zone.Exile),
                ObjectFilter.HasKeyword(arcanum.api.Keyword.Suspend.Kind), ObjectFilter.HasCounter(arcanum.api.CounterKind.Time, atLeast = 1)))
        }
        // chunk 45: "two or more creatures died this turn": counts the creatures (CR 700.4)
        DIED_THIS_TURN.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            return Condition.HappenedThisTurn(EventPattern.ZoneChange(Filters.noun(m.groupValues[2]) ?: return null, from = Zone.Battlefield, to = Zone.Graveyard),
                atLeast = n, measure = arcanum.api.Measure.Objects)
        }
        // chunk 45: "an opponent has 10 or less life"
        OPPONENT_LIFE_AT_MOST.matchEntire(text)?.let { m ->
            return Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Life(Comparison.AtMost, Value.Fixed(m.groupValues[1].toInt())))), atLeast = 1)
        }
        // chunk 47: "you control no creatures with decayed"
        // iko chunk 05a: also "your opponents control no permanents with bounty counters on them" (none of them controls one)
        CONTROL_NONE.matchEntire(text)?.let { m ->
            return Condition.Not(Condition.Exists(Filters.noun(m.groupValues[2] + " " + m.groupValues[1] + " control") ?: return null, atLeast = 1))
        }
        // m12 chunk 04a: "no creatures are on the battlefield" (whoever would control them)
        M12.NONE_ON_THE_BATTLEFIELD.matchEntire(text)?.let { m ->
            return Condition.Not(Condition.Exists(Filters.noun(m.groupValues[1]) ?: return null, atLeast = 1))
        }
        // chunk 25: "it wasn't the first land you played this turn": this turn's land plays include it (CR 305.2a)
        if (text == "it wasn't the first land you played this turn")
            return Condition.HappenedThisTurn(EventPattern.PlayLand(players = PlayerFilter.You, lands = ObjectFilter.Any), atLeast = 2, measure = Measure.Events)
        // chunk 41: "this creature is attacking"
        // vow chunk 03: "this creature is attacking alone" (the only creature declared as an attacker, CR 506.5)
        SELF_IS_ATTACKING.matchEntire(text)?.takeIf { it.groupValues[1] in self || it.groupValues[1].replaceFirstChar { c -> c.lowercase() } in self }?.let {
            return Condition.ObjectMatches(Objects.Self, if (it.groupValues[2].isEmpty()) ObjectFilter.HasStatus(arcanum.api.Status.Attacking) else ObjectFilter.AttackingAlone)
        }
        // snc chunk 04: "enchanted creature is attacking alone" (the only creature declared as an attacker, CR 506.5), "equipped creature is attacking"
        Snc.ATTACHED_IS_ATTACKING.matchEntire(text)?.let { m ->
            return Condition.ObjectMatches(Objects.AttachedTo(Objects.Self),
                if (m.groupValues[2].isEmpty()) ObjectFilter.HasStatus(arcanum.api.Status.Attacking) else ObjectFilter.AttackingAlone)
        }
        // dmu chunk 02: "there are five basic land types among lands you control" (domain, CR 305.6); exactly that many, or "or more"
        BASIC_LAND_TYPES_AMONG.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            return Condition.Compare(Value.CountDistinct(Filters.objects(m.groupValues[3], self) ?: return null, arcanum.api.SharedQuality.BasicLandType),
                if (m.groupValues[2].isEmpty()) arcanum.api.Comparison.Equal else arcanum.api.Comparison.AtLeast, Value.Fixed(n))
        }
        // chunk 42: "there are three or more land cards in your graveyard"
        // dmr chunk 06: "you have four or more creature cards in your graveyard" (the same count of your graveyard's cards)
        (THERE_ARE_N_OR_MORE.matchEntire(text) ?: YOU_HAVE_N_OR_MORE_IN_GRAVEYARD.matchEntire(text))?.let { m ->
            return Condition.Exists(Filters.noun(m.groupValues[2]) ?: return null, atLeast = Numbers.count(m.groupValues[1]) ?: return null)
        }
        M14.THERE_ARE_FEWER_THAN.matchEntire(text)?.let { m ->
            return Condition.Not(Condition.Exists(Filters.noun(m.groupValues[2]) ?: return null, atLeast = Numbers.count(m.groupValues[1]) ?: return null))
        }
        // eld chunk 03: "its controller has seven or more cards in their graveyard" ("its": this object; a static of an Aura or Equipment moves it
        // to the object it is attached to; the controller's own graveyard, CR 404.1)
        ITS_CONTROLLER_HAS_N_IN_GRAVEYARD.matchEntire(text)?.let { m ->
            val graveyard = Filters.all(ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested)))
            return Condition.ObjectMatches(Objects.Self, ObjectFilter.ControlledBy(PlayerFilter.Where(Condition.Exists(graveyard,
                atLeast = Numbers.count(m.groupValues[1]) ?: return null))))
        }
        // chunk 36: "a card left your graveyard this turn"
        LEFT_YOUR_GRAVEYARD_THIS_TURN.matchEntire(text)?.let { m ->
            return Condition.HappenedThisTurn(EventPattern.ZoneChange(Filters.all(Filters.noun(m.groupValues[1]) ?: return null,
                ObjectFilter.OwnedBy(PlayerFilter.You)), from = Zone.Graveyard), atLeast = 1, measure = Measure.Events)
        }
        // blb chunk 09: "this spell was cast from a graveyard"
        if (text == "this spell was cast from a graveyard") return Condition.CastFrom(Zone.Graveyard, Objects.Self)
        // vcube chunk 06: "this spell was cast from exile" (foretold or any other way, CR 601.2a)
        if (text == "this spell was cast from exile") return Condition.CastFrom(Zone.Exile, Objects.Self)

        // blb chunk 08: "you don't control a Snail"
        DONT_CONTROL_A.matchEntire(text)?.let { m ->
            return Condition.Not(Condition.Exists(Filters.noun(m.groupValues[1] + " you control") ?: return null, atLeast = 1))
        }
        // blb chunk 07: "you gained or lost life this turn", "you gained and lost life this turn", "you've lost life this turn",
        // "an opponent lost life this turn" (CR 119.9, 119.10)
        LIFE_THIS_TURN.matchEntire(text)?.let { m ->
            val who = if (m.groupValues[1] == "an opponent") PlayerFilter.Opponent else PlayerFilter.You
            fun happened(word: String): Condition {
                val event = if (word == "gained") EventPattern.GainLife(who) else EventPattern.LoseLife(who)
                return if (m.groupValues[5] == "last") Condition.HappenedLastTurn(event, atLeast = 1, measure = Measure.Events)
                else Condition.HappenedThisTurn(event, atLeast = 1, measure = Measure.Events)
            }
            val first = happened(m.groupValues[2])
            val second = m.groupValues[4].takeIf { it.isNotEmpty() }?.let { happened(it) } ?: return first
            return if (m.groupValues[3] == "or") Condition.Or(listOf(first, second)) else Condition.And(listOf(first, second))
        }
        // blb chunk 05: "that player has one or fewer cards in hand" (the event's player)
        THAT_PLAYER_HAS_CARDS.matchEntire(text)?.let { m ->
            // inr chunk 05: "that player has no cards in hand"
            val number = if (m.groupValues[4].isNotEmpty()) 0 else Numbers.count(m.groupValues[2]) ?: return null
            // eld chunk 05a: Reaper of Night: "Whenever this creature attacks, if defending player has two or fewer cards in hand" (the player
            // this creature attacks, CR 508.5)
            val player = if (m.groupValues[1] == "defending") Players.DefendingPlayerOf(Objects.Self) else Players.EventPlayer
            // soi chunk 06: Fevered Visions, "… four or more cards in hand"
            return Condition.Compare(Value.HandSize(player), if (m.groupValues[3] == "more") Comparison.AtLeast else Comparison.AtMost, Value.Fixed(number))
        }
        // eld chunk 05a: Robber of the Rich: "if defending player has more cards in hand than you" (CR 508.5)
        if (text == "defending player has more cards in hand than you")
            return Condition.Compare(Value.HandSize(Players.DefendingPlayerOf(Objects.Self)), Comparison.Greater, Value.HandSize(Players.You))
        // blb chunk 05: "you control a creature with power 4 or greater"
        // mh3 chunk 09: "you control a red permanent other than Ajani" (the card's own name, as "other than this planeswalker")
        CONTROL_A_OTHER_THAN_NAME.matchEntire(text)?.takeIf { it.groupValues[2] in self }?.let { m ->
            Filters.noun(m.groupValues[1] + " other than this permanent you control")?.let { return Condition.Exists(it, atLeast = 1) }
        }
        BLB_CONTROL_A_PHRASE.matchEntire(text)?.let { m -> Filters.noun(m.groupValues[1] + " you control")?.let { return Condition.Exists(it, atLeast = 1) } }
        // blb chunk 03: "A or if B"
        OR_IF.matchEntire(text)?.let { m ->
            val first = condition(m.groupValues[1], self) ?: return null
            val second = condition(m.groupValues[2], self) ?: return null
            return Condition.Or(listOf(first, second))
        }
        // blb chunk 03: "three or more cards left your graveyard this turn": each card counts (CR 400.7)
        N_LEFT_YOUR_GRAVEYARD_THIS_TURN.matchEntire(text)?.let { m ->
            return Condition.HappenedThisTurn(EventPattern.ZoneChange(Filters.all(Filters.noun(m.groupValues[2]) ?: return null,
                ObjectFilter.OwnedBy(PlayerFilter.You)), from = Zone.Graveyard), atLeast = Numbers.count(m.groupValues[1]) ?: return null, measure = Measure.Objects)
        }
        // blb chunk 03: "you've sacrificed a Food this turn"
        SACRIFICED_THIS_TURN.matchEntire(text)?.let { m ->
            return Condition.HappenedThisTurn(EventPattern.Sacrifice(Filters.all(Filters.noun(m.groupValues[1]) ?: return null,
                ObjectFilter.ControlledBy(PlayerFilter.You))), atLeast = 1, measure = Measure.Events)
        }
        // mkm chunk 03: "evidence was collected": the spell's linked optional additional cost was paid (CR 701.59c, 607.2)
        if (text == "evidence was collected") return Condition.Paid(null, times = 1, of = Objects.Self)
        // blb chunk 02: "the gift was promised" (CR 702.174k)
        if (text == "the gift was promised") return Condition.Paid(arcanum.api.Keyword.Gift.Kind, times = 1, of = Objects.Self)
        if (text == "the gift wasn't promised") return Condition.Not(Condition.Paid(arcanum.api.Keyword.Gift.Kind, times = 1, of = Objects.Self))
        // dsk chunk 10: "a creature died this turn" (CR 700.4), "it was cast", "defending player controls no Glimmer creatures"
        A_DIED_THIS_TURN.matchEntire(text)?.let { m ->
            return Condition.HappenedThisTurn(EventPattern.ZoneChange(Filters.noun(m.groupValues[1]) ?: return null, from = Zone.Battlefield, to = Zone.Graveyard),
                atLeast = 1, measure = Measure.Events)
        }
        if (text == "it was cast") return Condition.CastFrom(null, Objects.Self)
        // otj chunk 01: "it wasn't cast or no mana was spent to cast it" (CR 601.2h; a permanent keeps what was spent on its spell, 400.7d)
        if (text == "it wasn't cast") return Condition.Not(Condition.CastFrom(null, Objects.Self))
        if (text == "no mana was spent to cast it") return Condition.Compare(Value.ManaSpent(of = Objects.Self), Comparison.Equal, Value.Fixed(0))
        DEFENDING_PLAYER_CONTROLS_NO.matchEntire(text)?.let { m ->
            return Condition.Not(Condition.Exists(Filters.noun(m.groupValues[1] + " defending player controls") ?: return null, atLeast = 1))
        }
        // dsk chunk 09: "you cast it", "you cast it from your hand" (CR 601.2a), "you have no cards in hand"
        // xln fixes: you are the one who cast it (CR 601.2a), and "your" hand or graveyard is one you own (CR 400.3)
        CAST_IT.matchEntire(text)?.let { m ->
            val zone = when (m.groupValues[1]) { "" -> null; " from your hand" -> Zone.Hand; else -> Zone.Graveyard }
            return Condition.CastFrom(zone, Objects.Self, by = PlayerFilter.You, owner = zone?.let { PlayerFilter.You })
        }
        if (text == "you have no cards in hand")
            return Condition.Not(Condition.Exists(Filters.all(ObjectFilter.InZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 1))
        // dsk chunk 08: "you have at least 7 life more than your starting life total" (CR 103.4)
        LIFE_MORE_THAN_STARTING.matchEntire(text)?.let { m ->
            return Condition.Compare(Value.LifeOf(Players.You), Comparison.AtLeast, Value.Sum(listOf(Value.StartingLife(Players.You), Value.Fixed((m.groupValues[1] + m.groupValues[2]).toInt()))))
        }
        // fdn chunk 05: "your life total is greater than your starting life total" (CR 103.4)
        if (text == "your life total is greater than your starting life total")
            return Condition.Compare(Value.LifeOf(Players.You), Comparison.Greater, Value.StartingLife(Players.You))
        // m15 chunk 04: Resolute Archangel: "your life total is less than your starting life total" (CR 103.4)
        if (text == "your life total is less than your starting life total")
            return Condition.Compare(Value.LifeOf(Players.You), Comparison.Less, Value.StartingLife(Players.You))
        // eld chunk 06b: "your life total is greater than or equal to your starting life total" (CR 103.4)
        if (text == "your life total is greater than or equal to your starting life total")
            return Condition.Compare(Value.LifeOf(Players.You), Comparison.AtLeast, Value.StartingLife(Players.You))
        // m15 chunk 03: Glacial Crasher: "there is a Mountain on the battlefield": anyone's (CR 109.2)
        M15.THERE_IS_ON_THE_BATTLEFIELD.matchEntire(text)?.let { m ->
            Filters.noun(m.groupValues[1])?.let { return Condition.Exists(it, atLeast = 1) }
        }
        // m15 chunk 03: Might Makes Right: nobody else's creature has as much power as the greatest there is, and one of yours has it (CR 208.1)
        M15.CONTROL_EACH_WITH_THE_GREATEST.matchEntire(text)?.let { m ->
            val noun = Filters.noun(m.groupValues[1]) ?: return@let
            fun greatest(p: NumericProperty) = Value.Of(p, Objects.Each(noun), Combine.Greatest)
            val number = when (m.groupValues[2]) {
                "power" -> ObjectFilter.Power(Comparison.AtLeast, greatest(NumericProperty.Power))
                "toughness" -> ObjectFilter.Toughness(Comparison.AtLeast, greatest(NumericProperty.Toughness))
                else -> ObjectFilter.ManaValue(Comparison.AtLeast, greatest(NumericProperty.ManaValue))
            }
            val yours = ObjectFilter.ControlledBy(PlayerFilter.You)
            return Condition.And(listOf(Condition.Exists(Filters.all(noun, yours, number), atLeast = 1),
                Condition.Not(Condition.Exists(Filters.all(noun, ObjectFilter.Not(yours), number), atLeast = 1))))
        }
        // fdn chunk 05: "any player controls a black permanent": the permanent of anyone (CR 110.1)
        Fdn.ANY_PLAYER_CONTROLS.matchEntire(text)?.let { m ->
            return Condition.Exists(Filters.noun(m.groupValues[1]) ?: return null, atLeast = 1)
        }
        // dsk chunk 06: "a permanent entered the battlefield face down under your control this turn", "you turned a permanent
        // face up this turn"
        if (text == "a permanent entered the battlefield face down under your control this turn")
            return Condition.HappenedThisTurn(EventPattern.ZoneChange(Filters.all(ObjectFilter.Category(arcanum.api.ObjectCategory.Permanent),
                ObjectFilter.HasStatus(arcanum.api.Status.FaceDown), ObjectFilter.ControlledBy(PlayerFilter.You)), to = Zone.Battlefield), atLeast = 1, measure = Measure.Events)
        if (text == "you turned a permanent face up this turn")
            return Condition.HappenedThisTurn(EventPattern.TurnedFaceUp(Filters.all(ObjectFilter.Category(arcanum.api.ObjectCategory.Permanent),
                ObjectFilter.ControlledBy(PlayerFilter.You))), atLeast = 1, measure = Measure.Events)
        // iko chunk 04: Of One Mind: "you control a Human creature and a non-Human creature" (a permanent of each kind)
        CONTROL_A_AND_A.matchEntire(text)?.let { m ->
            val first = Filters.noun(m.groupValues[1] + " you control")
            val second = Filters.noun(m.groupValues[2] + " you control")
            if (first != null && second != null) return Condition.And(listOf(Condition.Exists(first, atLeast = 1), Condition.Exists(second, atLeast = 1)))
        }
        // dsk chunk 04: "you control a Glimmer creature", "you don't control a Glimmer creature"
        // hou chunk 04: a rest that isn't one noun is left to the rules below ("you control a Desert or there is a Desert card in your graveyard":
        // two conditions, either one, CR 603.4)
        CONTROL_A_PHRASE.matchEntire(text)?.let { m ->
            // dsk chunk 09: "you control another creature with power 2 or less"; reaudit: "another Merfolk or an Island" as a noun reads it
            val filter = Filters.noun((if (m.groupValues[2] == "another") "another " else "") + m.groupValues[3] + " you control") ?: return@let
            val exists = Condition.Exists(filter, atLeast = 1)
            return if (m.groupValues[1].isEmpty()) exists else Condition.Not(exists)
        }
        // dmr chunk 04: "this ability has been activated four or more times this turn" (counting this activation)
        Dmr.ACTIVATED_N_OR_MORE_TIMES.matchEntire(text)?.let { m ->
            return Condition.Compare(Value.AbilityUsesThisTurn(resolved = false), Comparison.AtLeast, Value.Fixed(Numbers.count(m.groupValues[1]) ?: return null))
        }
        // chunk 52: "this is the second time this ability has resolved this turn" (counting this resolution)
        NTH_RESOLUTION.matchEntire(text)?.let { m ->
            return Condition.Compare(Value.AbilityUsesThisTurn(resolved = true), Comparison.Equal, Value.Fixed(Numbers.ordinal(m.groupValues[1]) ?: return null))
        }
        // thb chunk 06b: "your devotion to white and black is less than seven" (CR 700.5, checked continuously in a static, CR 611.3a)
        Thb.DEVOTION_IS_LESS_THAN.matchEntire(text)?.let { m ->
            return Condition.Compare(Values.value(m.groupValues[1]) ?: return@let, Comparison.Less, Value.Fixed(Numbers.count(m.groupValues[2]) ?: return@let))
        }
        // dsk chunk 06: "[condition] or [condition]", when each part is one
        if (text.contains(" or ")) {
            val parts = text.split(" or ").map { condition(it, self) }
            if (parts.size > 1 && parts.all { it != null }) return Condition.Or(parts.filterNotNull())
        }
        return null
    }

    private val CONTROL_A = Regex("""you control an? (\w+)""")
    // dsk chunk 01
    // dsk chunk 14
    private val A_PLAYER_HAS_LIFE_OR_LESS = Regex("""a player has (\d+) or less life""")
    // dsk chunk 13
    // lci chunk 07: "three or more counters" (of any kinds together)
    private val HAS_N_OR_MORE_COUNTERS_ON = Regex("""(.+) has (?:(\w+) or more )?(?:(\S+) )?counters on (?:it|him|her)""") // iko chunk 05b: "has counters on it"
    private val HAS_NO_COUNTERS_ON = Regex("""(.+) has no (\S+) counters on (?:it|him|her)""")
    private val HAS_FEWER_THAN_COUNTERS_ON = Regex("""(.+) has fewer than (\w+) (\S+) counters on (?:it|him|her)""")
    // znr chunk 05: also "you had another Cleric, Rogue, Warrior, or Wizard enter the battlefield under your control this turn" (not this object)
    private val ENTERED_UNDER_YOUR_CONTROL_THAT_TURN = Regex("""(?:you had )?(an?|another) (.+?) enter(?:ed)? the battlefield under your control (this|last) turn""")
    private val YOU_CONTROL_PRIME_NUMBER_OF = Regex("""you control a prime number of (.+)""")
    // dsk chunk 11
    private val COUNTERS_ON_IT_AT_LEAST = Regex("""there are (\w+) or more (\S+) counters on (.+)""")
    private val NO_COUNTERS_ON_IT = Regex("""there are no (\S+) counters on (.+)""")
    private val THE_DISCARDED_CARD_WAS = Regex("""the discarded card (was|wasn't) an? (.+)""")
    // dsk chunk 10
    // afr chunk 07: also "a creature not named Ebondeath, Dracolich died this turn"
    private val A_DIED_THIS_TURN = Regex("""an? ([\w-]+(?: [\w-]+)?|creature not named .+?) died this turn""")
    private val DEFENDING_PLAYER_CONTROLS_NO = Regex("""defending player controls no (.+)""")
    // dsk chunk 09
    private val CAST_IT = Regex("""you cast it( from your hand| from your graveyard)?""")
    // dsk chunk 08
    private val LIFE_MORE_THAN_STARTING = Regex("""(?:you have at least (\d+) life more than|your life total is at least (\d+) greater than) your starting life total""")
    // dsk chunk 04
    private val CONTROL_A_AND_A = Regex("""you control an? (.+?) and an? (.+)""")
    private val CONTROL_A_PHRASE = Regex("""you (don't )?control (an?|another) (.+)""")
    private val ALL_EXILED_WITH_SHARE = Regex("""all cards exiled with (.+) share a (card type|color)""")
    private val EXILED_WITH_AT_LEAST = Regex("""there are (\w+) or more cards exiled with (.+)""")
    private val UNLOCKED_DOORS_AT_LEAST = Regex("""there are (\w+) or more unlocked doors among (.+)""")
    private val NAMES_AMONG_UNLOCKED_DOORS = Regex("""there are (\w+) or more different names among unlocked doors of Rooms you control""")
    // chunk 30
    private val CONTROL_AT_LEAST = Regex("""you control at least (\w+) (other )?(.+)""")
    private val SELF_IN_YOUR_GRAVEYARD = Regex("""(.+) is in your graveyard""")
    // chunk 32
    private val MANA_WAS_SPENT = Regex("""((?:\{[WUBRGC]\})+) (was|wasn't) spent to cast (?:it|this spell)""")
    // chunk 33
    private val WAS_KICKED = Regex("""(.+) (was|wasn't) kicked( twice)?""")
    private val WAS_FORETOLD = Regex("""(.+) was foretold""")
    private val ESCAPED = Regex("""(.+) escaped""")
    // lci chunk 07: "permanent types" too (CR 110.4a)
    // snc chunk 06: "mana values" too (CR 202.3)
    // eld chunk 06b: "… among permanents you control and/or cards in your graveyard"
    private val CARD_TYPES_IN_GRAVEYARD = Regex("""there are (\w+) or more (card types|permanent types|mana values) among (permanents you control and/or )?cards in your graveyard""")
    private val SELF_IS_TAPPED = Regex("""(.+) is tapped""")

    /** The object of "[this] is tapped" / "is untapped": this object, or the creature it is attached to (rvr chunk 01). */
    private fun tappedSubject(subject: String, self: Set<String>): Objects? = when {
        subject in self -> Objects.Self
        subject == "equipped creature" || subject == "enchanted creature" -> Objects.AttachedTo(Objects.Self)
        else -> null
    }
    // one chunk 09: also "you have nine or more cards in your graveyard"
    // thb chunk 06b: also "there are ten or more cards in a single graveyard" (any one player's, CR 404.1)
    private val CARDS_IN_YOUR_GRAVEYARD = Regex("""(?:there are|you have) (\w+) or more cards in (your graveyard|a single graveyard|your library)""")
    private val CONTROL_N_OR_MORE = Regex("""you control (\w+) or more (\w+)""")
    private val CONTROL_N_WITH_DIFFERENT_NAMES = Regex("""you control (\w+) or more (.+) with different (names|powers)""")
    // chunk 26
    private val IS_IN_YOUR_GRAVEYARD = Regex("""(.+) is in your graveyard""")
    private val ENTERED_THIS_TURN = Regex("""(.+) entered this turn""")
    private val EXILED_WITH_SELF = Regex("""there are cards exiled with (.+)""")
    // chunk 20
    private val SACRIFICED_AT_LEAST = Regex("""the sacrificed (\w+)'s (power|toughness) was (\d+) or greater""")
    // chunk 21
    private val SELF_IS_UNTAPPED = Regex("""(.+) is untapped""")
    // chunk 41
    private val SELF_IS_ATTACKING = Regex("""(.+?) is attacking( alone)?""")
    // chunk 42
    private val THERE_ARE_N_OR_MORE = Regex("""there are (\w+) or more (.+)""")
    private val YOU_HAVE_N_OR_MORE_IN_GRAVEYARD = Regex("""you have (\w+) or more (.+ in your graveyard)""")
    // eld chunk 03
    private val ITS_CONTROLLER_HAS_N_IN_GRAVEYARD = Regex("""its controller has (\w+) or more cards in their graveyard""")
    // dmu chunk 02
    private val BASIC_LAND_TYPES_AMONG = Regex("""there are (\w+)( or more)? basic land types among (.+)""")
    // chunk 45
    private val IS_SUSPENDED = Regex("""(.+) is suspended""")
    private val DIED_THIS_TURN = Regex("""(\w+) or more (.+) died this turn""")
    private val YOU_ATTACKED_THIS_TURN = Regex("""you (attacked|didn't attack with a creature) this turn""")
    private val OPPONENT_LIFE_AT_MOST = Regex("""an opponent has (\d+) or less life""")
    // chunk 47
    private val CONTROL_NONE = Regex("""(you|your opponents) control no (.+)""")
    // chunk 52
    // chunk 36
    private val LEFT_YOUR_GRAVEYARD_THIS_TURN = Regex("""an? (.+) left your graveyard this turn""")
    // dsk chunk 03: "if it's the second time" after "if this is the first time this ability has resolved this turn"
    private val NTH_RESOLUTION = Regex("""(?:this is|it's) the (\w+) time(?: this ability has resolved this turn)?""")
    // blb chunk 12
    // dgm
    private val GTC_ISNT_A_TOKEN = Regex("""(.+) isn't a token""")
    // mkm chunk 05: "this creature is suspected", "it's not suspected", "this creature isn't prepared" (a mark, [ActionWordings.mark])
    private val MARKED = Regex("""(.+?)(?: is|'s)(n't| not)? (\w+)""")
    private val OPPONENT_CONTROLS_MORE = Regex("""an opponent controls more (.+) than you|you control fewer (.+) than an opponent""")
    private val TOTAL_POWER = Regex("""(.+) have total power (\d+) or greater""")
    private val SELF_POWER_AT_LEAST = Regex("""(.+)'s power is (\d+) or greater""")
    // blb chunk 09
    private val CARD_TYPES_EXILED_WITH = Regex("""there are (\w+) or more card types among cards exiled with (.+)""")
    // blb chunk 08
    private val DONT_CONTROL_A = Regex("""you don't control an? (.+)""")
    // blb chunk 07
    // rix chunk 03: also "last turn" (Paladin of Atonement, "if you lost life last turn": during the previous turn, whoever's it was)
    private val LIFE_THIS_TURN = Regex("""(you|you've|an opponent) (gained|lost)(?: (or|and) (gained|lost))? life (this|last) turn""")
    // blb chunk 05
    // eld chunk 05a: also "defending player has two or fewer cards in hand"
    private val THAT_PLAYER_HAS_CARDS = Regex("""(that|defending) player has (?:(\w+) or (fewer|more)|(no)) cards in hand""")
    private val BLB_CONTROL_A_PHRASE = Regex("""you control an? (.+)""")
    private val CONTROL_A_OTHER_THAN_NAME = Regex("""you control an? (.+?) other than (.+)""")
    // blb chunk 03
    private val OR_IF = Regex("""(.+?) or if (.+)""")
    private val N_LEFT_YOUR_GRAVEYARD_THIS_TURN = Regex("""(\w+) or more (.+) left your graveyard this turn""")
    private val SACRIFICED_THIS_TURN = Regex("""you've sacrificed an? (.+) this turn""")
    // chunk 56
    private val CONTROL_EXACTLY_N = Regex("""you control exactly (\w+) (.+)""")
    private val CONTROL_N_OR_MORE_PHRASE = Regex("""you control (\w+) or more (.+)""")
}

/** The name a sacrifice cost gives the sacrificed object when the effect reads it ("the sacrificed creature's power"). */
// chunk 20
internal const val SACRIFICED = "sacrificed"

/** ths chunk 06a: the card a permanent sacrificed for a cost became ("the sacrificed card", CR 400.7j). */
internal const val SACRIFICED_CARD = "sacrificed card"

/** Token descriptions ("a 2/2 black Zombie creature token", CR 111.4). */
internal object Tokens {
    /** "a Treasure token", "two 1/1 white Spirit creature tokens with flying": how many and what (CR 111.10, 111.4). */
    fun spec(text: String, mixed: Boolean = false): Pair<Int, TokenSpec>? {
        PREDEFINED.matchEntire(text)?.let { m ->
            if (m.groupValues[2] !in arcanum.api.PredefinedTokens.names) return null
            return (Numbers.count(m.groupValues[1]) ?: return null) to TokenSpec.Predefined(m.groupValues[2])
        }
        // war chunk 02: "a 2/2 Citizen creature token that's all colors", "a 3/3 Kavu creature token with trample that's all colors": the
        // colours follow the token, none precede its type (CR 105.1, 111.3); ala chunk 03: "an 8/8 Beast creature token that's red, green, and white"
        val after = COLORS_AFTER.find(text)
        val colorsAfter = after?.let { a -> if (a.groupValues[1] == "all colors") Color.all else COLOR_WORD.findAll(a.groupValues[1]).map { COLORS.getValue(it.value) }.toList() }
        val m = COUNTED.matchEntire(after?.let { text.removeRange(it.range) } ?: text) ?: return null
        val count = Numbers.count(m.groupValues[1]) ?: return null
        val token = defined("a " + m.groupValues[2] + " token", colorsAfter) ?: return null
        // znr chunk 06: 'with "This token can't block" and "At the beginning of your upkeep, this token deals 1 damage to you."' (each its own
        // ability, CR 111.4)
        val quotedList = QUOTED_LIST.matchEntire(m.groupValues[3])?.let {
            QUOTED_ITEM.findAll(m.groupValues[3]).toList().map { q ->
                val line = q.groupValues[1].let { t -> if (t.endsWith(".")) t else "$t." }
                Sentences(setOf("this token", "this creature")).line(line)?.takeIf { a -> a !is arcanum.api.Ability.Unparsed } ?: return null
            }
        }
        // chunk 26: 'with "This token can't be blocked."' (CR 111.4)
        val quoted = quotedList ?: QUOTED.matchEntire(m.groupValues[3])?.let { q ->
            listOf(Sentences(setOf("this token", "this creature")).line(q.groupValues[1]) ?: return null)
        }
        // one chunk 09: 'with toxic 1 and "This token can't block."': keywords, then a quoted ability (where asked: one such token is read by
        // the wordings that name it)
        val both = if (quoted == null && mixed) KEYWORDS_AND_QUOTED.matchEntire(m.groupValues[3])?.let { q ->
            q.groupValues[1].split(LazyRegexes.AND_LIST).map { OracleParser.keyword(it) ?: return null } +
                (Sentences(setOf("this token", "this creature")).line(q.groupValues[2]) ?: return null)
        } else null
        val keywords = quoted ?: both ?: m.groupValues[3].takeIf { it.isNotEmpty() }?.split(LazyRegexes.AND_LIST)?.map { OracleParser.keyword(it) ?: return null }.orEmpty()
        return count to token.copy(face = token.face.copy(abilities = keywords))
    }

    /** [colorsAfter]: the colours that words after the token give it ("that's all colors"); no colour word precedes its type then (CR 105.1). */
    fun defined(text: String, colorsAfter: List<Color>? = null): TokenSpec.Defined? {
        val m = (if (colorsAfter != null) UNCOLORED_TOKEN else TOKEN).matchEntire(text) ?: return null
        // chunk 26: "colorless" has no colour indicator colours (CR 105.2c)
        val colors = when {
            colorsAfter != null -> colorsAfter
            m.groupValues[2] == "colorless" -> emptyList()
            else -> m.groupValues[2].split(" and ").map { COLORS[it] ?: return null }
        }
        val types = mutableListOf<CardType>()
        val subtypes = mutableListOf<Subtype>()
        for (word in m.groupValues[3].split(' ')) {
            Filters.CARD_TYPES[word]?.let { types += it } ?: subtypes.add(Subtype(word))
        }
        // chunk 33: "an X/X … token": X is worked out when it is created (the ability's "where X is …"); one chunk 09: "an X/1 …"
        val power = m.groupValues[1].substringBefore('/')
        val toughness = m.groupValues[1].substringAfter('/')
        return TokenSpec.Defined(FaceDefinition(
            name = subtypes.joinToString(" ") { it.name } + " Token",
            colorIndicator = colors,
            types = types, subtypes = subtypes,
            power = if (power == "X") PrintedNumber.X else PrintedNumber.Fixed(power.toInt()),
            toughness = if (toughness == "X") PrintedNumber.X else PrintedNumber.Fixed(toughness.toInt()),
        ), power = if (power == "X") Value.Announced(name = "X") else null, toughness = if (toughness == "X") Value.Announced(name = "X") else null)
    }

    // woe chunk 01: several words ("a Young Hero Role token", CR 111.10r)
    private val PREDEFINED = Regex("""(a|an|two|three) ([A-Z][a-z]+(?: [A-Z][a-z]+)*) tokens?""")
    private val COUNTED = Regex("""(${Numbers.WORD_PATTERN}) ((?:\d+/\d+|X/X|X/\d+|\d+/X) .+? creature) tokens?(?: with (.+))?""")
    // chunk 26
    private val QUOTED = Regex(""""(.+)"""")
    // znr chunk 06: two or more quoted abilities
    private val QUOTED_LIST = Regex(""""[^"]+"(?:(?:,|,? and) "[^"]+")+""")
    private val QUOTED_ITEM = Regex(""""([^"]+)"""")
    // one chunk 09
    private val KEYWORDS_AND_QUOTED = Regex("""([a-z][a-z0-9 ,]*?) and "(.+)"""")
    private val TOKEN = Regex("""an? (\d+/\d+|X/X|X/\d+|\d+/X) (\w+(?: and \w+)?) ([A-Z][A-Za-z ]+? creature) token""")
    // war chunk 02: [TOKEN] with no colour word (the empty second group keeps its groups' numbers)
    private val UNCOLORED_TOKEN = Regex("""an? (\d+/\d+|X/X|X/\d+|\d+/X) ()([A-Z][A-Za-z ]+? creature) token""")
    private val COLOR_WORD = Regex("white|blue|black|red|green")
    /** What a token's colours are when they follow it: all of them, or two or more by name ("red, green, and white"). */
    const val COLORS_NAMED_AFTER: String = """all colors|(?:white|blue|black|red|green)(?:(?:, and|,| and) (?:white|blue|black|red|green))+"""
    private val COLORS_AFTER = Regex(""" that(?:'s| are) ($COLORS_NAMED_AFTER)$""")
    private val COLORS = mapOf("white" to Color.White, "blue" to Color.Blue, "black" to Color.Black, "red" to Color.Red, "green" to Color.Green)

    /** dsk chunk 13: a colour word ("red"). */
    fun color(word: String): Color? = COLORS[word]
}

/** Counter kinds as printed ("-1/-1", "+1/+1", "time", "charge"; CR 122). */
internal object Counters {
    fun kind(text: String): arcanum.api.CounterKind? {
        PT.matchEntire(text)?.let { m -> return arcanum.api.CounterKind.PowerToughness(m.groupValues[1].toInt(), m.groupValues[2].toInt()) }
        return when (text) {
            "time" -> arcanum.api.CounterKind.Time
            "loyalty" -> arcanum.api.CounterKind.Loyalty
            "level" -> arcanum.api.CounterKind.Level
            "stun" -> arcanum.api.CounterKind.Stun
            "shield" -> arcanum.api.CounterKind.Shield
            // dsk chunk 07: counters with rules meaning are their own kinds (CR 122.1)
            "finality" -> arcanum.api.CounterKind.Finality
            "rad" -> arcanum.api.CounterKind.Rad
            "hone" -> arcanum.api.CounterKind.Hone
            "lore" -> arcanum.api.CounterKind.Lore
            "defense" -> arcanum.api.CounterKind.Defense
            "poison" -> arcanum.api.CounterKind.Poison
            "energy" -> arcanum.api.CounterKind.Energy
            // dsk chunk 04: "a flying counter" is a keyword counter (CR 122.1b)
            else -> OracleParser.keyword(text.replaceFirstChar { it.uppercase() })?.let { arcanum.api.CounterKind.Keyword(it.kind) } ?: if (text.all { it.isLetter() }) arcanum.api.CounterKind.Named(text) else null
        }
    }

    private val PT = Regex("""([+-]\d+)/([+-]\d+)""")
}

/** chunk 26: card memory key for cards "exiled with" this object (CR 607.2a). */
internal const val EXILED_WITH = "exiled"
/** mid chunk 09: the life total an object noted for itself ("note your life total", CR 607.1). */
internal const val NOTED_LIFE_TOTAL = "noted life total"
/** chunk 30: numbers the text defines ("where X is the number of creatures you control", CR 107.3c). */
internal object Values {
    /** [exiled]: what "the exiled card" refers to on this card (linked abilities, CR 607.2a); [its]: what "its" names in a number ("its
     * power"): this object unless the ability names another (the object a trigger's event moved, CR 603.10a). */
    fun value(text: String, exiled: Objects? = null, its: Objects = Objects.Self): Value? {
        Mh2Phrases.value(text, exiled)?.let { return it } // mh2
        DftPhrases.value(text)?.let { return it } // dft
        ZnrPhrases.value(text)?.let { return it } // znr
        TdmPhrases.value(text)?.let { return it } // tdm
        EoePhrases.value(text)?.let { return it } // eoe
        FinPhrases.value(text)?.let { return it } // fin
        TlaPhrases.value(text)?.let { return it } // tla
        EclPhrases.value(text)?.let { return it } // ecl
        SosPhrases.value(text)?.let { return it } // sos
        HobPhrases.value(text)?.let { return it } // hob
        FraPhrases.value(text)?.let { return it } // fra
        MomPhrases.value(text)?.let { return it } // mom
        OtjPhrases.value(text)?.let { return it } // otj
        VowPhrases.value(text)?.let { return it } // vow
        IkoPhrases.value(text)?.let { return it } // iko
        HouPhrases.value(text)?.let { return it } // hou
        // eld chunk 02: "the number of opponents you have" (every opponent, CR 102.2)
        if (text == "the number of opponents you have") return Value.CountPlayers(Players.Each(PlayerFilter.Opponent))
        // mkm chunk 09: "the number of different color pairs among permanents you control that are exactly two colors" (CR 105.2)
        Mkm.NUMBER_OF_COLOR_PAIRS_AMONG.matchEntire(text)?.let { m ->
            return Value.CountDistinct(Filters.objects(m.groupValues[1]) ?: return null, arcanum.api.SharedQuality.ColorPair)
        }
        // mkm chunk 09: "the number of artifacts that were put into graveyards from the battlefield this turn" (each object once; tokens too, CR 111.7)
        Mkm.NUMBER_PUT_INTO_GRAVEYARDS_FROM_THIS_TURN.matchEntire(text)?.let { m ->
            val filter = Filters.noun(m.groupValues[1]) ?: return null
            val graveyard = if (m.groupValues[2] == "your graveyard") Filters.all(filter, ObjectFilter.OwnedBy(PlayerFilter.You)) else filter
            return Value.EventsThisTurn(EventPattern.ZoneChange(graveyard, from = Zone.Battlefield.takeIf { m.groupValues[3] == "the battlefield" }, to = Zone.Graveyard),
                arcanum.api.Measure.Objects)
        }
        RvrPhrases.value(text)?.let { return it } // rvr
        // mid chunk 06: "the number of creature cards exiled with this creature": the cards its exile keeps that are still exiled (CR 607.2a)
        Mid.NUMBER_OF_CARDS_EXILED_WITH.matchEntire(text)?.let { m ->
            return Value.Count(Objects.Where(Objects.Remembered(EXILED_WITH), Filters.all(Filters.noun(m.groupValues[1] + " card") ?: return null, ObjectFilter.InZone(Zone.Exile))))
        }
        // ala chunk 01: "for each creature it devoured": those its devour ability sacrificed as it entered, whatever became of them since (CR 702.82b)
        if (text == "the number of creatures it devoured" || text == "the number of creature it devoured")
            return Value.Count(Objects.Remembered(arcanum.api.KeywordExpansions.DEVOURED))
        // neo chunk 03: "mana value less than or equal to that damage" (the amount of the damage event that triggered, CR 603.2c)
        if (text == "that damage") return Value.EventAmount
        // neo chunk 07: "the number of times this ability has resolved this turn" (counting this resolution)
        if (text == "the number of times this ability has resolved this turn") return Value.AbilityUsesThisTurn(resolved = true)
        // neo chunk 07: "the sacrificed permanent's mana value" (the cost's permanent as it last existed, CR 608.2h)
        Neo.SACRIFICED_NUMBER.matchEntire(text)?.let { m -> return Value.Of(Dmr.property(m.groupValues[1]), Objects.Bound(SACRIFICED), arcanum.api.Combine.Single) }
        OnePhrases.value(text, exiled)?.let { return it } // one
        AerPhrases.value(text, exiled)?.let { return it } // aer
        VcubePhrases.value(text)?.let { return it } // vcube
        LciPhrases.value(text)?.let { return it } // lci
        IsdPhrases.value(text)?.let { return it } // isd
        // inr chunk 08: "twice the number of Blood tokens you control"
        if (text.startsWith("twice ")) value(text.removePrefix("twice "), exiled, its)?.let { return Value.Times(it, 2) }
        // znr chunk 06: "the number of cards in your hand plus one" (a sum, CR 107.1)
        PLUS_NUMBER.matchEntire(text)?.let { m ->
            val more = Numbers.count(m.groupValues[2]) ?: return@let
            value(m.groupValues[1], exiled, its)?.let { return Value.Sum(listOf(it, Value.Fixed(more))) }
        }
        // znr chunk 07: "three plus the number of creatures in your party"
        NUMBER_PLUS.matchEntire(text)?.let { m ->
            val more = Numbers.count(m.groupValues[1]) ?: return@let
            value(m.groupValues[2], exiled, its)?.let { return Value.Sum(listOf(Value.Fixed(more), it)) }
        }
        // bro chunk 03: "three times this creature's power"
        TIMES.matchEntire(text)?.let { m -> value(m.groupValues[2], exiled, its)?.let { return Value.Times(it, Numbers.count(m.groupValues[1]) ?: return null) } }
        // mh3 chunk 06, isd chunk 06: "half the number of artifacts you control, rounded down" (CR 107.1a)
        HALF_ROUNDED.matchEntire(text)?.let { m -> value(m.groupValues[1], exiled, its)?.let { return Value.Half(it, roundUp = m.groupValues[2] == "up") } }
        // gtc chunk 04: "the number of +1/+1 counters removed this way": the number chosen as the cost was paid (announced, CR 601.2f)
        if (LazyRegexes.COUNTERS_REMOVED_THIS_WAY.matches(text)) return Value.Announced(name = "X")
        // dsk chunk 12: "the power of the creature you chose or the card you revealed" (the beheld creature, CR 701.4a)
        // afr chunk 08: "the power of that card or creature" (after "If you revealed a Dragon card or chose a Dragon as you cast this spell")
        if (text == "the power of the creature you chose or the card you revealed" || text == "the power of that card or creature") return Value.Of(arcanum.api.NumericProperty.Power, Objects.Bound("beheld"), Combine.Single)
        // snc chunk 09: "the greatest power and/or toughness among other creatures you control" (the greatest of all those numbers)
        if (text.startsWith("the greatest power and/or toughness among ")) {
            val among = Filters.objects(text.removePrefix("the greatest power and/or toughness among ")) ?: return null
            return Value.Max(listOf(Value.Of(arcanum.api.NumericProperty.Power, among, Combine.Greatest), Value.Of(arcanum.api.NumericProperty.Toughness, among, Combine.Greatest)))
        }
        // snc chunk 09: "the number of different mana values among cards in your graveyard" (CR 202.3)
        if (text.startsWith("the number of different mana values among ")) {
            return Value.CountDistinct(Filters.objects(text.removePrefix("the number of different mana values among ")) ?: return null,
                SharedQuality.Number(arcanum.api.NumericProperty.ManaValue))
        }
        // dsk chunk 12: "the greatest power among creatures you control"
        if (text.startsWith("the greatest power among ")) {
            return Value.Of(arcanum.api.NumericProperty.Power, Filters.objects(text.removePrefix("the greatest power among ")) ?: return null, Combine.Greatest)
        }
        // dsk chunk 07: "the number of card types among cards in your graveyard"
        if (text == "the number of card types among cards in your graveyard")
            return Value.CountDistinct(Objects.Each(Filters.all(ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))), SharedQuality.CardType)
        // dsk chunk 04: "where X is its power" (this object's; lci fixes: or what [its] names)
        if (text == "its power") return Value.Of(arcanum.api.NumericProperty.Power, its, Combine.Single)
        // thb chunk 06: "you gain life equal to its mana value" after a move of a target (what [its] names, as it last existed, CR 608.2h)
        if (text == "its mana value" && its is Objects.Target) return Value.Of(arcanum.api.NumericProperty.ManaValue, its, Combine.Single)
        // stx chunk 05r: "that card's mana value" when [its] is the card a step bound ([Sentences] passes it only then, CR 400.7)
        Stx.THAT_CARDS_NUMBER.matchEntire(text)?.takeIf { its is Objects.Bound }?.let { m ->
            return Value.Of(Dmr.property(m.groupValues[1]), its, Combine.Single)
        }
        // dsk chunk 03: "the number of counters on this creature" (every kind; as it last existed once it has left, CR 608.2h)
        if (text == "the number of counters on this creature") return Value.Of(arcanum.api.NumericProperty.Counters(null), Objects.Self, Combine.Single)
        // iko chunk 02: "the number of times this creature has mutated" (CR 702.140c-d)
        if (text == "the number of times this creature has mutated") return Value.Of(arcanum.api.NumericProperty.TimesMutated, Objects.Self, Combine.Single)
        // mh3 chunk 04: "the number of counters on permanents you control": every counter of every kind on those permanents added up
        Mh3.NUMBER_OF_COUNTERS_ON.matchEntire(text)?.let { m ->
            return Value.Of(arcanum.api.NumericProperty.Counters(null), Filters.objects(m.groupValues[1]) ?: return null, Combine.Total)
        }
        // dsk chunk 02: "the number of unlocked doors among Rooms you control" (CR 709.5c)
        UNLOCKED_DOORS_AMONG.matchEntire(text)?.let { m ->
            return Value.Of(arcanum.api.NumericProperty.UnlockedDoors, Filters.objects(m.groupValues[1]) ?: return null, Combine.Total)
        }
        // blb gaps 2: "the number of creatures that were exiled under your opponents' control this turn" (from the battlefield)
        EXILED_UNDER_CONTROL.matchEntire(text)?.let { m ->
            val filter = Filters.noun(m.groupValues[1]) ?: return null
            val who = if (m.groupValues[2] == "your opponents'") PlayerFilter.Opponent else PlayerFilter.You
            return Value.EventsThisTurn(EventPattern.ZoneChange(Filters.all(filter, ObjectFilter.ControlledBy(who)),
                from = Zone.Battlefield, to = Zone.Exile), arcanum.api.Measure.Objects)
        }
        DIED_UNDER_YOUR_CONTROL.matchEntire(text)?.let { m ->
            val filter = Filters.noun(m.groupValues[1]) ?: return null
            val died = if (m.groupValues[2].isEmpty()) filter else Filters.all(filter, ObjectFilter.ControlledBy(PlayerFilter.You))
            return Value.EventsThisTurn(EventPattern.ZoneChange(died, from = Zone.Battlefield, to = Zone.Graveyard), arcanum.api.Measure.Objects)
        }
        // eld chunk 04c: also "the number of cards in its controller's graveyard" (the controller of what [its] names, CR 404.1)
        CARDS_IN_YOUR_ZONE.matchEntire(text)?.let { m ->
            val zone = when (m.groupValues[2]) { "library" -> Zone.Library; "hand" -> Zone.Hand; else -> Zone.Graveyard }
            val owner = if (m.groupValues[1] == "your") PlayerFilter.You else PlayerFilter.Is(Players.ControllerOf(its))
            return Value.Count(Objects.Each(Filters.all(ObjectFilter.InZone(zone), ObjectFilter.OwnedBy(owner))))
        }
        Soi06.value(text)?.let { return it } // soi chunk 06: "the highest life total among all players"
        // soi chunk 02: "the total number of cards in all players' hands", "the number of cards in all graveyards": every player's (CR 402.1, 404.1)
        Soi.CARDS_IN_EVERY_ZONE.matchEntire(text)?.let { m ->
            return Value.Count(Objects.Each(ObjectFilter.InZone(when (m.groupValues[1]) { "libraries" -> Zone.Library; "hands" -> Zone.Hand; else -> Zone.Graveyard })))
        }
        // thb chunk 06b: also two colours, "your devotion to white and black" (each mana symbol that is either, CR 700.5a)
        // thb chunk 07a: Nyx Lotus, "your devotion to that color" (the colour chosen before, CR 700.5)
        if (text == "your devotion to that color") return Value.DevotionTo(listOf(arcanum.api.ColorRef.Chosen("color")), players = Players.You)
        DEVOTION.matchEntire(text)?.let { m ->
            return Value.Devotion(listOfNotNull(COLORS[m.groupValues[1]], m.groupValues[2].takeIf { it.isNotEmpty() }?.let { COLORS[it] }), players = Players.You)
        }
        // rtr chunk 06: "the power of the creature that died" (as it last existed, CR 603.10a)
        // iko chunk 04: also its toughness or mana value ("with lesser mana value than the creature that died")
        if (text == "the power of the creature that died") return Value.Of(arcanum.api.NumericProperty.Power, Objects.EventObject(arcanum.api.EventRole.Before), Combine.Single)
        if (text == "the toughness of the creature that died") return Value.Of(arcanum.api.NumericProperty.Toughness, Objects.EventObject(arcanum.api.EventRole.Before), Combine.Single)
        if (text == "the mana value of the creature that died") return Value.Of(arcanum.api.NumericProperty.ManaValue, Objects.EventObject(arcanum.api.EventRole.Before), Combine.Single)
        // rtr chunk 06: "the sacrificed creature's toughness" (as it last existed, CR 608.2h)
        SACRIFICED_PROPERTY.matchEntire(text)?.let { m ->
            // inr chunk 09: also "mana value" (Eldritch Evolution)
            val property = when (m.groupValues[1]) { "power" -> arcanum.api.NumericProperty.Power; "toughness" -> arcanum.api.NumericProperty.Toughness
                else -> arcanum.api.NumericProperty.ManaValue }
            return Value.Of(property, Objects.Bound(SACRIFICED), Combine.Single)
        }
        // dtk chunk 05: "the exploited creature's toughness": the creature sacrificed in the event an exploit trigger is about, as it last existed
        // (CR 702.110b, 608.2h)
        Dtk.EXPLOITED_PROPERTY.matchEntire(text)?.let { m ->
            return Value.Of(Dmr.property(m.groupValues[1]), Objects.EventObject(arcanum.api.EventRole.Object), Combine.Single)
        }
        // mid chunk 01: "the total power of the sacrificed creatures" (each as it last existed, CR 608.2h)
        SACRIFICED_TOTAL.matchEntire(text)?.let { m ->
            val property = when (m.groupValues[1]) { "power" -> arcanum.api.NumericProperty.Power; "toughness" -> arcanum.api.NumericProperty.Toughness
                else -> arcanum.api.NumericProperty.ManaValue }
            return Value.Of(property, Objects.Bound(SACRIFICED), Combine.Total)
        }
        // rtr chunk 05: "the total life lost by your opponents this turn"
        if (text == "the total life lost by your opponents this turn")
            return Value.EventsThisTurn(EventPattern.LoseLife(PlayerFilter.Opponent), arcanum.api.Measure.Amount)
        // One exiled card, but card memory may hold several: read as their total (DefinitionChecks).
        // rix chunk 03: also its power or toughness (Bishop of Binding, "where X is the power of the exiled card")
        Rix.THE_POWER_OF_THE_EXILED_CARD.matchEntire(text)?.let { m ->
            val property = when (m.groupValues[1]) {
                "power" -> arcanum.api.NumericProperty.Power
                "toughness" -> arcanum.api.NumericProperty.Toughness
                else -> arcanum.api.NumericProperty.ManaValue
            }
            return Value.Of(property, exiled ?: return null, Combine.Total)
        }
        NUMBER_OF.matchEntire(text)?.let { m -> return Value.Count(Filters.objects(m.groupValues[1]) ?: return null) }
        // blb chunk 09: "the greatest mana value among cards in your graveyard"
        GREATEST_AMONG.matchEntire(text)?.let { m ->
            val property = if (m.groupValues[1] == "power") arcanum.api.NumericProperty.Power else arcanum.api.NumericProperty.ManaValue
            val among = if (m.groupValues[2] == "cards in your graveyard") Objects.Each(Filters.all(ObjectFilter.InZone(Zone.Graveyard),
                ObjectFilter.OwnedBy(PlayerFilter.You))) else Filters.objects(m.groupValues[2]) ?: return null
            return Value.Of(property, among, Combine.Greatest)
        }

        return null
    }

    // blb gaps 2
    private val EXILED_UNDER_CONTROL = Regex("""the number of (.+) that were exiled under (your|your opponents') control this turn""")
    // mh3 chunk 07: also anyone's ("the number of creatures that died this turn")
    private val DIED_UNDER_YOUR_CONTROL = Regex("""the number of (.+) that died( under your control)? this turn""")
    // rtr chunk 06
    // one chunk 09, mh3 chunk 06: any sacrificed noun ("the sacrificed artifact's mana value")
    private val SACRIFICED_PROPERTY = Regex("""the sacrificed \w+'s (power|toughness|mana value)""")
    // mid chunk 01: "the total power of the sacrificed creatures" (an additional cost of any number)
    private val SACRIFICED_TOTAL = Regex("""the total (power|toughness|mana value) of the sacrificed \w+""")
    // dsk chunk 02
    private val UNLOCKED_DOORS_AMONG = Regex("""the number of unlocked doors among (.+)""")
    private val CARDS_IN_YOUR_ZONE = Regex("""the number of cards in (your|its controller's) (library|hand|graveyard)""")
    private val DEVOTION = Regex("""your devotion to (white|blue|black|red|green)(?: and (white|blue|black|red|green))?""")
    private val NUMBER_OF = Regex("""the number of (.+)""")
    // blb chunk 09
    private val GREATEST_AMONG = Regex("""the greatest (mana value|power) among (.+)""")

    private val COLORS = mapOf("white" to Color.White, "blue" to Color.Blue, "black" to Color.Black, "red" to Color.Red, "green" to Color.Green)
}
