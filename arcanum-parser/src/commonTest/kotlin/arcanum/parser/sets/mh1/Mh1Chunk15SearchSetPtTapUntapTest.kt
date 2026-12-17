package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 15: search, set power/toughness, tap and untap. Invented names, the real oracle text. */
class Mh1Chunk15SearchSetPtTapUntapTest {

    private val snow = ObjectFilter.Super(Supertype.Snow)
    private fun mayFetch(filter: ObjectFilter, to: Zone, tapped: Boolean = false, reveal: Boolean = false) =
        triggered(entersSelf, Step.May(listOf(search(filter, reveal = reveal), move(Objects.Bound("found"), to, tapped = tapped), shuffle), player = Players.You))

    // CR 701.23a (search), 614.1 (put tapped), 701.20 (shuffle), 508.1d (attacks each combat if able), 603.6c (leaves-the-battlefield trigger)
    @Test
    fun mh1c15AlpineGuide() = card(name = "Mh1c15 Alpine Guide", cost = "{2}{R}", type = "Snow Creature — Human Scout", pt = "3/3",
        text = """
            When this creature enters, you may search your library for a Mountain card, put that card onto the battlefield tapped, then shuffle.
            This creature attacks each combat if able.
            When this creature leaves the battlefield, sacrifice a Mountain.
        """,
    ) parsesTo abilities(
        mayFetch(sub("Mountain"), Zone.Battlefield, tapped = true),
        static(Mechanic.MustAttack()),
        triggered(Trigger.On(EventPattern.ZoneChange(isSelf, from = Zone.Battlefield)),
            Step.Choose(Choice.Objects(and(sub("Mountain"), you), n(1), n(1)), bind = "sacrificed", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))),
    )

    // CR 701.23a, 701.20, 701.16a (reveal): a plain tutor to hand
    @Test
    fun mh1c15TutorCall() = card(name = "Mh1c15 Tutor Call", cost = "{G}{W}", type = "Instant",
        text = "Search your library for a creature card, reveal that card, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(search(creature, reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 701.23a, 700.2 ("you may"): into the graveyard; the activated ability is a separate ability
    @Test
    fun mh1c15GoblinTinker() = card(name = "Mh1c15 Goblin Tinker", cost = "{1}{R}", type = "Creature — Goblin Artificer", pt = "1/2",
        text = """
            When this creature enters, you may search your library for an artifact card, put it into your graveyard, then shuffle.
            {R}, {T}, Sacrifice an artifact: Return target artifact card with mana value 3 or less from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        mayFetch(artifact, Zone.Graveyard),
        activated(cost(mana("{R}"), tap, sacrificeA(artifact)), move(target("card"), Zone.Battlefield),
            targets = listOf(slot("card", inYourGraveyard(artifact, manaValue(Comparison.AtMost, 3))))),
    )

    // CR 701.23a, 701.16a, 700.2: "Goblin card" is a subtype
    @Test
    fun mh1c15GoblinFetcher() = card(name = "Mh1c15 Goblin Fetcher", cost = "{2}{R}", type = "Creature — Goblin", pt = "1/1",
        text = "When this creature enters, you may search your library for a Goblin card, reveal that card, put it into your hand, then shuffle.",
    ) parsesTo abilities(mayFetch(sub("Goblin"), Zone.Hand, reveal = true))

    // CR 701.23a, 602.1 (sacrifice as a cost), 400.7: the two abilities are independent
    @Test
    fun mh1c15RangerCaptain() = card(name = "Mh1c15 Ranger Captain", cost = "{1}{W}{W}", type = "Creature — Human Soldier Ranger", pt = "3/3",
        text = """
            When this creature enters, you may search your library for a creature card with mana value 1 or less, reveal it, put it into your hand, then shuffle.
            Sacrifice this creature: Your opponents can't cast noncreature spells this turn.
        """,
    ) parsesTo abilities(
        mayFetch(and(creature, manaValue(Comparison.AtMost, 1)), Zone.Hand, reveal = true),
        Ability.Activated(
            cost = Cost(listOf(CostPart.Sacrifice(CostObjects.Self))),
            instructions = Instructions(steps = listOf(Step.Do(Effect.ApplyMechanics(
                mechanics = listOf(Mechanic.CantCast(and(not(creature), ObjectFilter.Category(ObjectCategory.Spell)))),
                affects = Affected.Players(Players.Each(PlayerFilter.Opponent)), duration = Duration.EndOfTurn)))),
            rules = anyTime),
    )

    // CR 702.43a (modular), 701.23a, 602.5: the keyword and the tutor ability are separate
    @Test
    fun mh1c15ScrapRecombiner() = card(name = "Mh1c15 Scrap Recombiner", cost = "{3}", type = "Artifact Creature — Construct", pt = "0/0",
        text = """
            Modular 2 (This creature enters with two +1/+1 counters on it. When it dies, you may put its +1/+1 counters on target artifact creature.)
            {T}, Sacrifice an artifact: Search your library for a Construct card, reveal it, put it into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Modular(2),
        activated(cost(tap, sacrificeA(artifact)), search(sub("Construct"), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 701.23a, 700.2: a mana value of exactly 2
    @Test
    fun mh1c15TributeSeer() = card(name = "Mh1c15 Tribute Seer", cost = "{2}{U}", type = "Creature — Human Wizard", pt = "2/2",
        text = "When this creature enters, you may search your library for an artifact card with mana value 2, reveal that card, put it into your hand, then shuffle.",
    ) parsesTo abilities(mayFetch(and(artifact, manaValue(Comparison.Equal, 2)), Zone.Hand, reveal = true))

    // CR 201.2 (named), 602.2, 404.1 (functions from the graveyard), 701.23a
    @Test
    fun mh1c15FaithfulScout() = card(name = "Mh1c15 Faithful Scout", cost = "{1}{W}", type = "Creature — Human Scout", pt = "2/2",
        text = "{1}{W}, Exile this card from your graveyard: Search your library for a card named Mh1c15 Faithful Scout, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{W}"), CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)), search(ObjectFilter.Named("Mh1c15 Faithful Scout"), reveal = true),
            move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 604.3 (characteristic-defining), 205.4 (snow supertype), 701.26a (tap), 502.3 / 614.1 (doesn't untap next untap step)
    @Test
    fun mh1c15FrostTreefolk() = card(name = "Mh1c15 Frost Treefolk", cost = "{2}{G}{U}", type = "Snow Creature — Treefolk", pt = "*/*",
        text = """
            Trample
            Mh1c15 Frost Treefolk's power and toughness are each equal to the number of snow permanents you control.
            When this creature enters, tap target creature an opponent controls. That creature doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.SetPowerToughness(count(and(snow, permanentFilter, you)), count(and(snow, permanentFilter, you))), characteristicDefining = true),
        whenThisEnters(
            tapIt(target("creature")),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.Target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.Target("creature"))))),
            targets = listOf(slot("creature", creatureOpponentControls)),
        ),
    )

    // CR 702.91a (battle cry), 508.1 / 603.2 (attack trigger), 701.26a: the keyword and the trigger are separate
    @Test
    fun mh1c15RhinoVeteran() = card(name = "Mh1c15 Rhino Veteran", cost = "{3}{W}", type = "Creature — Rhino Soldier", pt = "2/4",
        text = """
            Battle cry (Whenever this creature attacks, each other attacking creature gets +1/+0 until end of turn.)
            Whenever this creature attacks, tap target creature an opponent controls.
        """,
    ) parsesTo abilities(
        Keyword.BattleCry,
        triggered(attacksSelf, tapIt(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 602.5b (activation restriction), 701.26a, 603.4-style history check "had a creature enter the battlefield under your control this turn"
    @Test
    fun mh1c15StillDecoy() = card(name = "Mh1c15 Still Decoy", cost = "{1}{W}", type = "Creature — Human Soldier", pt = "1/3",
        text = "{T}: Tap target creature. Activate only if you had a creature enter the battlefield under your control this turn.",
    ) parsesTo abilities(
        activated(cost(tap), tapIt(target("creature")), targets = listOf(slot("creature", creature)),
            rules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You,
                condition = Condition.HappenedThisTurn(EventPattern.ZoneChange(and(creature, you), to = Zone.Battlefield), atLeast = 1, measure = Measure.Events))),
    )

    // CR 701.26b (untap), 205.4 (snow), 115.7 ("another target"): never itself
    @Test
    fun mh1c15FrostTender() = card(name = "Mh1c15 Frost Tender", cost = "{1}{G}", type = "Snow Creature — Human Druid", pt = "2/2",
        text = "{T}: Untap another target snow permanent.",
    ) parsesTo abilities(
        activated(cost(tap), untapIt(target("permanent")), targets = listOf(slot("permanent", and(another, snow, permanentFilter)))),
    )
}
