package arcanum.parser.sets.frf

import arcanum.api.Keyword
import arcanum.api.Objects
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** FRF sweep: "that creature" after one creature token was created is that token (CR 608.2c), where no other creature was named. */
class FrfSweepTest {
    private val made = Objects.Bound("token")

    // CR 608.2c, 111.1: not the creature whose own trigger made the token
    @Test
    fun theTokenIsThatCreature() = card(name = "Bannerfield Captain", cost = "{2}{W}", type = "Creature — Human Soldier", pt = "2/2",
        text = "When this creature enters, create a 1/1 white Soldier creature token. That creature gains haste until end of turn.",
    ) parsesTo abilities(triggered(entersSelf, create(soldier, bind = "token"), gains(made, Keyword.Haste)))

    // CR 608.2c: in a spell
    @Test
    fun theTokenASpellMakesIsThatCreature() = card(name = "Bannerfield Muster", cost = "{W}", type = "Sorcery",
        text = "Create a 1/1 white Soldier creature token. That creature gains haste until end of turn.",
    ) parsesTo abilities(spell(create(soldier, bind = "token"), gains(made, Keyword.Haste)))
}
