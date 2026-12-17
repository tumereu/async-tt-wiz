package arcanum.parser.sets.m20

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.manaCost
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** M20 chunk 09: restricted and conditional mana, an alternative cost that taps creatures, can't-enter statics, copying a loyalty ability, a conditional cost reduction. */
class M20Chunk09CostsRestrictionsTest {
    private fun addFixed(mana: String, restriction: ObjectFilter? = null) =
        Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(mana)!!), restriction = restriction), Players.You)

    // CR 106.6 (mana that can be spent only on certain things), 205.3 (spell types and subtypes)
    @Test
    fun manaOnlyForElementalOrChandraSpells() = card(name = "Ember Cat M20c9", cost = "{1}{R}", type = "Creature — Elemental Cat", pt = "2/2",
        text = "{T}: Add {R}. Spend this mana only to cast an Elemental spell or a Chandra planeswalker spell.",
    ) parsesTo abilities(
        activated(cost(tap), doing(addFixed("{R}", and(spellFilter,
            or(and(sub("Elemental"), spellFilter), and(sub("Chandra"), ObjectFilter.Type(CardType.Planeswalker))))))),
    )

    // CR 106.3, 608.2c ("instead" replaces the first amount when the condition holds), 700.5 not involved
    @Test
    fun doubleManaWithFourCreatures() = card(name = "Leaf Druid M20c9", cost = "{1}{G}", type = "Creature — Elemental Druid", pt = "0/3",
        text = "{T}: Add {G}. If you control four or more creatures, add {G}{G} instead.",
    ) parsesTo abilities(
        activated(cost(tap), Step.If(Condition.Exists(creatureYouControl, atLeast = 4),
            then = listOf(doing(addFixed("{G}{G}"))), otherwise = listOf(doing(addFixed("{G}"))))),
    )

    // CR 118.9 (alternative cost: {W} and tapping four untapped creatures with flying), 118.9a, 702.9 (flying), 702.15, 702.12 (indestructible)
    @Test
    fun alternativeCostTapsFourFliers() = card(name = "Sky Angel M20c9", cost = "{4}{W}{W}{W}", type = "Legendary Creature — Angel", pt = "7/7",
        text = """
            You may pay {W} and tap four untapped creatures you control with flying rather than pay this spell's mana cost.
            Flying, lifelink
            Other creatures you control with flying have indestructible. (Damage and effects that say "destroy" don't destroy them.)
        """,
    ) parsesTo abilities(
        static(Mechanic.AlternativeCost(cost = cost(mana("{W}"), CostPart.TapObjects(CostObjects.Choose(and(creature, you, kw(Keyword.Flying)), count = n(4)))))),
        Keyword.Flying, Keyword.Lifelink,
        static(has(Keyword.Indestructible), affects = Objects.Each(and(another, creature, you, kw(Keyword.Flying)))),
    )

    // CR 614.17 (can't enter the battlefield), 112.6, 601.2 (casting from a zone)
    @Test
    fun creaturesCantEnterFromGraveyardsAndLibraries() = card(name = "Grave Cage M20c9", cost = "{1}", type = "Artifact",
        text = """
            Creature cards in graveyards and libraries can't enter the battlefield.
            Players can't cast spells from graveyards or libraries.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantEnterBattlefield, affects = Objects.Each(and(creature, or(inZone(Zone.Graveyard), inZone(Zone.Library))))),
        playerStatic(Mechanic.CantCast(and(spellFilter, or(inZone(Zone.Graveyard), inZone(Zone.Library)))), players = Players.Each(PlayerFilter.Any)),
    )

    // CR 707.10 (copy an ability), 707.10c (may choose new targets), 118.12 (pay an optional cost), 606.2 (loyalty abilities), 702.134 not involved
    // Audit (unsure): the copy of a loyalty ability and the optional new targets were right: the same CopySpell step copies abilities (CR 707.10) with newTargets = true
    @Test
    fun payToCopyChandraLoyaltyAbility() = card(name = "Flame Regulator M20c9", cost = "{1}{R}", type = "Legendary Artifact",
        text = """
            Whenever you activate a loyalty ability of a Chandra planeswalker, you may pay {1}. If you do, copy that ability. You may choose new targets for the copy.
            {1}, {T}, Discard a Mountain card or a red card: Draw a card.
        """,
    ) parsesTo abilities(
        triggered(on(EventPattern.Activate(and(sub("Chandra"), ObjectFilter.Type(CardType.Planeswalker)), PlayerFilter.You, kind = AbilityKind.Loyalty)),
            Step.Pay(cost(mana("{1}")), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), doing(Effect.CopySpell(Objects.EventObject(EventRole.Object), controller = Players.You, newTargets = true)))),
        activated(cost(mana("{1}"), tap, CostPart.Discard(CostObjects.Choose(or(sub("Mountain"), ObjectFilter.OfColor(Color.Red)), count = n(1)))), draw(1)),
    )

    // CR 601.2f (a cost reduction that depends on what you control), 121.1
    @Test
    fun costsLessWithAFlier() = card(name = "Wind Words M20c9", cost = "{2}{U}", type = "Sorcery",
        text = """
            This spell costs {1} less to cast if you control a creature with flying.
            Draw two cards.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{1}")!!, n(1))),
            condition = Condition.Exists(and(creature, kw(Keyword.Flying), you), atLeast = 1)),
        spell(draw(2)),
    )
}
