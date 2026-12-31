package arcanum.parser.sets.znr

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** ZNR chunk 09: test-only cards. Invented names, the real cards' oracle text. */
class ZnrChunk09ApplyTest {
    private fun landFace(name: String, color: String) = card(
        name = name, cost = null, type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {$color}.
        """,
    ) to abilities(entersTapped, activated(cost(tap), add(ManaKind.Fixed(ManaCost.parse("{$color}")!!))))

    // CR 712.2, 305.7, 611.2 (a creature group, opponents', until end of turn)
    @Test
    fun bayanVeil() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Bayan Veil", cost = "{1}{U}", type = "Instant",
            text = "Creatures your opponents control get -2/-0 until end of turn.") to abilities(spell(untilEndOfTurn(Objects.Each(creatureOpponentControls), pt(-2, 0)))),
        landFace("Bayan Coast", "U"),
    )

    // CR 608.2c (an if-clause on a condition of the controller)
    @Test
    fun frostbiteSnare() = card(name = "Frostbite Snare", cost = "{U}", type = "Instant",
        text = "Target creature gets -4/-0 until end of turn. If you control a Wizard, draw a card.") parsesTo abilities(spell(pump(target("creature"), -4, 0), ifThen(Condition.Exists(and(sub("Wizard"), you), atLeast = 1), draw(1)), targets = listOf(slot("creature", creature))))

    // CR 502.3 (untap step), 509.3b (blocks a creature)
    @Test
    fun acolyteOfColdDeeps() = card(name = "Acolyte of Cold Deeps", cost = "{1}{U}", type = "Creature — Merfolk Cleric", pt = "1/3",
        text = "Whenever this creature blocks a creature, that creature doesn't untap during its controller's next untap step.") parsesTo abilities(triggered(on(EventPattern.Block(ObjectFilter.Is(Objects.Self), creature, perAttacker = true)), doing(Effect.ApplyMechanics(listOf(Mechanic.DoesntUntap), Affected.Objects(Objects.EventObject(EventRole.OtherCombatant)), Duration.ThroughNextStep(TurnStep.Untap, Players.ControllerOf(Objects.EventObject(EventRole.OtherCombatant)))))))

    // CR 509.1b (can't block)
    @Test
    fun gormaFedanScout() = card(name = "Gorma Fedan Scout", cost = "{1}{R}", type = "Creature — Human Warrior", pt = "2/2",
        text = "Whenever this creature attacks, target creature an opponent controls with power less than or equal to the number of Warriors you control can't block this turn.") parsesTo abilities(triggered(attacksSelf, untilEndOfTurn(target("creature"), Mechanic.CantBlock(ObjectFilter.Any)), targets = listOf(slot("creature", and(creature, opponents, ObjectFilter.Power(Comparison.AtMost, Value.Count(Objects.Each(and(sub("Warrior"), you)))))))))

    // CR 601.2f, 117.7 (a cost reduction counted as the ability resolves)
    @Test
    fun zakaBoilChaser() = card(name = "Zaka, Boil Chaser", cost = "{U}{R}", type = "Legendary Creature — Human Wizard", pt = "1/2",
        text = """
            Flying, haste
            {T}: The next instant or sorcery spell you cast this turn costs {X} less to cast, where X is the number of Wizards you control as this ability resolves.
        """) parsesTo abilities(Keyword.Flying, Keyword.Haste, activated(cost(tap), doing(Effect.ApplyMechanics(listOf(Mechanic.CostChange(and(or(instant, sorcery), spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, Value.Count(Objects.Each(and(sub("Wizard"), you)))))), Affected.NextSpells(and(or(instant, sorcery), spellFilter, you), 1), Duration.EndOfTurn))))

    @Test
    fun mekindiSurge() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Mekindi Surge", cost = "{3}{W}{W}", type = "Sorcery",
            text = "Creatures you control get +2/+2 until end of turn.") to abilities(spell(untilEndOfTurn(Objects.Each(creatureYouControl), pt(2, 2)))),
        landFace("Mekindi Flats", "W"),
    )

    @Test
    fun steadfastBlow() = card(name = "Steadfast Blow", cost = "{W}", type = "Instant",
        text = "Target creature gets +2/+2 until end of turn. If it's a Warrior, you may attach an Equipment you control to it.") parsesTo abilities(spell(pump(target("creature"), 2, 2), ifThen(Condition.ObjectMatches(target("creature"), sub("Warrior")), Step.Choose(Choice.Objects(and(equipment, you, ObjectFilter.AttachableTo(target("creature"))), n(0), n(1)), bind = "equipment", chooser = Players.You), doing(Effect.Attach(Objects.Bound("equipment"), Recipients(objects = target("creature"))))), targets = listOf(slot("creature", creature))))

    @Test
    fun sejiriWard() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Sejiri Ward", cost = "{1}{W}", type = "Instant",
            text = "Target creature you control gains protection from the color of your choice until end of turn.") to abilities(spell(Step.Choose(Choice.Color(), bind = "color", chooser = Players.You), gains(target("creature"), Keyword.Protection(ObjectFilter.OfColor(ColorRef.Chosen("color")))), targets = listOf(slot("creature", creatureYouControl)))),
        landFace("Sejiri Ice", "W"),
    )

    @Test
    fun songMadTheft() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Song-Mad Theft", cost = "{3}{R}{R}", type = "Sorcery",
            text = "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.") to abilities(spell(untilEndOfTurn(target("creature"), Mechanic.ControlledBy(Players.You)), doing(Effect.Untap(target("creature"))), gains(target("creature"), Keyword.Haste), targets = listOf(slot("creature", creature)))),
        landFace("Song-Mad Rubble", "R"),
    )

    @Test
    fun delicateBlow() = card(name = "Delicate Blow", cost = "{1}{B}", type = "Instant",
        text = """
            Choose one or both —
            • Target creature gets -1/-1 until end of turn.
            • Put a +1/+1 counter on target creature.
        """) parsesTo abilities(Ability.Spell(Instructions(modes = modes(mode(pump(target("creature"), -1, -1), targets = listOf(slot("creature", creature))), mode(counters(target("creature"), 1), targets = listOf(slot("creature", creature))), min = 1, max = 2))))

    @Test
    fun sureHandedInfiltrator() = card(name = "Sure-Handed Infiltrator", cost = "{3}{U}", type = "Creature — Merfolk Rogue", pt = "2/3",
        text = """
            Tap another untapped Rogue you control: This creature can't be blocked this turn.
            Whenever this creature deals combat damage to a player, draw a card.
        """) parsesTo abilities(activated(cost(CostPart.TapObjects(CostObjects.Choose(and(another, sub("Rogue")), count = n(1)))), untilEndOfTurn(Objects.Self, Mechanic.CantBeBlocked)), triggered(combatDamageToAPlayer, draw(1)))

    @Test
    fun ulmaraAdept() = card(name = "Ulmara Adept", cost = "{1}{U}{R}", type = "Creature — Merfolk Wizard", pt = "1/3",
        text = """
            Flying
            Whenever you cast an instant, sorcery, or Wizard spell, this creature gets +2/+0 until end of turn.
        """) parsesTo abilities(Keyword.Flying, triggered(youCast(or(instant, sorcery, sub("Wizard"))), pump(Objects.Self, 2, 0)))

    @Test
    fun ulmaraMage() = cardFaces(Layout.ModalDoubleFaced,
        card(name = "Ulmara Mage", cost = "{4}{U}", type = "Creature — Merfolk Wizard", pt = "4/3",
            text = "Whenever you cast an instant, sorcery, or Wizard spell, this creature gains flying until end of turn.") to abilities(triggered(youCast(or(instant, sorcery, sub("Wizard"))), gains(Objects.Self, Keyword.Flying))),
        landFace("Ulmara Heights", "U"),
    )
}
