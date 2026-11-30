package arcanum.engine.sets.stx

import arcanum.api.CounterKind
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.input.Input
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.scenario.CardRef
import arcanum.api.Keyword
import arcanum.api.Subtype
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * STX chunk 05r: a graveyard card exiled without a target and half its mana value (CR 608.2d, 107.1a), a reflexive trigger on the discarded card
 * (CR 603.12), a permission's cost set by the spell's targets (CR 601.2c, 601.2f)
 * and a delayed trigger exiling until a lesser instant or sorcery castable free (CR 603.7c). Invented cards with the real cards' oracle text.
 */
class StxChunk05rLeftoversScenariosTest {
    private val sculptor = Cards.inventFaces("ModalDoubleFaced",
        face("Brine Sculptor", "{2}{U}{U}", "Creature — Merfolk Wizard", """
            Ward {2}
            When this creature enters, exile an instant or sorcery card from your graveyard. Put a number of +1/+1 counters on this creature equal to half that card's mana value, rounded up.
        """, "2/2", null, null),
        face("Blazecall Sonata", "{1}{R}", "Sorcery",
            "Discard a card, then draw a card. When you discard an instant or sorcery card this way, Blazecall Sonata deals damage equal to that card's mana value to target creature or planeswalker you don't control.",
            null, null, null))
    private val ilsabet = Cards.invent("Ilsabet, Pupils' Champion", "{2}{W}", "Legendary Creature — Bird Advisor", """
        Flying
        {0}: You may cast target instant or sorcery card from your graveyard this turn. If that spell doesn't target a creature you control, it costs {8} more to cast this way. If that spell would be put into your graveyard, exile it instead. Activate only once each turn. (You still pay the spell's costs. Timing rules for the spell still apply.)
    """, "2/3")
    private val quillon = Cards.invent("Quillon, Clamorous Tome", "{3}", "Legendary Artifact Creature — Book Construct", """
        You can't cast permanent spells.
        {4}, {T}: Add {W}{U}{B}{R}{G}. When you next cast a spell this turn, exile cards from the top of your library until you exile an instant or sorcery card with lesser mana value. Until end of turn, you may cast that card without paying its mana cost. Put each other card exiled this way on the bottom of your library in a random order.
    """, "1/4")
    private val ox = Cards.invent("Lecture Hall Ox", "{1}{G}", "Creature — Ox", "", "2/2")
    private val bolt = Cards.invent("Campus Bolt", "{2}{R}", "Instant", "Campus Bolt deals 2 damage to any target.")
    private val note = Cards.invent("Marginal Note", "{1}{U}", "Sorcery", "Draw a card.")
    private val treatise = Cards.invent("Weighty Treatise", "{3}{U}{U}", "Sorcery", "Draw two cards.")

    // CR 608.2d, 107.1a: Alice chooses the five-mana sorcery from two: it's exiled and the creature gets half of 5, rounded up: three counters
    @Test
    fun sculptorExilesTheChosenCardForHalfItsManaValue() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.graveyard(note, treatise, "Forest")
        alice.hand(sculptor)
        alice.casts(sculptor)
        allPass()
        allPass()
        alice.chooses(treatise)
        playOut()
        expect {
            alice.exile has treatise
            alice.graveyard has note
            card(sculptor).counters(CounterKind.PowerToughness(1, 1)) shouldBe 3
        }
    }

    // CR 603.12: the discarded three-mana instant makes the reflexive trigger deal 3 damage to Bob's creature
    @Test
    fun sonataDiscardingAnInstantDealsItsManaValue() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(sculptor, bolt)
        alice.library("Island")
        bob.battlefield(Cards.invent("Tenured Basilisk", "{3}{G}", "Creature — Basilisk", "", "3/3"))
        alice.casts(sculptor, way = CastWay(face = 1))
        allPass()
        playOut(bolt)
        expect {
            alice.graveyard has bolt
            alice.hand has "Island"
            bob.graveyard has "Tenured Basilisk"
        }
    }

    // CR 603.12: a discarded land isn't an instant or sorcery card: no trigger, Bob's creature lives
    @Test
    fun sonataDiscardingALandDealsNothing() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(sculptor, "Forest")
        alice.library("Island")
        bob.battlefield(ox)
        alice.casts(sculptor, way = CastWay(face = 1))
        allPass()
        playOut("Forest")
        expect {
            alice.graveyard has "Forest"
            bob.battlefield has ox
        }
    }

    // CR 601.2c, 601.2f: cast from the graveyard targeting her own creature, the instant costs only its {2}{R}; CR 614.1a: then it's exiled
    @Test
    fun ilsabetTargetingOwnCreatureCostsNoMore() = scenario {
        alice.battlefield(ilsabet, ox, "Mountain", "Mountain", "Mountain")
        alice.graveyard(bolt)
        alice.activates(ilsabet, target = bolt)
        allPass()
        alice.casts(bolt, target = ox, way = permitted(bolt))
        playOut()
        expect {
            alice.graveyard has ox
            alice.exile has bolt
        }
    }

    // CR 601.2f: targeting Bob, the instant costs {8} more: three Mountains can't pay {10}{R}
    @Test
    fun ilsabetTargetingAPlayerCostsEightMore() = scenario {
        alice.battlefield(ilsabet, ox, "Mountain", "Mountain", "Mountain")
        alice.graveyard(bolt)
        alice.activates(ilsabet, target = bolt)
        allPass()
        alice.casts(bolt, target = "bob", way = permitted(bolt))
        assertTrue(decision<arcanum.engine.decision.Decision.ManaPayment>().suggestion.isEmpty(), "{10}{R} with three Mountains")
    }

    // CR 110.4b: no permanent spell can be cast; CR 605.1a, 603.7c: the mana ability makes WUBRG; the next spell (three mana) exiles cards until
    // the two-mana sorcery (the five-mana one isn't lesser), which is cast free; CR 601.2a: the others go to the bottom
    @Test
    fun quillonExilesUntilALesserSpellCastFree() = scenario {
        alice.battlefield(quillon, "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(ox, bolt)
        alice.library("Forest", treatise, note, "Island")
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().none { it.card == card(ox) }, "no permanent spells")
        alice.activates(quillon)
        alice.casts(bolt, target = "bob")
        allPass()
        expect {
            alice.exile has note
            alice.library.size shouldBe 3
        }
        allPass()
        alice.casts(note, way = permitted(note))
        playOut()
        expect {
            bob.life shouldBe 18
            alice.graveyard has note
        }
    }

    private val ghostkiln = Cards.invent("Ghostkiln Smith", "{3}{R}{W}", "Legendary Creature — Dwarf Cleric", """
        Spirits you control get +1/+1 and have trample and haste.
        Whenever another nontoken creature you control dies, exile it. If you do, create a token that's a copy of that creature, except it's a Spirit in addition to its other types and it has "When this token leaves the battlefield, return the exiled card to its owner's graveyard."
    """, "4/5")
    private val grizzly = Cards.invent("Study Hall Grizzly", "{1}{G}", "Creature — Bear", "", "2/2")
    private val scorch = Cards.invent("Seminar Scorch", "{R}", "Instant", "Seminar Scorch deals 3 damage to target creature.")
    private fun arcanum.engine.scenario.Scenario.onlyToken() = state.battlefield.single { state.obj(it)?.token == true }
    private val mirror = Cards.invent("Mirror Pupil", "{3}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of a creature on the battlefield.", "0/0")

    // stx fixes (Hofri Ghostforge): CR 603.10a, 400.7: the dead creature's card is exiled and a token copy (CR 707.2) that's also a Spirit (CR
    // 707.9b) is created, getting +1/+1, trample and haste; CR 603.6c, 607.2a: when the token leaves, the card it keeps goes to the graveyard
    @Test
    fun ghostkilnTokenReturnsTheExiledCardWhenItLeaves() = scenario {
        alice.battlefield(ghostkiln, grizzly, "Mountain", "Mountain")
        alice.hand(scorch, scorch)
        alice.casts(scorch, target = grizzly)
        playOut()
        expect {
            alice.exile has grizzly
            val token = CardRef(onlyToken(), "token")
            token.power shouldBe 3
            (Subtype("Spirit") in token.subtypes) shouldBe true
            token hasKeyword Keyword.Trample.kind
            token hasKeyword Keyword.Haste.kind
        }
        alice.casts(scorch, target = grizzly)
        playOut()
        expect {
            state.battlefield.none { state.obj(it)?.token == true } shouldBe true
            alice.exile lacks grizzly
            alice.graveyard has grizzly
        }
    }

    // stx fixes (Hofri Ghostforge): CR 608.2h, 707.2: "that creature" is the creature as it last existed on the battlefield, so the token copies
    // what it was copying (Bob's Basilisk), not the exiled card's printed values (a 0/0 that would die at once, CR 704.5f)
    @Test
    fun ghostkilnCopiesTheCreatureAsItLastExisted() = scenario {
        alice.battlefield(ghostkiln, "Island", "Island", "Island", "Island", "Mountain")
        alice.hand(mirror, scorch)
        bob.battlefield(Cards.invent("Tenured Basilisk", "{3}{G}", "Creature — Basilisk", "", "3/3"))
        alice.casts(mirror)
        playOut("Tenured Basilisk")
        alice.casts(scorch, target = mirror)
        playOut()
        expect {
            alice.exile has mirror
            val token = CardRef(onlyToken(), "token")
            token.power shouldBe 4
            (Subtype("Basilisk") in token.subtypes) shouldBe true
            (Subtype("Spirit") in token.subtypes) shouldBe true
        }
    }
}
