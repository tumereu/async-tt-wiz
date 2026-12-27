package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 32, played: an exerted permanent stays tapped only in the untap step of the player who exerted it
 * (CR 701.43a), a melded permanent enters as both its cards (CR 713.6), the order of several "would connive" replacements is chosen (CR 616.1e),
 * connive's N is counted once (CR 701.50d, 608.2h), and what wasn't destroyed isn't "destroyed this way" (CR 702.12b). The cards are invented, with
 * real cards' wordings.
 */
class Reaudit2CrFixes32ScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val elk = Cards.invent("Plain Elk C32", "{2}{G}", "Creature — Elk", "", "3/3")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(6) { "Island" }) }

    // ---- 1. Exert (CR 701.43a)

    private val charger = Cards.invent("Hornsworn Charger C32", "{2}{R}", "Creature — Minotaur Warrior",
        "You may exert this creature as it attacks. When you do, it gets +2/+0 until end of turn. (An exerted creature won't untap during your next untap step.)", "3/3")
    private val wrath = Cards.invent("Borrowed Wrath C32", "{2}{R}", "Sorcery",
        "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.")
    private val claim = Cards.invent("Lasting Claim C32", "{3}{U}", "Sorcery", "Gain control of target creature.")

    /** Alice attacks [defender] with the [charger], exerting it. */
    private fun Scenario.exertedAttack(defender: ScenarioPlayer) {
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(charger), TargetRef.Player(defender.id), paying = listOf(AbilityOrigin.Printed(0, 0))))))
        playOut()
        expect { charger.tapped shouldBe true }
    }

    // CR 701.43a: "during your next untap step" is Alice's; back under Bob's control, it untaps in his
    @Test
    fun aBorrowedCreatureExertedUntapsForItsOwner() = scenario(players = 3) {
        libraries()
        bob.battlefield(charger)
        alice.hand(wrath)
        alice.castsWithoutCosts(wrath, target = charger)
        playOut()
        exertedAttack(carol)
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            charger.controller shouldBe bob.id
            charger.tapped shouldBe false
        }
    }

    // CR 701.43a, still: the exerting player's own next untap step, not the one after
    @Test
    fun anExertedCreatureStaysTappedInItsControllersNextUntapStepOnly() = scenario(players = 3) {
        libraries()
        alice.battlefield(charger)
        exertedAttack(carol)
        advanceTo(TurnStep.Upkeep, turn = 4)
        expect { charger.tapped shouldBe true }
        advanceTo(TurnStep.Upkeep, turn = 7)
        expect { charger.tapped shouldBe false }
    }

    // CR 701.43a, 800.4a, m: the player who exerted it left the game: it untaps in its owner's untap step, and the effect ends when the
    // leaver's next turn would have begun
    @Test
    fun aCreatureExertedByAPlayerWhoLeftUntapsForItsOwner() = scenario(players = 3) {
        libraries()
        bob.battlefield(charger)
        alice.hand(wrath, claim)
        alice.castsWithoutCosts(claim, target = charger)
        playOut()
        alice.castsWithoutCosts(wrath, target = charger)
        playOut()
        exertedAttack(carol)
        perform(Input.Concede(alice.id))
        advanceTo(TurnStep.Upkeep, turn = 2)
        expect {
            charger.controller shouldBe bob.id
            charger.tapped shouldBe false
        }
        assertTrue(state.effects.isNotEmpty())
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(bob.id, state.turn.active)
        assertTrue(state.effects.isEmpty(), "${state.effects}")
    }

    // ---- 3. Meld (CR 701.42a, 713.5c, 713.6)

    private val spire = Cards.inventFaces("Meld:Gloom Warden C32",
        face("Gloom Spire C32", "{2}{B}", "Artifact", """
            {T}: Add {C}.
            {3}{R}{R}, {T}: If you both own and control this artifact and a creature named Gloom Warden C32, exile them, then meld them into Gloomhost C32.
        """.trimIndent(), null, null, null),
        face("Gloomhost C32", null, "Creature — Eldrazi Horror", "Menace", "5/6", null, "B"))
    private val warden = Cards.inventFaces("Meld:Gloom Spire C32",
        face("Gloom Warden C32", "{4}{B}", "Creature — Human Rogue", "Haste\n(Melds with Gloom Spire C32.)", "3/3", null, null),
        face("Gloomhost C32", null, "Creature — Eldrazi Horror", "Menace", "5/6", null, "B"))
    private val herald = Cards.invent("Colossus Herald C32", "{2}{G}", "Creature — Elf Druid",
        "Whenever a creature you control with mana value 6 or greater enters, draw a card.", "2/2")

    // Its mana value, 3 + 5, is the total of both cards' as it enters
    @Test
    fun aMeldedPermanentEntersWithTheManaValueOfBothCards() = scenario {
        libraries()
        alice.battlefield(spire, warden, herald)
        alice.activatesWithoutCosts(spire, ability = 1)
        playOut()
        assertEquals("Gloomhost C32", view()[card(spire)]?.characteristics?.name)
        expect {
            alice.exile.size shouldBe 0
            alice.battlefield.size shouldBe 2
            alice.hand.size shouldBe 1
        }
    }

    // ---- 6. Tokens a replacement adds (CR 111.4, 614.1a)

    private val burrow = Cards.invent("Burrow Marshal C32", "{2}{G}", "Creature — Squirrel Warrior",
        "If one or more tokens would be created under your control, those tokens plus that many 1/1 green Squirrel creature tokens are created instead.", "3/3")
    private val brood = Cards.invent("Brood Sample C32", "{2}{W}", "Sorcery", "Incubate 3.")

    // The published rulings of these cards (Chatterfang, 2021-06-18): the added tokens don't get the others' abilities, but anything else the
    // effect creating them specifies applies to both: the counters too (right before the fixes)
    @Test
    fun whatTheEffectSpecifiesAppliesToTheAddedTokensToo() = scenario {
        alice.battlefield(burrow)
        alice.hand(brood)
        alice.castsWithoutCosts(brood)
        playOut()
        expect {
            "Incubator Token".counters(p1p1) shouldBe 3
            "Squirrel Token".counters(p1p1) shouldBe 3
        }
    }

    // ---- 8. Several replacements of one connive or explore (CR 616.1e, f, 614.5)

    private val ledger = Cards.invent("Whisper Ledger C32", "{1}{U}", "Enchantment", "If a creature you control would connive, instead you draw a card, then that creature connives.")
    private val den = Cards.invent("Scrying Den C32", "{1}{U}", "Enchantment", "If a creature you control would connive, instead you scry 2, then that creature connives.")
    private val scheme = Cards.invent("Grand Scheme C32", "{0}", "Artifact", "{0}: Target creature connives.")
    private val atlas = Cards.invent("Wayfarer Atlas C32", "{1}{G}", "Enchantment", "If a creature you control would explore, instead you draw a card, then that creature explores.")
    private val shrine = Cards.invent("Trailside Shrine C32", "{1}{G}", "Enchantment", "If a creature you control would explore, instead you scry 2, then that creature explores.")
    private val trek = Cards.invent("Long Trek C32", "{0}", "Artifact", "{0}: Target creature explores.")

    /** Bob's [artifact] has Alice's creature do something two effects of hers replace: Alice chooses that [first] applies first. */
    private fun chosenFirst(artifact: String, draws: String, scries: String, first: String) = scenario(players = 3) {
        libraries()
        alice.battlefield(draws, scries, elk)
        bob.battlefield(artifact)
        turn(number = 2, active = bob)
        bob.activates(artifact, target = elk)
        playOut()
        val asked = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, asked.player)
        assertEquals(setOf(card(draws), card(scries)), asked.options.map { it.source }.toSet())
        val from = state.log.size
        answer(Answer.Replacement(asked.options.single { it.source == card(first) }.index))
        playOut("Island")
        // the discard, among cards drawn during this same resolution
        (pending as? Decision.ChooseObjects)?.let { answer(Answer.Objects(it.options.take(1))); playOut("Island") }
        assertEquals(null, pending)
        // both applied, each once, the chosen one first
        val done = state.log.drop(from).map { it.change }
        val drew = done.indexOfFirst { it is arcanum.engine.change.Change.ZoneChange && it.moves.any { m -> arcanum.engine.change.Meaning.Drew in m.meanings } }
        val scried = done.indexOfFirst(::scry)
        assertEquals(1, done.count(::scry))
        assertTrue(drew >= 0 && scried >= 0 && (drew < scried) == (first == draws), "$drew $scried")
    }

    private fun scry(change: arcanum.engine.change.Change): Boolean =
        ((change as? arcanum.engine.change.Change.Happened)?.event as? arcanum.engine.change.GameEvent.KeywordActionDone)?.action == arcanum.api.KeywordActionKind.Scry

    @Test
    fun theConnivingCreaturesControllerChoosesWhichReplacementIsFirst() {
        chosenFirst(scheme, ledger, den, ledger)
        chosenFirst(scheme, ledger, den, den)
    }

    @Test
    fun theExploringCreaturesControllerChoosesWhichReplacementIsFirst() {
        chosenFirst(trek, atlas, shrine, atlas)
        chosenFirst(trek, atlas, shrine, shrine)
    }

    // Two alike give the same result in any order, so nobody is asked; each applies once (CR 614.5)
    @Test
    fun twoAlikeAreNotAskedAbout() = scenario {
        libraries()
        alice.battlefield(den, den, elk, scheme)
        alice.activates(scheme, target = elk)
        playOut("Island")
        assertEquals(null, pending)
        assertEquals(2, state.log.count { scry(it.change) })
    }

    // ---- 9. Connive N (CR 701.50d, 608.2h)

    private val gossip = Cards.invent("Gossip Den C32", "{0}", "Artifact",
        "{0}: Target creature you control connives X, where X is the number of cards in your hand.")

    // Two cards in hand: she draws two and discards two, not the four she has by then
    @Test
    fun conniveXIsCountedOnce() = scenario {
        libraries()
        alice.battlefield(gossip, elk)
        alice.hand(charger, wrath)
        alice.activates(gossip, target = elk)
        playOut(charger, wrath)
        expect {
            alice.hand.size shouldBe 2
            alice.graveyard.size shouldBe 2
            elk.counters(p1p1) shouldBe 2
        }
    }

    // ---- 10. Destroyed this way (CR 702.12b, 608.2c)

    private val wrecker = Cards.invent("Quarry Wrecker C32", "{2}{R}{R}", "Artifact Creature — Insect Thopter",
        "When this creature enters, for each player, destroy up to one nonbasic land that player controls. For each land destroyed this way, its controller " +
            "may search their library for a basic land card, put it onto the battlefield tapped, then shuffle.", "4/4")
    private val bastion = Cards.invent("Ironclad Bastion C32", null, "Artifact Land", "Indestructible\n{T}: Add {C}.")
    private val crossing = Cards.invent("Dusty Crossing C32", null, "Land", "{T}: Add {C}.")

    // Bob's indestructible land and Dana's with a shield counter (CR 122.1c) stay, so only Carol may search
    @Test
    fun aLandThatWasntDestroyedGivesNoSearch() = scenario(players = 4) {
        libraries()
        alice.hand(wrecker)
        bob.battlefield(bastion)
        carol.battlefield(crossing)
        val dana = players[3]
        dana.battlefield(crossing, counters = listOf(CounterKind.Shield to 1))
        alice.castsWithoutCosts(wrecker)
        val searching = mutableListOf<arcanum.engine.state.PlayerId>()
        var guard = 30
        while (guard-- > 0) {
            when (val d = pending) {
                null -> if (state.stack.isEmpty()) break else allPass()
                is Decision.May -> { searching += d.player; answer(Answer.YesNo(false)) }
                is Decision.ChooseObjects -> answer(Answer.Objects(d.options.take(1)))
                else -> error("unexpected $d")
            }
        }
        expect {
            bob.battlefield has bastion
            dana.battlefield has crossing
            carol.graveyard has crossing
        }
        assertEquals(listOf(carol.id), searching)
    }
}
