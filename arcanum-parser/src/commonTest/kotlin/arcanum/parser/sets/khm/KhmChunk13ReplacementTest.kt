package arcanum.parser.sets.khm

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaldheim chunk 13: enters-tapped lands and creatures, "as this enters, choose a creature type" enchantments. Invented names, the real cards' oracle text. */
class KhmChunk13ReplacementTest {
    private fun addMana(text: String) = Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(text)!!)), Players.You))
    private val chooseType = static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(
        Modification.AsEnters(listOf(Step.Choose(Choice.CreatureType, bind = "type", remember = true, chooser = Players.You))))))
    private val chosenType = ObjectFilter.Sub(SubtypeRef.Remembered("type"))

    // CR 614.1c (enters tapped), 305.6 (basic land types give the mana ability: no ability of its own)
    @Test
    fun snowDualLand() = card(
        name = "Khm13 Frost Meadow", cost = null, type = "Snow Land — Mountain Plains",
        text = "({T}: Add {R} or {W}.)\nThis land enters tapped.",
    ) parsesTo abilities(entersTapped)

    // CR 614.1c: a creature enters tapped
    @Test
    fun undersea() = card(
        name = "Khm13 Tidal Invader", cost = "{4}{U}{U}", type = "Creature — Giant Rogue", pt = "5/6",
        text = "Flash (You may cast this spell any time you could cast an instant.)\nThis creature enters tapped.",
    ) parsesTo abilities(Keyword.Flash, entersTapped)

    // CR 614.1c, 602.5d, 701.21 (sacrifice), 119.1 (gain life), 121.1 (draw)
    @Test
    fun gainDrawLand() = card(
        name = "Khm13 Gates of Frostfell", cost = null, type = "Land",
        text = "This land enters tapped.\n{T}: Add {W}.\n{2}{W}{U}{U}, {T}, Sacrifice this land: You gain 2 life and draw two cards.",
    ) parsesTo abilities(
        entersTapped,
        activated(cost(tap), addMana("{W}")),
        activated(cost(mana("{2}{W}{U}{U}"), tap, sacrificeSelf), gainLife(2), draw(2)),
    )

    // CR 701.8a (destroy), 111.1 (token), 702.19 (trample)
    @Test
    fun destroyLandTokenLand() = card(
        name = "Khm13 Slumber Mound", cost = null, type = "Land",
        text = "This land enters tapped.\n{T}: Add {R}.\n{3}{R}{G}{G}, {T}, Sacrifice this land: Destroy target land. Create a 4/4 green Troll Warrior creature token with trample.",
    ) parsesTo abilities(
        entersTapped,
        activated(cost(tap), addMana("{R}")),
        activated(cost(mana("{3}{R}{G}{G}"), tap, sacrificeSelf),
            destroy(target("land")),
            create(creatureToken("Troll Warrior", listOf(Color.Green), 4, 4, listOf(Keyword.Trample))),
            targets = listOf(slot("land", land))),
    )

    // CR 602.5d (sorcery speed), 701.21: sacrificing this land and a creature as costs; 111.1
    @Test
    fun sacrificeCreatureAngelLand() = card(
        name = "Khm13 Great Hall of Dawn", cost = null, type = "Land",
        text = "This land enters tapped.\n{T}: Add {B}.\n{W}{W}{B}, {T}, Sacrifice this land and a creature you control: Create a 4/4 white Angel Warrior creature token with flying and vigilance. Activate only as a sorcery.",
    ) parsesTo abilities(
        entersTapped,
        activated(cost(tap), addMana("{B}")),
        // CR 118.1, 608.2f: one instruction, so both are sacrificed at once
        activated(cost(mana("{W}{W}{B}"), tap, sacrificeSelf,
            arcanum.api.CostPart.Sacrifice(arcanum.api.CostObjects.Choose(creatureYouControl, count = n(1)), together = true)),
            create(creatureToken("Angel Warrior", listOf(Color.White), 4, 4, listOf(Keyword.Flying, Keyword.Vigilance))), rules = asSorcery),
    )

    // CR 120.3 (damage to a player: "it" is this land), 701.9 (discard), 602.5d
    @Test
    fun damageDiscardLand() = card(
        name = "Khm13 Skullcairn", cost = null, type = "Land",
        text = "This land enters tapped.\n{T}: Add {B}.\n{1}{B}{R}{R}, {T}, Sacrifice this land: It deals 3 damage to target player. That player discards a card. Activate only as a sorcery.",
    ) parsesTo abilities(
        entersTapped,
        activated(cost(tap), addMana("{B}")),
        activated(cost(mana("{1}{B}{R}{R}"), tap, sacrificeSelf),
            damage(3, Recipients(players = Players.Target("player"))),
            discard(1, Players.Target("player")),
            targets = listOf(targetPlayer), rules = asSorcery),
    )

    // CR 614.1c and 614.12: tapped, and a colour is chosen as it enters
    @Test
    fun colorChoiceLand() = card(
        name = "Khm13 Shimmer Vale", cost = null, type = "Snow Land",
        text = "This land enters tapped.\nAs this land enters, choose a color.\n{T}: Add one mana of the chosen color.",
    ) parsesTo abilities(
        entersTapped,
        static(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(
            Modification.AsEnters(listOf(Step.Choose(Choice.Color(), bind = "color", remember = true, chooser = Players.You)))))),
        activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1), listOf(ColorRef.Remembered("color")))), Players.You))),
    )

    // CR 614.12 (as it enters), 205.3m (creature type), 611.3 (static)
    @Test
    fun anthemOfChosenType() = card(
        name = "Khm13 Muster Banner", cost = "{1}{W}", type = "Enchantment",
        text = "As this enchantment enters, choose a creature type.\nCreatures you control of the chosen type get +1/+1.",
    ) parsesTo abilities(
        chooseType,
        static(pt(1, 1), affects = Objects.Each(and(creature, you, chosenType))),
    )

    // CR 614.12, 603.2 (cast trigger), 707.10 (copy a spell; a permanent spell's copy becomes a token, 707.10a)
    @Test
    fun copyChosenTypeSpells() = card(
        name = "Khm13 Mirror of Littjara", cost = "{4}{U}", type = "Enchantment",
        text = "As this enchantment enters, choose a creature type.\nWhenever you cast a spell of the chosen type, copy that spell. (A copy of a permanent spell becomes a token.)",
    ) parsesTo abilities(
        chooseType,
        triggered(youCast(chosenType), Step.Do(Effect.CopySpell(Objects.EventObject(EventRole.Object), Players.You, newTargets = false))),
    )
}
