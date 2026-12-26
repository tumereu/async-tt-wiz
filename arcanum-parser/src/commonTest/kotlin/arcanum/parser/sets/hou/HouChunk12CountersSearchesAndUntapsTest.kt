package arcanum.parser.sets.hou

import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Hour of Devastation chunks 12 and 13: -1/-1 counters put on and taken off, tapped lands, searches for a card of any or a stated kind, a power
 * and toughness counting your graveyard, and creatures untapped. */
class HouChunk12CountersSearchesAndUntapsTest {
    private val found = Objects.Bound("found")
    private val targetCreature = listOf(slot("creature", creature))
    private fun controllerOfTarget() = Players.ControllerOf(target("creature"))

    // ---- Counters

    // CR 122.1, 608.2c: "that creature's controller" is the target's controller
    @Test
    fun hazeOfKnives() = card(
        name = "Haze of Knives",
        cost = "{1}{R}",
        type = "Instant",
        text = "Put a -1/-1 counter on target creature. Haze of Knives deals 2 damage to that creature's controller.",
    ) parsesTo abilities(
        spell(counters(target("creature"), 1, m1m1), damage(2, Recipients(players = controllerOfTarget())), targets = targetCreature),
    )

    // CR 503.1a, 122.1: your upkeep alone; 603.2: any noncreature spell you cast
    @Test
    fun lavaWallower() = card(
        name = "Lava Wallower",
        cost = "{3}{R}",
        type = "Creature — Elemental",
        pt = "5/5",
        text = """
            At the beginning of your upkeep, put a -1/-1 counter on this creature.
            Whenever you cast a noncreature spell, remove a -1/-1 counter from this creature.
        """,
    ) parsesTo abilities(
        triggered(yourUpkeep(), counters(Objects.Self, 1, m1m1)),
        triggered(youCast(noncreatureSpell), doing(Effect.RemoveCounters(Objects.Self, m1m1, n(1)))),
    )

    // CR 120.2: "that creature" is the one dealt damage; CR 603.2c, 122.6: "on a creature" is one occurrence for each creature counters are put on
    // at once, by whichever player puts them (rulings register, SNC and AKH)
    @Test
    fun pillarSpider() = card(
        name = "Pillar Spider",
        cost = "{1}{B}{G}",
        type = "Creature — Spider",
        pt = "1/4",
        text = """
            Reach
            Whenever this creature deals combat damage to a creature, put a -1/-1 counter on that creature.
            Whenever you put one or more -1/-1 counters on a creature, each opponent loses 1 life and you gain 1 life.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(objects = creature), combat = true)),
            counters(Objects.EventObject(EventRole.Object), 1, m1m1)),
        triggered(Trigger.On(listOf(EventPattern.CountersPut(creature, m1m1, causedBy = you)), oneOrMore = true),
            loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1)),
    )

    // CR 118.12a, 608.2c: "another nonland permanent" is other than the creature that got the counters (the audit: it read "other than this
    // spell", so that creature itself could be sacrificed)
    @Test
    fun agonyOfVenom() = card(
        name = "Agony of Venom",
        cost = "{2}{B}{B}",
        type = "Instant",
        text = "Put three -1/-1 counters on target creature. Its controller loses 3 life unless they sacrifice another nonland permanent of their choice or discard a card.",
    ) parsesTo abilities(
        spell(
            counters(target("creature"), 3, m1m1),
            Step.Pay(cost(CostPart.OneOf(listOf(
                cost(sacrificeA(and(not(ObjectFilter.Is(target("creature"))), nonland, permanentFilter))),
                cost(discardACard),
            ))), payer = controllerOfTarget(), bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), loseLife(3, controllerOfTarget())),
            targets = targetCreature,
        ),
    )

    // ---- Lands

    // CR 614.1c, 106.1b
    @Test
    fun emberBarrens() = card(
        name = "Ember Barrens",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {B} or {R}.
        """,
    ) parsesTo abilities(entersTapped, addEither("B", "R"))

    @Test
    fun thicketStream() = card(
        name = "Thicket Stream",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {G} or {U}.
        """,
    ) parsesTo abilities(entersTapped, addEither("G", "U"))

    // ---- Searches

    // CR 701.23b (a stated quality), 701.24a, 615.1a: 1 of each source's damage, to planeswalkers only, whoever controls the source
    @Test
    fun khefruWithEyesClear() = card(
        name = "Khefru, With Eyes Clear",
        cost = "{3}{W}{W}",
        type = "Legendary Creature — Human Warrior",
        pt = "4/3",
        text = """
            Vigilance
            When Khefru enters, you may search your library for a planeswalker card, reveal it, put it into your hand, then shuffle.
            If a source would deal damage to a planeswalker you control, prevent 1 of that damage.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(entersSelf, Step.May(listOf(search(planeswalker, reveal = true), move(found, Zone.Hand), shuffle), Players.You)),
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(objects = and(planeswalker, you))), each = n(1))),
    )

    // CR 608.2c: the Deserts are counted after the lands have entered
    @Test
    fun hourOfPledges() = card(
        name = "Hour of Pledges",
        cost = "{4}{G}",
        type = "Sorcery",
        text = "Search your library for up to two land cards, put them onto the battlefield tapped, then shuffle. Then if you control three or more Deserts, create two 2/2 black Zombie creature tokens.",
    ) parsesTo abilities(
        spell(
            search(land, max = 2),
            move(found, Zone.Battlefield, tapped = true),
            shuffle,
            ifThen(youControl(sub("Desert"), atLeast = 3), create(creatureToken("Zombie", listOf(Color.Black), 2, 2), n(2))),
        ),
    )

    // CR 602.1a (both costs), 701.23d: a card of any kind, not revealed (701.23e)
    @Test
    fun azgorothTheFoul() = card(
        name = "Azgoroth, the Foul",
        cost = "{5}{B}{B}{B}",
        type = "Legendary Creature — Demon",
        pt = "8/8",
        text = """
            Flying, trample
            Pay 2 life, Sacrifice another creature: Search your library for a card, put that card into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Trample,
        activated(cost(CostPart.PayLife(n(2)), sacrificeA(and(another, creature))), search(cardFilter), move(found, Zone.Hand), shuffle),
    )

    // CR 701.23a (the zones searched are chosen), 201.2 (a name holding a comma), 701.24a
    @Test
    fun visageOfTheDeceiver() = card(
        name = "Visage of the Deceiver",
        cost = "{4}",
        type = "Artifact",
        text = """
            When this artifact enters, you may search your library and/or graveyard for a card named Sekhmar, the Deceiver, reveal it, and put it into your hand. If you search your library this way, shuffle.
            {T}: Add {U}, {B}, or {R}.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(
            doing(Effect.Search(Players.You, ObjectFilter.Named("Sekhmar, the Deceiver"), max = n(1), reveal = true,
                zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
            move(found, Zone.Hand),
            ifThen(Condition.Searched("found", Zone.Library), shuffle)), Players.You)),
        activated(cost(tap), add(ManaKind.Choose(n(1), colors = listOf(Color.Blue, Color.Black, Color.Red).map { arcanum.api.ColorRef.Literal(it) }))),
    )

    // CR 701.23d: "a card" is a search for a quantity, with no quality to fail to find (the engine reads the bare card filter so); 702.29a
    @Test
    fun azgorothsRite() = card(
        name = "Azgoroth's Rite",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = """
            Search your library for a card, put that card into your hand, then shuffle.
            Cycling {B} ({B}, Discard this card: Draw a card.)
        """,
    ) parsesTo abilities(
        spell(search(cardFilter), move(found, Zone.Hand), shuffle),
        cycling("{B}"),
    )

    // ---- Power and toughness, tapping and untapping

    // CR 604.3 (a characteristic-defining ability), 118.12a
    @Test
    fun endTimesDemon() = card(
        name = "End-Times Demon",
        cost = "{4}{B}{B}",
        type = "Creature — Demon",
        pt = "*/*",
        text = """
            Flying
            End-Times Demon's power and toughness are each equal to the number of cards in your graveyard.
            At the beginning of your upkeep, tap this creature unless you sacrifice another creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.SetPowerToughness(count(inYourGraveyard(cardFilter)), count(inYourGraveyard(cardFilter))), characteristicDefining = true),
        triggered(yourUpkeep(),
            Step.Pay(cost(sacrificeA(and(another, creature))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), tapIt(Objects.Self))),
    )

    // CR 509.1a, 608.2c: "it" is the target
    @Test
    fun deedOfValor() = card(
        name = "Deed of Valor",
        cost = "{1}{W}",
        type = "Instant",
        text = "Untap target creature. It gets +2/+2 until end of turn and can block an additional creature this turn.",
    ) parsesTo abilities(
        spell(untapIt(target("creature")), pump(target("creature"), 2, 2, Mechanic.CanBlockAdditional(1)), targets = targetCreature),
    )

    // CR 508.3a
    @Test
    fun fearlessAven() = card(
        name = "Fearless Aven",
        cost = "{2}{W}",
        type = "Creature — Bird Warrior",
        pt = "2/1",
        text = """
            Flying
            Whenever this creature attacks, untap target creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, untapIt(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
    )

    private fun yourUpkeep(): Trigger = stepBegins(arcanum.api.TurnStep.Upkeep, PlayerFilter.You)
    private fun youControl(filter: ObjectFilter, atLeast: Int): Condition = Condition.Exists(and(filter, you), atLeast = atLeast)
}
