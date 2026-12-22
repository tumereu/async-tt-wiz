package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** MH1 chunk 06b: a bounce whose creature's controller may pay to copy it, a reveal keeping any number of snow permanent cards, X cards at
 * random back to hand, tokens sacrificed at your next upkeep, a search bounded by this creature's power, casting from the graveyard once each
 * turn with exile instead, and a token followed by life loss counted from Spiders. Invented names, the real oracle text. */
class Mh1Chunk06bPaymentsRevealsAndGraveyardCastsTest {

    private val thatCreaturesController = Players.ControllerOf(target("creature"))
    /** A permanent spell: a spell of a permanent type, never a land (CR 110.4b, 305.9). */
    private val permanentSpell = or(artifact, ObjectFilter.Type(CardType.Battle), creature, enchantment, ObjectFilter.Type(CardType.Planeswalker))

    // CR 608.2h (the returned creature's controller as it last existed on the battlefield), 118.12 (they may pay), 707.10 (the copy is
    // controlled by the player who made it), 707.10c (a new target for the copy)
    @Test
    fun stringOfDisappearances() = card(
        name = "Thread of Vanishing",
        cost = "{U}",
        type = "Instant",
        text = "Return target creature to its owner's hand. Then that creature's controller may pay {U}{U}. If the player does, they may copy this spell and may choose a new target for that copy.",
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Hand),
            Step.Pay(cost = manaCost("{U}{U}"), payer = thatCreaturesController, bind = "paid"),
            ifThen(Condition.Did("paid"), Step.May(
                player = thatCreaturesController,
                steps = listOf(doing(Effect.CopySpell(Objects.Self, controller = thatCreaturesController, newTargets = true))),
            )),
            targets = listOf(slot("creature", creature)),
        ),
    )

    // CR 701.20a (reveal), 205.4g + 110.4b (snow permanent cards: a supertype and the permanent card types), 608.2c (any number of them, the
    // rest into the graveyard)
    @Test
    fun glacialRevelation() = card(
        name = "Frostbound Insight",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Reveal the top six cards of your library. You may put any number of snow permanent cards from among them into your hand. Put the rest into your graveyard.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(6), fromTop = true), bind = "seen")),
            Step.Choose(Choice.Objects(and(ObjectFilter.Super(Supertype.Snow), permanentCard), n(0), null, from = Objects.Bound("seen")),
                bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Zone.Graveyard),
        ),
    )

    // CR 107.3a (X announced as it is cast), 608.2c (X cards chosen at random as it resolves, all of them if fewer; no targets), 608.2g (then
    // exiled instead of going to the graveyard)
    @Test
    fun reapThePast() = card(
        name = "Glean the Bygone",
        cost = "{X}{R}{G}",
        type = "Sorcery",
        text = "Return X cards at random from your graveyard to your hand. Exile Glean the Bygone.",
    ) parsesTo abilities(
        spell(
            Step.Bind(Objects.Random(Objects.Each(inYourGraveyard(cardFilter)), Value.Announced(name = "X")), "chosen"),
            move(Objects.Bound("chosen"), Zone.Hand),
            move(Objects.Self, Zone.Exile),
            announced = listOf("X"),
        ),
    )

    // CR 118.9 (an alternative cost, only when it isn't your turn), 111.1 (the tokens), 603.7 + 603.7b (a delayed trigger at your next upkeep,
    // once), 701.21a (sacrificed by you)
    @Test
    fun forceOfRage() = card(
        name = "Surge of Wrath",
        cost = "{1}{R}{R}",
        type = "Instant",
        text = """
            If it's not your turn, you may exile a red card from your hand rather than pay this spell's mana cost.
            Create two 3/1 red Elemental creature tokens with trample and haste. Sacrifice those tokens at the beginning of your next upkeep.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.AlternativeCost(cost = cost(CostPart.Exile(CostObjects.Choose(ObjectFilter.OfColor(Color.Red), count = n(1)), from = Zone.Hand)))),
            condition = Condition.Not(Condition.YourTurn), affects = Affected.Objects(Objects.Self)),
        spell(
            create(creatureToken("Elemental", listOf(Color.Red), 3, 1, abilities = listOf(Keyword.Trample, Keyword.Haste)), n(2), bind = "tokens"),
            doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
                Instructions(steps = listOf(doing(Effect.Sacrifice(Objects.Bound("tokens"), by = Players.You)))))),
        ),
    )

    // CR 105.2 (colours among other legendary permanents), 701.23a (search), 608.2h (this creature's power as the ability resolves), 202.3
    // (mana value), 110.4b (permanent cards)
    @Test
    fun sisayWeatherlightCaptain() = card(
        name = "Tavira, Skyship Captain",
        cost = "{2}{W}",
        type = "Legendary Creature — Human Soldier",
        pt = "2/2",
        text = """
            Tavira gets +1/+1 for each color among other legendary permanents you control.
            {W}{U}{B}{R}{G}: Search your library for a legendary permanent card with mana value less than Tavira's power, put that card onto the battlefield, then shuffle.
        """,
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(
            Value.CountDistinct(Objects.Each(and(another, legendary, permanentFilter, you)), SharedQuality.Color),
            Value.CountDistinct(Objects.Each(and(another, legendary, permanentFilter, you)), SharedQuality.Color),
        )),
        activated(cost(mana("{W}{U}{B}{R}{G}")),
            search(and(legendary, permanentCard, ObjectFilter.ManaValue(Comparison.Less, power(Objects.Self)))),
            move(Objects.Bound("found"), Zone.Battlefield),
            shuffle,
        ),
    )

    // CR 601.2a (cast from the graveyard), 505.1 + 117.1 (once during each of your turns), 614.1a (exiled instead of put into the graveyard)
    @Test
    fun kessDissidentMage() = card(
        name = "Vessa, Defiant Mage",
        cost = "{1}{U}{B}{R}",
        type = "Legendary Creature — Human Wizard",
        pt = "3/4",
        text = """
            Flying
            Once during each of your turns, you may cast an instant or sorcery spell from your graveyard. If a spell cast this way would be put into your graveyard, exile it instead.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, perTurn = 1, holder = PlayerFilter.You,
            then = Destination(Zone.Exile), thenInsteadOf = Zone.Graveyard, resultingSpell = or(instant, sorcery)),
            affects = Objects.Each(and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))),
            condition = Condition.YourTurn),
    )

    // CR 602.2 + 601.2h (exiling a creature card from your graveyard is part of the cost), 111.1 (the token), 608.2c (then the life loss,
    // counting the Spiders you control as it happens, the new token included), 102.2 (each opponent)
    @Test
    fun rotwidowPack() = card(
        name = "Gravebrood Nest",
        cost = "{2}{B}{G}",
        type = "Creature — Spider",
        pt = "2/4",
        text = """
            Reach
            {3}{B}{G}, Exile a creature card from your graveyard: Create a 1/2 green Spider creature token with reach, then each opponent loses 1 life for each Spider you control.
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        activated(cost(mana("{3}{B}{G}"), CostPart.Exile(CostObjects.Choose(creature, count = n(1)), from = Zone.Graveyard)),
            create(creatureToken("Spider", listOf(Color.Green), 1, 2, abilities = listOf(Keyword.Reach))),
            Step.Do(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), count(and(sub("Spider"), you)))),
        ),
    )

    // CR 603.2 (cast triggers), 107.3 (the spell's X doubled on the Stack), 110.4b (permanent spells), 603.4 + 107.3a (the costs are fixed as
    // it is cast or activated), 707.10 + 707.10c (a copy of the spell or ability, new targets allowed), 602.1a (activation cost)
    @Test
    fun unboundFlourishing() = card(
        name = "Teeming Spiral Sigil",
        cost = "{2}{G}",
        type = "Enchantment",
        text = """
            Whenever you cast a permanent spell with a mana cost that contains {X}, double the value of X.
            Whenever you cast an instant or sorcery spell or activate an ability, if that spell's mana cost or that ability's activation cost contains {X}, copy that spell or ability. You may choose new targets for the copy.
        """,
    ) parsesTo abilities(
        triggered(youCast(and(permanentSpell, ObjectFilter.XInManaCost)), doing(Effect.DoubleX(Objects.EventObject(EventRole.Object)))),
        Ability.Triggered(Trigger.On(listOf(
            EventPattern.Cast(and(or(instant, sorcery), spellFilter, ObjectFilter.XInManaCost), PlayerFilter.You),
            EventPattern.Activate(ObjectFilter.Any, PlayerFilter.You, ability = ObjectFilter.XInActivationCost),
        )), Instructions(steps = listOf(doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), controller = Players.You, newTargets = true))))),
    )
}
