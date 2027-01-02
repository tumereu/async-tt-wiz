package arcanum.engine.sets.avr

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.sets.ths.fightOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Avacyn Restored chunk 11 in play: the invented names carry the oracle text of Gallows at Willow Hill, Polluted Dead, Rain of Thorns, Dangerous Wager,
 * Mental Agony, Scroll of Griselbrand, Triumph of Cruelty, Ulvenwald Tracker, Avacyn, Angel of Hope, Goldnight Redeemer and Midnight Duelist.
 */
class AvrChunk11DestroyDiscardFightAndKeywordsScenariosTest {
    private val gibbet = Cards.invent("Gibbet at Alder Hill", "{3}", "Artifact",
        "{3}, {T}, Tap three untapped Humans you control: Destroy target creature. Its controller creates a 1/1 white Spirit creature token with flying.")
    private val corpse = Cards.invent("Blighted Corpse", "{4}{B}", "Creature — Zombie", "When this creature dies, destroy target land.", "3/3")
    private val briars = Cards.invent("Storm of Briars", "{4}{G}{G}", "Sorcery",
        "Choose one or more —\n• Destroy target artifact.\n• Destroy target enchantment.\n• Destroy target land.")
    private val bet = Cards.invent("Perilous Bet", "{1}{R}", "Instant", "Discard your hand, then draw two cards.")
    private val anguish = Cards.invent("Anguish of Mind", "{3}{B}", "Sorcery", "Target player discards two cards and loses 2 life.")
    private val scroll = Cards.invent("Scroll of Ormazul", "{1}", "Artifact",
        "{1}, Sacrifice this artifact: Target opponent discards a card. If you control a Demon, that player loses 3 life.")
    private val malice = Cards.invent("Reign of Malice", "{2}{B}", "Enchantment",
        "At the beginning of your upkeep, target opponent discards a card if you control the creature with the greatest power or tied for the greatest power.")
    private val tracker = Cards.invent("Alderwood Tracker", "{G}", "Creature — Human Shaman", "{1}{G}, {T}: Target creature you control fights another target creature.", "1/1")
    private val serevane = Cards.invent("Serevane, Angel of Faith", "{5}{W}{W}{W}", "Legendary Creature — Angel",
        "Flying, vigilance, indestructible\nOther permanents you control have indestructible.", "8/8")
    private val redeemer = Cards.invent("Dawnhost Redeemer", "{4}{W}{W}", "Creature — Angel",
        "Flying\nWhen this creature enters, you gain 2 life for each other creature you control.", "4/4")
    private val duelist = Cards.invent("Duskhour Duelist", "{W}", "Creature — Human Soldier", "Protection from Vampires", "1/2")

    private val fell = Cards.invent("Avr11 Fell", "{0}", "Instant", "Destroy target creature.")
    private val banish = Cards.invent("Avr11 Banish", "{0}", "Instant", "Exile target creature.")
    private val jolt = Cards.invent("Avr11 Jolt", "{0}", "Instant", "Avr11 Jolt deals 3 damage to any target.")
    private val wilt = Cards.invent("Avr11 Wilt", "{0}", "Instant", "Target creature gets -2/-2 until end of turn.")
    private val ruin = Cards.invent("Avr11 Ruin", "{0}", "Sorcery", "Destroy all creatures.")
    private val quake = Cards.invent("Avr11 Quake", "{0}", "Sorcery", "Destroy all lands.")
    private val villager = Cards.invent("Avr11 Villager", "{0}", "Creature — Human", "", "1/1")
    private val statue = Cards.invent("Avr11 Statue", "{0}", "Creature — Golem", "Indestructible", "2/2")
    private val fiend = Cards.invent("Avr11 Fiend", "{0}", "Creature — Demon", "", "2/2")
    private val trinket = Cards.invent("Avr11 Trinket", "{0}", "Artifact", "Sacrifice this artifact: You gain 1 life.")
    private val reliquary = Cards.invent("Avr11 Reliquary", "{0}", "Enchantment Artifact", "")
    private val bloodling = Cards.invent("Avr11 Bloodling", "{0}", "Creature — Vampire", "{0}: This creature deals 1 damage to target creature.", "2/2")
    private val feast = Cards.invent("Avr11 Feast", "{0}", "Kindred Sorcery — Vampire", "Avr11 Feast deals 2 damage to each creature.")

    private fun Scenario.damageOn(name: String): Int = state.objOrThrow(card(name)).damage
    private fun ScenarioPlayer.lands(name: String, count: Int) = battlefield(*Array(count) { name })

    // ---- Gibbet at Alder Hill

    // CR 602.5a: Humans that came this turn may be tapped (theirs is no {T} cost); the third player's creature is destroyed and that player gets the Spirit
    @Test
    fun theGibbetsSpiritGoesToTheCreaturesController() = scenario(players = 3) {
        alice.lands("Plains", 3)
        alice.battlefield(gibbet)
        alice.battlefield(villager, villager, villager, sick = true)
        carol.battlefield(Plain.ogre)
        alice.activates(gibbet, target = Plain.ogre)
        resolveAll()
        expect {
            carol.graveyard has Plain.ogre
            "Spirit Token".controller shouldBe carol.id
            "Spirit Token" hasKeyword Keyword.Flying.kind
            (0..2).forEach { card(villager, it).tapped shouldBe true }
            gibbet.tapped shouldBe true
        }
    }

    // CR 702.12b, 608.2c: a creature that isn't destroyed still gives its controller a Spirit; 608.2b: one that is gone doesn't
    @Test
    fun theSpiritDoesntDependOnTheDestruction() {
        scenario {
            alice.lands("Plains", 3)
            alice.battlefield(gibbet, villager, villager, villager)
            bob.battlefield(statue)
            alice.activates(gibbet, target = statue)
            resolveAll()
            expect {
                bob.battlefield has statue
                "Spirit Token".controller shouldBe bob.id
            }
        }
        scenario {
            alice.lands("Plains", 3)
            alice.battlefield(gibbet, villager, villager, villager)
            bob.battlefield(Plain.ogre)
            bob.hand(banish)
            alice.activates(gibbet, target = Plain.ogre)
            alice.passes()
            bob.casts(banish, target = Plain.ogre)
            resolveAll()
            expect { bob.battlefield lacks "Spirit Token" }
        }
    }

    // CR 118.3: two untapped Humans and a tapped one don't pay for it, nor does another creature
    @Test
    fun theGibbetNeedsThreeUntappedHumans() = scenario {
        alice.lands("Plains", 3)
        alice.battlefield(gibbet, villager, villager, Plain.bear)
        alice.battlefield(villager, tapped = true)
        bob.battlefield(Plain.ogre)
        assertFailsWith<IllegalArgumentException> { alice.activates(gibbet, target = Plain.ogre) }
    }

    // ---- Blighted Corpse

    // CR 603.3d: the trigger isn't optional: with no other land its controller's own is destroyed
    @Test
    fun theCorpseTakesItsControllersLandWhenItIsTheOnlyOne() = scenario {
        alice.battlefield(corpse, "Swamp")
        bob.hand(fell)
        turn(number = 2, active = bob)
        bob.casts(fell, target = corpse)
        resolveAll()
        assertNull(pending)
        expect { alice.graveyard has "Swamp" }
    }

    // ---- Storm of Briars

    // CR 700.2, 608.2b: all three modes, the artifact sacrificed in response: the other two targets are destroyed
    @Test
    fun theStormDestroysWhatIsLeftOfItsTargets() = scenario {
        alice.lands("Forest", 6)
        alice.hand(briars)
        bob.battlefield(trinket, Plain.charm, "Plains")
        alice.casts(briars, modes = listOf(0, 1, 2), targets = listOf(trinket, Plain.charm, "Plains"))
        alice.passes()
        bob.activates(trinket)
        resolveAll()
        expect {
            bob.life shouldBe 21
            bob.graveyard has trinket
            bob.graveyard has Plain.charm
            bob.graveyard has "Plains"
            alice.graveyard has briars
        }
    }

    // CR 115.3, 700.2c: each mode has its own target: one permanent of both types may be the target of two modes
    @Test
    fun oneArtifactEnchantmentForTwoModes() = scenario {
        alice.lands("Forest", 6)
        alice.hand(briars)
        bob.battlefield(reliquary, Plain.charm)
        alice.casts(briars, modes = listOf(0, 1), targets = listOf(reliquary, reliquary))
        resolveAll()
        expect {
            bob.graveyard has reliquary
            bob.battlefield has Plain.charm
            alice.graveyard has briars
        }
    }

    // ---- Perilous Bet

    // CR 701.9a: the whole hand without a choice, and two new cards
    @Test
    fun theWholeHandGoes() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(bet, Plain.bear, Plain.ogre, Plain.elf)
        alice.library("Island", "Swamp", "Forest")
        alice.casts(bet)
        resolveAll()
        assertNull(pending)
        expect {
            alice.hand.size shouldBe 2
            alice.hand has "Island"
            alice.hand has "Swamp"
            alice.graveyard.size shouldBe 4
        }
    }

    // CR 609.3: with no card left to discard, the two cards are still drawn
    @Test
    fun anEmptyHandStillDrawsTwo() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(bet)
        alice.library("Island", "Swamp", "Forest")
        alice.casts(bet)
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            alice.graveyard.size shouldBe 1
        }
    }

    // ---- Anguish of Mind

    // CR 701.9b: the target player chooses the two; 609.3: with one card that one, and the life is lost all the same
    @Test
    fun thePlayerInAnguishChoosesTheCards() {
        scenario(players = 3) {
            alice.lands("Swamp", 4)
            alice.hand(anguish)
            carol.hand(Plain.bear, Plain.ogre, Plain.elf)
            alice.casts(anguish, target = "carol")
            resolveAll()
            assertEquals(carol.id, pending!!.player)
            carol.chooses(Plain.bear, Plain.elf)
            resolveAll()
            expect {
                carol.hand has Plain.ogre
                carol.hand.size shouldBe 1
                carol.life shouldBe 18
                bob.life shouldBe 20
            }
        }
        scenario {
            alice.lands("Swamp", 4)
            alice.hand(anguish)
            bob.hand(Plain.bear)
            alice.casts(anguish, target = "bob")
            resolveAll()
            expect {
                bob.graveyard has Plain.bear
                bob.life shouldBe 18
            }
        }
    }

    // ---- Scroll of Ormazul

    // CR 608.2c: the Demon is looked for as the ability resolves: yours only, and not one that died in response
    @Test
    fun theScrollsSecondSentenceNeedsADemon() {
        scenario(players = 3) {
            alice.battlefield("Swamp", scroll, fiend)
            bob.hand(Plain.bear)
            carol.hand(Plain.bear)
            alice.activates(scroll, target = "carol")
            resolveAll()
            expect {
                alice.graveyard has scroll
                carol.hand.isEmpty()
                carol.life shouldBe 17
                bob.hand.size shouldBe 1
                bob.life shouldBe 20
            }
        }
        scenario(players = 3) {
            alice.battlefield("Swamp", scroll, fiend)
            bob.battlefield(fiend)
            carol.hand(Plain.bear, fell)
            val alices = card(fiend, owner = alice)
            alice.activates(scroll, target = "carol")
            alice.passes()
            bob.passes()
            carol.casts(fell)
            answer(Answer.Targets(listOf(TargetRef.Object(alices))))
            resolveAll()
            expect {
                alice.graveyard has fiend
                bob.battlefield has fiend
                carol.hand.isEmpty()
                carol.life shouldBe 20
            }
        }
    }

    // ---- Reign of Malice

    private fun Scenario.aliceUpkeepBegins() {
        bob.hand(Plain.elf)
        carol.hand(Plain.elf)
        turn(number = 3, active = carol, step = TurnStep.End)
        advanceTo(TurnStep.Upkeep, turn = 4)
        targets("bob")
    }

    // CR 603.4: no intervening "if": the trigger has its target in any case, and a creature of any player is measured as it resolves; a tie is enough
    @Test
    fun theReignMeasuresEveryCreatureAsItResolves() {
        scenario(players = 3) {
            alice.battlefield(malice, Plain.ogre, Plain.elf)
            bob.battlefield(Plain.bear)
            carol.battlefield(Plain.golem)
            aliceUpkeepBegins()
            resolveAll()
            expect {
                bob.hand.isEmpty()
                carol.hand.size shouldBe 1
            }
        }
        scenario(players = 3) {
            alice.battlefield(malice, Plain.ogre)
            carol.battlefield(Plain.giant)
            aliceUpkeepBegins()
            resolveAll()
            expect { bob.hand has Plain.elf }
        }
        // the third player's Giant dies in response
        scenario(players = 3) {
            alice.battlefield(malice, Plain.ogre)
            alice.hand(fell)
            carol.battlefield(Plain.giant)
            aliceUpkeepBegins()
            alice.casts(fell, target = Plain.giant)
            resolveAll()
            expect { bob.hand.isEmpty() }
        }
        // without a creature on the battlefield nobody controls the one with the greatest power
        scenario(players = 3) {
            alice.battlefield(malice)
            aliceUpkeepBegins()
            resolveAll()
            expect { bob.hand has Plain.elf }
        }
    }

    // ---- Alderwood Tracker

    // CR 701.14a: the tapped Tracker may fight itself; 701.14b: with one target gone the other isn't dealt damage and deals none
    @Test
    fun theTrackerPicksTheFight() {
        scenario {
            alice.battlefield("Forest", "Forest", tracker)
            bob.battlefield(Plain.elf)
            alice.activates(tracker, targets = listOf(tracker, Plain.elf))
            resolveAll()
            expect {
                alice.graveyard has tracker
                bob.graveyard has Plain.elf
            }
        }
        scenario {
            alice.battlefield("Forest", "Forest", tracker, Plain.giant)
            bob.battlefield(Plain.ogre, Plain.bear)
            bob.hand(banish)
            alice.activates(tracker, targets = listOf(Plain.giant, Plain.ogre))
            alice.passes()
            bob.casts(banish, target = Plain.ogre)
            resolveAll()
            assertEquals(0, damageOn(Plain.giant))
            expect { tracker.tapped shouldBe true }
        }
    }

    // ---- Serevane, Angel of Faith

    // CR 702.12b, 611.3a: your other permanents, lands too, and the Angel by her own ability; another player's are destroyed
    @Test
    fun nothingOfYoursIsDestroyed() = scenario {
        alice.battlefield(serevane, Plain.bear, "Plains")
        alice.hand(ruin, quake)
        bob.battlefield(Plain.ogre, "Forest")
        alice.casts(ruin)
        resolveAll()
        alice.casts(quake)
        resolveAll()
        expect {
            alice.battlefield has serevane
            alice.battlefield has Plain.bear
            alice.battlefield has "Plains"
            bob.graveyard has Plain.ogre
            bob.graveyard has "Forest"
        }
    }

    // CR 704.5g: the lethal damage stays marked and destroys the creature as soon as the Angel has left; 704.5f: toughness 0 is no destruction
    @Test
    fun theDamageCountsOnceTheAngelHasLeft() = scenario {
        alice.battlefield(serevane, Plain.bear, fiend)
        alice.hand(jolt, banish, wilt)
        alice.casts(jolt, target = Plain.bear)
        resolveAll()
        assertEquals(3, damageOn(Plain.bear))
        alice.casts(wilt, target = fiend)
        resolveAll()
        expect {
            alice.battlefield has Plain.bear
            alice.graveyard has fiend
        }
        alice.casts(banish, target = serevane)
        resolveAll()
        expect { alice.graveyard has Plain.bear }
    }

    // CR 704.5j: the legend rule puts one of two into the graveyard, which is no destruction
    @Test
    fun theLegendRuleIsNoDestruction() = scenario {
        alice.battlefield(serevane)
        alice.hand(serevane)
        alice.castsWithoutCosts(serevane)
        resolveAll()
        answer(Answer.Keep(decision<Decision.LegendRule>().among.first()))
        expect {
            alice.battlefield.size shouldBe 1
            alice.graveyard has serevane
        }
    }

    // ---- Dawnhost Redeemer

    // CR 608.2h: counted as the ability resolves, without a creature that died in response, the opponents' and the Redeemer itself, there or gone
    @Test
    fun theRedeemerCountsTheOthersAsItResolves() {
        listOf(Plain.elf to 22, redeemer to 24).forEach { (dies, life) ->
            scenario {
                alice.battlefield(Plain.bear, Plain.elf)
                alice.hand(redeemer, fell)
                bob.battlefield(Plain.ogre)
                alice.castsWithoutCosts(redeemer)
                allPass()
                assertEquals(1, state.stack.size)
                alice.casts(fell, target = dies)
                resolveAll()
                expect { alice.life shouldBe life }
            }
        }
    }

    // ---- Duskhour Duelist

    // CR 702.16b, 702.16e, 702.16f: no Vampire blocks it, damages it or targets it
    @Test
    fun theDuelistAgainstAVampire() = scenario {
        alice.battlefield(duelist, Plain.bear)
        bob.battlefield(bloodling)
        alice.passes()
        bob.activates(bloodling)
        val options = decision<Decision.Targets>().options
        assertTrue(TargetRef.Object(card(duelist)) !in options && TargetRef.Object(card(Plain.bear)) in options, "$options")
        answer(Answer.Targets(listOf(TargetRef.Object(card(Plain.bear)))))
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(duelist)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(bloodling to duelist) }
    }

    @Test
    fun theDuelistBlocksAVampireUnharmed() = scenario {
        alice.battlefield(duelist)
        bob.battlefield(bloodling)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(bloodling)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(duelist to bloodling)
        fightOut()
        assertEquals(0, damageOn(duelist))
        assertEquals(1, damageOn(bloodling))
    }

    // CR 702.16a: a source off the battlefield with the subtype counts too: a kindred Vampire spell's damage is prevented
    @Test
    fun aKindredVampireSpellDoesntHurtIt() = scenario {
        alice.battlefield(duelist, Plain.bear)
        bob.hand(feast)
        turn(number = 2, active = bob)
        bob.casts(feast)
        resolveAll()
        assertEquals(0, damageOn(duelist))
        expect { alice.graveyard has Plain.bear }
    }
}
