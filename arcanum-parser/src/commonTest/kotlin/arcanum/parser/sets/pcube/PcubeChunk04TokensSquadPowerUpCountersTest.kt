package arcanum.parser.sets.pcube

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** PCUBE chunk 04: tokens, squad, power-up and counters. Invented names, the real cards' oracle text. */
class PcubeChunk04TokensSquadPowerUpCountersTest {
    /** The creature a "becomes blocked" trigger is about (CR 509.3c). */
    private val blocked: Objects = Objects.EventObject(EventRole.Object)
    private fun blockingIt(): Value = count(and(creature, ObjectFilter.Blocking(blocked)))

    // CR 702.193a, 402.1: as many counters as cards in hand as the ability resolves
    @Test
    fun wexley() = card(
        name = "Wexley, Gamma Prodigy",
        cost = "{1}{G/U}",
        type = "Legendary Creature — Gamma Scientist Hero",
        text = """
            When Wexley enters, draw a card.
            Power-up — {4}{G/U}: Put a +1/+1 counter on Wexley for each card in your hand. (Activate each power-up ability only once. Reduce the cost by his mana cost if he entered this turn.)
        """,
        pt = "1/1",
    ) parsesTo abilities(
        triggered(entersSelf, draw(1)),
        powerUp("{4}{G/U}", counters(Objects.Self, Value.HandSize(Players.You))),
    )

    // CR 702.193a, 608.2c, 608.2h: the counters first, then the creatures are counted, this one among them
    @Test
    fun tallow() = card(
        name = "Tallow, Towering Hand",
        cost = "{1}{G}",
        type = "Legendary Creature — Human Scientist Hero",
        text = """
            Reach (This creature can block creatures with flying.)
            Power-up — {4}{G}: Put two +1/+1 counters on Tallow. Then draw a card for each creature you control with power 4 or greater. (Activate each power-up ability only once. Reduce the cost by his mana cost if he entered this turn.)
        """,
        pt = "2/2",
    ) parsesTo abilities(
        Keyword.Reach,
        powerUp("{4}{G}",
            counters(Objects.Self, 2),
            doing(Effect.Draw(Players.You, count(and(creature, you, power(Comparison.AtLeast, 4)))))),
    )

    // CR 702.157a, 201.2: every creature you control with that name, itself included
    @Test
    fun perryReplica() = card(
        name = "Perry Replica",
        cost = "{1}{W}",
        type = "Creature — Human Citizen",
        text = """
            Squad {2} (As an additional cost to cast this spell, you may pay {2} any number of times. When this creature enters, create that many tokens that are copies of it.)
            Whenever this creature attacks, each creature you control named Perry Replica gets +1/+0 until end of turn.
        """,
        pt = "1/3",
    ) parsesTo abilities(
        Keyword.Squad(manaCost("{2}")),
        triggered(attacksSelf, pump(Objects.Each(and(creature, you, ObjectFilter.Named("Perry Replica"))), 1, 0)),
    )

    // CR 702.157a, 207.2d: the flavor word has no rules meaning
    @Test
    fun voidstepSkulker() = card(
        name = "Voidstep Skulker",
        cost = "{2}{U}",
        type = "Artifact Creature — Human Soldier",
        text = """
            Flash
            Squad {2} (As an additional cost to cast this spell, you may pay {2} any number of times. When this creature enters, create that many tokens that are copies of it.)
            Benediction of the Omnissiah — When this creature enters, draw a card.
        """,
        pt = "1/2",
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Squad(manaCost("{2}")),
        triggered(entersSelf, draw(1), abilityWord = "Benediction of the Omnissiah"),
    )

    // CR 603.2, 603.6a, 603.6c: one ability with two events
    @Test
    fun marisel() = card(
        name = "Marisel, Tide Drover",
        cost = "{3}{U}",
        type = "Legendary Creature — Human Wizard",
        text = """
            When Marisel enters or dies, create a 1/1 blue Jellyfish creature token with flying.
            Creatures you control with flying get +1/+1.
        """,
        pt = "2/2",
    ) parsesTo abilities(
        triggered(
            Trigger.On(listOf(
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard))),
            create(creatureToken("Jellyfish", listOf(Color.Blue), 1, 1, abilities = listOf(Keyword.Flying))),
        ),
        static(pt(1, 1), affects = Objects.Each(and(creature, you, kw(Keyword.Flying)))),
    )

    // CR 111.4, 118.3: Kithkin of any kind pay, tapped by the cost
    @Test
    fun skyramWarden() = card(
        name = "Skyram Warden",
        cost = "{3}{W}{W}",
        type = "Creature — Giant Warrior Ranger",
        text = """
            When this creature enters, create three 1/1 white Kithkin Soldier creature tokens.
            Tap three untapped Kithkin you control: This creature gets +2/+0 and gains flying until end of turn.
        """,
        pt = "3/3",
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Kithkin Soldier", listOf(Color.White), 1, 1), n(3))),
        activated(cost(CostPart.TapObjects(CostObjects.Choose(sub("Kithkin"), count = n(3)))),
            pump(Objects.Self, 2, 0, has(Keyword.Flying))),
    )

    // CR 604.2, 102.1, 702.124a
    @Test
    fun sabela() = card(
        name = "Sabela of the Iron Pride",
        cost = "{2}{W}",
        type = "Legendary Creature — Cat Soldier",
        text = """
            During your turn, creature tokens you control get +1/+4.
            {3}{W}: Create a 1/1 white Soldier creature token.
            Partner (You can have two commanders if both have partner.)
        """,
        pt = "1/4",
    ) parsesTo abilities(
        static(pt(1, 4), affects = Objects.Each(and(creature, token, you)), condition = Condition.YourTurn),
        activated(cost(mana("{3}{W}")), create(soldier)),
        Keyword.Partner,
    )

    // CR 700.2b, 105.2c: a colorless token
    @Test
    fun nkemi() = card(
        name = "Nkemi, Forge Savant",
        cost = "{2}{W/U}",
        type = "Legendary Creature — Human Artificer Hero",
        text = """
            Vigilance
            When Nkemi enters, choose one —
            • Create a 1/1 colorless Robot Hero artifact creature token with flying.
            • Draw a card.
        """,
        pt = "2/2",
    ) parsesTo abilities(
        Keyword.Vigilance,
        Ability.Triggered(entersSelf, Instructions(modes = modes(
            mode(create(creatureToken("Robot Hero", emptyList(), 1, 1, abilities = listOf(Keyword.Flying),
                types = listOf(CardType.Artifact, CardType.Creature)))),
            mode(draw(1)),
        ))),
    )

    // CR 614.1c, 118.3: "a counter" is one of any kind; CR 608.2c: "it" is the target, which hexproof then protects
    @Test
    fun theBaron() = card(
        name = "The Baron, Rebel Lookout",
        cost = "{W}",
        type = "Legendary Creature — Human Rebel Ally",
        text = """
            The Baron enters with a +1/+1 counter on him.
            {T}, Remove a counter from The Baron: Put a +1/+1 counter on another target creature you control. It gains hexproof until end of turn. (It can't be the target of spells or abilities your opponents control.)
        """,
        pt = "0/1",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(1))))),
        activated(
            cost(tap, CostPart.RemoveCounters(kind = null, amount = n(1), from = CostObjects.Self)),
            counters(target("creature")),
            gains(target("creature"), Keyword.Hexproof),
            targets = listOf(slot("creature", and(another, creature, you))),
        ),
    )

    // CR 702.91a, 207.2c, 601.2a: a spell cast from your own hand is the only one that doesn't count (CR 400.3)
    @Test
    fun vessk() = card(
        name = "Vessk, Tyrant of Dust",
        cost = "{2}{R}{R}",
        type = "Legendary Creature — Alien Warrior",
        text = """
            Trample
            Battle cry (Whenever this creature attacks, each other attacking creature gets +1/+0 until end of turn.)
            Paradox — Whenever you cast a spell from anywhere other than your hand, create a 2/2 red Alien Warrior creature token.
        """,
        pt = "5/4",
    ) parsesTo abilities(
        Keyword.Trample,
        Keyword.BattleCry,
        triggered(
            youCast(not(ObjectFilter.And(listOf(ObjectFilter.WasCast(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))))),
            create(creatureToken("Alien Warrior", listOf(Color.Red), 2, 2)),
            abilityWord = "Paradox",
        ),
    )

    // CR 607.2a, 715.2b: the card chapter I exiled is "the exiled card" of chapters II and III; were there several, their mana values are
    // added and all return (CR 607.3); CR 400.3: the Saga and the card at once, each to its owner's hand
    @Test
    fun theRavenClanDeparts() = card(
        name = "The Raven Clan Departs",
        cost = "{2}{G}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter.)
            I — Exile a permanent card from your graveyard. You gain life equal to its mana value.
            II — Put a number of +1/+1 counters on target creature you control equal to the mana value of the exiled card.
            III — Return this Saga and the exiled card to their owner's hand.
        """,
    ) parsesTo abilities(
        chapter(1,
            Step.Choose(Choice.Objects(inYourGraveyard(permanentCard), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
            doing(Effect.GainLife(Players.You, Value.Of(NumericProperty.ManaValue, Objects.Bound("exiled"), Combine.Single)))),
        chapter(2,
            counters(target("creature"), Value.Of(NumericProperty.ManaValue, Objects.Remembered("exiled"), Combine.Total)),
            targets = listOf(slot("creature", creatureYouControl))),
        chapter(3, move(Objects.Union(listOf(Objects.Self, Objects.Remembered("exiled"))), Zone.Hand)),
    )

    // CR 509.3c, 509.1g: only the creatures blocking the creature the trigger is about, counted as it resolves (CR 608.2h)
    @Test
    fun aldricThornmane() = card(
        name = "Commander Aldric Thornmane",
        cost = "{2}{R}{G}",
        type = "Legendary Creature — Elf Warrior",
        text = "Whenever a creature you control becomes blocked, it gets +3/+3 until end of turn for each creature blocking it.",
        pt = "4/4",
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesBlocked(creatureYouControl, ObjectFilter.Any)),
            untilEndOfTurn(blocked, Mechanic.ModifyPowerToughness(Value.Times(blockingIt(), 3), Value.Times(blockingIt(), 3)))),
    )

    // CR 509.3c: the same wording about the creature itself
    @Test
    fun ramblethornBrute() = card(
        name = "Ramblethorn Brute",
        cost = "{4}{G}",
        type = "Creature — Beast",
        text = "Whenever this creature becomes blocked, it gets +1/+1 until end of turn for each creature blocking it.",
        pt = "3/4",
    ) parsesTo abilities(
        triggered(on(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), ObjectFilter.Any)),
            untilEndOfTurn(blocked, Mechanic.ModifyPowerToughness(blockingIt(), blockingIt()))),
    )
}
