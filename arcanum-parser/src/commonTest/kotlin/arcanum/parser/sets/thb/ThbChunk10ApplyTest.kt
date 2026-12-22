package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** Chunk 10: until-end-of-turn pumps, protection and keyword grants (devotion amounts, spell-targets triggers, sacrifice costs, "each other"
 * creatures). The invented names carry the oracle text of the real cards. */
class ThbChunk10ApplyTest {
    private fun devotion(color: Color): Value = Value.Devotion(listOf(color), Players.You)
    private val targetsSelf = youCast(ObjectFilter.Targets(objects = Objects.Self))

    // CR 702.16 (protection), 105.1 (a color of your choice), 602.2 (sacrifice as a cost), 611.2c
    @Test
    fun lifesBountySprite() = card(
        name = "Bountiful Sprite",
        cost = "{W}",
        type = "Enchantment Creature — Nymph",
        pt = "1/1",
        text = """
            Lifelink
            {1}, Sacrifice this creature: Target creature or enchantment you control gains protection from the color of your choice until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        activated(cost(mana("{1}"), sacrificeSelf),
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            gains(target("permanent"), Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))),
            targets = listOf(slot("permanent", and(or(creature, enchantment), you)))),
    )

    // CR 700.5 (devotion), 608.2h (counted as it resolves), 107.1b
    @Test
    fun blightBreathBeast() = card(
        name = "Gloomgasp Beast",
        cost = "{4}{B}{B}",
        type = "Creature — Beast",
        pt = "3/2",
        text = "When this creature enters, target creature an opponent controls gets -X/-X until end of turn, where X is your devotion to black. (Each {B} in the mana costs of permanents you control counts toward your devotion to black.)",
    ) parsesTo abilities(
        whenThisEnters(
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(devotion(Color.Black), -1), Value.Times(devotion(Color.Black), -1))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 700.5, 107.1b: only the power is lowered
    @Test
    fun songOfTheLowerTide() = card(
        name = "Wavesong Sprite",
        cost = "{1}{U}",
        type = "Creature — Siren",
        pt = "1/3",
        text = """
            Flash
            Flying
            When this creature enters, target creature an opponent controls gets -X/-0 until end of turn, where X is your devotion to blue. (Each {U} in the mana costs of permanents you control counts toward your devotion to blue.)
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        whenThisEnters(
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(devotion(Color.Blue), -1), n(0))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 121.1 (drawing), 603.2, 702.11 (hexproof), 602.2 (discard as a cost), 701.21 (tap)
    @Test
    fun skyDreamer() = card(
        name = "Twilight Wyrmling Sphinx",
        cost = "{2}{W}{W}{U}{U}",
        type = "Creature — Sphinx",
        pt = "3/5",
        text = """
            Flying, lifelink
            Whenever you draw a card, this creature gets +1/+0 until end of turn.
            Whenever this creature attacks, draw a card.
            Discard a card: This creature gains hexproof until end of turn. Tap it.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Lifelink,
        triggered(on(EventPattern.Draw(PlayerFilter.You)), pump(Objects.Self, 1, 0)),
        triggered(attacksSelf, draw(1)),
        activated(cost(discardACard), gains(Objects.Self, Keyword.Hexproof), tapIt(Objects.Self)),
    )

    // CR 702.17 (reach), 611.2c
    @Test
    fun strengthOfTheHerd() = card(
        name = "Herd Surge",
        cost = "{1}{G}",
        type = "Instant",
        text = "Target creature gets +3/+3 and gains reach until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 3, has(Keyword.Reach)), targets = listOf(slot("creature", creature))),
    )

    // CR 508.1 (attacks), 603.2, 611.2c: "it" is the attacking creature
    @Test
    fun gloryKeepers() = card(
        name = "Glory Keepers",
        cost = "{3}{W}",
        type = "Enchantment Creature — Human Cleric",
        pt = "3/4",
        text = "Whenever another creature you control attacks, it gets +0/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(and(another, creature, you))), pump(Objects.EventObject(EventRole.Object), 0, 1)),
    )

    // CR 601.2c, 603.2 (a cast trigger on a spell that targets this creature), 611.2c
    @Test
    fun heroOfTheArena() = card(
        name = "Hero of the Arena",
        cost = "{2}{R}",
        type = "Creature — Human Soldier",
        pt = "3/2",
        text = "Whenever you cast a spell that targets this creature, creatures you control get +1/+0 until end of turn.",
    ) parsesTo abilities(
        triggered(targetsSelf, pump(Objects.Each(creatureYouControl), 1, 0)),
    )

    @Test
    fun heroOfTheDen() = card(
        name = "Hero of the Den",
        cost = "{1}{W}",
        type = "Creature — Cat Soldier",
        pt = "2/2",
        text = "Whenever you cast a spell that targets this creature, creatures you control get +1/+0 until end of turn.",
    ) parsesTo abilities(
        triggered(targetsSelf, pump(Objects.Each(creatureYouControl), 1, 0)),
    )

    @Test
    fun heroOfTheGales() = card(
        name = "Hero of the Gales",
        cost = "{3}{W}",
        type = "Creature — Human Soldier",
        pt = "1/4",
        text = """
            Flying
            Whenever you cast a spell that targets this creature, creatures you control get +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(targetsSelf, pump(Objects.Each(creatureYouControl), 1, 0)),
    )

    // CR 700.5, 608.2h, 611.2c
    @Test
    fun vineDesign() = card(
        name = "Verdant Design",
        cost = "{5}{G}",
        type = "Sorcery",
        text = "Creatures you control get +X/+X until end of turn, where X is your devotion to green. (Each {G} in the mana costs of permanents you control counts toward your devotion to green.)",
    ) parsesTo abilities(
        spell(untilEndOfTurn(Objects.Each(creatureYouControl),
            Mechanic.ModifyPowerToughness(devotion(Color.Green), devotion(Color.Green)))),
    )

    // CR 700.5, 611.2c
    @Test
    fun huntmasterOfTheGlade() = card(
        name = "Glade Huntmaster",
        cost = "{3}{G}",
        type = "Creature — Centaur Shaman",
        pt = "4/3",
        text = "When this creature enters, target creature you control gets +X/+0 until end of turn, where X is your devotion to green. (Each {G} in the mana costs of permanents you control counts toward your devotion to green.)",
    ) parsesTo abilities(
        whenThisEnters(
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(devotion(Color.Green), n(0))),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 611.2c: "each other creature you control" excludes the target
    @Test
    fun rallyTactics() = card(
        name = "Rank Tactics",
        cost = "{1}{W}",
        type = "Instant",
        text = "Target creature you control gets +2/+1 until end of turn. Each other creature you control gets +1/+1 until end of turn.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 1),
            pump(Objects.Each(and(not(ObjectFilter.Is(target("creature"))), creatureYouControl)), 1, 1),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 702.12 (indestructible), 611.2c
    @Test
    fun scarredBerserker() = card(
        name = "Scarred Berserker",
        cost = "{4}{B}",
        type = "Creature — Minotaur Berserker",
        pt = "5/4",
        text = "When this creature enters, target creature you control gets +1/+0 and gains indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it.)",
    ) parsesTo abilities(
        whenThisEnters(pump(target("creature"), 1, 0, has(Keyword.Indestructible)), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 602.2 (sacrifice as a cost), 702.110 (menace), 611.2c
    @Test
    fun skophosCaptain() = card(
        name = "Horned Warleader",
        cost = "{4}{R}",
        type = "Creature — Minotaur Warrior",
        pt = "4/5",
        text = "{R}, Sacrifice another creature or an enchantment: This creature gets +1/+0 and gains menace until end of turn. (It can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        // reaudit: "another" belongs to "creature" only, "an enchantment" has its own article (CR 608.2c)
        activated(cost(mana("{R}"), sacrificeA(or(and(another, creature), enchantment))), pump(Objects.Self, 1, 0, has(Keyword.Menace))),
    )

    // CR 701.21 (sacrifice), 603.2: any permanent you sacrifice; 702.7 (first strike)
    @Test
    fun priestOfTheMaze() = card(
        name = "Maze-Priest of Horns",
        cost = "{B}{R}",
        type = "Creature — Minotaur Shaman",
        pt = "2/2",
        text = """
            Whenever you sacrifice a permanent, this creature gets +2/+0 until end of turn.
            {2}, Sacrifice another creature or an enchantment: This creature gains first strike until end of turn.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Sacrifice(you)), pump(Objects.Self, 2, 0)),
        // reaudit: "another" belongs to "creature" only (CR 608.2c)
        activated(cost(mana("{2}"), sacrificeA(or(and(another, creature), enchantment))), gains(Objects.Self, Keyword.FirstStrike)),
    )

    // CR 603.2 + 603.4 (intervening if), 507.1 (each combat), 702.19 (trample)
    @Test
    fun stampedeLeader() = card(
        name = "Stampede Leader",
        cost = "{2}{R}",
        type = "Creature — Satyr",
        pt = "2/3",
        text = """
            Trample
            At the beginning of each combat, if you control a creature with power 4 or greater, this creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(stepBegins(TurnStep.BeginningOfCombat, PlayerFilter.Any), pump(Objects.Self, 1, 1),
            interveningIf = Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), 1)),
    )

    // CR 702.15 (lifelink), 702.20 (vigilance), 611.2c
    @Test
    fun maneOfTheSky() = card(
        name = "Sunmane Steed",
        cost = "{3}{W}",
        type = "Creature — Pegasus",
        pt = "2/3",
        text = """
            Flying
            {1}{W}: This creature gains vigilance and lifelink until end of turn. (Attacking doesn't cause it to tap. Damage dealt by it also causes you to gain that much life.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{1}{W}")), gains(Objects.Self, Keyword.Vigilance, Keyword.Lifelink)),
    )
}
