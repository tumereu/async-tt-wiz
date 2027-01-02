package arcanum.engine.sets.avr

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.bng.attacksToBlocks
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.sets.ths.fightOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/**
 * Avacyn Restored chunk 04a in play: the invented names carry the oracle text of Moonlight Geist, Terrifying Presence, Malignus, Aggravate, Falkenrath
 * Exterminator, Tibalt, the Fiend-Blooded and Divine Deflection.
 */
class AvrChunk04aDamageAndPreventionScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val haunt = Cards.invent("Duskveil Haunt", "{2}{W}", "Creature — Spirit",
        "Flying\n{3}{W}: Prevent all combat damage that would be dealt to and dealt by this creature this turn.", "2/1")
    private val visage = Cards.invent("Looming Visage", "{1}{G}", "Instant",
        "Prevent all combat damage that would be dealt by creatures other than target creature this turn.")
    private val vexmalor = Cards.invent("Vexmalor", "{3}{R}{R}", "Creature — Elemental Spirit",
        "Vexmalor's power and toughness are each equal to half the highest life total among your opponents, rounded up.\n" +
            "Damage that would be dealt by this creature can't be prevented.", "*/*")
    private val stoke = Cards.invent("Stoke the Pack", "{3}{R}{R}", "Instant",
        "Stoke the Pack deals 1 damage to each creature target player controls. Each creature dealt damage this way attacks this turn if able.")
    private val sharpshot = Cards.invent("Bloodhall Sharpshot", "{1}{R}", "Creature — Vampire Archer",
        "Whenever this creature deals combat damage to a player, put a +1/+1 counter on it.\n" +
            "{2}{R}: This creature deals damage to target creature equal to the number of +1/+1 counters on this creature.", "1/1")
    private val tavrik = Cards.invent("Tavrik, the Hellmarked", "{R}{R}", "Legendary Planeswalker — Tavrik",
        "[+1]: Draw a card, then discard a card at random.\n" +
            "[−4]: Tavrik deals damage equal to the number of cards in target player's hand to that player.\n" +
            "[−6]: Gain control of all creatures until end of turn. Untap them. They gain haste until end of turn.", loyalty = "2")

    private val jolt = Cards.invent("Avr04a Jolt", "{0}", "Instant", "Avr04a Jolt deals 3 damage to any target.")
    private val fog = Cards.invent("Avr04a Mist", "{0}", "Instant", "Prevent all combat damage that would be dealt this turn.")
    private val veil = Cards.invent("Avr04a Veil", "{0}", "Instant", "Prevent all damage that would be dealt this turn by creatures your opponents control.")
    private val brawl = Cards.invent("Avr04a Brawl", "{0}", "Instant", "Target creature you control fights target creature you don't control.")
    private val fell = Cards.invent("Avr04a Fell", "{0}", "Instant", "Destroy target creature.")
    private val grow = Cards.invent("Avr04a Growth", "{0}", "Instant", "Put a +1/+1 counter on target creature.")
    private val balm = Cards.invent("Avr04a Balm", "{0}", "Instant", "You gain 2 life.")
    private val asher = Cards.invent("Avr04a Asher", "{0}", "Creature — Human", "Protection from red", "3/4")
    private val raider = Cards.invent("Avr04a Raider", "{0}", "Creature — Goblin", "Haste", "2/2")

    private fun Scenario.damageOn(name: String): Int = state.objOrThrow(card(name)).damage
    private fun Scenario.play(player: ScenarioPlayer, spell: String, vararg targets: String) {
        player.castsWithoutCosts(spell, targets = targets.toList())
        resolveAll()
    }

    /** In Bob's turn already: [names] attack Alice, to the declaration of blockers. */
    private fun Scenario.bobAttacksAlice(vararg names: String) {
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(*names, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
    }

    // ---- Duskveil Haunt

    // CR 615.1a, 510.2: neither it nor the creature it blocks is dealt combat damage, the rest of the combat is; CR 514.2: in the next turn it deals its damage
    @Test
    fun hauntTakesAndDealsNoCombatDamageThisTurn() = scenario {
        libraries()
        alice.battlefield(haunt)
        bob.battlefield(Plain.ogre, Plain.bear)
        attacksToBlocks(bob, Plain.ogre, Plain.bear)
        alice.blocks(haunt to Plain.ogre)
        alice.activatesWithoutCosts(haunt)
        resolve()
        fightOut()
        assertEquals(0, damageOn(Plain.ogre))
        expect {
            alice.battlefield has haunt
            alice.life shouldBe 18
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(haunt)
        fightOut()
        expect { bob.life shouldBe 18 }
    }

    // CR 615.1a: only combat damage
    @Test
    fun hauntIsStillDealtOtherDamage() = scenario {
        alice.battlefield(haunt)
        bob.hand(jolt)
        alice.activatesWithoutCosts(haunt)
        resolve()
        play(bob, jolt, haunt)
        expect { alice.graveyard has haunt }
    }

    // ---- Looming Visage

    // CR 609.7b, 611.2c: only the target deals combat damage, also not a creature that came after it resolved; other damage is dealt; 3 players
    @Test
    fun visageLeavesOnlyTheTargetsCombatDamage() = scenario(players = 3) {
        libraries()
        alice.battlefield(Plain.wall, Plain.giant)
        alice.hand(visage)
        bob.battlefield(Plain.ogre, Plain.bear)
        bob.hand(raider, jolt)
        turn(2, active = bob)
        alice.castsWithoutCosts(visage, target = Plain.ogre)
        resolve()
        bob.casts(raider)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(Plain.ogre, Plain.bear, raider, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(Plain.giant to Plain.ogre)
        fightOut()
        // the ogre hits its blocker; the blocker, the bear and the raider deal none
        assertEquals(3, damageOn(Plain.giant))
        assertEquals(0, damageOn(Plain.ogre))
        expect { alice.life shouldBe 20 }
        play(bob, jolt, "alice")
        expect { alice.life shouldBe 17 }
    }

    // CR 608.2b: its target gone as it would resolve, it does nothing
    @Test
    fun visageWithoutItsTargetPreventsNothing() = scenario {
        libraries()
        alice.hand(visage)
        bob.battlefield(Plain.ogre, Plain.bear)
        bob.hand(fell)
        turn(2, active = bob)
        alice.castsWithoutCosts(visage, target = Plain.ogre)
        bob.castsWithoutCosts(fell, target = Plain.ogre)
        resolveAll()
        bobAttacksAlice(Plain.bear)
        fightOut()
        expect { alice.life shouldBe 18 }
    }

    // ---- Vexmalor

    // CR 604.3, 107.1a: half the highest among the opponents, rounded up; Alice's own life doesn't count; 3 players
    @Test
    fun vexmalorIsHalfTheHighestOpponentsLife() = scenario(players = 3) {
        alice.life = 30
        bob.life = 7
        carol.life = 12
        alice.battlefield(vexmalor)
        carol.hand(balm)
        bob.hand(jolt)
        expect { vexmalor.power shouldBe 6; vexmalor.toughness shouldBe 6 }
        play(bob, jolt, "carol")
        expect { vexmalor.power shouldBe 5; vexmalor.toughness shouldBe 5 }
        play(carol, balm)
        expect { vexmalor.power shouldBe 6; vexmalor.toughness shouldBe 6 }
    }

    // CR 615.12, 702.16e: neither a fog nor protection prevents its damage; the blocker's is prevented
    @Test
    fun vexmalorsCombatDamageIsDealtThroughAFogAndProtection() = scenario {
        libraries()
        alice.battlefield(vexmalor)
        bob.battlefield(asher)
        bob.hand(fog)
        attacksToBlocks(alice, vexmalor)
        bob.blocks(asher to vexmalor)
        bob.castsWithoutCosts(fog)
        resolve()
        fightOut()
        expect { bob.graveyard has asher }
        assertEquals(0, damageOn(vexmalor))
    }

    // CR 615.12: noncombat damage too
    @Test
    fun vexmalorsOtherDamageCantBePreventedEither() = scenario {
        alice.battlefield(vexmalor)
        alice.hand(brawl)
        bob.battlefield(Plain.giant)
        bob.hand(veil)
        play(bob, veil)
        play(alice, brawl, vexmalor, Plain.giant)
        expect { bob.graveyard has Plain.giant }
        assertEquals(5, damageOn(vexmalor))
    }

    // ---- Stoke the Pack

    // CR 508.1d: the creatures it dealt damage to must attack, either player; 120.1, 702.16e: not one whose damage was prevented; 508.1a: a tapped one
    // can't; nor must one that came later; 3 players
    @Test
    fun stokeForcesOnlyTheCreaturesItDamaged() = scenario(players = 3) {
        libraries()
        alice.hand(stoke)
        bob.battlefield(Plain.ogre, asher, Plain.elf)
        bob.battlefield(Plain.giant, tapped = true)
        bob.hand(raider)
        carol.battlefield(Plain.bear)
        turn(2, active = bob)
        alice.castsWithoutCosts(stoke, target = "bob")
        resolve()
        bob.casts(raider)
        resolveAll()
        expect { bob.graveyard has Plain.elf }
        assertEquals(1, damageOn(Plain.ogre))
        assertEquals(0, damageOn(Plain.bear))
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { bob.attacks() }
        assertFails { bob.attacks(asher, raider, defender = "carol") }
        bob.attacks(Plain.ogre, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        fightOut()
        expect { carol.life shouldBe 17 }
    }

    // ---- Bloodhall Sharpshot

    // CR 510.3a, 608.2h: the counter of its own hit and the one put on it in response count
    @Test
    fun sharpshotDealsAsMuchAsItsCountersAsItResolves() = scenario {
        libraries()
        alice.battlefield(sharpshot)
        alice.hand(grow)
        bob.battlefield(Plain.giant)
        attacksToBlocks(alice, sharpshot)
        fightOut()
        resolveAll()
        expect { sharpshot.counters(p1p1) shouldBe 1 }
        alice.activatesWithoutCosts(sharpshot, target = Plain.giant)
        alice.castsWithoutCosts(grow, target = sharpshot)
        resolveAll()
        assertEquals(2, damageOn(Plain.giant))
    }

    // CR 113.7a, 608.2h: gone, it deals as much as the counters it last had; 120.8: none with no counters
    @Test
    fun sharpshotGoneDealsByItsLastCounters() = scenario {
        alice.battlefield(sharpshot, counters = listOf(p1p1 to 2))
        bob.battlefield(Plain.giant)
        bob.hand(fell)
        alice.activatesWithoutCosts(sharpshot, target = Plain.giant)
        bob.castsWithoutCosts(fell, target = sharpshot)
        resolveAll()
        expect { alice.graveyard has sharpshot }
        assertEquals(2, damageOn(Plain.giant))
    }

    @Test
    fun sharpshotWithoutCountersDealsNone() = scenario {
        alice.battlefield(sharpshot)
        bob.battlefield(Plain.giant)
        alice.activatesWithoutCosts(sharpshot, target = Plain.giant)
        resolveAll()
        assertEquals(0, damageOn(Plain.giant))
    }

    // ---- Tavrik

    // CR 608.2h: the hand as it resolves, without the card cast in response; 113.7a, 704.5i: Tavrik is gone by then; 3 players
    @Test
    fun tavrikCountsTheHandAsItResolves() = scenario(players = 3) {
        alice.battlefield(tavrik, counters = listOf(CounterKind.Loyalty to 4))
        bob.hand("Island")
        carol.hand("Island", "Island", "Island", balm)
        alice.activates(tavrik, ability = 1, target = "carol")
        expect { alice.graveyard has tavrik }
        carol.castsWithoutCosts(balm)
        resolveAll()
        expect {
            carol.life shouldBe 19
            bob.life shouldBe 20
        }
    }
}
