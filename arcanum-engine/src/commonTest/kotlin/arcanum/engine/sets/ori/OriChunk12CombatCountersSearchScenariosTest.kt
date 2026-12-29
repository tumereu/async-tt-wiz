package arcanum.engine.sets.ori

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Magic Origins chunk 12: forced attacks and blocks, counters, replacements, reveals, searches, set power and toughness, played. */
class OriChunk12CombatCountersSearchScenariosTest {
    private val juggernaut = Cards.invent("Ironmaul Juggernaut", "{3}", "Artifact Creature — Juggernaut",
        "This creature attacks each combat if able.\nThis creature gets +2/+0 as long as you control another artifact.", "2/3")
    private val unicorn = Cards.invent("Beckoning Unicorn", "{3}{G}", "Creature — Unicorn", "All creatures able to block this creature do so.", "2/2")
    private val spirits = Cards.invent("Votive Spirits", "{2}{W}", "Creature — Spirit",
        "Flying\nWhenever you cast an enchantment spell, put a +1/+1 counter on this creature.", "2/2")
    private val hydra = Cards.invent("Runefed Hydra", "{2}{G}", "Creature — Hydra",
        "Trample\nWhenever a player casts a spell, put a +1/+1 counter on this creature.", "1/1")
    private val seraph = Cards.invent("Seraph of the Steadfast", "{3}{W}{W}", "Creature — Angel",
        "Flying\nWhen this creature enters, put a +1/+1 counter on each creature you control with a +1/+1 counter on it.", "4/4")
    private val repository = Cards.invent("Vaelorin's Repository", "{5}", "Legendary Artifact",
        "If you would gain life, you gain twice that much life instead.\n" +
            "If you would draw a card except the first one you draw in each of your draw steps, draw two cards instead.")
    private val hellion = Cards.invent("Cinderjaw Hellion", "{3}{R}{R}", "Creature — Hellion",
        "Trample\nIf another red source you control would deal damage to a permanent or player, " +
            "it deals that much damage plus 1 to that permanent or player instead.", "4/5")
    private val strider = Cards.invent("Foldwing Strider", "{X}{X}", "Artifact Creature — Construct",
        "This creature enters with X +1/+1 counters on it.\n" +
            "When this creature dies, create a 1/1 colorless Thopter artifact creature token with flying for each +1/+1 counter on this creature.\n" +
            "{1}, {T}: Put a +1/+1 counter on this creature.", "0/0")
    private val band = Cards.invent("Spectrum Band", "{1}", "Artifact",
        "As this artifact enters, choose a color.\nWhenever you cast a spell of the chosen color, you gain 1 life.")
    private val ghast = Cards.invent("Shuffling Ghast", "{1}{B}", "Creature — Zombie", "This creature enters tapped.", "2/3")
    private val snare = Cards.invent("Dread Snare", "{3}{B}", "Sorcery",
        "Target opponent reveals their hand. You may choose a nonland card from it. If you do, that player discards that card. " +
            "If you don't, that player discards two cards.")
    private val herald = Cards.invent("Bough Herald", "{3}{G}", "Creature — Elf",
        "Trample\nWhen this creature enters, reveal the top four cards of your library. Put all Elf cards revealed this way into your hand " +
            "and the rest on the bottom of your library in any order.", "2/2")
    private val bound = Cards.invent("Primal Bound", "{1}{G}", "Enchantment",
        "{G}, Sacrifice a creature: Reveal cards from the top of your library until you reveal a creature card. " +
            "Put that card into your hand and the rest on the bottom of your library in a random order.")
    private val flare = Cards.invent("Sunlit Flare", "{W}{W}", "Instant", "Target player sacrifices an attacking or blocking creature of their choice.")
    private val erasure = Cards.invent("Boundless Erasure", "{1}{B}{B}", "Sorcery",
        "Choose a creature card name. Search target opponent's graveyard, hand, and library for any number of cards with that name and exile them. " +
            "Then that player shuffles.")
    private val lily = Cards.invent("Knight of the Pale Lily", "{W}{W}", "Creature — Human Knight",
        "First strike\nWhen this creature enters, if an opponent controls more lands than you, you may search your library for a Plains card, " +
            "put it onto the battlefield, then shuffle.", "2/2")
    private val oryx = Cards.invent("Totem-Horned Oryx", "{4}{W}", "Creature — Antelope",
        "When this creature enters, you may search your library for an Aura card, reveal it, put it into your hand, then shuffle.", "2/5")
    private val bellower = Cards.invent("Thicket Bellower", "{4}{G}{G}", "Creature — Beast",
        "When this creature enters, you may search your library for a nonlegendary green creature card with mana value 3 or less, " +
            "put it onto the battlefield, then shuffle.", "6/5")
    private val destrier = Cards.invent("Dusk Destrier", "{5}{B}", "Creature — Nightmare Horse",
        "Flying\nDusk Destrier's power and toughness are each equal to the number of Swamps you control.", "*/*")
    private val revenant = Cards.invent("Gravebound Revenant", "{4}{B}", "Creature — Spirit",
        "Flying\nGravebound Revenant's power and toughness are each equal to the number of creature cards in your graveyard.", "*/*")
    private val incarnate = Cards.invent("Wildland Incarnate", "{2}{R}{G}", "Creature — Elemental",
        "Wildland Incarnate's power is equal to the number of lands you control.", "*/4")
    private val krasis = Cards.invent("Leaping Krasis", "{1}{G}{U}", "Creature — Fish Lizard",
        "Flash\nWhen this creature enters, you may tap or untap target creature.", "3/3")

    private val boar = Cards.invent("Bramble Boar O12", "{1}{G}", "Creature — Boar", "", "2/2")
    private val ogre = Cards.invent("Quarry Ogre O12", "{3}{R}", "Creature — Ogre", "", "3/4")
    private val elf = Cards.invent("Glade Elf O12", "{G}", "Creature — Elf", "", "1/1")
    private val fenElf = Cards.invent("Fen Elf O12", "{B}", "Creature — Elf", "", "1/1")
    private val goblin = Cards.invent("Cinder Goblin O12", "{R}", "Creature — Goblin", "", "1/1")
    private val stag = Cards.invent("Dappled Stag O12", "{2}{G}", "Creature — Elk", "", "3/2")
    private val behemoth = Cards.invent("Moss Behemoth O12", "{3}{G}", "Creature — Beast", "", "4/4")
    private val huntress = Cards.invent("Ysolde of the Thorns O12", "{1}{G}", "Legendary Creature — Elf", "", "2/2")
    private val trinket = Cards.invent("Dull Trinket O12", "{1}", "Artifact", "")
    private val vigil = Cards.invent("Sudden Vigil O12", "{W}", "Enchantment", "Flash")
    private val mantle = Cards.invent("Plain Mantle O12", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val marsh = Cards.invent("Tangled Marsh O12", null, "Land — Swamp Forest", "")
    private val acre = Cards.invent("Coastal Acre O12", null, "Land — Plains Island", "")
    private val spark = Cards.invent("Stray Spark O12", "{R}", "Instant", "Stray Spark O12 deals 2 damage to any target.")
    private val verdict = Cards.invent("Curt Verdict O12", "{B}", "Instant", "Destroy target creature.")
    private val tremor = Cards.invent("Local Tremor O12", "{R}", "Instant", "Destroy target land.")
    private val swell = Cards.invent("Sudden Swell O12", "{G}", "Instant", "Target creature gets +3/+3 until end of turn.")
    private val glimpse = Cards.invent("Quick Glimpse O12", "{U}", "Instant", "Draw a card.")
    private val balm = Cards.invent("Shared Balm O12", "{W}", "Instant", "Each player gains 3 life.")

    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private fun lands(name: String, count: Int) = Array(count) { name }
    private fun Scenario.priorityTo(player: ScenarioPlayer) {
        while (state.priority.holder != player.id) passPriority()
    }
    /** The names of the cards the open choice offers. */
    private fun Scenario.offered(): Set<String?> = decision<Decision.ChooseObjects>().options.map { nameOf(state.obj(it)!!) }.toSet()
    private fun ScenarioPlayer.forestsInHand(): Int = hand.names.count { it == "Forest" }

    // ---- Attacking and blocking

    // CR 508.1d, 611.3a: it has to attack; itself and an opponent's artifact aren't another artifact you control
    @Test
    fun juggernautMustAttackAndCountsAnotherArtifact() = scenario {
        alice.battlefield(juggernaut, "Mountain")
        alice.hand(trinket)
        bob.battlefield(trinket)
        expect { juggernaut.power shouldBe 2 }
        alice.casts(trinket)
        resolveAll()
        expect {
            juggernaut.power shouldBe 4
            juggernaut.toughness shouldBe 3
        }
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks() }
    }

    // CR 509.1c: every untapped creature blocks it, none the other attacker; the tapped one can't
    @Test
    fun unicornDrawsEveryAbleBlocker() = scenario {
        alice.battlefield(unicorn, stag)
        bob.battlefield(boar, ogre)
        bob.battlefield(goblin, tapped = true)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(unicorn, stag)
        advanceTo(TurnStep.DeclareBlockers)
        val options = Engine.options(state, bob.id).filterIsInstance<Input.DeclareBlockers>()
        assertTrue(options.isNotEmpty())
        assertTrue(options.all { o -> o.blocks.map { it.blocker }.toSet() == setOf(card(boar), card(ogre)) })
        bob.blocks(boar to unicorn, ogre to unicorn)
    }

    // CR 509.1c
    @Test
    fun aBlockerCantLeaveTheUnicornForAnotherAttacker() = scenario {
        alice.battlefield(unicorn, stag)
        bob.battlefield(boar, ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(unicorn, stag)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(boar to unicorn, ogre to stag) }
    }

    // ---- Counters

    // CR 603.3, 601.2i: before the enchantment resolves; not for a creature spell or an opponent's enchantment
    @Test
    fun spiritsGrowWithYourEnchantmentSpells() = scenario {
        alice.battlefield(spirits, "Plains", "Forest")
        alice.hand(vigil, elf)
        bob.battlefield("Plains")
        bob.hand(vigil)
        alice.casts(elf, paying = listOf("Forest"))
        resolveAll()
        alice.passes()
        bob.casts(vigil)
        resolveAll()
        expect {
            bob.battlefield has vigil
            spirits.counters(p1p1) shouldBe 0
        }
        alice.casts(vigil)
        resolve()
        expect {
            spirits.counters(p1p1) shouldBe 1
            stack.size shouldBe 1
        }
    }

    // CR 603.2: each player's spells, not its own casting (it isn't on the battlefield yet)
    @Test
    fun hydraFeedsOnEveryonesSpells() = scenario(players = 3) {
        alice.battlefield(*lands("Forest", 3), "Mountain")
        alice.hand(hydra, spark)
        bob.battlefield("Mountain")
        bob.hand(spark)
        carol.battlefield("Mountain")
        carol.hand(spark)
        alice.casts(hydra, paying = List(3) { "Forest#$it" })
        resolveAll()
        expect { hydra.counters(p1p1) shouldBe 0 }
        alice.casts(spark, target = "bob")
        resolveAll()
        expect { hydra.counters(p1p1) shouldBe 1 }
        alice.passes()
        bob.casts(spark, target = "alice")
        resolveAll()
        expect { hydra.counters(p1p1) shouldBe 2 }
        alice.passes()
        bob.passes()
        carol.casts(spark, target = "bob")
        resolveAll()
        expect {
            hydra.power shouldBe 4
            bob.life shouldBe 16
            alice.life shouldBe 18
        }
    }

    // CR 122.1a: one more for each creature that has one already, however many; not itself, a bare creature or an opponent's
    @Test
    fun seraphAddsToCountersAlreadyThere() = scenario {
        alice.battlefield(*lands("Plains", 5), elf)
        alice.battlefield(boar, counters = listOf(p1p1 to 2))
        alice.battlefield(stag, counters = listOf(p1p1 to 1))
        alice.hand(seraph)
        bob.battlefield(ogre, counters = listOf(p1p1 to 1))
        alice.casts(seraph)
        resolveAll()
        expect {
            boar.counters(p1p1) shouldBe 3
            stag.counters(p1p1) shouldBe 2
            elf.counters(p1p1) shouldBe 0
            seraph.counters(p1p1) shouldBe 0
            ogre.counters(p1p1) shouldBe 1
        }
    }

    // ---- Replacements

    // CR 614.1a: only its controller's gain is doubled
    @Test
    fun repositoryDoublesYourLifeGain() = scenario {
        alice.battlefield(repository, "Plains")
        alice.hand(balm)
        alice.casts(balm)
        resolveAll()
        expect {
            alice.life shouldBe 26
            bob.life shouldBe 23
        }
    }

    // CR 614.11, 504.1 (audit): only the first draw of her own draw step is spared; her first draw in Bob's draw step is doubled
    @Test
    fun repositorySparesOnlyTheFirstDrawOfYourOwnDrawStep() = scenario {
        alice.battlefield(repository, "Island")
        alice.hand(glimpse, glimpse)
        alice.library(*lands("Forest", 10))
        bob.library(*lands("Swamp", 5))
        advanceTo(TurnStep.Draw, turn = 2)
        assertEquals(1, bob.hand.size)
        priorityTo(alice)
        alice.casts(glimpse)
        resolveAll()
        assertEquals(2, alice.forestsInHand())
        advanceTo(TurnStep.Draw, turn = 3)
        assertEquals(3, alice.forestsInHand())
        alice.casts(glimpse)
        resolveAll()
        assertEquals(5, alice.forestsInHand())
    }

    // CR 614.1a, 609.7: your other red spell and creature, to a permanent or a player; not itself, a green creature or Bob's spell
    @Test
    fun hellionStokesYourOtherRedSources() = scenario {
        alice.battlefield(hellion, goblin, boar, "Mountain")
        alice.hand(spark)
        bob.battlefield(ogre, "Mountain")
        bob.hand(spark)
        alice.casts(spark, target = ogre)
        resolveAll()
        assertEquals(3, state.obj(card(ogre))!!.damage)
        alice.passes()
        bob.casts(spark, target = "alice")
        resolveAll()
        hits(hellion, goblin, boar)
        expect {
            alice.life shouldBe 18
            bob.life shouldBe 12
        }
    }

    // CR 107.3m: {X}{X} with four mana is X = 2
    @Test
    fun striderEntersWithXCounters() = scenario {
        alice.battlefield(*lands("Swamp", 4))
        alice.hand(strider)
        alice.casts(strider, x = 2)
        resolveAll()
        expect {
            strider.counters(p1p1) shouldBe 2
            strider.power shouldBe 2
        }
    }

    // CR 603.10a, 608.2h: a Thopter for each counter it had as it died, the one added included
    @Test
    fun striderLeavesAThopterForEachCounter() = scenario {
        alice.battlefield("Forest", "Swamp")
        alice.battlefield(strider, counters = listOf(p1p1 to 2))
        alice.hand(verdict)
        alice.activates(strider, paying = listOf("Forest"))
        resolveAll()
        expect {
            strider.counters(p1p1) shouldBe 3
            strider.tapped shouldBe true
        }
        alice.casts(verdict, target = strider)
        resolveAll()
        assertEquals(3, tokens("Thopter Token").size)
        expect {
            card("Thopter Token", 0).power shouldBe 1
            card("Thopter Token", 0).colors shouldBe emptyList()
            card("Thopter Token", 0) hasKeyword Keyword.Flying.kind
        }
    }

    // CR 704.5f: with X = 0 it dies at once and leaves nothing
    @Test
    fun striderForNothingLeavesNoThopter() = scenario {
        alice.battlefield("Swamp")
        alice.hand(strider)
        alice.casts(strider, x = 0)
        resolveAll()
        expect { alice.graveyard has strider }
        assertEquals(0, tokens("Thopter Token").size)
    }

    // CR 614.12, 105.2: spells of the chosen color you cast, not others and not an opponent's
    @Test
    fun bandPaysForTheChosenColor() = scenario {
        alice.battlefield("Plains", "Forest", "Mountain")
        alice.hand(band, elf, spark)
        bob.battlefield("Forest", ogre)
        bob.hand(swell)
        alice.casts(band, paying = listOf("Plains"))
        resolveAll()
        answer(Answer.ColorChoice(Color.Green))
        resolveAll()
        alice.casts(elf)
        resolveAll()
        expect { alice.life shouldBe 21 }
        alice.casts(spark, target = "bob")
        resolveAll()
        alice.passes()
        bob.casts(swell, target = ogre)
        resolveAll()
        expect {
            ogre.power shouldBe 6
            alice.life shouldBe 21
        }
    }

    // CR 614.1c
    @Test
    fun ghastEntersTapped() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(ghast)
        alice.casts(ghast)
        resolveAll()
        expect {
            ghast.zone shouldBe Zone.Battlefield
            ghast.tapped shouldBe true
        }
    }

    // ---- Revealing

    // CR 701.20a, 701.9b: only a nonland card may be chosen; only it is discarded
    @Test
    fun snareTakesTheChosenCard() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 4))
        alice.hand(snare)
        bob.hand(ogre, spark, "Island")
        carol.hand(boar)
        alice.casts(snare, target = "bob")
        resolveAll()
        may(true)
        assertEquals(setOf<String?>(ogre, spark), offered())
        alice.chooses(spark)
        resolveAll()
        expect {
            bob.graveyard.names shouldBe listOf(spark)
            bob.hand.size shouldBe 2
            carol.hand.size shouldBe 1
        }
    }

    // CR 608.2c, 701.9b: declined, that player discards two cards of their own choice, lands too
    @Test
    fun snareDeclinedCostsTwoCardsOfTheirChoice() = scenario {
        alice.battlefield(*lands("Swamp", 4))
        alice.hand(snare)
        bob.hand(ogre, spark, "Island")
        alice.casts(snare, target = "bob")
        resolveAll()
        may(false)
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, choice.player)
        assertEquals(2, choice.min)
        bob.chooses(spark, "Island")
        resolveAll()
        expect { bob.hand.names shouldBe listOf(ogre) }
    }

    // CR 608.2c, 609.3: with no nonland card to choose, none is chosen, so two are discarded
    @Test
    fun snareAgainstOnlyLandsCostsTwo() = scenario {
        alice.battlefield(*lands("Swamp", 4))
        alice.hand(snare)
        bob.hand("Island", "Forest", "Mountain")
        alice.casts(snare, target = "bob")
        resolveAll()
        if (pending is Decision.May) may(false)
        bob.chooses("Island", "Forest")
        resolveAll()
        expect { bob.hand.names shouldBe listOf("Mountain") }
    }

    // CR 701.20a, 401.4: the Elves among the top four to hand, the others under the fifth card
    @Test
    fun heraldGathersElves() = scenario {
        alice.battlefield(*lands("Forest", 4))
        alice.hand(herald)
        alice.library(elf, "Island", fenElf, boar, "Swamp", huntress)
        alice.casts(herald)
        playOut()
        expect {
            alice.hand.names.toSet() shouldBe setOf<String?>(elf, fenElf)
            alice.library.names.take(2) shouldBe listOf("Swamp", huntress)
            alice.library.names.drop(2).toSet() shouldBe setOf<String?>("Island", boar)
        }
    }

    // CR 602.2b, 701.20a, 401.4
    @Test
    fun boundTradesACreatureForTheNext() = scenario {
        alice.battlefield(bound, "Forest", elf)
        alice.library("Island", spark, boar, "Swamp", ogre)
        alice.activates(bound, choosing = listOf(elf))
        expect { alice.graveyard has elf }
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(boar)
            alice.library.names.take(2) shouldBe listOf("Swamp", ogre)
            alice.library.names.drop(2).toSet() shouldBe setOf<String?>("Island", spark)
        }
    }

    // ---- Sacrificing

    // CR 701.21a, 508.1k: that player picks among their attackers; a creature that stayed home can't be given up
    @Test
    fun flareTakesAnAttackerOfTheirChoice() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Plains", "Plains")
        alice.hand(flare)
        bob.battlefield(ogre, boar, goblin)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ogre, boar)
        priorityTo(alice)
        alice.casts(flare, target = "bob")
        resolveAll()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        assertEquals(setOf<String?>(ogre, boar), offered())
        bob.chooses(boar)
        resolveAll()
        expect {
            bob.graveyard.names shouldBe listOf(boar)
            bob.battlefield has ogre
        }
    }

    // CR 509.1g, 509.1h: the only blocker goes, and the attacker stays blocked
    @Test
    fun flareTakesTheBlocker() = scenario {
        alice.battlefield(ogre, "Plains", "Plains")
        alice.hand(flare)
        bob.battlefield(boar, goblin)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(boar to ogre)
        priorityTo(alice)
        alice.casts(flare, target = "bob")
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.graveyard.names shouldBe listOf(boar)
            bob.battlefield has goblin
            bob.life shouldBe 20
        }
    }

    // ---- Searching

    // CR 201.4a, 701.23b: a land's name isn't a creature card name; any number of that opponent's cards, so one may be left
    @Test
    fun erasureExilesAnyNumberOfTheNamedCreature() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 3))
        alice.hand(erasure)
        bob.hand(ogre)
        bob.graveyard(ogre)
        bob.library(boar, ogre)
        carol.hand(ogre)
        alice.casts(erasure, target = "bob")
        resolveAll()
        assertFailsWith<IllegalArgumentException> { answer(Answer.CardName("Forest")) }
        answer(Answer.CardName(ogre))
        resolveAll()
        val found = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, found.player)
        assertEquals(3, found.options.size)
        assertEquals(0, found.min)
        alice.answers(Answer.Objects(found.options.filter { state.obj(it)!!.zone != Zone.Library }))
        resolveAll()
        expect {
            bob.exile.names shouldBe listOf(ogre, ogre)
            bob.hand.isEmpty()
            bob.graveyard.isEmpty()
            bob.library.names.toSet() shouldBe setOf<String?>(boar, ogre)
            carol.hand has ogre
        }
    }

    // CR 603.4, 205.3i: Carol alone has more; a nonbasic Plains is found and enters untapped
    @Test
    fun lilyFindsAnyPlainsWhenOneOpponentIsAhead() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(lily)
        alice.library("Forest", acre, "Plains")
        bob.battlefield("Forest")
        carol.battlefield(*lands("Swamp", 3))
        alice.casts(lily)
        resolveAll()
        may(true)
        assertEquals(setOf<String?>(acre, "Plains"), offered())
        alice.chooses(acre)
        resolveAll()
        expect {
            alice.battlefield has acre
            acre.tapped shouldBe false
            alice.library.size shouldBe 2
        }
    }

    // CR 603.4: no opponent alone has more lands, though together they do
    @Test
    fun lilyDoesNotAddUpTheOpponentsLands() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(lily)
        alice.library(acre, "Plains")
        bob.battlefield("Forest", "Forest")
        carol.battlefield("Swamp", "Swamp")
        alice.casts(lily)
        resolve()
        expect {
            alice.battlefield has lily
            stack.size shouldBe 0
        }
        assertEquals(null, pending)
    }

    // CR 603.4: checked again as the trigger resolves
    @Test
    fun lilyFindsNothingOnceTheLandsAreEven() = scenario {
        alice.battlefield("Plains", "Plains", "Mountain")
        alice.hand(lily, tremor)
        alice.library(acre, "Plains")
        bob.battlefield(*lands("Forest", 4))
        alice.casts(lily)
        resolve()
        expect { stack.size shouldBe 1 }
        alice.casts(tremor, target = "Forest")
        resolveAll()
        assertEquals(null, pending)
        expect {
            bob.battlefield.size shouldBe 3
            alice.library.size shouldBe 2
        }
    }

    // CR 701.23a: an Aura card, not another enchantment
    @Test
    fun oryxFindsAnAura() = scenario {
        alice.battlefield(*lands("Plains", 5))
        alice.hand(oryx)
        alice.library(vigil, mantle, "Forest")
        alice.casts(oryx)
        resolveAll()
        may(true)
        assertEquals(setOf<String?>(mantle), offered())
        alice.chooses(mantle)
        resolveAll()
        expect {
            alice.hand.names shouldBe listOf(mantle)
            alice.library.size shouldBe 2
        }
    }

    // CR 202.3, 205.4a: not a legendary, a red, a too costly or a noncreature card
    @Test
    fun bellowerCallsASmallGreenCreature() = scenario {
        alice.battlefield(*lands("Forest", 6))
        alice.hand(bellower)
        alice.library(huntress, goblin, behemoth, swell, stag, elf)
        alice.casts(bellower)
        resolveAll()
        may(true)
        assertEquals(setOf<String?>(stag, elf), offered())
        alice.chooses(stag)
        resolveAll()
        expect {
            alice.battlefield has stag
            stag.tapped shouldBe false
            alice.library.size shouldBe 5
        }
    }

    // ---- Power and toughness set by a count

    // CR 604.3, 205.3i: any land with the type Swamp you control
    @Test
    fun destrierCountsYourSwamps() = scenario {
        alice.battlefield(destrier, "Swamp", marsh, "Forest")
        alice.hand("Swamp")
        bob.battlefield("Swamp")
        expect {
            destrier.power shouldBe 2
            destrier.toughness shouldBe 2
        }
        alice.plays("Swamp")
        expect {
            destrier.power shouldBe 3
            destrier.toughness shouldBe 3
        }
    }

    // CR 604.3: creature cards in your graveyard only
    @Test
    fun revenantCountsYourDeadCreatures() = scenario {
        alice.battlefield(revenant, elf, "Swamp")
        alice.hand(verdict)
        alice.graveyard(boar, spark)
        bob.graveyard(ogre, goblin)
        expect {
            revenant.power shouldBe 1
            revenant.toughness shouldBe 1
        }
        alice.casts(verdict, target = elf)
        resolveAll()
        expect {
            revenant.power shouldBe 2
            revenant.toughness shouldBe 2
        }
    }

    // CR 604.3: every land you control, only for its power
    @Test
    fun incarnateGrowsWithYourLands() = scenario {
        alice.battlefield(incarnate, "Mountain", marsh)
        alice.hand("Forest")
        bob.battlefield("Island")
        expect { incarnate.power shouldBe 2 }
        alice.plays("Forest")
        expect {
            incarnate.power shouldBe 3
            incarnate.toughness shouldBe 4
        }
    }

    // ---- Tapping

    // CR 702.8a, 701.26a: flashed in before attackers, it taps one of them
    @Test
    fun krasisTapsAnAttackerInTime() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield("Forest", "Forest", "Island")
        alice.hand(krasis)
        bob.battlefield(ogre)
        advanceTo(TurnStep.BeginningOfCombat)
        priorityTo(alice)
        alice.casts(krasis)
        playOut(ogre, options = listOf("tap"))
        expect { ogre.tapped shouldBe true }
    }

    // CR 701.26b
    @Test
    fun krasisUntapsYourCreature() = scenario {
        alice.battlefield("Forest", "Forest", "Island")
        alice.battlefield(boar, tapped = true)
        alice.hand(krasis)
        alice.casts(krasis)
        playOut(boar, options = listOf("untap"))
        expect { boar.tapped shouldBe false }
    }

    // CR 608.2d: "you may"
    @Test
    fun krasisMayLeaveItAlone() = scenario {
        alice.battlefield("Forest", "Forest", "Island")
        alice.hand(krasis)
        bob.battlefield(ogre)
        alice.casts(krasis)
        playOut(ogre, may = false)
        assertEquals(null, pending)
        expect { ogre.tapped shouldBe false }
    }
}
