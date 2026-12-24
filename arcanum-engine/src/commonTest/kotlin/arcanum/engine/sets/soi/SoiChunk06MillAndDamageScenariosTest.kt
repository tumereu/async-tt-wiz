package arcanum.engine.sets.soi

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.soi.Soi.dirge
import arcanum.engine.sets.soi.Soi.drudge
import arcanum.engine.sets.soi.Soi.fenHeron
import arcanum.engine.sets.soi.Soi.hauler
import arcanum.engine.sets.soi.Soi.lantern
import arcanum.engine.sets.soi.Soi.sentry
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Shadows over Innistrad chunk 06 in play: milled cards counted however many a replacement made of one, what was really dealt damage "this way", damage
 * doubled to you and to one creature, and spells cast while an ability resolves.
 */
class SoiChunk06MillAndDamageScenariosTest {
    private val reproach = Cards.invent("Necromancer's Reproach", "{X}{B}", "Sorcery",
        "Mill X cards. Target player loses 2 life for each creature card put into your graveyard this way.")
    private val upright = Cards.inventFaces("Transform",
        face("Jolted Upright", "{2}{U}{U}", "Sorcery", """
            Target opponent mills thirteen cards.
            {3}{U}{U}: Put this card from your graveyard onto the battlefield transformed. Activate only as a sorcery.
        """, null, null, null),
        face("Unending Dread", null, "Creature — Nightmare", """
            Skulk (This creature can't be blocked by creatures with greater power.)
            When this creature deals combat damage to a player, return it to its owner's hand.
        """, "1/1", null, "U"))
    private val entomologist = Cards.inventFaces("Transform",
        face("Misguided Entomologist", "{3}{U}", "Creature — Human Insect", """
            Flying
            At the beginning of your upkeep, mill a card. If an instant or sorcery card was milled this way, transform this creature. (To mill a card, put the top card of your library into your graveyard.)
        """, "3/2", null, null),
        face("Gorged Specimen", null, "Creature — Insect Horror", "Flying", "5/4", null, "U"))
    private val unease = Cards.invent("Skittering Unease", "{2}{G}", "Enchantment", """
        At the beginning of your upkeep, you may mill two cards. (You may put the top two cards of your library into your graveyard.)
        Whenever one or more land cards are put into your graveyard from anywhere for the first time each turn, create a 1/1 green Insect creature token.
    """)
    private val distillate = Cards.invent("Vile Distillate", "{B}", "Enchantment",
        "{B}, Pay 1 life, Mill a card, Discard a card, Sacrifice this enchantment: Destroy target creature.")
    private val vat = Cards.invent("Thinker in a Vat", "{2}", "Artifact", """
        {1}, {T}: Put a charge counter on this artifact, then you may cast an instant or sorcery spell with mana value equal to the number of charge counters on this artifact from your hand without paying its mana cost.
        {3}, {T}, Remove X charge counters from this artifact: Scry X.
    """)
    private val ismere = Cards.invent("Ismere, Keeper of Riddles", "{3}{U}{U}", "Legendary Planeswalker — Jace", """
        [+1]: Scry 1, then draw a card.
        [−2]: Return target creature to its owner's hand.
        [−8]: You get an emblem with "Whenever an opponent casts their first spell each turn, counter that spell."
    """, loyalty = "5")
    private val scourger = Cards.invent("Dawnlit Scourger", "{2}{R}{R}", "Creature — Angel", """
        Flying, haste
        If a source would deal damage to you, it deals double that damage to you instead.
        If a source would deal damage to this creature, it deals double that damage to this creature instead.
    """, "4/9")
    private val cinders = Cards.invent("Cinders from Inside", "{X}{R}", "Sorcery",
        "Cinders from Inside deals X damage to any target. If a creature is dealt damage this way, it loses indestructible until end of turn. If that creature would die this turn, exile it instead.")
    private val insights = Cards.invent("Delirious Insights", "{1}{U}{R}", "Enchantment",
        "At the beginning of each player's end step, that player draws a card. If the player is your opponent and has four or more cards in hand, this enchantment deals 2 damage to that player.")
    private val bridle = Cards.invent("Bridle the Tempest", "{2}{R}", "Enchantment",
        "Whenever you cast an instant or sorcery spell from your hand, you may cast target card with the same name as that spell from your graveyard. (You still pay its costs.)")
    private val cairnstone = Cards.invent("Tainted Cairnstone", "{2}", "Artifact", """
        This artifact enters tapped.
        {T}: Choose a color of a card in your graveyard. Add one mana of that color.
    """)
    private val sorel = Cards.invent("Sorel, Bleak Adversary", "{4}{W}{B}", "Legendary Planeswalker — Sorin", """
        [+1]: Reveal the top card of your library and put that card into your hand. Each opponent loses life equal to its mana value.
        [−X]: Sorel deals X damage to target creature or planeswalker and you gain X life.
        [−9]: Create a number of 1/1 black Vampire Knight creature tokens with lifelink equal to the highest life total among all players.
    """, loyalty = "6")
    private val seraph = Cards.invent("Emberedge Seraph", "{4}{R}{R}", "Creature — Angel", """
        Flying
        Whenever a source an opponent controls deals damage to you or a permanent you control, you may have this creature deal 1 damage to that source's controller.
    """, "4/4")

    private val doubler = Cards.invent("Tide Doubler", "{2}{U}", "Creature — Merfolk", "If an opponent would mill one or more cards, they mill twice that many cards instead.", "1/4")
    private val focus = Cards.invent("Splintered Focus", "{1}", "Artifact", "Pay 1 life: Mill a card.")
    private val idol = Cards.invent("Cracked Reliquary Idol", "{4}", "Artifact Creature — Golem", "Indestructible", "2/4")
    private val bulwark = Cards.invent("Wardstone Bulwark", "{4}{W}", "Creature — Wall", """
        Indestructible
        All damage that would be dealt to you and other permanents you control is dealt to this creature instead.
    """, "0/3")
    private val ember = Cards.invent("Hearth Ember", "{R}", "Instant", "Hearth Ember deals 2 damage to any target. If a player is dealt damage this way, scry 1.")
    private val fuse = Cards.invent("Sparked Fuse", "{R}", "Instant", "Sparked Fuse deals 2 damage to any target.")
    private val blaze = Cards.invent("Quarter Blaze", "{R}", "Sorcery", "Quarter Blaze deals 1 damage to each creature and each player.")
    private val vesper = Cards.invent("Whispered Vesper", "{W}", "Instant", "You gain 1 life.")
    private val hush = Cards.invent("Hushed Word", "{U}", "Instant", "Counter target spell.")
    private val requiem = Cards.invent("Muted Requiem", "{1}{B}", "Sorcery", "Each opponent loses 2 life.")
    private val omen = Cards.invent("Threefold Omen", "{2}{B}", "Sorcery", "Each opponent loses 3 life.")
    private val pyrelight = Cards.invent("Funeral Pyrelight", "{R}", "Sorcery", "Choose a color of a card in your graveyard. Add three mana of that color.")
    private val rust = Cards.invent("Creeping Verdigris", "{R}", "Instant", "Destroy target artifact.")

    private val charge = CounterKind.Named("charge")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.face(name: String): Int? = state.obj(card(name))?.face
    private fun Scenario.lives(): List<Int> = players.map { it.life }

    // ---- Mill (CR 701.17)

    // CR 107.3a, 119.3: twice the number of creature cards among the X milled; the card milled that isn't one doesn't count, nor one milled before
    @Test
    fun reproachCountsTheCreatureCardsItMilled() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 4))
        alice.hand(reproach)
        alice.graveyard(drudge)
        alice.library(hauler, lantern, sentry, drudge)
        alice.casts(reproach, target = "carol", x = 3)
        resolveAll()
        assertEquals(listOf(20, 20, 16), lives())
        expect { alice.library.names shouldBe listOf<String?>(drudge) }
    }

    // CR 113.6m, 712.11a: the sorcery card enters with its back face up, a creature; CR 712.6a: back in its owner's hand it is the sorcery card again
    @Test
    fun theDreadRisesFromTheGraveyardAndReturnsToTheHand() = scenario {
        alice.battlefield(*lands("Island", 9))
        alice.hand(upright)
        alice.library(*lands("Island", 4))
        bob.library(*lands("Swamp", 15))
        alice.casts(upright, target = "bob")
        resolveAll()
        expect { bob.graveyard.size shouldBe 13 }
        alice.activates(upright)
        resolveAll()
        assertEquals(1, face(upright))
        expect {
            upright.zone shouldBe Zone.Battlefield
            upright.types shouldBe listOf(CardType.Creature)
            upright.power shouldBe 1
        }
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(upright)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        expect {
            bob.life shouldBe 19
            upright.zone shouldBe Zone.Hand
        }
    }

    // CR 701.17d: when a replacement made it mill two cards, "a card was milled this way" is about either of them: the sorcery card under the land counts
    @Test
    fun theEntomologistTurnsForEitherOfTwoMilledCards() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(entomologist)
        alice.library("Island", dirge, "Island")
        bob.battlefield(doubler)
        bob.library("Swamp")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals(1, face(entomologist))
        expect { alice.graveyard.names shouldBe listOf<String?>("Island", dirge) }
    }

    @Test
    fun theEntomologistStaysWhenNeitherOfTwoMilledCardsIsASpell() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(entomologist)
        alice.library("Island", drudge, dirge)
        bob.battlefield(doubler)
        bob.library("Swamp")
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        assertEquals(0, face(entomologist))
        expect { alice.graveyard.size shouldBe 2 }
    }

    // CR 603.2c: the two land cards are put there together, one event: one Insect; land cards later that turn aren't the first time; the next turn's are
    @Test
    fun theUneaseHatchesOneInsectEachTurn() = scenario {
        fun insects() = alice.battlefield.names.count { it == "Insect Token" }
        turn(number = 2, active = bob)
        alice.battlefield(unease, focus)
        alice.library(*lands("Forest", 6))
        bob.library(*lands("Island", 3))
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        may(true)
        resolveAll()
        assertEquals(1, insects())
        alice.activates(focus)
        resolveAll()
        assertEquals(1, insects())
        expect { alice.graveyard.size shouldBe 3 }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        bob.passes()
        alice.activates(focus)
        resolveAll()
        assertEquals(2, insects())
    }

    // CR 601.2h, 602.2b: a card milled as a cost leaves the library last, after the discard is chosen; everything is paid before the ability resolves
    @Test
    fun theDistillateIsPaidForInFiveParts() = scenario {
        alice.battlefield(distillate, "Swamp")
        alice.hand(lantern, dirge)
        alice.library("Forest")
        bob.battlefield(hauler)
        alice.activates(distillate, target = hauler)
        assertEquals(2, decision<Decision.ChooseObjects>().options.size)
        expect { alice.library.size shouldBe 1 }
        alice.chooses(lantern)
        payIfAsked()
        expect {
            alice.life shouldBe 19
            alice.graveyard.names.toSet() shouldBe setOf<String?>("Forest", lantern, distillate)
            alice.hand.names shouldBe listOf<String?>(dirge)
            bob.battlefield has hauler
        }
        resolveAll()
        expect { bob.graveyard has hauler }
    }

    // CR 118.3, 701.17b: a player can't mill more cards than their library has, nor discard a card they don't have, so the cost can't be paid
    @Test
    fun theDistillateNeedsACardToMillAndOneToDiscard() {
        fun canActivate(library: List<String>, hand: List<String>): Boolean {
            var can = false
            scenario {
                alice.battlefield(distillate, "Swamp")
                alice.library(*library.toTypedArray())
                alice.hand(*hand.toTypedArray())
                bob.battlefield(hauler)
                can = Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(distillate) }
            }
            return can
        }
        assertEquals(true, canActivate(library = listOf("Forest"), hand = listOf(lantern)))
        assertEquals(false, canActivate(library = emptyList(), hand = listOf(lantern)))
        assertEquals(false, canActivate(library = listOf("Forest"), hand = emptyList()))
    }

    // ---- Spells cast while an ability resolves (CR 608.2g)

    // CR 608.2c, 601.3e: the counter goes on first, so the spell's mana value is 2, neither 1 nor 3, and a creature spell isn't one; a sorcery on Bob's turn
    @Test
    fun theVatThinksOfASpellOfItsNewSize() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(vat, counters = listOf(charge to 1))
        alice.battlefield("Island")
        alice.hand(dirge, requiem, omen, drudge)
        bob.passes()
        alice.activates(vat)
        resolveAll()
        assertEquals(listOf(card(requiem)), decision<Decision.ChooseObjects>().options)
        alice.chooses(requiem)
        resolveAll()
        expect {
            vat.counters(charge) shouldBe 2
            bob.life shouldBe 18
            alice.graveyard has requiem
        }
    }

    // CR 608.2h: gone before its ability resolves, it gets no counter: the counters it last had count
    @Test
    fun theVatDestroyedInResponseThinksOfItsLastSize() = scenario {
        alice.battlefield(vat, counters = listOf(charge to 1))
        alice.battlefield("Island")
        alice.hand(dirge, requiem)
        bob.battlefield("Mountain")
        bob.hand(rust)
        alice.activates(vat)
        alice.passes()
        bob.casts(rust, target = vat)
        resolveAll()
        assertEquals(listOf(card(dirge)), decision<Decision.ChooseObjects>().options)
        alice.chooses()
        resolveAll()
        expect { bob.life shouldBe 20; alice.hand.size shouldBe 2 }
    }

    // CR 201.2a, 608.2h: the name that spell had, though it was countered meanwhile; the namesake in the graveyard is the only target. It is cast for its cost,
    // a sorcery too (CR 608.2g), and doesn't set the ability off again: it wasn't cast from the hand
    @Test
    fun theBridleCastsTheNamesakeOfACounteredSpell() = scenario {
        alice.battlefield(bridle, "Swamp", "Swamp")
        alice.hand(dirge)
        alice.graveyard(dirge, requiem)
        val namesake = card(dirge, zone = Zone.Graveyard)
        bob.battlefield("Island")
        bob.hand(hush)
        alice.casts(dirge)
        (pending as? Decision.Targets)?.let {
            assertEquals(listOf<TargetRef>(TargetRef.Object(namesake)), it.options)
            answer(Answer.Targets(it.options))
        }
        alice.passes()
        bob.casts(hush, target = dirge)
        resolveAll()
        assertEquals(listOf(20, 20), lives())
        may(true)
        payIfAsked()
        assertNull(state.obj(namesake))
        resolveAll()
        assertEquals(listOf(19, 19), lives())
        expect {
            alice.graveyard.names.count { it == dirge } shouldBe 2
            card("Swamp", 0).tapped shouldBe true
            card("Swamp", 1).tapped shouldBe true
        }
    }

    // CR 603.2: "their first spell each turn" is each opponent's own: Carol's is countered too though Bob cast one before; Bob's second isn't
    @Test
    fun ismeresEmblemCountersTheFirstSpellOfEachOpponent() = scenario(players = 3) {
        alice.battlefield(ismere, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield("Plains")
        alice.hand(vesper)
        bob.battlefield("Plains", "Plains")
        bob.hand(vesper, vesper)
        carol.battlefield("Plains")
        carol.hand(vesper)
        alice.activates(ismere, ability = 2)
        resolveAll()
        alice.casts(vesper)
        resolveAll()
        assertEquals(listOf(21, 20, 20), lives())
        alice.passes()
        bob.casts(vesper)
        resolveAll()
        alice.passes()
        bob.passes()
        carol.casts(vesper)
        resolveAll()
        assertEquals(listOf(21, 20, 20), lives())
        alice.passes()
        bob.casts(vesper)
        resolveAll()
        assertEquals(listOf(21, 21, 20), lives())
    }

    // ---- Damage

    // CR 614.1a, 701.10g, 120.7: any source's damage, your own spell's too, to you and to this creature; not to your other creatures or the other players
    @Test
    fun theScourgerDoublesWhatIsDealtToYouAndToIt() = scenario(players = 3) {
        alice.battlefield(scourger, hauler, "Mountain")
        alice.hand(blaze)
        bob.battlefield(idol)
        alice.casts(blaze)
        resolveAll()
        assertEquals(listOf(18, 19, 19), lives())
        expect {
            scourger.view.obj?.damage shouldBe 2
            hauler.view.obj?.damage shouldBe 1
            idol.view.obj?.damage shouldBe 1
        }
    }

    // CR 702.12b, 704.5g, 614.1a: indestructible no more, the creature would die of that damage and is exiled instead
    @Test
    fun theCindersExileAnIndestructibleCreature() = scenario {
        alice.battlefield(*lands("Mountain", 5))
        alice.hand(cinders)
        bob.battlefield(idol)
        alice.casts(cinders, target = idol, x = 4)
        resolveAll()
        expect {
            idol.zone shouldBe Zone.Exile
            bob.life shouldBe 20
        }
    }

    // CR 614.9, 608.2c: aimed at Bob, the damage was dealt to his Bulwark instead: that is the creature dealt damage this way
    @Test
    fun theCindersExileTheCreatureTheDamageWasRedirectedTo() = scenario {
        alice.battlefield(*lands("Mountain", 4))
        alice.hand(cinders)
        bob.battlefield(bulwark)
        alice.casts(cinders, target = "bob", x = 3)
        resolveAll()
        expect {
            bulwark.zone shouldBe Zone.Exile
            bob.life shouldBe 20
        }
    }

    // CR 120.8: a source that would deal 0 damage deals none, so no creature is dealt damage this way
    @Test
    fun theCindersForNothingLeaveTheCreatureIndestructible() = scenario {
        alice.battlefield("Mountain")
        alice.hand(cinders)
        bob.battlefield(idol)
        alice.casts(cinders, target = idol, x = 0)
        resolveAll()
        expect { idol hasKeyword Keyword.Indestructible }
    }

    // CR 614.9, 608.2c: Bob was the target, but his Bulwark was dealt the damage, not a player: no scry; Carol was dealt it
    @Test
    fun theEmberScriesOnlyIfAPlayerWasReallyDealtTheDamage() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(ember, ember)
        alice.library("Forest", "Swamp")
        bob.battlefield(bulwark)
        alice.casts(ember, target = "bob")
        resolveAll()
        assertNull(pending)
        assertEquals(listOf(20, 20, 20), lives())
        alice.casts(ember, target = "carol")
        resolveAll()
        assertEquals(listOf(card("Forest")), decision<Decision.ChooseObjects>().options)
        alice.chooses("Forest")
        resolveAll()
        assertEquals(listOf(20, 20, 18), lives())
        expect { alice.library.names shouldBe listOf<String?>("Swamp", "Forest") }
    }

    // CR 513.1a, 608.2c: each player draws in their own end step and the hand is counted after that; you are never dealt the damage, however many you hold
    @Test
    fun theInsightsBurnAnOpponentWhoseHandGrewToFour() = scenario(players = 3) {
        alice.battlefield(insights)
        alice.hand(*lands("Island", 5))
        bob.hand(*lands("Island", 2))
        players.forEach { it.library(*lands("Forest", 6)) }
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals(6, alice.hand.size)
        assertEquals(listOf(20, 20, 20), lives())
        advanceTo(TurnStep.End, turn = 2)
        assertEquals(3, bob.hand.size)
        resolveAll()
        assertEquals(4, bob.hand.size)
        assertEquals(listOf(20, 18, 20), lives())
        advanceTo(TurnStep.End, turn = 3)
        resolveAll()
        assertEquals(2, carol.hand.size)
        assertEquals(listOf(20, 18, 20), lives())
    }

    // CR 120.7, 608.2h: the controller of the spell that dealt the damage, though it has left the Stack; a source of your own doesn't count
    @Test
    fun theSeraphAnswersWhoeverControlledTheSource() = scenario(players = 3) {
        alice.battlefield(seraph, hauler, "Mountain")
        alice.hand(fuse)
        carol.battlefield("Mountain")
        carol.hand(fuse)
        alice.casts(fuse, target = seraph)
        resolveAll()
        assertNull(pending)
        alice.passes()
        bob.passes()
        carol.casts(fuse, target = hauler)
        resolveAll()
        may(true)
        resolveAll()
        assertEquals(listOf(20, 20, 19), lives())
    }

    // ---- Mana and tokens

    // CR 605.1a, 105.2: a mana ability, its color chosen among those of the cards in your graveyard only
    @Test
    fun theCairnstoneGivesAColorOfACardInYourGraveyard() = scenario {
        alice.battlefield(cairnstone)
        alice.graveyard(drudge, hauler, lantern)
        alice.hand(dirge)
        bob.graveyard(fenHeron)
        alice.activates(cairnstone)
        assertEquals(setOf(Color.White, Color.Black), decision<Decision.ChooseColor>().among.toSet())
        answer(Answer.ColorChoice(Color.Black))
        assertEquals(listOf<Color?>(Color.Black), alice.pool.map { it.color })
        expect { stack.isEmpty() }
        alice.casts(dirge)
        resolveAll()
        assertEquals(listOf(19, 19), lives())
    }

    // CR 105.2c, 106.5: colorless cards have no color to choose: no mana
    @Test
    fun theCairnstoneGivesNothingFromColorlessCards() = scenario {
        alice.battlefield(cairnstone)
        alice.graveyard(lantern, "Swamp")
        alice.activates(cairnstone)
        assertNull(pending)
        assertEquals(0, alice.pool.size)
        expect { cairnstone.tapped shouldBe true }
    }

    // CR 105.2c, 106.5: the same of a spell's mana as it resolves
    @Test
    fun aSpellGivesNothingFromColorlessCardsEither() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(pyrelight, pyrelight)
        alice.graveyard(lantern, "Swamp")
        alice.casts(pyrelight)
        resolveAll()
        assertNull(pending)
        assertEquals(0, alice.pool.size)
        alice.casts(pyrelight)
        resolveAll()
        assertEquals(List<Color?>(3) { Color.Red }, alice.pool.map { it.color })
    }

    // CR 119.1, 608.2h: the greatest life total of all the players as the ability resolves, an opponent's here
    @Test
    fun sorelRaisesAsManyKnightsAsTheHighestLifeTotal() = scenario(players = 3) {
        alice.life = 4
        bob.life = 3
        carol.life = 7
        alice.battlefield(sorel, counters = listOf(CounterKind.Loyalty to 9))
        alice.activates(sorel, ability = 2)
        resolveAll()
        expect {
            alice.battlefield.names shouldBe List<String?>(7) { "Vampire Knight Token" }
            "Vampire Knight Token" hasKeyword Keyword.Lifelink
        }
    }
}
