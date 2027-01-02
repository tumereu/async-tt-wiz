package arcanum.engine.sets.dka

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardDefinition
import arcanum.api.CardType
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
import arcanum.engine.cards.Cards
import arcanum.engine.decision.Decision
import arcanum.engine.scenario.Scenario
import arcanum.engine.scenario.scenario
import arcanum.engine.sets.blb.resolveAll
import arcanum.engine.sets.ltr.playOut
import arcanum.engine.sets.ltr.tokens
import arcanum.engine.state.TargetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Dark Ascension's fixes in play: what was "put into a graveyard this way" when several permanents are destroyed at once (CR 111.7, 614.6), and a keyword's
 * ability another object lent, which stays that keyword's and says what it is (CR 113, 702.6a). Invented names carry wordings of real cards. */
class DkaFixesScenariosTest {
    private val bear = Cards.invent("Dka Fix Bear", "{1}{G}", "Creature — Bear", "", "2/2")
    private val ogre = Cards.invent("Dka Fix Ogre", "{2}{R}", "Creature — Ogre", "", "3/3")
    private val golem = Cards.invent("Dka Fix Golem", "{4}", "Artifact Creature — Golem", "Indestructible", "3/3")
    private val relic = Cards.invent("Dka Fix Relic", "{2}", "Artifact")
    private val muster = Cards.invent("Dka Fix Muster", "{0}", "Sorcery", "Each player creates a 1/1 white Soldier creature token.")
    private val banishment = Cards.invent("Dka Fix Banishment", "{2}{W}", "Enchantment", "If a creature an opponent controls would die, exile it instead.")

    // ---- Put into a graveyard this way

    private fun reckoning(name: String, step: Step, vararg names: String): String = Cards.define(name, CardDefinition(Layout.Normal, listOf(FaceDefinition(
        name, ManaCost.parse("{0}"), types = listOf(CardType.Sorcery),
        abilities = listOf(Ability.Spell(Instructions(steps = listOf(step) + names.map {
            Step.Do(Effect.GainLife(Players.You, Value.Count(Objects.Bound(it))))
        }))),
    ))))
    private fun destroyAll(type: CardType, pre: String?, post: String?) =
        Step.Do(Effect.Destroy(Objects.Each(ObjectFilter.Type(type)), preBind = pre, postBind = post, arrivedOnly = true))

    /** "Destroy all creatures. You gain 1 life for each creature put into a graveyard this way." with the creatures named as they were, and as they became. */
    private val asTheyWere = reckoning("Dka Fix Reckoning", destroyAll(CardType.Creature, "destroyed", null), "destroyed")
    private val asTheyBecame = reckoning("Dka Fix Afterreckoning", destroyAll(CardType.Creature, null, "destroyed"), "destroyed")
    /** "Destroy all creatures and all artifacts. You gain 1 life for each creature put into a graveyard this way and 1 life for each artifact put there this way." */
    private val together = reckoning("Dka Fix Joint Reckoning",
        Step.Simultaneously(listOf(destroyAll(CardType.Creature, "creatures", null), destroyAll(CardType.Artifact, null, "artifacts"))), "creatures", "artifacts")

    // CR 111.7, 614.6, 702.12b: destroyed in one event, Alice's Bear and every player's tokens that reached a graveyard count; Bob's Banishment exiles Alice's and
    // Carol's creatures, tokens too, so those don't, and neither does the indestructible Golem
    @Test
    fun onlyWhatReachedAGraveyardCountsOfSeveralDestroyedAtOnce() {
        for (spell in listOf(asTheyWere, asTheyBecame)) for (banished in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(bear)
            alice.hand(muster, spell)
            bob.battlefield(ogre, *(if (banished) arrayOf(banishment) else emptyArray()))
            carol.battlefield(golem)
            alice.casts(muster)
            resolveAll()
            assertEquals(3, tokens("Soldier Token").size)
            alice.casts(spell)
            resolveAll()
            assertEquals(0, tokens("Soldier Token").size)
            expect {
                if (banished) alice.exile has bear else alice.graveyard has bear
                bob.graveyard has ogre
                carol.battlefield has golem
                // Bob's Ogre and Soldier; without the Banishment Alice's Bear and Soldier and Carol's Soldier too
                alice.life shouldBe 20 + if (banished) 2 else 5
            }
        }
    }

    // CR 608.2f, 614.6: destroyed together by two instructions, each names its own that reached a graveyard
    @Test
    fun whatTwoInstructionsDestroyTogetherIsNamedApart() = scenario(players = 3) {
        alice.battlefield(bear)
        alice.hand(together)
        bob.battlefield(ogre, banishment)
        carol.battlefield(golem, relic)
        alice.casts(together)
        resolveAll()
        expect {
            alice.exile has bear
            bob.graveyard has ogre
            carol.graveyard has relic
            carol.battlefield has golem
            alice.life shouldBe 22
        }
    }

    // ---- A keyword's ability another object lent

    private val lich = Cards.invent("Dka Fix Lich", "{3}{U}{B}", "Creature — Zombie Wizard",
        "{1}: You may cast target creature card in a graveyard this turn. When you cast it this turn, this creature gains all activated abilities of that card until end of turn.", "4/4")
    private val mentor = Cards.invent("Dka Fix Mentor", "{1}{W}", "Creature — Human Soldier", "Equip abilities you activate cost {1} less to activate.", "2/2")
    private val livingBlade = Cards.invent("Dka Fix Living Blade", "{0}", "Artifact Creature — Equipment Construct", "Equip {3}", "1/1")
    private val deny = Cards.invent("Dka Fix Deny", "{0}", "Instant", "Counter target spell.")
    private val blade = Cards.invent("Dka Fix Blade", "{1}", "Artifact — Equipment",
        "As long as this artifact is on the battlefield, it has all activated abilities of all artifact cards in all graveyards.\nEquipped creature gets +1/+0.\nEquip {5}")
    private val spare = Cards.invent("Dka Fix Spare Blade", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {2}")

    private fun Scenario.activatedTexts(name: String): List<String?> = view()[card(name)]?.characteristics?.abilities.orEmpty()
        .mapNotNull { it.ability as? Ability.Activated }.map { it.text }

    // CR 702.6a, 113.10: the equip ability the blade has through another card's says which one it is; an ability of its own is its keyword's, whose words are beside it
    @Test
    fun aBorrowedEquipAbilitySaysWhatItIs() = scenario {
        alice.battlefield(mentor, blade, "Plains")
        bob.graveyard(spare)
        assertEquals("Equip {2}", activatedTexts(blade)[1])
        // CR 601.2f, 702.6a: and costs {1} less as an equip ability
        alice.activates(blade, ability = 1, target = mentor)
        assertEquals<Any?>(Keyword.Equip.Kind, state.stackItems.getValue(state.stack.single()).keyword?.kind)
        resolveAll()
        assertEquals(TargetRef.Object(card(mentor)), state.objOrThrow(card(blade)).attachedTo)
    }

    // CR 702.6a, 608.2h, 611.2c: the equip ability the Lich gained as its trigger resolved is an equip ability: it costs {1} less, whether the spell it is from is
    // still on the Stack then or was countered
    @Test
    fun anEquipAbilityGainedForTheTurnIsAnEquipAbility() {
        for (countered in listOf(false, true)) scenario(players = 3) {
            alice.battlefield(lich, mentor, "Forest", "Forest", "Forest")
            bob.graveyard(livingBlade)
            bob.hand(deny)
            alice.activates(lich, target = livingBlade)
            resolveAll()
            alice.casts(livingBlade)
            if (countered) {
                alice.passes()
                bob.casts(deny, target = livingBlade)
                resolve()
                expect { bob.graveyard has livingBlade }
            }
            resolveAll()
            assertEquals("Equip {3}", activatedTexts(lich).last())
            // one Forest paid for the Lich's own ability: {3} less {1} is what the others give
            alice.activates(lich, ability = 1, target = mentor)
            assertEquals<Any?>(Keyword.Equip.Kind, state.stackItems.getValue(state.stack.single()).keyword?.kind)
            resolveAll()
            // CR 701.3b: the Lich is no Equipment
            assertEquals(null, state.objOrThrow(card(lich)).attachedTo)
        }
    }

    private val perCounter = "Equip {3}. This ability costs {1} less to activate for each +1/+1 counter on the creature it targets."
    private val perColor = "Equip {4}. This ability costs {1} less to activate for each color of the creature it targets."
    private val perOther = "Equip {3}. This ability costs {1} less to activate for each other Equipment you control."
    private val zealot = Cards.invent("Dka Fix Zealot", "{R}{W}", "Creature — Human Soldier", "", "2/2")

    private fun Scenario.textOnStack(): String? = (state.stackItems.getValue(state.stack.single()).ability as? Ability.Activated)?.text

    // CR 113.10, 702.6a, 601.2f: an equip ability another card lent says the sentence changing its cost, on the permanent and on the Stack, and costs that much less
    @Test
    fun aBorrowedEquipAbilitySaysWhatChangesItsCost() {
        // each with the number of lands that pays for it: {3} less the other Equipment, {4} less two colors, {3} less no counters
        for ((index, case) in listOf(perOther to 2, perColor to 2, perCounter to 3,
            "Equip {3}. This ability costs {1} less to activate for each artifact creature you control." to 3).withIndex()) scenario(players = 3) {
            val (line, lands) = case
            val lender = Cards.invent("Dka Fix Lender $index", "{1}", "Artifact — Equipment", "Equipped creature gets +1/+0.\n$line")
            alice.battlefield(zealot, blade, spare, *Array(lands) { "Plains" })
            bob.graveyard(lender)
            assertEquals(listOf<String?>(null, line), activatedTexts(blade))
            alice.activates(blade, ability = 1, target = zealot)
            assertEquals<String?>(line, textOnStack())
            resolveAll()
            assertEquals(TargetRef.Object(card(zealot)), state.objOrThrow(card(blade)).attachedTo)
        }
    }

    // CR 113.10, 702.6a, 702.6d: of a card with two equip abilities each says its own line, whichever is printed first, on the permanent and on the Stack
    @Test
    fun eachOfTwoBorrowedEquipAbilitiesSaysItsOwnLine() {
        for ((index, lines) in listOf(listOf(perColor, "Equip legendary creature {1}"), listOf("Equip {1}", perOther), listOf(perColor, perOther)).withIndex())
            for (used in lines.indices) scenario {
                val lender = Cards.invent("Dka Fix Twofold $index", "{1}", "Artifact — Equipment", lines.joinToString("\n"))
                val hero = Cards.invent("Dka Fix Hero", "{1}{W}", "Legendary Creature — Human Soldier", "", "2/2")
                alice.battlefield(hero, blade, "Plains", "Plains", "Plains")
                bob.graveyard(lender)
                assertEquals(listOf<String?>(null) + lines, activatedTexts(blade))
                alice.activates(blade, ability = 1 + used, target = hero)
                assertEquals<String?>(lines[used], textOnStack())
            }
    }

    // CR 113.10, 611.2c, 702.6a: gained as an effect resolves, the lender's own equip ability says its line and the one an effect gave the lender only what it was given
    @Test
    fun anEquipAbilityAnEffectGaveTheLenderDoesntSayItsPrintedOnesLine() = scenario {
        val lender = Cards.invent("Dka Fix Gifted Blade", "{1}", "Artifact — Equipment", perOther)
        val smith = Cards.invent("Dka Fix Smith", "{3}", "Artifact", "Artifacts you control have equip {2}.")
        // "Target creature gains all activated abilities of target permanent until end of turn."
        val lending = Cards.define("Dka Fix Lending", CardDefinition(Layout.Normal, listOf(FaceDefinition("Dka Fix Lending", ManaCost.parse("{0}"), types = listOf(CardType.Instant),
            abilities = listOf(Ability.Spell(Instructions(
                targets = listOf("creature" to ObjectFilter.Type(CardType.Creature), "lender" to ObjectFilter.InZone(Zone.Battlefield)).map { (name, what) ->
                    TargetSlot(name, TargetKind.Objects(what), min = Value.Fixed(1), max = Value.Fixed(1)) },
                steps = listOf(Step.Do(Effect.ApplyMechanics(listOf(Mechanic.GainAbilitiesOf(Objects.Target("lender"), asResolved = true)),
                    Affected.Objects(Objects.Target("creature")), Duration.EndOfTurn))))))))))
        alice.battlefield(bear, mentor, lender, smith, "Plains")
        alice.hand(lending)
        alice.casts(lending, targets = listOf(bear, lender))
        resolveAll()
        assertEquals(listOf<String?>(perOther, "Equip {2}"), activatedTexts(bear))
        // {2}, less {1} for the Mentor
        alice.activates(bear, ability = 1, target = mentor)
        assertEquals<String?>("Equip {2}", textOnStack())
    }

    private val masks = Cards.invent("Dka Fix Masks", "{4}{B}{B}", "Legendary Creature — Shapeshifter Spirit", """
        When Dka Fix Masks enters, exile up to one other target creature.
        Pay 1 life: Choose a creature card exiled with Dka Fix Masks.
        Dka Fix Masks has all activated and triggered abilities of the last chosen card.
    """.trimIndent(), "6/6")
    private val warden = Cards.invent("Dka Fix Warden", "{1}{W}", "Creature — Human Soldier", "Ward {2}", "2/2")
    private val lifter = Cards.invent("Dka Fix Veil Lifter", "{2}{B}", "Enchantment",
        "Creatures your opponents control can be the targets of spells and abilities as though they didn't have hexproof. Ward abilities of those creatures don't trigger.")
    private val jolt = Cards.invent("Dka Fix Jolt", "{0}", "Instant", "Dka Fix Jolt deals 2 damage to target creature.")

    // CR 702.21a: the ward ability gained with a card's triggered abilities is a ward ability: it triggers, and doesn't where those don't
    @Test
    fun aBorrowedWardAbilityIsAWardAbility() {
        for (lifted in listOf(false, true)) scenario(players = 3) {
            alice.hand(masks)
            // her own, so that its ward isn't in the way
            alice.battlefield(warden)
            carol.hand(jolt)
            if (lifted) carol.battlefield(lifter)
            alice.castsWithoutCosts(masks)
            playOut(warden)
            expect { warden.zone shouldBe Zone.Exile }
            alice.activates(masks)
            playOut(warden)
            val ward = view()[card(masks)]!!.characteristics!!.abilities.mapNotNull { it.ability as? Ability.Triggered }.last()
            assertEquals("Ward {2}", ward.text)
            alice.passes()
            bob.passes()
            carol.casts(jolt, target = masks)
            assertEquals(if (lifted) 1 else 2, state.stack.size)
        }
    }

    private val throng = Cards.invent("Dka Fix Throng", "{3}{R}", "Creature — Human Warrior", "Myriad", "3/3")

    // CR 702.116a, 608.2d: a keyword's line doesn't say what may be done: the question does
    @Test
    fun aBorrowedMyriadAbilityAsksInPlainWords() = scenario(players = 3) {
        players.forEach { it.library("Island", "Island", "Island") }
        alice.hand(masks)
        alice.battlefield(throng)
        alice.castsWithoutCosts(masks)
        playOut(throng)
        alice.activates(masks)
        playOut(throng)
        advanceTo(TurnStep.PrecombatMain, turn = 4)
        advanceTo(TurnStep.DeclareAttackers)
        alice.attacks(masks, defender = "bob")
        allPass()
        assertTrue(decision<Decision.May>().text.startsWith("You may: "), decision<Decision.May>().text)
    }
}
