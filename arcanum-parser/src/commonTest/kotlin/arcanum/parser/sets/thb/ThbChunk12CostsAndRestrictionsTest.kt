package arcanum.parser.sets.thb

import arcanum.api.*
import arcanum.parser.cube.*
import kotlin.test.Test

/** Chunk 12: mana abilities, additional costs, cost changes and "can't" statics. The invented names carry the oracle text of the real cards. */
class ThbChunk12CostsAndRestrictionsTest {
    private val selfCostChange = { change: CostChange -> Mechanic.CostChange(ObjectFilter.Is(Objects.Self), change) }
    private fun colorless(mana: String): Step = doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(mana)!!)), Players.You))
    private fun anyColour(amount: Int): Step = doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(amount))), Players.You))
    private val power4 = Condition.Exists(and(creature, power(Comparison.AtLeast, 4), you), atLeast = 1)

    // CR 106.6: the restriction on how the mana is spent; CR 301.5: "equipped creatures" are all creatures with an Equipment attached
    @Test
    fun artisanOfWonders() = card(
        name = "Tinker of Marvels", cost = "{1}{U}{R}", type = "Legendary Creature — Merfolk Artificer", pt = "2/4",
        text = """
            {T}: Add {C}{C}. Spend this mana only to cast artifact spells or activate abilities of artifacts.
            Equipped creatures you control have flying and haste.
        """,
    ) parsesTo abilities(
        activated(cost(tap), doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{C}{C}")!!),
            restriction = or(and(spellFilter, artifact), ObjectFilter.AbilityOf(kind = AbilityKind.Activated, source = and(artifact, permanentFilter)))), Players.You))),
        static(has(Keyword.Flying, Keyword.Haste), affects = Objects.Each(and(ObjectFilter.Attached(attachments = equipment), creature, you))),
    )

    // CR 701.23a, 101.4: the audit's doubt about "together" was a false alarm: one search for each player, as the same wording reads on other cards
    @Test
    fun landOfRuin() = card(
        name = "Plain of Ruin", cost = null, type = "Land",
        text = """
            {T}: Add {C}.
            {2}, {T}, Sacrifice this land: Destroy target nonbasic land an opponent controls. Each player searches their library for a basic land card, puts it onto the battlefield, then shuffles.
        """,
    ) parsesTo abilities(
        activated(cost(tap), colorless("{C}")),
        activated(cost(mana("{2}"), tap, sacrificeSelf),
            destroy(target("land")),
            Step.ForEach(Each.Players(Players.Each(PlayerFilter.Any)), "player", listOf(
                doing(Effect.Search(Players.Bound("player"), basicLand(), max = n(1), zones = listOf(Zone.Library), bind = "found", searcher = Players.Bound("player"))),
                move(Objects.Bound("found"), Zone.Battlefield),
                doing(Effect.Shuffle(Players.Bound("player")))), together = true),
            targets = listOf(slot("land", and(not(ObjectFilter.Super(Supertype.Basic)), land, opponents)))),
    )

    // CR 106.1, 605.1a; audit false alarm: two mana of "any one color" is one colour chosen for both (Choose(2), not a combination)
    @Test
    fun caryatidOfTheGrove() = card(
        name = "Verdant Caryatid", cost = "{1}{G}", type = "Creature — Plant", pt = "1/1",
        text = "{T}: Add one mana of any color. If you control a creature with power 4 or greater, add two mana of any one color instead.",
    ) parsesTo abilities(
        activated(cost(tap), Step.If(power4, then = listOf(anyColour(2)), otherwise = listOf(anyColour(1)))),
    )

    // CR 506.4, 701.4 (remove from combat), 605.1a: the mana ability and the second ability are separate abilities
    @Test
    fun labyrinthOfTheDeep() = card(
        name = "Warren of Echoes", cost = null, type = "Land",
        text = """
            {T}: Add {C}.
            {4}, {T}: Remove target attacking or blocking creature from combat.
        """,
    ) parsesTo abilities(
        activated(cost(tap), colorless("{C}")),
        activated(cost(mana("{4}"), tap), doing(Effect.RemoveFromCombat(target("creature"))),
            targets = listOf(slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature)))),
    )

    // CR 605.1a: a mana ability that costs mana
    @Test
    fun shoresOfTheUnknown() = card(
        name = "Strange Strand", cost = null, type = "Land",
        text = """
            {T}: Add {C}.
            {1}, {T}: Add one mana of any color.
        """,
    ) parsesTo abilities(
        activated(cost(tap), colorless("{C}")),
        activated(cost(mana("{1}"), tap), anyColour(1)),
    )

    // CR 118.8, 601.2b: the sacrifice is paid as the spell is cast
    @Test
    fun flareOfSacrifice() = card(
        name = "Burning Tribute", cost = "{2}{R}", type = "Instant",
        text = """
            As an additional cost to cast this spell, sacrifice a creature or enchantment.
            Burning Tribute deals 5 damage to target creature.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.AdditionalCost(cost = Cost(listOf(CostPart.Sacrifice(CostObjects.Choose(or(creature, enchantment), count = n(1))))))),
            affects = Affected.Objects(Objects.Self)),
        spell(damage(5, toObjects(target("creature"))), targets = listOf(slot("creature", creature))),
    )

    // CR 118.8, 601.2b: the discard is paid as the spell is cast
    @Test
    fun possibilityOfDiscard() = card(
        name = "Chance of Fortune", cost = "{1}{R}", type = "Instant",
        text = """
            As an additional cost to cast this spell, discard a card.
            Draw two cards.
        """,
    ) parsesTo abilities(
        Ability.Static(listOf(Mechanic.AdditionalCost(cost = Cost(listOf(discardACard)))), affects = Affected.Objects(Objects.Self)),
        spell(draw(2)),
    )

    // CR 508.1d-style restriction (a creature can't be declared as an attacker while the condition fails), CR 506.3
    @Test
    fun wardenOfTheChain() = card(
        name = "Gaoler of Fetters", cost = "{1}{R}{G}", type = "Creature — Minotaur Warrior", pt = "4/4",
        text = """
            Trample
            This creature can't attack unless you control another creature with power 4 or greater.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        static(Mechanic.CantAttack(), condition = Condition.Not(Condition.Exists(and(another, creature, power(Comparison.AtLeast, 4), you), atLeast = 1))),
    )

    // CR 509.1b, 303.4: "enchanted creatures" are creatures with an Aura attached; "enchantment creatures" are a second alternative,
    // not a further restriction on the first (the audit found the second read as part of the Aura condition)
    @Test
    fun templeBurglar() = card(
        name = "Shrine Burglar", cost = "{1}{B}", type = "Creature — Human Rogue", pt = "2/2",
        text = "This creature can't be blocked by enchanted creatures or enchantment creatures.",
    ) parsesTo abilities(
        static(Mechanic.CantBeBlockedBy(or(and(creature, ObjectFilter.Attached(attachments = sub("Aura"))), and(enchantment, creature)))),
    )

    // CR 101.2, 614.17 (cant be countered), 205.1a; the land becomes an enchantment-counting creature and stays a land (CR 205.1b)
    @Test
    fun spinnerOfDestiny() = card(
        name = "Weaver of Fates", cost = "{1}{G}", type = "Enchantment Creature — Human", pt = "2/3",
        text = """
            Creature and enchantment spells you control can't be countered.
            {3}{G}: Target land you control becomes an X/X Elemental creature with trample and haste until end of turn, where X is the number of enchantments you control. It's still a land.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantBeCountered, affects = Objects.Each(and(or(creature, enchantment), spellFilter, you))),
        activated(cost(mana("{3}{G}")),
            untilEndOfTurn(target("land"),
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
                Mechanic.SetPowerToughness(count(and(enchantment, you)), count(and(enchantment, you))), has(Keyword.Trample, Keyword.Haste)),
            targets = listOf(slot("land", and(land, you)))),
    )

    // CR 614.17 (can't enter), 112.6 (functions on the battlefield), 601.2 (casting from a zone); players can't cast from graveyards
    @Test
    fun houndOfTheDead() = card(
        name = "Warden of Tombs", cost = "{1}{W}{B}", type = "Legendary Creature — Dog", pt = "3/3",
        text = """
            Vigilance, menace, lifelink
            Creature cards in graveyards can't enter the battlefield.
            Players can't cast spells from graveyards.
        """,
    ) parsesTo abilities(
        Keyword.Vigilance, Keyword.Menace, Keyword.Lifelink,
        static(Mechanic.CantEnterBattlefield, affects = Objects.Each(and(creature, inZone(Zone.Graveyard)))),
        Ability.Static(listOf(Mechanic.CantCast(and(spellFilter, inZone(Zone.Graveyard)))), affects = Affected.Players(Players.Each(PlayerFilter.Any))),
    )

    // CR 601.2f, 700.5: the reduction is the devotion, counted as the cost is determined
    @Test
    fun chimeraOfTheDawn() = card(
        name = "Sunrise Chimera", cost = "{3}{W}{W}", type = "Creature — Chimera", pt = "3/3",
        text = """
            This spell costs {X} less to cast, where X is your devotion to white. (Each {W} in the mana costs of permanents you control counts toward your devotion to white.)
            Flying
        """,
    ) parsesTo abilities(
        static(selfCostChange(CostChange.Less(ManaCost.parse("{1}")!!, Value.Devotion(listOf(Color.White), Players.You)))),
        Keyword.Flying,
    )

    // CR 601.2f, 700.5
    @Test
    fun dragToTheDepths() = card(
        name = "Pull Below", cost = "{2}{B}{B}", type = "Instant",
        text = """
            This spell costs {X} less to cast, where X is your devotion to black. (Each {B} in the mana costs of permanents you control counts toward your devotion to black.)
            Destroy target creature.
        """,
    ) parsesTo abilities(
        static(selfCostChange(CostChange.Less(ManaCost.parse("{1}")!!, Value.Devotion(listOf(Color.Black), Players.You)))),
        spell(destroy(target("creature")), targets = listOf(slot("creature", creature))),
    )

    // CR 601.2f: only while it is not your turn
    @Test
    fun naiadOfTheCoves() = card(
        name = "Nymph of Hidden Pools", cost = "{2}{U}", type = "Enchantment Creature — Nymph", pt = "2/3",
        text = "During turns other than yours, spells you cast cost {1} less to cast.",
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1))), condition = Condition.Not(Condition.YourTurn)),
    )

    // CR 601.2f, 303.4: Aura spells only
    @Test
    fun envoyOfAuras() = card(
        name = "Griffin Attendant", cost = "{1}{W}", type = "Enchantment Creature — Griffin", pt = "1/2",
        text = """
            Flying
            Aura spells you cast cost {1} less to cast.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        static(Mechanic.CostChange(and(sub("Aura"), spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
    )
}
