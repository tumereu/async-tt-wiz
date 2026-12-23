package arcanum.engine.sets.xln

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.fin.backFaceUp
import arcanum.engine.sets.fin.targetStackItem
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * XLN chunk 03 in play: the invented names carry the oracle text of Primal Amulet, Thaumatic Compass, Search for Azcanta, Deathgorge
 * Scavenger, Rowdy Crew, Ashes of the Abhorrent, Kopala, Siren Stormtamer and Jace, Cunning Castaway. The chunk's other cards play as
 * wordings other sets already play (fights, the cost reduction for a targeted Dinosaur, the upkeep and attack transforms) and are parser
 * tests only.
 */
class XlnChunk03FightTransformScenariosTest {
    private val talisman = Cards.inventFaces("Transform",
        face("Spellward Talisman", "{4}", "Artifact", """
            Instant and sorcery spells you cast cost {1} less to cast.
            Whenever you cast an instant or sorcery spell, put a charge counter on this artifact. Then if there are four or more charge counters on it, you may remove those counters and transform it.
        """.trimIndent(), null, null, null),
        face("Spellward Springs", null, "Land", """
            (Transforms from Spellward Talisman.)
            {T}: Add one mana of any color. When that mana is spent to cast an instant or sorcery spell, copy that spell and you may choose new targets for the copy.
        """.trimIndent(), null, null, null))
    private val compass = Cards.inventFaces("Transform",
        face("Wayfinder's Dial", "{2}", "Artifact", """
            {3}, {T}: Search your library for a basic land card, reveal it, put it into your hand, then shuffle.
            At the beginning of your end step, if you control seven or more lands, transform this artifact.
        """.trimIndent(), null, null, null),
        face("Spires of Quetzal", null, "Land", """
            (Transforms from Wayfinder's Dial.)
            {T}: Add {C}.
            {T}: Untap target attacking creature an opponent controls and remove it from combat.
        """.trimIndent(), null, null, null))
    private val quest = Cards.inventFaces("Transform",
        face("Quest for Ulmaca", "{1}{U}", "Legendary Enchantment", """
            At the beginning of your upkeep, surveil 1. Then if you have seven or more cards in your graveyard, you may transform Quest for Ulmaca. (Look at the top card of your library. You may put that card into your graveyard.)
        """.trimIndent(), null, null, null),
        face("Ulmaca, the Drowned Vault", null, "Legendary Land", """
            (Transforms from Quest for Ulmaca.)
            {T}: Add {U}.
            {2}{U}, {T}: Look at the top four cards of your library. You may reveal a noncreature, nonland card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
        """.trimIndent(), null, null, null))
    private val forager = Cards.invent("Bonepit Forager", "{2}{G}", "Creature — Dinosaur",
        "Whenever this creature enters or attacks, you may exile target card from a graveyard. If a creature card is exiled this way, you gain 2 life. If a noncreature card is exiled this way, this creature gets +1/+1 until end of turn.",
        "3/2")
    private val deckhands = Cards.invent("Raucous Deckhands", "{2}{R}{R}", "Creature — Human Pirate", """
        Trample
        When this creature enters, draw three cards, then discard two cards at random. If two cards that share a card type are discarded this way, put two +1/+1 counters on this creature.
    """, "3/3")
    private val embers = Cards.invent("Embers of the Reviled", "{1}{W}", "Enchantment", """
        Players can't cast spells from graveyards or activate abilities of cards in graveyards.
        Whenever a creature dies, you gain 1 life.
    """)
    private val tlaloa = Cards.invent("Tlaloa, Keeper of Tides", "{1}{U}{U}", "Legendary Creature — Merfolk Wizard", """
        Spells your opponents cast that target a Merfolk you control cost {2} more to cast.
        Abilities your opponents activate that target a Merfolk you control cost {2} more to activate.
    """, "2/2")
    private val siren = Cards.invent("Siren Gale-Quieter", "{U}", "Creature — Siren Pirate Wizard", """
        Flying
        {U}, Sacrifice this creature: Counter target spell or ability that targets you or a creature you control.
    """, "1/1")
    private val velis = Cards.invent("Velis, Cunning Castaway", "{1}{U}{U}", "Legendary Planeswalker — Jace", """
        [+1]: Whenever one or more creatures you control deal combat damage to a player this turn, draw a card, then discard a card.
        [−2]: Create a 2/2 blue Illusion creature token with "When this token becomes the target of a spell, sacrifice it."
        [−5]: Create two tokens that are copies of Velis, except they're not legendary.
    """, loyalty = "3")

    private val insight = Cards.invent("Brinewise Insight", "{1}{U}", "Instant", "Draw a card.")
    private val salve = Cards.invent("Springwater Salve", "{G}", "Instant", "You gain 2 life.")
    private val jolt = Cards.invent("Crackling Jolt", "{R}", "Instant", "Crackling Jolt deals 2 damage to any target.")
    private val pinger = Cards.invent("Reef Pinger", "{1}", "Creature — Construct", "{T}: Reef Pinger deals 1 damage to any target.", "1/1")
    private val recall = Cards.invent("Cinder Recall", "{R}", "Sorcery", """
        Cinder Recall deals 1 damage to any target.
        Flashback {1}{R}
    """)
    private val ghoul = Cards.invent("Ghoulish Wanderer", "{1}{B}", "Creature — Zombie", "Unearth {B}", "2/2")
    private val raider = Cards.invent("Gullhaven Raider", "{2}{R}", "Creature — Human Pirate", "", "3/3")
    private val grazer = Cards.invent("Mudflat Grazer", "{1}{G}", "Creature — Dinosaur", "", "2/2")
    private val wallower = Cards.invent("Tusked Wallower", "{1}{G}", "Creature — Boar", "", "2/2")
    private val strider = Cards.invent("Kelp Strider", "{U}", "Creature — Merfolk Scout", "", "1/3")
    private val hulk = Cards.invent("Coral Hulk", "{2}{U}", "Creature — Crab", "", "1/4")

    private val charge = CounterKind.Named("charge")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face

    // ---- Spellward Talisman // Spellward Springs (Primal Amulet)

    /** Alice, with the Talisman at three charge counters and one Island, casts the {1}{U} instant (it costs {U}) and answers the "may". */
    private fun Scenario.fourthCounter(transform: Boolean) {
        alice.battlefield(talisman, counters = listOf(charge to 3))
        alice.battlefield("Island")
        alice.hand(insight)
        alice.library("Island", "Island")
        alice.casts(insight)
        resolveAll()
        may(transform)
        resolveAll()
    }

    // CR 601.2f (one Island pays the reduced cost), 122.1, 608.2c, 701.27a: the fourth counter lets Alice remove them all and transform it
    @Test
    fun talismanTransformsOnItsFourthCounter() = scenario {
        fourthCounter(transform = true)
        assertEquals(1, face(talisman))
        expect {
            talisman.counters(charge) shouldBe 0
            alice.hand.size shouldBe 1
        }
    }

    // CR 608.2c: declining keeps the counters, and the artifact stays as it is
    @Test
    fun talismanKeepsItsCountersWhenAliceDeclines() = scenario {
        fourthCounter(transform = false)
        assertEquals(0, face(talisman))
        expect { talisman.counters(charge) shouldBe 4 }
    }

    // CR 106.6, 603.7a, 707.10: the Springs' mana, of the colour the instant needs, pays for it and the instant is copied
    @Test
    fun springsCopyTheInstantTheirManaPaidFor() = scenario {
        alice.battlefield(talisman)
        backFaceUp(talisman)
        alice.hand(salve)
        alice.casts(salve)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.Green))
        resolveAll()
        expect { alice.life shouldBe 24 }
    }

    // ---- Wayfinder's Dial // Spires of Quetzal (Thaumatic Compass)

    // CR 506.4, 701.26b, 508.1: Bob attacks Carol; Alice, also Bob's opponent, untaps the attacker and removes it from combat, so Carol is dealt
    // no combat damage
    @Test
    fun spiresRemoveAnAttackerOfAnotherPlayersCombat() = scenario(players = 3) {
        alice.battlefield(compass)
        backFaceUp(compass)
        bob.battlefield(raider)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(raider, defender = "carol")
        while (state.priority.holder != alice.id) passPriority()
        alice.activates(compass, ability = 1, target = raider)
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            carol.life shouldBe 20
            raider.tapped shouldBe false
        }
    }

    // ---- Quest for Ulmaca (Search for Azcanta)

    // CR 701.25a, 608.2c: the "if" is checked after the surveil, so the surveilled card is the seventh in the graveyard and Alice may transform it
    @Test
    fun questTransformsWhenItsOwnSurveilFillsTheGraveyard() = scenario {
        alice.battlefield(quest)
        alice.graveyard("Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.library("Island", "Island", "Island")
        bob.library("Island", "Island", "Island")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        answer(Answer.Objects(decision<Decision.ChooseObjects>().options))
        resolveAll()
        may(true)
        resolveAll()
        assertEquals(1, face(quest))
    }

    // ---- Bonepit Forager (Deathgorge Scavenger)

    // CR 603.2, 608.2c: a creature card exiled as it enters gains Alice 2 life and doesn't pump it
    @Test
    fun foragerGainsLifeForAnExiledCreatureCard() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(forager)
        bob.graveyard(grazer)
        alice.casts(forager)
        resolveAll()
        targetsIfAsked(grazer)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            bob.exile has grazer
            alice.life shouldBe 22
            forager.power shouldBe 3
        }
    }

    // CR 603.2, 608.2c, 611.2a: a noncreature card exiled as it attacks makes it 4/3 until end of turn and gains no life
    @Test
    fun foragerGrowsForAnExiledNoncreatureCardAsItAttacks() = scenario {
        alice.battlefield(forager)
        bob.graveyard(insight)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(forager)
        targetsIfAsked(insight)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            bob.exile has insight
            forager.power shouldBe 4
            forager.toughness shouldBe 3
            alice.life shouldBe 20
        }
    }

    // CR 608.2c: declined, nothing is exiled "this way", so nothing follows
    @Test
    fun foragerDoesNothingWhenTheExileIsDeclined() = scenario {
        alice.battlefield("Forest", "Forest", "Forest")
        alice.hand(forager)
        bob.graveyard(grazer)
        alice.casts(forager)
        resolveAll()
        targetsIfAsked(grazer)
        resolveAll()
        may(false)
        resolveAll()
        expect {
            bob.graveyard has grazer
            alice.life shouldBe 20
            forager.power shouldBe 3
        }
    }

    // ---- Raucous Deckhands (Rowdy Crew)

    /** Alice casts the Deckhands with a library of two creature cards and an Island; the random discard takes [discarded]. */
    private fun Scenario.deckhandsDiscard(vararg discarded: String) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(deckhands)
        alice.library(grazer, wallower, "Island")
        random({ _ -> Answer.RandomObjects(discarded.map { card(it) }) })
        alice.casts(deckhands)
        resolveAll()
    }

    // CR 701.9a, 608.2c, 205.2a: the two cards discarded at random are both creatures, so they share a card type: two +1/+1 counters
    @Test
    fun deckhandsGrowWhenTheDiscardedCardsShareACardType() = scenario {
        deckhandsDiscard(grazer, wallower)
        expect {
            alice.graveyard has grazer
            alice.graveyard has wallower
            alice.hand has "Island"
            deckhands.counters(p1p1) shouldBe 2
        }
    }

    // CR 608.2c, 205.2a: a creature and a land share no card type: no counters
    @Test
    fun deckhandsStayWhenTheDiscardedCardsShareNoCardType() = scenario {
        deckhandsDiscard(grazer, "Island")
        expect {
            alice.graveyard has "Island"
            alice.hand has wallower
            deckhands.counters(p1p1) shouldBe 0
        }
    }

    // ---- Embers of the Reviled (Ashes of the Abhorrent)

    // CR 101.2, 702.34a (flashback), 702.84a (unearth), 602.5: once the enchantment is out, neither the flashback cast nor the unearth from
    // Alice's graveyard is offered
    @Test
    fun embersStopCastingAndActivatingFromGraveyards() = scenario {
        alice.battlefield("Plains", "Plains", "Swamp", "Mountain", "Mountain")
        alice.hand(embers)
        alice.graveyard(recall, ghoul)
        fun castable() = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(recall) }
        fun unearthable() = Engine.options(state, alice.id).filterIsInstance<Input.Activate>().any { it.source == card(ghoul) }
        assertTrue(castable())
        assertTrue(unearthable())
        alice.casts(embers, paying = listOf("Plains", "Plains#1"))
        resolveAll()
        assertFalse(castable())
        assertFalse(unearthable())
    }

    // CR 101.2, 602.5: each player: Bob can't unearth his creature card either
    @Test
    fun embersStopAnOpponentsUnearth() = scenario {
        alice.battlefield(embers)
        bob.battlefield("Swamp")
        bob.graveyard(ghoul)
        turn(number = 2, active = bob)
        val refused = assertFailsWith<IllegalArgumentException> { bob.activates(ghoul) }
        assertTrue("can't activate" in refused.message.orEmpty(), refused.message)
    }

    // CR 700.4: any creature dying gains its controller 1 life
    @Test
    fun embersGainLifeWhenACreatureDies() = scenario {
        alice.battlefield(embers, "Mountain")
        alice.hand(jolt)
        bob.battlefield(grazer)
        alice.casts(jolt, target = grazer)
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    // ---- Tlaloa, Keeper of Tides (Kopala)

    // CR 601.2f: with three players, Bob's spell targeting Alice's Merfolk costs {2} more (three Mountains)
    @Test
    fun tlaloaTaxesOpponentsSpellsTargetingHerMerfolk() = scenario(players = 3) {
        alice.battlefield(tlaloa, strider)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(jolt)
        turn(number = 2, active = bob)
        bob.casts(jolt, target = strider)
        resolveAll()
        expect {
            (0..2).count { card("Mountain", it).tapped } shouldBe 3
            strider.view.obj?.damage shouldBe 2
        }
    }

    // CR 601.2f: a spell of Bob's that targets another of Alice's creatures, not a Merfolk, costs the usual {R}
    @Test
    fun tlaloaDoesNotTaxSpellsTargetingOtherCreatures() = scenario {
        alice.battlefield(tlaloa, hulk)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(jolt)
        turn(number = 2, active = bob)
        bob.casts(jolt, target = hulk)
        resolveAll()
        expect { (0..2).count { card("Mountain", it).tapped } shouldBe 1 }
    }

    // CR 602.2b, 601.2f: Bob's tap ability targeting Alice's Merfolk costs {2} more as well; with two lands he pays it
    @Test
    fun tlaloaTaxesOpponentsAbilitiesTargetingHerMerfolk() = scenario(players = 3) {
        alice.battlefield(tlaloa, strider)
        bob.battlefield(pinger, "Mountain", "Mountain")
        turn(number = 2, active = bob)
        bob.activates(pinger, target = strider)
        payIfAsked()
        resolveAll()
        expect {
            card("Mountain", 0).tapped shouldBe true
            card("Mountain", 1).tapped shouldBe true
            strider.view.obj?.damage shouldBe 1
        }
    }

    // ---- Siren Gale-Quieter (Siren Stormtamer)

    // CR 701.6a: Bob's activated ability targeting Alice is countered and deals no damage
    @Test
    fun sirenCountersAnAbilityTargetingItsController() = scenario {
        alice.battlefield(siren, "Island")
        bob.battlefield(pinger)
        turn(number = 2, active = bob)
        bob.activates(pinger, target = "alice")
        bob.passes()
        alice.activates(siren)
        targetStackItem()
        resolveAll()
        expect {
            alice.life shouldBe 20
            alice.graveyard has siren
        }
    }

    // CR 701.6a, 115.1: a spell targeting a creature Alice controls is countered
    @Test
    fun sirenCountersASpellTargetingACreatureItsControllerControls() = scenario {
        alice.battlefield(siren, hulk, "Island")
        bob.battlefield("Mountain")
        bob.hand(jolt)
        turn(number = 2, active = bob)
        bob.casts(jolt, target = hulk)
        bob.passes()
        alice.activates(siren)
        targetStackItem()
        resolveAll()
        expect {
            bob.graveyard has jolt
            hulk.view.obj?.damage shouldBe 0
        }
    }

    // CR 115.1, 601.2c: a spell of Bob's targeting Carol targets neither Alice nor a creature she controls: no legal target for the Siren
    @Test
    fun sirenCantCounterASpellTargetingAnotherPlayer() = scenario(players = 3) {
        alice.battlefield(siren, "Island")
        bob.battlefield("Mountain")
        bob.hand(jolt)
        turn(number = 2, active = bob)
        bob.casts(jolt, target = "carol")
        while (state.priority.holder != alice.id) passPriority()
        assertFailsWith<IllegalArgumentException> { alice.activates(siren, target = jolt) }
    }

    // ---- Velis, Cunning Castaway (Jace, Cunning Castaway)

    // CR 704.5i (at 0 loyalty it dies before the ability resolves), 707.2 + 608.2h (the copies use its last known copiable values), 707.9b
    // (not legendary: both stay, CR 704.5j), 306.5b (each enters with its printed loyalty, 3)
    @Test
    fun velisMinusFiveCopiesItAsItLastExisted() = scenario {
        alice.battlefield(velis, counters = listOf(CounterKind.Loyalty to 5))
        alice.activates(velis, ability = 2)
        resolveAll()
        assertTrue(pending !is Decision.LegendRule)
        val copies = tokens(velis)
        assertEquals(2, copies.size)
        expect {
            alice.graveyard has velis
            copies.forEach { CardRef(it, "copy").counters(CounterKind.Loyalty) shouldBe 3 }
        }
    }
}
