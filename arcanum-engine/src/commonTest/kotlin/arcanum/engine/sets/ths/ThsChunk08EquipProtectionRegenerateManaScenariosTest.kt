package arcanum.engine.sets.ths

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ths.ThsPlain.behemoth
import arcanum.engine.sets.ths.ThsPlain.calf
import arcanum.engine.sets.ths.ThsPlain.ogre
import arcanum.engine.sets.ths.ThsPlain.seal
import arcanum.engine.sets.ths.ThsPlain.unmaking
import arcanum.engine.sets.ths.ThsPlain.votary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Chunk 8 of THS: Equipment, a draw and mill spell, protection, regeneration and mana abilities. */
class ThsChunk08EquipProtectionRegenerateManaScenariosTest {
    private val sandals = Cards.invent("Swiftwing Sandals", "{2}", "Artifact — Equipment", """
        Equipped creature has flying and haste.
        Equip {2}
    """)
    private val helm = Cards.invent("Thief's Blind Helm", "{2}", "Artifact — Equipment", """
        Equipped creature can't be blocked except by Walls.
        Equip {2}
    """)
    private val eye = Cards.invent("Crone's Eye", "{1}", "Artifact — Equipment", """
        Equipped creature has "{1}, {T}: Scry 1."
        Equip {1}
    """)
    private val bounty = Cards.invent("Tidemother's Bounty", "{5}{U}", "Sorcery", "Draw three cards. Target player mills three cards.")
    private val shaper = Cards.invent("Shaper of the Swells", "{3}{U}", "Creature — Merfolk Wizard", """
        Protection from red
        Elemental creatures you control get +1/+1.
        When this creature enters, create a number of 1/0 blue Elemental creature tokens equal to your devotion to blue.
    """, "2/1")
    private val hydra = Cards.invent("Fogcleaver Hydra", "{X}{G}", "Creature — Hydra", """
        This spell can't be countered.
        Haste, protection from blue
        This creature enters with X +1/+1 counters on it.
    """, "0/0")
    private val champion = Cards.invent("Champion of the Temple Steps", "{W}", "Creature — Human Soldier", """
        Protection from multicolored
        Whenever an opponent casts a multicolored spell, you gain 1 life.
    """, "2/1")
    private val boon = Cards.invent("Boon of the Lord Below", "{B}", "Instant", "Target creature gets +2/+0 until end of turn. Regenerate it. You lose 2 life.")
    private val raider = Cards.invent("Bullroar Raider", "{1}{R}", "Creature — Minotaur Berserker", """
        This creature attacks each combat if able.
        {2}{B}: Regenerate this creature.
    """, "2/3")
    private val sentinel = Cards.invent("Sentinel of the Dim Gate", "{3}{W}{B}", "Creature — Griffin Skeleton", """
        Flying, vigilance
        {W}{B}, Pay 3 life: Regenerate this creature.
    """, "3/3")
    private val acolyte = Cards.invent("Harvest-Mother's Acolyte", "{3}{G}", "Creature — Human Druid",
        "{T}: Add an amount of {G} equal to your devotion to green.", "1/4")
    private val umbrakos = Cards.invent("Umbrakos, Shrine to Night", null, "Legendary Land", """
        {T}: Add {C}.
        {2}, {T}: Choose a color. Add an amount of mana of that color equal to your devotion to that color.
    """)
    private val carouser = Cards.invent("Satyr Carouser", "{1}{G}", "Creature — Satyr", "{R}, Sacrifice this creature: Add {R}{R}{R}.", "2/1")
    private val caryatid = Cards.invent("Mossbark Caryatid", "{1}{G}", "Creature — Plant", """
        Defender, hexproof
        {T}: Add one mana of any color.
    """, "0/3")
    private val strand = Cards.invent("Nameless Strand", null, "Land", """
        {T}: Add {C}.
        {1}, {T}: Add one mana of any color.
    """)

    private val wall = Cards.invent("Cliffside Wall", "{W}", "Creature — Wall", "Defender", "0/4")
    private val scorching = Cards.invent("Plain Scorching", "{R}", "Instant", "Plain Scorching deals 3 damage to any target.")
    private val cinderfall = Cards.invent("Plain Cinderfall", "{1}{R}", "Sorcery", "Plain Cinderfall deals 2 damage to each creature.")
    private val snare = Cards.invent("Tide Snare", "{U}{U}", "Instant", "Counter target spell.")
    private val current = Cards.invent("Homeward Current", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val envoy = Cards.invent("Twinhue Envoy", "{W}{U}", "Creature — Human Advisor", "", "2/2")
    private val page = Cards.invent("Halfhue Page", "{G/W}", "Creature — Human Scout", "", "1/1")
    private val mending = Cards.invent("Rite of Two Hues", "{W}{B}", "Instant", "Destroy target creature.")

    private fun Scenario.canActivate(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // ---- Equipment

    // CR 702.10b, 702.6a, 611.3a: a creature that came this turn flies in over the Behemoth; the Sandals' next wearer has what the first loses
    @Test
    fun theSandalsLetANewCreatureFlyInAtOnce() = scenario {
        turn(number = 3, active = alice)
        alice.battlefield(sandals, ogre, "Forest", "Forest", "Forest", "Forest")
        alice.battlefield(calf, sick = true)
        bob.battlefield(behemoth)
        alice.activates(sandals, target = calf)
        resolveAll()
        expect {
            calf hasKeyword Keyword.Flying.kind
            calf hasKeyword Keyword.Haste.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(behemoth to calf) }
        fightOut()
        expect { bob.life shouldBe 18 }
        advanceTo(TurnStep.PostcombatMain)
        alice.activates(sandals, target = ogre)
        resolveAll()
        expect {
            ogre hasKeyword Keyword.Flying.kind
            ogre hasKeyword Keyword.Haste.kind
            calf lacksKeyword Keyword.Flying.kind
            calf lacksKeyword Keyword.Haste.kind
        }
    }

    // CR 509.1b: only the Wall may block the Helm's wearer, and the other attacker as anyone
    @Test
    fun onlyWallsBlockTheHelmsWearer() = scenario {
        alice.battlefield(helm, calf, votary)
        attach(helm, calf)
        bob.battlefield(ogre, wall)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf, votary)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ogre to calf) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(ogre to calf, wall to calf) }
        bob.blocks(wall to calf, ogre to votary)
        fightOut()
        expect {
            bob.life shouldBe 20
            alice.graveyard has votary
            alice.battlefield has calf
        }
    }

    // CR 301.5d, 109.5: Carol controls the creature, so she activates its ability and scries her own library, though the Eye is Alice's
    @Test
    fun theEyeServesTheCreaturesController() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.battlefield(eye, calf, "Forest")
        attach(eye, calf)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(calf), duration = Duration.Indefinitely)
        effect(carol, Mechanic.GainAbilities(listOf(Keyword.Haste)), on = listOf(calf), duration = Duration.Indefinitely)
        carol.battlefield("Swamp")
        alice.library("Plains", "Mountain")
        carol.library("Island", "Forest", "Swamp")
        assertTrue(canActivate(carol, calf))
        carol.activates(calf)
        playOut("Island")
        expect {
            carol.library.names shouldBe listOf("Forest", "Swamp", "Island")
            alice.library.names shouldBe listOf("Plains", "Mountain")
            calf.tapped shouldBe true
            eye.tapped shouldBe false
        }
    }

    // CR 302.6: the ability has {T} in its cost, so a creature that came this turn can't use it
    @Test
    fun theEyeWaitsForANewCreature() {
        for (sick in listOf(false, true)) scenario {
            turn(number = 3, active = alice)
            alice.battlefield(eye, "Forest")
            alice.battlefield(calf, sick = sick)
            attach(eye, calf)
            assertEquals(!sick, canActivate(alice, calf))
        }
    }

    // ---- Tidemother's Bounty

    // CR 608.2c, 701.17a: aimed at herself, Alice draws the top three first and mills the next three
    @Test
    fun theBountyDrawsBeforeItMills() = scenario {
        alice.hand(bounty)
        alice.library("Island", "Forest", "Plains", "Swamp", "Mountain", votary, calf)
        alice.castsWithoutCosts(bounty, target = "alice")
        resolveAll()
        expect {
            alice.hand.names.toSet() shouldBe setOf("Island", "Forest", "Plains")
            alice.graveyard.names.toSet() shouldBe setOf("Swamp", "Mountain", votary, bounty)
            alice.library.names shouldBe listOf(calf)
        }
    }

    // CR 701.17b: Carol mills the two cards she has and hasn't lost by it (CR 704.5b: only drawing from an empty library)
    @Test
    fun theBountyMillsWhatThereIs() = scenario(players = 3) {
        alice.hand(bounty)
        players.filter { it.id != carol.id }.forEach { it.library("Island", "Island", "Island", "Island") }
        carol.library("Forest", "Plains")
        alice.castsWithoutCosts(bounty, target = "carol")
        resolveAll()
        expect {
            carol.graveyard.names.toSet() shouldBe setOf("Forest", "Plains")
            carol.library.isEmpty()
            state.player(carol.id).lost shouldBe false
            alice.hand.size shouldBe 3
            bob.library.size shouldBe 4
        }
    }

    // ---- Shaper of the Swells

    // CR 700.5: her own {U} and the Seal's {U}{U}{U}, not Bob's; CR 704.5f: without her the 1/0 tokens die
    @Test
    fun theShapersElementalsLiveAsLongAsShe() = scenario {
        alice.battlefield(seal, "Island", "Island", "Island", "Island")
        alice.hand(shaper)
        bob.battlefield(votary)
        bob.hand(unmaking)
        alice.casts(shaper)
        resolveAll()
        val elementals = tokens("Elemental Token")
        assertEquals(4, elementals.size)
        expect {
            elementals.forEach {
                val elemental = CardRef(it, "Elemental")
                elemental.power shouldBe 2
                elemental.toughness shouldBe 1
                elemental.colors shouldBe listOf(Color.Blue)
                elemental.controller shouldBe alice.id
            }
            shaper.power shouldBe 2
        }
        bob.castsWithoutCosts(unmaking, target = shaper)
        resolveAll()
        expect { alice.graveyard has shaper }
        assertEquals(0, tokens("Elemental Token").size)
    }

    // CR 702.16b, 702.16e, 702.16f: red neither damages, blocks nor targets her
    @Test
    fun redCantTouchTheShaper() = scenario {
        alice.battlefield(shaper, calf)
        bob.battlefield(ogre, behemoth, "Mountain")
        bob.hand(cinderfall, scorching)
        bob.castsWithoutCosts(cinderfall)
        resolveAll()
        expect {
            alice.graveyard has calf
            alice.battlefield has shaper
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(shaper)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ogre to shaper) }
        bob.blocks()
        alice.passes()
        bob.casts(scorching)
        assertEquals(setOf(target(ogre), target(behemoth), target("alice"), target("bob")), decision<Decision.Targets>().options.toSet())
    }

    // ---- Fogcleaver Hydra

    // CR 101.2, 113.6: protection works only on the battlefield, so the blue spell may target the Hydra spell, which isn't countered; CR 107.3m,
    // 702.10b, 702.16f: it enters with X counters and attacks past the blue creature at once
    @Test
    fun theHydraResolvesThroughACounterspell() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(hydra)
        bob.battlefield(votary, "Island", "Island")
        bob.hand(snare)
        alice.casts(hydra, x = 2)
        alice.passes()
        bob.casts(snare, target = hydra)
        resolveAll()
        expect {
            bob.graveyard has snare
            hydra.zone shouldBe Zone.Battlefield
            hydra.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
            hydra.power shouldBe 2
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hydra)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(votary to hydra) }
        fightOut()
        expect { bob.life shouldBe 18 }
    }

    // CR 702.16b: on the battlefield a blue spell can't target it
    @Test
    fun aBlueSpellCantTargetTheHydraOnTheBattlefield() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(hydra, counters = listOf(CounterKind.PowerToughness(1, 1) to 3))
        alice.battlefield(calf)
        bob.battlefield(votary, "Island")
        bob.hand(current)
        bob.casts(current)
        assertEquals(setOf(target(calf), target(votary)), decision<Decision.Targets>().options.toSet())
    }

    // ---- Champion of the Temple Steps

    // CR 603.2, 105.2b, 202.2d: any opponent's spell of two colours, hybrid symbols counting as both; not a blue one, nor Alice's own
    @Test
    fun theChampionGainsLifeForOpponentsMulticoloredSpells() = scenario(players = 3) {
        alice.battlefield(champion)
        alice.hand(envoy)
        bob.hand(envoy, votary)
        carol.hand(page)
        for ((caster, spell, life) in listOf(Triple(bob, envoy, 21), Triple(bob, votary, 21), Triple(carol, page, 22), Triple(alice, envoy, 22))) {
            caster.castsWithoutCosts(spell)
            resolveAll()
            expect { alice.life shouldBe life }
        }
    }

    // CR 702.16b, 702.16f: a multicolored creature can't block it and a multicolored spell can't target it, a blue creature and a black spell can
    @Test
    fun theChampionIsSafeFromTheMulticolored() {
        for ((spell, reaches) in listOf(mending to false, unmaking to true)) scenario {
            alice.battlefield(champion, calf)
            bob.battlefield(envoy, votary, "Plains", "Swamp")
            bob.hand(spell)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(champion)
            advanceTo(TurnStep.DeclareBlockers)
            assertFailsWith<IllegalArgumentException> { bob.blocks(envoy to champion) }
            bob.blocks(votary to champion)
            alice.passes()
            bob.casts(spell)
            val options = decision<Decision.Targets>().options
            assertTrue(target(calf) in options)
            assertEquals(reaches, target(champion) in options)
        }
    }

    // ---- Boon of the Lord Below

    // CR 701.19a: the Calf, a 4/2 now, kills the Ogre and is regenerated: tapped, undamaged, out of combat; CR 119.3: Alice loses 2 life
    @Test
    fun theBoonTradesUpAndCostsTwoLife() = scenario {
        alice.battlefield(calf)
        alice.hand(boon)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(calf)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to calf)
        alice.castsWithoutCosts(boon, target = calf)
        resolveAll()
        expect {
            alice.life shouldBe 18
            calf.power shouldBe 4
        }
        fightOut()
        expect {
            bob.graveyard has ogre
            alice.battlefield has calf
            calf.tapped shouldBe true
            calf.view.obj?.damage shouldBe 0
        }
    }

    // CR 608.2b: with its only target gone the whole spell does nothing, the loss of life included
    @Test
    fun theBoonWithoutItsTargetCostsNoLife() = scenario {
        alice.battlefield(calf)
        alice.hand(boon)
        bob.hand(unmaking)
        alice.castsWithoutCosts(boon, target = calf)
        bob.castsWithoutCosts(unmaking, target = calf)
        resolveAll()
        expect {
            alice.graveyard has calf
            alice.graveyard has boon
            alice.life shouldBe 20
        }
    }

    // ---- Bullroar Raider

    // CR 508.1d: it has to attack, whichever opponent Alice chooses, and the Calf needn't; CR 701.19a: regenerated, it survives the Behemoth
    @Test
    fun theRaiderAttacksSomeoneAndRegenerates() = scenario(players = 3) {
        alice.battlefield(raider, calf, "Swamp", "Swamp", "Swamp")
        carol.battlefield(behemoth)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks() }
        assertFailsWith<IllegalArgumentException> { alice.attacks(calf, defender = "bob") }
        alice.attacks(raider, defender = "carol")
        advanceTo(TurnStep.DeclareBlockers)
        carol.blocks(behemoth to raider)
        alice.activates(raider)
        resolveAll()
        fightOut()
        expect {
            alice.battlefield has raider
            raider.tapped shouldBe true
            raider.view.obj?.damage shouldBe 0
            carol.life shouldBe 20
        }
    }

    // CR 508.1d, 508.1a: a tapped Raider isn't able to
    @Test
    fun aTappedRaiderStaysHome() = scenario {
        alice.battlefield(raider, tapped = true)
        alice.battlefield(calf)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks()
        expect { raider.tapped shouldBe true }
    }

    // ---- Sentinel of the Dim Gate

    // CR 602.1a, 701.19a: 3 life for one shield, which replaces one destruction this turn
    @Test
    fun theSentinelPaysLifeForAShield() = scenario {
        alice.battlefield(sentinel, "Plains", "Swamp")
        bob.hand(unmaking, unmaking)
        alice.activates(sentinel)
        resolveAll()
        expect { alice.life shouldBe 17 }
        bob.castsWithoutCosts(unmaking, target = sentinel)
        resolveAll()
        expect {
            alice.battlefield has sentinel
            sentinel.tapped shouldBe true
        }
        bob.castsWithoutCosts(unmaking, target = sentinel)
        resolveAll()
        expect { alice.graveyard has sentinel }
    }

    // CR 119.4: 2 life don't pay 3, 3 do
    @Test
    fun theSentinelNeedsThreeLife() {
        for ((life, able) in listOf(2 to false, 3 to true)) scenario {
            alice.life = life
            alice.battlefield(sentinel, "Plains", "Swamp")
            assertEquals(able, canActivate(alice, sentinel))
        }
    }

    // ---- Mana abilities

    // CR 700.5, 605.3b: her own {G}, the Calf's, the Page's {G/W} (a green mana symbol too) and the Behemoth's, nothing of Bob's; no Stack
    @Test
    fun theAcolyteAddsGreenForEachGreenManaSymbol() = scenario {
        alice.battlefield(acolyte, calf, page, behemoth, seal)
        bob.battlefield(calf, caryatid)
        alice.activates(acolyte)
        expect {
            alice.pool.map { it.color } shouldBe List(4) { Color.Green }
            stack.isEmpty()
            acolyte.tapped shouldBe true
        }
    }

    // CR 700.5, 106.1: three blue symbols give three blue mana; a colour with none gives nothing for the same cost
    @Test
    fun umbrakosGivesTheDevotionToTheChosenColor() {
        for ((color, amount) in listOf(Color.Blue to 3, Color.Green to 1, Color.Red to 0)) scenario {
            alice.battlefield(umbrakos, seal, calf, "Forest", "Forest")
            bob.battlefield(ogre, votary)
            alice.activates(umbrakos, ability = 1, color = color)
            expect {
                alice.pool.map { it.color } shouldBe List(amount) { color }
                umbrakos.tapped shouldBe true
                card("Forest", 0).tapped shouldBe true
                card("Forest", 1).tapped shouldBe true
            }
        }
    }

    // CR 601.2h, 605.3a: {T} is a cost of both abilities, so its own {C} can't help to pay the {2}
    @Test
    fun umbrakosCantPayForItself() = scenario {
        alice.battlefield(umbrakos, seal, "Forest")
        alice.activates(umbrakos, ability = 1, color = Color.Blue)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }

    // CR 302.6: no {T} in the cost, so a Carouser that came this turn turns {R} into {R}{R}{R}
    @Test
    fun theCarouserTurnsOneRedManaIntoThree() = scenario {
        turn(number = 3, active = alice)
        alice.battlefield("Mountain")
        alice.battlefield(carouser, sick = true)
        alice.activates(carouser)
        expect {
            alice.graveyard has carouser
            "Mountain".tapped shouldBe true
            alice.pool.map { it.color } shouldBe List(3) { Color.Red }
            stack.isEmpty()
        }
    }

    // CR 702.3b, 702.11b: it can't attack, and Bob's spell can't target it but Alice's can
    @Test
    fun theCaryatidStaysHomeAndOutOfReach() = scenario {
        alice.battlefield(caryatid, calf, "Swamp", "Swamp")
        alice.hand(unmaking)
        bob.battlefield(ogre, "Swamp", "Swamp")
        bob.hand(unmaking)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(caryatid) }
        alice.attacks(calf)
        alice.casts(unmaking, target = caryatid)
        alice.passes()
        expect { alice.graveyard lacks caryatid }
        bob.casts(unmaking)
        assertEquals(setOf(target(calf), target(ogre)), decision<Decision.Targets>().options.toSet())
    }

    // CR 509.1a: tapped for mana, it can't block any more
    @Test
    fun aCaryatidTappedForManaCantBlock() {
        for (tapsIt in listOf(false, true)) scenario {
            turn(number = 2, active = bob, priority = alice)
            alice.battlefield(caryatid, wall)
            bob.battlefield(ogre)
            if (tapsIt) {
                alice.activates(caryatid, color = Color.Red)
                expect { alice.pool.single().color shouldBe Color.Red }
            }
            advanceTo(TurnStep.DeclareAttackers)
            bob.attacks(ogre)
            advanceTo(TurnStep.DeclareBlockers)
            if (tapsIt) assertFailsWith<IllegalArgumentException> { alice.blocks(caryatid to ogre) } else alice.blocks(caryatid to ogre)
        }
    }

    // CR 106.1: {1} becomes one mana of the colour chosen
    @Test
    fun theStrandFiltersOneMana() = scenario {
        alice.battlefield(strand, "Forest")
        alice.activates(strand, ability = 1, color = Color.Blue)
        expect {
            alice.pool.single().color shouldBe Color.Blue
            strand.tapped shouldBe true
            "Forest".tapped shouldBe true
        }
    }

    // CR 601.2h, 605.3a: tapped for its own cost it can't pay the {1}
    @Test
    fun theStrandCantPayForItself() = scenario {
        alice.battlefield(strand)
        alice.activates(strand, ability = 1, color = Color.Blue)
        assertTrue(decision<Decision.ManaPayment>().suggestion.isEmpty())
    }
}
