package arcanum.engine.sets.ori

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.unblocked
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/** Magic Origins chunk 06: becoming renowned (CR 702.112) and the abilities that ask about it. */
class OriChunk06RenownScenariosTest {
    private val novice = Cards.invent("Emberpath Novice", "{2}{R}", "Creature — Human Monk",
        "Renown 1\nWhenever this creature becomes blocked by a creature, it deals 2 damage to that creature.", "3/1")
    private val lieutenant = Cards.invent("Praetor's Lieutenant", "{W}{W}", "Creature — Human Soldier",
        "First strike\nRenown 1\nWhenever this creature attacks, if it's renowned, other attacking creatures you control get +1/+1 until end of turn.", "2/1")
    private val hunter = Cards.invent("Goblin Fame Hunter", "{R}", "Creature — Goblin Warrior",
        "Renown 1\nAs long as this creature is renowned, it has menace.", "1/1")
    private val grovekeeper = Cards.invent("Lauded Grovekeeper", "{G}", "Creature — Human Druid",
        "Renown 1\nAs long as this creature is renowned, it has vigilance and \"{T}: Add one mana of any color.\"", "1/1")
    private val colossus = Cards.invent("Borderland Colossus", "{3}{G}{G}", "Creature — Giant",
        "Renown 6\nThis creature can't be blocked by more than one creature.", "6/6")
    private val seeker = Cards.invent("Armory Seeker", "{1}{W}", "Creature — Human Soldier",
        "Renown 1\nWhen this creature becomes renowned, you may search your library for an Equipment card, reveal it, put it into your hand, then shuffle.", "2/2")
    private val maulers = Cards.invent("Bullhide Maulers", "{4}{G}", "Creature — Rhino Soldier", "Trample\nRenown 2", "4/4")
    private val berserker = Cards.invent("Rageblood Berserker", "{1}{R}{R}", "Creature — Human Berserker",
        "Haste\nRenown 1\nWhenever an opponent casts a noncreature spell, if this creature is renowned, this creature deals 2 damage to that player.", "2/2")
    private val wardens = Cards.invent("Grovemist Wardens", "{2}{G}", "Creature — Human Monk",
        "Renown 2\nWhenever a creature you control becomes renowned, draw a card.", "1/3")

    private val twice = Cards.invent("Twice Famed Duelist O6", "{1}{W}", "Creature — Human Knight", "Double strike\nRenown 1\nRenown 1", "2/2")
    private val squire = Cards.invent("Oath Squire O5", "{1}{W}", "Creature — Human Knight", "Renown 1", "2/2")
    private val boar = Cards.invent("Bramble Boar O5", "{1}{G}", "Creature — Boar", "", "2/2")
    private val giant = Cards.invent("Hill Giant O5", "{3}{R}", "Creature — Giant", "", "3/3")
    private val lurker = Cards.invent("Reed Lurker O5", "{1}{G}", "Creature — Frog", "Flash", "2/2")
    private val mimic = Cards.invent("Pond Mimic O6", "{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val blade = Cards.invent("Plain Blade O6", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {1}")
    private val smite = Cards.invent("Swift Smite O5", "{B}", "Instant", "Destroy target creature.")
    private val growth = Cards.invent("Sudden Growth O5", "{G}", "Instant", "Target creature gets +3/+3 until end of turn.")
    private val recede = Cards.invent("Recede O5", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val borrow = Cards.invent("Brief Borrowing O5", "{U}", "Instant", "Gain control of target creature until end of turn.")
    private val levy = Cards.invent("Quick Levy O5", "{W}", "Instant", "Create a 1/1 white Soldier creature token.")

    private val plusOne = CounterKind.PowerToughness(1, 1)

    private fun Scenario.libraries(cards: Int = 8) = players.forEach { it.library(*Array(cards) { "Swamp" }) }

    // CR 509.3d: once for each blocker, before combat damage; 702.112a: blocked, it deals none to a player
    @Test
    fun noviceBurnsEachBlocker() = scenario {
        alice.battlefield(novice)
        bob.battlefield(boar, giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(novice)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(boar to novice, giant to novice)
        resolveAll()
        expect {
            bob.graveyard has boar
            giant.zone shouldBe Zone.Battlefield
            novice.zone shouldBe Zone.Battlefield
        }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.graveyard has giant
            alice.graveyard has novice
            bob.life shouldBe 20
        }
    }

    // CR 603.4: nothing triggers until it's renowned; 608.2h: gone by then, it's as renowned as it last was; only attackers grow
    @Test
    fun lieutenantLeadsOnceRenownedEvenIfItDiesFirst() = scenario(players = 3) {
        libraries()
        alice.battlefield(lieutenant, boar, giant)
        bob.battlefield("Swamp")
        bob.hand(smite)
        hits(lieutenant, boar)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 16
            lieutenant.power shouldBe 3
            boar.power shouldBe 2
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        alice.attacks(lieutenant, boar)
        expect { stack.size shouldBe 1 }
        alice.passes()
        bob.casts(smite, target = lieutenant)
        resolveAll()
        expect {
            alice.graveyard has lieutenant
            boar.power shouldBe 3
            boar.toughness shouldBe 3
            giant.power shouldBe 3
        }
    }

    // CR 611.3a, 702.111b, 702.112b: the designation gives menace, stays without a second counter, and isn't copied
    @Test
    fun hunterHasMenaceOnceRenownedAndItsCopyDoesNot() = scenario {
        libraries()
        alice.battlefield(hunter, "Island")
        alice.hand(mimic)
        bob.battlefield(boar, giant)
        expect { hunter lacksKeyword Keyword.Menace }
        hits(hunter)
        expect {
            hunter hasKeyword Keyword.Menace
            hunter.power shouldBe 2
        }
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(mimic)
        playOut(hunter)
        expect {
            mimic.power shouldBe 1
            mimic.subtypes.map { it.name } shouldBe listOf("Goblin", "Warrior")
            mimic lacksKeyword Keyword.Menace
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(hunter, mimic)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(giant to hunter) }
        bob.blocks(boar to mimic)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.graveyard has mimic
            bob.life shouldBe 17
            hunter.counters(plusOne) shouldBe 1
        }
    }

    // CR 611.3a, 605.3a, 702.20b, 702.112b: vigilance and the mana ability while renowned; a new object isn't renowned (400.7)
    @Test
    fun grovekeeperAttacksAndTapsForManaUntilItLeaves() = scenario {
        libraries()
        alice.battlefield(grovekeeper, "Island", "Forest")
        alice.hand(recede)
        assertFails { alice.activates(grovekeeper, color = Color.Red) }
        hits(grovekeeper)
        expect { grovekeeper.tapped shouldBe true }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(grovekeeper)
        expect { grovekeeper.tapped shouldBe false }
        alice.activates(grovekeeper, color = Color.Red)
        assertEquals(1, alice.pool.size)
        expect { grovekeeper.tapped shouldBe true }
        alice.casts(recede, target = grovekeeper, paying = listOf("Island"))
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(grovekeeper)
        resolveAll()
        expect {
            grovekeeper.power shouldBe 1
            grovekeeper lacksKeyword Keyword.Vigilance
        }
    }

    // CR 509.1b: two blockers are illegal, one is fine; 702.112a: six counters at once
    @Test
    fun colossusIsBlockedByOneCreatureAtMost() = scenario {
        libraries()
        alice.battlefield(colossus)
        bob.battlefield(boar, giant)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(colossus)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(boar to colossus, giant to colossus) }
        bob.blocks(boar to colossus)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.graveyard has boar
            bob.life shouldBe 20
            colossus.power shouldBe 6
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        hits(colossus)
        expect {
            bob.life shouldBe 14
            colossus.power shouldBe 12
            colossus.toughness shouldBe 12
        }
    }

    // CR 702.112b, 701.23a: becoming renowned happens once, so it searches once
    @Test
    fun seekerSearchesOnceAsItBecomesRenowned() = scenario {
        alice.battlefield(seeker)
        alice.library("Swamp", blade, "Swamp", blade, "Swamp")
        bob.library("Swamp", "Swamp")
        hits(seeker, picks = listOf(blade))
        expect {
            alice.hand.names shouldBe listOf(blade)
            alice.library.size shouldBe 4
            seeker.power shouldBe 3
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        hits(seeker, picks = listOf(blade))
        expect {
            alice.library.size shouldBe 3
            seeker.counters(plusOne) shouldBe 1
            bob.life shouldBe 15
        }
    }

    // CR 702.112b: only permanents become renowned, so one that left before renown resolved doesn't, and nothing sees it become so
    @Test
    fun seekerThatDiesFirstNeverBecomesRenowned() = scenario {
        libraries()
        alice.battlefield(seeker, wardens)
        bob.battlefield("Swamp")
        bob.hand(smite)
        unblocked(seeker)
        advanceTo(TurnStep.CombatDamage)
        expect { stack.size shouldBe 1 }
        alice.passes()
        bob.casts(smite, target = seeker)
        resolveAll()
        assertEquals(null, pending)
        expect {
            alice.graveyard has seeker
            stack.isEmpty()
            alice.hand.isEmpty()
        }
    }

    // CR 603.2: each opponent's noncreature spell, whoever that is, never yours; 603.4: only once it's renowned
    @Test
    fun berserkerPunishesEachOpponentOnceRenowned() = scenario(players = 3) {
        alice.battlefield(berserker, "Plains")
        alice.hand(levy)
        bob.battlefield("Forest", "Forest", "Forest")
        bob.hand(growth, lurker)
        carol.battlefield(boar, "Forest")
        carol.hand(growth)
        alice.passes()
        bob.casts(growth, target = boar)
        expect { stack.size shouldBe 1 }
        resolveAll()
        hits(berserker)
        expect {
            bob.life shouldBe 18
            berserker.power shouldBe 3
        }
        alice.casts(levy)
        resolveAll()
        alice.passes()
        bob.casts(lurker)
        expect { stack.size shouldBe 1 }
        resolveAll()
        alice.passes()
        bob.passes()
        carol.casts(growth, target = boar)
        expect { stack.size shouldBe 2 }
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 603.4, 608.2h: a trigger still waiting when it dies resolves: it was renowned as it last existed, and it deals the damage
    @Test
    fun berserkersWaitingTriggerResolvesAfterItDies() = scenario {
        alice.battlefield(berserker)
        bob.battlefield("Swamp", "Swamp")
        bob.hand(smite, smite)
        hits(berserker)
        alice.passes()
        bob.casts(smite, target = berserker)
        bob.casts(smite, target = berserker)
        expect { stack.size shouldBe 4 }
        resolveAll()
        expect {
            alice.graveyard has berserker
            bob.life shouldBe 14
        }
    }

    // CR 702.112b: it stays renowned under another player, whose opponents it then punishes
    @Test
    fun berserkerStaysRenownedUnderAnotherPlayer() = scenario {
        alice.battlefield(berserker, "Plains")
        alice.hand(levy)
        bob.battlefield("Island", "Swamp")
        bob.hand(borrow, smite)
        hits(berserker)
        alice.passes()
        bob.casts(borrow, target = berserker)
        resolveAll()
        expect {
            bob.life shouldBe 16
            berserker.controller shouldBe bob.id
            berserker.power shouldBe 3
        }
        alice.casts(levy)
        resolveAll()
        expect { alice.life shouldBe 18 }
        alice.passes()
        bob.casts(smite, target = berserker)
        resolveAll()
        expect {
            bob.life shouldBe 16
            alice.graveyard has berserker
        }
    }

    // CR 702.112a-b, 702.19b: one card for each of your creatures that becomes renowned, this one too, a trampler by its excess damage;
    // none for an opponent's
    @Test
    fun wardensDrawForEachOfYourCreatures() = scenario {
        libraries()
        alice.battlefield(wardens, maulers, squire)
        bob.battlefield(lurker, seeker)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wardens, maulers, squire)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(lurker to maulers)
        allPass()
        playOut()
        expect {
            bob.graveyard has lurker
            bob.life shouldBe 15
            alice.hand.size shouldBe 3
            wardens.power shouldBe 3
            maulers.power shouldBe 6
            squire.power shouldBe 3
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(seeker)
        advanceTo(TurnStep.CombatDamage)
        playOut(may = false)
        expect {
            alice.life shouldBe 18
            seeker.power shouldBe 3
            alice.hand.size shouldBe 3
        }
    }

    // CR 702.112c, 603.4: each instance triggers, only the first to resolve does anything; the second strike's damage triggers neither
    @Test
    fun twoInstancesOfRenownGiveOneCounter() = scenario {
        libraries()
        alice.battlefield(twice, wardens)
        unblocked(twice)
        allPass()
        (pending as? Decision.OrderTriggers)?.let { d -> answer(Answer.Order(d.triggers.map { it.index })) }
        expect {
            bob.life shouldBe 18
            stack.size shouldBe 2
        }
        playOut()
        advanceTo(TurnStep.PostcombatMain)
        expect {
            twice.counters(plusOne) shouldBe 1
            bob.life shouldBe 15
            alice.hand.size shouldBe 1
        }
    }
}
