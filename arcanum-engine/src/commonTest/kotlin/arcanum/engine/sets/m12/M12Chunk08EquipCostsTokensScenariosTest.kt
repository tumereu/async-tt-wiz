package arcanum.engine.sets.m12

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * Magic 2012 chunk 08 in play: everything but one Equipment destroyed (Worldslayer), a Goblin of any card type as a cost (Goblin Grenade), a creature
 * that taxes what targets it and keeps a permanent tapped (Frost Titan) and a land sacrificed for an artifact card (Buried Ruin).
 */
class M12Chunk08EquipCostsTokensScenariosTest {
    private val blade = Cards.invent("Blade of Last Days", "{5}", "Artifact — Equipment", """
        Whenever equipped creature deals combat damage to a player, destroy all permanents other than this Equipment.
        Equip {5} ({5}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val petard = Cards.invent("Goblin Petard", "{R}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice a Goblin.
        Goblin Petard deals 5 damage to any target.
    """)
    private val colossus = Cards.invent("Glacial Colossus", "{4}{U}{U}", "Creature — Giant", """
        Whenever this creature becomes the target of a spell or ability an opponent controls, counter that spell or ability unless its controller pays {2}.
        Whenever this creature enters or attacks, tap target permanent. It doesn't untap during its controller's next untap step.
    """, "6/6")
    private val vault = Cards.invent("Sunken Vault", null, "Land", """
        {T}: Add {C}.
        {2}, {T}, Sacrifice this land: Return target artifact card from your graveyard to your hand.
    """)
    private val grazer = Cards.invent("Tarnfield Grazer", "{2}{G}", "Creature — Ox", "", "3/3")
    private val tinker = Cards.invent("Tarnfield Tinker", "{R}", "Creature — Goblin", "", "1/1")
    private val totem = Cards.invent("Tarnfield Goblin Totem", "{2}", "Kindred Artifact — Goblin", "")
    private val relic = Cards.invent("Tarnfield Relic", "{3}", "Artifact", "Indestructible")
    private val verdict = Cards.invent("Tarnfield Verdict", "{0}", "Instant", "Destroy target creature.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }

    // ---- Blade of Last Days (Worldslayer)

    // CR 701.8a, 702.12b, 301.5c: lands, every player's permanents and the equipped creature; the Equipment stays, attached to nothing
    @Test
    fun bladeDestroysEverythingButItself() = scenario(players = 3) {
        alice.battlefield(blade, grazer, "Plains")
        attach(blade, grazer)
        bob.battlefield("Island", relic)
        carol.battlefield("Swamp", tinker)
        hits(grazer)
        expect {
            bob.life shouldBe 17
            alice.battlefield.names shouldBe listOf(blade)
            bob.battlefield.names shouldBe listOf(relic)
            carol.battlefield.size shouldBe 0
            alice.graveyard has grazer
            alice.graveyard has "Plains"
            carol.graveyard has tinker
        }
        assertEquals(null, state.objOrThrow(card(blade)).attachedTo)
    }

    // ---- Goblin Petard (Goblin Grenade)

    // CR 601.2b, 601.2h, 205.3m: "a Goblin" is a permanent with that subtype, here a creature and an artifact that isn't one
    @Test
    fun petardTakesAnyGoblinPermanent() {
        for (goblin in listOf(tinker, totem)) scenario {
            alice.battlefield(tinker, totem, grazer, "Mountain")
            alice.hand(petard)
            alice.casts(petard, target = "bob", choosing = listOf(goblin))
            expect { alice.graveyard.names shouldBe listOf(goblin) }
            playOut()
            expect { bob.life shouldBe 15 }
        }
    }

    // CR 601.2h, 701.21a: no Goblin of your own, no spell
    @Test
    fun petardNeedsAGoblinOfYourOwn() = scenario {
        alice.battlefield(grazer, "Mountain")
        alice.hand(petard)
        bob.battlefield(tinker)
        assertFails { alice.casts(petard, target = "bob") }
    }

    // ---- Glacial Colossus (Frost Titan)

    // CR 603.2e, 118.12a: the spell's controller pays {2} or it is countered
    @Test
    fun colossusCountersWhatIsntPaidFor() {
        for (paid in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(colossus)
            carol.battlefield("Island", "Island")
            carol.hand(verdict)
            turn(number = 3, active = carol)
            carol.casts(verdict, target = colossus)
            playOut(may = paid)
            expect {
                colossus.zone shouldBe if (paid) Zone.Graveyard else Zone.Battlefield
                carol.graveyard has verdict
                "Island".tapped shouldBe paid
            }
        }
    }

    // CR 603.2, 502.3, 611.2c: it triggers as it enters and as it attacks; each permanent misses its own controller's next untap step only
    @Test
    fun colossusKeepsAPermanentTappedEachTime() = scenario(players = 3) {
        for (p in listOf(alice, bob, carol)) p.library(*lands("Plains", 8))
        alice.battlefield(*lands("Island", 6))
        alice.hand(colossus)
        bob.battlefield("Forest")
        carol.battlefield("Swamp")
        alice.casts(colossus)
        playOut("Forest")
        expect { "Forest".tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { "Forest".tapped shouldBe true }
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        alice.attacks(colossus, defender = "bob")
        playOut("Swamp")
        expect { "Swamp".tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 5)
        expect {
            bob.life shouldBe 14
            "Forest".tapped shouldBe false
        }
        advanceTo(TurnStep.Upkeep, turn = 6)
        expect { "Swamp".tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 9)
        expect { "Swamp".tapped shouldBe false }
    }

    // ---- Sunken Vault (Buried Ruin)

    // CR 602.2b, 601.2h: the land is tapped and sacrificed for the ability, so its own mana can't pay for it
    @Test
    fun vaultIsSacrificedForAnArtifactCard() {
        for (plains in listOf(1, 2)) scenario {
            alice.battlefield(vault, *lands("Plains", plains))
            alice.graveyard(relic, grazer)
            alice.activates(vault, ability = 1, target = relic)
            if (plains == 1) {
                // the payment stays open: only the Plains is offered, and it isn't enough
                val payment = decision<Decision.ManaPayment>()
                assertEquals(1, payment.options.size)
                assertTrue(payment.suggestion.isEmpty())
                return@scenario
            }
            expect { alice.graveyard has vault }
            playOut()
            expect {
                alice.hand.names shouldBe listOf(relic)
                alice.graveyard has grazer
            }
        }
    }
}
