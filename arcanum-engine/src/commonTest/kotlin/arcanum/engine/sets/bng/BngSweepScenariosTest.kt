package arcanum.engine.sets.bng

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.Combine
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.FaceDefinition
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.PrintedNumber
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.bng.BngPlain.bear
import arcanum.engine.sets.bng.BngPlain.golem
import arcanum.engine.sets.bng.BngPlain.jolt
import arcanum.engine.sets.bng.BngPlain.ogre
import arcanum.engine.sets.bng.BngPlain.ox
import arcanum.engine.sets.bng.BngPlain.slay
import arcanum.engine.sets.bng.BngPlain.study
import arcanum.engine.sets.bng.BngPlain.wolf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ogw.castable
import arcanum.engine.state.ObjectId
import arcanum.engine.state.StackItemKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Born of the Gods sweep in play: relatives of the faults the set's cards showed (an "if" about how a permanent entered, "the exiled card" once it has
 * left exile, "can't have or gain", an exchange that can't happen, targets sacrificed as a cost, what a prevention effect does besides). */
class BngSweepScenariosTest {
    // how a permanent entered
    private val understudy = Cards.invent("BngSweep Understudy", "{2}", "Artifact Creature — Golem",
        "Whenever this creature blocks a creature, you may return this creature to its owner's hand. If you do, you may put a creature card from your hand onto the battlefield blocking that creature.",
        "1/1")
    private val stalwart = Cards.invent("BngSweep Stalwart", "{2}{W}", "Creature — Human Soldier",
        "When this creature enters, if it's attacking or blocking, you gain 3 life.", "1/5")
    private val scholar = Cards.inventFaces("Prepare",
        face("BngSweep Scholar", "{W}", "Creature — Human Wizard",
            "This creature enters prepared.\nWhen this creature enters, if this creature is prepared, you gain 3 life.", "1/1", null, null),
        face("BngSweep Lesson", "{W}", "Sorcery", "You gain 1 life.", null, null, null))

    private val pridemate = Cards.invent("BngSweep Pridemate", "{1}{W}{W}", "Creature — Cat Soldier",
        "Whenever this creature blocks a creature, create a 1/1 white Cat Soldier creature token with vigilance that's blocking that creature.", "3/4")
    private val recruiter = Cards.invent("BngFix Recruiter", "{2}{R}", "Creature — Human Warrior",
        "Whenever this creature attacks, you may put a creature card from your hand onto the battlefield tapped and attacking.", "2/2")
    private val dawnGod = Cards.invent("BngFix God of Dawn", "{3}{W}", "Legendary Enchantment Creature — God",
        "As long as your devotion to white is less than five, BngFix God of Dawn isn't a creature.\nWhen BngFix God of Dawn enters, if it's attacking, you gain 3 life.", "5/6")
    private val mirrorRider = Cards.invent("BngFix Mirror Rider", "{3}{U}", "Creature — Human Wizard",
        "Whenever this creature attacks, create a tapped and attacking token that's a copy of another target attacking creature.", "2/2")
    private val statue = Cards.invent("BngFix Waking Statue", "{3}", "Artifact",
        "{0}: This artifact becomes a 3/3 Golem artifact creature until end of turn.\nWhen this artifact enters, if it's attacking, you gain 3 life.")
    private val drillYard = Cards.invent("BngSweep Drill Yard", "{1}{W}", "Enchantment",
        "Creatures you control have \"When this creature enters, if it's attacking or blocking, you gain 3 life.\"")
    private val mirrorPool = Cards.invent("BngSweep Mirror Pool", "{2}{U}", "Sorcery", "Create a token that's a copy of target creature you control.")

    // the exiled card
    private val warden = Cards.invent("BngSweep Crypt Warden", "{R}", "Creature — Vampire", """
        When this creature enters, exile a card from a graveyard.
        Whenever a player plays a land or casts a spell, if it shares a card type with the exiled card, this creature deals 2 damage to that player.
    """, "2/1")
    private val prowler = Cards.invent("BngSweep Crypt Prowler", "{G}", "Creature — Wolf", """
        Whenever this creature enters or attacks, exile a card from a graveyard.
        Spells you cast cost {1} less to cast for each card type they share with cards exiled with this creature.
    """, "3/4")
    private val collector = Cards.invent("BngSweep Relic Collector", "{G}{G}", "Creature — Raccoon Scout", """
        As long as there are four or more card types among cards exiled with this creature, it gets +4/+4 and has trample.
        {1}: Exile target card from a graveyard.
    """, "3/3")
    private val coach = Cards.invent("BngSweep Funeral Cart", "{2}", "Artifact — Vehicle", """
        {T}: Exile up to two target cards from a single graveyard.
        BngSweep Funeral Cart's power and toughness are each equal to the number of cards exiled with it.
        Crew 2
    """, "*/*")
    private val jailer = Cards.invent("BngSweep Jailer", "{3}{W}", "Creature — Vampire Cleric", """
        When this creature enters, exile target creature an opponent controls until this creature leaves the battlefield.
        Whenever this creature attacks, target Vampire gets +X/+X until end of turn, where X is the power of the exiled card.
    """, "1/1")
    private val locket = Cards.invent("BngSweep Locket", "{0}", "Artifact",
        "Imprint — When this artifact enters, you may exile a nonartifact, nonland card from your hand.\n{T}: Add one mana of any of the exiled card's colors.")
    private val comb = Cards.invent("BngSweep Comb the Streets", "{4}{U}", "Enchantment", """
        When this enchantment enters, exile the top two cards of your library.
        Whenever you play a card with the same name as one of the exiled cards, you may put one of those cards with that name into its owner's hand. Then if there are no cards exiled with this enchantment, sacrifice it. If you do, take an extra turn after this one.
    """)
    private val phantasm = Cards.invent("BngSweep Phantasm", "{1}{W}{W}", "Creature — Kor Spirit", """
        When this creature enters, exile up to one target nonland, nontoken permanent you don't control with mana value 4 or less.
        When this creature leaves the battlefield, the exiled card's owner creates an X/X blue Illusion creature token, where X is the mana value of the exiled card.
    """, "2/2")
    private val collectorOfDebts = Cards.invent("BngFix Debt Collector", "{1}{B}", "Creature — Zombie", """
        When this creature enters, exile the top card of your library.
        When this creature dies, put the exiled card into its owner's hand. You lose life equal to its mana value. If it's a creature card, you gain 4 life.
    """, "2/2")
    /** "When this creature enters, exile the top card of your library." and "When this creature dies, put the exiled card into its owner's hand. You lose
     * life equal to the exiled card's mana value.", written in the model. */
    private val debtor = Cards.define("BngSweep Debt Keeper", CardDefinition(Layout.Normal, listOf(FaceDefinition(
        "BngSweep Debt Keeper", ManaCost.parse("{1}{B}"), types = listOf(CardType.Creature), power = PrintedNumber.Fixed(2), toughness = PrintedNumber.Fixed(2),
        abilities = listOf(
            Ability.Triggered(Trigger.On(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield)), Instructions(steps = listOf(
                Step.Do(Effect.Move(Objects.LibraryCards(Players.You, Value.Fixed(1), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
                Step.Do(Effect.Remember(Objects.Remembered.EXILED, Objects.Bound("exiled")))))),
            Ability.Triggered(Trigger.On(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard)), Instructions(steps = listOf(
                Step.Do(Effect.Move(Objects.Remembered(Objects.Remembered.EXILED), Destination(Zone.Hand))),
                Step.Do(Effect.LoseLife(Players.You, Value.Of(NumericProperty.ManaValue, Objects.Remembered(Objects.Remembered.EXILED), Combine.Total)))))),
        )))))

    // can't have or gain
    private val skies = Cards.invent("BngSweep Paragon of Winds", "{4}{U}{U}", "Enchantment Creature — Human Wizard",
        "Creatures you control have flying.\nCreatures your opponents control lose flying and can't have or gain flying.", "3/2")
    private val fury = Cards.invent("BngSweep Paragon of Hooves", "{1}{R}{R}", "Enchantment Creature — Human Warrior",
        "Creatures you control have trample.\nCreatures your opponents control lose trample and can't have or gain trample.", "3/2")
    private val updraft = Cards.invent("BngSweep Updraft", "{U}", "Instant", "Target creature gains flying and hexproof until end of turn.")
    private val stampede = Cards.invent("BngSweep Stampede Drum", "{2}", "Artifact", "{R}: All creatures gain trample and haste until end of turn.")

    // exchanges
    private val drought = Cards.invent("BngSweep Drought", "{2}{B}", "Enchantment", "Players can't gain life.")
    private val swap = Cards.invent("BngSweep Lifeswap", "{2}{B}", "Sorcery",
        "You may exchange life totals with target opponent. If you lost life this way, draw that many cards.")
    private val fulcrum = Cards.invent("BngSweep Fulcrum", "{4}{W}{W}", "Enchantment",
        "At the beginning of your upkeep, you may have two target players exchange life totals.")

    // targets sacrificed as a cost
    private val martyr = Cards.invent("BngSweep Martyr", "{1}{U}", "Creature — Human",
        "Whenever this creature becomes the target of a spell or ability, draw a card.", "2/2")
    private val vigil = Cards.invent("BngSweep Vigil", "{1}{U}", "Enchantment",
        "Whenever a creature you control becomes the target of a spell or ability, draw a card. This ability triggers only once each turn.")
    private val hero = Cards.invent("BngSweep Hero", "{1}{W}", "Creature — Human Soldier",
        "Heroic — Whenever you cast a spell that targets this creature, draw a card.", "2/2")
    private val pyre = Cards.invent("BngSweep Pyre", "{R}", "Instant",
        "As an additional cost to cast this spell, sacrifice a creature.\nBngSweep Pyre deals 5 damage to target creature.")
    private val altar = Cards.invent("BngSweep Altar", "{1}", "Artifact", "Sacrifice a creature: Target creature gets -1/-1 until end of turn.")

    // prevention
    private val ward = Cards.invent("BngSweep Many Lives", "{1}{W}{W}", "Enchantment",
        "If a source would deal damage to you, prevent that damage and put an incarnation counter on this enchantment.")
    private val hydra = Cards.invent("BngSweep Ironhide", "{3}{G}{G}", "Creature — Hydra",
        "If a creature would deal combat damage to this creature, prevent that damage and put a +1/+1 counter on this creature.", "0/5")
    private val pilgrim = Cards.invent("BngSweep Pilgrim", "{W}{W}{W}", "Creature — Human Cleric", "", "0/6")
    private val reward = Cards.invent("BngSweep Reward", "{1}{W}", "Instant",
        "Prevent the next X damage that would be dealt to target creature this turn, where X is your devotion to white. If damage is prevented this way, " +
            "BngSweep Reward deals that much damage to any target. (Each {W} in the mana costs of permanents you control counts toward your devotion to white.)")

    private val incarnation = CounterKind.Named("incarnation")

    /** [name] goes from exile to its owner's graveyard. */
    private fun Scenario.leavesExile(name: String) = change(Changes.move(state, listOf(card(name, zone = Zone.Exile)), Zone.Graveyard))

    // ---- An "if" about how the permanent entered

    // CR 603.4, 509.4: the creature is blocking as it enters, so its "if" is true as the ability would trigger, and as it resolves
    @Test
    fun aCreatureThatEntersBlockingIsBlockingForItsOwnTrigger() = scenario {
        alice.battlefield(understudy)
        alice.hand(stalwart)
        bob.battlefield(bear)
        attacksToBlocks(bob, bear)
        alice.blocks(understudy to bear)
        playOut(stalwart)
        expect {
            stalwart.zone shouldBe Zone.Battlefield
            alice.life shouldBe 23
        }
    }

    // CR 603.4, 614.1c, 723.3a: "enters prepared" is how it enters, so it is prepared as its enters ability would trigger
    @Test
    fun aCreatureThatEntersPreparedIsPreparedForItsOwnTrigger() = scenario {
        alice.battlefield("Plains")
        alice.hand(scholar)
        alice.casts("BngSweep Scholar", paying = listOf("Plains"))
        playOut()
        expect { alice.life shouldBe 23 }
    }

    // CR 603.4, 509.4: and so is a token created blocking, an ability it has as it enters among those that trigger (CR 603.6a, b)
    @Test
    fun aTokenCreatedBlockingIsBlockingForItsOwnTrigger() = scenario(players = 3) {
        alice.battlefield(pridemate, drillYard)
        bob.battlefield(bear)
        attacksToBlocks(bob, bear, defender = alice)
        alice.blocks(pridemate to bear)
        playOut()
        assertEquals(2, state.combat!!.blockers.size)
        expect { alice.life shouldBe 23 }
    }

    // CR 614.12, 723.3a, c, 603.4: a token copy of a creature that enters prepared enters prepared too, with a prepare spell's copy of its own in exile
    @Test
    fun aTokenThatEntersPreparedIsPreparedForItsOwnTrigger() = scenario {
        alice.battlefield(scholar)
        alice.hand(mirrorPool)
        alice.castsWithoutCosts(mirrorPool, target = "BngSweep Scholar")
        playOut()
        expect {
            alice.life shouldBe 23
            alice.exile.names shouldBe listOf("BngSweep Lesson")
        }
    }

    /** Only [attackers] ever attacked, and one ability triggered: the one that put the permanent onto the battlefield. */
    private fun Scenario.onlyAttackers(vararg attackers: ObjectId) {
        val changes = state.log.map { it.change }
        assertEquals(attackers.toSet(), changes.filterIsInstance<Change.Combat>().flatMap { it.after?.attackers.orEmpty() }.map { it.id }.toSet())
        assertEquals(1, changes.count { it is Change.StackItemAdded && it.item.kind == StackItemKind.Triggered })
    }

    // CR 506.3a, 603.4: a permanent that isn't a creature enters, but is never attacking: its own "if it's attacking" doesn't trigger
    @Test
    fun aNoncreaturePutOntoTheBattlefieldAttackingNeverAttacks() = scenario(players = 3) {
        alice.battlefield(recruiter)
        alice.hand(dawnGod)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(recruiter, defender = "bob")
        playOut(dawnGod, "carol")
        expect { dawnGod.zone shouldBe Zone.Battlefield }
        onlyAttackers(card(recruiter))
    }

    // CR 506.3a, 707.2: and so is a token: a copy of the artifact without what made it a creature
    @Test
    fun aNoncreatureTokenCreatedAttackingNeverAttacks() = scenario {
        alice.battlefield(mirrorRider, statue)
        alice.activates(statue)
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers)
        val (rider, awake) = card(mirrorRider) to card(statue)
        alice.attacks(mirrorRider, statue)
        playOut(statue)
        assertEquals(1, state.battlefield.count { state.obj(it)!!.isToken })
        onlyAttackers(rider, awake)
    }

    // CR 508.4, 603.4: a creature is attacking as it enters, so its "if" is true as the ability would trigger, and as it resolves
    @Test
    fun aCreatureThatEntersAttackingIsAttackingForItsOwnTrigger() = scenario {
        alice.battlefield(recruiter)
        alice.hand(stalwart)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(recruiter)
        playOut(stalwart)
        assertEquals(2, state.combat!!.attackers.size)
        expect { alice.life shouldBe 23 }
    }

    // ---- "The exiled card" that is no longer in exile

    // CR 608.2c, h: "its mana value" is the exiled card's (the Ogre's 3) as it last was in exile, not the creature's that died (2); CR 109.2: so is "it" a card
    @Test
    fun itsManaValueIsTheExiledCardsPutIntoTheHand() = scenario {
        alice.battlefield("Swamp", "Swamp")
        alice.library(ogre)
        alice.hand(collectorOfDebts)
        bob.hand(slay)
        alice.casts(collectorOfDebts, paying = listOf("Swamp", "Swamp"))
        resolveAll()
        expect { alice.exile has ogre }
        bob.castsWithoutCosts(slay, target = collectorOfDebts)
        playOut()
        expect {
            alice.hand has ogre
            alice.life shouldBe 21
        }
    }

    // CR 607.2a: no card exiled with it is in exile any more: a land shares no card type with "the exiled card"
    @Test
    fun aCardThatLeftExileSharesNoCardType() = scenario(players = 3) {
        alice.battlefield("Mountain")
        alice.hand(warden, "Mountain")
        bob.graveyard("Forest")
        alice.casts(warden, paying = listOf("Mountain"))
        playOut("Forest")
        leavesExile("Forest")
        alice.plays("Mountain")
        playOut()
        expect { alice.life shouldBe 20 }
    }

    // CR 607.2a, 601.2f: while the creature card is in exile the Bear costs {1} less ({G}); once it left exile it costs {1}{G} again
    @Test
    fun aCardThatLeftExileReducesNoCost() = scenario {
        alice.battlefield("Forest", "Forest")
        alice.hand(prowler, bear)
        bob.graveyard(ogre)
        alice.casts(prowler, paying = listOf("Forest"))
        playOut(ogre)
        assertTrue(bear in castable())
        leavesExile(ogre)
        assertTrue(bear !in castable())
    }

    // CR 607.2a, 205.2a: artifact, creature, land and sorcery; without the sorcery card three card types are left in exile
    @Test
    fun aCardThatLeftExileAddsNoCardType() = scenario {
        alice.battlefield(collector, "Forest", "Forest", "Forest")
        bob.graveyard(golem, "Plains", study)
        for (exiled in listOf(golem, "Plains", study)) {
            alice.activates(collector, target = exiled)
            resolveAll()
        }
        expect { collector.power shouldBe 7 }
        leavesExile(study)
        expect {
            collector.power shouldBe 3
            collector lacksKeyword Keyword.Trample
        }
    }

    // CR 607.2a, 604.3: the number of cards exiled with it is of those still in exile
    @Test
    fun aCardThatLeftExileIsntCounted() = scenario {
        alice.battlefield(coach, ogre)
        bob.graveyard(bear, study)
        alice.activates(coach, targets = listOf(bear, study))
        resolveAll()
        alice.activates(coach, ability = 1, choosing = listOf(ogre))
        resolveAll()
        expect { coach.power shouldBe 2 }
        leavesExile(study)
        expect {
            coach.power shouldBe 1
            coach.toughness shouldBe 1
        }
    }

    // CR 607.2a, 107.2: the power of a card that isn't there is 0
    @Test
    fun aCardThatLeftExileHasNoPowerToGive() = scenario {
        alice.hand(jailer)
        alice.library("Swamp", "Swamp")
        bob.battlefield(ogre)
        bob.library("Swamp", "Swamp")
        alice.castsWithoutCosts(jailer)
        playOut(ogre)
        leavesExile(ogre)
        advanceTo(TurnStep.DeclareAttackers, turn = 3)
        alice.attacks(jailer)
        playOut(jailer)
        expect { jailer.power shouldBe 1 }
    }

    // CR 607.2a, 106.5: with no exiled card the colour is undefined: no mana
    @Test
    fun aCardThatLeftExileHasNoColorToGive() = scenario {
        alice.hand(locket, jolt)
        alice.casts(locket)
        playOut(jolt)
        leavesExile(jolt)
        alice.activates(locket)
        assertTrue(alice.pool.isEmpty())
    }

    // CR 607.2a, 603.2: the Island is no longer one of the exiled cards, so playing another Island triggers nothing
    @Test
    fun aCardThatLeftExileIsNoneOfTheExiledCards() = scenario {
        alice.hand(comb, "Island")
        alice.library("Island", bear)
        alice.castsWithoutCosts(comb)
        playOut()
        expect { alice.exile.size shouldBe 2 }
        leavesExile("Island")
        alice.plays("Island")
        settle()
        assertNull(pending)
        assertEquals(0, state.stack.size)
    }

    // CR 607.2a: no exiled card, so no owner of it: nobody creates a token
    @Test
    fun aCardThatLeftExileGivesItsOwnerNoToken() = scenario(players = 3) {
        alice.hand(phantasm, slay)
        bob.battlefield(ogre)
        alice.castsWithoutCosts(phantasm)
        playOut(ogre)
        leavesExile(ogre)
        alice.castsWithoutCosts(slay, target = phantasm)
        playOut()
        expect {
            alice.graveyard has phantasm
            bob.battlefield.size shouldBe 0
        }
    }

    // CR 608.2h: the ability that takes the card out of exile itself still reads it as it was there
    @Test
    fun theAbilityThatTakesTheCardFromExileStillReadsIt() = scenario {
        alice.hand(debtor, slay)
        alice.library(ogre, "Swamp")
        alice.castsWithoutCosts(debtor)
        playOut()
        expect { alice.exile has ogre }
        alice.castsWithoutCosts(slay, target = debtor)
        playOut()
        expect {
            alice.hand has ogre
            alice.life shouldBe 17
        }
    }

    // ---- "Can't have or gain"

    // CR 113.11: an effect that would give the ability while it can't be gained isn't created for it, so the Paragon leaving doesn't bring it; the rest is
    @Test
    fun anAbilityThatCouldntBeGainedDoesntComeLater() = scenario(players = 3) {
        alice.battlefield(skies)
        bob.battlefield(bear)
        bob.hand(updraft)
        carol.hand(slay)
        bob.castsWithoutCosts(updraft, target = bear)
        playOut()
        expect {
            bear lacksKeyword Keyword.Flying
            bear hasKeyword Keyword.Hexproof
        }
        carol.castsWithoutCosts(slay, target = skies)
        playOut()
        expect {
            skies.zone shouldBe Zone.Graveyard
            bear lacksKeyword Keyword.Flying
            bear hasKeyword Keyword.Hexproof
        }
    }

    // CR 113.11, 611.2c: of all creatures only the opponents' couldn't gain it: Alice's Ogre keeps trample, Bob's Bear and Carol's Ox get haste only
    @Test
    fun ofAllCreaturesOnlyThoseThatCouldGainItKeepIt() = scenario(players = 3) {
        alice.battlefield(fury, ogre)
        bob.battlefield(bear, stampede, "Mountain")
        carol.battlefield(ox)
        carol.hand(slay)
        turn(number = 2, active = bob)
        bob.activates(stampede, paying = listOf("Mountain"))
        playOut()
        carol.castsWithoutCosts(slay, target = fury)
        playOut()
        expect {
            ogre hasKeyword Keyword.Trample
            bear lacksKeyword Keyword.Trample
            bear hasKeyword Keyword.Haste
            ox lacksKeyword Keyword.Trample
            ox hasKeyword Keyword.Haste
        }
    }

    // CR 113.11, 611.2a: the effect was there before the Paragon: it is only without effect while the Paragon is there
    @Test
    fun anAbilityGainedBeforeComesBack() = scenario {
        alice.hand(skies)
        bob.battlefield(bear)
        bob.hand(updraft, slay)
        bob.castsWithoutCosts(updraft, target = bear)
        playOut()
        alice.castsWithoutCosts(skies)
        playOut()
        expect { bear lacksKeyword Keyword.Flying }
        bob.castsWithoutCosts(slay, target = skies)
        playOut()
        expect { bear hasKeyword Keyword.Flying }
    }

    // ---- Exchanges that can't happen

    // CR 119.7, 701.12a, 608.2d: a player who can't gain life can't exchange for a higher life total, so Alice isn't asked; without the Drought she is
    @Test
    fun aLifeExchangeThatCantHappenIsntAsked() {
        for (dry in listOf(true, false)) scenario(players = 3) {
            if (dry) alice.battlefield(drought)
            alice.life = 12
            alice.hand(swap)
            alice.castsWithoutCosts(swap, target = "bob")
            resolve()
            if (!dry) assertIs<Decision.May>(pending)
            else {
                assertNull(pending)
                expect {
                    alice.life shouldBe 12
                    bob.life shouldBe 20
                }
            }
        }
    }

    // CR 119.7, 701.12a, c, 608.2d: nor about two other players' life totals
    @Test
    fun aLifeExchangeOfTwoOthersThatCantHappenIsntAsked() = scenario(players = 3) {
        alice.battlefield(fulcrum, drought)
        carol.life = 12
        untapsForAlice(players = 3)
        while (pending is Decision.Targets) {
            val asked = decision<Decision.Targets>()
            val offered = listOf("bob", "carol").map { target(it) }.filter { it in asked.options }
            answer(Answer.Targets(offered.take(asked.max ?: offered.size)))
        }
        assertEquals(1, state.stack.size)
        resolveAll()
        assertNull(pending)
        expect {
            bob.life shouldBe 20
            carol.life shouldBe 12
        }
    }

    // ---- Targets sacrificed as a cost

    // CR 601.2c, 601.2h: it becomes the target as the targets are chosen, before the costs are paid, though it is then sacrificed for them
    @Test
    fun aTargetSacrificedForTheSpellBecameItsTarget() = scenario {
        alice.battlefield("Mountain", martyr, ox)
        alice.hand(pyre)
        alice.library("Swamp", "Swamp")
        alice.casts(pyre, target = martyr, choosing = listOf(martyr))
        playOut()
        expect {
            alice.graveyard has martyr
            alice.hand.names shouldBe listOf("Swamp")
        }
    }

    // CR 602.2b, 601.2c, 601.2h: the same with an ability's cost
    @Test
    fun aTargetSacrificedForTheAbilityBecameItsTarget() = scenario {
        alice.battlefield(altar, martyr, ox)
        alice.library("Swamp", "Swamp")
        alice.activates(altar, target = martyr, choosing = listOf(martyr))
        playOut()
        expect {
            alice.graveyard has martyr
            alice.hand.names shouldBe listOf("Swamp")
        }
    }

    // CR 601.2c, 601.2h: another permanent sees it too: a creature Alice controlled became the target
    @Test
    fun anotherPermanentSeesTheSacrificedTarget() = scenario {
        alice.battlefield("Mountain", vigil, bear, ox)
        alice.hand(pyre)
        alice.library("Swamp", "Swamp")
        alice.casts(pyre, target = bear, choosing = listOf(bear))
        playOut()
        expect {
            alice.graveyard has bear
            alice.hand.names shouldBe listOf("Swamp")
        }
    }

    // CR 601.2i, 603.2: "whenever you cast" triggers as the spell becomes cast, when the sacrificed creature is gone: a regression check
    @Test
    fun aHeroSacrificedForTheSpellDoesntTrigger() = scenario {
        alice.battlefield("Mountain", hero, ox)
        alice.hand(pyre)
        alice.library("Swamp", "Swamp")
        alice.casts(pyre, target = hero, choosing = listOf(hero))
        playOut()
        expect {
            alice.graveyard has hero
            alice.hand.size shouldBe 0
        }
    }

    // ---- What a prevention effect does besides

    // CR 615.5, 510.2: "if a source would deal damage": each of three attackers is a source, so three counters
    @Test
    fun eachSourceOfDamageDealtAtOnceGivesACounter() = scenario(players = 3) {
        alice.battlefield(ward)
        bob.battlefield(bear, ox, wolf)
        attacksToBlocks(bob, bear, ox, wolf, defender = alice)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            alice.life shouldBe 20
            ward.counters(incarnation) shouldBe 3
        }
    }

    // CR 615.5, 510.2: "if a creature would deal combat damage to this creature": two blockers, two counters
    @Test
    fun eachCreatureDealingDamageAtOnceGivesACounter() = scenario {
        alice.battlefield(hydra)
        bob.battlefield(bear, ox)
        attacksToBlocks(alice, hydra)
        bob.blocks(bear to hydra, ox to hydra)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            hydra.view.obj?.damage shouldBe 0
            hydra.counters(CounterKind.PowerToughness(1, 1)) shouldBe 2
        }
    }

    // CR 616.1e, 615.7: two shields that deal back to different players aren't alike: the creature's controller chooses which prevents the 2 damage
    @Test
    fun shieldsThatDealBackToDifferentPlayersAreAskedAbout() {
        val dealt = (0..1).map { pick ->
            var lives = 0 to 0
            scenario(players = 3) {
                alice.battlefield(pilgrim)
                alice.hand(reward, reward)
                bob.hand(jolt)
                for (player in listOf("bob", "carol")) {
                    alice.castsWithoutCosts(reward, targets = listOf(pilgrim, player))
                    playOut()
                }
                bob.castsWithoutCosts(jolt, target = pilgrim)
                playOut()
                val choice = decision<Decision.ChooseReplacement>()
                assertEquals(alice.id, choice.player)
                assertEquals(2, choice.options.size)
                answer(Answer.Replacement(choice.options[pick].index))
                playOut()
                lives = bob.life to carol.life
            }
            lives
        }
        assertEquals(setOf(18 to 20, 20 to 18), dealt.toSet())
    }
}
