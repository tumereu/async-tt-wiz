package arcanum.engine.sets.iko

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.mutate.Mutate
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.may
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targetsIfAsked
import arcanum.engine.sets.ltr.alternativeOf
import kotlin.test.Test
import kotlin.test.assertTrue

/** IKO chunk 13: moves, tokens, counters, reflexive triggers and tapping on invented cards with the real cards' oracle text. */
class IkoChunk13BlockersPtMoveCountersScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val lifelinkCounter = CounterKind.Keyword(Keyword.Lifelink)
    private val flyingCounter = CounterKind.Keyword(Keyword.Flying)
    private val reminder = "(If you cast this spell for its mutate cost, put it over or under target non-Human creature you own. " +
        "They mutate into the creature on top plus all abilities from under it.)"

    private val bear = Cards.invent("Iko13 Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val hawk = Cards.invent("Iko13 Hawk", "{1}{W}", "Creature — Bird", "Flying", "1/1")
    private val scout = Cards.invent("Iko13 Scout", "{W}", "Creature — Human Scout", "", "1/1")
    private val scout2 = Cards.invent("Iko13 Second Scout", "{W}", "Creature — Human Scout", "", "1/1")
    private val scout3 = Cards.invent("Iko13 Third Scout", "{W}", "Creature — Human Scout", "", "1/1")
    private val giant = Cards.invent("Iko13 Giant", "{3}{R}", "Creature — Giant", "", "4/5")
    private val knight = Cards.invent("Iko13 Knight", "{2}{R}", "Creature — Knight", "", "3/3")
    private val cycler = Cards.invent("Iko13 Cycler", "{3}", "Artifact", "Cycling {1} ({1}, Discard this card: Draw a card.)")

    private val revenge = Cards.invent("Iko13 Vengeance of the Kin", "{2}{R}{W}{B}", "Enchantment",
        "At the beginning of combat on your turn, exile target red, white, or black creature card from your graveyard. Create a token that's a copy of that card, except it's 1/1. It gains haste until your next turn.")
    private val moth = Cards.invent("Iko13 Moth Queen", "{2}{W}{W}", "Creature — Insect", """
        Flying
        Whenever a creature you control without flying dies, return it to the battlefield under its owner's control with a flying counter on it.
    """.trimIndent(), "3/4")
    private val smite = Cards.invent("Iko13 Smite", "{1}{B}", "Instant", "Destroy target creature.")
    private val tactics = Cards.invent("Iko13 Grim Tactics", "{W}{B}", "Instant",
        "Exile target creature. If you don't control a Human, you lose life equal to that creature's toughness.")
    private val duskfang = Cards.invent("Iko13 Duskfang Tutor", "{2}{B}", "Creature — Human Cleric", """
        When this creature enters, put a lifelink counter on target non-Human creature you control.
        {1}{B}, {T}: Put a +1/+1 counter on each creature you control with lifelink.
    """.trimIndent(), "1/3")
    private val kudro = Cards.invent("Iko13 General Aldric", "{1}{W}{B}", "Legendary Creature — Human Soldier", """
        Other Humans you control get +1/+1.
        Whenever Iko13 General Aldric or another Human you control enters, exile target card from an opponent's graveyard.
        {2}, Sacrifice two Humans: Destroy target creature with power 4 or greater.
    """.trimIndent(), "3/3")
    private val lockdown = Cards.invent("Iko13 Sanctuary of the Watch", "{2}{W}", "Enchantment", """
        Humans you control get +1/+1.
        {2}, Tap two untapped Humans you control: Tap target creature an opponent controls.
    """.trimIndent())
    private val thundermane = Cards.invent("Iko13 Savai Hurricane", "{R}{W}", "Creature — Elemental Cat",
        "Whenever you cycle a card, you may pay {2}. When you do, this creature deals 2 damage to target creature and you gain 2 life.", "3/2")
    private val protocol = Cards.invent("Iko13 Escape Route", "{1}{U}", "Enchantment",
        "Whenever you cycle a card, you may pay {1}. When you do, exile target artifact or creature you control, then return it to the battlefield under its owner's control.")
    private val symbiote = Cards.invent("Iko13 Essence Harvester", "{1}{G}", "Creature — Beast",
        "Whenever a creature you control mutates, put a +1/+1 counter on that creature and you gain 2 life.", "2/2")
    private val egg = Cards.invent("Iko13 Mysterious Clutch", "{1}", "Creature — Egg",
        "Whenever this creature mutates, put a +1/+1 counter on it.", "0/2")
    private val mutant = Cards.invent("Iko13 Mutant", "{3}{G}", "Creature — Beast", "Mutate {1}{G} $reminder", "3/3")
    private val call = Cards.invent("Iko13 Call of the Grave Warden", "{2}{B}", "Sorcery",
        "Return up to two target creature cards with total mana value 3 or less from your graveyard to the battlefield. Put a deathtouch counter on either of them. Then put a menace counter on either of them.")
    private val cheap = Cards.invent("Iko13 Cheap Ghoul", "{1}", "Creature — Zombie", "", "1/1")
    private val dear = Cards.invent("Iko13 Dear Ghoul", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val artisan = Cards.invent("Iko13 Gravebound Artisan", "{B/G}{B/G}", "Creature — Nightmare", """
        This creature gets +1/+1 for each creature card in your graveyard.
        {X}{B/G}, {T}, Sacrifice another creature: Search your library for a creature card with mana value X or less, put it onto the battlefield, then shuffle. Activate only as a sorcery.
    """.trimIndent(), "1/1")
    private val fetched = Cards.invent("Iko13 Fetched Ogre", "{1}{B}", "Creature — Ogre", "", "3/3")
    private val tooBig = Cards.invent("Iko13 Too Big Ogre", "{3}{B}", "Creature — Ogre", "", "5/5")
    private val skycat = Cards.invent("Iko13 Skycat Emperor", "{W}{U}", "Creature — Elemental Cat", """
        Flying
        This creature gets +1/+1 for each other creature you control with flying.
    """.trimIndent(), "1/1")

    private fun Scenario.mutates(name: String, onto: String, where: String = Mutate.ON_TOP) {
        alice.casts(name, way = alternativeOf(name, Keyword.Mutate.Kind), target = onto)
        allPass()
        val d = pending
        assertTrue(d is Decision.ChooseOption, "Expected the on top / under choice, not $d")
        answer(Answer.Option(where))
    }

    /** Answers "you may pay" with yes and pays the suggested mana. */
    private fun Scenario.mayPay() {
        may(true)
        answer(Answer.ManaPayment((pending as Decision.ManaPayment).suggestion))
    }

    // CR 707.9b (the token is 1/1), 608.2c ("It gains haste" is the token, not the exiled card), 611.2a (until your next turn)
    @Test
    fun revengeMakesAOneOneCopyWithHasteUntilYourNextTurn() = scenario {
        alice.battlefield(revenge)
        alice.graveyard(knight)
        bob.library("Forest", "Forest")
        alice.library("Forest", "Forest")
        advanceTo(TurnStep.BeginningOfCombat)
        targetsIfAsked(knight)
        resolveAll()
        expect {
            knight.zone shouldBe Zone.Battlefield
            knight.power shouldBe 1
            knight.toughness shouldBe 1
            knight hasKeyword Keyword.Haste
        }
        advanceTo(TurnStep.Upkeep, turn = 3)
        expect { knight lacksKeyword Keyword.Haste }
    }

    // CR 603.10a (look back: it had no flying as it died), 400.7 (a new object), 122.1b (a flying counter gives flying)
    @Test
    fun mothQueenReturnsADeadCreatureWithoutFlyingWithAFlyingCounter() = scenario {
        alice.battlefield(moth, bear, "Swamp", "Swamp")
        alice.hand(smite)
        alice.casts(smite, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.counters(flyingCounter) shouldBe 1
            bear hasKeyword Keyword.Flying
        }
    }

    // CR 603.10a: a creature that had flying doesn't trigger it
    @Test
    fun mothQueenLeavesADeadFlyerDead() = scenario {
        alice.battlefield(moth, hawk, "Swamp", "Swamp")
        alice.hand(smite)
        alice.casts(smite, target = hawk)
        resolveAll()
        expect { hawk.zone shouldBe Zone.Graveyard }
    }

    // CR 603.2: "a creature you control": an opponent's creature that dies stays dead
    @Test
    fun mothQueenIgnoresAnOpponentsCreature() = scenario {
        alice.battlefield(moth, "Swamp", "Swamp")
        bob.battlefield(bear)
        alice.hand(smite)
        alice.casts(smite, target = bear)
        resolveAll()
        expect { bear.zone shouldBe Zone.Graveyard }
    }

    // CR 608.2h: the exiled creature's toughness as it last existed is the life lost; CR 608.2c: no Human, so the condition holds
    @Test
    fun tacticsExilesAndLosesLifeEqualToToughness() = scenario {
        alice.battlefield("Plains", "Swamp")
        alice.hand(tactics)
        bob.battlefield(giant)
        alice.casts(tactics, target = giant)
        resolveAll()
        expect {
            giant.zone shouldBe Zone.Exile
            alice.life shouldBe 15
        }
    }

    // CR 608.2c: with a Human you control the life is not lost
    @Test
    fun tacticsWithAHumanLosesNoLife() = scenario {
        alice.battlefield("Plains", "Swamp", scout)
        alice.hand(tactics)
        bob.battlefield(giant)
        alice.casts(tactics, target = giant)
        resolveAll()
        expect {
            giant.zone shouldBe Zone.Exile
            alice.life shouldBe 20
        }
    }

    // CR 122.1b: the counter goes on a non-Human creature only; the ability then counts creatures with lifelink, the counter's own included
    @Test
    fun duskfangPutsALifelinkCounterThenPumpsCreaturesWithLifelink() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp", "Swamp", scout, bear, hawk)
        alice.hand(duskfang)
        alice.casts(duskfang)
        resolveAll()
        targetsIfAsked(bear)
        resolveAll()
        expect { bear.counters(lifelinkCounter) shouldBe 1 }
    }

    // CR 122.1b, 602.2: the {T} ability puts a +1/+1 counter on each creature with lifelink (only the one holding the counter)
    @Test
    fun duskfangAbilityPumpsOnlyCreaturesWithLifelink() = scenario {
        alice.battlefield(duskfang, "Swamp", "Swamp")
        alice.battlefield(bear, counters = listOf(lifelinkCounter to 1))
        alice.battlefield(hawk)
        alice.activates(duskfang)
        resolveAll()
        expect {
            bear.counters(p1p1) shouldBe 1
            hawk.counters(p1p1) shouldBe 0
            duskfang.counters(p1p1) shouldBe 0
        }
    }

    // CR 613.4c, 205.3: other Humans get +1/+1 (not the General); CR 602.2: sacrifice two Humans as a cost, then destroy a creature with power 4 or greater
    @Test
    fun generalSacrificesTwoHumansToDestroyABigCreature() = scenario {
        alice.battlefield(kudro, scout, scout2, "Plains", "Plains")
        bob.battlefield(giant)
        expect {
            scout.power shouldBe 2
            kudro.power shouldBe 3
        }
        alice.activates(kudro, target = giant, choosing = listOf(scout, scout2))
        resolveAll()
        expect {
            giant.zone shouldBe Zone.Graveyard
            scout.zone shouldBe Zone.Graveyard
            scout2.zone shouldBe Zone.Graveyard
            kudro.zone shouldBe Zone.Battlefield
        }
    }

    // CR 603.2: another Human entering exiles a card from an opponent's graveyard (target only from an opponent's graveyard)
    @Test
    fun generalExilesFromAnOpponentsGraveyardWhenAHumanEnters() = scenario {
        alice.battlefield(kudro, "Plains")
        alice.hand(scout)
        alice.graveyard(bear)
        bob.graveyard(knight)
        alice.casts(scout)
        targetsIfAsked(knight)
        resolveAll()
        expect {
            knight.zone shouldBe Zone.Exile
            bear.zone shouldBe Zone.Graveyard
        }
    }

    // CR 602.2: tapping two untapped Humans is a cost; a third stays untapped; CR 701.26a: the target creature taps
    @Test
    fun lockdownTapsTwoHumansToTapAnOpponentsCreature() = scenario {
        alice.battlefield(lockdown, scout, scout2, scout3, "Plains", "Plains")
        bob.battlefield(giant)
        alice.activates(lockdown, target = giant, choosing = listOf(scout, scout2))
        resolveAll()
        expect {
            giant.tapped shouldBe true
            scout.tapped shouldBe true
            scout2.tapped shouldBe true
            scout3.tapped shouldBe false
            scout3.power shouldBe 2
        }
    }

    // CR 702.29c (cycling), 603.12 (a reflexive trigger after paying {2}), 120.3 + 119.1: two damage and two life
    @Test
    fun savaiPaysAfterCyclingToDamageAndGainLife() = scenario {
        alice.battlefield(thundermane, "Plains", "Plains", "Plains")
        alice.hand(cycler)
        alice.library("Forest", "Forest")
        bob.battlefield(bear)
        alice.activates(cycler)
        resolveAll()
        mayPay()
        targetsIfAsked(bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            alice.life shouldBe 22
        }
    }

    // CR 603.12: declining the payment means the reflexive trigger never happens
    @Test
    fun savaiDecliningThePaymentDoesNothing() = scenario {
        alice.battlefield(thundermane, "Plains", "Plains", "Plains")
        alice.hand(cycler)
        alice.library("Forest", "Forest")
        bob.battlefield(bear)
        alice.activates(cycler)
        resolveAll()
        may(false)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Battlefield
            alice.life shouldBe 20
        }
    }

    // CR 400.7: exiled and returned, the creature is a new object: its counters are gone and it is summoning sick (CR 302.6)
    @Test
    fun escapeRouteBlinksACreatureAndItLosesItsCounters() = scenario {
        alice.battlefield(protocol, "Island", "Island", "Island")
        alice.battlefield(bear, counters = listOf(p1p1 to 2))
        alice.hand(cycler)
        alice.library("Forest", "Forest")
        alice.activates(cycler)
        resolveAll()
        mayPay()
        targetsIfAsked(bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Battlefield
            bear.counters(p1p1) shouldBe 0
            bear.power shouldBe 2
        }
    }

    // CR 702.140d, 122.1: the +1/+1 counter lands on the merged creature (the one that mutated) and its controller gains 2 life
    @Test
    fun harvesterPutsACounterOnTheMergedCreatureAndGainsLife() = scenario {
        alice.battlefield("Forest", "Forest", symbiote, bear)
        alice.hand(mutant)
        mutates(mutant, onto = bear)
        allPass()
        expect {
            mutant.counters(p1p1) shouldBe 1
            alice.life shouldBe 22
        }
    }

    // CR 702.140d: "this creature mutates" triggers when something mutates onto the creature itself; "it" is the merged creature
    @Test
    fun clutchGetsACounterWhenAnotherCreatureMutatesOntoIt() = scenario {
        alice.battlefield("Forest", "Forest", egg)
        alice.hand(mutant)
        mutates(mutant, onto = egg, where = Mutate.UNDER)
        allPass()
        expect { egg.counters(p1p1) shouldBe 1 }
    }

    // CR 115.1 + 601.2c (up to two targets, total mana value 3 or less), 608.2c ("either of them": a choice for each counter)
    @Test
    fun callPutsOneCounterOnEachChosenCreature() = scenario {
        alice.hand(call)
        alice.battlefield("Swamp", "Swamp", "Swamp")
        alice.graveyard(cheap, dear)
        alice.casts(call, targets = listOf(cheap, dear))
        resolveAll()
        alice.chooses(cheap)
        alice.chooses(dear)
        resolveAll()
        expect {
            cheap.zone shouldBe Zone.Battlefield
            dear.zone shouldBe Zone.Battlefield
            cheap hasKeyword Keyword.Deathtouch
            dear hasKeyword Keyword.Menace
            cheap lacksKeyword Keyword.Menace
        }
    }

    // CR 107.3 (X is announced), 701.23 (search for mana value X or less), 602.2 (sacrifice another creature), 613.4c (+1/+1 per creature card in the graveyard)
    @Test
    fun artisanSacrificesACreatureAndFindsOneOfManaValueXOrLess() = scenario {
        alice.battlefield(artisan, bear, "Swamp", "Swamp", "Swamp")
        alice.library(fetched, tooBig, "Forest")
        expect { artisan.power shouldBe 1 }
        alice.activates(artisan, x = 2, choosing = listOf(bear))
        resolveAll()
        alice.chooses(fetched)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            fetched.zone shouldBe Zone.Battlefield
            tooBig.zone shouldBe Zone.Library
            artisan.power shouldBe 2
        }
    }

    // CR 613.4c: counts only other creatures with flying that you control
    @Test
    fun skycatCountsOnlyYourOtherFlyers() = scenario {
        alice.battlefield(skycat, hawk, bear)
        bob.battlefield(hawk)
        expect {
            skycat.power shouldBe 2
            skycat.toughness shouldBe 2
        }
    }
}
