package arcanum.parser.sets.znr

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CopyException
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modes
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Supertype
import arcanum.api.TokenSpec
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ZNR chunk 01: kicker, part 1. Invented names, the real cards' oracle text. */
class ZnrChunk01KickerTest {
    private val isSelf: ObjectFilter = ObjectFilter.Is(Objects.Self)
    private val youCastThis: Trigger = youCast(isSelf)
    private val entersWith = EventPattern.ZoneChange(isSelf, to = Zone.Battlefield)
    private fun kickedCounters(amount: Value) = Ability.Static(
        listOf(Mechanic.Replacement(entersWith, modify = listOf(Modification.EntersWithCounters(p1p1, amount)))),
        affects = Affected.Objects(Objects.Self),
        condition = kicked,
    )

    // CR 702.33d; CR 611.2c: "those creatures" are the creatures the first effect named; "instead" replaces it
    @Test
    fun dauntlessUnity() = card(
        name = "Unbroken Phalanx Cry",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Kicker {1}{W} (You may pay an additional {1}{W} as you cast this spell.)
            Creatures you control get +1/+1 until end of turn. If this spell was kicked, those creatures get +2/+1 until end of turn instead.
        """,
    ) parsesTo abilities(
        kicker("{1}{W}"),
        spell(Step.If(kicked,
            then = listOf(pump(Objects.Each(creatureYouControl), 2, 1)),
            otherwise = listOf(pump(Objects.Each(creatureYouControl), 1, 1)))),
    )

    // CR 700.2, 700.2c (each mode's targets only if chosen), 702.33d: kicked, any number of the three modes, none included (CR 107.1c)
    @Test
    fun inscriptionOfInsight() = card(
        name = "Etching of Foresight",
        cost = "{3}{U}",
        type = "Sorcery",
        text = """
            Kicker {2}{U}{U}
            Choose one. If this spell was kicked, choose any number instead.
            • Return up to two target creatures to their owners' hands.
            • Scry 2, then draw two cards.
            • Target player creates an X/X blue Illusion creature token, where X is the number of cards in their hand.
        """,
    ) parsesTo abilities(
        kicker("{2}{U}{U}"),
        Ability.Spell(Instructions(modes = Modes(
            options = listOf(
                mode(move(target("creatures"), Zone.Hand), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
                mode(scry(2), draw(2)),
                mode(doing(Effect.CreateToken(
                    TokenSpec.Defined(
                        FaceDefinition("Illusion Token", colorIndicator = listOf(Color.Blue), types = listOf(CardType.Creature),
                            subtypes = listOf(Subtype("Illusion")), power = PrintedNumber.X, toughness = PrintedNumber.X),
                        power = Value.HandSize(Players.Target("player")),
                        toughness = Value.HandSize(Players.Target("player")),
                    ),
                    n(1),
                    Players.Target("player"),
                )), targets = listOf(targetPlayer)),
            ),
            min = 1,
            max = 1,
            maxIf = kicked,
            maxIfCount = 3,
            upToMaxIf = true,
            chooser = Players.You,
            minIfCount = 0,
        ))),
    )

    // CR 700.2, 702.33d
    @Test
    fun inscriptionOfRuin() = card(
        name = "Etching of Desolation",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Kicker {2}{B}{B}
            Choose one. If this spell was kicked, choose any number instead.
            • Target opponent discards two cards.
            • Return target creature card with mana value 2 or less from your graveyard to the battlefield.
            • Destroy target creature with mana value 3 or less.
        """,
    ) parsesTo abilities(
        kicker("{2}{B}{B}"),
        Ability.Spell(Instructions(modes = Modes(
            options = listOf(
                mode(discard(2, Players.Target("opponent")), targets = listOf(targetOpponent)),
                mode(move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 2))))),
                mode(destroy(target("creature")), targets = listOf(slot("creature", and(creature, manaValue(Comparison.AtMost, 3))))),
            ),
            min = 1,
            max = 1,
            maxIf = kicked,
            maxIfCount = 3,
            upToMaxIf = true,
            chooser = Players.You,
            minIfCount = 0,
        ))),
    )

    // CR 707.9b (the copy isn't legendary), 306.5b (its starting loyalty), 603.4; CR 701.20a, 122.8 (as many loyalty counters as it has)
    @Test
    fun jaceMirrorMage() = card(
        name = "Ilvane, Glass Seer",
        cost = "{1}{U}{U}",
        type = "Legendary Planeswalker — Jace",
        loyalty = "4",
        text = """
            Kicker {2}
            When Ilvane enters, if Ilvane was kicked, create a token that's a copy of Ilvane, except it's not legendary and its starting loyalty is 1.
            [+1]: Scry 2.
            [0]: Draw a card and reveal it. Remove a number of loyalty counters equal to that card's mana value from Ilvane.
        """,
    ) parsesTo abilities(
        kicker("{2}"),
        triggered(entersSelf, create(TokenSpec.CopyOf(Objects.Self, except = listOf(
            CopyException.Types(removeSupertypes = listOf(Supertype.Legendary)), CopyException.Loyalty(n(1))))), interveningIf = kicked),
        loyalty(1, scry(2)),
        loyalty(0, Step.Do(Effect.Draw(Players.You, n(1), postBind = "drawn")), doing(Effect.Reveal(Objects.Bound("drawn"))),
            doing(Effect.RemoveCounters(Objects.Self, CounterKind.Loyalty, Value.Of(NumericProperty.ManaValue, Objects.Bound("drawn"), Combine.Single)))),
    )

    // CR 702.33d, 614.1c; CR 603.6, 113.6 (the trigger works from the graveyard), 603.4; one trigger for each creature (CR 122.6)
    @Test
    fun mossPitSkeleton() = card(
        name = "Fenpit Bonewalker",
        cost = "{B}{G}",
        type = "Creature — Plant Skeleton",
        pt = "2/2",
        text = """
            Kicker {3} (You may pay an additional {3} as you cast this spell.)
            If this creature was kicked, it enters with three +1/+1 counters on it.
            Whenever one or more +1/+1 counters are put on a creature you control, if this card is in your graveyard, you may put this card on top of your library.
        """,
    ) parsesTo abilities(
        kicker("{3}"),
        kickedCounters(n(3)),
        Ability.Triggered(
            Trigger.On(EventPattern.CountersPut(creatureYouControl, p1p1), oneOrMore = true),
            Instructions(steps = listOf(Step.May(listOf(move(Objects.Self, Zone.Library, position = 0)), player = Players.You))),
            interveningIf = Condition.ObjectMatches(Objects.Self, ObjectFilter.InZone(Zone.Graveyard)),
            functionsIn = listOf(Zone.Graveyard),
        ),
    )

    // CR 702.33d, 603.4; a card with kicker is a card with that keyword ability (CR 702.33a)
    @Test
    fun murasaSproutling() = card(
        name = "Verdant Ruin Sapling",
        cost = "{2}{G}",
        type = "Creature — Plant Elemental",
        pt = "3/3",
        text = """
            Kicker {1}{G} (You may pay an additional {1}{G} as you cast this spell.)
            When this creature enters, if it was kicked, return target card with a kicker ability from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        kicker("{1}{G}"),
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(cardFilter, kw(Keyword.Kicker.Kind)))),
            interveningIf = kicked),
    )

    // CR 702.33d, 614.1c (counted as it enters); CR 115.1 (becomes the target of a spell), 608.2h (its power as it last existed)
    @Test
    fun myriadConstruct() = card(
        name = "Manifold Automaton",
        cost = "{4}",
        type = "Artifact Creature — Construct",
        pt = "4/4",
        text = """
            Kicker {3}
            If this creature was kicked, it enters with a +1/+1 counter on it for each nonbasic land your opponents control.
            When this creature becomes the target of a spell, sacrifice it and create a number of 1/1 colorless Construct artifact creature tokens equal to its power.
        """,
    ) parsesTo abilities(
        kicker("{3}"),
        kickedCounters(count(and(not(ObjectFilter.Super(Supertype.Basic)), land, opponents))),
        triggered(on(EventPattern.BecomesTarget(isSelf, by = spellFilter)),
            doing(Effect.Sacrifice(Objects.Self, by = Players.You)),
            doing(Effect.CreateToken(creatureToken("Construct", emptyList(), 1, 1, types = listOf(CardType.Artifact, CardType.Creature)),
                power(Objects.EventObject(arcanum.api.EventRole.Object)), Players.You))),
    )

    // CR 702.33d, 701.23a: kicked, the same search for up to two cards instead of one
    @Test
    fun reclaimTheWastes() = card(
        name = "Recover the Barrens",
        cost = "{G}",
        type = "Sorcery",
        text = """
            Kicker {3} (You may pay an additional {3} as you cast this spell.)
            Search your library for a basic land card, reveal it, put it into your hand, then shuffle. If this spell was kicked, search your library for two basic land cards instead of one.
        """,
    ) parsesTo abilities(
        kicker("{3}"),
        spell(Step.If(kicked,
            then = listOf(search(basicLand(), max = 2, reveal = true), move(Objects.Bound("found"), Zone.Hand)),
            otherwise = listOf(search(basicLand(), reveal = true), move(Objects.Bound("found"), Zone.Hand))),
            shuffle),
    )

    // CR 702.33d (a kicked spell), 603.4
    @Test
    fun roostOfDrakes() = card(
        name = "Aerie of Wyrmlings",
        cost = "{U}",
        type = "Enchantment",
        text = """
            Kicker {2}{U} (You may pay an additional {2}{U} as you cast this spell.)
            When this enchantment enters, if it was kicked, create a 2/2 blue Drake creature token with flying.
            Whenever you cast a kicked spell, create a 2/2 blue Drake creature token with flying.
        """,
    ) parsesTo abilities(
        kicker("{2}{U}"),
        triggered(entersSelf, create(creatureToken("Drake", listOf(Color.Blue), 2, 2, listOf(Keyword.Flying))), interveningIf = kicked),
        triggered(youCast(ObjectFilter.WasPaid(Keyword.Kicker.Kind, times = 1)),
            create(creatureToken("Drake", listOf(Color.Blue), 2, 2, listOf(Keyword.Flying)))),
    )

    // CR 702.33d, 603.4 (a cast trigger's intervening if), 107.1a (rounded up), 101.4 (simultaneously); CR 604.3, 107.1b (power and toughness can
    // be negative: no clamp at 0)
    @Test
    fun scourgeOfTheSkyclaves() = card(
        name = "Blight of the Cloudvaults",
        cost = "{1}{B}",
        type = "Creature — Demon",
        pt = "*/*",
        text = """
            Kicker {4}{B}
            When you cast this spell, if it was kicked, each player loses half their life, rounded up.
            Blight of the Cloudvaults's power and toughness are each equal to 20 minus the highest life total among players.
        """,
    ) parsesTo run {
        val x = Value.Difference(n(20), Value.GreatestFor(Players.Each(PlayerFilter.Any), Value.LifeOf(Players.Tested)))
        abilities(
            kicker("{4}{B}"),
            triggered(youCastThis, Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", listOf(
                Step.Do(Effect.LoseLife(Players.Bound("player"), Value.Half(Value.LifeOf(Players.Bound("player")), roundUp = true)))), together = true),
                interveningIf = kicked),
            static(Mechanic.SetPowerToughness(x, x), characteristicDefining = true),
        )
    }

    // CR 702.12b; CR 707.2 (copies of it), 111.4 (tapped tokens), 603.4
    @Test
    fun skyclaveRelic() = card(
        name = "Cloudvault Heirloom",
        cost = "{3}",
        type = "Artifact",
        text = """
            Kicker {3}
            Indestructible
            When this artifact enters, if it was kicked, create two tapped tokens that are copies of this artifact.
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        kicker("{3}"),
        Keyword.Indestructible,
        triggered(entersSelf, doing(Effect.CreateToken(TokenSpec.CopyOf(Objects.Self), n(2), Players.You, tapped = true)), interveningIf = kicked),
        activated(cost(tap), Step.Do(Effect.AddMana(arcanum.api.ManaProduction(anyOneColor(1)), Players.You))),
    )

    // CR 702.33d; CR 603.4 (both conditions), 113.6 (from the graveyard), 601.2a (a permission to cast it from there this turn)
    @Test
    fun skyclaveShade() = card(
        name = "Cloudvault Wraith",
        cost = "{1}{B}",
        type = "Creature — Shade",
        pt = "3/1",
        text = """
            Kicker {2}{B}
            This creature can't block.
            If this creature was kicked, it enters with two +1/+1 counters on it.
            Landfall — Whenever a land you control enters, if this card is in your graveyard and it's your turn, you may cast it from your graveyard this turn.
        """,
    ) parsesTo abilities(
        kicker("{2}{B}"),
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        kickedCounters(n(2)),
        triggered(landfall,
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, holder = PlayerFilter.You)), Affected.Objects(Objects.Self),
                Duration.EndOfTurn)),
            interveningIf = Condition.And(listOf(Condition.ObjectMatches(Objects.Self, ObjectFilter.InZone(Zone.Graveyard)), Condition.YourTurn)),
            abilityWord = "Landfall",
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 604.3, 205.3 (its subtypes in every zone); CR 702.33d, 603.4, 701.20a
    @Test
    fun tajuruParagon() = card(
        name = "Kelpwood Exemplar",
        cost = "{1}{G}",
        type = "Creature — Elf",
        pt = "3/2",
        text = """
            Kelpwood Exemplar is also a Cleric, Rogue, Warrior, and Wizard.
            Kicker {3}
            When this creature enters, if it was kicked, reveal the top six cards of your library. You may put a card that shares a creature type with it from among them into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        static(Mechanic.SetTypes(addSubtypes = listOf("Cleric", "Rogue", "Warrior", "Wizard").map { SubtypeRef.Literal(Subtype(it)) }),
            characteristicDefining = true),
        kicker("{3}"),
        triggered(entersSelf,
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(6), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Objects(and(cardFilter, ObjectFilter.Shares(arcanum.api.SharedQuality.CreatureType, Objects.Self)), n(0), n(1), from = Objects.Bound("seen")),
                bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            interveningIf = kicked),
    )

    // CR 702.33d; CR 601.2c, 115.1: the unkicked target only if not kicked, the two kicked targets only if kicked
    @Test
    fun bloodBeckoning() = card(
        name = "Gravecall Summons",
        cost = "{B}",
        type = "Sorcery",
        text = """
            Kicker {3} (You may pay an additional {3} as you cast this spell.)
            Return target creature card from your graveyard to your hand. If this spell was kicked, instead return two target creature cards from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        kicker("{3}"),
        spell(
            ifThen(kicked, move(target("promised card"), Zone.Hand), otherwise = listOf(move(target("card"), Zone.Hand))),
            targets = listOf(slot("card", inYourGraveyard(creature)).copy(onlyIf = Condition.Not(kicked)),
                slot("promised card", inYourGraveyard(creature), min = 2, max = 2).copy(onlyIf = kicked)),
        ),
    )

    // CR 702.33d; CR 601.2c: each version's target only for that version
    @Test
    fun bloodchiefsThirst() = card(
        name = "Bloodlord's Craving",
        cost = "{B}",
        type = "Sorcery",
        text = """
            Kicker {2}{B} (You may pay an additional {2}{B} as you cast this spell.)
            Destroy target creature or planeswalker with mana value 2 or less. If this spell was kicked, instead destroy target creature or planeswalker.
        """,
    ) parsesTo abilities(
        kicker("{2}{B}"),
        spell(
            ifThen(kicked, destroy(target("promised permanent")), otherwise = listOf(destroy(target("permanent")))),
            targets = listOf(
                slot("permanent", and(or(creature, ObjectFilter.Type(CardType.Planeswalker)), manaValue(Comparison.AtMost, 2))).copy(onlyIf = Condition.Not(kicked)),
                slot("promised permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker))).copy(onlyIf = kicked)),
        ),
    )

    // CR 702.33d, 120.3
    @Test
    fun cinderclasm() = card(
        name = "Emberquake Burst",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Kicker {R} (You may pay an additional {R} as you cast this spell.)
            Emberquake Burst deals 1 damage to each creature. If it was kicked, it deals 2 damage to each creature instead.
        """,
    ) parsesTo abilities(
        kicker("{R}"),
        spell(ifThen(kicked, damage(2, toObjects(Objects.Each(creature))), otherwise = listOf(damage(1, toObjects(Objects.Each(creature)))))),
    )

    // CR 101.2 (can't be countered), 702.11, 702.10, 702.33d
    @Test
    fun cragplateBaloth() = card(
        name = "Slateback Behemoth",
        cost = "{5}{G}{G}",
        type = "Creature — Beast",
        pt = "6/6",
        text = """
            Kicker {2}{G}
            This spell can't be countered.
            Hexproof, haste
            If this creature was kicked, it enters with four +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        kicker("{2}{G}"),
        static(Mechanic.CantBeCountered),
        Keyword.Hexproof,
        Keyword.Haste,
        kickedCounters(n(4)),
    )

    // CR 702.33d, 603.4, 115.6 (up to one: none is legal)
    @Test
    fun cunningGeysermage() = card(
        name = "Wily Ventmage",
        cost = "{2}{U}",
        type = "Creature — Human Wizard",
        pt = "3/2",
        text = """
            Kicker {2}{U} (You may pay an additional {2}{U} as you cast this spell.)
            When this creature enters, if it was kicked, return up to one other target creature to its owner's hand.
        """,
    ) parsesTo abilities(
        kicker("{2}{U}"),
        triggered(entersSelf, move(target("creature"), Zone.Hand), targets = listOf(slot("creature", and(another, creature), min = 0)), interveningIf = kicked),
    )
}
