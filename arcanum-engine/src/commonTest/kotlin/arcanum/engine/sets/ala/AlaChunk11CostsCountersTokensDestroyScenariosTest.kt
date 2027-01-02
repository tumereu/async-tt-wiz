package arcanum.engine.sets.ala

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.modes
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.bng.untapsForAlice
import arcanum.engine.sets.ecl.paySuggested
import arcanum.engine.sets.jou.tappedOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.ths.fightOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

/**
 * ALA chunk 11 in play: the invented names carry the oracle text of Etherium Sculptor, Hindering Light, Punish Ignorance, Elspeth, Knight-Errant,
 * Goblin Assault, Knight-Captain of Eos, Ooze Garden, Puppet Conjurer, Sharding Sphinx, Bant Charm, Esper Charm, Scourglass and Violent Ultimatum.
 */
class AlaChunk11CostsCountersTokensDestroyScenariosTest {
    private val apprentice = Cards.invent("Ethersmith Apprentice", "{1}{U}", "Artifact Creature — Vedalken Artificer", "Artifact spells you cast cost {1} less to cast.", "1/2")
    private val radiance = Cards.invent("Interposing Radiance", "{W}{U}", "Instant", """
        Counter target spell that targets you or a permanent you control.
        Draw a card.
    """)
    private val rebuke = Cards.invent("Rebuke the Unlearned", "{W}{U}{U}{B}", "Instant", "Counter target spell. Its controller loses 3 life and you gain 3 life.")
    private val elspeth = Cards.invent("Elspeth of the Bright Lance", "{2}{W}{W}", "Legendary Planeswalker — Elspeth", """
        [+1]: Create a 1/1 white Soldier creature token.
        [+1]: Target creature gets +3/+3 and gains flying until end of turn.
        [−8]: You get an emblem with "Artifacts, creatures, enchantments, and lands you control have indestructible."
    """, loyalty = "4")
    private val onslaught = Cards.invent("Warren Onslaught", "{2}{R}", "Enchantment", """
        At the beginning of your upkeep, create a 1/1 red Goblin creature token with haste.
        Goblin creatures attack each combat if able.
    """)
    private val marshal = Cards.invent("Knight-Marshal of Valeron", "{4}{W}", "Creature — Human Knight", """
        When this creature enters, create two 1/1 white Soldier creature tokens.
        {W}, Sacrifice a Soldier: Prevent all combat damage that would be dealt this turn.
    """, "2/2")
    private val terrarium = Cards.invent("Gelatinous Terrarium", "{1}{G}", "Enchantment",
        "{1}{G}, Sacrifice a non-Ooze creature: Create an X/X green Ooze creature token, where X is the sacrificed creature's power. Activate only as a sorcery.")
    private val artificer = Cards.invent("Marionette Artificer", "{1}{B}", "Artifact Creature — Human Wizard", """
        {U}, {T}: Create a 0/1 blue Homunculus artifact creature token.
        At the beginning of your upkeep, sacrifice a Homunculus.
    """, "1/2")
    private val sphinx = Cards.invent("Splintering Sphinx", "{4}{U}{U}", "Artifact Creature — Sphinx", """
        Flying
        Whenever an artifact creature you control deals combat damage to a player, you may create a 1/1 blue Thopter artifact creature token with flying.
    """, "4/4")
    private val brightgrove = Cards.invent("Brightgrove Charm", "{G}{W}{U}", "Instant", """
        Choose one —
        • Destroy target artifact.
        • Put target creature on the bottom of its owner's library.
        • Counter target instant spell.
    """)
    private val glasswork = Cards.invent("Glasswork Charm", "{W}{U}{B}", "Instant", """
        Choose one —
        • Destroy target enchantment.
        • Draw two cards.
        • Target player discards two cards.
    """)
    private val glass = Cards.invent("Doomsand Glass", "{3}{W}{W}", "Artifact",
        "{T}, Sacrifice this artifact: Destroy all permanents except for artifacts and lands. Activate only during your upkeep.")
    private val ultimatum = Cards.invent("Savage Ultimatum", "{B}{B}{R}{R}{R}{G}{G}", "Sorcery", "Destroy three target permanents.")

    private val bear = Cards.invent("Ala11 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Ala11 Ox", "{1}{W}", "Creature — Ox", "", "1/4")
    private val ogre = Cards.invent("Ala11 Ogre", "{2}{R}", "Creature — Ogre", "", "4/4")
    private val goblin = Cards.invent("Ala11 Goblin", "{R}", "Creature — Goblin", "", "1/1")
    private val drake = Cards.invent("Ala11 Drake", "{2}{U}", "Creature — Drake", "", "2/2")
    private val golem = Cards.invent("Ala11 Golem", "{2}{U}", "Artifact Creature — Golem", "", "2/2")
    private val ooze = Cards.invent("Ala11 Ooze", "{1}{G}", "Creature — Ooze", "", "2/2")
    private val mannikin = Cards.invent("Ala11 Mannikin", "{U}", "Creature — Homunculus", "", "1/1")
    private val stubborn = Cards.invent("Ala11 Stubborn Hydra", "{G}", "Creature — Hydra", "This spell can't be countered.", "3/3")
    private val trinket = Cards.invent("Ala11 Trinket", "{1}", "Artifact", "")
    private val rune = Cards.invent("Ala11 Rune", "{1}", "Enchantment", "")
    private val drum = Cards.invent("Ala11 Welcome Drum", "{1}", "Artifact", "Whenever a creature you control enters, you gain 1 life.")
    private val warden = Cards.invent("Ala11 Warden", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "3")
    private val hex = Cards.invent("Ala11 Hex", "{B}", "Instant", "Destroy target creature.")
    private val scorch = Cards.invent("Ala11 Scorch", "{R}", "Instant", "Ala11 Scorch deals 5 damage to any target.")
    private val flare = Cards.invent("Ala11 Flare", "{R}", "Instant", "Ala11 Flare deals 2 damage to any target.")
    private val gust = Cards.invent("Ala11 Gust", "{U}", "Instant", "Return target creature to its owner's hand.")
    private val wrath = Cards.invent("Ala11 Wrath", "{2}{W}{W}", "Sorcery", "Destroy all creatures.")

    private fun lands(name: String, count: Int) = Array(count) { name }

    private fun Scenario.libraries() = players.forEach { it.library("Plains", "Plains", "Plains", "Plains") }

    private fun Scenario.canActivate(name: String, player: ScenarioPlayer = alice) =
        Engine.options(state, player.id).any { it is Input.Activate && it.source == card(name) }

    /** The others pass until [player] has priority. */
    private fun Scenario.untilPriority(player: ScenarioPlayer) {
        while (state.priority.holder != player.id) passPriority()
    }

    /** [player] attacks with each creature the player beside it. */
    private fun Scenario.attacksEach(player: ScenarioPlayer, vararg attacks: Pair<String, ScenarioPlayer>) =
        perform(Input.DeclareAttackers(player.id, attacks.map { (attacker, defender) -> Attack(card(attacker), TargetRef.Player(defender.id)) }))

    // ---- Ethersmith Apprentice (Etherium Sculptor)

    // CR 118.7a, 601.2f: two of them take off {2}, never the coloured part, and only from artifact spells
    @Test
    fun twoApprenticesTakeTwoOffAnArtifactSpell() = scenario {
        alice.battlefield(apprentice, apprentice, *lands("Island", 4))
        alice.hand(golem, drake)
        alice.casts(golem)
        assertEquals(1, tappedOf(alice))
        playOut()
        alice.casts(drake)
        assertEquals(4, tappedOf(alice))
        playOut()
        expect { alice.hand.isEmpty() }
    }

    // ---- Interposing Radiance (Hindering Light)

    // CR 115.1: a spell aimed at you or at your permanent, whoever cast it; not one aimed at somebody else
    @Test
    fun theRadianceStopsWhatIsAimedAtYouOrYours() = scenario(players = 3) {
        alice.battlefield("Plains", "Island", bear)
        alice.hand(radiance)
        alice.library("Swamp")
        bob.hand(scorch, hex)
        carol.hand(flare)
        bob.castsWithoutCosts(scorch, target = "alice")
        bob.castsWithoutCosts(hex, target = bear)
        carol.castsWithoutCosts(flare, target = "bob")
        alice.casts(radiance)
        assertEquals(setOf(target(scorch), target(hex)), decision<Decision.Targets>().options.toSet())
        targets(hex)
        paySuggested()
        playOut()
        expect {
            alice.battlefield has bear
            alice.hand.names shouldBe listOf("Swamp")
            listOf(alice.life, bob.life) shouldBe listOf(15, 18)
        }
    }

    // CR 608.2b: with the Bear gone the spell targets no permanent of Alice's any more: an illegal target, so no card either
    @Test
    fun theRadianceFailsWhenThePermanentIsGone() = scenario {
        alice.battlefield("Plains", "Island", bear)
        alice.hand(radiance)
        alice.library("Swamp")
        bob.hand(hex, gust)
        bob.castsWithoutCosts(hex, target = bear)
        alice.casts(radiance, target = hex)
        bob.castsWithoutCosts(gust, target = bear)
        playOut()
        expect {
            stack.isEmpty()
            alice.hand.names shouldBe listOf(bear)
            alice.library.size shouldBe 1
        }
    }

    // ---- Rebuke the Unlearned (Punish Ignorance)

    // CR 101.2, 608.2h: the spell's controller loses the life whether or not the spell could be countered
    @Test
    fun theRebukeCostsLifeEvenWhenNothingIsCountered() {
        for (spell in listOf(bear, stubborn)) scenario(players = 3) {
            alice.battlefield("Plains", "Island", "Island", "Swamp")
            alice.hand(rebuke)
            carol.hand(spell)
            carol.castsWithoutCosts(spell)
            alice.casts(rebuke, target = spell)
            playOut()
            expect {
                listOf(alice.life, bob.life, carol.life) shouldBe listOf(23, 20, 17)
                carol.battlefield.names shouldBe if (spell == stubborn) listOf(stubborn) else emptyList()
                carol.graveyard.names shouldBe if (spell == stubborn) emptyList() else listOf(bear)
            }
        }
    }

    // ---- Elspeth of the Bright Lance (Elspeth, Knight-Errant)

    // CR 606.3: one loyalty ability a turn, though there are two +1s
    @Test
    fun elspethUsesOneOfHerTwoPlusOnes() = scenario {
        alice.battlefield(elspeth, counters = listOf(CounterKind.Loyalty to 4))
        alice.battlefield(bear)
        assertEquals(true, canActivate(elspeth))
        alice.activates(elspeth, ability = 1, target = bear)
        playOut()
        expect {
            listOf(bear.power, bear.toughness) shouldBe listOf(5, 5)
            bear hasKeyword Keyword.Flying.kind
            elspeth.counters(CounterKind.Loyalty) shouldBe 5
        }
        assertEquals(false, canActivate(elspeth))
    }

    // CR 114.4, 611.3a, 702.12b: the emblem outlasts Elspeth; your four kinds of permanents, those that come later too, and no planeswalker
    @Test
    fun elspethsEmblemKeepsYourPermanents() = scenario(players = 3) {
        alice.battlefield(elspeth, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield(warden, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield(bear, trinket, rune, "Plains")
        alice.hand(ogre, wrath)
        carol.battlefield(ox)
        alice.activates(elspeth, ability = 2)
        playOut()
        alice.castsWithoutCosts(ogre)
        playOut()
        alice.castsWithoutCosts(wrath)
        playOut()
        expect {
            alice.graveyard.names.toSet() shouldBe setOf(elspeth, wrath)
            alice.battlefield.names.toSet() shouldBe setOf(warden, bear, trinket, rune, "Plains", ogre)
            listOf(trinket, rune, "Plains", ogre).forEach { it hasKeyword Keyword.Indestructible.kind }
            warden lacksKeyword Keyword.Indestructible.kind
            carol.graveyard.names shouldBe listOf(ox)
        }
    }

    // ---- Warren Onslaught (Goblin Assault)

    // CR 508.1d: Bob's Goblin must attack, whichever player he chooses; his Bear needn't
    @Test
    fun everybodysGoblinsMustAttack() = scenario(players = 3) {
        alice.battlefield(onslaught)
        bob.battlefield(goblin, bear)
        libraries()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        assertFails { perform(Input.DeclareAttackers(bob.id, emptyList())) }
        assertFails { bob.attacks(bear, defender = "alice") }
        bob.attacks(goblin, defender = "carol")
        fightOut()
        expect { carol.life shouldBe 19 }
    }

    // CR 503.1a, 702.10b: the Goblin made in the upkeep has haste, so it must attack at once
    @Test
    fun theNewGoblinAttacksAtOnce() = scenario(players = 3) {
        alice.battlefield(onslaught, bear)
        libraries()
        untapsForAlice(players = 3)
        resolveAll()
        assertEquals(1, tokens("Goblin Token").size)
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        assertFails { perform(Input.DeclareAttackers(alice.id, emptyList())) }
        alice.attacks("Goblin Token", defender = "carol")
        fightOut()
        expect { carol.life shouldBe 19 }
    }

    // ---- Knight-Marshal of Valeron (Knight-Captain of Eos)

    // CR 615.1a, 510.2: combat damage to anybody is prevented, other damage isn't; the Knight itself is no Soldier to sacrifice
    @Test
    fun aSoldierStopsTheWholeCombat() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains")
        alice.hand(marshal)
        bob.battlefield(ogre, bear)
        bob.hand(scorch)
        libraries()
        alice.castsWithoutCosts(marshal)
        playOut()
        assertEquals(2, tokens("Soldier Token").size)
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        attacksEach(bob, ogre to alice, bear to carol)
        untilPriority(alice)
        alice.activates(marshal, choosing = listOf("Soldier Token"))
        assertEquals(1, tokens("Soldier Token").size)
        alice.activates(marshal, choosing = listOf("Soldier Token"))
        assertEquals(0, tokens("Soldier Token").size)
        assertEquals(false, canActivate(marshal))
        playOut()
        fightOut()
        bob.castsWithoutCosts(scorch, target = "alice")
        playOut()
        expect {
            alice.battlefield has marshal
            listOf(alice.life, carol.life) shouldBe listOf(15, 20)
        }
    }

    // ---- Gelatinous Terrarium (Ooze Garden)

    // CR 608.2h, 602.5d: the power it had on the battlefield, its counter included; an Ooze can't be sacrificed
    @Test
    fun theTerrariumTurnsPowerIntoAnOoze() = scenario {
        alice.battlefield(terrarium, "Forest", "Forest", ooze)
        alice.battlefield(ogre, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        assertEquals(true, canActivate(terrarium))
        alice.activates(terrarium, choosing = listOf(ogre))
        playOut()
        assertEquals(1, tokens("Ooze Token").size)
        expect {
            alice.graveyard.names shouldBe listOf(ogre)
            listOf("Ooze Token".power, "Ooze Token".toughness) shouldBe listOf(5, 5)
            "Ooze Token".colors shouldBe listOf(Color.Green)
        }
        assertEquals(false, canActivate(terrarium))
    }

    // CR 107.1b, 704.5f: a power below zero makes a 0/0 Ooze, which enters and dies
    @Test
    fun aNegativePowerMakesAnOozeThatDies() = scenario {
        alice.battlefield(terrarium, "Forest", "Forest", drum)
        alice.battlefield(ox, counters = listOf(CounterKind.PowerToughness(-1, -1) to 2))
        alice.activates(terrarium)
        playOut()
        assertEquals(0, tokens("Ooze Token").size)
        expect {
            alice.graveyard.names shouldBe listOf(ox)
            alice.life shouldBe 21
        }
    }

    // ---- Marionette Artificer (Puppet Conjurer)

    // CR 701.21a, 609.3: a Homunculus of yours, which you choose among several; another player's isn't yours to sacrifice; with none, nothing happens
    @Test
    fun theArtificerLosesAHomunculusEachUpkeep() {
        for (own in listOf(0, 1, 2)) scenario {
            alice.battlefield(artificer, "Island")
            if (own == 2) alice.battlefield(mannikin)
            bob.battlefield(if (own == 2) bear else mannikin)
            libraries()
            if (own > 0) {
                alice.activates(artificer)
                playOut()
                expect {
                    "Homunculus Token".types.toSet() shouldBe setOf<CardType>(CardType.Artifact, CardType.Creature)
                    "Homunculus Token".colors shouldBe listOf(Color.Blue)
                    listOf("Homunculus Token".power, "Homunculus Token".toughness) shouldBe listOf(0, 1)
                }
            }
            advanceTo(TurnStep.Upkeep, turn = 3)
            resolveAll()
            if (own == 2) alice.chooses(mannikin)
            assertNull(pending)
            assertEquals(if (own == 2) 1 else 0, tokens("Homunculus Token").size)
            expect {
                stack.isEmpty()
                alice.battlefield has artificer
                alice.graveyard.names shouldBe if (own == 2) listOf(mannikin) else emptyList()
                bob.battlefield has (if (own == 2) bear else mannikin)
            }
        }
    }

    // ---- Splintering Sphinx (Sharding Sphinx)

    // CR 603.2c, 510.2: each of your artifact creatures that hits a player triggers it, whichever player; the Bear doesn't
    @Test
    fun eachArtifactCreatureThatHitsMakesAThopter() {
        for (yes in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(sphinx, golem, bear)
            advanceTo(TurnStep.DeclareAttackers)
            attacksEach(alice, sphinx to bob, golem to carol, bear to carol)
            advanceTo(TurnStep.CombatDamage)
            playOut(may = yes)
            assertEquals(if (yes) 2 else 0, tokens("Thopter Token").size)
            expect { listOf(bob.life, carol.life) shouldBe listOf(16, 16) }
        }
    }

    // CR 109.5: not another player's artifact creature
    @Test
    fun anOpponentsGolemMakesNoThopter() = scenario {
        alice.battlefield(sphinx)
        bob.battlefield(golem)
        libraries()
        advanceTo(TurnStep.DeclareAttackers, turn = 2)
        bob.attacks(golem)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks()
        fightOut()
        assertEquals(0, tokens("Thopter Token").size)
        expect { alice.life shouldBe 18 }
    }

    // ---- Brightgrove Charm (Bant Charm)

    // CR 700.2a, 115.5: a mode needs a legal target; the Charm, an instant itself, is none for its own third mode
    @Test
    fun theCharmCountersOnlyAnotherInstant() {
        scenario {
            alice.battlefield("Forest", "Plains", "Island")
            alice.hand(brightgrove)
            bob.battlefield(ogre)
            bob.hand(bear)
            bob.castsWithoutCosts(bear)
            alice.casts(brightgrove)
            assertEquals(listOf(false, true, false), decision<Decision.Modes>().options.map { it.available })
        }
        scenario {
            alice.battlefield("Forest", "Plains", "Island", ogre)
            alice.hand(brightgrove)
            bob.hand(hex, drake)
            bob.castsWithoutCosts(drake)
            bob.castsWithoutCosts(hex, target = ogre)
            alice.casts(brightgrove, modes = listOf(2))
            assertEquals(listOf(target(hex)), decision<Decision.Targets>().options)
            targets(hex)
            paySuggested()
            playOut()
            expect {
                alice.battlefield has ogre
                bob.graveyard.names shouldBe listOf(hex)
                bob.battlefield.names shouldBe listOf(drake)
            }
        }
    }

    // CR 108.3, 400.3: the owner's library, whoever controls the creature
    @Test
    fun theCharmPutsACreatureUnderItsOwnersLibrary() = scenario(players = 3) {
        alice.battlefield("Forest", "Plains", "Island")
        alice.hand(brightgrove)
        alice.library("Mountain")
        bob.battlefield(ogre)
        bob.library("Swamp", "Mountain")
        effect(carol, Mechanic.ControlledBy(Players.You), on = listOf(ogre), duration = Duration.Indefinitely)
        alice.casts(brightgrove, modes = listOf(1), target = ogre)
        playOut()
        expect {
            bob.library.names shouldBe listOf("Swamp", "Mountain", ogre)
            carol.battlefield.isEmpty()
        }
    }

    // ---- Glasswork Charm (Esper Charm)

    // CR 700.2a, 701.9b: no enchantment, no first mode; the target player picks the two cards
    @Test
    fun theTargetPlayerChoosesWhatToDiscard() = scenario(players = 3) {
        alice.battlefield("Plains", "Island", "Swamp")
        alice.hand(glasswork)
        carol.hand(bear, ogre, trinket)
        alice.casts(glasswork)
        assertEquals(listOf(false, true, true), decision<Decision.Modes>().options.map { it.available })
        modes(2)
        targets("carol")
        paySuggested()
        resolveAll()
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(bear, trinket)
        playOut()
        expect {
            carol.hand.names shouldBe listOf(ogre)
            carol.graveyard.names.toSet() shouldBe setOf(bear, trinket)
        }
    }

    // ---- Doomsand Glass (Scourglass)

    // CR 602.5, 503.1: only in Alice's own upkeep; artifacts and lands stay, an artifact creature too
    @Test
    fun theGlassSparesArtifactsAndLands() = scenario(players = 3) {
        alice.battlefield(glass, bear, trinket, "Plains")
        bob.battlefield(golem, rune)
        carol.battlefield(warden, counters = listOf(CounterKind.Loyalty to 3))
        carol.battlefield(ox)
        libraries()
        assertEquals(false, canActivate(glass))
        advanceTo(TurnStep.Upkeep, turn = 2)
        untilPriority(alice)
        assertEquals(false, canActivate(glass))
        advanceTo(TurnStep.Upkeep, turn = 4)
        assertEquals(true, canActivate(glass))
        alice.activates(glass)
        playOut()
        expect {
            alice.battlefield.names.toSet() shouldBe setOf(trinket, "Plains")
            alice.graveyard.names.toSet() shouldBe setOf(glass, bear)
            bob.battlefield.names shouldBe listOf(golem)
            bob.graveyard.names shouldBe listOf(rune)
            carol.battlefield.isEmpty()
            carol.graveyard.names.toSet() shouldBe setOf(warden, ox)
        }
    }

    // ---- Savage Ultimatum (Violent Ultimatum)

    // CR 601.2c, 115.3, 608.2b: exactly three different permanents, anybody's; those still there are destroyed when one has left
    @Test
    fun theUltimatumDestroysThreePermanents() = scenario(players = 3) {
        alice.battlefield(*lands("Swamp", 2), *lands("Mountain", 3), *lands("Forest", 2), trinket)
        alice.hand(ultimatum)
        bob.battlefield(ogre, "Island")
        bob.hand(gust)
        carol.battlefield(rune)
        alice.casts(ultimatum)
        decision<Decision.Targets>().let { assertEquals(listOf(3, 3), listOf(it.min, it.max)) }
        assertFails { targets(ogre, rune) }
        assertFails { answer(Answer.Targets(listOf(target(ogre), target(ogre), target(rune)))) }
        targets(ogre, rune, trinket)
        paySuggested()
        alice.passes()
        bob.casts(gust, target = ogre)
        playOut()
        expect {
            bob.hand.names shouldBe listOf(ogre)
            carol.graveyard.names shouldBe listOf(rune)
            alice.graveyard.names.toSet() shouldBe setOf(ultimatum, trinket)
        }
    }
}
