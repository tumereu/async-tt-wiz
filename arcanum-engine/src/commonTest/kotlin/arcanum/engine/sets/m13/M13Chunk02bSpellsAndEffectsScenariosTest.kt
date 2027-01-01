package arcanum.engine.sets.m13

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Magic 2013 chunk 02, second part, in play: the invented names carry the oracle text of Wit's End, Mindclaw Shaman, Magmaquake, Touch of the Eternal,
 * Nicol Bolas, Planeswalker, Stuffy Doll and Spelltwine.
 */
class M13Chunk02bSpellsAndEffectsScenariosTest {
    private val hollowRecall = Cards.invent("Hollow Recall", "{5}{B}{B}", "Sorcery", "Target player discards their hand.")
    private val mindthief = Cards.invent("Emberclaw Mindthief", "{4}{R}", "Creature — Lizard Shaman",
        "When this creature enters, target opponent reveals their hand. You may cast an instant or sorcery spell from among those cards without paying its mana cost.", "2/2")
    private val tremor = Cards.invent("Scorchfield Tremor", "{X}{R}{R}", "Instant",
        "Scorchfield Tremor deals X damage to each creature without flying and each planeswalker.")
    private val tally = Cards.invent("Tally of Ages", "{5}{W}{W}", "Enchantment",
        "At the beginning of your upkeep, count the number of permanents you control. Your life total becomes that number.")
    private val varkhul = Cards.invent("Varkhul, Elder Tyrant", "{4}{U}{B}{B}{R}", "Legendary Planeswalker — Bolas", """
        [+3]: Destroy target noncreature permanent.
        [−2]: Gain control of target creature.
        [−9]: Varkhul deals 7 damage to target player or planeswalker. That player or that planeswalker's controller discards seven cards, then sacrifices seven permanents of their choice.
    """, loyalty = "5")
    private val effigy = Cards.invent("Strawbound Effigy", "{5}", "Artifact Creature — Construct", """
        Indestructible
        As this creature enters, choose a player.
        Whenever this creature is dealt damage, it deals that much damage to the chosen player.
        {T}: This creature deals 1 damage to itself.
    """, "0/1")
    private val duet = Cards.invent("Runeweave Duet", "{5}{U}", "Sorcery",
        "Exile target instant or sorcery card from your graveyard and target instant or sorcery card from an opponent's graveyard. Copy those cards. " +
            "Cast the copies if able without paying their mana costs. Exile Runeweave Duet.")

    private val lob = Cards.invent("Quarry Lob", "{2}{R}", "Sorcery", "Quarry Lob deals 3 damage to any target.")
    private val sage = Cards.invent("Greywake Sage", "{2}{U}", "Legendary Planeswalker — Jace", "[+1]: You gain 1 life.", loyalty = "3")
    private val verdict = Cards.invent("Quillwork Verdict", "{W}", "Instant", "Destroy target enchantment.")
    private val undertow = Cards.invent("Undertow Verse", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val snuff = Cards.invent("Gravewind Snuff", "{B}", "Instant", "Exile target card from a graveyard.")

    private fun ScenarioPlayer.lands(name: String, count: Int) = battlefield(*Array(count) { name })
    private fun Scenario.threeLibraries() = listOf(alice, bob, carol).forEach { it.library("Plains", "Plains", "Plains") }

    // ---- Hollow Recall (Wit's End)

    // CR 701.9a: the target's whole hand, nobody else's, and nothing to choose
    @Test
    fun recallEmptiesOneHand() = scenario(players = 3) {
        alice.lands("Swamp", 7)
        alice.hand(hollowRecall, "Island")
        bob.hand("Plains")
        carol.hand("Forest", "Forest", Plain.bear)
        alice.casts(hollowRecall, target = "carol")
        resolveAll()
        assertEquals(null, pending)
        expect {
            carol.hand.isEmpty()
            carol.graveyard.size shouldBe 3
            carol.graveyard has Plain.bear
            bob.hand.names shouldBe listOf("Plains")
            alice.hand.names shouldBe listOf("Island")
        }
    }

    // ---- Emberclaw Mindthief (Mindclaw Shaman)

    // CR 608.2g, 601.3e, 601.2c: only an instant or sorcery that has a legal target is offered; CR 400.3: it goes to its owner's graveyard
    @Test
    fun mindthiefCastsFromTheRevealedHand() = scenario(players = 3) {
        alice.lands("Mountain", 5)
        alice.hand(mindthief)
        bob.hand(lob, Plain.bear, "Island", Plain.counterspell)
        carol.hand(Plain.bolt)
        alice.casts(mindthief)
        resolveAll()
        targets("bob")
        resolveAll()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, d.player)
        assertEquals(listOf(card(lob)), d.options)
        assertEquals(0, d.min)
        alice.chooses(lob)
        targets("carol")
        resolveAll()
        expect {
            carol.life shouldBe 17
            bob.life shouldBe 20
            bob.graveyard.names shouldBe listOf(lob)
            bob.hand.names.toSet() shouldBe setOf(Plain.bear, "Island", Plain.counterspell)
            carol.hand.names shouldBe listOf(Plain.bolt)
        }
    }

    // CR 608.2d: declined, or with nothing to cast, the hand stays as it is
    @Test
    fun mindthiefMayCastNothing() {
        for (other in listOf(lob, "Island")) scenario(players = 3) {
            alice.lands("Mountain", 5)
            alice.hand(mindthief)
            bob.hand(Plain.bear, other)
            alice.casts(mindthief)
            playOut("bob")
            assertEquals(null, pending)
            expect {
                stack.isEmpty()
                bob.hand.size shouldBe 2
                bob.graveyard.isEmpty()
            }
        }
    }

    // ---- Scorchfield Tremor (Magmaquake)

    // CR 120.3c, 120.3e, 704.5i: everyone's creatures without flying and planeswalkers, no player
    @Test
    fun tremorSparesFlyersAndPlayers() = scenario(players = 3) {
        alice.lands("Mountain", 5)
        alice.battlefield(Plain.ogre)
        alice.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 5))
        alice.hand(tremor)
        bob.battlefield(Plain.giant, Plain.flyer)
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        carol.battlefield(Plain.bear, Plain.dragon)
        alice.casts(tremor, x = 3)
        resolveAll()
        expect {
            alice.graveyard has Plain.ogre
            Plain.walker.counters(CounterKind.Loyalty) shouldBe 2
            card(Plain.giant).view.obj!!.damage shouldBe 3
            bob.battlefield has Plain.flyer
            bob.graveyard has sage
            carol.graveyard.names shouldBe listOf(Plain.bear)
            carol.battlefield.names shouldBe listOf(Plain.dragon)
            alice.life shouldBe 20
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // ---- Tally of Ages (Touch of the Eternal)

    // CR 119.5: down or up to the number of the player's own permanents, itself and lands included; CR 603.2: not in another player's upkeep
    @Test
    fun tallySetsItsControllersLife() {
        for (before in listOf(20, 2)) scenario(players = 3) {
            threeLibraries()
            alice.battlefield(tally, "Plains", "Plains", "Plains", Plain.bear)
            alice.life = before
            bob.battlefield(Plain.ogre, "Island")
            advanceTo(TurnStep.Upkeep, turn = 2)
            expect { stack.isEmpty() }
            advanceTo(TurnStep.Upkeep, turn = 4)
            expect { alice.life shouldBe before }
            resolveAll()
            expect {
                alice.life shouldBe 5
                bob.life shouldBe 20
            }
        }
    }

    // CR 113.7a, 608.2h: with the enchantment gone the rest is counted as the ability resolves; CR 704.5a: with nothing left the player loses
    @Test
    fun tallyDestroyedInResponseIsNotCounted() {
        for (count in listOf(2, 0)) scenario(players = 3) {
            threeLibraries()
            alice.battlefield(tally)
            alice.lands("Plains", count)
            bob.battlefield("Plains")
            bob.hand(verdict)
            advanceTo(TurnStep.Upkeep, turn = 4)
            alice.passes()
            bob.casts(verdict, target = tally)
            resolveAll()
            expect {
                state.player(alice.id).lost shouldBe (count == 0)
                if (count > 0) alice.life shouldBe count
            }
        }
    }

    // ---- Varkhul, Elder Tyrant (Nicol Bolas, Planeswalker)

    // CR 701.9b, 701.21a, 608.2c: the targeted player chooses the cards, then the permanents; the other opponent does nothing
    @Test
    fun varkhulStripsTheTargetedPlayer() = scenario(players = 3) {
        alice.battlefield(varkhul, counters = listOf(CounterKind.Loyalty to 9))
        bob.hand("Plains")
        bob.battlefield(Plain.ogre)
        carol.hand(Plain.bear, *Array(7) { "Island" })
        carol.battlefield(Plain.giant)
        carol.lands("Swamp", 7)
        alice.activates(varkhul, ability = 2, target = "carol")
        resolveAll()
        val discards = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, discards.player)
        assertEquals(8, discards.options.size)
        assertEquals(7, discards.min)
        carol.chooses(*Array(7) { "Island" })
        val sacrifices = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, sacrifices.player)
        assertEquals(8, sacrifices.options.size)
        assertEquals(7, sacrifices.min)
        carol.chooses(Plain.giant, *Array(6) { "Swamp" })
        resolveAll()
        expect {
            carol.life shouldBe 13
            carol.hand.names shouldBe listOf(Plain.bear)
            carol.battlefield.names shouldBe listOf("Swamp")
            carol.graveyard.size shouldBe 14
            bob.life shouldBe 20
            bob.hand.size shouldBe 1
            bob.battlefield.names shouldBe listOf(Plain.ogre)
        }
    }

    // CR 115.1, 306.8, 704.4: aimed at a planeswalker its controller pays; left without loyalty it is still there to be one of the seven
    @Test
    fun varkhulStripsAPlaneswalkersController() = scenario(players = 3) {
        alice.battlefield(varkhul, counters = listOf(CounterKind.Loyalty to 9))
        bob.battlefield(Plain.walker, counters = listOf(CounterKind.Loyalty to 5))
        bob.lands("Swamp", 7)
        bob.hand(*Array(7) { "Island" })
        carol.hand("Plains")
        carol.battlefield(Plain.ogre)
        alice.activates(varkhul, ability = 2, target = Plain.walker)
        resolveAll()
        val sacrifices = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, sacrifices.player)
        assertEquals(8, sacrifices.options.size)
        bob.chooses(Plain.walker, *Array(6) { "Swamp" })
        resolveAll()
        expect {
            bob.life shouldBe 20
            bob.hand.isEmpty()
            bob.battlefield.names shouldBe listOf("Swamp")
            bob.graveyard.size shouldBe 14
            carol.hand.size shouldBe 1
            carol.battlefield.names shouldBe listOf(Plain.ogre)
        }
    }

    // CR 609.3: with fewer than seven of each, all of them
    @Test
    fun varkhulTakesWhatThereIs() = scenario(players = 3) {
        alice.battlefield(varkhul, counters = listOf(CounterKind.Loyalty to 9))
        carol.hand("Island", Plain.bear)
        carol.battlefield("Swamp", "Swamp", Plain.ogre)
        alice.activates(varkhul, ability = 2, target = "carol")
        resolveAll()
        assertEquals(null, pending)
        expect {
            carol.hand.isEmpty()
            carol.battlefield.isEmpty()
            carol.graveyard.size shouldBe 5
        }
    }

    // ---- Strawbound Effigy (Stuffy Doll)

    /** Alice casts the Effigy, choosing [chosen]; a Mountain and an Island stay untapped. */
    private fun Scenario.effigyChooses(chosen: ScenarioPlayer) {
        threeLibraries()
        alice.lands("Mountain", 6)
        alice.battlefield("Island")
        alice.hand(effigy, Plain.shock, undertow)
        alice.casts(effigy, paying = List(5) { "Mountain" })
        resolveAll()
        val d = decision<Decision.ChoosePlayer>()
        assertEquals(alice.id, d.player)
        assertEquals(setOf(alice.id, bob.id, carol.id), d.options.toSet())
        answer(Answer.Player(chosen.id))
        resolveAll()
    }

    // CR 607.2d, 603.2, 702.12b: the damage goes to the chosen player each time, and the lethal damage doesn't destroy it
    @Test
    fun effigyPassesItsDamageOn() = scenario(players = 3) {
        effigyChooses(carol)
        alice.casts(Plain.shock, target = effigy)
        resolveAll()
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
            alice.battlefield has effigy
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        alice.activates(effigy)
        resolveAll()
        expect {
            carol.life shouldBe 17
            bob.life shouldBe 20
            alice.life shouldBe 20
        }
    }

    // CR 510.2, 603.2c: two blockers' damage is dealt at once, so it triggers once, for all of it; the chosen player isn't the one attacked
    @Test
    fun effigyAddsUpItsBlockersDamage() = scenario(players = 3) {
        bob.battlefield(Plain.bear, Plain.ogre)
        effigyChooses(carol)
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        alice.attacks(effigy, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers, turn = 4)
        bob.blocks(Plain.bear to effigy, Plain.ogre to effigy)
        advanceTo(TurnStep.CombatDamage, turn = 4)
        assertEquals(1, state.stack.size)
        resolveAll()
        expect {
            carol.life shouldBe 15
            bob.life shouldBe 20
            alice.battlefield has effigy
        }
    }

    // CR 113.7a, 608.2h: returned to hand with the trigger on the Stack, it still remembers the player; its controller may be the one chosen
    @Test
    fun effigyLeavingStillDealsTheDamage() {
        for (chosen in listOf("carol", "alice")) scenario(players = 3) {
            effigyChooses(if (chosen == "carol") carol else alice)
            alice.casts(Plain.shock, target = effigy)
            allPass()
            assertEquals(1, state.stack.size)
            alice.casts(undertow, target = effigy)
            resolveAll()
            expect {
                alice.hand has effigy
                carol.life shouldBe if (chosen == "carol") 18 else 20
                alice.life shouldBe if (chosen == "alice") 18 else 20
                bob.life shouldBe 20
            }
        }
    }

    // CR 800.4a: the chosen player has left the game, so nobody is dealt the damage
    @Test
    fun effigysPlayerMayHaveLeft() = scenario(players = 3) {
        effigyChooses(carol)
        perform(Input.Concede(carol.id))
        alice.casts(Plain.shock, target = effigy)
        resolveAll()
        expect {
            alice.battlefield has effigy
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    // ---- Runeweave Duet (Spelltwine)

    // CR 707.12, 608.2g: both copies are cast, in the order their caster chooses, without a "may"; the one cast last resolves first; CR 704.5e
    @Test
    fun duetCastsBothCopies() = scenario(players = 3) {
        alice.lands("Island", 6)
        alice.hand(duet)
        alice.graveyard(Plain.heal)
        bob.graveyard(Plain.study)
        carol.graveyard(lob)
        alice.casts(duet, targets = listOf(Plain.heal, lob))
        resolveAll()
        val order = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, order.player)
        assertEquals(2, order.options.size)
        assertEquals(2, order.min)
        alice.chooses(lob, Plain.heal)
        targets("bob")
        assertEquals(null, pending)
        assertEquals(2, state.stack.size)
        allPass()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 20
        }
        allPass()
        expect {
            alice.life shouldBe 22
            bob.life shouldBe 17
            carol.life shouldBe 20
            alice.graveyard.isEmpty()
            carol.graveyard.isEmpty()
            alice.exile.size shouldBe 2
            alice.exile.names.toSet() shouldBe setOf(duet, Plain.heal)
            carol.exile.names shouldBe listOf(lob)
            bob.graveyard.names shouldBe listOf(Plain.study)
        }
    }

    // CR 608.2b: one target gone, the other card is still exiled, copied and cast
    @Test
    fun duetWithOneTargetLeft() = scenario(players = 3) {
        alice.lands("Island", 6)
        alice.hand(duet)
        alice.graveyard(Plain.heal)
        bob.battlefield("Swamp")
        bob.hand(snuff)
        carol.graveyard(lob)
        alice.casts(duet, targets = listOf(Plain.heal, lob))
        alice.passes()
        bob.casts(snuff, target = Plain.heal)
        resolveAll()
        targets("bob")
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 17
            carol.exile.names shouldBe listOf(lob)
            alice.exile.names.toSet() shouldBe setOf(duet, Plain.heal)
        }
    }

    // CR 601.2c: "if able": the copy without a legal target isn't cast, the other one is
    @Test
    fun duetSkipsACopyWithoutATarget() = scenario(players = 3) {
        alice.lands("Island", 6)
        alice.hand(duet)
        alice.graveyard(Plain.doom)
        carol.graveyard(Plain.heal)
        alice.casts(duet, targets = listOf(Plain.doom, Plain.heal))
        playOut()
        assertEquals(null, pending)
        expect {
            stack.isEmpty()
            alice.life shouldBe 22
            carol.life shouldBe 20
            alice.exile.size shouldBe 2
            alice.exile.names.toSet() shouldBe setOf(duet, Plain.doom)
            carol.exile.names shouldBe listOf(Plain.heal)
        }
    }
}
