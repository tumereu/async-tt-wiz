package arcanum.engine.sets.xln

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.ltr.aliceUpkeep
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.fail

/**
 * XLN chunk 04 in play: the invented names carry the oracle text of Steadfast Armasaur, Grim Captain's Call, Boneyard Parley, Admiral
 * Beckett Brass, Axis of Mortality, Dire Fleet Ravager, River Heralds' Boon, Old-Growth Dryads, Sword-Point Diplomacy and Sunbird's
 * Invocation. The chunk's other cards play as wordings other sets already play and are parser tests only.
 */
class XlnChunk04EffectsScenariosTest {
    private val brontodon = Cards.invent("Stalwart Brontodon", "{3}{W}", "Creature — Dinosaur", """
        Vigilance
        {1}{W}, {T}: This creature deals damage equal to its toughness to target creature blocking or blocked by it.
    """, "2/3")
    private val summons = Cards.invent("Dread Captain's Summons", "{2}{B}", "Sorcery",
        "Return a Pirate card from your graveyard to your hand, then do the same for Vampire, Dinosaur, and Merfolk.")
    private val negotiation = Cards.invent("Ossuary Negotiation", "{5}{B}{B}", "Sorcery",
        "Exile up to five target creature cards from graveyards. An opponent separates those cards into two piles. Put all cards from the pile of your choice onto the battlefield under your control and the rest into their owners' graveyards.")
    private val halyard = Cards.invent("Commodore Vane Halyard", "{1}{U}{B}{R}", "Legendary Creature — Human Pirate", """
        Other Pirates you control get +1/+1.
        At the beginning of your end step, gain control of target nonland permanent controlled by a player who was dealt combat damage by three or more Pirates this turn.
    """, "3/3")
    private val fulcrum = Cards.invent("Fulcrum of Fates", "{4}{W}{W}", "Enchantment",
        "At the beginning of your upkeep, you may have two target players exchange life totals.")
    private val despoiler = Cards.invent("Grim Fleet Despoiler", "{3}{B}{B}", "Creature — Orc Pirate Wizard", """
        Menace, deathtouch
        When this creature enters, each player loses a third of their life, rounded up.
    """, "4/4")
    private val gift = Cards.invent("Stream Heralds' Gift", "{1}{G}", "Instant",
        "Put a +1/+1 counter on target creature and a +1/+1 counter on up to one target Merfolk.")
    private val dryads = Cards.invent("Elder-Grove Dryads", "{G}", "Creature — Dryad",
        "When this creature enters, each opponent may search their library for a basic land card, put it onto the battlefield tapped, then shuffle.", "3/3")
    private val parley = Cards.invent("Blade-Edge Parley", "{2}{B}", "Sorcery",
        "Reveal the top three cards of your library. For each of those cards, put that card into your hand unless any opponent pays 3 life. Then exile the rest.")
    private val summoning = Cards.invent("Sunwing's Summoning", "{5}{R}", "Enchantment",
        "Whenever you cast a spell from your hand, reveal the top X cards of your library, where X is that spell's mana value. You may cast a spell with mana value X or less from among cards revealed this way without paying its mana cost. Put the rest on the bottom of your library in a random order.")

    private val trudger = Cards.invent("Tidepool Trudger", "{1}{U}", "Creature — Crab", "", "1/3")
    private val heron = Cards.invent("Saltmarsh Heron", "{U}", "Creature — Bird", "", "1/1")
    private val corsair = Cards.invent("Duskmast Corsair", "{1}{B}", "Creature — Vampire Pirate", "", "2/2")
    private val grazer = Cards.invent("Ferncrest Grazer", "{2}{G}", "Creature — Dinosaur", "", "3/3")
    private val cutthroat = Cards.invent("Brine Cutthroat", "{R}", "Creature — Human Pirate", "", "1/1")
    private val lookout = Cards.invent("Gullwing Lookout", "{R}", "Creature — Human Pirate", "", "1/1")
    private val swab = Cards.invent("Reefside Swab", "{R}", "Creature — Human Pirate", "", "1/1")
    private val spyglass = Cards.invent("Brass Spyglass", "{1}", "Artifact", "")
    private val scout = Cards.invent("Kelpstride Scout", "{U}", "Creature — Merfolk Scout", "", "1/1")
    private val brute = Cards.invent("Ashcrag Brute", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val titanodon = Cards.invent("Thunderhide Titanodon", "{3}{G}{G}", "Creature — Dinosaur", "", "5/5")

    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // ---- Stalwart Brontodon (Steadfast Armasaur)

    // CR 509.1h: only the creatures blocking it may be targeted (Bob's creature outside the block can't, CR 115.1); CR 702.20b: having
    // attacked untapped, it pays {T} and deals damage equal to its toughness, 3, killing the 1/3 blocker (CR 704.5g)
    @Test
    fun brontodonHitsACreatureBlockingItForItsToughness() = scenario {
        alice.battlefield(brontodon, "Plains", "Plains")
        bob.battlefield(trudger, heron, grazer)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brontodon)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(trudger to brontodon, heron to brontodon)
        while (state.priority.holder != alice.id) passPriority()
        alice.activates(brontodon)
        assertEquals(setOf(target(trudger), target(heron)), decision<Decision.Targets>().options.toSet())
        targets(trudger)
        payIfAsked()
        resolveAll()
        expect {
            trudger.zone shouldBe Zone.Graveyard
            brontodon.tapped shouldBe true
        }
    }

    // CR 509.1h: blocking, it may target the attacker it blocks
    @Test
    fun brontodonHitsTheAttackerItBlocks() = scenario {
        alice.battlefield(brontodon, "Plains", "Plains")
        bob.battlefield(grazer)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(grazer)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(brontodon to grazer)
        while (state.priority.holder != alice.id) passPriority()
        alice.activates(brontodon, target = grazer)
        resolveAll()
        expect { grazer.zone shouldBe Zone.Graveyard }
    }

    // ---- Dread Captain's Summons (Grim Captain's Call)

    // CR 608.2c: one return after another: the Vampire Pirate comes back as the Pirate, so the Vampire part finds no Vampire left; the
    // Dinosaur comes back; no Merfolk is there (CR 609.3)
    @Test
    fun summonsReturnsOneCardOfEachTypeInTurn() = scenario {
        alice.hand(summons)
        alice.graveyard(corsair, grazer, heron)
        alice.castsWithoutCosts(summons)
        resolve()
        playOut(corsair, grazer)
        expect {
            alice.hand.names.toSet() shouldBe setOf(corsair, grazer)
            alice.graveyard.names.toSet() shouldBe setOf(heron, summons)
        }
    }

    // ---- Ossuary Negotiation (Boneyard Parley)

    // CR 400.7, 700.3: Alice picks Carol to separate the four exiled cards; Carol puts Bob's Trudger and Alice's Corsair in one pile; Alice
    // takes the other pile onto the battlefield under her control (CR 110.2a) and the rest go to their owners' graveyards (CR 400.3)
    @Test
    fun negotiationPutsThePileAliceChoosesOntoTheBattlefield() = scenario(players = 3) {
        alice.hand(negotiation)
        alice.graveyard(corsair)
        bob.graveyard(trudger, heron)
        carol.graveyard(grazer)
        alice.castsWithoutCosts(negotiation, targets = listOf(corsair, trudger, heron, grazer))
        resolve()
        assertEquals(alice.id, decision<Decision.ChoosePlayer>().player)
        answer(Answer.Player(carol.id))
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(trudger, corsair)
        assertEquals(alice.id, decision<Decision.ChooseOption>().player)
        answer(Answer.Option("second"))
        expect {
            heron.controller shouldBe alice.id
            grazer.controller shouldBe alice.id
            heron.zone shouldBe Zone.Battlefield
            bob.graveyard.names shouldBe listOf(trudger)
            carol.graveyard.size shouldBe 0
            alice.graveyard.names.toSet() shouldBe setOf(corsair, negotiation)
        }
    }

    // ---- Commodore Vane Halyard (Admiral Beckett Brass)

    // CR 120.1, 510.2: three different Pirates (Halyard among them; 3 + 3 + 2 damage with its +1/+1) dealt Bob combat damage, only two dealt
    // Carol any; at Alice's end step
    // only Bob's nonland permanents can be targeted, and Alice gains control of one (CR 613.1b)
    @Test
    fun halyardTakesAPermanentOfThePlayerThreePiratesHit() = scenario(players = 3) {
        alice.battlefield(halyard, corsair, cutthroat, lookout, swab)
        bob.battlefield(trudger, spyglass, "Island")
        carol.battlefield(grazer)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(halyard, corsair, cutthroat).map { Attack(card(it), target("bob")) } +
            listOf(lookout, swab).map { Attack(card(it), target("carol")) }))
        advanceTo(TurnStep.End)
        assertEquals(setOf(target(trudger), target(spyglass)), decision<Decision.Targets>().options.toSet())
        targets(trudger)
        resolveAll()
        expect {
            bob.life shouldBe 12
            carol.life shouldBe 16
            trudger.controller shouldBe alice.id
        }
    }

    // ---- Fulcrum of Fates (Axis of Mortality)

    // CR 115.3: one "two target players": the second must be another player; CR 701.12c: Bob and Carol exchange life totals
    @Test
    fun fulcrumExchangesTheLifeTotalsOfTwoOtherPlayers() = scenario(players = 3) {
        alice.battlefield(fulcrum)
        bob.life = 12
        carol.life = 25
        aliceUpkeep()
        targets("bob")
        assertFalse(target("bob") in decision<Decision.Targets>().options)
        targets("carol")
        resolveAll()
        may(true)
        resolveAll()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 25
            carol.life shouldBe 12
        }
    }

    // ---- Grim Fleet Despoiler (Dire Fleet Ravager)

    // CR 107.1a: a third rounded up of each life total: Alice 20 loses 7, Bob 10 loses 4, Carol 7 loses 3 (CR 101.4)
    @Test
    fun despoilerTakesAThirdOfEachLifeTotalRoundedUp() = scenario(players = 3) {
        alice.hand(despoiler)
        bob.life = 10
        carol.life = 7
        alice.castsWithoutCosts(despoiler)
        resolveStack()
        expect {
            alice.life shouldBe 13
            bob.life shouldBe 6
            carol.life shouldBe 4
        }
    }

    // ---- Stream Heralds' Gift (River Heralds' Boon)

    // CR 115.3: the two "target"s are different instances, so the same Merfolk may be both and gets both counters
    @Test
    fun giftPutsBothCountersOnTheSameMerfolk() = scenario {
        alice.battlefield(scout, heron, "Forest", "Forest")
        alice.hand(gift)
        alice.casts(gift, targets = listOf(scout, scout))
        resolveAll()
        expect {
            scout.counters(p1p1) shouldBe 2
            heron.counters(p1p1) shouldBe 0
        }
    }

    // ---- Elder-Grove Dryads (Old-Growth Dryads)

    // CR 101.4, 701.23: Bob searches and his basic land enters tapped under his control (CR 110.2a); Carol declines and keeps her library
    @Test
    fun dryadsLetEachOpponentPutABasicLandOntoTheBattlefieldTapped() = scenario(players = 3) {
        alice.hand(dryads)
        bob.library("Island", "Forest")
        carol.library("Plains")
        alice.castsWithoutCosts(dryads)
        resolveStack()
        val asked = mutableListOf<arcanum.engine.state.PlayerId>()
        var guard = 10
        while (pending != null && guard-- > 0) when (val d = pending) {
            is Decision.May -> { asked += d.player; answer(Answer.YesNo(d.player == bob.id)) }
            is Decision.ChooseObjects -> bob.chooses("Forest")
            else -> fail("Unexpected $d")
        }
        resolveStack()
        assertEquals(listOf(bob.id, carol.id), asked)
        expect {
            "Forest".controller shouldBe bob.id
            "Forest".tapped shouldBe true
            bob.library.names shouldBe listOf("Island")
            carol.library.names shouldBe listOf("Plains")
        }
    }

    // ---- Blade-Edge Parley (Sword-Point Diplomacy)

    // CR 118.12a, 101.4: for each revealed card in turn, Bob and then Carol may pay 3 life, the first to pay keeping it from Alice; the card
    // nobody paid for goes to her hand and the rest are exiled (CR 608.2c)
    @Test
    fun parleyGivesAliceTheCardsNobodyPaidFor() = scenario(players = 3) {
        alice.hand(parley)
        alice.library(trudger, heron, grazer, "Island")
        alice.castsWithoutCosts(parley)
        resolve()
        fun pays(player: arcanum.engine.scenario.ScenarioPlayer, yes: Boolean) {
            assertEquals(player.id, decision<Decision.May>().player)
            answer(Answer.YesNo(yes))
        }
        pays(bob, false)
        pays(carol, true)
        pays(bob, true)
        pays(bob, false)
        pays(carol, false)
        expect {
            alice.hand.names shouldBe listOf(grazer)
            alice.exile.names.toSet() shouldBe setOf(trudger, heron)
            alice.library.names shouldBe listOf("Island")
            bob.life shouldBe 17
            carol.life shouldBe 17
        }
    }

    // ---- Sunwing's Summoning (Sunbird's Invocation)

    // CR 601.2a, 603.2: a spell cast from the hand triggers it; CR 202.3: X is that spell's 3; CR 601.3e: only the revealed spell of mana value
    // 3 or less may be cast (a land isn't cast, CR 305.9; the 5 is too much), free (CR 608.2g); it was cast from the library, so it doesn't
    // trigger it again; the rest go to the bottom (CR 401.4)
    @Test
    fun summoningCastsARevealedSpellFreeAndPutsTheRestOnTheBottom() = scenario {
        alice.battlefield(summoning, "Mountain", "Mountain", "Mountain")
        alice.hand(brute)
        alice.library("Mountain", scout, titanodon, "Island")
        alice.casts(brute)
        resolveAll()
        assertEquals(listOf(card(scout)), decision<Decision.ChooseObjects>().options)
        playOut(scout)
        expect {
            scout.zone shouldBe Zone.Battlefield
            brute.zone shouldBe Zone.Battlefield
            alice.library.names.first() shouldBe "Island"
            alice.library.size shouldBe 3
        }
    }
}
