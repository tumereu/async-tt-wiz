package arcanum.engine.sets.reaudit2

import arcanum.api.Ability
import arcanum.api.CounterKind
import arcanum.api.Designation
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 70, played: a changeling with an Adventure under "You may cast Dragon spells from …" (CR 702.73a, 601.3e), prowl
 * judged on the spell (702.76a, 601.2a), counters of a wither blocker's combat damage (702.80a, 614.16), what devour's sacrifices change about the other ways the
 * creature enters (702.82a, 616.1e, f), an unearthed creature exiled face down (702.84a, 406.3), an Adventure and an Omen with rebound (702.88a, 616.1e), umbra armor's
 * Aura destroyed in the same event (702.89a, 614.6) and an overloaded spell's gift and ascend (702.96a). The cards are invented, with real cards' wordings.
 */
class Reaudit2CrFixes70ScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val m1m1 = CounterKind.PowerToughness(-1, -1)
    private val bear = Cards.invent("Cinder Bear C70", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Furrow Ox C70", "{3}{W}", "Creature — Ox", "", "4/4")
    private val goblin = Cards.invent("Cellar Goblin C70", "{R}", "Creature — Goblin", "", "1/1")
    private val kinship = Cards.invent("Mirrorwood Relic C70", "{4}", "Artifact",
        "Creatures you control are every creature type. The same is true for creature spells you control and creature cards you own that aren't on the battlefield.")

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.casts(player: ScenarioPlayer, name: String): List<Input.Cast> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { state.obj(it.card)?.let(::nameOf)?.startsWith(name) == true }
    private fun Scenario.counters(name: String, kind: CounterKind): Int = state.objOrThrow(card(name)).counters(kind)
    private fun Scenario.alternative(name: String): CastWay = CastWay(alternative = view()[card(name)]!!.characteristics!!.abilities.first { inst ->
        (inst.ability as? Ability.Static)?.mechanics?.any { it is Mechanic.AlternativeCost } == true }.origin)

    // ---- 1. A changeling with an Adventure is a spell of every creature type

    private val caller = Cards.invent("Wyrm Caller C70", "{2}{R}", "Creature — Human Shaman", "You may cast Dragon spells from the top of your library.", "2/2")
    private val guest = Cards.inventFaces("Adventure",
        face("Mirrorfolk Guest C70", "{0}", "Creature — Shapeshifter", "Changeling", "3/3", null, null),
        face("Borrowed Face C70", "{0}", "Sorcery — Adventure", "You gain 1 life.", null, null, null))
    private val scout = Cards.inventFaces("Adventure",
        face("Plain Scout C70", "{0}", "Creature — Shapeshifter", "", "3/3", null, null),
        face("Plain Errand C70", "{0}", "Sorcery — Adventure", "You gain 1 life.", null, null, null))

    // CR 702.73a, 601.3e: the creature is a Dragon spell, the Adventure and a Shapeshifter without changeling aren't
    @Test
    fun aChangelingWithAnAdventureIsADragonSpell() {
        scenario {
            alice.battlefield(caller)
            alice.library(guest, "Island")
            assertEquals(listOf(0), casts(alice, "Mirrorfolk Guest C70").map { it.way.face })
            alice.casts(guest)
            playOut()
            expect { alice.battlefield has guest }
        }
        scenario {
            alice.battlefield(caller)
            alice.library(scout, "Island")
            assertEquals(emptyList(), casts(alice, "Plain Scout C70"))
        }
    }

    // ---- 3. Prowl asks for the spell's creature types

    private val burglar = Cards.invent("Lockbreaker Bear C70", "{1}{B}", "Creature — Bear",
        "Whenever this creature deals combat damage to a player, exile the top card of that player's library. You may cast that card for as long as it remains exiled, and mana of any type can be spent to cast that spell.", "2/1")
    private val cutpurse = Cards.invent("Nightmarket Cutpurse C70", "{3}{B}", "Creature — Faerie Rogue",
        "Prowl {B} (You may cast this for its prowl cost if you dealt combat damage to a player this turn with a Faerie or Rogue.)", "3/1")

    private fun prowls(relic: Boolean): List<Boolean> {
        val offered = mutableListOf<Boolean>()
        scenario(players = 3) {
            alice.battlefield(burglar, "Swamp")
            alice.hand(kinship)
            bob.library(cutpurse, "Island", "Island")
            turn(step = TurnStep.DeclareAttackers, priority = null)
            alice.attacks(burglar, defender = "bob")
            advanceTo(TurnStep.PostcombatMain)
            playOut()
            expect { bob.exile has cutpurse }
            if (relic) { alice.castsWithoutCosts(kinship); playOut() }
            offered += casts(alice, cutpurse).any { it.way.alternative != null }
        }
        return offered
    }

    // CR 702.76a, 601.2a, b: another player's card, every creature type only as the spell Alice controls: the Bear that dealt the damage shares one
    @Test
    fun prowlReadsTheCreatureTypesOfTheSpell() {
        assertEquals(listOf(true), prowls(relic = true))
        assertEquals(listOf(false), prowls(relic = false))
    }

    // ---- 4. The counters of combat damage aren't put by an effect

    private val bower = Cards.invent("Springtide Bower C70", "{4}{G}", "Enchantment",
        "If an effect would put one or more counters on a permanent you control, it puts twice that many of those counters on that permanent instead.")
    private val imp = Cards.invent("Rotbriar Imp C70", "{B}", "Creature — Imp", "Wither", "1/1")
    private val sting = Cards.invent("Festering Mark C70", "{B}", "Instant", "Put a -1/-1 counter on target creature.")

    // CR 614.16, 510.2, 120.3d: one counter, whether the creature with wither blocks or attacks; an effect's are doubled
    @Test
    fun aWitherBlockersCountersAreNotPutByAnEffect() {
        for (blocks in listOf(true, false)) scenario(players = 3) {
            libraries()
            alice.battlefield(bower, ox)
            bob.battlefield(imp)
            bob.hand(sting)
            turn(active = if (blocks) alice else bob, step = TurnStep.DeclareAttackers, priority = null)
            if (blocks) alice.attacks(ox, defender = "bob") else bob.attacks(imp, defender = "alice")
            advanceTo(TurnStep.DeclareBlockers)
            if (blocks) bob.blocks(imp to ox) else alice.blocks(ox to imp)
            advanceTo(TurnStep.EndOfCombat)
            playOut()
            assertEquals(1, counters(ox, m1m1), "wither blocks: $blocks")
            bob.castsWithoutCosts(sting, target = ox)
            playOut()
            assertEquals(3, counters(ox, m1m1))
        }
    }

    // ---- 5, 6. Devour beside other ways to enter

    private val drake = Cards.invent("Gorge Drake C70", "{3}{R}", "Creature — Dragon",
        "Devour 1 (As this creature enters, you may sacrifice any number of creatures. It enters with that many +1/+1 counters on it.)", "3/3")
    private val elder = Cards.invent("Grove Elder C70", "{1}{G}", "Creature — Elf", "Each other creature you control enters with an additional +1/+1 counter on it.", "1/1")
    private val raise = Cards.invent("Raise the Fallen C70", "{3}{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")
    private val gluttonMorbid = Cards.invent("Grave Glutton C70", "{3}{B}{G}", "Creature — Beast", """
        Devour 1 (As this creature enters, you may sacrifice any number of creatures. It enters with that many +1/+1 counters on it.)
        Morbid — This creature enters with two +1/+1 counters on it if a creature died this turn.
    """.trimIndent(), "2/2")
    private val gluttonCounting = Cards.invent("Bone Glutton C70", "{3}{B}{G}", "Creature — Beast", """
        This creature enters with a +1/+1 counter on it for each creature that died this turn.
        Devour 1 (As this creature enters, you may sacrifice any number of creatures. It enters with that many +1/+1 counters on it.)
    """.trimIndent(), "2/2")
    private val gluttonHerd = Cards.invent("Herd Glutton C70", "{3}{B}{G}", "Creature — Beast", """
        Devour 1 (As this creature enters, you may sacrifice any number of creatures. It enters with that many +1/+1 counters on it.)
        This creature enters with a +1/+1 counter on it for each other creature you control.
    """.trimIndent(), "2/2")

    // CR 616.1e, 702.82a: the Elder's counter comes first also for a card that was in the graveyard before the Elder entered
    @Test
    fun aBonusComesBeforeDevourForACardOutOfTheGraveyard() = scenario(players = 3) {
        alice.graveyard(drake)
        alice.hand(elder, raise)
        alice.castsWithoutCosts(elder)
        playOut()
        alice.castsWithoutCosts(raise, target = drake)
        resolve()
        assertIs<Decision.ChooseObjects>(pending, "only what to devour is asked")
        playOut(elder)
        assertEquals(2, counters(drake, p1p1))
        expect { alice.graveyard has elder }
    }

    // CR 616.1f, 702.82a: a creature has died once devour has been applied, so the morbid ability applies; not when nothing is devoured
    @Test
    fun whatIsDevouredTurnsMorbidOn() {
        for (devours in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(goblin)
            alice.hand(gluttonMorbid)
            alice.castsWithoutCosts(gluttonMorbid)
            resolve()
            if (devours) playOut(goblin) else playOut()
            assertEquals(if (devours) 3 else 0, counters(gluttonMorbid, p1p1))
        }
    }

    // CR 616.1e: devour first, the other counts what it sacrificed; where the sacrifices would lower the number, that comes first
    @Test
    fun aCountTheSacrificesChangeGoesOnItsBetterSide() {
        for (glutton in listOf(gluttonCounting, gluttonHerd)) scenario(players = 3) {
            alice.battlefield(goblin, bear)
            alice.hand(glutton)
            alice.castsWithoutCosts(glutton)
            resolve()
            playOut(goblin, bear)
            assertNull(pending)
            assertEquals(4, counters(glutton, p1p1), glutton)
        }
    }

    // ---- 7. Unearth's exile leaves an exile as it is

    private val lurker = Cards.invent("Vault Mouldwalker C70", "{1}{G}", "Creature — Zombie Rogue", "Disguise {2}{G}\nUnearth {0}", "3/3")
    private val troupe = Cards.invent("Vanishing Troupe C70", "{2}{W}", "Sorcery",
        "Exile any number of face-up creatures you control with disguise in a face-down pile, shuffle that pile, then cloak them.")

    // CR 702.84a, 406.3: exiled face down as the instruction says
    @Test
    fun anUnearthedCreatureIsExiledFaceDownInThePile() = scenario(players = 3) {
        alice.graveyard(lurker)
        alice.hand(troupe)
        alice.activates(lurker)
        playOut()
        alice.castsWithoutCosts(troupe)
        playOut(lurker)
        val exiled = state.eventsOf(state.turn.number).filterIsInstance<Change.ZoneChange>().flatMap { it.moves }.filter { it.after.zone == Zone.Exile }
        assertEquals(listOf(true), exiled.map { it.after.faceDown })
        assertEquals(1, state.battlefield.count { state.objOrThrow(it).faceDown })
    }

    // ---- 8. An Adventure or Omen with rebound: its controller chooses

    private val channeler = Cards.invent("Echo Channeler C70", "{1}{U}", "Creature — Human Wizard",
        "Whenever you cast an instant spell from your hand, it gains rebound. (Exile it as it resolves. At the beginning of your next upkeep, you may cast that card from exile without paying its mana cost.)", "1/3")
    private val snare = Cards.inventFaces("Adventure",
        face("Bramble Scout C70", "{0}", "Creature — Elf Scout", "", "3/3", null, null),
        face("Quick Snare C70", "{0}", "Instant — Adventure", "You gain 2 life.", null, null, null))
    private val coil = Cards.inventFaces("Omen",
        face("Coiled Wyrm C70", "{0}", "Creature — Dragon", "", "4/4", null, null),
        face("Wyrm Sign C70", "{0}", "Instant — Omen", "You gain 2 life.", null, null, null))

    // CR 702.88a, 616.1e, 716.3d, 721.3d: both replace its going to the graveyard; with rebound it may be cast again at the next upkeep
    @Test
    fun anAdventureOrOmenMayRebound() {
        for (card in listOf(snare, coil)) scenario {
            libraries()
            alice.battlefield(channeler)
            alice.hand(card)
            alice.casts(card, way = CastWay(face = 1))
            playOut()
            val choice = decision<Decision.ChooseReplacement>()
            assertEquals(alice.id to 2, choice.player to choice.options.size)
            val own = if (card == snare) "Exile it. You may cast it later from exile." else "Shuffle it into its owner's library"
            answer(Answer.Replacement(choice.options.single { it.text != own }.index))
            playOut()
            expect { alice.exile has card }
            assertEquals(emptyList(), casts(alice, card.substringBefore(" //")))
            advanceTo(TurnStep.Upkeep, turn = 3)
            playOut()
            assertTrue(state.exile.none { state.obj(it)?.let(::nameOf) == card } || pending != null, "it may be cast again")
        }
    }

    // ---- 9. Umbra armor's Aura is destroyed in the same event

    private val umbra = Cards.invent("Bark Umbra C70", "{1}{G}", "Enchantment — Aura", "Enchant creature\nUmbra armor (If enchanted creature would be destroyed, instead remove all damage from it and destroy this Aura.)")
    private val umbra2 = Cards.invent("Moss Umbra C70", "{1}{G}", "Enchantment — Aura", "Enchant creature\nUmbra armor (If enchanted creature would be destroyed, instead remove all damage from it and destroy this Aura.)")
    private val mourner = Cards.invent("Grove Mourner C70", "{2}{G}", "Creature — Dryad", "Whenever an enchantment you control is put into a graveyard from the battlefield, draw a card.", "2/2")
    private val reliquary = Cards.invent("Shed Bark Reliquary C70", "{2}", "Artifact",
        "Whenever one or more enchantments you control are put into a graveyard from the battlefield, you gain 1 life.")
    private val sweep = Cards.invent("Clean Sweep C70", "{2}{W}{W}", "Sorcery", "Destroy all creatures. You gain 1 life for each creature destroyed this way.")
    private val scorch = Cards.invent("Even Scorch C70", "{2}{R}", "Sorcery", "Even Scorch C70 deals 4 damage to each creature.")

    // CR 614.6, 608.2f, 704.3, 603.10a, 603.2c: the Mourner leaves together with both Auras, and they go at once; the Auras aren't creatures destroyed this way
    @Test
    fun umbraArmorsAurasAreDestroyedWithTheOthers() {
        for (spell in listOf(sweep, scorch)) scenario(players = 3) {
            libraries()
            alice.battlefield(mourner, bear, ox, umbra, umbra2, reliquary)
            attach(umbra, bear)
            attach(umbra2, ox)
            bob.hand(spell)
            bob.castsWithoutCosts(spell)
            playOut()
            expect {
                alice.graveyard has mourner
                alice.graveyard has umbra
                alice.graveyard has umbra2
                alice.battlefield has bear
                alice.battlefield has ox
            }
            assertEquals(2, state.player(alice.id).hand.size, "a card for each Aura: $spell")
            assertEquals(21, alice.life, "one event: $spell")
            assertEquals(if (spell == sweep) 21 else 20, bob.life, spell)
            assertEquals(listOf(0, 0), listOf(bear, ox).map { state.objOrThrow(card(it)).damage })
        }
    }

    private val calamity = Cards.invent("Total Calamity C70", "{4}{W}{W}", "Sorcery", "Destroy all creatures and enchantments.")
    private val warden = Cards.invent("Bark Warden C70", "{2}", "Artifact", "Enchantments you control have indestructible.")

    // CR 614.6, 702.12b: an Aura destroyed with the creature is destroyed once; an indestructible one stays and the creature is saved all the same
    @Test
    fun anAuraDestroyedAnywayOrIndestructible() {
        for (indestructible in listOf(false, true)) scenario {
            libraries()
            alice.battlefield(bear, umbra, reliquary)
            if (indestructible) alice.battlefield(warden)
            attach(umbra, bear)
            bob.hand(calamity)
            bob.castsWithoutCosts(calamity)
            playOut()
            expect {
                alice.battlefield has bear
                umbra.zone shouldBe if (indestructible) Zone.Battlefield else Zone.Graveyard
                alice.life shouldBe if (indestructible) 20 else 21
            }
        }
    }

    // ---- 10. An overloaded spell keeps its other spell abilities

    private val courtesy = Cards.invent("Tidal Courtesy C70", "{1}{U}", "Instant", """
        Gift a card (You may promise an opponent a gift as you cast this spell. If you do, they draw a card before its other effects.)
        Return target creature to its owner's hand.
        Overload {U} (You may cast this spell for its overload cost. If you do, change "target" in its text to "each.")
    """.trimIndent())
    private val verdict = Cards.invent("Conqueror's Verdict C70", "{2}{W}", "Sorcery", """
        Ascend (If you control ten or more permanents, you get the city's blessing for the rest of the game.)
        Destroy target creature.
        Overload {W} (You may cast this spell for its overload cost. If you do, change "target" in its text to "each.")
    """.trimIndent())

    // CR 702.96a, 702.174j: the promised gift is given, before the rest
    @Test
    fun anOverloadedSpellGivesItsGift() = scenario {
        libraries()
        alice.battlefield("Island", bear)
        bob.battlefield(ox, goblin)
        alice.hand(courtesy)
        alice.casts(courtesy, way = alternative(courtesy), kicked = 1)
        playOut()
        assertEquals(3, state.player(bob.id).hand.size, "two creatures and the gift")
        assertEquals(11, state.cardsIn(Zone.Library, bob.id).size)
        expect { alice.hand has bear }
    }

    // CR 702.96a, 702.131a: ascend, written first, sees the ten permanents
    @Test
    fun anOverloadedSpellAscends() = scenario(players = 3) {
        alice.battlefield(*Array(9) { "Plains" }, bear)
        bob.battlefield(ox)
        carol.battlefield(goblin)
        alice.hand(verdict)
        alice.casts(verdict, way = alternative(verdict))
        playOut()
        assertTrue(Designation.CitysBlessing in state.player(alice.id).designations)
        expect {
            alice.graveyard has bear
            bob.graveyard has ox
            carol.graveyard has goblin
        }
    }
}
