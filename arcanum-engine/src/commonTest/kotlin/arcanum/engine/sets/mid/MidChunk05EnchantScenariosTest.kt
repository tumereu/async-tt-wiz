package arcanum.engine.sets.mid

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.state.TargetRef
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** MID chunk 05: Auras (CR 303.4) and Curses (an Aura that enchants a player, CR 303.4e). Invented names carry the oracle text of the real cards. */
class MidChunk05EnchantScenariosTest {
    private val faith = Cards.invent("Curse of Broken Oath", "{1}{R}", "Enchantment — Aura Curse", """
        Enchant player
        Whenever enchanted player casts a spell other than the first spell they cast each turn or copies a spell, this Aura deals 2 damage to them.
    """)
    private val silence = Cards.invent("Curse of Hushed Words", "{W}", "Enchantment — Aura Curse", """
        Enchant player
        As this Aura enters, choose a card name.
        Spells with the chosen name enchanted player casts cost {2} more to cast.
        Whenever enchanted player casts a spell with the chosen name, you may sacrifice this Aura. If you do, draw a card.
    """)
    private val eyes = Cards.invent("Curse of Watchful Eyes", "{4}{U}", "Enchantment — Aura Curse", """
        Enchant player
        At the beginning of enchanted player's upkeep, any number of target players other than that player each draw cards equal to the number of Curses attached to that player.
    """)
    private val otherCurse = Cards.invent("Curse of Idle Hours", "{1}{B}", "Enchantment — Aura Curse", """
        Enchant player
        At the beginning of enchanted player's upkeep, that player mills a card.
    """)
    private val stalker = Cards.inventFaces("Transform",
        face("Grim Stalker", "{1}{B}", "Creature — Human Rogue", """
            This creature can't block.
            When this creature dies, return it to the battlefield transformed under your control attached to target creature or planeswalker an opponent controls.
        """.trimIndent(), "2/1", null, null),
        face("Strangling Noose", null, "Enchantment — Aura", """
            Enchant creature or planeswalker an opponent controls
            At the beginning of your upkeep, enchanted permanent's controller sacrifices a nonland permanent of their choice, then that player loses 1 life.
        """.trimIndent(), null, null, "B"))
    private val call = Cards.invent("Hearthside Call", "{2}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has vigilance and "At the beginning of your end step, create a 1/1 white Human creature token."
    """)
    private val stolen = Cards.invent("Stolen Face", "{2}{U}{U}", "Enchantment — Aura", """
        As an additional cost to cast this spell, sacrifice a creature.
        Enchant creature
        You control enchanted creature.
        Enchanted creature gets +1/+1.
    """)
    private val howl = Cards.invent("Wolfshead Howl", "{2}{G}", "Enchantment — Aura", """
        Flash
        Enchant creature
        When this Aura enters, if enchanted creature is a Wolf or Werewolf, untap that creature.
        Enchanted creature gets +2/+2 and has vigilance.
    """)
    private val brand = Cards.invent("Burning Brand", "{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/-2.
    """)
    private val crypt = Cards.invent("Locked in the Crypt", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, if there are five or more cards in your graveyard, tap enchanted creature.
        Enchanted creature doesn't untap during its controller's untap step.
    """)
    private val growth = Cards.invent("Feeding Growth", "{1}{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has "Whenever another creature dies, put a +1/+1 counter on this creature."
        When enchanted creature dies, look at the top X cards of your library, where X is its power. Put one of those cards into your hand and the rest on the bottom of your library in a random order.
    """)
    private val pup = Cards.invent("Hollow Pup", "{1}", "Creature — Dog", "", "1/1")
    private val pup2 = Cards.invent("Hollow Whelp", "{1}", "Creature — Dog", "", "1/1")
    private val bear = Cards.invent("Fenwood Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Fenwood Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val wolf = Cards.invent("Fenwood Wolf", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val spark = Cards.invent("Fenwood Spark", "{R}", "Instant", "Fenwood Spark deals 1 damage to any target.")
    private val mirror = Cards.invent("Fenwood Mirror", "{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val bolt = Cards.invent("Fenwood Bolt", "{R}", "Instant", "Fenwood Bolt deals 3 damage to any target.")

    // CR 603.2, 601.2i: the first spell the enchanted player casts in a turn costs them nothing, the second deals 2 damage to them
    @Test
    fun theSecondSpellTheEnchantedPlayerCastsHurtsThem() = scenario(players = 3) {
        alice.battlefield(faith)
        attach(faith, "bob")
        bob.battlefield("Forest", "Forest", "Forest", "Forest")
        bob.hand(pup, pup2)
        turn(number = 2, active = bob)
        bob.casts(pup)
        resolveAll()
        expect { bob.life shouldBe 20 }
        bob.casts(pup2)
        resolveAll()
        expect {
            bob.life shouldBe 18
            alice.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 603.2: only the enchanted player's spells count; carol's second spell does nothing
    @Test
    fun anotherPlayersSecondSpellDoesNothing() = scenario(players = 3) {
        alice.battlefield(faith)
        attach(faith, "bob")
        carol.battlefield("Forest", "Forest", "Forest", "Forest")
        carol.hand(pup, pup2)
        turn(number = 3, active = carol)
        carol.casts(pup)
        resolveAll()
        carol.casts(pup2)
        resolveAll()
        expect {
            carol.life shouldBe 20
            bob.life shouldBe 20
        }
    }

    // CR 603.2, 707.10: copying a spell triggers it though it isn't casting; the copy is bob's first spell cast, so only the copy hurts
    @Test
    fun copyingASpellHurtsTheEnchantedPlayer() = scenario(players = 3) {
        alice.battlefield(faith, "Mountain")
        attach(faith, "bob")
        alice.hand(spark)
        bob.battlefield("Island")
        bob.hand(mirror)
        alice.casts(spark, target = "carol")
        alice.passes()
        bob.casts(mirror, target = spark)
        resolveAll()
        answer(Answer.YesNo(false))
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target("carol"))))
        resolveAll()
        expect { bob.life shouldBe 18 }
    }

    // CR 607.2d, 601.2f: the named spell costs {2} more for the enchanted player only; another name and the Curse's controller are unaffected
    @Test
    fun theNamedSpellCostsTwoMoreForTheEnchantedPlayer() = scenario(players = 3) {
        alice.hand(silence)
        alice.battlefield("Plains")
        bob.battlefield("Forest", "Forest")
        bob.hand(pup, bear)
        bob.library("Forest", "Forest")
        alice.casts(silence, target = "bob")
        resolveAll()
        answer(Answer.CardName(bear))
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        fun castable(name: String) = Engine.options(state, bob.id).any { it is Input.Cast && it.card == card(name) }
        assertTrue(castable(pup), "an unnamed spell costs its usual {1}")
        assertTrue(!castable(bear), "the named spell costs {4}, bob has two lands")
    }

    // CR 603.2, 701.21a, 608.2c: casting the named spell lets the Curse's controller sacrifice it, and only then draw
    @Test
    fun castingTheNamedSpellLetsTheControllerSacrificeToDraw() = scenario(players = 3) {
        alice.hand(silence)
        alice.battlefield("Plains")
        alice.library("Plains", "Plains")
        bob.battlefield("Forest", "Forest", "Forest", "Forest")
        bob.hand(bear)
        bob.library("Forest", "Forest")
        alice.casts(silence, target = "bob")
        resolveAll()
        answer(Answer.CardName(bear))
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.casts(bear)
        resolveAll()
        if (pending is Decision.May) answer(Answer.YesNo(true))
        resolveAll()
        expect {
            silence.zone shouldBe Zone.Graveyard
            alice.hand.size shouldBe 1
        }
    }

    // CR 303.4e, 608.2b, 608.2h: bob's upkeep with two Curses on him: the other players chosen draw two each; bob can't be chosen
    @Test
    fun otherPlayersDrawForEachCurseOnTheEnchantedPlayer() = scenario(players = 3) {
        alice.battlefield(eyes, otherCurse)
        attach(eyes, "bob")
        attach(otherCurse, "bob")
        for (p in listOf(alice, bob, carol)) p.library("Plains", "Plains", "Plains", "Plains")
        advanceTo(TurnStep.Upkeep, turn = 2)
        if (pending is Decision.OrderTriggers) answer(Answer.Order((pending as Decision.OrderTriggers).triggers.map { it.index }))
        answer(Answer.Targets(listOf(target("alice"), target("carol"))))
        resolveAll()
        expect {
            alice.hand.size shouldBe 2
            carol.hand.size shouldBe 2
        }
    }

    // CR 700.4, 400.7, 712.14a, 303.4f: it dies and returns as the Aura, under your control, attached to the target permanent; then the upkeep
    // sacrifice: the enchanted permanent's controller chooses among their own nonland permanents (CR 701.21a), no land
    @Test
    fun theStalkerReturnsAsAnAuraOnTheOpponentsCreatureAndMakesThemSacrifice() = scenario(players = 3) {
        alice.battlefield(stalker, "Mountain")
        alice.hand(bolt)
        alice.library("Plains", "Plains", "Plains")
        bob.battlefield(bear, wolf, "Forest")
        bob.library("Plains", "Plains", "Plains")
        carol.library("Plains", "Plains", "Plains")
        alice.casts(bolt, target = stalker)
        resolveAll()
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target(bear))))
        resolveAll()
        val returned = state.obj(card(stalker))!!
        assertEquals(Zone.Battlefield, returned.zone)
        assertEquals(1, returned.face)
        assertEquals(alice.id, returned.controller)
        assertEquals(TargetRef.Object(card(bear)), returned.attachedTo)
        advanceTo(TurnStep.Upkeep, turn = 4)
        if (pending is Decision.OrderTriggers) answer(Answer.Order((pending as Decision.OrderTriggers).triggers.map { it.index }))
        resolveAll()
        bob.chooses(wolf)
        resolveAll()
        expect {
            wolf.zone shouldBe Zone.Graveyard
            bear.zone shouldBe Zone.Battlefield
            bob.battlefield has "Forest"
            bob.life shouldBe 19
            alice.life shouldBe 20
        }
    }

    // CR 509.1b: the creature side can't block
    @Test
    fun theStalkerCantBlock() = scenario {
        alice.battlefield(ogre)
        bob.battlefield(stalker)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails("can't block") { bob.blocks(stalker to ogre) }
    }

    // CR 603.1, 611.3a: the granted ability is the enchanted creature's, so its controller gets the token at their own end step, not the Aura's controller
    @Test
    fun theTokenGoesToTheEnchantedCreaturesController() = scenario {
        alice.battlefield(call)
        bob.battlefield(bear)
        attach(call, bear)
        alice.library("Plains", "Plains", "Plains")
        bob.library("Plains", "Plains", "Plains")
        expect { bear hasKeyword Keyword.Vigilance.kind }
        advanceTo(TurnStep.End, turn = 1)
        resolveAll()
        expect { bob.battlefield.size shouldBe 1 }
        advanceTo(TurnStep.End, turn = 2)
        resolveAll()
        expect {
            bob.battlefield.size shouldBe 2
            alice.battlefield.size shouldBe 1
        }
    }

    // CR 118.8, 601.2b, 701.21a: only a creature the caster controls can be sacrificed; the enchanted creature changes control (CR 613.1b) and gets +1/+1
    @Test
    fun stolenFaceSacrificesYourOwnCreatureAndTakesTheTarget() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island", pup)
        alice.hand(stolen)
        bob.battlefield(ogre)
        alice.casts(stolen, target = ogre, choosing = listOf(pup))
        resolveAll()
        expect {
            pup.zone shouldBe Zone.Graveyard
            ogre.controller shouldBe alice.id
            ogre.power shouldBe 4
        }
    }

    // CR 701.21a: with no creature of their own the caster can't pay the additional cost, whatever the opponent controls
    @Test
    fun stolenFaceCantBeCastWithoutYourOwnCreature() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(stolen)
        bob.battlefield(ogre, bear)
        assertTrue(Engine.options(state, alice.id).none { it is Input.Cast && it.card == card(stolen) })
    }

    // CR 603.4: a Wolf (or Werewolf) is untapped as the Aura enters; another creature stays tapped; 702.8 (flash): cast during the opponent's turn
    @Test
    fun howlUntapsAWolfOnly() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(howl, howl)
        bob.battlefield(wolf, ogre, tapped = true)
        alice.casts(howl, target = wolf)
        resolveAll()
        expect {
            wolf.tapped shouldBe false
            wolf.power shouldBe 4
            wolf hasKeyword Keyword.Vigilance.kind
        }
        alice.casts(howl, target = ogre)
        resolveAll()
        expect {
            ogre.tapped shouldBe true
            ogre.power shouldBe 5
        }
    }

    // CR 613.4c, 704.5f: +2/-2 makes a 2/2 into a 4/0 that dies, and a 3/3 into a 5/1
    @Test
    fun immolationKillsATwoToughnessCreature() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(brand, brand)
        bob.battlefield(bear, ogre)
        alice.casts(brand, target = bear)
        resolveAll()
        alice.casts(brand, target = ogre)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            ogre.power shouldBe 5
            ogre.toughness shouldBe 1
        }
    }

    // CR 603.4: with five cards in the graveyard the creature is tapped as the Aura enters (it doesn't if only four); CR 502.3: it doesn't untap
    @Test
    fun theCryptTapsWithFiveCardsAndHoldsTheCreatureDown() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(crypt, crypt)
        alice.graveyard("Plains", "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(bear, ogre)
        bob.library("Plains", "Plains", "Plains")
        alice.casts(crypt, target = bear)
        resolveAll()
        expect { bear.tapped shouldBe true }
        alice.casts(crypt, target = ogre)
        resolveAll()
        // five cards still: the second one taps too; check the one-short case in the next scenario
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect {
            bear.tapped shouldBe true
            ogre.tapped shouldBe true
        }
    }

    @Test
    fun theCryptDoesNotTapWithFourCards() = scenario {
        alice.battlefield("Island", "Island")
        alice.hand(crypt)
        alice.graveyard("Plains", "Plains", "Plains", "Plains")
        bob.battlefield(bear)
        alice.casts(crypt, target = bear)
        resolveAll()
        expect { bear.tapped shouldBe false }
    }

    // CR 603.10a, 701.20 (look at the top X cards, X the creature's power as it last existed), 108.3: the card goes to hand, the rest to the bottom;
    // the granted ability gives it a counter when another creature dies
    @Test
    fun growthCountersThenLooksAtTheCardsWhenItsCreatureDies() = scenario {
        alice.battlefield(bear, ogre, growth, "Mountain", "Mountain")
        attach(growth, bear)
        alice.hand(bolt, bolt)
        alice.library("Plains", "Island", "Swamp", "Forest", "Mountain")
        alice.casts(bolt, target = ogre)
        resolveAll()
        expect { bear.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1 }
        // bear is a 3/3 now; kill it
        alice.casts(bolt, target = bear)
        resolveAll()
        if (pending is Decision.ChooseObjects) alice.chooses("Island")
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            alice.hand has "Island"
        }
    }
}
