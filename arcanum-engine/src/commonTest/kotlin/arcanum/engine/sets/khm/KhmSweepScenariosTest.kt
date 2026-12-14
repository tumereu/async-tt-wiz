package arcanum.engine.sets.khm

import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.input.Input
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ecl.Ecl.bolt
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * KHM sweep: siblings of the bugs KHM's chunks found, probed before a card finds them. Invented cards with real oracle templates.
 * "Another" missed the card a dying source became (khm fixes): a count of other cards. A copy effect of an object that left copied nothing
 * (khm chunk 10, fixes): a copy of a spell that was countered. "This spell was foretold" (khm chunk 01): a copy of a foretold spell. A spell
 * that left the Stack was no longer a spell in the damage history (khm chunk 11): a copy of a spell, which ceases to exist. "{T}, Tap an
 * untapped creature you control" could tap the source twice (khm chunk 18): a spell's tap cost and convoke. "It" after "tap enchanted
 * creature" (khm chunk 03): after "untap enchanted creature".
 */
class KhmSweepScenariosTest {
    private val bear = Cards.invent("Khmsw Fjord Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val elk = Cards.invent("Khmsw Fjord Elk", "{1}{G}", "Creature — Elk", "", "3/3")
    private val wolf = Cards.invent("Khmsw Fjord Wolf", "{1}{G}", "Creature — Wolf", "", "1/1")
    private val pup = Cards.invent("Khmsw Fjord Pup", "{G}", "Creature — Wolf", "", "1/1")
    private val refusal = Cards.invent("Khmsw Runic Refusal", "{U}{U}", "Instant", "Counter target spell.")
    private val gift = Cards.invent("Khmsw Mead Gift", "{2}{W}", "Instant", "You gain 3 life.")
    private val echo = Cards.invent("Khmsw Skald Echo", "{1}{U}", "Instant",
        "Copy target instant or sorcery spell you control. You may choose new targets for the copy.")

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island", "Island", "Island") }
    private fun Scenario.ref(name: String): TargetRef = TargetRef.Object(card(name))

    // ---- khm fixes: "another" is never the card the dying source became

    private val hoarder = Cards.invent("Khmsw Barrow Hoarder", "{2}{B}", "Creature — Zombie",
        "When this creature dies, you gain 1 life for each other creature card in your graveyard.", "2/2")

    // CR 400.7, 603.10a, 608.2h: counted as the trigger resolves, "other" creature cards are those but the card this creature became
    @Test
    fun aDyingSourceCountsOnlyOtherCreatureCards() = scenario {
        alice.battlefield("Mountain", hoarder)
        alice.graveyard(bear, elk)
        alice.hand(bolt)
        alice.casts(bolt, target = hoarder)
        resolveAll()
        expect {
            alice.graveyard has hoarder
            alice.life shouldBe 22
        }
    }

    // ---- khm chunk 10, fixes: a copy effect of an object that has left its zone uses its last known information

    private val storm = Cards.invent("Khmsw Echoing Saga-Hall", "{3}{U}{U}", "Enchantment",
        "Whenever you cast an instant or sorcery spell, copy that spell. You may choose new targets for the copy.")

    // CR 608.2h, 707.10: the spell was countered before the trigger resolved: the copy is still made, from the spell as it last existed
    // on the Stack, with three players
    @Test
    fun aCastTriggerCopiesASpellCounteredBeforeItResolves() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", storm)
        bob.battlefield("Island", "Island")
        alice.hand(gift)
        bob.hand(refusal)
        alice.casts(gift)
        passPriority()
        bob.casts(refusal, target = gift)
        resolveAll()
        expect {
            alice.graveyard has gift
            alice.life shouldBe 23
        }
    }

    // ---- khm chunk 01: "if this spell was foretold" is what the spell's card was as it was cast

    private val omen = Cards.invent("Khmsw Raven Omen", "{1}{U}", "Instant", """
        Draw a card. If this spell was foretold, you gain 3 life.
        Foretell {U} (During your turn, you may pay {2} and exile this card from your hand face down. Cast it on a later turn for its foretell cost.)
    """.trimIndent())

    // CR 702.143c, 707.10: a copy of a foretold spell wasn't a foretold card before it was cast: only the original gains life
    @Test
    fun aCopyOfAForetoldSpellIsNotForetold() = scenario {
        alice.battlefield("Island", "Island", "Island")
        alice.hand(omen, echo)
        libraries()
        alice.takesSpecialAction(omen, "foretell", paying = listOf("Island", "Island"))
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        alice.casts(omen)
        alice.casts(echo, target = omen)
        resolveAll()
        expect {
            alice.graveyard has omen
            alice.life shouldBe 23
        }
    }

    // ---- khm chunk 11: a spell that left the Stack is still judged as a spell by the damage history

    private val reaver = Cards.invent("Khmsw Overrun Reaver", "{3}{R}", "Creature — Giant Wizard",
        "Whenever a creature an opponent controls is dealt excess damage, if a spell you controlled dealt damage to it this turn, draw a card.", "4/4")

    // CR 707.10, 707.10a, 608.2h, 120.4a: a copy of a spell is a spell; it has ceased to exist when the trigger checks the history, and is
    // read as it last existed: each Wolf was dealt excess damage by a spell, two cards
    @Test
    fun aSpellCopyThatDealtExcessDamageCountsAsASpell() = scenario {
        alice.battlefield("Mountain", "Island", "Island", reaver)
        bob.battlefield(wolf, pup)
        alice.hand(bolt, echo)
        libraries()
        alice.casts(bolt, target = wolf)
        alice.casts(echo, target = bolt)
        resolve()
        answer(Answer.YesNo(true))
        answer(Answer.Targets(listOf(ref(pup))))
        resolveAll()
        expect {
            bob.graveyard has wolf
            bob.graveyard has pup
            alice.hand.size shouldBe 2
        }
    }

    // ---- khm chunk 18: a creature tapped for one part of a cost can't pay another

    private val muster = Cards.invent("Khmsw Muster the Thanes", "{1}{U}", "Instant", """
        Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)
        As an additional cost to cast this spell, tap an untapped creature you control.
        Draw two cards.
    """.trimIndent())

    // CR 601.2h, 702.51a, 701.26a: the creature tapped for the additional cost is tapped: it can't also convoke, so one Island and one
    // creature can't cast it
    @Test
    fun aCreatureTappedForTheAdditionalCostCantAlsoConvoke() = scenario {
        alice.battlefield("Island", bear)
        alice.hand(muster)
        val casts = Engine.options(state, alice.id).filterIsInstance<Input.Cast>().filter { it.card == card(muster) }
        assertTrue(casts.isEmpty(), "one creature can't pay both: $casts")
    }

    // CR 601.2h, 702.51a: with a second creature, one taps for the cost and the other convokes for {1}
    @Test
    fun aSecondCreatureConvokesBesideTheTappedOne() = scenario {
        alice.battlefield("Island", bear, elk)
        alice.hand(muster)
        libraries()
        alice.casts(muster, choosing = listOf(bear))
        resolveAll()
        expect {
            alice.graveyard has muster
            alice.hand.size shouldBe 2
            bear.view.obj?.tapped shouldBe true
            elk.view.obj?.tapped shouldBe true
        }
    }

    // ---- khm chunk 03: "it" after an instruction about the enchanted creature

    private val frenzy = Cards.invent("Khmsw Berserker's Burden", "{1}{R}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters, untap enchanted creature. It deals damage to you equal to its power.
    """.trimIndent())

    // CR 608.2c, 120.3: "it" and "its power" are the enchanted creature's, not the Aura's (an Aura has no power): 3 damage
    @Test
    fun untappingTheEnchantedCreatureThenItsPowerIsTheCreatures() = scenario {
        alice.battlefield("Mountain", "Mountain", elk)
        alice.hand(frenzy)
        alice.casts(frenzy, target = elk)
        resolveAll()
        expect {
            alice.life shouldBe 17
            alice.battlefield has frenzy
        }
    }

    // ---- khm chunk 11: a permission's "if you do, it enters tapped" applies to the card as it moves

    private val staff = Cards.invent("Khmsw Hoarfrost Staff", "{1}{U}{B}", "Legendary Snow Artifact",
        "{T}: You may play target snow permanent card from your graveyard this turn. If you do, it enters tapped.")
    private val stalker = Cards.invent("Khmsw Rime Stalker", "{1}{U}", "Snow Creature — Wolf", "", "2/2")

    // CR 614.1c, 601.2, 608.3: a snow creature card cast with the permission resolves and enters tapped, as a land played with it does
    @Test
    fun aCreatureCastWithThePermissionEntersTapped() = scenario {
        alice.battlefield("Island", "Island", staff)
        alice.graveyard(stalker)
        alice.activates(staff, target = stalker)
        resolveAll()
        alice.casts(stalker)
        resolveAll()
        expect {
            alice.battlefield has stalker
            stalker.tapped shouldBe true
        }
    }
}
