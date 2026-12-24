package arcanum.parser.sets.m19

import arcanum.api.Choice
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.Objects
import arcanum.api.ObjectFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Value
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Core Set 2019 fixes: one reading of "it" as the subject of "It deals damage …" and of "its" in a number, wherever a rule reads them:
 * the trigger's other object, else the object the instructions named before (a chosen creature, a revealed card, a target), else this
 * object (CR 608.2c, 608.2h). Before, each rule read this object, whose power a spell doesn't have. The cards are invented, with real
 * cards' oracle wording.
 */
class M19FixesTest {
    private val chosen = Objects.Bound("chosen")
    private val revealed = Objects.Bound("revealed")

    private fun chooseOne(filter: ObjectFilter) = Step.Choose(Choice.Objects(filter, n(1), n(1)), bind = "chosen", chooser = Players.You)

    // CR 608.2c, 608.2h: Crush Underfoot's wording: "it" is the Giant the sentence before chose; it deals the damage, its power as the spell
    // resolves
    @Test
    fun chosenGiantDealsDamageEqualToItsPower() = card(
        name = "Giantfoot Tremor", cost = "{1}{R}", type = "Instant",
        text = "Choose a Giant creature you control. It deals damage equal to its power to target creature.",
    ) parsesTo abilities(
        spell(
            chooseOne(and(sub("Giant"), creature, you)),
            damage(power(chosen), toObjects(target("creature")), source = chosen),
            targets = listOf(slot("creature", creature))),
    )

    // CR 608.2c, 608.2h, 122.1: Nova Flame's wording: "it" is the target the counters went on; it deals damage equal to its power with
    // them to each creature other than itself
    @Test
    fun targetWithCountersDealsItsPowerToEachOtherCreature() = card(
        name = "Starburst Kindling", cost = "{X}{2}{R}{R}", type = "Sorcery",
        text = "Put X +1/+1 counters on target creature you control. It deals damage equal to its power to each other creature.",
    ) parsesTo abilities(
        spell(
            counters(target("creature"), Value.Announced(name = "X")),
            damage(power(target("creature")), toObjects(Objects.Each(and(not(ObjectFilter.Is(target("creature"))), creature))),
                source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl)), announced = listOf("X")),
    )

    // CR 608.2h: Nissa's Revelation's wording: "its power" is the revealed card's, as its toughness already was
    @Test
    fun revealedCreatureCardsPowerIsTheDraw() = card(
        name = "Verdant Unveiling", cost = "{5}{G}{G}", type = "Sorcery",
        text = "Scry 5, then reveal the top card of your library. If it's a creature card, you draw cards equal to its power and you gain life " +
            "equal to its toughness.",
    ) parsesTo abilities(
        spell(
            scry(5),
            doing(Effect.Reveal(Objects.LibraryCards(Players.You, n(1), fromTop = true), bind = "revealed")),
            ifThen(Condition.ObjectMatches(revealed, creature),
                doing(Effect.Draw(Players.You, power(revealed))),
                doing(Effect.GainLife(Players.You, toughness(revealed))))),
    )

    // CR 608.2c: "it" after the pump of a target is that target, before "any target" too
    @Test
    fun pumpedTargetDealsItsPowerToAnyTarget() = card(
        name = "Kindled Lunge", cost = "{1}{R}", type = "Instant",
        text = "Target creature you control gets +2/+0 until end of turn. It deals damage equal to its power to any target.",
    ) parsesTo abilities(
        spell(
            pump(target("creature"), 2, 0),
            damage(power(target("creature")), toAny, source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl), anyTarget)),
    )

    // CR 115.3, 608.2c: the second "target creature" is a target of its own ("second creature") and "it" stays the first one (both were the
    // second, so the creature dealt the damage to itself)
    @Test
    fun counteredTargetDealsItsPowerToASecondTargetCreature() = card(
        name = "Emberhorn Prod", cost = "{2}{R}", type = "Sorcery",
        text = "Put a +1/+1 counter on target creature you control. It deals damage equal to its power to target creature.",
    ) parsesTo abilities(
        spell(
            counters(target("creature")),
            damage(power(target("creature")), toObjects(target("second creature")), source = target("creature")),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", creature))),
    )

    // CR 608.2c: the same "it" for a fixed amount ("It deals 2 damage …"): the chosen creature deals it
    @Test
    fun chosenCreatureDealsFixedDamage() = card(
        name = "Ogre Shove", cost = "{R}", type = "Instant",
        text = "Choose a creature you control. It deals 2 damage to any target.",
    ) parsesTo abilities(
        spell(chooseOne(creatureYouControl), damage(2, toAny, source = chosen), targets = listOf(anyTarget)),
    )

    // CR 608.2c, 608.2h: the chosen creature as the source of the other "It deals …" wordings: to a player or planeswalker, up to one
    // target, a number of cards
    @Test
    fun chosenCreatureDealsItsPowerToTargetPlayerOrPlaneswalker() = card(
        name = "Hillgiant Hurl", cost = "{2}{R}", type = "Sorcery",
        text = "Choose a creature you control. It deals damage equal to its power to target player or planeswalker.",
    ) parsesTo abilities(
        spell(chooseOne(creatureYouControl),
            damage(power(chosen), arcanum.api.Recipients(target = "player or planeswalker"), source = chosen),
            targets = listOf(arcanum.api.TargetSlot("player or planeswalker", arcanum.api.TargetKind.Either(
                ObjectFilter.Type(arcanum.api.CardType.Planeswalker), arcanum.api.PlayerFilter.Any), min = n(1), max = n(1)))),
    )

    @Test
    fun chosenCreatureDealsItsPowerToUpToOneTarget() = card(
        name = "Cinderling Toss", cost = "{1}{R}", type = "Instant",
        text = "Choose a creature you control. It deals damage equal to its power to up to one target creature an opponent controls.",
    ) parsesTo abilities(
        spell(chooseOne(creatureYouControl),
            damage(power(chosen), toObjects(target("creature")), source = chosen),
            targets = listOf(slot("creature", creatureOpponentControls, min = 0))),
    )

    @Test
    fun chosenCreatureDealsFixedDamageToUpToOneTarget() = card(
        name = "Ogre Pummel", cost = "{1}{R}", type = "Instant",
        text = "Choose a creature you control. It deals 3 damage to up to one target creature.",
    ) parsesTo abilities(
        spell(chooseOne(creatureYouControl), damage(3, toObjects(target("creature")), source = chosen),
            targets = listOf(slot("creature", creature, min = 0))),
    )

    // CR 608.2c: "other" is other than the object dealing the damage, the chosen creature (the rules of English)
    @Test
    fun chosenCreatureDealsDamageToUpToOneOtherTarget() = card(
        name = "Brawler's Elbow", cost = "{R}", type = "Instant",
        text = "Choose a creature you control. It deals 1 damage to up to one other target creature or planeswalker.",
    ) parsesTo abilities(
        spell(chooseOne(creatureYouControl), damage(1, toObjects(target("permanent")), source = chosen),
            targets = listOf(slot("permanent", and(not(ObjectFilter.Is(chosen)), or(creature, ObjectFilter.Type(arcanum.api.CardType.Planeswalker))),
                min = 0))),
    )

    @Test
    fun chosenCreatureDealsDamageToYou() = card(
        name = "Backfire Grip", cost = "{R}", type = "Instant",
        text = "Choose a creature you control. It deals 2 damage to you.",
    ) parsesTo abilities(
        spell(chooseOne(creatureYouControl), damage(2, arcanum.api.Recipients(players = Players.You), source = chosen)),
    )

    @Test
    fun chosenCreatureDealsTheNumberOfInstantsAndSorceries() = card(
        name = "Boulderhand Swat", cost = "{2}{R}", type = "Instant",
        text = "Choose a creature you control. It deals damage equal to the number of instant and sorcery cards in your graveyard to " +
            "target creature.",
    ) parsesTo abilities(
        spell(chooseOne(creatureYouControl),
            damage(count(inYourGraveyard(or(instant, sorcery))), toObjects(target("creature")), source = chosen),
            targets = listOf(slot("creature", creature))),
    )
}
