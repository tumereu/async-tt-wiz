package arcanum.parser.sets.jou

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** JOU chunk 08: power and toughness, cards moved between zones, counters, a chosen color, sacrifices, a search, tapping and a God. */
class JouChunk08MovesCountersAndPreventionTest {
    /** The number of [subtype] permanents you control */
    private fun yours(subtype: String): Value = count(and(sub(subtype), you))

    // CR 604.1, 613.4c
    @Test
    fun edictOfTheSunlitHost() = card(
        name = "Edict of the Sunlit Host",
        cost = "{3}{W}{W}",
        type = "Enchantment",
        text = """
            Flash
            Creatures you control get +2/+2.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        static(pt(2, 2), affects = Objects.Each(creatureYouControl)),
    )

    // CR 604.1, 613.1f, 613.4c
    @Test
    fun herdswornWarlord() = card(
        name = "Herdsworn Warlord",
        cost = "{3}{G}",
        type = "Creature — Centaur Warrior",
        pt = "3/3",
        text = """
            Vigilance, trample
            Other Centaur creatures you control get +1/+1 and have vigilance and trample.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance, Keyword.Trample,
        static(pt(1, 1), has(Keyword.Vigilance, Keyword.Trample), affects = Objects.Each(and(another, sub("Centaur"), creature, you))),
    )

    // CR 115.6, 602.2b
    @Test
    fun fontOfRecall() = card(
        name = "Font of Recall",
        cost = "{1}{B}",
        type = "Enchantment",
        text = "{3}{B}, Sacrifice this enchantment: Return up to three target creature cards from your graveyard to your hand.",
    ) parsesTo abilities(
        activated(cost(mana("{3}{B}"), sacrificeSelf), move(target("cards"), Zone.Hand),
            targets = listOf(slot("cards", inYourGraveyard(creature), min = 0, max = 3))),
    )

    // CR 303.4b, 608.2f: the Auras anyone controls, at the same time as the creature
    @Test
    fun humbleTheProud() = card(
        name = "Humble the Proud",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return target creature and all Auras attached to it to their owners' hands.",
    ) parsesTo abilities(
        spell(move(Objects.Union(listOf(target("creature"), Objects.AttachmentsOf(target("creature"), sub("Aura")))), Zone.Hand),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.4a, 603.2, 116.2a, 601.3: a land or a spell, from exile
    @Test
    fun emberTongueOracle() = card(
        name = "Ember-Tongue Oracle",
        cost = "{1}{R}{R}",
        type = "Creature — Human Shaman",
        pt = "1/3",
        text = """
            Double strike, trample
            Whenever this creature deals combat damage to a player, exile the top card of your library. You may play it this turn.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike, Keyword.Trample,
        triggered(combatDamageToAPlayer,
            move(Objects.LibraryCards(of = Players.You, count = n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            untilEndOfTurn(Objects.Bound("exiled"), Mechanic.MayPlay(from = Zone.Exile, how = PlayKind.Play, holder = PlayerFilter.You))),
    )

    // CR 115.6, 608.2n
    @Test
    fun dredgeFromTheDepths() = card(
        name = "Dredge from the Depths",
        cost = "{2}{U}{U}",
        type = "Sorcery",
        text = "Return up to one target instant card and up to one target sorcery card from your graveyard to your hand. Exile Dredge from the Depths.",
    ) parsesTo abilities(
        spell(
            move(Objects.Union(listOf(target("instant card"), target("sorcery card"))), Zone.Hand),
            move(Objects.Self, Zone.Exile),
            targets = listOf(slot("instant card", inYourGraveyard(instant), min = 0), slot("sorcery card", inYourGraveyard(sorcery), min = 0))),
    )

    // CR 401.7, 205.3i
    @Test
    fun quarryBehemoth() = card(
        name = "Quarry Behemoth",
        cost = "{5}{W}{W}",
        type = "Creature — Giant",
        pt = "5/6",
        text = "When this creature enters, put target creature into its owner's library just beneath the top X cards of that library, where X is the number of Plains you control.",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.Move(target("creature"), Destination(Zone.Library, beneathTop = yours("Plains")))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 700.2d, 601.2c
    @Test
    fun hymnOfReturn() {
        fun returnTarget(filter: ObjectFilter) = mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(filter))))
        card(
            name = "Hymn of Return",
            cost = "{2}{G}",
            type = "Sorcery",
            text = """
                Choose one or both —
                • Return target creature card from your graveyard to your hand.
                • Return target enchantment card from your graveyard to your hand.
            """,
        ) parsesTo abilities(Ability.Spell(Instructions(modes = modes(returnTarget(creature), returnTarget(enchantment), min = 1, max = 2))))
    }

    // CR 503.1a, 608.2d: chosen as it resolves, itself among the choices
    @Test
    fun shoalwingChimera() = card(
        name = "Shoalwing Chimera",
        cost = "{2}{U}",
        type = "Enchantment Creature — Chimera",
        pt = "3/4",
        text = """
            Flying
            At the beginning of your upkeep, return an enchantment you control to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Choose(Choice.Objects(and(enchantment, you), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 608.2h
    @Test
    fun terrorOfArmadas() = card(
        name = "Terror of Armadas",
        cost = "{5}{U}{U}",
        type = "Creature — Kraken",
        pt = "6/6",
        text = "When this creature enters, return each creature your opponents control with toughness X or less to its owner's hand, where X is the number of Islands you control.",
    ) parsesTo abilities(
        triggered(entersSelf, move(Objects.Each(and(creature, opponents, ObjectFilter.Toughness(Comparison.AtMost, yours("Island")))), Zone.Hand)),
    )

    // CR 606.4, 601.2d (a counter at least for each target), 701.20a, 401.4
    @Test
    fun elsparMentorOfHeroes() = card(
        name = "Elspar, Mentor of Heroes",
        cost = "{3}{G}{W}",
        type = "Legendary Planeswalker — Ajani",
        loyalty = "4",
        text = """
            [+1]: Distribute three +1/+1 counters among one, two, or three target creatures you control.
            [+1]: Look at the top four cards of your library. You may reveal an Aura, creature, or planeswalker card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
            [−8]: You gain 100 life.
        """,
    ) parsesTo abilities(
        loyalty(1, counters(target("creatures"), Value.DividedShare),
            targets = listOf(TargetSlot("creatures", TargetKind.Objects(creatureYouControl), min = n(1), max = n(3), divided = n(3)))),
        loyalty(1,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(4), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(sub("Aura"), creature, ObjectFilter.Type(CardType.Planeswalker)), n(0), n(1), from = Objects.Bound("seen")),
                bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1)))),
        loyalty(-8, gainLife(100)),
    )

    // CR 614.1c, 607.2d (the color chosen by this artifact)
    @Test
    fun pavilionOfTriumphs() = card(
        name = "Pavilion of Triumphs",
        cost = "{3}",
        type = "Legendary Artifact",
        text = """
            As Pavilion of Triumphs enters, choose a color.
            Creatures you control of the chosen color get +1/+1.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You, remember = true)))))),
        static(pt(1, 1), affects = Objects.Each(and(creature, you, ObjectFilter.OfColor(ColorRef.Remembered("color"))))),
    )

    // CR 614.1c, 122.6, 608.2h
    @Test
    fun hydraOfManyDeeds() = card(
        name = "Hydra of Many Deeds",
        cost = "{3}{G}{G}",
        type = "Creature — Hydra",
        pt = "0/0",
        text = """
            This creature enters with four +1/+1 counters on it.
            {2}{G}{G}: Put X +1/+1 counters on this creature, where X is its power.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(4))))),
        activated(manaCost("{2}{G}{G}"), counters(Objects.Self, power(Objects.Self))),
    )

    // CR 610.3, 701.20a
    @Test
    fun whisperingMaggot() {
        val theirHand = arrayOf(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))
        card(
            name = "Whispering Maggot",
            cost = "{1}{B}",
            type = "Enchantment Creature — Insect",
            pt = "1/1",
            text = "When this creature enters, target opponent reveals their hand and you choose a nonland card from it. Exile that card until this creature leaves the battlefield.",
        ) parsesTo abilities(
            triggered(entersSelf,
                doing(Effect.Reveal(Objects.Each(and(*theirHand)))),
                Step.Choose(Choice.Objects(and(nonland, *theirHand), n(1), n(1)), bind = "chosen", chooser = Players.You),
                doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
                targets = listOf(targetOpponent)),
        )
    }

    // CR 700.4, 701.21a, 101.4: each opponent chooses, then all sacrifice at once
    @Test
    fun edictOfTheUnlitDeep() = card(
        name = "Edict of the Unlit Deep",
        cost = "{3}{B}{B}",
        type = "Enchantment",
        text = """
            Flash
            Whenever a creature you control dies, each opponent sacrifices a creature of their choice.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(dies(creatureYouControl), Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), bind = "opponent", together = true, steps = listOf(
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Bound("opponent")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))))),
    )

    // CR 701.23a, 602.2b
    @Test
    fun fontOfHarvests() = card(
        name = "Font of Harvests",
        cost = "{G}",
        type = "Enchantment",
        text = "{1}{G}, Sacrifice this enchantment: Search your library for a basic land card, put it onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{G}"), sacrificeSelf), search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle),
    )

    // CR 604.3, 208.2a: a characteristic-defining ability
    @Test
    fun writhingLeeches() = card(
        name = "Writhing Leeches",
        cost = "{2}{B}{B}",
        type = "Creature — Leech",
        pt = "*/*",
        text = "Writhing Leeches's power and toughness are each equal to the number of Swamps you control.",
    ) parsesTo abilities(static(Mechanic.SetPowerToughness(power = yours("Swamp"), toughness = yours("Swamp")), characteristicDefining = true))

    // CR 608.2d, 701.26a, b
    @Test
    fun tidecallersGrudge() = card(
        name = "Tidecaller's Grudge",
        cost = "{U}",
        type = "Enchantment",
        text = "{3}{U}: You may tap or untap target creature.",
    ) parsesTo abilities(
        activated(manaCost("{3}{U}"),
            Step.May(listOf(
                Step.Choose(Choice.Option(listOf("tap", "untap")), bind = "tapOrUntap", chooser = Players.You),
                ifThen(Condition.Chose("tapOrUntap", "tap"), tapIt(target("creature")), otherwise = listOf(untapIt(target("creature"))))), Players.You),
            targets = listOf(slot("creature", creature))),
    )

    // CR 700.5a, 613.1d, 702.111b, 615.1a (all damage, combat damage or not)
    @Test
    fun kalthrosGodOfTriumph() = card(
        name = "Kalthros, God of Triumph",
        cost = "{2}{R}{W}",
        type = "Legendary Enchantment Creature — God",
        pt = "7/4",
        text = """
            Indestructible
            As long as your devotion to red and white is less than seven, Kalthros isn't a creature.
            Creatures you control have menace.
            Prevent all damage that would be dealt to attacking creatures you control.
        """,
    ) parsesTo abilities(
        Keyword.Indestructible,
        static(Mechanic.SetTypes(remove = listOf(CardType.Creature)),
            condition = Condition.Compare(Value.Devotion(listOf(Color.Red, Color.White), Players.You), Comparison.Less, n(7))),
        static(has(Keyword.Menace), affects = Objects.Each(creatureYouControl)),
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = and(attacking, creature, you))))),
    )
}
