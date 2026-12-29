package arcanum.engine.sets.reaudit3

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.casting.Costs
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.Share
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.review.yes
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.rtr.option
import arcanum.engine.sets.rtr.resolveAll
import arcanum.engine.state.TargetRef
import arcanum.engine.view.ObjectView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 3 batch 41 (push 2026-12-22): damage several sources deal at once to a shield (CR 615.7), what a permanent
 * is as it enters (614.12), coloured cost reductions (601.2f), alternative costs of abilities and of spells an effect casts (118.9, 702.103d, 702.185a,
 * 702.190a), an announced X against a prohibition (601.3a), the order of a token's replacement effects (616.1e), redirected combat damage (614.9) and
 * prototype with sneak (719.3), played; each scenario fails before its fix unless its comment says otherwise. The cards are invented, with real cards'
 * wordings.
 */
class Reaudit3CrFixes41ScenariosTest {
    private val brute = Cards.invent("Hillside Brute C41", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val boar = Cards.invent("Ridge Boar C41", "{2}{G}", "Creature — Boar", "", "3/3")
    private val titan = Cards.invent("Granite Titan C41", "{4}{R}", "Creature — Giant", "", "5/5")
    private val ruin = Cards.invent("Sudden Ruin C41", "{1}{B}", "Instant", "Destroy target creature.")
    private val plusOne = CounterKind.PowerToughness(1, 1)

    /** Passes priority and declares nothing until combat damage is dealt or a decision is open. */
    private fun Scenario.toCombatDamage() {
        var guard = 40
        while (pending == null && state.turn.step != TurnStep.CombatDamage && guard-- > 0) {
            if (state.priority.holder == null) declareNone() else passPriority()
        }
    }

    /** Passes priority until Alice holds it. */
    private fun Scenario.untilAlice() {
        var guard = 6
        while (state.priority.holder != alice.id && guard-- > 0) passPriority()
        assertEquals(alice.id, state.priority.holder, "Alice gets priority")
    }

    private fun Scenario.token(): ObjectView = view()[state.battlefield.single { state.objOrThrow(it).isToken }]!!

    private fun Scenario.toPay(): ManaCost = decision<Decision.ManaPayment>().cost

    // ---- 1. Shields hit by several sources at once (CR 615.7, 616.1f)

    private val moment = Cards.invent("Guarded Moment C41", "{W}", "Instant", "Prevent the next 3 damage that would be dealt to you this turn.")
    private val vigil = Cards.invent("Watchful Vigil C41", "{W}", "Instant", "Prevent the next 3 damage that would be dealt to you this turn.")
    private val respite = Cards.invent("Brief Respite C41", "{W}", "Instant", "Prevent the next 2 damage that would be dealt to you this turn.")
    private val veil = Cards.invent("Veil of Calm C41", "{W}", "Instant", "Prevent the next 3 damage that would be dealt to target creature this turn.")
    private val runes = Cards.invent("Hearth Runes C41", "{2}{W}", "Enchantment",
        "If a source an opponent controls would deal damage to you or a permanent you control, prevent 1 of that damage.")
    private val cutpurse = Cards.invent("Bold Cutpurse C41", "{2}{B}", "Creature — Human Rogue", "Whenever this creature deals combat damage to a player, draw a card.", "3/3")
    private val sentry = Cards.invent("Twin-Shield Sentry C41", "{2}{W}", "Creature — Human Soldier",
        "Protection from red\nThis creature can block an additional creature each combat.", "0/4")

    /** On Bob's turn his [attackers] all attack Alice, who casts these [shields]; then combat damage is dealt. */
    private fun Scenario.attackedBy(vararg attackers: String, shields: List<String>) {
        turn(2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(*attackers, defender = "alice")
        shields.forEach {
            untilAlice()
            alice.castsWithoutCosts(it)
            playOut()
        }
        toCombatDamage()
    }

    /** Every shield asked about prevents as much as it can of [first]'s damage, and the rest of the others' (CR 615.7). */
    private fun Scenario.shieldsPreventFirst(first: String) {
        while (pending is Decision.Divide) {
            val d = decision<Decision.Divide>()
            assertEquals(alice.id, d.player)
            var left = d.amount
            answer(Answer.Division(d.among.sortedBy { it != TargetRef.Object(card(first)) }.map { ref -> Share(ref, minOf(left, d.most(ref)).also { left -= it }) }))
        }
    }

    // CR 615.7, 616.1f: two shields of 3 against 3 and 3 dealt at once: whatever each prevents first, the other prevents the rest; nothing is asked
    @Test
    fun twoShieldsThatCoverAllTheDamagePreventIt() = scenario(players = 3) {
        bob.battlefield(brute, boar)
        alice.hand(moment, vigil)
        attackedBy(brute, boar, shields = listOf(moment, vigil))
        assertNull(pending)
        expect { alice.life shouldBe 20 }
    }

    // CR 615.7, 616.1f: 1 of each source's damage is prevented first; of the 2 and 2 left the shield prevents 3, however Alice divides it; CR 614.5:
    // the Runes don't apply again to what the shield leaves, also when they came after it
    @Test
    fun aShieldPreventsWhatOtherEffectsLeave() {
        for (first in listOf(brute, boar)) for (runesLast in listOf(false, true)) {
            scenario(players = 3) {
                if (runesLast) alice.hand(moment, runes) else {
                    alice.battlefield(runes)
                    alice.hand(moment)
                }
                bob.battlefield(brute, boar)
                attackedBy(brute, boar, shields = if (runesLast) listOf(moment, runes) else listOf(moment))
                assertTrue(pending is Decision.Divide)
                shieldsPreventFirst(first)
                assertNull(pending)
                expect { alice.life shouldBe 19 }
            }
        }
    }

    // CR 702.16e, 615.7: protection prevents the red Brute's damage, so the shield prevents the Boar's, and there is nothing to choose
    @Test
    fun aShieldIsNotUsedOnDamageProtectionPrevents() = scenario(players = 3) {
        alice.battlefield(sentry)
        alice.hand(veil)
        bob.battlefield(brute, boar)
        turn(2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(brute, boar, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(sentry to brute, sentry to boar)
        untilAlice()
        alice.castsWithoutCosts(veil, target = sentry)
        playOut()
        toCombatDamage()
        assertNull(pending)
        expect {
            alice.life shouldBe 20
            sentry.zone shouldBe Zone.Battlefield
            sentry.view.obj?.damage shouldBe 0
        }
    }

    // CR 615.7: shields of 3 and 2 against 3 and 3: 1 is dealt, by the Boar when Alice has all the Cutpurse's prevented: the Cutpurse deals none, so Bob draws nothing
    @Test
    fun damageBeyondTheShieldsIsDealtByTheSourceNotNamed() = scenario(players = 3) {
        bob.battlefield(cutpurse, boar)
        bob.library("Island")
        alice.hand(moment, respite)
        attackedBy(cutpurse, boar, shields = listOf(moment, respite))
        assertTrue(pending is Decision.Divide)
        shieldsPreventFirst(cutpurse)
        assertNull(pending)
        playOut()
        expect {
            alice.life shouldBe 19
            bob.hand.size shouldBe 0
        }
    }

    // CR 122.1c, 615.13 (found on the way): a shield counter's one prevention effect prevents all the damage dealt at once, not one source's
    @Test
    fun oneShieldCounterPreventsAllTheDamageDealtAtOnce() = scenario(players = 3) {
        alice.battlefield(titan, counters = listOf(CounterKind.Shield to 1))
        bob.battlefield(brute, boar)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(titan, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(brute to titan, boar to titan)
        var guard = 20
        while (state.turn.step != TurnStep.EndOfCombat && guard-- > 0) {
            if (pending is Decision.Divide) divideAsSuggested() else passPriority()
        }
        expect {
            titan.zone shouldBe Zone.Battlefield
            titan.counters(CounterKind.Shield) shouldBe 0
            titan.view.obj?.damage shouldBe 0
        }
    }

    // ---- 2. What a permanent is as it enters (CR 614.12, 611.2e)

    private val gate = Cards.invent("Sluggish Gate C41", "{2}{W}", "Enchantment", "Artifacts and creatures your opponents control enter tapped.")
    private val chill = Cards.invent("Creeping Chill C41", "{2}{W}", "Enchantment", "Creatures your opponents control enter tapped.")
    private val herald = Cards.invent("Hopeful Herald C41", "{2}{G}", "Creature — Elf Druid",
        "Each other creature you control enters with an additional +1/+1 counter on it.", "2/2")
    private val rhythm = Cards.invent("Rampant Rhythm C41", "{1}{R}{G}", "Enchantment",
        "Creatures you control have riot. (They enter with your choice of a +1/+1 counter or haste.)")
    private val lamb = Cards.invent("Lasting Lamb C41", "{1}{W}{W}", "Enchantment Creature — Sheep Glimmer",
        "When Lasting Lamb C41 dies, if it was a creature, return it to the battlefield under its owner's control. It's an enchantment. (It's not a creature.)", "2/1")
    private val rousing = Cards.invent("Elder's Rousing C41", "{X}{3}{W}", "Sorcery",
        "Return target artifact or non-Aura enchantment card from your graveyard to the battlefield with X additional +1/+1 counters on it. It's a 1/1 Spirit creature with flying in addition to its other types.")
    private val saber = Cards.invent("Plain Saber C41", "{2}", "Artifact — Equipment", "Equipped creature gets +1/+1.\nEquip {2}")
    private val godling = Cards.invent("Heliodra of the Dawn C41", "{3}{W}", "Legendary Enchantment Creature — God",
        "As long as your devotion to white is less than five, Heliodra isn't a creature.", "5/6")
    private val oath = Cards.invent("Dawn Oath C41", "{W}{W}{W}{W}", "Enchantment", "You have no maximum hand size.")
    private val impostorText = """
        As this creature enters, choose a creature type.
        This creature is the chosen type in addition to its other types.
        Each other creature you control of the chosen type enters with an additional +1/+1 counter on it.
    """.trimIndent()
    private val impostor = Cards.invent("Tin Impostor C41", "{2}", "Artifact Creature — Shapeshifter", impostorText, "2/1")
    private val understudy = Cards.invent("Brass Understudy C41", "{2}", "Artifact Creature — Shapeshifter", impostorText, "2/1")
    private val lineage = Cards.invent("Mutable Lineage C41", "{2}{U}", "Enchantment", """
        As this enchantment enters, choose a creature type.
        Creatures you control are the chosen type in addition to their other types. The same is true for creature spells you control and creature cards you own that aren't on the battlefield.
    """)
    private val watch = Cards.invent("Call the Watch C41", "{1}{W}", "Sorcery", "Create a 1/1 white Soldier creature token.")

    // CR 614.12, 611.2e: returned as an enchantment, it is neither an artifact nor a creature there, so it doesn't enter tapped
    @Test
    fun aCreatureReturnedAsAnEnchantmentIsNoCreatureEntering() = scenario(players = 3) {
        alice.battlefield(lamb)
        bob.battlefield(gate)
        bob.hand(ruin)
        bob.castsWithoutCosts(ruin, target = lamb)
        playOut()
        expect {
            lamb.zone shouldBe Zone.Battlefield
            lamb.types shouldBe listOf(CardType.Enchantment)
            lamb.tapped shouldBe false
        }
    }

    // CR 614.12, 611.2e, 702.136a: an Equipment returned as a Spirit creature enters as one: tapped by Bob's Chill, with the Herald's counter beside the
    // spell's, and with riot
    @Test
    fun anEquipmentReturnedAsACreatureIsOneEntering() = scenario(players = 3) {
        alice.battlefield(herald, rhythm)
        bob.battlefield(chill)
        alice.graveyard(saber)
        alice.hand(rousing)
        alice.castsWithoutCosts(rousing, target = saber, x = 1)
        playOut()
        option("+1/+1")
        playOut()
        expect {
            saber.zone shouldBe Zone.Battlefield
            saber.tapped shouldBe true
            saber.counters(plusOne) shouldBe 3
            saber.power shouldBe 4
        }
    }

    // CR 614.12: a God without the devotion is no creature as it enters, by its own static ability, so Bob's Chill doesn't tap it; with Alice's {W}{W}{W}{W}
    // and its own {W} it is one, and enters tapped (as before)
    @Test
    fun aGodIsACreatureEnteringOnlyWithTheDevotion() {
        listOf(false, true).forEach { devoted ->
            scenario(players = 3) {
                bob.battlefield(chill)
                if (devoted) alice.battlefield(oath)
                alice.hand(godling)
                alice.castsWithoutCosts(godling)
                playOut()
                expect {
                    (CardType.Creature in godling.types) shouldBe devoted
                    godling.tapped shouldBe devoted
                }
            }
        }
    }

    // CR 614.12, 616.1f: the type chosen as it enters makes it one of the first Impostor's Elves, so it enters with a counter
    @Test
    fun aTypeChosenAsItEntersCounts() = scenario(players = 3) {
        alice.hand(impostor, understudy)
        listOf(impostor, understudy).forEach {
            alice.castsWithoutCosts(it)
            playOut()
            alice.answers(Answer.SubtypeChoice(Subtype("Elf")))
            playOut()
        }
        expect {
            impostor.counters(plusOne) shouldBe 0
            understudy.counters(plusOne) shouldBe 1
        }
    }

    // CR 701.7b (also cr-22/3): a Soldier token that is an Elf too on Alice's battlefield enters as one, with the Impostor's counter
    @Test
    fun aTokenEntersAsWhatItWillBe() = scenario(players = 3) {
        alice.hand(lineage, impostor, watch)
        listOf(lineage, impostor).forEach {
            alice.castsWithoutCosts(it)
            playOut()
            alice.answers(Answer.SubtypeChoice(Subtype("Elf")))
            playOut()
        }
        alice.castsWithoutCosts(watch)
        playOut()
        assertEquals(1, token().obj!!.counters(plusOne))
    }

    // ---- 3. Reductions of coloured mana (CR 601.2b, 601.2f, 118.7, 118.13a)

    private val mimic = Cards.invent("Boundless Mimic C41", "{7}", "Legendary Creature — Shapeshifter", """
        Changeling (This card is every creature type.)
        As this creature enters, choose a creature type.
        Spells of the chosen type you cast cost {W}{U}{B}{R}{G} less to cast. This effect reduces only the amount of colored mana you pay.
        Other creatures you control of the chosen type get +1/+1.
    """, "6/6")
    private val prism = Cards.invent("Prism Elf C41", "{2/W}{2/U}{2/B}{2/R}{2/G}", "Creature — Elf", "", "5/5")
    private val dancer = Cards.invent("Tempest Dancer C41", "{U/R}{W/U}{W/U}", "Creature — Elf", "", "3/3")
    private val scout = Cards.invent("Meadow Scout C41", "{2}{W/U}", "Creature — Elf Scout", "", "2/2")
    private val anthem = Cards.invent("Hymn of Heroes C41", "{1}{W}", "Enchantment",
        "Legendary spells you cast cost {W}{B} less to cast. This effect reduces only the amount of colored mana you pay.")
    private val duke = Cards.invent("Duke of Dusk C41", "{W/B}{W/U}", "Legendary Creature — Human Noble", "", "2/2")

    private fun Scenario.mimicOfElves() {
        alice.hand(mimic)
        alice.castsWithoutCosts(mimic)
        playOut()
        alice.answers(Answer.SubtypeChoice(Subtype("Elf")))
    }

    // CR 601.2b, f, 107.4e: each {2/W}-like symbol is announced as its colour, which the effect takes off: {0}, cast without any mana
    @Test
    fun coloredReductionsTakeSymbolsAnnouncedAsTheirColor() = scenario {
        alice.hand(prism)
        mimicOfElves()
        alice.casts(prism)
        playOut()
        expect { prism.zone shouldBe Zone.Battlefield }
    }

    // CR 601.2f, 118.13a: {W} and {U} take the two {W/U}, {R} the {U/R}, whatever the order they are printed in
    @Test
    fun coloredReductionsTakeAsManySymbolsAsTheyCan() = scenario {
        alice.hand(dancer)
        mimicOfElves()
        alice.casts(dancer)
        playOut()
        expect { dancer.zone shouldBe Zone.Battlefield }
    }

    // CR 601.2f, 118.13a: {B} takes the {W/B}, {W} the {W/U}
    @Test
    fun aHybridSymbolGoesToTheReductionThatNeedsIt() = scenario {
        alice.battlefield(anthem)
        alice.hand(duke)
        alice.casts(duke)
        playOut()
        expect { duke.zone shouldBe Zone.Battlefield }
    }

    // CR 118.7b, c, as before: such an effect takes off no generic mana for the colours the cost lacks
    @Test
    fun coloredReductionsLeaveGenericMana() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(scout)
        mimicOfElves()
        alice.casts(scout)
        assertEquals(2, state.battlefield.count { state.objOrThrow(it).tapped })
        playOut()
        expect { scout.zone shouldBe Zone.Battlefield }
    }

    // CR 118.7, 118.13a: the same matching for ordinary reductions, which take generic mana for what finds no symbol
    @Test
    fun ordinaryReductionsMatchHybridSymbolsToo() {
        fun less(cost: String, reduction: String) = Costs.reduce(ManaCost.parse(cost)!!, ManaCost.parse(reduction)!!)
        assertEquals(ManaCost(emptyList()), less("{W/U}{W/B}", "{W}{U}"))
        assertEquals(ManaCost.parse("{1}"), less("{2}{W/U}{W/B}", "{W}{U}{R}"))
        assertEquals(ManaCost.parse("{1}{W/P}"), less("{2}{W/P}", "{W}"), "as before: generic mana before a Phyrexian symbol 2 life would pay")
    }

    // ---- 4. An ability activated for another cost than its own (CR 118.9, 602.2b)

    private val crown = Cards.invent("Grasping Crown C41", "{3}", "Legendary Artifact — Equipment", "Equip—Pay 1 life for each card in your hand.\nEquip {2}")
    private val smith = Cards.invent("Forgehall Smith C41", "{2}{R}{W}", "Creature — Dwarf Warrior",
        "You may pay {0} rather than pay the equip cost of the first equip ability you activate each turn.", "5/3")

    // CR 118.9, 602.2b: with 4 life and five cards in hand the first equip costs {0}; the second costs its own life, which she doesn't have
    @Test
    fun anAbilityIsActivatedForAnAlternativeCostWhenItsOwnCantBePaid() = scenario(players = 3) {
        alice.battlefield(crown, smith, boar)
        alice.hand("Island", "Island", "Island", "Island", "Island")
        alice.life = 4
        alice.activates(crown, ability = 0, target = boar)
        playOut()
        assertEquals(TargetRef.Object(card(boar)), state.objOrThrow(card(crown)).attachedTo)
        expect { alice.life shouldBe 4 }
        assertFailsWith<IllegalArgumentException> { alice.activates(crown, ability = 0, target = smith) }
    }

    // ---- 5. The alternative costs of a spell an effect casts (CR 601.2b, 702.185a, 702.190a, 702.103d)

    private val thief = Cards.invent("Street Thief C41", "{2}{R}", "Creature — Human Scout",
        "Whenever one or more Scouts, Pirates, and/or Rogues you control deal combat damage to a player, exile the top card of that player's library. You may cast it. If you don't, create a Treasure token.", "2/2")
    private val skimmer = Cards.invent("Rift Skimmer C41", "{3}{U}", "Creature — Drone",
        "Warp {U} (You may cast this card from your hand for its warp cost. Exile this creature at the beginning of the next end step, then you may cast it from exile on a later turn.)", "3/3")
    private val prowler = Cards.invent("Alley Prowler C41", "{3}{B}", "Creature — Human Ninja",
        "Sneak {B} (You may cast this spell for {B} if you also return an unblocked attacker you control to hand during the declare blockers step. It enters tapped and attacking.)", "3/3")
    private val glimpse = Cards.invent("Stray Glimpse C41", "{1}{R}", "Sorcery",
        "Exile the top card of your library. You may cast that card. If you don't, Stray Glimpse C41 deals 2 damage to each opponent.")
    private val nymph = Cards.invent("Dewdrop Nymph C41", "{1}{G}", "Enchantment Creature — Nymph", """
        Bestow {3}{G} (If you cast this card for its bestow cost, it's an Aura spell with enchant creature. It becomes a creature again if it's not attached.)
        Enchanted creature gets +2/+2.
    """, "2/2")
    private val hush = Cards.invent("Wild Hush C41", "{3}{U}", "Enchantment", "You can't cast creature spells.")
    private val reliquary = Cards.invent("Roving Reliquary C41", "{3}", "Artifact Creature — Construct", """
        Haste
        When this creature enters, exile the top card of your library.
        Whenever this creature attacks, you may cast a creature spell from among cards exiled with it.
    """, "3/3")
    private val courier = Cards.inventFaces("Adventure",
        face("Quick Courier C41", "{2}{R}", "Creature — Human Scout",
            "Dash {1}{R} (You may cast this spell for its dash cost. If you do, it gains haste, and it's returned from the battlefield to its owner's hand at the beginning of the next end step.)", "3/1", null, null),
        face("Urgent Errand C41", "{R}", "Sorcery — Adventure", "Destroy target artifact.", null, null, null))
    private val verdict = Cards.inventFaces("Split",
        face("Rusty Verdict C41", "{1}{R}", "Sorcery", "Destroy target artifact.", null, null, null),
        face("Grim Verdict C41", "{1}{B}", "Sorcery", "Destroy target creature.", null, null, null))

    /** Alice's Thief deals Bob combat damage and exiles [stolen] from the top of his library; she says she casts it. */
    private fun Scenario.steals(stolen: String) {
        alice.battlefield(thief, "Island", "Island", "Swamp", "Swamp")
        bob.library(stolen, "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(thief, defender = "bob")
        toCombatDamage()
        resolveAll()
        yes()
    }

    /** Alice, with four [land]s, exiles [top] from her library with her Glimpse, [first] done before, and says she casts it. */
    private fun Scenario.glimpses(top: String, land: String, first: Scenario.() -> Unit = {}) {
        alice.battlefield(land, land, land, land)
        alice.library(top, "Island")
        alice.hand(glimpse)
        first()
        alice.castsWithoutCosts(glimpse)
        resolveAll()
        yes()
    }

    // CR 702.185a: warp is for a card cast from its owner's hand: from exile only the mana cost can be paid, so nothing is asked
    @Test
    fun aCardCastFromExileByAnEffectHasNoWarpCost() = scenario(players = 3) {
        steals(skimmer)
        assertEquals(ManaCost.parse("{3}{U}"), toPay())
        playOut()
        expect { skimmer.controller shouldBe alice.id }
    }

    // CR 702.190a, 304.5: sneak is for when she could cast an instant in her declare blockers step: not while something resolves, nor after it
    @Test
    fun aCardCastByAnEffectHasNoSneakCost() = scenario(players = 3) {
        steals(prowler)
        assertEquals(ManaCost.parse("{3}{B}"), toPay())
        playOut()
        expect {
            prowler.controller shouldBe alice.id
            prowler.tapped shouldBe false
            thief.zone shouldBe Zone.Battlefield
        }
    }

    // CR 702.103d (found on the way): cast bestowed it is no creature spell, so it may be cast, and only so, when creature spells can't be
    @Test
    fun aProhibitedCreatureCardMayBeCastBestowedByAnEffect() = scenario(players = 3) {
        alice.battlefield(boar, hush)
        glimpses(nymph, "Forest")
        assertEquals(ManaCost.parse("{3}{G}"), toPay())
        playOut()
        expect {
            nymph.zone shouldBe Zone.Battlefield
            boar.power shouldBe 5
        }
    }

    // CR 702.103d (found on the way): and an effect that lets her cast a creature spell doesn't let her cast it bestowed
    @Test
    fun anEffectForCreatureSpellsAllowsNoBestowedAura() = scenario(players = 3) {
        alice.library(nymph, "Island")
        alice.hand(reliquary)
        alice.battlefield("Forest", "Forest", "Forest", "Forest")
        alice.castsWithoutCosts(reliquary)
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(reliquary, defender = "bob")
        resolveAll()
        alice.chooses(nymph)
        assertEquals(ManaCost.parse("{1}{G}"), toPay())
        playOut()
        expect { (CardType.Creature in nymph.types) shouldBe true }
    }

    // CR 601.2c, 734.1 (found on the way): bestowed it would have nothing to enchant: that is no choice, and she isn't left without the spell for it
    @Test
    fun aWayWithoutALegalTargetIsNotOffered() = scenario(players = 3) {
        glimpses(nymph, "Forest")
        assertEquals(ManaCost.parse("{1}{G}"), toPay())
        playOut()
        expect { nymph.power shouldBe 2 }
    }

    // CR 601.2c, 734.1 (found on the way): neither half has a target, so there is nothing to choose between: she doesn't cast it
    @Test
    fun withNoWayToCastItNoneIsAskedFor() = scenario(players = 3) {
        glimpses(verdict, "Swamp")
        assertNull(pending)
        expect {
            alice.exile has verdict
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 716.3a, 601.2c (found on the way): dash is the Courier's, not its Adventure's; with no artifact about, the Adventure is no choice at all
    @Test
    fun anAdventureHasNoAlternativeCostOfItsCreature() {
        scenario(players = 3) {
            bob.battlefield(saber)
            glimpses(courier, "Mountain")
            option("Urgent Errand C41")
            assertEquals(ManaCost.parse("{R}"), toPay())
            playOut()
            expect { saber.zone shouldBe Zone.Graveyard }
        }
        scenario(players = 3) {
            glimpses(courier, "Mountain")
            option("Dash")
            assertEquals(ManaCost.parse("{1}{R}"), toPay())
        }
    }

    // ---- 6. An announced X and what a rule prohibits (CR 601.2e, 601.3a, 202.3e)

    private val warden = Cards.invent("Number Warden C41", "{1}{W}{W}", "Creature — Human Cleric",
        "As this creature enters, choose a number.\nNoncreature spells with mana value equal to the chosen number can't be cast.", "2/2")
    private val burst = Cards.invent("Rolling Burst C41", "{X}{R}", "Sorcery", "Rolling Burst C41 deals X damage to any target.")
    private val rerun = Cards.invent("Second Burst C41", "{X}{R}", "Sorcery",
        "Second Burst C41 deals X damage to any target.\nFlashback {2}{R} (You may cast this card from your graveyard for its flashback cost. Then exile it.)")

    /** Bob casts his Warden from his hand and chooses [number]. */
    private fun Scenario.wardenChooses(number: Int) {
        bob.castsWithoutCosts(warden)
        playOut()
        bob.answers(Answer.Number(number))
        playOut()
    }

    /** Alice casts the Burst her Glimpse exiles, while Bob's Warden has [number] chosen. */
    private fun Scenario.burstUnderWarden(number: Int) {
        bob.hand(warden)
        glimpses(burst, "Mountain") { wardenChooses(number) }
    }

    // CR 601.2e, 202.3e: with 3 chosen, X = 2 makes a spell that can't be cast, which is refused; X = 1 doesn't
    @Test
    fun anXThatMakesTheSpellProhibitedIsRefused() = scenario(players = 3) {
        burstUnderWarden(3)
        decision<Decision.Announce>()
        assertFailsWith<IllegalArgumentException> { alice.answers(Answer.Number(2)) }
        alice.answers(Answer.Number(1))
        playOut("bob")
        expect { bob.life shouldBe 19 }
    }

    // CR 601.3a: with 1 chosen she may begin to cast it, as X = 2 takes it out of the prohibition; X = 0 doesn't
    @Test
    fun aSpellAnXTakesOutOfAProhibitionMayBeCastByAnEffect() = scenario(players = 3) {
        burstUnderWarden(1)
        decision<Decision.Announce>()
        assertFailsWith<IllegalArgumentException> { alice.answers(Answer.Number(0)) }
        alice.answers(Answer.Number(2))
        playOut("bob")
        expect { bob.life shouldBe 18 }
    }

    // CR 107.3b, 601.3a (found on the way): for a flashback cost without {X} its X is 0, so no X takes it out of the prohibition: its mana value is 1
    @Test
    fun aFlashbackCostWithoutXLeavesXAtZero() {
        listOf(1 to false, 3 to true).forEach { (number, castable) ->
            scenario(players = 3) {
                alice.battlefield("Mountain", "Mountain", "Mountain")
                alice.graveyard(rerun)
                bob.hand(warden)
                wardenChooses(number)
                assertEquals(castable, Engine.options(state, alice.id).any { it is Input.Cast && it.card == card(rerun) }, "with $number chosen")
            }
        }
    }

    // ---- 7. The order of a token's replacement effects (CR 616.1e, 616.1f, 701.7b)

    private val garden = Cards.invent("Hasty Garden C41", "{2}{G}", "Enchantment", "Lands you control enter untapped.")
    private val bog = Cards.invent("Slow Bog C41", null, "Land", "This land enters tapped.\n{T}: Add {B}.")
    private val sketch = Cards.invent("Portrait Study C41", "{2}{U}{U}", "Sorcery", "Create a token that's a copy of target artifact, creature, or land.")

    // CR 616.1e, f: the token's controller applies its own "enters tapped" and the Garden's "enter untapped" in the order she likes: the last one decides
    @Test
    fun theOrderOfATokensReplacementsIsItsControllersChoice() {
        listOf(true, false).forEach { gardenFirst ->
            scenario(players = 3) {
                alice.battlefield(garden, bog)
                alice.hand(sketch)
                alice.castsWithoutCosts(sketch, target = bog)
                playOut()
                val choice = decision<Decision.ChooseReplacement>()
                assertEquals(alice.id, choice.player)
                assertEquals(2, choice.options.size)
                alice.answers(Answer.Replacement(choice.options.first { (it.source == card(garden)) == gardenFirst }.index))
                playOut()
                assertEquals(gardenFirst, token().obj!!.tapped)
            }
        }
    }

    // CR 616.1f: effects that only add to how it enters are applied without asking (as before)
    @Test
    fun aTokensReplacementsThatOnlyAddAreNotAskedAbout() = scenario(players = 3) {
        alice.battlefield(herald)
        bob.battlefield(chill)
        alice.hand(sketch)
        alice.castsWithoutCosts(sketch, target = herald)
        playOut()
        assertNull(pending)
        assertTrue(token().obj!!.tapped)
        assertEquals(1, token().obj!!.counters(plusOne))
    }

    // ---- 8. Redirected combat damage (CR 614.9)

    private val asp = Cards.invent("Coil Asp C41", "{G}", "Creature — Snake",
        "Whenever this creature deals combat damage to a creature, destroy that creature at end of combat.", "1/1")
    private val feint = Cards.invent("Deflecting Feint C41", "{W}", "Instant",
        "The next 1 damage that would be dealt to target creature this turn is dealt to another target creature instead.")
    private val ascent = Cards.invent("Sheltered Ascent C41", "{1}{W}", "Instant",
        "Put a +1/+1 counter on target creature. It gains flying until end of turn. Prevent all combat damage that would be dealt to it this turn.")

    /** Bob's Asp attacks Alice, whose Boar blocks it; she moves the damage it would deal the Boar to Bob's Titan, on which Bob casts [answer]. */
    private fun Scenario.feintsTheAsp(answer: String? = null) {
        alice.battlefield(boar)
        alice.hand(feint)
        bob.battlefield(asp, titan)
        if (answer != null) bob.hand(answer)
        turn(2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(asp, defender = "alice")
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(boar to asp)
        untilAlice()
        alice.castsWithoutCosts(feint, targets = listOf(boar, titan))
        playOut()
        if (answer != null) {
            bob.castsWithoutCosts(answer, target = titan)
            playOut()
        }
        advanceTo(TurnStep.PostcombatMain)
    }

    // CR 614.9, 510.2: the Asp's combat damage, dealt to Bob's Titan instead of the Boar that blocks it, is still combat damage: the Titan is destroyed
    @Test
    fun redirectedCombatDamageIsStillCombatDamage() = scenario(players = 3) {
        feintsTheAsp()
        expect {
            titan.zone shouldBe Zone.Graveyard
            boar.zone shouldBe Zone.Battlefield
            boar.view.obj?.damage shouldBe 0
        }
    }

    // CR 614.9: so what prevents all combat damage to the Titan prevents it
    @Test
    fun combatDamagePreventionStopsRedirectedCombatDamage() = scenario(players = 3) {
        feintsTheAsp(answer = ascent)
        expect {
            titan.zone shouldBe Zone.Battlefield
            titan.view.obj?.damage shouldBe 0
        }
    }

    // ---- 9. A prototype card cast for its sneak cost (CR 719.3, 702.190a)

    private val academy = Cards.invent("Hidden Academy C41", "{2}{B}", "Enchantment — Class", """
        (Gain the next level as a sorcery to add its ability.)
        Whenever a creature you control leaves the battlefield, each opponent loses 1 life.
        {1}{B}: Level 2
        Creatures you control get +1/+0 and have menace.
        {B}: Level 3
        Creature cards in your graveyard have sneak {3}{B}.
        You may cast creature spells from your graveyard using their sneak abilities.
    """)
    private val hulk = Cards.invent("Clockwork Hulk C41", "{7}", "Artifact Creature — Construct", "Prototype {1}{B}{B} — 3/3", "6/6")

    // CR 719.3, 118.9a, 702.190a: its caster chooses whether to cast it prototyped, also for the sneak cost its graveyard gives it
    @Test
    fun aPrototypeCardIsCastPrototypedForItsSneakCost() = scenario {
        alice.battlefield(academy, boar, "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(hulk)
        repeat(2) { level ->
            alice.activates(academy, ability = level)
            resolveAll()
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(boar)
        allPass()
        if (state.priority.holder == null) bob.blocks()
        val sneak = view()[card(hulk)]!!.characteristics!!.abilities.first { inst ->
            (inst.ability as? arcanum.api.Ability.Static)?.mechanics?.any { it is Mechanic.AlternativeCost && it.keyword == Keyword.Sneak.Kind } == true
        }.origin
        alice.casts(hulk, way = CastWay(alternative = sneak, prototyped = true), choosing = listOf(boar))
        resolveAll()
        expect {
            boar.zone shouldBe Zone.Hand
            hulk.zone shouldBe Zone.Battlefield
            hulk.tapped shouldBe true
            hulk.toughness shouldBe 3
            hulk.colors shouldBe listOf(Color.Black)
        }
    }
}
