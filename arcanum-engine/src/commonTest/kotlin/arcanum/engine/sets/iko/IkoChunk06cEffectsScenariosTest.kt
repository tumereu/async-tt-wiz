package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.spm.playOut
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** IKO chunk 06c: all counters removed from the creature an enters trigger targeted, permanent cards with different names returned from
 * the graveyard, the defending player's sacrifice of a creature blocking a menace attacker, an opponent's pick among searched cards before
 * the rest are cast free, a cast trigger for another spell that has flash, a planeswalker's optional discard dealing the card's mana value. */
class IkoChunk06cEffectsScenariosTest {
    private val leech = Cards.invent("Draining Lamprey", "{5}{B}", "Creature — Leech", """
        Flash
        When Draining Lamprey enters, target creature an opponent controls gets -2/-2 until end of turn. Remove all counters from that creature.
    """, "5/2")
    private val eerie = Cards.invent("Eldritch Culmination", "{W}{W}{B}{B}{B}{G}{G}", "Sorcery",
        "Return any number of permanent cards with different names from your graveyard to the battlefield.")
    private val raptor = Cards.invent("Maze Prowler Saurian", "{B}{R}", "Creature — Nightmare Dinosaur", """
        Menace
        Whenever a creature you control with menace becomes blocked, defending player sacrifices a creature of their choice that's blocking it.
        {B}{R}: Creatures you control with menace get +1/+0 until end of turn.
    """, "2/2")
    private val emergent = Cards.invent("Surging Culmination", "{B}{B}{G}{G}{G}{U}{U}", "Sorcery", """
        Search your library for up to three monocolored cards with different names and exile them. An opponent chooses one of those cards. Shuffle that card into your library. You may cast the other cards without paying their mana costs. Exile Surging Culmination.
    """)
    private val wisp = Cards.invent("Slipwraith", "{U}{B}{B}", "Creature — Elemental Nightmare", """
        Flash
        Whenever you cast another spell that has flash, you draw a card and each opponent loses 1 life.
    """, "3/2")
    private val orsa = Cards.invent("Orsa of the Elder Road", "{1}{U}{R}{W}", "Legendary Planeswalker — Orsa", """
        [+1]: You gain 2 life. Add {U}, {R}, or {W}. Spend this mana only to cast a noncreature spell.
        [−2]: Draw a card, then you may discard a card. When you discard a nonland card this way, Orsa deals damage equal to that card's mana value to target creature or planeswalker.
        [−6]: You get an emblem with "Whenever you cast a noncreature spell, this emblem deals 2 damage to any target."
    """)

    private val toad = Cards.invent("Iko6c Swollen Toad", "{1}{G}", "Creature — Frog", "", "2/4")
    private val rat = Cards.invent("Iko6c Bog Rat", "{B}", "Creature — Rat", "", "1/1")
    private val bear = Cards.invent("Iko6c Grove Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val elk = Cards.invent("Iko6c Meadow Elk", "{1}{G}", "Creature — Elk", "", "2/2")
    private val crab = Cards.invent("Iko6c Tide Crab", "{1}{U}", "Creature — Crab", "", "1/3")
    private val hydra = Cards.invent("Iko6c Twin Hydra", "{G}{U}", "Creature — Hydra", "", "3/3")
    private val shot = Cards.invent("Iko6c Ember Shot", "{R}", "Instant", "Iko6c Ember Shot deals 1 damage to target creature.")
    private val ogre = Cards.invent("Iko6c Hill Ogre", "{3}{R}", "Creature — Ogre", "", "4/3")
    private val viper = Cards.invent("Iko6c Ambush Viper", "{1}{G}", "Creature — Snake", "Flash", "2/1")
    private val wall = Cards.invent("Iko6c Stone Wall", "{2}{W}", "Creature — Wall", "Defender", "0/4")
    private val wall2 = Cards.invent("Iko6c Reed Wall", "{1}{W}", "Creature — Wall", "Defender", "0/3")
    private val guard = Cards.invent("Iko6c Gate Guard", "{1}{W}", "Creature — Human Soldier", "", "1/2")

    // CR 608.2c, 122.8: "that creature" is the target; -2/-2 applies and every counter on it, of each kind, is removed
    @Test
    fun leechShrinksTheTargetAndRemovesAllItsCounters() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(leech)
        bob.battlefield(toad, counters = listOf(CounterKind.PowerToughness(1, 1) to 2, CounterKind.Named("oil") to 1))
        carol.battlefield(guard)
        alice.casts(leech)
        resolveAll()
        playOut(toad)
        expect {
            toad.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
            toad.counters(CounterKind.Named("oil")) shouldBe 0
            toad.power shouldBe 0
            toad.toughness shouldBe 2
            guard.toughness shouldBe 2
        }
    }

    // CR 608.2c, 704.5f: a creature kept alive by its +1/+1 counters dies once they are removed
    @Test
    fun leechKillsACreatureLivingOnItsCounters() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", "Swamp")
        alice.hand(leech)
        bob.battlefield(rat, counters = listOf(CounterKind.PowerToughness(1, 1) to 2))
        alice.casts(leech)
        resolveAll()
        playOut(rat)
        expect { rat.zone shouldBe Zone.Graveyard }
    }

    // CR 608.2d, 110.4b: chosen as it resolves among permanent cards only (the land too, not the instant); two cards with the same name
    // can't both be chosen
    @Test
    fun eerieReturnsPermanentCardsWithDifferentNames() = scenario {
        alice.battlefield("Plains", "Plains", "Swamp", "Swamp", "Swamp", "Forest", "Forest")
        alice.hand(eerie)
        alice.graveyard(bear, bear, elk, "Island", shot)
        alice.casts(eerie)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        val bears = choice.options.filter { state.obj(it)?.let { o -> nameOf(o) } == bear }
        assertEquals(2, bears.size)
        assertEquals(5 - 1, choice.options.size)
        assertFails { answer(Answer.Objects(bears)) }
        answer(Answer.Objects(choice.options.filter { it != bears[1] }))
        resolveAll()
        expect {
            elk.zone shouldBe Zone.Battlefield
            "Island".zone shouldBe Zone.Battlefield
            shot.zone shouldBe Zone.Graveyard
            eerie.zone shouldBe Zone.Graveyard
        }
        assertEquals(1, state.battlefield.count { state.obj(it)?.let { o -> nameOf(o) } == bear })
    }

    // CR 509.1h, 508.5, 701.21a: the defending player (bob) sacrifices one of the two creatures blocking the menace attacker, his choice; his
    // creature not blocking isn't offered; carol's blocker of a creature without menace is untouched
    @Test
    fun raptorMakesTheDefendingPlayerSacrificeABlocker() = scenario(players = 3) {
        alice.battlefield(raptor, bear)
        bob.battlefield(wall, wall2, guard)
        carol.battlefield(elk)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(raptor), TargetRef.Player(bob.id)), Attack(card(bear), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(wall to raptor, wall2 to raptor)
        carol.blocks(elk to bear)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, choice.player)
        assertEquals(setOf(card(wall), card(wall2)), choice.options.toSet())
        bob.chooses(wall2)
        resolveAll()
        expect {
            wall2.zone shouldBe Zone.Graveyard
            wall.zone shouldBe Zone.Battlefield
            guard.zone shouldBe Zone.Battlefield
            elk.zone shouldBe Zone.Battlefield
        }
    }

    // CR 701.23b, 608.2d, 118.9, 400.7: three monocolored cards with different names are exiled (the two-colored one isn't offered); the
    // opponent the caster picks (carol) chooses one, shuffled back; the other two are cast without paying and resolve; the spell exiles itself
    @Test
    fun emergentLetsAnOpponentPickOneAndCastsTheOthers() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp", "Forest", "Forest", "Forest", "Island", "Island")
        alice.hand(emergent)
        alice.library(bear, crab, hydra, rat, "Plains")
        alice.casts(emergent)
        resolveAll()
        val search = decision<Decision.ChooseObjects>()
        assertEquals(setOf(card(bear), card(crab), card(rat)), search.options.toSet())
        alice.chooses(bear, crab, rat)
        if (pending is Decision.ChoosePlayer) answer(Answer.Player(carol.id))
        val pick = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, pick.player)
        assertEquals(3, pick.options.size)
        answer(Answer.Objects(pick.options.filter { state.obj(it)?.let { o -> nameOf(o) } == crab }))
        val cast = decision<Decision.ChooseObjects>()
        assertEquals(alice.id, cast.player)
        assertEquals(2, cast.options.size)
        answer(Answer.Objects(cast.options))
        if (pending is Decision.ChooseObjects) answer(Answer.Objects((pending as Decision.ChooseObjects).options))
        playOut()
        expect {
            crab.zone shouldBe Zone.Library
            bear.zone shouldBe Zone.Battlefield
            rat.zone shouldBe Zone.Battlefield
            hydra.zone shouldBe Zone.Library
            emergent.zone shouldBe Zone.Exile
        }
    }

    // CR 601.2i, 702.8: another spell that has flash triggers it (you draw, each opponent loses 1); a spell without flash doesn't
    @Test
    fun slipwraithTriggersOnAnotherFlashSpell() = scenario(players = 3) {
        alice.battlefield(wisp, "Forest", "Forest", "Forest", "Forest")
        alice.hand(viper, elk)
        alice.library("Plains", "Island")
        alice.casts(viper)
        resolveAll()
        expect {
            viper.zone shouldBe Zone.Battlefield
            "Plains".zone shouldBe Zone.Hand
            bob.life shouldBe 19
            carol.life shouldBe 19
            alice.life shouldBe 20
        }
        alice.casts(elk)
        resolveAll()
        expect {
            elk.zone shouldBe Zone.Battlefield
            "Island".zone shouldBe Zone.Library
            bob.life shouldBe 19
        }
    }

    // CR 603.12, 202.3: the discarded nonland card's mana value (4) is the reflexive trigger's damage
    @Test
    fun orsaDealsTheDiscardedCardsManaValue() = scenario {
        alice.battlefield(orsa, counters = listOf(CounterKind.Loyalty to 4))
        alice.hand(ogre)
        alice.library("Plains")
        bob.battlefield(wall, guard)
        alice.activates(orsa, ability = 1)
        resolveAll()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        alice.chooses(ogre)
        resolveAll()
        playOut(wall)
        expect {
            ogre.zone shouldBe Zone.Graveyard
            "Plains".zone shouldBe Zone.Hand
            wall.zone shouldBe Zone.Graveyard
            guard.zone shouldBe Zone.Battlefield
            orsa.counters(CounterKind.Loyalty) shouldBe 2
        }
    }

    // CR 603.12: a discarded land, or no discard at all, makes no reflexive trigger
    @Test
    fun orsaDiscardingALandOrNothingDealsNoDamage() = scenario {
        alice.battlefield(orsa, counters = listOf(CounterKind.Loyalty to 4))
        alice.hand(ogre)
        alice.library("Plains")
        bob.battlefield(guard)
        alice.activates(orsa, ability = 1)
        resolveAll()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        alice.chooses("Plains")
        resolveAll()
        assertTrue(pending == null && state.stack.isEmpty())
        expect {
            "Plains".zone shouldBe Zone.Graveyard
            ogre.zone shouldBe Zone.Hand
            guard.zone shouldBe Zone.Battlefield
        }
    }
}
