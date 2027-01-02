package arcanum.engine.sets.avr

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Share
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.bng.attacksToBlocks
import arcanum.engine.sets.bng.pairsOf
import arcanum.engine.sets.jou.tappedOf
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Avacyn Restored chunk 10 in play: the invented names carry the oracle text of Bower Passage, Champion of Lambholt, Hunted Ghoul, Arcane Melee, Geist
 * Snatch, Demonic Rising and Gang of Devils. Vexing Devil's text is played in the INR and GRN scenarios (three players, prevented damage).
 */
class AvrChunk10BlocksTokensAndDamageScenariosTest {
    private val passage = Cards.invent("Canopy Passage", "{1}{G}", "Enchantment", "Creatures with flying can't block creatures you control.")
    private val champion = Cards.invent("Champion of Ambermoor", "{1}{G}{G}", "Creature — Human Warrior",
        "Creatures with power less than this creature's power can't block creatures you control.\n" +
            "Whenever another creature you control enters, put a +1/+1 counter on this creature.", "1/1")
    private val ghoul = Cards.invent("Harried Ghoul", "{B}", "Creature — Zombie", "This creature can't block Humans.", "1/2")
    private val fracas = Cards.invent("Mystic Fracas", "{4}{U}", "Enchantment", "Instant and sorcery spells cost {2} less to cast.")
    private val snatch = Cards.invent("Phantom Snatch", "{2}{U}{U}", "Instant",
        "Counter target creature spell. Create a 1/1 blue Spirit creature token with flying.")
    private val ascent = Cards.invent("Infernal Ascent", "{3}{B}{B}", "Enchantment",
        "At the beginning of your end step, if you control exactly one creature, create a 5/5 black Demon creature token with flying.")
    private val fiends = Cards.invent("Pack of Fiends", "{5}{R}", "Creature — Devil",
        "When this creature dies, it deals 3 damage divided as you choose among one, two, or three targets.", "3/3")

    private val deluge = Cards.invent("Avr10 Deluge", "{3}{U}", "Sorcery", "Draw two cards.")
    private val boar = Cards.invent("Avr10 Boar", "{1}{G}", "Creature — Boar", "This spell can't be countered.", "2/2")

    // ---- Blocking

    // CR 509.1b: Bob's Hawk can't block Alice's Ogre, but it can block Carol's Giant
    @Test
    fun fliersMayBlockOnlyTheOthersCreatures() {
        scenario(players = 3) {
            alice.battlefield(passage, Plain.ogre)
            bob.battlefield(Plain.flyer, Plain.elf)
            attacksToBlocks(alice, Plain.ogre, defender = bob)
            assertEquals(setOf(Plain.elf to Plain.ogre), pairsOf(bob))
        }
        scenario(players = 3) {
            alice.battlefield(passage)
            bob.battlefield(Plain.flyer)
            carol.battlefield(Plain.giant)
            attacksToBlocks(carol, Plain.giant, defender = bob)
            assertEquals(setOf(Plain.flyer to Plain.giant), pairsOf(bob))
        }
    }

    // CR 611.3a: grown to 2/2 by the Looter entering, the Champion keeps the Elf from blocking any of Alice's creatures, not the Bear, whose power is equal
    @Test
    fun theChampionGrowsPastTheSmallerBlockers() {
        scenario {
            alice.battlefield(champion, Plain.ogre)
            bob.battlefield(Plain.elf, Plain.bear)
            attacksToBlocks(alice, champion, Plain.ogre)
            assertEquals(setOf(Plain.elf to champion, Plain.elf to Plain.ogre, Plain.bear to champion, Plain.bear to Plain.ogre), pairsOf(bob))
        }
        scenario {
            alice.battlefield(champion, Plain.ogre)
            alice.hand(Plain.looter)
            bob.battlefield(Plain.elf, Plain.bear)
            alice.castsWithoutCosts(Plain.looter)
            resolveAll()
            expect { champion.power shouldBe 2 }
            attacksToBlocks(alice, champion, Plain.ogre)
            assertEquals(setOf(Plain.bear to champion, Plain.bear to Plain.ogre), pairsOf(bob))
        }
    }

    // CR 509.1b
    @Test
    fun theGhoulBlocksNoHuman() = scenario {
        alice.battlefield(Plain.pinger, Plain.ogre)
        bob.battlefield(ghoul)
        attacksToBlocks(alice, Plain.pinger, Plain.ogre)
        assertEquals(setOf(ghoul to Plain.ogre), pairsOf(bob))
    }

    // ---- Spells

    // CR 601.2f, 118.7a: every player's instants and sorceries cost {2} less, only their generic mana; a creature spell doesn't
    @Test
    fun bothPlayersSpellsCostLess() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(fracas, "Island", "Island")
        alice.hand(Plain.counterspell)
        bob.battlefield("Island", "Island", "Island", "Forest", "Forest")
        bob.hand(deluge, Plain.bear)
        bob.casts(deluge)
        assertEquals(2, tappedOf(bob))
        bob.passes()
        alice.casts(Plain.counterspell, target = deluge)
        assertEquals(2, tappedOf(alice))
        resolveAll()
        bob.casts(Plain.bear)
        assertEquals(4, tappedOf(bob))
    }

    // CR 608.2c, 101.2: a creature spell that can't be countered stays a legal target, and the Spirit still comes
    @Test
    fun theSpiritComesThoughTheSpellCantBeCountered() {
        fun snatched(creature: String, countered: Boolean) = scenario {
            turn(number = 2, active = bob)
            alice.battlefield("Island", "Island", "Island", "Island")
            alice.hand(snatch)
            bob.battlefield("Forest", "Forest")
            bob.hand(creature)
            bob.casts(creature)
            bob.passes()
            alice.casts(snatch, target = creature)
            resolveAll()
            expect {
                "Spirit Token".controller shouldBe alice.id
                "Spirit Token" hasKeyword Keyword.Flying.kind
                if (countered) bob.graveyard has creature else bob.battlefield has creature
            }
        }
        snatched(Plain.bear, countered = true)
        snatched(boar, countered = false)
    }

    // ---- Triggers

    // CR 603.4: exactly one creature of Alice's own, as the end step begins and again as the ability resolves
    @Test
    fun theDemonComesToALoneCreature() {
        scenario {
            alice.battlefield(ascent, Plain.elf)
            bob.battlefield(Plain.bear)
            advanceTo(TurnStep.End)
            resolveAll()
            expect {
                "Demon Token".controller shouldBe alice.id
                "Demon Token".power shouldBe 5
            }
        }
        listOf(emptyList(), listOf(Plain.elf, Plain.ogre)).forEach { creatures ->
            scenario {
                alice.battlefield(ascent, *creatures.toTypedArray())
                bob.battlefield(Plain.bear)
                advanceTo(TurnStep.End)
                assertTrue(state.stack.isEmpty())
            }
        }
        scenario {
            alice.battlefield(ascent, Plain.elf)
            bob.battlefield("Swamp")
            bob.hand(Plain.doom)
            advanceTo(TurnStep.End)
            alice.passes()
            bob.casts(Plain.doom, target = Plain.elf)
            resolveAll()
            expect {
                alice.graveyard has Plain.elf
                alice.battlefield lacks "Demon Token"
            }
        }
    }

    // CR 603.3d, 601.2d: targets and division are chosen as the trigger is put on the Stack; CR 608.2h: the creature that was on the battlefield is the source
    @Test
    fun theFiendsDamageIsDividedAmongPlayersAndCreatures() = scenario(players = 3) {
        alice.battlefield(fiends)
        alice.hand(Plain.doom)
        carol.battlefield(Plain.bear)
        val permanent = card(fiends)
        alice.castsWithoutCosts(Plain.doom, target = fiends)
        resolveAll()
        targets("bob", Plain.bear)
        answer(Answer.Division(listOf(Share(target("bob"), 1), Share(target(Plain.bear), 2))))
        resolveAll()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 20
            carol.graveyard has Plain.bear
            log mentions "$permanent dealt 1 damage"
        }
    }
}
