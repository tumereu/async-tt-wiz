package arcanum.parser.sets.m13

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2013 chunk 08: drawing, life, looking at the library, free spells, and power and toughness from what you control. */
class M13Chunk08DrawLifeAndPowerTest {
    /** "This creature gets +1/+1 as long as you control a <land type>." (CR 611.3a, 613.4c) */
    private fun biggerWithA(landType: String) = static(pt(1, 1), condition = Condition.Exists(and(sub(landType), you), atLeast = 1))

    // ---- Drawing

    // CR 603.6a: the power it has as it enters
    @Test
    fun packmotherOfTheRavine() = card(
        name = "Packmother of the Ravine", cost = "{4}{G}", type = "Creature — Beast", pt = "4/4",
        text = "Whenever another creature you control with power 3 or greater enters, you may draw a card.",
    ) parsesTo abilities(
        triggered(enters(and(another, creature, you, power(Comparison.AtLeast, 3))), Step.May(listOf(draw(1)), player = Players.You)),
    )

    // CR 115.1: any player's graveyard, spells and abilities of anyone
    @Test
    fun barrowWard() = card(
        name = "Barrow Ward", cost = "{1}{G}", type = "Enchantment",
        text = """
            When this enchantment enters, draw a card.
            Cards in graveyards can't be the targets of spells or abilities.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(1)),
        static(Mechanic.CantBeTargeted(by = ObjectFilter.Any), affects = Objects.Each(and(cardFilter, inZone(Zone.Graveyard)))),
    )

    // CR 503.1a, 115.4
    @Test
    fun rodOfTheNinthEye() = card(
        name = "Rod of the Ninth Eye", cost = "{6}", type = "Artifact",
        text = """
            At the beginning of your upkeep, draw a card.
            {T}: This artifact deals 1 damage to any target.
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep, draw(1)),
        activated(cost(tap), damage(1, toAny), targets = listOf(anyTarget)),
    )

    // CR 613.1f, 702.10b
    @Test
    fun blazingZeal() = card(
        name = "Blazing Zeal", cost = "{2}{R}", type = "Enchantment",
        text = "Creatures you control have haste. (They can attack and {T} as soon as they come under your control.)",
    ) parsesTo abilities(static(has(Keyword.Haste), affects = Objects.Each(creatureYouControl)))

    // ---- Life

    // CR 119.3, 608.2h
    @Test
    fun lavishGleaning() = card(
        name = "Lavish Gleaning", cost = "{4}{G}", type = "Sorcery",
        text = "You gain 1 life for each land you control.",
    ) parsesTo abilities(spell(doing(Effect.GainLife(Players.You, count(and(land, you))))))

    // CR 603.6a
    @Test
    fun menderOfTheLitter() = card(
        name = "Mender of the Litter", cost = "{3}{W}", type = "Creature — Cat Cleric", pt = "2/3",
        text = "Whenever another creature you control enters, you gain 2 life.",
    ) parsesTo abilities(triggered(enters(and(another, creature, you)), gainLife(2)))

    // CR 603.6a, 603.6c: leaving to any zone, not only dying
    @Test
    fun hornhideGorger() = card(
        name = "Hornhide Gorger", cost = "{4}{G}", type = "Creature — Beast", pt = "5/3",
        text = """
            When this creature enters, you gain 5 life.
            When this creature leaves the battlefield, create a 3/3 green Beast creature token.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, gainLife(5)),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)), create(creatureToken("Beast", listOf(Color.Green), 3, 3))),
    )

    // CR 602.1a, 118.8: each ability's costs; CR 601.2c, 601.2h: the target is chosen before the creature is sacrificed
    @Test
    fun crossroadsExchange() = card(
        name = "Crossroads Exchange", cost = "{4}", type = "Artifact",
        text = """
            {1}, {T}, Discard a card: You gain 4 life.
            {1}, {T}, Pay 1 life: Create a 0/1 white Goat creature token.
            {1}, {T}, Sacrifice a creature: Return target artifact card from your graveyard to your hand.
            {1}, {T}, Sacrifice an artifact: Draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap, discardACard), gainLife(4)),
        activated(cost(mana("{1}"), tap, CostPart.PayLife(n(1))), create(creatureToken("Goat", listOf(Color.White), 0, 1))),
        activated(cost(mana("{1}"), tap, sacrificeA(creature)), move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(artifact)))),
        activated(cost(mana("{1}"), tap, sacrificeA(artifact)), draw(1)),
    )

    // CR 508.3a, 508.5: attacks on you and on your planeswalkers; the life is the attacker's controller's
    @Test
    fun tollOfBloodshed() = card(
        name = "Toll of Bloodshed", cost = "{3}{B}", type = "Enchantment",
        text = "Whenever a creature attacks you or a planeswalker you control, that creature's controller loses 1 life.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(creature, target = RecipientFilter(objects = and(ObjectFilter.Type(CardType.Planeswalker), you), players = PlayerFilter.You))),
            loseLife(1, Players.ControllerOf(Objects.EventObject(EventRole.Object)))),
    )

    // CR 603.6a, 119.3
    @Test
    fun veinseekerBat() = card(
        name = "Veinseeker Bat", cost = "{3}{B}", type = "Creature — Bat", pt = "2/2",
        text = """
            Flying
            When this creature enters, target player loses 2 life and you gain 2 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, loseLife(2, Players.Target("player")), gainLife(2), targets = listOf(targetPlayer)),
    )

    // ---- The library and the hand

    // CR 701.20a, 401.4
    @Test
    fun tidewatchSeer() = card(
        name = "Tidewatch Seer", cost = "{1}{U}", type = "Creature — Merfolk Wizard", pt = "1/3",
        text = "When this creature enters, look at the top three cards of your library. You may reveal an instant or sorcery card from among them and put it into your hand. Put the rest on the bottom of your library in any order.",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(Effect.LookAt(Objects.LibraryCards(of = Players.You, count = n(3), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(instant, sorcery), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Library, position = -1)),
    )

    // CR 401.4
    @Test
    fun leafThroughPages() = card(
        name = "Leaf Through Pages", cost = "{U}", type = "Sorcery",
        text = "Look at the top five cards of your library, then put them back in any order.",
    ) parsesTo abilities(
        spell(doing(Effect.LookAt(Objects.LibraryCards(of = Players.You, count = n(5), fromTop = true), Players.You, bind = "seen")),
            doing(Effect.Reorder(Objects.Bound("seen"), chooser = Players.You))),
    )

    // CR 118.9, 601.3
    @Test
    fun limitlessInsight() = card(
        name = "Limitless Insight", cost = "{7}{U}{U}{U}", type = "Enchantment",
        text = "You may cast spells from your hand without paying their mana costs.",
    ) parsesTo abilities(
        static(Mechanic.MayPlay(Zone.Hand, PlayKind.Cast, withoutPaying = true, holder = PlayerFilter.You),
            affects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))),
    )

    // ---- Power and toughness

    // CR 611.3a, 613.4c, 702.15b: any Plains, basic or not (CR 205.3i)
    @Test
    fun frostfeatherAven() = card(
        name = "Frostfeather Aven", cost = "{2}{U}", type = "Creature — Bird Wizard", pt = "2/1",
        text = """
            Flying
            This creature gets +1/+1 as long as you control a Plains.
            {W}: This creature gains lifelink until end of turn. (Damage dealt by this creature also causes you to gain that much life.)
        """,
    ) parsesTo abilities(Keyword.Flying, biggerWithA("Plains"), activated(manaCost("{W}"), gains(Objects.Self, Keyword.Lifelink)))

    // CR 613.1f, 613.4c
    @Test
    fun captainOfTheLongVigil() = card(
        name = "Captain of the Long Vigil", cost = "{4}{W}{W}", type = "Creature — Human Soldier", pt = "3/3",
        text = """
            Vigilance (Attacking doesn't cause this creature to tap.)
            Other Soldier creatures you control get +1/+1 and have vigilance.
            When this creature enters, create three 1/1 white Soldier creature tokens.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(pt(1, 1), has(Keyword.Vigilance), affects = Objects.Each(and(another, sub("Soldier"), creature, you))),
        triggered(entersSelf, create(soldier, n(3))),
    )

    // CR 613.4c, 605.1a: every Elf you control counts for the mana, this one too
    @Test
    fun archdruidOfTheElderGrove() = card(
        name = "Archdruid of the Elder Grove", cost = "{1}{G}{G}", type = "Creature — Elf Druid", pt = "2/2",
        text = """
            Other Elf creatures you control get +1/+1.
            {T}: Add {G} for each Elf you control.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, sub("Elf"), creature, you))),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{G}")!!, times = count(and(sub("Elf"), you)))), Players.You))),
    )

    // CR 611.3a, 613.4c, 702.10b
    @Test
    fun flintmaneBoar() = card(
        name = "Flintmane Boar", cost = "{1}{G}", type = "Creature — Boar", pt = "2/2",
        text = """
            This creature gets +1/+1 as long as you control a Mountain.
            {R}: This creature gains haste until end of turn. (It can attack and {T} this turn.)
        """,
    ) parsesTo abilities(biggerWithA("Mountain"), activated(manaCost("{R}"), gains(Objects.Self, Keyword.Haste)))

    // CR 611.3a, 613.4c, 509.1b
    @Test
    fun quaysideBandit() = card(
        name = "Quayside Bandit", cost = "{2}{B}", type = "Creature — Human Rogue", pt = "2/2",
        text = """
            This creature gets +1/+1 as long as you control an Island.
            {1}{U}: This creature can't be blocked this turn.
        """,
    ) parsesTo abilities(biggerWithA("Island"), activated(manaCost("{1}{U}"), untilEndOfTurn(Objects.Self, Mechanic.CantBeBlocked)))

    // CR 611.3a, 102.2, 404.1: one opponent's own graveyard holds ten, not several opponents' together
    @Test
    fun phantasmOfLostPages() = card(
        name = "Phantasm of Lost Pages", cost = "{U}", type = "Creature — Illusion", pt = "1/1",
        text = """
            Flying
            This creature gets +4/+4 as long as an opponent has ten or more cards in their graveyard.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(pt(4, 4), condition = Condition.PlayerExists(PlayerFilter.And(listOf(PlayerFilter.Opponent, PlayerFilter.Where(Condition.Exists(
            and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Tested))), atLeast = 10)))), atLeast = 1)),
    )

    // CR 611.3a, 613.4c, 702.19b
    @Test
    fun garlandedElephant() = card(
        name = "Garlanded Elephant", cost = "{3}{W}", type = "Creature — Elephant", pt = "3/3",
        text = """
            This creature gets +1/+1 as long as you control a Forest.
            {G}: This creature gains trample until end of turn. (It can deal excess combat damage to the player or planeswalker it's attacking.)
        """,
    ) parsesTo abilities(biggerWithA("Forest"), activated(manaCost("{G}"), gains(Objects.Self, Keyword.Trample)))

    // CR 201.2, 613.4c
    @Test
    fun duskpackWolf() {
        val others = count(and(another, creature, you, ObjectFilter.Named("Duskpack Wolf")))
        card(
            name = "Duskpack Wolf", cost = "{1}{G}", type = "Creature — Wolf", pt = "2/2",
            text = "This creature gets +1/+1 for each other creature you control named Duskpack Wolf.",
        ) parsesTo abilities(static(Mechanic.ModifyPowerToughness(others, others)))
    }
}
