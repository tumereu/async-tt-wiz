package arcanum.parser.sets.ogw

import arcanum.api.AttackTarget
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * OGW chunk 02, the rest: Equipment (CR 301.5, 702.6), scry (CR 701.22), a player's own win condition over four zones, life lost unless one of two costs is
 * paid, twice over, and a shield against the next damage a creature would deal.
 */
class OgwChunk02SpellsAndArtifactsTest {
    private val equipped = Objects.AttachedTo(Objects.Self)
    private fun equip(mana: String) = Keyword.Equip(manaCost(mana))

    // CR 613.4c, 301.5: counted all the time among the creatures the Equipment's controller controls; "other" than the equipped creature, whoever controls it
    @Test
    fun stoneforgeMasterwork() {
        val kin = count(and(not(ObjectFilter.Is(equipped)), creature, you, ObjectFilter.Shares(SharedQuality.CreatureType, equipped)))
        card(
            name = "Kinship Cudgel",
            cost = "{1}",
            type = "Artifact — Equipment",
            text = """
                Equipped creature gets +1/+1 for each other creature you control that shares a creature type with it.
                Equip {2}
            """,
        ) parsesTo abilities(
            static(Mechanic.ModifyPowerToughness(kin, kin), affects = equipped),
            equip("{2}"),
        )
    }

    // CR 702.6a, 613.4c
    @Test
    fun boneSaw() = card(
        name = "Rib Cleaver",
        cost = "{0}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+0.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(static(pt(1, 0), affects = equipped), equip("{1}"))

    // CR 508.3a, 508.4: the token enters attacking what its controller chooses; it wasn't declared as an attacker
    @Test
    fun captainsClaws() = card(
        name = "Vanguard Hooks",
        cost = "{2}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+0.
            Whenever equipped creature attacks, create a 1/1 white Kor Ally creature token that's tapped and attacking.
            Equip {1}
        """,
    ) parsesTo abilities(
        static(pt(1, 0), affects = equipped),
        triggered(on(EventPattern.Attack(ObjectFilter.Is(equipped))),
            doing(Effect.CreateToken(creatureToken("Kor Ally", listOf(Color.White), 1, 1), n(1), Players.You, tapped = true, attacking = AttackTarget.Chosen))),
        equip("{1}"),
    )

    // CR 613.4c, 613.1f, 702.111b
    @Test
    fun chitinousCloak() = card(
        name = "Carapace Mantle",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +2/+2 and has menace. (It can't be blocked except by two or more creatures.)
            Equip {3}
        """,
    ) parsesTo abilities(static(pt(2, 2), has(Keyword.Menace), affects = equipped), equip("{3}"))

    // CR 613.4c, 613.1f, 702.10a
    @Test
    fun striderHarness() = card(
        name = "Courser Tack",
        cost = "{3}",
        type = "Artifact — Equipment",
        text = """
            Equipped creature gets +1/+1 and has haste.
            Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
        """,
    ) parsesTo abilities(static(pt(1, 1), has(Keyword.Haste), affects = equipped), equip("{1}"))

    // CR 104.2b, 118.12, 608.2c: revealing the hand is a choice made as the trigger resolves; one such card in each of the four zones, on the battlefield too a
    // card, so no token (CR 108.2b)
    @Test
    fun hedronAlignment() {
        fun oneIn(zone: Zone): Condition = Condition.Exists(and(ObjectFilter.Named("Lattice Conjunction"), cardFilter, inZone(zone), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 1)
        val yourHand = Objects.Each(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.Is(Players.You))))
        card(
            name = "Lattice Conjunction",
            cost = "{2}{U}",
            type = "Enchantment",
            text = """
                Hexproof
                At the beginning of your upkeep, you may reveal your hand. If you do, you win the game if you own a card named Lattice Conjunction in exile, in your hand, in your graveyard, and on the battlefield.
                {1}{U}: Scry 1.
            """,
        ) parsesTo abilities(
            Keyword.Hexproof,
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
                Step.Pay(steps = listOf(doing(Effect.Reveal(yourHand, bind = "revealed"))), payer = Players.You, bind = "paid"),
                ifThen(Condition.Did("paid"),
                    ifThen(Condition.And(listOf(oneIn(Zone.Exile), oneIn(Zone.Hand), oneIn(Zone.Graveyard), oneIn(Zone.Battlefield))),
                        doing(Effect.WinGame(Players.You))))),
            activated(cost(mana("{1}{U}")), scry(1)),
        )
    }

    // CR 121.2, 701.9a, 701.22a, 608.2h: X is counted as the trigger resolves
    @Test
    fun oathOfJace() = card(
        name = "Vow of the Mindsmith",
        cost = "{2}{U}",
        type = "Legendary Enchantment",
        text = """
            When Vow of the Mindsmith enters, draw three cards, then discard two cards.
            At the beginning of your upkeep, scry X, where X is the number of planeswalkers you control.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, draw(3), discard(2)),
        triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            doing(Effect.Scry(Players.You, count(and(ObjectFilter.Type(CardType.Planeswalker), you))))),
    )

    // CR 605.1a (a mana ability), 602.1a, 701.22a
    @Test
    fun seersLantern() = card(
        name = "Augur's Lamp",
        cost = "{3}",
        type = "Artifact",
        text = """
            {T}: Add {C}.
            {2}, {T}: Scry 1. (Look at the top card of your library. You may put that card on the bottom.)
        """,
    ) parsesTo abilities(
        activated(cost(tap), addMana("{C}")),
        activated(cost(mana("{2}"), tap), scry(1)),
    )

    // CR 118.12a, 608.2c, 701.21a: two ways to pay, the second of either kind of permanent; the whole process twice, paid or not each time
    @Test
    fun remorselessPunishment() {
        val opponent = Players.Target("opponent")
        val discardTwo = cost(CostPart.Discard(CostObjects.Choose(cardFilter, count = n(2))))
        val sacrificeOne = cost(sacrificeA(or(creature, ObjectFilter.Type(CardType.Planeswalker))))
        card(
            name = "Twofold Penalty",
            cost = "{3}{B}{B}",
            type = "Sorcery",
            text = "Target opponent loses 5 life unless that player discards two cards or sacrifices a creature or planeswalker of their choice. Repeat this process once.",
        ) parsesTo abilities(
            spell(Step.Repeat(n(2), listOf(
                Step.Pay(cost(CostPart.OneOf(listOf(discardTwo, sacrificeOne))), payer = opponent, bind = "paid"),
                ifThen(Condition.Not(Condition.Did("paid")), loseLife(5, players = opponent)))),
                targets = listOf(targetOpponent)),
        )
    }

    // CR 608.2h (its power as the spell resolves), 615.1a, 615.8: a shield for the next time it would deal damage, to whatever and however much
    @Test
    fun dazzlingReflection() = card(
        name = "Blinding Glint",
        cost = "{1}{W}",
        type = "Instant",
        text = "You gain life equal to target creature's power. The next time that creature would deal damage this turn, prevent that damage.",
    ) parsesTo abilities(
        spell(
            doing(Effect.GainLife(Players.You, power(target("creature")))),
            doing(Effect.ApplyMechanics(listOf(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Is(target("creature")), RecipientFilter()))),
                affects = null, duration = Duration.EndOfTurn, uses = 1)),
            targets = listOf(slot("creature", creature))),
    )
}
