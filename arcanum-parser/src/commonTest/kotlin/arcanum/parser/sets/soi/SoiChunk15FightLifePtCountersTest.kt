package arcanum.parser.sets.soi

import arcanum.api.Ability
import arcanum.api.Color
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.TargetSlot
import arcanum.api.TokenSpec
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 15: a fight between blockers (CR 701.14), abilities and bonuses given to groups (CR 613.1f, 613.4c), life
 * gained and lost, and +1/+1 counters (CR 122). The test cards are invented (D15).
 */
class SoiChunk15FightLifePtCountersTest {
    private val vampire = sub("Vampire")
    private val human = sub("Human")
    private val spirit = sub("Spirit")
    private val flyingSpirit: TokenSpec = creatureToken("Spirit", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Flying))

    // CR 701.14a, 509.1g (blocking creature), 115.3: two different blocking creatures
    @Test
    fun strifeInTheShieldwall() = card(
        name = "Strife in the Shieldwall",
        cost = "{3}{R}{R}",
        type = "Instant",
        text = "Target blocking creature fights another target blocking creature.",
    ) parsesTo abilities(
        spell(
            doing(Effect.Fight(target("creature"), target("other creature"))),
            targets = listOf(
                slot("creature", and(ObjectFilter.HasStatus(Status.Blocking), creature)),
                TargetSlot("other creature", TargetKind.Objects(and(ObjectFilter.HasStatus(Status.Blocking), creature)), min = n(1), max = n(1),
                    distinctFrom = listOf("creature")),
            ),
        ),
    )

    // CR 613.1f, 702.118 (skulk), 611.2c
    @Test
    fun slipBetweenLanterns() = card(
        name = "Slip Between Lanterns",
        cost = "{2}{B}",
        type = "Enchantment",
        text = """
            Creatures you control have skulk. (They can't be blocked by creatures with greater power.)
            {4}{W}: Creatures you control get +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Skulk), affects = Objects.Each(creatureYouControl)),
        activated(cost(mana("{4}{W}")), pump(Objects.Each(creatureYouControl), 1, 1)),
    )

    // CR 613.1f, 605.1a
    @Test
    fun runedDolmenRite() = card(
        name = "Runed Dolmen Rite",
        cost = "{1}{G}",
        type = "Enchantment",
        text = "Creatures you control have \"{T}: Add one mana of any color.\"",
    ) parsesTo abilities(
        static(has(activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1))), Players.You)))), affects = Objects.Each(creatureYouControl)),
    )

    // CR 702.35a, 108.3 (own)
    @Test
    fun scarletGorgemaw() = card(
        name = "Scarlet Gorgemaw",
        cost = "{R}",
        type = "Creature — Vampire Berserker",
        pt = "2/1",
        text = "Each Vampire creature card you own that isn't on the battlefield has madness. The madness cost is equal to its mana cost. " +
            "(If you discard a card with madness, discard it into exile. When you do, cast it for its madness cost or put it into your graveyard.)",
    ) parsesTo abilities(
        static(has(Keyword.Madness(cost(CostPart.ItsManaCost))),
            affects = Objects.Each(and(vampire, creature, ObjectFilter.OwnedBy(PlayerFilter.You), not(inZone(Zone.Battlefield))))),
    )

    // CR 603.4
    @Test
    fun tinctureShade() = card(
        name = "Tincture Shade",
        cost = "{3}{W}",
        type = "Creature — Spirit",
        pt = "2/3",
        text = """
            Flying
            When this creature enters, if you control another Spirit, you gain 3 life.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, gainLife(3), interveningIf = Condition.Exists(and(another, spirit, you), atLeast = 1)),
    )

    // CR 603.6a, 111.4
    @Test
    fun drownedMarshCavalry() = card(
        name = "Drowned Marsh Cavalry",
        cost = "{5}{W}{W}",
        type = "Creature — Spirit Knight",
        pt = "4/4",
        text = """
            Flying
            Whenever another Spirit you control enters, you gain 2 life.
            {3}{W}: Create a 1/1 white Spirit creature token with flying.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(enters(and(another, spirit, you)), gainLife(2)),
        activated(cost(mana("{3}{W}")), create(flyingSpirit)),
    )

    // CR 701.21a, 205.3g (Clue is an artifact type)
    @Test
    fun barrowBurrower() = card(
        name = "Barrow Burrower",
        cost = "{2}{G}",
        type = "Creature — Mole Beast",
        pt = "2/4",
        text = "Whenever you sacrifice a Clue, you gain 3 life.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Sacrifice(and(sub("Clue"), you))), gainLife(3)),
    )

    // CR 700.2b, 104.3e
    @Test
    fun dreadOfThirteen() {
        val eachAtThirteenLoses = doing(Effect.LoseGame(Players.Each(PlayerFilter.Life(Comparison.Equal, n(13)))))
        card(
            name = "Dread of Thirteen",
            cost = "{3}{B}",
            type = "Enchantment",
            text = """
                At the beginning of your upkeep, choose one —
                • Each player with exactly 13 life loses the game, then each player gains 1 life.
                • Each player with exactly 13 life loses the game, then each player loses 1 life.
            """,
        ) parsesTo abilities(
            Ability.Triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), Instructions(modes = modes(
                mode(eachAtThirteenLoses, gainLife(1, Players.Each(PlayerFilter.Any))),
                mode(eachAtThirteenLoses, loseLife(1, Players.Each(PlayerFilter.Any))),
            ))),
        )
    }

    // CR 613.1f, 613.4c, 111.1
    @Test
    fun sleeplessVigil() = card(
        name = "Sleepless Vigil",
        cost = "{1}{W}{W}",
        type = "Enchantment",
        text = "Nontoken creatures you control get +1/+1 and have vigilance.",
    ) parsesTo abilities(
        static(pt(1, 1), has(Keyword.Vigilance), affects = Objects.Each(and(not(token), creature, you))),
    )

    // CR 613.4c; CR 113.6m: an ability that moves this card out of the graveyard functions there, which the model needn't state
    @Test
    fun alchemistsPatchwork() = card(
        name = "Alchemist's Patchwork",
        cost = "{3}{U}{U}",
        type = "Creature — Zombie Horror",
        pt = "7/7",
        text = """
            Flying
            This creature gets -1/-1 for each card in your hand.
            {3}{U}, Discard three cards: Return this card from your graveyard to the battlefield tapped.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.ModifyPowerToughness(Value.Times(Value.HandSize(Players.You), -1), Value.Times(Value.HandSize(Players.You), -1))),
        activated(cost(mana("{3}{U}"), CostPart.Discard(CostObjects.Choose(cardFilter, count = n(3)))),
            move(Objects.Self, Zone.Battlefield, tapped = true, postBind = "returned")),
    )

    // CR 702.8a, 613.1f, 613.4c
    @Test
    fun howlsOfTheDenwood() = card(
        name = "Howls of the Denwood",
        cost = "{2}{G}",
        type = "Enchantment",
        text = """
            Flash
            Each creature you control that's a Wolf or a Werewolf gets +1/+1 and has trample.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        static(pt(1, 1), has(Keyword.Trample), affects = Objects.Each(and(creature, you, or(sub("Wolf"), sub("Werewolf"))))),
    )

    // CR 613.4c, 301.5: attached or not
    @Test
    fun zealousCatharInquisitor() = card(
        name = "Zealous Cathar Inquisitor",
        cost = "{2}{W}",
        type = "Creature — Human Cleric",
        pt = "2/3",
        text = "This creature gets +1/+0 for each Equipment you control.",
    ) parsesTo abilities(
        static(Mechanic.ModifyPowerToughness(count(and(equipment, you)), n(0))),
    )

    // CR 602.1a, 122.1a
    @Test
    fun spoiledHeiress() = card(
        name = "Spoiled Heiress",
        cost = "{B}",
        type = "Creature — Vampire Noble",
        pt = "1/1",
        text = """
            Lifelink
            {2}, Sacrifice a creature: Put a +1/+1 counter on each Vampire you control.
        """,
    ) parsesTo abilities(
        Keyword.Lifelink,
        activated(cost(mana("{2}"), sacrificeA(creature)), counters(Objects.Each(and(vampire, you)))),
    )

    // CR 602.1a, 122.1a
    @Test
    fun batwingDreadknight() = card(
        name = "Batwing Dreadknight",
        cost = "{3}{B}{B}",
        type = "Creature — Vampire Knight",
        pt = "3/3",
        text = """
            Flying
            {2}{B}, Discard a card: Put two +1/+1 counters on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{2}{B}"), discardACard), counters(Objects.Self, 2)),
    )

    // CR 118.12 (if you do), 205.1b (in addition: Vampire is added and nothing replaced), 611.2a (no stated duration: it lasts)
    @Test
    fun ilvanaRousedForBattle() {
        val thatCreature = Objects.EventObject(EventRole.After)
        card(
            name = "Ilvana, Roused for Battle",
            cost = "{1}{B}{R}",
            type = "Legendary Creature — Vampire Knight",
            pt = "3/3",
            text = """
                Flying
                Whenever another creature you control enters, you may discard a card. If you do, put a +1/+1 counter on that creature, it gains haste until end of turn, and it becomes a Vampire in addition to its other types.
            """,
        ) parsesTo abilities(
            Keyword.Flying,
            triggered(enters(and(another, creature, you)),
                Step.Pay(cost = cost(discardACard), payer = Players.You, bind = "paid"),
                ifThen(Condition.Did("paid"),
                    counters(thatCreature),
                    gains(thatCreature, Keyword.Haste),
                    doing(Effect.ApplyMechanics(
                        listOf(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("Vampire"))), replaceTypes = false, replaceSubtypes = false)),
                        arcanum.api.Affected.Objects(thatCreature), arcanum.api.Duration.Indefinitely)),
                )),
        )
    }

    // CR 601.2i, 603.2
    @Test
    fun emberManeHound() = card(
        name = "Ember-Mane Hound",
        cost = "{3}{R}",
        type = "Creature — Elemental Dog",
        pt = "2/3",
        text = """
            Trample
            Whenever you cast an instant or sorcery spell, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(youCast(or(instant, sorcery)), counters(Objects.Self)),
    )

    // CR 603.3d, 115.1
    @Test
    fun bloodhallMentor() = card(
        name = "Bloodhall Mentor",
        cost = "{3}{B}",
        type = "Creature — Vampire Soldier",
        pt = "4/2",
        text = "When this creature enters, put a +1/+1 counter on another target Vampire you control.",
    ) parsesTo abilities(
        triggered(entersSelf, counters(target("Vampire")), targets = listOf(slot("Vampire", and(another, vampire, you)))),
    )

    // CR 603.6a, 122.1a
    @Test
    fun sigardasAdjutant() = card(
        name = "Sigarda's Adjutant",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "1/1",
        text = """
            When this creature enters, put a +1/+1 counter on each other Human you control.
            Whenever another Human you control enters, put a +1/+1 counter on this creature.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, counters(Objects.Each(and(another, human, you)))),
        triggered(enters(and(another, human, you)), counters(Objects.Self)),
    )
}
