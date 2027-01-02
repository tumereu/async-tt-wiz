package arcanum.engine.sets.avr

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.bng.attacksToBlocks
import arcanum.engine.sets.bng.pairsOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.sets.ths.fightOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Avacyn Restored chunk 09 in play: the invented names carry the oracle text of Angelic Armaments, Bladed Bracers, Moonsilver Spear, Tormentor's Trident,
 * Vanguard's Shield, Stern Mentor, Marrow Bats, Alchemist's Refuge, Battle Hymn, Desolate Lighthouse, Slayers' Stronghold and Gloomwidow.
 */
class AvrChunk09EquipMillAndManaScenariosTest {
    private val panoply = Cards.invent("Hallowed Panoply", "{3}", "Artifact — Equipment",
        "Equipped creature gets +2/+2, has flying, and is a white Angel in addition to its other colors and types.\nEquip {4}")
    private val bracers = Cards.invent("Vigilkeeper Bracers", "{1}", "Artifact — Equipment",
        "Equipped creature gets +1/+1.\nAs long as equipped creature is a Human or an Angel, it has vigilance.\nEquip {2}")
    private val pike = Cards.invent("Moonforged Pike", "{4}", "Artifact — Equipment",
        "Equipped creature has first strike.\nWhenever equipped creature attacks, create a 4/4 white Angel creature token with flying.\nEquip {4}")
    private val trident = Cards.invent("Goading Trident", "{2}", "Artifact — Equipment",
        "Equipped creature gets +3/+0 and attacks each combat if able.\nEquip {3}")
    private val bulwark = Cards.invent("Bulwark of the Vanward", "{2}", "Artifact — Equipment",
        "Equipped creature gets +0/+3 and can block an additional creature each combat.\nEquip {3}")
    private val preceptor = Cards.invent("Severe Preceptor", "{3}{U}", "Creature — Human Wizard",
        "Soulbond (You may pair this creature with another unpaired creature when either enters. They remain paired for as long as you control both of them.)\n" +
            "As long as this creature is paired with another creature, each of those creatures has \"{T}: Target player mills two cards.\"", "2/2")
    private val bats = Cards.invent("Hollowmarrow Bats", "{4}{B}", "Creature — Bat Skeleton", "Flying\nPay 4 life: Regenerate this creature.", "4/1")
    private val hideaway = Cards.invent("Distiller's Hideaway", null, "Land",
        "{T}: Add {C}.\n{G}{U}, {T}: You may cast spells this turn as though they had flash.")
    private val hymn = Cards.invent("Hymn of the Host", "{1}{R}", "Instant", "Add {R} for each creature you control.")
    private val beacon = Cards.invent("Forsaken Beacon", null, "Land", "{T}: Add {C}.\n{1}{U}{R}, {T}: Draw a card, then discard a card.")
    private val bastion = Cards.invent("Witchhunters' Bastion", null, "Land",
        "{T}: Add {C}.\n{R}{W}, {T}: Target creature gets +2/+0 and gains vigilance and haste until end of turn.")
    private val spider = Cards.invent("Mournsilk Spider", "{2}{G}", "Creature — Spider", "Reach\nThis creature can block only creatures with flying.", "3/3")

    private val angel = Subtype("Angel")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(6) { "Island" }) }

    // ---- Equipment

    // CR 205.1b, 105.3: the Ogre is a red and white Ogre Angel; CR 613.1d, 613.1f: becoming an Angel (layer 4) gives it the Bracers' vigilance (layer 6)
    @Test
    fun theArmedOgreIsAnAngelForTheBracers() = scenario {
        alice.battlefield(panoply, bracers, Plain.ogre)
        attach(panoply, Plain.ogre)
        attach(bracers, Plain.ogre)
        bob.battlefield(Plain.bear)
        expect {
            Plain.ogre.power shouldBe 6
            Plain.ogre.toughness shouldBe 6
            Plain.ogre.colors.toSet() shouldBe setOf(Color.Red, Color.White)
            Plain.ogre.subtypes.toSet() shouldBe setOf(Subtype("Ogre"), angel)
        }
        attacksToBlocks(alice, Plain.ogre)
        fightOut()
        expect {
            bob.life shouldBe 14
            Plain.ogre.tapped shouldBe false
        }
    }

    // CR 301.5c, 611.3a: with the Panoply moved on, the Ogre is no Angel and has no vigilance; on a Human the Bracers give it again
    @Test
    fun vigilanceGoesWithTheAngelAndComesWithAHuman() = scenario {
        alice.battlefield(panoply, bracers, Plain.ogre, Plain.elf, Plain.pinger)
        alice.battlefield(*Array(6) { "Plains" })
        attach(panoply, Plain.ogre)
        attach(bracers, Plain.ogre)
        alice.activates(panoply, target = Plain.elf)
        resolveAll()
        expect {
            Plain.ogre lacksKeyword Keyword.Vigilance.kind
            Plain.ogre lacksKeyword Keyword.Flying.kind
            Plain.ogre.colors shouldBe listOf(Color.Red)
            Plain.ogre.power shouldBe 4
            Plain.elf.subtypes.toSet() shouldBe setOf(Subtype("Elf"), angel)
        }
        alice.activates(bracers, target = Plain.pinger)
        resolveAll()
        expect {
            Plain.pinger hasKeyword Keyword.Vigilance.kind
            Plain.pinger.power shouldBe 2
            Plain.ogre.power shouldBe 3
        }
    }

    // CR 508.1m, 508.4: the Angel isn't attacking; CR 702.7b: the Elf kills its blocker before that deals damage
    @Test
    fun thePikeBringsAnAngelAndStrikesFirst() = scenario {
        alice.battlefield(pike, Plain.elf)
        attach(pike, Plain.elf)
        bob.battlefield(Plain.looter)
        attacksToBlocks(alice, Plain.elf)
        bob.blocks(Plain.looter to Plain.elf)
        fightOut()
        expect {
            "Angel Token".controller shouldBe alice.id
            "Angel Token".power shouldBe 4
            "Angel Token".tapped shouldBe false
            bob.graveyard has Plain.looter
            alice.battlefield has Plain.elf
            bob.life shouldBe 20
        }
    }

    // CR 109.5: "you" is the Equipment's controller, also while an opponent controls the creature; the Angel is there to block it
    @Test
    fun theAngelIsTheEquipmentControllers() = scenario(players = 3) {
        alice.battlefield(pike)
        bob.battlefield(Plain.ogre)
        attach(pike, Plain.ogre)
        attacksToBlocks(bob, Plain.ogre, defender = alice)
        alice.blocks("Angel Token" to Plain.ogre)
        fightOut()
        expect {
            "Angel Token".controller shouldBe alice.id
            bob.graveyard has Plain.ogre
            alice.life shouldBe 20
        }
    }

    // CR 508.1d: only the equipped creature has to attack
    @Test
    fun theTridentsBearerHasToAttack() {
        scenario {
            alice.battlefield(trident, Plain.elf, Plain.ogre)
            attach(trident, Plain.elf)
            advanceTo(TurnStep.DeclareAttackers)
            assertFailsWith<IllegalArgumentException> { alice.attacks(Plain.ogre) }
        }
        scenario {
            alice.battlefield(trident, Plain.elf, Plain.ogre)
            attach(trident, Plain.elf)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(Plain.elf)
            fightOut()
            expect { bob.life shouldBe 16 }
        }
    }

    // CR 509.1a: two attackers, not three, and it survives the 5 damage
    @Test
    fun theBulwarksBearerBlocksTwo() = scenario {
        alice.battlefield(Plain.bear, Plain.ogre, Plain.giant)
        bob.battlefield(bulwark, Plain.turtle)
        attach(bulwark, Plain.turtle)
        attacksToBlocks(alice, Plain.bear, Plain.ogre, Plain.giant)
        assertFailsWith<IllegalArgumentException> {
            bob.blocks(Plain.turtle to Plain.bear, Plain.turtle to Plain.ogre, Plain.turtle to Plain.giant)
        }
        bob.blocks(Plain.turtle to Plain.bear, Plain.turtle to Plain.ogre)
        fightOut()
        expect {
            bob.life shouldBe 15
            bob.battlefield has Plain.turtle
        }
    }

    // ---- Creatures

    // CR 302.6: the Ogre, there since before the turn, can use the granted ability at once, the Preceptor that just entered can't; CR 113.7a: the ability
    // on the Stack does its work though the pair ends
    @Test
    fun thePartnerMillsAtOnce() = scenario(players = 3) {
        libraries()
        alice.battlefield(Plain.ogre)
        alice.hand(preceptor, Plain.doom)
        assertEquals(emptyList(), activatable())
        alice.castsWithoutCosts(preceptor)
        playOut(Plain.ogre)
        assertEquals(listOf<String?>(Plain.ogre), activatable())
        alice.activates(Plain.ogre, target = "carol")
        alice.castsWithoutCosts(Plain.doom, target = preceptor)
        resolveAll()
        expect {
            alice.graveyard has preceptor
            carol.graveyard.size shouldBe 2
            bob.graveyard.size shouldBe 0
        }
    }

    // CR 119.4: with 3 life left it can't be paid again; CR 701.19a: the Bats stay, tapped
    @Test
    fun theBatsRegenerateForLifeOnce() = scenario {
        alice.life = 7
        alice.battlefield(bats)
        alice.hand(Plain.doom)
        alice.activates(bats)
        resolveAll()
        assertTrue(bats !in activatable())
        alice.castsWithoutCosts(Plain.doom, target = bats)
        resolveAll()
        expect {
            alice.life shouldBe 3
            alice.battlefield has bats
            bats.tapped shouldBe true
        }
    }

    // CR 509.1b
    @Test
    fun theSpiderBlocksOnlyTheHawk() = scenario {
        alice.battlefield(Plain.ogre, Plain.flyer)
        bob.battlefield(spider)
        attacksToBlocks(alice, Plain.ogre, Plain.flyer)
        assertEquals(setOf(spider to Plain.flyer), pairsOf(bob))
    }

    // ---- Mana and lands

    // CR 601.3b: a creature on another player's turn, and a sorcery with that spell on the Stack; CR 514.2: not in the next turn
    @Test
    fun theHideawayGivesEverySpellFlashThisTurn() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        libraries()
        alice.battlefield(hideaway, "Forest", "Forest", "Island", "Island", "Island")
        alice.hand(Plain.elf, Plain.study, Plain.looter)
        assertEquals(emptyList(), castable())
        alice.activates(hideaway, ability = 1)
        resolveAll()
        while (state.priority.holder != alice.id) passPriority()
        assertEquals(setOf<String?>(Plain.elf, Plain.study, Plain.looter), castable().toSet())
        alice.casts(Plain.elf)
        alice.casts(Plain.study)
        resolveAll()
        expect {
            alice.battlefield has Plain.elf
            alice.hand.size shouldBe 2
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        while (state.priority.holder != alice.id) passPriority()
        assertEquals(emptyList(), castable())
    }

    // CR 608.2h: counted as it resolves, when one of Alice's two creatures is gone; Bob's doesn't count
    @Test
    fun theHymnCountsAsItResolves() = scenario {
        alice.battlefield("Mountain", "Mountain", Plain.elf, Plain.bear)
        alice.hand(hymn)
        bob.battlefield("Swamp", Plain.ogre)
        bob.hand(Plain.doom)
        alice.casts(hymn)
        alice.passes()
        bob.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect { alice.pool.size shouldBe 1 }
    }

    // CR 118.3: tapped for its own ability, the land gives no mana for it
    @Test
    fun theBeaconDoesntPayForItself() = scenario {
        alice.battlefield(beacon, "Island", "Mountain")
        alice.library("Forest", "Forest")
        alice.activates(beacon, ability = 1)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 608.2c: the card drawn may be the one discarded
    @Test
    fun theBeaconDrawsThenDiscards() = scenario {
        alice.battlefield(beacon, "Island", "Mountain", "Plains")
        alice.hand(Plain.elf)
        alice.library(Plain.bear, "Forest")
        alice.activates(beacon, ability = 1)
        resolveAll()
        alice.chooses(Plain.bear)
        expect {
            alice.hand has Plain.elf
            alice.graveyard has Plain.bear
            beacon.tapped shouldBe true
        }
    }

    // CR 702.10b, 702.20b
    @Test
    fun theBastionSendsANewCreatureUntapped() = scenario {
        alice.battlefield(bastion, "Mountain", "Plains")
        alice.battlefield(Plain.ogre, sick = true)
        alice.activates(bastion, ability = 1, target = Plain.ogre)
        resolveAll()
        attacksToBlocks(alice, Plain.ogre)
        fightOut()
        expect {
            bob.life shouldBe 15
            Plain.ogre.tapped shouldBe false
        }
    }
}
