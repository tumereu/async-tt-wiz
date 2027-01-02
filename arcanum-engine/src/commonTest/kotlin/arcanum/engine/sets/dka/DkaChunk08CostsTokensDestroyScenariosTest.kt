package arcanum.engine.sets.dka

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.jou.tappedOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.castable
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DKA chunk 08: restrictions, changed costs, and cards that counter, make tokens, deal damage or destroy. */
class DkaChunk08CostsTokensDestroyScenariosTest {
    private val creeper = Cards.invent("Barrowcreeper", "{B}", "Creature — Zombie", """
        This creature can't block.
        You may cast this card from your graveyard as long as you control a Zombie.
    """, "2/1")
    private val cage = Cards.invent("Cage of the Restless", "{1}", "Artifact", """
        Creature cards in graveyards and libraries can't enter the battlefield.
        Players can't cast spells from graveyards or libraries.
    """)
    private val colossus = Cards.invent("Corpsewood Colossus", "{7}{G}", "Creature — Zombie Treefolk",
        "This spell costs {1} less to cast for each creature card in your graveyard.", "10/10")
    private val maren = Cards.invent("Maren, Warden of the Vale", "{1}{W}", "Legendary Creature — Human Soldier", """
        First strike
        Noncreature spells cost {1} more to cast.
    """, "2/1")
    private val marrow = Cards.invent("Marrow to Cinders", "{2}{U}{U}", "Instant", """
        Counter target creature spell.
        Draw a card.
    """)
    private val inquisitor = Cards.invent("Lantern-Order Inquisitor", "{3}{W}", "Creature — Human Cleric", """
        Lifelink
        When this creature dies, create a 1/1 white Spirit creature token with flying.
    """, "2/2")
    private val fodder = Cards.invent("Fodder for the Pack", "{5}{G}", "Enchantment",
        "At the beginning of your end step, you may sacrifice a nontoken creature. If you do, create X 2/2 green Wolf creature tokens, where X is the sacrificed creature's toughness.")
    private val adept = Cards.invent("Stitchrune Adept", "{2}{U}{U}", "Creature — Human Wizard",
        "{2}{U}, {T}, Exile a creature card from your graveyard: Create a 2/2 black Zombie creature token, then put a +1/+1 counter on each Zombie creature you control.", "2/2")
    private val angel = Cards.invent("Dirge Angel", "{5}{W}", "Creature — Angel", """
        Flying
        Whenever another non-Spirit creature you control dies, create a 1/1 white Spirit creature token with flying.
    """, "5/5")
    private val devil = Cards.invent("Bellows Devil", "{R}", "Creature — Devil",
        "When this creature enters, it deals 1 damage to target creature and 1 damage to you.", "1/1")
    private val rider = Cards.invent("Cinderpath Rider", "{2}{R}{R}", "Creature — Devil", """
        Haste
        Whenever a creature you control attacks, this creature deals 1 damage to the player or planeswalker it's attacking.
    """, "3/3")
    private val briars = Cards.invent("Strangling Briars", "{2}{G}", "Instant", """
        Choose one —
        • Destroy target creature with flying.
        • Destroy target artifact.
    """)
    private val embrace = Cards.invent("Grave's Embrace", "{3}{B}{B}", "Sorcery",
        "Destroy target creature. If that creature was a Human, you gain life equal to its toughness.")
    private val aldous = Cards.invent("Aldous, the Unblessed", "{3}{B}{B}{B}", "Legendary Creature — Zombie Cleric", """
        Intimidate
        Whenever a Human deals damage to you, destroy it.
        Other non-Human creatures you control get +1/+1 and have undying.
    """, "5/5")
    private val raze = Cards.invent("Raze the Hamlet", "{4}{R}", "Sorcery",
        "Destroy target land. Raze the Hamlet deals 1 damage to each Human creature.")
    private val flayer = Cards.invent("Altar Flayer", "{1}{B}", "Creature — Human Cleric",
        "{3}{B}, {T}, Sacrifice a Human: Destroy target creature.", "1/1")

    private val bear = Cards.invent("Dka08 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Dka08 Ox", "{3}{G}", "Creature — Ox", "", "2/4")
    private val elk = Cards.invent("Dka08 Elk", "{3}{G}", "Creature — Elk", "", "3/3")
    private val hawk = Cards.invent("Dka08 Hawk", "{W}", "Creature — Bird", "Flying", "1/1")
    private val cub = Cards.invent("Dka08 Cub", "{G}", "Creature — Wolf", "Undying", "1/1")
    private val shifter = Cards.invent("Dka08 Shifter", "{1}{U}", "Creature — Shapeshifter", "Changeling", "1/2")
    private val ghoul = Cards.invent("Dka08 Ghoul", "{0}", "Creature — Zombie", "", "2/2")
    private val shambler = Cards.invent("Dka08 Shambler", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val villager = Cards.invent("Dka08 Villager", "{W}", "Creature — Human Peasant", "", "1/1")
    private val pilgrim = Cards.invent("Dka08 Pilgrim", "{W}", "Creature — Human Cleric", "", "1/1")
    private val guard = Cards.invent("Dka08 Guard", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val paladin = Cards.invent("Dka08 Paladin", "{3}{W}", "Creature — Human Knight", "Indestructible", "1/4")
    private val archer = Cards.invent("Dka08 Archer", "{2}{R}", "Creature — Human Archer", "{T}: This creature deals 1 damage to any target.", "1/1")
    private val golem = Cards.invent("Dka08 Golem", "{1}", "Artifact Creature — Golem", "", "1/1")
    private val gargoyle = Cards.invent("Dka08 Gargoyle", "{2}", "Artifact Creature — Gargoyle", "Flying", "1/1")
    private val relic = Cards.invent("Dka08 Relic", "{1}", "Artifact", "")
    private val stubborn = Cards.invent("Dka08 Stubborn Ox", "{0}", "Creature — Ox", "This spell can't be countered.", "2/2")
    private val walker = Cards.invent("Dka08 Walker", "{2}{W}", "Legendary Planeswalker — Teferi", "[+1]: You gain 1 life.", loyalty = "4")
    private val slay = Cards.invent("Dka08 Slay", "{0}", "Instant", "Destroy target creature.")
    private val shatter = Cards.invent("Dka08 Shatter", "{0}", "Instant", "Destroy target artifact.")
    private val withdraw = Cards.invent("Dka08 Withdraw", "{0}", "Instant", "Return target permanent you control to its owner's hand.")
    private val boon = Cards.invent("Dka08 Boon", "{W}", "Instant", "You gain 3 life.")
    private val swell = Cards.invent("Dka08 Swell", "{0}", "Instant", "Target creature gets +0/+2 until end of turn.")
    private val wrath = Cards.invent("Dka08 Wrath", "{0}", "Sorcery", "Destroy all creatures.")
    private val muster = Cards.invent("Dka08 Muster", "{0}", "Sorcery", "Create a 1/1 white Soldier creature token.")
    private val recall = Cards.invent("Dka08 Recall", "{0}", "Sorcery", "Return target permanent card from your graveyard to the battlefield.")
    private val summons = Cards.invent("Dka08 Summons", "{0}", "Sorcery", "Search your library for a creature card, put it onto the battlefield, then shuffle.")

    private val plus = CounterKind.PowerToughness(1, 1)

    private fun Scenario.lives() = players.map { it.life }

    /** [player] attacks with [names], and everyone passes on until the blocks are declared. */
    private fun Scenario.attackToBlocks(player: ScenarioPlayer, vararg names: String) {
        advanceTo(TurnStep.DeclareAttackers)
        player.attacks(*names)
        resolveAll()
        allPass()
        assertEquals(TurnStep.DeclareBlockers, state.turn.step)
    }

    // ---- Barrowcreeper

    // CR 509.1b
    @Test
    fun theCreeperCantBlock() = scenario {
        alice.battlefield(bear)
        bob.battlefield(creeper, ox)
        attackToBlocks(alice, bear)
        assertFailsWith<IllegalArgumentException> { bob.blocks(creeper to bear) }
        bob.blocks(ox to bear)
    }

    // CR 601.3: castable from the graveyard only while you control a Zombie, not for an opponent's
    @Test
    fun theCreeperFollowsAnotherZombie() = scenario {
        alice.battlefield("Swamp")
        alice.graveyard(creeper)
        alice.hand(ghoul)
        bob.battlefield(shambler)
        assertTrue(creeper !in castable())
        alice.casts(ghoul)
        resolveAll()
        assertTrue(creeper in castable())
        alice.casts(creeper)
        resolveAll()
        expect { alice.battlefield has creeper }
    }

    // ---- Cage of the Restless

    // CR 614.17: undying can't return the Cub; a card from the hand and a token aren't from a graveyard or library
    @Test
    fun theCageKeepsTheDeadInTheGraveyard() = scenario {
        alice.battlefield(cub)
        alice.hand(slay, ghoul, muster)
        bob.battlefield(cage)
        alice.casts(slay, target = cub)
        resolveAll()
        alice.casts(ghoul)
        resolveAll()
        alice.casts(muster)
        resolveAll()
        expect {
            alice.graveyard has cub
            alice.battlefield has ghoul
            alice.battlefield has "Soldier Token"
        }
    }

    // CR 614.17: a creature card stays where it is, another permanent card returns
    @Test
    fun theCageStopsOnlyCreatureCards() = scenario {
        alice.battlefield(cage)
        alice.graveyard(bear, relic)
        alice.hand(recall, recall)
        alice.casts(recall, target = bear)
        resolveAll()
        alice.casts(recall, target = relic)
        resolveAll()
        expect {
            alice.graveyard has bear
            alice.battlefield has relic
        }
    }

    // CR 614.17: a creature card found in the library stays there
    @Test
    fun theCageKeepsCreaturesInTheLibrary() = scenario {
        alice.battlefield(cage)
        alice.library(bear, "Forest", "Forest")
        alice.hand(summons)
        alice.casts(summons)
        playOut(bear)
        assertNull(pending)
        expect {
            alice.library has bear
            alice.library.size shouldBe 3
            alice.battlefield lacks bear
        }
    }

    // CR 101.2, 601.3: "can't" wins over the permission, for every player, as long as the Cage is there
    @Test
    fun theCageStopsCastingFromTheGraveyard() = scenario {
        alice.battlefield("Swamp", ghoul)
        alice.graveyard(creeper)
        alice.hand(shatter)
        bob.battlefield(cage)
        assertTrue(shatter in castable())
        assertTrue(creeper !in castable())
        alice.casts(shatter, target = cage)
        resolveAll()
        assertTrue(creeper in castable())
    }

    // ---- Changed costs

    // CR 601.2f: three creature cards in your own graveyard: {4}{G}
    @Test
    fun theColossusCountsYourDeadCreatures() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.graveyard(bear, ox, elk, muster)
        alice.hand(colossus)
        bob.graveyard(hawk)
        alice.casts(colossus)
        resolveAll()
        assertEquals(5, tappedOf(alice))
        expect { alice.battlefield has colossus }
    }

    // CR 118.7a: a reduction of generic mana leaves the colored mana
    @Test
    fun theColossusNeverCostsLessThanItsGreenMana() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.graveyard(*Array(9) { bear })
        alice.hand(colossus)
        alice.casts(colossus)
        resolveAll()
        assertEquals(1, tappedOf(alice))
        expect { alice.battlefield has colossus }
    }

    // CR 601.2f: her controller pays more too, but not for a creature spell
    @Test
    fun marenTaxesHerOwnController() = scenario {
        alice.battlefield(maren, "Plains", "Plains", "Plains")
        alice.hand(villager, boon)
        alice.casts(villager)
        resolveAll()
        assertEquals(1, tappedOf(alice))
        alice.casts(boon)
        resolveAll()
        assertEquals(3, tappedOf(alice))
        expect { alice.life shouldBe 23 }
    }

    // CR 601.2f: an artifact creature spell is a creature spell
    @Test
    fun marenTaxesAnOpponent() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(maren)
        bob.battlefield("Plains")
        bob.hand(boon, villager, golem)
        assertTrue(boon !in castable(bob))
        assertTrue(villager in castable(bob))
        assertTrue(golem in castable(bob))
    }

    // CR 702.7b: the Bear dies before it deals damage
    @Test
    fun marenStrikesFirst() = scenario {
        alice.battlefield(maren)
        bob.battlefield(bear)
        attackToBlocks(alice, maren)
        bob.blocks(bear to maren)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.battlefield has maren
            bob.graveyard has bear
        }
    }

    // ---- Marrow to Cinders

    // CR 701.6a, 121.1
    @Test
    fun marrowCountersACreatureAndDraws() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(marrow)
        alice.library("Swamp", "Forest")
        bob.battlefield("Forest", "Forest")
        bob.hand(bear)
        bob.casts(bear)
        bob.passes()
        assertTrue(marrow in castable())
        alice.casts(marrow, target = bear)
        resolveAll()
        expect {
            bob.graveyard has bear
            alice.hand has "Swamp"
            alice.library.size shouldBe 1
        }
    }

    // CR 101.2, 608.2c: the spell that can't be countered is a legal target, and the card is drawn all the same
    @Test
    fun marrowDrawsThoughNothingIsCountered() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(marrow)
        alice.library("Swamp", "Forest")
        bob.hand(stubborn)
        bob.casts(stubborn)
        bob.passes()
        alice.casts(marrow, target = stubborn)
        resolveAll()
        expect {
            bob.battlefield has stubborn
            alice.hand has "Swamp"
        }
    }

    // CR 601.2c
    @Test
    fun marrowNeedsACreatureSpell() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(marrow)
        bob.hand(muster)
        bob.casts(muster)
        bob.passes()
        assertTrue(marrow !in castable())
    }

    // ---- Tokens

    // CR 702.15b, 700.4: its damage in the combat it dies in gains life
    @Test
    fun theInquisitorLeavesASpirit() = scenario {
        alice.battlefield(inquisitor)
        bob.battlefield(ox)
        attackToBlocks(alice, inquisitor)
        bob.blocks(ox to inquisitor)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.graveyard has inquisitor
            lives() shouldBe listOf(22, 20)
            "Spirit Token" hasKeyword Keyword.Flying.kind
            "Spirit Token".controller shouldBe alice.id
        }
    }

    // CR 608.2h (audit): the toughness it last had on the battlefield, 2 and a counter and +0/+2, not the 2 printed on the card
    @Test
    fun aPumpedCreatureFeedsMoreWolves() = scenario {
        alice.battlefield(fodder, ox)
        alice.battlefield(bear, counters = listOf(plus to 1))
        alice.hand(swell)
        alice.casts(swell, target = bear)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        may(true)
        alice.chooses(bear)
        resolveAll()
        expect {
            alice.graveyard has bear
            alice.battlefield has ox
            tokens("Wolf Token").size shouldBe 5
        }
    }

    // CR 608.2h, 400.7: one Wolf for the 1/1 sacrificed, not two for the 2/2 undying brings back after it
    @Test
    fun anUndyingCreatureFeedsThePackAndReturns() = scenario {
        alice.battlefield(fodder, cub, ox)
        advanceTo(TurnStep.End)
        resolveAll()
        may(true)
        alice.chooses(cub)
        resolveAll()
        expect {
            cub.counters(plus) shouldBe 1
            tokens("Wolf Token").size shouldBe 1
        }
    }

    // CR 111.1: a token isn't offered
    @Test
    fun aTokenDoesNotFeedThePack() = scenario {
        alice.battlefield(fodder, bear, ox)
        alice.hand(muster)
        alice.casts(muster)
        resolveAll()
        advanceTo(TurnStep.End)
        playOut("Soldier Token", bear)
        expect {
            alice.battlefield has "Soldier Token"
            alice.graveyard has bear
            tokens("Wolf Token").size shouldBe 2
        }
    }

    // CR 118.12: nothing sacrificed, no Wolves
    @Test
    fun thePackMayGoUnfed() = scenario {
        alice.battlefield(fodder, bear, ox)
        advanceTo(TurnStep.End)
        resolveAll()
        may(false)
        resolveAll()
        expect {
            alice.battlefield has bear
            alice.battlefield has ox
            tokens("Wolf Token").size shouldBe 0
        }
    }

    // CR 602.2b (audit): only your own creature cards pay; CR 608.2c: the new Zombie gets a counter too, an opponent's doesn't
    @Test
    fun theAdeptStrengthensEveryZombieYouHave() = scenario {
        alice.battlefield(adept, ghoul, bear, "Island", "Island", "Island")
        alice.graveyard(ox, cub, slay)
        bob.battlefield(shambler)
        bob.graveyard(elk)
        alice.activates(adept)
        assertEquals(setOf(card(ox), card(cub)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(ox)
        playOut()
        expect {
            alice.exile has ox
            alice.graveyard has cub
            adept.tapped shouldBe true
            ghoul.counters(plus) shouldBe 1
            "Zombie Token".counters(plus) shouldBe 1
            "Zombie Token".power shouldBe 3
            bear.counters(plus) shouldBe 0
            adept.counters(plus) shouldBe 0
            shambler.counters(plus) shouldBe 0
        }
    }

    // CR 118.3
    @Test
    fun theAdeptCantUseAnotherGraveyard() = scenario {
        alice.battlefield(adept, "Island", "Island", "Island")
        alice.graveyard(slay)
        bob.graveyard(elk)
        assertFailsWith<IllegalArgumentException> { alice.activates(adept) }
    }

    // CR 603.10a: dying with the others the Angel sees them die, not itself, a Spirit or an opponent's creature
    @Test
    fun theAngelMournsThoseWhoDieWithIt() = scenario {
        alice.battlefield(angel, bear, inquisitor, shifter)
        alice.hand(wrath)
        bob.battlefield(elk)
        alice.casts(wrath)
        resolveAll()
        // the Bear and the Inquisitor for the Angel, and the Inquisitor's own; the Shifter is a Spirit (CR 702.73a)
        expect {
            alice.graveyard has angel
            tokens("Spirit Token").size shouldBe 3
        }
    }

    // CR 700.4, 111.7: a token dies too; its Spirit isn't mourned again
    @Test
    fun theAngelMournsATokenButNoSpirit() = scenario {
        alice.battlefield(angel)
        alice.hand(muster, slay, slay)
        alice.casts(muster)
        resolveAll()
        alice.casts(slay, target = "Soldier Token")
        resolveAll()
        expect { tokens("Spirit Token").size shouldBe 1 }
        alice.casts(slay, target = "Spirit Token")
        resolveAll()
        expect { tokens("Spirit Token").size shouldBe 0 }
    }

    // ---- Damage

    // CR 120.3a, 120.3e
    @Test
    fun theDevilBurnsACreatureAndYou() = scenario {
        alice.battlefield("Mountain")
        alice.hand(devil)
        bob.battlefield(hawk, bear)
        alice.casts(devil)
        resolveAll()
        assertEquals(setOf(target(devil), target(hawk), target(bear)), decision<Decision.Targets>().options.toSet())
        targets(hawk)
        resolveAll()
        expect {
            bob.graveyard has hawk
            alice.battlefield has devil
            lives() shouldBe listOf(19, 20)
        }
    }

    // CR 601.2c, 603.3d: the target isn't optional, so alone it burns itself
    @Test
    fun theDevilAloneBurnsItself() = scenario {
        alice.battlefield("Mountain")
        alice.hand(devil)
        alice.casts(devil)
        resolveAll()
        assertNull(pending)
        expect {
            alice.graveyard has devil
            lives() shouldBe listOf(19, 20)
        }
    }

    // CR 608.2b: its only target gone, the ability doesn't resolve, so you are dealt no damage either
    @Test
    fun withoutItsTargetTheDevilSparesYou() = scenario {
        alice.battlefield("Mountain")
        alice.hand(devil)
        bob.battlefield(hawk, bear)
        bob.hand(withdraw)
        alice.casts(devil)
        resolveAll()
        targets(hawk)
        alice.passes()
        bob.casts(withdraw, target = hawk)
        resolveAll()
        expect {
            bob.hand has hawk
            lives() shouldBe listOf(20, 20)
        }
    }

    // CR 508.1b: a trigger for each attacker, each for what that creature attacks; CR 702.10b: it attacks the turn it came
    @Test
    fun theRiderBurnsWhatEachCreatureAttacks() = scenario(players = 3) {
        alice.battlefield(rider, sick = true)
        alice.battlefield(bear, elk)
        carol.battlefield(walker, counters = listOf(CounterKind.Loyalty to 4))
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(
            Attack(card(rider), TargetRef.Player(bob.id)),
            Attack(card(bear), TargetRef.Player(bob.id)),
            Attack(card(elk), TargetRef.Object(card(walker))),
        )))
        resolveAll()
        expect {
            lives() shouldBe listOf(20, 18, 20)
            walker.counters(CounterKind.Loyalty) shouldBe 3
        }
    }

    // CR 113.7a, 608.2h: neither the Rider nor the attacker is there any more; the damage goes to the player that creature was attacking
    @Test
    fun theRidersFireOutlivesItAndTheAttacker() = scenario(players = 3) {
        alice.battlefield(rider, bear)
        bob.hand(slay, slay)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "carol")
        alice.passes()
        bob.casts(slay, target = bear)
        bob.casts(slay, target = rider)
        resolveAll()
        expect {
            alice.graveyard has rider
            alice.graveyard has bear
            lives() shouldBe listOf(20, 20, 19)
        }
    }

    // ---- Destruction

    // CR 601.2c, 700.2
    @Test
    fun theBriarsReachOnlyFlyers() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(briars)
        bob.battlefield(hawk, gargoyle, bear, relic)
        alice.casts(briars, modes = listOf(0))
        assertEquals(setOf(target(hawk), target(gargoyle)), decision<Decision.Targets>().options.toSet())
        targets(hawk)
        playOut()
        expect {
            bob.graveyard has hawk
            bob.battlefield has gargoyle
        }
    }

    // CR 700.2a: with nothing flying only the second mode can be chosen
    @Test
    fun theBriarsCrushAnArtifact() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(briars)
        bob.battlefield(bear, relic)
        alice.casts(briars)
        assertEquals(listOf(false, true), decision<Decision.Modes>().options.map { it.available })
        modes(1)
        playOut(relic)
        expect {
            bob.graveyard has relic
            bob.battlefield has bear
        }
    }

    // CR 608.2h (audit): the Guard's toughness as it last was, 2 and a counter and +0/+2
    @Test
    fun aPumpedHumanGivesItsWholeToughness() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(swell, embrace)
        bob.battlefield(guard, counters = listOf(plus to 1))
        alice.casts(swell, target = guard)
        resolveAll()
        alice.casts(embrace, target = guard)
        resolveAll()
        expect {
            bob.graveyard has guard
            lives() shouldBe listOf(25, 20)
        }
    }

    // CR 608.2c
    @Test
    fun theEmbraceOfAnotherCreatureGivesNothing() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(embrace)
        bob.battlefield(ox)
        alice.casts(embrace, target = ox)
        resolveAll()
        expect {
            bob.graveyard has ox
            lives() shouldBe listOf(20, 20)
        }
    }

    // CR 702.12b, 608.2c: the life doesn't ask whether the Human was destroyed
    @Test
    fun anIndestructibleHumanGivesLifeToo() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(embrace)
        bob.battlefield(paladin)
        alice.casts(embrace, target = paladin)
        resolveAll()
        expect {
            bob.battlefield has paladin
            lives() shouldBe listOf(24, 20)
        }
    }

    // CR 608.2b: back in its owner's hand, the Human is no target any more and gives no life
    @Test
    fun aHumanThatLeftGivesNoLife() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(embrace)
        bob.battlefield(guard, bear)
        bob.hand(withdraw)
        alice.casts(embrace, target = guard)
        alice.passes()
        bob.casts(withdraw, target = guard)
        resolveAll()
        expect {
            bob.hand has guard
            lives() shouldBe listOf(20, 20)
        }
    }

    // CR 120.1: every player's Humans, and no other creature
    @Test
    fun theHamletBurnsWithItsPeople() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", villager)
        alice.hand(raze)
        bob.battlefield("Forest", guard, hawk)
        carol.battlefield(pilgrim)
        alice.casts(raze, target = "Forest")
        resolveAll()
        expect {
            bob.graveyard has "Forest"
            alice.graveyard has villager
            carol.graveyard has pilgrim
            guard.view.obj?.damage shouldBe 1
            bob.battlefield has hawk
        }
    }

    // CR 608.2b: without its land the spell doesn't resolve, so nobody burns
    @Test
    fun withoutTheLandNobodyBurns() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", villager)
        alice.hand(raze)
        bob.battlefield("Forest", guard)
        bob.hand(withdraw)
        alice.casts(raze, target = "Forest")
        alice.passes()
        bob.casts(withdraw, target = "Forest")
        resolveAll()
        expect {
            bob.hand has "Forest"
            alice.graveyard has raze
            alice.battlefield has villager
        }
    }

    // CR 602.2b: only a Human you control can be sacrificed
    @Test
    fun theFlayerTakesOnlyHumans() = scenario {
        alice.battlefield(flayer, villager, bear, "Swamp", "Swamp", "Swamp", "Swamp")
        bob.battlefield(elk, guard)
        alice.activates(flayer, target = elk)
        assertEquals(setOf(card(flayer), card(villager)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(villager)
        playOut()
        expect {
            alice.graveyard has villager
            bob.graveyard has elk
            flayer.tapped shouldBe true
            bob.battlefield has guard
        }
    }

    // CR 113.7a: tapped and sacrificed for its own ability, which resolves without it
    @Test
    fun theFlayerMayBeTheHuman() = scenario {
        alice.battlefield(flayer, bear, "Swamp", "Swamp", "Swamp", "Swamp")
        bob.battlefield(elk)
        alice.activates(flayer, target = elk)
        playOut(flayer)
        expect {
            alice.graveyard has flayer
            alice.battlefield has bear
            bob.graveyard has elk
        }
    }

    // ---- Aldous, the Unblessed

    // CR 613.4c, 702.93a: back with a +1/+1 counter, the Bear is still one of his; the second time it stays dead
    @Test
    fun aldousBringsBackTheInhuman() = scenario {
        alice.battlefield(aldous, bear, villager)
        alice.hand(slay, slay, slay)
        bob.battlefield(elk)
        expect {
            bear.power shouldBe 3
            bear hasKeyword Keyword.Undying.kind
            aldous.power shouldBe 5
            aldous lacksKeyword Keyword.Undying.kind
            villager.power shouldBe 1
            villager lacksKeyword Keyword.Undying.kind
            elk.power shouldBe 3
        }
        alice.casts(slay, target = bear)
        resolveAll()
        expect {
            bear.counters(plus) shouldBe 1
            bear.power shouldBe 4
        }
        alice.casts(slay, target = bear)
        resolveAll()
        alice.casts(slay, target = villager)
        resolveAll()
        expect {
            alice.graveyard has bear
            alice.graveyard has villager
        }
    }

    // CR 603.10a: dying at the same time as Aldous, the Bear still had undying
    @Test
    fun thoseWhoDieWithAldousReturnWithoutHim() = scenario {
        alice.battlefield(aldous, bear, villager)
        alice.hand(wrath)
        bob.battlefield(elk)
        alice.casts(wrath)
        resolveAll()
        expect {
            alice.graveyard has aldous
            alice.graveyard has villager
            bob.graveyard has elk
            alice.battlefield has bear
            bear.counters(plus) shouldBe 1
            bear.power shouldBe 3
            bear lacksKeyword Keyword.Undying.kind
        }
    }

    // CR 603.2, 510.2: the Human that damaged Aldous's controller is destroyed, not another attacker nor a Human that damaged another player
    @Test
    fun aldousPunishesHumansWhoHurtYou() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(aldous)
        bob.battlefield(villager, bear, guard)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(bob.id, listOf(
            Attack(card(villager), TargetRef.Player(alice.id)),
            Attack(card(bear), TargetRef.Player(alice.id)),
            Attack(card(guard), TargetRef.Player(carol.id)),
        )))
        advanceTo(TurnStep.PostcombatMain)
        expect {
            lives() shouldBe listOf(17, 20, 18)
            bob.graveyard has villager
            bob.battlefield has bear
            bob.battlefield has guard
        }
    }

    // CR 120.1: any damage, and your own Human's too
    @Test
    fun aldousSparesNotYourOwnHumans() = scenario {
        alice.battlefield(aldous, archer)
        alice.activates(archer, target = "alice")
        resolveAll()
        expect {
            lives() shouldBe listOf(19, 20)
            alice.graveyard has archer
        }
    }

    // CR 702.13b: an artifact creature may block him, a green one may not
    @Test
    fun aldousIntimidates() = scenario {
        alice.battlefield(aldous)
        bob.battlefield(bear, golem)
        attackToBlocks(alice, aldous)
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to aldous) }
        bob.blocks(golem to aldous)
    }
}
