package arcanum.engine.sets.reaudit3

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.CastWay
import arcanum.engine.input.Input
import arcanum.engine.mutate.Mutate
import arcanum.engine.query.Lki
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 3 batch 94 (push 2026-12-22), played: a Room judged as it enters, cards turned face up in exile, prepared spells and
 * Adventures that have left their zone, copies of a mutated melded permanent, a player leaving while another casts a spell or while something resolves, what looks
 * back at a player leaving, and attacks of earlier in the turn. The cards are invented, with real cards' wordings.
 */
class Reaudit3CrFixes94ScenariosTest {
    private val bear = Cards.invent("Hollow Bear C94", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Slag Ogre C94", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val doom = Cards.invent("Final Doom C94", "{1}{B}", "Instant", "Destroy target creature.")
    private val twin = Cards.invent("Mirror Shape C94", "{2}{U}", "Sorcery", "Create a token that's a copy of target creature.")

    private fun Scenario.libraries() = players.forEach { p -> p.library(*Array(8) { "Island" }) }
    private fun lands(player: ScenarioPlayer, name: String, count: Int) = player.battlefield(*Array(count) { name })
    private fun Scenario.concedes(player: ScenarioPlayer) = perform(Input.Concede(player.id))

    // ---- 1. A Room as it enters

    private val room = Cards.inventFaces("Split",
        face("Drowned Gallery C94", "{3}{U}", "Enchantment — Room", "", null, null, null),
        face("Sunken Stair C94", "{1}{U}", "Enchantment — Room", "", null, null, null))
    private val heavy = Cards.invent("Weight of Ages C94", "{2}{W}", "Enchantment", "Permanents your opponents control with mana value 4 or greater enter tapped.")
    private val light = Cards.invent("Drag of Trifles C94", "{2}{W}", "Enchantment", "Permanents your opponents control with mana value 1 or less enter tapped.")
    private val tide = Cards.invent("Charged Tide C94", "{2}{U}", "Enchantment", "Blue enchantments you control enter with an additional charge counter on them.")

    // CR 709.5d, 614.12, 202.2: the half cast as a spell is unlocked as it enters, so it has that half's mana value and colour
    @Test
    fun aRoomEntersWithTheHalfThatWasCast() {
        for ((face, tapper, tapped) in listOf(Triple(0, heavy, true), Triple(1, heavy, false), Triple(0, light, false), Triple(1, light, false))) scenario(players = 3) {
            lands(alice, "Island", 4)
            alice.battlefield(tide)
            bob.battlefield(tapper)
            alice.hand(room)
            alice.casts(room, way = CastWay(face = face))
            playOut()
            val o = state.objOrThrow(card(room, zone = Zone.Battlefield))
            assertEquals(tapped, o.tapped, "half $face under $tapper")
            assertEquals(1, o.counters(CounterKind.Named("charge")))
        }
    }

    // ---- 2. Turned face up in exile

    private val informant = Cards.invent("Ashmask Informant C94", "{3}{R}", "Creature — Human Rogue",
        "Whenever this creature or another creature you control is turned face up, that creature deals damage equal to its power to each opponent.", "3/3")
    private val tale = Cards.invent("Tale of the Buried C94", "{1}{B}{B}", "Enchantment — Saga", """
        (As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)
        I — Search your library for a card, exile it face down, then shuffle.
        II — Turn the exiled card face up. If it's a creature card, you lose life equal to its mana value.
        III — You may put the exiled card onto the battlefield if it's a creature card. If you don't put it onto the battlefield, put it into its owner's hand.
    """)
    private val colossus = Cards.invent("Buried Colossus C94", "{7}", "Artifact Creature — Golem", "", "7/7")
    private val lurker = Cards.invent("Veiled Lurker C94", "{3}{R}", "Creature — Beast", "Morph {R}", "4/4")

    // CR 708.8, 109.2: the card in exile is no creature
    @Test
    fun aCardTurnedFaceUpInExileIsNoCreatureTurnedFaceUp() = scenario(players = 3) {
        libraries()
        alice.library(colossus)
        alice.battlefield(informant)
        alice.hand(tale)
        alice.castsWithoutCosts(tale)
        playOut(colossus)
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        playOut()
        assertEquals(false, state.objOrThrow(card(colossus, zone = Zone.Exile)).faceDown)
        expect {
            alice.life shouldBe 13
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 708.8: a creature on the battlefield is (passes before the fix too)
    @Test
    fun aCreatureTurnedFaceUpIs() = scenario(players = 3) {
        lands(alice, "Mountain", 1)
        alice.battlefield(informant)
        alice.battlefield(lurker, faceDown = true)
        perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(lurker) })
        playOut()
        expect {
            bob.life shouldBe 16
            carol.life shouldBe 16
        }
    }

    // ---- 3. Prepared spells of earlier in the turn

    private val scholar = Cards.inventFaces("Prepare",
        face("Ardent Scholar C94", "{2}{U}", "Creature — Human Wizard", "This creature enters prepared.", "2/2", null, null),
        face("Current Study C94", "{2}{U}", "Sorcery", "Draw a card.", null, null, null))
    private val hall = Cards.invent("Lecture Hall C94", "{1}{U}", "Enchantment", "The first prepared spell you cast each turn costs {1} less to cast.")
    private val records = Cards.invent("Evening Records C94", "{1}{U}", "Enchantment", "At the beginning of your end step, if you've cast a prepared spell this turn, you gain 3 life.")

    private fun Scenario.begins(name: String): Decision.ManaPayment {
        perform(Input.Cast(alice.id, cards(name, zone = Zone.Exile).first().id))
        return decision()
    }

    // CR 723.3c, d, 608.2h: a prepared spell that has resolved was cast all the same
    @Test
    fun aResolvedPreparedSpellWasCast() = scenario(players = 3) {
        libraries()
        lands(alice, "Island", 8)
        alice.battlefield(hall, records)
        alice.hand(scholar, scholar)
        repeat(2) { alice.castsWithoutCosts(scholar); playOut() }
        assertEquals("{1}{U}", begins("Current Study C94").cost.toString())
        playOut()
        assertEquals("{2}{U}", begins("Current Study C94").cost.toString())
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.life shouldBe 23 }
    }

    // CR 603.4: none was cast
    @Test
    fun withoutAPreparedSpellNothingIsRecorded() = scenario(players = 3) {
        libraries()
        alice.battlefield(records)
        alice.hand(bear)
        alice.castsWithoutCosts(bear)
        playOut()
        advanceTo(TurnStep.End)
        playOut()
        expect { alice.life shouldBe 20 }
    }

    // ---- 4. Adventures that have left

    private val giant = Cards.inventFaces("Adventure",
        face("Ridgeback Giant C94", "{2}{R}", "Creature — Giant", "", "4/3", null, null),
        face("Crush C94", "{R}", "Instant — Adventure", "Crush C94 deals 2 damage to any target.", null, null, null))
    private val pyre = Cards.invent("Lorekeeper's Pyre C94", "{2}{B}", "Enchantment",
        "At the beginning of your end step, if one or more creatures that have an Adventure died this turn, you gain 3 life.")

    // CR 716.2a, b, 608.2h: a creature that died had its Adventure, a token copy of it too
    @Test
    fun aCreatureThatDiedHadAnAdventure() {
        for ((dies, gained) in listOf("card" to 3, "token" to 3, "other" to 0)) scenario(players = 3) {
            libraries()
            alice.battlefield(pyre)
            bob.battlefield(giant, bear)
            alice.hand(doom, twin)
            if (dies == "token") { alice.castsWithoutCosts(twin, target = giant); playOut() }
            val target = when (dies) { "card" -> giant; "other" -> bear; else -> null }
            if (target != null) alice.castsWithoutCosts(doom, target = target)
            else {
                val token = state.battlefield.single { state.objOrThrow(it).isToken }
                drive { r ->
                    val act = arcanum.engine.action.Act(r, arcanum.engine.action.Asker.NONE)
                    arcanum.engine.action.Actions.move(act, null, listOf(arcanum.engine.action.PlannedMove(token, Zone.Graveyard)))
                    arcanum.engine.Progress.Done
                }
            }
            playOut()
            advanceTo(TurnStep.End)
            playOut()
            assertEquals(20 + gained, alice.life, dies)
        }
    }

    // ---- 5. Copies of a melded permanent with a creature mutated under it

    private val stalker = Cards.invent("Reef Stalker C94", "{4}{U}", "Creature — Nightmare Squid",
        "Mutate {U} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)\nFlying", "3/3")
    private val forge = Cards.inventFaces("Meld:Iron Heart C94",
        face("Iron Hall C94", "{3}", "Artifact", """
            {T}: Add {C}.
            {3}{R}{R}, {T}: If you both own and control this artifact and a creature named Iron Heart C94, exile them, then meld them into Ironwork Colossus C94.
        """.trimIndent(), null, null, null),
        face("Ironwork Colossus C94", null, "Legendary Artifact Creature — Construct", "Trample", "7/4", null, "R"))
    private val heart = Cards.inventFaces("Meld:Iron Hall C94",
        face("Iron Heart C94", "{3}{R}", "Artifact Creature — Construct", "Haste\n(Melds with Iron Hall C94.)", "3/3", null, null),
        face("Ironwork Colossus C94", null, "Legendary Artifact Creature — Construct", "Trample", "7/4", null, "R"))
    private val clone = Cards.invent("Pliant Shape C94", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")

    // CR 731.2a, 702.140e, 707.2: what is merged under the melded permanent gives its abilities to copies too; the other meld card still nothing (CR 713.5c)
    @Test
    fun aCopyOfAMutatedMeldedPermanentHasAllItsAbilities() {
        for (copier in listOf(twin, clone)) for (where in listOf(Mutate.UNDER, Mutate.ON_TOP)) scenario(players = 3) {
            libraries()
            lands(alice, "Island", 1)
            alice.battlefield(forge, heart)
            alice.hand(stalker)
            bob.hand(copier)
            alice.activatesWithoutCosts(forge, ability = 1)
            playOut()
            alice.casts(stalker, way = alternativeOf(stalker, Keyword.Mutate.Kind), target = forge)
            allPass()
            answer(Answer.Option(where))
            playOut()
            bob.castsWithoutCosts(copier, targets = if (copier == twin) listOf(forge) else emptyList())
            playOut(forge)
            val copy = state.battlefield.single { view()[it]?.controller == bob.id }
            val c = view()[copy]!!.characteristics!!
            assertEquals(if (where == Mutate.UNDER) "Ironwork Colossus C94" else stalker, c.name)
            assertTrue(c.hasKeyword(Keyword.Flying) && c.hasKeyword(Keyword.Trample), "$copier $where: ${c.abilities.map { it.ability }}")
            assertTrue(!c.hasKeyword(Keyword.Haste))
        }
    }

    // ---- 6. A player leaves while another casts a spell or activates an ability

    private val edict = Cards.invent("Final Edict C94", "{1}{B}", "Instant", "Destroy target creature an opponent controls.")
    private val pilferer = Cards.invent("Mind Pilferer C94", "{2}{U}", "Creature — Rogue",
        "Whenever this creature deals combat damage to a player, exile the top card of that player's library. You may cast that card for as long as it remains exiled, and mana of any type can be spent to cast that spell.", "2/2")
    private val poach = Cards.invent("Lasting Poach C94", "{2}{U}", "Sorcery", "Gain control of target artifact.")
    private val cog = Cards.invent("Humming Cog C94", "{2}", "Artifact", "{1}, {T}: You gain 1 life.\n{1}: You gain 2 life.")

    /** Carol begins to cast the Edict with Bob's two creatures, and [alices] of Alice's, to choose from. */
    private fun Scenario.carolsEdict(alices: Int) {
        turn(2, active = carol)
        lands(carol, "Swamp", 2)
        carol.hand(edict)
        bob.battlefield(bear, ogre)
        repeat(alices) { alice.battlefield(bear) }
        perform(Input.Cast(carol.id, card(edict)))
        assertEquals(2 + alices, decision<Decision.Targets>().options.size)
    }

    private fun Scenario.carolHasThePriority() {
        assertNull(pending)
        assertTrue(state.stack.isEmpty() && state.stackItems.isEmpty())
        assertEquals(carol.id, state.priority.holder)
        assertTrue(state.player(bob.id).lost)
        assertTrue(state.objects.values.none { it.owner == bob.id && it.zone != Zone.Outside })
    }

    // CR 734.1, 800.4a: no target is left, so the spell can't be cast and returns to her hand
    @Test
    fun aCastThatCantBeFinishedIsTakenBackAsAPlayerLeaves() = scenario(players = 3) {
        carolsEdict(alices = 0)
        concedes(bob)
        carolHasThePriority()
        expect { carol.hand has edict }
        concedes(carol)
        assertTrue(Engine.options(state, alice.id).isEmpty())
    }

    // CR 601.2c, 800.4a: the cast goes on among the targets left; taken back, Bob has left all the same
    @Test
    fun aCastGoesOnOrIsTakenBackAfterAPlayerLeft() {
        for (cancels in listOf(true, false)) scenario(players = 3) {
            carolsEdict(alices = 2)
            concedes(bob)
            val asked = decision<Decision.Targets>()
            assertEquals(cards(bear, owner = alice).map { TargetRef.Object(it.id) }.toSet(), asked.options.toSet())
            if (cancels) {
                perform(Input.Cancel(carol.id))
                carolHasThePriority()
                expect { carol.hand has edict }
            } else {
                answer(Answer.Targets(listOf(asked.options.first())))
                playOut()
                expect { alice.battlefield.size shouldBe 1 }
            }
        }
    }

    // CR 104.3a: and its caster may concede too, one after the other leaving
    @Test
    fun theCasterMayConcedeAfterAnotherLeft() = scenario(players = 4) {
        carolsEdict(alices = 2)
        concedes(bob)
        concedes(carol)
        assertNull(pending)
        assertTrue(state.stack.isEmpty())
        assertTrue(state.player(bob.id).lost && state.player(carol.id).lost)
        assertTrue(state.objects.values.none { it.owner in listOf(bob.id, carol.id) && it.zone != Zone.Outside })
        assertEquals(dave.id, state.priority.holder)
    }

    // CR 104.1, 104.3a: nor does an agreed result meanwhile stop at it
    @Test
    fun aResultIsAgreedAfterAnotherLeft() = scenario(players = 4) {
        carolsEdict(alices = 2)
        concedes(bob)
        perform(Input.AgreedResult(arcanum.engine.setup.GameResult.Won(alice.id)))
        assertEquals(listOf(alice.id), state.players.filter { !it.lost }.map { it.id })
    }

    // CR 800.4a, 400.7: the spell Carol casts is Bob's card and leaves the game with him
    @Test
    fun aSpellTheLeaverOwnsIsNoLongerCast() = scenario(players = 3) {
        libraries()
        turn(2, active = carol)
        bob.library(bear)
        lands(carol, "Forest", 2)
        carol.battlefield(pilferer)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(carol.id, listOf(Attack(card(pilferer), TargetRef.Player(bob.id)))))
        advanceTo(TurnStep.PostcombatMain)
        perform(Input.Cast(carol.id, card(bear), Engine.options(state, carol.id).filterIsInstance<Input.Cast>().single { it.card == card(bear) }.way))
        assertEquals(carol.id, decision<Decision.ManaPayment>().player)
        concedes(bob)
        carolHasThePriority()
        assertEquals(0, state.battlefield.count { nameOf(state.objOrThrow(it)) == "Forest" && state.objOrThrow(it).tapped })
    }

    // CR 602.2b, 118.3, 734.1: what can no longer be tapped for the cost isn't activated; CR 113.7a: an ability that costs only mana doesn't need its source
    @Test
    fun anAbilityOfWhatTheLeaverOwns() {
        for (ability in 0..1) scenario(players = 3) {
            turn(2, active = carol)
            lands(carol, "Island", 2)
            bob.battlefield(cog)
            carol.hand(poach)
            carol.castsWithoutCosts(poach, target = cog)
            playOut()
            val origin = view()[card(cog)]!!.characteristics!!.abilities[ability].origin
            perform(Input.Activate(carol.id, card(cog), origin))
            decision<Decision.ManaPayment>()
            concedes(bob)
            if (ability == 0) carolHasThePriority()
            playOut()
            expect { carol.life shouldBe if (ability == 0) 20 else 22 }
        }
    }

    // ---- 7. A spell or ability whose Stack object leaves with a player resolves fully

    private val toll = Cards.invent("Harrowing Toll C94", "{2}{B}", "Sorcery", "Each opponent sacrifices a creature of their choice. You draw two cards.")
    private val bell = Cards.invent("Levelling Bell C94", "{4}", "Artifact", "{3}, {T}: Each player sacrifices a creature of their choice.")
    private val echo = Cards.invent("Borrowed Echo C94", "{U}{U}", "Instant", "Copy target instant or sorcery spell.")
    private val heist = Cards.invent("Spell Heist C94", "{U}{U}", "Instant", "Gain control of target spell.")

    private fun ScenarioPlayer.creatures() = battlefield(bear, ogre)

    // CR 608.2m, 800.4a: Alice's spell is Bob's card; he leaves asked what to sacrifice
    @Test
    fun aSpellTheLeaverOwnsResolvesFully() = scenario(players = 3) {
        libraries()
        bob.creatures()
        carol.creatures()
        bob.exile(toll)
        alice.castsWithoutCosts(toll)
        resolve()
        assertEquals(bob.id, pending!!.player)
        concedes(bob)
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        playOut(ogre)
        expect {
            carol.battlefield lacks ogre
            carol.battlefield has bear
            alice.hand.size shouldBe 2
        }
        assertEquals(alice.id, state.priority.holder)
    }

    // CR 608.2m, 800.4f-h: the spell's or ability's controller leaves; the others still do what it says
    @Test
    fun whatTheLeaverControlsResolvesFully() {
        for (source in listOf(toll, bell)) scenario(players = 4) {
            libraries()
            players.drop(1).forEach { it.creatures() }
            if (source == bell) alice.battlefield(bell) else alice.hand(toll)
            if (source == bell) alice.activatesWithoutCosts(bell) else alice.castsWithoutCosts(toll)
            resolve()
            assertEquals(bob.id, pending!!.player)
            answer(Answer.Objects(listOf(card(ogre, owner = bob))))
            assertEquals(carol.id, pending!!.player)
            concedes(alice)
            playOut(ogre)
            for (p in listOf(bob, carol, dave)) assertEquals(listOf(bear), state.battlefield.filter { view()[it]?.controller == p.id }.map { nameOf(state.objOrThrow(it)) }, "$source ${p.id}")
            assertTrue(state.stack.isEmpty())
            assertEquals(bob.id, state.priority.holder)
        }
    }

    // CR 608.2m, 707.10, 800.4a: a copy Bob put on the Stack that Carol controls by now is hers as it resolves
    @Test
    fun aCopyTheLeaverMadeResolvesForItsController() = scenario(players = 4) {
        libraries()
        players.forEach { it.creatures() }
        lands(carol, "Island", 2)
        alice.hand(toll)
        bob.hand(echo)
        carol.hand(heist)
        alice.castsWithoutCosts(toll)
        bob.castsWithoutCosts(echo, target = toll)
        resolve()
        while (state.priority.holder != carol.id) passPriority()
        perform(Input.Cast(carol.id, card(heist)))
        answer(Answer.Targets(decision<Decision.Targets>().options.filter { (it as TargetRef.Object).id is ObjectId.StackItem }))
        playOutUntilAsked()
        resolve()
        // Dave, Alice and Bob sacrifice, Carol draws
        while (pending!!.player != bob.id) answer(Answer.Objects(listOf(decision<Decision.ChooseObjects>().options.first())))
        concedes(bob)
        playOut(bear)
        assertEquals(2, state.player(carol.id).hand.size)
    }

    /** Pays and resolves the Heist only. */
    private fun Scenario.playOutUntilAsked() {
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        resolve()
    }

    // ---- 8. What looks back at a player leaving

    private val ledger = Cards.invent("Mourner's Ledger C94", "{2}{B}", "Enchantment", "Whenever a creature leaves the battlefield, you gain 1 life.")
    private val seize = Cards.invent("Lasting Claim C94", "{2}{U}", "Sorcery", "Gain control of target enchantment.")
    private val lure = Cards.invent("Lasting Lure C94", "{2}{U}", "Sorcery", "Gain control of target creature.")
    private val rage = Cards.invent("Borrowed Rage C94", "{2}{R}", "Sorcery", "Gain control of target creature until end of turn.")
    private val wake = Cards.invent("Quiet Wake C94", "{2}{W}", "Enchantment", "Whenever a creature you control leaves the battlefield, you gain 1 life.")

    // CR 800.4a, 603.10a, 603.3a: the Ledger was Alice's just before, so its triggers are hers
    @Test
    fun whatTheLeaverControlledTriggersForThem() {
        for ((taken, gained) in listOf(true to 0, false to 3)) scenario(players = 3) {
            alice.battlefield(bear, ogre, "Runeclaw Cub C94".also { Cards.invent(it, "{G}", "Creature — Bear", "", "1/1") })
            carol.battlefield(ledger)
            alice.hand(seize)
            if (taken) { alice.castsWithoutCosts(seize, target = ledger); playOut() }
            concedes(alice)
            playOut()
            expect {
                carol.life shouldBe 20 + gained
                carol.battlefield has ledger
            }
        }
    }

    // CR 800.4a, 603.10a, 608.2h: the Bear left under Alice's control, not Carol's
    @Test
    fun whatTheLeaverTookBackLeftUnderTheirControl() {
        for (back in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(bear)
            carol.battlefield(wake)
            carol.hand(lure)
            alice.hand(rage)
            carol.castsWithoutCosts(lure, target = bear)
            playOut()
            if (back) { alice.castsWithoutCosts(rage, target = bear); playOut() }
            val id = card(bear)
            concedes(alice)
            playOut()
            expect { carol.life shouldBe if (back) 20 else 21 }
            assertEquals(if (back) alice.id else carol.id, Lki.find(state, id)?.controller)
        }
    }

    // ---- 9, 10. Attacks of earlier in the turn

    private val reaver = Cards.invent("Ember Reaver C94", "{2}{R}", "Creature — Ogre Warrior", "Whenever this creature attacks, each opponent loses 1 life.", "3/3")
    private val looter = Cards.invent("Harbor Looter C94", "{1}{U}", "Creature — Merfolk", "When this creature enters, if you attacked this turn, you gain 5 life.", "2/1")
    private val banner = Cards.invent("Warrior's Banner C94", "{1}{R}", "Artifact", "When this artifact enters, if you attacked with a Warrior this turn, you gain 7 life.")
    private val frog = Cards.invent("Sudden Frog C94", "{U}", "Instant", "Until end of turn, target creature loses all abilities and becomes a blue Frog with base power and toughness 1/1.")

    // CR 508.6, 608.2i, 806.2b: Alice attacked, whoever controls the attacker by now and whatever it is, though its attack trigger came between
    @Test
    fun anAttackerWithAnAttackTriggerAttackedAsItWas() = scenario(players = 3) {
        alice.battlefield(reaver)
        alice.hand(looter, banner)
        bob.hand(lure, frog, looter)
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(reaver), TargetRef.Player(carol.id)))))
        playOut()
        advanceTo(TurnStep.PostcombatMain)
        bob.castsWithoutCosts(frog, target = reaver)
        playOut()
        bob.castsWithoutCosts(lure, target = reaver)
        playOut()
        bob.castsWithoutCosts(looter)
        playOut()
        expect { bob.life shouldBe 19 }
        alice.castsWithoutCosts(looter)
        playOut()
        expect { alice.life shouldBe 25 }
        alice.castsWithoutCosts(banner)
        playOut()
        expect { alice.life shouldBe 32 }
    }

    private val sanctum = Cards.invent("Hushed Sanctum C94", "{2}{W}", "Enchantment", "Each opponent who attacked you or a planeswalker you control this turn can't cast spells.")
    private val keeper = Cards.invent("Vale Keeper C94", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "5")
    private val needle = Cards.invent("Gilding Word C94", "{2}", "Instant",
        "Target permanent becomes a Treasure artifact with \"{T}, Sacrifice this artifact: Add one mana of any color\" and loses all other card types and abilities.")

    // CR 802.3, 608.2i, 806.2b: the planeswalker attacked was one then, though it is a Treasure now or has left since as one
    @Test
    fun aPlaneswalkerWasAttackedThoughItIsNoneNow() {
        for (attacks in listOf(keeper, "carol")) for (gone in listOf(false, true)) scenario(players = 3) {
            turn(2, active = bob)
            libraries()
            alice.battlefield(sanctum)
            alice.battlefield(keeper, counters = listOf(CounterKind.Loyalty to 5))
            bob.battlefield(bear)
            bob.hand(needle, doom)
            lands(bob, "Swamp", 2)
            val shatter = Cards.invent("Shatter Trinket C94", "{1}{R}", "Instant", "Destroy target artifact.")
            bob.hand(shatter)
            advanceTo(TurnStep.DeclareAttackers)
            perform(Input.DeclareAttackers(bob.id, listOf(Attack(card(bear), if (attacks == keeper) TargetRef.Object(card(keeper)) else TargetRef.Player(carol.id)))))
            advanceTo(TurnStep.PostcombatMain)
            fun canCast() = Engine.options(state, bob.id).any { it is Input.Cast && it.card == card(doom) }
            assertEquals(attacks != keeper, canCast(), "before, $attacks")
            bob.castsWithoutCosts(needle, target = keeper)
            playOut()
            if (gone) { bob.castsWithoutCosts(shatter, target = keeper); playOut() }
            assertEquals(attacks != keeper, canCast(), "after, $attacks, gone $gone")
        }
    }
}
