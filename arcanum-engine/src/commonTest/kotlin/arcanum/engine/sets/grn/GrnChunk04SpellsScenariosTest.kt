package arcanum.engine.sets.grn

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.LtrPlain
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** GRN chunk 04, played: a surveil looking at more cards, a draw replaced by a look, permissions to cast exiled cards and the top of your
 * library with play from hand forbidden, a counter that damages the spell's controller, self-inflicted damage, switched power and
 * toughness, keywords for the rest of the game before an extra turn that loses, mana whose spending adds a counter. The cards are
 * invented, with the real cards' oracle text. */
class GrnChunk04SpellsScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val watch = Cards.invent("Heightened Watch", "{1}{U}", "Enchantment", """
        You may look at an additional two cards each time you surveil.
        Exile this enchantment: Shuffle your graveyard into your library.
    """)
    private val bestiary = Cards.invent("Grisly Bestiary", "{3}{B}{B}", "Sorcery",
        "Choose a creature card with mana value 1 in your graveyard, then do the same for creature cards with mana value 2 and 3. Return those cards to the battlefield.")
    private val tinkering = Cards.invent("Frenzied Tinkering", "{3}{R}", "Enchantment", """
        You may look at the top card of your library any time.
        You may play lands and cast spells from the top of your library.
        You can't play lands or cast spells from your hand.
        {3}{R}: Destroy this enchantment.
    """)
    private val glory = Cards.invent("Last Glory", "{1}{R}{W}", "Instant",
        "Creatures you control gain indestructible. Take an extra turn after this one. At the beginning of that turn's end step, you lose the game.")
    private val rebuke = Cards.invent("Ionic Rebuke", "{1}{U}{R}", "Instant", "Counter target spell. Ionic Rebuke deals 2 damage to that spell's controller.")
    private val shields = Cards.invent("Linked Shields", "{3}{G}{W}", "Instant",
        "Untap all creatures you control. They gain hexproof and indestructible until end of turn. (They can't be the targets of spells or abilities your opponents control. Damage and effects that say \"destroy\" don't destroy them.)")
    private val strike = Cards.invent("Verdict Strike", "{R}{W}", "Instant", "Target creature deals damage to itself equal to its power.")
    private val treachery = Cards.invent("Memory Treachery", "{1}{U}{B}", "Sorcery", """
        Exile all opponents' graveyards. You may cast spells from among those cards this turn, and mana of any type can be spent to cast them. At the beginning of the next end step, if any of those cards remain exiled, return them to their owners' graveyards.
        Exile Memory Treachery.
    """)
    private val uprising = Cards.invent("Gutter Uprising", "{2}{B}{G}", "Sorcery",
        "Creatures you control gain deathtouch until end of turn. Then target creature you control fights target creature you don't control. (Each deals damage equal to its power to the other.)")
    private val lich = Cards.invent("Deepvault Lich", "{3}{B}{G}", "Creature — Zombie Elf Shaman", """
        If you would draw a card, instead look at the top three cards of your library, then put one into your hand and the rest into your graveyard.
        Pay 4 life: This creature gains indestructible until end of turn. Tap it.
    """, "4/3")
    private val upendDevise = Cards.inventFaces("Split",
        face("Upend", "{U/R}", "Instant", "Switch the power and toughness of each of up to two target creatures until end of turn.", null, null, null),
        face("Devise", "{4}{U}{R}", "Instant",
            "Search your library for an instant card and/or a sorcery card, reveal them, put them into your hand, then shuffle.", null, null, null))
    private val forum = Cards.invent("Conclave Forum", null, "Land", """
        {T}: Add {C}.
        {1}, {T}: Add one mana of any color. If that mana is spent on a multicolored creature spell, that creature enters with an additional +1/+1 counter on it.
    """)
    private val glance = Cards.invent("Murky Glance", "{U}", "Instant", "Surveil 1.")
    private val study = Cards.invent("Twofold Study", "{1}{U}", "Sorcery", "Draw two cards.")
    private val spark = Cards.invent("Unstoppable Spark", "{R}", "Instant", """
        This spell can't be countered.
        Unstoppable Spark deals 2 damage to any target.
    """)
    private val vigil = Cards.invent("Vigil Acolyte", "{1}{W}", "Creature — Human Cleric", "Lifelink", "2/4")
    private val adept = Cards.invent("Gatewarden Adept", "{G}{W}", "Creature — Human Soldier", "", "2/2")
    private val surge = Cards.invent("Brute Surge", "{R}", "Instant", "Target creature gets +2/+0 until end of turn.")

    // CR 614.1a, 701.25a: Alice applies the Watch, so her surveil 1 looks at three cards: two go to her graveyard, one stays on top
    @Test
    fun watchLooksAtTwoMoreCardsWhenSurveilling() = scenario {
        alice.battlefield(watch)
        alice.hand(glance)
        alice.library(LtrPlain.bear, LtrPlain.ogre, LtrPlain.elf, LtrPlain.giant)
        alice.castsWithoutCosts(glance)
        resolve()
        decision<Decision.May>()
        answer(Answer.YesNo(true))
        assertEquals(3, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(LtrPlain.ogre, LtrPlain.elf)
        resolveAll()
        expect {
            alice.graveyard has LtrPlain.ogre
            alice.graveyard has LtrPlain.elf
            alice.library.size shouldBe 2
            alice.library.names.first() shouldBe LtrPlain.bear
        }
    }

    // "You may": declined, the surveil looks at its one card; CR 701.24a: exiling the Watch shuffles Alice's graveyard into her library
    @Test
    fun watchDeclinedLooksAtOneAndExilesToShuffleTheGraveyardBack() = scenario {
        alice.battlefield(watch)
        alice.hand(glance)
        alice.library(LtrPlain.bear, LtrPlain.ogre)
        alice.castsWithoutCosts(glance)
        resolve()
        answer(Answer.YesNo(false))
        assertEquals(1, decision<Decision.ChooseObjects>().options.size)
        alice.chooses(LtrPlain.bear)
        resolveAll()
        expect { alice.graveyard has LtrPlain.bear }
        alice.activates(watch)
        resolveAll()
        expect {
            alice.exile has watch
            alice.graveyard.size shouldBe 0
            alice.library.size shouldBe 3
        }
    }

    // CR 608.2c, 608.2d: one creature card of each mana value 1, 2 and 3 chosen from Alice's graveyard, then all returned
    @Test
    fun bestiaryReturnsOneCreatureCardOfEachManaValue() = scenario {
        alice.graveyard(LtrPlain.elf, LtrPlain.bear, LtrPlain.knight, LtrPlain.ogre, LtrPlain.giant)
        alice.hand(bestiary)
        alice.castsWithoutCosts(bestiary)
        playOut(LtrPlain.elf, LtrPlain.knight, LtrPlain.ogre)
        expect {
            alice.battlefield has LtrPlain.elf
            alice.battlefield has LtrPlain.knight
            alice.battlefield has LtrPlain.ogre
            alice.graveyard has LtrPlain.bear
            alice.graveyard has LtrPlain.giant
        }
    }

    // a mana value with no creature card is skipped; the others still return
    @Test
    fun bestiaryReturnsWhatThereIs() = scenario {
        alice.graveyard(LtrPlain.elf, LtrPlain.bear, LtrPlain.giant)
        alice.hand(bestiary)
        alice.castsWithoutCosts(bestiary)
        playOut(LtrPlain.elf, LtrPlain.bear)
        expect {
            alice.battlefield has LtrPlain.elf
            alice.battlefield has LtrPlain.bear
            alice.graveyard has LtrPlain.giant
        }
    }

    // CR 305.2, 601.2: with the Tinkering Alice can't play the land or cast the spell in her hand, but may cast the top card of her library;
    // destroyed by its own ability, her hand is playable again
    @Test
    fun tinkeringPlaysFromTheTopOfTheLibraryOnly() = scenario {
        alice.battlefield(tinkering, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand("Island", LtrPlain.zap)
        alice.library(LtrPlain.goblin, LtrPlain.ogre)
        val options = Engine.options(state, alice.id)
        assertTrue(options.filterIsInstance<Input.PlayLand>().none { it.card == card("Island") })
        assertTrue(options.filterIsInstance<Input.Cast>().none { it.card == card(LtrPlain.zap) })
        assertTrue(options.filterIsInstance<Input.Cast>().any { it.card == card(LtrPlain.goblin) })
        alice.casts(LtrPlain.goblin, paying = listOf("Mountain"))
        resolveAll()
        expect { alice.battlefield has LtrPlain.goblin }
        alice.activates(tinkering, paying = listOf("Mountain#1", "Mountain#2", "Mountain#3", "Mountain#4"))
        resolveAll()
        expect { alice.graveyard has tinkering }
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.PlayLand>().any { it.card == card("Island") })
    }

    // CR 611.2c: the creatures Alice controls as it resolves gain indestructible for the rest of the game, one entering later doesn't;
    // CR 500.7: she takes the extra turn and, CR 603.7, loses at the beginning of its end step
    @Test
    fun lastGloryProtectsThenTheExtraTurnLoses() = scenario {
        alice.battlefield(LtrPlain.bear)
        alice.hand(glory, LtrPlain.ogre)
        alice.library(LtrPlain.elf, LtrPlain.elf, LtrPlain.elf)
        bob.library(LtrPlain.elf, LtrPlain.elf)
        alice.castsWithoutCosts(glory)
        resolveAll()
        alice.castsWithoutCosts(LtrPlain.ogre)
        resolveAll()
        expect {
            LtrPlain.bear hasKeyword Keyword.Indestructible
            LtrPlain.ogre lacksKeyword Keyword.Indestructible
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(alice.id, state.turn.active)
        expect { LtrPlain.bear hasKeyword Keyword.Indestructible }
        assertFalse(state.player(alice.id).lost)
        advanceTo(TurnStep.End, turn = 2)
        resolveAll()
        assertTrue(state.player(alice.id).lost)
    }

    // CR 701.6a: Carol's spell is countered and Carol, its controller (not Bob), is dealt 2 damage
    @Test
    fun rebukeCountersAndDamagesThatSpellsController() = scenario(players = 3) {
        turn(active = carol)
        carol.hand(LtrPlain.zap)
        alice.hand(rebuke)
        carol.castsWithoutCosts(LtrPlain.zap, target = "alice")
        alice.castsWithoutCosts(rebuke, target = LtrPlain.zap)
        resolveAll()
        expect {
            carol.graveyard has LtrPlain.zap
            alice.graveyard has rebuke
        }
        assertEquals(20, alice.life)
        assertEquals(20, bob.life)
        assertEquals(18, carol.life)
    }

    // CR 101.2, 608.2b: a spell that can't be countered is still a legal target: nothing is countered, but its controller is dealt 2 damage
    @Test
    fun rebukeDamagesEvenWhenTheSpellCantBeCountered() = scenario {
        bob.hand(spark)
        alice.hand(rebuke)
        bob.castsWithoutCosts(spark, target = "alice")
        alice.castsWithoutCosts(rebuke, target = spark)
        resolveAll()
        assertEquals(18, alice.life)
        assertEquals(18, bob.life)
    }

    // CR 611.2c: the creatures Alice controls as it resolves untap and gain hexproof and indestructible until end of turn; one entering
    // later doesn't, nor do Bob's; CR 514.2: it ends with the turn
    @Test
    fun shieldsUntapAndProtectYourCreaturesThisTurn() = scenario {
        alice.battlefield(LtrPlain.bear, LtrPlain.ogre, tapped = true)
        alice.hand(shields, LtrPlain.elf)
        alice.library(LtrPlain.giant, LtrPlain.giant)
        bob.battlefield(LtrPlain.orc, tapped = true)
        bob.library(LtrPlain.giant, LtrPlain.giant)
        alice.castsWithoutCosts(shields)
        resolveAll()
        alice.castsWithoutCosts(LtrPlain.elf)
        resolveAll()
        expect {
            LtrPlain.bear.tapped shouldBe false
            LtrPlain.ogre.tapped shouldBe false
            LtrPlain.orc.tapped shouldBe true
            LtrPlain.bear hasKeyword Keyword.Hexproof
            LtrPlain.ogre hasKeyword Keyword.Indestructible
            LtrPlain.elf lacksKeyword Keyword.Hexproof
            LtrPlain.orc lacksKeyword Keyword.Indestructible
        }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { LtrPlain.bear lacksKeyword Keyword.Hexproof }
    }

    // CR 120.3, 608.2h: the target creature is the source of the damage to itself: the 3/3 dies; the 2/4 survives and, with lifelink, its
    // controller gains 2 (CR 702.15b)
    @Test
    fun strikeMakesTheCreatureDamageItself() = scenario {
        bob.battlefield(LtrPlain.ogre, vigil)
        alice.hand(strike, strike)
        alice.castsWithoutCosts(strike, target = LtrPlain.ogre)
        resolveAll()
        alice.castsWithoutCosts(strike, target = vigil)
        resolveAll()
        expect {
            bob.graveyard has LtrPlain.ogre
            vigil.view.obj?.damage shouldBe 2
        }
        assertEquals(22, bob.life)
    }

    // CR 601.2a, 609.4b: Alice casts Bob's exiled instant with an Island (mana of any type); CR 400.3: it goes to Bob's graveyard; CR 305.9:
    // the land among them can't be played; CR 603.7c: at the end step the cards still exiled return to their owners' graveyards; Alice's
    // own graveyard isn't exiled, the spell exiles itself
    @Test
    fun treacheryCastsOpponentsCardsThenReturnsTheRest() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Swamp")
        alice.hand(treachery)
        alice.graveyard(LtrPlain.bear)
        bob.graveyard(LtrPlain.zap, LtrPlain.ogre, "Mountain")
        carol.graveyard(LtrPlain.doom)
        alice.casts(treachery, paying = listOf("Island", "Island#1", "Swamp"))
        resolveAll()
        expect {
            bob.exile has LtrPlain.zap
            bob.exile has LtrPlain.ogre
            bob.exile has "Mountain"
            carol.exile has LtrPlain.doom
            alice.graveyard has LtrPlain.bear
            alice.exile has treachery
        }
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.PlayLand>().none { it.card == card("Mountain") })
        alice.casts(LtrPlain.zap, way = permitted(LtrPlain.zap), target = "carol", paying = listOf("Island#2"))
        resolveAll()
        expect { bob.graveyard has LtrPlain.zap }
        assertEquals(18, carol.life)
        advanceTo(TurnStep.End)
        expect { stack.size shouldBe 1 }
        resolveAll()
        expect {
            bob.graveyard has LtrPlain.ogre
            bob.graveyard has "Mountain"
            carol.graveyard has LtrPlain.doom
            bob.exile.size shouldBe 0
            carol.exile.size shouldBe 0
        }
    }

    // CR 603.4: no card left in exile at the end step, the delayed trigger's intervening "if" is false: it doesn't trigger at all
    @Test
    fun treacheryDoesNotTriggerWhenNoneRemainExiled() = scenario {
        alice.battlefield("Island", "Island", "Island", "Swamp")
        alice.hand(treachery)
        bob.graveyard(LtrPlain.zap)
        alice.casts(treachery, paying = listOf("Island", "Island#1", "Swamp"))
        resolveAll()
        alice.casts(LtrPlain.zap, way = permitted(LtrPlain.zap), target = "bob", paying = listOf("Island#2"))
        resolveAll()
        assertEquals(18, bob.life)
        advanceTo(TurnStep.End)
        expect {
            stack.size shouldBe 0
            bob.graveyard has LtrPlain.zap
        }
    }

    // CR 702.2b: with deathtouch from the first sentence, Alice's 1/1 destroys the 5/5 it fights (CR 701.14a) and dies to its damage
    @Test
    fun uprisingFightsWithDeathtouch() = scenario {
        alice.battlefield(LtrPlain.elf)
        bob.battlefield(LtrPlain.giant)
        alice.hand(uprising)
        alice.castsWithoutCosts(uprising, targets = listOf(LtrPlain.elf, LtrPlain.giant))
        resolveAll()
        expect {
            bob.graveyard has LtrPlain.giant
            alice.graveyard has LtrPlain.elf
        }
    }

    // CR 614.1a, 614.11a: each of the two draws is replaced in turn: three looked at, one into Alice's hand, two into her graveyard, then
    // the next three
    @Test
    fun lichReplacesEachDraw() = scenario {
        alice.battlefield(lich)
        alice.hand(study)
        alice.library(LtrPlain.bear, LtrPlain.ogre, LtrPlain.elf, LtrPlain.giant, LtrPlain.knight, LtrPlain.goblin)
        alice.castsWithoutCosts(study)
        playOut(LtrPlain.ogre, LtrPlain.knight)
        expect {
            alice.hand has LtrPlain.ogre
            alice.hand has LtrPlain.knight
            alice.hand.size shouldBe 2
            alice.graveyard has LtrPlain.bear
            alice.graveyard has LtrPlain.elf
            alice.graveyard has LtrPlain.giant
            alice.graveyard has LtrPlain.goblin
            alice.library.size shouldBe 0
        }
    }

    // CR 614.11: the draw is replaced even with no card in the library; no card was drawn, so Alice doesn't lose (CR 704.5b)
    @Test
    fun lichWithAnEmptyLibraryDoesNotLose() = scenario {
        alice.battlefield(lich)
        alice.hand(LtrPlain.notes)
        alice.castsWithoutCosts(LtrPlain.notes)
        playOut()
        assertFalse(state.player(alice.id).lost)
        expect { alice.graveyard has LtrPlain.notes }
    }

    // CR 613.4c, 613.4d: the switch applies after the +2/+0 (layer 7c before 7d) whatever their timestamps: the 1/2 becomes 2/1, then with
    // the later +2/+0 it is 3/2 switched, 2/3 (not 4/1); the 3/3 stays 3/3
    @Test
    fun upendSwitchesUpToTwoCreatures() = scenario {
        alice.battlefield(LtrPlain.wizard, LtrPlain.ogre)
        alice.hand(upendDevise, surge)
        alice.castsWithoutCosts(upendDevise, targets = listOf(LtrPlain.wizard, LtrPlain.ogre))
        resolveAll()
        expect {
            LtrPlain.wizard.power shouldBe 2
            LtrPlain.wizard.toughness shouldBe 1
            LtrPlain.ogre.power shouldBe 3
        }
        alice.castsWithoutCosts(surge, target = LtrPlain.wizard)
        resolveAll()
        expect {
            LtrPlain.wizard.power shouldBe 2
            LtrPlain.wizard.toughness shouldBe 3
        }
    }

    // CR 701.23a: an instant card and a sorcery card found and put into Alice's hand, the creature cards left
    @Test
    fun deviseFindsAnInstantAndASorcery() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Mountain", "Mountain")
        alice.hand(upendDevise)
        alice.library(LtrPlain.bear, LtrPlain.zap, LtrPlain.notes, LtrPlain.ogre)
        alice.casts(upendDevise, way = CastWay(face = 1))
        playOut(LtrPlain.zap, LtrPlain.notes)
        expect {
            alice.hand has LtrPlain.zap
            alice.hand has LtrPlain.notes
            alice.library.size shouldBe 2
            alice.graveyard has upendDevise
        }
    }

    // CR 106.6, 614.1c: the Forum's colored mana spent on a multicolored creature spell: the creature enters with an additional counter
    @Test
    fun forumManaGivesAMulticoloredCreatureACounter() = scenario {
        alice.battlefield(forum, "Plains", "Plains")
        alice.hand(adept)
        alice.activates(forum, ability = 1, paying = listOf("Plains"), color = Color.Green)
        alice.casts(adept)
        resolveAll()
        expect {
            alice.battlefield has adept
            adept.counters(p1p1) shouldBe 1
        }
    }

    // CR 106.6: spent on a one-colored creature spell, the mana gives nothing
    @Test
    fun forumManaGivesAOneColoredCreatureNothing() = scenario {
        alice.battlefield(forum, "Plains", "Plains")
        alice.hand(LtrPlain.bear)
        alice.activates(forum, ability = 1, paying = listOf("Plains"), color = Color.Green)
        alice.casts(LtrPlain.bear)
        resolveAll()
        expect {
            alice.battlefield has LtrPlain.bear
            LtrPlain.bear.counters(p1p1) shouldBe 0
        }
    }
}
