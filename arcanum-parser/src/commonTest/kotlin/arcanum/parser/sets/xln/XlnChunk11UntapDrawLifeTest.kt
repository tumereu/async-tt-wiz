package arcanum.parser.sets.xln

import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.PlayerFilter
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.api.Color
import arcanum.api.Choice
import arcanum.api.Destination
import arcanum.api.ObjectFilter
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** XLN chunk 11: a permanent that doesn't untap (CR 502.3), drawing, entering that triggers nothing (CR 603.6a), abilities while you control a
 * creature type (CR 611.3a), gaining and losing life (CR 119.3), and looking at the top of the library (CR 401.4). */
class XlnChunk11UntapDrawLifeTest {
    private val dinosaur = sub("Dinosaur")
    private val vampire = sub("Vampire")
    private val drainOne = arrayOf(Step.Do(Effect.LoseLife(Players.Target("opponent"), n(1))), gainLife(1))

    // ---- Doesn't untap

    // CR 502.3, 117.3 (the optional discard is paid as a cost of "if you do", CR 608.2c), 120.3
    @Test
    fun ornateSiegecannon() = card(
        name = "Ornate Siegecannon",
        cost = "{2}",
        type = "Artifact",
        text = """
            This artifact doesn't untap during your untap step.
            {4}, {T}: This artifact deals 2 damage to any target.
            At the beginning of your upkeep, you may discard a card. If you do, untap this artifact.
        """,
    ) parsesTo abilities(
        static(Mechanic.DoesntUntap),
        activated(cost(mana("{4}"), tap), damage(2, toAny), targets = listOf(anyTarget)),
        triggered(yourUpkeep, Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"), ifThen(Condition.Did("paid"), untapIt(Objects.Self))),
    )

    // ---- Draw

    // CR 115.1, 603.2: becoming a target of an opponent's spell or ability, for any creature you control
    @Test
    fun mouldersRefuge() = card(
        name = "Moulders' Refuge",
        cost = "{G}",
        type = "Enchantment",
        text = "Whenever a creature you control becomes the target of a spell or ability an opponent controls, you may draw a card.",
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesTarget(creatureYouControl, opponents)), Step.May(listOf(draw(1)), Players.You)),
    )

    // CR 608.2c: an instant's lines are its instructions in order
    @Test
    fun riteOfRenewalBreath() = card(
        name = "Rite of Renewal Breath",
        cost = "{2}{W}",
        type = "Instant",
        text = """
            You gain 4 life.
            Draw a card.
        """,
    ) parsesTo abilities(spell(gainLife(4), draw(1)))

    // ---- Entering doesn't trigger

    // CR 603.6a: no enters ability triggers for a creature entering, its own included
    @Test
    fun sunbridgeHonorWarden() = card(
        name = "Sunbridge Honor Warden",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "1/3",
        text = "Creatures entering don't cause abilities to trigger.",
    ) parsesTo abilities(
        static(Mechanic.EventDoesntTrigger(EventPattern.ZoneChange(creature, to = Zone.Battlefield))),
    )

    // ---- Abilities as long as you control a creature type

    // CR 611.3a, 702.4
    @Test
    fun imperialSaddleLancer() = card(
        name = "Imperial Saddle-Lancer",
        cost = "{W}",
        type = "Creature — Human Knight",
        pt = "1/1",
        text = "This creature has double strike as long as you control a Dinosaur.",
    ) parsesTo abilities(
        static(has(Keyword.DoubleStrike), condition = Condition.Exists(and(dinosaur, you), 1)),
    )

    // CR 611.3a, 702.9
    @Test
    fun skywingRiderKnight() = card(
        name = "Skywing Rider Knight",
        cost = "{3}{W}",
        type = "Creature — Human Knight",
        pt = "3/3",
        text = "This creature has flying as long as you control a Dinosaur.",
    ) parsesTo abilities(
        static(has(Keyword.Flying), condition = Condition.Exists(and(dinosaur, you), 1)),
    )

    // CR 611.3a: "another Merfolk" doesn't count this creature
    @Test
    fun tideshaperNovice() = card(
        name = "Tideshaper Novice",
        cost = "{1}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/1",
        text = "This creature has flying as long as you control another Merfolk.",
    ) parsesTo abilities(
        static(has(Keyword.Flying), condition = Condition.Exists(and(another, sub("Merfolk"), you), 1)),
    )

    // CR 611.3a, 702.10 (haste), 111.1, 702.19 (trample)
    @Test
    fun regisaurMatriarch() = card(
        name = "Regisaur Matriarch",
        cost = "{3}{R}{G}",
        type = "Creature — Dinosaur",
        pt = "4/4",
        text = """
            Other Dinosaurs you control have haste.
            When this creature enters, create a 3/3 green Dinosaur creature token with trample.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Haste), affects = Objects.Each(and(another, dinosaur, you))),
        triggered(entersSelf, create(creatureToken("Dinosaur", listOf(Color.Green), 3, 3, listOf(Keyword.Trample)))),
    )

    // ---- Gain life

    // CR 701.20a, 117.3: the reveal is the optional cost of "if you do"; CR 701.23a: search, reveal, to hand, shuffle
    @Test
    fun acolyteOfTheRisingSun() = card(
        name = "Acolyte of the Rising Sun",
        cost = "{W}",
        type = "Creature — Human Cleric",
        pt = "1/1",
        text = """
            At the beginning of your upkeep, you may reveal a Dinosaur card from your hand. If you do, you gain 2 life.
            {3}{W}{W}, Sacrifice this creature: Search your library for a Dinosaur card, reveal it, put it into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep,
            Step.Pay(Cost(listOf(CostPart.Reveal(CostObjects.Choose(dinosaur, n(1))))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), gainLife(2))),
        activated(cost(mana("{3}{W}{W}"), sacrificeSelf), search(dinosaur, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 107.3a (X announced, twice X gained), 401.4 (its owner's library, at the bottom), 608.2n (it doesn't go to the graveyard)
    @Test
    fun crimsonSacramentRite() = card(
        name = "Crimson Sacrament Rite",
        cost = "{X}{W}{W}",
        type = "Instant",
        text = "You gain twice X life. Put Crimson Sacrament Rite on the bottom of its owner's library.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.GainLife(Players.You, Value.Times(Value.Announced("X"), 2))),
            move(Objects.Self, Zone.Library, position = -1),
            announced = listOf("X"),
        ),
    )

    // CR 603.6a, 608.2h: the entering creature's toughness as it is on the battlefield, this creature's own included
    @Test
    fun greeningSunsAvatar() = card(
        name = "Greening Sun's Avatar",
        cost = "{5}{G}{G}",
        type = "Creature — Dinosaur Avatar",
        pt = "5/5",
        text = "Whenever this creature or another creature you control enters, you gain life equal to that creature's toughness.",
    ) parsesTo abilities(
        triggered(enters(or(ObjectFilter.Is(Objects.Self), and(another, creature, you))),
            Step.Do(Effect.GainLife(Players.You, Value.Of(NumericProperty.Toughness, Objects.EventObject(EventRole.After), Combine.Single)))),
    )

    // ---- Look

    // CR 401.4, 701.20a: the revealed card to the hand, the rest on the bottom in any order
    @Test
    fun communeWithRaptors() = card(
        name = "Commune with Raptors",
        cost = "{G}",
        type = "Sorcery",
        text = "Look at the top five cards of your library. You may reveal a Dinosaur or land card from among them and put it into your hand. Put the rest on the bottom of your library in any order.",
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(or(dinosaur, land), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1))),
        ),
    )

    // ---- Lose life

    // CR 119.3, 608.2h: the count of Vampires as the ability resolves, this creature included
    @Test
    fun prelateOfTheBloodsworn() = card(
        name = "Prelate of the Bloodsworn",
        cost = "{3}{B}{B}",
        type = "Creature — Vampire Cleric",
        pt = "3/3",
        text = "When this creature enters, target opponent loses 1 life for each Vampire you control.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.Do(Effect.LoseLife(Players.Target("opponent"), count(and(vampire, you)))), targets = listOf(targetOpponent)),
    )

    // CR 602.2, 119.3, 702.9
    @Test
    fun plagueWardenImp() = card(
        name = "Plague Warden Imp",
        cost = "{B}",
        type = "Creature — Bat Imp",
        pt = "1/1",
        text = """
            Flying
            {7}{B}, {T}, Sacrifice this creature: Target opponent loses 4 life and you gain 4 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{7}{B}"), tap, sacrificeSelf), Step.Do(Effect.LoseLife(Players.Target("opponent"), n(4))), gainLife(4),
            targets = listOf(targetOpponent)),
    )

    // CR 603.6a, 119.3, 605.1a (a mana ability)
    @Test
    fun hierarchsGoblet() = card(
        name = "Hierarch's Goblet",
        cost = "{3}",
        type = "Artifact",
        text = """
            When this artifact enters, target opponent loses 1 life and you gain 1 life.
            {T}: Add {C}.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, *drainOne, targets = listOf(targetOpponent)),
        tapForColorless,
    )

    // CR 508.1m, 603.2: each Vampire you control attacking triggers it once
    @Test
    fun sanctumStalker() = card(
        name = "Sanctum Stalker",
        cost = "{2}{B}{B}",
        type = "Creature — Vampire Knight",
        pt = "3/4",
        text = "Whenever a Vampire you control attacks, each opponent loses 1 life and you gain 1 life.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(and(vampire, you))), Step.Do(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), n(1))), gainLife(1)),
    )

    // CR 702.9, 603.6a, 119.3
    @Test
    fun skyrouteBloodletter() = card(
        name = "Skyroute Bloodletter",
        cost = "{2}{B}",
        type = "Creature — Vampire Soldier",
        pt = "2/2",
        text = """
            Flying
            When this creature enters, target opponent loses 1 life and you gain 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, *drainOne, targets = listOf(targetOpponent)),
    )
}
