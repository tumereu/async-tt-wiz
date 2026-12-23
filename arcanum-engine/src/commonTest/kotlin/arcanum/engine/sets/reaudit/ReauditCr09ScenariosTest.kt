package arcanum.engine.sets.reaudit

import arcanum.api.TurnStep
import arcanum.engine.CombatDeclarations
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.casting.Legality
import arcanum.engine.casting.Snapshot
import arcanum.engine.input.Attack
import arcanum.engine.input.Block
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.mana.Mana
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.rtr.ownAlternative
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Re-audit CR fixes, batch 09 (push 2026-12-22), played: casting (CR 601.2b, 601.2f, 601.3a, 601.3e), activating abilities of phased-out
 * permanents (CR 602.2, 702.26b), declaring blockers (CR 509.1c, 509.1d, 802.4) and ending the turn during combat (CR 725.1d, 511.2). Items 1
 * and 3 were already fixed (CR fixes 04 and 02); their scenarios play the finding's own cases. The cards are invented, with real cards' wordings.
 */
class ReauditCr09ScenariosTest {
    private val bear = Cards.invent("Moss Bear C09", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Hill Ogre C09", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val ox = Cards.invent("Field Ox C09", "{1}{W}", "Creature — Ox", "", "2/3")

    private fun Scenario.facesCastable(name: String, player: ScenarioPlayer): List<Int> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().filter { it.card == card(name) }.map { it.way.face }.distinct().sorted()

    private fun Scenario.castable(name: String, player: ScenarioPlayer): Boolean =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().any { it.card == card(name) }

    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island") }

    // ---- 1. Only the half, Adventure or face being cast is judged (already fixed by CR fixes 04, 417f83cc8)

    private val codex = Cards.invent("Codex Golem C09", "{2}", "Artifact Creature — Golem", "You can't cast permanent spells.", "2/2")
    private val brute = Cards.inventFaces("Adventure",
        face("Cragborn Brute C09", "{3}{R}", "Creature — Giant", "", "4/3", null, null),
        face("Rockslide C09", "{1}{R}", "Instant — Adventure", "Rockslide C09 deals 2 damage to any target.", null, null, null))
    private val charger = Cards.inventFaces("ModalDoubleFaced",
        face("Ridgeback Charger C09", "{2}{R}", "Creature — Beast", "", "3/3", null, null),
        face("Ridgeback Stampede C09", "{1}{R}", "Instant", "Ridgeback Stampede C09 deals 2 damage to any target.", null, null, null))

    // CR 716.3a, 601.3e: "You can't cast permanent spells." stops the creature, not its instant Adventure
    @Test
    fun aProhibitionJudgesTheAdventureNotTheCreatureCard() = scenario {
        alice.battlefield(codex)
        lands(alice, "Mountain", 4)
        alice.hand(brute)
        assertEquals(listOf(1), facesCastable(brute, alice))
    }

    // CR 712.8c: nor the instant back face of a creature // instant modal double-faced card
    @Test
    fun aProhibitionJudgesTheModalBackFaceCast() = scenario {
        alice.battlefield(codex)
        lands(alice, "Mountain", 3)
        alice.hand(charger)
        assertEquals(listOf(1), facesCastable(charger, alice))
    }

    private val banner = Cards.invent("Ambush Banner C09", "{2}{G}", "Enchantment", "You may cast creature spells as though they had flash.")
    private val tosser = Cards.inventFaces("Adventure",
        face("Boulder Tosser C09", "{2}{R}", "Creature — Giant", "", "3/2", null, null),
        face("Rock Toss C09", "{R}", "Sorcery — Adventure", "Rock Toss C09 deals 1 damage to any target.", null, null, null))
    private val quickTosser = Cards.inventFaces("Adventure",
        face("Quick Tosser C09", "{2}{R}", "Creature — Giant", "Flash", "3/2", null, null),
        face("Pebble Toss C09", "{R}", "Sorcery — Adventure", "Pebble Toss C09 deals 1 damage to any target.", null, null, null))

    // CR 716.3a, 601.3b: in Bob's turn an effect for creature spells, or the creature's own flash, lets Alice cast only the creature, not its
    // sorcery Adventure
    @Test
    fun aSorceryAdventureKeepsSorceryTiming() = scenario {
        alice.battlefield(banner)
        lands(alice, "Mountain", 3)
        alice.hand(tosser, quickTosser)
        turn(2, active = bob, priority = alice)
        assertEquals(listOf(0), facesCastable(tosser, alice))
        assertEquals(listOf(0), facesCastable(quickTosser, alice))
    }

    // ---- 2. A prohibition an announced X could escape (CR 601.3a)

    private val hush = Cards.invent("Hush Warden C09", "{1}{W}", "Creature — Human Cleric", "Your opponents can't cast spells with mana value 3 or less.", "2/2")
    private val torrent = Cards.invent("Flare Torrent C09", "{X}{R}", "Sorcery", "Flare Torrent C09 deals X damage to any target.")

    // CR 601.3a (its example: Void Winnower and Rolling Thunder): in her hand the card's mana value is 1, but with X = 5 the spell's is 6, which
    // Bob's prohibition doesn't cover, so Alice may begin to cast it
    @Test
    fun anXSpellMayBeBegunWhenSomeXTakesItOutOfTheProhibition() = scenario(players = 3) {
        bob.battlefield(hush)
        lands(alice, "Mountain", 6)
        alice.hand(torrent)
        assertTrue(castable(torrent, alice))
        alice.casts(torrent, x = 5, target = "bob")
        playOut()
        expect { bob.life shouldBe 15 }
    }

    // CR 601.2e, 601.3a: an X that leaves it prohibited (mana value 2) is refused as proposed; taking the cast back returns the card
    @Test
    fun anXThatLeavesTheSpellProhibitedIsRefused() = scenario(players = 3) {
        bob.battlefield(hush)
        lands(alice, "Mountain", 6)
        alice.hand(torrent)
        assertFailsWith<IllegalArgumentException> { alice.casts(torrent, x = 1, target = "bob") }
        perform(Input.Cancel(alice.id))
        expect { alice.hand has torrent }
    }

    private val ceiling = Cards.invent("Ceiling Warden C09", "{1}{W}", "Creature — Human Cleric", "Your opponents can't cast spells with mana value 4 or greater.", "2/2")
    private val deluge = Cards.invent("Molten Deluge C09", "{X}{2}{R}{R}", "Sorcery", "Molten Deluge C09 deals X damage to each creature.")

    // CR 601.3a: no X lowers a mana value of 4, so the prohibition still stops it
    @Test
    fun noXTakesItOutOfAProhibitionOfGreaterManaValues() = scenario(players = 3) {
        carol.battlefield(ceiling)
        lands(alice, "Mountain", 6)
        alice.hand(deluge)
        assertTrue(!castable(deluge, alice))
        assertFailsWith<IllegalArgumentException> { alice.casts(deluge, x = 1) }
    }

    private val quake = Cards.invent("Rubble Quake C09", "{X}{R}", "Instant", """
        Rubble Quake C09 deals X damage to target creature without flying you don't control.
        Overload {X}{X}{R}{R} (You may cast this spell for its overload cost. If you do, change "target" in its text to "each.")
    """)

    // CR 601.3a, 107.3b: an alternative cost that includes X lets Alice choose X too: overloaded with X = 3 the spell's mana value is 4
    @Test
    fun anAlternativeCostWithXMayEscapeTheProhibitionToo() = scenario(players = 3) {
        bob.battlefield(hush, bear)
        carol.battlefield(ox)
        lands(alice, "Mountain", 8)
        alice.hand(quake)
        alice.casts(quake, way = ownAlternative(quake), x = 3)
        playOut()
        expect {
            bob.graveyard has bear
            carol.graveyard has ox
        }
    }

    private val spite = Cards.invent("Spite Flare C09", "{X}{R}", "Sorcery", """
        Spite Flare C09 deals X damage to any target.
        Spectacle {R}
    """)

    // CR 107.3b, 601.3a: Carol, Alice's opponent, lost life, but cast for its spectacle cost, which doesn't include X, the spell's X can only
    // be 0, so the prohibition stops that way; paying its mana cost it may still be begun
    @Test
    fun anAlternativeCostWithoutXLeavesTheSpellProhibited() = scenario(players = 3) {
        bob.battlefield(hush)
        lands(alice, "Mountain", 4)
        alice.hand(spite)
        bob.hand(sting)
        bob.castsWithoutCosts(sting, target = "carol")
        playOut()
        expect { carol.life shouldBe 19 }
        val ways = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { it.card == card(spite) }.map { it.way }
        assertTrue(ways.isNotEmpty() && ways.all { it.alternative == null }, "$ways")
        assertFailsWith<IllegalArgumentException> { alice.casts(spite, way = ownAlternative(spite), target = "bob") }
    }

    // ---- 3. One alternative cost (already fixed by CR fixes 02, b39f46991)

    private val barrage = Cards.invent("Gloating Barrage C09", "{3}{B}{R}", "Sorcery", """
        Gloating Barrage C09 deals 4 damage to each opponent.
        Spectacle {B}{R}
        Flashback {5}{B}{R}
    """)
    private val sting = Cards.invent("Bitter Sting C09", "{B}", "Instant", "Target player loses 1 life.")

    // CR 118.9a, 601.2b, 702.34a: flashback's cost is the one alternative cost of a cast from the graveyard: spectacle's {B}{R} can't go with it
    @Test
    fun flashbackIsntPaidWithSpectacle() = scenario(players = 3) {
        lands(alice, "Swamp", 4)
        lands(alice, "Mountain", 4)
        alice.graveyard(barrage)
        alice.hand(sting)
        alice.casts(sting, target = "bob")
        playOut()
        val ways = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { it.card == card(barrage) }.map { it.way }
        assertTrue(ways.isNotEmpty() && ways.all { it.alternative == null }, "$ways")
        val spectacle = Legality.alternativeCosts(Snapshot(state), card(barrage), alice.id).single().first.origin
        assertFailsWith<IllegalArgumentException> { perform(Input.Cast(alice.id, card(barrage), CastWay(alternative = spectacle))) }
    }

    // ---- 4. A phased-out permanent's abilities (CR 702.26b)

    private val shaman = Cards.invent("Ember Shaman C09", "{1}{R}", "Creature — Human Shaman", "{R}, {T}: This creature deals 1 damage to any target.", "1/1")
    private val vanish = Cards.invent("Vanishing Step C09", "{U}", "Instant", "Target creature phases out.")
    private val fade = Cards.invent("Sudden Fade C09", "{1}{W}", "Instant", "All permanents you control phase out.")
    private val trinket = Cards.invent("Brass Trinket C09", "{1}", "Artifact", "")

    // CR 702.26b, 602.2: a phased-out permanent is treated as though it doesn't exist: its ability can't be activated
    @Test
    fun aPhasedOutCreaturesAbilityCantBeActivated() = scenario(players = 3) {
        alice.battlefield(shaman, "Mountain", "Mountain")
        bob.hand(vanish)
        bob.castsWithoutCosts(vanish, target = shaman)
        playOut()
        assertTrue(state.obj(card(shaman))?.phasedOut == true)
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().none { it.source == card(shaman) })
        assertFailsWith<IllegalArgumentException> { alice.activates(shaman, target = "bob") }
        expect { bob.life shouldBe 20 }
    }

    // CR 702.26b, 605.3a: nor can phased-out lands pay for a spell
    @Test
    fun phasedOutLandsPayNothing() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(fade, trinket)
        alice.castsWithoutCosts(fade)
        playOut()
        assertTrue(state.obj(card("Plains"))?.phasedOut == true)
        assertEquals(emptyList(), Mana.sources(Snapshot(state), alice.id))
        assertTrue(!castable(trinket, alice))
    }

    // ---- 5. Defending players declare blockers in APNAP order (CR 802.4)

    // CR 802.4, 509.1: Alice attacks Bob and Carol; Bob, the first defending player in APNAP order, declares all his blocks before Carol
    @Test
    fun defendingPlayersDeclareBlockersInApnapOrder() = scenario(players = 3) {
        alice.battlefield(bear, ogre)
        bob.battlefield(ox)
        carol.battlefield(ox)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(bear), TargetRef.Player(bob.id)), Attack(card(ogre), TargetRef.Player(carol.id)))))
        allPass()
        assertEquals(TurnStep.DeclareBlockers, state.turn.step)
        val bobs = card(ox, owner = bob)
        val carols = card(ox, owner = carol)
        assertTrue(Engine.options(state, carol.id).none { it is Input.DeclareBlockers })
        assertFailsWith<IllegalArgumentException> { perform(Input.DeclareBlockers(carol.id, listOf(Block(carols, card(ogre))))) }
        perform(Input.DeclareBlockers(bob.id, listOf(Block(bobs, card(bear)))))
        assertTrue(Engine.options(state, carol.id).any { it is Input.DeclareBlockers })
        perform(Input.DeclareBlockers(carol.id, listOf(Block(carols, card(ogre)))))
        assertEquals(setOf(bobs, carols), state.combat?.blockers?.map { it.id }?.toSet())
    }

    // ---- 6. Cost reductions apply in the order that leaves the least to pay (CR 601.2f)

    private val adept = Cards.invent("Gearwright Adept C09", "{1}{U}", "Creature — Human Artificer",
        "Abilities you activate that aren't mana abilities cost {1} less to activate.", "1/1")
    private val yard = Cards.invent("Drillmaster's Yard C09", "{2}", "Artifact",
        "Activated abilities of creatures you control cost {2} less to activate. This effect can't reduce the mana in that cost to less than one mana.")
    private val archive = Cards.invent("Archive Golem C09", "{4}", "Artifact Creature — Golem", "{3}: Draw a card.", "2/2")

    // CR 601.2f: "the player may apply them in any order": the Yard's first ({3} becomes {1}, its floor), then the Adept's, so with no mana at
    // all Alice activates the {3} ability for {0}
    @Test
    fun aReductionWithAFloorIsAppliedFirst() = scenario(players = 3) {
        alice.battlefield(adept, yard, archive)
        libraries()
        alice.activates(archive)
        playOut()
        expect { alice.hand.size shouldBe 1 }
    }

    // ---- 7. Requirements a creature able to block several attackers can obey (CR 509.1c)

    private val houndLure = Cards.invent("Siren Hound C09", "{2}{G}", "Creature — Dog", "All creatures able to block this creature do so.", "2/2")
    private val boarLure = Cards.invent("Siren Boar C09", "{2}{G}", "Creature — Boar", "All creatures able to block this creature do so.", "3/2")
    private val sentry = Cards.invent("Bulwark Sentry C09", "{3}{W}", "Creature — Human Soldier", "This creature can block any number of creatures.", "1/6")

    // CR 509.1c, 509.1a: Bob's only creature can block any number of creatures, so blocking both lures obeys both requirements: blocking one
    // is illegal
    @Test
    fun aCreatureAbleToBlockBothLuresMustBlockBoth() = scenario(players = 3) {
        alice.battlefield(houndLure, boarLure)
        bob.battlefield(sentry)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(houndLure, boarLure, defender = "bob")
        allPass()
        assertFailsWith<IllegalArgumentException> { bob.blocks(sentry to houndLure) }
        val offered = Engine.options(state, bob.id).filterIsInstance<Input.DeclareBlockers>().map { d -> d.blocks.map { it.attacker }.toSet() }
        assertEquals(listOf(setOf(card(houndLure), card(boarLure))), offered)
        bob.blocks(sentry to houndLure, sentry to boarLure)
        assertEquals(setOf(card(houndLure), card(boarLure)), state.combat?.blockers?.single()?.attackers?.toSet())
    }

    private val impTaunt = Cards.invent("Taunting Imp C09", "{1}{R}", "Creature — Imp", "This creature must be blocked if able.", "1/1")
    private val goblinTaunt = Cards.invent("Taunting Goblin C09", "{1}{R}", "Creature — Goblin", "This creature must be blocked if able.", "1/1")

    // CR 509.1c: two attackers must be blocked if able and Bob's two creatures can each block either: both requirements can be obeyed, so
    // leaving one attacker unblocked is illegal, also when both blockers block the same one
    @Test
    fun twoAttackersThatMustBeBlockedAreBothBlocked() = scenario(players = 3) {
        alice.battlefield(impTaunt, goblinTaunt)
        bob.battlefield(bear, ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(impTaunt, goblinTaunt, defender = "bob")
        allPass()
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to impTaunt) }
        assertFailsWith<IllegalArgumentException> { bob.blocks(bear to impTaunt, ox to impTaunt) }
        bob.blocks(bear to impTaunt, ox to goblinTaunt)
        assertEquals(2, state.combat?.blockers?.size)
    }

    // ---- 8. A cost to block is the creature's, paid once however many attackers it blocks (CR 509.1d)

    private val twinShield = Cards.invent("Twin-Shield Sentry C09", "{2}{W}", "Creature — Human Soldier", "This creature can block an additional creature each combat.", "2/5")
    private val shackles = Cards.invent("Leaden Shackles C09", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't attack or block unless its controller pays {3}.
    """)

    // CR 509.1d: blocking two attackers, the Sentry pays {3} once: with exactly three lands Bob can make the double block
    @Test
    fun aCostToBlockIsPaidOnceForADoubleBlock() = scenario(players = 3) {
        alice.battlefield(bear, ogre)
        bob.battlefield(twinShield, shackles, "Plains", "Plains", "Plains")
        attach(shackles, twinShield)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, ogre, defender = "bob")
        allPass()
        assertEquals(1, CombatDeclarations.blockCosts(state, listOf(Block(card(twinShield), card(bear)), Block(card(twinShield), card(ogre)))).size)
        bob.blocks(twinShield to bear, twinShield to ogre)
        playOut()
        assertEquals(setOf(card(bear), card(ogre)), state.combat?.blockers?.single()?.attackers?.toSet())
        expect { (0 until 3).all { card("Plains", it).tapped } shouldBe true }
    }

    // ---- 9. Ending the turn during combat ends "until end of combat" effects (CR 725.1d, 511.2, 500.5a)

    private val goad = Cards.invent("Goading Shout C09", "{R}", "Instant", "Target creature attacks or blocks this combat if able.")
    private val hourglass = Cards.invent("Hourglass Snap C09", "{1}{U}", "Instant", "End the turn.")

    // CR 725.1d, 511.2: the turn ended during Alice's combat, which ended the effect making Bob's Ogre attack or block that combat: in Bob's
    // turn it needn't attack
    @Test
    fun endingTheTurnInCombatEndsThisCombatEffects() = scenario(players = 3) {
        alice.battlefield(bear)
        alice.hand(goad, hourglass)
        bob.battlefield(ogre)
        libraries()
        advanceTo(TurnStep.BeginningOfCombat)
        alice.castsWithoutCosts(goad, target = ogre)
        playOut()
        alice.castsWithoutCosts(hourglass)
        playOut()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        assertEquals(bob.id, state.turn.active)
        perform(Input.DeclareAttackers(bob.id, emptyList()))
        assertEquals(emptyList(), state.combat?.attackers.orEmpty())
    }

    // CR 725.1f, 117.3a, 503.1: once the turn has ended the game goes on: Bob gets priority in his upkeep (fixed along the way: nobody had
    // it, so nothing could go on)
    @Test
    fun theNextPlayerGetsPriorityOnceTheTurnHasEnded() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        alice.hand(hourglass)
        libraries()
        alice.casts(hourglass)
        allPass()
        assertEquals(2, state.turn.number)
        assertEquals(TurnStep.Upkeep, state.turn.step)
        assertEquals(bob.id, state.priority.holder)
    }

    private val cinder = Cards.invent("Cinder Adept C09", "{1}{R}", "Creature — Human Monk", "Firebending 1", "2/2")

    // CR 725.1d, 702.189a: the {R} firebending keeps "until end of combat" is lost as the turn ends during combat, not kept into later turns
    @Test
    fun manaKeptUntilEndOfCombatEmptiesAsTheTurnEnds() = scenario(players = 3) {
        alice.battlefield(cinder)
        alice.hand(hourglass)
        libraries()
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cinder, defender = "bob")
        playOut()
        assertEquals(1, state.player(alice.id).manaPool.size)
        alice.castsWithoutCosts(hourglass)
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(emptyList(), state.player(alice.id).manaPool)
    }
}
