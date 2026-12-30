package arcanum.parser.sets.frf

import arcanum.api.Ability
import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** FRF chunk 07: bolster (CR 701.39a) from spells and triggers, and ferocious (an ability word, CR 207.2c: "a creature with power 4 or greater"). */
class FrfChunk07BolsterFerociousTest {
    private val ferocious: Condition = Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), atLeast = 1)
    private val fierceOnes: ObjectFilter = and(creature, you, power(Comparison.AtLeast, 4))
    private val creatureSlot = slot("creature", creature)

    private fun bolster(count: Value): Step = doing(Effect.Action(KeywordAction.Bolster(count)))
    private fun bolster(count: Int): Step = bolster(n(count))
    private fun ferociousSpell(vararg steps: Step, targets: List<TargetSlot> = emptyList()) =
        Ability.Spell(Instructions(targets = targets, steps = steps.toList()), abilityWord = "Ferocious")
    private fun forTheTurn(mechanic: Mechanic): Step = doing(Effect.ApplyMechanics(listOf(mechanic), null, Duration.EndOfTurn))

    // ---- Bolster

    // CR 701.21a: the target player chooses one of their own enchantments; 608.2c: then you bolster, whether or not one was sacrificed
    @Test
    fun steppeclanTithe() = card(
        name = "Steppeclan Tithe",
        cost = "{1}{W}",
        type = "Instant",
        text = "Target player sacrifices an enchantment of their choice. Bolster 1. (Choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(and(enchantment, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.Target("player")))), n(1), n(1)),
                bind = "sacrificed", chooser = Players.Target("player")),
            doing(Effect.Sacrifice(Objects.Bound("sacrificed"))),
            bolster(1),
            targets = listOf(targetPlayer),
        ),
    )

    // CR 700.4, 603.6c
    @Test
    fun dunewingCaptain() = card(
        name = "Dunewing Captain",
        cost = "{3}{W}",
        type = "Creature — Bird Soldier",
        pt = "2/2",
        text = """
            Flying
            When this creature dies, bolster 2. (Choose a creature with the least toughness among creatures you control and put two +1/+1 counters on it.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(diesSelf, bolster(2)),
    )

    // CR 107.3c: X is what the text defines, counted as the ability resolves (CR 608.2h)
    @Test
    fun scaleboundGeneral() = card(
        name = "Scalebound General",
        cost = "{3}{W}",
        type = "Creature — Human Warrior",
        pt = "2/3",
        text = "At the beginning of your end step, bolster X, where X is the number of tapped creatures you control. (Choose a creature with the least toughness among creatures you control and put X +1/+1 counters on it.)",
    ) parsesTo abilities(
        triggered(yourEndStep, bolster(count(and(tapped, creature, you)))),
    )

    // CR 508.3a: once for each Dragon that attacks, itself included
    @Test
    fun dromaskaTheUndying() = card(
        name = "Dromaska, the Undying",
        cost = "{3}{G}{W}",
        type = "Legendary Creature — Dragon",
        pt = "5/5",
        text = """
            Flying
            Whenever a Dragon you control attacks, bolster 2. (Choose a creature with the least toughness among creatures you control and put two +1/+1 counters on it.)
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Attack(and(sub("Dragon"), you))), bolster(2)),
    )

    // CR 508.5: the player the attacking creature attacks, not this one's
    @Test
    fun veteranScaleguard() = card(
        name = "Veteran Scaleguard",
        cost = "{4}{W}",
        type = "Creature — Human Soldier",
        pt = "2/3",
        text = """
            When this creature enters, bolster 2. (Choose a creature with the least toughness among creatures you control and put two +1/+1 counters on it.)
            Whenever a creature you control with a +1/+1 counter on it attacks, tap target creature defending player controls.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, bolster(2)),
        triggered(on(EventPattern.Attack(and(creature, you, ObjectFilter.HasCounter(p1p1, 1)))), tapIt(target("creature")),
            targets = listOf(slot("creature",
                and(creature, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.EventObject(EventRole.Object)))))))),
    )

    // CR 119.3
    @Test
    fun valorsDue() = card(
        name = "Valor's Due",
        cost = "{2}{W}",
        type = "Instant",
        text = "You gain 4 life. Bolster 2. (Choose a creature with the least toughness among creatures you control and put two +1/+1 counters on it.)",
    ) parsesTo abilities(
        spell(gainLife(4), bolster(2)),
    )

    // CR 701.23a, 701.24a
    @Test
    fun chartTheBarrens() = card(
        name = "Chart the Barrens",
        cost = "{2}{G}",
        type = "Sorcery",
        text = "Search your library for a basic land card, put it onto the battlefield tapped, then shuffle. Bolster 1. (Choose a creature with the least toughness among creatures you control and put a +1/+1 counter on it.)",
    ) parsesTo abilities(
        spell(search(basicLand()), move(Objects.Bound("found"), Zone.Battlefield, tapped = true), shuffle, bolster(1)),
    )

    // ---- Ferocious

    // CR 508.1d; 113.6k: the ability works in the graveyard; 603.4 (an intervening if), 118.12 (paid as it resolves)
    @Test
    fun cinderwakePhoenix() = card(
        name = "Cinderwake Phoenix",
        cost = "{1}{R}{R}",
        type = "Creature — Phoenix",
        pt = "2/2",
        text = """
            Flying, haste
            This creature attacks each combat if able.
            Ferocious — At the beginning of combat on your turn, if you control a creature with power 4 or greater, you may pay {R}. If you do, return this card from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        Keyword.Haste,
        static(Mechanic.MustAttack()),
        triggered(beginningOfCombatOnYourTurn,
            Step.Pay(cost(mana("{R}")), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), move(Objects.Self, Zone.Battlefield, postBind = "returned")),
            interveningIf = ferocious, abilityWord = "Ferocious", functionsIn = listOf(Zone.Graveyard)),
    )

    // CR 614.1c, 614.12
    @Test
    fun borderlandMastodon() = card(
        name = "Borderland Mastodon",
        cost = "{2}{G}",
        type = "Creature — Elephant",
        pt = "3/2",
        text = "Ferocious — This creature enters with a +1/+1 counter on it if you control a creature with power 4 or greater.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
            modify = listOf(Modification.EntersWithCounters(p1p1, n(1)))), condition = ferocious).copy(abilityWord = "Ferocious"),
    )

    // CR 510.2, 120.3: the counter goes on the creature that dealt the damage; 608.2h: counted as the ability resolves
    @Test
    fun shamanOfTheLongHunt() = card(
        name = "Shaman of the Long Hunt",
        cost = "{3}{R}",
        type = "Creature — Orc Shaman",
        pt = "4/2",
        text = """
            Haste
            Whenever a creature you control deals combat damage to a player, put a +1/+1 counter on it.
            Ferocious — {2}{G/U}{G/U}: Draw a card for each creature you control with power 4 or greater.
        """,
    ) parsesTo abilities(
        Keyword.Haste,
        triggered(on(EventPattern.Damage(and(creature, you), RecipientFilter(players = PlayerFilter.Any), combat = true)),
            counters(Objects.EventObject(EventRole.Source))),
        activated(manaCost("{2}{G/U}{G/U}"), doing(Effect.Draw(Players.You, count(fierceOnes)))).copy(abilityWord = "Ferocious"),
    )

    // CR 608.2c, 608.2h: the creatures are counted for the life after the cards are drawn
    @Test
    fun shamansEpiphany() = card(
        name = "Shaman's Epiphany",
        cost = "{3}{G}{G}",
        type = "Sorcery",
        text = """
            Draw a card for each creature you control.
            Ferocious — You gain 4 life for each creature you control with power 4 or greater.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Draw(Players.You, count(creatureYouControl)))),
        ferociousSpell(doing(Effect.GainLife(Players.You, Value.Times(count(fierceOnes), 4)))),
    )

    // CR 608.2c: "that creature" is the target; 702.4, 702.19
    @Test
    fun frostclawBattleFury() = card(
        name = "Frostclaw Battle Fury",
        cost = "{1}{R}",
        type = "Instant",
        text = """
            Target creature gains double strike until end of turn.
            Ferocious — That creature also gains trample until end of turn if you control a creature with power 4 or greater.
        """,
    ) parsesTo abilities(
        spell(
            gains(target("creature"), Keyword.DoubleStrike),
            ifThen(ferocious, gains(target("creature"), Keyword.Trample)),
            targets = listOf(creatureSlot),
        ),
    )

    // CR 605.1a: two mana abilities; 602.5 (the second only while the condition holds)
    @Test
    fun whispererOfTheThaw() = card(
        name = "Whisperer of the Thaw",
        cost = "{1}{G}",
        type = "Creature — Human Shaman",
        pt = "0/2",
        text = """
            {T}: Add {G}.
            Ferocious — {T}: Add {G}{G}. Activate only if you control a creature with power 4 or greater.
        """,
    ) parsesTo abilities(
        addOne("{G}"),
        (addOne("{G}{G}") as Ability.Activated).copy(rules = anyTime.copy(condition = ferocious), abilityWord = "Ferocious"),
    )

    // CR 615.12, 608.2c: the damage can't be prevented by the time the spell deals its own
    @Test
    fun feralGash() = card(
        name = "Feral Gash",
        cost = "{R}",
        type = "Instant",
        text = """
            Ferocious — If you control a creature with power 4 or greater, damage can't be prevented this turn.
            Feral Gash deals 2 damage to any target.
        """,
    ) parsesTo abilities(
        ferociousSpell(
            ifThen(ferocious, forTheTurn(Mechanic.DamageCantBePrevented(EventPattern.Damage(ObjectFilter.Any, RecipientFilter())))),
            damage(2, toAny),
            targets = listOf(anyTarget),
        ),
    )

    // CR 608.2c: the later text replaces the earlier; 615.1a
    @Test
    fun galesOfTheHighPeaks() = card(
        name = "Gales of the High Peaks",
        cost = "{1}{G}",
        type = "Instant",
        text = """
            Prevent all combat damage that would be dealt this turn.
            Ferocious — If you control a creature with power 4 or greater, instead prevent all combat damage that would be dealt this turn by creatures your opponents control.
        """,
    ) parsesTo abilities(
        ferociousSpell(ifThen(ferocious,
            forTheTurn(Mechanic.Prevention(EventPattern.Damage(creatureOpponentControls, RecipientFilter(), combat = true))),
            otherwise = listOf(forTheTurn(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Any, RecipientFilter(), combat = true)))))),
    )
}
