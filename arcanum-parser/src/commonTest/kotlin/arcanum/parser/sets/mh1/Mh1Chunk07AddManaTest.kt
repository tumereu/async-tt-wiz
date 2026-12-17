package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 07: mana abilities beside other abilities of the same permanent: a Cave-style land, pain lands that sacrifice for a card, Talismans
 * (colorless, or two colors for 1 damage to you), and lands and artifacts that become creatures. Invented names, the real oracle text. */
class Mh1Chunk07AddManaTest {

    private fun chooseOf(vararg colors: Color) =
        ManaKind.Choose(n(1), colors = colors.map { ColorRef.Literal(it) })

    // CR 605.1a (mana abilities), 602.5b-style shared tapped state: two abilities with {T} in the cost can't both be paid, 701.17a (sacrifice), 115.1 (target creature)
    @Test
    fun caveOfTemptation() = card(
        name = "Cavern of Whispers",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}: Add one mana of any color.
            {4}, {T}, Sacrifice this land: Put two +1/+1 counters on target creature. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{1}"), tap), add(ManaKind.Choose(n(1)))),
        activated(cost(mana("{4}"), tap, sacrificeSelf), counters(target("creature"), 2), targets = listOf(slot("creature", creature)), rules = asSorcery),
    )

    // CR 605.1a (a mana ability with a life payment as a cost, 118.4), 701.17a (sacrifice as a cost), 121.1 (draw); the sacrifice ability is not a mana ability
    private fun painLand(name: String, a: Color, b: Color, first: String, second: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            {T}, Pay 1 life: Add {$first} or {$second}.
            {1}, {T}, Sacrifice this land: Draw a card.
        """,
    ) parsesTo abilities(
        activated(cost(tap, CostPart.PayLife(n(1))), add(chooseOf(a, b))),
        activated(cost(mana("{1}"), tap, sacrificeSelf), draw(1)),
    )

    @Test
    fun painLandBlueRed() = painLand("Ember Tidepool", Color.Blue, Color.Red, "U", "R")

    @Test
    fun painLandBlackGreen() = painLand("Rotting Thicket", Color.Black, Color.Green, "B", "G")

    @Test
    fun painLandWhiteBlack() = painLand("Hushed Crypt", Color.White, Color.Black, "W", "B")

    @Test
    fun painLandRedWhite() = painLand("Dawnlit Mesa", Color.Red, Color.White, "R", "W")

    @Test
    fun painLandGreenBlue() = painLand("Sunken Brook", Color.Green, Color.Blue, "G", "U")

    // CR 613.1d + 613.1b (becomes a creature artifact: types and subtype, 205.1b), 613.4b (3/3 sets power and toughness), 611.2a (until end of turn)
    @Test
    fun fountainOfIchor() = card(
        name = "Fountain of Brine",
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add one mana of any color.
            {3}: This artifact becomes a 3/3 Dinosaur artifact creature until end of turn.
        """,
    ) parsesTo abilities(
        activated(cost(tap), add(ManaKind.Choose(n(1)))),
        activated(cost(mana("{3}")), untilEndOfTurn(Objects.Self, Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature),
            addSubtypes = listOf(SubtypeRef.Literal(Subtype("Dinosaur"))), replaceSubtypes = true), Mechanic.SetPowerToughness(n(3), n(3)))),
    )

    // CR 205.1b (it's still a land), 107.4h ({S} paid by a snow source), 510.2 (combat damage to a creature), 701.26a (tap), 502.3 (doesn't untap during the next untap step)
    @Test
    fun frostwalkBastion() = card(
        name = "Rimeguard Bastion",
        cost = null,
        type = "Snow Land",
        text = """
            {T}: Add {C}.
            {1}{S}: Until end of turn, this land becomes a 2/3 Construct artifact creature. It's still a land. ({S} can be paid with one mana from a snow source.)
            Whenever this land deals combat damage to a creature, tap that creature and it doesn't untap during its controller's next untap step.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{1}{S}")), untilEndOfTurn(Objects.Self, Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature),
            addSubtypes = listOf(SubtypeRef.Literal(Subtype("Construct"))), replaceSubtypes = true), Mechanic.SetPowerToughness(n(2), n(3)))),
        triggered(on(EventPattern.Damage(isSelf, RecipientFilter(objects = creature), combat = true)),
            tapIt(Objects.EventObject(EventRole.Object)),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.EventObject(EventRole.Object)),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.EventObject(EventRole.Object)))))),
    )

    // CR 400.1 + 401.2 (on top of the library), 115.1 (target card in your graveyard)
    @Test
    fun hallOfHeliodsGenerosity() = card(
        name = "Hall of Dawn's Mercy",
        cost = null,
        type = "Legendary Land",
        text = """
            {T}: Add {C}.
            {1}{W}, {T}: Put target enchantment card from your graveyard on top of your library.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{1}{W}"), tap), Step.Do(Effect.Move(target("card"), to = Destination(Zone.Library, libraryPosition = 0))),
            targets = listOf(slot("card", inYourGraveyard(enchantment)))),
    )

    // CR 605.1a (a mana ability), 106.4 (adds mana), 120.3 (damage from this artifact to you), the colorless ability is a separate mana ability
    private fun talisman(name: String, a: Color, b: Color, first: String, second: String) = card(
        name = name,
        cost = "{2}",
        type = "Artifact",
        text = """
            {T}: Add {C}.
            {T}: Add {$first} or {$second}. This artifact deals 1 damage to you.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(tap), add(chooseOf(a, b)), damage(1, Recipients(players = Players.You))),
    )

    @Test
    fun talismanRedWhite() = talisman("Charm of Valor", Color.Red, Color.White, "R", "W")

    @Test
    fun talismanBlueRed() = talisman("Charm of Wit", Color.Blue, Color.Red, "U", "R")

    @Test
    fun talismanGreenBlue() = talisman("Charm of Lore", Color.Green, Color.Blue, "G", "U")

    @Test
    fun talismanWhiteBlack() = talisman("Charm of Order", Color.White, Color.Black, "W", "B")

    @Test
    fun talismanBlackGreen() = talisman("Charm of Growth", Color.Black, Color.Green, "B", "G")
}
