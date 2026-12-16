package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 04: until-end-of-turn pumps and keyword grants in their M20 wordings (spells, activated and triggered abilities, loyalty abilities). */
class M20Chunk04ApplyTest {
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val flying = kw(Keyword.Flying.kind)
    private fun untilYourNextTurn(objects: Objects, vararg mechanics: Mechanic): Step =
        Step.Do(Effect.ApplyMechanics(mechanics.toList(), Affected.Objects(objects), Duration.UntilYourNextTurn))

    // CR 611.2a (until end of turn), 121.1 (draw); the two lines are separate steps of one spell
    @Test
    fun shrinkAndDraw() = card(
        name = "Dwindle Peek", cost = "{2}{U}", type = "Instant",
        text = """
            Target creature gets -4/-0 until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), -4, 0), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 702.2 (deathtouch)
    @Test
    fun deathtouchAndDraw() = card(
        name = "Fang Peek", cost = "{1}{B}", type = "Instant",
        text = """
            Target creature gains deathtouch until end of turn.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(gains(target("creature"), Keyword.Deathtouch), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 701.9 (discard), 608.2c (that many), 700.4 (dies), 120.3 (damage to each opponent and their planeswalkers), 611.2a
    @Test
    fun cavalierOfEmbers() = card(
        name = "Cavalier of Cinders", cost = "{2}{R}{R}{R}", type = "Creature — Elemental Knight", pt = "6/5",
        text = """
            {1}{R}: Creatures you control get +1/+0 and gain haste until end of turn.
            When this creature enters, discard any number of cards, then draw that many cards.
            When this creature dies, it deals X damage to each opponent and each planeswalker they control, where X is the number of land cards in your graveyard.
        """,
    ) parsesTo abilities(
        activated(manaCost("{1}{R}"), pump(Objects.Each(creatureYouControl), 1, 0, has(Keyword.Haste))),
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You))), n(0), null), bind = "chosen", chooser = Players.You),
            doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"), postBind = "discarded")),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("discarded"))))),
        triggered(diesSelf, damage(count(inYourGraveyard(land)), Recipients(players = Players.Each(PlayerFilter.Opponent),
            objects = Objects.Each(and(planeswalker, opponents))))),
    )

    // CR 120.2b (noncombat damage), 611.2a
    @Test
    fun spitfireOfSparks() = card(
        name = "Ember Spitfire", cost = "{2}{R}", type = "Creature — Elemental", pt = "1/3",
        text = """
            Flying
            Whenever an opponent is dealt noncombat damage, this creature gets +3/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.Opponent), combat = false, per = DamageOccurrence.Recipient)),
            pump(Objects.Self, 3, 0)),
    )

    // CR 606.3 (loyalty abilities), 106.1 (mana), 120.3, 205.3m (creature type)
    @Test
    fun novicePyromancer() = card(
        name = "Kindle, Novice Mage", cost = "{3}{R}", type = "Legendary Planeswalker — Kindle", loyalty = "5",
        text = """
            [+1]: Elementals you control get +2/+0 until end of turn.
            [−1]: Add {R}{R}.
            [−2]: Kindle deals 2 damage to any target.
        """,
    ) parsesTo abilities(
        loyalty(1, pump(Objects.Each(and(sub("Elemental"), you)), 2, 0)),
        loyalty(-1, doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}{R}")!!)), Players.You))),
        loyalty(-2, damage(2, toAny), targets = listOf(anyTarget)),
    )

    @Test
    fun darkTonic() = card(
        name = "Gloom Tonic", cost = "{1}{B}", type = "Instant", text = "Target creature gets +1/+3 until end of turn.",
    ) parsesTo abilities(spell(pump(target("creature"), 1, 3), targets = listOf(slot("creature", creature))))

    // CR 702.9 (flying), 602.5 (activation restriction)
    @Test
    fun birdGrabber() = card(
        name = "Goblin Skyseizer", cost = "{1}{R}", type = "Creature — Goblin", pt = "2/1",
        text = "{R}: This creature gains flying until end of turn. Activate only if you control a creature with flying.",
    ) parsesTo abilities(
        activated(manaCost("{R}"), gains(Objects.Self, Keyword.Flying),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You,
                condition = Condition.Exists(and(creature, flying, you), atLeast = 1))),
    )

    // CR 702.10 (haste), 702.2 ... a tap ability may be activated only when haste or no summoning sickness
    @Test
    fun smugglerWithHaste() = card(
        name = "Goblin Slipper", cost = "{2}{R}", type = "Creature — Goblin Rogue", pt = "2/2",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            {T}: Another target creature with power 2 or less can't be blocked this turn.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        activated(cost(tap), untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked),
            targets = listOf(slot("creature", and(another, creature, power(Comparison.AtMost, 2))))),
    )

    // CR 201.2 (the same name), 400.7
    @Test
    fun growthNamesake() = card(
        name = "Burgeon Cycle", cost = "{1}{G}", type = "Instant",
        text = "Target creature gets +3/+3 until end of turn. It gets an additional +2/+2 until end of turn for each card named Burgeon Cycle in your graveyard.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 3),
            untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(
                Value.Times(count(inYourGraveyard(ObjectFilter.Named("Burgeon Cycle"))), 2), Value.Times(count(inYourGraveyard(ObjectFilter.Named("Burgeon Cycle"))), 2))),
            targets = listOf(slot("creature", creature))),
    )

    @Test
    fun brawlerPerElemental() = card(
        name = "Cinder Brawler", cost = "{3}{R}", type = "Creature — Elemental Warrior", pt = "2/4",
        text = "Whenever this creature attacks, it gets +1/+0 until end of turn for each Elemental you control.",
    ) parsesTo abilities(
        triggered(attacksSelf, untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(count(and(sub("Elemental"), you)), n(0)))),
    )

    @Test
    fun mightOfCrowd() = card(
        name = "Strength of Crowds", cost = "{G}", type = "Instant",
        text = "Target creature gets +1/+1 until end of turn for each creature you control.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(count(creatureYouControl), count(creatureYouControl))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.15 (lifelink)
    @Test
    fun momentOfValor() = card(
        name = "Hour of Valor", cost = "{1}{W}", type = "Instant",
        text = "Target creature gets +2/+2 and gains lifelink until end of turn. (Damage dealt by the creature also causes its controller to gain that much life.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2, has(Keyword.Lifelink)), targets = listOf(slot("creature", creature))),
    )

    // CR 606.3, 611.2a (until your next turn), 701.? return to hand; 115.1d (up to two targets)
    @Test
    fun celestialWindPlaneswalker() = card(
        name = "Yan Ling, Sky Gale", cost = "{4}{U}{U}", type = "Legendary Planeswalker — Yanling", loyalty = "5",
        text = """
            [+1]: Until your next turn, up to one target creature gets -5/-0.
            [−3]: Return up to two target creatures to their owners' hands.
            [−7]: Creatures you control with flying get +5/+5 until end of turn.
        """,
    ) parsesTo abilities(
        loyalty(1, untilYourNextTurn(target("creature"), pt(-5, 0)), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-3, move(target("creatures"), Zone.Hand), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        loyalty(-7, pump(Objects.Each(and(creature, you, flying)), 5, 5)),
    )

    @Test
    fun mastiffNamesake() = card(
        name = "Bark Hound", cost = "{1}{R}", type = "Creature — Dog", pt = "2/2",
        text = "{1}{R}: Each creature you control named Bark Hound gets +1/+0 until end of turn.",
    ) parsesTo abilities(
        activated(manaCost("{1}{R}"), pump(Objects.Each(and(creature, you, ObjectFilter.Named("Bark Hound"))), 1, 0)),
    )

    // CR 306/702 vampires: two +1 abilities, one reflexive trigger (603.12), a put onto the battlefield from hand
    @Test
    fun bloodlordSorin() = card(
        name = "Valen, Crimson Lord", cost = "{2}{B}", type = "Legendary Planeswalker — Valen", loyalty = "4",
        text = """
            [+1]: Target creature you control gains deathtouch and lifelink until end of turn. If it's a Vampire, put a +1/+1 counter on it.
            [+1]: You may sacrifice a Vampire. When you do, Valen deals 3 damage to any target and you gain 3 life.
            [−3]: You may put a Vampire creature card from your hand onto the battlefield.
        """,
    ) parsesTo abilities(
        loyalty(1, gains(target("creature"), Keyword.Deathtouch, Keyword.Lifelink),
            Step.If(Condition.ObjectMatches(target("creature"), sub("Vampire")), then = listOf(counters(target("creature")))),
            targets = listOf(slot("creature", creatureYouControl))),
        loyalty(1, Step.Pay(cost(sacrificeA(sub("Vampire"))), emptyList(), Players.You, mandatory = false, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(doing(Effect.ReflexiveTrigger(Instructions(targets = listOf(anyTarget),
                steps = listOf(damage(3, toAny), gainLife(3)))))))),
        loyalty(-3, Step.Choose(Choice.Objects(and(sub("Vampire"), creature, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)),
            bind = "chosen", chooser = Players.You), move(Objects.Bound("chosen"), Zone.Battlefield)),
    )

    @Test
    fun vampireLord() = card(
        name = "Valen, Dusk Lord", cost = "{4}{B}{B}", type = "Legendary Planeswalker — Valen", loyalty = "4",
        text = """
            [+1]: Up to one target creature gets +2/+0 until end of turn.
            [−2]: Valen deals 4 damage to any target. You gain 4 life.
            [−8]: Until end of turn, each Vampire you control gains "{T}: Gain control of target creature."
        """,
    ) parsesTo abilities(
        loyalty(1, pump(target("creature"), 2, 0), targets = listOf(slot("creature", creature, min = 0))),
        loyalty(-2, damage(4, toAny), gainLife(4), targets = listOf(anyTarget)),
        loyalty(-8, untilEndOfTurn(Objects.Each(and(sub("Vampire"), you)), Mechanic.GainAbilities(listOf(
            activated(cost(tap), Step.Do(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("creature")), Duration.Indefinitely)),
                targets = listOf(slot("creature", creature))))))),
    )

    // CR 508.1 / 702.9
    @Test
    fun trustedWinged() = card(
        name = "Faithful Skyhorse", cost = "{2}{W}", type = "Creature — Pegasus", pt = "2/2",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            Whenever this creature attacks, target attacking creature without flying gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, gains(target("creature"), Keyword.Flying),
            targets = listOf(slot("creature", and(attacking, creature, not(flying))))),
    )

    // CR 118.2 (pay life), 120.4 (loss of life), 603.10
    @Test
    fun brokerOfBlood() = card(
        name = "Vyl, Trader of Gore", cost = "{5}{B}{B}{B}", type = "Legendary Creature — Demon", pt = "8/8",
        text = """
            Flying
            {B}, Pay 2 life: Target creature gets -1/-1 until end of turn.
            Whenever you lose life, draw that many cards. (Damage causes loss of life.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{B}"), CostPart.PayLife(n(2))), pump(target("creature"), -1, -1), targets = listOf(slot("creature", creature))),
        triggered(on(EventPattern.LoseLife(PlayerFilter.You)), doing(Effect.Draw(Players.You, Value.EventAmount))),
    )

    @Test
    fun waterShaman() = card(
        name = "Brook Shaman", cost = "{1}{U}", type = "Creature — Elemental Shaman", pt = "2/1",
        text = "Whenever a creature you control with flying enters, this creature gets +1/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(enters(and(creature, you, flying)), pump(Objects.Self, 1, 1)),
    )

    @Test
    fun wildfireElem() = card(
        name = "Blaze Elemental", cost = "{2}{R}{R}", type = "Creature — Elemental", pt = "3/3",
        text = "Whenever an opponent is dealt noncombat damage, creatures you control get +1/+0 until end of turn.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.Opponent), combat = false, per = DamageOccurrence.Recipient)),
            pump(Objects.Each(creatureYouControl), 1, 0)),
    )
}
