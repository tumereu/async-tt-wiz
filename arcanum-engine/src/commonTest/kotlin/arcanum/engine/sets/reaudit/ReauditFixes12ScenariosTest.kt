package arcanum.engine.sets.reaudit

import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.api.TurnStep
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Re-audit fixes, batch 12 (push 2026-12-22), played: the follow-up of batch 02's Glamdring fix. "Cast a(n) [kind] spell with mana
 * value …" is about the spell, so a card is cast by such an effect as one of the faces or halves that would make that spell, each
 * judged with the characteristics it has on the Stack (CR 601.3e, 709.3a, 712.8c, 716.3a). The cards are invented, with the real cards'
 * oracle text.
 */
class ReauditFixes12ScenariosTest {
    private val lorewing = Cards.invent("Lorewing Ancient", "{5}{R}{W}", "Legendary Creature — Elder Dragon", """
        Flying, vigilance, haste
        Whenever Lorewing Ancient attacks, look at the top seven cards of your library. You may cast an instant or sorcery spell with mana value less than or equal to Lorewing Ancient's power from among them without paying its mana cost. Put the rest on the bottom of your library in a random order.
    """, "5/5")
    private val brute = Cards.inventFaces("Adventure",
        face("Thornwood Brute R12", "{5}{G}", "Creature — Giant", "", "6/6", null, null),
        face("Bountiful Errand R12", "{1}{G}", "Sorcery — Adventure", "You gain 3 life.", null, null, null))
    private val smash = Cards.invent("Smash the Relic R12", "{1}{R}", "Instant", "Destroy target artifact.")
    private val cataclysm = Cards.invent("Summon Cataclysm", "{1}{R}{R}{R}{R}", "Instant", """
        You may cast up to two instant and/or sorcery spells with total mana value 6 or less from your graveyard and/or hand without paying their mana costs. If those spells would be put into your graveyard, exile them instead. Exile Summon Cataclysm.
    """)
    private val trickle = Cards.inventFaces("Split",
        face("Trickle R12", "{U}", "Instant", "Draw a card.", null, null, null),
        face("Torrent R12", "{3}{U}", "Instant", "Draw three cards.", null, null, null))
    private val thought = Cards.invent("Kindled Thought", "{1}{U}", "Sorcery", "Draw two cards.")
    private val fangwarden = Cards.invent("Fangwarden of Kotar", "{1}{B}{G}{U}", "Legendary Creature — Zombie Warrior", """
        Indestructible
        Whenever Fangwarden of Kotar deals combat damage to a player, exile the top X cards of their library, where X is the amount of damage dealt. You may cast any number of spells with mana value X or less from among them without paying their mana costs.
    """, "2/1")
    private val pilferer = Cards.invent("Thimblefoot Pilferer", "{1}{U}", "Legendary Creature — Halfling Rogue", """
        Spells you cast from anywhere other than your hand cost {1} less to cast.
        Whenever Thimblefoot Pilferer attacks, you may cast an artifact, instant, or sorcery spell from your graveyard. If an instant or sorcery spell cast this way would be put into your graveyard, exile it instead.
    """, "2/2")
    private val tinkerer = Cards.inventFaces("Adventure",
        face("Brookside Tinkerer", "{2}{U}", "Creature — Human Artificer", "", "2/2", null, null),
        face("Errand of Mercy", "{1}{U}", "Instant — Adventure", "Draw a card.", null, null, null))
    private val seat = Cards.invent("Scrapforge Seat", null, "Artifact Land", "{T}: Add {U}.")

    // Velomachus Lorehold: "an instant or sorcery spell with mana value less than or equal to [its] power" is the spell: a creature card
    // is cast as its sorcery Adventure (CR 601.3e, 716.3a); the rest, the cards looked at still in the library, go to the bottom, below the
    // card that wasn't looked at (CR 400.7)
    @Test
    fun lookedAtCreatureCardsAdventureIsCastAndTheRestGoToTheBottom() = scenario {
        alice.battlefield(lorewing)
        alice.library(brute, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Mountain")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lorewing)
        playOut(brute)
        expect {
            alice.life shouldBe 23
            alice.exile has brute
            alice.library.size shouldBe 7
            alice.library.names.first() shouldBe "Mountain"
        }
    }

    // Velomachus Lorehold: a card chosen that can't be cast (no legal target, CR 601.2c) stays in the library, one of the rest, and goes to
    // the bottom with them
    @Test
    fun aChosenCardNotCastIsOneOfTheRest() = scenario {
        alice.battlefield(lorewing)
        alice.library(smash, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Mountain")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(lorewing)
        playOut(smash)
        expect {
            alice.library.size shouldBe 8
            alice.library.names.first() shouldBe "Mountain"
        }
    }

    // Invoke Calamity: "with total mana value 6 or less" adds up the spells cast: a split card's half counts its own mana value (CR 709.3a,
    // 202.3d), not both halves', so Torrent (4) and a sorcery (2) are cast, one at a time, each within what is left (CR 608.2g)
    @Test
    fun totalManaValueCountsTheHalfCast() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(cataclysm, trickle)
        alice.graveyard(thought)
        alice.library("Island", "Island", "Island", "Island", "Island", "Island")
        alice.casts(cataclysm)
        playOut(trickle, thought, options = listOf("Torrent R12"))
        expect {
            alice.hand.size shouldBe 5
            alice.exile has trickle
            alice.exile has thought
            alice.exile has cataclysm
        }
    }

    // Kotis, the Fangkeeper: "any number of spells with mana value X or less" judges each spell: the creature card's Adventure (mana value 2)
    // is cast from among the cards of the player dealt damage, beside a sorcery (CR 601.3e, 716.3a, 608.2g)
    @Test
    fun anyNumberOfSpellsEachJudgedAsTheSpellCast() = scenario(players = 3) {
        alice.battlefield(fangwarden)
        alice.library("Island", "Island", "Island", "Island", "Island")
        bob.library(brute, thought, "Forest")
        hits(fangwarden, picks = listOf(brute, thought))
        expect {
            bob.life shouldBe 18
            alice.life shouldBe 23
            alice.hand.size shouldBe 2
            bob.exile has brute
            bob.graveyard has thought
            bob.library.size shouldBe 1
        }
    }

    // Bilbo, Thief in the Night: "an artifact, instant, or sorcery spell from your graveyard" offers the creature card whose Adventure is an
    // instant (CR 601.3e, 716.3a), and not an artifact land, which is played, never cast (CR 305.9); the spell is paid for
    @Test
    fun graveyardCastOffersTheAdventureNotTheArtifactLand() = scenario {
        alice.battlefield(pilferer, "Island")
        alice.graveyard(seat, tinkerer)
        alice.library("Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(pilferer)
        allPass()
        assertEquals(listOf(card(tinkerer)), decision<Decision.ChooseObjects>().options)
        playOut(tinkerer)
        // CR 616.1e, 716.3d (frf fixes): "exile it instead" and the Adventure's own exile both replace its going to the graveyard: its controller chooses
        val where = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, where.player)
        answer(arcanum.engine.decision.Answer.Replacement(where.options.single { it.text == "Exile it. You may cast it later from exile." }.index))
        playOut()
        expect {
            alice.hand.size shouldBe 1
            alice.exile has tinkerer
            alice.graveyard has seat
        }
    }
}
