package arcanum.engine.sets.thb

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Mechanic
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Chunk 7a of THB: mana equal to the devotion to a chosen colour, a return when a creature dies with an Aura its controller controlled,
 * a creature that can't block this combat once two or more creatures attack, opponents barred from casting the exiled spell's name, a
 * Saga's cost increase until its controller's next turn and its choice of counter, and a card chosen from a revealed hand or a graveyard. */
class ThbChunk07aEffectsScenariosTest {
    private val lotus = Cards.invent("Thb Starfall Lotus", "{4}", "Legendary Artifact", """
        Thb Starfall Lotus enters tapped.
        {T}: Choose a color. Add an amount of mana of that color equal to your devotion to that color.
    """.trimIndent())
    private val mourner = Cards.invent("Thb Aura Mourner", "{2}{W}", "Enchantment Creature — Human Cleric",
        "Whenever a creature dies, if an Aura you controlled was attached to it, return target creature card with mana value 2 or less from your graveyard to your hand.",
        "2/3")
    private val cyclops = Cards.invent("Thb Bewildered Cyclops", "{3}{R}", "Creature — Cyclops", """
        Reach
        Whenever two or more creatures your opponents control attack, this creature can't block this combat.
    """.trimIndent(), "4/4")
    private val erasure = Cards.invent("Thb Phobetor's Erasure", "{2}{U}{U}", "Enchantment", """
        Flash
        When this enchantment enters, exile target spell.
        Your opponents can't cast spells with the same name as the exiled card.
        When this enchantment leaves the battlefield, return the exiled card to its owner's hand.
    """.trimIndent())
    private val conquers = Cards.invent("Thb Velisa Conquers the Grave", "{3}{W}{W}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — Exile target permanent an opponent controls with mana value 3 or greater.
        II — Noncreature spells your opponents cast cost {2} more to cast until your next turn.
        III — Return target creature or planeswalker card from your graveyard to the battlefield. Put a +1/+1 counter or a loyalty counter on it.
    """.trimIndent())
    private val regret = Cards.invent("Thb Gnawing Regret", "{1}{B}", "Sorcery",
        "Target opponent reveals their hand. You choose a nonland card from it or a card from their graveyard. Exile that card. You lose 1 life.")

    private val greenBeast = Cards.invent("Thb Lotus Twin-Green Beast", "{1}{G}{G}", "Creature — Beast", "", "3/3")
    private val hybridElf = Cards.invent("Thb Lotus Hybrid Elf", "{G/W}", "Creature — Elf", "", "1/1")
    private val aura = Cards.invent("Thb Mourner Plain Aura", "{W}", "Enchantment — Aura", "Enchant creature")
    private val bolt = Cards.invent("Thb Chunk07a Bolt", "{R}", "Instant", "Thb Chunk07a Bolt deals 3 damage to target creature.")
    private val bear = Cards.invent("Thb Chunk07a Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Thb Chunk07a Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val insight = Cards.invent("Thb Erasure Insight", "{U}", "Instant", "Draw a card.")
    private val spark = Cards.invent("Thb Conquers Spark", "{R}", "Instant", "Thb Conquers Spark deals 1 damage to any target.")
    private val walker = Cards.invent("Thb Conquers Walker", "{2}{W}", "Legendary Planeswalker — Thbwalker", "[+1]: You gain 1 life.", loyalty = "3")

    // CR 700.5: devotion to the colour chosen as the ability resolves counts each green symbol (a hybrid one too) among permanents its
    // controller controls, not another player's; 106.1, 605.1a
    @Test
    fun lotusAddsManaEqualToDevotionToTheChosenColour() = scenario(players = 3) {
        alice.battlefield(lotus, greenBeast, hybridElf)
        bob.battlefield(bear)
        alice.activates(lotus, color = Color.Green)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.Green))
        expect {
            alice.pool.size shouldBe 3
            alice.pool.all { it.color == Color.Green } shouldBe true
        }
    }

    // CR 605.3b, 700.5: any colour may be chosen, also one with less devotion than another; the hybrid symbol counts for white too
    @Test
    fun lotusMakesManaOfALesserColourWhenChosen() = scenario {
        alice.battlefield(lotus, greenBeast, hybridElf)
        alice.activates(lotus, color = Color.White)
        if (pending is Decision.ChooseColor) answer(Answer.ColorChoice(Color.White))
        expect {
            alice.pool.size shouldBe 1
            alice.pool.single().color shouldBe Color.White
        }
    }

    // CR 601.2g, 605.3b: a spell's mana payment can tap it for the colour its devotion is greatest in
    @Test
    fun lotusPaysForASpell() = scenario {
        alice.battlefield(lotus, greenBeast, hybridElf)
        alice.hand(greenBeast)
        alice.casts(greenBeast)
        playOut()
        expect {
            lotus.tapped shouldBe true
            alice.battlefield.names.count { it == greenBeast } shouldBe 2
        }
    }

    // CR 603.10a: the creature that died is looked back on with what was attached to it; the Aura was this player's, though the creature was
    // another player's (603.4: checked as it triggers and resolves, the Aura gone to the graveyard by then)
    @Test
    fun mournerReturnsACardWhenACreatureWithItsControllersAuraDies() = scenario(players = 3) {
        alice.battlefield(mourner, aura, "Mountain")
        bob.battlefield(ogre)
        attach(aura, ogre)
        alice.graveyard(bear)
        alice.hand(bolt)
        alice.casts(bolt, target = ogre)
        playOut(bear)
        expect {
            alice.hand has bear
            aura.zone shouldBe arcanum.api.Zone.Graveyard
        }
    }

    // CR 603.4: an Aura another player controlled doesn't count, nor does a creature with no Aura
    @Test
    fun mournerIgnoresAnotherPlayersAura() = scenario(players = 3) {
        alice.battlefield(mourner, ogre, "Mountain")
        carol.battlefield(aura)
        attach(aura, ogre)
        alice.graveyard(bear)
        alice.hand(bolt)
        alice.casts(bolt, target = ogre)
        playOut(bear)
        expect {
            ogre.zone shouldBe arcanum.api.Zone.Graveyard
            alice.graveyard has bear
            stack.isEmpty()
        }
    }

    // CR 508.1, 509.1b: two attacking creatures of an opponent make it unable to block this combat; the effect ends with the combat (511.3)
    @Test
    fun cyclopsCantBlockWhenTwoCreaturesAttack() = scenario {
        alice.battlefield(bear, ogre)
        bob.battlefield(cyclops)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, ogre)
        playOut()
        allPass()
        assertFailsWith<Throwable> { bob.blocks(cyclops to ogre) }
        advanceTo(TurnStep.PostcombatMain)
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 15
            cyclops lacksMechanic { it is Mechanic.CantBlock }
        }
    }

    // CR 508.1: one attacker doesn't trigger it, so it blocks
    @Test
    fun cyclopsBlocksALoneAttacker() = scenario {
        alice.battlefield(ogre)
        bob.battlefield(cyclops)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ogre)
        allPass()
        bob.blocks(cyclops to ogre)
        advanceTo(TurnStep.PostcombatMain)
        expect {
            bob.life shouldBe 20
            alice.graveyard has ogre
        }
    }

    // CR 607.2a, 101.2, 201.2: each opponent (with three players, both) can't cast a spell with the exiled card's name; its controller can
    @Test
    fun erasureBarsEachOpponentFromTheExiledName() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island")
        alice.hand(erasure, insight)
        alice.library("Island", "Island")
        bob.battlefield("Island", "Island")
        bob.hand(insight, insight)
        bob.library("Island", "Island")
        carol.battlefield("Island")
        carol.hand(insight)
        turn(number = 1, active = alice, priority = bob)
        bob.casts(insight)
        bob.passes()
        carol.passes()
        alice.casts(erasure)
        playOut()
        if (pending is Decision.Targets) answer(Answer.Targets(decision<Decision.Targets>().options))
        playOut()
        expect { alice.battlefield has erasure }
        card(insight, owner = bob, zone = arcanum.api.Zone.Exile)
        alice.casts(insight)
        alice.passes()
        assertTrue(Engine.options(state, bob.id).none { it is Input.Cast })
        bob.passes()
        assertTrue(Engine.options(state, carol.id).none { it is Input.Cast })
        carol.passes()
        expect { alice.hand.size shouldBe 1 }
    }

    // CR 607.2a, 400.7: once the card has left exile there is no exiled card, and its name may be cast again
    @Test
    fun erasureBarsNoNameOnceTheCardLeftExile() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(erasure)
        bob.battlefield("Island", "Island")
        bob.hand(insight, insight)
        turn(number = 1, active = alice, priority = bob)
        bob.casts(insight)
        bob.passes()
        carol.passes()
        alice.casts(erasure)
        playOut()
        if (pending is Decision.Targets) answer(Answer.Targets(decision<Decision.Targets>().options))
        playOut()
        alice.passes()
        assertTrue(Engine.options(state, bob.id).none { it is Input.Cast })
        change(Changes.move(state, listOf(card(insight, owner = bob, zone = Zone.Exile)), Zone.Graveyard))
        assertTrue(Engine.options(state, bob.id).any { it is Input.Cast })
    }

    // CR 714.2b, 611.2a, 601.2f: chapter II makes an opponent's noncreature spell cost {2} more; its controller's own spells cost as printed
    @Test
    fun conquersChapterTwoTaxesOpponentsNoncreatureSpells() = scenario {
        alice.battlefield("Mountain")
        bob.battlefield("Mountain", "Mountain")
        alice.hand(spark)
        bob.hand(spark)
        loreChapter(conquers, 2)
        playOut()
        alice.casts(spark, target = "bob")
        playOut()
        expect { bob.life shouldBe 19 }
        alice.passes()
        bob.casts(spark, target = "alice")
        expect { decision<Decision.ManaPayment>().suggestion.isEmpty() shouldBe true }
    }

    // CR 714.2b, 608.2d: chapter III returns a planeswalker card and its controller chooses a loyalty counter (306.5b: it enters with its
    // printed loyalty, then gets the counter)
    @Test
    fun conquersChapterThreeReturnsAPlaneswalkerWithALoyaltyCounter() = scenario {
        alice.graveyard(walker, bear)
        loreChapter(conquers, 3)
        playOut(walker, options = listOf("a loyalty"))
        expect {
            alice.battlefield has walker
            walker.counters(CounterKind.Loyalty) shouldBe 4
            walker.counters(CounterKind.PowerToughness(1, 1)) shouldBe 0
        }
    }

    // CR 714.2b, 608.2d: or a creature card with a +1/+1 counter
    @Test
    fun conquersChapterThreeReturnsACreatureWithAPlusOneCounter() = scenario {
        alice.graveyard(walker, bear)
        loreChapter(conquers, 3)
        playOut(bear, options = listOf("a +1/+1"))
        expect {
            alice.battlefield has bear
            bear.power shouldBe 3
        }
    }

    // CR 701.20a, 608.2d: the choice is a nonland card from the revealed hand or any card from the target's graveyard, not another player's
    // graveyard; 406.2, 119.3
    @Test
    fun regretExilesACardFromTheHandOrTheGraveyard() = scenario(players = 3) {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(regret)
        bob.hand(bear, "Forest")
        bob.graveyard(ogre)
        carol.graveyard(spark)
        alice.casts(regret, target = "bob")
        playOut()
        assertEquals(setOf(card(bear), card(ogre)), decision<Decision.ChooseObjects>().options.toSet())
        alice.chooses(ogre)
        playOut()
        expect {
            ogre.zone shouldBe arcanum.api.Zone.Exile
            bob.hand has bear
            alice.life shouldBe 19
        }
    }
}
