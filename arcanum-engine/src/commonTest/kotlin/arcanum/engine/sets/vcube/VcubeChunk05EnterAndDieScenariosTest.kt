package arcanum.engine.sets.vcube

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.hits
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** VCUBE chunk 05: creatures that enter and die. */
class VcubeChunk05EnterAndDieScenariosTest {
    private val cairngoyf = Cards.invent("Cairngoyf", "{2}{B}", "Creature — Lhurgoyf", """
        Deathtouch, lifelink
        Cairngoyf's power is equal to the number of card types among cards in all graveyards and its toughness is equal to that number plus 1.
        Whenever this creature deals combat damage to a player, you may mill that many cards. If you do, you may put a creature card from among them into your hand.
    """, "*/1+*")
    private val cindergoyf = Cards.invent("Cindergoyf", "{3}{R}", "Creature — Lhurgoyf", """
        Cindergoyf's power is equal to the number of card types among cards in all graveyards and its toughness is equal to that number plus 1.
        Whenever this creature or another Lhurgoyf creature you control enters, that creature deals damage equal to its power to any target.
    """, "*/1+*")
    private val reaper = Cards.invent("Reaper of Sorrow", "{3}{B}{B}", "Creature — Spirit", """
        Menace
        When this creature enters, other creatures get -2/-2 until end of turn.
        {1}{B}, Discard this card: Target creature gets -2/-2 until end of turn.
    """, "5/4")
    private val zealot = Cards.invent("Rebirth Zealot", "{4}{B}{B}", "Creature — Human Cleric", """
        Lifelink
        When this creature enters, return up to one target creature card from your graveyard to the battlefield with a lifelink counter on it.
        Miracle {1}{B} (You may cast this card for its miracle cost when you draw it if it's the first card you drew this turn.)
    """, "4/4")
    private val tyrant = Cards.invent("Cryptborn Tyrant", "{5}{G}{G}", "Creature — Dinosaur", """
        Trample
        Whenever this creature or another creature you control with power 4 or greater enters, you gain 3 life and draw a card.
        When this creature dies, if it's not a token, create a token that's a copy of it, except it's an artifact in addition to its other types.
    """, "6/6")
    private val primus = Cards.invent("Thornwood Primus", "{5}{G}{G}{G}", "Creature — Treefolk Shaman", """
        Trample
        When this creature enters, destroy target noncreature permanent.
        Persist (When this creature dies, if it had no -1/-1 counters on it, return it to the battlefield under its owner's control with a -1/-1 counter on it.)
    """, "6/6")
    private val halvard = Cards.invent("Halvard, Founder of Avenholt", "{5}{G}{W}", "Legendary Creature — Human Soldier", """
        When Halvard enters, reveal the top seven cards of your library. Put any number of creature and/or land cards from among them into your hand and the rest on the bottom of your library in a random order.
        When Halvard dies, create seven 1/1 white Soldier creature tokens.
    """, "7/7")
    private val doomclaw = Cards.invent("Alpha Doomclaw", "{4}{B}{G}", "Creature — Lizard Mutant", """
        Menace, trample
        When this creature enters or becomes monstrous, destroy target permanent.
        {5}{B}{G}: Monstrosity 4. (If this creature isn't monstrous, put four +1/+1 counters on it and it becomes monstrous.)
    """, "6/6")
    private val ulthrak = Cards.invent("Ulthrak, the Eons Shorn", "{15}", "Legendary Creature — Eldrazi", """
        This spell can't be countered.
        When you cast this spell, take an extra turn after this one.
        Flying, protection from spells that are one or more colors, annihilator 6
        When Ulthrak is put into a graveyard from anywhere, its owner shuffles their graveyard into their library.
    """, "15/15")
    private val colossus = Cards.invent("Gloomsteel Colossus", "{12}", "Artifact Creature — Phyrexian Golem", """
        Trample, infect, indestructible
        If Gloomsteel Colossus would be put into a graveyard from anywhere, reveal Gloomsteel Colossus and shuffle it into its owner's library instead.
    """, "11/11")
    private val scalelord = Cards.invent("Sentinel Scalelord", "{4}{W}", "Creature — Dragon", """
        Backup 1 (When this creature enters, put a +1/+1 counter on target creature. If that's another creature, it gains the following abilities until end of turn.)
        Flying
        Whenever this creature attacks, return target nonland permanent card with mana value X or less from your graveyard to the battlefield, where X is this creature's power.
    """, "3/4")
    private val mother = Cards.invent("Mother of Sigils", "{W}", "Creature — Human Cleric",
        "{T}: Target creature you control gains protection from the color of your choice until end of turn.", "1/1")
    private val flutterwisp = Cards.invent("Flutterwisp", "{1}{W}{W}", "Creature — Elemental", """
        Flying
        When this creature enters, exile another target permanent. Return that card to the battlefield under its owner's control at the beginning of the next end step.
    """, "3/1")
    private val kitten = Cards.invent("Blinkstep Kitten", "{3}{U}", "Creature — Cat Beast",
        "Avoidance — Whenever you cast a noncreature spell, exile up to one target nonland permanent you control, then return that card to the battlefield under its owner's control.", "2/2")

    private val bear = Cards.invent("Vcube Grave Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Vcube Grave Ogre", "{3}{R}", "Creature — Ogre", "", "4/4")
    private val lodestone = Cards.invent("Vcube Grave Lodestone", "{3}", "Artifact")
    private val monument = Cards.invent("Vcube Grave Monument", "{4}", "Artifact")
    private val relic = Cards.invent("Vcube Grave Relic", "{1}", "Artifact")
    private val clone = Cards.invent("Vcube Grave Mimic", "{2}{U}", "Creature — Shapeshifter",
        "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val hero = Cards.invent("Vcube Grave Hero", "{1}{W}", "Legendary Creature — Human", "", "3/3")
    private val mourner = Cards.invent("Vcube Grave Mourner", "{2}{B}", "Creature — Zombie",
        "Whenever another legendary creature you control dies, create a token that's a copy of that creature, except it's not legendary and it's a 2/2 black Zombie in addition to its other colors and types.", "2/2")
    private val slay = Cards.invent("Vcube Grave Slay", "{B}", "Instant", "Destroy target creature.")
    private val edict = Cards.invent("Vcube Grave Edict", "{B}", "Sorcery", "Target player sacrifices a creature.")
    private val erosion = Cards.invent("Vcube Grave Erosion", "{U}", "Sorcery", "Target player mills two cards.")
    private val burden = Cards.invent("Vcube Grave Burden", "{B}", "Sorcery", "Target player discards two cards.")
    private val theft = Cards.invent("Vcube Grave Theft", "{U}", "Sorcery", "Gain control of target creature.")
    private val spark = Cards.invent("Vcube Grave Spark", "{R}", "Instant", "Vcube Grave Spark deals 2 damage to target creature.")
    private val prism = Cards.invent("Vcube Grave Prism", "{2}", "Instant", "Vcube Grave Prism deals 2 damage to target creature.")
    private val inferno = Cards.invent("Vcube Grave Inferno", "{R}", "Sorcery", "Vcube Grave Inferno deals 3 damage to each creature.")
    private val pinger = Cards.invent("Vcube Grave Pinger", "{1}{R}", "Creature — Goblin", "{T}: This creature deals 1 damage to any target.", "1/1")
    private val herald = Cards.invent("Vcube Grave Herald", "{1}{R}", "Creature — Goblin", "When you cast this spell, it deals 1 damage to any target.", "1/1")
    private val chains = Cards.invent("Vcube Grave Chains", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val scout = Cards.invent("Vcube Grave Scout", "{2}{R}", "Creature — Bird", "Flying\nReach", "2/2")
    private val wrap = Cards.invent("Vcube Grave Wrap", "{W}", "Instant", "Exile target card from a graveyard.")
    private val denial = Cards.invent("Vcube Grave Denial", "{U}", "Instant", "Counter target spell.")
    private val insight = Cards.invent("Vcube Grave Insight", "{U}", "Instant", "Draw a card.")
    private val wither = Cards.invent("Vcube Grave Wither", "{B}", "Instant", "Target creature gets -2/-0 until end of turn.")
    private val whisper = Cards.invent("Vcube Grave Whisper", "{0}", "Instant", "You gain 1 life.")

    private fun Scenario.namesIn(zone: Zone, player: ScenarioPlayer) = state.zone(zone, player.id).map { state.obj(it)!!.definition.faces.first().name }.sorted()

    // CR 604.3, 701.17a: as many as the damage dealt; 701.17c: only the cards milled this way
    @Test
    fun cairngoyfMillsAsManyAsTheDamageAndTakesACreature() = scenario(players = 3) {
        alice.battlefield(cairngoyf)
        alice.graveyard("Forest")
        carol.graveyard(ogre, slay)
        alice.library(bear, "Island", "Swamp", "Plains")
        expect { cairngoyf.power shouldBe 3; cairngoyf.toughness shouldBe 4 }
        hits(cairngoyf, picks = listOf(ogre, bear))
        assertEquals(listOf(bear), namesIn(Zone.Hand, alice))
        assertEquals(listOf("Forest", "Island", "Swamp"), namesIn(Zone.Graveyard, alice))
        expect { bob.life shouldBe 17; alice.life shouldBe 23 }
    }

    // CR 608.2d: nothing is milled when its controller declines
    @Test
    fun cairngoyfsMillIsOptional() = scenario {
        alice.battlefield(cairngoyf)
        bob.graveyard(ogre)
        alice.library(bear, "Island")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(cairngoyf)
        advanceTo(TurnStep.CombatDamage)
        playOut(bear, may = false)
        assertEquals(listOf("Island", bear).sorted(), namesIn(Zone.Library, alice))
        assertTrue(namesIn(Zone.Hand, alice).isEmpty())
    }

    // CR 603.6a: another Lhurgoyf deals the damage itself; 608.2h: as it last existed once it has left
    @Test
    fun cindergoyfsDamageIsThatOfTheOneThatEntered() = scenario(players = 3) {
        alice.battlefield(cindergoyf)
        alice.graveyard("Forest")
        carol.graveyard(ogre)
        alice.hand(cairngoyf)
        bob.hand(slay)
        alice.castsWithoutCosts(cairngoyf)
        allPass()
        answer(Answer.Targets(listOf(target("carol"))))
        priorityTo(bob)
        bob.castsWithoutCosts(slay, target = cairngoyf)
        playOut()
        // two card types as it left; its lifelink still counts (CR 702.15c)
        expect { carol.life shouldBe 18; alice.life shouldBe 22; bob.life shouldBe 20 }
    }

    // CR 611.2c: only the creatures there as it resolves; not itself
    @Test
    fun reaperShrinksTheOthersThere() = scenario(players = 3) {
        alice.hand(reaper, bear)
        alice.battlefield(ogre)
        carol.battlefield(bear)
        alice.castsWithoutCosts(reaper)
        playOut()
        expect {
            ogre.power shouldBe 2
            reaper.power shouldBe 5
            carol.graveyard has bear
        }
        alice.castsWithoutCosts(bear)
        playOut()
        expect { alice.battlefield has bear }
    }

    // CR 113.6m, 602.2: activated from the hand, discarding itself
    @Test
    fun reaperIsDiscardedToShrinkACreature() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.hand(reaper)
        bob.battlefield(ogre)
        alice.activates(reaper, target = ogre)
        expect { alice.graveyard has reaper }
        playOut()
        expect { ogre.power shouldBe 2; ogre.toughness shouldBe 2 }
    }

    // CR 702.94a, 122.1b: cast for its miracle cost as the first card drawn; the lifelink counter gives lifelink
    @Test
    fun zealotIsAMiracleAndReturnsACreatureWithLifelink() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.library(zealot, "Island")
        alice.graveyard(ogre)
        alice.hand(insight)
        alice.castsWithoutCosts(insight)
        playOut(ogre)
        expect {
            alice.battlefield has zealot
            alice.battlefield has ogre
            ogre hasKeyword Keyword.Lifelink.kind
            ogre.counters(CounterKind.Keyword(Keyword.Lifelink.kind)) shouldBe 1
        }
    }

    // CR 603.4, 603.10a, 707.2: the token is an artifact too and enters with power 4 or greater; a token's death makes none
    @Test
    fun tyrantComesBackOnceAsAnArtifactToken() = scenario(players = 3) {
        alice.battlefield(tyrant)
        alice.library("Island", "Island", "Island")
        bob.hand(slay, slay)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(slay, target = tyrant)
        playOut()
        val token = tokens(tyrant).single()
        assertEquals(listOf(CardType.Artifact, CardType.Creature).toSet(), view()[token]!!.characteristics!!.types.toSet())
        expect { alice.life shouldBe 23; alice.graveyard has tyrant }
        assertEquals(1, namesIn(Zone.Hand, alice).size)
        bob.castsWithoutCosts(slay, target = tyrant)
        playOut()
        assertTrue(tokens(tyrant).isEmpty())
        expect { alice.life shouldBe 23 }
    }

    // CR 608.2h, 707.2: a creature that died as a copy is copied as it was, not as the card in the graveyard
    @Test
    fun aCopyOfTyrantComesBackAsTyrant() = scenario {
        alice.battlefield(tyrant)
        bob.library("Island", "Island", "Island")
        bob.hand(clone, slay)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(clone)
        playOut(tyrant)
        bob.castsWithoutCosts(slay, target = clone)
        playOut()
        expect { bob.graveyard has clone }
        val token = state.battlefield.single { state.obj(it)!!.controller == bob.id }
        assertEquals(tyrant, view()[token]!!.characteristics!!.name)
        assertTrue(CardType.Artifact in view()[token]!!.characteristics!!.types)
    }

    // CR 608.2h, 707.2: so for "that creature" of another object's dies trigger
    @Test
    fun mournerCopiesTheCreatureAsItDied() = scenario {
        alice.battlefield(hero)
        bob.battlefield(mourner)
        bob.hand(clone, slay)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(clone)
        playOut(hero)
        bob.castsWithoutCosts(slay, target = clone)
        playOut()
        val token = state.battlefield.single { state.obj(it)!!.controller == bob.id && it != card(mourner) }
        assertEquals(hero, view()[token]!!.characteristics!!.name)
        assertEquals(2, view()[token]!!.characteristics!!.power)
    }

    // CR 603.3a, 111.2: whoever controlled it as it died gets the token
    @Test
    fun aStolenTyrantComesBackToItsLastController() = scenario(players = 3) {
        alice.battlefield(tyrant)
        carol.library("Island", "Island")
        carol.hand(theft, slay)
        turn(number = 3, active = carol)
        carol.castsWithoutCosts(theft, target = tyrant)
        playOut()
        carol.castsWithoutCosts(slay, target = tyrant)
        playOut()
        assertEquals(carol.id, state.obj(tokens(tyrant).single())!!.controller)
        expect { alice.graveyard has tyrant; carol.life shouldBe 23 }
    }

    // CR 702.79a: it returns once, and its enters ability triggers again
    @Test
    fun primusPersistsAndDestroysAgain() = scenario {
        alice.battlefield(primus)
        bob.battlefield(lodestone, monument)
        bob.hand(slay, slay)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(slay, target = primus)
        playOut(lodestone)
        expect {
            primus.counters(CounterKind.PowerToughness(-1, -1)) shouldBe 1
            bob.graveyard has lodestone
            bob.battlefield has monument
        }
        bob.castsWithoutCosts(slay, target = primus)
        playOut(monument)
        expect { alice.graveyard has primus; bob.battlefield has monument }
    }

    // CR 701.20a, 401.4: any number of creature and land cards, the rest beneath the library
    @Test
    fun halvardTakesCreaturesAndLands() {
        for (take in listOf(listOf(bear, "Forest", ogre), listOf("Forest"), emptyList())) scenario(players = 3) {
            alice.library(bear, slay, "Forest", lodestone, ogre, edict, theft, "Island")
            alice.hand(halvard)
            alice.castsWithoutCosts(halvard)
            allPass()
            allPass()
            val d = decision<Decision.ChooseObjects>()
            assertEquals(setOf(card(bear), card("Forest"), card(ogre)), d.options.toSet())
            answer(Answer.Objects(take.map { card(it) }))
            playOut()
            assertEquals(take.sorted(), namesIn(Zone.Hand, alice))
            assertEquals("Island", state.obj(state.zone(Zone.Library, alice.id).first())!!.definition.faces.first().name)
            assertEquals(8 - take.size, namesIn(Zone.Library, alice).size)
        }
    }

    // CR 701.37b: becoming monstrous triggers, once
    @Test
    fun doomclawDestroysAsItEntersAndAsItBecomesMonstrous() = scenario {
        alice.battlefield(*Array(14) { if (it % 2 == 0) "Swamp" else "Forest" })
        alice.hand(doomclaw)
        bob.battlefield("Island", lodestone, monument)
        alice.castsWithoutCosts(doomclaw)
        playOut("Island")
        expect { bob.graveyard has "Island" }
        alice.activates(doomclaw)
        playOut(lodestone)
        expect { bob.graveyard has lodestone; doomclaw.power shouldBe 10 }
        alice.activates(doomclaw)
        playOut(monument)
        expect { bob.battlefield has monument; doomclaw.power shouldBe 10 }
    }

    // CR 702.16b, 105.2c: a colored spell can't target it
    @Test
    fun ulthrakIsProtectedFromColoredSpells() = scenario(players = 3) {
        alice.battlefield(ulthrak)
        turn(number = 2, active = bob)
        bob.battlefield(pinger, "Mountain")
        bob.hand(spark)
        bob.casts(spark)
        assertEquals(listOf(target(pinger)), decision<Decision.Targets>().options)
    }

    // CR 702.16b: the abilities of a colored permanent do target it, and deal it damage
    @Test
    fun ulthrakIsNotProtectedFromColoredPermanentsOrColorlessSpells() = scenario(players = 3) {
        alice.battlefield(ulthrak)
        turn(number = 2, active = bob)
        bob.battlefield(pinger, "Mountain", "Mountain")
        bob.hand(prism)
        bob.activates(pinger, target = ulthrak)
        playOut()
        expect { card(ulthrak).view.obj?.damage shouldBe 1 }
        bob.casts(prism, target = ulthrak)
        playOut()
        expect { card(ulthrak).view.obj?.damage shouldBe 3 }
    }

    // CR 702.16b: the source of a cast trigger is the colored spell
    @Test
    fun ulthrakIsProtectedFromTheAbilitiesOfColoredSpells() = scenario(players = 3) {
        alice.battlefield(ulthrak, bear)
        turn(number = 2, active = bob)
        bob.hand(herald)
        bob.castsWithoutCosts(herald)
        val options = decision<Decision.Targets>().options
        assertTrue(target(bear) in options)
        assertFalse(target(ulthrak) in options)
    }

    // CR 702.16e: damage a colored spell would deal without targeting is prevented; that of a colored creature isn't, nor its block (702.16f)
    @Test
    fun ulthrakIsDealtDamageByColoredCreaturesOnly() = scenario {
        alice.battlefield(ulthrak)
        bob.battlefield(scout, *Array(6) { "Island" })
        alice.hand(inferno)
        ulthrakIsBlockedBy(scout)
        expect { card(ulthrak).view.obj?.damage shouldBe 2 }
        advanceTo(TurnStep.PostcombatMain)
        alice.castsWithoutCosts(inferno)
        playOut()
        expect { card(ulthrak).view.obj?.damage shouldBe 2 }
    }

    private fun Scenario.ulthrakIsBlockedBy(blocker: String) {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ulthrak)
        playOut(*Array(6) { "Island" }) // annihilator
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(blocker to ulthrak)
        advanceTo(TurnStep.CombatDamage)
    }

    // CR 702.16c: an Aura on the battlefield is no spell
    @Test
    fun ulthrakKeepsAColoredAura() = scenario {
        alice.battlefield(ulthrak, chains)
        attach(chains, ulthrak)
        alice.hand(whisper)
        alice.castsWithoutCosts(whisper)
        playOut()
        expect { ulthrak.power shouldBe 16; alice.battlefield has chains }
    }

    // CR 404.2, 603.6c, 701.24a: its owner's graveyard, whoever controlled it
    @Test
    fun aStolenUlthrakShufflesItsOwnersGraveyard() = scenario(players = 3) {
        alice.battlefield(ulthrak)
        alice.graveyard(bear)
        carol.graveyard(ogre)
        carol.battlefield(pinger)
        effect(carol, arcanum.api.Mechanic.ControlledBy(arcanum.api.Players.You), on = listOf(ulthrak))
        turn(number = 3, active = carol)
        bob.hand(edict)
        carol.hand(edict)
        carol.castsWithoutCosts(edict, target = "carol")
        playOut(ulthrak)
        assertEquals(listOf(ulthrak, bear).sorted(), namesIn(Zone.Library, alice))
        assertTrue(namesIn(Zone.Graveyard, alice).isEmpty())
        assertEquals(listOf(ogre, edict).sorted(), namesIn(Zone.Graveyard, carol))
    }

    // CR 603.6c: from any zone; a trigger, so the card can be taken from the graveyard in response and the rest is still shuffled in
    @Test
    fun ulthrakMilledCanBeExiledInResponse() = scenario {
        alice.hand(erosion)
        bob.library(ulthrak, "Island", "Swamp")
        bob.graveyard(bear)
        alice.hand(wrap)
        alice.castsWithoutCosts(erosion, target = "bob")
        allPass()
        expect { bob.graveyard has ulthrak }
        alice.castsWithoutCosts(wrap, target = ulthrak)
        playOut()
        assertEquals(listOf(ulthrak), namesIn(Zone.Exile, bob))
        assertEquals(listOf("Island", "Swamp", bear).sorted(), namesIn(Zone.Library, bob))
        assertTrue(namesIn(Zone.Graveyard, bob).isEmpty())
    }

    // CR 614.6: it's never put into the graveyard: sacrificed under another's control, into its owner's library
    @Test
    fun colossusSacrificedGoesToItsOwnersLibrary() = scenario(players = 3) {
        alice.battlefield(colossus)
        alice.library("Island")
        alice.graveyard(bear)
        effect(carol, arcanum.api.Mechanic.ControlledBy(arcanum.api.Players.You), on = listOf(colossus))
        turn(number = 3, active = carol)
        carol.hand(edict)
        carol.castsWithoutCosts(edict, target = "carol")
        playOut(colossus)
        assertEquals(listOf(colossus, "Island").sorted(), namesIn(Zone.Library, alice))
        assertEquals(listOf(bear), namesIn(Zone.Graveyard, alice))
    }

    // CR 113.6, 614.1a: also discarded, milled or countered
    @Test
    fun colossusNeverReachesAGraveyard() {
        scenario {
            alice.hand(burden)
            bob.hand(colossus, bear)
            alice.castsWithoutCosts(burden, target = "bob")
            playOut()
            assertEquals(listOf(colossus), namesIn(Zone.Library, bob))
            assertEquals(listOf(bear), namesIn(Zone.Graveyard, bob))
        }
        scenario {
            alice.hand(erosion)
            bob.library(colossus, bear, "Island")
            alice.castsWithoutCosts(erosion, target = "bob")
            playOut()
            assertEquals(listOf(colossus, "Island").sorted(), namesIn(Zone.Library, bob))
            assertEquals(listOf(bear), namesIn(Zone.Graveyard, bob))
        }
        scenario {
            alice.hand(colossus, denial)
            alice.castsWithoutCosts(colossus)
            alice.castsWithoutCosts(denial, target = colossus)
            playOut()
            assertEquals(listOf(colossus), namesIn(Zone.Library, alice))
            assertEquals(listOf(denial), namesIn(Zone.Graveyard, alice))
        }
    }

    // CR 702.90b, 104.3d: eleven poison counters and no life lost
    @Test
    fun colossusPoisonsAPlayerOut() = scenario(players = 3) {
        alice.battlefield(colossus)
        hits(colossus)
        assertTrue(state.player(bob.id).lost)
        expect { bob.life shouldBe 20 }
    }

    // CR 702.165a, 107.3k: X is the power of the creature that was given the ability
    @Test
    fun scalelordsGrantedTriggerReadsTheHoldersPower() = scenario {
        alice.battlefield(bear)
        alice.graveyard(lodestone, relic, monument, "Forest", slay)
        alice.hand(scalelord)
        alice.castsWithoutCosts(scalelord)
        playOut(bear)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear)
        // the Bear is 3/3 now and Scalelord itself 3/4: the mana value 4 card and the cards of other kinds aren't offered
        assertEquals(setOf(target(lodestone), target(relic)), decision<Decision.Targets>().options.toSet())
        playOut(lodestone)
        expect { alice.battlefield has lodestone }
    }

    // CR 608.2b: the target is checked against the power again as it resolves
    @Test
    fun scalelordsTargetIsLostWithItsPower() = scenario {
        alice.battlefield(scalelord)
        alice.graveyard(lodestone, relic)
        bob.hand(wither)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(scalelord)
        answer(Answer.Targets(listOf(target(lodestone))))
        priorityTo(bob)
        bob.castsWithoutCosts(wither, target = scalelord)
        playOut()
        expect { alice.graveyard has lodestone }
    }

    // CR 608.2d, 702.16b: the color is chosen as it resolves, and the spell then has no legal target
    @Test
    fun motherSavesACreatureFromTheChosenColor() {
        for ((color, saved) in listOf(Color.Black to true, Color.Red to false)) scenario {
            alice.battlefield(mother, bear)
            bob.hand(slay)
            turn(number = 2, active = bob)
            bob.castsWithoutCosts(slay, target = bear)
            priorityTo(alice)
            alice.activates(mother, target = bear)
            allPass()
            answer(Answer.ColorChoice(color))
            playOut()
            expect { if (saved) alice.battlefield has bear else alice.graveyard has bear }
        }
    }

    // CR 603.7a, 110.2a: back at the next end step, to its owner
    @Test
    fun flutterwispReturnsAPermanentToItsOwner() = scenario(players = 3) {
        alice.hand(flutterwisp)
        bob.battlefield(ogre)
        effect(carol, arcanum.api.Mechanic.ControlledBy(arcanum.api.Players.You), on = listOf(ogre), duration = arcanum.api.Duration.Indefinitely)
        alice.castsWithoutCosts(flutterwisp)
        playOut(ogre)
        expect { bob.exile has ogre }
        advanceTo(TurnStep.End)
        playOut()
        expect { card(ogre).zone shouldBe Zone.Battlefield; card(ogre).controller shouldBe bob.id }
    }

    // CR 400.7, 603.3: it resolves before the spell; a stolen permanent goes back to its owner; up to one may be none
    @Test
    fun kittenBlinksAPermanentBeforeTheSpell() = scenario(players = 3) {
        alice.battlefield(kitten, "Island")
        bob.battlefield(ogre)
        effect(alice, arcanum.api.Mechanic.ControlledBy(arcanum.api.Players.You), on = listOf(ogre), duration = arcanum.api.Duration.Indefinitely)
        alice.hand(whisper, whisper)
        carol.battlefield(lodestone)
        alice.casts(whisper)
        assertEquals(setOf(target(kitten), target(ogre)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(ogre))))
        resolve()
        expect { card(ogre).controller shouldBe bob.id; alice.life shouldBe 20 }
        playOut()
        val before = card(kitten)
        alice.casts(whisper)
        answer(Answer.Targets(emptyList()))
        playOut()
        assertEquals(before, card(kitten))
        expect { alice.life shouldBe 22 }
    }

    /** The others pass until [player] has priority. */
    private fun Scenario.priorityTo(player: ScenarioPlayer) {
        var guard = 4
        while (guard-- > 0 && state.priority.holder != player.id) passPriority()
    }
}
