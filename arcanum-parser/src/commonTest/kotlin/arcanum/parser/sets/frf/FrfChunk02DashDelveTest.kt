package arcanum.parser.sets.frf

import arcanum.api.Affected
import arcanum.api.AttackTarget
import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Color
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.KeywordKind
import arcanum.api.ManaPaymentWay
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** FRF chunk 02: creatures with dash (CR 702.109) and spells with delve (CR 702.66). */
class FrfChunk02DashDelveTest {
    private val dashText = "(You may cast this spell for its dash cost. If you do, it gains haste, and it's returned from the battlefield to its owner's hand at the beginning of the next end step.)"
    private val delveText = "Delve (Each card you exile from your graveyard while casting this spell pays for {1}.)"

    private fun dash(cost: String): Keyword = Keyword.Dash(manaCost(cost))

    // ---- Dash

    // CR 508.4 (what the token attacks is its controller's choice), 511.2, 603.7b ("at end of combat" once), 702.109a
    @Test
    fun emberwakeRider() = card(
        name = "Emberwake Rider",
        cost = "{4}{R}",
        type = "Creature — Human Warrior",
        text = """
            Whenever this creature attacks, create a token that's a copy of another target attacking creature and that's tapped and attacking. Exile the token at end of combat.
            Dash {2}{R}{R} $dashText
        """,
        pt = "3/3",
    ) parsesTo abilities(
        triggered(attacksSelf,
            Step.Do(Effect.CreateToken(TokenSpec.CopyOf(target("creature")), n(1), Players.You, tapped = true, attacking = AttackTarget.Chosen, bind = "tokens")),
            delayed(stepBegins(TurnStep.EndOfCombat, PlayerFilter.Any), move(Objects.Bound("tokens"), Zone.Exile)),
            targets = listOf(slot("creature", and(another, attacking, creature)))),
        dash("{2}{R}{R}"),
    )

    // CR 702.109a: dash alone, for {2}{B} and for {1}{R}
    @Test
    fun dashAlone() {
        card(name = "Vanguard of the Dunes", cost = "{3}{B}", type = "Creature — Orc Warrior", text = "Dash {2}{B} $dashText", pt = "3/3") parsesTo
            abilities(dash("{2}{B}"))
        card(name = "Dustplain Scout", cost = "{R}{R}", type = "Creature — Goblin Scout", text = "Dash {1}{R} $dashText", pt = "3/1") parsesTo
            abilities(dash("{1}{R}"))
    }

    // CR 509.1b, 611.2a: any creature, your own too
    @Test
    fun goblinShinslicer() = card(
        name = "Goblin Shinslicer",
        cost = "{3}{R}",
        type = "Creature — Goblin Berserker",
        text = """
            Whenever this creature attacks, target creature can't block this turn.
            Dash {2}{R} $dashText
        """,
        pt = "3/2",
    ) parsesTo abilities(
        triggered(attacksSelf, untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)), targets = listOf(slot("creature", creature))),
        dash("{2}{R}"),
    )

    // CR 508.3a: each Dragon you control that attacks, itself too; CR 611.2c: the creatures you control as it resolves
    @Test
    fun kolvaanTheTempestsRage() = card(
        name = "Kolvaan, the Tempest's Rage",
        cost = "{3}{B}{R}",
        type = "Legendary Creature — Dragon",
        text = """
            Flying
            Whenever a Dragon you control attacks, creatures you control get +1/+0 until end of turn.
            Dash {3}{B}{R} $dashText
        """,
        pt = "4/5",
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Attack(and(sub("Dragon"), you))), pump(Objects.Each(creatureYouControl), 1, 0)),
        dash("{3}{B}{R}"),
    )

    // CR 102.3: each opponent
    @Test
    fun dustplainShadowlance() = card(
        name = "Dustplain Shadowlance",
        cost = "{B}",
        type = "Creature — Human Warrior",
        text = """
            Whenever this creature attacks, each opponent loses 1 life.
            Dash {1}{B} $dashText
        """,
        pt = "1/1",
    ) parsesTo abilities(
        triggered(attacksSelf, loseLife(1, Players.Each(PlayerFilter.Opponent))),
        dash("{1}{B}"),
    )

    // CR 111.4: the token isn't attacking
    @Test
    fun dustplainWarleader() = card(
        name = "Dustplain Warleader",
        cost = "{2}{B}",
        type = "Creature — Human Warrior",
        text = """
            Whenever this creature attacks, create a 2/1 black Warrior creature token.
            Dash {3}{B} $dashText
        """,
        pt = "3/2",
    ) parsesTo abilities(
        triggered(attacksSelf, create(creatureToken("Warrior", listOf(Color.Black), 2, 1))),
        dash("{3}{B}"),
    )

    // CR 118.12: "if you do" when a card was discarded
    @Test
    fun gatebreakerOrc() = card(
        name = "Gatebreaker Orc",
        cost = "{3}{R}",
        type = "Creature — Orc Rogue",
        text = """
            Whenever this creature attacks, you may discard a card. If you do, draw a card.
            Dash {2}{R} $dashText
        """,
        pt = "4/2",
    ) parsesTo abilities(
        triggered(attacksSelf, Step.Pay(cost(discardACard), payer = Players.You, bind = "paid"), Step.If(Condition.Did("paid"), then = listOf(draw(1)))),
        dash("{2}{R}"),
    )

    // ---- Delve

    // CR 607.2q (only the cards exiled to pay for the spell it was), 613.1f, 702.19c (trample over planeswalkers is a trample ability)
    @Test
    fun soulrenderDemon() = card(
        name = "Soulrender Demon",
        cost = "{4}{B}{B}",
        type = "Creature — Demon",
        text = """
            $delveText
            If a creature card with flying was exiled with this creature's delve ability, this creature has flying. The same is true for first strike, double strike, deathtouch, haste, hexproof, indestructible, lifelink, reach, trample, and vigilance.
        """,
        pt = "4/4",
    ) parsesTo abilities(
        Keyword.Delve,
        static(Mechanic.GainAbilitiesOf(
            Objects.Where(Objects.PaidWith(ManaPaymentWay.ExileFromGraveyard, Objects.Self), creature),
            onlyKeywords = listOf<KeywordKind>(Keyword.Flying, Keyword.FirstStrike, Keyword.DoubleStrike, Keyword.Deathtouch, Keyword.Haste, Keyword.Hexproof.kind,
                Keyword.Indestructible, Keyword.Lifelink, Keyword.Reach, Keyword.Trample, Keyword.TrampleOverPlaneswalkers, Keyword.Vigilance))),
    )

    // CR 608.2c (mills first), 608.2d (chosen as it resolves), 115.10a (not a target)
    @Test
    fun tazgurTheGildedTusk() = card(
        name = "Tazgur, the Gilded Tusk",
        cost = "{5}{B}",
        type = "Legendary Creature — Human Shaman",
        text = """
            $delveText
            {2}{G/U}{G/U}: Mill two cards, then return a nonland card of an opponent's choice from your graveyard to your hand.
        """,
        pt = "4/5",
    ) parsesTo abilities(
        Keyword.Delve,
        activated(manaCost("{2}{G/U}{G/U}"),
            mill(2),
            Step.Choose(Choice.Objects(inYourGraveyard(nonland), n(1), n(1)), bind = "chosen", chooser = Players.Each(PlayerFilter.Opponent)),
            move(Objects.Bound("chosen"), Zone.Hand)),
    )

    // CR 702.66a
    @Test
    fun gravemireAngler() = card(name = "Gravemire Angler", cost = "{6}{B}", type = "Creature — Zombie Fish", text = delveText, pt = "5/5") parsesTo
        abilities(Keyword.Delve)

    // CR 115.1, 601.2c: two targets, each with its own filter
    @Test
    fun riteOfUnmakingTides() = card(
        name = "Rite of Unmaking Tides",
        cost = "{4}{U}",
        type = "Instant",
        text = """
            $delveText
            Return target nonland permanent you control and target nonland permanent you don't control to their owners' hands.
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        spell(move(Objects.Union(listOf(target("permanent"), target("second permanent"))), Zone.Hand),
            targets = listOf(slot("permanent", and(nonland, permanentFilter, you)),
                slot("second permanent", and(nonland, permanentFilter, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))))),
    )

    // CR 603.6a
    @Test
    fun bogsideDraggers() = card(
        name = "Bogside Draggers",
        cost = "{8}{B}",
        type = "Creature — Zombie",
        text = """
            $delveText
            When this creature enters, return target creature card from your graveyard to your hand.
        """,
        pt = "3/6",
    ) parsesTo abilities(
        Keyword.Delve,
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(creature)))),
    )

    // CR 102.3, 701.9
    @Test
    fun tazgursMalice() = card(
        name = "Tazgur's Malice",
        cost = "{5}{B}",
        type = "Sorcery",
        text = """
            $delveText
            Each opponent discards two cards.
        """,
    ) parsesTo abilities(Keyword.Delve, spell(discard(2, Players.Each(PlayerFilter.Opponent))))

    // CR 500.7, 608.2n
    @Test
    fun trespassInTime() = card(
        name = "Trespass in Time",
        cost = "{8}{U}{U}{U}",
        type = "Sorcery",
        text = """
            $delveText
            Take an extra turn after this one. Exile Trespass in Time.
        """,
    ) parsesTo abilities(Keyword.Delve, spell(doing(Effect.ExtraTurn(Players.You)), move(Objects.Self, Zone.Exile)))

    // CR 502.3, 611.2a: "their controller's" is each creature's own controller's (the engine splits the effect for each, FrfChunk02DelveScenariosTest)
    @Test
    fun willOfTheSerpent() = card(
        name = "Will of the Serpent",
        cost = "{4}{U}{U}",
        type = "Instant",
        text = """
            $delveText
            Tap up to two target creatures. Those creatures don't untap during their controller's next untap step.
        """,
    ) parsesTo abilities(
        Keyword.Delve,
        spell(tapIt(target("creatures")),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(target("creatures")),
                Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(target("creatures"))))),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )
}
