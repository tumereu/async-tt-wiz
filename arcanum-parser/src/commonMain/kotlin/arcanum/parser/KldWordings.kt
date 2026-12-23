package arcanum.parser

/** KLD (Kaladesh) wordings, read by the kld rules in [Sentences]. */
internal object Kld {
    // kld chunk 01: Cultivator of Blades, "you may have other attacking creatures get +X/+X until end of turn" (a group's change, if its
    // controller chooses it as the ability resolves, CR 608.2d)
    val YOU_MAY_HAVE_GROUP_GET_OR_GAIN = Regex("""[Yy]ou may have (.+?) (get|gain) (.+)\.""")
    /** A subject that names a target, a single object or a player, not a group ("target creature", "it", "that player"). */
    val NOT_A_GROUP = Regex("""\btarget\b|^(?:it|them|that|this|those|these|enchanted|equipped|each|an?|up to)\b""")
}
