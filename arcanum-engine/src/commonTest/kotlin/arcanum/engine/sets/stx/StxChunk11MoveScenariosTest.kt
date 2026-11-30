package arcanum.engine.sets.stx

import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * STX chunk 11: cards that move objects between zones: an exile that gives the old controller something (CR 608.2h), an exchange of hand and
 * graveyard (CR 701.12d), a tapped-only and a monocolored-only exile (CR 115.1, 105.2a), a land put onto the battlefield tapped, a draw of
 * two instead with eight lands (CR 614.1a), five optional graveyard targets, and a "choose two" of bounce and shuffle. Invented cards with
 * the real cards' oracle text.
 */
class StxChunk11MoveScenariosTest {
    private val annihilate = Cards.invent("Lecture of Erasure", "{5}", "Sorcery — Lesson",
        "Exile target nonland permanent. Its controller draws a card.")
    private val memory = Cards.invent("Recitation of Ashes", "{1}{W}{W}", "Sorcery — Lesson",
        "Exile target nonland permanent. Its controller creates a 3/2 red and white Spirit creature token.")
    private val reshape = Cards.invent("Reshape Matter", "{1}{U}", "Instant",
        "Exile target artifact or creature. Its controller creates a 4/4 blue and red Elemental creature token.")
    private val swap = Cards.invent("Swap of Fates", "{1}{B}{B}{B}{G}{G}{G}", "Instant", """
        Exchange your hand and graveyard.
        Exile Swap of Fates.
    """)
    private val prodigy = Cards.invent("Zim-Quad Prodigy", "{G}{U}", "Legendary Creature — Human Wizard", """
        {1}, {T}: You may put a land card from your hand onto the battlefield tapped.
        {4}, {T}: Draw a card. If you control eight or more lands, draw two cards instead.
    """, "1/2")
    private val expel = Cards.invent("Cast Aside", "{2}{W}", "Instant", "Exile target tapped creature.")
    private val verse = Cards.invent("Fading Stanza", "{W}{B}", "Instant", "Exile target monocolored permanent.")
    private val chronicle = Cards.invent("Rebuilt Chronicle", "{2}{R}{W}", "Sorcery", """
        Return up to one target artifact card, up to one target enchantment card, up to one target instant card, up to one target sorcery card, and up to one target planeswalker card from your graveyard to your hand.
        Exile Rebuilt Chronicle.
    """)
    private val tide = Cards.invent("Verdant Tide Edict", "{1}{G}{U}", "Instant", """
        Choose two —
        • Return target creature or planeswalker to its owner's hand.
        • Counter target artifact or enchantment spell.
        • Put two +1/+1 counters on target creature.
        • Target player shuffles up to three target cards from their graveyard into their library.
    """)
    private val helix = Cards.invent("Twin Recall Spiral", "{3}{G}{U}", "Sorcery",
        "Return target permanent to its owner's hand. Return target permanent card from your graveyard to your hand.")
    private val brute = Cards.invent("Quad Brute", "{3}{R}", "Creature — Ogre", "", "4/3")
    private val dual = Cards.invent("Dual Warden", "{R}{G}", "Creature — Elf", "", "2/2")
    private val cub = Cards.invent("Dorm Cub", "{1}", "Creature — Bear", "", "1/1")
    private val relic = Cards.invent("Cairn Relic", "{2}", "Artifact", "")
    private val ward = Cards.invent("Quad Ward", "{1}{W}", "Enchantment", "")
    private val bolt = Cards.invent("Lecture Spark", "{R}", "Instant", "")
    private val rite = Cards.invent("Lecture Rite", "{1}{R}", "Sorcery", "")
    private val walker = Cards.invent("Quadrangle Seer", "{3}{U}", "Planeswalker — Campus", "", null, "4")

    // CR 608.2h: "its controller" is Bob, the permanent's controller before the exile, not Alice who cast the spell; 3 players, Carol unaffected
    @Test
    fun exiledPermanentsControllerDrawsACard() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(brute)
        bob.library("Island", "Forest")
        alice.library("Swamp", "Swamp")
        carol.library("Mountain", "Mountain")
        alice.hand(annihilate)
        alice.casts(annihilate, target = brute)
        playOut()
        expect {
            bob.exile has brute
            bob.hand has "Island"
            alice.hand.size shouldBe 0
            carol.hand.size shouldBe 0
        }
    }

    // CR 608.2h, 111.2: the Spirit token is created under Bob's control, who controlled the exiled creature
    @Test
    fun exiledPermanentsControllerCreatesASpirit() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains")
        carol.battlefield(brute)
        alice.hand(memory)
        alice.casts(memory, target = brute)
        playOut()
        expect {
            carol.exile has brute
            carol.battlefield.names.count { it == "Spirit Token" } shouldBe 1
            alice.battlefield.names.count { it == "Spirit Token" } shouldBe 0
            "Spirit Token".power shouldBe 3
        }
    }

    // CR 608.2h, 111.2: the Elemental goes to the controller of the exiled creature, even when it is not the owner
    @Test
    fun exiledCreatureControllerCreatesAnElemental() = scenario {
        alice.battlefield("Island", "Island")
        bob.battlefield(brute)
        alice.hand(reshape)
        alice.casts(reshape, target = brute)
        playOut()
        expect {
            bob.exile has brute
            bob.battlefield.names.count { it == "Elemental Token" } shouldBe 1
            alice.battlefield.names.count { it == "Elemental Token" } shouldBe 0
            "Elemental Token".power shouldBe 4
        }
    }

    // CR 701.12d: hand and graveyard trade places, and the spell (still on the stack while it resolves) is exiled, not exchanged (CR 608.2n)
    @Test
    fun handAndGraveyardTradePlaces() = scenario {
        alice.battlefield(*Array(4) { "Swamp" }, *Array(3) { "Forest" })
        alice.hand(swap, cub, brute)
        alice.graveyard(relic)
        alice.casts(swap)
        playOut()
        expect {
            alice.hand has relic
            alice.hand.size shouldBe 1
            alice.graveyard has cub
            alice.graveyard has brute
            alice.graveyard.size shouldBe 2
            alice.exile has swap
        }
    }

    // CR 701.12d: an empty graveyard still lets the hand go to it
    @Test
    fun handGoesToAnEmptyGraveyard() = scenario {
        alice.battlefield(*Array(4) { "Swamp" }, *Array(3) { "Forest" })
        alice.hand(swap, cub)
        alice.casts(swap)
        playOut()
        expect {
            alice.hand.size shouldBe 0
            alice.graveyard has cub
        }
    }

    // CR 305.1, 614.1c: the land put onto the battlefield enters tapped; it was not played, so Alice's land drop stays
    @Test
    fun prodigyPutsALandOntoTheBattlefieldTapped() = scenario {
        alice.battlefield(prodigy, "Island")
        alice.hand("Forest")
        alice.activates(prodigy, ability = 0)
        playOut("Forest")
        expect {
            alice.battlefield has "Forest"
            alice.hand.size shouldBe 0
            "Forest".tapped shouldBe true
        }
    }

    // CR 608.2c: with eight lands the draw is two cards; the Prodigy itself is not a land
    @Test
    fun prodigyDrawsTwoWithEightLands() = scenario {
        alice.battlefield(prodigy, *Array(8) { "Island" })
        alice.library("Forest", "Swamp", "Mountain")
        alice.activates(prodigy, ability = 1)
        playOut()
        expect { alice.hand.size shouldBe 2 }
    }

    // CR 608.2c: with seven lands only one card is drawn
    @Test
    fun prodigyDrawsOneWithSevenLands() = scenario {
        alice.battlefield(prodigy, *Array(7) { "Island" })
        alice.library("Forest", "Swamp", "Mountain")
        alice.activates(prodigy, ability = 1)
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    // CR 115.1, 506.3: only a tapped creature is a legal target, 3 players: Bob's untapped one is not offered, Carol's tapped one is exiled
    @Test
    fun expelTargetsOnlyTappedCreatures() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains")
        bob.battlefield(cub)
        carol.battlefield(brute, tapped = true)
        alice.hand(expel)
        alice.casts(expel)
        val d = decision<Decision.Targets>()
        assertTrue(target(brute) in d.options && target(cub) !in d.options, "tapped only: ${d.options}")
        answer(Answer.Targets(listOf(target(brute))))
        playOut()
        expect {
            carol.exile has brute
            bob.battlefield has cub
        }
    }

    // CR 105.2a, 115.1: exactly one colour: the red Ogre is a target, the red-green Elf and the colourless land are not
    @Test
    fun verseTargetsOnlyMonocolouredPermanents() = scenario {
        alice.battlefield("Plains", "Swamp")
        bob.battlefield(brute, dual, "Forest")
        alice.hand(verse)
        alice.casts(verse)
        val d = decision<Decision.Targets>()
        assertTrue(target(brute) in d.options && target(dual) !in d.options, "monocolored only: ${d.options}")
        answer(Answer.Targets(listOf(target(brute))))
        playOut()
        expect { bob.exile has brute }
    }

    // CR 115.1, 400.3: up to one target of each of five card types, all return to hand, the creature card stays, and the spell is exiled
    @Test
    fun chronicleReturnsOneCardOfEachType() = scenario {
        alice.battlefield("Mountain", "Mountain", "Plains", "Plains")
        alice.graveyard(relic, ward, bolt, rite, walker, cub)
        alice.hand(chronicle)
        alice.casts(chronicle, targets = listOf(relic, ward, bolt, rite, walker))
        playOut()
        expect {
            alice.hand.size shouldBe 5
            alice.hand has relic
            alice.hand has walker
            alice.graveyard has cub
            alice.exile has chronicle
        }
    }

    // CR 115.1: with nothing to return in most graveyard categories, one target is enough and the spell is still exiled
    @Test
    fun chronicleWorksWithOnlyOneTarget() = scenario {
        alice.battlefield("Mountain", "Mountain", "Plains", "Plains")
        alice.graveyard(bolt)
        alice.hand(chronicle)
        alice.casts(chronicle, targets = listOf(bolt))
        playOut()
        expect {
            alice.hand has bolt
            alice.exile has chronicle
        }
    }

    // CR 700.2d, 701.20, 3+ players: bounce Bob's creature and make Carol shuffle two cards of her graveyard into her library
    @Test
    fun tideBouncesAndShuffles() = scenario(players = 3) {
        alice.battlefield("Forest", "Island", "Island")
        bob.battlefield(brute)
        carol.graveyard(cub, relic)
        alice.hand(tide)
        alice.casts(tide)
        answer(Answer.Modes(listOf(0, 3)))
        answer(Answer.Targets(listOf(target(brute))))
        answer(Answer.Targets(listOf(target(carol.id.value))))
        answer(Answer.Targets(listOf(target(cub), target(relic))))
        playOut()
        expect {
            bob.hand has brute
            carol.graveyard.size shouldBe 0
            carol.library.size shouldBe 2
        }
    }

    // CR 400.3, 608.2b: the permanent returns to its owner's hand (Bob's), and Alice's own graveyard permanent card to hers
    @Test
    fun helixBouncesAndRecurs() = scenario {
        alice.battlefield("Forest", "Forest", "Island", "Island", "Island")
        bob.battlefield(brute)
        alice.graveyard(relic, bolt)
        alice.hand(helix)
        alice.casts(helix, targets = listOf(brute, relic))
        playOut()
        expect {
            bob.hand has brute
            alice.hand has relic
            alice.graveyard has bolt
        }
    }
}
