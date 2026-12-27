package arcanum.parser.sets.soi

import arcanum.api.CostObjects
import arcanum.api.CostPart
import arcanum.api.Keyword
import arcanum.api.Mechanic
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Status
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 09: power, toughness and keywords until end of turn (CR 611.2a). The creature that pumps another Human as it enters
 * and the instant that may bring a Human Soldier are `InrChunk10ApplyTest`'s.
 */
class SoiChunk09ApplyTest {
    private val creatureTarget = listOf(slot("creature", creature))

    // CR 601.2i, 702.12
    @Test
    fun curatesMastiff() = card(
        name = "Curate's Mastiff",
        cost = "{2}{W}",
        type = "Creature — Dog",
        pt = "3/1",
        text = "Whenever you cast a noncreature spell, this creature gains indestructible until end of turn. " +
            "(Damage and effects that say \"destroy\" don't destroy it.)",
    ) parsesTo abilities(
        triggered(youCast(noncreatureSpell), gains(Objects.Self, Keyword.Indestructible)),
    )

    // CR 613.1f, 613.4c, 702.15
    @Test
    fun ghastlyBulging() = card(
        name = "Ghastly Bulging",
        cost = "{1}{B}",
        type = "Instant",
        text = "Target creature gets +3/+1 and gains lifelink until end of turn. (Damage dealt by the creature also causes its controller to gain that much life.)",
    ) parsesTo abilities(
        spell(pump(target("creature"), 3, 1, has(Keyword.Lifelink)), targets = creatureTarget),
    )

    // CR 509.1b, 611.2c: not a characteristic, so the creatures without flying are judged as blockers are declared
    @Test
    fun lavaRift() = card(
        name = "Lava Rift",
        cost = "{1}{R}",
        type = "Sorcery",
        text = "Creatures without flying can't block this turn.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(Objects.Each(and(creature, not(kw(Keyword.Flying)))), Mechanic.CantBlock(attackers = ObjectFilter.Any))),
    )

    // CR 507.1, 702.12; 509.1g: any player's blocking creature
    @Test
    fun orsasContrivance() = card(
        name = "Orsa's Contrivance",
        cost = "{1}{W}",
        type = "Enchantment",
        text = """
            At the beginning of combat on your turn, target creature you control gains indestructible until end of turn.
            {1}{R}: This enchantment deals 1 damage to target blocking creature.
        """,
    ) parsesTo abilities(
        triggered(beginningOfCombatOnYourTurn, gains(target("creature"), Keyword.Indestructible), targets = listOf(slot("creature", creatureYouControl))),
        activated(cost(mana("{1}{R}")), damage(1, toObjects(target("creature"))),
            targets = listOf(slot("creature", and(ObjectFilter.HasStatus(Status.Blocking), creature)))),
    )

    // CR 113.6m: exiled from the graveyard as a cost, so the last ability functions there
    @Test
    fun moonmireDrakes() = card(
        name = "Moonmire Drakes",
        cost = "{5}{U}{U}",
        type = "Creature — Drake",
        pt = "5/5",
        text = """
            Flying
            When this creature enters, target creature gains flying until end of turn.
            {4}{U}{U}, Exile this card from your graveyard: Creatures you control gain flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(entersSelf, gains(target("creature"), Keyword.Flying), targets = creatureTarget),
        activated(cost(mana("{4}{U}{U}"), CostPart.Exile(CostObjects.Self, from = Zone.Graveyard)), gains(Objects.Each(creatureYouControl), Keyword.Flying)),
    )

    // CR 109.2: "target Spirit" is a permanent, "Spirit spells" are spells; CR 702.8a
    @Test
    fun chainrattleHaunt() = card(
        name = "Chainrattle Haunt",
        cost = "{1}{U}",
        type = "Creature — Spirit",
        pt = "2/1",
        text = """
            Flash
            Flying
            When this creature enters, target Spirit gains hexproof until end of turn.
            You may cast Spirit spells as though they had flash.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.Flying,
        triggered(entersSelf, gains(target("Spirit"), Keyword.Hexproof), targets = listOf(slot("Spirit", sub("Spirit")))),
        playerStatic(Mechanic.CastAsThoughFlash(and(sub("Spirit"), spellFilter))),
    )

    // CR 602.1, 613.4c
    @Test
    fun parchedBloodseeker() = card(
        name = "Parched Bloodseeker",
        cost = "{1}{R}",
        type = "Creature — Vampire Berserker",
        pt = "1/3",
        text = "Discard a card: This creature gets +2/-2 until end of turn.",
    ) parsesTo abilities(
        activated(cost(discardACard), pump(Objects.Self, 2, -2)),
    )

    // CR 613.1f, 613.4c, 702.19
    @Test
    fun surgeOfFervor() = card(
        name = "Surge of Fervor",
        cost = "{R}",
        type = "Instant",
        text = "Target creature gets +2/+1 and gains trample until end of turn.",
    ) parsesTo abilities(
        spell(pump(target("creature"), 2, 1, has(Keyword.Trample)), targets = creatureTarget),
    )

    // CR 611.2c, 608.2c: "those creatures" are the ones that got the bonus, the creatures you control as it resolves
    @Test
    fun unbowedVigil() = card(
        name = "Unbowed Vigil",
        cost = "{3}{W}",
        type = "Instant",
        text = "Creatures you control get +1/+1 and gain lifelink until end of turn. Untap those creatures. " +
            "(Damage dealt by those creatures also causes you to gain that much life.)",
    ) parsesTo abilities(
        spell(pump(Objects.Each(creatureYouControl), 1, 1, has(Keyword.Lifelink)), untapIt(Objects.Each(creatureYouControl))),
    )

    // CR 109.2: "target Human" is any Human permanent; CR 702.4
    @Test
    fun grizzledCathar() = card(
        name = "Grizzled Cathar",
        cost = "{1}{W}",
        type = "Creature — Human Soldier",
        pt = "2/2",
        text = "{3}{W}: Target Human gains double strike until end of turn.",
    ) parsesTo abilities(
        activated(cost(mana("{3}{W}")), gains(target("Human"), Keyword.DoubleStrike), targets = listOf(slot("Human", sub("Human")))),
    )
}
