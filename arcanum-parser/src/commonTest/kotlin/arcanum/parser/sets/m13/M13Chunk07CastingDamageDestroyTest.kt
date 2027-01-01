package arcanum.parser.sets.m13

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertEquals

/** Magic 2013 chunk 07: when spells may be cast, new targets, countering, tokens, damage and destroying. */
class M13Chunk07CastingDamageDestroyTest {
    private val spellSlot = slot("spell", spellFilter)
    private val greatestPower = Value.Of(NumericProperty.Power, Objects.Each(creatureYouControl), Combine.Greatest)
    private val drake = creatureToken("Drake", listOf(Color.Blue), 2, 2, listOf(Keyword.Flying))
    private val beast = creatureToken("Beast", listOf(Color.Green), 3, 3)

    // ---- Casting

    // CR 601.3b, 702.8a
    @Test
    fun verdana() = card(
        name = "Verdana, Herald of the Glade", cost = "{2}{G}{G}", type = "Legendary Creature — Elf Shaman", pt = "4/4",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            You may cast green creature spells as though they had flash.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Ability.Static(listOf(Mechanic.CastAsThoughFlash(and(ObjectFilter.OfColor(Color.Green), creature, spellFilter))), affects = Affected.Players(Players.You)),
    )

    // CR 601.3, 500.7: your first three turns, the current one included
    @Test
    fun dawnboundAvenger() = card(
        name = "Dawnbound Avenger", cost = "{W}{W}", type = "Creature — Angel", pt = "3/3",
        text = """
            You can't cast Dawnbound Avenger during your first, second, or third turns of the game.
            Flying, vigilance
        """,
    ) parsesTo abilities(
        static(Mechanic.CastRestriction(condition = Condition.Not(Condition.And(listOf(Condition.YourTurn,
            Condition.Compare(left = Value.TurnsTaken(Players.You), comparison = Comparison.AtMost, right = n(3))))))),
        Keyword.Flying,
        Keyword.Vigilance,
    )

    // ---- Spells as targets

    // CR 115.7d: any of the targets may stay as it is
    @Test
    fun sidewaysGlance() = card(
        name = "Sideways Glance", cost = "{U}{U}", type = "Instant",
        text = "You may choose new targets for target spell.",
    ) parsesTo abilities(
        spell(doing(Effect.ChangeTargets(target("spell"), Players.You, optional = true)), targets = listOf(spellSlot)),
    )

    // CR 701.6a, 701.26b, 608.2d: the lands are chosen as it resolves, not targeted
    @Test
    fun tidalRewinding() = card(
        name = "Tidal Rewinding", cost = "{2}{U}{U}", type = "Instant",
        text = "Counter target spell. Untap up to four lands.",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))),
            Step.Choose(Choice.Objects(land, n(0), n(4)), bind = "untapped", chooser = Players.You),
            untapIt(Objects.Bound("untapped")), targets = listOf(spellSlot)),
    )

    // ---- Tokens

    // CR 111.4, 608.2h
    @Test
    fun sporebedEruption() = card(
        name = "Sporebed Eruption", cost = "{3}{G}", type = "Sorcery",
        text = "Create X 1/1 green Saproling creature tokens, where X is the greatest power among creatures you control.",
    ) parsesTo abilities(spell(create(creatureToken("Saproling", listOf(Color.Green), 1, 1), greatestPower)))

    // CR 606.4, 608.2h
    @Test
    fun torvald() = card(
        name = "Torvald, Beast Caller", cost = "{2}{G}{G}{G}", type = "Legendary Planeswalker — Garruk", loyalty = "3",
        text = """
            [+1]: Create a 3/3 green Beast creature token.
            [−3]: Draw cards equal to the greatest power among creatures you control.
            [−6]: Create a 6/6 green Wurm creature token for each land you control.
        """,
    ) parsesTo abilities(
        loyalty(1, create(beast)),
        loyalty(-3, doing(Effect.Draw(Players.You, greatestPower))),
        loyalty(-6, create(creatureToken("Wurm", listOf(Color.Green), 6, 6), count(and(land, you)))),
    )

    // CR 111.4
    @Test
    fun invocationOfTheSkerry() = card(
        name = "Invocation of the Skerry", cost = "{2}{U}{U}", type = "Sorcery",
        text = "Create two 2/2 blue Drake creature tokens with flying.",
    ) parsesTo abilities(spell(create(drake, n(2))))

    // CR 601.2i, 111.4
    @Test
    fun merrowSkycaller() = card(
        name = "Merrow Skycaller", cost = "{2}{U}{U}", type = "Legendary Creature — Merfolk Wizard", pt = "2/2",
        text = "Whenever you cast an instant or sorcery spell, create a 2/2 blue Drake creature token with flying.",
    ) parsesTo abilities(triggered(youCast(or(instant, sorcery)), create(drake)))

    // ---- Damage

    // CR 602.1a, 701.21a: any Goblin permanent, this creature too
    @Test
    fun fusePeddler() = card(
        name = "Fuse Peddler", cost = "{2}{R}", type = "Creature — Goblin Rogue", pt = "1/1",
        text = "{1}{R}, Sacrifice a Goblin: This creature deals 4 damage to target creature.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{R}"), sacrificeA(sub("Goblin"))), damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 603.7b: "when you next cast" triggers once; 707.10c; 115.4
    @Test
    fun pyrra() = card(
        name = "Pyrra, the Kindled", cost = "{3}{R}", type = "Legendary Planeswalker — Chandra", loyalty = "3",
        text = """
            [+1]: Pyrra deals 1 damage to any target.
            [−2]: When you next cast an instant or sorcery spell this turn, copy that spell. You may choose new targets for the copy.
            [−6]: Pyrra deals 6 damage to each of up to six targets.
        """,
    ) parsesTo abilities(
        loyalty(1, damage(1, toAny), targets = listOf(anyTarget)),
        loyalty(-2, doing(Effect.CreateDelayedTrigger(youCast(and(or(instant, sorcery), spellFilter)), Instructions(steps = listOf(
            doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), controller = Players.You, newTargets = true)))),
            duration = Duration.EndOfTurn, repeats = false))),
        loyalty(-6, damage(6, toAny), targets = listOf(anyTarget.copy(min = n(0), max = n(6)))),
    )

    // CR 603.10a, 603.3d, 608.2d
    @Test
    fun snickeringFirebrand() = card(
        name = "Snickering Firebrand", cost = "{R}", type = "Creature — Goblin Shaman", pt = "1/1",
        text = "When this creature dies, you may have it deal 1 damage to any target.",
    ) parsesTo abilities(triggered(diesSelf, Step.May(listOf(damage(1, toAny)), Players.You), targets = listOf(anyTarget)))

    // CR 107.3a, 120.3
    @Test
    fun webspanLurker() = card(
        name = "Webspan Lurker", cost = "{3}{G}{G}", type = "Creature — Spider", pt = "2/7",
        text = """
            Reach
            {X}{G}{G}: This creature deals X damage to each creature with flying.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        Ability.Activated(manaCost("{X}{G}{G}"), Instructions(
            steps = listOf(damage(Value.Announced("X"), toObjects(Objects.Each(and(creature, kw(Keyword.Flying.kind)))))),
            announced = listOf("X")), anyTime),
    )

    // CR 608.2c, 701.26a: "those creatures" are the ones the damage was aimed at, named before it is dealt, never the entering Dragon (which the
    // reading before this one tapped)
    @Test
    fun skybreakerGalewyrm() = card(
        name = "Skybreaker Galewyrm", cost = "{3}{R}{R}", type = "Creature — Dragon", pt = "5/5",
        text = """
            Flying
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            When this creature enters, it deals 1 damage to each creature with flying your opponents control. Tap those creatures.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        triggered(entersSelf,
            Step.Bind(Objects.Each(and(creature, kw(Keyword.Flying.kind), opponents)), "those"),
            damage(1, toObjects(Objects.Each(and(creature, kw(Keyword.Flying.kind), opponents)))),
            tapIt(Objects.Bound("those"))),
    )

    // CR 608.2c: with no creatures named before them, "those creatures" isn't read as the one object the trigger is about
    @Test
    fun thoseCreaturesAreNeverTheEnteringCreature() {
        val text = "When this creature enters, draw a card. Tap those creatures."
        assertEquals(listOf<Ability>(Ability.Unparsed(text)),
            OracleParser.parse(OracleCard("Lullaby Heron", "{2}{U}", "Creature — Bird", text, power = "1", toughness = "3")).abilities)
    }

    // CR 608.2c, 301.5
    @Test
    fun slagheapVerdict() = card(
        name = "Slagheap Verdict", cost = "{3}{R}{R}", type = "Sorcery",
        text = "Slagheap Verdict deals 5 damage to target creature. Destroy all Equipment attached to that creature.",
    ) parsesTo abilities(
        spell(damage(5, toObjects(target("creature"))), destroy(Objects.AttachmentsOf(target("creature"), equipment)),
            targets = listOf(slot("creature", creature))),
    )

    // ---- Destroying

    // CR 603.6a, 702.2b, 701.8a: one target of any of the three types
    @Test
    fun causticPuddle() = card(
        name = "Caustic Puddle", cost = "{3}{G}{G}", type = "Creature — Ooze", pt = "2/2",
        text = """
            Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)
            When this creature enters, destroy target artifact, enchantment, or land.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(entersSelf, destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment, land)))),
    )

    // CR 602.5a, 701.8a
    @Test
    fun giantfellerSquire() = card(
        name = "Giantfeller Squire", cost = "{2}{W}", type = "Creature — Human Soldier", pt = "1/1",
        text = "{T}: Destroy target creature with power 4 or greater.",
    ) parsesTo abilities(
        activated(cost(tap), destroy(target("creature")), targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
    )

    // CR 603.6a, 608.2d
    @Test
    fun clericOfTheBrokenIcon() = card(
        name = "Cleric of the Broken Icon", cost = "{1}{W}", type = "Creature — Human Cleric", pt = "2/2",
        text = "When this creature enters, you may destroy target enchantment.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(destroy(target("enchantment"))), Players.You), targets = listOf(slot("enchantment", enchantment))),
    )
}
