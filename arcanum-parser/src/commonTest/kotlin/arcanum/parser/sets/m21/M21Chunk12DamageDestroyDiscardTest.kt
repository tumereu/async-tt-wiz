package arcanum.parser.sets.m21

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** The M21 cards with damage, destroy, discard, extra land plays and gained abilities (chunk 12). The invented names carry the oracle text of the real cards. */
class M21Chunk12DamageDestroyDiscardTest {
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker", TargetKind.Either(ObjectFilter.Type(CardType.Planeswalker), PlayerFilter.Any),
        min = Value.Fixed(1), max = Value.Fixed(1))
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)

    // CR 602.1, 120.3 (damage to a player or planeswalker), 115.1
    @Test
    fun emberHound() = card(name = "Ember Hound", cost = "{1}{R}", type = "Creature — Elemental Dog", pt = "2/2",
        text = "{T}: This creature deals 1 damage to target player or planeswalker.") parsesTo abilities(
        activated(cost(tap), damage(1, Recipients(target = "player or planeswalker")), targets = listOf(playerOrPlaneswalker)),
    )

    // CR 700.4, 603.10a (leaves-the-battlefield triggers look back), 608.2c ("you may have it deal")
    @Test
    fun cinderScamp() = card(name = "Cinder Scamp", cost = "{R}", type = "Creature — Goblin Shaman", pt = "1/1",
        text = "When this creature dies, you may have it deal 1 damage to any target.") parsesTo abilities(
        triggered(diesSelf, Step.May(listOf(damage(1, toAny)), Players.You), targets = listOf(anyTarget)),
    )

    // CR 701.21 (sacrifice), 120.3
    @Test
    fun scrapJester() = card(name = "Scrap Jester", cost = "{4}{R}", type = "Creature — Devil", pt = "5/5",
        text = "Whenever you sacrifice a permanent, this creature deals 1 damage to any target.") parsesTo abilities(
        triggered(on(EventPattern.Sacrifice(you)), damage(1, toAny), targets = listOf(anyTarget)),
    )

    // CR 602.1, 118.1 (discarding a card as a cost), 205.3 (Shrine), 208.1
    @Test
    fun shrineOfSplinteredPeaks() = card(name = "Shrine of Splintered Peaks", cost = "{2}{R}", type = "Legendary Enchantment — Shrine",
        text = "{1}, Discard a land card or Shrine card: Shrine of Splintered Peaks deals X damage to target creature or planeswalker, where X is the number of Shrines you control.") parsesTo abilities(
        activated(cost(mana("{1}"), CostPart.Discard(CostObjects.Choose(or(land, sub("Shrine")), count = n(1)))),
            damage(count(and(sub("Shrine"), you)), toObjects(target("permanent"))),
            targets = listOf(slot("permanent", or(creature, planeswalker)))),
    )

    // CR 602.1, 702.9 (flying), 120.3
    @Test
    fun skyHunter() = card(name = "Sky Hunter", cost = "{G}", type = "Creature — Elf Archer", pt = "1/2",
        text = """
            Reach (This creature can block creatures with flying.)
            {2}{G}: This creature deals 1 damage to target creature with flying.
        """) parsesTo abilities(
        Keyword.Reach,
        activated(cost(mana("{2}{G}")), damage(1, toObjects(target("creature"))), targets = listOf(slot("creature", and(creature, kw(Keyword.Flying.kind))))),
    )

    // CR 120.3, 701.8 (destroy), 301.5 (Equipment attached to a permanent)
    @Test
    fun meltdownBlast() = card(name = "Meltdown Blast", cost = "{3}{R}{R}", type = "Sorcery",
        text = "Meltdown Blast deals 5 damage to target creature. Destroy all Equipment attached to that creature.") parsesTo abilities(
        spell(damage(5, toObjects(target("creature"))),
            destroy(Objects.AttachmentsOf(target("creature"), equipment)),
            targets = listOf(slot("creature", creature))),
    )

    // CR 603.4 (intervening if), 208.1, 120.3, 102.2 (each opponent)
    @Test
    fun flamingOgre() = card(name = "Flaming Ogre", cost = "{3}{R}", type = "Creature — Ogre Warrior", pt = "4/3",
        text = """
            Reach (This creature can block creatures with flying.)
            When this creature enters, if you control another creature with power 4 or greater, this creature deals 2 damage to each opponent.
        """) parsesTo abilities(
        Keyword.Reach,
        triggered(entersSelf, damage(2, eachOpponent),
            interveningIf = Condition.Exists(and(another, creature, power(Comparison.AtLeast, 4), you), 1)),
    )

    // CR 700.2 (modal spells), 701.8, 509.1b ("can't block")
    @Test
    fun wreckingPlan() = card(name = "Wrecking Plan", cost = "{2}{R}", type = "Sorcery",
        text = """
            Choose one —
            • Destroy target artifact.
            • Creatures without flying can't block this turn.
        """) parsesTo abilities(
        modal(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(untilEndOfTurn(Objects.Each(and(creature, not(kw(Keyword.Flying.kind)))), Mechanic.CantBlock(ObjectFilter.Any))),
        ),
    )

    // CR 701.8 (destroy), 115.1
    @Test
    fun breakingTheHoard() = card(name = "Breaking the Hoard", cost = "{3}{W}{W}", type = "Creature — Dog", pt = "3/4",
        text = "When this creature enters, destroy target artifact or enchantment an opponent controls.") parsesTo abilities(
        triggered(entersSelf, destroy(target("permanent")), targets = listOf(slot("permanent", and(or(artifact, enchantment), opponents)))),
    )

    // CR 700.2, 701.8, 406.1 (exile from a graveyard)
    @Test
    fun cleansingGrowth() = card(name = "Cleansing Growth", cost = "{1}{G}", type = "Instant",
        text = """
            Choose one —
            • Destroy target artifact.
            • Destroy target enchantment.
            • Exile target card from a graveyard.
        """) parsesTo abilities(
        modal(
            mode(destroy(target("artifact")), targets = listOf(slot("artifact", artifact))),
            mode(destroy(target("enchantment")), targets = listOf(slot("enchantment", enchantment))),
            mode(move(target("card"), Zone.Exile, postBind = "exiled"), targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
        ),
    )

    // CR 701.8 (destroy), 302.6-style status: tapped
    @Test
    fun swiftRebuke() = card(name = "Swift Rebuke", cost = "{1}{W}", type = "Instant",
        text = "Destroy target tapped creature.") parsesTo abilities(
        spell(destroy(target("creature")), targets = listOf(slot("creature", and(tapped, creature)))),
    )

    // CR 701.9 (discard), 602.5d (sorcery-speed activation), 701.21 (sacrifice)
    @Test
    fun cellarSteward() = card(name = "Cellar Steward", cost = "{B}", type = "Creature — Zombie", pt = "1/2",
        text = "{T}, Sacrifice this creature: Target opponent discards a card. Activate only as a sorcery.") parsesTo abilities(
        activated(cost(tap, sacrificeSelf), Step.Do(Effect.Discard(Players.Target("opponent"), n(1), ObjectFilter.Any)),
            targets = listOf(targetOpponent), rules = asSorcery),
    )

    // CR 305.2 (additional land plays)
    @Test
    fun rovingMonk() = card(name = "Roving Monk", cost = "{2}{G}", type = "Legendary Creature — Human Monk", pt = "1/2",
        text = "You may play two additional lands on each of your turns.") parsesTo abilities(
        playerStatic(Mechanic.ExtraLandPlays(2)),
    )

    // CR 611.3a-style static (during your turn), 702.7 (first strike), 701.? look at top card, 305.1 (play lands from library), 107.3 (X)
    @Test
    fun forestWarden() = card(name = "Forest Warden", cost = "{1}{R}{G}", type = "Legendary Creature — Elf Warrior", pt = "3/3",
        text = """
            During your turn, Forest Warden has first strike.
            You may look at the top card of your library any time, and you may play lands from the top of your library.
            {4}{R}{G}: Forest Warden gets +X/+X until end of turn, where X is the number of lands you control.
        """) parsesTo abilities(
        static(has(Keyword.FirstStrike), condition = Condition.YourTurn),
        playerStatic(Mechanic.MayLookAt(Objects.LibraryCards(Players.You, n(1), fromTop = true))),
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Play, topOnly = true, holder = PlayerFilter.You), affects = Objects.Each(and(land, inZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
        activated(cost(mana("{4}{R}{G}")), untilEndOfTurn(Objects.Self, Mechanic.ModifyPowerToughness(count(and(land, you)), count(and(land, you))))),
    )

    // CR 613.1f (abilities), 122.1 (counters), 702.15 (lifelink)
    @Test
    fun markedChampion() = card(name = "Marked Champion", cost = "{3}{W}", type = "Creature — Human Warrior", pt = "3/3",
        text = "This creature has lifelink as long as it has a +1/+1 counter on it. (Damage dealt by this creature also causes you to gain that much life.)") parsesTo abilities(
        static(Mechanic.GainAbilities(listOf(Keyword.Lifelink)), condition = Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(p1p1, atLeast = 1))),
    )
}
