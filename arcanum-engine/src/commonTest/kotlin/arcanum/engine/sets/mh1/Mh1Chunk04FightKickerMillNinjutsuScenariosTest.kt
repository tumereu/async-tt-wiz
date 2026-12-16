package arcanum.engine.sets.mh1

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertFails

/** MH1 chunk 04, played: a pump only at power 2 before a fight, a hellbent tap ability granted to Slivers, a counterspell whose mana value
 * limit rises when kicked, kicked damage that can't be prevented, a kicked draw, a mill then a shuffle of chosen graveyard cards, and ninjutsu
 * creatures (cards exiled from the damaged player's library played for free with three players, an enters trigger, a Ninja-lord draw, a
 * token copy). */
class Mh1Chunk04FightKickerMillNinjutsuScenariosTest {
    private fun ninjutsu(cost: String) =
        "Ninjutsu $cost ($cost, Return an unblocked attacker you control to hand: Put this card onto the battlefield from your hand tapped and attacking.)"

    private val lunge = Cards.invent("Feral Lunge", "{G}", "Sorcery",
        "Target creature you control gets +2/+2 until end of turn if its power is 2. Then it fights target creature you don't control. (Each deals damage equal to its power to the other.)")
    private val spinelash = Cards.invent("Spinelash Sliver", "{1}{R}", "Creature — Sliver",
        "Hellbent — As long as you have no cards in hand, Sliver creatures you control have \"{T}: This creature deals 1 damage to target player or planeswalker.\"", "2/2")
    private val curtailment = Cards.invent("Curtailment", "{1}{U}", "Instant", """
        Kicker {2} (You may pay an additional {2} as you cast this spell.)
        Counter target spell if its mana value is 2 or less. If this spell was kicked, counter that spell if its mana value is 4 or less instead.
    """.trimIndent())
    private val fury = Cards.invent("Thran Fury", "{2}{R}", "Instant", """
        Kicker {8}{R} (You may pay an additional {8}{R} as you cast this spell.)
        This spell can't be countered.
        Thran Fury deals 3 damage to any target. If this spell was kicked, instead it deals 10 damage to that permanent or player and the damage can't be prevented.
    """.trimIndent())
    private val sundering = Cards.invent("Sundering Strike", "{2}{W}", "Instant", """
        Kicker {2}{U} (You may pay an additional {2}{U} as you cast this spell.)
        Destroy target artifact or enchantment. If this spell was kicked, draw two cards.
    """.trimIndent())
    private val tide = Cards.invent("Tide of Memory", "{U}", "Sorcery", """
        Target player mills four cards. You shuffle up to four cards from your graveyard into your library.
        Replicate {2}{U}{U} (When you cast this spell, copy it for each time you paid its replicate cost. You may choose new targets for the copies.)
    """.trimIndent())
    private val kagemusha = Cards.invent("Fallen Kagemusha", "{3}{U}{B}", "Creature — Zombie Ninja", ninjutsu("{2}{U}{B}") +
        "\nWhenever this creature deals combat damage to a player, that player exiles the top two cards of their library. Until end of turn, you may play those cards without paying their mana costs.", "5/4")
    private val veilweaver = Cards.invent("Azra Veilweaver", "{3}{B}", "Creature — Azra Ninja", ninjutsu("{1}{B}") +
        "\nWhen this creature enters, target creature you control gains indestructible until end of turn.", "3/3")
    private val infiltrator = Cards.invent("Crafty Infiltrator", "{2}{U}{B}", "Creature — Vedalken Ninja", ninjutsu("{U}{B}") +
        "\nWhenever a Ninja you control deals combat damage to a player, draw a card.", "2/3")
    private val naga = Cards.invent("Mistcoil Naga", "{2}{U}", "Creature — Snake Ninja", ninjutsu("{2}{U}") +
        "\nWhenever this creature deals combat damage to a player, create a token that's a copy of this creature.", "3/1")

    private val bear = Cards.invent("Mh1c4 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Mh1c4 Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val brute = Cards.invent("Mh1c4 Brute", "{2}{R}", "Creature — Giant", "", "3/3")
    private val sliver = Cards.invent("Mh1c4 Sliver", "{R}", "Creature — Sliver", "", "1/1")
    private val shard = Cards.invent("Mh1c4 Shard", "{1}", "Artifact", "")
    private val aegis = Cards.invent("Mh1c4 Aegis", "{2}{W}", "Enchantment", "Prevent all damage that would be dealt to you.")
    private val glimpse = Cards.invent("Mh1c4 Glimpse", "{1}{U}", "Sorcery", "Draw a card.")
    private val insight = Cards.invent("Mh1c4 Insight", "{2}{U}", "Sorcery", "Draw a card.")
    private val vision = Cards.invent("Mh1c4 Vision", "{3}{U}", "Sorcery", "Draw a card.")
    private val epiphany = Cards.invent("Mh1c4 Epiphany", "{4}{U}{U}", "Sorcery", "Draw two cards.")
    private val grove = Cards.invent("Mh1c4 Grove", null, "Land", "")
    private val ninja = Cards.invent("Mh1c4 Ninja", "{1}{B}", "Creature — Human Ninja", "", "1/1")

    private fun Scenario.resolveAll() {
        var guard = 40
        while (state.stack.isNotEmpty() && pending == null && guard-- > 0) allPass()
    }

    /** Alice attacks [defender] with [attackers], nobody blocks: the declare blockers step, Alice holding priority. */
    private fun Scenario.unblockedAt(defender: String, vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers, defender = defender)
        advanceTo(TurnStep.DeclareBlockers)
    }

    // ---- Fight

    // CR 608.2c, 613.4c: a power-2 creature becomes 4/4 before it fights (CR 701.14a), so it survives the 3/3 and kills it
    @Test
    fun lungePumpsAPowerTwoCreatureBeforeTheFight() = scenario {
        alice.battlefield(bear, "Forest")
        alice.hand(lunge)
        bob.battlefield(ogre)
        alice.casts(lunge, targets = listOf(bear, ogre))
        resolveAll()
        expect {
            alice.battlefield has bear
            bear.power shouldBe 4
            bob.graveyard has ogre
        }
    }

    // CR 608.2c: a power-3 creature gets no bonus, and the two 3/3s destroy each other (CR 701.14a, 704.5g)
    @Test
    fun lungeGivesNoBonusToAnotherPower() = scenario {
        alice.battlefield(ogre, "Forest")
        alice.hand(lunge)
        bob.battlefield(brute)
        alice.casts(lunge, targets = listOf(ogre, brute))
        resolveAll()
        expect {
            alice.graveyard has ogre
            bob.graveyard has brute
        }
    }

    // ---- Hellbent

    // CR 604.2, 613.1f, 602.1: with an empty hand every Sliver Alice controls has the tap ability
    @Test
    fun spinelashSliversPingWithAnEmptyHand() = scenario {
        alice.battlefield(spinelash, sliver)
        alice.activates(sliver, target = "bob")
        resolveAll()
        expect { bob.life shouldBe 19 }
    }

    // CR 604.2: with a card in hand the Slivers have no such ability
    @Test
    fun spinelashGrantsNothingWithACardInHand() = scenario {
        alice.battlefield(spinelash, sliver)
        alice.hand(bear)
        assertFails { alice.activates(sliver, target = "bob") }
    }

    // ---- Kicker

    // CR 608.2c: not kicked, a spell of mana value 3 isn't countered and resolves
    @Test
    fun curtailmentLetsAManaValueThreeSpellResolve() = scenario {
        turn(active = bob)
        bob.battlefield("Island", "Island", "Island")
        bob.hand(insight)
        bob.library("Plains")
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(curtailment)
        bob.casts(insight)
        bob.passes()
        alice.casts(curtailment, target = insight, kicked = 0)
        resolveAll()
        expect {
            bob.hand has "Plains"
            alice.graveyard has curtailment
        }
    }

    // CR 702.33d: kicked, a spell of mana value 4 is countered (CR 701.6a)
    @Test
    fun kickedCurtailmentCountersAManaValueFourSpell() = scenario {
        turn(active = bob)
        bob.battlefield("Island", "Island", "Island", "Island")
        bob.hand(vision)
        bob.library("Plains")
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(curtailment)
        bob.casts(vision)
        bob.passes()
        alice.casts(curtailment, target = vision, kicked = 1)
        resolveAll()
        expect {
            bob.graveyard has vision
            bob.hand lacks "Plains"
        }
    }

    // CR 608.2c: not kicked, a spell of mana value 2 is countered
    @Test
    fun curtailmentCountersAManaValueTwoSpell() = scenario {
        turn(active = bob)
        bob.battlefield("Island", "Island")
        bob.hand(glimpse)
        bob.library("Plains")
        alice.battlefield("Island", "Island")
        alice.hand(curtailment)
        bob.casts(glimpse)
        bob.passes()
        alice.casts(curtailment, target = glimpse, kicked = 0)
        resolveAll()
        expect {
            bob.graveyard has glimpse
            bob.hand lacks "Plains"
        }
    }

    // CR 615.12: kicked, the 10 damage can't be prevented, so Bob's prevention shield doesn't stop it
    @Test
    fun kickedFuryIgnoresPrevention() = scenario {
        alice.battlefield(*Array(12) { "Mountain" })
        alice.hand(fury)
        bob.battlefield(aegis)
        alice.casts(fury, target = "bob", kicked = 1)
        resolveAll()
        expect { bob.life shouldBe 10 }
    }

    // CR 615.1a: not kicked, the 3 damage is prevented
    @Test
    fun unkickedFuryIsPrevented() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(fury)
        bob.battlefield(aegis)
        alice.casts(fury, target = "bob", kicked = 0)
        resolveAll()
        expect { bob.life shouldBe 20 }
    }

    // CR 702.33d: kicked, the artifact is destroyed and Alice draws two cards
    @Test
    fun kickedSunderingStrikeDrawsTwo() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Island", "Island", "Island")
        alice.hand(sundering)
        alice.library("Plains", "Island")
        bob.battlefield(shard)
        alice.casts(sundering, target = shard, kicked = 1)
        resolveAll()
        expect {
            bob.graveyard has shard
            alice.hand.size shouldBe 2
        }
    }

    // ---- Mill

    // CR 701.17a, 608.2c (chosen as it resolves), 701.24a: Bob mills four, Alice shuffles two of her three graveyard cards into her library
    @Test
    fun tideMillsThenShufflesChosenCards() = scenario {
        alice.battlefield("Island")
        alice.hand(tide)
        alice.graveyard(bear, ogre, shard)
        bob.library("Plains", "Plains", "Plains", "Plains", "Plains")
        alice.casts(tide, target = "bob", kicked = 0)
        resolveAll()
        alice.chooses(bear, ogre)
        resolveAll()
        expect {
            bob.library.size shouldBe 1
            bob.graveyard.size shouldBe 4
            alice.library has bear
            alice.library has ogre
            alice.graveyard has shard
            alice.graveyard has tide
        }
    }

    // ---- Ninjutsu

    // CR 702.49a, 702.49c (the Ninja attacks Carol, as the returned creature did); 406.3, 118.9: Carol's top two cards are exiled and Alice
    // plays both for free this turn: the land as her land drop and the six-mana sorcery with no mana left; Bob's library is untouched
    @Test
    fun kagemushaPlaysTheDamagedPlayersTopCardsForFree() = scenario(players = 3) {
        alice.battlefield(bear, "Island", "Island", "Swamp", "Swamp")
        alice.hand(kagemusha)
        alice.library("Plains", "Plains", "Plains")
        bob.library("Island", "Island")
        carol.library(epiphany, grove, "Forest")
        unblockedAt("carol", bear)
        alice.activates(kagemusha, paying = listOf("Island", "Island#1", "Swamp", "Swamp#1"))
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            carol.life shouldBe 15
            carol.exile has epiphany
            carol.exile has grove
            bob.exile.isEmpty()
        }
        advanceTo(TurnStep.PostcombatMain)
        alice.plays(grove)
        alice.casts(epiphany, way = permitted(epiphany))
        resolveAll()
        expect {
            alice.battlefield has grove
            carol.graveyard has epiphany
            alice.hand.size shouldBe 3
        }
    }

    // CR 702.49a, 603.6a: a creature put onto the battlefield by ninjutsu enters, and its enters trigger gives itself indestructible
    @Test
    fun veilweaverEntersByNinjutsuAndGainsIndestructible() = scenario {
        alice.battlefield(bear, "Swamp", "Swamp")
        alice.hand(veilweaver)
        unblockedAt("bob", bear)
        alice.activates(veilweaver, paying = listOf("Swamp", "Swamp#1"))
        resolveAll()
        playOut(veilweaver)
        expect {
            alice.hand has bear
            veilweaver.tapped shouldBe true
            veilweaver hasKeyword Keyword.Indestructible.kind
        }
    }

    // CR 702.49a, 510.2, 603.2: both Ninjas deal combat damage, the Infiltrator brought in by ninjutsu among them: two draws
    @Test
    fun infiltratorDrawsForEachNinjaThatHits() = scenario {
        alice.battlefield(ninja, bear, "Island", "Swamp")
        alice.hand(infiltrator)
        alice.library("Plains", "Plains")
        unblockedAt("bob", ninja, bear)
        alice.activates(infiltrator, paying = listOf("Island", "Swamp"), choosing = listOf(bear))
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            bob.life shouldBe 17
            alice.hand.size shouldBe 3
        }
    }

    // CR 707.2, 111.1: the copy is a 3/1 Snake Ninja token, not attacking (CR 506.3: only creatures declared or put onto the battlefield attacking)
    @Test
    fun nagaCopiesItselfAfterNinjutsu() = scenario {
        alice.battlefield(bear, "Island", "Island", "Island")
        alice.hand(naga)
        unblockedAt("bob", bear)
        alice.activates(naga, paying = listOf("Island", "Island#1", "Island#2"))
        resolveAll()
        advanceTo(TurnStep.CombatDamage)
        playOut()
        expect {
            bob.life shouldBe 17
            alice.battlefield.names.count { it == naga } shouldBe 2
        }
    }
}
