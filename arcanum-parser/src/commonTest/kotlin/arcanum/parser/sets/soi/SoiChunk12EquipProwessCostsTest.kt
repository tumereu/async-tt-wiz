package arcanum.parser.sets.soi

import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.drawCards
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 12: Equipment (CR 301.5, 702.6), prowess (CR 702.108), mana from a sacrificed permanent (CR 605) and
 * additional costs (CR 601.2b, 118.8). The test cards are invented (D15).
 */
class SoiChunk12EquipProwessCostsTest {
    private val equipped = Objects.AttachedTo(Objects.Self)
    private val human = sub("Human")
    private fun equip(cost: String) = Keyword.Equip(manaCost(cost))
    private fun additionalCost(part: CostPart) = static(Mechanic.AdditionalCost(cost = Cost(listOf(part))))

    // CR 712.11a: the card comes back with its back face up, under the control of the player whose creature died; CR 611.3a
    @Test
    fun gleanersEffigy() = cardFaces(Layout.Transform,
        card(
            name = "Gleaner's Effigy",
            cost = "{3}",
            type = "Artifact Creature — Scarecrow",
            pt = "2/2",
            text = "When this creature dies, return it to the battlefield transformed under your control.",
        ) to abilities(
            triggered(diesSelf, doing(Effect.Move(Objects.EventObject(EventRole.After),
                Destination(Zone.Battlefield, transformed = true, controller = Players.You)))),
        ),
        card(
            name = "Salvaged Bill-Hook",
            cost = null,
            type = "Artifact — Equipment",
            text = """
                Equipped creature gets +1/+1.
                As long as equipped creature is a Human, it has menace. (It can't be blocked except by two or more creatures.)
                Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
            """,
        ) to abilities(
            static(pt(1, 1), affects = equipped),
            static(has(Keyword.Menace), affects = equipped, condition = Condition.ObjectMatches(equipped, human)),
            equip("{2}"),
        ),
    )

    // CR 301.5, 613.1f
    @Test
    fun restlessMantle() = card(
        name = "Restless Mantle",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has vigilance, trample, and haste.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(has(Keyword.Vigilance, Keyword.Trample, Keyword.Haste), affects = equipped),
        equip("{1}"),
    )

    // CR 702.6a, 602.1a: the equip cost is a discard, with no mana
    @Test
    fun stranglersMaul() = card(
        name = "Strangler's Maul",
        cost = "{4}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+2.
            Equip—Discard a card.
        """,
    ) parsesTo abilities(
        static(pt(2, 2), affects = equipped),
        Keyword.Equip(cost(discardACard)),
    )

    // CR 701.27a: the creature's transforming is the event; only the front face has the trigger
    @Test
    fun dustyBequest() = cardFaces(Layout.Transform,
        card(
            name = "Dusty Bequest",
            cost = "{1}",
            type = "Artifact — Equipment",
            text = """
                Equipped creature gets +1/+1.
                When equipped creature transforms, transform this Equipment.
                Equip {1}
            """,
        ) to abilities(
            static(pt(1, 1), affects = equipped),
            triggered(on(EventPattern.Transform(ObjectFilter.Is(equipped))), transformSelf),
            equip("{1}"),
        ),
        card(
            name = "Cinderjaw Falchion",
            cost = null,
            type = "Artifact — Equipment",
            text = """
                Equipped creature gets +3/+3 and has first strike.
                Equip {3}
            """,
        ) to abilities(
            static(pt(3, 3), has(Keyword.FirstStrike), affects = equipped),
            equip("{3}"),
        ),
    )

    // CR 508.1m, 701.17a: the Equipment's controller may mill
    @Test
    fun sliverOfCrackedMirror() = card(
        name = "Sliver of Cracked Mirror",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+0.
            Whenever equipped creature attacks, you may mill two cards.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(1, 0), affects = equipped),
        triggered(on(EventPattern.Attack(ObjectFilter.Is(equipped))), Step.May(listOf(mill(2)), Players.You)),
        equip("{1}"),
    )

    // CR 702.118 (skulk), 510.2, 608.2c: the discard follows only a card drawn this way
    @Test
    fun boneyardLatchkey() = card(
        name = "Boneyard Latchkey",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature has skulk. (It can't be blocked by creatures with greater power.)
            Whenever equipped creature deals combat damage to a player, you may draw a card. If you do, discard a card.
            Equip {2}
        """,
    ) parsesTo abilities(
        static(has(Keyword.Skulk), affects = equipped),
        triggered(on(EventPattern.Damage(ObjectFilter.Is(equipped), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1))),
        equip("{2}"),
    )

    // CR 603.4, 603.10a: whether it was a Human is judged by the creature as it last was on the battlefield
    @Test
    fun wardbreakerCuirass() = card(
        name = "Wardbreaker Cuirass",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +4/+2.
            Whenever equipped creature dies, if it was a Human, create a 1/1 white Spirit creature token with flying.
            Equip {3}
        """,
    ) parsesTo abilities(
        static(pt(4, 2), affects = equipped),
        triggered(dies(ObjectFilter.Is(equipped)), create(creatureToken("Spirit", listOf(Color.White), 1, 1, listOf(Keyword.Flying))),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Before), human)),
        equip("{3}"),
    )

    // CR 611.3a, 613.4c: "an additional +1/+0" comes on top of the +1/+1
    @Test
    fun steadfastThurible() = card(
        name = "Steadfast Thurible",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1 and has vigilance.
            As long as equipped creature is a Human, it gets an additional +1/+0.
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Vigilance), affects = equipped),
        static(pt(1, 0), affects = equipped, condition = Condition.ObjectMatches(equipped, human)),
        equip("{2}"),
    )

    // CR 702.108a, 702.9
    @Test
    fun gloamingWisp() = card(
        name = "Gloaming Wisp",
        cost = "{2}{U}",
        type = "Creature — Spirit",
        pt = "2/1",
        text = """
            Flying
            Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)
        """,
    ) parsesTo abilities(Keyword.Flying, Keyword.Prowess)

    // CR 702.108a
    @Test
    fun bloodscriptAdept() = card(
        name = "Bloodscript Adept",
        cost = "{1}{R}",
        type = "Creature — Vampire Wizard",
        pt = "1/3",
        text = "Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)",
    ) parsesTo abilities(Keyword.Prowess)

    // CR 605.1a, 602.1a
    @Test
    fun urnOfEruption() = card(
        name = "Urn of Eruption",
        cost = "{1}{R}",
        type = "Enchantment",
        text = "{1}{R}, Sacrifice this enchantment: Add {R}{R}{R}{R}.",
    ) parsesTo abilities(
        activated(cost(mana("{1}{R}"), sacrificeSelf),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}{R}{R}{R}")!!)), Players.You))),
    )

    // CR 605.1a, 701.23a, 701.24a
    @Test
    fun crookedMoorland() = card(
        name = "Crooked Moorland",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {2}, {T}, Sacrifice this land: Search your library for a basic land card, put it onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(mana("{2}"), tap, sacrificeSelf),
            search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle),
    )

    // CR 601.2b, 118.8: any permanent, a land or token included, may be the cost
    @Test
    fun seraphicExpulsion() = card(
        name = "Seraphic Expulsion",
        cost = "{2}{W}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a permanent.
            Exile target artifact, creature, or enchantment.
        """,
    ) parsesTo abilities(
        additionalCost(sacrificeA(permanentFilter)),
        spell(move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", or(artifact, creature, enchantment)))),
    )

    // CR 601.2b, 601.2f: which of the two is paid is chosen as the spell is cast
    @Test
    fun thunderHatchet() = card(
        name = "Thunder Hatchet",
        cost = "{R}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, discard a card or pay {5}.
            Thunder Hatchet deals 5 damage to target creature.
        """,
    ) parsesTo abilities(
        additionalCost(CostPart.OneOf(listOf(cost(discardACard), manaCost("{5}")))),
        spell(damage(5, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 601.2b, 118.8
    @Test
    fun pitilessBargain() = card(
        name = "Pitiless Bargain",
        cost = "{2}{B}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature or land.
            Draw two cards.
        """,
    ) parsesTo abilities(
        additionalCost(sacrificeA(or(creature, land))),
        spell(drawCards(2)),
    )

    // CR 601.2b, 118.8
    @Test
    fun naggingWhisper() = card(
        name = "Nagging Whisper",
        cost = "{1}{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards.
        """,
    ) parsesTo abilities(
        additionalCost(discardACard),
        spell(drawCards(2)),
    )
}
