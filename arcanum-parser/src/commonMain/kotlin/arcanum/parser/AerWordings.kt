package arcanum.parser

import arcanum.api.EventPattern
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.api.Value

/** AER (Aether Revolt) wordings, read by the aer rules in [Sentences]. */
internal object Aer {
    // aer chunk 01: Heart of Kiran, "You may remove a loyalty counter from a planeswalker you control rather than pay Heart of Kiran's crew cost."
    // (keywords that are activated abilities: their cost is an activation cost, CR 118.9, 602.2b)
    val MAY_RATHER_THAN_PAY_KEYWORD_COST = Regex("""You may (.+?) rather than pay (.+)'s (crew|equip|saddle|cycling|reconfigure|fortify) cost\.""")
    // aer chunk 01: Gremlin Infestation, "enchanted artifact's controller" (CR 303.4e, 301.5d)
    private val ATTACHED_CONTROLLER = Regex("""(?:enchanted|equipped) (?:creature|artifact|land|enchantment|planeswalker|permanent)'s controller""")
    object AttachedController { operator fun contains(text: String) = ATTACHED_CONTROLLER.matches(text) }

    // aer chunk 02: Winding Constrictor, "If you would get one or more counters, you get that many plus one of each of those kinds of counters instead."
    val WOULD_GET_COUNTERS_PLUS = Regex("""If you would get one or more counters, you get (?:that many plus (\w+)|(twice that many)) of each of those kinds of counters instead\.""")
    // aer chunk 02: Exquisite Archangel, "If you would lose the game, instead exile this creature and your life total becomes equal to your starting life
    // total."
    val WOULD_LOSE_THE_GAME_INSTEAD = Regex("""If you would lose the game, instead (.+)""")
    // aer chunk 02: Pia's Revolution, "return that card to your hand unless target opponent has this enchantment deal 3 damage to them."
    val UNLESS_TARGET_PLAYER_HAS_SELF_DEAL = Regex("""(.+?) unless target (opponent|player) has (it|this [a-z]+|[A-Z][^ ]*(?: [^ ]+)*?) deal (\d+) damage to them\.""")
    // aer chunk 02: Invigorated Rampage, "Two target creatures each get +2/+0 and gain trample until end of turn."
    val N_TARGETS_EACH = Regex("""(Two|Three|Four|Five|Six) target (.+?) each (get|gain) (.+)""")
    // aer chunk 02: Scrounging Bandar, "you may move any number of +1/+1 counters from this creature onto another target creature."
    val MOVE_ANY_NUMBER_ONTO_TARGET = Regex("""(?:You may m|M)ove any number of (\S+) counters from (.+?) onto ((?:another )?target .+)\.""")
    // aer chunk 02: Ajani's Aid, "Prevent all combat damage a creature of your choice would deal this turn."
    val PREVENT_DAMAGE_OF_CHOICE_WOULD_DEAL = Regex("""Prevent all (combat )?damage an? (.+?) of your choice would deal this turn\.""")
    // aer chunk 02: Tezzeret the Schemer's emblem, "target artifact you control becomes an artifact creature with base power and toughness 5/5."
    val BECOMES_ARTIFACT_CREATURE_BASE = Regex("""((?:[Uu]p to one )?(?:other |another )?[Tt]arget [^.]+?) becomes an artifact creature with base power and toughness (\d+)/(\d+)\.""")
    // aer chunk 02: Tezzeret, Master of Metal, "Target opponent loses life equal to the number of artifacts you control."
    val TARGET_PLAYER_LOSES_LIFE_EQUAL_TO = Regex("""Target (opponent|player) loses life equal to ([^.]+)\.""")
    // aer chunk 02: Greenbelt Rampager, "pay {E}{E}. If you can't, return this creature to its owner's hand and you get {E}."
    val PAY_IF_YOU_CANT = Regex("""(Pay [^.]+)\. If you can't, (.+)""")
    // aer chunk 02: Lightning Runner, "untap all creatures you control, and after this phase, there is an additional combat phase."
    val AND_AFTER_THIS_PHASE_COMBAT = Regex("""([^.]+), and after this phase, there is an additional combat phase\.""")
    // aer chunk 02: Kari Zev, "create Ragavan, a legendary 2/1 red Monkey creature token. Ragavan enters tapped and attacking. Exile that token at end
    // of combat."
    val CREATE_NAMED_ENTERS_ATTACKING = Regex("""(Create .+? token)\. (.+?) enters tapped and attacking\.(?: (.+))?""")
    // aer chunk 02: Kari Zev, "Exile that token at end of combat." after the token was named
    val THAT_TOKEN_AT_END_OF_COMBAT = Regex("""(Exile|Sacrifice) that token at end of combat\.""")
    // aer chunk 02: Indomitable Creativity
    val DESTROY_CONTROLLERS_REVEAL_UNTIL_EXILE_PUT = Regex("""(Destroy [^.]+)\. For each (\w+) destroyed this way, its controller reveals cards from the top of their library until an? (.+?) card is revealed and exiles that card\. Those players put the exiled cards onto the battlefield, then shuffle\.""")
    // aer chunk 02: Secret Salvage, "Search your library for any number of cards with the same name as that card, reveal them, put them into your hand,
    // then shuffle."
    val SEARCH_ANY_NUMBER_SAME_NAME = Regex("""Search your library for any number of (.*?)cards with the same name as that (?:card|creature|permanent), (reveal them, )?put them (into your hand|onto the battlefield(?: tapped)?), then shuffle\.""")
}

/** aer: phrases read by [Phrases]. */
internal object AerPhrases {
    // aer chunk 02: Baral, "a spell or ability you control counters a spell"
    private val COUNTERS_A_SPELL = Regex("""a spell or ability (you control|an opponent controls) counters an? (.+)""")
    // aer chunk 02: Monstrous Onslaught, "the greatest power among creatures you control as you cast this spell"
    private val AS_YOU_CAST = Regex("""(.+) as you cast this spell""")

    /** An event a trigger watches. */
    fun event(text: String): EventPattern? {
        COUNTERS_A_SPELL.matchEntire(text)?.let { m ->
            val spells = Filters.noun(m.groupValues[2])?.takeIf { ObjectFilter.Category(ObjectCategory.Spell) in ((it as? ObjectFilter.And)?.all ?: listOf(it)) } ?: return null
            return EventPattern.Countered(spells, causedBy = ObjectFilter.ControlledBy(if (m.groupValues[1] == "you control") PlayerFilter.You else PlayerFilter.Opponent))
        }
        return null
    }

    /** "[a number] as you cast this spell" (CR 601.2i). */
    fun value(text: String, exiled: arcanum.api.Objects?): Value? =
        AS_YOU_CAST.matchEntire(text)?.let { Value.AsCast(Values.value(it.groupValues[1], exiled) ?: return null) }
}
