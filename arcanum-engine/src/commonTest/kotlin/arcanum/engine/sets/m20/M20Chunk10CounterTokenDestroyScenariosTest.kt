package arcanum.engine.sets.m20

import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.spm.targets
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** M20 chunk 10, played: tokens counted by name or made for a creature's controller, a lord for the token's type, destroy by damage, colour and tapped status, destroy all nonland permanents, and a counterspell for creature spells. The cards are invented, with the real cards' oracle text. */
class M20Chunk10CounterTokenDestroyScenariosTest {
    private val rebuke = Cards.invent("Mist Rebuke M20", "{2}{U}{U}", "Instant", """
        Counter target creature spell.
        Draw a card.
    """.trimIndent())
    private val whelpKeeper = Cards.invent("Moss Whelp Keeper M20", "{2}{G}", "Creature — Wolf", "When this creature enters, create a 2/2 green Wolf creature token.", "0/1")
    private val tallWarden = Cards.invent("Tall Warden M20", "{5}{G}{G}", "Creature — Giant Druid", """
        Reach
        When this creature enters, create two 2/2 green Wolf creature tokens.
    """.trimIndent(), "5/5")
    private val thrall = Cards.invent("Grave Thrall M20", "{3}{B}", "Creature — Zombie",
        "When this creature enters, create a 2/2 black Zombie creature token for each card named Grave Thrall M20 in your graveyard.", "3/2")
    private val smith = Cards.invent("Rivet Smith M20", "{3}{W}", "Creature — Phyrexian Human Artificer", """
        When this creature enters, create a 3/3 colorless Phyrexian Golem artifact creature token.
        Golems you control get +1/+1.
    """.trimIndent(), "1/1")
    private val cleansing = Cards.invent("Total Blanking M20", "{3}{W}{W}{W}", "Sorcery", "Destroy all nonland permanents.")
    private val cutthroat = Cards.invent("Reef Cutthroat M20", "{3}{B}", "Creature — Human Pirate",
        "When this creature enters, destroy target creature an opponent controls that was dealt damage this turn.", "3/3")
    private val brawler = Cards.invent("Crag Brawler M20", "{2}{B}{R}", "Creature — Ogre Berserker", "{2}{B}{R}: Destroy target creature that was dealt damage this turn.", "4/3")
    private val grasp = Cards.invent("Withering Grasp M20", "{1}{B}", "Instant", "Destroy target creature or planeswalker that's green or white. You gain 1 life.")
    private val smite = Cards.invent("Tower Smite M20", "{2}{W}", "Sorcery", "Destroy target tapped creature. You gain 1 life for each creature you control with flying.")
    private val paladin = Cards.invent("Dawn Paladin M20", "{2}{W}{W}{W}", "Creature — Elemental Knight", """
        Vigilance
        When this creature enters, destroy up to one target nonland permanent. Its controller creates a 3/3 colorless Golem artifact creature token.
        When this creature dies, return target artifact or enchantment card from your graveyard to your hand.
    """.trimIndent(), "4/6")
    private val spark = Cards.invent("Ember Spark M20c10", "{R}", "Instant", "Ember Spark M20c10 deals 1 damage to target creature.")
    private val bear = Cards.invent("Hollow Bear M20c10", "{1}{G}", "Creature — Bear", "", "2/2")
    private val drake = Cards.invent("Reed Drake M20c10", "{1}{U}", "Creature — Drake", "Flying", "2/2")
    private val sentry = Cards.invent("Plain Sentry M20c10", "{1}{W}", "Creature — Human Soldier", "", "2/2")
    private val idol = Cards.invent("Dull Idol M20c10", "{2}", "Artifact", "")
    private val shade = Cards.invent("Lone Shade M20c10", "{1}{B}", "Creature — Shade", "", "2/2")

    // CR 701.6a, 114.1: only creature spells can be targeted; the counter is followed by a draw
    @Test
    fun counterOnlyCreatureSpellsThenDraw() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.library("Plains")
        alice.hand(rebuke)
        bob.battlefield("Mountain", "Forest", "Forest")
        bob.hand(spark, bear)
        turn(active = bob)
        bob.casts(bear)
        bob.passes()
        alice.casts(rebuke, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            "Plains".zone shouldBe Zone.Hand
        }
    }

    // CR 701.6a, 114.1: a noncreature spell isn't a legal target
    @Test
    fun counterCreatureSpellRefusesNoncreatureSpell() = scenario {
        alice.battlefield("Island", "Island", "Island", "Island")
        alice.hand(rebuke)
        bob.battlefield("Mountain")
        bob.hand(spark)
        alice.battlefield(bear)
        turn(active = bob)
        bob.casts(spark, target = bear)
        bob.passes()
        assertFailsWith<IllegalArgumentException> { alice.casts(rebuke, target = spark) }
    }

    // CR 111.1, 603.1: an enters trigger makes the token; CR 111.4: two tokens
    @Test
    fun enterTriggersMakeWolfTokens() = scenario {
        alice.battlefield("Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest", "Forest")
        alice.hand(whelpKeeper, tallWarden)
        alice.casts(whelpKeeper)
        resolveAll()
        expect { alice.battlefield.names.count { it?.contains("Wolf") == true } shouldBe 1 }
        alice.casts(tallWarden)
        resolveAll()
        expect { alice.battlefield.names.count { it?.contains("Wolf") == true } shouldBe 3 }
    }

    // CR 201.2, 111.4: one token for each card with the same name in the graveyard, the new card itself not counted (it's on the battlefield)
    @Test
    fun zombiesForEachNamesakeInGraveyard() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", "Swamp")
        alice.graveyard(thrall, thrall)
        alice.hand(thrall)
        alice.casts(thrall)
        resolveAll()
        expect { alice.battlefield.names.count { it?.contains("Zombie") == true } shouldBe 2 }
    }

    // CR 613.4c, 205.3: the token is a Golem, so it gets the lord's +1/+1 (the 1/1 Smith isn't a Golem)
    @Test
    fun golemTokenGetsTheLordBonus() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", "Plains")
        alice.hand(smith)
        alice.casts(smith)
        resolveAll()
        expect {
            smith.power shouldBe 1
            alice.battlefield.names.single { it?.contains("Golem") == true }!!.power shouldBe 4
        }
    }

    // CR 701.8, 110.1, 305.1: lands survive, every other permanent of every player is destroyed (3 players)
    @Test
    fun destroyAllNonlandPermanentsSparesLands() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains", "Plains", bear, idol)
        bob.battlefield("Forest", sentry)
        carol.battlefield("Island", drake)
        alice.hand(cleansing)
        alice.casts(cleansing)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            idol.zone shouldBe Zone.Graveyard
            sentry.zone shouldBe Zone.Graveyard
            drake.zone shouldBe Zone.Graveyard
            bob.battlefield has "Forest"
            carol.battlefield has "Island"
            alice.battlefield.names.count { it == "Plains" } shouldBe 6
        }
    }

    // CR 701.8, 120.1, 115.1: only the opponent's creature that was dealt damage this turn can be destroyed; the third player's undamaged one stays (3 players)
    @Test
    fun enterDestroysAnOpponentsDamagedCreature() = scenario(players = 3) {
        alice.battlefield("Mountain", "Swamp", "Swamp", "Swamp", "Swamp", bear)
        bob.battlefield(sentry)
        carol.battlefield(shade)
        alice.hand(spark, cutthroat)
        alice.casts(spark, target = sentry)
        resolveAll()
        alice.casts(cutthroat)
        resolveAll()
        expect {
            sentry.zone shouldBe Zone.Graveyard
            shade.zone shouldBe Zone.Battlefield
            bear.zone shouldBe Zone.Battlefield
        }
    }

    // CR 701.8, 602.2, 120.1: the activated ability destroys a creature dealt damage this turn, whoever controls it
    @Test
    fun activatedDestroyOfADamagedCreature() = scenario {
        alice.battlefield("Mountain", "Swamp", "Swamp", "Swamp", "Swamp", "Mountain", brawler)
        bob.battlefield(sentry, bear)
        alice.hand(spark)
        alice.casts(spark, target = bear)
        resolveAll()
        alice.activates(brawler, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            sentry.zone shouldBe Zone.Battlefield
        }
    }

    // CR 701.8, 105.1, 119.1: destroys a green or white creature and gains 1 life; a blue one isn't a legal target
    @Test
    fun destroyByColorGainsLife() = scenario {
        alice.battlefield("Swamp", "Swamp")
        bob.battlefield(bear, sentry, drake)
        alice.hand(grasp)
        alice.casts(grasp, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            sentry.zone shouldBe Zone.Battlefield
            drake.zone shouldBe Zone.Battlefield
            alice.life shouldBe 21
        }
    }

    // CR 115.1, 105.1: a blue creature isn't a legal target
    @Test
    fun destroyByColorRefusesABlueCreature() = scenario {
        alice.battlefield("Swamp", "Swamp")
        bob.battlefield(drake)
        alice.hand(grasp)
        assertFailsWith<IllegalArgumentException> { alice.casts(grasp, target = drake) }
    }

    // CR 701.8, 302.6 (tapped), 119.1: only a tapped creature is a target; life is gained for each flier you control
    @Test
    fun destroyTappedCreatureGainPerFlier() = scenario {
        alice.battlefield("Plains", "Plains", "Plains", drake, drake)
        bob.battlefield(sentry, tapped = false)
        bob.battlefield(bear, tapped = true)
        alice.hand(smite)
        alice.casts(smite, target = bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            sentry.zone shouldBe Zone.Battlefield
            alice.life shouldBe 22
        }
    }

    // CR 115.1, 302.6: an untapped creature isn't a legal target
    @Test
    fun destroyTappedRefusesAnUntappedCreature() = scenario {
        alice.battlefield("Plains", "Plains", "Plains")
        bob.battlefield(sentry)
        alice.hand(smite)
        assertFailsWith<IllegalArgumentException> { alice.casts(smite, target = sentry) }
    }

    // CR 701.8, 608.2h: the destroyed permanent's controller, not the caster, gets the Golem (3 players)
    @Test
    fun destroyedPermanentsControllerGetsTheGolem() = scenario(players = 3) {
        alice.battlefield("Plains", "Plains", "Plains", "Plains", "Plains")
        bob.battlefield(bear)
        carol.battlefield(sentry)
        alice.hand(paladin)
        alice.casts(paladin)
        resolveAll()
        targets(bear)
        resolveAll()
        expect {
            bear.zone shouldBe Zone.Graveyard
            sentry.zone shouldBe Zone.Battlefield
            bob.battlefield.names.count { it?.contains("Golem") == true } shouldBe 1
            alice.battlefield.names.count { it?.contains("Golem") == true } shouldBe 0
            carol.battlefield.names.count { it?.contains("Golem") == true } shouldBe 0
        }
    }
}
