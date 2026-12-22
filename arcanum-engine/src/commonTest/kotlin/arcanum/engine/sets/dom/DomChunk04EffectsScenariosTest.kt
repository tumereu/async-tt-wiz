package arcanum.engine.sets.dom

import arcanum.api.CardType
import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.blb.targets
import arcanum.engine.sets.ltr.permitted
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.spm.loreChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The DOM cards of chunk 04 that give the engine something new, played: the invented names carry the oracle text of The Antiquities War,
 * Phyrexian Scriptures, Rona, Disciple of Gix, Squee, the Immortal, Haphazard Bombardment, Karn, Scion of Urza, Kwende, Pride of Femeref,
 * Jaya Ballard, Lich's Mastery, Shalai, Voice of Plenty, Healing Grace and Triumph of Gerrard.
 */
class DomChunk04EffectsScenariosTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val uprising = Cards.invent("The Relic Uprising", "{3}{U}", "Enchantment — Saga", """
        $sagaReminder
        I, II — Look at the top five cards of your library. You may reveal an artifact card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        III — Artifacts you control become artifact creatures with base power and toughness 5/5 until end of turn.
    """)
    private val scriptures = Cards.invent("Scriptures of the Machine Choir", "{2}{B}{B}", "Enchantment — Saga", """
        $sagaReminder
        I — Put a +1/+1 counter on up to one target creature. That creature becomes an artifact in addition to its other types.
        II — Destroy all nonartifact creatures.
        III — Exile all opponents' graveyards.
    """)
    private val vessa = Cards.invent("Vessa, Keeper of Relics", "{1}{U}{B}", "Legendary Creature — Human Artificer", """
        When Vessa enters, you may exile target historic card from your graveyard. (Artifacts, legendaries, and Sagas are historic.)
        You may cast spells from among cards exiled with Vessa.
        {4}, {T}: Exile the top card of your library.
    """, "2/2")
    private val grizzik = Cards.invent("Grizzik, the Undying", "{1}{R}{R}", "Legendary Creature — Goblin",
        "You may cast this card from your graveyard or from exile.", "2/1")
    private val barrage = Cards.invent("Scattershot Barrage", "{5}{R}", "Enchantment", """
        When this enchantment enters, choose four nonenchantment permanents you don't control and put an aim counter on each of them.
        At the beginning of your end step, if two or more permanents you don't control have an aim counter on them, destroy one of those permanents at random.
    """)
    private val teodor = Cards.invent("Teodor, Heir of Relics", "{4}", "Legendary Planeswalker — Karn", """
        [+1]: Reveal the top two cards of your library. An opponent chooses one of them. Put that card into your hand and exile the other with a silver counter on it.
        [−1]: Put a card you own with a silver counter on it from exile into your hand.
        [−2]: Create a 0/0 colorless Construct artifact creature token with "This token gets +1/+1 for each artifact you control."
    """, loyalty = "5")
    private val amara = Cards.invent("Amara, Pride of the Lance", "{3}{W}", "Legendary Creature — Human Knight", """
        Double strike
        Creatures you control with first strike have double strike.
    """, "2/2")
    private val seris = Cards.invent("Seris Vandar", "{2}{R}{R}{R}", "Legendary Planeswalker — Jaya", """
        [+1]: Add {R}{R}{R}. Spend this mana only to cast instant or sorcery spells.
        [+1]: Discard up to three cards, then draw that many cards.
        [−8]: You get an emblem with "You may cast instant and sorcery spells from your graveyard. If a spell cast this way would be put into your graveyard, exile it instead."
    """, loyalty = "5")
    private val mastery = Cards.invent("Mastery of the Undying Throne", "{3}{B}{B}{B}", "Legendary Enchantment", """
        Hexproof
        You can't lose the game.
        Whenever you gain life, draw that many cards.
        Whenever you lose life, for each 1 life you lost, exile a permanent you control or a card from your hand or graveyard.
        When Mastery of the Undying Throne leaves the battlefield, you lose the game.
    """)
    private val ovala = Cards.invent("Ovala, Voice of Shelter", "{3}{W}", "Legendary Creature — Angel", """
        Flying
        You, planeswalkers you control, and other creatures you control have hexproof.
        {4}{G}{G}: Put a +1/+1 counter on each creature you control.
    """, "3/4")
    private val grace = Cards.invent("Soothing Grace", "{W}", "Instant",
        "Prevent the next 3 damage that would be dealt to any target this turn by a source of your choice. You gain 3 life.")
    private val triumph = Cards.invent("Triumph of the Vanguard", "{1}{W}", "Enchantment — Saga", """
        $sagaReminder
        I, II — Put a +1/+1 counter on target creature you control with the greatest power.
        III — Target creature you control with the greatest power gains flying, first strike, and lifelink until end of turn.
    """)

    private val calf = Cards.invent("Dunewalker Calf", "{1}{G}", "Creature — Ox", "", "2/2")
    private val hauler = Cards.invent("Ridgeback Hauler", "{2}{G}", "Creature — Beast", "", "3/3")
    private val ram = Cards.invent("Craghorn Ram", "{2}{G}", "Creature — Sheep", "", "3/3")
    private val behemoth = Cards.invent("Slatehide Behemoth", "{4}{G}", "Creature — Beast", "", "5/5")
    private val torrent = Cards.invent("Searing Torrent", "{2}{R}", "Instant", "Searing Torrent deals 5 damage to any target.")
    private val lash = Cards.invent("Spark Lash", "{R}", "Instant", "Spark Lash deals 2 damage to any target.")
    private val sculpture = Cards.invent("Brazen Sculpture", "{1}", "Artifact", "")
    private val effigy = Cards.invent("Pewter Effigy", "{1}", "Artifact", "")
    private val sentinel = Cards.invent("Tin Sentinel", "{1}", "Artifact Creature — Construct", "", "1/1")
    private val flicker = Cards.invent("Flicker of Insight", "{U}", "Instant", "Draw a card.")
    private val blessing = Cards.invent("Lance Blessing", "{W}", "Instant", "Target creature gains first strike until end of turn.")
    private val sigil = Cards.invent("Warding Sigil", "{1}{W}", "Enchantment", "")
    private val tessa = Cards.invent("Tessa, Hearth Warden", "{2}{W}", "Legendary Planeswalker — Ajani", "[+1]: You gain 1 life.", loyalty = "3")
    private val p1p1 = CounterKind.PowerToughness(1, 1)
    private val aim = CounterKind.Named("aim")
    private val silver = CounterKind.Named("silver")

    private fun Scenario.chapterTargets(): Decision.Targets {
        var guard = 10
        while (pending !is Decision.Targets && guard-- > 0) resolve()
        return decision<Decision.Targets>()
    }

    // CR 205.1b: the artifacts stay artifacts and keep their subtypes; CR 613.4b: base 5/5; CR 611.2c: an artifact that comes later isn't
    // affected; CR 514.2: it ends in the cleanup step
    @Test
    fun relicUprisingMakesTheArtifactsYouControlFiveFiveCreatures() = scenario {
        alice.battlefield(sculpture, sentinel, "Island")
        alice.hand(effigy)
        loreChapter(uprising, 3)
        resolveAll()
        expect {
            (CardType.Creature in sculpture.types && CardType.Artifact in sculpture.types) shouldBe true
            sculpture.power shouldBe 5
            sculpture.toughness shouldBe 5
            sentinel.power shouldBe 5
            sentinel.subtypes.map { it.name } shouldBe listOf("Construct")
        }
        alice.casts(effigy)
        resolveAll()
        expect { (CardType.Creature in effigy.types) shouldBe false }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        expect {
            (CardType.Creature in sculpture.types) shouldBe false
            sentinel.power shouldBe 1
        }
    }

    // CR 205.1b, 611.2a: chapter I makes the creature an artifact for as long as it stays; CR 701.8a: chapter II destroys only the others
    @Test
    fun scripturesSparesTheCreatureItMadeAnArtifact() = scenario {
        alice.battlefield(calf)
        bob.battlefield(hauler)
        loreChapter(scriptures, 1)
        chapterTargets()
        targets(calf)
        resolveAll()
        expect {
            calf.counters(p1p1) shouldBe 1
            (CardType.Artifact in calf.types && CardType.Creature in calf.types) shouldBe true
        }
        advanceTo(TurnStep.PrecombatMain, turn = 5)
        resolveAll()
        expect {
            alice.battlefield has calf
            bob.graveyard has hauler
        }
    }

    // CR 607.2a: the card its enters ability exiled is cast from exile (CR 601.3)
    @Test
    fun vessaCastsTheHistoricCardItExiled() = scenario {
        alice.battlefield("Island", "Swamp", "Island", "Swamp")
        alice.hand(vessa)
        alice.graveyard(sentinel)
        alice.casts(vessa)
        playOut()
        expect { sentinel.zone shouldBe Zone.Exile }
        alice.casts(sentinel, way = permitted(sentinel))
        resolveAll()
        expect { alice.battlefield has sentinel }
    }

    // CR 601.3, 305.1: casting spells isn't playing lands: a land it exiled stays in exile
    @Test
    fun vessaExilesTheTopCardButPlaysNoLandFromAmongThem() = scenario {
        alice.battlefield(vessa, "Island", "Swamp", "Island", "Swamp")
        alice.library("Forest", "Island")
        alice.activates(vessa)
        resolveAll()
        expect { "Forest".zone shouldBe Zone.Exile }
        assertFailsWith<IllegalArgumentException> { alice.plays("Forest") }
    }

    // CR 601.3: one ability, a permission in each of the two zones
    @Test
    fun grizzikIsCastFromTheGraveyardAndThenFromExile() = scenario {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.graveyard(grizzik)
        alice.casts(grizzik, way = permitted(grizzik))
        resolveAll()
        expect { alice.battlefield has grizzik }
        move(grizzik, Zone.Exile)
        alice.casts(grizzik, way = permitted(grizzik))
        resolveAll()
        expect { alice.battlefield has grizzik }
    }

    // CR 608.2d: four of the opponents' nonenchantment permanents chosen as it resolves; CR 603.4: two or more aimed ones at the end step; one of
    // them destroyed at random
    @Test
    fun scattershotBarrageAimsAtFourAndDestroysOneAtRandom() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(barrage)
        bob.battlefield(calf, sigil, "Forest")
        carol.battlefield(hauler, "Plains", "Swamp")
        alice.casts(barrage)
        resolveAll()
        alice.chooses(calf, "Forest", hauler, "Plains")
        resolveAll()
        expect {
            calf.counters(aim) shouldBe 1
            "Plains".counters(aim) shouldBe 1
            "Swamp".counters(aim) shouldBe 0
            sigil.counters(aim) shouldBe 0
        }
        random({ _ -> Answer.RandomObjects(listOf(card(hauler))) })
        advanceTo(TurnStep.End)
        resolveAll()
        expect {
            carol.graveyard has hauler
            bob.battlefield has calf
        }
    }

    // CR 603.4: with one aimed permanent the end step ability doesn't trigger; CR 609.3: the one there is takes the counter
    @Test
    fun scattershotBarrageNeedsTwoAimedPermanents() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(barrage)
        bob.battlefield(calf)
        alice.casts(barrage)
        resolveAll()
        expect { calf.counters(aim) shouldBe 1 }
        advanceTo(TurnStep.End)
        resolveAll()
        expect { bob.battlefield has calf }
    }

    // CR 608.2d: Alice picks which opponent chooses, Carol picks the card for Alice's hand; CR 122.1: the other is exiled with a silver counter, and
    // the -1 later puts it into her hand
    @Test
    fun teodorsOpponentPicksTheCardForTheHandAndTheOtherWaitsInExile() = scenario(players = 3) {
        alice.battlefield(teodor, counters = listOf(CounterKind.Loyalty to 5))
        alice.library(calf, hauler, "Island", "Island")
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        alice.activates(teodor, ability = 0)
        resolveAll()
        val who = decision<Decision.ChoosePlayer>()
        assertEquals(setOf(bob.id, carol.id), who.options.toSet())
        answer(Answer.Player(carol.id))
        assertEquals(carol.id, decision<Decision.ChooseObjects>().player)
        carol.chooses(calf)
        resolveAll()
        expect {
            alice.hand has calf
            hauler.zone shouldBe Zone.Exile
            hauler.counters(silver) shouldBe 1
            teodor.counters(CounterKind.Loyalty) shouldBe 6
        }
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        alice.activates(teodor, ability = 1)
        resolveAll()
        expect {
            alice.hand has hauler
            teodor.counters(CounterKind.Loyalty) shouldBe 5
        }
    }

    // CR 613.8a: Amara's effect depends on the one that gives first strike, so it applies after it whatever their timestamps; CR 702.4a
    @Test
    fun amaraGivesDoubleStrikeToACreatureThatGainsFirstStrikeLater() = scenario {
        alice.battlefield(amara, calf, "Plains")
        alice.hand(blessing)
        expect { calf lacksKeyword Keyword.DoubleStrike.kind }
        alice.casts(blessing, target = calf)
        resolveAll()
        expect {
            calf hasKeyword Keyword.FirstStrike.kind
            calf hasKeyword Keyword.DoubleStrike.kind
        }
    }

    // CR 114.2, 601.3: the emblem lets an instant be cast from the graveyard; CR 614.1a: it is exiled instead of going back there
    @Test
    fun serisEmblemCastsAnInstantFromTheGraveyardAndExilesIt() = scenario {
        alice.battlefield(seris, counters = listOf(CounterKind.Loyalty to 8))
        alice.battlefield("Island")
        alice.graveyard(flicker)
        alice.library("Island", "Island")
        alice.activates(seris, ability = 2)
        resolveAll()
        alice.casts(flicker, way = permitted(flicker))
        resolveAll()
        expect {
            alice.exile has flicker
            alice.hand.size shouldBe 1
        }
    }

    // CR 104.3b: no loss at 0 life; CR 119.3, 608.2d: two objects exiled for the 2 life lost, chosen as it resolves among permanents, hand and graveyard
    @Test
    fun masteryExilesOneObjectForEachLifeLostAndItsControllerStaysInTheGame() = scenario(players = 3) {
        alice.life = 2
        alice.battlefield(mastery, calf, "Swamp")
        alice.hand(hauler)
        alice.graveyard(sculpture)
        bob.battlefield("Mountain")
        bob.hand(lash)
        turn(number = 2, active = bob)
        bob.casts(lash, target = "alice")
        resolveAll()
        alice.chooses(hauler, sculpture)
        resolveAll()
        expect {
            alice.life shouldBe 0
            state.player(alice.id).lost shouldBe false
            hauler.zone shouldBe Zone.Exile
            sculpture.zone shouldBe Zone.Exile
            alice.battlefield has calf
            alice.battlefield has mastery
        }
    }

    // CR 609.3: the only object there is exiled, Mastery itself; CR 603.6c, 104.3e: it leaves and its controller loses, the others play on;
    // CR 800.4a: her cards leave the game with her
    @Test
    fun masteryExilingItselfLosesTheGame() = scenario(players = 3) {
        alice.battlefield(mastery)
        bob.battlefield("Mountain")
        bob.hand(lash)
        turn(number = 2, active = bob)
        bob.casts(lash, target = "alice")
        resolveAll()
        resolveAll()
        expect {
            state.player(alice.id).lost shouldBe true
            mastery.zone shouldBe Zone.Outside
            state.player(bob.id).lost shouldBe false
            state.player(carol.id).lost shouldBe false
        }
    }

    // CR 702.11c: an opponent can't target Alice; CR 702.11b: nor her planeswalker or her other creature; Ovala itself and Carol's creature can be
    @Test
    fun ovalaGivesHexproofToItsControllerPlaneswalkersAndOtherCreatures() = scenario(players = 3) {
        alice.battlefield(ovala, calf)
        alice.battlefield(tessa, counters = listOf(CounterKind.Loyalty to 3))
        carol.battlefield(hauler)
        bob.battlefield("Mountain")
        bob.hand(lash)
        turn(number = 2, active = bob)
        bob.casts(lash)
        val options = decision<Decision.Targets>().options
        assertTrue(target(ovala) in options && target(hauler) in options && target("carol") in options)
        assertFalse(target(calf) in options || target(tessa) in options || target("alice") in options)
    }

    // CR 609.7a: the source chosen as it resolves (Bob's spell on the Stack); CR 615.7: 3 of its 5 damage prevented
    @Test
    fun soothingGracePreventsThreeOfTheChosenSourcesDamage() = scenario {
        alice.battlefield("Plains", hauler)
        alice.hand(grace)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.hand(torrent)
        turn(number = 2, active = bob)
        bob.casts(torrent, target = hauler)
        bob.passes()
        alice.casts(grace, target = hauler)
        allPass()
        alice.chooses(torrent)
        resolveAll()
        expect {
            alice.life shouldBe 23
            alice.battlefield has hauler
            hauler.view.obj?.damage shouldBe 2
        }
    }

    // CR 115.1, 608.2b: only a creature with the greatest power among Alice's creatures, either of the tied ones, not Bob's bigger one
    @Test
    fun triumphTargetsOnlyTheGreatestPowerAmongYourCreatures() = scenario {
        alice.battlefield(calf, hauler, ram)
        bob.battlefield(behemoth)
        loreChapter(triumph, 1)
        assertEquals(setOf(target(hauler), target(ram)), chapterTargets().options.toSet())
        targets(ram)
        resolveAll()
        expect { ram.counters(p1p1) shouldBe 1 }
    }
}
