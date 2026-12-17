package arcanum.engine.sets.eld

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.spm.modes
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** ELD chunk 12: affinity and a cast permission, Equipment (equip, haste, counters, a restricted equip, attaching on a second draw), protection, a scry land, a modal enters trigger. */
class EldChunk12AffinityEquipProtectionScryScenariosTest {
    private val weir = Cards.invent("Weir, Lurker of the Reeds", "{2}{U}", "Legendary Creature — Merfolk Wizard", """
        Affinity for artifacts (This spell costs {1} less to cast for each artifact you control.)
        When Weir enters, mill four cards.
        {T}: Choose target artifact card in your graveyard. You may cast that card this turn. (You still pay its costs. Timing rules still apply.)
    """.trimIndent(), "1/2")
    private val slipper = Cards.invent("Glass Slipper Charm", "{1}{R}", "Artifact — Equipment", """
        Equipped creature gets +1/+0 and has haste.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """.trimIndent())
    private val skewer = Cards.invent("Thorn Skewer", "{1}{B}", "Artifact — Equipment", """
        Equipped creature gets +2/+1.
        Whenever equipped creature deals combat damage to a creature, create a Food token. (It's an artifact with "{2}, {T}, Sacrifice this token: You gain 3 life.")
        Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
    """.trimIndent())
    private val mantle = Cards.invent("Tide Mantle", "{U}", "Artifact — Equipment", """
        Equipped creature gets +1/+2.
        Whenever you draw your second card each turn, attach this Equipment to target creature you control.
        Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
    """.trimIndent())
    private val twinStudy = Cards.invent("Twin Reed Study", "{1}{U}", "Sorcery", "Draw two cards.")
    private val lance = Cards.invent("Ironclaw Lance", "{B}{R}", "Artifact — Equipment", """
        Equipped creature gets +2/+2.
        Equip Knight {1}
        Equip {3}
    """.trimIndent())
    private val knight = Cards.invent("Dawnguard Knight", "{1}{W}", "Creature — Human Knight", "", "2/2")
    private val archon = Cards.invent("Archon of Mercy", "{3}{W}", "Creature — Archon", """
        Flying
        Protection from white (This creature can't be blocked, targeted, dealt damage, enchanted, or equipped by anything white.)
        Creatures can't attack you or planeswalkers you control unless their controller pays {1} for each of those creatures.
    """.trimIndent(), "3/2")
    private val smite = Cards.invent("Pale Smite", "{W}", "Instant", "Pale Smite deals 2 damage to target creature.")
    private val basilisk = Cards.invent("Stonecoil Basilisk", "{X}", "Artifact Creature — Snake", """
        Reach, trample, protection from multicolored
        This creature enters with X +1/+1 counters on it.
    """.trimIndent(), "0/0")
    private val gold = Cards.invent("Gilt-Edged Hound", "{R}{G}", "Creature — Hound", "", "2/2")
    private val castle = Cards.invent("Castle Marsh", null, "Land", """
        This land enters tapped unless you control an Island.
        {T}: Add {U}.
        {2}{U}{U}, {T}: Scry 2.
    """.trimIndent())
    private val prince = Cards.invent("Winsome Prince", "{1}{W}", "Creature — Human Noble", """
        When this creature enters, choose one —
        • Scry 2.
        • You gain 3 life.
        • Exile another target creature you own. Return it to the battlefield under your control at the beginning of the next end step.
    """.trimIndent(), "2/2")

    // CR 702.41a, 601.2f: two artifacts take {2} off, so the Island alone pays {U}; CR 701.17a: four cards milled
    @Test
    fun affinityTakesOneOffForEachArtifact() = scenario {
        alice.battlefield("Island", Plain.idol, Plain.golem)
        alice.hand(weir)
        alice.library("Forest", "Forest", "Forest", "Forest", "Swamp")
        alice.casts(weir)
        resolveAll()
        expect {
            alice.battlefield has weir
            alice.graveyard.size shouldBe 4
            "Island".tapped shouldBe true
        }
    }

    // CR 601.3a, 305.2: the artifact card may be cast from the graveyard this turn, paying its cost
    @Test
    fun weirLetsYouCastAnArtifactFromTheGraveyard() = scenario {
        alice.battlefield(weir, "Island", "Island")
        alice.graveyard(Plain.idol, Plain.bear)
        alice.activates(weir, target = Plain.idol)
        resolveAll()
        alice.casts(Plain.idol)
        resolveAll()
        expect { alice.battlefield has Plain.idol }
    }

    // CR 702.10 (haste), 702.6a (equip), 613.4c: +1/+0 and a summoning-sick creature can attack
    @Test
    fun slipperGivesHasteAndPlusOnePower() = scenario {
        alice.battlefield(slipper, "Mountain")
        alice.battlefield(Plain.bear, sick = true)
        alice.activates(slipper, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 3
            Plain.bear hasKeyword Keyword.Haste
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        expect { bob.life shouldBe 20 }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
    }

    // CR 120.2, 603.2: combat damage by the equipped creature to a creature makes one Food; +2/+1 shows in combat
    @Test
    fun skewerMakesFoodWhenTheEquippedCreatureHitsACreature() = scenario {
        alice.battlefield(skewer, "Swamp", "Swamp", "Swamp", Plain.bear)
        bob.battlefield(Plain.wall)
        alice.activates(skewer, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 4
            Plain.bear.toughness shouldBe 3
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.wall to Plain.bear)
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        expect {
            alice.battlefield.names.count { it?.startsWith("Food") == true } shouldBe 1
            Plain.wall.zone shouldBe Zone.Graveyard
        }
    }

    // CR 120.2: damage to a player is not damage to a creature: no Food
    @Test
    fun skewerMakesNoFoodWhenUnblocked() = scenario {
        alice.battlefield(skewer, "Swamp", "Swamp", "Swamp", Plain.bear)
        alice.activates(skewer, target = Plain.bear)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear)
        advanceTo(TurnStep.EndOfCombat)
        resolveAll()
        expect {
            bob.life shouldBe 16
            alice.battlefield.names.count { it?.startsWith("Food") == true } shouldBe 0
        }
    }

    // CR 121.2, 603.2c, 701.3b: the second card drawn this turn moves the Mantle (unattached) onto the creature; +1/+2
    @Test
    fun mantleAttachesOnTheSecondDraw() = scenario {
        alice.battlefield(mantle, Plain.bear, "Island", "Island")
        alice.hand(twinStudy)
        alice.library("Forest", "Forest", "Forest")
        alice.casts(twinStudy)
        playOut(Plain.bear)
        expect {
            Plain.bear.power shouldBe 3
            Plain.bear.toughness shouldBe 4
            alice.hand.size shouldBe 2
        }
    }

    // CR 702.6a, 702.6d: the cheaper equip offers only the Knight as a target
    @Test
    fun knightEquipOffersOnlyKnights() = scenario {
        alice.battlefield(lance, knight, Plain.bear, "Swamp")
        alice.activates(lance, ability = 0)
        val offered = decision<Decision.Targets>().options
        assertTrue(target(knight) in offered && target(Plain.bear) !in offered)
    }

    // CR 702.6a: Equip Knight {1} on the Knight, then the {3} equip moves it to any creature
    @Test
    fun lanceEquipsAKnightForOneOtherCreaturesForThree() = scenario {
        alice.battlefield(lance, knight, Plain.bear, "Swamp", "Swamp", "Swamp", "Swamp")
        alice.activates(lance, ability = 0, target = knight)
        resolveAll()
        expect {
            knight.power shouldBe 4
            "Swamp".tapped shouldBe true
            card("Swamp", 1).tapped shouldBe false
        }
        alice.activates(lance, ability = 1, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.power shouldBe 4
            knight.power shouldBe 2
        }
    }

    // CR 702.16b: a white spell can't target the Archon, a red one can
    @Test
    fun whiteSpellCantTargetTheArchon() = scenario {
        alice.hand(smite, Plain.shock)
        alice.battlefield("Plains", "Mountain")
        bob.battlefield(archon)
        assertFailsWith<IllegalArgumentException> { alice.casts(smite, target = archon) }
        alice.casts(Plain.shock, target = archon)
        resolveAll()
        expect { bob.graveyard has archon }
    }

    // CR 508.1h, 702.16b: with three players only attacking the Archon's controller costs {1}; protection from white also stops white blockers
    @Test
    fun archonTaxesAttacksAgainstItsControllerOnly() = scenario(players = 3) {
        alice.battlefield(Plain.bear, Plain.ogre, "Forest")
        bob.battlefield(archon)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.ogre, defender = "carol")
        expect { "Forest".tapped shouldBe false }
        advanceTo(TurnStep.EndOfCombat)
        expect { carol.life shouldBe 17 }
    }

    @Test
    fun archonCostIsPaidWhenAttackingItsController() = scenario(players = 3) {
        alice.battlefield(Plain.bear, "Forest")
        bob.battlefield(archon)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear, defender = "bob")
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        expect { "Forest".tapped shouldBe true }
    }

    // CR 702.16b: protection from multicolored stops a gold blocker; CR 614.1c: X counters
    @Test
    fun basiliskIgnoresGoldBlockers() = scenario {
        alice.battlefield(basilisk, counters = listOf(Plain.p1p1 to 3))
        bob.battlefield(gold, Plain.bear)
        expect { basilisk.power shouldBe 3 }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(basilisk)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(gold to basilisk) }
        bob.blocks(Plain.bear to basilisk)
    }

    // CR 614.1d: enters untapped with an Island, tapped without; CR 701.22a: scry 2 puts the chosen card on the bottom
    @Test
    fun castleEntersTappedWithoutAnIslandAndScries() = scenario {
        alice.hand(castle)
        alice.library("Forest", "Swamp", "Plains")
        alice.plays(castle)
        expect { castle.tapped shouldBe true }
    }

    @Test
    fun castleEntersUntappedWithAnIslandAndScries() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(castle)
        alice.library("Forest", "Swamp", "Plains")
        alice.plays(castle)
        expect { castle.tapped shouldBe false }
        alice.activates(castle, ability = 1)
        resolveAll()
        alice.chooses("Forest")
        expect { alice.library.names.last() shouldBe "Forest" }
    }

    // CR 700.2: the first mode scries 2
    @Test
    fun princeScries() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(prince)
        alice.library("Island", "Forest", "Swamp")
        alice.casts(prince)
        allPass()
        modes(0)
        resolveAll()
        alice.chooses("Island")
        expect { alice.library.names.last() shouldBe "Island" }
    }

    // CR 700.2, 119.1: the second mode gains 3 life
    @Test
    fun princeGainsLife() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.hand(prince)
        alice.casts(prince)
        allPass()
        modes(1)
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    // CR 400.7, 603.7: the third mode exiles another creature of hers and returns it as a new object at the next end step; it can't exile itself
    @Test
    fun princeFlickersAnotherCreature() = scenario {
        alice.battlefield("Plains", "Plains")
        alice.battlefield(Plain.bear, counters = listOf(Plain.p1p1 to 1))
        alice.hand(prince)
        alice.casts(prince)
        allPass()
        modes(2)
        playOut(Plain.bear)
        expect {
            alice.exile has Plain.bear
            alice.battlefield has prince
        }
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.battlefield has Plain.bear
            Plain.bear.power shouldBe 2
        }
    }
}
