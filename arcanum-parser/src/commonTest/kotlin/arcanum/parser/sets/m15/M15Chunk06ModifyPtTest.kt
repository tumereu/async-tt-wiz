package arcanum.parser.sets.m15

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2015 chunk 06: static power and toughness bonuses, for a kind of creature or as long as you control something. The cards are invented, with
 * the real cards' oracle text. */
class M15Chunk06ModifyPtTest {
    private fun ofColor(color: Color): ObjectFilter = ObjectFilter.OfColor(color)
    /** "This creature gets +1/+1 as long as you control a [landType]." */
    private fun biggerWith(landType: String): Ability = static(pt(1, 1), condition = Condition.Exists(and(sub(landType), you), atLeast = 1))
    private val creatureTarget = listOf(slot("creature", creature))

    /** "Other [color] creatures you control get +1/+1." and "[activation], {T}: Another target [color] creature you control gains [keyword] until end of
     * turn." (CR 613.4c, 602.5a) */
    private fun exemplar(color: Color, activation: String, keyword: Keyword) = abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, ofColor(color), creature, you))),
        activated(cost(mana(activation), tap), gains(target("creature"), keyword),
            targets = listOf(slot("creature", and(another, ofColor(color), creature, you)))),
    )

    // CR 613.4c
    @Test
    fun wyrmkilnAltar() = card(
        name = "Wyrmkiln Altar",
        cost = "{3}{R}",
        type = "Enchantment",
        text = "Dragon creatures you control get +3/+3.",
    ) parsesTo abilities(
        static(pt(3, 3), affects = Objects.Each(and(sub("Dragon"), creature, you))),
    )

    // CR 611.3a, 205.3i (Island is a land type)
    @Test
    fun fearlessCanalMarshal() = card(
        name = "Fearless Canal Marshal",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "2/1",
        text = """
            This creature gets +1/+1 as long as you control an Island.
            {3}{U}: Tap target creature.
        """,
    ) parsesTo abilities(
        biggerWith("Island"),
        activated(manaCost("{3}{U}"), tapIt(target("creature")), targets = creatureTarget),
    )

    // CR 611.3a, 702.15
    @Test
    fun mirefenLeech() = card(
        name = "Mirefen Leech",
        cost = "{2}{U}",
        type = "Creature — Leech",
        pt = "1/3",
        text = """
            This creature gets +1/+1 as long as you control a Swamp.
            {1}{B}: Target creature gains lifelink until end of turn. (Damage dealt by the creature also causes its controller to gain that much life.)
        """,
    ) parsesTo abilities(
        biggerWith("Swamp"),
        activated(manaCost("{1}{B}"), gains(target("creature"), Keyword.Lifelink), targets = creatureTarget),
    )

    // CR 611.3a, 702.19
    @Test
    fun kethrunApeChief() = card(
        name = "Kethrun Ape Chief",
        cost = "{3}{R}",
        type = "Creature — Ape",
        pt = "3/3",
        text = """
            This creature gets +1/+1 as long as you control a Forest.
            {4}{G}: Target creature gets +2/+2 and gains trample until end of turn. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(
        biggerWith("Forest"),
        activated(manaCost("{4}{G}"), pump(target("creature"), 2, 2, has(Keyword.Trample)), targets = creatureTarget),
    )

    // CR 611.3a, 115.4 (any target)
    @Test
    fun emberduskGiant() = card(
        name = "Emberdusk Giant",
        cost = "{4}{B}",
        type = "Creature — Zombie Giant",
        pt = "4/3",
        text = """
            This creature gets +1/+1 as long as you control a Mountain.
            {4}{R}: This creature deals 2 damage to any target.
        """,
    ) parsesTo abilities(
        biggerWith("Mountain"),
        activated(manaCost("{4}{R}"), damage(2, toAny), targets = listOf(anyTarget)),
    )

    @Test
    fun exemplarOfEndlessGroves() = card(
        name = "Exemplar of Endless Groves",
        cost = "{3}{G}",
        type = "Creature — Human Druid",
        pt = "2/2",
        text = """
            Other green creatures you control get +1/+1.
            {G}, {T}: Another target green creature you control gains trample until end of turn. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo exemplar(Color.Green, "{G}", Keyword.Trample)

    @Test
    fun exemplarOfBurningScorn() = card(
        name = "Exemplar of Burning Scorn",
        cost = "{3}{R}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = """
            Other red creatures you control get +1/+1.
            {R}, {T}: Another target red creature you control gains haste until end of turn. (It can attack and {T} this turn.)
        """,
    ) parsesTo exemplar(Color.Red, "{R}", Keyword.Haste)

    @Test
    fun exemplarOfDriftingFogs() = card(
        name = "Exemplar of Drifting Fogs",
        cost = "{3}{U}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = """
            Other blue creatures you control get +1/+1.
            {U}, {T}: Another target blue creature you control gains flying until end of turn.
        """,
    ) parsesTo exemplar(Color.Blue, "{U}", Keyword.Flying)

    @Test
    fun exemplarOfFirstLight() = card(
        name = "Exemplar of First Light",
        cost = "{3}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = """
            Other white creatures you control get +1/+1.
            {W}, {T}: Another target white creature you control gains vigilance until end of turn. (Attacking doesn't cause it to tap.)
        """,
    ) parsesTo exemplar(Color.White, "{W}", Keyword.Vigilance)

    @Test
    fun exemplarOfBrokenTombs() = card(
        name = "Exemplar of Broken Tombs",
        cost = "{3}{B}",
        type = "Creature — Skeleton Warrior",
        pt = "2/2",
        text = """
            Other black creatures you control get +1/+1.
            {2}{B}, {T}: Another target black creature you control gains deathtouch until end of turn. (Any amount of damage it deals to a creature is enough to destroy it.)
        """,
    ) parsesTo exemplar(Color.Black, "{2}{B}", Keyword.Deathtouch)

    // CR 611.3a, 613.1f, 613.4c: both parts on the one condition
    @Test
    fun junkheapCur() = card(
        name = "Junkheap Cur",
        cost = "{3}{R}",
        type = "Creature — Dog",
        pt = "3/3",
        text = "As long as you control an artifact, this creature gets +2/+0 and has trample. (It can deal excess combat damage to the player or planeswalker it's attacking.)",
    ) parsesTo abilities(
        static(pt(2, 0), has(Keyword.Trample), condition = Condition.Exists(and(artifact, you), atLeast = 1)),
    )

    // CR 611.3a, 611.2c
    @Test
    fun dawnbladeSprig() = card(
        name = "Dawnblade Sprig",
        cost = "{G}",
        type = "Creature — Elf Warrior",
        pt = "1/1",
        text = """
            This creature gets +1/+1 as long as you control a Plains.
            {4}{W}: Creatures you control get +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        biggerWith("Plains"),
        activated(manaCost("{4}{W}"), pump(Objects.Each(creatureYouControl), 1, 1)),
    )
}
