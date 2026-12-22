package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The THB Scry cards (chunk 03). The invented names carry the oracle text of the real cards. */
class ThbChunk03ScryTest {
    private val scry2 = scry(2)
    private val sacrificeThisAnyTimeScry2 = { cost: String ->
        activated(cost(mana(cost), sacrificeSelf), scry2)
    }

    // CR 615.1: all combat damage but that of sources that match either wording; CR 303.4: an enchanted creature has an Aura attached
    @Test
    fun inspireWonder() = card(
        name = "Inspire Wonder",
        cost = "{3}{G}",
        type = "Instant",
        text = "Prevent all combat damage that would be dealt this turn except combat damage that would be dealt by enchanted creatures and enchantment creatures. Scry 2.",
    ) parsesTo abilities(
        spell(
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(
                not(or(and(ObjectFilter.Attached(attachments = sub("Aura")), creature), and(enchantment, creature))), RecipientFilter(), combat = true))),
                null, Duration.EndOfTurn)),
            scry2,
        ),
    )

    // CR 714.2 (a chapter ability), CR 603.7b (a delayed trigger for this turn; only the turn's first cast of that name), CR 607.2d (the name
    // chosen by chapter II)
    @Test
    fun prophecyOfNames() = card(
        name = "Prophecy of Names",
        cost = "{1}{U}",
        type = "Enchantment — Saga",
        text = """
            (As this Saga enters and after your draw step, add a lore counter. Sacrifice after IV.)
            I — Scry 2.
            II — Choose a card name.
            III — When you cast a spell with the chosen name for the first time this turn, draw two cards.
            IV — Look at the top card of each player's library.
        """,
    ) parsesTo abilities(
        chapter(1, scry2),
        chapter(2, Step.Choose(Choice.CardName(ObjectFilter.Any), bind = "name", remember = true, chooser = Players.You)),
        chapter(3, doing(Effect.CreateDelayedTrigger(
            Trigger.On(listOf(EventPattern.Cast(and(spellFilter, ObjectFilter.RememberedName("name")), PlayerFilter.You)), nthThisTurn = 1),
            Instructions(steps = listOf(draw(2))), duration = Duration.EndOfTurn))),
        chapter(4, doing(Effect.LookAt(Objects.LibraryCards(Players.Each(PlayerFilter.Any), n(1), fromTop = true), Players.You))),
    )

    // CR 603.2 (the first spell you cast that turn), CR 102.2 (any turn that isn't yours is an opponent's)
    // reaudit2: "during an opponent's turn": the active player is an opponent, not merely "not your turn" (CR 800.4j, 102.3)
    @Test
    fun mischievousKitten() = card(
        name = "Mischievous Kitten",
        cost = "{U}{R}",
        type = "Enchantment Creature — Chimera",
        pt = "2/2",
        text = """
            Flying
            Whenever you cast your first spell during each opponent's turn, this creature deals 1 damage to each opponent. Scry 1.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Ability.Triggered(Trigger.On(listOf(EventPattern.Cast(spellFilter, PlayerFilter.You)), nthThisTurn = 1),
            Instructions(steps = listOf(damage(1, eachOpponent), scry(1))), triggersOnlyIf = Condition.PlayerMatches(Players.Active, PlayerFilter.Opponent)),
    )

    @Test
    fun chainOfRecall() = card(
        name = "Chain of Recall",
        cost = "{U}",
        type = "Instant",
        text = "Target creature gets -4/-0 until end of turn. Scry 2.",
    ) parsesTo abilities(spell(pump(target("creature"), -4, 0), scry2, targets = listOf(slot("creature", creature))))

    @Test
    fun finalHour() = card(
        name = "Final Hour",
        cost = "{2}{R}",
        type = "Instant",
        text = "Final Hour deals 3 damage to any target. Scry 1.",
    ) parsesTo abilities(spell(damage(3, toAny), scry(1), targets = listOf(anyTarget)))

    @Test
    fun recallDrain() = card(
        name = "Recall Drain",
        cost = "{2}{U}{U}",
        type = "Instant",
        text = "Counter target spell. Scry 2.",
    ) parsesTo abilities(spell(doing(Effect.Counter(target("spell"))), scry2, targets = listOf(slot("spell", spellFilter))))

    // CR 702.36 (flash); CR 602.5, 118.8 (a sacrifice cost); the second ability may be activated any time (CR 602.5d)
    @Test
    fun portentOfTheDead() = card(
        name = "Portent of the Dead",
        cost = "{B}",
        type = "Enchantment",
        text = """
            Flash
            When this enchantment enters, return target creature card from your graveyard to your hand.
            {2}{B}, Sacrifice this enchantment: Scry 2.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(creature)))),
        sacrificeThisAnyTimeScry2("{2}{B}"),
    )

    @Test
    fun portentOfTheForge() = card(
        name = "Portent of the Forge",
        cost = "{1}{R}",
        type = "Enchantment",
        text = """
            Flash
            When this enchantment enters, it deals 2 damage to any target.
            {2}{R}, Sacrifice this enchantment: Scry 2.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, damage(2, toAny), targets = listOf(anyTarget)),
        sacrificeThisAnyTimeScry2("{2}{R}"),
    )

    // CR 701.23 (search), 614.1c; "you may" is the player's choice
    @Test
    fun portentOfTheWild() = card(
        name = "Portent of the Wild",
        cost = "{2}{G}",
        type = "Enchantment",
        text = """
            Flash
            When this enchantment enters, you may search your library for a basic land card, put it onto the battlefield tapped, then shuffle.
            {2}{G}, Sacrifice this enchantment: Scry 2.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, Step.May(listOf(search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle), player = Players.You)),
        sacrificeThisAnyTimeScry2("{2}{G}"),
    )

    // CR 701.22 (scry), CR 121.1 (draw); the reminder text in the second ability is not an ability
    @Test
    fun portentOfTheTide() = card(
        name = "Portent of the Tide",
        cost = "{1}{U}",
        type = "Enchantment",
        text = """
            Flash (You may cast this spell any time you could cast an instant.)
            When this enchantment enters, scry 2, then draw a card.
            {2}{U}, Sacrifice this enchantment: Scry 2. (Look at the top two cards of your library, then put any number of them on the bottom and the rest on top in any order.)
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, scry2, draw(1)),
        sacrificeThisAnyTimeScry2("{2}{U}"),
    )

    @Test
    fun portentOfTheDawn() = card(
        name = "Portent of the Dawn",
        cost = "{2}{W}",
        type = "Enchantment",
        text = """
            Flash
            When this enchantment enters, create two 1/1 white Human Soldier creature tokens and you gain 2 life.
            {2}{W}, Sacrifice this enchantment: Scry 2.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        triggered(entersSelf, create(creatureToken("Human Soldier", listOf(Color.White), 1, 1), n(2)), gainLife(2)),
        sacrificeThisAnyTimeScry2("{2}{W}"),
    )

    // CR 613.1b: control until end of turn; untapped; haste
    @Test
    fun portentOfTreachery() = card(
        name = "Portent of Treachery",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)",
    ) parsesTo abilities(
        spell(
            untilEndOfTurn(Objects.Target("creature"), Mechanic.ControlledBy(Players.You)),
            Step.Do(Effect.Untap(Objects.Target("creature"))),
            gains(Objects.Target("creature"), Keyword.Haste),
            scry(1),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 701.22: a scry ability as an activated ability (any time)
    @Test
    fun witnessOfTheMorrow() = card(
        name = "Witness of the Morrow",
        cost = "{4}{U}",
        type = "Enchantment Creature — Sphinx",
        pt = "3/4",
        text = """
            Flying
            {3}{U}: Scry 1.
        """,
    ) parsesTo abilities(Keyword.Flying, activated(manaCost("{3}{U}"), scry(1)))
}
