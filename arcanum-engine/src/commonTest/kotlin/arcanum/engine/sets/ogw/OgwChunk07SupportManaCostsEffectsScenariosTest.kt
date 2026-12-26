package arcanum.engine.sets.ogw

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.sets.dft.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/*
 * OGW chunk 07, played: support with what comes after it (damage, control, a card, untapping), a trigger on creatures with +1/+1 counters dying,
 * lands whose two mana abilities share their tapped state, lands adding one more mana of a type they produced, returning a land as an
 * additional cost, and effects until end of turn. Support alone on an instant, haste with a card, and a creature pumping itself are
 * mechanically the same as tested cards: parser tests only (OgwChunk07SupportManaCostsEffectsTest).
 */
class OgwChunk07SupportManaCostsEffectsScenariosTest {
    private val p1p1 = Plain.p1p1
    private val oneCounter: List<Pair<CounterKind, Int>> = listOf(p1p1 to 1)

    private val vanguard = Cards.invent("Thornmane Vanguard", "{5}{G}{G}", "Creature — Elf Knight", """
        When this creature enters, support 6. (Put a +1/+1 counter on each of up to six other target creatures.)
        Whenever a creature you control with a +1/+1 counter on it dies, you gain 2 life.
    """, "6/6")
    private val auxiliary = Cards.invent("Thornhold Auxiliary", "{1}{G}{W}", "Creature — Elf Soldier Ally",
        "{4}{G}{W}: Support 2. (Put a +1/+1 counter on each of up to two other target creatures.)", "2/3")
    private val verdict = Cards.invent("Verdict of the Grove", "{4}{G}", "Sorcery", """
        Support 2. (Put a +1/+1 counter on each of up to two target creatures.)
        Choose up to one target creature an opponent controls. Each creature you control with a +1/+1 counter on it deals damage equal to its power to that creature.
    """)
    private val pressed = Cards.invent("Pressed to the Cause", "{4}{R}", "Sorcery", """
        Support 2. (Put a +1/+1 counter on each of up to two target creatures.)
        Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.
    """)
    private val armInArm = Cards.invent("Arm in Arm Together", "{2}{W}", "Sorcery", """
        Support 2. (Put a +1/+1 counter on each of up to two target creatures.)
        Draw a card.
    """)
    private val sharedResolve = Cards.invent("Shared Resolve of Tides", "{3}{U}", "Instant", """
        Support 2. (Put a +1/+1 counter on each of up to two target creatures.)
        Untap each creature you control with a +1/+1 counter on it.
    """)
    private val crossways = Cards.invent("Tainted Crossways", null, "Land", """
        {T}: Add {C}. ({C} represents colorless mana.)
        {T}, Pay 1 life: Add one mana of any color. Spend this mana only to cast a spell with devoid.
    """)
    private val hamlet = Cards.invent("Holdfast Hamlet", null, "Land", """
        {T}: Add {C}. ({C} represents colorless mana.)
        {T}, Tap an untapped creature you control: Add one mana of any color.
    """)
    private val ruins = Cards.invent("Drowned Gate Ruins", null, "Land", """
        {T}: Add {C}. ({C} represents colorless mana.)
        {2}{C}, {T}: Draw a card. Activate only if you have no cards in hand.
    """)
    private val strand = Cards.invent("Unmapped Strand", null, "Land", """
        {T}: Add {C}.
        {1}, {T}: Add one mana of any color.
    """)
    private val warden = Cards.invent("Angle Warden", "{4}", "Creature — Eldrazi Drone", """
        Vigilance
        {T}: Add {C}. ({C} represents colorless mana.)
    """, "2/3")
    private val wilds = Cards.invent("Wilds Reawakened", "{5}{G}{G}", "Enchantment", """
        Whenever you tap a land for mana, add one mana of any type that land produced. (The types of mana are white, blue, black, red, green, and colorless.)
        Whenever you cast a creature spell, draw a card.
    """)
    private val swallowed = Cards.invent("Swallowed by Embers", "{2}{R}", "Sorcery", """
        As an additional cost to cast this spell, return a land you control to its owner's hand.
        Swallowed by Embers deals 5 damage to target creature or planeswalker.
    """)
    private val vigor = Cards.invent("Brutish Vigor", "{1}{R}", "Instant",
        "Target creature gets +3/+1 and gains trample until end of turn. (It can deal excess combat damage to the player or planeswalker it's attacking.)")
    private val bedrock = Cards.invent("Rouse the Bedrock", "{1}{G}", "Instant",
        "Target land you control becomes a 4/4 Elemental creature with haste until end of turn. It's still a land. It must be blocked this turn if able.")
    private val tusks = Cards.invent("Curse of Tusks", "{U}", "Instant",
        "Until end of turn, target creature loses all abilities and becomes a green Elephant with base power and toughness 3/3.")
    private val vault = Cards.invent("Soaring Vault", "{1}{W}", "Instant", "Target creature gets +2/+2 and gains flying until end of turn.")
    private val skimmer = Cards.invent("Mesa Skimmer", "{4}{W}", "Creature — Elemental", """
        Flying, vigilance
        {1}{W}: Target creature with a +1/+1 counter on it gains flying and vigilance until end of turn.
    """, "2/4")

    // Supporting cards
    private val barren = OgwPlain.barren
    private val imp = Cards.invent("Voidmarked Imp", "{U}", "Creature — Eldrazi Imp", "Devoid (This card has no color.)", "1/1")
    private val colossus = Cards.invent("Hedron Colossus", "{7}", "Creature — Giant", "", "3/12")
    private val baron = Cards.invent("Gloomwing Baron", "{2}{B}", "Creature — Vampire Noble", "Flying", "1/1")
    private val bruiser = Cards.invent("Heartwood Bruiser", "{3}{G}", "Creature — Beast", "", "4/4")
    private val prism = Cards.invent("Cinder Prism", "{1}", "Artifact", "{T}: Add {R}.")
    private val glint = Cards.invent("Swift Glint", "{C}", "Instant", "You gain 1 life.")
    private val loosen = Cards.invent("Loosen the Soil", "{0}", "Instant", "Untap target land.")
    private val grove = Cards.invent("Fourfold Grove", null, "Land", "{T}: Add {G}. If you control four or more creatures, add {G}{G} instead.")
    private val grayGrove = Cards.invent("Fourfold Obelisk", "{2}", "Artifact", "{T}: Add {C}. If you control four or more creatures, add {C}{C} instead.")
    private val obelisk = Cards.invent("Abandoned Obelisk", "{5}", "Legendary Artifact", """
        Colorless creatures you control get +2/+2.
        Whenever you tap a permanent for {C}, add an additional {C}.
        Whenever you cast a colorless spell, you gain 2 life.
    """)
    private val nursery = Cards.invent("Kinless Nursery", null, "Land", "{T}: Add {G} for each creature you control.")
    private val flame = Cards.invent("Tithing Flame", "{3}{R}", "Enchantment", "Whenever a player taps a land for mana, this enchantment deals 1 damage to that player.")
    private val withering = Cards.invent("Creeping Withering", "{1}{B}", "Instant", "Put three -1/-1 counters on target creature.")
    private val slowWithering = Cards.invent("Slow Withering", "{B}", "Instant", "Put a -1/-1 counter on target creature.")
    private val reckoning = Cards.invent("Final Reckoning Day", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")

    private fun times(n: Int, name: String): Array<String> = Array(n) { name }

    // ---- Support (CR 701.41a) and creatures with +1/+1 counters dying

    // CR 701.41a (up to six others, whoever controls them), 109.5 ("a creature you control"): only Alice's creature with a counter gives life
    @Test
    fun supportSixThenOnlyYourCounteredCreaturesGiveLife() = scenario(players = 3) {
        alice.battlefield(Plain.bear, Plain.elf, *times(7, "Forest"), *times(3, "Swamp"))
        carol.battlefield(Plain.ogre)
        alice.hand(vanguard, Plain.doom, Plain.doom, Plain.doom)
        alice.casts(vanguard, paying = times(7, "Forest").toList())
        resolveAll()
        val choice = decision<Decision.Targets>()
        assertEquals(6, choice.max)
        assertEquals(0, choice.min)
        assertEquals(setOf(target(Plain.bear), target(Plain.elf), target(Plain.ogre)), choice.options.toSet())
        targets(Plain.bear, Plain.ogre)
        expect {
            Plain.bear.counters(p1p1) shouldBe 1
            Plain.ogre.counters(p1p1) shouldBe 1
            Plain.elf.counters(p1p1) shouldBe 0
            vanguard.counters(p1p1) shouldBe 0
        }
        alice.casts(Plain.doom, target = Plain.elf)
        resolveAll()
        alice.casts(Plain.doom, target = Plain.ogre)
        resolveAll()
        expect { alice.life shouldBe 20 }
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            alice.graveyard has Plain.bear
            alice.life shouldBe 22
        }
    }

    // CR 603.10a: it dies together with them and still sees them die; it has no counter itself, nor does the Turtle, and Bob's isn't Alice's
    @Test
    fun itSeesCounteredCreaturesDieWithIt() = scenario {
        alice.battlefield(vanguard, Plain.turtle, *times(4, "Plains"))
        alice.battlefield(Plain.bear, Plain.elf, counters = oneCounter)
        bob.battlefield(Plain.ogre, counters = oneCounter)
        alice.hand(reckoning)
        alice.casts(reckoning)
        resolveAll()
        expect {
            alice.graveyard has vanguard
            alice.life shouldBe 24
            bob.life shouldBe 20
        }
    }

    // CR 603.10a: with a counter on it, its own death counts ("a creature you control")
    @Test
    fun itsOwnDeathCountsWithACounter() = scenario {
        alice.battlefield("Swamp")
        alice.battlefield(vanguard, counters = oneCounter)
        alice.hand(Plain.doom)
        alice.casts(Plain.doom, target = vanguard)
        resolveAll()
        expect {
            alice.graveyard has vanguard
            alice.life shouldBe 22
        }
    }

    // CR 704.8, 704.5q: it had the +1/+1 counter when it was last on the battlefield, though a -1/-1 counter would have removed it
    @Test
    fun aCounterThatWouldHaveCancelledOutStillCounts() = scenario {
        alice.battlefield(vanguard, "Swamp", "Swamp")
        alice.battlefield(Plain.bear, counters = oneCounter)
        alice.hand(withering)
        alice.casts(withering, target = Plain.bear)
        resolveAll()
        expect {
            alice.graveyard has Plain.bear
            alice.life shouldBe 22
        }
    }

    // CR 701.41a: support of a permanent's activated ability never targets that permanent; any other creature will do
    @Test
    fun supportOfAnActivatedAbilityLeavesOutItsSource() = scenario {
        alice.battlefield(auxiliary, Plain.bear, *times(3, "Forest"), *times(3, "Plains"))
        bob.battlefield(Plain.ogre)
        alice.activates(auxiliary)
        val choice = decision<Decision.Targets>()
        assertEquals(setOf(target(Plain.bear), target(Plain.ogre)), choice.options.toSet())
        assertEquals(2, choice.max)
        playOut(Plain.bear, Plain.ogre)
        expect {
            Plain.bear.counters(p1p1) shouldBe 1
            Plain.ogre.counters(p1p1) shouldBe 1
            auxiliary.counters(p1p1) shouldBe 0
        }
    }

    // CR 115.3 (the Colossus for each "target"), 608.2c (support first): the Bear deals 2 + 1 and the Elf, which had a counter, 1 + 1; not the
    // Turtle, which has none, nor Carol's creature with one
    @Test
    fun everyCounteredCreatureYouControlDealsItsPower() = scenario(players = 3) {
        alice.battlefield(Plain.bear, Plain.turtle, *times(5, "Forest"))
        alice.battlefield(Plain.elf, counters = oneCounter)
        bob.battlefield(colossus)
        carol.battlefield(Plain.giant, counters = oneCounter)
        alice.hand(verdict)
        alice.casts(verdict, targets = listOf(Plain.bear, colossus, colossus))
        resolveAll()
        expect {
            Plain.bear.power shouldBe 3
            colossus.power shouldBe 4
            colossus.toughness shouldBe 13
            colossus.view.obj?.damage shouldBe 5
        }
    }

    // CR 115.6 ("up to one"): with no creature chosen to be dealt damage, the support still happens
    @Test
    fun supportWithoutACreatureToDamage() = scenario {
        alice.battlefield(Plain.bear, Plain.elf, *times(5, "Forest"))
        bob.battlefield(Plain.ogre)
        alice.hand(verdict)
        alice.casts(verdict, targets = listOf(Plain.bear, Plain.elf))
        assertEquals(listOf(target(Plain.ogre)), decision<Decision.Targets>().options)
        answer(Answer.Targets(emptyList()))
        playOut()
        expect {
            Plain.bear.counters(p1p1) shouldBe 1
            Plain.elf.counters(p1p1) shouldBe 1
            Plain.ogre.view.obj?.damage shouldBe 0
            alice.graveyard has verdict
        }
    }

    // CR 115.3 (one creature for both), 613.1b, 702.10b, 514.2: Bob's tapped Ogre gets the counter, attacks him for 4 and goes back to him; the
    // counter stays (CR 122.1)
    @Test
    fun theCreatureTakenCanBeSupportedToo() = scenario {
        alice.battlefield(Plain.bear, *times(5, "Mountain"))
        bob.battlefield(Plain.ogre, tapped = true)
        alice.hand(pressed)
        alice.casts(pressed, targets = listOf(Plain.bear, Plain.ogre, Plain.ogre))
        resolveAll()
        expect {
            Plain.bear.counters(p1p1) shouldBe 1
            Plain.ogre.controller shouldBe alice.id
            Plain.ogre.tapped shouldBe false
            Plain.ogre hasKeyword Keyword.Haste
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.ogre)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            Plain.ogre.controller shouldBe bob.id
            Plain.ogre.counters(p1p1) shouldBe 1
            Plain.ogre lacksKeyword Keyword.Haste
        }
    }

    // CR 115.6, 608.2b: cast with no targets it isn't targeted, so it resolves and draws
    @Test
    fun supportingNothingStillDraws() = scenario {
        alice.battlefield(Plain.bear, *times(3, "Plains"))
        alice.library("Island", "Swamp")
        alice.hand(armInArm)
        alice.casts(armInArm)
        decision<Decision.Targets>()
        answer(Answer.Targets(emptyList()))
        playOut()
        expect {
            alice.hand has "Island"
            Plain.bear.counters(p1p1) shouldBe 0
        }
    }

    // CR 608.2b: with every target gone it doesn't resolve: no card
    @Test
    fun withEveryTargetGoneNoCardIsDrawn() = scenario {
        alice.battlefield(Plain.bear, *times(3, "Plains"))
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        alice.library("Island", "Swamp")
        alice.hand(armInArm)
        alice.casts(armInArm, target = Plain.bear)
        alice.passes()
        bob.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            alice.graveyard has armInArm
            alice.hand.isEmpty()
            alice.library.size shouldBe 2
        }
    }

    // CR 608.2b: with one of two targets gone the other gets its counter and the card is drawn
    @Test
    fun withOneTargetGoneTheRestHappens() = scenario {
        alice.battlefield(Plain.bear, Plain.elf, *times(3, "Plains"))
        bob.battlefield("Swamp")
        bob.hand(Plain.doom)
        alice.library("Island", "Swamp")
        alice.hand(armInArm)
        alice.casts(armInArm, targets = listOf(Plain.bear, Plain.elf))
        alice.passes()
        bob.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            Plain.elf.counters(p1p1) shouldBe 1
            alice.hand has "Island"
        }
    }

    // CR 608.2c, 701.26b: the creature just supported and the one that had a counter untap; not one without, nor Carol's supported one
    @Test
    fun yourCounteredCreaturesUntap() = scenario(players = 3) {
        alice.battlefield(*times(4, "Island"))
        alice.battlefield(Plain.bear, Plain.ogre, tapped = true)
        alice.battlefield(Plain.elf, tapped = true, counters = oneCounter)
        carol.battlefield(Plain.giant, tapped = true)
        alice.hand(sharedResolve)
        alice.casts(sharedResolve, targets = listOf(Plain.bear, Plain.giant))
        resolveAll()
        expect {
            Plain.bear.tapped shouldBe false
            Plain.elf.tapped shouldBe false
            Plain.ogre.tapped shouldBe true
            Plain.giant.counters(p1p1) shouldBe 1
            Plain.giant.tapped shouldBe true
        }
    }

    // ---- Lands and mana (CR 106, 605)

    // CR 106.6, 702.114a, 119.4: for 1 life, blue mana that casts the spell with devoid; not a blue one, nor a colorless one without devoid
    @Test
    fun manaForASpellWithDevoidOnly() = scenario {
        alice.battlefield(crossways)
        alice.hand(imp, Plain.study, prism)
        alice.activates(crossways, ability = 1, color = Color.Blue)
        expect { alice.life shouldBe 19 }
        assertEquals(listOf<String?>(imp), castable())
        alice.casts(imp)
        resolveAll()
        expect {
            alice.battlefield has imp
            alice.life shouldBe 19
        }
    }

    // CR 118.3, 106.6: its {C} has no limit and costs no life, and once tapped for it the other ability can't be paid
    @Test
    fun itsColorlessManaIsFree() = scenario {
        alice.battlefield(crossways)
        alice.hand(imp, Plain.study, prism)
        alice.activates(crossways, ability = 0)
        assertEquals(listOf<String?>(prism), castable())
        alice.casts(prism)
        resolveAll()
        expect {
            alice.battlefield has prism
            alice.life shouldBe 20
        }
    }

    // CR 118.3, 701.26a, 302.6 (audit unsure: false alarm): "an untapped creature you control": not the tapped Ogre nor Bob's Giant; the Elf that
    // came this turn will do, since the cost has no {T} of its own
    @Test
    fun onlyYourUntappedCreaturesPay() = scenario {
        alice.battlefield(hamlet, Plain.bear)
        alice.battlefield(Plain.elf, sick = true)
        alice.battlefield(Plain.ogre, tapped = true)
        bob.battlefield(Plain.giant)
        alice.activates(hamlet, ability = 1, color = Color.Blue)
        assertEquals(setOf(card(Plain.bear), card(Plain.elf)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(Plain.elf)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.Blue))
        expect {
            hamlet.tapped shouldBe true
            Plain.elf.tapped shouldBe true
            Plain.bear.tapped shouldBe false
            Plain.giant.tapped shouldBe false
        }
        assertEquals(listOf<Color?>(Color.Blue), alice.pool.map { it.color })
    }

    // CR 118.3 (audit unsure: false alarm): with only a tapped creature of Alice's and an opponent's untapped one, it makes no colored mana
    @Test
    fun noUntappedCreatureOfYoursNoColoredMana() = scenario {
        alice.battlefield(hamlet)
        alice.battlefield(Plain.ogre, tapped = true)
        bob.battlefield(Plain.giant)
        alice.hand(Plain.study, prism)
        assertEquals(listOf<String?>(prism), castable())
    }

    // CR 118.3: tapped for {C}, it can't be tapped again for colored mana; untapped, it casts the blue spell with the Bear
    @Test
    fun oneTapForEitherManaAbility() {
        scenario {
            alice.battlefield(hamlet, Plain.bear)
            alice.hand(Plain.study)
            assertEquals(listOf<String?>(Plain.study), castable())
            alice.activates(hamlet, ability = 0)
            assertEquals(emptyList(), castable())
        }
        scenario {
            alice.battlefield(hamlet, Plain.bear)
            alice.library("Island", "Swamp")
            alice.hand(Plain.study)
            alice.casts(Plain.study)
            resolveAll()
            expect {
                Plain.bear.tapped shouldBe true
                alice.hand has "Island"
            }
        }
    }

    // CR 602.1b: the condition is checked as it is activated: a card drawn in response doesn't stop it (CR 113.7a); Bob's hand doesn't matter
    @Test
    fun drawsWithAnEmptyHand() = scenario {
        alice.battlefield(ruins, barren, barren, barren, Plain.looter)
        alice.library("Island", "Swamp", "Forest")
        bob.hand("Plains")
        alice.activates(ruins, ability = 1)
        alice.activates(Plain.looter)
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            ruins.tapped shouldBe true
        }
    }

    // CR 602.1b
    @Test
    fun aCardInHandStopsTheActivation() = scenario {
        alice.battlefield(ruins, barren, barren, barren)
        alice.hand("Island")
        alice.library("Swamp", "Forest")
        assertFailsWith<IllegalArgumentException> { alice.activates(ruins, ability = 1) }
    }

    // CR 107.4c, 118.3: {C} only from colorless mana, and the land tapped for the cost can't make it
    @Test
    fun coloredManaDoesntPayItsColorlessSymbol() = scenario {
        alice.battlefield(ruins, *times(3, "Forest"))
        alice.library("Swamp", "Forest")
        alice.activates(ruins, ability = 1)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty(), "three green mana can't pay {2}{C}")
    }

    // CR 605.3a, 118.3: its {1} comes from another source: alone it makes only {C}
    @Test
    fun colorNeedsAnotherSourcesMana() {
        scenario {
            alice.battlefield(strand)
            alice.hand(Plain.study, prism)
            assertEquals(listOf<String?>(prism), castable())
        }
        scenario {
            alice.battlefield(strand, barren)
            alice.library("Island", "Swamp")
            alice.hand(Plain.study)
            alice.casts(Plain.study)
            resolveAll()
            expect {
                strand.tapped shouldBe true
                barren.tapped shouldBe true
                alice.hand has "Island"
            }
        }
    }

    // CR 118.3: tapped for {C} it no longer makes colored mana, whatever else could pay the {1}
    @Test
    fun tappedForColorlessItMakesNoColor() = scenario {
        alice.battlefield(strand, barren)
        alice.hand(Plain.study)
        assertEquals(listOf<String?>(Plain.study), castable())
        alice.activates(strand, ability = 0)
        assertEquals(emptyList(), castable())
    }

    // CR 702.20b, 510.1a: attacking doesn't tap it, so it can be tapped for mana while attacking, and tapped it still deals its damage
    @Test
    fun attacksAndThenMakesMana() = scenario {
        alice.battlefield(warden)
        alice.hand(glint)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(warden)
        expect { warden.tapped shouldBe false }
        alice.casts(glint)
        resolveAll()
        expect {
            warden.tapped shouldBe true
            alice.life shouldBe 21
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // CR 605.1b, 605.4a: two Forests pay {3}{G}; casting the creature draws a card (CR 603.2)
    @Test
    fun landsPayTwiceAndCreatureSpellsDraw() = scenario {
        alice.battlefield(wilds, "Forest", "Forest")
        alice.library("Island", "Swamp")
        alice.hand(bruiser)
        assertEquals(listOf<String?>(bruiser), castable())
        alice.casts(bruiser)
        resolveAll()
        expect {
            alice.battlefield has bruiser
            card("Forest", 0).tapped shouldBe true
            card("Forest", 1).tapped shouldBe true
            alice.hand has "Island"
            alice.hand.size shouldBe 1
        }
    }

    // CR 106.1b, 106.12: colorless is a type of mana; "you tap a land": not a creature, nor another player's land
    @Test
    fun onlyYourLandsAddOneMoreColorlessToo() = scenario(players = 3) {
        alice.battlefield(wilds, barren, warden)
        bob.battlefield("Forest")
        alice.activates(barren)
        assertEquals(listOf<Color?>(null, null), alice.pool.map { it.color })
        alice.activates(warden)
        assertEquals(3, alice.pool.size)
        alice.passes()
        bob.activates("Forest")
        assertEquals(listOf<Color?>(Color.Green), bob.pool.map { it.color })
        assertEquals(3, alice.pool.size)
    }

    // CR 106.6: the limit is on the mana the land's own ability makes, not on the mana the triggered ability adds: of the two blue mana one casts
    // any blue spell, the other only one with devoid
    @Test
    fun theManaAddedHasNoneOfTheLandsLimits() = scenario {
        alice.battlefield(wilds, crossways)
        alice.library("Island", "Swamp", "Forest")
        alice.hand(Plain.study, Plain.study, imp)
        alice.activates(crossways, ability = 1, color = Color.Blue)
        assertEquals(listOf<Color?>(Color.Blue, Color.Blue), alice.pool.map { it.color })
        assertEquals(1, alice.pool.count { it.restriction != null })
        alice.casts(Plain.study)
        resolveAll()
        expect { alice.hand has "Island" }
        assertEquals(listOf<String?>(imp), castable())
        alice.casts(imp)
        resolveAll()
        expect { alice.battlefield has imp }
    }

    private val horror = Cards.invent("Wastes-Born Horror", "{C}{C}{G}", "Creature — Eldrazi", "", "3/3")
    private val atoll = Cards.invent("Tidewrack Atoll", null, "Land", "{T}: Add {C}{G}.")

    // CR 106.1b, 106.12: a land that makes {C}{G} lets the player add {C} as well as {G}
    @Test
    fun theTypeAddedMayBeColorlessWhenTheLandMadeAColorToo() = scenario {
        alice.battlefield(wilds, atoll)
        alice.library("Island", "Swamp")
        alice.hand(horror)
        assertEquals(listOf<String?>(horror), castable())
        alice.casts(horror)
        resolveAll()
        expect {
            alice.battlefield has horror
            atoll.tapped shouldBe true
        }
    }

    // CR 106.12a: the type the land produced this time, not what it made earlier and is still in the pool
    @Test
    fun theTypeAddedIsOfThisTapNotOfAnEarlierOne() = scenario {
        alice.battlefield(wilds, crossways)
        alice.hand(loosen)
        alice.activates(crossways, ability = 1, color = Color.Blue)
        alice.casts(loosen, target = crossways)
        resolveAll()
        expect { crossways.tapped shouldBe false }
        alice.activates(crossways, ability = 0)
        assertEquals(null, pending, "it made only {C} this time: nothing to choose")
        assertEquals(listOf<Color?>(Color.Blue, Color.Blue, null, null), alice.pool.map { it.color })
    }

    // CR 605.4a, 608.2c: the triggered ability resolves after the whole mana ability, also when a condition decides what that one makes
    @Test
    fun theTypeAddedIsKnownAfterAnAbilityWithAConditionToo() = scenario {
        alice.battlefield(wilds, grove)
        alice.activates(grove)
        assertEquals(null, pending, "it made only {G}: nothing to choose")
        assertEquals(listOf<Color?>(Color.Green, Color.Green), alice.pool.map { it.color })
    }

    // CR 106.12a, 605.4a: the same for "whenever you tap a permanent for {C}": it resolves at once, never on the stack
    @Test
    fun manaAddedUnderAConditionTriggersForItsTypeAtOnce() = scenario {
        alice.battlefield(obelisk, grayGrove)
        alice.activates(grayGrove)
        assertEquals(0, state.stack.size)
        assertEquals(listOf<Color?>(null, null), alice.pool.map { it.color })
    }

    // CR 106.12a: a land whose ability makes no mana isn't tapped for mana
    @Test
    fun aLandThatMadeNoManaAddsNone() = scenario {
        alice.battlefield(wilds, nursery)
        alice.activates(nursery)
        assertEquals(null, pending, "it made no mana: nothing to choose")
        expect { nursery.tapped shouldBe true }
        assertEquals(0, alice.pool.size)
    }

    // CR 106.12a: the same for a triggered ability that isn't a mana ability (CR 605.5a: that one uses the stack)
    @Test
    fun onlyALandThatMadeManaWasTappedForMana() = scenario(players = 3) {
        alice.battlefield(flame, nursery)
        bob.battlefield("Forest")
        alice.activates(nursery)
        resolveAll()
        expect {
            nursery.tapped shouldBe true
            alice.life shouldBe 20
        }
        alice.passes()
        bob.activates("Forest")
        resolveAll()
        expect { bob.life shouldBe 19 }
    }

    // ---- An additional cost of returning a land (CR 118.8, 601.2h)

    // CR 601.2g, 601.2h: mana abilities come before the costs are paid, so the land returned can be tapped for mana first: three lands are enough
    @Test
    fun theLandReturnedPaysForItFirst() = scenario {
        alice.battlefield("Mountain", "Mountain", "Island")
        bob.battlefield(Plain.giant)
        alice.hand(swallowed)
        alice.casts(swallowed, target = Plain.giant, choosing = listOf("Island"))
        expect {
            alice.hand has "Island"
            card("Mountain", 0).tapped shouldBe true
            card("Mountain", 1).tapped shouldBe true
        }
        resolveAll()
        expect { bob.graveyard has Plain.giant }
    }

    // CR 118.3, 118.8: with no land it can't be cast, whatever mana there is; other players' lands don't pay
    @Test
    fun withoutALandItCantBeCast() = scenario(players = 3) {
        alice.battlefield(prism, prism, prism)
        bob.battlefield(Plain.giant, "Island")
        carol.battlefield("Forest")
        alice.hand(swallowed, Plain.shock)
        assertEquals(listOf<String?>(Plain.shock), castable())
    }

    // CR 400.3: a land of Bob's that Alice controls goes to his hand
    @Test
    fun theLandReturnsToItsOwner() = scenario {
        alice.battlefield(prism, prism, prism)
        bob.battlefield(Plain.giant, "Island")
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf("Island"), duration = Duration.Indefinitely)
        alice.hand(swallowed)
        alice.casts(swallowed, target = Plain.giant)
        resolveAll()
        expect {
            bob.hand has "Island"
            alice.hand.isEmpty()
            bob.graveyard has Plain.giant
        }
    }

    // ---- Until end of turn (CR 514.2)

    // CR 702.19b, 510.1c: a blocked 2/2 becomes 5/3 with trample: 4 to the 1/4 blocker, 1 to Bob
    @Test
    fun aBlockedCreatureTramplesOver() = scenario {
        alice.battlefield(Plain.bear, "Mountain", "Mountain")
        bob.battlefield(Plain.turtle)
        alice.hand(vigor)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.turtle to Plain.bear)
        alice.casts(vigor, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 5
            Plain.bear.toughness shouldBe 3
        }
        allPass()
        divideAsSuggested()
        expect {
            bob.life shouldBe 19
            bob.graveyard has Plain.turtle
            Plain.bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 205.1b, 702.10b, 509.1c, 514.2: a land played this turn attacks as a 4/4; Carol, attacked, has to block it; at the end it is only a land
    @Test
    fun theLandAttacksAndHasToBeBlocked() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest")
        carol.battlefield(Plain.wall)
        alice.hand("Mountain", bedrock)
        alice.plays("Mountain")
        alice.casts(bedrock, target = "Mountain", paying = listOf("Forest", "Forest"))
        resolveAll()
        expect {
            "Mountain".types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            "Mountain".subtypes.toSet() shouldBe setOf(Subtype("Mountain"), Subtype("Elemental"))
            "Mountain".power shouldBe 4
            "Mountain".toughness shouldBe 4
            "Mountain" hasKeyword Keyword.Haste
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Mountain", defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { carol.blocks() }
        carol.blocks(Plain.wall to "Mountain")
        advanceTo(TurnStep.EndOfCombat)
        expect {
            carol.life shouldBe 20
            carol.graveyard has Plain.wall
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            "Mountain".types shouldBe listOf(CardType.Land)
            "Mountain".subtypes shouldBe listOf(Subtype("Mountain"))
        }
    }

    // CR 205.1a, 105.3, 613.1f, 613.4b, 613.4c: a flying black Vampire 1/1 with a +1/+1 counter becomes a green Elephant 4/4 that can't fly
    @Test
    fun aCreatureBecomesAGreenElephant() = scenario {
        alice.battlefield("Island")
        bob.battlefield(baron, counters = oneCounter)
        alice.hand(tusks)
        alice.casts(tusks, target = baron)
        resolveAll()
        expect {
            baron.power shouldBe 4
            baron.toughness shouldBe 4
            baron.colors shouldBe listOf(Color.Green)
            baron.subtypes shouldBe listOf(Subtype("Elephant"))
            baron lacksKeyword Keyword.Flying
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            baron.power shouldBe 2
            baron.colors shouldBe listOf(Color.Black)
            baron.subtypes.toSet() shouldBe setOf(Subtype("Vampire"), Subtype("Noble"))
            baron hasKeyword Keyword.Flying
        }
    }

    // CR 205.1a (only creature types are replaced), 613.7 (the later effect), 305.6: an animated Mountain is an Elephant and still a Mountain, without
    // haste or its mana ability
    @Test
    fun anAnimatedLandBecomesAnElephantLand() = scenario {
        alice.battlefield("Mountain", "Forest", "Forest", "Island")
        alice.hand(bedrock, tusks)
        alice.casts(bedrock, target = "Mountain", paying = listOf("Forest", "Forest"))
        resolveAll()
        alice.casts(tusks, target = "Mountain", paying = listOf("Island"))
        resolveAll()
        expect {
            "Mountain".types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            "Mountain".subtypes.toSet() shouldBe setOf(Subtype("Mountain"), Subtype("Elephant"))
            "Mountain".power shouldBe 3
            "Mountain".colors shouldBe listOf(Color.Green)
            "Mountain" lacksKeyword Keyword.Haste
            "Mountain".view.characteristics!!.abilities.isEmpty() shouldBe true
        }
    }

    // CR 702.9b, 613.4c: given flying as it attacks, the Bear can't be blocked by the Ogre; the flyer that can block it dies to a 4/4
    @Test
    fun givenFlyingItIsBlockedOnlyByAFlyer() = scenario {
        alice.battlefield(Plain.bear, "Plains", "Plains")
        bob.battlefield(Plain.ogre, Plain.flyer)
        alice.hand(vault)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        alice.casts(vault, target = Plain.bear)
        resolveAll()
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(Plain.ogre to Plain.bear) }
        bob.blocks(Plain.flyer to Plain.bear)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.bear.toughness shouldBe 4
            bob.graveyard has Plain.flyer
            bob.life shouldBe 20
        }
    }

    // CR 115.1c, 702.20b: only the creature with a +1/+1 counter can be the target; with vigilance it attacks without tapping
    @Test
    fun aCounteredCreatureFliesAndStaysUntapped() = scenario {
        alice.battlefield(skimmer, Plain.elf, "Plains", "Plains")
        alice.battlefield(Plain.bear, counters = oneCounter)
        bob.battlefield(Plain.ogre)
        alice.activates(skimmer)
        assertEquals(listOf(target(Plain.bear)), decision<Decision.Targets>().options)
        playOut(Plain.bear)
        expect { Plain.bear hasKeyword Keyword.Flying }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        expect { Plain.bear.tapped shouldBe false }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    // CR 608.2b, 704.5q: its counter removed in response, the creature is no longer a legal target
    @Test
    fun withoutItsCounterItIsNoLongerATarget() = scenario {
        alice.battlefield(skimmer, "Plains", "Plains")
        alice.battlefield(Plain.bear, counters = oneCounter)
        bob.battlefield("Swamp")
        bob.hand(slowWithering)
        alice.activates(skimmer, target = Plain.bear)
        alice.passes()
        bob.casts(slowWithering, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.bear.counters(p1p1) shouldBe 0
            Plain.bear lacksKeyword Keyword.Flying
            Plain.bear lacksKeyword Keyword.Vigilance
        }
    }
}
