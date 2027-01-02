package arcanum.parser

/** Wordings first met in Dominaria Remastered (DMR). */
internal object Dmr {
    // dmr chunk 01: Veiled Serpent
    // eld chunk 03: also "… unless defending player has seven or more cards in their graveyard"
    val CANT_ATTACK_UNLESS_DEFENDER_CONTROLS = Regex("""(This \w+) can't attack unless defending player (?:controls an? (.+)|has (\w+) or more cards in their graveyard)\.""")
    val BECOMES_PT_CREATURE_WITH_QUOTED = Regex("""(.+?) becomes an? (\d+)/(\d+) ([A-Z]\w*(?: [A-Z]\w*)*) creature with "(.+)"\.?""")
    val SELF_IS_A = Regex("""(this \w+) is an? (\w+)""")
    // dmr fixes: Damping Sphere
    val TAPPED_FOR_N_MANA_PRODUCES_INSTEAD = Regex("""If (an? .+?) is tapped for (\w+) or more mana, it produces ((?:\{[^}]+\})+) instead of any other type and amount\.""")
    val SPELL_COSTS_MORE_PER_OTHER_SPELL_THAT_PLAYER_CAST = Regex("""Each spell a player casts costs ((?:\{[^}]+\})+) more to cast for each other spell that player has cast this turn\.""")
    // dmr chunk 02: Lightning Reflexes (a Mirage-era flash wording, the same on every card that has it)
    const val FLASH_SACRIFICE_AT_NEXT_CLEANUP = "You may cast this spell as though it had flash. If you cast it any time a sorcery couldn't have been " +
        "cast, the controller of the permanent it becomes sacrifices it at the beginning of the next cleanup step."
    // dmr chunk 03: Divine Sacrament ("get an additional +1/+1": one more modification, CR 613.4c)
    val GET_AN_ADDITIONAL = Regex("""\b(gets?) an additional """)
    val ONCE_EACH_TURN_AND_ONLY_IF = Regex("""Activate only once each turn and only if (.+?)\.""")
    // dmr chunk 03: Battlefield Scrounger
    // trk chunk 09: also "Put this card from your graveyard on the bottom of your library"
    val PUT_FROM_YOUR_GRAVEYARD_ON_BOTTOM_COST = Regex("""Put (\w+ cards?|.+?) from your graveyard on the bottom of your library""")
    // dmr chunk 01: Wild Dogs
    val PLAYER_WITH_MOST_LIFE_GAINS_CONTROL = Regex("""[Tt]he player with the most life gains control of (.+)\.""")
    // dmr chunk 04: Orim's Thunder
    val THAT_PERMANENTS_PROPERTY = Regex("""that permanent's (mana value|power|toughness)""")
    // dmr chunk 04: Spiritmonger
    val BECOMES_COLOR_OF_CHOICE = Regex("""(.+?) becomes the color( or colors)? of your choice until end of turn\.""") // m20: or colors
    // dmr chunk 04: Dragon Whelp
    val ACTIVATED_N_OR_MORE_TIMES = Regex("""this ability has been activated (\w+) or more times this turn""")
    // dmr chunk 04: Gemstone Mine
    val IF_NO_COUNTERS_SACRIFICE_IT = Regex("""If there are no (\S+) counters on (.+?), sacrifice it\.""")
    // dmr chunk 05: Sulfuric Vortex (and fin's "you gain twice that much life")
    val WOULD_GAIN_LIFE_INSTEAD = Regex("""If (you|a player) would gain life, (?:you gain|that player gains) (twice that much life|no life) instead\.""")
    // dmr chunk 05: Overmaster (and fra's "The next spell you cast this turn can't be countered.")
    val NEXT_SPELL_CANT_BE_COUNTERED = Regex("""The next (?:(.+?) )?spell you cast this turn can't be countered\.""")
    // dmr chunk 05: Remedy
    val PREVENT_NEXT_DIVIDED = Regex("""Prevent the next (\d+) damage that would be dealt this turn to any number of targets, divided as you choose\.""")
    // dmr chunk 05: Forgotten Ancient
    val MOVE_ANY_NUMBER_ONTO_OTHERS = Regex("""Move any number of (\S+) counters from (.+?) onto other (\w+?)s\.""")
    // dmr chunk 05: Arcades Sabboth
    val EACH_GETS_AS_LONG_AS_NOT_ATTACKING = Regex("""Each (.+?) gets \+?(-?\d+)/\+?(-?\d+) as long as it's not attacking\.""")
    // dmr chunk 05: Valduk, Keeper of the Flame
    val FOR_EACH_ATTACHED_CREATE = Regex("""For each (Aura|Equipment) and (Aura|Equipment) attached to (.+?), create (an? .+)""")
    // dmr chunk 05: Spinal Embrace
    val SACRIFICE_IT_IF_YOU_DO = Regex("""(Sacrifice (?:it|that creature))\. If you do, (.+)""")
    val AND_GAIN_CONTROL_OF_IT = Regex("""(.+?) and gain control of it\.""")
    // dmr chunk 06: Decimate
    val DESTROY_TARGET_LIST = Regex("""(Destroy|Exile) (target [^,.]+(?:, target [^,.]+)*,? and target [^,.]+)\.""")
    // dmr chunk 06: Glory (after "Choose a color.")
    val GAIN_PROTECTION_FROM_CHOSEN_COLOR_EOT = Regex("""(.+?) gains? protection from the chosen color until end of turn\.""")
    // dmr chunk 06: Gerrard's Verdict
    val GAIN_LIFE_FOR_EACH_DISCARDED = Regex("""You gain (\d+) life for each (.+?) discarded this way\.""")
    // dmr chunk 06: Chainer, Dementia Master; Dralnu's Crusade
    // eld chunk 06a: also "under its owner's control" (Kenrith, the Returned King)
    val PUT_TARGET_FROM_A_GRAVEYARD = Regex("""Put target (.+?) from a graveyard onto the battlefield under (your|its owner's) control\.""")
    val IS_COLOR_AND_SUBTYPE_IN_ADDITION = Regex("""(That creature|It|All .+?) (?:is|are) (white|blue|black|red|green) and (?:is an?|are) ([A-Z]\w+?)s? in addition to (?:its|their) other creature types\.""")
    // dmr chunk 06: Life // Death
    // dom chunk 03: also creature types and keywords, and "until your next turn" ("all lands you control become 2/2 Elemental creatures with reach,
    // indestructible, and haste until your next turn", read from "Until your next turn, …")
    val BECOME_PT_CREATURES_UNTIL_EOT = Regex("""(?:All )?(.+?) become (\d+)/(\d+) ((?:[A-Z]\w+ )*)creatures(?: with ([a-z ,]+))? until (end of turn|your next turn)\.""")
    val STILL_LANDS = Regex("""They're still lands\.""")
    // dmr chunk 06: Umbilicus
    val RETURNS_A_PERMANENT_THEY_CONTROL = Regex("""(They|That player|Target player|Target opponent) returns? an? (.+?) they control to its owner's hand\.""")
    // dmr chunk 06: Congregate
    // m21 chunk 03b: also "Target opponent loses 2 life for each creature card in their graveyard."
    val PLAYER_GAINS_LIFE_FOR_EACH = Regex("""(Target player|Target opponent|Each player|Each opponent) (gains|loses) (\d+) life for each (.+)\.""")
    // dmr chunk 06: Crawlspace
    val NO_MORE_THAN_CAN_ATTACK_YOU = Regex("""No more than (\w+) creatures? can attack you each combat\.""")
    // dmr chunk 06: Sylvan Library
    val MAY_DRAW_ADDITIONAL_CHOOSE_DRAWN_PAY_LIFE_OR_TOP = Regex("""You may draw (\w+) additional cards?\. If you do, choose (\w+) cards in your hand drawn this turn\. """ +
        """For each of those cards, pay (\d+) life or put the card on top of your library\.""")
    // dmr chunk 07: a cycling trigger of any player's card (CR 702.29a)
    // akh chunk 01: also "you cycle or discard another card"
    val CYCLES_A_CARD = Regex("""(you|a player|an opponent) cycles?( or discards?)? (a|another) card""")
    // dmr chunk 07
    // war chunk 04: Dovin, Hand of Control: "Until your next turn, prevent all damage that would be dealt to and dealt by target permanent an opponent
    // controls." (reread as "… until your next turn.")
    val PREVENT_COMBAT_TO_AND_BY_THIS_TURN = Regex("""Prevent all (combat )?damage that would be dealt to and dealt by (that creature|it|this \w+|target .+?) (this turn|until your next turn)\.""")
    val TAKES_EXTRA_TURNS = Regex("""(?:(Target player|Target opponent) takes|Take) (an|\w+) extra turns? after this one\.""") // m21 chunk 02: Take
    val OTHER_THAN_SELF = Regex("""(\w+) an? (.+?) other than (this \w+)""")
    // zen chunk 01: "Search target player's library for up to three cards, exile them, then that player shuffles.", "that player's library" (Sadistic
    // Sacrament)
    val SEARCH_PLAYERS_LIBRARY_EXILE = Regex("""Search (target player|target opponent|that player)'s library for (up to )?(\w+) cards?""" +
        """(?: and exile (?:them|it)|(, exile (?:them|it), then that player shuffles))\.""")
    val MAY_PUT_FROM_HAND_SHARING_WITH_EACH_TAPPED = Regex("""You may put an? (.+?) from your hand that shares an? (creature type|color|card type) with each (?:creature|permanent) tapped this way onto the battlefield\.""")
    val EXTRA_TURN_THEN_AT_THAT_TURNS_END_STEP = Regex("""Take an extra turn after this one\. At the beginning of that turn's end step, (.+)""")
    fun property(word: String): arcanum.api.NumericProperty = when (word) {
        "mana value" -> arcanum.api.NumericProperty.ManaValue
        "power" -> arcanum.api.NumericProperty.Power
        else -> arcanum.api.NumericProperty.Toughness
    }

    /** "During combat": any step of the combat phase (CR 506.1). */
    val duringCombat: arcanum.api.Condition = arcanum.api.Condition.Or(listOf(arcanum.api.TurnStep.BeginningOfCombat, arcanum.api.TurnStep.DeclareAttackers,
        arcanum.api.TurnStep.DeclareBlockers, arcanum.api.TurnStep.CombatDamage, arcanum.api.TurnStep.EndOfCombat).map { arcanum.api.Condition.StepIs(it) })

    /** reaudit2: "during an opponent's turn" / "during each opponent's turn": the active player is an opponent, not merely "not your turn":
     * a turn that goes on after its player left the game has no active player (CR 800.4j), and a teammate isn't an opponent (CR 102.3). */
    val duringAnOpponentsTurn: arcanum.api.Condition = arcanum.api.Condition.PlayerMatches(arcanum.api.Players.Active, arcanum.api.PlayerFilter.Opponent)

    /** "The player with the most life": each player whose life total equals the greatest life total (CR 119.1). */
    // dmr fixes: Arboria
    val CANT_ATTACK_A_PLAYER_UNLESS_LAST_TURN = Regex("""(.+?) can't attack a player unless that player (.+) during their last turn\.""")
    private val CAST_A_SPELL = Regex("""cast an? (?:(.+?) )?spell""")
    private val PUT_ONTO_BATTLEFIELD = Regex("""put (an? .+?) onto the battlefield""")

    /** "that player cast a spell or put a nontoken permanent onto the battlefield during their last turn": each past action an
     * event of the player's last turn (CR 800.4i); a permanent entering is the player's it enters under the control of. */
    fun didDuringLastTurn(actions: String): arcanum.api.PlayerFilter? = actions.split(" or ").map { action ->
        CAST_A_SPELL.matchEntire(action)?.let { m ->
            val spell = m.groupValues[1].takeIf { it.isNotEmpty() }?.let { Filters.noun("$it spell") ?: return null } ?: arcanum.api.ObjectFilter.Any
            arcanum.api.EventPattern.Cast(spell, arcanum.api.PlayerFilter.Any)
        } ?: PUT_ONTO_BATTLEFIELD.matchEntire(action)?.let { m ->
            arcanum.api.EventPattern.ZoneChange(Filters.noun(m.groupValues[1].substringAfter(" ")) ?: return null, to = arcanum.api.Zone.Battlefield)
        } ?: return null
    }.map { arcanum.api.PlayerFilter.LastTurn(it) }.let { if (it.size == 1) it[0] else arcanum.api.PlayerFilter.Or(it) }

    val playersWithMostLife: arcanum.api.Players = arcanum.api.Players.Each(arcanum.api.PlayerFilter.Where(arcanum.api.Condition.Compare(
        arcanum.api.Value.LifeOf(arcanum.api.Players.Tested), arcanum.api.Comparison.Equal,
        arcanum.api.Value.GreatestFor(arcanum.api.Players.Each(arcanum.api.PlayerFilter.Any), arcanum.api.Value.LifeOf(arcanum.api.Players.Tested)))))
}
