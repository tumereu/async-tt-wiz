package arcanum.engine.sets.akh

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** AKH chunk 05, played: an Aura whose enters trigger may have the enchanted creature fight an opponent's creature, an Aura granting a
 * sacrifice ability to an opponent's creature, a Curse that makes its player sacrifice or lose life (and one with nothing that can be
 * sacrificed), and a Curse draining its player for each creature entering under their control. */
class AkhChunk05EnchantScenariosTest {
    private val brawn = Cards.invent("Sigil of Brawn", "{2}{G}", "Enchantment — Aura Cartouche", """
        Enchant creature you control
        When this Aura enters, you may have enchanted creature fight target creature an opponent controls. (Each deals damage equal to its power to the other.)
        Enchanted creature gets +1/+1 and has trample.
    """)
    private val slumber = Cards.invent("Enforced Slumber", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't attack or block.
        Enchanted creature has "{2}, Sacrifice this creature: You gain 2 life."
    """)
    private val verity = Cards.invent("Bitter Verity", "{5}{B}{B}", "Enchantment — Aura Curse", """
        Enchant player
        At the beginning of enchanted player's upkeep, that player sacrifices a creature or planeswalker of their choice. If the player can't, they lose 5 life.
    """)
    private val hex = Cards.invent("Intruder's Hex", "{1}{B}", "Enchantment — Aura Curse", """
        Enchant player
        Whenever a creature enchanted player controls enters, that player loses 1 life and you gain 1 life.
    """)

    private val bear = Cards.invent("Akh Sigil Bear", "{1}{G}", "Creature — Bear", "", "2/4")
    private val cub = Cards.invent("Akh Sigil Cub", "{G}", "Creature — Bear", "", "1/1")
    private val wolf = Cards.invent("Akh Sigil Wolf", "{2}{G}", "Creature — Wolf", "", "3/3")
    private val ogre = Cards.invent("Akh Sigil Ogre", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val hound = Cards.invent("Akh Rest Hound", "{1}{W}", "Creature — Dog", "", "2/2")
    private val golem = Cards.invent("Akh Unyielding Golem", "{3}", "Artifact Creature — Golem", "This creature can't be sacrificed.", "2/2")
    private val walker = Cards.invent("Akh Verity Walker", "{2}{W}{W}", "Legendary Planeswalker — Gideon", "[+1]: You gain 1 life.", loyalty = "3")
    private val muster = Cards.invent("Akh Hex Muster", "{W}", "Instant", "Each player creates a 1/1 white Soldier creature token.")
    private val shatter = Cards.invent("Akh Sigil Shatter", "{0}", "Instant", "Destroy target enchantment.")

    // CR 115.1, 603.3d: only an opponent's creature can be the target, chosen as the trigger is put on the stack (3 players); CR 603.5: the
    // fight is chosen as it resolves; CR 701.14a, 613.4c: the enchanted Bear, 3/5 with the Aura, deals 3 to Carol's Wolf and takes 3
    @Test
    fun brawnMayHaveTheEnchantedCreatureFight() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", bear, cub)
        bob.battlefield(ogre)
        carol.battlefield(wolf)
        alice.hand(brawn)
        alice.casts(brawn, target = bear)
        resolveAll()
        assertEquals(setOf(TargetRef.Object(card(ogre)), TargetRef.Object(card(wolf))), decision<Decision.Targets>().options.toSet())
        targets(wolf)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            carol.graveyard has wolf
            alice.battlefield has bear
            bear.power shouldBe 3
            bear.view.obj?.damage shouldBe 3
            bob.battlefield has ogre
            ogre.view.obj?.damage shouldBe 0
        }
    }

    // CR 608.2h, 113.7a: Bob destroys the Aura in response; "enchanted creature" is the Bear it last enchanted, which still fights, now 2/4:
    // it deals 2 to the Wolf, which survives (3 players)
    @Test
    fun brawnsCreatureStillFightsAfterTheAuraLeaves() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", bear)
        bob.hand(shatter)
        carol.battlefield(wolf)
        alice.hand(brawn)
        alice.casts(brawn, target = bear)
        resolve()
        targetsIfAsked(wolf)
        alice.passes()
        bob.casts(shatter, target = brawn)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            alice.graveyard has brawn
            bear.power shouldBe 2
            bear.view.obj?.damage shouldBe 3
            carol.battlefield has wolf
            wolf.view.obj?.damage shouldBe 2
        }
    }

    // CR 113.10, 602.2: the granted ability is the creature's, so Bob, its controller, activates it and gains the life, not the Aura's
    // controller; CR 704.5m: the Aura, attached to nothing, goes to Alice's graveyard
    @Test
    fun slumberingCreaturesControllerSacrificesItForLife() = scenario {
        alice.battlefield(slumber)
        bob.battlefield("Plains", "Plains", hound)
        attach(slumber, hound)
        turn(number = 2, active = bob)
        bob.activates(hound)
        resolveAll()
        expect {
            bob.graveyard has hound
            bob.life shouldBe 22
            alice.life shouldBe 20
            alice.graveyard has slumber
        }
    }

    // CR 701.21a, 118.12 (the audit): Bob's only creature can't be sacrificed, so it isn't offered, he can't sacrifice and loses 5 life;
    // CR 303.4b, 503.1: only the enchanted player's upkeep triggers it, Carol's doesn't (3 players)
    @Test
    fun verityTakesFiveLifeWhenNothingCanBeSacrificed() = scenario(players = 3) {
        alice.battlefield(verity)
        attach(verity, "bob")
        bob.battlefield(golem)
        carol.battlefield(wolf)
        alice.library("Swamp", "Swamp")
        bob.library("Swamp", "Swamp")
        carol.library("Swamp", "Swamp")
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        expect {
            bob.life shouldBe 15
            bob.battlefield has golem
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect {
            carol.life shouldBe 20
            carol.battlefield has wolf
        }
    }

    // CR 701.21a: "a creature or planeswalker of their choice": Bob sacrifices his planeswalker, keeps his creature and loses no life
    @Test
    fun veritySacrificesThePlaneswalkerItsPlayerChooses() = scenario {
        alice.battlefield(verity)
        attach(verity, "bob")
        bob.battlefield(wolf)
        bob.battlefield(walker, counters = listOf(CounterKind.Loyalty to 3))
        alice.library("Swamp", "Swamp")
        bob.library("Swamp", "Swamp")
        advanceTo(TurnStep.Upkeep, turn = 2)
        resolveAll()
        bob.chooses(walker)
        resolveAll()
        expect {
            bob.graveyard has walker
            bob.battlefield has wolf
            bob.life shouldBe 20
        }
    }

    // CR 603.6a, 110.2: of the three Soldiers entering at once, only Bob's is a creature the enchanted player controls: Bob loses 1 and Alice
    // gains 1, once (3 players)
    @Test
    fun hexDrainsForEachCreatureEnteringUnderTheEnchantedPlayer() = scenario(players = 3) {
        alice.battlefield("Plains", hex)
        attach(hex, "bob")
        alice.hand(muster)
        alice.casts(muster)
        resolveAll()
        expect {
            bob.life shouldBe 19
            alice.life shouldBe 21
            carol.life shouldBe 20
        }
    }
}
