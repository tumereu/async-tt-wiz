package arcanum.parser

import arcanum.api.Condition
import arcanum.api.Designation
import arcanum.api.EventPattern
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Value
import arcanum.api.Zone

/** VCUBE (the MTGO Vintage Cube's cards) wordings, read by the vcube rules in [Sentences]. */
internal object Vcube {
    // vcube chunk 01: "you become the monarch", "target opponent becomes the monarch" (CR 726.1)
    val BECOMES_THE_MONARCH = Regex("""(You|you|[Tt]arget (?:opponent|player)|[Tt]hat player) becomes? the monarch\.""")
    // vcube chunk 01: Palace Jailer, "exile target creature an opponent controls until an opponent becomes the monarch."
    val EXILE_TARGET_UNTIL_EVENT = Regex("""[Ee]xile target ([^.]+?) until (an opponent becomes the monarch)\.""")
    // vcube chunk 01: Okoye, "Whenever that creature attacks the monarch this turn, it gains double strike and trample until end of turn."
    val WHENEVER_THAT_CREATURE_ATTACKS_THIS_TURN = Regex("""Whenever that creature (attacks(?: [a-z ]+?)?) this turn, (.+)""")
    // vcube chunk 01: Generous Plunderer, "target opponent creates a tapped Treasure token."
    val TARGET_PLAYER_CREATES = Regex("""[Tt]arget (opponent|player) creates (.+? tokens?)\.""")
    // vcube chunk 01: Generous Plunderer, "it deals damage to defending player equal to the number of artifacts they control."
    val DEALS_DAMAGE_TO_DEFENDING_EQUAL_TO_THEIR = Regex("""(.+?) deals damage to defending player equal to the number of (.+?) they control\.""")
    // vcube chunk 10: Council's Judgment, "Starting with you, each player votes for a nonland permanent you don't control. Exile each permanent with
    // the most votes or tied for most votes." (CR 701.38)
    val EACH_PLAYER_VOTES_FOR = Regex("""Starting with you, each player votes for an? ([^.]+)\.""")
    val EACH_WITH_MOST_VOTES = Regex("""([A-Z][a-z]+) each ([a-z ]+?) with the most votes or tied for most votes\.""")
    // vcube chunk 10: Doomsday, "Search your library and graveyard for five cards and exile the rest. Put the chosen cards on top of your library in
    // any order." (CR 701.23d, 401.4)
    val SEARCH_LIBRARY_AND_GRAVEYARD_EXILE_REST = Regex("""Search your library and graveyard for (\w+) cards and exile the rest\.""")
    val PUT_CHOSEN_CARDS_ON_TOP = "Put the chosen cards on top of your library in any order."
    // vcube chunk 10: Painter's Servant (CR 105.3, 613.1e)
    val EVERYTHING_IS_COLOR_TOO = Regex("""All cards that aren't on the battlefield, spells, and permanents are (the chosen color|\w+) in addition to their other colors\.""")
    // vcube chunk 10: Doomsday, "You lose half your life, rounded up." (CR 107.1a)
    val YOU_LOSE_HALF = Regex("""You lose half your life, rounded (up|down)\.""")
    // vcube chunk 01: Coveted Jewel, "that player draws three cards and gains control of this artifact." (after an event of an opponent's attackers)
    val THAT_PLAYER_DRAWS_AND_GAINS_CONTROL_OF_SELF = Regex("""[Tt]hat player draws (\w+) cards? and gains control of (.+?)\.""")
    // vcube chunk 01: Myr Battlesphere, "you may tap X untapped Myr you control. If you do, this creature gets +X/+0 until end of turn and deals X
    // damage to the player or planeswalker it's attacking."
    val MAY_TAP_X_GETS_AND_DEALS = Regex("""[Yy]ou may tap X untapped (.+?)\. If you do, (.+?) gets \+X/\+0 until end of turn and deals X damage to the player or planeswalker it's attacking\.""")
    // vcube chunk 01: Ursine Monstrosity, "mill a card and choose an opponent at random."
    val AND_CHOOSE_OPPONENT_AT_RANDOM = Regex("""(?:(.+?) and )?[Cc]hoose an opponent at random\.""")
    val ATTACKS_THAT_PLAYER_THIS_COMBAT = Regex("""(.+?) attacks that player this combat if able\.""")
    // vcube chunk 01: Ursine Monstrosity, "Until end of turn, this creature gains indestructible and gets +1/+1 for each card type among cards in your
    // graveyard."
    val UNTIL_EOT_SELF_GAINS_AND_GETS_FOR_EACH = Regex("""Until end of turn, (.+?) gains ([a-z ,]+?) and gets ([+-]\d+)/([+-]\d+) for each (.+)\.""")
    // vcube chunk 01: Headliner Scarlett, "creatures target player controls can't block this turn."
    val CREATURES_TARGET_PLAYER_CONTROLS_CANT_BLOCK = Regex("""[Cc]reatures target (player|opponent) controls can't block this turn\.""")
    // vcube chunk 01: Headliner Scarlett, "You may look at and play that card this turn." (after exiling it face down)
    val MAY_LOOK_AT_AND_PLAY_THIS_TURN = Regex("""You may look at and play (those cards|that card) this turn\.""")
    // vcube chunk 02: Mind Twist, "target player discards X cards at random."
    val TARGET_PLAYER_DISCARDS_AT_RANDOM = Regex("""([Tt]arget (?:opponent|player)) discards (\w+) cards? at random\.""")
    // vcube chunk 02: Exhume, "each player puts a creature card from their graveyard onto the battlefield."
    // vcube chunk 03: Show and Tell, "each player may put an artifact, creature, enchantment, or land card from their hand onto the battlefield."
    val EACH_PLAYER_PUTS_FROM_ONTO_BATTLEFIELD = Regex("""[Ee]ach (player|opponent) (puts|may put) (\w+) ([^.]+? cards?) from their (graveyard|hand) onto the battlefield\.""")
    // vcube chunk 02: Animate Dead, "it loses "enchant creature card in a graveyard" and gains "enchant creature put onto the battlefield with this
    // Aura." Return enchanted creature card to the battlefield under your control and attach this Aura to it. When this Aura leaves the battlefield,
    // that creature's controller sacrifices it."; Necromancy, "it becomes an Aura with "enchant …"" and a target card
    val ENCHANTS_WHAT_IT_PUTS_ONTO_BATTLEFIELD = Regex("""It (?:loses "(enchant [^"]+?)" and gains|(becomes an Aura) with) "(enchant [^"]+?) put onto the battlefield with ([^".]+)\." """ +
        """([^."]+? battlefield(?: tapped)? under your control) and attach ([^."]+?) to it\. When ([^."]+?) leaves the battlefield, that creature's controller sacrifices it\.""")
    val ENCHANTED_CARD_TO_BATTLEFIELD = Regex("""(?:Return enchanted ([^.]+? card) to|Put enchanted ([^.]+? card) onto) the battlefield( tapped)? under your control""")
    // vcube chunk 03: Flash, "You may put a creature card from your hand onto the battlefield. If you do, sacrifice it unless you pay its mana cost
    // reduced by {2}."
    val MAY_PUT_SACRIFICE_UNLESS_PAY_ITS_MANA_COST = Regex("""([Yy]ou may put an? [^.]+? from your hand onto the battlefield\.) If you do, sacrifice it unless you pay its mana cost(?: reduced by ((?:\{[^{}]+\})+))?\.""")
    // vcube chunk 03: Oath of Druids, "that player chooses target player who controls more creatures than they do and is their opponent. The first
    // player may reveal cards from the top of their library until they reveal a creature card. If the first player does, that player puts that card
    // onto the battlefield and all other cards revealed this way into their graveyard."
    val CHOOSES_TARGET_OPPONENT_WITH_MORE_MAY_REVEAL_UNTIL = Regex("""[Tt]hat player chooses target player who controls more ([^.]+?) than they do and is their opponent\. """ +
        """The first player may reveal cards from the top of their library until they reveal an? ([^.]+? card)\. """ +
        """If the first player does, that player puts that card onto the battlefield and all other cards revealed this way into their graveyard\.""")
    // vcube chunk 03: Parallax Wave, "each player returns to the battlefield all cards they own exiled with it."
    val EACH_PLAYER_RETURNS_ALL_THEY_OWN_EXILED_WITH = Regex("""[Ee]ach player returns to the battlefield all cards they own exiled with (.+)\.""")
    // vcube chunk 03: Balance, "Each player chooses a number of lands they control equal to the number of lands controlled by the player who controls
    // the fewest, then sacrifices the rest. Players discard cards and sacrifice creatures the same way."
    val EACH_KEEPS_AS_MANY_AS_THE_FEWEST = Regex("""[Ee]ach player chooses a number of ([^.,]+?) they control equal to the number of \1 controlled by the player who controls the fewest, then sacrifices the rest\.""")
    val PLAYERS_THE_SAME_WAY = Regex("""Players discard cards(?: and sacrifice ([^.,]+?))? the same way\.""")
    // vcube chunk 04: Jace, "You may put that card on the bottom of that player's library." (after looking at the top card of it)
    val MAY_PUT_THAT_CARD_ON_BOTTOM = Regex("""[Yy]ou may put that card on the bottom of (?:that player's|their) library\.""")
    // vcube chunk 04: Jace, "Exile all cards from target player's library, then that player shuffles their hand into their library."
    val EXILE_TARGETS_LIBRARY_SHUFFLE_HAND_IN = Regex("""[Ee]xile all cards from target (player|opponent)'s library, then that player shuffles their hand into their library\.""")
    // vcube chunk 04: Dack Fayden's emblem, "gain control of those permanents." (the ones the cast spell targets)
    val GAIN_CONTROL_OF_THOSE = Regex("""[Gg]ain control of those ([a-z]+)s\.""")
    // vcube chunk 04: Fractured Identity, "Each player other than its controller creates a token that's a copy of it."
    val EACH_PLAYER_BUT_ITS_CONTROLLER_CREATES = Regex("""[Ee]ach player other than its controller creates (.+)""")
    // vcube chunk 04: Wan Shi Tong, "target nonland permanent's owner puts it into their library second from the top or on the bottom."
    val TARGETS_OWNER_PUTS_SECOND_OR_BOTTOM = Regex("""[Tt]arget (.+?)'s owner puts it into their library second from the top or on the bottom\.""")
    // vcube chunk 04: Wan Shi Tong, "one or more cards are put into a library from anywhere"
    val CARDS_PUT_INTO_A_LIBRARY = Regex("""one or more (.*?)cards are put into a library from anywhere""")
    // vcube chunk 04: Unexpectedly Absent, "Put target nonland permanent into its owner's library just beneath the top X cards of that library."
    val PUT_BENEATH_THE_TOP = Regex("""[Pp]ut target (.+?) into its owner's library just beneath the top (\w+) cards of that library\.""")
    // vcube chunk 04: Chain of Smog, "That player may copy this spell and may choose a new target for that copy."
    val THAT_PLAYER_MAY_COPY_THIS_SPELL = Regex("""That player may copy this spell and may choose a new target for (?:that|the) copy\.""")
    // vcube chunk 04: Hullbreacher, "If an opponent would draw a card except the first one they draw in each of their draw steps, instead you …"
    val OPPONENT_DRAW_EXCEPT_FIRST_INSTEAD_YOU = Regex("""If an opponent would draw a card except the first one they draw in each of their draw steps, instead (you .+)""")
    // vcube chunk 04: Minsc & Boo, "Minsc & Boo, Timeless Heroes can be your commander." (CR 903.3a)
    val CAN_BE_YOUR_COMMANDER = Regex("""(.+) can be your commander\.""")
    // vcube chunk 09: Shallow Grave, "Return the top creature card of your graveyard to the battlefield."
    val RETURN_TOP_OF_YOUR_GRAVEYARD = Regex("""[Rr]eturn the top (?:(.+?) )?card of your graveyard to (your hand|the battlefield( tapped)?)\.""")
    // vcube chunk 05: Emrakul, "its owner shuffles their graveyard into their library."
    val ITS_OWNER_SHUFFLES_GRAVEYARD_IN = Regex("""[Ii]ts owner shuffles their graveyard into their library\.""")
    // vcube chunk 07: Coalition Relic, "Add one mana of any color for each charge counter removed this way."
    // ori chunk 03: Mage-Ring Network, "Add {C} for each storage counter removed this way."
    val ADD_FOR_EACH_REMOVED = Regex("""[Aa]dd (one mana of any color|(?:\{[WUBRGC]\})+) for each (\S+) counter removed this way\.""")
    // vcube chunk 08: Memory Jar, "Each player exiles all cards from their hand face down and draws seven cards."
    val EACH_PLAYER_EXILES_HAND_DRAWS = Regex("""[Ee]ach player exiles all cards from their hand( face down)? and draws (\w+) cards\.""")
    // vcube chunk 08: Memory Jar, "each player discards their hand and returns to their hand each card they exiled this way."
    val EACH_PLAYER_DISCARDS_HAND_RETURNS_EXILED = Regex("""[Ee]ach player discards their hand and returns to their hand each card they exiled this way\.""")
    // vcube chunk 01: Ginger, a token's keywords and quoted abilities ("haste, "{1}: …," and "{2}, {T}, …"")
    val QUOTED = Regex(""""([^"]+)"""")
    val LIST_SEPARATORS = Regex(""",\s*(?:and\s+)?|\s*\band\s+""")
}

/** vcube: phrases read by [Phrases]. */
internal object VcubePhrases {
    // Coveted Jewel, "one or more creatures an opponent controls attack you and aren't blocked"
    private val ATTACK_YOU_AND_ARENT_BLOCKED = Regex("""(?:one or more )?(.+?) attacks? you and (?:aren't|isn't) blocked""")
    private val ATTACKS_THE_MONARCH = Regex("""(.+?) attacks? the monarch""")
    private val monarch = PlayerFilter.Has(Designation.Monarch)

    /** An event a trigger watches; [subject] reads who does it. */
    fun event(text: String, subject: (String) -> ObjectFilter?): EventPattern? {
        // CR 726.1
        when (text) {
            "you become the monarch" -> return EventPattern.BecomesMonarch(PlayerFilter.You)
            "an opponent becomes the monarch" -> return EventPattern.BecomesMonarch(PlayerFilter.Opponent)
            "a player becomes the monarch" -> return EventPattern.BecomesMonarch(PlayerFilter.Any)
        }
        // CR 509.3g: attacking you, not a planeswalker you control
        ATTACK_YOU_AND_ARENT_BLOCKED.matchEntire(text)?.let { m ->
            return EventPattern.AttacksUnblocked(subject(m.groupValues[1]) ?: Filters.noun(m.groupValues[1]) ?: return null, target = RecipientFilter(players = PlayerFilter.You))
        }
        ATTACKS_THE_MONARCH.matchEntire(text)?.let { m ->
            return EventPattern.Attack(subject(m.groupValues[1]) ?: return null, target = RecipientFilter(players = monarch))
        }
        return null
    }

    // Otharri, "for each experience counter you have" (CR 122.1)
    private val PLAYER_COUNTERS_YOU_HAVE = Regex("""(?:the number of )?(experience) counters? you have""")

    fun value(text: String): Value? = PLAYER_COUNTERS_YOU_HAVE.matchEntire(text)?.let { m ->
        Value.PlayerCounters(Players.You, Counters.kind(m.groupValues[1]) ?: return null)
    }

    fun condition(text: String): Condition? = when (text) {
        // CR 603.4: an enters trigger that does nothing once its permanent has left
        "it's on the battlefield" -> Condition.ObjectMatches(Objects.Self, ObjectFilter.InZone(Zone.Battlefield))
        "you're the monarch" -> Condition.PlayerMatches(Players.You, monarch)
        "you have the initiative" -> Condition.PlayerMatches(Players.You, PlayerFilter.Has(Designation.Initiative))
        else -> null
    }
}
