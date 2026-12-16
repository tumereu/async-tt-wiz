package arcanum.parser.sets.eld

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Effect
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 01b: adamant on spells and on a creature (at least three mana of one colour spent to cast it, CR 106.1, 601.2h). */
private val creatureYouDontControlHere: ObjectFilter = and(creature, ObjectFilter.ControlledBy(arcanum.api.PlayerFilter.Not(arcanum.api.PlayerFilter.You)))

class EldChunk01bAdamantSpellsTest {
    // CR 701.14a (fight), 122.1 (counter), 608.2c (the adamant line's "the creature you control" is the first target)
    @Test
    fun outwrestle() = card(
        name = "Outwrestle",
        cost = "{3}{G}",
        type = "Sorcery",
        text = """
            Put a +1/+1 counter on target creature you control, then it fights target creature you don't control. (Each deals damage equal to its power to the other.)
            Adamant — If at least three green mana was spent to cast this spell, the creature you control gains indestructible until end of turn.
        """,
    ) parsesTo abilities(
        // the adamant line names the first target, so the two read as one spell; the fight is dealt before the protection, both before state-based actions
        spell(counters(target("creature")), doing(Effect.Fight(target("creature"), target("second creature"))),
            ifThen(adamant(Color.Green), gains(target("creature"), Keyword.Indestructible)),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", creatureYouDontControlHere))),
    )

    // CR 601.2h, 608.2c: the count of creatures is taken as the spell resolves, after the tokens
    @Test
    fun rallyForTheHearth() = card(
        name = "Rally for the Hearth",
        cost = "{2}{W}",
        type = "Instant",
        text = """
            Create two 1/1 white Human creature tokens.
            Adamant — If at least three white mana was spent to cast this spell, you gain 1 life for each creature you control.
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Human", listOf(Color.White), 1, 1), n(2))),
        Ability.Spell(Instructions(steps = listOf(ifThen(adamant(Color.White),
            doing(Effect.GainLife(Players.You, Value.Count(Objects.Each(creatureYouControl))))))), abilityWord = "Adamant"),
    )

    // CR 601.2h, 608.2c, 109.4 (the controller of the targeted creature)
    @Test
    fun scorchingBarrage() = card(
        name = "Scorching Barrage",
        cost = "{4}{R}",
        type = "Instant",
        text = """
            Scorching Barrage deals 5 damage to target creature.
            Adamant — If at least three red mana was spent to cast this spell, Scorching Barrage deals 3 damage to that creature's controller.
        """,
    ) parsesTo abilities(
        // the adamant line names the first one's target, so the two read as one spell
        spell(damage(5, toObjects(target("creature"))),
            ifThen(adamant(Color.Red), damage(3, Recipients(players = Players.ControllerOf(target("creature"))))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 601.2h, 608.2c ("instead" replaces the first line's damage, as with the other adamant lines that say it)
    @Test
    fun slayingBlaze() = card(
        name = "Slaying Blaze",
        cost = "{2}{R}",
        type = "Instant",
        text = """
            Slaying Blaze deals 3 damage to any target.
            Adamant — If at least three red mana was spent to cast this spell, it deals 4 damage instead.
        """,
    ) parsesTo abilities(
        spell(ifThen(adamant(Color.Red), damage(4, toAny), otherwise = listOf(damage(3, toAny))), targets = listOf(anyTarget))
            .copy(abilityWord = "Adamant"),
    )

    // CR 601.2h, 608.2c: the count is taken as the spell resolves
    @Test
    fun silverflameRite() = card(
        name = "Silverflame Rite",
        cost = "{3}{W}",
        type = "Sorcery",
        text = """
            Put a +1/+1 counter on each creature you control.
            Adamant — If at least three white mana was spent to cast this spell, creatures you control gain vigilance until end of turn.
        """,
    ) parsesTo abilities(
        spell(counters(Objects.Each(creatureYouControl))),
        Ability.Spell(Instructions(steps = listOf(ifThen(adamant(Color.White),
            gains(Objects.Each(creatureYouControl), Keyword.Vigilance)))), abilityWord = "Adamant"),
    )

    // CR 601.2h, 608.2c; Food (CR 111.10b)
    @Test
    fun turnIntoAGourd() = card(
        name = "Turn into a Gourd",
        cost = "{3}{U}",
        type = "Instant",
        text = """
            Return target nonland permanent to its owner's hand. Draw a card.
            Adamant — If at least three blue mana was spent to cast this spell, create a Food token. (It's an artifact with "{2}, {T}, Sacrifice this token: You gain 3 life.")
        """,
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Hand), draw(1), targets = listOf(slot("permanent", and(ObjectFilter.Not(ObjectFilter.Type(CardType.Land)), ObjectFilter.Category(arcanum.api.ObjectCategory.Permanent))))),
        Ability.Spell(Instructions(steps = listOf(ifThen(adamant(Color.Blue), create(food)))), abilityWord = "Adamant"),
    )

    // CR 601.2h, 608.2c; CR 701.22 (scry)
    @Test
    fun unexplainedVista() = card(
        name = "Unexplained Vista",
        cost = "{4}{U}",
        type = "Sorcery",
        text = """
            Draw three cards.
            Adamant — If at least three blue mana was spent to cast this spell, scry 3.
        """,
    ) parsesTo abilities(
        spell(draw(3)),
        Ability.Spell(Instructions(steps = listOf(ifThen(adamant(Color.Blue), scry(3)))), abilityWord = "Adamant"),
    )

    // CR 601.2h, 614.1c; flying (CR 702.9)
    @Test
    fun vantressCavalier() = card(
        name = "Vantress Cavalier",
        cost = "{3}{U}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = """
            Flying
            Adamant — If at least three blue mana was spent to cast this spell, this creature enters with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        adamantCounter(adamant(Color.Blue)),
    )
}
