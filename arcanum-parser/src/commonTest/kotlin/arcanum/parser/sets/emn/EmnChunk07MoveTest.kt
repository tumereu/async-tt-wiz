package arcanum.parser.sets.emn

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Eldritch Moon chunk 07: cards and spells moved between zones, and two halves of meld pairs. */
class EmnChunk07MoveTest {
    private fun youMay(step: Step): Step = Step.May(listOf(step), Players.You)

    // CR 601.2i, 603.2 (triggers as it is cast), 713.1a (the other half names the pair), 101.2 (the melded permanent's prohibition)
    @Test
    fun brunhildOfTheWaningLight() = cardFaces(Layout.Meld("Gerda, the Riven Edge"),
        card(
            name = "Brunhild of the Waning Light",
            cost = "{5}{W}{W}",
            type = "Legendary Creature — Angel Horror",
            pt = "5/7",
            text = """
                When you cast this spell, you may return target Angel or Human creature card from your graveyard to the battlefield.
                Flying, vigilance
                (Melds with Gerda, the Riven Edge.)
            """,
        ) to abilities(
            triggered(youCast(ObjectFilter.Is(Objects.Self)), youMay(move(target("card"), Zone.Battlefield)),
                targets = listOf(slot("card", inYourGraveyard(or(sub("Angel"), sub("Human")), creature)))),
            Keyword.Flying,
            Keyword.Vigilance,
        ),
        card(
            name = "Briseida, Voice of the Deep",
            cost = null,
            type = "Legendary Creature — Eldrazi Angel",
            pt = "9/10",
            text = """
                Flying, first strike, vigilance, lifelink
                Your opponents can't cast spells with mana value 3 or less.
            """,
        ) to abilities(
            Keyword.Flying,
            Keyword.FirstStrike,
            Keyword.Vigilance,
            Keyword.Lifelink,
            playerStatic(Mechanic.CantCast(and(spellFilter, manaValue(Comparison.AtMost, 3))), players = Players.Each(PlayerFilter.Opponent)),
        ),
    )

    // CR 400.3, 608.2c (in the order written)
    @Test
    fun haulBeneath() = card(
        name = "Haul Beneath",
        cost = "{2}{U}",
        type = "Sorcery",
        text = """
            Return target creature to its owner's hand.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand), draw(1), targets = listOf(slot("creature", creature))),
    )

    // CR 603.6a, 205.3g, 205.3h (Equipment and Aura cards)
    @Test
    fun steelboundRaider() = card(
        name = "Steelbound Raider",
        cost = "{2}{W}",
        type = "Creature — Human Warrior",
        pt = "3/2",
        text = "When this creature enters, you may return target Aura or Equipment card from your graveyard to your hand.",
    ) parsesTo abilities(
        triggered(entersSelf, youMay(move(target("card"), Zone.Hand)), targets = listOf(slot("card", inYourGraveyard(or(sub("Aura"), equipment))))),
    )

    // CR 603.7a (the next end step, whoever's turn it is), 122.6 (enters with the counter)
    @Test
    fun windingRoadBack() = card(
        name = "Winding Road Back",
        cost = "{1}{W}",
        type = "Instant",
        text = "Exile target creature. At the beginning of the next end step, return that card to the battlefield under its owner's control with a +1/+1 counter on it.",
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Exile, postBind = "exiled"),
            delayed(stepBegins(TurnStep.End, PlayerFilter.Any),
                doing(Effect.Move(Objects.Bound("exiled"),
                    Destination(Zone.Battlefield, controller = Players.OwnerOf(Objects.Bound("exiled")), counters = listOf(CountersToPut(p1p1, n(1)))),
                    postBind = "returned"))),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 713.1a, 611.2c (the creatures controlled as it resolves), 702.111b
    @Test
    fun gleanersAtMidnight() = cardFaces(Layout.Meld("Vault Mice"),
        card(
            name = "Gleaners at Midnight",
            cost = "{4}{B}",
            type = "Creature — Human Rogue",
            pt = "3/3",
            text = """
                When this creature enters, you may return target creature card with mana value 3 or less from your graveyard to your hand.
                (Melds with Vault Mice.)
            """,
        ) to abilities(
            triggered(entersSelf, youMay(move(target("card"), Zone.Hand)),
                targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 3))))),
        ),
        card(
            name = "Skittering Throng",
            cost = null,
            type = "Creature — Eldrazi Horror",
            pt = "5/6",
            text = """
                Haste
                Menace (This creature can't be blocked except by two or more creatures.)
                When this creature enters, other creatures you control get +1/+0 and gain menace until end of turn.
            """,
        ) to abilities(
            Keyword.Haste,
            Keyword.Menace,
            triggered(entersSelf, pump(Objects.Each(and(another, creature, you)), 1, 0, has(Keyword.Menace))),
        ),
    )

    // CR 603.2 (each opponent's own first spell of the turn), 608.2g (cast while the ability resolves), 118.9
    @Test
    fun dreamersExpanse() = card(
        name = "Dreamer's Expanse",
        cost = "{5}{U}{U}",
        type = "Enchantment",
        text = "Whenever an opponent casts their first spell each turn, that player exiles the top card of their library. If it's a nonland card, you may cast it without paying its mana cost.",
    ) parsesTo abilities(
        triggered(Trigger.On(listOf(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.Opponent)), nthThisTurn = 1),
            doing(Effect.Move(Objects.LibraryCards(Players.EventPlayer, n(1), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
            ifThen(Condition.ObjectMatches(Objects.Bound("exiled"), nonland),
                youMay(doing(Effect.Cast(Objects.Bound("exiled"), how = PlayKind.Cast, withoutPaying = true, caster = Players.You))))),
    )

    // CR 115.1, 115.6 (two targets, each optional), 608.2c, 608.2n
    @Test
    fun tattersOfReason() = card(
        name = "Tatters of Reason",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Return up to one target instant card and up to one target sorcery card from your graveyard to your hand, then discard a card. Exile Tatters of Reason.",
    ) parsesTo abilities(
        spell(
            move(Objects.Union(listOf(target("instant card"), target("sorcery card"))), Zone.Hand),
            discard(1),
            move(Objects.Self, Zone.Exile),
            targets = listOf(
                slot("instant card", inYourGraveyard(instant), min = 0),
                slot("sorcery card", inYourGraveyard(sorcery), min = 0),
            ),
        ),
    )

    // CR 607.2a (the card exiled by the first ability only), 603.10a, 118.9
    @Test
    fun spellSwallower() {
        val exiledCard = Objects.Remembered("exiled")
        card(
            name = "Spell Swallower",
            cost = "{1}{W}{U}",
            type = "Creature — Spirit",
            pt = "2/3",
            text = """
                Flash
                Flying
                When this creature enters, exile target spell with mana value 4 or less.
                When this creature leaves the battlefield, the exiled card's owner may cast that card without paying its mana cost.
            """,
        ) parsesTo abilities(
            Keyword.Flash,
            Keyword.Flying,
            triggered(entersSelf,
                move(target("spell"), Zone.Exile, postBind = "exiled"),
                doing(Effect.Remember("exiled", Objects.Bound("exiled"))),
                targets = listOf(slot("spell", and(spellFilter, manaValue(Comparison.AtMost, 4))))),
            triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield)),
                Step.May(listOf(doing(Effect.Cast(exiledCard, how = PlayKind.Cast, withoutPaying = true, caster = Players.OwnerOf(exiledCard)))),
                    player = Players.OwnerOf(exiledCard))),
        )
    }

    // CR 400.3, 110.5b (they enter tapped)
    @Test
    fun verdantRestoration() = card(
        name = "Verdant Restoration",
        cost = "{3}{G}",
        type = "Sorcery",
        text = "Return all land cards from your graveyard to the battlefield tapped.",
    ) parsesTo abilities(
        spell(move(Objects.Each(inYourGraveyard(land)), Zone.Battlefield, tapped = true)),
    )

    // CR 115.1, 109.1 (a spell on the Stack or a creature on the battlefield), 400.3
    @Test
    fun unmakeTheMoment() = card(
        name = "Unmake the Moment",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return target spell or creature to its owner's hand.",
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Hand), targets = listOf(slot("permanent", or(spellFilter, creature)))),
    )
}
