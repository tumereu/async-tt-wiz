package arcanum.parser.sets.khm

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** Kaldheim chunk 14: pathway lands, additional and alternative costs, and pump spells. Invented names, the real cards' oracle text. */
class KhmChunk14ManaCostsTest {
    private fun addMana(text: String) = Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(text)!!)), Players.You))

    // CR 712.2 (a modal double-faced card has two faces), 305.6/605.1a (mana ability)
    @Test
    fun pathwayLand() = cardFaces(
        layout = Layout.ModalDoubleFaced,
        card(name = "Khm14 Moss Path", cost = null, type = "Land", text = "{T}: Add {G}.") to abilities(activated(cost(tap), addMana("{G}"))),
        card(name = "Khm14 Tide Path", cost = null, type = "Land", text = "{T}: Add {U}.") to abilities(activated(cost(tap), addMana("{U}"))),
    )

    @Test
    fun pathwayLandBlackRed() = cardFaces(
        layout = Layout.ModalDoubleFaced,
        card(name = "Khm14 Gloom Path", cost = null, type = "Land", text = "{T}: Add {B}.") to abilities(activated(cost(tap), addMana("{B}"))),
        card(name = "Khm14 Ember Path", cost = null, type = "Land", text = "{T}: Add {R}.") to abilities(activated(cost(tap), addMana("{R}"))),
    )

    @Test
    fun pathwayLandBlackGreen() = cardFaces(
        layout = Layout.ModalDoubleFaced,
        card(name = "Khm14 Bore Path", cost = null, type = "Land", text = "{T}: Add {B}.") to abilities(activated(cost(tap), addMana("{B}"))),
        card(name = "Khm14 Coil Path", cost = null, type = "Land", text = "{T}: Add {G}.") to abilities(activated(cost(tap), addMana("{G}"))),
    )

    @Test
    fun pathwayLandWhiteBlue() = cardFaces(
        layout = Layout.ModalDoubleFaced,
        card(name = "Khm14 Gate Path", cost = null, type = "Land", text = "{T}: Add {W}.") to abilities(activated(cost(tap), addMana("{W}"))),
        card(name = "Khm14 Mist Path", cost = null, type = "Land", text = "{T}: Add {U}.") to abilities(activated(cost(tap), addMana("{U}"))),
    )

    @Test
    fun birgi() = cardFaces(
        layout = Layout.ModalDoubleFaced,
        card(
            name = "Khm14 Minstrel God", cost = "{2}{R}", type = "Legendary Creature — God", pt = "3/3",
            text = "Whenever you cast a spell, add {R}. Until end of turn, you don't lose this mana as steps and phases end.\nCreatures you control can boast twice during each of your turns rather than once.",
        ) to abilities(
            triggered(youCast(ObjectFilter.Any), Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{R}")!!), keptUntil = Duration.EndOfTurn), Players.You))),
            static(Mechanic.LabelUsesPerTurn(AbilityLabel.Boast, 2), affects = Objects.Each(creatureYouControl), condition = Condition.YourTurn),
        ),
        card(
            name = "Khm14 Horn of Plenty", cost = "{4}{R}", type = "Legendary Artifact",
            text = "Discard a card: Exile the top two cards of your library. You may play those cards this turn.",
        ) to abilities(
            activated(cost(discardACard),
                doing(Effect.Move(Objects.LibraryCards(Players.You, n(2), fromTop = true), Destination(Zone.Exile), postBind = "exiled")),
                doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Exile, how = PlayKind.Play, holder = PlayerFilter.You)),
                    Affected.Objects(Objects.Bound("exiled")), duration = Duration.EndOfTurn))),
        ),
    )

    @Test
    fun esika() = cardFaces(
        layout = Layout.ModalDoubleFaced,
        card(
            name = "Khm14 Tree God", cost = "{1}{G}{G}", type = "Legendary Creature — God", pt = "1/4",
            text = "Vigilance\n{T}: Add one mana of any color.\nOther legendary creatures you control have vigilance and \"{T}: Add one mana of any color.\"",
        ) to abilities(
            Keyword.Vigilance,
            activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))),
            static(Mechanic.GainAbilities(listOf(Keyword.Vigilance, activated(cost(tap), Step.Do(Effect.AddMana(ManaProduction(anyOneColor(1)), Players.You))))),
                affects = Objects.Each(and(another, legendary, creatureYouControl))),
        ),
        card(
            name = "Khm14 Rainbow Span", cost = "{W}{U}{B}{R}{G}", type = "Legendary Enchantment",
            text = "At the beginning of your upkeep, reveal cards from the top of your library until you reveal a creature or planeswalker card. Put that card onto the battlefield and the rest on the bottom of your library in a random order.",
        ) to abilities(
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
                doing(Effect.RevealUntil(or(creature, ObjectFilter.Type(CardType.Planeswalker)), library = Players.You, count = n(1), reveal = true, foundBind = "found", restBind = "rest")),
                move(Objects.Bound("found"), Zone.Battlefield),
                doing(Effect.Move(Objects.Bound("rest"), Destination(Zone.Library, libraryPosition = -1, randomOrder = true)))),
        ),
    )

    @Test
    fun surtland() = card(
        name = "Khm14 Frost Elementalist", cost = "{5}{U}{U}", type = "Creature — Giant Wizard", pt = "8/8",
        text = "As an additional cost to cast this spell, reveal a Giant card from your hand or pay {2}.\nWhenever this creature attacks, you may cast an instant or sorcery spell from your hand without paying its mana cost.",
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.OneOf(listOf(
            cost(CostPart.Reveal(CostObjects.Choose(sub("Giant"), count = n(1)))),
            cost(mana("{2}"))))))),
        triggered(attacksSelf,
            // reaudit fixes 12: the spell's types, judged on the face it is cast as (CR 601.3e)
            doing(Effect.Cast(Objects.Each(ObjectFilter.And(listOf(ObjectFilter.InZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))), PlayKind.Cast,
                withoutPaying = true, caster = Players.You, upTo = 1, resultingSpell = or(instant, sorcery)))),
    )

    @Test
    fun villageRites() = card(
        name = "Khm14 Last Rites", cost = "{B}", type = "Instant",
        text = "As an additional cost to cast this spell, sacrifice a creature.\nDraw two cards.",
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(sacrificeA(creature)))),
        spell(draw(2)),
    )

    @Test
    fun weighDown() = card(
        name = "Khm14 Heavy Fall", cost = "{B}", type = "Sorcery",
        text = "As an additional cost to cast this spell, exile a creature card from your graveyard.\nTarget creature gets -3/-3 until end of turn.",
    ) parsesTo abilities(
        static(Mechanic.AdditionalCost(cost = cost(CostPart.Exile(CostObjects.Choose(creature, count = n(1)), from = Zone.Graveyard)))),
        spell(pump(target("creature"), -3, -3), targets = listOf(slot("creature", creature))),
    )

    @Test
    fun stalwart() = card(
        name = "Khm14 Shield Maiden", cost = "{3}{W}", type = "Creature — Angel Warrior", pt = "3/2",
        text = "You may pay {1}{W} and exile a creature card from your graveyard rather than pay this spell's mana cost.\nFlying",
    ) parsesTo abilities(
        static(Mechanic.AlternativeCost(cost = cost(mana("{1}{W}"), CostPart.Exile(CostObjects.Choose(creature, count = n(1)), from = Zone.Graveyard))),
            affects = Objects.Self),
        Keyword.Flying,
    )

    @Test
    fun avalanche() = card(
        name = "Khm14 Snow Caller", cost = "{1}{U}", type = "Snow Creature — Human Wizard", pt = "1/3",
        text = "{2}: Target snow land you control becomes a 4/4 Elemental creature with hexproof and haste until end of turn. It's still a land. (A creature with hexproof can't be the target of spells or abilities your opponents control.)",
    ) parsesTo abilities(
        activated(cost(mana("{2}")),
            untilEndOfTurn(target("land"),
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Elemental")))),
                Mechanic.SetPowerToughness(n(4), n(4)), has(Keyword.Hexproof, Keyword.Haste)),
            targets = listOf(slot("land", and(ObjectFilter.Super(Supertype.Snow), land, you)))),
    )

    @Test
    fun demonicGifts() = card(
        name = "Khm14 Dark Gifts", cost = "{1}{B}", type = "Instant",
        text = "Until end of turn, target creature gets +2/+0 and gains \"When this creature dies, return it to the battlefield under its owner's control.\"",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), pt(2, 0), has(triggered(diesSelf,
            doing(Effect.Move(Objects.EventObject(EventRole.After), Destination(Zone.Battlefield,
                controller = Players.OwnerOf(Objects.EventObject(EventRole.After))), postBind = "returned"))))),
            targets = listOf(slot("creature", creature))),
    )

    @Test
    fun icehide() = card(
        name = "Khm14 Ice Troll", cost = "{2}{G}", type = "Snow Creature — Troll Warrior", pt = "2/3",
        text = "{S}{S}: This creature gets +2/+0 and gains indestructible until end of turn. Tap it. (Damage and effects that say \"destroy\" don't destroy it. {S} can be paid with one mana from a snow source.)",
    ) parsesTo abilities(
        activated(cost(mana("{S}{S}")), untilEndOfTurn(Objects.Self, pt(2, 0), has(Keyword.Indestructible)), tapIt(Objects.Self)),
    )

    @Test
    fun kennelMaster() = card(
        name = "Khm14 Hound Keeper", cost = "{4}{B}", type = "Creature — Zombie Berserker", pt = "4/4",
        text = "When this creature enters, up to two target creatures each get +1/+0 and gain indestructible until end of turn. (Damage and effects that say \"destroy\" don't destroy them.)",
    ) parsesTo abilities(
        triggered(entersSelf, pump(target("creatures"), 1, 0, has(Keyword.Indestructible)),
            targets = listOf(slot("creatures", creature, min = 0, max = 2))),
    )

    @Test
    fun kingHarald() = card(
        name = "Khm14 Jarl's Wrath", cost = "{2}{G}", type = "Sorcery",
        text = "Until end of turn, target creature gets +1/+1 for each creature you control and gains trample. It must be blocked this turn if able.",
    ) parsesTo abilities(
        spell(untilEndOfTurn(target("creature"), Mechanic.ModifyPowerToughness(count(creatureYouControl), count(creatureYouControl)), has(Keyword.Trample)),
            untilEndOfTurn(target("creature"), Mechanic.MustBeBlocked),
            targets = listOf(slot("creature", creature))),
    )

    @Test
    fun priest() = card(
        name = "Khm14 Grave Priest", cost = "{1}{B}", type = "Snow Creature — Zombie Cleric", pt = "0/4",
        text = "{T}, Sacrifice this creature: Target creature gets -X/-X until end of turn, where X is the number of snow lands you control. Activate only as a sorcery.",
    ) parsesTo abilities(
        activated(cost(tap, sacrificeSelf),
            untilEndOfTurn(target("creature"), Value.Times(count(and(ObjectFilter.Super(Supertype.Snow), land, you)), -1).let { minus ->
                Mechanic.ModifyPowerToughness(minus, minus) }),
            targets = listOf(slot("creature", creature)), rules = asSorcery),
    )

    @Test
    fun runAmok() = card(
        name = "Khm14 Dash Ahead", cost = "{1}{R}", type = "Instant",
        text = "Target attacking creature gets +3/+3 and gains trample until end of turn.",
    ) parsesTo abilities(spell(pump(target("creature"), 3, 3, has(Keyword.Trample)),
        targets = listOf(slot("creature", and(attacking, creature)))))
}
