package arcanum.parser

import arcanum.api.Condition
import arcanum.api.DamageOccurrence
import arcanum.api.EventPattern
import arcanum.api.Measure
import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.api.RecipientFilter

/** Regular expressions of Shadows over Innistrad (soi) wordings read in [Sentences] and [Values]. */
internal object Soi {
    // soi chunk 01: "Search the graveyard, hand, and library of that spell's controller for any number of cards with the same name as that spell, exile
    // those cards, then that player shuffles." (Invasive Surgery), "Search that player's graveyard, hand, and library for any number of cards with
    // the same name as the exiled card, exile …" (Pick the Brain); also "Search its controller's graveyard, … as that land and exile them.", its
    // shuffle in the next sentence. soi fixes: "for all cards with the same name as that creature" (Eradicate): those in the graveyard must be found
    // (CR 701.23b is about hidden zones).
    val SEARCH_ZONES_FOR_SAME_NAME_EXILE = Regex("""Search (?:(its controller|its owner|that player)'s graveyard, hand, and library|the graveyard, hand, and library of (that \w+'s (?:controller|owner)))""" +
        """ for (any number of|all) cards with the same name as (the exiled card|that (?:card|spell|permanent|creature|land|artifact|enchantment|planeswalker))""" +
        """(?: and exile them|, exile (?:them|those cards))(, then that player shuffles)?\.""")
    // soi chunk 02: "the total number of cards in all players' hands" (Sage of Ancient Lore), "the number of cards in all graveyards" (Lord of Extinction)
    val CARDS_IN_EVERY_ZONE = Regex("""the (?:total )?number of cards in all (?:players' )?(libraries|hands|graveyards)""")
    // soi chunk 03: "Investigate.", "Investigate three times." (Confirm Suspicions), "investigate an additional time." (Erdwal Illuminator); also "twice",
    // "X times", "that many times"
    val INVESTIGATE = Regex("""[Ii]nvestigate(?: (once|twice|that many times|an additional time|\w+ (?:additional )?times))?\.""")
    // soi chunk 03: "That player investigates for each nontoken creature exiled this way." (Declaration in Stone)
    val INVESTIGATES_FOR_EACH_THIS_WAY = Regex("""(?:(.+) investigates|(?:You )?[Ii]nvestigate) (?:once )?for each (.+) (exiled|destroyed) this way\.""")
    // soi fixes: "If a Pirate was exiled this way, draw a card." (Siren's Ruse): a permanent, no "card" or "spell" in its words (CR 109.2)
    val IF_PERMANENT_EXILED_THIS_WAY = Regex("""If (?:an?|at least one|(another)) ((?:(?!\b(?:cards?|spells?)\b)[^,.])+?) (?:was|is) exiled this way, (.+)""")
    // cubes4 chunk 07: "where X is the mana value of the permanent exiled this way" (Ruinous Intrusion): named by the exile before, as it last was (CR 608.2i)
    val NUMBER_OF_EXILED_PERMANENT = Regex("""the (power|toughness|mana value) of the (?:permanent|creature|artifact|enchantment|planeswalker|land) exiled this way""")
    // soi sweep: a sentence that says what an object chosen before was, or a number of it ("If it was an Elf, …", "… life equal to its power")
    val LOOKS_BACK_AT_IT = Regex("""\b[Ii]f it (?:was|wasn't|had|didn't have)\b|\bits (?:power|toughness|mana value)\b""")
    val OTHER_SUBJECT = Regex("""\b(?:that|enchanted|equipped|each|another|the) (?:creature|permanent|land|artifact|planeswalker|spell|token)""", RegexOption.IGNORE_CASE)
    // "If a Pirate was sacrificed this way, …": a permanent, no "card" in its words (CR 109.2)
    val IF_SACRIFICED_THIS_WAY = Regex("""If an? ((?:(?!\bcards?\b)[^,.])+?) was sacrificed this way, (.+)""")
    val IF_IT_IS_A_CARD = Regex("""^(?:Then )?[Ii]f (?:it|that card)(?:'s| is| isn't|'s not| was| wasn't) (?:an? )?[^,.]*\bcard\b""")
    // soi chunk 04: "instead create X of those tokens and you gain X life" (From Under the Floorboards)
    val CREATE_OF_THOSE_TOKENS = Regex("""create (\w+) of those tokens(?: and (.+))?""")
    // soi chunk 04: "gain control of that creature" (Welcome to the Fold)
    val GAIN_CONTROL_OF_THAT = Regex("""Gain control of (that (?:creature|permanent))\.""")
}

/** soi: phrases read by [Events] and [Conditions]. */
internal object SoiPhrases {
    // soi chunk 03: "this creature deals damage to one or more creatures" (Briarbridge Patrol), "one or more creatures you control deal combat damage to one
    // or more players"
    private val DEALS_DAMAGE_TO_ONE_OR_MORE = Regex("""(.+?) deals? (combat |noncombat )?damage to one or more (.+)""")
    private val A_SOURCE = Regex("""(?:an?|any) (?:(.+) )?source(?: (you control|an opponent controls))?(?: (.+))?""")
    // soi chunk 03: "you sacrificed three or more Clues this turn" (Briarbridge Patrol), "you've sacrificed two or more permanents this turn"
    private val YOU_SACRIFICED_N_OR_MORE = Regex("""you(?:'ve)? sacrificed (\w+) or more (.+) this turn""")

    /** An event a trigger watches. */
    fun event(text: String, self: Set<String>): EventPattern? {
        // All the damage the source deals to such recipients at once is one occurrence: its combat damage to several blockers (CR 510.2, 603.2c). "One or
        // more" sources are one batch besides, however many recipients each has ([arcanum.api.Trigger.On.oneOrMore], set where the trigger is read)
        DEALS_DAMAGE_TO_ONE_OR_MORE.matchEntire(text)?.let { m ->
            val (source, kind, recipients) = m.destructured
            return EventPattern.Damage(damageSource(source, self) ?: return null, damaged(recipients) ?: return null,
                combat = when (kind) { "combat " -> true; "noncombat " -> false; else -> null },
                per = if (source.startsWith("one or more ")) DamageOccurrence.SourceAndRecipient else DamageOccurrence.Source)
        }
        return null
    }

    /** "a source you control", "a red source you control", "a source", "a source you control with an odd mana value" (any object, a spell too, CR 120.7), or
     * an object described another way. */
    fun damageSource(text: String, self: Set<String>): ObjectFilter? {
        val (kind, controller, quality) = (A_SOURCE.matchEntire(text) ?: return Events.subjectOf(text, self)).destructured
        val parts = mutableListOf<ObjectFilter>()
        if (kind.isNotEmpty()) parts += Filters.noun(kind) ?: return null
        if (quality.isNotEmpty()) parts += Filters.noun("source $quality") ?: return null
        if (controller.isNotEmpty()) parts += ObjectFilter.ControlledBy(if (controller == "you control") PlayerFilter.You else PlayerFilter.Opponent)
        return if (parts.isEmpty()) ObjectFilter.Any else parts.singleOrNull() ?: Filters.all(*parts.toTypedArray())
    }

    /** Those dealt damage: "creatures", "players", "of your opponents", "permanents and/or players". */
    private fun damaged(text: String): RecipientFilter? = when (text) {
        "players" -> RecipientFilter(players = PlayerFilter.Any)
        "opponents", "of your opponents" -> RecipientFilter(players = PlayerFilter.Opponent)
        else -> Filters.noun(text.removeSuffix(" and/or players"))?.let { objects ->
            RecipientFilter(objects = objects, players = PlayerFilter.Any.takeIf { text.endsWith(" and/or players") })
        }
    }

    /** A condition ("if …"). */
    fun condition(text: String): Condition? {
        // Each of them counts, whichever events they were sacrificed in; a sacrificed permanent is its controller's (CR 701.21a). dsk chunk 13: "you sacrificed
        // one or more permanents this turn"
        YOU_SACRIFICED_N_OR_MORE.matchEntire(text)?.let { m ->
            val yours = ObjectFilter.ControlledBy(PlayerFilter.You)
            val sacrificed = if (m.groupValues[2] == "permanents") yours else Filters.all(Filters.noun(m.groupValues[2]) ?: return null, yours)
            return Condition.HappenedThisTurn(EventPattern.Sacrifice(sacrificed), atLeast = Numbers.count(m.groupValues[1]) ?: return null, measure = Measure.Objects)
        }
        return null
    }
}
