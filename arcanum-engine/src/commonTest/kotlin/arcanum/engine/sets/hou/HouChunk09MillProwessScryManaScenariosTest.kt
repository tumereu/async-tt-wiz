package arcanum.engine.sets.hou

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.chooseNone
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Hour of Devastation chunk 09 in play: Deserts that are tapped for mana, sacrificed or exiled as costs (3 players where they touch opponents or
 * all graveyards), a land that becomes a creature, prowess with first strike, an enchantment that becomes a creature, scrying by what was countered
 * or before a reveal, and a God that drains by its Zombies, raises creature cards as Zombies and returns after it dies. */
class HouChunk09MillProwessScryManaScenariosTest {
    private val prophet = Cards.invent("Hou09 Dawn Prophet", "{2}{U}", "Creature — Snake Cleric",
        "{U}, {T}, Discard a card: Target player mills three cards.", "1/4")
    private val rivulet = Cards.invent("Hou09 Saltmirror Rivulet", null, "Land — Desert", """
        {T}: Add {C}.
        {T}, Pay 1 life: Add {U}.
        {1}{U}, {T}, Sacrifice a Desert: Target player mills four cards.
    """)
    private val elemental = Cards.invent("Hou09 Emberwater Elemental", "{1}{U}{R}", "Creature — Elemental", """
        Flying
        Prowess
        When this creature enters, you may put target instant or sorcery card from your graveyard on top of your library.
    """, "2/2")
    private val skink = Cards.invent("Hou09 Spinebacked Skink", "{2}{R}", "Creature — Lizard", """
        Prowess
        This creature has first strike as long as it's attacking.
    """, "2/2")
    private val undoing = Cards.invent("Hou09 Tolvane's Undoing", "{1}{U}", "Instant",
        "Counter target blue spell. If it was a Jace planeswalker spell, scry 2.")
    private val shape = Cards.invent("Hou09 Conundrum Shape", "{1}{U}", "Enchantment", """
        Whenever you cast a noncreature spell, you may have this enchantment become a 3/3 Sphinx creature with flying in addition to its other types until end of turn.
        {2}{U}: Scry 1.
    """)
    private val wurm = Cards.invent("Hou09 Dunesifter Wurm", "{5}{G}{G}", "Creature — Wurm", """
        Trample
        When this creature enters, scry 3, then reveal the top card of your library. You gain life equal to that card's mana value.
    """, "7/7")
    private val ziggurat = Cards.invent("Hou09 Duskfall Ziggurat", "{2}", "Artifact", """
        This artifact enters with three brick counters on it.
        {2}, {T}, Remove a brick counter from this artifact: Draw a card.
        {2}, {T}: Scry 1.
    """)
    private val sovereign = Cards.invent("Hou09 The Locust Sovereign", "{3}{U}{B}", "Legendary Creature — God", """
        At the beginning of your upkeep, each opponent loses X life and you scry X, where X is the number of Zombies you control.
        {2}{U}{B}: Exile target creature card from a graveyard. Create a token that's a copy of it, except it's a 4/4 black Zombie.
        When Hou09 The Locust Sovereign dies, return it to its owner's hand at the beginning of the next end step.
    """, "5/5")
    private val renewer = Cards.invent("Hou09 Eager Renewer", "{2}{G}", "Creature — Human Druid",
        "{T}: Add {G} or {U}. If you control a Nissa planeswalker, you gain 2 life.", "2/2")
    private val barrow = Cards.invent("Hou09 Barrow Dunes", null, "Land — Desert", """
        {T}: Add {C}.
        When this land is put into a graveyard from the battlefield, create a 2/2 black Zombie creature token.
    """)
    private val oasis = Cards.invent("Hou09 Verdant Dune Oasis", null, "Land — Desert", """
        {T}: Add {C}.
        {T}, Pay 1 life: Add {G}.
        {1}{G}{G}, {T}, Sacrifice a Desert: Target creature gets +3/+3 until end of turn. Activate only as a sorcery.
    """)
    private val vengeful = Cards.invent("Hou09 Vengeful Desert", null, "Land — Desert", """
        {T}: Add {C}.
        {2}, Exile a land card from your graveyard: This land becomes a 3/4 Elemental creature until end of turn. It's still a land.
    """)
    private val deadlands = Cards.invent("Hou09 Bleakwind Deadlands", null, "Land — Desert", """
        {T}: Add {C}.
        {T}, Pay 1 life: Add {B}.
        {2}{B}{B}, {T}, Sacrifice a Desert: Put two -1/-1 counters on target creature an opponent controls. Activate only as a sorcery.
    """)
    private val ruins = Cards.invent("Hou09 Emberfall Ruins", null, "Land — Desert", """
        {T}: Add {C}.
        {T}, Pay 1 life: Add {R}.
        {2}{R}{R}, {T}, Sacrifice a Desert: This land deals 2 damage to each opponent.
    """)
    private val flats = Cards.invent("Hou09 Carrion Flats", null, "Land — Desert", """
        {T}: Add {C}.
        {2}, {T}, Sacrifice a Desert: Exile all graveyards.
    """)
    private val alabaster = Cards.invent("Hou09 Alabaster Dunes", null, "Land — Desert", """
        {T}: Add {C}.
        {T}, Pay 1 life: Add {W}.
        {2}{W}{W}, {T}, Sacrifice a Desert: Creatures you control get +1/+1 until end of turn. Activate only as a sorcery.
    """)
    private val bivouac = Cards.invent("Hou09 Refugees' Bivouac", null, "Land — Desert", """
        {T}: Add {C}.
        {T}, Tap an untapped creature you control: Add one mana of any color.
    """)

    private val dune = Cards.invent("Hou09 Bare Dune", null, "Land — Desert", "{T}: Add {C}.")
    private val bear = Cards.invent("Hou09 Reed Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hou09 Shale Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val shambler = Cards.invent("Hou09 Dust Shambler", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val sprite = Cards.invent("Hou09 Pool Sprite", "{U}", "Creature — Faerie", "", "1/1")
    private val golem = Cards.invent("Hou09 Ration Golem", "{3}", "Artifact Creature — Golem Soldier", "When this creature enters, you gain 3 life.", "1/2")
    private val grove = Cards.invent("Hou09 Walking Grove", null, "Land Creature — Forest Dryad", "", "1/1")
    private val glimpse = Cards.invent("Hou09 Brief Glimpse", "{U}", "Instant", "Target player gains 1 life.")
    private val scorch = Cards.invent("Hou09 Scorch", "{R}", "Instant", "Hou09 Scorch deals 1 damage to any target.")
    private val verdict = Cards.invent("Hou09 Last Verdict", "{1}{B}", "Instant", "Destroy target creature.")
    private val quake = Cards.invent("Hou09 Sinkhole", "{1}{B}", "Sorcery", "Destroy target land.")
    private val jace = Cards.invent("Hou09 Jace, Dune Dreamer", "{2}{U}", "Legendary Planeswalker — Jace", "[+1]: You gain 1 life.", loyalty = "3")
    private val stubbornJace = Cards.invent("Hou09 Jace, Unyielding", "{2}{U}", "Legendary Planeswalker — Jace", """
        This spell can't be countered.
        [+1]: You gain 1 life.
    """, loyalty = "3")
    private val nissa = Cards.invent("Hou09 Nissa, Oasis Keeper", "{2}{G}", "Legendary Planeswalker — Nissa", "[+1]: You gain 1 life.", loyalty = "3")
    private val split = Cards.inventFaces("Split",
        face("Hou09 Onset", "{1}{R}", "Sorcery", "You gain 1 life.", null, null, null),
        face("Hou09 Outcome", "{3}{G}", "Sorcery", "Aftermath\nDraw a card.", null, null, null))

    private val brick = CounterKind.Named("brick")
    private val loyal = listOf(CounterKind.Loyalty to 3)

    /** Whether [player] could activate the [ability]th activated ability of [name] now. */
    private fun Scenario.offers(player: ScenarioPlayer, name: String, ability: Int): Boolean {
        val origin = view()[card(name)]!!.characteristics!!.abilities.filter { it.ability is arcanum.api.Ability.Activated }[ability].origin
        return Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) && it.ability == origin }
    }

    // ---- Mill

    // CR 602.2b, 601.2h (the discard is paid at once), 701.17a (the top three, no more)
    @Test
    fun prophetDiscardsToMill() = scenario {
        alice.battlefield(prophet, "Island")
        alice.hand("Plains")
        bob.library("Forest", "Swamp", "Mountain", "Island")
        alice.activates(prophet, target = "bob", choosing = listOf("Plains"))
        expect {
            alice.graveyard has "Plains"
            prophet.tapped shouldBe true
            bob.graveyard.isEmpty()
        }
        resolveAll()
        expect {
            bob.graveyard.size shouldBe 3
            bob.library.names shouldBe listOf("Island")
        }
    }

    // CR 601.2g-h: a Desert tapped for mana may then be the one sacrificed; the Rivulet stays, tapped
    @Test
    fun rivuletSacrificesADesertThatPaidForIt() = scenario {
        alice.battlefield(rivulet, dune, "Island")
        bob.library("Forest", "Swamp", "Mountain", "Island", "Plains")
        alice.activates(rivulet, ability = 2, target = "bob", paying = listOf(dune, "Island"), choosing = listOf(dune))
        resolveAll()
        expect {
            alice.graveyard has dune
            alice.battlefield has rivulet
            rivulet.tapped shouldBe true
            bob.graveyard.size shouldBe 4
            bob.library.names shouldBe listOf("Plains")
            alice.life shouldBe 20
        }
    }

    // CR 701.21a (only a permanent you control; itself is a Desert), 113.7a (the ability resolves without its source)
    @Test
    fun rivuletSacrificesItself() = scenario {
        alice.battlefield(rivulet, "Island", "Island")
        bob.battlefield(dune)
        bob.library("Forest", "Swamp", "Mountain", "Island", "Plains")
        alice.activates(rivulet, ability = 2, target = "bob")
        resolveAll()
        expect {
            alice.graveyard has rivulet
            bob.battlefield has dune
            bob.graveyard.size shouldBe 4
        }
    }

    // CR 605.1a, 119.4: {U} from the Rivulet costs 1 life; generic mana is paid with its {C}, for none
    @Test
    fun rivuletCostsLifeForBlueOnly() = scenario {
        alice.battlefield(rivulet)
        alice.hand(glimpse)
        alice.casts(glimpse, target = "bob")
        expect {
            rivulet.tapped shouldBe true
            alice.life shouldBe 19
        }
    }

    @Test
    fun rivuletPaysGenericManaForNoLife() = scenario {
        alice.battlefield(rivulet, "Forest")
        alice.hand(bear)
        alice.casts(bear)
        resolveAll()
        expect {
            alice.battlefield has bear
            alice.life shouldBe 20
        }
    }

    // ---- Prowess

    // CR 603.3d (an instant or sorcery card in your graveyard only), 401.1 (on top of the library)
    @Test
    fun elementalPutsAnInstantBackOnTop() = scenario {
        alice.battlefield("Island", "Mountain", "Mountain")
        alice.hand(elemental)
        alice.graveyard(glimpse, scorch, bear)
        alice.library("Forest")
        bob.graveyard(verdict)
        alice.casts(elemental)
        resolveAll()
        assertEquals(setOf(target(glimpse), target(scorch)), decision<Decision.Targets>().options.toSet())
        playOut(scorch)
        expect {
            alice.library.names shouldBe listOf(scorch, "Forest")
            alice.graveyard has glimpse
        }
    }

    // CR 603.5: the choice is made as it resolves
    @Test
    fun elementalMayLeaveTheCard() = scenario {
        alice.battlefield("Island", "Mountain", "Mountain")
        alice.hand(elemental)
        alice.graveyard(scorch)
        alice.library("Forest")
        alice.casts(elemental)
        playOut(scorch, may = false)
        expect {
            alice.library.names shouldBe listOf("Forest")
            alice.graveyard has scorch
        }
    }

    // CR 702.108a, 702.7b: attacking, the 3/3 with first strike kills the 3/3 blocker before it deals damage
    @Test
    fun skinkAttacksWithFirstStrike() = scenario {
        alice.battlefield(skink, "Mountain")
        alice.hand(scorch)
        bob.battlefield(ogre)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(skink)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ogre to skink)
        alice.casts(scorch, target = "bob")
        resolveAll()
        expect {
            skink.power shouldBe 3
            skink.toughness shouldBe 3
        }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.battlefield has skink
            bob.graveyard has ogre
            bob.life shouldBe 19
        }
    }

    // CR 611.3a: blocking, it has no first strike, so both 2/2s die
    @Test
    fun skinkBlocksWithoutFirstStrike() = scenario {
        turn(number = 2, active = bob)
        alice.battlefield(skink)
        bob.battlefield(bear)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(skink to bear)
        expect { skink lacksKeyword Keyword.FirstStrike.kind }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.graveyard has skink
            bob.graveyard has bear
        }
    }

    // ---- Scry

    /** Bob casts [spell]; Alice answers with the Undoing. */
    private fun undo(spell: String, then: Scenario.() -> Unit) = scenario {
        turn(number = 2, active = bob)
        bob.battlefield("Island", "Island", "Island")
        bob.hand(spell)
        alice.battlefield("Island", "Island")
        alice.hand(undoing)
        alice.library("Forest", "Swamp", "Plains")
        bob.casts(spell)
        bob.passes()
        alice.casts(undoing, target = spell)
        while (pending == null && alice.graveyard.names.none { it == undoing }) allPass()
        then()
    }

    // CR 701.6a, 608.2h, 701.22a
    @Test
    fun undoingAJaceScries() = undo(jace) {
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        playOut("Forest", "Swamp")
        expect {
            bob.graveyard has jace
            alice.library.names.first() shouldBe "Plains"
            alice.library.size shouldBe 3
        }
    }

    @Test
    fun undoingAnotherBlueSpellDoesNot() = undo(sprite) {
        assertEquals(null, pending)
        expect {
            bob.graveyard has sprite
            alice.library.names shouldBe listOf("Forest", "Swamp", "Plains")
        }
    }

    // CR 101.2, 608.2c: not countered, it was a Jace planeswalker spell all the same
    @Test
    fun undoingAJaceThatCantBeCounteredStillScries() = undo(stubbornJace) {
        assertEquals(alice.id, decision<Decision.ChooseObjects>().player)
        chooseNone()
        playOut()
        expect {
            bob.battlefield has stubbornJace
            alice.library.names shouldBe listOf("Forest", "Swamp", "Plains")
        }
    }

    // CR 601.2c: a red spell isn't a legal target
    @Test
    fun undoingNeedsABlueSpell() = scenario {
        alice.battlefield("Mountain", "Island", "Island")
        alice.hand(scorch, undoing)
        alice.casts(scorch, target = "bob")
        assertFailsWith<IllegalArgumentException> { alice.casts(undoing, target = scorch) }
    }

    // CR 205.1b (still an enchantment), 611.2a, 514.2 (until end of turn)
    @Test
    fun shapeBecomesASphinxForTheTurn() = scenario {
        alice.battlefield(shape, "Island")
        alice.hand(glimpse)
        alice.library("Forest")
        bob.battlefield(ogre)
        bob.library("Forest", "Forest")
        alice.casts(glimpse, target = "alice")
        playOut()
        expect {
            shape.types.toSet() shouldBe setOf(CardType.Enchantment, CardType.Creature)
            shape.subtypes shouldBe listOf(Subtype("Sphinx"))
            shape.power shouldBe 3
            shape.toughness shouldBe 3
            shape hasKeyword Keyword.Flying.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(shape)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            shape.types shouldBe listOf(CardType.Enchantment)
            shape lacksKeyword Keyword.Flying.kind
        }
    }

    // CR 603.5 (you may), 603.2 (a creature spell doesn't trigger it)
    @Test
    fun shapeMayStayAnEnchantment() = scenario {
        alice.battlefield(shape, "Island", "Island")
        alice.hand(glimpse, sprite)
        alice.casts(sprite)
        expect { stack.size shouldBe 1 }
        resolveAll()
        alice.casts(glimpse, target = "alice")
        expect { stack.size shouldBe 2 }
        playOut(may = false)
        expect { shape.types shouldBe listOf(CardType.Enchantment) }
    }

    // CR 701.22a, 709.4b + 202.3d (in the library a split card has both halves' mana value: 2 + 4)
    @Test
    fun wurmGainsLifeForTheCardLeftOnTop() = scenario {
        alice.battlefield(*Array(7) { "Forest" })
        alice.hand(wurm)
        alice.library("Swamp", "Plains", split, bear)
        alice.casts(wurm)
        resolveAll()
        alice.chooses("Swamp", "Plains")
        playOut()
        expect {
            alice.life shouldBe 26
            alice.library.size shouldBe 4
            alice.library.names.take(2) shouldBe listOf("Hou09 Onset // Hou09 Outcome", bear)
        }
    }

    // CR 701.20a, 609.3: with no library there is no card to reveal, so no life
    @Test
    fun wurmWithNoLibraryGainsNothing() = scenario {
        alice.battlefield(*Array(7) { "Forest" })
        alice.hand(wurm)
        alice.casts(wurm)
        playOut()
        expect {
            alice.battlefield has wurm
            alice.life shouldBe 20
        }
    }

    // CR 614.1c, 602.2b, 602.5b: either ability taps it, so one a turn
    @Test
    fun zigguratDrawsOrScriesOncePerTurn() = scenario {
        alice.battlefield(*Array(6) { "Island" })
        alice.hand(ziggurat)
        alice.library("Forest", "Swamp")
        alice.casts(ziggurat)
        resolveAll()
        expect { ziggurat.counters(brick) shouldBe 3 }
        alice.activates(ziggurat, ability = 0)
        expect { ziggurat.counters(brick) shouldBe 2 }
        resolveAll()
        expect { alice.hand has "Forest" }
        assertFailsWith<Throwable> { alice.activates(ziggurat, ability = 1) }
    }

    // CR 118.3: with no brick counter left it can only scry
    @Test
    fun zigguratWithoutBricksOnlyScries() = scenario {
        alice.battlefield(ziggurat, "Island", "Island")
        alice.library("Forest", "Swamp")
        assertFalse(offers(alice, ziggurat, 0))
        assertTrue(offers(alice, ziggurat, 1))
        alice.activates(ziggurat, ability = 1)
        resolveAll()
        alice.chooses("Forest")
        expect { alice.library.names shouldBe listOf("Swamp", "Forest") }
    }

    // ---- The God

    // CR 603.2, 107.3i, 608.2h (each opponent, the Zombies you control only: the God is none), 701.22a
    @Test
    fun sovereignDrainsAndScriesByZombies() = scenario(players = 3) {
        turn(number = 3, active = carol, step = TurnStep.End)
        alice.battlefield(sovereign, shambler, shambler)
        bob.battlefield(shambler)
        alice.library("Forest", "Swamp", "Plains")
        advanceTo(TurnStep.Upkeep, turn = 4)
        resolveAll()
        assertEquals(2, decision<Decision.ChooseObjects>().options.size)
        alice.chooses("Forest")
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
            alice.library.names shouldBe listOf("Swamp", "Plains", "Forest")
        }
    }

    // CR 707.2, 707.9b, 205.1a: any graveyard; the token keeps the artifact type and the ability, not the creature types or the size
    @Test
    fun sovereignRaisesACardFromAnyGraveyard() = scenario(players = 3) {
        alice.battlefield(sovereign, "Island", "Island", "Swamp", "Swamp")
        alice.graveyard(bear, glimpse)
        carol.graveyard(golem)
        alice.activates(sovereign)
        assertEquals(setOf(target(bear), target(golem)), decision<Decision.Targets>().options.toSet())
        playOut(golem)
        val token = tokens(golem).single()
        expect {
            carol.exile has golem
            val raised = CardRef(token, "token")
            raised.controller shouldBe alice.id
            raised.power shouldBe 4
            raised.toughness shouldBe 4
            raised.colors shouldBe listOf(Color.Black)
            raised.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            raised.subtypes shouldBe listOf(Subtype("Zombie"))
            alice.life shouldBe 23
        }
    }

    // CR 205.1a: setting the creature types leaves the land type, so the token still taps for {G} (CR 305.6)
    @Test
    fun sovereignRaisesALandCreatureThatIsStillAForest() = scenario {
        alice.battlefield(sovereign, "Island", "Island", "Swamp", "Swamp")
        alice.graveyard(grove)
        alice.activates(sovereign)
        playOut(grove)
        val token = tokens(grove).single()
        expect {
            val raised = CardRef(token, "token")
            raised.types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            raised.subtypes.toSet() shouldBe setOf(Subtype("Forest"), Subtype("Zombie"))
        }
    }

    // CR 603.7c, 400.3: at the next end step to its owner's hand, whoever controlled it
    @Test
    fun sovereignReturnsToItsOwnersHand() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(verdict)
        carol.battlefield(sovereign)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(sovereign), duration = Duration.Indefinitely)
        alice.casts(verdict, target = sovereign)
        resolveAll()
        expect {
            carol.graveyard has sovereign
            stack.isEmpty()
        }
        advanceTo(TurnStep.End)
        playOut()
        expect {
            carol.hand has sovereign
            carol.graveyard.isEmpty()
        }
    }

    // CR 603.7c, 400.7: exiled from the graveyard in the meantime, it stays there. CR 404.1: all graveyards, the sacrificed Desert's too
    @Test
    fun flatsExileAllGraveyardsAndTheSovereignWithThem() = scenario(players = 3) {
        alice.battlefield(sovereign, flats, *Array(4) { "Swamp" })
        alice.hand(verdict)
        bob.graveyard(bear)
        carol.graveyard("Forest", ogre)
        alice.casts(verdict, target = sovereign)
        resolveAll()
        alice.activates(flats, ability = 1)
        resolveAll()
        expect {
            listOf(alice, bob, carol).forEach { it.graveyard.isEmpty() }
            alice.exile.names.toSet() shouldBe setOf(sovereign, verdict, flats)
            bob.exile has bear
            carol.exile.size shouldBe 2
        }
        advanceTo(TurnStep.End)
        playOut()
        expect { sovereign.zone shouldBe Zone.Exile }
    }

    // ---- Mana

    // CR 605.3b (no Stack), 605.1a (the life is part of the mana ability)
    @Test
    fun renewerGainsLifeWithANissa() = scenario {
        alice.battlefield(renewer)
        alice.battlefield(nissa, counters = loyal)
        alice.activates(renewer, color = Color.Blue)
        expect {
            stack.isEmpty()
            alice.life shouldBe 22
        }
        assertEquals(1, alice.pool.size)
    }

    // CR 608.2c: another player's Nissa isn't one you control
    @Test
    fun renewerNeedsYourOwnNissa() = scenario {
        alice.battlefield(renewer)
        bob.battlefield(nissa, counters = loyal)
        alice.activates(renewer, color = Color.Green)
        expect { alice.life shouldBe 20 }
        assertEquals(1, alice.pool.size)
    }

    // CR 603.6c, 603.10a: sacrificed as a cost, or destroyed by an opponent, its controller gets the Zombie
    @Test
    fun barrowSacrificedMakesAZombie() = scenario {
        alice.battlefield(rivulet, barrow, "Island", "Island")
        bob.library(*Array(5) { "Forest" })
        alice.activates(rivulet, ability = 2, target = "bob", paying = listOf("Island", "Island#1"), choosing = listOf(barrow))
        resolveAll()
        expect {
            alice.battlefield has "Zombie Token"
            bob.graveyard.size shouldBe 4
        }
    }

    @Test
    fun barrowDestroyedMakesItsControllerAZombie() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(quake)
        bob.battlefield(barrow)
        alice.casts(quake, target = barrow)
        resolveAll()
        expect {
            bob.graveyard has barrow
            bob.battlefield has "Zombie Token"
            "Zombie Token".power shouldBe 2
            "Zombie Token".colors shouldBe listOf(Color.Black)
        }
    }

    // CR 613.4c, 602.5d
    @Test
    fun oasisPumpsAtSorcerySpeed() = scenario {
        alice.battlefield(oasis, bear, "Forest", "Forest", "Forest")
        alice.activates(oasis, ability = 2, target = bear)
        resolveAll()
        expect {
            bear.power shouldBe 5
            bear.toughness shouldBe 5
            alice.graveyard has oasis
        }
    }

    @Test
    fun oasisCantPumpInCombat() = scenario {
        alice.battlefield(oasis, bear, "Forest", "Forest", "Forest")
        assertTrue(offers(alice, oasis, 2))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        assertFalse(offers(alice, oasis, 2))
        assertTrue(offers(alice, oasis, 0))
    }

    // CR 205.1b, 613.4b, 508.1a (a land under your control since the turn began can attack), 514.2
    @Test
    fun vengefulDesertAttacks() = scenario {
        alice.battlefield(vengeful, "Forest", "Forest")
        alice.graveyard(dune, bear)
        alice.library("Forest")
        bob.library("Forest", "Forest")
        alice.activates(vengeful, ability = 1, paying = listOf("Forest", "Forest#1"))
        playOut(dune)
        expect {
            alice.exile has dune
            alice.graveyard has bear
            vengeful.types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            vengeful.subtypes.toSet() shouldBe setOf(Subtype("Desert"), Subtype("Elemental"))
            vengeful.colors shouldBe emptyList()
            vengeful.toughness shouldBe 4
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(vengeful)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 17 }
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect { vengeful.types shouldBe listOf(CardType.Land) }
    }

    // CR 302.6: a creature that came under your control this turn can't be tapped for its {T} ability, land or not
    @Test
    fun vengefulDesertPlayedThisTurnCantTapAsACreature() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(vengeful)
        alice.graveyard(dune)
        alice.plays(vengeful)
        assertTrue(offers(alice, vengeful, 0))
        alice.activates(vengeful, ability = 1, paying = listOf("Forest", "Forest#1"))
        playOut(dune)
        expect {
            vengeful.types.toSet() shouldBe setOf(CardType.Land, CardType.Creature)
            vengeful.tapped shouldBe false
        }
        assertFalse(offers(alice, vengeful, 0))
    }

    // CR 118.3: the cost takes a land card from your own graveyard
    @Test
    fun vengefulDesertNeedsALandCardInYourGraveyard() = scenario {
        alice.battlefield(vengeful, "Forest", "Forest")
        alice.graveyard(bear)
        bob.graveyard(dune)
        assertTrue(offers(alice, vengeful, 0))
        assertFalse(offers(alice, vengeful, 1))
    }

    // CR 122.1a, 704.5f; an opponent's creature only, any opponent's
    @Test
    fun deadlandsShrinkAnOpponentsCreature() = scenario(players = 3) {
        alice.battlefield(deadlands, bear, *Array(4) { "Swamp" })
        bob.battlefield(ogre)
        carol.battlefield(shambler)
        alice.activates(deadlands, ability = 2)
        assertEquals(setOf(target(ogre), target(shambler)), decision<Decision.Targets>().options.toSet())
        playOut(shambler)
        expect {
            carol.graveyard has shambler
            bob.battlefield has ogre
            alice.graveyard has deadlands
        }
    }

    // CR 120.3a (each opponent), 113.7a + 608.2h (the land that deals the damage is gone)
    @Test
    fun ruinsBurnEachOpponent() = scenario(players = 3) {
        alice.battlefield(ruins, *Array(4) { "Mountain" })
        alice.activates(ruins, ability = 2)
        resolveAll()
        expect {
            alice.graveyard has ruins
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 611.2c: your creatures as it resolves, not one that enters later nor an opponent's
    @Test
    fun alabasterDunesPumpYourCreatures() = scenario {
        alice.battlefield(alabaster, bear, *Array(4) { "Plains" }, "Island")
        alice.hand(sprite)
        bob.battlefield(ogre)
        alice.activates(alabaster, ability = 2, paying = listOf("Plains", "Plains#1", "Plains#2", "Plains#3"))
        resolveAll()
        alice.casts(sprite)
        resolveAll()
        expect {
            bear.power shouldBe 3
            bear.toughness shouldBe 3
            sprite.power shouldBe 1
            ogre.power shouldBe 3
        }
    }

    // CR 302.6: tapping a creature that isn't its own {T} ability works with a summoning-sick one; it pays {R}
    @Test
    fun bivouacTapsASummoningSickCreature() = scenario {
        alice.battlefield(bivouac)
        alice.battlefield(bear, sick = true)
        alice.hand(scorch)
        alice.casts(scorch, target = "bob")
        playOut()
        expect {
            bivouac.tapped shouldBe true
            bear.tapped shouldBe true
            bob.life shouldBe 19
        }
    }

    // CR 118.3: with every creature tapped it makes only {C}
    @Test
    fun bivouacNeedsAnUntappedCreature() = scenario {
        alice.battlefield(bivouac)
        alice.battlefield(bear, tapped = true)
        bob.battlefield(ogre)
        assertTrue(offers(alice, bivouac, 0))
        assertFalse(offers(alice, bivouac, 1))
    }
}
