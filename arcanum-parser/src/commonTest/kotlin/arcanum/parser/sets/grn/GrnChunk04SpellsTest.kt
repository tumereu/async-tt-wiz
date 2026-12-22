package arcanum.parser.sets.grn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** GRN chunk 04: instants and sorceries: one creature card of each of three mana values returned, keywords with no duration before an
 * extra turn that loses, a counter that damages the spell's controller, an untap and keywords for the same creatures, a creature dealing
 * damage to itself, opponents' graveyards exiled to cast from, a fight after deathtouch, switched power and toughness. The test cards
 * are invented, with the real cards' oracle text. */
class GrnChunk04SpellsTest {
    private val creatureSlot = slot("creature", creature)

    // CR 608.2c, 608.2d: one creature card of each mana value 1, 2 and 3 in your graveyard is chosen as it resolves (none when there is
    // none of that mana value); "those cards" are the chosen ones, returned together
    @Test
    fun gruesomeMenagerie() = card(
        name = "Grisly Bestiary",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = "Choose a creature card with mana value 1 in your graveyard, then do the same for creature cards with mana value 2 and 3. Return those cards to the battlefield.",
    ) parsesTo abilities(
        spell(
            *(1..3).map { mv ->
                Step.Choose(Choice.Objects(and(inYourGraveyard(creature), manaValue(Comparison.Equal, mv)), n(1), n(1)), bind = "chosen ${mv - 1}",
                    chooser = Players.You)
            }.toTypedArray(),
            move(Objects.Union((0..2).map { Objects.Bound("chosen $it") }), Zone.Battlefield),
        ),
    )

    // CR 611.2a, 611.2c: no duration: indestructible for the rest of the game, for the creatures you control as it resolves; CR 500.7: an
    // extra turn after this one; CR 603.7: the loss is a delayed trigger at that turn's end step only
    @Test
    fun chanceForGlory() = card(
        name = "Last Glory",
        cost = "{1}{R}{W}",
        type = "Instant",
        text = "Creatures you control gain indestructible. Take an extra turn after this one. At the beginning of that turn's end step, you lose the game.",
    ) parsesTo abilities(
        spell(
            doing(Effect.ApplyMechanics(listOf(has(Keyword.Indestructible)), Affected.Objects(Objects.Each(creatureYouControl)), Duration.Indefinitely)),
            doing(Effect.ExtraTurn(Players.You, mark = "that turn")),
            doing(Effect.CreateDelayedTrigger(on(EventPattern.StepBegins(TurnStep.End, PlayerFilter.Any)),
                Instructions(steps = listOf(doing(Effect.LoseGame(Players.You)))), inTurn = "that turn")),
        ),
    )

    // CR 701.6a: counter the target spell; CR 608.2h: its controller (as it last existed on the stack) is dealt the 2 damage; a spell that
    // can't be countered is still a legal target, so the damage is dealt (CR 101.2, 608.2b)
    @Test
    fun ionize() = card(
        name = "Ionic Rebuke",
        cost = "{1}{U}{R}",
        type = "Instant",
        text = "Counter target spell. Ionic Rebuke deals 2 damage to that spell's controller.",
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), damage(2, Recipients(players = Players.ControllerOf(target("spell")))),
            targets = listOf(slot("spell", spellFilter))),
    )

    // CR 611.2c: "they" are the creatures untapped: the creatures you control as it resolves gain the keywords until end of turn
    @Test
    fun joinShields() = card(
        name = "Linked Shields",
        cost = "{3}{G}{W}",
        type = "Instant",
        text = "Untap all creatures you control. They gain hexproof and indestructible until end of turn. (They can't be the targets of spells or abilities your opponents control. Damage and effects that say \"destroy\" don't destroy them.)",
    ) parsesTo abilities(
        spell(untapIt(Objects.Each(creatureYouControl)), gains(Objects.Each(creatureYouControl), Keyword.Hexproof, Keyword.Indestructible)),
    )

    // CR 120.3: the target creature is both the source and the recipient; CR 608.2h: its power as the spell resolves
    @Test
    fun justiceStrike() = card(
        name = "Verdict Strike",
        cost = "{R}{W}",
        type = "Instant",
        text = "Target creature deals damage to itself equal to its power.",
    ) parsesTo abilities(
        spell(damage(power(target("creature")), toObjects(target("creature")), source = target("creature")), targets = listOf(creatureSlot)),
    )

    // CR 404.1: every card in each opponent's graveyard; CR 601.2a, 609.4b: those you may cast this turn, with mana of any type (a land
    // among them can't be cast, CR 305.9); CR 603.7c: the delayed trigger returns the ones still exiled, each to its owner's graveyard; its
    // "if" is an intervening one (CR 603.4)
    @Test
    fun mnemonicBetrayal() = card(
        name = "Memory Treachery",
        cost = "{1}{U}{B}",
        type = "Sorcery",
        text = """
            Exile all opponents' graveyards. You may cast spells from among those cards this turn, and mana of any type can be spent to cast them. At the beginning of the next end step, if any of those cards remain exiled, return them to their owners' graveyards.
            Exile Memory Treachery.
        """,
    ) parsesTo abilities(
        spell(
            move(Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.Opponent))), Zone.Exile, postBind = "exiled"),
            doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, manaAsAnyColor = true, holder = PlayerFilter.You)),
                Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn)),
            doing(Effect.CreateDelayedTrigger(on(EventPattern.StepBegins(TurnStep.End, PlayerFilter.Any)), Instructions(steps = listOf(
                move(Objects.Each(and(ObjectFilter.Is(Objects.Bound("exiled")), inZone(Zone.Exile))), Zone.Graveyard))),
                interveningIf = Condition.Exists(and(ObjectFilter.Is(Objects.Bound("exiled")), inZone(Zone.Exile)), atLeast = 1))),
            move(Objects.Self, Zone.Exile),
        ),
    )

    // CR 611.2c: deathtouch for the creatures you control as it resolves; then the fight (CR 701.14a), each target a creature on its side
    @Test
    fun undercityUprising() = card(
        name = "Gutter Uprising",
        cost = "{2}{B}{G}",
        type = "Sorcery",
        text = "Creatures you control gain deathtouch until end of turn. Then target creature you control fights target creature you don't control. (Each deals damage equal to its power to the other.)",
    ) parsesTo abilities(
        spell(gains(Objects.Each(creatureYouControl), Keyword.Deathtouch), doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl),
                slot("second creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
    )

    // Invert: CR 613.4d, layer 7d: each of up to two targets has its power and toughness switched until end of turn. Invent: CR 701.23a:
    // up to one instant card and up to one sorcery card, revealed, put into your hand, then the shuffle
    @Test
    fun invertInvent() = cardFaces(
        Layout.Split,
        card(
            name = "Upend",
            cost = "{U/R}",
            type = "Instant",
            text = "Switch the power and toughness of each of up to two target creatures until end of turn.",
        ) to abilities(
            spell(untilEndOfTurn(target("creatures"), Mechanic.SwitchPowerToughness), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        ),
        card(
            name = "Devise",
            cost = "{4}{U}{R}",
            type = "Instant",
            text = "Search your library for an instant card and/or a sorcery card, reveal them, put them into your hand, then shuffle.",
        ) to abilities(
            spell(search(instant), search(sorcery, bind = "found2"),
                doing(Effect.Reveal(Objects.Union(listOf(Objects.Bound("found"), Objects.Bound("found2"))))),
                move(Objects.Union(listOf(Objects.Bound("found"), Objects.Bound("found2"))), Zone.Hand, postBind = "moved"),
                shuffle),
        ),
    )
}
