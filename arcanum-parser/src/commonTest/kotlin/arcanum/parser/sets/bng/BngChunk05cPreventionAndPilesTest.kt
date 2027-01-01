package arcanum.parser.sets.bng

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Born of the Gods chunk 05c: creatures of one name shrunk together, a prevention shield that deals damage back, damage when the creature dies this
 * turn, X creatures for X creature cards, and three piles of which one is sacrificed at random. */
class BngChunk05cPreventionAndPilesTest {
    // CR 201.2a, 611.2c: the target and every other creature of its name, whoever controls it, one effect on all of them
    @Test
    fun witheringKinship() = card(
        name = "Withering Kinship",
        cost = "{B}{B}",
        type = "Instant",
        text = "Target creature and all other creatures with the same name as that creature get -3/-3 until end of turn.",
    ) parsesTo abilities(
        spell(
            pump(Objects.Union(listOf(target("creature"),
                Objects.Each(and(not(ObjectFilter.Is(target("creature"))), creature, ObjectFilter.SameNameAs(target("creature")))))), -3, -3),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.7c: a delayed trigger, this turn only; CR 603.10a, 608.2h: "the creature's controller" is who last controlled it
    @Test
    fun boilingVeins() = card(
        name = "Boiling Veins",
        cost = "{R}{R}",
        type = "Instant",
        text = "Boiling Veins deals 2 damage to target creature. When that creature dies this turn, Boiling Veins deals 3 damage to the creature's controller.",
    ) parsesTo abilities(
        spell(
            damage(2, toObjects(target("creature"))),
            doing(Effect.CreateDelayedTrigger(
                trigger = dies(ObjectFilter.Is(target("creature"))),
                instructions = Instructions(steps = listOf(damage(3, Recipients(players = Players.ControllerOf(Objects.EventObject(EventRole.Object)))))),
                duration = Duration.EndOfTurn)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 107.3a, 601.2c, 602.2b: one X for the creatures sacrificed and the targets, exactly that many; CR 113.6m: the second ability works in the graveyard
    @Test
    fun marshalOfLostBones() = card(
        name = "Marshal of Lost Bones",
        cost = "{4}{B}{B}",
        type = "Creature — Skeleton Warrior",
        pt = "4/4",
        text = """
            {3}{B}{B}, {T}, Sacrifice X other creatures: Return X target creature cards from your graveyard to the battlefield.
            {5}{B}{B}: Put this card from your graveyard on top of your library.
        """,
    ) parsesTo abilities(
        Ability.Activated(
            cost(mana("{3}{B}{B}"), tap, CostPart.Sacrifice(CostObjects.Choose(and(another, creature), count = Value.Announced("X")))),
            Instructions(
                targets = listOf(TargetSlot("card", TargetKind.Objects(inYourGraveyard(creature)), min = Value.Announced("X"), max = Value.Announced("X"))),
                steps = listOf(move(target("card"), Zone.Battlefield)), announced = listOf("X")),
            anyTime),
        activated(manaCost("{5}{B}{B}"), move(Objects.Self, Zone.Library, position = 0), functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 615.7, 700.5: a shield of as much as the devotion to white as it resolves (CR 608.2h); CR 615.5: the damage back is part of the prevention, no
    // trigger; CR 115.3: two targets, which may be the same creature
    @Test
    fun zealotsRecompense() = card(
        name = "Zealot's Recompense",
        cost = "{1}{W}",
        type = "Instant",
        text = "Prevent the next X damage that would be dealt to target creature this turn, where X is your devotion to white. If damage is prevented this way, " +
            "Zealot's Recompense deals that much damage to any target. (Each {W} in the mana costs of permanents you control counts toward your devotion to white.)",
    ) parsesTo abilities(
        spell(
            doing(Effect.PreventDamage(toObjects(target("creature")), Value.Devotion(listOf(Color.White), Players.You), from = ObjectFilter.Any,
                duration = Duration.EndOfTurn, additional = Instructions(steps = listOf(damage(Value.Bound("prevented"), toAny))), bind = "prevented")),
            targets = listOf(slot("creature", creature), anyTarget)),
    )

    // CR 700.3, 700.3a, d: three piles, each permanent in one, any of them empty, made in turn order from you; the random choices, then one sacrifice (CR 608.2f)
    @Test
    fun capriceOfTheSpinners() {
        val player = Players.Bound("player")
        val theirs = and(permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Is(player)))
        val inFirst = ObjectFilter.Is(Objects.Bound("first pile"))
        val inSecond = ObjectFilter.Is(Objects.Bound("second pile"))
        val everyone = Each.Players(Players.Each(PlayerFilter.Any))
        fun makes(number: Int, pile: String, among: ObjectFilter, text: String): Step =
            Step.Choose(Choice.Objects(among, n(0), null, pile = Choice.Pile(number, of = 3)), bind = pile, chooser = player, text = text)
        val piles = listOf(and(theirs, inFirst), and(theirs, inSecond), and(theirs, not(inFirst), not(inSecond)))
        fun loses(pile: ObjectFilter): Step = Step.Bind(Objects.Each(pile), "lost")
        card(
            name = "Caprice of the Spinners",
            cost = "{5}{R}",
            type = "Sorcery",
            text = "Starting with you, each player separates all permanents they control into three piles. Then each player chooses one of their piles at random " +
                "and sacrifices those permanents. (Piles can be empty.)",
        ) parsesTo abilities(
            spell(
                Step.ForEach(everyone, "player", startingWith = Players.You, steps = listOf(
                    makes(1, "first pile", theirs, "First of three piles"),
                    makes(2, "second pile", and(theirs, not(inFirst)), "Second of three piles"))),
                Step.ForEach(everyone, "player", together = true, steps = listOf(
                    Step.Choose(Choice.Option(listOf("first", "second", "third"), piles = piles.map { Objects.Each(it) }), bind = "pile", chooser = player,
                        atRandom = true),
                    ifThen(Condition.Chose("pile", "first"), loses(piles[0]), otherwise = listOf(
                        ifThen(Condition.Chose("pile", "second"), loses(piles[1]), otherwise = listOf(loses(piles[2]))))))),
                doing(Effect.Sacrifice(Objects.Bound("lost")))),
        )
    }
}
