package arcanum.parser.sets.reaudit7

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import arcanum.parser.sets.reaudit.*
import kotlin.test.Test

/**
 * Comprehensive Rules review fixes, lane 7 batch 43 (push 2026-12-22): permissions to play lands only and to cast spells of any card (CR 305.1,
 * 601.3, 716.3a), a kind of spells judged on the spell (CR 601.3e), attack triggers once for each player or planeswalker attacked (CR 508.3e,
 * 603.2c), an alternative with an article of its own (CR 105.2) and who a creature is attacking (CR 506.4c). The cards are invented, with real
 * cards' wordings. Each test fails before its fix.
 */
class Reaudit7CrFixes43Test {
    private val owned = ObjectFilter.OwnedBy(PlayerFilter.You)
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val red = ObjectFilter.OfColor(Color.Red)
    private fun cardsIn(zone: Zone, vararg more: ObjectFilter) = Objects.Each(and(*more, inZone(zone), owned))
    private fun mayPlay(from: Zone, how: PlayKind, resultingSpell: ObjectFilter? = null, additionalCost: Cost? = null) = Mechanic.MayPlay(from, how,
        topOnly = from == Zone.Library, holder = PlayerFilter.You, resultingSpell = resultingSpell, additionalCost = additionalCost)

    // CR 305.1, 601.3, 716.3a: lands only, whichever face is one (CR 712.9), so the permission is on every card there
    @Test
    fun landsFromTheGraveyard() = card(
        name = "Loamkeeper P43", cost = "{2}{G}", type = "Creature — Elf Druid", pt = "2/3", text = "You may play lands from your graveyard.",
    ) parsesTo abilities(static(mayPlay(Zone.Graveyard, PlayKind.Land), affects = cardsIn(Zone.Graveyard)))

    // CR 305.1, 205.3i: lands of a kind: the permission is on the cards that are those lands
    @Test
    fun landsOfAKindFromTheGraveyard() = card(
        name = "Dune Shaper P43", cost = "{G}{W}{R}", type = "Creature — Human Warrior", pt = "3/3", text = "You may play Desert lands from your graveyard.",
    ) parsesTo abilities(static(mayPlay(Zone.Graveyard, PlayKind.Land), affects = cardsIn(Zone.Graveyard, sub("Desert"), land)))

    // CR 305.1, 601.3, 716.3a, 702.168b: the top card, whatever it is, played as a land or cast as a spell
    @Test
    fun landsAndSpellsFromTheTop() = card(
        name = "Tomorrow's Lens P43", cost = "{2}{U}{U}{U}", type = "Enchantment", text = "You may play lands and cast spells from the top of your library.",
    ) parsesTo abilities(
        static(mayPlay(Zone.Library, PlayKind.Land), affects = cardsIn(Zone.Library)),
        static(mayPlay(Zone.Library, PlayKind.Cast), affects = cardsIn(Zone.Library)),
    )

    // CR 601.3, 716.3a: spells of any card on top, a land's Adventure too
    @Test
    fun spellsFromTheTopForACounter() = card(
        name = "Tally of Wings P43", cost = "{1}{G}{W}{U}", type = "Enchantment",
        text = "You may cast spells from the top of your library by removing a counter from a creature you control in addition to paying their other costs.",
    ) parsesTo abilities(
        static(mayPlay(Zone.Library, PlayKind.Cast, additionalCost = cost(CostPart.RemoveCounters(null, n(1), CostObjects.Choose(creatureYouControl, count = n(1))))),
            affects = cardsIn(Zone.Library)),
    )

    // CR 601.3e, 716.3a, 712.8c: the Zombie is the spell cast, not the card in the graveyard
    @Test
    fun spellsOfAKindFromTheGraveyardThisTurn() = card(
        name = "Graveside Call P43", cost = "{1}{B}", type = "Sorcery", text = "You may cast Zombie spells from your graveyard this turn.",
    ) parsesTo abilities(spell(untilEndOfTurn(cardsIn(Zone.Graveyard), mayPlay(Zone.Graveyard, PlayKind.Cast, resultingSpell = sub("Zombie")))))

    // CR 603.2c, 508.3e: once for each planeswalker attacked; "one or more planeswalkers" is once for the declaration (unchanged by the fix)
    @Test
    fun attacksOnYourPlaneswalkers() {
        val attack = EventPattern.Attack(opponents, target = RecipientFilter(objects = and(planeswalker, you)))
        card(name = "Vow of Embers P43", cost = "{1}{W}{B}", type = "Enchantment",
            text = "Whenever an opponent attacks a planeswalker you control with one or more creatures, you gain 2 life.",
        ) parsesTo abilities(triggered(Trigger.On(listOf(attack), oneOrMore = true, batchPerPlayer = true), gainLife(2)))
        card(name = "Vow of Ashes P43", cost = "{1}{W}{B}", type = "Enchantment",
            text = "Whenever an opponent attacks one or more planeswalkers you control, you gain 2 life.",
        ) parsesTo abilities(triggered(Trigger.On(listOf(attack), oneOrMore = true), gainLife(2)))
    }

    // CR 508.3e, 603.2c: once for each player attacked with such creatures
    @Test
    fun youAttackAPlayerWith() = card(
        name = "Banner Rider P43", cost = "{1}{R}{W}", type = "Creature — Kor Warrior", pt = "3/3",
        text = "Whenever you attack a player with one or more creatures with power 4 or greater, draw a card.",
    ) parsesTo abilities(triggered(Trigger.On(listOf(EventPattern.Attack(and(creature, power(Comparison.AtLeast, 4), you),
        target = RecipientFilter(players = PlayerFilter.Any))), oneOrMore = true, batchPerPlayer = true), draw(1)))

    // CR 105.2: "red" describes the instant and the sorcery; the planeswalker has its own "a red"
    @Test
    fun aColourOverAnOrListBesideAnotherNoun() = card(
        name = "Kiln Gauntlets P43", cost = "{5}", type = "Artifact", text = "If a red instant or sorcery spell you control or a red planeswalker you control " +
            "would deal damage to a permanent or player, it deals that much damage plus 2 to that permanent or player instead.",
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.Damage(and(or(and(or(and(red, instant, spellFilter), and(red, sorcery, spellFilter)), you), and(red, planeswalker)), you),
            RecipientFilter()), modify = listOf(Modification.AddAmount(n(2))))),
    )

    // CR 506.4c, 508.5: "attacking you" is the player attacked, not the defending player of an attacker whose planeswalker was removed from combat
    @Test
    fun creaturesAttackingYou() = card(
        name = "Barred Gate P43", cost = "{3}{W}", type = "Artifact", text = "Creatures attacking you get -1/-0.",
    ) parsesTo abilities(
        static(pt(-1, 0), affects = Objects.Each(and(creature, attacking, ObjectFilter.Where(Condition.PlayerMatches(Players.AttackedBy(Objects.Tested), PlayerFilter.You))))),
    )
}
