package arcanum.parser.sets.hou

import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Hour of Devastation chunk 08: effects that last until end of turn: keywords for an attacking Zombie, for another attacker or for all your
 * creatures, power and toughness from an ability, a spell or a Zombie entering, a pumped creature that then deals damage, an artifact becoming a
 * copy of a permanent, a planeswalker, and a sorcery that comes back from the graveyard. */
class HouChunk08ApplyTest {
    private val attackingZombie = slot("Zombie", and(attacking, sub("Zombie")))

    // ---- Keywords until end of turn

    // CR 506.4, 508.1k (an attacking creature), 702.12b
    @Test
    fun accursedHorde() = card(
        name = "Blighted Throng",
        cost = "{3}{B}",
        type = "Creature — Zombie",
        pt = "3/3",
        text = """
            {1}{B}: Target attacking Zombie gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it. If its toughness is 0 or less, it still dies.)
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{B}")), gains(target("Zombie"), Keyword.Indestructible), targets = listOf(attackingZombie)),
    )

    // CR 702.15b, 702.2b: two abilities, each with its own target
    @Test
    fun unravelingMummy() = card(
        name = "Fraying Mummy",
        cost = "{1}{W}{B}",
        type = "Creature — Zombie",
        pt = "2/3",
        text = """
            {1}{W}: Target attacking Zombie gains lifelink until end of turn.
            {1}{B}: Target attacking Zombie gains deathtouch until end of turn.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{W}")), gains(target("Zombie"), Keyword.Lifelink), targets = listOf(attackingZombie)),
        activated(cost(mana("{1}{B}")), gains(target("Zombie"), Keyword.Deathtouch), targets = listOf(attackingZombie)),
    )

    // CR 508.3a, 702.9
    @Test
    fun aerialGuide() = card(
        name = "Skylane Drake",
        cost = "{2}{U}",
        type = "Creature — Drake",
        pt = "2/2",
        text = """
            Flying
            Whenever this creature attacks, another target attacking creature gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, gains(target("creature"), Keyword.Flying), targets = listOf(slot("creature", and(another, attacking, creature)))),
    )

    // CR 611.2c (the creatures as it resolves), 608.2c (both lines are one spell ability, in order)
    @Test
    fun crashThrough() = card(
        name = "Barrel Onward",
        cost = "{R}",
        type = "Sorcery",
        text = """
            Creatures you control gain trample until end of turn. (Each of those creatures can deal excess combat damage to the player or planeswalker it's attacking.)
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(gains(Objects.Each(creatureYouControl), Keyword.Trample), draw(1)),
    )

    // ---- Power and toughness until end of turn

    // CR 602.1a (the discard is part of the cost), 613.4c
    @Test
    fun burningFistMinotaur() = card(
        name = "Cinder-Knuckle Minotaur",
        cost = "{1}{R}",
        type = "Creature — Minotaur Wizard",
        pt = "2/1",
        text = """
            First strike
            {1}{R}, Discard a card: This creature gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        activated(cost(mana("{1}{R}"), discardACard), pump(Objects.Self, 2, 0)),
    )

    // CR 613.4c
    @Test
    fun devoteeOfStrength() = card(
        name = "Acolyte of Brawn",
        cost = "{2}{G}",
        type = "Creature — Snake Wizard",
        pt = "3/2",
        text = "{4}{G}: Target creature gets +2/+2 until end of turn.",
    ) parsesTo abilities(
        activated(cost(mana("{4}{G}")), pump(target("creature"), 2, 2), targets = listOf(slot("creature", creature))),
    )

    // CR 613.4c, 702.17
    @Test
    fun giftOfStrength() = card(
        name = "Boon of Brawn",
        cost = "{1}{G}",
        type = "Instant",
        text = "Target creature gets +3/+3 and gains reach until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 3, has(Keyword.Reach)), targets = listOf(slot("creature", creature))),
    )

    // CR 603.6a, 613.4c: another Zombie, under your control
    @Test
    fun mummyParamount() = card(
        name = "Embalmed Champion",
        cost = "{1}{W}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = "Whenever another Zombie you control enters, this creature gets +1/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(enters(and(another, sub("Zombie"), you)), pump(Objects.Self, 1, 1)),
    )

    // CR 113.6m (the second ability works in the graveyard only), 118.12 ("if you do")
    @Test
    fun unconventionalTactics() = card(
        name = "Unorthodox Maneuvers",
        cost = "{2}{W}",
        type = "Sorcery",
        text = """
            Target creature gets +3/+3 and gains flying until end of turn.
            Whenever a Zombie you control enters, you may pay {W}. If you do, return this card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 3, has(Keyword.Flying)), targets = listOf(slot("creature", creature))),
        triggered(enters(and(sub("Zombie"), you)), Step.Pay(cost(mana("{W}")), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(move(Objects.Self, Zone.Hand))), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 608.2c, 120.3: the pumped creature is the source of the damage, its power read as the damage is dealt
    @Test
    fun ambuscade() = card(
        name = "Thicket Waylaying",
        cost = "{2}{G}",
        type = "Instant",
        text = "Target creature you control gets +1/+0 until end of turn. It deals damage equal to its power to target creature an opponent controls.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 1, 0),
            damage(Value.Of(NumericProperty.Power, target("creature"), Combine.Single), toObjects(target("creature an opponent controls")),
                source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl), slot("creature an opponent controls", creatureOpponentControls))),
    )

    // ---- A copy, a planeswalker

    // CR 707.2, 611.2a: one target of any of the four types
    @Test
    fun mirageMirror() = card(
        name = "Heathaze Glass",
        cost = "{3}",
        type = "Artifact",
        text = "{2}: This artifact becomes a copy of target artifact, creature, enchantment, or land until end of turn.",
    ) parsesTo abilities(
        activated(cost(mana("{2}")), untilEndOfTurn(Objects.Self, Mechanic.CopyOf(target("permanent"))),
            targets = listOf(slot("permanent", or(artifact, creature, enchantment, land)))),
    )

    // CR 606.4, 115.6 (up to one target), 601.2d (divided, at least 1 each), 701.23 (a creature and/or planeswalker card is either one)
    @Test
    fun samutTheTested() = card(
        name = "Tamsin, the Proven",
        cost = "{2}{R}{G}",
        type = "Legendary Planeswalker — Samut",
        loyalty = "4",
        text = """
            [+1]: Up to one target creature gains double strike until end of turn.
            [−2]: Tamsin deals 2 damage divided as you choose among one or two targets.
            [−7]: Search your library for up to two creature and/or planeswalker cards, put them onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        loyalty(1, gains(target("creature"), Keyword.DoubleStrike), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-2, damage(Value.DividedShare, toAny), targets = listOf(anyTarget.copy(max = n(2), divided = n(2)))),
        loyalty(-7, search(or(creature, planeswalker), max = 2), move(Objects.Bound("found"), Zone.Battlefield), shuffle),
    )
}
