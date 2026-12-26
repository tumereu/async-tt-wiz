package arcanum.parser.sets.vcube

import arcanum.api.Affected
import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.CountersToPut
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.ObjectMark
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.api.Instructions
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** VCUBE chunk 05: creatures that enter and die. */
class VcubeChunk05EnterAndDieTest {
    private val cardTypesInGraveyards = Value.CountDistinct(Objects.Each(inZone(Zone.Graveyard)), SharedQuality.CardType)
    private val goyfSize = static(Mechanic.SetPowerToughness(cardTypesInGraveyards, Value.Sum(listOf(cardTypesInGraveyards, n(1)))),
        characteristicDefining = true)
    private val entered = Objects.EventObject(EventRole.After)

    // CR 604.3 (characteristic-defining ability), 118.12 ("if you do"), 701.17c (the milled cards)
    @Test
    fun cairngoyf() = card(
        name = "Cairngoyf",
        cost = "{2}{B}",
        type = "Creature — Lhurgoyf",
        pt = "*/1+*",
        text = """
            Deathtouch, lifelink
            Cairngoyf's power is equal to the number of card types among cards in all graveyards and its toughness is equal to that number plus 1.
            Whenever this creature deals combat damage to a player, you may mill that many cards. If you do, you may put a creature card from among them into your hand.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        Keyword.Lifelink,
        goyfSize,
        triggered(combatDamageToAPlayer,
            Step.Pay(steps = listOf(doing(Effect.Mill(Players.You, Value.EventAmount, postBind = "milled"))), bind = "paid", payer = Players.You),
            ifThen(Condition.Did("paid"),
                Step.Choose(Choice.Objects(creature, min = n(0), max = n(1), from = Objects.Bound("milled")), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Hand))),
    )

    // CR 603.6a, 608.2h: the creature that entered deals the damage
    @Test
    fun cindergoyf() = card(
        name = "Cindergoyf",
        cost = "{3}{R}",
        type = "Creature — Lhurgoyf",
        pt = "*/1+*",
        text = """
            Cindergoyf's power is equal to the number of card types among cards in all graveyards and its toughness is equal to that number plus 1.
            Whenever this creature or another Lhurgoyf creature you control enters, that creature deals damage equal to its power to any target.
        """,
    ) parsesTo abilities(
        goyfSize,
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, sub("Lhurgoyf"), creature, you))),
            damage(power(entered), toAny, source = entered),
            targets = listOf(anyTarget)),
    )

    // CR 113.6m: "discard this card" works from the hand
    @Test
    fun reaperOfSorrow() = card(
        name = "Reaper of Sorrow",
        cost = "{3}{B}{B}",
        type = "Creature — Spirit",
        pt = "5/4",
        text = """
            Menace
            When this creature enters, other creatures get -2/-2 until end of turn.
            {1}{B}, Discard this card: Target creature gets -2/-2 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(entersSelf, pump(Objects.Each(and(another, creature)), -2, -2)),
        activated(cost(mana("{1}{B}"), CostPart.Discard(CostObjects.Self)), pump(target("creature"), -2, -2), targets = listOf(slot("creature", creature))),
    )

    // CR 122.1b (keyword counter), 122.6, 702.94a
    @Test
    fun rebirthZealot() = card(
        name = "Rebirth Zealot",
        cost = "{4}{B}{B}",
        type = "Creature — Human Cleric",
        pt = "4/4",
        text = """
            Lifelink
            When this creature enters, return up to one target creature card from your graveyard to the battlefield with a lifelink counter on it.
            Miracle {1}{B} (You may cast this card for its miracle cost when you draw it if it's the first card you drew this turn.)
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        triggered(entersSelf,
            Step.Do(Effect.Move(target("card"), Destination(Zone.Battlefield, counters = listOf(CountersToPut(CounterKind.Keyword(Keyword.Lifelink.kind), n(1)))),
                postBind = "returned")),
            targets = listOf(slot("card", inYourGraveyard(creature), min = 0))),
        Keyword.Miracle(manaCost("{1}{B}")),
    )

    // CR 603.4 (it wasn't a token as it died, 603.10a), 707.2, 707.9b
    @Test
    fun cryptbornTyrant() = card(
        name = "Cryptborn Tyrant",
        cost = "{5}{G}{G}",
        type = "Creature — Dinosaur",
        pt = "6/6",
        text = """
            Trample
            Whenever this creature or another creature you control with power 4 or greater enters, you gain 3 life and draw a card.
            When this creature dies, if it's not a token, create a token that's a copy of it, except it's an artifact in addition to its other types.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, creature, you, power(Comparison.AtLeast, 4)))), gainLife(3), draw(1)),
        triggered(diesSelf,
            create(TokenSpec.CopyOf(Objects.EventObject(EventRole.Before), except = listOf(CopyException.Types(add = listOf(CardType.Artifact))))),
            interveningIf = Condition.Not(Condition.ObjectMatches(Objects.EventObject(EventRole.Before), token))),
    )

    // CR 702.79a
    @Test
    fun thornwoodPrimus() = card(
        name = "Thornwood Primus",
        cost = "{5}{G}{G}{G}",
        type = "Creature — Treefolk Shaman",
        pt = "6/6",
        text = """
            Trample
            When this creature enters, destroy target noncreature permanent.
            Persist (When this creature dies, if it had no -1/-1 counters on it, return it to the battlefield under its owner's control with a -1/-1 counter on it.)
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf, destroy(target("permanent")), targets = listOf(slot("permanent", and(not(creature), permanentFilter)))),
        Keyword.Persist,
    )

    // CR 701.20a; "any number" includes none, the rest is every other revealed card
    @Test
    fun halvardFounderOfAvenholt() = card(
        name = "Halvard, Founder of Avenholt",
        cost = "{5}{G}{W}",
        type = "Legendary Creature — Human Soldier",
        pt = "7/7",
        text = """
            When Halvard enters, reveal the top seven cards of your library. Put any number of creature and/or land cards from among them into your hand and the rest on the bottom of your library in a random order.
            When Halvard dies, create seven 1/1 white Soldier creature tokens.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.Reveal(Objects.LibraryCards(Players.You, n(7), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Objects(or(creature, land), min = n(0), max = null, from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")),
                Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        triggered(diesSelf, create(soldier, n(7))),
    )

    // CR 603.2 (either event), 701.37b
    @Test
    fun alphaDoomclaw() = card(
        name = "Alpha Doomclaw",
        cost = "{4}{B}{G}",
        type = "Creature — Lizard Mutant",
        pt = "6/6",
        text = """
            Menace, trample
            When this creature enters or becomes monstrous, destroy target permanent.
            {5}{B}{G}: Monstrosity 4. (If this creature isn't monstrous, put four +1/+1 counters on it and it becomes monstrous.)
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        Keyword.Trample,
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            EventPattern.GotMark(ObjectMark.Monstrous, ObjectFilter.Is(Objects.Self)))),
            destroy(target("permanent")), targets = listOf(slot("permanent", permanentFilter))),
        activated(manaCost("{5}{B}{G}"), Step.Do(Effect.Action(KeywordAction.Monstrosity(n(4))))),
    )

    // CR 702.16a: protection from a kind of spells, not from permanents; 603.6c, 701.24a: its owner's graveyard, a trigger
    @Test
    fun ulthrakTheEonsShorn() = card(
        name = "Ulthrak, the Eons Shorn",
        cost = "{15}",
        type = "Legendary Creature — Eldrazi",
        pt = "15/15",
        text = """
            This spell can't be countered.
            When you cast this spell, take an extra turn after this one.
            Flying, protection from spells that are one or more colors, annihilator 6
            When Ulthrak is put into a graveyard from anywhere, its owner shuffles their graveyard into their library.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        triggered(youCast(ObjectFilter.Is(Objects.Self)), Step.Do(Effect.ExtraTurn(Players.You))),
        Keyword.Flying,
        Keyword.Protection(and(spellFilter, not(ObjectFilter.Colorless))),
        Keyword.Annihilator(6),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Graveyard)),
            move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.OwnerOf(entered))))), Zone.Library),
            Step.Do(Effect.Shuffle(Players.OwnerOf(entered)))),
    )

    // CR 614.1a: a replacement, so it never reaches the graveyard; 614.12, 113.6: from every zone it could come from
    @Test
    fun gloomsteelColossus() = card(
        name = "Gloomsteel Colossus",
        cost = "{12}",
        type = "Artifact Creature — Phyrexian Golem",
        pt = "11/11",
        text = """
            Trample, infect, indestructible
            If Gloomsteel Colossus would be put into a graveyard from anywhere, reveal Gloomsteel Colossus and shuffle it into its owner's library instead.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.Infect,
        Keyword.Indestructible,
        Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Graveyard),
            instead = Instructions(steps = listOf(
                Step.Do(Effect.Reveal(Objects.Self)),
                move(Objects.Self, Zone.Library),
                Step.Do(Effect.Shuffle(Players.OwnerOf(Objects.Self))))))),
            affects = Affected.Objects(Objects.Self),
            functionsIn = listOf(Zone.Battlefield, Zone.Hand, Zone.Library, Zone.Exile, Zone.Stack, Zone.Command)),
    )

    // CR 702.165a: the granted trigger reads the power of the creature that has it
    @Test
    fun sentinelScalelord() = card(
        name = "Sentinel Scalelord",
        cost = "{4}{W}",
        type = "Creature — Dragon",
        pt = "3/4",
        text = """
            Backup 1 (When this creature enters, put a +1/+1 counter on target creature. If that's another creature, it gains the following abilities until end of turn.)
            Flying
            Whenever this creature attacks, return target nonland permanent card with mana value X or less from your graveyard to the battlefield, where X is this creature's power.
        """,
    ) parsesTo abilities(
        Keyword.Backup(1),
        Keyword.Flying,
        triggered(attacksSelf, move(target("card"), Zone.Battlefield),
            targets = listOf(slot("card", inYourGraveyard(nonland, permanentCard, ObjectFilter.ManaValue(Comparison.AtMost, power(Objects.Self)))))),
    )

    // CR 608.2d: the color is chosen as it resolves
    @Test
    fun motherOfSigils() = card(
        name = "Mother of Sigils",
        cost = "{W}",
        type = "Creature — Human Cleric",
        pt = "1/1",
        text = "{T}: Target creature you control gains protection from the color of your choice until end of turn.",
    ) parsesTo abilities(
        activated(cost(tap),
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            gains(target("creature"), Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 603.7a, 400.7: the card returns at the next end step, whoever's
    @Test
    fun flutterwisp() = card(
        name = "Flutterwisp",
        cost = "{1}{W}{W}",
        type = "Creature — Elemental",
        pt = "3/1",
        text = """
            Flying
            When this creature enters, exile another target permanent. Return that card to the battlefield under its owner's control at the beginning of the next end step.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            move(target("permanent"), Zone.Exile, postBind = "exiled"),
            Step.Do(Effect.CreateDelayedTrigger(stepBegins(arcanum.api.TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(
                move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))))))),
            targets = listOf(slot("permanent", and(another, permanentFilter)))),
    )

    // CR 207.2d (a flavor word), 400.7
    @Test
    fun blinkstepKitten() = card(
        name = "Blinkstep Kitten",
        cost = "{3}{U}",
        type = "Creature — Cat Beast",
        pt = "2/2",
        text = "Avoidance — Whenever you cast a noncreature spell, exile up to one target nonland permanent you control, then return that card to the battlefield under its owner's control.",
    ) parsesTo abilities(
        triggered(youCast(noncreatureSpell),
            move(target("permanent"), Zone.Exile, postBind = "exiled"),
            move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, you), min = 0)),
            abilityWord = "Avoidance"),
    )
}
