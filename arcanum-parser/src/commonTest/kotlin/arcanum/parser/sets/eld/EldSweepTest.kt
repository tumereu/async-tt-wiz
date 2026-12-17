package arcanum.parser.sets.eld

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The ELD sweep's parser probes: siblings of the chunks' parser fixes. */
class EldSweepTest {
    private val chooseAnotherCreatureYouControl =
        Step.Choose(Choice.Objects(and(another, creature, you), n(1), n(1)), bind = "chosen", chooser = Players.You)

    // ---- an untargeted "a/another <noun>" is one object chosen as it resolves, never each of them (chunk 04a read it so as the object
    // of "deal damage"; its sibling is the subject of "gains/gets … until end of turn")

    // CR 608.2d: "another creature you control" gains flying: one creature, chosen as it resolves, not targeted
    @Test
    fun anotherCreatureGainsAKeywordIsOneChosenCreature() = card(name = "Gustwing Herald", cost = "{2}{W}", type = "Creature — Bird Soldier", pt = "2/2",
        text = "When this creature enters, another creature you control gains flying until end of turn.",
    ) parsesTo abilities(
        triggered(entersSelf,
            chooseAnotherCreatureYouControl,
            gains(Objects.Bound("chosen"), Keyword.Flying),
        ),
    )

    // CR 608.2d: the same with a power and toughness bonus
    @Test
    fun anotherCreatureGetsABonusIsOneChosenCreature() = card(name = "Rallying Squire", cost = "{1}{W}", type = "Creature — Human Knight", pt = "2/1",
        text = "When this creature enters, another creature you control gets +2/+2 until end of turn.",
    ) parsesTo abilities(
        triggered(entersSelf,
            chooseAnotherCreatureYouControl,
            pump(Objects.Bound("chosen"), 2, 2),
        ),
    )
}
