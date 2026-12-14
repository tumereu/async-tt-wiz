package arcanum.engine.sets.znr

import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.fin.choose
import kotlin.test.Test

/**
 * The ZNR cards of chunk 12 that give the engine something new, in three players where opponents matter: a modal double-faced
 * drain spell and its land face, a "first time each turn" life trigger beside "another Cleric enters", lands played from the
 * graveyard with a doubled landfall trigger, "creatures you control have haste" for a creature cast the same turn, and a look
 * that takes nothing and draws. The lord, condition and keyword-granting cards are parser tests only.
 */
class ZnrChunk12GainAbilitiesLifeLookScenariosTest {
    private val drain = Cards.inventFaces("ModalDoubleFaced",
        face("Drain of the Bog", "{4}{B}{B}", "Sorcery", "Each opponent loses 4 life and you gain 4 life.", null, null, null),
        face("Bog of Drain", null, "Land", """
            This land enters tapped.
            {T}: Add {B}.
        """, null, null, null))
    private val bonded = Cards.invent("Cleric of Bonded Life", "{W}{B}", "Creature — Vampire Cleric", """
        Whenever another Cleric you control enters, you gain 1 life.
        Whenever you gain life for the first time each turn, put a +1/+1 counter on this creature.
    """, "2/2")
    private val acolyte = Cards.invent("Vale Acolyte", "{W}", "Creature — Human Cleric", "", "1/1")
    private val greenwarden = Cards.invent("Grovekeeper Ancient", "{4}{G}{G}", "Creature — Elemental", """
        Reach (This creature can block creatures with flying.)
        You may play lands from your graveyard.
        If a land entering causes a triggered ability of a permanent you control to trigger, that ability triggers an additional time.
    """, "5/7")
    private val landfaller = Cards.invent("Lanternback Beast", "{1}{G}", "Creature — Beast",
        "Landfall — Whenever a land you control enters, you gain 1 life.", "2/2")
    private val wall = Cards.invent("Rubble Wall", "{2}{R}", "Creature — Wall", """
        Defender, reach
        Creatures you control have haste.
    """, "0/3")
    private val raider = Cards.invent("Quick Raider", "{R}", "Creature — Human Warrior", "", "2/1")
    private val quest = Cards.invent("Quest Awaits", "{1}{G}", "Sorcery",
        "Look at the top five cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in a random order. If you didn't put a card into your hand this way, draw a card.")

    // CR 119.3, 119.1, 608.2c: every opponent (bob and carol) loses 4, the caster gains 4
    @Test
    fun drainSpellHitsEachOpponent() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(drain)
        alice.casts("Drain of the Bog")
        resolveAll()
        expect {
            alice.life shouldBe 24
            bob.life shouldBe 16
            carol.life shouldBe 16
        }
    }

    // CR 712.4, 305.7: the land face is played (not cast) and enters tapped
    @Test
    fun drainLandFaceEntersTapped() = scenario {
        alice.hand(drain)
        alice.plays(drain, face = 1)
        expect {
            "Bog of Drain".tapped shouldBe true
            alice.life shouldBe 20
        }
    }

    // CR 603.2: another Cleric entering gains 1 life; the counter comes only with the first life gained each turn
    @Test
    fun counterOnlyForTheFirstLifeGainedEachTurn() = scenario {
        alice.battlefield("Plains", "Plains", bonded)
        alice.hand(acolyte, acolyte)
        alice.casts(acolyte)
        resolveAll()
        alice.casts(acolyte)
        resolveAll()
        expect {
            alice.life shouldBe 22
            card(bonded).power shouldBe 3
        }
    }

    // CR 305.2, 505.6b, 603.2d: a land played from the graveyard; its landfall ability triggers one additional time
    @Test
    fun landFromGraveyardTriggersLandfallTwice() = scenario {
        alice.battlefield(greenwarden, landfaller)
        alice.graveyard("Forest")
        alice.plays("Forest")
        resolveAll()
        expect {
            "Forest".zone shouldBe Zone.Battlefield
            alice.life shouldBe 22
        }
    }

    // CR 613.1f, 302.6: the Wall's haste reaches a creature cast this turn, which attacks at once
    @Test
    fun hasteLetsAFreshCreatureAttack() = scenario {
        alice.battlefield("Mountain", wall)
        alice.hand(raider)
        alice.casts(raider)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider)
        expect {
            raider hasKeyword Keyword.Haste.kind
            raider.tapped shouldBe true
        }
    }

    // CR 608.2c: no creature among the five: nothing taken, all five on the bottom, and you draw a card
    @Test
    fun takingNothingDrawsACard() = scenario {
        alice.library("Forest", "Island", "Swamp", "Mountain", "Plains", "Plains")
        alice.battlefield("Forest", "Forest")
        alice.hand(quest)
        alice.casts(quest)
        resolveAll()
        choose()
        expect {
            alice.hand.size shouldBe 1
            alice.hand has "Plains" // the sixth card: the five looked at went to the bottom first
            alice.library.size shouldBe 5
        }
    }
}
