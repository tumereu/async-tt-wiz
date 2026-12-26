package arcanum.engine.sets.xln

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFails

/**
 * XLN chunk 12 in play: the invented names carry the oracle text of Kumena's Speaker, Deathless Ancient, Hostage Taker, Siren's Ruse and
 * Tishana, Voice of Thunder. The chunk's other cards play as wordings other sets already play and are parser tests only.
 */
class XlnChunk12PtMoveCountersSearchTapScenariosTest {
    private val speaker = Cards.invent("Riverchant Speaker", "{G}", "Creature — Merfolk Shaman",
        "This creature gets +1/+1 as long as you control another Merfolk or an Island.", "1/1")
    private val elder = Cards.invent("Undying Elder of the Night", "{4}{B}{B}", "Creature — Vampire Knight", """
        Flying
        Tap three untapped Vampires you control: Return this card from your graveyard to your hand.
    """.trimIndent(), "4/4")
    private val seizer = Cards.invent("Ransom Seizer", "{2}{U}{B}", "Creature — Human Pirate",
        "When this creature enters, exile another target creature or artifact until this creature leaves the battlefield. You may cast that card for as long as it remains exiled, and mana of any type can be spent to cast that spell.",
        "2/3")
    private val gambit = Cards.invent("Mermaid's Gambit", "{1}{U}", "Instant",
        "Exile target creature you control, then return that card to the battlefield under its owner's control. If a Pirate was exiled this way, draw a card.")
    private val tzana = Cards.invent("Tzana, Voice of Storms", "{5}{G}{U}", "Legendary Creature — Merfolk Shaman", """
        Tzana's power and toughness are each equal to the number of cards in your hand.
        You have no maximum hand size.
        When Tzana enters, draw a card for each creature you control.
    """.trimIndent(), "*/*")

    private val reefMerfolk = Cards.invent("Xln12 Reef Merfolk", "{G}", "Creature — Merfolk", "", "1/1")
    private val duskVampire = Cards.invent("Xln12 Dusk Vampire", "{1}{B}", "Creature — Vampire", "", "2/2")
    private val bloodVampire = Cards.invent("Xln12 Blood Vampire", "{1}{B}", "Creature — Vampire", "", "2/2")
    private val nightVampire = Cards.invent("Xln12 Night Vampire", "{1}{B}", "Creature — Vampire", "", "2/2")
    private val rivalVampire = Cards.invent("Xln12 Rival Vampire", "{1}{B}", "Creature — Vampire", "", "2/2")
    private val construct = Cards.invent("Xln12 Brass Construct", "{2}{C}", "Artifact Creature — Construct", "", "2/2")
    private val deckhand = Cards.invent("Xln12 Deckhand Pirate", "{1}{U}", "Creature — Human Pirate", "", "2/2")
    private val crab = Cards.invent("Xln12 Shore Crab", "{U}", "Creature — Crab", "", "1/2")
    private val bear = Cards.invent("Xln12 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val doom = Cards.invent("Xln12 Doom Bolt", "{B}", "Instant", "Destroy target creature.")

    // ---- Riverchant Speaker

    // CR 611.3a: "another Merfolk" doesn't count the Speaker itself, a Merfolk; an Island counts from the moment Alice controls one
    @Test
    fun speakerGrowsWithAnIslandButNotWithItself() = scenario {
        alice.battlefield(speaker, "Forest")
        alice.hand("Island")
        expect {
            speaker.power shouldBe 1
            speaker.toughness shouldBe 1
        }
        alice.plays("Island")
        expect {
            speaker.power shouldBe 2
            speaker.toughness shouldBe 2
        }
    }

    // CR 109.2, 611.3a: the opponents' Merfolk and Islands don't count (3 players); another Merfolk Alice controls does
    @Test
    fun speakerCountsAnotherMerfolkAliceControls() = scenario(players = 3) {
        alice.battlefield(speaker, "Forest")
        alice.hand(reefMerfolk)
        bob.battlefield(reefMerfolk, "Island")
        carol.battlefield("Island")
        expect { speaker.power shouldBe 1 }
        alice.casts(reefMerfolk)
        resolveAll()
        expect {
            speaker.power shouldBe 2
            speaker.toughness shouldBe 2
        }
    }

    // ---- Undying Elder of the Night

    // CR 113.6m: the ability works from the graveyard; CR 118.3, 602.2b: three untapped Vampires Alice controls pay it, one that came under her
    // control this turn too (CR 302.6 restricts only a creature's own {T} abilities); the other players' Vampires stay untapped (3 players)
    @Test
    fun elderReturnsByTappingThreeVampiresOneOfThemNew() = scenario(players = 3) {
        alice.battlefield(duskVampire, bloodVampire)
        alice.battlefield(nightVampire, sick = true)
        alice.graveyard(elder)
        bob.battlefield(rivalVampire)
        carol.battlefield(rivalVampire)
        alice.activates(elder, choosing = listOf(duskVampire, bloodVampire, nightVampire))
        resolveAll()
        expect {
            alice.hand has elder
            duskVampire.tapped shouldBe true
            bloodVampire.tapped shouldBe true
            nightVampire.tapped shouldBe true
            card(rivalVampire, 0).tapped shouldBe false
            card(rivalVampire, 1).tapped shouldBe false
        }
    }

    // CR 118.3, 701.26a: a tapped Vampire can't be tapped, and another player's Vampire isn't one Alice controls: two untapped Vampires of hers
    // can't pay it (an audit doubted the cost was limited to Vampires she controls)
    @Test
    fun elderCantReturnWithTwoUntappedVampiresOfAlices() = scenario(players = 3) {
        alice.battlefield(duskVampire, bloodVampire)
        alice.battlefield(nightVampire, tapped = true)
        alice.graveyard(elder)
        bob.battlefield(rivalVampire)
        carol.battlefield(rivalVampire)
        assertFails { alice.activates(elder, choosing = listOf(duskVampire, bloodVampire, rivalVampire)) }
    }

    // ---- Ransom Seizer

    // CR 610.3, 400.7: Bob's artifact creature is exiled until the Seizer leaves; CR 601.2a, 609.4b, 118.14: Alice casts it from exile with mana
    // of any type, three Islands paying its {2}{C} (an audit doubted the {C}: false alarm), and controls it (CR 608.3a, 110.2); cast, it is a
    // new object, so the Seizer leaving returns nothing
    @Test
    fun seizerCastsTheExiledCardWithManaOfAnyType() = scenario {
        alice.battlefield("Island", "Island", "Island", "Swamp")
        alice.hand(seizer, doom)
        bob.battlefield(construct)
        alice.castsWithoutCosts(seizer)
        playOut(construct)
        expect { bob.exile has construct }
        alice.casts(construct, paying = listOf("Island", "Island", "Island"))
        resolveAll()
        expect { construct.controller shouldBe alice.id }
        alice.casts(doom, target = seizer, paying = listOf("Swamp"))
        resolveAll()
        expect {
            alice.graveyard has seizer
            construct.zone shouldBe Zone.Battlefield
            construct.controller shouldBe alice.id
        }
    }

    // CR 610.3c: the Seizer leaving before the card is cast returns it to the battlefield under its owner's control
    @Test
    fun seizerLeavingReturnsTheCardToItsOwner() = scenario {
        alice.battlefield("Swamp")
        alice.hand(seizer, doom)
        bob.battlefield(construct)
        alice.castsWithoutCosts(seizer)
        playOut(construct)
        expect { bob.exile has construct }
        alice.casts(doom, target = seizer)
        resolveAll()
        expect {
            construct.zone shouldBe Zone.Battlefield
            construct.controller shouldBe bob.id
        }
    }

    // ---- Mermaid's Gambit

    // CR 400.7j, 608.2h: the Pirate exiled and returned draws a card ("a Pirate was exiled this way": the card as it was in exile, though it has
    // moved on to the battlefield); a creature that isn't a Pirate doesn't
    @Test
    fun gambitDrawsOnlyForAPirate() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", deckhand, crab)
        alice.hand(gambit, gambit)
        alice.library("Plains", "Plains")
        alice.casts(gambit, target = deckhand)
        resolveAll()
        expect {
            deckhand.zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe 2
        }
        alice.casts(gambit, target = crab)
        resolveAll()
        expect {
            crab.zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe 1
            alice.library.size shouldBe 1
        }
    }

    // ---- Tzana, Voice of Storms

    // CR 604.3: her power and toughness are the cards in Alice's hand; CR 608.2h: the draw counts the creatures Alice controls as it resolves,
    // Tzana included
    @Test
    fun tzanaDrawsForEachCreatureAndGrowsWithTheHand() = scenario {
        alice.battlefield(bear)
        alice.hand(tzana, "Island")
        alice.library("Plains", "Plains", "Plains")
        alice.castsWithoutCosts(tzana)
        resolveAll()
        expect {
            alice.hand.size shouldBe 3
            tzana.power shouldBe 3
            tzana.toughness shouldBe 3
        }
    }

    // CR 704.5f, 117.5: cast with no other card in hand Tzana is 0/0 and dies before her trigger is even put on the Stack (CR 603.3); it still
    // resolves, one card for each creature Alice controls then: the Bear alone
    @Test
    fun tzanaWithAnEmptyHandDiesBeforeHerDraw() = scenario {
        alice.battlefield(bear)
        alice.hand(tzana)
        alice.library("Plains", "Plains", "Plains")
        alice.castsWithoutCosts(tzana)
        resolveAll()
        expect {
            alice.graveyard has tzana
            alice.hand.size shouldBe 1
        }
    }
}
