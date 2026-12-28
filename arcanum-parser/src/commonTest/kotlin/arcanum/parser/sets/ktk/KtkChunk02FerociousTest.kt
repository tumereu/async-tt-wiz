package arcanum.parser.sets.ktk

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Khans of Tarkir chunk 02: ferocious (an ability word, CR 207.2c), mostly a later paragraph of a spell that adds to or changes the one before. */
class KtkChunk02FerociousTest {
    private val x = Value.Announced("X")
    private fun ferociousSpell(vararg steps: Step, targets: List<arcanum.api.TargetSlot> = emptyList(), announced: List<String> = emptyList()) =
        Ability.Spell(Instructions(targets = targets, steps = steps.toList(), announced = announced), abilityWord = FEROCIOUS)

    // CR 608.2c (the later text changes the earlier), 107.3i (every X in it is the same number)
    @Test
    fun reaversTalons() = card(
        name = "Reaver's Talons",
        cost = "{X}{R}",
        type = "Sorcery",
        text = """
            Reaver's Talons deals X damage to any target.
            Ferocious — Reaver's Talons deals X plus 2 damage instead if you control a creature with power 4 or greater.
        """,
    ) parsesTo abilities(
        ferociousSpell(
            ifThen(ferocious, damage(Value.Sum(listOf(x, n(2))), toAny), otherwise = listOf(damage(x, toAny))),
            targets = listOf(anyTarget),
            announced = listOf("X"),
        ),
    )

    // CR 608.2c: the same words with the condition first
    @Test
    fun embersOfTheMaw() = card(
        name = "Embers of the Maw",
        cost = "{X}{R}",
        type = "Sorcery",
        text = """
            Embers of the Maw deals X damage to any target.
            Ferocious — If you control a creature with power 4 or greater, Embers of the Maw deals X plus 2 damage instead.
        """,
    ) parsesTo abilities(
        ferociousSpell(
            ifThen(ferocious, damage(Value.Sum(listOf(x, n(2))), toAny), otherwise = listOf(damage(x, toAny))),
            targets = listOf(anyTarget),
            announced = listOf("X"),
        ),
    )

    // CR 608.2c, 701.14a: the pump comes before the fight although it is written after it
    @Test
    fun brutalHaymaker() = card(
        name = "Brutal Haymaker",
        cost = "{1}{G}",
        type = "Sorcery",
        text = """
            Target creature you control fights target creature you don't control. (Each deals damage equal to its power to the other.)
            Ferocious — The creature you control gets +2/+2 until end of turn before it fights if you control a creature with power 4 or greater.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(ferocious, pump(target("creature"), 2, 2)),
            doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours))),
        ),
    )

    // CR 608.2c, 701.20a: how many may be put is changed; both enter at once
    @Test
    fun unveilTheHiddenPack() = card(
        name = "Unveil the Hidden Pack",
        cost = "{4}{G}{G}",
        type = "Sorcery",
        text = """
            Reveal the top eight cards of your library. You may put a creature card from among them onto the battlefield. Put the rest into your graveyard.
            Ferocious — If you control a creature with power 4 or greater, you may put two creature cards onto the battlefield instead of one.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(8), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), Value.If(ferocious, n(2), n(1)), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Battlefield),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Graveyard),
        ),
    )

    // CR 608.2c, 118.12a: no payment is offered when the spell is simply countered
    @Test
    fun obstinateRefusal() = card(
        name = "Obstinate Refusal",
        cost = "{U}",
        type = "Instant",
        text = """
            Counter target noncreature spell unless its controller pays {1}.
            Ferocious — If you control a creature with power 4 or greater, counter that spell instead.
        """,
    ) parsesTo abilities(
        ferociousSpell(
            ifThen(ferocious, doing(Effect.Counter(target("spell"))), otherwise = listOf(
                Step.Pay(manaCost("{1}"), payer = Players.ControllerOf(target("spell")), bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), doing(Effect.Counter(target("spell")))),
            )),
            targets = listOf(slot("spell", and(not(creature), spellFilter))),
        ),
    )

    // CR 611.2c: a rule for the turn, creatures that arrive later included
    @Test
    fun hailOfCrags() = card(
        name = "Hail of Crags",
        cost = "{2}{R}",
        type = "Sorcery",
        text = """
            Hail of Crags deals 1 damage to each creature you don't control.
            Ferocious — If you control a creature with power 4 or greater, creatures can't block this turn.
        """,
    ) parsesTo abilities(
        spell(damage(1, toObjects(Objects.Each(and(creature, notYours))))),
        ferociousSpell(ifThen(ferocious, untilEndOfTurn(Objects.Each(creature), Mechanic.CantBlock(ObjectFilter.Any)))),
    )

    // CR 608.2c
    @Test
    fun nourishTheHorde() = card(
        name = "Nourish the Horde",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            You gain 5 life.
            Ferocious — You gain 10 life instead if you control a creature with power 4 or greater.
        """,
    ) parsesTo abilities(
        ferociousSpell(ifThen(ferocious, gainLife(10), otherwise = listOf(gainLife(5)))),
    )

    // CR 608.2c, 608.2d
    @Test
    fun swatAside() = card(
        name = "Swat Aside",
        cost = "{1}{U}",
        type = "Instant",
        text = """
            Return target creature to its owner's hand.
            Ferocious — If you control a creature with power 4 or greater, you may draw a card. If you do, discard a card.
        """,
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand), targets = listOf(slot("creature", creature))),
        ferociousSpell(ifThen(ferocious,
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1)),
        )),
    )

    // CR 603.4, 702.2
    @Test
    fun scionOfTheThicket() = card(
        name = "Scion of the Thicket",
        cost = "{1}{G}",
        type = "Creature — Human Warrior",
        pt = "2/2",
        text = """
            Deathtouch
            Ferocious — Whenever this creature attacks, if you control a creature with power 4 or greater, this creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(attacksSelf, pump(Objects.Self, 1, 1), interveningIf = ferocious, abilityWord = FEROCIOUS),
    )

    // CR 601.2b-c (exactly X targets), 502.3
    @Test
    fun glacialGust() = card(
        name = "Glacial Gust",
        cost = "{X}{U}",
        type = "Instant",
        text = """
            Tap X target creatures.
            Ferocious — If you control a creature with power 4 or greater, those creatures don't untap during their controllers' next untap steps.
        """,
    ) parsesTo abilities(
        spell(
            tapIt(target("creature")),
            ifThen(ferocious, doesntUntapNext(target("creature"))),
            targets = listOf(slot("creature", creature).copy(min = x, max = x)),
            announced = listOf("X"),
        ),
    )

    // CR 509.1c, 702.12
    @Test
    fun bellowOfDefiance() = card(
        name = "Bellow of Defiance",
        cost = "{2}{G}",
        type = "Sorcery",
        text = """
            All creatures able to block target creature this turn do so.
            Ferocious — That creature gains indestructible until end of turn if you control a creature with power 4 or greater.
        """,
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(Objects.Each(creature), Mechanic.MustBlock(ObjectFilter.Is(target("creature")))),
            ifThen(ferocious, gains(target("creature"), Keyword.Indestructible)),
            targets = listOf(slot("creature", creature)),
        ),
    )
}
