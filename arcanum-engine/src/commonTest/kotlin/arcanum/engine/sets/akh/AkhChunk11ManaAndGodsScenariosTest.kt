package arcanum.engine.sets.akh

import arcanum.api.Color
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Subtype
import arcanum.api.TurnStep
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.change.Changes
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** AKH chunk 11, played: milling, mana, additional costs and creatures that can't attack or block. */
class AkhChunk11ManaAndGodsScenariosTest {
    private val brick = CounterKind.Named("brick")
    private val m1m1 = CounterKind.PowerToughness(-1, -1)
    private val p1p1 = CounterKind.PowerToughness(1, 1)

    private val kit = Cards.invent("Shroudwright's Kit", "{2}", "Artifact", """
        Activated abilities of creature cards in your graveyard cost {1} less to activate.
        Tap an untapped Zombie you control: Target player mills a card.
    """)
    private val regent = Cards.invent("Morvane, Dread Regent", "{3}{B}{B}", "Legendary Planeswalker — Liliana", """
        [+1]: Create a 2/2 black Zombie creature token. Mill two cards.
        [−3]: Return target creature card from your graveyard to the battlefield. That creature is a black Zombie in addition to its other colors and types.
        [−7]: Destroy all non-Zombie creatures.
    """, loyalty = "5")
    private val rebuff = Cards.invent("Dune Rebuff", "{1}{U}", "Instant",
        "Return target nonland permanent to its owner's hand. Each player mills two cards.")
    private val cascades = Cards.invent("Tumbling Cascades", null, "Land", """
        Indestructible
        {T}: Add {C}.
        {5}, {T}: Add five mana in any combination of colors.
    """)
    private val tomb = Cards.invent("Tomb of the Forsworn", null, "Land — Desert", """
        {T}: Add {C}.
        {3}, {T}, Sacrifice this land: Create a 2/2 black Zombie creature token. Activate only as a sorcery.
    """)
    private val sands = Cards.invent("Clutching Sands", null, "Land — Desert", """
        {T}: Add {C}.
        {1}, {T}, Sacrifice this land: Put a -1/-1 counter on target creature. Activate only as a sorcery.
    """)
    private val cliffs = Cards.invent("Ochre Cliffs", null, "Land — Desert", """
        {T}: Add {C}.
        {1}, {T}: Add one mana of any color.
    """)
    private val ziggurat = Cards.invent("Ziggurat of the Many", "{1}", "Artifact", """
        {2}, {T}: Add one mana of any color. Put a brick counter on this artifact.
        {T}: Add three mana of any one color. Activate only if there are three or more brick counters on this artifact.
    """)
    private val toss = Cards.invent("Toss Aside", "{1}{R}", "Instant", """
        As an additional cost to cast this spell, sacrifice a creature.
        Toss Aside deals damage equal to the sacrificed creature's power to any target.
    """)
    private val torment = Cards.invent("Whispered Torment", "{1}{R}", "Sorcery", """
        As an additional cost to cast this spell, discard a card.
        Draw two cards.
    """)
    private val sekhara = Cards.invent("Sekhara the Ardent", "{3}{R}", "Legendary Creature — God", """
        Indestructible, haste
        Sekhara can't attack or block unless you have one or fewer cards in hand.
        {2}{R}, Discard a card: Sekhara deals 2 damage to each opponent.
    """, "5/4")
    private val ibisar = Cards.invent("Ibisar the Thoughtful", "{2}{U}", "Legendary Creature — God", """
        Flying, indestructible
        Ibisar can't attack or block unless you have seven or more cards in hand.
        {3}{U}: Draw a card, then you may return a land you control to its owner's hand.
    """, "5/5")
    private val bastara = Cards.invent("Bastara the Loyal", "{3}{W}", "Legendary Creature — God", """
        Double strike, indestructible
        Bastara can't attack or block unless you control at least three other creatures.
        {3}{W}: Create a 1/1 white Warrior creature token with vigilance.
    """, "3/6")
    private val kobraxis = Cards.invent("Kobraxis the Unyielding", "{2}{G}", "Legendary Creature — God", """
        Deathtouch, indestructible
        Kobraxis can't attack or block unless you control another creature with power 4 or greater.
        {2}{G}: Another target creature gets +2/+0 and gains trample until end of turn.
    """, "5/5")
    private val confluence = Cards.invent("Wurmsand Confluence", "{6}{G}{G}", "Enchantment", """
        Creatures with flying can't attack you or planeswalkers you control.
        At the beginning of your end step, create a 5/5 green Wurm creature token.
    """)

    private val ox = Cards.invent("Akh11 Ox", "{1}{W}", "Creature — Ox", "", "2/2")
    private val yak = Cards.invent("Akh11 Yak", "{1}{W}", "Creature — Ox", "", "2/2")
    private val ibis = Cards.invent("Akh11 Ibis", "{W}", "Creature — Bird", "Flying", "1/1")
    private val ghoul = Cards.invent("Akh11 Ghoul", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val wornGhoul = Cards.invent("Akh11 Worn Ghoul", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val farGhoul = Cards.invent("Akh11 Far Ghoul", "{1}{B}", "Creature — Zombie", "", "2/2")
    private val mummy = Cards.invent("Akh11 Mummy", "{1}{W}", "Creature — Human", "Embalm {2}{W}", "2/1")
    private val wader = Cards.invent("Akh11 Wader", "{4}{U}", "Creature — Crab", "Cycling {2}", "3/3")
    private val prism = Cards.invent("Akh11 Prism", "{W}{U}{B}{R}{G}", "Sorcery", "You gain 5 life.")
    private val quake = Cards.invent("Akh11 Quake", "{R}", "Sorcery", "Destroy target land.")
    private val walker = Cards.invent("Akh11 Walker", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "3")

    // ---- Milling

    // CR 601.2f, 602.2b, 702.128a: embalm of a creature card in Alice's graveyard costs {1}{W} instead of {2}{W}
    @Test
    fun kitMakesEmbalmCheaper() = scenario {
        alice.battlefield(kit, "Plains", "Plains", "Plains")
        alice.graveyard(mummy)
        alice.activates(mummy)
        resolveAll()
        expect {
            alice.exile has mummy
            List(3) { card("Plains", it).tapped }.count { it } shouldBe 2
        }
    }

    // CR 113.6, 702.29a: a creature card in hand isn't one in the graveyard: its cycling still costs {2}
    @Test
    fun kitLeavesCyclingFromTheHandAlone() = scenario {
        alice.battlefield(kit, "Plains", "Plains", "Plains")
        alice.hand(wader)
        alice.library("Island")
        alice.activates(wader)
        resolveAll()
        expect {
            alice.hand has "Island"
            List(3) { card("Plains", it).tapped }.count { it } shouldBe 2
        }
    }

    // CR 118.3, 302.6: a Zombie that just came under Alice's control may be tapped for this cost (no {T} of its own); a tapped Zombie, Bob's
    // Zombie and an Ox can't, so there is no second activation
    @Test
    fun kitTapsOnlyAnUntappedZombieYouControl() = scenario {
        alice.battlefield(kit, ox)
        alice.battlefield(ghoul, sick = true)
        alice.battlefield(wornGhoul, tapped = true)
        bob.battlefield(farGhoul)
        bob.library("Island", "Island")
        alice.activates(kit, target = "bob")
        resolveAll()
        expect {
            ghoul.tapped shouldBe true
            bob.graveyard.size shouldBe 1
        }
        assertFailsWith<IllegalArgumentException> { alice.activates(kit, target = "bob") }
    }

    // CR 606.4, 111.4, 701.17a: a Zombie token and two cards milled
    @Test
    fun regentMakesAZombieAndMills() = scenario {
        alice.battlefield(regent, counters = listOf(CounterKind.Loyalty to 5))
        alice.library("Swamp", "Swamp", "Swamp")
        alice.activates(regent, ability = 0)
        resolveAll()
        expect {
            regent.counters(CounterKind.Loyalty) shouldBe 6
            "Zombie Token".power shouldBe 2
            "Zombie Token".colors shouldBe listOf(Color.Black)
            alice.graveyard.size shouldBe 2
            alice.library.size shouldBe 1
        }
    }

    // CR 105.3, 205.1b: the returned white Bird is a white and black Bird Zombie (audit: added, not replaced)
    @Test
    fun regentReturnsABirdThatIsAlsoABlackZombie() = scenario {
        alice.battlefield(regent, counters = listOf(CounterKind.Loyalty to 5))
        alice.graveyard(ibis, ox)
        alice.activates(regent, ability = 1, target = ibis)
        resolveAll()
        expect {
            alice.battlefield has ibis
            ibis.colors.toSet() shouldBe setOf(Color.White, Color.Black)
            ibis.subtypes.toSet() shouldBe setOf(Subtype("Bird"), Subtype("Zombie"))
            ibis hasKeyword Keyword.Flying.kind
            regent.counters(CounterKind.Loyalty) shouldBe 2
        }
    }

    // CR 701.8a: every creature that isn't a Zombie, whoever controls it (3 players)
    @Test
    fun regentSparesOnlyZombies() = scenario(players = 3) {
        alice.battlefield(regent, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield(ghoul, ox)
        bob.battlefield(farGhoul, yak)
        carol.battlefield(ibis)
        alice.activates(regent, ability = 2)
        resolveAll()
        expect {
            alice.battlefield has ghoul
            alice.graveyard has ox
            bob.battlefield has farGhoul
            bob.graveyard has yak
            carol.graveyard has ibis
        }
    }

    // CR 400.3, 701.17a: the permanent goes to its owner's hand and each player mills two, Alice included (3 players)
    @Test
    fun rebuffMillsEveryPlayer() = scenario(players = 3) {
        alice.battlefield("Island", "Island")
        bob.battlefield(ox)
        alice.hand(rebuff)
        alice.library("Swamp", "Swamp", "Swamp")
        bob.library("Swamp", "Swamp", "Swamp")
        carol.library("Swamp", "Swamp", "Swamp")
        alice.casts(rebuff, target = ox)
        resolveAll()
        expect {
            bob.hand has ox
            alice.graveyard.names.count { it == "Swamp" } shouldBe 2
            bob.graveyard.size shouldBe 2
            carol.graveyard.size shouldBe 2
        }
    }

    // ---- Mana

    // CR 106.1a, 605.3b: each of the five mana takes its own color
    @Test
    fun cascadesMakeFiveManaOfChosenColors() = scenario {
        alice.battlefield(cascades, "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.activates(cascades, ability = 1)
        listOf(Color.Red, Color.Red, Color.Blue, Color.Green, Color.Black).forEach {
            decision<Decision.ChooseColor>()
            answer(Answer.ColorChoice(it))
        }
        // the colors are chosen before {5} is paid (the five Plains)
        answer(Answer.ManaPayment(decision<Decision.ManaPayment>().suggestion))
        expect { List(5) { card("Plains", it).tapped }.all { it } shouldBe true }
        assertEquals(mapOf<Color?, Int>(Color.Red to 2, Color.Blue to 1, Color.Green to 1, Color.Black to 1),
            alice.pool.groupingBy { it.color }.eachCount())
        assertTrue(state.stack.isEmpty())
    }

    // CR 601.2g: five Plains and the Cascades pay {W}{U}{B}{R}{G}
    @Test
    fun cascadesPayForAFiveColorSpell() = scenario {
        alice.battlefield(cascades, "Plains", "Plains", "Plains", "Plains", "Plains")
        alice.hand(prism)
        assertTrue(Engine.options(state, alice.id).any { it is Input.Cast && it.card == card(prism) })
        alice.casts(prism)
        resolveAll()
        expect {
            alice.life shouldBe 25
            cascades.tapped shouldBe true
        }
    }

    // CR 702.12b
    @Test
    fun cascadesCantBeDestroyed() = scenario {
        alice.battlefield("Mountain")
        bob.battlefield(cascades)
        alice.hand(quake)
        alice.casts(quake, target = cascades)
        resolveAll()
        expect {
            bob.battlefield has cascades
            alice.graveyard has quake
        }
    }

    // CR 602.2b, 701.21a
    @Test
    fun tombBecomesAZombie() = scenario {
        alice.battlefield(tomb, "Swamp", "Swamp", "Swamp")
        alice.activates(tomb, ability = 1)
        resolveAll()
        expect {
            alice.graveyard has tomb
            "Zombie Token".power shouldBe 2
        }
    }

    // CR 118.3, 602.2b: tapped for {C}, the land can't be tapped again for its other ability
    @Test
    fun tombTappedForManaMakesNoZombie() = scenario {
        alice.battlefield(tomb, "Swamp", "Swamp", "Swamp")
        alice.activates(tomb, ability = 0)
        expect { tomb.tapped shouldBe true }
        assertFailsWith<IllegalArgumentException> { alice.activates(tomb, ability = 1) }
    }

    // CR 602.5d: not in Alice's upkeep
    @Test
    fun tombOnlyAsASorcery() = scenario {
        alice.battlefield(tomb, "Swamp", "Swamp", "Swamp")
        turn(step = TurnStep.Upkeep)
        assertFailsWith<IllegalArgumentException> { alice.activates(tomb, ability = 1) }
    }

    // CR 122.1a, 613.4c
    @Test
    fun sandsShrinkACreature() = scenario {
        alice.battlefield(sands, "Swamp")
        bob.battlefield(ox)
        alice.activates(sands, ability = 1, target = ox)
        resolveAll()
        expect {
            alice.graveyard has sands
            ox.counters(m1m1) shouldBe 1
            ox.power shouldBe 1
            ox.toughness shouldBe 1
        }
    }

    // CR 605.3b: {1} from a Plains and the land's own {T} make one blue mana at once
    @Test
    fun cliffsTurnWhiteManaBlue() = scenario {
        alice.battlefield(cliffs, "Plains")
        alice.activates(cliffs, ability = 1, color = Color.Blue)
        assertEquals(listOf<Color?>(Color.Blue), alice.pool.map { it.color })
        expect {
            cliffs.tapped shouldBe true
            "Plains".tapped shouldBe true
        }
    }

    // CR 605.3b: the counter is put as the mana ability resolves, without the Stack; CR 602.5b: with the third brick the second ability opens;
    // CR 106.1a: its three mana are all of the one color chosen (audit)
    @Test
    fun zigguratGathersBricksForThreeMana() = scenario {
        alice.battlefield(ziggurat, counters = listOf(brick to 2))
        alice.battlefield("Plains", "Plains")
        alice.activates(ziggurat, ability = 0, color = Color.Red)
        assertTrue(state.stack.isEmpty())
        assertEquals(listOf<Color?>(Color.Red), alice.pool.map { it.color })
        expect { ziggurat.counters(brick) shouldBe 3 }
        change(Changes.tap(state, card(ziggurat), tapped = false)!!)
        alice.activates(ziggurat, ability = 1, color = Color.Green)
        assertEquals(listOf<Color?>(Color.Red, Color.Green, Color.Green, Color.Green), alice.pool.map { it.color })
    }

    // CR 602.5b
    @Test
    fun zigguratWithTwoBricksMakesNoThreeMana() = scenario {
        alice.battlefield(ziggurat, counters = listOf(brick to 2))
        assertFailsWith<IllegalArgumentException> { alice.activates(ziggurat, ability = 1, color = Color.Green) }
    }

    // ---- Additional costs

    // CR 601.2h, 608.2h: the Ox is sacrificed as the spell is cast; its power as it last existed, counters included
    @Test
    fun tossDealsTheSacrificedCreaturesPower() = scenario {
        alice.battlefield("Mountain", "Mountain", yak)
        alice.battlefield(ox, counters = listOf(p1p1 to 2))
        alice.hand(toss)
        alice.casts(toss, target = "bob", choosing = listOf(ox))
        expect {
            alice.graveyard has ox
            stack has toss
            bob.life shouldBe 20
        }
        resolveAll()
        expect {
            bob.life shouldBe 16
            alice.battlefield has yak
        }
    }

    // CR 601.2h: with no creature to sacrifice the spell can't be cast
    @Test
    fun tossNeedsACreature() = scenario {
        alice.battlefield("Mountain", "Mountain")
        bob.battlefield(ox)
        alice.hand(toss)
        assertFalse(Engine.options(state, alice.id).any { it is Input.Cast && it.card == card(toss) })
        assertFailsWith<IllegalArgumentException> { alice.casts(toss, target = "bob") }
    }

    // CR 601.2h, 701.9a: the chosen card is discarded as the spell is cast, before the two draws
    @Test
    fun tormentDiscardsThenDraws() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(torment, ox, yak)
        alice.library("Island", "Swamp", "Forest")
        alice.casts(torment, choosing = listOf(yak))
        expect {
            alice.graveyard has yak
            alice.hand.names shouldBe listOf(ox)
        }
        resolveAll()
        expect {
            alice.hand has "Island"
            alice.hand has "Swamp"
            alice.hand.size shouldBe 3
        }
    }

    // CR 601.2a, 601.2h: the spell itself is on the Stack, so it isn't a card to discard
    @Test
    fun tormentAloneCantBeCast() = scenario {
        alice.battlefield("Mountain", "Mountain")
        alice.hand(torment)
        assertFalse(Engine.options(state, alice.id).any { it is Input.Cast && it.card == card(torment) })
        assertFailsWith<IllegalArgumentException> { alice.casts(torment) }
    }

    // ---- Creatures that can't attack or block

    // CR 102.2, 120.3a: each opponent, not Alice (3 players); CR 508.1c: with the discard one card is left, so Sekhara attacks
    @Test
    fun sekharaBurnsEachOpponentAndThenAttacks() = scenario(players = 3) {
        alice.battlefield(sekhara, "Mountain", "Mountain", "Mountain")
        alice.hand(ox, yak)
        alice.activates(sekhara, choosing = listOf(yak))
        resolveAll()
        expect {
            alice.graveyard has yak
            alice.life shouldBe 20
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(sekhara, defender = "carol")
        advanceTo(TurnStep.CombatDamage)
        expect { carol.life shouldBe 13 }
    }

    // CR 508.1c: two cards in hand
    @Test
    fun sekharaWithTwoCardsInHandCantAttack() = scenario {
        alice.battlefield(sekhara, ghoul)
        alice.hand(ox, yak)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(sekhara, ghoul) }
    }

    // CR 509.1b: her controller's hand counts, Bob's two cards, not Alice's empty one
    @Test
    fun sekharaWithTwoCardsInHandCantBlock() = scenario {
        alice.battlefield(ox)
        bob.battlefield(sekhara, ghoul)
        bob.hand(yak, yak)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ox)
        advanceTo(TurnStep.DeclareBlockers)
        assertFailsWith<IllegalArgumentException> { bob.blocks(sekhara to ox) }
        bob.blocks(ghoul to ox)
    }

    // CR 608.2c, 608.2d: the draw makes six cards, the returned land the seventh, so Ibisar can attack
    @Test
    fun ibisarFillsTheHandAndAttacks() = scenario {
        alice.battlefield(ibisar, "Island", "Island", "Island", "Island")
        alice.hand(ox, ox, ox, ox, ox)
        alice.library("Swamp")
        alice.activates(ibisar)
        resolveAll()
        val choice = decision<Decision.ChooseObjects>()
        assertEquals(0, choice.min)
        assertEquals(4, choice.options.size)
        expect { alice.hand has "Swamp" }
        alice.chooses("Island")
        resolveAll()
        expect {
            alice.hand has "Island"
            alice.hand.size shouldBe 7
            alice.battlefield.names.count { it == "Island" } shouldBe 3
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(ibisar)
        advanceTo(TurnStep.CombatDamage)
        expect { bob.life shouldBe 15 }
    }

    // CR 508.1c: the land stays when Alice chooses none: six cards aren't enough
    @Test
    fun ibisarWithSixCardsCantAttack() = scenario {
        alice.battlefield(ibisar, ghoul, "Island", "Island", "Island", "Island")
        alice.hand(ox, ox, ox, ox, ox)
        alice.library("Swamp")
        alice.activates(ibisar)
        resolveAll()
        alice.chooses()
        resolveAll()
        expect {
            alice.hand.size shouldBe 6
            alice.battlefield.names.count { it == "Island" } shouldBe 4
        }
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(ibisar) }
    }

    // CR 508.1c, 702.4b: the Warrior token is the third other creature; double strike deals 3 twice
    @Test
    fun bastaraAttacksWithThreeFriends() = scenario {
        alice.battlefield(bastara, ox, yak, "Plains", "Plains", "Plains", "Plains")
        alice.activates(bastara)
        resolveAll()
        expect { "Warrior Token" hasKeyword Keyword.Vigilance.kind }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(bastara)
        advanceTo(TurnStep.EndOfCombat)
        expect { bob.life shouldBe 14 }
    }

    // CR 508.1c: two others; Bob's creatures and Bastara itself don't count
    @Test
    fun bastaraWithTwoFriendsCantAttack() = scenario {
        alice.battlefield(bastara, ox, yak)
        bob.battlefield(ghoul, farGhoul)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(bastara, ox) }
    }

    // CR 115.1: "another target creature" is never Kobraxis; CR 508.1c: the Ox with power 4 lets Kobraxis attack; CR 702.19b: it tramples
    @Test
    fun kobraxisPumpsAFriendAndAttacks() = scenario {
        alice.battlefield(kobraxis, ox, "Forest", "Forest", "Forest")
        bob.battlefield(ibis)
        alice.activates(kobraxis)
        val offered = decision<Decision.Targets>().options
        assertEquals(setOf(target(ox), target(ibis)), offered.toSet())
        answer(Answer.Targets(listOf(target(ox))))
        (pending as? Decision.ManaPayment)?.let { answer(Answer.ManaPayment(it.suggestion)) }
        resolveAll()
        expect {
            ox.power shouldBe 4
            ox hasKeyword Keyword.Trample.kind
        }
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(kobraxis, ox)
        advanceTo(TurnStep.DeclareBlockers)
        bob.blocks(ibis to ox)
        allPass()
        if (pending is Decision.Divide) divideAsSuggested()
        expect { bob.life shouldBe 12 }
    }

    // CR 508.1c: its own power 5 doesn't count, nor does Bob's 4-power creature
    @Test
    fun kobraxisWithoutAStrongFriendCantAttack() = scenario {
        alice.battlefield(kobraxis, ox)
        bob.battlefield(yak, counters = listOf(p1p1 to 2))
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { alice.attacks(kobraxis, ox) }
    }

    // CR 508.1c: Bob's flyer can attack neither Alice nor her planeswalker, but Carol; a creature without flying can attack Alice (3 players)
    @Test
    fun confluenceKeepsFlyersAwayFromItsController() = scenario(players = 3) {
        alice.battlefield(confluence)
        alice.battlefield(walker, counters = listOf(CounterKind.Loyalty to 3))
        bob.battlefield(ibis, ox)
        turn(number = 2, active = bob)
        advanceTo(TurnStep.DeclareAttackers)
        assertFailsWith<IllegalArgumentException> { bob.attacks(ibis, defender = "alice") }
        assertFailsWith<IllegalArgumentException> { bob.attacks(ibis, defender = walker) }
        perform(Input.DeclareAttackers(bob.id, listOf(
            arcanum.engine.input.Attack(card(ibis), target("carol")), arcanum.engine.input.Attack(card(ox), target("alice")))))
        advanceTo(TurnStep.CombatDamage)
        expect {
            carol.life shouldBe 19
            alice.life shouldBe 18
        }
    }

    // CR 513.1, 603.3: a Wurm in Alice's end step, none in Bob's
    @Test
    fun confluenceMakesAWurmInItsControllersEndStep() = scenario {
        alice.battlefield(confluence)
        alice.library("Forest", "Forest")
        bob.library("Forest", "Forest")
        advanceTo(TurnStep.End)
        resolveAll()
        expect { "Wurm Token".power shouldBe 5 }
        advanceTo(TurnStep.End, turn = 2)
        resolveAll()
        expect { alice.battlefield.names.count { it == "Wurm Token" } shouldBe 1 }
    }
}
