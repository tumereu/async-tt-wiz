package arcanum.engine.sets.avr

import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Avacyn Restored chunk 03b in play: the invented names carry the oracle text of Primal Surge, Fettergeist, Bruna, Light of Alabaster, Burn at the Stake
 * and Herald of War; and an effect that prevents part of the damage and does something more (CR 615.5).
 */
class AvrChunk03bRepeatsAndCostsScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val outpouring = Cards.invent("Wildroot Outpouring", "{8}{G}{G}", "Sorcery",
        "Exile the top card of your library. If it's a permanent card, you may put it onto the battlefield. If you do, repeat this process.")
    private val gheist = Cards.invent("Chainrattle Gheist", "{2}{U}", "Creature — Spirit", """
        Flying
        At the beginning of your upkeep, sacrifice this creature unless you pay {1} for each other creature you control.
    """, "3/4")
    private val brannic = Cards.invent("Brannic, Glow of Marble", "{3}{W}{W}{U}", "Legendary Creature — Angel", """
        Flying, vigilance
        Whenever Brannic attacks or blocks, you may attach to it any number of Auras on the battlefield and you may put onto the battlefield attached to it any number of Aura cards that could enchant it from your graveyard and/or hand.
    """, "5/5")
    private val torches = Cards.invent("Torches of the Mob", "{2}{R}{R}{R}", "Sorcery", """
        As an additional cost to cast this spell, tap any number of untapped creatures you control.
        Torches of the Mob deals damage to any target equal to three times the number of creatures tapped this way.
    """)
    private val trumpeter = Cards.invent("Trumpeter of the Charge", "{3}{W}{W}", "Creature — Angel", """
        Flying
        Whenever this creature attacks, put a +1/+1 counter on it.
        Angel spells and Human spells you cast cost {1} less to cast for each +1/+1 counter on this creature.
    """, "3/3")

    private val ox = Cards.invent("Fenland Ox B03", "{2}{G}", "Creature — Ox", "", "3/3")
    private val wolf = Cards.invent("Fenland Wolf B03", "{1}{G}", "Creature — Wolf", "", "2/2")
    private val rook = Cards.invent("Fenland Rook B03", "{W}", "Creature — Bird", "Flying", "1/1")
    private val cantor = Cards.invent("Lamplit Cantor B03", "{1}{G}", "Creature — Elf Cleric", "When this creature enters, you gain 1 life.", "1/1")
    private val warden = Cards.invent("Gatekeeping Warden B03", "{1}{W}", "Creature — Dwarf", "If a nontoken creature would enter and it wasn't cast, exile it instead.", "2/2")
    private val squire = Cards.invent("Lamplit Squire B03", "{2}{W}", "Creature — Human Soldier", "", "2/2")
    private val exalted = Cards.invent("Exalted Votary B03", "{3}{W}", "Creature — Angel Human", "", "3/3")
    private val seraph = Cards.invent("Pewter Seraph B03", "{1}{W}{W}", "Creature — Angel", "", "2/2")
    private val reckoning = Cards.invent("Moorland Reckoning B03", "{B}", "Instant", "Destroy target creature.")
    private val echo = Cards.invent("Doubled Echo B03", "{U}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val scorch = Cards.invent("Measured Scorch B03", "{X}{R}", "Sorcery", "Measured Scorch B03 deals X damage to target player.")

    private val mantle = Cards.invent("Gilt Mantle B03", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +1/+1.")
    private val burden = Cards.invent("Leaden Burden B03", "{B}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets -0/-1.")
    private val fervor = Cards.invent("Cinder Fervor B03", "{R}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +2/+0.")
    private val bark = Cards.invent("Ironbark Hide B03", "{G}", "Enchantment — Aura", "Enchant creature\nEnchanted creature gets +0/+3.")
    private val jealous = Cards.invent("Jealous Crown B03", "{W}", "Enchantment — Aura", "Enchant creature you control\nEnchanted creature gets +1/+0.")
    private val bloom = Cards.invent("Furrow Bloom B03", "{G}", "Enchantment — Aura", "Enchant land\nEnchanted land has \"{T}: Add two mana of any one color.\"")
    private val coolness = Cards.invent("Cloak of Coolness B03", "{W}", "Enchantment — Aura", "Enchant creature\nEnchanted creature has protection from red.")

    private fun Scenario.offered(): List<String?> = decision<Decision.ChooseObjects>().options.map { nameOf(state.objOrThrow(it)) }.sortedBy { it }
    private fun Scenario.hostOf(name: String): String? = state.objOrThrow(card(name, zone = Zone.Battlefield)).attachedTo?.let { to -> nameOf(state.objOrThrow((to as arcanum.engine.state.TargetRef.Object).id)) }
    private fun Scenario.canCast(player: ScenarioPlayer, name: String): Boolean = Engine.options(state, player.id).any { it is Input.Cast && nameOf(state.objOrThrow(it.card)) == name }

    // ---- Primal Surge

    /** Alice casts the Outpouring over a library of [library] and it starts to resolve. */
    private fun Scenario.pours(vararg library: String) {
        alice.library(*library)
        alice.hand(outpouring)
        alice.castsWithoutCosts(outpouring)
        allPass()
    }

    // CR 608.2c, 305.4: a land and a creature are put there, one after the other; the instant stays exiled and ends it, though the run before did it;
    // CR 603.3: what triggered waits until the spell has resolved
    @Test
    fun outpouringGoesOnUntilACardThatIsntAPermanentCard() = scenario {
        pours("Forest", cantor, reckoning, ox)
        // what was exiled is there for the players to see while it is asked about, and so is what was put there before
        expect { alice.exile has "Forest" }
        may(true)
        expect {
            alice.battlefield has "Forest"
            alice.exile has cantor
        }
        may(true)
        assertNull(pending)
        assertEquals(1, state.stack.size)
        expect {
            alice.battlefield has cantor
            alice.exile has reckoning
            alice.library.names shouldBe listOf(ox)
            alice.graveyard has outpouring
            alice.life shouldBe 20
        }
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    // CR 118.12: a declined card stays exiled and nothing more is exiled
    @Test
    fun outpouringStopsWhenDeclined() = scenario {
        pours("Forest", ox, wolf)
        may(true)
        may(false)
        assertNull(pending)
        expect {
            alice.battlefield has "Forest"
            alice.exile has ox
            alice.library.names shouldBe listOf(wolf)
        }
    }

    // CR 608.2c, 609.3: with no card left to exile there is nothing to put there, so it ends; an empty library alone loses nothing (CR 704.5b)
    @Test
    fun outpouringMayEmptyTheLibrary() = scenario {
        pours("Forest", ox, wolf)
        repeat(3) { may(true) }
        assertNull(pending)
        expect {
            alice.battlefield has ox
            alice.battlefield has wolf
            alice.library.names shouldBe emptyList()
            alice.life shouldBe 20
        }
    }

    // CR 303.4g, 608.2d: an Aura with nothing to enchant would stay in exile, so it isn't asked about and the process ends
    @Test
    fun outpouringStopsAtAnAuraWithNothingToEnchant() = scenario {
        pours("Forest", mantle, ox)
        may(true)
        assertNull(pending)
        expect {
            alice.exile has mantle
            alice.library.names shouldBe listOf(ox)
        }
    }

    // CR 303.4f: with a creature put there before, its controller chooses what it enchants as it enters, and the process goes on
    @Test
    fun outpouringPutsAnAuraOnACreaturePutThereBefore() = scenario {
        pours(wolf, mantle, ox, reckoning)
        may(true)
        may(true)
        if (pending is Decision.ChooseObjects) alice.chooses(wolf)
        may(true)
        assertNull(pending)
        assertEquals(wolf, hostOf(mantle))
        expect {
            alice.battlefield has ox
            alice.exile has reckoning
        }
    }

    // CR 118.12, 614.6: "if you do" asks whether you chose to put it there, whatever happened instead: exiled again, and the process repeats
    @Test
    fun outpouringGoesOnWhenThePutIsReplaced() = scenario {
        bob.battlefield(warden)
        pours(ox, "Forest", reckoning)
        may(true)
        may(true)
        assertNull(pending)
        expect {
            alice.exile has ox
            alice.battlefield has "Forest"
            alice.exile has reckoning
        }
    }

    // ---- Fettergeist

    private fun Scenario.gheistUpkeep(lands: Int, vararg others: String) {
        alice.battlefield(gheist, *others)
        repeat(lands) { alice.battlefield("Island") }
        players.forEach { it.library("Island", "Island") }
        turn(number = 4, step = TurnStep.Upkeep)
        beginStep(TurnStep.Upkeep)
        resolveAll()
    }
    private fun Scenario.tappedLands(): Int = cards("Island", zone = Zone.Battlefield).count { it.tapped }

    // CR 608.2h, 109.5: {1} for each of Alice's two other creatures, not for Bob's or Carol's (3 players)
    @Test
    fun gheistStaysForOneManaForEachOtherCreature() = scenario(players = 3) {
        bob.battlefield(rook)
        carol.battlefield(rook, seraph)
        gheistUpkeep(3, ox, wolf)
        may(true)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        assertNull(pending)
        assertEquals(2, tappedLands())
        expect { alice.battlefield has gheist }
    }

    // CR 118.12a
    @Test
    fun gheistIsSacrificedWhenDeclined() = scenario {
        gheistUpkeep(3, ox, wolf)
        may(false)
        assertEquals(0, tappedLands())
        expect { alice.graveyard has gheist }
    }

    // CR 118.3: one land doesn't pay {2}, nor part of it
    @Test
    fun gheistIsSacrificedWhenItCantBePaid() = scenario {
        gheistUpkeep(1, ox, wolf)
        if (pending != null) may(true)
        assertEquals(0, tappedLands())
        expect { alice.graveyard has gheist }
    }

    // CR 118.5: alone it costs {0}, which is paid without mana
    @Test
    fun gheistAloneStaysForNothing() = scenario {
        gheistUpkeep(0)
        may(true)
        assertNull(pending)
        expect { alice.battlefield has gheist }
    }

    // CR 608.2h: counted as it resolves: one of the two others has died by then
    @Test
    fun gheistCountsAsItResolves() = scenario {
        alice.battlefield(gheist, ox, wolf, "Island")
        alice.hand(reckoning)
        players.forEach { it.library("Island", "Island") }
        turn(number = 4, step = TurnStep.Upkeep)
        beginStep(TurnStep.Upkeep)
        while (state.stack.isEmpty()) allPass()
        alice.castsWithoutCosts(reckoning, target = wolf)
        resolveAll()
        may(true)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        assertEquals(1, tappedLands())
        expect { alice.battlefield has gheist }
    }

    // ---- Bruna, Light of Alabaster

    private fun Scenario.brannicAttacks(defender: String = "bob") {
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brannic, defender = defender)
        resolveAll()
    }

    // CR 701.3c, 303.4e: Auras on any creature move to her, Bob keeping control of his, whatever hexproof says (CR 115.10a); CR 303.4f: then Aura cards
    // from her controller's hand and graveyard enter attached to her (3 players)
    @Test
    fun brannicGathersAurasFromEverywhere() = scenario(players = 3) {
        alice.battlefield(brannic, ox, mantle)
        bob.battlefield(wolf, burden)
        carol.battlefield(rook)
        attach(mantle, ox)
        attach(burden, wolf)
        alice.hand(fervor, reckoning)
        alice.graveyard(bark, ox)
        carol.graveyard(coolness)
        brannicAttacks("carol")
        assertEquals(listOf<String?>(mantle, burden).sortedBy { it }, offered())
        alice.chooses(mantle, burden)
        assertEquals(listOf<String?>(fervor, bark).sortedBy { it }, offered())
        alice.chooses(fervor, bark)
        assertNull(pending)
        listOf(mantle, burden, fervor, bark).forEach { assertEquals(brannic, hostOf(it), it) }
        assertEquals(bob.id, view()[card(burden)]?.controller)
        expect {
            brannic.power shouldBe 8
            brannic.toughness shouldBe 8
            ox.power shouldBe 3
        }
    }

    // CR 303.4i, 701.3b, 109.5: "enchant land", Bob's "enchant creature you control" and cards that aren't Auras aren't offered; choosing none of those on
    // the battlefield still leaves the second choice (CR 608.2c)
    @Test
    fun brannicIsOfferedOnlyWhatCanEnchantHer() = scenario {
        alice.battlefield(brannic, "Forest", ox, bloom, mantle)
        bob.battlefield(wolf, jealous)
        attach(bloom, "Forest")
        attach(mantle, ox)
        attach(jealous, wolf)
        alice.hand(bloom, fervor, rook)
        brannicAttacks()
        assertEquals(listOf<String?>(mantle), offered())
        answer(Answer.Objects(emptyList()))
        assertEquals(listOf<String?>(fervor), offered())
        alice.chooses(fervor)
        assertEquals(ox, hostOf(mantle))
        assertEquals(brannic, hostOf(fervor))
        expect { brannic.power shouldBe 7 }
    }

    // CR 608.2c, 702.16c: the Cloak attached by the first half gives her protection from red, so a red Aura card can't enchant her any more
    @Test
    fun whatIsAttachedFirstDecidesWhatCanEnchantHer() = scenario {
        alice.battlefield(brannic, ox, coolness)
        attach(coolness, ox)
        alice.hand(fervor, bark)
        brannicAttacks()
        alice.chooses(coolness)
        assertEquals(listOf<String?>(bark), offered())
        answer(Answer.Objects(emptyList()))
        assertNull(pending)
        expect {
            alice.hand has fervor
            alice.hand has bark
        }
    }

    // CR 509.3a: blocking does it too, on Bob's turn
    @Test
    fun brannicGathersAurasAsSheBlocks() = scenario {
        alice.battlefield(brannic)
        bob.battlefield(ox)
        alice.graveyard(bark)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        bob.attacks(ox)
        advanceTo(TurnStep.DeclareBlockers)
        alice.blocks(brannic to ox)
        resolveAll()
        if (bark !in offered()) answer(Answer.Objects(emptyList()))
        alice.chooses(bark)
        assertEquals(brannic, hostOf(bark))
        expect { brannic.toughness shouldBe 8 }
    }

    // CR 608.2d, 400.7: destroyed in response: nothing can be attached to her, so nothing moves
    @Test
    fun brannicGoneGathersNothing() = scenario {
        alice.battlefield(brannic, ox, mantle)
        attach(mantle, ox)
        alice.hand(fervor, reckoning)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(brannic)
        alice.castsWithoutCosts(reckoning, target = brannic)
        resolveAll()
        assertNull(pending)
        assertEquals(ox, hostOf(mantle))
        expect { alice.hand has fervor }
    }

    // ---- Burn at the Stake

    private fun Scenario.mountains() = alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")

    // CR 601.2b, 302.6: a creature that came this turn may be tapped for it; one tapped already and Bob's may not (CR 118.3)
    @Test
    fun torchesDealThreeForEachCreatureTapped() = scenario {
        mountains()
        alice.battlefield(ox, wolf)
        alice.battlefield(rook, sick = true)
        alice.battlefield(cantor, tapped = true)
        bob.battlefield(seraph)
        alice.hand(torches)
        alice.casts(torches, target = "bob")
        assertEquals(listOf<String?>(ox, wolf, rook).sortedBy { it }, offered())
        alice.chooses(ox, wolf, rook)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            bob.life shouldBe 11
            ox.tapped shouldBe true
            rook.tapped shouldBe true
        }
    }

    // CR 107.1c: any number may be none: cast all the same, for no damage
    @Test
    fun torchesMayBeCastTappingNone() = scenario {
        mountains()
        alice.battlefield(ox)
        alice.hand(torches)
        alice.casts(torches, target = "bob")
        answer(Answer.Objects(emptyList()))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            bob.life shouldBe 20
            ox.tapped shouldBe false
            alice.graveyard has torches
        }
    }

    // CR 608.2h, 707.10: what was tapped as it was cast counts, though one has died since, and for a copy too
    @Test
    fun torchesCountACreatureThatDiedAndSoDoesACopy() = scenario {
        mountains()
        alice.battlefield(ox, wolf)
        alice.hand(torches, echo)
        bob.hand(reckoning)
        alice.casts(torches, target = "bob")
        alice.chooses(ox, wolf)
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        bob.castsWithoutCosts(reckoning, target = wolf)
        resolve()
        alice.castsWithoutCosts(echo, target = torches)
        resolve()
        if (pending is Decision.May) may(false)
        expect { alice.graveyard has wolf }
        resolve()
        expect { bob.life shouldBe 14 }
        resolveAll()
        expect { bob.life shouldBe 8 }
    }

    // ---- Herald of War

    // CR 601.2f, 118.7a: two counters take {2} off a {2}{W} Human and the generic mana of a {1}{W}{W} Angel, and nothing off a Wolf
    @Test
    fun trumpeterMakesAngelsAndHumansCheaper() = scenario {
        alice.battlefield(trumpeter, counters = listOf(p1p1 to 2))
        alice.battlefield("Plains", "Forest")
        alice.hand(squire, seraph, wolf)
        assertTrue(canCast(alice, squire))
        assertTrue(canCast(alice, wolf))
        assertFalse(canCast(alice, seraph))
        alice.casts(squire, paying = listOf("Plains"))
        resolveAll()
        expect { alice.battlefield has squire }
        assertFalse(canCast(alice, wolf))
    }

    // CR 601.2f: a {3}{W} Angel Human is one spell of those kinds: {2} less, not {4}
    @Test
    fun anAngelHumanIsReducedOnce() {
        scenario {
            alice.battlefield(trumpeter, counters = listOf(p1p1 to 2))
            alice.battlefield("Plains")
            alice.hand(exalted)
            assertFalse(canCast(alice, exalted))
        }
        scenario {
            alice.battlefield(trumpeter, counters = listOf(p1p1 to 2))
            alice.battlefield("Plains", "Plains")
            alice.hand(exalted)
            assertTrue(canCast(alice, exalted))
        }
    }

    // CR 109.5: "you cast": Bob's Human isn't cheaper on his turn
    @Test
    fun trumpeterDoesntHelpOpponents() = scenario {
        alice.battlefield(trumpeter, counters = listOf(p1p1 to 2))
        bob.battlefield("Plains")
        bob.hand(squire)
        turn(number = 2, active = bob)
        assertFalse(canCast(bob, squire))
    }

    // CR 508.3a, 601.2f: the counter put on it as it attacked counts after combat
    @Test
    fun anAttackMakesTheNextAngelCheaper() = scenario {
        players.forEach { it.library("Island", "Island") }
        alice.battlefield(trumpeter, "Plains", "Plains")
        alice.hand(seraph)
        assertFalse(canCast(alice, seraph))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(trumpeter)
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        assertTrue(canCast(alice, seraph))
    }

    // ---- Part of the damage prevented, with an additional effect (Actions.prevent)

    /** An enchantment that prevents [each] of the damage dealt to its controller, who gains that much life; no card read so far says it. */
    private fun sponge(name: String, each: Value): String = Cards.define(name, Cards.definition("Blank Ward B03").let { base ->
        val face = base.faces.single()
        CardDefinition(base.layout, listOf(face.copy(name = name, abilities = listOf(arcanum.api.Ability.Static(listOf(Mechanic.Prevention(
            EventPattern.Damage(ObjectFilter.Any, RecipientFilter(players = PlayerFilter.You)), each = each,
            additional = Instructions(steps = listOf(Step.Do(Effect.GainLife(Players.You, Value.Bound("prevented"))))), bind = "prevented")),
            affects = Affected.Objects(Objects.Self))))))
    })

    private fun scorched(ward: String, life: Int) = scenario {
        alice.battlefield(ward)
        bob.hand(scorch)
        turn(number = 2, active = bob)
        bob.castsWithoutCosts(scorch, target = "alice", x = 7)
        resolveAll()
        assertNull(pending)
        expect { alice.life shouldBe life }
    }

    // "If a source would deal damage to you, prevent half that damage, rounded up. You gain 1 life for each 1 damage prevented this way." CR 615.5, 615.13:
    // 4 of 7 are prevented: 3 dealt, 4 gained
    @Test
    fun halfIsPreventedOnceWithAnAdditionalEffect() {
        Cards.invent("Blank Ward B03", "{W}", "Enchantment")
        scorched(sponge("Halving Ward B03", Value.Half(Value.EventAmount, roundUp = true)), life = 21)
    }

    // "If a source would deal damage to you, prevent 1 of that damage. You gain 1 life for each 1 damage prevented this way." CR 615.5: 6 dealt, 1 gained
    @Test
    fun oneIsPreventedWithAnAdditionalEffect() {
        Cards.invent("Blank Ward B03", "{W}", "Enchantment")
        scorched(sponge("Lesser Ward B03", Value.Fixed(1)), life = 15)
    }
}
