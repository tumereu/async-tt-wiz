package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.state.GameStatus
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 22: countering (CR 701.6), tokens' own entering replacements (CR 701.7b), the order of choices in one
 * event (CR 616.1, 101.4), playing exiled lands (CR 701.18b) and sacrificing (CR 701.21a), played; each scenario fails before its fix unless its
 * comment says otherwise. The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes22ScenariosTest {
    private val p1p1: CounterKind = CounterKind.PowerToughness(1, 1)
    private val ox = Cards.invent("Meadow Ox C22", "{1}{W}", "Creature — Ox", "", "2/4")
    private val wolf = Cards.invent("Hill Wolf C22", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val fillers = Array(6) { "Island" }

    private fun Scenario.tokens() = state.battlefield.map { state.objOrThrow(it) }.filter { it.isToken }
    private fun Scenario.canActivate(player: ScenarioPlayer, name: String) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    // ---- 1. "Spells and abilities can't be countered." protects abilities (CR 701.6a, 101.2)

    private val chorus = Cards.invent("Unbroken Chorus C22", "{1}{R}", "Creature — Human Bard", "Spells and abilities can't be countered.", "2/2")
    private val slinger = Cards.invent("Ember Slinger C22", "{1}{R}", "Creature — Goblin", "{T}: This creature deals 1 damage to any target.", "1/1")
    private val sentry = Cards.invent("Glass Sentry C22", "{2}{U}", "Creature — Construct", "Ward {2}", "1/3")
    private val hush = Cards.invent("Quieting Word C22", "{U}", "Instant", "Counter target activated or triggered ability.")

    @Test
    fun wardDoesntCounterAnAbilityThatCantBeCountered() = scenario(players = 3) {
        alice.battlefield(slinger)
        carol.battlefield(chorus)
        bob.battlefield(sentry)
        alice.activates(slinger, target = sentry)
        playOut(may = false)
        assertEquals(1, state.objOrThrow(card(sentry)).damage)
    }

    @Test
    fun aSpellDoesntCounterAnAbilityThatCantBeCountered() = scenario {
        alice.battlefield(slinger, chorus)
        bob.battlefield("Island")
        bob.hand(hush)
        alice.activates(slinger, target = "bob")
        alice.passes()
        val ability = state.stack.last()
        bob.casts(hush)
        answer(Answer.Targets(listOf(TargetRef.Object(ability))))
        playOut()
        assertEquals(19, bob.life)
    }

    // already worked: without it, ward counters the ability
    @Test
    fun wardCountersAnUnprotectedAbility() = scenario {
        alice.battlefield(slinger)
        bob.battlefield(sentry)
        alice.activates(slinger, target = sentry)
        playOut(may = false)
        assertEquals(0, state.objOrThrow(card(sentry)).damage)
    }

    // ---- 2. A token's own replacements of its entering (CR 701.7b, 614.1c, 707.5)

    private val twin = Cards.invent("Mirror Kin C22", "{1}{U}", "Sorcery", "Create a token that's a copy of target creature you control.")
    private val gilded = Cards.invent("Gilded Mimic C22", "{2}", "Artifact Creature — Shapeshifter", """
        As this creature enters, choose a creature type.
        Each other creature you control of the chosen type enters with an additional +1/+1 counter on it.
    """, "2/1")
    private val traitor = Cards.invent("Turncoat Ogre C22", "{1}{R}", "Creature — Ogre", "This creature enters under the control of an opponent of your choice.", "3/3")
    private val muster = Cards.invent("Call the Watch C22", "{1}{W}", "Sorcery", "Create a 1/1 white Soldier creature token.")

    // already worked (CR fixes 03): the token has its own choice, which its replacement then reads
    @Test
    fun aTokenCopyChoosesItsOwnCreatureType() = scenario {
        alice.battlefield(gilded)
        alice.hand(twin, muster)
        alice.castsWithoutCosts(twin, target = gilded)
        resolve()
        answer(Answer.SubtypeChoice(Subtype("Soldier")))
        resolveAll()
        alice.castsWithoutCosts(muster)
        resolveAll()
        assertEquals(1, state.objOrThrow(tokens().last().id).counters(p1p1))
    }

    // CR 616.1b, 614.12a: the token's controller-to-be chooses the opponent it enters under the control of (3 players); they still own it (CR 111.2)
    @Test
    fun aTokenCopyEntersUnderAChosenOpponent() = scenario(players = 3) {
        carol.battlefield(traitor)
        alice.hand(Cards.invent("Borrowed Likeness C22", "{1}{U}", "Sorcery", "Create a token that's a copy of target creature."))
        alice.castsWithoutCosts("Borrowed Likeness C22", target = traitor)
        resolve()
        assertEquals(alice.id, decision<Decision.ChoosePlayer>().player)
        answer(Answer.Player(bob.id))
        resolveAll()
        val token = tokens().single()
        assertEquals(bob.id, view()[token.id]!!.controller)
        assertEquals(alice.id, token.owner)
    }

    // ---- 3. Continuous effects that will apply to the token (CR 701.7b, 614.12): already worked (CR fixes 41)

    private val standard = Cards.invent("Kindred Standard C22", "{2}{W}", "Enchantment", """
        As this enchantment enters, choose a creature type.
        Creatures you control are the chosen type in addition to their other types.
    """)

    @Test
    fun aTokenThatWillBeTheTypeGetsTheCounter() = scenario {
        alice.hand(standard, gilded, muster)
        alice.castsWithoutCosts(standard)
        resolve()
        answer(Answer.SubtypeChoice(Subtype("Elf")))
        alice.castsWithoutCosts(gilded)
        resolve()
        answer(Answer.SubtypeChoice(Subtype("Elf")))
        alice.castsWithoutCosts(muster)
        resolveAll()
        assertEquals(1, tokens().single().counters(p1p1))
    }

    // ---- 4. Spells countered together (CR 608.2f, 603.2c)

    private val refusal = Cards.invent("Total Refusal C22", "{3}{U}{U}", "Instant", "Counter all spells your opponents control and all abilities your opponents control. " +
        "Create a 1/1 blue Faerie creature token with flying for each spell and ability countered this way.")
    private val choir = Cards.invent("Grave Choir C22", "{2}{B}", "Enchantment", "Whenever one or more creature cards are put into graveyards from anywhere, draw a card.")

    @Test
    fun spellsCounteredTogetherGoToGraveyardsTogether() = scenario(players = 3) {
        alice.battlefield(choir)
        alice.library(*fillers)
        alice.hand(refusal)
        bob.hand(ox)
        carol.hand(wolf)
        bob.castsWithoutCosts(ox)
        carol.castsWithoutCosts(wolf)
        alice.castsWithoutCosts(refusal)
        resolveAll()
        expect {
            bob.graveyard has ox
            carol.graveyard has wolf
        }
        assertEquals(1, state.player(alice.id).hand.size)
        assertEquals(2, tokens().size)
    }

    // ---- 5. Choices about one event in turn order (CR 616.1, 101.4)

    private val mending = Cards.invent("Mending Graft C22", "{G}", "Instant", "Regenerate target creature.")
    private val veil = Cards.invent("Veil of Thorns C22", "{1}{G}", "Enchantment — Aura", "Enchant creature\nUmbra armor")
    private val reckoning = Cards.invent("Final Reckoning C22", "{2}{W}{W}", "Instant", "Destroy all creatures.")

    @Test
    fun replacementsOfOneEventAreChosenInTurnOrder() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        carol.battlefield(ox, veil)
        bob.battlefield(wolf, Cards.invent("Mantle of Moss C22", "{1}{G}", "Enchantment — Aura", "Enchant creature\nUmbra armor"))
        attach(veil, ox)
        attach("Mantle of Moss C22", wolf)
        alice.hand(mending, mending, reckoning)
        alice.castsWithoutCosts(mending, target = ox)
        resolveAll()
        alice.castsWithoutCosts(mending, target = wolf)
        resolveAll()
        alice.castsWithoutCosts(reckoning)
        resolve()
        val asked = mutableListOf(decision<Decision.ChooseReplacement>().player)
        answer(Answer.Replacement(decision<Decision.ChooseReplacement>().options.first().index))
        asked += decision<Decision.ChooseReplacement>().player
        answer(Answer.Replacement(decision<Decision.ChooseReplacement>().options.first().index))
        assertEquals(listOf(bob.id, carol.id), asked)
        expect {
            bob.battlefield has wolf
            carol.battlefield has ox
        }
    }

    // ---- 6. A player sacrifices only what they control (CR 701.21a, 118.3, 301.5d)

    private val torch = Cards.invent("Signal Torch C22", "{1}", "Artifact — Equipment", """
        Equipped creature has "{T}, Sacrifice Signal Torch C22: Signal Torch C22 deals 2 damage to any target."
        Equip {1}
    """)
    private val fury = Cards.invent("Borrowed Fury C22", "{2}{R}", "Sorcery", "Gain control of target creature until end of turn. Untap that creature. It gains haste until end of turn.")
    private val theft = Cards.invent("Quiet Theft C22", "{2}{U}", "Instant", "Gain control of target permanent.")
    private val vault = Cards.invent("Echo Vault C22", "{4}{U}", "Enchantment", """
        When this enchantment enters, exile the top five cards of your library.
        Whenever you play a card with the same name as one of the exiled cards, you may put one of those cards with that name into its owner's hand. Then if there are no cards exiled with this enchantment, sacrifice it. If you do, take an extra turn after this one.
    """)
    private val levy = Cards.invent("Spirit Levy C22", "{1}{W}", "Enchantment — Aura", """
        Enchant nonland permanent
        At the beginning of the upkeep of enchanted permanent's controller, that player sacrifices it unless they pay {X}, where X is its mana value.
    """)

    @Test
    fun anothersEquipmentCantBeSacrificedForACost() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(ox, torch)
        attach(torch, ox)
        bob.hand(fury)
        assertTrue(canActivate(alice, ox))
        bob.castsWithoutCosts(fury, target = ox)
        resolveAll()
        assertEquals(bob.id, view()[card(ox)]!!.controller)
        assertTrue(!canActivate(bob, ox))
    }

    @Test
    fun aPermanentAnotherPlayerTookIsntSacrificedAsItResolves() = scenario {
        alice.library("Island")
        alice.hand(vault, "Island")
        bob.hand(theft)
        alice.castsWithoutCosts(vault)
        resolveAll()
        alice.plays("Island")
        settle()
        bob.castsWithoutCosts(theft, target = vault)
        playOut("Island")
        expect { alice.hand.names shouldBe listOf("Island") }
        assertEquals(bob.id, view()[card(vault)]!!.controller)
        assertTrue(state.turn.extraTurns.isEmpty())
    }

    // CR 701.21a: "that player" is the one whose upkeep it was; Carol, who controls it by then, doesn't sacrifice it
    @Test
    fun thatPlayerDoesntSacrificeWhatAnotherTook() = scenario(players = 3) {
        bob.battlefield(ox)
        alice.battlefield(levy)
        attach(levy, ox)
        carol.hand(theft)
        turn(number = 2, active = bob, step = TurnStep.Upkeep)
        beginStep(TurnStep.Upkeep)
        carol.castsWithoutCosts(theft, target = ox)
        playOut(may = false)
        assertEquals(carol.id, view()[card(ox)]!!.controller)
    }

    // ---- 8. "Sacrifice a creature, an artifact, and a land.": each a permanent that can be sacrificed (CR 701.21a, 609.3)

    private val pact = Cards.invent("Hoarder's Pact C22", "{1}", "Enchantment", "You can't sacrifice Treasure tokens.")
    private val tithe = Cards.invent("Grim Tithe C22", "{1}{B}", "Sorcery", "Sacrifice a creature, an artifact, and a land.")
    private val treasure = Cards.invent("Glittering Find C22", "{R}", "Sorcery", "Create a Treasure token.")
    private val idol = Cards.invent("Clay Idol C22", "{1}", "Artifact", "")

    @Test
    fun aListOfSacrificesOffersOnlyWhatCanBeSacrificed() = scenario {
        alice.battlefield(pact, ox, idol, "Swamp")
        alice.hand(treasure, tithe)
        alice.castsWithoutCosts(treasure)
        resolveAll()
        alice.castsWithoutCosts(tithe)
        resolveAll()
        // the Treasure is picked wherever it is offered
        playOut(ox, "Treasure Token", idol, "Swamp")
        expect {
            alice.graveyard has ox
            alice.graveyard has idol
            alice.graveyard has "Swamp"
        }
        assertEquals(1, tokens().size)
    }

    // ---- 9. A Saga that can't be sacrificed stays (CR 704.5s, 715.4, 101.2)

    private val ward = Cards.invent("Chronicle Ward C22", "{1}{W}", "Enchantment", "You can't sacrifice Sagas.")
    private val chronicle = Cards.invent("The Short Tale C22", "{1}{W}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after I.)
        I — You gain 2 life.
    """)

    @Test
    fun aSagaThatCantBeSacrificedStays() = scenario {
        alice.battlefield(ward)
        alice.hand(chronicle)
        alice.castsWithoutCosts(chronicle)
        resolveAll()
        expect {
            alice.life shouldBe 22
            alice.battlefield has chronicle
        }
    }

    // already worked: without the Ward it is sacrificed
    @Test
    fun aSagaIsSacrificedAfterItsLastChapter() = scenario {
        alice.hand(chronicle)
        alice.castsWithoutCosts(chronicle)
        resolveAll()
        expect { alice.graveyard has chronicle }
    }

    // ---- Extra: a daybound card entering at night is judged as its back face (CR 614.12, 702.145b)

    private val prowler = Cards.inventFaces("Transform",
        face("Village Prowler C22", "{1}{G}", "Creature — Human Werewolf", "This creature enters with a +1/+1 counter on it.\nDaybound", "1/1", null, null),
        face("Moonlit Prowler C22", null, "Creature — Werewolf", "This creature enters with three +1/+1 counters on it.\nNightbound", "3/3", null, "G"))
    private val stillness = Cards.invent("Muffling Orb C22", "{2}", "Artifact", "Creatures lose all abilities.")

    private fun Scenario.night() = change(Change.GameStatusChanged(null, GameStatus.DayNight(night = true)))

    @Test
    fun atNightTheBackFacesEntersWithApplies() = scenario {
        alice.hand(prowler)
        night()
        alice.castsWithoutCosts(prowler)
        resolveAll()
        val o = state.objOrThrow(card(prowler))
        assertEquals(1 to 3, o.face to o.counters(p1p1))
    }

    // CR 614.12: without its abilities it won't have daybound on the battlefield: it enters front face up, without counters
    @Test
    fun atNightACreatureWithoutAbilitiesEntersFrontFaceUp() = scenario {
        bob.battlefield(stillness)
        alice.hand(prowler)
        night()
        alice.castsWithoutCosts(prowler)
        resolveAll()
        val o = state.objOrThrow(card(prowler))
        assertEquals(0 to 0, o.face to o.counters(p1p1))
    }
}
