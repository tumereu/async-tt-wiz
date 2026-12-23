package arcanum.engine.sets.war

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * WAR fixes, round 2, played with invented cards: "that player" in a spell is a player the spell named before (the destroyed creature's
 * controller, each opponent in turn), and "sacrifice it if … When you do" triggers only when it was sacrificed.
 */
class WarFixes2ScenariosTest {
    private val verdict = Cards.invent("Wfx Gallows Verdict", "{5}{B}", "Instant",
        "Destroy target creature an opponent controls. Each other creature that player controls gets -2/-0 until end of turn.")
    private val gale = Cards.invent("Wfx Tidewrath Gale", "{2}{G}", "Sorcery",
        "Wfx Tidewrath Gale deals damage to each opponent equal to the number of Islands that player controls.")
    private val study = Cards.invent("Wfx Spatter Study", "{B}{R}", "Enchantment", """
        When this enchantment enters, it deals 3 damage to target creature an opponent controls.
        Whenever one or more creatures die, mill a card and put a bloodstain counter on this enchantment. Then sacrifice it if it has five or more bloodstain counters on it. When you do, return target creature card from your graveyard to your hand.
    """)
    private val nunchaku = Cards.invent("Wfx Chain Nunchaku", "{2}{G}", "Artifact — Equipment", """
        When this Equipment enters, attach it to target creature you control. When you do, equipped creature fights up to one target creature an opponent controls. (Each deals damage equal to its power to the other.)
        Equipped creature gets +1/+1 and has trample.
        Equip {3} ({3}: Attach to target creature you control. Equip only as a sorcery.)
    """)
    private val claim = Cards.invent("Wfx Sudden Claim", "{2}{U}", "Instant", "Gain control of target permanent until end of turn.")
    private val warden = Cards.invent("Wfx Dream Warden", "{1}{U}{B}", "Enchantment",
        "Spells and abilities your opponents control can't cause their controller to search their library.")
    private val trail = Cards.invent("Wfx Wanderer's Trail", "{2}{G}", "Instant",
        "Search your library for a basic land card or Town card, put it onto the battlefield tapped, then shuffle. When you search your library this way, put a +1/+1 counter on target creature you control.")
    private val bloodstain = CounterKind.Named("bloodstain")
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    // CR 608.2c, 608.2h: "that player" is the opponent who controlled the destroyed creature, found as it last existed: Bob borrowed the elf
    // from Carol, so Bob's giant gets -2/-0 and Carol's ogre (the elf's owner's) doesn't, nor Alice's bear
    @Test
    fun gallowsVerdictWeakensTheDestroyedCreaturesControllersOthers() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp", Plain.bear)
        bob.battlefield(Plain.giant)
        carol.battlefield(Plain.elf, Plain.ogre)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(Plain.elf), duration = Duration.Indefinitely)
        alice.hand(verdict)
        alice.casts(verdict, target = Plain.elf)
        playOut()
        expect {
            carol.graveyard has Plain.elf
            Plain.giant.power shouldBe 3
            Plain.giant.toughness shouldBe 5
            Plain.ogre.power shouldBe 3
            Plain.bear.power shouldBe 2
        }
    }

    // CR 608.2c, 608.2e: each opponent is dealt damage by the Islands they control, all at once; the caster's own Islands count for nobody
    @Test
    fun tidewrathGaleCountsEachOpponentsIslands() = scenario(players = 3) {
        alice.battlefield("Forest", "Forest", "Forest", "Island", "Island", "Island")
        bob.battlefield("Island", "Island")
        carol.battlefield("Island", "Forest")
        alice.hand(gale)
        alice.casts(gale)
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 19
        }
    }

    // CR 603.12, 701.3b: the Equipment gone before its enters trigger resolves is attached to nothing: no attach, no event, so no reflexive
    // trigger and no fight target asked; the trigger's own target (the ogre, the lone one) is chosen without asking
    @Test
    fun chainNunchakuGoneBeforeItsTriggerAttachesNothingAndTriggersNothing() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", Plain.ogre)
        alice.hand(nunchaku)
        bob.battlefield(Plain.bear)
        alice.casts(nunchaku)
        resolve()
        assertTrue(state.stack.isNotEmpty())
        move(nunchaku, Zone.Graveyard)
        resolve()
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        expect {
            alice.graveyard has nunchaku
            bob.battlefield has Plain.bear
            Plain.ogre.power shouldBe 3
        }
    }

    // CR 603.12, 701.21a: once Bob controls the enchantment (he took it in response), Alice's trigger can't sacrifice it (a player sacrifices
    // only what they control): nothing sacrificed, no reflexive trigger, the creature card stays in her graveyard; the fifth counter still goes
    // on it (CR 603.3a: the triggered ability stays Alice's)
    @Test
    fun spatterStudyReturnsNothingOnceAnotherPlayerControlsIt() = scenario(players = 3) {
        alice.battlefield(study, counters = listOf(bloodstain to 4))
        alice.battlefield("Mountain")
        alice.graveyard(Plain.giant)
        alice.library("Island", "Island")
        carol.battlefield(Plain.elf)
        alice.hand(Plain.shock)
        bob.hand(claim)
        alice.casts(Plain.shock, target = Plain.elf)
        resolve()
        // the trigger waits; in response Bob takes the enchantment
        bob.castsWithoutCosts(claim, target = study)
        resolve()
        playOut(Plain.giant)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        expect {
            study.counters(bloodstain) shouldBe 5
            study.controller shouldBe bob.id
            study.zone shouldBe Zone.Battlefield
            alice.graveyard has Plain.giant
            alice.library.size shouldBe 1
        }
    }

    // CR 603.12, 101.2: Bob's warden stops Alice's spell from making her search her library, so she doesn't search it and "When you search
    // your library this way" doesn't trigger: no counter, the Forest stays in her library; with 3 players
    @Test
    fun wanderersTrailTriggersNothingWhenItsSearchIsForbidden() = scenario(players = 3) {
        alice.battlefield(Plain.bear, "Forest", "Forest", "Forest")
        alice.library("Forest", Plain.ogre)
        bob.battlefield(warden)
        alice.hand(trail)
        alice.casts(trail)
        playOut("Forest", Plain.bear)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        expect {
            Plain.bear.counters(p1p1) shouldBe 0
            alice.library.size shouldBe 2
        }
    }

    // CR 603.12, 701.23b: a search that finds nothing still searched the library: the counter goes on
    @Test
    fun wanderersTrailTriggersWhenItsSearchFindsNothing() = scenario {
        alice.battlefield(Plain.bear, "Forest", "Forest", "Forest")
        alice.library(Plain.ogre)
        alice.hand(trail)
        alice.casts(trail)
        playOut(Plain.bear)
        expect {
            Plain.bear.counters(p1p1) shouldBe 1
            alice.library.size shouldBe 1
        }
    }
}
