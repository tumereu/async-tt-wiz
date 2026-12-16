package arcanum.engine.sets.thb

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertTrue

/** Chunk 9b of THB: an artifact keeping a creature tapped for as long as it stays tapped itself, a creature that doesn't untap while you
 * control a Reflection, and a creature drawing for each of your Auras that were on a creature that died. */
class ThbChunk09bEffectsScenariosTest {
    private val harp = Cards.invent("Thb Spellbinding Harp", "{3}", "Artifact", """
        You may choose not to untap this artifact during your untap step.
        {X}, {T}: Tap target creature with power X or less. It doesn't untap during its controller's untap step for as long as this artifact remains tapped.
    """.trimIndent())
    private val eralios = Cards.invent("Eralios, Spellbound", "{2}{U}", "Legendary Creature — Human", """
        Eralios enters tapped.
        Eralios doesn't untap during your untap step if you control a Reflection.
        When Eralios enters, create a 3/2 blue Reflection creature token.
    """.trimIndent(), "2/3")
    private val eidolon = Cards.invent("Thb Spiteful Eidolon", "{B}", "Enchantment Creature — Spirit", """
        Lifelink
        Whenever an enchanted creature dies, draw a card for each Aura you controlled that was attached to it.
    """.trimIndent(), "1/2")

    private val ogre = Cards.invent("Thb Chunk09b Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val bear = Cards.invent("Thb Chunk09b Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val might = Cards.invent("Thb Chunk09b Might", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+0.
    """.trimIndent())
    private val grace = Cards.invent("Thb Chunk09b Grace", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +0/+1.
    """.trimIndent())
    private val ward = Cards.invent("Thb Chunk09b Ward", "{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +0/+2.
    """.trimIndent())
    private val murder = Cards.invent("Thb Chunk09b Murder", "{B}", "Instant", "Destroy target creature.")

    private fun Scenario.libraries() {
        alice.library("Island", "Island", "Island", "Island", "Island")
        bob.library("Island", "Island", "Island", "Island", "Island")
    }

    private fun Scenario.pay() {
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    /** Players pass until the untap step's choice of permanents not to untap is open in turn [turn]. */
    private fun Scenario.toUntapChoice(turn: Int) {
        var guard = 200
        while (pending == null && guard-- > 0) if (state.priority.holder == null) declareNone() else passPriority()
        assertTrue(pending is Decision.ChooseObjects && state.turn.number == turn && state.turn.step == TurnStep.Untap, "asked $pending")
    }

    private fun Scenario.harpTapsOgre() {
        alice.battlefield(harp, "Island", "Island", "Island")
        bob.battlefield(ogre)
        libraries()
        alice.activates(harp, target = ogre, x = 3)
        pay()
        resolveAll()
        expect { ogre.tapped shouldBe true }
    }

    // CR 611.2b: the Ogre doesn't untap in Bob's untap step while the Harp stays tapped; CR 502.3: Alice chooses not to untap the Harp, so
    // the Ogre stays tapped through Bob's next untap step too
    @Test
    fun harpKeptTappedKeepsTheCreatureTapped() = scenario {
        harpTapsOgre()
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { ogre.tapped shouldBe true }
        toUntapChoice(3)
        alice.chooses(harp)
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect {
            harp.tapped shouldBe true
            ogre.tapped shouldBe true
        }
    }

    // CR 611.2b: once the Harp untaps, the effect has ended for good: the Ogre untaps in Bob's next untap step
    @Test
    fun harpUntappedLetsTheCreatureUntap() = scenario {
        harpTapsOgre()
        toUntapChoice(3)
        answer(Answer.Objects(emptyList()))
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect {
            harp.tapped shouldBe false
            ogre.tapped shouldBe false
        }
    }

    // CR 614.1c (enters tapped); CR 502.3: while Alice controls the Reflection token it made, Eralios stays tapped in her untap step
    @Test
    fun eraliosStaysTappedWithAReflection() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(eralios)
        libraries()
        alice.casts(eralios)
        pay()
        resolveAll()
        expect {
            eralios.tapped shouldBe true
            "Reflection Token".power shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { eralios.tapped shouldBe true }
    }

    // CR 502.3: without a Reflection, Eralios untaps as usual
    @Test
    fun eraliosUntapsWithoutAReflection() = scenario {
        alice.battlefield(eralios, tapped = true)
        libraries()
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { eralios.tapped shouldBe false }
    }

    // CR 603.10a (the creature as it last existed, enchanted), CR 704.5m + 608.2h (the Auras are in the graveyard by then: counted as they
    // last existed): Alice's two Auras on Bob's Ogre count, Bob's own Aura on it doesn't; a third player's turn order plays no part
    @Test
    fun eidolonDrawsForEachOfYourAurasOnTheCreatureThatDied() = scenario(players = 3) {
        alice.battlefield(eidolon, might, grace, "Swamp")
        bob.battlefield(ogre, ward)
        attach(might, ogre)
        attach(grace, ogre)
        attach(ward, ogre)
        alice.hand(murder)
        libraries()
        carol.library("Island", "Island")
        alice.casts(murder, target = ogre)
        pay()
        playOut()
        expect {
            ogre.zone shouldBe arcanum.api.Zone.Graveyard
            might.zone shouldBe arcanum.api.Zone.Graveyard
            alice.hand.size shouldBe 2
            bob.hand.size shouldBe 0
        }
    }

    // CR 603.2: only an enchanted creature dying triggers it; one with no Aura draws nothing
    @Test
    fun eidolonIgnoresAnUnenchantedCreature() = scenario(players = 3) {
        alice.battlefield(eidolon, "Swamp")
        bob.battlefield(bear)
        alice.hand(murder)
        libraries()
        carol.library("Island", "Island")
        alice.casts(murder, target = bear)
        pay()
        playOut()
        expect {
            bear.zone shouldBe arcanum.api.Zone.Graveyard
            alice.hand.size shouldBe 0
        }
    }
}
