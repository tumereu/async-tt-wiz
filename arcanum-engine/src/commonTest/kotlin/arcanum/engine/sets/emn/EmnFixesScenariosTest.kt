package arcanum.engine.sets.emn

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * EMN fixes in play. A cost an opponent's spell or ability contains can't be paid by a sacrifice or discard it can't cause (CR 614.17b, 118.1): ward and a cost to
 * attack, beside the "unless" of [arcanum.engine.sets.znr.ZnrSweepScenariosTest]. Two tokens that differ in nothing but when they came to be are alike, whatever
 * abilities they have, so the order of one ability's triggers about them isn't asked (CR 603.3b), unless it reads what each attacks. A question nothing can be chosen
 * for ("up to 0 targets", "discard 0 cards") isn't asked (owner, 2026-12-24).
 */
class EmnFixesScenariosTest {
    private val squire = Cards.invent("Plain Squire F01", "{1}{W}", "Creature — Human Soldier", "", "2/2")

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }

    private val Scenario.tokens: List<ObjectId> get() = state.battlefield.filter { state.objOrThrow(it).token }

    // ---- 1. Costs an opponent's ability contains, under "can't cause you to"

    private val archivist = Cards.invent("Quiet Archivist F01", "{2}{U}", "Creature — Human Wizard",
        "Spells and abilities your opponents control can't cause you to discard cards or sacrifice permanents.", "2/3")
    private val thornelk = Cards.invent("Thorned Elk F01", "{1}{G}", "Creature — Elk", "Ward—Discard a card.", "4/4")
    private val sting = Cards.invent("Spite Sting F01", "{R}", "Instant", "Spite Sting F01 deals 1 damage to target creature.")
    private val idol = Cards.invent("Hungry Idol F01", "{1}{B}", "Creature — Horror",
        "At the beginning of your upkeep, sacrifice this creature unless you sacrifice another creature.", "3/3")
    private val reclaiming = Cards.invent("Ashen Reclaiming F01", "{2}{B}", "Enchantment",
        "Black creatures can't attack unless their controller sacrifices a land of their choice for each black creature they control that's attacking. " +
            "(This cost is paid as attackers are declared.)")
    private val knight = Cards.invent("Dusk Knight F01", "{1}{B}", "Creature — Human Knight", "", "2/2")

    // CR 702.21a, 118.1, 614.17b: ward's cost is its ability's instruction, so with a discard it can't cause it can't be paid: the spell is countered and the card
    // kept; without the Archivist the cost is Alice's to pay
    @Test
    fun anOpponentsWardCantBePaidWithADiscardItCantCause() = scenario(players = 3) {
        alice.battlefield(archivist, "Mountain")
        alice.hand(sting, squire)
        bob.battlefield(thornelk)
        alice.casts(sting, target = thornelk)
        resolveAll()
        assertNull(pending)
        expect {
            alice.hand has squire
            alice.graveyard has sting
            alice.graveyard.size shouldBe 1
        }
    }

    // CR 702.21a: the same ward with nothing to shield Alice's hand
    @Test
    fun anOpponentsWardIsPaidWithADiscard() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.hand(sting, squire)
        bob.battlefield(thornelk)
        alice.casts(sting, target = thornelk)
        resolveAll()
        may(true)
        resolveAll()
        expect { alice.graveyard has squire }
        assertEquals(1, view()[card(thornelk)]?.obj?.damage)
    }

    // CR 118.12a: a cost of one's own ability isn't one an opponent's causes: it can still be paid with a sacrifice
    @Test
    fun onesOwnUnlessIsStillPaid() = scenario {
        libraries()
        alice.battlefield(archivist, idol)
        advanceTo(TurnStep.Upkeep, turn = 3)
        resolveAll()
        may(true)
        resolveAll()
        expect {
            alice.battlefield has idol
            alice.graveyard has archivist
        }
    }

    // CR 508.1d, 508.1h, 118.1, 614.17b: the cost to attack is the instruction of the ability asking it, Bob's here: Alice can't sacrifice a land for it, so she can't
    // attack with her black creature
    @Test
    fun anOpponentsCostToAttackCantBePaidWithASacrificeItCantCause() = scenario(players = 3) {
        alice.battlefield(archivist, knight, "Swamp")
        bob.battlefield(reclaiming)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(knight) }
        expect { alice.battlefield has "Swamp" }
    }

    // CR 508.1h: asked by her own enchantment, the same cost is hers to pay
    @Test
    fun onesOwnCostToAttackIsStillPaid() = scenario(players = 3) {
        alice.battlefield(archivist, knight, reclaiming, "Swamp")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(knight)
        expect { alice.graveyard has "Swamp" }
        assertEquals(listOf(card(knight)), state.combat!!.attackers.map { it.id })
    }

    // ---- 2. Tokens nothing tells apart

    private val hatching = Cards.invent("Moth Hatching F01", "{1}{W}", "Sorcery", "Create two 1/1 white Insect creature tokens with flying.")
    private val muster = Cards.invent("Village Muster F01", "{1}{W}", "Sorcery", "Create two 1/1 white Human creature tokens.")
    private val vigil = Cards.invent("Moth Vigil F01", "{2}{W}", "Enchantment", "Whenever a creature you control dies, you gain life equal to its power.")
    private val nurse = Cards.invent("Moth Nurse F01", "{1}{G}", "Creature — Elf Druid",
        "Whenever another creature you control enters, put a +1/+1 counter on that creature.", "2/2")
    private val growth = Cards.invent("Moth Growth F01", "{G}", "Instant", "Put a +1/+1 counter on target creature.")
    private val purge = Cards.invent("Moth Purge F01", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")
    private val cavalcade = Cards.invent("Moth Cavalcade F01", "{1}{R}", "Enchantment",
        "Whenever a creature you control with power 1 or less attacks, this enchantment deals 1 damage to the player or planeswalker that creature is attacking.")

    // CR 603.3b: an ability has the timestamp of the object it is printed on (CR 613.7d), which tells nothing about the token: two that died together are alike,
    // and so are the triggers about them
    @Test
    fun triggersAboutTwoTokensWithAnAbilityThatDiedTogetherAreNotOrdered() = scenario {
        alice.battlefield(vigil)
        alice.hand(hatching, purge)
        alice.castsWithoutCosts(hatching)
        resolveAll()
        assertEquals(2, tokens.size)
        alice.castsWithoutCosts(purge)
        resolve()
        assertNull(pending)
        assertEquals(2, state.stack.size)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 603.3b: still on the battlefield they are alike too
    @Test
    fun triggersAboutTwoTokensWithAnAbilityThatEnteredTogetherAreNotOrdered() = scenario {
        alice.battlefield(nurse)
        alice.hand(hatching)
        alice.castsWithoutCosts(hatching)
        resolve()
        assertNull(pending)
        assertEquals(2, state.stack.size)
        resolveAll()
        tokens.forEach { assertEquals(1, state.objOrThrow(it).counters.sumOf { c -> c.count }) }
    }

    // CR 603.3b: with a +1/+1 counter on one of them the triggers differ in the life they give: ordered
    @Test
    fun triggersAboutTokensThatDifferAreOrdered() = scenario {
        alice.battlefield(vigil, "Forest")
        alice.hand(hatching, growth, purge)
        alice.castsWithoutCosts(hatching)
        resolveAll()
        perform(Input.Cast(alice.id, card(growth)))
        answer(Answer.Targets(listOf(TargetRef.Object(tokens.first()))))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolveAll()
        alice.castsWithoutCosts(purge)
        resolve()
        assertEquals(2, decision<Decision.OrderTriggers>().triggers.size)
    }

    /** Alice's two Human tokens, there since her last turn, attack [defenders] under her Cavalcade. */
    private fun Scenario.musterAttacks(vararg defenders: arcanum.engine.state.PlayerId) {
        libraries()
        alice.battlefield(cavalcade)
        alice.hand(muster)
        alice.castsWithoutCosts(muster)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        assertEquals(2, tokens.size)
        perform(Input.DeclareAttackers(alice.id, tokens.zip(defenders).map { (token, p) -> Attack(token, TargetRef.Player(p)) }))
    }

    // CR 603.3b: tokens alike that attack different players: "the player … that creature is attacking" differs, so the damage is ordered
    @Test
    fun triggersAboutTokensAttackingDifferentPlayersAreOrdered() = scenario(players = 3) {
        musterAttacks(bob.id, carol.id)
        assertEquals(2, decision<Decision.OrderTriggers>().triggers.size)
    }

    // CR 603.3b: attacking the same player they are alike
    @Test
    fun triggersAboutTokensAttackingTheSamePlayerAreNotOrdered() = scenario(players = 3) {
        musterAttacks(carol.id, carol.id)
        assertNull(pending)
        assertEquals(2, state.stack.size)
        resolveAll()
        expect { carol.life shouldBe 18 }
    }

    // ---- 3. Questions nothing can be chosen for (owner, 2026-12-24: skipped)

    private val gale = Cards.invent("Stilling Gale F01", "{X}{U}", "Instant", "Tap X target nonland permanents.")
    private val warden = Cards.invent("Lifting Warden F01", "{1}{U}", "Creature — Human Wizard", "{X}: X target creatures gain flying until end of turn.", "1/3")
    private val seer = Cards.invent("Counting Seer F01", "{1}{U}", "Creature — Human Wizard",
        "Whenever you scry, put a +1/+1 counter on each of up to X target creatures, where X is the number of cards looked at while scrying this way.", "1/3")
    private val glimpse = Cards.invent("Short Glimpse F01", "{U}", "Sorcery", "Scry 1.")
    private val scholar = Cards.invent("Lesson Scholar F01", "{1}{G}", "Creature — Human Scholar", """
        When this creature enters, choose up to X, where X is the number of Lesson cards in your graveyard —
        • You gain 3 life.
        • Put a +1/+1 counter on this creature.
    """.trimIndent(), "2/2")
    private val hush = Cards.invent("Quiet Hush F01", "{U}", "Instant", "Tap up to one target creature.")
    private val reflection = Cards.invent("Plain Reflection F01", "{U}{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    /** "X can't be greater than 0. You gain 3 life." ({X}{U} sorcery, written in the model: the parser reads such a limit only with blight.) */
    private val measured = Cards.define("Measured Study F01", CardDefinition(Layout.Normal, listOf(FaceDefinition(
        "Measured Study F01", ManaCost.parse("{X}{U}"), types = listOf(CardType.Sorcery),
        abilities = listOf(
            Ability.Static(listOf(Mechanic.XAtMost(Value.Fixed(0))), Affected.Objects(Objects.Self)),
            Ability.Spell(Instructions(steps = listOf(Step.Do(Effect.GainLife(Players.You, Value.Fixed(3)))))),
        ),
    ))))
    private val lesson = Cards.invent("Plain Lesson F01", "{W}", "Sorcery — Lesson", "You gain 1 life.")
    private val fury = Cards.invent("Rooted Fury F01", "{X}{R}", "Sorcery",
        "Rooted Fury F01 deals X damage to any target. Put up to X land cards from your hand and/or graveyard onto the battlefield tapped.")

    // CR 601.2c, 115.6: "X target permanents" with X = 0 has no target to choose: the next question is the payment
    @Test
    fun aSpellForZeroAsksForNoTargets() = scenario(players = 3) {
        alice.battlefield("Island")
        alice.hand(gale)
        bob.battlefield(squire)
        perform(Input.Cast(alice.id, card(gale)))
        answer(Answer.Number(0))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        assertEquals(1, state.stack.size)
        resolveAll()
        expect { alice.graveyard has gale }
    }

    // CR 602.2b: the same for an activated ability's targets; with X = 1 they are asked
    @Test
    fun anAbilityForZeroAsksForNoTargets() = scenario(players = 3) {
        alice.battlefield(warden, "Island")
        bob.battlefield(squire)
        alice.activates(warden, x = 0)
        assertNull(pending)
        assertEquals(1, state.stack.size)
        resolveAll()
        alice.activates(warden, x = 1)
        assertEquals(1, decision<Decision.Targets>().max)
    }

    // The same for a player asked every choice, also one with a single possible answer (Host.askEveryChoice): "X target creatures" with X = 0 leaves nothing to
    // choose, though a creature is there (CR 601.2c, 602.2b)
    @Test
    fun aPlayerAskedEveryChoiceIsAskedForNoTargetsForZeroEither() = scenario(players = 3) {
        alice.battlefield(warden, "Island")
        bob.battlefield(squire)
        change(assertNotNull(Host.askEveryChoice(state, alice.id, true)))
        alice.activates(warden, x = 0)
        assertNull(pending)
        assertEquals(1, state.stack.size)
    }

    // CR 603.3d, 701.22d: scrying with no library looks at no card: "up to X target creatures" has none to choose
    @Test
    fun aTriggerForZeroAsksForNoTargets() = scenario {
        alice.battlefield(seer)
        alice.hand(glimpse)
        alice.castsWithoutCosts(glimpse)
        resolveAll()
        assertNull(pending)
        assertEquals(0, state.objOrThrow(card(seer)).counters.sumOf { it.count })
    }

    // CR 700.2, 603.3c: no Lesson card, so no mode can be chosen and the ability is removed from the Stack
    @Test
    fun upToNoModesAsksForNone() = scenario {
        alice.hand(scholar)
        alice.castsWithoutCosts(scholar)
        resolve()
        assertNull(pending)
        assertEquals(0, state.stack.size)
    }

    // CR 700.2, 603.3c: with one Lesson card choosing none is a real choice: asked; with none chosen the ability is removed from the Stack
    @Test
    fun upToOneModeIsAskedAndNoneRemovesTheAbility() = scenario {
        alice.graveyard(lesson)
        alice.hand(scholar)
        alice.castsWithoutCosts(scholar)
        resolve()
        val d = decision<Decision.Modes>()
        assertEquals(0 to 1, d.min to d.max)
        answer(Answer.Modes(emptyList()))
        assertNull(pending)
        assertEquals(0, state.stack.size)
    }

    // CR 707.10c, 115.7d: a copy has as many targets as the spell it copies: of one with none there is no target to choose anew
    @Test
    fun aCopyOfASpellWithNoTargetsAsksForNoNewOnes() = scenario(players = 3) {
        alice.battlefield("Island")
        alice.hand(hush, reflection)
        bob.battlefield(squire)
        perform(Input.Cast(alice.id, card(hush)))
        answer(Answer.Targets(emptyList()))
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        alice.castsWithoutCosts(reflection, target = hush)
        resolve()
        assertNull(pending)
        assertEquals(2, state.stack.size)
    }

    // CR 107.3a: where X can't be greater than 0 it isn't asked
    @Test
    fun anXThatCanOnlyBeZeroIsNotAsked() = scenario {
        alice.battlefield("Island")
        alice.hand(measured)
        perform(Input.Cast(alice.id, card(measured)))
        assertIs<Decision.ManaPayment>(pending)
    }

    // I-D18, CR 609.3: "up to X land cards from your hand" with X = 0 is no choice whatever the hand holds: not asked even by a player who doesn't skip choices of
    // one answer, since the number is no secret; with X = 1 such a player is still asked, so the hand isn't told by the skipping
    @Test
    fun choosingUpToZeroHiddenCardsIsNotAsked() = scenario {
        alice.skipWhenNoChoice = false
        alice.hand(fury, fury, squire)
        alice.castsWithoutCosts(fury, target = "bob", x = 0)
        resolve()
        assertNull(pending)
        alice.castsWithoutCosts(fury, target = "bob", x = 1)
        resolve()
        assertIs<Decision.ChooseObjects>(pending)
    }
}
