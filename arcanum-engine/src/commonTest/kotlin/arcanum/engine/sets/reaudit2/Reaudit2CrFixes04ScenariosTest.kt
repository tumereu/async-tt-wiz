package arcanum.engine.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 04 (push 2026-12-22): split, double-faced, meld, Class and face-down cards (CR 708, 709,
 * 711–713, 717), played; each scenario fails before its fix unless its comment says otherwise. The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes04ScenariosTest {
    private fun Scenario.facesCastable(name: String, player: ScenarioPlayer): List<Int> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way.face }.distinct().sorted()

    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })

    private fun Scenario.sees(player: ScenarioPlayer, id: ObjectId): Boolean = id in Host.visible(state, player.id)

    private fun Scenario.nameOf(id: ObjectId): String? = view()[id]?.characteristics?.name

    // ---- 1. Only the half or face being cast is judged

    private val echoes = Cards.invent("Law of Echoes C04", "{2}{W}", "Enchantment",
        "Whenever you cast a spell, your opponents can't cast spells with the same mana value as that spell until your next turn.")
    private val halves = Cards.inventFaces("Split",
        face("Kindle C04", "{1}{R}", "Instant", "You gain 2 life.", null, null, null),
        face("Quench C04", "{W}", "Instant", "You gain 1 life.", null, null, null))
    private val three = Cards.invent("Measured Verse C04", "{2}{W}", "Sorcery", "You gain 1 life.")
    private val two = Cards.invent("Short Verse C04", "{1}{W}", "Sorcery", "You gain 1 life.")

    // CR 709.3a, 709.4b: a split card in a hand has its halves' combined mana value 3, but each half is judged by its own
    @Test
    fun aSplitCardsHalfIsJudgedByItsOwnManaValue() = scenario(players = 3) {
        alice.battlefield(echoes)
        alice.hand(three)
        lands(alice, "Plains", 3)
        listOf(bob, carol).forEach { it.battlefield("Mountain", "Mountain", "Plains") }
        bob.hand(halves)
        alice.casts(three)
        playOut()
        alice.passes()
        assertEquals(listOf(0, 1), facesCastable(halves, bob))
    }

    @Test
    fun aSplitCardsHalfWithTheProhibitedManaValueIsRefused() = scenario {
        alice.battlefield(echoes)
        alice.hand(two)
        lands(alice, "Plains", 2)
        bob.battlefield("Mountain", "Mountain", "Plains")
        bob.hand(halves)
        alice.casts(two)
        playOut()
        alice.passes()
        assertEquals(listOf(1), facesCastable(halves, bob))
    }

    private val hushing = Cards.invent("Hushing Sage C04", "{2}{W}", "Creature — Human Advisor",
        "As this creature enters, choose a nonland card name.\nYour opponents can't cast spells with the chosen name.", "2/2")

    // CR 709.3a, 709.4a: the name of one half chosen, the other half may be cast
    @Test
    fun namingOneHalfDoesntStopTheOther() = scenario {
        alice.hand(hushing)
        bob.battlefield("Mountain", "Mountain", "Plains")
        bob.hand(halves)
        alice.castsWithoutCosts(hushing)
        allPass()
        answer(Answer.CardName("Kindle C04"))
        alice.passes()
        assertEquals(listOf(1), facesCastable(halves, bob))
    }

    private val lurker = Cards.inventFaces("ModalDoubleFaced",
        face("Fen Lurker C04", "{1}{B}", "Creature — Zombie", "Flash", "2/2", null, null),
        face("Fen Rite C04", "{4}{B}{B}", "Sorcery", "Each opponent loses 3 life.", null, null, null))
    private val rite = Cards.inventFaces("ModalDoubleFaced",
        face("Grove Rite C04", "{2}{G}", "Sorcery", "You gain 3 life.", null, null, null),
        face("Grove Lurker C04", "{1}{G}", "Creature — Elf", "Flash", "2/2", null, null))

    // CR 712.8c, 702.8a: a modal double-faced card's flash is its face's
    @Test
    fun flashIsOfTheFaceThatHasIt() = scenario {
        lands(alice, "Swamp", 6)
        lands(alice, "Forest", 3)
        alice.hand(lurker, rite)
        turn(active = bob, priority = alice)
        assertEquals(listOf(0), facesCastable(lurker, alice))
        assertEquals(listOf(1), facesCastable(rite, alice))
    }

    private val warden = Cards.invent("Quelling Warden C04", "{2}{W}", "Creature — Angel", "Your opponents can't cast spells with mana value 3 or less.", "3/3")

    // CR 712.8c, 202.3: the back face is judged by its own mana value, 6, not the front's 2
    @Test
    fun aModalBackFaceIsJudgedByItsOwnManaValue() = scenario(players = 3) {
        carol.battlefield(warden)
        lands(alice, "Swamp", 6)
        alice.hand(lurker)
        assertEquals(listOf(1), facesCastable(lurker, alice))
    }

    private val quickening = Cards.invent("Quickening Bower C04", "{3}{G}", "Enchantment", "You may cast creature spells as though they had flash.")
    private val duality = Cards.inventFaces("ModalDoubleFaced",
        face("Vale Song C04", "{2}{G}", "Sorcery", "You gain 3 life.", null, null, null),
        face("Vale Singer C04", "{1}{G}", "Creature — Elf Bard", "Trample", "2/2", null, null))

    // CR 601.3b, 712.8c: an effect for creature spells lets only the creature face be cast at instant speed
    @Test
    fun anEffectForCreatureSpellsCountsForTheCreatureFace() = scenario {
        alice.battlefield(quickening)
        lands(alice, "Forest", 3)
        alice.hand(duality)
        turn(active = bob, priority = alice)
        assertEquals(listOf(1), facesCastable(duality, alice))
    }

    private val skirmish = Cards.inventFaces("Split",
        face("Skirmish C04", "{R}", "Instant", "Cast this spell only during combat.\nYou gain 2 life.", null, null, null),
        face("Truce C04", "{W}", "Instant", "You gain 1 life.", null, null, null))

    // CR 709.3a: one half's "Cast this spell only …" doesn't restrict the other
    @Test
    fun aHalfsOwnRestrictionIsItsOwn() = scenario {
        alice.battlefield("Mountain", "Plains")
        alice.hand(skirmish)
        assertEquals(listOf(1), facesCastable(skirmish, alice))
        turn(step = TurnStep.BeginningOfCombat)
        assertEquals(listOf(0, 1), facesCastable(skirmish, alice))
    }

    private val bargain = Cards.inventFaces("ModalDoubleFaced",
        face("Rift Imp C04", "{4}{R}", "Creature — Imp", "You may pay {R} rather than pay this spell's mana cost.", "2/2", null, null),
        face("Rift Blaze C04", "{5}{R}", "Sorcery", "Each opponent loses 3 life.", null, null, null))

    // CR 712.8c, 118.9: nor is one face's alternative cost the other's
    @Test
    fun aFacesAlternativeCostIsItsOwn() = scenario {
        alice.battlefield("Mountain")
        alice.hand(bargain)
        assertEquals(listOf(0), facesCastable(bargain, alice))
    }

    private val gift = Cards.invent("Unbidden Gift C04", "{4}{R}", "Sorcery", "You may cast an instant or sorcery spell from your hand without paying its mana cost.")

    private val costly = Cards.inventFaces("Split",
        face("Trickle C04", "{1}{R}", "Instant", "You gain 2 life.", null, null, null),
        face("Torrent C04", "{3}{W}", "Instant", "You gain 7 life.", null, null, null))

    // CR 709.3a, 608.2g, 101.2: also when an effect has it cast: only the half with mana value 4 is offered
    @Test
    fun aHalfCastByAnEffectIsJudgedToo() = scenario {
        bob.battlefield(warden)
        alice.hand(gift, costly)
        alice.castsWithoutCosts(gift)
        playOut(costly)
        expect { alice.life shouldBe 27 }
    }

    private val mourner = Cards.inventFaces("Transform",
        face("Pale Mourner C04", "{1}{W}", "Creature — Human", "Disturb {1}{W} (You may cast this card transformed from your graveyard for its disturb cost.)", "2/1", null, null),
        face("Mourner's Veil C04", null, "Enchantment — Aura", """
            Enchant creature
            Enchanted creature gets +1/+1.
            If this Aura would be put into a graveyard from anywhere, exile it instead.
        """.trimIndent(), null, null, "W"))
    private val silencer = Cards.invent("Hushed Acolyte C04", "{1}{W}", "Creature — Human Cleric", "Sacrifice this creature: Your opponents can't cast noncreature spells this turn.", "1/1")
    private val brute = Cards.invent("Fen Brute C04", "{2}{G}", "Creature — Beast", "", "3/3")

    // CR 712.8a, c: a card cast transformed is judged by its back face: a noncreature spell
    @Test
    fun aDisturbedCardIsJudgedByItsBackFace() = scenario {
        bob.battlefield(silencer)
        alice.battlefield(brute)
        lands(alice, "Plains", 2)
        alice.graveyard(mourner)
        assertEquals(listOf(0), facesCastable(mourner, alice))
        bob.activatesWithoutCosts(silencer)
        playOut()
        assertEquals(emptyList(), facesCastable(mourner, alice))
    }

    // ---- 3. Whoever controls a face-down permanent may look at it

    private val cowled = Cards.invent("Cowled Warden C04", "{4}{G}", "Creature — Elf Warrior", "Disguise {2}{G}", "5/5")
    private val borrow = Cards.invent("Brazen Borrowing C04", "{2}{R}", "Sorcery",
        "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.")

    // CR 708.5: the player who controls it now may look at it, nobody else
    @Test
    fun theNewControllerMayLookAtAFaceDownPermanent() = scenario(players = 3) {
        alice.battlefield(cowled, faceDown = true)
        bob.hand(borrow)
        turn(number = 2, active = bob)
        val id = card(cowled)
        assertEquals(listOf(true, false, false), players.map { sees(it, id) })
        val before = state.deepCopy()
        val from = applied.size
        bob.castsWithoutCosts(borrow, target = cowled)
        playOut()
        assertEquals(listOf(false, true, false), players.map { sees(it, id) })
        val changes = applied.drop(from)
        assertTrue((id as ObjectId.Card).card in Host.revealed(before, changes, bob.id))
        assertFalse(id.card in Host.revealed(before, changes, carol.id))
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(listOf(true, false, false), players.map { sees(it, id) })
    }

    // ---- 4. Face-down cards are revealed as they leave

    private val gust = Cards.invent("Homeward Gust C04", "{1}{U}", "Instant", "Return target creature to its owner's hand.")
    private val sink = Cards.invent("Sinking Thoughts C04", "{1}{U}", "Instant", "Put target creature on top of its owner's library.")
    private val unwind = Cards.invent("Unwind the Weave C04", "{1}{U}", "Instant", "Return target spell to its owner's hand.")

    private fun Scenario.revealedTo(name: String, viewer: ScenarioPlayer, block: () -> Unit): Boolean {
        val card = (card(name) as ObjectId.Card).card
        val before = state.deepCopy()
        val from = applied.size
        block()
        return card in Host.revealed(before, applied.drop(from), viewer.id)
    }

    // CR 708.9: a face-down permanent moving to a hand or a library is revealed to all players
    @Test
    fun aFaceDownPermanentIsRevealedAsItLeaves() {
        listOf(gust, sink).forEach { spell ->
            listOf(0, 2).forEach { viewer ->
                scenario(players = 3) {
                    bob.battlefield(cowled, faceDown = true)
                    alice.hand(spell)
                    assertTrue(revealedTo(cowled, players[viewer]) { alice.castsWithoutCosts(spell, target = cowled); playOut() }, "$spell, $viewer")
                }
            }
        }
    }

    // CR 708.9: so is a face-down spell moving from the Stack elsewhere than onto the battlefield; not one that becomes a permanent
    @Test
    fun aFaceDownSpellIsRevealedAsItReturnsToTheHand() = scenario(players = 3) {
        lands(bob, "Forest", 3)
        bob.hand(cowled)
        alice.hand(unwind)
        turn(number = 2, active = bob)
        val way = Engine.options(state, bob.id).filterIsInstance<Input.Cast>().first { it.card == card(cowled) && it.way.alternative != null }.way
        assertFalse(revealedTo(cowled, carol) { bob.casts(cowled, way = way) })
        assertTrue(revealedTo(cowled, carol) { alice.castsWithoutCosts(unwind, target = cowled); playOut() })
        expect { bob.hand has cowled }
    }

    // CR 708.9: at the end of the game everything face down is revealed
    @Test
    fun faceDownPermanentsAreRevealedAsTheGameEnds() = scenario {
        alice.battlefield(cowled, faceDown = true)
        assertTrue(revealedTo(cowled, bob) { perform(Input.Concede(bob.id)) })
        assertEquals(1, applied.count { ((it as? Change.Happened)?.event as? GameEvent.Revealed)?.player == alice.id })
    }

    // ---- 5. Class levels and level counters

    private val classCard = Cards.invent("Hedge Scholar C04", "{G}", "Enchantment — Class", """
        (Gain the next level as a sorcery to add its ability.)
        When this Class enters, you gain 1 life.
        {1}{G}: Level 2
        Creatures you control get +1/+1.
        {3}{G}: Level 3
        Creatures you control have trample.
    """.trimIndent())
    private val mirror = Cards.invent("Mirrored Study C04", "{1}{U}", "Enchantment",
        "You may have this enchantment enter as a copy of an artifact or enchantment on the battlefield.")

    // CR 717.2b, d: a permanent that became a copy of a Class is level 1, not the level of the Class it copies, and gains its levels
    @Test
    fun aCopyOfAClassGainsItsLevels() = scenario {
        alice.battlefield(classCard, brute)
        lands(alice, "Forest", 6)
        alice.hand(mirror)
        alice.activatesWithoutCosts(classCard, ability = 0)
        playOut()
        expect { brute.power shouldBe 4 }
        alice.castsWithoutCosts(mirror)
        playOut(classCard)
        expect { brute.power shouldBe 4 }
        alice.activates(mirror, ability = 0)
        playOut()
        expect { brute.power shouldBe 5 }
        assertTrue(Engine.options(state, alice.id).any { it is Input.Activate && it.source == card(mirror) }, "Level 3 next")
    }

    // ---- 6, 8. What can't enter transformed or as an instant or sorcery

    private val moth = Cards.inventFaces("Transform",
        face("Lantern Keeper C04", "{1}{R}", "Creature — Human", "When this creature dies, return it to the battlefield tapped and transformed under its owner's control.", "2/1", null, null),
        face("Lantern Moth C04", null, "Creature — Insect", "Flying", "3/3", null, "R"))
    private val shifter = Cards.invent("Idle Shifter C04", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/1")
    private val modalShifter = Cards.inventFaces("ModalDoubleFaced",
        face("Pool Shifter C04", "{2}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/1", null, null),
        face("Pool Shore C04", null, "Land", "{T}: Add {U}.", null, null, null))
    private val doom = Cards.invent("Swift Doom C04", "{B}", "Instant", "Destroy target creature.")

    // CR 712.11a: a card that isn't double-faced isn't put onto the battlefield transformed: it stays in the graveyard; the real one returns
    // with its back face up
    @Test
    fun aOneFacedCopyDoesntReturnTransformed() = scenario {
        alice.battlefield(moth)
        bob.hand(shifter)
        alice.hand(doom, doom)
        bob.castsWithoutCosts(shifter)
        playOut(moth)
        assertEquals("Lantern Keeper C04", nameOf(card(shifter)))
        alice.castsWithoutCosts(doom, target = shifter)
        playOut()
        expect { bob.graveyard has shifter }
        alice.castsWithoutCosts(doom, target = moth)
        playOut()
        assertEquals("Lantern Moth C04", nameOf(card(moth)))
    }

    // CR 712.11a: a modal double-faced card is a double-faced card: it returns with its back face, the land, up
    @Test
    fun aModalCardReturnsWithItsBackFaceUp() = scenario {
        alice.battlefield(moth)
        bob.hand(modalShifter)
        alice.hand(doom)
        bob.castsWithoutCosts(modalShifter)
        playOut(moth)
        alice.castsWithoutCosts(doom, target = modalShifter)
        playOut()
        assertEquals("Pool Shore C04", nameOf(card(modalShifter)))
        expect { modalShifter.tapped shouldBe true }
    }

    private val flood = Cards.inventFaces("ModalDoubleFaced",
        face("Spring Flood C04", "{2}{G}", "Sorcery", "Draw two cards.", null, null, null),
        face("Flood Vale C04", null, "Land", "{T}: Add {G}.", null, null, null))
    private val blink = Cards.invent("Brief Absence C04", "{W}", "Instant",
        "Exile target permanent you control, then return that card to the battlefield under its owner's control.")

    // CR 712.11b, 712.11: it would return with its front face, a sorcery, up: it stays in exile
    @Test
    fun aSorceryFaceStaysInExile() = scenario {
        alice.hand(flood, blink)
        alice.plays(flood, face = 1)
        alice.castsWithoutCosts(blink, target = flood)
        playOut()
        expect { alice.exile has flood }
    }

    // ---- 7, 10, 11. Melded permanents

    private val citadel = Cards.inventFaces("Meld:Dusk Garrison C04",
        face("Dusk Citadel C04", null, "Land", """
            {T}: Add {C}.
            {3}{R}{R}, {T}: If you both own and control this land and a creature named Dusk Garrison C04, exile them, then meld them into Duskmaw C04.
        """.trimIndent(), null, null, null),
        face("Duskmaw C04", null, "Legendary Creature — Eldrazi Ooze", "Trample", "7/4", null, "R"))
    private val garrison = Cards.inventFaces("Meld:Dusk Citadel C04",
        face("Dusk Garrison C04", "{2}{R}", "Creature — Human Soldier", "Haste\n(Melds with Dusk Citadel C04.)", "3/3", null, null),
        face("Duskmaw C04", null, "Legendary Creature — Eldrazi Ooze", "Trample", "7/4", null, "R"))

    private fun meldPair(player: ScenarioPlayer) = player.battlefield(citadel, garrison)

    /** [player]'s [meldPair] melds: its own card is [citadel], its mana value 0 + 3. */
    private fun Scenario.meld(player: ScenarioPlayer) {
        player.activatesWithoutCosts(citadel, ability = 1)
        playOut()
        assertEquals("Duskmaw C04", nameOf(card(citadel, owner = player)))
    }

    private val leave = Cards.invent("Fleeting Leave C04", "{1}{W}", "Sorcery",
        "Exile target creature. At the beginning of the next end step, return that card to the battlefield under its owner's control.")
    private val prison = Cards.invent("Amber Prison C04", "{2}{W}", "Enchantment",
        "When this enchantment enters, exile target creature an opponent controls until this enchantment leaves the battlefield.")
    private val shatter = Cards.invent("Shatter the Veil C04", "{1}{W}", "Instant", "Destroy target enchantment.")

    // CR 713.8c: a delayed return finds both cards
    @Test
    fun bothMeldCardsReturnAtTheEndStep() = scenario(players = 3) {
        meldPair(bob)
        alice.hand(leave)
        meld(bob)
        alice.castsWithoutCosts(leave, target = citadel)
        playOut()
        expect {
            bob.exile has citadel
            bob.exile has garrison
        }
        advanceTo(TurnStep.End)
        playOut()
        expect { bob.battlefield.size shouldBe 2 }
        assertEquals(listOf("Dusk Citadel C04", "Dusk Garrison C04"), listOf(nameOf(card(citadel)), nameOf(card(garrison))))
    }

    // CR 713.8c, 610.3: so does the return of "until this leaves the battlefield"
    @Test
    fun bothMeldCardsReturnWhenThePrisonLeaves() = scenario {
        meldPair(bob)
        alice.hand(prison, shatter)
        meld(bob)
        alice.castsWithoutCosts(prison)
        playOut(citadel)
        expect { bob.battlefield.size shouldBe 0 }
        alice.castsWithoutCosts(shatter, target = prison)
        playOut()
        expect { bob.battlefield.size shouldBe 2 }
    }

    private val rally = Cards.invent("Second Muster C04", "{1}{B}", "Enchantment — Aura",
        "Enchant creature\nWhen enchanted creature dies, return that card to the battlefield under its owner's control.")

    // CR 713.8c, 603.10a: and a trigger on its death
    @Test
    fun bothMeldCardsReturnForADiesTrigger() = scenario {
        meldPair(alice)
        alice.hand(rally, doom)
        meld(alice)
        alice.castsWithoutCosts(rally, target = citadel)
        playOut()
        alice.castsWithoutCosts(doom, target = citadel)
        playOut()
        expect {
            alice.battlefield has citadel
            alice.battlefield has garrison
        }
    }

    private val reckoning = Cards.invent("Grim Tally C04", "{3}{W}{W}", "Sorcery", "Destroy all creatures. You gain 1 life for each creature destroyed this way.")

    // CR 713.8e: it is one creature that was destroyed (right before the fix too)
    @Test
    fun aMeldedPermanentCountsAsOneObject() = scenario {
        meldPair(alice)
        bob.battlefield(brute)
        alice.hand(reckoning)
        meld(alice)
        alice.castsWithoutCosts(reckoning)
        playOut()
        expect {
            alice.graveyard has garrison
            alice.life shouldBe 22
        }
    }

    private val guise = Cards.invent("Borrowed Guise C04", "{1}{U}", "Instant", "Until end of turn, target creature you control becomes a copy of another target creature.")

    private fun Scenario.manaValue(id: ObjectId): Int =
        arcanum.engine.casting.Snapshot(state).let { it.evaluator(alice.id).manaValue(id, it.view[id]!!.characteristics!!) }

    // CR 202.3c, 713.5c: a permanent that copies a melded permanent has mana value 0, even when two meld cards represent it
    @Test
    fun aMeldedPermanentThatCopiesAMeldedOneHasManaValueZero() = scenario {
        meldPair(alice)
        meldPair(bob)
        alice.battlefield("Island", "Island")
        alice.hand(guise)
        meld(alice)
        meld(bob)
        val (mine, theirs) = listOf(alice, bob).map { card(citadel, owner = it) }
        assertEquals(3, manaValue(mine))
        perform(Input.Cast(alice.id, card(guise), CastWay()))
        while (pending is Decision.Targets) answer(Answer.Targets(listOf(TargetRef.Object(if (TargetRef.Object(mine) in decision<Decision.Targets>().options) mine else theirs))))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        playOut()
        assertEquals(0, manaValue(mine))
        assertEquals(3, manaValue(theirs))
    }

    private val giant = Cards.invent("Moss Giant C04", "{4}{G}{G}", "Creature — Giant", "", "6/6")

    // CR 713.5c, 707.2: a copy of a {4}{G}{G} creature has its mana value while it lasts
    @Test
    fun aMeldedPermanentThatCopiesACreatureHasItsManaValue() = scenario {
        meldPair(alice)
        bob.battlefield(giant)
        alice.hand(guise)
        meld(alice)
        alice.castsWithoutCosts(guise, targets = listOf(citadel, giant))
        playOut()
        assertEquals(6, manaValue(card(citadel)))
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(3, manaValue(card(citadel)))
    }

    // CR 713.8a: its owner arranges the two cards as they go into the library, whoever put them there
    @Test
    fun theOwnerArrangesTheMeldCardsInTheLibrary() {
        listOf(listOf(citadel, garrison), listOf(garrison, citadel)).forEach { wanted ->
            scenario {
                alice.library("Forest", "Forest")
                meldPair(alice)
                bob.hand(sink)
                meld(alice)
                bob.castsWithoutCosts(sink, target = citadel)
                allPass()
                val asked = decision<Decision.ChooseObjects>()
                assertEquals(alice.id, asked.player)
                assertEquals(2, asked.options.size)
                assertTrue(asked.options.all { sees(alice, it) && sees(bob, it) }, "both are cards of a permanent")
                // offered as the permanent's own card, then the other
                answer(Answer.Objects(if (wanted.first() == citadel) asked.options else asked.options.reversed()))
                playOut()
                assertEquals(wanted, state.player(alice.id).library.take(2).map { nameOf(state.objOrThrow(it)) })
                assertEquals(4, state.player(alice.id).library.size)
            }
        }
    }

    // ---- 9. A face-down double-faced permanent

    private val villager = Cards.inventFaces("Transform",
        face("Restless Villager C04", "{1}{G}", "Creature — Human Werewolf", "Trample", "2/2", null, null),
        face("Restless Howler C04", null, "Creature — Werewolf", "Trample", "4/4", null, "G"))
    private val kinship = Cards.invent("Universal Kinship C04", "{4}", "Artifact", "Creatures you control are every creature type. The same is true for creature spells you control and creature cards you own that aren't on the battlefield.")
    private val moonrise = Cards.invent("Sudden Moonrise C04", "{1}{G}", "Instant", "Transform all Humans.")

    // CR 712.12a: it can't transform while face down; a face-up one does
    @Test
    fun aFaceDownDoubleFacedPermanentDoesntTransform() = scenario {
        alice.battlefield(kinship)
        alice.battlefield(villager, faceDown = true)
        bob.battlefield(villager)
        alice.hand(moonrise)
        alice.castsWithoutCosts(moonrise)
        playOut()
        val faces = state.battlefield.mapNotNull { state.obj(it) }.filter { nameOf(it) == villager }.associate { it.owner to it.face }
        assertEquals(mapOf(alice.id to 0, bob.id to 1), faces)
    }

    /** "Turn target creature face down." (no parsed wording says it alone) */
    private val veil = Cards.define("Shrouding Word C04", CardDefinition(Layout.Normal, listOf(FaceDefinition("Shrouding Word C04", types = listOf(CardType.Instant),
        abilities = listOf(Ability.Spell(Instructions(steps = listOf(Step.Do(Effect.TurnFaceDown(Objects.Target("creature")))), targets = listOf(TargetSlot("creature",
            TargetKind.Objects(ObjectFilter.Type(CardType.Creature)), min = Value.Fixed(1), max = Value.Fixed(1))))))))))

    // CR 712.13, 713.7: nor can a double-faced permanent or a melded one be turned face down; an ordinary creature can
    @Test
    fun doubleFacedPermanentsCantBeTurnedFaceDown() = scenario {
        meldPair(alice)
        bob.battlefield(villager, brute)
        alice.hand(veil, veil, veil)
        meld(alice)
        val creatures = listOf(citadel, villager, brute)
        creatures.forEach { alice.castsWithoutCosts(veil, target = it); playOut() }
        assertEquals(listOf(false, false, true), creatures.map { state.objOrThrow(card(it)).faceDown })
    }
}
