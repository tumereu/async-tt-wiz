package arcanum.engine.sets.dka

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
import arcanum.api.CounterKind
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
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.ScenarioPlayer
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Dark Ascension's sweep in play: siblings of its fixes. What happened "this way" counts tokens and cards a replacement effect sent elsewhere by what the
 * instruction says (destroyed, sacrificed, discarded, exiled), abilities gained as an effect resolves stay what they were, and a keyword's ability another object
 * lent is that keyword's everywhere and says its whole line. Invented names carry wordings merged from real templates. */
class DkaSweepScenariosTest {
    private val bear = Cards.invent("Dka Swp Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Dka Swp Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val muster = Cards.invent("Dka Swp Muster", "{0}", "Sorcery", "Each player creates a 1/1 white Soldier creature token.")
    private val banishment = Cards.invent("Dka Swp Banishment", "{2}{W}", "Enchantment", "If a creature would die, exile it instead.")
    private val void = Cards.invent("Dka Swp Void", "{2}{W}", "Enchantment", "If a card would be put into a graveyard from anywhere, exile it instead.")
    private val slay = Cards.invent("Dka Swp Slay", "{0}", "Instant", "Destroy target creature.")

    private fun Scenario.libraries() = players.forEach { it.library("Island", "Island", "Island", "Island", "Island") }
    private fun Scenario.handSize(player: ScenarioPlayer) = state.objects.values.count { it.zone == Zone.Hand && it.owner == player.id }

    // ---- This way: tokens, and what a replacement moved elsewhere

    // CR 111.7, 608.2c: tokens exiled are exiled, though they have ceased to exist when the game next checks
    @Test
    fun exiledTokensWereExiledThisWay() = scenario(players = 3) {
        libraries()
        alice.battlefield(bear)
        alice.hand(muster, Cards.invent("Dka Swp Sweeping Light", "{0}", "Sorcery", "Exile all creatures. For each token exiled this way, draw a card."))
        alice.casts(muster)
        resolveAll()
        alice.casts("Dka Swp Sweeping Light")
        resolveAll()
        assertEquals(3, handSize(alice))
        expect { alice.exile has bear }
    }

    // CR 701.8b, 614.6: "destroyed this way" is what was destroyed, tokens too, also when it was exiled instead of going to a graveyard; a regenerated one wasn't (CR 701.19a)
    @Test
    fun whatWasDestroyedCountsWhereverItWent() {
        val ruin = Cards.invent("Dka Swp Ruin", "{0}", "Sorcery", "Destroy all creatures. You gain 1 life for each creature destroyed this way.")
        val souls = Cards.invent("Dka Swp Souls", "{0}", "Sorcery", "Destroy all creatures. For each creature destroyed this way, its controller creates a 2/2 black Zombie creature token.")
        val mend = Cards.invent("Dka Swp Mend", "{0}", "Instant", "Regenerate target creature.")
        for (banished in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(bear)
            bob.battlefield(ogre, *(if (banished) arrayOf(banishment) else emptyArray()))
            alice.hand(muster, muster, mend, ruin, souls)
            alice.casts(muster)
            resolveAll()
            alice.casts(mend, target = ogre)
            resolveAll()
            alice.casts(ruin)
            resolveAll()
            // CR 616.1: with both, Bob chooses to regenerate his Ogre
            (pending as? Decision.ChooseReplacement)?.let { d ->
                answer(Answer.Replacement(d.options.single { it.text?.startsWith("Regenerate") == true }.index))
                resolveAll()
            }
            expect {
                // her Bear and three Soldiers; Bob's Ogre regenerated
                alice.life shouldBe 24
                bob.battlefield has ogre
            }
            alice.casts(muster)
            resolveAll()
            alice.casts(souls)
            resolveAll()
            // three Soldiers, and Bob's Ogre, which isn't shielded any more
            assertEquals(listOf(alice.id, bob.id, bob.id, carol.id), tokens("Zombie Token").map { state.objOrThrow(it).controller!! }.sortedBy { it.value })
        }
    }

    // CR 701.21a, 614.6: a token sacrificed is sacrificed, whether it dies or is exiled instead
    @Test
    fun aSacrificedTokenWasSacrificedThisWay() {
        val tithe = Cards.invent("Dka Swp Tithe", "{0}", "Sorcery", "Each player sacrifices a creature of their choice. If a token was sacrificed this way, draw a card.")
        for (banished in listOf(false, true)) for (token in listOf(false, true)) scenario(players = 3) {
            libraries()
            if (banished) bob.battlefield(banishment)
            if (!token) alice.battlefield(bear)
            alice.hand(muster, tithe)
            if (token) { alice.casts(muster); resolveAll() }
            alice.casts(tithe)
            resolveAll()
            assertEquals((if (token) 0 else 1) + (if (token) 1 else 0), handSize(alice))
        }
    }

    // CR 701.9c, 701.17a, 614.6: cards discarded or milled and exiled instead were still discarded or milled
    @Test
    fun cardsDiscardedOrMilledIntoExileCount() {
        val purge = Cards.invent("Dka Swp Purge", "{0}", "Sorcery", "Each player discards their hand. You gain 2 life for each creature card discarded this way.")
        val silt = Cards.invent("Dka Swp Silt", "{0}", "Sorcery", "Each player mills two cards. You gain 2 life for each creature card milled this way.")
        for (voided in listOf(false, true)) scenario(players = 3) {
            players.forEach { it.library(bear, "Island", "Island") }
            if (voided) bob.battlefield(void)
            alice.hand(silt, purge)
            bob.hand(ogre, "Island")
            carol.hand(bear)
            alice.casts(silt)
            resolveAll()
            expect { alice.life shouldBe 26 }
            alice.casts(purge)
            resolveAll()
            expect {
                alice.life shouldBe 30
                (if (voided) bob.exile else bob.graveyard) has ogre
            }
        }
    }

    // CR 603.12, 608.2h, 111.7: a reflexive trigger resolves after the tokens it asks about ceased to exist: read as they last existed
    @Test
    fun aReflexiveTriggerCountsTokensThatCeasedToExist() {
        val types = Objects.Where(Objects.Bound("destroyed"), ObjectFilter.Type(CardType.Creature))
        val spell = Cards.define("Dka Swp Afterclap", CardDefinition(Layout.Normal, listOf(FaceDefinition("Dka Swp Afterclap", ManaCost.parse("{0}"), types = listOf(CardType.Sorcery),
            abilities = listOf(Ability.Spell(Instructions(steps = listOf(
                Step.Do(Effect.Destroy(Objects.Each(ObjectFilter.Type(CardType.Creature)), postBind = "destroyed", arrivedOnly = true)),
                Step.Do(Effect.ReflexiveTrigger(Instructions(steps = listOf(Step.Do(Effect.GainLife(Players.You, Value.Count(types)))))))))))))))
        scenario(players = 3) {
            alice.battlefield(bear)
            alice.hand(muster, spell)
            alice.casts(muster)
            resolveAll()
            alice.casts(spell)
            resolveAll()
            assertEquals(0, tokens("Soldier Token").size)
            expect { alice.life shouldBe 24 }
        }
    }

    // ---- Abilities gained as an effect resolved

    private fun slot(name: String, filter: ObjectFilter, distinct: List<String> = emptyList()) =
        TargetSlot(name, TargetKind.Objects(filter), min = Value.Fixed(1), max = Value.Fixed(1), distinctFrom = distinct)

    /** "Target creature gains all activated and triggered abilities of another target permanent until end of turn." */
    private val lending = Cards.define("Dka Swp Lending", CardDefinition(Layout.Normal, listOf(FaceDefinition("Dka Swp Lending", ManaCost.parse("{0}"), types = listOf(CardType.Instant),
        abilities = listOf(Ability.Spell(Instructions(
            targets = listOf(slot("creature", ObjectFilter.Type(CardType.Creature)), slot("lender", ObjectFilter.InZone(Zone.Battlefield), listOf("creature"))),
            steps = listOf(Step.Do(Effect.ApplyMechanics(listOf(Mechanic.GainAbilitiesOf(Objects.Target("lender"), triggered = true, asResolved = true)),
                Affected.Objects(Objects.Target("creature")), Duration.EndOfTurn))))))))))

    private fun Scenario.abilities(name: String): List<Ability> = view()[card(name)]?.characteristics?.abilities.orEmpty().map { it.ability }
    private fun Scenario.activated(name: String): List<String?> = abilities(name).filterIsInstance<Ability.Activated>().map { it.text }
    private fun Scenario.triggered(name: String): List<String?> = abilities(name).filterIsInstance<Ability.Triggered>().map { it.text }
    private fun Scenario.mayActivate(player: ScenarioPlayer, name: String): Int =
        Engine.options(state, player.id).filterIsInstance<Input.Activate>().filter { it.source == card(name) }.distinctBy { it.ability }.size

    // CR 608.2h, 611.2c: triggered abilities gained as the effect resolved, ward's too, stay when the permanent they are from is gone
    @Test
    fun triggeredAbilitiesGainedStayWhenTheLenderLeaves() = scenario(players = 3) {
        val herald = Cards.invent("Dka Swp Herald", "{1}{W}", "Creature — Human", "Ward {2}\nWhenever this creature attacks, you gain 3 life.", "1/1")
        alice.battlefield(bear, herald)
        alice.hand(lending)
        carol.hand(Cards.invent("Dka Swp Jolt", "{0}", "Instant", "Dka Swp Jolt deals 1 damage to target creature."), slay)
        alice.casts(lending, targets = listOf(bear, herald))
        resolveAll()
        move(herald, Zone.Graveyard)
        assertEquals(listOf<String?>("Ward {2}", "Whenever this creature attacks, you gain 3 life."), triggered(bear))
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bear, defender = "bob")
        resolveAll()
        expect { alice.life shouldBe 23 }
        alice.passes()
        bob.passes()
        carol.casts("Dka Swp Jolt", target = bear)
        // CR 702.21a: the Jolt and the ward trigger
        assertEquals(2, state.stack.size)
    }

    private val lich = Cards.invent("Dka Swp Lich", "{3}{U}{B}", "Creature — Zombie Wizard",
        "{1}: You may cast target planeswalker card in a graveyard this turn. When you cast it this turn, this creature gains all activated abilities of that card until end of turn.", "4/4")
    private val walker = Cards.invent("Dka Swp Walker", "{0}", "Legendary Planeswalker — Ajani", "[+1]: You gain 2 life.\n[−1]: Draw a card.", loyalty = "3")

    // CR 606.3, 606.4, 606.6: loyalty abilities a creature gained: as a sorcery, one of them each turn, the [−1] only with a loyalty counter to remove
    @Test
    fun loyaltyAbilitiesGainedAreLoyaltyAbilities() = scenario(players = 3) {
        libraries()
        alice.battlefield(lich, "Forest")
        bob.graveyard(walker)
        alice.activates(lich, target = walker)
        resolveAll()
        alice.casts(walker)
        resolve()
        assertEquals(3, activated(lich).size)
        // the planeswalker spell is still on the Stack
        assertEquals(0, mayActivate(alice, lich))
        resolveAll()
        assertEquals(1, mayActivate(alice, lich))
        alice.activates(lich, ability = 1)
        expect { lich.counters(CounterKind.Loyalty) shouldBe 1 }
        resolveAll()
        expect { alice.life shouldBe 22 }
        assertEquals(0, mayActivate(alice, lich))
        // CR 606.3: another permanent's loyalty abilities are its own
        assertEquals(2, mayActivate(alice, walker))
    }

    private val mender = Cards.invent("Dka Swp Mender", "{1}{G}", "Creature — Druid", "{0}: You gain 3 life. Activate only once each turn.", "2/2")
    private val scribe = Cards.invent("Dka Swp Scribe", "{1}{G}", "Creature — Druid", "{0}: You gain 5 life. Activate only once each turn.", "2/2")

    // CR 707.2, 613.1a, 613.1f: a copy of the borrower doesn't copy what it gained; the borrower made a copy of something keeps it
    @Test
    fun aCopyOfTheBorrowerDoesntHaveWhatItGained() {
        val mirror = Cards.invent("Dka Swp Mirror", "{0}", "Sorcery", "Create a token that's a copy of target creature.")
        val shift = Cards.invent("Dka Swp Shift", "{0}", "Instant", "Target creature becomes a copy of another target creature until end of turn.")
        for (copied in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(bear, mender)
            bob.battlefield(ogre)
            alice.hand(lending, mirror, shift)
            alice.casts(lending, targets = listOf(bear, mender))
            resolveAll()
            val borrower = card(bear)
            fun activatedOf(id: arcanum.engine.state.ObjectId) = view()[id]!!.characteristics!!.abilities.count { it.ability is Ability.Activated }
            if (copied) {
                alice.casts(mirror, target = bear)
                resolveAll()
                assertEquals(0, activatedOf(state.objects.keys.single { it != borrower && it != card(mender) && it != card(ogre) && state.objOrThrow(it).zone == Zone.Battlefield }))
            } else {
                alice.casts(shift, targets = listOf(bear, ogre))
                resolveAll()
                assertEquals(3, view()[borrower]!!.characteristics!!.power)
            }
            assertEquals(1, activatedOf(borrower))
        }
    }

    // CR 113.8, 109.5, 602.5b: whoever controls the borrower activates what it gained and is "you"; an activation by another player before still counts
    @Test
    fun theNewControllerActivatesWhatTheBorrowerGained() {
        val theft = Cards.invent("Dka Swp Theft", "{0}", "Instant", "Gain control of target creature until end of turn.")
        for (used in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(bear, mender)
            alice.hand(lending)
            carol.hand(theft)
            alice.casts(lending, targets = listOf(bear, mender))
            resolveAll()
            if (used) { alice.activates(bear); resolveAll() }
            alice.passes()
            bob.passes()
            carol.casts(theft, target = bear)
            resolveAll()
            assertEquals(0, mayActivate(alice, bear))
            alice.passes()
            bob.passes()
            assertEquals(if (used) 0 else 1, mayActivate(carol, bear))
            if (!used) {
                carol.activates(bear)
                resolveAll()
                expect { carol.life shouldBe 23; alice.life shouldBe 20 }
            }
        }
    }

    // CR 608.2h: what the lender has as the effect resolves: nothing if it lost its abilities, and nothing it gets later
    @Test
    fun onlyWhatTheLenderHadAsTheEffectResolvedIsGained() = scenario {
        alice.battlefield(bear, mender, scribe)
        alice.hand(lending, lending, Cards.invent("Dka Swp Hush", "{0}", "Instant", "Target creature loses all abilities until end of turn."))
        alice.casts("Dka Swp Hush", target = mender)
        resolveAll()
        alice.casts(lending, targets = listOf(bear, mender))
        resolveAll()
        assertEquals(0, activated(bear).size)
        alice.casts(lending, targets = listOf(mender, scribe))
        resolveAll()
        assertEquals(1, activated(mender).size)
        assertEquals(0, activated(bear).size)
    }

    // CR 602.5b, 607.2: abilities two effects gave one creature are each their own: "only once each turn" counts each
    @Test
    fun eachAbilityGainedCountsItsOwnActivations() = scenario {
        alice.battlefield(bear, mender, scribe)
        alice.hand(lending, lending)
        alice.casts(lending, targets = listOf(bear, mender))
        resolveAll()
        move(mender, Zone.Graveyard)
        alice.casts(lending, targets = listOf(bear, scribe))
        resolveAll()
        move(scribe, Zone.Exile)
        assertEquals(2, mayActivate(alice, bear))
        alice.activates(bear, ability = 0)
        resolveAll()
        assertEquals(1, mayActivate(alice, bear))
        alice.activates(bear, ability = 1)
        resolveAll()
        assertEquals(0, mayActivate(alice, bear))
        expect { alice.life shouldBe 28 }
    }

    // ---- Whose keyword's ability it is

    private val mentor = Cards.invent("Dka Swp Mentor", "{1}{W}", "Creature — Human Soldier", "Equip abilities you activate cost {1} less to activate.", "2/2")
    private val blade = Cards.invent("Dka Swp Blade", "{1}", "Artifact Creature — Equipment Construct",
        "As long as this creature is on the battlefield, it has all activated abilities of all artifact cards in all graveyards.", "1/1")
    private val spare = Cards.invent("Dka Swp Spare Blade", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {2}")
    private val smith = Cards.invent("Dka Swp Smith", "{3}", "Artifact", "Artifacts you control have equip {2}.")
    private val relic = Cards.invent("Dka Swp Relic", "{2}", "Artifact")

    private fun Scenario.keywordOnStack(): Any? = state.stackItems.getValue(state.stack.single()).keyword?.kind

    // CR 702.6a, 113.10: an equip ability lent on by a permanent that has it from another card, or was given the keyword, is an equip ability: it says so and costs {1} less
    @Test
    fun anEquipAbilityLentOnIsAnEquipAbility() {
        for (lender in listOf(blade, relic)) scenario(players = 3) {
            alice.battlefield(bear, mentor, lender, "Plains", *(if (lender == relic) arrayOf(smith) else emptyArray()))
            if (lender == blade) bob.graveyard(spare)
            alice.hand(lending)
            alice.casts(lending, targets = listOf(bear, lender))
            resolveAll()
            assertEquals(listOf<String?>("Equip {2}"), activated(bear))
            alice.activates(bear, target = mentor)
            assertEquals<Any?>(Keyword.Equip.Kind, keywordOnStack())
            resolveAll()
        }
    }

    // CR 702.21a, 114.4: a ward ability an emblem gives a creature, or one lent from it, doesn't trigger where ward abilities don't
    @Test
    fun wardAbilitiesFromAnEmblemAreWardAbilities() {
        val oath = Cards.invent("Dka Swp Oath", "{0}", "Sorcery", "You get an emblem with \"Creatures you control have ward {2}.\"")
        val lifter = Cards.invent("Dka Swp Veil Lifter", "{2}{B}", "Enchantment",
            "Creatures your opponents control can be the targets of spells and abilities as though they didn't have hexproof. Ward abilities of those creatures don't trigger.")
        val jolt = Cards.invent("Dka Swp Spark", "{0}", "Instant", "Dka Swp Spark deals 1 damage to target creature.")
        for (lifted in listOf(false, true)) for (lent in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(bear, ogre)
            alice.hand(oath, lending)
            carol.hand(jolt)
            if (lifted) carol.battlefield(lifter)
            alice.casts(oath)
            resolveAll()
            if (lent) { alice.casts(lending, targets = listOf(bear, ogre)); resolveAll() }
            alice.passes()
            bob.passes()
            carol.casts(jolt, target = bear)
            if (pending != null) resolveAll() else assertEquals(if (lifted) 1 else 2, state.stack.size)
        }
    }

    // CR 607.5, 702.33e, 702.175a: "if it was kicked" of an ability had from another card asks for that card's kicker, never the creature's own, which was paid;
    // the creature's own ability counts it
    @Test
    fun anotherCardsKickedAbilityDoesntCountTheCreaturesOwnKicker() {
        val raider = Cards.invent("Dka Swp Raider", "{1}{R}", "Creature — Goblin", "Kicker {2}\nWhenever this creature attacks, if it was kicked, you gain 5 life.", "2/2")
        val masks = Cards.invent("Dka Swp Masks", "{4}{B}{B}", "Legendary Creature — Shapeshifter Spirit", """
            Kicker {1}
            When Dka Swp Masks enters, exile up to one other target creature.
            Whenever Dka Swp Masks attacks, if it was kicked, you gain 1 life.
            Pay 1 life: Choose a creature card exiled with Dka Swp Masks.
            Dka Swp Masks has all activated and triggered abilities of the last chosen card.
        """.trimIndent(), "6/6")
        for (kicked in listOf(0, 1)) scenario(players = 3) {
            libraries()
            alice.hand(masks)
            alice.battlefield(raider)
            alice.castsWithoutCosts(masks, kicked = kicked)
            playOut(raider)
            expect { raider.zone shouldBe Zone.Exile }
            alice.activates(masks)
            playOut(raider)
            assertEquals(3, triggered(masks).size)
            advanceTo(TurnStep.DeclareAttackers, turn = 4)
            val before = alice.life
            alice.attacks(masks, defender = "bob")
            resolveAll()
            expect { alice.life shouldBe before + kicked }
        }
        // lent as an effect resolves: the same
        scenario {
            alice.battlefield(raider)
            alice.hand(Cards.invent("Dka Swp Kicker Kid", "{0}", "Creature — Goblin", "Haste\nKicker {0}", "1/1"), lending)
            alice.castsWithoutCosts("Dka Swp Kicker Kid", kicked = 1)
            resolveAll()
            alice.casts(lending, targets = listOf("Dka Swp Kicker Kid", raider))
            resolveAll()
            advanceTo(TurnStep.DeclareAttackers)
            alice.attacks("Dka Swp Kicker Kid", defender = "bob")
            resolveAll()
            expect { alice.life shouldBe 20 }
        }
    }

    // ---- What a lent keyword's ability says

    // CR 113.10, 702.6a, 702.21a, 702.122a: another object's keyword ability says the keyword's whole line: what it may be attached to, a cost that isn't mana, its limit
    @Test
    fun aLentKeywordsAbilitySaysItsWholeLine() {
        val lines = listOf(
            "Equip {2}" to "Artifact — Equipment", "Equip legendary creature {3}" to "Artifact — Equipment", "Equip planeswalker {4}" to "Artifact — Equipment",
            "Equip—Sacrifice an artifact." to "Artifact — Equipment", "Equip—Pay 3 life." to "Artifact — Equipment", "Equip—Discard a card." to "Artifact — Equipment",
            "Equip {3}. Activate only once each turn." to "Artifact — Equipment", "Crew 2" to "Artifact — Vehicle", "Crew 2. Activate only once each turn." to "Artifact — Vehicle",
            "Ward {2}" to "Artifact", "Ward—Pay 2 life." to "Artifact", "Ward—{2}, Pay 2 life." to "Artifact", "Ward—Discard a card." to "Artifact",
            "Ward—Sacrifice a creature." to "Artifact", "Ward—Pay life equal to this creature's power." to "Creature — Golem", "Outlast {W}" to "Artifact", "Level up {3}" to "Artifact",
            "Annihilator 2" to "Artifact", "Exalted" to "Artifact",
        )
        for ((index, line) in lines.withIndex()) scenario {
            val lender = Cards.invent("Dka Swp Lender $index", "{2}", line.second, line.first, if ("Creature" in line.second) "1/1" else null)
            alice.battlefield(bear, lender)
            alice.hand(lending)
            alice.casts(lending, targets = listOf(bear, lender))
            resolveAll()
            assertEquals(listOf<String?>(line.first), (activated(bear) + triggered(bear)).distinct(), line.first)
        }
    }

    // CR 603.7a, 702.116a, 702.181a: the delayed trigger of a lent myriad or mobilize ability reads as that of the creature's own
    @Test
    fun theDelayedTriggerOfALentKeywordsAbilityReadsAsItsOwn() {
        for (keyword in listOf("Myriad", "Mobilize 1")) {
            val own = Cards.invent("Dka Swp ${keyword.take(6)} Warrior", "{3}{R}", "Creature — Human Warrior", keyword, "3/3")
            val texts = listOf(false, true).map { lent ->
                var text: List<String?> = emptyList()
                // mobilize's token may attack any opponent: with one there is nothing to ask
                scenario(players = if (keyword == "Myriad") 3 else 2) {
                    alice.battlefield(own, bear)
                    alice.hand(lending)
                    if (lent) { alice.casts(lending, targets = listOf(bear, own)); resolveAll() }
                    advanceTo(TurnStep.DeclareAttackers)
                    alice.attacks(if (lent) bear else own, defender = "bob")
                    playOut()
                    text = state.delayedTriggers.values.map { it.text }
                    assertEquals(1, text.size, "$keyword lent: $lent, $pending, ${state.stack}")
                }
                text
            }
            assertEquals(texts[0], texts[1], keyword)
        }
    }

    // CR 702.84a, 614.6, 603.7: an unearth ability had from another card returns the card that has it, with haste, exiled at the next end step or when it would leave
    @Test
    fun aLentUnearthAbilityDoesAllUnearthDoes() {
        val digger = Cards.invent("Dka Swp Digger", "{1}{B}", "Creature — Zombie", "Unearth {1}", "1/1")
        val grave = ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Creature), ObjectFilter.InZone(Zone.Graveyard)))
        // "Creature cards in graveyards have all activated abilities of all creature cards in exile."
        val crypt = Cards.define("Dka Swp Crypt", CardDefinition(Layout.Normal, listOf(FaceDefinition("Dka Swp Crypt", ManaCost.parse("{0}"), types = listOf(CardType.Enchantment),
            abilities = listOf(Ability.Static(listOf(Mechanic.GainAbilitiesOf(Objects.Each(ObjectFilter.And(listOf(ObjectFilter.Type(CardType.Creature), ObjectFilter.InZone(Zone.Exile)))))),
                affects = Affected.Objects(Objects.Each(grave))))))))
        // what it makes reads as what an unearth ability of the card's own makes
        fun Scenario.texts() = state.effects.values.map { it.text } + state.delayedTriggers.values.map { it.text }
        var own: List<String?> = emptyList()
        scenario(players = 3) {
            alice.battlefield("Swamp")
            alice.graveyard(digger)
            alice.activates(digger)
            resolveAll()
            own = texts()
            assertTrue(own.size >= 2, "$own")
        }
        for (dies in listOf(false, true)) scenario(players = 3) {
            libraries()
            alice.battlefield(crypt, "Swamp")
            alice.graveyard(ogre)
            alice.hand(slay)
            bob.exile(digger)
            alice.activates(ogre)
            assertEquals<Any?>(Keyword.Unearth.Kind, keywordOnStack())
            resolveAll()
            expect {
                alice.battlefield has ogre
                ogre hasKeyword Keyword.Haste
            }
            assertEquals(own, texts())
            if (dies) { alice.casts(slay, target = ogre); resolveAll() } else advanceTo(TurnStep.Upkeep, turn = 2)
            expect { alice.exile has ogre }
        }
    }
}
