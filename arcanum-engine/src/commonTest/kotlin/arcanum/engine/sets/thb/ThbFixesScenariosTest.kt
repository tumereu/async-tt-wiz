package arcanum.engine.sets.thb

import arcanum.api.CardType
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** THB fixes: rules errors found while working the set, each played on invented cards. */
class ThbFixesScenariosTest {
    private val warden = Cards.invent("Thb Fixes Phasing Warden", "{2}{W}", "Creature — Human Cleric",
        "When this creature enters, exile another target creature, then return it to the battlefield tapped under its owner's control.", "2/2")
    private val prophecy = Cards.invent("Thb Fixes Prophecy of Echoes", "{1}{U}", "Enchantment — Saga", """
        I — Scry 2.
        II — Choose a card name.
        III — When you cast a spell with the chosen name for the first time this turn, draw two cards.
        IV — Look at the top card of each player's library.
    """.trimIndent())
    private val denial = Cards.invent("Thb Fixes Gale Refusal", "{2}{U}", "Instant",
        "For each spell and ability your opponents control, counter it unless its controller pays {4}.")
    private val named = Cards.invent("Thb Fixes Named Charm", "{0}", "Instant", "You gain 1 life.")
    private val spark = Cards.invent("Thb Fixes Spark", "{0}", "Instant", "You gain 1 life.")
    private val bear = Cards.invent("Thb Fixes Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val altar = Cards.invent("Thb Fixes Altar of Echoes", "{3}", "Artifact",
        "Your devotion to each color and each combination of colors is increased by one.")
    private val hush = Cards.invent("Thb Fixes Hushing Brand", "{1}{U}", "Enchantment — Aura", """
        Enchant permanent
        Enchanted permanent loses all abilities.
    """.trimIndent())
    private val dawnGod = Cards.invent("Thb Fixes Dawn God", "{3}{W}", "Legendary Enchantment Creature — God", """
        Indestructible
        As long as your devotion to white is less than four, Thb Fixes Dawn God isn't a creature.
    """.trimIndent(), "5/5")
    private val knight = Cards.invent("Thb Fixes White Knight", "{W}{W}", "Creature — Human Knight", "", "2/2")
    private val herald = Cards.invent("Thb Fixes Dawn Herald", "{3}", "Artifact Creature — Golem",
        "When this creature enters, you gain X life, where X is your devotion to white.", "1/1")

    // CR 400.7j, 608.2c: "it" after "exile another target creature, then …" is the exiled card: Bob's Bear comes back tapped under his
    // control; the Warden itself stays where it is, untapped
    @Test
    fun wardenReturnsTheExiledTargetNotItself() = scenario {
        alice.hand(warden)
        alice.battlefield("Plains", "Plains", "Plains")
        bob.battlefield(bear)
        alice.casts(warden)
        allPass()
        // the Bear is the only other creature: the target may be chosen without asking
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(TargetRef.Object(card(bear)))))
        playOut()
        expect {
            bob.battlefield has bear
            bear.tapped shouldBe true
            alice.battlefield has warden
            warden.tapped shouldBe false
        }
    }

    // CR 603.7b, 603.2: chapter III rewards only the turn's first cast of the chosen name; cast in response to the chapter, that first cast
    // came before the delayed trigger existed, so a second cast later that turn draws nothing
    @Test
    fun prophecyDoesNotRewardASecondCastOfTheTurn() = scenario {
        alice.hand(prophecy, named, named)
        alice.battlefield("Island", "Island")
        alice.library("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        bob.library("Forest", "Forest", "Forest", "Forest", "Forest")
        alice.casts(prophecy)
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        playOut()
        if (pending is Decision.ChooseCardName) answer(Answer.CardName(named))
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        // chapter III is on the Stack: the Charm cast in response is the turn's first cast of the name
        val before = alice.hand.size
        alice.casts(named)
        playOut()
        expect { alice.hand.size shouldBe before - 1 }
        alice.casts(named)
        playOut()
        expect { alice.hand.size shouldBe before - 2 }
    }

    // CR 101.4, 608.2e: the controllers choose whether to pay in turn order from the active player (Bob, then Carol), though Carol's spell
    // was cast first; neither pays, and both spells are countered
    @Test
    fun galeRefusalAsksTheControllersInTurnOrder() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(denial)
        bob.battlefield("Forest", "Forest", "Forest", "Forest")
        bob.hand(spark)
        carol.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        carol.hand(named)
        turn(number = 2, active = bob)
        bob.passes()
        carol.casts(named)
        carol.passes()
        alice.passes()
        bob.casts(spark)
        bob.passes()
        carol.passes()
        alice.casts(denial)
        allPass()
        val asked = mutableListOf<arcanum.engine.state.PlayerId>()
        while (pending is Decision.May) {
            asked += pending!!.player
            answer(Answer.YesNo(false))
        }
        playOut()
        assertEquals(listOf(bob.id, carol.id), asked)
        expect {
            bob.graveyard has spark
            carol.graveyard has named
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 700.5a: devotion is worked out after copy, control and text-changing effects but before any other effect that modifies
    // characteristics, so the Altar's increase counts although a layer-6 effect removed its ability: for the God's type (layer 4) and for
    // a count read as an ability resolves alike (God 1 + Knight 2 + Altar 1 = 4)
    @Test
    fun altarThatLostItsAbilitiesStillIncreasesDevotion() = scenario {
        alice.battlefield(altar, hush, dawnGod, knight, "Plains", "Plains", "Plains")
        attach(hush, altar)
        alice.hand(herald)
        expect { (CardType.Creature in dawnGod.types) shouldBe true }
        alice.casts(herald)
        playOut()
        expect {
            alice.life shouldBe 24
            (CardType.Creature in dawnGod.types) shouldBe true
        }
    }
}
