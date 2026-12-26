package arcanum.parser.sets.vcube

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.DamageOccurrence
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** VCUBE chunk 08: utility lands and equipment. */
class VcubeChunk08LandsAndEquipmentTest {
    private val charge = CounterKind.Named("charge")
    private val everyHand = Objects.Each(inZone(Zone.Hand))
    private val everyone = Players.Each(PlayerFilter.Any)

    /** "[cost]: Until end of turn, this land becomes a [power]/[toughness] [colors] Elemental creature ... It's still a land." (CR 205.1b, 613.1) */
    private fun becomesElemental(power: Int, toughness: Int, a: Color, b: Color, vararg more: Mechanic): Step = untilEndOfTurn(Objects.Self,
        Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
        Mechanic.SetColors(listOf(ColorRef.Literal(a), ColorRef.Literal(b))),
        Mechanic.SetPowerToughness(n(power), n(toughness)), *more)

    // CR 115.1, 400.3: any player's legendary creature, to its owner's hand
    @Test
    fun hallspireKeep() = card(
        name = "Hallspire Keep",
        cost = null,
        type = "Legendary Land",
        text = """
            {T}: Add {W}.
            {T}: Return target legendary creature to its owner's hand.
        """,
    ) parsesTo abilities(
        addOne("{W}"),
        activated(cost(tap), move(target("creature"), Zone.Hand), targets = listOf(slot("creature", and(legendary, creature)))),
    )

    // CR 205.1b: still a land
    @Test
    fun skywardRampart() = card(
        name = "Skyward Rampart",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {W} or {U}.
            {3}{W}{U}: Until end of turn, this land becomes a 4/4 white and blue Elemental creature with flying and vigilance. It's still a land.
        """,
    ) parsesTo abilities(
        entersTapped,
        addEither("W", "U"),
        activated(cost(mana("{3}{W}{U}")), becomesElemental(4, 4, Color.White, Color.Blue, has(Keyword.Flying, Keyword.Vigilance))),
    )

    // CR 205.1b, 509.1b
    @Test
    fun seepingBrinepool() = card(
        name = "Seeping Brinepool",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {U} or {B}.
            {1}{U}{B}: Until end of turn, this land becomes a 3/2 blue and black Elemental creature. It's still a land. It can't be blocked this turn.
        """,
    ) parsesTo abilities(
        entersTapped,
        addEither("U", "B"),
        activated(cost(mana("{1}{U}{B}")), becomesElemental(3, 2, Color.Blue, Color.Black), untilEndOfTurn(Objects.Self, Mechanic.CantBeBlocked)),
    )

    // CR 702.75a, 607.2a: the card its hideaway exiled; "a library": any player's; "twenty or fewer" = not twenty-one or more
    @Test
    fun brineshellAtoll() = card(
        name = "Brineshell Atoll",
        cost = null,
        type = "Land",
        text = """
            Hideaway 4 (When this land enters, look at the top four cards of your library, exile one face down, then put the rest on the bottom in a random order.)
            This land enters tapped.
            {T}: Add {U}.
            {U}, {T}: You may play the exiled card without paying its mana cost if a library has twenty or fewer cards in it.
        """,
    ) parsesTo abilities(
        Keyword.Hideaway(4),
        entersTapped,
        addOne("{U}"),
        activated(cost(mana("{U}"), tap), ifThen(
            Condition.PlayerExists(PlayerFilter.Where(Condition.Not(Condition.Exists(
                and(inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested))), atLeast = 21))), atLeast = 1),
            Step.May(listOf(doing(Effect.Cast(Objects.LinkedTo(Keyword.Hideaway.Kind), PlayKind.Play, withoutPaying = true, caster = Players.You))), Players.You))),
    )

    // CR 702.26, 113.6m (the last ability works in the hand)
    @Test
    fun phasegateOfVeyra() = card(
        name = "Phasegate of Veyra",
        cost = null,
        type = "Land — Gate",
        text = """
            When this land enters, up to one target creature phases out.
            {T}: Add {C}.
            {1}, {T}: Add one mana of any color.
            {4}: Put this card from your hand onto the battlefield.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.PhaseOut(target("creature"))), targets = listOf(slot("creature", creature, min = 0))),
        tapForColorless,
        activated(cost(mana("{1}"), tap), add(ManaKind.Choose(n(1)))),
        activated(cost(mana("{4}")), move(Objects.Self, Zone.Battlefield), functionsIn = listOf(Zone.Hand)),
    )

    // CR 305.6, 305.7
    @Test
    fun tombOfTheMireKing() = card(
        name = "Tomb of the Mire King",
        cost = null,
        type = "Legendary Land",
        text = "Each land is a Swamp in addition to its other land types.",
    ) parsesTo abilities(
        static(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Swamp")))), affects = Objects.Each(land)),
    )

    // CR 702.10, 702.18a
    @Test
    fun quicksilverBoots() = card(
        name = "Quicksilver Boots",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has haste and shroud. (It can't be the target of spells or abilities.)
            Equip {0}
        """,
    ) parsesTo abilities(
        static(has(Keyword.Haste, Keyword.Shroud), affects = equippedCreature),
        equip("{0}"),
    )

    // CR 510.2, 603.2c: once each time the creature deals combat damage, to however many objects and players at once
    @Test
    fun osamusWarFan() = card(
        name = "Osamu's War Fan",
        cost = "{2}",
        type = "Legendary Artifact — Equipment",
        text = """
            Whenever equipped creature deals combat damage, put two charge counters on Osamu's War Fan.
            Remove a charge counter from Osamu's War Fan: Choose one —
            • Equipped creature gets +2/+2 until end of turn.
            • Target creature gets -1/-1 until end of turn.
            • You gain 2 life.
            Equip {2}
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(ObjectFilter.Is(equippedCreature), arcanum.api.RecipientFilter(), combat = true, per = DamageOccurrence.Source)),
            counters(Objects.Self, 2, charge)),
        Ability.Activated(cost(CostPart.RemoveCounters(charge, n(1), from = CostObjects.Self)), Instructions(modes = modes(
            mode(pump(equippedCreature, 2, 2)),
            mode(pump(target("creature"), -1, -1), targets = listOf(slot("creature", creature))),
            mode(gainLife(2)),
        )), anyTime),
        equip("{2}"),
    )

    // CR 508.1, 301.5
    @Test
    fun gleamglassMonocle() = card(
        name = "Gleamglass Monocle",
        cost = "{1}{W}",
        type = "Artifact — Equipment",
        text = """
            For Mirrodin! (When this Equipment enters, create a 2/2 red Rebel creature token, then attach this to it.)
            Whenever equipped creature and at least one other creature attack, draw a card.
            Equip {1}{W}
        """,
    ) parsesTo abilities(
        Keyword.ForMirrodin,
        triggered(on(EventPattern.Attack(ObjectFilter.Is(equippedCreature), withOthers = 1)), draw(1)),
        equip("{1}{W}"),
    )

    // CR 608.2c, 105.2: two of the cards milled by the last repetition share a color
    @Test
    fun millwheelSlab() {
        val milled = Objects.Bound("milled")
        card(
            name = "Millwheel Slab",
            cost = "{1}",
            type = "Artifact",
            text = "{3}, {T}: Target player mills two cards. If two cards that share a color were milled this way, repeat this process.",
        ) parsesTo abilities(
            activated(cost(mana("{3}"), tap),
                Step.RepeatWhile(listOf(mill(2, Players.Target("player"), postBind = "milled")),
                    Condition.ObjectMatches(Objects.Where(milled, ObjectFilter.Shares(SharedQuality.Color, milled)), ObjectFilter.Any)),
                targets = listOf(targetPlayer)),
        )
    }

    // CR 115.4, 111.4
    @Test
    fun golemExtruder() = card(
        name = "Golem Extruder",
        cost = "{1}{R}",
        type = "Artifact",
        text = """
            When this artifact enters, it deals 2 damage to any target.
            {2}, {T}, Sacrifice another artifact: Create a 3/3 colorless Golem artifact creature token.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, damage(2, toAny), targets = listOf(anyTarget)),
        activated(cost(mana("{2}"), tap, sacrificeA(and(another, artifact))),
            create(creatureToken("Golem", emptyList(), 3, 3, types = listOf(CardType.Artifact, CardType.Creature)))),
    )

    // CR 202.3, 115.1
    @Test
    fun leoninScrapfinder() = card(
        name = "Leonin Scrapfinder",
        cost = "{3}{W}",
        type = "Creature — Cat Soldier",
        pt = "2/4",
        text = "{1}{W}: Return target artifact card with mana value 1 or less from your graveyard to your hand.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{W}")), move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(artifact, manaValue(Comparison.AtMost, 1))))),
    )

    // CR 406.3 (face down, looked at by nobody), 603.7c (the cards this ability exiled), 101.4, 608.2f (every player at once)
    @Test
    fun jarOfRecollection() = card(
        name = "Jar of Recollection",
        cost = "{5}",
        type = "Artifact",
        text = "{T}, Sacrifice this artifact: Each player exiles all cards from their hand face down and draws seven cards. At the beginning of the next end step, each player discards their hand and returns to their hand each card they exiled this way.",
    ) parsesTo abilities(
        activated(cost(tap, sacrificeSelf),
            doing(Effect.Move(everyHand, Destination(Zone.Exile, faceDown = true), postBind = "exiled")),
            draw(7, everyone),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(
                doing(Effect.Discard(everyone, objects = everyHand, count = n(1), filter = ObjectFilter.Any)),
                move(Objects.Where(Objects.Bound("exiled"), inZone(Zone.Exile)), Zone.Hand)))))),
    )
}
