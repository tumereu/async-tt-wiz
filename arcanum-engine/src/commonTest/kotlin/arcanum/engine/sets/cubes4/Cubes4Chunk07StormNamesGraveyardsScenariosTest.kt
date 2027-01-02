package arcanum.engine.sets.cubes4

import arcanum.api.CounterKind
import arcanum.api.Designation
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.change.Change
import arcanum.engine.change.GameEvent
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** CUBES4 chunk 07 in play: storm on an Aura and with buyback, granted ripple, namesakes returned, and a graveyard replaced by the library's bottom. */
class Cubes4Chunk07StormNamesGraveyardsScenariosTest {
    private val form = Cards.invent("Gustwoven Form", "{3}{W}", "Enchantment — Aura", """
        Storm (When you cast this spell, copy it for each spell cast before it this turn. You may choose new targets for the copies. Copies become tokens.)
        Enchant creature you control
        Enchanted creature gets +1/+1 for each enchantment you control.
    """)
    private val fever = Cards.invent("Fever of Embers", "{1}{R}", "Sorcery", """
        Buyback {2} (You may pay an additional {2} as you cast this spell. If you do, put this card into your hand as it resolves.)
        Creatures you control get +1/+0 until end of turn.
        Storm (When you cast this spell, copy it for each spell cast before it this turn.)
    """)
    private val gathering = Cards.invent("Gathering the Fallen", "{2}{B}", "Instant", """
        Return target creature card from your graveyard to your hand.
        Storm (When you cast this spell, copy it for each spell cast before it this turn. You may choose new targets for the copies.)
    """)
    private val pillar = Cards.invent("Resonant Pillar", "{5}", "Legendary Artifact",
        "Spells you cast have ripple 4. (Whenever you cast a spell, you may reveal the top four cards of your library. You may cast spells with the same name as that spell from among the revealed cards without paying their mana costs. Put the rest on the bottom of your library.)")
    private val procession = Cards.invent("Rootkin Procession", "{2}{B}{G}", "Enchantment",
        "Whenever a player casts a creature spell, each player returns all cards with the same name as that spell from their graveyard to the battlefield.")
    private val recollection = Cards.invent("Kindred Recollection", "{3}{W}", "Enchantment",
        "Whenever a nontoken creature you control dies, you may search your library for a card with the same name as that creature, reveal it, put it into your hand, then shuffle.")
    private val cycle = Cards.invent("Cycle of Dawn and Dusk", "{G/W}{G/W}", "Enchantment — Aura", """
        Enchant player
        If a card would be put into enchanted player's graveyard from anywhere, instead that card is revealed and put on the bottom of that player's library.
    """)
    private val homage = Cards.invent("Crypt Homage", "{3}{B}", "Enchantment", """
        When this enchantment enters, you become the monarch.
        At the beginning of your end step, if you're the monarch, return up to one target creature card from your graveyard to your hand.
        Whenever a creature you control dies, each opponent loses 1 life and you gain 1 life.
    """)
    private val encroachment = Cards.invent("Wrecking Encroachment", "{3}{G}", "Instant",
        "Exile target artifact or enchantment. Put X +1/+1 counters on target creature you control, where X is the mana value of the permanent exiled this way.")

    private val cub = Cards.invent("Cubes4 Cub", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ox = Cards.invent("Cubes4 Ox", "{3}{W}", "Creature — Ox", "", "3/3")
    private val spark = Cards.invent("Cubes4 Spark", "{R}", "Instant", "Cubes4 Spark deals 1 damage to target player.")
    private val slay = Cards.invent("Cubes4 Slaying", "{1}{B}", "Instant", "Destroy target creature.")
    private val deny = Cards.invent("Cubes4 Denial", "{1}{U}", "Instant", "Counter target spell.")
    private val unravel = Cards.invent("Cubes4 Unraveling", "{1}{W}", "Instant", "Destroy target enchantment.")
    private val erosion = Cards.invent("Cubes4 Erosion", "{U}", "Sorcery", "Target player mills three cards.")
    private val unnerve = Cards.invent("Cubes4 Unnerving", "{2}{B}", "Sorcery", "Target player discards two cards.")
    private val recruit = Cards.invent("Cubes4 Recruiting", "{W}", "Instant", "Create a 1/1 white Soldier creature token.")
    private val ram = Cards.invent("Cubes4 Ram", "{1}{W}", "Creature — Sheep", "When this creature dies, you gain 3 life.", "2/2")
    private val warden = Cards.invent("Cubes4 Warden", "{1}{W}", "Creature — Human Cleric", "Whenever a creature dies, you gain 1 life.", "1/1")
    private val rift = Cards.invent("Cubes4 Rift", "{2}{B}", "Enchantment", "If a card would be put into an opponent's graveyard from anywhere, exile it instead.")
    private val grafter = Cards.invent("Cubes4 Grafter", "{3}{G}", "Creature — Beast", "Mutate {G} (If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. They mutate into the creature on top plus all abilities from under it.)", "4/4")
    private val crowning = Cards.invent("Cubes4 Crowning", "{W}", "Instant", "You become the monarch.")
    private val mascot = Cards.invent("Cubes4 Mascot Call", "{G}", "Instant", "Create a 3/3 green Beast creature token.")
    private val mimic = Cards.invent("Cubes4 Mimic", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val idol = Cards.invent("Cubes4 Idol", "{4}", "Artifact", "")
    private val golem = Cards.invent("Cubes4 Golem", "{3}", "Artifact Creature — Golem", "", "2/2")
    private val mirror = Cards.invent("Cubes4 Mirroring", "{1}{U}", "Sorcery", "Create a token that's a copy of target artifact.")
    private val windfall = Cards.invent("Cubes4 Windfall", "{R}", "Sorcery", "Create a Treasure token.")

    private val plusOne = CounterKind.PowerToughness(1, 1)

    private fun Scenario.revealed(): List<GameEvent.Revealed> = applied.mapNotNull { (it as? Change.Happened)?.event as? GameEvent.Revealed }
    private fun Scenario.named(ids: List<arcanum.engine.state.ObjectId>): List<String?> = ids.map { nameOf(state.objOrThrow(it)) }
    private fun Scenario.onBattlefield(player: ScenarioPlayer, name: String): Int =
        cards(name, zone = Zone.Battlefield).count { view()[it.id]?.controller == player.id }
    private fun Scenario.mutatesUnder(name: String, onto: String) {
        alice.casts(name, way = alternativeOf(name, Keyword.Mutate.Kind), target = onto)
        allPass()
        answer(Answer.Option(Mutate.UNDER))
    }

    // ---- Storm

    // CR 702.40a (every player's spells count), 707.10c, 303.4a (only a creature you control), 707.10f (token Auras), 611.3a (the bonus counts on)
    @Test
    fun stormAurasCountEachOther() = scenario(players = 3) {
        alice.battlefield(cub, ox)
        bob.battlefield(ram)
        alice.hand(spark, form)
        carol.hand(spark)
        alice.castsWithoutCosts(spark, target = "bob")
        carol.castsWithoutCosts(spark, target = "bob")
        resolveAll()
        alice.castsWithoutCosts(form, target = cub)
        resolveAll()
        may(true)
        assertEquals(setOf<TargetRef>(target(cub), target(ox)), decision<Decision.Targets>().options.toSet())
        targets(ox)
        resolveAll()
        may(false)
        for (auras in 1..3) {
            assertEquals(4 - auras, state.stack.size)
            allPass()
            assertEquals(auras, onBattlefield(alice, form))
            expect { (cub.power!! - 2) + (ox.power!! - 3) shouldBe auras * auras }
        }
        expect { cub.power shouldBe 8; ox.power shouldBe 6; bob.life shouldBe 18 }
    }

    // CR 608.3b, 608.2b: with the creature gone neither the copy nor the spell resolves: no token enters, the card goes to the graveyard
    @Test
    fun stormAurasOnAGoneCreatureDoNotEnter() = scenario {
        alice.battlefield(cub, ox)
        alice.hand(spark, form)
        bob.hand(slay)
        alice.castsWithoutCosts(spark, target = "bob")
        resolveAll()
        alice.castsWithoutCosts(form, target = cub)
        resolveAll()
        may(false)
        bob.castsWithoutCosts(slay, target = cub)
        resolveAll()
        expect {
            alice.battlefield.names shouldBe listOf(ox)
            alice.graveyard has form
            ox.power shouldBe 3
        }
    }

    // CR 702.27a, 707.10: bought back; its copy does the same, and only the card goes to the hand
    @Test
    fun stormWithBuyback() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", cub)
        bob.battlefield(ox)
        alice.hand(spark, fever)
        alice.castsWithoutCosts(spark, target = "bob")
        resolveAll()
        alice.casts(fever, kicked = 1)
        playOut()
        expect {
            cub.power shouldBe 4
            ox.power shouldBe 3
            alice.hand.names shouldBe listOf(fever)
        }
    }

    // CR 702.40a, 707.10c: the copy returns another card than the spell
    @Test
    fun stormReturnsTwoCards() = scenario {
        alice.hand(spark, gathering)
        alice.graveyard(cub, ox)
        alice.castsWithoutCosts(spark, target = "bob")
        resolveAll()
        alice.castsWithoutCosts(gathering, target = cub)
        playOut(ox)
        expect {
            alice.hand.names.toSet() shouldBe setOf(cub, ox)
            alice.graveyard.names.toSet() shouldBe setOf(spark, gathering)
        }
    }

    // ---- Ripple granted to the spells you cast

    // CR 702.60a, 608.2g: both namesakes among the four are cast free while the first is still on the Stack, and each ripples in turn
    @Test
    fun yourSpellsRipple() = scenario(players = 3) {
        alice.battlefield(pillar)
        alice.hand(cub)
        alice.library(cub, "Island", cub, "Forest", "Plains")
        alice.castsWithoutCosts(cub)
        assertEquals(2, state.stack.size)
        allPass()
        may(true)
        assertEquals(listOf<String?>(cub, "Island", cub, "Forest"), named(revealedNow()))
        playOut(cub, cub, may = false)
        expect {
            alice.battlefield.names shouldBe listOf(pillar, cub, cub, cub)
            alice.library.names.first() shouldBe "Plains"
            alice.library.names.toSet() shouldBe setOf("Plains", "Island", "Forest")
        }
    }

    /** What the open decision's step has revealed on its way to it. */
    private fun Scenario.revealedNow() = state.pending!!.reveals.flatMap { (it.event as GameEvent.Revealed).ids }

    // CR 702.60a: "you may reveal": declined, the library stays as it is. CR 702.60a, 109.5: only the spells you cast
    @Test
    fun rippleDeclinedAndNotForOthers() = scenario(players = 3) {
        alice.battlefield(pillar)
        alice.hand(cub)
        alice.library(cub, "Island", "Forest")
        bob.hand(ox)
        alice.castsWithoutCosts(cub)
        playOut(may = false)
        expect { alice.library.names shouldBe listOf(cub, "Island", "Forest") }
        assertTrue(revealed().isEmpty())
        bob.castsWithoutCosts(ox)
        expect { stack.names shouldBe listOf(ox) }
    }

    // CR 608.2h: the spell countered in response, its name still counts; fewer than four cards: all of them (CR 702.60a)
    @Test
    fun aCounteredSpellStillRipples() = scenario {
        alice.battlefield(pillar)
        alice.hand(cub)
        alice.library(cub, "Island")
        bob.hand(deny)
        alice.castsWithoutCosts(cub)
        bob.castsWithoutCosts(deny, target = cub)
        allPass()
        playOut(cub)
        expect {
            alice.graveyard.names shouldBe listOf(cub)
            onBattlefield(alice, cub) shouldBe 1
            alice.library.names shouldBe listOf("Island")
        }
    }

    // ---- The same name

    // CR 110.2a, 608.2e: every player's namesakes at once, each under its owner's control, before the spell resolves
    @Test
    fun eachPlayersNamesakesReturn() = scenario(players = 3) {
        alice.battlefield(procession)
        alice.graveyard(cub, ox)
        bob.graveyard(cub)
        bob.hand(cub)
        carol.graveyard(cub, spark)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(cub)
        allPass()
        expect { stack.names shouldBe listOf(cub) }
        listOf(alice, bob, carol).forEach { assertEquals(1, onBattlefield(it, cub), "${it.id}") }
        expect {
            alice.graveyard.names shouldBe listOf(ox)
            carol.graveyard.names shouldBe listOf(spark)
        }
    }

    // CR 608.2h, 400.7: countered in response, the spell's card is in the graveyard with the name it had, and returns too; a noncreature spell sets
    // nothing off
    @Test
    fun aCounteredCreatureSpellReturns() = scenario {
        alice.battlefield(procession)
        alice.graveyard(deny)
        bob.hand(cub)
        alice.hand(deny)
        bob.castsWithoutCosts(cub)
        alice.castsWithoutCosts(deny, target = cub)
        assertEquals(3, state.stack.size)
        resolveAll()
        expect {
            cub.zone shouldBe Zone.Battlefield
            alice.graveyard.names shouldBe listOf(deny, deny)
        }
        assertEquals(1, onBattlefield(bob, cub))
    }

    // CR 603.10a, 701.23a: the name the creature had; a token dying or an opponent's creature sets nothing off
    @Test
    fun theDeadCreaturesNamesakeIsFound() = scenario {
        alice.battlefield(recollection, cub)
        alice.hand(recruit, slay, slay)
        alice.library("Island", cub, ox)
        bob.battlefield(ox)
        bob.hand(slay)
        alice.castsWithoutCosts(recruit)
        resolveAll()
        alice.castsWithoutCosts(slay, target = "Soldier Token")
        bob.castsWithoutCosts(slay, target = ox)
        resolveAll()
        assertEquals(null, pending)
        alice.castsWithoutCosts(slay, target = cub)
        playOut(cub)
        expect {
            alice.hand.names shouldBe listOf(cub)
            alice.library.names.toSet() shouldBe setOf("Island", ox)
        }
    }

    // CR 707.2, 603.10a, 608.2h: a copy dies as the creature it was: the Ox's namesake is found, not the Mimic's
    @Test
    fun aDeadCopysNameIsTheCopiedOne() = scenario {
        alice.battlefield(recollection)
        alice.hand(mimic, slay)
        alice.library("Island", mimic, ox)
        bob.battlefield(ox)
        alice.castsWithoutCosts(mimic)
        playOut(ox)
        alice.castsWithoutCosts(slay, target = mimic)
        playOut(mimic, ox)
        expect { alice.hand.names shouldBe listOf(ox) }
    }

    // ---- Cards put on the bottom of the library instead of into the graveyard

    // CR 614.1a, 608.2n, 303.4b, 400.3: the enchanted player's resolving spell only, whoever controls the Aura; revealed, as a card everyone saw on the Stack
    @Test
    fun theEnchantedPlayersSpellsGoToTheBottom() = scenario(players = 3) {
        alice.battlefield(cycle)
        attach(cycle, "bob")
        alice.hand(spark)
        bob.hand(spark)
        carol.hand(spark)
        bob.library("Island", "Forest")
        listOf(alice, bob, carol).forEach { it.castsWithoutCosts(spark, target = "carol") }
        resolveAll()
        expect {
            carol.life shouldBe 17
            alice.graveyard has spark
            carol.graveyard has spark
            bob.graveyard.isEmpty()
            bob.library.names shouldBe listOf("Island", "Forest", spark)
        }
        val shown = revealed().single()
        assertEquals(bob.id, shown.player)
        assertEquals(listOf<String?>(spark), named(shown.ids))
        assertEquals(shown.ids, shown.public)
    }

    // CR 401.4, 701.17a, 701.20a: milled cards never reach the graveyard: their owner puts them on the bottom in the order they choose; everyone is shown them,
    // not that order
    @Test
    fun milledCardsGoToTheBottomInTheirOwnersOrder() = scenario(players = 3) {
        alice.battlefield(cycle)
        attach(cycle, "bob")
        alice.hand(erosion)
        bob.library(cub, ox, "Island", "Forest")
        alice.castsWithoutCosts(erosion, target = "bob")
        resolveAll()
        val asked = decision<Decision.ChooseObjects>()
        assertEquals(bob.id, asked.player)
        assertEquals("Order on the bottom, first on top", asked.text)
        bob.chooses("Island", cub, ox)
        expect {
            bob.library.names shouldBe listOf("Forest", "Island", cub, ox)
            bob.graveyard.isEmpty()
            alice.graveyard has erosion
        }
        val shown = revealed().single()
        assertEquals(listOf<String?>(cub, ox, "Island"), named(shown.ids))
        assertTrue(shown.public.isEmpty())
    }

    // CR 701.9c, 701.20a: discarded from a hidden hand, they are news to everyone
    @Test
    fun discardedCardsAreRevealed() = scenario {
        alice.battlefield(cycle)
        attach(cycle, "bob")
        alice.hand(unnerve)
        bob.hand(cub, ox)
        bob.library("Forest")
        alice.castsWithoutCosts(unnerve, target = "bob")
        resolveAll()
        bob.chooses(ox, cub)
        expect { bob.library.names shouldBe listOf("Forest", ox, cub) }
        assertEquals(setOf<String?>(cub, ox), named(revealed().single().ids).toSet())
        assertTrue(revealed().single().public.isEmpty())
    }

    // CR 400.3, 614.6, 700.4: a creature Bob owns and Alice controls goes to Bob's library and never died; his token isn't a card and dies
    @Test
    fun aCreatureCardDoesNotDieButATokenDoes() = scenario(players = 3) {
        alice.battlefield(cycle)
        attach(cycle, "bob")
        bob.battlefield(ram)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(ram), duration = Duration.Indefinitely)
        bob.library("Forest")
        bob.hand(recruit)
        carol.battlefield(warden)
        carol.hand(slay, slay)
        carol.castsWithoutCosts(slay, target = ram)
        resolveAll()
        expect {
            bob.library.names shouldBe listOf("Forest", ram)
            listOf(alice.life, bob.life, carol.life) shouldBe listOf(20, 20, 20)
        }
        bob.castsWithoutCosts(recruit)
        resolveAll()
        carol.castsWithoutCosts(slay, target = "Soldier Token")
        resolveAll()
        expect { carol.life shouldBe 21 }
    }

    // CR 614.1a, 603.10a: on its own owner it goes to the bottom of their library itself
    @Test
    fun theAuraItselfGoesToTheBottom() = scenario {
        alice.battlefield(cycle)
        attach(cycle, "alice")
        alice.library("Forest")
        bob.hand(unravel)
        bob.castsWithoutCosts(unravel, target = cycle)
        resolveAll()
        expect {
            alice.library.names shouldBe listOf("Forest", cycle)
            bob.graveyard has unravel
        }
    }

    // CR 616.1: between this and an effect that exiles it, the permanent's controller chooses, not the enchanted player
    @Test
    fun theControllerChoosesAmongReplacements() = scenario(players = 3) {
        alice.battlefield(cycle)
        attach(cycle, "bob")
        bob.battlefield(ox)
        effect(alice, Mechanic.ControlledBy(Players.You), on = listOf(ox), duration = Duration.Indefinitely)
        carol.battlefield(rift)
        carol.hand(slay)
        carol.castsWithoutCosts(slay, target = ox)
        resolveAll()
        val open = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, open.player)
        answer(Answer.Replacement(open.options.first { it.source == card(cycle) }.index))
        expect { bob.library.names shouldBe listOf(ox) }
    }

    // CR 731.3a, 401.4: the cards of a merged permanent are put there in the order their owner chooses; everyone saw both
    @Test
    fun aMergedPermanentsCardsAreArranged() = listOf(listOf(cub, grafter), listOf(grafter, cub)).forEach { order ->
        scenario {
            alice.battlefield(cycle, "Forest", cub)
            attach(cycle, "alice")
            alice.hand(grafter)
            alice.library("Island")
            bob.hand(slay)
            fun itsCard(id: ObjectId) = (id as ObjectId.Card).card
            val wanted = order.map { itsCard(card(it)) }
            mutatesUnder(grafter, onto = cub)
            bob.castsWithoutCosts(slay, target = cub)
            resolveAll()
            val offered = decision<Decision.ChooseObjects>().options
            assertEquals(wanted.toSet(), offered.map(::itsCard).toSet())
            answer(Answer.Objects(wanted.map { c -> offered.first { itsCard(it) == c } }))
            expect { alice.library.names shouldBe listOf("Island") + order }
            val shown = revealed().single()
            assertEquals(setOf<String?>(cub, grafter), named(shown.ids).toSet())
            assertEquals(shown.ids.toSet(), shown.public.toSet())
        }
    }

    // CR 731.3e, 108.2b: of a token with a card under it only the card goes to the library; the token dies
    @Test
    fun theCardUnderATokenGoesToTheBottom() = scenario(players = 3) {
        alice.battlefield(cycle, "Forest")
        attach(cycle, "alice")
        alice.hand(mascot, grafter)
        alice.library("Island")
        bob.battlefield(warden)
        bob.hand(slay)
        alice.castsWithoutCosts(mascot)
        resolveAll()
        mutatesUnder(grafter, onto = "Beast Token")
        bob.castsWithoutCosts(slay, target = "Beast Token")
        resolveAll()
        expect {
            alice.library.names.takeLast(1) shouldBe listOf(grafter)
            alice.graveyard.isEmpty()
            bob.life shouldBe 21
        }
        assertEquals(listOf<String?>(grafter), named(revealed().last().ids))
    }

    // CR 708.9: a face-down permanent is revealed as it leaves, once, and nobody knew it before
    @Test
    fun aFaceDownCreatureIsRevealedOnce() = scenario {
        alice.battlefield(cycle)
        attach(cycle, "bob")
        bob.battlefield(ox, faceDown = true)
        alice.hand(slay)
        alice.castsWithoutCosts(slay, target = ox)
        resolveAll()
        expect { bob.library.names shouldBe listOf(ox) }
        assertEquals(listOf<String?>(ox), named(revealed().single().ids))
        assertTrue(revealed().single().public.isEmpty())
    }

    // ---- The monarch's graveyard

    // CR 726.1, 603.4: only while you're the monarch; each creature of yours that dies drains every opponent
    @Test
    fun theMonarchGetsACreatureBack() = listOf(true, false).forEach { monarch ->
        scenario(players = 3) {
            alice.battlefield(cub)
            alice.hand(homage, slay)
            bob.hand(crowning)
            alice.library("Island", "Island")
            alice.castsWithoutCosts(homage)
            resolveAll()
            assertTrue(Designation.Monarch in state.player(alice.id).designations)
            alice.castsWithoutCosts(slay, target = cub)
            resolveAll()
            expect { listOf(alice.life, bob.life, carol.life) shouldBe listOf(21, 19, 19) }
            if (!monarch) { bob.castsWithoutCosts(crowning); resolveAll() }
            advanceTo(TurnStep.End)
            playOut(cub)
            if (monarch) assertTrue(cub in state.player(alice.id).hand.map { nameOf(state.objOrThrow(it)) })
            else assertFalse(state.player(alice.id).hand.isNotEmpty())
        }
    }

    // ---- The permanent exiled this way

    // CR 608.2c, 202.3: a counter for each point of the exiled artifact's mana value
    @Test
    fun countersForTheExiledArtifact() = scenario {
        alice.battlefield(cub)
        alice.hand(encroachment)
        bob.battlefield(idol)
        alice.castsWithoutCosts(encroachment, targets = listOf(idol, cub))
        resolveAll()
        expect {
            idol.zone shouldBe Zone.Exile
            cub.counters(plusOne) shouldBe 4
        }
    }

    // CR 109.2, 608.2i, 202.3b: a token isn't a card, but it was the permanent exiled: a copy has the copied mana value, a Treasure 0
    @Test
    fun countersForAnExiledToken() = scenario {
        alice.battlefield(cub, ox)
        alice.hand(mirror, windfall, encroachment, encroachment)
        bob.battlefield(golem)
        alice.castsWithoutCosts(windfall)
        resolveAll()
        alice.castsWithoutCosts(encroachment, targets = listOf("Treasure Token", ox))
        resolveAll()
        alice.castsWithoutCosts(mirror, target = golem)
        resolveAll()
        // the original, in the graveyard by now, leaves the token the only Golem on the battlefield
        move(golem, Zone.Graveyard)
        alice.castsWithoutCosts(encroachment, targets = listOf(golem, cub))
        resolveAll()
        assertEquals(0, cards(golem, zone = Zone.Battlefield).size)
        expect {
            ox.counters(plusOne) shouldBe 0
            cub.counters(plusOne) shouldBe 3
        }
    }

    // CR 608.2b: with either target gone the rest still happens: nothing exiled, X is 0; no creature, the artifact is exiled all the same
    @Test
    fun oneTargetGone() = listOf(true, false).forEach { artifactGone ->
        scenario {
            alice.battlefield(cub)
            alice.hand(encroachment)
            bob.battlefield(idol)
            bob.hand(slay)
            alice.castsWithoutCosts(encroachment, targets = listOf(idol, cub))
            if (artifactGone) move(idol, Zone.Graveyard) else bob.castsWithoutCosts(slay, target = cub)
            resolveAll()
            if (artifactGone) expect { idol.zone shouldBe Zone.Graveyard; cub.counters(plusOne) shouldBe 0 }
            else expect { idol.zone shouldBe Zone.Exile; cub.zone shouldBe Zone.Graveyard }
        }
    }

    // CR 115.3: an artifact creature you control can be both targets: exiled, it gets nothing
    @Test
    fun oneArtifactCreatureIsBothTargets() = scenario {
        alice.battlefield(golem, cub)
        alice.hand(encroachment)
        alice.castsWithoutCosts(encroachment, targets = listOf(golem, golem))
        resolveAll()
        expect {
            golem.zone shouldBe Zone.Exile
            cub.counters(plusOne) shouldBe 0
        }
    }
}
