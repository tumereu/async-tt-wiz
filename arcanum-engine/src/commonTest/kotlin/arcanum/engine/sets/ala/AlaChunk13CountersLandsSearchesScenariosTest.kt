package arcanum.engine.sets.ala

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.chooseNone
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.bng.untapsForAlice
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ALA chunk 13 in play: the invented names carry the oracle text of Esper Battlemage, Algae Gharial, Rockslide Elemental, Kresh the Bloodbraided,
 * Mighty Emergence, Soul's Might, Feral Hydra, the five tapped three-color lands, Archdemon of Unx, Ranger of Eos, Invincible Hymn, Filigree Sages,
 * Tezzeret the Seeker and Stoic Angel. Scavenger Drake is a parser test only.
 */
class AlaChunk13CountersLandsSearchesScenariosTest {
    private val battlemage = Cards.invent("Battlemage of the Sunken Archive", "{2}{U}", "Artifact Creature — Human Wizard", """
        {W}, {T}: Prevent the next 2 damage that would be dealt to you this turn.
        {B}, {T}: Target creature gets -1/-1 until end of turn.
    """, "2/2")
    private val gharial = Cards.invent("Mirefed Gharial", "{3}{G}", "Creature — Crocodile", """
        Shroud (This creature can't be the target of spells or abilities.)
        Whenever another creature dies, you may put a +1/+1 counter on this creature.
    """, "1/1")
    private val scree = Cards.invent("Scree Elemental", "{2}{R}", "Creature — Elemental", """
        First strike
        Whenever another creature dies, you may put a +1/+1 counter on this creature.
    """, "1/1")
    private val kaelith = Cards.invent("Kaelith the Scarbound", "{2}{B}{R}{G}", "Legendary Creature — Human Warrior",
        "Whenever another creature dies, you may put X +1/+1 counters on Kaelith, where X is that creature's power.", "3/3")
    private val arrival = Cards.invent("Thunderous Arrival", "{2}{G}", "Enchantment",
        "Whenever a creature you control with power 5 or greater enters, you may put two +1/+1 counters on it.")
    private val swell = Cards.invent("Swell of Sinew", "{4}{G}", "Sorcery", "Put X +1/+1 counters on target creature, where X is that creature's power.")
    private val hydra = Cards.invent("Hydra of the Common Well", "{X}{G}", "Creature — Hydra Beast", """
        This creature enters with X +1/+1 counters on it.
        {3}: Put a +1/+1 counter on this creature. Any player may activate this ability.
    """, "0/0")
    private val tappedLands = listOf(
        Triple("Spirefen Sanctum", "{W}, {U}, or {B}", setOf(Color.White, Color.Blue, Color.Black)),
        Triple("Ashen Necropolis", "{U}, {B}, or {R}", setOf(Color.Blue, Color.Black, Color.Red)),
        Triple("Thornsun Shrine", "{R}, {G}, or {W}", setOf(Color.Red, Color.Green, Color.White)),
        Triple("Emberfang Wilds", "{B}, {R}, or {G}", setOf(Color.Black, Color.Red, Color.Green)),
        Triple("Tidewind Citadel", "{G}, {W}, or {U}", setOf(Color.Green, Color.White, Color.Blue)),
    ).map { (name, mana, colors) -> Cards.invent(name, null, "Land", "This land enters tapped.\n{T}: Add $mana.") to colors }
    private val archdemon = Cards.invent("Archdemon of Vael", "{5}{B}{B}", "Creature — Demon", """
        Flying, trample
        At the beginning of your upkeep, sacrifice a non-Zombie creature, then create a 2/2 black Zombie creature token.
    """, "6/6")
    private val warden = Cards.invent("Warden of Small Oaths", "{3}{W}", "Creature — Human Soldier Ranger",
        "When this creature enters, you may search your library for up to two creature cards with mana value 1 or less, reveal them, put them into your hand, then shuffle.", "3/2")
    private val hymn = Cards.invent("Uncounted Hymn", "{6}{W}{W}", "Sorcery", "Count the number of cards in your library. Your life total becomes that number.")
    private val tinkers = Cards.invent("Filigree Tinkers", "{3}{U}", "Artifact Creature — Vedalken Wizard", "{2}{U}: Untap target artifact.", "2/3")
    private val maelis = Cards.invent("Maelis the Relic Seeker", "{3}{U}{U}", "Legendary Planeswalker — Tezzeret", """
        [+1]: Untap up to two target artifacts.
        [−X]: Search your library for an artifact card with mana value X or less, put it onto the battlefield, then shuffle.
        [−5]: Artifacts you control become artifact creatures with base power and toughness 5/5 until end of turn.
    """, loyalty = "4")
    private val angel = Cards.invent("Angel of Held Breath", "{1}{G}{W}{U}", "Creature — Angel", """
        Flying, vigilance
        Players can't untap more than one creature during their untap steps.
    """, "3/4")

    private val rat = Cards.invent("Ala13 Rat", "{B}", "Creature — Rat", "", "1/1")
    private val bear = Cards.invent("Ala13 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Ala13 Ox", "{1}{W}", "Creature — Ox", "", "1/4")
    private val ogre = Cards.invent("Ala13 Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val giant = Cards.invent("Ala13 Giant", "{4}{R}", "Creature — Giant", "", "5/5")
    private val ghoul = Cards.invent("Ala13 Ghoul", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val cleric = Cards.invent("Ala13 Cleric", "{W}", "Creature — Human Cleric", "Whenever you gain life, put a +1/+1 counter on this creature.", "1/1")
    private val golem = Cards.invent("Ala13 Golem", "{3}", "Artifact Creature — Golem", "", "3/3")
    private val trinket = Cards.invent("Ala13 Trinket", "{1}", "Artifact", "")
    private val bauble = Cards.invent("Ala13 Bauble", "{2}", "Artifact", "")
    private val vault = Cards.invent("Ala13 Vault", null, "Artifact Land", "{T}: Add {C}.")
    private val helm = Cards.invent("Ala13 Helm", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+1.\nEquip {1}")
    private val manacles = Cards.invent("Ala13 Manacles", "{1}{U}", "Enchantment — Aura",
        "Enchant creature\nEnchanted creature doesn't untap during its controller's untap step.")
    private val notes = Cards.invent("Ala13 Notes", "{U}", "Sorcery", "Draw a card.")
    private val spark = Cards.invent("Ala13 Spark", "{R}", "Instant", "Ala13 Spark deals 3 damage to any target.")
    private val slay = Cards.invent("Ala13 Slay", "{B}", "Instant", "Destroy target creature.")
    private val wither = Cards.invent("Ala13 Wither", "{B}", "Instant", "Target creature gets -2/-2 until end of turn.")
    private val cull = Cards.invent("Ala13 Cull", "{B}", "Sorcery", "Destroy all creatures with power 2 or less.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val loyal = CounterKind.Loyalty

    private fun lands(name: String, count: Int) = Array(count) { name }

    /** What the open object choice offers, by name. */
    private fun Scenario.choices() = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet()

    /** The permanents the open target decision offers, by name. */
    private fun Scenario.offered() = decision<Decision.Targets>().options.map { nameOf(state.objOrThrow((it as TargetRef.Object).id)) }.toSet()

    /** The others pass until [player] has priority. */
    private fun Scenario.untilPriority(player: ScenarioPlayer) {
        while (state.priority.holder != player.id) passPriority()
    }

    // ---- Battlemage of the Sunken Archive (Esper Battlemage)

    // CR 615.7: the next 2 damage to Alice, from any source; not Carol's, and only once
    @Test
    fun theBattlemageShieldsItsControllerOnly() = scenario(players = 3) {
        alice.battlefield(battlemage, "Plains", "Swamp")
        bob.battlefield(*lands("Mountain", 3))
        bob.hand(spark, spark, spark)
        alice.activates(battlemage, ability = 0)
        // CR 118.3: tapped for the one, it can't pay {T} for the other
        assertFalse(battlemage in activatable(alice))
        allPass()
        listOf("carol", "alice", "alice").forEach { target ->
            untilPriority(bob)
            bob.casts(spark, target = target)
            allPass()
        }
        expect {
            carol.life shouldBe 17
            alice.life shouldBe 16
        }
    }

    // CR 611.2a, 704.5f
    @Test
    fun theBattlemageShrinksACreature() {
        for ((victim, survives) in listOf(ox to true, rat to false)) scenario {
            alice.battlefield(battlemage, "Swamp")
            bob.battlefield(victim)
            alice.activates(battlemage, ability = 1, target = victim)
            allPass()
            expect {
                if (survives) listOf(victim.power, victim.toughness) shouldBe listOf(0, 3) else bob.graveyard has victim
            }
        }
    }

    // ---- Mirefed Gharial, Scree Elemental (Algae Gharial, Rockslide Elemental)

    // CR 603.2c, 603.5: each creature that dies, whoever controlled it, triggers on its own; each counter is Alice's choice
    @Test
    fun eachDeathIsAskedAbout() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.battlefield(scree, counters = listOf(p1p1 to 2))
        alice.hand(cull)
        bob.battlefield(bear)
        carol.battlefield(rat, ogre)
        alice.casts(cull)
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        may(true)
        resolveAll()
        may(false)
        resolveAll()
        assertNull(pending)
        expect {
            scree.counters(p1p1) shouldBe 3
            listOf(scree.power, scree.toughness) shouldBe listOf(4, 4)
            carol.battlefield has ogre
        }
    }

    // CR 603.10a, 400.7: dying with the others it triggers, and the card in the graveyard gets no counter
    @Test
    fun aGharialThatDiesWithTheOthersStaysDead() = scenario {
        alice.battlefield(gharial, "Swamp")
        alice.hand(cull)
        bob.battlefield(bear)
        alice.casts(cull)
        playOut()
        assertNull(pending)
        expect {
            alice.graveyard has gharial
            bob.graveyard has bear
            stack.isEmpty()
        }
    }

    // CR 702.18a: not even its controller's spell
    @Test
    fun theGharialCantBeTargeted() = scenario {
        alice.battlefield(gharial, "Swamp")
        alice.hand(slay)
        bob.battlefield(bear, rat)
        alice.casts(slay)
        assertEquals(setOf<String?>(bear, rat), offered())
        targets(rat)
        payIfAsked()
        resolveAll()
        may(true)
        expect { gharial.counters(p1p1) shouldBe 1 }
    }

    // ---- Kaelith the Scarbound (Kresh the Bloodbraided)

    // CR 603.10a, 608.2h: the power the creature last had, its counter included
    @Test
    fun kaelithGrowsByThePowerOfTheDead() = scenario(players = 3) {
        alice.battlefield(kaelith, "Swamp")
        alice.hand(slay)
        carol.battlefield(ogre, counters = listOf(p1p1 to 1))
        alice.casts(slay, target = ogre)
        resolveAll()
        may(true)
        expect {
            kaelith.counters(p1p1) shouldBe 5
            listOf(kaelith.power, kaelith.toughness) shouldBe listOf(8, 8)
        }
    }

    // CR 107.1b: a power of -1 counts as 0
    @Test
    fun aCreatureWithNegativePowerGivesKaelithNothing() = scenario {
        alice.battlefield(kaelith, "Swamp")
        alice.hand(wither)
        bob.battlefield(rat)
        alice.casts(wither, target = rat)
        playOut()
        assertNull(pending)
        expect {
            bob.graveyard has rat
            kaelith.counters(p1p1) shouldBe 0
            kaelith.power shouldBe 3
        }
    }

    // ---- Thunderous Arrival (Mighty Emergence)

    // CR 603.6a, 614.12: power as it is on the battlefield, the counters it enters with included: 5 triggers, 4 doesn't
    @Test
    fun theArrivalSeesTheCountersACreatureEntersWith() {
        for (x in listOf(4, 5)) scenario {
            alice.battlefield(arrival, *lands("Forest", x + 1))
            alice.hand(hydra)
            alice.casts(hydra, x = x)
            resolveAll()
            if (x == 5) may(true)
            assertNull(pending)
            expect { hydra.counters(p1p1) shouldBe if (x == 5) 7 else 4 }
        }
    }

    // CR 603.4: no "if", so the power isn't checked again when the ability resolves
    @Test
    fun aCreatureShrunkInResponseStillGetsTheCounters() = scenario {
        alice.battlefield(arrival, *lands("Mountain", 5))
        alice.hand(giant)
        bob.battlefield("Swamp")
        bob.hand(wither)
        alice.casts(giant)
        allPass()
        untilPriority(bob)
        bob.casts(wither, target = giant)
        allPass()
        expect { giant.power shouldBe 3 }
        resolveAll()
        may(true)
        expect { listOf(giant.power, giant.toughness) shouldBe listOf(5, 5) }
    }

    // CR 109.5: "a creature you control", not an opponent's
    @Test
    fun anOpponentsGiantIsNoArrival() = scenario(players = 3) {
        alice.battlefield(arrival)
        turn(number = 2, active = bob)
        bob.battlefield(*lands("Mountain", 5))
        bob.hand(giant)
        bob.casts(giant)
        resolveAll()
        assertNull(pending)
        expect {
            giant.counters(p1p1) shouldBe 0
            stack.isEmpty()
        }
    }

    // ---- Swell of Sinew (Soul's Might)

    // CR 608.2h: X is the power as the spell resolves: 4, less the 2 taken in response
    @Test
    fun theSwellCountsThePowerAsItResolves() = scenario {
        alice.battlefield(ogre, *lands("Forest", 5))
        alice.hand(swell)
        bob.battlefield("Swamp")
        bob.hand(wither)
        alice.casts(swell, target = ogre)
        untilPriority(bob)
        bob.casts(wither, target = ogre)
        resolveAll()
        expect {
            ogre.counters(p1p1) shouldBe 2
            ogre.power shouldBe 4
        }
    }

    // ---- Hydra of the Common Well (Feral Hydra)

    // CR 602.2: Carol activates it on Alice's turn with her own mana; the counter goes on Alice's Hydra
    @Test
    fun anyPlayerMayFeedTheHydra() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 3))
        alice.hand(hydra)
        carol.battlefield(*lands("Island", 3))
        alice.casts(hydra, x = 2)
        resolveAll()
        expect { listOf(hydra.power, hydra.toughness) shouldBe listOf(2, 2) }
        untilPriority(carol)
        assertTrue(hydra in activatable(carol))
        carol.activates(hydra)
        allPass()
        expect {
            listOf(hydra.power, hydra.toughness) shouldBe listOf(3, 3)
            hydra.controller shouldBe alice.id
            "Island".tapped shouldBe true
        }
    }

    // CR 704.5f
    @Test
    fun aHydraForNothingDies() = scenario {
        alice.battlefield("Forest")
        alice.hand(hydra)
        alice.casts(hydra, x = 0)
        resolveAll()
        expect { alice.graveyard has hydra }
    }

    // ---- The five lands that enter tapped (Arcane Sanctum and the others)

    // CR 614.1d: played tapped, its mana waits; CR 106.1: an untapped one gives one mana of any of its three colors
    @Test
    fun theLandsEnterTappedAndMakeThreeColors() {
        for ((land, colors) in tappedLands) {
            scenario {
                alice.hand(land)
                alice.plays(land)
                assertFalse(land in activatable(alice), land)
                expect {
                    alice.battlefield has land
                    land.tapped shouldBe true
                }
            }
            for (color in colors) scenario {
                alice.battlefield(land)
                alice.activates(land)
                assertEquals(colors, decision<Decision.ChooseColor>().among.toSet(), land)
                answer(Answer.ColorChoice(color))
                assertEquals(listOf<Color?>(color), alice.pool.map { it.color }, land)
                expect { land.tapped shouldBe true }
            }
        }
    }

    // ---- Archdemon of Vael (Archdemon of Unx)

    // CR 701.21a: one of Alice's own non-Zombie creatures, the Archdemon itself among them
    @Test
    fun theArchdemonTakesACreatureThatIsntAZombie() = scenario(players = 3) {
        alice.battlefield(archdemon, bear, ghoul, trinket)
        bob.battlefield(ogre)
        untapsForAlice(players = 3)
        resolveAll()
        assertEquals(setOf<String?>(archdemon, bear), choices())
        alice.chooses(bear)
        assertEquals(1, tokens("Zombie Token").size)
        expect {
            alice.graveyard.names shouldBe listOf(bear)
            alice.battlefield has archdemon
            bob.battlefield has ogre
            "Zombie Token".colors shouldBe listOf(Color.Black)
            "Zombie Token".subtypes shouldBe listOf(Subtype("Zombie"))
            listOf("Zombie Token".power, "Zombie Token".toughness) shouldBe listOf(2, 2)
        }
    }

    // CR 609.3: with nothing to sacrifice the Zombie is created all the same
    @Test
    fun withNothingToSacrificeTheZombieStillComes() = scenario {
        alice.battlefield(archdemon, ghoul, "Swamp")
        alice.hand(slay)
        untapsForAlice()
        alice.casts(slay, target = archdemon)
        resolveAll()
        assertNull(pending)
        expect {
            alice.graveyard has archdemon
            alice.battlefield has ghoul
        }
        assertEquals(1, tokens("Zombie Token").size)
    }

    // ---- Warden of Small Oaths (Ranger of Eos)

    private fun Scenario.reveals() = applied.filterIsInstance<Change.Happened>().map { it.event }.filterIsInstance<GameEvent.Revealed>()

    // CR 701.23a, 202.3e: creature cards with mana value 0 or 1 (an X in a library is 0); both revealed and put into the hand
    @Test
    fun theWardenFindsTwoSmallCreatures() = scenario {
        alice.battlefield(*lands("Plains", 4))
        alice.hand(warden)
        alice.library(bear, rat, notes, hydra, cleric, trinket)
        alice.casts(warden)
        resolveAll()
        may(true)
        assertEquals(setOf<String?>(rat, hydra, cleric), choices())
        assertEquals(0 to 2, decision<Decision.ChooseObjects>().let { it.min to it.max })
        alice.chooses(rat, hydra)
        assertTrue(reveals().isNotEmpty(), "the cards are revealed")
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(rat, hydra)
            alice.library.names.toSet() shouldBe setOf<String?>(bear, notes, cleric, trinket)
        }
    }

    // CR 701.23b: none found is allowed; 603.5: nor need she search at all
    @Test
    fun theWardenMayFindNothing() {
        for (searches in listOf(true, false)) scenario {
            alice.battlefield(*lands("Plains", 4))
            alice.hand(warden)
            alice.library(rat, cleric)
            alice.casts(warden)
            resolveAll()
            may(searches)
            if (searches) chooseNone()
            assertNull(pending)
            expect {
                alice.hand.isEmpty()
                alice.library.size shouldBe 2
            }
        }
    }

    // ---- Uncounted Hymn (Invincible Hymn)

    // CR 119.5: becoming 7 from 3 is gaining 4 life, once; only her own library counts
    @Test
    fun theHymnRaisesALowLifeTotal() = scenario(players = 3) {
        alice.battlefield(cleric, *lands("Plains", 8))
        alice.life = 3
        alice.hand(hymn)
        alice.library(*lands("Island", 7))
        bob.library(*lands("Swamp", 2))
        alice.casts(hymn)
        resolveAll()
        expect {
            alice.life shouldBe 7
            bob.life shouldBe 20
            cleric.counters(p1p1) shouldBe 1
        }
    }

    // CR 119.5, 704.5a: fewer cards than life is losing life, and an empty library is a life total of 0
    @Test
    fun theHymnCanLowerALifeTotal() {
        for (cards in listOf(2, 0)) scenario(players = 3) {
            alice.battlefield(cleric, *lands("Plains", 8))
            alice.hand(hymn)
            alice.library(*lands("Island", cards))
            alice.casts(hymn)
            resolveAll()
            assertEquals(cards == 0, state.player(alice.id).lost)
            if (cards == 2) expect {
                alice.life shouldBe 2
                cleric.counters(p1p1) shouldBe 0
            }
        }
    }

    // ---- Filigree Tinkers (Filigree Sages)

    // CR 115.1: any player's artifact, itself included, no other creature
    @Test
    fun theTinkersUntapAnyArtifact() = scenario(players = 3) {
        alice.battlefield(tinkers, bear, *lands("Island", 3))
        carol.battlefield(golem, trinket, tapped = true)
        alice.activates(tinkers)
        assertEquals(setOf<String?>(tinkers, golem, trinket), offered())
        targets(golem)
        payIfAsked()
        allPass()
        expect {
            golem.tapped shouldBe false
            trinket.tapped shouldBe true
        }
    }

    // ---- Maelis the Relic Seeker (Tezzeret the Seeker)

    // CR 606.4, 115.6: one loyalty more; two artifacts, or none at all
    @Test
    fun maelisUntapsUpToTwoArtifacts() {
        for (chosen in listOf(listOf(trinket, golem), emptyList())) scenario {
            alice.battlefield(maelis, counters = listOf(loyal to 4))
            alice.battlefield(trinket, bauble, bear, tapped = true)
            bob.battlefield(golem, tapped = true)
            alice.activates(maelis, ability = 0)
            assertEquals(setOf<String?>(trinket, bauble, golem), offered())
            targets(*chosen.toTypedArray())
            resolveAll()
            expect {
                maelis.counters(loyal) shouldBe 5
                listOf(trinket, bauble, bear, golem).filter { !it.tapped } shouldBe chosen
            }
        }
    }

    // CR 606.4, 107.3a, 701.23a: X loyalty for an artifact card with mana value X or less, an artifact land's 0 included (CR 202.3a)
    @Test
    fun maelisFindsAnArtifactWorthX() {
        for ((x, findable) in listOf(0 to setOf(vault), 2 to setOf(vault, trinket, bauble), 4 to setOf(vault, trinket, bauble, golem))) scenario {
            alice.battlefield(maelis, counters = listOf(loyal to 4))
            alice.library(golem, bauble, trinket, vault, notes, rat)
            alice.activates(maelis, ability = 1, x = x)
            resolveAll()
            assertEquals(findable.toSet<String?>(), choices())
            val found = findable.last()
            alice.chooses(found)
            assertNull(pending)
            expect {
                alice.battlefield has found
                found.tapped shouldBe false
                alice.library.size shouldBe 5
                // CR 704.5i: all her loyalty spent, she is gone before the ability resolves
                if (x == 4) alice.graveyard has maelis else maelis.counters(loyal) shouldBe 4 - x
            }
        }
    }

    // CR 205.1b, 613.4b-c: base 5/5 under counters, the other types kept; CR 611.2c: the artifacts she controls as it resolves, no later one;
    // CR 301.5c: an Equipment that is a creature comes off
    @Test
    fun maelisBringsHerArtifactsToLife() = scenario {
        alice.battlefield(maelis, counters = listOf(loyal to 5))
        alice.battlefield(golem, counters = listOf(p1p1 to 1))
        alice.battlefield(vault, helm, bear, "Island")
        alice.hand(trinket)
        bob.battlefield(bauble)
        alice.library("Island")
        bob.library("Island")
        attach(helm, bear)
        alice.activates(maelis, ability = 2)
        resolveAll()
        expect {
            alice.graveyard has maelis
            listOf(golem.power, golem.toughness) shouldBe listOf(6, 6)
            golem.subtypes shouldBe listOf(Subtype("Golem"))
            listOf(vault.power, vault.toughness) shouldBe listOf(5, 5)
            vault.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature, CardType.Land)
            listOf(helm.power, helm.toughness) shouldBe listOf(5, 5)
            helm.subtypes shouldBe listOf(Subtype("Equipment"))
            listOf(bear.power, bear.toughness) shouldBe listOf(2, 2)
            bauble.types shouldBe listOf(CardType.Artifact)
        }
        alice.casts(trinket)
        resolveAll()
        expect { trinket.types shouldBe listOf(CardType.Artifact) }
        advanceTo(TurnStep.Upkeep, turn = state.turn.number + 1)
        expect {
            vault.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Land)
            listOf(golem.power, golem.toughness) shouldBe listOf(4, 4)
        }
    }

    // ---- Angel of Held Breath (Stoic Angel)

    /** From the end step of the player before Alice into her untap step, in a three-player game. */
    private fun Scenario.intoAlicesUntapStep() {
        turn(number = 3, active = carol, step = TurnStep.End)
        allPass()
    }

    // CR 502.3: the active player chooses the one creature, an artifact creature among them; her other permanents all untap. Two Angels
    // allow no fewer and ask no more; nobody else's creature untaps
    @Test
    fun onlyTheCreatureAliceChoosesUntaps() = scenario(players = 3) {
        alice.battlefield(bear, ox, golem, trinket, "Forest", tapped = true)
        bob.battlefield(angel)
        carol.battlefield(angel, rat, tapped = true)
        intoAlicesUntapStep()
        val d = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, d.player)
        assertEquals(setOf<String?>(bear, ox, golem), choices())
        assertEquals(1 to 1, d.min to d.max)
        alice.chooses(golem)
        assertNull(pending)
        expect {
            listOf(golem, trinket, "Forest").map { it.tapped } shouldBe listOf(false, false, false)
            listOf(bear, ox, rat).map { it.tapped } shouldBe listOf(true, true, true)
        }
    }

    // CR 502.3: the Angel's own controller too; a creature that doesn't untap anyway isn't the one, and with a single other nothing is asked
    @Test
    fun aCreatureHeldTappedDoesntTakeThePlace() = scenario(players = 3) {
        alice.battlefield(angel)
        alice.battlefield(ogre, bear, tapped = true)
        bob.battlefield(manacles)
        attach(manacles, ogre)
        intoAlicesUntapStep()
        assertNull(pending)
        expect {
            ogre.tapped shouldBe true
            bear.tapped shouldBe false
        }
    }
}
