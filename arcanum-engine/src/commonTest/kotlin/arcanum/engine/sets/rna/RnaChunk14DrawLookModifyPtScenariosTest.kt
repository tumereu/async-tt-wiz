package arcanum.engine.sets.rna

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.cards.face
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.CastWay
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.dgm.payIfAsked
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.sets.tdm.Plain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** RNA chunk 14, played: a card put into an opponent's graveyard from anywhere (a spell's kill, an attack's discard; 3 players, not your
 * own), two tap abilities sharing one {T}, a land put onto the battlefield by an instant after the land drop, a cast trigger on
 * multicolored (hybrid) spells only, deathtouch on your instants and sorceries but not on a creature's ability, a split half exiling an
 * opponent's creature (its controller gets the token), a planeswalker-type condition only for your own planeswalker, a graveyard exile
 * making a Spirit only for a creature card, Gates counted and a two-Gate keyword grant, multicolored creatures pumped, a nontoken death
 * trigger (the source itself included) and three anthems for opponents, other creatures and other fliers. Basilica-style discard and
 * life, Shimmer-style and Silhana-style library looks and Dovin's planeswalker condition are mechanically tested cards; their parser
 * tests are in RnaChunk14DrawLookModifyPtTest. */
class RnaChunk14DrawLookModifyPtScenariosTest {
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val specter = Cards.invent("Rna14 The Specter of Lowspire", "{4}{B}{B}", "Legendary Creature — Vampire", """
        Flying, lifelink
        Whenever Rna14 The Specter of Lowspire attacks, defending player discards a card.
        Whenever a card is put into an opponent's graveyard from anywhere, put a +1/+1 counter on Rna14 The Specter of Lowspire.
    """, "3/3")
    private val coven = Cards.invent("Rna14 Coven Guildmage", "{B}{R}", "Creature — Human Shaman", """
        {3}{B}, {T}: Target player discards a card. Activate only as a sorcery.
        {R}, {T}: This creature deals 1 damage to target opponent or planeswalker.
    """, "2/2")
    private val tribunal = Cards.invent("Rna14 Tribunal Guildmage", "{W}{U}", "Creature — Human Wizard", """
        {W}, {T}: You gain 2 life.
        {U}, {T}: Draw a card, then discard a card.
    """, "2/2")
    private val coil = Cards.invent("Rna14 Verdant Coil", "{G}{U}", "Instant",
        "Draw a card. You may put a land card from your hand onto the battlefield.")
    private val codex = Cards.invent("Rna14 Codex of the Guildpact", "{5}", "Artifact — Book", """
        Whenever you cast a multicolored spell, draw a card.
        {T}: Add one mana of any color.
    """)
    private val plaguewind = Cards.invent("Rna14 Plaguewind Spirit", "{2}{B}", "Creature — Spirit", """
        Menace, deathtouch
        Instant and sorcery spells you control have deathtouch. (Any amount of damage they deal to a creature is enough to destroy it.)
    """, "3/2")
    private val gestation = Cards.inventFaces("Split",
        face("Rna14 Gestation", "{G/U}", "Sorcery",
            "Look at the top five cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.",
            null, null, null),
        face("Rna14 Discordance", "{1}{G}{U}", "Instant",
            "Exile target creature. That creature's controller creates a 3/3 green Frog Lizard creature token.", null, null, null))
    private val hog = Cards.invent("Rna14 Trampling War Hog", "{1}{R}{G}", "Creature — Boar", """
        Haste
        As long as you control a Domri planeswalker, this creature gets +1/+1 and has trample.
    """, "3/1")
    private val domri = Cards.invent("Rna14 Domra, Riot Caller", "{R}{G}", "Legendary Planeswalker — Domri", "[+1]: You gain 1 life.",
        loyalty = "3")
    private val exoneration = Cards.invent("Rna14 Spectral Exoneration", "{4}{W}{B}", "Enchantment", """
        Creatures you control get +1/+1.
        Creatures your opponents control get -1/-1.
        {2}{W}{B}: Exile target card from an opponent's graveyard. If it was a creature card, you create a 1/1 white and black Spirit creature token with flying.
    """)
    private val ewe = Cards.invent("Rna14 Gatecrasher Ewe", "{2}{G}", "Creature — Sheep", """
        This creature gets +1/+1 for each Gate you control.
        As long as you control two or more Gates, this creature has vigilance and trample.
    """, "2/2")
    private val gate = Cards.invent("Rna14 Market Gate", null, "Land — Gate", "{T}: Add {G}.")
    private val bobGate = Cards.invent("Rna14 Harbor Gate", null, "Land — Gate", "{T}: Add {U}.")
    private val prism = Cards.invent("Rna14 Prism of the Guildpact", "{2}", "Artifact", "Multicolored creatures you control get +1/+1.")
    private val hybridSprite = Cards.invent("Rna14 Hedge Sprite", "{G/U}", "Creature — Faerie", "", "1/1")
    private val bobHybrid = Cards.invent("Rna14 Marsh Imp", "{B/R}", "Creature — Imp", "", "1/1")
    private val jessa = Cards.invent("Rna14 Jessa, the Scourge Dancer", "{1}{B}{R}", "Legendary Creature — Human Shaman", """
        Other creatures you control get +1/+0.
        Whenever a nontoken creature you control dies, Rna14 Jessa, the Scourge Dancer deals 1 damage to any target.
    """, "2/2")
    private val shaman = Cards.invent("Rna14 Rending Shaman", "{R}{R}{G}{G}", "Creature — Giant Shaman", """
        This creature can't be blocked by more than one creature.
        Whenever this creature deals combat damage to a player, destroy target artifact or enchantment that player controls.
    """, "5/5")
    private val skywarden = Cards.invent("Rna14 Senate Skywarden", "{4}{W}{U}", "Creature — Human Knight", """
        Flying, first strike
        Creatures your opponents control get -1/-0.
    """, "3/3")
    private val steeples = Cards.invent("Rna14 Spirit of the Steeples", "{3}{W}", "Creature — Spirit", """
        Flying
        Other creatures you control with flying get +0/+1.
    """, "2/4")
    private val galeforce = Cards.invent("Rna14 Galeforce Drake", "{4}{U}", "Creature — Drake", """
        Flying
        Other creatures you control with flying get +1/+0.
    """, "3/3")
    private val carolCharm = Cards.invent("Rna14 Carol's Charm", "{W}", "Enchantment", "")

    // ---- Discard, draw, tap abilities

    /** A creature card Alice's spell kills goes to Carol's graveyard (+1), the spell goes to Alice's own (no counter); attacking Bob makes
     * Bob discard (+1) and not Carol; the 5/5 lifelinker then hits Bob. */
    // CR 603.2, 404.1 (an opponent's graveyard); CR 508.5 (the defending player); CR 702.15b (lifelink)
    @Test
    fun specterGrowsForCardsPutIntoOpponentsGraveyards() = scenario(players = 3) {
        alice.battlefield(specter, "Mountain")
        alice.hand(Plain.shock)
        bob.hand("Swamp")
        carol.battlefield(Plain.elf)
        carol.hand("Island")
        alice.casts(Plain.shock, target = Plain.elf)
        resolveAll()
        expect {
            carol.graveyard has Plain.elf
            alice.graveyard has Plain.shock
            specter.counters(p1p1) shouldBe 1
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(specter, defender = "bob")
        resolveAll()
        expect {
            bob.graveyard has "Swamp"
            carol.hand.size shouldBe 1
            specter.counters(p1p1) shouldBe 2
        }
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 15
            alice.life shouldBe 25
        }
    }

    /** The damage ability taps the Guildmage: the discard ability can't be activated too; the damage goes to an opponent. */
    // CR 602.2b, 601.2h: {T} can be paid once; CR 115.1 (target opponent or planeswalker)
    @Test
    fun covenGuildmageTapsForOneAbilityOnly() = scenario {
        alice.battlefield(coven, "Mountain", "Swamp", "Swamp", "Swamp", "Swamp")
        bob.hand("Island")
        alice.activates(coven, ability = 1, target = "bob")
        payIfAsked()
        resolveAll()
        expect {
            bob.life shouldBe 19
            coven.tapped shouldBe true
        }
        assertFails { alice.activates(coven, ability = 0, target = "bob") }
    }

    /** In Alice's main phase with an empty Stack, the discard ability makes the target player discard. */
    // CR 602.5d: activate only as a sorcery; CR 701.9a
    @Test
    fun covenGuildmageMakesTheTargetPlayerDiscard() = scenario {
        alice.battlefield(coven, "Swamp", "Swamp", "Swamp", "Swamp")
        bob.hand("Island")
        alice.activates(coven, ability = 0, target = "bob")
        payIfAsked()
        resolveAll()
        expect { bob.graveyard has "Island" }
    }

    /** The life ability taps the Guildmage: the loot can't be activated in the same turn. */
    // CR 602.2b: both abilities need {T}
    @Test
    fun tribunalGuildmageTapsForOneAbilityOnly() = scenario {
        alice.battlefield(tribunal, "Plains", "Island")
        alice.library("Island", "Island")
        alice.activates(tribunal, ability = 0)
        resolveAll()
        expect { alice.life shouldBe 22 }
        assertFails { alice.activates(tribunal, ability = 1) }
    }

    /** Alice has played her land for the turn; the instant still puts a Forest from her hand onto the battlefield. */
    // CR 305.4: putting a land onto the battlefield isn't playing a land
    @Test
    fun verdantCoilPutsALandAfterTheLandDrop() = scenario {
        alice.battlefield("Forest", "Island")
        alice.hand(coil, "Forest", "Plains")
        alice.library("Island", "Island")
        alice.plays("Plains")
        alice.casts(coil)
        payIfAsked()
        resolveAll()
        alice.chooses("Forest")
        resolveAll()
        expect {
            alice.battlefield.size shouldBe 4
            alice.hand.size shouldBe 1
            alice.hand has "Island"
        }
    }

    /** A mono-green creature draws nothing; a green/blue hybrid creature (multicolored) draws a card. */
    // CR 105.2b, 202.2 (a hybrid symbol is both colours); CR 601.2i
    @Test
    fun codexDrawsForMulticoloredSpellsOnly() = scenario {
        alice.battlefield(codex, "Forest", "Forest")
        alice.hand(Plain.elf, hybridSprite)
        alice.library("Island", "Island")
        alice.casts(Plain.elf, paying = listOf("Forest"))
        payIfAsked()
        resolveAll()
        expect { alice.hand.size shouldBe 1 }
        alice.casts(hybridSprite, paying = listOf("Forest#1"))
        payIfAsked()
        resolveAll()
        expect {
            alice.battlefield has hybridSprite
            alice.hand.size shouldBe 1
            alice.hand has "Island"
        }
    }

    /** A 1-damage sorcery destroys a 5/5; the creature's own 1-damage ability (no deathtouch) leaves a 3/3 alive. */
    // CR 702.2b, 704.5h: deathtouch damage destroys; CR 702.2c: deathtouch on a spell; the creature's ability's source is the creature
    @Test
    fun plaguewindGivesDeathtouchToSpellsOnly() = scenario {
        alice.battlefield(plaguewind, Plain.pinger, "Mountain")
        alice.hand(Plain.bolt)
        bob.battlefield(Plain.giant, Plain.golem)
        alice.casts(Plain.bolt, target = Plain.giant)
        resolveAll()
        alice.activates(Plain.pinger, target = Plain.golem)
        resolveAll()
        expect {
            bob.graveyard has Plain.giant
            bob.battlefield has Plain.golem
        }
    }

    /** Discordance exiles Bob's creature; Bob (its controller), not Alice or Carol, gets the 3/3 Frog Lizard. */
    // CR 709.3 (one half cast), 608.2h: the exiled creature's controller as it last existed
    @Test
    fun discordanceGivesTheTokenToTheExiledCreaturesController() = scenario(players = 3) {
        alice.battlefield("Forest", "Island", "Island")
        alice.hand(gestation)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.bear)
        alice.casts(gestation, target = Plain.ogre, way = CastWay(face = 1))
        payIfAsked()
        resolveAll()
        expect {
            bob.exile has Plain.ogre
            assertEquals(1, tokens("Frog Lizard Token").size)
            "Frog Lizard Token".controller shouldBe bob.id
            "Frog Lizard Token".power shouldBe 3
            carol.battlefield.size shouldBe 1
        }
    }

    // ---- Power and toughness

    /** Bob's Domri doesn't count; once Alice controls one, the Hog is 4/2 with trample. */
    // CR 611.3a, 613.1f, 613.4c: "you control a Domri planeswalker"
    @Test
    fun hogNeedsItsOwnControllersDomri() = scenario {
        alice.battlefield(hog, "Mountain", "Forest")
        alice.hand(domri)
        bob.battlefield(domri, counters = listOf(CounterKind.Loyalty to 3))
        expect {
            hog.power shouldBe 3
            hog lacksKeyword Keyword.Trample.kind
        }
        alice.casts(domri)
        payIfAsked()
        resolveAll()
        expect {
            hog.power shouldBe 4
            hog.toughness shouldBe 2
            hog hasKeyword Keyword.Trample.kind
        }
    }

    /** Alice's creature gets +1/+1, Bob's and Carol's -1/-1; exiling Bob's creature card makes a Spirit (a 2/2 flier with the anthem);
     * exiling Carol's sorcery card makes none. */
    // CR 613.4c; CR 608.2h: "if it was a creature card" looks at the card as it last existed in the graveyard
    @Test
    fun exonerationMakesASpiritOnlyForACreatureCard() = scenario(players = 3) {
        alice.battlefield(exoneration, Plain.elf, "Plains", "Plains", "Swamp", "Swamp", "Plains", "Plains", "Swamp", "Swamp")
        bob.battlefield(Plain.bear)
        bob.graveyard(Plain.ogre)
        carol.battlefield(Plain.giant)
        carol.graveyard(Plain.study)
        expect {
            Plain.elf.power shouldBe 2
            Plain.bear.power shouldBe 1
            Plain.giant.toughness shouldBe 4
        }
        alice.activates(exoneration, target = Plain.ogre)
        payIfAsked()
        resolveAll()
        expect {
            bob.exile has Plain.ogre
            assertEquals(1, tokens("Spirit Token").size)
            "Spirit Token".power shouldBe 2
            "Spirit Token" hasKeyword Keyword.Flying.kind
        }
        alice.activates(exoneration, target = Plain.study)
        payIfAsked()
        resolveAll()
        expect {
            carol.exile has Plain.study
            assertEquals(1, tokens("Spirit Token").size)
        }
    }

    /** One Gate of Alice's (Bob's doesn't count): 3/3 without vigilance; a second one: 4/4 with vigilance and trample. */
    // CR 613.4c (counted continuously), 611.3a; CR 205.3i (Gate)
    @Test
    fun eweCountsItsControllersGates() = scenario {
        alice.battlefield(ewe, gate)
        alice.hand(gate)
        bob.battlefield(bobGate)
        expect {
            ewe.power shouldBe 3
            ewe lacksKeyword Keyword.Vigilance.kind
        }
        alice.plays(gate)
        expect {
            ewe.power shouldBe 4
            ewe.toughness shouldBe 4
            ewe hasKeyword Keyword.Vigilance.kind
            ewe hasKeyword Keyword.Trample.kind
        }
    }

    /** Alice's hybrid creature is multicolored (+1/+1); her mono-green one and Bob's hybrid one aren't pumped. */
    // CR 105.2b, 202.2; CR 613.4c
    @Test
    fun prismPumpsOnlyYourMulticoloredCreatures() = scenario {
        alice.battlefield(prism, hybridSprite, Plain.elf)
        bob.battlefield(bobHybrid)
        expect {
            hybridSprite.power shouldBe 2
            hybridSprite.toughness shouldBe 2
            Plain.elf.power shouldBe 1
            bobHybrid.power shouldBe 1
        }
    }

    /** Another creature gets +1/+0, Jessa doesn't; Jessa herself dying (a nontoken creature Alice controlled) deals 1 damage; Bob's
     * creature dying doesn't. */
    // CR 613.4c ("other"); CR 603.6c, 603.10a: a leaves-the-battlefield trigger looks back, so it sees its own death; CR 603.2 (you control)
    @Test
    fun jessaTriggersOnHerOwnDeathAndNotOnOpponentsCreatures() = scenario {
        alice.battlefield(jessa, Plain.elf, "Swamp", "Swamp")
        alice.hand(Plain.doom, "Steppe Doom")
        bob.battlefield(Plain.bear)
        expect {
            Plain.elf.power shouldBe 2
            jessa.power shouldBe 2
        }
        alice.casts(Plain.doom, target = Plain.bear)
        resolveAll()
        assertTrue(state.stack.isEmpty() && pending == null)
        expect {
            bob.graveyard has Plain.bear
            bob.life shouldBe 20
        }
        alice.casts(Plain.doom, target = jessa)
        resolveAll()
        if (pending is Decision.Targets) answer(Answer.Targets(listOf(target("bob"))))
        resolveAll()
        expect {
            alice.graveyard has jessa
            bob.life shouldBe 19
            Plain.elf.power shouldBe 1
        }
    }

    /** Unblocked, the Shaman hits Bob: only Bob's artifact or enchantment is offered (not Carol's), and it is destroyed. */
    // CR 510.1, 603.2: "that player" is the player dealt combat damage; CR 115.1
    @Test
    fun rendingShamanDestroysOnlyTheDamagedPlayersPermanent() = scenario(players = 3) {
        alice.battlefield(shaman)
        bob.battlefield(Plain.idol)
        carol.battlefield(carolCharm)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(shaman, defender = "bob")
        repeat(10) { if (pending !is Decision.Targets && state.stack.isEmpty()) allPass() }
        (pending as? Decision.Targets)?.let { d ->
            assertEquals(listOf(target(Plain.idol)), d.options)
            answer(Answer.Targets(d.options))
        }
        resolveAll()
        expect {
            bob.life shouldBe 15
            bob.graveyard has Plain.idol
            carol.battlefield has carolCharm
        }
    }

    /** The opponents' creatures get -1/-0; Alice's fliers get +1/+0 and +0/+1 from the other two lords (not their own); Alice's ground
     * creature gets neither; Carol's flier gets only the -1/-0. */
    // CR 613.4c; CR 702.9a: the group is picked by flying; "other" excludes the source
    @Test
    fun anthemsForOpponentsAndOtherFliers() = scenario(players = 3) {
        alice.battlefield(skywarden, galeforce, steeples, Plain.bear)
        bob.battlefield(Plain.ogre)
        carol.battlefield(Plain.dragon)
        expect {
            skywarden.power shouldBe 4
            skywarden.toughness shouldBe 4
            galeforce.power shouldBe 3
            galeforce.toughness shouldBe 4
            steeples.power shouldBe 3
            steeples.toughness shouldBe 4
            Plain.bear.power shouldBe 2
            Plain.bear.toughness shouldBe 2
            Plain.ogre.power shouldBe 2
            Plain.dragon.power shouldBe 3
            Plain.dragon.toughness shouldBe 4
        }
    }
}
