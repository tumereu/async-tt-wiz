package arcanum.engine.sets.zen

import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dgm.ownAlternative
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The ZEN Traps that ask what opponents did this turn, played: invented names with the real cards' oracle text. Alice holds the Traps. */
class ZenChunk04aTrapsScenariosTest {
    private val sealedStacks = Cards.invent("Sealed Stacks Trap", "{3}{U}{U}", "Instant — Trap", """
        If an opponent searched their library this turn, you may pay {0} rather than pay this spell's mana cost.
        Target opponent mills thirteen cards.
    """)
    private val thicketmaw = Cards.invent("Thicketmaw Trap", "{4}{G}{G}", "Instant — Trap", """
        If a creature spell you cast this turn was countered by a spell or ability an opponent controlled, you may pay {0} rather than pay this spell's mana cost.
        Look at the top seven cards of your library. You may put a creature card from among them onto the battlefield. Put the rest on the bottom of your library in any order.
    """)
    private val emberglyph = Cards.invent("Emberglyph Trap", "{4}{R}{R}", "Instant — Trap", """
        If an opponent drew three or more cards this turn, you may pay {R} rather than pay this spell's mana cost.
        Emberglyph Trap deals damage to target player equal to the number of cards in that player's hand.
    """)
    private val gearfall = Cards.invent("Gearfall Trap", "{3}{G}{G}", "Instant — Trap", """
        If an opponent had an artifact enter the battlefield under their control this turn, you may pay {1}{G} rather than pay this spell's mana cost.
        Create a 4/4 green Beast creature token.
    """)
    private val magmaflow = Cards.invent("Magmaflow Trap", "{6}{R}{R}", "Instant — Trap", """
        If an opponent had two or more lands enter the battlefield under their control this turn, you may pay {3}{R}{R} rather than pay this spell's mana cost.
        Destroy two target lands. Magmaflow Trap deals 4 damage to each creature.
    """)
    private val riptideCoil = Cards.invent("Riptide Coil Trap", "{3}{U}{U}", "Instant — Trap", """
        If an opponent had two or more creatures enter the battlefield under their control this turn, you may pay {U} rather than pay this spell's mana cost.
        Return two target creatures to their owners' hands.
    """)
    private val viperpit = Cards.invent("Viperpit Trap", "{4}{G}{G}", "Instant — Trap", """
        If a noncreature permanent under your control was destroyed this turn by a spell or ability an opponent controlled, you may pay {G} rather than pay this spell's mana cost.
        Create four 1/1 green Snake creature tokens.
    """)
    private val gravemaw = Cards.invent("Gravemaw Trap", "{2}{B}{B}", "Instant — Trap", """
        If an opponent had three or more cards put into their graveyard from anywhere this turn, you may pay {0} rather than pay this spell's mana cost.
        Exile target player's graveyard.
    """)

    private val consult = Cards.invent("Trapyard Consultation", "{U}", "Sorcery", "Search your library for a basic land card, reveal it, put it into your hand, then shuffle.")
    private val pilfer = Cards.invent("Trapyard Pilferage", "{U}{U}", "Sorcery", "Search target opponent's library for a creature card and put that card onto the battlefield under your control. Then that player shuffles.")
    private val homestead = Cards.invent("Trapyard Homestead", "{1}{G}", "Sorcery", "Search your library for a basic land card, put it onto the battlefield tapped, then shuffle.")
    private val rebuff = Cards.invent("Trapyard Rebuff", "{U}{U}", "Instant", "Counter target spell.")
    private val hijack = Cards.invent("Trapyard Hijack", "{U}{U}", "Instant", "Gain control of target spell.")
    private val mirroring = Cards.invent("Trapyard Mirroring", "{G}{U}", "Instant", "Copy target creature spell you control.")
    private val heckler = Cards.invent("Trapyard Heckler", "{1}{U}", "Creature — Wizard", "Sacrifice this creature: Counter target creature spell.", "1/1")
    private val sip = Cards.invent("Trapyard Sip", "{U}", "Sorcery", "Target player draws a card.")
    private val draught = Cards.invent("Trapyard Draught", "{1}{U}", "Sorcery", "Target player draws two cards.")
    private val recruit = Cards.invent("Trapyard Recruitment", "{W}", "Sorcery", "Create a 1/1 white Soldier creature token.")
    private val muster = Cards.invent("Trapyard Muster", "{1}{W}", "Sorcery", "Create two 1/1 white Soldier creature tokens.")
    private val annex = Cards.invent("Trapyard Annexation", "{1}{U}", "Sorcery", "Gain control of target artifact.")
    private val smite = Cards.invent("Trapyard Smiting", "{1}{B}{G}", "Sorcery", "Destroy target permanent.")
    private val levy = Cards.invent("Trapyard Levy", "{B}", "Sorcery", "Target player sacrifices an artifact of their choice.")
    private val wrecker = Cards.invent("Trapyard Wrecker", "{1}{R}", "Creature — Goblin", "Sacrifice this creature: Destroy target artifact.", "1/1")
    private val erode = Cards.invent("Trapyard Erosion", "{U}", "Sorcery", "Target player mills a card.")
    private val stag = Cards.invent("Trapyard Stag", "{1}{G}", "Creature — Elk", "", "4/4")
    private val boar = Cards.invent("Trapyard Boar", "{1}{G}", "Creature — Boar", "", "2/2")
    private val wurm = Cards.invent("Trapyard Wurm", "{4}{G}", "Creature — Wurm", "", "5/5")
    private val urn = Cards.invent("Trapyard Urn", "{1}", "Artifact", "")
    private val bell = Cards.invent("Trapyard Bell", "{1}", "Artifact", "")
    private val crown = Cards.invent("Trapyard Crown", "{1}", "Artifact", "")
    private val idol = Cards.invent("Trapyard Idol", "{1}", "Artifact", "")
    private val golem = Cards.invent("Trapyard Golem", "{4}", "Artifact Creature — Golem", "", "4/4")

    /** [player] casts [name], which resolves with what it finds or takes among [picks]. */
    private fun Scenario.played(player: ScenarioPlayer, name: String, target: String? = null, vararg picks: String) {
        player.castsWithoutCosts(name, target = target)
        playOut(*picks)
    }

    // CR 701.23a, b: an opponent's search of their own library counts, one that finds nothing too; yours and theirs of your library don't
    @Test
    fun sealedStacksIsFreeOnceAnOpponentSearchedTheirOwnLibrary() = scenario(players = 3) {
        alice.hand(sealedStacks, consult)
        alice.library("Plains", boar)
        bob.hand(pilfer, consult)
        bob.library(stag, wurm)
        carol.library(*Array(14) { "Island" })
        played(alice, consult)
        assertFalse(cheap(sealedStacks))
        played(bob, pilfer, "alice")
        assertFalse(cheap(sealedStacks))
        played(bob, consult)
        assertTrue(cheap(sealedStacks))
        alice.casts(sealedStacks, target = "carol", way = ownAlternative(sealedStacks))
        playOut()
        expect {
            carol.graveyard.size shouldBe 13
            carol.library.size shouldBe 1
        }
    }

    // CR 701.6a: not a noncreature spell, nor one you countered yourself; the creature card is put onto the battlefield, the rest on the bottom
    @Test
    fun thicketmawIsFreeOnceAnOpponentCounteredYourCreatureSpell() = scenario {
        alice.hand(thicketmaw, sip, stag, boar, rebuff)
        alice.library("Island", "Island", wurm, "Island", "Island", "Island", "Island", "Plains")
        bob.hand(rebuff, rebuff)
        alice.castsWithoutCosts(sip, target = "alice")
        played(bob, rebuff, sip)
        assertFalse(cheap(thicketmaw))
        alice.castsWithoutCosts(boar)
        played(alice, rebuff, boar)
        assertFalse(cheap(thicketmaw))
        alice.castsWithoutCosts(stag)
        played(bob, rebuff, stag)
        assertTrue(cheap(thicketmaw))
        alice.casts(thicketmaw, way = ownAlternative(thicketmaw))
        playOut(wurm)
        expect {
            alice.battlefield has wurm
            alice.library.size shouldBe 7
            alice.library.names.first() shouldBe "Plains"
        }
    }

    // CR 707.10: a copy of your creature spell wasn't cast
    @Test
    fun aCounteredCopyIsNotASpellYouCast() = scenario {
        alice.hand(thicketmaw, stag, mirroring)
        bob.battlefield("Island", "Island")
        bob.hand(rebuff)
        alice.castsWithoutCosts(stag)
        alice.castsWithoutCosts(mirroring, target = stag)
        resolve()
        val copy = state.stack.last()
        givePriority(bob)
        bob.casts(rebuff)
        answer(Answer.Targets(listOf(TargetRef.Object(copy))))
        playOut()
        expect {
            alice.battlefield has stag
            bob.graveyard has rebuff
            alice.battlefield.size shouldBe 1
        }
        assertFalse(cheap(thicketmaw))
    }

    // CR 601.2i: Alice cast it, though Bob controlled it as Carol's ability countered it (its source sacrificed, CR 608.2h); in Bob's turn
    @Test
    fun aSpellYouCastCountsWhoeverControlledItAsItWasCountered() = scenario(players = 3) {
        alice.hand(thicketmaw, stag)
        bob.hand(hijack)
        carol.battlefield(heckler)
        turn(number = 2, active = bob)
        alice.castsWithoutCosts(stag)
        bob.castsWithoutCosts(hijack, target = stag)
        resolve()
        givePriority(carol)
        carol.activates(heckler, target = stag)
        playOut()
        expect {
            alice.graveyard has stag
            carol.graveyard has heckler
        }
        givePriority(alice)
        assertTrue(cheap(thicketmaw))
    }

    // CR 121.2: one opponent drew three; not two and two, nor you
    @Test
    fun emberglyphAsksForThreeDrawsOfOneOpponent() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.hand(emberglyph, draught, draught, draught, sip, sip)
        listOf(alice, bob, carol).forEach { it.library("Island", "Island", "Island", "Island") }
        played(alice, draught, "alice")
        played(alice, sip, "alice")
        played(alice, draught, "bob")
        played(alice, draught, "carol")
        assertFalse(cheap(emberglyph))
        played(alice, sip, "bob")
        assertTrue(cheap(emberglyph))
        alice.casts(emberglyph, target = "carol", way = ownAlternative(emberglyph))
        playOut()
        expect {
            carol.life shouldBe 18
            bob.life shouldBe 20
        }
    }

    // CR 110.2a, 608.2i: whose control it entered under, not who has it now or whether it is still there
    @Test
    fun gearfallAsksUnderWhoseControlTheArtifactEntered() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(gearfall, urn, smite)
        bob.hand(annex, bell)
        played(alice, urn)
        played(bob, annex, urn)
        expect { bob.battlefield has urn }
        assertFalse(cheap(gearfall))
        played(bob, bell)
        played(alice, smite, bell)
        expect { bob.graveyard has bell }
        assertTrue(cheap(gearfall))
        alice.casts(gearfall, way = ownAlternative(gearfall))
        playOut()
        expect { "Beast Token".power shouldBe 4 }
    }

    // CR 305.4: one land played and one put onto the battlefield; 701.8a, 704.5g
    @Test
    fun magmaflowAsksForTwoLandsOfOneOpponent() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(magmaflow)
        bob.battlefield(stag, wurm)
        bob.hand("Forest", homestead)
        bob.library("Swamp", boar)
        turn(number = 2, active = bob)
        bob.plays("Forest")
        givePriority(alice)
        assertFalse(cheap(magmaflow))
        played(bob, homestead, null, "Swamp")
        givePriority(alice)
        assertTrue(cheap(magmaflow))
        alice.casts(magmaflow, targets = listOf("Forest", "Swamp"), way = ownAlternative(magmaflow))
        playOut()
        expect {
            bob.graveyard has "Forest"
            bob.graveyard has "Swamp"
            bob.graveyard has stag
            bob.battlefield.names shouldBe listOf(wurm)
        }
    }

    // CR 110.2a, 111.2: one opponent had two creatures enter, not two opponents one each
    @Test
    fun riptideCoilAsksForTwoCreaturesOfOneOpponent() = scenario(players = 3) {
        alice.battlefield("Island")
        alice.hand(riptideCoil)
        bob.battlefield(stag)
        bob.hand(recruit, recruit)
        carol.battlefield(wurm)
        carol.hand(recruit)
        played(bob, recruit)
        played(carol, recruit)
        assertFalse(cheap(riptideCoil))
        played(bob, recruit)
        assertTrue(cheap(riptideCoil))
        alice.casts(riptideCoil, targets = listOf(stag, wurm), way = ownAlternative(riptideCoil))
        playOut()
        expect {
            bob.hand has stag
            carol.hand has wurm
        }
    }

    // CR 701.8a, 701.21a (a sacrifice isn't destruction), 608.2h: your noncreature permanent, whoever owns it, destroyed by what an opponent controlled
    @Test
    fun viperpitAsksWhoDestroyedYourNoncreaturePermanent() = scenario(players = 3) {
        alice.battlefield("Forest", urn, bell, golem)
        alice.hand(viperpit, smite)
        bob.battlefield(wrecker)
        bob.hand(smite, smite, levy)
        carol.battlefield(crown, idol)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(idol), duration = Duration.Indefinitely)
        played(alice, smite, urn)
        played(bob, smite, crown)
        played(bob, smite, golem)
        played(bob, levy, "alice", bell)
        expect {
            alice.graveyard has urn
            alice.graveyard has bell
            alice.graveyard has golem
            carol.graveyard has crown
            alice.battlefield has idol
        }
        assertFalse(cheap(viperpit))
        givePriority(bob)
        bob.activates(wrecker, target = idol)
        playOut()
        expect {
            carol.graveyard has idol
            bob.graveyard has wrecker
        }
        assertTrue(cheap(viperpit))
        alice.casts(viperpit, way = ownAlternative(viperpit))
        playOut()
        expect { alice.battlefield.names.count { it == "Snake Token" } shouldBe 4 }
    }

    // CR 404.1, 108.2b: three cards of one opponent's, from anywhere, whoever controlled them; a token is no card
    @Test
    fun gravemawCountsOneOpponentsCards() = scenario(players = 3) {
        alice.hand(gravemaw, smite, smite, erode, erode, erode)
        bob.battlefield(stag)
        bob.hand(recruit)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(stag), duration = Duration.Indefinitely)
        bob.library("Island", "Island")
        carol.library("Island", "Island", "Island")
        played(bob, recruit)
        played(alice, smite, "Soldier Token")
        played(alice, erode, "bob")
        played(alice, erode, "carol")
        played(alice, erode, "carol")
        expect {
            bob.graveyard.size shouldBe 2
            carol.graveyard.size shouldBe 2
        }
        assertFalse(cheap(gravemaw))
        played(alice, smite, stag)
        expect { bob.graveyard has stag }
        assertTrue(cheap(gravemaw))
        alice.casts(gravemaw, target = "carol", way = ownAlternative(gravemaw))
        playOut()
        expect {
            carol.exile.size shouldBe 2
            bob.graveyard.size shouldBe 3
        }
    }

    // CR 800.4i: what an opponent did this turn is found after they have left the game: draws, two creatures entering at once, lands, cards put into their
    // graveyard, and a permanent their spell destroyed
    @Test
    fun whatAnOpponentWhoLeftDidStillCounts() = scenario(players = 3) {
        val traps = listOf(emberglyph, riptideCoil, magmaflow, gravemaw, viperpit)
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Island", "Forest", urn)
        alice.hand(*traps.toTypedArray(), draught, sip)
        bob.hand(muster, homestead, homestead, smite)
        bob.library("Island", "Island", "Island", "Plains", "Swamp", "Island")
        carol.battlefield(stag, wurm)
        carol.hand("Island")
        played(alice, draught, "bob")
        played(alice, sip, "bob")
        played(bob, muster)
        played(bob, homestead, null, "Plains")
        played(bob, homestead, null, "Swamp")
        played(bob, smite, urn)
        perform(Input.Concede(bob.id))
        assertEquals(traps, traps.filter { cheap(it) })
        alice.casts(emberglyph, target = "carol", way = ownAlternative(emberglyph))
        playOut()
        expect { carol.life shouldBe 19 }
    }
}

/** Whether Alice, who has priority, is offered [trap] for its cheaper cost (CR 118.9a, 601.2b). */
internal fun Scenario.cheap(trap: String): Boolean {
    assertEquals(alice.id, state.priority.holder, "Alice has priority")
    return Engine.options(state, alice.id).filterIsInstance<Input.Cast>().any { it.card == card(trap) && it.way.alternative != null }
}
/** Players pass until [to] has priority (CR 117.3d). */
internal fun Scenario.givePriority(to: ScenarioPlayer) { while (state.priority.holder != to.id) passPriority() }
