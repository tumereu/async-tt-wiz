package arcanum.parser.sets.iko

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** IKO chunk 13: maximum blockers, power/toughness changes, moves, counters, reflexive triggers and tapping. Invented names, the real cards' oracle text. */
class IkoChunk13BlockersPtMoveCountersTest {
    private val human = sub("Human")
    private val nonHuman = not(human)
    private val cycleAny: Trigger = on(EventPattern.Cycle(ObjectFilter.Any, PlayerFilter.You))
    private val eventObject = Objects.EventObject(EventRole.Object)

    // CR 509.1b (a blocking restriction: at most one blocker)
    @Test
    fun spikedBoar() = card(
        name = "Spiked Boar", cost = "{3}{G}", type = "Creature — Boar", pt = "4/3",
        text = "This creature can't be blocked by more than one creature.",
    ) parsesTo abilities(
        static(Mechanic.MaximumBlockers(1)),
    )

    // CR 613.4c (+1/+1 for each), 602.5d (sorcery timing), 107.3 (X), 701.23 (search), 111.2 (a sacrificed other creature is a cost, 118.3)
    @Test
    fun graveboundArtisan() = card(
        name = "Gravebound Artisan", cost = "{B/G}{B/G}", type = "Creature — Nightmare", pt = "1/1",
        text = """
This creature gets +1/+1 for each creature card in your graveyard.
{X}{B/G}, {T}, Sacrifice another creature: Search your library for a creature card with mana value X or less, put it onto the battlefield, then shuffle. Activate only as a sorcery.
""",
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(inYourGraveyard(creature)), count(inYourGraveyard(creature)))),
        Ability.Activated(cost(mana("{X}{B/G}"), tap, sacrificeA(and(another, creature))),
            Instructions(
                steps = listOf(
                    search(and(creature, ObjectFilter.ManaValue(Comparison.AtMost, Value.Announced("X")))),
                    move(Objects.Bound("found"), Zone.Battlefield),
                    shuffle,
                ),
                announced = listOf("X"),
            ), asSorcery),
    )

    // CR 613.4c, 205.3 (Humans), 603.2 (enters or another Human enters), 602.2 (sacrifice two as a cost; no control word: a sacrifice cost is of your permanents, 701.21a)
    // Audit (unsure): the sacrifice cost's span starting at "two" is only the text range; the cost part names the sacrifice of two Humans.
    @Test
    fun generalOfTheGarrison() = card(
        name = "General Aldric of Korvold", cost = "{1}{W}{B}", type = "Legendary Creature — Human Soldier", pt = "3/3",
        text = """
Other Humans you control get +1/+1.
Whenever General Aldric or another Human you control enters, exile target card from an opponent's graveyard.
{2}, Sacrifice two Humans: Destroy target creature with power 4 or greater.
""",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, human, you))),
        triggered(enters(or(isSelf, and(another, human, you))),
            move(target("card"), Zone.Exile),
            targets = listOf(slot("card", ObjectFilter.And(listOf(cardFilter, inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent)))))),
        activated(cost(mana("{2}"), CostPart.Sacrifice(CostObjects.Choose(human, count = n(2)))),
            destroy(target("creature")),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
    )

    // CR 613.4c, 700.2 (instant and sorcery cards), 603.2, 701.9 (discard), 603.2c-ish batch: one trigger for a batch of discards, once each turn (nthThisTurn = 1);
    // Audit (unsure): "that many" is the number of cards discarded: the batch trigger's event object (After) counts them, as Ysolde's does.
    @Test
    fun rielleOfTheTwoWinds() = card(
        name = "Rielle of the Two Winds", cost = "{1}{U}{R}", type = "Legendary Creature — Human Wizard", pt = "0/3",
        text = """
Rielle gets +1/+0 for each instant and sorcery card in your graveyard.
Whenever you discard one or more cards for the first time each turn, draw that many cards.
""",
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(inYourGraveyard(or(instant, sorcery))), n(0))),
        Ability.Triggered(
            Trigger.On(listOf(EventPattern.Discard(ObjectFilter.Any, PlayerFilter.You)), oneOrMore = true, nthThisTurn = 1),
            Instructions(steps = listOf(Step.Do(Effect.Draw(Players.You, Value.Count(Objects.EventObject(EventRole.After)))))),
        ),
    )

    // CR 613.4c, 205.3; CR 602.2 + 701.26a: "Tap two untapped Humans you control" is a cost of choosing two untapped Humans (control and untapped are implied by the cost, CR 118.3)
    // Audit (incorrect): false alarm, the cost filter needs no control part: `CostObjects.Choose` takes only permanents you control (like every tap or sacrifice cost).
    @Test
    fun sanctuaryOfTheWatch() = card(
        name = "Sanctuary of the Watch", cost = "{2}{W}", type = "Enchantment",
        text = """
Humans you control get +1/+1.
{2}, Tap two untapped Humans you control: Tap target creature an opponent controls.
""",
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(human, you))),
        activated(cost(mana("{2}"), CostPart.TapObjects(CostObjects.Choose(human, count = n(2)))),
            tapIt(target("creature")),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 613.4c (for each other creature with flying), 702.9 (flying), 111.3 (token)
    @Test
    fun skycatEmperor() = card(
        name = "Skycat Emperor", cost = "{W}{U}", type = "Creature — Elemental Cat", pt = "1/1",
        text = """
Flying
This creature gets +1/+1 for each other creature you control with flying.
{2}{W}{U}: Create a 1/1 white Cat Bird creature token with flying.
""",
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.ModifyPowerToughness(count(and(another, creature, you, kw(Keyword.Flying))), count(and(another, creature, you, kw(Keyword.Flying))))),
        activated(cost(mana("{2}{W}{U}")), create(creatureToken("Cat Bird", listOf(Color.White), 1, 1, listOf(Keyword.Flying)))),
    )

    // CR 115.1 (a target with power 4 or greater), 406.1 (exile)
    @Test
    fun bladeBanishment() = card(
        name = "Blade Banishment", cost = "{3}{W}", type = "Instant",
        text = "Exile target creature with power 4 or greater.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile), targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
    )

    // CR 115.1, 601.2c (up to two targets, total mana value 3 or less), 400.7 + 608.2c ("either of them": a choice among the cards that returned, made again for each counter)
    @Test
    fun callOfTheGraveWarden() = card(
        name = "Call of the Grave Warden", cost = "{2}{B}", type = "Sorcery",
        text = "Return up to two target creature cards with total mana value 3 or less from your graveyard to the battlefield. Put a deathtouch counter on either of them. Then put a menace counter on either of them.",
    ) parsesTo abilities(
        spell(
            move(target("cards"), Zone.Battlefield, postBind = "moved-cards"),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("moved-cards")), bind = "chosen", chooser = Players.You),
            counters(Objects.Bound("chosen"), 1, CounterKind.Keyword(Keyword.Deathtouch)),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = Objects.Bound("moved-cards")), bind = "chosen", chooser = Players.You),
            counters(Objects.Bound("chosen"), 1, CounterKind.Keyword(Keyword.Menace)),
            targets = listOf(slot("cards", inYourGraveyard(creature), min = 0, max = 2).copy(totalAtMost = Choice.TotalLimit(NumericProperty.ManaValue, n(3)))),
        ),
    )

    // CR 608.2h (its toughness as it last existed: the exiled creature's, read from the target), 119.3 (lose life), 608.2c (the condition is read as it resolves)
    @Test
    fun grimTactics() = card(
        name = "Grim Tactics", cost = "{W}{B}", type = "Instant",
        text = "Exile target creature. If you don't control a Human, you lose life equal to that creature's toughness.",
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Exile),
            ifThen(Condition.Not(Condition.Exists(and(human, you), 1)), Step.Do(Effect.LoseLife(Players.You, toughness(target("creature"))))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 603.2, 603.10a (leaves-the-battlefield look-back: without flying as it died), 400.7 (a new object), 110.2 (its owner's control), 122.1b (flying counter)
    @Test
    fun luminousMothQueen() = card(
        name = "Luminous Moth Queen", cost = "{2}{W}{W}", type = "Creature — Insect", pt = "3/4",
        text = """
Flying
Whenever a creature you control without flying dies, return it to the battlefield under its owner's control with a flying counter on it.
""",
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.ZoneChange(and(creature, you, not(kw(Keyword.Flying))), from = Zone.Battlefield, to = Zone.Graveyard)),
            Step.Do(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Battlefield,
                controller = Players.OwnerOf(Objects.EventObject(EventRole.After)),
                counters = listOf(CountersToPut(CounterKind.Keyword(Keyword.Flying), n(1)))), postBind = "returned"))),
    )

    // CR 707.2, 707.9b (a token copy that is 1/1), 608.2c ("It gains haste" is the token), 611.2a + 500.7 (until your next turn)
    // Audit (incorrect): real misread: the haste went to the exiled card; fixed, it now goes to the created token (bound "token").
    @Test
    fun vengeanceOfTheKin() = card(
        name = "Vengeance of the Kin", cost = "{2}{R}{W}{B}", type = "Enchantment",
        text = "At the beginning of combat on your turn, exile target red, white, or black creature card from your graveyard. Create a token that's a copy of that card, except it's 1/1. It gains haste until your next turn.",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn,
            move(target("card"), Zone.Exile, postBind = "exiled"),
            Step.Do(Effect.CreateToken(TokenSpec.CopyOf(Objects.Bound("exiled"), listOf(CopyException.PowerToughness(1, 1))), n(1), Players.You, bind = "token")),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.GainAbilities(listOf(Keyword.Haste))), Affected.Objects(Objects.Bound("token")), Duration.UntilYourNextTurn)),
            targets = listOf(slot("card", inYourGraveyard(
                or(ObjectFilter.OfColor(ColorRef.Literal(Color.Red)), ObjectFilter.OfColor(ColorRef.Literal(Color.White)), ObjectFilter.OfColor(ColorRef.Literal(Color.Black))),
                creature)))),
    )

    // CR 700.2 (choose one or both), 115.1, 205.3 (Human / non-Human)
    @Test
    fun survivorsPledge() = card(
        name = "Survivors' Pledge", cost = "{1}{G}", type = "Sorcery",
        text = """
Choose one or both —
• Return target Human creature card from your graveyard to your hand.
• Return target non-Human creature card from your graveyard to your hand.
""",
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(human, creature)))),
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(nonHuman, creature)))),
            min = 1, max = 2,
        ))),
    )

    // CR 122.1b (a lifelink counter), 614.1c (enters with the counter), 400.7
    @Test
    fun unbrokenPledge() = card(
        name = "Unbroken Pledge", cost = "{4}{B}", type = "Sorcery",
        text = "Return target creature card from your graveyard to the battlefield with a lifelink counter on it.",
    ) parsesTo abilities(
        spell(
            Step.Do(Effect.Move(target("card"), Destination(Zone.Battlefield, counters = listOf(CountersToPut(CounterKind.Keyword(Keyword.Lifelink), n(1)))))),
            targets = listOf(slot("card", inYourGraveyard(creature))),
        ),
    )

    // CR 122.1b (a keyword counter), 205.3 (non-Human), 702.15 (lifelink), 613.1f; "each creature you control with lifelink" counts creatures with the counter too
    @Test
    fun duskfangTutor() = mentor("Duskfang Tutor", "{2}{B}", "Cleric", "1/3", "lifelink", Keyword.Lifelink, "{1}{B}")

    // CR 122.1b, 702.19 (menace)
    @Test
    fun frillscareTutor() = mentor("Frillscare Tutor", "{2}{R}", "Warrior", "3/2", "menace", Keyword.Menace, "{2}{R}",
        reminder = " (It can't be blocked except by two or more creatures.)")

    // CR 122.1b, 702.19 (trample)
    @Test
    fun hornbashTutor() = mentor("Hornbash Tutor", "{2}{G}", "Warrior", "3/3", "trample", Keyword.Trample, "{2}{G}")

    // CR 122.1b, 702.20 (vigilance)
    @Test
    fun keensightTutor() = mentor("Keensight Tutor", "{2}{W}", "Cleric", "1/4", "vigilance", Keyword.Vigilance, "{1}{W}")

    // CR 122.1b, 702.9 (flying)
    @Test
    fun wingspanTutor() = mentor("Wingspan Tutor", "{2}{U}", "Wizard", "1/3", "flying", Keyword.Flying, "{2}{U}")

    private fun mentor(name: String, cost: String, subtype: String, pt: String, word: String, keyword: KeywordKind, activation: String, reminder: String = "") = card(
        name = name, cost = cost, type = "Creature — Human $subtype", pt = pt,
        text = """
When this creature enters, put a $word counter on target non-Human creature you control.$reminder
$activation, {T}: Put a +1/+1 counter on each creature you control with $word.
""",
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("creature"), 1, CounterKind.Keyword(keyword)),
            targets = listOf(slot("creature", and(nonHuman, creature, you)))),
        activated(cost(mana(activation), tap), counters(Objects.Each(and(creature, you, kw(keyword))))),
    )

    // CR 702.140d (a creature mutates: the merged creature), 122.1 (counter), 119.1 (gain life)
    @Test
    fun essenceHarvester() = card(
        name = "Essence Harvester", cost = "{1}{G}", type = "Creature — Beast", pt = "2/2",
        text = "Whenever a creature you control mutates, put a +1/+1 counter on that creature and you gain 2 life.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Mutates(and(creature, you))), counters(eventObject), gainLife(2)),
    )

    // CR 702.140d: "it" is the merged creature
    @Test
    fun mysteriousClutch() = card(
        name = "Mysterious Clutch", cost = "{1}", type = "Creature — Egg", pt = "0/2",
        text = "Whenever this creature mutates, put a +1/+1 counter on it.",
    ) parsesTo abilities(
        triggered(wheneverThisMutates, counters(eventObject)),
    )

    // CR 122.1 (a +1/+1 counter and a lifelink counter on one target)
    @Test
    fun unexpectedClaws() = card(
        name = "Unexpected Claws", cost = "{1}{B}", type = "Instant",
        text = "Put a +1/+1 counter and a lifelink counter on target creature.",
    ) parsesTo abilities(
        spell(counters(target("creature")), counters(target("creature"), 1, CounterKind.Keyword(Keyword.Lifelink)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 702.29 (cycle), 603.12 (reflexive trigger: "When you do"), 118.12 (an optional payment), 400.7 + 110.2 (exile then return under its owner's control)
    // Audit (unsure): false alarm: "you may pay {1}" is `Pay(mandatory = false)`; declining it means no reflexive trigger.
    @Test
    fun escapeRoute() = card(
        name = "Escape Route", cost = "{1}{U}", type = "Enchantment",
        text = "Whenever you cycle a card, you may pay {1}. When you do, exile target artifact or creature you control, then return it to the battlefield under its owner's control.",
    ) parsesTo abilities(
        triggered(cycleAny,
            Step.Pay(cost(mana("{1}")), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), reflexive(
                move(target("permanent"), Zone.Exile, postBind = "exiled"),
                move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
                targets = listOf(slot("permanent", and(or(artifact, creature), you)))))),
    )

    // CR 702.29, 603.12, 118.12, 120.3 (damage from this creature), 119.1
    @Test
    fun savaiHurricane() = card(
        name = "Savai Hurricane", cost = "{R}{W}", type = "Creature — Elemental Cat", pt = "3/2",
        text = "Whenever you cycle a card, you may pay {2}. When you do, this creature deals 2 damage to target creature and you gain 2 life.",
    ) parsesTo abilities(
        triggered(cycleAny,
            Step.Pay(cost(mana("{2}")), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), reflexive(
                damage(2, toObjects(target("creature"))),
                gainLife(2),
                targets = listOf(slot("creature", creature))))),
    )

    // CR 702.29, 701.26a (tap), 115.1
    @Test
    fun snareStrategist() = card(
        name = "Snare Strategist", cost = "{2}{W}", type = "Creature — Human Soldier", pt = "2/3",
        text = "Whenever you cycle a card, tap target creature an opponent controls.",
    ) parsesTo abilities(
        triggered(cycleAny, tapIt(target("creature")), targets = listOf(slot("creature", creatureOpponentControls))),
    )
}
