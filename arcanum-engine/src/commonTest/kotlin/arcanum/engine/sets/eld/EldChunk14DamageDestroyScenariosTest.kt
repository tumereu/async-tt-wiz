package arcanum.engine.sets.eld

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertFails

/** ELD chunk 14: damage to attacking or blocking creatures by a count, damage followed by a sacrifice, a non-Giant sweep, a three-mode destroy/exile spell, a counterspell Adventure, a token copy. */
class EldChunk14DamageDestroyScenariosTest {
    private val flank = Cards.invent("Flank Strike", "{W}", "Instant",
        "Flank Strike deals damage to target attacking or blocking creature equal to the number of creatures you control.")
    private val skirmish = Cards.invent("Goblin Skirmish", "{R}", "Instant",
        "Goblin Skirmish deals 4 damage to target creature or planeswalker. If a nonred permanent is dealt damage this way, you sacrifice a land.")
    private val redOgre = Cards.invent("Cinder Ogre", "{3}{R}", "Creature — Ogre", "", "5/5")
    private val sweep = Cards.inventFaces("Adventure",
        face("Cloud-Veiled Titan", "{5}{W}{W}", "Creature — Giant", "Vigilance", "7/7", null, null),
        face("Clear the Field", "{3}{W}{W}", "Sorcery — Adventure",
            "Destroy all non-Giant creatures. (Then exile this card. You may cast the creature later from exile.)", null, null, null))
    private val soil = Cards.invent("Return to Soil", "{1}{G}", "Instant", """
        Choose one —
        • Destroy target artifact.
        • Destroy target enchantment.
        • Exile target card from a graveyard.
    """.trimIndent())
    private val glare = Cards.inventFaces("Adventure",
        face("Lulling Sprite", "{U}{U}", "Creature — Faerie", "Flying", "2/1", null, null),
        face("Hushing Glare", "{2}{U}", "Instant — Adventure",
            "Counter target spell with mana value 3 or less. (Then exile this card. You may cast the creature later from exile.)", null, null, null))
    private val mop = Cards.invent("Wizard's Mop", "{2}", "Artifact Creature — Spirit",
        "Whenever you sacrifice another permanent, you may pay {3}. If you do, create a token that's a copy of this creature.", "2/1")
    private val altar = Cards.invent("Offering Altar", "{1}", "Artifact", "{T}, Sacrifice a creature: Draw a card.")

    /** Resolves everything; yes to a "may", the suggested mana payment, and the first option of each choice (a sole land, a sole creature). */
    private fun Scenario.go(vararg prefer: String) {
        var guard = 40
        while (guard-- > 0) {
            resolveAll()
            when (val d = pending) {
                is Decision.May -> answer(Answer.YesNo(true))
                is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
                is Decision.ChooseObjects -> {
                    val wanted = d.options.firstOrNull { o -> state.obj(o)?.let { nameOf(it) } in prefer } ?: d.options.take(d.min.coerceAtLeast(1)).firstOrNull()
                    answer(Answer.Objects(listOfNotNull(wanted)))
                }
                else -> return
            }
        }
    }

    // CR 120.3, 506.2: the count is of creatures you control as the spell resolves; a creature that isn't attacking can't be targeted
    @Test
    fun flankDamagesAnAttackerByTheNumberOfCreatures() = scenario {
        alice.battlefield("Plains", Plain.bear, Plain.elf)
        bob.battlefield(Plain.giant)
        alice.hand(flank)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        alice.casts(flank, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.zone shouldBe Zone.Graveyard }
    }

    // CR 508.1, 120.3: a blocking creature is a legal target too: two creatures deal 2 damage to the 2/2 blocker
    @Test
    fun flankDamagesABlocker() = scenario {
        alice.battlefield("Plains", Plain.ogre, Plain.elf)
        bob.battlefield(Plain.bear)
        alice.hand(flank)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.elf)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.bear to Plain.elf)
        alice.casts(flank, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.zone shouldBe Zone.Graveyard }
    }

    // CR 120.3, 608.2c: a nonred creature is dealt damage, so its damager's controller sacrifices a land
    @Test
    fun skirmishWithANonredTargetCostsALand() = scenario {
        alice.battlefield("Mountain", "Mountain")
        bob.battlefield(Plain.bear)
        alice.hand(skirmish)
        alice.casts(skirmish, target = Plain.bear)
        go("Mountain")
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            alice.battlefield.names.count { it == "Mountain" } shouldBe 1
        }
    }

    // CR 608.2c: a red permanent dealt damage leaves the condition false: no land is sacrificed
    @Test
    fun skirmishWithARedTargetCostsNothing() = scenario {
        alice.battlefield("Mountain", "Mountain")
        bob.battlefield(redOgre)
        alice.hand(skirmish)
        alice.casts(skirmish, target = redOgre)
        resolveAll()
        expect {
            redOgre.zone shouldBe Zone.Battlefield
            alice.battlefield.names.count { it == "Mountain" } shouldBe 2
        }
    }

    // CR 701.8, 205.3: every creature but Giants dies, in 3 players; the Adventure card goes to exile and can be cast later (CR 716.2)
    @Test
    fun sweepSparesGiants() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", Plain.bear)
        bob.battlefield(Plain.giant)
        carol.battlefield(Plain.ogre)
        alice.hand(sweep)
        alice.casts(sweep, way = CastWay(face = 1))
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Graveyard
            Plain.ogre.zone shouldBe Zone.Graveyard
            Plain.giant.zone shouldBe Zone.Battlefield
            sweep.zone shouldBe Zone.Exile
        }
    }

    // CR 700.2: the third mode exiles a card from any graveyard
    @Test
    fun soilExilesACardFromAGraveyard() = scenario {
        alice.battlefield("Forest", "Forest")
        bob.graveyard(Plain.bear)
        alice.hand(soil)
        alice.casts(soil, modes = listOf(2), target = Plain.bear)
        resolveAll()
        expect { Plain.bear.zone shouldBe Zone.Exile }
    }

    // CR 700.2: the first mode destroys an artifact
    @Test
    fun soilDestroysAnArtifact() = scenario {
        alice.battlefield("Forest", "Forest")
        bob.battlefield(Plain.idol)
        alice.hand(soil)
        alice.casts(soil, modes = listOf(0), target = Plain.idol)
        resolveAll()
        expect { Plain.idol.zone shouldBe Zone.Graveyard }
    }

    // CR 701.6, 202.3: a spell with mana value 3 is countered by the Adventure side (CR 716.2)
    @Test
    fun glareCountersASpellWithManaValueThree() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        bob.battlefield("Island", "Island", "Island")
        alice.hand(Plain.ogre)
        bob.hand(glare)
        alice.casts(Plain.ogre)
        alice.passes()
        bob.casts(glare, target = Plain.ogre, way = CastWay(face = 1))
        resolveAll()
        expect { Plain.ogre.zone shouldBe Zone.Graveyard }
    }

    // CR 202.3, 601.2c: a spell with mana value 4 isn't a legal target
    @Test
    fun glareCantTargetManaValueFour() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        bob.battlefield("Island", "Island", "Island")
        alice.hand(redOgre)
        bob.hand(glare)
        alice.casts(redOgre)
        alice.passes()
        assertFails { bob.casts(glare, target = redOgre, way = CastWay(face = 1)) }
    }

    // CR 707.2, 111.1, 608.2c: sacrificing another permanent lets the controller pay {3} for a token copy of the Mop
    @Test
    fun mopCopiesItselfWhenAnotherPermanentIsSacrificed() = scenario {
        alice.battlefield(mop, altar, Plain.bear, "Plains", "Plains", "Plains")
        alice.activates(altar, choosing = listOf(Plain.bear))
        go()
        expect { alice.battlefield.names.count { it == "Wizard's Mop" } shouldBe 2 }
    }
}
