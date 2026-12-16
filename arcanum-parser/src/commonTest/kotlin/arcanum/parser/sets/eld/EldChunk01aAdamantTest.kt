package arcanum.parser.sets.eld

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CountersToPut
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ELD chunk 01a: adamant (an ability word: at least three mana of one colour spent to cast the spell). */
class EldChunk01aAdamantTest {
    // CR 207.2c (ability word), 106.1, 601.2h (mana of a colour spent), 614.1c (enters with a counter), 400.7d (the permanent keeps its spell's mana)
    @Test
    fun brightvaleLancer() = card(
        name = "Brightvale Lancer",
        cost = "{3}{W}",
        type = "Creature — Human Knight",
        pt = "2/5",
        text = "Adamant — If at least three white mana was spent to cast this spell, this creature enters with a +1/+1 counter on it.",
    ) parsesTo abilities(
        adamantCounter(adamant(Color.White)),
    )

    // CR 601.2h, 614.1c; haste (CR 702.10)
    @Test
    fun cinderholdLancer() = card(
        name = "Cinderhold Lancer",
        cost = "{3}{R}",
        type = "Creature — Human Knight",
        pt = "4/1",
        text = """
            Haste
            Adamant — If at least three red mana was spent to cast this spell, this creature enters with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        adamantCounter(adamant(Color.Red)),
    )

    // CR 601.2h, 614.1c; CR 509.1b (can't be blocked by creatures with power 2 or less)
    @Test
    fun oakmantleLancer() = card(
        name = "Oakmantle Lancer",
        cost = "{4}{G}",
        type = "Creature — Giant Knight",
        pt = "4/4",
        text = """
            Adamant — If at least three green mana was spent to cast this spell, this creature enters with a +1/+1 counter on it.
            This creature can't be blocked by creatures with power 2 or less.
        """,
    ) parsesTo abilities(
        adamantCounter(adamant(Color.Green)),
        static(arcanum.api.Mechanic.CantBeBlockedBy(and(creature, power(arcanum.api.Comparison.AtMost, 2)))),
    )

    // CR 601.2h, 614.1c; menace (CR 702.111)
    @Test
    fun duskmereLancer() = card(
        name = "Duskmere Lancer",
        cost = "{3}{B}",
        type = "Creature — Human Knight",
        pt = "3/2",
        text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            Adamant — If at least three black mana was spent to cast this spell, this creature enters with a +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        adamantCounter(adamant(Color.Black)),
    )

    // CR 601.2h: three or more mana of any one colour (an artifact with a generic cost); CR 614.1c
    @Test
    fun ringstoneStrider() = card(
        name = "Ringstone Strider",
        cost = "{3}",
        type = "Artifact Creature — Golem",
        pt = "2/2",
        text = "Adamant — If at least three mana of the same color was spent to cast this spell, this creature enters with a +1/+1 counter on it.",
    ) parsesTo abilities(
        adamantCounter(adamantSameColor()),
    )

    // CR 603.4 (intervening if: checked as it triggers and resolves); "it": the entering creature, which keeps its spell's mana (CR 400.7d)
    @Test
    fun gearwoundValet() = card(
        name = "Gearwound Valet",
        cost = "{3}",
        type = "Artifact Creature — Gnome",
        pt = "2/3",
        text = "Adamant — When this creature enters, if at least three mana of the same color was spent to cast it, draw a card.",
    ) parsesTo abilities(
        triggered(entersSelf, draw(1), interveningIf = adamantSameColor(Objects.EventObject(EventRole.After)), abilityWord = "Adamant"),
    )

    // CR 601.2h, 608.2c (the condition checked as the spell resolves); Food (CR 111.10b)
    @Test
    fun ominousPear() = card(
        name = "Ominous Pear",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Target player draws two cards and loses 2 life.
            Adamant — If at least three black mana was spent to cast this spell, create a Food token. (It's an artifact with "{2}, {T}, Sacrifice this token: You gain 3 life.")
        """,
    ) parsesTo abilities(
        spell(draw(2, Players.Target("player")), loseLife(2, Players.Target("player")), targets = listOf(targetPlayer)),
        Ability.Spell(Instructions(steps = listOf(ifThen(adamant(Color.Black), create(food)))), abilityWord = "Adamant"),
    )

    // CR 701.17a (mill), then a card chosen as it resolves (not a target, CR 608.2c), possibly one just milled; CR 614.1c (an additional counter)
    @Test
    fun kettlesBoon() = card(
        name = "Kettle's Boon",
        cost = "{4}{B}",
        type = "Sorcery",
        text = """
            Adamant — If at least three black mana was spent to cast this spell, mill four cards.
            You may choose a creature card in your graveyard. If you do, return it to the battlefield with an additional +1/+1 counter on it.
        """,
    ) parsesTo abilities(
        // the paragraphs read as one spell, under the first one's ability word
        Ability.Spell(Instructions(steps = listOf(
            ifThen(adamant(Color.Black), mill(4)),
            Step.Pay(steps = listOf(Step.Choose(Choice.Objects(inYourGraveyard(creature), min = n(1), max = n(1)), bind = "chosen", chooser = Players.You)),
                payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), doing(Effect.Move(Objects.Bound("chosen"), Destination(Zone.Battlefield, counters = listOf(CountersToPut(p1p1, n(1))))))),
        )), abilityWord = "Adamant"),
    )

    // CR 115.3 ("other target": not the first target), 608.2b (an illegal target isn't moved); the adamant line replaces the instructions (CR 608.2c)
    @Test
    fun thenAndHereafter() = card(
        name = "Then and Hereafter",
        cost = "{3}{G}",
        type = "Instant",
        text = """
            Return target card from your graveyard to your hand. Put up to one other target card from your graveyard on top of your library. Exile Then and Hereafter.
            Adamant — If at least three green mana was spent to cast this spell, instead return those cards to your hand and exile Then and Hereafter.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(adamant(Color.Green),
                move(Objects.Union(listOf(target("card"), target("other card"))), Zone.Hand, postBind = "moved"),
                move(Objects.Self, Zone.Exile),
                otherwise = listOf(
                    move(target("card"), Zone.Hand),
                    move(target("other card"), Zone.Library, position = 0),
                    move(Objects.Self, Zone.Exile),
                ),
            ),
            targets = listOf(
                slot("card", inYourGraveyard(cardFilter)),
                slot("other card", inYourGraveyard(cardFilter), min = 0).copy(distinctFrom = listOf("card")),
            ),
        ).copy(abilityWord = "Adamant"),
    )
}
