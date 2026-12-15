package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The M21 sweep's parser probes: siblings of the chunks' parser fixes. */
class M21SweepTest {
    private fun colored(color: Color) = ObjectFilter.OfColor(ColorRef.Literal(color))

    // CR 105.2, 601.2f: a leading colour and the words after a plural noun describe each card type of the "or" list (chunk 02 read it before
    // "cards"): green creature spells you cast and green artifact spells you cast, never an ability or an opponent's spell
    @Test
    fun aColorBeforeAnOrListOfSpellsYouCast() = card(name = "Verdant Workshop", cost = "{1}{G}", type = "Enchantment",
        text = "Green creature or artifact spells you cast cost {1} less to cast.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(
            and(
                or(
                    and(colored(Color.Green), creature, spellFilter),
                    and(colored(Color.Green), artifact, spellFilter),
                ),
                you,
            ),
            CostChange.Less(ManaCost.parse("{1}")!!, n(1)),
        )),
    )

    // CR 105.2, 601.2f: the same before "spells your opponents cast"
    @Test
    fun aColorBeforeAnOrListOfSpellsOpponentsCast() = card(name = "Emberlash Tollkeeper", cost = "{1}{R}", type = "Creature — Human Wizard", pt = "2/2",
        text = "Red instant or sorcery spells your opponents cast cost {1} more to cast.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(
            and(
                or(
                    and(colored(Color.Red), instant, spellFilter),
                    and(colored(Color.Red), sorcery, spellFilter),
                ),
                opponents,
            ),
            CostChange.More(ManaCost.parse("{1}")!!, n(1)),
        )),
    )
}
