package arcanum.engine.sets.avr

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.scenario.scenario
import kotlin.test.Test
import kotlin.test.assertFailsWith

/**
 * Avacyn Restored chunk 01 in play: the invented names carry the oracle text of Defang, Grounded, Predator's Gambit, Infinite Reflection, Call to
 * Serve, Ghoulflesh, Lightning Prowess and Spectral Prison. The chunk's other Auras play as wordings other sets already play and are parser tests
 * only.
 */
class AvrChunk01EnchantScenariosTest {
    private val ox = Cards.invent("Copperhide Ox", "{2}{G}", "Creature — Ox", "", "3/3")
    private val hound = Cards.invent("Lanternlight Hound", "{1}{G}", "Creature — Dog", "", "2/2")
    private val moorbird = Cards.invent("Ashen Moorbird", "{1}{W}", "Creature — Bird", "Flying", "2/2")
    private val sneak = Cards.invent("Gallowside Sneak", "{B}", "Creature — Human Rogue", "", "1/1")
    private val sentinel = Cards.invent("Tinplate Sentinel", "{2}", "Artifact Creature — Construct", "", "1/1")
    private val herald = Cards.invent("Lamplit Herald", "{1}{W}", "Creature — Human Cleric", "When this creature enters, you gain 1 life.", "1/3")
    private val moorling = Cards.invent("Grudging Moorling", "{G}", "Creature — Goblin", "When this creature enters, you lose 3 life.", "4/4")

    private val unbinding = Cards.invent("Moorland Unbinding", "{W}", "Instant", "Destroy target enchantment.")
    private val reckoning = Cards.invent("Moorland Reckoning", "{B}", "Instant", "Destroy target creature.")
    private val updraft = Cards.invent("Sudden Updraft Lesson", "{U}", "Instant", "Target creature gains flying until end of turn.")
    private val muster = Cards.invent("Muster by Lanternlight", "{W}", "Instant", "Create a 1/1 white Human creature token.")
    private val prodder = Cards.invent("Brass Prodding Rod", "{1}", "Artifact", "{1}: Target creature gets +1/+0 until end of turn.")
    private val shifter = Cards.invent("Charm-Shifting Loom", "{1}", "Artifact", "{1}: Attach target Aura you control to target creature.")

    private val fangs = Cards.invent("Drawn Fangs", "{1}{W}", "Enchantment — Aura", """
        Enchant creature
        Prevent all damage that would be dealt by enchanted creature.
    """)
    private val leaden = Cards.invent("Leaden Wings", "{1}{G}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature loses flying.
    """)
    private val wager = Cards.invent("Loner's Wager", "{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets +2/+1.
        Enchanted creature has intimidate as long as its controller controls no other creatures. (It can't be blocked except by artifact creatures and/or creatures that share a color with it.)
    """)
    private val gallery = Cards.invent("Gallery of Likenesses", "{5}{U}", "Enchantment — Aura", """
        Enchant creature
        When this Aura enters attached to a creature, each other nontoken creature you control becomes a copy of that creature.
        Nontoken creatures you control enter as a copy of enchanted creature.
    """)
    private val host = Cards.invent("Summoned to the Host", "{1}{W}", "Enchantment — Aura", """
        Enchant nonblack creature
        Enchanted creature gets +1/+2, has flying, and is an Angel in addition to its other types.
    """)
    private val skin = Cards.invent("Grave-Rot Skin", "{B}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature gets -1/-1 and is a black Zombie in addition to its other colors and types.
    """)
    private val gift = Cards.invent("Storm-Touched Gift", "{2}{R}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature has haste and "{T}: This creature deals 1 damage to any target."
    """)
    private val cage = Cards.invent("Gheist Cage", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature doesn't untap during its controller's untap step.
        When enchanted creature becomes the target of a spell, sacrifice this Aura.
    """)

    // ---- Drawn Fangs (Defang), Storm-Touched Gift (Lightning Prowess)

    // CR 615.1a: in combat the creature deals nothing and is still dealt damage; another creature of the same player isn't affected
    @Test
    fun fangsPreventTheCreaturesCombatDamageOnly() = scenario {
        alice.battlefield(ox, hound)
        bob.battlefield(herald, fangs)
        attach(fangs, ox)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox, hound)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(herald to ox)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            herald.view.obj?.damage shouldBe 0
            ox.view.obj?.damage shouldBe 1
            bob.life shouldBe 18
        }
    }

    // CR 615.1, 302.6: haste lets the creature use the ability at once; its noncombat damage is prevented too, to a player and to a creature
    @Test
    fun fangsPreventNoncombatDamage() = scenario {
        alice.battlefield(ox, hound, sick = true)
        alice.battlefield(gift)
        bob.battlefield(herald, fangs, "Plains")
        attach(gift, ox)
        attach(fangs, ox)
        alice.activates(ox, target = herald)
        allPass()
        expect {
            herald.view.obj?.damage shouldBe 0
            ox.tapped shouldBe true
        }
    }

    // CR 615.6: the damage is judged as it would be dealt: with the Aura gone by then it is dealt
    @Test
    fun withoutTheFangsTheDamageIsDealt() = scenario {
        alice.battlefield(ox, gift)
        bob.battlefield(fangs, "Plains")
        bob.hand(unbinding)
        attach(gift, ox)
        attach(fangs, ox)
        alice.activates(ox, target = "bob")
        alice.passes()
        bob.casts(unbinding, target = fangs)
        resolve()
        allPass()
        expect { bob.life shouldBe 19 }
    }

    // ---- Leaden Wings (Grounded)

    // CR 613.1f, 702.9b: without flying a creature on the ground can block it
    @Test
    fun aBirdWithLeadenWingsIsBlockedFromTheGround() = scenario {
        alice.battlefield(moorbird)
        bob.battlefield(ox, leaden)
        attach(leaden, moorbird)
        expect { moorbird lacksKeyword Keyword.Flying.kind }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(moorbird)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ox to moorbird)
        advanceTo(TurnStep.EndOfCombat)
        expect { moorbird.zone shouldBe Zone.Graveyard }
    }

    // CR 613.7: flying gained later isn't lost; CR 611.3a: it flies again once the Aura is gone
    @Test
    fun flyingGainedAfterLeadenWingsWorks() = scenario {
        alice.battlefield(moorbird, "Island", "Plains")
        alice.hand(updraft, unbinding)
        bob.battlefield(hound, leaden)
        attach(leaden, hound)
        alice.casts(updraft, target = hound)
        allPass()
        expect { hound hasKeyword Keyword.Flying.kind }
    }

    @Test
    fun theBirdFliesAgainWithoutLeadenWings() = scenario {
        alice.battlefield(moorbird, "Plains")
        alice.hand(unbinding)
        bob.battlefield(leaden)
        attach(leaden, moorbird)
        alice.casts(unbinding, target = leaden)
        allPass()
        expect { moorbird hasKeyword Keyword.Flying.kind }
    }

    // ---- Loner's Wager (Predator's Gambit)

    // CR 702.13b, 509.1b: only artifact creatures and creatures sharing a color may block it; the other players' creatures don't matter
    @Test
    fun aLonerCantBeBlockedByAnotherColor() = scenario(players = 3) {
        alice.battlefield(sneak, wager)
        bob.battlefield(ox)
        carol.battlefield(hound)
        attach(wager, sneak)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sneak, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(ox to sneak) }
    }

    @Test
    fun aLonerCanBeBlockedByAnArtifactCreature() = scenario(players = 3) {
        alice.battlefield(sneak, wager)
        bob.battlefield(ox, sentinel)
        carol.battlefield(hound)
        attach(wager, sneak)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sneak, defender = "bob")
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(sentinel to sneak)
        advanceTo(TurnStep.EndOfCombat)
        expect {
            bob.life shouldBe 20
            sentinel.zone shouldBe Zone.Graveyard
        }
    }

    // CR 303.4e, 611.3a: it is the enchanted creature's controller who may have no other creature, not the Aura's; a token counts, and the
    // +2/+1 doesn't depend on it
    @Test
    fun theWagerCountsTheCreaturesOfItsController() = scenario(players = 3) {
        alice.battlefield(wager, ox, hound, "Swamp")
        alice.hand(reckoning)
        bob.battlefield(sneak, "Plains")
        bob.hand(muster)
        carol.battlefield(moorbird)
        attach(wager, sneak)
        expect { sneak hasKeyword Keyword.Intimidate.kind }
        alice.passes()
        bob.casts(muster)
        allPass()
        expect {
            sneak lacksKeyword Keyword.Intimidate.kind
            sneak.power shouldBe 3
            sneak.toughness shouldBe 2
        }
        alice.casts(reckoning, target = "Human Token")
        allPass()
        expect { sneak hasKeyword Keyword.Intimidate.kind }
    }

    // ---- Gallery of Likenesses (Infinite Reflection)

    // CR 603.6a, 611.2c, 707.2: the Aura's controller's other nontoken creatures become copies, without counters and without an enters trigger
    // (707.4); tokens, and the other creatures of the enchanted creature's controller and of a third player, don't
    @Test
    fun theGalleryCopiesTheCreatureItEnteredOnto() = scenario(players = 3) {
        alice.battlefield(hound, ox, "Plains", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(muster, gallery)
        bob.battlefield(herald, counters = listOf(CounterKind.PowerToughness(1, 1) to 1))
        bob.battlefield(sneak)
        carol.battlefield(moorbird)
        alice.casts(muster, paying = listOf("Plains"))
        allPass()
        alice.casts(gallery, target = herald)
        resolveStack()
        expect {
            hound.subtypes shouldBe listOf(Subtype("Human"), Subtype("Cleric"))
            hound.power shouldBe 1
            hound.toughness shouldBe 3
            ox.toughness shouldBe 3
            ox.power shouldBe 1
            herald.power shouldBe 2
            "Human Token".toughness shouldBe 1
            sneak.subtypes shouldBe listOf(Subtype("Human"), Subtype("Rogue"))
            moorbird.subtypes shouldBe listOf(Subtype("Bird"))
            alice.life shouldBe 20
        }
    }

    // CR 614.1c, 614.12, 707.5: a nontoken creature enters as the copy and has its enters ability, not its own; a token enters as itself; CR
    // 611.2a: with the Aura gone the copies stay copies
    @Test
    fun laterCreaturesEnterAsCopies() = scenario(players = 3) {
        alice.battlefield(hound, "Forest", "Plains", "Plains", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(gallery, moorling, muster, unbinding)
        bob.battlefield(herald)
        alice.casts(gallery, target = herald, paying = List(6) { if (it == 0) "Island" else "Island#$it" })
        resolveStack()
        alice.casts(moorling)
        resolveStack()
        alice.casts(muster, paying = listOf("Plains"))
        resolveStack()
        expect {
            moorling.power shouldBe 1
            moorling.toughness shouldBe 3
            alice.life shouldBe 21
            "Human Token".toughness shouldBe 1
        }
        alice.casts(unbinding, target = gallery)
        resolveStack()
        expect {
            gallery.zone shouldBe Zone.Graveyard
            hound.toughness shouldBe 3
            moorling.toughness shouldBe 3
        }
    }

    // CR 608.2h, 707.2b: the enchanted creature dead before the ability resolves is copied as it last existed
    @Test
    fun aCreatureThatDiedIsStillCopied() = scenario {
        alice.battlefield(hound, "Swamp", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(gallery, reckoning)
        bob.battlefield(herald)
        alice.casts(gallery, target = herald, paying = List(6) { if (it == 0) "Island" else "Island#$it" })
        resolve()
        alice.casts(reckoning, target = herald)
        resolve()
        expect {
            herald.zone shouldBe Zone.Graveyard
            gallery.zone shouldBe Zone.Graveyard
            hound.toughness shouldBe 2
        }
        resolveStack()
        expect { hound.toughness shouldBe 3 }
    }

    // CR 608.2c, 608.2h: "that creature" is the one the Aura entered attached to, also once it enchants another; "enchanted creature" is the one
    // it is attached to as a creature enters
    @Test
    fun theGalleryMovedInResponseStillCopiesTheFirst() = scenario {
        alice.battlefield(hound, shifter, "Forest", "Mountain", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.hand(gallery, moorling)
        bob.battlefield(herald, ox)
        alice.casts(gallery, target = herald, paying = List(6) { if (it == 0) "Island" else "Island#$it" })
        resolve()
        alice.activates(shifter, targets = listOf(gallery, ox), paying = listOf("Mountain"))
        resolve()
        resolveStack()
        expect { hound.toughness shouldBe 3; hound.power shouldBe 1 }
        alice.casts(moorling)
        resolveStack()
        expect {
            moorling.power shouldBe 3
            moorling.subtypes shouldBe listOf(Subtype("Ox"))
            alice.life shouldBe 20
        }
    }

    // ---- Summoned to the Host (Call to Serve), Grave-Rot Skin (Ghoulflesh)

    // CR 105.3, 205.1b: the other colors and types stay; CR 704.5m: black now, the creature can't stay enchanted by "enchant nonblack creature"
    @Test
    fun theHostLeavesACreatureThatBecameBlack() = scenario {
        alice.battlefield(ox, host, "Swamp")
        alice.hand(skin)
        attach(host, ox)
        expect {
            ox.subtypes shouldBe listOf(Subtype("Ox"), Subtype("Angel"))
            ox.toughness shouldBe 5
        }
        alice.casts(skin, target = ox)
        allPass()
        expect {
            host.zone shouldBe Zone.Graveyard
            ox.colors.toSet() shouldBe setOf(Color.Black, Color.Green)
            ox.subtypes shouldBe listOf(Subtype("Ox"), Subtype("Zombie"))
            ox.power shouldBe 2
            ox.toughness shouldBe 2
            ox lacksKeyword Keyword.Flying.kind
        }
    }

    // ---- Gheist Cage (Spectral Prison)

    // CR 603.2, 115.1: an ability targeting the creature isn't a spell; any player's spell is, and the Aura is gone before it resolves
    @Test
    fun theCageOpensForASpellOnly() = scenario {
        alice.battlefield(ox, prodder, "Mountain", "Island")
        alice.hand(updraft)
        bob.battlefield(cage)
        attach(cage, ox)
        alice.activates(prodder, target = ox, paying = listOf("Mountain"))
        resolveStack()
        expect { cage.zone shouldBe Zone.Battlefield }
        alice.casts(updraft, target = ox)
        resolve()
        expect {
            cage.zone shouldBe Zone.Graveyard
            ox lacksKeyword Keyword.Flying.kind
        }
    }
}
