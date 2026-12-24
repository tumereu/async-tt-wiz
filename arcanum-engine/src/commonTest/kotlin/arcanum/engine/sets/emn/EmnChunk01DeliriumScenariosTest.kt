package arcanum.engine.sets.emn

import arcanum.api.Color
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.charm
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.idol
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.ponder
import arcanum.engine.sets.blb.Blb.pump
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * EMN chunk 01 in play: the invented names carry the oracle text of Whispers of Emrakul, Crop Sigil, Extricator of Sin, Grim Flayer, Ishkanah and
 * Mournwillow. The chunk's other delirium cards play as wordings other sets already play and are parser tests only.
 */
class EmnChunk01DeliriumScenariosTest {
    private val murmurs = Cards.invent("Murmurs Beneath the Moor", "{1}{B}", "Sorcery", """
        Target opponent discards a card at random.
        Delirium — If there are four or more card types among cards in your graveyard, that player discards two cards at random instead.
    """)
    private val ward = Cards.invent("Withered Field Ward", "{G}", "Enchantment", """
        At the beginning of your upkeep, you may mill a card.
        Delirium — {2}{G}, Sacrifice this enchantment: Return up to one target creature card and up to one target land card from your graveyard to your hand. Activate only if there are four or more card types among cards in your graveyard.
    """)
    private val bodies = "Purger of Bodies"
    private val purger = Cards.inventFaces("Transform",
        face("Purger of Guilt", "{2}{W}", "Creature — Human Cleric", """
            When this creature enters, you may sacrifice another permanent. If you do, create a 3/2 colorless Eldrazi Horror creature token.
            Delirium — At the beginning of your upkeep, if there are four or more card types among cards in your graveyard, transform this creature.
        """.trimIndent(), "0/3", null, null),
        face(bodies, null, "Creature — Eldrazi Horror", """
            Eldrazi you control have vigilance.
            {2}, {T}, Sacrifice a non-Eldrazi creature: Create a 3/2 colorless Eldrazi Horror creature token.
        """.trimIndent(), "3/5", null, null),
    )
    private val skinner = Cards.invent("Marsh Skinner", "{B}{G}", "Creature — Human Warrior", """
        Trample
        Whenever this creature deals combat damage to a player, surveil 3. (Look at the top three cards of your library, then put any number of them into your graveyard and the rest on top of your library in any order.)
        Delirium — This creature gets +2/+2 as long as there are four or more card types among cards in your graveyard.
    """, "2/2")
    private val velkanah = Cards.invent("Velkanah, Cryptweaver", "{4}{G}", "Legendary Creature — Spider", """
        Reach
        Delirium — When Velkanah enters, if there are four or more card types among cards in your graveyard, create three 1/2 green Spider creature tokens with reach.
        {6}{B}: Target opponent loses 1 life for each Spider you control.
    """, "3/5")
    private val weepbramble = Cards.invent("Weepbramble", "{1}{B}{G}", "Creature — Plant Skeleton", """
        Haste
        Delirium — When this creature enters, if there are four or more card types among cards in your graveyard, creatures with power 2 or less can't block this turn.
    """, "3/2")

    private val graveRites = Cards.invent("Fogfen Grave Rites", "{B}", "Instant", "Exile target card from a graveyard.")
    private val decree = Cards.invent("Fogfen Decree", "{B}", "Instant", "Destroy target creature.")
    private val lookout = Cards.invent("Fogfen Lookout", "{1}{W}", "Creature — Human Soldier", "Flash", "2/1")
    private val drone = Cards.invent("Fogfen Drone", "{2}", "Creature — Eldrazi Drone", "", "2/2")

    /** Four card types for delirium (CR 205.2a): a land, an artifact, an instant and a sorcery. */
    private val delirium = arrayOf("Island", idol, shock, ponder)

    // ---- Murmurs Beneath the Moor (Whispers of Emrakul)

    // CR 608.2c: two cards instead of the one, from the target opponent only; CR 701.9b: at random, so Bob isn't asked
    @Test
    fun murmursTakesTwoRandomCardsWithDelirium() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(murmurs)
        alice.graveyard(*delirium)
        bob.hand(bear, ogre, giant)
        carol.hand(bear, ogre)
        random({ _ -> Answer.RandomObjects(listOf(card(bear, owner = bob), card(giant, owner = bob))) })
        alice.casts(murmurs, target = "bob")
        resolveAll()
        expect {
            bob.hand.names shouldBe listOf(ogre)
            bob.graveyard has bear
            bob.graveyard has giant
            carol.hand.size shouldBe 2
        }
    }

    // CR 608.2n: the resolving sorcery is put into the graveyard after its instructions, so it isn't the fourth card type: one card
    @Test
    fun murmursDoesNotCountItself() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(murmurs)
        alice.graveyard("Island", idol, shock)
        bob.hand(bear, ogre)
        alice.casts(murmurs, target = "bob")
        resolveAll()
        expect {
            bob.hand.size shouldBe 1
            bob.graveyard.size shouldBe 1
            alice.graveyard has murmurs
        }
    }

    // ---- Withered Field Ward (Crop Sigil)

    // CR 602.1b, 602.5: the restriction holds for activating only: Bob exiles the instant in response, leaving three card types, and both cards return
    @Test
    fun wardResolvesThoughDeliriumIsLostInResponse() = scenario {
        alice.battlefield(ward, "Forest", "Forest", "Forest")
        alice.graveyard("Island", bear, shock, charm)
        bob.battlefield("Swamp")
        bob.hand(graveRites)
        alice.activates(ward, targets = listOf(bear, "Island"))
        expect { ward.zone shouldBe Zone.Graveyard }
        alice.passes()
        bob.casts(graveRites, target = shock)
        resolveAll()
        expect {
            alice.exile has shock
            alice.hand.names.toSet() shouldBe setOf(bear, "Island")
        }
    }

    // CR 602.5: with three card types it can't be activated, though the enchantment sacrificed for it would be the fourth
    @Test
    fun wardCannotBeActivatedOnItsOwnCardType() = scenario {
        alice.battlefield(ward, "Forest", "Forest", "Forest")
        alice.graveyard("Island", bear, shock)
        assertFailsWith<IllegalArgumentException> { alice.activates(ward, targets = listOf(bear, "Island")) }
    }

    // ---- Purger of Guilt // Purger of Bodies (Extricator of Sin // Extricator of Flesh)

    // CR 603.4, 701.27a: it transforms at Alice's upkeep, not Bob's; CR 105.2c: the back face is colorless; CR 613.1f: it and the Drone, Eldrazi both,
    // have vigilance and the Bear hasn't; CR 602.1a, 701.21a: only the creatures that aren't Eldrazi can be sacrificed for the token
    @Test
    fun purgerTransformsAtYourUpkeepAndSacrificesANonEldrazi() = scenario {
        alice.battlefield(purger, drone, bear, ogre, "Plains", "Plains")
        alice.graveyard(*delirium)
        alice.library(giant, giant)
        bob.library(giant, giant)
        advanceTo(TurnStep.Draw, turn = 2)
        assertEquals(0, state.objOrThrow(card(purger)).face)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        expect {
            bodies.power shouldBe 3
            bodies.toughness shouldBe 5
            bodies.colors shouldBe emptyList()
            bodies hasKeyword Keyword.Vigilance
            drone hasKeyword Keyword.Vigilance
            bear lacksKeyword Keyword.Vigilance
        }
        alice.activates(bodies)
        assertEquals(setOf(card(bear), card(ogre)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(bear)
        playOut()
        expect {
            bear.zone shouldBe Zone.Graveyard
            "Eldrazi Horror Token".power shouldBe 3
            "Eldrazi Horror Token".toughness shouldBe 2
            "Eldrazi Horror Token".colors shouldBe emptyList()
            "Eldrazi Horror Token" hasKeyword Keyword.Vigilance
        }
    }

    // ---- Marsh Skinner (Grim Flayer)

    // CR 510.3a, 701.25a, 613.4c: its own surveil puts the missing card types into the graveyard, and it is 4/4 at once
    @Test
    fun skinnerFillsTheGraveyardItself() = scenario {
        alice.battlefield(skinner)
        alice.graveyard("Island", idol)
        alice.library(shock, ponder, giant)
        hits(skinner, picks = listOf(shock, ponder))
        expect {
            bob.life shouldBe 18
            skinner.power shouldBe 4
            skinner.toughness shouldBe 4
            alice.library.names shouldBe listOf(giant)
        }
    }

    // ---- Velkanah, Cryptweaver (Ishkanah, Grafwidow)

    // CR 603.4, 111.3: three 1/2 Spiders with reach; CR 608.2h: the Spiders are counted as the ability resolves, without Velkanah, destroyed in response;
    // CR 115.1: the target opponent alone loses life
    @Test
    fun velkanahCountsSpidersAsTheAbilityResolves() = scenario(players = 3) {
        alice.battlefield(*Array(5) { "Forest" }, *Array(7) { "Swamp" })
        alice.hand(velkanah)
        alice.graveyard(*delirium)
        bob.battlefield("Swamp")
        bob.hand(decree)
        alice.casts(velkanah, paying = List(5) { "Forest" })
        resolveAll()
        expect {
            alice.battlefield.names.count { it == "Spider Token" } shouldBe 3
            "Spider Token".power shouldBe 1
            "Spider Token".toughness shouldBe 2
            "Spider Token".colors shouldBe listOf(Color.Green)
            "Spider Token" hasKeyword Keyword.Reach
        }
        alice.activates(velkanah, target = "carol")
        alice.passes()
        bob.casts(decree, target = velkanah)
        resolveAll()
        expect {
            velkanah.zone shouldBe Zone.Graveyard
            carol.life shouldBe 17
            bob.life shouldBe 20
        }
    }

    // ---- Weepbramble (Mournwillow)

    // CR 611.2c: "can't block" changes no characteristics, so it isn't fixed to the creatures there as it resolves: the Lookout that enters later can't
    // block, and the Bear, power 3 after a pump, can (CR 509.1b)
    @Test
    fun weepbrambleStopsWhoeverHasPowerTwoOrLessAsBlockersAreDeclared() = scenario {
        alice.battlefield("Swamp", "Swamp", "Forest")
        alice.hand(weepbramble)
        alice.graveyard(*delirium)
        bob.battlefield(bear, "Forest", "Plains", "Plains")
        bob.hand(pump, lookout)
        alice.casts(weepbramble)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(weepbramble)
        alice.passes()
        bob.casts(lookout, paying = listOf("Plains", "Plains"))
        allPass()
        alice.passes()
        bob.casts(pump, target = bear)
        allPass()
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(lookout to weepbramble) }
        bob.blocks(bear to weepbramble)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            bob.life shouldBe 20
            weepbramble.zone shouldBe Zone.Graveyard
            lookout.zone shouldBe Zone.Battlefield
        }
    }
}
