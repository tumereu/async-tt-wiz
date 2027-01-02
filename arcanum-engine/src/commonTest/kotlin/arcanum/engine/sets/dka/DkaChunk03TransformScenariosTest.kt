package arcanum.engine.sets.dka

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** DKA chunk 03: transforming double-faced cards (CR 701.27, 712): an artifact destroyed "this way" and its controller, a Wolf that keeps Werewolves from
 * turning back, a creature that returns transformed at the next end step, a sacrifice or else, damage to each opponent who casts, and an ability of each
 * face once each turn. Invented names carry the real cards' oracle text. */
class DkaChunk03TransformScenariosTest {
    private val front = "At the beginning of each upkeep, if no spells were cast last turn, transform this creature."
    private val back = "At the beginning of each upkeep, if a player cast two or more spells last turn, transform this creature."

    private val runaway = Cards.inventFaces("Transform",
        face("Fevered Runaway", "{3}{R}", "Creature — Human Werewolf", front, "3/2", null, null),
        face("Runaway Render", null, "Creature — Werewolf", "Whenever this creature transforms into Runaway Render, you may destroy target artifact. " +
            "If that artifact is put into a graveyard this way, this creature deals 3 damage to that artifact's controller.\n$back", "5/4", null, "R"))
    private val packleader = Cards.invent("Thicketwolf", "{1}{R}{G}", "Creature — Wolf", """
        Intimidate (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)
        Each other creature you control that's a Wolf or a Werewolf gets +1/+1.
        Non-Human Werewolves you control can't transform.
    """, "2/2")
    private val templar = Cards.inventFaces("Transform",
        face("Steadfast Templar", "{W}{W}", "Creature — Human Soldier",
            "Vigilance\nWhen this creature dies, return it to the battlefield transformed under your control at the beginning of the next end step.", "2/2", null, null),
        face("Unquiet Templar", null, "Creature — Zombie Soldier", "This creature can't block.", "2/1", null, "B"))
    private val mystic = Cards.inventFaces("Transform",
        face("Emberpeak Mystic", "{3}{R}", "Creature — Human Shaman Werewolf", front, "3/2", null, null),
        face("Emberpeak Magebane", null, "Creature — Werewolf", "Whenever an opponent casts a spell, this creature deals 2 damage to that player.\n$back", "5/5", null, "R"))
    private val tempter = Cards.inventFaces("Transform",
        face("Famished Tempter", "{3}{B}{B}", "Creature — Demon", "Sacrifice a Human: Transform this creature. Activate only as a sorcery.", "4/4", null, null),
        face("Tyrant of Hunger", null, "Creature — Demon",
            "Flying, trample\nAt the beginning of your upkeep, sacrifice a Human. If you can't, tap this creature and it deals 9 damage to you.", "9/9", null, "B"))
    private val prisoner = Cards.inventFaces("Transform",
        face("Fangmarked Prisoner", "{G}", "Creature — Human Werewolf",
            "{1}{G}: This creature gets +2/+2 until end of turn. Activate only once each turn.\n$front", "1/1", null, null),
        face("Greatpack Slayer", null, "Creature — Werewolf",
            "{3}{G}: This creature gets +4/+4 until end of turn. Activate only once each turn.\n$back", "2/2", null, "G"))
    private val thrall = Cards.inventFaces("Transform",
        face("Thrall of the Manor", "{2}{B}", "Creature — Human", "{T}, Tap an untapped Vampire you control: Transform this creature.", "2/2", null, null),
        face("Steward of the Manor", null, "Creature — Vampire", "", "4/4", null, "B"))

    private val drover = Cards.inventFaces("Transform",
        face("Dka03 Drover", "{2}{G}", "Creature — Human Werewolf", front, "2/3", null, null),
        face("Dka03 Prowler", null, "Creature — Werewolf", back, "4/6", null, "G"))
    private val lantern = Cards.invent("Dka03 Lantern", "{2}", "Artifact")
    private val relic = Cards.invent("Dka03 Relic", "{3}", "Artifact")
    private val idol = Cards.invent("Dka03 Idol", "{4}", "Artifact", "Indestructible")
    private val minter = Cards.invent("Dka03 Minter", "{1}{R}", "Creature — Dwarf", "{T}: Create a Treasure token.", "1/1")
    private val welder = Cards.invent("Dka03 Welder", "{2}{R}", "Creature — Dwarf", "{T}: Create a 1/1 colorless Thopter artifact creature token with flying.", "1/2")
    private val banishment = Cards.invent("Dka03 Banishment", "{2}{W}", "Enchantment", "If a creature an opponent controls would die, exile it instead.")
    private val quiet = Cards.invent("Dka03 Quiet Earth", "{1}{W}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")
    private val bear = Cards.invent("Dka03 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val vampire = Cards.invent("Dka03 Vampire", "{1}{B}", "Creature — Vampire", "", "2/1")
    private val peasant = Cards.invent("Dka03 Peasant", "{W}", "Creature — Human Peasant", "", "1/1")
    private val miller = Cards.invent("Dka03 Miller", "{1}{W}", "Creature — Human Peasant", "", "1/3")
    private val slay = Cards.invent("Dka03 Slay", "{0}", "Instant", "Destroy target creature.")
    private val scour = Cards.invent("Dka03 Scour", "{0}", "Instant", "Exile target card from a graveyard.")
    private val murmur = Cards.invent("Dka03 Murmur", "{0}", "Instant", "Draw a card.")
    private val likeness = Cards.invent("Dka03 Likeness", "{0}", "Instant", "Target creature you control becomes a copy of another target creature until end of turn.")

    /** The face up of the card [name], [owner]'s when given: 0 the front, 1 the back. */
    private fun Scenario.faceUp(name: String, owner: ScenarioPlayer? = null): Int? = state.obj(card(name, owner = owner, zone = Zone.Battlefield))?.face

    private fun Scenario.libraries() = players.forEach { it.library(*Array(8) { "Forest" }) }

    private fun Scenario.lives() = players.map { it.life }

    // ---- "If that artifact is put into a graveyard this way"

    /** Nothing is cast in turn 1, so in Bob's upkeep Alice's Runaway transforms; its new face's trigger asks for its target, or has taken the only one. */
    private fun Scenario.runawayTransforms() {
        advanceTo(TurnStep.Upkeep, turn = 2)
        allPass()
        assertEquals(1, faceUp(runaway))
    }

    // CR 608.2h: the controller of the destroyed artifact, not another opponent
    @Test
    fun renderDamagesTheDestroyedArtifactsController() = scenario(players = 3) {
        alice.battlefield(runaway)
        bob.battlefield(lantern)
        carol.battlefield(relic)
        runawayTransforms()
        targets(relic)
        allPass()
        may(true)
        resolveAll()
        expect {
            carol.graveyard has relic
            bob.battlefield has lantern
            lives() shouldBe listOf(20, 20, 17)
        }
    }

    // CR 603.3d: the target is chosen also when it is her own only artifact; CR 608.2d: as it resolves she may leave it
    @Test
    fun renderMayLeaveTheArtifact() = scenario {
        alice.battlefield(runaway, relic)
        runawayTransforms()
        assertEquals(1, state.stack.size)
        allPass()
        may(false)
        resolveAll()
        expect {
            alice.battlefield has relic
            lives() shouldBe listOf(20, 20)
        }
    }

    // CR 702.12b: an indestructible artifact isn't destroyed, so it isn't put into a graveyard this way
    @Test
    fun renderDealsNothingForAnIndestructibleArtifact() = scenario {
        alice.battlefield(runaway)
        bob.battlefield(idol)
        runawayTransforms()
        allPass()
        may(true)
        resolveAll()
        expect {
            bob.battlefield has idol
            lives() shouldBe listOf(20, 20)
        }
    }

    // CR 614.6: an artifact exiled instead was never put into a graveyard
    @Test
    fun renderDealsNothingForAnArtifactExiledInstead() {
        for ((enchantment, exiled) in listOf(quiet to true, "Plains" to false)) scenario {
            alice.battlefield(runaway)
            bob.battlefield(relic, enchantment)
            runawayTransforms()
            allPass()
            may(true)
            resolveAll()
            expect {
                if (exiled) bob.exile has relic else bob.graveyard has relic
                lives() shouldBe listOf(20, if (exiled) 20 else 17)
            }
        }
    }

    // CR 111.7: a token is put into the graveyard before it ceases to exist
    @Test
    fun renderDamagesATokensController() = scenario {
        alice.battlefield(runaway)
        bob.battlefield(minter)
        alice.passes()
        bob.activates(minter)
        allPass()
        assertEquals(1, tokens("Treasure Token").size)
        runawayTransforms()
        allPass()
        may(true)
        resolveAll()
        assertEquals(0, tokens("Treasure Token").size)
        expect { lives() shouldBe listOf(20, 17) }
    }

    // CR 614.6, 111.7: a token that is exiled instead of dying was never put into a graveyard; the same token dying was
    @Test
    fun renderDealsNothingForATokenExiledInstead() {
        for ((enchantment, exiled) in listOf(banishment to true, "Plains" to false)) scenario {
            alice.battlefield(runaway, enchantment)
            bob.battlefield(welder)
            alice.passes()
            bob.activates(welder)
            allPass()
            assertEquals(1, tokens("Thopter Token").size)
            runawayTransforms()
            allPass()
            may(true)
            resolveAll()
            assertEquals(0, tokens("Thopter Token").size)
            expect { lives() shouldBe listOf(20, if (exiled) 20 else 17) }
        }
    }

    // CR 608.2h: Bob controlled Alice's artifact: he is dealt the damage though the card is in her graveyard
    @Test
    fun renderDamagesTheLastControllerNotTheOwner() = scenario(players = 3) {
        alice.battlefield(runaway, relic)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(relic), duration = Duration.Indefinitely)
        runawayTransforms()
        allPass()
        may(true)
        resolveAll()
        expect {
            alice.graveyard has relic
            lives() shouldBe listOf(20, 17, 20)
        }
    }

    // CR 113.7a: the ability resolves, and the Render deals its damage, after it has left
    @Test
    fun renderDealsItsDamageWhenItIsGone() = scenario(players = 3) {
        alice.battlefield(runaway)
        bob.battlefield(lantern)
        bob.hand(slay)
        carol.battlefield(relic)
        runawayTransforms()
        targets(relic)
        bob.casts(slay, target = runaway)
        allPass()
        expect { alice.graveyard has runaway }
        allPass()
        may(true)
        resolveAll()
        expect {
            carol.graveyard has relic
            lives() shouldBe listOf(20, 20, 17)
        }
    }

    // ---- Non-Human Werewolves you control can't transform

    /** Alice has the Thicketwolf and a Drover, Bob a Drover; both transform in turn 2's upkeep, and Bob casts two spells in that turn. */
    private fun Scenario.twoPacks() {
        alice.battlefield(packleader, drover)
        bob.battlefield(drover)
        bob.hand(murmur, murmur, slay)
        libraries()
        expect {
            (card(drover, 0).power to card(drover, 1).power) shouldBe (3 to 2)
            packleader.power shouldBe 2
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        // a Human Werewolf may still transform
        assertEquals(1 to 1, faceUp(drover, alice) to faceUp(drover, bob))
        expect { (card(drover, 0).power to card(drover, 1).power) shouldBe (5 to 4) }
        advanceTo(TurnStep.PrecombatMain)
        repeat(2) {
            bob.casts(murmur)
            resolveAll()
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
    }

    // CR 101.2: her Werewolf stays a Werewolf, though its ability tells it to transform; Bob's turns back
    @Test
    fun thicketwolfHoldsOnlyItsControllersWerewolves() = scenario {
        twoPacks()
        resolveAll()
        assertEquals(1 to 0, faceUp(drover, alice) to faceUp(drover, bob))
    }

    // CR 611.3a: with the Thicketwolf gone before the abilities resolve, nothing keeps her Werewolf from transforming
    @Test
    fun thicketwolfGoneInResponseHoldsNothing() = scenario {
        twoPacks()
        alice.passes()
        bob.casts(slay, target = packleader)
        resolveAll()
        expect { alice.graveyard has packleader }
        assertEquals(0 to 0, faceUp(drover, alice) to faceUp(drover, bob))
    }

    // ---- Returned transformed at the next end step

    // CR 109.5, 603.7e: "your" is Bob, who controlled it as it died, though the card is Alice's
    @Test
    fun templarReturnsUnderItsLastControllersControl() = scenario(players = 3) {
        alice.battlefield(templar)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(templar), duration = Duration.Indefinitely)
        alice.hand(slay)
        alice.casts(slay, target = templar)
        resolveAll()
        expect { alice.graveyard has templar }
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals(1, faceUp(templar))
        expect {
            templar.controller shouldBe bob.id
            (templar.power to templar.toughness) shouldBe (2 to 1)
        }
    }

    // CR 513.2: dying in an end step, it waits for the next turn's
    @Test
    fun templarDyingInTheEndStepWaitsATurn() = scenario {
        alice.battlefield(templar)
        alice.hand(slay)
        libraries()
        advanceTo(TurnStep.End)
        alice.casts(slay, target = templar)
        resolveAll()
        assertTrue(state.turn.step == TurnStep.End && state.turn.number == 1)
        advanceTo(TurnStep.PostcombatMain, turn = 2)
        expect { alice.graveyard has templar }
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals(1, faceUp(templar))
    }

    // CR 603.7c, 400.7: gone from the graveyard, it isn't found
    @Test
    fun templarExiledFromTheGraveyardStaysThere() = scenario {
        alice.battlefield(templar)
        alice.hand(slay, scour)
        alice.casts(slay, target = templar)
        resolveAll()
        alice.casts(scour, target = templar)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        expect { alice.exile has templar }
    }

    // CR 712.11a: a card that isn't double-faced can't be put onto the battlefield transformed: the Bear that died as a copy stays in the graveyard
    @Test
    fun templarsSingleFacedCopyDoesntReturn() = scenario {
        alice.battlefield(bear, templar)
        alice.hand(likeness, slay)
        alice.casts(likeness, targets = listOf(bear, templar))
        resolveAll()
        alice.casts(slay, target = bear)
        resolveAll()
        advanceTo(TurnStep.End)
        assertEquals(1, state.stack.size)
        resolveAll()
        expect { alice.graveyard has bear }
    }

    // ---- Each opponent who casts a spell

    // CR 603.2, 102.3: the caster is dealt the damage, its controller's own spells do nothing; three players' one spell each isn't a player's two
    @Test
    fun magebaneHurtsEachOpponentWhoCasts() = scenario(players = 3) {
        alice.battlefield(mystic)
        backFaceUp(mystic)
        alice.hand(murmur)
        bob.hand(murmur)
        carol.hand(murmur, murmur, murmur)
        libraries()
        turn(number = 2, active = bob)
        bob.casts(murmur)
        resolveAll()
        expect { lives() shouldBe listOf(20, 18, 20) }
        bob.passes()
        carol.casts(murmur)
        resolveAll()
        bob.passes()
        carol.passes()
        alice.casts(murmur)
        resolveAll()
        expect { lives() shouldBe listOf(20, 18, 18) }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals(1, faceUp(mystic))
        advanceTo(TurnStep.PrecombatMain)
        repeat(2) {
            carol.casts(murmur)
            resolveAll()
        }
        expect { lives() shouldBe listOf(20, 18, 14) }
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        assertEquals(0, faceUp(mystic))
    }

    // ---- Sacrifice a Human, or else

    // CR 701.21a: only a Human she controls will do, and while she has one she is dealt nothing; without one the Tyrant is tapped and hurts her
    @Test
    fun tyrantTakesAHumanOrNineLife() = scenario {
        alice.battlefield(tempter, peasant, miller)
        bob.battlefield(miller)
        libraries()
        alice.activates(tempter, choosing = listOf(peasant))
        resolveAll()
        assertEquals(1, faceUp(tempter))
        expect { alice.graveyard has peasant }
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut(miller)
        expect {
            alice.graveyard has miller
            bob.battlefield has miller
            alice.life shouldBe 20
            tempter.tapped shouldBe false
        }
        advanceTo(TurnStep.Upkeep, turn = 5)
        playOut(miller)
        expect {
            bob.battlefield has miller
            (alice.life to bob.life) shouldBe (11 to 20)
            tempter.tapped shouldBe true
        }
    }

    // CR 608.2h, 609.3: a Tyrant that has died can't be tapped, but still deals its damage
    @Test
    fun tyrantDealsItsDamageWhenItIsGone() = scenario {
        alice.battlefield(tempter)
        backFaceUp(tempter)
        bob.hand(slay)
        libraries()
        advanceTo(TurnStep.Upkeep, turn = 3)
        alice.passes()
        bob.casts(slay, target = tempter)
        resolveAll()
        expect {
            alice.graveyard has tempter
            alice.life shouldBe 11
        }
    }

    // ---- Costs and limits of each face

    // CR 701.27c: what the front face's ability did stays; CR 602.5b: the back face's ability has its own once each turn
    @Test
    fun prisonerAndSlayerEachPumpOnceATurn() = scenario {
        alice.battlefield(prisoner, *Array(10) { "Forest" })
        libraries()
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.passes()
        alice.activates(prisoner)
        allPass()
        expect { (prisoner.power to prisoner.toughness) shouldBe (3 to 3) }
        resolveAll()
        assertEquals(1, faceUp(prisoner))
        expect { (prisoner.power to prisoner.toughness) shouldBe (4 to 4) }
        bob.passes()
        alice.activates(prisoner)
        resolveAll()
        expect { (prisoner.power to prisoner.toughness) shouldBe (8 to 8) }
        bob.passes()
        assertFails { alice.activates(prisoner) }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.activates(prisoner)
        resolveAll()
        expect { (prisoner.power to prisoner.toughness) shouldBe (6 to 6) }
    }

    // CR 302.6: only {T} is held back by summoning sickness: a Vampire that just came can be tapped for the cost
    @Test
    fun thrallTapsAVampireThatJustCame() = scenario {
        alice.battlefield(thrall, peasant)
        alice.battlefield(vampire, sick = true)
        alice.activates(thrall, choosing = listOf(vampire))
        resolveAll()
        assertEquals(1, faceUp(thrall))
        expect {
            vampire.tapped shouldBe true
            peasant.tapped shouldBe false
            (thrall.power to thrall.toughness) shouldBe (4 to 4)
        }
    }

    // CR 118.3: neither a tapped Vampire nor another player's pays
    @Test
    fun thrallNeedsAnUntappedVampireOfItsController() = scenario {
        alice.battlefield(thrall)
        alice.battlefield(vampire, tapped = true)
        bob.battlefield(vampire)
        assertFails { alice.activates(thrall) }
    }
}
