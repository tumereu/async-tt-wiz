package arcanum.parser.sets.m15

import arcanum.api.Affected
import arcanum.api.AttackTarget
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2015 chunk 07: cards and permanents exiled, returned to hands or put onto the battlefield attacking. The cards are invented, with the real
 * cards' oracle text. */
class M15Chunk07MoveTest {
    // CR 611.2a: "until end of turn"; CR 305.1, 601.2: "play" is a land too
    @Test
    fun suddenBrainblaze() = card(
        name = "Sudden Brainblaze",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Exile the top three cards of your library. Until end of turn, you may play those cards. " +
            "(If you cast a spell this way, you still pay its costs. You can play a land this way only if you have an available land play remaining.)",
    ) parsesTo abilities(
        spell(
            move(Objects.LibraryCards(Players.You, n(3), fromTop = true), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Play, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")),
                Duration.EndOfTurn))),
    )

    // CR 115.1, 601.2c ("up to two")
    @Test
    fun swallowedByFog() = card(
        name = "Swallowed by Fog",
        cost = "{3}{U}",
        type = "Sorcery",
        text = "Return up to two target creatures to their owners' hands.",
    ) parsesTo abilities(
        spell(move(target("creatures"), Zone.Hand), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 608.2d: not targeted, chosen as the ability resolves
    @Test
    fun homingThornbeetle() = card(
        name = "Homing Thornbeetle",
        cost = "{2}{G}",
        type = "Creature — Insect",
        pt = "3/3",
        text = "When this creature enters, return another permanent you control to its owner's hand.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Choose(Choice.Objects(and(another, permanentFilter, you), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 115.1, 601.2c: two targets, each with its own filter
    @Test
    fun unravelTheReal() = card(
        name = "Unravel the Real",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return target creature you control and target creature you don't control to their owners' hands.",
    ) parsesTo abilities(
        spell(move(Objects.Union(listOf(target("creature"), target("second creature"))), Zone.Hand),
            targets = listOf(slot("creature", creatureYouControl),
                slot("second creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
    )

    // CR 602.1a (exiling itself is part of the cost), 110.1
    @Test
    fun doomsdayStrongbox() = card(
        name = "Doomsday Strongbox",
        cost = "{4}",
        type = "Artifact",
        text = "{5}, {T}, Exile this artifact: Exile all nonland permanents.",
    ) parsesTo abilities(
        activated(cost(mana("{5}"), tap, CostPart.Exile(CostObjects.Self, from = Zone.Battlefield)),
            move(Objects.Each(and(nonland, permanentFilter)), Zone.Exile)),
    )

    // CR 208.1
    @Test
    fun columnOfRadiance() = card(
        name = "Column of Radiance",
        cost = "{2}{W}",
        type = "Instant",
        text = "Exile target creature with toughness 4 or greater.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Exile),
            targets = listOf(slot("creature", and(creature, ObjectFilter.Toughness(Comparison.AtLeast, n(4)))))),
    )

    // CR 508.4 (put onto the battlefield attacking), 702.7a
    @Test
    fun vanguardKithcaptain() = card(
        name = "Vanguard Kithcaptain",
        cost = "{2}{W}",
        type = "Creature — Kithkin Soldier",
        pt = "2/2",
        text = """
            First strike (This creature deals combat damage before creatures without first strike.)
            Whenever this creature attacks, you may put a Soldier creature card from your hand onto the battlefield tapped and attacking.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(attacksSelf,
            Step.Choose(Choice.Objects(and(sub("Soldier"), creature, inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), n(0), n(1)),
                bind = "chosen", chooser = Players.You),
            doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield, tapped = true, attacking = AttackTarget.Chosen)))),
    )

    // CR 601.2c (exactly two targets), 608.2n (exiled by its own effect, not put into the graveyard)
    @Test
    fun rewindTheHarvest() = card(
        name = "Rewind the Harvest",
        cost = "{3}{G}{G}",
        type = "Sorcery",
        text = "Return two target cards from your graveyard to your hand. Exile Rewind the Harvest.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Hand), move(Objects.Self, Zone.Exile),
            targets = listOf(slot("card", inYourGraveyard(cardFilter), min = 2, max = 2))),
    )

    // CR 400.7j, 608.2h: "that card" is the card the ability moved to exile; any player's graveyard
    @Test
    fun gravegorgerGrub() = card(
        name = "Gravegorger Grub",
        cost = "{4}{B}",
        type = "Creature — Insect",
        pt = "3/5",
        text = "When this creature enters, exile target creature card from a graveyard. You gain life equal to that card's toughness.",
    ) parsesTo abilities(
        triggered(entersSelf,
            move(target("card"), Zone.Exile, postBind = "exiled"),
            doing(Effect.GainLife(Players.You, toughness(Objects.Bound("exiled")))),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )

    // CR 602.1a, 113.6m: the second ability works only in the graveyard, where its cost can be paid
    @Test
    fun soulOfNephalgrim() {
        val returnThree = move(target("cards"), Zone.Hand)
        val upToThree = listOf(slot("cards", inYourGraveyard(creature), min = 0, max = 3))
        card(
            name = "Soul of Nephalgrim",
            cost = "{4}{B}{B}",
            type = "Creature — Avatar",
            pt = "6/6",
            text = """
                Deathtouch
                {3}{B}{B}: Return up to three target creature cards from your graveyard to your hand.
                {3}{B}{B}, Exile this card from your graveyard: Return up to three target creature cards from your graveyard to your hand.
            """,
        ) parsesTo abilities(
            Keyword.Deathtouch,
            activated(manaCost("{3}{B}{B}"), returnThree, targets = upToThree),
            activated(cost(mana("{3}{B}{B}"), CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)), returnThree, targets = upToThree),
        )
    }
}
