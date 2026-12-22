package arcanum.engine.sets.xln

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.dft.libraries
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * The XLN Treasure cards, played: the invented names carry the oracle text of Trove of Temptation, Captain Lannery Storm, Spell
 * Swindle and Wanted Scoundrels.
 */
class XlnChunk02TreasureScenariosTest {
    private val hoard = Cards.invent("Hoard of Enticement", "{3}{R}", "Enchantment", """
        Each opponent must attack you or a planeswalker you control with at least one creature each combat if able.
        At the beginning of your end step, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
    """)
    private val zarnaka = Cards.invent("Zarnaka, Relic Hunter", "{4}{B}{G}", "Legendary Planeswalker — Vraska", """
        [+2]: Create a 2/2 black Pirate creature token with menace.
        [−3]: Destroy target artifact, creature, or enchantment. Create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        [−10]: Target player's life total becomes 1.
    """, loyalty = "6")
    private val bastion = Cards.invent("NR4 Wailing Bastion", "{2}{W}", "Enchantment",
        "Creatures can't attack you unless their controller pays {1} for each creature they control that's attacking you.")
    private val raider = Cards.invent("Cove Raider", "{1}{R}", "Creature — Human Pirate", "", "2/2")
    private val lookout = Cards.invent("Crow's Nest Lookout", "{1}{U}", "Creature — Human Pirate", "", "1/3")
    private val brute = Cards.invent("Reluctant Brute", "{2}{R}", "Creature — Ogre", """
        This creature attacks each combat if able.
        This creature can't attack alone.
    """, "4/4")
    private val captain = Cards.invent("Captain Brinna Gale", "{2}{R}", "Legendary Creature — Human Pirate", """
        Haste
        Whenever Captain Brinna Gale attacks, create a Treasure token. (It's an artifact with "{T}, Sacrifice this token: Add one mana of any color.")
        Whenever you sacrifice a Treasure, Captain Brinna Gale gets +1/+0 until end of turn.
    """, "2/2")
    private val embezzlement = Cards.invent("Charm Embezzlement", "{3}{U}{U}", "Instant",
        "Counter target spell. Create X Treasure tokens, where X is that spell's mana value. (They're artifacts with \"{T}, Sacrifice this token: Add one mana of any color.\")")
    private val tusker = Cards.invent("Deepwood Tusker", "{2}{G}{G}", "Creature — Boar", "", "4/4")
    private val brigands = Cards.invent("Bountied Brigands", "{1}{B}", "Creature — Human Pirate",
        "When this creature dies, target opponent creates two Treasure tokens. (They're artifacts with \"{T}, Sacrifice this token: Add one mana of any color.\")", "4/3")
    private val fusillade = Cards.invent("Gunwale Fusillade", "{1}{R}", "Instant", "Gunwale Fusillade deals 3 damage to target creature.")

    /** Bob's declaration of attackers on turn 2 (Alice's Hoards make their Treasures at her end step on the way). */
    private fun Scenario.bobDeclares() {
        libraries()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
    }

    private fun Scenario.declare(vararg attacks: Pair<String, String>) =
        perform(Input.DeclareAttackers(bob.id, attacks.map { (attacker, defender) -> Attack(card(attacker), target(defender)) }))

    // CR 508.1d: Alice's Hoard is a requirement on Bob: no attack, or attacks on Carol only, obey none of the one requirement he can
    // obey; one creature attacking Alice obeys it, and the other may attack Carol
    @Test
    fun hoardMakesAnOpponentAttackItsControllerWithACreature() = scenario(players = 3) {
        alice.battlefield(hoard)
        bob.battlefield(raider, lookout)
        bobDeclares()
        assertFails { declare() }
        assertFails { declare(raider to "carol", lookout to "carol") }
        declare(raider to "alice", lookout to "carol")
        expect {
            raider.tapped shouldBe true
            lookout.tapped shouldBe true
        }
    }

    // CR 508.1d: an attack on a planeswalker the Hoard's controller controls obeys it too
    @Test
    fun hoardIsObeyedByAnAttackOnItsControllersPlaneswalker() = scenario(players = 3) {
        alice.battlefield(hoard)
        alice.battlefield(zarnaka, counters = listOf(CounterKind.Loyalty to 6))
        bob.battlefield(raider, lookout)
        bobDeclares()
        assertFails { declare(raider to "carol") }
        declare(raider to zarnaka)
        expect { raider.tapped shouldBe true }
    }

    // CR 508.1d: the declarations the engine offers Bob all obey the Hoard, the least of them with a single attacker on Alice, and
    // either creature may be the one: each is offered attacking Carol beside the other attacking Alice
    @Test
    fun hoardOffersOnlyDeclarationsThatObeyIt() = scenario(players = 3) {
        alice.battlefield(hoard)
        bob.battlefield(raider, lookout)
        bobDeclares()
        val offered = Engine.options(state, bob.id).filterIsInstance<Input.DeclareAttackers>()
        assertTrue(offered.isNotEmpty())
        assertTrue(offered.all { d -> d.attacks.any { it.target == target("alice") } })
        assertEquals(1, offered.minOf { it.attacks.size })
        val pairs = offered.map { d -> d.attacks.map { it.attacker to it.target }.toSet() }
        assertTrue(setOf(card(raider) to target("carol"), card(lookout) to target("alice")) in pairs)
        assertTrue(setOf(card(raider) to target("alice"), card(lookout) to target("carol")) in pairs)
    }

    // CR 508.1d: a cost to attack needn't be paid to obey a requirement: with Alice's Bastion taxing attacks on her, Bob may attack
    // nobody, or Carol only
    @Test
    fun hoardDoesntMakeAnOpponentPayToAttack() = scenario(players = 3) {
        alice.battlefield(hoard, bastion)
        bob.battlefield(raider)
        bobDeclares()
        assertTrue(Engine.options(state, bob.id).any { it is Input.DeclareAttackers && it.attacks.isEmpty() })
        declare(raider to "carol")
        expect { raider.tapped shouldBe true }
    }

    // CR 508.1d: Alice's and Carol's Hoards are two requirements on Bob: with two creatures he obeys both, one creature on each of
    // them, and attacking only Alice obeys one too few
    @Test
    fun twoHoardsNeedACreatureOnEachController() = scenario(players = 3) {
        alice.battlefield(hoard)
        carol.battlefield(hoard)
        bob.battlefield(raider, lookout)
        bobDeclares()
        val pairs = Engine.options(state, bob.id).filterIsInstance<Input.DeclareAttackers>().map { d -> d.attacks.map { it.attacker to it.target }.toSet() }
        assertTrue(setOf(card(raider) to target("carol"), card(lookout) to target("alice")) in pairs)
        assertTrue(setOf(card(raider) to target("alice"), card(lookout) to target("carol")) in pairs)
        assertFails { declare(raider to "alice", lookout to "alice") }
        declare(raider to "carol", lookout to "alice")
        expect { lookout.tapped shouldBe true }
    }

    // CR 508.1d: with one creature Bob can obey only one of the two Hoards: an attack on either player is enough, none isn't
    @Test
    fun oneCreatureObeysEitherOfTwoHoards() = scenario(players = 3) {
        alice.battlefield(hoard)
        carol.battlefield(hoard)
        bob.battlefield(raider)
        bobDeclares()
        assertFails { declare() }
        declare(raider to "carol")
        expect { raider.tapped shouldBe true }
    }

    // CR 508.1c-d: a creature that must attack but can't attack alone obeys its requirement only beside another attacker: with one
    // that could join it, attacking with neither obeys fewer requirements than can be obeyed, and it can't attack alone
    @Test
    fun aCreatureThatMustAttackButCantAttackAloneTakesCompany() = scenario {
        alice.battlefield(brute, raider)
        advanceTo(TurnStep.DeclareAttackers)
        assertFails { perform(Input.DeclareAttackers(alice.id, emptyList())) }
        assertFails { alice.attacks(brute) }
        alice.attacks(brute, raider)
        expect {
            brute.tapped shouldBe true
            raider.tapped shouldBe true
        }
    }

    // CR 508.1c-d: with no creature to join it, the requirement can't be obeyed and attacking with nothing is legal
    @Test
    fun aCreatureThatCantAttackAloneStaysHomeWithoutCompany() = scenario {
        alice.battlefield(brute)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, emptyList()))
        expect { brute.tapped shouldBe false }
    }

    // CR 605.3b, 603.2: the Treasure the attack made, sacrificed for mana (a mana ability's cost), triggers the captain: +1/+0 until
    // end of turn (CR 611.2)
    @Test
    fun captainBrinnaGaleGrowsWhenATreasureIsSacrificedForMana() = scenario {
        alice.battlefield(captain)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(captain)
        resolveAll()
        expect { alice.battlefield has "Treasure Token" }
        alice.activates("Treasure Token", color = Color.Red)
        resolveAll()
        expect {
            alice.battlefield lacks "Treasure Token"
            captain.power shouldBe 3
        }
    }

    // CR 701.6a, 608.2h: X is the countered spell's mana value as it last existed: four Treasures for a four-mana creature spell
    @Test
    fun charmEmbezzlementMakesTreasuresForTheCounteredSpellsManaValue() = scenario {
        turn(number = 2, active = bob)
        bob.battlefield("Forest", "Forest", "Forest", "Forest")
        bob.hand(tusker)
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(embezzlement)
        bob.casts(tusker)
        bob.passes()
        alice.casts(embezzlement, target = tusker)
        resolveAll()
        expect {
            bob.graveyard has tusker
            tokens("Treasure Token").size shouldBe 4
            tokens("Treasure Token").map { CardRef(it, "Treasure Token").controller } shouldBe List(4) { alice.id }
        }
    }

    // CR 115.1, 111.2: the dying Brigands' controller targets one opponent, and only that opponent creates the two Treasures and
    // controls them
    @Test
    fun bountiedBrigandsGivesTheTargetedOpponentTwoTreasures() = scenario(players = 3) {
        alice.battlefield(brigands, "Mountain", "Mountain")
        alice.hand(fusillade)
        alice.casts(fusillade, target = brigands)
        resolveAll()
        targetsIfAsked("carol")
        resolveAll()
        expect {
            alice.graveyard has brigands
            tokens("Treasure Token").size shouldBe 2
            tokens("Treasure Token").map { CardRef(it, "Treasure Token").controller } shouldBe List(2) { carol.id }
        }
    }
}
