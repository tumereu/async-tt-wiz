package arcanum.engine.sets.grn

import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** GRN chunk 01, played: surveil (CR 701.25a) before a choice made as the spell resolves, a cast from the graveyard of the chosen card, the
 * greatest-mana-value return of each opponent, a "When you do" after a surveil. The cards are invented, with the real card's oracle text. */
class GrnChunk01SurveilScenariosTest {
    private val unearthingScattering = Cards.inventFaces("Split",
        face("Unearthing", "{1}{U/B}", "Sorcery",
            "Surveil 2, then draw a card. (To surveil 2, look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)",
            null, null, null),
        face("Scattering", "{3}{U}{B}", "Instant",
            "Each opponent returns a nonland permanent they control with the greatest mana value among permanents they control to its owner's hand, then discards a card.",
            null, null, null))
    private val plotworkMixwork = Cards.inventFaces("Split",
        face("Plotwork", "{2}{U/B}{U/B}", "Sorcery", "Gain control of target creature with power 2 or less.", null, null, null),
        face("Mixwork", "{3}{U}{B}", "Sorcery", "Surveil 3, then return a creature card from your graveyard to the battlefield.", null, null, null))
    private val outline = Cards.invent("Operation Outline", "{U}{U}", "Instant",
        "Surveil 2, then choose an instant or sorcery card in your graveyard. You may cast it this turn. If that spell would be put into your graveyard, exile it instead. (To surveil 2, look at the top two cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)")
    private val devourer = Cards.invent("Slumber Devourer", "{4}{U}{U}", "Creature — Nightmare Sphinx", """
        Flash
        Flying
        When this creature enters, surveil 4. When you do, you may return target nonland permanent an opponent controls to its owner's hand. (To surveil 4, look at the top four cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
    """, "4/3")
    private val ridgeback = Cards.invent("Ridgeback Lumberer", "{2}{G}", "Creature — Beast", "", "3/3")
    private val skipper = Cards.invent("Pond Skipper", "{G}", "Creature — Frog", "", "1/1")
    private val briar = Cards.invent("Briar Stalker", "{1}{G}{G}", "Creature — Elf Warrior", "", "3/2")
    private val prowler = Cards.invent("Alley Prowler", "{1}{B}", "Creature — Human Rogue", "", "2/1")
    private val scrounger = Cards.invent("Gutter Scrounger", "{1}{R}", "Creature — Goblin", "", "2/2")
    private val sentry = Cards.invent("Bridge Sentry", "{3}{W}", "Creature — Human Soldier", "", "3/4")
    private val reverie = Cards.invent("Studied Reverie", "{1}{U}", "Sorcery", "Draw two cards.")
    private val glimpse = Cards.invent("Tidal Glimpse", "{U}", "Instant", "Draw a card.")
    private val creeper = Cards.invent("Barrow Creeper", "{3}{B}{B}", "Creature — Zombie", "", "5/5")

    // CR 608.2e, 101.4: each opponent chooses in turn order (bob between his two 3-mana creatures, then carol between her two 2-mana ones),
    // all return at once, then each discards, a returned card among the cards they may discard; "among permanents they control" is each
    // opponent's own (alice's 4-mana creature doesn't count) and alice, no opponent, keeps hers
    @Test
    fun scatteringReturnsEachOpponentsGreatestThenEachDiscards() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Swamp", "Swamp", sentry)
        bob.battlefield("Forest", ridgeback, briar, skipper)
        bob.hand("Mountain")
        carol.battlefield("Swamp", prowler, scrounger)
        alice.hand(unearthingScattering)
        alice.casts(unearthingScattering, way = CastWay(face = 1))
        resolve()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        assertEquals(setOf(card(ridgeback), card(briar)), decision<Decision.ChooseObjects>().options.toSet())
        bob.chooses(ridgeback)
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(prowler)
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses("Mountain")
        resolveAll()
        expect {
            bob.hand has ridgeback
            bob.graveyard has "Mountain"
            bob.battlefield has briar
            bob.battlefield has skipper
            carol.graveyard has prowler
            carol.battlefield has scrounger
            carol.hand.isEmpty()
            alice.battlefield has sentry
            alice.graveyard has unearthingScattering
        }
    }

    // CR 608.2d: the creature card is chosen as Mixwork resolves, after the surveil put it into the graveyard
    @Test
    fun mixworkReturnsACreatureTheSurveilPutIntoTheGraveyard() = scenario {
        alice.battlefield("Island", "Island", "Island", "Swamp", "Swamp")
        alice.hand(plotworkMixwork)
        alice.library(creeper, "Plains", "Plains")
        alice.casts(plotworkMixwork, way = CastWay(face = 1))
        resolve()
        alice.chooses(creeper)
        playOut(creeper)
        expect {
            alice.battlefield has creeper
            alice.graveyard has plotworkMixwork
            alice.library.size shouldBe 2
        }
    }

    // CR 608.2d: the card is chosen after the surveil; CR 601.2a: the permission is to cast it from the graveyard, where it was chosen (a
    // sorcery at sorcery timing, its costs paid); CR 614.1a: the spell cast this way is exiled instead of put into the graveyard; the card
    // not chosen gets no permission
    @Test
    fun operationOutlineCastsTheChosenCardFromTheGraveyardThenExilesIt() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(outline)
        alice.graveyard(glimpse)
        alice.library(reverie, "Plains", "Plains", "Plains")
        alice.casts(outline, paying = listOf("Island", "Island#1"))
        resolve()
        alice.chooses(reverie)
        alice.chooses(reverie)
        resolveAll()
        val casts = Engine.options(state, alice.id).filterIsInstance<Input.Cast>()
        assertTrue(casts.none { it.card == card(glimpse) })
        alice.casts(reverie, way = permitted(reverie))
        resolveAll()
        expect {
            alice.exile has reverie
            alice.graveyard lacks reverie
            alice.graveyard has glimpse
            alice.hand.size shouldBe 2
        }
    }

    // CR 603.12: "When you do" triggers after the surveil, its target chosen then: a nonland permanent of either opponent, never alice's own
    @Test
    fun slumberDevourerReturnsAnOpponentsPermanentAfterSurveilling() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", sentry)
        bob.battlefield("Forest", ridgeback)
        carol.battlefield("Swamp", scrounger)
        alice.hand(devourer)
        alice.library("Plains")
        alice.casts(devourer)
        while (pending !is Decision.Targets && state.stack.isNotEmpty()) if (pending is Decision.ChooseObjects) alice.chooses() else resolve()
        val options = decision<Decision.Targets>().options
        assertEquals(setOf(target(ridgeback), target(scrounger)), options.toSet())
        playOut(scrounger)
        expect {
            carol.hand has scrounger
            bob.battlefield has ridgeback
            alice.battlefield has sentry
            alice.library.size shouldBe 1
        }
    }

    // CR 701.25d: surveilling with an empty library is still surveilling, so the reflexive ability triggers (CR 603.12)
    @Test
    fun slumberDevourerReturnsEvenWithAnEmptyLibrary() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island")
        bob.battlefield(ridgeback)
        alice.hand(devourer)
        alice.casts(devourer)
        playOut(ridgeback)
        expect {
            bob.hand has ridgeback
            alice.battlefield has devourer
        }
    }
}
