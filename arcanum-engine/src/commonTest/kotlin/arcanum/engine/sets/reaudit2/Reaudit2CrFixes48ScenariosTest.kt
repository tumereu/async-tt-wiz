package arcanum.engine.sets.reaudit2

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.input.Input
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.option
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 48, played: a copy effect after one with a linked trigger (CR 707.9g), permanents and copies of spells
 * another player gained control of (608.3a, 110.2b, 112.2, 608.2h, 118.3, 700.13), a copy of a permanent spell becoming a token with what changed the copy
 * (614.12, 111.13), and what merged permanents with a token among them are (702.140f, 731.2d, 701.36a). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes48ScenariosTest {
    private val cub = Cards.invent("Grove Cub C48", "{1}{G}", "Creature — Bear", "", "2/2")
    private val brute = Cards.invent("Mossback Brute C48", "{3}{G}", "Creature — Beast", "", "3/3")
    private val sprouting = Cards.invent("Budding Hydra C48", "{2}{G}", "Creature — Hydra", "This creature enters with two +1/+1 counters on it.", "1/1")
    private val heist = Cards.invent("Spell Heist C48", "{U}{U}", "Instant", "Gain control of target spell.")
    private val twin = Cards.invent("Twin Echo C48", "{G}{U}", "Instant", "Copy target creature spell you control.")
    private val fork = Cards.invent("Forked Lash C48", "{U}{R}", "Instant", "Copy target instant or sorcery spell you control.")
    private val lash = Cards.invent("Spark Lash C48", "{R}", "Sorcery", "Spark Lash C48 deals 3 damage to each opponent.")

    /** The copy of a spell on the Stack. */
    private fun Scenario.copy(): ObjectId = state.stack.single { it is ObjectId.StackItem }

    /** [player] casts [name], a card in their hand they have the mana for, targeting [target] on the Stack. */
    private fun Scenario.castsAt(player: ScenarioPlayer, name: String, target: ObjectId) {
        while (state.priority.holder != player.id) passPriority()
        perform(Input.Cast(player.id, card(name)))
        answer(Answer.Targets(listOf(TargetRef.Object(target))))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
    }

    /** Carol casts [spell], and Alice gains control of it. */
    private fun Scenario.aliceTakes(spell: String) {
        carol.hand(spell)
        alice.hand(heist)
        carol.castsWithoutCosts(spell)
        alice.castsWithoutCosts(heist, target = spell)
        resolve()
        assertEquals(alice.id, view()[state.stack.single()]?.controller)
    }

    /** Carol copies her [spell] with [copier], and Alice gains control of the copy. */
    private fun Scenario.aliceTakesTheCopy(spell: String, copier: String) {
        carol.hand(spell, copier)
        alice.battlefield("Island", "Island")
        alice.hand(heist)
        carol.castsWithoutCosts(spell)
        carol.castsWithoutCosts(copier, target = spell)
        resolve()
        castsAt(alice, heist, copy())
        // first what triggered on her casting it
        while (state.stack.last() != card(heist)) resolve()
        resolve()
        assertEquals(alice.id, view()[copy()]?.controller)
    }

    // ---- 1. Another copy effect after one with a linked triggered ability

    private val usurper = Cards.invent("Usurper of the Guise C48", "{2}{U}{B}", "Legendary Creature — Spider Human Hero",
        "Mind Swap — You may have Usurper of the Guise C48 enter as a copy of any creature card in a graveyard, except his name is Usurper of the Guise C48 and he's a 4/4 Spider Human Hero in addition to his other types. When you do, exile that card.", "4/4")
    private val mimic = Cards.invent("Mirror Mimic C48", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val dragon = Cards.invent("Cinder Dragon C48", "{4}{R}{R}", "Creature — Dragon", "Flying", "5/5")

    // CR 707.9g: it goes on to enter as the Dragon: the ability linked to the first copy effect doesn't trigger
    @Test
    fun aLaterCopyEffectKeepsTheLinkedAbilityFromTriggering() = scenario(players = 3) {
        bob.graveyard(mimic)
        carol.battlefield(dragon)
        alice.hand(usurper)
        alice.castsWithoutCosts(usurper)
        resolve()
        alice.chooses(mimic)
        alice.chooses(dragon)
        playOut()
        val entered = state.battlefield.single { state.objOrThrow(it).owner == alice.id }
        assertEquals(dragon, view()[entered]?.characteristics?.name)
        expect { bob.graveyard has mimic }
    }

    // CR 603.11: without the second copy effect it triggers
    @Test
    fun theLinkedAbilityTriggersWhenNoOtherCopyEffectFollows() = scenario(players = 3) {
        bob.graveyard(mimic)
        carol.battlefield(dragon)
        alice.hand(usurper)
        alice.castsWithoutCosts(usurper)
        resolve()
        alice.chooses(mimic)
        answer(Answer.Objects(emptyList()))
        playOut()
        expect { bob.exile has mimic }
    }

    // CR 707.9g, 111.13: the token a copy of the spell becomes, the same way
    @Test
    fun aTokensLaterCopyEffectKeepsTheLinkedAbilityFromTriggering() {
        for (further in listOf(true, false)) scenario(players = 3) {
            bob.graveyard(mimic)
            carol.battlefield(dragon)
            alice.hand(usurper, twin)
            alice.castsWithoutCosts(usurper)
            alice.castsWithoutCosts(twin, target = usurper)
            resolve()
            resolve()
            alice.chooses(mimic)
            if (further) alice.chooses(dragon) else answer(Answer.Objects(emptyList()))
            while (pending is Decision.OrderTriggers) answer(Answer.Order(decision<Decision.OrderTriggers>().triggers.map { it.index }))
            if (state.stack.size > 1) resolve()
            expect { if (further) bob.graveyard has mimic else bob.exile has mimic }
        }
    }

    // ---- 2. A stolen spell's permanent was never its caster's

    private val dealer = Cards.invent("Crossroads Dealer C48", "{1}{B}", "Creature — Human Rogue",
        "Whenever an opponent gains control of a permanent from you, you create a Treasure token.", "1/1")

    // CR 608.3a, 110.2b: it enters under Alice's control: nobody gained control of a permanent
    @Test
    fun aStolenSpellsPermanentIsNotTakenFromItsCaster() = scenario(players = 3) {
        carol.battlefield(dealer)
        bob.battlefield(dealer)
        aliceTakes(brute)
        playOut()
        expect { brute.controller shouldBe alice.id }
        assertTrue(state.battlefield.none { state.objOrThrow(it).isToken })
        assertEquals(alice.id, state.objOrThrow(card(brute)).heldBy)
    }

    // CR 608.3f, 110.2b: nor for the token a stolen copy becomes
    @Test
    fun aStolenCopysTokenIsNotTakenFromItsFirstController() = scenario(players = 3) {
        carol.battlefield(dealer)
        aliceTakesTheCopy(brute, twin)
        playOut()
        assertEquals(listOf(alice.id), state.battlefield.map { state.objOrThrow(it) }.filter { it.isToken }.map { view()[it.id]!!.controller })
    }

    private val reclaim = Cards.invent("Rightful Claim C48", "{2}{U}", "Sorcery", "Gain control of target creature.")

    // CR 603.10d: taken from Alice afterwards, it is a permanent of hers
    @Test
    fun aStolenSpellsPermanentIsTakenFromTheThief() = scenario(players = 3) {
        alice.battlefield(dealer)
        carol.hand(reclaim)
        aliceTakes(brute)
        playOut()
        carol.castsWithoutCosts(reclaim, target = brute)
        playOut()
        assertEquals(listOf(alice.id), state.battlefield.map { state.objOrThrow(it) }.filter { it.isToken }.map { it.controller })
    }

    // ---- 3. Who it entered under, for triggers and for the turn's history

    private val tithe = Cards.invent("Bitter Tithe C48", "{1}{B}{B}", "Enchantment",
        "Whenever a creature an opponent controls enters, that player loses 2 life and you gain 2 life.")
    private val muster = Cards.invent("Evening Muster C48", "{2}{W}", "Enchantment",
        "At the beginning of each end step, if a creature entered the battlefield under your control this turn, draw a card.")
    private val grower = Cards.invent("Patient Grower C48", "{1}{G}", "Enchantment", "Whenever you put one or more +1/+1 counters on a creature, draw a card.")

    // CR 608.3a, 603.2: "that player" is Alice, whose creature it is as it enters
    @Test
    fun thatPlayerIsWhoeverTheStolenSpellEntersUnder() {
        for (copied in listOf(false, true)) scenario(players = 3) {
            bob.battlefield(tithe)
            if (copied) aliceTakesTheCopy(brute, twin) else aliceTakes(brute)
            resolve()
            playOut()
            assertEquals(listOf(18, if (copied) 24 else 22, if (copied) 18 else 20), listOf(alice.life, bob.life, carol.life))
        }
    }

    // CR 608.3a, 603.4: it entered under Alice's control this turn, not under Carol's
    @Test
    fun aStolenSpellEnteredUnderTheThiefsControlThisTurn() = scenario(players = 3) {
        alice.battlefield(muster)
        carol.battlefield(muster)
        listOf(alice, bob, carol).forEach { it.library(cub, cub, cub) }
        aliceTakes(brute)
        playOut()
        beginStep(TurnStep.End)
        playOut()
        assertEquals(1 to 0, alice.hand.size to carol.hand.size)
    }

    // CR 122.6a: the counters it enters with are put on it by the player it enters under
    @Test
    fun theThiefPutsTheCountersAStolenSpellEntersWith() = scenario(players = 3) {
        alice.battlefield(grower)
        carol.battlefield(grower)
        alice.library(cub)
        carol.library(cub)
        aliceTakes(sprouting)
        playOut()
        assertEquals(1 to 0, alice.hand.size to carol.hand.size)
    }

    // ---- 4. A stolen copy that has left the Stack

    private val rebuke = Cards.invent("Hushed Rebuke C48", "{U}{U}", "Instant", "Counter target spell. Its controller mills three cards.")

    // CR 112.2, 608.2h: Alice controlled the copy as it last existed
    @Test
    fun aCounteredStolenCopysControllerIsTheThief() = scenario(players = 3) {
        listOf(alice, bob, carol).forEach { it.library(cub, cub, cub, cub) }
        bob.battlefield("Island", "Island")
        bob.hand(rebuke)
        aliceTakesTheCopy(lash, fork)
        castsAt(bob, rebuke, copy())
        resolve()
        assertEquals(listOf(1, 0, 4), listOf(alice, bob, carol).map { p -> state.player(p.id).library.size - if (p == bob) 4 else 0 })
    }

    // ---- 5. A stolen spell exiled for a cost paid as something resolves

    private val eater = Cards.invent("Spell Eater C48", "{1}", "Creature — Construct",
        "Flash\nWhen this creature enters, you may exile an instant or sorcery spell you control. If you do, you gain 5 life.", "1/1")

    // CR 112.2, 118.3: the sorcery is a spell Alice controls, and no longer one Carol can pay with
    @Test
    fun aStolenSpellPaysTheThiefsCostOnResolution() {
        for (thief in listOf(true, false)) scenario(players = 3) {
            val payer = if (thief) alice else carol
            payer.hand(eater)
            aliceTakes(lash)
            payer.castsWithoutCosts(eater)
            resolve()
            resolve()
            if (pending is Decision.May) answer(Answer.YesNo(decision<Decision.May>().payable))
            if (pending is Decision.ChooseObjects) payer.chooses(lash)
            assertEquals(if (thief) 25 else 20, payer.life)
            expect { lash.zone shouldBe if (thief) Zone.Exile else Zone.Stack }
        }
    }

    // ---- 6. Crimes against a stolen copy's controller

    private val informant = Cards.invent("Alley Informant C48", "{1}{B}", "Creature — Human Rogue", "Whenever you commit a crime, draw a card.", "2/2")
    private val snuff = Cards.invent("Snuffed Word C48", "{U}{U}", "Instant", "Counter target spell.")

    // CR 700.13, 112.2: Carol targets a spell an opponent controls, though she made the copy; Alice targets her own
    @Test
    fun targetingAStolenCopyIsACrimeAgainstTheThief() {
        for (thief in listOf(false, true)) scenario(players = 3) {
            val player = if (thief) alice else carol
            player.battlefield(informant, "Island", "Island")
            player.library(cub, cub)
            player.hand(snuff)
            aliceTakesTheCopy(lash, fork)
            // gaining control of Carol's copy was a crime of Alice's
            val before = player.hand.size
            assertEquals(if (thief) 2 else 1, before)
            castsAt(player, snuff, copy())
            playOut()
            assertEquals(before - 1 + if (thief) 0 else 1, player.hand.size)
        }
    }

    // ---- 7. The token a changed copy becomes, as its entering is judged

    private val tide = Cards.invent("Chilling Tide C48", "{U}", "Enchantment", "Blue creatures enter tapped.")
    private val veil = Cards.invent("Painted Veil C48", "{U}", "Instant", "Target spell or permanent becomes the color of your choice until end of turn.")

    // CR 614.12, 111.13, 112.4: the effect that made the copy blue goes on applying to the token, which enters tapped
    @Test
    fun aRecoloredCopyEntersAsThatColor() {
        for (color in listOf(Color.Blue, Color.Red)) scenario(players = 3) {
            bob.battlefield(tide)
            alice.battlefield("Island")
            alice.hand(brute, twin, veil)
            alice.castsWithoutCosts(brute)
            alice.castsWithoutCosts(twin, target = brute)
            resolve()
            castsAt(alice, veil, copy())
            resolve()
            answer(Answer.ColorChoice(color))
            resolve()
            val token = state.battlefield.map { state.objOrThrow(it) }.single { it.isToken }
            assertEquals(setOf(color), view()[token.id]?.characteristics?.colors?.toSet())
            assertEquals(color == Color.Blue, token.tapped)
        }
    }

    private val bark = Cards.invent("Ironbark Hide C48", "{G}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val echo = Cards.invent("Lattice Echo C48", "{1}{U}", "Instant", "Copy target permanent spell you control.")
    private val ward = Cards.invent("Verdant Aversion C48", "{W}", "Instant", "Target creature gains protection from green until end of turn.")

    // CR 608.3f, 111.13, 702.16c: the blue copy of the green Aura spell has a legal target, so the token it becomes is attached to it
    @Test
    fun aRecoloredAuraCopyAttachesToWhatItTargeted() = scenario(players = 3) {
        alice.battlefield("Island", cub)
        alice.hand(bark, echo, veil, ward)
        alice.castsWithoutCosts(bark, target = cub)
        alice.castsWithoutCosts(echo, target = bark)
        resolve()
        castsAt(alice, veil, copy())
        resolve()
        answer(Answer.ColorChoice(Color.Blue))
        alice.castsWithoutCosts(ward, target = cub)
        resolve()
        resolve()
        val token = state.battlefield.map { state.objOrThrow(it) }.single { it.isToken }
        assertEquals(TargetRef.Object(card(cub)), token.attachedTo)
        expect { cub.power shouldBe 3 }
    }

    private val flinch = Cards.invent("Tinted Rebuke C48", "{U}{U}", "Instant", "Counter target spell. If it was blue, draw a card.")

    // CR 608.2h: a countered copy was blue as it last existed
    @Test
    fun aCounteredCopysLastColorIsRead() {
        for (color in listOf(Color.Blue, Color.Red)) scenario(players = 3) {
            alice.battlefield("Island", "Island", "Island")
            alice.library(cub)
            alice.hand(brute, twin, veil, flinch)
            alice.castsWithoutCosts(brute)
            alice.castsWithoutCosts(twin, target = brute)
            resolve()
            castsAt(alice, veil, copy())
            resolve()
            answer(Answer.ColorChoice(color))
            castsAt(alice, flinch, copy())
            resolve()
            assertEquals(if (color == Color.Blue) 1 else 0, alice.hand.size)
        }
    }

    // ---- 8. What a static ability gave a mutating copy

    private val canopy = Cards.invent("Lifebloom Canopy C48", "{2}{G}", "Enchantment", "Creature spells you control have lifelink.")
    private val leviathan = Cards.invent("Glowfin Leviathan C48", "{5}{U}{U}", "Creature — Fish Leviathan", "Mutate {3}{U}", "7/7")
    private val turtle = Cards.invent("Driftwood Turtle C48", "{1}{U}", "Creature — Turtle", "", "1/4")

    /** A copy of Alice's mutating Leviathan merges [where] with her Turtle; the Leviathan itself is still on the Stack. */
    private fun Scenario.copyMerges(where: String): ObjectId {
        alice.battlefield("Island", "Island", "Island", "Island", turtle)
        alice.hand(leviathan, twin)
        alice.casts(leviathan, way = alternativeOf(leviathan, Keyword.Mutate.Kind), target = turtle)
        alice.castsWithoutCosts(twin, target = leviathan)
        resolve()
        resolve()
        option(where)
        return card(turtle, zone = Zone.Battlefield)
    }

    // CR 702.140f, 400.7b, 611.3d: the lifelink the Canopy gave the copy stays with the creature it merges with
    @Test
    fun aMutatingCopyKeepsWhatAStaticAbilityGaveIt() {
        for (where in listOf(Mutate.ON_TOP, Mutate.UNDER)) scenario {
            alice.battlefield(canopy)
            val merged = copyMerges(where)
            assertTrue(view()[merged]!!.characteristics!!.hasKeyword(Keyword.Lifelink))
        }
    }

    // ---- 9, 10. A merged permanent is a token only if its topmost component is

    private val reaper = Cards.invent("Toll Reaper C48", "{2}{B}", "Creature — Horror",
        "When this creature enters, sacrifice another permanent. If it was a token, draw a card.", "3/3")
    private val chorus = Cards.invent("Verdant Chorus C48", "{G}", "Sorcery", "Populate.")
    private val seedling = Cards.invent("Sudden Sapling C48", "{G}", "Sorcery", "Create a 1/1 green Saproling creature token.")

    /** Alice's Leviathan card merges on top of a Saproling token. */
    private fun Scenario.cardOnToken(): ObjectId {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(seedling, leviathan)
        alice.castsWithoutCosts(seedling)
        resolve()
        val token = state.battlefield.single { state.objOrThrow(it).isToken }
        perform(Input.Cast(alice.id, card(leviathan), way = alternativeOf(leviathan, Keyword.Mutate.Kind)))
        answer(Answer.Targets(listOf(TargetRef.Object(token))))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolve()
        option(Mutate.ON_TOP)
        assertFalse(state.objOrThrow(token).isToken)
        return token
    }

    // CR 731.2d, 608.2h: sacrificed, it was a token or not as its topmost component said
    @Test
    fun whetherASacrificedMergedPermanentWasATokenIsItsTopmostComponents() {
        for (tokenOnTop in listOf(true, false)) scenario(players = 3) {
            alice.library(cub)
            alice.hand(reaper)
            val merged = if (tokenOnTop) copyMerges(Mutate.ON_TOP) else cardOnToken()
            alice.castsWithoutCosts(reaper)
            resolve()
            resolve()
            answer(Answer.Objects(listOf(merged)))
            assertEquals(if (tokenOnTop) 1 else 0, alice.hand.size)
        }
    }

    // CR 701.36a, 731.2d: with a token on top of a card there is one to populate; with a card on top of a token there is none
    @Test
    fun populateCopiesAMergedPermanentThatIsAToken() {
        for (tokenOnTop in listOf(true, false)) scenario(players = 3) {
            alice.hand(chorus)
            if (tokenOnTop) copyMerges(Mutate.ON_TOP) else cardOnToken()
            alice.castsWithoutCosts(chorus)
            resolve()
            val leviathans = state.battlefield.filter { view()[it]?.characteristics?.name == leviathan }
            assertEquals(if (tokenOnTop) 2 else 1, leviathans.size)
        }
    }
}
