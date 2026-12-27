package arcanum.engine.sets.dom

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * The DOM cards of chunk 13 that give the engine something new, played: the invented names carry the oracle text of Raff Capashen,
 * Ship's Mage, Naru Meha, Master Wizard, Goblin Warchief, Jhoira's Familiar and Thorn Elemental (the blocking restrictions, the
 * Wizard cost reductions, Danitha, the counterspells and the removal play exactly as earlier sets' scenarios).
 */
class DomChunk13EvasionCostsAndRemovalScenariosTest {
    private val raff = Cards.invent("Ralda Vesk, Skyship Mage", "{2}{W}{U}", "Legendary Creature — Human Wizard", """
        Flash
        Flying
        You may cast historic spells as though they had flash. (Artifacts, legendaries, and Sagas are historic.)
    """.trimIndent(), "3/3")
    private val naru = Cards.invent("Oru Meka, Mirror Wizard", "{2}{U}{U}", "Legendary Creature — Human Wizard", """
        Flash
        When Oru Meka enters, copy target instant or sorcery spell you control. You may choose new targets for the copy.
        Other Wizards you control get +1/+1.
    """.trimIndent(), "3/3")
    private val warchief = Cards.invent("Goblin Rallylord", "{1}{R}{R}", "Creature — Goblin Warrior", """
        Goblin spells you cast cost {1} less to cast.
        Goblins you control have haste.
    """.trimIndent(), "2/2")
    private val familiar = Cards.invent("Artificer's Wingling", "{4}", "Artifact Creature — Bird", """
        Flying
        Historic spells you cast cost {1} less to cast. (Artifacts, legendaries, and Sagas are historic.)
    """.trimIndent(), "2/2")
    private val thorn = Cards.invent("Briarback Elemental", "{5}{G}{G}", "Creature — Elemental",
        "You may have this creature assign its combat damage as though it weren't blocked.", "7/7")

    private val trinket = Cards.invent("Skyship Trinket", "{1}", "Artifact", "")
    private val captain = Cards.invent("Skyship Captain", "{1}{W}", "Legendary Creature — Human Soldier", "", "2/2")
    private val deckhand = Cards.invent("Skyship Deckhand", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val bolt = Cards.invent("Mirror Bolt", "{R}", "Instant", "Mirror Bolt deals 2 damage to any target.")
    private val apprentice = Cards.invent("Mirror Apprentice", "{U}", "Creature — Human Wizard", "", "1/1")
    private val raider = Cards.invent("Rallylord Raider", "{1}{R}", "Creature — Goblin Berserker", "", "2/2")
    private val wall = Cards.invent("Bramble Wall", "{1}{G}", "Creature — Plant Wall", "Defender", "0/6")

    // CR 601.3b, 700.6: an artifact spell is historic, so it may be cast in an opponent's turn
    @Test
    fun raffLetsAnArtifactBeCastInTheOpponentsTurn() = scenario {
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = alice)
        alice.battlefield(raff, "Plains")
        alice.hand(trinket)
        alice.casts(trinket)
        resolveAll()
        expect { trinket.zone shouldBe Zone.Battlefield }
    }

    // CR 601.3b, 700.6: a legendary creature spell is historic too
    @Test
    fun raffLetsALegendaryCreatureBeCastInTheOpponentsTurn() = scenario {
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = alice)
        alice.battlefield(raff, "Plains", "Plains")
        alice.hand(captain)
        alice.casts(captain)
        resolveAll()
        expect { captain.zone shouldBe Zone.Battlefield }
    }

    // CR 307.1, 700.6: a nonlegendary creature isn't historic: it still needs a main phase of its controller's turn
    @Test
    fun raffDoesNotGiveANonhistoricSpellFlash() = scenario {
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = alice)
        alice.battlefield(raff, "Plains", "Plains")
        alice.hand(deckhand)
        assertFailsWith<Throwable> { alice.casts(deckhand) }
    }

    // CR 707.10, 707.10c: flashed in over your own spell, it copies it, the copy aimed anew; CR 613.4c: the other Wizard gets +1/+1
    @Test
    fun naruCopiesYourInstantWithANewTarget() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Mountain", apprentice)
        alice.hand(naru, bolt)
        bob.battlefield(wall)
        alice.casts(bolt, target = "bob")
        alice.casts(naru)
        allPass()
        playOut(bolt)
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(wall))))
        playOut()
        expect {
            bob.life shouldBe 18
            card(wall).view.obj?.damage shouldBe 2
            apprentice.power shouldBe 2
            naru.power shouldBe 3
        }
    }

    // CR 603.3d: with only an opponent's spell on the Stack the trigger has no legal target and is removed; the spell isn't copied
    @Test
    fun naruCanNotCopyAnOpponentsSpell() = scenario(players = 3) {
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain)
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(naru)
        bob.battlefield("Mountain")
        bob.hand(bolt)
        bob.casts(bolt, target = "carol")
        bob.passes()
        carol.passes()
        alice.casts(naru)
        resolveAll()
        expect {
            carol.life shouldBe 18
            alice.life shouldBe 20
            bob.life shouldBe 20
            naru.zone shouldBe Zone.Battlefield
        }
    }

    // CR 601.2f: the Goblin costs {1} less; CR 302.6, 702.10b: both Goblins have haste, the Rallylord itself included, and attack
    // the turn they were cast
    @Test
    fun warchiefCheapensGoblinsAndGivesThemHaste() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(warchief, raider)
        alice.casts(warchief)
        resolveAll()
        alice.casts(raider)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(warchief, raider)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            raider.zone shouldBe Zone.Battlefield
            bob.life shouldBe 16
        }
    }

    // CR 601.2f, 700.6: a legendary spell is historic and costs {1} less
    @Test
    fun familiarCheapensALegendarySpell() = scenario {
        alice.battlefield(familiar, "Plains")
        alice.hand(captain)
        alice.casts(captain)
        resolveAll()
        expect { captain.zone shouldBe Zone.Battlefield }
    }

    // CR 601.2f, 700.6: a nonlegendary nonartifact creature isn't historic: no reduction
    @Test
    fun familiarDoesNotCheapenANonhistoricSpell() = scenario {
        alice.battlefield(familiar, "Plains")
        alice.hand(deckhand)
        alice.casts(deckhand)
        assertEquals(emptyList(), decision<Decision.ManaPayment>().suggestion)
    }

    // CR 510.1c (audit): "you may": blocked, its controller may still assign all its damage to the blocker
    @Test
    fun thornElementalMayStillDamageItsBlocker() = scenario {
        alice.battlefield(thorn)
        bob.battlefield(wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(thorn)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(wall to thorn)
        advanceTo(TurnStep.CombatDamage)
        val d = decision<Decision.Divide>()
        assertEquals(setOf(target(wall), TargetRef.Player(bob.id)), d.among.toSet())
        answer(Answer.Division(listOf(Share(target(wall), 7))))
        resolveAll()
        expect {
            bob.life shouldBe 20
            alice.battlefield lacks wall
            bob.graveyard has wall
        }
    }

    // CR 510.1c: as though it weren't blocked, all of it goes to the player
    @Test
    fun thornElementalMayAssignAllItsDamageToThePlayer() = scenario {
        alice.battlefield(thorn)
        bob.battlefield(wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(thorn)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(wall to thorn)
        advanceTo(TurnStep.CombatDamage)
        answer(Answer.Division(listOf(Share(TargetRef.Player(bob.id), 7))))
        resolveAll()
        expect {
            bob.life shouldBe 13
            card(wall).view.obj?.damage shouldBe 0
        }
    }

    // CR 510.1c: either all of it as though unblocked or as a blocked creature: not split between the blocker and the player
    @Test
    fun thornElementalCanNotSplitItsDamage() = scenario {
        alice.battlefield(thorn)
        bob.battlefield(wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(thorn)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(wall to thorn)
        advanceTo(TurnStep.CombatDamage)
        assertFailsWith<IllegalArgumentException> {
            answer(Answer.Division(listOf(Share(target(wall), 6), Share(TargetRef.Player(bob.id), 1))))
        }
    }
}
