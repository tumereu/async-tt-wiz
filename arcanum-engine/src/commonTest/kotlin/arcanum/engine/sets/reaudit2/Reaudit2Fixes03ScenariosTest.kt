package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.TurnStep
import arcanum.api.Zone
import arcanum.engine.Engine
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Answer
import arcanum.engine.decision.Decision
import arcanum.engine.input.Input
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.resolveAll
import arcanum.engine.sets.ltr.unblocked
import arcanum.engine.view.AbilityOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Re-audit fixes, lane 2 batch 03 (push 2026-12-22), played: supported cards a re-audit flagged, each checked against its oracle text and
 * the Comprehensive Rules. A misread's scenario fails before its fix; a false alarm's shows the engine right. The cards are invented, with
 * the real cards' oracle text.
 */
class Reaudit2Fixes03ScenariosTest {
    private val p1p1: CounterKind = CounterKind.PowerToughness(1, 1)
    private val plan: CounterKind = CounterKind.Named("plan")

    private val spark = Cards.invent("Quick Spark R03", "{R}", "Instant", "Quick Spark R03 deals 1 damage to any target.")
    private val bear = Cards.invent("Bear Cub R03", "{1}{G}", "Creature — Bear", "", "2/2")
    private val relic = Cards.invent("Hollow Relic R03", "{C}", "Artifact", "")
    private val emberLick = Cards.invent("Ember Lick R03", "{2}{R}", "Sorcery", "Ember Lick R03 deals 2 damage to each opponent.")

    // ---- Arboria (false alarm)

    private val accord = Cards.invent("Canopy Accord R03", "{2}{G}{G}", "World Enchantment",
        "Creatures can't attack a player unless that player cast a spell or put a nontoken permanent onto the battlefield during their last turn.")
    private val elk = Cards.invent("Glade Elk R03", "{G}", "Creature — Elk", "", "2/2")
    private val lynx = Cards.invent("Ambush Lynx R03", "{G}", "Creature — Cat", "Flash", "1/1")

    // Arboria: "unless that player cast a spell or put a nontoken permanent onto the battlefield during their last turn" asks what that player
    // did (CR 508.1c, 800.4i): carol's instant and flashed-in creature during bob's turn don't let creatures attack bob (a spell is cast by
    // its caster, CR 601.2; a permanent is put onto the battlefield by the player it enters under the control of, CR 110.2); carol's spell
    // during her own turn lets them attack her
    @Test
    fun anotherPlayersSpellAndPermanentDuringTheirTurnDontCount() = scenario(players = 3) {
        alice.battlefield(accord, elk)
        carol.battlefield("Mountain", "Forest")
        carol.hand(spark, lynx, spark)
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        advanceTo(TurnStep.PrecombatMain, turn = 2)
        bob.passes()
        carol.casts(spark, target = "alice")
        resolveAll()
        bob.passes()
        carol.casts(lynx)
        resolveAll()
        expect {
            alice.life shouldBe 19
            carol.battlefield has lynx
        }
        advanceTo(TurnStep.PrecombatMain, turn = 3)
        carol.casts(spark, target = "alice")
        resolveAll()
        advanceTo(TurnStep.DeclareAttackers, turn = 4)
        assertFails { alice.attacks(elk, defender = "bob") }
        alice.attacks(elk, defender = "carol")
    }

    // ---- Atlantis Attacks, Depth Defiler (false alarms)

    private val torrent = Cards.invent("Tidal Assault R03", "{5}{U}{U}", "Sorcery", """
        Teamwork 4 (As an additional cost to cast this spell, you may tap any number of creatures you control with total power 4 or more.)
        Choose one. If this spell was cast using teamwork, choose both instead.
        • Target player creates a 6/5 blue Leviathan creature token with hexproof.
        • Return one or two target nonland permanents to their owners' hands.
    """)
    private val colossus = Cards.invent("Brine Colossus R03", "{3}{U}", "Creature — Giant", "", "4/4")
    private val defiler = Cards.invent("Abyss Defiler R03", "{3}{U}{U}", "Creature — Eldrazi", """
        Devoid (This card has no color.)
        Kicker {C} (You may pay an additional {C} as you cast this spell.)
        When you cast this spell, choose one. If it was kicked, choose both instead.
        • Return target creature to its owner's hand.
        • Target player draws two cards, then discards a card.
    """, "3/5")
    private val flats = Cards.invent("Barren Flats R03", null, "Land", "{T}: Add {C}.")

    // Atlantis Attacks: "If this spell was cast using teamwork, choose both instead": cast using teamwork, both modes are chosen, not one or
    // two (CR 700.2a, 702.194b); without teamwork, one
    @Test
    fun teamworkChoosesBothModes() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island", colossus)
        alice.hand(torrent)
        bob.battlefield(bear)
        alice.casts(torrent, kicked = 1, choosing = listOf(colossus))
        val modes = decision<Decision.Modes>()
        assertEquals(2 to 2, modes.min to modes.max)
        assertFails { answer(Answer.Modes(listOf(1))) }
    }

    @Test
    fun withoutTeamworkOneMode() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", "Island", "Island", colossus)
        alice.hand(torrent)
        alice.casts(torrent, kicked = 0)
        val modes = decision<Decision.Modes>()
        assertEquals(1 to 1, modes.min to modes.max)
    }

    // Depth Defiler: "If it was kicked, choose both instead": the kicked spell's cast trigger takes both modes as it is put on the Stack, with
    // nothing to choose (CR 700.2b): the creature returns and the player draws two and discards one; unkicked, one mode is chosen
    @Test
    fun kickedCastTriggerChoosesBothModes() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", flats)
        alice.hand(defiler)
        alice.library("Island", "Island")
        bob.battlefield(bear)
        alice.casts(defiler, kicked = 1)
        assertTrue(pending !is Decision.Modes, "Both modes, not a choice: $pending")
        playOut(bear, "alice", "Island")
        expect {
            bob.hand has bear
            alice.graveyard has "Island"
            alice.battlefield has defiler
        }
    }

    @Test
    fun unkickedCastTriggerChoosesOneMode() = scenario(players = 3) {
        alice.battlefield("Island", "Island", "Island", "Island", "Island", flats)
        alice.hand(defiler)
        alice.casts(defiler, kicked = 0)
        val modes = decision<Decision.Modes>()
        assertEquals(1 to 1, modes.min to modes.max)
    }

    // ---- Black Cat, Cunning Thief; Black Widow, Super Spy (false alarms)

    private val burglar = Cards.invent("Sly Burglar R03", "{3}{B}{B}", "Legendary Creature — Human Rogue Villain",
        "When Sly Burglar R03 enters, look at the top nine cards of target opponent's library, exile two of them face down, then put the rest on the " +
            "bottom of their library in a random order. You may play the exiled cards for as long as they remain exiled. Mana of any type can be " +
            "spent to cast spells this way.", "2/3")
    private val widow = Cards.invent("Silk Agent R03", "{1}{B}", "Legendary Creature — Human Spy Hero", """
        Menace
        Whenever Silk Agent R03 deals combat damage to a player, that player exiles cards from the top of their library until they exile a nonland card. You may put a +1/+1 counter on Silk Agent R03. If you don't, you may cast the exiled nonland card until end of turn and mana of any type can be spent to cast that spell.
    """, "2/1")

    // Black Cat: "Mana of any type can be spent to cast spells this way": mana spent as though it were colorless or any color (CR 118.14,
    // 609.4b), so a Swamp's black mana pays the {C} of an exiled card
    @Test
    fun manaOfAnyTypePaysTheColorlessOfACardExiledFaceDown() = scenario(players = 3) {
        alice.battlefield("Swamp")
        alice.hand(burglar)
        bob.library(relic, "Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island", "Island")
        alice.castsWithoutCosts(burglar)
        playOut("bob", relic, "Island")
        expect { bob.exile has relic }
        alice.casts(relic, paying = listOf("Swamp"))
        resolveAll()
        expect { alice.battlefield has relic }
    }

    // Black Widow: "mana of any type can be spent to cast that spell" (CR 118.14): black mana pays the exiled card's {C}
    @Test
    fun manaOfAnyTypePaysTheColorlessOfTheExiledNonlandCard() = scenario(players = 3) {
        alice.battlefield(widow, "Swamp")
        alice.library("Island", "Island")
        bob.library("Island", relic, "Island")
        unblocked(widow)
        advanceTo(TurnStep.CombatDamage)
        playOut(may = false)
        expect { bob.exile has relic }
        advanceTo(TurnStep.PostcombatMain)
        alice.casts(relic, paying = listOf("Swamp"))
        resolveAll()
        expect { alice.battlefield has relic }
    }

    // ---- Brineborn Cutthroat (fixed)

    private val raider = Cards.invent("Wavecut Raider R03", "{1}{U}", "Creature — Merfolk Pirate", """
        Flash (You may cast this spell any time you could cast an instant.)
        Whenever you cast a spell during an opponent's turn, put a +1/+1 counter on this creature.
    """, "2/1")

    // Brineborn Cutthroat: "during an opponent's turn": bob's turn is; once bob has left the game his turn goes on without an active player
    // (CR 800.4j) and is no opponent's turn, so the spell Alice casts then doesn't trigger it (CR 603.2)
    @Test
    fun noOpponentsTurnAfterTheActivePlayerLeft() = scenario(players = 3) {
        alice.battlefield(raider, "Mountain", "Mountain")
        alice.hand(spark, spark)
        turn(number = 2, active = bob, priority = alice)
        alice.casts(spark, target = "carol")
        resolveAll()
        expect { raider.counters(p1p1) shouldBe 1 }
        perform(Input.Concede(bob.id))
        carol.passes()
        alice.casts(spark, target = "carol")
        resolveAll()
        expect {
            carol.life shouldBe 18
            raider.counters(p1p1) shouldBe 1
        }
    }

    // ---- Call the Spirit Dragons (fixed)

    private val wyrmSpirits = Cards.invent("Rally the Wyrm Spirits R03", "{W}{U}{B}{R}{G}", "Enchantment", """
        Dragons you control have indestructible.
        At the beginning of your upkeep, for each color, put a +1/+1 counter on a Dragon you control of that color. If you put +1/+1 counters on five Dragons this way, you win the game.
    """)
    private val frostWyrm = Cards.invent("Frost Wyrm R03", "{W}", "Creature — Dragon", "", "1/1")
    private val skyWyrm = Cards.invent("Sky Wyrm R03", "{U}", "Creature — Dragon", "", "1/1")
    private val bogWyrm = Cards.invent("Bog Wyrm R03", "{B}", "Creature — Dragon", "", "1/1")
    private val emberWyrm = Cards.invent("Ember Wyrm R03", "{R}", "Creature — Dragon", "", "1/1")
    private val mossWyrm = Cards.invent("Moss Wyrm R03", "{G}", "Creature — Dragon", "", "1/1")
    private val shackles = Cards.invent("Frozen Shackles R03", "{1}{U}", "Enchantment — Aura", """
        Enchant creature
        Enchanted creature can't become untapped and can't have counters put on it.
    """)

    private fun arcanum.engine.scenario.Scenario.wyrmsUpkeep(shackled: Boolean) {
        alice.battlefield(wyrmSpirits, frostWyrm, skyWyrm, bogWyrm, emberWyrm, mossWyrm)
        if (shackled) {
            alice.battlefield(shackles)
            attach(shackles, to = frostWyrm)
        }
        alice.library("Island", "Island")
        bob.library("Island", "Island")
        carol.library("Island", "Island")
        advanceTo(TurnStep.Upkeep, turn = 4)
        playOut(frostWyrm, skyWyrm, bogWyrm, emberWyrm, mossWyrm)
    }

    // Call the Spirit Dragons: "If you put +1/+1 counters on five Dragons this way": the white Dragon can't have counters put on it, so
    // counters were put on four Dragons this way and Alice doesn't win (CR 609.3, 614.1a)
    @Test
    fun aDragonThatCantHaveCountersIsNotCounted() = scenario(players = 3) {
        wyrmsUpkeep(shackled = true)
        expect {
            frostWyrm.counters(p1p1) shouldBe 0
            skyWyrm.counters(p1p1) shouldBe 1
        }
        assertFalse(state.player(bob.id).lost)
        assertFalse(state.player(carol.id).lost)
    }

    // CR 104.2a: counters put on five Dragons this way, Alice wins: both opponents lose
    @Test
    fun countersOnFiveDragonsWin() = scenario(players = 3) {
        wyrmsUpkeep(shackled = false)
        expect { frostWyrm.counters(p1p1) shouldBe 1 }
        assertTrue(state.player(bob.id).lost)
        assertTrue(state.player(carol.id).lost)
    }

    // ---- Charred Foyer // Warped Space (false alarm)

    private val warpHall = Cards.invent("Warp Hall R03", "{4}{R}{R}", "Enchantment",
        "Once each turn, you may pay {0} rather than pay the mana cost for a spell you cast from exile.")

    // Warped Space: "you may pay {0} rather than pay the mana cost for a spell you cast from exile" is for its controller's spells: bob, casting
    // from exile while Alice controls it, isn't offered the {0} (CR 118.9, 601.2b, 601.2f)
    @Test
    fun anotherPlayersSpellFromExileIsNotOfferedTheFreeCast() = scenario(players = 3) {
        alice.battlefield(warpHall)
        bob.battlefield("Mountain", "Mountain", "Mountain")
        bob.exile(emberLick)
        turn(number = 2, active = bob)
        effect(bob, Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You), on = listOf(emberLick))
        val casts = Engine.options(state, bob.id).filterIsInstance<Input.Cast>().filter { it.card == card(emberLick) }
        assertTrue(casts.isNotEmpty(), "Bob may cast it from exile")
        assertTrue(casts.none { it.way.alternative is AbilityOrigin.FromAbility }, "Warp Hall's {0} is for Alice's spells: $casts")
    }

    // ---- Cult Conscript (false alarm)

    private val recruit = Cards.invent("Grave Recruit R03", "{B}", "Creature — Skeleton Warrior", """
        This creature enters tapped.
        {1}{B}: Return this card from your graveyard to the battlefield. Activate only if a non-Skeleton creature died under your control this turn.
    """, "2/1")
    private val wither = Cards.invent("Sudden Wither R03", "{B}", "Instant", "Destroy target creature.")

    // Cult Conscript: "Return this card from your graveyard to the battlefield" moves the card out of the graveyard, so the ability functions
    // only there (CR 113.6m): after Alice's non-Skeleton creature died, it returns from her graveyard, tapped
    @Test
    fun returnsFromTheGraveyard() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", bear)
        alice.graveyard(recruit)
        alice.hand(wither)
        alice.casts(wither, target = bear)
        resolveAll()
        alice.activates(recruit)
        resolveAll()
        expect {
            alice.battlefield has recruit
            recruit.tapped shouldBe true
        }
    }

    // CR 113.6m: on the battlefield it has nothing to activate, even after a non-Skeleton creature died
    @Test
    fun notFromTheBattlefield() = scenario {
        alice.battlefield("Swamp", "Swamp", "Swamp", bear, recruit)
        alice.hand(wither)
        alice.casts(wither, target = bear)
        resolveAll()
        assertTrue(Engine.options(state, alice.id).filterIsInstance<Input.Activate>().none { it.source == card(recruit) })
    }

    // ---- Cut Short (fixed)

    private val curtail = Cards.invent("Curtail Stroke R03", "{2}{W}", "Instant", """
        Convoke (Your creatures can help cast this spell. Each creature you tap while casting this spell pays for {1} or one mana of that creature's color.)
        Destroy target planeswalker that was activated this turn or tapped creature.
    """)
    private val seer = Cards.invent("Seer of Spires R03", "{2}{W}", "Legendary Planeswalker — Ajani", """
        [+1]: You gain 1 life.
        {T}: Add {W}.
    """, loyalty = "3")

    // Cut Short: a planeswalker "that was activated this turn" was the source of an ability activated this turn, its mana ability too
    // (CR 700.10, 605.1a), not only a loyalty ability (CR 606.3)
    @Test
    fun aPlaneswalkerWhoseManaAbilityWasActivatedIsATarget() = scenario {
        bob.battlefield(seer, counters = listOf(CounterKind.Loyalty to 3))
        alice.battlefield("Plains", "Plains", "Plains")
        alice.hand(curtail)
        turn(number = 2, active = bob)
        bob.activates(seer, ability = 1)
        bob.passes()
        alice.casts(curtail, target = seer)
        resolveAll()
        expect { bob.graveyard has seer }
    }

    // ---- Death Baron (fixed)

    private val baron = Cards.invent("Ossuary Baron R03", "{1}{B}{B}", "Creature — Zombie Wizard",
        "Skeletons you control and other Zombies you control get +1/+1 and have deathtouch. (Any amount of damage they deal to a creature is enough to destroy it.)", "2/2")
    private val boneclad = Cards.invent("Boneclad Zombie R03", "{1}{B}", "Creature — Zombie Skeleton", "", "2/2")

    // Death Baron: one static ability over Skeletons and other Zombies: a Skeleton Zombie gets +1/+1 once (CR 604.2, 611.3a, 613.4c)
    @Test
    fun aSkeletonZombieGetsTheBonusOnce() = scenario {
        alice.battlefield(baron, boneclad)
        expect {
            boneclad.power shouldBe 3
            boneclad.toughness shouldBe 3
            boneclad hasKeyword Keyword.Deathtouch
            baron.power shouldBe 2
        }
    }

    // ---- Doc Aurlock, Grizzled Genius (fixed)

    private val docLike = Cards.invent("Doc Bramblewit R03", "{G}{U}", "Legendary Creature — Bear Druid", """
        Spells you cast from your graveyard or from exile cost {2} less to cast.
        Plotting cards from your hand costs {2} less.
    """, "2/3")

    // Doc Aurlock: "Spells you cast from your graveyard" are cards Alice owns (a card is only ever in its owner's graveyard, CR 400.3): a spell
    // she casts from bob's graveyard costs its full {2}{R} (CR 601.2f)
    @Test
    fun aSpellCastFromAnotherPlayersGraveyardCostsFull() = scenario(players = 3) {
        alice.battlefield(docLike, "Mountain", "Mountain", "Mountain")
        bob.graveyard(emberLick)
        effect(alice, Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, holder = PlayerFilter.You), on = listOf(emberLick))
        alice.casts(emberLick)
        resolveAll()
        expect {
            (0..2).count { card("Mountain", it).tapped } shouldBe 3
            bob.life shouldBe 18
            carol.life shouldBe 18
        }
    }

    // CR 601.2f: from her own graveyard it costs {2} less: {R}
    @Test
    fun aSpellCastFromYourGraveyardCostsLess() = scenario(players = 3) {
        alice.battlefield(docLike, "Mountain", "Mountain", "Mountain")
        alice.graveyard(emberLick)
        effect(alice, Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, holder = PlayerFilter.You), on = listOf(emberLick))
        alice.casts(emberLick)
        resolveAll()
        expect {
            (0..2).count { card("Mountain", it).tapped } shouldBe 1
            bob.life shouldBe 18
        }
    }

    // ---- Doom Reigns Supreme (fixed), Red Hulk (a sibling)

    private val doom = Cards.invent("Doom Ascendant R03", "{1}{B}", "Enchantment — Plan", """
        Whenever a Villain you control enters, each opponent loses 1 life and you gain 1 life. Put a plan counter on this enchantment.
        When the fifth plan counter is put on this enchantment, sacrifice it. When you do, target opponent exiles the top five cards of their library. You may cast up to two spells from among the exiled cards without paying their mana costs.
    """)
    private val villain = Cards.invent("Hired Villain R03", "{B}", "Creature — Human Villain", "", "1/1")
    private val unravel = Cards.invent("Unravel R03", "{1}{U}", "Instant", "Return target nonland permanent to its owner's hand.")

    // Doom Reigns Supreme: "sacrifice it. When you do, …": bob returns the Plan to Alice's hand in response, so it isn't sacrificed and the
    // reflexive trigger doesn't trigger: nothing is exiled (CR 603.12, 701.21a)
    @Test
    fun aPlanReturnedInResponseIsNotSacrificedAndNothingTriggers() = scenario(players = 3) {
        alice.battlefield(doom, counters = listOf(plan to 4))
        alice.battlefield("Swamp")
        alice.hand(villain)
        bob.battlefield("Island", "Island")
        bob.hand(unravel)
        bob.library("Island", "Island", "Island", "Island", "Island", "Island")
        carol.library("Island", "Island", "Island", "Island", "Island", "Island")
        alice.casts(villain)
        allPass()
        allPass()
        expect { doom.counters(plan) shouldBe 5 }
        alice.passes()
        bob.casts(unravel, target = doom)
        resolveAll()
        assertNull(pending)
        expect {
            alice.hand has doom
            bob.library.size shouldBe 6
            carol.library.size shouldBe 6
        }
    }

    private val ragebeast = Cards.invent("Crimson Ragebeast R03", "{4}{R}{R}", "Legendary Creature — Gamma Berserker Villain", """
        Reach, trample
        Enrage — Whenever Crimson Ragebeast R03 is dealt damage, put a +1/+1 counter on him. When you do, he deals damage equal to the number of +1/+1 counters on him to any other target.
    """, "6/7")
    private val blast = Cards.invent("Searing Blast R03", "{R}", "Instant", "Searing Blast R03 deals 10 damage to target creature.")

    // Red Hulk: "put a +1/+1 counter on him. When you do, …": dealt lethal damage, he is gone before the trigger resolves: no counter put,
    // no reflexive trigger, no damage (CR 603.12, 609.3)
    @Test
    fun aCreatureThatDiedGetsNoCounterAndDealsNoDamage() = scenario(players = 3) {
        alice.battlefield(ragebeast, counters = listOf(p1p1 to 2))
        alice.battlefield("Mountain")
        alice.hand(blast)
        alice.casts(blast, target = ragebeast)
        resolveAll()
        assertNull(pending)
        expect {
            alice.graveyard has ragebeast
            bob.life shouldBe 20
            carol.life shouldBe 20
        }
    }

    // CR 603.12: dealt damage it survives, he gets the counter and deals damage equal to his three counters
    @Test
    fun aSurvivingCreatureGetsTheCounterAndDealsTheDamage() = scenario(players = 3) {
        alice.battlefield(ragebeast, counters = listOf(p1p1 to 2))
        alice.battlefield("Mountain")
        alice.hand(spark)
        alice.casts(spark, target = ragebeast)
        playOut("bob")
        expect {
            ragebeast.counters(p1p1) shouldBe 3
            bob.life shouldBe 17
        }
    }
}
