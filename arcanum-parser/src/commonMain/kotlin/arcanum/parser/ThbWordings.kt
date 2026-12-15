package arcanum.parser

/** Regular expressions of Theros Beyond Death (thb) wordings read in [Sentences]. */
internal object Thb {
    // thb chunk 01: Heliod's Punishment: 'Enchanted creature can't attack or block. It loses all abilities and has "{T}: Remove a task counter from
    // Heliod's Punishment. Then if it has no task counters on it, destroy Heliod's Punishment."'
    val ATTACHED_CANT_THEN_LOSES_ABILITIES_HAS_QUOTED = Regex("""(?:Enchanted|Equipped) creature (can't .+?)\. It loses all abilities and has "(.+)"""")
    // thb chunk 01: the same ability: "Remove a task counter from Heliod's Punishment. Then if it has no task counters on it, destroy Heliod's
    // Punishment." (the Aura that grants it, [Objects.Granter]: "it" is the object last named)
    val REMOVE_COUNTER_THEN_IF_NONE_DESTROY = Regex("""Remove an? (\S+) counter from (.+?)\. Then if it has no (\S+) counters on it, destroy (.+?)\.""")
}
