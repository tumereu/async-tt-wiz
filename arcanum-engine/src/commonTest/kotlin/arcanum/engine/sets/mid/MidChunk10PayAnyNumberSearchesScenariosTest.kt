package arcanum.engine.sets.mid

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
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.paySuggested
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** MID chunk 10: what the engine hadn't played among this chunk's cards: a cost paid any number of times as an ability resolves (at most what can
 * be paid) and its one reflexive trigger, with "that many" counters, targets and tokens; mana spendable on a disturb cost; each player searching for
 * a land; a replacement's exiles kept for a later return; revealing until X creature cards as the spell is cast; a search for an artifact with a mana
 * ability. Invented names carry the oracle text of the real cards. */
class MidChunk10PayAnyNumberSearchesScenariosTest {
    private val valorous = Cards.invent("Valorous Contender", "{1}{W}", "Creature — Human Scout", """
        Lifelink
        When this creature enters, you may pay {1}{W} any number of times. When you pay this cost one or more times, put that many valor counters on this creature.
        Creatures you control get +1/+1 for each valor counter on this creature.
    """.trimIndent(), "3/1")
    private val veilshade = Cards.invent("Veilshade Contender", "{1}{U}", "Creature — Spirit", """
        Flash
        Flying
        When this creature enters, you may pay {1}{U} any number of times. When you pay this cost one or more times, put that many +1/+1 counters on this creature, then up to that many other target artifacts, creatures, and/or enchantments phase out.
    """.trimIndent(), "2/1")
    private val rotsworn = Cards.invent("Rotsworn Contender", "{1}{B}", "Creature — Zombie", """
        Deathtouch
        When this creature enters, you may pay {2}{B} any number of times. When you pay this cost one or more times, put that many +1/+1 counters on this creature, then create twice that many 2/2 black Zombie creature tokens with decayed. (A creature with decayed can't block. When it attacks, sacrifice it at end of combat.)
    """.trimIndent(), "2/3")
    private val squire = Cards.invent("Mid10 Squire", "{W}", "Creature — Human Soldier", "", "1/1")
    private val bear = Cards.invent("Mid10 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Mid10 Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val idol = Cards.invent("Mid10 Idol", "{2}", "Artifact", "")
    private val watcher = Cards.invent("Lidless Watcher", "{1}{U}", "Creature — Homunculus",
        "{T}: Add {U}. Spend this mana only to pay a disturb cost or cast an instant or sorcery spell.", "2/1")
    private val lamplighter = Cards.inventFaces("Transform",
        face("Mid10 Drowned Lamplighter", "{1}{U}", "Creature — Human Peasant",
            "Disturb {1}{U} (You may cast this card from your graveyard transformed for its disturb cost.)", "1/1", null, null),
        face("Mid10 Drowned Lamplight", null, "Creature — Spirit", """
            Flying
            If Mid10 Drowned Lamplight would be put into a graveyard from anywhere, exile it instead.
        """.trimIndent(), "1/1", null, "U"))
    private val wader = Cards.invent("Mid10 Mistcoast Wader", "{1}{U}", "Creature — Merfolk", "", "1/3")
    private val plain = Cards.invent("Plain of Wreckage", null, "Land", """
        {T}: Add {C}.
        {2}, {T}, Sacrifice this land: Destroy target nonbasic land an opponent controls. Each player searches their library for a basic land card, puts it onto the battlefield, then shuffles.
    """.trimIndent())
    private val tor = Cards.invent("Mid10 Mistveil Tor", null, "Land", "{T}: Add {C}.")
    private val mirela = Cards.invent("Mirela, Grave Recaller", "{2}{B}{B}", "Legendary Creature — Human Wizard", """
        If a creature an opponent controls would die, exile it instead.
        At the beginning of your upkeep, put all creature cards exiled with Mirela onto the battlefield under your control. They gain decayed. (A creature with decayed can't block. When it attacks, sacrifice it at end of combat.)
    """.trimIndent(), "4/4")
    private val flick = Cards.invent("Mid10 Cinder Flick", "{R}", "Instant", "Mid10 Cinder Flick deals 3 damage to target creature.")
    private val bramblehands = Cards.invent("Old Bramblehands", "{X}{B}{G}", "Legendary Creature — Horror", """
        When you cast this spell, reveal cards from the top of your library until you reveal X creature cards. Put all creature cards revealed this way into your graveyard, then put the rest on the bottom of your library in a random order.
        Old Bramblehands's power and toughness are each equal to the number of creature cards in your graveyard.
    """.trimIndent(), "*/*")
    private val latch = Cards.invent("Starsilver Latch", "{2}", "Artifact",
        "{1}, {T}, Sacrifice this artifact: Search your library for an artifact card with a mana ability or a basic land card, reveal it, put it into your hand, then shuffle.")
    private val talisman = Cards.invent("Mid10 Copper Talisman", "{2}", "Artifact", "{T}: Add {C}.")

    /** With five untapped Plains Alice may pay {1}{W} at most twice; she pays it twice: two valor counters, and every creature she controls gets
     * +2/+2. */
    // CR 603.12a, 118.3, 122.1, 611.3a
    @Test
    fun valorPaidTwiceGivesTwoCountersAndPumpsTheTeam() = scenario {
        alice.battlefield(squire, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(valorous)
        alice.casts(valorous, paying = listOf("Plains", "Plains#1"))
        resolveAll()
        val number = decision<Decision.ChooseNumber>()
        // five Plains left: {1}{W} at most twice
        assertEquals(0, number.min)
        assertEquals(2, number.max)
        answer(Answer.Number(2))
        paySuggested()
        resolveAll()
        expect {
            valorous.counters(CounterKind.Named("valor")) shouldBe 2
            squire.power shouldBe 3
            valorous.power shouldBe 5
        }
    }

    /** Paying it no times is no payment: the reflexive trigger doesn't trigger, and no mana is spent. */
    // CR 603.12a
    @Test
    fun payingNoTimesTriggersNothing() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(valorous)
        alice.casts(valorous, paying = listOf("Plains", "Plains#1"))
        resolveAll()
        answer(Answer.Number(0))
        resolveAll()
        expect {
            valorous.counters(CounterKind.Named("valor")) shouldBe 0
            stack.isEmpty()
            valorous.power shouldBe 3
        }
        assertEquals(2, state.battlefield.count { state.obj(it)?.let { o -> nameOf(o) == "Plains" && !o.tapped } == true })
    }

    /** Paid once with three players: one +1/+1 counter, and up to one other target phases out (Carol's ogre, chosen among Bob's bear and it). */
    // CR 603.12a, 115.1, 702.26a
    @Test
    fun phasesOutUpToThatManyOtherTargets() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(veilshade)
        bob.battlefield(bear)
        carol.battlefield(ogre)
        alice.casts(veilshade, paying = listOf("Island", "Island#1"))
        resolveAll()
        answer(Answer.Number(1))
        paySuggested()
        resolveAll()
        val targets = decision<Decision.Targets>()
        assertEquals(1, targets.max)
        assertTrue(card(veilshade) !in targets.options.mapNotNull { (it as? arcanum.engine.state.TargetRef.Object)?.id })
        answer(Answer.Targets(listOf(target(ogre))))
        resolveAll()
        expect { veilshade.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1 }
        assertTrue(state.obj(card(ogre))!!.phasedOut)
        assertTrue(!state.obj(card(bear))!!.phasedOut)
    }

    /** Paid once: one +1/+1 counter and twice that many, two, 2/2 Zombies with decayed. */
    // CR 603.12a, 702.147a
    @Test
    fun createsTwiceThatManyZombies() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(rotsworn)
        alice.casts(rotsworn, paying = listOf("Swamp", "Swamp#1"))
        resolveAll()
        assertEquals(1, decision<Decision.ChooseNumber>().max)
        answer(Answer.Number(1))
        paySuggested()
        resolveAll()
        expect {
            rotsworn.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1
            card("Zombie Token", 0) hasKeyword Keyword.Decayed.kind
            card("Zombie Token", 1).power shouldBe 2
        }
        assertEquals(2, state.battlefield.count { state.obj(it)?.let { o -> nameOf(o) } == "Zombie Token" })
    }

    /** The Watcher's mana pays a disturb cost, but not a creature spell cast from the hand. */
    // CR 106.6, 702.146a, 118.9
    @Test
    fun watcherManaPaysADisturbCostOnly() = scenario {
        alice.battlefield(watcher, "Island")
        alice.hand(wader)
        alice.graveyard(lamplighter)
        val castable = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().map { it.card }
        assertTrue(card(wader) !in castable, "the creature spell can't use the Watcher's mana: $castable")
        assertTrue(card(lamplighter) in castable, "the disturb cost can use the Watcher's mana: $castable")
        alice.casts(lamplighter)
        resolveAll()
        expect { lamplighter.zone shouldBe Zone.Battlefield }
        assertEquals(1, state.obj(card(lamplighter))!!.face)
    }

    /** With three players, Bob's nonbasic land is destroyed and each player, in turn order, puts a basic land from their library onto the
     * battlefield under their own control. */
    // CR 701.23a, 101.4, 608.2e
    @Test
    fun eachPlayerSearchesForABasicLand() = scenario(players = 3) {
        alice.battlefield(plain, "Plains", "Plains")
        bob.battlefield(tor)
        alice.library("Forest", "Mid10 Bear")
        bob.library("Swamp", "Mid10 Ogre")
        carol.library("Mountain", "Mid10 Idol")
        alice.activates(plain, ability = 1, target = tor)
        paySuggested()
        resolveAll()
        alice.chooses("Forest")
        bob.chooses("Swamp")
        carol.chooses("Mountain")
        resolveAll()
        expect {
            tor.zone shouldBe Zone.Graveyard
            "Forest".controller shouldBe alice.id
            "Swamp".controller shouldBe bob.id
            "Mountain".controller shouldBe carol.id
            "Swamp".zone shouldBe Zone.Battlefield
            "Mountain".zone shouldBe Zone.Battlefield
        }
    }

    /** With three players, Bob's and Carol's creatures that die are exiled instead, Alice's own goes to her graveyard; at Alice's next upkeep both
     * exiled creatures enter under her control with decayed. */
    // CR 614.1a, 607.2a, 400.7, 702.147a
    @Test
    fun opponentsCreaturesAreExiledAndReturnUnderYourControl() = scenario(players = 3) {
        alice.battlefield(mirela, squire, "Mountain", "Mountain", "Mountain")
        alice.hand(flick, flick, flick)
        bob.battlefield(bear)
        carol.battlefield(ogre)
        alice.library("Plains", "Plains")
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        alice.casts(flick, target = bear)
        resolveAll()
        alice.casts(flick, target = ogre)
        resolveAll()
        alice.casts(flick, target = squire)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Exile
            ogre.zone shouldBe Zone.Exile
            squire.zone shouldBe Zone.Graveyard
        }
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Battlefield
            ogre.zone shouldBe Zone.Battlefield
            bear.controller shouldBe alice.id
            ogre.controller shouldBe alice.id
            bear hasKeyword Keyword.Decayed.kind
            ogre hasKeyword Keyword.Decayed.kind
            squire.zone shouldBe Zone.Graveyard
        }
    }

    /** Cast with X = 2: cards are revealed until two creature cards; those go to the graveyard, the land between them to the bottom; Old
     * Bramblehands is then a 2/2. */
    // CR 701.20a, 603.6a, 107.3, 604.3
    @Test
    fun revealsUntilXCreatureCardsAsItIsCast() = scenario {
        alice.battlefield("Swamp", "Swamp", "Forest", "Forest")
        alice.hand(bramblehands)
        alice.library(bear, "Island", ogre, squire)
        alice.casts(bramblehands, x = 2)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            ogre.zone shouldBe Zone.Graveyard
            squire.zone shouldBe Zone.Library
            "Island".zone shouldBe Zone.Library
            bramblehands.zone shouldBe Zone.Battlefield
            bramblehands.power shouldBe 2
        }
        assertEquals(card("Island"), state.player(alice.id).library.last())
    }

    /** The search finds the artifact with a mana ability, not the one without. */
    // CR 701.23a, 605.1a
    @Test
    fun searchFindsAnArtifactWithAManaAbility() = scenario {
        alice.battlefield(latch, "Plains")
        alice.library(idol, talisman, "Island")
        alice.activates(latch)
        paySuggested()
        resolveAll()
        val options = decision<Decision.ChooseObjects>().options
        assertTrue(card(talisman) in options)
        assertTrue(card(idol) !in options)
        alice.chooses(talisman)
        resolveAll()
        expect { talisman.zone shouldBe Zone.Hand }
    }
}
