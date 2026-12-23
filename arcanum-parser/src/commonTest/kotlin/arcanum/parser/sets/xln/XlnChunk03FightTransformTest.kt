package arcanum.parser.sets.xln

import arcanum.api.AbilityKind
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.Combine
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.CostChange
import arcanum.api.CostPart
import arcanum.api.CounterKind
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.NumericProperty
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.PlayKind
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.SharedQuality
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.anyOneColor
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** XLN chunk 03: fights, the transforming legendary enchantments and artifacts, and the chunk's new wordings. */
class XlnChunk03FightTransformTest {
    private val charge = CounterKind.Named("charge")
    private val eventSpell = Objects.EventObject(EventRole.Object)
    private val inYourGraveyard = and(inZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You))
    private val merfolkYouControl = Objects.Each(and(sub("Merfolk"), you))
    private val vampire = creatureToken("Vampire", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Lifelink))
    /** "If a <kind> card is exiled this way": a card that got to exile (CR 400.7, 608.2c). */
    private fun exiledThisWay(kind: ObjectFilter) =
        Condition.Compare(Value.Count(Objects.Where(Objects.Bound("exiled"), and(kind, inZone(Zone.Exile)))), Comparison.AtLeast, n(1))

    // ---- Fight

    // CR 701.14a (fight), 115.3 ("another": not this creature, which fights it), 608.2d (the "may" is chosen as it resolves)
    @Test
    fun quillwoodBowman() = card(
        name = "Quillwood Bowman",
        cost = "{2}{G}",
        type = "Creature — Human Archer",
        pt = "1/4",
        text = """
            Reach
            When this creature enters, you may have it fight another target creature. (Each deals damage equal to its power to the other.)
        """,
    ) parsesTo abilities(
        Keyword.Reach,
        // "it" is this creature, the one that entered (master's dom rule for "it fights another target creature" reads it as Self)
        triggered(entersSelf, Step.May(listOf(doing(Effect.Fight(Objects.Self, target("creature")))), Players.You),
            targets = listOf(slot("creature", and(another, creature)))),
    )

    // CR 601.2f (the total cost is determined after the targets are chosen: a Dinosaur you control can only be the first target), 122.1,
    // 701.14a, 608.2c ("that creature" is the first target)
    @Test
    fun ferociousTrample() = card(
        name = "Ferocious Trample",
        cost = "{2}{G}",
        type = "Sorcery",
        text = """
            This spell costs {2} less to cast if it targets a Dinosaur you control.
            Put a +1/+1 counter on target creature you control. Then that creature fights target creature you don't control. (Each deals damage equal to its power to the other.)
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(ObjectFilter.Is(Objects.Self), CostChange.Less(ManaCost.parse("{2}")!!, n(1))),
            condition = Condition.ObjectMatches(target("creature"), and(sub("Dinosaur"), you))),
        spell(counters(target("creature")), doing(Effect.Fight(target("creature"), target("second creature"))),
            targets = listOf(slot("creature", creatureYouControl), slot("second creature", and(creature, notYours)))),
    )

    // ---- Transform

    // CR 601.2f (a cost reduction), 122.1 (charge counters), 608.2c ("Then if …" is checked as the ability resolves, not as it triggers), 701.27a;
    // back face: CR 106.6, 603.7a (a delayed trigger made with the mana), 707.10, 707.10c (the copy may get new targets)
    @Test
    fun spellwardTalisman() = cardFaces(Layout.Transform,
        card(
            name = "Spellward Talisman",
            cost = "{4}",
            type = "Artifact",
            text = """
                Instant and sorcery spells you cast cost {1} less to cast.
                Whenever you cast an instant or sorcery spell, put a charge counter on this artifact. Then if there are four or more charge counters on it, you may remove those counters and transform it.
            """,
        ) to abilities(
            static(Mechanic.CostChange(and(or(instant, sorcery), spellFilter, you), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
            triggered(youCast(or(instant, sorcery)), counters(Objects.Self, 1, charge),
                ifThen(Condition.ObjectMatches(Objects.Self, ObjectFilter.HasCounter(charge, atLeast = 4)), Step.May(listOf(
                    doing(Effect.RemoveCounters(Objects.Self, charge, Value.Of(NumericProperty.Counters(charge), Objects.Self, Combine.Single))),
                    transformSelf), Players.You))),
        ),
        card(
            name = "Spellward Springs",
            cost = null,
            type = "Land",
            text = """
                (Transforms from Spellward Talisman.)
                {T}: Add one mana of any color. When that mana is spent to cast an instant or sorcery spell, copy that spell and you may choose new targets for the copy.
            """,
        ) to abilities(
            activated(cost(tap), doing(Effect.AddMana(ManaProduction(anyOneColor(1), whenSpent = Instructions(steps = listOf(ifThen(
                Condition.ObjectMatches(eventSpell, and(or(instant, sorcery), spellFilter)),
                doing(Effect.CopySpell(eventSpell, Players.You, newTargets = true)))))), Players.You))),
        ),
    )

    // CR 701.23a (search), 513.1 + 603.4 (an intervening "if" at the end step), 701.27a; back face: CR 506.4 (removed from combat: it deals and
    // is dealt no combat damage), 701.26b (untap)
    @Test
    fun wayfindersDial() = cardFaces(Layout.Transform,
        card(
            name = "Wayfinder's Dial",
            cost = "{2}",
            type = "Artifact",
            text = """
                {3}, {T}: Search your library for a basic land card, reveal it, put it into your hand, then shuffle.
                At the beginning of your end step, if you control seven or more lands, transform this artifact.
            """,
        ) to abilities(
            activated(cost(mana("{3}"), tap), search(basicLand(), reveal = true), move(Objects.Bound("found"), Zone.Hand), shuffle),
            triggered(yourEndStep, transformSelf, interveningIf = youControl(land, 7)),
        ),
        card(
            name = "Spires of Quetzal",
            cost = null,
            type = "Land",
            text = """
                (Transforms from Wayfinder's Dial.)
                {T}: Add {C}.
                {T}: Untap target attacking creature an opponent controls and remove it from combat.
            """,
        ) to abilities(
            tapForColorless,
            activated(cost(tap), untapIt(target("creature")), doing(Effect.RemoveFromCombat(target("creature"))),
                targets = listOf(slot("creature", and(attacking, creature, opponents)))),
        ),
    )

    // CR 603.2 ("your third spell in a turn": the third spell you cast this turn, those cast before it was on the battlefield included), 701.27a;
    // upkeep: CR 406.1 (exiled), 601.2 (cast from exile this turn)
    @Test
    fun morrowsThunderingGuns() = cardFaces(Layout.Transform,
        card(
            name = "Morrow's Thundering Guns",
            cost = "{3}{R}",
            type = "Legendary Enchantment",
            text = """
                At the beginning of your upkeep, exile the top card of your library. If it's a nonland card, you may cast that card this turn.
                Whenever you cast your third spell in a turn, you may transform Morrow's Thundering Guns.
            """,
        ) to abilities(
            triggered(yourUpkeep, move(Objects.LibraryCards(Players.You, n(1), fromTop = true), Zone.Exile, postBind = "exiled"),
                ifThen(Condition.ObjectMatches(Objects.Bound("exiled"), nonland), doing(Effect.ApplyMechanics(
                    listOf(Mechanic.MayPlay(Zone.Exile, PlayKind.Cast, holder = PlayerFilter.You)), Affected.Objects(Objects.Bound("exiled")), Duration.EndOfTurn)))),
            triggered(Trigger.On(listOf(EventPattern.Cast(ObjectFilter.Any, PlayerFilter.You)), nthThisTurn = 3), mayTransformSelf),
        ),
        card(
            name = "Thunderhead Redoubt",
            cost = null,
            type = "Legendary Land",
            text = """
                (Transforms from Morrow's Thundering Guns.)
                {T}: Add {R}.
                {2}{R}, {T}: Thunderhead Redoubt deals 3 damage to any target.
            """,
        ) to abilities(
            addOne("{R}"),
            activated(cost(mana("{2}{R}"), tap), damage(3, toAny), targets = listOf(anyTarget)),
        ),
    )

    // CR 119.4 (pay life), 503.1 + 603.4 (an intervening "if" at the upkeep), 701.27a; back face: CR 701.21a (sacrifice as a cost), 608.2h (the
    // sacrificed creature's toughness as it last existed)
    @Test
    fun ixtlisBloodVigil() = cardFaces(Layout.Transform,
        card(
            name = "Ixtli's Blood Vigil",
            cost = "{1}{B}",
            type = "Legendary Enchantment",
            text = """
                {1}{B}, Pay 2 life: Draw a card.
                At the beginning of your upkeep, if you have 5 or less life, you may transform Ixtli's Blood Vigil.
            """,
        ) to abilities(
            activated(cost(mana("{1}{B}"), CostPart.PayLife(n(2))), draw(1)),
            triggered(yourUpkeep, mayTransformSelf, interveningIf = Condition.Compare(Value.LifeOf(Players.You), Comparison.AtMost, n(5))),
        ),
        card(
            name = "Shrine of Ixtli",
            cost = null,
            type = "Legendary Land",
            text = """
                (Transforms from Ixtli's Blood Vigil.)
                {T}: Add {B}.
                {T}, Sacrifice a creature: You gain life equal to the sacrificed creature's toughness.
            """,
        ) to abilities(
            addOne("{B}"),
            activated(cost(tap, sacrificeA(creature, preBind = "sacrificed")),
                Step.Do(Effect.GainLife(Players.You, toughness(Objects.Bound("sacrificed"))))),
        ),
    )

    // CR 401.4 (the rest on the bottom in any order), 513.1 + 603.4 (an intervening "if" at the end step), 106.1 (one {G} per creature)
    @Test
    fun verdantRitesOfOztal() = cardFaces(Layout.Transform,
        card(
            name = "Verdant Rites of Oztal",
            cost = "{2}{G}",
            type = "Legendary Enchantment",
            text = """
                When Verdant Rites of Oztal enters, look at the top four cards of your library. You may reveal a creature card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
                At the beginning of your end step, if you control four or more creatures, transform Verdant Rites of Oztal.
            """,
        ) to abilities(
            triggered(entersSelf, *lookAtTopFourTakeOne(creature)),
            triggered(yourEndStep, transformSelf, interveningIf = youControl(creature, 4)),
        ),
        card(
            name = "Oztal, Cradle of Dawn",
            cost = null,
            type = "Legendary Land",
            text = """
                (Transforms from Verdant Rites of Oztal.)
                {T}: Add {G}.
                {T}: Add {G} for each creature you control.
            """,
        ) to abilities(
            addOne("{G}"),
            activated(cost(tap), add(arcanum.api.ManaKind.Fixed(ManaCost.parse("{G}")!!, times = count(creatureYouControl)))),
        ),
    )

    // CR 111.1 (a token), 702.15 (lifelink), 508.1 + 603.2 ("when you attack with three or more creatures": once, as the attackers are declared),
    // 701.27a
    @Test
    fun vanguardsBeachhead() = cardFaces(Layout.Transform,
        card(
            name = "Vanguard's Beachhead",
            cost = "{W}",
            type = "Legendary Enchantment",
            text = """
                When Vanguard's Beachhead enters, create a 1/1 white Vampire creature token with lifelink.
                When you attack with three or more creatures, transform Vanguard's Beachhead.
            """,
        ) to abilities(
            triggered(entersSelf, create(vampire)),
            triggered(Trigger.On(listOf(EventPattern.Attack(creatureYouControl)), oneOrMore = true, atLeast = 3), transformSelf),
        ),
        card(
            name = "Tezca, the First Bastion",
            cost = null,
            type = "Legendary Land",
            text = """
                (Transforms from Vanguard's Beachhead.)
                {T}: Add {W}.
                {2}{W}, {T}: Create a 1/1 white Vampire creature token with lifelink.
            """,
        ) to abilities(
            addOne("{W}"),
            activated(cost(mana("{2}{W}"), tap), create(vampire)),
        ),
    )

    // CR 701.25a (surveil), 608.2c ("Then if …" is checked as it resolves, after the surveil: not an intervening "if"), 701.27a; back face:
    // CR 401.4
    @Test
    fun questForUlmaca() = cardFaces(Layout.Transform,
        card(
            name = "Quest for Ulmaca",
            cost = "{1}{U}",
            type = "Legendary Enchantment",
            text = """
                At the beginning of your upkeep, surveil 1. Then if you have seven or more cards in your graveyard, you may transform Quest for Ulmaca. (Look at the top card of your library. You may put that card into your graveyard.)
            """,
        ) to abilities(
            triggered(yourUpkeep, doing(Effect.Surveil(Players.You, n(1))),
                ifThen(Condition.Exists(inYourGraveyard, atLeast = 7), mayTransformSelf)),
        ),
        card(
            name = "Ulmaca, the Drowned Vault",
            cost = null,
            type = "Legendary Land",
            text = """
                (Transforms from Quest for Ulmaca.)
                {T}: Add {U}.
                {2}{U}, {T}: Look at the top four cards of your library. You may reveal a noncreature, nonland card from among them and put it into your hand. Put the rest on the bottom of your library in any order.
            """,
        ) to abilities(
            addOne("{U}"),
            activated(cost(mana("{2}{U}"), tap), *lookAtTopFourTakeOne(and(not(creature), not(land)))),
        ),
    )

    // ---- The chunk's other wordings

    // CR 603.2 (enters or attacks: one ability, two events), 400.7 + 608.2c (only a card that got to exile counts; nothing when the exile is
    // declined), 115.1
    @Test
    fun bonepitForager() = card(
        name = "Bonepit Forager",
        cost = "{2}{G}",
        type = "Creature — Dinosaur",
        pt = "3/2",
        text = """
            Whenever this creature enters or attacks, you may exile target card from a graveyard. If a creature card is exiled this way, you gain 2 life. If a noncreature card is exiled this way, this creature gets +1/+1 until end of turn.
        """,
    ) parsesTo abilities(
        triggered(entersOrAttacksSelf, Step.May(listOf(
            move(target("card"), Zone.Exile, postBind = "exiled"),
            ifThen(exiledThisWay(creature), gainLife(2)),
            ifThen(exiledThisWay(not(creature)), pump(Objects.Self, 1, 1))), Players.You),
            targets = listOf(slot("card", and(cardFilter, inZone(Zone.Graveyard))))),
    )

    // CR 701.9a (discarded at random), 608.2c (two of the cards discarded this way share a card type, CR 205.2a), 122.1
    @Test
    fun raucousDeckhands() = card(
        name = "Raucous Deckhands",
        cost = "{2}{R}{R}",
        type = "Creature — Human Pirate",
        pt = "3/3",
        text = """
            Trample
            When this creature enters, draw three cards, then discard two cards at random. If two cards that share a card type are discarded this way, put two +1/+1 counters on this creature.
        """,
    ) parsesTo abilities(
        Keyword.Trample,
        triggered(entersSelf, draw(3), doing(Effect.Discard(Players.You, n(2), ObjectFilter.Any, random = true, postBind = "discarded")),
            ifThen(Condition.ObjectMatches(Objects.Where(Objects.Bound("discarded"), ObjectFilter.Shares(SharedQuality.CardType, Objects.Bound("discarded"))),
                ObjectFilter.Any), counters(Objects.Self, 2))),
    )

    // CR 101.2 (a "can't" wins over a permission), 601.2 (casting from a graveyard), 602.5 (an ability that can't be activated, mana abilities
    // too), 700.4 (dies)
    @Test
    fun embersOfTheReviled() = card(
        name = "Embers of the Reviled",
        cost = "{1}{W}",
        type = "Enchantment",
        text = """
            Players can't cast spells from graveyards or activate abilities of cards in graveyards.
            Whenever a creature dies, you gain 1 life.
        """,
    ) parsesTo abilities(
        playerStatic(Mechanic.CantCast(and(spellFilter, inZone(Zone.Graveyard))),
            Mechanic.CantActivate(ObjectFilter.AbilityOf(source = and(cardFilter, inZone(Zone.Graveyard)))), players = Players.Each(PlayerFilter.Any)),
        triggered(dies(creature), gainLife(1)),
    )

    // CR 601.2f (a spell's total cost is set after its targets are chosen), 602.2b (an activated ability's likewise); {2} once, however many of
    // your Merfolk it targets
    @Test
    fun tlaloaKeeperOfTides() = card(
        name = "Tlaloa, Keeper of Tides",
        cost = "{1}{U}{U}",
        type = "Legendary Creature — Merfolk Wizard",
        pt = "2/2",
        text = """
            Spells your opponents cast that target a Merfolk you control cost {2} more to cast.
            Abilities your opponents activate that target a Merfolk you control cost {2} more to activate.
        """,
    ) parsesTo abilities(
        static(Mechanic.CostChange(and(spellFilter, opponents, ObjectFilter.Targets(objects = merfolkYouControl)), CostChange.More(ManaCost.parse("{2}")!!, n(1)))),
        static(Mechanic.CostChange(and(ObjectFilter.AbilityOf(kind = AbilityKind.Activated), opponents, ObjectFilter.Targets(objects = merfolkYouControl)),
            CostChange.More(ManaCost.parse("{2}")!!, n(1)))),
    )

    // CR 701.6a (counter a spell or an activated or triggered ability), 115.1 (what a spell or ability targets), 701.21a (sacrifice as a cost)
    @Test
    fun sirenGaleQuieter() = card(
        name = "Siren Gale-Quieter",
        cost = "{U}",
        type = "Creature — Siren Pirate Wizard",
        pt = "1/1",
        text = """
            Flying
            {U}, Sacrifice this creature: Counter target spell or ability that targets you or a creature you control.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        activated(cost(mana("{U}"), sacrificeSelf), doing(Effect.Counter(target("permanent"))),
            targets = listOf(slot("permanent", and(or(spellFilter, ObjectFilter.Category(ObjectCategory.StackAbility)),
                ObjectFilter.Targets(objects = Objects.Each(and(creature, you)), players = Players.You))))),
    )

    // CR 606.3 (loyalty abilities), 603.7 (a delayed trigger for this turn), 111.4 (the Illusion's ability as the effect defines it), 707.9b
    // (copies except not legendary), 306.5b (each copy enters with its printed loyalty)
    @Test
    fun velisCunningCastaway() = card(
        name = "Velis, Cunning Castaway",
        cost = "{1}{U}{U}",
        type = "Legendary Planeswalker — Jace",
        loyalty = "3",
        text = """
            [+1]: Whenever one or more creatures you control deal combat damage to a player this turn, draw a card, then discard a card.
            [−2]: Create a 2/2 blue Illusion creature token with "When this token becomes the target of a spell, sacrifice it."
            [−5]: Create two tokens that are copies of Velis, except they're not legendary.
        """,
    ) parsesTo abilities(
        loyalty(1, doing(Effect.CreateDelayedTrigger(
            trigger = Trigger.On(listOf(EventPattern.Damage(creatureYouControl, RecipientFilter(players = PlayerFilter.Any), combat = true)),
                oneOrMore = true, batchPerPlayer = true),
            instructions = Instructions(steps = listOf(draw(1), discard(1))),
            duration = Duration.EndOfTurn, repeats = true))),
        loyalty(-2, create(creatureToken("Illusion", listOf(Color.Blue), 2, 2, abilities = listOf(
            triggered(on(EventPattern.BecomesTarget(ObjectFilter.Is(Objects.Self), spellFilter)), doing(Effect.Sacrifice(Objects.Self, by = Players.You))))))),
        loyalty(-5, doing(Effect.CreateToken(arcanum.api.TokenSpec.CopyOf(Objects.Self, except = listOf(arcanum.api.CopyException.Types(
            removeSupertypes = listOf(arcanum.api.Supertype.Legendary)))), n(2), Players.You))),
    )

    // Fixed along the way: "it" in "tap enchanted creature and remove it from combat" is the enchanted creature, the one tapped (CR 506.4,
    // 608.2c); it was read as removing the Aura itself
    @Test
    fun staggeringBlow() = card(
        name = "Staggering Blow",
        cost = "{2}{W}",
        type = "Enchantment — Aura",
        text = """
            Flash
            Enchant creature
            When this Aura enters, tap enchanted creature and remove it from combat.
        """,
    ) parsesTo abilities(
        Keyword.Flash,
        enchant(creature),
        triggered(entersSelf, doing(Effect.Tap(enchanted)), doing(Effect.RemoveFromCombat(enchanted))),
    )
}
