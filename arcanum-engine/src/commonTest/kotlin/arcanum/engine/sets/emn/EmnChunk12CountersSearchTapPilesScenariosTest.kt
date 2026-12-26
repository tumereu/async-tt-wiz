package arcanum.engine.sets.emn

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.heal
import arcanum.engine.sets.blb.Blb.idol
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.p1p1
import arcanum.engine.sets.blb.Blb.rabbitCall
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * EMN chunk 12 in play: what the cards share with earlier sets only in wording is played where it meets something else: another controller, a
 * source or a target that has gone, several spells or permanents at once, a third player.
 */
class EmnChunk12CountersSearchTapPilesScenariosTest {
    private val vanguard = Cards.invent("Bonefield Vanguard", "{2}{B}", "Creature — Zombie",
        "This creature gets +1/+1 for each creature card in your graveyard.", "1/1")
    private val throng = Cards.invent("Gallowsgrave Throng", "{4}{B}{B}", "Creature — Zombie", """
        This creature enters with five +1/+1 counters on it.
        Whenever a player casts a spell, remove a +1/+1 counter from this creature. If you do, create a 2/2 black Zombie creature token.
    """, "0/0")
    private val flask = Cards.invent("Clouded Prism Flask", "{1}", "Artifact", """
        This artifact enters tapped.
        {2}, {T}, Sacrifice this artifact: Add two mana in any combination of colors.
        When this artifact is put into a graveyard from the battlefield, draw a card.
    """)
    private val warden = Cards.invent("Maren, Apostate Warden", "{2}{W}", "Legendary Creature — Human Soldier", """
        First strike
        Creatures and nonbasic lands your opponents control enter tapped.
    """, "3/2")
    private val moonlock = Cards.invent("Tidal Moonlock", "{2}{U}", "Enchantment",
        "When an opponent casts a spell, sacrifice this enchantment and counter that spell.")
    private val oath = Cards.invent("Oath of Corvessa", "{2}{B}", "Legendary Enchantment", """
        When Oath of Corvessa enters, each opponent sacrifices a creature of their choice.
        At the beginning of each end step, if a planeswalker entered the battlefield under your control this turn, create a 2/2 black Zombie creature token.
    """)
    private val hermit = Cards.invent("Rootbound Hermit", "{1}{G}", "Creature — Human Druid",
        "When this creature dies, you may search your library for a basic land card, put it onto the battlefield tapped, then shuffle.", "0/3")
    private val exorcist = Cards.invent("Cellar Exorcist", "{3}{W}", "Creature — Human Soldier",
        "Whenever this creature attacks, tap target creature defending player controls.", "3/2")
    private val crier = Cards.invent("Mistbell Crier", "{2}{U}", "Creature — Spirit", """
        Flash
        Flying
        Whenever this creature or another Spirit you control enters, tap target creature an opponent controls.
    """, "2/1")
    private val fortune = Cards.invent("Twofold Fortune", "{3}{U}", "Instant",
        "Target opponent looks at the top four cards of your library and separates them into a face-down pile and a face-up pile. " +
            "Put one pile into your hand and the other into your graveyard.")

    private val regent = Cards.invent("Corvessa, Grave Regent", "{1}{B}", "Legendary Planeswalker — Corvessa", "[−1]: You gain 1 life.", loyalty = "1")
    private val wanderer = Cards.invent("Lantern Walker", "{1}{U}", "Creature — Spirit", "Flash", "2/2")
    private val steadfast = Cards.invent("Steadfast Oxling E12", "{G}", "Creature — Ox", "This spell can't be countered.", "1/1")
    private val hollow = Cards.invent("Fogbound Hollow E12", null, "Land", "{T}: Add {C}.")
    private val banner = Cards.invent("Vigil Banner E12", "{1}{W}", "Enchantment", "Creatures you control get +1/+1.")
    private val slay = Cards.invent("Sudden Slaying E12", "{B}", "Instant", "Destroy target creature.")
    private val banish = Cards.invent("Gravewipe Rite", "{W}", "Instant", "Exile target card from a graveyard.")
    private val verse = Cards.invent("Stormlit Verse E12", "{U}{R}", "Instant", "Stormlit Verse E12 deals 3 damage to any target.")
    private val sway = Cards.invent("Unbidden Sway E12", "{U}", "Sorcery", "Gain control of target creature.")
    private val seize = Cards.invent("Usurp the Pact E12", "{R}", "Sorcery", "Gain control of target creature or planeswalker until end of turn.")
    private val recall = Cards.invent("Rites of Return E12", "{B}", "Instant",
        "Return target creature or planeswalker card from your graveyard to the battlefield.")
    private val dawn = Cards.invent("Teeming Dawn E12", "{W}", "Sorcery", "Return all creature cards from your graveyard to the battlefield.")
    private val rollCall = Cards.invent("Roll Call of the Fallen E12", "{B}", "Sorcery",
        "Each player chooses a creature type. Each player returns all creature cards of a type chosen this way from their graveyard to the battlefield.")

    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })

    // ---- A bonus for each creature card in the graveyard

    // CR 109.5: "your graveyard" is its current controller's; a land card there doesn't count, nor do the other players' graveyards
    @Test
    fun theVanguardCountsItsNewControllersGraveyard() = scenario(players = 3) {
        alice.battlefield(vanguard)
        alice.graveyard(bear, ogre, "Island")
        bob.graveyard(bear)
        bob.hand(sway)
        carol.graveyard(giant, giant, giant)
        turn(number = 2, active = bob)
        expect {
            vanguard.power shouldBe 3
            vanguard.toughness shouldBe 3
        }
        bob.castsWithoutCosts(sway, target = vanguard)
        resolve()
        expect {
            vanguard.controller shouldBe bob.id
            vanguard.power shouldBe 2
            vanguard.toughness shouldBe 2
        }
    }

    // CR 704.5g, 120.6: 2 damage doesn't kill the 3/3, but is lethal once a creature card has left the graveyard and it's a 2/2
    @Test
    fun aShrinkingVanguardDiesOfEarlierDamage() = scenario {
        alice.battlefield(vanguard)
        alice.graveyard(bear, ogre)
        bob.battlefield("Mountain", "Plains")
        bob.hand(shock, banish)
        turn(number = 2, active = bob)
        bob.casts(shock, target = vanguard)
        resolveAll()
        expect { alice.battlefield has vanguard }
        bob.casts(banish, target = ogre)
        resolveAll()
        expect {
            alice.exile has ogre
            alice.graveyard has vanguard
        }
    }

    // ---- Counters turned into Zombies

    // CR 614.1c: five counters; CR 603.2: its own spell makes nothing, it isn't on the battlefield as it's cast; CR 603.3: any player's later spell
    // does, and that ability goes on the Stack above the spell and resolves first
    @Test
    fun anyPlayersSpellTurnsACounterIntoAZombie() = scenario(players = 3) {
        lands(alice, "Swamp", 6)
        alice.hand(throng)
        carol.battlefield("Plains")
        carol.hand(heal)
        alice.casts(throng)
        expect { stack.names shouldBe listOf(throng) }
        allPass()
        expect {
            throng.counters(p1p1) shouldBe 5
            throng.power shouldBe 5
            throng.toughness shouldBe 5
        }
        alice.passes()
        bob.passes()
        carol.casts(heal)
        expect { stack.names shouldBe listOf(heal, "ability of $throng") }
        allPass()
        assertEquals(alice.id, state.objOrThrow(tokens("Zombie Token").single()).controller)
        expect {
            throng.counters(p1p1) shouldBe 4
            carol.life shouldBe 20
        }
        resolveAll()
        expect { carol.life shouldBe 22 }
    }

    // CR 118.12, 118.3: two abilities and one counter: the second to resolve has nothing to remove and makes no Zombie; the Banner keeps the 0/0
    // on the battlefield
    @Test
    fun withoutACounterLeftThereIsNoZombie() = scenario(players = 3) {
        alice.battlefield(throng, counters = listOf(p1p1 to 1))
        alice.battlefield(banner)
        lands(bob, "Plains", 2)
        bob.hand(heal, heal)
        turn(number = 2, active = bob)
        bob.casts(heal)
        bob.casts(heal)
        expect { stack.size shouldBe 4 }
        resolveAll()
        assertEquals(1, tokens("Zombie Token").size)
        expect {
            alice.battlefield has throng
            throng.counters(p1p1) shouldBe 0
            throng.power shouldBe 1
            bob.life shouldBe 24
        }
    }

    // CR 118.12, 400.7: the Slaying's ability resolves before the Slaying and makes a Zombie; the Balm's finds the Throng gone, so none
    @Test
    fun aThrongThatDiedHasNoCounterToRemove() = scenario(players = 3) {
        alice.battlefield(throng, counters = listOf(p1p1 to 5))
        bob.battlefield("Plains")
        bob.hand(heal)
        carol.battlefield("Swamp")
        carol.hand(slay)
        turn(number = 2, active = bob)
        bob.casts(heal)
        bob.passes()
        carol.casts(slay, target = throng)
        resolveAll()
        assertEquals(1, tokens("Zombie Token").size)
        expect {
            alice.graveyard has throng
            bob.life shouldBe 22
        }
    }

    // ---- An artifact sacrificed for mana

    // CR 601.2g, 605.3a: used while the spell is being cast, its {2} paid by two Plains, it adds one mana of each color the spell needs; CR 603.3:
    // its last ability waits until the spell has been cast, so it's put on the Stack above the spell
    @Test
    fun theFlaskPaysForATwoColoredSpellAndDrawsFirst() = scenario {
        lands(alice, "Plains", 2)
        alice.battlefield(flask)
        alice.hand(verse)
        alice.library(bear)
        alice.casts(verse, target = "bob")
        expect {
            alice.graveyard has flask
            stack.names shouldBe listOf(verse, "ability of $flask")
        }
        allPass()
        expect {
            alice.hand has bear
            bob.life shouldBe 20
        }
        allPass()
        expect { bob.life shouldBe 17 }
    }

    // CR 603.3a, 603.10a: the player who controlled it as it left the battlefield draws, although it goes to its owner's graveyard
    @Test
    fun aStolenFlaskDrawsForItsLastController() = scenario(players = 3) {
        alice.battlefield(flask)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(flask), duration = Duration.Indefinitely)
        alice.library(giant)
        lands(bob, "Swamp", 2)
        bob.library(bear)
        turn(number = 2, active = bob)
        bob.activates(flask, color = Color.Blue)
        assertEquals(listOf<Color?>(Color.Blue, Color.Blue), bob.pool.map { it.color })
        resolveAll()
        expect {
            alice.graveyard has flask
            alice.library has giant
            bob.hand has bear
        }
    }

    // ---- Creatures and nonbasic lands that enter tapped

    // CR 614.1d, 614.12: each opponent's creatures, a token too, and nonbasic lands; not their basic lands or artifacts, nor its controller's own
    // creatures
    @Test
    fun theWardenTapsEachOpponentsCreaturesAndNonbasicLands() = scenario(players = 3) {
        alice.battlefield(warden)
        lands(alice, "Island", 2)
        alice.hand(wanderer)
        lands(bob, "Plains", 3)
        bob.hand("Swamp", rabbitCall, idol)
        lands(carol, "Forest", 2)
        carol.hand(hollow, bear)
        listOf(alice, bob, carol).forEach { it.library("Mountain", "Mountain") }
        turn(number = 2, active = bob)
        bob.plays("Swamp")
        expect { "Swamp".tapped shouldBe false }
        bob.casts(rabbitCall)
        resolveAll()
        bob.casts(idol)
        resolveAll()
        expect {
            "Rabbit Token".tapped shouldBe true
            idol.tapped shouldBe false
        }
        bob.passes()
        carol.passes()
        alice.casts(wanderer)
        resolveAll()
        expect { wanderer.tapped shouldBe false }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        carol.plays(hollow)
        carol.casts(bear, paying = listOf("Forest", "Forest"))
        resolveAll()
        expect {
            hollow.tapped shouldBe true
            bear.tapped shouldBe true
        }
    }

    // CR 614.4, 614.12: an effect has to exist before the event it changes, so a creature that enters together with the Warden enters untapped
    @Test
    fun aCreatureEnteringTogetherWithTheWardenEntersUntapped() = scenario(players = 3) {
        alice.graveyard(warden)
        alice.hand(rollCall)
        bob.graveyard(bear)
        alice.castsWithoutCosts(rollCall)
        resolve()
        repeat(3) {
            val choice = decision<Decision.ChooseSubtype>()
            answer(Answer.SubtypeChoice(Subtype(if (choice.player == alice.id) "Human" else "Bear")))
        }
        playOut()
        expect {
            alice.battlefield has warden
            bob.battlefield has bear
            bear.tapped shouldBe false
        }
    }

    // ---- An enchantment that counters a spell

    // CR 603.2: cast before the first ability resolves, Carol's spell triggers it again, and that ability resolves first; CR 608.2c, 609.3: Bob's
    // spell is countered as well, though there's no enchantment left to sacrifice (no "if you do")
    @Test
    fun theMoonlockCountersEverySpellCastWhileItIsThere() = scenario(players = 3) {
        alice.battlefield(moonlock)
        bob.battlefield("Plains")
        bob.hand(heal)
        carol.battlefield("Plains")
        carol.hand(heal)
        turn(number = 2, active = bob)
        bob.casts(heal)
        bob.passes()
        carol.casts(heal)
        expect { stack.names shouldBe listOf(heal, "ability of $moonlock", heal, "ability of $moonlock") }
        allPass()
        expect {
            alice.graveyard has moonlock
            carol.graveyard has heal
            stack.size shouldBe 2
        }
        resolveAll()
        expect {
            bob.graveyard has heal
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 101.2, 608.2c: a spell that can't be countered resolves, and the enchantment is sacrificed all the same; Alice's own spell doesn't trigger it
    @Test
    fun theMoonlockIsSpentOnASpellThatCantBeCountered() = scenario {
        alice.battlefield(moonlock, "Plains")
        alice.hand(heal)
        bob.battlefield("Forest")
        bob.hand(steadfast)
        turn(number = 2, active = bob)
        bob.passes()
        alice.casts(heal)
        expect { stack.names shouldBe listOf(heal) }
        resolveAll()
        bob.casts(steadfast)
        resolveAll()
        expect {
            alice.graveyard has moonlock
            bob.battlefield has steadfast
        }
    }

    // ---- A planeswalker that entered this turn

    // CR 101.4, 701.21a: each opponent sacrifices a creature of their choice, Carol having none; CR 603.4: the planeswalker entered before the Oath
    // did and has gone since, but it entered under your control this turn
    @Test
    fun theOathRemembersAPlaneswalkerThatHasGone() = scenario(players = 3) {
        lands(alice, "Swamp", 5)
        alice.battlefield(ogre)
        alice.hand(regent, oath)
        bob.battlefield(bear, giant)
        alice.casts(regent)
        resolveAll()
        alice.activates(regent)
        resolveAll()
        expect { alice.graveyard has regent }
        alice.casts(oath)
        allPass()
        allPass()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(bear)
        expect {
            bob.graveyard has bear
            bob.battlefield.names shouldBe listOf(giant)
            alice.battlefield has ogre
        }
        advanceTo(TurnStep.End)
        expect { stack.names shouldBe listOf("ability of $oath") }
        resolveAll()
        assertEquals(1, tokens("Zombie Token").size)
    }

    // CR 603.4: what counts is under whose control it entered: Alice's Oath sees the planeswalker Bob has taken since, Bob's own Oath doesn't; "each
    // end step" is Bob's too
    @Test
    fun theOathAsksUnderWhoseControlThePlaneswalkerEntered() = scenario(players = 3) {
        alice.battlefield(oath)
        alice.graveyard(regent)
        alice.hand(recall)
        bob.battlefield(oath)
        bob.hand(seize)
        turn(number = 2, active = bob)
        alice.castsWithoutCosts(recall, target = regent)
        resolve()
        bob.castsWithoutCosts(seize, target = regent)
        resolve()
        expect { regent.controller shouldBe bob.id }
        beginStep(TurnStep.End)
        assertEquals(1, state.stack.size)
        resolveStack()
        assertEquals(alice.id, state.objOrThrow(tokens("Zombie Token").single()).controller)
    }

    // ---- A search as a creature dies

    // CR 603.3a, 603.10a, 109.5: "your library" is that of the player who controlled it as it died, though it goes to its owner's graveyard
    @Test
    fun aStolenHermitSearchesItsLastControllersLibrary() = scenario(players = 3) {
        alice.battlefield(hermit)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(hermit), duration = Duration.Indefinitely)
        alice.library("Plains")
        bob.battlefield("Swamp")
        bob.library(bear, "Forest", giant)
        bob.hand(slay)
        turn(number = 2, active = bob)
        bob.casts(slay, target = hermit)
        playOut("Forest")
        expect {
            alice.graveyard has hermit
            alice.library has "Plains"
            bob.battlefield has "Forest"
            "Forest".tapped shouldBe true
            bob.library.size shouldBe 2
        }
    }

    // ---- Tapping a creature

    // CR 508.5: attacking Carol's planeswalker, its defending player is Carol; killed before the ability resolves, it was attacking her all the same
    @Test
    fun theExorcistTapsForAPlaneswalkersControllerEvenWhenKilled() = scenario(players = 3) {
        alice.battlefield(exorcist)
        bob.battlefield(ogre, "Swamp")
        bob.hand(slay)
        carol.battlefield(bear, giant)
        carol.battlefield(regent, counters = listOf(CounterKind.Loyalty to 3))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(exorcist, defender = regent)
        assertEquals(setOf(target(bear), target(giant)), decision<Decision.Targets>().options.toSet())
        targets(giant)
        alice.passes()
        bob.casts(slay, target = exorcist)
        resolveAll()
        expect {
            alice.graveyard has exorcist
            giant.tapped shouldBe true
            bear.tapped shouldBe false
        }
    }

    // CR 603.6a, 603.2c: the Crier sees itself and the Spirit that enters with it: two abilities, each with a target of its own among all
    // opponents' creatures, and none for the Bear; a Spirit an opponent controls doesn't trigger it
    @Test
    fun theCrierSeesASpiritThatEntersWithIt() = scenario(players = 3) {
        alice.graveyard(crier, wanderer, bear)
        alice.hand(dawn)
        bob.battlefield(ogre)
        bob.hand(wanderer)
        carol.battlefield(giant)
        alice.castsWithoutCosts(dawn)
        resolve()
        (pending as? Decision.OrderTriggers)?.let { d -> answer(Answer.Order(d.triggers.map { it.index })) }
        targets(ogre)
        targets(giant)
        assertEquals(2, state.stack.size)
        resolveStack()
        expect {
            ogre.tapped shouldBe true
            giant.tapped shouldBe true
        }
        bob.castsWithoutCosts(wanderer)
        resolve()
        expect {
            bob.battlefield has wanderer
            stack.isEmpty()
        }
    }

    // ---- A face-down pile and a face-up pile

    // CR 700.3a, 700.3d, 609.3: of the three cards there are, the chosen opponent puts none in the face-up pile; you choose without seeing the
    // other three, and an empty pile puts nothing into the graveyard
    @Test
    fun thePilesMayBeThreeCardsAndNone() = scenario(players = 3) {
        lands(alice, "Island", 4)
        alice.hand(fortune)
        alice.library(bear, ogre, giant)
        alice.casts(fortune, target = "carol")
        allPass()
        val separating = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, separating.player)
        assertEquals(3, separating.options.size)
        carol.answers(Answer.Objects(emptyList()))
        assertEquals(alice.id, pending?.player)
        val seen = Host.visible(state, alice.id)
        assertTrue(separating.options.none { it in seen }, "Alice sees none of the face-down cards")
        alice.answers(Answer.Option("second"))
        resolveAll()
        expect {
            alice.hand.size shouldBe 3
            alice.graveyard.names shouldBe listOf(fortune)
        }
    }

    // CR 700.3a, 701.20a: you and the third player see the face-up pile, neither of you the other one
    @Test
    fun onlyTheFaceUpPileIsShown() = scenario(players = 3) {
        lands(alice, "Island", 4)
        alice.hand(fortune)
        alice.library(bear, ogre, giant, idol)
        alice.casts(fortune, target = "carol")
        allPass()
        val separated = decision<Decision.ChooseObjects>().options
        carol.chooses(bear, giant)
        listOf(alice, bob).forEach { player ->
            val seen = Host.visible(state, player.id)
            assertEquals(setOf<String?>(bear, giant), separated.filter { it in seen }.map { nameOf(state.objOrThrow(it)) }.toSet(), "$player sees the face-up pile")
        }
        alice.answers(Answer.Option("first"))
        resolveAll()
        expect {
            alice.hand has bear
            alice.hand has giant
            alice.graveyard has ogre
            alice.graveyard has idol
        }
    }
}
