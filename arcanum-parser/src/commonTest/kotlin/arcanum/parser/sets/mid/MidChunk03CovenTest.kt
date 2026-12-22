package arcanum.parser.sets.mid

import arcanum.api.Ability
import arcanum.api.ActivationRules
import arcanum.api.Timing
import arcanum.parser.cube.parsesTo
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.TargetKind
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import kotlin.test.Test

/** MID chunk 03: Coven (CR 207.2c, an ability word: three or more creatures you control with different powers). Invented names, the real cards' oracle text. */
class MidChunk03CovenTest {
    private val enchantCreature = Keyword.Enchant(TargetKind.Objects(creature))
    private fun covenRules(): ActivationRules = ActivationRules(timing = Timing.Any, activatedBy = PlayerFilter.You, condition = coven)
    private fun enterWithX() = Ability.Static(listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
        modify = listOf(Modification.EntersWithCounters(p1p1, Value.CastX(Objects.Self))))), affects = Affected.Objects(Objects.Self))
    private val human = creatureToken("Human", listOf(Color.White), 1, 1)

    // CR 615.1 (prevention of damage dealt by the enchanted creature only), 702.3 (defender), 303.4, 602.5b (activate only if), 406.1 (exile)
    @Test
    fun candletrapCovenAura() = card(
        name = "Candlesnuffer", cost = "{W}", type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has defender.
            Prevent all combat damage that would be dealt by enchanted creature.
            Coven — {2}{W}, Sacrifice this Aura: Exile enchanted creature. Activate only if you control three or more creatures with different powers.
        """,
    ) parsesTo abilities(
        enchantCreature,
        static(has(Keyword.Defender), affects = enchanted),
        static(Mechanic.Prevention(EventPattern.Damage(ObjectFilter.Is(enchanted), RecipientFilter(objects = ObjectFilter.Any, players = PlayerFilter.Any), combat = true))),
        Ability.Activated(Cost(listOf(mana("{2}{W}"), sacrificeSelf)), Instructions(steps = listOf(doing(Effect.Move(enchanted, Destination(Zone.Exile))))),
            covenRules(), abilityWord = "Coven"),
    )

    // CR 702.11d (hexproof from a color, the color chosen as it resolves), 509.1b (can't be blocked by), 608.2c (the same color in both)
    @Test
    fun sungoldSentinelChoosesAColor() = card(
        name = "Sungold Lookout", cost = "{1}{W}", type = "Creature — Human Soldier", pt = "3/2",
        text = """
            Whenever this creature enters or attacks, exile up to one target card from a graveyard.
            Coven — {1}{W}: Choose a color. This creature gains hexproof from that color until end of turn and can't be blocked by creatures of that color this turn. Activate only if you control three or more creatures with different powers.
        """,
    ) parsesTo abilities(
        triggered(entersOrAttacksSelf, doing(Effect.Move(target("card"), Destination(Zone.Exile), postBind = "exiled")),
            targets = listOf(slot("card", and(ObjectFilter.Category(ObjectCategory.Card), ObjectFilter.InZone(Zone.Graveyard)), min = 0))),
        Ability.Activated(Cost(listOf(mana("{1}{W}"))), Instructions(steps = listOf(
            Step.Choose(Choice.Color(), bind = "color", chooser = Players.You),
            untilEndOfTurn(Objects.Self, Mechanic.GainAbilities(listOf(Keyword.HexproofFrom(ObjectFilter.OfColor(ColorRef.Chosen("color")))))),
            untilEndOfTurn(Objects.Self, Mechanic.CantBeBlockedBy(and(creature, ObjectFilter.OfColor(ColorRef.Chosen("color"))))))),
            covenRules(), abilityWord = "Coven"),
    )

    // CR 712 (transform), 602.5b, 701.23 (search, reveal)
    @Test
    fun ambitiousFarmhandTransforms() = cardFaces(Layout.Transform,
        card(
            name = "Eager Tiller", cost = "{1}{W}", type = "Creature — Human Peasant", pt = "1/1",
            text = """
                When this creature enters, you may search your library for a basic Plains card, reveal it, put it into your hand, then shuffle.
                Coven — {1}{W}{W}: Transform this creature. Activate only if you control three or more creatures with different powers.
            """,
        ) to abilities(
            triggered(entersSelf, Step.May(listOf(search(and(ObjectFilter.Super(arcanum.api.Supertype.Basic), sub("Plains")), reveal = true),
                move(Objects.Bound("found"), Zone.Hand), shuffle), Players.You)),
            Ability.Activated(Cost(listOf(mana("{1}{W}{W}"))), Instructions(steps = listOf(transformSelf)), covenRules(), abilityWord = "Coven"),
        ),
        card(
            name = "Veteran Tiller", cost = null, type = "Creature — Human Knight", text = "Lifelink", pt = "3/3", colorIndicator = "W",
        ) to abilities(Keyword.Lifelink),
    )

    // CR 701.20b (look at the top card any time), 305.2 and 601.3 (play lands, cast creature spells from the library top)
    @Test
    fun augurOfAutumn() = card(
        name = "Seer of Dusk", cost = "{1}{G}{G}", type = "Creature — Human Druid", pt = "2/3",
        text = """
            You may look at the top card of your library any time.
            You may play lands from the top of your library.
            Coven — As long as you control three or more creatures with different powers, you may cast creature spells from the top of your library.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.MayLookAt(Objects.LibraryCards(Players.You, Value.Fixed(1), fromTop = true))), affects = Affected.Players(Players.You)),
        Ability.Static(listOf(Mechanic.MayPlay(Zone.Library, PlayKind.Play, topOnly = true, holder = PlayerFilter.You)),
            affects = Affected.Objects(Objects.Each(and(land, ObjectFilter.InZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You))))),
        Ability.Static(listOf(Mechanic.MayPlay(Zone.Library, topOnly = true, how = PlayKind.Cast, holder = PlayerFilter.You, resultingSpell = creature)),
            affects = Affected.Objects(Objects.Each(and(ObjectFilter.InZone(Zone.Library), ObjectFilter.OwnedBy(PlayerFilter.You)))),
            condition = coven, abilityWord = "Coven"),
    )

    // CR 603.4 (intervening if), 506.1 (beginning of combat), 613.1f (a keyword gained until end of turn)
    @Test
    fun covenCombatGainsKeywordOnSelf() {
        for ((name, cost, subtype, text, keyword) in listOf(
            Quint("Candleward Witch", "{1}{W}", "Human Warlock", "flying", Keyword.Flying),
            Quint("Candlefield Cavalry", "{4}{G}", "Human Knight", "trample", Keyword.Trample),
            Quint("Ritual Warden", "{2}{W}", "Human Soldier", "lifelink", Keyword.Lifelink))) {
            card(
                name = name, cost = cost, type = "Creature — $subtype", pt = "2/2",
                text = "Coven — At the beginning of combat on your turn, if you control three or more creatures with different powers, this creature gains $text until end of turn.",
            ) parsesTo abilities(
                triggered(beginningOfCombatOnYourTurn, gains(Objects.Self, keyword), interveningIf = coven, abilityWord = "Coven"),
            )
        }
    }
    private data class Quint(val a: String, val b: String, val c: String, val d: String, val e: Keyword)

    // CR 111.1 (token), 122.1 (counters), 107.3 (X), 603.4, 513.1 (end step)
    @Test
    fun contortionistTroupe() = card(
        name = "Writhing Troupe", cost = "{X}{G}", type = "Creature — Human", pt = "0/0",
        text = """
            This creature enters with X +1/+1 counters on it.
            Coven — At the beginning of your end step, if you control three or more creatures with different powers, put a +1/+1 counter on target creature you control.
        """,
    ) parsesTo abilities(
        enterWithX(),
        triggered(yourEndStep, counters(target("creature")), targets = listOf(slot("creature", creatureYouControl)), interveningIf = coven, abilityWord = "Coven"),
    )

    // CR 111.1 (token), 602.5b, 613.4c (+3/+3), 702.19 (trample)
    @Test
    fun dawnhartMentor() = card(
        name = "Dawnfield Mentor", cost = "{2}{G}", type = "Creature — Human Warlock", pt = "0/4",
        text = """
            When this creature enters, create a 1/1 white Human creature token.
            Coven — {5}{G}: Target creature you control gets +3/+3 and gains trample until end of turn. Activate only if you control three or more creatures with different powers.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, create(human)),
        Ability.Activated(Cost(listOf(mana("{5}{G}"))), Instructions(
            targets = listOf(slot("creature", creatureYouControl)),
            steps = listOf(untilEndOfTurn(target("creature"), pt(3, 3), Mechanic.GainAbilities(listOf(Keyword.Trample))))),
            covenRules(), abilityWord = "Coven"),
    )

    // CR 603.4, 506.1, 613.4c (+1/+0 to all your creatures)
    @Test
    fun dawnhartWardens() = card(
        name = "Dawnfield Wardens", cost = "{1}{G}{W}", type = "Creature — Human Warlock", pt = "3/3",
        text = """
            Vigilance
            Coven — At the beginning of combat on your turn, if you control three or more creatures with different powers, creatures you control get +1/+0 until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        triggered(beginningOfCombatOnYourTurn, untilEndOfTurn(Objects.Each(creatureYouControl), pt(1, 0)), interveningIf = coven, abilityWord = "Coven"),
    )

    // CR 701.14a (fight), 608.2c (the chosen creatures), 122.1
    @Test
    fun duelForDominance() = card(
        name = "Duel of Dominance", cost = "{1}{G}", type = "Instant",
        text = "Coven — Choose target creature you control and target creature you don't control. If you control three or more creatures with different powers, put a +1/+1 counter on the chosen creature you control. Then the chosen creatures fight each other. (Each deals damage equal to its power to the other.)",
    ) parsesTo abilities(
        Ability.Spell(Instructions(
            targets = listOf(slot("creature", creatureYouControl), slot("other creature", and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))))),
            steps = listOf(ifThen(coven, counters(target("creature"))), doing(Effect.Fight(target("creature"), target("other creature")))),
        ), abilityWord = "Coven"),
    )

    // CR 603.4, 506.1, 702.4 (double strike)
    @Test
    fun duelcraftTrainer() = card(
        name = "Duelhall Trainer", cost = "{3}{W}", type = "Creature — Human Soldier", pt = "3/3",
        text = """
            First strike
            Coven — At the beginning of combat on your turn, if you control three or more creatures with different powers, target creature you control gains double strike until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.FirstStrike,
        triggered(beginningOfCombatOnYourTurn, gains(target("creature"), Keyword.DoubleStrike), targets = listOf(slot("creature", creatureYouControl)),
            interveningIf = coven, abilityWord = "Coven"),
    )

    // CR 603.4, 506.1, 509.1b (can't be blocked by creatures with power 2 or less)
    @Test
    fun harvesttideSentry() = card(
        name = "Harvestfield Sentry", cost = "{1}{G}", type = "Creature — Human Warrior", pt = "3/1",
        text = "Coven — At the beginning of combat on your turn, if you control three or more creatures with different powers, this creature can't be blocked by creatures with power 2 or less this turn.",
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn, untilEndOfTurn(Objects.Self, Mechanic.CantBeBlockedBy(and(creature, power(Comparison.AtMost, 2)))),
            interveningIf = coven, abilityWord = "Coven"),
    )

    // CR 608.2c (a spell's abilities resolve in text order; "Then if" is checked after the pump), 121.1
    @Test
    fun mightOfTheOldWays() = card(
        name = "Strength of Old Roads", cost = "{1}{G}", type = "Instant",
        text = """
            Target creature gets +2/+2 until end of turn.
            Coven — Then if you control three or more creatures with different powers, draw a card.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(targets = listOf(slot("creature", creature)), steps = listOf(untilEndOfTurn(target("creature"), pt(2, 2))))),
        Ability.Spell(Instructions(steps = listOf(ifThen(coven, draw(1)))), abilityWord = "Coven"),
    )

    // CR 608.2c, 614.1a (instead): the +2/+1 replaces the +1/+1 when Coven holds, checked as the spell resolves
    @Test
    fun ritualOfHope() = card(
        name = "Rite of Hope", cost = "{1}{W}", type = "Instant",
        text = """
            Creatures you control get +1/+1 until end of turn.
            Coven — If you control three or more creatures with different powers, creatures you control get +2/+1 until end of turn instead.
        """,
    ) parsesTo abilities(
        Ability.Spell(Instructions(steps = listOf(ifThen(coven, untilEndOfTurn(Objects.Each(creatureYouControl), pt(2, 1)),
            otherwise = listOf(untilEndOfTurn(Objects.Each(creatureYouControl), pt(1, 1)))))),
            abilityWord = "Coven"),
    )

    // CR 613.4c (a static +1/+1 to Humans you control), 701.20 (look at the top five), 603.4
    @Test
    fun sigardaChampionOfLight() = card(
        name = "Seraphine, Dawn Champion", cost = "{1}{G}{W}{W}", type = "Legendary Creature — Angel", pt = "4/4",
        text = """
            Flying, trample
            Humans you control get +1/+1.
            Coven — Whenever Seraphine attacks, if you control three or more creatures with different powers, look at the top five cards of your library. You may reveal a Human creature card from among them and put it into your hand. Put the rest on the bottom of your library in a random order.
        """,
    ) parsesTo abilities(
        Keyword.Flying, Keyword.Trample,
        static(pt(1, 1), affects = Objects.Each(and(sub("Human"), you))),
        triggered(attacksSelf,
            doing(Effect.LookAt(Objects.LibraryCards(Players.You, n(5), fromTop = true), Players.You, bind = "seen")),
            Step.Choose(Choice.Objects(and(sub("Human"), creature), n(0), n(1), from = Objects.Bound("seen")), bind = "chosen", chooser = Players.You),
            doing(Effect.Reveal(Objects.Bound("chosen"))), move(Objects.Bound("chosen"), Zone.Hand),
            doing(Effect.Move(Objects.Except(Objects.Bound("seen"), Objects.Bound("chosen")), Destination(Zone.Library, libraryPosition = -1, randomOrder = true))),
            interveningIf = coven, abilityWord = "Coven"),
    )
}
