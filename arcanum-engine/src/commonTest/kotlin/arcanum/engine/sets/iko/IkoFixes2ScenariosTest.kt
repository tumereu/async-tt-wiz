package arcanum.engine.sets.iko

import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test

/** IKO fixes 2: an Equipment's trigger on the equipped creature dealing damage to a blocker ("each other creature defending player
 * controls"), and a sacrificed attacker's blockers found by last-known information. */
class IkoFixes2ScenariosTest {
    private val sickle = Cards.invent("IkoFix Chain Sickle", "{3}", "Artifact — Equipment",
        "Whenever equipped creature deals damage to a blocking creature, this Equipment deals that much damage to each other creature defending player controls.\nEquip {3}")
    private val ox = Cards.invent("IkoFix Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val brute = Cards.invent("IkoFix Rockhide Brute", "{4}{G}", "Creature — Beast", "", "4/4")
    private val bear = Cards.invent("IkoFix Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val cub = Cards.invent("IkoFix Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val lurker = Cards.invent("IkoFix Pond Lurker", "{1}{U}", "Creature — Fish", "", "2/2")

    // CR 608.2c, 508.5, 510.2: the 3/3 equipped creature attacks Carol and deals 3 damage to her blocking 4/4; the Equipment then deals 3 to
    // each other creature Carol controls (her 2/2 dies), not again to the blocker (it survives with 3 damage), and not to Bob's or Alice's
    @Test
    fun equipmentDamagesEachOtherCreatureOfTheEquippedCreaturesDefendingPlayer() = scenario(players = 3) {
        alice.battlefield(sickle, ox, cub)
        attach(sickle, ox)
        bob.battlefield(lurker)
        carol.battlefield(brute, bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        carol.blocks(brute to ox)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            carol.graveyard has bear
            carol.battlefield has brute
            card(brute).view.obj?.damage shouldBe 3
            bob.battlefield has lurker
            alice.battlefield has cub
        }
    }

    private val tactician = Cards.invent("IkoFix Goblin Tactician", "{3}{R}", "Legendary Creature — Goblin Advisor",
        "Whenever another Goblin you control becomes blocked, sacrifice it. If you do, it deals 4 damage to each creature blocking it.", "3/2")
    private val raider = Cards.invent("IkoFix Goblin Raider", "{1}{R}", "Creature — Goblin Warrior", "", "2/2")

    // CR 608.2h, 506.4, 509.1h: the sacrificed Goblin, as it last existed, deals 4 damage to each creature that was blocking it (the 4/4
    // and the 2/2 die), not to Bob's creature blocking another attacker nor to Carol's
    @Test
    fun sacrificedAttackerDealsDamageToEachCreatureThatWasBlockingIt() = scenario(players = 3) {
        alice.battlefield(tactician, raider, ox)
        bob.battlefield(brute, bear, cub)
        carol.battlefield(lurker)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider, ox, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(brute to raider, bear to raider, cub to ox)
        resolveAll()
        expect {
            alice.graveyard has raider
            bob.graveyard has brute
            bob.graveyard has bear
            bob.battlefield has cub
            carol.battlefield has lurker
        }
    }
}
