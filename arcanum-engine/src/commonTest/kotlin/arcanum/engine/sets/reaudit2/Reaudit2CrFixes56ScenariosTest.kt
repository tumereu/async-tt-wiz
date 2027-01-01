package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.casting.Casting
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.gtc.option
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 56, played: a permanent that gives itself riot (CR 614.12), a shield counter beside another prevention
 * effect (616.1), optional free activation costs (118.9b), new targets beside unchanged illegal ones (115.7d, 707.10c), copies of an Aura spell that left
 * the Stack (707.10c, 608.2h), a land playable by several effects (611.3d) and entwine in a spliced text (702.42a, 702.47a). The cards are invented, with
 * real cards' wordings.
 */
class Reaudit2CrFixes56ScenariosTest {
    private val bear = Cards.invent("Fern Bear C56", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Gravel Ogre C56", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val wolf = Cards.invent("Ashen Wolf C56", "{1}{G}", "Creature — Wolf", "", "2/1")
    private val giant = Cards.invent("Granite Giant C56", "{4}{R}", "Creature — Giant", "", "5/5")
    private val plusOne = CounterKind.PowerToughness(1, 1)

    // ---- 1. A permanent whose own ability gives it an ability that changes how it enters

    private val riot = "Creatures you control have riot. (They enter with your choice of a +1/+1 counter or haste.)"
    private val chieftain = Cards.invent("Rowdy Chieftain C56", "{2}{R}{G}", "Creature — Ogre Warrior", riot, "4/4")
    private val embalmed = Cards.invent("Bound Chieftain C56", "{2}{R}{G}", "Creature — Ogre Warrior",
        "$riot\nEmbalm {3}{W} ({3}{W}, Exile this card from your graveyard: Create a token that's a copy of it, except it's a white Zombie Ogre Warrior with no mana cost. Embalm only as a sorcery.)", "4/4")

    // CR 614.12, 702.136a: it has riot itself on the battlefield, so its controller chooses as it enters
    @Test
    fun aCreatureThatGivesItselfRiotEntersWithIt() = listOf("+1/+1", "aste").forEach { choice ->
        scenario(players = 3) {
            alice.hand(chieftain)
            alice.castsWithoutCosts(chieftain)
            allPass()
            val d = decision<Decision.ChooseOption>()
            assertEquals(alice.id, d.player)
            answer(Answer.Option(d.options.single { choice in it }))
            assertNull(pending, "riot once")
            expect {
                chieftain.zone shouldBe Zone.Battlefield
                chieftain.counters(plusOne) shouldBe if (choice == "+1/+1") 1 else 0
            }
        }
    }

    // CR 702.136b, 614.5: with another such permanent both riots work, each once
    @Test
    fun bothRiotsWork() = scenario(players = 3) {
        alice.battlefield(chieftain)
        alice.hand(embalmed)
        alice.castsWithoutCosts(embalmed)
        allPass()
        repeat(2) { option("+1/+1") }
        assertNull(pending)
        expect { embalmed.counters(plusOne) shouldBe 2 }
    }

    // CR 614.12, 111.13: a token copy of it, with no such permanent on the battlefield
    @Test
    fun aTokenThatGivesItselfRiotEntersWithIt() = scenario(players = 3) {
        alice.graveyard(embalmed)
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.activates(embalmed)
        allPass()
        option("+1/+1")
        assertNull(pending)
        val token = state.battlefield.map { state.objOrThrow(it) }.single { it.isToken }
        assertEquals(1, token.counters.single { it.kind == plusOne }.count)
    }

    // ---- 2. A shield counter and an effect that prevents all the damage

    private val aegis = Cards.invent("Quiet Aegis C56", "{W}", "Instant", "Prevent all combat damage that would be dealt to target creature this turn.")

    // CR 616.1e, 122.1c: the Aegis prevents it all, so the counter stays
    @Test
    fun aShieldCounterStaysWhenAnotherEffectPreventsTheDamage() = listOf(true, false).forEach { cast ->
        scenario(players = 3) {
            alice.battlefield(ogre, counters = listOf(CounterKind.Shield to 1))
            bob.battlefield(giant)
            alice.hand(aegis)
            turn(2, active = bob)
            if (cast) { alice.castsWithoutCosts(aegis, target = ogre); playOut() }
            advanceTo(TurnStep.DeclareAttackers)
            bob.attacks(giant, defender = "alice")
            advanceTo(TurnStep.DeclareBlockers)
            alice.blocks(ogre to giant)
            advanceTo(TurnStep.EndOfCombat)
            expect {
                ogre.zone shouldBe Zone.Battlefield
                ogre.counters(CounterKind.Shield) shouldBe if (cast) 1 else 0
            }
        }
    }

    // ---- 3. A free alternative activation cost is optional

    private val warden = Cards.invent("Forge Warden C56", "{2}{W}", "Creature — Dwarf",
        "You may pay {0} rather than pay the equip cost of the first equip ability you activate each turn.", "2/2")
    private val axe = Cards.invent("Hooked Axe C56", "{2}", "Artifact — Equipment", "Equipped creature gets +2/+0.\nEquip—Discard a card.")
    private val blade = Cards.invent("Plain Blade C56", "{2}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {2}")

    // CR 118.9b, 602.2b, 601.2b: she may discard a card with her first equip, or pay {0}
    @Test
    fun theOwnCostMayBePaidThoughAnotherIsFree() = listOf(true, false).forEach { discards ->
        scenario(players = 3) {
            alice.battlefield(warden, axe)
            alice.hand(ogre)
            alice.activates(axe, target = warden)
            val d = decision<Decision.ChooseOption>()
            assertEquals(2, d.options.size)
            answer(Answer.Option(d.options.single { ("iscard" in it) == discards }))
            (pending as? Decision.Targets)?.let { answer(Answer.Targets(listOf(target(warden)))) }
            playOut(ogre)
            assertEquals(target(warden), state.objOrThrow(card(axe)).attachedTo)
            expect { if (discards) alice.graveyard has ogre else alice.hand has ogre }
        }
    }

    // CR 118.3, 118.9: with no card to discard, or no mana, only the free one is left: nothing is asked
    @Test
    fun aCostThatCantBePaidIsntOffered() = listOf(axe, blade).forEach { equipment ->
        scenario(players = 3) {
            alice.battlefield(warden, equipment)
            alice.activates(equipment, target = warden)
            assertTrue(pending !is Decision.ChooseOption)
            playOut(warden)
            assertEquals(target(warden), state.objOrThrow(card(equipment)).attachedTo)
        }
    }

    // CR 118.9b: mana may be paid too ("whenever you spend …" abilities may want it); the second equip has its own cost only
    @Test
    fun manaMayBePaidRatherThanNothing() = scenario(players = 3) {
        alice.battlefield(warden, blade, bear, "Island", "Island")
        alice.activates(blade)
        option("Pay {2}")
        answer(Answer.Targets(listOf(target(bear))))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        playOut()
        assertEquals(target(bear), state.objOrThrow(card(blade)).attachedTo)
        expect { "Island".tapped shouldBe true }
        assertTrue(Engine.options(state, alice.id).none { it is Input.Activate && it.source == card(blade) }, "no mana left, and only the first equip may be free")
    }

    /** Alice's activations of [name]'s first ability as [Engine.options] lists them now. */
    private fun Scenario.payable(name: String) = Engine.options(state, alice.id).filterIsInstance<Input.Activate>().filter { it.source == card(name) }

    /** Alice's activations of [name]'s only ability, each cost its own ([arcanum.engine.CastScreen.activations]). */
    private fun Scenario.each(name: String): List<Input.Activate> {
        val ability = view()[card(name)]!!.characteristics!!.abilities.single { it.ability is arcanum.api.Ability.Activated }
        return arcanum.engine.CastScreen.activations(state, alice.id, card(name), ability.origin)
    }

    // CR 118.9b, 601.2b (owner, 2026-12-31): the free cost and the ability's own are two activations, each announced with its cost, so nothing is asked;
    // the free one is the first equip's only, for its player alone
    @Test
    fun eachCostIsAnActivationOfItsOwn() = listOf(true, false).forEach { free ->
        scenario(players = 3) {
            alice.battlefield(warden, blade, bear, "Island", "Island")
            val (own, zero) = payable(blade).also { assertEquals(2, it.size) }
            assertEquals(each(blade), listOf(own, zero))
            perform(if (free) zero else own)
            answer(Answer.Targets(listOf(target(bear))))
            if (!free) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            assertNull(pending, "no cost asked")
            playOut()
            assertEquals(target(bear), state.objOrThrow(card(blade)).attachedTo)
            expect { "Island".tapped shouldBe !free }
            assertEquals(if (free) listOf(own.copy(paying = null)) else emptyList(), payable(blade), "the second equip has its own cost only")
            assertFailsWith<IllegalArgumentException> { perform(zero) }
        }
    }

    // CR 118.3, 118.9b: each only while its own cost can be paid; both are still named, so a host can grey the other
    @Test
    fun anActivationWhoseCostCantBePaidIsntListed() = listOf(axe, blade).forEach { equipment ->
        scenario(players = 3) {
            alice.battlefield(warden, equipment)
            val (own, zero) = each(equipment)
            assertEquals(listOf(zero), payable(equipment))
            assertNull(arcanum.engine.CastScreen.refusal(state, zero))
            assertTrue(arcanum.engine.CastScreen.refusal(state, own) != null || arcanum.engine.CastScreen.leftOut(state, own) != null, "$equipment: why not")
        }
    }

    // CR 118.9: only where such an effect is its player's; no effect, or another player's, leaves the one activation, which names no cost
    @Test
    fun withoutAFreeCostThereIsOneActivation() = scenario(players = 3) {
        alice.battlefield(blade, bear, "Island", "Island")
        bob.battlefield(warden)
        assertEquals(listOf<arcanum.api.Cost?>(null), payable(blade).map { it.paying })
        assertEquals(each(blade), payable(blade))
    }

    // ---- 4. New targets beside unchanged ones that are illegal by now

    private val summons = Cards.invent("Rival Summons C56", "{3}{R}", "Sorcery",
        "Choose two target creatures controlled by the same opponent. Tap those creatures. Target player discards a card.")
    private val seizure = Cards.invent("Fleeting Seizure C56", "{1}{R}", "Instant", "Gain control of target permanent until end of turn.")
    private val divert = Cards.invent("Turned Aside C56", "{1}{U}", "Instant", "You may choose new targets for target spell.")
    private val verse = Cards.invent("Mirrored Verse C56", "{U}{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")

    /** Alice's Summons targets Bob's Bear and Ogre and Bob; Carol, who has a Wolf, gains control of the Ogre in response; each player has a card in hand. */
    private fun Scenario.summoned() {
        alice.battlefield(giant)
        bob.battlefield(bear, ogre)
        carol.battlefield(wolf)
        alice.hand(summons, "Island", verse)
        bob.hand(divert, "Swamp")
        carol.hand(seizure, "Forest")
        alice.castsWithoutCosts(summons, targets = listOf(bear, ogre, "bob"))
        carol.castsWithoutCosts(seizure, target = ogre)
        resolve()
        assertEquals(carol.id, view()[card(ogre)]?.controller)
    }

    // CR 115.7d, e: Bob leaves the two creatures, which have two controllers by now, and has Alice discard
    @Test
    fun onlyTheNewTargetsMustBeLegal() = scenario(players = 3) {
        summoned()
        bob.castsWithoutCosts(divert, target = summons)
        allPass()
        while (true) when (val d = pending ?: break) {
            // The first question is about the creatures, the last about the player
            is Decision.May -> answer(Answer.YesNo(state.stackItems.values.first { nameOf(state.objOrThrow(it.id)) == summons }.targets.isNotEmpty() && lastSlot(d)))
            is Decision.Targets -> answer(Answer.Targets(listOf(target("alice"))))
            else -> error("Unexpected $d")
        }
        val targets = state.stackItems.values.single { it.source == card(summons) }.targets.values.flatten()
        assertEquals(setOf(target(bear), target(ogre), target("alice")), targets.toSet())
    }

    private var asked = 0
    private fun lastSlot(@Suppress("UNUSED_PARAMETER") d: Decision.May): Boolean = ++asked == 2

    // CR 707.10c: the copy's creatures stay by being chosen again, and its player is another
    @Test
    fun aCopysUnchangedTargetsMayBeIllegal() = scenario(players = 3) {
        summoned()
        alice.castsWithoutCosts(verse, target = summons)
        allPass()
        while (true) when (val d = pending ?: break) {
            is Decision.May -> answer(Answer.YesNo(true))
            is Decision.Targets -> answer(Answer.Targets(if (d.max == 2) listOf(target(bear), target(ogre)) else listOf(target("carol"))))
            else -> error("Unexpected $d")
        }
        val copy = state.stackItems.values.single { it.kind is arcanum.engine.state.StackItemKind.SpellCopy }
        assertEquals(setOf(target(bear), target(ogre), target("carol")), copy.targets.values.flatten().toSet())
    }

    // CR 601.2c, 115.7d: new targets of a group still keep its limit: the Wolf and Bob's Bear have different controllers
    @Test
    fun aNewGroupKeepsItsLimit() = scenario(players = 3) {
        summoned()
        alice.castsWithoutCosts(verse, target = summons)
        allPass()
        answer(Answer.YesNo(true))
        assertEquals(2, decision<Decision.Targets>().max)
        assertFailsWith<IllegalArgumentException> { answer(Answer.Targets(listOf(target(bear), target(wolf)))) }
        answer(Answer.Targets(listOf(target(ogre), target(wolf))))
    }

    // ---- 5. A copy of an Aura spell that has left the Stack

    private val regent = Cards.invent("Flamecrown Regent C56", "{3}{R}", "Creature — Dragon",
        "Whenever you cast a spell while Flamecrown Regent C56 is attacking, copy that spell. You may choose new targets for the copy. (A copy of a permanent spell becomes a token.)", "4/4")
    private val echoist = Cards.invent("Nimble Echoist C56", "{G}{U}", "Creature — Faerie Rogue",
        "Whenever a player casts a spell that targets only a single creature other than Nimble Echoist C56, you may copy that spell. The copy targets Nimble Echoist C56.", "2/1")
    private val chains = Cards.invent("Weight of Chains C56", "{1}{W}", "Enchantment — Aura", "Flash\nEnchant creature\nEnchanted creature can't attack or block.")
    private val hush = Cards.invent("Curt Hush C56", "{1}{U}", "Instant", "Counter target spell.")

    // CR 707.10c, 303.4a, 608.2h: Bob counters the Aura in response; the copy may still enchant another creature
    @Test
    fun theCopyOfACounteredAuraSpellGetsANewTarget() = scenario(players = 3) {
        alice.battlefield(regent)
        bob.battlefield(bear)
        carol.battlefield(wolf)
        alice.hand(chains)
        bob.hand(hush)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(regent, defender = "bob")
        alice.castsWithoutCosts(chains, target = bear)
        settle()
        bob.castsWithoutCosts(hush, target = chains)
        resolve()
        expect { chains.zone shouldBe Zone.Graveyard }
        resolve()
        assertTrue(pending is Decision.May, "asked for new targets: $pending")
        answer(Answer.YesNo(true))
        answer(Answer.Targets(listOf(target(wolf))))
        resolve()
        assertEquals(target(wolf), state.battlefield.map { state.objOrThrow(it) }.single { it.isToken }.attachedTo)
    }

    // CR 707.10, 303.4a, 608.2h: "The copy targets ~"
    @Test
    fun aCounteredAuraSpellIsCopiedForThisCreature() = scenario(players = 3) {
        alice.battlefield(echoist)
        bob.battlefield(bear)
        carol.hand(chains)
        bob.hand(hush)
        carol.castsWithoutCosts(chains, target = bear)
        settle()
        bob.castsWithoutCosts(hush, target = chains)
        resolve()
        playOut()
        assertEquals(target(echoist), state.battlefield.map { state.objOrThrow(it) }.single { it.isToken }.attachedTo)
    }

    // ---- 6. A land several effects let its player play

    private val dawnfield = Cards.invent("Dawnfield Warden C56", "{2}{W}{W}", "Creature — Angel",
        "Once during each of your turns, you may play a land from your graveyard or cast a permanent spell with mana value 3 or less from your graveyard. If you do, it gains \"When this permanent is put into a graveyard from the battlefield, exile it and you gain 2 life.\"", "3/4")
    private val archivist = Cards.invent("Rootbound Archivist C56", "{4}{G}{G}", "Creature — Elf", "You may play lands from your graveyard.", "3/3")
    private val excavator = Cards.invent("Dune Excavator C56", "{2}{G}", "Creature — Snake", "You may play lands from your graveyard.", "2/3")
    private val quake = Cards.invent("Small Quake C56", "{R}", "Sorcery", "Destroy target land.")

    private fun Scenario.farm(vararg permanents: String) {
        alice.battlefield(*permanents, "Mountain", "Mountain")
        alice.graveyard("Forest", bear)
        alice.hand(quake)
        assertEquals(1, Engine.options(state, alice.id).count { it is Input.PlayLand }, "one play, whatever lets her")
        alice.plays("Forest")
    }

    // CR 305.1, 611.3d: only the effect the land is played with gives its grant or is used up, whichever is older; its player says which
    @Test
    fun aLandIsPlayedWithTheEffectItsPlayerChooses() = listOf(listOf(dawnfield, archivist), listOf(archivist, dawnfield)).forEach { order ->
        listOf(dawnfield, archivist).forEach { chosen ->
            scenario(players = 3) {
                farm(*order.toTypedArray())
                val d = decision<Decision.ChooseOption>()
                assertEquals(alice.id, d.player)
                assertEquals(Casting.PLAY_WITH, d.text)
                assertEquals(setOf(dawnfield, archivist), d.options.toSet())
                option(chosen)
                assertNull(pending)
                assertEquals(1, state.turn.landsPlayed[alice.id])
                val bears = Engine.options(state, alice.id).count { it is Input.Cast && it.card == card(bear) }
                assertEquals(if (chosen == dawnfield) 0 else 1, bears, "the Warden's use is left for the Bear")
                alice.castsWithoutCosts(quake, target = "Forest")
                playOut()
                expect {
                    alice.life shouldBe if (chosen == dawnfield) 22 else 20
                    if (chosen == dawnfield) alice.exile has "Forest" else alice.graveyard has "Forest"
                }
            }
        }
    }

    // CR 611.3d: two effects of the same terms, or one alone: nothing to choose
    @Test
    fun effectsOfTheSameTermsArentAskedAbout() = listOf(listOf(archivist, excavator), listOf(dawnfield)).forEach { from ->
        scenario(players = 3) {
            farm(*from.toTypedArray())
            assertNull(pending)
            expect { alice.battlefield has "Forest" }
        }
    }

    // ---- 7. Entwine written in a spliced card's text

    private val calm = Cards.invent("Quiet Calm C56", "{W}", "Instant — Arcane", "You gain 3 life.")
    private val murmur = Cards.invent("Forked Murmur C56", "{1}{R}", "Instant — Arcane",
        "Choose one —\n• You gain 5 life.\n• Target player draws a card.\nEntwine {2} (Choose both if you pay the entwine cost.)\n" +
            "Splice onto Arcane {1}{R} (As you cast an Arcane spell, you may reveal this card from your hand and pay its splice cost. If you do, add this card's effects to that spell.)")

    // CR 702.42a, 702.47a, 601.2f: all the text's modes for its entwine cost besides the splice cost; CR 601.2h: not without the mana for it
    @Test
    fun aSplicedTextIsEntwined() = listOf(true, false).forEach { both ->
        scenario(players = 3) {
            alice.battlefield("Plains", "Mountain", "Mountain", "Mountain", "Mountain")
            bob.library("Island", "Island")
            alice.hand(calm, murmur)
            perform(Input.Cast(alice.id, card(calm)))
            answer(Answer.YesNo(true))
            val d = decision<Decision.Modes>()
            assertEquals(2, d.max)
            answer(Answer.Modes(if (both) listOf(0, 1) else listOf(0)))
            if (both) answer(Answer.Targets(listOf(target("bob"))))
            val pay = decision<Decision.ManaPayment>()
            assertEquals(if (both) 5 else 3, pay.suggestion.size)
            answer(Answer.ManaPayment(pay.suggestion))
            allPass()
            expect {
                alice.life shouldBe 28
                bob.hand.size shouldBe if (both) 1 else 0
            }
        }
    }
}
