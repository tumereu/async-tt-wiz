package arcanum.engine.sets.m15

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.input.Attack
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

/** M15 chunk 10, played: a random discard, every graveyard's creatures, draws by triggers and colors, creatures entering without triggers, the
 * Slivers' shared abilities, convoke for artifact spells, and life for creatures. The cards are invented, with the real cards' oracle text. */
class M15Chunk10DiscardDrawGrantsLifeScenariosTest {
    private val cat = Cards.invent("Ashen Cat", "{1}{B}", "Creature — Zombie Cat", "When this creature dies, target opponent discards a card at random.", "1/1")
    private val selvara = Cards.invent("Selvara Voss", "{3}{B}{B}", "Legendary Planeswalker — Selvara", """
        [+1]: Target player discards a card.
        [−2]: Search your library for a card, then shuffle and put that card on top.
        [−8]: Put all creature cards from all graveyards onto the battlefield under your control.
    """.trimIndent(), loyalty = "5")
    private val herald = Cards.invent("Pack Herald", "{4}{G}", "Creature — Beast",
        "Whenever another creature you control with power 3 or greater enters, you may draw a card.", "4/4")
    private val reports = Cards.invent("Battlefield Reports", "{1}{U}", "Enchantment", "Whenever you attack with two or more creatures, draw a card.")
    private val tidelit = Cards.invent("Avatar of the Tidelit City", "{4}{U}{U}", "Creature — Avatar", """
        Flying
        {5}{U}{U}: Draw a card for each color among permanents you control.
        {5}{U}{U}, Exile this card from your graveyard: Draw a card for each color among permanents you control.
    """.trimIndent(), "6/6")
    private val gryff = Cards.invent("Stillwing Gryff", "{2}{W}", "Creature — Hippogriff", "Flash\nFlying\nCreatures entering don't cause abilities to trigger.", "2/1")
    private val snarling = Cards.invent("Snarling Sliver", "{2}{R}", "Creature — Sliver", "Sliver creatures you control have menace.", "2/2")
    private val overqueen = Cards.invent("Sliver Overqueen", "{W}{U}{B}{R}{G}", "Legendary Creature — Sliver", "Sliver creatures you control have indestructible.", "5/5")
    private val blightbite = Cards.invent("Blightbite Sliver", "{1}{G}", "Creature — Sliver", "Sliver creatures you control have deathtouch.", "1/1")
    private val artificer = Cards.invent("Master Artificer", "{1}{U}", "Creature — Vedalken Artificer", "Artifact spells you cast have convoke.", "1/3")
    private val binding = Cards.invent("Binding Sliver", "{5}{W}", "Creature — Sliver",
        "Sliver creatures you control have \"When this creature enters, you may exile target creature an opponent controls until this creature leaves the battlefield.\"", "3/3")
    private val gather = Cards.invent("Gather the Faithful", "{3}{W}", "Instant", "Target player gains 2 life for each creature on the battlefield.")
    private val keepsake = Cards.invent("Grim Keepsake", "{1}", "Artifact", "Whenever a creature card is put into an opponent's graveyard from anywhere, you gain 1 life.")

    private val hatchling = Cards.invent("Sorghum Hatchling", "{G}", "Creature — Sliver", pt = "1/1")
    private val stray = Cards.invent("Sorghum Stray", "{G}", "Creature — Sliver", pt = "1/1")
    private val ox = Cards.invent("Sorghum Ox", "{3}{G}", "Creature — Ox", pt = "2/4")
    private val hawk = Cards.invent("Sorghum Hawk", "{W}", "Creature — Bird", "Flying", "1/1")
    private val dryad = Cards.invent("Sorghum Dryad", "{G}{W}", "Creature — Dryad", pt = "2/2")
    private val sprouter = Cards.invent("Sorghum Sprouter", "{2}{G}", "Creature — Plant", "This creature enters with a +1/+1 counter on it.", "2/2")
    private val scribe = Cards.invent("Sorghum Scribe", "{1}{U}", "Creature — Human Wizard", "When this creature enters, draw a card.", "1/1")
    private val altar = Cards.invent("Sorghum Altar", "{1}{W}", "Enchantment", "Whenever a creature enters, you gain 1 life.")
    private val furrow = Cards.invent("Sorghum Furrow", "{1}{G}", "Enchantment", "Whenever a land you control enters, you gain 1 life.")
    private val mask = Cards.invent("Sorghum Mask", "{1}{U}", "Artifact")
    private val golem = Cards.invent("Sorghum Golem", "{2}", "Artifact Creature — Golem", pt = "2/2")
    private val hymn = Cards.invent("Sorghum Hymn", "{1}{U}", "Sorcery", "You gain 3 life.")
    private val verdict = Cards.invent("Sorghum Verdict", "{0}", "Instant", "Destroy target creature.")
    private val lapse = Cards.invent("Sorghum Lapse", "{0}", "Sorcery", "Target player discards a card.")
    private val erosion = Cards.invent("Sorghum Erosion", "{0}", "Sorcery", "Target player mills two cards.")
    private val calling = Cards.invent("Sorghum Calling", "{0}", "Sorcery", "Create a 1/1 green Elf creature token.")
    private val sway = Cards.invent("Sorghum Sway", "{0}", "Sorcery", "Gain control of target creature until end of turn.")

    private fun lands(name: String, count: Int): Array<String> = Array(count) { name }
    private fun Scenario.libraries(cards: Int = 6) = players.forEach { it.library(*lands("Swamp", cards)) }

    // CR 701.9b: the card is random, not its owner's choice
    @Test
    fun theCatsDeathTakesARandomCard() = scenario(players = 3) {
        random({ _ -> Answer.RandomObjects(listOf(card("Swamp", owner = carol))) })
        alice.battlefield(cat)
        alice.hand(verdict)
        bob.hand("Forest")
        carol.hand("Island", "Swamp", "Plains")
        alice.casts(verdict, target = cat)
        playOut("carol")
        expect {
            carol.graveyard has "Swamp"
            carol.hand.size shouldBe 2
            bob.hand.size shouldBe 1
        }
    }

    // CR 701.24a: shuffled first, then the card on top
    @Test
    fun selvaraPutsAnyCardOnTop() = scenario {
        alice.battlefield(selvara, counters = listOf(CounterKind.Loyalty to 5))
        alice.library(*lands("Swamp", 5), "Forest", "Island")
        alice.activates(selvara, ability = 1)
        playOut("Forest")
        expect {
            selvara.loyalty shouldBe 3
            alice.library.size shouldBe 7
            alice.library.names.first() shouldBe "Forest"
        }
    }

    // CR 110.2a, 404.2: from each player's graveyard, creature cards only, all under Alice's control
    @Test
    fun selvaraRaisesEveryGraveyard() = scenario(players = 3) {
        alice.battlefield(selvara, counters = listOf(CounterKind.Loyalty to 8))
        alice.graveyard(ox)
        bob.graveyard(hawk, hymn)
        carol.graveyard(golem, "Forest")
        alice.activates(selvara, ability = 2)
        resolveAll()
        expect {
            for (raised in listOf(ox, hawk, golem)) {
                raised.zone shouldBe Zone.Battlefield
                raised.controller shouldBe alice.id
            }
            bob.graveyard has hymn
            carol.graveyard has "Forest"
            alice.graveyard has selvara
        }
    }

    // CR 603.6a, 614.12: the power it has as it enters, its counter included; not itself, not a creature of power 2
    @Test
    fun theHeraldDrawsForBigCreatures() = scenario {
        alice.hand(herald, ox, sprouter)
        alice.library("Island", "Island")
        alice.castsWithoutCosts(herald)
        resolveAll()
        alice.castsWithoutCosts(ox)
        resolveAll()
        assertNull(pending)
        expect { alice.library.size shouldBe 2 }
        alice.castsWithoutCosts(sprouter)
        playOut()
        expect { alice.library.size shouldBe 1 }
    }

    // CR 508.3d: the attack as a whole, whichever players are attacked; one creature isn't enough
    @Test
    fun theReportsCountTheWholeAttack() {
        for (both in listOf(true, false)) scenario(players = 3) {
            libraries()
            alice.battlefield(reports, ox, dryad)
            advanceTo(TurnStep.DeclareAttackers)
            val before = alice.library.size
            perform(Input.DeclareAttackers(alice.id, listOf(Attack(card(ox), TargetRef.Player(bob.id)), Attack(card(dryad), TargetRef.Player(carol.id)))
                .take(if (both) 2 else 1)))
            resolveAll()
            assertEquals(if (both) 1 else 0, before - alice.library.size)
        }
    }

    // CR 105.2, 608.2h: each color once, a multicolored creature both of its colors, colorless none; from the graveyard its own blue is gone
    @Test
    fun theTidelitAvatarDrawsForEachColor() {
        for (zone in listOf(Zone.Battlefield, Zone.Graveyard)) scenario {
            libraries()
            alice.battlefield(hawk, dryad, golem, *lands("Island", 7))
            if (zone == Zone.Battlefield) alice.battlefield(tidelit) else alice.graveyard(tidelit)
            bob.battlefield(cat)
            perform(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().single { it.source == card(tidelit) })
            playOut()
            expect {
                alice.hand.size shouldBe if (zone == Zone.Battlefield) 3 else 2
                tidelit.zone shouldBe if (zone == Zone.Battlefield) Zone.Battlefield else Zone.Exile
            }
        }
    }

    // CR 603.2, 603.6a: no ability triggers on a creature entering, its own, another's or either player's; a land entering still triggers
    @Test
    fun theGryffSilencesEveryCreatureEntering() = scenario {
        libraries()
        alice.battlefield(gryff, altar, furrow)
        alice.hand(scribe, calling, "Forest")
        bob.battlefield(Cards.invent("Sorghum Shrine", "{1}{W}", "Enchantment", "Whenever a creature an opponent controls enters, you gain 1 life."))
        alice.castsWithoutCosts(scribe)
        resolveAll()
        alice.castsWithoutCosts(calling)
        resolveAll()
        expect {
            alice.library.size shouldBe 6
            alice.life shouldBe 20
            bob.life shouldBe 20
        }
        alice.plays("Forest")
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    // CR 603.6a, 701.7a: a creature token enters without triggers, but it is still created; without the Gryff both happen
    @Test
    fun theGryffSilencesATokensEnteringNotItsCreation() {
        val kiln = Cards.invent("Sorghum Kiln", "{1}{R}", "Enchantment", "Whenever you create a token, you gain 3 life.")
        for (silenced in listOf(true, false)) scenario(players = 3) {
            alice.battlefield(altar, kiln)
            if (silenced) carol.battlefield(gryff)
            alice.hand(calling)
            alice.castsWithoutCosts(calling)
            resolveAll()
            expect { alice.life shouldBe if (silenced) 23 else 24 }
        }
    }

    // CR 603.6a: the Gryff is there as it enters, so it silences its own entering; CR 603.3: a trigger already on the Stack is not undone
    @Test
    fun theGryffComesTooLateForATriggerOnTheStack() = scenario {
        libraries()
        alice.battlefield(altar)
        alice.hand(gryff)
        bob.hand(scribe)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(scribe)
        resolve()
        bob.passes()
        alice.castsWithoutCosts(gryff)
        resolveAll()
        expect {
            gryff.zone shouldBe Zone.Battlefield
            bob.hand.size shouldBe 1
            alice.life shouldBe 21
        }
    }

    // CR 613.1f: each Sliver creature its controller controls, the givers too, and nobody else's
    @Test
    fun theSliversShareTheirAbilities() = scenario {
        alice.battlefield(snarling, overqueen, blightbite, hatchling, ox)
        bob.battlefield(stray, dryad)
        alice.hand(verdict)
        val shared = listOf(Keyword.Menace.kind, Keyword.Indestructible.kind, Keyword.Deathtouch.kind)
        expect {
            for (kind in shared) {
                for (sliver in listOf(snarling, overqueen, blightbite, hatchling)) sliver hasKeyword kind
                for (other in listOf(ox, stray)) other lacksKeyword kind
            }
        }
        alice.casts(verdict, target = hatchling)
        resolveAll()
        expect { hatchling.zone shouldBe Zone.Battlefield }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(hatchling)
        advanceTo(TurnStep.DeclareBlockers)
        assertFails { bob.blocks(dryad to hatchling) }
    }

    // CR 702.51a, 302.6: a creature that just came may be tapped; the blue one pays {U}; a noncreature and a creature artifact alike
    @Test
    fun theArtificersCreaturesPayForArtifacts() = scenario {
        alice.battlefield(artificer, ox, hawk, dryad, sick = true)
        alice.hand(mask, golem)
        alice.casts(mask, paying = listOf(ox, artificer))
        resolveAll()
        alice.casts(golem, paying = listOf(hawk, dryad))
        resolveAll()
        expect {
            mask.zone shouldBe Zone.Battlefield
            golem.zone shouldBe Zone.Battlefield
            for (tapped in listOf(artificer, ox, hawk, dryad)) tapped.tapped shouldBe true
        }
    }

    // CR 702.51a: a spell that isn't an artifact has no convoke
    @Test
    fun theArtificerHelpsNoOtherSpell() = scenario {
        alice.battlefield(artificer, ox)
        alice.hand(hymn)
        assertFails { alice.casts(hymn, paying = listOf(artificer, ox)) }
    }

    // CR 610.3: until the Sliver that entered leaves, not the one that gave it the ability; CR 610.3c: back under its owner's control
    @Test
    fun theExileLastsAsLongAsTheSliverThatEntered() = scenario(players = 3) {
        alice.battlefield(binding)
        alice.hand(hatchling, verdict, verdict)
        carol.battlefield(ox)
        bob.battlefield(dryad)
        alice.castsWithoutCosts(hatchling)
        playOut(ox)
        expect { carol.exile has ox }
        alice.castsWithoutCosts(verdict, target = binding)
        resolveAll()
        expect {
            alice.graveyard has binding
            carol.exile has ox
        }
        alice.castsWithoutCosts(verdict, target = hatchling)
        resolveAll()
        expect {
            carol.battlefield has ox
            ox.controller shouldBe carol.id
        }
    }

    // CR 610.3a: the Sliver gone before its trigger resolves, nothing is exiled
    @Test
    fun aSliverGoneFirstExilesNothing() = scenario {
        alice.battlefield(binding)
        alice.hand(hatchling)
        bob.battlefield(ox, dryad)
        bob.hand(verdict)
        alice.castsWithoutCosts(hatchling)
        resolveAll()
        targets(ox)
        alice.passes()
        bob.castsWithoutCosts(verdict, target = hatchling)
        playOut()
        expect { bob.battlefield has ox }
    }

    // CR 603.6a: it has its own ability as it enters
    @Test
    fun theBindingSliverExilesForItself() = scenario {
        alice.hand(binding)
        bob.battlefield(ox, dryad)
        alice.castsWithoutCosts(binding)
        playOut(ox)
        expect {
            bob.exile has ox
            bob.battlefield has dryad
        }
    }

    // CR 608.2h: every player's creatures, as the spell resolves
    @Test
    fun theFaithfulAreCountedOnEverySide() = scenario(players = 3) {
        alice.battlefield(ox, reports)
        bob.battlefield(dryad)
        carol.battlefield(hawk, golem)
        alice.hand(gather)
        alice.castsWithoutCosts(gather, target = "carol")
        resolveAll()
        expect {
            carol.life shouldBe 28
            alice.life shouldBe 20
        }
    }

    // CR 603.6c, 111.7, 404.2: a creature card of an opponent from battlefield, hand or library; no token, no land, not your own; it goes to its
    // owner's graveyard whoever controlled it
    @Test
    fun theKeepsakeRemembersOpponentsCreatures() = scenario(players = 3) {
        alice.battlefield(keepsake, dryad)
        bob.battlefield(ox)
        bob.hand(calling, verdict)
        carol.hand(golem)
        carol.library(hawk, "Forest")
        alice.hand(sway, lapse, erosion, verdict, verdict)
        alice.castsWithoutCosts(lapse, target = "carol")
        resolveAll()
        expect { alice.life shouldBe 21 }
        alice.castsWithoutCosts(erosion, target = "carol")
        resolveAll()
        expect {
            carol.graveyard.size shouldBe 3
            alice.life shouldBe 22
        }
        alice.castsWithoutCosts(verdict, target = dryad)
        resolveAll()
        expect { alice.life shouldBe 22 }
        alice.castsWithoutCosts(sway, target = ox)
        resolveAll()
        alice.castsWithoutCosts(verdict, target = ox)
        resolveAll()
        expect {
            bob.graveyard has ox
            alice.life shouldBe 23
        }
        bob.castsWithoutCosts(calling)
        resolveAll()
        bob.castsWithoutCosts(verdict, target = "Elf Token")
        resolveAll()
        expect { alice.life shouldBe 23 }
    }
}
