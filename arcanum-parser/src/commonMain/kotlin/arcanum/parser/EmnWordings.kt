package arcanum.parser

/** EMN (Eldritch Moon) wordings, read by the emn rules in [Sentences] and [IsdPhrases]. */
internal object Emn {
    // emn chunk 02: Slayer's Cleaver, "Equipped creature gets +3/+1 and must be blocked by an Eldrazi if able." (CR 509.1c)
    val MUST_BE_BLOCKED = Regex("""must be blocked(?: by (an? .+))? if able""")
    // emn chunk 02: "As long as equipped creature is attacking, it has first strike and must be blocked by a Dalek if able."
    val AS_LONG_AS_EQUIPPED_CREATURE_ATTACKS = Regex("""As long as equipped creature is attacking, it (.+)\.""")
    // emn chunk 02: Thirsting Axe, "if equipped creature didn't deal combat damage to a creature this turn" (CR 120.2a)
    val DIDNT_DEAL_DAMAGE_THIS_TURN = Regex("""(.+?) didn't deal (combat |noncombat |)damage(?: to (an? .+?))? this turn""")
    // emn chunk 02: Nephalia Academy, "If a spell or ability an opponent controls causes you to discard a card, you may reveal that card and put it on top
    // of your library instead of putting it anywhere else." (CR 614.1a, 701.9c)
    val OPPONENT_CAUSES_DISCARD_ONTO_LIBRARY = Regex("""If a spell or ability an opponent controls causes you to discard an? (.*?)card, (you may )?reveal that card and put it on (top|the bottom) of your library instead of putting it anywhere else\.""")

    // emn chunk 03: Identity Thief, "This creature becomes a copy of that creature until end of turn."; Permeating Mass, "That creature becomes a copy of
    // this creature." (CR 611.2a, 707.2)
    val BECOMES_COPY_OF = Regex("""(.+?) becomes a copy of (.+?)( until end of turn)?\.""")
    // emn chunk 03: Assembled Alphas, "… deals 3 damage to that creature and 3 damage to that creature's controller." (CR 608.2f)
    val DEALS_DAMAGE_TO_THAT_AND_ITS_CONTROLLER = Regex("""(.+?) deals (\d+) damage to (that creature|that permanent) and (\d+) damage to (?:that creature's|that permanent's|its) controller\.""")
    // emn chunk 03: Ride Down, "Creatures that were blocked by that creature this combat gain trample until end of turn." (CR 509.1g)
    val BLOCKED_BY_THAT_CREATURE_GAIN = Regex("""([A-Z][a-z]+(?: [a-z' ]+?)?) that were blocked by that creature this (combat|turn) gain ([a-z, ]+) until end of turn\.""")
    // emn chunk 03: Prying Questions, "Target opponent … puts a card from their hand on top of their library."
    val PLAYER_PUTS_FROM_HAND_ON_LIBRARY = Regex("""(Target opponent|Target player|[Tt]hat player) puts a card from their hand on (top|the bottom) of their library\.""")
    // emn chunk 03: Emrakul's Evangel, "for each creature sacrificed this way" (CR 601.2h, 608.2h)
    val FOR_EACH_SACRIFICED_THIS_WAY = Regex("""for each (\w+) sacrificed this way""")
    val SACRIFICED_THIS_WAY = Regex("""(\w+) sacrificed this way""")
    // emn sweep: "if it" of a condition about the object the sentence before names (Sentences.itsOfTheTargetBefore)
    val IF_IT = Regex("""\b[Ii]f it(?:'s| is| isn't| was| wasn't| has| had| doesn't have| didn't have)\b""")
    // emn sweep: a condition whose subject is "it" (Sentences.itsOfTheTriggerObject): "if it has flying", or the condition of an "if" alone
    val CONDITION_ON_IT = Regex("""(?:^|\b[Ii]f )it(?:'s| is| isn't| was| wasn't| has| had| doesn't have| didn't have)\b""")
    // emn fixes: how "it" was cast (Sentences.howTheTargetBeforeWasCast): "if it was kicked", "for each time it was kicked", "if it wasn't cast"
    val HOW_IT_WAS_CAST = Regex("""\bit (?:was|wasn't) (kicked|cast)\b""")
    val KICKER_LINE = Regex("""(?m)^\s*(?:Kicker|Multikicker)\b""")
}
