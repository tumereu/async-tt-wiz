package arcanum.parser.sets.bfz

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * BFZ chunk 11: Auras (CR 303.4), planeswalkers (CR 606), scry (CR 701.22), sacrifice as an additional cost (CR 601.2b), "whenever you gain
 * life", and effects that change creatures until end of turn.
 */
class BfzChunk11AurasLifeAndWalkersTest {
    private val youGainLife: Trigger = on(EventPattern.GainLife(PlayerFilter.You))

    // ---- Auras

    // CR 702.5a, 603.6a, 613.1f
    @Test
    fun angelicGift() = card(
        name = "Feathered Boon",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, draw a card.
            Enchanted creature has flying.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, draw(1)),
        static(has(Keyword.Flying), affects = enchanted),
    )

    // CR 702.5a, 613.4c, 702.10b
    @Test
    fun goblinWarPaint() = card(
        name = "Goblin Battle Daubing",
        cost = "{1}{R}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2 and has haste.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.Haste), affects = enchanted),
    )

    // CR 702.5a, 613.4c, 613.1f: only flying is lost
    @Test
    fun tighteningCoils() = card(
        name = "Constricting Loops",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets -6/-0 and loses flying.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(-6, 0), Mechanic.LoseAbilities(Keyword.Flying), affects = enchanted),
    )

    // ---- Planeswalkers

    // CR 606.4, 115.1 (two target slots, each "up to one"), 608.2d (a creature card and/or a land card), 114.1, 701.14a (fight)
    @Test
    fun kioraMasterOfTheDepths() = card(
        name = "Neria, Mistress of the Deeps",
        cost = "{2}{G}{U}",
        type = "Legendary Planeswalker — Kiora",
        loyalty = "4",
        text = """
            [+1]: Untap up to one target creature and up to one target land.
            [−2]: Reveal the top four cards of your library. You may put a creature card and/or a land card from among them into your hand. Put the rest into your graveyard.
            [−8]: You get an emblem with "Whenever a creature you control enters, you may have it fight target creature." Then create three 8/8 blue Octopus creature tokens.
        """,
    ) parsesTo abilities(
        loyalty(1, untapIt(Objects.Union(listOf(target("creature"), target("land")))),
            targets = listOf(slot("creature", creature, min = 0), slot("land", land, min = 0))),
        loyalty(-2,
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(4), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            Step.Choose(Choice.Objects(land, n(0), n(1), from = Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen"))),
                bind = "chosen second", chooser = Players.You),
            Step.Bind(Objects.Union(listOf(Objects.Bound("chosen"), Objects.Bound("chosen second"))), "picked both"),
            move(Objects.Bound("picked both"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("picked both")), Zone.Graveyard)),
        loyalty(-8,
            doing(Effect.CreateEmblem(listOf(triggered(enters(creatureYouControl),
                Step.May(listOf(doing(Effect.Fight(Objects.EventObject(EventRole.After), target("creature")))), player = Players.You),
                targets = listOf(slot("creature", creature)))), Players.You)),
            create(creatureToken("Octopus", listOf(Color.Blue), 8, 8), n(3))),
    )

    // CR 606.4, 205.1b (still a planeswalker), 611.2a, 615.1 (prevention for the turn), 114.1
    @Test
    fun gideonAllyOfZendikar() = card(
        name = "Gideon, Zendikar's Friend",
        cost = "{2}{W}{W}",
        type = "Legendary Planeswalker — Gideon",
        loyalty = "4",
        text = """
            [+1]: Until end of turn, Gideon becomes a 5/5 Human Soldier Ally creature with indestructible that's still a planeswalker. Prevent all damage that would be dealt to him this turn.
            [0]: Create a 2/2 white Knight Ally creature token.
            [−4]: You get an emblem with "Creatures you control get +1/+1."
        """,
    ) parsesTo abilities(
        loyalty(1,
            untilEndOfTurn(Objects.Self,
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf("Human", "Soldier", "Ally").map { SubtypeRef.Literal(Subtype(it)) }),
                Mechanic.SetPowerToughness(n(5), n(5)),
                has(Keyword.Indestructible)),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any,
                RecipientFilter(objects = ObjectFilter.Is(Objects.Self))))), null, Duration.EndOfTurn))),
        loyalty(0, create(creatureToken("Knight Ally", listOf(Color.White), 2, 2))),
        loyalty(-4, doing(Effect.CreateEmblem(listOf(static(pt(1, 1), affects = Objects.Each(creatureYouControl))), Players.You))),
    )

    // ---- Scry

    // CR 701.22a, 107.3 (X as the text defines it), 608.2h
    @Test
    fun uginsInsight() = card(
        name = "Insight of the Unmaker",
        cost = "{3}{U}{U}",
        type = "Sorcery",
        text = "Scry X, where X is the greatest mana value among permanents you control, then draw three cards.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Scry(Players.You, Value.Of(NumericProperty.ManaValue, Objects.Each(and(permanentFilter, you)), Combine.Greatest))),
            draw(3)),
    )

    // CR 510.2, 603.2, 701.22a
    @Test
    fun windriderPatrol() = card(
        name = "Galecrest Patrol",
        cost = "{3}{U}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "4/3",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, scry 2. (Look at the top two cards of your library, then put any number of them on the bottom and the rest on top in any order.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer, scry(2)),
    )

    // ---- Additional costs

    // Audit (unsure, about the text span alone): a false alarm, the cost is the sacrifice of one creature. CR 601.2b, 601.2h
    @Test
    fun altarsReap() = card(
        name = "Reaping at the Altar",
        cost = "{1}{B}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Draw two cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))),
        spell(draw(2)),
    )

    // CR 601.2b, 601.2h, 701.8a
    @Test
    fun boneSplinters() = card(
        name = "Splintered Bones",
        cost = "{B}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a creature.
            Destroy target creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))),
        spell(destroy(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // ---- Until end of turn

    // CR 508.1, 608.2h (the other attacking Allies are counted as it resolves)
    @Test
    fun angelicCaptain() = card(
        name = "Seraph Captain",
        cost = "{3}{R}{W}",
        type = "Creature — Angel Ally",
        pt = "4/3",
        text = """
            Flying
            Whenever this creature attacks, it gets +1/+1 until end of turn for each other attacking Ally.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        count(and(another, attacking, sub("Ally"))).let { allies ->
            triggered(attacksSelf, untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(allies, allies)))
        },
    )

    // CR 611.2c, 613.1f (a granted ability), 120.1 (the creature with the ability is the damage's source)
    @Test
    fun gruesomeSlaughter() = card(
        name = "Grisly Culling",
        cost = "{6}",
        type = "Sorcery",
        text = "Until end of turn, colorless creatures you control gain \"{T}: This creature deals damage equal to its power to target creature.\"",
    ) parsesTo abilities(
        spell(gains(Objects.Each(and(colorless, creature, you)),
            activated(cost(tap), damage(power(Objects.Self), toObjects(target("creature"))), targets = listOf(slot("creature", creature))))),
    )

    // CR 602.1a, 613.4c
    @Test
    fun hagraSharpshooter() = card(
        name = "Hagra Marksman",
        cost = "{2}{B}",
        type = "Creature — Human Assassin Ally",
        pt = "2/2",
        text = "{4}{B}: Target creature gets -1/-1 until end of turn.",
    ) parsesTo abilities(
        activated(manaCost("{4}{B}"), pump(target("creature"), -1, -1), targets = listOf(slot("creature", creature))),
    )

    // CR 119.9 (once for each time life is gained)
    @Test
    fun kalastriaNightwatch() = card(
        name = "Nightwatch of Kalastria",
        cost = "{4}{B}",
        type = "Creature — Vampire Warrior Ally",
        pt = "4/5",
        text = "Whenever you gain life, this creature gains flying until end of turn.",
    ) parsesTo abilities(
        triggered(youGainLife, gains(Objects.Self, Keyword.Flying)),
    )

    // CR 119.9, 613.4c
    @Test
    fun malakirFamiliar() = card(
        name = "Familiar of Malakir",
        cost = "{2}{B}",
        type = "Creature — Bat",
        pt = "2/1",
        text = """
            Flying, deathtouch
            Whenever you gain life, this creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Deathtouch,
        triggered(youGainLife, pump(Objects.Self, 1, 1)),
    )

    // CR 119.9, 702.2b
    @Test
    fun nirkanaAssassin() = card(
        name = "Assassin of Nirkana",
        cost = "{2}{B}",
        type = "Creature — Vampire Assassin Ally",
        pt = "2/3",
        text = "Whenever you gain life, this creature gains deathtouch until end of turn. (Any amount of damage it deals to a creature is enough to destroy it.)",
    ) parsesTo abilities(
        triggered(youGainLife, gains(Objects.Self, Keyword.Deathtouch)),
    )

    // CR 611.2a, 305.4 (putting a land onto the battlefield isn't playing it)
    @Test
    fun swellOfGrowth() = card(
        name = "Surge of Growth",
        cost = "{1}{G}",
        type = "Instant",
        text = "Target creature gets +2/+2 until end of turn. You may put a land card from your hand onto the battlefield.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 2),
            Step.Choose(Choice.Objects(and(land, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
            targets = listOf(slot("creature", creature))),
    )

    // CR 115.1 (up to two targets), 613.4c, 119.3
    @Test
    fun tandemTactics() = card(
        name = "Paired Tactics",
        cost = "{1}{W}",
        type = "Instant",
        text = "Up to two target creatures each get +1/+2 until end of turn. You gain 2 life.",
    ) parsesTo abilities(
        spell(pump(target("creatures"), 1, 2), gainLife(2), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )
}
