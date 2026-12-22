package arcanum.parser

/** Regular expressions of War of the Spark (war) wordings read in [Sentences]. */
internal object War {
    // war chunk 01: Widespread Brutality: "Amass Zombies 2, then the Army you amassed deals damage equal to its power to each non-Army
    // creature.": both phrases name the Army the amass instruction chose (CR 701.47c)
    val THE_AMASSED_ARMY = Regex("""[Tt]he (?:amassed Army|Army you amassed)""")
    // war chunk 02: Roalesk, Apex Hybrid: "proliferate, then proliferate again." (the same instruction twice)
    val THEN_AGAIN = Regex("""(.+), then (.+) again\.""")
    // war chunk 03: Mizzium Tank: "this Vehicle becomes an artifact creature and gets +1/+1 until end of turn." (both until end of turn)
    val BECOMES_ARTIFACT_CREATURE_AND_UNTIL_EOT = Regex("""(.+?) becomes an artifact creature and (gets .+?) until end of turn\.""")
    // war chunk 03: Domri, Anarch of Bolas: "Creature spells you cast this turn can't be countered."
    val SPELLS_YOU_CAST_THIS_TURN_CANT_BE_COUNTERED = Regex("""(.+? spells) you cast this turn can't be countered\.""")
    // war chunk 03: Ashiok, Dream Render: "Spells and abilities your opponents control can't cause their controller to search their library."
    val OPPONENTS_CANT_CAUSE_OWN_SEARCH = Regex("""Spells and abilities your opponents control can't cause their controller to search their library\.""")
    // war chunk 03: Bolas's Citadel: "You may play lands and cast spells from the top of your library. If you cast a spell this way, pay life
    // equal to its mana value rather than pay its mana cost."
    val CAST_THIS_WAY_PAY_LIFE = Regex("""(.+?\.) If you cast a spell this way, pay life equal to its mana value rather than pay its mana cost\.""")
    // war chunk 03: Nahiri, Storm of Stone: "During your turn, creatures you control have first strike and equip abilities you activate cost {1}
    // less to activate." (two static abilities under one condition)
    val DURING_YOUR_TURN_TWO = Regex("""During your turn, (.+ and .+)\.""")
    // war chunk 03: Teferi's Time Twist: "If it enters as a creature, it enters with an additional +1/+1 counter on it."
    val IF_IT_ENTERS_AS_WITH_ADDITIONAL = Regex("""If it enters as an? (.+?), it enters with (an|\w+) additional (\S+) counters? on it\.""")
}
