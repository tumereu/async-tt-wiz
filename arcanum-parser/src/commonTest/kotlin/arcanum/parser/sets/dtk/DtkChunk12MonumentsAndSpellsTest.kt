package arcanum.parser.sets.dtk

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.PlayerFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.OracleCard
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** DTK chunk 12: regeneration, the Monuments, mana for Dragons, costs, counterspells and tokens. */
class DtkChunk12MonumentsAndSpellsTest {
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)

    private fun monument(name: String, a: String, b: String, colors: String): OracleCard = card(
        name = name,
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add {$a} or {$b}.
            {4}{$a}{$b}: This artifact becomes a 4/4 $colors Dragon artifact creature with flying until end of turn.
        """,
    )

    /** CR 205.1b: "becomes a [creature type] artifact creature" keeps the card types and the subtypes other than creature types, and
     * replaces the creature types ([Mechanic.SetTypes.replaceSubtypes] replaces those of the same kind only). */
    private fun monumentAbilities(a: String, b: String, first: Color, second: Color): List<Ability> = abilities(
        addEither(a, b),
        activated(manaCost("{4}{$a}{$b}"), untilEndOfTurn(Objects.Self,
            Mechanic.SetTypes(add = listOf(CardType.Artifact, CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Dragon"))), replaceSubtypes = true),
            Mechanic.SetColors(listOf(ColorRef.Literal(first), ColorRef.Literal(second))),
            Mechanic.SetPowerToughness(n(4), n(4)),
            has(Keyword.Flying))),
    )

    /** "you may pay [mana]. If you do, [then]" (CR 118.12) */
    private fun mayPayIfYouDo(mana: String, vararg then: Step): Array<Step> =
        arrayOf(Step.Pay(manaCost(mana), payer = Players.You, bind = "paid"), ifThen(Condition.Did("paid"), *then))

    // CR 701.19a, 702.15b
    @Test
    fun gorewrightsGlee() = card(
        name = "Gorewright's Glee",
        cost = "{2}{B}",
        type = "Instant",
        text = "Target creature gets +3/+0 and gains lifelink until end of turn. Regenerate it. (Damage dealt by a creature with lifelink also causes its controller to gain that much life.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 0, has(Keyword.Lifelink)), doing(Effect.Action(KeywordAction.Regenerate(target("creature")))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 205.1b, 613.1d-f, 613.4b
    @Test
    fun atarnaMonument() = monument("Atarna Monument", "R", "G", "red and green") parsesTo monumentAbilities("R", "G", Color.Red, Color.Green)

    // CR 205.1b, 613.1d-f, 613.4b
    @Test
    fun dromanaMonument() = monument("Dromana Monument", "G", "W", "green and white") parsesTo monumentAbilities("G", "W", Color.Green, Color.White)

    // CR 205.1b, 613.1d-f, 613.4b
    @Test
    fun kolvaanMonument() = monument("Kolvaan Monument", "B", "R", "black and red") parsesTo monumentAbilities("B", "R", Color.Black, Color.Red)

    // CR 205.1b, 613.1d-f, 613.4b
    @Test
    fun ojuranMonument() = monument("Ojuran Monument", "W", "U", "white and blue") parsesTo monumentAbilities("W", "U", Color.White, Color.Blue)

    // CR 205.1b, 613.1d-f, 613.4b
    @Test
    fun silumvarMonument() = monument("Silumvar Monument", "U", "B", "blue and black") parsesTo monumentAbilities("U", "B", Color.Blue, Color.Black)

    // CR 106.6, 109.2: a Dragon creature card or an Ugin planeswalker card, either from your graveyard
    @Test
    fun refugeOfTheSpiritWyrm() = card(
        name = "Refuge of the Spirit Wyrm",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {T}: Add one mana of any color. Spend this mana only to cast a Dragon creature spell.
            {2}, {T}, Sacrifice this land: Return target Dragon creature card or Ugin planeswalker card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        addOne("{C}"),
        activated(cost(tap), doing(Effect.AddMana(
            ManaProduction(ManaKind.Choose(n(1)), restriction = and(spellFilter, sub("Dragon"), creature)), Players.You))),
        activated(cost(mana("{2}"), tap, sacrificeSelf), move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(or(and(sub("Dragon"), creature), and(sub("Ugin"), planeswalker)))))),
    )

    // CR 601.2b, 601.2h
    @Test
    fun tauntingWhisper() = card(
        name = "Taunting Whisper",
        cost = "{1}{R}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(discardACard))),
        spell(draw(2)),
    )

    // CR 101.2, 601.3, 701.6a
    @Test
    fun dragonlordDromana() = card(
        name = "Dragonlord Dromana",
        cost = "{4}{G}{W}",
        type = "Legendary Creature — Elder Dragon",
        pt = "5/7",
        text = """
            This spell can't be countered.
            Flying, lifelink
            Your opponents can't cast spells during your turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        Keyword.Flying,
        Keyword.Lifelink,
        playerStatic(Mechanic.CantCast(spells = ObjectFilter.Any), players = Players.Each(PlayerFilter.Opponent), condition = Condition.YourTurn),
    )

    // CR 101.2, 105.2: a creature that is white, blue or both
    @Test
    fun sunderingVolley() = card(
        name = "Sundering Volley",
        cost = "{R}",
        type = "Instant",
        text = """
            This spell can't be countered.
            Sundering Volley deals 4 damage to target white or blue creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered),
        spell(damage(4, toObjects(target("permanent"))),
            targets = listOf(slot("permanent", and(or(ObjectFilter.OfColor(Color.White), ObjectFilter.OfColor(Color.Blue)), creature)))),
    )

    // CR 601.2f
    @Test
    fun wyrmkingsAttendant() = card(
        name = "Wyrmking's Attendant",
        cost = "{1}{R}",
        type = "Creature — Goblin Shaman",
        pt = "1/3",
        text = "Dragon spells you cast cost {1} less to cast.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(sub("Dragon"), spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
    )

    // CR 701.6a, 608.2c
    @Test
    fun naysay() = card(
        name = "Naysay",
        cost = "{3}{U}{U}",
        type = "Instant",
        text = """
            Counter target spell.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), draw(1), targets = listOf(slot("spell", spellFilter))),
    )

    // CR 700.2d, 601.2c
    @Test
    fun silumvarsCommand() = card(
        name = "Silumvar's Command",
        cost = "{3}{U}{B}",
        type = "Instant",
        text = """
            Choose two —
            • Counter target noncreature spell.
            • Return target permanent to its owner's hand.
            • Target creature gets -3/-3 until end of turn.
            • Destroy target planeswalker.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(modes = modes(
            mode(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", and(noncreatureSpell, spellFilter)))),
            mode(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", permanentFilter))),
            mode(pump(target("creature"), -3, -3), targets = listOf(slot("creature", creature))),
            mode(destroy(target("planeswalker")), targets = listOf(slot("planeswalker", planeswalker))),
            min = 2, max = 2,
        ))),
    )

    // CR 118.12, 701.17a: paying gives both the token and the milling
    @Test
    fun gravecallerDragon() = card(
        name = "Gravecaller Dragon",
        cost = "{3}{U}{B}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, you may pay {2}. If you do, create a 2/2 black Zombie creature token and each opponent mills two cards.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer, *mayPayIfYouDo("{2}",
            create(creatureToken("Zombie", listOf(Color.Black), 2, 2)),
            mill(2, Players.Each(PlayerFilter.Opponent)))),
    )

    // CR 107.3a, 111.4
    @Test
    fun holdTheWastes() = card(
        name = "Hold the Wastes",
        cost = "{X}{W}",
        type = "Instant",
        text = "Create X 1/1 white Warrior creature tokens.",
    ) parsesTo abilities(
        spell(create(creatureToken("Warrior", listOf(Color.White), 1, 1), count = Value.Announced("X")), announced = listOf("X")),
    )

    // CR 118.12, 111.4: one token that is both a Djinn and a Monk
    @Test
    fun skyborneTeachings() = card(
        name = "Skyborne Teachings",
        cost = "{3}{U}",
        type = "Enchantment",
        text = "Whenever you cast a noncreature spell, you may pay {1}{U}. If you do, create a 2/2 blue Djinn Monk creature token with flying.",
    ) parsesTo abilities(
        triggered(youCast(noncreatureSpell), *mayPayIfYouDo("{1}{U}",
            create(creatureToken("Djinn Monk", listOf(Color.Blue), 2, 2, abilities = listOf(Keyword.Flying))))),
    )
}
