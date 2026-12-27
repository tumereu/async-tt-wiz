package arcanum.parser.sets.stx

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

class StxChunk14LifeLookPumpCountersTest {
    private val gainedLife = on(EventPattern.GainLife(PlayerFilter.You))
    private val lifeGainedThisTurn = Value.EventsThisTurn(EventPattern.GainLife(PlayerFilter.You), Measure.Amount)
    private val creatureSlot = slot("creature", creature)
    private val hasCounter = ObjectFilter.HasCounter(p1p1, 1)
    private val inkling = creatureToken("Inkling", listOf(Color.White, Color.Black), 2, 1, listOf(Keyword.Flying))
    private val spiritToken = creatureToken("Spirit", listOf(Color.Red, Color.White), 3, 2)
    private fun whenThisEnters(vararg steps: Step) = triggered(entersSelf, *steps)
    private fun dies(filter: ObjectFilter): Trigger = on(EventPattern.ZoneChange(filter, from = Zone.Battlefield, to = Zone.Graveyard))
    private val opponentLoses1 = loseLife(1, Players.Each(PlayerFilter.Opponent))

    // CR 603.6a, 119.1 (gain life), 121.1 (draw), 400.7 / 401.4 ("third from the top" = two cards above it)
    @Test
    fun bookwurm() = card(
        name = "Tome Wurm", cost = "{7}{G}", type = "Creature — Wurm", pt = "7/7",
        text = """
            Trample
            When this creature enters, you gain 3 life and draw a card.
            {2}{G}: Put this card from your graveyard into your library third from the top.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        whenThisEnters(gainLife(3), draw(1)),
        activated(manaCost("{2}{G}"), move(Objects.Self, Zone.Library, position = 2), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 119.1, 608.2c, 613.4c (X is the life gained this turn)
    @Test
    fun fortifyingDraught() = card(
        name = "Hardening Tonic", cost = "{G}", type = "Instant",
        text = "You gain 2 life. Target creature gets +X/+X until end of turn, where X is the amount of life you gained this turn.",
    ) parsesTo abilities(
        spell(gainLife(2), untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(lifeGainedThisTurn, lifeGainedThisTurn)),
            targets = listOf(creatureSlot)),
    )

    // CR 119.1, 608.2c (an optional discard, then a result that depends on it), 701.9a
    @Test
    fun thrillingDiscovery() = card(
        name = "Eager Rummage", cost = "{R}{W}", type = "Sorcery",
        text = "You gain 2 life. Then you may discard two cards. If you do, draw three cards.",
    ) parsesTo abilities(
        spell(gainLife(2),
            Step.Pay(cost(CostPart.Discard(CostObjects.Choose(cardFilter, count = n(2)))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(3))),
    )

    // CR 701.20a (look), 701.20b (reveal), 119.1, 401.4 (random order on the bottom)
    @Test
    fun basicConjuration() = card(
        name = "Elementary Summons", cost = "{1}{G}{G}", type = "Sorcery — Lesson",
        text = "Look at the top six cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in a random order. You gain 3 life.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(6), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            Step.Do(Effect.Reveal(Objects.Bound("chosen"))),
            Step.Do(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Hand))),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            gainLife(3)),
    )

    // CR 701.20a (look at a hand), 610.3 / 611.2b (as long as the card remains exiled), 601.2f (a cost increase for a spell cast this way)
    @Test
    fun eliteSpellbinder() = card(
        name = "Hand Reader", cost = "{2}{W}", type = "Creature — Human Cleric", pt = "3/1",
        text = """
            Flying
            When this creature enters, look at target opponent's hand. You may exile a nonland card from it. For as long as that card remains exiled, its owner may play it. A spell cast this way costs {2} more to cast.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            doing(Effect.LookAt(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), players = Players.You)),
            Step.Choose(Choice.Objects(and(nonland, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent")))), n(0), n(1)),
                bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            Step.ForEach(Each.Objects(Objects.Bound("exiled")), bind = "card", steps = listOf(
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(from = Zone.Exile, how = PlayKind.Play,
                    holder = PlayerFilter.Is(Players.OwnerOf(Objects.Bound("card"))), costChange = CostChange.More(ManaCost.parse("{2}")!!, times = n(1)))),
                    Affected.Objects(whileExiled("card")), Duration.Indefinitely)))),
            targets = listOf(targetOpponent)),
    )

    // CR 119.3 (lose life), 121.1, 102.2 (each player)
    @Test
    fun crushingDisappointment() = card(
        name = "Bitter Letdown", cost = "{3}{B}", type = "Instant",
        text = "Each player loses 2 life. You draw two cards.",
    ) parsesTo abilities(spell(loseLife(2, Players.Each(PlayerFilter.Any)), draw(2)))

    // CR 603.2 (whenever you gain life), 119.3, 118.3 / 602.2 (sacrifice as a cost), 608.2c (X is its power, last known)
    @Test
    fun dinaSoulSteeper() = card(
        name = "Dena, Spirit Wringer", cost = "{B}{G}", type = "Legendary Creature — Dryad Druid", pt = "1/3",
        text = """
            Whenever you gain life, each opponent loses 1 life.
            {1}, Sacrifice another creature: Dena gets +X/+0 until end of turn, where X is the sacrificed creature's power.
        """,
    ) parsesTo abilities(
        triggered(gainedLife, opponentLoses1),
        activated(cost(mana("{1}"), sacrificeA(and(another, creature), preBind = "sacrificed")),
            untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(power(Objects.Bound("sacrificed")), n(0)))),
    )

    // CR 119.3, 119.1, 115.1 (a target opponent)
    @Test
    fun specterOfTheFens() = card(
        name = "Wraith of the Marsh", cost = "{3}{B}", type = "Creature — Specter", pt = "2/3",
        text = """
            Flying
            {5}{B}: Target opponent loses 2 life and you gain 2 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{5}{B}"), loseLife(2, Players.Target("opponent")), gainLife(2), targets = listOf(targetOpponent)),
    )

    // CR 613.4c (+1/+1 for tokens), 603.2c / 700.4 (one or more die), 111.1, 603.2h (once each turn)
    @Test
    fun dramaticFinale() = card(
        name = "Grand Curtain Call", cost = "{W/B}{W/B}{W/B}{W/B}", type = "Enchantment",
        text = """
            Creature tokens you control get +1/+1.
            Whenever one or more nontoken creatures you control die, create a 2/1 white and black Inkling creature token with flying. This ability triggers only once each turn.
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(creature, token, you))),
        triggered(Trigger.On(EventPattern.ZoneChange(and(not(token), creature, you), from = Zone.Battlefield, to = Zone.Graveyard), oneOrMore = true),
            create(inkling), perTurn = 1),
    )

    // CR 613.4c, 603.10 (cards leaving a graveyard, one or more at once), 111.1
    @Test
    fun quintoriusFieldHistorian() = card(
        name = "Quintia, Record Keeper", cost = "{3}{R}{W}", type = "Legendary Creature — Elephant Cleric", pt = "2/4",
        text = """
            Spirits you control get +1/+0.
            Whenever one or more cards leave your graveyard, create a 3/2 red and white Spirit creature token.
        """,
    ) parsesTo abilities(
        static(pt(1, 0), affects = Objects.Each(and(sub("Spirit"), you))),
        triggered(leaveYourGraveyard, create(spiritToken)),
    )

    // CR 604.2, 613.4c (a conditional bonus), 305.1 (lands you control)
    @Test
    fun scurridColony() = card(
        name = "Burrow Colony", cost = "{1}{G}", type = "Creature — Squirrel", pt = "2/2",
        text = """
            Reach
            This creature gets +2/+2 as long as you control eight or more lands.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        static(pt(2, 2), condition = Condition.Exists(and(land, you), atLeast = 8)),
    )

    // CR 604.2, 509.1b (can't be blocked), 613.4c
    @Test
    fun vortexRunner() = card(
        name = "Gale Sprinter", cost = "{2}{U}", type = "Creature — Human Wizard", pt = "2/3",
        text = "As long as you control eight or more lands, this creature gets +1/+0 and can't be blocked.",
    ) parsesTo abilities(
        static(pt(1, 0), Mechanic.CantBeBlocked, condition = Condition.Exists(and(land, you), atLeast = 8)),
    )

    // CR 122.1, 608.2c (each creature that has one), 602.1
    @Test
    fun duelingCoach() = card(
        name = "Sparring Mentor", cost = "{3}{W}", type = "Creature — Human Monk", pt = "2/2",
        text = """
            When this creature enters, put a +1/+1 counter on target creature.
            {4}{W}, {T}: Put a +1/+1 counter on each creature you control with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("creature")), targets = listOf(creatureSlot)),
        activated(cost(mana("{4}{W}"), tap), counters(Objects.Each(and(creature, you, hasCounter)))),
    )

    // CR 122.1, 702.15a (lifelink), 611.2 (until end of turn); "it" is the target (608.2c)
    @Test
    fun essenceInfusion() = card(
        name = "Soul Draught", cost = "{1}{B}", type = "Sorcery",
        text = "Put two +1/+1 counters on target creature. It gains lifelink until end of turn.",
    ) parsesTo abilities(
        spell(counters(target("creature"), 2), gains(target("creature"), Keyword.Lifelink), targets = listOf(creatureSlot)),
    )

    // CR 122.1, 611.2, 613.4c ("other creatures" excludes the target)
    @Test
    fun exhilaratingElocution() = card(
        name = "Rousing Oration", cost = "{2}{W}{B}", type = "Sorcery",
        text = "Put two +1/+1 counters on target creature you control. Other creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        spell(counters(target("creature"), 2),
            pump(Objects.Each(and(ObjectFilter.Not(ObjectFilter.Is(target("creature"))), creature, you)), 1, 1),
            targets = listOf(slot("creature", and(creature, you)))),
    )

    // CR 122.1, 702.20a (vigilance), 611.2
    @Test
    fun expandedAnatomy() = card(
        name = "Enlarged Physiology", cost = "{3}", type = "Sorcery — Lesson",
        text = "Put two +1/+1 counters on target creature. It gains vigilance until end of turn.",
    ) parsesTo abilities(
        spell(counters(target("creature"), 2), gains(target("creature"), Keyword.Vigilance), targets = listOf(creatureSlot)),
    )

    // CR 602.5d (sorcery timing), 701.21a (sacrifice as a cost), 122.1
    @Test
    fun noviceDissector() = card(
        name = "Apprentice Anatomist", cost = "{3}{B}", type = "Creature — Troll Warlock", pt = "3/3",
        text = "{1}, Sacrifice another creature: Put a +1/+1 counter on target creature. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), sacrificeA(and(another, creature))), counters(target("creature")),
            targets = listOf(creatureSlot), rules = asSorcery),
    )

    // CR 700.2 (modes), 122.1, 702.12a (indestructible)
    @Test
    fun professorsWarning() = card(
        name = "Tutor's Caution", cost = "{B}", type = "Instant",
        text = """
            Choose one —
            • Put a +1/+1 counter on target creature.
            • Target creature gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it.)
        """,
    ) parsesTo abilities(
        modal(
            mode(counters(target("creature")), targets = listOf(creatureSlot)),
            mode(gains(target("creature"), Keyword.Indestructible), targets = listOf(creatureSlot)),
        ),
    )

    // CR 700.4 (dies), 603.10a (looks back), 122.1; the dying creature must have flying as it last existed
    @Test
    fun shadewingLaureate() = card(
        name = "Duskwing Scholar", cost = "{W}{W/B}{B}", type = "Creature — Human Warlock", pt = "2/2",
        text = """
            Flying
            Whenever another creature you control with flying dies, put a +1/+1 counter on target creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(dies(and(another, creature, you, ObjectFilter.HasKeyword(Keyword.Flying))), counters(target("creature")),
            targets = listOf(slot("creature", and(creature, you)))),
    )

    // CR 508.1 / 603.2 (attacks), 122.1, 119.3, 119.1
    @Test
    fun tenuredInkcaster() = card(
        name = "Veteran Penman", cost = "{4}{B}", type = "Creature — Vampire Warlock", pt = "2/2",
        text = """
            When this creature enters, put a +1/+1 counter on target creature.
            Whenever a creature you control with a +1/+1 counter on it attacks, each opponent loses 1 life and you gain 1 life.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("creature")), targets = listOf(creatureSlot)),
        triggered(on(EventPattern.Attack(and(creature, you, hasCounter))), opponentLoses1, gainLife(1)),
    )

    // CR 602.5 / 118.12, 122.1, 702.10a (haste). Audit "no owned-by(you)" was a false alarm: a cost's `from = Graveyard` is the payer's
    // own graveyard (the engine takes the zone of the player paying); the engine scenario shows an opponent's card is no candidate.
    @Test
    fun tomeShredder() = card(
        name = "Page Gnasher", cost = "{2}{R}", type = "Creature — Wolf", pt = "2/2",
        text = """
            Haste
            {T}, Exile an instant or sorcery card from your graveyard: Put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        activated(cost(tap, CostPart.Exile(CostObjects.Choose(instantOrSorcery, count = n(1)), from = Zone.Graveyard)),
            counters(Objects.Self)),
    )
}
