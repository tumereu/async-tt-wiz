package arcanum.engine.sets.bfz

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.decision.RandomKind
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ogw.castable
import arcanum.engine.sets.tdm.Plain
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

/*
 * BFZ sweep: siblings of the set's engine fixes, each with invented cards: "becomes blocked by one or more X" with several defending players, cards
 * picked from a face-down pile by other costs and by effects, and prohibitions, reductions and permissions about a card judged as it is played.
 */
class BfzSweepScenariosTest {
    private fun ScenarioPlayer.lands(name: String, count: Int) = battlefield(*Array(count) { name })

    // ---- "Becomes blocked by one or more X" (CR 509.3e)

    private val ledger = Cards.invent("Tollgate Ledger", "{1}{W}", "Enchantment",
        "Whenever a creature you control becomes blocked by one or more colorless creatures, you gain 1 life.")
    private val swapper = Cards.invent("Bfz Sweep Swapping Golem", "{2}", "Artifact Creature — Golem",
        "Whenever this creature blocks a creature, you may return this creature to its owner's hand. If you do, you may put a creature card from your hand onto the battlefield blocking that creature.",
        "1/1")
    private val sentry = Cards.invent("Bfz Sweep Sentry", "{3}", "Artifact Creature — Golem", "", "2/4")
    private val vigil = Cards.invent("Bfz Sweep Vigil", "{1}{W}", "Creature — Human Soldier",
        "Whenever this creature blocks one or more colorless creatures, you gain 1 life.", "1/4")

    // CR 509.1h, 509.3e, 802.4: attackers become blocked once every defending player has declared blockers; the first player's colorless blocker
    // counts like the last one's, and each attacker triggers once
    @Test
    fun eachDefendingPlayersColorlessBlockersCount() = scenario(players = 3) {
        alice.battlefield(ledger, Plain.ogre, Plain.giant)
        bob.battlefield(Plain.golem, swapper)
        carol.battlefield(sentry, Plain.bear)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(Plain.ogre), TargetRef.Player(bob.id)), Attack(card(Plain.giant), TargetRef.Player(carol.id)))))
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.golem to Plain.ogre, swapper to Plain.ogre)
        carol.blocks(sentry to Plain.giant, Plain.bear to Plain.giant)
        playOut(may = false)
        expect { alice.life shouldBe 22 }
    }

    // CR 509.3e: the only colorless blocker leaves and another one enters blocking: none, then one or more again
    @Test
    fun aColorlessBlockerAfterTheOnlyOneLeftTriggersAgain() = scenario {
        alice.battlefield(ledger, Plain.ogre)
        bob.battlefield(swapper)
        bob.hand(Plain.golem)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(Plain.ogre)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(swapper to Plain.ogre)
        playOut(Plain.golem)
        expect {
            bob.battlefield has Plain.golem
            alice.life shouldBe 22
        }
    }

    // CR 509.3a, 509.3f: the blocking side: once as it blocks, and only when what it blocks is colorless
    @Test
    fun blockingOneOrMoreColorlessCreaturesTriggersOnce() = listOf(Plain.golem to 21, Plain.ogre to 20).forEach { (attacker, life) ->
        scenario {
            alice.battlefield(attacker)
            bob.battlefield(vigil)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(attacker)
            advanceTo(TurnStep.DeclareBlockers)
            bob.blocks(vigil to attacker)
            resolveAll()
            expect { bob.life shouldBe life }
        }
    }

    // ---- "For each other creature" (CR 707.10d)

    private val echo = Cards.invent("Bfz Sweep Echo", "{2}{R}", "Creature — Goblin Shaman",
        "Whenever you cast an instant spell that targets only a single creature you control, copy that spell for each other creature you control that the spell could target. Each copy targets a different one of those creatures.",
        "1/3")

    // CR 707.10d, 608.2c: other than the creature the spell targets, whichever that is: the Shaman gets a copy when another one was the target
    @Test
    fun aCopyForEachCreatureOtherThanTheTarget() = listOf(Plain.bear, echo).forEach { target ->
        scenario {
            alice.battlefield(echo, Plain.bear, Plain.elf, "Forest")
            alice.hand(Plain.pump)
            bob.battlefield(Plain.ogre)
            alice.casts(Plain.pump, target = target)
            playOut()
            expect {
                Plain.bear.power shouldBe 3
                Plain.elf.power shouldBe 2
                echo.power shouldBe 2
                Plain.ogre.power shouldBe 3
            }
        }
    }

    // ---- Piles of cards exiled face down (CR 406.4)

    private val raid = Cards.invent("Bfz Sweep Raid", "{U}", "Sorcery",
        "Exile the top three cards of target opponent's library face down. You may look at and play those cards for as long as they remain exiled.")
    private val siphon = Cards.invent("Umbral Siphon", "{2}", "Artifact",
        "{T}, Put a card an opponent owns from exile into that player's graveyard: Add {C}{C}.")
    private val devourer = Cards.invent("Bfz Sweep Devourer", "{2}", "Creature — Eldrazi Processor",
        "As this creature enters, you may put two cards your opponents own from exile into their owners' graveyards. If you do, this creature enters with four +1/+1 counters on it.",
        "2/2")
    private val reliquary = Cards.invent("Bfz Sweep Reliquary", "{2}", "Artifact", """
        When this artifact enters, exile the top three cards of your library face down.
        {T}: Put a card exiled with this artifact into its owner's hand.
    """)

    /** Every random pick takes the first [picks] of those among its cards; the names each was among are returned. */
    private fun Scenario.randomly(vararg picks: String): List<Set<String?>> {
        val asked = mutableListOf<Set<String?>>()
        random({ kind: RandomKind ->
            kind as RandomKind.Objects
            asked += kind.among.map { nameOf(state.objOrThrow(it)) }.toSet()
            Answer.RandomObjects(picks.map { name -> kind.among.first { nameOf(state.objOrThrow(it)) == name } }.take(kind.count))
        })
        return asked
    }

    private val pile = setOf<String?>(Plain.ogre, Plain.idol, Plain.elf)

    /** Bob's top three cards are exiled face down by Alice, who may look at them; nobody else may. */
    private fun Scenario.raidBob() {
        alice.lands("Island", 1)
        alice.hand(raid)
        bob.library(Plain.ogre, Plain.idol, Plain.elf, "Mountain", "Mountain")
        carol.library("Swamp", "Swamp", "Swamp")
    }

    // CR 406.4, 605.1a: a mana ability's cost picks at random as another ability's does
    @Test
    fun aManaAbilitysCostTakesARandomCardOfThePile() = scenario(players = 3) {
        raidBob()
        val asked = randomly(Plain.elf)
        carol.battlefield(siphon)
        alice.casts(raid, target = "bob")
        resolveAll()
        while (state.priority.holder != carol.id) passPriority()
        carol.activates(siphon, choosing = listOf(Plain.ogre))
        playOut(Plain.ogre)
        assertEquals(listOf(pile), asked)
        expect { bob.graveyard.names shouldBe listOf(Plain.elf) }
    }

    // CR 406.4, 614.12a: two cards taken as a creature enters: two at random of the three
    @Test
    fun twoCardsAsACreatureEntersAreRandomOnesOfThePile() = scenario(players = 3) {
        raidBob()
        val asked = randomly(Plain.elf, Plain.idol)
        carol.lands("Swamp", 2)
        carol.hand(devourer)
        alice.casts(raid, target = "bob")
        resolveAll()
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        carol.casts(devourer)
        playOut(Plain.ogre, Plain.idol)
        assertEquals(listOf(pile), asked)
        expect {
            bob.graveyard.names.toSet() shouldBe setOf(Plain.elf, Plain.idol)
            devourer.power shouldBe 6
        }
    }

    // CR 406.4: an effect that has a player choose an exiled card they may not look at, their own too
    @Test
    fun anEffectTakesARandomCardOfThePile() = scenario {
        val asked = randomly(Plain.elf)
        alice.lands("Island", 2)
        alice.hand(reliquary)
        alice.library(Plain.ogre, Plain.idol, Plain.elf, "Island")
        alice.casts(reliquary)
        resolveAll()
        alice.activates(reliquary)
        playOut(Plain.ogre)
        assertEquals(listOf(pile), asked)
        expect { alice.hand.names shouldBe listOf(Plain.elf) }
    }

    // ---- Cards judged as they are played (CR 406.3a, 712.8c, 712.9, 601.3e)

    private val frenzy = Cards.invent("Bfz Sweep Frenzy", "{3}{R}", "Enchantment", "You can't play lands or cast spells from your hand.")
    private val graveWarden = Cards.invent("Bfz Sweep Grave Warden", "{1}{W}", "Enchantment", "Each player can't play land cards from graveyards.")
    private val exileWarden = Cards.invent("Bfz Sweep Exile Warden", "{1}{W}", "Enchantment", "Each player can't play land cards from exile.")
    private val digger = Cards.invent("Bfz Sweep Digger", "{1}{G}", "Enchantment", "You may play lands from your graveyard.")
    private val hush = Cards.invent("Bfz Sweep Hush", "{1}{W}", "Enchantment", "You can't cast creature spells.")
    private val herald = Cards.invent("Bfz Sweep Herald", "{1}{G}", "Enchantment", "Creature spells you cast cost {1} less to cast.")
    private val summons = Cards.inventFaces("ModalDoubleFaced",
        face("Bfz Sweep Summons", "{3}{W}", "Sorcery", "You gain 4 life.", null, null, null),
        face("Bfz Sweep Ruin", null, "Land", "{T}: Add {W}.", null, null, null))

    // CR 101.2, 712.9: played as its land face the card is a land played, which "can't play lands" forbids, whatever its front face is
    @Test
    fun cantPlayLandsStopsTheLandFaceOfAModalCard() = listOf(true, false).forEach { forbidden ->
        scenario {
            if (forbidden) alice.battlefield(frenzy)
            alice.hand(summons)
            if (forbidden) assertFails { alice.plays(summons, face = 1) } else alice.plays(summons, face = 1)
            expect { summons.zone shouldBe if (forbidden) Zone.Hand else Zone.Battlefield }
        }
    }

    // CR 101.2, 712.9: "land cards" is about the card where it is: one with only its front face's characteristics there, no land card
    @Test
    fun cantPlayLandCardsLeavesAModalCardWithASpellInFront() = scenario {
        alice.battlefield(digger)
        bob.battlefield(graveWarden)
        alice.graveyard(summons, "Forest")
        assertFails { alice.plays("Forest") }
        alice.plays(summons, face = 1)
        expect { summons.controller shouldBe alice.id }
    }

    // CR 406.3a, 101.2: so in exile, face down too
    @Test
    fun aModalCardExiledFaceDownIsNoLandCard() = scenario {
        alice.lands("Island", 1)
        alice.hand(raid)
        bob.battlefield(exileWarden)
        bob.library(summons, "Swamp", Plain.elf, "Mountain")
        alice.casts(raid, target = "bob")
        resolveAll()
        assertFails { alice.plays("Swamp") }
        alice.plays(summons, face = 1)
        expect { summons.controller shouldBe alice.id }
    }

    // CR 406.3a, 101.2, 601.3: a prohibition on some spells judges a card exiled face down as the spell it would be
    @Test
    fun aSpellExiledFaceDownObeysCantCast() = scenario {
        alice.lands("Island", 1)
        alice.lands("Mountain", 3)
        alice.hand(raid)
        alice.battlefield(hush)
        bob.library(Plain.ogre, Plain.idol, Plain.shock, "Mountain")
        alice.casts(raid, target = "bob", paying = listOf("Island"))
        resolveAll()
        assertEquals(setOf<String?>(Plain.idol, Plain.shock), castable().toSet())
        assertFails { alice.casts(Plain.ogre) }
    }

    // CR 406.3a, 601.2f: and a cost reduction for creature spells applies to one, so two lands are enough for it
    @Test
    fun aCreatureExiledFaceDownIsReduced() = scenario {
        alice.battlefield(herald)
        alice.lands("Island", 1)
        alice.lands("Mountain", 2)
        alice.hand(raid)
        bob.library(Plain.ogre, Plain.dragon, "Mountain", "Mountain")
        alice.casts(raid, target = "bob", paying = listOf("Island"))
        resolveAll()
        assertEquals(listOf<String?>(Plain.ogre), castable())
        alice.casts(Plain.ogre)
        playOut()
        expect { Plain.ogre.controller shouldBe alice.id }
    }
}
