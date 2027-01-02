package arcanum.engine.sets.avr

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.bng.attacksToBlocks
import arcanum.engine.sets.bng.untapsForAlice
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ltr.unblocked
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ths.fightOut
import arcanum.engine.setup.GameResult
import arcanum.engine.setup.result
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Avacyn Restored chunk 12, played: a look only while alone, life lost by each player and an X found once, costs nobody can pay, untapped and flying creatures
 * made larger, combat damage turned into exiled cards, counters for what enters, attacks and dies, a sacrifice of another creature, Zombies exiled and a
 * Wizard untapped by Humans. The cards are invented, with the set's oracle wording.
 */
class AvrChunk12LookToUntapScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val charge = CounterKind.Named("charge")

    private val specter = Cards.invent("Solitary Specter", "{3}{U}{U}", "Creature — Spirit", """
        Hexproof (This creature can't be the target of spells or abilities your opponents control.)
        Whenever this creature deals combat damage to a player, if you control no other creatures, look at the top four cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.
    """, "4/4")
    private val reaping = Cards.invent("Vigor Reaping", "{2}{B}", "Sorcery",
        "Target player loses X life and you gain X life, where X is the greatest power among creatures you control.")
    private val fiend = Cards.invent("Cinderbound Fiend", "{1}{B}{B}", "Creature — Demon", "When this creature dies, each player loses 3 life.", "3/2")
    private val festival = Cards.invent("Seraph of Festival", "{1}{W}{W}{W}", "Creature — Angel", """
        Flying
        Other nonblack creatures you control get +1/+1.
        Players can't pay life or sacrifice creatures to cast spells or activate abilities.
    """, "3/3")
    private val litany = Cards.invent("Builders' Litany", "{3}{W}", "Enchantment", "Untapped creatures you control get +0/+2.")
    private val updrafts = Cards.invent("Kindly Updrafts", "{1}{U}", "Enchantment", "Creatures you control with flying get +1/+1.")
    private val chirurgeon = Cards.invent("Fog Chirurgeon", "{1}{B}", "Creature — Spirit",
        "If combat damage would be dealt to this creature, prevent that damage and exile that many cards from the top of your library.", "2/1")
    private val campaign = Cards.invent("Wardens' Campaign", "{3}{W}{W}", "Enchantment",
        "Whenever a creature you control enters, put a +1/+1 counter on each creature you control.")
    private val cache = Cards.invent("Grovewardens' Cache", "{1}{G}{G}", "Enchantment", """
        Whenever a creature you control attacks, put a charge counter on this enchantment.
        Remove a charge counter from this enchantment: Add one mana of any color.
    """)
    private val vampire = Cards.invent("Ridgecastle Vampire", "{3}{R}", "Creature — Vampire", """
        Whenever this creature deals combat damage to a player, put a +1/+1 counter on it.
        Whenever another creature dies, put a +1/+1 counter on this creature.
    """, "2/2")
    private val overseer = Cards.invent("Fiendish Overseer", "{2}{B}", "Creature — Demon", """
        Flying
        At the beginning of your upkeep, sacrifice a creature other than this creature.
    """, "4/3")
    private val justiciar = Cards.invent("Vesper Justiciar", "{3}{W}", "Creature — Human Cleric",
        "{2}{W}, {T}: Tap target creature. If that creature is a Zombie, exile it.", "2/1")
    private val skipper = Cards.invent("Skipper of the Fog", "{2}{U}", "Creature — Human Wizard", """
        Whenever another Human you control enters, untap this creature.
        {1}{U}, {T}: You may tap or untap target permanent.
    """, "2/3")

    private val bear = Cards.invent("Lowmarsh Bear A12", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Lowmarsh Ogre A12", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val rat = Cards.invent("Lowmarsh Rat A12", "{B}", "Creature — Rat", "", "1/1")
    private val golem = Cards.invent("Lowmarsh Golem A12", "{2}", "Artifact Creature — Golem", "", "2/2")
    private val zombie = Cards.invent("Lowmarsh Zombie A12", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val trinket = Cards.invent("Lowmarsh Trinket A12", "{1}", "Artifact", "")
    private val colossus = Cards.invent("Lowmarsh Colossus A12", "{4}{W}", "Creature — Avatar",
        "Lowmarsh Colossus A12's power and toughness are each equal to your life total.", "*/*")
    private val relentless = Cards.invent("Lowmarsh Wrecker A12", "{2}{R}", "Creature — Ogre",
        "Damage that would be dealt by this creature can't be prevented.", "3/3")
    private val doom = Cards.invent("Lowmarsh Doom A12", "{B}", "Instant", "Destroy target creature.")
    private val jolt = Cards.invent("Lowmarsh Jolt A12", "{R}", "Instant", "Lowmarsh Jolt A12 deals 3 damage to target creature.")
    private val lift = Cards.invent("Lowmarsh Lift A12", "{U}", "Instant", "Target creature gains flying until end of turn.")
    private val muster = Cards.invent("Lowmarsh Muster A12", "{W}", "Instant", "Create two 1/1 white Human creature tokens.")
    private val edict = Cards.invent("Lowmarsh Edict A12", "{B}", "Sorcery", "Each player sacrifices a creature of their choice.")
    private val bloodAltar = Cards.invent("Lowmarsh Blood Altar A12", "{1}", "Enchantment", "Pay 2 life: Draw a card.")
    private val boneAltar = Cards.invent("Lowmarsh Bone Altar A12", "{1}", "Enchantment", "Sacrifice a creature: Draw a card.")
    private val scrapAltar = Cards.invent("Lowmarsh Scrap Altar A12", "{1}", "Enchantment", "Sacrifice an artifact: Draw a card.")
    private val martyr = Cards.invent("Lowmarsh Martyr A12", "{W}", "Creature — Human", "Sacrifice this creature: You gain 2 life.", "1/1")
    private val human = "Human Token"

    private fun Scenario.libraries(cards: Int = 8) = players.forEach { it.library(*Array(cards) { "Island" }) }

    /** Alice's Specter connects with Bob: the trigger, if any, is on the Stack and Alice has priority. */
    private fun Scenario.specterConnects() {
        unblocked(specter)
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 16 }
    }

    // CR 401.4: one of the four goes to the hand, the others under the library in the order chosen
    @Test
    fun theLoneSpecterLooksAtFour() = scenario {
        alice.battlefield(specter)
        alice.library(bear, ogre, rat, golem, "Island")
        specterConnects()
        resolveAll()
        assertEquals(4, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(rat)
        alice.chooses(golem, bear, ogre)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf<String?>(rat)
            alice.library.names shouldBe listOf<String?>("Island", golem, bear, ogre)
        }
    }

    // CR 603.4: another creature of yours as the damage is dealt, and it doesn't trigger
    @Test
    fun theSpecterInCompanyDoesntTrigger() = scenario {
        libraries()
        alice.battlefield(specter, bear)
        bob.battlefield(ogre, tapped = true)
        specterConnects()
        expect { stack.isEmpty() }
    }

    // CR 603.4: and with one that came since, the ability does nothing as it resolves
    @Test
    fun companyBeforeItResolvesStopsTheLook() = scenario {
        libraries()
        alice.battlefield(specter)
        bob.battlefield(ogre, tapped = true)
        alice.hand(muster)
        specterConnects()
        expect { stack.size shouldBe 1 }
        alice.castsWithoutCosts(muster)
        resolveAll()
        assertNull(pending)
        expect { alice.hand.isEmpty() }
    }

    // CR 113.7a, 603.4: the Specter itself isn't needed: destroyed in response, you still control no other creature
    @Test
    fun theLookDoesntNeedTheSpecter() = scenario {
        libraries()
        alice.battlefield(specter)
        alice.hand(doom)
        specterConnects()
        alice.castsWithoutCosts(doom, target = specter)
        resolveAll()
        expect { alice.graveyard has specter }
        assertEquals(4, decision<Decision.ChooseObjects>().options.size)
    }

    // CR 119.3: each player, whoever controls it
    @Test
    fun theFiendsDeathCostsEachPlayer() = scenario(players = 3) {
        bob.battlefield(fiend)
        alice.hand(doom)
        alice.castsWithoutCosts(doom, target = fiend)
        resolveAll()
        expect {
            alice.life shouldBe 17
            bob.life shouldBe 17
            carol.life shouldBe 17
        }
    }

    // CR 704.3, 104.4a: everybody at 3 loses at once, so the game is a draw
    @Test
    fun theFiendsDeathMayEndTheGameInADraw() = scenario(players = 3) {
        players.forEach { it.life = 3 }
        bob.battlefield(fiend)
        alice.hand(doom)
        alice.castsWithoutCosts(doom, target = fiend)
        resolveAll()
        assertEquals<GameResult?>(GameResult.Draw, state.result)
    }

    // CR 613.4c, 105.2c: a colorless creature is nonblack; not the Angel itself, a black one or an opponent's
    @Test
    fun theSeraphOfFestivalLiftsNonblackCreatures() = scenario {
        alice.battlefield(festival, bear, golem, rat)
        bob.battlefield(ogre)
        expect {
            bear.power shouldBe 3
            golem.toughness shouldBe 3
            rat.power shouldBe 1
            festival.power shouldBe 3
            ogre.power shouldBe 3
        }
    }

    // CR 118.3, 601.2h: no player's costs: neither life, nor a creature, an artifact creature or the source itself; an artifact that isn't a creature may be
    @Test
    fun theSeraphOfFestivalBarsLifeAndCreaturesAsCosts() = scenario(players = 3) {
        libraries()
        bob.battlefield(festival)
        alice.battlefield(bloodAltar, boneAltar, scrapAltar, martyr, golem)
        assertEquals(emptyList(), activatable())
        alice.battlefield(trinket)
        assertEquals(listOf<String?>(scrapAltar), activatable())
        alice.activates(scrapAltar, choosing = listOf(trinket))
        resolveAll()
        expect {
            alice.graveyard has trinket
            alice.battlefield has golem
            alice.hand.size shouldBe 1
        }
    }

    // CR 701.21a: an effect's sacrifice isn't a cost
    @Test
    fun creaturesAreStillSacrificedToEffects() = scenario {
        alice.battlefield(festival)
        bob.battlefield(bear)
        alice.hand(edict)
        alice.castsWithoutCosts(edict)
        playOut()
        expect {
            alice.graveyard has festival
            bob.graveyard has bear
        }
    }

    // CR 704.5g: 3 damage is not lethal to the untapped 2/4, and is once it taps to attack
    @Test
    fun theBuildersLitanyEndsAsTheCreatureTaps() = scenario {
        libraries()
        alice.battlefield(litany, bear)
        alice.battlefield(golem, tapped = true)
        bob.battlefield(ogre)
        alice.hand(jolt)
        expect {
            bear.toughness shouldBe 4
            golem.toughness shouldBe 2
            ogre.toughness shouldBe 3
        }
        alice.castsWithoutCosts(jolt, target = bear)
        resolveAll()
        expect { alice.battlefield has bear }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        expect { alice.graveyard has bear }
    }

    // CR 611.3a: whoever has flying now, only yours
    @Test
    fun theUpdraftsLiftWhatGainsFlying() = scenario {
        alice.battlefield(updrafts, bear, overseer)
        bob.battlefield(ogre)
        alice.hand(lift, lift)
        expect {
            bear.power shouldBe 2
            overseer.power shouldBe 5
        }
        alice.castsWithoutCosts(lift, target = bear)
        resolveAll()
        alice.castsWithoutCosts(lift, target = ogre)
        resolveAll()
        expect {
            bear.power shouldBe 3
            bear.toughness shouldBe 3
            ogre.power shouldBe 3
        }
    }

    // CR 510.2, 615.5: the damage of both blockers is prevented, and as many cards are exiled from the top of its controller's library
    @Test
    fun theChirurgeonExilesCardsForCombatDamage() = scenario {
        alice.battlefield(chirurgeon)
        alice.library(rat, rat, rat, rat, rat, "Island")
        bob.battlefield(bear, ogre)
        attacksToBlocks(alice, chirurgeon)
        bob.blocks(bear to chirurgeon, ogre to chirurgeon)
        fightOut()
        expect {
            alice.battlefield has chirurgeon
            alice.exile.size shouldBe 5
            alice.library.names shouldBe listOf<String?>("Island")
        }
    }

    // CR 615.1a: other damage is dealt
    @Test
    fun theChirurgeonDiesToOtherDamage() = scenario {
        libraries()
        alice.battlefield(chirurgeon)
        bob.hand(jolt)
        bob.castsWithoutCosts(jolt, target = chirurgeon)
        resolveAll()
        expect {
            alice.graveyard has chirurgeon
            alice.exile.isEmpty()
        }
    }

    // CR 615.12: damage that can't be prevented is dealt, and the cards are exiled all the same
    @Test
    fun theChirurgeonExilesForDamageItCantPrevent() = scenario {
        libraries()
        alice.battlefield(chirurgeon)
        bob.battlefield(relentless)
        attacksToBlocks(alice, chirurgeon)
        bob.blocks(relentless to chirurgeon)
        fightOut()
        expect {
            alice.graveyard has chirurgeon
            alice.exile.size shouldBe 3
        }
    }

    // CR 603.2c, 603.6a: two at once trigger it twice, each for every creature you control then; an opponent's creature doesn't
    @Test
    fun theCampaignCountsEachCreatureThatEnters() = scenario {
        alice.battlefield(campaign, bear)
        alice.hand(muster)
        bob.battlefield(ogre)
        bob.hand(muster)
        bob.castsWithoutCosts(muster)
        resolveAll()
        expect { bear.counters(p1p1) shouldBe 0 }
        alice.castsWithoutCosts(muster)
        resolveAll()
        val hers = state.objects.values.filter { nameOf(it) == human && view()[it.id]?.controller == alice.id }
        assertEquals(listOf(3, 3), hers.map { view()[it.id]!!.characteristics!!.power })
        expect {
            bear.counters(p1p1) shouldBe 2
            ogre.counters(p1p1) shouldBe 0
        }
    }

    // CR 508.3a, 605.1a: a counter for each attacker, whoever it attacks, and each pays one mana of any color
    @Test
    fun theCacheStoresAttacksAsMana() = scenario(players = 3) {
        libraries()
        alice.battlefield(cache, bear, ogre)
        alice.hand(zombie)
        assertFalse(cache in activatable())
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, ogre, defender = carol.id.value)
        resolveAll()
        expect { cache.counters(charge) shouldBe 2 }
        advanceTo(TurnStep.PostcombatMain)
        alice.activates(cache, color = Color.Black)
        alice.activates(cache, color = Color.Black)
        alice.casts(zombie)
        resolveAll()
        expect {
            alice.battlefield has zombie
            cache.counters(charge) shouldBe 0
        }
    }

    // CR 510.2, 603.10a: it connects as two others kill each other, one of them Bob's: three counters
    @Test
    fun theVampireGrowsForItsDamageAndForEachDeath() = scenario {
        libraries()
        alice.battlefield(vampire, bear)
        bob.battlefield(golem)
        attacksToBlocks(alice, vampire, bear)
        bob.blocks(golem to bear)
        fightOut()
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.graveyard has bear
            bob.graveyard has golem
            vampire.counters(p1p1) shouldBe 3
        }
    }

    // CR 608.2d: another creature of yours, by choice
    @Test
    fun theOverseerTakesAnotherCreature() = scenario {
        libraries()
        alice.battlefield(overseer, bear, rat)
        bob.battlefield(ogre)
        untapsForAlice()
        resolveAll()
        val offered = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet()
        assertEquals(setOf<String?>(bear, rat), offered)
        alice.chooses(rat)
        resolveAll()
        expect {
            alice.graveyard has rat
            alice.battlefield has overseer
        }
    }

    // CR 609.3: alone it sacrifices nothing
    @Test
    fun theOverseerAloneStays() = scenario {
        libraries()
        alice.battlefield(overseer)
        bob.battlefield(ogre)
        untapsForAlice()
        resolveAll()
        assertNull(pending)
        expect {
            alice.battlefield has overseer
            bob.battlefield has ogre
        }
    }

    // CR 608.2c: any creature is tapped, and a Zombie, tapped already or not, is exiled
    @Test
    fun theJusticiarExilesOnlyZombies() = scenario {
        alice.battlefield(justiciar, justiciar)
        bob.battlefield(ogre)
        bob.battlefield(zombie, tapped = true)
        alice.activatesWithoutCosts(justiciar, target = ogre)
        resolveAll()
        expect {
            ogre.tapped shouldBe true
            bob.battlefield has ogre
        }
        alice.activatesWithoutCosts(justiciar, target = zombie)
        resolveAll()
        expect { bob.exile has zombie }
    }

    // CR 603.6a, 602.5: tapped for its ability, each Human that enters under your control untaps it for another
    @Test
    fun theSkipperIsUntappedByYourHumans() = scenario {
        alice.battlefield(skipper, "Island", "Island", "Island", "Island")
        alice.hand(martyr, bear)
        bob.battlefield(ogre)
        bob.hand(muster)
        alice.activates(skipper, target = ogre)
        resolveAll()
        assertIs<Decision.May>(pending)
        playOut(options = listOf("tap"))
        expect {
            ogre.tapped shouldBe true
            skipper.tapped shouldBe true
        }
        // neither Bob's Humans nor Alice's Bear
        bob.castsWithoutCosts(muster)
        resolveAll()
        alice.castsWithoutCosts(bear)
        resolveAll()
        expect { skipper.tapped shouldBe true }
        alice.castsWithoutCosts(martyr)
        resolveAll()
        expect { skipper.tapped shouldBe false }
        alice.activates(skipper, target = ogre)
        resolveAll()
        playOut(options = listOf("untap"))
        expect {
            ogre.tapped shouldBe false
            skipper.tapped shouldBe true
        }
    }

    // CR 608.2d: it may do neither
    @Test
    fun theSkipperMayLeaveThePermanentAsItIs() = scenario {
        alice.battlefield(skipper, "Island", "Island")
        bob.battlefield("Forest")
        alice.activates(skipper, target = "Forest")
        resolveAll()
        answer(Answer.YesNo(false))
        resolveAll()
        assertNull(pending)
        expect { "Forest".tapped shouldBe false }
    }

    // CR 608.2h: the greatest power among your creatures only, and the player who loses the life is the target
    @Test
    fun theReapingTakesTheGreatestPower() = scenario(players = 3) {
        alice.battlefield(bear, ogre)
        bob.battlefield(overseer)
        alice.hand(reaping)
        alice.castsWithoutCosts(reaping, target = "carol")
        resolveAll()
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 20
            carol.life shouldBe 17
        }
    }

    // CR 608.2h, 107.3i, 704.3: X is found once: with a creature as strong as her life total, Alice loses 12 and gains 12 (read again for the gain, X would be
    // 0 and she would lose the game)
    @Test
    fun theReapingsXIsFoundOnce() = scenario(players = 3) {
        alice.life = 12
        alice.battlefield(colossus)
        alice.hand(reaping, reaping)
        alice.castsWithoutCosts(reaping, target = "alice")
        resolveAll()
        expect { alice.life shouldBe 12 }
        assertFalse(state.player(alice.id).lost)
        alice.castsWithoutCosts(reaping, target = "bob")
        resolveAll()
        expect {
            alice.life shouldBe 24
            bob.life shouldBe 8
            colossus.power shouldBe 24
        }
        assertTrue(carol.life == 20)
    }
}
