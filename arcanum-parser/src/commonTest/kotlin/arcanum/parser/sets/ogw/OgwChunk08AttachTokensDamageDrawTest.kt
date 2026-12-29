package arcanum.parser.sets.ogw

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Recipients
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * OGW chunk 08: attaching an Equipment for {0}, spells that can't be countered, Ally tokens, an X/X token, a planeswalker's discard and redraw,
 * additional loyalty, damage to an opponent or planeswalker, "your second spell each turn", destroying by mana value or power in combat, and
 * drawing up to seven as a spell is cast. The Sphinx that can't be countered reads as FdnChunk10aGetHaveTest's.
 */
class OgwChunk08AttachTokensDamageDrawTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val x = Value.Announced("X")

    /** "Whenever you cast your second spell each turn" */
    private val castSecondSpell: Trigger = Trigger.On(listOf(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You)), nthThisTurn = 2)

    // CR 701.3a (attach), 602.5d (only as a sorcery)
    @Test
    fun bridgegateTitheTaker() = card(
        name = "Bridgegate Tithe-Taker",
        cost = "{2}{R}",
        type = "Creature — Ogre Warrior",
        pt = "3/2",
        text = "{0}: Attach target Equipment you control to this creature. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(mana("{0}")), doing(Effect.Attach(target("Equipment"), toObjects(Objects.Self))),
            targets = listOf(slot("Equipment", and(equipment, you))), rules = asSorcery),
    )

    // CR 101.2, 701.6a, 702.9
    @Test
    fun weepingCaldera() = card(
        name = "Weeping Caldera",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            This spell can't be countered.
            Weeping Caldera deals 5 damage to target creature with flying.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        spell(damage(5, toObjects(target("creature"))), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying))))),
    )

    // CR 111.4: both subtypes, and the name made of them
    @Test
    fun swornReliefColumn() = card(
        name = "Sworn Relief Column",
        cost = "{3}{W}",
        type = "Sorcery",
        text = "Create two 2/2 white Knight Ally creature tokens.",
    ) parsesTo abilities(
        spell(create(creatureToken("Knight Ally", listOf(Color.White), 2, 2), count = n(2))),
    )

    // CR 603.7a ("them" are the two tokens); 701.9a, 608.2c (every card in the hand is discarded, "that many" the cards discarded); 107.3a, 606.4
    // (X is the loyalty removed)
    @Test
    fun igniaBlazecaller() = card(
        name = "Ignia, Blazecaller",
        cost = "{4}{R}{R}",
        type = "Legendary Planeswalker — Chandra",
        loyalty = "4",
        text = """
            [+1]: Create two 3/1 red Elemental creature tokens with haste. Exile them at the beginning of the next end step.
            [0]: Discard all the cards in your hand, then draw that many cards plus one.
            [−X]: Ignia deals X damage to each creature.
        """,
    ) parsesTo abilities(
        loyalty(1,
            create(creatureToken("Elemental", listOf(Color.Red), 3, 1, abilities = listOf(Keyword.Haste)), count = n(2), bind = "tokens"),
            delayed(nextEndStep, move(Objects.Bound("tokens"), Zone.Exile))),
        loyalty(0,
            doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any,
                objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You)))), postBind = "discarded")),
            doing(Effect.Draw(Players.You, Value.Sum(listOf(Value.Count(Objects.Bound("discarded")), n(1)))))),
        Ability.Activated(
            Cost(listOf(CostPart.Loyalty(Value.Times(x, -1)))),
            Instructions(steps = listOf(damage(x, toObjects(Objects.Each(creature)))), announced = listOf("X")),
            anyTime,
        ),
    )

    // CR 111.4, 122.1a, 107.3c (X is the lands you control as the ability resolves)
    // CR 107.3i, 608.2h: one X, counted once: what it counts is named before the first instruction with it
    @Test
    fun sylvennaVoiceOfTheGrove() = card(
        name = "Sylvenna, Voice of the Grove",
        cost = "{1}{G}{G}",
        type = "Legendary Planeswalker — Nissa",
        loyalty = "3",
        text = """
            [+1]: Create a 0/1 green Plant creature token.
            [−2]: Put a +1/+1 counter on each creature you control.
            [−7]: You gain X life and draw X cards, where X is the number of lands you control.
        """,
    ) parsesTo abilities(
        loyalty(1, create(creatureToken("Plant", listOf(Color.Green), 0, 1))),
        loyalty(-2, counters(Objects.Each(creatureYouControl))),
        loyalty(-7,
            Step.Bind(Objects.Each(and(land, you)), "counted"),
            doing(Effect.GainLife(Players.You, Value.Count(Objects.Bound("counted")))),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("counted"))))),
    )

    // CR 111.4; CR 614.1c, 306.5b: one more loyalty counter as it enters
    @Test
    fun vowOfTheShieldbearer() = card(
        name = "Vow of the Shieldbearer",
        cost = "{2}{W}",
        type = "Legendary Enchantment",
        text = """
            When Vow of the Shieldbearer enters, create two 1/1 white Kor Ally creature tokens.
            Each planeswalker you control enters with an additional loyalty counter on it.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Kor Ally", listOf(Color.White), 1, 1), count = n(2))),
        Ability.Static(
            mechanics = listOf(Mechanic.Replacement(
                event = EventPattern.ZoneChange(objects = and(planeswalker, you), to = Zone.Battlefield),
                modify = listOf(Modification.EntersWithCounters(kind = CounterKind.Loyalty, amount = n(1))),
            )),
            affects = Affected.Objects(Objects.Self),
        ),
    )

    // CR 603.6c (dies), 107.3c, 111.4
    @Test
    fun acornWarden() {
        val creatureCards = count(inYourGraveyard(creature))
        card(
            name = "Acorn Warden",
            cost = "{2}{G}{G}",
            type = "Creature — Elemental",
            pt = "3/4",
            text = """
                Reach
                When this creature dies, create an X/X green Elemental creature token, where X is the number of creature cards in your graveyard.
            """,
        ) parsesTo abilities(
            Keyword.Reach,
            triggered(diesSelf, create(TokenSpec.Defined(
                FaceDefinition("Elemental Token", colorIndicator = listOf(Color.Green), types = listOf(CardType.Creature),
                    subtypes = listOf(Subtype("Elemental")), power = PrintedNumber.X, toughness = PrintedNumber.X),
                power = creatureCards, toughness = creatureCards))),
        )
    }

    // CR 115.1, 102.3: an opponent, or any planeswalker
    @Test
    fun slagmawHellion() = card(
        name = "Slagmaw Hellion",
        cost = "{4}{R}",
        type = "Creature — Hellion",
        pt = "4/4",
        text = """
            Trample
            When this creature enters, it deals 2 damage to target opponent or planeswalker.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf, damage(2, Recipients(target = "opponent or planeswalker")), targets = listOf(
            TargetSlot("opponent or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Opponent), min = n(1), max = n(1)))),
    )

    // CR 603.4: a planeswalker that entered under your control this turn, still there or not
    @Test
    fun vowOfTheFirebrand() = card(
        name = "Vow of the Firebrand",
        cost = "{1}{R}",
        type = "Legendary Enchantment",
        text = """
            When Vow of the Firebrand enters, it deals 3 damage to target creature an opponent controls.
            At the beginning of each end step, if a planeswalker entered the battlefield under your control this turn, Vow of the Firebrand deals 2 damage to each opponent.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, damage(3, toObjects(target("creature"))), targets = listOf(slot("creature", creatureOpponentControls))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), damage(2, eachOpponent), interveningIf =
            Condition.HappenedThisTurn(EventPattern.ZoneChange(and(planeswalker, you), to = Zone.Battlefield), atLeast = 1, measure = Measure.Events)),
    )

    // CR 603.2, 601.2i, 115.4
    @Test
    fun spellburstBarrage() = card(
        name = "Spellburst Barrage",
        cost = "{3}{R}",
        type = "Enchantment",
        text = "Whenever you cast your second spell each turn, this enchantment deals 2 damage to any target.",
    ) parsesTo abilities(
        triggered(castSecondSpell, damage(2, toAny), targets = listOf(anyTarget)),
    )

    // CR 701.8a, 202.3: the mana value limits artifacts and enchantments alike
    @Test
    fun reclaimedByMoss() = card(
        name = "Reclaimed by Moss",
        cost = "{G}",
        type = "Instant",
        text = "Destroy target artifact or enchantment with mana value 3 or less.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", and(or(artifact, enchantment), manaValue(Comparison.AtMost, 3))))),
    )

    // CR 701.8a, 508.1k, 509.1g: the power limits attacking and blocking creatures alike
    @Test
    fun scouringDawnlight() = card(
        name = "Scouring Dawnlight",
        cost = "{W}",
        type = "Instant",
        text = "Destroy target attacking or blocking creature with power 2 or less.",
    ) parsesTo abilities(
        spell(destroy(target("creature")), targets = listOf(
            slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature, power(Comparison.AtMost, 2))))),
    )

    // CR 613.1f (losing abilities), 611.2c
    @Test
    fun fettersOfFrailty() = card(
        name = "Fetters of Frailty",
        cost = "{1}{G}",
        type = "Enchantment",
        text = """
            When this enchantment enters, draw a card.
            {G}: Creatures your opponents control lose hexproof and indestructible until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(1)),
        activated(cost(mana("{G}")), untilEndOfTurn(Objects.Each(creatureOpponentControls), Mechanic.LoseAbilities(Keyword.Hexproof),
            Mechanic.LoseAbilities(Keyword.Indestructible))),
    )

    // CR 603.2, 601.2i
    @Test
    fun nerissaVeyWreckDiver() = card(
        name = "Nerissa Vey, Wreck Diver",
        cost = "{1}{U}{R}",
        type = "Legendary Creature — Merfolk Wizard",
        pt = "2/3",
        text = "Whenever you cast your second spell each turn, draw a card.",
    ) parsesTo abilities(
        triggered(castSecondSpell, draw(1)),
    )

    // CR 603.4, 702.111; CR 107.3a, 601.2b: one X for the card discarded and the spell targeted, announced before both
    @Test
    fun ozhkirTheGreatWarping() = card(
        name = "Ozhkir, the Great Warping",
        cost = "{8}{C}{C}",
        type = "Legendary Creature — Eldrazi",
        pt = "12/12",
        text = """
            When you cast this spell, if you have fewer than seven cards in hand, draw cards equal to the difference.
            Menace
            Discard a card with mana value X: Counter target spell with mana value X.
        """,
    ) parsesTo abilities(
        triggered(youCastThis, doing(Effect.Draw(Players.You, Value.Difference(n(7), Value.HandSize(Players.You)))),
            interveningIf = Condition.Compare(Value.HandSize(Players.You), Comparison.Less, n(7))),
        Keyword.Menace,
        Ability.Activated(
            cost(CostPart.Discard(CostObjects.Choose(and(cardFilter, ObjectFilter.ManaValue(Comparison.Equal, x)), count = n(1)))),
            Instructions(
                targets = listOf(slot("spell", and(spellFilter, ObjectFilter.ManaValue(Comparison.Equal, x)))),
                steps = listOf(doing(Effect.Counter(target("spell")))),
                announced = listOf("X"),
            ),
            anyTime,
        ),
    )
}
