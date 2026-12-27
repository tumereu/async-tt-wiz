package arcanum.parser.sets.kld

import arcanum.api.Ability
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Kaladesh chunk 08: cards moved between zones: exiled and returned at once (CR 400.7), returned from the graveyard to the hand, the
 * battlefield or the top of the library, and exiled from the library to be picked up or cast later (CR 607.2a, 608.2g).
 */
class KldChunk08MoveTest {
    private val artifactOrCreature = inYourGraveyard(or(artifact, creature))
    private val returnToBattlefield = arrayOf(
        move(target("creature"), Zone.Exile, postBind = "exiled"),
        move(Objects.Bound("exiled"), Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled"))),
    )

    // CR 400.7j: "that card" is the card in exile
    @Test
    fun tumblingExtraction() = card(
        name = "Tumbling Extraction",
        cost = "{2}{W}",
        type = "Instant",
        text = """
            Exile target creature you control, then return that card to the battlefield under its owner's control.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(*returnToBattlefield, draw(1), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 607.2a: the cards exiled by the attack trigger are the ones the last ability returns; Remember without "replace" adds to them
    @Test
    fun dovetailCourier() = card(
        name = "Dovetail Courier",
        cost = "{1}",
        type = "Artifact Creature — Construct",
        pt = "1/1",
        text = """
            Haste
            Whenever this creature attacks, exile the top card of your library face down. (You can't look at it.)
            {R}, Discard your hand, Sacrifice this creature: Put all cards exiled with this creature into their owners' hands.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(attacksSelf,
            doing(Effect.Move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Destination(Zone.Exile, faceDown = true), postBind = "exiled")),
            doing(Effect.Remember("exiled", Objects.Bound("exiled"), replace = false))),
        activated(
            cost(mana("{R}"), CostPart.Discard(CostObjects.These(Objects.Each(ObjectFilter.And(listOf(inZone(Zone.Hand),
                ObjectFilter.OwnedBy(arcanum.api.PlayerFilter.You)))))), sacrificeSelf),
            move(Objects.Remembered("exiled"), Zone.Hand),
        ),
    )

    // CR 608.2g: cast while the ability resolves; CR 114.1: the emblem
    @Test
    fun velkaPyreOfRefusal() = card(
        name = "Velka, Pyre of Refusal",
        cost = "{2}{R}{R}",
        type = "Legendary Planeswalker — Chandra",
        loyalty = "4",
        text = """
            [+1]: Exile the top card of your library. You may cast that card. If you don't, Velka deals 2 damage to each opponent.
            [+1]: Add {R}{R}.
            [−3]: Velka deals 4 damage to target creature.
            [−7]: You get an emblem with "Whenever you cast a spell, this emblem deals 5 damage to any target."
        """,
    ) parsesTo abilities(
        loyalty(1,
            move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
            Step.Pay(steps = listOf(doing(Effect.Cast(Objects.Bound("exiled"), PlayKind.Cast, caster = Players.You))), payer = Players.You, bind = "cast"),
            ifThen(Condition.Not(Condition.Did("cast")), damage(2, eachOpponent))),
        loyalty(1, doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}{R}")!!)), Players.You))),
        loyalty(-3, damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
        loyalty(-7, doing(Effect.CreateEmblem(listOf(triggered(youCast(ObjectFilter.Any), damage(5, toAny), targets = listOf(anyTarget))), Players.You))),
    )

    // CR 608.2d: "you may" as it resolves; the first card from the top
    @Test
    fun mudbankScavenger() = card(
        name = "Mudbank Scavenger",
        cost = "{5}{B}",
        type = "Creature — Crocodile",
        pt = "4/6",
        text = "When this creature enters, you may put target artifact or creature card from your graveyard on top of your library.",
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Library, position = 0)), Players.You),
            targets = listOf(slot("card", artifactOrCreature))),
    )

    // CR 700.2d: one mode or both, each with its own target
    @Test
    fun luckySalvage() = card(
        name = "Lucky Salvage",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Choose one or both —
            • Return target artifact card from your graveyard to your hand.
            • Return target creature card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(artifact)))),
            mode(move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(creature)))),
            min = 1, max = 2))),
    )

    // CR 113.6m: an ability that returns this card from the graveyard works only there
    @Test
    fun scrapchaseRogue() = card(
        name = "Scrapchase Rogue",
        cost = "{3}{B}",
        type = "Creature — Human Pilot",
        pt = "4/2",
        text = "Whenever an artifact you control enters, you may return this card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(enters(and(artifact, you)), Step.May(listOf(move(Objects.Self, Zone.Hand)), Players.You), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 110.2a: onto the battlefield under the control of the player told to put it there
    @Test
    fun recondition() = card(
        name = "Recondition",
        cost = "{3}{W}",
        type = "Sorcery",
        text = "Return target artifact card from your graveyard to the battlefield.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(artifact)))),
    )

    // CR 603.6a
    @Test
    fun reclamationGearwright() = card(
        name = "Reclamation Gearwright",
        cost = "{2}{W}{B}",
        type = "Creature — Human Artificer",
        pt = "3/3",
        text = "When this creature enters, return target artifact or creature card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", artifactOrCreature))),
    )

    // CR 107.3a, 601.2c: exactly X targets; CR 608.2n: the spell exiles itself instead of going to the graveyard
    @Test
    fun farthestReveries() = card(
        name = "Farthest Reveries",
        cost = "{X}{X}{G}",
        type = "Sorcery",
        text = "Return X target cards from your graveyard to your hand. Exile Farthest Reveries.",
    ) parsesTo abilities(
        spell(move(target("cards"), Zone.Hand), move(Objects.Self, Zone.Exile), announced = listOf("X"),
            targets = listOf(TargetSlot("cards", TargetKind.Objects(inYourGraveyard(cardFilter)),
                min = Value.Announced("X"), max = Value.Announced("X")))),
    )

    // CR 400.7j, 608.2d: the target is chosen as it triggers, whether to exile it as it resolves
    @Test
    fun filigreeWeaverAngel() = card(
        name = "Filigree Weaver Angel",
        cost = "{4}{W}{W}",
        type = "Creature — Angel",
        pt = "4/4",
        text = """
            Flying
            When this creature enters, you may exile another target creature you control, then return that card to the battlefield under its owner's control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, Step.May(returnToBattlefield.toList(), Players.You),
            targets = listOf(slot("creature", and(another, creature, you)))),
    )
}
