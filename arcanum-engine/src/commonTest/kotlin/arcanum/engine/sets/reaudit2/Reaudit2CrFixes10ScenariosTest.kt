package arcanum.engine.sets.reaudit2

import arcanum.api.CounterKind
import arcanum.api.Keyword
import arcanum.api.TurnStep
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.dsk.targetsIfAsked
import arcanum.engine.sets.ltr.alternativeOf
import arcanum.engine.sets.ltr.option
import arcanum.engine.sets.ltr.resolveAll
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Comprehensive Rules review fixes, lane 2 batch 10 (push 2026-12-22): targets for each player (CR 608.2b), continuous effects (CR 613), spectacle
 * and riot (CR 702.136, 702.137), played; each scenario fails before its fix unless its comment says otherwise. The cards are invented, with
 * real cards' wordings.
 */
class Reaudit2CrFixes10ScenariosTest {
    private val p1p1: CounterKind = CounterKind.PowerToughness(1, 1)
    private val ox = Cards.invent("Meadow Ox C10", "{1}{W}", "Creature — Ox", "", "2/4")
    private val wolf = Cards.invent("Thicket Wolf C10", "{1}{G}", "Creature — Wolf", "", "3/2")
    private val library = arrayOf("Island", "Forest", "Plains", "Swamp", "Mountain", "Island")

    // ---- 1. A target chosen for one player (CR 608.2b, 601.2c)

    private val mutiny = Cards.invent("Sweeping Mutiny C10", "{3}{R}{R}", "Sorcery",
        "For each opponent, gain control of up to one target creature that player controls until end of turn. Untap those creatures. They gain haste until end of turn.")
    private val kindler = Cards.invent("Mutinous Colossus C10", "{5}{R}{R}", "Creature — Avatar",
        "When this creature enters, for each opponent, gain control of up to one target creature that player controls until end of turn. Untap those creatures. They gain haste until end of turn.",
        "6/4")
    private val claim = Cards.invent("Sudden Claim C10", "{U}", "Instant", "Gain control of target creature until end of turn.")

    // CR 608.2b: the Ox was chosen as a creature Bob controls; Carol, another opponent, controls it now: illegal
    @Test
    fun aSpellsTargetForOnePlayerIsIllegalUnderAnother() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(mutiny)
        bob.battlefield(ox)
        carol.battlefield(wolf)
        carol.hand(claim)
        alice.casts(mutiny, targets = listOf(ox, wolf))
        carol.castsWithoutCosts(claim, target = ox)
        resolveAll()
        expect {
            ox.controller shouldBe carol.id
            wolf.controller shouldBe alice.id
        }
    }

    // CR 608.2b, 603.3d: the same for a triggered ability's targets
    @Test
    fun aTriggersTargetForOnePlayerIsIllegalUnderAnother() = scenario(players = 3) {
        alice.hand(kindler)
        bob.battlefield(ox)
        carol.battlefield(wolf)
        carol.hand(claim)
        alice.castsWithoutCosts(kindler)
        resolve()
        targetsIfAsked(ox)
        targetsIfAsked(wolf)
        carol.castsWithoutCosts(claim, target = ox)
        resolveAll()
        expect {
            ox.controller shouldBe carol.id
            wolf.controller shouldBe alice.id
        }
    }

    // already worked: both targets still their own players'
    @Test
    fun eachPlayersTargetStillTheirsIsTaken() = scenario(players = 3) {
        alice.battlefield("Mountain", "Mountain", "Mountain", "Mountain", "Mountain")
        alice.hand(mutiny)
        bob.battlefield(ox)
        carol.battlefield(wolf)
        alice.casts(mutiny, targets = listOf(ox, wolf))
        resolveAll()
        expect {
            ox.controller shouldBe alice.id
            wolf.controller shouldBe alice.id
        }
    }

    // ---- 3. "As this creature enters, it becomes …" is copiable (CR 613.2a, 707.2)

    private val shifter = Cards.invent("Wavering Shifter C10", "{3}{U}", "Creature — Shapeshifter",
        "As this creature enters, it becomes your choice of a 3/3 creature with flying, a 2/5 creature with vigilance, or a 0/12 creature with defender.", "*/*")
    private val hush = Cards.invent("Muffling Hush C10", "{2}{U}", "Enchantment", "Creatures lose all abilities.")
    private val flattening = Cards.invent("Flattening Field C10", "{2}{W}{W}", "Enchantment", "Non-Archon creatures have base power and toughness 1/1.")
    private val mirror = Cards.invent("Mirror Weave C10", "{2}{U}", "Instant", "Each other creature becomes a copy of target nonlegendary creature until end of turn.")
    private val twin = Cards.invent("Twinning Echo C10", "{2}{U}", "Sorcery", "Create a token that's a copy of target creature you control.")

    private val greeter = Cards.invent("Lantern Greeter C10", "{1}{W}", "Creature — Human", "Whenever a creature you control with power 3 or greater enters, draw a card.", "1/1")

    // CR 614.12: under "Creatures lose all abilities" it won't have the ability that would make it something: a 0/0 (CR 704.5f)
    @Test
    fun aShapeshifterWithoutAbilitiesChoosesNoForm() = scenario {
        bob.battlefield(hush)
        alice.hand(shifter)
        alice.castsWithoutCosts(shifter)
        resolveAll()
        assertEquals(null, pending)
        expect { alice.graveyard has shifter }
    }

    // CR 613.2a, 613.4b: the choice is a copiable value (layer 1), so an effect that was there before it still sets its base power and toughness
    @Test
    fun theChosenFormsPowerIsSetByAnEarlierEffect() = scenario {
        bob.battlefield(flattening)
        alice.hand(shifter)
        alice.castsWithoutCosts(shifter)
        resolve()
        option("a 3/3")
        expect {
            shifter.power shouldBe 1
            shifter.toughness shouldBe 1
            shifter hasKeyword Keyword.Flying
        }
    }

    // CR 613.2a, 707.2: permanents that become copies of it get the chosen power, toughness and abilities (3 players)
    @Test
    fun becomingACopyOfItCopiesTheChosenForm() = scenario(players = 3) {
        alice.hand(shifter, mirror)
        bob.battlefield(ox)
        carol.battlefield(wolf)
        alice.castsWithoutCosts(shifter)
        resolve()
        option("a 3/3")
        alice.castsWithoutCosts(mirror, target = shifter)
        resolveAll()
        for (name in listOf(ox, wolf)) {
            val c = view()[card(name)]!!.characteristics!!
            assertEquals(3 to 3, c.power to c.toughness, name)
            assertTrue(c.hasKeyword(Keyword.Flying), name)
        }
    }

    // CR 707.2, 614.12a: a token copy has the original's chosen form and, entering, its own choice on top of it
    @Test
    fun aTokenCopyChoosesItsOwnForm() = scenario {
        alice.battlefield(greeter)
        alice.library(*library)
        alice.hand(shifter, twin)
        alice.castsWithoutCosts(shifter)
        resolve()
        option("a 2/5")
        resolveAll()
        val before = state.player(alice.id).hand.size
        alice.castsWithoutCosts(twin, target = shifter)
        resolve()
        option("a 3/3")
        // it entered with power 3: the greeter saw it (CR 603.6a)
        resolveAll()
        assertEquals(before, state.player(alice.id).hand.size)
        val c = token().single().characteristics!!
        assertEquals(3 to 3, c.power to c.toughness)
        assertTrue(c.hasKeyword(Keyword.Vigilance) && c.hasKeyword(Keyword.Flying))
    }

    // already worked: what hosts show of the choice: a change from its printed characteristics, not a copy of something
    @Test
    fun theChosenFormIsShownAsAChange() = scenario {
        alice.hand(shifter)
        alice.castsWithoutCosts(shifter)
        resolve()
        option("a 3/3")
        val shown = arcanum.engine.view.Layers.explain(state, card(shifter))!!
        assertTrue(shown.copies.isEmpty())
        assertEquals(listOf(arcanum.api.Layer.Ability, arcanum.api.Layer.PowerToughnessSet), shown.effects.single().steps.map { it.layer })
        assertTrue(!shown.base.hasKeyword(Keyword.Flying))
        assertEquals(card(shifter), shown.effects.single().madeBy)
    }

    // ---- 4. Granted static abilities after an object's own (CR 613.7a)

    private val maul = Cards.invent("Leaden Maul C10", "{2}", "Artifact — Equipment", "Equipped creature gets +10/+10 and loses flying.\nEquip {0}")
    private val rune = Cards.invent("Rune of Wings C10", "{1}{U}", "Enchantment — Aura Rune", """
        Enchant permanent
        As long as enchanted permanent is a creature, it has flying.
        As long as enchanted permanent is an Equipment, it has "Equipped creature has flying."
    """)
    private val aven = Cards.invent("Cliff Aven C10", "{2}{W}", "Creature — Bird", "Flying", "1/1")

    // CR 613.7a: the Maul's new timestamp keeps the relative order: its own "loses flying" before the granted "has flying"
    @Test
    fun aGrantedAbilityStaysLaterThanTheObjectsOwn() = scenario {
        alice.battlefield(maul, ox, wolf)
        alice.hand(rune)
        alice.castsWithoutCosts(rune, target = maul)
        resolveAll()
        alice.activates(maul, target = ox)
        resolveAll()
        expect {
            ox.power shouldBe 12
            ox hasKeyword Keyword.Flying
        }
        alice.activates(maul, target = wolf)
        resolveAll()
        expect {
            wolf hasKeyword Keyword.Flying
            ox lacksKeyword Keyword.Flying
        }
    }

    // CR 613.7e, already worked: without the Rune, the Maul takes flying away
    @Test
    fun theMaulAloneTakesFlyingAway() = scenario {
        alice.battlefield(maul, aven)
        alice.activates(maul, target = aven)
        resolveAll()
        expect { aven lacksKeyword Keyword.Flying }
    }

    // ---- 5. Maximum hand size in timestamp order (CR 613.11, 402.2)

    private val study = Cards.invent("Endless Study C10", "{2}{U}", "Sorcery", "You have no maximum hand size for the rest of the game.")
    private val archivist = Cards.invent("Measured Archivist C10", "{3}{U}", "Creature — Human Wizard", "Your maximum hand size is ten.", "2/4")
    private val toll = Cards.invent("Mind's Toll C10", "{U}", "Sorcery", "Draw a card. Your maximum hand size is reduced by three for the rest of the game.")

    private fun Scenario.maximum() = arcanum.engine.turn.Steps.maxHandSize(state, alice.id)

    // CR 613.11: the later "is ten" wins; played, twelve cards become ten at cleanup (CR 514.1)
    @Test
    fun aLaterMaximumReplacesNoMaximum() = scenario(players = 3) {
        alice.hand(study, archivist, *Array(12) { "Island" })
        alice.castsWithoutCosts(study)
        resolveAll()
        assertEquals(Int.MAX_VALUE, maximum())
        alice.castsWithoutCosts(archivist)
        resolveAll()
        assertEquals(10, maximum())
        advanceTo(TurnStep.End)
        allPass()
        assertEquals(2, decision<Decision.ChooseObjects>().min)
    }

    // already worked: the later "no maximum" wins
    @Test
    fun aLaterNoMaximumReplacesTheMaximum() = scenario {
        alice.hand(study, archivist)
        alice.castsWithoutCosts(archivist)
        resolveAll()
        alice.castsWithoutCosts(study)
        resolveAll()
        assertEquals(Int.MAX_VALUE, maximum())
    }

    // CR 613.11: an earlier reduction is overwritten by a later "is ten", a later one reduces it
    @Test
    fun aReductionCountsFromWhatWasSetBeforeIt() = scenario {
        alice.hand(toll, toll, archivist)
        alice.library(*library)
        alice.castsWithoutCosts(toll)
        resolveAll()
        assertEquals(4, maximum())
        alice.castsWithoutCosts(archivist)
        resolveAll()
        assertEquals(10, maximum())
        alice.castsWithoutCosts(toll)
        resolveAll()
        assertEquals(7, maximum())
    }

    // ---- 6. What the effect putting a permanent onto the battlefield says it is, after its own static abilities (CR 613.7n)

    private val rousing = Cards.invent("Elder's Rousing C10", "{X}{3}{W}", "Sorcery",
        "Return target artifact or non-Aura enchantment card from your graveyard to the battlefield with X additional +1/+1 counters on it. It's a 1/1 Spirit creature with flying in addition to its other types.")
    private val godling = Cards.invent("Heliodra of the Dawn C10", "{3}{W}", "Legendary Enchantment Creature — God",
        "As long as your devotion to white is less than five, Heliodra isn't a creature.", "5/6")
    private val colossus = Cards.invent("Brass Colossus C10", "{4}", "Artifact Creature — Golem",
        "As long as there are no cards in your library, this creature has base power and toughness 10/10 and has flying and vigilance.", "2/2")

    // CR 613.7n, 611.2e: the God's "isn't a creature" is earlier than the spell's "it's a … creature"
    @Test
    fun theEffectReturningItMakesTheGodACreature() = scenario {
        alice.graveyard(godling)
        alice.hand(rousing)
        alice.castsWithoutCosts(rousing, target = godling, x = 0)
        resolveAll()
        val c = view()[card(godling)]!!.characteristics!!
        assertTrue(c.isType(arcanum.api.CardType.Creature))
        assertEquals(1 to 1, c.power to c.toughness)
        assertTrue(c.hasKeyword(Keyword.Flying))
    }

    // CR 613.7n: the Colossus's own "has base power and toughness 10/10" is earlier too
    @Test
    fun theEffectReturningItSetsItsPowerLast() = scenario {
        alice.graveyard(colossus)
        alice.hand(rousing)
        alice.castsWithoutCosts(rousing, target = colossus, x = 0)
        resolveAll()
        val c = view()[card(colossus)]!!.characteristics!!
        assertEquals(1 to 1, c.power to c.toughness)
        assertTrue(c.hasKeyword(Keyword.Flying) && c.hasKeyword(Keyword.Vigilance))
    }

    // ---- 7. Objects entering together are timestamped in APNAP order (CR 613.7m)

    private val snatch = Cards.invent("Rafter Snatch C10", "{X}{U}", "Instant",
        "Exile X target artifacts and/or creatures. Return the exiled cards to the battlefield under their owners' control at the beginning of the next end step.")
    private val stillness = Cards.invent("Orb of Stillness C10", "{2}", "Artifact", "Creatures lose all abilities.")
    private val frenzy = Cards.invent("Orb of Frenzy C10", "{2}", "Artifact", "All creatures have haste.")

    // CR 613.7m: at Bob's end step Bob's Orb gets the earlier timestamp whatever the targets' order: the haste it gives is lost
    @Test
    fun theActivePlayersObjectIsTimestampedFirst() = scenario(players = 3) {
        turn(number = 2, active = bob, priority = alice)
        alice.battlefield(stillness)
        bob.battlefield(frenzy)
        carol.battlefield(wolf)
        alice.hand(snatch)
        alice.castsWithoutCosts(snatch, targets = listOf(stillness, frenzy), x = 2)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        assertTrue(state.objOrThrow(card(frenzy)).timestamp < state.objOrThrow(card(stillness)).timestamp)
        expect { wolf lacksKeyword Keyword.Haste }
    }

    // CR 613.7m, 101.4: turn order from the active player (Carol, Alice, Bob), the order of the targets the reverse
    @Test
    fun simultaneousTimestampsFollowTurnOrder() = scenario(players = 3) {
        turn(number = 3, active = carol, priority = alice)
        alice.battlefield(ox)
        bob.battlefield(frenzy)
        carol.battlefield(wolf)
        alice.hand(snatch)
        alice.castsWithoutCosts(snatch, targets = listOf(frenzy, ox, wolf), x = 3)
        resolveAll()
        advanceTo(TurnStep.End)
        resolveAll()
        assertEquals(listOf(wolf, ox, frenzy), listOf(ox, frenzy, wolf).sortedBy { state.objOrThrow(card(it)).timestamp })
    }

    private val muster = Cards.invent("Common Muster C10", "{W}", "Instant", "Each player creates a 1/1 white Soldier creature token.")

    // CR 613.7m, already worked: tokens created together too
    @Test
    fun simultaneousTokensFollowTurnOrder() = scenario(players = 3) {
        turn(number = 3, active = carol, priority = alice)
        alice.hand(muster)
        alice.castsWithoutCosts(muster)
        resolveAll()
        val tokens = state.battlefield.map { state.objOrThrow(it) }.filter { it.isToken }.sortedBy { it.timestamp }
        assertEquals(listOf(carol.id, alice.id, bob.id), tokens.map { it.controller })
    }

    // ---- 8. Spectacle for the player casting it (CR 702.137a, 109.5)

    private val pilferer = Cards.invent("Pilfering Shade C10", "{2}{B}", "Creature — Shade Rogue",
        "Whenever this creature deals combat damage to a player, exile the top card of that player's library. You may play that card this turn.", "2/2")
    private val barrage = Cards.invent("Skewer Barrage C10", "{2}{R}", "Sorcery",
        "Spectacle {R} (You may cast this spell for its spectacle cost rather than its mana cost if an opponent lost life this turn.)\nSkewer Barrage C10 deals 3 damage to any target.")
    private val drain = Cards.invent("Searing Rite C10", "{B}", "Sorcery", "You lose 2 life.")

    private fun Scenario.offersSpectacle(): Boolean {
        val snap = arcanum.engine.casting.Snapshot(state)
        return arcanum.engine.casting.Legality.alternativeCosts(snap, card(barrage), alice.id).any { it.second.keyword == Keyword.Spectacle.Kind }
    }

    // CR 109.5, 702.137a: Bob, an opponent of Alice, lost life; she casts his card for its spectacle cost
    @Test
    fun spectacleCountsTheCastersOpponents() = scenario(players = 3) {
        alice.battlefield(pilferer, "Mountain")
        bob.library(barrage, *library)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(pilferer)
        advanceTo(TurnStep.CombatDamage)
        resolveAll()
        advanceTo(TurnStep.PostcombatMain)
        assertTrue(offersSpectacle())
        alice.casts(barrage, target = "carol", way = alternativeOf(barrage, Keyword.Spectacle.Kind))
        resolveAll()
        expect { carol.life shouldBe 17 }
    }

    // CR 109.5: only Alice lost life: an opponent of the card's owner, but not of Alice
    @Test
    fun theCastersOwnLossGivesNoSpectacle() = scenario(players = 3) {
        alice.hand(drain)
        bob.exile(barrage)
        alice.castsWithoutCosts(drain)
        resolveAll()
        assertTrue(!offersSpectacle())
    }

    // ---- 9–12. Riot (CR 702.136, 614.12)

    private val reminder = "(This creature enters with your choice of a +1/+1 counter or haste.)"
    private val rioter = Cards.invent("Rubble Rioter C10", "{1}{R}", "Creature — Goblin Berserker", "Riot $reminder", "2/2")
    private val boss = Cards.invent("Riotcaller Boss C10", "{2}{R}", "Creature — Goblin", "Riot $reminder\nOther Goblins you control have riot.", "2/2")
    private val whelps = Cards.invent("Goblin Rally C10", "{R}", "Sorcery", "Create two 1/1 red Goblin creature tokens.")
    private val mimic = Cards.invent("Pool Mimic C10", "{3}{U}", "Creature — Shapeshifter", "You may have this creature enter as a copy of any creature on the battlefield.", "0/0")
    private val twinned = Cards.invent("Echoed Casting C10", "{U}", "Instant", "Copy target creature spell you control.")
    private val conscription = Cards.invent("Grave Conscription C10", "{3}{B}{B}", "Sorcery",
        "Put target creature card from a graveyard onto the battlefield under your control.")
    private val rampant = Cards.invent("Rampant Rhythm C10", "{1}{R}{G}", "Enchantment", "Creatures you control have riot. $reminder")
    private val twoCounters = Cards.invent("Swollen Newt C10", "{1}{G}", "Creature — Salamander", "This creature enters with two +1/+1 counters on it.", "1/1")

    private fun Scenario.token(name: String? = null) = state.battlefield.map { state.objOrThrow(it) }
        .filter { it.isToken && (name == null || nameOf(it) == name) }.map { view()[it.id]!! }

    // CR 614.12, already worked (CR fixes 03): a token copy of a riot creature has its controller's choice
    @Test
    fun aTokenCopyHasRiot() = scenario {
        alice.battlefield(rioter)
        alice.hand(twin)
        alice.castsWithoutCosts(twin, target = rioter)
        resolve()
        option("+1/+1")
        assertEquals(3, token().single().characteristics!!.power)
    }

    // CR 608.3f, 614.12, already worked (CR fixes 03): and the token a copy of a riot creature spell becomes
    @Test
    fun aCopyOfARiotCreatureSpellHasRiot() = scenario {
        alice.hand(rioter, twinned)
        alice.castsWithoutCosts(rioter)
        alice.castsWithoutCosts(twinned, target = rioter)
        resolve()
        resolve()
        option("+1/+1")
        assertEquals(3, token().single().characteristics!!.power)
    }

    // CR 702.136a, 614.12: a token that another permanent's ability gives riot as it would exist there, each its own choice
    @Test
    fun tokensAnotherPermanentGivesRiotHaveIt() = scenario {
        alice.battlefield(boss)
        alice.hand(whelps)
        alice.castsWithoutCosts(whelps)
        resolve()
        option("+1/+1")
        option("haste")
        assertEquals(listOf(1, 2), token().map { it.characteristics!!.power }.sortedBy { it })
        assertEquals(listOf(1), token().filter { it.characteristics!!.hasKeyword(Keyword.Haste) }.map { it.characteristics!!.power })
    }

    // CR 702.136b: a token with a riot of its own and one given: both, each its choice
    @Test
    fun aTokenCopyGivenRiotHasTwo() = scenario {
        alice.battlefield(boss, rioter)
        alice.hand(twin)
        alice.castsWithoutCosts(twin, target = rioter)
        resolve()
        option("+1/+1")
        option("+1/+1")
        assertEquals(4, token().single().characteristics!!.power)
    }

    // CR 614.12: Bob's Goblin tokens aren't Alice's
    @Test
    fun anotherPlayersTokensGetNoRiot() = scenario(players = 3) {
        alice.battlefield(boss)
        bob.hand(whelps)
        bob.castsWithoutCosts(whelps)
        resolve()
        assertEquals(null, pending)
        assertEquals(listOf(1, 1), token().map { it.characteristics!!.power })
    }

    // CR 614.12, 707.2, already worked (CR fixes 03): entering as a copy of a riot creature
    @Test
    fun enteringAsACopyOfARiotCreatureHasRiot() = scenario {
        bob.battlefield(rioter)
        alice.hand(mimic)
        alice.castsWithoutCosts(mimic)
        resolve()
        alice.chooses(rioter)
        option("+1/+1")
        assertEquals(3, view()[state.battlefield.first { state.objOrThrow(it).controller == alice.id }]!!.characteristics!!.power)
    }

    // CR 614.12: a creature that will have no abilities on the battlefield has no riot as it enters
    @Test
    fun aCreatureLosingAllAbilitiesHasNoRiot() = scenario {
        bob.battlefield(hush)
        alice.hand(rioter)
        alice.castsWithoutCosts(rioter)
        resolveAll()
        assertEquals(null, pending)
        expect {
            rioter.power shouldBe 2
            rioter lacksKeyword Keyword.Haste
        }
    }

    // CR 614.12, 614.1c: nor "enters with two +1/+1 counters on it"
    @Test
    fun aCreatureLosingAllAbilitiesEntersWithoutItsCounters() = scenario {
        bob.battlefield(hush)
        alice.hand(twoCounters)
        alice.castsWithoutCosts(twoCounters)
        resolveAll()
        expect { twoCounters.power shouldBe 1 }
    }

    private val calm = Cards.invent("Goblin Calm C10", "{2}{U}", "Enchantment", "Non-Shapeshifter creatures lose all abilities and have base power and toughness 2/2.")

    // CR 614.12, 707.2: a token copy and a permanent entering as a copy of a creature that loses all abilities have no riot either
    @Test
    fun copiesLosingAllAbilitiesHaveNoRiot() = scenario {
        bob.battlefield(calm)
        alice.battlefield(rioter)
        alice.hand(twin, mimic)
        alice.castsWithoutCosts(twin, target = rioter)
        resolveAll()
        assertEquals(null, pending)
        assertEquals(2, token().single().characteristics!!.power)
        alice.castsWithoutCosts(mimic)
        resolve()
        alice.chooses(rioter)
        assertEquals(null, pending)
        assertTrue(state.objects.values.none { it.counters.isNotEmpty() })
    }

    // CR 614.12: a creature that will have no abilities on the battlefield can't enter as a copy: a 0/0 (CR 704.5f)
    @Test
    fun aShapeshifterLosingAllAbilitiesCopiesNothing() = scenario {
        bob.battlefield(hush, ox)
        alice.hand(mimic)
        alice.castsWithoutCosts(mimic)
        resolveAll()
        assertEquals(null, pending)
        expect { alice.graveyard has mimic }
    }

    private val peaks = Cards.invent("Endless Peaks C10", "{2}{R}", "Enchantment", "Nonbasic lands are Mountains.")
    private val fields = Cards.invent("Sodden Fields C10", null, "Land", "This land enters tapped.\n{T}: Add {W} or {U}.")

    // CR 305.7, 614.12: a nonbasic land that will be a Mountain there has lost "enters tapped"
    @Test
    fun aLandThatWillBeAMountainEntersUntapped() = scenario {
        bob.battlefield(peaks)
        alice.hand(fields)
        alice.plays(fields)
        assertTrue(!state.objOrThrow(card(fields)).tapped)
    }

    // already worked: without it, tapped
    @Test
    fun theLandEntersTapped() = scenario {
        alice.hand(fields)
        alice.plays(fields)
        assertTrue(state.objOrThrow(card(fields)).tapped)
    }

    // CR 614.12a, 109.5, already worked (CR fixes 03): the player it enters under chooses, for its own riot and a given one
    @Test
    fun thePlayerItEntersUnderChoosesRiot() = scenario(players = 3) {
        alice.battlefield(rampant)
        alice.hand(conscription)
        bob.graveyard(rioter)
        alice.castsWithoutCosts(conscription, target = rioter)
        resolve()
        repeat(2) {
            assertEquals(alice.id, decision<Decision.ChooseOption>().player)
            option("+1/+1")
        }
        expect { rioter.power shouldBe 4 }
    }
}
