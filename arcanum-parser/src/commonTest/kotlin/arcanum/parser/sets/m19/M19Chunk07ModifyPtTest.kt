package arcanum.parser.sets.m19

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Chunk 07 of M19: static power/toughness changes (conditional ones and lords). */
class M19Chunk07ModifyPtTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private fun lord(subtype: String) = static(pt(1, 1), affects = Objects.Each(and(another, sub(subtype), you)))

    // CR 611.3a (a static ability that depends on a condition), 613.4c (+2/+0), 613.1f + 702.9 (flying): one ability, both parts on one condition
    @Test
    fun aerialEngineer() = card(
        name = "Cogwing Aeronaut", cost = "{2}{W}{U}", type = "Creature — Human Artificer", pt = "2/4",
        text = "As long as you control an artifact, this creature gets +2/+0 and has flying.",
    ) parsesTo abilities(
        static(pt(2, 0), has(Keyword.Flying), condition = Condition.Exists(and(artifact, you), atLeast = 1)),
    )

    // CR 702.15 (lifelink), 611.3a, 613.4c, 205.3j (Ajani is a planeswalker type)
    @Test
    fun courtCleric() = card(
        name = "Palace Acolyte", cost = "{W}", type = "Creature — Human Cleric", pt = "1/1",
        text = """
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            This creature gets +1/+1 as long as you control an Ajani planeswalker.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        static(pt(1, 1), condition = Condition.Exists(and(sub("Ajani"), planeswalker, you), atLeast = 1)),
    )

    // CR 613.4c, 613.1f, 702.2 (deathtouch); audit: one static ability over both groups, so a creature in both (a Skeleton Zombie) is
    // affected once (CR 604.2, 611.3a)
    @Test
    fun deathBaron() = card(
        name = "Marrow Viscount", cost = "{1}{B}{B}", type = "Creature — Zombie Wizard", pt = "2/2",
        text = "Skeletons you control and other Zombies you control get +1/+1 and have deathtouch. (Any amount of damage they deal to a creature is enough to destroy it.)",
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Deathtouch), affects = Objects.Each(or(and(sub("Skeleton"), you), and(another, sub("Zombie"), you)))),
    )

    // CR 613.4c (other Elves), 201.2 (a card named), 701.23a (search), 701.24a (shuffle)
    @Test
    fun elvishClancaller() = card(
        name = "Sylvan Kinhorn", cost = "{G}{G}", type = "Creature — Elf Druid", pt = "1/1",
        text = """
            Other Elves you control get +1/+1.
            {4}{G}{G}, {T}: Search your library for a card named Sylvan Kinhorn, put it onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        lord("Elf"),
        activated(cost(mana("{4}{G}{G}"), tap), search(ObjectFilter.Named("Sylvan Kinhorn")), move(Objects.Bound("found"), Zone.Battlefield), shuffle),
    )

    // CR 611.3a, 613.4c, 105.2 (a blue creature)
    @Test
    fun gearsmithGuardian() = card(
        name = "Tidewrought Sentinel", cost = "{5}", type = "Artifact Creature — Construct", pt = "3/5",
        text = "This creature gets +2/+0 as long as you control a blue creature.",
    ) parsesTo abilities(
        static(pt(2, 0), condition = Condition.Exists(and(ObjectFilter.OfColor(Color.Blue), creature, you), atLeast = 1)),
    )

    // CR 611.3a, 613.4c
    @Test
    fun gearsmithProdigy() = card(
        name = "Brasswire Novice", cost = "{U}", type = "Creature — Human Artificer", pt = "1/2",
        text = "This creature gets +1/+0 as long as you control an artifact.",
    ) parsesTo abilities(
        static(pt(1, 0), condition = Condition.Exists(and(artifact, you), atLeast = 1)),
    )

    // CR 613.4c, 602.2 + 118.3 (sacrifice a Goblin as a cost), 701.8a (destroy)
    @Test
    fun goblinTrashmaster() = card(
        name = "Goblin Scrapboss", cost = "{2}{R}{R}", type = "Creature — Goblin Warrior", pt = "3/3",
        text = """
            Other Goblins you control get +1/+1.
            Sacrifice a Goblin: Destroy target artifact.
        """,
    ) parsesTo abilities(
        lord("Goblin"),
        activated(cost(sacrificeA(sub("Goblin"))), destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
    )

    // CR 611.3a, 613.4c (+1/+0 only while it's attacking, CR 506.4)
    @Test
    fun graspingScoundrel() = card(
        name = "Clutching Rogue", cost = "{B}", type = "Creature — Human Pirate", pt = "1/1",
        text = "This creature gets +1/+0 as long as it's attacking.",
    ) parsesTo abilities(
        static(pt(1, 0), condition = Condition.ObjectMatches(Objects.Self, attacking)),
    )

    // CR 702.9 (flying), 613.4c (other Spirits)
    @Test
    fun supremePhantom() = card(
        name = "Paramount Wraith", cost = "{1}{U}", type = "Creature — Spirit", pt = "1/3",
        text = """
            Flying
            Other Spirits you control get +1/+1.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        lord("Spirit"),
    )

    // CR 613.4c (other Knights), 611.2c (the Knights affected are locked in as it resolves), 702.4 (double strike)
    @Test
    fun valiantKnight() = card(
        name = "Stalwart Banneret", cost = "{3}{W}", type = "Creature — Human Knight", pt = "3/4",
        text = """
            Other Knights you control get +1/+1.
            {3}{W}{W}: Knights you control gain double strike until end of turn.
        """,
    ) parsesTo abilities(
        lord("Knight"),
        activated(manaCost("{3}{W}{W}"), gains(Objects.Each(and(sub("Knight"), you)), Keyword.DoubleStrike)),
    )
}
