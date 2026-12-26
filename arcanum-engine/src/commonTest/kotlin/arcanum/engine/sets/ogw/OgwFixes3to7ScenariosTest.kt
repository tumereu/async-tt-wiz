package arcanum.engine.sets.ogw

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/*
 * What a payment's mana abilities cost and make: changes to their own cost (CR 601.2f, 602.2b), objects gone for mana that a cost still needs (CR 601.2g-h),
 * replaced production (CR 106.12b), and "tapped for mana" of a type (CR 106.12, 106.12a). Last, "that creature" after a spell with a single target.
 */
class OgwFixes3to7ScenariosTest {
    private val bear = Plain.bear
    private val gain = "You gain 1 life."
    private val colorless2 = Cards.invent("Tract of Two Stones", "{2}", "Instant", gain)
    private val colorless3 = Cards.invent("Tract of Three Stones", "{3}", "Instant", gain)
    private val green1 = Cards.invent("Tract of One Leaf", "{G}", "Instant", gain)
    private val green2 = Cards.invent("Tract of Two Leaves", "{G}{G}", "Instant", gain)
    private val green3 = Cards.invent("Tract of Three Leaves", "{G}{G}{G}", "Instant", gain)
    private val leafFeather = Cards.invent("Tract of Leaf and Feather", "{G}{W}", "Instant", gain)

    // ---- Item 3: what changes activation costs changes a mana ability's too

    private val adviser = Cards.invent("Frugal Adviser", "{U}", "Enchantment",
        "Activated abilities of creatures you control cost {2} less to activate. This effect can't reduce the mana in that cost to less than one mana.")
    private val filterer = Cards.invent("Budshift Filterer", "{2}", "Creature — Elf", "{3}, {T}: Add {G}{G}{G}.", "1/1")
    private val chariot = Cards.invent("Tollgate Chariot", "{2}", "Artifact", """
        As this artifact enters, choose a nonland card name.
        Activated abilities of sources with the chosen name cost {1} more to activate.
    """)
    private val prism = Cards.invent("Coglight Prism", "{2}", "Artifact", "{T}: Add {C}{C}.")

    // CR 601.2f, 602.2b, 605.3a: {3} costs {1} with the reduction, which one land pays
    @Test
    fun aReducedManaAbilityPaysForASpell() = scenario {
        alice.battlefield(adviser, filterer, "Forest")
        alice.hand(green3)
        assertEquals(listOf<String?>(green3), castable())
        alice.casts(green3)
        resolveAll()
        expect {
            alice.life shouldBe 21
            filterer.tapped shouldBe true
        }
        assertEquals(0, alice.pool.size)
    }

    // CR 118.7: the reduction is for its controller's creatures only
    @Test
    fun anotherPlayersReductionDoesntHelp() = scenario(players = 3) {
        alice.battlefield(filterer, "Forest")
        carol.battlefield(adviser)
        alice.hand(green3)
        assertEquals(emptyList(), castable())
    }

    // CR 601.2f, 602.2b: an increase makes a mana ability with no mana in its cost ask some: alone it can't be paid, with a land it makes one more
    @Test
    fun anIncreasedManaAbilityCostsMana() = scenario {
        alice.battlefield(prism, "Forest", "Forest")
        alice.hand(chariot, colorless2, "Plains")
        alice.casts(chariot, paying = listOf("Forest", "Forest#1"))
        resolveAll()
        answer(Answer.CardName(prism))
        resolveAll()
        assertEquals(emptyList(), castable(), "nothing pays the {1}")
        alice.plays("Plains")
        assertEquals(listOf<String?>(colorless2), castable())
        alice.casts(colorless2)
        resolveAll()
        expect {
            alice.life shouldBe 21
            "Plains".tapped shouldBe true
            prism.tapped shouldBe true
        }
        assertEquals(0, alice.pool.size)
    }

    // ---- Item 4: what goes for mana is gone for the costs that need it

    private val altar = Cards.invent("Graymarrow Altar", "{3}", "Artifact", "Sacrifice a creature: Add {C}{C}.")
    private val budling = Cards.invent("Knotted Budling", "{1}{G}", "Creature — Plant", "{2}, Remove a +1/+1 counter from this creature: You gain 3 life.", "1/1")
    private val kindler = Cards.invent("Verdant Kindler", "{1}{G}", "Creature — Plant", "{1}, Remove a +1/+1 counter from this creature: Add {G}{G}{G}.", "1/1")
    private val seedling = Cards.invent("Sunward Seedling", "{1}{G}", "Creature — Plant", "{1}, {T}: Add {G}{G}{G}.", "1/1")
    private val trickler = Cards.invent("Sap Trickler", "{G}", "Creature — Plant", "{1}: Add {G}.", "1/1")
    private val guide = Cards.invent("Hearthkin of the Hand", "{2}{R}", "Creature — Spirit", "Exile this card from your hand: Add {R}.", "2/2")
    private val rummager = Cards.invent("Restless Rummager", "{1}{R}", "Creature — Goblin", "{R}, Discard a card: You gain 3 life.", "1/1")

    // CR 601.2g, 601.2h, 602.2b: its counter can't be removed once it was sacrificed for the mana
    @Test
    fun aCreatureSacrificedForManaHasNoCounterToRemove() = scenario {
        alice.battlefield(altar)
        alice.battlefield(budling, counters = listOf(Plain.p1p1 to 1))
        assertEquals(false, budling in activatable())
        alice.battlefield(bear)
        assertEquals(true, budling in activatable())
        alice.activates(budling)
        resolveAll()
        expect {
            alice.life shouldBe 23
            alice.battlefield has budling
        }
    }

    // CR 601.2g-h, 602.2b: the same for a mana ability's own cost: its counters, and its {T}
    @Test
    fun anAltarDoesntPayForTheManaAbilityOfWhatItTakes() = scenario {
        alice.battlefield(altar, seedling)
        alice.battlefield(kindler, counters = listOf(Plain.p1p1 to 1))
        alice.hand(green3)
        assertEquals(listOf<String?>(green3), castable(), "one creature pays for the other")
        alice.casts(green3)
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    @Test
    fun aloneItsManaAbilityCantBePaid() {
        scenario {
            alice.battlefield(altar, seedling)
            alice.hand(green3)
            assertEquals(emptyList(), castable())
        }
        scenario {
            alice.battlefield(altar)
            alice.battlefield(kindler, counters = listOf(Plain.p1p1 to 1))
            alice.hand(green3)
            assertEquals(emptyList(), castable())
        }
    }

    // CR 113.7a, 601.2g, 602.2a: an ability that needs nothing of its source exists apart from it once activated: the source may go for its {1}
    @Test
    fun aSourceItsAbilityDoesntNeedMayGoForItsMana() = scenario {
        alice.battlefield(altar, trickler)
        alice.hand(green1)
        assertEquals(listOf<String?>(green1), castable())
        alice.casts(green1)
        resolveAll()
        expect {
            alice.life shouldBe 21
            alice.graveyard has trickler
        }
        assertEquals(listOf<Color?>(null), alice.pool.map { it.color })
    }

    // CR 113.7a, 602.2a: activated twice, both times paid by its source's sacrifice
    @Test
    fun bothActivationsMayBePaidByTheSourcesSacrifice() = scenario {
        alice.battlefield(altar, trickler)
        alice.hand(green2)
        assertEquals(listOf<String?>(green2), castable())
        alice.casts(green2)
        resolveAll()
        expect { alice.life shouldBe 21 }
        assertEquals(0, alice.pool.size)
    }

    // CR 601.2g, 601.2h, 602.2b: the one card in hand, exiled for {R}, can't be discarded too
    @Test
    fun aCardExiledForManaCantBeDiscarded() = scenario {
        alice.battlefield(rummager)
        alice.hand(guide)
        alice.activates(rummager)
        assertEquals(emptyList(), (pending as? Decision.ManaPayment)?.suggestion.orEmpty())
    }

    /** "When this creature enters, you may pay {2} and remove a +1/+1 counter from it. If you do, you gain 3 life.", its cost written by hand: no card's text reads so yet. */
    private val waker = Cards.definition(Cards.invent("Slumbering Waker Base", "{1}{G}", "Creature — Plant", "When this creature enters, you gain 3 life.", "2/2")).let { base ->
        val face = base.faces.single()
        val enters = face.abilities.single() as Ability.Triggered
        val pay = Step.Pay(Cost(listOf(CostPart.Mana(ManaCost.parse("{2}")!!), CostPart.RemoveCounters(Plain.p1p1, Value.Fixed(1), CostObjects.Self))), payer = Players.You, bind = "paid")
        Cards.define("Slumbering Waker", CardDefinition(base.layout, listOf(face.copy(name = "Slumbering Waker", abilities = listOf(enters.copy(
            instructions = Instructions(steps = listOf(pay, Step.If(Condition.Did("paid"), enters.instructions.steps)))))))))
    }

    // CR 118.3, 608.2g: the same for a cost paid as something resolves
    @Test
    fun whatGoesForManaHasNoCounterToRemoveAsAnAbilityResolves() = scenario {
        val blessing = Cards.invent("Slumbering Blessing", "{0}", "Instant", "Put a +1/+1 counter on target creature.")
        alice.battlefield(altar, "Forest", "Forest")
        alice.hand(waker, blessing)
        alice.casts(waker, paying = listOf("Forest", "Forest#1"))
        allPass()
        alice.casts(blessing, target = waker)
        resolveAll()
        assertEquals(null, pending, "only its own sacrifice makes mana, so it can't be paid")
        expect {
            alice.battlefield has waker
            alice.life shouldBe 20
        }
    }

    // ---- Item 6: replaced production (CR 106.12b)

    private val mirror = Cards.invent("Wellspring Mirror", "{4}{G}", "Enchantment", "If you tap a permanent for mana, it produces twice as much of that mana instead.")
    private val bell = Cards.invent("Dampening Bell", "{2}", "Artifact",
        "If a land is tapped for two or more mana, it produces {C} instead of any other type and amount.")
    private val grove = Cards.invent("Fourfold Grove", null, "Land", "{T}: Add {G}. If you control four or more creatures, add {G}{G} instead.")
    private val font = Cards.invent("Twinhue Font", null, "Land", "{T}: Add two mana in any combination of {G} and/or {W}.")

    // CR 106.12b: a replacement of what a permanent tapped for mana produces applies to mana added under a condition too
    @Test
    fun manaAddedUnderAConditionIsReplacedToo() = scenario {
        alice.battlefield(mirror, grove)
        alice.activates(grove)
        assertEquals(listOf<Color?>(Color.Green, Color.Green), alice.pool.map { it.color })
    }

    // CR 106.12b: the amount is what the ability makes with its condition met
    @Test
    fun twoManaMadeUnderAConditionAreReplacedByOneColorless() = scenario(players = 3) {
        carol.battlefield(bell)
        alice.battlefield(grove, *Array(4) { bear })
        alice.activates(grove)
        assertEquals(listOf<Color?>(null), alice.pool.map { it.color })
    }

    // CR 614.5, 616.1f: once doubled the land is tapped for two mana, so the other replacement applies then
    @Test
    fun doubledManaIsTwoMana() = scenario {
        alice.battlefield(mirror, bell, "Forest")
        alice.hand(green2)
        assertEquals(emptyList(), castable())
        alice.activates("Forest")
        assertEquals(listOf<Color?>(null), alice.pool.map { it.color })
    }

    // CR 616.1, 616.1f: of a land's two mana its controller has the {C} made first, then doubled
    @Test
    fun theColorlessManaIsDoubledAfterwards() = scenario {
        alice.battlefield(mirror, bell, font)
        alice.activates(font)
        assertEquals(listOf<Color?>(null, null), alice.pool.map { it.color })
    }

    // CR 106.12, 106.12b, 608.2h: a permanent sacrificed as it is tapped for mana was tapped for mana
    @Test
    fun aPermanentGoneAsItIsTappedProducesTwiceAsMuch() = scenario {
        alice.battlefield(mirror, spent)
        alice.activates(spent)
        assertEquals(4, alice.pool.size)
    }

    // CR 106.12b: twice as much of THAT mana: two colors are chosen, then each doubled
    @Test
    fun aCombinationIsChosenBeforeItIsDoubled() = scenario {
        alice.battlefield(mirror, font)
        alice.activates(font)
        alice.answers(Answer.ColorChoice(Color.Green))
        alice.answers(Answer.ColorChoice(Color.White))
        assertEquals(null, pending)
        assertEquals(mapOf<Color?, Int>(Color.Green to 2, Color.White to 2), alice.pool.groupingBy { it.color }.eachCount())
    }

    // CR 106.12b: so no payment has three of one color and one of the other
    @Test
    fun aDoubledCombinationPaysInPairs() = scenario {
        val threeAndOne = Cards.invent("Tract of Leaves and a Feather", "{G}{G}{G}{W}", "Instant", gain)
        val twoAndTwo = Cards.invent("Tract of Leaves and Feathers", "{G}{G}{W}{W}", "Instant", gain)
        alice.battlefield(mirror, font)
        alice.hand(threeAndOne, twoAndTwo)
        assertEquals(listOf<String?>(twoAndTwo), castable())
        alice.casts(twoAndTwo)
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    // ---- Item 7: tapped for mana of a type (CR 106.12, 106.12a)

    private val obelisk = Cards.invent("Abandoned Obelisk", "{5}", "Legendary Artifact", """
        Colorless creatures you control get +2/+2.
        Whenever you tap a permanent for {C}, add an additional {C}.
        Whenever you cast a colorless spell, you gain 2 life.
    """)
    private val spent = Cards.invent("Spent Prism", "{1}", "Artifact", "{T}, Sacrifice this artifact: Add {C}{C}.")
    private val lens = Cards.invent("Bloodlit Lens", "{1}", "Artifact", """
        {T}: You gain 1 life.
        Pay 1 life: Add {C}.
    """)
    private val bracer = Cards.invent("Bracer of Hues", "{0}", "Artifact", """
        As this artifact enters, choose a color.
        Whenever a basic land is tapped for mana of the chosen color, its controller adds an additional one mana of that color.
    """)
    private val commons = Cards.invent("Twohue Commons", null, "Basic Land", "{T}: Add {G} or {W}.")

    // CR 106.12, 106.12a: tapped for {C}{C}, though it's gone when the mana is added
    @Test
    fun aPermanentSacrificedAsItIsTappedForManaTriggersToo() = scenario {
        alice.battlefield(obelisk, spent)
        alice.hand(colorless3)
        assertEquals(listOf<String?>(colorless3), castable())
        alice.activates(spent)
        assertEquals(3, alice.pool.size)
    }

    // CR 106.12: an ability without {T} in its cost doesn't tap its source for mana, even while that is tapped
    @Test
    fun aTappedPermanentsAbilityWithoutTappingIsntTappingItForMana() = scenario {
        alice.battlefield(obelisk, lens)
        alice.activates(lens, ability = 0)
        resolveAll()
        alice.activates(lens, ability = 1)
        assertEquals(1, alice.pool.size)
    }

    // CR 106.12a, 106.12b: what a replacement made it produce is what it was tapped for
    @Test
    fun theReplacedTypeIsWhatItWasTappedFor() = scenario {
        alice.battlefield(obelisk, bell, font)
        alice.activates(font)
        assertEquals(listOf<Color?>(null, null), alice.pool.map { it.color })
    }

    // CR 106.12a: only mana of the chosen color, for any player's land: the other color of a choice adds nothing
    @Test
    fun onlyTheColorItWasTappedForCounts() = scenario(players = 3) {
        alice.hand(bracer, leafFeather, green2)
        alice.battlefield(commons)
        bob.battlefield(commons)
        alice.casts(bracer)
        resolveAll()
        alice.answers(Answer.ColorChoice(Color.Green))
        resolveAll()
        assertEquals(listOf<String?>(green2), castable(), "{G}{G}, or {W} alone")
        alice.casts(green2)
        resolveAll()
        expect { alice.life shouldBe 21 }
        alice.passes()
        bob.activates(commons, color = Color.White)
        assertEquals(listOf<Color?>(Color.White), bob.pool.map { it.color })
    }

    // ---- Item 5: "that creature" of a spell with a single target

    private val usurper = Cards.invent("Sly Usurper", "{1}{R}{R}", "Legendary Creature — God", "Whenever you cast a spell that targets only a single creature, " +
        "gain control of that creature until end of turn. If it's your turn, untap that creature and it gains haste until end of turn.", "3/3")
    private val vigor = Cards.invent("Passing Vigor", "{0}", "Instant", "Target creature gets +1/+1 until end of turn.")

    // CR 601.2c, 603.2, 608.2c: the creature the spell targets, not the spell
    @Test
    fun theTargetedCreatureIsTaken() = scenario(players = 3) {
        alice.battlefield(usurper)
        carol.battlefield(bear, tapped = true)
        alice.hand(vigor)
        alice.casts(vigor, target = bear)
        resolveAll()
        expect {
            bear.controller shouldBe alice.id
            bear.tapped shouldBe false
            bear hasKeyword Keyword.Haste.kind
            bear.power shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { bear.controller shouldBe carol.id }
    }

    // CR 608.2c: in another player's turn it is taken as it is
    @Test
    fun inAnotherPlayersTurnItIsntUntapped() = scenario {
        alice.battlefield(usurper)
        bob.battlefield(bear, tapped = true)
        alice.hand(vigor)
        turn(number = 2, active = bob, step = TurnStep.Upkeep)
        bob.passes()
        alice.casts(vigor, target = bear)
        resolveAll()
        expect {
            bear.controller shouldBe alice.id
            bear.tapped shouldBe true
        }
    }
}
