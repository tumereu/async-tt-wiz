package arcanum.parser

/** Regular expressions of Theros Beyond Death (thb) wordings read in [Sentences]. */
internal object Thb {
    // thb chunk 01: Heliod's Punishment: 'Enchanted creature can't attack or block. It loses all abilities and has "{T}: Remove a task counter from
    // Heliod's Punishment. Then if it has no task counters on it, destroy Heliod's Punishment."'
    val ATTACHED_CANT_THEN_LOSES_ABILITIES_HAS_QUOTED = Regex("""(?:Enchanted|Equipped) creature (can't .+?)\. It loses all abilities and has "(.+)"""")
    // thb chunk 01: the same ability: "Remove a task counter from Heliod's Punishment. Then if it has no task counters on it, destroy Heliod's
    // Punishment." (the Aura that grants it, [Objects.Granter]: "it" is the object last named)
    val REMOVE_COUNTER_THEN_IF_NONE_DESTROY = Regex("""Remove an? (\S+) counter from (.+?)\. Then if it has no (\S+) counters on it, destroy (.+?)\.""")
    // thb chunk 02: Kroxa: "each opponent who didn't discard a nonland card this way loses 3 life." (after "each opponent discards a card, then")
    val EACH_OPPONENT_WHO_DIDNT_DISCARD_LOSES_LIFE = Regex("""[Ee]ach opponent who didn't discard an? (.+?) this way loses (\d+) life\.""")
    // thb chunk 02: Pharika's Spawn: "This creature escapes with two +1/+1 counters on it. When it enters this way, each opponent sacrifices a non-Gorgon creature of their choice."
    val ESCAPES_WITH_THEN_WHEN_ENTERS_THIS_WAY = Regex("""(.+? escapes with \S+ \S+ counters? on it\.) When it enters this way, (.+)""")
    // thb chunk 02: Polukranos: "Polukranos enters with six +1/+1 counters on it. It escapes with twelve +1/+1 counters on it instead."
    val ENTERS_WITH_ESCAPES_WITH_INSTEAD = Regex("""(.+? enters with \S+ \S+ counters? on it\.) It escapes with (\S+ \S+ counters? on it) instead\.""")
    // thb chunk 02: Polukranos: "prevent that damage and remove that many +1/+1 counters from it" (the tail of the prevention shield)
    val REMOVE_THAT_MANY_COUNTERS_FROM_IT = Regex("""remove that many (\S+) counters from it""")
    // thb chunk 03: Medomai's Prophecy: "When you cast a spell with the chosen name for the first time this turn, draw two cards."
    val WHEN_CAST_CHOSEN_NAME_FIRST_TIME = Regex("""When you cast a spell with the chosen name for the first time this turn, (.+)""")
    // thb chunk 03: Inspire Awe: "Prevent all combat damage that would be dealt this turn except combat damage that would be dealt by enchanted creatures and enchantment creatures."
    val PREVENT_COMBAT_DAMAGE_EXCEPT_BY = Regex("""Prevent all combat damage that would be dealt this turn except combat damage that would be dealt by (.+)\.""")
    // thb chunk 04: Protean Thaumaturge: "you may have this creature become a copy of another target creature, except it has this ability."
    val MAY_BECOME_COPY_OF_ANOTHER_TARGET_EXCEPT = Regex("""[Yy]ou may have (.+?) become a copy of another target (\w+), except it (has .+)\.""")
}
