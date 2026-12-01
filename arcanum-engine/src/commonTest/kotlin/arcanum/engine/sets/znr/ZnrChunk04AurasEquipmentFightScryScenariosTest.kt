package arcanum.engine.sets.znr

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * The ZNR Auras, Equipment, fight and scry cards of chunk 04, played: the invented names carry the oracle text of Lithoform Blight, Bubble Snare,
 * Nahiri's Binding, Nissa's Zendikon, Ravager's Mace, Relic Axe, Cliffhaven Kitesail, Skyclave Pick-Axe, Inscription of Abundance, Khalni
 * Ambush // Khalni Territory and Anticognition.
 */
class ZnrChunk04AurasEquipmentFightScryScenariosTest {
    private val partyReminder = "(Your party consists of up to one each of Cleric, Rogue, Warrior, and Wizard.)"

    private val blight = Cards.invent("Hollowstone Rot", "{1}{B}", "Enchantment — Aura", """
        Enchant land
        When this Aura enters, draw a card.
        Enchanted land loses all land types and abilities and has "{T}: Add {C}" and "{T}, Pay 1 life: Add one mana of any color."
    """)
    private val snare = Cards.invent("Froth Trap", "{U}", "Enchantment — Aura", """
        Kicker {2}{U} (You may pay an additional {2}{U} as you cast this spell.)
        Enchant creature
        When this Aura enters, if it was kicked, tap enchanted creature.
        Enchanted creature doesn't untap during its controller's untap step.
    """)
    private val binding = Cards.invent("Stonewright's Shackle", "{1}{W}{W}", "Enchantment — Aura", """
        Enchant creature or planeswalker
        Enchanted permanent can't attack or block, and its activated abilities can't be activated.
    """)
    private val zendikon = Cards.invent("Rootwake Rousing", "{3}{G}", "Enchantment — Aura", """
        Enchant land
        Enchanted land is a 4/4 Elemental creature with reach and haste. It's still a land.
        When enchanted land dies, return that card to its owner's hand.
    """)
    private val mace = Cards.invent("Plunderer's Flail", "{1}{B}{R}", "Artifact — Equipment", """
        When this Equipment enters, attach it to target creature you control.
        Equipped creature gets +1/+0 for each creature in your party and has menace. $partyReminder
        Equip {2}{B}{R}
    """)
    private val axe = Cards.invent("Ruin Hatchet", "{2}", "Artifact — Equipment", """
        When this Equipment enters, attach it to target creature you control.
        Equipped creature gets +1/+1. If it's a Warrior, it gets +2/+1 instead.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val kitesail = Cards.invent("Crag Gliderwing", "{1}", "Artifact — Equipment", """
        When this Equipment enters, attach it to target creature you control.
        Equipped creature has flying.
        Equip {2} ({2}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val pickAxe = Cards.invent("Cloudspire Mattock", "{G}", "Artifact — Equipment", """
        When this Equipment enters, attach it to target creature you control.
        Landfall — Whenever a land you control enters, equipped creature gets +2/+2 until end of turn.
        Equip {2}{G} ({2}{G}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val inscription = Cards.invent("Glyph of Plenty", "{1}{G}", "Instant", """
        Kicker {2}{G}
        Choose one. If this spell was kicked, choose any number instead.
        • Put two +1/+1 counters on target creature.
        • Target player gains X life, where X is the greatest power among creatures they control.
        • Target creature you control fights target creature you don't control.
    """)
    private val ambush = Cards.inventFaces("ModalDoubleFaced",
        face("Vinelash Ambush", "{2}{G}", "Instant",
            "Target creature you control fights target creature you don't control. (Each deals damage equal to its power to the other.)", null, null, null),
        face("Vinelash Thicket", null, "Land", """
            This land enters tapped.
            {T}: Add {G}.
        """, null, null, null),
    )
    private val anticognition = Cards.invent("Thoughtsnuff", "{1}{U}", "Instant",
        "Counter target creature or planeswalker spell unless its controller pays {2}. If an opponent has eight or more cards in their graveyard, instead counter that spell, then scry 2.")

    private val trailhand = Cards.invent("Murkfen Trailhand", "{1}{G}", "Creature — Human Scout", "", "2/2")
    private val axeblade = Cards.invent("Murkfen Axeblade", "{1}{R}", "Creature — Human Warrior", "", "2/2")
    private val bruiser = Cards.invent("Murkfen Bruiser", "{2}{G}", "Creature — Beast", "", "3/3")
    private val behemoth = Cards.invent("Murkfen Behemoth", "{4}{G}", "Creature — Beast", "", "5/5")
    private val whelp = Cards.invent("Murkfen Whelp", "{R}", "Creature — Lizard", "", "1/1")
    private val chaplain = Cards.invent("Murkfen Chaplain", "{W}", "Creature — Human Cleric", "", "1/1")
    private val adept = Cards.invent("Murkfen Adept", "{U}", "Creature — Merfolk Wizard", "", "1/1")
    private val oracle = Cards.invent("Murkfen Oracle", "{2}{U}", "Legendary Planeswalker — Murkfen", "[+1]: Draw a card.", loyalty = "3")
    private val sage = Cards.invent("Murkfen Sage", "{2}{U}", "Legendary Planeswalker — Sagefen", "[+1]: Draw a card.", loyalty = "3")
    private val rockfall = Cards.invent("Murkfen Rockfall", "{1}{R}", "Instant", "Murkfen Rockfall deals 4 damage to target creature.")

    // CR 305.6, 613.1d: the Forest loses its land type, so its {T}: Add {G} with it; 613.1f: it has the two granted abilities only (no third);
    // 119.4: the second costs 1 life
    @Test
    fun blightedForestTapsForAnyColorPayingLife() = scenario {
        alice.battlefield("Swamp", "Swamp", "Forest")
        alice.hand(blight)
        alice.library("Island", "Island")
        alice.casts(blight, target = "Forest", paying = listOf("Swamp", "Swamp#1"))
        resolveAll()
        expect {
            alice.battlefield has blight
            alice.hand has "Island"
            "Forest".subtypes shouldBe emptyList()
        }
        assertFails { alice.activates("Forest", ability = 2) }
        alice.activates("Forest", ability = 1, color = Color.Red)
        expect {
            alice.life shouldBe 19
            alice.pool.map { it.color } shouldBe listOf(Color.Red)
        }
    }

    // CR 613.1f: the first granted ability adds {C} and costs no life
    @Test
    fun blightedForestTapsForColorless() = scenario {
        alice.battlefield("Forest", blight)
        attach(blight, "Forest")
        alice.activates("Forest", ability = 0)
        expect {
            alice.life shouldBe 20
            alice.pool.map { it.color } shouldBe listOf(null)
        }
    }

    // CR 702.33d, 603.4: kicked, the creature is tapped as the Aura enters, and it doesn't untap in its controller's untap step (CR 502.3)
    @Test
    fun kickedSnareTapsAndHoldsTheCreature() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(snare)
        alice.library("Island", "Island")
        bob.battlefield(bruiser)
        bob.library("Forest", "Forest")
        alice.casts(snare, target = bruiser, kicked = 1)
        resolveAll()
        expect {
            alice.battlefield has snare
            bruiser.tapped shouldBe true
        }
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect { bruiser.tapped shouldBe true }
    }

    // CR 603.4: not kicked, the intervening if fails: the creature stays untapped
    @Test
    fun unkickedSnareDoesNotTap() = scenario {
        alice.battlefield("Island")
        alice.hand(snare)
        bob.battlefield(bruiser)
        alice.casts(snare, target = bruiser, kicked = 0)
        resolveAll()
        expect {
            alice.battlefield has snare
            bruiser.tapped shouldBe false
        }
    }

    // CR 602.5, 606.3: the enchanted planeswalker's loyalty abilities can't be activated; another planeswalker's still can
    @Test
    fun boundPlaneswalkerCantActivateLoyalty() = scenario {
        bob.battlefield(oracle, counters = listOf(CounterKind.Loyalty to 3))
        bob.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        bob.library("Island", "Island")
        alice.battlefield(binding)
        attach(binding, oracle)
        turn(number = 2, active = bob)
        bob.activates(sage, ability = 0)
        assertFails { bob.activates(oracle, ability = 0) }
        expect { sage.counters(CounterKind.Loyalty) shouldBe 4 }
    }

    // CR 205.1b, 613.1d-f: bob's Plains is a 4/4 Elemental creature land with reach and haste; when it dies, the land card goes to its owner's
    // hand (CR 603.6c, 603.10a, 400.7), the Aura to alice's graveyard (CR 704.5m)
    @Test
    fun zendikonLandDiesAndReturnsToItsOwnersHand() = scenario(players = 3) {
        bob.battlefield("Plains")
        alice.battlefield(zendikon, "Mountain", "Mountain")
        attach(zendikon, "Plains")
        alice.hand(rockfall)
        expect {
            "Plains".power shouldBe 4
            "Plains".toughness shouldBe 4
            assertTrue(CardType.Creature in "Plains".types && CardType.Land in "Plains".types)
            assertTrue(Subtype("Elemental") in "Plains".subtypes && Subtype("Plains") in "Plains".subtypes)
            "Plains" hasKeyword Keyword.Reach.kind
            "Plains" hasKeyword Keyword.Haste.kind
        }
        alice.casts(rockfall, target = "Plains")
        resolveAll()
        expect {
            bob.hand has "Plains"
            alice.graveyard has zendikon
        }
    }

    // CR 700.8a-b, 613.4c: a Cleric and a Wizard are a party of two: +2/+0 and menace (CR 702.110a)
    @Test
    fun maceCountsTheParty() = scenario {
        alice.battlefield(mace, chaplain, adept)
        attach(mace, chaplain)
        expect {
            chaplain.power shouldBe 3
            chaplain.toughness shouldBe 1
            chaplain hasKeyword Keyword.Menace.kind
        }
    }

    // CR 611.3a: +1/+1 on a Scout; equipped to a Warrior it gets +2/+1 instead (not both), and the Scout is back to 2/2 (CR 702.6a, 301.5c)
    @Test
    fun axeGivesAWarriorMoreInstead() = scenario {
        alice.battlefield(axe, trailhand, axeblade, "Plains", "Plains")
        attach(axe, trailhand)
        expect {
            trailhand.power shouldBe 3
            trailhand.toughness shouldBe 3
        }
        alice.activates(axe, ability = 0, target = axeblade)
        resolveAll()
        expect {
            axeblade.power shouldBe 4
            axeblade.toughness shouldBe 3
            trailhand.power shouldBe 2
            trailhand.toughness shouldBe 2
        }
    }

    // CR 603.2, 701.3a: the enters trigger attaches it to a creature its controller controls (an opponent's isn't a legal target), which has
    // flying (CR 702.9a)
    @Test
    fun kitesailAttachesAsItEnters() = scenario {
        alice.battlefield("Plains", trailhand, axeblade)
        alice.hand(kitesail)
        bob.battlefield(bruiser)
        alice.casts(kitesail)
        resolveAll()
        val options = decision<Decision.Targets>().options
        assertTrue(target(trailhand) in options && target(axeblade) in options && target(bruiser) !in options)
        answer(Answer.Targets(listOf(target(trailhand))))
        resolveAll()
        expect {
            trailhand hasKeyword Keyword.Flying.kind
            axeblade lacksKeyword Keyword.Flying.kind
        }
    }

    // CR 207.2c, 603.2: a land entering pumps the equipped creature +2/+2 until end of turn (CR 611.2c)
    @Test
    fun pickAxeLandfallPumpsTheEquippedCreature() = scenario {
        alice.battlefield(pickAxe, trailhand)
        attach(pickAxe, trailhand)
        alice.hand("Forest")
        alice.plays("Forest")
        resolveAll()
        expect {
            trailhand.power shouldBe 4
            trailhand.toughness shouldBe 4
        }
    }

    // CR 702.6a: equip only as a sorcery, so not on an opponent's turn (the audit's unsure "Equip only as a sorcery": the keyword carries it)
    @Test
    fun pickAxeCantEquipOnAnOpponentsTurn() = scenario {
        alice.battlefield(pickAxe, trailhand, "Forest", "Forest", "Forest")
        turn(number = 2, active = bob, priority = alice)
        assertFails { alice.activates(pickAxe, ability = 0, target = trailhand) }
    }

    // CR 702.33d, 700.2: kicked, all three modes in printed order: counters on the Scout (4/4), carol gains life equal to the greatest power among
    // her own creatures (5, not alice's 6, CR 608.2h), and the 4/4 Scout fights bob's 3/3 (CR 701.14a)
    @Test
    fun kickedInscriptionDoesEverything() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", trailhand)
        alice.battlefield(Cards.invent("Murkfen Titan", "{5}{G}", "Creature — Giant", "", "6/6"))
        alice.hand(inscription)
        bob.battlefield(bruiser)
        carol.battlefield(behemoth, whelp)
        alice.casts(inscription, modes = listOf(0, 1, 2), kicked = 1)
        answer(Answer.Targets(listOf(target(trailhand))))
        answer(Answer.Targets(listOf(target("carol"))))
        answer(Answer.Targets(listOf(target(trailhand))))
        answer(Answer.Targets(listOf(target(bruiser))))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        expect {
            alice.graveyard has inscription
            trailhand.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
            carol.life shouldBe 25
            alice.life shouldBe 20
            bob.graveyard has bruiser
            alice.battlefield has trailhand
        }
    }

    // CR 701.14a: each deals damage equal to its power to the other: bob's 3/3 dies, alice's 5/5 survives with 3 damage
    @Test
    fun ambushFights() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", behemoth)
        alice.hand(ambush)
        bob.battlefield(bruiser)
        alice.casts(ambush, targets = listOf(behemoth, bruiser))
        resolveAll()
        expect {
            bob.graveyard has bruiser
            alice.battlefield has behemoth
            behemoth.view.obj?.damage shouldBe 3
        }
    }

    // CR 712.12 (play the land face), 614.1c: it enters tapped
    @Test
    fun ambushLandFaceEntersTapped() = scenario {
        alice.hand(ambush)
        alice.plays(ambush, face = 1)
        expect { "Vinelash Thicket".tapped shouldBe true }
    }

    // CR 608.2c, 102.2: carol, an opponent, has eight cards in her graveyard: bob's creature spell is countered without the {2} offered, and
    // alice scries 2 (CR 701.22a)
    @Test
    fun anticognitionCountersOutrightWithAFullGraveyard() = scenario(players = 3) {
        turn(number = 2, active = bob)
        bob.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        bob.hand(bruiser)
        carol.graveyard("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.battlefield("Island", "Island")
        alice.hand(anticognition)
        alice.library("Island", "Swamp", "Mountain")
        bob.casts(bruiser, paying = listOf("Forest", "Forest#1", "Forest#2"))
        bob.passes()
        carol.passes()
        alice.casts(anticognition, target = bruiser)
        resolveAll()
        val scry = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, scry.player)
        answer(Answer.Objects(emptyList()))
        // both cards stay on top: their order
        answer(Answer.Objects(decision<Decision.ChooseObjects>().options))
        resolveAll()
        expect {
            bob.graveyard has bruiser
            alice.graveyard has anticognition
        }
    }

    // CR 118.12a: with no opponent at eight cards, bob may pay {2}: he pays and the creature resolves; no scry
    @Test
    fun anticognitionCanBePaidOtherwise() = scenario(players = 3) {
        turn(number = 2, active = bob)
        bob.battlefield("Forest", "Forest", "Forest", "Forest", "Forest")
        bob.hand(bruiser)
        carol.graveyard("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.battlefield("Island", "Island")
        alice.hand(anticognition)
        alice.library("Island", "Swamp", "Mountain")
        bob.casts(bruiser, paying = listOf("Forest", "Forest#1", "Forest#2"))
        bob.passes()
        carol.passes()
        alice.casts(anticognition, target = bruiser)
        resolveAll()
        assertEquals(bob.id, decision<Decision.May>().player)
        bob.answers(Answer.YesNo(true))
        if (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        expect { bob.battlefield has bruiser }
    }
}
