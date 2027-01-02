package arcanum.parser.sets.pcube

import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Measure
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** PCUBE chunk 03: other ways to cast and return. Invented names, the real cards' oracle text. */
class PcubeChunk03CastAndReturnTest {
    // CR 716.2, 601.2d, 115.4: an Adventure whose damage is divided among any number of targets
    @Test
    fun geodeWyrm() = cardFaces(
        Layout.Adventure,
        card(
            name = "Geode Wyrm",
            cost = "{4}{R}{R}",
            type = "Creature — Dragon",
            text = "Flying, haste",
            pt = "4/4",
        ) to abilities(Keyword.Flying, Keyword.Haste),
        card(
            name = "Shatterstar Shard",
            cost = "{4}{R}",
            type = "Sorcery — Adventure",
            text = "Shatterstar Shard deals 4 damage divided as you choose among any number of targets. (Then exile this card. You may cast the creature later from exile.)",
        ) to abilities(
            spell(damage(Value.DividedShare, toAny), targets = listOf(anyTarget.copy(min = n(0), max = null, divided = n(4)))),
        ),
    )

    // CR 115.1d, 702.62a: "up to one" may be none; any player's creature, tapped as it is chosen and as the trigger resolves
    @Test
    fun vigilOfNineLids() = card(
        name = "Vigil of Nine Lids",
        cost = "{4}{W}{W}",
        type = "Creature — Alien Eye",
        text = """
            Flying
            When this creature enters, exile up to one target tapped creature.
            Suspend 5—{1}{W} (Rather than cast this card from your hand, you may pay {1}{W} and exile it with five time counters on it. At the beginning of your upkeep, remove a time counter. When the last is removed, you may cast it without paying its mana cost. It has haste.)
        """,
        pt = "6/6",
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, move(target("creature"), Zone.Exile, postBind = "exiled"),
            targets = listOf(slot("creature", and(tapped, creature), min = 0))),
        Keyword.Suspend(5, manaCost("{1}{W}")),
    )

    // CR 702.85a
    @Test
    fun marrowbraidRunner() = card(
        name = "Marrowbraid Runner",
        cost = "{2}{R}{G}",
        type = "Creature — Elf Berserker",
        text = """
            Haste (This creature can attack and {T} as soon as it comes under your control.)
            Cascade (When you cast this spell, exile cards from the top of your library until you exile a nonland card that costs less. You may cast it without paying its mana cost. Put the exiled cards on the bottom in a random order.)
        """,
        pt = "3/2",
    ) parsesTo abilities(Keyword.Haste, Keyword.Cascade)

    // CR 207.2d (a flavor word), 601.2i, 608.2h: every spell you cast this turn, this one and a cascaded one too
    @Test
    fun dissonantLegionary() = card(
        name = "Dissonant Legionary",
        cost = "{4}{R}",
        type = "Creature — Astartes Warrior",
        text = """
            Cascade (When you cast this spell, exile cards from the top of your library until you exile a nonland card that costs less. You may cast it without paying its mana cost. Put the exiled cards on the bottom in a random order.)
            Sonic Blaster — When this creature enters, it deals damage equal to the number of spells you've cast this turn to any target.
        """,
        pt = "3/2",
    ) parsesTo abilities(
        Keyword.Cascade,
        triggered(
            entersSelf,
            damage(Value.EventsThisTurn(EventPattern.Cast(ObjectFilter.Any, by = PlayerFilter.You), Measure.Events), toAny),
            targets = listOf(anyTarget),
            abilityWord = "Sonic Blaster",
        ),
    )

    // CR 702.62a
    @Test
    fun slowfuseBolt() = card(
        name = "Slowfuse Bolt",
        cost = "{2}{R}",
        type = "Sorcery",
        text = """
            Slowfuse Bolt deals 3 damage to any target.
            Suspend 1—{R} (Rather than cast this card from your hand, you may pay {R} and exile it with a time counter on it. At the beginning of your upkeep, remove a time counter. When the last is removed, you may cast it without paying its mana cost.)
        """,
    ) parsesTo abilities(
        spell(damage(3, toAny), targets = listOf(anyTarget)),
        Keyword.Suspend(1, manaCost("{R}")),
    )

    // CR 702.74a
    @Test
    fun driftfinOracle() = card(
        name = "Driftfin Oracle",
        cost = "{4}{U}",
        type = "Creature — Elemental",
        text = """
            Flying
            When this creature enters, draw two cards.
            Evoke {2}{U} (You may cast this spell for its evoke cost. If you do, it's sacrificed when it enters.)
        """,
        pt = "2/2",
    ) parsesTo abilities(Keyword.Flying, triggered(entersSelf, draw(2)), Keyword.Evoke(manaCost("{2}{U}")))

    // CR 702.36b, 702.74a
    @Test
    fun gloamgullet() = card(
        name = "Gloamgullet",
        cost = "{4}{B}",
        type = "Creature — Elemental",
        text = """
            Fear (This creature can't be blocked except by artifact creatures and/or black creatures.)
            When this creature enters, destroy target nonartifact, nonblack creature.
            Evoke {1}{B} (You may cast this spell for its evoke cost. If you do, it's sacrificed when it enters.)
        """,
        pt = "3/2",
    ) parsesTo abilities(
        Keyword.Fear,
        triggered(entersSelf, destroy(target("permanent")),
            targets = listOf(slot("permanent", and(not(artifact), not(ObjectFilter.OfColor(Color.Black)), creature)))),
        Keyword.Evoke(manaCost("{1}{B}")),
    )

    // CR 207.2c, 608.2c: four tokens in place of the two, asked as the spell resolves
    @Test
    fun denMothersBounty() {
        val bear = creatureToken("Bear", listOf(Color.Green), 2, 2)
        card(
            name = "Den Mother's Bounty",
            cost = "{3}{G}{G}",
            type = "Sorcery",
            text = """
                Create two 2/2 green Bear creature tokens.
                Threshold — Create four 2/2 green Bear creature tokens instead if there are seven or more cards in your graveyard.
                Flashback {5}{G}{G} (You may cast this card from your graveyard for its flashback cost. Then exile it.)
            """,
        ) parsesTo abilities(
            spell(ifThen(Condition.Exists(ObjectFilter.And(yourGraveyard), atLeast = 7), create(bear, n(4)), otherwise = listOf(create(bear, n(2)))))
                .copy(abilityWord = "Threshold"),
            Keyword.Flashback(manaCost("{5}{G}{G}")),
        )
    }

    // CR 702.51a, 702.27a
    @Test
    fun seedlingChorus() = card(
        name = "Seedling Chorus",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)
            Buyback {3} (You may pay an additional {3} as you cast this spell. If you do, put this card into your hand as it resolves.)
            Create a 1/1 green Saproling creature token.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        Keyword.Buyback(manaCost("{3}")),
        spell(create(creatureToken("Saproling", listOf(Color.Green), 1, 1))),
    )

    // CR 701.31a: planeswalking is possible only in a Planechase game; CR 608.2d: an impossible option can't be chosen, so that sentence is no step
    @Test
    fun startTheBlueEngine() = card(
        name = "Start the Blue Engine",
        cost = "{1}{U}",
        type = "Sorcery",
        text = """
            Surveil 2, then draw a card. You may planeswalk. (To surveil 2, look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
            Jump-start (You may cast this card from your graveyard by discarding a card in addition to paying its other costs. Then exile this card.)
        """,
    ) parsesTo abilities(spell(surveil(2), draw(1)), Keyword.JumpStart)

    // CR 207.2d, 603.6a: from any player's graveyard, not only yours; CR 702.84a
    @Test
    fun reawakenedPraetor() = card(
        name = "Reawakened Praetor",
        cost = "{1}{B}",
        type = "Artifact Creature — Necron",
        text = """
            Flying
            Dynastic Codes — When this creature enters from a graveyard, you draw two cards and you lose 2 life.
            Unearth {4}{B} ({4}{B}: Return this card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of the next end step or if it would leave the battlefield. Unearth only as a sorcery.)
        """,
        pt = "2/1",
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(
            on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Graveyard, to = Zone.Battlefield)),
            draw(2),
            loseLife(2),
            abilityWord = "Dynastic Codes",
        ),
        Keyword.Unearth(manaCost("{4}{B}")),
    )

    // CR 506.2, 608.2h: the lands of the player this creature attacks, counted as the trigger resolves; CR 702.141a
    @Test
    fun saltcoastCorsairs() = card(
        name = "Saltcoast Corsairs",
        cost = "{2}{R}",
        type = "Creature — Human Pirate",
        text = """
            Trample
            Whenever this creature attacks, it gets +1/+0 until end of turn for each land defending player controls.
            Encore {4}{R}{R} ({4}{R}{R}, Exile this card from your graveyard: For each opponent, create a token copy that attacks that opponent this turn if able. They gain haste. Sacrifice them at the beginning of the next end step. Activate only as a sorcery.)
        """,
        pt = "0/3",
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(attacksSelf, untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(
            count(and(land, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))))), n(0)))),
        Keyword.Encore(manaCost("{4}{R}{R}")),
    )

    // CR 115.1, 608.2g, 118.9: the mana value limit is for all three kinds of card; CR 614.1a: only the spell is exiled, from the Stack
    @Test
    fun emericVale() = card(
        name = "Emeric Vale, Cunning Magnate",
        cost = "{4}{U}",
        type = "Legendary Creature — Human Artificer Villain",
        text = "When Emeric Vale enters, you may cast target artifact, instant, or sorcery card with mana value 4 or less from your graveyard without paying its mana cost. If that spell would be put into your graveyard, exile it instead.",
        pt = "3/4",
    ) parsesTo abilities(
        triggered(
            entersSelf,
            Step.May(listOf(doing(Effect.Cast(target("card"), PlayKind.Cast, withoutPaying = true, bind = "spell", caster = Players.You))), player = Players.You),
            doing(Effect.ApplyMechanics(
                listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Bound("spell")), from = Zone.Stack, to = Zone.Graveyard),
                    modify = listOf(Modification.ChangeDestination(Destination(Zone.Exile))))),
                null,
                Duration.Indefinitely,
            )),
            targets = listOf(slot("card", inYourGraveyard(or(artifact, instant, sorcery), manaValue(Comparison.AtMost, 4)))),
        ),
    )
}
