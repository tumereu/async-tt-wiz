package arcanum.engine.sets.m15

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ogw.activatable
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith

/** M15 chunk 04a, played: tokens with islandwalk, two groups destroyed at once, additional loyalty activations, an emblem of the attacked player, copies
 * of artifacts' abilities, every land an Island, a life total set to the starting one, discarded cards, damage prevented by colour, attackers put on
 * the top or bottom of their owners' libraries. The cards are invented, with the real cards' oracle text. */
class M15Chunk04aUnreadCardsScenariosTest {
    private val prowler = Cards.invent("Inkdeep Prowler", "{2}{U}", "Creature — Squid Horror", """
        Whenever you draw a card, put a +1/+1 counter on this creature.
        When this creature dies, create X 1/1 blue Squid creature tokens with islandwalk, where X is the number of +1/+1 counters on this creature. (They can't be blocked as long as defending player controls an Island.)
    """.trimIndent(), "1/1")
    private val bulwark = Cards.invent("Reefguard Bulwark", "{2}{U}", "Creature — Wall", """
        Defender (This creature can't attack.)
        When this creature enters, create a 1/1 blue Squid creature token with islandwalk. (It can't be blocked as long as defending player controls an Island.)
    """.trimIndent(), "1/3")
    private val wake = Cards.invent("Wake of the Huntmaster", "{7}{B}{B}", "Sorcery",
        "Destroy all creatures you don't control and all planeswalkers you don't control.")
    private val links = Cards.invent("The Veilbound Links", "{4}", "Legendary Artifact", """
        At the beginning of your end step, if you didn't activate a loyalty ability of a planeswalker this turn, you lose 2 life.
        {4}, {T}: For each planeswalker you control, you may activate one of its loyalty abilities once this turn as though none of its loyalty abilities have been activated this turn.
    """.trimIndent())
    private val corvek = Cards.invent("Corvek, Wild Tyrant", "{5}{B}{G}", "Legendary Planeswalker — Garruk", """
        [+1]: Destroy another target planeswalker.
        [+1]: Create a 3/3 black Beast creature token with deathtouch.
        [−3]: Destroy target creature. You gain life equal to its toughness.
        [−8]: Target opponent gets an emblem with "Whenever a creature attacks you, it gets +5/+5 and gains trample until end of turn."
    """.trimIndent(), loyalty = "5")
    private val orrum = Cards.invent("Orrum, Forge Elder", "{2}{R}{R}", "Legendary Creature — Ogre Spirit",
        "Whenever you activate an ability of an artifact, if it isn't a mana ability, you may pay {R}. If you do, copy that ability. You may choose new targets for the copy.", "4/3")
    private val titan = Cards.invent("Drowned World Titan", "{5}{U}{U}{U}", "Creature — Leviathan", """
        Islandwalk (This creature can't be blocked as long as defending player controls an Island.)
        All lands are Islands in addition to their other types.
        Creatures without flying or islandwalk can't attack.
    """.trimIndent(), "8/8")
    private val archseraph = Cards.invent("Unbowed Archseraph", "{5}{W}{W}", "Creature — Angel", """
        Flying
        When this creature enters, if your life total is less than your starting life total, it becomes equal to your starting life total.
    """.trimIndent(), "4/4")
    private val squander = Cards.invent("Squander Nothing", "{1}{B}", "Enchantment", """
        Whenever an opponent discards a creature card, create a 2/2 black Zombie creature token.
        Whenever an opponent discards a land card, add {B}{B}.
        Whenever an opponent discards a noncreature, nonland card, draw a card.
    """.trimIndent())
    private val serah = Cards.invent("Serah, Warden Angel", "{2}{W}{W}{W}", "Legendary Creature — Angel", """
        Flying, vigilance
        {1}{W}: Prevent all damage that would be dealt to another target creature this turn by sources of the color of your choice.
        {5}{W}{W}: Prevent all damage that would be dealt to target player or planeswalker this turn by sources of the color of your choice.
    """.trimIndent(), "5/4")
    private val trap = Cards.invent("Thicket Stalkers' Trap", "{2}{G}", "Instant", "Prevent all combat damage that would be dealt by nongreen creatures this turn.")
    private val spouts = Cards.invent("Skyward Waterspouts", "{3}{U}{U}", "Instant",
        "For each attacking creature, its owner puts it on their choice of the top or bottom of their library.")

    // what they are played with
    private val slay = Cards.invent("Brinecut Verdict", "{B}", "Instant", "Destroy target creature.")
    private val singe = Cards.invent("Cinderpalm Singe", "{R}", "Instant", "Cinderpalm Singe deals 2 damage to any target.")
    private val sting = Cards.invent("Nettlepatch Sting", "{G}", "Instant", "Nettlepatch Sting deals 2 damage to any target.")
    private val mend = Cards.invent("Quiet Bandaging", "{W}", "Instant", "You gain 15 life.")
    private val refit = Cards.invent("Hasty Refitting", "{0}", "Instant", "Untap target artifact.")
    private val purge = Cards.invent("Emptied Satchels", "{0}", "Sorcery", "Each player discards their hand.")
    /** "Put all creatures on the bottom of their owners' libraries." */
    private val burial = Cards.define("Solemn Interment", CardDefinition(Layout.Normal, listOf(FaceDefinition("Solemn Interment",
        ManaCost.parse("{0}"), types = listOf(CardType.Sorcery), abilities = listOf(Ability.Spell(Instructions(steps = listOf(Step.Do(Effect.Move(
            Objects.Each(ObjectFilter.Type(CardType.Creature)), Destination(Zone.Library, libraryPosition = -1)))))))))))
    private val rod = Cards.invent("Sparkcoil Baton", "{1}", "Artifact", "Sacrifice this artifact: It deals 1 damage to any target.")
    private val prism = Cards.invent("Dull Gray Prism", "{1}", "Artifact", "{T}: Add {C}.")
    private val sage = Cards.invent("Ellith, Calm Voice", "{2}{W}", "Legendary Planeswalker — Ellith", "[+1]: You gain 1 life.\n[−3]: You gain 3 life.", loyalty = "3")
    private val scholar = Cards.invent("Odrun, Late Guest", "{0}", "Legendary Planeswalker — Odrun", "[+1]: You gain 1 life.", loyalty = "3")
    private val savant = Cards.invent("Pell of the Far Shore", "{2}{W}", "Legendary Planeswalker — Pell", "[+1]: You gain 1 life.", loyalty = "3")
    private val listener = Cards.invent("Dawnhymn Listener", "{W}", "Creature — Human Cleric", "Whenever you gain life, put a +1/+1 counter on this creature.", "1/1")
    private val stag = Cards.invent("Mossflank Stag", "{G}", "Creature — Elk", pt = "2/2")
    private val brute = Cards.invent("Ashen Ridge Brute", "{R}", "Creature — Ogre", pt = "3/3")
    private val drone = Cards.invent("Blank-Eyed Drone", "{4}", "Creature — Eldrazi", pt = "4/4")
    private val guard = Cards.invent("Unmoving Gate Guard", "{W}", "Creature — Soldier", "Indestructible", "1/4")
    private val lurker = Cards.invent("Fenmire Footpad", "{B}", "Creature — Rogue", "Swampwalk", "1/1")
    private val swimmer = Cards.invent("Tidal Shallows Swimmer", "{U}", "Creature — Merfolk", "Islandwalk", "1/1")
    private val gull = Cards.invent("Saltwind Petrel", "{W}", "Creature — Bird", "Flying", "1/1")
    private val husk = Cards.invent("Rustjoint Husk", "{2}", "Artifact Creature — Golem", pt = "2/1")

    private fun ScenarioPlayer.lands(name: String, count: Int) = battlefield(*Array(count) { name })
    private fun ScenarioPlayer.walker(name: String, loyalty: Int = 3) = battlefield(name, counters = listOf(CounterKind.Loyalty to loyalty))
    private fun Scenario.libraries(cards: Int = 6) = listOf(alice, bob, carol).forEach { it.library(*Array(cards) { "Plains" }) }
    private fun Scenario.damageOn(name: String): Int = state.obj(card(name))?.damage ?: 0

    // CR 608.2h: as many Squids as it had +1/+1 counters as it last existed; none without any
    @Test
    fun theProwlerLeavesASquidForEachCounter() {
        for (count in listOf(3, 0)) scenario {
            alice.battlefield(prowler, counters = if (count == 0) emptyList() else listOf(CounterKind.PowerToughness(1, 1) to count))
            alice.lands("Swamp", 1)
            alice.hand(slay)
            // a 1/1 with no counter stays alive until the spell resolves
            alice.casts(slay, target = prowler)
            playOut()
            expect {
                alice.graveyard has prowler
                tokens("Squid Token").size shouldBe count
            }
        }
    }

    // CR 702.14c: the token can't be blocked by the player who controls an Island; the one without it may block
    @Test
    fun theBulwarksSquidWalksOverIslands() {
        for (defender in listOf("bob", "carol")) scenario(players = 3) {
            alice.lands("Island", 3)
            alice.hand(bulwark)
            bob.battlefield("Island", stag)
            carol.battlefield("Forest", brute)
            libraries()
            alice.casts(bulwark)
            playOut()
            advanceTo(TurnStep.DeclareAttackers, turn = 4)
            alice.attacks("Squid Token", defender = defender)
            expect { "Squid Token" hasKeyword Keyword.Landwalk.Kind }
            if (defender == "bob") {
                assertFails { advanceTo(TurnStep.DeclareBlockers); bob.blocks(stag to "Squid Token") }
            } else {
                advanceTo(TurnStep.DeclareBlockers)
                carol.blocks(brute to "Squid Token")
                advanceTo(TurnStep.EndOfCombat)
                expect { carol.life shouldBe 20; tokens("Squid Token").size shouldBe 0 }
            }
        }
    }

    // CR 608.2f, 701.8a, 702.12b, 3 players: everyone else's creatures and planeswalkers, but no indestructible one
    @Test
    fun theWakeSparesOnlyYours() = scenario(players = 3) {
        alice.battlefield(stag, "Swamp")
        alice.walker(sage)
        bob.battlefield(brute, guard, prism)
        bob.walker(scholar)
        carol.battlefield(drone, "Forest")
        alice.hand(wake)
        alice.castsWithoutCosts(wake)
        playOut()
        expect {
            alice.battlefield.names.toSet() shouldBe setOf(stag, "Swamp", sage)
            bob.battlefield.names.toSet() shouldBe setOf(guard, prism)
            carol.battlefield.names shouldBe listOf("Forest")
        }
    }

    private fun Scenario.gains(walker: String) { alice.activates(walker); resolveAll() }
    private fun Scenario.usesTheLinks() { alice.activates(links); playOut() }

    // CR 606.3: one more activation than there would be, for each time the ability resolves; also of a planeswalker cast later (CR 611.2c)
    @Test
    fun eachUseOfTheLinksAddsAnActivation() = scenario {
        alice.battlefield(links)
        alice.lands("Plains", 8)
        alice.walker(sage)
        alice.hand(refit, scholar)
        gains(sage)
        assertEquals(0, activatable().count { it == sage })
        usesTheLinks()
        gains(sage)
        assertEquals(0, activatable().count { it == sage })
        alice.casts(refit, target = links)
        playOut()
        usesTheLinks()
        gains(sage)
        alice.casts(scholar)
        playOut()
        repeat(3) { gains(scholar) }
        expect {
            alice.life shouldBe 26
            sage.counters(CounterKind.Loyalty) shouldBe 6
            scholar.counters(CounterKind.Loyalty) shouldBe 6
        }
        assertEquals(0, activatable().count { it == sage || it == scholar })
    }

    // CR 606.3: added to "twice each turn rather than only once"; still only as a sorcery, and only for its controller's planeswalkers
    @Test
    fun theLinksAddToTwiceATurn() = scenario {
        alice.battlefield(links)
        alice.lands("Plains", 4)
        alice.walker(sage)
        effect(alice, Mechanic.LoyaltyActivationsPerTurn(2), on = listOf(sage))
        usesTheLinks()
        repeat(3) { gains(sage) }
        expect { alice.life shouldBe 23 }
        assertEquals(0, activatable().count { it == sage })
    }

    // CR 603.4: no activation this turn costs 2 life; one does not, even of a planeswalker that is gone, nor an opponent's not having any
    @Test
    fun theLinksPunishAnIdleTurn() {
        for (ability in listOf(null, 0, 1)) scenario(players = 3) {
            alice.battlefield(links)
            alice.walker(sage)
            bob.walker(scholar)
            if (ability != null) { alice.activates(sage, ability = ability); resolveAll() }
            advanceTo(TurnStep.End)
            playOut()
            expect { alice.life shouldBe when (ability) { null -> 18; 0 -> 21; else -> 23 } }
        }
    }

    // CR 114.2, 508.3a, 3 players: whoever's creature attacks the emblem's owner gets the bonus; not one attacking their planeswalker or another player
    @Test
    fun corveksEmblemMarksTheAttackedPlayer() = scenario(players = 3) {
        turn(number = 3, active = carol)
        alice.walker(corvek, 8)
        bob.walker(scholar)
        carol.battlefield(stag, brute, drone)
        alice.activatesWithoutCosts(corvek, ability = 3, target = "bob")
        playOut()
        advanceTo(TurnStep.DeclareAttackers)
        perform(Input.DeclareAttackers(carol.id, listOf(
            Attack(card(stag), TargetRef.Player(bob.id)),
            Attack(card(brute), TargetRef.Object(card(scholar))),
            Attack(card(drone), TargetRef.Player(alice.id)))))
        playOut()
        expect {
            stag.power shouldBe 7
            stag.toughness shouldBe 7
            stag hasKeyword Keyword.Trample
            brute.power shouldBe 3
            drone.power shouldBe 4
        }
    }

    // CR 115.3: another planeswalker, anyone's, never Corvek
    @Test
    fun corvekDestroysAnotherPlaneswalker() = scenario {
        alice.walker(corvek, 5)
        alice.walker(sage)
        bob.walker(scholar)
        alice.activates(corvek, ability = 0)
        assertEquals(setOf(target(sage), target(scholar)), decision<Decision.Targets>().options.toSet())
        playOut(scholar)
        expect { bob.graveyard has scholar; alice.battlefield has sage; alice.battlefield has corvek }
    }

    // CR 707.10, 707.10c, 118.12, 3 players: the ability of the artifact sacrificed for it is copied, with a new target
    @Test
    fun orrumCopiesAnArtifactsAbility() {
        for (paying in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(orrum, rod, "Mountain")
            alice.activates(rod, target = "bob")
            playOut("carol", may = paying)
            expect {
                bob.life shouldBe 19
                carol.life shouldBe if (paying) 19 else 20
            }
        }
    }

    // CR 605.1a: a mana ability doesn't trigger it; neither does another player's artifact
    @Test
    fun orrumIgnoresManaAbilitiesAndOthersArtifacts() = scenario {
        alice.battlefield(orrum, prism, "Mountain")
        bob.battlefield(rod)
        alice.activates(prism)
        assertEquals(null, pending)
        expect { stack.isEmpty() }
        alice.passes()
        bob.activates(rod, target = "alice")
        playOut()
        expect { alice.life shouldBe 19; "Mountain".tapped shouldBe false }
    }

    // CR 305.6, 305.7: every land is an Island too, keeping what it was, for every player
    @Test
    fun theTitanFloodsEveryLand() = scenario {
        alice.battlefield(titan, "Forest")
        bob.battlefield("Swamp", stag)
        alice.hand(swimmer)
        alice.casts(swimmer, paying = listOf("Forest:U"))
        playOut()
        expect {
            alice.battlefield has swimmer
            "Forest".subtypes.toSet() shouldBe setOf(Subtype("Forest"), Subtype("Island"))
            "Swamp".subtypes.toSet() shouldBe setOf(Subtype("Swamp"), Subtype("Island"))
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(titan)
        assertFails { advanceTo(TurnStep.DeclareBlockers); bob.blocks(stag to titan) }
    }

    // CR 508.1c, 702.14a, 3 players: flying or islandwalk; another landwalk isn't islandwalk
    @Test
    fun theTitanHoldsBackCreaturesThatCantCrossTheSea() {
        for (attacker in listOf(stag, lurker, swimmer, gull)) scenario(players = 3) {
            turn(number = 2, active = bob)
            alice.battlefield(titan)
            bob.battlefield(stag, lurker, swimmer, gull)
            advanceTo(TurnStep.DeclareAttackers)
            if (attacker == swimmer || attacker == gull) {
                bob.attacks(attacker, defender = "carol")
                advanceTo(TurnStep.EndOfCombat)
                expect { carol.life shouldBe 19 }
            } else assertFailsWith<IllegalArgumentException> { bob.attacks(attacker, defender = "carol") }
        }
    }

    // CR 119.5, 103.4: the difference is gained as one gain of life
    @Test
    fun theArchseraphRestoresTheStartingLifeTotal() = scenario {
        alice.battlefield(listener)
        alice.life = 7
        alice.hand(archseraph)
        alice.castsWithoutCosts(archseraph)
        playOut()
        expect { alice.life shouldBe 20; listener.counters(CounterKind.PowerToughness(1, 1)) shouldBe 1 }
    }

    // CR 603.4: nothing at the starting life total or more, as it enters or as the ability would resolve
    @Test
    fun theArchseraphDoesNothingForAHealthyPlayer() = scenario {
        alice.battlefield("Plains")
        alice.life = 7
        alice.hand(archseraph, mend)
        alice.castsWithoutCosts(archseraph)
        resolve()
        assertEquals(1, state.stack.size)
        alice.casts(mend)
        playOut()
        expect { alice.life shouldBe 22 }
    }

    // CR 603.2c, 701.9a, 3 players: each opponent's discarded card for itself, an artifact creature card once; your own cards nothing
    @Test
    fun squanderNothingProfitsFromEachDiscardedCard() = scenario(players = 3) {
        alice.battlefield(squander)
        alice.hand(purge, stag, "Forest")
        alice.library("Island", "Plains", "Plains")
        bob.hand(brute, "Swamp", singe)
        carol.hand(husk)
        alice.casts(purge)
        playOut()
        expect {
            tokens("Zombie Token").size shouldBe 2
            alice.pool.size shouldBe 2
            alice.hand.names shouldBe listOf("Island")
        }
    }

    private fun Scenario.shields(ability: Int, target: String, color: Color) {
        alice.activatesWithoutCosts(serah, ability = ability, target = target)
        while (pending == null) allPass()
        decision<Decision.ChooseColor>()
        answer(Answer.ColorChoice(color))
        playOut()
    }

    // CR 609.7b, 615.1a: every damage of red sources to that creature this turn, and no other source's
    @Test
    fun serahShieldsACreatureFromOneColor() = scenario {
        alice.battlefield(serah, drone, "Mountain", "Mountain", "Forest")
        alice.hand(singe, singe, sting)
        shields(0, drone, Color.Red)
        repeat(2) { alice.casts(singe, target = drone, paying = listOf(if (it == 0) "Mountain" else "Mountain#1")); playOut() }
        assertEquals(0, damageOn(drone))
        alice.casts(sting, target = drone)
        playOut()
        assertEquals(2, damageOn(drone))
    }

    // CR 115.3: not Serah herself
    @Test
    fun serahShieldsAnother() = scenario {
        alice.battlefield(serah, drone, "Plains", "Plains")
        bob.battlefield(stag)
        alice.activates(serah, ability = 0)
        assertEquals(setOf(target(drone), target(stag)), decision<Decision.Targets>().options.toSet())
    }

    // CR 115.1, 615.1a: only what was targeted, the player or the planeswalker, not what belongs to it or whom it belongs to
    @Test
    fun serahShieldsAPlayerOrAPlaneswalker() {
        for (shielded in listOf("alice", sage)) scenario {
            alice.battlefield(serah, drone, "Mountain", "Mountain", "Mountain")
            alice.walker(sage)
            alice.hand(singe, singe, singe)
            shields(1, shielded, Color.Red)
            listOf("alice", sage, drone).forEachIndexed { i, hit ->
                alice.casts(singe, target = hit, paying = listOf(if (i == 0) "Mountain" else "Mountain#$i"))
                playOut()
            }
            expect {
                alice.life shouldBe if (shielded == "alice") 20 else 18
                sage.counters(CounterKind.Loyalty) shouldBe if (shielded == sage) 3 else 1
            }
            assertEquals(2, damageOn(drone))
        }
    }

    // CR 615.1a, 105.2c, 611.2c: a red and a colorless creature's combat damage, also that of a blocker; not a green one's, nor other damage
    @Test
    fun theTrapLeavesOnlyGreenDamage() = scenario {
        alice.battlefield(stag, brute, drone, "Mountain")
        bob.battlefield(gull)
        alice.hand(trap, singe)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(stag, brute, drone)
        alice.castsWithoutCosts(trap)
        resolveAll()
        alice.casts(singe, target = "bob")
        playOut()
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(gull to brute)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 16; bob.battlefield has gull }
        assertEquals(0, damageOn(brute))
    }

    // CR 101.4, 401.4, 608.2f, 3 players: Bob, whose turn it is, decides for his attackers, then Carol for hers that Bob controls; the one at home stays
    @Test
    fun theSpoutsAskEachOwner() = scenario(players = 3) {
        turn(number = 2, active = bob)
        carol.battlefield(drone)
        bob.battlefield(stag, brute, husk, guard)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(drone), duration = Duration.Indefinitely)
        effect(bob, Mechanic.GainAbilities(listOf(Keyword.Haste)), on = listOf(drone))
        alice.hand(spouts)
        libraries(2)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(stag, brute, husk, drone, defender = "alice")
        alice.castsWithoutCosts(spouts)
        while (pending == null) allPass()
        val first = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, first.player)
        assertEquals(setOf(card(stag), card(brute), card(husk)), first.options.toSet())
        bob.chooses(stag, brute)
        val second = decision<Decision.ChooseObjects>()
        assertEquals(carol.id, second.player)
        assertEquals(listOf(card(drone)), second.options)
        carol.chooses()
        assertEquals(bob.id, decision<Decision.ChooseObjects>().player)
        bob.chooses(brute, stag)
        playOut()
        expect {
            bob.library.names shouldBe listOf(brute, stag, "Plains", "Plains", husk)
            carol.library.names shouldBe listOf("Plains", "Plains", drone)
            bob.battlefield has guard
        }
    }

    // CR 608.2d: with no attacker nothing is asked, and creatures at home stay
    @Test
    fun theSpoutsAskNobodyWithoutAttackers() = scenario(players = 3) {
        alice.battlefield(stag)
        bob.battlefield(brute)
        alice.hand(spouts)
        libraries(1)
        alice.castsWithoutCosts(spouts)
        playOut()
        expect { alice.graveyard has spouts; alice.battlefield has stag; bob.battlefield has brute }
    }

    // CR 101.4, 401.4: several owners arranging what goes to one place of their libraries do it in turn order, whoever's creatures come first
    @Test
    fun ownersArrangeTheirCardsInTurnOrder() = scenario(players = 3) {
        turn(number = 2, active = bob)
        alice.battlefield(stag, brute)
        carol.battlefield(gull, husk)
        bob.battlefield(drone, guard)
        bob.hand(burial)
        libraries(4)
        bob.casts(burial)
        while (pending == null) allPass()
        val asked = mutableListOf<arcanum.engine.state.PlayerId>()
        while (pending != null) {
            val open = decision<Decision.ChooseObjects>()
            asked += open.player
            answer(Answer.Objects(open.options))
        }
        assertEquals(listOf(bob.id, carol.id, alice.id), asked)
    }
}
