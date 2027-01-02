package arcanum.parser

/** Wordings of Avacyn Restored (AVR). */
internal object Avr {
    // chunk 01: Predator's Gambit: what "its" Aura's ability depends on
    val ITS_CONTROLLER_CONTROLS_NO_OTHER = Regex("""its controller controls no other (.+)""")
    // chunk 01: Infinite Reflection
    val ENTERS_ATTACHED_TO = Regex("""(.+) enters attached to an? (.+)""")
    val EACH_BECOMES_COPY_OF_THAT = Regex("""[Ee]ach (other )?(.+?) becomes a copy of (that (?:creature|permanent))\.""")
    // chunk 02: Revenge of the Hunted
    val UNTIL_EOT_AND_ALL_ABLE_TO_BLOCK_IT = Regex("""Until end of turn, (target .+?), and (all creatures able to block it this turn do so\.)""")
    // chunk 02: Terminus
    val PUT_ALL_INTO_LIBRARIES = Regex("""Put all (.+?) on (top|the bottom) of their owners' libraries\.""")
    // chunk 03: Treacherous Pit-Dweller
    val OPPONENT_GAINS_CONTROL_OF_IT = Regex("""Target opponent gains control of (.+)\.""")
    // chunk 03: Joint Assault
    val IF_PAIRED_THAT_CREATURE_GETS = Regex("""If it's paired with a creature, that creature (?:also )?gets ([+-]\d+)/([+-]\d+) until end of turn\.""")
    // chunk 03: Flowering Lumberknot
    val PAIRED_WITH_SOULBOND = Regex("""it's paired with an? (.+ with soulbond)""")
    // chunk 03b: Primal Surge
    val IF_YOU_DO_REPEAT = Regex("""(.+?\.) (If (?:it|that card)'s an? [^.]+?, you may [^.]+\.) If you do, repeat this process\.""")
    // chunk 03b: Fettergeist
    val PAY_MANA_FOR_EACH = Regex("""Pay ((?:\{[^}]+\})+) for each (.+)""")
    // chunk 03b: Burn at the Stake
    val TAP_ANY_NUMBER_COST = Regex("""tap any number of untapped (.+?) you control""")
    // chunk 04a: Tibalt, the Fiend-Blooded
    val DEALS_DAMAGE_EQUAL_HAND_TO_THAT_PLAYER = Regex("""(.+?) deals damage equal to the number of cards in target (player|opponent)'s hand to that player\.""")
    // chunk 04a: Terrifying Presence
    val OTHER_THAN_TARGET = Regex("""(.+) other than target (.+)""")
    // chunk 04b: Descent into Madness
    val EACH_EXILES_PERMANENTS_AND_OR_HAND = Regex("""[Ee]ach (player|opponent) exiles (X|\w+) (.+?) they control and/or cards from their hand\.""")
    // chunk 04b: Tyrant of Discord
    val TARGET_SACRIFICES_AT_RANDOM = Regex("""[Tt]arget (player|opponent) chooses an? (.+?) they control at random and sacrifices it\.""")
    val IF_SACRIFICED_REPEAT = Regex("""If an? (.+?) is sacrificed this way, repeat this process\.""")
    // chunk 04b: Rite of Ruin
    val CHOOSE_ORDER_EACH_SACRIFICES = Regex("""Choose an order for (\w+), (\w+), and (\w+)\. Each player sacrifices one permanent of their choice of the first type, """ +
        """sacrifices (\w+) of their choice of the second type, then sacrifices (\w+) of their choice of the third type\.""")
    // chunk 04c: Second Guess
    val NTH_SPELL_CAST_THIS_TURN = Regex("""(.*spell) that's the (\w+) spell cast this turn""")
    // chunk 04c: Eaten by Spiders
    val DESTROY_TARGET_AND_ATTACHED = Regex("""Destroy target (.+?) and all (.+?) attached to (?:that creature|it)\.""")
    // chunk 03b: Bruna, Light of Alabaster
    val MAY_ATTACH_TO_IT_AND_MAY_PUT_ATTACHED = Regex("""You may attach to it any number of (.+?) on the battlefield and """ +
        """you may put onto the battlefield attached to it any number of (.+?) that could enchant it from your (graveyard and/or hand|hand and/or graveyard|graveyard|hand)\.""")
}
