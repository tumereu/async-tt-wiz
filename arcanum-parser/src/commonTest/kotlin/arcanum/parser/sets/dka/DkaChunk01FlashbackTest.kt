package arcanum.parser.sets.dka

import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DKA chunk 01: flashback (CR 702.34a), and spells that do more when cast from a graveyard (CR 608.2c: "instead" replaces the instruction
 * before it). Invented names, the real cards' oracle text. */
class DkaChunk01FlashbackTest {
    private val flashbackLine = "(You may cast this card from your graveyard for its flashback cost. Then exile it.)"
    private fun flashback(cost: String) = Keyword.Flashback(manaCost(cost))
    private val castFromGraveyard = Condition.CastFrom(Zone.Graveyard, Objects.Self)
    private val creatureSlot = slot("creature", creature)
    private val x = Value.Announced("X")

    // ---- More when cast from a graveyard

    // CR 701.23d-e: exactly the number named, not revealed; CR 701.24a: one shuffle, whichever search it was
    @Test
    fun waxingAmbition() = card(
        name = "Waxing Ambition",
        cost = "{4}{B}",
        type = "Sorcery",
        text = """
            Search your library for a card and put that card into your hand. If this spell was cast from a graveyard, instead search your library for two cards and put those cards into your hand. Then shuffle.
            Flashback {7}{B} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(
            ifThen(castFromGraveyard,
                search(ObjectFilter.Any, max = 2), move(Objects.Bound("found"), Zone.Hand, postBind = "moved"),
                otherwise = listOf(search(cardFilter), move(Objects.Bound("found"), Zone.Hand))),
            shuffle,
        ),
        flashback("{7}{B}"),
    )

    // CR 701.17a, 107.3a: the same player, twice X
    @Test
    fun swellingConfusion() = card(
        name = "Swelling Confusion",
        cost = "{X}{U}",
        type = "Sorcery",
        text = """
            Target player mills X cards. If this spell was cast from a graveyard, that player mills twice that many cards instead.
            Flashback {X}{U} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(
            ifThen(castFromGraveyard,
                doing(Effect.Mill(Players.Target("player"), Value.Times(x, 2))),
                otherwise = listOf(doing(Effect.Mill(Players.Target("player"), x)))),
            targets = listOf(targetPlayer),
            announced = listOf("X"),
        ),
        flashback("{X}{U}"),
    )

    // CR 122.1a
    @Test
    fun swellingSavagery() = card(
        name = "Swelling Savagery",
        cost = "{2}{G}{G}",
        type = "Sorcery",
        text = """
            Put five +1/+1 counters on target creature. If this spell was cast from a graveyard, put ten +1/+1 counters on that creature instead.
            Flashback {5}{G}{G} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(
            ifThen(castFromGraveyard, counters(target("creature"), 10), otherwise = listOf(counters(target("creature"), 5))),
            targets = listOf(creatureSlot),
        ),
        flashback("{5}{G}{G}"),
    )

    // CR 111.4
    @Test
    fun swellingDevotion() {
        val human = creatureToken("Human", listOf(Color.White), 1, 1)
        card(
            name = "Swelling Devotion",
            cost = "{3}{W}{W}",
            type = "Sorcery",
            text = """
                Create five 1/1 white Human creature tokens. If this spell was cast from a graveyard, create ten of those tokens instead.
                Flashback {7}{W}{W} $flashbackLine
            """,
        ) parsesTo abilities(
            spell(ifThen(castFromGraveyard, create(human, n(10)), otherwise = listOf(create(human, n(5))))),
            flashback("{7}{W}{W}"),
        )
    }

    // CR 707.10c
    @Test
    fun swellingVengeance() {
        val copy = doing(Effect.CopySpell(target("spell"), controller = Players.You, newTargets = true))
        card(
            name = "Swelling Vengeance",
            cost = "{R}{R}",
            type = "Instant",
            text = """
                Copy target instant or sorcery spell you control. If this spell was cast from a graveyard, copy that spell twice instead. You may choose new targets for the copies.
                Flashback {3}{R}{R} $flashbackLine
            """,
        ) parsesTo abilities(
            spell(
                ifThen(castFromGraveyard, Step.Repeat(n(2), listOf(copy)), otherwise = listOf(copy)),
                targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter, you))),
            ),
            flashback("{3}{R}{R}"),
        )
    }

    // ---- One target

    // CR 108.3, 400.3: owned, whoever controls it
    @Test
    fun rescuingClasp() = card(
        name = "Rescuing Clasp",
        cost = "{U}",
        type = "Instant",
        text = """
            Return target creature you own to your hand.
            Flashback {W} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand), targets = listOf(slot("creature", and(creature, ObjectFilter.OwnedBy(PlayerFilter.You))))),
        flashback("{W}"),
    )

    // CR 509.1b
    @Test
    fun slySidestep() = card(
        name = "Sly Sidestep",
        cost = "{U}",
        type = "Sorcery",
        text = """
            Target creature can't be blocked this turn.
            Flashback {U} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.CantBeBlocked), targets = listOf(creatureSlot)),
        flashback("{U}"),
    )

    // CR 115.1
    @Test
    fun scaldingPitch() = card(
        name = "Scalding Pitch",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Scalding Pitch deals 3 damage to target attacking or blocking creature.
            Flashback {3}{W} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(damage(3, toObjects(target("creature"))),
            targets = listOf(slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature)))),
        flashback("{3}{W}"),
    )

    // CR 509.1c, 702.2b
    @Test
    fun fatalGlamour() = card(
        name = "Fatal Glamour",
        cost = "{B}",
        type = "Sorcery",
        text = """
            Target creature gains deathtouch until end of turn and must be blocked this turn if able.
            Flashback {G} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(has(Keyword.Deathtouch), Mechanic.MustBeBlocked), Affected.Objects(target("creature")), Duration.EndOfTurn)),
            targets = listOf(creatureSlot)),
        flashback("{G}"),
    )

    // CR 115.4
    @Test
    fun embersOfTheUnquiet() = card(
        name = "Embers of the Unquiet",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            Embers of the Unquiet deals 2 damage to any target.
            Flashback {5}{B} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(damage(2, toAny), targets = listOf(anyTarget)),
        flashback("{5}{B}"),
    )

    // CR 115.1, 404.1
    @Test
    fun arcaneRecollection() = card(
        name = "Arcane Recollection",
        cost = "{3}{U}",
        type = "Sorcery",
        text = """
            Return target instant or sorcery card from your graveyard to your hand.
            Flashback {2}{R} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(or(instant, sorcery))))),
        flashback("{2}{R}"),
    )

    // CR 701.8a
    @Test
    fun beamOfCandor() = card(
        name = "Beam of Candor",
        cost = "{1}{W}",
        type = "Instant",
        text = """
            Destroy target enchantment.
            Flashback {G} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
        flashback("{G}"),
    )

    // CR 613.4c, 702.19a
    @Test
    fun raveningFrenzy() = card(
        name = "Ravening Frenzy",
        cost = "{2}{G}",
        type = "Instant",
        text = """
            Target creature gets +3/+1 and gains trample until end of turn.
            Flashback {3}{R} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 1, has(Keyword.Trample)), targets = listOf(creatureSlot)),
        flashback("{3}{R}"),
    )

    // ---- Cards and tokens

    // CR 701.17a, 101.4
    @Test
    fun gloomOfOmens() = card(
        name = "Gloom of Omens",
        cost = "{2}{U}",
        type = "Sorcery",
        text = """
            Each player mills five cards.
            Flashback {7}{U} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(mill(5, Players.Each(PlayerFilter.Any))),
        flashback("{7}{U}"),
    )

    // CR 608.2c: in the order written
    @Test
    fun irreverentRummage() = card(
        name = "Irreverent Rummage",
        cost = "{R}",
        type = "Sorcery",
        text = """
            Draw two cards, then discard two cards.
            Flashback {2}{R} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(draw(2), discard(2)),
        flashback("{2}{R}"),
    )

    // CR 608.2c: as many as were discarded
    @Test
    fun fracturedInsight() = card(
        name = "Fractured Insight",
        cost = "{2}{R}",
        type = "Sorcery",
        text = """
            Discard all the cards in your hand, then draw that many cards.
            Flashback {5}{R} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any,
                objects = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You)))), postBind = "discarded")),
            doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("discarded")))),
        ),
        flashback("{5}{R}"),
    )

    // CR 701.20a, 608.2d: one creature card, not "you may"
    @Test
    fun huntmastersInstincts() = card(
        name = "Huntmaster's Instincts",
        cost = "{1}{G}",
        type = "Sorcery",
        text = """
            Reveal the top four cards of your library. Put a creature card from among them into your hand and the rest into your graveyard.
            Flashback {2}{U} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(4), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(1), n(1), from = Objects.Bound("seen")), bind = "kept", chooser = Players.You),
            move(Objects.Bound("kept"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("kept")), Zone.Graveyard),
        ),
        flashback("{2}{U}"),
    )

    // CR 111.4, 702.9a
    @Test
    fun wanderingShades() = card(
        name = "Wandering Shades",
        cost = "{2}{W}",
        type = "Sorcery",
        text = """
            Create two 1/1 white Spirit creature tokens with flying.
            Flashback {1}{B} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Spirit", listOf(Color.White), 1, 1, listOf(Keyword.Flying)), n(2))),
        flashback("{1}{B}"),
    )

    // CR 111.4
    @Test
    fun harvestTheGravemoor() = card(
        name = "Harvest the Gravemoor",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Create a 2/2 black Zombie creature token.
            Flashback {4}{U} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Zombie", listOf(Color.Black), 2, 2))),
        flashback("{4}{U}"),
    )
}
