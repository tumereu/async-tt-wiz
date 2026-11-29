package arcanum.parser.sets.mid

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** MID chunk 11: Flashback, part 2 (CR 702.34a). Invented names, the real cards' oracle text. */
class MidChunk11FlashbackTest {
    private val flashbackLine = "(You may cast this card from your graveyard for its flashback cost. Then exile it.)"
    private fun flashback(cost: String) = Keyword.Flashback(manaCost(cost))
    private fun investigate(count: Int) = doing(Effect.Action(KeywordAction.Investigate(n(count))))
    private val decayedZombie = creatureToken("Zombie", listOf(Color.Black), 2, 2, abilities = listOf(Keyword.Decayed))

    // CR 107.1a (half, rounded up), 702.147a (decayed), 702.34a
    @Test
    fun ghoulcallersHarvest() = card(
        name = "Gravecaller's Reaping", cost = "{B}{G}", type = "Sorcery",
        text = """
            Create X 2/2 black Zombie creature tokens with decayed, where X is half the number of creature cards in your graveyard, rounded up. (A creature with decayed can't block. When it attacks, sacrifice it at end of combat.)
            Flashback {3}{B}{G} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(create(decayedZombie, Value.Half(count(inYourGraveyard(creature)), roundUp = true))),
        flashback("{3}{B}{G}"),
    )

    // CR 111.4, 603.7 (a delayed trigger sacrifices the token at the beginning of the next end step), 702.34a
    @Test
    fun hungryForMore() = card(
        name = "Hungry for Blood", cost = "{B}{R}", type = "Sorcery",
        text = """
            Create a 3/1 black and red Vampire creature token with trample, lifelink, and haste. Sacrifice it at the beginning of the next end step.
            Flashback {1}{B}{R} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(
            create(creatureToken("Vampire", listOf(Color.Black, Color.Red), 3, 1, listOf(Keyword.Trample, Keyword.Lifelink, Keyword.Haste)), bind = "token"),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any),
                Instructions(steps = listOf(doing(Effect.Sacrifice(Objects.Bound("token"), by = Players.You))))))),
        flashback("{1}{B}{R}"),
    )

    // CR 701.25a (surveil), 702.34a
    @Test
    fun otherworldlyGaze() = card(
        name = "Beyond the Veil Gaze", cost = "{U}", type = "Instant",
        text = """
            Surveil 3. (Look at the top three cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
            Flashback {1}{U} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Surveil(Players.You, n(3)))),
        flashback("{1}{U}"),
    )

    // CR 701.23a (search), 701.24a (shuffle), 205.3i (basic land types), 608.2c ("Then if")
    @Test
    fun pathToTheFestival() = card(
        name = "Road to the Revel", cost = "{2}{G}", type = "Sorcery",
        text = """
            Search your library for a basic land card, put that card onto the battlefield tapped, then shuffle. Then if there are three or more basic land types among lands you control, scry 1. (Look at the top card of your library. You may put that card on the bottom.)
            Flashback {4}{G} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(
            search(basicLand(), bind = "found"), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle,
            ifThen(Condition.Compare(Value.CountDistinct(Objects.Each(and(land, you)), SharedQuality.BasicLandType), Comparison.AtLeast, n(3)), scry(1))),
        flashback("{4}{G}"),
    )

    // CR 111.4, 119.1 (gain life), 702.34a
    @Test
    fun riseOfTheAnts() = card(
        name = "Swarm of the Hollow", cost = "{4}{G}{G}", type = "Sorcery",
        text = """
            Create two 3/3 green Insect creature tokens. You gain 2 life.
            Flashback {6}{G}{G} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(create(creatureToken("Insect", listOf(Color.Green), 3, 3), n(2)), gainLife(2)),
        flashback("{6}{G}{G}"),
    )

    // CR 118.8 (an additional cost), 601.2b, 702.34a (flashback pays additional costs too)
    @Test
    fun riteOfOblivion() = card(
        name = "Rite of Erasure", cost = "{W}{B}", type = "Sorcery",
        text = """
            As an additional cost to cast this spell, sacrifice a nonland permanent.
            Exile target nonland permanent.
            Flashback {2}{W}{B} (You may cast this card from your graveyard for its flashback cost and any additional costs. Then exile it.)
        """,
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(and(nonland, permanentFilter))))),
        spell(move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
        flashback("{2}{W}{B}"),
    )

    // CR 115.2 (up to one target), 701.13a (exile), 111.4, 702.147a (decayed), 702.34a
    @Test
    fun rottenReunion() = card(
        name = "Grim Reunion", cost = "{B}", type = "Instant",
        text = """
            Exile up to one target card from a graveyard. Create a 2/2 black Zombie creature token with decayed. (It can't block. When it attacks, sacrifice it at end of combat.)
            Flashback {1}{B} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Exile, postBind = "exiled"), create(decayedZombie),
            targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard)), min = 0))),
        flashback("{1}{B}"),
    )

    // CR 701.16a (investigate), 603.4-like cast-from check: 601.2 (cast from a graveyard), 702.34a
    @Test
    fun secretsOfTheKey() = card(
        name = "Riddles of the Lock", cost = "{U}", type = "Instant",
        text = """
            Investigate. If this spell was cast from a graveyard, investigate twice instead. (Create a Clue token. It's an artifact with "{2}, Sacrifice this token: Draw a card.")
            Flashback {3}{U}
        """,
    ) parsesTo abilities(
        spell(Step.If(Condition.CastFrom(Zone.Graveyard, Objects.Self),
            then = listOf(investigate(2)), otherwise = listOf(investigate(1)))),
        flashback("{3}{U}"),
    )

    // CR 701.20a (look), 701.17a (put into a graveyard), 608.2c, 702.34a
    @Test
    fun tappingAtTheWindow() = card(
        name = "Knocking at the Pane", cost = "{1}{G}", type = "Sorcery",
        text = """
            Look at the top three cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest into your graveyard.
            Flashback {2}{G} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(3), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(creature, n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Graveyard)),
        flashback("{2}{G}"),
    )

    // CR 726.2 (it becomes night), 613.1f, 702.19 (trample), 510.3a (combat damage trigger), 702.34a
    @Test
    fun unnaturalMoonrise() = card(
        name = "Unseemly Moonfall", cost = "{R}{G}", type = "Sorcery",
        text = """
            It becomes night. Until end of turn, target creature gets +1/+0 and gains trample and "Whenever this creature deals combat damage to a player, draw a card."
            Flashback {2}{R}{G} $flashbackLine
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.BecomeDayOrNight(night = true)),
            pump(target("creature"), 1, 0, has(Keyword.Trample, Ability.Triggered(combatDamageToAPlayer, Instructions(steps = listOf(draw(1))),
                text = "Whenever this creature deals combat damage to a player, draw a card."))),
            targets = listOf(slot("creature", creature))),
        flashback("{2}{R}{G}"),
    )
}
