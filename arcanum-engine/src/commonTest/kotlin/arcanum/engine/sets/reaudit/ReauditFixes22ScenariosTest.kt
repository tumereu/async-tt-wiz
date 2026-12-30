package arcanum.engine.sets.reaudit

import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Re-audit fixes, batch 22 (push 2026-12-22), played: permissions to cast "[kind] spells" from a zone ("Once during each of your turns,
 * you may cast a permanent spell with mana value 2 or less from your graveyard", "You may cast creature spells from the top of your
 * library") judge the spell the card would become as it is cast, not the card where it is (CR 601.3e): an Adventure (CR 716.3a), a
 * split card's half (CR 709.3a), a modal double-faced card's face (CR 712.8c), a face-down spell (CR 708.2). The cards are invented,
 * with the real cards' oracle text.
 */
class ReauditFixes22ScenariosTest {
    private val warden = Cards.invent("Dreamgate Warden", "{1}{W}{B}", "Legendary Creature — Cat Nightmare", """
        Lifelink
        Once during each of your turns, you may cast a permanent spell with mana value 2 or less from your graveyard.
    """, "3/2")
    private val trickster = Cards.inventFaces("Adventure",
        face("Bramble Trickster R22", "{1}{G}", "Creature — Elf Rogue", "", "2/2", null, null),
        face("Quick Study R22", "{U}", "Instant — Adventure", "Draw a card.", null, null, null))
    private val spark = Cards.inventFaces("ModalDoubleFaced",
        face("Sudden Spark R22", "{R}", "Instant", "Sudden Spark R22 deals 1 damage to any target.", null, null, null),
        face("Ember Pup R22", "{1}{R}", "Creature — Elemental Dog", "", "2/1", null, null))
    private val hatchling = Cards.invent("Hydra Hatchling R22", "{X}{G}", "Creature — Hydra", "This creature enters with X +1/+1 counters on it.", "0/0")
    private val shock = Cards.invent("Spark Jolt R22", "{R}", "Instant", "Spark Jolt R22 deals 2 damage to any target.")
    private val apprentice = Cards.invent("Apprentice of Tides", "{2}{U}{R}", "Legendary Creature — Human Wizard", """
        Once each turn, you may cast an instant or sorcery spell from the top of your library. (You still pay its costs. Timing rules still apply.)
    """, "2/4")
    private val herdcaller = Cards.invent("Herdcaller of the Wilds", "{3}{G}{G}", "Creature — Elf Druid",
        "You may cast creature spells from the top of your library.", "4/4")
    private val stormglass = Cards.invent("Stormglass Paragon", "{3}{U}{R}", "Legendary Creature — Human Wizard",
        "You may cast instant and sorcery spells from the top of your library.", "2/4")
    private val snoop = Cards.invent("Goblin Lookout Snoop", "{1}{R}{R}", "Creature — Goblin Rogue", """
        Play with the top card of your library revealed.
        You may cast Goblin spells from the top of your library.
    """, "2/2")
    private val sneak = Cards.invent("Sly Goblin Sneak R22", "{1}{R}", "Creature — Goblin Rogue", """
        Disguise {R} (You may cast this card face down for {3} as a 2/2 creature with ward {2}. Turn it face up any time for its disguise cost.)
    """, "2/1")
    private val tempests = Cards.invent("Tempest Duo", "{5}{U}{R}", "Legendary Creature — Human Bard Sorcerer",
        "Once during each of your turns, you may cast an instant or sorcery spell from your hand without paying its mana cost.", "5/7")
    private val drake = Cards.inventFaces("ModalDoubleFaced",
        face("Tidecaller Drake R22", "{4}{U}", "Creature — Drake", "Flying", "3/3", null, null),
        face("Riptide Answer R22", "{2}{U}", "Instant", "Draw two cards.", null, null, null))
    private val presence = Cards.invent("Omnipotent Presence", "{5}{W}{W}", "Enchantment",
        "You may cast spells with mana value less than or equal to the number of creatures you control from your hand without paying their mana costs.")
    private val trickle = Cards.inventFaces("Split",
        face("Trickle R22", "{U}", "Instant", "Draw a card.", null, null, null),
        face("Torrent R22", "{3}{U}{U}", "Instant", "Draw three cards.", null, null, null))
    private val unmaking = Cards.invent("Great Unmaking R22", "{2}{R}", "Sorcery", """
        Until end of turn, you may cast instant and sorcery spells from any graveyard. If a spell cast this way would be put into a graveyard, exile it instead.
    """)
    private val paragon = Cards.invent("Gravewing Paragon", "{2}{W}{W}", "Creature — Angel", """
        Flying
        Once during each of your turns, you may play a land from your graveyard or cast a permanent spell with mana value 3 or less from your graveyard. If you do, it gains "When this permanent is put into a graveyard from the battlefield, exile it and you gain 2 life."
    """, "3/4")
    private val ruins = Cards.inventFaces("ModalDoubleFaced",
        face("Ruin Path R22", "{2}{B}", "Sorcery", "Target player mills three cards.", null, null, null),
        face("Ruined Path R22", null, "Land", "This land enters tapped.\n{T}: Add {B}.", null, null, null))
    private val bear = Cards.invent("Grave Bear R22", "{1}{G}", "Creature — Bear", "", "2/2")

    private fun Scenario.castWays(name: String) = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }

    // Lurrus: an adventurer card's creature (mana value 2) is a permanent spell; its Adventure is an instant spell, which the permission
    // doesn't let be cast (CR 601.3e, 716.3a)
    @Test
    fun onceEachTurnFromGraveyardCastsTheCreatureNotTheAdventure() = scenario {
        alice.battlefield("Forest", "Forest", "Island", warden)
        alice.graveyard(trickster)
        alice.library("Island", "Island")
        expect { assertEquals(listOf(0), castWays(trickster).map { it.way.face }.distinct()) }
        assertFailsWith<IllegalArgumentException> { alice.casts(trickster, way = CastWay(face = 1)) }
        alice.casts(trickster, way = CastWay(face = 0))
        playOut()
        expect { alice.battlefield has trickster }
    }

    // Lurrus: a modal double-faced card whose front is an instant is cast as its creature back face, a permanent spell with mana value 2
    // (CR 712.8c), and only as that face
    @Test
    fun onceEachTurnFromGraveyardCastsAModalBackFace() = scenario {
        alice.battlefield("Mountain", "Mountain", warden)
        alice.graveyard(spark)
        expect { assertEquals(listOf(1), castWays(spark).map { it.way.face }.distinct()) }
        alice.casts(spark, way = CastWay(face = 1))
        playOut()
        expect { alice.battlefield has spark }
    }

    // Lurrus, CR 601.2e, 202.3e: the spell as proposed must still have mana value 2 or less once its X is announced: X 1 is, X 2 isn't
    @Test
    fun anAnnouncedXMustKeepTheSpellWithinThePermission() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", warden)
        alice.graveyard(hatchling)
        assertFailsWith<IllegalArgumentException> { alice.casts(hatchling, x = 2) }
        // the refused answer leaves the cast open; taking it back returns the card
        perform(Input.Cancel(alice.id))
        expect { alice.graveyard has hatchling }
        alice.casts(hatchling, x = 1)
        playOut()
        expect { alice.battlefield has hatchling }
    }

    // Lurrus: an instant card in the graveyard isn't a permanent spell any way it is cast: no status names it; the adventurer card is
    // named (its creature may be cast)
    @Test
    fun thePlayableStatusNamesOnlyCardsAFaceOfWhichMayBeCast() = scenario {
        alice.battlefield("Forest", "Forest", "Island", warden)
        alice.graveyard(shock, trickster)
        expect {
            assertTrue(view[card(shock).id]?.statuses.orEmpty().none { it is ObjectStatus.Playable })
            assertTrue(view[card(trickster).id]?.statuses.orEmpty().any { it is ObjectStatus.Playable })
        }
    }

    // Johann: "an instant or sorcery spell from the top of your library": an adventurer creature card on top may be cast as its instant
    // Adventure, not as the creature (CR 601.3e example)
    @Test
    fun instantOrSorceryFromTheTopCastsTheAdventure() = scenario {
        alice.battlefield("Forest", "Forest", "Island", apprentice)
        alice.library(trickster, "Island", "Island")
        expect { assertEquals(listOf(1), castWays(trickster).map { it.way.face }.distinct()) }
        alice.casts(trickster, way = CastWay(face = 1))
        playOut()
        expect {
            alice.exile has trickster
            alice.hand.size shouldBe 1
        }
    }

    // CR 601.3e examples: with "creature spells from the top of your library" the adventurer card is cast as its creature, with "instant
    // and sorcery spells" as its Adventure
    @Test
    fun creatureSpellsAndInstantSpellsFromTheTopTakeTheMatchingHalf() = scenario {
        alice.battlefield("Forest", "Forest", "Island", herdcaller)
        alice.library(trickster, "Island")
        expect { assertEquals(listOf(0), castWays(trickster).map { it.way.face }.distinct()) }
        alice.battlefield(stormglass)
        expect { assertEquals(listOf(0, 1), castWays(trickster).map { it.way.face }.distinct().sorted()) }
    }

    // Conspicuous Snoop: a face-down spell has no creature types (CR 708.2), so a Goblin card on top is cast face up with "Goblin spells",
    // not face down for its disguise cost (CR 601.3e)
    @Test
    fun aFaceDownSpellIsNoGoblinSpell() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", snoop)
        alice.library(sneak, "Mountain")
        expect {
            val ways = castWays(sneak)
            assertTrue(ways.any { it.way.alternative == null })
            assertTrue(ways.none { it.way.alternative != null })
        }
    }

    // Zaffai: "an instant or sorcery spell from your hand without paying its mana cost": a modal double-faced card's instant back face is
    // cast for free, its creature front isn't (CR 712.8c, 601.3e)
    @Test
    fun freeInstantFromHandIsTheModalInstantFace() = scenario {
        alice.battlefield(tempests)
        alice.hand(drake)
        alice.library("Island", "Island", "Island")
        val free = castWays(drake).filter { it.way.permission != null }
        expect { assertEquals(listOf(1), free.map { it.way.face }.distinct()) }
        alice.casts(drake, way = free.first().way)
        playOut()
        expect {
            alice.graveyard has drake
            alice.hand.size shouldBe 2
        }
    }

    // Omnipresence: the mana value is the spell's, one half of a split card (CR 709.3a, 601.3e): with two creatures, the half with mana
    // value 1 is cast for free though the card's, both halves added, is 6
    @Test
    fun freeSpellsByManaValueJudgeTheSplitHalf() = scenario {
        alice.battlefield(presence, bear, "Grave Bear R22")
        alice.hand(trickle)
        alice.library("Island", "Island", "Island", "Island")
        val free = castWays(trickle).filter { it.way.permission != null }
        expect { assertEquals(listOf(0), free.map { it.way.face }.distinct()) }
        alice.casts(trickle, way = free.first().way)
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    // The Great Work: "instant and sorcery spells from any graveyard": an opponent's adventurer card is cast as its instant Adventure, not
    // as the creature (CR 601.3e, 716.3a); any graveyard of three players
    @Test
    fun fromAnyGraveyardCastsAnOpponentsAdventure() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Island", "Forest", "Forest")
        alice.hand(unmaking)
        alice.library("Island", "Island")
        carol.graveyard(trickster)
        alice.casts(unmaking, paying = listOf("Mountain", "Mountain#1", "Mountain#2"))
        playOut()
        expect { assertEquals(listOf(1), castWays(trickster).map { it.way.face }.distinct()) }
        alice.casts(trickster, way = CastWay(face = 1))
        playOut()
        // CR 616.1e, 716.3d (frf fixes): "exile it instead" and the Adventure's own exile both replace its going to the graveyard: Alice, its controller, chooses
        val where = decision<arcanum.engine.decision.Decision.ChooseReplacement>()
        assertEquals(alice.id, where.player)
        answer(arcanum.engine.decision.Answer.Replacement(where.options.single { it.text == "Exile it. You may cast it later from exile." }.index))
        playOut()
        expect {
            carol.exile has trickster
            alice.hand.size shouldBe 1
        }
    }

    // Serra Paragon: the permanent spell is the face cast (a modal creature back face, CR 712.8c); a modal card's land face is played from
    // the graveyard with it, the land played being that face (CR 712.9, 305.1)
    @Test
    fun playALandOrCastAPermanentJudgesTheFace() = scenario {
        alice.battlefield("Plains", "Plains", "Mountain", paragon)
        alice.graveyard(spark, ruins)
        expect {
            assertEquals(listOf(1), castWays(spark).map { it.way.face }.distinct())
            assertTrue(Engine.options(state, alice.id).any { it is Input.PlayLand && it.card == card(ruins).id && it.face == 1 })
        }
        alice.casts(spark, way = CastWay(face = 1))
        playOut()
        expect { alice.battlefield has spark }
    }
}
