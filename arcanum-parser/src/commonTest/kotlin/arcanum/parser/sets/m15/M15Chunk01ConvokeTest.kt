package arcanum.parser.sets.m15

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M15 chunk 01: the convoke cards (CR 702.51). The cards are invented, with the real cards' oracle text. */
class M15Chunk01ConvokeTest {
    // CR 601.2c, 107.3a: exactly X targets, X announced for the spell
    @Test
    fun returnToTheRanks() = card(
        name = "Muster the Fallen Ranks",
        cost = "{X}{W}{W}",
        type = "Sorcery",
        text = """
            $CONVOKE_TEXT
            Return X target creature cards with mana value 2 or less from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(
            move(target("card"), Zone.Battlefield),
            targets = listOf(TargetSlot("card", TargetKind.Objects(inYourGraveyard(creature, manaValue(Comparison.AtMost, 2))),
                min = Value.Announced("X"), max = Value.Announced("X"))),
            announced = listOf("X"),
        ),
    )

    // CR 107.3a, 701.23a (a search bounded by the announced X)
    @Test
    fun chordOfCalling() = card(
        name = "Hymn of Beckoning",
        cost = "{X}{G}{G}{G}",
        type = "Instant",
        text = """
            $CONVOKE_TEXT
            Search your library for a creature card with mana value X or less, put it onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(
            search(and(creature, ObjectFilter.ManaValue(Comparison.AtMost, Value.Announced("X")))),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle,
            announced = listOf("X"),
        ),
    )

    // CR 115.4 (any target)
    @Test
    fun covenantOfBlood() = card(
        name = "Pact of Red Rain",
        cost = "{6}{B}",
        type = "Sorcery",
        text = """
            $CONVOKE_TEXT
            Pact of Red Rain deals 4 damage to any target and you gain 4 life.
        """,
    ) parsesTo abilities(Keyword.Convoke, spell(damage(4, toAny), gainLife(4), targets = listOf(anyTarget)))

    @Test
    fun crowdsFavor() = card(
        name = "Throng's Blessing",
        cost = "{R}",
        type = "Instant",
        text = """
            $CONVOKE_TEXT
            Target creature gets +1/+0 and gains first strike until end of turn. (It deals combat damage before creatures without first strike.)
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(pump(target("creature"), 1, 0, has(Keyword.FirstStrike)), targets = listOf(slot("creature", creature))),
    )

    // CR 506.4 (attacking, blocking)
    @Test
    fun devouringLight() = card(
        name = "Searing Dawnlight",
        cost = "{1}{W}{W}",
        type = "Instant",
        text = """
            $CONVOKE_TEXT
            Exile target attacking or blocking creature.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(move(target("creature"), Zone.Exile),
            targets = listOf(slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature)))),
    )

    // CR 110.2a (it enters under your control, whoever owns it)
    @Test
    fun endlessObedience() = card(
        name = "Unquestioning Servitude",
        cost = "{4}{B}{B}",
        type = "Sorcery",
        text = """
            $CONVOKE_TEXT
            Put target creature card from a graveyard onto the battlefield under your control.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(move(target("card"), Zone.Battlefield, controller = Players.You),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )

    @Test
    fun ephemeralShields() = card(
        name = "Fleeting Bulwark",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            $CONVOKE_TEXT
            Target creature gains indestructible until end of turn. (Damage and effects that say "destroy" don't destroy it.)
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(gains(target("creature"), Keyword.Indestructible), targets = listOf(slot("creature", creature))),
    )

    @Test
    fun feralIncarnation() = card(
        name = "Savage Rebirth",
        cost = "{8}{G}",
        type = "Sorcery",
        text = """
            $CONVOKE_TEXT
            Create three 3/3 green Beast creature tokens.
        """,
    ) parsesTo abilities(Keyword.Convoke, spell(create(creatureToken("Beast", listOf(Color.Green), 3, 3), n(3))))

    @Test
    fun gatherCourage() = card(
        name = "Borrow Bravery",
        cost = "{G}",
        type = "Instant",
        text = """
            $CONVOKE_TEXT
            Target creature gets +2/+2 until end of turn.
        """,
    ) parsesTo abilities(Keyword.Convoke, spell(pump(target("creature"), 2, 2), targets = listOf(slot("creature", creature))))

    // CR 603.3d, 608.2d: the target is chosen as the ability goes on the stack, "you may" as it resolves
    @Test
    fun livingTotem() = card(
        name = "Breathing Idol",
        cost = "{3}{G}",
        type = "Creature — Plant Elemental",
        pt = "2/3",
        text = """
            $CONVOKE_TEXT
            When this creature enters, you may put a +1/+1 counter on another target creature.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        triggered(entersSelf, Step.May(listOf(counters(target("creature"))), Players.You), targets = listOf(slot("creature", and(another, creature)))),
    )

    @Test
    fun meditationPuzzle() = card(
        name = "Tranquil Labyrinth",
        cost = "{3}{W}{W}",
        type = "Instant",
        text = """
            $CONVOKE_TEXT
            You gain 8 life.
        """,
    ) parsesTo abilities(Keyword.Convoke, spell(gainLife(8)))

    @Test
    fun nissasExpedition() = card(
        name = "Trailblazer's Journey",
        cost = "{4}{G}",
        type = "Sorcery",
        text = """
            $CONVOKE_TEXT
            Search your library for up to two basic land cards, put them onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(search(basicLand(), max = 2), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle),
    )

    // CR 614.1c, 614.12a (chosen as it enters), 607.2d (the chosen type)
    @Test
    fun obeliskOfUrd() = card(
        name = "Monolith of Kin",
        cost = "{6}",
        type = "Artifact",
        text = """
            $CONVOKE_TEXT
            As this artifact enters, choose a creature type.
            Creatures you control of the chosen type get +2/+2.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.AsEnters(listOf(Step.Choose(Choice.CreatureType, bind = "type", chooser = Players.You, remember = true)))))),
        static(pt(2, 2), affects = Objects.Each(and(creature, you, ObjectFilter.Sub(SubtypeRef.Remembered("type"))))),
    )

    @Test
    fun overwhelm() = card(
        name = "Stampede Together",
        cost = "{5}{G}{G}",
        type = "Sorcery",
        text = """
            $CONVOKE_TEXT
            Creatures you control get +3/+3 until end of turn.
        """,
    ) parsesTo abilities(Keyword.Convoke, spell(pump(Objects.Each(creatureYouControl), 3, 3)))

    // CR 604.3, 208.2a
    @Test
    fun seraphOfTheMasses() = card(
        name = "Angel of the Multitude",
        cost = "{5}{W}{W}",
        type = "Creature — Angel",
        pt = "*/*",
        text = """
            $CONVOKE_TEXT
            Flying
            Angel of the Multitude's power and toughness are each equal to the number of creatures you control.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        Keyword.Flying,
        static(Mechanic.SetPowerToughness(count(creatureYouControl), count(creatureYouControl)), characteristicDefining = true),
    )

    @Test
    fun siegeWurm() = card(
        name = "Palisade Wurm",
        cost = "{5}{G}{G}",
        type = "Creature — Wurm",
        pt = "5/5",
        text = """
            $CONVOKE_TEXT
            Trample
        """,
    ) parsesTo abilities(Keyword.Convoke, Keyword.Trample)

    // CR 201.3 (a nonland card name), 701.23b (cards in a hidden zone needn't be found): any player, you included
    @Test
    fun stainTheMind() = card(
        name = "Scour the Thoughts",
        cost = "{4}{B}",
        type = "Sorcery",
        text = """
            $CONVOKE_TEXT
            Choose a nonland card name. Search target player's graveyard, hand, and library for any number of cards with that name and exile them. Then that player shuffles.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(
            Step.Choose(Choice.CardName(nonland), bind = "name", chooser = Players.You),
            doing(Effect.Search(Players.Target("player"), ObjectFilter.ChosenName("name"),
                max = count(and(ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("player"))),
                    or(inZone(Zone.Graveyard), inZone(Zone.Hand), inZone(Zone.Library)))),
                zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library), bind = "found", searcher = Players.You, min = n(0))),
            move(Objects.Bound("found"), Zone.Exile),
            doing(Effect.Shuffle(Players.Target("player"))),
            targets = listOf(targetPlayer),
        ),
    )

    @Test
    fun stokeTheFlames() = card(
        name = "Feed the Blaze",
        cost = "{2}{R}{R}",
        type = "Instant",
        text = """
            $CONVOKE_TEXT
            Feed the Blaze deals 4 damage to any target.
        """,
    ) parsesTo abilities(Keyword.Convoke, spell(damage(4, toAny), targets = listOf(anyTarget)))

    @Test
    fun triplicateSpirits() = card(
        name = "Threefold Haunting",
        cost = "{4}{W}{W}",
        type = "Sorcery",
        text = """
            $CONVOKE_TEXT
            Create three 1/1 white Spirit creature tokens with flying.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(create(creatureToken("Spirit", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Flying)), n(3))),
    )

    @Test
    fun unmakeTheGraves() = card(
        name = "Rob the Tombs",
        cost = "{4}{B}",
        type = "Instant",
        text = """
            $CONVOKE_TEXT
            Return up to two target creature cards from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Convoke,
        spell(move(target("cards"), Zone.Hand), targets = listOf(slot("cards", inYourGraveyard(creature), min = 0, max = 2))),
    )

    @Test
    fun willForgedGolem() = card(
        name = "Consensus Golem",
        cost = "{6}",
        type = "Artifact Creature — Golem",
        pt = "4/4",
        text = CONVOKE_TEXT,
    ) parsesTo abilities(Keyword.Convoke)
}
