package arcanum.parser.sets.ktk

import arcanum.api.Ability
import arcanum.api.ActivationRules
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Timing
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Khans of Tarkir chunk 03: raid (an ability word, CR 207.2c), "if you attacked this turn". */
class KtkChunk03RaidTest {
    // CR 603.7b (each triggers on the next such spell only), 707.10c, 608.2c: with raid a second delayed trigger, which copies the same spell again
    @Test
    fun hordeHowl() {
        val copyNext = doing(Effect.CreateDelayedTrigger(
            trigger = youCast(and(or(instant, sorcery), spellFilter)),
            instructions = Instructions(steps = listOf(
                doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = true)),
            )),
            duration = Duration.EndOfTurn,
        ))
        card(
            name = "Horde Howl",
            cost = "{2}{R}",
            type = "Sorcery",
            text = """
                When you next cast an instant or sorcery spell this turn, copy that spell. You may choose new targets for the copy.
                Raid — If you attacked this turn, when you next cast an instant or sorcery spell this turn, copy that spell an additional time. You may choose new targets for the copy.
            """,
        ) parsesTo abilities(
            spell(copyNext),
            spell(ifThen(raid, copyNext)).copy(abilityWord = RAID),
        )
    }

    // CR 608.2c (the later text replaces the earlier), 615.12 (the raid damage can't be prevented)
    // The later paragraph is read into the one spell ability, which keeps no ability word (it has no rules meaning, CR 207.2c)
    @Test
    fun hailOfQuarrels() = card(
        name = "Hail of Quarrels",
        cost = "{3}{R}{R}",
        type = "Sorcery",
        text = """
            Hail of Quarrels deals 4 damage to any target.
            Raid — If you attacked this turn, instead Hail of Quarrels deals 5 damage to that permanent or player and the damage can't be prevented.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(raid, doing(Effect.DealDamage(toAny, n(5), Objects.Self, cantBePrevented = true)), otherwise = listOf(damage(4, toAny))),
            targets = listOf(anyTarget),
        ),
    )

    // CR 603.6a, 608.2c: no intervening "if", so it always triggers and asks as it resolves
    @Test
    fun boastfulTuskbrute() = card(
        name = "Boastful Tuskbrute",
        cost = "{3}{B}",
        type = "Creature — Orc Warrior",
        pt = "4/5",
        text = "Raid — When this creature enters, you lose 4 life unless you attacked this turn.",
    ) parsesTo abilities(
        triggered(entersSelf, ifThen(Condition.Not(raid), loseLife(4)), abilityWord = RAID),
    )

    /** The audit's doubt: no graveyard zone stated. The engine takes it from the move of this card onto the battlefield (CR 113.6m). */
    // CR 509.1b, 602.5b (the activation condition), 113.6m
    @Test
    fun gorespatteredChallenger() = card(
        name = "Gorespattered Challenger",
        cost = "{B}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = """
            This creature can't block.
            Raid — {1}{B}: Return this card from your graveyard to the battlefield. Activate only if you attacked this turn.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBlock(ObjectFilter.Any)),
        Ability.Activated(
            abilityWord = RAID,
            cost = manaCost("{1}{B}"),
            instructions = Instructions(steps = listOf(move(Objects.Self, Zone.Battlefield, postBind = "returned"))),
            rules = ActivationRules(condition = raid, timing = Timing.Any, activatedBy = PlayerFilter.You),
        ),
    )

    // CR 603.4, 111.4
    @Test
    fun steppeChieftain() = card(
        name = "Steppe Chieftain",
        cost = "{2}{W}",
        type = "Creature — Human Warrior",
        pt = "2/3",
        text = "Raid — When this creature enters, if you attacked this turn, create a 1/1 white Warrior creature token.",
    ) parsesTo abilities(
        raidEnters(create(creatureToken("Warrior", listOf(Color.White), 1, 1))),
    )

    // CR 614.1c, 603.4, 701.9a
    @Test
    fun steppeSkullseeker() = card(
        name = "Steppe Skullseeker",
        cost = "{1}{B}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = """
            This creature enters tapped.
            Raid — When this creature enters, if you attacked this turn, target opponent discards a card.
        """,
    ) parsesTo abilities(
        entersTapped,
        raidEnters(discard(1, Players.Target("opponent")), targets = listOf(targetOpponent)),
    )

    // CR 603.4, 106.4
    @Test
    fun steppeWarcaller() = card(
        name = "Steppe Warcaller",
        cost = "{3}{R}",
        type = "Creature — Orc Shaman",
        pt = "3/3",
        text = "Raid — When this creature enters, if you attacked this turn, add {R}{W}{B}.",
    ) parsesTo abilities(
        raidEnters(doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}{W}{B}")!!)), Players.You))),
    )

    // CR 603.4, 202.3
    @Test
    fun punctualClanmate() = card(
        name = "Punctual Clanmate",
        cost = "{3}{W}",
        type = "Creature — Human Warrior",
        pt = "3/2",
        text = "Raid — When this creature enters, if you attacked this turn, return target creature card with mana value 2 or less from your graveyard to the battlefield.",
    ) parsesTo abilities(
        raidEnters(move(target("card"), Zone.Battlefield),
            targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 2))))),
    )

    // CR 614.1c (whether you attacked is asked as it enters), 509.1b
    @Test
    fun rollCallHopeful() = card(
        name = "Roll-Call Hopeful",
        cost = "{1}{R}",
        type = "Creature — Human Warrior",
        pt = "2/1",
        text = """
            Raid — This creature enters with a +1/+1 counter on it if you attacked this turn.
            This creature can't be blocked by creatures with power 1 or less.
        """,
    ) parsesTo abilities(
        Ability.Static(
            listOf(Mechanic.Replacement(
                EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
                modify = listOf(Modification.EntersWithCounters(p1p1, n(1))),
            )),
            affects = Affected.Objects(Objects.Self),
            condition = raid,
            abilityWord = RAID,
        ),
        static(Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 1)))),
    )

    // CR 603.4, 111.4, 508.1 (every attacking creature counts, whoever controls it)
    @Test
    fun windborneCompanion() = card(
        name = "Windborne Companion",
        cost = "{3}{W}{W}",
        type = "Creature — Bird",
        pt = "3/4",
        text = """
            Flying
            Raid — When this creature enters, if you attacked this turn, create a 3/4 white Bird creature token with flying.
            Whenever this creature attacks, you gain 1 life for each attacking creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        raidEnters(create(creatureToken("Bird", listOf(Color.White), 3, 4, listOf(Keyword.Flying)))),
        triggered(attacksSelf, doing(Effect.GainLife(Players.You, count(and(attacking, creature))))),
    )
}
