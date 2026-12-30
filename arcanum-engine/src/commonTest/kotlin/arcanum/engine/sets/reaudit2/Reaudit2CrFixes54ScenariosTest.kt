package arcanum.engine.sets.reaudit2

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.query.Evaluator
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.GameStatus
import arcanum.engine.turn.DayNight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 54, played: a spliced text's modes and static abilities (CR 702.47a, c), a copy of a multi-faced card's
 * spell that has left (707.2, 707.10), self-replacements in modes (614.15), "if both targets are still legal" (608.2b, c), two miracles (607.5, 702.94a),
 * daybound and nightbound permanents transforming at once (702.145b, c, f) and an assisting player who left after paying (800.4f). The cards are invented,
 * with real cards' wordings.
 */
class Reaudit2CrFixes54ScenariosTest {
    private fun arcane(cost: String) = "\nSplice onto Arcane $cost (As you cast an Arcane spell, you may reveal this card from your hand and pay its splice cost. " +
        "If you do, add this card's effects to that spell.)"

    private val calm = Cards.invent("Quiet Calm C54", "{W}", "Instant — Arcane", "You gain 3 life.")
    private val bear = Cards.invent("Fern Bear C54", "{1}{G}", "Creature — Bear", "", "2/2")
    private val cog = Cards.invent("Worn Cog C54", "{1}", "Artifact", "")
    private val hush = Cards.invent("Curt Hush C54", "{1}{U}", "Instant", "Counter target spell.")

    private fun Scenario.libraries() = players.forEach { p -> p.library(*Array(10) { "Island" }) }

    private fun Scenario.lands() = alice.battlefield(*Array(4) { "Mountain" }, *Array(4) { "Island" }, *Array(4) { "Plains" })

    /** Alice casts [name], splicing each of [splicing], with [modes] for the modes asked one after another and [targets] for the targets; the cards whose
     * modes were asked. */
    private fun Scenario.casting(name: String, splicing: List<String>, modes: List<List<Int>> = emptyList(), targets: List<String> = emptyList()): List<String?> {
        perform(Input.Cast(alice.id, card(name, owner = alice)))
        val asked = mutableListOf<String?>()
        val left = targets.toMutableList()
        val choices = modes.toMutableList()
        while (true) when (val d = pending) {
            null -> return asked
            is Decision.May -> answer(Answer.YesNo(d.text.removePrefix("Splice ").removeSuffix(" onto it?") in splicing))
            is Decision.ChooseObjects -> answer(Answer.Objects(splicing.map { card(it) }))
            is Decision.Modes -> {
                asked += d.source?.let { nameOf(state.objOrThrow(it)) }
                answer(Answer.Modes(choices.removeAt(0)))
            }
            is Decision.Targets -> answer(Answer.Targets(left.removeAt(0).split("+").map { target(it) }))
            is Decision.ManaPayment -> answer(Answer.ManaPayment(d.suggestion))
            else -> error("Unexpected $d")
        }
    }

    // ---- 1. Splicing a card whose text has modes

    private val whisper = Cards.invent("Forked Whisper C54", "{1}{R}", "Instant — Arcane",
        "Choose one —\n• Forked Whisper C54 deals 2 damage to target creature.\n• Destroy target artifact." + arcane("{1}{R}"))
    private val wish = Cards.invent("Twofold Wish C54", "{1}{W}", "Instant — Arcane",
        "Choose one —\n• You gain 5 life.\n• Target player draws a card." + arcane("{1}{W}"))

    // CR 702.47a, b, 601.2b: its mode is chosen as the spell is cast; only that mode is followed
    @Test
    fun aModalCardIsSplicedWithAModeChosen() = listOf(0, 1).forEach { mode ->
        scenario(players = 3) {
            lands()
            bob.battlefield(bear)
            carol.battlefield(cog)
            alice.hand(calm, whisper)
            assertEquals(listOf<String?>(whisper), casting(calm, listOf(whisper), listOf(listOf(mode)), listOf(if (mode == 0) bear else cog)))
            allPass()
            expect {
                alice.life shouldBe 23
                alice.hand has whisper
                if (mode == 0) bob.graveyard has bear else bob.battlefield has bear
                if (mode == 1) carol.graveyard has cog else carol.battlefield has cog
            }
        }
    }

    // CR 702.47b, d, 700.2: a modal spell and two modal texts, each with its own choice and targets
    @Test
    fun eachModalTextHasItsOwnChoice() = scenario(players = 3) {
        lands()
        libraries()
        bob.battlefield(bear)
        carol.battlefield(cog)
        alice.hand(whisper, wish)
        // The Whisper destroys the artifact; the Wish has Carol draw a card
        assertEquals(listOf<String?>(whisper, wish), casting(whisper, listOf(wish), listOf(listOf(1), listOf(1)), listOf(cog, "carol")))
        allPass()
        expect {
            carol.graveyard has cog
            bob.battlefield has bear
            carol.hand.size shouldBe 1
            alice.life shouldBe 20
        }
    }

    // CR 702.47b: it can't be spliced when no mode can be chosen
    @Test
    fun aModalCardWithoutAnyLegalModeIsntOffered() = scenario {
        lands()
        alice.hand(calm, whisper)
        assertEquals(emptyList<String?>(), casting(calm, listOf(whisper)))
        assertEquals(1, state.stack.size)
        allPass()
        expect { alice.life shouldBe 23 }
    }

    // ---- 2. The spell has the spliced text's static abilities

    private val chant = Cards.invent("Unbroken Chant C54", "{1}{W}", "Instant — Arcane", "This spell can't be countered.\nDraw a card." + arcane("{1}{W}"))

    // CR 702.47a, c, 612.10
    @Test
    fun aSpellGainsThatItCantBeCountered() = listOf(true, false).forEach { spliced ->
        scenario {
            lands()
            libraries()
            alice.hand(calm, chant)
            bob.hand(hush)
            casting(calm, if (spliced) listOf(chant) else emptyList())
            bob.castsWithoutCosts(hush, target = calm)
            playOut()
            expect { alice.life shouldBe if (spliced) 23 else 20 }
        }
    }

    // ---- 3. A copy of an Adventure that has left the Stack

    private val servant = Cards.invent("Hue Warden C54", "{2}", "Artifact Creature — Scarecrow",
        "As this creature enters, choose a color.\nAll cards that aren't on the battlefield, spells, and permanents are the chosen color in addition to their other colors.", "1/3")
    private val adept = Cards.invent("Echoing Adept C54", "{2}{R}", "Creature — Human Wizard",
        "Whenever you cast an instant or sorcery spell, copy that spell. You may choose new targets for the copy.", "2/2")
    private val teller = Cards.inventFaces("Adventure",
        face("Hearth Teller C54", "{2}{G}", "Creature — Human", "", "3/3", null, null),
        face("Cinder Tale C54", "{R}", "Instant — Adventure", "Cinder Tale C54 deals 2 damage to any target.", null, null, null))

    // CR 707.2, 707.10, 608.2h: the copiable values it last had, without the color another effect gave it
    @Test
    fun aCopyOfAnAdventureThatLeftHasOnlyItsOwnColor() = listOf(true, false).forEach { countered ->
        scenario {
            lands()
            alice.battlefield(adept)
            alice.hand(servant, teller)
            bob.hand(hush)
            alice.castsWithoutCosts(servant)
            allPass()
            alice.answers(Answer.ColorChoice(Color.Blue))
            perform(Input.Cast(alice.id, card(teller), CastWay(face = 1)))
            answer(Answer.Targets(listOf(target("bob"))))
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            if (countered) {
                bob.castsWithoutCosts(hush, target = teller)
                resolve()
                expect { alice.graveyard has teller }
            }
            resolve()
            if (pending is Decision.May) answer(Answer.YesNo(false))
            move(servant, Zone.Graveyard)
            val copy = state.stack.last()
            assertEquals(setOf(Color.Red), view()[copy]!!.characteristics!!.colors.toSet())
            allPass()
            expect { bob.life shouldBe 18 }
        }
    }

    // ---- 4. Self-replacements in a mode, a fused half and a spliced mode

    private val unmake = Cards.invent("Unmake Contraption C54", "{1}{U}", "Instant — Arcane",
        "Choose one —\n• Counter target artifact or enchantment spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.\n" +
            "• Draw a card." + arcane("{1}{U}"))

    // CR 614.15, 700.2
    @Test
    fun aModesSelfReplacementApplies() = scenario {
        libraries()
        bob.hand(cog)
        alice.hand(unmake)
        bob.castsWithoutCosts(cog)
        alice.castsWithoutCosts(unmake, target = cog, modes = listOf(0))
        resolve()
        expect { bob.exile has cog }
    }

    @Test
    fun aSplicedModesSelfReplacementApplies() = scenario {
        lands()
        libraries()
        bob.hand(cog)
        alice.hand(calm, unmake)
        bob.castsWithoutCosts(cog)
        casting(calm, listOf(unmake), listOf(listOf(0)), listOf(cog))
        resolve()
        expect {
            bob.exile has cog
            alice.life shouldBe 23
        }
    }

    // ---- 5. "If both targets are still legal"

    private val solderer = Cards.invent("Junk Welder C54", "{R}", "Creature — Goblin Artificer",
        "{T}: Choose target artifact a player controls and target artifact card in that player's graveyard. If both targets are still legal as this ability resolves, that player simultaneously sacrifices the artifact and returns the artifact card to the battlefield.", "1/1")
    private val gear = Cards.invent("Bent Sprocket C54", "{2}", "Artifact", "")

    // CR 608.2b, c: with either target illegal nothing is done
    @Test
    fun nothingIsSwappedWithOneTargetIllegal() = listOf(null, gear, cog).forEach { leaving ->
        scenario(players = 3) {
            alice.battlefield(solderer)
            bob.battlefield(cog)
            bob.graveyard(gear)
            alice.activatesWithoutCosts(solderer, targets = listOf(cog, gear))
            leaving?.let { move(it, Zone.Exile) }
            playOut()
            expect {
                when (leaving) {
                    null -> { bob.battlefield has gear; bob.graveyard has cog }
                    gear -> bob.battlefield has cog
                    else -> bob.graveyard has gear
                }
            }
        }
    }

    // ---- 6. A card with two miracles

    private val elder = Cards.invent("Lorewright Drake C54", "{3}{U}{R}", "Creature — Dragon", "Each instant and sorcery card in your hand has miracle {2}.", "4/4")
    private val tide = Cards.invent("Sudden Flood C54", "{5}{U}", "Sorcery", "You gain 4 life.\nMiracle {U}")

    // CR 702.94a, 607.5, 113.2c: each reveal triggers only the ability linked to the miracle it was revealed by
    @Test
    fun eachMiracleTriggersOnItsOwnReveal() = listOf(true to true, true to false, false to true, false to false).forEach { (first, second) ->
        scenario(players = 3) {
            alice.battlefield(elder, *Array(3) { "Island" })
            alice.library(tide, "Island")
            bob.library("Island")
            carol.library("Island")
            advanceTo(TurnStep.Draw, turn = 4)
            assertEquals("You may reveal this card as you draw it. (Miracle {U})", decision<Decision.May>().text)
            answer(Answer.YesNo(first))
            assertEquals("You may reveal this card as you draw it. (Miracle {2})", decision<Decision.May>().text)
            answer(Answer.YesNo(second))
            (pending as? Decision.OrderTriggers)?.let { answer(Answer.Order(it.triggers.indices.toList())) }
            assertEquals(listOf(first, second).count { it }, state.stack.size)
            if (first != second) {
                resolve()
                answer(Answer.YesNo(true))
                assertEquals(if (first) "{U}" else "{2}", decision<Decision.ManaPayment>().cost.toString())
            }
        }
    }

    // ---- 7, 8. Transforming at once

    private val caller = Cards.inventFaces("Transform",
        face("Packmoon Crier C54", "{1}{R}{G}", "Creature — Human Werewolf",
            "At the beginning of your upkeep, you gain 1 life.\nDaybound", "3/3", null, null),
        face("Packmoon Render C54", null, "Creature — Werewolf", "Nightbound", "5/5", null, "R"))
    private val lout = Cards.inventFaces("Transform",
        face("Millet Lout C54", "{1}{G}", "Creature — Human Werewolf", "Daybound", "1/1", null, null),
        face("Millet Howler C54", null, "Creature — Werewolf", "Nightbound", "4/4", null, "G"))
    private val vanish = Cards.invent("Vanishing Step C54", "{U}", "Instant", "Target creature phases out.")

    private fun Scenario.night() = change(Change.GameStatusChanged(null, GameStatus.DayNight(night = true)))
    private fun Scenario.day() = change(Change.GameStatusChanged(null, GameStatus.DayNight(night = false)))
    private fun Scenario.face(name: String) = state.objOrThrow(card(name)).face
    private fun Scenario.playsTwo(player: ScenarioPlayer) = repeat(2) { player.castsWithoutCosts(calm); playOut() }

    // CR 502.1, 702.145c: it phases in with its front face up at night and transforms in the untap step: no upkeep ability
    @Test
    fun aDayboundPermanentThatPhasesInAtNightTransformsBeforeTheUpkeep() = scenario(players = 3) {
        libraries()
        alice.battlefield(caller)
        alice.hand(vanish, calm)
        carol.hand(calm)
        day()
        settle()
        alice.castsWithoutCosts(calm)
        playOut()
        alice.castsWithoutCosts(vanish, target = caller)
        playOut()
        // Bob casts nothing: night in Carol's untap step; one spell of hers keeps it night
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(Evaluator.NIGHT, DayNight.of(state))
        carol.castsWithoutCosts(calm)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(Evaluator.NIGHT, DayNight.of(state))
        assertEquals(1, face(caller))
        assertTrue(state.stack.isEmpty())
    }

    // CR 702.145f: and the reverse: back face up by day it transforms, and the front face's upkeep ability triggers
    @Test
    fun aNightboundPermanentThatPhasesInByDayTransformsBeforeTheUpkeep() = scenario(players = 3) {
        libraries()
        alice.battlefield(caller)
        alice.hand(vanish)
        bob.hand(calm, calm)
        carol.hand(calm)
        night()
        settle()
        assertEquals(1, face(caller))
        alice.castsWithoutCosts(vanish, target = caller)
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        playsTwo(bob)
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        assertEquals(Evaluator.DAY, DayNight.of(state))
        carol.castsWithoutCosts(calm)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(0, face(caller))
        assertEquals(1, state.stack.size)
    }

    private val garb = Cards.invent("Smothering Garb C54", "{1}{W}", "Enchantment", "Creatures lose all abilities.")
    private val rip = Cards.invent("Rend and Maul C54", "{2}{G}", "Sorcery",
        "Destroy target enchantment. Then target creature you control fights target creature you don't control.")
    private val brute = Cards.invent("Quarry Brute C54", "{3}{R}", "Creature — Giant", "", "4/4")

    // CR 702.145c: "This happens immediately": the spell's next instruction finds the 4/4
    @Test
    fun itTransformsBeforeTheNextInstructionOfTheSpell() = scenario(players = 3) {
        libraries()
        bob.battlefield(garb)
        carol.battlefield(brute)
        alice.battlefield(lout)
        alice.hand(rip)
        night()
        settle()
        assertEquals(0, face(lout))
        alice.castsWithoutCosts(rip, targets = listOf(garb, lout, brute))
        playOut()
        expect {
            bob.graveyard has garb
            carol.graveyard has brute
            alice.graveyard has lout
        }
    }

    // ---- 9. Entering as a copy at night

    private val mimic = Cards.invent("Thicket Double C54", "{3}{G}{G}", "Creature — Spirit", "Creatures you control enter as a copy of this creature.", "6/6")
    private val captain = Cards.inventFaces("ModalDoubleFaced",
        face("Riverwatch Marshal C54", "{1}{W}", "Creature — Human Soldier", "", "2/2", null, null),
        face("Riverwatch Ferry C54", "{4}", "Artifact Creature — Construct", "", "5/5", null, null))
    private val clone = Cards.invent("Idle Shape C54", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val second = Cards.invent("Idler Shape C54", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val shapes = Cards.inventFaces("Transform",
        face("Mirror Guest C54", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0", null, null),
        face("Mirror Husk C54", null, "Creature — Horror", "", "3/3", null, "U"))

    // CR 702.145b, 616.1c, d, f, 614.12: a copy of something without daybound enters front face up
    @Test
    fun aDayboundCardEnteringAsACopyWithoutItEntersFrontFaceUp() = scenario {
        libraries()
        alice.battlefield(mimic)
        alice.hand(lout)
        night()
        settle()
        alice.castsWithoutCosts(lout)
        playOut()
        assertEquals(0, state.battlefield.map { state.objOrThrow(it) }.first { nameOf(it).orEmpty().startsWith("Millet Lout") }.face)
    }

    /** Resolves [name], cast by Alice, which enters as a copy of [of]. */
    private fun Scenario.copying(name: String, of: arcanum.engine.state.ObjectId) {
        alice.castsWithoutCosts(name)
        allPass()
        while (pending != null) when (val d = pending!!) {
            is Decision.May -> answer(Answer.YesNo(true))
            is Decision.ChooseObjects -> answer(Answer.Objects(listOf(of)))
            else -> error("Unexpected $d")
        }
    }

    // CR 616.1c, d, f: and a double-faced one that enters as a copy of something with daybound enters transformed; a card with one face can't
    @Test
    fun aDoubleFacedCardEnteringAsACopyWithDayboundEntersTransformed() = listOf(shapes to 1, second to 0).forEach { (name, up) ->
        scenario {
            libraries()
            alice.battlefield(lout)
            alice.hand(clone, dusk, name)
            day()
            settle()
            copying(clone, card(lout))
            // A copy with daybound that isn't double-faced stays as it is at night (CR 701.27a, d)
            alice.castsWithoutCosts(dusk)
            playOut()
            assertEquals(1 to 0, face(lout) to face(clone))
            copying(name, card(clone))
            assertEquals(up, face(name))
        }
    }

    // ---- 10. A modal double-faced permanent with daybound

    private val semblance = Cards.invent("Common Semblance C54", "{1}{U}", "Instant", "Each creature you control becomes a copy of target creature until end of turn.")
    private val dusk = Cards.invent("Dropping Dusk C54", "{G}", "Instant", "It becomes night.")

    // CR 702.145b, 701.27a, 712.1, 712.7: as it becomes night it transforms, and is its other face when the copy effect ends
    @Test
    fun aModalDoubleFacedPermanentWithDayboundTransforms() = scenario {
        libraries()
        alice.battlefield(captain, lout)
        alice.hand(semblance, dusk)
        day()
        settle()
        alice.castsWithoutCosts(semblance, target = lout)
        playOut()
        alice.castsWithoutCosts(dusk)
        playOut()
        assertEquals(1, face(captain))
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals("Riverwatch Ferry C54", view()[card(captain)]!!.characteristics!!.name)
    }

    // ---- extra-a. An assisting player who leaves later in the same resolution

    private val vision = Cards.invent("Wandering Vision C54", "{1}{R}", "Sorcery",
        "Exile any number of target instant and/or sorcery cards from your graveyard. Copy them. You may cast any number of the copies.")
    private val harvest = Cards.invent("Shared Gleaning C54", "{4}{G}", "Sorcery", "Assist (Another player can pay up to {4} of this spell's cost.)\nYou gain 5 life.")
    private val sprout = Cards.invent("Lone Sprout C54", "{G}", "Instant", "You gain 2 life.")

    // CR 800.4f, 702.132a: what he paid before he left stays paid: the spell stays cast as the rest of the instruction is redone without him, with nothing more
    // asked of the caster
    @Test
    fun whatAnAssistingPlayerPaidStaysPaidWhenTheyLeave() = listOf(3, 7).forEach { lands ->
        scenario(players = 3) {
            alice.battlefield(*Array(lands) { "Forest" })
            alice.graveyard(harvest, sprout)
            alice.hand(vision)
            bob.battlefield("Mountain", "Mountain", "Mountain")
            alice.castsWithoutCosts(vision, targets = listOf(harvest, sprout))
            resolve()
            // The Gleaning's copy first
            answer(Answer.Objects(decision<Decision.ChooseObjects>().options.filter { nameOf(state.objOrThrow(it)) == harvest }))
            answer(Answer.YesNo(true))
            answer(Answer.Option("bob"))
            answer(Answer.Number(3))
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            val own = decision<Decision.ManaPayment>()
            assertEquals(alice.id to "{1}{G}", own.player to own.cost.toString())
            answer(Answer.ManaPayment(own.suggestion))
            // Whether to cast the other copy, in the same instruction
            val next = decision<Decision.May>()
            perform(Input.Concede(bob.id))
            assertEquals(next, pending)
            answer(Answer.YesNo(true))
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            assertEquals(lands - 3, state.battlefield.count { nameOf(state.objOrThrow(it)) == "Forest" && !state.objOrThrow(it).tapped })
            playOut()
            expect { alice.life shouldBe 27 }
        }
    }
}
