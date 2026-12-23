package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN chunk 11: destroy spells and abilities (a target permanent whose controller may search for a basic land, legendary
 * permanents of three types, mass destroys by toughness and by mana value, a modal destroy, a destroy giving its toughness as
 * life with a named-card search), draws (an optional payment on life gain, an enters draw and discard, a reflexive discard,
 * an X copy ability, a sacrifice cost, a planeswalker's divided damage) and granted abilities (a granted mana ability, first
 * strike during your turn, double strike with a Gate, flying after an instant or sorcery). */
class GrnChunk11DestroyDrawGainAbilitiesTest {
    private val instantOrSorcery = or(instant, sorcery)
    private val anyColorMana = activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You)))

    // CR 701.8a (destroy), 701.23a (its controller searches their own library), 608.2h (the controller as the target last existed)
    @Test
    fun assassinsTrophy() = card(
        name = "Trophy of the Hunt Test",
        cost = "{B}{G}",
        type = "Instant",
        text = "Destroy target permanent an opponent controls. Its controller may search their library for a basic land card, put it onto the battlefield, then shuffle.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")),
            Step.May(listOf(
                doing(Effect.Search(Players.ControllerOf(target("permanent")), basicLand(), max = n(1), zones = listOf(Zone.Library), bind = "found",
                    searcher = Players.ControllerOf(target("permanent")))),
                doing(Effect.Move(Objects.Bound("found"), Destination(Zone.Battlefield, controller = Players.ControllerOf(target("permanent"))))),
                doing(Effect.Shuffle(Players.ControllerOf(target("permanent"))))), player = Players.ControllerOf(target("permanent"))),
            targets = listOf(slot("permanent", and(permanentFilter, opponents)))),
    )

    // CR 702.20a (vigilance), 602.2 (sacrifice as a cost), 205.4a (legendary), 701.8a
    @Test
    fun bountyAgent() = card(
        name = "Writ Collector",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = """
            Vigilance
            {T}, Sacrifice this creature: Destroy target legendary permanent that's an artifact, creature, or enchantment.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        activated(cost(tap, sacrificeSelf), destroy(target("permanent")),
            targets = listOf(slot("permanent", and(legendary, permanentFilter, or(artifact, creature, enchantment))))),
    )

    // CR 701.8a, 208.1 (toughness)
    @Test
    fun citywideBust() = card(
        name = "Districtwide Sweep",
        cost = "{1}{W}{W}",
        type = "Sorcery",
        text = "Destroy all creatures with toughness 4 or greater.",
    ) parsesTo abilities(
        spell(destroy(Objects.Each(and(creature, ObjectFilter.Toughness(Comparison.AtLeast, n(4)))))),
    )

    // CR 700.2 (modes), 702.9 (flying), 701.8a
    @Test
    fun crushingCanopy() = card(
        name = "Canopy Snare",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            Choose one —
            • Destroy target creature with flying.
            • Destroy target enchantment.
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(target("creature")), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind))))),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
        ),
    )

    // CR 701.8a, 202.3 (mana value)
    @Test
    fun ritualOfSoot() = card(
        name = "Rite of Cinders",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = "Destroy all creatures with mana value 3 or less.",
    ) parsesTo abilities(
        spell(destroy(Objects.Each(and(creature, manaValue(Comparison.AtMost, 3))))),
    )

    // CR 701.8a, 608.2h (its toughness as it last existed), 701.23a + 701.23 (shuffle only if the library was searched), 701.20a
    @Test
    fun vraskasStoneglare() = card(
        name = "Petrifying Gaze",
        cost = "{4}{B}{G}",
        type = "Sorcery",
        text = "Destroy target creature. You gain life equal to its toughness. You may search your library and/or graveyard for a card named Vaszra, Stone Matron, reveal it, and put it into your hand. If you search your library this way, shuffle.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Destroy(target("creature"), postBind = "destroyed")),
            doing(Effect.GainLife(Players.You, toughness(target("creature")))),
            Step.May(listOf(
                doing(Effect.Search(Players.You, ObjectFilter.Named("Vaszra, Stone Matron"), max = n(1), reveal = true,
                    zones = listOf(Zone.Library, Zone.Graveyard), bind = "found", searcher = Players.You, zonesChosen = true)),
                move(Objects.Bound("found"), Zone.Hand),
                ifThen(Condition.Searched("found", Zone.Library), shuffle)), player = Players.You),
            targets = listOf(slot("creature", creature))),
    )

    // CR 119.9 (life gain trigger), 118.1 + 608.2c (an optional payment, "if you do"), 111.1, 702.15a (lifelink)
    @Test
    fun dawnOfHope() = card(
        name = "Hope of Daybreak",
        cost = "{1}{W}",
        type = "Enchantment",
        text = """
            Whenever you gain life, you may pay {2}. If you do, draw a card.
            {3}{W}: Create a 1/1 white Soldier creature token with lifelink.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.GainLife(PlayerFilter.You)),
            Step.Pay(manaCost("{2}"), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), draw(1))),
        activated(manaCost("{3}{W}"), create(creatureToken("Soldier", listOf(Color.White), 1, 1, listOf(Keyword.Lifelink)))),
    )

    // CR 603.6a (enters trigger), 701.9a (each opponent discards), 701.25a (surveil trigger), 400.7
    @Test
    fun disinformationCampaign() = card(
        name = "Rumor Campaign",
        cost = "{1}{U}{B}",
        type = "Enchantment",
        text = """
            When this enchantment enters, you draw a card and each opponent discards a card.
            Whenever you surveil, return this enchantment to its owner's hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(1), discard(1, Players.Each(PlayerFilter.Opponent))),
        triggered(on(EventPattern.KeywordActionDone(KeywordActionKind.Surveil, PlayerFilter.You)), move(Objects.Self, Zone.Hand)),
    )

    // CR 603.12 (a reflexive trigger only when you discarded), 701.9a, 120.3
    @Test
    fun hypothesizzle() = card(
        name = "Theorize and Blaze",
        cost = "{3}{U}{R}",
        type = "Instant",
        text = "Draw two cards. Then you may discard a nonland card. When you do, Theorize and Blaze deals 4 damage to target creature.",
    ) parsesTo abilities(
        spell(
            draw(2),
            Step.Pay(cost(CostPart.Discard(CostObjects.Choose(nonland, n(1)))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), reflexive(damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", creature))))),
    )

    // CR 107.3a + 601.2b (X announced as it is activated), 202.3, 707.10 + 707.10c (a copy, new targets)
    @Test
    fun leagueGuildmage() = card(
        name = "Accord Guildmage",
        cost = "{U}{R}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = """
            {3}{U}, {T}: Draw a card.
            {X}{R}, {T}: Copy target instant or sorcery spell you control with mana value X. You may choose new targets for the copy.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{3}{U}"), tap), draw(1)),
        Ability.Activated(cost(mana("{X}{R}"), tap), Instructions(
            targets = listOf(slot("spell", and(instantOrSorcery, spellFilter, you, ObjectFilter.ManaValue(Comparison.Equal, Value.Announced("X"))))),
            steps = listOf(doing(Effect.CopySpell(target("spell"), controller = Players.You, newTargets = true))),
            announced = listOf("X")), anyTime),
    )

    // CR 702.3a (defender), 602.2 (a sacrifice of a creature with defender as a cost), 121.1
    @Test
    fun portcullisVine() = card(
        name = "Gatebar Vine",
        cost = "{G}",
        type = "Creature — Plant Wall",
        pt = "0/3",
        text = """
            Defender (This creature can't attack.)
            {2}, {T}, Sacrifice a creature with defender: Draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(mana("{2}"), tap, sacrificeA(and(creature, kw(Keyword.Defender)))), draw(1)),
    )

    // CR 606.3 (loyalty abilities), 601.2d (damage divided among one to three targets), 120.3
    @Test
    fun ralCallerOfStorms() = card(
        name = "Rakal, Storm Summoner",
        cost = "{4}{U}{R}",
        type = "Legendary Planeswalker — Ral",
        loyalty = "4",
        text = """
            [+1]: Draw a card.
            [−2]: Rakal deals 3 damage divided as you choose among one, two, or three targets.
            [−7]: Draw seven cards. Rakal deals 7 damage to each creature your opponents control.
        """,
    ) parsesTo abilities(
        loyalty(1, draw(1)),
        loyalty(-2, damage(Value.DividedShare, toAny), targets = listOf(TargetSlot("any", anyTarget.what, min = n(1), max = n(3), divided = n(3)))),
        loyalty(-7, draw(7), damage(7, toObjects(Objects.Each(and(creature, opponents))))),
    )

    // CR 113.10 + 605.1a (a granted mana ability), 106.1
    @Test
    fun chromaticLantern() = card(
        name = "Spectral Lantern",
        cost = "{3}",
        type = "Artifact",
        text = """
            Lands you control have "{T}: Add one mana of any color."
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        static(Mechanic.GainAbilities(listOf(anyColorMana)), affects = Objects.Each(and(land, you))),
        anyColorMana,
    )

    // CR 702.7a (first strike), 611.3a (a static ability's condition)
    @Test
    fun freshFacedRecruit() = card(
        name = "Eager Enlistee",
        cost = "{1}{R/W}",
        type = "Creature — Human Soldier",
        pt = "2/1",
        text = "During your turn, this creature has first strike.",
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike), condition = Condition.YourTurn),
    )

    // CR 702.4a (double strike), 611.3a, 205.3i (Gate)
    @Test
    fun garrisonSergeant() = card(
        name = "Gatewarden Sergeant",
        cost = "{3}{R}{W}",
        type = "Creature — Lizard Soldier",
        pt = "3/3",
        text = "This creature has double strike as long as you control a Gate.",
    ) parsesTo abilities(
        static(has(Keyword.DoubleStrike), condition = Condition.Exists(and(sub("Gate"), you), atLeast = 1)),
    )

    // CR 611.3a, 601.2 (cast an instant or sorcery this turn), 702.9a
    @Test
    fun leapfrog() = card(
        name = "Hopping Bullfrog",
        cost = "{2}{U}",
        type = "Creature — Frog",
        pt = "3/1",
        text = "This creature has flying as long as you've cast an instant or sorcery spell this turn.",
    ) parsesTo abilities(
        static(has(Keyword.Flying),
            condition = Condition.HappenedThisTurn(EventPattern.Cast(instantOrSorcery, PlayerFilter.You), atLeast = 1, measure = Measure.Events)),
    )
}
