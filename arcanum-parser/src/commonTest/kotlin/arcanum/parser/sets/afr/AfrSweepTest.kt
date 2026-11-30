package arcanum.parser.sets.afr

import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AFR sweep: siblings of the set's parser fixes, probed with invented cards (each passes now and stays as a regression test). */
class AfrSweepTest {
    private val sacrificed = Objects.Bound("sacrificed")
    private fun sacrificeAnother() = Step.Pay(arcanum.api.Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(and(another, creature), count = n(1)),
        preBind = "sacrificed"))), payer = Players.You, bind = "paid")
    private fun minus(v: Value) = Value.Times(v, -1)
    private val treasureSpent = Condition.Compare(Value.ManaSpent(of = Objects.EventObject(EventRole.Before), source = sub("Treasure")), Comparison.Greater, n(0))

    // CR 603.12, 608.2h: sibling of Tiger-Tribe Hunter's fix (afr chunk 06): "the sacrificed creature" only in a "where X is" clause still names
    // the creature the optional sacrifice chose, as it last existed (it was left unnamed, so X read nothing)
    @Test
    fun ridgebackOffererNamesTheSacrificeInWhereX() = card(
        name = "Ridgeback Offerer",
        cost = "{2}{B}",
        type = "Creature — Boar",
        pt = "3/3",
        text = "Whenever this creature attacks, you may sacrifice another creature. When you do, target creature gets -X/-X until end of turn, where X is the sacrificed creature's power.",
    ) parsesTo abilities(
        triggered(attacksSelf, sacrificeAnother(), ifThen(Condition.Did("paid"),
            reflexive(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(minus(power(sacrificed)), minus(power(sacrificed)))),
                targets = listOf(slot("creature", creature))))),
    )

    // CR 603.12, 608.2h: the same in a spell
    @Test
    fun emberedOfferingNamesTheSacrificeInWhereX() = card(
        name = "Embered Offering",
        cost = "{1}{G}",
        type = "Sorcery",
        text = "You may sacrifice a creature. When you do, target creature gets +X/+X until end of turn, where X is the sacrificed creature's power.",
    ) parsesTo abilities(
        spell(Step.Pay(arcanum.api.Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(creature, count = n(1)), preBind = "sacrificed"))), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), reflexive(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(power(sacrificed), power(sacrificed))),
                targets = listOf(slot("creature", creature))))),
    )

    // CR 603.10a, 608.2h, 106.3: sibling of afr chunk 14's fix: in a dies trigger "it" of "mana from a Treasure was spent to cast it" is the
    // creature as it last existed on the battlefield (a zone change names it Before), not a cast trigger's spell (which the event lacks)
    @Test
    fun coinSwornMournerReadsTheDeadCreaturesTreasureMana() = card(
        name = "Coin-Sworn Mourner",
        cost = "{2}{R}",
        type = "Creature — Goblin",
        pt = "2/2",
        text = "Whenever another creature you control dies, if mana from a Treasure was spent to cast it, create a Treasure token.",
    ) parsesTo abilities(
        triggered(on(EventPattern.ZoneChange(and(another, creature, you), from = Zone.Battlefield, to = Zone.Graveyard)), createTreasure(),
            interveningIf = treasureSpent),
    )

    // CR 603.10a, 106.3: the same in this creature's own dies trigger
    @Test
    fun hoardwatchGhoulReadsItsOwnTreasureMana() = card(
        name = "Hoardwatch Ghoul",
        cost = "{2}{B}",
        type = "Creature — Zombie",
        pt = "2/2",
        text = "When this creature dies, if mana from a Treasure was spent to cast it, create a Treasure token.",
    ) parsesTo abilities(
        triggered(diesSelf, createTreasure(), interveningIf = treasureSpent),
    )

    // CR 608.2c: sibling of Cleric Class's fix (afr chunk 16): in a trigger on a land entering, "that creature" is the creature card the
    // ability returned (the land can't be a creature here), as it is on the battlefield (CR 400.7)
    @Test
    fun burrowfieldRestorerGainsTheReturnedCreaturesToughness() = card(
        name = "Burrowfield Restorer",
        cost = "{3}{W}",
        type = "Creature — Human Cleric",
        pt = "2/3",
        text = "Landfall — Whenever a land you control enters, return target creature card with mana value 2 or less from your graveyard to the battlefield. You gain life equal to that creature's toughness.",
    ) parsesTo abilities(
        triggered(landfall, move(target("card"), Zone.Battlefield, postBind = "moved-card"),
            doing(arcanum.api.Effect.GainLife(Players.You, toughness(Objects.Bound("moved-card")))),
            targets = listOf(slot("card", inYourGraveyard(creature, manaValue(Comparison.AtMost, 2)))), abilityWord = "Landfall"),
    )

    // CR 109.5 (rulings register: "other" is other than the target, the subject): sibling of Paladin Class's fix (afr chunk 08) in other
    // wordings: a spell's target
    @Test
    fun rallyingChorusCountsCreaturesOtherThanTheTarget() = card(
        name = "Rallying Chorus",
        cost = "{1}{G}",
        type = "Instant",
        text = "Target creature gets +1/+1 until end of turn for each other creature you control.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(count(and(not(ObjectFilter.Is(target("creature"))), creature, you)),
            count(and(not(ObjectFilter.Is(target("creature"))), creature, you)))), targets = listOf(slot("creature", creature))),
    )

    // CR 109.5: an attack trigger's target and a counted subtype ("each other attacking Knight": other than the target, not this Knight)
    @Test
    fun vanguardHeraldCountsKnightsOtherThanTheTarget() = card(
        name = "Vanguard Herald",
        cost = "{2}{W}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = "Whenever this creature attacks, target attacking creature gets +1/+0 until end of turn for each other attacking Knight.",
    ) parsesTo abilities(
        triggered(attacksSelf, untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(count(and(not(ObjectFilter.Is(target("creature"))), attacking, sub("Knight"))), n(0))),
            targets = listOf(slot("creature", and(attacking, creature)))),
    )

    // CR 109.5: an activated ability's target, though this Elf is an Elf too
    @Test
    fun grovecallCaptainCountsElvesOtherThanTheTarget() = card(
        name = "Grovecall Captain",
        cost = "{2}{G}",
        type = "Creature — Elf Warrior",
        pt = "2/2",
        text = "{T}: Target creature gets +1/+1 until end of turn for each other Elf you control.",
    ) parsesTo abilities(
        activated(cost(tap), untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(count(and(not(ObjectFilter.Is(target("creature"))), sub("Elf"), you)),
            count(and(not(ObjectFilter.Is(target("creature"))), sub("Elf"), you)))), targets = listOf(slot("creature", creature))),
    )

    // CR 109.5, 303.4: an Aura's subject, the enchanted creature ("other creature": the Aura isn't one, so the enchanted creature isn't counted)
    @Test
    fun mantleOfTheFlockCountsCreaturesOtherThanTheEnchantedOne() = card(
        name = "Mantle of the Flock",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = "Enchant creature\nEnchanted creature gets +1/+1 for each other creature you control.",
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.ModifyPowerToughness(count(and(not(ObjectFilter.Is(enchanted)), creature, you)), count(and(not(ObjectFilter.Is(enchanted)), creature, you))),
            affects = enchanted),
    )

    // CR 608.2c (rulings register, Treasure Chest): sibling of the "Otherwise" fix when the optional action is a plain "you may": a declined
    // land goes to the hand too
    @Test
    fun seedbankAugurPutsADeclinedLandIntoTheHand() = card(
        name = "Seedbank Augur",
        cost = "{2}{G}",
        type = "Creature — Elf Druid",
        pt = "2/2",
        text = "When this creature enters, reveal the top card of your library. If it's a land card, you may put it onto the battlefield tapped. Otherwise, put that card into your hand.",
    ) parsesTo abilities(
        triggered(entersSelf,
            doing(arcanum.api.Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            ifThen(Condition.ObjectMatches(Objects.Bound("revealed"), land),
                Step.Pay(steps = listOf(move(Objects.Bound("revealed"), Zone.Battlefield, tapped = true)), payer = Players.You, bind = "optional"),
                ifThen(Condition.Not(Condition.Did("optional")), move(Objects.Bound("revealed"), Zone.Hand)),
                otherwise = listOf(move(Objects.Bound("revealed"), Zone.Hand)))),
    )
}
