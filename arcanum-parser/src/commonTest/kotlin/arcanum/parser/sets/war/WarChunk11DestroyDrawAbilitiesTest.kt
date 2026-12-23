package arcanum.parser.sets.war

import arcanum.api.Ability
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.OracleParser
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * WAR chunk 11: damage by toughness, destroy, discard, draw and granted abilities. The cards are invented, with the real cards'
 * oracle text and the names replaced.
 */
class WarChunk11DestroyDrawAbilitiesTest {

    // ---- Damage by toughness

    // CR 510.1a: each creature you control assigns combat damage equal to its toughness, whatever its power; CR 208.1 (greatest toughness)
    @Test
    fun quetliTheNoonHeart() = card(
        name = "Quetli, the Noon Heart",
        cost = "{2}{G/W}",
        type = "Legendary Planeswalker — Huatli",
        loyalty = "7",
        text = """
            Each creature you control assigns combat damage equal to its toughness rather than its power.
            [−3]: You gain life equal to the greatest toughness among creatures you control.
        """,
    ) parsesTo abilities(
        static(Mechanic.AssignsDamageByToughness, affects = Objects.Each(creatureYouControl)),
        loyalty(-3, doing(Effect.GainLife(Players.You, Value.Of(NumericProperty.Toughness, Objects.Each(creatureYouControl), Combine.Greatest)))),
    )

    // ---- Destroy

    // CR 700.2: one or more of five modes, each with its own target; CR 115.3: one object may be the target of each mode
    @Test
    fun tollOfTheSparkWar() = card(
        name = "Toll of the Spark War",
        cost = "{2}{B}{B}{G}{G}",
        type = "Sorcery",
        text = """
            Choose one or more —
            • Destroy target artifact.
            • Destroy target creature.
            • Destroy target enchantment.
            • Destroy target land.
            • Destroy target planeswalker.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            *listOf("artifact" to artifact, "creature" to creature, "enchantment" to enchantment, "land" to land, "planeswalker" to planeswalker)
                .map { (name, filter) -> mode(destroy(target(name)), targets = listOf(slot(name, filter))) }.toTypedArray(),
            min = 1, max = 5,
        ))),
    )

    // CR 701.8a (destroy), 701.23a (search), 701.24a (shuffle)
    @Test
    fun gravebloomShoot() = card(
        name = "Gravebloom Shoot",
        cost = "{1}{B}{B}{G}",
        type = "Instant",
        text = "Destroy target creature. Search your library for a basic land card, put it onto the battlefield tapped, then shuffle.",
    ) parsesTo abilities(
        spell(
            destroy(target("creature")),
            search(basicLand()),
            move(Objects.Bound("found"), Zone.Battlefield, tapped = true),
            shuffle,
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 115.1: one target that is an artifact or a land
    @Test
    fun rubbleToppling() = card(
        name = "Rubble Toppling",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Destroy target artifact or land.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, land)))),
    )

    // CR 107.3a, 601.2b: X announced and read by the targets' toughness; CR 115.6: up to three; CR 608.2c: the return after
    // the destruction, so creatures it destroyed come back too
    @Test
    fun codaOfEndlessNight() = card(
        name = "Coda of Endless Night",
        cost = "{X}{B}{B}",
        type = "Sorcery",
        text = "Destroy up to three target creatures with toughness X or less. If X is 10 or more, return all creature cards from your graveyard to the battlefield.",
    ) parsesTo abilities(
        spell(
            destroy(target("creatures")),
            ifThen(Condition.Compare(Value.Announced("X"), Comparison.AtLeast, n(10)),
                move(Objects.Each(inYourGraveyard(creature)), Zone.Battlefield)),
            targets = listOf(slot("creatures", and(creature, ObjectFilter.Toughness(Comparison.AtMost, Value.Announced("X"))), min = 0, max = 3)),
            announced = listOf("X"),
        ),
    )

    // CR 700.2 (choose one); CR 406.1 (exile); a card in any graveyard
    @Test
    fun wildgrowthReclaiming() = card(
        name = "Wildgrowth Reclaiming",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            Choose one —
            • Destroy target artifact.
            • Destroy target enchantment.
            • Exile target card from a graveyard.
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
            mode(move(target("card"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
        ),
    )

    // CR 700.2; CR 202.3 (mana value 3 or less); CR 400.3 (its owner's hand)
    @Test
    fun despotsDisdain() = card(
        name = "Despot's Disdain",
        cost = "{U}{B}",
        type = "Instant",
        text = """
            Choose one —
            • Destroy target creature with mana value 3 or less.
            • Return target creature to its owner's hand.
        """,
    ) parsesTo abilities(
        modal(
            mode(destroy(target("creature")), targets = listOf(slot("creature", and(creature, manaValue(Comparison.AtMost, 3))))),
            mode(move(target("creature"), Zone.Hand), targets = listOf(slot("creature", creature))),
        ),
    )

    // ---- Discard

    // CR 701.9a: the target player chooses the two cards; CR 119.3
    @Test
    fun varrielsDuskfugue() = card(
        name = "Varriel's Duskfugue",
        cost = "{3}{B}",
        type = "Sorcery",
        text = "Target player discards two cards and loses 2 life.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Discard(Players.Target("player"), n(2), ObjectFilter.Any)),
            doing(Effect.LoseLife(Players.Target("player"), n(2))),
            targets = listOf(targetPlayer),
        ),
    )

    // ---- Draw

    // CR 603.6a, 614.1a (two cards instead); CR 115.10 (becomes the target of a spell), 401.3 (shuffled into its owner's library)
    @Test
    fun glorbixTheMisplaced() = card(
        name = "Glorbix, the Misplaced",
        cost = "{1}{U}",
        type = "Legendary Creature — Homunculus",
        pt = "1/1",
        text = """
            When Glorbix enters, draw a card. If it entered from your library or was cast from your library, draw two cards instead.
            When Glorbix becomes the target of a spell, shuffle Glorbix into its owner's library.
        """,
    ) parsesTo abilities(
        triggered(entersSelf,
            ifThen(Condition.ObjectMatches(Objects.Self, and(ObjectFilter.OwnedBy(PlayerFilter.You), or(
                ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, from = Zone.Library, to = Zone.Battlefield), role = EventRole.After),
                ObjectFilter.WasCast(from = Zone.Library)))),
                draw(2), otherwise = listOf(draw(1))),
        ),
        triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), by = ObjectFilter.Category(ObjectCategory.Spell))),
            move(Objects.Self, Zone.Library),
            doing(Effect.Shuffle(Players.OwnerOf(Objects.Self))),
        ),
    )

    // CR 614.1a: three cards instead of two while you control a Jace planeswalker (CR 205.3j)
    @Test
    fun mindmagesTriumph() = card(
        name = "Mindmage's Triumph",
        cost = "{2}{U}",
        type = "Sorcery",
        text = "Draw two cards. If you control a Jace planeswalker, draw three cards instead.",
    ) parsesTo abilities(
        spell(ifThen(Condition.Exists(and(sub("Jace"), planeswalker, you), atLeast = 1), draw(3), otherwise = listOf(draw(2)))),
    )

    // CR 603.6a, 603.4 (power 4 or greater as it enters); CR 701.26b (untap target permanent)
    @Test
    fun nailaLeviathanCaller() = card(
        name = "Naila, Leviathan Caller",
        cost = "{2}{G/U}",
        type = "Legendary Planeswalker — Kiora",
        loyalty = "7",
        text = """
            Whenever a creature you control with power 4 or greater enters, draw a card.
            [−1]: Untap target permanent.
        """,
    ) parsesTo abilities(
        triggered(enters(and(creature, you, power(Comparison.AtLeast, 4))), draw(1)),
        loyalty(-1, untapIt(target("permanent")), targets = listOf(slot("permanent", permanentFilter))),
    )

    // CR 700.4 (dies); CR 701.21a: each player sacrifices two of their own creatures, chosen by them, all at once (CR 101.4);
    // CR 205.2a: one permanent of each permanent type kept
    @Test
    fun morvessaGravehostGeneral() = card(
        name = "Morvessa, Gravehost General",
        cost = "{4}{B}{B}",
        type = "Legendary Planeswalker — Liliana",
        loyalty = "6",
        text = """
            Whenever a creature you control dies, draw a card.
            [+1]: Create a 2/2 black Zombie creature token.
            [−4]: Each player sacrifices two creatures of their choice.
            [−9]: Each opponent chooses a permanent they control of each permanent type and sacrifices the rest.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(creatureYouControl, from = Zone.Battlefield, to = Zone.Graveyard)), draw(1)),
        loyalty(1, create(creatureToken("Zombie", listOf(arcanum.api.Color.Black), 2, 2))),
        loyalty(-4, Step.ForEach(arcanum.api.Each.Players(Players.Each(PlayerFilter.Any)), "player", together = true, steps = listOf(
            Step.Choose(arcanum.api.Choice.Objects(and(creature, theirs), n(2), n(2)), bind = "sacrificed", chooser = Players.Bound("player")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed")))))),
        loyalty(-9, Step.ForEach(arcanum.api.Each.Players(Players.Each(PlayerFilter.Opponent)), "player", together = true, steps = keptOfEachType +
            doing(Effect.Sacrifice(Objects.Except(Objects.Each(and(permanentFilter, theirs)), Objects.Union(keptOfEachType.map { Objects.Bound(it.bind) })))))),
    )
    private val theirs = ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("player")))
    private val keptOfEachType = listOf("artifact" to arcanum.api.CardType.Artifact, "battle" to arcanum.api.CardType.Battle,
        "creature" to arcanum.api.CardType.Creature, "enchantment" to arcanum.api.CardType.Enchantment, "land" to arcanum.api.CardType.Land,
        "planeswalker" to arcanum.api.CardType.Planeswalker).map { (name, type) ->
        Step.Choose(arcanum.api.Choice.Objects(and(ObjectFilter.Type(type), theirs), n(1), n(1)), bind = "kept $name", chooser = Players.Bound("player"),
            text = "Choose ${if (name.first() in "aeiou") "an" else "a"} $name you control.")
    }

    // CR 602.2b, 118.3: the cost removes one counter of the activator's choice from one of these permanents they control
    @Test
    fun spiritAugur() = card(
        name = "Spirit Augur",
        cost = "{U}{B}",
        type = "Creature — Zombie Wizard",
        pt = "2/3",
        text = "{T}, Remove a counter from an artifact, creature, land, or planeswalker you control: Draw a card.",
    ) parsesTo abilities(
        activated(cost(tap, CostPart.RemoveCounters(null, n(1), CostObjects.Choose(and(or(artifact, creature, land, planeswalker), you), n(1)))), draw(1)),
    )

    // ---- Granted abilities

    // CR 611.3a (only during your turn), 702.7b (first strike); CR 701.21a (sacrifice another creature as a cost)
    // Audit (unsure) of the sacrifice's cost span: a false alarm; a part that chooses objects spans the objects' phrase
    // ("another creature"), as Cost.spans says and every sacrifice-a cost does
    @Test
    fun furrowFieldRaider() {
        val printed = card(
            name = "Furrow-Field Raider",
            cost = "{2}{R}",
            type = "Creature — Zombie Minotaur Warrior",
            pt = "2/2",
            text = """
                During your turn, this creature has first strike.
                {1}, Sacrifice another creature: This creature gets +2/+0 until end of turn.
            """,
        )
        printed parsesTo abilities(
            static(has(Keyword.FirstStrike), condition = Condition.YourTurn),
            activated(cost(mana("{1}"), sacrificeA(and(another, creature))), pump(Objects.Self, 2, 0)),
        )
        val activated = OracleParser.parse(printed).abilities.filterIsInstance<Ability.Activated>().single()
        assertEquals(listOf("{1}", "another creature"), activated.cost.spans.map { it.of(activated.text!!) })
    }

    // CR 702.20b (vigilance); CR 606.4; CR 122.1: +1/+1 counters on each creature you control and a loyalty counter on each
    // other planeswalker you control, at once
    @Test
    fun ajoraTheBighearted() = card(
        name = "Ajora, the Bighearted",
        cost = "{2}{G}{W}",
        type = "Legendary Planeswalker — Ajani",
        loyalty = "5",
        text = """
            Creatures you control have vigilance.
            [+1]: You gain 3 life.
            [−2]: Put a +1/+1 counter on each creature you control and a loyalty counter on each other planeswalker you control.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Vigilance), affects = Objects.Each(creatureYouControl)),
        loyalty(1, gainLife(3)),
        loyalty(-2, Step.Simultaneously(listOf(
            counters(Objects.Each(creatureYouControl)),
            counters(Objects.Each(and(another, planeswalker, you)), kind = CounterKind.Loyalty),
        ))),
    )

    // CR 702.11a (hexproof) only while untapped (CR 611.3a); CR 106.5 (one mana of any color)
    @Test
    fun edenGroveDruid() = card(
        name = "Eden Grove Druid",
        cost = "{1}{G}",
        type = "Creature — Elf Druid",
        pt = "2/1",
        text = """
            This creature has hexproof as long as it's untapped. (It can't be the target of spells or abilities your opponents control.)
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Hexproof), condition = Condition.ObjectMatches(Objects.Self, not(tapped))),
        activated(cost(tap), add(ManaKind.Choose(n(1)))),
    )

    // CR 611.3a, 702.7b
    @Test
    fun springingBobcat() = card(
        name = "Springing Bobcat",
        cost = "{1}{W}",
        type = "Creature — Cat",
        pt = "2/1",
        text = "During your turn, this creature has first strike.",
    ) parsesTo abilities(
        static(has(Keyword.FirstStrike), condition = Condition.YourTurn),
    )

    // CR 702.15b: lifelink on your planeswalkers too; CR 606.4 (−X, CR 107.3a); CR 205.1b: Vampire in addition to its other
    // types, as it enters (CR 611.2e). Audit (unsure) of the type change: a false alarm, it adds the subtype (addSubtypes)
    @Test
    fun sarovanVengefulBloodlord() = card(
        name = "Sarovan, Vengeful Bloodlord",
        cost = "{2}{W}{B}",
        type = "Legendary Planeswalker — Sorin",
        loyalty = "4",
        text = """
            During your turn, creatures and planeswalkers you control have lifelink.
            [+2]: Sarovan deals 1 damage to target player or planeswalker.
            [−X]: Return target creature card with mana value X from your graveyard to the battlefield. That creature is a Vampire in addition to its other types.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Lifelink), affects = Objects.Each(and(or(creature, planeswalker), you)), condition = Condition.YourTurn),
        loyalty(2, damage(1, Recipients(target = "player or planeswalker")), targets = listOf(
            TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any), min = n(1), max = n(1)))),
        Ability.Activated(cost(CostPart.Loyalty(Value.Times(Value.Announced("X"), -1))), Instructions(
            targets = listOf(slot("card", inYourGraveyard(creature, ObjectFilter.ManaValue(Comparison.Equal, Value.Announced("X"))))),
            steps = listOf(doing(Effect.Move(target("card"), Destination(Zone.Battlefield,
                entersAs = listOf(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Vampire"))))))))),
            announced = listOf("X")), anyTime),
    )
}
