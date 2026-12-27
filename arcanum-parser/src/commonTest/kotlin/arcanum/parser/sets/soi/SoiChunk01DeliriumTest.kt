package arcanum.parser.sets.soi

import arcanum.api.Ability
import arcanum.api.AttackTarget
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.DamageOccurrence
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ObjectCategory
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.RecipientFilter
import arcanum.api.Recipients
import arcanum.api.Step
import arcanum.api.Supertype
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Shadows over Innistrad chunk 01: delirium (an ability word, CR 207.2c): as an intervening "if" (CR 603.4), a static's and an activation's
 * condition, a spell's later paragraph that reads what the paragraphs before it named (CR 608.2c) and one that replaces them ("instead"); a search
 * of all of a player's zones for the cards with an object's name (CR 701.23a, 201.2a).
 */
class SoiChunk01DeliriumTest {
    /** Whether the player whose objects these are is [player]. */
    private fun ownedBy(player: Players): ObjectFilter = ObjectFilter.OwnedBy(PlayerFilter.Is(player))
    private fun controlledBy(player: Players): ObjectFilter = ObjectFilter.ControlledBy(PlayerFilter.Is(player))

    /** You search [player]'s graveyard, hand, and library for any number of cards (or [all] cards) with the same name as [named] and exile them. */
    private fun exilesNamesakes(player: Players, named: Objects, all: Boolean = false): List<Step> = listOf(
        doing(Effect.Search(player, ObjectFilter.SameNameAs(named),
            max = count(and(ownedBy(player), or(inZone(Zone.Graveyard), inZone(Zone.Hand), inZone(Zone.Library)))),
            zones = listOf(Zone.Graveyard, Zone.Hand, Zone.Library), bind = "found", searcher = Players.You, min = if (all) null else n(0))),
        move(Objects.Bound("found"), Zone.Exile))
    private fun shuffles(player: Players): Step = doing(Effect.Shuffle(player))

    /** [player] chooses and sacrifices [count] [filter]. */
    private fun sacrifices(player: Players, filter: ObjectFilter, count: Int = 1): List<Step> = listOf(
        Step.Choose(Choice.Objects(and(filter, controlledBy(player)), n(count), n(count)), bind = "sacrificed", chooser = player),
        doing(Effect.Sacrifice(Objects.Bound("sacrificed"))))
    /** [player] sacrifices one of each of [filters], different permanents, as many as they can (CR 701.21a, 609.3). */
    private fun sacrificesOneOfEach(player: Players, vararg filters: ObjectFilter): List<Step> = listOf(
        Step.Choose(Choice.Objects(and(ObjectFilter.Category(ObjectCategory.Permanent), controlledBy(player)), n(filters.size), n(filters.size),
            oneEach = filters.toList()), bind = "sacrificed", chooser = player),
        doing(Effect.Sacrifice(Objects.Bound("sacrificed"))))

    private val planeswalker: ObjectFilter = ObjectFilter.Type(arcanum.api.CardType.Planeswalker)
    private val eachOpponentsUpkeep = stepBegins(TurnStep.Upkeep, PlayerFilter.Opponent)
    private val threeArtifacts = arcanum.api.Condition.Exists(and(artifact, you), atLeast = 3)

    // CR 608.2c, 608.2h: the spell and its controller as it last existed; 701.23a: "the graveyard, hand, and library of that spell's controller"
    @Test
    fun scalpelDecree() = card(
        name = "Scalpel Decree",
        cost = "{U}",
        type = "Instant",
        text = """
            Counter target sorcery spell.
            Delirium — If there are four or more card types among cards in your graveyard, search the graveyard, hand, and library of that spell's controller for any number of cards with the same name as that spell, exile those cards, then that player shuffles.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Counter(target("spell"))),
            Step.If(delirium, then = exilesNamesakes(Players.ControllerOf(target("spell")), target("spell")) + shuffles(Players.ControllerOf(target("spell")))),
            targets = listOf(slot("spell", and(sorcery, spellFilter))),
        ),
    )

    // CR 608.2c: "that player" and "the exiled card" are the paragraph before's; the exiled card is not a linked ability's (CR 607.2a)
    @Test
    fun plunderTheSkull() = card(
        name = "Plunder the Skull",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Target opponent reveals their hand. You choose a nonland card from it and exile that card.
            Delirium — If there are four or more card types among cards in your graveyard, search that player's graveyard, hand, and library for any number of cards with the same name as the exiled card, exile those cards, then that player shuffles.
        """,
    ) parsesTo abilities(
        spell(
            doing(Effect.Reveal(Objects.Each(and(inZone(Zone.Hand), ownedBy(Players.Target("opponent")))), bind = "revealed")),
            Step.Choose(Choice.Objects(nonland, n(1), n(1), from = Objects.Bound("revealed")), bind = "chosen", chooser = Players.You),
            move(Objects.Bound("chosen"), Zone.Exile, postBind = "exiled"),
            Step.If(delirium, then = exilesNamesakes(Players.Target("opponent"), Objects.Bound("exiled")) + shuffles(Players.Target("opponent"))),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 608.2c, 115.3: "instead that player …": the first paragraph's target player; CR 701.21a: two permanents, as many as they can
    @Test
    fun towardTheAbattoir() = card(
        name = "Toward the Abattoir",
        cost = "{2}{B}",
        type = "Instant",
        text = """
            Target player sacrifices a creature or planeswalker of their choice.
            Delirium — If there are four or more card types among cards in your graveyard, instead that player sacrifices a creature and a planeswalker of their choice.
        """,
    ) parsesTo abilities(
        Ability.Spell(
            Instructions(targets = listOf(targetPlayer), steps = listOf(Step.If(delirium,
                then = sacrificesOneOfEach(Players.Target("player"), creature, planeswalker),
                otherwise = sacrifices(Players.Target("player"), or(creature, planeswalker))))),
            abilityWord = DELIRIUM,
        ),
    )

    // CR 608.2c: what happens instead replaces the whole instruction, the choice of what to sacrifice too: with three artifacts they choose two
    // creatures, and aren't first asked for the one they'd otherwise sacrifice
    @Test
    fun thinTheAssault() = card(
        name = "Thin the Assault",
        cost = "{1}{W}{W}",
        type = "Instant",
        text = """
            Target player sacrifices an attacking creature of their choice.
            Metalcraft — That player sacrifices two attacking creatures of their choice instead if you control three or more artifacts.
        """,
    ) parsesTo abilities(
        Ability.Spell(
            Instructions(targets = listOf(targetPlayer), steps = listOf(Step.If(threeArtifacts,
                then = sacrifices(Players.Target("player"), and(attacking, creature), 2),
                otherwise = sacrifices(Players.Target("player"), and(attacking, creature))))),
            abilityWord = "Metalcraft",
        ),
    )

    // CR 608.2c: the same in one paragraph, in each word order
    @Test
    fun heavierLevy() {
        for ((instead, condition) in listOf(
            "That player sacrifices two creatures of their choice instead if you control three or more artifacts." to threeArtifacts,
            "If you control three or more artifacts, that player sacrifices two creatures of their choice instead." to threeArtifacts,
            "If this spell's mayhem cost was paid, that player sacrifices two creatures of their choice instead." to
                arcanum.api.Condition.Paid(Keyword.Mayhem.Kind, times = 1, of = Objects.Self),
        )) card(
            name = "Heavier Levy",
            cost = "{2}{B}",
            type = "Sorcery",
            text = "Target player sacrifices a creature of their choice. $instead",
        ) parsesTo abilities(
            spell(ifThen(condition, *sacrifices(Players.Target("player"), creature, 2).toTypedArray(),
                otherwise = sacrifices(Players.Target("player"), creature)), targets = listOf(targetPlayer)),
        )
    }

    // CR 608.2c: the same for any instruction on a chosen object: the creature is chosen once, for the counters it gets
    @Test
    fun foundryRegimen() {
        fun trained(count: Int): List<Step> = listOf(
            Step.Choose(Choice.Objects(creatureYouControl, n(1), n(1)), bind = "chosen", chooser = Players.You),
            doing(Effect.PutCounters(Objects.Bound("chosen"), arcanum.api.CounterKind.PowerToughness(1, 1), n(count))))
        card(
            name = "Foundry Regimen",
            cost = "{G}",
            type = "Sorcery",
            text = "Put a +1/+1 counter on a creature you control. If you control three or more artifacts, put two +1/+1 counters on a creature you control instead.",
        ) parsesTo abilities(spell(ifThen(threeArtifacts, *trained(2).toTypedArray(), otherwise = trained(1))))
    }

    // CR 608.2c: only where the card goes is replaced: it is chosen before either happens, and both act on it
    @Test
    fun ditchdiggersFavor() = card(
        name = "Ditchdigger's Favor",
        cost = "{2}{B}",
        type = "Sorcery",
        text = "Return a creature card from your graveyard to your hand. Return that card to the battlefield instead if you control three or more artifacts.",
    ) parsesTo abilities(
        spell(
            Step.Choose(Choice.Objects(inYourGraveyard(creature), n(1), n(1)), bind = "chosen", chooser = Players.You),
            ifThen(threeArtifacts, move(Objects.Bound("chosen"), Zone.Battlefield), otherwise = listOf(move(Objects.Bound("chosen"), Zone.Hand))),
        ),
    )

    // The same wordings on other subjects: the shuffle in a sentence of its own, "its controller's"
    // CR 608.2h: the land's name and controller as it last existed
    @Test
    fun saltTheFurrows() = card(
        name = "Salt the Furrows",
        cost = "{3}{R}",
        type = "Sorcery",
        text = "Exile target nonbasic land. Search its controller's graveyard, hand, and library for any number of cards with the same name as that land and exile them. Then that player shuffles.",
    ) parsesTo abilities(
        spell(
            move(target("land"), Zone.Exile),
            *exilesNamesakes(Players.ControllerOf(target("land")), target("land")).toTypedArray(),
            shuffles(Players.ControllerOf(target("land"))),
            targets = listOf(slot("land", and(not(ObjectFilter.Super(Supertype.Basic)), land))),
        ),
    )

    // CR 701.23b: "all cards": no fewer than there are, where they must be found (the graveyard)
    @Test
    fun uprootTheKin() = card(
        name = "Uproot the Kin",
        cost = "{2}{B}{B}",
        type = "Sorcery",
        text = "Exile target nonblack creature. Search its controller's graveyard, hand, and library for all cards with the same name as that creature and exile them. Then that player shuffles.",
    ) parsesTo abilities(
        spell(
            move(target("creature"), Zone.Exile),
            *exilesNamesakes(Players.ControllerOf(target("creature")), target("creature"), all = true).toTypedArray(),
            shuffles(Players.ControllerOf(target("creature"))),
            targets = listOf(slot("creature", and(not(ObjectFilter.OfColor(Color.Black)), creature))),
        ),
    )

    // CR 608.2c: "that player" in a later paragraph is the target opponent of the first
    @Test
    fun hollowTithe() = card(
        name = "Hollow Tithe",
        cost = "{2}{B}",
        type = "Sorcery",
        text = """
            Target opponent sacrifices an artifact and a creature of their choice.
            If you control a planeswalker, that player loses 2 life.
        """,
    ) parsesTo abilities(
        spell(
            *sacrificesOneOfEach(Players.Target("opponent"), artifact, creature).toTypedArray(),
            ifThen(arcanum.api.Condition.Exists(and(planeswalker, you), atLeast = 1), loseLife(2, Players.Target("opponent"))),
            targets = listOf(targetOpponent),
        ),
    )

    // CR 608.2c, 115.3: "that permanent or player" is the target of the paragraph before; "instead": all of it is replaced
    @Test
    fun volleyOfCinders() = card(
        name = "Volley of Cinders",
        cost = "{3}{R}",
        type = "Sorcery",
        text = """
            Volley of Cinders deals 4 damage to any target.
            Delirium — If there are four or more card types among cards in your graveyard, instead Volley of Cinders deals 5 damage to that permanent or player and the damage can't be prevented.
        """,
    ) parsesTo abilities(
        spell(
            ifThen(delirium, doing(Effect.DealDamage(toAny, n(5), Objects.Self, cantBePrevented = true)), otherwise = listOf(damage(4, toAny))),
            targets = listOf(anyTarget),
        ),
    )

    // CR 608.2c: "those creatures" are the ones the paragraph before affected
    @Test
    fun drillmastersOrder() = card(
        name = "Drillmaster's Order",
        cost = "{1}{W}{W}",
        type = "Sorcery",
        text = """
            Creatures you control get +2/+1 until end of turn.
            Delirium — If there are four or more card types among cards in your graveyard, those creatures also gain vigilance until end of turn.
        """,
    ) parsesTo abilities(
        spell(
            pump(Objects.Each(creatureYouControl), 2, 1),
            ifThen(delirium, gains(Objects.Each(creatureYouControl), Keyword.Vigilance)),
        ),
    )

    // CR 603.2c, 120.3: any damage it deals, once for all the damage it deals at one time; 603.4: the intervening if
    @Test
    fun reckoningSeraph() = card(
        name = "Reckoning Seraph",
        cost = "{6}{W}{W}",
        type = "Creature — Angel",
        pt = "6/6",
        text = """
            Flying
            Delirium — Whenever this creature deals damage, if there are four or more card types among cards in your graveyard, exile target creature an opponent controls.
        """,
    ) parsesTo abilities(
        Keyword.Flying,
        triggered(on(EventPattern.Damage(ObjectFilter.Is(Objects.Self), RecipientFilter(), per = DamageOccurrence.Source)),
            move(target("creature"), Zone.Exile),
            targets = listOf(slot("creature", creatureOpponentControls)), interveningIf = delirium, abilityWord = DELIRIUM),
    )

    // CR 712: a transforming permanent; its back face is green by its colour indicator (CR 204)
    @Test
    fun fallowMists() = cardFaces(Layout.Transform,
        card(
            name = "Fallow Mists",
            cost = "{2}{G}",
            type = "Enchantment",
            text = """
                {B}: Mill a card.
                Delirium — At the beginning of your end step, if there are four or more card types among cards in your graveyard, transform this enchantment.
            """,
        ) to abilities(
            activated(cost(mana("{B}")), mill(1)),
            triggered(yourEndStep, transformSelf, interveningIf = delirium, abilityWord = DELIRIUM),
        ),
        card(
            name = "Elder of the Fallow",
            cost = null,
            type = "Creature — Treefolk",
            pt = "4/4",
            colorIndicator = "G",
            text = "Trample, hexproof",
        ) to abilities(Keyword.Trample, Keyword.Hexproof),
    )

    @Test
    fun toadstoolTender() = card(
        name = "Toadstool Tender",
        cost = "{1}{G}",
        type = "Creature — Human Druid",
        pt = "2/1",
        text = """
            {T}: Add {B} or {G}.
            Delirium — This creature has deathtouch as long as there are four or more card types among cards in your graveyard.
        """,
    ) parsesTo abilities(
        addEither("B", "G"),
        static(has(Keyword.Deathtouch), condition = delirium).copy(abilityWord = DELIRIUM),
    )

    // CR 608.2c: the condition is checked after the creatures are exiled
    @Test
    fun judgeTheWicked() = card(
        name = "Judge the Wicked",
        cost = "{4}{W}{W}",
        type = "Sorcery",
        text = """
            Exile all creatures.
            Delirium — Create a 4/4 white Angel creature token with flying if there are four or more card types among cards in your graveyard.
        """,
    ) parsesTo abilities(
        spell(move(Objects.Each(creature), Zone.Exile)),
        Ability.Spell(
            Instructions(steps = listOf(ifThen(delirium, create(creatureToken("Angel", listOf(Color.White), 4, 4, abilities = listOf(Keyword.Flying)))))),
            abilityWord = DELIRIUM,
        ),
    )

    // CR 503.1a, 603.4: each opponent's own upkeep, "that player" the one whose upkeep it is
    @Test
    fun chitteringHellkin() = card(
        name = "Chittering Hellkin",
        cost = "{1}{R}",
        type = "Creature — Devil",
        pt = "2/1",
        text = """
            When this creature enters, it deals 1 damage to each opponent.
            Delirium — At the beginning of each opponent's upkeep, if there are four or more card types among cards in your graveyard, this creature deals 1 damage to that player.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, damage(1, eachOpponent)),
        triggered(eachOpponentsUpkeep, damage(1, Recipients(players = Players.EventPlayer)), interveningIf = delirium, abilityWord = DELIRIUM),
    )

    @Test
    fun mastiffOfTheMire() = card(
        name = "Mastiff of the Mire",
        cost = "{4}{B}",
        type = "Creature — Zombie Dog",
        pt = "5/3",
        text = "Delirium — This creature has menace as long as there are four or more card types among cards in your graveyard. (A creature with menace can't be blocked except by two or more creatures.)",
    ) parsesTo abilities(
        static(has(Keyword.Menace), condition = delirium).copy(abilityWord = DELIRIUM),
    )

    // CR 508.4: the token enters attacking, its controller choosing what it attacks
    @Test
    fun unstoppableSlime() = card(
        name = "Unstoppable Slime",
        cost = "{2}{G}",
        type = "Creature — Ooze",
        pt = "3/3",
        text = "Delirium — Whenever this creature attacks, if there are four or more card types among cards in your graveyard, create a 3/3 green Ooze creature token that's tapped and attacking.",
    ) parsesTo abilities(
        triggered(attacksSelf,
            doing(Effect.CreateToken(creatureToken("Ooze", listOf(Color.Green), 3, 3), n(1), Players.You, tapped = true, attacking = AttackTarget.Chosen)),
            interveningIf = delirium, abilityWord = DELIRIUM),
    )

    @Test
    fun zealotsBullock() = card(
        name = "Zealot's Bullock",
        cost = "{3}{W}",
        type = "Creature — Ox",
        pt = "2/5",
        text = "Delirium — This creature gets +1/+0 and has vigilance as long as there are four or more card types among cards in your graveyard.",
    ) parsesTo abilities(
        static(pt(1, 0), has(Keyword.Vigilance), condition = delirium).copy(abilityWord = DELIRIUM),
    )

    @Test
    fun thicketDireBoar() = card(
        name = "Thicket Dire Boar",
        cost = "{4}{G}{G}",
        type = "Creature — Boar Horror",
        pt = "6/6",
        text = "Delirium — This creature has trample as long as there are four or more card types among cards in your graveyard.",
    ) parsesTo abilities(
        static(has(Keyword.Trample), condition = delirium).copy(abilityWord = DELIRIUM),
    )

    // CR 602.5b: "Activate only if"; 701.27: transforming into the face with that name triggers its ability; the target is chosen as it is put on
    // the Stack, whether to destroy it as it resolves (CR 603.3d, 608.2d)
    @Test
    fun courteousTraveler() = cardFaces(Layout.Transform,
        card(
            name = "Courteous Traveler",
            cost = "{2}{B}",
            type = "Creature — Human",
            pt = "2/3",
            text = "Delirium — {2}{B}: Transform this creature. Activate only if there are four or more card types among cards in your graveyard.",
        ) to abilities(
            activated(cost(mana("{2}{B}")), transformSelf, rules = anyTime.copy(condition = delirium)).copy(abilityWord = DELIRIUM),
        ),
        card(
            name = "Fiend-Ridden Crone",
            cost = null,
            type = "Creature — Human Shaman",
            pt = "4/3",
            colorIndicator = "B",
            text = "When this creature transforms into Fiend-Ridden Crone, you may destroy target creature.",
        ) to abilities(
            triggered(on(EventPattern.Transform(and(ObjectFilter.Is(Objects.Self), ObjectFilter.Named("Fiend-Ridden Crone")))),
                Step.May(listOf(destroy(target("creature"))), player = Players.You),
                targets = listOf(slot("creature", creature))),
        ),
    )

    @Test
    fun franticCopyist() = card(
        name = "Frantic Copyist",
        cost = "{1}{U}",
        type = "Creature — Human Wizard",
        pt = "0/3",
        text = """
            When this creature enters, each opponent mills three cards.
            Delirium — At the beginning of each opponent's upkeep, if there are four or more card types among cards in your graveyard, that player mills three cards.
        """,
    ) parsesTo abilities(
        triggered(entersSelf, mill(3, Players.Each(PlayerFilter.Opponent))),
        triggered(eachOpponentsUpkeep, mill(3, Players.EventPlayer), interveningIf = delirium, abilityWord = DELIRIUM),
    )
}
