package arcanum.engine.sets.emn

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Condition
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.idol
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.spm.untilStep
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** EMN sweep: siblings of the faults the set's cards showed, played with invented cards before a card shows them. */
class EmnSweepScenariosTest {
    private val token = "Soldier Token"
    private val muster = Cards.invent("Emn Sweep Muster", "{W}", "Instant", "Create a 1/1 white Soldier creature token.")
    private val doom = Cards.invent("Emn Sweep Doom", "{B}", "Instant", "Destroy target creature.")

    private fun tuck(name: String, rest: String) =
        Cards.invent("Emn Sweep $name", "{1}{U}", "Sorcery", "Put target creature you control on top of its owner's library. $rest")
    private val tuckScry = tuck("Foresight", "Scry 1.")
    private val tuckLook = tuck("Glimpse", "Look at the top two cards of your library. Put one of them into your hand and the other on the bottom of your library.")
    private val tuckExplore = tuck("Expedition", "Target creature you control explores.")
    private val tuckManifest = tuck("Guise", "Manifest the top card of your library.")
    private val tuckImpulse = tuck("Impulse", "Exile the top card of your library. You may play it this turn.")
    private val tuckReveal = tuck("Unveiling", "Reveal cards from the top of your library until you reveal a creature card. Put that card into your hand and the rest on the " +
        "bottom of your library in a random order.")

    /** Alice makes a Soldier token, [hand] also in her hand. */
    private fun Scenario.withToken(vararg hand: String) {
        alice.hand(muster, *hand)
        alice.castsWithoutCosts(muster)
        resolveAll()
        expect { alice.battlefield has token }
    }

    private fun Scenario.offered(): Set<String?> = decision<Decision.ChooseObjects>().options.map { state.objOrThrow(it).definition.faces.first().name }.toSet()

    // ---- 1. Tokens outside the battlefield aren't cards (CR 109.2a, 111.7, 111.8)

    // CR 701.22a, 109.2a: Alice scries the Bear under her token
    @Test
    fun aTokenOnTopIsNotScried() = scenario {
        alice.library(bear, ogre)
        withToken(tuckScry)
        alice.castsWithoutCosts(tuckScry, target = token)
        resolveAll()
        assertEquals(setOf<String?>(bear), offered())
        alice.chooses(bear)
        resolveAll()
        expect { alice.library.names shouldBe listOf(ogre, bear) }
    }

    // CR 109.2a: the top two cards are the Bear and the Ogre
    @Test
    fun aTokenOnTopIsNotLookedAt() = scenario {
        alice.library(bear, ogre, giant)
        withToken(tuckLook)
        alice.castsWithoutCosts(tuckLook, target = token)
        resolveAll()
        assertEquals(setOf<String?>(bear, ogre), offered())
        alice.chooses(ogre)
        resolveAll()
        expect {
            alice.hand has ogre
            alice.library.names shouldBe listOf(giant, bear)
        }
    }

    // CR 701.44a: the explorer reveals the land card under the token and gets no counter
    @Test
    fun aTokenOnTopIsNotExplored() = scenario {
        alice.battlefield(giant)
        alice.library("Forest", ogre)
        withToken(tuckExplore)
        alice.castsWithoutCosts(tuckExplore, targets = listOf(token, giant))
        resolveAll()
        expect {
            alice.hand has "Forest"
            giant.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
        }
    }

    // CR 701.40a, 111.8
    @Test
    fun aTokenOnTopIsNotManifested() = scenario {
        alice.library(ogre, bear)
        withToken(tuckManifest)
        alice.castsWithoutCosts(tuckManifest, target = token)
        resolveAll()
        expect {
            alice.battlefield.size shouldBe 1
            alice.library.names shouldBe listOf(bear)
        }
    }

    // CR 109.2a, 111.8: the card under it is exiled and may be played
    @Test
    fun aTokenOnTopIsNotExiledToPlay() = scenario {
        alice.library("Forest", bear)
        withToken(tuckImpulse)
        alice.castsWithoutCosts(tuckImpulse, target = token)
        resolveAll()
        expect {
            alice.exile.names shouldBe listOf("Forest")
            alice.library.names shouldBe listOf(bear)
        }
        alice.plays("Forest")
        expect { alice.battlefield has "Forest" }
    }

    // CR 109.2a: a creature token isn't the creature card looked for
    @Test
    fun aTokenOnTopIsNotTheCreatureCardRevealed() = scenario {
        alice.library(idol, ogre, bear)
        withToken(tuckReveal)
        alice.castsWithoutCosts(tuckReveal, target = token)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(ogre)
            alice.library.names shouldBe listOf(bear, idol)
        }
    }

    // CR 118.3, 109.2a: with only the token in hand there is no card to discard
    @Test
    fun aTokenInHandDoesNotPayADiscard() = scenario {
        val recall = Cards.invent("Emn Sweep Recall", "{1}{U}", "Sorcery", "Return target creature you control to its owner's hand. You may discard a card. If you do, draw two cards.")
        alice.library(bear, ogre)
        withToken(recall)
        alice.castsWithoutCosts(recall, target = token)
        resolveAll()
        assertNull(pending)
        expect { alice.hand.size shouldBe 0 }
    }

    // CR 109.2a: a hand with only a token holds no cards
    @Test
    fun aTokenInHandLeavesNoCardsInHand() = scenario {
        val empty = Cards.invent("Emn Sweep Empty Grasp", "{1}{U}", "Sorcery", "Return target creature you control to its owner's hand. If you have no cards in hand, draw a card.")
        alice.library(bear)
        withToken(empty)
        alice.castsWithoutCosts(empty, target = token)
        resolveAll()
        expect { alice.hand.names shouldBe listOf(bear) }
    }

    // CR 109.2a, 603.2: a token put into a graveyard is no creature card put there; the Bear is
    @Test
    fun aDyingTokenIsNoCardPutIntoAGraveyard() = scenario {
        val tomb = Cards.invent("Emn Sweep Tomb", "{1}{B}", "Enchantment", "Whenever a creature card is put into your graveyard from anywhere, you gain 1 life.")
        alice.battlefield(tomb, bear)
        withToken(doom, doom)
        alice.castsWithoutCosts(doom, target = token)
        resolveAll()
        expect { alice.life shouldBe 20 }
        alice.castsWithoutCosts(doom, target = bear)
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    // CR 109.2a, 603.4: nor for what was put there this turn
    @Test
    fun aDeadTokenIsNoCardPutIntoAGraveyardThisTurn() = scenario {
        val dusk = Cards.invent("Emn Sweep Dusk Rite", "{1}{B}", "Enchantment",
            "At the beginning of each end step, if a creature card was put into your graveyard from anywhere this turn, you gain 5 life.")
        alice.battlefield(dusk)
        withToken(doom)
        alice.castsWithoutCosts(doom, target = token)
        resolveAll()
        untilStep(TurnStep.End)
        resolveAll()
        expect { alice.life shouldBe 20 }
    }

    // ---- 2. One instruction of a cost is one event (CR 118.1, 608.2f)

    private val bell = Cards.invent("Emn Sweep Bell", "{1}", "Enchantment", "Whenever one or more creatures die, you gain 1 life.")
    private val tin = Cards.invent("Emn Sweep Tin Golem", "{2}", "Artifact Creature — Golem", "", "2/2")

    // CR 118.1, 603.2c: "sacrifice an artifact and a creature" sacrifices both at once, for an activation, a spell and as something resolves
    @Test
    fun anArtifactAndACreatureSacrificedForOneCostDieTogether() = scenario {
        val altar = Cards.invent("Emn Sweep Altar", "{1}", "Enchantment", "Sacrifice an artifact and a creature: Draw a card.")
        alice.battlefield(bell, tin, bear, altar)
        alice.library("Forest")
        alice.activates(altar, choosing = listOf(tin, bear))
        resolveAll()
        expect {
            alice.battlefield lacks bear
            alice.battlefield lacks tin
            alice.life shouldBe 21
        }
    }

    // CR 118.12, 603.2c
    @Test
    fun anArtifactAndACreatureSacrificedOnResolutionDieTogether() = scenario {
        val bargain = Cards.invent("Emn Sweep Bargain", "{1}", "Sorcery", "You may sacrifice an artifact and a creature. If you do, draw a card.")
        alice.battlefield(bell, tin, bear)
        alice.library("Forest")
        alice.hand(bargain)
        alice.castsWithoutCosts(bargain)
        resolveAll()
        playOut(tin, bear)
        expect {
            alice.hand has "Forest"
            alice.life shouldBe 21
        }
    }

    // ---- 3. A permanent's own ability transforms it once (CR 701.27g)

    private val lurker = "Emn Sweep Lurker"
    private val lurkerCard = Cards.inventFaces("Transform",
        face(lurker, "{2}{G}", "Creature — Human", "{1}: Transform this creature.", "2/2", null, null),
        face("Emn Sweep Prowler", null, "Creature — Horror", "", "5/5", null, null))
    private val plainLurker = "Emn Sweep Plain Lurker"
    private val plainLurkerCard = Cards.inventFaces("Transform",
        face(plainLurker, "{2}{G}", "Creature — Human", "", "2/2", null, null),
        face("Emn Sweep Plain Prowler", null, "Creature — Horror", "", "5/5", null, null))

    // CR 701.27g, 113.7a: an ability an Aura gives is the creature's own
    @Test
    fun anAbilityGivenToThePermanentTransformsItOnce() = scenario {
        val rune = Cards.invent("Emn Sweep Rune", "{G}", "Enchantment — Aura", "Enchant creature\nEnchanted creature has \"{1}: Transform this creature.\"")
        alice.battlefield("Forest", "Forest", "Forest", plainLurkerCard)
        alice.hand(rune)
        alice.casts(rune, target = plainLurker)
        resolveAll()
        alice.activates(plainLurker)
        alice.activates(plainLurker)
        resolveAll()
        assertEquals(1, state.objOrThrow(card(plainLurker)).face)
    }

    // CR 701.27g, 707.10: a copy of the ability resolves first; the original finds the creature transformed since
    @Test
    fun aCopiedAbilityAndTheOriginalTransformItOnce() = scenario {
        val echo = Cards.invent("Emn Sweep Echo", "{U}", "Instant", "Copy target activated or triggered ability you control. You may choose new targets for the copy.")
        alice.battlefield("Forest", lurkerCard)
        alice.hand(echo)
        alice.activates(lurker)
        val ability = state.stack.last()
        alice.castsWithoutCosts(echo)
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(TargetRef.Object(ability))))
        resolveAll()
        assertEquals(1, state.objOrThrow(card(lurker)).face)
    }

    // ---- 4. A copy of a spell that leaves the Stack ceases to exist (CR 707.10a)

    private val twin = Cards.invent("Emn Sweep Twin", "{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")

    /** Bob casts a Shock at Alice and copies it: the copy is the top of the Stack, Alice has priority. */
    private fun Scenario.bobsShockTwice(): TargetRef {
        bob.hand(shock, twin)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(shock, target = "alice")
        bob.castsWithoutCosts(twin, target = shock)
        allPass()
        may(false)
        val copy = TargetRef.Object(state.stack.last())
        bob.passes()
        return copy
    }

    private fun Scenario.answersTheCopy(spell: String) {
        val copy = bobsShockTwice()
        alice.casts(spell)
        answer(Answer.Targets(listOf(copy)))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            alice.life shouldBe 18
            bob.hand.size shouldBe 0
            bob.exile.size shouldBe 0
            bob.library.size shouldBe 0
            bob.graveyard has shock
        }
    }

    // CR 707.10a, 701.6a: countered "into its owner's hand instead", the copy is simply gone
    @Test
    fun aCopyCounteredIntoAHandCeasesToExist() = scenario {
        val remand = Cards.invent("Emn Sweep Remand", "{U}", "Instant",
            "Counter target spell. If that spell is countered this way, put it into its owner's hand instead of into that player's graveyard.")
        alice.battlefield("Island")
        alice.hand(remand)
        answersTheCopy(remand)
    }

    // CR 707.10a: put into a library
    @Test
    fun aCopyPutOnTheBottomOfALibraryCeasesToExist() = scenario {
        val sinking = Cards.invent("Emn Sweep Sinking", "{U}", "Instant", "Put target spell on the bottom of its owner's library.")
        alice.battlefield("Island")
        alice.hand(sinking)
        answersTheCopy(sinking)
    }

    // CR 118.3, 109.1, 707.10a: a copy of a spell is a spell its controller can exile for a cost
    @Test
    fun aCopyExiledForACostCeasesToExist() = scenario {
        val font = Cards.invent("Emn Sweep Font", "{1}", "Enchantment", "Exile an instant or sorcery spell you control: You gain 5 life.")
        alice.battlefield(font)
        alice.hand(shock, twin)
        alice.castsWithoutCosts(shock, target = "bob")
        alice.castsWithoutCosts(twin, target = shock)
        allPass()
        may(false)
        val copy = state.stack.last()
        alice.activates(font)
        (pending as? Decision.ChooseObjects)?.let { answer(Answer.Objects(listOf(copy))) }
        resolveAll()
        expect {
            alice.life shouldBe 25
            bob.life shouldBe 18
            alice.exile.size shouldBe 0
            alice.graveyard has shock
        }
    }

    // CR 118.12, 109.1: nor differently for a cost paid as something resolves, which may take the copy or the original
    @Test
    fun aCopyExiledForACostOnResolutionCeasesToExist() = scenario {
        val eater = Cards.invent("Emn Sweep Eater", "{1}", "Creature — Horror",
            "Flash\nWhen this creature enters, you may exile an instant or sorcery spell you control. If you do, you gain 5 life.", "1/1")
        alice.hand(shock, twin, eater)
        alice.castsWithoutCosts(shock, target = "bob")
        alice.castsWithoutCosts(twin, target = shock)
        allPass()
        may(false)
        val copy = state.stack.last()
        alice.castsWithoutCosts(eater)
        resolveAll()
        may(true)
        assertEquals(2, decision<Decision.ChooseObjects>().options.size)
        answer(Answer.Objects(listOf(copy)))
        resolveAll()
        expect {
            alice.life shouldBe 25
            bob.life shouldBe 18
            alice.exile.size shouldBe 0
            alice.graveyard has shock
        }
    }

    // ---- 5. What happened under whose control (CR 110.2, 603.4, 608.2h)

    private val borrow = Cards.invent("Emn Sweep Borrowing", "{2}{R}", "Instant", "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.")

    // CR 603.10a, 608.2h: Bob's Bear died under Alice's control
    @Test
    fun aBorrowedCreatureDiedUnderItsLastController() = scenario {
        val rite = Cards.invent("Emn Sweep Last Rite", "{1}{B}", "Enchantment", "At the beginning of each end step, if a creature died under your control this turn, you gain 3 life.")
        alice.battlefield(rite)
        bob.battlefield(rite, bear)
        alice.hand(borrow, doom)
        alice.castsWithoutCosts(borrow, target = bear)
        resolveAll()
        alice.castsWithoutCosts(doom, target = bear)
        resolveAll()
        untilStep(TurnStep.End)
        resolveAll()
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 20
        }
    }

    // CR 110.2, 608.2h: "for each creature that entered under your control this turn" counts by the controller then too
    @Test
    fun creaturesThatEnteredAreCountedForTheirControllerThen() = scenario {
        val census = Cards.invent("Emn Sweep Census", "{1}{W}", "Enchantment",
            "At the beginning of each end step, you gain 1 life for each creature that entered the battlefield under your control this turn.")
        alice.battlefield(census)
        bob.battlefield(census)
        bob.hand(borrow)
        withToken()
        alice.passes()
        bob.castsWithoutCosts(borrow, target = token)
        resolveAll()
        untilStep(TurnStep.End)
        resolveAll()
        expect {
            alice.life shouldBe 21
            bob.life shouldBe 20
        }
    }

    // ---- 6. A type is listed once (CR 205.1b)

    // CR 205.1b, 707.9: whatever adds it: static abilities or a copy's exception
    @Test
    fun aTypeAddedAgainIsListedOnce() = scenario {
        val plague = Cards.invent("Emn Sweep Plague", "{B}", "Enchantment", "Creatures you control are Zombies in addition to their other types.")
        val cast = Cards.invent("Emn Sweep Casting", "{B}", "Sorcery", "Create a token that's a copy of target creature, except it's an artifact in addition to its other types.")
        val ghoul = Cards.invent("Emn Sweep Ghoul", "{2}", "Artifact Creature — Zombie", "", "2/2")
        alice.battlefield(plague, plague, ghoul)
        alice.hand(cast)
        expect { ghoul.subtypes.map { it.name } shouldBe listOf("Zombie") }
        alice.castsWithoutCosts(cast, target = ghoul)
        resolveAll()
        state.battlefield.filter { state.objOrThrow(it).token }.also { assertEquals(1, it.size) }.forEach { id ->
            val seen = view()[id]!!.characteristics!!
            assertEquals(seen.types.distinct(), seen.types)
            assertEquals(seen.subtypes.distinct(), seen.subtypes)
        }
    }

    // ---- 7. What an opponent's spell can't cause isn't offered (CR 614.17b, 118.1)

    // CR 614.17b, 101.4: Carol, under her Archivist, isn't asked; Bob may
    @Test
    fun anOfferedDiscardThatCannotBeCausedIsNotAsked() = scenario(players = 3) {
        val keeper = Cards.invent("Emn Sweep Archivist", "{2}{U}", "Creature — Wizard",
            "Spells and abilities your opponents control can't cause you to discard cards or sacrifice permanents.", "2/3")
        val offer = Cards.invent("Emn Sweep Offer", "{1}{B}", "Sorcery", "Each opponent may discard a card. If they do, they draw a card.")
        alice.hand(offer)
        bob.hand(bear)
        bob.library(ogre)
        carol.battlefield(keeper)
        carol.hand(bear)
        carol.library(ogre)
        alice.castsWithoutCosts(offer)
        resolveAll()
        may(true)
        if (pending is Decision.ChooseObjects) bob.chooses(bear)
        resolveAll()
        assertNull(pending)
        expect {
            bob.hand.names shouldBe listOf(ogre)
            carol.hand.names shouldBe listOf(bear)
        }
    }

    // ---- 8. Nothing to choose, nothing asked (STK-241)

    // CR 107.3b, 609.3 (owner, 2026-12-24): for X = 0 a search and a hand offer nothing either
    @Test
    fun upToZeroIsNotAskedByAnyEffect() {
        val spells = listOf(
            Cards.invent("Emn Sweep Survey", "{X}{G}", "Sorcery", "Search your library for up to X land cards, reveal them, put them into your hand, then shuffle."),
            Cards.invent("Emn Sweep Parade", "{X}{G}", "Sorcery", "You may put up to X creature cards from your hand onto the battlefield."))
        for (spell in spells) scenario {
            alice.battlefield("Forest", "Forest")
            alice.library("Forest", bear)
            alice.graveyard(ogre)
            alice.hand(spell, giant)
            alice.castsWithoutCosts(spell, x = 0)
            resolveAll()
            assertNull(pending, spell)
            assertTrue(state.stack.isEmpty(), spell)
        }
    }

    // ---- 9. "It" is the object the trigger or the sentence before names (CR 603.2, 608.2c)

    // CR 603.10a, 608.2h: the Giant's power, not the Reaper's
    @Test
    fun itsPowerIsTheSacrificedCreatures() = scenario {
        val reaper = Cards.invent("Emn Sweep Reaper", "{B}", "Creature — Zombie",
            "{0}, Sacrifice another creature: Draw a card.\nWhenever you sacrifice another creature, each opponent loses life equal to its power.", "1/1")
        val hulk = Cards.invent("Emn Sweep Hulk", "{3}{G}", "Creature — Ox", "", "4/4")
        alice.battlefield(reaper, hulk)
        alice.library("Forest")
        alice.activates(reaper, choosing = listOf(hulk))
        resolveAll()
        expect { bob.life shouldBe 16 }
    }

    // CR 603.10a, 608.2h: the creature that died had flying; the Mourner never has
    @Test
    fun ifItHasFlyingAsksTheCreatureThatDied() = scenario {
        val mourner = Cards.invent("Emn Sweep Mourner", "{B}", "Creature — Human", "Whenever another creature you control dies, you gain 2 life if it has flying.", "1/1")
        val bird = Cards.invent("Emn Sweep Bird", "{W}", "Creature — Bird", "Flying", "1/1")
        alice.battlefield(mourner, bird, bear)
        alice.hand(doom, doom)
        alice.castsWithoutCosts(doom, target = bear)
        resolveAll()
        expect { alice.life shouldBe 20 }
        alice.castsWithoutCosts(doom, target = bird)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 603.4: a creature that was cast and one that wasn't, whatever the Greeter was
    @Test
    fun ifItWasntCastAsksTheCreatureThatEntered() = scenario {
        val greeter = Cards.invent("Emn Sweep Greeter", "{W}", "Creature — Human", "Whenever another creature you control enters, if it wasn't cast, you gain 2 life.", "1/1")
        alice.battlefield(greeter)
        withToken(bear)
        expect { alice.life shouldBe 22 }
        alice.castsWithoutCosts(bear)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 608.2c, 702.33d: the target's kicker, on the battlefield, as it was exiled and as a spell countered; the spell itself has none
    @Test
    fun ifItWasKickedAsksTheTarget() = scenario {
        val herald = Cards.invent("Emn Sweep Kicked Herald", "{W}", "Creature — Human", "Kicker {2}", "1/1")
        val rouse = Cards.invent("Emn Sweep Rouse", "{U}", "Instant", "Untap target creature. If it was kicked, you gain 2 life.")
        val banish = Cards.invent("Emn Sweep Banishing", "{W}", "Instant", "Exile target creature. If it was kicked, you gain 2 life.")
        val rebuff = Cards.invent("Emn Sweep Rebuff", "{U}", "Instant", "Counter target creature spell. If it was kicked, you gain 2 life.")
        alice.battlefield(bear)
        alice.hand(herald, herald, rouse, rouse, banish, rebuff)
        fun gains(life: Int, spell: String, target: String) {
            alice.castsWithoutCosts(spell, target = target)
            resolve()
            expect { alice.life shouldBe life }
        }
        alice.castsWithoutCosts(herald, kicked = 1)
        resolveAll()
        gains(20, rouse, bear)
        gains(22, rouse, herald)
        gains(24, banish, herald)
        alice.castsWithoutCosts(herald, kicked = 1)
        gains(26, rebuff, herald)
    }

    // ---- 10. Several replacements of where a discarded card goes, one after another (CR 616.1, 616.1f)

    private val college = Cards.invent("Emn Sweep College", null, "Land",
        "If a spell or ability an opponent controls causes you to discard a card, you may reveal that card and put it on top of your library instead of putting it anywhere else.")
    private val salute = Cards.invent("Emn Sweep Salute", "{4}{R}", "Sorcery", "You gain 4 life.\nMadness {R}")
    private val colossus = Cards.invent("Emn Sweep Colossus", "{2}{G}{G}", "Creature — Beast",
        "If a spell or ability an opponent controls causes you to discard this card, put it onto the battlefield instead of putting it into your graveyard.", "4/4")
    private val veil = Cards.invent("Emn Sweep Veil", "{1}{W}", "Enchantment", "If a card or token would be put into a graveyard from anywhere, exile it instead.")
    private val leyline = Cards.invent("Emn Sweep Leyline", "{2}{B}{B}", "Enchantment", "If a card would be put into an opponent's graveyard from anywhere, exile it instead.")
    private val voidline = Cards.invent("Emn Sweep Voidline", "{2}{B}", "Enchantment",
        "If a card would be put into an opponent's graveyard from anywhere, instead exile it with a void counter on it.")
    private val warden = Cards.invent("Emn Sweep Gatewarden", "{1}{W}", "Creature — Human", "If a nontoken creature would enter and it wasn't cast, exile it instead.", "2/2")
    private val sentry = Cards.invent("Emn Sweep Sentry", "{1}{W}", "Creature — Human", "Creatures your opponents control enter tapped.", "2/2")
    private val gorger = Cards.invent("Emn Sweep Gorger", "{R}", "Creature — Vampire",
        "Each Vampire creature card you own that isn't on the battlefield has madness. The madness cost is equal to its mana cost.", "2/1")
    private val fledgling = Cards.invent("Emn Sweep Fledgling", "{B}", "Creature — Vampire", "Madness {2}", "1/1")
    private val ditch = Cards.invent("Emn Sweep Ditching", "{B}", "Sorcery", "Target player discards two cards.")
    private val ditchAll = Cards.invent("Emn Sweep Shared Ditching", "{B}", "Sorcery", "Each player discards a card.")

    private fun Scenario.bobDiscards(vararg cards: String) {
        bob.hand(*cards)
        bob.library(giant)
        alice.hand(ditch)
        alice.castsWithoutCosts(ditch, target = "bob")
        resolve()
    }

    /** Bob, whose card it is, is offered exactly the replacements of [sources] and applies that of [first] (CR 616.1). */
    private fun Scenario.applies(first: String, vararg others: String) {
        val open = decision<Decision.ChooseReplacement>()
        assertEquals(bob.id, open.player)
        fun name(o: arcanum.engine.state.ObjectId?) = o?.let { nameOf(state.objOrThrow(it)) }
        assertEquals((others.toList() + first).sorted(), open.options.map { name(it.source)!! }.sorted())
        answer(Answer.Replacement(open.options.first { name(it.source) == first }.index))
    }

    // CR 616.1f: exiled by the Veil, only the College still applies ("instead of putting it anywhere else"); madness doesn't
    @Test
    fun theTopOfTheLibraryAfterAnExile() = scenario(players = 3) {
        carol.battlefield(veil)
        bob.battlefield(college)
        bobDiscards(salute)
        applies(veil, college, salute)
        may(true)
        expect {
            bob.library.names shouldBe listOf(salute, giant)
            bob.exile.isEmpty()
        }
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
    }

    // CR 616.1f, 702.35a: the College declined, the choice among the others is still Bob's
    @Test
    fun theOthersAreStillAChoiceOnceOneIsDeclined() = scenario(players = 3) {
        carol.battlefield(veil)
        bob.battlefield(college)
        bobDiscards(salute)
        applies(college, salute, veil)
        may(false)
        applies(salute, veil)
        expect { bob.exile has salute }
        assertEquals(1, state.stack.size)
    }

    // CR 616.1f: put onto the battlefield, the card's entering is replaced in its turn: exiled by the Gatewarden, and tapped
    @Test
    fun aDiscardedCreatureEnteringIsReplacedAgain() {
        scenario(players = 3) {
            carol.battlefield(warden)
            alice.battlefield(veil)
            bobDiscards(colossus)
            applies(colossus, veil)
            expect {
                bob.exile has colossus
                bob.battlefield lacks colossus
            }
            assertNull(pending)
        }
        scenario(players = 3) {
            carol.battlefield(sentry)
            bobDiscards(colossus)
            expect {
                bob.battlefield has colossus
                assertTrue(state.objOrThrow(card(colossus).id).tapped)
            }
        }
    }

    // CR 616.1f: on its way to the battlefield, the College may still put it on top of the library; neither exile nor the graveyard then
    @Test
    fun aDiscardedCreatureOnItsWayToTheBattlefieldGoesOnTop() = scenario(players = 3) {
        carol.battlefield(warden)
        bob.battlefield(college)
        bobDiscards(colossus)
        applies(colossus, college)
        applies(college, warden)
        may(true)
        expect {
            bob.library.names shouldBe listOf(colossus, giant)
            bob.exile.isEmpty()
        }
    }

    // CR 616.1: two cards discarded at once: each has its own replacements and its own choice
    @Test
    fun eachOfTwoDiscardedCardsHasItsOwnChain() = scenario(players = 3) {
        carol.battlefield(veil)
        bobDiscards(salute, colossus)
        repeat(2) {
            val own = decision<Decision.ChooseReplacement>().options.map { nameOf(state.objOrThrow(it.source!!)) }
            if (salute in own) applies(veil, salute) else applies(colossus, veil)
        }
        expect {
            bob.exile.names shouldBe listOf(salute)
            bob.battlefield has colossus
        }
        assertTrue(state.stack.isEmpty())
    }

    // CR 616.1f: one of two effects that exile it differently: Bob chooses, the other has nothing left to replace; Alice's own card goes to her graveyard,
    // Carol's madness card is hers to choose for
    @Test
    fun oneOfTwoExilesIsChosenByEachDiscardingPlayer() = scenario(players = 3) {
        alice.battlefield(leyline, voidline)
        alice.hand(ditchAll, ogre)
        bob.hand(bear)
        carol.hand(idol)
        alice.castsWithoutCosts(ditchAll)
        resolve()
        val asked = mutableListOf<arcanum.engine.state.PlayerId>()
        while (pending is Decision.ChooseReplacement) {
            val open = decision<Decision.ChooseReplacement>()
            asked += open.player
            assertEquals(2, open.options.size)
            val name = if (open.player == bob.id) voidline else leyline
            answer(Answer.Replacement(open.options.first { nameOf(state.objOrThrow(it.source!!)) == name }.index))
        }
        assertEquals(listOf(bob.id, carol.id), asked)
        expect {
            alice.graveyard has ogre
            bob.exile has bear
            carol.exile has idol
        }
        assertEquals(listOf(1, 0), listOf(bear, idol).map { state.objOrThrow(card(it)).counters.sumOf { c -> c.count } })
    }

    // CR 702.35a, 616.1f: with madness twice, printed and given, one of them exiles the card and the other no longer applies: one trigger, its own cost
    @Test
    fun oneOfTwoMadnessAbilitiesApplies() = scenario(players = 3) {
        bob.battlefield(gorger, "Swamp")
        bobDiscards(fledgling)
        val open = decision<Decision.ChooseReplacement>()
        assertEquals(2, open.options.size)
        answer(Answer.Replacement(open.options.first().index))
        expect { bob.exile has fledgling }
        assertNull(pending)
        assertEquals(1, state.stack.size)
    }

    // ---- 11. One ability's triggers about identical tokens, whatever the event (STK-185, CR 603.3b)

    private val pair = Cards.invent("Emn Sweep Pair", "{1}{W}", "Sorcery", "Create two 1/1 white Soldier creature tokens.")
    private val tapBoth = Cards.invent("Emn Sweep Tap Both", "{U}", "Instant", "Tap two target creatures.")
    private val untapAll = Cards.invent("Emn Sweep Rally", "{U}", "Instant", "Untap all creatures you control.")
    private val bounceAll = Cards.invent("Emn Sweep Tides", "{U}", "Sorcery", "Return all creatures to their owners' hands.")
    private val wrath = Cards.invent("Emn Sweep Wrath", "{W}", "Sorcery", "Destroy all creatures.")
    private val pinged = Cards.invent("Emn Sweep Embers", "{R}", "Sorcery", "Emn Sweep Embers deals 1 damage to each creature.")
    private val edict = Cards.invent("Emn Sweep Edict", "{B}", "Sorcery", "Target player sacrifices two creatures of their choice.")

    private val Scenario.tokens get() = state.battlefield.filter { state.objOrThrow(it).token }

    /** Alice's enchantment with [text] and two Soldier tokens, [hand] in her hand. */
    private fun Scenario.twoTokensUnder(name: String, text: String, vararg hand: String) {
        alice.hand(*hand)
        players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }
        alice.hand(pair)
        alice.battlefield(Cards.invent("Emn Sweep $name", "{1}{W}", "Enchantment", text))
        makesTwo(alice)
        resolveAll()
    }

    private fun Scenario.makesTwo(player: arcanum.engine.scenario.ScenarioPlayer) {
        player.castsWithoutCosts(pair)
        resolve()
    }

    private fun Scenario.casts(spell: String, targets: List<TargetRef> = emptyList()) {
        if (targets.isEmpty()) alice.castsWithoutCosts(spell) else { perform(arcanum.engine.input.Input.Cast(alice.id, card(spell))); answer(Answer.Targets(targets)) }
    }

    private fun Scenario.notOrdered(count: Int = 2) {
        assertNull(pending)
        assertEquals(count, state.stack.size)
    }

    private fun Scenario.ordered(count: Int = 2) = assertEquals(count, decision<Decision.OrderTriggers>().triggers.size)

    private fun Scenario.attack(vararg defenders: arcanum.engine.state.PlayerId) {
        advanceTo(TurnStep.DeclareAttackers, turn = players.size + 1)
        perform(arcanum.engine.input.Input.DeclareAttackers(alice.id, tokens.zip(defenders).map { (t, p) -> arcanum.engine.input.Attack(t, TargetRef.Player(p)) }))
    }

    @Test
    fun tokensSacrificedTogetherAreNotOrdered() = scenario {
        twoTokensUnder("Blood Altar", "Whenever you sacrifice a creature, you gain life equal to its power.", edict)
        alice.castsWithoutCosts(edict, target = "alice")
        resolve()
        notOrdered()
    }

    @Test
    fun tokensThatLeaveTogetherAreNotOrdered() = scenario {
        twoTokensUnder("Farewell", "Whenever a creature you control leaves the battlefield, you gain life equal to its toughness.", bounceAll)
        casts(bounceAll)
        resolve()
        notOrdered()
    }

    @Test
    fun tokensTappedAndUntappedTogetherAreNotOrdered() = scenario(players = 3) {
        twoTokensUnder("Drill", "Whenever a creature you control becomes tapped, put a +1/+1 counter on it.\nWhenever a creature you control becomes untapped, put a +1/+1 counter on it.",
            untapAll)
        attack(bob.id, carol.id)
        notOrdered()
        resolveAll()
        casts(untapAll)
        resolve()
        notOrdered()
        resolveAll()
        tokens.forEach { assertEquals(2, state.objOrThrow(it).counters.sumOf { c -> c.count }) }
    }

    @Test
    fun tokensDealtDamageTogetherAreNotOrdered() = scenario {
        twoTokensUnder("Grudge", "Whenever a creature you control is dealt damage, you gain that much life.", pinged)
        casts(pinged)
        resolve()
        notOrdered()
    }

    // CR 603.3b: "that player" is one player or two
    @Test
    fun tokensDamagingPlayersAreOrderedWhenThePlayersDiffer() {
        val text = "Whenever a creature you control deals combat damage to a player, that player loses 1 life."
        scenario(players = 3) {
            twoTokensUnder("Toll", text)
            attack(carol.id, carol.id)
            untilStep(TurnStep.CombatDamage)
            notOrdered()
            resolveAll()
            expect { carol.life shouldBe 16 }
        }
        scenario(players = 3) {
            twoTokensUnder("Toll", text)
            attack(bob.id, carol.id)
            untilStep(TurnStep.CombatDamage)
            ordered()
        }
    }

    // CR 603.3b: alike but for who controls them: "its controller" is another player
    @Test
    fun tokensOfTwoPlayersAreOrdered() {
        scenario(players = 3) {
            players.forEach { it.library("Island") }
            alice.battlefield(Cards.invent("Emn Sweep Requiem", "{1}{B}", "Enchantment", "Whenever a creature dies, its controller loses 1 life."))
            alice.hand(muster, wrath)
            bob.hand(muster)
            alice.castsWithoutCosts(muster)
            resolve()
            bob.castsWithoutCosts(muster)
            resolve()
            alice.castsWithoutCosts(wrath)
            resolve()
            ordered()
        }
    }

    /** "Whenever a creature you control dies, you gain 2 life if [it did this] this turn.", written in the model: the parser doesn't read these yet. */
    private fun memorial(name: String, did: ObjectFilter) = Cards.define("Emn Sweep $name", CardDefinition(Layout.Normal, listOf(FaceDefinition(
        "Emn Sweep $name", ManaCost.parse("{1}{W}"), types = listOf(CardType.Enchantment),
        abilities = listOf(Ability.Triggered(
            Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Creature), ObjectFilter.ControlledBy(PlayerFilter.You))),
                from = Zone.Battlefield, to = Zone.Graveyard))),
            Instructions(steps = listOf(Step.If(Condition.ObjectMatches(Objects.EventObject(EventRole.Before), did),
                listOf(Step.Do(Effect.GainLife(Players.You, Value.Fixed(2))))))),
        )),
    ))))
    private val attacked = memorial("Memorial", ObjectFilter.ThisTurn(EventPattern.Attack(ObjectFilter.Any)))
    private val entered = memorial("Cradle", ObjectFilter.ThisTurn(EventPattern.ZoneChange(ObjectFilter.Any, to = Zone.Battlefield), EventRole.After))

    // 0/1 tokens of one maker: those that attacked dealt no damage, and nothing else about them tells them apart
    private val pen = Cards.invent("Emn Sweep Goat Pen", "{2}", "Artifact", "{T}: Create two 0/1 white Goat creature tokens.")

    // CR 603.3b, 608.2h: what each did this turn isn't in its characteristics: when only one of them attacked, only one trigger gives life
    @Test
    fun tokensOfWhichOneAttackedAreOrdered() {
        for (attackers in 1..2) scenario {
            players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }
            alice.battlefield(attacked, pen)
            alice.hand(untapAll, wrath)
            alice.activates(pen)
            resolveAll()
            attack(*Array(attackers) { bob.id })
            advanceTo(TurnStep.PostcombatMain)
            casts(untapAll)
            resolve()
            casts(wrath)
            resolve()
            if (attackers == 1) ordered() else notOrdered()
            resolveAll()
            expect { alice.life shouldBe 20 + 2 * attackers }
        }
    }

    // CR 603.3b: nor is when it entered
    @Test
    fun tokensThatEnteredOnOtherTurnsAreOrdered() = scenario {
        players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }
        alice.battlefield(entered, pen)
        alice.hand(wrath)
        alice.activates(pen)
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.activates(pen)
        resolveAll()
        casts(wrath)
        resolve()
        ordered(4)
        resolveAll()
        expect { alice.life shouldBe 24 }
    }

    // CR 115.1, 603.3b: both targets of one spell
    @Test
    fun tokensTargetedTogetherAreNotOrdered() = scenario {
        alice.battlefield("Island")
        twoTokensUnder("Aegis", "Whenever a creature you control becomes the target of a spell, put a +1/+1 counter on it.", tapBoth)
        casts(tapBoth, tokens.map { TargetRef.Object(it) })
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        notOrdered(3)
    }

    // CR 509.3c, 603.3b: one blocker each; what blocks them isn't read
    @Test
    fun tokensBlockedTogetherAreNotOrdered() = scenario {
        bob.battlefield(bear, ogre)
        twoTokensUnder("Phalanx", "Whenever a creature you control becomes blocked, it gets +1/+1 until end of turn.")
        attack(bob.id, bob.id)
        advanceTo(TurnStep.DeclareBlockers)
        perform(arcanum.engine.input.Input.DeclareBlockers(bob.id, tokens.zip(listOf(card(bear), card(ogre))).map { (t, b) -> arcanum.engine.input.Block(b, t) }))
        notOrdered()
    }
}
