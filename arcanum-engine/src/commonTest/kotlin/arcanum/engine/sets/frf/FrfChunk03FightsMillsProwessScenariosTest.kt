package arcanum.engine.sets.frf

import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** FRF chunk 03: a siege of two options, fights as creatures are turned face up, mills and what they bring back, and creatures with prowess. */
class FrfChunk03FightsMillsProwessScenariosTest {
    private val prowess = "Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)"
    private val siege = Cards.invent("Borderland Siege", "{3}{G}", "Enchantment",
        "As this enchantment enters, choose Khans or Dragons.\n• Khans — At the beginning of each of your main phases, add {G}{G}.\n" +
            "• Dragons — Whenever a creature you control with flying enters, you may have it fight target creature you don't control.")
    private val caller = Cards.invent("Frostclaw War Caller", "{4}{G}{G}", "Creature — Human Shaman",
        "When this creature enters, manifest the top card of your library.\n" +
            "Whenever a permanent you control is turned face up, if it's a creature, you may have it fight target creature you don't control.", "4/5")
    private val salvage = Cards.invent("Abrupt Salvage", "{3}{G}", "Instant",
        "Mill four cards, then return a creature card and a land card from your graveyard to your hand.")
    private val rapt = Cards.invent("Rapt Study", "{X}{U}{U}", "Sorcery", "Choose one —\n• Each player draws X cards.\n• Each player mills X cards.")
    private val vigor = Cards.invent("Vigor of the Dead", "{1}{B}", "Sorcery",
        "Choose target creature. Mill three cards, then put a +1/+1 counter on that creature for each creature card in your graveyard.")
    private val thoughtstrip = Cards.invent("Thoughtstrip Dragon", "{4}{U}{U}", "Creature — Dragon",
        "Flying\nWhenever this creature deals combat damage to an opponent, target player mills four cards.", "4/4")
    private val retaliators = Cards.invent("Keen-Eye Retaliators", "{4}{U}{U}", "Creature — Djinn Monk",
        "$prowess\nWhenever this creature attacks, you may return target creature to its owner's hand if its power is less than this creature's power.", "4/5")
    private val acolyte = Cards.invent("Wyrmbell Acolyte", "{2}{W}", "Creature — Human Monk", "Vigilance\n$prowess", "2/2")
    private val djinn = Cards.invent("Petal Way Djinn", "{3}{U}", "Creature — Djinn Monk", "Flying\n$prowess", "2/3")
    private val sage = Cards.invent("Skytrail Sage", "{1}{U}", "Creature — Human Monk", "$prowess\nWhen this creature dies, draw a card.", "1/1")
    private val mystics = Cards.invent("Petal-Eye Mystics", "{3}{W}", "Creature — Human Monk",
        "$prowess\nWhen this creature enters, return target enchantment card from your graveyard to your hand.", "3/2")
    private val adept = Cards.invent("Hazeflame Adept", "{3}{U}", "Creature — Human Monk",
        "$prowess\nWhenever you cast a noncreature spell, target creature gains flying until end of turn.", "3/3")
    private val instructor = Cards.invent("Abbey Instructor", "{2}{W}", "Creature — Human Monk",
        "$prowess\nWhenever you cast a noncreature spell, create a 1/1 white Monk creature token with prowess.", "2/2")
    private val ren = Cards.invent("Ren Zhao, the Wordless Gale", "{2}{U}", "Legendary Creature — Human Monk",
        "$prowess\nWhenever you cast a noncreature spell, you may pay {R/W}{R/W}. If you do, target creature gains double strike until end of turn.", "3/2")

    private val skiff = Cards.invent("Frf03 Skiffwing", "{0}", "Creature — Bird", "Flying", "2/2")
    private val runner = Cards.invent("Frf03 Runner", "{0}", "Creature — Goat", "", "2/2")
    private val updraft = Cards.invent("Frf03 Updraft", "{0}", "Instant", "Target creature gains flying until end of turn.")
    private val swell = Cards.invent("Frf03 Swell", "{0}", "Instant", "Target creature gets +3/+3 until end of turn.")
    private val fall = Cards.invent("Frf03 Fall", "{0}", "Instant", "Destroy target creature.")
    private val skirmish = Cards.invent("Frf03 Endless Skirmish", "{0}", "Sorcery",
        "After this main phase, there is an additional combat phase followed by an additional main phase.")
    private val grove = Cards.invent("Frf03 Walking Grove", null, "Land Creature — Forest Dryad", "", "1/1")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.damageOn(name: String): Int = state.objOrThrow(card(name)).damage

    // ---- Borderland Siege

    /** Alice's Siege enters in her first main phase with [option] chosen. */
    private fun Scenario.siegeOf(option: String) {
        alice.casts(siege)
        playOut(options = listOf(option))
        expect { alice.battlefield has siege; stack.isEmpty() }
    }

    // CR 603.2: it wasn't there as this main phase began; CR 505.1a, 500.8: each later main phase of the turn, an additional one included; CR 605.5a: the
    // ability uses the Stack; CR 106.4: unspent mana goes as the phase ends; CR 607.2m: no fight under Khans
    @Test
    fun khansAddsManaInEachOfYourMainPhases() = scenario {
        alice.battlefield(*lands("Forest", 4))
        bob.battlefield(Plain.elf)
        alice.hand(siege, skiff, skirmish)
        alice.library("Island", "Island", "Island")
        bob.library("Island", "Island", "Island")
        siegeOf("Khans")
        assertEquals(0, alice.pool.size)
        alice.casts(skiff)
        playOut(Plain.elf)
        expect { alice.battlefield has skiff; bob.battlefield has Plain.elf }
        advanceTo(TurnStep.PostcombatMain)
        assertEquals(1, state.stack.size)
        assertEquals(0, alice.pool.size)
        playOut()
        assertEquals(2, alice.pool.size)
        alice.casts(skirmish)
        playOut()
        advanceTo(TurnStep.BeginningOfCombat)
        assertEquals(0, alice.pool.size)
        advanceTo(TurnStep.PostcombatMain)
        playOut()
        assertEquals(2, alice.pool.size)
        // not in an opponent's main phase
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        assertEquals(0, state.stack.size)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        playOut()
        assertEquals(2, alice.pool.size)
    }

    // CR 603.6a: a creature that enters with flying, not one that enters without or gains it later; CR 701.14a: any opponent's creature
    @Test
    fun dragonsHasYourFlyersFight() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 4))
        alice.battlefield(Plain.bear)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.elf)
        alice.hand(siege, skiff, runner, updraft)
        siegeOf("Dragons")
        alice.casts(runner)
        allPass()
        expect { alice.battlefield has runner; stack.isEmpty() }
        alice.casts(updraft, target = runner)
        allPass()
        expect { runner hasKeyword Keyword.Flying.kind; stack.isEmpty() }
        alice.casts(skiff)
        allPass()
        assertEquals(setOf(target(Plain.ogre), target(Plain.elf)), decision<Decision.Targets>().options.toSet())
        targets(Plain.elf)
        playOut()
        expect { carol.graveyard has Plain.elf; alice.battlefield has skiff }
        assertEquals(1, damageOn(skiff))
        advanceTo(TurnStep.PostcombatMain)
        assertEquals(0, state.stack.size)
        assertEquals(0, alice.pool.size)
    }

    // CR 603.5: declined as it resolves; CR 603.3d: with no creature to target nothing goes on the Stack
    @Test
    fun aDragonsFightMayBeDeclinedAndNeedsATarget() {
        scenario {
            alice.battlefield(*lands("Forest", 4))
            bob.battlefield(Plain.elf)
            alice.hand(siege, skiff)
            siegeOf("Dragons")
            alice.casts(skiff)
            playOut(Plain.elf, may = false)
            expect { bob.battlefield has Plain.elf; alice.battlefield has skiff }
            assertEquals(0, damageOn(skiff))
        }
        scenario {
            alice.battlefield(*lands("Forest", 4))
            alice.battlefield(Plain.bear)
            alice.hand(siege, skiff)
            siegeOf("Dragons")
            alice.casts(skiff)
            allPass()
            expect { alice.battlefield has skiff; stack.isEmpty() }
        }
    }

    // ---- Frostclaw War Caller

    // CR 701.40a, 701.40b, 708.8: the card it manifested, turned face up for its mana cost, fights as the creature it is then
    @Test
    fun aManifestedCreatureTurnedFaceUpFights() = scenario {
        alice.battlefield(*lands("Forest", 12))
        bob.battlefield(Plain.ogre, Plain.turtle)
        alice.library(Plain.giant, "Island")
        alice.hand(caller)
        alice.casts(caller)
        playOut()
        assertTrue(state.objOrThrow(card(Plain.giant)).faceDown)
        expect { alice.battlefield has caller; Plain.giant.power shouldBe 2 }
        alice.takesSpecialAction(Plain.giant, "manifested")
        playOut(Plain.ogre)
        expect { bob.graveyard has Plain.ogre; bob.battlefield has Plain.turtle; alice.battlefield has Plain.giant }
        assertEquals(3, damageOn(Plain.giant))
    }

    // ---- Abrupt Salvage

    // CR 608.2c, 608.2d, 115.10a: chosen among your graveyard's cards after the mill, one creature card and one land card, both together, neither optional
    @Test
    fun salvageReturnsACreatureCardAndALandCard() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 4))
        alice.graveyard(Plain.bear)
        bob.graveyard(Plain.ogre)
        carol.graveyard(Plain.turtle, "Plains")
        alice.library(Plain.giant, "Island", Plain.study, "Swamp", Plain.heal)
        alice.hand(salvage)
        alice.casts(salvage)
        allPass()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(Plain.bear), card(Plain.giant), card("Island"), card("Swamp")), choice.options.toSet())
        assertEquals(2, choice.min)
        assertEquals(2, choice.max)
        assertFails { alice.chooses(Plain.bear, Plain.giant) }
        alice.chooses(Plain.giant, "Island")
        playOut()
        expect {
            alice.hand has Plain.giant
            alice.hand has "Island"
            alice.hand.size shouldBe 2
            alice.graveyard has Plain.bear
            alice.graveyard has "Swamp"
            alice.library.size shouldBe 1
        }
    }

    // CR 609.3: with only one of the two there, that one; with neither, nothing; a land creature card stands for either
    @Test
    fun salvageReturnsAsManyOfTheTwoAsThereAre() {
        fun returned(vararg milled: String, picks: List<String>, expected: List<String>) = scenario {
            alice.battlefield(*lands("Forest", 4))
            alice.library(*milled, "Swamp")
            alice.hand(salvage)
            alice.casts(salvage)
            playOut(*picks.toTypedArray())
            assertTrue(pending == null, "Still asked: $pending")
            expect { alice.hand.names.map { it!! }.sorted() shouldBe expected.sorted() }
        }
        val rest = arrayOf(Plain.study, Plain.heal)
        returned(Plain.bear, Plain.giant, *rest, picks = listOf(Plain.giant), expected = listOf(Plain.giant))
        returned("Island", "Plains", *rest, picks = listOf("Plains"), expected = listOf("Plains"))
        returned(Plain.idol, Plain.charm, *rest, picks = emptyList(), expected = emptyList())
        returned(grove, Plain.bear, *rest, picks = listOf(grove, Plain.bear), expected = listOf(grove, Plain.bear))
        returned(grove, "Island", *rest, picks = listOf(grove, "Island"), expected = listOf(grove, "Island"))
        returned(grove, Plain.idol, *rest, picks = listOf(grove), expected = listOf(grove))
    }

    // ---- Rapt Study, Vigor of the Dead, Thoughtstrip Dragon

    // CR 107.3a, 121.2, 701.17b: every player draws, or mills as many as their library holds
    @Test
    fun raptStudyDrawsOrMillsForEveryPlayer() {
        fun studied(mode: Int, check: Scenario.() -> Unit) = scenario(players = 3) {
            alice.battlefield(*lands("Island", 4))
            alice.hand(rapt)
            alice.library("Plains", "Plains", "Plains")
            bob.library("Plains", "Plains", "Plains")
            carol.library(*(if (mode == 0) lands("Plains", 2) else lands("Plains", 1)))
            alice.casts(rapt, x = 2, modes = listOf(mode))
            playOut()
            check()
        }
        studied(0) { expect { alice.hand.size shouldBe 2; bob.hand.size shouldBe 2; carol.hand.size shouldBe 2; bob.graveyard.size shouldBe 0 } }
        studied(1) {
            expect { alice.graveyard.size shouldBe 3; bob.graveyard.size shouldBe 2; carol.graveyard.size shouldBe 1; bob.hand.size shouldBe 0; bob.library.size shouldBe 1 }
        }
    }

    // CR 608.2c: the creature cards there after the mill, an old one included, only yours
    @Test
    fun vigorCountsTheGraveyardAfterTheMill() = scenario {
        alice.battlefield("Swamp", "Swamp", Plain.bear)
        alice.graveyard(Plain.ogre)
        bob.graveyard(Plain.turtle)
        alice.library(Plain.elf, "Island", Plain.giant, "Island")
        alice.hand(vigor)
        alice.casts(vigor, target = Plain.bear)
        playOut()
        expect { Plain.bear.counters(Plain.p1p1) shouldBe 3; alice.library.size shouldBe 1 }
    }

    // CR 608.2b: its only target gone, nothing is milled
    @Test
    fun vigorWithoutItsTargetMillsNothing() = scenario {
        alice.battlefield("Swamp", "Swamp", Plain.bear)
        alice.library(Plain.elf, "Island", Plain.giant, "Island")
        alice.hand(vigor, fall)
        alice.casts(vigor, target = Plain.bear)
        alice.casts(fall, target = Plain.bear)
        playOut()
        expect { alice.graveyard has vigor; alice.library.size shouldBe 4 }
    }

    // CR 115.1d, 510.2: any player may be the target, the one damaged or another
    @Test
    fun theDragonMillsAnyPlayer() = scenario(players = 3) {
        alice.battlefield(thoughtstrip)
        carol.library(*lands("Plains", 5))
        bob.library(*lands("Plains", 5))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(thoughtstrip, defender = "bob")
        advanceTo(TurnStep.CombatDamage)
        assertEquals(setOf(target("alice"), target("bob"), target("carol")), decision<Decision.Targets>().options.toSet())
        targets("carol")
        playOut()
        expect { bob.life shouldBe 16; carol.graveyard.size shouldBe 4; bob.graveyard.size shouldBe 0 }
    }

    // ---- Keen-Eye Retaliators

    /** Alice's Retaliators attack Bob and their trigger targets [name]; it is on the Stack and Alice has priority. */
    private fun Scenario.retaliateAgainst(name: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(retaliators, defender = "bob")
        if (pending is Decision.Targets) targets(name)
        assertEquals(1, state.stack.size)
    }

    // CR 608.2h: a smaller creature returns if you wish (CR 603.5), one of equal power doesn't
    @Test
    fun retaliatorsReturnASmallerCreature() {
        for (yes in listOf(true, false)) scenario {
            alice.battlefield(retaliators)
            bob.battlefield(Plain.bear, Plain.dragon)
            retaliateAgainst(Plain.bear)
            playOut(may = yes)
            expect { Plain.bear.zone shouldBe if (yes) Zone.Hand else Zone.Battlefield }
        }
        scenario {
            alice.battlefield(retaliators)
            bob.battlefield(Plain.bear, Plain.dragon)
            retaliateAgainst(Plain.dragon)
            playOut()
            expect { Plain.dragon.zone shouldBe Zone.Battlefield; Plain.bear.zone shouldBe Zone.Battlefield }
        }
    }

    // CR 115.1d, 702.108a: a creature of equal power is a legal target, and prowess in response makes the difference
    @Test
    fun prowessInResponseMakesTheRetaliatorsStronger() = scenario {
        alice.battlefield(retaliators, "Plains")
        bob.battlefield(Plain.bear, Plain.dragon)
        alice.hand(Plain.heal)
        retaliateAgainst(Plain.dragon)
        alice.casts(Plain.heal)
        playOut()
        expect { retaliators.power shouldBe 5; Plain.dragon.zone shouldBe Zone.Hand }
    }

    // CR 608.2h: the target's power as it resolves; the Retaliators' last known power once they are gone
    @Test
    fun theOpponentRespondsToTheRetaliators() {
        scenario {
            alice.battlefield(retaliators)
            bob.battlefield(Plain.bear, Plain.dragon)
            bob.hand(swell)
            retaliateAgainst(Plain.bear)
            alice.passes()
            bob.casts(swell, target = Plain.bear)
            playOut()
            expect { Plain.bear.power shouldBe 5; Plain.bear.zone shouldBe Zone.Battlefield }
        }
        for ((name, zone) in listOf(Plain.bear to Zone.Hand, Plain.dragon to Zone.Battlefield)) scenario {
            alice.battlefield(retaliators)
            bob.battlefield(Plain.bear, Plain.dragon)
            bob.hand(fall)
            retaliateAgainst(name)
            alice.passes()
            bob.casts(fall, target = retaliators)
            playOut()
            expect { alice.graveyard has retaliators; name.zone shouldBe zone }
        }
    }

    // CR 400.3: a creature of a player who isn't attacked, to its owner's hand and not its controller's
    @Test
    fun theReturnedCardGoesToItsOwner() = scenario(players = 3) {
        alice.battlefield(retaliators)
        carol.battlefield(Plain.bear, Plain.elf)
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(Plain.elf), duration = Duration.Indefinitely)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(Plain.bear), duration = Duration.Indefinitely)
        expect { Plain.bear.controller shouldBe bob.id }
        retaliateAgainst(Plain.bear)
        playOut()
        expect { carol.hand has Plain.bear; bob.hand.size shouldBe 0 }
    }

    // ---- The other creatures with prowess

    // CR 702.108a: a noncreature spell of yours, once each, until end of turn; not a creature spell
    @Test
    fun prowessOnEachCreature() {
        for ((name, size) in listOf(acolyte to (2 to 2), djinn to (2 to 3), sage to (1 to 1), mystics to (3 to 2), adept to (3 to 3), instructor to (2 to 2),
            ren to (3 to 2), retaliators to (4 to 5))) scenario {
            alice.battlefield(name, "Plains")
            alice.hand(Plain.heal, runner)
            alice.library("Island", "Island")
            alice.casts(runner)
            playOut()
            expect { name.power shouldBe size.first }
            alice.casts(Plain.heal)
            playOut(name, may = false)
            expect { name.power shouldBe size.first + 1; name.toughness shouldBe size.second + 1 }
            advanceTo(TurnStep.End)
            advanceTo(TurnStep.Upkeep, turn = 2)
            expect { name.power shouldBe size.first }
        }
    }

    // CR 603.6c: the dying Sage draws a card
    @Test
    fun theSageDrawsAsItDies() = scenario {
        alice.battlefield(sage)
        alice.library("Island", "Island")
        alice.hand(fall)
        alice.casts(fall, target = sage)
        playOut()
        expect { alice.graveyard has sage; alice.library.size shouldBe 1 }
    }

    // CR 115.1d: an enchantment card in your own graveyard only
    @Test
    fun theMysticsReturnAnEnchantmentCard() = scenario {
        alice.battlefield(*lands("Plains", 4))
        alice.graveyard(Plain.charm, Plain.bear, siege)
        bob.graveyard(skirmish, caller)
        alice.hand(mystics)
        alice.casts(mystics)
        allPass()
        assertEquals(setOf(target(Plain.charm), target(siege)), decision<Decision.Targets>().options.toSet())
        targets(siege)
        playOut()
        expect { alice.hand has siege; alice.graveyard has Plain.charm }
    }

    // CR 115.1d, 514.2: any creature, an opponent's too, until end of turn
    @Test
    fun theAdeptLendsFlying() = scenario {
        alice.battlefield(adept, "Plains")
        bob.battlefield(Plain.bear)
        alice.hand(Plain.heal)
        alice.casts(Plain.heal)
        playOut(Plain.bear)
        expect { Plain.bear hasKeyword Keyword.Flying.kind; adept lacksKeyword Keyword.Flying.kind; adept.power shouldBe 4 }
    }

    // CR 111.3, 603.2: a token doesn't see the spell that made it, but the next one
    @Test
    fun theInstructorsTokensHaveProwessThemselves() = scenario {
        alice.battlefield(instructor)
        alice.hand(updraft, swell)
        alice.casts(updraft, target = instructor)
        playOut()
        val first = tokens("Monk Token").single()
        expect { CardRef(first, "first Monk").power shouldBe 1 }
        alice.casts(swell, target = instructor)
        playOut()
        val second = tokens("Monk Token").single { it != first }
        expect {
            CardRef(first, "first Monk").power shouldBe 2
            CardRef(second, "second Monk").power shouldBe 1
            instructor.power shouldBe 7
        }
    }

    // CR 118.12, 107.4e: red and white mana both pay; CR 118.3: without two such mana it can't be paid
    @Test
    fun renZhaoIsPaidForDoubleStrike() {
        fun lent(vararg lands: String, may: Boolean, paid: Boolean) = scenario {
            alice.battlefield(ren, Plain.bear, *lands)
            alice.hand(updraft)
            alice.casts(updraft, target = Plain.bear)
            playOut(Plain.bear, may = may)
            assertTrue(state.stack.isEmpty() && pending == null, "Still asked: $pending")
            expect {
                ren.power shouldBe 4
                ren lacksKeyword Keyword.DoubleStrike.kind
                if (paid) Plain.bear hasKeyword Keyword.DoubleStrike.kind else Plain.bear lacksKeyword Keyword.DoubleStrike.kind
                for (land in lands) land.tapped shouldBe paid
            }
        }
        lent("Mountain", "Plains", may = true, paid = true)
        lent("Mountain", "Plains", may = false, paid = false)
        lent("Mountain", "Island", may = true, paid = false)
    }
}
