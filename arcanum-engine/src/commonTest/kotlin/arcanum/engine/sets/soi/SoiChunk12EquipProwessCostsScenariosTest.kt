package arcanum.engine.sets.soi

import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.soi.Soi.damp
import arcanum.engine.sets.soi.Soi.dirge
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Shadows over Innistrad chunk 12 in play: Equipment that watches its creature, an equip cost of a discard, mana from a sacrificed
 * enchantment, and additional costs that use up what the spell itself needs.
 */
class SoiChunk12EquipProwessCostsScenariosTest {
    private val effigy = Cards.inventFaces("Transform",
        face("Gleaner's Effigy", "{3}", "Artifact Creature — Scarecrow",
            "When this creature dies, return it to the battlefield transformed under your control.", "2/2", null, null),
        face("Salvaged Bill-Hook", null, "Artifact — Equipment", """
            Equipped creature gets +1/+1.
            As long as equipped creature is a Human, it has menace. (It can't be blocked except by two or more creatures.)
            Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
        """.trimIndent(), null, null, null))
    private val mantle = Cards.invent("Restless Mantle", "{3}", "Artifact — Equipment", """
        Equipped creature has vigilance, trample, and haste.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val maul = Cards.invent("Strangler's Maul", "{4}", "Artifact — Equipment", """
        Equipped creature gets +2/+2.
        Equip—Discard a card.
    """)
    private val bequest = Cards.inventFaces("Transform",
        face("Dusty Bequest", "{1}", "Artifact — Equipment", """
            Equipped creature gets +1/+1.
            When equipped creature transforms, transform this Equipment.
            Equip {1}
        """.trimIndent(), null, null, null),
        face("Cinderjaw Falchion", null, "Artifact — Equipment", "Equipped creature gets +3/+3 and has first strike.\nEquip {3}", null, null, null))
    private val tiller = Cards.inventFaces("Transform",
        face("Mooncalled Tiller", "{1}{G}", "Creature — Human Werewolf", "{1}: Transform this creature.", "2/2", null, null),
        face("Moonmad Tiller", null, "Creature — Werewolf", "{1}: Transform this creature.", "4/4", null, "G"))
    private val sliver = Cards.invent("Sliver of Cracked Mirror", "{1}", "Artifact — Equipment", """
        Equipped creature gets +1/+0.
        Whenever equipped creature attacks, you may mill two cards.
        Equip {1} ({1}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val latchkey = Cards.invent("Boneyard Latchkey", "{1}", "Artifact — Equipment", """
        Equipped creature has skulk. (It can't be blocked by creatures with greater power.)
        Whenever equipped creature deals combat damage to a player, you may draw a card. If you do, discard a card.
        Equip {2}
    """)
    private val cuirass = Cards.invent("Wardbreaker Cuirass", "{3}", "Artifact — Equipment", """
        Equipped creature gets +4/+2.
        Whenever equipped creature dies, if it was a Human, create a 1/1 white Spirit creature token with flying.
        Equip {3}
    """)
    private val thurible = Cards.invent("Steadfast Thurible", "{2}", "Artifact — Equipment", """
        Equipped creature gets +1/+1 and has vigilance.
        As long as equipped creature is a Human, it gets an additional +1/+0.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val urn = Cards.invent("Urn of Eruption", "{1}{R}", "Enchantment", "{1}{R}, Sacrifice this enchantment: Add {R}{R}{R}{R}.")
    private val moorland = Cards.invent("Crooked Moorland", null, "Land", """
        {T}: Add {C}.
        {2}, {T}, Sacrifice this land: Search your library for a basic land card, put it onto the battlefield tapped, then shuffle.
    """)
    private val expulsion = Cards.invent("Seraphic Expulsion", "{2}{W}", "Sorcery", """
        As an additional cost to cast this spell, sacrifice a permanent.
        Exile target artifact, creature, or enchantment.
    """)
    private val hatchet = Cards.invent("Thunder Hatchet", "{R}", "Instant", """
        As an additional cost to cast this spell, discard a card or pay {5}.
        Thunder Hatchet deals 5 damage to target creature.
    """)
    private val bargain = Cards.invent("Pitiless Bargain", "{2}{B}", "Instant", """
        As an additional cost to cast this spell, sacrifice a creature or land.
        Draw two cards.
    """)
    private val whisper = Cards.invent("Nagging Whisper", "{1}{R}", "Sorcery", """
        As an additional cost to cast this spell, discard a card.
        Draw two cards.
    """)
    private val cleansing = Cards.invent("Peat Cleansing", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.faceOf(name: String): Int? = state.obj(card(name))?.face
    private fun Scenario.canCast(player: ScenarioPlayer, name: String): Boolean =
        Engine.options(state, player.id).any { it is Input.Cast && it.card == card(name) }
    private fun Scenario.activations(player: ScenarioPlayer, name: String): Int =
        Engine.options(state, player.id).count { it is Input.Activate && it.source == card(name) }

    // CR 110.2a, 603.10a: whoever controlled the creature as it died gets the Equipment, not its owner; its face up is the back
    @Test
    fun theEffigyReturnsToTheControllerItDiedUnder() = scenario(players = 3) {
        alice.battlefield(*lands("Plains", 4))
        alice.hand(cleansing)
        bob.battlefield(effigy)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(effigy), duration = Duration.Indefinitely)
        alice.casts(cleansing)
        playOut()
        expect {
            effigy.zone shouldBe Zone.Battlefield
            effigy.controller shouldBe carol.id
            faceOf(effigy) shouldBe 1
        }
    }

    // CR 611.3a, 702.111b: menace only while a Human holds it
    @Test
    fun theBillHookGivesOnlyAHumanMenace() = scenario {
        alice.battlefield(effigy, drudge, hauler, "Swamp", "Swamp")
        backFaceUp(effigy)
        attach(effigy, drudge)
        expect {
            drudge.power shouldBe 3
            drudge lacksKeyword Keyword.Menace.kind
        }
        alice.activates(effigy, target = hauler)
        playOut(hauler)
        expect {
            drudge.power shouldBe 2
            hauler.power shouldBe 3
            hauler.toughness shouldBe 4
            hauler hasKeyword Keyword.Menace.kind
        }
    }

    // CR 702.10b, 702.20b, 702.19b: the creature that came this turn attacks, stays untapped, and tramples over its blocker
    @Test
    fun theMantleLetsAFreshCreatureAttack() = scenario {
        alice.battlefield(mantle, "Swamp")
        alice.battlefield(drudge, sick = true)
        bob.battlefield(Soi.fenHeron)
        alice.activates(mantle, target = drudge)
        playOut(drudge)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Soi.fenHeron to drudge)
        while (pending !is Decision.Divide) passPriority()
        divideAsSuggested()
        expect {
            drudge.tapped shouldBe false
            bob.graveyard has Soi.fenHeron
            bob.life shouldBe 19
        }
    }

    // CR 602.1a, 118.3, 702.6a: each equip takes a card, and with an empty hand there is no equipping
    @Test
    fun theMaulIsEquippedForACard() = scenario {
        alice.battlefield(maul, drudge, hauler)
        alice.hand(lantern)
        assertTrue(activations(alice, maul) > 0)
        alice.activates(maul, target = hauler)
        playOut(hauler, lantern)
        expect {
            alice.graveyard has lantern
            hauler.power shouldBe 4
            hauler.toughness shouldBe 5
        }
        assertEquals(0, activations(alice, maul))
    }

    // CR 701.27a: the first change turns the Equipment too; its back face has no such trigger, so the change back leaves it
    @Test
    fun theBequestStaysABladeWhenItsCreatureTurnsBack() = scenario {
        alice.battlefield(bequest, tiller, "Forest", "Forest")
        attach(bequest, tiller)
        expect { tiller.power shouldBe 3 }
        alice.activates(tiller)
        playOut()
        expect {
            faceOf(tiller) shouldBe 1
            faceOf(bequest) shouldBe 1
            tiller.power shouldBe 7
            tiller hasKeyword Keyword.FirstStrike.kind
        }
        alice.activates(tiller)
        playOut()
        expect {
            faceOf(tiller) shouldBe 0
            faceOf(bequest) shouldBe 1
            tiller.power shouldBe 5
        }
    }

    // CR 508.1m, 603.5: the mill is optional, and is the Equipment's controller's
    @Test
    fun theSliverMillsWhenWanted() = scenario {
        alice.battlefield(sliver, drudge)
        attach(sliver, drudge)
        alice.library(lantern, damp, "Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge)
        playOut(may = true)
        expect {
            drudge.power shouldBe 3
            alice.graveyard has lantern
            alice.graveyard has damp
            alice.library has "Swamp"
        }
    }

    // CR 603.5
    @Test
    fun theSliverMillsNothingWhenDeclined() = scenario {
        alice.battlefield(sliver, drudge)
        attach(sliver, drudge)
        alice.library(lantern, damp, "Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge)
        playOut(may = false)
        expect {
            alice.graveyard.isEmpty()
            alice.library has lantern
        }
    }

    // CR 702.118b: only a creature with greater power can't block it
    @Test
    fun theLatchkeySlipsPastGreaterPower() = scenario {
        val brute = Cards.invent("Hulking Oxen", "{4}", "Creature — Ox", "", "4/4")
        alice.battlefield(latchkey, drudge)
        attach(latchkey, drudge)
        bob.battlefield(brute, hauler)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(hauler to drudge)
        expect { alice.battlefield has drudge }
    }

    // CR 702.118b
    @Test
    fun aStrongerCreatureCantBlockTheLatchkeysBearer() = scenario {
        val brute = Cards.invent("Hulking Oxen", "{4}", "Creature — Ox", "", "4/4")
        alice.battlefield(latchkey, drudge)
        attach(latchkey, drudge)
        bob.battlefield(brute, hauler)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(brute to drudge) }
    }

    // CR 510.2, 608.2c: the card drawn may be the one discarded
    @Test
    fun theLatchkeyDrawsAndDiscards() = scenario {
        alice.battlefield(latchkey, drudge)
        attach(latchkey, drudge)
        alice.hand(damp)
        alice.library(lantern, "Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(drudge)
        while (state.stack.isEmpty()) passPriority()
        playOut(lantern)
        expect {
            bob.life shouldBe 18
            alice.graveyard has lantern
            alice.hand has damp
            alice.library has "Swamp"
        }
    }

    // CR 603.10a, 109.5: the creature is Bob's by now, but "you" is the Equipment's controller
    @Test
    fun theCuirassMakesASpiritForItsOwnController() = scenario(players = 3) {
        alice.battlefield(cuirass, hauler)
        attach(cuirass, hauler)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(hauler), duration = Duration.Indefinitely)
        alice.battlefield(*lands("Plains", 4))
        alice.hand(cleansing)
        expect {
            hauler.power shouldBe 6
            hauler.toughness shouldBe 5
        }
        alice.casts(cleansing)
        playOut()
        val spirit = tokens("Spirit Token").single()
        assertEquals(alice.id, view()[spirit]?.controller)
        expect { cuirass.zone shouldBe Zone.Battlefield }
    }

    // CR 603.4: not a Human, no trigger
    @Test
    fun theCuirassMakesNothingForAZombie() = scenario {
        alice.battlefield(cuirass, drudge, *lands("Plains", 4))
        attach(cuirass, drudge)
        alice.hand(cleansing)
        alice.casts(cleansing)
        playOut()
        assertEquals(emptyList(), tokens("Spirit Token"))
        expect { alice.graveyard has drudge }
    }

    // CR 613.4c, 611.3a: +2/+1 on a Human, +1/+1 on another creature
    @Test
    fun theThuribleGivesAHumanMore() = scenario {
        alice.battlefield(thurible, drudge, hauler, "Plains", "Plains")
        attach(thurible, hauler)
        expect {
            hauler.power shouldBe 4
            hauler.toughness shouldBe 4
            hauler hasKeyword Keyword.Vigilance.kind
        }
        alice.activates(thurible, target = drudge)
        playOut(drudge)
        expect {
            drudge.power shouldBe 3
            drudge.toughness shouldBe 3
            hauler.power shouldBe 2
        }
    }

    // CR 605.1a, 605.3b: a mana ability: the mana is there at once, with nothing on the Stack
    @Test
    fun theUrnsManaComesAtOnce() = scenario {
        alice.battlefield(urn, "Mountain", "Mountain")
        alice.activates(urn)
        expect {
            alice.graveyard has urn
            stack.isEmpty()
        }
        assertEquals(4, alice.pool.size)
    }

    // CR 605.1a, 601.2g: two lands and the Urn pay for a spell of four mana
    @Test
    fun theUrnMakesAFourManaSpellCastable() = scenario {
        val shower = Cards.invent("Shower of Kiln Sparks", "{R}{R}{R}{R}", "Sorcery", "Each player loses 1 life.")
        alice.battlefield(urn, "Mountain", "Mountain")
        alice.hand(shower)
        assertTrue(canCast(alice, shower))
        alice.casts(shower)
        playOut()
        expect {
            bob.life shouldBe 19
            alice.graveyard has urn
        }
    }

    // CR 118.3, 602.2b: the land can't both make mana for its search and be tapped as the cost: with one other land only the mana
    @Test
    fun theMoorlandCantPayForItsOwnSearch() = scenario {
        alice.battlefield(moorland, "Swamp")
        alice.library("Forest", lantern)
        assertEquals(1, activations(alice, moorland))
    }

    // CR 701.23a: any basic land card, put onto the battlefield tapped; nothing else is offered
    @Test
    fun theMoorlandFetchesATappedBasic() = scenario {
        alice.battlefield(moorland, "Swamp", "Swamp")
        alice.library(lantern, "Forest", Soi.mire)
        assertEquals(2, activations(alice, moorland))
        alice.activates(moorland, ability = 1)
        allPass()
        assertFails { alice.chooses(Soi.mire) }
        alice.chooses("Forest")
        expect {
            "Forest".zone shouldBe Zone.Battlefield
            "Forest".tapped shouldBe true
            alice.graveyard has moorland
        }
    }

    // CR 601.2g, 601.2h: the land tapped for the spell's mana is also the permanent sacrificed
    @Test
    fun theExpulsionsOwnLandIsSacrificed() = scenario {
        alice.battlefield("Plains", "Island", "Swamp")
        alice.hand(expulsion)
        bob.battlefield(damp)
        assertTrue(canCast(alice, expulsion))
        alice.casts(expulsion, target = damp, choosing = listOf("Swamp"))
        playOut("Swamp")
        expect {
            damp.zone shouldBe Zone.Exile
            alice.graveyard has "Swamp"
            alice.battlefield has "Plains"
        }
    }

    // CR 601.2c, 601.2h, 608.2b: the only target sacrificed as the cost: legal to do, and then the spell has no target left
    @Test
    fun theExpulsionsTargetSacrificedForItIsNotExiled() = scenario {
        alice.battlefield("Plains", "Island", "Swamp", lantern)
        alice.hand(expulsion)
        alice.casts(expulsion, target = lantern, choosing = listOf(lantern))
        playOut(lantern)
        expect {
            lantern.zone shouldBe Zone.Graveyard
            alice.graveyard has expulsion
        }
    }

    // CR 601.2a, 601.2b: the spell is on the Stack, so it can't discard itself: with no other card it costs six mana
    @Test
    fun theHatchetAloneInHandNeedsSixMana() = scenario {
        alice.battlefield(*lands("Mountain", 5))
        alice.hand(hatchet)
        bob.battlefield(drudge)
        assertFalse(canCast(alice, hatchet))
    }

    // CR 601.2f
    @Test
    fun theHatchetIsPaidForWithSixMana() = scenario {
        alice.battlefield(*lands("Mountain", 6))
        alice.hand(hatchet, lantern)
        bob.battlefield(drudge)
        alice.casts(hatchet, target = drudge, option = "Pay")
        playOut()
        expect {
            bob.graveyard has drudge
            alice.hand has lantern
            alice.battlefield.names.indices.all { card("Mountain", it).tapped } shouldBe true
        }
    }

    // CR 601.2b: one mana and a card
    @Test
    fun theHatchetIsPaidForWithACard() = scenario {
        alice.battlefield("Mountain")
        alice.hand(hatchet, lantern)
        bob.battlefield(drudge)
        assertTrue(canCast(alice, hatchet))
        alice.casts(hatchet, target = drudge, option = "Discard", choosing = listOf(lantern))
        playOut(lantern)
        expect {
            bob.graveyard has drudge
            alice.graveyard has lantern
        }
    }

    // CR 601.2b, 601.2g: a creature or a land, the land tapped for the spell included; an artifact won't do
    @Test
    fun theBargainTakesALandOrCreatureOnly() = scenario {
        alice.battlefield("Swamp", "Island", "Plains", lantern, drudge)
        alice.hand(bargain)
        alice.library("Forest", "Mountain", damp)
        alice.casts(bargain)
        assertFails { alice.chooses(lantern) }
        alice.chooses("Island")
        playOut()
        expect {
            alice.graveyard has "Island"
            alice.battlefield has drudge
            alice.hand has "Forest"
            alice.hand has "Mountain"
            alice.library has damp
        }
    }

    // CR 601.2b, 118.3: no card to discard but itself: it can't be cast
    @Test
    fun theWhisperNeedsAnotherCard() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(whisper)
        assertFalse(canCast(alice, whisper))
    }

    // CR 601.2h: the discard is a cost, paid before anything is drawn
    @Test
    fun theWhisperDiscardsBeforeItDraws() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(whisper, lantern, dirge)
        alice.library(damp, "Forest", "Swamp")
        assertTrue(canCast(alice, whisper))
        alice.casts(whisper, choosing = listOf(lantern))
        expect {
            alice.graveyard has lantern
            alice.library.size shouldBe 3
        }
        playOut()
        expect {
            alice.hand has damp
            alice.hand has "Forest"
            alice.hand has dirge
            alice.library.size shouldBe 1
        }
    }
}
