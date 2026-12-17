package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 10: counterspells, token makers (with tapped-and-attacking, lords, counted by name) and destroy wordings. */
class M20Chunk10CounterTokenDestroyTest {
    private val counterTarget = Step.Do(Effect.Counter(target("spell")))
    private val creatureOrPlaneswalker = or(creature, ObjectFilter.Type(CardType.Planeswalker))
    private val damagedThisTurn = ObjectFilter.ThisTurn(EventPattern.Damage(ObjectFilter.Any, RecipientFilter()), role = EventRole.Object)
    private val flyingSpirit = creatureToken("Spirit", listOf(Color.White), 1, 1, listOf(Keyword.Flying))
    private val wolf = creatureToken("Wolf", listOf(Color.Green), 2, 2)
    private val golem = creatureToken("Phyrexian Golem", emptyList(), 3, 3, types = listOf(CardType.Artifact, CardType.Creature))

    // CR 701.6a, 114.1 (a creature spell), 121.1 (draw)
    @Test
    fun counterCreatureSpellThenDraw() = card(
        name = "Mist Rebuke", cost = "{2}{U}{U}", type = "Instant",
        text = """
            Counter target creature spell.
            Draw a card.
        """,
    ) parsesTo abilities(
        spell(counterTarget, draw(1), targets = listOf(slot("spell", and(creature, spellFilter)))),
    )

    // CR 701.6a, 112.3 (an ability on the stack can be countered), 205.4d (legendary spell)
    @Test
    fun counterAbilityOrLegendarySpell() = card(
        name = "Seal of Quiet", cost = "{1}{U}", type = "Instant",
        text = "Counter target activated ability, triggered ability, or legendary spell.",
    ) parsesTo abilities(
        spell(counterTarget, targets = listOf(slot("spell", or(
            and(ObjectFilter.Category(ObjectCategory.StackAbility), ObjectFilter.AbilityOf(kind = AbilityKind.Activated)),
            and(ObjectFilter.Category(ObjectCategory.StackAbility), ObjectFilter.AbilityOf(kind = AbilityKind.Triggered)),
            and(legendary, spellFilter))))),
    )

    // CR 602.2 (costs: tap, life, discard, sacrifice), 602.5d (sorcery timing), 111.1 (token)
    @Test
    fun altarDemonToken() = card(
        name = "Gallows Altar", cost = "{4}{B}{B}", type = "Artifact",
        text = "{T}, Pay 2 life, Discard a card, Sacrifice a creature: Create a 5/5 black Demon creature token with flying. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(tap, CostPart.PayLife(n(2)), discardACard, sacrificeA(creature)),
            create(creatureToken("Demon", listOf(Color.Black), 5, 5, listOf(Keyword.Flying))), rules = asSorcery),
    )

    // CR 111.1, 603.1 (enters trigger)
    @Test
    fun enterWolfToken() = card(
        name = "Moss Whelp Keeper", cost = "{2}{G}", type = "Creature — Wolf", pt = "0/1",
        text = "When this creature enters, create a 2/2 green Wolf creature token.",
    ) parsesTo abilities(triggered(entersSelf, create(wolf)))

    // CR 111.1, 602.2 (exile itself as a cost), 701.13 (exile)
    @Test
    fun spiritTokenAndExileSelfCost() = card(
        name = "Pale Gaoler", cost = "{2}{W}", type = "Creature — Spirit", pt = "1/1",
        text = """
            Flying
            When this creature enters, create a 1/1 white Spirit creature token with flying.
            {3}{W}, Exile this creature: Exile target creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, create(flyingSpirit)),
        activated(cost(mana("{3}{W}"), CostPart.Exile(CostObjects.Self, Zone.Battlefield)), move(target("creature"), Zone.Exile),
            targets = listOf(slot("creature", creature))),
    )

    // CR 111.1, 111.4 (two tokens)
    @Test
    fun enterTwoWolves() = card(
        name = "Tall Warden", cost = "{5}{G}{G}", type = "Creature — Giant Druid", pt = "5/5",
        text = """
            Reach
            When this creature enters, create two 2/2 green Wolf creature tokens.
        """,
    ) parsesTo abilities(Keyword.Reach, triggered(entersSelf, create(wolf, n(2))))

    // CR 601.2 (cast trigger), 111.1, 605.1 (sacrifice as a cost, mana ability)
    @Test
    fun castTriggerTokenAndSacrificeForMana() = card(
        name = "Gale Sovereign", cost = "{1}{U}{R}{W}", type = "Legendary Creature — Bird Wizard", pt = "3/3",
        text = """
            Flying
            Whenever you cast a noncreature spell, create a 1/1 white Spirit creature token with flying.
            Sacrifice a Spirit: Add {R}.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(youCast(noncreatureSpell), create(flyingSpirit)),
        activated(cost(sacrificeA(sub("Spirit"))), add(ManaKind.Fixed(ManaCost.parse("{R}")!!))),
    )

    // CR 613.4c (lord +1/+1), 111.1 (artifact creature token)
    @Test
    fun golemTokenAndGolemLord() = card(
        name = "Rivet Smith", cost = "{3}{W}", type = "Creature — Phyrexian Human Artificer", pt = "1/1",
        text = """
            When this creature enters, create a 3/3 colorless Phyrexian Golem artifact creature token.
            Golems you control get +1/+1.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(golem)),
        static(pt(1, 1), affects = Objects.Each(and(sub("Golem"), you))),
    )

    // CR 111.1, 611.2 (until end of turn, applies to creatures that are Elementals when it resolves, CR 611.2c)
    @Test
    fun elementalTokensWithHaste() = card(
        name = "Cinder Herald", cost = "{3}{R}", type = "Creature — Elemental", pt = "1/1",
        text = "When this creature enters, create two 1/1 red Elemental creature tokens. Elementals you control gain haste until end of turn.",
    ) parsesTo abilities(
        triggered(entersSelf, create(creatureToken("Elemental", listOf(Color.Red), 1, 1), n(2)),
            gains(Objects.Each(and(sub("Elemental"), you)), Keyword.Haste)),
    )

    // CR 111.1, 508.4 (tapped and attacking, not declared as an attacker)
    @Test
    fun attackTriggerTappedAndAttackingToken() = card(
        name = "Dawnblade Scout", cost = "{R}{W}", type = "Creature — Human Knight", pt = "1/2",
        text = """
            Flying
            Whenever this creature attacks, create a 1/1 white Soldier creature token that's tapped and attacking.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(attacksSelf, doing(Effect.CreateToken(soldier, n(1), Players.You, tapped = true, attacking = AttackTarget.Chosen))),
    )

    // CR 201.2 (same name), 111.1, 700.5-style count of cards in a graveyard
    @Test
    fun tokensPerNamesakeInGraveyard() = card(
        name = "Grave Thrall M20", cost = "{3}{B}", type = "Creature — Zombie", pt = "3/2",
        text = "When this creature enters, create a 2/2 black Zombie creature token for each card named Grave Thrall M20 in your graveyard.",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.CreateToken(creatureToken("Zombie", listOf(Color.Black), 2, 2),
            count(inYourGraveyard(ObjectFilter.Named("Grave Thrall M20"))), Players.You))),
    )

    // CR 701.8 (destroy), 119.1 (gain life), 302.1/702.9 (flying)
    @Test
    fun destroyTappedGainPerFlier() = card(
        name = "Tower Smite", cost = "{2}{W}", type = "Sorcery",
        text = "Destroy target tapped creature. You gain 1 life for each creature you control with flying.",
    ) parsesTo abilities(
        spell(destroy(target("creature")),
            Step.Do(Effect.GainLife(Players.You, count(and(creatureYouControl, kw(Keyword.Flying))))),
            targets = listOf(slot("creature", and(tapped, creature)))),
    )

    // CR 701.8, 111.1, 608.2h (its controller), 603.10a (dies trigger looks back)
    @Test
    fun destroyUpToOneAndGolemForItsController() = card(
        name = "Dawn Paladin", cost = "{2}{W}{W}{W}", type = "Creature — Elemental Knight", pt = "4/6",
        text = """
            Vigilance
            When this creature enters, destroy up to one target nonland permanent. Its controller creates a 3/3 colorless Golem artifact creature token.
            When this creature dies, return target artifact or enchantment card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(entersSelf, destroy(target("permanent")),
            Step.Do(Effect.CreateToken(creatureToken("Golem", emptyList(), 3, 3, types = listOf(CardType.Artifact, CardType.Creature)), n(1),
                Players.ControllerOf(target("permanent")))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter), min = 0))),
        triggered(diesSelf, move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(or(artifact, enchantment))))),
    )

    // CR 701.8, 120.1 (damaged this turn), 115.1
    @Test
    fun enterDestroyDamagedOpposingCreature() = card(
        name = "Reef Cutthroat", cost = "{3}{B}", type = "Creature — Human Pirate", pt = "3/3",
        text = "When this creature enters, destroy target creature an opponent controls that was dealt damage this turn.",
    ) parsesTo abilities(
        triggered(entersSelf, destroy(target("creature")),
            targets = listOf(slot("creature", and(creature, opponents, damagedThisTurn)))),
    )

    // CR 701.8, 105.1 (colours), 119.1
    @Test
    fun destroyByColorGainLife() = card(
        name = "Withering Grasp", cost = "{1}{B}", type = "Instant",
        text = "Destroy target creature or planeswalker that's green or white. You gain 1 life.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), gainLife(1),
            targets = listOf(slot("permanent", and(creatureOrPlaneswalker, or(ObjectFilter.OfColor(Color.Green), ObjectFilter.OfColor(Color.White)))))),
    )

    // CR 701.8, 602.2, 120.1 (damaged this turn)
    @Test
    fun activatedDestroyDamagedCreature() = card(
        name = "Crag Brawler M20", cost = "{2}{B}{R}", type = "Creature — Ogre Berserker", pt = "4/3",
        text = "{2}{B}{R}: Destroy target creature that was dealt damage this turn.",
    ) parsesTo abilities(
        activated(cost(mana("{2}{B}{R}")), destroy(target("creature")),
            targets = listOf(slot("creature", and(creature, damagedThisTurn)))),
    )

    // CR 701.8 (destroy all), 110.1 (permanents), 305.1 (lands excluded)
    @Test
    fun destroyAllNonlandPermanents() = card(
        name = "Total Blanking", cost = "{3}{W}{W}{W}", type = "Sorcery",
        text = "Destroy all nonland permanents.",
    ) parsesTo abilities(
        spell(destroy(Objects.Each(and(nonland, permanentFilter)))),
    )

    // CR 701.8, 509.1b (can't block), 611.2a (this turn)
    @Test
    fun destroyLandNonfliersCantBlock() = card(
        name = "Quake Wedge", cost = "{3}{R}", type = "Sorcery",
        text = "Destroy target land. Creatures without flying can't block this turn.",
    ) parsesTo abilities(
        spell(destroy(target("land")), untilEndOfTurn(Objects.Each(and(creature, not(kw(Keyword.Flying)))), Mechanic.CantBlock(attackers = ObjectFilter.Any)),
            targets = listOf(slot("land", land))),
    )
}
