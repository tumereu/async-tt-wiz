package arcanum.parser.sets.hou

import arcanum.api.Choice
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import kotlin.test.Test

/**
 * HOU chunk 03, aftermath: the invented names carry the oracle text of Grind // Dust, Leave // Chance, Reason // Believe, Refuse //
 * Cooperate, Struggle // Survive, Appeal // Authority, Claim // Fame, Consign // Oblivion, Driven // Despair and Farm // Market. Each second
 * half is cast only from a graveyard and exiled as it leaves the Stack (CR 702.127a); the halves are read as the faces of a split card
 * (CR 709.1).
 */
class HouChunk03AftermathTest {
    private val aftermath = "Aftermath (Cast this spell only from your graveyard. Then exile it.)"

    // CR 122.1, 115.2: a -1/-1 counter on each of up to two targets; CR 115.1, 115.6: any number of targets with -1/-1 counters, none too
    // (checked again as the spell resolves, CR 608.2b)
    @Test
    fun grateSettleDust() = cardFaces(
        Layout.Split,
        card(name = "Grate", cost = "{1}{B}", type = "Sorcery", text = "Put a -1/-1 counter on each of up to two target creatures.") to abilities(
            spell(counters(target("creatures"), kind = m1m1), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
        ),
        card(
            name = "Settle Dust", cost = "{3}{W}", type = "Sorcery",
            text = """
                $aftermath
                Exile any number of target creatures that have -1/-1 counters on them.
            """,
        ) to abilities(
            Keyword.Aftermath,
            spell(move(target("creatures"), Zone.Exile, postBind = "exiled"),
                targets = listOf(slot("creatures", and(creature, ObjectFilter.HasCounter(m1m1, atLeast = 1)), min = 0, max = null))),
        ),
    )

    // CR 115.1, 115.6: any number of permanents you own, whoever controls them, each returned to its owner's hand (CR 108.3, 400.3);
    // CR 701.9a, 608.2c: "that many" is the number of cards discarded
    @Test
    fun takeLeaveFairChance() = cardFaces(
        Layout.Split,
        card(name = "Take Leave", cost = "{1}{W}", type = "Instant", text = "Return any number of target permanents you own to your hand.") to abilities(
            spell(move(target("own"), Zone.Hand), targets = listOf(slot("own", and(permanentFilter, ObjectFilter.OwnedBy(PlayerFilter.You)), min = 0, max = null))),
        ),
        card(
            name = "Fair Chance", cost = "{3}{R}", type = "Sorcery",
            text = """
                $aftermath
                Discard any number of cards, then draw that many cards.
            """,
        ) to abilities(
            Keyword.Aftermath,
            spell(
                Step.Choose(Choice.Objects(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You))), n(0), null), bind = "chosen",
                    chooser = Players.You),
                doing(Effect.Discard(Players.You, n(1), ObjectFilter.Any, objects = Objects.Bound("chosen"), postBind = "discarded")),
                doing(Effect.Draw(Players.You, Value.Count(Objects.Bound("discarded")))),
            ),
        ),
    )

    // CR 701.22a (scry); CR 608.2c: "If you don't" covers a card that isn't a creature card as well as a creature card not put onto the
    // battlefield, so the card looked at goes into the hand unless it was put onto the battlefield
    @Test
    fun ponderReasonHaveFaith() = cardFaces(
        Layout.Split,
        card(name = "Ponder Reason", cost = "{U}", type = "Sorcery", text = "Scry 3.") to abilities(spell(scry(3))),
        card(
            name = "Have Faith", cost = "{4}{G}", type = "Sorcery",
            text = """
                $aftermath
                Look at the top card of your library. You may put it onto the battlefield if it's a creature card. If you don't, put it into your hand.
            """,
        ) to abilities(
            Keyword.Aftermath,
            spell(
                doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true), Players.You, bind = "seen")),
                ifThen(Condition.ObjectMatches(Objects.Bound("seen"), creature),
                    Step.Pay(steps = listOf(move(Objects.Bound("seen"), Zone.Battlefield)), payer = Players.You, bind = "put")),
                ifThen(Condition.Not(Condition.Did("put")), move(Objects.Bound("seen"), Zone.Hand)),
            ),
        ),
    )

    // CR 115.1, 608.2h: the target spell's controller is dealt damage equal to its mana value as Retort resolves (CR 202.3e: X included on the
    // Stack); CR 707.10, 707.10c: the copy keeps the targets unless new ones are chosen
    @Test
    fun retortCollude() = cardFaces(
        Layout.Split,
        card(
            name = "Retort", cost = "{3}{R}", type = "Instant",
            text = "Retort deals damage to target spell's controller equal to that spell's mana value.",
        ) to abilities(
            spell(damage(Value.Of(NumericProperty.ManaValue, target("spell"), Combine.Single), Recipients(players = Players.ControllerOf(target("spell")))),
                targets = listOf(slot("spell", spellFilter))),
        ),
        card(
            name = "Collude", cost = "{2}{U}", type = "Instant",
            text = """
                $aftermath
                Copy target instant or sorcery spell. You may choose new targets for the copy.
            """,
        ) to abilities(
            Keyword.Aftermath,
            spell(doing(Effect.CopySpell(target("spell"), controller = Players.You, newTargets = true)),
                targets = listOf(slot("spell", and(or(instant, sorcery), spellFilter)))),
        ),
    )

    // CR 120.3 (damage equal to the number of lands you control as it resolves, CR 608.2h); CR 400.3, 701.24a, 701.24d: every card in every
    // graveyard into its owner's library, then each player shuffles, even an empty set
    @Test
    fun strainScrapeBy() = cardFaces(
        Layout.Split,
        card(
            name = "Strain", cost = "{2}{R}", type = "Instant",
            text = "Strain deals damage to target creature equal to the number of lands you control.",
        ) to abilities(
            spell(damage(count(and(land, you)), toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
        ),
        card(
            name = "Scrape By", cost = "{1}{G}", type = "Sorcery",
            text = """
                $aftermath
                Each player shuffles their graveyard into their library.
            """,
        ) to abilities(
            Keyword.Aftermath,
            spell(move(Objects.Each(inZone(Zone.Graveyard)), Zone.Library), doing(Effect.Shuffle(Players.Each(PlayerFilter.Any)))),
        ),
    )

    // CR 702.19 (trample), 611.2a; CR 107.3a, 608.2h: X is the number of creatures you control; CR 115.1, 115.6 (up to two targets), 701.26a
    // (tap); CR 611.2c: only creatures you control as Mandate resolves gain vigilance (CR 702.20a)
    @Test
    fun pleadMandate() = cardFaces(
        Layout.Split,
        card(
            name = "Plead", cost = "{G}", type = "Sorcery",
            text = "Until end of turn, target creature gains trample and gets +X/+X, where X is the number of creatures you control.",
        ) to abilities(
            run {
                val x = count(creatureYouControl)
                spell(untilEndOfTurn(target("creature"), has(Keyword.Trample), Mechanic.ModifyPowerToughness(x, x)), targets = listOf(slot("creature", creature)))
            },
        ),
        card(
            name = "Mandate", cost = "{1}{W}", type = "Sorcery",
            text = """
                $aftermath
                Tap up to two target creatures your opponents control. Creatures you control gain vigilance until end of turn.
            """,
        ) to abilities(
            Keyword.Aftermath,
            spell(tapIt(target("creatures")), gains(Objects.Each(creatureYouControl), Keyword.Vigilance),
                targets = listOf(slot("creatures", creatureOpponentControls, min = 0, max = 2))),
        ),
    )

    // CR 202.3, 400.7: a creature card with mana value 2 or less from your graveyard; CR 611.2a, 702.10a: +2/+0 and haste until end of turn
    @Test
    fun stakeRenown() = cardFaces(
        Layout.Split,
        card(
            name = "Stake", cost = "{B}", type = "Sorcery",
            text = "Return target creature card with mana value 2 or less from your graveyard to the battlefield.",
        ) to abilities(
            spell(move(target("card"), Zone.Battlefield),
                targets = listOf(slot("card", and(creature, manaValue(Comparison.AtMost, 2), inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))))),
        ),
        card(
            name = "Renown", cost = "{1}{R}", type = "Sorcery",
            text = """
                $aftermath
                Target creature gets +2/+0 and gains haste until end of turn.
            """,
        ) to abilities(
            Keyword.Aftermath,
            spell(pump(target("creature"), 2, 0, has(Keyword.Haste)), targets = listOf(slot("creature", creature))),
        ),
    )

    // CR 400.3: to its owner's hand; CR 701.9b: the target opponent chooses the two cards they discard
    @Test
    fun sendPackingForgottenPast() = cardFaces(
        Layout.Split,
        card(name = "Send Packing", cost = "{1}{U}", type = "Instant", text = "Return target nonland permanent to its owner's hand.") to abilities(
            spell(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
        ),
        card(
            name = "Forgotten Past", cost = "{4}{B}", type = "Sorcery",
            text = """
                $aftermath
                Target opponent discards two cards.
            """,
        ) to abilities(
            Keyword.Aftermath,
            spell(discard(2, Players.Target("opponent")), targets = listOf(targetOpponent)),
        ),
    )

    // CR 611.2c: the creatures you control as the spell resolves gain the keyword and the triggered ability until end of turn (CR 702.19,
    // 702.111a menace); CR 510.2, 603.2: "that player" is the player the creature dealt combat damage to (CR 701.9b: they choose the card)
    @Test
    fun spurredDismay() = cardFaces(
        Layout.Split,
        card(
            name = "Spurred", cost = "{1}{G}", type = "Sorcery",
            text = "Until end of turn, creatures you control gain trample and \"Whenever this creature deals combat damage to a player, draw a card.\"",
        ) to abilities(
            spell(gains(Objects.Each(creatureYouControl), Keyword.Trample, triggered(combatDamageToAPlayer, draw(1)))),
        ),
        card(
            name = "Dismay", cost = "{1}{B}", type = "Sorcery",
            text = """
                $aftermath
                Until end of turn, creatures you control gain menace and "Whenever this creature deals combat damage to a player, that player discards a card."
            """,
        ) to abilities(
            Keyword.Aftermath,
            spell(gains(Objects.Each(creatureYouControl), Keyword.Menace, triggered(combatDamageToAPlayer, discard(1, Players.EventPlayer)))),
        ),
    )

    // CR 506.4, 508.1, 509.1: an attacking or blocking creature; CR 121.1, 701.9a: draw two, then discard two
    @Test
    fun tilledRowsBazaarDay() = cardFaces(
        Layout.Split,
        card(name = "Tilled Rows", cost = "{2}{W}", type = "Instant", text = "Destroy target attacking or blocking creature.") to abilities(
            spell(destroy(target("creature")), targets = listOf(slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature)))),
        ),
        card(
            name = "Bazaar Day", cost = "{2}{U}", type = "Sorcery",
            text = """
                $aftermath
                Draw two cards, then discard two cards.
            """,
        ) to abilities(
            Keyword.Aftermath,
            spell(draw(2), discard(2)),
        ),
    )
}
