package arcanum.engine.sets.mid

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.abilityIndex
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** MID chunk 09: what the engine hadn't played among this chunk's cards: damage from spells prevented and raised, discarding a whole (even empty)
 * hand to draw by the spell's colours, a destroy only if a Werewolf was dealt the damage, granted mana of the creature's own colours, a cost
 * counting the creatures you attacked with, untapping and tapping chosen permanents by controller, an emblem that untaps and draws during each
 * opponent's turn, damage equal to the counters removed, a noted life total, a look at as many cards as opponents lost life, and tokens attacking
 * each opponent. Invented names carry the oracle text of the real cards. */
class MidChunk09ConditionsEffectsScenariosTest {
    private val rem = Cards.invent("Rem Voldaren, Silver Warden", "{1}{R}{W}", "Legendary Creature — Human Knight", """
        Flying, haste
        If a spell would deal damage to you or another permanent you control, prevent that damage.
        If a spell would deal damage to an opponent or a permanent an opponent controls, it deals that much damage plus 1 instead.
    """.trimIndent(), "2/3")
    private val jab = Cards.invent("Moonfire Jab", "{R}", "Instant", "Moonfire Jab deals 2 damage to any target.")
    private val lash = Cards.invent("Moonfire Lash", "{R}", "Instant", "Moonfire Lash deals 3 damage to any target.")
    private val slinger = Cards.invent("Hollowmoor Slinger", "{R}", "Creature — Goblin", "{T}: This creature deals 1 damage to any target.", "1/1")
    private val ox = Cards.invent("Hollowmoor Ox", "{1}{G}", "Creature — Ox", "", "2/4")
    private val lookout = Cards.invent("Hollowmoor Lookout", "{W}", "Creature — Human Soldier", "", "1/1")
    private val scout = Cards.invent("Hollowmoor Scout", "{G}", "Creature — Elf Scout", "", "1/1")
    private val wyrm = Cards.invent("Moonlit Wyrmlord", "{3}{R}", "Creature — Dragon", """
        Flying
        Whenever you cast a spell, you may discard your hand. If you do, draw a card for each of that spell's colors.
        When this creature dies, it deals X damage to any target, where X is the number of colors among permanents you control.
    """.trimIndent(), "4/4")
    private val charm = Cards.invent("Emberleaf Charm", "{R}{G}", "Sorcery", "You gain 1 life.")
    private val quarrel = Cards.invent("Silvered Quarrel", "{1}", "Artifact",
        "{3}, {T}, Sacrifice this artifact: It deals 3 damage to target creature. If a Werewolf is dealt damage this way, destroy it.")
    private val howler = Cards.invent("Mooncrazed Howler", "{2}{G}{G}", "Creature — Human Werewolf", "", "5/5")
    private val wardedHowler = Cards.invent("Mooncrazed Warded Howler", "{2}{G}{G}", "Creature — Human Werewolf",
        "Prevent all damage that would be dealt to this creature.", "5/5")
    private val katrin = Cards.invent("Katrin, Dawnhart Elder", "{G}{W}", "Legendary Creature — Human Warlock", """
        Protection from Werewolves
        Human creatures you control have "{T}: Add one mana of any of this creature's colors."
        {4}{G}{W}, {T}: Put a +1/+1 counter on each creature you control.
    """.trimIndent(), "1/1")
    private val townsman = Cards.invent("Clockwork Townsman", "{2}", "Artifact Creature — Human Construct", "", "1/1")
    private val captain = Cards.invent("Search Party Leader", "{3}{W}", "Creature — Human Soldier", """
        This spell costs {1} less to cast for each creature you attacked with this turn.
        When this creature enters, draw a card.
    """.trimIndent(), "2/2")
    private val tevari = Cards.invent("Tevari, Who Stays the Dusk", "{2}{W}{U}", "Legendary Planeswalker — Teferi", """
        [+1]: Choose up to one target artifact, up to one target creature, and up to one target land. Untap the chosen permanents you control. Tap the chosen permanents you don't control. You gain 2 life.
        [−2]: Look at the top three cards of your library. Put one of them into your hand and the rest on the bottom of your library in any order.
        [−7]: You get an emblem with "Untap all permanents you control during each opponent's untap step" and "You draw a card during each opponent's draw step."
    """.trimIndent(), loyalty = "4")
    private val cistern = Cards.invent("Geistfire Cistern", "{2}{R}", "Artifact", """
        Whenever you cast an instant or sorcery spell, put a charge counter on this artifact.
        {1}{R}, {T}, Remove any number of charge counters from this artifact: It deals that much damage to any target.
        {1}{R}, {T}: Exile the top card of your library. You may play that card this turn.
    """.trimIndent())
    private val radiance = Cards.invent("Sigrun's Radiance", "{2}{W}{W}", "Enchantment", """
        As this enchantment enters, note your life total.
        At the beginning of your upkeep, draw a card if your life total is greater than or equal to the last noted life total for this enchantment. Then note your life total.
        Whenever you cast a white spell, you gain 1 life.
    """.trimIndent())
    private val rite = Cards.invent("Bloodgift Rite", "{B}", "Sorcery", "You lose 3 life.")
    private val florin = Cards.invent("Florin, Voldaren Heir", "{1}{B}{R}", "Legendary Creature — Vampire Noble", """
        First strike
        At the beginning of each of your postcombat main phases, look at the top X cards of your library, where X is the total amount of life your opponents lost this turn. Exile one of those cards and put the rest on the bottom of your library in a random order. You may play the exiled card this turn.
    """.trimIndent(), "3/3")
    private val adelind = Cards.invent("Adelind, Radiant Cathar", "{1}{W}{W}", "Legendary Creature — Human Knight", """
        Vigilance
        Adelind's power is equal to the number of creatures you control.
        Whenever you attack, for each opponent, create a 1/1 white Human creature token that's tapped and attacking that player or a planeswalker they control.
    """.trimIndent(), "*/4")
    private val vessa = Cards.invent("Vessa, Ember Seer", "{2}{R}", "Legendary Planeswalker — Chandra", "[+1]: You gain 1 life.", loyalty = "3")

    private val lancer = Cards.invent("Manifold Lancer", "{2}{R}", "Creature — Human Warrior", "Myriad", "2/2")

    private fun Scenario.libraries(vararg players: arcanum.engine.scenario.ScenarioPlayer) =
        players.forEach { it.library("Plains", "Plains", "Plains", "Plains", "Plains", "Plains") }

    // CR 615.1a, 609.7: an opponent's spell deals no damage to Rem's controller or another permanent they control; an ability's damage isn't a
    // spell's (CR 113.7a, 120.1)
    @Test
    fun remPreventsDamageFromSpellsOnly() = scenario(players = 3) {
        alice.battlefield(rem, ox)
        bob.battlefield("Mountain", "Mountain", slinger)
        bob.hand(jab, lash)
        turn(number = 2, active = bob)
        bob.casts(jab, target = "alice")
        resolveAll()
        bob.casts(lash, target = ox)
        resolveAll()
        bob.activates(slinger, target = "alice")
        resolveAll()
        expect {
            alice.life shouldBe 19
            ox.view.obj?.damage shouldBe 0
        }
    }

    // CR 614.1a: Rem's controller's spell deals 1 more to an opponent (carol, of 3 players) and an opponent's permanent; Rem itself isn't
    // "another permanent", but nor is it an opponent's: its damage isn't changed
    @Test
    fun remRaisesSpellDamageToOpponentsAndTheirPermanents() = scenario(players = 3) {
        alice.battlefield(rem, "Mountain", "Mountain", "Mountain")
        bob.battlefield(ox)
        alice.hand(jab, lash)
        alice.casts(jab, target = "carol")
        resolveAll()
        alice.casts(lash, target = ox)
        resolveAll()
        expect {
            carol.life shouldBe 17
            ox.zone shouldBe Zone.Graveyard
        }
    }

    // CR 118.3, 608.2c: discarding the hand is the cost of "If you do"; a two-colour spell draws two (CR 105.2)
    @Test
    fun wyrmlordDiscardsTheHandAndDrawsForEachColor() = scenario {
        libraries(alice, bob)
        alice.battlefield(wyrm, "Mountain", "Forest")
        alice.hand(charm, ox)
        alice.casts(charm)
        resolveAll()
        answer(Answer.YesNo(true))
        resolveAll()
        expect {
            ox.zone shouldBe Zone.Graveyard
            alice.hand.size shouldBe 2
            alice.life shouldBe 21
        }
    }

    // CR 118.3: an empty hand can be discarded, so its controller still draws
    @Test
    fun wyrmlordDrawsWithAnEmptyHand() = scenario {
        libraries(alice, bob)
        alice.battlefield(wyrm, "Mountain", "Forest")
        alice.hand(charm)
        alice.casts(charm)
        resolveAll()
        answer(Answer.YesNo(true))
        resolveAll()
        expect { alice.hand.size shouldBe 2 }
    }

    // CR 608.2c: a Werewolf dealt the damage is destroyed, though it would survive 3 damage; another creature only takes the damage
    @Test
    fun quarrelDestroysAWerewolfItDamaged() = scenario {
        alice.battlefield(quarrel, "Plains", "Plains", "Plains")
        bob.battlefield(howler, ox)
        alice.activates(quarrel, target = howler)
        resolveAll()
        expect {
            howler.zone shouldBe Zone.Graveyard
            quarrel.zone shouldBe Zone.Graveyard
        }
    }

    @Test
    fun quarrelOnlyDamagesAnotherCreature() = scenario {
        alice.battlefield(quarrel, "Plains", "Plains", "Plains")
        bob.battlefield(howler, ox)
        alice.activates(quarrel, target = ox)
        resolveAll()
        expect {
            ox.zone shouldBe Zone.Battlefield
            ox.view.obj?.damage shouldBe 3
        }
    }

    // CR 615.1a: prevented damage isn't dealt, so a Werewolf whose damage is prevented isn't destroyed
    @Test
    fun quarrelDoesntDestroyAWerewolfWhoseDamageIsPrevented() = scenario {
        alice.battlefield(quarrel, "Plains", "Plains", "Plains")
        bob.battlefield(wardedHowler)
        alice.activates(quarrel, target = wardedHowler)
        resolveAll()
        expect { wardedHowler.zone shouldBe Zone.Battlefield }
    }

    // CR 106.5, 105.2: a white Human adds white; a colorless Human adds nothing; Katrin (green and white) chooses
    @Test
    fun humansAddManaOfTheirOwnColors() = scenario {
        alice.battlefield(katrin, lookout, townsman)
        alice.activates(lookout, ability = 0)
        expect { alice.pool.map { it.color } shouldBe listOf(Color.White) }
        alice.activates(katrin, ability = abilityIndex(katrin, "{T}: Add one mana of any of this creature's colors."), color = Color.Green)
        expect { alice.pool.map { it.color }.toSet() shouldBe setOf(Color.White, Color.Green) }
        runCatching { alice.activates(townsman, ability = 0) }
        expect { alice.pool.size shouldBe 2 }
    }

    // CR 601.2f, 508.1: two creatures attacked this turn (one died in combat since): {2} less, so two Plains cast it
    @Test
    fun leaderCostsLessForEachCreatureYouAttackedWith() = scenario {
        libraries(alice, bob)
        alice.battlefield(lookout, scout, "Plains", "Plains")
        alice.hand(captain)
        bob.battlefield(ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lookout, scout)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to lookout)
        advanceTo(TurnStep.PostcombatMain)
        expect { lookout.zone shouldBe Zone.Graveyard }
        alice.casts(captain)
        resolveAll()
        expect {
            captain.zone shouldBe Zone.Battlefield
            alice.hand.size shouldBe 1
        }
    }

    // CR 608.2b: the chosen permanents are untapped or tapped by who controls them as it resolves
    @Test
    fun tevariUntapsYoursAndTapsTheOthers() = scenario {
        alice.battlefield(tevari, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield("Plains", tapped = true)
        bob.battlefield(townsman, ox)
        alice.activates(tevari, ability = 0)
        answer(Answer.Targets(listOf(target(townsman))))
        answer(Answer.Targets(listOf(target(ox))))
        answer(Answer.Targets(listOf(target("Plains"))))
        resolveAll()
        expect {
            "Plains".tapped shouldBe false
            townsman.tapped shouldBe true
            ox.tapped shouldBe true
            alice.life shouldBe 22
        }
    }

    // CR 114.2, 502.3: the emblem untaps its owner's permanents during each opponent's untap step; CR 504.1: its owner draws during each
    // opponent's draw step, without the Stack, but not during their own (one draw then)
    @Test
    fun tevariEmblemUntapsAndDrawsDuringEachOpponentsTurn() = scenario(players = 3) {
        libraries(alice, bob, carol)
        alice.battlefield(tevari, counters = listOf(CounterKind.Loyalty to 7))
        alice.battlefield("Island", tapped = true)
        alice.activates(tevari, ability = 2)
        resolveAll()
        val hand = alice.hand.size
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            "Island".tapped shouldBe false
            alice.hand.size shouldBe hand + 1
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { alice.hand.size shouldBe hand + 2 }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect { alice.hand.size shouldBe hand + 3 }
    }

    // CR 601.2h, 122.1: that much damage is the number of counters removed
    @Test
    fun cisternDealsDamageEqualToTheCountersRemoved() = scenario {
        alice.battlefield(cistern, counters = listOf(CounterKind.Named("charge") to 3))
        alice.battlefield("Mountain", "Mountain")
        alice.activates(cistern, ability = 0, x = 2, target = "bob")
        resolveAll()
        expect {
            bob.life shouldBe 18
            cistern.counters(CounterKind.Named("charge")) shouldBe 1
        }
    }

    // CR 607.1, 614.12: the life total noted as it entered (20) lets the upkeep draw; after losing life it doesn't, and the lower total noted then
    // lets the next one draw
    @Test
    fun radianceDrawsWhileLifeIsAtLeastTheLastNoted() = scenario {
        libraries(alice, bob)
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Swamp")
        alice.hand(radiance, rite)
        alice.casts(radiance)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 3)
        val before = alice.hand.size
        resolveAll()
        expect { alice.hand.size shouldBe before + 1 }
        advanceTo(TurnStep.PrecombatMain)
        alice.casts(rite)
        resolveAll()
        expect { alice.life shouldBe 17 }
        advanceTo(TurnStep.Upkeep, turn = 5)
        val second = alice.hand.size
        resolveAll()
        expect { alice.hand.size shouldBe second }
        advanceTo(TurnStep.Upkeep, turn = 7)
        val third = alice.hand.size
        resolveAll()
        expect { alice.hand.size shouldBe third + 1 }
    }

    // CR 119.3: X is the life the opponents lost this turn (2); one card exiled may be played this turn (CR 400.7), the other goes to the bottom
    @Test
    fun florinExilesOneOfAsManyCardsAsOpponentsLostLife() = scenario(players = 3) {
        alice.battlefield(florin, "Mountain")
        alice.library("Forest", "Island", "Swamp")
        alice.hand(jab)
        alice.casts(jab, target = "bob")
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        resolveAll()
        val choose = pending as Decision.ChooseObjects
        assertEquals(2, choose.options.size)
        alice.chooses("Forest")
        resolveAll()
        expect {
            "Forest".zone shouldBe Zone.Exile
            "Island".zone shouldBe Zone.Library
        }
        alice.plays("Forest")
        expect { "Forest".zone shouldBe Zone.Battlefield }
        assertEquals(card("Island"), state.player(alice.id).library.last())
    }

    // CR 508.4: a token for each opponent, attacking that player or, as its controller chooses, a planeswalker they control (bob's Vessa)
    @Test
    fun adelindMakesATokenAttackingEachOpponent() = scenario(players = 3) {
        alice.battlefield(adelind)
        bob.battlefield(vessa, counters = listOf(CounterKind.Loyalty to 3))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(adelind, defender = "carol")
        resolveAll()
        while (pending is Decision.Targets) answer(Answer.Targets(listOf(target(vessa))))
        resolveAll()
        val attackers = state.combat!!.attackers
        assertEquals(3, attackers.size)
        val tokens = attackers.filter { it.id != card(adelind) }
        assertTrue(tokens.any { it.target == TargetRef.Object(card(vessa)) })
        assertTrue(tokens.any { it.target == TargetRef.Player(carol.id) })
        assertNull(pending)
        expect { adelind.power shouldBe 3 }
    }

    // CR 702.116a, 508.4: myriad's copy attacks the other opponent (carol), chosen for the token's controller, not for the player the "for each
    // opponent" loop is at (fixed along with the tokens above)
    @Test
    fun myriadCopyAttacksTheOtherOpponent() = scenario(players = 3) {
        alice.battlefield(lancer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lancer, defender = "bob")
        resolveAll()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        resolveAll()
        val token = state.combat!!.attackers.single { it.id != card(lancer) }
        assertEquals(TargetRef.Player(carol.id), token.target)
    }
}
