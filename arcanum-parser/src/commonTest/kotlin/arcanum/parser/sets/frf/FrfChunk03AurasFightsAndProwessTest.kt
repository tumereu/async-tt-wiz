package arcanum.parser.sets.frf

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Comparison
import arcanum.api.Condition
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** FRF chunk 03: Auras (CR 303.4), fights (CR 701.14), mills (CR 701.17) and creatures with prowess (CR 702.108). */
class FrfChunk03AurasFightsAndProwessTest {
    private val prowessText = "Prowess (Whenever you cast a noncreature spell, this creature gets +1/+1 until end of turn.)"
    private val notYours = and(creature, ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You)))
    private fun each(filter: ObjectFilter) = Objects.Each(filter)

    // ---- Auras

    // CR 303.4e, 109.5 ("you" is the Aura's controller), 303.4b (an Aura on a player isn't on a creature), 608.2h, 613.4c
    @Test
    fun eldersDaydream() {
        val yourAurasOnCreatures = count(and(sub("Aura"), you, ObjectFilter.Attached(to = each(creature))))
        card(
            name = "Elder's Daydream",
            cost = "{3}{W}",
            type = "Enchantment — Aura",
            text = """
                Enchant creature
                When this Aura enters, draw a card for each Aura you control that's attached to a creature.
                Enchanted creature gets +1/+1 for each Aura you control that's attached to a creature.
            """,
        ) parsesTo abilities(
            enchant(creature),
            triggered(entersSelf, doing(Effect.Draw(Players.You, yourAurasOnCreatures))),
            static(Mechanic.ModifyPowerToughness(yourAurasOnCreatures, yourAurasOnCreatures), affects = enchanted),
        )
    }

    // the same phrase about other attachments and other hosts
    @Test
    fun attachedToAnotherKindOfPermanent() = card(
        name = "Harness Inspector",
        cost = "{2}{W}",
        type = "Creature — Human Artificer",
        pt = "2/2",
        text = "When this creature enters, draw a card for each Equipment you control that's attached to a creature you control.",
    ) parsesTo abilities(
        triggered(entersSelf, doing(Effect.Draw(Players.You, count(and(equipment, you, ObjectFilter.Attached(to = each(creatureYouControl))))))),
    )

    // CR 611.3a (the condition is checked continuously), 105.2 (a permanent of both colours is one of either)
    @Test
    fun theFiveRunemarks() {
        fun runemark(name: String, cost: String, keyword: Keyword, word: String, reminder: String, a: Pair<Color, String>, b: Pair<Color, String>) = card(
            name = name,
            cost = cost,
            type = "Enchantment — Aura",
            text = """
                Enchant creature
                Enchanted creature gets +2/+2.
                Enchanted creature has $word as long as you control a ${a.second} or ${b.second} permanent.$reminder
            """,
        ) parsesTo abilities(
            enchant(creature),
            static(pt(2, 2), affects = enchanted),
            static(has(keyword), affects = enchanted, condition = Condition.Exists(
                and(or(ObjectFilter.OfColor(ColorRef.Literal(a.first)), ObjectFilter.OfColor(ColorRef.Literal(b.first))), permanentFilter, you), atLeast = 1)),
        )
        val (white, blue, black) = Triple(Color.White to "white", Color.Blue to "blue", Color.Black to "black")
        val (red, green) = (Color.Red to "red") to (Color.Green to "green")
        runemark("Dunehold Runemark", "{2}{W}", Keyword.Vigilance, "vigilance", "", black, green)
        runemark("Skytrail Runemark", "{2}{U}", Keyword.Flying, "flying", "", red, white)
        runemark("Swiftblade Runemark", "{2}{R}", Keyword.FirstStrike, "first strike", "", white, black)
        runemark("Gravemire Runemark", "{2}{B}", Keyword.Deathtouch, "deathtouch",
            " (Any amount of damage it deals to a creature is enough to destroy it.)", green, blue)
        runemark("Frostclaw Runemark", "{2}{G}", Keyword.Trample, "trample", "", blue, red)
    }

    // CR 115.1d: the counter's target is its own, not the enchanted creature
    @Test
    fun forebearsGrudge() = card(
        name = "Forebear's Grudge",
        cost = "{B}{B}",
        type = "Enchantment — Aura",
        text = """
            Enchant creature
            When this Aura enters, put a +1/+1 counter on target creature you control.
            Enchanted creature gets -1/-1.
        """,
    ) parsesTo abilities(
        enchant(creature),
        triggered(entersSelf, counters(target("creature")), targets = listOf(slot("creature", creatureYouControl))),
        static(pt(-1, -1), affects = enchanted),
    )

    // CR 603.10a: the creature's toughness as it last existed; CR 107.3i, 608.2h: one X, found once
    @Test
    fun fruitOfTheEldestBough() {
        val x = toughness(Objects.EventObject(EventRole.Before))
        card(
            name = "Fruit of the Eldest Bough",
            cost = "{3}{G}",
            type = "Enchantment — Aura",
            text = """
                Enchant creature
                When enchanted creature dies, you gain X life and draw X cards, where X is its toughness.
            """,
        ) parsesTo abilities(
            enchant(creature),
            triggered(dies(ObjectFilter.Is(enchanted)), Step.BindValue(x, "X"), doing(Effect.GainLife(Players.You, Value.Bound("X"))),
                doing(Effect.Draw(Players.You, Value.Bound("X")))),
        )
    }

    // ---- Fights

    // CR 614.12a (chosen before it enters), 607.2m (only the chosen option's ability exists); CR 505.1a: the precombat main phase and every postcombat one;
    // CR 605.1b: a triggered ability of a phase beginning isn't a mana ability; CR 603.6a, 701.14a
    @Test
    fun borderlandSiege() = card(
        name = "Borderland Siege",
        cost = "{3}{G}",
        type = "Enchantment",
        text = """
            As this enchantment enters, choose Khans or Dragons.
            • Khans — At the beginning of each of your main phases, add {G}{G}.
            • Dragons — Whenever a creature you control with flying enters, you may have it fight target creature you don't control.
        """,
    ) parsesTo abilities(
        Ability.Static(
            listOf(Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
                Step.Choose(Choice.Option(listOf("Khans", "Dragons")), bind = "option", chooser = Players.You, remember = true)))))),
            affects = Affected.Objects(Objects.Self),
        ),
        triggered(
            Trigger.On(listOf(EventPattern.StepBegins(TurnStep.PrecombatMain, PlayerFilter.You), EventPattern.StepBegins(TurnStep.PostcombatMain, PlayerFilter.You))),
            doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse("{G}{G}")!!)), Players.You)),
            triggersOnlyIf = Condition.RememberedOption("option", "Khans"),
        ),
        triggered(
            enters(and(creature, you, kw(Keyword.Flying.kind))),
            Step.May(listOf(doing(Effect.Fight(Objects.EventObject(EventRole.After), target("creature")))), Players.You),
            targets = listOf(slot("creature", notYours)),
            triggersOnlyIf = Condition.RememberedOption("option", "Dragons"),
        ),
    )

    // CR 701.40a; CR 603.4 (the "if" is an intervening one), 708.8 (turned face up any way), 701.14a
    @Test
    fun frostclawWarCaller() = card(
        name = "Frostclaw War Caller",
        cost = "{4}{G}{G}",
        type = "Creature — Human Shaman",
        pt = "4/5",
        text = """
            When this creature enters, manifest the top card of your library. (Put that card onto the battlefield face down as a 2/2 creature. Turn it face up any time for its mana cost if it's a creature card.)
            Whenever a permanent you control is turned face up, if it's a creature, you may have it fight target creature you don't control.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, manifest()),
        triggered(on(EventPattern.TurnedFaceUp(and(permanentFilter, you))),
            Step.May(listOf(doing(Effect.Fight(Objects.EventObject(EventRole.Object), target("creature")))), Players.You),
            targets = listOf(slot("creature", notYours)),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Object), creature)),
    )

    // ---- Mills

    private fun oneOfEach(vararg kinds: ObjectFilter): Step =
        Step.Choose(Choice.Objects(and(or(*kinds), ObjectFilter.InZone(Zone.Graveyard), ObjectFilter.OwnedBy(PlayerFilter.You)), n(2), n(2), oneEach = kinds.toList()),
            bind = "chosen", chooser = Players.You)

    // CR 608.2c (the milled cards are there to return), 608.2d, 115.10a (chosen as it resolves, no targets), 609.3 (as many of the two as there are)
    @Test
    fun abruptSalvage() = card(
        name = "Abrupt Salvage",
        cost = "{3}{G}",
        type = "Instant",
        text = "Mill four cards, then return a creature card and a land card from your graveyard to your hand.",
    ) parsesTo abilities(spell(mill(4), oneOfEach(creature, land), move(Objects.Bound("chosen"), Zone.Hand)))

    // the same wording to the battlefield
    @Test
    fun oneOfEachToTheBattlefield() = card(
        name = "Twofold Exhumation",
        cost = "{4}{W}{B}",
        type = "Sorcery",
        text = "Return an artifact card and an enchantment card from your graveyard to the battlefield tapped.",
    ) parsesTo abilities(spell(oneOfEach(artifact, enchantment), move(Objects.Bound("chosen"), Zone.Battlefield, tapped = true)))

    // CR 700.2a, 107.3a: X is announced once for either mode; CR 121.2, 701.17a
    @Test
    fun raptStudy() {
        val each = Players.Each(PlayerFilter.Any)
        card(
            name = "Rapt Study",
            cost = "{X}{U}{U}",
            type = "Sorcery",
            text = """
                Choose one —
                • Each player draws X cards.
                • Each player mills X cards.
            """,
        ) parsesTo abilities(Ability.Spell(Instructions(announced = listOf("X"), modes = modes(
            mode(doing(Effect.Draw(each, Value.Announced("X")))),
            mode(doing(Effect.Mill(each, Value.Announced("X")))),
        ))))
    }

    // CR 608.2c: counted after the mill; "that creature" is the target
    @Test
    fun vigorOfTheDead() = card(
        name = "Vigor of the Dead",
        cost = "{1}{B}",
        type = "Sorcery",
        text = "Choose target creature. Mill three cards, then put a +1/+1 counter on that creature for each creature card in your graveyard. (To mill three cards, put the top three cards of your library into your graveyard.)",
    ) parsesTo abilities(
        spell(mill(3), counters(target("creature"), count(inYourGraveyard(creature))), targets = listOf(slot("creature", creature))),
    )

    // CR 115.1d: any player, not only the damaged one
    @Test
    fun thoughtstripDragon() = card(
        name = "Thoughtstrip Dragon",
        cost = "{4}{U}{U}",
        type = "Creature — Dragon",
        pt = "4/4",
        text = """
            Flying
            Whenever this creature deals combat damage to an opponent, target player mills four cards.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(players = PlayerFilter.Opponent), combat = true)),
            mill(4, Players.Target("player")), targets = listOf(targetPlayer)),
    )

    // ---- Prowess

    // CR 115.1d, 603.4: the "if" doesn't follow the trigger condition, so any creature may be the target; CR 608.2h: both powers as it resolves
    @Test
    fun keenEyeRetaliators() = card(
        name = "Keen-Eye Retaliators",
        cost = "{4}{U}{U}",
        type = "Creature — Djinn Monk",
        pt = "4/5",
        text = """
            $prowessText
            Whenever this creature attacks, you may return target creature to its owner's hand if its power is less than this creature's power.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        triggered(attacksSelf,
            ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.Power(Comparison.Less, power(Objects.Self))),
                Step.May(listOf(move(target("creature"), Zone.Hand)), Players.You)),
            targets = listOf(slot("creature", creature))),
    )

    // the strict comparison with "greater" and another number
    @Test
    fun strictlyGreaterThanANumber() = card(
        name = "Measured Banishing",
        cost = "{2}{W}",
        type = "Sorcery",
        text = "Exile target creature if its toughness is greater than the number of cards in your hand.",
    ) parsesTo abilities(
        spell(ifThen(Condition.ObjectMatches(target("creature"), ObjectFilter.Toughness(Comparison.Greater, count(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You))))),
            move(target("creature"), Zone.Exile)), targets = listOf(slot("creature", creature))),
    )

    // CR 702.20, 702.9, 702.108a
    @Test
    fun prowessWithAnotherKeyword() {
        card(name = "Wyrmbell Acolyte", cost = "{2}{W}", type = "Creature — Human Monk", pt = "2/2", text = "Vigilance\n$prowessText") parsesTo
            abilities(Keyword.Vigilance, Keyword.Prowess)
        card(name = "Petal Way Djinn", cost = "{3}{U}", type = "Creature — Djinn Monk", pt = "2/3", text = "Flying\n$prowessText") parsesTo
            abilities(Keyword.Flying, Keyword.Prowess)
    }

    // CR 603.6c, 700.4
    @Test
    fun skytrailSage() = card(
        name = "Skytrail Sage",
        cost = "{1}{U}",
        type = "Creature — Human Monk",
        pt = "1/1",
        text = """
            $prowessText
            When this creature dies, draw a card.
        """,
    ) parsesTo abilities(Keyword.Prowess, triggered(diesSelf, draw(1)))

    // CR 603.6a, 115.1d
    @Test
    fun petalEyeMystics() = card(
        name = "Petal-Eye Mystics",
        cost = "{3}{W}",
        type = "Creature — Human Monk",
        pt = "3/2",
        text = """
            $prowessText
            When this creature enters, return target enchantment card from your graveyard to your hand.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        triggered(entersSelf, move(target("card"), Zone.Hand), targets = listOf(slot("card", inYourGraveyard(enchantment)))),
    )

    // CR 603.2: two abilities that trigger on the same spell
    @Test
    fun hazeflameAdept() = card(
        name = "Hazeflame Adept",
        cost = "{3}{U}",
        type = "Creature — Human Monk",
        pt = "3/3",
        text = """
            $prowessText
            Whenever you cast a noncreature spell, target creature gains flying until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        triggered(youCast(noncreatureSpell), gains(target("creature"), Keyword.Flying), targets = listOf(slot("creature", creature))),
    )

    // CR 111.3: the token has prowess too
    @Test
    fun abbeyInstructor() = card(
        name = "Abbey Instructor",
        cost = "{2}{W}",
        type = "Creature — Human Monk",
        pt = "2/2",
        text = """
            $prowessText
            Whenever you cast a noncreature spell, create a 1/1 white Monk creature token with prowess.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        triggered(youCast(noncreatureSpell), create(creatureToken("Monk", listOf(Color.White), 1, 1, abilities = listOf(Keyword.Prowess)))),
    )

    // CR 118.12 (paid as it resolves), 107.4e (hybrid mana), 603.3d (the target is chosen before)
    @Test
    fun renZhao() = card(
        name = "Ren Zhao, the Wordless Gale",
        cost = "{2}{U}",
        type = "Legendary Creature — Human Monk",
        pt = "3/2",
        text = """
            $prowessText
            Whenever you cast a noncreature spell, you may pay {R/W}{R/W}. If you do, target creature gains double strike until end of turn.
        """,
    ) parsesTo abilities(
        Keyword.Prowess,
        triggered(youCast(noncreatureSpell),
            Step.Pay(cost(mana("{R/W}{R/W}")), payer = Players.You, mandatory = false, bind = "paid"),
            ifThen(Condition.Did("paid"), gains(target("creature"), Keyword.DoubleStrike)),
            targets = listOf(slot("creature", creature))),
    )
}
