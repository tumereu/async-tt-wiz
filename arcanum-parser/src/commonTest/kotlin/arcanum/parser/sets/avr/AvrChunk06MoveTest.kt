package arcanum.parser.sets.avr

import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Avacyn Restored chunk 06: cards moved between zones. Invented names, with the oracle text of Angel of Glory's Rise, Archwing Dragon, Cloudshift, Crypt
 * Creeper, Dark Impostor, Defy Death, Devout Chaplain, Dread Slaver, Ghostly Flicker, Grave Exchange, Havengul Skaab, Nephalia Smuggler, Peel from Reality
 * and Vessel of Endless Rest. Conjurer's Closet and Restoration Angel are in `InrChunk09EffectsAndCastTriggersTest` (Mirrored Cabinet, Dawnwing Rescuer).
 */
class AvrChunk06MoveTest {
    private val exiled = Objects.Bound("exiled")
    private val aCardInAGraveyard = and(cardFilter, inZone(Zone.Graveyard))

    /** "Exile [what], then return it to the battlefield under your control." */
    private fun exileAndReturn(what: String): Array<Step> =
        arrayOf(move(target(what), Zone.Exile, postBind = "exiled"), move(exiled, Zone.Battlefield, controller = Players.You))

    // CR 608.2c: in the order written; "all Zombies" are the permanents of every player, the cards only those of your graveyard
    @Test
    fun angelOfGlorysRise() = card(
        name = "Angel of the Ninth Dawn",
        cost = "{5}{W}{W}",
        type = "Creature — Angel",
        pt = "4/6",
        text = """
            Flying
            When this creature enters, exile all Zombies, then return all Human creature cards from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf,
            move(Objects.Each(sub("Zombie")), Zone.Exile),
            move(Objects.Each(inYourGraveyard(sub("Human"), creature)), Zone.Battlefield)),
    )

    // CR 513.1 ("the end step": every turn's), 702.10
    @Test
    fun archwingDragon() = card(
        name = "Cinderspire Wyrm",
        cost = "{2}{R}{R}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying, haste
            At the beginning of the end step, return this creature to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        triggered(stepBegins(TurnStep.End, PlayerFilter.Any), move(Objects.Self, Zone.Hand)),
    )

    // CR 400.7j ("that card" is the card in exile), 110.2a (under your control, whoever owns it)
    @Test
    fun cloudshift() = card(
        name = "Mistward Step",
        cost = "{W}",
        type = "Instant",
        text = "Exile target creature you control, then return that card to the battlefield under your control.",
    ) parsesTo abilities(
        spell(*exileAndReturn("creature"), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 602.1a (the sacrifice is the cost), 115.1 (any player's graveyard)
    @Test
    fun cryptCreeper() = card(
        name = "Barrow Skulker",
        cost = "{1}{B}",
        type = "Creature — Zombie",
        pt = "2/1",
        text = "Sacrifice this creature: Exile target card from a graveyard.",
    ) parsesTo abilities(
        activated(cost(sacrificeSelf), move(target("card"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("card", aCardInAGraveyard))),
    )

    // CR 607.2a: each activation adds to the cards exiled with it (Remember without "replace"); activated abilities only (audit false alarm)
    @Test
    fun darkImpostor() = card(
        name = "Veiled Usurper",
        cost = "{2}{B}",
        type = "Creature — Vampire Assassin",
        pt = "2/2",
        text = """
            {4}{B}{B}: Exile target creature and put a +1/+1 counter on this creature.
            This creature has all activated abilities of all creature cards exiled with it.
        """,
    ) parsesTo abilities(
        activated(manaCost("{4}{B}{B}"),
            move(target("creature"), Zone.Exile, postBind = "exiled"),
            doing(Effect.Remember("exiled", exiled)),
            counters(Objects.Self),
            targets = listOf(slot("creature", creature))),
        static(Mechanic.GainAbilitiesOf(Objects.Where(Objects.Remembered("exiled"), creature))),
    )

    // CR 400.7j: "it" is the permanent the card became
    @Test
    fun defyDeath() = card(
        name = "Refuse the Grave",
        cost = "{3}{W}{W}",
        type = "Sorcery",
        text = "Return target creature card from your graveyard to the battlefield. If it's an Angel, put two +1/+1 counters on it.",
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Battlefield, postBind = "moved-card"),
            ifThen(Condition.ObjectMatches(Objects.Bound("moved-card"), sub("Angel")), counters(Objects.Bound("moved-card"), 2)),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 602.1a: {T} and the two Humans are both the cost
    @Test
    fun devoutChaplain() = card(
        name = "Hearthside Chaplain",
        cost = "{2}{W}",
        type = "Creature — Human Cleric",
        pt = "2/2",
        text = "{T}, Tap two untapped Humans you control: Exile target artifact or enchantment.",
    ) parsesTo abilities(
        activated(cost(tap, CostPart.TapObjects(CostObjects.Choose(sub("Human"), count = n(2)))),
            move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", or(artifact, enchantment)))),
    )

    // CR 700.4, 400.7e (the card in the graveyard is found), 110.2a, 611.2e, 105.3, 205.1b: a black Zombie as it enters, in addition to its other colors and
    // types (SetTypes adds a subtype unless replaceSubtypes; audit false alarm)
    @Test
    fun dreadSlaver() = card(
        name = "Gravechain Overseer",
        cost = "{3}{B}{B}",
        type = "Creature — Zombie Horror",
        pt = "3/5",
        text = "Whenever a creature dealt damage by this creature this turn dies, return it to the battlefield under your control. " +
            "That creature is a black Zombie in addition to its other colors and types.",
    ) parsesTo abilities(
        triggered(
            dies(and(creature, ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter()), role = EventRole.Object))),
            doing(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Battlefield, controller = Players.You, entersAs = listOf(
                Mechanic.SetColors(listOf(ColorRef.Literal(Color.Black)), add = true),
                Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Zombie"))))))))),
    )

    // CR 601.2c: exactly two targets, each an artifact, a creature or a land
    @Test
    fun ghostlyFlicker() = card(
        name = "Wavering Lanternlight",
        cost = "{2}{U}",
        type = "Instant",
        text = "Exile two target artifacts, creatures, and/or lands you control, then return those cards to the battlefield under your control.",
    ) parsesTo abilities(
        spell(*exileAndReturn("permanents"), targets = listOf(slot("permanents", and(or(artifact, creature, land), you), min = 2, max = 2))),
    )

    // CR 701.21a: the player chooses as it resolves (CR 608.2d)
    @Test
    fun graveExchange() = card(
        name = "Sexton's Bargain",
        cost = "{4}{B}{B}",
        type = "Sorcery",
        text = "Return target creature card from your graveyard to your hand. Target player sacrifices a creature of their choice.",
    ) parsesTo abilities(
        spell(
            move(target("card"), Zone.Hand),
            Step.Choose(Choice.Objects(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Target("player")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            targets = listOf(slot("card", inYourGraveyard(creature)), targetPlayer)),
    )

    // CR 608.2d: no target, chosen as it resolves; not optional
    @Test
    fun havengulSkaab() = card(
        name = "Stitchyard Hulk",
        cost = "{5}{U}",
        type = "Creature — Zombie Horror",
        pt = "4/5",
        text = "Whenever this creature attacks, return another creature you control to its owner's hand.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.Choose(Choice.Objects(and(another, creatureYouControl), n(1), n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 400.7j, 110.2a
    @Test
    fun nephaliaSmuggler() = card(
        name = "Harborfog Smuggler",
        cost = "{U}",
        type = "Creature — Human Rogue",
        pt = "1/1",
        text = "{3}{U}, {T}: Exile another target creature you control, then return that card to the battlefield under your control.",
    ) parsesTo abilities(
        activated(cost(mana("{3}{U}"), tap), *exileAndReturn("creature"), targets = listOf(slot("creature", and(another, creatureYouControl)))),
    )

    // CR 601.2c: two targets, each with its own filter; both move at once
    @Test
    fun peelFromReality() = card(
        name = "Strip from the World",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return target creature you control and target creature you don't control to their owners' hands.",
    ) parsesTo abilities(
        spell(move(Objects.Union(listOf(target("creature"), target("second creature"))), Zone.Hand),
            targets = listOf(slot("creature", creatureYouControl),
                slot("second creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
    )

    // CR 603.3d (one target, not "up to one"), 400.3 (its owner's library), 605.1a
    @Test
    fun vesselOfEndlessRest() = card(
        name = "Chalice of Quiet Rest",
        cost = "{3}",
        type = "Artifact",
        text = """
            When this artifact enters, put target card from a graveyard on the bottom of its owner's library.
            {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, move(target("card"), Zone.Library, position = -1), targets = listOf(slot("card", aCardInAGraveyard))),
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))),
    )
}
