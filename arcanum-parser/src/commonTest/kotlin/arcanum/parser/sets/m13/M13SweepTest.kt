package arcanum.parser.sets.m13

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Magic 2013 sweep: wordings next to the ones the set's fixes corrected, on invented cards. */
class M13SweepTest {
    private fun aura(name: String, text: String) = card(name = name, cost = "{1}{W}", type = "Enchantment — Aura", text = "Enchant creature\n$text")
    private fun equipment(name: String, text: String) = card(name = name, cost = "{2}", type = "Artifact — Equipment", text = text)
    private fun sorcery(name: String, text: String) = card(name = name, cost = "{1}{W}", type = "Sorcery", text = text)

    private fun lasting(duration: Duration, objects: Objects, vararg mechanics: Mechanic): Step =
        Step.Do(Effect.ApplyMechanics(mechanics.toList(), Affected.Objects(objects), duration))
    private fun regenerate(objects: Objects): Step = Step.Do(Effect.Action(KeywordAction.Regenerate(objects)))
    private val aCreature = slot("creature", creature)

    // ---- "it" after an instruction about the equipped or enchanted creature is that creature, never the Equipment or Aura (CR 608.2c)

    @Test
    fun aLaterSentencesItIsTheEquippedCreature() = equipment("Sweepwind Harness", """{2}: Untap equipped creature. It gains first strike until end of turn.
        |{1}: Put a +1/+1 counter on equipped creature. Put a flying counter on it.
        |{1}: Equipped creature gets +1/+0 until end of turn. It can't be blocked this turn.
        |At the beginning of combat on your turn, equipped creature gets +1/+0 until end of turn. It gains trample until end of turn.""".trimMargin()) parsesTo abilities(
        activated(manaCost("{2}"), untapIt(equipped), gains(equipped, Keyword.FirstStrike)),
        activated(manaCost("{1}"), counters(equipped), counters(equipped, kind = CounterKind.Keyword(Keyword.Flying))),
        activated(manaCost("{1}"), pump(equipped, 1, 0), untilEndOfTurn(equipped, Mechanic.CantBeBlocked)),
        triggered(beginningOfCombatOnYourTurn, pump(equipped, 1, 0), gains(equipped, Keyword.Trample)),
    )

    @Test
    fun aLaterSentencesItIsTheEnchantedCreature() = aura("Sweepwind Blessing", """When this Aura enters, put a +1/+1 counter on enchanted creature. It gains haste until end of turn.
        |{2}: Regenerate enchanted creature. It gains vigilance until end of turn.""".trimMargin()) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, counters(enchanted), gains(enchanted, Keyword.Haste)),
        activated(manaCost("{2}"), regenerate(enchanted), gains(enchanted, Keyword.Vigilance)),
    )

    @Test
    fun theSecondHalfsItIsTheEquippedCreature() = equipment("Brinesteel Harness", """{1}: Equipped creature gets +1/+1 until end of turn and it gains trample until end of turn.
        |{1}: Put a +1/+1 counter on equipped creature, then it gains trample until end of turn.
        |{1}: Until end of turn, equipped creature gets +1/+1 and it gains trample.""".trimMargin()) parsesTo abilities(
        activated(manaCost("{1}"), pump(equipped, 1, 1), gains(equipped, Keyword.Trample)),
        activated(manaCost("{1}"), counters(equipped), gains(equipped, Keyword.Trample)),
        activated(manaCost("{1}"), pump(equipped, 1, 1), gains(equipped, Keyword.Trample)),
    )

    // CR 608.2c, 118.12: what was done to the equipped creature names it for the "If you do" that follows, and for the trigger of a "When you do" (CR 603.12)
    @Test
    fun afterIfYouDoItIsTheEquippedCreature() = equipment("Tithewind Harness", """At the beginning of combat on your turn, you may put a +1/+1 counter on equipped creature. If you do, it gains haste until end of turn.
        |At the beginning of combat on your turn, you may pay {2}. If you do, put a +1/+1 counter on equipped creature and it gains haste until end of turn.
        |At the beginning of combat on your turn, put a +1/+1 counter on equipped creature. When you do, it gains haste until end of turn.""".trimMargin()) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn, Step.Pay(steps = listOf(counters(equipped)), bind = "paid", payer = Players.You), ifThen(Condition.Did("paid"), gains(equipped, Keyword.Haste))),
        triggered(beginningOfCombatOnYourTurn, Step.Pay(manaCost("{2}"), bind = "paid", payer = Players.You),
            ifThen(Condition.Did("paid"), counters(equipped), gains(equipped, Keyword.Haste))),
        triggered(beginningOfCombatOnYourTurn, Step.Do(Effect.PutCounters(equipped, p1p1, n(1), postBind = "done this way")),
            ifThen(Condition.NonEmpty("done this way"), reflexive(gains(equipped, Keyword.Haste)))),
    )

    // CR 608.2c: in a trigger about another object too, the creature named last, not the one that died
    @Test
    fun itAfterTheEquippedCreatureIsNotTheTriggersObject() = equipment("Gravewake Harness", """Whenever another creature you control dies, put a +1/+1 counter on equipped creature. It gains trample until end of turn.
        |Whenever another creature you control dies, you may put a +1/+1 counter on equipped creature. If you do, it gains trample until end of turn.
        |Whenever another creature you control dies, put a +1/+1 counter on equipped creature, then it gains trample until end of turn.
        |Whenever a creature dies, put a +1/+1 counter on equipped creature. If equipped creature is a Goblin, put two +1/+1 counters on it instead.""".trimMargin()) parsesTo abilities(
        triggered(dies(and(another, creature, you)), counters(equipped), gains(equipped, Keyword.Trample)),
        triggered(dies(and(another, creature, you)), Step.Pay(steps = listOf(counters(equipped)), bind = "paid", payer = Players.You),
            ifThen(Condition.Did("paid"), gains(equipped, Keyword.Trample))),
        triggered(dies(and(another, creature, you)), counters(equipped), gains(equipped, Keyword.Trample)),
        triggered(dies(creature), ifThen(Condition.ObjectMatches(equipped, sub("Goblin")), counters(equipped, 2), otherwise = listOf(counters(equipped)))),
    )

    // CR 608.2c, 603.10a: "it" stays the trigger's object where the sentence before names that one or nothing else, and where "it was" asks what it had been
    @Test
    fun itStaysTheTriggersObjectWhereThatIsNamed() {
        val entered = Objects.EventObject(EventRole.After)
        equipment("Kinsworn Harness", """Whenever another creature you control enters, tap equipped creature and untap that creature. It gains haste until end of turn.
            |Whenever another creature you control enters, you gain 1 life. It gains haste until end of turn.
            |Whenever another creature you control dies, put a +1/+1 counter on equipped creature. If it was a Goblin, draw a card.""".trimMargin()) parsesTo abilities(
            triggered(enters(and(another, creature, you)), tapIt(equipped), untapIt(entered), gains(entered, Keyword.Haste)),
            triggered(enters(and(another, creature, you)), gainLife(1), gains(entered, Keyword.Haste)),
            triggered(dies(and(another, creature, you)), counters(equipped), ifThen(Condition.ObjectMatches(Objects.EventObject(EventRole.Before), sub("Goblin")), draw(1))),
        )
    }

    // CR 608.2c, 608.2h: X is the creature's number; an Equipment has no power or toughness
    @Test
    fun whereXIsItsNumberIsTheEquippedCreatures() = equipment("Loadstone Harness", """{1}: Equipped creature gets +X/+0 until end of turn, where X is its toughness.
        |{1}: Put X +1/+1 counters on equipped creature, where X is its power.""".trimMargin()) parsesTo abilities(
        activated(manaCost("{1}"), untilEndOfTurn(equipped, Mechanic.ModifyPowerToughness(toughness(equipped), n(0)))),
        activated(manaCost("{1}"), counters(equipped, power(equipped))),
    )

    // CR 608.2c: the "if" at the end asks about the creature also in these instructions
    @Test
    fun ifAfterOtherInstructionsAsksAboutTheEnchantedCreature() = aura("Hollowreed Binding", """{2}: Return enchanted creature to its owner's hand if it's white.
        |At the beginning of your upkeep, untap enchanted creature if its power is 3 or greater.
        |{1}: Tap enchanted creature, then draw a card if it's legendary.""".trimMargin()) parsesTo abilities(
        enchant(creature),
        activated(manaCost("{2}"), ifThen(Condition.ObjectMatches(enchanted, ObjectFilter.OfColor(ColorRef.Literal(Color.White))), move(enchanted, Zone.Hand))),
        triggered(yourUpkeep, ifThen(Condition.ObjectMatches(enchanted, power(Comparison.AtLeast, 3)), untapIt(enchanted))),
        activated(manaCost("{1}"), tapIt(enchanted), ifThen(Condition.ObjectMatches(enchanted, legendary), draw(1))),
    )

    // ---- "[A], then [B] if [condition]": the "if" is about B only, asked after A (CR 608.2c)

    @Test
    fun theLastInstructionsIfLeavesTheFirstAlone() {
        sorcery("Candlewick Forethought", "Scry 1, then draw a card if you control a Goblin.") parsesTo abilities(
            spell(scry(1), ifThen(Condition.Exists(and(sub("Goblin"), you), atLeast = 1), draw(1))))
        sorcery("Candlewick Tempering", "Put a +1/+1 counter on target creature, then draw a card if its power is 4 or greater.") parsesTo abilities(
            spell(counters(target("creature")), ifThen(Condition.ObjectMatches(target("creature"), power(Comparison.AtLeast, 4)), draw(1)), targets = listOf(aCreature)))
    }

    // ---- a duration at the start of a sentence governs all of it (CR 611.2a)

    @Test
    fun aLeadingDurationGovernsBothHalves() {
        sorcery("Hourglass Fervor", "Until end of turn, target creature gets +2/+0 and that creature gains haste.") parsesTo abilities(
            spell(pump(target("creature"), 2, 0), gains(target("creature"), Keyword.Haste), targets = listOf(aCreature)))
        sorcery("Hourglass Dominion", "Until end of turn, you gain control of target creature and it gains haste.") parsesTo abilities(
            spell(untilEndOfTurn(target("creature"), Mechanic.ControlledBy(arcanum.api.Players.You)), gains(target("creature"), Keyword.Haste), targets = listOf(aCreature)))
        sorcery("Hourglass Grave", "Until end of turn, target creature gets +1/+1 and it becomes a Zombie in addition to its other types.") parsesTo abilities(
            spell(pump(target("creature"), 1, 1), untilEndOfTurn(target("creature"), Mechanic.SetTypes(addSubtypes = listOf(arcanum.api.SubtypeRef.Literal(Subtype("Zombie"))))),
                targets = listOf(aCreature)))
        sorcery("Hourglass Statuary", "Until end of turn, target creature gets +1/+1 and it gains defender and becomes a colorless artifact in addition to its other types.") parsesTo
            abilities(spell(pump(target("creature"), 1, 1), untilEndOfTurn(target("creature"), has(Keyword.Defender), Mechanic.SetColors(emptyList()),
                Mechanic.SetTypes(add = listOf(arcanum.api.CardType.Artifact))), targets = listOf(aCreature)))
    }

    // CR 611.2a: on its own, without a duration, the same words last for good
    @Test
    fun withoutADurationItLastsForGood() = sorcery("Basilisk Glare", "Put a petrification counter on target creature. It gains defender and becomes a colorless artifact " +
        "in addition to its other types.") parsesTo abilities(
        spell(counters(target("creature"), kind = CounterKind.Named("petrification")), lasting(Duration.Indefinitely, target("creature"), has(Keyword.Defender),
            Mechanic.SetColors(emptyList()), Mechanic.SetTypes(add = listOf(arcanum.api.CardType.Artifact))), targets = listOf(aCreature)))

    // ---- "those creatures" are the ones the step before was about, found before it changes them (CR 608.2c)

    @Test
    fun thoseCreaturesAreFoundBeforeTheyChange() {
        val small = Objects.Each(and(creature, you, power(Comparison.AtMost, 2)))
        val those = Objects.Bound("those")
        sorcery("Gathering Updraft", "Put a +1/+1 counter on each creature you control with power 2 or less. Untap those creatures.") parsesTo abilities(
            spell(Step.Bind(small, "those"), counters(small), untapIt(those)))
        sorcery("Gathering Stride", "Creatures you control with power 2 or less get +2/+2 until end of turn. Untap those creatures.") parsesTo abilities(
            spell(Step.Bind(small, "those"), pump(small, 2, 2), untapIt(those)))
        val flying = Objects.Each(and(creature, kw(Keyword.Flying), opponents))
        card(name = "Squallbinder Drake", cost = "{3}{R}", type = "Creature — Drake", text = "When this creature enters, it deals 1 damage to each creature with flying your " +
            "opponents control. Tap those creatures. Those creatures don't untap during their controllers' next untap steps.", pt = "2/2") parsesTo abilities(
            triggered(entersSelf, Step.Bind(flying, "those"), damage(1, toObjects(flying)), tapIt(those),
                lasting(Duration.ThroughNextStep(arcanum.api.TurnStep.Untap, arcanum.api.Players.ControllerOf(those)), those, Mechanic.DoesntUntap)))
    }
}
