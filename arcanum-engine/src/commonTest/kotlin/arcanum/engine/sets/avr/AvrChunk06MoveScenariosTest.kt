package arcanum.engine.sets.avr

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.abilityIndex
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Avacyn Restored chunk 06, played: creatures exiled and returned under your control for good, what was dealt damage and died coming back as a black Zombie,
 * all Zombies exiled and the Humans of your graveyard returned, a creature with the activated abilities of everything it exiled, two Humans tapped beside {T},
 * and cards leaving any graveyard. The cards are invented, with the set's oracle wording.
 */
class AvrChunk06MoveScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val dawn = Cards.invent("Angel of the Ninth Dawn", "{5}{W}{W}", "Creature — Angel", """
        Flying
        When this creature enters, exile all Zombies, then return all Human creature cards from your graveyard to the battlefield.
    """, "4/6")
    private val wyrm = Cards.invent("Cinderspire Wyrm", "{2}{R}{R}", "Creature — Dragon", """
        Flying, haste
        At the beginning of the end step, return this creature to its owner's hand.
    """, "4/4")
    private val step = Cards.invent("Mistward Step", "{W}", "Instant",
        "Exile target creature you control, then return that card to the battlefield under your control.")
    private val cabinet = Cards.invent("Mirrored Cabinet", "{5}", "Artifact",
        "At the beginning of your end step, you may exile target creature you control, then return that card to the battlefield under your control.")
    private val skulker = Cards.invent("Barrow Skulker", "{1}{B}", "Creature — Zombie", "Sacrifice this creature: Exile target card from a graveyard.", "2/1")
    private val usurper = Cards.invent("Veiled Usurper", "{2}{B}", "Creature — Vampire Assassin", """
        {4}{B}{B}: Exile target creature and put a +1/+1 counter on this creature.
        This creature has all activated abilities of all creature cards exiled with it.
    """, "2/2")
    private val chaplain = Cards.invent("Hearthside Chaplain", "{2}{W}", "Creature — Human Cleric",
        "{T}, Tap two untapped Humans you control: Exile target artifact or enchantment.", "2/2")
    private val overseer = Cards.invent("Gravechain Overseer", "{3}{B}{B}", "Creature — Zombie Horror",
        "Whenever a creature dealt damage by this creature this turn dies, return it to the battlefield under your control. " +
            "That creature is a black Zombie in addition to its other colors and types.", "3/5")
    private val lanternlight = Cards.invent("Wavering Lanternlight", "{2}{U}", "Instant",
        "Exile two target artifacts, creatures, and/or lands you control, then return those cards to the battlefield under your control.")
    private val bargain = Cards.invent("Sexton's Bargain", "{4}{B}{B}", "Sorcery",
        "Return target creature card from your graveyard to your hand. Target player sacrifices a creature of their choice.")
    private val hulk = Cards.invent("Stitchyard Hulk", "{5}{U}", "Creature — Zombie Horror",
        "Whenever this creature attacks, return another creature you control to its owner's hand.", "4/5")
    private val smuggler = Cards.invent("Harborfog Smuggler", "{U}", "Creature — Human Rogue",
        "{3}{U}, {T}: Exile another target creature you control, then return that card to the battlefield under your control.", "1/1")
    private val rescuer = Cards.invent("Dawnwing Rescuer", "{3}{W}", "Creature — Angel", """
        Flash
        Flying
        When this creature enters, you may exile target non-Angel creature you control, then return that card to the battlefield under your control.
    """, "3/4")
    private val chalice = Cards.invent("Chalice of Quiet Rest", "{3}", "Artifact", """
        When this artifact enters, put target card from a graveyard on the bottom of its owner's library.
        {T}: Add one mana of any color.
    """)

    private val bear = Cards.invent("Lychwood Bear A06", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Lychwood Ogre A06", "{2}{R}", "Creature — Ogre", "", "5/3")
    private val turtle = Cards.invent("Lychwood Turtle A06", "{1}{U}", "Creature — Turtle", "", "1/4")
    private val villager = Cards.invent("Lychwood Villager A06", "{W}", "Creature — Human", "", "1/1")
    private val hunter = Cards.invent("Lychwood Hunter A06", "{1}{G}", "Creature — Human Scout", "", "2/1")
    private val smith = Cards.invent("Lychwood Smith A06", "{1}{R}", "Creature — Human Artificer", "", "1/2")
    private val risen = Cards.invent("Risen Villager A06", "{1}{B}", "Creature — Human Zombie", "", "2/2")
    private val ghoul = Cards.invent("Lychwood Ghoul A06", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val shifter = Cards.invent("Lychwood Shifter A06", "{2}", "Creature — Shapeshifter", "Changeling", "1/1")
    private val seraph = Cards.invent("Lychwood Seraph A06", "{3}{W}", "Creature — Angel", "Flying", "3/3")
    private val healer = Cards.invent("Lychwood Healer A06", "{1}{W}", "Creature — Bird Cleric", """
        Flying
        When this creature dies, you draw a card.
        {T}: You gain 2 life.
    """, "1/1")
    private val firebrand = Cards.invent("Lychwood Firebrand A06", "{1}{R}", "Creature — Goblin", "{R}: This creature gets +1/+0 until end of turn.", "1/1")
    private val relic = Cards.invent("Lychwood Relic A06", "{2}", "Artifact", "")
    private val banner = Cards.invent("Lychwood Banner A06", "{W}", "Enchantment", "")
    private val doom = Cards.invent("Lychwood Doom A06", "{B}", "Instant", "Destroy target creature.")
    private val shatter = Cards.invent("Lychwood Shatter A06", "{R}", "Instant", "Destroy target artifact.")
    private val recall = Cards.invent("Lychwood Recall A06", "{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
    private val muster = Cards.invent("Lychwood Muster A06", "{W}", "Instant", "Create a 1/1 white Soldier creature token.")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(6) { "Island" }) }

    /** [who] controls [name], another player's, for [duration]. */
    private fun Scenario.borrows(who: ScenarioPlayer, name: String, duration: Duration = Duration.EndOfTurn) {
        effect(who, Mechanic.ControlledBy(Players.You), on = listOf(name), duration = duration)
    }

    private fun Scenario.targetNames(): Set<String?> = decision<Decision.Targets>().options.map { nameOf(state.objOrThrow((it as TargetRef.Object).id)) }.toSet()
    private fun Scenario.optionNames(): Set<String?> = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.toSet()
    private fun Scenario.canActivate(name: String): Boolean =
        Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(name) }

    // ---- Exiled and returned under your control

    // CR 110.2a, 400.7: a borrowed creature comes back as a new object its borrower keeps when the turn's control effect ends
    @Test
    fun aBorrowedCreatureStaysYours() = scenario(players = 3) {
        libraries()
        bob.battlefield(bear, tapped = true, counters = listOf(p1p1 to 2))
        carol.battlefield(ogre)
        borrows(alice, bear)
        borrows(alice, ogre)
        alice.hand(step)
        alice.castsWithoutCosts(step, target = bear)
        resolveAll()
        expect {
            bear.controller shouldBe alice.id
            bear.tapped shouldBe false
            bear.power shouldBe 2
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            bear.controller shouldBe alice.id
            ogre.controller shouldBe carol.id
        }
        assertEquals(bob.id, state.objOrThrow(card(bear)).owner)
    }

    // CR 513.1, 608.2d: only at your own end step, and you decide as it resolves
    @Test
    fun theCabinetKeepsABorrowedCreature() = scenario(players = 3) {
        libraries()
        alice.battlefield(cabinet)
        bob.battlefield(bear)
        borrows(alice, bear)
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals(alice.id, decision<Decision.May>().player)
        answer(Answer.YesNo(true))
        resolveAll()
        advanceTo(TurnStep.End, turn = 2)
        assertNull(pending)
        assertTrue(state.stack.isEmpty(), "Bob's end step doesn't trigger it")
        expect { bear.controller shouldBe alice.id }
    }

    // CR 608.2d, 514.2
    @Test
    fun theCabinetDeclinedGivesItBack() = scenario(players = 3) {
        libraries()
        alice.battlefield(cabinet)
        bob.battlefield(bear)
        borrows(alice, bear)
        advanceTo(TurnStep.End)
        playOut(bear, may = false)
        expect { bear.controller shouldBe alice.id }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { bear.controller shouldBe bob.id }
    }

    // CR 111.7: a token exiled doesn't come back
    @Test
    fun aTokenDoesntReturn() = scenario {
        alice.hand(muster, step)
        alice.castsWithoutCosts(muster)
        resolveAll()
        expect { alice.battlefield has "Soldier Token" }
        alice.castsWithoutCosts(step, target = "Soldier Token")
        resolveAll()
        expect {
            alice.battlefield.isEmpty()
            alice.exile.isEmpty()
        }
    }

    // CR 115.1 ("another"), 110.2a
    @Test
    fun theSmugglerMovesAnotherCreatureOfYours() = scenario(players = 3) {
        alice.battlefield(smuggler, hunter, "Island", "Island", "Island", "Island")
        bob.battlefield(bear)
        carol.battlefield(turtle)
        borrows(alice, bear)
        alice.activates(smuggler)
        assertEquals(setOf<String?>(hunter, bear), targetNames())
        answer(Answer.Targets(listOf(target(bear))))
        playOut()
        resolveAll()
        expect {
            bear.controller shouldBe alice.id
            smuggler.tapped shouldBe true
        }
        assertTrue(state.effects.values.none { it.locked?.contains(card(bear)) == true }, "no effect follows the new object")
    }

    // CR 400.7, 608.2b: a creature targeted by removal is another object once it has returned; an Angel, a changeling too, can't be the target
    @Test
    fun theRescuerSavesACreatureFromRemoval() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = bob)
        alice.battlefield(bear, villager, seraph, shifter, "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(ogre, "Swamp")
        alice.hand(rescuer)
        bob.hand(doom)
        bob.casts(doom, target = bear)
        while (state.priority.holder != alice.id) passPriority()
        alice.casts(rescuer)
        resolveUntilAsked()
        assertEquals(setOf<String?>(bear, villager), targetNames())
        answer(Answer.Targets(listOf(target(bear))))
        playOut()
        expect {
            alice.battlefield has rescuer
            alice.battlefield has bear
            bob.graveyard has doom
        }
    }

    private fun Scenario.resolveUntilAsked() {
        var guard = 10
        while (pending == null && guard-- > 0) passPriority()
    }

    // CR 601.2c (two, of any of the types), 110.5b (untapped), 400.7
    @Test
    fun aLandAndACreatureFlickerTogether() = scenario(players = 3) {
        alice.battlefield("Plains", tapped = true)
        alice.battlefield(bear, tapped = true, counters = listOf(p1p1 to 1))
        alice.battlefield(relic, banner, "Island", "Island", "Island")
        bob.battlefield(ogre)
        carol.battlefield(turtle)
        alice.hand(lanternlight)
        alice.casts(lanternlight)
        decision<Decision.Targets>().let {
            assertEquals(2, it.min)
            assertEquals(2, it.max)
        }
        assertEquals(setOf<String?>("Plains", "Island", bear, relic), targetNames())
        answer(Answer.Targets(listOf(target("Plains"), target(bear))))
        playOut()
        expect {
            "Plains".tapped shouldBe false
            bear.tapped shouldBe false
            bear.power shouldBe 2
            alice.battlefield.size shouldBe 7
        }
    }

    // CR 608.2b: with one target gone the other is still exiled and returned
    @Test
    fun oneTargetGoneTheOtherStillFlickers() = scenario {
        alice.battlefield(bear, tapped = true)
        alice.battlefield(relic)
        alice.hand(lanternlight)
        bob.hand(shatter)
        alice.castsWithoutCosts(lanternlight, targets = listOf(relic, bear))
        bob.castsWithoutCosts(shatter, target = relic)
        resolveAll()
        expect {
            alice.graveyard has relic
            bear.tapped shouldBe false
        }
    }

    // ---- The end step

    // CR 702.10, 513.1: attacks at once and is back in hand for the next turn
    @Test
    fun theWyrmAttacksAndGoesHome() = scenario {
        libraries()
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(wyrm)
        alice.casts(wyrm)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(wyrm)
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            bob.life shouldBe 16
            alice.hand has wyrm
        }
    }

    // CR 513.1, 400.3: at every player's end step, to its owner's hand whoever controls it
    @Test
    fun aStolenWyrmGoesToItsOwnersHand() = scenario(players = 3) {
        libraries()
        turn(number = 2, active = bob)
        alice.battlefield(wyrm)
        borrows(bob, wyrm, Duration.Indefinitely)
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            alice.hand has wyrm
            bob.hand lacks wyrm
        }
    }

    // CR 400.7: one that left and came back in response is another object, which stays until the next end step
    @Test
    fun aWyrmThatCameBackStaysUntilTheNextEndStep() = scenario(players = 3) {
        libraries()
        alice.battlefield(wyrm)
        alice.hand(step)
        advanceTo(TurnStep.End)
        alice.castsWithoutCosts(step, target = wyrm)
        resolveAll()
        expect { alice.battlefield has wyrm }
        advanceTo(TurnStep.End, turn = 2)
        resolveAll()
        expect { alice.hand has wyrm }
    }

    // ---- Zombies and Humans

    // CR 608.2c, 404: every player's Zombies are exiled first, a Human Zombie among them, then only the Human creature cards of your graveyard return
    @Test
    fun theDawnExilesZombiesAndRaisesYourHumans() = scenario(players = 3) {
        alice.battlefield(ghoul, bear)
        bob.battlefield(risen, turtle)
        carol.battlefield(shifter)
        alice.graveyard(villager, hunter, ogre, skulker)
        bob.graveyard(smith)
        alice.hand(dawn)
        alice.castsWithoutCosts(dawn)
        resolveAll()
        assertNull(pending)
        expect {
            alice.exile has ghoul
            bob.exile has risen
            carol.exile has shifter
            alice.battlefield.names.toSet() shouldBe setOf<String?>(dawn, bear, villager, hunter)
            alice.graveyard.names.toSet() shouldBe setOf<String?>(ogre, skulker)
            bob.graveyard has smith
            bob.battlefield has turtle
        }
    }

    // ---- Dealt damage by it this turn

    private fun Scenario.assertBlackZombieOfAlice(name: String, color: Color, type: String) = expect {
        name.controller shouldBe alice.id
        name.colors.toSet() shouldBe setOf(color, Color.Black)
        name.subtypes.toSet() shouldBe setOf(Subtype(type), Subtype("Zombie"))
    }

    private fun Scenario.overseerBlockedBy(name: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(overseer)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(name to overseer)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
    }

    // CR 603.10a: the Overseer and the creature it dealt damage die together, and that creature still returns under Alice's control
    @Test
    fun aCreatureThatTradesWithTheOverseerReturns() = scenario {
        alice.battlefield(overseer)
        bob.battlefield(ogre)
        overseerBlockedBy(ogre)
        expect { alice.graveyard has overseer }
        assertBlackZombieOfAlice(ogre, Color.Red, "Ogre")
    }

    // CR 700.4: damaged earlier this turn, destroyed later by another player; returned it is a new object, not dealt damage by the Overseer (CR 400.7)
    @Test
    fun aDamagedCreatureDestroyedLaterReturnsOnce() = scenario(players = 3) {
        alice.battlefield(overseer)
        bob.battlefield(turtle, bear)
        carol.hand(doom, doom, doom)
        overseerBlockedBy(turtle)
        expect { turtle.controller shouldBe bob.id }
        carol.castsWithoutCosts(doom, target = bear)
        resolveAll()
        expect { bob.graveyard has bear }
        carol.castsWithoutCosts(doom, target = turtle)
        resolveAll()
        assertBlackZombieOfAlice(turtle, Color.Blue, "Turtle")
        carol.castsWithoutCosts(doom, target = turtle)
        resolveAll()
        expect { bob.graveyard has turtle }
    }

    // CR 514.2, 500: damage dealt last turn doesn't count
    @Test
    fun damageOfAnEarlierTurnDoesntCount() = scenario {
        libraries()
        alice.battlefield(overseer)
        bob.battlefield(turtle)
        bob.hand(doom)
        overseerBlockedBy(turtle)
        advanceTo(TurnStep.Upkeep, turn = 2)
        bob.castsWithoutCosts(doom, target = turtle)
        resolveAll()
        expect { bob.graveyard has turtle }
    }

    // ---- Abilities of every creature card exiled with it

    // CR 607.2a, 613.1f: two activations, the abilities of both cards (audit false alarm); activated ones only, so no flying
    @Test
    fun theUsurperHasTheAbilitiesOfBothExiledCards() = scenario(players = 3) {
        alice.battlefield(usurper, "Mountain", villager)
        bob.battlefield(healer)
        carol.battlefield(firebrand)
        alice.activatesWithoutCosts(usurper, target = healer)
        resolveAll()
        alice.activatesWithoutCosts(usurper, target = firebrand)
        resolveAll()
        expect {
            bob.exile has healer
            carol.exile has firebrand
            usurper.counters(p1p1) shouldBe 2
            usurper lacksKeyword Keyword.Flying.kind
        }
        alice.activates(usurper, ability = abilityIndex(usurper, "gets +1/+0"))
        resolveAll()
        alice.activates(usurper, ability = abilityIndex(usurper, "gain 2 life"))
        resolveAll()
        expect {
            usurper.power shouldBe 5
            usurper.tapped shouldBe true
            alice.life shouldBe 22
            bob.life shouldBe 20
        }
        alice.activatesWithoutCosts(usurper, target = villager)
        resolveAll()
        expect { usurper.counters(p1p1) shouldBe 3 }
    }

    // ---- {T} and two Humans

    // CR 118.3, 302.6: the Chaplain taps for {T}, so two other Humans are needed; those may be summoning sick, and an opponent's doesn't count
    @Test
    fun theChaplainTapsTwoOtherHumans() = scenario(players = 3) {
        alice.battlefield(chaplain, shifter)
        alice.battlefield(villager, hunter, bear, sick = true)
        bob.battlefield(relic, smith)
        carol.battlefield(banner)
        assertTrue(canActivate(chaplain))
        alice.activates(chaplain)
        assertEquals(setOf<String?>(relic, banner), targetNames())
        answer(Answer.Targets(listOf(target(banner))))
        assertEquals(setOf<String?>(villager, hunter, shifter), optionNames())
        alice.chooses(villager, hunter)
        resolveAll()
        expect {
            carol.exile has banner
            chaplain.tapped shouldBe true
            villager.tapped shouldBe true
            hunter.tapped shouldBe true
            shifter.tapped shouldBe false
        }
    }

    // CR 118.3: with one other Human the cost can't be paid
    @Test
    fun theChaplainCantBeOneOfTheTwo() = scenario(players = 3) {
        alice.battlefield(chaplain, villager, bear)
        bob.battlefield(relic, smith, hunter)
        assertFalse(canActivate(chaplain))
    }

    // CR 302.6: {T} of a summoning-sick Chaplain
    @Test
    fun aSickChaplainCantBeActivated() = scenario {
        alice.battlefield(villager, hunter)
        alice.battlefield(chaplain, sick = true)
        bob.battlefield(relic)
        assertFalse(canActivate(chaplain))
    }

    // ---- Graveyards

    // CR 601.2c, h: the target is chosen before the sacrifice, so never the Skulker itself; CR 608.2b: the exiled card isn't returned
    @Test
    fun theSkulkerAnswersARecall() = scenario(players = 3) {
        alice.battlefield(skulker)
        alice.graveyard(villager)
        bob.graveyard(ogre)
        carol.graveyard("Swamp")
        bob.hand(recall)
        bob.castsWithoutCosts(recall, target = ogre)
        alice.activates(skulker)
        assertEquals(setOf<String?>(villager, ogre, "Swamp"), targetNames())
        answer(Answer.Targets(listOf(target(ogre))))
        playOut()
        expect {
            bob.exile has ogre
            bob.battlefield.isEmpty()
            bob.graveyard has recall
            alice.graveyard has skulker
        }
    }

    // CR 608.2b, d: with the card gone the targeted player, and nobody else, still sacrifices a creature of their choice
    @Test
    fun theBargainStillCostsACreatureWithTheCardGone() = scenario(players = 3) {
        alice.battlefield(bear)
        bob.battlefield(skulker)
        carol.battlefield(turtle, ogre, relic)
        alice.graveyard(villager)
        alice.hand(bargain)
        alice.castsWithoutCosts(bargain, targets = listOf(villager, "carol"))
        bob.activatesWithoutCosts(skulker, target = villager)
        resolveAll()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        assertEquals(setOf<String?>(turtle, ogre), optionNames())
        carol.chooses(turtle)
        resolveAll()
        expect {
            alice.exile has villager
            alice.hand.isEmpty()
            carol.graveyard has turtle
            carol.battlefield has ogre
            alice.battlefield has bear
        }
    }

    // CR 608.2c: the card is back in your hand first; you may be the player who sacrifices
    @Test
    fun theBargainAtYourself() = scenario {
        alice.battlefield(bear)
        bob.battlefield(ogre)
        alice.graveyard(villager)
        alice.hand(bargain)
        alice.castsWithoutCosts(bargain, targets = listOf(villager, "alice"))
        resolveAll()
        expect {
            alice.hand has villager
            alice.graveyard has bear
            bob.battlefield has ogre
        }
    }

    // CR 603.3d, 400.3: any player's graveyard, the bottom of its owner's library
    @Test
    fun theChalicePutsACardUnderItsOwnersLibrary() = scenario(players = 3) {
        libraries()
        alice.graveyard(villager)
        carol.graveyard(ogre)
        alice.hand(chalice)
        alice.castsWithoutCosts(chalice)
        resolveAll()
        assertEquals(setOf<String?>(villager, ogre), targetNames())
        assertEquals(1, decision<Decision.Targets>().min)
        answer(Answer.Targets(listOf(target(ogre))))
        resolveAll()
        expect {
            carol.graveyard.isEmpty()
            carol.library.names.last() shouldBe ogre
            alice.graveyard has villager
        }
    }

    // ---- As it attacks

    // CR 608.2d, 400.3: another creature you control, a borrowed one to its owner's hand
    @Test
    fun theHulkReturnsAnotherCreatureOfYours() = scenario(players = 3) {
        alice.battlefield(hulk, villager)
        bob.battlefield(bear)
        carol.battlefield(turtle)
        borrows(alice, bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hulk)
        resolveAll()
        assertEquals(setOf<String?>(villager, bear), optionNames())
        alice.chooses(bear)
        resolveAll()
        expect {
            bob.hand has bear
            alice.battlefield has villager
        }
    }

    // CR 609.3: alone it returns nothing, not itself
    @Test
    fun aLoneHulkAttacksAllTheSame() = scenario {
        alice.battlefield(hulk)
        bob.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hulk)
        resolveAll()
        assertNull(pending)
        expect {
            alice.battlefield has hulk
            bob.battlefield has bear
        }
    }
}
