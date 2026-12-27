package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.manaCost
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/** MID chunk 08: investigate, mill, scry and doubling (CR 701.16, 701.17, 701.22). Invented names, the real cards' oracle text. */
class MidChunk08InvestigateMillScryTest {
    private val investigate = doing(Effect.Action(KeywordAction.Investigate(n(1))))
    private val ritual = CounterKind.Named("ritual")
    private val exiledWith = Objects.Remembered("exiled")

    // CR 701.16a: the destroyed permanent's controller investigates (its controller as it last existed, CR 608.2h)
    @Test
    fun fatedVanishing() = card(
        name = "Fated Vanishing",
        cost = "{1}{W}",
        type = "Instant",
        text = "Destroy target creature or planeswalker. Its controller investigates. (They create a Clue token. It's an artifact with \"{2}, Sacrifice this token: Draw a card.\")",
    ) parsesTo abilities(
        spell(
            destroy(target("permanent")),
            Step.ForEach(Each.Players(Players.ControllerOf(target("permanent"))), "player", listOf(investigate), together = true),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker)))),
        ),
    )

    // CR 702.20 (vigilance), 701.16a, 611.3a (a static ability with a condition)
    @Test
    fun bramblegateTracker() = card(
        name = "Bramblegate Tracker",
        cost = "{2}{G}",
        type = "Creature — Human Scout",
        pt = "2/3",
        text = """
            Vigilance (Attacking doesn't cause this creature to tap.)
            When this creature enters, investigate. (Create a Clue token. It's an artifact with "{2}, Sacrifice this token: Draw a card.")
            As long as you control a token, this creature gets +2/+0.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(entersSelf, investigate),
        static(pt(2, 0), condition = Condition.Exists(and(token, you), atLeast = 1)),
    )

    // CR 701.16a; the target's power as the spell resolves (CR 608.2b)
    @Test
    fun grimGambit() = card(
        name = "Grim Gambit",
        cost = "{1}{B}",
        type = "Sorcery",
        text = "Destroy target creature with power 2 or less. Investigate. (Create a Clue token. It's an artifact with \"{2}, Sacrifice this token: Draw a card.\")",
    ) parsesTo abilities(
        spell(destroy(target("creature")), investigate, targets = listOf(slot("creature", and(creature, power(Comparison.AtMost, 2))))),
    )

    // CR 701.17a; CR 603.2, 700.4: one ability, two events: a creature dying, any creature card going from any library to any graveyard
    @Test
    fun dreadmastiff() = card(
        name = "Dreadmastiff",
        cost = "{4}{B}{B}",
        type = "Creature — Demon Dog",
        pt = "6/6",
        text = """
            When this creature enters, mill three cards. (Put the top three cards of your library into your graveyard.)
            Whenever a creature dies or a creature card is put into a graveyard from a library, each opponent loses 1 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, mill(3)),
        triggered(Trigger.On(listOf(EventPattern.ZoneChange(creature, from = Zone.Battlefield, to = Zone.Graveyard),
            EventPattern.ZoneChange(creature, from = Zone.Library, to = Zone.Graveyard))), loseLife(1, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 119.4 (paying life), 122.1, 608.2c ("Then if it has" counts the counter just put), 701.27a, 602.5d; the back face's exile is 406.1
    @Test
    fun ancestralLookingGlass() = cardFaces(Layout.Transform,
        card(
            name = "Ancestral Looking Glass",
            cost = "{1}{B}",
            type = "Artifact",
            text = "{1}, {T}, Pay 1 life, Discard a card: Draw a card, mill a card, then put a ritual counter on this artifact. Then if it has three or more ritual counters on it, remove them and transform it. Activate only as a sorcery.",
        ) to abilities(
            activated(cost(mana("{1}"), tap, CostPart.PayLife(n(1)), discardACard), draw(1), mill(1), counters(Objects.Self, 1, ritual),
                ifThen(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(ritual, atLeast = 3)),
                    doing(Effect.RemoveCounters(Objects.Self, ritual, Value.Of(NumericProperty.Counters(ritual), Objects.Self, Combine.Single))), transformSelf),
                rules = asSorcery),
        ),
        card(
            name = "Bequeathed Fiend",
            cost = null,
            type = "Creature — Demon",
            pt = "4/4",
            text = """
                Flying
                {2}{B}: Exile target creature card from a graveyard. Put a +1/+1 counter on this creature.
            """,
        ) to abilities(
            Keyword.Flying,
            activated(manaCost("{2}{B}"), move(target("card"), Zone.Exile, postBind = "exiled"), counters(Objects.Self),
                targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
        ),
    )

    // CR 701.17a; CR 106.6: the mana can be spent only on a spell of yours cast from your graveyard (where it was cast from, CR 601.2a)
    @Test
    fun masterOfTheForsaken() = card(
        name = "Master of the Forsaken",
        cost = "{4}{B}{B}",
        type = "Creature — Demon",
        pt = "6/6",
        text = """
            Flying, trample
            {B}, Sacrifice another creature: Target player mills three cards.
            Pay 1 life: Add {C}. Spend this mana only to cast a spell from your graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        activated(cost(mana("{B}"), sacrificeA(and(another, creature))), mill(3, Players.Target("player")), targets = listOf(targetPlayer)),
        activated(cost(CostPart.PayLife(n(1))), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}")!!),
            restriction = and(spellFilter, ObjectFilter.OwnedBy(PlayerFilter.You), ObjectFilter.Where(Condition.CastFrom(Zone.Graveyard, Objects.Tested)))),
            Players.You))),
    )

    // CR 107.3 (X can't be 0), 607.1b, 607.2a: the cost's exile on the front face is linked to "exiled with it" on the back (one object, CR 712.15); CR 701.27i: the
    // back face becomes the chosen copy as it transforms, the exceptions part of it (CR 707.9b), the counters as it transforms
    @Test
    fun ludovanNecrosavant() = cardFaces(Layout.Transform,
        card(
            name = "Ludovan, Necrosavant",
            cost = "{U}{B}",
            type = "Legendary Creature — Human Wizard",
            pt = "2/3",
            text = """
                Whenever Ludovan enters or attacks, mill a card.
                {X}{U}{U}{B}{B}, Exile X creature cards from your graveyard: Transform Ludovan. X can't be 0. Activate only as a sorcery.
            """,
        ) to abilities(
            triggered(entersOrAttacksSelf, mill(1)),
            Ability.Activated(cost(mana("{X}{U}{U}{B}{B}"), CostPart.Exile(CostObjects.Choose(creature, count = Value.Announced("X")), from = Zone.Graveyard,
                remember = "exiled")), Instructions(steps = listOf(transformSelf), announced = listOf("X")), asSorcery.copy(minimumX = 1)),
        ),
        card(
            name = "Olgar, Ludovan's Folly",
            cost = null,
            type = "Legendary Creature — Zombie",
            pt = "4/4",
            text = "As this creature transforms into Olgar, Ludovan's Folly, it becomes a copy of a creature card exiled with it, except its name is Olgar, Ludovan's Folly, it's 4/4, and it's a legendary blue and black Zombie in addition to its other colors and types. Put a number of +1/+1 counters on Olgar equal to the number of creature cards exiled with it.",
        ) to abilities(
            Ability.Static(listOf(Mechanic.Replacement(EventPattern.Transform(and(ObjectFilter.Is(Objects.Self), ObjectFilter.Named("Olgar, Ludovan's Folly"))),
                modify = listOf(Modification.AsTransforms(listOf(
                    Step.Choose(Choice.Objects(and(creature, inZone(Zone.Exile), ObjectFilter.Is(exiledWith)), n(1), n(1)), bind = "copied", chooser = Players.You),
                    doing(Effect.ApplyMechanics(listOf(Mechanic.CopyOf(Objects.Bound("copied"), except = listOf(
                        CopyException.Name("Olgar, Ludovan's Folly"),
                        CopyException.PowerToughness(4, 4),
                        CopyException.Colors(listOf(ColorRef.Literal(Color.Blue), ColorRef.Literal(Color.Black)), add = true),
                        CopyException.Types(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Zombie"))), addSupertypes = listOf(Supertype.Legendary)),
                    ))), Affected.Objects(Objects.Self), Duration.Indefinitely)),
                    counters(Objects.Self, Value.Count(Objects.Where(exiledWith, and(creature, inZone(Zone.Exile))))),
                ))))), affects = Affected.Objects(Objects.Self)),
        ),
    )

    // CR 701.17a, 608.2c (the graveyard counted after the mill), 701.27a; the back face: "a creature card was exiled this way" is the card that got
    // there (CR 400.7)
    @Test
    fun gravecapSprout() = cardFaces(Layout.Transform,
        card(
            name = "Gravecap Sprout",
            cost = "{G}",
            type = "Creature — Fungus",
            pt = "1/1",
            text = "At the beginning of your upkeep, mill a card. Then if there are three or more creature cards in your graveyard, transform this creature. (To mill a card, put the top card of your library into your graveyard.)",
        ) to abilities(
            triggered(yourUpkeep, mill(1), ifThen(Condition.Exists(inYourGraveyard(creature), atLeast = 3), transformSelf)),
        ),
        card(
            name = "Gravecap Brute",
            cost = null,
            type = "Creature — Fungus Horror",
            pt = "3/3",
            text = "At the beginning of your upkeep, you may exile a card from a graveyard. If a creature card was exiled this way, put a +1/+1 counter on this creature.",
        ) to abilities(
            triggered(yourUpkeep,
                Step.Choose(Choice.Objects(and(cardFilter, inZone(Zone.Graveyard)), n(0), n(1)), bind = "chosen", chooser = Players.You),
                move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled").thisWay(),
                ifThen(Condition.ObjectMatches(Objects.Bound("exiled"), creature), counters(Objects.Self))),
        ),
    )

    // CR 701.17a (the target player mills), 509.1b
    @Test
    fun drownmarshAmalgam() = card(
        name = "Drownmarsh Amalgam",
        cost = "{4}{U}",
        type = "Creature — Zombie Horror",
        pt = "3/6",
        text = """
            When this creature enters, target player mills three cards. (They put the top three cards of their library into their graveyard.)
            {2}{U}: This creature can't be blocked this turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, mill(3, Players.Target("player")), targets = listOf(targetPlayer)),
        activated(manaCost("{2}{U}"), untilEndOfTurn(Objects.Self, Mechanic.CantBeBlocked)),
    )

    // CR 701.17a, then an untargeted choice of up to one land card (CR 608.2c)
    @Test
    fun peculiarFarmer() = card(
        name = "Peculiar Farmer",
        cost = "{2}{G}",
        type = "Creature — Human Peasant",
        pt = "2/3",
        text = "When this creature enters, mill three cards, then you may return a land card from your graveyard to your hand. (To mill three cards, put the top three cards of your library into your graveyard.)",
    ) parsesTo abilities(
        triggered(entersSelf, mill(3),
            Step.Choose(Choice.Objects(inYourGraveyard(land), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 120.1, 615.1a: only if the target is a player and damage was dealt to them; CR 701.22a
    @Test
    fun toyWithFlames() = card(
        name = "Toy with Flames",
        cost = "{R}",
        type = "Instant",
        text = "Toy with Flames deals 2 damage to any target. If a player is dealt damage this way, scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(
            doing(Effect.DealDamage(toAny, n(2), Objects.Self, bind = "dealt")),
            Step.If(Condition.And(listOf(Condition.Compare(Value.Bound("dealt"), Comparison.AtLeast, n(1)),
                Condition.PlayerMatches(Players.Target("any"), PlayerFilter.Any))), then = listOf(scry(1))),
            targets = listOf(anyTarget),
        ),
    )

    // CR 608.2h: the returned creature's mana value as it last existed on the battlefield; CR 701.22a
    @Test
    fun waningHope() = card(
        name = "Waning Hope",
        cost = "{U}",
        type = "Instant",
        text = "Return target creature to its owner's hand. If its mana value was 3 or less, scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Hand),
            ifThen(Condition.ObjectMatches(target("creature"), manaValue(Comparison.AtMost, 3)), scry(1)),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 701.21a: you can sacrifice only what you control (the cost's "another creature" is one of yours, so no control filter is needed);
    // the trigger is any sacrifice of another creature you control
    @Test
    fun fleshcarverAdept() = card(
        name = "Fleshcarver Adept",
        cost = "{W}{B}",
        type = "Creature — Human Assassin",
        pt = "2/2",
        text = """
            Whenever you sacrifice another creature, you gain 1 life and scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            {1}, Sacrifice another creature: This creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Sacrifice(and(another, creature, you))), gainLife(1), scry(1)),
        activated(cost(mana("{1}"), sacrificeA(and(another, creature))), pump(Objects.Self, 2, 2)),
    )

    // CR 613.1b (control until end of turn), 701.22a; "a Wolf or Werewolf" checked as the spell resolves (CR 608.2c)
    @Test
    fun packsTreachery() = card(
        name = "Pack's Treachery",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn. If you control a Wolf or Werewolf, scry 2. (Look at the top two cards of your library, then put any number of them on the bottom and the rest on top in any order.)",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            ifThen(Condition.Exists(and(or(sub("Wolf"), sub("Werewolf")), you), atLeast = 1), scry(2)),
            targets = listOf(slot("creature", creature)),
        ),
    )
}
