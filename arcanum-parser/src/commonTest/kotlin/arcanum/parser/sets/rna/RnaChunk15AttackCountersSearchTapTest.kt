package arcanum.parser.sets.rna

import arcanum.api.CardType
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 15: must attack, a counter and an untap, a reflexive damage after an upkeep sacrifice, Gate and mana-value searches,
 * tapping, a dying creature's triggers twice, and an attack untap. */
class RnaChunk15AttackCountersSearchTapTest {
    private val opponentOrPlaneswalker = TargetSlot("opponent or planeswalker", TargetKind.Either(
        ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Opponent),
        min = Value.Fixed(1), max = Value.Fixed(1))
    private val thopter: TokenSpec = creatureToken("Thopter", emptyList(), 1, 1, abilities = listOf(Keyword.Flying),
        types = listOf(CardType.Artifact, CardType.Creature))

    // CR 508.1d: a requirement to attack each combat if able
    @Test
    fun rubblebeltRecluse() = card(
        name = "Cragmaw Lumberer",
        cost = "{4}{R}",
        type = "Creature — Ogre Berserker",
        pt = "6/5",
        text = "This creature attacks each combat if able.",
    ) parsesTo abilities(
        static(Mechanic.MustAttack()),
    )

    // CR 122.1 (counters), 701.26b (untap); CR 608.2b: "that creature" is the same target
    @Test
    fun stonyStrength() = card(
        name = "Granite Vigor",
        cost = "{G}",
        type = "Instant",
        text = "Put a +1/+1 counter on target creature you control. Untap that creature.",
    ) parsesTo abilities(
        spell(
            counters(target("creature")),
            untapIt(target("creature")),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 603.12: "When you do" is a reflexive trigger, put on the stack only if the creature was sacrificed; its target is chosen then
    // CR 503.1a (upkeep trigger), 702.10 (haste)
    @Test
    fun firebladeArtist() = card(
        name = "Ashbrand Artisan",
        cost = "{B}{R}",
        type = "Creature — Human Shaman",
        pt = "2/2",
        text = """
            Haste
            At the beginning of your upkeep, you may sacrifice a creature. When you do, this creature deals 2 damage to target opponent or planeswalker.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(
            stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Pay(Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(creature, count = n(1))))), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(
                reflexive(damage(2, Recipients(target = "opponent or planeswalker")), targets = listOf(opponentOrPlaneswalker)),
            )),
        ),
    )

    // CR 701.23a (search), 701.20a (reveal), 205.3i (Gate is a land type), 205.4a (basic)
    @Test
    fun openTheGates() = card(
        name = "Gatefinder's Path",
        cost = "{G}",
        type = "Sorcery",
        text = "Search your library for a basic land card or Gate card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(
            search(or(basicLand(), sub("Gate")), reveal = true),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle,
        ),
    )

    // CR 608.2h: the sacrificed creature's mana value as it last existed; CR 602.5d (sorcery timing), 118.3 (sacrifice as a cost)
    @Test
    fun primeSpeakerVannifar() = card(
        name = "Speaker Ilvessa, Ooze Sage",
        cost = "{2}{G}{U}",
        type = "Legendary Creature — Elf Ooze Wizard",
        pt = "2/4",
        text = "{T}, Sacrifice another creature: Search your library for a creature card with mana value equal to 1 plus the sacrificed creature's mana value, put that card onto the battlefield, then shuffle. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(
            cost(tap, CostPart.Sacrifice(CostObjects.Choose(and(another, creature), count = n(1)), preBind = "sacrificed")),
            search(and(creature, ObjectFilter.ManaValue(Comparison.Equal, Value.Sum(listOf(n(1),
                Value.Of(NumericProperty.ManaValue, Objects.Bound("sacrificed"), arcanum.api.Combine.Single)))))),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle,
            rules = asSorcery,
        ),
    )

    // CR 709.1 (split card, two halves); CR 701.26a (tap); CR 119.1 and 608.2h: the creatures counted as Deploy resolves, its new Thopters included
    @Test
    fun deposeDeploy() = cardFaces(
        Layout.Split,
        card(name = "Unseat", cost = "{1}{W/U}", type = "Instant", text = """
            Tap target creature.
            Draw a card.
        """) to abilities(
            spell(tapIt(target("creature")), draw(1), targets = listOf(slot("creature", creature))),
        ),
        card(name = "Unfurl", cost = "{2}{W}{U}", type = "Instant",
            text = "Create two 1/1 colorless Thopter artifact creature tokens with flying, then you gain 1 life for each creature you control.") to abilities(
            spell(
                create(thopter, count = n(2)),
                doing(Effect.GainLife(Players.You, count(creatureYouControl))),
            ),
        ),
    )

    // CR 602.2 (activated abilities), 701.26a (tap), 120.3 (damage to an opponent or a planeswalker)
    @Test
    fun syndicateGuildmage() = card(
        name = "Cabal Guildwarden",
        cost = "{W}{B}",
        type = "Creature — Human Cleric",
        pt = "2/2",
        text = """
            {1}{W}, {T}: Tap target creature with power 4 or greater.
            {4}{B}, {T}: This creature deals 2 damage to target opponent or planeswalker.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}{W}"), tap), tapIt(target("creature")),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
        activated(cost(mana("{4}{B}"), tap), damage(2, Recipients(target = "opponent or planeswalker")), targets = listOf(opponentOrPlaneswalker)),
    )

    // CR 603.2d: a creature dying (CR 700.4) causing a trigger of your permanent makes it trigger an additional time;
    // CR 613.1f (ability-adding effects on creature tokens you control), 702.20 (vigilance), 702.15 (lifelink)
    @Test
    fun teysaKarlov() = card(
        name = "Velka Marrow, Advisor",
        cost = "{2}{W}{B}",
        type = "Legendary Creature — Human Advisor",
        pt = "2/4",
        text = """
            If a creature dying causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.
            Creature tokens you control have vigilance and lifelink.
        """,
    ) parsesTo abilities(
        static(Mechanic.TriggersAdditionalTime(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard), and(permanentFilter, you))),
        static(has(Keyword.Vigilance, Keyword.Lifelink), affects = Objects.Each(and(creature, token, you))),
    )

    // CR 508.1m (attack trigger), 701.26b (untap), 115.1d (a triggered ability's target; "another" excludes this creature)
    @Test
    fun tenthDistrictVeteran() = card(
        name = "Ward District Sentry",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "2/3",
        text = """
            Vigilance
            Whenever this creature attacks, untap another target creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(attacksSelf, untapIt(target("creature")), targets = listOf(slot("creature", and(another, creature, you)))),
    )
}
