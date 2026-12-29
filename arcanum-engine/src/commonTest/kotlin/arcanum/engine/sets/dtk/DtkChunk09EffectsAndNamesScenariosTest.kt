package arcanum.engine.sets.dtk

import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** DTK chunk 09: a creature put in for a turn, -X/-X by a returned card, a look at face-down creatures in combat, copies of a player's creatures, an exiled
 * graveyard to play from, a card put on the top or bottom, an enchantment turned face down, life drained, costs to attack or block, and names repeated. */
class DtkChunk09EffectsAndNamesScenariosTest {
    private val courier = Cards.invent("Cinderwing Courier", "{0}", "Creature — Dragon", """
        Flying
        When this creature enters, you may put a creature card with mana value 3 or less from your hand or graveyard onto the battlefield. That creature gains haste. Return it to your hand at the beginning of the next end step.
    """, "4/4")
    private val barter = Cards.invent("Grave Barter", "{0}", "Instant",
        "Return target creature card from your graveyard to your hand. Target creature gets -X/-X until end of turn, where X is the toughness of the card returned this way.")
    private val breeze = Cards.invent("Telling Breeze", "{0}", "Instant",
        "Prevent all combat damage that would be dealt this turn. You may look at each face-down creature that's attacking or blocking.")
    private val host = Cards.invent("Mirrored Host", "{0}", "Sorcery", "For each creature target player controls, create a token that's a copy of that creature.")
    private val hoard = Cards.invent("Reveler's Hoard", "{0}", "Enchantment", """
        When this enchantment enters, exile target opponent's graveyard.
        You may play lands from among cards exiled with this enchantment.
        You may cast spells from among cards exiled with this enchantment. You can't cast more than one spell this way each turn.
    """)
    private val sovereign = Cards.invent("Wandering Sovereign", "{5}{G}{W}", "Creature — Dragon", """
        Flying
        When this creature dies, you may put it on your choice of the top or bottom of its owner's library.
    """, "6/6")
    private val mist = Cards.invent("Veiling Mist", "{G}", "Enchantment", """
        Face-down creature spells you cast cost {1} less to cast.
        {1}{G}: Turn this enchantment face down. (It becomes a 2/2 creature.)
    """)
    private val cry = Cards.invent("Venomous Cry", "{0}", "Instant", "Target opponent loses 1 life for each attacking creature you control. You gain that much life.")
    private val brute = Cards.invent("Hungering Brute", "{2}{R}", "Creature — Ogre Warrior", "This creature can't attack or block unless you pay {2}.", "5/5")
    private val tyrant = Cards.invent("Tyrant of Echoes", "{4}{B}{R}", "Legendary Creature — Elder Dragon", """
        Flying, haste
        Other creatures you control have haste.
        Whenever an opponent casts a creature or planeswalker spell with the same name as a card in their graveyard, that player loses 10 life.
    """, "6/5")

    private val bear = Cards.invent("Dtk09 Steppe Bear", "{0}", "Creature — Bear", "Flash", "2/2")
    private val ox = Cards.invent("Dtk09 Steppe Ox", "{4}{W}", "Creature — Ox", "", "3/6")
    private val balm = Cards.invent("Dtk09 Quick Balm", "{0}", "Instant", "You gain 2 life.")
    private val surge = Cards.invent("Dtk09 Quick Surge", "{0}", "Instant", "You gain 3 life.")
    private val slay = Cards.invent("Dtk09 Slaying", "{0}", "Instant", "Destroy target creature.")
    private val purge = Cards.invent("Dtk09 Grave Purge", "{0}", "Instant", "Exile target card from a graveyard.")
    private val skulker = Cards.invent("Dtk09 Skulker", "{4}{U}", "Creature — Snake", "Megamorph {1}{U}", "3/3")
    private val lurker = Cards.invent("Dtk09 Lurker", "{4}{U}", "Creature — Snake", "Megamorph {1}{U}", "4/4")
    private val bleeding = Cards.invent("Dtk09 Bleeding", "{B}", "Enchantment", "If an opponent would lose life, they lose twice that much life instead.")

    private fun Scenario.libraries() = listOf(alice, bob).forEach { it.library("Island", "Island", "Island", "Island") }

    private fun Scenario.castable(player: ScenarioPlayer = alice): Set<String?> =
        Engine.options(state, player.id).filterIsInstance<Input.Cast>().map { nameOf(state.objOrThrow(it.card)) }.toSet()

    // ---- A creature put onto the battlefield for a turn

    // CR 611.2a, 603.7c: only a card of mana value 3 or less, from either zone; it can attack at once and goes back at the end step
    @Test
    fun theCreaturePutInHasHasteAndReturnsAtTheEndStep() = scenario {
        libraries()
        alice.hand(courier)
        alice.graveyard(bear, ox)
        alice.casts(courier)
        playOut(bear)
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear hasKeyword Keyword.Haste.kind
            courier lacksKeyword Keyword.Haste.kind
            ox.zone shouldBe Zone.Graveyard
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.End)
        playOut()
        expect {
            bear.zone shouldBe Zone.Hand
            courier.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.7c: a creature that died before then stays in the graveyard
    @Test
    fun aCreatureThatDiedIsntReturned() = scenario {
        libraries()
        alice.hand(courier, bear, slay)
        alice.casts(courier)
        playOut(bear)
        alice.casts(slay, target = bear)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect { bear.zone shouldBe Zone.Graveyard }
    }

    // ---- -X/-X by the card returned

    // CR 608.2h: the toughness of the card now in the hand
    @Test
    fun theReturnedCardsToughnessIsTheSize() = scenario {
        alice.graveyard(ox)
        alice.hand(barter)
        bob.battlefield(sovereign, bear)
        alice.casts(barter, targets = listOf(ox, sovereign))
        playOut()
        expect {
            ox.zone shouldBe Zone.Hand
            sovereign.zone shouldBe Zone.Graveyard
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 608.2b: the card gone, nothing is returned and X is 0
    @Test
    fun withNoCardReturnedNothingShrinks() = scenario {
        alice.graveyard(ox)
        alice.hand(barter)
        bob.hand(purge)
        bob.battlefield(bear)
        alice.casts(barter, targets = listOf(ox, bear))
        alice.passes()
        bob.casts(purge, target = ox)
        playOut()
        expect {
            ox.zone shouldBe Zone.Exile
            bear.zone shouldBe Zone.Battlefield
            bear.toughness shouldBe 2
        }
    }

    // ---- A look at the face-down creatures in combat

    // CR 701.20e, 615.1a: only the attacking and blocking ones, only to the player casting it
    @Test
    fun faceDownCreaturesInCombatAreSeenByTheCasterOnly() = scenario {
        alice.hand(breeze)
        alice.battlefield(bear)
        bob.battlefield(skulker, lurker, faceDown = true)
        val hidden = card(skulker)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(skulker to bear)
        alice.casts(breeze)
        playOut()
        assertEquals(listOf(alice.id to listOf(hidden)), applied.filterIsInstance<Change.Shown>().map { it.to to it.ids })
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.view.obj?.damage shouldBe 0
        }
    }

    // CR 609.3: with none there is nothing to look at and nothing to ask
    @Test
    fun withNoFaceDownCreatureInCombatNothingIsAsked() = scenario {
        alice.hand(breeze)
        bob.battlefield(skulker, faceDown = true)
        alice.casts(breeze)
        allPass()
        assertEquals(null, pending)
        assertTrue(state.stack.isEmpty())
        assertTrue(applied.none { it is Change.Shown })
    }

    // ---- Copies of each creature a player controls

    // CR 111.2, 707.2: the caster gets a copy of each of the targeted player's creatures, tokens of nobody else's
    @Test
    fun eachOfTheTargetedPlayersCreaturesIsCopied() = scenario(players = 3) {
        alice.hand(host)
        alice.battlefield(brute)
        bob.battlefield(sovereign)
        carol.battlefield(bear, ox)
        alice.casts(host, target = "carol")
        playOut()
        val tokens = state.battlefield.map { state.objOrThrow(it) }.filter { it.isToken }
        assertEquals(listOf(alice.id, alice.id), tokens.map { it.owner })
        assertEquals(setOf<String?>(bear, ox), tokens.map { nameOf(it) }.toSet())
    }

    // ---- Playing from an exiled graveyard

    // CR 305.1, 601.3, 607.2a: a land and one spell each turn, from the one graveyard exiled; the count starts again next turn
    @Test
    fun aLandAndOneSpellATurnFromTheExiledGraveyard() = scenario(players = 3) {
        listOf(alice, bob, carol).forEach { it.library("Island", "Island", "Island") }
        alice.hand(hoard)
        bob.graveyard(balm, surge, "Forest")
        carol.graveyard(slay)
        alice.casts(hoard)
        playOut("bob")
        expect {
            balm.zone shouldBe Zone.Exile
            slay.zone shouldBe Zone.Graveyard
        }
        assertEquals(setOf<String?>(balm, surge), castable())
        alice.plays("Forest")
        expect { "Forest".controller shouldBe alice.id }
        assertEquals(setOf<String?>(balm, surge), castable())
        alice.casts(balm)
        playOut()
        expect {
            alice.life shouldBe 22
            balm.zone shouldBe Zone.Graveyard
        }
        assertEquals(emptySet(), castable())
        advanceTo(TurnStep.Upkeep, turn = 2)
        while (state.priority.holder != alice.id) passPriority()
        assertEquals(setOf<String?>(surge), castable())
    }

    // ---- The top or bottom of its owner's library

    // CR 400.3, 603.3a: its last controller chooses; the library is its owner's
    @Test
    fun itsControllerPutsItOnTheTopOrBottomOfItsOwnersLibrary() = listOf("top", "bottom").forEach { place ->
        scenario(players = 3) {
            bob.library("Island", "Swamp")
            bob.battlefield(sovereign)
            effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(sovereign), duration = Duration.Indefinitely)
            alice.hand(slay)
            alice.casts(slay, target = sovereign)
            allPass()
            allPass()
            assertEquals(carol.id, decision<Decision.May>().player)
            playOut(options = listOf(place))
            assertEquals(if (place == "top") listOf<String?>(sovereign, "Island", "Swamp") else listOf<String?>("Island", "Swamp", sovereign), bob.library.names)
        }
    }

    // ---- An enchantment turned face down

    // CR 708.2a: a 2/2 creature with no name and no abilities, so the discount ends too
    @Test
    fun theEnchantmentBecomesAFaceDownCreature() = scenario {
        alice.battlefield(mist, "Forest", "Forest", "Island", "Island", "Island", "Island", "Island")
        alice.hand(skulker, lurker)
        alice.casts(skulker, way = alternativeOf(skulker, Keyword.Morph), paying = listOf("Island", "Island#1"))
        playOut()
        assertEquals(2, state.battlefield.count { state.objOrThrow(it).tapped })
        val enchantment = card(mist)
        alice.activates(mist, paying = listOf("Forest", "Forest#1"))
        playOut()
        val o = state.objOrThrow(enchantment)
        assertTrue(o.faceDown)
        val seen = view()[enchantment]!!.characteristics!!
        assertEquals(listOf(arcanum.api.CardType.Creature), seen.types)
        assertEquals(2 to 2, seen.power to seen.toughness)
        assertTrue(seen.name.isNullOrEmpty())
        assertFalse(Engine.options(state, alice.id).any { it is Input.Activate && it.source == enchantment })
        val before = state.battlefield.count { state.objOrThrow(it).tapped }
        alice.casts(lurker, way = alternativeOf(lurker, Keyword.Morph))
        playOut()
        assertEquals(before + 3, state.battlefield.count { state.objOrThrow(it).tapped })
    }

    // ---- Life drained by attackers

    // CR 119.3, 608.2c, 614.1a: your attackers are counted as it resolves; "that much" is the life lost, doubled when the loss is
    @Test
    fun youGainTheLifeTheOpponentLost() = listOf(false, true).forEach { doubled ->
        scenario(players = 3) {
            alice.battlefield(bear, brute, ox)
            if (doubled) alice.battlefield(bleeding)
            alice.hand(cry)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(bear, ox, defender = "bob")
            alice.casts(cry, target = "carol")
            playOut()
            expect {
                alice.life shouldBe if (doubled) 24 else 22
                carol.life shouldBe if (doubled) 16 else 18
                bob.life shouldBe 20
            }
        }
    }

    // ---- A cost to attack or block

    // CR 508.1h-j: paid as it attacks; without the mana it can't
    @Test
    fun attackingCostsTwoMana() = scenario {
        alice.battlefield(brute, "Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brute)
        playOut()
        assertEquals(listOf(card(brute)), state.combat?.attackers?.map { it.id })
        expect { "Island".tapped shouldBe true }
    }

    @Test
    fun itCantAttackUnpaid() = scenario {
        alice.battlefield(brute, "Island")
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(brute) }
    }

    // CR 509.1d-f: its controller pays, not the attacking player
    @Test
    fun blockingCostsItsControllerTwoMana() = scenario {
        alice.battlefield(bear, "Swamp", "Swamp")
        bob.battlefield(brute, "Island", "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(brute to bear)
        playOut()
        assertEquals(listOf(card(brute)), state.combat?.blockers?.map { it.id })
        expect {
            "Island".tapped shouldBe true
            "Swamp".tapped shouldBe false
        }
    }

    // ---- A name repeated from the caster's graveyard

    // CR 603.2, 201.2a: the graveyard of the opponent casting the spell, not another player's; a creature spell only
    @Test
    fun aCreatureNamedLikeACardInItsCastersGraveyardCostsTenLife() = scenario(players = 3) {
        alice.battlefield(tyrant)
        alice.graveyard(bear)
        bob.graveyard(bear, balm)
        bob.hand(bear, balm)
        carol.hand(bear)
        alice.passes()
        bob.casts(balm)
        playOut()
        expect { bob.life shouldBe 22 }
        while (state.priority.holder != bob.id) passPriority()
        perform(Input.Cast(bob.id, state.zone(Zone.Hand, bob.id).single()))
        playOut()
        while (state.priority.holder != carol.id) passPriority()
        perform(Input.Cast(carol.id, state.zone(Zone.Hand, carol.id).single()))
        playOut()
        expect {
            alice.life shouldBe 20
            bob.life shouldBe 12
            carol.life shouldBe 20
        }
    }
}
