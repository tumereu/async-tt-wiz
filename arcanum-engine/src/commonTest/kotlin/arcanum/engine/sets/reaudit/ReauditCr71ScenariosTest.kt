package arcanum.engine.sets.reaudit

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Designation
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.ManaUse
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.modes
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 71 (from an independent review), played: an evolve ability whose creature lost evolve (CR 702.100b, 113.7a), the halves of a fused split
 * spell (CR 702.102d), what one mode or half names and another reads (CR 608.2c, 700.2d), an outlast ability had through "has all activated abilities of" (CR
 * 702.107a), awakening a land the spell put into the graveyard (CR 702.113a, 400.7), two myriad tokens for one opponent (CR 702.116a, 508.4), a crew cost after the
 * mana abilities (CR 702.122a, 601.2h), an embalmed clone of a double-faced creature (CR 702.128a, 707.8a) and assist (CR 702.132a, 800.4f). The cards are
 * invented, with real cards' oracle wording.
 */
class ReauditCr71ScenariosTest {
    private val bear = Cards.invent("Ridge Bear C71", "{1}{G}", "Creature — Bear", "", "2/2")
    private val brute = Cards.invent("Hill Brute C71", "{2}{R}", "Creature — Giant", "", "3/3")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })
    private fun Scenario.entered(name: String) = state.battlefield.map { state.objOrThrow(it) }.single { nameOf(it) == name }
    private fun Scenario.types(id: arcanum.engine.state.ObjectId) = view()[id]!!.characteristics!!.types

    // ---- 1. A creature evolves though it lost evolve since (CR 702.100b, 113.7a)

    private val tide = Cards.invent("Broodmind Tide C71", "{2}{G}{U}", "Enchantment", "Creature tokens you control have evolve.")
    private val keeper = Cards.invent("Pattern Keeper C71", "{1}{U}", "Creature — Human Wizard", "Whenever a creature you control evolves, draw a card.", "1/4")
    private val whelps = Cards.invent("Call the Whelps C71", "{G}", "Sorcery", "Create a 1/1 green Saproling creature token.")
    private val unmake = Cards.invent("Unmake Charm C71", "{W}", "Instant", "Destroy target enchantment.")

    @Test
    fun aCreatureThatLostEvolveStillEvolves() = scenario(players = 3) {
        libraries()
        alice.battlefield(tide, keeper)
        alice.hand(whelps, brute)
        bob.hand(unmake)
        alice.castsWithoutCosts(whelps)
        playOut()
        alice.castsWithoutCosts(brute)
        resolve()
        assertEquals(1, state.stack.size)
        bob.castsWithoutCosts(unmake, target = tide)
        resolve()
        val hand = state.player(alice.id).hand.size
        playOut()
        assertEquals(1, entered("Saproling Token").counters(p1p1))
        assertEquals(hand + 1, state.player(alice.id).hand.size)
    }

    // ---- 2. Each half of a fused spell is followed whole (CR 702.102d, 601.2b, 700.2a)

    private val fuse = "Fuse (You may cast one or both halves of this card from your hand.)"
    private val gilded = Cards.inventFaces("Split",
        face("Gilded Rise C71", "{1}{W}", "Sorcery", "Ascend\nCreate a 1/1 white Soldier creature token.\n$fuse", null, null, null),
        face("Gilded Fall C71", "{2}{B}", "Sorcery", "Destroy target creature.\n$fuse", null, null, null),
    )
    private val sparkCounsel = Cards.inventFaces("Split",
        face("Sharp Spark C71", "{R}", "Instant", "Sharp Spark C71 deals 2 damage to any target.\n$fuse", null, null, null),
        face("Wry Counsel C71", "{1}{U}", "Instant", "Choose one —\n• Draw a card.\n• Return target creature to its owner's hand.\n$fuse", null, null, null),
    )
    private val twoCharms = Cards.inventFaces("Split",
        face("Dawn Charm C71", "{W}", "Instant", "Choose one —\n• You gain 3 life.\n• Destroy target creature.\n$fuse", null, null, null),
        face("Dusk Charm C71", "{B}", "Instant", "Choose one or both —\n• Destroy target creature.\n• Each opponent loses 1 life.\n$fuse", null, null, null),
    )
    private val sourcePlayer = Cards.invent("Torn Chooser C71", "{1}{R}", "Creature — Human", "Whenever you face a dilemma, you gain 1 life.", "1/1")

    @Test
    fun aKeywordsOwnInstructionsAreNotAHalf() = scenario(players = 3) {
        libraries()
        lands(alice, "Plains", 2); lands(alice, "Swamp", 8)
        alice.hand(gilded)
        carol.battlefield(bear)
        alice.casts(gilded, target = bear, way = CastWay(fused = true))
        playOut()
        expect { carol.graveyard.names shouldBe listOf(bear) }
        assertEquals(1, tokens("Soldier Token").size)
        // ten permanents as it resolves: the left half's ascend is followed too (CR 702.131a)
        assertTrue(Designation.CitysBlessing in state.player(alice.id).designations)
    }

    @Test
    fun theRightHalfsModeIsChosenAndFollowed() = scenario(players = 3) {
        libraries()
        lands(alice, "Mountain", 1); lands(alice, "Island", 2)
        alice.hand(sparkCounsel)
        carol.battlefield(bear)
        val life = state.player(bob.id).life
        alice.casts(sparkCounsel, targets = listOf("bob", bear), modes = listOf(1), way = CastWay(fused = true))
        playOut()
        assertEquals(life - 2, state.player(bob.id).life)
        expect { carol.hand.names shouldBe listOf(bear) }
    }

    // both halves modal, their slots of the same name; modes are chosen for each, in order
    @Test
    fun eachHalfHasModesOfItsOwn() = scenario(players = 3) {
        libraries()
        alice.battlefield("Plains", "Swamp")
        alice.hand(twoCharms)
        bob.battlefield(bear)
        carol.battlefield(brute)
        val life = players.map { state.player(it.id).life }
        alice.casts(twoCharms, way = CastWay(fused = true))
        assertEquals(2, decision<Decision.Modes>().options.size)
        assertEquals(1, decision<Decision.Modes>().max)
        modes(1)
        assertEquals(2, decision<Decision.Modes>().max)
        modes(0, 1)
        answer(Answer.Targets(listOf(target(bear))))
        answer(Answer.Targets(listOf(target(brute))))
        playOut()
        expect {
            bob.graveyard.names shouldBe listOf(bear)
            carol.graveyard.names shouldBe listOf(brute)
        }
        assertEquals(listOf(life[0], life[1] - 1, life[2] - 1), players.map { state.player(it.id).life })
    }

    // ---- 3. "If you don't" is about the same text (CR 608.2c, 700.2d, 702.102d)

    private val omen = "Look at the top card of your library. You may put it onto the battlefield if it's a creature card. If you don't, put it into your hand."
    private val omens = Cards.inventFaces("Split",
        face("First Omen C71", "{1}{G}", "Sorcery", "$omen\n$fuse", null, null, null),
        face("Second Omen C71", "{2}{G}", "Sorcery", "$omen\n$fuse", null, null, null),
    )
    private val twice = Cards.invent("Twofold Omen C71", "{2}{G}", "Sorcery",
        "Choose two. You may choose the same mode more than once.\n• $omen\n• You gain 2 life.")

    @Test
    fun theRightHalfDoesNotReadWhatTheLeftDid() = scenario {
        alice.library(bear, "Mountain", "Island", "Island")
        lands(alice, "Forest", 5)
        alice.hand(omens)
        alice.casts(omens, way = CastWay(fused = true))
        playOut()
        expect {
            alice.battlefield has bear
            alice.hand.names shouldBe listOf("Mountain")
        }
    }

    @Test
    fun aRepeatedModeDoesNotReadWhatItDidBefore() = scenario {
        alice.library(bear, "Mountain", "Island", "Island")
        lands(alice, "Forest", 3)
        alice.hand(twice)
        alice.casts(twice, modes = listOf(0, 0))
        playOut()
        expect {
            alice.battlefield has bear
            alice.hand.names shouldBe listOf("Mountain")
        }
    }

    // ---- 4. An outlast ability another card lent is an outlast ability (CR 702.107a)

    private val caller = Cards.invent("Warhost Caller C71", "{1}{W}", "Creature — Human Soldier",
        "Outlast {2}{W}\nWhenever you activate this creature's outlast ability, create a 1/1 white Warrior creature token.", "1/1")
    private val urn = Cards.invent("Soulglass Urn C71", "{2}", "Artifact",
        "{T}: Exile target creature card from a graveyard.\nCreatures you control with +1/+1 counters on them have all activated abilities of all creature cards exiled with this artifact.")
    private val sentry = Cards.invent("Dune Sentry C71", "{W}", "Creature — Human Soldier", "Outlast {W}", "1/1")

    @Test
    fun aBorrowedOutlastAbilityIsTheCreaturesOutlastAbility() = scenario {
        alice.battlefield(urn, "Plains")
        alice.battlefield(caller, counters = listOf(p1p1 to 1))
        alice.graveyard(sentry)
        alice.activates(urn, target = sentry)
        playOut()
        alice.activates(caller, ability = 1)
        playOut()
        assertEquals(2, state.objOrThrow(card(caller)).counters(p1p1))
        assertEquals(1, tokens("Warrior Token").size)
    }

    private val mentor = Cards.invent("Quick Mentor C71", "{1}{W}", "Creature — Human Soldier", "Equip abilities you activate cost {1} less to activate.", "2/2")
    private val blade = Cards.invent("Plain Blade C71", "{1}", "Artifact — Equipment", "As long as this artifact is on the battlefield, it has all activated abilities of all artifact cards in all graveyards.\nEquipped creature gets +1/+0.\nEquip {5}")
    private val spare = Cards.invent("Spare Blade C71", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {2}")

    // CR 702.6a, 601.2f: an equip ability had this way costs less as equip abilities do
    @Test
    fun aBorrowedEquipAbilityIsAnEquipAbility() = scenario {
        alice.battlefield(mentor, blade, "Plains")
        alice.graveyard(spare)
        alice.activates(blade, ability = 1, target = mentor)
        playOut()
        assertEquals(TargetRef.Object(card(mentor)), state.objOrThrow(card(blade)).attachedTo)
    }

    // ---- 5. A land the spell put into the graveyard isn't awakened (CR 702.113a, 109.2, 400.7)

    private val toll = Cards.invent("Toll of the Mire C71", "{2}{B}", "Sorcery", "Each player sacrifices a land of their choice.\nAwaken 3—{5}{B}")

    private fun Scenario.awakens(sacrificed: String) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Mountain", "Plains")
        bob.battlefield("Island"); carol.battlefield("Island")
        alice.hand(toll)
        alice.casts(toll, target = "Mountain", way = alternativeOf(toll, arcanum.api.Keyword.Awaken.Kind), paying = List(6) { "Swamp" })
        playOut(sacrificed, "Island")
    }

    @Test
    fun aSacrificedLandIsNotAwakened() = scenario(players = 3) {
        awakens("Mountain")
        expect { alice.graveyard has "Mountain" }
        assertEquals(setOf<CardType>(CardType.Land), types(card("Mountain")).toSet())
    }

    @Test
    fun aLandStillThereIsAwakened() = scenario(players = 3) {
        awakens("Plains")
        assertTrue(CardType.Creature in types(card("Mountain")))
        assertEquals(3, state.objOrThrow(card("Mountain")).counters(p1p1))
    }

    // ---- 6. Each myriad token attacks what its controller chooses (CR 702.116a, 508.4)

    private val shrine = Cards.invent("Twinning Shrine C71", "{3}{W}", "Enchantment",
        "If one or more tokens would be created under your control, twice that many of those tokens are created instead.")
    private val raider = Cards.invent("Manyfold Raider C71", "{3}{R}", "Creature — Human Warrior", "Myriad", "3/3")
    private val sage = Cards.invent("Sefa of the Dunes C71", "{2}{W}", "Legendary Planeswalker — Sefa", "[+1]: You gain 1 life.", loyalty = "3")

    @Test
    fun twoMyriadTokensForOneOpponentAttackDifferentThings() = scenario(players = 3) {
        libraries()
        alice.battlefield(shrine, raider)
        carol.battlefield(sage, counters = listOf(CounterKind.Loyalty to 3))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(raider, defender = "bob")
        allPass()
        answer(Answer.YesNo(true))
        val either = setOf(TargetRef.Player(carol.id), TargetRef.Object(card(sage)))
        assertEquals(either, decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(TargetRef.Object(card(sage)))))
        assertEquals(either, decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(TargetRef.Player(carol.id))))
        playOut()
        assertEquals(either, state.combat!!.attackers.filter { it.id != card(raider) }.map { it.target }.toSet())
    }

    // ---- 7. The crew cost is paid as the game is after the mana abilities (CR 702.122a, 601.2g, 601.2h, 118.3)

    private val statute = Cards.invent("Damping Statute C71", "{1}{W}", "Enchantment", "Activated abilities cost {2} more to activate unless they're mana abilities.")
    private val hauler = Cards.invent("Gravel Hauler C71", "{3}", "Artifact — Vehicle", "Crew 3", "5/5")
    private val captain = Cards.invent("Drill Captain C71", "{1}{W}", "Creature — Human Soldier", "Other creatures you control get +1/+1.", "1/1")
    private val furnace = Cards.invent("Bone Furnace C71", "{3}", "Artifact", "Sacrifice a creature: Add {C}{C}.")

    @Test
    fun crewIsNotPaidWithLessPowerThanItAsks() = scenario {
        bob.battlefield(statute)
        alice.battlefield(hauler, bear, captain, furnace, "Forest", "Forest")
        fun Scenario.origin(name: String) = view()[card(name)]!!.characteristics!!.abilities.first { it.ability is Ability.Activated }.origin
        perform(Input.Activate(alice.id, card(hauler), origin(hauler)))
        alice.chooses(bear)
        val sacrificing = ManaUse.Ability(card(furnace), origin(furnace), answers = listOf(Answer.Objects(listOf(card(captain)))))
        assertTrue("power" in assertFailsWith<IllegalArgumentException> { answer(Answer.ManaPayment(listOf(sacrificing))) }.message.orEmpty())
        assertFalse(state.objOrThrow(card(bear)).tapped)
        // the Forests leave it its power
        pays()
        playOut()
        assertTrue(CardType.Creature in types(card(hauler)))
    }

    // ---- 8. A clone token that enters as a copy has one face (CR 702.128a, 707.8a)

    private val recluse = Cards.inventFaces("Transform",
        face("Harbor Recluse C71", "{1}{U}", "Creature — Human", "{3}{U}: Transform this creature.", "1/2", null, null),
        face("Tidefang Horror C71", null, "Creature — Horror", "", "5/5", null, "U"),
    )
    private val vizier = Cards.invent("Vizier of Faces C71", "{2}{U}{U}", "Creature — Shapeshifter Cleric",
        "You may have this creature enter as a copy of any creature on the battlefield, except if this creature was embalmed, the token has no mana cost, it's white, and it's a Zombie in addition to its other types.\nEmbalm {3}{U}{U}", "0/0")

    @Test
    fun anEmbalmedCloneOfADoubleFacedCreatureDoesNotTransform() = scenario(players = 3) {
        lands(alice, "Island", 9)
        bob.battlefield(recluse)
        alice.graveyard(vizier)
        alice.activates(vizier)
        playOut(recluse)
        val token = state.battlefield.map { state.objOrThrow(it) }.single { it.controller == alice.id && CardType.Creature in types(it.id) }
        assertEquals("Harbor Recluse C71", view()[token.id]!!.characteristics!!.name)
        assertTrue(Subtype("Zombie") in view()[token.id]!!.characteristics!!.subtypes)
        val ability = view()[token.id]!!.characteristics!!.abilities.first { it.ability is Ability.Activated }
        perform(Input.Activate(alice.id, token.id, ability.origin))
        playOut()
        assertEquals("Harbor Recluse C71", view()[token.id]!!.characteristics!!.name)
        assertEquals(1, view()[token.id]!!.characteristics!!.power)
    }

    // ---- 9 and 10. Assist (CR 702.132a)

    private val ogre = Cards.invent("Causeway Ogre C71", "{4}{G}", "Creature — Ogre", "Assist (Another player can pay up to {4} of this spell's cost.)", "5/5")

    private fun Scenario.pays() = answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))

    // CR 800.4f: the part of a player who left isn't paid: the caster is asked for all of it
    @Test
    fun theCasterIsAskedForAllOfItWhenTheAssistingPlayerLeavesAfterPaying() = scenario(players = 3) {
        lands(alice, "Forest", 5)
        alice.hand(ogre)
        lands(bob, "Island", 3)
        alice.casts(ogre, option = "bob")
        bob.answers(Answer.Number(3))
        pays()
        assertEquals("{1}{G}", decision<Decision.ManaPayment>().cost.toString())
        perform(Input.Concede(bob.id))
        val rest = decision<Decision.ManaPayment>()
        assertEquals(alice.id to "{4}{G}", rest.player to rest.cost.toString())
        pays()
        playOut()
        expect { alice.battlefield has ogre }
    }

    // CR 118.3: what the assisting player can't pay can't be chosen
    @Test
    fun theAssistingPlayerChoosesOnlyWhatTheyCanPay() = scenario(players = 3) {
        lands(alice, "Forest", 3)
        alice.hand(ogre)
        lands(carol, "Island", 2)
        alice.casts(ogre, option = "carol")
        assertEquals(carol.id to 2, decision<Decision.ChooseNumber>().let { it.player to it.max })
        assertFailsWith<IllegalArgumentException> { carol.answers(Answer.Number(3)) }
        carol.answers(Answer.Number(2))
        pays()
        pays()
        playOut()
        expect { alice.battlefield has ogre }
    }
}
