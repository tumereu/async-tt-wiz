package arcanum.engine.sets.emn

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.Host
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.Blb.bear
import arcanum.engine.sets.blb.Blb.boar
import arcanum.engine.sets.blb.Blb.charm
import arcanum.engine.sets.blb.Blb.giant
import arcanum.engine.sets.blb.Blb.heal
import arcanum.engine.sets.blb.Blb.idol
import arcanum.engine.sets.blb.Blb.mouse
import arcanum.engine.sets.blb.Blb.ogre
import arcanum.engine.sets.blb.Blb.ponder
import arcanum.engine.sets.blb.Blb.rabbit
import arcanum.engine.sets.blb.Blb.rabbitCall
import arcanum.engine.sets.blb.Blb.shock
import arcanum.engine.sets.blb.Blb.unsummon
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.abilityIndex
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * EMN chunk 10 in play: Equipment cast as though it had flash and attached by another object's trigger, a card that returns itself from the graveyard
 * alone, creature spells that cost their own controller more, countering a spell by what it targets, a meld pair that attacks, the extra turn after a
 * controlled one, and damage.
 */
class EmnChunk10CostsTokensDamageScenariosTest {
    private val armory = Cards.invent("Blessing of the Armory", "{W}", "Enchantment", """
        You may cast Aura and Equipment spells as though they had flash.
        Whenever an Equipment you control enters, you may attach it to target creature you control.
    """)
    private val glaive = Cards.invent("Wayfarer's Glaive", "{2}", "Artifact — Equipment", """
        Equipped creature gets +2/+1.
        Equip {4}
    """)
    private val lance = Cards.invent("Stonewall Lance", "{1}", "Artifact — Equipment", """
        Equipped creature gets +0/+3.
        Equip {2}
    """)
    private val buckler = Cards.invent("Prowling Buckler", "{2}", "Artifact Creature — Equipment Beast", """
        Equipped creature gets +1/+1.
        Reconfigure {3}
    """, "1/1")
    private val mantle = Cards.invent("Guiding Star Mantle", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +1/+1.
    """)
    private val commission = Cards.invent("Armorer's Commission", "{1}{R}", "Sorcery",
        "Create a colorless Equipment artifact token named Axe with \"Equipped creature gets +1/+0\" and equip {2}.")
    private val emptied = Cards.invent("Emptied Armory", "{5}{W}", "Sorcery",
        "Return all nonland permanent cards from your graveyard to the battlefield.")

    private val cadaver = Cards.invent("Restless Cadaver", "{3}{B}", "Creature — Zombie", """
        When this creature enters, create a 1/1 white Spirit creature token with flying.
        {1}{B}, Discard two cards: Return this card from your graveyard to the battlefield tapped.
    """, "2/2")
    private val scarecrow = Cards.invent("Wraith-Stuffed Scarecrow", "{4}", "Artifact Creature — Scarecrow",
        "Creature spells you cast cost {1} more to cast.", "4/4")
    private val lurker = Cards.invent("Millrace Ghoul", "{1}{B}", "Creature — Zombie", "Flash", "2/1")
    private val rebuff = Cards.invent("Warden's Rebuff", "{U}", "Instant", "Counter target spell that targets a permanent you control.")
    private val ruin = Cards.invent("Twofold Ruin", "{2}{B}{B}", "Sorcery", "Destroy two target creatures.")

    private val borough = "Dunmere, the Crawling Borough"
    private val boroughFace = face(borough, null, "Legendary Creature — Eldrazi Ooze", """
        Trample, haste
        Whenever Dunmere attacks, create two 3/2 colorless Eldrazi Horror creature tokens that are tapped and attacking.
    """, "7/4", null, null)
    private val garrison = Cards.inventFaces("Meld:Dunmere Battlements",
        face("Dunmere Garrison", "{2}{R}", "Creature — Human Soldier", """
            Whenever this creature attacks, create two 1/1 red Human creature tokens that are tapped and attacking.
            (Melds with Dunmere Battlements.)
        """, "2/3", null, null), boroughFace)
    private val battlements = Cards.inventFaces("Meld:Dunmere Garrison",
        face("Dunmere Battlements", null, "Land", """
            {T}: Add {C}.
            {R}, {T}: Target creature gains haste until end of turn.
            {3}{R}{R}, {T}: If you both own and control this land and a creature named Dunmere Garrison, exile them, then meld them into Dunmere, the Crawling Borough.
        """, null, null, null), boroughFace)

    private val ulgoroth = Cards.invent("Ulgoroth, the Foretold Ruin", "{13}", "Legendary Creature — Eldrazi", """
        This spell costs {1} less to cast for each card type among cards in your graveyard.
        When you cast this spell, you gain control of target opponent during that player's next turn. After that turn, that player takes an extra turn.
        Flying, trample, protection from instants
    """, "13/13")
    private val spinner = Cards.invent("Spinner of Sparks", "{2}{R}", "Creature — Human Shaman", """
        Reach (This creature can block creatures with flying.)
        Whenever you cast an instant or sorcery spell, this creature deals 1 damage to target creature an opponent controls.
    """, "1/4")
    private val banquet = Cards.invent("Crimson Banquet", "{2}{R}", "Sorcery", """
        Crimson Banquet deals damage to target opponent or planeswalker equal to the number of Vampires you control.
        Draw a card.
    """)
    private val vampire = Cards.invent("Cellar Vampire", "{1}{B}", "Creature — Vampire", "", "2/2")
    private val captain = Cards.invent("Orsolo, Muster Captain", "{2}{W}", "Legendary Planeswalker — Orsolo", "[+1]: You gain 1 life.", loyalty = "4")

    private fun Scenario.libraries() = players.forEach { it.library(*Array(6) { "Swamp" }) }

    /** Exactly the ones [among] these the open target decision offers; fails when it offers any other. */
    private fun Scenario.offeredTargets(vararg among: String): Set<String> {
        val options = decision<Decision.Targets>().options
        val named = among.filter { target(it) in options }.toSet()
        assertEquals(named.size, options.size, "Other targets offered as well: $options")
        return named
    }

    /** Those of [among], cards in her hand, that Alice may cast now. */
    private fun Scenario.castable(vararg among: String): Set<String> {
        val offered = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().map { it.card }
        return among.filter { card(it) in offered }.toSet()
    }

    private fun Scenario.pays() = answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))

    /** [player] casts [name] from their hand and it resolves; returns the mana it cost. */
    private fun Scenario.castFor(name: String, player: ScenarioPlayer = alice): String {
        perform(Input.Cast(player.id, card(name, owner = player, zone = Zone.Hand)))
        val cost = decision<Decision.ManaPayment>().cost.toString()
        pays()
        resolveAll()
        return cost
    }

    private fun Scenario.attachedTo(equipment: String): TargetRef? = state.objOrThrow(card(equipment)).attachedTo

    /** Alice casts [equipment] and its trigger waits for its target. */
    private fun Scenario.equipmentEnters(equipment: String) {
        alice.casts(equipment)
        resolveAll()
    }

    private fun Scenario.attackBob(attacker: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(attacker, defender = "bob")
    }

    // ---- Equipment attached as it enters

    // CR 601.3b, 603.3d, 608.2c: in Bob's turn, to a creature of hers; "it" is the Equipment, not the enchantment (which can't be attached, CR 701.3b)
    @Test
    fun equipmentCastInBobsTurnIsAttachedAtOnce() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(armory, bear, ogre, "Plains", "Plains")
        alice.hand(glaive)
        bob.battlefield(boar)
        carol.battlefield(giant)
        equipmentEnters(glaive)
        assertEquals(setOf(bear, ogre), offeredTargets(bear, ogre, boar, giant))
        targets(ogre)
        resolveAll()
        may(true)
        assertEquals<TargetRef?>(TargetRef.Object(card(ogre)), attachedTo(glaive))
        expect {
            ogre.power shouldBe 5
            ogre.toughness shouldBe 4
            bear.power shouldBe 2
        }
    }

    // CR 603.5: "you may" is answered as the ability resolves
    @Test
    fun attachingItIsOptional() = scenario {
        alice.battlefield(armory, bear, ogre, "Plains", "Plains")
        alice.hand(glaive)
        equipmentEnters(glaive)
        targets(bear)
        resolveAll()
        may(false)
        assertNull(attachedTo(glaive))
        expect { bear.power shouldBe 2 }
    }

    // CR 601.3b: Aura and Equipment spells (an Equipment that is a creature too), no other artifact, enchantment, creature or sorcery
    @Test
    fun onlyAurasAndEquipmentAreCastAsThoughWithFlash() = scenario {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(armory, "Plains", "Plains", "Plains")
        alice.hand(glaive, buckler, mantle, heal, idol, charm, rabbit, rabbitCall)
        bob.battlefield(bear)
        assertEquals(setOf(glaive, buckler, mantle, heal), castable(glaive, buckler, mantle, heal, idol, charm, rabbit, rabbitCall))
    }

    // CR 603.2c: two that enter together trigger it twice, and each ability attaches its own
    @Test
    fun equipmentEnteringTogetherIsAttachedEachByItsOwnAbility() = scenario {
        alice.battlefield(armory, bear)
        alice.graveyard(glaive, lance)
        alice.hand(emptied)
        alice.castsWithoutCosts(emptied)
        playOut(bear)
        expect {
            bear.power shouldBe 4
            bear.toughness shouldBe 6
        }
    }

    // CR 603.6a: a token enters as a card does; an Equipment of Bob's isn't one she controls
    @Test
    fun anEquipmentTokenIsAttachedAndBobsEquipmentIsNot() = scenario {
        alice.battlefield(armory, bear)
        alice.hand(commission)
        bob.battlefield(boar)
        bob.hand(glaive)
        bob.castsWithoutCosts(glaive)
        playOut()
        assertNull(pending)
        assertNull(attachedTo(glaive))
        alice.castsWithoutCosts(commission)
        playOut(bear)
        assertEquals(1, tokens("Axe").size)
        expect { bear.power shouldBe 3 }
    }

    // CR 301.5c, 702.151b: with reconfigure, an Equipment that is a creature can equip one, and then is no creature
    @Test
    fun aCreatureEquipmentWithReconfigureIsAttached() = scenario {
        alice.battlefield(armory, bear, "Plains", "Plains")
        alice.hand(buckler)
        equipmentEnters(buckler)
        assertEquals(setOf(bear, buckler), offeredTargets(bear, buckler))
        targets(bear)
        playOut()
        expect {
            bear.power shouldBe 3
            buckler.types shouldBe listOf(CardType.Artifact)
        }
    }

    // CR 301.5c, 701.3b: an Equipment can't equip itself, so with itself as the target nothing happens
    @Test
    fun aCreatureEquipmentIsntAttachedToItself() = scenario {
        alice.battlefield(armory, bear, "Plains", "Plains")
        alice.hand(buckler)
        equipmentEnters(buckler)
        targets(buckler)
        playOut()
        assertNull(attachedTo(buckler))
        expect { buckler.types shouldBe listOf(CardType.Artifact, CardType.Creature) }
    }

    // CR 400.7: returned to her hand before the ability resolves, there's nothing to attach
    @Test
    fun equipmentGoneByThenIsntAttached() = scenario {
        alice.battlefield(armory, bear, "Plains", "Plains")
        alice.hand(buckler)
        bob.hand(unsummon)
        equipmentEnters(buckler)
        targets(bear)
        bob.castsWithoutCosts(unsummon, target = buckler)
        playOut()
        expect {
            alice.hand has buckler
            bear.power shouldBe 2
        }
    }

    // ---- A card that returns itself

    // CR 113.6m: the ability moves its card out of the graveyard, so it functions only there: neither on the battlefield nor in her hand
    @Test
    fun theCadaverReturnsOnlyFromTheGraveyard() = scenario {
        alice.battlefield(cadaver, "Swamp", "Swamp")
        alice.hand(cadaver, bear, boar)
        alice.graveyard(cadaver)
        val offered = Engine.options(state, alice.id).filterIsInstance<Input.Activate>().map { it.source }.filter { nameOf(state.objOrThrow(it)) == cadaver }
        assertEquals(listOf(card(cadaver, zone = Zone.Graveyard)), offered)
    }

    // CR 400.7: activated twice, it returns for the ability that resolves first; dead again, it's a new object that the other one doesn't return
    @Test
    fun theOtherActivationDoesntReturnTheCadaverAgain() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Mountain")
        alice.graveyard(cadaver)
        alice.hand(bear, boar, ogre, giant, shock)
        alice.activates(cadaver, choosing = listOf(bear, boar), paying = listOf("Swamp#0", "Swamp#1"))
        alice.activates(cadaver, choosing = listOf(ogre, giant), paying = listOf("Swamp#2", "Swamp#3"))
        allPass()
        expect {
            cadaver.zone shouldBe Zone.Battlefield
            cadaver.tapped shouldBe true
            stack.size shouldBe 2
        }
        alice.casts(shock, target = cadaver)
        allPass()
        expect { alice.graveyard has cadaver }
        resolveAll()
        expect { alice.graveyard has cadaver }
        assertEquals(1, tokens("Spirit Token").size)
    }

    // ---- Costs

    // CR 601.2f: each of the two adds {1} to a creature spell of hers, nothing to her other spells or to Bob's creature spells
    @Test
    fun eachScarecrowMakesHerCreatureSpellsCostMore() = scenario(players = 3) {
        alice.battlefield(scarecrow, scarecrow, "Forest", "Forest", "Forest", "Forest", "Island")
        alice.hand(bear, ponder)
        alice.library("Swamp")
        bob.battlefield("Swamp", "Swamp")
        bob.hand(lurker)
        assertEquals("{U}", castFor(ponder))
        assertEquals("{3}{G}", castFor(bear))
        alice.passes()
        assertEquals("{1}{B}", castFor(lurker, bob))
        expect {
            alice.battlefield has bear
            bob.battlefield has lurker
        }
    }

    // CR 113.6: the ability works on the battlefield alone, so a Scarecrow doesn't raise its own cost
    @Test
    fun onlyTheSecondScarecrowCostsMore() = scenario {
        alice.battlefield(*Array(9) { "Swamp" })
        alice.hand(scarecrow, scarecrow)
        assertEquals("{4}", castFor(scarecrow))
        assertEquals("{5}", castFor(scarecrow))
    }

    // ---- Countering by what a spell targets

    // CR 115.9b: one target of several is enough, an Aura spell's too; not a spell that targets Alice herself or only another player's permanent
    @Test
    fun theRebuffNeedsOneTargetThatAliceControls() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(bear, ogre, "Island")
        alice.hand(rebuff)
        bob.battlefield(boar)
        bob.hand(shock, unsummon, ruin)
        carol.battlefield(giant)
        carol.hand(mantle)
        bob.castsWithoutCosts(shock, target = "alice")
        bob.castsWithoutCosts(unsummon, target = boar)
        carol.castsWithoutCosts(mantle, target = ogre)
        bob.castsWithoutCosts(ruin, targets = listOf(bear, giant))
        alice.casts(rebuff)
        assertEquals(setOf(ruin, mantle), offeredTargets(ruin, mantle, shock, unsummon))
        targets(ruin)
        pays()
        resolveAll()
        expect {
            bob.graveyard has ruin
            alice.battlefield has bear
            carol.battlefield has giant
            ogre.power shouldBe 4
            alice.life shouldBe 18
        }
    }

    // CR 115.9b, 608.2b: her bear, gone by then, is ignored, so the spell targets nothing of hers and the Rebuff doesn't resolve
    @Test
    fun theRebuffFailsOnceHerPermanentIsGone() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(bear, "Island")
        alice.hand(rebuff)
        bob.hand(unsummon, ruin)
        carol.battlefield(giant)
        bob.castsWithoutCosts(ruin, targets = listOf(bear, giant))
        alice.casts(rebuff, target = ruin)
        bob.castsWithoutCosts(unsummon, target = bear)
        resolveAll()
        expect {
            alice.hand has bear
            alice.graveyard has rebuff
            carol.graveyard has giant
        }
    }

    // ---- The meld pair attacks

    // CR 701.42a, 702.10b, 508.4: melded in the main phase it attacks at once, and each Horror attacks the player Alice chooses
    @Test
    fun theBoroughAttacksTheTurnItMelds() = scenario(players = 3) {
        alice.battlefield(battlements, garrison, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.activates(battlements, ability = abilityIndex(battlements, "meld them"))
        resolveAll()
        expect { alice.battlefield.size shouldBe 6 }
        attackBob(borough)
        resolveAll()
        targets("bob")
        targets("carol")
        val horrors = tokens("Eldrazi Horror Token")
        assertEquals(2, horrors.size)
        assertTrue(horrors.all { state.objOrThrow(it).tapped })
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 10
            carol.life shouldBe 17
        }
    }

    // CR 400.7, 506.4: melded once the Garrison attacks, the Borough is a new permanent that isn't attacking and never attacked (508.3a); the Humans go on
    @Test
    fun meldedDuringCombatTheBoroughIsntAttacking() = scenario {
        alice.battlefield(battlements, garrison, "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        attackBob(garrison)
        resolveAll()
        alice.activates(battlements, ability = abilityIndex(battlements, "meld them"))
        resolveAll()
        val humans = tokens("Human Token")
        assertEquals(2, humans.size)
        assertEquals(humans.toSet(), state.combat!!.attackers.map { it.id }.toSet())
        assertTrue(tokens("Eldrazi Horror Token").isEmpty())
        expect {
            borough.power shouldBe 7
            borough.tapped shouldBe false
        }
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }

    // ---- The turn after a controlled one

    // CR 800.4a: Alice's control of Carol ends as she leaves the game; the extra turn, which controls nobody, still follows Carol's next turn (CR 500.7)
    @Test
    fun carolTakesTheExtraTurnThoughTheCasterLeft() = scenario(players = 4) {
        libraries()
        alice.hand(ulgoroth)
        alice.castsWithoutCosts(ulgoroth)
        targets("carol")
        playOut()
        perform(Input.Concede(alice.id))
        advanceTo(TurnStep.Upkeep, turn = 2)
        assertEquals(bob.id, state.turn.active)
        for (number in 3..4) {
            advanceTo(TurnStep.Upkeep, turn = number)
            assertEquals(carol.id, state.turn.active)
            assertEquals(carol.id, Host.decider(state, carol.id))
        }
        advanceTo(TurnStep.Upkeep, turn = 5)
        assertEquals(dave.id, state.turn.active)
    }

    // CR 724.1a, 500.7: of two controls of the same turn the later works, but each ability adds its own extra turn after it
    @Test
    fun twoOfThemGiveTwoExtraTurns() = scenario(players = 3) {
        libraries()
        alice.hand(ulgoroth)
        bob.hand(ulgoroth)
        alice.castsWithoutCosts(ulgoroth)
        targets("carol")
        playOut()
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.castsWithoutCosts(ulgoroth)
        targets("carol")
        playOut()
        advanceTo(TurnStep.Upkeep, turn = 3)
        assertEquals(carol.id, state.turn.active)
        assertEquals(bob.id, Host.decider(state, carol.id))
        for (number in 4..5) {
            advanceTo(TurnStep.Upkeep, turn = number)
            assertEquals(carol.id, state.turn.active)
            assertEquals(carol.id, Host.decider(state, carol.id))
        }
        advanceTo(TurnStep.Upkeep, turn = 6)
        assertEquals(alice.id, state.turn.active)
    }

    // ---- Damage

    // CR 603.3, 603.3d: an opponent's creature, and before the spell itself resolves: with the spell's 2 damage the Ogre dies
    @Test
    fun theSpinnerHitsAnOpponentsCreatureBeforeTheSpell() = scenario(players = 3) {
        alice.battlefield(spinner, bear, "Mountain")
        alice.hand(shock)
        bob.battlefield(mouse)
        carol.battlefield(ogre)
        alice.casts(shock, target = ogre)
        assertEquals(setOf(mouse, ogre), offeredTargets(spinner, bear, mouse, ogre))
        targets(ogre)
        allPass()
        expect {
            stack has shock
            ogre.view.obj?.damage shouldBe 1
        }
        allPass()
        expect { carol.graveyard has ogre }
    }

    // CR 115.1a, 608.2h: an opponent or a planeswalker; the Vampires are counted as it resolves, one of two gone by then
    @Test
    fun theBanquetCountsTheVampiresThatAreLeft() = scenario(players = 3) {
        alice.battlefield(vampire, vampire, "Mountain", "Mountain", "Mountain")
        alice.hand(banquet)
        alice.library("Forest")
        bob.hand(shock)
        carol.battlefield(captain, counters = listOf(CounterKind.Loyalty to 4))
        alice.casts(banquet)
        assertEquals(setOf("bob", "carol", captain), offeredTargets("alice", "bob", "carol", captain, vampire))
        targets(captain)
        pays()
        bob.castsWithoutCosts(shock, target = vampire)
        resolveAll()
        expect {
            card(captain).counters(CounterKind.Loyalty) shouldBe 3
            alice.hand has "Forest"
        }
    }
}
