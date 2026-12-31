package arcanum.engine.sets.bng

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.bng.BngPlain.bear
import arcanum.engine.sets.bng.BngPlain.golem
import arcanum.engine.sets.bng.BngPlain.hawk
import arcanum.engine.sets.bng.BngPlain.ogre
import arcanum.engine.sets.bng.BngPlain.ox
import arcanum.engine.sets.bng.BngPlain.slay
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith

/** Born of the Gods chunk 09 in play: costs to attack paid with enchantments (attackers too), a creature that needs company, a God's granted
 * mill, sacrifices of one's own, an Aura spell countered, and a spell's damage to opponents passed on to their creatures. */
class BngChunk09EquipMillCombatDamageScenariosTest {
    private val serpent = Cards.invent("Risen-Tide Serpent", "{4}{U}", "Creature — Serpent",
        "This creature can't attack unless you return an enchantment you control to its owner's hand. (This cost is paid as attackers are declared.)", "4/4")
    private val shrine = Cards.invent("Tidewashed Shrine", "{1}{W}", "Enchantment", "")
    private val nymph = Cards.invent("Foamcrest Nymph", "{1}{U}", "Enchantment Creature — Nymph", "", "2/1")
    private val captain = Cards.invent("Polisward Captain", "{2}{W}", "Creature — Human Soldier",
        "Battalion — Whenever this creature and at least two other creatures attack, you gain 5 life.", "2/2")
    private val pegasus = Cards.invent("Steadfast Pegasus", "{W}", "Creature — Pegasus", "Flying\nThis creature can't attack or block alone.", "2/1")
    private val phaidra = Cards.invent("Phaidra, Weaver of Lies", "{3}{U}{B}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to blue and black is less than seven, Phaidra isn't a creature.
        Creatures you control have "{T}: Target player mills X cards, where X is this creature's toughness."
    """, "4/7")
    private val idol = Cards.invent("Sevenwave Idol", "{U}{U}{U}{B}{B}", "Enchantment", "")
    private val devourer = Cards.invent("Devourer of Hope", "{5}{B}{B}", "Creature — Demon", """
        Flying
        {B}, Sacrifice another creature: Regenerate this creature.
        {2}{B}, Sacrifice two other creatures: Destroy target creature.
    """, "6/4")
    private val annul = Cards.invent("Annul the Living", "{U}{U}", "Instant", "Counter target creature or Aura spell.")
    private val eidolon = Cards.invent("Shorelight Eidolon", "{1}{W}", "Enchantment Creature — Spirit",
        "Bestow {3}{W} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not " +
            "attached.)\nEnchanted creature gets +1/+1.", "1/1")
    private val dancer = Cards.invent("Satyr Sparkdancer", "{1}{R}", "Enchantment Creature — Satyr",
        "Whenever an instant or sorcery spell you control deals damage to an opponent, this creature deals that much damage to target creature that player controls.", "1/1")
    private val scorch = Cards.invent("Threefold Scorch", "{R}", "Sorcery", "Threefold Scorch deals 2 damage to each opponent.")

    // ---- Attacking and blocking

    // CR 508.1h, j: the enchantment goes back as attackers are declared
    @Test
    fun theSerpentAttacksForAnEnchantment() = scenario {
        alice.battlefield(serpent, shrine)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(serpent)
        playOut(shrine)
        expect {
            alice.hand has shrine
            serpent.tapped shouldBe true
        }
        assertEquals(listOf(card(serpent)), state.combat?.attackers?.map { it.id })
    }

    // CR 508.1d: an opponent's enchantment doesn't pay
    @Test
    fun theSerpentStaysHomeWithoutAnEnchantmentOfYours() = scenario {
        alice.battlefield(serpent, bear)
        bob.battlefield(shrine)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(serpent) }
        val offered = Engine.options(state, alice.id).filterIsInstance<Input.DeclareAttackers>().flatMap { it.attacks }.map { it.attacker }.toSet()
        assertEquals(setOf(card(bear)), offered)
    }

    // CR 508.1k: a chosen attacker returned to pay the cost never becomes an attacking creature, so battalion (three of them) doesn't trigger;
    // paid with the shrine, all three attack and it does
    @Test
    fun anAttackerReturnedToPayDoesntAttack() {
        for ((paid, life) in listOf(nymph to 20, shrine to 25)) scenario {
            alice.battlefield(captain, serpent, nymph, shrine)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(captain, serpent, nymph)
            playOut(paid)
            expect {
                alice.hand.names shouldBe listOf(paid)
                alice.life shouldBe life
            }
            assertEquals(listOf(captain, serpent, nymph).filter { it != paid }.map { card(it) }, state.combat?.attackers?.map { it.id })
        }
    }

    // CR 506.5: company attacking another player is company
    @Test
    fun thePegasusAttacksWithACreatureAttackingAnotherPlayer() = scenario(players = 3) {
        alice.battlefield(pegasus, bear)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(pegasus) }
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(pegasus), TargetRef.Player(bob.id)), Attack(card(bear), TargetRef.Player(carol.id)))))
        assertEquals(setOf(card(pegasus), card(bear)), state.combat?.attackers?.map { it.id }?.toSet())
    }

    // CR 509.1b, 506.5
    @Test
    fun thePegasusBlocksOnlyWithAnother() = scenario {
        alice.battlefield(pegasus, hawk)
        bob.battlefield(ogre)
        attacksToBlocks(bob, ogre)
        assertFailsWith<IllegalArgumentException> { alice.blocks(pegasus to ogre) }
        alice.blocks(pegasus to ogre, hawk to ogre)
        assertEquals(setOf(card(pegasus), card(hawk)), state.combat?.blockers?.map { it.id }?.toSet())
    }

    // ---- The God's mill

    // CR 700.5: with devotion two only the bear has the ability, for its own toughness; CR 608.2h: also when it has died by then
    @Test
    fun eachCreatureMillsItsOwnToughnessAlsoOnceItHasDied() = scenario {
        alice.battlefield(phaidra, bear)
        bob.battlefield("Swamp")
        bob.hand(slay)
        bob.library(*Array(9) { "Island" })
        expect { phaidra.types shouldBe listOf(CardType.Enchantment) }
        assertFails { alice.activates(phaidra, target = "bob") }
        alice.activates(bear, target = "bob")
        alice.passes()
        bob.casts(slay, target = bear)
        playOut()
        expect {
            alice.graveyard has bear
            bob.graveyard.names.count { it == "Island" } shouldBe 2
        }
    }

    // CR 700.5: at seven the God is a creature and has the ability too
    @Test
    fun atSevenTheGodMillsSeven() = scenario {
        alice.battlefield(phaidra, idol)
        bob.library(*Array(9) { "Island" })
        expect { phaidra.types.toSet() shouldBe setOf(CardType.Enchantment, CardType.Creature) }
        alice.activates(phaidra, target = "bob")
        playOut()
        expect {
            bob.graveyard.size shouldBe 7
            phaidra.tapped shouldBe true
        }
    }

    // ---- Sacrifices, a countered Aura, a spell's damage passed on

    // CR 701.21a: only her own creatures can be sacrificed: with one other she can't, whatever Bob controls
    @Test
    fun theDevourerEatsOnlyItsControllersCreatures() {
        scenario {
            alice.battlefield(devourer, bear, "Swamp", "Swamp", "Swamp")
            bob.battlefield(ogre, golem, hawk)
            assertFails { alice.activates(devourer, ability = 1, target = ogre, choosing = listOf(bear, hawk)) }
        }
        scenario {
            alice.battlefield(devourer, bear, ox, "Swamp", "Swamp", "Swamp")
            bob.battlefield(ogre, golem, hawk)
            alice.activates(devourer, ability = 1, target = ogre, choosing = listOf(bear, ox))
            playOut()
            expect {
                alice.graveyard.names.toSet() shouldBe setOf(bear, ox)
                bob.graveyard.names shouldBe listOf(ogre)
            }
        }
    }

    // CR 702.103b: cast bestowed it's an Aura spell, not a creature spell; an enchantment spell that is neither is no target
    @Test
    fun aBestowedSpellIsCounteredAsAnAura() {
        scenario {
            turn(number = 2, active = bob)
            alice.battlefield("Island", "Island")
            alice.hand(annul)
            bob.battlefield(bear, *Array(4) { "Plains" })
            bob.hand(eidolon)
            bob.casts(eidolon, way = alternativeOf(eidolon, Keyword.Bestow.Kind), target = bear)
            bob.passes()
            alice.casts(annul, target = eidolon)
            playOut()
            expect { bob.graveyard has eidolon }
        }
        scenario {
            turn(number = 2, active = bob)
            alice.battlefield("Island", "Island")
            alice.hand(annul)
            bob.battlefield("Plains", "Plains")
            bob.hand(shrine)
            bob.casts(shrine)
            bob.passes()
            assertFails { alice.casts(annul, target = shrine) }
        }
    }

    // CR 603.2, 603.3d: once for each opponent dealt damage, each with a creature of that player and the damage dealt to them
    @Test
    fun theSparkdancerPassesTheDamageOnForEachOpponent() = scenario(players = 3) {
        alice.battlefield(dancer, bear, "Mountain")
        bob.battlefield(ogre)
        carol.battlefield(golem)
        alice.hand(scorch)
        alice.casts(scorch)
        playOut(ogre, golem)
        expect {
            bob.life shouldBe 18
            carol.life shouldBe 18
            ogre.view.obj?.damage shouldBe 2
            golem.view.obj?.damage shouldBe 2
            bear.view.obj?.damage shouldBe 0
        }
    }
}
