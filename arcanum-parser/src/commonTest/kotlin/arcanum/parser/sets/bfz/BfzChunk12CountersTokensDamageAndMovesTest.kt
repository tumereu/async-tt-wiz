package arcanum.parser.sets.bfz

import arcanum.api.Choice
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Destination
import arcanum.api.Effect
import arcanum.api.EventRole
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Players
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/*
 * BFZ chunk 12: a block restriction, a counterspell, tokens, damage by count and divided, life, and cards moved between the battlefield, exile and
 * the graveyard.
 */
class BfzChunk12CountersTokensDamageAndMovesTest {
    // CR 509.1b: only a blocker that is both an Eldrazi and a Scion is kept out
    @Test
    fun korCastigator() = card(
        name = "Castigator of Sejiri",
        cost = "{1}{W}",
        type = "Creature — Kor Wizard Ally",
        pt = "3/1",
        text = """
            This creature can't be blocked by Eldrazi Scions.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(and(sub("Eldrazi"), sub("Scion")))),
    )

    // CR 701.6a
    @Test
    fun dispel() = card(
        name = "Hush the Cant",
        cost = "{U}",
        type = "Instant",
        text = """
            Counter target instant spell.
        """,
    ) parsesTo abilities(
        spell(doing(Effect.Counter(target("spell"))), targets = listOf(slot("spell", and(instant, spellFilter)))),
    )

    // CR 700.4, 111.4
    @Test
    fun carrierThrall() = card(
        name = "Thrall of the Couriers",
        cost = "{1}{B}",
        type = "Creature — Vampire",
        pt = "2/1",
        text = """
            When this creature dies, create a 1/1 colorless Eldrazi Scion creature token. It has "Sacrifice this token: Add {C}." ({C} represents colorless mana.)
        """,
    ) parsesTo abilities(
        triggered(diesSelf, create(eldraziScion)),
    )

    // CR 601.2i, 603.2, 105.2c (a colorless token)
    @Test
    fun desolationTwin() = card(
        name = "Twin of the Wastes",
        cost = "{10}",
        type = "Creature — Eldrazi",
        pt = "10/10",
        text = """
            When you cast this spell, create a 10/10 colorless Eldrazi creature token.
        """,
    ) parsesTo abilities(
        triggered(youCastThis, create(creatureToken("Eldrazi", emptyList(), 10, 10))),
    )

    // CR 120.1, 608.2h
    @Test
    fun outnumber() = card(
        name = "Outmatched by Many",
        cost = "{R}",
        type = "Instant",
        text = """
            Outmatched by Many deals damage to target creature equal to the number of creatures you control.
        """,
    ) parsesTo abilities(
        spell(damage(count(creatureYouControl), toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 601.2d, 115.1
    @Test
    fun roilsRetribution() = card(
        name = "Retribution of the Roil",
        cost = "{3}{W}{W}",
        type = "Instant",
        text = """
            Retribution of the Roil deals 5 damage divided as you choose among any number of target attacking or blocking creatures.
        """,
    ) parsesTo abilities(
        spell(
            damage(Value.DividedShare, toObjects(target("creatures"))),
            targets = listOf(slot("creatures", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature), min = 0, max = null).copy(divided = n(5))),
        ),
    )

    // CR 602.1a, 115.4
    @Test
    fun valakutInvoker() = card(
        name = "Invoker of the Volcano",
        cost = "{2}{R}",
        type = "Creature — Human Shaman",
        pt = "2/3",
        text = """
            {8}: This creature deals 3 damage to any target.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{8}")), damage(3, toAny), targets = listOf(anyTarget)),
    )

    // CR 602.1a, 119.3
    @Test
    fun stoneHavenMedic() = card(
        name = "Medic of the Stone Refuge",
        cost = "{1}{W}",
        type = "Creature — Kor Cleric",
        pt = "1/3",
        text = """
            {W}, {T}: You gain 1 life.
        """,
    ) parsesTo abilities(
        activated(cost(mana("{W}"), tap), gainLife(1)),
    )

    // CR 603.6a, 610.3
    @Test
    fun alignedHedronNetwork() = card(
        name = "Hedron Network in Line",
        cost = "{4}",
        type = "Artifact",
        text = """
            When this artifact enters, exile all creatures with power 5 or greater until this artifact leaves the battlefield. (Those creatures return under their owners' control.)
        """,
    ) parsesTo abilities(
        triggered(
            entersSelf,
            doing(Effect.Move(Objects.Each(and(creature, power(Comparison.AtLeast, 5))), Destination(Zone.Exile), untilLeaves = Objects.Self, postBind = "exiled")),
        ),
    )

    // CR 113.6m (it works from the graveyard), 602.5d, 701.21a
    @Test
    fun deathlessBehemoth() = card(
        name = "Behemoth Past Death",
        cost = "{6}",
        type = "Creature — Eldrazi",
        pt = "6/6",
        text = """
            Vigilance
            Sacrifice two Eldrazi Scions: Return this card from your graveyard to your hand. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance,
        activated(
            cost(CostPart.Sacrifice(CostObjects.Choose(and(sub("Eldrazi"), sub("Scion")), count = n(2)))),
            move(Objects.Self, Zone.Hand),
            rules = asSorcery,
            functionsIn = listOf(Zone.Graveyard),
        ),
    )

    // CR 603.5, 603.6c, 603.3d ("if you do" is no second trigger: the target is chosen as the ability goes on the Stack)
    @Test
    fun greenwardenOfMurasa() = card(
        name = "Warden of Green Murasa",
        cost = "{4}{G}{G}",
        type = "Creature — Elemental",
        pt = "5/4",
        text = """
            When this creature enters, you may return target card from your graveyard to your hand.
            When this creature dies, you may exile it. If you do, return target card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, Step.May(listOf(move(target("card"), Zone.Hand)), player = Players.You), targets = listOf(slot("card", inYourGraveyard(cardFilter)))),
        triggered(
            diesSelf,
            Step.Pay(cost(CostPart.Exile(CostObjects.These(Objects.EventObject(EventRole.After)), from = Zone.Graveyard)), payer = Players.You, bind = "paid"),
            ifThen(Condition.Did("paid"), move(target("card"), Zone.Hand)),
            targets = listOf(slot("card", inYourGraveyard(cardFilter))),
        ),
    )

    // CR 601.2c (the limit is on the targets together), 202.3
    @Test
    fun marchFromTheTomb() = card(
        name = "March out of the Tomb",
        cost = "{3}{W}{B}",
        type = "Sorcery",
        text = """
            Return any number of target Ally creature cards with total mana value 8 or less from your graveyard to the battlefield.
        """,
    ) parsesTo abilities(
        spell(
            move(target("cards"), Zone.Battlefield),
            targets = listOf(slot("cards", inYourGraveyard(sub("Ally"), creature), min = 0, max = null)
                .copy(totalAtMost = Choice.TotalLimit(NumericProperty.ManaValue, n(8)))),
        ),
    )

    // CR 115.1, 110.1 (any permanent, lands too)
    @Test
    fun scourFromExistence() = card(
        name = "Scoured from Being",
        cost = "{7}",
        type = "Instant",
        text = """
            Exile target permanent.
        """,
    ) parsesTo abilities(
        spell(move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", permanentFilter))),
    )
}
