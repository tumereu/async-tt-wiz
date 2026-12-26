package arcanum.parser.sets.akh

import arcanum.api.Comparison
import arcanum.api.Doubled
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** AKH sweep: siblings of the misreads the set's cards showed. Invented cards. */
class AkhSweepTest {
    private fun sorcery(name: String, text: String) = card(name = name, cost = "{2}{G}", type = "Sorcery", text = text)
    private fun enchantment(name: String, text: String) = card(name = name, cost = "{2}{G}", type = "Enchantment", text = text)
    private fun bear(name: String, text: String) = card(name = name, cost = "{2}{G}", type = "Creature — Bear", pt = "2/5", text = text)

    private fun plusX(objects: Objects, x: Value, y: Value = n(0)): Step = untilEndOfTurn(objects, Mechanic.ModifyPowerToughness(x, y))
    private fun returnExiledAtNextEndStep(back: Step): Step =
        doing(Effect.CreateDelayedTrigger(stepBegins(TurnStep.End, PlayerFilter.Any), Instructions(steps = listOf(back))))
    private val exiled: Objects = Objects.Bound("exiled")
    private val those: Objects = Objects.Bound("those")
    private val small = and(creature, you, power(Comparison.AtMost, 2))

    // ---- "its power" is the sentence's subject (Onward // Victory)

    // CR 608.2c, 608.2h: in an enters trigger too, "its" is the target that gets the bonus, not this creature
    @Test
    fun itsPowerInAnEntersTriggerIsTheTargets() = bear("Akh Echo Trainer",
        "When this creature enters, another target creature you control gets +X/+0 until end of turn, where X is its power.",
    ) parsesTo abilities(
        triggered(entersSelf, plusX(target("creature"), power(target("creature"))), targets = listOf(slot("creature", and(another, creature, you)))),
    )

    // CR 608.2c, 608.2h: and in this creature's attack trigger
    @Test
    fun itsPowerInAnAttackTriggerIsTheTargets() = bear("Akh Echo Charger",
        "Whenever this creature attacks, target creature you control gets +X/+X until end of turn, where X is its power.",
    ) parsesTo abilities(
        triggered(attacksSelf, plusX(target("creature"), power(target("creature")), power(target("creature"))), targets = listOf(slot("creature", creatureYouControl))),
    )

    // CR 608.2h: "This creature deals X damage to target creature, where X is its power.": the subject is this creature
    @Test
    fun itsPowerAfterThisCreatureDealsIsThisCreatures() = bear("Akh Echo Slinger",
        "{T}: This creature deals X damage to target creature, where X is its power.",
    ) parsesTo abilities(
        activated(cost(tap), damage(power(Objects.Self), toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 608.2h: a target that gets a bonus after another word order is still the subject
    @Test
    fun itsPowerOfUpToOneTarget() = sorcery("Akh Echo Surge", "Up to one target creature gets +X/+0 until end of turn, where X is its power.") parsesTo abilities(
        spell(plusX(target("creature"), power(target("creature"))), targets = listOf(slot("creature", creature, min = 0))),
    )

    // ---- A group named again after an instruction changed it (Gideon, Martial Paragon; In Oketra's Name)

    // CR 608.2c: those creatures are the ones that were tapped, though none is once they untap
    @Test
    fun thoseCreaturesAfterUntappingTheTappedOnes() = sorcery("Akh Second Wake",
        "Untap all tapped creatures you control. Those creatures get +1/+1 until end of turn.",
    ) parsesTo abilities(
        spell(Step.Bind(Objects.Each(and(tapped, creature, you)), "those"), untapIt(Objects.Each(and(tapped, creature, you))), pump(those, 1, 1)),
    )

    // CR 608.2c: "They gain …" alike, in a trigger
    @Test
    fun theyGainAfterUntappingTheTappedOnes() = enchantment("Akh Morning Watch",
        "At the beginning of your upkeep, untap all tapped creatures you control. They gain vigilance until end of turn.",
    ) parsesTo abilities(
        triggered(yourUpkeep, Step.Bind(Objects.Each(and(tapped, creature, you)), "those"), untapIt(Objects.Each(and(tapped, creature, you))),
            gains(those, Keyword.Vigilance)),
    )

    // CR 608.2c: the counter takes a creature out of "power 2 or less"
    @Test
    fun thoseCreaturesAfterCountersGrewThem() = sorcery("Akh Nurture the Small",
        "Put a +1/+1 counter on each creature you control with power 2 or less. Untap those creatures.",
    ) parsesTo abilities(
        spell(Step.Bind(Objects.Each(small), "those"), counters(Objects.Each(small)), untapIt(those)),
    )

    // CR 608.2c: so does a bonus
    @Test
    fun thoseCreaturesAfterABonusGrewThem() = sorcery("Akh Rouse the Small",
        "Creatures you control with power 2 or less get +2/+2 until end of turn. Untap those creatures.",
    ) parsesTo abilities(
        spell(Step.Bind(Objects.Each(small), "those"), pump(Objects.Each(small), 2, 2), untapIt(those)),
    )

    // CR 608.2c: in an ability of an enchantment, "other creatures" can't mean other than it, so other than the Zombies
    @Test
    fun otherCreaturesInAnEnchantmentsAbility() = enchantment("Akh Lantern Procession",
        "{2}: Zombies you control get +2/+1 until end of turn. Other creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        activated(manaCost("{2}"), Step.Bind(Objects.Each(and(sub("Zombie"), you)), "group"), pump(Objects.Each(and(sub("Zombie"), you)), 2, 1),
            pump(Objects.Each(and(not(ObjectFilter.Is(Objects.Bound("group"))), creature, you)), 1, 1)),
    )

    // CR 608.2c: and in a trigger; the group is the one before it grew
    @Test
    fun otherCreaturesInAnEnchantmentsTrigger() = enchantment("Akh Blessing of the Meek",
        "Whenever you gain life, creatures you control with power 2 or less get +2/+2 until end of turn. Other creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        triggered(on(EventPattern.GainLife(PlayerFilter.You)), Step.Bind(Objects.Each(small), "group"), pump(Objects.Each(small), 2, 2),
            pump(Objects.Each(and(not(ObjectFilter.Is(Objects.Bound("group"))), creature, you)), 1, 1)),
    )

    // CR 109.2: a creature's own "other creatures" stays other than it
    @Test
    fun otherCreaturesInACreaturesAbilityAreOtherThanIt() = bear("Akh Lantern Bearer",
        "{2}: This creature gets +2/+1 until end of turn. Other creatures you control get +1/+1 until end of turn.",
    ) parsesTo abilities(
        activated(manaCost("{2}"), pump(Objects.Self, 2, 1), pump(Objects.Each(and(another, creature, you)), 1, 1)),
    )

    // ---- "that card" is the card just exiled (Vizier of Deferment)

    private val aCreatureEnters = enters(creature)
    private val artifactSlot = listOf(slot("artifact", artifact))
    private val exileIt = move(target("artifact"), Zone.Exile, postBind = "exiled")
    private val owner = Players.OwnerOf(Objects.Bound("exiled"))

    // CR 400.7, 603.7: the artifact, not the creature that entered; "tapped"
    @Test
    fun thatCardReturnsTappedAfterAMayExile() = bear("Akh Tolling Keeper",
        "Whenever a creature enters, you may exile target artifact. Return that card to the battlefield tapped under its owner's control at the beginning of the next end step.",
    ) parsesTo abilities(
        triggered(aCreatureEnters, Step.May(listOf(exileIt), player = Players.You),
            returnExiledAtNextEndStep(move(exiled, Zone.Battlefield, tapped = true, controller = owner)), targets = artifactSlot),
    )

    // CR 400.7, 603.7: to a hand
    @Test
    fun thatCardReturnsToItsOwnersHand() = bear("Akh Tolling Porter",
        "Whenever a creature enters, exile target artifact. Return that card to its owner's hand at the beginning of the next end step.",
    ) parsesTo abilities(
        triggered(aCreatureEnters, exileIt, returnExiledAtNextEndStep(move(exiled, Zone.Hand)), targets = artifactSlot),
    )

    // CR 400.7, 608.2c: at once
    @Test
    fun thatCardReturnsAtOnce() = bear("Akh Tolling Ferrier",
        "Whenever a creature enters, exile target artifact. Return that card to the battlefield under its owner's control.",
    ) parsesTo abilities(
        triggered(aCreatureEnters, exileIt, move(exiled, Zone.Battlefield, controller = owner, postBind = "returned"), targets = artifactSlot),
    )

    // ---- "it" with no event (Shed Weakness)

    // CR 608.2c, 701.10e: the counters on the target
    @Test
    fun doublingTheCountersOnItIsTheTargets() = sorcery("Akh Twofold Growth",
        "Target creature gets +2/+2 until end of turn. You may double the number of +1/+1 counters on it.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 2), Step.May(listOf(doing(Effect.Action(KeywordAction.Double(Doubled.Counters(target("creature"), p1p1))))), player = Players.You),
            targets = listOf(slot("creature", creature))),
    )

    // ---- A limit on the last alternative only (Nissa, Steward of Elements)

    // CR 608.2c: "you control" ends the number: any land card, or a small creature card; the cards themselves are controlled by no one
    @Test
    fun aLimitCountingWhatYouControlIsTheLastAlternatives() = sorcery("Akh Call the Kin",
        "Search your library for a land card or a creature card with mana value less than or equal to the number of creatures you control, reveal it, put it into your hand, then shuffle.",
    ) parsesTo abilities(
        spell(search(or(land, and(creature, ObjectFilter.ManaValue(Comparison.AtMost, count(creatureYouControl)))), reveal = true),
            move(Objects.Bound("found"), Zone.Hand), shuffle),
    )

    // CR 208.1: in a cast trigger alike: any artifact spell, or a creature spell of at least that power
    @Test
    fun aLimitInACastTriggerIsTheLastAlternatives() = enchantment("Akh Hall of Giants",
        "Whenever you cast an artifact spell or a creature spell with power greater than or equal to the number of lands you control, draw a card.",
    ) parsesTo abilities(
        triggered(youCast(or(and(artifact, spellFilter), and(creature, ObjectFilter.Power(Comparison.AtLeast, count(and(land, you)))))), draw(1)),
    )
}
