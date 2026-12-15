package arcanum.engine.sets.m21

import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/** Chunk 4a of M21: a search for one card of each of two names, a reveal-until by an exiled creature's controller who puts the card found
 * onto the battlefield and shuffles the rest back, and a permanent letting its controller spend any mana as though it were any colour. */
class M21Chunk04aSearchRevealSpendScenariosTest {
    private val sentry = Cards.invent("Frost Hound Sentry", "{1}{W}", "Creature — Dog", "", "2/2")
    private val mongrel = Cards.invent("Cinder Mongrel", "{1}{R}", "Creature — Dog", "", "2/1")
    private val kennelwarden = Cards.invent("Ridge Kennelwarden", "{R}{W}", "Creature — Human Warrior", """
        When this creature enters, you may search your library for a card named Frost Hound Sentry and/or a card named Cinder Mongrel, reveal them, put them into your hand, then shuffle.
        Whenever this creature attacks, it gets +X/+0 until end of turn, where X is the number of other attacking creatures.
    """.trimIndent(), "2/2")
    private val rite = Cards.invent("Unmaking Rite", "{3}{R}", "Sorcery",
        "Exile target creature. That creature's controller reveals cards from the top of their library until they reveal a creature card. That player " +
            "puts that card onto the battlefield, then shuffles the rest into their library.")
    private val armillary = Cards.invent("Prismatic Armillary", "{7}", "Legendary Artifact", """
        You may spend mana as though it were mana of any color.
        {T}: Add {C}{C}{C}{C}{C}.
        {5}, {T}: Draw a card for each color among permanents you control.
    """.trimIndent())
    private val paragon = Cards.invent("Tricolor Paragon", "{W}{U}{B}", "Creature — Human", "", "3/3")

    // CR 701.23d: one card of each name at most; with two of one name in the library, one stays behind
    @Test
    fun kennelwardenFindsOneOfEachName() = scenario {
        alice.battlefield("Mountain", "Plains")
        alice.hand(kennelwarden)
        alice.library(sentry, sentry, mongrel, "Plains")
        alice.casts(kennelwarden)
        allPass()
        allPass()
        if (pending is Decision.May) alice.answers(Answer.YesNo(true))
        val search = pending as? Decision.ChooseObjects
        assertEquals(2, search?.max, "at most one card of each of the two names: $pending")
        playOut(sentry, mongrel)
        expect {
            alice.hand.names.count { it == sentry } shouldBe 1
            alice.hand has mongrel
            alice.library.names.count { it == sentry } shouldBe 1
            alice.library.size shouldBe 2
        }
    }

    // CR 508.1, 608.2h: X counts the other attacking creatures as the trigger resolves, not the Kennelwarden itself
    @Test
    fun kennelwardenGetsPowerForEachOtherAttacker() = scenario {
        alice.battlefield(kennelwarden, Plain.bear, Plain.elf)
        bob.battlefield(Plain.wall)
        turn(3, alice)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(kennelwarden, Plain.bear, Plain.elf)
        resolveAll()
        expect {
            kennelwarden.power shouldBe 4
            kennelwarden.toughness shouldBe 2
        }
    }

    // CR 608.2h, 110.2a, 701.20a, 701.24a: Carol owns the creature but Bob controls it; Bob, its controller as it last existed, reveals from his
    // library, puts the creature found onto the battlefield under his control and shuffles the rest back; the cards under the creature stay
    @Test
    fun riteMakesTheExiledCreaturesControllerRevealAndPutTheCreatureFound() = scenario(players = 3) {
        carol.battlefield(Plain.bear)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(Plain.bear))
        bob.library("Island", "Forest", Plain.ogre, "Swamp")
        carol.library("Plains", Plain.giant)
        alice.hand(rite)
        alice.castsWithoutCosts(rite, target = Plain.bear)
        resolveAll()
        expect {
            carol.exile has Plain.bear
            Plain.ogre.zone shouldBe Zone.Battlefield
            Plain.ogre.controller shouldBe bob.id
            bob.library.size shouldBe 3
            carol.library.size shouldBe 2
        }
    }

    // CR 609.4b, 106.1: the Armillary's colorless mana pays a cost of three colours
    @Test
    fun armillaryColorlessManaPaysColoredCosts() = scenario {
        alice.battlefield(armillary)
        alice.hand(paragon)
        alice.casts(paragon)
        playOut()
        allPass()
        expect { alice.battlefield has paragon }
    }
}
