package arcanum.engine.sets.hou

import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.Players
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.ObjectId
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * HOU fixes 5: blighting as a cost where the counters can't be put (CR 118.3, 701.68b); what was "countered this way" (only what really was,
 * CR 701.6a, 101.2; read as it last was on the Stack, CR 608.2h; a counterspell's own replacement first, CR 614.15); delayed triggers of a card
 * that went elsewhere (CR 400.7j, 603.7c); and what an effect says of the tokens it creates, for every token really created (CR 614.1a).
 */
class HouFixes5ScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val m1m1 = CounterKind.PowerToughness(-1, -1)

    private val ox = Cards.invent("Housf Ox", "{1}{W}", "Creature — Ox", "", "2/4")
    private val elk = Cards.invent("Housf Elk", "{3}{G}", "Creature — Elk", "", "3/3")
    private val quiet = Cards.invent("Housf Quiet Earth", "{1}{W}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")
    private val firm = Cards.invent("Housf Firmness", "{2}{R}", "Enchantment", "Spells and abilities can't be countered.")

    // ---- Blight as a cost (CR 118.3, 701.68b)

    private val barren = Cards.invent("Housf Barrenness", "{2}{W}", "Enchantment",
        "Players can't get counters.\nCounters can't be put on artifacts, creatures, enchantments, or lands.")
    private val imp = Cards.invent("Housf Imp", "{B}", "Creature — Imp", "{0}, Blight 1: Draw a card.", "1/3")
    private val thorny = Cards.invent("Housf Thorny Toad", "{G}", "Creature — Frog", "Ward—Blight 1.", "2/2")
    private val slay = Cards.invent("Housf Slay", "{0}", "Instant", "Destroy target creature.")
    private val pyre = Cards.invent("Housf Pyre", "{0}", "Sorcery", "As an additional cost to cast this spell, blight 1.\nDraw a card.")
    private val wither = Cards.invent("Housf Withering", "{0}", "Sorcery", "As an additional cost to cast this spell, blight X. X can't be greater than the " +
        "greatest toughness among creatures you control.\nHousf Withering deals X damage to each opponent. You gain 1 life.")

    // CR 118.3, 701.68b: the counters can't be put, so the cost can't be paid
    @Test
    fun blightingThatCantPutTheCountersPaysNoCost() {
        for (enchantment in listOf(barren, "Forest")) scenario {
            alice.battlefield(enchantment, imp)
            alice.library("Island")
            if (enchantment == barren) assertFailsWith<IllegalArgumentException> { alice.activates(imp, choosing = listOf(imp)) }
            else {
                alice.activates(imp, choosing = listOf(imp))
                resolveAll()
                expect { alice.hand has "Island" }
            }
        }
        for (enchantment in listOf(barren, "Forest")) scenario {
            alice.battlefield(enchantment, ox)
            alice.hand(pyre)
            alice.library("Island")
            if (enchantment == barren) assertFailsWith<IllegalArgumentException> { alice.casts(pyre, choosing = listOf(ox)) }
            else {
                alice.casts(pyre, choosing = listOf(ox))
                resolveAll()
                expect { alice.hand has "Island" }
            }
        }
    }

    // CR 118.3, 702.21a: nor for ward
    @Test
    fun blightingThatCantPutTheCountersPaysNoWard() {
        for ((enchantment, dies) in listOf(barren to false, "Forest" to true)) scenario {
            alice.battlefield(enchantment, ox)
            alice.hand(slay)
            bob.battlefield(thorny)
            alice.casts(slay, target = thorny)
            playOut(ox)
            expect { if (dies) bob.graveyard has thorny else bob.battlefield has thorny }
        }
    }

    private val sprout = Cards.invent("Housf Sprout", "{G}", "Creature — Plant", "{T}: Add {G}.", "1/3")
    private val pit = Cards.invent("Housf Pit", "{1}", "Artifact", "{1}, Blight 1: You gain 1 life.")

    // CR 118.3, 601.2g, 601.2h: the counters can't be put once the creature is tapped for the mana, before the costs are paid
    @Test
    fun theCountersMustStillBePutAsTheCostIsPaid() {
        for (barred in listOf(false, true)) scenario {
            alice.battlefield(sprout, pit)
            if (barred) effect(alice, Mechanic.Replacement(arcanum.api.EventPattern.CountersPut(arcanum.api.ObjectFilter.HasStatus(arcanum.api.Status.Tapped)), modify = listOf(arcanum.api.Modification.Skip)))
            val before = alice.life
            if (barred) assertFailsWith<IllegalArgumentException> { alice.activates(pit, paying = listOf(sprout), choosing = listOf(sprout)) }
            else {
                alice.activates(pit, paying = listOf(sprout), choosing = listOf(sprout))
                resolveAll()
                expect { sprout.counters(m1m1) shouldBe 1 }
                assertEquals(before + 1, alice.life)
            }
        }
    }

    // CR 118.5, 701.68a: no counters to put is no counter that can't be put
    @Test
    fun blightingZeroIsPaidWhereNoCountersCanBePut() = scenario {
        alice.battlefield(barren, ox)
        alice.hand(wither)
        alice.casts(wither, x = 0, choosing = listOf(ox))
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    // ---- Countered this way (CR 701.6a, 101.2, 614.15)

    private val breath = Cards.invent("Housf Breath", "{R}", "Sorcery", "You gain 1 life.")
    private val sure = Cards.invent("Housf Sure Breath", "{2}{R}", "Sorcery", "This spell can't be countered.\nYou gain 1 life.")
    private val again = Cards.invent("Housf Breath Again", "{R}", "Sorcery", "You gain 1 life.\nFlashback {0}")
    private val scatter = Cards.invent("Housf Scatter", "{0}", "Instant",
        "Counter target spell. If that spell is countered this way, exile it instead of putting it into its owner's graveyard.")
    private val lapse = Cards.invent("Housf Lapse", "{0}", "Instant",
        "Counter target spell. If that spell is countered this way, put it on top of its owner's library instead of into that player's graveyard.")
    private val rebuff = Cards.invent("Housf Rebuff", "{0}", "Instant",
        "Counter target spell. If that spell is countered this way, put it into its owner's hand instead of into that player's graveyard.")
    private val decree = Cards.invent("Housf Royal Decree", "{0}", "Instant", "Counter target spell. If a permanent spell is countered this way, exile it " +
        "instead of putting it into its owner's graveyard. You may cast that card without paying its mana cost for as long as it remains exiled.")

    // CR 101.2: it resolves, and goes to the graveyard as usual
    @Test
    fun aSpellThatCantBeCounteredGoesToItsGraveyard() {
        for (counter in listOf(scatter, lapse, rebuff, decree)) scenario {
            alice.hand(sure)
            bob.hand(counter)
            alice.castsWithoutCosts(sure)
            bob.castsWithoutCosts(counter, target = sure)
            resolveAll()
            expect {
                alice.life shouldBe 21
                alice.graveyard has sure
            }
        }
    }

    // CR 614.15, 616.1a: the spell's own replacement comes first, so the card never would go to a graveyard
    @Test
    fun theCounterspellsOwnReplacementComesFirst() {
        for (counter in listOf(scatter, lapse, rebuff, decree)) scenario {
            turn(active = bob)
            alice.battlefield(quiet)
            alice.hand(ox)
            bob.hand(counter)
            alice.castsWithoutCosts(ox)
            bob.castsWithoutCosts(counter, target = ox)
            resolveAll()
            expect {
                when (counter) {
                    lapse -> alice.library has ox
                    rebuff -> alice.hand has ox
                    else -> alice.exile has ox
                }
            }
            if (counter == decree) {
                bob.casts(ox)
                resolveAll()
                expect { bob.battlefield has ox }
            }
        }
    }

    // CR 702.34a: whatever the counterspell says, the card cast with flashback is exiled as it leaves the Stack
    @Test
    fun aFlashbackSpellCounteredThisWayIsExiled() {
        for (counter in listOf(lapse, rebuff)) scenario {
            alice.graveyard(again)
            bob.hand(counter)
            alice.casts(again)
            bob.castsWithoutCosts(counter, target = again)
            resolveAll()
            expect {
                alice.exile has again
                alice.life shouldBe 20
            }
        }
    }

    private val binder = Cards.invent("Housf Binder", "{0}", "Creature — Merfolk", "When this creature enters, counter up to one target activated or triggered " +
        "ability. If an ability of an artifact, creature, or planeswalker is countered this way, that permanent loses all abilities for as long as this " +
        "creature remains on the battlefield.", "3/2")
    private val fount = Cards.invent("Housf Fount", "{1}", "Artifact", "{0}: You gain 1 life.")

    // CR 101.2: an ability that can't be countered resolves, and its permanent is left alone
    @Test
    fun aPermanentWhoseAbilityCantBeCounteredIsLeftAlone() {
        for ((enchantment, countered) in listOf(firm to false, "Forest" to true)) {
            scenario {
                alice.battlefield(fount, enchantment)
                bob.hand(binder)
                alice.activates(fount)
                val ability = state.stack.single()
                bob.castsWithoutCosts(binder)
                allPass()
                answer(Answer.Targets(listOf(TargetRef.Object(ability))))
                playOut()
                expect { alice.life shouldBe if (countered) 20 else 21 }
                assertEquals(countered, view()[card(fount)]!!.characteristics!!.abilities.isEmpty())
            }
        }
    }

    // ---- The countered spell as it last was (CR 608.2h), a copy of a spell included (CR 707.10a: it is no card anywhere afterwards)

    private val echo = Cards.invent("Housf Echo", "{0}", "Instant", "Copy target instant or sorcery spell. You may choose new targets for the copy.")
    private val twin = Cards.invent("Housf Twinning", "{0}", "Instant", "Copy target creature spell.")
    private val swarm = Cards.invent("Housf Swarm", "{X}{U}", "Sorcery", "You gain X life.")
    private val chief = Cards.invent("Housf Chief", "{2}{R}", "Legendary Creature — Goblin Warrior", "", "3/2")
    private val swindle = Cards.invent("Housf Swindle", "{0}", "Instant", "Counter target spell. Create X Treasure tokens, where X is that spell's mana value.")
    private val song = Cards.invent("Housf Song", "{0}", "Instant",
        "Counter target enchantment, instant, or sorcery spell. Its controller creates a 2/2 blue Bird creature token with flying.")
    private val mills = Cards.invent("Housf Politeness", "{0}", "Instant", "Counter target spell. Its controller mills three cards.")
    private val gale = Cards.invent("Housf Gale", "{0}", "Instant", "Counter target creature spell. If it was a legendary spell, draw a card.")
    private val whelk = Cards.invent("Housf Whelk", "{0}", "Creature — Illusion", "When this creature enters, counter target spell. Put X +1/+1 counters on this " +
        "creature, where X is that spell's mana value.", "1/1")
    private val drain = Cards.invent("Housf Drain", "{0}", "Instant",
        "Counter target spell. At the beginning of your next main phase, add an amount of {C} equal to that spell's mana value.")

    /** Alice casts [spell] and Carol [copier] on it: Carol's copy, on the Stack. Bob has [bobs] in hand and Alice [alices]. */
    private fun Scenario.copied(spell: String, copier: String, bobs: String, x: Int? = null, alices: List<String> = emptyList()): ObjectId {
        alice.hand(spell, *alices.toTypedArray())
        carol.hand(copier)
        bob.hand(bobs)
        alice.castsWithoutCosts(spell, x = x)
        carol.castsWithoutCosts(copier, target = spell)
        val before = state.stack.toSet()
        allPass()
        return state.stack.single { it !in before }
    }

    /** Alice passes and Bob counters [item], a spell or ability on the Stack, with [counter], which resolves. */
    private fun Scenario.counters(counter: String, item: ObjectId) {
        alice.passes()
        bob.casts(counter)
        answer(Answer.Targets(listOf(TargetRef.Object(item))))
        allPass()
    }

    // CR 202.3e, 608.2h: X is the one announced, for the spell on the Stack and for a copy of it
    @Test
    fun theCounteredSpellsManaValueHasItsX() {
        scenario {
            alice.hand(swarm)
            bob.hand(swindle)
            alice.castsWithoutCosts(swarm, x = 3)
            bob.castsWithoutCosts(swindle, target = swarm)
            resolveAll()
            expect { alice.life shouldBe 20 }
            assertEquals(4, tokens("Treasure Token").size + tokens("Treasure").size)
        }
        scenario(players = 3) {
            counters(swindle, copied(swarm, echo, swindle, x = 3))
            assertEquals(4, tokens("Treasure Token").size + tokens("Treasure").size)
            resolveAll()
            expect {
                carol.life shouldBe 20
                alice.life shouldBe 23
            }
        }
        scenario(players = 3) {
            val copy = copied(swarm, echo, whelk, x = 3)
            bob.castsWithoutCosts(whelk)
            allPass()
            answer(Answer.Targets(listOf(TargetRef.Object(copy))))
            allPass()
            expect { whelk.counters(p1p1) shouldBe 4 }
        }
    }

    // CR 608.2h, 106.4: the mana added on the next main phase is the mana value the countered spell had, X included
    @Test
    fun theManaAddedLaterIsTheCounteredSpellsManaValue() {
        for (copy in listOf(false, true)) scenario(players = 3) {
            if (copy) counters(drain, copied(swarm, echo, drain, x = 3))
            else {
                alice.hand(swarm)
                bob.hand(drain)
                alice.castsWithoutCosts(swarm, x = 3)
                bob.castsWithoutCosts(drain, target = swarm)
            }
            resolveAll()
            beginStep(TurnStep.PrecombatMain, bob)
            playOut()
            assertEquals(4, state.player(bob.id).manaPool.size, "copy: $copy")
        }
    }

    // CR 608.2h, 707.10: Carol controlled the copy, though Alice cast the spell
    @Test
    fun aCounteredCopysControllerIsWhoLastControlledIt() {
        scenario(players = 3) {
            counters(song, copied(breath, echo, song))
            assertEquals(listOf(carol.id), state.battlefield.filter { state.obj(it)!!.token }.map { view()[it]!!.controller })
        }
        scenario(players = 3) {
            listOf(alice, bob, carol).forEach { it.library("Forest", "Forest", "Forest", "Forest") }
            counters(mills, copied(breath, echo, mills))
            assertEquals(listOf(0, 0, 3), listOf(alice, bob, carol).map { p -> state.player(p.id).graveyard.count { state.obj(it)!!.definition.faces[0].name == "Forest" } })
        }
    }

    // CR 608.2h: "it was a legendary spell" as it was on the Stack
    @Test
    fun aCounteredCopyWasALegendarySpell() {
        for ((spell, drawn) in listOf(chief to 1, ox to 0)) scenario(players = 3) {
            bob.library("Forest", "Forest")
            counters(gale, copied(spell, twin, gale))
            assertEquals(drawn, state.player(bob.id).hand.size, spell)
        }
    }

    private val rejection = Cards.invent("Housf Rejection", "{0}", "Instant", "Counter all spells your opponents control and all abilities your opponents " +
        "control. Create a 1/1 blue and black Faerie creature token with flying for each spell and ability countered this way.")

    // CR 701.6a, 101.2: a copy and a card exiled instead were countered; a spell that can't be countered wasn't
    @Test
    fun eachSpellReallyCounteredCounts() = scenario(players = 3) {
        alice.battlefield(quiet)
        copied(breath, echo, rejection, alices = listOf(sure))
        alice.castsWithoutCosts(sure)
        bob.castsWithoutCosts(rejection)
        allPass()
        assertEquals(2, state.battlefield.count { state.obj(it)!!.token })
    }

    // ---- Delayed triggers of a card that went elsewhere (CR 400.7j, 603.7c)

    private val priest = Cards.invent("Housf Priest", "{1}{W}", "Creature — Human Cleric", "If a nontoken creature would enter and it wasn't cast, exile it instead.", "2/2")
    private val summons = Cards.invent("Housf Summons", "{0}", "Sorcery", "Search your library for an artifact or creature card, put it onto the battlefield, then " +
        "shuffle. It gains haste. Return it to your hand at the beginning of the next end step.")
    private val sneak = Cards.invent("Housf Sneak", "{0}", "Sorcery", "You may put a creature card from your hand onto the battlefield. That creature gains haste. " +
        "Sacrifice that creature at the beginning of the next end step.")
    private val undoing = Cards.invent("Housf Undoing", "{0}", "Sorcery", "Destroy target creature. Return that card to the battlefield under its owner's control " +
        "at the beginning of the next end step.")
    private val away = Cards.invent("Housf Away", "{0}", "Instant", "Exile target creature. Return that card to the battlefield under its owner's control at the beginning of the next end step.")
    private val patient = Cards.invent("Housf Patient", "{0}", "Sorcery", "Choose up to one target creature. When it dies this turn, return that card to the " +
        "battlefield under its owner's control with a +1/+1 counter on it at the beginning of the next end step.")

    private val encounter = Cards.invent("Housf Encounter", "{0}", "Sorcery", "Shuffle your library, then mill four cards. Put each creature card milled this way " +
        "onto the battlefield. They gain haste. At the beginning of the next end step, return those creatures to their owner's hand.")

    // CR 603.7c: the creature is no permanent to return or sacrifice: the card stays in exile
    @Test
    fun aCreatureExiledInsteadOfEnteringStaysInExile() {
        for (other in listOf(priest, "Forest")) for (spell in listOf(summons, sneak, encounter)) scenario {
            fun named(ids: Collection<ObjectId>) = ids.any { nameOf(state.objOrThrow(it)) == ox }
            alice.battlefield(other)
            if (spell == sneak) alice.hand(ox) else alice.library(ox, "Forest", "Island", "Swamp")
            alice.hand(spell)
            alice.castsWithoutCosts(spell)
            playOut(ox)
            assertTrue(named(if (other == priest) state.exile else state.battlefield), "after $spell with $other")
            advanceTo(TurnStep.End)
            playOut(ox)
            assertTrue(named(if (other == priest) state.exile else if (spell == sneak) state.player(alice.id).graveyard else state.player(alice.id).hand),
                "at the end step, $spell with $other")
        }
    }

    // CR 400.7j: the destroyed creature's card is found in exile, the public zone it went to instead
    @Test
    fun aCardExiledInsteadIsReturnedAtTheEndStep() {
        for (enchantment in listOf(quiet, "Forest")) {
            scenario {
                alice.battlefield(enchantment)
                alice.hand(undoing)
                bob.battlefield(ox)
                alice.castsWithoutCosts(undoing, target = ox)
                resolveAll()
                expect { bob.battlefield lacks ox }
                advanceTo(TurnStep.End)
                playOut()
                expect { bob.battlefield has ox }
            }
        }
    }

    // CR 400.7, 603.7c: a card that left exile and came back is another object
    @Test
    fun aCardThatLeftExileMeanwhileIsntReturned() {
        for (moved in listOf(true, false)) scenario {
            alice.hand(away)
            bob.battlefield(ox)
            alice.castsWithoutCosts(away, target = ox)
            resolveAll()
            if (moved) {
                move(ox, arcanum.api.Zone.Graveyard)
                move(ox, arcanum.api.Zone.Exile)
            }
            advanceTo(TurnStep.End)
            playOut()
            expect { if (moved) bob.exile has ox else bob.battlefield has ox }
        }
    }

    // CR 110.2a: under its owner's control, though Bob controlled it
    @Test
    fun aStolenCreatureComesBackToItsOwner() = scenario(players = 3) {
        alice.hand(away)
        carol.battlefield(ox)
        effect(bob, Mechanic.ControlledBy(Players.You), on = listOf(ox), duration = Duration.Indefinitely)
        alice.castsWithoutCosts(away, target = ox)
        resolveAll()
        advanceTo(TurnStep.End)
        playOut()
        expect { ox.controller shouldBe carol.id }
        expect { carol.battlefield has ox }
    }

    @Test
    fun thePatientComesBackOnlyIfItDied() {
        for ((enchantment, back) in listOf(quiet to false, "Forest" to true)) scenario {
            alice.battlefield(enchantment)
            alice.hand(patient, slay)
            bob.battlefield(ox)
            alice.castsWithoutCosts(patient, target = ox)
            resolveAll()
            alice.castsWithoutCosts(slay, target = ox)
            resolveAll()
            advanceTo(TurnStep.End)
            playOut()
            expect {
                if (back) { bob.battlefield has ox; ox.counters(p1p1) shouldBe 1 } else bob.exile has ox
            }
        }
    }

    // ---- What an effect says of the tokens it creates holds for all of them (CR 614.1a, 603.7c)

    private val doubler = Cards.invent("Housf Doubling", "{3}{G}", "Enchantment",
        "If one or more tokens would be created under your control, twice that many of those tokens are created instead.")
    private val nest = Cards.invent("Housf Nest", "{2}{G}", "Enchantment",
        "If one or more tokens would be created under your control, those tokens plus that many 1/1 green Squirrel creature tokens are created instead.")
    private val visit = Cards.invent("Housf Visit", "{3}{W}{W}", "Enchantment", "If one or more creature tokens would be created under your control, that many 4/4 " +
        "white Angel creature tokens with flying and vigilance are created instead.")

    /** How many tokens one becomes: twice, one more, or another one. */
    private val replacers = listOf("Forest" to 1, doubler to 2, nest to 2, visit to 1)

    private fun Scenario.allTokens() = state.battlefield.filter { state.obj(it)!!.token }

    private val flames = Cards.invent("Housf Flames", "{0}", "Sorcery",
        "Create two 3/1 red Elemental creature tokens with haste. Sacrifice them at the beginning of the next end step.")
    private val mirage = Cards.invent("Housf Mirage", "{0}", "Sorcery",
        "Create a token that's a copy of target creature. That token gains haste. Exile it at the beginning of the next end step.")

    @Test
    fun allTheTokensGoAtTheEndStep() {
        for ((enchantment, each) in replacers) scenario {
            alice.battlefield(enchantment)
            alice.hand(flames)
            alice.castsWithoutCosts(flames)
            playOut()
            assertEquals(2 * each, allTokens().size, enchantment)
            advanceTo(TurnStep.End)
            playOut()
            assertEquals(0, allTokens().size, enchantment)
        }
    }

    @Test
    fun allTheTokensGainHasteAndGo() {
        for ((enchantment, each) in replacers) scenario {
            alice.battlefield(enchantment)
            bob.battlefield(ox)
            alice.hand(mirage)
            alice.castsWithoutCosts(mirage, target = ox)
            playOut()
            assertEquals(each, allTokens().size, enchantment)
            assertTrue(allTokens().all { id -> view()[id]!!.characteristics!!.abilities.any { it.ability == Keyword.Haste } }, enchantment)
            advanceTo(TurnStep.End)
            playOut()
            assertEquals(0, allTokens().size, enchantment)
        }
    }

    private val venom = Cards.invent("Housf Venom", "{0}", "Sorcery",
        "Create a 1/1 black Insect creature token, then mill two cards. Put a deathtouch counter on the token if a black card was milled this way.")
    private val shade = Cards.invent("Housf Shade", "{1}{B}", "Creature — Shade", "", "1/1")

    @Test
    fun allTheTokensGetTheCounters() {
        for ((enchantment, each) in replacers) scenario {
            alice.battlefield(enchantment)
            alice.hand(venom)
            alice.library(shade, "Forest")
            alice.castsWithoutCosts(venom)
            playOut()
            assertEquals(List(each) { 1 }, allTokens().map { state.obj(it)!!.counters(CounterKind.Keyword(Keyword.Deathtouch.kind)) }, enchantment)
        }
    }

    private val illusionist = Cards.invent("Housf Illusionist", "{0}", "Creature — Human Villain", "When Housf Illusionist enters, create a 3/3 blue Illusion " +
        "Villain creature token for each nontoken Villain you control. Exile those tokens when Housf Illusionist leaves the battlefield.", "3/3")
    @Test
    fun allTheTokensGoWithTheirSource() {
        for ((enchantment, each) in replacers) scenario {
            alice.battlefield(enchantment)
            bob.battlefield(ox)
            alice.hand(illusionist, slay)
            alice.castsWithoutCosts(illusionist)
            playOut(ox)
            assertEquals(each, allTokens().size, enchantment)
            alice.castsWithoutCosts(slay, target = illusionist)
            playOut()
            assertEquals(0, allTokens().size, enchantment)
        }
    }

    private val raider = Cards.invent("Housf Raider", "{1}{R}", "Creature — Human Pirate", "Whenever this creature attacks, create a 1/1 red Monkey creature token " +
        "that's tapped and attacking. Exile that token at end of combat.", "1/3")

    @Test
    fun allTheTokensAttackAndGoAtEndOfCombat() {
        for ((enchantment, each) in replacers) scenario(players = 3) {
            alice.battlefield(enchantment, raider)
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks(raider, defender = "carol")
            playOut()
            if (pending is arcanum.engine.decision.Decision.ChooseOption || pending is arcanum.engine.decision.Decision.Targets) playOut("carol")
            assertEquals(each, allTokens().size, enchantment)
            assertEquals(each + 1, state.combat!!.attackers.size, enchantment)
            advanceTo(TurnStep.EndOfCombat)
            playOut()
            assertEquals(0, allTokens().size, enchantment)
        }
    }

    private val pact = Cards.invent("Housf Pact", "{0}", "Sorcery", "Exile the top card of your library face down and look at it. Create a 2/2 colorless Spirit " +
        "creature token. When that token leaves the battlefield, put the exiled card into your hand.")

    // CR 603.7b: the first of the tokens to leave is "that token" too
    @Test
    fun anyOfTheTokensLeavingGivesTheCard() {
        for ((enchantment) in replacers) scenario {
            alice.battlefield(enchantment)
            alice.library(elk)
            alice.hand(pact, slay)
            alice.castsWithoutCosts(pact)
            playOut()
            alice.casts(slay)
            answer(Answer.Targets(listOf(TargetRef.Object(allTokens().last()))))
            playOut()
            expect { alice.hand has elk }
        }
    }

    private val theft = Cards.invent("Housf Theft", "{0}", "Instant", "Gain control of target creature.")

    // CR 701.21a: Alice can't sacrifice the tokens Bob controls now
    @Test
    fun aTokenAnotherPlayerControlsIsntSacrificed() = scenario(players = 3) {
        alice.hand(flames)
        bob.hand(theft)
        alice.castsWithoutCosts(flames)
        playOut()
        val stolen = allTokens().first()
        alice.passes()
        bob.casts(theft)
        answer(Answer.Targets(listOf(TargetRef.Object(stolen))))
        resolveAll()
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(listOf(stolen), allTokens())
    }

    private val visions = Cards.invent("Housf Visions", "{X}", "Sorcery", "Exile X target creature cards from graveyards. For each creature card exiled this way, " +
        "create a token that's a copy of it. At the beginning of your next end step, sacrifice those tokens.")
    private val invasion = Cards.invent("Housf Invasion", "{X}", "Sorcery", "Choose X target creatures your opponents control. For each of them, create a token " +
        "that's a copy of that creature, except it has changeling. Those tokens gain haste. Exile those tokens at the beginning of the next end step.")
    private val dusk = Cards.invent("Housf Dusk", "{X}", "Sorcery", "Destroy up to X target artifacts. If X is 5 or more, for each artifact destroyed this way, " +
        "create a token that's a copy of it. Those tokens gain haste. Exile them at the beginning of the next end step.")
    private val trinket = Cards.invent("Housf Trinket", "{1}", "Artifact", "")
    private val bauble = Cards.invent("Housf Bauble", "{2}", "Artifact", "")

    // CR 608.2f, 603.7c: the tokens of the whole loop are "those tokens"
    @Test
    fun theTokensOfAWholeLoopGainHasteAndGo() {
        for ((enchantment, each) in replacers) for (spell in listOf(visions, invasion, dusk)) scenario(players = 3) {
            if (spell == dusk && enchantment == visit) return@scenario // no creature tokens
            alice.battlefield(enchantment)
            alice.hand(spell)
            when (spell) {
                visions -> { bob.graveyard(ox); carol.graveyard(elk) }
                invasion -> { bob.battlefield(ox); carol.battlefield(elk) }
                else -> { bob.battlefield(trinket); carol.battlefield(bauble) }
            }
            alice.castsWithoutCosts(spell, targets = if (spell == dusk) listOf(trinket, bauble) else listOf(ox, elk), x = if (spell == dusk) 5 else 2)
            playOut()
            assertEquals(2 * each, allTokens().size, "$enchantment, $spell")
            if (spell != visions) assertTrue(allTokens().all { id -> view()[id]!!.characteristics!!.abilities.any { it.ability == Keyword.Haste } }, "$enchantment, $spell")
            advanceTo(TurnStep.End)
            playOut()
            assertEquals(0, allTokens().size, "$enchantment, $spell")
        }
    }

    private val blade = Cards.invent("Housf Blade", "{0}", "Artifact — Equipment", "Living weapon\nEquipped creature gets +1/+1.\nEquip {3}")

    // CR 702.92a, 614.1a: attached to one of the tokens created
    @Test
    fun theLivingWeaponIsAttachedToATokenReallyCreated() {
        for ((enchantment, left) in listOf("Forest" to 1, doubler to 1, visit to 1)) scenario {
            alice.battlefield(enchantment)
            alice.hand(blade)
            alice.castsWithoutCosts(blade)
            playOut("Phyrexian Germ Token", "Phyrexian Germ", "Germ Token", "Angel Token")
            assertEquals(left, allTokens().size, enchantment)
            assertEquals(TargetRef.Object(allTokens().single()), state.obj(card(blade))!!.attachedTo, enchantment)
        }
    }

    // CR 608.2h, 202.3e: the mana spent on the countered spell against the mana value it had; a copy had none spent
    private val unweave = Cards.invent("Housf Unweave", "{0}", "Instant",
        "Counter target spell. If the amount of mana spent to cast that spell was less than its mana value, you draw a card.")

    @Test
    fun aCounteredCopyHadNoManaSpentOnIt() = scenario(players = 3) {
        bob.library("Forest", "Forest")
        counters(unweave, copied(swarm, echo, unweave, x = 3))
        assertEquals(1, state.player(bob.id).hand.size)
    }

    // CR 603.7c, 111.7: an exiled token isn't returned
    @Test
    fun anExiledTokenDoesntComeBack() = scenario {
        alice.hand(flames, away)
        alice.castsWithoutCosts(flames)
        playOut()
        alice.castsWithoutCosts(away, target = nameOf(state.objOrThrow(allTokens().first())))
        resolveAll()
        advanceTo(TurnStep.End)
        playOut()
        assertEquals(0, allTokens().size)
    }
}
