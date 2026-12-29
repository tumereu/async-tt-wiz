package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/** The THB Mill cards (chunk 05). The invented names carry the oracle text of the real cards. */
class ThbChunk05MillTest {
    private val eachPlayer = Players.Each(PlayerFilter.Any)

    // CR 701.17a (mill), 121.1 (draw), 606.4 (loyalty), 613.1b (control), 115.1 (target opponent)
    @Test
    fun eshiokCarverOfDreads() = card(
        name = "Eshiok, Carver of Dreads",
        cost = "{4}{U}{B}",
        type = "Legendary Planeswalker — Ashiok",
        loyalty = "4",
        text = """
            [+2]: Draw a card. Each player mills two cards.
            [−5]: Put target creature card from a graveyard onto the battlefield under your control.
            [−11]: Gain control of all creatures target opponent controls.
        """,
    ) parsesTo abilities(
        loyalty(2, draw(1), mill(2, eachPlayer)),
        loyalty(-5, move(target("card"), Zone.Battlefield, controller = Players.You),
            targets = listOf(slot("card", and(creature, inZone(Zone.Graveyard))))),
        loyalty(-11, Step.Do(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)),
            Affected.Objects(Objects.Each(and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("opponent")))))), Duration.Indefinitely)),
            targets = listOf(targetOpponent)),
    )

    // CR 701.17a, 603.7 (then), 603.5 (may)
    @Test
    fun cultistOfAffliction() = card(
        name = "Cultist of Affliction",
        cost = "{2}{B}{G}",
        type = "Creature — Human Cleric",
        pt = "2/3",
        text = "When this creature enters, mill two cards, then you may return a permanent card from your graveyard to your hand.",
    ) parsesTo abilities(
        whenThisEnters(mill(2),
            Step.Choose(Choice.Objects(inYourGraveyard(permanentCard), min = n(0), max = n(1)), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 701.17c (cards put into a graveyard from a library), 603.2c (once per event), 509.1 (can't be blocked)
    @Test
    fun devourerOfRecollection() = card(
        name = "Devourer of Recollection",
        cost = "{U}{B}",
        type = "Creature — Nightmare",
        pt = "2/1",
        text = """
            Whenever one or more cards are put into your graveyard from your library, this creature gets +1/+1 until end of turn and can't be blocked this turn.
            {1}{U}{B}: Mill a card.
        """,
    ) parsesTo abilities(
        Ability.Triggered(Trigger.On(EventPattern.ZoneChange(and(cardFilter, ObjectFilter.OwnedBy(PlayerFilter.You)), from = Zone.Library, to = Zone.Graveyard),
            oneOrMore = true), Instructions(steps = listOf(untilEndOfTurn(Objects.Self, pt(1, 1), Mechanic.CantBeBlocked)))),
        activated(cost(mana("{1}{U}{B}")), mill(1)),
    )

    // CR 121.1, 118.2 (life loss), 701.17a, 608.2c (sequence)
    @Test
    fun ritesOfBurial() = card(
        name = "Rites of Burial",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "You draw two cards, lose 2 life, then mill two cards.",
    ) parsesTo abilities(
        spell(draw(2), loseLife(2), mill(2)),
    )

    // CR 603.2 (beginning of combat), 701.17a
    @Test
    fun mindwreckHarpy() = card(
        name = "Mindwreck Harpy",
        cost = "{3}{B}",
        type = "Enchantment Creature — Harpy",
        pt = "3/2",
        text = """
            Flying
            At the beginning of combat on your turn, each player mills three cards.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(beginningOfCombatOnYourTurn, mill(3, eachPlayer)),
    )

    // CR 603.2 (a land card put into a graveyard from anywhere), 119.1 (gain life), 701.17a
    @Test
    fun graveyardDancer() = card(
        name = "Graveyard Dancer",
        cost = "{1}{G}",
        type = "Enchantment Creature — Satyr Druid",
        pt = "2/2",
        text = """
            Whenever a land card is put into your graveyard from anywhere, you gain 1 life.
            {2}{G}: Mill a card. (Put the top card of your library into your graveyard.)
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(and(land, cardFilter, ObjectFilter.OwnedBy(PlayerFilter.You)), to = Zone.Graveyard)), gainLife(1)),
        activated(cost(mana("{2}{G}")), mill(1)),
    )

    // CR 701.17a, 603.2, 102.2 (each opponent)
    @Test
    fun sphinxMindwrecker() = card(
        name = "Sphinx Mindwrecker",
        cost = "{5}{U}{U}",
        type = "Creature — Sphinx",
        pt = "6/6",
        text = """
            Flying
            When this creature enters, each opponent mills ten cards.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        whenThisEnters(mill(10, Players.Each(PlayerFilter.Opponent))),
    )

    // CR 714.2 (chapters), 701.17a, 701.17 (mill), 406.2 (exile), 119.1 (life), 400.3
    @Test
    fun theLoomingOfTitans() = card(
        name = "The Looming of Titans",
        cost = "{1}{G}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I — Each player mills three cards.
            II — Exile up to two target cards from graveyards. For each creature card exiled this way, you gain 1 life.
            III — Return target creature or land card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        chapter(1, mill(3, eachPlayer)),
        chapter(2, move(target("cards"), Zone.Exile, postBind = "exiled").thisWay(),
            Step.Do(Effect.GainLife(Players.You, Value.Count(Objects.Where(Objects.Bound("exiled"), creature)))),
            targets = listOf(slot("cards", and(cardFilter, inZone(Zone.Graveyard)), min = 0, max = 2))),
        chapter(3, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(or(creature, land))))),
    )

    // CR 603.2, 701.17a, 120.3 (damage dealt), 608.2c (that many)
    @Test
    fun wavecrestMystic() = card(
        name = "Wavecrest Mystic",
        cost = "{1}{U}",
        type = "Creature — Merfolk Wizard",
        pt = "2/1",
        text = "Whenever this creature deals damage, target player mills that many cards.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(), per = DamageOccurrence.Source)),
            Step.Do(Effect.Mill(Players.Target("player"), Value.EventAmount)), targets = listOf(targetPlayer)),
    )

    // CR 714.2, 701.17a, 701.13 (exile), 111.1 (token), 608.2c (then, if you do)
    // CR 107.3i, 608.2h: one X, counted once: what it counts is named before the first instruction with it
    @Test
    fun callOfTheGrave() = card(
        name = "Call of the Grave",
        cost = "{2}{B}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
            I, II — Mill three cards. Then you may exile a creature or enchantment card from your graveyard. If you do, create a 2/2 black Zombie creature token.
            III — You gain X life and scry X, where X is the number of Zombies you control.
        """,
    ) parsesTo abilities(
        chapters(listOf(1, 2), mill(3),
            Step.Pay(cost(CostPart.Exile(CostObjects.Choose(or(creature, enchantment), count = n(1)), from = Zone.Graveyard)), emptyList(), Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), create(creatureToken("Zombie", listOf(Color.Black), 2, 2)))),
        chapter(3, Step.Bind(Objects.Each(and(sub("Zombie"), you)), "counted"),
            Step.Do(Effect.GainLife(Players.You, Value.Count(Objects.Bound("counted")))), Step.Do(Effect.Scry(Players.You, Value.Count(Objects.Bound("counted"))))),
    )
}
