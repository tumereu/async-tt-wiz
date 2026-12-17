package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.manaCost
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 06: moving objects between zones (bounce, library placement, graveyard returns, exile from hand or graveyard). */
class M20Chunk06MoveTest {
    private val redOrGreen = or(ObjectFilter.OfColor(Color.Red), ObjectFilter.OfColor(Color.Green))
    private val zombie = creatureToken("Zombie", listOf(Color.Black), 2, 2)
    private fun eachOpponent(vararg steps: Step) =
        Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", steps.toList(), together = true)
    private val opponent = Players.Bound("opponent")

    // CR 401.4 (the owner chooses top or bottom), 400.3 (the owner's library), 115.1 (spell or permanent)
    @Test
    fun colorBounceToLibrary() = card(
        name = "Hue Turnabout", cost = "{1}{U}", type = "Instant",
        text = "Choose target spell or permanent that's red or green. Its owner puts it on their choice of the top or bottom of their library.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Option(listOf("top", "bottom")), bind = "position", chooser = Players.OwnerOf(target("permanent"))),
            Step.If(Condition.Chose("position", "top"),
                then = listOf(move(target("permanent"), Zone.Library, position = 0)),
                otherwise = listOf(move(target("permanent"), Zone.Library, position = -1))),
            targets = listOf(slot("permanent", and(or(spellFilter, permanentFilter), redOrGreen))),
        ),
    )

    // CR 607.2a (cards exiled with this artifact), 400.3 (each to its owner's hand), 701.9 (discard), 602.2
    @Test
    fun bagOfHolding() = card(
        name = "Satchel of Stowing", cost = "{1}", type = "Artifact",
        text = """
            Whenever you discard a card, exile that card from your graveyard.
            {2}, {T}: Draw a card, then discard a card.
            {4}, {T}, Sacrifice this artifact: Return all cards exiled with this artifact to their owner's hand.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Discard(cards = ObjectFilter.Any, players = PlayerFilter.You)),
            doing(Effect.Move(Objects.Where(Objects.EventObject(EventRole.After), inZone(Zone.Graveyard)), Destination(Zone.Exile), postBind = "exiled")),
            doing(Effect.Remember("exiled", Objects.Bound("exiled")))),
        activated(cost(mana("{2}"), tap), draw(1), discard(1)),
        activated(cost(mana("{4}"), tap, sacrificeSelf),
            doing(Effect.Move(Objects.Where(Objects.Remembered("exiled"), inZone(Zone.Exile)), Destination(Zone.Hand)))),
    )

    // CR 701.9 (exile), 608.2c (if you do: the optional exile happened), 111.1 (token)
    @Test
    fun bonecladNecromancer() = card(
        name = "Gravebone Summoner", cost = "{3}{B}{B}", type = "Creature — Human Wizard", pt = "3/3",
        text = "When this creature enters, you may exile target creature card from a graveyard. If you do, create a 2/2 black Zombie creature token.",
    ) parsesTo abilities(
        triggered(entersSelf,
            Step.Pay(null, listOf(Step.Do(Effect.Move(target("card"), Destination(Zone.Exile), postBind = "exiled"))), Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), create(zombie)),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
    )

    // CR 115.1b ("up to three" targets), 400.3 (to their owners' hands)
    @Test
    fun upToThreeCreaturesBounce() = card(
        name = "Gyre of Returning", cost = "{4}{U}{U}", type = "Sorcery",
        text = "Return up to three target creatures to their owners' hands.",
    ) parsesTo abilities(
        spell(move(target("creatures"), Zone.Hand), targets = listOf(slot("creatures", creature, min = 0, max = 3))),
    )

    // CR 401.4 (bottom of the library), 208.1 (power comparison)
    @Test
    fun bigCreatureToBottom() = card(
        name = "Isolation Sentence", cost = "{1}{W}", type = "Sorcery",
        text = "Put target creature with power 4 or greater on the bottom of its owner's library.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Library, position = -1),
            targets = listOf(slot("creature", and(creature, power(Comparison.AtLeast, 4))))),
    )

    // CR 602.2 (activated ability), 400.7 (a new object), 110.5b (tapped)
    @Test
    fun gravewaker() = card(
        name = "Gravebird Reclaimer", cost = "{4}{B}{B}", type = "Creature — Bird Spirit", pt = "5/5",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            {5}{B}{B}: Return target creature card from your graveyard to the battlefield tapped.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(manaCost("{5}{B}{B}"), move(target("card"), Zone.Battlefield, tapped = true),
            targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 400.3 (to its owner's hand), 119.1 (gain life); one target of two card types
    @Test
    fun pulseOfRegrowth() = card(
        name = "Pulse of Regrowth", cost = "{2}{G}", type = "Instant",
        text = "Return target creature or land card from a graveyard to its owner's hand. You gain 6 life.",
    ) parsesTo abilities(
        spell(move(target("card"), Zone.Hand), gainLife(6),
            targets = listOf(slot("card", and(or(creature, land), inZone(Zone.Graveyard))))),
    )

    // CR 400.3, 603.5 (may)
    @Test
    fun riddlemasterSphinx() = card(
        name = "Riddle Sphinx", cost = "{4}{U}{U}", type = "Creature — Sphinx", pt = "5/5",
        text = """
            Flying (This creature can't be blocked except by creatures with flying or reach.)
            When this creature enters, you may return target creature an opponent controls to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, Step.May(listOf(move(target("creature"), Zone.Hand)), Players.You),
            targets = listOf(slot("creature", and(creature, opponents)))),
    )

    // CR 700.4 (put there from the battlefield), 608.2h; the sacrifice is the cost
    @Test
    fun salvagerOfRuin() = card(
        name = "Wreck Salvager", cost = "{3}", type = "Artifact Creature — Construct", pt = "2/1",
        text = "Sacrifice this creature: Choose target permanent card in your graveyard that was put there from the battlefield this turn. Return it to your hand.",
    ) parsesTo abilities(
        activated(cost(sacrificeSelf), move(target("card"), Zone.Hand),
            targets = listOf(slot("card", and(inYourGraveyard(permanentCard),
                ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, from = Zone.Battlefield, to = Zone.Graveyard), role = EventRole.After))))),
    )

    // CR 115.1b ("up to two" targets), 400.3
    @Test
    fun scholarOfTheAges() = card(
        name = "Scholar of Ages Past", cost = "{5}{U}{U}", type = "Creature — Human Wizard", pt = "3/3",
        text = "When this creature enters, return up to two target instant and/or sorcery cards from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(entersSelf, move(target("cards"), Zone.Hand),
            targets = listOf(slot("cards", inYourGraveyard(or(instant, sorcery)), min = 0, max = 2))),
    )

    // CR 701.9 (each opponent chooses and exiles), 611.2a (until end of turn)
    @Test
    fun yaroksFenlurker() = card(
        name = "Fenlurker of Yore", cost = "{B}{B}", type = "Creature — Horror", pt = "1/1",
        text = """
            When this creature enters, each opponent exiles a card from their hand.
            {2}{B}: This creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, eachOpponent(
            Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(opponent))), n(1), n(1)), bind = "chosen", chooser = opponent),
            move(Objects.Bound("chosen"), Zone.Exile))),
        activated(manaCost("{2}{B}"), pump(Objects.Self, 1, 1)),
    )
}
