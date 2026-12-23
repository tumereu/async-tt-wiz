package arcanum.engine.sets.rna

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals

/** RNA chunk 04, played: a mana ability that adds a type its controller's lands could produce, three of it once adapted; an Aura whose
 * addendum enters trigger asks how its spell was cast (in your main phase, in combat, in an opponent's turn, or not cast at all); an
 * addendum spell whose second paragraph doesn't happen when its target is gone; an adapt trigger that keeps a third player's creature
 * tapped through that player's untap step; each of three players shuffling and drawing seven before the addendum puts a card drawn; and
 * a land that makes any type its controller's lands could produce, counted as a land that could produce {C} and read through another
 * such land (sacrificed, or an opponent's read as its own controller's).
 * The other cards are mechanically the same as tested ones (the adapt statics and triggers, rvr chunk 01's addendum spells). */
class RnaChunk04AdaptAddendumScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val druid = Cards.invent("Hatchery Druid", "{1}{G}", "Creature — Elf Druid", """
        {T}: Add one mana of any type that a land you control could produce. If this creature has a +1/+1 counter on it, add three mana of that type instead.
        {3}{G}{G}: Adapt 3. (If this creature has no +1/+1 counters on it, put three +1/+1 counters on it.)
    """, "0/2")
    private val sigil = Cards.invent("Warden's Sigil", "{1}{W}", "Enchantment — Aura", """
        Flash
        Enchant creature
        Enchanted creature gets +1/+2 and has vigilance.
        Addendum — When this Aura enters, if you cast it during your main phase, enchanted creature gains lifelink until end of turn.
    """)
    private val rebuke = Cards.invent("Constable's Rebuke", "{2}{U}", "Instant", """
        Return target creature to its owner's hand.
        Addendum — If you cast this spell during your main phase, draw a card.
    """)
    private val krakenshark = Cards.invent("Krakenshark", "{2}{G}{U}", "Creature — Shark Octopus Crab", """
        {2}{G}{U}: Adapt 1. (If this creature has no +1/+1 counters on it, put a +1/+1 counter on it.)
        Whenever one or more +1/+1 counters are put on this creature, tap target creature an opponent controls. That creature doesn't untap during its controller's next untap step.
    """, "4/4")
    private val mandate = Cards.invent("Crisis Mandate", "{5}{W}{U}", "Instant", """
        Each player shuffles their hand and graveyard into their library, then draws seven cards. Exile Crisis Mandate.
        Addendum — If you cast this spell during your main phase, you may put a permanent card with mana value 7 or less from your hand onto the battlefield.
    """)

    private val bearer = Cards.invent("Sigil Bearer", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val brute = Cards.invent("Rebuked Brute", "{1}{R}", "Creature — Ogre", "", "2/2")
    private val herald = Cards.invent("Mandate Herald", "{2}{W}", "Creature — Human Cleric", "", "2/2")
    private val jolt = Cards.invent("Rna04 Jolt", "{R}", "Instant", "Rna04 Jolt deals 2 damage to target creature.")
    private val reef = Cards.invent("Rna04 Reef Lurker", "{3}{U}", "Creature — Fish", "", "3/3")
    private val boar = Cards.invent("Rna04 Snare Boar", "{2}{G}", "Creature — Boar", "", "3/2")
    private val mirrorPool = Cards.invent("Rna04 Mirror Pool", null, "Land", "{T}: Add one mana of any type that a land you control could produce.")
    private val flats = Cards.invent("Rna04 Barren Flats", null, "Land", "{T}: Add {C}.")
    private val quake = Cards.invent("Rna04 Hollow Quake", "{1}{R}", "Sorcery", "Destroy target land that could produce {C}.")
    private val envoySpring = Cards.invent("Rna04 Envoy Spring", null, "Land", "{T}: Add one mana of any type that a land an opponent controls could produce.")
    private val envoyWellspring = Cards.invent("Rna04 Envoy Wellspring", null, "Land", "{T}: Add one mana of any type that a land an opponent controls could produce.")
    private val salvageRite = Cards.invent("Rna04 Salvage Rite", "{B}{G}", "Enchantment", "Sacrifice a land: Add one mana of any type the sacrificed land could produce.")

    // CR 106.7: only the types the lands you control could produce (not an opponent's Mountain); CR 605.3b: one mana at once
    @Test
    fun druidAddsOneManaOfATypeYourLandsCouldProduce() = scenario {
        alice.battlefield(druid, "Forest", "Island")
        bob.battlefield("Mountain")
        alice.activates(druid, ability = 0)
        assertEquals(setOf(Color.Green, Color.Blue), decision<Decision.ChooseColor>().among.toSet())
        answer(Answer.ColorChoice(Color.Blue))
        assertEquals(listOf(Color.Blue), alice.pool.map { it.color })
    }

    // CR 701.46a: adapt 3 puts three counters; then "instead": three mana of the one type chosen; CR 106.7: a tapped land still could produce
    // its mana (costs are ignored)
    @Test
    fun adaptedDruidAddsThreeManaOfOneType() = scenario {
        alice.battlefield(druid, "Forest", "Forest", "Forest", "Forest", "Forest", "Island")
        alice.activates(druid, ability = 1, paying = listOf("Forest", "Forest", "Forest", "Forest", "Forest"))
        resolveAll()
        expect { druid.counters(p1p1) shouldBe 3 }
        alice.activates(druid, ability = 0)
        assertEquals(setOf(Color.Green, Color.Blue), decision<Decision.ChooseColor>().among.toSet())
        answer(Answer.ColorChoice(Color.Blue))
        assertEquals(List(3) { Color.Blue }, alice.pool.map { it.color })
    }

    // CR 106.7: a land whose mana is "any type that a land you control could produce" could produce {C} while its controller controls a land
    // that makes {C} (its own costs ignored), so it is a "land that could produce {C}"
    @Test
    fun aMirroringLandCouldProduceWhatItsControllersLandsCould() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(quake)
        bob.battlefield(mirrorPool, flats, "Forest", tapped = true)
        alice.casts(quake, target = mirrorPool)
        resolveAll()
        expect {
            bob.graveyard has mirrorPool
            bob.battlefield has flats
        }
    }

    // CR 106.7: "a land you control" is its controller's: Alice's {C} land doesn't make Bob's mirroring land one that could produce {C}
    @Test
    fun aMirroringLandReadsOnlyItsControllersLands() = scenario {
        alice.battlefield("Mountain", "Mountain", flats)
        alice.hand(quake)
        bob.battlefield(mirrorPool, "Forest")
        alice.casts(quake)
        assertEquals(listOf(target(flats)), decision<Decision.Targets>().options)
    }

    // CR 106.7: Bob's land could produce {C} through Alice's, which reads Bob's lands as her opponent's (his Barren Flats); the two reading
    // each other add nothing more
    @Test
    fun aLandCouldProduceThroughAnotherSuchLand() = scenario {
        alice.battlefield("Mountain", "Mountain", envoyWellspring)
        alice.hand(quake)
        bob.battlefield(envoySpring, flats)
        alice.casts(quake)
        assertEquals(setOf(target(flats), target(envoyWellspring), target(envoySpring)), decision<Decision.Targets>().options.toSet())
    }

    // CR 106.7: Alice's land reads Bob's, which reads Alice's lands as his opponent's: it could produce what her Forest could
    @Test
    fun aMirroringLandReadsAnotherAsItsOwnControllerDoes() = scenario {
        alice.battlefield(envoyWellspring, "Forest")
        bob.battlefield(envoySpring)
        alice.activates(envoyWellspring)
        assertEquals(listOf(Color.Green), alice.pool.map { it.color })
    }

    // CR 106.7, 608.2h: a sacrificed land that makes any type its controller's lands could produce adds what the other lands could, read
    // as they were as it was sacrificed
    @Test
    fun aSacrificedMirroringLandAddsWhatTheOtherLandsCould() = scenario {
        alice.battlefield(salvageRite, mirrorPool, "Forest")
        alice.activates(salvageRite, choosing = listOf(mirrorPool))
        expect { alice.graveyard has mirrorPool }
        assertEquals(listOf(Color.Green), alice.pool.map { it.color })
    }

    // CR 207.2c, 505.1: cast in your own main phase; CR 400.7d, 603.4: the Aura's enters trigger reads how its spell was cast
    @Test
    fun sigilCastInYourMainPhaseGivesLifelink() = scenario {
        alice.battlefield("Plains", "Plains", bearer)
        alice.hand(sigil)
        alice.casts(sigil, target = bearer)
        resolveAll()
        expect {
            bearer.power shouldBe 3
            bearer.toughness shouldBe 4
            bearer hasKeyword Keyword.Vigilance.kind
            bearer hasKeyword Keyword.Lifelink.kind
        }
    }

    // CR 702.8a: flashed in during combat it still gives +1/+2 and vigilance; CR 505.1, 603.4: not cast in a main phase, so no lifelink
    @Test
    fun sigilFlashedInDuringCombatGivesNoLifelink() = scenario {
        alice.battlefield("Plains", "Plains", bearer)
        alice.hand(sigil)
        turn(step = TurnStep.BeginningOfCombat)
        alice.casts(sigil, target = bearer)
        resolveAll()
        expect {
            bearer.toughness shouldBe 4
            bearer hasKeyword Keyword.Vigilance.kind
            bearer lacksKeyword Keyword.Lifelink.kind
        }
    }

    // CR 505.1: "your main phase": cast in Bob's main phase (three players), it isn't yours
    @Test
    fun sigilCastInAnOpponentsMainPhaseGivesNoLifelink() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", bearer)
        alice.hand(sigil)
        turn(number = 2, active = bob, step = TurnStep.PrecombatMain, priority = alice)
        alice.casts(sigil, target = bearer)
        resolveAll()
        expect {
            bearer.toughness shouldBe 4
            bearer lacksKeyword Keyword.Lifelink.kind
        }
    }

    // CR 207.2c: the addendum draws in your main phase
    @Test
    fun rebukeInYourMainPhaseBouncesAndDraws() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(rebuke)
        alice.library("Plains")
        bob.battlefield(brute)
        alice.casts(rebuke, target = brute)
        resolveAll()
        expect {
            bob.hand has brute
            alice.hand has "Plains"
        }
    }

    // CR 608.2b: the addendum paragraph is part of the same spell: with its only target gone, none of it happens, the draw included
    @Test
    fun rebukeWithItsTargetGoneDrawsNothing() = scenario {
        alice.battlefield("Island", "Island", "Island", "Mountain")
        alice.hand(rebuke, jolt)
        alice.library("Plains")
        bob.battlefield(brute)
        alice.casts(rebuke, target = brute, paying = listOf("Island", "Island", "Island"))
        alice.casts(jolt, target = brute)
        resolveAll()
        expect {
            bob.graveyard has brute
            alice.graveyard has rebuke
            alice.library has "Plains"
            alice.hand lacks "Plains"
        }
    }

    // CR 701.46a, 122.6: adapt puts the counter and the trigger taps Carol's creature; CR 502.3: Bob's untap step isn't its controller's,
    // and in Carol's own next untap step it stays tapped (three players)
    @Test
    fun krakensharkKeepsTheThirdPlayersCreatureTappedThroughItsUntapStep() = scenario(players = 3) {
        alice.battlefield(krakenshark, "Forest", "Island", "Forest", "Island")
        bob.battlefield(reef)
        carol.battlefield(boar)
        alice.library("Plains", "Plains")
        bob.library("Plains", "Plains")
        carol.library("Plains", "Plains")
        alice.activates(krakenshark, ability = 0)
        resolve()
        while (pending !is Decision.Targets) resolve()
        answer(Answer.Targets(listOf(target(boar))))
        resolveAll()
        expect {
            krakenshark.counters(p1p1) shouldBe 1
            boar.tapped shouldBe true
            reef.tapped shouldBe false
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        expect { boar.tapped shouldBe true }
    }

    // CR 701.24a, 121.1: each of three players shuffles their hand and graveyard into their library and draws seven; CR 608.2c: the spell
    // exiles itself; CR 207.2c: then the addendum puts a permanent card drawn this way onto the battlefield
    @Test
    fun mandateRefillsEachHandAndPutsADrawnCreature() = scenario(players = 3) {
        alice.battlefield("Plains", "Island", "Plains", "Island", "Plains", "Island", "Plains")
        alice.hand(mandate, herald)
        alice.graveyard("Swamp", "Swamp")
        alice.library("Forest", "Forest", "Forest", "Forest")
        bob.hand("Island")
        bob.graveyard("Mountain")
        bob.library("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        carol.hand("Forest")
        carol.graveyard("Plains")
        carol.library("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.casts(mandate)
        resolveAll()
        alice.chooses(herald)
        resolveAll()
        expect {
            mandate.zone shouldBe Zone.Exile
            alice.battlefield has herald
            alice.hand.size shouldBe 6
            alice.graveyard.isEmpty()
            bob.hand.size shouldBe 7
            bob.graveyard.isEmpty()
            carol.hand.size shouldBe 7
            carol.graveyard.isEmpty()
        }
    }

    // CR 303.4f: the addendum puts the Aura onto the battlefield and Alice chooses what it enchants; CR 400.7d, 603.4: it wasn't cast, so its
    // addendum trigger doesn't trigger even in her main phase
    @Test
    fun sigilPutOntoTheBattlefieldWithoutBeingCastGivesNoLifelink() = scenario {
        alice.battlefield("Plains", "Island", "Plains", "Island", "Plains", "Island", "Plains", bearer)
        alice.hand(mandate, sigil)
        alice.library("Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        bob.library("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.casts(mandate)
        resolveAll()
        alice.chooses(sigil)
        if (pending is Decision.ChooseObjects) alice.chooses(bearer)
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(bearer))))
        resolveAll()
        expect {
            alice.battlefield has sigil
            bearer.toughness shouldBe 4
            bearer hasKeyword Keyword.Vigilance.kind
            bearer lacksKeyword Keyword.Lifelink.kind
        }
    }
}
