package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** Chunk 14: draw, extra land plays, gained abilities, life, keywords, look, modified power and must-block wordings. The invented names carry the oracle text of the real cards. */
class ThbChunk14DrawLifeKeywordsTest {
    private fun devotion(color: Color): Value = Value.Devotion(listOf(color), Players.You)

    // CR 608.2c (each player who ... draws), 120.1; "Then" is a second step (CR 608.2c)
    @Test
    fun shatterTheSkyline() = card(
        name = "Shatter the Skyline", cost = "{2}{W}{W}", type = "Sorcery",
        text = "Each player who controls a creature with power 4 or greater draws a card. Then destroy all creatures.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Draw(Players.Each(PlayerFilter.Where(Condition.Exists(and(creature, power(Comparison.AtLeast, 4), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Tested))), 1))), n(1))),
            destroy(Objects.Each(creature)),
        ),
    )

    // CR 118.12, 701.21a (sacrifice as a cost)
    @Test
    fun soulreaperOfMogis() = card(
        name = "Soulreaper of Mogos", cost = "{2}{B}", type = "Enchantment Creature — Minotaur Shaman", pt = "2/3",
        text = "{2}{B}, Sacrifice a creature: Draw a card.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{B}"), sacrificeA(creature)), draw(1)),
    )

    // CR 608.2c, 701.8a: "unless" is an optional discard that, when not made, makes you discard two
    @Test
    fun thirstForMeaning() = card(
        name = "Thirst for Meanings", cost = "{2}{U}", type = "Instant",
        text = "Draw three cards. Then discard two cards unless you discard an enchantment card.",
    ) parsesTo abilities(
        spell(
            draw(3),
            Step.Pay(cost(CostPart.Discard(what = CostObjects.Choose(filter = enchantment, count = n(1)))), payer = Players.You, bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(doing(Effect.Discard(Players.You, n(2), ObjectFilter.Any)))),
        ),
    )

    // CR 603.2 (cast trigger), 119.3 (lose life), 115.10, 701.21a (sacrifice itself when targeted)
    @Test
    fun treacherousBlessing() = card(
        name = "Treacherous Blessings", cost = "{2}{B}", type = "Enchantment",
        text = """
            When this enchantment enters, draw three cards.
            Whenever you cast a spell, you lose 1 life.
            When this enchantment becomes the target of a spell or ability, sacrifice it.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(3)),
        triggered(youCast(ObjectFilter.Any), loseLife(1)),
        triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), by = ObjectFilter.Any)), doing(Effect.Sacrifice(Objects.Self, by = Players.You))),
    )

    // CR 305.2 (additional land plays), 305.6, 613.1d (every basic land type)
    @Test
    fun dryadOfTheIlysianGrove() = card(
        name = "Dryad of the Ilysian Glade", cost = "{2}{G}", type = "Enchantment Creature — Nymph Dryad", pt = "2/4",
        text = """
            You may play an additional land on each of your turns.
            Lands you control are every basic land type in addition to their other types.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.ExtraLandPlays(1)),
        static(Mechanic.SetTypes(addSubtypes = listOf("Plains", "Island", "Swamp", "Mountain", "Forest").map { SubtypeRef.Literal(Subtype(it)) }),
            affects = Objects.Each(and(land, you))),
    )

    // CR 613.1f, 702.19a
    @Test
    fun nyleasForerunner() = card(
        name = "Nylea's Forerunners", cost = "{4}{G}", type = "Enchantment Creature — Beast", pt = "5/3",
        text = """
            Trample
            Other creatures you control have trample.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(has(Keyword.Trample), affects = Objects.Each(and(another, creature, you))),
    )

    // CR 611.3a, 702.7a (first strike during your turn), 613.4c (+1/+0 under a condition)
    @Test
    fun sunlitHoplite() = card(
        name = "Sunlit Hoplites", cost = "{1}{W}", type = "Creature — Human Soldier", pt = "2/1",
        text = """
            During your turn, this creature has first strike.
            This creature gets +1/+0 as long as you control an Elspeth planeswalker.
        """,
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike), condition = Condition.YourTurn),
        static(pt(1, 0), condition = Condition.Exists(and(sub("Elspeth"), ObjectFilter.Type(CardTypeRef.Literal(CardType.Planeswalker)), you), 1)),
    )

    // CR 700.5 (devotion), 119.1 (gain life)
    @Test
    fun setessanPetitioner() = card(
        name = "Setessan Petitioners", cost = "{1}{G}{G}", type = "Creature — Human Druid", pt = "2/2",
        text = "When this creature enters, you gain life equal to your devotion to green. (Each {G} in the mana costs of permanents you control counts toward your devotion to green.)",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.GainLife(Players.You, devotion(Color.Green)))),
    )

    // CR 702.41a (affinity for enchantments)
    @Test
    fun brineGiant() = card(
        name = "Brine Giants", cost = "{6}{U}", type = "Creature — Giant", pt = "5/6",
        text = "Affinity for enchantments (This spell costs {1} less to cast for each enchantment you control.)",
    ) parsesTo abilities(
        Keyword.Affinity(enchantment, "enchantments"),
    )

    // CR 702.6a: three keywords on one line, then crew (CR 702.122a)
    @Test
    fun thunderingChariot() = card(
        name = "Thundering Chariots", cost = "{4}", type = "Artifact — Vehicle", pt = "3/3",
        text = """
            First strike, trample, haste
            Crew 1 (Tap any number of creatures you control with total power 1 or more: This Vehicle becomes an artifact creature until end of turn.)
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        Keyword.Trample,
        Keyword.Haste,
        Keyword.Crew(1),
    )

    // CR 701.20a (look), 401.4 (bottom in random order), 701.20e; CR 303.4f / 701.3b: an Aura becoming attached to a creature (603.2)
    @Test
    fun sionaCaptainOfThePyleas() = card(
        name = "Sioni, Captain of the Pyleas", cost = "{1}{G}{W}", type = "Legendary Creature — Human Soldier", pt = "2/2",
        text = """
            When Sioni enters, look at the top seven cards of your library. You may reveal an Aura card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
            Whenever an Aura you control becomes attached to a creature you control, create a 1/1 white Human Soldier creature token.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.LookAt(Objects.LibraryCards(Players.You, n(7), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(sub("Aura"), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            Step.Do(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            Step.Do(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        triggered(on(EventPattern.Attach(and(sub("Aura"), you), to = and(creature, you))),
            create(creatureToken("Human Soldier", listOf(Color.White), 1, 1))),
    )

    // CR 700.5, 119.3, 119.1: the life lost this way is the amount gained (CR 608.2c)
    @Test
    fun grayMerchantOfAsphodel() = card(
        name = "Gray Merchant of Asphodelia", cost = "{3}{B}{B}", type = "Creature — Zombie", pt = "2/4",
        text = "When this creature enters, each opponent loses X life, where X is your devotion to black. You gain life equal to the life lost this way. (Each {B} in the mana costs of permanents you control counts toward your devotion to black.)",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Do(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), devotion(Color.Black), bind = "lost")),
            Step.Do(Effect.GainLife(Players.You, Value.Bound("lost")))),
    )

    // CR 118.12, 119.3, 119.1
    @Test
    fun lampadOfDeathsVigil() = card(
        name = "Lampad of Death's Vigils", cost = "{1}{B}", type = "Enchantment Creature — Nymph", pt = "1/3",
        text = "{1}, Sacrifice a creature: Each opponent loses 1 life and you gain 1 life.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), sacrificeA(creature)), loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1)),
    )

    // CR 613.4c (+1/+1 for a subtype group), 613.1f (haste), 508.1a, 603.2 (attack with three or more), 701.8 (random discard), 603.12
    @Test
    fun galliaOfTheEndlessDance() = card(
        name = "Gallia of the Endless Dancing", cost = "{R}{G}", type = "Legendary Creature — Satyr", pt = "2/2",
        text = """
            Haste
            Other Satyrs you control get +1/+1 and have haste.
            Whenever you attack with three or more creatures, you may discard a card at random. If you do, draw two cards.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        static(pt(1, 1), has(Keyword.Haste), affects = Objects.Each(and(another, sub("Satyr"), you))),
        triggered(Trigger.On(listOf(EventPattern.Attack(and(creature, you))), oneOrMore = true, atLeast = 3),
            Step.Pay(cost(CostPart.Discard(what = CostObjects.Choose(cardFilter, n(1)), random = true)), payer = Players.You, bind = "paid"),
            Step.If(Condition.Did("paid"), then = listOf(draw(2)))),
    )

    // CR 509.1c (must block), 700.4 (dies), 121.1
    @Test
    fun treeshakerChimera() = card(
        name = "Treeshaker Chimeras", cost = "{5}{G}{G}", type = "Creature — Chimera", pt = "8/5",
        text = """
            All creatures able to block this creature do so.
            When this creature dies, draw three cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.MustBlock(ObjectFilter.Is(Objects.Self)), affects = Objects.Each(creature)),
        triggered(diesSelf, draw(3)),
    )
}
