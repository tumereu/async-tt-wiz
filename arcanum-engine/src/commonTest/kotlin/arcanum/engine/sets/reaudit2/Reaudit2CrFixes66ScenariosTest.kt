package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.parser.OracleCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Comprehensive Rules review fixes, lane 2 batch 66, played: how many were shuffled in (CR 701.24c, 614.6), permanents that transform together and what they do
 * as they transform (701.27a, e, i, 603.10), votes of a player who left (701.38a, 800.4i), a meld ability whose permanent is gone (701.42a, 109.4), conniving
 * that didn't happen (701.50e, 603.12), one number for a whole instruction (701.53a, 701.57a, 608.2h) and who is your Ring-bearer (701.54e). The cards are
 * invented, with real cards' wordings.
 */
class Reaudit2CrFixes66ScenariosTest {
    private val bear = Cards.invent("Marsh Bear C66", "{1}{G}", "Creature — Bear", "", "2/2")
    private val hawk = Cards.invent("Gorge Hawk C66", "{1}{W}", "Creature — Bird", "", "1/2")
    private val ox = Cards.invent("Plough Ox C66", "{1}{W}", "Creature — Ox", "", "1/4")
    private val elk = Cards.invent("Ridge Elk C66", "{2}{G}", "Creature — Elk", "", "3/3")
    private val rock = Cards.invent("Carved Stone C66", "{1}", "Artifact", "")
    private val slay = Cards.invent("Clean Stroke C66", "{1}{B}", "Instant", "Destroy target permanent.")
    private val fade = Cards.invent("Brief Fading C66", "{W}", "Instant", "Target permanent phases out.")
    private val dusk = Cards.invent("Sudden Dusk C66", "{G}", "Instant", "It becomes night.")
    private val dawn = Cards.invent("Sudden Dawn C66", "{G}", "Instant", "It becomes day.")

    private fun Scenario.libraries(count: Int = 12) = players.forEach { p -> p.library(*Array(count) { "Island" }) }
    private fun Scenario.zoneOf(name: String): Zone? = state.obj(card(name))?.zone
    private fun Scenario.nowNamed(name: String): String? = view()[card(name)]?.characteristics?.name
    private fun Scenario.counters(name: String): List<Int> = cards(name, zone = Zone.Battlefield).map { it.counters(CounterKind.PowerToughness(1, 1)) }

    // ---- 1. Those really shuffled in

    private val recall = Cards.invent("Brief Recall C66", "{1}{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield. " +
        "It gains haste. If it would leave the battlefield, exile it instead of putting it anywhere else.")
    private val renewal = Cards.invent("Great Renewal C66", "{6}{G}{G}{G}", "Sorcery",
        "Each player shuffles all cards from their hand and all permanents they own into their library, then draws that many cards.")
    private val glimpse = Cards.invent("Shaken Glimpse C66", "{5}{R}{R}", "Sorcery", "Shuffle all permanents you own into your library, then reveal that many cards from the " +
        "top of your library. Put all non-Aura permanent cards revealed this way onto the battlefield, then do the same for Aura cards, then put the rest on the bottom of " +
        "your library in a random order.")

    /** Alice controls a returned Bear that is exiled if it leaves, and two Stones. */
    private fun Scenario.returnedBear(spell: String) {
        libraries()
        alice.battlefield(rock, rock)
        alice.graveyard(bear)
        bob.battlefield(ox)
        alice.hand(recall, spell)
        alice.castsWithoutCosts(recall, target = bear)
        playOut()
        assertEquals(Zone.Battlefield, zoneOf(bear))
        alice.castsWithoutCosts(spell)
        playOut()
        assertEquals(Zone.Exile, zoneOf(bear))
    }

    // CR 614.6, 701.24c: the Bear is exiled instead, so two were shuffled in; Bob's Ox was
    @Test
    fun theExiledPermanentWasntShuffledIn() = scenario(players = 3) {
        returnedBear(renewal)
        assertEquals(listOf(2, 1, 0), players.map { p -> state.cardsIn(Zone.Hand, p.id).size })
    }

    // CR 614.6: two cards are revealed and put onto the battlefield (the library is lands and the Stones), not three
    @Test
    fun noCardIsRevealedForTheExiledPermanent() = scenario(players = 3) {
        returnedBear(glimpse)
        assertEquals(2, state.battlefield.count { state.objOrThrow(it).owner == alice.id })
    }

    // ---- 2. "As this creature transforms into …" is part of transforming

    private val coven = Cards.invent("Moon Coven C66", "{4}{G}", "Creature — Human Warlock",
        "Whenever a permanent you control transforms into a non-Human creature, you gain 3 life.", "5/5")
    private val tally = Cards.invent("Machine Tally C66", "{1}{W}", "Enchantment", "Whenever a permanent you control transforms into a Soldier, you gain 5 life.")
    private val hollow = Cards.inventFaces("Transform",
        OracleCard("Hollow Scholar C66", "{U}{B}", "Legendary Creature — Human Wizard",
            "{X}{U}{U}{B}{B}, Exile X creature cards from your graveyard: Transform Hollow Scholar C66. X can't be 0. Activate only as a sorcery.", "2", "3"),
        OracleCard("Hollow Folly C66", null, "Legendary Creature — Zombie", "As this creature transforms into Hollow Folly C66, it becomes a copy of a creature card exiled " +
            "with it, except its name is Hollow Folly C66, it's 4/4, and it's a legendary blue and black Zombie in addition to its other colors and types.", "4", "4"))
    private val soldier = Cards.invent("Road Warden C66", "{W}", "Creature — Human Soldier", "", "1/1")

    // CR 701.27i, f: immediately after transforming it is a Human Soldier Zombie
    @Test
    fun transformsIntoWhatItIsOnceTheAsAbilityApplied() = scenario(players = 3) {
        libraries()
        alice.battlefield(hollow, coven, tally, "Island", "Island", "Swamp", "Swamp", "Swamp")
        alice.graveyard(soldier)
        alice.activates(hollow, x = 1, choosing = listOf(soldier))
        playOut()
        assertEquals("Hollow Folly C66", nowNamed(hollow))
        assertEquals(25, alice.life)
    }

    // CR 701.27f: and a Bear Zombie is no Human and no Soldier
    @Test
    fun transformsIntoANonHuman() = scenario(players = 3) {
        libraries()
        alice.battlefield(hollow, coven, tally, "Island", "Island", "Swamp", "Swamp", "Swamp")
        alice.graveyard(bear)
        alice.activates(hollow, x = 1, choosing = listOf(bear))
        playOut()
        assertEquals(23, alice.life)
    }

    // CR 614.1e, 708.8: likewise "as this creature is turned face up": it is a 7/7 as the ability looks
    @Test
    fun turnedFaceUpWithItsCounters() = scenario(players = 3) {
        val lurker = Cards.invent("Bog Lurker C66", "{4}{G}", "Creature — Crocodile", "Morph {0}\nAs this creature is turned face up, put five +1/+1 counters on it.", "2/2")
        val watcher = Cards.invent("Swell Watcher C66", "{1}{G}", "Enchantment", "Whenever a creature you control with power 5 or greater is turned face up, you gain 4 life.")
        libraries()
        alice.battlefield(watcher)
        alice.battlefield(lurker, faceDown = true)
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(lurker) })
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        playOut()
        assertEquals(listOf(5), counters(lurker))
        assertEquals(24, alice.life)
    }

    // ---- 3. Permanents that transform together

    private val transforms = "Whenever another creature you control transforms, you gain 2 life."
    private fun human(name: String, front: String = "", back: String = "") = Cards.inventFaces("Transform",
        OracleCard(name, "{1}{G}", "Creature — Human Werewolf", front, "2", "2"), OracleCard("$name Howler", null, "Creature — Werewolf", back, "4", "4"))
    private val tracker = human("Old Tracker C66")
    private val caller = human("Pack Caller C66", front = transforms)
    private val elder = human("Pack Elder C66", back = transforms)
    private val moonrise = Cards.invent("Moonrise Call C66", "{2}{R}", "Sorcery", "Transform all Humans.")

    // CR 603.10, 701.27a: after the event the Caller has no abilities any more and the Elder has one, whichever came first
    @Test
    fun whoSeesThemTransformTogether() = listOf(listOf(tracker, caller) to 20, listOf(caller, tracker) to 20, listOf(tracker, elder) to 22, listOf(elder, tracker) to 22)
        .forEach { (there, life) -> scenario(players = 3) {
            libraries()
            alice.battlefield(*there.toTypedArray())
            alice.hand(moonrise)
            alice.castsWithoutCosts(moonrise)
            playOut()
            assertEquals(listOf(1, 1), there.map { state.objOrThrow(card(it)).face })
            assertEquals(life, alice.life, "$there")
        } }

    private fun bound(name: String, front: String = "", back: String = "") = Cards.inventFaces("Transform",
        OracleCard(name, "{1}{G}", "Creature — Human Werewolf", "Daybound\n$front".trim(), "2", "2"),
        OracleCard("$name Howler", null, "Creature — Werewolf", "Nightbound\n$back".trim(), "4", "4"))

    // CR 702.145b, e, 603.10: as day or night falls too
    @Test
    fun whoSeesThemTransformAsNightFalls() {
        val lout = bound("Day Lout C66")
        val dayCaller = bound("Day Caller C66", front = transforms)
        val nightElder = bound("Night Elder C66", back = transforms)
        listOf(listOf(lout, dayCaller) to listOf(20, 22), listOf(dayCaller, lout) to listOf(20, 22),
            listOf(lout, nightElder) to listOf(22, 22), listOf(nightElder, lout) to listOf(22, 22)).forEach { (there, life) -> scenario(players = 3) {
            libraries()
            alice.battlefield(*there.toTypedArray())
            alice.hand(dusk, dawn)
            settle()
            alice.castsWithoutCosts(dusk)
            playOut()
            assertEquals(listOf(1, 1), there.map { state.objOrThrow(card(it)).face })
            assertEquals(life[0], alice.life, "$there by night")
            alice.castsWithoutCosts(dawn)
            playOut()
            assertEquals(listOf(0, 0), there.map { state.objOrThrow(card(it)).face })
            assertEquals(life[1], alice.life, "$there by day")
        } }
    }

    // ---- 4. Day and night transform nothing into a sorcery

    // CR 701.27e, 712.7, 702.145b: the Siege, a copy of a daybound creature, stays as it is (already so before this batch)
    @Test
    fun nightDoesntTransformASiegeIntoASorcery() = scenario {
        val siege = Cards.inventFaces("Transform", OracleCard("Invasion of Fernmoor C66", "{2}{R}{G}", "Battle — Siege", "", defense = "4"),
            OracleCard("Fernmoor Awakening C66", null, "Sorcery", "Draw two cards."))
        val prowler = bound("Dusk Prowler C66")
        val semblance = Cards.invent("Shared Semblance C66", "{1}{U}", "Instant", "Each permanent you control becomes a copy of target creature until end of turn.")
        libraries()
        alice.battlefield(siege, counters = listOf(CounterKind.Defense to 4))
        alice.battlefield(prowler, coven)
        alice.hand(semblance, dusk)
        settle()
        alice.castsWithoutCosts(semblance, target = prowler)
        playOut()
        val before = state.objOrThrow(card(siege)).timestamp
        alice.castsWithoutCosts(dusk)
        playOut()
        assertEquals(0 to before, state.objOrThrow(card(siege)).let { it.face to it.timestamp })
        assertEquals(1, state.objOrThrow(card(prowler)).face)
    }

    // ---- 5. Votes given before a player left

    private val moot = Cards.invent("Moot of Banners C66", "{1}{W}{W}", "Sorcery",
        "Starting with you, each player votes for a nonland permanent you don't control. Exile each permanent with the most votes or tied for most votes.")

    private fun Scenario.mootIsCalled() {
        libraries()
        bob.battlefield(ox)
        carol.battlefield(bear, hawk)
        alice.hand(moot)
        alice.castsWithoutCosts(moot)
        allPass()
    }
    private fun Scenario.votesSoFar() = state.pending!!.voting!!.votes.map { it.voter to it.choice }

    // CR 701.38a, 800.4i: Bob's vote stays, and stays his
    @Test
    fun theVoteOfAPlayerWhoLeftStands() = scenario(players = 3) {
        mootIsCalled()
        alice.chooses(bear)
        bob.chooses(hawk)
        perform(Input.Concede(bob.id))
        assertEquals(carol.id, pending!!.player)
        assertEquals(listOf(alice.id to card(bear), bob.id to card(hawk)), votesSoFar())
        assertEquals(listOf(alice.id, bob.id, carol.id), state.pending!!.voting!!.voters)
        carol.chooses(hawk)
        assertNull(pending)
        assertEquals(listOf(Zone.Battlefield, Zone.Exile), listOf(zoneOf(bear), zoneOf(hawk)))
    }

    // CR 701.38a: a vote for what left with Bob stands too: Alice doesn't vote again, and the Ox had the most votes
    @Test
    fun aVoteForWhatLeftStands() = scenario(players = 3) {
        mootIsCalled()
        alice.chooses(ox)
        bob.chooses(ox)
        perform(Input.Concede(bob.id))
        assertEquals(carol.id, pending!!.player)
        assertEquals(setOf(card(bear), card(hawk)), decision<Decision.ChooseObjects>().options.toSet())
        carol.chooses(bear)
        assertNull(pending)
        assertEquals(listOf(Zone.Battlefield, Zone.Battlefield), listOf(zoneOf(bear), zoneOf(hawk)))
    }

    // CR 800.4a: who leaves before voting doesn't vote, and each of the others still does, once
    @Test
    fun aPlayerWhoLeavesInsteadOfVotingDoesnt() = scenario(players = 4) {
        dave.battlefield(elk)
        mootIsCalled()
        alice.chooses(bear)
        perform(Input.Concede(bob.id))
        assertEquals(carol.id, pending!!.player)
        assertEquals(listOf(alice.id, carol.id, dave.id), state.pending!!.voting!!.voters)
        carol.chooses(elk)
        dave.chooses(elk)
        assertNull(pending)
        assertEquals(listOf(Zone.Battlefield, Zone.Exile), listOf(zoneOf(bear), zoneOf(elk)))
    }

    // CR 800.4i: and so when a second player leaves after voting
    @Test
    fun votesStandWhenAnotherLeavesToo() = scenario(players = 4) {
        dave.battlefield(elk, rock)
        mootIsCalled()
        alice.chooses(rock)
        bob.chooses(elk)
        perform(Input.Concede(bob.id))
        carol.chooses(elk)
        perform(Input.Concede(carol.id))
        assertEquals(dave.id, pending!!.player)
        assertEquals(listOf(alice.id to card(rock), bob.id to card(elk), carol.id to card(elk)), votesSoFar())
        dave.chooses(rock)
        assertNull(pending)
        assertEquals(listOf(Zone.Exile, Zone.Exile), listOf(zoneOf(rock), zoneOf(elk)))
    }

    // ---- 6. A meld ability whose permanent is gone

    private val briseis = OracleCard("Briseis, Dread Voice C66", null, "Legendary Creature — Eldrazi Angel", "Flying", "9", "10")
    private val gilda = Cards.inventFaces("Meld:Brunhild, Fading Star C66", OracleCard("Gilda, Shattered Edge C66", "{3}{W}", "Legendary Creature — Angel Horror",
        "At the beginning of your end step, if you both own and control Gilda and a creature named Brunhild, Fading Star C66, exile them, then meld them into Briseis, Dread Voice C66.",
        "4", "3"), briseis)
    private val brunhild = Cards.inventFaces("Meld:Gilda, Shattered Edge C66",
        OracleCard("Brunhild, Fading Star C66", "{5}{W}{W}", "Legendary Creature — Angel Horror", "", "5", "7"), briseis)
    private val hamlet = OracleCard("Harrow, Squirming Hamlet C66", null, "Legendary Creature — Eldrazi Ooze", "Trample", "7", "4")
    private val ramparts = Cards.inventFaces("Meld:Harrow Garrison C66", OracleCard("Harrow Ramparts C66", null, "Land",
        "{T}: Add {C}.\n{3}{R}{R}, {T}: If you both own and control this land and a creature named Harrow Garrison C66, exile them, then meld them into Harrow, Squirming Hamlet C66."), hamlet)
    private val garrison = Cards.inventFaces("Meld:Harrow Ramparts C66", OracleCard("Harrow Garrison C66", "{2}{R}", "Creature — Human Soldier", "", "3", "3"), hamlet)

    // CR 109.4, 603.4, 702.26b: nobody controls Gilda once she left, and phased out she doesn't exist: Brunhild stays
    @Test
    fun thePartnerStaysWhenThisOneIsGone() = listOf(slay, fade).forEach { answer -> scenario(players = 3) {
        libraries()
        alice.battlefield(gilda, brunhild)
        bob.hand(answer)
        advanceTo(TurnStep.End)
        assertEquals(1, state.stack.size)
        alice.passes()
        bob.castsWithoutCosts(answer, target = gilda)
        playOut()
        assertEquals(Zone.Battlefield, zoneOf(brunhild), answer)
        assertEquals("Brunhild, Fading Star C66", nowNamed(brunhild))
    } }

    // CR 109.4, 608.2c: the land's ability resolves and does nothing
    @Test
    fun thePartnerStaysWhenTheLandIsGone() = listOf(slay, fade).forEach { answer -> scenario(players = 3) {
        libraries()
        alice.battlefield(ramparts, garrison, *Array(5) { "Mountain" })
        bob.hand(answer)
        alice.activates(ramparts, ability = 1)
        alice.passes()
        bob.castsWithoutCosts(answer, target = ramparts)
        playOut()
        assertEquals(Zone.Battlefield, zoneOf(garrison), answer)
    } }

    // ---- 7. "When it connives this way"

    private val broker = Cards.invent("Rumor Broker C66", "{2}{U}", "Creature — Human Rogue",
        "{X}{U}, {T}: Target creature you control connives X. When it connives this way, you gain 3 life.", "1/3")
    private val fixer = Cards.invent("Quiet Fixer C66", "{1}{B}", "Creature — Human Rogue",
        "When this creature enters, up to one target creature you control connives. When it connives this way, each opponent loses 2 life.", "1/1")

    // CR 701.50e, 603.12: conniving 0 is no event
    @Test
    fun connivingZeroTriggersNothing() = listOf(0 to 20, 1 to 23).forEach { (x, life) -> scenario(players = 3) {
        libraries()
        alice.battlefield(broker, bear, "Island", "Island")
        alice.activates(broker, target = bear, x = x)
        playOut("Island")
        assertEquals(life, alice.life, "X = $x")
    } }

    // CR 603.12: with no target nothing connived; with one, each opponent loses 2 life
    @Test
    fun nothingConnivesWithoutATarget() = listOf(false to 20, true to 18).forEach { (targets, life) -> scenario(players = 3) {
        libraries()
        alice.battlefield(bear)
        alice.hand(fixer)
        alice.castsWithoutCosts(fixer)
        allPass()
        answer(Answer.Targets(if (targets) listOf(target(bear)) else emptyList()))
        playOut("Island")
        assertEquals(listOf(life, life), listOf(bob.life, carol.life))
    } }

    // CR 614.5, 603.12: it connived as the replacement's instructions say
    @Test
    fun aConniveAfterAReplacementIsOne() = scenario(players = 3) {
        val ledger = Cards.invent("Clean Ledger C66", "{1}{U}", "Enchantment", "If a creature you control would connive, instead you draw a card, then that creature connives.")
        libraries()
        alice.battlefield(ledger, broker, bear, "Island", "Island")
        alice.activates(broker, target = bear, x = 1)
        playOut()
        // the discard, among cards drawn during this same resolution
        answer(Answer.Objects(decision<Decision.ChooseObjects>().options.take(1)))
        playOut()
        assertEquals(1, state.cardsIn(Zone.Hand, alice.id).size)
        assertEquals(23, alice.life)
    }

    // ---- 8. Incubate X twice

    // CR 107.3i, 608.2h: the first Incubator doesn't count for the second (already so before this batch)
    @Test
    fun bothIncubatorsGetTheSameCounters() = scenario(players = 3) {
        val brood = Cards.invent("Foundry Brood C66", "{3}{W}", "Sorcery", "Incubate X twice, where X is the number of artifacts you control.")
        libraries()
        alice.battlefield(rock, rock)
        alice.hand(brood)
        alice.castsWithoutCosts(brood)
        playOut()
        assertEquals(listOf(2, 2), counters("Incubator Token"))
    }

    // ---- 9. "Is your Ring-bearer"

    private val ring = Cards.invent("Whisper of the Ring C66", "{B}", "Instant", "The Ring tempts you.")
    private val gorthaur = Cards.invent("Gorthaur, Necromancer C66", "{3}{B}{B}", "Legendary Creature — Avatar Horror", "Whenever Gorthaur attacks, exile target creature card " +
        "from your graveyard. Create a tapped and attacking token that's a copy of that card, except it's a 3/3 black Wraith with menace. At the beginning of the next end step, " +
        "exile that token unless Gorthaur is your Ring-bearer.", "3/4")

    // CR 701.54e, 702.26b: on the battlefield under your control, or it isn't
    @Test
    fun onlyACreatureOnTheBattlefieldIsYourRingBearer() = listOf(null to 1, slay to 0, fade to 0).forEach { (answer, tokens) -> scenario(players = 3) {
        libraries()
        alice.battlefield(gorthaur)
        alice.graveyard(elk)
        alice.hand(ring)
        answer?.let { bob.hand(it) }
        alice.castsWithoutCosts(ring)
        playOut(gorthaur)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(gorthaur, defender = "carol")
        playOut(elk, "carol") // the token attacks her too
        assertEquals(1, state.battlefield.count { state.objOrThrow(it).isToken })
        if (answer != null) {
            alice.passes()
            bob.castsWithoutCosts(answer, target = gorthaur)
            playOut()
        }
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(tokens, state.battlefield.count { state.objOrThrow(it).isToken }, "$answer")
    } }

    // ---- 10. Discover X

    // CR 701.57a, 608.2h: X is 7 for the whole discover, though the library is smaller once cards are exiled (already so before this batch)
    @Test
    fun discoverUsesOneNumber() = scenario(players = 3) {
        val warden = Cards.invent("Nest Warden C66", "{2}{G}", "Creature — Elf Scout",
            "Whenever another creature you control enters, you may discover X, where X is that creature's toughness.", "1/1")
        val behemoth = Cards.invent("Tome Behemoth C66", "{4}{G}", "Creature — Beast", "Tome Behemoth C66's power and toughness are each equal to the number of cards in your library.", "*/*")
        val find = Cards.invent("Long Winter Tale C66", "{5}{G}", "Sorcery", "You gain 6 life.")
        bob.library("Island"); carol.library("Island")
        alice.library("Forest", "Forest", "Forest", find, "Forest", "Forest", "Forest")
        alice.battlefield(warden)
        alice.hand(behemoth)
        alice.castsWithoutCosts(behemoth)
        playOut()
        assertEquals(26, alice.life)
        assertEquals(Zone.Graveyard, zoneOf(find))
    }
}
