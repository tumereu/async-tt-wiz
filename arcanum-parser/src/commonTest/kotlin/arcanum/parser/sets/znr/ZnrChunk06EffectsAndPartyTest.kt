package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whenThisEnters
import kotlin.test.Test

class ZnrChunk06EffectsAndPartyTest {
    private val partyReminder = "(Your party consists of up to one each of Cleric, Rogue, Warrior, and Wizard.)"
    private val party: Value = Value.PartySize(Players.You)
    private val fullParty: Condition = Condition.Compare(party, Comparison.AtLeast, n(4))
    private val planeswalker: ObjectFilter = ObjectFilter.Type(CardType.Planeswalker)
    private val kickedSpell: ObjectFilter = ObjectFilter.WasPaid(Keyword.Kicker.Kind, times = 1)
    private val entersEvent = EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)

    /** "As this land enters, you may pay 3 life. If you don't, it enters tapped." and "{T}: Add {<color>}." (CR 614.12, 119.4) */
    private fun payLifeLand(name: String, color: String) = card(
        name = name,
        cost = null,
        type = "Land",
        text = """
            As this land enters, you may pay 3 life. If you don't, it enters tapped.
            {T}: Add {$color}.
        """,
    ) to abilities(
        static(Mechanic.Replacement(entersEvent, modify = listOf(Modification.AsEnters(listOf(
            Step.Pay(Cost(listOf(CostPart.PayLife(n(3)))), payer = Players.You, bind = "paid"),
            Step.If(Condition.Not(Condition.Did("paid")), then = listOf(Step.Modify(Modification.EntersTapped)))))))),
        activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{$color}")!!))),
    )

    // CR 601.2h, 107.3 (every mana spent to cast it, X included), 614.1c (enters with); 702.33d (a kicked spell), 118.3 (remove both or none),
    // 707.10, 707.10c (the copy, new targets)
    @Test
    fun verazolTheSplitCurrent() = card(
        name = "Varnoth, the Twin Current",
        cost = "{X}{G}{U}",
        type = "Legendary Creature — Serpent",
        pt = "0/0",
        text = """
            Varnoth enters with a +1/+1 counter on it for each mana spent to cast it.
            Whenever you cast a kicked spell, you may remove two +1/+1 counters from Varnoth. If you do, copy that spell. You may choose new targets for the copy. (A copy of a permanent spell becomes a token.)
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(entersEvent, modify = listOf(Modification.EntersWithCounters(p1p1, Value.ManaSpent(of = Objects.Self))))),
        triggered(youCast(kickedSpell),
            Step.Pay(cost(CostPart.RemoveCounters(p1p1, n(2), from = CostObjects.Self)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true)))),
    )

    // CR 122.6 (counters put on a creature, entering with them included), 608.2h (counted as it resolves), 111.1
    @Test
    fun iridescentHornbeetle() = card(
        name = "Prismatic Dungbeetle",
        cost = "{4}{G}",
        type = "Creature — Insect",
        pt = "3/4",
        text = "At the beginning of your end step, create a 1/1 green Insect creature token for each +1/+1 counter you've put on creatures under your control this turn.",
    ) parsesTo abilities(
        triggered(stepBegins(TurnStep.End, PlayerFilter.You),
            create(creatureToken("Insect", listOf(Color.Green), 1, 1), count = Value.EventsThisTurn(
                EventPattern.CountersPut(creatureYouControl, p1p1, causedBy = you), Measure.Amount))),
    )

    // CR 603.2 ("that player": the player dealt the damage), 111.1, 111.4 (the token's two abilities; "you" in them is the token's controller)
    @Test
    fun relicRobber() = card(
        name = "Trinket Pilferer",
        cost = "{2}{R}",
        type = "Creature — Goblin Rogue",
        pt = "2/2",
        text = """
            Haste
            Whenever this creature deals combat damage to a player, that player creates a 0/1 colorless Goblin Construct artifact creature token with "This token can't block" and "At the beginning of your upkeep, this token deals 1 damage to you."
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(combatDamageToAPlayer, Step.Do(Effect.CreateToken(
            creatureToken("Goblin Construct", emptyList(), 0, 1, types = listOf(CardType.Artifact, CardType.Creature), abilities = listOf(
                static(Mechanic.CantBlock(ObjectFilter.Any)),
                triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), damage(1, Recipients(players = Players.You))))),
            n(1), Players.EventPlayer))),
    )

    // CR 700.8a (one token for each creature in your party), 700.8c (a full party), 603.4 (intervening if), 611.2c
    @Test
    fun squadCommander() = card(
        name = "Platoon Marshal",
        cost = "{3}{W}",
        type = "Creature — Kor Warrior",
        pt = "3/3",
        text = """
            When this creature enters, create a 1/1 white Kor Warrior creature token for each creature in your party. $partyReminder
            At the beginning of combat on your turn, if you have a full party, creatures you control get +1/+0 and gain indestructible until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Kor Warrior", listOf(Color.White), 1, 1), count = party)),
        triggered(beginningOfCombatOnYourTurn, pump(Objects.Each(creatureYouControl), 1, 0, has(Keyword.Indestructible)), interveningIf = fullParty),
    )

    // CR 601.2d (the division as it is cast: twice X when X is 6 or more, X then being known, 107.3a), 115.6 (up to two), 712 (modal double-faced)
    @Test
    fun shatterskullSmashing() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Cragsplitter Blow",
            cost = "{X}{R}{R}",
            type = "Sorcery",
            text = "Cragsplitter Blow deals X damage divided as you choose among up to two target creatures and/or planeswalkers. If X is 6 or more, " +
                "Cragsplitter Blow deals twice X damage divided as you choose among them instead.",
        ) to abilities(
            Ability.Spell(Instructions(
                targets = listOf(TargetSlot("planeswalkers", TargetKind.Objects(or(creature, planeswalker)), min = n(0), max = n(2),
                    divided = Value.If(Condition.Compare(Value.CastX(Objects.Self), Comparison.AtLeast, n(6)),
                        then = Value.Times(Value.Announced("X"), 2), otherwise = Value.Announced("X")))),
                steps = listOf(damage(Value.DividedShare, toObjects(target("planeswalkers")))),
                announced = listOf("X"),
            )),
        ),
        payLifeLand("Cragsplitter, the Anvil Pass", "R"),
    )

    // CR 509.1a (the creature that blocked), 120.3
    @Test
    fun sizzlingBarrage() = card(
        name = "Scorching Reprisal",
        cost = "{1}{R}",
        type = "Instant",
        text = "Scorching Reprisal deals 4 damage to target creature that blocked this turn.",
    ) parsesTo abilities(
        spell(damage(4, toObjects(target("creature"))),
            targets = listOf(slot("creature", and(creature, ObjectFilter.ThisTurn(EventPattern.Block(ObjectFilter.Any, ObjectFilter.Any), role = EventRole.Object))))),
    )

    // CR 700.8a (X as it resolves, 107.3c), 120.3; the controller of the target creature
    @Test
    fun synchronizedSpellcraft() = card(
        name = "Concerted Sorcery",
        cost = "{4}{R}",
        type = "Instant",
        text = "Concerted Sorcery deals 4 damage to target creature and X damage to that creature's controller, where X is the number of creatures in your party. $partyReminder",
    ) parsesTo abilities(
        spell(damage(4, toObjects(target("creature"))), damage(party, Recipients(players = Players.ControllerOf(target("creature")))),
            targets = listOf(slot("creature", creature))),
    )

    // CR 700.8a, 107.3c (X as it resolves); "it" is this creature
    @Test
    fun thunderingSparkmage() = card(
        name = "Rumbling Sparkcaller",
        cost = "{3}{R}",
        type = "Creature — Human Wizard",
        pt = "2/2",
        text = "When this creature enters, it deals X damage to target creature or planeswalker, where X is the number of creatures in your party. $partyReminder",
    ) parsesTo abilities(
        whenThisEnters(damage(party, toObjects(target("permanent"))), targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )

    // CR 608.2h (the cards in your hand as it resolves, this spell no longer one of them), 402.2 (no maximum hand size), 712
    @Test
    fun seaGateRestoration() = cardFaces(Layout.ModalDoubleFaced,
        card(
            name = "Tidegate Renewal",
            cost = "{4}{U}{U}{U}",
            type = "Sorcery",
            text = "Draw cards equal to the number of cards in your hand plus one. You have no maximum hand size for the rest of the game.",
        ) to abilities(
            spell(
                Step.Do(Effect.Draw(Players.You, Value.Sum(listOf(Value.Count(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))), n(1))))),
                Step.Do(Effect.ApplyMechanics(listOf(Mechanic.NoMaximumHandSize), Affected.Players(Players.You), Duration.Indefinitely))),
        ),
        payLifeLand("Tidegate, Restored", "U"),
    )

    // CR 702.4 (double strike), 301.5 (an equipped creature has an Equipment attached), 613.1f (layer 6)
    @Test
    fun korBlademaster() = card(
        name = "Kor Edgemaster",
        cost = "{1}{W}",
        type = "Creature — Kor Warrior",
        pt = "1/1",
        text = """
            Double strike
            Equipped Warriors you control have double strike.
        """,
    ) parsesTo abilities(
        Keyword.DoubleStrike,
        static(has(Keyword.DoubleStrike), affects = Objects.Each(and(ObjectFilter.Attached(attachments = equipment), sub("Warrior"), you))),
    )

    // CR 608.2c (one exile, all at once), 202.3 (mana value), 406.1
    @Test
    fun shadowsVerdict() = card(
        name = "Gloom's Judgment",
        cost = "{3}{B}{B}",
        type = "Sorcery",
        text = "Exile all creatures and planeswalkers with mana value 3 or less from the battlefield and all creature and planeswalker cards with mana value 3 or less from all graveyards.",
    ) parsesTo abilities(
        spell(move(Objects.Union(listOf(
            Objects.Each(and(or(creature, planeswalker), manaValue(Comparison.AtMost, 3))),
            Objects.Each(and(or(creature, planeswalker), manaValue(Comparison.AtMost, 3), inZone(Zone.Graveyard))))), Zone.Exile)),
    )

    // CR 700.8a, 107.3c (one X for both), 102.2 (each opponent)
    @Test
    fun malakirBloodPriest() = card(
        name = "Malakir Gore-Chanter",
        cost = "{1}{B}",
        type = "Creature — Vampire Cleric",
        pt = "2/1",
        text = "When this creature enters, each opponent loses X life and you gain X life, where X is the number of creatures in your party. $partyReminder",
    ) parsesTo abilities(
        whenThisEnters(Step.Do(Effect.LoseLife(Players.Each(PlayerFilter.Opponent), party)), Step.Do(Effect.GainLife(Players.You, party))),
    )

    // CR 700.8a (2 life for each), 702.9 (flying)
    @Test
    fun shepherdOfHeroes() = card(
        name = "Warden of Champions",
        cost = "{4}{W}",
        type = "Creature — Angel Cleric",
        pt = "3/4",
        text = """
            Flying
            When this creature enters, you gain 2 life for each creature in your party. $partyReminder
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        whenThisEnters(Step.Do(Effect.GainLife(Players.You, Value.Times(party, 2)))),
    )

    // CR 700.8a, 107.3c (X as it resolves), 115.6 (up to two), 611.2c
    @Test
    fun alliedAssault() = card(
        name = "Joint Offensive",
        cost = "{2}{W}",
        type = "Instant",
        text = "Up to two target creatures each get +X/+X until end of turn, where X is the number of creatures in your party. $partyReminder",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creatures"), Mechanic.ModifyPowerToughness(party, party)), targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    // CR 700.8a, 107.3c, 611.2c
    @Test
    fun dranasSilencer() = card(
        name = "Bloodline Hush",
        cost = "{5}{B}",
        type = "Creature — Vampire Rogue",
        pt = "3/2",
        text = "When this creature enters, target creature an opponent controls gets -X/-X until end of turn, where X is the number of creatures in your party. $partyReminder",
    ) parsesTo abilities(
        whenThisEnters(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(Value.Times(party, -1), Value.Times(party, -1))),
            targets = listOf(slot("creature", creatureOpponentControls))),
    )

    // CR 700.8a (counted as it resolves, 608.2h), 508.1 (attacks), 702.19 (trample)
    @Test
    fun grotagBugCatcher() = card(
        name = "Grotag Gnat-Snatcher",
        cost = "{1}{R}",
        type = "Creature — Goblin Warrior",
        pt = "1/2",
        text = """
            Trample
            Whenever this creature attacks, it gets +1/+0 until end of turn for each creature in your party. $partyReminder
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(attacksSelf, untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(party, n(0)))),
    )

    // CR 700.8a (counted as it resolves, 608.2h), 611.2c
    @Test
    fun kabiraOutrider() = card(
        name = "Kabira Pathrider",
        cost = "{3}{W}",
        type = "Creature — Human Warrior",
        pt = "3/3",
        text = "When this creature enters, target creature gets +1/+1 until end of turn for each creature in your party. $partyReminder",
    ) parsesTo abilities(
        whenThisEnters(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(party, party)), targets = listOf(slot("creature", creature))),
    )
}
