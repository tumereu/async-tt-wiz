package arcanum.engine.sets.reaudit

import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Re-audit fixes, batch 02 (push 2026-12-22), played: the misreads batch 01 left for bigger engine and parser work, and a rulings-register
 * entry settled from the Comprehensive Rules. The cards are invented, with the real cards' oracle text.
 */
class ReauditFixes02ScenariosTest {
    private val etching = Cards.invent("Etching of Still Waters", "{1}{U}", "Sorcery", """
        Kicker {2}{U}
        Choose one. If this spell was kicked, choose any number instead.
        • Draw a card.
        • Target player mills two cards.
    """)
    private val plunder = Cards.invent("Scrapheap Plunder", "{2}{R}", "Instant", """
        If an opponent controls an Island and you control a Mountain, you may cast this spell without paying its mana cost.
        Destroy target artifact.
    """)
    private val rummage = Cards.invent("Reckless Rummage R02", "{R}", "Sorcery", "Exile the top card of your library. You may play that card this turn.")
    private val trinket = Cards.invent("Brass Trinket R02", "{1}", "Artifact", "")
    private val dawn = Cards.invent("Dawn of the Wraith-Lord", "{2}{B}{G}", "Sorcery", """
        Each player sacrifices a creature of their choice. If you sacrificed a creature this way, you may return another permanent card from your graveyard to the battlefield.
    """)
    private val watcher = Cards.invent("Grim Watcher R02", "{1}{B}", "Creature — Zombie", "Whenever another creature dies, you gain 1 life.", "2/2")
    private val bear = Cards.invent("Grave Bear R02", "{1}{G}", "Creature — Bear", "", "2/2")
    private val hillOgre = Cards.invent("Hill Ogre R02", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val swampOgre = Cards.invent("Swamp Ogre R02", "{2}{B}", "Creature — Ogre", "", "3/3")
    private val cleaver = Cards.invent("Foe-Cleaver R02", "{2}", "Legendary Artifact — Equipment", """
        Equipped creature has first strike and gets +1/+0 for each instant and sorcery card in your graveyard.
        Whenever equipped creature deals combat damage to a player, you may cast an instant or sorcery spell from your hand with mana value less than or equal to that damage without paying its mana cost.
        Equip {3}
    """)
    private val brute = Cards.inventFaces("Adventure",
        face("Thornwood Brute R02", "{3}{G}", "Creature — Giant", "", "4/4", null, null),
        face("Bountiful Errand R02", "{1}{G}", "Sorcery — Adventure", "Draw two cards.", null, null, null))
    private val trickle = Cards.inventFaces("Split",
        face("Trickle R02", "{U}", "Instant", "Draw a card.", null, null, null),
        face("Torrent R02", "{3}{U}", "Instant", "Draw three cards.", null, null, null))

    // Rulings register line 204 settled: "choose any number instead" includes zero (CR 107.1c, 601.4 example): kicked, the spell may be cast
    // with no mode at all and resolves doing nothing
    @Test
    fun kickedAnyNumberInsteadMayChooseNoMode() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(etching)
        alice.library("Island", "Island", "Island")
        alice.casts(etching, modes = emptyList(), kicked = 1)
        playOut()
        expect {
            alice.graveyard has etching
            alice.hand.size shouldBe 0
            alice.library.size shouldBe 3
        }
    }

    // CR 700.2: not kicked, "choose one" is exactly one
    @Test
    fun unkickedStillChoosesOneMode() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(etching)
        alice.library("Island", "Island", "Island")
        alice.casts(etching, kicked = 0)
        expect { assertEquals(1, decision<Decision.Modes>().min) }
    }

    // Mogg Salvage: "you may cast this spell without paying its mana cost" is the card's own alternative cost (CR 118.9), which applies
    // wherever the card is cast from (CR 113.6d, 601.2b): cast from exile by another effect's permission, it is free too
    @Test
    fun ownFreeAlternativeCostAppliesToACastFromExile() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.hand(rummage)
        alice.library(plunder, "Mountain", "Mountain")
        bob.battlefield("Island", trinket)
        alice.casts(rummage)
        playOut()
        val free = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().first { it.card == card(plunder) && it.way.alternative != null }
        alice.casts(plunder, way = free.way, target = trinket)
        playOut()
        expect {
            bob.graveyard has trinket
            alice.graveyard has plunder
        }
    }

    // Glamdring: "an instant or sorcery spell ... with mana value less than or equal to that damage" judges the spell, so only the
    // characteristics it is cast with count (CR 601.3e): a creature card's sorcery Adventure is cast as that Adventure (CR 716.3a)
    @Test
    fun aCreatureCardsAdventureIsAnInstantOrSorcerySpell() = scenario {
        alice.battlefield(bear, cleaver)
        attach(cleaver, bear)
        alice.hand(brute)
        alice.library("Forest", "Forest", "Forest")
        hits(bear, picks = listOf(brute))
        expect {
            bob.life shouldBe 18
            alice.exile has brute
            alice.hand.size shouldBe 2
        }
    }

    // Glamdring: one half of a split card is cast when its own mana value is within the damage (CR 709.3a), though the card's, both halves
    // added, isn't (CR 709.4); only that half is offered
    @Test
    fun aSplitCardsHalfIsJudgedAlone() = scenario {
        alice.battlefield(bear, cleaver)
        attach(cleaver, bear)
        alice.hand(trickle)
        alice.library("Island", "Island", "Island", "Island")
        hits(bear, picks = listOf(trickle))
        expect {
            alice.graveyard has trickle
            alice.hand.size shouldBe 1
        }
    }

    // Rise of the Witch-king: every player chooses in turn order, then all of them sacrifice at once (CR 101.4): Alice's creature dying
    // alongside the others sees them die (CR 603.10a); she sacrificed one, so she may return another permanent card, not the one she
    // sacrificed (CR 400.7, 608.2c)
    @Test
    fun eachPlayerSacrificesAtOnce() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Forest", "Forest", watcher)
        alice.hand(dawn)
        alice.graveyard(bear)
        bob.battlefield(hillOgre)
        carol.battlefield(swampOgre)
        alice.casts(dawn)
        playOut(bear)
        expect {
            alice.battlefield has bear
            alice.graveyard has watcher
            bob.graveyard has hillOgre
            carol.graveyard has swampOgre
            alice.life shouldBe 22
        }
    }
}
