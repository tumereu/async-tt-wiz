package arcanum.parser.sets.bfz

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** BFZ sweep: siblings of the set's parser fixes, each with an invented card: what "it" and "that creature" are in "If that land is a X, … instead",
 * the other forms of "that land is a X", "becomes blocked by one or more", the top card a defending player exiles, players who can't play lands. */
class BfzSweepTest {
    private val entered = Objects.EventObject(EventRole.After)
    private val creatureSlot = slot("creature", creature)
    private val anotherCreature = and(another, creature)
    private val itself = ObjectFilter.Is(Objects.Self)
    private fun isA(objects: Objects, filter: ObjectFilter): Condition = Condition.ObjectMatches(objects, filter)

    // CR 608.2c, 120.7: "it deals 2 damage instead" changes how much this creature deals, whatever the condition is about: never the land deals it
    @Test
    fun itDealsInsteadIsTheSourceOfTheDamage() = card(
        name = "Cinderpath Watcher",
        cost = "{2}{R}",
        type = "Creature — Elemental",
        pt = "2/2",
        text = "Whenever a land an opponent controls enters, this creature deals 1 damage to that player. If that land is a Mountain, it deals 2 damage to that player instead.",
    ) parsesTo abilities(
        triggered(enters(and(land, opponents)), ifThen(thatLandIs("Mountain"),
            damage(2, Recipients(players = Players.EventPlayer)), otherwise = listOf(damage(1, Recipients(players = Players.EventPlayer))))),
    )

    // CR 608.2c, 603.10a: so in a trigger on a creature dying
    @Test
    fun itDealsInsteadAfterAnotherCreatureDied() = card(
        name = "Emberkin Mourner",
        cost = "{1}{R}",
        type = "Creature — Goblin",
        pt = "1/1",
        text = "Whenever another creature dies, this creature deals 1 damage to each opponent. If that creature was a Goblin, it deals 2 damage to each opponent instead.",
    ) parsesTo abilities(
        triggered(dies(anotherCreature), ifThen(isA(Objects.EventObject(EventRole.Before), sub("Goblin")),
            damage(2, eachOpponent), otherwise = listOf(damage(1, eachOpponent)))),
    )

    // CR 608.2c: and this creature gets the greater bonus, not the creature that entered
    @Test
    fun itGetsInsteadAfterAnotherCreatureEntered() = card(
        name = "Warren Drillmaster",
        cost = "{2}{R}",
        type = "Creature — Goblin Warrior",
        pt = "2/2",
        text = "Whenever another creature enters, this creature gets +1/+1 until end of turn. If that creature is a Goblin, it gets +2/+2 until end of turn instead.",
    ) parsesTo abilities(
        triggered(enters(anotherCreature), ifThen(isA(entered, sub("Goblin")),
            pump(Objects.Self, 2, 2), otherwise = listOf(pump(Objects.Self, 1, 1)))),
    )

    // CR 608.2c: and about the target dealt the damage, which doesn't deal it to itself
    @Test
    fun itDealsInsteadToATargetTheConditionIsAbout() = card(
        name = "Goblinbane Lancer",
        cost = "{2}{W}",
        type = "Creature — Human Knight",
        pt = "2/2",
        text = "Whenever this creature attacks, it deals 1 damage to target creature. If that creature is a Goblin, it deals 3 damage to that creature instead.",
    ) parsesTo abilities(
        triggered(attacksSelf, ifThen(isA(target("creature"), sub("Goblin")),
            damage(3, toObjects(target("creature"))), otherwise = listOf(damage(1, toObjects(target("creature"))))), targets = listOf(creatureSlot)),
    )

    // CR 608.2c: "it gets +2/+2 instead" is the creature that would get +1/+1
    @Test
    fun itGetsInsteadIsTheCreatureThatWouldGrow() = card(
        name = "Verdant Longstrider",
        cost = "{2}{G}",
        type = "Creature — Beast",
        pt = "2/2",
        text = "Whenever a land you control enters, this creature gets +1/+1 until end of turn. If that land is a Forest, it gets +2/+2 until end of turn instead.",
    ) parsesTo abilities(
        triggered(landfall, ifThen(thatLandIs("Forest"), pump(Objects.Self, 2, 2), otherwise = listOf(pump(Objects.Self, 1, 1)))),
    )

    // CR 608.2c: nor the creature sacrificed for the cost
    @Test
    fun itGetsInsteadAfterASacrificeForTheCost() = card(
        name = "Kinfeast Bully",
        cost = "{2}{B}",
        type = "Creature — Goblin",
        pt = "2/2",
        text = "{1}, Sacrifice another creature: This creature gets +1/+1 until end of turn. If you sacrificed a Goblin this way, it gets +2/+2 until end of turn instead.",
    ) parsesTo abilities(
        activated(cost(mana("{1}"), sacrificeA(anotherCreature, preBind = "sacrificed")),
            ifThen(isA(Objects.Bound("sacrificed"), sub("Goblin")), pump(Objects.Self, 2, 2), otherwise = listOf(pump(Objects.Self, 1, 1)))),
    )

    // CR 608.2c: "that creature" after "any target" is the creature that entered: nothing said the target is one
    @Test
    fun thatCreatureAfterAnyTargetIsTheOneThatEntered() = card(
        name = "Warren Signaler",
        cost = "{3}{R}",
        type = "Creature — Goblin",
        pt = "2/3",
        text = "Whenever another creature enters, this creature deals 1 damage to any target. If that creature is a Goblin, it deals 2 damage instead.",
    ) parsesTo abilities(
        triggered(enters(anotherCreature), ifThen(isA(entered, sub("Goblin")), damage(2, toAny), otherwise = listOf(damage(1, toAny))), targets = listOf(anyTarget)),
    )

    // CR 608.2c: nor is a target land "that creature"
    @Test
    fun thatCreatureAfterATargetLandIsTheOneThatDied() = card(
        name = "Barrow Reclaimer",
        cost = "{3}{B}",
        type = "Creature — Zombie",
        pt = "2/3",
        text = "Whenever another creature dies, tap target land. If that creature was a Goblin, draw a card.",
    ) parsesTo abilities(
        triggered(dies(anotherCreature), tapIt(target("land")), ifThen(isA(Objects.EventObject(EventRole.Before), sub("Goblin")), draw(1)),
            targets = listOf(slot("land", land))),
    )

    // CR 608.2h: "was": the target land as it last existed; "nonbasic" too
    @Test
    fun thatLandWasNonbasic() = card(
        name = "Shatter the Terrace",
        cost = "{2}{R}",
        type = "Sorcery",
        text = "Destroy target land. If that land was nonbasic, draw a card.",
    ) parsesTo abilities(
        spell(destroy(target("land")), ifThen(isA(target("land"), not(ObjectFilter.Super(Supertype.Basic))), draw(1)), targets = listOf(slot("land", land))),
    )

    // CR 608.2c: the condition after the instruction
    @Test
    fun trailingIfThatLandIsnt() = card(
        name = "Wayfarer's Almanac",
        cost = "{2}",
        type = "Artifact",
        text = "Whenever a land you control enters, draw a card if that land isn't a Plains.",
    ) parsesTo abilities(triggered(landfall, ifThen(isA(entered, not(sub("Plains"))), draw(1))))

    // CR 603.4: an intervening if about the permanent that entered
    @Test
    fun interveningIfAboutTheOneThatEntered() = card(
        name = "Dune Chronicle",
        cost = "{1}{W}",
        type = "Enchantment",
        text = """
            Whenever a land enters, if that land is a Desert, you gain 1 life.
            Whenever a creature you control enters, if that creature is a Goblin, draw a card.
        """,
    ) parsesTo abilities(
        triggered(enters(land), gainLife(1), interveningIf = isA(entered, sub("Desert"))),
        triggered(enters(creatureYouControl), draw(1), interveningIf = isA(entered, sub("Goblin"))),
    )

    // CR 509.3a, 509.3e, 509.3f: the blocking side, and both at once
    @Test
    fun blocksOneOrMore() = card(
        name = "Bastion Sentinel",
        cost = "{2}{W}",
        type = "Creature — Human Soldier",
        pt = "1/4",
        text = """
            Whenever this creature blocks one or more colorless creatures, you gain 1 life.
            Whenever this creature blocks or becomes blocked by one or more artifact creatures, draw a card.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Block(itself, attacker = and(colorless, creature))), gainLife(1)),
        triggered(Trigger.On(listOf(EventPattern.Block(itself, attacker = and(artifact, creature)), EventPattern.BecomesBlocked(itself, and(artifact, creature)))), draw(1)),
    )

    // CR 508.5: the defending player's top card, one of them as well as twenty
    @Test
    fun defendingPlayerExilesTheTopCard() = card(
        name = "Husk Plunderer",
        cost = "{4}",
        type = "Creature — Eldrazi",
        pt = "3/3",
        text = "Whenever this creature attacks, defending player exiles the top card of their library.",
    ) parsesTo abilities(
        triggered(attacksSelf, move(Objects.LibraryCards(Players.DefendingPlayerOf(Objects.EventObject(EventRole.Object)), n(1), fromTop = true), Zone.Exile, postBind = "exiled")),
    )

    // CR 101.2, 305.1, 712.9: "lands" is about the land as it is played, "land cards" about the card where it is
    @Test
    fun cantPlayLands() = card(
        name = "Sealed Frontier",
        cost = "{3}",
        type = "Enchantment",
        text = """
            You can't play lands.
            Players can't play nonbasic lands.
            Your opponents can't play lands from exile.
            Each player can't play land cards from graveyards.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantPlayLands(land, asPlayed = true)),
        playerStatic(Mechanic.CantPlayLands(and(not(ObjectFilter.Super(Supertype.Basic)), land), asPlayed = true), players = Players.Each(PlayerFilter.Any)),
        playerStatic(Mechanic.CantPlayLands(and(land, inZone(Zone.Exile)), asPlayed = true), players = Players.Each(PlayerFilter.Opponent)),
        playerStatic(Mechanic.CantPlayLands(and(land, inZone(Zone.Graveyard))), players = Players.Each(PlayerFilter.Any)),
    )

    // CR 707.10d, 608.2c: "each other creature" is other than the one the spell targets
    @Test
    fun copyForEachCreatureOtherThanTheTarget() = card(
        name = "Refrain Pyromancer",
        cost = "{2}{R}",
        type = "Creature — Goblin Shaman",
        pt = "1/3",
        text = "Whenever you cast an instant spell that targets only a single creature you control, copy that spell for each other creature you control that the spell could target. Each copy targets a different one of those creatures.",
    ) parsesTo abilities(
        triggered(youCast(and(instant, spellFilter, ObjectFilter.SingleTarget(creatureYouControl, distinct = true))),
            doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), controller = Players.You, newTargets = false,
                forEachCouldTarget = Objects.Each(and(not(ObjectFilter.TargetedBy(Objects.EventObject(EventRole.Object))), creature, you))))),
    )
}
