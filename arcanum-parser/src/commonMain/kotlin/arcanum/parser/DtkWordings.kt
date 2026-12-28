package arcanum.parser

/** Regular expressions of Dragons of Tarkir (dtk) wordings read in [Sentences]. */
internal object Dtk {
    // dtk chunk 01: "you may return this card from your graveyard to the battlefield face up or face down." (Deathmist Raptor)
    val RETURN_SELF_FACE_UP_OR_DOWN = Regex("""[Rr]eturn (.+?) from your graveyard to the battlefield face up or face down\.""")
    // dtk chunk 03: "Each player's life total becomes the number of creatures they control." (Shaman of Forgotten Ways)
    val EACH_PLAYERS_LIFE_BECOMES_NUMBER = Regex("""[Ee]ach (player|opponent)'s life total becomes (?:equal to )?the number of (.+?) (?:they control|that player controls)\.""")
}
