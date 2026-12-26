package arcanum.parser.sets.ogw

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** OGW chunks 04 and 05: the lands that enter tapped (CR 614.1c) and the cards with surge (CR 702.117). */
class OgwChunk04LandsAndSurgeTest {
    // ---- Lands that enter tapped

    /** A land that enters tapped and taps for one mana of either of two colours. */
    private fun dualLand(name: String, a: String, b: String) = card(
        name = name, cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {$a} or {$b}.
        """,
    ) parsesTo abilities(entersTapped, addEither(a, b))

    // CR 614.1c, 106.1
    @Test
    fun sootBarrens() = dualLand("Soot Barrens", "B", "R")

    // CR 614.1c, 106.1
    @Test
    fun windingRivulet() = dualLand("Winding Rivulet", "W", "U")

    // CR 614.1c, 106.1
    @Test
    fun drownedBoneyard() = dualLand("Drowned Boneyard", "U", "B")

    // CR 614.1c, 106.1
    @Test
    fun lumberGorge() = dualLand("Lumber Gorge", "R", "G")

    // CR 614.1c, 106.1
    @Test
    fun sereneExpanse() = dualLand("Serene Expanse", "G", "W")

    // CR 605.1b, 605.5: an enters trigger that adds mana, no mana ability
    @Test
    fun crumblingRelicstead() = card(
        name = "Crumbling Relicstead", cost = null, type = "Land",
        text = """
            This land enters tapped.
            When this land enters, add one mana of any color.
            {T}: Add {C}. ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        entersTapped,
        triggered(entersSelf, doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You))),
        addOne("{C}"),
    )

    /** "Until end of turn, this land becomes a [p]/[t] [a] and [b] Elemental creature with [ability]. It's still a land." */
    private fun becomesElemental(p: Int, t: Int, a: Color, b: Color, ability: Ability): Step = untilEndOfTurn(Objects.Self,
        Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
        Mechanic.SetColors(listOf(ColorRef.Literal(a), ColorRef.Literal(b))),
        Mechanic.SetPowerToughness(n(p), n(t)),
        Mechanic.GainAbilities(listOf(ability)))

    // CR 205.1b (still a land), 613.1d–f, 613.4b, 702.2
    @Test
    fun seethingQuagmire() = card(
        name = "Seething Quagmire", cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {B} or {G}.
            {1}{B}{G}: Until end of turn, this land becomes a 2/2 black and green Elemental creature with deathtouch. It's still a land.
        """,
    ) parsesTo abilities(
        entersTapped,
        addEither("B", "G"),
        activated(cost(mana("{1}{B}{G}")), becomesElemental(2, 2, Color.Black, Color.Green, Keyword.Deathtouch)),
    )

    // CR 205.1b, 613.1d–f, 613.4b, 702.4
    @Test
    fun thornneedleSpires() = card(
        name = "Thornneedle Spires", cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {R} or {W}.
            {2}{R}{W}: Until end of turn, this land becomes a 2/1 red and white Elemental creature with double strike. It's still a land.
        """,
    ) parsesTo abilities(
        entersTapped,
        addEither("R", "W"),
        activated(cost(mana("{2}{R}{W}")), becomesElemental(2, 1, Color.Red, Color.White, Keyword.DoubleStrike)),
    )

    // CR 205.1b, 613.1d–f, 613.4b, 613.4d: the ability it gains switches the power and toughness of the creature that has it
    @Test
    fun driftingFumarole() = card(
        name = "Drifting Fumarole", cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {U} or {R}.
            {2}{U}{R}: Until end of turn, this land becomes a 1/4 blue and red Elemental creature with "{0}: Switch this creature's power and toughness until end of turn." It's still a land.
        """,
    ) parsesTo abilities(
        entersTapped,
        addEither("U", "R"),
        activated(cost(mana("{2}{U}{R}")), becomesElemental(1, 4, Color.Blue, Color.Red,
            activated(cost(mana("{0}")), untilEndOfTurn(Objects.Self, Mechanic.SwitchPowerToughness)))),
    )

    // CR 107.4c (a cost with {C}), 707.10 (a copy of a spell, new targets), 707.2 (a token that's a copy)
    @Test
    fun echoingMirrormere() = card(
        name = "Echoing Mirrormere", cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {C}.
            {2}{C}, {T}, Sacrifice this land: Copy target instant or sorcery spell you control. You may choose new targets for the copy.
            {4}{C}, {T}, Sacrifice this land: Create a token that's a copy of target creature you control.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOne("{C}"),
        activated(cost(mana("{2}{C}"), tap, sacrificeSelf), doing(Effect.CopySpell(target("spell"), Players.You, newTargets = true)),
            targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter, you)))),
        activated(cost(mana("{4}{C}"), tap, sacrificeSelf), create(TokenSpec.CopyOf(target("creature"))),
            targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 105.2c (colourless), 115.1: any player's colourless creature, if it entered this turn
    @Test
    fun ruinsOfSennTal() = card(
        name = "Ruins of Senn-Tal", cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {C}. ({C} represents colorless mana.)
            {T}: Put a +1/+1 counter on target colorless creature that entered this turn.
        """,
    ) parsesTo abilities(
        entersTapped,
        addOne("{C}"),
        activated(cost(tap), counters(target("creature")), targets = listOf(slot("creature",
            and(ObjectFilter.Colorless, creature, ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, to = Zone.Battlefield)))))),
    )

    // ---- Surge

    private val reminder = "(You may cast this spell for its surge cost if you or a teammate has cast another spell this turn.)"
    private fun surge(cost: String): Keyword = Keyword.Surge(manaCost(cost))

    /** "if this spell's surge cost was paid", "if its surge cost was paid": this spell, or the spell this permanent was, was cast for it. */
    private val surgePaid = Condition.Paid(Keyword.Surge.Kind, times = 1, of = Objects.Self)

    // CR 702.117a, 120.3
    @Test
    fun graniteSalvo() = card(
        name = "Granite Salvo", cost = "{4}{R}", type = "Sorcery",
        text = """
            Surge {1}{R} $reminder
            Granite Salvo deals 4 damage to target creature.
        """,
    ) parsesTo abilities(
        surge("{1}{R}"),
        spell(damage(4, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 702.117a, 121.1
    @Test
    fun sideBySideAnalysis() = card(
        name = "Side-by-Side Analysis", cost = "{3}{U}", type = "Instant",
        text = """
            Surge {2}{U} $reminder
            Target player draws two cards.
        """,
    ) parsesTo abilities(
        surge("{2}{U}"),
        spell(draw(2, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 702.117a, 608.2c: the Octopus is created after the permanents are returned
    @Test
    fun clutchOfTentacles() = card(
        name = "Clutch of Tentacles", cost = "{4}{U}{U}", type = "Sorcery",
        text = """
            Surge {3}{U}{U} $reminder
            Return all nonland permanents to their owners' hands. If this spell's surge cost was paid, create an 8/8 blue Octopus creature token.
        """,
    ) parsesTo abilities(
        surge("{3}{U}{U}"),
        spell(
            move(Objects.Each(and(nonland, permanentFilter)), Zone.Hand),
            ifThen(surgePaid, create(creatureToken("Octopus", listOf(Color.Blue), 8, 8))),
        ),
    )

    // CR 702.117a, 107.3a (X announced for the mana cost or the surge cost), 115.6 ("up to two")
    @Test
    fun ruinOfTheTitans() = card(
        name = "Ruin of the Titans", cost = "{X}{X}{R}", type = "Instant",
        text = """
            Surge {X}{R} $reminder
            Ruin of the Titans deals X damage to each of up to two targets.
        """,
    ) parsesTo abilities(
        surge("{X}{R}"),
        spell(damage(Value.Announced("X"), toAny), targets = listOf(anyTarget.copy(min = n(0), max = n(2))), announced = listOf("X")),
    )

    // CR 702.117a, 702.111b
    @Test
    fun goblinLedgerunner() = card(
        name = "Goblin Ledgerunner", cost = "{3}{R}", type = "Creature — Goblin Warrior Ally", pt = "3/2",
        text = """
            Surge {1}{R} $reminder
            Menace (This creature can't be blocked except by two or more creatures.)
        """,
    ) parsesTo abilities(surge("{1}{R}"), Keyword.Menace)

    // CR 702.117a, 701.26a (tap), 502.3 (doesn't untap during the next untap step), 121.1
    @Test
    fun claspOfTheRoil() = card(
        name = "Clasp of the Roil", cost = "{2}{U}", type = "Instant",
        text = """
            Surge {1}{U} $reminder
            Tap target creature. It doesn't untap during its controller's next untap step.
            Draw a card.
        """,
    ) parsesTo abilities(
        surge("{1}{U}"),
        spell(
            tapIt(target("creature")),
            doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creature")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creature"))))),
            draw(1),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 702.117a, 702.9
    @Test
    fun coralIsleAvenger() = card(
        name = "Coral Isle Avenger", cost = "{4}{U}", type = "Creature — Sphinx", pt = "3/3",
        text = """
            Surge {2}{U} $reminder
            Flying
        """,
    ) parsesTo abilities(surge("{2}{U}"), Keyword.Flying)

    // CR 702.117a, 101.2, 701.6a
    @Test
    fun overbearingDenial() = card(
        name = "Overbearing Denial", cost = "{2}{U}{U}", type = "Instant",
        text = """
            Surge {U}{U} $reminder
            This spell can't be countered.
            Counter target spell.
        """,
    ) parsesTo abilities(
        surge("{U}{U}"),
        static(Mechanic.CantBeCountered),
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", spellFilter))),
    )

    // CR 702.117a, 603.4 (intervening if), 613.4c, 702.10
    @Test
    fun heedlessBushbeater() = card(
        name = "Heedless Bushbeater", cost = "{2}{R}", type = "Creature — Goblin Warrior Ally", pt = "2/1",
        text = """
            Surge {1}{R} $reminder
            Haste
            When this creature enters, if its surge cost was paid, other creatures you control get +1/+0 and gain haste until end of turn.
        """,
    ) parsesTo abilities(
        surge("{1}{R}"),
        Keyword.Haste,
        triggered(entersSelf, pump(Objects.Each(and(another, creature, you)), 1, 0, has(Keyword.Haste)), interveningIf = surgePaid),
    )

    // CR 702.117a, 603.4, 113.7a ("it deals": this creature is the source)
    @Test
    fun despotOfValakut() = card(
        name = "Despot of Valakut", cost = "{5}{R}{R}", type = "Creature — Dragon", pt = "5/4",
        text = """
            Surge {3}{R}{R} $reminder
            Flying
            When this creature enters, if its surge cost was paid, it deals 3 damage to any target.
        """,
    ) parsesTo abilities(
        surge("{3}{R}{R}"),
        Keyword.Flying,
        triggered(entersSelf, damage(3, toAny), targets = listOf(anyTarget), interveningIf = surgePaid),
    )
}
