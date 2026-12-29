package arcanum.parser

import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Players
import arcanum.api.Value

/** Regular expressions of Adventures in the Forgotten Realms (afr) wordings read in [Sentences]. */
internal object Afr {
    // afr chunk 01: "For each opponent, you create a 2/2 black Zombie creature token unless that player sacrifices a creature of their choice."
    val FOR_EACH_UNLESS = Regex("""[Ff]or each (opponent|player), (.+?) unless (?:that player|they) (.+)\.""")
    // afr chunk 01: "up to one target creature becomes a Bird with base power and toughness 1/1 and flying until end of turn."
    val BECOMES_SUBTYPE_BASE_PT_UNTIL_EOT = Regex("""((?:[Uu]p to one )?(?:[Oo]ther )?[Tt]arget .+?) becomes an? ([A-Z]\w+(?: [A-Z]\w+)*) with base power and toughness (\d+)/(\d+)(?: and ([a-z, ]+?))? until end of turn\.""")
    // afr chunk 01: "Each opponent can't venture into the dungeon more than once each turn."
    val CANT_VENTURE_MORE_THAN_ONCE = Regex("""(Each opponent|Each player|You) can't venture into the dungeon more than once each turn\.""")
    // afr chunk 02: "choose target creature an opponent controls" opening a trigger's instructions
    val CHOOSE_TARGET_LOWER = Regex("""choose (target .+)\.""")
    // afr chunk 02: "Roll a d20." and "…, then roll a d20." (CR 706.1a)
    // afr chunk 05: also "Roll a d20 and subtract the number of cards in your hand." (the roll's modifier, CR 706.2)
    val ROLL_A_DIE = Regex("""(?:(.+), then r|R|r)oll an? d(\d+)(?: and (add|subtract) (.+?))?\.""")
    // afr chunk 05: "Copy each card exiled with this artifact."
    val COPY_EACH_CARD_EXILED_WITH = Regex("""Copy each card exiled with (.+)\.""")
    // afr chunk 05: "If the result is 0 or less, discard your hand." (the die roll's result, CR 706.2)
    val IF_THE_RESULT_IS = Regex("""If the result is (\d+) or (less|more|greater), (.+)""")
    // afr chunk 05: "When that creature dies, its owner loses the game." (a delayed trigger about the creature named before, CR 603.7)
    val WHEN_THAT_CREATURE_DIES = Regex("""When (?:that creature|it) dies, (.+)""")
    // afr chunk 02: a results table line, "1—9 | …", "20 | …" or "20+ | …" (CR 706.3a)
    val DIE_RESULT = Regex("""(\d+)(?:—(\d+)|(\+))? \| (.+)""")
    // afr chunk 05: a die row's "Create a 1/1 red Goblin creature token." and a later row's "Create two of those tokens."
    val CREATE_A_TOKEN = Regex("""[Cc]reate an? (.+?) token( with [^.]+)?\.""")
    val OF_THOSE_TOKENS = Regex("""\b(\w+) of those tokens""")
    // afr fixes: Delina, Wild Mage: "15—20 | Create one of those tokens. You may roll again." (the whole earlier token; CR 706.3c)
    val ONE_OF_THOSE_TOKENS = Regex("""Create one of those tokens\.""")
    /** A whole "Create a … ." sentence, a quoted ability in it included. */
    val CREATE_A_SENTENCE = Regex("""[Cc]reate an? (?:[^".]|"[^"]*")+?(?:\.|(?<="))(?= |$)""")
    // afr fixes: The Book of Vile Darkness
    val EXILE_SELF_AND_NAMED = Regex("""Exile (.+?) and (\w+?)s you control named (.+?) and (.+)""")
    val AND_ALL_TRIGGERED_OF_EXILED = Regex("""(?:,? and |^)all triggered abilities of the exiled cards$""")
    val ROLL_AGAIN = Regex("""(?:^| )(You may r|R)oll again\.$""")
    // afr chunk 02: "If an instant card or a card with flash is exiled this way, they lose 1 life." ("was exiled": Otj.IF_A_WAS_EXILED_THIS_WAY)
    val IF_EXILED_THIS_WAY = Regex("""If an? (.+?) is exiled this way, (.+)""")
    // afr chunk 02: "Return half the creatures they control to their owner's hand, rounded up."
    val RETURN_HALF_THEY_CONTROL = Regex("""Return half the (.+?) (?:they control|that player controls) to (?:their|its) owner's hands?, rounded (up|down)\.""")
    // afr chunk 02: Wild Shape: "Choose one. Until end of turn, target creature you control has that base power and toughness, becomes that
    // creature type, and gains that ability." with "• 1/3 Turtle with hexproof." modes
    val CHOOSE_ONE_BECOMES_THAT = Regex("""Choose one\. Until end of turn, (target .+?) has that base power and toughness, becomes that creature type, and gains that ability\.""")
    val BECOMES_THAT_MODE = Regex("""(\d+)/(\d+) ([A-Z]\w+) with ([a-z ]+)\.""")
    // afr chunk 02: Xanathar: "Until end of turn, that player can't cast spells, you may look at the top card of their library any time, you may
    // play the top card of their library, and you may spend mana as though it were mana of any color to cast spells this way."
    val UNTIL_EOT_CANT_CAST_YOU_PLAY_THEIR_TOP = Regex("""Until end of turn, that player can't cast spells, you may look at the top card of their library any time, you may play the top card of their library, and you may spend mana as though it were mana of any color to cast spells this way\.""")
    // afr chunk 02: "Its owner puts it on their choice of the top or bottom of their library." (the object the instructions named)
    val ITS_OWNER_PUTS_TOP_OR_BOTTOM = Regex("""Its owner puts (?:it|that (?:creature|card|permanent)) on their choice of the top or bottom of their library\.""")
    // afr chunk 02: "Gain control of it until the end of your next turn."
    val GAIN_CONTROL_OF_IT_UNTIL_YOUR_NEXT_TURN_ENDS = Regex("""Gain control of (?:it|that creature) until the end of your next turn\.""")
    // afr chunk 02: "…, and you may spend mana as though it were mana of any color to cast it." after a permission to play or cast
    val AND_SPEND_MANA_AS_ANY = Regex("""(.+), and you may spend mana as though it were mana of any (color|type) to cast (?:it|them|that spell|those spells)\.""")
    // afr chunk 02: "You may put that card on top of your library." (the card the instructions named)
    val PUT_IT_ON_TOP = Regex("""(You may p|P)ut (?:it|that card) on top of (?:your|its owner's) library\.""")
    // afr chunk 03: "mana from a Treasure spent to cast them" in "Other creatures you control enter with an additional +1/+1 counter on them for each …"
    // afr chunk 09: 'target land you control becomes a creature with haste and "This creature's power and toughness are each equal to …"'
    val TARGET_BECOMES_CREATURE_WITH_QUOTED = Regex("""[Tt]arget (.+?) becomes a creature with ([a-z ,]+?) and "(.+?)"\.?""")
    // afr chunk 09: "exile this artifact, all creatures and planeswalkers with …, and all creature and planeswalker cards in graveyards with …"
    val NUMBER_OF_COUNTERS_ON_IT = Regex("""the number of (\S+) counters on it""")
    val EXILE_SELF_AND_ALL_LIST = Regex("""[Ee]xile (this \w+), (all .+?), and (all .+)\.""")
    // afr chunk 09: "Exchange your hand and library" (CR 701.12d, f)
    val EXCHANGE_YOUR_ZONES = Regex("""[Ee]xchange your (hand|graveyard|library) and (hand|graveyard|library)\.""")
    // afr chunk 09: "As this creature enters, you may reveal a Dragon card from your hand. If you do or if you control a Dragon, this creature enters
    // with a +1/+1 counter on it."
    val AS_ENTERS_MAY_REVEAL_IF_YOU_DO_OR_COUNTER = Regex("""As (.+?) enters, you may reveal an? (.+?) from your hand\. If you do or if (.+?), (.+?) enters with an? (\S+) counter on it\.""")
    // afr chunk 09: "exile up to that many target cards from their graveyard" (a damage trigger's amount)
    val EXILE_UP_TO_THAT_MANY_FROM_THEIR_GRAVEYARD = Regex("""[Ee]xile up to that many target (.+?) from (?:their|that player's) graveyard\.""")
    // afr chunk 09: "Put a +1/+1 counter on this creature for each creature card exiled this way.", "You gain 1 life for each noncreature card
    // exiled this way."
    val COUNTER_FOR_EACH_EXILED_THIS_WAY = Regex("""Put an? (\S+) counter on (.+?) for each (\w+) card exiled this way\.""")
    val GAIN_LIFE_FOR_EACH_EXILED_THIS_WAY = Regex("""You gain (\d+) life for each (\w+) card exiled this way\.""")
    // afr chunk 09: "Then that creature deals damage equal to its power to target creature an opponent controls." after a target
    val THEN_THAT_CREATURE_DEALS = Regex("""(?:Then )?that creature (deals .+)""", RegexOption.IGNORE_CASE)
    // afr chunk 09: "an opponent is dealt combat damage by one or more creatures you control"
    val IS_DEALT_COMBAT_DAMAGE_BY_ONE_OR_MORE = Regex("""an? (opponent|player) is dealt combat damage by one or more (.+)""")
    // afr chunk 09: "that player lost less than 8 life this turn"
    val THAT_PLAYER_LOST_LESS_THAN = Regex("""(?:that player|they) lost less than (\d+) life this turn""")
    val MANA_FROM_SPENT_TO_CAST_THEM = Regex("""mana from an? (.+?) spent to cast them""")
    // afr chunk 09: "for each mana from a Treasure that was spent to cast this spell"
    val MANA_FROM_SPENT_TO_CAST_THIS_SPELL = Regex("""mana from an? (.+?) (?:that was )?spent to cast this spell""")
    // afr chunk 03: "If you would create one or more Treasure tokens, instead create those tokens plus an additional Treasure token."
    val CREATE_THOSE_PLUS_ADDITIONAL = Regex("""If you would create one or more ([A-Z]\w+) tokens, instead create those tokens plus an additional (\1) token\.""")
    // afr chunk 03: "Search your library for a card." on its own (the sentences after it move the card)
    // bfz chunk 05: also a list of types ("a creature, instant, or sorcery card with …")
    val SEARCH_FOR_A = Regex("""Search your library for (an? (?:(?:\w+, )+or )?[^,]+?)\.""")
    // afr chunk 04: "you may have this Equipment become a 2/1 Construct artifact creature with flying and ward {1}. If you do, it isn't an
    // Equipment." (read as "… becomes …")
    val YOU_MAY_HAVE_BECOME = Regex("""[Yy]ou may have (.+?) become (an? [^.]+?)\.(?: If you do, (?:it|this \w+) isn't an? ([A-Z]\w+)\.)?""")
    // afr chunk 04: "equipped creature or a creature you control named Vecna gets +X/+X until end of turn"
    val ATTACHED_OR_A_GETS = Regex("""([Ee]quipped|[Ee]nchanted) creature or (an? .+?) (gets .+?)\.?""")
    // afr chunk 04: "Pay 1 life for each card in your hand" (a cost)
    val PAY_LIFE_FOR_EACH = Regex("""[Pp]ay (\d+) life for each (.+)""")
    // afr chunk 06: the predicate "is a Werewolf" ("…, gains trample, and is a Werewolf")
    val IS_SUBTYPES_PREDICATE = Regex("""is an? ((?:[A-Z]\w+ )*[A-Z]\w+)""")
    // afr chunk 06: "Until end of turn, this creature has base power and toughness 5/3, gains trample, and is a Werewolf."
    // eld chunk 04a: also "… has base power and toughness 10/10 and gains trample." (two parts)
    val UNTIL_EOT_BASE_PT_LIST = Regex("""Until end of turn, (.+?) has base power and toughness (\d+)/(\d+)(?:, ([^.]+, and [^.]+)| and ([^.]+))\.""")
    val LIST_SEPARATOR = Regex(""", (?:and )?""")
    // afr chunk 06: pack tactics, "you attacked with creatures with total power 6 or greater this combat"
    val ATTACKED_WITH_TOTAL_POWER = Regex("""you attacked with creatures with total power (\d+) or greater this combat""")
    // afr chunk 06: "Enchanted permanent is a Treasure artifact with "{T}, Sacrifice this artifact: Add one mana of any color," and it loses all
    // other abilities."
    val ATTACHED_IS_WITH_LOSES_OTHER_ABILITIES = Regex("""((?:Enchanted|Equipped) (?:creature|land|permanent|artifact)) is an? ([A-Z][A-Za-z ]+?) with "(.+?),?" and it loses all other abilities\.""")
    // afr chunk 06: "Enchanted creature gets -2/-2. It gets -5/-5 instead as long as you've completed a dungeon."
    val GETS_IT_GETS_INSTEAD_AS_LONG_AS = Regex("""(.+?) (gets [^.]+)\. (?:It|That creature) (gets [^.]+) instead as long as ([^.]+)\.""")
    // afr chunk 07: Flameskull's rejuvenation (after "When this creature dies, ")
    val EXILE_IT_IF_YOU_DO_EXILE_TOP_PLAY_ONE = Regex("""Exile it\. If you do, exile the top card of your library\. Until the end of your next turn, you may play one of those cards\.""")
    // afr chunk 07: Monk Class level 3 (after "At the beginning of your upkeep, ")
    val EXILE_TOP_IT_HAS_MAY_CAST_AS_LONG_AS = Regex("""[Ee]xile the top card of your library\. For as long as it remains exiled, it has "You may (cast|play) this card from exile as long as (.+?)\."""")
    // afr chunk 07: "You may cast this card from your graveyard if a creature not named Ebondeath, Dracolich died this turn."
    val MAY_CAST_SELF_FROM_GRAVEYARD_IF = Regex("""You may cast (.+?) from your graveyard if ([^.]+)\.""")
    // afr chunk 07: "This creature is a Bear with base power and toughness 4/2." (after "During your turn, ")
    val IS_SUBTYPES_WITH_BASE_PT = Regex("""(.+?) is an? ((?:[A-Z]\w+ )*[A-Z]\w+) with base power and toughness (\d+)/(\d+)\.""")
    // afr chunk 08: "reveal a Dragon card from your hand or choose a Dragon you control" (behold, CR 701.4a)
    // afr chunk 08: "… create a token that's a copy of it at the beginning of the next end step. The token enters with half that many +1/+1 counters on it,
    // rounded down."
    val THE_TOKEN_ENTERS_WITH_HALF_THAT_MANY = Regex("""(.+? token that's a copy of .+?)\. The token enters with (half )?that many (\S+) counters on it(?:, rounded (down|up))?\.""")
    val REVEALED_OR_CHOSE_AS_CAST = Regex("""you revealed an? (.+) card or chose an? (.+) as you cast this spell""")
    val REVEAL_OR_CHOOSE_BEHOLD = Regex("""[Rr]eveal an? (.+) card from your hand or choose an? (.+) you control""")
    // afr chunk 10
    val MAY_PLAY_FROM_OUTSIDE_THIS_TURN = Regex("""[Yy]ou may (play|cast) an? (.+?) you own from outside the game this turn\.""")
    val REDUCES_ONLY_COLORED = Regex("""(.+? cost (?:\{[WUBRG]\})+ less to cast\.) This effect reduces only the amount of colored mana you pay\.""")
    val ROOM_ABILITIES_ADDITIONAL_TIME = Regex("""Room abilities of (.+?) trigger an additional time\.""")
    val IF_N_OR_MORE_RETURNED_THIS_WAY = Regex("""If (\w+) or more (.+?) were returned to your hand this way, (.+)""")
    val LIFE_TOTAL_BECOMES_EQUAL_TO = Regex("""([Yy]our life total|[Ii]t) becomes equal to (.+)\.""") // m15 chunk 04: "it"
    val GETS_X_WHERE_X_IS_NUMBER_OF_OTHER = Regex("""(.+) gets \+X/\+(X|0), where X is the number of other (.+)\.""")
    val TAP_SELF_AND_TARGET = Regex("""[Tt]ap (it|this \w+) and ((?:up to one )?target .+)\.""")
    // afr chunk 12
    val YOU_ROLL_A_NATURAL = Regex("""you roll a natural (\d+)""")
    val ANY_OF_THOSE_RESULTS_OR_HIGHER = Regex("""any of those results was (\d+) or higher""")
    val POWER_BECOMES_THIS_WAY = Regex("""(.+? gets \+\d+/[+-]\d+ until end of turn\.) When its power becomes (\d+) this way, (.+)""")
}

/** Conditions of Adventures in the Forgotten Realms (afr) wordings. */
internal object AfrPhrases {
    fun condition(text: String): Condition? {
        // afr chunk 12: "any of those results was 10 or higher" in a die-roll trigger: the highest result of the triggering roll, after its
        // modifiers (CR 706.2)
        Afr.ANY_OF_THOSE_RESULTS_OR_HIGHER.matchEntire(text)?.let { m ->
            return Condition.Compare(Value.HighestEventRoll, Comparison.AtLeast, Value.Fixed(m.groupValues[1].toInt()))
        }
        // afr chunk 06: pack tactics, "you attacked with creatures with total power 6 or greater this combat": their power as declared (CR 508.1k)
        Afr.ATTACKED_WITH_TOTAL_POWER.matchEntire(text)?.let { m ->
            return Condition.Compare(Value.DeclaredAttackersPower(Players.You), Comparison.AtLeast, Value.Fixed(m.groupValues[1].toInt()))
        }
        // afr chunk 09: "that player lost less than 8 life this turn" (the trigger's player; damage is life lost, CR 120.3, 119.3)
        Afr.THAT_PLAYER_LOST_LESS_THAN.matchEntire(text)?.let { m ->
            return Condition.Compare(Value.EventsThisTurn(arcanum.api.EventPattern.LoseLife(arcanum.api.PlayerFilter.Is(Players.EventPlayer)), arcanum.api.Measure.Amount),
                Comparison.Less, Value.Fixed(m.groupValues[1].toInt()))
        }
        // afr chunk 08: "you revealed a Dragon card or chose a Dragon as you cast this spell": the optional behold cost was paid (CR 701.4a, 601.2b)
        Afr.REVEALED_OR_CHOSE_AS_CAST.matchEntire(text)?.takeIf { it.groupValues[1] == it.groupValues[2] }?.let {
            return Condition.Paid(null, times = 1, of = arcanum.api.Objects.Self)
        }
        // dtk chunk 07: "you revealed a Dragon card or controlled a Dragon as you cast this spell": the optional reveal cost was paid (a copy keeps that,
        // CR 707.10), or a Dragon was controlled as the spell was cast (never so for a copy, which isn't cast; CR 601.2i)
        Dtk.REVEALED_OR_CONTROLLED_AS_CAST.matchEntire(text)?.let { m ->
            val controlled = Conditions.condition("you control a ${m.groupValues[2]}") ?: return null
            return Condition.Or(listOf(Condition.Paid(null, times = 1, of = arcanum.api.Objects.Self), Condition.AsCast(controlled)))
        }
        return null
    }
}
