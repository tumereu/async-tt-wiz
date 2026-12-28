package arcanum.engine.sets.ktk

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** KTK chunk 11: Auras, fights, a charm, milling and surveilling, the five Banners and a land that counts colorless creatures. */
class KtkChunk11AurasFightMillBannersScenariosTest {
    private val wound = Cards.invent("Withering Wound", "{1}{B}", "Enchantment — Aura",
        "Enchant creature\nEnchanted creature gets -2/-2.")
    private val clutch = Cards.invent("Wyrm's Clutch", "{2}{R}", "Enchantment — Aura", """
        Ferocious — If you control a creature with power 4 or greater, you may cast this spell as though it had flash. (You may cast it any time you could cast an instant.)
        Enchant creature
        Enchanted creature gets +2/+0 and has first strike.
    """)
    private val scaleskin = Cards.invent("Shed Scaleskin", "{B}", "Enchantment — Aura",
        "Enchant creature\nEnchanted creature gets +2/+0 and has \"{2}{B}: Regenerate this creature.\"")
    private val rampart = Cards.invent("Rampart Craft", "{3}{W}", "Enchantment — Aura",
        "Enchant creature\nEnchanted creature gets +2/+4.")
    private val chime = Cards.invent("Tolling Chime Curse", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, tap enchanted creature.
        Enchanted creature doesn't untap during its controller's untap step.
        Enchanted creature has "{6}: Untap this creature."
    """)
    private val bootkick = Cards.invent("Hasty Bootkick", "{3}{R}", "Instant",
        "Target creature you control gets +1/+0 until end of turn. It fights target creature you don't control.")
    private val clanCharm = Cards.invent("Glacier Clan Charm", "{G}{U}{R}", "Instant", """
        Choose one —
        • Target creature you control gets +1/+1 until end of turn. It fights target creature you don't control.
        • Counter target spell unless its controller pays {3}.
        • Creatures with power 3 or less can't block this turn.
    """)
    private val altar = Cards.invent("Altar of the Hatching", "{1}", "Artifact",
        "Whenever another permanent you control enters, each opponent mills a card.")
    private val whisper = Cards.invent("Rakshan's Whisper", "{2}{B}", "Sorcery", "Target opponent discards two cards. You mill two cards.")
    private val sidrassa = Cards.invent("Sidrassa, Brood Queen", "{1}{B}{G}{U}", "Legendary Creature — Snake Shaman", """
        Whenever Sidrassa enters or attacks, mill three cards.
        Whenever one or more creature cards are put into your graveyard from your library, create a 2/2 black Zombie creature token.
    """, "3/3")
    private val ascendancy = Cards.invent("Marsh Ascendancy", "{B}{G}{U}", "Enchantment",
        "At the beginning of your upkeep, surveil 2. (Look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)")
    private fun pennant(name: String, a: String, b: String, c: String) = Cards.invent(name, "{3}", "Artifact",
        "{T}: Add {$a}, {$b}, or {$c}.\n{$a}{$b}{$c}, {T}, Sacrifice this artifact: Draw a card.")
    private val crypt = Cards.invent("Crypt of the Ghost Wyrm", null, "Land",
        "{T}: Add {C}.\n{2}, {T}: You gain 1 life for each colorless creature you control.")
    private val adept = Cards.invent("Cryptbound Adept", "{4}{W}", "Creature — Human Monk", "Morph {2}{W}", "3/4")

    private val zombie = "Zombie Token"

    /** Three lands of each basic type. */
    private fun ScenarioPlayer.lands() = listOf("Plains", "Island", "Swamp", "Mountain", "Forest").forEach { battlefield(it, it, it) }

    private fun Scenario.attackBob(vararg attackers: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(*attackers, defender = "bob")
    }

    // ---- Auras

    // CR 704.5f, m: toughness 0 kills the creature, and the Aura then goes too; a bigger one lives, smaller
    @Test
    fun theWoundKillsASmallCreatureAndShrinksABigOne() {
        for (victim in listOf(Plain.bear, Plain.giant)) scenario {
            alice.lands()
            alice.hand(wound)
            bob.battlefield(victim)
            alice.casts(wound, target = victim)
            resolveAll()
            expect {
                if (victim == Plain.bear) {
                    bob.graveyard.names shouldBe listOf(Plain.bear)
                    alice.graveyard.names shouldBe listOf(wound)
                } else {
                    victim.power shouldBe 3
                    victim.toughness shouldBe 3
                    wound.zone shouldBe Zone.Battlefield
                }
            }
        }
    }

    // CR 303.4a, 704.5m: the target leaving in response or the enchanted creature dying puts the Aura into its owner's graveyard
    @Test
    fun theRampartFallsWithItsCreature() {
        for (response in listOf(true, false)) scenario {
            alice.lands()
            alice.battlefield(Plain.bear)
            alice.hand(rampart, Plain.doom)
            alice.casts(rampart, target = Plain.bear)
            if (!response) {
                resolveAll()
                expect {
                    Plain.bear.power shouldBe 4
                    Plain.bear.toughness shouldBe 6
                }
            }
            alice.casts(Plain.doom, target = Plain.bear)
            resolveAll()
            expect { alice.graveyard.names.toSet() shouldBe setOf(rampart, Plain.doom, Plain.bear) }
        }
    }

    // CR 601.3d, 109.5: outside its controller's main phase only with their own creature of power 4 or greater
    @Test
    fun theClutchHasFlashOnlyWithAPowerfulCreature() {
        for ((mine, theirs, flash) in listOf(Triple(Plain.dragon, Plain.bear, true), Triple(Plain.ogre, Plain.giant, false))) {
            for (myTurn in listOf(true, false)) scenario {
                turn(number = 2, active = if (myTurn) alice else bob, priority = alice)
                alice.lands()
                alice.battlefield(mine)
                alice.hand(clutch)
                bob.battlefield(theirs)
                assertEquals(myTurn || flash, clutch in castable())
            }
        }
    }

    // CR 702.7b, 613.4c, 601.3d: cast on a blocker, it deals 4 first-strike damage and kills the attacker unhurt; the creature of power 4 is
    // needed only as the casting begins, so losing it in response changes nothing
    @Test
    fun theClutchTurnsABlock() = scenario {
        turn(number = 2, active = bob)
        alice.lands()
        alice.battlefield(Plain.bear, Plain.dragon)
        alice.hand(clutch)
        bob.lands()
        bob.battlefield(Plain.ogre)
        bob.hand(Plain.doom)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.ogre, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(Plain.bear to Plain.ogre)
        bob.passes()
        alice.casts(clutch, target = Plain.bear)
        alice.passes()
        bob.casts(Plain.doom, target = Plain.dragon)
        resolveAll()
        expect {
            Plain.dragon.zone shouldBe Zone.Graveyard
            Plain.bear.power shouldBe 4
            Plain.bear hasKeyword Keyword.FirstStrike.kind
        }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            Plain.ogre.zone shouldBe Zone.Graveyard
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.bear.view.obj?.damage shouldBe 0
        }
    }

    // CR 113.10, 602.2, 701.19a: the creature's controller activates it, not the Aura's; the destroyed creature is tapped instead and keeps the Aura
    @Test
    fun theScaleskinRegeneratesForTheCreaturesController() = scenario {
        alice.lands()
        alice.hand(scaleskin, Plain.doom)
        bob.lands()
        bob.battlefield(Plain.bear)
        alice.casts(scaleskin, target = Plain.bear)
        resolveAll()
        assertTrue(Plain.bear !in activatable(alice))
        alice.passes()
        bob.activates(Plain.bear)
        resolveAll()
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe Zone.Battlefield
            Plain.bear.tapped shouldBe true
            Plain.bear.power shouldBe 4
            scaleskin.zone shouldBe Zone.Battlefield
        }
    }

    // CR 701.19a: the shield is used once
    @Test
    fun theScaleskinsShieldIsUsedUp() = scenario {
        alice.lands()
        alice.battlefield(Plain.bear, "Swamp", "Swamp")
        alice.hand(scaleskin, Plain.doom, Plain.doom)
        alice.casts(scaleskin, target = Plain.bear)
        resolveAll()
        alice.activates(Plain.bear)
        resolveAll()
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.zone shouldBe Zone.Battlefield }
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        // both destroy spells resolved, the Aura followed its creature
        expect { alice.graveyard.names.map { it!! }.sorted() shouldBe listOf(Plain.bear, Plain.doom, Plain.doom, scaleskin).sorted() }
    }

    // CR 603.6a, 502.3, 113.10: tapped as the Aura enters, still tapped in its controller's turn, until that player pays {6}
    @Test
    fun theChimeKeepsACreatureTappedUntilSixIsPaid() = scenario {
        alice.lands()
        alice.hand(chime)
        bob.lands()
        bob.battlefield(Plain.bear, Plain.elf)
        bob.library("Island", "Island")
        alice.casts(chime, target = Plain.bear)
        resolveAll()
        expect { Plain.bear.tapped shouldBe true }
        assertTrue(Plain.bear !in activatable(alice))
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        expect {
            Plain.bear.tapped shouldBe true
            Plain.elf.tapped shouldBe false
        }
        bob.activates(Plain.bear)
        resolveAll()
        expect { Plain.bear.tapped shouldBe false }
    }

    // ---- Fights

    // CR 701.14a, 608.2c, 514.2: the bonus counts in the fight, a 2/2 deals 3, and it wears off
    @Test
    fun theBootkickPumpsBeforeTheFight() = scenario {
        alice.lands()
        alice.battlefield(Plain.bear)
        alice.hand(bootkick)
        bob.battlefield(Plain.ogre)
        alice.casts(bootkick, targets = listOf(Plain.bear, Plain.ogre))
        resolveAll()
        expect {
            alice.graveyard.names.toSet() shouldBe setOf(bootkick, Plain.bear)
            bob.graveyard.names shouldBe listOf(Plain.ogre)
        }
    }

    // CR 608.2b, 701.14b: without the other creature there's no fight, but the bonus stays; without its own creature nothing happens
    @Test
    fun theBootkickWithOneTargetGone() {
        for (gone in listOf(Plain.giant, Plain.ogre)) scenario {
            alice.lands()
            alice.battlefield(Plain.giant)
            alice.hand(bootkick, Plain.doom)
            bob.battlefield(Plain.ogre)
            alice.casts(bootkick, targets = listOf(Plain.giant, Plain.ogre))
            alice.casts(Plain.doom, target = gone)
            resolveAll()
            expect {
                bootkick.zone shouldBe Zone.Graveyard
                val left = if (gone == Plain.giant) Plain.ogre else Plain.giant
                left.zone shouldBe Zone.Battlefield
                left.view.obj?.damage shouldBe 0
                left.power shouldBe if (left == Plain.giant) 6 else 3
            }
        }
    }

    // CR 115.1, 109.5: its own creature first, then one of any other player's
    @Test
    fun theClanCharmFightsAnyOtherPlayersCreature() = scenario(players = 3) {
        alice.lands()
        alice.battlefield(Plain.bear)
        alice.hand(clanCharm)
        bob.battlefield(Plain.giant)
        carol.battlefield(Plain.elf)
        alice.casts(clanCharm, modes = listOf(0), targets = listOf(Plain.bear, Plain.elf))
        resolveAll()
        expect {
            Plain.elf.zone shouldBe Zone.Graveyard
            Plain.bear.power shouldBe 3
            Plain.bear.toughness shouldBe 3
            Plain.bear.view.obj?.damage shouldBe 1
        }
    }

    // CR 118.12a: the spell's controller chooses to pay
    @Test
    fun theClanCharmCountersUnlessThreeIsPaid() {
        for (pays in listOf(true, false)) scenario {
            turn(number = 2, active = bob)
            alice.lands()
            alice.hand(clanCharm)
            bob.lands()
            bob.hand(Plain.bear)
            bob.casts(Plain.bear)
            bob.passes()
            alice.casts(clanCharm, modes = listOf(1), target = Plain.bear)
            resolveAll()
            assertEquals(bob.id, decision<Decision.May>().player)
            playOut(may = pays)
            expect { Plain.bear.zone shouldBe if (pays) Zone.Battlefield else Zone.Graveyard }
        }
    }

    // CR 509.1b, 611.2c: a rule for the turn, not a set of creatures: one grown to power 4 after it resolved may block, one of power 3 may not
    @Test
    fun theClanCharmStopsSmallBlockers() {
        for (grown in listOf(true, false)) scenario {
            alice.lands()
            alice.battlefield(Plain.bear)
            alice.hand(clanCharm, Plain.growth)
            bob.battlefield(Plain.ogre, Plain.giant)
            alice.casts(clanCharm, modes = listOf(2))
            resolveAll()
            if (grown) alice.casts(Plain.growth, target = Plain.ogre)
            resolveAll()
            attackBob(Plain.bear)
            advanceTo(TurnStep.DeclareBlockers)
            if (grown) bob.blocks(Plain.ogre to Plain.bear) else {
                assertFails { bob.blocks(Plain.ogre to Plain.bear) }
                bob.blocks(Plain.giant to Plain.bear)
            }
        }
    }

    // ---- Mill and surveil

    // CR 603.6a, 701.17a, 109.5: a land played and a creature cast by its controller; neither itself nor an opponent's permanent
    @Test
    fun theAltarMillsEachOpponentForEachOtherPermanent() = scenario(players = 3) {
        alice.lands()
        alice.hand(altar, Plain.elf, "Forest")
        for (player in listOf(alice, bob, carol)) player.library("Island", "Island", "Island", "Island")
        fun milled(count: Int) = expect {
            alice.graveyard.size shouldBe 0
            bob.graveyard.size shouldBe count
            carol.graveyard.size shouldBe count
        }
        alice.casts(altar)
        resolveAll()
        milled(0)
        alice.plays("Forest")
        resolveAll()
        milled(1)
        alice.casts(Plain.elf)
        resolveAll()
        milled(2)
    }

    @Test
    fun theAltarIgnoresOpponentsPermanents() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(altar)
        bob.hand("Forest")
        bob.library("Island", "Island")
        bob.plays("Forest")
        assertEquals(0, state.stack.size)
        expect { bob.library.size shouldBe 2 }
    }

    // CR 701.9b, 701.17a: the target chooses its discards, the caster mills; a hand of one card loses that one
    @Test
    fun theWhisperDiscardsAndMills() {
        for (cards in listOf(3, 1)) scenario(players = 3) {
            alice.lands()
            alice.hand(whisper, "Forest")
            alice.library("Island", "Swamp", "Plains")
            bob.hand("Forest")
            carol.hand(*listOf(Plain.bear, Plain.elf, Plain.ogre).take(cards).toTypedArray())
            alice.casts(whisper, target = "carol")
            resolveAll()
            if (cards == 3) {
                assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
                carol.chooses(Plain.elf, Plain.ogre)
                resolveAll()
            }
            expect {
                carol.hand.names shouldBe if (cards == 3) listOf(Plain.bear) else emptyList()
                carol.graveyard.size shouldBe if (cards == 3) 2 else 1
                alice.graveyard.names.toSet() shouldBe setOf(whisper, "Island", "Swamp")
                alice.hand.size shouldBe 1
                bob.hand.size shouldBe 1
            }
        }
    }

    // CR 603.2c, 701.17a: one Zombie however many creature cards one mill puts there, none without one; entering and attacking
    @Test
    fun sidrassaMakesAZombieForEachMillWithCreatures() {
        for ((first, zombies) in listOf(listOf(Plain.bear, Plain.elf, "Island") to 1, listOf("Island", Plain.heal, Plain.idol) to 0)) scenario {
            alice.lands()
            alice.hand(sidrassa)
            alice.library(*first.toTypedArray(), "Swamp", "Swamp")
            alice.casts(sidrassa)
            resolveAll()
            assertEquals(zombies, tokens(zombie).size)
            expect { alice.graveyard.names.toSet() shouldBe first.toSet() }
        }
        scenario {
            alice.battlefield(sidrassa)
            alice.library(Plain.golem, "Island", "Island", "Swamp", "Swamp")
            attackBob(sidrassa)
            resolveAll()
            assertEquals(1, tokens(zombie).size)
            expect {
                zombie.power shouldBe 2
                zombie.colors shouldBe listOf(Color.Black)
                zombie.tapped shouldBe false
                alice.library.size shouldBe 2
            }
        }
    }

    // CR 404.1, 603.2: only creature cards from its controller's library to their graveyard: not an opponent's milled card, a discard or a death
    @Test
    fun sidrassaIgnoresOtherCreatureCards() = scenario {
        alice.lands()
        alice.battlefield(sidrassa, altar, Plain.elf)
        alice.hand("Forest", Plain.doom)
        bob.library(Plain.bear, Plain.bear)
        alice.plays("Forest")
        resolveAll()
        alice.casts(Plain.doom, target = Plain.elf)
        resolveAll()
        expect {
            bob.graveyard.names shouldBe listOf(Plain.bear)
            alice.graveyard has Plain.elf
        }
        assertEquals(0, tokens(zombie).size)
    }

    // CR 503.1a, 701.25a: in its controller's upkeep only; a creature card surveilled away came from the library, so Sidrassa makes a Zombie
    @Test
    fun theAscendancySurveilsTwoInYourUpkeep() {
        for (binned in listOf(listOf(Plain.bear), listOf("Island"), listOf(Plain.bear, "Island"), emptyList())) scenario {
            alice.battlefield(ascendancy, sidrassa)
            alice.library(Plain.bear, "Island", "Forest", "Forest")
            bob.library("Swamp", "Swamp", "Swamp")
            advanceTo(TurnStep.Upkeep, turn = 2)
            assertEquals(0, state.stack.size)
            advanceTo(TurnStep.Upkeep, turn = 3)
            resolveAll()
            assertEquals(setOf(card(Plain.bear), card("Island")), decision<Decision.ChooseObjects>().options.toSet())
            alice.chooses(*binned.toTypedArray())
            playOut()
            expect {
                alice.graveyard.names.toSet() shouldBe binned.toSet()
                alice.library.size shouldBe 4 - binned.size
            }
            assertEquals(if (Plain.bear in binned) 1 else 0, tokens(zombie).size)
        }
    }

    // ---- Banners

    // CR 106.1, 605.3a, 602.2b, 118.3: each of its three colours and no other, or a card for the three; tapped for mana it can't also be sacrificed
    @Test
    fun eachPennantMakesItsThreeColoursOrACard() {
        val lands = mapOf("W" to "Plains", "U" to "Island", "B" to "Swamp", "R" to "Mountain", "G" to "Forest")
        for ((name, letters) in mapOf("Dune Pennant" to "WBG", "River Pennant" to "URW", "Warband Pennant" to "RWB",
            "Marsh Pennant" to "BGU", "Glacier Pennant" to "GUR")) {
            val (a, b, c) = letters.map { it.toString() }
            val banner = pennant(name, a, b, c)
            val colours = letters.map { Color.of(it)!! }
            val basics = letters.map { lands.getValue(it.toString()) }.toTypedArray()
            for (colour in colours) scenario {
                alice.battlefield(banner, *basics)
                alice.activates(banner)
                assertEquals(colours.toSet(), decision<Decision.ChooseColor>().among.toSet())
                answer(arcanum.engine.decision.Answer.ColorChoice(colour))
                expect {
                    alice.pool.map { it.color } shouldBe listOf(colour)
                    banner.tapped shouldBe true
                }
                assertFails { alice.activates(banner, ability = 1) }
            }
            scenario {
                alice.battlefield(banner, *basics)
                alice.library("Island", "Swamp")
                alice.activates(banner, ability = 1)
                expect { banner.zone shouldBe Zone.Graveyard }
                resolveAll()
                expect { alice.hand.names shouldBe listOf("Island") }
            }
        }
    }

    // ---- The land

    // CR 105.2c, 708.2a, 608.2h: an artifact creature and a face-down one; not a coloured one, a noncreature artifact or an opponent's
    @Test
    fun theCryptCountsColorlessCreatures() {
        for (response in listOf(false, true)) scenario {
            alice.lands()
            alice.battlefield(crypt, Plain.golem, Plain.bear, Plain.idol)
            alice.battlefield(adept, faceDown = true)
            alice.hand(Plain.doom)
            bob.battlefield(Plain.golem)
            alice.activates(crypt, ability = 1)
            if (response) alice.casts(Plain.doom, target = adept)
            resolveAll()
            expect {
                alice.life shouldBe if (response) 21 else 22
                crypt.tapped shouldBe true
            }
        }
    }
}
