package arcanum.engine.casting

import arcanum.api.Ability
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Effect
import arcanum.api.Instructions
import arcanum.api.Layout
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.Value
import arcanum.engine.Engine
import arcanum.engine.Outcome
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.change.Change
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Spells cast while another spell or ability resolves (CR 608.2g) go through the same casting steps as any spell. */
class EffectCastingTest {
    /** Alice casts Splintered Envoy ({1}{G}{U}, cascade) and its cascade trigger resolves up to "cast it?", answered yes: what comes of that. */
    private fun Scenario.cascadeInto(vararg library: String): Outcome {
        alice.battlefield("Forest", "Island", "Forest")
        alice.hand("Splintered Envoy")
        alice.library(*library)
        alice.casts("Splintered Envoy")
        allPass()
        return answer(Answer.YesNo(true))
    }

    private val cub = Cards.invent("Scuffle Cub", "{1}", "Creature — Bear", "", "2/2")
    private val boar = Cards.invent("Scuffle Boar", "{2}", "Creature — Boar", "", "3/3")
    private val scuffle = Cards.invent("Quarry Scuffle", "{0}", "Sorcery", "Target creature you control fights target creature you don't control.")
    private val feud = Cards.invent("Quarry Feud", "{0}", "Sorcery", "Choose one —\n• Target creature you control fights another target creature.\n• Destroy target artifact.")

    /** A spell whose second target there is none for can't be cast whichever first one she would choose: she isn't asked for it, and no question is left open that takes no answer. */
    // CR 601.2c, 608.2g, 702.85a
    @Test
    fun nothingIsAskedForASpellThatCantBeCast() {
        scenario {
            alice.battlefield(cub, boar)
            val said = cascadeInto(scuffle, "Forest", "Forest").notes
            assertNull(pending)
            assertTrue(said.any { it.startsWith("Quarry Scuffle isn't cast, as it can't be: Not enough legal targets") }, "for the log: $said")
            expect {
                stack.names shouldBe listOf("Splintered Envoy")
                alice.library has scuffle
            }
        }
        scenario {
            alice.battlefield(cub, boar)
            bob.battlefield("Thicketwood Elves")
            cascadeInto(scuffle, "Forest", "Forest")
            assertEquals(setOf(target(cub), target(boar)), decision<Decision.Targets>().options.toSet())
            answer(Answer.Targets(listOf(target(boar))))
            expect { stack.names shouldBe listOf("Splintered Envoy", scuffle) }
        }
    }

    /** Nor is it once the ability has more to ask after it, the order its cards go to the bottom in: that answer isn't taken for one about the spell. */
    // CR 601.2c, 608.2g, 702.85a
    @Test
    fun whatTheAbilityAsksAfterASpellThatCantBeCastIsntTakenForIt() = scenario {
        alice.battlefield(cub, boar)
        cascadeInto("Forest", "Forest", scuffle, "Island")
        assertNull(pending)
        expect {
            stack.names shouldBe listOf("Splintered Envoy")
            alice.library has scuffle
        }
        assertEquals("Island", nameOf(state.objOrThrow(state.player(alice.id).library.first())))
        assertEquals(4, state.player(alice.id).library.size)
    }

    /** Its modes too: with one creature there is none for it to fight, and with no artifact the other mode has no target. */
    // CR 601.2b, 601.2c, 700.2a
    @Test
    fun noModeIsAskedForWhenNoneWorks() = scenario {
        alice.battlefield(cub)
        cascadeInto(feud, "Forest", "Forest")
        assertNull(pending)
        expect {
            stack.names shouldBe listOf("Splintered Envoy")
            alice.library has feud
        }
    }

    private val relic = Cards.invent("Quarry Relic", "{0}", "Artifact")
    private val ordeal = Cards.invent("Quarry Ordeal", "{0}", "Sorcery", "Kicker {2}\nDestroy target artifact. If this spell was kicked, you gain 2 life.")
    private val decree = Cards.invent("Quarry Decree", "{0}", "Sorcery", "Tap up to one target creature. Destroy target artifact.")

    /** The kicker is asked before the targets are chosen: not for a spell with nothing to target, kicked or not. */
    // CR 601.2b, 601.2c, 702.33a
    @Test
    fun noKickerIsAskedForASpellThatCantBeCast() = scenario {
        alice.battlefield("Forest", "Forest")
        cascadeInto(ordeal, "Forest", "Forest")
        assertNull(pending)
        expect {
            stack.names shouldBe listOf("Splintered Envoy")
            alice.library has ordeal
        }
    }

    /** A kicker there is no mana for can only be declined, and declining it casts the spell; with the mana it is paid. */
    // CR 118.3, 601.2b, 601.2h
    @Test
    fun aKickerWithoutTheManaIsOnlyDeclined() {
        scenario {
            bob.battlefield(relic)
            cascadeInto(ordeal, "Forest", "Forest")
            assertEquals(false, decision<Decision.May>().payable)
            assertFails { answer(Answer.YesNo(true)) }
            answer(Answer.YesNo(false))
            expect { stack.names shouldBe listOf("Splintered Envoy", ordeal) }
        }
        scenario {
            alice.battlefield("Forest", "Forest")
            bob.battlefield(relic)
            cascadeInto(ordeal, "Forest", "Forest")
            assertEquals(true, decision<Decision.May>().payable)
            answer(Answer.YesNo(true))
            decision<Decision.ManaPayment>()
        }
    }

    /** "Up to one target" can be none, but the target after it can't: nothing is asked without one for that. */
    // CR 115.6, 601.2c
    @Test
    fun anEmptySlotAfterUpToOneTargetIsSeenAtOnce() {
        scenario {
            alice.battlefield(cub)
            cascadeInto(decree, "Forest", "Forest")
            assertNull(pending)
            expect { alice.library has decree }
        }
        scenario {
            alice.battlefield(cub)
            bob.battlefield(relic)
            cascadeInto(decree, "Forest", "Forest")
            assertEquals(listOf(target(cub)), decision<Decision.Targets>().options)
            answer(Answer.Targets(emptyList()))
            expect { stack.names shouldBe listOf("Splintered Envoy", decree) }
        }
    }

    /** However many creatures of hers there are to choose first (a repeated macro makes hundreds of tokens). */
    // CR 601.2c
    @Test
    fun anEmptySlotIsSeenOnABigBoardToo() = scenario {
        alice.battlefield(*Array(210) { cub })
        cascadeInto(scuffle, "Forest", "Forest")
        assertNull(pending)
        expect { alice.library has scuffle }
    }

    /** "Choose any number of target creatures. Destroy two target artifacts their controllers control.": the more creatures are chosen, the more artifacts there are to choose. */
    private val reckoning = run {
        val base = Cards.definition(Cards.invent("Quarry Reckoning Base", "{0}", "Sorcery", "Draw a card.")).faces.single()
        val creatures = TargetSlot("creatures", TargetKind.Objects(ObjectFilter.Type(CardType.Creature)), Value.Fixed(0), null)
        val artifacts = TargetSlot("artifacts", TargetKind.Objects(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Artifact),
            ObjectFilter.ControlledBy(PlayerFilter.Is(Players.ControllerOf(Objects.Target("creatures"))))))), Value.Fixed(2), Value.Fixed(2))
        val spell = Ability.Spell(Instructions(targets = listOf(creatures, artifacts), steps = listOf(Step.Do(Effect.Destroy(Objects.Target("artifacts"))))))
        Cards.define("Quarry Reckoning", CardDefinition(Layout.Normal, listOf(base.copy(name = "Quarry Reckoning", abilities = listOf(spell)))))
    }

    /** With one of the two creatures there is one artifact too few, with both there are two: she is asked, and with both the spell is cast. */
    // CR 601.2c
    @Test
    fun aSpellThatOnlyMoreTargetsMakeCastableIsCast() = scenario {
        alice.battlefield(cub, relic)
        bob.battlefield(boar, relic)
        cascadeInto(reckoning, "Forest", "Forest")
        assertEquals(setOf(target(cub), target(boar)), decision<Decision.Targets>().options.toSet())
        answer(Answer.Targets(listOf(target(cub), target(boar))))
        expect { stack.names shouldBe listOf("Splintered Envoy", reckoning) }
    }

    private val ignia = "Ignia, Acolyte of Embers"
    private val penance = Cards.invent("Quarry Penance", "{1}{R}", "Sorcery", "As an additional cost to cast this spell, discard a card.\nYou gain 4 life.")
    private val offering = Cards.invent("Quarry Offering", "{1}{R}", "Sorcery", "As an additional cost to cast this spell, discard two cards.\nYou gain 4 life.")
    private val bargain = Cards.invent("Quarry Bargain", "{2}{R}", "Sorcery",
        "As an additional cost to cast this spell, you may sacrifice any number of creatures. This spell costs {2} less to cast for each creature sacrificed this way.\nYou gain 4 life.")
    private val fodder = Cards.invent("Quarry Fodder", "{1}{R}", "Sorcery", "As an additional cost to cast this spell, discard a card or pay {2}.\nYou gain 4 life.")

    /** Alice's Ignia lets her cast [spell] from her graveyard, its costs paid, and she says she does. */
    private fun Scenario.igniaCasts(spell: String) {
        alice.battlefield(ignia, counters = listOf(CounterKind.Loyalty to 3))
        alice.graveyard(spell)
        alice.activates(ignia, ability = 2, target = spell)
        allPass()
        if (pending is Decision.May) answer(Answer.YesNo(true))
    }

    /** Which card to discard isn't asked for a spell there is no mana for whichever it is; with the mana it is, and then the mana. */
    // CR 118.3, 601.2h, 608.2g
    @Test
    fun noCardIsAskedForASpellThereIsNoManaFor() {
        scenario {
            alice.battlefield("Mountain")
            alice.hand("Forest", "Island")
            igniaCasts(penance)
            assertNull(pending)
            expect {
                stack.names shouldBe emptyList()
                alice.graveyard has penance
                alice.hand has "Forest"
                alice.hand has "Island"
            }
        }
        scenario {
            alice.battlefield("Mountain", "Mountain")
            alice.hand("Forest", "Island")
            igniaCasts(penance)
            alice.chooses("Island")
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            expect {
                stack.names shouldBe listOf(penance)
                alice.graveyard has "Island"
            }
        }
    }

    /** No X is asked for a spell there is no mana for whatever it is; with the mana for some X, one there isn't enough for is refused and another can be said. */
    // CR 107.3a, 118.3, 601.2h, 734.1
    @Test
    fun noXIsAskedForWithoutTheManaForAny() {
        scenario {
            alice.battlefield("Forest", "Forest")
            igniaCasts("Doomfire")
            assertNull(pending)
            expect {
                stack.names shouldBe emptyList()
                alice.graveyard has "Doomfire"
            }
        }
        scenario {
            alice.battlefield("Mountain", "Forest")
            igniaCasts("Doomfire")
            decision<Decision.Announce>()
            assertFails { answer(Answer.Number(2)) }
            answer(Answer.Number(1))
            answer(Answer.Targets(listOf(target("bob"))))
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            expect { stack.names shouldBe listOf("Doomfire") }
        }
    }

    /** Nor is she asked which cards to discard, however many ways there are to choose them. */
    // CR 118.3, 601.2h, 734.1
    @Test
    fun missingManaIsSeenHoweverManyWaysThereAreToPayTheRest() = scenario {
        alice.hand(*Array(21) { "Forest" })
        igniaCasts(offering)
        assertNull(pending)
        expect {
            stack.names shouldBe emptyList()
            alice.graveyard has offering
        }
        assertEquals(21, state.player(alice.id).hand.size)
    }

    /** Where it can't be known before she has chosen, as what she sacrifices may make it cheaper, she may be asked in vain: the spell then isn't cast, nothing was sacrificed, and no question is
     * left that takes no answer. */
    // CR 118.3, 601.2f, 601.2h, 734.1
    @Test
    fun whatIsAskedInVainLeavesNothingBehind() = scenario {
        alice.battlefield("Forest", "Forest", cub, boar)
        igniaCasts(bargain)
        decision<Decision.ChooseObjects>()
        alice.chooses(cub)
        assertNull(pending)
        expect {
            stack.names shouldBe emptyList()
            alice.battlefield has cub
            alice.graveyard has bargain
        }
    }

    private val cinder = Cards.invent("Quarry Cinder", null, "Land", "{T}: Add two mana of any one color. Spend this mana only to cast spells with mana value 4 or greater.")

    /** Mana for spells of some mana value only pays with an X big enough: a smaller one is refused, and the bigger one can be said. With too little mana for that one nothing is asked. */
    // CR 106.6, 202.3e, 601.2h, 734.1
    @Test
    fun manaForBigSpellsOnlyPaysWithABigX() {
        scenario {
            alice.battlefield(cinder, "Forest", "Forest")
            igniaCasts("Doomfire")
            decision<Decision.Announce>()
            assertFails { answer(Answer.Number(2)) }
            answer(Answer.Number(3))
            answer(Answer.Targets(listOf(target("bob"))))
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            expect { stack.names shouldBe listOf("Doomfire") }
        }
        scenario {
            alice.battlefield(cinder, "Forest")
            igniaCasts("Doomfire")
            assertNull(pending)
            expect { alice.graveyard has "Doomfire" }
        }
    }

    private val flare = Cards.invent("Quarry Flare", "{X}{R}", "Sorcery", "Quarry Flare deals X damage to target creature.")
    private val crush = Cards.invent("Quarry Crush", "{X}{R}", "Sorcery", "Destroy target creature with mana value X.")

    /** Nor is X asked where the only target is missing whatever it is, or is there only for an X that can't be paid. */
    // CR 107.3a, 601.2c, 601.2h
    @Test
    fun noXIsAskedForWithoutATargetForAnyItCanBe() {
        scenario {
            alice.battlefield("Mountain")
            igniaCasts(flare)
            assertNull(pending)
            expect { alice.graveyard has flare }
        }
        scenario {
            alice.battlefield("Mountain")
            bob.battlefield(boar)
            igniaCasts(crush)
            assertNull(pending)
            expect { alice.graveyard has crush }
        }
        scenario {
            alice.battlefield("Mountain", "Mountain", "Mountain")
            bob.battlefield(boar)
            igniaCasts(crush)
            decision<Decision.Announce>()
            assertFails { answer(Answer.Number(1)) }
            answer(Answer.Number(2))
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            expect { stack.names shouldBe listOf(crush) }
        }
    }

    private val discount = Cards.invent("Quarry Discount", "{0}", "Enchantment", "Instant and sorcery spells you cast cost {1} less to cast.")
    private val smite = Cards.invent("Quarry Smite", "{2}{R}", "Sorcery", "Destroy target creature.")

    /** What makes all her spells cheaper is counted once: missing mana is seen without looking at every target. */
    // CR 118.3, 601.2f, 601.2h
    @Test
    fun missingManaIsSeenWithAReductionThatAppliesAlready() {
        scenario {
            alice.battlefield("Mountain", discount)
            bob.battlefield(*Array(210) { cub })
            igniaCasts(smite)
            assertNull(pending)
            expect { alice.graveyard has smite }
        }
        scenario {
            alice.battlefield("Mountain", "Mountain", discount)
            bob.battlefield(cub, boar)
            igniaCasts(smite)
            answer(Answer.Targets(listOf(target(boar))))
            assertEquals("{1}{R}", decision<Decision.ManaPayment>().cost.toString())
        }
    }

    private val embers = Cards.invent("Quarry Embers", "{1}{R}", "Sorcery", "You gain 4 life.")
    private val kiln = Cards.invent("Quarry Kiln", "{0}", "Artifact", "Sacrifice a creature: Add {C}{C}.")

    /** However many creatures a mana ability's cost can use, a drum is tapped once and an altar makes no red mana: a payment nothing can make isn't asked for, nor a kicker offered as payable. */
    // CR 118.3, 601.2h, 605.3a
    @Test
    fun noPaymentIsAskedForThatNothingCanMake() {
        fun castEmbers(vararg mana: String, check: Scenario.() -> Unit) = scenario {
            alice.battlefield(*mana, *Array(9) { cub })
            igniaCasts(embers)
            check()
        }
        castEmbers("Leafbeat Drum") {
            assertNull(pending)
            expect { alice.graveyard has embers }
        }
        castEmbers(kiln) {
            assertNull(pending)
            expect { alice.graveyard has embers }
        }
        castEmbers("Leafbeat Drum", kiln) {
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            expect { stack.names shouldBe listOf(embers) }
        }
        scenario {
            alice.battlefield("Leafbeat Drum", *Array(9) { cub })
            bob.battlefield(relic)
            cascadeInto(ordeal, "Forest", "Forest")
            assertEquals(false, decision<Decision.May>().payable)
        }
    }

    private val dawn = Cards.inventFaces("Split",
        face("Quarry Dawn", "{0}", "Sorcery", "You gain 2 life.", null, null, null),
        face("Quarry Dusk", "{0}", "Sorcery", "Aftermath (Cast this spell only from your graveyard. Then exile it.)\nEach opponent loses 2 life.", null, null, null))
    private val rite = Cards.invent("Quarry Rite", "{0}", "Legendary Sorcery", "(You may cast a legendary sorcery only if you control a legendary creature or planeswalker.)\nYou gain 4 life.")
    private val elder = Cards.invent("Quarry Elder", "{1}", "Legendary Creature — Human", "", "1/1")

    /** An ability that casts a card casts its aftermath half only from a graveyard. */
    // CR 702.127a
    @Test
    fun anAftermathHalfIsCastOnlyFromAGraveyard() {
        scenario {
            val said = cascadeInto(dawn, "Forest", "Forest").notes
            assertNull(pending)
            assertTrue(said.any { it.startsWith("Quarry Dusk isn't offered to cast") }, "for the log: $said")
            allPass()
            expect {
                alice.life shouldBe 22
                bob.life shouldBe 20
            }
        }
        scenario {
            igniaCasts(dawn)
            assertEquals(listOf("Quarry Dawn", "Quarry Dusk"), decision<Decision.ChooseOption>().options)
        }
    }

    /** Nor does it cast a legendary sorcery for a player who controls no legendary creature or planeswalker. */
    // CR 205.4e
    @Test
    fun aLegendarySorceryIsCastOnlyWithALegend() {
        scenario {
            cascadeInto(rite, "Forest", "Forest")
            assertNull(pending)
            expect {
                stack.names shouldBe listOf("Splintered Envoy")
                alice.library has rite
            }
        }
        scenario {
            alice.battlefield(elder)
            cascadeInto(rite, "Forest", "Forest")
            expect { stack.names shouldBe listOf("Splintered Envoy", rite) }
        }
    }

    private val hush = Cards.invent("Quarry Hush", "{1}{W}", "Creature — Human", "Your opponents can't cast spells with mana value 2 or less.", "2/2")
    private val ceiling = Cards.invent("Quarry Ceiling", "{1}{W}", "Creature — Human", "Your opponents can't cast spells with mana value 4 or greater.", "2/2")

    /** What a rule prohibits is judged with the X she says: one that leaves the spell prohibited is refused, another can be said. Cast without paying it has no X, and isn't cast. */
    // CR 107.3b, 202.3e, 601.2e, 601.3a, 734.1
    @Test
    fun aProhibitionIsJudgedWithItsX() {
        fun castDoomfire(warden: String, refused: Int, said: Int) = scenario(players = 3) {
            alice.battlefield(*Array(6) { "Mountain" })
            carol.battlefield(warden)
            igniaCasts("Doomfire")
            decision<Decision.Announce>()
            assertFails { answer(Answer.Number(refused)) }
            answer(Answer.Number(said))
            answer(Answer.Targets(listOf(target("bob"))))
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            expect { stack.names shouldBe listOf("Doomfire") }
        }
        castDoomfire(hush, refused = 1, said = 2)
        castDoomfire(ceiling, refused = 3, said = 2)
        scenario {
            bob.battlefield(hush)
            cascadeInto("Doomfire", "Forest", "Forest")
            assertNull(pending)
            expect {
                stack.names shouldBe listOf("Splintered Envoy")
                alice.library has "Doomfire"
            }
        }
    }

    private val savant = Cards.invent("Quarry Savant", "{1}", "Creature — Human Wizard", "{T}: You may cast an instant or sorcery spell from your hand without paying its mana cost.", "1/1")

    private val savants = Cards.invent("Quarry Savants", "{1}", "Creature — Human Wizard",
        "{T}: You may cast any number of spells from your hand without paying their mana costs.", "1/1")

    /** A card of her hand that can't be cast stays hidden: as the only one it isn't offered (cr 42), and one chosen where several may be isn't cast after
     * all. One that is cast is shown to everyone. */
    // CR 400.2, 601.2c, 734.1
    @Test
    fun aCardThatIsntCastIsntShown() {
        fun Scenario.savantCasts(creature: Boolean, who: String = savant, offered: Boolean = true): Boolean {
            alice.battlefield(who)
            if (creature) bob.battlefield(cub)
            alice.hand(scuffle, "Forest")
            alice.activates(who)
            allPass()
            if (offered) alice.chooses(scuffle)
            assertNull(pending)
            return applied.any { it is Change.Shown && it.to == null }
        }
        for ((who, offered) in listOf(savant to false, savants to true)) scenario {
            assertTrue(!savantCasts(creature = false, who, offered), who)
            expect {
                stack.names shouldBe emptyList()
                alice.hand has scuffle
            }
        }
        scenario {
            assertTrue(savantCasts(creature = true))
            expect { stack.names shouldBe listOf(scuffle) }
        }
    }

    /** Creatures sacrificed for it make it cheaper: with too few of them there isn't the mana, which is refused, and more can be chosen. */
    // CR 601.2b, 601.2f, 601.2h, 734.1
    @Test
    fun tooFewSacrificedForItIsRefusedWhileMoreWouldDo() = scenario {
        alice.battlefield("Mountain", cub, boar)
        igniaCasts(bargain)
        decision<Decision.ChooseObjects>()
        assertFails { answer(Answer.Objects(emptyList())) }
        alice.chooses(cub)
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        expect {
            stack.names shouldBe listOf(bargain)
            alice.graveyard has cub
            alice.battlefield has boar
        }
    }

    /** Of "discard a card or pay {2}" the mana that isn't there is refused, and a card can be discarded instead. */
    // CR 118.3, 601.2b, 601.2h, 734.1
    @Test
    fun theHalfOfACostThereIsNoManaForIsRefused() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand("Forest", "Island")
        igniaCasts(fodder)
        val halves = decision<Decision.ChooseOption>().options
        assertFails { answer(Answer.Option(halves.single { "2" in it })) }
        answer(Answer.Option(halves.single { "iscard" in it }))
        alice.chooses("Forest")
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        expect { stack.names shouldBe listOf(fodder) }
    }

    /** The mana that isn't there is seen before any target is looked for, so on a big board too (a repeated macro makes hundreds of tokens): the kicker can only be declined, and an X there
     * isn't enough for is refused. */
    // CR 107.3a, 118.3, 601.2b, 601.2h, 734.1
    @Test
    fun missingManaIsSeenOnABigBoardToo() {
        scenario {
            bob.battlefield(*Array(210) { relic })
            cascadeInto(ordeal, "Forest", "Forest")
            assertEquals(false, decision<Decision.May>().payable)
            answer(Answer.YesNo(false))
            answer(Answer.Targets(decision<Decision.Targets>().options.take(1)))
            expect { stack.names shouldBe listOf("Splintered Envoy", ordeal) }
        }
        scenario {
            alice.battlefield("Mountain", "Forest")
            bob.battlefield(*Array(210) { cub })
            igniaCasts("Doomfire")
            decision<Decision.Announce>()
            assertFails { answer(Answer.Number(2)) }
            answer(Answer.Number(1))
            answer(Answer.Targets(listOf(target("bob"))))
            answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            expect { stack.names shouldBe listOf("Doomfire") }
        }
    }

    private val ambush = Cards.invent("Quarry Ambush", "{0}", "Sorcery", "You may cast this spell as though it had flash if you pay {2} more to cast it.\nYou gain 3 life.")

    /** What it costs to cast it as though it had flash isn't needed when an effect casts it: that can be declined, with the mana for it or without. */
    // CR 601.3c, 608.2g
    @Test
    fun theCostThatGivesItFlashCanBeDeclined() = listOf(0, 2).forEach { lands ->
        scenario {
            alice.battlefield(*Array(lands) { "Forest" })
            cascadeInto(ambush, "Forest", "Forest")
            assertEquals(lands == 2, decision<Decision.May>().payable)
            answer(Answer.YesNo(false))
            expect { stack.names shouldBe listOf("Splintered Envoy", ambush) }
        }
    }

    private val graft = Cards.invent("Quarry Graft", "{1}{G}", "Instant", "You gain 2 life.\n" +
        "Splice onto instant or sorcery {2} (As you cast an instant or sorcery spell, you may reveal this card from your hand and pay its splice cost. If you do, add this card's effects to that spell.)")
    private val respite = Cards.invent("Quarry Respite", "{0}", "Sorcery", "You gain 3 life.")

    /** A card can be spliced onto it as onto any spell, its splice cost paid; without the mana that can only be declined. */
    // CR 601.2b, 608.2g, 702.47a
    @Test
    fun aCardCanBeSplicedOntoASpellAnAbilityCasts() = listOf(0, 2).forEach { lands ->
        scenario {
            alice.battlefield(*Array(lands) { "Forest" })
            alice.hand(graft)
            cascadeInto(respite, "Forest", "Forest")
            assertEquals(lands == 2, decision<Decision.May>().payable)
            answer(Answer.YesNo(lands == 2))
            if (lands == 2) answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
            expect { stack.names shouldBe listOf("Splintered Envoy", respite) }
            resolve()
            expect {
                alice.life shouldBe if (lands == 2) 25 else 23
                alice.hand has graft
            }
        }
    }

    private val charm = Cards.invent("Quarry Charm", "{0}", "Enchantment")
    private val halves = Cards.inventFaces("Split",
        face("Quarry Rubble", "{0}", "Sorcery", "Destroy target artifact.", null, null, null),
        face("Quarry Silence", "{0}", "Sorcery", "Destroy target enchantment.", null, null, null))

    /** Of a split card's halves those with something to target are offered, a single one is taken without asking, and with neither it isn't cast. */
    // CR 601.2c, 608.2d, 709.3
    @Test
    fun onlyTheHalvesThatCanBeCastAreOffered() {
        scenario {
            bob.battlefield(charm, relic)
            cascadeInto(halves, "Forest", "Forest")
            assertEquals(listOf("Quarry Rubble", "Quarry Silence"), decision<Decision.ChooseOption>().options)
            answer(Answer.Option("Quarry Silence"))
            assertEquals(listOf(target(charm)), state.stackItems.getValue(card(halves)).targets.values.single())
        }
        scenario {
            bob.battlefield(charm)
            val said = cascadeInto(halves, "Forest", "Forest").notes
            assertTrue(said.any { it.startsWith("Quarry Rubble isn't offered for ") && "Not enough legal targets" in it }, "for the log: $said")
            assertEquals(listOf(target(charm)), state.stackItems.getValue(card(halves)).targets.values.single())
        }
        scenario {
            cascadeInto(halves, "Forest", "Forest")
            assertNull(pending)
            expect {
                stack.names shouldBe listOf("Splintered Envoy")
                alice.library has halves
            }
        }
    }

    private val tremor = Cards.invent("Quarry Tremor", "{1}{R}", "Sorcery", "Quarry Tremor deals 2 damage to target creature.\n" +
        "Overload {4}{R} (You may cast this spell for its overload cost. If you do, change \"target\" in its text to \"each.\")")

    /** Nor is a cost offered it can't be cast for: overloaded there isn't the mana, or for its mana cost there is nothing to target. */
    // CR 118.9, 601.2b, 601.2c, 601.2h, 702.96a
    @Test
    fun onlyTheCostsItCanBeCastForAreOffered() {
        fun Scenario.castIt(lands: Int, creature: Boolean) {
            alice.battlefield(*Array(lands) { "Mountain" })
            if (creature) bob.battlefield(cub)
            igniaCasts(tremor)
        }
        scenario {
            castIt(lands = 5, creature = true)
            val costs = decision<Decision.ChooseOption>().options
            assertEquals(2, costs.size, "$costs")
            answer(Answer.Option(costs.single { "Overload" in it }))
            assertEquals("{4}{R}", decision<Decision.ManaPayment>().cost.toString())
        }
        scenario {
            castIt(lands = 2, creature = true)
            assertEquals("{1}{R}", decision<Decision.ManaPayment>().cost.toString())
        }
        scenario {
            castIt(lands = 5, creature = false)
            assertEquals("{4}{R}", decision<Decision.ManaPayment>().cost.toString())
        }
        scenario {
            castIt(lands = 1, creature = true)
            assertNull(pending)
            expect { alice.graveyard has tremor }
        }
    }

    private val muster = Cards.invent("Quarry Muster", "{0}", "Sorcery",
        "As an additional cost to cast this spell, you may choose a creature type and behold two creatures of that type.\nYou gain 3 life.")

    /** A cost that takes two creatures of one type can only be declined where no two share one, and a type there is only one creature of is refused. */
    // CR 118.3, 601.2b, 601.2h, 734.1
    @Test
    fun aCreatureTypeTheCostCantBePaidWithIsRefused() {
        scenario {
            alice.battlefield(cub, boar)
            cascadeInto(muster, "Forest", "Forest")
            assertEquals(false, decision<Decision.May>().payable)
            answer(Answer.YesNo(false))
            expect { stack.names shouldBe listOf("Splintered Envoy", muster) }
        }
        scenario {
            alice.battlefield(cub, cub, boar)
            cascadeInto(muster, "Forest", "Forest")
            assertEquals(true, decision<Decision.May>().payable)
            answer(Answer.YesNo(true))
            decision<Decision.ChooseSubtype>()
            assertFails { answer(Answer.SubtypeChoice(Subtype("Boar"))) }
            answer(Answer.SubtypeChoice(Subtype("Bear")))
            expect { stack.names shouldBe listOf("Splintered Envoy", muster) }
        }
    }

    private val dismissal = Cards.invent("Quarry Dismissal", "{0}", "Sorcery", "Return target creature of the creature type of your choice to its owner's hand.")

    /** The creature type its target depends on is chosen before the target is looked for: a type no creature has is refused, and the only creature of the one chosen is the target
     * without being asked for, though there is another. With no creature the spell isn't cast, and nothing is asked. */
    // CR 601.2c, 608.2g
    @Test
    fun theCreatureTypeItsTargetDependsOnIsChosenFirst() {
        scenario {
            bob.battlefield(cub, boar)
            cascadeInto(dismissal, "Forest", "Forest")
            decision<Decision.ChooseSubtype>()
            assertFails { answer(Answer.SubtypeChoice(Subtype("Elf"))) }
            answer(Answer.SubtypeChoice(Subtype("Bear")))
            assertNull(pending)
            assertEquals(listOf(target(cub)), state.stackItems.getValue(card(dismissal)).targets.values.single())
            expect { stack.names shouldBe listOf("Splintered Envoy", dismissal) }
        }
        scenario {
            cascadeInto(dismissal, "Forest", "Forest")
            assertNull(pending)
            expect { stack.names shouldBe listOf("Splintered Envoy") }
        }
    }

    private val tribute = Cards.invent("Quarry Tribute", "{0}", "Sorcery", "As an additional cost to cast this spell, sacrifice a creature.\nYou gain 3 life.")
    private val shroud = Cards.invent("Quarry Shroud", "{0}", "Enchantment", "If a creature an opponent controls would die, exile it instead.")
    private val reaper = Cards.invent("Quarry Reaper", "{0}", "Enchantment", "If a nontoken creature an opponent controls would die, instead exile it and you gain 2 life.")

    /** What paying for it asks, here which of two effects exiles the creature sacrificed for it, is asked while the ability that casts it resolves, and the spell is cast with the answer. */
    // CR 601.2h, 608.2g, 616.1
    @Test
    fun whatPayingForItAsksIsAsked() = scenario {
        alice.battlefield(cub)
        bob.battlefield(shroud, reaper)
        cascadeInto(tribute, "Forest", "Forest")
        val which = decision<Decision.ChooseReplacement>()
        assertEquals(alice.id, which.player)
        answer(Answer.Replacement(which.options.single { it.source == card(reaper) }.index))
        expect {
            stack.names shouldBe listOf("Splintered Envoy", tribute)
            alice.exile has cub
            bob.life shouldBe 22
        }
        allPass()
        expect { alice.life shouldBe 23 }
    }

    /** Groups of nearly all there are, as 30 creatures of 31 for an X of 30, are found without going through every way to leave some out. */
    @Test
    fun groupsOfNearlyAllAreFoundAtOnce() {
        assertEquals(31, Answers.groups((1..31).toList(), 30, again = false).count())
        assertEquals(listOf(listOf(1, 2), listOf(1, 3), listOf(2, 3)), Answers.groups(listOf(1, 2, 3), 2, again = false).toList())
        assertEquals(6, Answers.groups(listOf(1, 2, 3), 2, again = true).count())
        assertEquals(0, Answers.groups(listOf(1, 2), 3, again = false).count())
    }

    /** Without paying its mana cost, a spell with {X} is cast with X = 0. */
    // CR 107.3b, 702.85a
    @Test
    fun withoutPayingXIsZero() = scenario {
        cascadeInto("Doomfire")
        decision<Decision.Targets>()
        answer(Answer.Targets(listOf(target("bob"))))
        expect { stack.names shouldBe listOf("Splintered Envoy", "Doomfire") }
        allPass()
        expect { bob.life shouldBe 20 }
    }

    /** A modal spell cast by an effect asks its modes, then the chosen mode's target; a sole legal target is taken. */
    // CR 601.2b, 601.2c, 608.2g
    @Test
    fun modesAreChosen() = scenario {
        bob.battlefield("Thicketwood Elves")
        cascadeInto("Grindstone Rasp")
        decision<Decision.Modes>()
        answer(Answer.Modes(listOf(0)))
        expect { stack.names shouldBe listOf("Splintered Envoy", "Grindstone Rasp") }
        assertEquals(listOf(target("Thicketwood Elves")), state.stackItems.getValue(card("Grindstone Rasp")).targets.values.single())
        // CR 608.2g: nobody got priority while the cascade trigger resolved; now the active player does
        assertEquals(alice.id, state.priority.holder)
    }

    /** A mode whose target is missing can't be chosen; the options list only the mode that works. */
    // CR 601.2c, 700.2
    @Test
    fun aModeWithoutTargetsIsRefused() = scenario {
        bob.battlefield("Thicketwood Elves")
        cascadeInto("Grindstone Rasp")
        assertFails { answer(Answer.Modes(listOf(1))) }
        val answers = Engine.options(state, alice.id).filterIsInstance<Input.Answer>()
        assertEquals(listOf(Answer.Modes(listOf(0))), answers.map { it.answer })
    }

    /** With no legal target for any mode the spell isn't cast: it goes to the bottom with the other cards. */
    // CR 601.2c, 702.85a
    @Test
    fun noModeWithTargetsIsntCast() = scenario {
        cascadeInto("Island", "Grindstone Rasp", "Forest")
        expect {
            stack.names shouldBe listOf("Splintered Envoy")
            alice.library has "Grindstone Rasp"
            alice.library has "Island"
        }
        assertTrue(state.player(alice.id).library.takeLast(2).map { state.objOrThrow(it) }.any { nameOf(it) == "Grindstone Rasp" })
    }
}
