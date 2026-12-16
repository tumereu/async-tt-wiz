package arcanum.engine.sets.eld

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertTrue

/** ELD chunk 05a: combat damage of your creatures that can't be prevented, damage to the controller of a spell that targets this creature,
 * conditions on the defending player's hand, a card exiled from the defending player's library cast in a turn you attacked with a Rogue,
 * destroying the targets that are Walls, and creatures entering or dying that don't cause abilities to trigger. */
class EldChunk05aEffectsScenariosTest {
    private val hound = Cards.invent("Hollowmere Hound", "{2}{G}{G}", "Legendary Creature — Beast", """
        Vigilance, deathtouch, haste
        Hollowmere Hound can't be blocked by creatures with power 2 or less.
        Combat damage that would be dealt by creatures you control can't be prevented.
        Whenever Hollowmere Hound deals combat damage to an opponent, it deals that much damage to target planeswalker that player controls.
    """, "4/4")
    private val lull = Cards.invent("Eld5a Mist Lull", "{G}", "Instant", "Prevent all combat damage that would be dealt this turn.")
    private val cragbreaker = Cards.inventFaces("Adventure",
        face("Cragbreaker Ogre", "{2}{R}", "Creature — Giant",
            "Whenever this creature becomes the target of a spell, this creature deals 2 damage to that spell's controller.", "4/3", null, null),
        face("Pebble Crush", "{1}{R}", "Instant — Adventure", "Damage can't be prevented this turn. Pebble Crush deals 2 damage to any target.", null, null, null))
    private val reaver = Cards.inventFaces("Adventure",
        face("Dusk Reaver", "{5}{B}{B}", "Creature — Specter",
            "Whenever this creature attacks, if defending player has two or fewer cards in hand, it gains flying until end of turn.", "4/5", null, null),
        face("Reap Dread", "{3}{B}", "Sorcery — Adventure",
            "Target opponent discards two cards. (Then exile this card. You may cast the creature later from exile.)", null, null, null))
    private val cutter = Cards.invent("Purse Cutter", "{1}{R}", "Creature — Human Archer Rogue", """
        Reach, haste
        Whenever this creature attacks, if defending player has more cards in hand than you, exile the top card of their library. During any turn you attacked with a Rogue, you may cast that card and you may spend mana as though it were mana of any color to cast that spell.
    """, "2/2")
    private val topple = Cards.invent("Topple the Cottage", "{2}{R}", "Sorcery",
        "Up to three target creatures can't block this turn. Destroy any of them that are Walls.")
    private val sprite = Cards.invent("Stillwing Sprite", "{1}{W}", "Creature — Faerie", """
        Flying, lifelink
        Creatures entering or dying don't cause abilities to trigger.
    """, "1/2")
    private val bell = Cards.invent("Eld5a Grave Bell", "{1}{B}", "Enchantment", "Whenever a creature dies, you gain 1 life.")
    private val gateWarden = Cards.invent("Eld5a Gate Warden", "{1}{W}", "Creature — Human Soldier", "Whenever another creature enters, you gain 1 life.", "1/1")
    private val ruinfall = Cards.invent("Eld5a Ruinfall", "{B}{B}", "Sorcery", "Destroy all creatures.")

    private fun Scenario.toBlockers() {
        advanceTo(TurnStep.DeclareBlockers)
    }

    private fun Scenario.castable(name: String): Boolean =
        Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(name) }

    // CR 615.12: the fog prevents the blocking Ogre's damage, but not the damage Alice's creatures deal (the unblocked Hound's and the blocked Bear's)
    @Test
    fun houndsCombatDamageAndItsAlliesCantBePrevented() = scenario {
        alice.battlefield(hound, Plain.bear)
        bob.battlefield(Plain.ogre, "Forest")
        bob.hand(lull)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hound, Plain.bear)
        resolveAll()
        toBlockers()
        bob.blocks(Plain.ogre to Plain.bear)
        alice.passes()
        bob.casts(lull)
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 16
            alice.battlefield has Plain.bear
            Plain.ogre.view.obj?.damage shouldBe 2
        }
    }

    // CR 115.10, 603.2: a spell targeting it hurts that spell's controller (Alice's own pump hurts Alice, Carol's Spark Carol); Bob's ability
    // targeting it doesn't
    @Test
    fun cragbreakerHurtsTheControllerOfASpellTargetingIt() = scenario(players = 3) {
        alice.battlefield("Cragbreaker Ogre", "Forest")
        alice.hand(Plain.pump)
        bob.battlefield(Plain.pinger)
        carol.battlefield("Mountain")
        carol.hand(Plain.shock)
        alice.casts(Plain.pump, target = "Cragbreaker Ogre")
        resolveAll()
        expect { alice.life shouldBe 18 }
        alice.passes()
        bob.activates(Plain.pinger, target = "Cragbreaker Ogre")
        resolveAll()
        expect { bob.life shouldBe 20 }
        alice.passes()
        bob.passes()
        carol.casts(Plain.shock, target = "Cragbreaker Ogre")
        resolveAll()
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
            "Cragbreaker Ogre".view.obj?.damage shouldBe 3
        }
    }

    // CR 603.4, 508.5: the defending player is the one this creature attacks: Carol with two cards gives it flying, Bob with three wouldn't
    @Test
    fun duskReaverFliesAgainstAPlayerWithTwoOrFewerCards() = scenario(players = 3) {
        alice.battlefield("Dusk Reaver")
        bob.hand("Island", "Island", "Island")
        carol.hand("Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Dusk Reaver", defender = "carol")
        resolveAll()
        expect { "Dusk Reaver" hasKeyword Keyword.Flying.kind }
    }

    // CR 603.4: no flying while attacking Bob, who has three cards (Carol's two don't matter)
    @Test
    fun duskReaverDoesntFlyAgainstAPlayerWithThreeCards() = scenario(players = 3) {
        alice.battlefield("Dusk Reaver")
        bob.hand("Island", "Island", "Island")
        carol.hand("Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks("Dusk Reaver", defender = "bob")
        resolveAll()
        expect { "Dusk Reaver" lacksKeyword Keyword.Flying.kind }
    }

    // CR 603.4, 508.5: attacking Carol, who has fewer cards than Alice, exiles nothing, even though Bob has more
    @Test
    fun purseCutterExilesNothingFromAPlayerWithFewerCards() = scenario(players = 3) {
        alice.battlefield(cutter)
        alice.hand("Plains")
        bob.hand("Island", "Island", "Island")
        bob.library(Plain.bear)
        carol.library(Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cutter, defender = "carol")
        resolveAll()
        expect {
            bob.library has Plain.bear
            carol.library has Plain.ogre
        }
    }

    // CR 603.4, 508.5, 609.4b: attacking Bob, who has more cards, exiles his top card; Alice casts it after combat paying with Mountains (mana
    // spent as though it were mana of any color)
    @Test
    fun purseCutterCastsTheExiledCardAfterCombat() = scenario {
        alice.battlefield(cutter, "Mountain", "Mountain")
        alice.hand("Plains")
        alice.library("Plains", "Plains")
        bob.hand("Island", "Island", "Island")
        bob.library(Plain.bear, "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cutter)
        resolveAll()
        expect { bob.exile has Plain.bear }
        toBlockers()
        if (state.priority.holder == null) bob.blocks()
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(Plain.bear, way = permitted(Plain.bear))
        resolveAll()
        expect { alice.battlefield has Plain.bear }
    }

    // CR 400.7, 508.1a: the permission lasts while the card stays exiled, but works only in a turn Alice attacked with a Rogue
    @Test
    fun purseCuttersCardWaitsForARogueAttack() = scenario {
        alice.battlefield(cutter, "Mountain", "Mountain")
        alice.hand("Plains")
        alice.library("Plains", "Plains")
        bob.hand("Island", "Island", "Island", "Island")
        bob.library(Plain.bear, "Island", "Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cutter)
        resolveAll()
        expect { bob.exile has Plain.bear }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertTrue(!castable(Plain.bear), "no Rogue has attacked this turn")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cutter)
        resolveAll()
        toBlockers()
        if (state.priority.holder == null) bob.blocks()
        advanceTo(TurnStep.PostcombatMain)
        assertTrue(castable(Plain.bear), "a Rogue attacked this turn")
    }

    // CR 608.2b, 701.8a: of the targets, only the Wall is destroyed; the Bear stays
    @Test
    fun toppleDestroysOnlyTheWalls() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain")
        alice.hand(topple)
        bob.battlefield(Plain.wall, Plain.bear)
        alice.casts(topple, targets = listOf(Plain.wall, Plain.bear))
        resolveAll()
        expect {
            bob.graveyard has Plain.wall
            bob.battlefield has Plain.bear
        }
    }

    // CR 603.2, 700.4: with the Sprite out, neither the Bear entering nor the Ogre dying triggers anything
    @Test
    fun stillwingSpriteMutesEnteringAndDying() = scenario {
        alice.battlefield(sprite, "Swamp", "Forest", "Forest")
        alice.hand(Plain.bear, Plain.doom)
        bob.battlefield(bell, gateWarden, Plain.ogre)
        alice.casts(Plain.bear, paying = listOf("Forest", "Forest#1"))
        resolveAll()
        alice.casts(Plain.doom, target = Plain.ogre)
        resolveAll()
        expect {
            bob.graveyard has Plain.ogre
            bob.life shouldBe 20
        }
    }

    // CR 603.10a: dying looks back in time, so creatures dying together with the Sprite trigger nothing either; afterwards a creature dying does
    @Test
    fun creaturesDyingWithStillwingSpriteTriggerNothing() = scenario {
        alice.battlefield(sprite, "Swamp", "Swamp", "Swamp", "Forest", "Forest")
        alice.hand(ruinfall, Plain.bear, Plain.doom)
        bob.battlefield(bell, Plain.ogre)
        alice.casts(ruinfall, paying = listOf("Swamp", "Swamp#1"))
        resolveAll()
        expect {
            alice.graveyard has sprite
            bob.graveyard has Plain.ogre
            bob.life shouldBe 20
        }
        alice.casts(Plain.bear, paying = listOf("Forest", "Forest#1"))
        resolveAll()
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        expect { bob.life shouldBe 21 }
    }
}
