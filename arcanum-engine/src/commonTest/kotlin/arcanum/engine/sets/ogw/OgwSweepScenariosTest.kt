package arcanum.engine.sets.ogw

import arcanum.api.Color
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dft.resolveAll
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals

/*
 * Siblings of what Oath of the Gatewatch's own cards found wrong: replaced production whose order decides the type (CR 616.1), the ways a payment can be made and what it can't use twice
 * (CR 601.2g, 605.3a), types of mana (CR 106.1b, 106.7), and events that several objects are part of (CR 614.6, 615.8).
 */
class OgwSweepScenariosTest {
    private val bear = Plain.bear
    private val gain = "You gain 1 life."
    private fun litany(name: String, cost: String, text: String = gain, type: String = "Instant") = Cards.invent("Verse of $name", cost, type, text)
    private val husk1 = litany("One Husk", "{C}")
    private val husk2 = litany("Two Husks", "{C}{C}")
    private val ember1 = litany("One Ember", "{R}")
    private val ember2 = litany("Two Embers", "{R}{R}")
    private val leaf1 = litany("One Leaf", "{G}")
    private val leaf2 = litany("Two Leaves", "{G}{G}")
    private val leaf3 = litany("Three Leaves", "{G}{G}{G}")
    private val any1 = litany("One Stone", "{1}")
    private val any2 = litany("Two Stones", "{2}")
    private val any3 = litany("Three Stones", "{3}")

    private val barren = OgwPlain.barren
    private val twin = Cards.invent("Twinroot Hollow", null, "Land", "{T}: Add {G}{G}.")
    private val pair = Cards.invent("Pairbloom Hollow", null, "Land", "{T}: Add two mana in any combination of {G} and/or {W}.")
    private val mirror = Cards.invent("Brookside Mirror", "{4}{G}", "Enchantment", "If you tap a permanent for mana, it produces twice as much of that mana instead.")
    private val ashBell = Cards.invent("Ashen Bell", "{2}", "Artifact", "If a land is tapped for two or more mana, it produces {C} instead of any other type and amount.")
    private val emberBell = Cards.invent("Embered Bell", "{2}", "Artifact", "If a land is tapped for two or more mana, it produces {R} instead of any other type and amount.")
    private val altar = Cards.invent("Palemarrow Altar", "{3}", "Artifact", "Sacrifice a creature: Add {C}{C}.")

    private fun Scenario.colors(player: arcanum.engine.scenario.ScenarioPlayer = alice): List<Color?> = player.pool.map { it.color }
    private fun Scenario.replacedFirst(name: String) {
        val choice = decision<Decision.ChooseReplacement>()
        answer(Answer.Replacement(choice.options.single { nameOf(state.objOrThrow(it.source!!)) == name }.index))
    }

    // ---- Two replacements that each make it another type of mana (CR 616.1)

    // CR 616.1e, 616.1f: the player tapping the land chooses the first; one mana is then too little for the other
    @Test
    fun thePlayerWhoTapsTheLandChoosesWhichTypeItBecomes() {
        for ((first, color) in listOf(ashBell to null, emberBell to Color.Red)) scenario(players = 3) {
            bob.battlefield(ashBell)
            carol.battlefield(emberBell)
            alice.battlefield(twin)
            alice.activates(twin)
            val choice = decision<Decision.ChooseReplacement>()
            assertEquals(alice.id, choice.player)
            assertEquals(2, choice.options.size)
            assertEquals(2, choice.options.mapNotNull { it.text }.distinct().size)
            replacedFirst(first)
            assertEquals(null, pending)
            assertEquals(listOf(color), colors())
        }
    }

    // CR 616.1: two that do the same aren't asked about, nor is one mana, which neither applies to
    @Test
    fun nothingIsAskedWhereTheOrderDoesntDecideTheType() = scenario {
        alice.battlefield(ashBell, twin, "Forest")
        bob.battlefield(ashBell)
        alice.activates(twin)
        assertEquals(null, pending)
        assertEquals(listOf<Color?>(null), colors())
        alice.activates("Forest")
        assertEquals(listOf(null, Color.Green), colors())
    }

    // CR 601.2g, 605.3a, 616.1: a payment uses either type, saying which, and needs no more answers
    @Test
    fun aPaymentUsesEitherType() {
        for (spell in listOf(husk1, ember1)) scenario {
            alice.battlefield(twin)
            bob.battlefield(ashBell, emberBell)
            alice.hand(husk1, ember1, leaf1, husk2, ember2, any2)
            assertEquals(setOf<String?>(husk1, ember1), castable().toSet())
            alice.casts(spell)
            assertEquals(null, pending)
            expect { stack.names shouldBe listOf(spell) }
            assertEquals(0, alice.pool.size)
        }
    }

    // CR 616.1f: with the mana doubled by a third effect: whichever type comes first is doubled and then becomes the other
    @Test
    fun aDoublerBetweenThemMakesTheLastTypeCount() {
        scenario {
            alice.battlefield(mirror, ashBell, emberBell, twin)
            alice.activates(twin)
            replacedFirst(ashBell)
            assertEquals(null, pending, "doubled to {C}{C}, only the other is left")
            assertEquals(listOf<Color?>(Color.Red), colors())
        }
        scenario {
            alice.battlefield(mirror, ashBell, emberBell, "Forest")
            alice.hand(husk1, ember1, leaf1, any2)
            assertEquals(setOf<String?>(husk1, ember1), castable().toSet())
            alice.activates("Forest")
            replacedFirst(emberBell)
            assertEquals(listOf<Color?>(Color.Red), colors())
        }
    }

    // CR 106.7, 616.1: a land could produce each type any order of the replacements gives, and not the one they replace
    @Test
    fun aLandCouldProduceWhatAnyOrderGives() = scenario {
        val mimicLand = Cards.invent("Mimicking Shoal", null, "Land", "{T}: Add one mana of any type that a land an opponent controls could produce.")
        alice.battlefield(mimicLand)
        bob.battlefield(twin, ashBell, emberBell)
        alice.hand(husk1, ember1, leaf1)
        assertEquals(setOf<String?>(husk1, ember1), castable().toSet())
    }

    // CR 106.1b, 106.7, 605.5a: also an ability that isn't a mana ability, as it resolves
    @Test
    fun aTriggerAddsATypeAnyOrderGives() = scenario {
        val caller = Cards.invent("Caller of Hollows", "{2}{G}", "Creature — Elf", "When this creature enters, add one mana of any type that a land you control could produce.", "2/2")
        alice.battlefield(twin, ashBell, emberBell)
        alice.hand(caller)
        alice.castsWithoutCosts(caller)
        resolveAll()
        val choice = decision<Decision.ChooseColor>()
        assertEquals(listOf(Color.Red), choice.among)
        assertEquals(true, choice.colorless)
        answer(Answer.Colorless)
        assertEquals(listOf<Color?>(null), colors())
    }

    // CR 106.7: the same for a land that is told apart by what it could produce
    @Test
    fun aLandToldApartByItsManaIsReadWithItsReplacements() = scenario {
        val quake = Cards.invent("Quake of Husks", "{R}", "Sorcery", "Destroy target land that could produce {C}.")
        alice.hand(quake)
        alice.battlefield("Mountain")
        bob.battlefield(twin)
        assertEquals(emptyList(), castable())
        bob.battlefield(ashBell)
        assertEquals(listOf<String?>(quake), castable())
    }

    // ---- What replaces the mana of a tapped permanent

    // CR 605.3b, 614.12: an effect of a permanent its own cost sacrifices is gone when its mana is made; by hand and in a payment alike
    @Test
    fun aDoublerSacrificedForItsOwnManaDoublesNothing() {
        val lastMirror = Cards.invent("Shattering Mirror", "{2}", "Artifact", """
            If you tap a permanent for mana, it produces twice as much of that mana instead.
            {T}, Sacrifice this artifact: Add {G}.
        """)
        scenario {
            alice.battlefield(lastMirror)
            alice.activates(lastMirror)
            assertEquals(1, alice.pool.size)
        }
        scenario {
            alice.battlefield(lastMirror)
            alice.hand(leaf1, leaf2)
            assertEquals(listOf<String?>(leaf1), castable())
        }
    }

    // CR 106.12b: what a triggered mana ability adds isn't what the permanent tapped for mana produced: it isn't doubled
    @Test
    fun manaATriggerAddsIsntDoubled() = scenario {
        val aura = Cards.invent("Overlush Growth", "{G}", "Enchantment — Aura", "Enchant land\nWhenever enchanted land is tapped for mana, its controller adds an additional {G}.")
        alice.battlefield(mirror, "Forest", aura)
        attach(aura, "Forest")
        alice.hand(leaf3, litany("Four Leaves", "{G}{G}{G}{G}"))
        assertEquals(listOf<String?>(leaf3), castable())
        alice.activates("Forest")
        assertEquals(3, alice.pool.size)
    }

    // CR 611.2c, 614.1a: an effect a resolved spell made replaces it as a permanent's does, also beside one
    @Test
    fun anEffectOfASpellThatHasResolvedReplacesItToo() = scenario {
        val surge = Cards.invent("Surge of Sap", "{G}", "Sorcery", "Until end of turn, if you tap a land for mana, it produces twice as much of that mana instead.")
        alice.battlefield("Forest", "Forest")
        alice.hand(surge, leaf2, leaf3)
        alice.casts(surge, paying = listOf("Forest#1"))
        resolveAll()
        assertEquals(listOf<String?>(leaf2), castable())
        alice.activates("Forest")
        assertEquals(listOf<Color?>(Color.Green, Color.Green), colors())
    }

    // CR 611.2c, 616.1f: beside a permanent's
    @Test
    fun aResolvedSpellsEffectAppliesBesideAPermanents() = scenario {
        val rush = Cards.invent("Rush of Sap", "{G}", "Sorcery", "Until end of turn, if you tap a land for mana, it produces twice as much of that mana instead.")
        alice.battlefield("Forest", "Forest", ashBell)
        alice.hand(rush, leaf2)
        alice.casts(rush, paying = listOf("Forest#1"))
        resolveAll()
        assertEquals(emptyList(), castable())
        alice.activates("Forest")
        assertEquals(listOf<Color?>(null), colors())
    }

    // CR 106.12a, 106.12b: "any type that land produced" is the type it was made to produce
    @Test
    fun aTypeThatLandProducedIsTheReplacedOne() = scenario {
        val echo = Cards.invent("Echoing Hollows", "{3}{G}", "Enchantment", "Whenever you tap a land for mana, add one mana of any type that land produced.")
        alice.battlefield(echo, ashBell, twin)
        alice.hand(husk2, leaf1)
        assertEquals(listOf<String?>(husk2), castable())
        alice.activates(twin)
        assertEquals(null, pending)
        assertEquals(listOf<Color?>(null, null), colors())
    }

    // ---- Where mana abilities work from

    // CR 113.6, 605.3a: a mana ability of a card in the graveyard pays too, and can't pay as an exiled card as well (CR 601.2g-h, 702.66a)
    @Test
    fun aManaAbilityInTheGraveyardPays() {
        val spore = Cards.invent("Emberrot Spore", "{1}{R}", "Creature — Fungus", "Exile this card from your graveyard: Add {R}.", "1/1")
        scenario {
            alice.graveyard(spore)
            alice.hand(ember1, ember2)
            assertEquals(listOf<String?>(ember1), castable())
            alice.casts(ember1)
            resolveAll()
            expect {
                alice.life shouldBe 21
                alice.exile has spore
            }
        }
        scenario {
            alice.graveyard(spore)
            alice.hand(litany("Delving", "{1}{R}", "Delve\nYou gain 1 life."))
            assertEquals(emptyList(), castable())
        }
        // another player's card isn't theirs to use
        scenario {
            bob.graveyard(spore)
            alice.hand(ember1)
            assertEquals(emptyList(), castable())
        }
    }

    // ---- Nothing is used twice in a payment

    // CR 601.2g-h, 702.51a: a creature sacrificed for mana can't be tapped for convoke; an artifact sacrificed for its mana can't for improvise
    @Test
    fun whatGoesForManaCantAlsoBeTappedForTheSpell() {
        scenario {
            alice.battlefield(altar, bear)
            alice.hand(litany("Gathering", "{3}", "Convoke\nYou gain 1 life."), litany("Small Gathering", "{2}", "Convoke\nYou gain 1 life. "))
            assertEquals(listOf<String?>("Verse of Small Gathering"), castable())
        }
        scenario {
            alice.battlefield(Cards.invent("Hollow Trinket", "{1}", "Artifact", "Sacrifice this artifact: Add {C}."))
            alice.hand(litany("Tinkering", "{2}", "Improvise\nYou gain 1 life."))
            assertEquals(emptyList(), castable())
        }
    }

    // CR 601.2g, 702.51b: convoke pays for the spell, not for the mana abilities used while casting it
    @Test
    fun convokeDoesntPayForAManaAbility() = scenario {
        val seal = Cards.invent("Husk Seal", "{2}", "Artifact", "{1}, {T}: Add {W}{U}.")
        alice.battlefield(seal, bear)
        alice.hand(litany("Wings", "{W}{U}", "Convoke\nYou gain 1 life."))
        assertEquals(emptyList(), castable())
        alice.battlefield(barren)
        assertEquals(1, castable().size)
    }

    // CR 116.2b, 702.37e, 601.2g: a face-down creature sacrificed for the mana isn't there to turn face up
    @Test
    fun aCreatureSacrificedForManaCantTurnFaceUp() = listOf(false, true).forEach { another -> scenario {
        val lurker = Cards.invent("Husk Lurker", "{3}{G}", "Creature — Beast", "Morph {2}", "4/4")
        alice.battlefield(altar)
        if (another) alice.battlefield(bear)
        alice.hand(lurker)
        repeat(3) { alice.battlefield("Forest") }
        alice.casts(lurker, way = arcanum.engine.input.CastWay(alternative =
            arcanum.engine.casting.Legality.alternativeCosts(arcanum.engine.casting.Snapshot(state), card(lurker), alice.id).single { it.second.faceDown }.first.origin))
        resolveAll()
        assertEquals(1, state.battlefield.count { state.objOrThrow(it).faceDown })
        val actions = { arcanum.engine.Engine.options(state, alice.id).filterIsInstance<arcanum.engine.input.Input.Activate>().filter { state.objOrThrow(it.source).faceDown } }
        assertEquals(if (another) 1 else 0, actions().size)
    } }

    // CR 702.170a, 601.2g: a card exiled from the hand for mana can't be plotted with it
    @Test
    fun aCardExiledForManaCantBePlottedWithIt() = scenario {
        val guide = Cards.invent("Guide of Two Paths", "{2}{R}", "Creature — Spirit", "Exile this card from your hand: Add {R}{R}.\nPlot {1}{R}", "2/2")
        alice.hand(guide)
        assertEquals(1, activatable().count { it == guide }, "only its mana ability")
        alice.battlefield("Mountain", "Mountain")
        assertEquals(2, activatable().count { it == guide })
    }

    // CR 113.7a, 601.2g, 602.2a: an ability that isn't a mana ability may have its source go for its mana too
    @Test
    fun aSourceMayGoForTheManaOfItsOtherAbility() = scenario {
        val chanter = Cards.invent("Husk Chanter", "{1}{G}", "Creature — Plant", "{2}: You gain 3 life.", "1/1")
        alice.battlefield(altar, chanter)
        assertEquals(true, chanter in activatable())
        alice.activates(chanter)
        resolveAll()
        expect {
            alice.life shouldBe 23
            alice.graveyard has chanter
        }
    }

    // CR 701.21a, 702.122a, 601.2g: creatures tapped to crew can't be sacrificed for the mana of the same activation
    @Test
    fun whatTapsForACostCantGoForItsMana() = scenario {
        val drummer = Cards.invent("Husk Drummer", "{2}", "Artifact", "{2}, Tap an untapped creature you control: You gain 3 life.")
        alice.battlefield(altar, drummer, bear)
        assertEquals(false, drummer in activatable())
        alice.battlefield(Plain.ogre)
        assertEquals(true, drummer in activatable())
        alice.activates(drummer, choosing = listOf(bear))
        resolveAll()
        expect { alice.life shouldBe 23 }
    }

    // ---- Effects about the spell aren't about its mana abilities

    // CR 118.14, 609.4b: "as though it were mana of any color to cast those spells" is about the spell's cost, not a mana ability's
    @Test
    fun manaOfAnyColorForASpellIsntForItsManaAbilities() {
        val filter = Cards.invent("Feather Filter", "{2}", "Artifact", "{W}, {T}: Add {C}{C}.")
        val lender = Cards.invent("Lender of Verses", "{2}", "Creature — Human", "When this creature enters, target opponent exiles the top card of their library. " +
            "You may play that card for as long as it remains exiled, and you may spend mana as though it were mana of any color to cast that spell.", "2/2")
        val blue2 = litany("Two Waves", "{U}{U}")
        for (land in listOf("Forest", "Plains")) scenario {
            alice.battlefield(land, filter)
            alice.hand(lender)
            bob.library(blue2)
            alice.castsWithoutCosts(lender)
            resolveAll()
            if (pending != null) alice.answers(Answer.Targets(listOf(arcanum.engine.state.TargetRef.Player(bob.id))))
            resolveAll()
            assertEquals(if (land == "Plains") listOf<String?>(blue2) else emptyList(), castable(), land)
        }
    }

    // CR 601.2h, 106.6: mana spent on a mana ability isn't spent to cast the spell
    @Test
    fun manaSpentOnAManaAbilityIsntSpentOnTheSpell() = scenario {
        val seal = Cards.invent("Feather Seal", "{2}", "Artifact", "{1}, {T}: Add {W}{U}.")
        val rainbow = litany("Many Hues", "{2}", "Converge — You gain 1 life for each color of mana spent to cast this spell.")
        alice.battlefield("Mountain", seal)
        alice.hand(rainbow)
        alice.casts(rainbow)
        resolveAll()
        expect { alice.life shouldBe 22 }
    }

    // CR 106.6, 607.2d, 608.2h: a source sacrificed for its mana keeps its chosen type for what the mana may be spent on
    @Test
    fun manaLimitedByAChoiceStaysSoWhenItsSourceIsGone() = scenario {
        val totem = Cards.invent("Crumbling Totem", "{0}", "Artifact", """
            As this artifact enters, choose a creature type.
            {T}, Sacrifice this artifact: Add one mana of any color. Spend this mana only to cast a creature spell of the chosen type.
        """)
        val elf = Plain.elf
        val cub = Cards.invent("Husk Cub", "{G}", "Creature — Bear", "", "1/1")
        alice.hand(totem, elf, cub)
        alice.casts(totem)
        resolveAll()
        alice.answers(Answer.SubtypeChoice(arcanum.api.Subtype("Bear")))
        assertEquals(listOf<String?>(cub), castable())
        alice.activates(totem, color = Color.Green)
        assertEquals(listOf<String?>(cub), castable())
        alice.casts(cub)
        resolveAll()
        expect { alice.battlefield has cub }
    }

    // ---- What changes activation costs (CR 601.2f, 602.2b)

    private val adviser = Cards.invent("Thrifty Adviser", "{U}", "Enchantment",
        "Activated abilities of creatures you control cost {2} less to activate. This effect can't reduce the mana in that cost to less than one mana.")
    private val filterer = Cards.invent("Dewshift Filterer", "{2}", "Creature — Elf", "{3}, {T}: Add {G}{G}{G}.", "1/1")

    // CR 601.2f, 118.12a, 608.2g: also for a cost paid as something resolves
    @Test
    fun aReducedManaAbilityPaysATax() = scenario(players = 3) {
        val quell = Cards.invent("Quell the Verse", "{U}", "Instant", "Counter target spell unless its controller pays {3}.")
        alice.battlefield(adviser, filterer, "Forest", "Forest")
        alice.hand(leaf1)
        carol.battlefield("Island")
        carol.hand(quell)
        alice.casts(leaf1, paying = listOf("Forest"))
        alice.passes()
        bob.passes()
        carol.casts(quell, target = leaf1)
        allPass()
        assertEquals(alice.id, decision<Decision.May>().player)
        alice.answers(Answer.YesNo(true))
        (pending as? Decision.ManaPayment)?.let { alice.answers(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            alice.life shouldBe 21
            filterer.tapped shouldBe true
        }
    }

    // CR 601.2f: a mana ability's ability to be reduced holds for one copied onto another creature
    @Test
    fun aGrantedManaAbilityIsReducedToo() = scenario {
        val teacher = Cards.invent("Dewshift Teacher", "{2}", "Enchantment", "Creatures you control have \"{3}, {T}: Add {G}{G}{G}.\"")
        alice.battlefield(adviser, teacher, bear, "Forest")
        alice.hand(leaf3)
        assertEquals(listOf<String?>(leaf3), castable())
        alice.casts(leaf3)
        resolveAll()
        expect { alice.life shouldBe 21 }
    }

    // ---- What a trigger on casting a spell calls "it" and "that creature"

    // CR 601.2c, 608.2c: a spell that targets this creature: the counter goes on this creature, not on the spell
    @Test
    fun aHeroGetsItsCounterItself() = scenario {
        val hero = Cards.invent("Hero of Verses", "{W}", "Creature — Human Soldier", "Heroic — Whenever you cast a spell that targets this creature, put a +1/+1 counter on it.", "1/1")
        alice.battlefield(hero, bear)
        alice.hand(Plain.pump, Plain.pump)
        alice.castsWithoutCosts(Plain.pump, target = hero)
        resolveAll()
        expect {
            hero.power shouldBe 3
            hero.counters(Plain.p1p1) shouldBe 1
        }
        alice.castsWithoutCosts(Plain.pump, target = bear)
        resolveAll()
        expect { hero.counters(Plain.p1p1) shouldBe 1 }
    }

    // CR 601.2c, 608.2c: of a spell's several targets "that creature" is the one the trigger is about: the creature you control
    @Test
    fun onlyTheTargetTheTriggerIsAboutIsMeant() = scenario(players = 3) {
        val mentor = Cards.invent("Mentor of Verses", "{G}", "Creature — Elf", "Whenever you cast a spell that targets a creature you control, put a +1/+1 counter on that creature.", "1/1")
        val both = Cards.invent("Verse for Two", "{G}", "Instant", "Two target creatures each get +1/+1 until end of turn.")
        alice.battlefield(mentor, bear)
        carol.battlefield(Plain.ogre)
        alice.hand(both)
        alice.castsWithoutCosts(both, targets = listOf(bear, Plain.ogre))
        resolveAll()
        expect {
            bear.counters(Plain.p1p1) shouldBe 1
            Plain.ogre.counters(Plain.p1p1) shouldBe 0
            mentor.counters(Plain.p1p1) shouldBe 0
            Plain.ogre.power shouldBe 4
        }
    }

    // ---- Several objects of one event

    // CR 614.6, 603.10a, 704.3: creatures destroyed together as a state-based action and exiled instead see each other leave
    @Test
    fun creaturesExiledInsteadOfDyingOfDamageLeaveTogether() = scenario(players = 3) {
        val watcher = Cards.invent("Watcher of Partings", "{1}{W}", "Creature — Bird", "Whenever another creature leaves the battlefield, you gain 1 life.", "1/1")
        val collector = Cards.invent("Collector of Partings", "{3}{B}", "Creature — Horror",
            "If a nontoken creature an opponent controls would die, instead exile it and create a 2/2 black Zombie creature token.", "5/5")
        val wave = Cards.invent("Wave of Embers", "{R}", "Sorcery", "Wave of Embers deals 2 damage to each creature.")
        alice.battlefield(collector)
        alice.hand(wave)
        bob.battlefield(watcher, watcher)
        carol.battlefield(bear)
        alice.castsWithoutCosts(wave)
        resolveAll()
        expect {
            bob.exile.names shouldBe listOf(watcher, watcher)
            carol.exile.names shouldBe listOf(bear)
            bob.life shouldBe 24
        }
        assertEquals(3, tokens("Zombie Token").size)
    }

    // CR 510.2, 614.1a: as a shield (CR 615.8), another effect of "the next time" covers all the damage dealt at once: to its blocker and to the player it tramples over
    @Test
    fun theNextDamageIsDoubledWhomeverItIsDealtTo() = scenario {
        val charger = Cards.invent("Charger of Partings", "{3}{G}", "Creature — Boar", "Trample", "5/5")
        alice.battlefield(charger)
        bob.battlefield(Plain.turtle)
        val id = effect(alice, arcanum.api.Mechanic.Replacement(arcanum.api.EventPattern.Damage(arcanum.api.ObjectFilter.Type(arcanum.api.CardType.Creature), arcanum.api.RecipientFilter()),
            modify = listOf(arcanum.api.Modification.MultiplyAmount(2))))
        state._effects[id] = state.effects.getValue(id).copy(usesLeft = 1)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(charger)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(Plain.turtle to charger)
        allPass()
        divideAsSuggested()
        expect {
            bob.life shouldBe 18
            bob.graveyard has Plain.turtle
        }
        assertEquals(null, state.effects[id])
    }

    // CR 510.2, 615.8: first-strike damage and regular damage are two events: only the first is prevented
    @Test
    fun theNextDamageOfADoubleStrikerIsItsFirst() = scenario {
        val glint = Cards.invent("Glint of Partings", "{W}", "Instant", "The next time target creature would deal damage this turn, prevent that damage.")
        val twinblade = Cards.invent("Twinblade of Partings", "{1}{R}", "Creature — Human", "Double strike", "2/2")
        alice.battlefield(twinblade)
        bob.hand(glint)
        bob.battlefield("Plains")
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(twinblade)
        alice.passes()
        bob.casts(glint, target = twinblade)
        resolveAll()
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 18 }
    }
}
