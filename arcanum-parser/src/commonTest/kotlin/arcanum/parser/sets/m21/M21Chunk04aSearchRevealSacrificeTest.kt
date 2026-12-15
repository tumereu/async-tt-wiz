package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

class M21Chunk04aSearchRevealSacrificeTest {
    private fun searchLibraryAndGraveyardToHand(name: String): Step = Step.May(listOf(
        doing(Effect.Search(Players.You, ObjectFilter.Named(name), max = n(1), reveal = true, zones = listOf(Zone.Library, Zone.Graveyard), bind = "found",
            searcher = Players.You, zonesChosen = true)),
        move(Objects.Bound("found"), Zone.Hand),
        ifThen(Condition.Searched("found", Zone.Library), shuffle)), player = Players.You)

    // CR 701.23a, 701.23d (up to one card of each name, found or not), 701.20a (revealed), 506.4 (other attacking creatures as it resolves)
    @Test
    fun alpineHoundmaster() = card(
        name = "Ridge Kennelwarden",
        cost = "{R}{W}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = """
            When this creature enters, you may search your library for a card named Frost Hound Sentry and/or a card named Cinder Mongrel, reveal them, put them into your hand, then shuffle.
            Whenever this creature attacks, it gets +X/+0 until end of turn, where X is the number of other attacking creatures.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(
            doing(Effect.Search(Players.You, or(ObjectFilter.Named("Frost Hound Sentry"), ObjectFilter.Named("Cinder Mongrel")), max = n(2), reveal = true,
                zones = listOf(Zone.Library), differentNames = true, bind = "found", searcher = Players.You)),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle), player = Players.You)),
        triggered(attacksSelf, untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(count(and(another, attacking, creature)), n(0)))),
    )

    // CR 701.20a, 608.2h (the exiled creature's controller as it last existed), 110.2a (that player puts the card onto the battlefield: it's
    // theirs to control), 701.24a (the rest shuffled into their library)
    @Test
    fun transmogrify() = card(
        name = "Unmaking Rite",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Exile target creature. That creature's controller reveals cards from the top of their library until they reveal a creature card. That player puts that card onto the battlefield, then shuffles the rest into their library.",
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Exile),
            doing(Effect.RevealUntil(creature, Players.ControllerOf(target("creature")), n(1), reveal = true, foundBind = "found", restBind = "rest")),
            move(Objects.Bound("found"), Zone.Battlefield, controller = Players.ControllerOf(target("creature"))),
            move(Objects.Bound("rest"), Zone.Library),
            doing(Effect.Shuffle(Players.ControllerOf(target("creature")))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 701.21a (the opponent chooses one of their own creatures with flying), 115.1
    @Test
    fun runAfoul() = card(
        name = "Skyfall Snare",
        cost = "{G}",
        type = "Instant",
        text = "Target opponent sacrifices a creature of their choice with flying.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(creature, kw(Keyword.Flying), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Target("opponent")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            targets = listOf(targetOpponent)),
    )

    // CR 122.1 (a counter on each of up to two targets), 701.23a (the library and/or graveyard chosen as it resolves), 701.23 (no shuffle unless the
    // library was searched)
    @Test
    fun basrisAegis() = card(
        name = "Paladin's Bulwark",
        cost = "{2}{W}{W}",
        type = "Sorcery",
        text = "Put a +1/+1 counter on each of up to two target creatures. You may search your library and/or graveyard for a card named Orsa, Devoted Lancer, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            counters(target("creatures")),
            searchLibraryAndGraveyardToHand("Orsa, Devoted Lancer"),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 701.8a, 701.23a, 701.23 (no shuffle unless the library was searched)
    @Test
    fun lilianasScorn() = card(
        name = "Wraithmother's Scorn",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = "Destroy target creature. You may search your library and/or graveyard for a card named Veyra, Death Adept, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            destroy(target("creature")),
            searchLibraryAndGraveyardToHand("Veyra, Death Adept"),
            targets = listOf(slot("creature", creature))),
    )

    // CR 609.4b (mana spent as though it were any colour, colorless mana too), 106.1, 106.4
    @Test
    fun chromaticOrrery() = card(
        name = "Prismatic Armillary",
        cost = "{7}",
        type = "Legendary Artifact",
        text = """
            You may spend mana as though it were mana of any color.
            {T}: Add {C}{C}{C}{C}{C}.
            {5}, {T}: Draw a card for each color among permanents you control.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.SpendManaAsAnyColor()),
        activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{C}{C}{C}{C}{C}")!!))),
        activated(cost(mana("{5}"), tap), doing(Effect.Draw(Players.You, Value.CountDistinct(Objects.Each(and(permanentFilter, you)), SharedQuality.Color)))),
    )
}
