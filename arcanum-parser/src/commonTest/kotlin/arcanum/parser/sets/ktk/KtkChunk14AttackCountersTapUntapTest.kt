package arcanum.parser.sets.ktk

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KTK chunk 14: creatures that must attack, +1/+1 counters, a reveal, a search, and permanents tapped and untapped. */
class KtkChunk14AttackCountersTapUntapTest {
    private val nontokenCreature = and(not(token), creature)

    // CR 508.1d
    @Test
    fun sandblownRusher() = card(
        name = "Sandblown Rusher", cost = "{1}{R}", type = "Creature — Human Berserker", pt = "2/2",
        text = """
            Haste
            This creature attacks each combat if able.
        """,
    ) parsesTo abilities(Keyword.Haste, static(Mechanic.MustAttack()))

    // CR 508.1d, 603.10a; Audit (unsure): the damage it dealt this turn to any recipient, the dying creature being the one dealt it: a false alarm
    @Test
    fun gorakSkullbreaker() = card(
        name = "Gorak Skullbreaker", cost = "{2}{R}{W}{B}", type = "Legendary Creature — Orc Warrior", pt = "7/2",
        text = """
            Haste
            Gorak attacks each combat if able.
            During your turn, Gorak has indestructible.
            Whenever a creature dealt damage by Gorak this turn dies, put a +1/+1 counter on Gorak.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        static(Mechanic.MustAttack()),
        static(has(Keyword.Indestructible), condition = Condition.YourTurn),
        triggered(dies(and(creature, ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter()), role = EventRole.Object))),
            counters(Objects.Self)),
    )

    // CR 603.6a, 603.10a, 111.1
    @Test
    fun dunescaleAscendancy() = card(
        name = "Dunescale Ascendancy", cost = "{W}{B}{G}", type = "Enchantment",
        text = """
            When this enchantment enters, put a +1/+1 counter on each creature you control.
            Whenever a nontoken creature you control dies, create a 1/1 white Spirit creature token with flying.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, counters(Objects.Each(creatureYouControl))),
        triggered(dies(and(nontokenCreature, you)), create(creatureToken("Spirit", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Flying)))),
    )

    // CR 608.2d, 702.16a
    @Test
    fun trialOfFortitude() = card(
        name = "Trial of Fortitude", cost = "{1}{W}", type = "Instant",
        text = "Put a +1/+1 counter on target creature you control. It gains protection from the color of your choice until end of turn. " +
            "(It can't be blocked, targeted, dealt damage, enchanted, or equipped by anything of that color.)",
    ) parsesTo abilities(
        spell(
            counters(target("creature")),
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            gains(target("creature"), Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))),
            targets = listOf(slot("creature", creatureYouControl)),
        ),
    )

    // CR 603.2c, 404.1: once for the cards exiled together, as many counters as cards
    @Test
    fun gravefeastVizier() = card(
        name = "Gravefeast Vizier", cost = "{2}{B}{G}{U}", type = "Creature — Demon", pt = "4/4",
        text = "Whenever one or more cards are put into exile from your graveyard, put that many +1/+1 counters on this creature.",
    ) parsesTo abilities(
        triggered(Trigger.On(EventPattern.ZoneChange(and(cardFilter, ObjectFilter.OwnedBy(PlayerFilter.You)), from = Zone.Graveyard, to = Zone.Exile), oneOrMore = true),
            counters(Objects.Self, Value.Count(Objects.EventObject(EventRole.After)))),
    )

    // CR 701.20a, 701.9b
    @Test
    fun contemptuousGlare() = card(
        name = "Contemptuous Glare", cost = "{B}", type = "Sorcery",
        text = "Target opponent reveals their hand. You choose a creature or planeswalker card from it. That player discards that card.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), bind = "revealed")),
            Step.Choose(Choice.Objects(or(creature, ObjectFilter.Type(CardType.Planeswalker)), n(1), n(1), from = Objects.Bound("revealed")),
                bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"))),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 603.4 (the "if" is an intervening one), 708.2a, 708.8
    @Test
    fun trailOfHiddenThings() = card(
        name = "Trail of Hidden Things", cost = "{1}{G}", type = "Enchantment",
        text = """
            Whenever a face-down creature you control enters, you may search your library for a basic land card, reveal it, put it into your hand, then shuffle.
            Whenever a permanent you control is turned face up, if it's a creature, it gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(enters(and(ObjectFilter.HasStatus(Status.FaceDown), creature, you)),
            Step.May(listOf(search(basicLand(), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle), Players.You)),
        triggered(on(EventPattern.TurnedFaceUp(and(permanentFilter, you))), pump(Objects.EventObject(EventRole.Object), 2, 2),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Object), creature)),
    )

    // CR 502.3, 608.2c
    @Test
    fun iceboundMoment() = card(
        name = "Icebound Moment", cost = "{2}{U}", type = "Instant",
        text = """
            Tap target creature. It doesn't untap during its controller's next untap step.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(tapIt(target("creature")), doesntUntapNext(target("creature")), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 702.3b, 602.1a
    @Test
    fun gleamingRamparts() = card(
        name = "Gleaming Ramparts", cost = "{4}{W}", type = "Creature — Wall", pt = "0/7",
        text = """
            Defender
            {1}{W}, {T}: Tap target creature.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(mana("{1}{W}"), tap), tapIt(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 118.12; Audit (unsure): the payment is optional (not mandatory) and the rest depends on it: a false alarm
    @Test
    fun hushedMeditation() = card(
        name = "Hushed Meditation", cost = "{2}{U}", type = "Enchantment",
        text = "Whenever you cast a noncreature spell, you may pay {1}. If you do, tap target creature an opponent controls and it doesn't untap " +
            "during its controller's next untap step.",
    ) parsesTo abilities(
        triggered(youCast(noncreatureSpell),
            Step.Pay(cost(mana("{1}")), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), tapIt(target("creature")), doesntUntapNext(target("creature"))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 700.2d: the modes' targets are their own
    @Test
    fun emberfrost() = card(
        name = "Emberfrost", cost = "{1}{U}{R}", type = "Instant",
        text = """
            Choose one or both —
            • Tap target creature.
            • Emberfrost deals 2 damage to target creature.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(tapIt(target("creature")), targets = listOf(slot("creature", creature))),
            mode(damage(2, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
            max = 2,
        ))),
    )

    // CR 608.2c, 611.2c
    @Test
    fun risingHeronTechnique() = card(
        name = "Rising Heron Technique", cost = "{3}{U}{R}{W}", type = "Instant",
        text = "Untap all creatures you control. They gain flying and double strike until end of turn.",
    ) parsesTo abilities(
        spell(untapIt(Objects.Each(creatureYouControl)), gains(Objects.Each(creatureYouControl), Keyword.Flying, Keyword.DoubleStrike)),
    )

    // CR 502.3
    @Test
    fun tuskplateBastion() = card(
        name = "Tuskplate Bastion", cost = "{2}{W}{B}{G}", type = "Creature — Elephant", pt = "5/7",
        text = "Untap each creature you control with a +1/+1 counter on it during each other player's untap step.",
    ) parsesTo abilities(
        static(Mechanic.UntapsDuringOtherUntapSteps, affects = Objects.Each(and(creature, you, withP1p1))),
    )

    // CR 608.2h, 701.21a; Audit (unsure): a sacrifice cost takes only permanents its payer controls, so the filter needn't say so: a false alarm
    @Test
    fun gravemireMaw() = card(
        name = "Gravemire Maw", cost = "{4}{B}", type = "Creature — Zombie Crocodile", pt = "4/4",
        text = """
            Defender
            {1}{G}, Sacrifice another creature: You gain life equal to the sacrificed creature's toughness.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(mana("{1}{G}"), sacrificeA(and(another, creature), preBind = "sacrificed")),
            doing(Effect.GainLife(Players.You, toughness(Objects.Bound("sacrificed"))))),
    )

    // CR 608.2c, 608.2h; Audit (unsure): what the destroyed creature blocked is read from this combat's history: a false alarm
    @Test
    fun unhorseTheVanguard() = card(
        name = "Unhorse the Vanguard", cost = "{R}{W}", type = "Instant",
        text = "Destroy target blocking creature. Creatures that were blocked by that creature this combat gain trample until end of turn.",
    ) parsesTo abilities(
        spell(
            destroy(target("creature")),
            doing(Effect.ApplyMechanics(listOf(has(Keyword.Trample)), Affected.Objects(Objects.Each(and(creature,
                ObjectFilter.ThisCombat(EventPattern.Block(ObjectFilter.Is(target("creature")), ObjectFilter.Any), role = EventRole.OtherCombatant)))),
                Duration.EndOfTurn)),
            targets = listOf(slot("creature", and(ObjectFilter.HasStatus(Status.Blocking), creature))),
        ),
    )
}
