package arcanum.engine.sets.ths

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.sets.ths.ThsPlain.votary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Chunk 6a of THS: a fight with a delayed trigger, a forced attack, a spell its own controller copies, cards that come back at the next upkeep. */
class ThsChunk06aFightAndReturnScenariosTest {
    private val feed = Cards.invent("Feed the Hour", "{2}{G}", "Sorcery",
        "Choose target creature an opponent controls. When that creature dies this turn, you gain 3 life. Target creature you control fights that creature. (Each deals damage equal to its power to the other.)")
    private val lesson = Cards.invent("Meadow Lesson", "{G}", "Instant",
        "Until end of turn, up to two target creatures you control each gain \"Whenever this creature deals combat damage to a player, draw a card.\"")
    private val siren = Cards.invent("Shoalwreck Siren", "{U}{B}", "Creature — Siren", """
        Flying
        {1}{U}: Target creature an opponent controls attacks this turn if able.
        {1}{B}, {T}: Attacking creatures get -1/-1 until end of turn.
    """.trimIndent(), "1/2")
    private val bow = Cards.invent("Bow of the Reedwife", "{1}{G}{G}", "Legendary Enchantment Artifact", """
        Attacking creatures you control have deathtouch.
        {1}{G}, {T}: Choose one —
        • Put a +1/+1 counter on target creature.
        • Bow of the Reedwife deals 2 damage to target creature with flying.
        • You gain 3 life.
        • Put up to four target cards from your graveyard on the bottom of your library in any order.
    """.trimIndent())
    private val bargain = Cards.invent("Bargain with the Ferryman", "{4}{B}", "Instant", """
        As an additional cost to cast this spell, sacrifice a creature.
        Choose target creature card in your graveyard. Return that card and the sacrificed card to the battlefield under your control at the beginning of your next upkeep. Exile Bargain with the Ferryman.
    """.trimIndent())
    private val charlatan = Cards.invent("Agora Charlatan", "{2}{U}", "Creature — Human Wizard",
        "{2}{U}, {T}: The controller of target instant or sorcery spell copies it. That player may choose new targets for the copy.", "2/3")
    private val satyr = Cards.invent("Emberwine Satyr", "{R}", "Creature — Satyr Shaman", """
        Whenever this creature is dealt damage, it deals that much damage to you.
        {1}{R}: This creature gets +1/+0 until end of turn and deals 1 damage to you.
    """.trimIndent(), "2/1")

    private val harpy = Cards.invent("Skycleft Harpy", "{2}{B}", "Creature — Harpy", "Flying", "2/2")
    private val claim = Cards.invent("Wrongful Claim", "{3}{U}{U}", "Sorcery", "Gain control of target creature.")
    private val cinder = Cards.invent("Oreskos Cinder", "{R}", "Instant", "Oreskos Cinder deals 2 damage to any target.")
    private val sweeping = Cards.invent("Barrow Sweeping", "{B}", "Instant", "Exile target card from a graveyard.")
    private val refusal = Cards.invent("Refusal at Meletis", "{U}", "Instant", "Counter target spell.")
    private val muster = Cards.invent("Muster at Akros", "{W}", "Instant", "Create a 1/1 white Soldier creature token.")
    private val chorister = Cards.invent("Chorus Votary", "{W}", "Creature — Human Cleric",
        "Whenever you cast an instant or sorcery spell, you gain 1 life.", "1/1")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(12) { "Forest" }) }
    private fun Scenario.damageOn(name: String): Int? = view()[card(name)]?.obj?.damage
    private fun swamps(count: Int) = Array(count) { "Swamp" }

    // ---- Feed the Hour

    // CR 603.7a, 603.10a, 701.14a: the trigger is there before the fight kills the creature; it pays once
    @Test
    fun feedPaysWhenTheFightKills() = scenario {
        alice.battlefield(ogre)
        alice.hand(feed)
        bob.battlefield(calf)
        alice.castsWithoutCosts(feed, targets = listOf(calf, ogre))
        playOut()
        expect {
            bob.graveyard has calf
            alice.life shouldBe 23
        }
        assertEquals(2, damageOn(ogre))
    }

    // CR 603.7b, 701.14c: it survives the fight; its death later that turn pays, on a later turn no more
    @Test
    fun feedPaysForADeathLaterThatTurnOnly() {
        for (sameTurn in listOf(true, false)) scenario {
            libraries()
            alice.battlefield(ogre)
            alice.hand(feed, unmaking)
            bob.battlefield(behemoth)
            alice.castsWithoutCosts(feed, targets = listOf(behemoth, ogre))
            playOut()
            expect {
                alice.graveyard has ogre
                behemoth.zone shouldBe Zone.Battlefield
                alice.life shouldBe 20
            }
            if (!sameTurn) advanceTo(TurnStep.PrecombatMain, turn = 2)
            alice.castsWithoutCosts(unmaking, target = behemoth)
            playOut()
            expect {
                bob.graveyard has behemoth
                alice.life shouldBe if (sameTurn) 23 else 20
            }
        }
    }

    // CR 701.14b, 608.2b: your creature is gone, so no fight; the other target is legal, and its death this turn still pays
    @Test
    fun feedWithoutYourFighter() = scenario {
        alice.battlefield(ogre)
        alice.hand(feed, unmaking)
        bob.battlefield(calf)
        bob.hand(unmaking)
        alice.castsWithoutCosts(feed, targets = listOf(calf, ogre))
        bob.castsWithoutCosts(unmaking, target = ogre)
        playOut()
        expect {
            alice.graveyard has ogre
            calf.zone shouldBe Zone.Battlefield
            alice.life shouldBe 20
        }
        assertEquals(0, damageOn(calf))
        alice.castsWithoutCosts(unmaking, target = calf)
        playOut()
        expect { alice.life shouldBe 23 }
    }

    // CR 608.2b, 701.14b: no opponent controls it any more, an illegal target: no fight and no trigger about it
    @Test
    fun feedOnACreatureNoOpponentControls() = scenario {
        alice.battlefield(ogre)
        alice.hand(feed, claim, unmaking)
        bob.battlefield(calf)
        alice.castsWithoutCosts(feed, targets = listOf(calf, ogre))
        alice.castsWithoutCosts(claim, target = calf)
        playOut()
        assertEquals(0, damageOn(calf))
        assertEquals(0, damageOn(ogre))
        alice.castsWithoutCosts(unmaking, target = calf)
        playOut()
        expect {
            bob.graveyard has calf
            alice.life shouldBe 20
        }
    }

    // ---- Meadow Lesson

    // CR 603.2, 510.2: each of the two has a trigger of its own; the third attacker has none
    @Test
    fun lessonDrawsForEachOfTheTwo() = scenario {
        libraries()
        alice.battlefield(calf, ogre, behemoth)
        alice.hand(lesson)
        alice.castsWithoutCosts(lesson, targets = listOf(calf, ogre))
        playOut()
        hits(calf, ogre, behemoth)
        expect {
            bob.life shouldBe 9
            alice.hand.size shouldBe 2
        }
    }

    // CR 608.2b, 514.2: one target gone, the other still gains it, until end of turn
    @Test
    fun lessonForTheOneThatIsLeft() = scenario {
        libraries()
        alice.battlefield(calf, ogre)
        alice.hand(lesson)
        bob.hand(unmaking)
        alice.castsWithoutCosts(lesson, targets = listOf(calf, ogre))
        bob.castsWithoutCosts(unmaking, target = calf)
        playOut()
        hits(ogre)
        expect { alice.hand.size shouldBe 1 }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { alice.hand.size shouldBe 2 }
        hits(ogre)
        expect {
            bob.life shouldBe 12
            alice.hand.size shouldBe 2
        }
    }

    // CR 601.2c, 115.6: "up to two" allows none
    @Test
    fun lessonWithoutTargets() = scenario {
        alice.battlefield("Forest", calf)
        alice.hand(lesson)
        alice.casts(lesson)
        val asked = decision<Decision.Targets>()
        assertEquals(0 to 2, asked.min to asked.max)
        answer(Answer.Targets(emptyList()))
        playOut()
        expect { alice.graveyard has lesson }
    }

    // ---- Shoalwreck Siren

    // CR 508.1d: it must attack, whichever opponent; CR 514.2: that turn only
    @Test
    fun sirenCallsAnAttacker() = scenario(players = 3) {
        libraries()
        alice.battlefield(siren)
        bob.battlefield(ogre)
        advanceTo(TurnStep.Upkeep, turn = 2)
        alice.activatesWithoutCosts(siren, ability = 0, target = ogre)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { perform(Input.DeclareAttackers(bob.id, emptyList())) }
        bob.attacks(ogre, defender = "carol")
        advanceTo(TurnStep.DeclareAttackers, turn = 5)
        perform(Input.DeclareAttackers(bob.id, emptyList()))
        expect {
            carol.life shouldBe 16
            ogre.tapped shouldBe false
        }
    }

    // CR 508.1a, 302.6: a tapped creature or one that came this turn isn't able to
    @Test
    fun sirenCallsOneThatCant() {
        for (tapped in listOf(true, false)) scenario {
            libraries()
            alice.battlefield(siren)
            turn(number = 2, active = bob, step = TurnStep.PrecombatMain)
            bob.battlefield(ogre, tapped = tapped, sick = !tapped)
            alice.activatesWithoutCosts(siren, ability = 0, target = ogre)
            playOut()
            advanceTo(TurnStep.PostcombatMain)
            expect { alice.life shouldBe 20 }
        }
    }

    // CR 611.2c: the creatures attacking as it resolves, whoever controls them
    @Test
    fun sirenWithersTheAttackers() = scenario {
        libraries()
        alice.battlefield(siren)
        bob.battlefield(calf, votary, ogre)
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(calf, votary)
        alice.activatesWithoutCosts(siren, ability = 1)
        playOut()
        expect {
            bob.graveyard has votary
            calf.power shouldBe 1
            calf.toughness shouldBe 1
            ogre.power shouldBe 4
            siren.toughness shouldBe 2
        }
    }

    // ---- Bow of the Reedwife

    // CR 401.4: their owner puts them there in the order they like; CR 601.2c: three of the "up to four"
    @Test
    fun bowPutsThreeCardsOnTheBottomInTheChosenOrder() = scenario {
        alice.battlefield(bow, "Forest", "Forest")
        alice.graveyard(calf, ogre, behemoth)
        alice.library("Island")
        bob.graveyard(harpy)
        alice.activates(bow, modes = listOf(3), targets = listOf(calf, ogre, behemoth))
        allPass()
        assertEquals(3, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(behemoth, calf, ogre)
        expect {
            alice.library.names shouldBe listOf("Island", behemoth, calf, ogre)
            alice.graveyard.isEmpty()
            bob.graveyard has harpy
        }
    }

    // CR 608.2b: the target that is still there moves
    @Test
    fun bowMovesTheCardThatIsLeft() = scenario {
        alice.battlefield(bow, "Forest", "Forest")
        alice.graveyard(calf, ogre)
        alice.library("Island")
        bob.hand(sweeping)
        alice.activates(bow, modes = listOf(3), targets = listOf(calf, ogre))
        bob.castsWithoutCosts(sweeping, target = calf)
        playOut()
        expect {
            alice.exile has calf
            alice.library.names shouldBe listOf("Island", ogre)
        }
    }

    // CR 700.2a: a mode without a legal target can't be chosen; no target is needed for "up to four"
    @Test
    fun bowsModesNeedTheirTargets() {
        for (flyer in listOf(false, true)) scenario {
            alice.battlefield(bow, "Forest", "Forest", calf)
            if (flyer) bob.battlefield(harpy)
            alice.activates(bow)
            assertEquals(listOf(true, flyer, true, true), decision<Decision.Modes>().options.map { it.available })
            answer(Answer.Modes(listOf(if (flyer) 1 else 0)))
            playOut(if (flyer) harpy else calf)
            expect {
                if (flyer) bob.graveyard has harpy
                else calf.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            }
        }
    }

    // CR 611.3a, 702.2b: only while it attacks, and only your creatures
    @Test
    fun bowsAttackersKillWhatBlocksThem() = scenario {
        libraries()
        alice.battlefield(bow, calf, votary)
        bob.battlefield(behemoth, ogre)
        expect { calf lacksKeyword Keyword.Deathtouch.kind }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf)
        expect {
            calf hasKeyword Keyword.Deathtouch.kind
            votary lacksKeyword Keyword.Deathtouch.kind
        }
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(behemoth to calf)
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        expect { bob.graveyard has behemoth }
        bob.attacks(ogre)
        expect { ogre lacksKeyword Keyword.Deathtouch.kind }
    }

    // ---- Bargain with the Ferryman

    private fun Scenario.bargains(target: String, sacrificed: String) {
        alice.casts(bargain, target = target, choosing = listOf(sacrificed))
        assertNull(pending)
    }

    // CR 603.7b, 503.1a, 400.7j: not in the other player's upkeep; in yours both come back at once
    @Test
    fun bargainReturnsBothAtYourNextUpkeep() = scenario {
        libraries()
        alice.battlefield(calf, *swamps(5))
        alice.hand(bargain)
        alice.graveyard(ogre)
        bargains(ogre, sacrificed = calf)
        expect { alice.graveyard has calf }
        playOut()
        expect {
            alice.exile has bargain
            alice.graveyard has calf
            alice.graveyard has ogre
        }
        advanceTo(TurnStep.Draw, turn = 2)
        expect { alice.graveyard has calf }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { stack.size shouldBe 1 }
        playOut()
        expect {
            alice.battlefield has calf
            alice.battlefield has ogre
        }
    }

    // CR 603.7a, 503.1a: made during your upkeep, it waits for the next one
    @Test
    fun bargainInYourUpkeepWaitsATurn() = scenario {
        libraries()
        alice.battlefield(calf, *swamps(5))
        alice.hand(bargain)
        alice.graveyard(ogre)
        turn(number = 3, step = TurnStep.Upkeep)
        bargains(ogre, sacrificed = calf)
        playOut()
        advanceTo(TurnStep.PrecombatMain)
        expect { alice.graveyard has ogre }
        advanceTo(TurnStep.Upkeep, turn = 5)
        playOut()
        expect {
            alice.battlefield has calf
            alice.battlefield has ogre
        }
    }

    // CR 603.7c: a card that has left the graveyard since stays where it is, either one
    @Test
    fun bargainReturnsTheCardThatIsLeft() {
        for ((gone, left) in listOf(calf to ogre, ogre to calf)) scenario {
            libraries()
            alice.battlefield(calf, *swamps(5))
            alice.hand(bargain)
            alice.graveyard(ogre)
            bob.hand(sweeping)
            bargains(ogre, sacrificed = calf)
            playOut()
            bob.castsWithoutCosts(sweeping, target = gone)
            playOut()
            advanceTo(TurnStep.Upkeep, turn = 3)
            playOut()
            expect {
                alice.battlefield has left
                alice.exile has gone
            }
        }
    }

    // CR 608.2b: without its target it doesn't resolve: not exiled, and the sacrificed creature stays dead
    @Test
    fun bargainWithoutItsTargetDoesNothing() = scenario {
        libraries()
        alice.battlefield(calf, *swamps(5))
        alice.hand(bargain)
        alice.graveyard(ogre)
        bob.hand(sweeping)
        bargains(ogre, sacrificed = calf)
        bob.castsWithoutCosts(sweeping, target = ogre)
        playOut()
        expect { alice.graveyard has bargain }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect { alice.graveyard has calf }
    }

    // CR 111.7: a token sacrificed is no card and doesn't come back
    @Test
    fun bargainForAToken() = scenario {
        libraries()
        alice.battlefield(*swamps(5))
        alice.hand(bargain, muster)
        alice.graveyard(ogre)
        alice.castsWithoutCosts(muster)
        playOut()
        bargains(ogre, sacrificed = "Soldier Token")
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect { alice.battlefield has ogre }
        assertTrue(tokens("Soldier Token").none { state.obj(it)?.zone == Zone.Battlefield })
    }

    // CR 400.3, 110.2a: another player's creature goes to their graveyard and comes back under your control
    @Test
    fun bargainForABorrowedCreature() = scenario {
        libraries()
        alice.battlefield(*swamps(5))
        alice.hand(bargain, claim)
        alice.graveyard(ogre)
        bob.battlefield(calf)
        alice.castsWithoutCosts(claim, target = calf)
        playOut()
        bargains(ogre, sacrificed = calf)
        expect { bob.graveyard has calf }
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect {
            alice.battlefield has calf
            alice.battlefield has ogre
        }
    }

    // CR 707.10, 707.10c: the copy has its own target and the sacrifice made for the original
    @Test
    fun aCopiedBargainReturnsAThirdCard() = scenario {
        libraries()
        alice.battlefield(calf, charlatan, *swamps(5))
        alice.hand(bargain)
        alice.graveyard(ogre, behemoth)
        bargains(ogre, sacrificed = calf)
        alice.activatesWithoutCosts(charlatan, target = bargain)
        resolve()
        assertEquals(alice.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        answer(Answer.Targets(listOf(target(behemoth))))
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut()
        expect {
            alice.battlefield has calf
            alice.battlefield has ogre
            alice.battlefield has behemoth
            alice.exile has bargain
        }
    }

    // ---- Agora Charlatan

    private fun Scenario.copiesCinder(caster: ScenarioPlayer, at: String) {
        caster.castsWithoutCosts(cinder, target = at)
        alice.activatesWithoutCosts(charlatan, target = cinder)
        resolve()
    }

    // CR 707.10, 707.10c: the spell's controller, not the Charlatan's, gets the copy and chooses for it
    @Test
    fun charlatanCopiesAnotherPlayersSpellForThem() = scenario(players = 3) {
        alice.battlefield(charlatan)
        bob.hand(cinder)
        copiesCinder(bob, at = "alice")
        assertEquals(bob.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        assertEquals(bob.id, decision<Decision.Targets>().player)
        answer(Answer.Targets(listOf(target("carol"))))
        assertTrue(state.stack.all { state.stackItems.getValue(it).controller == bob.id })
        playOut()
        assertEquals(listOf(18, 20, 18), listOf(alice, bob, carol).map { state.player(it.id).life })
    }

    // CR 707.10: a copy isn't cast; it is on top and resolves first
    @Test
    fun charlatanCopiesYourOwnSpell() = scenario {
        alice.battlefield(charlatan, chorister)
        alice.hand(cinder)
        bob.battlefield(calf)
        copiesCinder(alice, at = "bob")
        answer(Answer.YesNo(true))
        answer(Answer.Targets(listOf(target(calf))))
        expect { stack.names.last() shouldBe "copy of $cinder" }
        resolve()
        expect {
            bob.graveyard has calf
            bob.life shouldBe 20
        }
        playOut()
        expect {
            bob.life shouldBe 18
            alice.life shouldBe 21
        }
    }

    // CR 608.2b: the spell it targets has left the Stack: no copy
    @Test
    fun charlatanTooLate() = scenario {
        alice.battlefield(charlatan)
        alice.hand(cinder)
        bob.hand(refusal)
        alice.castsWithoutCosts(cinder, target = "bob")
        alice.activatesWithoutCosts(charlatan, target = cinder)
        bob.castsWithoutCosts(refusal, target = cinder)
        resolve()
        resolve()
        assertFalse(pending is Decision.May)
        expect {
            stack.size shouldBe 0
            bob.life shouldBe 20
        }
    }

    // ---- Emberwine Satyr

    // CR 120.3a, 514.2
    @Test
    fun satyrBurnsYouForItsBonus() = scenario {
        libraries()
        alice.battlefield(satyr)
        repeat(2) { alice.activatesWithoutCosts(satyr); playOut() }
        expect {
            satyr.power shouldBe 4
            alice.life shouldBe 18
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { satyr.power shouldBe 2 }
    }

    // CR 603.10a, 113.7a: the damage that killed it is dealt to you, its controller, whoever dealt it
    @Test
    fun satyrPassesTheDamageOn() = scenario(players = 3) {
        alice.battlefield(satyr)
        bob.hand(cinder)
        bob.castsWithoutCosts(cinder, target = satyr)
        playOut()
        expect { alice.graveyard has satyr }
        assertEquals(listOf(18, 20, 20), listOf(alice, bob, carol).map { state.player(it.id).life })
    }

    // CR 113.7a, 608.2h: gone in response, it still deals the 1 damage, as it last existed
    @Test
    fun satyrGoneInResponseStillBurnsYou() = scenario {
        alice.battlefield(satyr)
        bob.hand(unmaking)
        alice.activatesWithoutCosts(satyr)
        bob.castsWithoutCosts(unmaking, target = satyr)
        playOut()
        expect {
            alice.graveyard has satyr
            alice.life shouldBe 19
        }
    }
}
