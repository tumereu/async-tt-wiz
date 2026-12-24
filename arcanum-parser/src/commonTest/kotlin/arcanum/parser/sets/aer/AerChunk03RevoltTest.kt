package arcanum.parser.sets.aer

import arcanum.api.CardType
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AER chunk 03: revolt ("if a permanent left the battlefield under your control this turn", an ability word, CR 207.2c): enters and end step
 * triggers with an intervening "if" (CR 603.4), creatures entering with counters (CR 614.1c) and two instants checking it as they resolve. */
class AerChunk03RevoltTest {
    private val unity = CounterKind.Named("unity")
    private val unityCounters = Value.Of(NumericProperty.Counters(unity), Objects.Self, Combine.Single)
    /** "you may put it on the bottom of your library", of the revealed card (CR 401.4). */
    private val mayBottomRevealed = Step.May(listOf(move(Objects.Bound("revealed"), Zone.Library, position = -1)), Players.You)
    private fun destroyIfManaValueAtMost(most: Int): Step =
        ifThen(Condition.ObjectMatches(target("creature"), manaValue(Comparison.AtMost, most)), destroy(target("creature")))

    // CR 608.2c: "Otherwise" is every card not put onto the battlefield, a permanent card you declined to put there too (rulings register)
    @Test
    fun giftFromTheUndercroft() = card(
        name = "Gift from the Undercroft",
        cost = "{3}{G}{G}",
        type = "Enchantment",
        text = "Revolt — At the beginning of your end step, if a permanent left the battlefield under your control this turn, reveal the top card of your library. If it's a permanent card, you may put it onto the battlefield. Otherwise, you may put it on the bottom of your library.",
    ) parsesTo abilities(
        revoltAtEndStep(
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), permanentCard),
                Step.Pay(steps = listOf(move(Objects.Bound("revealed"), Zone.Battlefield)), payer = Players.You, bind = "put"),
                ifThen(Condition.Not(Condition.Did("put")), mayBottomRevealed),
                otherwise = listOf(mayBottomRevealed)),
        ),
    )

    @Test
    fun parachuteVanguard() = card(
        name = "Parachute Vanguard",
        cost = "{3}{W}{W}",
        type = "Creature — Dwarf Scout",
        text = """
            Flying
            Revolt — When this creature enters, if a permanent left the battlefield under your control this turn, you gain 5 life.
        """,
        pt = "4/3",
    ) parsesTo abilities(
        Keyword.Flying,
        revoltEnters(gainLife(5)),
    )

    // CR 613.4c, 122.1: the counters are counted continuously
    @Test
    fun rallyTheDistricts() = card(
        name = "Rally the Districts",
        cost = "{3}{W}{W}",
        type = "Enchantment",
        text = """
            Revolt — At the beginning of your end step, if a permanent left the battlefield under your control this turn, put a unity counter on this enchantment.
            Creatures you control get +1/+1 for each unity counter on this enchantment.
        """,
    ) parsesTo abilities(
        revoltAtEndStep(counters(Objects.Self, kind = unity)),
        static(Mechanic.ModifyPowerToughness(unityCounters, unityCounters), affects = Objects.Each(creatureYouControl)),
    )

    @Test
    fun cogyardDissident() = card(
        name = "Cogyard Dissident",
        cost = "{1}{W}",
        type = "Creature — Dwarf Artificer",
        text = "Revolt — When this creature enters, if a permanent left the battlefield under your control this turn, create a 1/1 colorless Servo artifact creature token.",
        pt = "2/2",
    ) parsesTo abilities(
        revoltEnters(create(creatureToken("Servo", emptyList(), 1, 1, types = listOf(CardType.Artifact, CardType.Creature)))),
    )

    @Test
    fun keeneyedLancer() = card(
        name = "Keeneyed Lancer",
        cost = "{2}{W}",
        type = "Creature — Dwarf Warrior",
        text = "Revolt — When this creature enters, if a permanent left the battlefield under your control this turn, destroy target tapped creature an opponent controls.",
        pt = "2/2",
    ) parsesTo abilities(
        revoltEnters(destroy(target("creature")), targets = listOf(slot("creature", and(tapped, creature, opponents)))),
    )

    // CR 608.2c: in the order written, so what the first sentence destroyed counts for the second
    @Test
    fun stripForScrap() = card(
        name = "Strip for Scrap",
        cost = "{2}{W}",
        type = "Instant",
        text = """
            Destroy target artifact or enchantment.
            Revolt — If a permanent left the battlefield under your control this turn, you gain 3 life.
        """,
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", or(artifact, enchantment)))),
        spell(ifThen(permanentLeftThisTurn, gainLife(3))).copy(abilityWord = "Revolt"),
    )

    // CR 608.2c: "instead" replaces the first sentence; the mana value is checked on resolution
    @Test
    fun lethalNudge() = card(
        name = "Lethal Nudge",
        cost = "{B}",
        type = "Instant",
        text = """
            Destroy target creature if it has mana value 2 or less.
            Revolt — Destroy that creature if it has mana value 4 or less instead if a permanent left the battlefield under your control this turn.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(permanentLeftThisTurn, destroyIfManaValueAtMost(4), otherwise = listOf(destroyIfManaValueAtMost(2))),
            targets = listOf(slot("creature", creature)),
        ).copy(abilityWord = "Revolt"),
    )

    @Test
    fun millwheelEmancipator() = card(
        name = "Millwheel Emancipator",
        cost = "{1}{G}",
        type = "Creature — Elf Warrior",
        text = "Revolt — This creature enters with two +1/+1 counters on it if a permanent left the battlefield under your control this turn.",
        pt = "2/1",
    ) parsesTo abilities(
        revoltEntersWith(2),
    )

    // CR 605.1b: no mana ability, as nothing about mana triggers it
    @Test
    fun secludedGardeners() = card(
        name = "Secluded Gardeners",
        cost = "{1}{G}",
        type = "Creature — Human Druid",
        text = "Revolt — When this creature enters, if a permanent left the battlefield under your control this turn, add {G}{G}.",
        pt = "2/2",
    ) parsesTo abilities(
        revoltEnters(add(ManaKind.Fixed(ManaCost.parse("{G}{G}")!!))),
    )

    @Test
    fun wildcraftRiders() = card(
        name = "Wildcraft Riders",
        cost = "{4}{G}",
        type = "Creature — Elf Warrior",
        text = """
            Trample
            Revolt — This creature enters with two +1/+1 counters on it if a permanent left the battlefield under your control this turn.
        """,
        pt = "4/4",
    ) parsesTo abilities(
        Keyword.Trample,
        revoltEntersWith(2),
    )

    @Test
    fun thornwoodOutlaw() = card(
        name = "Thornwood Outlaw",
        cost = "{G}",
        type = "Creature — Elf Warrior",
        text = """
            Deathtouch
            Revolt — This creature enters with a +1/+1 counter on it if a permanent left the battlefield under your control this turn.
        """,
        pt = "1/2",
    ) parsesTo abilities(
        Keyword.Deathtouch,
        revoltEntersWith(1),
    )

    @Test
    fun duskmarketGlider() = card(
        name = "Duskmarket Glider",
        cost = "{3}{B}",
        type = "Creature — Aetherborn Warrior",
        text = """
            Flying
            Revolt — This creature enters with a +1/+1 counter on it if a permanent left the battlefield under your control this turn.
        """,
        pt = "2/2",
    ) parsesTo abilities(
        Keyword.Flying,
        revoltEntersWith(1),
    )

    // CR 110.4b: a permanent card, a land card (mana value 0, CR 202.3a) too
    @Test
    fun outlawRegrouper() = card(
        name = "Outlaw Regrouper",
        cost = "{1}{G}{W}",
        type = "Creature — Human Warrior",
        text = "Revolt — When this creature enters, if a permanent left the battlefield under your control this turn, return target permanent card with mana value 2 or less from your graveyard to the battlefield.",
        pt = "3/2",
    ) parsesTo abilities(
        revoltEnters(
            move(target("card"), Zone.Battlefield),
            targets = listOf(slot("card", inYourGraveyard(permanentCard, manaValue(Comparison.AtMost, 2)))),
        ),
    )

    @Test
    fun threadleafMarksman() = card(
        name = "Threadleaf Marksman",
        cost = "{2}{G}",
        type = "Creature — Elf Archer",
        text = """
            Reach (This creature can block creatures with flying.)
            Revolt — When this creature enters, if a permanent left the battlefield under your control this turn, draw a card.
        """,
        pt = "2/2",
    ) parsesTo abilities(
        Keyword.Reach,
        revoltEnters(draw(1)),
    )

    @Test
    fun somberEnlistee() = card(
        name = "Somber Enlistee",
        cost = "{1}{W}{W}",
        type = "Creature — Dwarf Warrior",
        text = """
            Double strike
            Revolt — At the beginning of your end step, if a permanent left the battlefield under your control this turn, put a +1/+1 counter on this creature.
        """,
        pt = "2/2",
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        revoltAtEndStep(counters(Objects.Self)),
    )

    @Test
    fun spitefulInsurrectionist() = card(
        name = "Spiteful Insurrectionist",
        cost = "{2}{B}",
        type = "Creature — Aetherborn Warrior",
        text = "Revolt — When this creature enters, if a permanent left the battlefield under your control this turn, target creature an opponent controls gets -3/-3 until end of turn.",
        pt = "3/2",
    ) parsesTo abilities(
        revoltEnters(pump(target("creature"), -3, -3), targets = listOf(slot("creature", creatureOpponentControls))),
    )
}
