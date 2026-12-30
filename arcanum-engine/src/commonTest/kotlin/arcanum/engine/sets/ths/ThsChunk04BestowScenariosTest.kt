package arcanum.engine.sets.ths

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.sets.ths.ThsPlain.votary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Chunk 4 of THS: bestow (CR 702.103). What each card does as a creature, as an Aura on your or another player's creature, and once that creature is gone. */
class ThsChunk04BestowScenariosTest {
    private fun bestower(name: String, cost: String, subtypes: String, pt: String, bestow: String, vararg lines: String): String =
        Cards.invent(name, cost, "Enchantment Creature — $subtypes", (listOf("Bestow $bestow (If you cast this card for its bestow cost, it's an Aura " +
            "spell with enchant creature. It becomes a creature again if it's not attached.)") + lines).joinToString("\n"), pt)

    private val howler = bestower("Gravemoor Howler", "{1}{B}{B}", "Horror", "0/0", "{2}{B}{B}",
        "This creature and enchanted creature each get +X/+X, where X is the number of creature cards in all graveyards.")
    private val venomwick = bestower("Venomwick Shade", "{1}{B}", "Spirit", "1/1", "{4}{B}",
        "Deathtouch (Any amount of damage this deals to a creature is enough to destroy it.)", "Enchanted creature gets +1/+1 and has deathtouch.")
    private val boonbringer = Cards.invent("Glade Boonbringer", "{1}{G}{G}", "Enchantment Creature — Satyr", """
        Flash
        Bestow {3}{G}{G} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached.)
        Enchanted creature gets +4/+2.
    """, "4/2")
    private val lantern = bestower("Grotto Lantern Nymph", "{3}{B}", "Nymph", "2/2", "{5}{B}",
        "Intimidate (This creature can't be blocked except by artifact creatures and/or creatures that share a color with it.)",
        "Enchanted creature gets +2/+2 and has intimidate.")
    private val lawgiver = bestower("Empyrean Lawgiver", "{3}{W}{W}", "Archon", "4/4", "{5}{W}{W}",
        "Flying, first strike", "Enchanted creature gets +4/+4 and has flying and first strike.")
    private val riverEnvoy = bestower("Envoy of the Fifth River", "{3}{B}", "Snake", "3/3", "{5}{B}",
        "Discard a creature card: This creature gets +2/+2 until end of turn. If this permanent is an Aura, enchanted creature gets +2/+2 until end of turn instead.",
        "Enchanted creature gets +3/+3.")
    private val sunEnvoy = bestower("Envoy of the Noon Sun", "{3}{W}", "Elk", "3/3", "{6}{W}",
        "Whenever this creature or enchanted creature attacks, tap target creature an opponent controls.", "Enchanted creature gets +3/+3.")
    private val dawnwick = bestower("Dawnwick Shade", "{W}", "Spirit", "1/1", "{3}{W}",
        "Lifelink (Damage dealt by this creature also causes you to gain that much life.)", "Enchanted creature gets +1/+1 and has lifelink.")
    private val boughcrown = bestower("Boughcrown Nymph", "{1}{G}", "Nymph Dryad", "2/2", "{3}{G}", "Reach", "Enchanted creature gets +2/+2 and has reach.")
    private val cloudspring = bestower("Cloudspring Nymph", "{2}{U}", "Nymph", "2/2", "{4}{U}", "Flying", "Enchanted creature gets +2/+2 and has flying.")
    private val woodEnvoy = bestower("Envoy of the Deep Wood", "{3}{G}", "Cat", "3/3", "{5}{G}", "Trample", "Enchanted creature gets +3/+3 and has trample.")
    private val wakeful = bestower("Wakeful Meadow Nymph", "{2}{W}", "Nymph", "2/2", "{4}{W}", "Vigilance", "Enchanted creature gets +2/+2 and has vigilance.")
    private val forgeEnvoy = bestower("Envoy of the Hammer Forge", "{3}{R}", "Ox", "3/3", "{6}{R}",
        "Menace (This creature can't be blocked except by two or more creatures.)", "Enchanted creature gets +3/+3 and has menace.")
    private val cragpoint = bestower("Cragpoint Nymph", "{2}{R}", "Nymph", "2/2", "{5}{R}", "First strike", "Enchanted creature gets +2/+2 and has first strike.")
    private val tideEnvoy = bestower("Envoy of the Far Tides", "{3}{U}", "Crab", "3/3", "{5}{U}",
        "Whenever this creature or enchanted creature deals combat damage to a player, draw a card.", "Enchanted creature gets +3/+3.")

    private val mourner = Cards.invent("Asphodel Mourner", "{B}", "Creature — Human", "", "1/1")
    private val sentinel = Cards.invent("Bronze Sentinel of Akros", "{3}", "Artifact Creature — Golem", "", "2/2")
    private val roc = Cards.invent("Skyreach Roc", "{5}{U}", "Creature — Bird", "Flying", "6/5")

    /** Lands of Alice's for any bestow cost here and a black spell after it, and a library for everybody. */
    private fun Scenario.ready() {
        for (land in listOf("Plains", "Island", "Mountain", "Forest")) alice.battlefield(land, land)
        alice.battlefield(*Array(5) { "Swamp" })
        players.forEach { it.library("Island", "Island", "Island") }
    }

    /** Alice casts [name] from her hand for its bestow cost, enchanting [on], and it resolves. */
    private fun Scenario.bestows(name: String, on: String) {
        alice.casts(name, way = alternativeOf(name, Keyword.Bestow.Kind), target = on)
        playOut()
    }
    private fun Scenario.destroys(name: String) {
        alice.casts(unmaking, target = name)
        playOut()
    }

    // ---- X for both

    // CR 613.4c, 611.3a: creature cards of all three graveyards, no other cards; one more as a creature dies
    @Test
    fun howlerCountsEveryGraveyardAllTheTime() = scenario(players = 3) {
        ready()
        alice.hand(howler, unmaking)
        alice.graveyard(calf, "Forest")
        bob.graveyard(ogre, votary)
        carol.battlefield(behemoth)
        alice.casts(howler)
        playOut()
        expect {
            howler.power shouldBe 3
            howler.toughness shouldBe 3
        }
        destroys(behemoth)
        expect {
            howler.power shouldBe 4
            howler.toughness shouldBe 4
            behemoth.zone shouldBe Zone.Graveyard
        }
    }

    // CR 704.5f: 0/0 as printed with no creature card in a graveyard
    @Test
    fun howlerAloneDies() = scenario {
        ready()
        alice.hand(howler)
        bob.graveyard("Forest")
        alice.casts(howler)
        playOut()
        expect { howler.zone shouldBe Zone.Graveyard }
    }

    // CR 702.103b, f: +X/+X for the enchanted creature; when it dies the Howler is a creature again and counts it too
    @Test
    fun howlerBestowedAndAfterwards() = scenario(players = 3) {
        ready()
        alice.hand(howler, unmaking)
        bob.battlefield(calf, ogre)
        carol.graveyard(votary, behemoth)
        bestows(howler, on = calf)
        expect {
            (CardType.Creature in howler.types) shouldBe false
            calf.power shouldBe 4
            calf.toughness shouldBe 4
            ogre.power shouldBe 4
        }
        destroys(calf)
        expect {
            howler.zone shouldBe Zone.Battlefield
            (CardType.Creature in howler.types) shouldBe true
            howler.power shouldBe 3
            howler.toughness shouldBe 3
        }
    }

    // ---- "This creature or enchanted creature"

    // CR 508.3a: it attacks as a creature; only an opponent's creature can be the target
    @Test
    fun sunEnvoyAttacksItself() = scenario(players = 3) {
        ready()
        alice.battlefield(sunEnvoy, calf)
        bob.battlefield(ogre)
        carol.battlefield(behemoth)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sunEnvoy, defender = "bob")
        playOut(calf, behemoth)
        expect {
            behemoth.tapped shouldBe true
            ogre.tapped shouldBe false
            calf.tapped shouldBe false
        }
    }

    // CR 109.5, 603.3d: on Bob's creature, attacking Carol, its controller Alice chooses a creature of one of her opponents, Bob's among them
    @Test
    fun sunEnvoyOnAnotherPlayersCreature() = scenario(players = 3) {
        ready()
        alice.battlefield(votary)
        alice.hand(sunEnvoy)
        bob.battlefield(calf, ogre)
        carol.battlefield(behemoth)
        bestows(sunEnvoy, on = calf)
        expect { calf.power shouldBe 5 }
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(calf, defender = "carol")
        val choice = decision<Decision.Targets>()
        assertEquals(alice.id, choice.player)
        assertEquals(setOf(target(calf), target(ogre), target(behemoth)), choice.options.toSet())
        playOut(behemoth)
        expect {
            behemoth.tapped shouldBe true
            votary.tapped shouldBe false
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { carol.life shouldBe 15 }
    }

    // CR 510.3a, 109.5: as a creature; on Bob's creature Alice draws, whoever is dealt the damage, and Bob doesn't
    @Test
    fun tideEnvoyDrawsForItsController() {
        scenario {
            ready()
            alice.battlefield(tideEnvoy, calf)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(tideEnvoy, calf)
            advanceTo(TurnStep.CombatDamage)
            playOut()
            assertEquals(listOf<String?>("Island"), alice.hand.names)
            expect { bob.life shouldBe 15 }
        }
        for (attacked in listOf("alice", "carol")) scenario(players = 3) {
            ready()
            alice.hand(tideEnvoy)
            bob.battlefield(calf)
            bestows(tideEnvoy, on = calf)
            advanceTo(TurnStep.DeclareAttackers, turn = 2)
            bob.attacks(calf, defender = attacked)
            advanceTo(TurnStep.CombatDamage)
            playOut()
            assertEquals(listOf<String?>("Island"), alice.hand.names)
            assertEquals(listOf<String?>("Island"), bob.hand.names) // his draw step's
        }
    }

    // ---- Discard a creature card

    // CR 608.2c, 601.2h: as a creature it gets +2/+2 itself, each time; a land can't be discarded for it
    @Test
    fun riverEnvoyPumpsItself() = scenario {
        ready()
        alice.battlefield(riverEnvoy, calf)
        alice.hand("Forest", votary, ogre)
        alice.activates(riverEnvoy, choosing = listOf(votary))
        playOut()
        alice.activates(riverEnvoy)
        playOut()
        expect {
            alice.graveyard has votary
            alice.graveyard has ogre
            riverEnvoy.power shouldBe 7
            riverEnvoy.toughness shouldBe 7
            calf.power shouldBe 2
        }
        assertFailsWith<IllegalArgumentException> { alice.activates(riverEnvoy) }
    }

    // CR 702.103b, 608.2h: an Aura as it resolves: the enchanted creature gets the +2/+2; its creature destroyed in response, the Envoy itself does
    @Test
    fun riverEnvoyIsJudgedAsTheAbilityResolves() {
        for (inResponse in listOf(false, true)) scenario {
            ready()
            alice.battlefield(calf)
            alice.hand(riverEnvoy, votary, unmaking)
            bestows(riverEnvoy, on = calf)
            alice.activates(riverEnvoy, choosing = listOf(votary))
            if (inResponse) alice.casts(unmaking, target = calf)
            playOut()
            expect {
                if (inResponse) {
                    calf.zone shouldBe Zone.Graveyard
                    riverEnvoy.power shouldBe 5
                    riverEnvoy.toughness shouldBe 5
                } else {
                    calf.power shouldBe 7
                    calf.toughness shouldBe 7
                }
            }
        }
    }

    // ---- In combat

    // CR 702.8a, 702.103b, f: flash lets it be bestowed after blocks; the calf trades with the Behemoth and the Satyr stays, a 4/2 creature
    @Test
    fun boonbringerIsBestowedInCombat() = scenario {
        ready()
        alice.battlefield("Forest", calf)
        alice.hand(boonbringer)
        bob.battlefield(behemoth)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(behemoth)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(calf to behemoth)
        bob.passes()
        bestows(boonbringer, on = calf)
        expect {
            calf.power shouldBe 6
            calf.toughness shouldBe 4
        }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has calf
            bob.graveyard has behemoth
            boonbringer.zone shouldBe Zone.Battlefield
            boonbringer.power shouldBe 4
            boonbringer.toughness shouldBe 2
        }
    }

    // CR 702.13b: the enchanted creature is green, so a green or an artifact creature blocks it, and none that shares only the black Aura's colour
    @Test
    fun lanternIntimidatesByTheCreaturesOwnColour() {
        for (blocker in listOf(behemoth, sentinel)) scenario {
            ready()
            alice.battlefield(calf)
            alice.hand(lantern)
            bob.battlefield(mourner, blocker)
            bestows(lantern, on = calf)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(calf)
            advanceTo(TurnStep.DeclareBlockers)
            assertFailsWith<IllegalArgumentException> { bob.blocks(mourner to calf) }
            bob.blocks(blocker to calf)
            advanceTo(TurnStep.EndOfCombat)
            expect { bob.life shouldBe 20 }
        }
    }

    // CR 702.13b: attacking as a creature it is black itself
    @Test
    fun lanternAsACreatureIsBlockedByBlack() = scenario {
        alice.battlefield(lantern)
        bob.battlefield(mourner, behemoth)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lantern)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(behemoth to lantern) }
        bob.blocks(mourner to lantern)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.graveyard has mourner }
    }

    // CR 702.7b, 702.9b: 6/6 with flying and first strike: only the flyer can block it, and it dies before it deals damage
    @Test
    fun lawgiverGivesFlyingAndFirstStrike() = scenario {
        ready()
        alice.battlefield(calf)
        alice.hand(lawgiver)
        bob.battlefield(roc, ogre)
        bestows(lawgiver, on = calf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ogre to calf) }
        bob.blocks(roc to calf)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has roc
            alice.battlefield has calf
        }
    }

    // CR 702.2b: a 3/3 with deathtouch destroys the 5/5 that blocks it
    @Test
    fun venomwickGivesDeathtouch() = scenario {
        ready()
        alice.battlefield(calf)
        alice.hand(venomwick)
        bob.battlefield(behemoth)
        bestows(venomwick, on = calf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(behemoth to calf)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard has behemoth
            alice.graveyard has calf
            venomwick.power shouldBe 1
        }
    }

    // CR 702.15b: the enchanted creature's controller gains the life, not the Aura's
    @Test
    fun dawnwickGivesLifeToTheCreaturesController() = scenario(players = 3) {
        ready()
        alice.hand(dawnwick)
        bob.battlefield(calf)
        bestows(dawnwick, on = calf)
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(calf, defender = "carol")
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 23
            carol.life shouldBe 17
        }
    }

    // CR 702.111b: the enchanted creature can't be blocked by one creature
    @Test
    fun forgeEnvoyGivesMenace() = scenario {
        ready()
        alice.battlefield(calf)
        alice.hand(forgeEnvoy)
        bob.battlefield(ogre, votary)
        bestows(forgeEnvoy, on = calf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ogre to calf) }
    }

    // CR 702.103b, f, 613.1f, 613.4c: each gives its bonus and keywords as an Aura and is a creature with its own once the enchanted one dies
    @Test
    fun eachIsAnAuraThenACreature() {
        val cards = listOf(
            Triple(venomwick, 1, listOf(Keyword.Deathtouch.kind)),
            Triple(lantern, 2, listOf(Keyword.Intimidate.kind)),
            Triple(lawgiver, 4, listOf(Keyword.Flying.kind, Keyword.FirstStrike.kind)),
            Triple(dawnwick, 1, listOf(Keyword.Lifelink.kind)),
            Triple(boughcrown, 2, listOf(Keyword.Reach.kind)),
            Triple(cloudspring, 2, listOf(Keyword.Flying.kind)),
            Triple(woodEnvoy, 3, listOf(Keyword.Trample.kind)),
            Triple(wakeful, 2, listOf(Keyword.Vigilance.kind)),
            Triple(forgeEnvoy, 3, listOf(Keyword.Menace.kind)),
            Triple(cragpoint, 2, listOf(Keyword.FirstStrike.kind)),
        )
        for ((name, size, keywords) in cards) scenario {
            ready()
            alice.battlefield(calf)
            alice.hand(name, unmaking)
            bestows(name, on = calf)
            expect {
                (CardType.Creature in name.types) shouldBe false
                calf.power shouldBe 2 + size
                calf.toughness shouldBe 2 + size
                keywords.forEach { calf hasKeyword it }
            }
            destroys(calf)
            expect {
                name.zone shouldBe Zone.Battlefield
                (CardType.Creature in name.types) shouldBe true
                name.power shouldBe size
                name.toughness shouldBe size
                keywords.forEach { name hasKeyword it }
            }
        }
    }

    // CR 302.6: yours since the turn began, though an Aura then: it can attack the turn it becomes a creature
    @Test
    fun anAuraYouHadAttacksAtOnce() = scenario {
        ready()
        alice.battlefield(calf)
        alice.hand(cloudspring, unmaking)
        bestows(cloudspring, on = calf)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        destroys(calf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cloudspring)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }
}
