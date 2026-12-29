package arcanum.engine.sets.frf

import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** FRF chunk 02: the spells with delve (CR 702.66), and the creature that has the keywords of the cards exiled for it (CR 607.2q). */
class FrfChunk02DelveScenariosTest {
    private val delve = "Delve (Each card you exile from your graveyard while casting this spell pays for {1}.)\n"
    private val demon = Cards.invent("Soulrender Demon", "{4}{B}{B}", "Creature — Demon", delve +
        "If a creature card with flying was exiled with this creature's delve ability, this creature has flying. The same is true for first strike, double strike, deathtouch, haste, hexproof, indestructible, lifelink, reach, trample, and vigilance.", "4/4")
    private val tazgur = Cards.invent("Tazgur, the Gilded Tusk", "{5}{B}", "Legendary Creature — Human Shaman", delve +
        "{2}{G/U}{G/U}: Mill two cards, then return a nonland card of an opponent's choice from your graveyard to your hand.", "4/5")
    private val angler = Cards.invent("Gravemire Angler", "{6}{B}", "Creature — Zombie Fish", delve.trim(), "5/5")
    private val rite = Cards.invent("Rite of Unmaking Tides", "{4}{U}", "Instant", delve +
        "Return target nonland permanent you control and target nonland permanent you don't control to their owners' hands.")
    private val draggers = Cards.invent("Bogside Draggers", "{8}{B}", "Creature — Zombie", delve +
        "When this creature enters, return target creature card from your graveyard to your hand.", "3/6")
    private val malice = Cards.invent("Tazgur's Malice", "{5}{B}", "Sorcery", delve + "Each opponent discards two cards.")
    private val trespass = Cards.invent("Trespass in Time", "{8}{U}{U}{U}", "Sorcery", delve + "Take an extra turn after this one. Exile Trespass in Time.")
    private val will = Cards.invent("Will of the Serpent", "{4}{U}{U}", "Instant", delve +
        "Tap up to two target creatures. Those creatures don't untap during their controller's next untap step.")

    // cards to exile for the Demon
    private val ox = Cards.invent("Frf02 Kindly Ox", "{3}{W}", "Creature — Ox", "Menace, lifelink", "2/3")
    private val sentry = Cards.invent("Frf02 Dawn Sentry", "{1}{W}", "Creature — Human Soldier", "This creature has vigilance as long as it's your turn.", "2/1")
    private val cart = Cards.invent("Frf02 Spiked Cart", "{3}", "Artifact — Vehicle", "Trample\nCrew 1", "3/3")
    private val runner = Cards.invent("Frf02 Dust Runner", "{R}", "Creature — Goblin", "Haste", "1/1")

    private val shade = Cards.invent("Frf02 Veiled Shade", "{1}{U}", "Creature — Spirit", "Hexproof", "1/1")
    private val idolater = Cards.invent("Frf02 Stone Idolater", "{2}{W}", "Creature — Golem", "Indestructible", "1/1")
    private val quake = Cards.invent("Frf02 Long Tremor", "{0}", "Sorcery", "Frf02 Long Tremor deals 6 damage to each creature.")

    private val twin = Cards.invent("Frf02 Mirror Twin", "{0}", "Sorcery", "Create a token that's a copy of target creature you control.")
    private val echo = Cards.invent("Frf02 Summoned Echo", "{0}", "Instant", "Copy target creature spell you control.")
    private val blink = Cards.invent("Frf02 Brief Absence", "{0}", "Instant", "Exile target creature, then return it to the battlefield under its owner's control.")
    private val dust = List(9) { Cards.invent("Frf02 Dust $it", "{9}", "Artifact") }

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun dust(count: Int): Array<String> = dust.take(count).toTypedArray()
    private fun Scenario.ref(id: arcanum.engine.state.ObjectId) = CardRef(id, "token")
    private fun Scenario.stock() = players.forEach { it.library(*lands("Island", 6)) }

    /** Alice casts the Demon, exiling [delved] and paying the rest with Swamps. */
    private fun Scenario.castsDemon(vararg delved: String) {
        alice.casts(demon, paying = lands("Swamp", 6 - delved.size).indices.map { "Swamp#$it" } + delved)
    }

    // ---- Delve

    /** A card with [colored] lands named [land] for its coloured mana and cards for the [generic] rest. */
    private class Plan(val name: String, val land: String, val colored: Int, val generic: Int, val targets: List<String> = emptyList())

    // CR 702.66a, 601.2h: a card for each generic mana, one too few isn't enough, and delve pays no coloured mana
    @Test
    fun aCardFromYourGraveyardPaysForEachGenericMana() {
        val plans = listOf(
            Plan(demon, "Swamp", 2, 4), Plan(tazgur, "Swamp", 1, 5), Plan(angler, "Swamp", 1, 6), Plan(rite, "Island", 1, 4, listOf(Plain.idol, Plain.bear)),
            Plan(draggers, "Swamp", 1, 8), Plan(malice, "Swamp", 1, 5), Plan(trespass, "Island", 3, 8), Plan(will, "Island", 2, 4, listOf(Plain.bear)),
        )
        fun board(plan: Plan, colored: Int, generic: Int, then: Scenario.() -> Unit) = scenario(players = 3) {
            alice.battlefield(*lands(plan.land, colored))
            if (plan.targets.size == 2) alice.battlefield(Plain.idol)
            alice.graveyard(*dust(generic))
            alice.hand(plan.name)
            bob.battlefield(Plain.bear)
            bob.graveyard(Plain.golem, Plain.charm)
            then()
        }
        for (plan in plans) {
            board(plan, plan.colored, plan.generic) {
                assertTrue(plan.name in castable(), plan.name)
                alice.casts(plan.name, targets = plan.targets)
                expect {
                    stack.names shouldBe listOf(plan.name)
                    alice.exile.names.toSet() shouldBe dust(plan.generic).toSet()
                    alice.graveyard.size shouldBe 0
                }
            }
            board(plan, plan.colored, plan.generic - 1) { assertFalse(plan.name in castable(), "${plan.name}, a card short") }
            board(plan, plan.colored - 1, plan.generic + 1) { assertFalse(plan.name in castable(), "${plan.name}, a land short") }
        }
    }

    // ---- Soulrender Demon

    // CR 607.2q, 613.1f: each listed keyword of a creature card exiled for it; not an unlisted one (menace), a noncreature card's (the Vehicle's trample), or one a
    // card has only on the battlefield (the Sentry's vigilance, CR 113.6)
    @Test
    fun theDemonHasTheKeywordsOfTheCreatureCardsExiledForIt() = scenario {
        alice.battlefield(*lands("Swamp", 2))
        alice.graveyard(Plain.flyer, ox, cart, sentry)
        alice.hand(demon)
        castsDemon(Plain.flyer, ox, cart, sentry)
        resolveAll()
        expect {
            demon hasKeyword Keyword.Flying.kind
            demon hasKeyword Keyword.Lifelink.kind
            demon lacksKeyword Keyword.Menace.kind
            demon lacksKeyword Keyword.Trample.kind
            demon lacksKeyword Keyword.Vigilance.kind
            demon lacksKeyword Keyword.Haste.kind
        }
    }

    // CR 611.3a, 607.2q, 400.7d: turns later, with the events of the turn it was cast forgotten and the exiled card gone from exile, it still has them:
    // that the card was exiled for it stays true
    @Test
    fun itKeepsThemTurnsLater() = scenario {
        stock()
        alice.battlefield(*lands("Swamp", 4))
        alice.graveyard(Plain.flyer, ox)
        alice.hand(demon)
        castsDemon(Plain.flyer, ox)
        resolveAll()
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertTrue(state.forgetOlderTurns().isNotEmpty())
        expect {
            demon hasKeyword Keyword.Flying.kind
            demon hasKeyword Keyword.Lifelink.kind
        }
        move(Plain.flyer, Zone.Graveyard)
        expect {
            demon hasKeyword Keyword.Flying.kind
            demon hasKeyword Keyword.Lifelink.kind
        }
    }

    // CR 702.10b: haste of a card exiled for it lets it attack at once
    @Test
    fun hasteLetsItAttackAtOnce() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.graveyard(runner)
        alice.hand(demon)
        castsDemon(runner)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(demon)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16 }
    }

    // CR 702.11b, 702.12b: the keywords work: an opponent can't target it, and lethal damage doesn't destroy it
    @Test
    fun theKeywordsDoWhatTheyMean() = scenario {
        alice.battlefield(*lands("Swamp", 4))
        alice.graveyard(shade, idolater)
        alice.hand(demon, quake)
        bob.battlefield(Plain.giant, Plain.bear, "Swamp")
        bob.hand(Plain.doom)
        castsDemon(shade, idolater)
        resolveAll()
        alice.passes()
        bob.casts(Plain.doom)
        assertFalse(target(demon) in decision<Decision.Targets>().options)
        assertTrue(target(Plain.bear) in decision<Decision.Targets>().options)
        answer(Answer.Targets(listOf(target(Plain.bear))))
        playOut()
        alice.casts(quake)
        resolveAll()
        expect {
            demon.zone shouldBe Zone.Battlefield
            Plain.giant.zone shouldBe Zone.Graveyard
        }
    }

    // CR 607.2q: a card in exile for another reason, or still in the graveyard, gives it nothing
    @Test
    fun onlyCardsExiledForItCount() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.graveyard(dust[0], ox)
        alice.exile(Plain.flyer)
        alice.hand(demon)
        castsDemon(dust[0])
        resolveAll()
        expect {
            demon.zone shouldBe Zone.Battlefield
            demon lacksKeyword Keyword.Flying.kind
            demon lacksKeyword Keyword.Lifelink.kind
        }
    }

    // CR 400.7: exiled and returned it is a new object nothing was exiled for
    @Test
    fun returnedToTheBattlefieldItHasNone() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.graveyard(Plain.flyer)
        alice.hand(demon, blink)
        castsDemon(Plain.flyer)
        resolveAll()
        expect { demon hasKeyword Keyword.Flying.kind }
        alice.casts(blink, target = demon)
        resolveAll()
        expect {
            demon.zone shouldBe Zone.Battlefield
            demon lacksKeyword Keyword.Flying.kind
        }
    }

    // CR 707.2: a token copy of the permanent copies its abilities, not what was exiled for it
    @Test
    fun aTokenCopyOfItHasNone() = scenario {
        alice.battlefield(*lands("Swamp", 5))
        alice.graveyard(Plain.flyer)
        alice.hand(demon, twin)
        castsDemon(Plain.flyer)
        resolveAll()
        alice.casts(twin, target = demon)
        resolveAll()
        expect { ref(tokens(demon).single()) lacksKeyword Keyword.Flying.kind }
    }

    // CR 707.10: a copy of the spell uses the objects used to pay the original's costs; the permanent it becomes (CR 608.3f) keeps them, turns later too
    @Test
    fun aCopyOfTheSpellUsesTheCardsThatPaidForTheOriginal() = scenario {
        stock()
        alice.battlefield(*lands("Swamp", 5))
        alice.graveyard(Plain.flyer)
        alice.hand(demon, echo)
        castsDemon(Plain.flyer)
        alice.casts(echo, target = demon)
        resolveAll()
        val token = tokens(demon).single()
        expect { ref(token) hasKeyword Keyword.Flying.kind }
        advanceTo(TurnStep.Upkeep, turn = 4)
        state.forgetOlderTurns()
        expect { ref(token) hasKeyword Keyword.Flying.kind }
    }

    // ---- Tazgur, the Gilded Tusk

    // CR 608.2c (the milled cards are there to choose), 608.2d (Alice picks which opponent chooses), 107.4e ({G/U} with either colour): a nonland card of her graveyard
    @Test
    fun anOpponentOfYourChoiceChoosesTheCard() = scenario(players = 3) {
        alice.battlefield(tazgur, "Forest", "Island", "Swamp", "Swamp")
        alice.library(Plain.golem, "Plains", "Island")
        alice.graveyard(Plain.bear, "Forest")
        bob.graveyard(Plain.ogre)
        carol.graveyard(Plain.giant)
        alice.activates(tazgur)
        resolveAll()
        assertEquals(setOf(bob.id, carol.id), decision<Decision.ChoosePlayer>().options.toSet())
        answer(Answer.Player(carol.id))
        val pick = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, pick.player)
        assertEquals(1, pick.min)
        assertEquals(setOf<String?>(Plain.golem, Plain.bear), pick.options.map { nameOf(state.objOrThrow(it)) }.toSet())
        carol.chooses(Plain.golem)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(Plain.golem)
            alice.graveyard.names.toSet() shouldBe setOf(Plain.bear, "Forest", "Plains")
        }
    }

    // CR 609.3: with only lands there nothing is chosen or returned; CR 701.17b: a library of one card is milled whole
    @Test
    fun withOnlyLandsNothingReturns() = scenario {
        alice.battlefield(tazgur, "Forest", "Forest", "Swamp", "Swamp")
        alice.library("Plains")
        alice.activates(tazgur)
        resolveAll()
        assertTrue(pending == null && state.stack.isEmpty())
        expect {
            alice.hand.size shouldBe 0
            alice.graveyard.names shouldBe listOf("Plains")
        }
    }

    // ---- The others

    // CR 108.3, 400.3: each to its owner's hand, whoever controls it
    @Test
    fun theRiteReturnsBothToTheirOwners() = scenario(players = 3) {
        alice.battlefield(Plain.idol, *lands("Island", 5))
        carol.battlefield(Plain.bear)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(Plain.bear), duration = arcanum.api.Duration.Indefinitely)
        alice.hand(rite)
        alice.casts(rite, targets = listOf(Plain.idol, Plain.bear))
        resolveAll()
        expect {
            alice.hand has Plain.idol
            carol.hand has Plain.bear
        }
    }

    // CR 603.6a, 702.66a: what was exiled for it isn't in the graveyard any more, the creature card left there is
    @Test
    fun theDraggersReturnACreatureCardLeftInTheGraveyard() = scenario {
        alice.battlefield(*lands("Swamp", 8))
        alice.graveyard(Plain.ogre, Plain.bear)
        alice.hand(draggers)
        alice.casts(draggers, paying = (0..7).map { "Swamp#$it" } + Plain.ogre)
        playOut(Plain.ogre, Plain.bear)
        expect {
            alice.hand has Plain.bear
            Plain.ogre.zone shouldBe Zone.Exile
        }
    }

    // CR 101.4, 609.3: each opponent chooses two cards; one with a single card discards it
    @Test
    fun theMaliceMakesEachOpponentDiscardTwo() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 6))
        alice.hand(malice, Plain.golem)
        bob.hand(Plain.bear, Plain.ogre, Plain.giant)
        carol.hand(Plain.idol)
        alice.casts(malice)
        resolveAll()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(Plain.bear, Plain.giant)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(Plain.golem)
            bob.hand.names shouldBe listOf(Plain.ogre)
            carol.hand.size shouldBe 0
        }
    }

    // CR 500.7, 608.2n: Alice's extra turn comes next, and the card is exiled, not put into the graveyard
    @Test
    fun theTrespassGivesAnExtraTurnAndIsExiled() = scenario(players = 3) {
        stock()
        alice.battlefield(*lands("Island", 3))
        alice.graveyard(*dust(8))
        alice.hand(trespass)
        alice.casts(trespass)
        resolveAll()
        expect { trespass.zone shouldBe Zone.Exile }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(alice.id, state.turn.active)
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(bob.id, state.turn.active)
    }

    // CR 502.3, 611.2a (the audit's question): each creature stays tapped through its own controller's next untap step, not the other one's
    @Test
    fun eachCreatureMissesItsOwnControllersUntapStep() = scenario(players = 3) {
        stock()
        alice.battlefield(*lands("Island", 6))
        bob.battlefield(Plain.bear)
        carol.battlefield(Plain.ogre)
        alice.hand(will)
        alice.casts(will, targets = listOf(Plain.bear, Plain.ogre))
        resolveAll()
        fun tapped(turn: Int, bear: Boolean, ogre: Boolean) {
            advanceTo(TurnStep.Upkeep, turn)
            expect {
                Plain.bear.tapped shouldBe bear
                Plain.ogre.tapped shouldBe ogre
            }
        }
        tapped(2, bear = true, ogre = true)
        tapped(3, bear = true, ogre = true)
        tapped(5, bear = false, ogre = true)
        tapped(6, bear = false, ogre = false)
    }
}
