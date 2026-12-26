package arcanum.engine.decision

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.KeywordAction
import arcanum.api.ManaCost
import arcanum.api.NumericProperty
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.SharedQuality
import arcanum.api.Status
import arcanum.api.Subtype
import arcanum.api.Supertype
import arcanum.api.Total
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.casting.Costs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * What a way to pay a cost says it takes ([CostWords]), for the choice between the ways of a cost ("sacrifice a creature or pay 5 life", CR 118.12,
 * 601.2b): it said "Sacrifice" and "Pay life", so two of a kind read the same and no way said how much.
 */
class CostWordsTest {
    private fun words(vararg parts: CostPart): String? = CostWords.of(Cost(parts.toList())) { (it as Value.Fixed).value }

    private fun some(filter: ObjectFilter, count: Int = 1) = CostObjects.Choose(filter, Value.Fixed(count))
    private fun all(vararg filters: ObjectFilter) = ObjectFilter.And(filters.toList())
    private fun any(vararg filters: ObjectFilter) = ObjectFilter.Or(filters.toList())
    private fun not(filter: ObjectFilter) = ObjectFilter.Not(filter)
    private fun mana(cost: String) = CostPart.Mana(ManaCost.parse(cost)!!)

    private val creature = ObjectFilter.Type(CardType.Creature)
    private val artifact = ObjectFilter.Type(CardType.Artifact)
    private val land = ObjectFilter.Type(CardType.Land)
    private val permanent = ObjectFilter.Category(ObjectCategory.Permanent)
    private val card = ObjectFilter.Category(ObjectCategory.Card)
    private val token = ObjectFilter.Category(ObjectCategory.Token)
    private val another = not(ObjectFilter.Is(Objects.Self))
    private val untapped = not(ObjectFilter.HasStatus(Status.Tapped))
    private fun subtype(name: String) = ObjectFilter.Sub(Subtype(name))

    // CR 118.12, 601.2b: what is sacrificed, with the words its filter stands for, in the order cards print them
    @Test
    fun whatIsSacrificed() {
        fun sacrificed(filter: ObjectFilter, count: Int = 1) = words(CostPart.Sacrifice(some(filter, count)))
        assertEquals("Sacrifice a creature", sacrificed(creature))
        assertEquals("Sacrifice an artifact", sacrificed(artifact))
        assertEquals("Sacrifice a permanent", sacrificed(permanent))
        assertEquals("Sacrifice a creature or enchantment", sacrificed(any(creature, ObjectFilter.Type(CardType.Enchantment))))
        assertEquals("Sacrifice a nonland permanent", sacrificed(all(not(land), permanent)))
        assertEquals("Sacrifice another nonland permanent", sacrificed(all(another, not(land), permanent)))
        assertEquals("Sacrifice a legendary creature", sacrificed(all(ObjectFilter.Super(Supertype.Legendary), creature)))
        assertEquals("Sacrifice a modified creature", sacrificed(all(creature, ObjectFilter.Modified)))
        assertEquals("Sacrifice an artifact creature", sacrificed(all(artifact, creature)))
        assertEquals("Sacrifice a Food", sacrificed(subtype("Food")))
        assertEquals("Sacrifice an Elf", sacrificed(subtype("Elf")))
        assertEquals("Sacrifice a Unicorn", sacrificed(subtype("Unicorn")))
        assertEquals("Sacrifice a creature token", sacrificed(all(token, creature)))
        assertEquals("Sacrifice another nontoken black creature", sacrificed(all(ObjectFilter.OfColor(Color.Black), not(token), another, creature)))
        assertEquals("Sacrifice a creature with flying", sacrificed(all(creature, ObjectFilter.HasKeyword(Keyword.Flying))))
        assertEquals("Sacrifice a creature with power 4 or greater",
            sacrificed(all(creature, ObjectFilter.Power(Comparison.AtLeast, Value.Fixed(4)))))
        assertEquals("Sacrifice two creatures", sacrificed(creature, 2))
        assertEquals("Sacrifice three other artifacts and/or creatures", sacrificed(all(another, any(artifact, creature)), 3))
        assertEquals("Sacrifice this permanent", words(CostPart.Sacrifice(CostObjects.Self)))
    }

    // CR 109.2a, 118.12: cards of a hand or a graveyard are "cards", said with where they are taken from; what stays in play is the payer's
    @Test
    fun whereItIsTakenFrom() {
        assertEquals("Discard a card", words(CostPart.Discard(some(card))))
        assertEquals("Discard two cards", words(CostPart.Discard(some(ObjectFilter.Any, 2))))
        assertEquals("Discard a creature card", words(CostPart.Discard(some(creature))))
        assertEquals("Discard a nonland card", words(CostPart.Discard(some(not(land)))))
        assertEquals("Discard an instant or sorcery card",
            words(CostPart.Discard(some(any(ObjectFilter.Type(CardType.Instant), ObjectFilter.Type(CardType.Sorcery))))))
        assertEquals("Discard a card at random", words(CostPart.Discard(some(card), random = true)))
        assertEquals("Reveal a Giant card from your hand", words(CostPart.Reveal(some(subtype("Giant")))))
        assertEquals("Exile a Goblin you control", words(CostPart.Exile(some(subtype("Goblin")), from = Zone.Battlefield)))
        assertEquals("Exile a Goblin card from your hand", words(CostPart.Exile(some(subtype("Goblin")), from = Zone.Hand)))
        assertEquals("Exile two Elf cards from your graveyard", words(CostPart.Exile(some(subtype("Elf"), 2), from = Zone.Graveyard)))
        assertEquals("Put three cards from your graveyard on the bottom of your library",
            words(CostPart.PutOnBottomOfLibrary(some(card, 3), from = Zone.Graveyard)))
        assertEquals("Tap an untapped artifact you control", words(CostPart.TapObjects(some(artifact))))
        assertEquals("Tap two untapped creatures you control", words(CostPart.TapObjects(some(all(creature, untapped), 2))))
        assertEquals("Return a land you control to its owner's hand",
            words(CostPart.ReturnToHand(some(all(land, ObjectFilter.ControlledBy(PlayerFilter.You))))))
        assertEquals("Return two lands you control to their owner's hand", words(CostPart.ReturnToHand(some(land, 2))))
        // CR 702.122a: crew's "any number of", with what they add up to
        assertEquals("Tap any number of other untapped creatures you control with total power 3 or more", words(CostPart.TapObjects(
            CostObjects.Choose(all(creature, another), count = null, total = Total(NumericProperty.Power, Value.Fixed(3))))))
    }

    // CR 118.3b, 107.14, 122.1, 701.4a, 701.59a: amounts, counters and keyword actions; several parts of one way are all said
    @Test
    fun howMuchItTakes() {
        assertEquals("Pay 5 life", words(CostPart.PayLife(Value.Fixed(5))))
        assertEquals("Pay X life", words(CostPart.PayLife(Value.Announced("X"))))
        assertEquals("Pay {3}{B}", words(mana("{3}{B}")))
        assertEquals("Pay {E}{E}", words(CostPart.PayEnergy(Value.Fixed(2))))
        assertEquals("Pay eight {E}", words(CostPart.PayEnergy(Value.Fixed(8))))
        assertEquals("Mill four cards", words(CostPart.Mill(Value.Fixed(4))))
        assertEquals("Get five poison counters", words(CostPart.GetCounters(CounterKind.Poison, Value.Fixed(5))))
        assertEquals("Remove an oil counter", words(CostPart.RemoveCounters(CounterKind.Named("oil"), Value.Fixed(1), CostObjects.Self)))
        assertEquals("Remove two +1/+1 counters from a creature you control",
            words(CostPart.RemoveCounters(CounterKind.PowerToughness(1, 1), Value.Fixed(2), some(creature))))
        assertEquals("Put a -1/-1 counter on a creature you control",
            words(CostPart.PutCounters(CounterKind.PowerToughness(-1, -1), Value.Fixed(1), some(creature))))
        assertEquals("Behold a Dragon (reveal from your hand or choose one you control)",
            words(CostPart.Action(KeywordAction.Behold(subtype("Dragon"), Value.Fixed(1)))))
        assertEquals("Blight 2 (put two -1/-1 counters on a creature you control)",
            words(CostPart.Action(KeywordAction.Blight(Players.You, Value.Fixed(2)))))
        assertEquals("Collect evidence 6", words(CostPart.Action(KeywordAction.CollectEvidence(Value.Fixed(6)))))
        assertEquals("Pay {1} and discard a card", words(mana("{1}"), CostPart.Discard(some(card))))
        assertEquals("Pay {1}, pay 2 life, and sacrifice a creature",
            words(mana("{1}"), CostPart.PayLife(Value.Fixed(2)), CostPart.Sacrifice(some(creature))))
    }

    // CR 701.61a: a forage's two ways as a cast asks them, where no sentence says what foraging is
    @Test
    fun theWaysToForage() {
        assertEquals(listOf("Exile three cards from your graveyard", "Sacrifice a Food"),
            Costs.forage.options.map { way -> CostWords.of(way) { (it as Value.Fixed).value } })
    }

    // A way is said whole or not at all: never without a part these words don't know
    @Test
    fun noWordsForWhatTheyCantSay() {
        assertNull(words(CostPart.Sacrifice(some(ObjectFilter.HasTapAbility))))
        assertNull(words(CostPart.Sacrifice(some(all(creature, ObjectFilter.HasTapAbility)))))
        assertNull(words(CostPart.Sacrifice(some(any(creature, all(artifact, token))))))
        assertNull(words(CostPart.Discard(CostObjects.Choose(not(land), Value.Fixed(2), shared = SharedQuality.Name))))
        assertNull(words(CostPart.Exile(CostObjects.These(Objects.Self), from = Zone.Graveyard)))
        assertNull(words(CostPart.Sacrifice(some(subtype("Elf"), 2))), "the plural of a subtype isn't known")
        assertNull(words(mana("{1}"), CostPart.Manual("Pay the odd price")), "nor half of a way")
        assertNull(words())
    }
}
