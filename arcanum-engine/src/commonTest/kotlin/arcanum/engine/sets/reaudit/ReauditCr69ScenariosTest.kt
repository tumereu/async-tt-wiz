package arcanum.engine.sets.reaudit

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.ManaPaymentWay
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.option
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.NamedValue
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 69 (from an independent review), played: storm copies of a countered kicked spell (CR 702.40a, 608.2h), a keyword a spell
 * gained as it enters as a copy or face down (CR 702.44a, 702.136a, 400.7a), X in a spliced text (CR 107.3j), an epic copy's new target (CR 702.50a, 702.16b),
 * haunt of a merged permanent (CR 702.55a, 731.3c), a forecast card staying revealed (CR 702.57b), split second of a copy (CR 702.61a), absorb and damage in two
 * parts (CR 702.64b), suspending a card with an instant Adventure (CR 702.62a) and delving what the cost puts into the graveyard (CR 702.66a, 601.2h). The cards
 * are invented, with real cards' oracle wording.
 */
class ReauditCr69ScenariosTest {
    private val bear = Cards.invent("Ridge Bear C69", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Marsh Ogre C69", "{3}{B}", "Creature — Ogre", "", "4/4")
    private val denial = Cards.invent("Flat Denial C69", "{1}{U}", "Instant", "Counter target spell.")
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val charge = CounterKind.Named("charge")

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })
    private fun Scenario.entered(name: String) = state.battlefield.map { state.objOrThrow(it) }.single { nameOf(it) == name }
    private fun Scenario.canCast(player: ScenarioPlayer, name: String) = Engine.options(state, player.id).filterIsInstance<Input.Cast>().any { it.card == card(name) }

    // ---- 1. A storm copy of a countered spell is kicked as it was (CR 702.40a, 707.10, 608.2h)

    private val gale = Cards.invent("Gathering Gale C69", "{4}{R}", "Enchantment", "Instant and sorcery spells you cast have storm.")
    private val lash = Cards.invent("Ember Lash C69", "{R}", "Instant", "Kicker {4}\nEmber Lash C69 deals 2 damage to any target. If this spell was kicked, it deals 5 damage instead.")

    @Test
    fun aStormCopyOfACounteredKickedSpellIsKicked() = scenario(players = 3) {
        libraries()
        alice.battlefield(gale)
        lands(alice, "Mountain", 6)
        alice.hand("Storm Spark", lash)
        bob.hand(denial)
        alice.casts("Storm Spark", target = "carol")
        playOut()
        val before = state.player(bob.id).life
        alice.casts(lash, target = "bob", kicked = 1)
        bob.castsWithoutCosts(denial, target = lash)
        resolve()
        expect { alice.graveyard has lash }
        playOut(may = false)
        assertEquals(before - 5, state.player(bob.id).life)
    }

    // ---- 2. A keyword the spell gained works however it enters (CR 400.7a, 613.1f, 614.12)

    private val battery = Cards.invent("Prismatic Battery C69", "{4}", "Artifact", "Whenever you cast an artifact creature spell, it gains sunburst.")
    private val sentinel = Cards.invent("Brass Sentinel C69", "{3}", "Artifact Creature — Golem", "", "2/2")
    private val trinket = Cards.invent("Brass Trinket C69", "{1}", "Artifact", "")
    private val alloy = Cards.invent("Mimic Alloy C69", "{3}{U}", "Artifact Creature — Shapeshifter", "You may have this creature enter as a copy of an artifact on the battlefield.", "0/0")
    private val herald = Cards.invent("Blood Herald C69", "{3}{B}", "Creature — Vampire", "Whenever you cast a creature spell, it gains riot.", "3/3")
    private val mimic = Cards.invent("Mirror Mimic C69", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val skulker = Cards.invent("Veiled Skulker C69", "{3}{G}", "Creature — Beast", "Morph {G}", "4/4")

    private fun Scenario.alloyCopies(name: String) {
        alice.battlefield(battery, name)
        alice.battlefield("Island", "Mountain", "Forest", "Plains")
        alice.hand(alloy)
        alice.casts(alloy, paying = listOf("Island", "Mountain", "Forest", "Plains"))
        playOut(name)
    }

    // CR 702.44a: four colours, as a creature
    @Test
    fun gainedSunburstCountsForACopyOfACreature() = scenario {
        alloyCopies(sentinel)
        val copy = entered(alloy)
        assertEquals(sentinel, view()[copy.id]!!.characteristics!!.name)
        assertEquals(4 to 0, copy.counters(p1p1) to copy.counters(charge))
    }

    // CR 702.44a: "Otherwise": the copy of a noncreature artifact gets charge counters
    @Test
    fun gainedSunburstCountsForACopyOfANoncreature() = scenario {
        alloyCopies(trinket)
        val copy = entered(alloy)
        assertEquals(0 to 4, copy.counters(p1p1) to copy.counters(charge))
    }

    // CR 702.136a, b: once, as a copy and as what it is
    @Test
    fun gainedRiotIsAskedOnceForACopy() = listOf(true, false).forEach { copies -> scenario(players = 3) {
        alice.battlefield(herald)
        carol.battlefield(ogre)
        lands(alice, "Island", 4)
        alice.hand(mimic)
        alice.casts(mimic)
        if (copies) playOut(ogre) else playOut(may = false)
        option("+1/+1")
        playOut()
        assertEquals(null, pending)
        assertEquals(1, entered(mimic).counters(p1p1))
        assertEquals(if (copies) 5 else 1, view()[entered(mimic).id]!!.characteristics!!.power)
    } }

    // CR 702.136a, 708.2a: the gained ability isn't one the face-down characteristics replace
    @Test
    fun gainedRiotIsAskedFaceDown() = scenario {
        alice.battlefield(herald)
        lands(alice, "Mountain", 3)
        alice.hand(skulker)
        alice.casts(skulker, way = alternativeOf(skulker, Keyword.Morph.Kind))
        playOut()
        option("+1/+1")
        assertTrue(entered(skulker).faceDown)
        assertEquals(3, view()[entered(skulker).id]!!.characteristics!!.power)
    }

    // ---- 3. X in a spliced text is 0 (CR 107.3j, 702.47c)

    private val calm = Cards.invent("Still Calm C69", "{W}", "Instant — Arcane", "You gain 3 life.")
    private val torrent = Cards.invent("Rising Torrent C69", "{X}{W}", "Instant — Arcane", "You gain X life.")
    private val cinder = Cards.invent("Rising Cinder C69", "{X}{R}", "Instant — Arcane", "Rising Cinder C69 deals X damage to any target.\nSplice onto Arcane {1}{R} " +
        "(As you cast an Arcane spell, you may reveal this card from your hand and pay its splice cost. If you do, add this card's effects to that spell.)")

    // no X is asked of the player
    @Test
    fun xOfASplicedTextIsZero() = scenario {
        alice.battlefield("Plains", "Mountain", "Mountain")
        alice.hand(calm, cinder)
        alice.casts(calm, target = "bob", kicked = 1)
        assertEquals(null, pending)
        allPass()
        expect {
            alice.life shouldBe 23
            bob.life shouldBe 20
        }
    }

    // CR 107.3i doesn't reach it: the main spell's X is its own
    @Test
    fun xOfASplicedTextIsNotTheMainSpells() = scenario {
        alice.battlefield("Plains", "Mountain", "Mountain")
        lands(alice, "Forest", 4)
        alice.hand(torrent, cinder)
        alice.casts(torrent, target = "bob", kicked = 1, x = 4)
        assertEquals(null, pending)
        allPass()
        expect {
            alice.life shouldBe 24
            bob.life shouldBe 20
        }
    }

    // ---- 4. An epic copy's new target is judged for the copy, long after the spell left (CR 702.50a, 707.10c, 702.16b)

    private val unending = Cards.invent("Unending Lash C69", "{3}{R}{R}", "Sorcery", "Unending Lash C69 deals 3 damage to target creature.\n" +
        "Epic (For the rest of the game, you can't cast spells. At the beginning of each of your upkeeps, copy this spell except for its epic ability. You may choose a new target for the copy.)")
    private val squire = Cards.invent("Cinderproof Squire C69", "{1}{W}", "Creature — Human Knight", "Protection from red", "2/2")
    private val ox = Cards.invent("Moss Ox C69", "{2}{G}", "Creature — Ox", "", "3/3")

    @Test
    fun anEpicCopyCantTargetWhatIsProtectedFromIt() = scenario {
        libraries()
        lands(alice, "Mountain", 5)
        bob.battlefield(ogre, squire, ox)
        alice.hand(unending)
        alice.casts(unending, target = ogre)
        playOut()
        listOf(3, 5).forEach { turn ->
            advanceTo(TurnStep.Upkeep, turn = turn)
            state.forgetOlderTurns()
            while (pending == null && state.stack.isNotEmpty()) allPass()
            decision<Decision.May>()
            answer(Answer.YesNo(turn == 5))
            if (turn == 3) playOut()
        }
        val options = decision<Decision.Targets>().options
        assertTrue(target(ox) in options)
        assertFalse(target(squire) in options)
    }

    // ---- 5. Haunt exiles every card of a merged permanent (CR 702.55a, 731.3c)

    private val stalker = Cards.invent("Gravemaw Stalker C69", "{2}{B}", "Creature — Beast", "Mutate {3}{B}\nHaunt (When this creature dies, exile it haunting target creature.)\n" +
        "When the creature it haunts dies, each opponent loses 3 life.", "3/3")
    private val doom = Cards.invent("Plain Doom C69", "{1}{B}", "Instant", "Destroy target creature.")

    @Test
    fun hauntExilesEveryCardOfAMergedPermanent() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear)
        lands(alice, "Swamp", 4)
        alice.hand(stalker, doom, doom)
        bob.battlefield(ogre)
        alice.casts(stalker, way = alternativeOf(stalker, Keyword.Mutate.Kind), target = bear)
        playOut(options = listOf(Mutate.ON_TOP))
        alice.castsWithoutCosts(doom, target = stalker)
        playOut(ogre)
        expect {
            alice.exile has stalker
            alice.exile has bear
        }
        listOf(stalker, bear).forEach { assertEquals(listOf(card(ogre)), (state.objOrThrow(card(it)).linked[Keyword.Haunt.id] as NamedValue.Objects).ids) }
        alice.castsWithoutCosts(doom, target = ogre)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 17
            carol.life shouldBe 17
        }
    }

    // ---- 6. A forecast card stays revealed through the upkeep (CR 702.57b)

    private val dawnwatch = Cards.invent("Dawnwatch Herald C69", "{3}{W}", "Creature — Human", "Forecast — {1}{W}, Reveal this card from your hand: You gain 1 life. " +
        "(Activate only during your upkeep and only once each turn.)", "2/2")

    @Test
    fun aForecastCardStaysRevealedUntilTheDrawStep() = scenario(players = 3) {
        libraries()
        lands(alice, "Plains", 2)
        alice.hand(dawnwatch)
        fun seen() = listOf(bob, carol).map { card(dawnwatch) in Host.visible(state, it.id) }
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(listOf(false, false), seen())
        alice.activates(dawnwatch)
        assertEquals(listOf(true, true), seen())
        allPass()
        expect { alice.life shouldBe 21 }
        assertEquals(TurnStep.Upkeep, state.turn.step)
        assertEquals(listOf(true, true), seen())
        advanceTo(TurnStep.Draw, turn = 4)
        assertEquals(listOf(false, false), seen())
    }

    // ---- 7. Split second of a copy (CR 702.61a, 707.10)

    private val conclave = Cards.invent("Hushed Conclave C69", "{2}{U}", "Enchantment", "Instant and sorcery spells you control have split second.")
    private val blaze = Cards.invent("Slow Blaze C69", "{3}{R}", "Sorcery", "Slow Blaze C69 deals 4 damage to any target.")
    private val echo = Cards.invent("Echo Rite C69", "{U}{R}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val verdict = Cards.invent("Snap Verdict C69", "{1}{R}", "Instant", "Split second (As long as this spell is on the stack, players can't cast spells or activate abilities that aren't mana abilities.)\n" +
        "Snap Verdict C69 deals 2 damage to any target.")
    private val pinger = Cards.invent("Cave Pinger C69", "{1}{R}", "Creature — Goblin", "{0}: This creature deals 1 damage to any target.", "1/1")

    private fun Scenario.canActivate(player: ScenarioPlayer, name: String) = Engine.options(state, player.id).filterIsInstance<Input.Activate>().any { it.source == card(name) }

    // Gained: only the copy, which Alice controls, has it
    @Test
    fun aCopysGainedSplitSecondStopsResponses() = scenario(players = 3) {
        libraries()
        alice.battlefield(conclave)
        alice.hand(echo)
        bob.battlefield(pinger)
        lands(bob, "Island", 2)
        bob.hand(blaze, denial)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(blaze, target = "alice")
        assertTrue(canCast(bob, denial))
        alice.castsWithoutCosts(echo, target = blaze)
        resolve()
        if (pending is Decision.May) answer(Answer.YesNo(false))
        assertEquals(2, state.stack.size)
        while (state.priority.holder != bob.id) passPriority()
        assertFalse(canCast(bob, denial))
        assertFalse(canActivate(bob, pinger))
        playOut()
        expect { alice.life shouldBe 12 }
    }

    // Copied: the original is countered first, so only the copy is on the Stack
    @Test
    fun aCopiedSplitSecondStopsResponses() = scenario(players = 3) {
        libraries()
        bob.battlefield(pinger)
        lands(bob, "Island", 2)
        bob.hand(denial)
        alice.hand(verdict, echo)
        carol.hand(denial)
        alice.castsWithoutCosts(verdict, target = "bob")
        assertFalse(canActivate(bob, pinger))
        alice.castsWithoutCosts(echo, target = verdict)
        resolve()
        if (pending is Decision.May) answer(Answer.YesNo(false))
        val original = card(verdict, zone = Zone.Stack)
        drive { r -> r.record(arcanum.engine.change.Changes.move(r.state, listOf(original), Zone.Graveyard)); arcanum.engine.Progress.Done }
        assertEquals(1, state.stack.size)
        while (state.priority.holder != bob.id) passPriority()
        assertFalse(canCast(bob, denial))
        assertFalse(canActivate(bob, pinger))
    }

    // ---- 8. Absorb prevents N of all one source deals it at one time (CR 702.64b)

    private val sponge = Cards.invent("Sponge Sentinel C69", "{2}{W}", "Creature — Sponge", "Absorb 2 (If a source would deal damage to this creature, prevent 2 of that damage.)\n" +
        "All damage that would be dealt to you and other permanents you control is dealt to this creature instead.", "2/9")
    private val sweep = Cards.invent("Cinder Sweep C69", "{2}{R}", "Sorcery", "Cinder Sweep C69 deals 3 damage to each creature.")
    private val spatter = Cards.invent("Cinder Spatter C69", "{R}", "Sorcery", "Cinder Spatter C69 deals 1 damage to each creature.")

    // 3 and the Bear's 3, less 2; 1 and 1, less 2
    @Test
    fun absorbPreventsOnceOfDamageInTwoParts() = listOf(sweep to 4, spatter to 0).forEach { (spell, dealt) -> scenario {
        bob.battlefield(sponge, bear)
        alice.hand(spell)
        alice.castsWithoutCosts(spell)
        playOut()
        assertEquals(dealt, state.objOrThrow(card(sponge)).damage)
        expect { bob.battlefield has bear }
    } }

    // CR 702.64b: separately from each source
    @Test
    fun absorbAppliesToEachSource() = scenario {
        libraries()
        alice.battlefield(ogre, ox)
        bob.battlefield(sponge)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre, ox)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(sponge to ogre)
        advanceTo(TurnStep.EndOfCombat)
        // the Ogre's 4 less 2, and the unblocked Ox's 3, redirected from Bob, less 2
        assertEquals(3, state.objOrThrow(card(sponge)).damage)
    }

    // ---- 9. Suspending a card one of whose faces could be cast (CR 702.62a, c)

    private val colossus = Cards.inventFaces("Adventure",
        face("Patient Colossus C69", "{6}{G}", "Creature — Giant", "Suspend 4—{G} (Rather than cast this card from your hand, you may pay {G} and exile it with four time counters on it. " +
            "At the beginning of your upkeep, remove a time counter. When the last is removed, you may cast it without paying its mana cost. It has haste.)", "7/7", null, null),
        face("Sudden Growth C69", "{G}", "Instant — Adventure", "Target creature gets +2/+2 until end of turn.", null, null, null))
    private val sluggish = Cards.invent("Sluggish Colossus C69", "{6}{G}", "Creature — Giant", "Suspend 4—{G}", "7/7")
    private val hushbringer = Cards.invent("Stern Warden C69", "{2}{W}", "Enchantment", "You can't cast creature spells.")

    @Test
    fun aCardWithAnInstantAdventureIsSuspendedAtInstantSpeed() = scenario(players = 3) {
        libraries()
        lands(alice, "Forest", 1)
        alice.hand(colossus, sluggish)
        bob.battlefield(bear)
        turn(number = 2, active = bob, priority = alice)
        assertFalse(canActivate(alice, sluggish))
        assertTrue(canActivate(alice, colossus))
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(colossus) })
        playOut()
        expect { alice.exile has colossus }
    }

    // CR 702.62c: what prohibits it counts only when it prohibits every way
    @Test
    fun aProhibitionOfTheCreatureLeavesTheAdventure() = scenario {
        libraries()
        lands(alice, "Forest", 1)
        alice.hand(colossus, sluggish)
        alice.battlefield(hushbringer)
        assertFalse(canActivate(alice, sluggish))
        assertTrue(canActivate(alice, colossus))
    }

    // ---- 10. What the cost puts into the graveyard can be delved (CR 702.66a, 601.2h)

    private val archivist = Cards.invent("Archivist of Ash C69", "{2}{B}", "Creature — Spirit", "Spells you cast have delve.", "2/2")
    private val hurl = Cards.invent("Hurl the Fallen C69", "{1}{R}", "Instant", "As an additional cost to cast this spell, sacrifice a creature.\n" +
        "Hurl the Fallen C69 deals damage equal to the sacrificed creature's power to any target.")
    private val purge = Cards.invent("Purging Thought C69", "{1}{R}", "Instant", "As an additional cost to cast this spell, discard a card.\nPurging Thought C69 deals 3 damage to any target.")
    private val rest = Cards.invent("Silent Rest C69", "{1}{W}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")
    private val brood = Cards.invent("Call of the Brood C69", "{G}", "Sorcery", "Create a 2/2 green Bear creature token.")

    @Test
    fun theCreatureSacrificedForASpellIsDelvedForIt() = scenario(players = 3) {
        libraries()
        alice.battlefield(archivist, ogre, "Mountain")
        alice.hand(hurl)
        assertTrue(canCast(alice, hurl))
        alice.casts(hurl, target = "bob", choosing = listOf(ogre))
        assertEquals(null, pending)
        expect {
            alice.exile has ogre
            alice.graveyard.names shouldBe emptyList<String>()
        }
        playOut()
        expect { bob.life shouldBe 16 }
    }

    @Test
    fun theCardDiscardedForASpellIsDelvedForIt() = scenario {
        libraries()
        alice.battlefield(archivist, "Mountain")
        alice.hand(purge, bear)
        assertTrue(canCast(alice, purge))
        alice.casts(purge, target = "bob", choosing = listOf(bear))
        playOut()
        expect {
            alice.exile has bear
            bob.life shouldBe 17
        }
    }

    // CR 614.6: a card that never gets to the graveyard, and another player's, can't be
    @Test
    fun whatDoesntReachYourGraveyardIsntDelved() = scenario {
        libraries()
        alice.battlefield(archivist, ogre, "Mountain")
        bob.battlefield(rest)
        alice.hand(hurl)
        assertFalse(canCast(alice, hurl))
    }

    // CR 111.7: a token isn't a card
    @Test
    fun aSacrificedTokenIsntDelved() = scenario {
        libraries()
        alice.battlefield(archivist, "Mountain")
        alice.hand(brood, hurl)
        alice.castsWithoutCosts(brood)
        resolve()
        move(brood, Zone.Exile)
        // the Archivist's own card neither: the spell has no delve any more once it is sacrificed
        assertFalse(canCast(alice, hurl))
        alice.battlefield(ogre)
        assertTrue(canCast(alice, hurl))
    }

    // With mana enough it is only offered: the suggested payment takes none
    @Test
    fun delvingTheSacrificedCreatureIsOneOfTheOptions() = scenario {
        libraries()
        alice.battlefield(archivist, ogre, "Mountain", "Mountain")
        alice.hand(hurl)
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Cast>().first { it.card == card(hurl) })
        while (pending !is Decision.ManaPayment) when (val d = pending) {
            is Decision.ChooseObjects -> answer(Answer.Objects(listOf(card(ogre))))
            is Decision.Targets -> answer(Answer.Targets(listOf<TargetRef>(target("bob"))))
            else -> error("Unexpected $d")
        }
        val payment = decision<Decision.ManaPayment>()
        assertTrue(ManaUse.Special(ManaPaymentWay.ExileFromGraveyard, listOf(card(ogre))) in payment.options)
        assertTrue(payment.suggestion.none { it is ManaUse.Special })
        answer(Answer.ManaPayment(payment.suggestion))
        expect { alice.graveyard has ogre }
        assertEquals(setOf(Color.Red), view()[card(hurl)]!!.characteristics!!.colors.toSet())
    }
}
