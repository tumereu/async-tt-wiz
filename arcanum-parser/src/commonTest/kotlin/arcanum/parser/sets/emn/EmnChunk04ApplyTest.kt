package arcanum.parser.sets.emn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Eldritch Moon chunk 04: pumps, granted keywords and other effects until end of turn, on triggers, activations and instants. */
class EmnChunk04ApplyTest {
    private val human = sub("Human")
    private val spirit = sub("Spirit")
    private val vampire = sub("Vampire")
    private val aCreature = slot("creature", creature)
    private val spiritToken = creatureToken("Spirit", listOf(Color.White), 1, 1, listOf(Keyword.Flying))

    // CR 603.2b (your turn's combat only), 702.4
    @Test
    fun crimsonHaze() = card(
        name = "Crimson Haze",
        cost = "{3}{R}",
        type = "Enchantment",
        text = "At the beginning of combat on your turn, target creature you control gains double strike until end of turn.",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn, gains(target("creature"), Keyword.DoubleStrike), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 608.2c (its power after the pump), 120.7 (the creature is the source); "you don't control": in a multiplayer game anyone else's
    @Test
    fun vantageShot() = card(
        name = "Vantage Shot",
        cost = "{2}{G}",
        type = "Instant",
        text = "Target creature you control gets +1/+1 until end of turn. It deals damage equal to its power to target creature you don't control.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 1, 1),
            damage(power(target("creature")), toObjects(target("creature you don't control")), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl),
                slot("creature you don't control", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))))),
        ),
    )

    // CR 508.1k (an attacking creature, whoever controls it), 205.3m
    @Test
    fun waypostBlesser() = card(
        name = "Waypost Blesser",
        cost = "{G}",
        type = "Creature — Human Cleric",
        pt = "1/2",
        text = "{G}, {T}: Target attacking Human gets +1/+1 until end of turn.",
    ) parsesTo abilities(
        activated(cost(mana("{G}"), tap), pump(target("Human"), 1, 1), targets = listOf(slot("Human", and(attacking, human)))),
    )

    // CR 611.2c: "other creatures you control" as the ability resolves
    @Test
    fun mournfulShieldbearer() = card(
        name = "Mournful Shieldbearer",
        cost = "{2}{W}",
        type = "Creature — Spirit Soldier",
        pt = "2/3",
        text = """
            Flash
            When this creature enters, other creatures you control get +0/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, pump(Objects.Each(and(another, creature, you)), 0, 1)),
    )

    // CR 702.118, 502.3: the creature isn't tapped, it only stays as it is through that untap step
    @Test
    fun mistboundWalker() = card(
        name = "Mistbound Walker",
        cost = "{1}{U}",
        type = "Creature — Spirit",
        pt = "1/3",
        text = """
            Skulk (This creature can't be blocked by creatures with greater power.)
            When this creature enters, target creature an opponent controls doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        Keyword.Skulk,
        triggered(entersSelf, doesntUntapNext(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 118.12: a cost paid as the ability resolves is optional ("you may"), and "if you do" asks whether it was paid
    @Test
    fun bloodrageReveler() = card(
        name = "Bloodrage Reveler",
        cost = "{1}{R}",
        type = "Creature — Vampire Berserker",
        pt = "1/2",
        text = """
            Trample
            At the beginning of combat on your turn, you may discard a card. If you do, this creature gets +3/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(beginningOfCombatOnYourTurn,
            Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), pump(Objects.Self, 3, 0))),
    )

    // CR 509.1a, 611.2a ("until end of turn" and "this turn" are one duration, 514.2)
    @Test
    fun yieldNoStep() = card(
        name = "Yield No Step",
        cost = "{3}{W}",
        type = "Instant",
        text = "Target creature gets +2/+6 until end of turn and can block any number of creatures this turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 6, Mechanic.CanBlockAnyNumber), targets = listOf(aCreature)),
    )

    // CR 603.6a, 115.1d: any creature, itself included
    @Test
    fun wardenOfWayfarers() = card(
        name = "Warden of Wayfarers",
        cost = "{1}{W}",
        type = "Creature — Spirit Cleric",
        pt = "2/2",
        text = "When this creature enters, target creature gets +1/+1 until end of turn.",
    ) parsesTo abilities(triggered(entersSelf, pump(target("creature"), 1, 1), targets = listOf(aCreature)))

    // CR 611.2c, 702.15
    @Test
    fun egretsOathChampion() = card(
        name = "Egret's Oath Champion",
        cost = "{2}{G}{W}",
        type = "Creature — Human Knight",
        pt = "3/3",
        text = """
            Flash
            Lifelink
            When this creature enters, other Humans you control get +1/+1 and gain lifelink until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Lifelink,
        triggered(entersSelf, pump(Objects.Each(and(another, human, you)), 1, 1, has(Keyword.Lifelink))),
    )

    // CR 508.5 (the player this creature attacks), 509.1c (a requirement to block), 603.2b (every turn's end step)
    @Test
    fun recklessImps() = card(
        name = "Reckless Imps",
        cost = "{2}{R}{R}",
        type = "Creature — Devil",
        pt = "6/1",
        text = """
            Trample, haste
            When this creature attacks, up to one target creature defending player controls blocks it this combat if able.
            At the beginning of the end step, sacrifice this creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample, Keyword.Haste,
        triggered(attacksSelf,
            Step.Bind(Objects.EventObject(EventRole.Object), "attacker"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MustBlock(ObjectFilter.Is(Objects.Bound("attacker")))), Affected.Objects(target("creature")),
                Duration.EndOfCombat)),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self)))), min = 0))),
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), sacrificeIt),
    )

    // CR 603.2, 701.6a, 118.12a ("unless"): X is its power as it last existed on the battlefield (CR 608.2h)
    @Test
    fun cryptDrifter() = card(
        name = "Crypt Drifter",
        cost = "{U}",
        type = "Creature — Spirit",
        pt = "1/1",
        text = """
            Flying
            Whenever another Spirit you control enters, this creature gets +1/+1 until end of turn.
            Sacrifice this creature: Counter target instant or sorcery spell unless its controller pays {X}, where X is this creature's power.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(enters(and(another, spirit, you)), pump(Objects.Self, 1, 1)),
        activated(cost(sacrificeSelf),
            Step.Pay(cost(CostPart.Mana(ManaCost.parse("{X}")!!, x = power(Objects.Self))), payer = Players.ControllerOf(target("spell")), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
            targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter)))),
    )

    // CR 603.7c (a delayed trigger watching that creature this turn), 111.4, 105.2c (colorless)
    @Test
    fun unearthlyFlare() = card(
        name = "Unearthly Flare",
        cost = "{R}",
        type = "Instant",
        text = "Target creature gets +1/+0 until end of turn. When that creature dies this turn, create a 3/2 colorless Eldrazi Horror creature token.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 1, 0),
            doing(Effect.CreateDelayedTrigger(dies(ObjectFilter.Is(target("creature"))), Instructions(steps = listOf(create(eldraziHorror))),
                duration = Duration.EndOfTurn)),
            targets = listOf(aCreature)),
    )

    // CR 603.2, 602.1a (exiling the card is part of the cost)
    @Test
    fun hallowerOfSouls() = card(
        name = "Hallower of Souls",
        cost = "{3}{W}",
        type = "Creature — Human Cleric",
        pt = "2/3",
        text = """
            Whenever another creature you control enters, this creature gets +1/+1 until end of turn.
            {2}{W}, Exile a creature card from your graveyard: Create a 1/1 white Spirit creature token with flying.
        """,
    ) parsesTo abilities(
        triggered(enters(and(another, creature, you)), pump(Objects.Self, 1, 1)),
        activated(cost(mana("{2}{W}"), CostPart.Exile(CostObjects.Choose(creature, n(1)), from = Zone.Graveyard)), create(spiritToken)),
    )

    // CR 611.2c, 702.12b
    @Test
    fun unselfishShade() = card(
        name = "Unselfish Shade",
        cost = "{1}{W}",
        type = "Creature — Spirit Cleric",
        pt = "2/1",
        text = """
            Flying
            Sacrifice this creature: Creatures you control gain indestructible until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(sacrificeSelf), gains(Objects.Each(creatureYouControl), Keyword.Indestructible)),
    )

    // CR 611.2c; a creature with both types is one creature, pumped once
    @Test
    fun shadeOfTheChase() = card(
        name = "Shade of the Chase",
        cost = "{1}{G}{G}",
        type = "Creature — Wolf Spirit",
        pt = "3/3",
        text = """
            Flash
            When this creature enters, each other creature you control that's a Wolf or a Werewolf gets +0/+3 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, pump(Objects.Each(and(another, creature, you, or(sub("Wolf"), sub("Werewolf")))), 0, 3)),
    )

    // CR 508.1m
    @Test
    fun resoluteCathar() = card(
        name = "Resolute Cathar",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "2/1",
        text = "Whenever this creature attacks, it gets +0/+2 until end of turn.",
    ) parsesTo abilities(triggered(attacksSelf, pump(Objects.Self, 0, 2)))

    // CR 602.5b (once each turn), 611.2c: Vampires you control, itself included
    @Test
    fun damnedOfVoldaren() = card(
        name = "Damned of Voldaren",
        cost = "{B}{B}",
        type = "Creature — Vampire Horror",
        pt = "2/2",
        text = "Discard a card: Vampires you control get +1/+1 until end of turn. Activate only once each turn.",
    ) parsesTo abilities(
        activated(cost(discardACard), pump(Objects.Each(and(vampire, you)), 1, 1), rules = anyTime.copy(perTurn = 1)),
    )
}
