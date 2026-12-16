package arcanum.engine.sets.eld

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test

/** ELD chunk 06b: an upkeep win under three conditions (colors and card types among permanents and the graveyard, life against the starting
 * life total), a spell copied on cast from hand once per condition, and a trigger on your commander in a game without commanders. */
class EldChunk06bEffectsScenariosTest {
    private val ending = Cards.invent("Fairytale Ending", "{2}{W}", "Enchantment", """
        When this enchantment enters, each player gains 5 life and draws a card.
        At the beginning of your upkeep, if there are five colors among permanents you control, there are six or more card types among permanents you control and/or cards in your graveyard, and your life total is greater than or equal to your starting life total, you win the game.
    """)
    private val ghoul = Cards.invent("Bramblemoor Ghoul", "{1}{B}", "Creature — Zombie", "", "2/1")
    private val banishment = Cards.invent("Fabled Banishment", "{4}{W}{U}", "Instant", """
        When you cast this spell from your hand, copy it if you control an artifact, then copy it if you control an enchantment. You may choose new targets for the copies.
        Return target nonland permanent to its owner's hand. You create a 2/2 white Knight creature token with vigilance.
    """)
    private val tome = Cards.invent("Tome of Old Legends", "{2}", "Artifact — Book", """
        This artifact enters with a page counter on it.
        Whenever your commander enters or attacks, put a page counter on this artifact.
        {1}, {T}, Remove a page counter from this artifact: Draw a card.
    """)
    private val page = CounterKind.Named("page")

    /** Five colors (W enchantment, G, R, U, B creatures); enchantment, creature and artifact on the battlefield, land, instant and sorcery cards
     * in the graveyard: six card types. */
    private fun Scenario.endingBoard(lifeOfAlice: Int) {
        alice.battlefield(ending, Plain.bear, Plain.ogre, Plain.turtle, ghoul, Plain.idol)
        alice.graveyard("Plains", Plain.shock, Plain.study)
        alice.library("Island", "Island")
        bob.library("Island")
        carol.library("Island")
        alice.life = lifeOfAlice
    }

    // CR 603.4, 105.4, 205.2a (card types among permanents and graveyard cards together), 103.4 (life equal to the starting life total),
    // 104.3h, 800.4a: Alice wins, so both opponents lose
    @Test
    fun endingWinsWithFiveColorsSixTypesAndStartingLife() = scenario(players = 3) {
        endingBoard(lifeOfAlice = 20)
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            state.player(alice.id).lost shouldBe false
            state.player(bob.id).lost shouldBe true
            state.player(carol.id).lost shouldBe true
        }
    }

    // CR 603.4, 103.4: below the starting life total the ability doesn't trigger
    @Test
    fun endingNeedsTheStartingLifeTotal() = scenario(players = 3) {
        endingBoard(lifeOfAlice = 19)
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            state.player(bob.id).lost shouldBe false
            state.player(carol.id).lost shouldBe false
        }
    }

    // CR 205.2a: five card types only (no sorcery card in the graveyard): no win
    @Test
    fun endingNeedsSixCardTypes() = scenario {
        alice.battlefield(ending, Plain.bear, Plain.ogre, Plain.turtle, ghoul, Plain.idol)
        alice.graveyard("Plains", Plain.shock)
        alice.library("Island", "Island")
        bob.library("Island")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect { state.player(bob.id).lost shouldBe false }
    }

    /** Casts the banishment at Steppe Bear, then answers each copy's "choose new targets" with the next of [newTargets]. */
    private fun Scenario.banishWithCopies(vararg newTargets: String) {
        val next = ArrayDeque(newTargets.toList())
        alice.casts(banishment, target = Plain.bear)
        while (state.stack.isNotEmpty() || pending != null) {
            when (val d = pending) {
                is Decision.May -> answer(Answer.YesNo(true))
                is Decision.Targets -> answer(Answer.Targets(listOf(target(next.removeFirst()))))
                null -> allPass()
                else -> error("unexpected $d")
            }
        }
    }

    // CR 601.2a (cast from hand), 707.10, 707.10c (each copy's new target), 608.2c: an artifact and an enchantment, two copies; three permanents
    // returned and three Knights
    @Test
    fun banishmentCopiesTwiceWithAnArtifactAndAnEnchantment() = scenario {
        alice.battlefield(Plain.idol, Plain.charm, "Plains", "Plains", "Plains", "Plains", "Plains", "Island")
        alice.hand(banishment)
        bob.battlefield(Plain.bear, Plain.ogre, Plain.giant)
        banishWithCopies(Plain.ogre, Plain.giant)
        expect {
            bob.hand has Plain.bear
            bob.hand has Plain.ogre
            bob.hand has Plain.giant
            alice.battlefield.names.count { it == "Knight Token" } shouldBe 3
        }
    }

    // CR 608.2c: only the artifact condition holds: one copy
    @Test
    fun banishmentCopiesOnceWithOnlyAnArtifact() = scenario {
        alice.battlefield(Plain.idol, "Plains", "Plains", "Plains", "Plains", "Plains", "Island")
        alice.hand(banishment)
        bob.battlefield(Plain.bear, Plain.ogre, Plain.giant)
        banishWithCopies(Plain.ogre)
        expect {
            bob.hand has Plain.bear
            bob.hand has Plain.ogre
            bob.battlefield has Plain.giant
            alice.battlefield.names.count { it == "Knight Token" } shouldBe 2
        }
    }

    // CR 614.1c: it enters with a page counter; 118.3: removing it pays the draw
    @Test
    fun tomeEntersWithAPageAndDrawsForIt() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(tome)
        alice.library("Island")
        alice.casts(tome, paying = listOf("Plains", "Plains#1"))
        resolveAll()
        alice.activates(tome)
        resolveAll()
        expect {
            tome.counters(page) shouldBe 0
            alice.hand has "Island"
        }
    }

    // CR 903.3: "your commander" is a card designated before the game; a game without commanders has none, so a creature entering or
    // attacking adds no page counter
    @Test
    fun tomeIgnoresCreaturesInAGameWithoutCommanders() = scenario {
        alice.battlefield(tome, counters = listOf(page to 1))
        alice.battlefield(Plain.bear, "Forest")
        alice.hand(Plain.elf)
        alice.casts(Plain.elf)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.bear, defender = "bob")
        resolveAll()
        expect { tome.counters(page) shouldBe 1 }
    }
}
