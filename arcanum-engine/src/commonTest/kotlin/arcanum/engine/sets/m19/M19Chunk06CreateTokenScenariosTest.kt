package arcanum.engine.sets.m19

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.CardRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * M19 chunk 06, played: tokens made by a dies trigger that sacrifices its source, by a discard caused by an opponent, by cards leaving a
 * graveyard (an activation's cost among them), by an attack (several tokens entering attacking), at each end step after life was gained,
 * and by a planeswalker's emblem that searches for a permanent card. The cards are invented, with the real cards' oracle text.
 */
class M19Chunk06CreateTokenScenariosTest {
    private val vigil = Cards.invent("Pridewarden's Vigil", "{2}{W}{W}", "Enchantment", """
        Whenever a creature or planeswalker you control dies, you may sacrifice this enchantment. If you do, create a 4/4 white Avatar creature token with flying.
        When a spell or ability an opponent controls causes you to discard this card, if you control a Plains, create a 4/4 white Avatar creature token with flying.
    """)
    private val urn = Cards.invent("Haunted Ossuary Urn", "{3}", "Artifact",
        "Whenever one or more creature cards leave your graveyard, create a 1/1 black Bat creature token with flying.")
    private val clutch = Cards.invent("Wyrmling Clutch", "{2}{R}", "Creature — Dragon Egg", """
        Defender
        When this creature dies, create a 2/2 red Dragon creature token with flying and "{R}: This token gets +1/+0 until end of turn."
    """, "0/2")
    private val drillmaster = Cards.invent("Cryptyard Drillmaster", "{B}{B}", "Creature — Zombie Soldier",
        "{2}{B}, Exile a creature card from your graveyard: Create a tapped 2/2 black Zombie creature token.", "3/2")
    private val warcaller = Cards.invent("Pridemane Warcaller", "{2}{W}{W}", "Creature — Cat Soldier",
        "Whenever this creature attacks, create two 1/1 white Cat creature tokens with lifelink that are tapped and attacking.", "4/4")
    private val barrows = Cards.invent("Unseal the Barrows", "{3}{B}{B}", "Enchantment",
        "Whenever a nontoken creature you control dies, create a 2/2 black Zombie creature token.")
    private val courtlord = Cards.invent("Sanguine Courtlord", "{3}{W}{B}", "Creature — Vampire Soldier", """
        Flying
        At the beginning of each end step, if you gained life this turn, create a 1/1 black Bat creature token with flying.
    """, "2/4")
    private val cherub = Cards.invent("Effulgent Cherub", "{1}{W}{W}", "Creature — Angel", """
        Flying
        At the beginning of each end step, if you gained 5 or more life this turn, create a 4/4 white Angel creature token with flying and vigilance.
        {3}{W}{W}{W}: Until end of turn, this creature gets +2/+2 and gains lifelink.
    """, "3/3")
    private val velkarr = Cards.invent("Velkarr, Gearwright Savant", "{3}{U}{U}", "Legendary Planeswalker — Velkarr", """
        [+1]: Create a 1/1 colorless Thopter artifact creature token with flying.
        [0]: Draw a card. If you control three or more artifacts, draw two cards instead.
        [−9]: You get an emblem with "At the beginning of your end step, search your library for a permanent card, put it onto the battlefield, then shuffle."
    """, loyalty = "5")

    private val trooper = Cards.invent("Lumbering Trooper", "{1}{W}", "Creature — Soldier", "", "2/2")
    private val recluse = Cards.invent("Snapping Recluse", "{2}{G}", "Creature — Turtle", "", "3/3")
    private val strider = Cards.invent("Gale Strider", "{3}{U}", "Creature — Bird", "Flying", "4/4")
    private val jab = Cards.invent("Scalding Jab", "{R}", "Instant", "Scalding Jab deals 3 damage to target creature.")
    private val gnaw = Cards.invent("Cerebral Gnaw", "{B}", "Sorcery", "Target player discards a card.")
    private val purge = Cards.invent("Barrowwind Purge", "{1}{B}", "Sorcery", "Exile all cards from all graveyards.")
    private val ruin = Cards.invent("Barrowfall Ruin", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")
    private val draught = Cards.invent("Mending Draught", "{W}", "Instant", "You gain 3 life.")
    private val trinket = Cards.invent("Brass Cog Trinket", "{1}", "Artifact")

    /** A creature Alice controls dies: she sacrifices the enchantment and gets a 4/4 flying Avatar. */
    // CR 700.4, 603.6c (dies), 118.12 ("you may sacrifice … If you do"), 701.21a (sacrifice)
    @Test
    fun aCreatureDyingLetsHerSacrificeItForAnAvatar() = scenario {
        alice.battlefield(vigil, trooper)
        alice.hand(jab)
        alice.castsWithoutCosts(jab, target = trooper)
        playOut(may = true)
        expect {
            trooper.zone shouldBe Zone.Graveyard
            vigil.zone shouldBe Zone.Graveyard
        }
        val avatar = tokens("Avatar Token").single()
        expect {
            val ref = CardRef(avatar, "Avatar Token")
            ref.power shouldBe 4
            ref.toughness shouldBe 4
            ref hasKeyword Keyword.Flying.kind
        }
    }

    /** Declining the sacrifice keeps the enchantment and makes no Avatar. */
    // CR 118.12: "If you do" is false when the optional cost isn't paid
    @Test
    fun decliningTheSacrificeMakesNoAvatar() = scenario {
        alice.battlefield(vigil, trooper)
        alice.hand(jab)
        alice.castsWithoutCosts(jab, target = trooper)
        playOut(may = false)
        expect { vigil.zone shouldBe Zone.Battlefield }
        assertTrue(tokens("Avatar Token").isEmpty())
    }

    /** Carol's spell makes Alice discard it while she controls a Plains: it triggers from her hand (the audit's doubt: a false alarm). */
    // CR 701.9a (discard), 113.6k (a trigger that can't trigger from the battlefield works where it can: the hand), 603.4 (if you control a
    // Plains)
    @Test
    fun discardedByAnOpponentsSpellWithAPlainsMakesAnAvatar() = scenario(players = 3) {
        alice.battlefield("Plains")
        alice.hand(vigil)
        carol.hand(gnaw)
        carol.castsWithoutCosts(gnaw, target = "alice")
        playOut()
        expect { vigil.zone shouldBe Zone.Graveyard }
        val avatar = tokens("Avatar Token").single()
        assertEquals(alice.id, state.objOrThrow(avatar).controller)
    }

    /** Without a Plains the discard trigger's condition is false: no Avatar. */
    // CR 603.4: an intervening "if" is checked as it triggers and as it resolves
    @Test
    fun discardedWithoutAPlainsMakesNoAvatar() = scenario(players = 3) {
        alice.battlefield("Island")
        alice.hand(vigil)
        bob.hand(gnaw)
        bob.castsWithoutCosts(gnaw, target = "alice")
        playOut()
        expect { vigil.zone shouldBe Zone.Graveyard }
        assertTrue(tokens("Avatar Token").isEmpty())
    }

    /** Exiling a creature card from her graveyard to pay the Drillmaster's cost makes a Bat, and the ability a tapped Zombie. */
    // CR 602.2b, 118.3 (an exile cost), 603.10a (leaving the graveyard), 111.1 (a tapped token)
    @Test
    fun theDrillmastersCostMakesABatAndItsEffectATappedZombie() = scenario {
        alice.battlefield(urn, drillmaster, "Swamp", "Swamp", "Swamp")
        alice.graveyard(trooper, "Plains")
        alice.activates(drillmaster, choosing = listOf(trooper))
        playOut()
        expect { trooper.zone shouldBe Zone.Exile }
        assertEquals(1, tokens("Bat Token").size)
        val zombie = tokens("Zombie Token").single()
        assertTrue(state.objOrThrow(zombie).tapped)
    }

    /** Two creature cards leaving her graveyard together make one Bat; another player's creature card leaving makes none. */
    // CR 603.2c (one or more: one event), 400.3 (her graveyard holds her cards)
    @Test
    fun creatureCardsLeavingTogetherMakeOneBat() = scenario {
        alice.battlefield(urn)
        alice.graveyard(trooper, recluse, "Plains")
        bob.graveyard(strider)
        alice.hand(purge)
        alice.castsWithoutCosts(purge)
        playOut()
        expect { strider.zone shouldBe Zone.Exile }
        assertEquals(1, tokens("Bat Token").size)
    }

    /** Only noncreature cards leave her graveyard, and a creature card leaves another player's: no Bat. */
    // CR 603.2: the event must be a creature card leaving her graveyard
    @Test
    fun landCardsLeavingMakeNoBat() = scenario {
        alice.battlefield(urn)
        alice.graveyard("Plains", "Island")
        bob.graveyard(strider)
        alice.hand(purge)
        alice.castsWithoutCosts(purge)
        playOut()
        expect { strider.zone shouldBe Zone.Exile }
        assertTrue(tokens("Bat Token").isEmpty())
    }

    /** The egg dies; its Dragon token has the quoted ability and pumps itself. */
    // CR 700.4, 111.4 (the token's ability in quotes), 602.1, 613.4c
    @Test
    fun theEggDiesIntoADragonThatPumpsItself() = scenario {
        alice.battlefield(clutch, "Mountain")
        alice.hand(jab)
        alice.castsWithoutCosts(jab, target = clutch)
        playOut()
        val dragon = tokens("Dragon Token").single()
        alice.activates("Dragon Token", paying = listOf("Mountain"))
        resolveAll()
        expect {
            val ref = CardRef(dragon, "Dragon Token")
            ref.power shouldBe 3
            ref.toughness shouldBe 2
            ref hasKeyword Keyword.Flying.kind
        }
    }

    /** Two Cats enter tapped and attacking; Alice sends one at Bob and one at Carol, and their lifelink gains her life. */
    // CR 508.4 (each token's controller chooses what it attacks), 508.3a (they weren't declared as attackers), 702.15b (lifelink)
    @Test
    fun theCatsEnterAttackingThePlayersAliceChooses() = scenario(players = 3) {
        alice.battlefield(warcaller)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(warcaller, defender = "bob")
        resolveAll()
        decision<Decision.Targets>()
        answer(Answer.Targets(listOf(target("bob"))))
        decision<Decision.Targets>()
        answer(Answer.Targets(listOf(target("carol"))))
        resolveAll()
        val cats = tokens("Cat Token")
        assertEquals(2, cats.size)
        assertTrue(cats.all { state.objOrThrow(it).tapped })
        assertEquals(setOf(TargetRef.Player(bob.id), TargetRef.Player(carol.id)),
            state.combat!!.attackers.filter { it.id in cats }.map { it.target }.toSet())
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 15
            carol.life shouldBe 19
            alice.life shouldBe 22
        }
    }

    /** A nontoken creature dying makes a Zombie; the Zombie token dying, and Bob's creature, make none. */
    // CR 700.4, 111.1, 603.10a (a token that died was a token)
    @Test
    fun onlyHerNontokenCreaturesMakeZombies() = scenario {
        alice.battlefield(barrows, trooper, recluse)
        alice.hand(jab, ruin)
        bob.battlefield(strider)
        alice.castsWithoutCosts(jab, target = trooper)
        playOut()
        val first = tokens("Zombie Token").single()
        alice.castsWithoutCosts(ruin)
        playOut()
        val zombies = tokens("Zombie Token")
        assertEquals(1, zombies.size)
        assertFalse(first in zombies)
        expect {
            recluse.zone shouldBe Zone.Graveyard
            strider.zone shouldBe Zone.Graveyard
        }
    }

    /** Alice gains life on Bob's turn: a Bat at his end step; on Carol's turn she gains none and gets no Bat. */
    // CR 513.1 (each end step), 603.4 (if you gained life this turn)
    @Test
    fun aBatAtEachEndStepAfterSheGainedLife() = scenario(players = 3) {
        alice.battlefield(courtlord)
        alice.hand(draught)
        alice.library("Plains", "Plains")
        bob.library("Island", "Island")
        carol.library("Swamp", "Swamp")
        turn(number = 2, active = bob, priority = alice)
        alice.castsWithoutCosts(draught)
        resolveAll()
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(1, tokens("Bat Token").size)
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(1, tokens("Bat Token").size)
    }

    /** Pumped with lifelink, the Cherub's 5 combat damage gains Alice 5 life: an Angel at the end step. */
    // CR 611.2a (until end of turn), 613.4c, 702.15b (lifelink), 513.1, 603.4 (gained 5 or more life this turn)
    @Test
    fun pumpedWithLifelinkItGainsFiveAndMakesAnAngel() = scenario {
        alice.battlefield(cherub, "Plains", "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.activates(cherub)
        resolveAll()
        expect {
            cherub.power shouldBe 5
            cherub.toughness shouldBe 5
            cherub hasKeyword Keyword.Lifelink.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cherub)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 15
            alice.life shouldBe 25
        }
        advanceTo(TurnStep.End)
        playOut()
        val angel = tokens("Angel Token").single()
        expect {
            val ref = CardRef(angel, "Angel Token")
            ref.power shouldBe 4
            ref hasKeyword Keyword.Vigilance.kind
            ref hasKeyword Keyword.Flying.kind
        }
    }

    /** +1 makes a colorless Thopter artifact creature, her third artifact; next turn the 0 draws two cards. */
    // CR 606.3 (one loyalty ability a turn), 105.2c (colorless), 205.2a (artifact creature), 614.1a ("draw two cards instead")
    @Test
    fun theThopterIsAThirdArtifactSoTheZeroDrawsTwo() = scenario {
        alice.battlefield(velkarr, counters = listOf(CounterKind.Loyalty to 5))
        alice.battlefield(trinket, trinket)
        alice.library("Plains", "Island", "Swamp", "Mountain")
        bob.library("Island", "Island")
        alice.activates(velkarr, ability = 0)
        resolveAll()
        val thopter = tokens("Thopter Token").single()
        expect {
            val ref = CardRef(thopter, "Thopter Token")
            ref.colors shouldBe emptyList()
            ref.types.toSet() shouldBe setOf(CardType.Artifact, CardType.Creature)
            ref hasKeyword Keyword.Flying.kind
            velkarr.counters(CounterKind.Loyalty) shouldBe 6
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        val before = alice.hand.size
        alice.activates(velkarr, ability = 1)
        resolveAll()
        expect {
            alice.hand.size shouldBe before + 2
            velkarr.counters(CounterKind.Loyalty) shouldBe 6
        }
    }

    /** The emblem's search at her end step offers permanent cards (a creature, a land), not an instant; the creature enters. */
    // CR 114.1 (emblem), 110.4a (a permanent card), 701.23a (search), 306.5b (loyalty 0: the planeswalker goes to the graveyard)
    @Test
    fun theEmblemSearchesForAPermanentCardAtHerEndStep() = scenario {
        alice.battlefield(velkarr, counters = listOf(CounterKind.Loyalty to 9))
        alice.library(jab, trooper, "Plains")
        alice.activates(velkarr, ability = 2)
        resolveAll()
        expect { velkarr.zone shouldBe Zone.Graveyard }
        advanceTo(TurnStep.End)
        while (pending !is Decision.ChooseObjects) resolve()
        val options = decision<Decision.ChooseObjects>().options
        assertEquals(setOf(card(trooper), card("Plains")), options.toSet())
        alice.chooses(trooper)
        playOut()
        expect {
            trooper.zone shouldBe Zone.Battlefield
            jab.zone shouldBe Zone.Library
        }
    }
}
