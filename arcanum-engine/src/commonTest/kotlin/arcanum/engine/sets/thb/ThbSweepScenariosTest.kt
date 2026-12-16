package arcanum.engine.sets.thb

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test

/** THB sweep: siblings of the rules fixes found while working the set, each played here: "that creature" a trigger names when its
 * effect waits for a later step (a delayed trigger has its own event, CR 603.7c), a mana amount read with the colour still to be chosen,
 * the attackers a blocker that left had blocked, devotion with an increase whose ability was removed, and "it" after a flicker. */
class ThbSweepScenariosTest {
    private val bear = Cards.invent("ThbSweep Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val wall = Cards.invent("ThbSweep Stout Ox", "{3}{G}", "Creature — Ox", "", "1/5")

    // ---- "that creature" in a delayed trigger (thb chunk 06a: "that creature" of a block trigger; the delayed trigger has its own
    // event, so the creature the trigger named is fixed as the trigger resolves, CR 603.7c)

    private val basilisk = Cards.invent("ThbSweep Gazing Basilisk", "{2}{G}", "Creature — Basilisk",
        "Whenever this creature blocks or becomes blocked by a creature, destroy that creature at end of combat.", "0/4")
    private val stareLizard = Cards.invent("ThbSweep Staring Lizard", "{2}{G}", "Creature — Lizard",
        "Whenever this creature deals combat damage to a creature, destroy that creature at end of combat.", "1/4")
    private val sawOgre = Cards.invent("ThbSweep Sawblade Ogre", "{2}{R}", "Creature — Ogre",
        "Whenever this creature blocks or becomes blocked by a creature, this creature deals 1 damage to that creature at end of combat.", "0/4")
    private val bell = Cards.invent("ThbSweep Tolling Bell", "{4}", "Artifact",
        "At the beginning of your upkeep, you may have target creature you control get +X/+X until end of turn, where X is the number of creatures you control. If you do, sacrifice that creature at the beginning of the next end step.")
    private val thief = Cards.invent("ThbSweep Merry Pickpocket", "{2}{U}", "Creature — Human Rogue",
        "Whenever you attack, up to one target attacking creature can't be blocked this turn. Return that creature to its owner's hand at the beginning of the next end step.", "1/1")

    // CR 603.7c, 509.3c: the creature that became blocked by the basilisk is destroyed at end of combat, though the delayed trigger's own
    // event (the step beginning) has no other combatant
    @Test
    fun aBlockedAttackerIsDestroyedAtEndOfCombat() = scenario {
        alice.battlefield(wall)
        bob.battlefield(basilisk)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wall, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(basilisk to wall)
        playOut()
        advanceTo(TurnStep.EndOfCombat)
        playOut()
        expect {
            alice.graveyard has wall
            bob.battlefield has basilisk
        }
    }

    // CR 603.7c, 509.3d: the same for the creature blocking the basilisk, in a three-player game
    @Test
    fun aBlockerIsDestroyedAtEndOfCombat() = scenario(players = 3) {
        alice.battlefield(basilisk)
        carol.battlefield(wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(basilisk, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        carol.blocks(wall to basilisk)
        playOut()
        advanceTo(TurnStep.EndOfCombat)
        playOut()
        expect {
            carol.graveyard has wall
            alice.battlefield has basilisk
        }
    }

    // CR 603.7c, 510.3a: the creature dealt combat damage is destroyed at end of combat
    @Test
    fun aCreatureDealtCombatDamageIsDestroyedAtEndOfCombat() = scenario {
        alice.battlefield(stareLizard)
        bob.battlefield(wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(stareLizard, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(wall to stareLizard)
        playOut()
        advanceTo(TurnStep.EndOfCombat)
        playOut()
        expect { bob.graveyard has wall }
    }

    // CR 603.7c: the delayed damage goes to the creature that blocked
    @Test
    fun delayedDamageGoesToTheBlocker() = scenario {
        alice.battlefield(sawOgre)
        bob.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sawOgre, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(bear to sawOgre)
        playOut()
        advanceTo(TurnStep.EndOfCombat)
        playOut()
        expect { bear.view.obj?.damage shouldBe 1 }
    }

    // CR 603.7c, 608.2c: "that creature" is the target of the upkeep trigger (its event has no creature), sacrificed at the end step
    @Test
    fun theTargetedCreatureIsSacrificedAtTheEndStep() = scenario {
        alice.battlefield(bell, bear)
        alice.library("Forest", "Forest")
        turn(number = 2, active = alice, step = TurnStep.Untap)
        advanceTo(TurnStep.Upkeep, turn = 2)
        playOut(bear)
        advanceTo(TurnStep.PrecombatMain)
        expect { bear.power shouldBe 3 }
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.graveyard has bear }
    }

    // CR 603.7c, 608.2c: "that creature" is the targeted attacker (the attack trigger's event names no single creature), returned to
    // its owner's hand at the end step
    @Test
    fun theTargetedAttackerReturnsToHandAtTheEndStep() = scenario(players = 3) {
        alice.battlefield(thief, bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "carol")
        playOut(bear)
        advanceTo(TurnStep.End)
        playOut()
        expect {
            alice.hand has bear
            alice.battlefield has thief
        }
    }

    // ---- a mana ability's amount read with the colour it chooses (thb chunk 07a: devotion to that colour; the same for any amount that
    // reads the chosen colour, CR 605.3b)

    private val prism = Cards.invent("ThbSweep Chroma Prism", "{3}", "Artifact",
        "{T}: Choose a color. Add an amount of mana of that color equal to the number of permanents you control of that color.")
    private val greenElf = Cards.invent("ThbSweep Green Elf", "{G}", "Creature — Elf", "", "1/1")
    private val giant = Cards.invent("ThbSweep Verdant Giant", "{2}{G}{G}", "Creature — Giant", "", "4/4")

    // CR 605.3b, 105.2: the amount counts the permanents of the colour chosen as the ability resolves (two green ones), not another player's
    @Test
    fun aManaAmountCountsPermanentsOfTheChosenColour() = scenario(players = 3) {
        alice.battlefield(prism, bear, greenElf)
        bob.battlefield(giant)
        alice.activates(prism, color = Color.Green)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.Green))
        expect {
            alice.pool.size shouldBe 2
            alice.pool.all { it.color == Color.Green } shouldBe true
        }
    }

    // CR 601.2g, 605.3b: a spell's payment can tap it for the colour that makes enough
    @Test
    fun aChosenColourAmountPaysForASpell() = scenario {
        alice.battlefield(prism, bear, greenElf, greenElf, "Forest")
        alice.hand(giant)
        alice.casts(giant)
        playOut()
        expect {
            prism.tapped shouldBe true
            alice.battlefield has giant
        }
    }

    // ---- the creatures a blocker blocked, after it left the battlefield (the mirror of iko fixes' "each creature blocking it" of an attacker
    // that left: a blocker that leaves is removed from combat, CR 506.4, but the attackers it blocked stay blocked, CR 509.1h)

    private val martyr = Cards.invent("ThbSweep Shield Martyr", "{1}{W}", "Creature — Human Soldier",
        "Sacrifice this creature: Each creature blocked by this creature gets -2/-2 until end of turn.", "0/3")
    private val raider = Cards.invent("ThbSweep Raider", "{1}{R}", "Creature — Human Warrior", "", "2/2")

    // CR 608.2h, 506.4, 509.1h: the sacrificed blocker, as it last existed, was blocking the bear: it gets -2/-2; the other attacker doesn't
    @Test
    fun aSacrificedBlockersAttackersAreTheOnesItBlocked() = scenario(players = 3) {
        alice.battlefield(bear, raider)
        bob.battlefield(martyr)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, raider, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(martyr to bear)
        passPriority()
        bob.activates(martyr)
        playOut()
        expect {
            bob.graveyard has martyr
            alice.graveyard has bear
            alice.battlefield has raider
        }
    }

    // ---- devotion read after layers 1-3 in every count (thb fixes: an increase whose ability a layer-6 effect removed still counts, CR
    // 700.5a): the same for a mana ability's amount and for a power set by devotion

    private val shrine = Cards.invent("ThbSweep Shrine of Echoes", "{3}", "Artifact",
        "Your devotion to each color and each combination of colors is increased by one.")
    private val brand = Cards.invent("ThbSweep Silencing Brand", "{1}{U}", "Enchantment — Aura", """
        Enchant permanent
        Enchanted permanent loses all abilities.
    """.trimIndent())
    private val devotedLotus = Cards.invent("ThbSweep Devoted Lotus", "{4}", "Artifact",
        "{T}: Choose a color. Add an amount of mana of that color equal to your devotion to that color.")
    private val devotee = Cards.invent("ThbSweep Green Devotee", "{1}{G}", "Creature — Elf",
        "This creature's power is equal to your devotion to green.", "*/4")

    // CR 700.5a, 605.3b: the Shrine whose ability was removed still adds one: Elf 1 + Shrine 1 = 2 green mana; Bob's green permanent and
    // Bob's own Shrine don't count for Alice
    @Test
    fun aManaAmountOfDevotionCountsAnIncreaseWhoseAbilityWasRemoved() = scenario(players = 3) {
        alice.battlefield(devotedLotus, greenElf, shrine, brand)
        attach(brand, shrine)
        bob.battlefield(giant, shrine)
        alice.activates(devotedLotus, color = Color.Green)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.Green))
        expect {
            alice.pool.size shouldBe 2
            alice.pool.all { it.color == Color.Green } shouldBe true
        }
    }

    // CR 700.5a, 613.4a: a power set by devotion (layer 7a) counts the increase too: Devotee 1 + Elf 1 + Shrine 1
    @Test
    fun aPowerSetByDevotionCountsAnIncreaseWhoseAbilityWasRemoved() = scenario {
        alice.battlefield(devotee, greenElf, shrine, brand)
        attach(brand, shrine)
        expect { devotee.power shouldBe 3 }
    }

    // ---- "it" after a target moved to a public zone, then returned (thb chunk 06b and fixes: the card it became, not the source nor the
    // trigger's object, CR 400.7j)

    private val reaver = Cards.invent("ThbSweep Rift Reaver", "{2}{U}{U}", "Creature — Spirit",
        "Whenever this creature deals combat damage to a player, exile target creature that player controls, then return it to the battlefield under your control.", "2/2")

    // CR 400.7j, 110.2a, 510.3a: the exiled card returns under Alice's control; the Reaver (the source) stays where it is, and the damaged
    // player's (Carol's) creature is the one taken, not Bob's
    @Test
    fun aDamageTriggerFlickersTheDamagedPlayersCreatureToItsController() = scenario(players = 3) {
        alice.battlefield(reaver)
        bob.battlefield(wall)
        carol.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(reaver, defender = "carol")
        advanceTo(TurnStep.CombatDamage)
        playOut(bear)
        expect {
            alice.battlefield has bear
            alice.battlefield has reaver
            carol.battlefield lacks bear
            bob.battlefield has wall
        }
    }
}
