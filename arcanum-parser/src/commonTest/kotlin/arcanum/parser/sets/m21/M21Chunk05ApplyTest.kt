package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

class M21Chunk05ApplyTest {
    // CR 702.2 deathtouch/702.15 lifelink, 608.2d (a choice made as it resolves)
    @Test
    fun alchemistsGift() = card(name = "Witch's Boon", cost = "{B}", type = "Instant",
        text = "Target creature gets +1/+1 and gains your choice of deathtouch or lifelink until end of turn. (Any amount of damage a creature with deathtouch deals to a creature is enough to destroy it. Damage dealt by a creature with lifelink also causes its controller to gain that much life.)") parsesTo abilities(
        spell(pump(target("creature"), 1, 1),
            Step.Choose(Choice.Option(listOf("deathtouch", "lifelink")), bind = "keyword", chooser = Players.You),
            ifThen(Condition.Chose("keyword", "deathtouch"), gains(target("creature"), Keyword.Deathtouch),
                otherwise = listOf(gains(target("creature"), Keyword.Lifelink))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 508.1m, 611.2a
    @Test
    fun boltHound() = card(name = "Ember Pup", cost = "{2}{R}", type = "Creature — Elemental Dog", pt = "2/2",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            Whenever this creature attacks, other creatures you control get +1/+0 until end of turn.
        """) parsesTo abilities(
        Keyword.Haste,
        triggered(attacksSelf, pump(Objects.Each(and(another, creatureYouControl)), 1, 0)),
    )

    // CR 603.1, 611.2a
    @Test
    fun bonePitBrute() = card(name = "Cairn Pit Brute", cost = "{4}{R}{R}", type = "Creature — Cyclops", pt = "4/5",
        text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            When this creature enters, target creature gets +4/+0 until end of turn.
        """) parsesTo abilities(
        Keyword.Menace,
        triggered(entersSelf, pump(target("creature"), 4, 0), targets = listOf(slot("creature", creature))),
    )

    // CR 121.1 (drawing), 603.2
    @Test
    fun burlfistOak() = card(name = "Thornoak Elder", cost = "{2}{G}{G}", type = "Creature — Treefolk", pt = "2/3",
        text = "Whenever you draw a card, this creature gets +2/+2 until end of turn.") parsesTo abilities(
        triggered(on(EventPattern.Draw(PlayerFilter.You)), pump(Objects.Self, 2, 2)),
    )

    // CR 120.2b (noncombat damage), 702.4 (double strike), 603.2
    @Test
    fun chandrasPyreling() = card(name = "Cinder Imp", cost = "{1}{R}", type = "Creature — Elemental Lizard", pt = "1/3",
        text = "Whenever a source you control deals noncombat damage to an opponent, this creature gets +1/+0 and gains double strike until end of turn. (It deals both first-strike and regular combat damage.)") parsesTo abilities(
        triggered(on(EventPattern.Damage(you, RecipientFilter(players = PlayerFilter.Opponent), combat = false)),
            pump(Objects.Self, 1, 0, has(Keyword.DoubleStrike))),
    )

    // CR 702.19 trample, 611.2c
    @Test
    fun crashThrough() = card(name = "Sprint Ahead", cost = "{R}", type = "Sorcery",
        text = """
            Creatures you control gain trample until end of turn. (Each of those creatures can deal excess combat damage to the player or planeswalker it's attacking.)
            Draw a card.
        """) parsesTo abilities(
        spell(gains(Objects.Each(creatureYouControl), Keyword.Trample), draw(1)),
    )

    // CR 603.1, 611.2a
    @Test
    fun daybreakCharger() = card(name = "Dawn Colt", cost = "{1}{W}", type = "Creature — Unicorn", pt = "3/1",
        text = "When this creature enters, target creature gets +2/+0 until end of turn.") parsesTo abilities(
        triggered(entersSelf, pump(target("creature"), 2, 0), targets = listOf(slot("creature", creature))),
    )

    // CR 611.2a, 608.2c
    @Test
    fun defiantStrike() = card(name = "Swift Jab", cost = "{W}", type = "Instant",
        text = """
            Target creature gets +1/+0 until end of turn.
            Draw a card.
        """) parsesTo abilities(
        spell(pump(target("creature"), 1, 0), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 603.2, 701.21a (sacrifice), 608.2c (if you do), 500.1
    @Test
    fun direFleetWarmonger() = card(name = "Corsair Warlord", cost = "{1}{B}{R}", type = "Creature — Orc Pirate", pt = "3/3",
        text = "At the beginning of combat on your turn, you may sacrifice another creature. If you do, this creature gets +2/+2 and gains trample until end of turn. (It can deal excess combat damage to the player or planeswalker it's attacking.)") parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn,
            Step.Pay(cost(sacrificeA(and(another, creature))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), pump(Objects.Self, 2, 2, has(Keyword.Trample)))),
    )

    // CR 606.4 loyalty costs, 114.1 (emblem), 701.23 (search), 122.1 (loyalty counters)
    @Test
    fun garrukUnleashed() = card(name = "Garruk, Wild Warden", cost = "{2}{G}{G}", type = "Legendary Planeswalker — Garruk", loyalty = "4",
        text = """
            [+1]: Up to one target creature gets +3/+3 and gains trample until end of turn.
            [−2]: Create a 3/3 green Beast creature token. Then if an opponent controls more creatures than you, put a loyalty counter on Garruk.
            [−7]: You get an emblem with "At the beginning of your end step, you may search your library for a creature card, put it onto the battlefield, then shuffle."
        """) parsesTo abilities(
        loyalty(1, pump(target("creature"), 3, 3, has(Keyword.Trample)), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-2, create(creatureToken("Beast", listOf(Color.Green), 3, 3)),
            ifThen(Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Compare(
                count(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Tested)))), Comparison.Greater, count(creatureYouControl))))), atLeast = 1),
                counters(Objects.Self, 1, CounterKind.Loyalty))),
        loyalty(-7, doing(Effect.CreateEmblem(listOf(
            triggered(stepBegins(TurnStep.End, PlayerFilter.You),
                Step.May(listOf(search(creature), move(Objects.Bound("found"), Zone.Battlefield), shuffle), player = Players.You))), Players.You))),
    )

    // CR 702.11 hexproof, 702.12 indestructible
    @Test
    fun heroicIntervention() = card(name = "Shelter Surge", cost = "{1}{G}", type = "Instant",
        text = "Permanents you control gain hexproof and indestructible until end of turn.") parsesTo abilities(
        spell(gains(Objects.Each(and(permanentFilter, you)), Keyword.Hexproof, Keyword.Indestructible)),
    )

    // CR 702.9 flying, 603.2 (nth draw each turn)
    @Test
    fun mysticSkyfish() = card(name = "Tidal Darter", cost = "{2}{U}", type = "Creature — Fish", pt = "3/1",
        text = "Whenever you draw your second card each turn, this creature gains flying until end of turn.") parsesTo abilities(
        triggered(drawSecondCard, gains(Objects.Self, Keyword.Flying)),
    )

    // CR 603.4 (intervening if), 702.2
    @Test
    fun ornerDilophosaur() = card(name = "Gnarled Raptor", cost = "{3}{G}", type = "Creature — Dinosaur", pt = "2/2",
        text = """
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
            Whenever this creature attacks, if you control a creature with power 4 or greater, this creature gets +2/+2 until end of turn.
        """) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(attacksSelf, pump(Objects.Self, 2, 2), interveningIf = Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), 1)),
    )

    // CR 702.11 hexproof
    @Test
    fun rangersGuile() = card(name = "Hunter's Shroud", cost = "{G}", type = "Instant",
        text = "Target creature you control gets +1/+1 and gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)") parsesTo abilities(
        spell(pump(target("creature"), 1, 1, has(Keyword.Hexproof)), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 602.2 (sacrifice is a cost), 702.12
    @Test
    fun selflessSavior() = card(name = "Devoted Hound", cost = "{W}", type = "Creature — Dog", pt = "1/1",
        text = "Sacrifice this creature: Another target creature you control gains indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy it.)") parsesTo abilities(
        activated(cost(sacrificeSelf), gains(target("creature"), Keyword.Indestructible),
            targets = listOf(slot("creature", and(another, creatureYouControl)))),
    )

    // CR 509.1b, 603.7a (delayed triggered ability lasting the turn), 120.2
    @Test
    fun subiraTulzidiCaravanner() = card(name = "Nomad Sentinel", cost = "{2}{R}", type = "Legendary Creature — Human Shaman", pt = "2/3",
        text = """
            Haste
            {1}: Another target creature with power 2 or less can't be blocked this turn.
            {1}{R}, {T}, Discard your hand: Until end of turn, whenever a creature you control with power 2 or less deals combat damage to a player, draw a card.
        """) parsesTo abilities(
        Keyword.Haste,
        activated(cost(mana("{1}")), untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked),
            targets = listOf(slot("creature", and(another, creature, power(Comparison.AtMost, 2))))),
        activated(cost(mana("{1}{R}"), tap, CostPart.Discard(CostObjects.These(Objects.Each(ObjectFilter.And(listOf(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))))))),
            doing(Effect.CreateDelayedTrigger(
                on(EventPattern.Damage(and(creature, you, power(Comparison.AtMost, 2)), RecipientFilter(players = PlayerFilter.Any), combat = true)),
                Instructions(steps = listOf(draw(1))), duration = Duration.EndOfTurn, repeats = true))),
    )

    // CR 108.4, 110.2, 611.2b (control until end of turn), 702.10 haste, 106.1b (mana of one colour)
    @Test
    fun traitorousGreed() = card(name = "Hostile Bargain", cost = "{3}{R}", type = "Sorcery",
        text = "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn. Add two mana of any one color. (The creature can attack and {T} this turn.)") parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)), untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste), add(anyOneColor(2)),
            targets = listOf(slot("creature", creature))),
    )
}
