package arcanum.engine.sets.reaudit2

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.option
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 50, played: payments and copied abilities (CR 607.2i, 702.157b, 702.175b), bloodthirst given to a creature
 * entering under another player (614.5), a cipher spell that ends the turn (725.1b), what spells "you cast" are given (707.10, 400.7b), a copied exhaust
 * ability (702.177b), the cards of merged permanents (713.8, 731.3) and what becomes unattached, and when (701.3d, 702.26b). The cards are invented, with
 * real cards' wordings.
 */
class Reaudit2CrFixes50ScenariosTest {
    private val cub = Cards.invent("Grove Cub C50", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hill Ogre C50", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val twin = Cards.invent("Twin Echo C50", "{G}{U}", "Instant", "Copy target creature spell you control.")
    private val slay = Cards.invent("Plain Slaying C50", "{1}{B}", "Instant", "Destroy target creature.")
    private val banish = Cards.invent("Plain Banishing C50", "{1}{W}", "Instant", "Exile target creature.")
    private val fade = Cards.invent("Fading Step C50", "{U}", "Instant", "Target creature phases out.")
    private val mislay = Cards.invent("Mislaid Tools C50", "{U}", "Instant", "Target artifact phases out.")

    private fun Scenario.named(name: String): List<ObjectId> = state.battlefield.filter { view()[it]?.characteristics?.name == name }
    private fun Scenario.libraries(count: Int = 10) = players.forEach { p -> p.library(*Array(count) { "Island" }) }

    // ---- 1. A copied ability and what was paid for the ability it replaced

    private val vole = Cards.invent("Mirror Vole C50", "{2}{U}", "Creature — Shapeshifter",
        "Offspring {2}\nYou may have this creature enter as a copy of any creature on the battlefield.", "1/1")
    private val mouse = Cards.invent("Tinshield Mouse C50", "{3}{G}", "Creature — Mouse", "Offspring {1}", "3/3")
    private val squadMimic = Cards.invent("Mirror Squadmate C50", "{2}{U}", "Creature — Shapeshifter",
        "Squad {1}\nYou may have this creature enter as a copy of any creature on the battlefield.", "1/1")
    private val squad = Cards.invent("Banner Squad C50", "{3}{W}", "Creature — Human Soldier", "Squad {2}", "2/2")

    // CR 607.2i, 607.5, 702.175b: the Mouse's offspring cost wasn't paid
    @Test
    fun aCopiedOffspringDoesntCountTheCopysOwnPayment() = scenario(players = 3) {
        alice.battlefield(*Array(5) { "Island" })
        bob.battlefield(mouse)
        alice.hand(vole)
        alice.casts(vole, kicked = 1)
        playOut(mouse)
        assertEquals(2, named(mouse).size)
        assertEquals(0, tokens(mouse).size)
    }

    // CR 702.175a: not entering as a copy it makes its token (already worked)
    @Test
    fun itsOwnOffspringStillCounts() = scenario {
        alice.battlefield(*Array(5) { "Island" })
        alice.hand(vole)
        alice.casts(vole, kicked = 1)
        playOut()
        assertEquals(1, tokens(vole).size)
    }

    // CR 607.2i, 702.157b
    @Test
    fun aCopiedSquadDoesntCountTheCopysOwnPayments() = scenario(players = 3) {
        alice.battlefield(*Array(6) { "Island" })
        bob.battlefield(squad)
        alice.hand(squadMimic)
        alice.casts(squadMimic, kicked = 2)
        playOut(squad)
        assertEquals(2, named(squad).size)
    }

    private val kickedMimic = Cards.invent("Mirror Kicker C50", "{2}{U}", "Creature — Shapeshifter",
        "Kicker {1}\nYou may have this creature enter as a copy of any creature on the battlefield.", "1/1")
    private val scholar = Cards.invent("Ruin Scholar C50", "{1}{U}", "Creature — Human Wizard", "Kicker {3}\nWhen this creature enters, if it was kicked, draw a card.", "2/1")
    private val baloth = Cards.invent("Thicket Grower C50", "{1}{G}", "Creature — Beast", "Kicker {4}\nIf this creature was kicked, it enters with two +1/+1 counters on it.", "3/3")

    // CR 607.2i, 702.33e: "if it was kicked" is about the kicker ability printed with it
    @Test
    fun aCopyWasntKickedByTheKickerItNoLongerHas() = scenario(players = 3) {
        libraries()
        alice.battlefield(*Array(8) { "Island" })
        bob.battlefield(scholar, baloth)
        alice.hand(kickedMimic)
        alice.casts(kickedMimic, kicked = 1)
        playOut(scholar)
        assertEquals(0, alice.hand.size)
    }

    // CR 607.2i, 614.1c: how it enters too
    @Test
    fun aCopyWasntKickedAsItEnters() = scenario(players = 3) {
        alice.battlefield(*Array(8) { "Island" })
        bob.battlefield(baloth)
        alice.hand(kickedMimic)
        alice.casts(kickedMimic, kicked = 1)
        playOut(baloth)
        assertEquals(listOf(3, 3), named(baloth).map { view()[it]!!.power })
    }

    // CR 607.2i, 707.10, 614.12: nor was the token a copy of the kicked spell becomes, entering as a copy itself
    @Test
    fun aSpellCopysTokenEnteringAsACopyWasntKickedEither() = scenario(players = 3) {
        libraries()
        alice.battlefield(*Array(8) { "Island" })
        bob.battlefield(scholar)
        alice.hand(kickedMimic, twin)
        alice.casts(kickedMimic, kicked = 1)
        alice.castsWithoutCosts(twin, target = kickedMimic)
        playOut(scholar, scholar)
        assertEquals(3, named(scholar).size)
        assertEquals(0, alice.hand.size)
    }

    // ---- 2. Bloodthirst given to a creature entering under another player's control

    private val choir = Cards.invent("Blood Choir C50", "{2}{R}", "Enchantment", "Creature spells you cast have bloodthirst 2.")
    private val turncoat = Cards.invent("Turncoat Brute C50", "{2}{B}", "Creature — Ogre", "This creature enters under the control of an opponent of your choice.", "3/3")
    private val jab = Cards.invent("Spark Jab C50", "{R}", "Instant", "Spark Jab C50 deals 1 damage to target player.")

    // CR 614.5, 614.12, 702.54a: once, for the player it enters under (Alice is Bob's opponent; Bob isn't his own)
    @Test
    fun aGivenBloodthirstAppliesOnce() = listOf("alice" to 5, "bob" to 3, "carol" to 5).forEach { (damaged, power) ->
        scenario(players = 3) {
            alice.battlefield(choir)
            alice.hand(jab, turncoat)
            alice.castsWithoutCosts(jab, target = damaged)
            resolve()
            alice.castsWithoutCosts(turncoat)
            resolve()
            answer(Answer.Player(bob.id))
            playOut()
            expect {
                turncoat.controller shouldBe bob.id
                turncoat.power shouldBe power
            }
        }
    }

    // ---- 3. A spell that ends the turn as it resolves

    private val stolen = Cards.invent("Stolen Hour C50", "{4}{U}{U}", "Sorcery", "End the turn.\nCipher")

    // CR 725.1b: it is exiled: its cipher ability, the instruction after, isn't followed
    @Test
    fun aCipherSpellThatEndsTheTurnIsntEncoded() = scenario(players = 3) {
        libraries()
        alice.battlefield(cub)
        alice.hand(stolen)
        alice.castsWithoutCosts(stolen)
        resolve()
        assertFalse(pending is Decision.May, "$pending")
        expect { alice.exile.names shouldBe listOf(stolen) }
        assertTrue(view()[card(cub)]!!.characteristics!!.abilities.isEmpty())
    }

    // ---- 4. What spells "you cast" are given

    private val valley = Cards.invent("Valley Choir C50", "{1}{W}", "Enchantment", "Creature spells you cast have offspring {2}.")
    private val heist = Cards.invent("Spell Heist C50", "{U}{U}", "Instant", "Gain control of target spell.")

    // CR 707.10, 707.2: the copy wasn't cast: only the Cub that was makes a token
    @Test
    fun aCopyOfASpellIsntGivenWhatSpellsYouCastHave() = scenario(players = 3) {
        alice.battlefield(valley, *Array(4) { "Forest" })
        alice.hand(cub, twin)
        alice.casts(cub, kicked = 1)
        alice.castsWithoutCosts(twin, target = cub)
        playOut()
        // the card, the copy's token and one 1/1
        assertEquals(listOf(1, 2, 2), named(cub).map { view()[it]!!.power!! }.sorted())
    }

    // CR 601.2i, 400.7b: Bob controls the spell Alice cast: it still has the offspring, and its token is his
    @Test
    fun aStolenSpellKeepsWhatItsCasterGaveIt() = scenario(players = 3) {
        alice.battlefield(valley, *Array(4) { "Forest" })
        alice.hand(cub)
        bob.hand(heist)
        alice.casts(cub, kicked = 1)
        bob.castsWithoutCosts(heist, target = cub)
        playOut()
        assertEquals(listOf(bob.id, bob.id), named(cub).map { view()[it]!!.controller })
    }

    private val shelter = Cards.invent("Sheltering Thicketry C50", "{G}", "Enchantment", "Creature spells you cast can't be countered.")
    private val denial = Cards.invent("Firm Denial C50", "{1}{U}", "Instant", "Counter target spell.")

    // CR 707.10
    @Test
    fun aCopyCanBeCountered() = scenario {
        alice.battlefield(shelter)
        alice.hand(cub, twin)
        bob.battlefield("Island", "Island", "Island", "Island")
        bob.hand(denial)
        alice.castsWithoutCosts(cub)
        alice.castsWithoutCosts(twin, target = cub)
        resolve()
        castsAt(bob, denial, state.stack.single { it is ObjectId.StackItem })
        playOut()
        assertEquals(1, named(cub).size)
    }

    // CR 101.2 (already worked)
    @Test
    fun aSpellCastCantBeCountered() = scenario {
        alice.battlefield(shelter)
        alice.hand(cub)
        bob.hand(denial)
        alice.castsWithoutCosts(cub)
        bob.castsWithoutCosts(denial, target = cub)
        playOut()
        assertEquals(1, named(cub).size)
    }

    /** [player] casts [name], a card in their hand they have the mana for, targeting [target] on the Stack. */
    private fun Scenario.castsAt(player: ScenarioPlayer, name: String, target: ObjectId) {
        while (state.priority.holder != player.id) passPriority()
        perform(Input.Cast(player.id, card(name)))
        answer(Answer.Targets(listOf(TargetRef.Object(target))))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
    }

    // ---- 5. A given ability that changes how the token a copy becomes enters

    private val banner = Cards.invent("Rowdy Banner C50", "{1}{R}{G}", "Enchantment", "Creature spells you control have riot.")

    // CR 614.12, 400.7b, 608.3f, 702.136a: the token enters with its controller's choice, as the card does
    @Test
    fun aCopysTokenEntersWithAGivenRiot() = scenario(players = 3) {
        alice.battlefield(banner)
        alice.hand(cub, twin)
        alice.castsWithoutCosts(cub)
        alice.castsWithoutCosts(twin, target = cub)
        playOut()
        // the copy resolves first: its token's choice, then the card's
        assertEquals(alice.id, (pending as? Decision.ChooseOption)?.player, "$pending")
        option("+1/+1")
        playOut()
        option("haste")
        playOut()
        val token = tokens(cub).single()
        val creature = named(cub).single { it != token }
        assertEquals(listOf(1, 0), listOf(token, creature).map { state.objOrThrow(it).counters(CounterKind.PowerToughness(1, 1)) })
        assertEquals(listOf(false, true), listOf(token, creature).map { view()[it]!!.characteristics!!.hasKeyword(Keyword.Haste) })
    }

    // ---- 6. A copy of an exhaust ability

    private val refueler = Cards.invent("Grove Refueler C50", "{3}{G}", "Creature — Elf",
        "During your turn, as long as you haven't activated an exhaust ability this turn, you may activate exhaust abilities as though they haven't been activated.", "3/3")
    private val noggle = Cards.invent("Pathfinder Noggle C50", "{2}{G}", "Creature — Noggle",
        "Haste\nExhaust — {G}, {T}: Add three mana of any one color. (Activate each exhaust ability only once.)", "2/2")
    private val reader = Cards.invent("Lane Reader C50", "{1}{U}", "Creature — Human", "Exhaust — {0}: Draw a card. (Activate each exhaust ability only once.)", "1/3")
    private val lens = Cards.invent("Echo Lens C50", "{U}", "Instant", "Copy target activated or triggered ability. You may choose new targets for the copy.")
    private val burst = Cards.invent("Sudden Burst C50", "{2}{R}", "Instant", "Draw two cards.")

    // CR 702.177b, 707.10: copying Bob's exhaust ability Alice activated none
    @Test
    fun aCopiedExhaustAbilityWasntActivated() = scenario(players = 3) {
        libraries()
        alice.battlefield(refueler, noggle, "Forest")
        bob.battlefield(reader)
        alice.hand(lens, burst)
        alice.activates(noggle, color = Color.Red)
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        passPriority()
        bob.activates(reader)
        while (state.priority.holder != alice.id) passPriority()
        val ability = state.stack.single()
        fun canCast() = Engine.options(state, alice.id).any { it is Input.Cast && it.card == card(burst) }
        assertTrue(canCast(), "before the copy")
        drive { r ->
            r.record(arcanum.engine.change.Change.StackItemAdded(state.stackItems.getValue(ability).copy(id = ObjectId.StackItem("copy:c50"), controller = alice.id, copyOf = ability),
                state.stack.size, listOf(arcanum.engine.change.Meaning.Copied)))
            arcanum.engine.Progress.Done
        }
        assertEquals(alice.id, state.priority.holder)
        assertTrue(canCast())
        alice.casts(burst)
        assertTrue(state.objOrThrow(card(noggle)).tapped)
    }

    // ---- 7, 8. The cards of a merged permanent exiled

    private val stalker = Cards.invent("Voidwalk Stalker C50", "{B}{B}", "Creature — Rogue", "If a card would be put into an opponent's graveyard from anywhere, instead exile it with a void counter on it.", "3/2")
    private val mauler = Cards.invent("Mossback Mauler C50", "{3}{G}", "Creature — Beast", "Mutate {G}", "4/4")
    private val summon = Cards.invent("Wisp Calling C50", "{W}", "Sorcery", "Create a 1/1 white Spirit creature token.")
    private val reckoner = Cards.invent("Dawn Reckoner C50", "{1}{W}{B}", "Legendary Creature — God",
        "Whenever one or more cards are put into exile from graveyards and/or the battlefield during your turn, you draw a card and lose 1 life.", "4/4")
    private val leyline = Cards.invent("Hollow Leyline C50", "{2}{B}{B}", "Enchantment", "If a card would be put into an opponent's graveyard from anywhere, exile it instead.")
    private val void = CounterKind.Named("void")

    /** [player]'s Mauler, cast for its mutate cost, merges with their [target], [where]. */
    private fun Scenario.merges(player: ScenarioPlayer, target: String, where: String) {
        player.casts(mauler, way = alternativeOf(mauler, Keyword.Mutate.Kind), target = target)
        allPass()
        option(where)
    }

    private fun Scenario.spiritOverMauler() {
        turn(1, active = bob)
        bob.battlefield("Forest")
        bob.hand(summon, mauler)
        bob.castsWithoutCosts(summon)
        playOut()
        merges(bob, "Spirit Token", Mutate.UNDER)
        assertTrue(state.objOrThrow(card(mauler)).isToken)
    }

    // CR 731.3d, 713.8d: each card has the void counter
    @Test
    fun eachCardOfAMergedPermanentIsExiledWithTheCounter() = listOf(Mutate.ON_TOP, Mutate.UNDER).forEach { where ->
        scenario(players = 3) {
            alice.battlefield("Forest", cub)
            alice.hand(mauler)
            bob.battlefield(stalker)
            bob.hand(slay)
            merges(alice, cub, where)
            bob.castsWithoutCosts(slay, target = if (where == Mutate.ON_TOP) mauler else cub)
            playOut()
            assertEquals(listOf(1, 1), listOf(cub, mauler).map { state.objOrThrow(card(it, zone = Zone.Exile)).counters(void) })
        }
    }

    // CR 731.3, 713.8e: the card under a token is put into exile from the battlefield
    @Test
    fun aCardUnderATokenIsPutIntoExileFromTheBattlefield() = listOf(false, true).forEach { destroyed ->
        scenario(players = 3) {
            libraries()
            alice.battlefield(reckoner)
            if (destroyed) alice.battlefield(leyline)
            alice.hand(banish, slay)
            spiritOverMauler()
            // after Bob's turn 1 and Carol's
            advanceTo(TurnStep.PrecombatMain, turn = 3)
            assertEquals(alice.id, state.turn.active)
            alice.castsWithoutCosts(if (destroyed) slay else banish, target = "Spirit Token")
            playOut()
            assertEquals(19, alice.life)
            expect { bob.exile has mauler }
        }
    }

    private val vanishing = Cards.invent("Vanishing Horizon C50", "{3}{W}{W}", "Sorcery", "Exile all creatures.")

    // CR 603.10a: the Reckoner exiled together with them sees them go; CR 603.2c: once
    @Test
    fun aWatcherExiledTogetherSeesTheCardUnderAToken() = scenario(players = 3) {
        libraries()
        alice.battlefield(reckoner)
        alice.hand(vanishing)
        spiritOverMauler()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(alice.id, state.turn.active)
        alice.castsWithoutCosts(vanishing)
        playOut()
        assertEquals(19, alice.life)
    }

    // CR 603.2: a token of one component is no card (already worked)
    @Test
    fun aTokenExiledIsNoCard() = scenario(players = 3) {
        libraries()
        alice.battlefield(reckoner)
        alice.hand(summon, banish)
        alice.castsWithoutCosts(summon)
        playOut()
        alice.castsWithoutCosts(banish, target = "Spirit Token")
        playOut()
        assertEquals(20, alice.life)
    }

    // ---- 9. Becoming unattached as the permanent leaves

    private val blessing = Cards.invent("Quiet Blessing C50", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val mourner = Cards.invent("Ribbon Mourner C50", "{1}{W}", "Creature — Human Cleric", "Whenever an Aura becomes unattached from a creature, you gain 1 life.", "1/3")
    private val level = Cards.invent("Level the Field C50", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")
    private val blade = Cards.invent("Gearbound Blade C50", "{2}", "Artifact — Equipment",
        "Equipped creature gets +2/+0.\nWhenever this Equipment becomes unattached from a permanent, you gain 1 life.\nEquip {2}")
    private val smith = Cards.invent("Mudbank Groom C50", "{1}{W}", "Creature — Human", "Whenever an Equipment becomes unattached from a creature, you gain 1 life.", "1/1")

    // CR 701.3d, 603.10c: the Mourner leaves with the enchanted creature: it saw the Aura become unattached
    @Test
    fun aWatcherThatLeavesWithTheHostSeesTheAuraBecomeUnattached() = scenario(players = 3) {
        alice.battlefield(mourner, blessing)
        bob.battlefield(cub)
        carol.battlefield(smith)
        carol.battlefield(blade)
        attach(blessing, cub)
        attach(blade, cub)
        carol.hand(level)
        turn(3, active = carol)
        carol.castsWithoutCosts(level)
        playOut()
        expect {
            alice.graveyard has blessing
            alice.life shouldBe 21
            // the Groom's and the Blade's own
            carol.life shouldBe 22
        }
    }

    private val rally = Cards.invent("Ribbon Exchange C50", "{2}{W}{B}", "Sorcery",
        "Destroy target creature. Then return target creature card from your graveyard to the battlefield.")

    // CR 701.3d, 603.10c: a Mourner that wasn't there as the creature left didn't see it
    @Test
    fun aWatcherThatCameLaterDoesntSeeIt() = scenario(players = 3) {
        alice.graveyard(mourner)
        alice.battlefield(blessing)
        bob.battlefield(cub)
        attach(blessing, cub)
        alice.hand(rally)
        alice.castsWithoutCosts(rally, targets = listOf(cub, mourner))
        playOut()
        expect {
            alice.battlefield has mourner
            alice.graveyard has blessing
            alice.life shouldBe 20
        }
    }

    // CR 701.3d: once for one that stays and watches
    @Test
    fun aWatcherThatStaysSeesItOnce() = scenario(players = 3) {
        alice.battlefield(mourner, blessing, smith, blade)
        bob.battlefield(cub)
        attach(blessing, cub)
        attach(blade, cub)
        carol.hand(slay)
        carol.castsWithoutCosts(slay, target = cub)
        playOut()
        expect {
            alice.life shouldBe 23
            alice.battlefield has blade
        }
        assertNull(state.objOrThrow(card(blade)).attachedTo)
    }

    // ---- 10. Attached to a phased-out permanent

    // CR 702.26b, i, 301.5c, 704.5n: the Blade phases in while the Ogre is phased out: it becomes unattached, and stays so
    @Test
    fun anEquipmentPhasingInOnAPhasedOutCreatureBecomesUnattached() = scenario(players = 3) {
        libraries()
        alice.battlefield(blade)
        bob.battlefield(ogre)
        attach(blade, ogre)
        carol.hand(mislay, fade)
        carol.castsWithoutCosts(mislay, target = blade)
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(carol.id, state.turn.active)
        carol.castsWithoutCosts(fade, target = ogre)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 4)
        playOut()
        assertFalse(state.objOrThrow(card(blade)).phasedOut)
        assertTrue(state.objOrThrow(card(ogre)).phasedOut)
        assertNull(state.objOrThrow(card(blade)).attachedTo)
        expect { alice.life shouldBe 21 }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        assertFalse(state.objOrThrow(card(ogre)).phasedOut)
        assertNull(state.objOrThrow(card(blade)).attachedTo)
    }
}
