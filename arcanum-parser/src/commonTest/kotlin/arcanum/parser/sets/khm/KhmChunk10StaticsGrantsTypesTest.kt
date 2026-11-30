package arcanum.parser.sets.khm

import arcanum.api.Ability
import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Destination
import arcanum.api.Duration
import arcanum.api.Each
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.ObjectMark
import arcanum.api.Objects
import arcanum.api.PlayKind
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Status
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.Supertype
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * KHM chunk 10: statics, grants and type changes: protection from a creature type, a granted trigger after counters, counters and keywords on
 * several targets, foretold cards counted and foretell mana, life for each {S} spent, creatures not of the chosen type, an emblem casting from three
 * zones, snow and Zombie creatures, Shapeshifters becoming copies, base power and toughness of any number of targets, an intervening "enchanted or
 * equipped", a land creature until end of turn, a God subtype added, foretell given to cards in hand, and cards that can't enter or be cast from
 * graveyards and libraries.
 */
class KhmChunk10StaticsGrantsTypesTest {
    private val sagaReminder = "(As this Saga enters and after your draw step, add a lore counter. Sacrifice after III.)"
    private val snowReminder = "({S} can be paid with one mana from a snow source.)"
    private fun addMana(cost: String) = Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(cost)!!)), Players.You))
    private val tapForGreen = activated(cost(tap), addMana("{G}"))

    // CR 702.16a: protection from a quality, here a creature type and a card type; CR 610.3: exiled until it leaves
    @Test
    fun hildraPantheonShunned() = card(
        name = "Hildra, Pantheon-Shunned",
        cost = "{1}{W}{W}",
        type = "Legendary Creature — Human Warrior",
        pt = "2/2",
        text = """
            Flash
            First strike, protection from God creatures
            When Hildra enters, exile up to one target attacking or blocking creature until Hildra leaves the battlefield.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        Keyword.FirstStrike,
        Keyword.Protection(and(sub("God"), creature)),
        triggered(entersSelf,
            Step.Do(Effect.Move(target("creature"), Destination(Zone.Exile), untilLeaves = Objects.Self)),
            targets = listOf(slot("creature", and(or(attacking, ObjectFilter.HasStatus(Status.Blocking)), creature), min = 0))),
    )

    // CR 205.1a: "becomes a Spirit Warrior" sets creature types; CR 611.2a: the granted trigger lasts indefinitely; CR 603.2: its trigger
    @Test
    fun risingFrostWisp() = card(
        name = "Rising Frost Wisp",
        cost = "{U}",
        type = "Snow Creature — Spirit",
        pt = "1/1",
        text = """
            {S}{S}: This creature becomes a Spirit Warrior with base power and toughness 2/3.
            {S}{S}{S}: If this creature is a Warrior, put a flying counter on it and it becomes a Spirit Warrior Angel with base power and toughness 4/4.
            {S}{S}{S}{S}: If this creature is an Angel, put two +1/+1 counters on it and it gains "Whenever this creature deals combat damage to a player, draw a card."
        """,
    ) parsesTo abilities(
        activated(manaCost("{S}{S}"), Step.Do(Effect.ApplyMechanics(listOf(spiritTypes("Spirit", "Warrior"),
            Mechanic.SetPowerToughness(n(2), n(3))), arcanum.api.Affected.Objects(Objects.Self), Duration.Indefinitely))),
        activated(manaCost("{S}{S}{S}"), ifThen(Condition.ObjectMatches(Objects.Self, sub("Warrior")),
            counters(Objects.Self, 1, CounterKind.Keyword(Keyword.Flying)),
            Step.Do(Effect.ApplyMechanics(listOf(spiritTypes("Spirit", "Warrior", "Angel"), Mechanic.SetPowerToughness(n(4), n(4))),
                arcanum.api.Affected.Objects(Objects.Self), Duration.Indefinitely)))),
        activated(manaCost("{S}{S}{S}{S}"), ifThen(Condition.ObjectMatches(Objects.Self, sub("Angel")),
            counters(Objects.Self, 2),
            Step.Do(Effect.ApplyMechanics(listOf(has(triggered(combatDamageToAPlayer, draw(1)))), arcanum.api.Affected.Objects(Objects.Self),
                Duration.Indefinitely)))),
    )

    private fun spiritTypes(vararg subtypes: String): Mechanic =
        Mechanic.SetTypes(addSubtypes = subtypes.map { SubtypeRef.Literal(Subtype(it)) }, replaceSubtypes = true)

    // CR 115.1: "each of up to two target creatures"; "they" are those targets; CR 611.2a: until end of turn; CR 602.5d: as a sorcery
    @Test
    fun hrafnvikBastion() = card(
        name = "Hrafnvik Bastion",
        cost = null,
        type = "Land",
        text = """
            This land enters tapped.
            {T}: Add {G}.
            {G}{W}{W}, {T}, Sacrifice this land: Put a +1/+1 counter on each of up to two target creatures you control. They gain vigilance and lifelink until end of turn. Activate only as a sorcery.
        """,
    ) parsesTo abilities(
        entersTapped,
        tapForGreen,
        activated(cost(mana("{G}{W}{W}"), tap, sacrificeSelf),
            counters(target("creatures")),
            gains(target("creatures"), Keyword.Vigilance, Keyword.Lifelink),
            targets = listOf(slot("creatures", creatureYouControl, min = 0, max = 2)), rules = asSorcery),
    )

    // CR 702.143a: foretold cards in exile, counted; foretelling is a special action the mana can pay for (CR 106.6); "card with foretell"
    @Test
    fun torviSpurnsTheNorns() = card(
        name = "Torvi Spurns the Norns",
        cost = "{1}{W}{U}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — You gain 2 life for each foretold card you own in exile.
            II — Add {W}{U}. Spend this mana only to foretell cards or cast spells that have foretell.
            III — Return target card with foretell from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        chapter(1, Step.Do(Effect.GainLife(Players.You, Value.Times(count(and(ObjectFilter.HasStatus(Status.Marked(ObjectMark.Foretold)),
            ObjectFilter.OwnedBy(PlayerFilter.You), inZone(Zone.Exile))), 2)))),
        chapter(2, Step.Do(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{W}{U}")!!),
            restriction = or(foretelling, and(spellFilter, kw(Keyword.Foretell.Kind))),
            words = listOf("Spend this mana only to foretell cards or cast spells that have foretell.")), Players.You))),
        chapter(3, move(target("card"), Zone.Hand),
            targets = listOf(slot("card", inYourGraveyard(cardFilter, kw(Keyword.Foretell.Kind))))),
    )

    // CR 107.4h, 601.2h: each {S} is one mana from a snow source spent to cast it; CR 701.23: the search
    @Test
    fun questForRenown() = card(
        name = "Quest for Renown",
        cost = "{2}{W}",
        type = "Snow Sorcery",
        text = "Search your library for a snow permanent card, a legendary card, or a Saga card, reveal it, put it into your hand, then shuffle. " +
            "You gain 1 life for each {S} spent to cast this spell. ({S} is mana from a snow source.)",
    ) parsesTo abilities(
        spell(
            search(or(and(ObjectFilter.Super(Supertype.Snow), permanentCard), legendary, sub("Saga")), reveal = true),
            move(Objects.Bound("found"), Zone.Hand),
            shuffle,
            Step.Do(Effect.GainLife(Players.You, Value.ManaSpent(of = Objects.Self, source = ObjectFilter.Super(Supertype.Snow))))),
    )

    // CR 205.3m: the creature type chosen as it resolves; CR 611.2c: the creatures not of it are fixed then
    @Test
    fun witheringDread() = card(
        name = "Withering Dread",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = "Choose a creature type. Creatures that aren't of the chosen type get -3/-3 until end of turn.",
    ) parsesTo abilities(
        spell(chooseCreatureType, pump(Objects.Each(and(creature, not(ofThatType))), -3, -3)),
    )

    // CR 606.4: loyalty abilities; CR 114.1: the emblem; CR 608.2g: one legendary card from hand, graveyard or exile, cast as it resolves
    @Test
    fun ylvaTheUnyielding() = card(
        name = "Ylva the Unyielding",
        cost = "{3}{W}{B}",
        type = "Legendary Planeswalker — Kaya",
        loyalty = "5",
        text = """
            [+1]: Put a ghostform counter on up to one target nontoken creature. It gains "When this creature dies or is put into exile, return it to its owner's hand and create a 1/1 white Spirit creature token with flying."
            [−3]: Exile target nonland permanent.
            [−7]: You get an emblem with "At the beginning of your upkeep, you may cast a legendary spell from your hand, from your graveyard, or from among cards you own in exile without paying its mana cost."
        """,
    ) parsesTo abilities(
        loyalty(1,
            counters(target("creature"), 1, CounterKind.Named("ghostform")),
            Step.Do(Effect.ApplyMechanics(listOf(has(triggered(
                Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard),
                    EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Exile))),
                move(Objects.EventObject(arcanum.api.EventRole.After), Zone.Hand),
                create(creatureToken("Spirit", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Flying)))))),
                arcanum.api.Affected.Objects(target("creature")), Duration.Indefinitely)),
            targets = listOf(slot("creature", and(not(token), creature), min = 0))),
        loyalty(-3, move(target("permanent"), Zone.Exile), targets = listOf(slot("permanent", and(nonland, permanentFilter)))),
        loyalty(-7, emblem(triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.You),
            doing(Effect.Cast(Objects.Each(and(or(inZone(Zone.Hand), inZone(Zone.Graveyard), inZone(Zone.Exile)), ObjectFilter.OwnedBy(PlayerFilter.You))),
                PlayKind.Cast, withoutPaying = true, caster = Players.You, resultingSpell = and(legendary, spellFilter), upTo = 1))))),
    )

    // CR 205.4a, 205.3m: a creature that is snow, a Zombie, or both; CR 613.4c: layer 7c; the return from the graveyard (CR 113.6m)
    @Test
    fun skuldOathbreakerJarl() = card(
        name = "Skuld, Oathbreaker Jarl",
        cost = "{3}{U}{B}",
        type = "Legendary Snow Creature — Zombie Wizard",
        pt = "4/3",
        text = """
            Other snow and Zombie creatures you control get +1/+1.
            {S}{S}{S}: Return this card from your graveyard to the battlefield tapped. $snowReminder
        """,
    ) parsesTo abilities(
        static(pt(1, 1), affects = Objects.Each(and(another, creature, you, or(ObjectFilter.Super(Supertype.Snow), sub("Zombie"))))),
        activated(manaCost("{S}{S}{S}"), move(Objects.Self, Zone.Battlefield, tapped = true, postBind = "returned")),
    )

    // CR 707.2: copies of that creature (as it last existed, CR 608.2h); CR 611.2c: the Shapeshifters you control as it resolves; until end of turn
    @Test
    fun stealVisage() = card(
        name = "Steal Visage",
        cost = "{1}{U}",
        type = "Instant",
        text = "Return target creature to its owner's hand. You may have Shapeshifters you control become copies of that creature until end of turn.",
    ) parsesTo abilities(
        spell(move(target("creature"), Zone.Hand),
            Step.May(listOf(untilEndOfTurn(Objects.Each(and(sub("Shapeshifter"), you)), Mechanic.CopyOf(target("creature")))), Players.You),
            targets = listOf(slot("creature", creature))),
    )

    // CR 714.2b: chapters; CR 613.4b: base power and toughness of any number of targets, for good (CR 611.2a); CR 115.1, 601.2c: up to one
    // target, each big creature dealing damage equal to its power to it (CR 120.3)
    @Test
    fun theElksOfSkemfjord() = card(
        name = "The Elks of Skemfjord",
        cost = "{1}{G}{U}",
        type = "Enchantment — Saga",
        text = """
            $sagaReminder
            I — Create a 2/2 blue Shapeshifter creature token with changeling.
            II — Any number of target Shapeshifter creatures you control have base power and toughness 4/4.
            III — Choose up to one target creature or planeswalker. Each creature with power 4 or greater you control deals damage equal to its power to that permanent.
        """,
    ) parsesTo abilities(
        chapter(1, create(creatureToken("Shapeshifter", listOf(Color.Blue), 2, 2, abilities = listOf(Keyword.Changeling)))),
        chapter(2, Step.Do(Effect.ApplyMechanics(listOf(Mechanic.SetPowerToughness(n(4), n(4))), arcanum.api.Affected.Objects(target("creatures")),
            Duration.Indefinitely)), targets = listOf(slot("creatures", and(sub("Shapeshifter"), creature, you), min = 0, max = null))),
        chapter(3, Step.ForEach(Each.Objects(Objects.Each(and(creature, power(arcanum.api.Comparison.AtLeast, 4), you))), bind = "source", steps = listOf(
            damage(power(Objects.Bound("source")), toObjects(target("permanent")), source = Objects.Bound("source"))), together = true),
            targets = listOf(slot("permanent", or(creature, ObjectFilter.Type(CardType.Planeswalker)), min = 0))),
    )

    // CR 603.4: an intervening "if it's enchanted or equipped" (an Aura or an Equipment attached, CR 303.4, 301.5)
    @Test
    fun battlehymnSinger() = card(
        name = "Battlehymn Singer",
        cost = "{2}{W}",
        type = "Creature — Dwarf Cleric",
        pt = "2/3",
        text = "Whenever this creature becomes tapped, if it's enchanted or equipped, create a 2/1 red Dwarf Berserker creature token.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Tap(ObjectFilter.Is(Objects.Self))), create(creatureToken("Dwarf Berserker", listOf(Color.Red), 2, 1)),
            interveningIf = Condition.ObjectMatches(Objects.Self, or(ObjectFilter.Attached(attachments = sub("Aura")),
                ObjectFilter.Attached(attachments = equipment)))),
    )

    // CR 205.1b: "still a land" keeps its types; CR 613.4b: base 4/3 (layer 7b); CR 205.3m: all creature types; until end of turn
    @Test
    fun namelessHollow() = card(
        name = "Nameless Hollow",
        cost = null,
        type = "Snow Land",
        text = """
            {T}: Add {C}.
            {S}{S}{S}: This land becomes a 4/3 creature with vigilance and all creature types until end of turn. It's still a land. $snowReminder
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(manaCost("{S}{S}{S}"), Step.Do(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(add = listOf(CardType.Creature)), Mechanic.AllCreatureTypes,
            Mechanic.SetPowerToughness(n(4), n(3)), Mechanic.GainAbilities(listOf(Keyword.Vigilance))), arcanum.api.Affected.Objects(Objects.Self),
            Duration.EndOfTurn))),
    )

    // CR 205.1b: "in addition to its other types" adds the God subtype, for good (CR 611.2a); "it" is that target
    @Test
    fun godforgeShrine() = card(
        name = "Godforge Shrine",
        cost = null,
        type = "Land",
        text = """
            {T}: Add {C}.
            {2}, {T}: Target legendary creature becomes a God in addition to its other types. Put a +1/+1 counter on it.
            {4}, {T}, Sacrifice this land: Put an indestructible counter on target God.
        """,
    ) parsesTo abilities(
        tapForColorless,
        activated(cost(mana("{2}"), tap),
            Step.Do(Effect.ApplyMechanics(listOf(Mechanic.SetTypes(addSubtypes = listOf(SubtypeRef.Literal(Subtype("God"))))),
                arcanum.api.Affected.Objects(target("creature")), Duration.Indefinitely)),
            counters(target("creature")),
            targets = listOf(slot("creature", and(legendary, creature)))),
        activated(cost(mana("{4}"), tap, sacrificeSelf), counters(target("God"), 1, CounterKind.Keyword(Keyword.Indestructible)),
            targets = listOf(slot("God", sub("God")))),
    )

    // CR 702.143a: foretell given to each nonland card in your hand that lacks it, for its own mana cost less {2} (CR 118.7); layer 6
    @Test
    fun visionGorger() = card(
        name = "Vision Gorger",
        cost = "{1}{B}",
        type = "Creature — Demon Cleric",
        pt = "0/3",
        text = """
            Each nonland card in your hand without foretell has foretell. Its foretell cost is equal to its mana cost reduced by {2}. (During your turn, you may pay {2} and exile it from your hand face down. Cast it on a later turn for its foretell cost.)
            Whenever you foretell a card, this creature gets +2/+0 until end of turn.
        """,
    ) parsesTo abilities(
        static(has(Keyword.Foretell(Cost(listOf(CostPart.ItsManaCostLess(ManaCost.parse("{2}")!!))))),
            affects = Objects.Each(and(nonland, not(kw(Keyword.Foretell.Kind)), inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)))),
        triggered(on(EventPattern.KeywordActionDone(arcanum.api.KeywordActionKind.Foretell, PlayerFilter.You, ObjectFilter.Any)), pump(Objects.Self, 2, 0)),
    )

    // CR 101.2: a card that can't enter the battlefield stays where it is; CR 601.3: a spell can't be cast from those zones
    @Test
    fun timewornGlyphstone() = card(
        name = "Timeworn Glyphstone",
        cost = "{2}",
        type = "Artifact",
        text = """
            Nonland permanent cards in graveyards and libraries can't enter the battlefield.
            Players can't cast spells from graveyards or libraries.
        """,
    ) parsesTo abilities(
        static(Mechanic.CantEnterBattlefield, affects = Objects.Each(and(nonland, permanentCard, or(inZone(Zone.Graveyard), inZone(Zone.Library))))),
        playerStatic(Mechanic.CantCast(and(spellFilter, or(inZone(Zone.Graveyard), inZone(Zone.Library)))), players = Players.Each(PlayerFilter.Any)),
    )
}
