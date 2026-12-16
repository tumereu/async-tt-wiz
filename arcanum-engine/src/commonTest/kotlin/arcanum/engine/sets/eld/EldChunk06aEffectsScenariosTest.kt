package arcanum.engine.sets.eld

import arcanum.api.CardType
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/** ELD chunk 06a: an attack trigger's optional payment pumping by the number of opponents, creature cards put on top of the library in the
 * owner's order, a creature card from another player's graveyard returned under its owner's control, up to X cards returned that become 4/4
 * creatures when X is 6 or more, and a noncreature card from outside the game. */
class EldChunk06aEffectsScenariosTest {
    private val skyrider = Cards.invent("Cinderhall Skyrider", "{3}{R}", "Creature — Human Knight", """
        During your turn, this creature has flying.
        Whenever this creature attacks, you may pay {2}{R}. If you do, creatures you control get +X/+0 until end of turn, where X is the number of opponents you have.
    """, "4/3")
    private val youth = Cards.invent("Rewound Youth", "{1}{B}", "Sorcery", """
        Put any number of target creature cards from your graveyard on top of your library.
        Draw a card.
    """)
    private val sovereign = Cards.invent("Halvard, the Restored Sovereign", "{4}{W}", "Legendary Creature — Human Noble", """
        {R}: All creatures gain trample and haste until end of turn.
        {1}{G}: Put a +1/+1 counter on target creature.
        {2}{W}: Target player gains 5 life.
        {3}{U}: Target player draws a card.
        {4}{B}: Put target creature card from a graveyard onto the battlefield under its owner's control.
    """, "5/5")
    private val waltz = Cards.invent("Waltz of the Estate", "{X}{W}{U}", "Sorcery",
        "Return up to X target artifact and/or non-Aura enchantment cards each with mana value X or less from your graveyard to the battlefield. " +
            "If X is 6 or more, those permanents are 4/4 creatures in addition to their other types.")
    private val shroud = Cards.invent("Estate Shroud", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1.
    """)
    private val sprite = Cards.inventFaces("Adventure",
        face("Sprite of Boons", "{1}{U}", "Creature — Faerie Wizard", """
            Flying
            {1}{U}, Discard two cards: Return this creature to its owner's hand.
        """.trimIndent(), "1/4", null, null),
        face("Boon Granted", "{3}{U}", "Sorcery — Adventure",
            "You may reveal a noncreature card you own from outside the game and put it into your hand.", null, null, null))

    // CR 118.12, 608.2h: Alice pays {2}{R}; with two opponents X is 2, so each creature she controls gets +2/+0; 611.3a: it flies on her turn
    @Test
    fun skyriderPaysToPumpByTheNumberOfOpponents() = scenario(players = 3) {
        alice.battlefield(skyrider, Plain.bear, "Mountain", "Mountain", "Mountain")
        bob.battlefield(Plain.ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(skyrider, defender = "bob")
        playOut()
        expect {
            skyrider.power shouldBe 6
            Plain.bear.power shouldBe 4
            Plain.ogre.power shouldBe 3
            skyrider hasKeyword Keyword.Flying.kind
            card("Mountain", 2).tapped shouldBe true
        }
    }

    // CR 118.12: declining the payment gives nothing
    @Test
    fun skyriderWithoutPaymentPumpsNothing() = scenario(players = 3) {
        alice.battlefield(skyrider, "Mountain", "Mountain", "Mountain")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(skyrider, defender = "carol")
        playOut(may = false)
        expect {
            skyrider.power shouldBe 4
            card("Mountain").tapped shouldBe false
        }
    }

    // CR 115.6 (any number of targets), 401.4: the two creature cards go on top in the order Alice chooses (the ogre on top), and she draws it
    @Test
    fun youthPutsCreatureCardsOnTopInTheChosenOrder() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(youth)
        alice.graveyard(Plain.bear, Plain.ogre, Plain.idol)
        alice.library("Island")
        alice.casts(youth, targets = listOf(Plain.bear, Plain.ogre))
        resolveAll()
        alice.chooses(Plain.ogre, Plain.bear)
        resolveAll()
        expect {
            alice.hand has Plain.ogre
            alice.library.names shouldBe listOf(Plain.bear, "Island")
            alice.graveyard has Plain.idol
        }
    }

    // CR 110.2: the creature card from Carol's graveyard enters under Carol's control, not Alice's
    @Test
    fun sovereignReturnsACardUnderItsOwnersControl() = scenario(players = 3) {
        alice.battlefield(sovereign, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        carol.graveyard(Plain.bear)
        bob.graveyard(Plain.ogre)
        alice.activates(sovereign, ability = 4, target = Plain.bear)
        resolveAll()
        expect {
            Plain.bear.zone shouldBe arcanum.api.Zone.Battlefield
            Plain.bear.controller shouldBe carol.id
            bob.graveyard has Plain.ogre
        }
    }

    // CR 601.2c, 107.3a: with X = 2 only artifact and non-Aura enchantment cards of mana value 2 or less are offered; they return as they were
    @Test
    fun waltzReturnsUpToXSmallCards() = scenario {
        alice.battlefield("Plains", "Plains", "Island", "Island")
        alice.hand(waltz)
        alice.graveyard(Plain.idol, Plain.charm, Plain.golem, shroud)
        alice.casts(waltz, x = 2, targets = listOf(Plain.idol, Plain.charm))
        resolveAll()
        expect {
            alice.battlefield has Plain.idol
            alice.battlefield has Plain.charm
            alice.graveyard has Plain.golem
            alice.graveyard has shroud
            assertEquals(listOf(CardType.Artifact), Plain.idol.types)
        }
    }

    // CR 601.2c: an Aura card and a card of mana value above X can't be chosen
    @Test
    fun waltzOffersNoAuraNorBiggerCards() = scenario {
        alice.battlefield("Plains", "Plains", "Island", "Island")
        alice.hand(waltz)
        alice.graveyard(Plain.idol, Plain.golem, shroud)
        perform(arcanum.engine.input.Input.Cast(alice.id, card(waltz), CastWay()))
        answer(Answer.Number(2))
        val choice = decision<Decision.Targets>()
        assertEquals(listOf(target(Plain.idol)), choice.options)
        assertEquals(2, choice.max)
    }

    // CR 205.1b, 613.1d, 613.4b: with X = 6 the returned artifact and enchantment are also 4/4 creatures, keeping their other types
    @Test
    fun waltzWithSixMakesThemFourFourCreatures() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Island", "Island", "Island", "Island")
        alice.hand(waltz)
        alice.graveyard(Plain.idol, Plain.charm)
        alice.casts(waltz, x = 6, targets = listOf(Plain.idol, Plain.charm))
        resolveAll()
        expect {
            Plain.idol.power shouldBe 4
            Plain.idol.toughness shouldBe 4
            assertEquals(setOf(CardType.Artifact, CardType.Creature), Plain.idol.types.toSet())
            Plain.charm.toughness shouldBe 4
            assertEquals(setOf(CardType.Enchantment, CardType.Creature), Plain.charm.types.toSet())
        }
    }

    // CR 400.11a, 715.3: Boon Granted offers only Alice's noncreature card from outside the game; it goes to her hand, the card on an adventure
    @Test
    fun boonGrantedFetchesANoncreatureCardFromOutsideTheGame() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand("Sprite of Boons")
        alice.outside(Plain.study, Plain.bear)
        bob.outside(Plain.heal)
        alice.casts("Sprite of Boons", way = CastWay(face = 1))
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(listOf(card(Plain.study)), choice.options)
        alice.chooses(Plain.study)
        resolveAll()
        expect {
            alice.hand has Plain.study
            "Sprite of Boons".zone shouldBe arcanum.api.Zone.Exile
        }
    }
}
