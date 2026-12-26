package arcanum.engine.sets.reaudit5

import arcanum.api.Ability
import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.mutate.Mutate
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
 * Comprehensive Rules review fixes, lane 5 batch 24: manifesting and cloaking what can't enter the battlefield (CR 701.40f, 701.58f, 614.17d),
 * manifest dread (CR 701.62), evidence 0 (CR 701.59a), several permanents enduring (CR 701.63a) and airbending copies and merged permanents
 * (CR 701.65). Each scenario fails before its fix unless its comment says otherwise. The cards are invented, with real cards' wordings.
 */
class Reaudit5CrFixes24ScenariosTest {
    private val bear = Cards.invent("Thicket Bear C24", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Gravel Ogre C24", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val idol = Cards.invent("Dull Idol C24", "{2}", "Artifact", "")
    private val zap = Cards.invent("Spark Zap C24", "{R}", "Instant", "Spark Zap C24 deals 2 damage to any target.")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private fun Scenario.faceDown(player: ScenarioPlayer) = state.battlefield.map { state.objOrThrow(it) }.filter { it.faceDown && view()[it.id]?.controller == player.id }
    private fun Scenario.top(player: ScenarioPlayer) = state.objOrThrow(state.player(player.id).library.first()).definition.faces.first().name
    private fun Scenario.names(zone: List<arcanum.engine.state.ObjectId>) = zone.map { state.objOrThrow(it).definition.faces.first().name }.sorted()

    // ---- 1. Entering face down, a card is judged as the 2/2 creature it will be (CR 701.58a, 614.12)

    private val shroud = Cards.invent("Shrouding Rite C24", "{2}{U}", "Sorcery", "Cloak the top card of your library.")
    private val warden = Cards.invent("Toll Gate Warden C24", "{1}{W}", "Enchantment", "Creatures your opponents control enter tapped.")
    private val clamps = Cards.invent("Rust Clamps C24", "{1}{W}", "Enchantment", "Artifacts your opponents control enter tapped.")

    // Not a fix: done by an earlier batch
    @Test
    fun aCloakedLandEntersAsACreature() = scenario(players = 3) {
        bob.battlefield(warden)
        alice.hand(shroud)
        alice.library("Forest", "Island")
        alice.castsWithoutCosts(shroud)
        playOut()
        assertTrue(faceDown(alice).single().tapped)
    }

    // Not a fix: done by an earlier batch
    @Test
    fun aCloakedArtifactCardEntersAsNoArtifact() = scenario(players = 3) {
        bob.battlefield(clamps)
        alice.hand(shroud)
        alice.library(idol, "Island")
        alice.castsWithoutCosts(shroud)
        playOut()
        assertTrue(!faceDown(alice).single().tapped)
    }

    // ---- 2. Evidence 0 (CR 701.59a)

    private val autopsy = Cards.invent("Hurried Autopsy C24", "{2}{B}{G}", "Instant", """
        As an additional cost to cast this spell, collect evidence X, where X is the total mana value of the permanents this spell targets.
        Destroy up to one target artifact, up to one target creature, up to one target enchantment, and up to one target planeswalker.
    """)
    private val summon = Cards.invent("Wisp Calling C24", "{W}", "Sorcery", "Create a 1/1 white Spirit creature token.")

    private fun Scenario.autopsyOnASpirit() {
        alice.battlefield("Swamp", "Swamp", "Forest", "Forest")
        alice.hand(autopsy)
        bob.hand(summon)
        bob.castsWithoutCosts(summon)
        playOut()
        alice.casts(autopsy, target = "Spirit Token")
    }

    private fun Scenario.payMana() {
        while (pending is Decision.ManaPayment) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
    }

    // CR 701.59a: with an empty graveyard exiling no cards collects evidence 0, and nothing is asked
    @Test
    fun evidenceZeroFromAnEmptyGraveyard() = scenario(players = 3) {
        autopsyOnASpirit()
        payMana()
        assertNull(pending)
        playOut()
        assertEquals(emptyList(), state.battlefield.filter { state.objOrThrow(it).token })
        assertEquals(listOf("Hurried Autopsy C24"), names(state.player(alice.id).graveyard))
    }

    // CR 701.59a: any number of cards, none too
    @Test
    fun evidenceZeroNeedsNoCardOfTheGraveyard() = scenario(players = 3) {
        alice.graveyard(ogre)
        autopsyOnASpirit()
        assertEquals(0, assertIs<Decision.ChooseObjects>(pending).min)
        answer(Answer.Objects(emptyList()))
        payMana()
        playOut()
        assertEquals(emptyList(), state.battlefield.filter { state.objOrThrow(it).token })
        expect { alice.graveyard has ogre }
    }

    private val desk = Cards.invent("Bare Desk C24", "{1}", "Artifact", "{T}, Collect evidence 0: Add {B}.")
    private val watcher = Cards.invent("Lax Watcher C24", "{1}{W}", "Creature — Human", "Ward—Collect evidence 0.", "2/2")

    // CR 701.59a: a mana ability's evidence 0 takes no card, with an empty graveyard and with cards in it
    @Test
    fun evidenceZeroOfAManaAbilityTakesNoCard() = listOf(false, true).forEach { cards ->
        scenario(players = 3) {
            alice.battlefield(desk)
            if (cards) alice.graveyard(ogre)
            alice.hand(Cards.invent("Dim Errand C24", "{B}", "Sorcery", "You gain 1 life."))
            perform(arcanum.engine.input.Input.Cast(alice.id, card("Dim Errand C24")))
            val use = decision<Decision.ManaPayment>().options.filterIsInstance<arcanum.engine.decision.ManaUse.Ability>().single()
            assertEquals(listOf<Answer>(Answer.Objects(emptyList())), use.answers)
            answer(Answer.ManaPayment(listOf(use)))
            assertEquals(emptyList(), state.exile)
        }
    }

    // CR 701.59a, 118.12: a cost paid as something resolves too
    @Test
    fun evidenceZeroOfWardTakesNoCard() = scenario(players = 3) {
        bob.battlefield(watcher)
        alice.battlefield("Mountain")
        alice.graveyard(ogre)
        alice.hand(zap)
        alice.casts(zap, target = watcher)
        payMana()
        while (pending == null) passPriority()
        assertIs<Decision.May>(pending)
        answer(Answer.YesNo(true))
        assertEquals(0, assertIs<Decision.ChooseObjects>(pending).min)
        answer(Answer.Objects(emptyList()))
        playOut()
        expect {
            alice.graveyard has ogre
            bob.graveyard has watcher
        }
    }

    // ---- 3, 5. What can't enter the battlefield is judged as it would exist there (CR 614.17d, 701.40f, 701.58f)

    private val cage = Cards.invent("Grave Lock C24", "{1}", "Artifact", "Creature cards in graveyards and libraries can't enter the battlefield.")
    private val runestone = Cards.invent("Weary Runestone C24", "{2}", "Artifact", "Nonland permanent cards in graveyards and libraries can't enter the battlefield.")
    private val veil = Cards.invent("Veiled Arrival C24", "{1}{U}", "Sorcery", "Manifest the top card of your library.")

    @Test
    fun aLandCantBeCloakedWhenCreatureCardsCantEnter() = scenario(players = 3) {
        bob.battlefield(cage)
        alice.hand(shroud)
        alice.library("Island", bear)
        alice.castsWithoutCosts(shroud)
        playOut()
        assertEquals(emptyList(), faceDown(alice))
        assertEquals("Island", top(alice))
    }

    @Test
    fun aLandCantBeManifestedWhenNonlandPermanentCardsCantEnter() = scenario(players = 3) {
        bob.battlefield(runestone)
        alice.hand(veil)
        alice.library("Island", bear)
        alice.castsWithoutCosts(veil)
        playOut()
        assertEquals(emptyList(), faceDown(alice))
        assertEquals("Island", top(alice))
    }

    private val fetch = Cards.invent("Path Seeking C24", "{1}{G}", "Sorcery", "Search your library for a basic land card, put it onto the battlefield, then shuffle.")
    private val sunlord = Cards.invent("Dormant Sunlord C24", "{3}{W}", "Legendary Enchantment Creature — God",
        "Indestructible\nAs long as your devotion to white is less than five, Dormant Sunlord C24 isn't a creature.", "5/5")
    private val rouse = Cards.invent("Rousing Call C24", "{3}{B}", "Sorcery", "Return target creature card from your graveyard to the battlefield.")

    // CR 614.17d: a land entering face up isn't a creature. Not a fix
    @Test
    fun aLandStillEntersFaceUp() = scenario(players = 3) {
        bob.battlefield(cage)
        alice.hand(fetch)
        alice.library("Forest", bear)
        alice.castsWithoutCosts(fetch)
        playOut("Forest")
        expect { alice.battlefield has "Forest" }
    }

    // CR 614.17d: "continuous effects from the permanent's own static abilities": there it wouldn't be a creature, so it can enter
    @Test
    fun aCreatureCardThatWouldBeNoCreatureThereCanEnter() = scenario(players = 3) {
        bob.battlefield(cage)
        alice.hand(rouse)
        alice.graveyard(sunlord, bear)
        alice.castsWithoutCosts(rouse, target = sunlord)
        playOut()
        expect { sunlord.zone shouldBe Zone.Battlefield }
    }

    // Not a fix
    @Test
    fun aCreatureCardCantEnter() = scenario(players = 3) {
        bob.battlefield(cage)
        alice.hand(rouse)
        alice.graveyard(bear)
        alice.castsWithoutCosts(rouse, target = bear)
        playOut()
        expect { bear.zone shouldBe Zone.Graveyard }
    }

    // ---- 4, 5. Manifest dread: every card looked at and not manifested goes to the graveyard (CR 701.62a, 701.40f)

    private val dread = Cards.invent("Dread Visit C24", "{1}{B}", "Sorcery", "Manifest dread.")

    private fun dreadUnderTheCage(chosen: String) = scenario(players = 3) {
        bob.battlefield(cage)
        alice.hand(dread)
        alice.library(bear, zap, "Island")
        alice.castsWithoutCosts(dread)
        playOut(chosen)
        assertEquals(emptyList(), faceDown(alice))
        assertEquals(listOf(dread, bear, zap).sorted(), names(state.player(alice.id).graveyard))
        assertEquals("Island", top(alice))
    }

    @Test
    fun aChosenCreatureThatCantEnterGoesToTheGraveyard() = dreadUnderTheCage(bear)

    @Test
    fun aChosenInstantCantEnterEither() = dreadUnderTheCage(zap)

    // ---- 6. A card exiled instead wasn't put into the graveyard this way (CR 701.62b, 614.6)

    private val analyst = Cards.invent("Occult Reader C24", "{1}{U}", "Creature — Human Detective",
        "Whenever you manifest dread, put a card you put into your graveyard this way into your hand.", "1/3")
    private val leyline = Cards.invent("Hollow Leyline C24", "{2}{B}{B}", "Enchantment", "If a card would be put into an opponent's graveyard from anywhere, exile it instead.")

    @Test
    fun aCardExiledInsteadIsntPutIntoTheGraveyardThisWay() = scenario(players = 3) {
        bob.battlefield(leyline)
        alice.battlefield(analyst)
        alice.hand(dread)
        alice.library(bear, zap, "Island")
        alice.castsWithoutCosts(dread)
        playOut(bear, zap)
        assertEquals(1, faceDown(alice).size)
        expect { card(zap).zone shouldBe Zone.Exile }
        assertEquals(0, state.player(alice.id).hand.size)
    }

    // ---- 7. Each permanent endures by itself (CR 701.63a)

    private val rally = Cards.invent("Kin Rally C24", "{1}{W}", "Sorcery", "Each creature you control endures 1.")
    private val trial = Cards.invent("Common Trial C24", "{1}{W}", "Sorcery", "Each creature endures 1.")

    private fun Scenario.endures(player: ScenarioPlayer, name: String, option: String) {
        val d = assertIs<Decision.ChooseOption>(pending)
        assertEquals(player.id, d.player)
        assertEquals(card(name), d.source)
        answer(Answer.Option(option))
    }

    private fun Scenario.spirits(player: ScenarioPlayer) = state.battlefield.count { state.objOrThrow(it).token && view()[it]?.controller == player.id }

    @Test
    fun eachCreatureEnduresByItself() = scenario(players = 3) {
        alice.battlefield(bear, ogre, "Forest", mourner)
        alice.hand(rally)
        alice.castsWithoutCosts(rally)
        allPass()
        endures(alice, bear, "Spirit token")
        endures(alice, ogre, "+1/+1 counters")
        endures(alice, mourner, "Spirit token")
        assertNull(pending)
        assertEquals(2, spirits(alice))
        expect {
            ogre.counters(p1p1) shouldBe 1
            bear.counters(p1p1) shouldBe 0
            mourner.counters(p1p1) shouldBe 0
        }
    }

    // CR 101.4, 701.63a: each creature's controller chooses, in APNAP order
    @Test
    fun eachControllerChoosesForTheirs() = scenario(players = 3) {
        alice.battlefield(bear)
        bob.battlefield(ogre)
        carol.battlefield(mourner)
        alice.hand(trial)
        alice.castsWithoutCosts(trial)
        allPass()
        endures(alice, bear, "+1/+1 counters")
        endures(bob, ogre, "Spirit token")
        endures(carol, mourner, "Spirit token")
        assertEquals(listOf(0, 1, 1), players.map { spirits(it) })
        expect { bear.counters(p1p1) shouldBe 1 }
    }

    private val mourner = Cards.invent("Wake Keeper C24", "{1}{W}", "Creature — Human Cleric", "", "1/1")
    private val still = Cards.invent("Hush of Growth C24", "{2}{W}", "Enchantment", "Counters can't be put on artifacts, creatures, enchantments, or lands.")
    private val vigor = Cards.invent("Lone Vigor C24", "{1}{W}", "Creature — Dog Soldier", "When this creature enters, it endures 2.", "1/2")

    // CR 701.63a: the Spirit is created unless the counters are put on it: none can be
    @Test
    fun aSpiritIsCreatedWhenNoCounterCanBePut() = scenario(players = 3) {
        bob.battlefield(still)
        alice.hand(vigor)
        alice.castsWithoutCosts(vigor)
        playOut(options = listOf("+1/+1 counters"))
        assertEquals(1, spirits(alice))
        expect { vigor.counters(p1p1) shouldBe 0 }
    }

    // ---- 8. A copy of a spell can be airbent (CR 701.65a, b, 707.10a)

    private val lesson = Cards.invent("Gust Lesson C24", "{1}{W}", "Instant", "Airbend up to one target creature or spell.")
    private val nomad = Cards.invent("Four Winds Nomad C24", "{1}{W}", "Creature — Human Monk", "Whenever you waterbend, earthbend, firebend, or airbend, draw a card.", "1/1")
    private val twin = Cards.invent("Mirrored Words C24", "{U}", "Instant", "Copy target instant or sorcery spell.")

    @Test
    fun aCopyOfASpellIsAirbent() = scenario(players = 3) {
        alice.battlefield(nomad, "Plains", "Plains")
        alice.library("Island", "Island")
        alice.hand(lesson)
        bob.hand(zap, twin)
        bob.castsWithoutCosts(zap, target = "alice")
        bob.castsWithoutCosts(twin, target = zap)
        allPass()
        (pending as? Decision.May)?.let { answer(Answer.YesNo(false)) }
        val copy = state.stack.single { state.obj(it) == null }
        val before = state.player(alice.id).hand.size
        alice.casts(lesson)
        val d = assertIs<Decision.Targets>(pending)
        answer(Answer.Targets(d.options.filter { it == arcanum.engine.state.TargetRef.Object(copy) }))
        payMana()
        allPass()
        assertTrue(copy !in state.stack)
        playOut()
        assertEquals(18, state.player(alice.id).life)
        assertEquals(before, state.player(alice.id).hand.size, "the Lesson left the hand, a card was drawn")
    }

    // ---- 9. Each card of a merged permanent may be cast for {2} (CR 701.65a, 731.3)

    private val mauler = Cards.invent("Mossback Mauler C24", "{3}{G}", "Creature — Beast", "Mutate {G}", "4/4")

    private fun Scenario.airbendMerged(under: String) {
        val way = CastWay(alternative = view()[card(mauler)]!!.characteristics!!.abilities.first { inst ->
            (inst.ability as? Ability.Static)?.mechanics?.any { it is Mechanic.AlternativeCost } == true }.origin)
        alice.casts(mauler, way = way, target = under)
        allPass()
        answer(Answer.Option(Mutate.ON_TOP))
        alice.castsWithoutCosts(lesson, target = mauler)
        playOut()
    }

    private fun Scenario.castableForTwo(name: String) {
        assertEquals(Zone.Exile, state.objOrThrow(card(name)).zone)
        assertTrue(state.effects.values.any { e -> card(name) in e.locked.orEmpty() && e.mechanics.any { it is Mechanic.MayPlay } }, name)
    }

    // Not a fix: done by an earlier batch
    @Test
    fun bothCardsOfAMergedPermanentMayBeCast() = scenario(players = 3) {
        alice.battlefield(bear, "Forest")
        alice.hand(mauler, lesson)
        airbendMerged(bear)
        castableForTwo(bear)
        castableForTwo(mauler)
    }

    // Not a fix: done by an earlier batch
    @Test
    fun theCardMergedWithATokenMayBeCast() = scenario(players = 3) {
        alice.battlefield("Forest")
        alice.hand(summon, mauler, lesson)
        alice.castsWithoutCosts(summon)
        playOut()
        airbendMerged("Spirit Token")
        castableForTwo(mauler)
    }
}
