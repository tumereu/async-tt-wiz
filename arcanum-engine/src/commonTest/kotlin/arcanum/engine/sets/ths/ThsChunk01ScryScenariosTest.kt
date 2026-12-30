package arcanum.engine.sets.ths

import arcanum.api.CardType
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.salve
import arcanum.engine.sets.ths.ThsPlain.seal
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.sets.ths.ThsPlain.veil
import arcanum.engine.sets.ths.ThsPlain.votary
import kotlin.test.Test

/** Chunk 1 of THS, Scry: a creature that can't be regenerated this turn, spells that scry whatever became of their first part, a creature
 * that taps itself for hexproof, a scry whenever another creature dies, and a God whose devotion changes. */
class ThsChunk01ScryScenariosTest {
    private val rage = Cards.invent("Vulkhar's Rage", "{4}{R}", "Sorcery",
        "Vulkhar's Rage deals 4 damage to target creature. It can't be regenerated this turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)")
    private val lance = Cards.invent("Magma Lance", "{1}{R}", "Instant", "Magma Lance deals 2 damage to any target. Scry 2.")
    private val banish = Cards.invent("Banish the Foul", "{5}{W}", "Sorcery",
        "Destroy target creature with power 4 or greater. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)")
    private val hopes = Cards.invent("Dampened Hopes", "{1}{U}", "Instant",
        "Counter target spell unless its controller pays {1}. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)")
    private val revenge = Cards.invent("Tidemother's Revenge", "{5}{U}", "Sorcery",
        "Return up to three target creatures your opponents control to their owners' hands. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)")
    private val homeward = Cards.invent("Voyager's Return", "{1}{U}", "Instant",
        "Return target creature to its owner's hand. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)")
    private val valor = Cards.invent("Phalanx Valor", "{1}{W}", "Instant",
        "Target creature gets +2/+2 until end of turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)")
    private val might = Cards.invent("Might of the Titans", "{R}", "Instant",
        "Target creature gets +3/+1 until end of turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)")
    private val astray = Cards.invent("Astray in the Maze", "{U}", "Instant",
        "Target creature gets -3/-0 until end of turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)")
    private val betrayal = Cards.invent("Whisper of Betrayal", "{3}{R}", "Sorcery",
        "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn. Scry 1. (Look at the top card of your library. You may put that card on the bottom.)")
    private val sphinx = Cards.invent("Augur Sphinx of Meletia", "{3}{U}{U}", "Creature — Sphinx", """
        Flying
        Discard a card: This creature gains hexproof until end of turn. Tap it.
        Whenever this creature attacks, scry 3.
    """, "3/5")
    private val reaper = Cards.invent("Briar Reaper", "{2}{B}{G}", "Creature — Gorgon", """
        Whenever another creature dies, scry 1.
        {B}: This creature gains deathtouch until end of turn.
        {1}{G}: This creature gains hexproof until end of turn.
    """, "4/5")
    private val thalassia = Cards.invent("Thalassia, Lady of the Tides", "{2}{U}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to blue is less than five, Thalassia isn't a creature. (Each {U} in the mana costs of permanents you control counts toward your devotion to blue.)
        At the beginning of your upkeep, scry 1.
        {1}{U}: Target creature you control can't be blocked this turn.
    """, "5/5")

    private fun lands(name: String, count: Int) = Array(count) { name }

    // ---- "It can't be regenerated this turn." (CR 701.19c)

    // CR 701.19c, 704.5g, 608.2c: the shield made in response doesn't apply to the lethal damage's destruction, checked after the whole spell
    @Test
    fun lethalDamageBeatsARegenerationShield() = scenario {
        alice.battlefield(*lands("Mountain", 5))
        alice.hand(rage)
        alice.library("Island", "Forest")
        bob.battlefield(ogre, "Forest")
        bob.hand(salve)
        alice.casts(rage, target = ogre)
        alice.passes()
        bob.casts(salve, target = ogre)
        playOut("Island")
        expect {
            bob.graveyard has ogre
            alice.library.names shouldBe listOf("Forest", "Island")
        }
    }

    // CR 701.19c, 615.1a: the restriction is on the target, not on "a creature dealt damage this way": with all the damage prevented it still can't be
    // regenerated when something else destroys it that turn, by a shield made afterwards either
    @Test
    fun aCreatureWhoseDamageWasPreventedStillCantBeRegenerated() = scenario {
        alice.battlefield(*lands("Mountain", 5), "Swamp", "Swamp")
        alice.hand(rage, unmaking)
        bob.battlefield(ogre, "Plains", "Forest")
        bob.hand(veil, salve)
        alice.casts(rage, target = ogre)
        alice.passes()
        bob.casts(veil, target = ogre)
        playOut()
        expect {
            bob.battlefield has ogre
            ogre.view.obj?.damage shouldBe 0
        }
        alice.casts(unmaking, target = ogre)
        alice.passes()
        bob.casts(salve, target = ogre)
        playOut()
        expect { bob.graveyard has ogre }
    }

    // CR 514.2, 701.19a: next turn a shield works again
    @Test
    fun theCreatureCanBeRegeneratedNextTurn() = scenario {
        alice.battlefield(*lands("Mountain", 5), "Swamp", "Swamp")
        alice.hand(rage, unmaking)
        bob.battlefield(behemoth, "Forest")
        bob.hand(salve)
        bob.library("Plains", "Plains")
        alice.casts(rage, target = behemoth)
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(salve, target = behemoth)
        playOut()
        bob.passes()
        alice.casts(unmaking, target = behemoth)
        playOut()
        expect {
            bob.battlefield has behemoth
            behemoth.tapped shouldBe true
            alice.graveyard has unmaking
        }
    }

    // ---- The scry is an instruction of its own

    // CR 118.12a, 608.2c: the spell's controller pays: it isn't countered, and the scry happens all the same
    @Test
    fun theScryHappensWhenTheSpellIsPaidFor() = scenario(players = 3) {
        turn(number = 2, active = bob)
        bob.battlefield(*lands("Forest", 3))
        bob.hand(calf)
        alice.battlefield("Island", "Island")
        alice.hand(hopes)
        alice.library("Swamp", "Plains")
        bob.casts(calf)
        bob.passes()
        carol.passes()
        alice.casts(hopes, target = calf)
        playOut("Swamp")
        expect {
            bob.battlefield has calf
            alice.library.names shouldBe listOf("Plains", "Swamp")
        }
    }

    // CR 118.12a: not paid: countered, and the scry
    @Test
    fun theScryHappensWhenTheSpellIsCountered() = scenario {
        turn(number = 2, active = bob)
        bob.battlefield(*lands("Forest", 3))
        bob.hand(calf)
        alice.battlefield("Island", "Island")
        alice.hand(hopes)
        alice.library("Swamp", "Plains")
        bob.casts(calf)
        bob.passes()
        alice.casts(hopes, target = calf)
        playOut("Swamp", may = false)
        expect {
            bob.graveyard has calf
            alice.library.names shouldBe listOf("Plains", "Swamp")
        }
    }

    // CR 608.2b: the only target is gone: the spell doesn't resolve, no scry either
    @Test
    fun noScryWhenTheOnlyTargetIsGone() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(homeward)
        alice.library("Swamp", "Plains")
        bob.battlefield(calf, "Island", "Island")
        bob.hand(homeward)
        bob.library("Forest")
        alice.casts(homeward, target = calf)
        alice.passes()
        bob.casts(homeward, target = calf)
        playOut("Swamp")
        expect {
            bob.hand has calf
            alice.library.names shouldBe listOf("Swamp", "Plains")
        }
    }

    // CR 608.2b, 208.1: the power is checked again on resolution: at 1 the creature is an illegal target
    @Test
    fun aCreatureWeakenedInResponseIsNotDestroyed() = scenario {
        alice.battlefield(*lands("Plains", 6))
        alice.hand(banish)
        alice.library("Swamp", "Mountain")
        bob.battlefield(ogre, "Island")
        bob.hand(astray)
        bob.library("Forest")
        alice.casts(banish, target = ogre)
        alice.passes()
        bob.casts(astray, target = ogre)
        playOut("Swamp")
        expect {
            bob.battlefield has ogre
            ogre.power shouldBe 1
            ogre.toughness shouldBe 4
            alice.library.names shouldBe listOf("Swamp", "Mountain")
        }
    }

    // CR 613.4c, 208.1: +3/+1 makes a 2/2 a legal target for "power 4 or greater"
    @Test
    fun aCreatureStrengthenedFirstIsDestroyed() = scenario {
        alice.battlefield(*lands("Plains", 6), "Mountain")
        alice.hand(might, banish)
        bob.battlefield(calf)
        alice.casts(might, target = calf, paying = listOf("Mountain"))
        playOut()
        expect {
            calf.power shouldBe 5
            calf.toughness shouldBe 3
        }
        alice.casts(banish, target = calf)
        playOut()
        expect { bob.graveyard has calf }
    }

    // CR 701.22a, 608.2c: each spell's controller scries their own library; the +2/+2 is there when the damage is dealt
    @Test
    fun aCreatureGrownInResponseSurvivesAndBothPlayersScry() = scenario {
        turn(number = 2, active = bob)
        bob.battlefield("Mountain", "Mountain")
        bob.hand(lance)
        bob.library("Swamp", "Forest", "Mountain")
        alice.battlefield(calf, "Plains", "Plains")
        alice.hand(valor)
        alice.library("Island", "Plains")
        bob.casts(lance, target = calf)
        bob.passes()
        alice.casts(valor, target = calf)
        playOut("Island", "Forest")
        expect {
            alice.battlefield has calf
            calf.toughness shouldBe 4
            calf.view.obj?.damage shouldBe 2
            alice.library.names shouldBe listOf("Plains", "Island")
            bob.library.names shouldBe listOf("Swamp", "Mountain", "Forest")
        }
    }

    // CR 400.3, 102.2: creatures of several opponents, each to its owner's hand, one of them Alice's own card that Carol controls
    @Test
    fun creaturesOfSeveralOpponentsReturnToTheirOwners() = scenario(players = 3) {
        alice.battlefield(*lands("Island", 6), votary)
        alice.hand(revenge)
        alice.library("Swamp", "Plains")
        bob.battlefield(calf)
        carol.battlefield(ogre)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(votary), duration = Duration.Indefinitely)
        alice.casts(revenge, targets = listOf(calf, ogre, votary))
        playOut("Swamp")
        expect {
            bob.hand has calf
            carol.hand has ogre
            alice.hand has votary
            alice.library.names shouldBe listOf("Plains", "Swamp")
        }
    }

    // CR 613.1b, 702.10b, 514.2: untapped and hasty under Alice's control, it attacks another opponent; back to Bob as the turn ends
    @Test
    fun theBorrowedCreatureAttacksAndGoesBack() = scenario(players = 3) {
        alice.battlefield(*lands("Mountain", 4))
        alice.hand(betrayal)
        bob.battlefield(ogre, tapped = true)
        alice.casts(betrayal, target = ogre)
        playOut()
        expect {
            alice.battlefield has ogre
            ogre.tapped shouldBe false
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre, defender = "carol")
        advanceTo(TurnStep.EndOfCombat)
        expect { carol.life shouldBe 16 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { bob.battlefield has ogre }
    }

    // ---- Creatures

    // CR 602.2b, 702.11b, 608.2b: tapping it is no cost, so a tapped one can do it too; the spell that targeted it doesn't resolve
    @Test
    fun aTappedSphinxStillGainsHexproofForACard() = scenario {
        turn(number = 2, active = bob)
        bob.battlefield("Swamp", "Swamp")
        bob.hand(unmaking)
        alice.battlefield(sphinx, tapped = true)
        alice.hand("Island", "Forest")
        bob.casts(unmaking, target = sphinx)
        bob.passes()
        alice.activates(sphinx, choosing = listOf("Island"))
        playOut()
        expect {
            alice.battlefield has sphinx
            sphinx hasKeyword Keyword.Hexproof.kind
            sphinx.tapped shouldBe true
            alice.graveyard has "Island"
            alice.hand has "Forest"
        }
    }

    // CR 701.22a: any number of the three to the bottom, the rest stay on top
    @Test
    fun theAttackingSphinxScriesThree() = scenario {
        alice.battlefield(sphinx)
        alice.library("Island", "Forest", "Swamp", "Plains")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sphinx)
        playOut("Forest", "Swamp")
        expect {
            alice.library.names.take(2) shouldBe listOf("Island", "Plains")
            alice.library.names.drop(2).toSet() shouldBe setOf("Forest", "Swamp")
        }
    }

    // CR 700.4, 603.6c: any player's creature dying, not only yours
    @Test
    fun theReaperScriesWhenAnOpponentsCreatureDies() = scenario(players = 3) {
        alice.battlefield(reaper, "Swamp", "Swamp")
        alice.hand(unmaking)
        alice.library("Island", "Forest")
        carol.battlefield(calf)
        alice.casts(unmaking, target = calf)
        playOut("Island")
        expect {
            carol.graveyard has calf
            alice.library.names shouldBe listOf("Forest", "Island")
        }
    }

    // CR 603.10a: its own death is not "another creature"
    @Test
    fun theReapersOwnDeathGivesNoScry() = scenario {
        alice.battlefield(reaper, "Swamp", "Swamp")
        alice.hand(unmaking)
        alice.library("Island", "Forest")
        alice.casts(unmaking, target = reaper)
        playOut("Island")
        expect {
            alice.graveyard has reaper
            alice.library.names shouldBe listOf("Island", "Forest")
        }
    }

    // ---- The God (CR 700.5)

    // CR 700.5, 613.1d: its own {U} counts, another player's permanents don't; at five it is a creature
    @Test
    fun theGodIsACreatureFromFiveDevotion() = scenario(players = 3) {
        alice.battlefield(thalassia, seal, "Island")
        alice.hand(votary)
        bob.battlefield(seal)
        expect {
            thalassia.types shouldBe listOf(CardType.Enchantment)
            thalassia hasKeyword Keyword.Indestructible.kind
        }
        alice.casts(votary)
        playOut()
        expect {
            (CardType.Creature in thalassia.types) shouldBe true
            thalassia.power shouldBe 5
        }
    }

    // CR 603.2, 701.22a: the upkeep scry doesn't need it to be a creature; only its controller's upkeep
    @Test
    fun theGodScriesInItsControllersUpkeep() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(thalassia)
        alice.library("Island", "Forest")
        advanceTo(TurnStep.Upkeep, turn = 3)
        playOut("Island")
        expect { alice.library.names shouldBe listOf("Forest", "Island") }
    }

    // CR 506.4, 700.5: devotion falls below five while it attacks: no longer a creature, it is removed from combat and deals no damage
    @Test
    fun theAttackingGodLeavesCombatWhenDevotionFalls() = scenario {
        alice.battlefield(thalassia, seal, votary)
        bob.battlefield("Island", "Island")
        bob.hand(homeward)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(thalassia)
        alice.passes()
        bob.casts(homeward, target = votary)
        playOut()
        expect { thalassia.types shouldBe listOf(CardType.Enchantment) }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.battlefield has thalassia
            alice.hand has votary
            bob.life shouldBe 20
        }
    }
}
