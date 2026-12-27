package arcanum.parser.sets.rna

import arcanum.api.Comparison
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** RNA chunk 12: a doubled life total, mill abilities (one granted by an Equipment, one tapping four Advisors), mana from Lockets, a
 * two-colour mana creature and a defender tapping another creature, additional costs (two creatures; 5 life or a creature or enchantment),
 * and creatures that can't be blocked (at all, by small creatures, by creature tokens). */
class RnaChunk12MillManaCostsBlockingTest {
    private val gate = sub("Gate")

    // ---- Double, Mill

    // CR 709.1: two halves; CR 701.10d: doubling a life total; CR 107.1a: half, rounded up
    @Test
    fun revivalRevenge() = cardFaces(
        Layout.Split,
        card(name = "Rna12 Rekindle", cost = "{W/B}{W/B}", type = "Sorcery",
            text = "Return target creature card with mana value 3 or less from your graveyard to the battlefield.") to abilities(
            spell(move(target("card"), Zone.Battlefield), targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 3))))),
        ),
        card(name = "Rna12 Retribution", cost = "{4}{W}{B}", type = "Sorcery",
            text = "Double your life total. Target opponent loses half their life, rounded up.") to abilities(
            spell(
                doing(Effect.SetLife(Players.You, Value.Times(Value.LifeOf(Players.You), 2))),
                doing(Effect.LoseLife(Players.Target("opponent"), Value.Half(Value.LifeOf(Players.Target("opponent")), roundUp = true))),
                targets = listOf(targetOpponent),
            ),
        ),
    )

    // CR 701.17a (mill); CR 118.3, 602.2b: the four Advisors are untapped ones you control (the cost's own rule, not its filter);
    // CR 100.2a: any number in a deck
    @Test
    fun persistentPetitioners() = card(
        name = "Rna12 Dogged Pleaders",
        cost = "{1}{U}",
        type = "Creature — Human Advisor",
        pt = "1/3",
        text = """
            {1}, {T}: Target player mills a card. (They put the top card of their library into their graveyard.)
            Tap four untapped Advisors you control: Target player mills twelve cards.
            A deck can have any number of cards named Rna12 Dogged Pleaders.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{1}"), tap), mill(1, Players.Target("player")), targets = listOf(targetPlayer)),
        activated(cost(CostPart.TapObjects(CostObjects.Choose(sub("Advisor"), count = n(4)))), mill(12, Players.Target("player")),
            targets = listOf(targetPlayer)),
        static(Mechanic.AnyNumberInDeck),
    )

    // CR 301.5c: the equipped creature has the quoted ability; CR 702.6a: equip
    @Test
    fun screamingShield() = card(
        name = "Rna12 Wailing Buckler",
        cost = "{1}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +0/+3 and has "{2}, {T}: Target player mills three cards."
            Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(
        static(
            pt(0, 3),
            has(activated(cost(mana("{2}"), tap), mill(3, Players.Target("player")), targets = listOf(targetPlayer))),
            affects = equippedCreature,
        ),
        equip("{3}"),
    )

    // ---- Add mana

    /** "{T}: Add {A} or {B}." and "{A/B}{A/B}{A/B}{A/B}, {T}, Sacrifice this artifact: Draw two cards." */
    private fun locket(name: String, a: String, b: String) = card(
        name = name,
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add {$a} or {$b}.
            {$a/$b}{$a/$b}{$a/$b}{$a/$b}, {T}, Sacrifice this artifact: Draw two cards.
        """,
    ) parsesTo abilities(
        addEither(a, b),
        activated(cost(mana("{$a/$b}{$a/$b}{$a/$b}{$a/$b}"), tap, sacrificeSelf), draw(2)),
    )

    // CR 106.1a, 605.1a: a mana ability; CR 107.4e: hybrid symbols; CR 602.2: the sacrifice ability taps it too
    @Test
    fun azoriusLocket() = locket("Rna12 Lawkeeper's Charmstone", "W", "U")

    // CR 106.1a, 605.1a, 107.4e
    @Test
    fun gruulLocket() = locket("Rna12 Stompclan Charmstone", "R", "G")

    // CR 106.1a, 605.1a, 107.4e
    @Test
    fun orzhovLocket() = locket("Rna12 Tithehall Charmstone", "W", "B")

    // CR 106.1a, 605.1a, 107.4e
    @Test
    fun rakdosLocket() = locket("Rna12 Carnival Charmstone", "B", "R")

    // CR 106.1a, 605.1a, 107.4e
    @Test
    fun simicLocket() = locket("Rna12 Graftlab Charmstone", "G", "U")

    // CR 106.1a: two mana of two colours at once
    @Test
    fun gyreEngineer() = card(
        name = "Rna12 Coilwork Vedalken",
        cost = "{1}{G}{U}",
        type = "Creature — Vedalken Wizard",
        pt = "1/1",
        text = "{T}: Add {G}{U}.",
    ) parsesTo abilities(
        activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{G}{U}")!!))),
    )

    // CR 702.3b (defender doesn't stop tap abilities); CR 118.3, 602.2b: the other creature is an untapped one you control (the cost's
    // own rule, not its filter)
    @Test
    fun saruliCaretaker() = card(
        name = "Rna12 Grovewarden Dryad",
        cost = "{G}",
        type = "Creature — Dryad",
        pt = "0/3",
        text = """
            Defender
            {T}, Tap an untapped creature you control: Add one mana of any color.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(tap, CostPart.TapObjects(CostObjects.Choose(creature, count = n(1)))), add(ManaKind.Choose(amount = n(1)))),
    )

    // ---- Additional costs

    // CR 601.2b, 601.2h: two creatures sacrificed as the spell is cast
    @Test
    fun bankruptInBlood() = card(
        name = "Rna12 Ledger of Blood",
        cost = "{1}{B}",
        type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice two creatures.
            Draw three cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.Sacrifice(CostObjects.Choose(creature, count = n(2)))))),
        spell(draw(3)),
    )

    // CR 601.2b, 601.2f: one of two additional costs, the second an "or" of its own; CR 119.4: paying life
    @Test
    fun finalPayment() = card(
        name = "Rna12 Last Tithe",
        cost = "{W}{B}",
        type = "Instant",
        text = """
            As an additional cost to cast this spell, pay 5 life or sacrifice a creature or enchantment.
            Destroy target creature.
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.OneOf(listOf(
            cost(CostPart.PayLife(n(5))),
            cost(sacrificeA(or(creature, enchantment))),
        ))))),
        spell(destroy(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // ---- Can't be blocked

    // CR 702.20a (vigilance), 509.1b
    @Test
    fun azoriusKnightArbiter() = card(
        name = "Rna12 Precinct Knight-Warden",
        cost = "{3}{W}{U}",
        type = "Creature — Human Knight",
        pt = "2/5",
        text = """
            Vigilance
            This creature can't be blocked.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        static(Mechanic.CantBeBlocked),
    )

    // CR 509.1b
    @Test
    fun enragedCeratok() = card(
        name = "Rna12 Furious Hornback",
        cost = "{2}{G}{G}",
        type = "Creature — Rhino",
        pt = "4/4",
        text = "This creature can't be blocked by creatures with power 2 or less.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
    )

    // CR 702.41a (affinity), 509.1b, 113.6m: the last ability works while this card is in the graveyard
    @Test
    fun gateColossus() = card(
        name = "Rna12 Archway Juggernaut",
        cost = "{8}",
        type = "Artifact Creature — Construct",
        pt = "8/8",
        text = """
            Affinity for Gates (This spell costs {1} less to cast for each Gate you control.)
            This creature can't be blocked by creatures with power 2 or less.
            Whenever a Gate you control enters, you may put this card from your graveyard on top of your library.
        """,
    ) parsesTo abilities(
        Keyword.Affinity(gate, "Gates"),
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
        triggered(enters(and(gate, you)),
            Step.May(listOf(move(arcanum.api.Objects.Self, Zone.Library, position = 0)), player = Players.You),
            functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 509.1b: only creature tokens can't block it
    @Test
    fun rubblebeltRunner() = card(
        name = "Rna12 Stompclan Sprinter",
        cost = "{1}{R}{G}",
        type = "Creature — Lizard Warrior",
        pt = "3/3",
        text = "This creature can't be blocked by creature tokens.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(creature, token))),
    )
}
