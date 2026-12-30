package arcanum.engine.sets.frf

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/** FRF fixes: where a resolving Adventure or Omen goes beside other replacement effects, and the words each replacement effect is asked with. */
class FrfFixesScenariosTest {
    private val abbess = Cards.invent("Frffix Abbess", "{0}", "Creature — Human Monk",
        "{0}: The next time you cast an instant or sorcery spell from your hand this turn, put that card into your hand instead of into your graveyard as it resolves.", "2/2")
    private val pilgrim = Cards.inventFaces("Adventure",
        face("Frffix Pilgrim", "{0}", "Creature — Human Cleric", "", "2/3", null, null),
        face("Pilgrim's Frffix Errand", "{0}", "Sorcery — Adventure", "You gain 2 life. (Then exile this card. You may cast the creature later from exile.)", null, null, null))
    private val wyrm = Cards.inventFaces("Omen",
        face("Frffix Wyrm", "{0}", "Creature — Dragon", "", "4/4", null, null),
        face("Wyrm's Frffix Coil", "{0}", "Sorcery — Omen", "You gain 3 life. (Then shuffle this card into its owner's library.)", null, null, null))
    private val returning = Cards.inventFaces("Adventure",
        face("Frffix Revenant", "{0}", "Creature — Spirit", "Flashback {0}", "1/1", null, null),
        face("Revenant's Frffix Call", "{0}", "Sorcery — Adventure", "You gain 1 life. (Then exile this card. You may cast the creature later from exile.)", null, null, null))
    private val foretold = Cards.inventFaces("Omen",
        face("Frffix Prophet", "{0}", "Creature — Spirit", "Flashback {0}", "1/1", null, null),
        face("Prophet's Frffix Sign", "{0}", "Sorcery — Omen", "You gain 1 life. (Then shuffle this card into its owner's library.)", null, null, null))
    private val doubling = Cards.invent("Frffix Doubling", "{0}", "Sorcery",
        "Damage can't be prevented this turn. If a source you control would deal damage this turn, it deals double that damage instead.")
    private val brand = Cards.invent("Frffix Brand", "{0}", "Artifact",
        "{X}, {T}: If a source you control would deal noncombat damage to a permanent or player this turn, it deals that much damage plus X instead.")
    private val jolt = Cards.invent("Frffix Jolt", "{0}", "Instant", "Frffix Jolt deals 1 damage to any target.")
    private val mend = Cards.invent("Frffix Mend", "{0}", "Instant", "Regenerate target creature.")
    private val pyre = Cards.invent("Frffix Pyre", "{0}", "Sorcery", "If a creature would die this turn, exile it instead.")
    private val fell = Cards.invent("Frffix Fell", "{0}", "Instant", "Destroy target creature.")

    private val otherFace = CastWay(face = 1)

    /** Answers the open choice among replacement effects with the one that reads [text]; the choice's texts are [texts]. */
    private fun Scenario.applies(text: String, vararg texts: String) {
        val choice = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, choice.player)
        assertEquals(texts.toSet(), choice.options.map { it.text }.toSet())
        answer(Answer.Replacement(choice.options.single { it.text == text }.index))
        playOut()
    }

    private val toHand = "Put it into its owner's hand instead"
    private val toExile = "Exile it. You may cast it later from exile."
    private val toLibrary = "Shuffle it into its owner's library"

    // ---- Adventures and Omens beside another replacement (CR 616.1e)

    // CR 616.1e, 716.3d: the Adventure's own exile and "put that card into your hand instead" both replace its going to the graveyard: its
    // controller chooses. Exiled, it can be cast from there, not as an Adventure; in the hand it is a card like any other
    @Test
    fun adventureOrBackToHand() {
        for (exiled in listOf(true, false)) scenario {
            alice.battlefield(abbess)
            alice.hand(pilgrim)
            alice.activates(abbess)
            playOut()
            alice.casts(pilgrim, way = otherFace)
            playOut()
            applies(if (exiled) toExile else toHand, toExile, toHand)
            expect {
                alice.life shouldBe 22
                pilgrim.zone shouldBe if (exiled) Zone.Exile else Zone.Hand
            }
            alice.casts(pilgrim)
            playOut()
            expect { alice.battlefield has pilgrim }
        }
    }

    // CR 616.1e, 721.3d, 701.24a: the same for an Omen: into the library, or into the hand
    @Test
    fun omenOrBackToHand() {
        for (shuffled in listOf(true, false)) scenario {
            alice.battlefield(abbess)
            alice.hand(wyrm)
            alice.library("Island")
            alice.activates(abbess)
            playOut()
            alice.casts(wyrm, way = otherFace)
            playOut()
            applies(if (shuffled) toLibrary else toHand, toLibrary, toHand)
            expect {
                alice.life shouldBe 23
                wyrm.zone shouldBe if (shuffled) Zone.Library else Zone.Hand
                alice.library.size shouldBe if (shuffled) 2 else 1
            }
        }
    }

    // CR 716.3d, 721.3d: with nothing else that applies nothing is asked
    @Test
    fun aloneTheyGoWhereTheirRulesSay() = scenario {
        alice.hand(pilgrim, wyrm)
        alice.casts(pilgrim, way = otherFace)
        playOut()
        alice.casts(wyrm, way = otherFace)
        playOut()
        expect {
            alice.exile has pilgrim
            alice.library has wyrm
        }
        assertEquals(listOf<String?>(pilgrim), castable())
    }

    // CR 616.1e, 702.34a, 716.3d: cast with flashback the card is exiled either way, but only the Adventure's own exile lets it be cast later
    @Test
    fun anAdventureCastWithFlashback() {
        for (adventure in listOf(true, false)) scenario {
            alice.graveyard(returning)
            alice.casts(returning, way = otherFace)
            playOut()
            applies(if (adventure) toExile else "Exile it instead", toExile, "Exile it instead")
            expect { alice.exile has returning }
            assertEquals(if (adventure) listOf<String?>(returning) else emptyList(), castable())
        }
    }

    // CR 616.1e, f, 702.34a, 721.3d: an Omen cast with flashback is exiled whichever applies first: shuffled into the library first, flashback's
    // exile then replaces that as well
    @Test
    fun anOmenCastWithFlashbackIsExiled() {
        for (first in listOf(toLibrary, "Exile it instead")) scenario {
            alice.graveyard(foretold)
            alice.library("Island", "Island")
            alice.casts(foretold, way = otherFace)
            playOut()
            applies(first, toLibrary, "Exile it instead")
            expect {
                alice.exile has foretold
                alice.library.size shouldBe 2
            }
        }
    }

    // ---- The words of a choice among replacement effects

    // CR 616.1e: effects a spell and an ability made as they resolved are asked about in their cards' words. 1 damage doubled then plus 1 is 3;
    // plus 1 then doubled is 4
    @Test
    fun effectsMadeAsTheyResolvedSayWhatTheirCardsSay() {
        val double = "If a source you control would deal damage this turn, it deals double that damage instead."
        val more = "If a source you control would deal noncombat damage to a permanent or player this turn, it deals that much damage plus X instead."
        for ((first, life) in listOf(double to 17, more to 16)) scenario {
            alice.battlefield(brand, "Mountain")
            alice.hand(doubling, jolt)
            alice.casts(doubling)
            playOut()
            alice.activates(brand, x = 1)
            playOut()
            alice.casts(jolt, target = "bob")
            playOut()
            val choice = decision<Decision.ChooseReplacement>()
            assertEquals(setOf<String?>(double, more), choice.options.map { it.text }.toSet())
            answer(Answer.Replacement(choice.options.single { it.text == first }.index))
            playOut()
            expect { bob.life shouldBe life }
        }
    }

    // CR 616.1e, 701.19a: a regeneration shield beside "exile it instead": each in plain words
    @Test
    fun regenerationSaysSo() = scenario {
        alice.battlefield(Plain.bear)
        alice.hand(mend, pyre, fell)
        alice.casts(pyre)
        playOut()
        alice.casts(mend, target = Plain.bear)
        playOut()
        alice.casts(fell, target = Plain.bear)
        playOut()
        val regenerate = "Regenerate it: tap it, remove all damage from it and remove it from combat"
        applies(regenerate, regenerate, "Exile it instead")
        expect { alice.battlefield has Plain.bear }
    }
}
