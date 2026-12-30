package arcanum.parser.sets.khm

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** KHM chunk 03: Auras (Enchant), the Rune cycle, and the statics and triggers they bring. */
class KhmChunk03EnchantTest {
    private val isCreature = Condition.ObjectMatches(enchanted, creature)
    private val isEquipment = Condition.ObjectMatches(enchanted, equipment)
    private val equippedCreature = Affected.Objects(Objects.AttachedTo(Objects.Self))

    // CR 702.73a, 613.1d, 613.4c, 702.17a: a bonus, a keyword and every creature type
    @Test
    fun spinnersMantle() = card(
        name = "Spinner's Mantle",
        cost = "{1}{G}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2, has reach, and is every creature type.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), has(Keyword.Reach), Mechanic.AllCreatureTypes, affects = enchanted),
    )

    // CR 205.4a, 613.1d: a supertype added to the land; CR 605.1b: a triggered mana ability adding one more mana of any color for the land's controller
    @Test
    fun frostbittenSoil() = card(
        name = "Frostbitten Soil",
        cost = "{2}{G}",
        type = "Snow Enchantment — Aura",
        text = """
            Enchant land
            Enchanted land is snow.
            Whenever enchanted land is tapped for mana, its controller adds an additional one mana of any color.
        """,
    ) parsesTo abilities(
        enchant(land),
        static(Mechanic.SetTypes(addSupertypes = listOf(Supertype.Snow)), affects = enchanted),
        triggered(on(EventPattern.Tap(ObjectFilter.Is(enchanted), forMana = true)),
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(amount = n(1))), Players.ControllerOf(Objects.EventObject(EventRole.Object))))),
    )

    // CR 613.4b (base power), 613.1f (granted ability), 113.10: "this creature" in the granted trigger is the enchanted creature, "you" its controller
    @Test
    fun witherbrand() = card(
        name = "Witherbrand",
        cost = "{1}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature has base power 0 and has "At the beginning of your upkeep, you lose 1 life unless you sacrifice this creature."
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(Mechanic.SetPowerToughness(n(0), null), has(
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You), Step.Pay(cost(sacrificeSelf), payer = Players.You, bind = "paid"), ifThen(Condition.Not(Condition.Did("paid")), loseLife(1)))), affects = enchanted),
    )

    // CR 303.4f, 608.2h: "it" is the enchanted creature, which deals the damage (as damage from it, CR 120.3) equal to its power
    @Test
    fun bindTheBeast() = card(
        name = "Bind the Beast",
        cost = "{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, tap enchanted creature. It deals damage to you equal to its power.
            Enchanted creature doesn't untap during its controller's untap step.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, tapIt(enchanted), damage(power(enchanted), Recipients(players = Players.You), source = enchanted)),
        static(Mechanic.DoesntUntap, affects = enchanted),
    )

    // CR 508.1, 509.1, 702.122 (crew), 602.5 and 605.1a (mana abilities stay: manaAbilities = false)
    @Test
    fun boundInSilver() = card(
        name = "Bound in Silver",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant permanent
            Enchanted permanent can't attack, block, or crew Vehicles, and its activated abilities can't be activated unless they're mana abilities.
        """,
    ) parsesTo abilities(
        enchant(permanentFilter),
        static(Mechanic.CantAttack(), Mechanic.CantBlock(ObjectFilter.Any), Mechanic.CantTapFor(Keyword.Crew.Kind),
            Mechanic.CantBeActivated(manaAbilities = false), affects = enchanted),
    )

    // CR 303.4, 613.1b, 611.2b: control lasts as long as the Aura stays on the battlefield
    @Test
    fun ogresGrasp() = card(
        name = "Ogre's Grasp",
        cost = "{2}{U}{U}",
        type = "Enchantment — Aura",
        text = """
            Enchant Giant you control
            When this Aura enters, gain control of target nonland permanent for as long as this Aura remains on the battlefield.
        """,
    ) parsesTo abilities(
        enchant(and(sub("Giant"), you)),
        triggered(entersSelf, Step.Do(Effect.ApplyMechanics(listOf(Mechanic.ControlledBy(Players.You)), Affected.Objects(target("permanent")),
            Duration.AsLongAs(arcanum.api.Condition.ObjectMatches(Objects.Self, arcanum.api.ObjectFilter.InZone(arcanum.api.Zone.Battlefield))))),
            targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
    )

    // CR 702.36a: flash; CR 613.4c
    @Test
    fun mistsOfTheMarsh() = card(
        name = "Mists of the Marsh",
        cost = "{1}{U}",
        type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature or Vehicle
            Enchanted creature gets -3/-0.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchantCreatureOrVehicle,
        static(pt(-3, 0), affects = enchanted),
    )

    // CR 303.4, 613.1f, 613.4c: a Rune gives the effect to a creature; on an Equipment it grants the equipped creature the same
    private fun rune(name: String, cost: String, effect: String, equipEffect: String, vararg mechanics: Mechanic) = card(
        name = name,
        cost = cost,
        type = "Enchantment — Aura Rune",
        text = """
            Enchant permanent
            When this Aura enters, draw a card.
            As long as enchanted permanent is a creature, it $effect.
            As long as enchanted permanent is an Equipment, it has "Equipped creature $equipEffect."
        """,
    ) parsesTo abilities(
        enchant(permanentFilter),
        triggered(entersSelf, draw(1)),
        static(*mechanics, affects = enchanted, condition = isCreature),
        static(has(Ability.Static(mechanics.toList(), equippedCreature)), affects = enchanted, condition = isEquipment),
    )

    @Test
    fun runeOfWings() = rune("Rune of Wings", "{1}{U}", "has flying", "has flying", has(Keyword.Flying))

    @Test
    fun runeOfClaws() = rune("Rune of Claws", "{1}{G}", "gets +1/+1 and has trample", "gets +1/+1 and has trample", pt(1, 1), has(Keyword.Trample))

    @Test
    fun runeOfVenom() = rune("Rune of Venom", "{1}{B}", "has deathtouch", "has deathtouch", has(Keyword.Deathtouch))

    @Test
    fun runeOfHaste() = rune("Rune of Haste", "{1}{R}", "gets +1/+0 and has haste", "gets +1/+0 and has haste", pt(1, 0), has(Keyword.Haste))

    @Test
    fun runeOfMercy() = rune("Rune of Mercy", "{1}{W}", "has lifelink", "has lifelink", has(Keyword.Lifelink))

    // CR 613.4c, 602.5, 400.7: the activated ability works from the graveyard (its cost exiles the card there)
    @Test
    fun spectralSilver() = card(
        name = "Spectral Silver",
        cost = "{1}{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +2/+2.
            {1}{W}, Exile this card from your graveyard: Return another target Aura or Equipment card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(2, 2), affects = enchanted),
        activated(cost(mana("{1}{W}"), exileSelfFromGraveyard), move(target("card"), Zone.Hand),
            targets = listOf(slot("card", and(another, or(sub("Aura"), equipment), ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))))),
    )

    // CR 603.6c, 603.10a: a leaves-the-battlefield trigger of the Aura about the creature it enchanted
    @Test
    fun valorOfTheBrave() = card(
        name = "Valor of the Brave",
        cost = "{W}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            Enchanted creature gets +1/+1.
            When enchanted creature leaves the battlefield, create a 1/1 white Spirit creature token with flying.
        """,
    ) parsesTo abilities(
        enchant(creature),
        static(pt(1, 1), affects = enchanted),
        triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(enchanted), from = Zone.Battlefield)), create(spirit)),
    )

    private val spirit = creatureToken("Spirit", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Flying))
}
