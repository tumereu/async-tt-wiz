package arcanum.parser.sets.soi

import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 16: revealing, sacrificing, searching, a power and toughness that count, and tapping. The test cards are
 * invented (D15).
 */
class SoiChunk16RevealSacrificeSearchTapTest {
    private val found = Objects.Bound("found")
    private val chosen = Objects.Bound("chosen")

    // CR 701.20a, 608.2c: every permanent card type but battle, at most one card
    @Test
    fun urnOfSprouting() = card(
        name = "Urn of Sprouting",
        cost = "{G}",
        type = "Enchantment",
        text = "{1}{G}, Sacrifice this enchantment: Reveal the top four cards of your library. You may put an artifact, creature, enchantment, land, or planeswalker card from among them into your hand. Put the rest into your graveyard.",
    ) parsesTo abilities(
        activated(
            cost(mana("{1}{G}"), sacrificeSelf),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(4), fromTop = true), bind = "seen")),
            Step.Choose(
                Choice.Objects(or(artifact, creature, enchantment, land, ObjectFilter.Type(CardType.Planeswalker)), n(0), n(1), from = Objects.Bound("seen")),
                bind = "chosen", chooser = Players.You),
            move(chosen, Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), chosen), Zone.Graveyard),
        ),
    )

    // CR 701.21a, 101.4: each opponent chooses among the fliers they control, and all are sacrificed at once
    @Test
    fun shearPinions() = card(
        name = "Shear Pinions",
        cost = "{1}{G}",
        type = "Instant",
        text = "Each opponent sacrifices a creature of their choice with flying.",
    ) parsesTo abilities(
        spell(Step.ForEach(Each.Players(Players.Each(PlayerFilter.Opponent)), "opponent", listOf(
            Step.Choose(
                Choice.Objects(and(creature, kw(Keyword.Flying), ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Bound("opponent")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Bound("opponent")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
        ), together = true)),
    )

    // CR 509.3a: "blocks" is once a combat however many it blocks (Block without perAttacker, which "blocks a creature" has)
    @Test
    fun mirefenGastropod() = card(
        name = "Mirefen Gastropod",
        cost = "{5}{B}",
        type = "Creature — Slug Horror",
        pt = "7/7",
        text = """
            Menace (This creature can't be blocked except by two or more creatures.)
            Whenever this creature attacks or blocks, sacrifice another creature or land.
        """,
    ) parsesTo abilities(
        Keyword.Menace,
        triggered(
            Trigger.On(listOf(EventPattern.Attack(ObjectFilter.Is(Objects.Self)),
                EventPattern.Block(ObjectFilter.Is(Objects.Self), ObjectFilter.Any, perAttacker = false))),
            Step.Choose(Choice.Objects(and(another, or(creature, land), you), n(1), n(1)), bind = "sacrificed", chooser = Players.You),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
        ),
    )

    // CR 118.12a (unless), 305.2 (additional land), 603.2c (one or more: one trigger an event)
    @Test
    fun theQuagmawHorror() = card(
        name = "The Quagmaw Horror",
        cost = "{3}{B}{G}",
        type = "Legendary Creature — Frog Horror",
        pt = "6/6",
        text = """
            Deathtouch
            At the beginning of your upkeep, sacrifice The Quagmaw Horror unless you sacrifice a land.
            You may play an additional land on each of your turns.
            Whenever one or more land cards are put into your graveyard from anywhere, draw a card.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            Step.Pay(cost(sacrificeA(land)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Not(Condition.Did("paid")), sacrificeIt)),
        playerStatic(Mechanic.ExtraLandPlays(1)),
        triggered(Trigger.On(EventPattern.ZoneChange(and(land, cardFilter, ObjectFilter.OwnedBy(PlayerFilter.You)), to = Zone.Graveyard), oneOrMore = true),
            draw(1)),
    )

    // CR 701.23a, 701.20a: of the cards found one is chosen for the hand; the other goes to the graveyard
    @Test
    fun partingOfTheTrails() = card(
        name = "Parting of the Trails",
        cost = "{1}{G}",
        type = "Sorcery",
        text = "Search your library for up to two basic land cards and reveal them. Put one into your hand and the other into your graveyard. Then shuffle.",
    ) parsesTo abilities(
        spell(
            search(basicLand(), max = 2, reveal = true),
            Step.Choose(Choice.Objects(ObjectFilter.Any, n(1), n(1), from = found), bind = "chosen", chooser = Players.You),
            move(chosen, Zone.Hand),
            move(Objects.Except(found, chosen), Zone.Graveyard),
            shuffle,
        ),
    )

    // CR 701.23a, 205.3g, 205.3h
    @Test
    fun unlockTheArsenal() = card(
        name = "Unlock the Arsenal",
        cost = "{1}{W}",
        type = "Sorcery",
        text = "Search your library for an Aura or Equipment card, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(search(or(sub("Aura"), equipment), reveal = true), move(found, Zone.Hand), shuffle),
    )

    // CR 701.23a
    @Test
    fun fallowFieldEffigy() = card(
        name = "Fallow-Field Effigy",
        cost = "{3}",
        type = "Artifact Creature — Scarecrow",
        pt = "1/4",
        text = """
            Defender
            {2}, Sacrifice this creature: Search your library for up to two basic land cards, reveal them, put them into your hand, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Defender,
        activated(cost(mana("{2}"), sacrificeSelf), search(basicLand(), max = 2, reveal = true), move(found, Zone.Hand), shuffle),
    )

    // CR 604.3, 613.4a (a characteristic-defining ability), 701.23a: any land card, not only a basic one
    @Test
    fun wildwoodManyhead() = card(
        name = "Wildwood Manyhead",
        cost = "{4}{G}{G}",
        type = "Creature — Hydra",
        pt = "*/*",
        text = """
            Reach
            Wildwood Manyhead's power and toughness are each equal to the number of lands you control.
            When this creature enters, you may search your library for a land card, put it onto the battlefield tapped, then shuffle.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        static(Mechanic.SetPowerToughness(count(and(land, you)), count(and(land, you))), characteristicDefining = true),
        whenThisEnters(Step.May(listOf(search(land), move(found, Zone.Battlefield, tapped = true), shuffle), Players.You)),
    )

    // CR 602.1a: tapping and discarding are both the cost
    @Test
    fun dourBailiff() = card(
        name = "Dour Bailiff",
        cost = "{W}",
        type = "Creature — Human Soldier",
        pt = "1/1",
        text = "{T}, Discard a card: Tap target creature.",
    ) parsesTo abilities(
        activated(cost(tap, discardACard), tapIt(target("creature")), targets = listOf(slot("creature", creature))),
    )
}
