package arcanum.parser.sets.ktk

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Condition
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.cube.whileExiled
import kotlin.test.Test

/** KTK chunk 01: morph (CR 702.37), for mana or for revealing a card, and what happens as a creature is turned face up. */
class KtkChunk01MorphTest {
    // CR 702.37a, c: the cost to turn it face up is revealing a card (CR 701.20a), no mana
    @Test
    fun foresightHermit() = card(
        name = "Foresight Hermit",
        cost = "{1}{U}",
        type = "Creature — Human Wizard",
        pt = "0/6",
        text = """
            Morph—Reveal a blue card in your hand. $MORPH_TEXT
            When this creature is turned face up, look at target opponent's hand.
        """,
    ) parsesTo abilities(
        morphRevealing(Color.Blue),
        triggered(turnedFaceUpSelf,
            doing(Effect.LookAt(Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.Target("opponent"))))), Players.You)),
            targets = listOf(targetOpponent)),
    )

    // CR 614.1c, 614.1e: counters as it enters and as it is turned face up; CR 603.10a: the counters it had as it died
    @Test
    fun cowledHydra() = card(
        name = "Cowled Hydra",
        cost = "{X}{G}{G}",
        type = "Creature — Snake Hydra",
        pt = "0/0",
        text = """
            This creature enters with X +1/+1 counters on it.
            When this creature dies, create a 1/1 green Snake creature token for each +1/+1 counter on it.
            Morph {3}{G}{G}
            As this creature is turned face up, put five +1/+1 counters on it.
        """,
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, Value.CastX(of = Objects.Self))))),
        triggered(diesSelf, create(creatureToken("Snake", listOf(Color.Green), 1, 1),
            count = Value.Of(NumericProperty.Counters(p1p1), Objects.Self, Combine.Single))),
        morph("{3}{G}{G}"),
        static(asTurnedFaceUp(counters(Objects.Self, 5))),
    )

    // CR 702.37a, 509.1b
    @Test
    fun ambushRaider() = card(
        name = "Ambush Raider",
        cost = "{1}{R}",
        type = "Creature — Human Berserker",
        pt = "2/2",
        text = """
            Whenever this creature blocks, it deals 1 damage to you.
            Morph—Reveal a red card in your hand. $MORPH_TEXT
            When this creature is turned face up, target creature can't block this turn.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Block(ObjectFilter.Is(Objects.Self), attacker = ObjectFilter.Any)), damage(1, Recipients(players = Players.You))),
        morphRevealing(Color.Red),
        triggered(turnedFaceUpSelf, untilEndOfTurn(target("creature"), Mechanic.CantBlock(attackers = ObjectFilter.Any)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.4: an intervening if; CR 115.3: "another" is other than this creature
    @Test
    fun mockingProvocateur() = card(
        name = "Mocking Provocateur",
        cost = "{1}{R}",
        type = "Creature — Goblin Rogue",
        pt = "2/1",
        text = """
            Morph {2}{R} $MORPH_TEXT
            When this creature is turned face up, if it's your turn, gain control of another target creature until end of turn. Untap that creature. It gains haste until end of turn.
        """,
    ) parsesTo abilities(
        morph("{2}{R}"),
        triggered(turnedFaceUpSelf,
            untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)),
            untapIt(target("creature")),
            gains(target("creature"), Keyword.Haste),
            targets = listOf(slot("creature", and(another, creature))),
            interveningIf = Condition.YourTurn),
    )

    // CR 614.15: the ability's own replacement, for any spell; CR 611.2: for as long as the card remains exiled
    @Test
    fun fenSpellthief() = card(
        name = "Fen Spellthief",
        cost = "{3}{U}",
        type = "Creature — Snake Wizard",
        pt = "3/3",
        text = """
            Morph {4}{U}{U} $MORPH_TEXT
            When this creature is turned face up, counter target spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard. You may cast that card without paying its mana cost for as long as it remains exiled.
        """,
    ) parsesTo abilities(
        morph("{4}{U}{U}"),
        Ability.Triggered(turnedFaceUpSelf, Instructions(
            targets = listOf(slot("spell", spellFilter)),
            steps = listOf(
                doing(Effect.Counter(target("spell"))),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, withoutPaying = true, holder = PlayerFilter.You)),
                    Affected.Objects(whileExiled()), Duration.Indefinitely)),
            ),
            replacements = listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(target("spell")), from = Zone.Stack, to = Zone.Graveyard),
                instead = Instructions(steps = listOf(move(Objects.EventObject(EventRole.Before), Zone.Exile, postBind = "exiled"))))),
        )),
    )

    // CR 702.37a
    @Test
    fun mercilessSlitter() = card(
        name = "Merciless Slitter",
        cost = "{B}",
        type = "Creature — Human Assassin",
        pt = "1/1",
        text = """
            Deathtouch
            Morph—Reveal a black card in your hand. $MORPH_TEXT
            When this creature is turned face up, target player loses 2 life.
        """,
    ) parsesTo abilities(
        Keyword.Deathtouch,
        morphRevealing(Color.Black),
        triggered(turnedFaceUpSelf, loseLife(2, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // CR 702.37a
    @Test
    fun steppeCourser() = card(
        name = "Steppe Courser",
        cost = "{1}{G}",
        type = "Creature — Horse",
        pt = "3/1",
        text = """
            Morph—Reveal a green card in your hand. $MORPH_TEXT
            When this creature is turned face up, target creature gains trample until end of turn.
        """,
    ) parsesTo abilities(
        morphRevealing(Color.Green),
        triggered(turnedFaceUpSelf, gains(target("creature"), Keyword.Trample), targets = listOf(slot("creature", creature))),
    )

    // CR 702.37a
    @Test
    fun sentinelOfTheEyrie() = card(
        name = "Sentinel of the Eyrie",
        cost = "{2}{W}",
        type = "Creature — Bird Soldier",
        pt = "2/1",
        text = """
            Flying
            Morph—Reveal a white card in your hand. $MORPH_TEXT
            When this creature is turned face up, you gain 2 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        morphRevealing(Color.White),
        triggered(turnedFaceUpSelf, gainLife(2)),
    )

    // CR 608.2c: the discard only if the optional draw was done
    @Test
    fun dreadOfTheGulch() = card(
        name = "Dread of the Gulch",
        cost = "{3}{B}{G}{U}",
        type = "Creature — Horror",
        pt = "3/4",
        text = """
            Flying
            Whenever this creature deals combat damage to a player, you may draw a card. If you do, discard a card.
            Morph {2}{B}{G}{U} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(combatDamageToAPlayer,
            Step.Pay(steps = listOf(draw(1)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), discard(1))),
        morph("{2}{B}{G}{U}"),
    )

    // CR 702.37a
    @Test
    fun bastionGuide() = card(
        name = "Bastion Guide",
        cost = "{3}{W}{B}{G}",
        type = "Creature — Human Warrior",
        pt = "4/4",
        text = """
            Lifelink (Damage dealt by this creature also causes you to gain that much life.)
            Morph {2}{W}{B}{G} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        morph("{2}{W}{B}{G}"),
    )

    // CR 702.37a
    @Test
    fun wolfhoundTracker() = card(
        name = "Wolfhound Tracker",
        cost = "{5}{R}",
        type = "Creature — Dog Scout",
        pt = "3/3",
        text = """
            First strike
            Morph {4}{R} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        morph("{4}{R}"),
    )

    // CR 708.2a, 708.3: returned face down; CR 400.7, 603.10a: the card it became in the graveyard, under the control of the ability's controller
    @Test
    fun emberfallPhoenix() = card(
        name = "Emberfall Phoenix",
        cost = "{2}{R}{R}",
        type = "Creature — Phoenix",
        pt = "4/1",
        text = """
            Flying
            When this creature dies, return it to the battlefield face down under your control.
            Morph {4}{R}{R} $MORPH_TEXT
            When this creature is turned face up, it deals 2 damage to each player.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(diesSelf, doing(Effect.Move(Objects.EventObject(EventRole.After),
            Destination(Zone.Battlefield, faceDown = true, controller = Players.You), postBind = "returned"))),
        morph("{4}{R}{R}"),
        triggered(turnedFaceUpSelf, damage(2, Recipients(players = Players.Each(PlayerFilter.Any)))),
    )

    // CR 702.37a
    @Test
    fun gorgeSkulkers() = card(
        name = "Gorge Skulkers",
        cost = "{4}{R}",
        type = "Creature — Human Rogue",
        pt = "5/2",
        text = """
            Morph {3}{R} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        morph("{3}{R}"),
    )

    // CR 603.2: one ability that triggers on either event
    @Test
    fun ifritBladeteacher() = card(
        name = "Ifrit Bladeteacher",
        cost = "{3}{U}{R}{W}",
        type = "Creature — Efreet Monk",
        pt = "4/3",
        text = """
            First strike
            When this creature enters or is turned face up, another target creature you control gets +3/+0 until end of turn.
            Morph {2}{U}{R}{W} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(entersOrTurnedFaceUpSelf, pump(target("creature"), 3, 0),
            targets = listOf(slot("creature", and(another, creatureYouControl)))),
        morph("{2}{U}{R}{W}"),
    )

    // CR 702.37a
    @Test
    fun rimeboundStalker() = card(
        name = "Rimebound Stalker",
        cost = "{5}{U}",
        type = "Creature — Elemental",
        pt = "4/5",
        text = """
            Morph {4}{U} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        morph("{4}{U}"),
    )

    // CR 603.10a
    @Test
    fun grimAugurOfEntrails() = card(
        name = "Grim Augur of Entrails",
        cost = "{2}{B}",
        type = "Creature — Human Wizard",
        pt = "3/2",
        text = """
            Morph {B} $MORPH_TEXT
            Whenever another nontoken creature you control dies, draw a card.
        """,
    ) parsesTo abilities(
        morph("{B}"),
        triggered(dies(and(another, not(token), creature, you)), draw(1)),
    )

    // CR 608.2d: the target is chosen as it triggers, whether to return it as it resolves
    @Test
    fun frostplumeAven() = card(
        name = "Frostplume Aven",
        cost = "{G}{U}",
        type = "Creature — Bird Shaman",
        pt = "2/2",
        text = """
            Flying
            Morph {1}{G}{U} $MORPH_TEXT
            When this creature is turned face up, you may return another target creature to its owner's hand.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        morph("{1}{G}{U}"),
        triggered(turnedFaceUpSelf, Step.May(listOf(move(target("creature"), Zone.Hand)), Players.You),
            targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 701.19
    @Test
    fun rootboundWarden() = card(
        name = "Rootbound Warden",
        cost = "{G}",
        type = "Creature — Human Warrior",
        pt = "1/1",
        text = """
            {2}: Regenerate this creature.
            Morph {G} $MORPH_TEXT
        """,
    ) parsesTo abilities(
        activated(manaCost("{2}"), doing(Effect.Action(KeywordAction.Regenerate(Objects.Self)))),
        morph("{G}"),
    )
}
