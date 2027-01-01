package arcanum.engine.sets.ths

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Chunk 3 of THS, Heroic: lands that become Warriors, an edict, a creature that becomes copies and keeps its ability, counters and prevention before
 * the spell resolves, and one spell that targets several heroic creatures or the same one twice. */
class ThsChunk03HeroicScenariosTest {
    private fun heroic(name: String, cost: String, type: String, pt: String, effect: String, before: String = "", itself: String = "this creature") =
        Cards.invent(name, cost, type, "${before}Heroic — Whenever you cast a spell that targets $itself, $effect", pt)

    private val kallista = heroic("Kallista, Setessa's Shield", "{3}{G}{G}", "Legendary Creature — Human Warrior", "4/5",
        "up to three target lands you control each become 2/2 Warrior creatures until end of turn. They're still lands.", itself = "Kallista")
    private val agent = heroic("Nyxblade Agent", "{1}{B}{B}", "Creature — Human Assassin", "3/2",
        "each opponent sacrifices a creature of their choice.", before = "Deathtouch\n")
    private val theron = heroic("Theron and Kyros", "{1}{R}{W}", "Legendary Creature — Human Soldier", "3/2",
        "creatures you control get +1/+1 and gain trample until end of turn.", before = "First strike, vigilance\n", itself = "Theron and Kyros")
    private val shaper = heroic("Shaper of Likenesses", "{1}{U}", "Creature — Human Wizard", "1/1",
        "you may have this creature become a copy of target creature, except it has this ability.")
    private val tactician = heroic("Polis Tactician", "{W}{U}", "Creature — Human Soldier", "2/2",
        "put a +1/+1 counter on this creature, then scry 1. (To scry 1, look at the top card of your library, then you may put that card on the bottom.)")
    private val warbringer = heroic("Centaur Warbringer", "{3}{G}{G}", "Creature — Centaur Warrior", "3/3", "put three +1/+1 counters on this creature.")
    private val champion = heroic("Storied Champion", "{1}{W}{W}", "Creature — Human Soldier", "2/2", "put a +1/+1 counter on it.", before = "Double strike\n")
    private val hopeful = heroic("Gilded Hopeful", "{W}", "Creature — Human Soldier", "1/2",
        "put a +1/+1 counter on this creature and prevent all damage that would be dealt to it this turn.")
    private val captain = heroic("Shieldwall Captain", "{W}{W}", "Creature — Human Soldier", "1/1", "put a +1/+1 counter on each creature you control.")
    private val priest = heroic("Priest of the War Hymn", "{1}{W}", "Creature — Human Cleric", "1/3", "you gain 2 life.")
    private val wretched = heroic("Wretched Champion", "{B}", "Creature — Human Warrior", "2/1",
        "each opponent loses 1 life. You gain life equal to the life lost this way.", before = "This creature enters tapped.\n")

    private val laurels = Cards.invent("Bronze Laurels", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +0/+1.")
    private val drillForTwo = Cards.invent("Phalanx Drill for Two", "{W}", "Instant", "Two target creatures each get +1/+1 until end of turn.")
    private val drillTwice = Cards.invent("Drill and Drill Again", "{W}", "Instant",
        "Target creature gets +1/+0 until end of turn. Target creature gains first strike until end of turn.")

    // ---- Lands that become Warriors

    // CR 205.1b, 613.1d, 613.4b: the targeted lands are 2/2 Warriors that keep their types and mana ability; the others, and all of them the next
    // turn, are only lands. Only your lands can be targets, up to three (CR 601.2c, 603.3d)
    @Test
    fun theTargetedLandsAreWarriorsUntilEndOfTurn() = scenario(players = 3) {
        alice.battlefield(kallista, "Forest", "Plains", "Island", "Mountain")
        bob.battlefield("Swamp")
        alice.hand(Plain.pump, Plain.growth)
        alice.castsWithoutCosts(Plain.pump, target = kallista)
        val choice = decision<Decision.Targets>()
        assertEquals(0 to 3, choice.min to choice.max)
        assertEquals(listOf("Forest", "Plains", "Island", "Mountain").map { target(it) }.toSet(), choice.options.toSet())
        playOut("Forest", "Plains")
        expect {
            for (land in listOf("Forest", "Plains")) {
                land.types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
                land.subtypes.toSet() shouldBe setOf(Subtype(land), Subtype("Warrior"))
                land.power shouldBe 2
                land.toughness shouldBe 2
            }
            "Island".types shouldBe listOf(CardType.Land)
            "Mountain".types shouldBe listOf(CardType.Land)
            kallista.power shouldBe 5
        }
        alice.casts(Plain.growth, target = "Plains", paying = listOf("Forest"))
        playOut()
        expect {
            "Forest".tapped shouldBe true
            "Plains".power shouldBe 3
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            "Forest".types shouldBe listOf(CardType.Land)
            "Forest".subtypes shouldBe listOf(Subtype("Forest"))
        }
    }

    // CR 302.6: a land that came this turn has summoning sickness once it is a creature: neither its mana ability nor an attack
    @Test
    fun aLandNewThisTurnCantAttackOrTap() = scenario {
        alice.battlefield(kallista, "Forest")
        alice.battlefield("Plains", sick = true)
        alice.hand(Plain.pump, Plain.heal)
        assertEquals(true, Plain.heal in castable())
        alice.castsWithoutCosts(Plain.pump, target = kallista)
        playOut("Forest", "Plains")
        assertEquals(false, Plain.heal in castable())
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks("Plains") }
        alice.attacks("Forest")
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // CR 115.6: with no target chosen nothing changes; CR 608.2b: a target that left doesn't keep the others from changing
    @Test
    fun noLandOrOneThatLeft() {
        scenario {
            alice.battlefield(kallista, "Forest", "Plains")
            alice.hand(Plain.pump)
            alice.castsWithoutCosts(Plain.pump, target = kallista)
            answer(Answer.Targets(emptyList()))
            playOut()
            expect {
                "Forest".types shouldBe listOf(CardType.Land)
                "Plains".types shouldBe listOf(CardType.Land)
                kallista.power shouldBe 5
            }
        }
        scenario {
            alice.battlefield(kallista, "Forest", "Plains")
            alice.hand(Plain.pump)
            alice.castsWithoutCosts(Plain.pump, target = kallista)
            answer(Answer.Targets(listOf(target("Forest"), target("Plains"))))
            move("Forest", Zone.Graveyard)
            playOut()
            expect {
                "Plains".power shouldBe 2
                "Forest".types shouldBe listOf(CardType.Land)
            }
        }
    }

    // ---- Which spells, and how often

    // CR 601.2i, 603.2: another player's spell isn't one you cast; an Aura spell targets the creature it will enchant (CR 303.4a). The name with "and"
    // in it is one creature's (CR 201.5)
    @Test
    fun onlyYourOwnSpellsAnAuraToo() = scenario {
        alice.battlefield(theron, calf)
        bob.battlefield(ogre)
        alice.hand(laurels)
        bob.hand(Plain.pump)
        alice.passes()
        bob.castsWithoutCosts(Plain.pump, target = theron)
        assertEquals(1, state.stack.size)
        playOut()
        expect { calf.power shouldBe 2 }
        alice.castsWithoutCosts(laurels, target = theron)
        assertEquals(2, state.stack.size)
        playOut()
        expect {
            theron.power shouldBe 5
            theron.toughness shouldBe 5
            theron hasKeyword Keyword.Trample
            calf.power shouldBe 3
            calf hasKeyword Keyword.Trample
            ogre.power shouldBe 4
        }
    }

    // CR 603.2: one spell with two heroic creatures among its targets triggers each of them
    @Test
    fun eachHeroicCreatureTheSpellTargetsTriggers() = scenario {
        alice.battlefield(captain, warbringer, calf)
        bob.battlefield(ogre)
        alice.hand(drillForTwo)
        alice.castsWithoutCosts(drillForTwo, targets = listOf(captain, warbringer))
        playOut()
        expect {
            captain.counters(Plain.p1p1) shouldBe 1
            warbringer.counters(Plain.p1p1) shouldBe 4
            calf.counters(Plain.p1p1) shouldBe 1
            ogre.counters(Plain.p1p1) shouldBe 0
            warbringer.power shouldBe 8
        }
    }

    // CR 603.2c, 115.3: a creature targeted by both instances of "target creature" was targeted by one spell being cast: one trigger
    @Test
    fun targetedTwiceByOneSpellItTriggersOnce() = scenario {
        alice.battlefield(captain, calf)
        alice.hand(drillTwice)
        alice.castsWithoutCosts(drillTwice, targets = listOf(captain, captain))
        playOut()
        expect {
            captain.counters(Plain.p1p1) shouldBe 1
            calf.counters(Plain.p1p1) shouldBe 1
            captain.power shouldBe 3
            captain hasKeyword Keyword.FirstStrike
        }
    }

    // ---- Before the spell resolves

    // CR 603.3b, 405.5: the ability resolves first, counter then scry; the spell is still on the Stack
    @Test
    fun theCounterAndTheScryComeBeforeTheSpell() = scenario {
        alice.battlefield(tactician)
        alice.hand(Plain.pump)
        alice.library("Island", "Forest")
        alice.castsWithoutCosts(Plain.pump, target = tactician)
        allPass()
        decision<Decision.ChooseObjects>()
        alice.chooses("Island")
        expect {
            tactician.power shouldBe 3
            stack.size shouldBe 1
            alice.library.names shouldBe listOf("Forest", "Island")
        }
        playOut()
        expect { tactician.power shouldBe 4 }
    }

    // CR 113.7a: the ability is there whatever becomes of the spell that triggered it
    @Test
    fun aCounteredSpellStillTriggeredIt() = scenario {
        alice.battlefield(tactician)
        alice.hand(Plain.pump)
        alice.library("Island", "Forest")
        bob.hand(Plain.counterspell)
        alice.castsWithoutCosts(Plain.pump, target = tactician)
        alice.passes()
        bob.castsWithoutCosts(Plain.counterspell, target = Plain.pump)
        playOut("Island")
        expect {
            alice.graveyard has Plain.pump
            tactician.power shouldBe 3
            alice.library.names shouldBe listOf("Forest", "Island")
        }
    }

    // CR 510.4, 702.4b: cast between the two combat damage steps, the counter and the spell raise only the second one's damage
    @Test
    fun grownBetweenTheTwoDamageSteps() = scenario {
        alice.battlefield(champion)
        alice.hand(Plain.pump)
        hits(champion)
        expect { bob.life shouldBe 18 }
        alice.castsWithoutCosts(Plain.pump, target = champion)
        playOut()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            champion.counters(Plain.p1p1) shouldBe 1
            bob.life shouldBe 14
        }
    }

    // CR 615.1a, 514.2: every source's damage to it is prevented, that turn only
    @Test
    fun noDamageToItThatTurn() = scenario {
        alice.battlefield(hopeful)
        alice.hand(Plain.pump)
        bob.hand(Plain.shock, Plain.shock)
        alice.castsWithoutCosts(Plain.pump, target = hopeful)
        playOut()
        alice.passes()
        bob.castsWithoutCosts(Plain.shock, target = hopeful)
        playOut()
        expect {
            hopeful.counters(Plain.p1p1) shouldBe 1
            hopeful.view.obj?.damage shouldBe 0
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.castsWithoutCosts(Plain.shock, target = hopeful)
        playOut()
        expect { hopeful.view.obj?.damage shouldBe 2 }
    }

    // ---- Every opponent

    // CR 101.4, 701.21a: each opponent chooses among their own creatures, before the spell resolves
    @Test
    fun eachOpponentSacrificesTheCreatureTheyChoose() = scenario(players = 3) {
        alice.battlefield(agent, calf)
        bob.battlefield(Plain.bear, Plain.elf)
        carol.battlefield(ogre)
        alice.hand(Plain.pump)
        alice.castsWithoutCosts(Plain.pump, target = agent)
        allPass()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(Plain.elf)
        expect {
            bob.graveyard has Plain.elf
            bob.battlefield has Plain.bear
            carol.graveyard has ogre
            alice.battlefield has calf
            stack.size shouldBe 1
        }
    }

    // CR 614.1d (it enters tapped), 119.3: one life from each of two opponents, two gained
    @Test
    fun entersTappedAndDrainsEachOpponent() = scenario(players = 3) {
        alice.hand(wretched, Plain.pump)
        alice.castsWithoutCosts(wretched)
        playOut()
        expect { wretched.tapped shouldBe true }
        alice.castsWithoutCosts(Plain.pump, target = wretched)
        playOut()
        expect {
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 22
        }
    }

    // ---- The copy

    // CR 400.7, 707.2, 707.9a: it is still the creature the spell targets; as a copy of another heroic creature it has that ability and its own, which
    // both trigger on the next spell
    @Test
    fun aCopyKeepsTheAbilityBesideTheCopiedOne() = scenario {
        alice.battlefield(shaper)
        bob.battlefield(Plain.flyer, priest)
        alice.hand(Plain.pump, Plain.pump, Plain.pump)
        alice.castsWithoutCosts(Plain.pump, target = shaper)
        playOut(priest)
        expect {
            shaper.power shouldBe 2
            shaper.toughness shouldBe 4
            alice.life shouldBe 20
        }
        alice.castsWithoutCosts(Plain.pump, target = shaper)
        playOut(Plain.flyer)
        expect {
            alice.life shouldBe 22
            shaper hasKeyword Keyword.Flying
            shaper.power shouldBe 4
        }
        alice.castsWithoutCosts(Plain.pump, target = shaper)
        playOut(priest, may = false)
        expect {
            alice.life shouldBe 22
            shaper hasKeyword Keyword.Flying
            shaper.power shouldBe 5
        }
    }

    private val twin = heroic("Shaper of Echoes", "{2}{U}", "Creature — Human Wizard", "1/3",
        "you may have this creature become a copy of target creature, except it has this ability.")
    private val mimic = Cards.invent("Mask of the Chorus", "{2}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")

    /** Alice casts a pump from her hand that targets [creature]; every ability it triggers targets [copied] and resolves. How many there were. */
    private fun Scenario.heroicTriggers(creature: String, copied: String, may: Boolean = true): Int {
        alice.castsWithoutCosts(Plain.pump, target = creature)
        while (true) when (val d = pending) {
            is Decision.OrderTriggers -> answer(Answer.Order(d.triggers.map { it.index }))
            is Decision.Targets -> answer(Answer.Targets(listOf(target(copied))))
            else -> break
        }
        val triggers = state.stack.size - 1
        playOut(may = may)
        return triggers
    }

    // CR 707.9a: the ability it gives itself is there along with the copied creature's own such ability, so a copy of another creature that has it
    // has it twice, and both trigger; as a copy of a creature without it, it has it once again
    @Test
    fun aCopyOfACreatureWithTheSameAbilityHasItTwice() = scenario {
        alice.battlefield(shaper)
        alice.hand(Plain.pump, Plain.pump, Plain.pump)
        bob.battlefield(twin, ogre)
        assertEquals(1, heroicTriggers(shaper, twin))
        expect { shaper.toughness shouldBe 4 }
        assertEquals(2, heroicTriggers(shaper, ogre))
        expect { shaper.power shouldBe 6 }
        assertEquals(1, heroicTriggers(shaper, ogre))
    }

    // CR 707.2, 707.9a: it may copy itself: its copiable values then are its own with one more such ability, one more for each that resolves
    @Test
    fun aCopyOfItselfHasTheAbilityOnceMore() = scenario {
        alice.battlefield(shaper)
        alice.hand(Plain.pump, Plain.pump, Plain.pump, Plain.pump)
        assertEquals(1, heroicTriggers(shaper, shaper))
        assertEquals(2, heroicTriggers(shaper, shaper, may = false))
        assertEquals(2, heroicTriggers(shaper, shaper))
        assertEquals(4, heroicTriggers(shaper, shaper, may = false))
    }

    // CR 707.2, 707.9a: the ability a copy gave itself is part of its copiable values: another such creature that copies the copy has it twice, and
    // so has a creature that enters as a copy of that one
    @Test
    fun aCopyOfTheCopyHasEveryAbilityItHas() = scenario(players = 3) {
        alice.battlefield(shaper, twin)
        alice.hand(mimic, Plain.pump, Plain.pump, Plain.pump, Plain.pump)
        bob.battlefield(ogre)
        assertEquals(1, heroicTriggers(shaper, ogre))
        assertEquals(1, heroicTriggers(twin, shaper))
        assertEquals(2, heroicTriggers(twin, ogre, may = false))
        alice.castsWithoutCosts(mimic)
        playOut(twin)
        expect { mimic.power shouldBe 4 }
        assertEquals(2, heroicTriggers(mimic, ogre, may = false))
    }
}
