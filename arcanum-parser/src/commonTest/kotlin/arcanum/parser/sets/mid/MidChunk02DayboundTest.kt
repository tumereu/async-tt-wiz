package arcanum.parser.sets.mid

import arcanum.api.Ability
import arcanum.api.Affected
import arcanum.api.CardType
import arcanum.api.Choice
import arcanum.api.Color
import arcanum.api.ColorRef
import arcanum.api.Condition
import arcanum.api.Cost
import arcanum.api.CostPart
import arcanum.api.Duration
import arcanum.api.Effect
import arcanum.api.EventPattern
import arcanum.api.EventRole
import arcanum.api.Instructions
import arcanum.api.Keyword
import arcanum.api.Layout
import arcanum.api.ManaCost
import arcanum.api.ManaKind
import arcanum.api.ManaProduction
import arcanum.api.Mechanic
import arcanum.api.Modification
import arcanum.api.ObjectFilter
import arcanum.api.Comparison
import arcanum.api.Objects
import arcanum.api.PlayerFilter
import arcanum.api.Players
import arcanum.api.Recipients
import arcanum.api.RecipientFilter
import arcanum.api.Step
import arcanum.api.Subtype
import arcanum.api.SubtypeRef
import arcanum.api.TargetKind
import arcanum.api.Trigger
import arcanum.api.TurnStep
import arcanum.api.Value
import arcanum.api.Zone
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.cardFaces
import arcanum.parser.cube.thisWay
import kotlin.test.Test

/** MID chunk 02: Daybound and Nightbound (CR 702.145) on transforming double-faced cards. Invented names, the real cards' oracle text. */
class MidChunk02DayboundTest {
    private val dayboundText = "Daybound (If a player casts no spells during their own turn, it becomes night next turn.)"
    private val nightboundText = "Nightbound (If a player casts at least two spells during their own turn, it becomes day next turn.)"
    private val wolfOrWerewolf = or(sub("Wolf"), sub("Werewolf"))
    private val wolf = creatureToken("Wolf", listOf(Color.Green), 2, 2)
    private val notYours = ObjectFilter.ControlledBy(PlayerFilter.Not(PlayerFilter.You))
    private fun loyalty(amount: Int, vararg steps: Step) =
        Ability.Activated(Cost(listOf(CostPart.Loyalty(Value.Fixed(amount)))), Instructions(steps = steps.toList()), anyTime)
    private fun add(mana: String, kept: Duration? = null) =
        doing(Effect.AddMana(ManaProduction(ManaKind.Fixed(ManaCost.parse(mana)!!), keptUntil = kept), Players.You))
    private val becomesBlocked = on(EventPattern.BecomesBlocked(ObjectFilter.Is(Objects.Self), ObjectFilter.Any))
    private val blockersShrink = triggered(becomesBlocked, pump(Objects.Each(and(creature, ObjectFilter.Blocking(Objects.Self))), -1, -1))

    /** A creature front face and its back face with only keywords besides daybound and nightbound. */
    private fun vanilla(front: String, cost: String, type: String, frontPt: String, back: String, backPt: String, color: String,
                        frontKeywords: List<Pair<String, Ability>> = emptyList(), backKeywords: List<Pair<String, Ability>> = frontKeywords) =
        cardFaces(Layout.Transform,
            card(
                name = front,
                cost = cost,
                type = type,
                text = (frontKeywords.map { it.first } + dayboundText).joinToString("\n"),
                pt = frontPt,
            ) to abilities(*(frontKeywords.map { it.second } + Keyword.Daybound).toTypedArray()),
            card(
                name = back,
                cost = null,
                type = "Creature — Werewolf",
                text = (backKeywords.map { it.first } + nightboundText).joinToString("\n"),
                pt = backPt,
                colorIndicator = color,
            ) to abilities(*(backKeywords.map { it.second } + Keyword.Nightbound).toTypedArray()),
        )

    // CR 702.8a, 611.2b: both parts of the +1 last until your next turn; CR 614.1c: the counter as each creature enters; CR 205.1a: the 0 makes
    // it a creature instead of a planeswalker
    @Test
    fun arlinnThePacksHope() = cardFaces(Layout.Transform,
        card(
            name = "Vessa, the Pack's Promise",
            cost = "{2}{R}{G}",
            type = "Legendary Planeswalker — Vessa",
            loyalty = "4",
            text = """
                $dayboundText
                [+1]: Until your next turn, you may cast creature spells as though they had flash, and each creature you control enters with an additional +1/+1 counter on it.
                [−3]: Create two 2/2 green Wolf creature tokens.
            """,
        ) to abilities(
            Keyword.Daybound,
            loyalty(1,
                doing(Effect.ApplyMechanics(listOf(Mechanic.CastAsThoughFlash(and(creature, spellFilter))), Affected.Players(Players.You), Duration.UntilYourNextTurn)),
                doing(Effect.ApplyMechanics(listOf(Mechanic.Replacement(EventPattern.ZoneChange(and(creature, you), to = Zone.Battlefield),
                    modify = listOf(Modification.EntersWithCounters(p1p1, n(1))))), null, Duration.UntilYourNextTurn)),
            ),
            loyalty(-3, create(wolf, n(2))),
        ),
        card(
            name = "Vessa, the Moon's Wrath",
            cost = null,
            type = "Legendary Planeswalker — Vessa",
            loyalty = "4",
            colorIndicator = "RG",
            text = """
                $nightboundText
                [+2]: Add {R}{G}.
                [0]: Until end of turn, Vessa becomes a 5/5 Werewolf creature with trample, indestructible, and haste.
            """,
        ) to abilities(
            Keyword.Nightbound,
            loyalty(2, add("{R}{G}")),
            loyalty(0, untilEndOfTurn(Objects.Self,
                Mechanic.SetTypes(add = listOf(CardType.Creature), addSubtypes = listOf(SubtypeRef.Literal(Subtype("Werewolf"))), replaceTypes = true, replaceSubtypes = true),
                Mechanic.SetPowerToughness(n(5), n(5)),
                Mechanic.GainAbilities(listOf(Keyword.Trample, Keyword.Indestructible, Keyword.Haste)))),
        ),
    )

    // CR 509.1h, 611.2c: the creatures blocking it as the trigger resolves get -1/-1; CR 603.10a: a blocker that died, by its last controller
    @Test
    fun banebladeScoundrel() = cardFaces(Layout.Transform,
        card(
            name = "Duskblade Cutpurse",
            cost = "{3}{B}",
            type = "Creature — Human Rogue Werewolf",
            text = """
                Whenever this creature becomes blocked, each creature blocking it gets -1/-1 until end of turn.
                $dayboundText
            """,
            pt = "4/3",
        ) to abilities(blockersShrink, Keyword.Daybound),
        card(
            name = "Duskclaw Ravager",
            cost = null,
            type = "Creature — Werewolf",
            text = """
                Whenever this creature becomes blocked, each creature blocking it gets -1/-1 until end of turn.
                Whenever a creature blocking this creature dies, that creature's controller loses 1 life.
                $nightboundText
            """,
            pt = "5/4",
            colorIndicator = "B",
        ) to abilities(
            blockersShrink,
            triggered(dies(and(creature, ObjectFilter.Blocking(Objects.Self))), loseLife(1, Players.ControllerOf(Objects.EventObject(EventRole.Before)))),
            Keyword.Nightbound,
        ),
    )

    // CR 701.27i: as it transforms into the Aura face, its controller attaches it to a player of their choice (CR 701.3a-b, 303.4d)
    @Test
    fun curseOfLeeches() = cardFaces(Layout.Transform,
        card(
            name = "Curse of Bloodworms",
            cost = "{2}{B}",
            type = "Enchantment — Aura Curse",
            text = """
                Enchant player
                As this permanent transforms into Curse of Bloodworms, attach it to a player.
                At the beginning of enchanted player's upkeep, they lose 1 life and you gain 1 life.
                $dayboundText
            """,
        ) to abilities(
            Keyword.Enchant(TargetKind.Players(PlayerFilter.Any)),
            Ability.Static(listOf(Mechanic.Replacement(EventPattern.Transform(and(ObjectFilter.Is(Objects.Self), ObjectFilter.Named("Curse of Bloodworms"))),
                modify = listOf(Modification.AsTransforms(listOf(
                    Step.Choose(Choice.Player(PlayerFilter.AttachableBy(Objects.Self)), bind = "player", chooser = Players.You),
                    doing(Effect.Attach(Objects.Self, Recipients(players = Players.Bound("player")))),
                ))))), affects = Affected.Objects(Objects.Self)),
            triggered(stepBegins(TurnStep.Upkeep, PlayerFilter.Is(Players.AttachedTo(Objects.Self))), loseLife(1, Players.EventPlayer), gainLife(1)),
            Keyword.Daybound,
        ),
        card(
            name = "Bloodworm Lurker",
            cost = null,
            type = "Creature — Leech Horror",
            text = """
                Lifelink
                $nightboundText
            """,
            pt = "4/4",
            colorIndicator = "B",
        ) to abilities(Keyword.Lifelink, Keyword.Nightbound),
    )

    // CR 702.21a: ward with a discard cost; CR 400.7, 608.2c: only creature cards that got to exile count, the life loss and gain once for each
    @Test
    fun graveyardTrespasser() {
        val inGraveyard = and(cardFilter, inZone(Zone.Graveyard))
        val drain = listOf(loseLife(1, Players.Each(PlayerFilter.Opponent)), gainLife(1))
        val exiledCreatures = Objects.Where(Objects.Bound("exiled"), creature)
        cardFaces(Layout.Transform,
            card(
                name = "Cairn Trespasser",
                cost = "{2}{B}",
                type = "Creature — Human Werewolf",
                text = """
                    Ward—Discard a card.
                    Whenever this creature enters or attacks, exile up to one target card from a graveyard. If a creature card was exiled this way, each opponent loses 1 life and you gain 1 life.
                    $dayboundText
                """,
                pt = "3/3",
            ) to abilities(
                Keyword.Ward(cost(discardACard)),
                triggered(entersOrAttacksSelf, move(target("card"), Zone.Exile, postBind = "exiled").thisWay(),
                    ifThen(Condition.Compare(Value.Count(exiledCreatures), Comparison.AtLeast, n(1)), *drain.toTypedArray()),
                    targets = listOf(slot("card", inGraveyard, min = 0))),
                Keyword.Daybound,
            ),
            card(
                name = "Cairn Glutton",
                cost = null,
                type = "Creature — Werewolf",
                text = """
                    Ward—Discard a card.
                    Whenever this creature enters or attacks, exile up to two target cards from graveyards. For each creature card exiled this way, each opponent loses 1 life and you gain 1 life.
                    $nightboundText
                """,
                pt = "4/4",
                colorIndicator = "B",
            ) to abilities(
                Keyword.Ward(cost(discardACard)),
                triggered(entersOrAttacksSelf, move(target("cards"), Zone.Exile, postBind = "exiled").thisWay(),
                    Step.Repeat(Value.Count(exiledCreatures), drain),
                    targets = listOf(slot("cards", inGraveyard, min = 0, max = 2))),
                Keyword.Nightbound,
            ),
        )
    }

    // CR 701.14a: the fight; CR 115.3: "another target" is a Wolf or Werewolf other than this creature
    @Test
    fun tovolarsHuntmaster() = cardFaces(Layout.Transform,
        card(
            name = "Vrenna's Huntmaster",
            cost = "{4}{G}{G}",
            type = "Creature — Human Werewolf",
            text = """
                When this creature enters, create two 2/2 green Wolf creature tokens.
                $dayboundText
            """,
            pt = "6/6",
        ) to abilities(triggered(entersSelf, create(wolf, n(2))), Keyword.Daybound),
        card(
            name = "Vrenna's Packleader",
            cost = null,
            type = "Creature — Werewolf",
            text = """
                Whenever this creature enters or attacks, create two 2/2 green Wolf creature tokens.
                {2}{G}{G}: Another target Wolf or Werewolf you control fights target creature you don't control.
                $nightboundText
            """,
            pt = "7/7",
            colorIndicator = "G",
        ) to abilities(
            triggered(entersOrAttacksSelf, create(wolf, n(2))),
            activated(manaCost("{2}{G}{G}"), doing(Effect.Fight(target("permanent"), target("creature"))),
                targets = listOf(slot("permanent", and(another, wolfOrWerewolf, you)), slot("creature", and(creature, notYours)))),
            Keyword.Nightbound,
        ),
    )

    // CR 603.4: the upkeep trigger checks three Wolves and/or Werewolves; CR 732.1: it becomes night, then CR 701.27a: the chosen Human
    // Werewolves transform (any number, zero included)
    @Test
    fun tovolarDireOverlord() {
        val drawOnHit = triggered(on(EventPattern.Damage(and(wolfOrWerewolf, you), RecipientFilter(players = PlayerFilter.Any), combat = true)), draw(1))
        cardFaces(Layout.Transform,
            card(
                name = "Korvash, Dire Overlord",
                cost = "{1}{R}{G}",
                type = "Legendary Creature — Human Werewolf",
                text = """
                    Whenever a Wolf or Werewolf you control deals combat damage to a player, draw a card.
                    At the beginning of your upkeep, if you control three or more Wolves and/or Werewolves, it becomes night. Then transform any number of Human Werewolves you control.
                    Daybound
                """,
                pt = "3/3",
            ) to abilities(
                drawOnHit,
                triggered(yourUpkeep,
                    doing(Effect.BecomeDayOrNight(night = true)),
                    Step.Choose(Choice.Objects(and(sub("Human"), sub("Werewolf"), you), min = n(0), max = null), bind = "transformed", chooser = Players.You),
                    doing(Effect.Transform(Objects.Bound("transformed"))),
                    interveningIf = Condition.Exists(and(wolfOrWerewolf, you), 3)),
                Keyword.Daybound,
            ),
            card(
                name = "Korvash, the Midnight Scourge",
                cost = null,
                type = "Legendary Creature — Werewolf",
                text = """
                    Whenever a Wolf or Werewolf you control deals combat damage to a player, draw a card.
                    {X}{R}{G}: Target Wolf or Werewolf you control gets +X/+0 and gains trample until end of turn.
                    Nightbound
                """,
                pt = "4/4",
                colorIndicator = "RG",
            ) to abilities(
                drawOnHit,
                Ability.Activated(manaCost("{X}{R}{G}"), Instructions(
                    targets = listOf(slot("permanent", and(wolfOrWerewolf, you))),
                    steps = listOf(untilEndOfTurn(target("permanent"), Mechanic.ModifyPowerToughness(Value.Announced("X"), n(0)), Mechanic.GainAbilities(listOf(Keyword.Trample)))),
                    announced = listOf("X")), anyTime),
                Keyword.Nightbound,
            ),
        )
    }

    @Test
    fun birdAdmirer() = vanilla("Feather Watcher", "{2}{G}", "Creature — Human Archer Werewolf", "1/4", "Plume Shredder", "3/5", "G",
        listOf("Reach" to Keyword.Reach))

    // CR 610.3: exiled until this creature leaves; CR 701.27: also when it transforms into this face (day after night)
    @Test
    fun brutalCathar() = cardFaces(Layout.Transform,
        card(
            name = "Grim Cathar",
            cost = "{2}{W}",
            type = "Creature — Human Soldier Werewolf",
            text = """
                Whenever this creature enters or transforms into Grim Cathar, exile target creature an opponent controls until this creature leaves the battlefield.
                $dayboundText
            """,
            pt = "2/2",
        ) to abilities(
            Ability.Triggered(Trigger.On(listOf(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), to = Zone.Battlefield),
                EventPattern.Transform(and(ObjectFilter.Is(Objects.Self), ObjectFilter.Named("Grim Cathar"))))),
                Instructions(targets = listOf(slot("creature", creatureOpponentControls)),
                    steps = listOf(doing(Effect.Move(target("creature"), arcanum.api.Destination(Zone.Exile), untilLeaves = Objects.Self))))),
            Keyword.Daybound,
        ),
        card(
            name = "Moonrage Bruiser",
            cost = null,
            type = "Creature — Werewolf",
            text = """
                First strike
                Ward—Pay 3 life.
                $nightboundText
            """,
            pt = "3/3",
            colorIndicator = "W",
        ) to abilities(Keyword.FirstStrike, Keyword.Ward(cost(CostPart.PayLife(n(3)))), Keyword.Nightbound),
    )

    // CR 702.21a: ward {1} by day, ward {3} by night
    @Test
    fun burlyBreaker() = vanilla("Hulking Breaker", "{3}{G}{G}", "Creature — Human Werewolf", "6/5", "Dire-Strain Wrecker", "8/7", "G",
        listOf("Ward {1} (Whenever this creature becomes the target of a spell or ability an opponent controls, counter it unless that player pays {1}.)"
            to Keyword.Ward(manaCost("{1}"))),
        listOf("Ward {3} (Whenever this creature becomes the target of a spell or ability an opponent controls, counter it unless that player pays {3}.)"
            to Keyword.Ward(manaCost("{3}"))))

    @Test
    fun fangbladeBrigand() {
        val firstStrike = activated(manaCost("{1}{R}"), pump(Objects.Self, 1, 0, Mechanic.GainAbilities(listOf(Keyword.FirstStrike))))
        cardFaces(Layout.Transform,
            card(
                name = "Fangblade Bandit",
                cost = "{3}{R}",
                type = "Creature — Human Werewolf",
                text = """
                    {1}{R}: This creature gets +1/+0 and gains first strike until end of turn.
                    $dayboundText
                """,
                pt = "3/4",
            ) to abilities(firstStrike, Keyword.Daybound),
            card(
                name = "Fangblade Ripper",
                cost = null,
                type = "Creature — Werewolf",
                text = """
                    {1}{R}: This creature gets +1/+0 and gains first strike until end of turn.
                    {4}{R}: Creatures you control get +2/+0 until end of turn.
                    $nightboundText
                """,
                pt = "4/5",
                colorIndicator = "R",
            ) to abilities(firstStrike, activated(manaCost("{4}{R}"), pump(Objects.Each(creatureYouControl), 2, 0)), Keyword.Nightbound),
        )
    }

    @Test
    fun harvesttideInfiltrator() = vanilla("Harvestmoon Infiltrator", "{2}{R}", "Creature — Human Werewolf", "3/2", "Harvestmoon Assailant", "4/4", "R",
        listOf("Trample" to Keyword.Trample))

    // CR 613.1f: the back face gives other Wolves and Werewolves you control trample
    @Test
    fun houndTamer() {
        val counter = activated(manaCost("{3}{G}"), counters(target("creature")), targets = listOf(slot("creature", creature)))
        cardFaces(Layout.Transform,
            card(
                name = "Hound Trainer",
                cost = "{2}{G}",
                type = "Creature — Human Werewolf",
                text = """
                    Trample
                    {3}{G}: Put a +1/+1 counter on target creature.
                    $dayboundText
                """,
                pt = "3/3",
            ) to abilities(Keyword.Trample, counter, Keyword.Daybound),
            card(
                name = "Untrained Pup",
                cost = null,
                type = "Creature — Werewolf",
                text = """
                    Trample
                    Other Wolves and Werewolves you control have trample.
                    {3}{G}: Put a +1/+1 counter on target creature.
                    $nightboundText
                """,
                pt = "4/4",
                colorIndicator = "G",
            ) to abilities(
                Keyword.Trample,
                static(has(Keyword.Trample), affects = Objects.Each(and(another, wolfOrWerewolf, you))),
                counter,
                Keyword.Nightbound,
            ),
        )
    }

    // CR 106.4, 500.5: the attack mana stays until end of turn
    @Test
    fun kessigNaturalist() {
        val mana = Ability.Triggered(attacksSelf, Instructions(steps = listOf(
            doing(Effect.AddMana(ManaProduction(ManaKind.Choose(n(1), listOf(ColorRef.Literal(Color.Red), ColorRef.Literal(Color.Green))), keptUntil = Duration.EndOfTurn), Players.You)))))
        cardFaces(Layout.Transform,
            card(
                name = "Kessel Naturalist",
                cost = "{R}{G}",
                type = "Creature — Human Werewolf",
                text = """
                    Whenever this creature attacks, add {R} or {G}. Until end of turn, you don't lose this mana as steps and phases end.
                    $dayboundText
                """,
                pt = "2/2",
            ) to abilities(mana, Keyword.Daybound),
            card(
                name = "Lord of the Kessel Wood",
                cost = null,
                type = "Creature — Werewolf",
                text = """
                    Other Wolves and Werewolves you control get +1/+1.
                    Whenever this creature attacks, add {R} or {G}. Until end of turn, you don't lose this mana as steps and phases end.
                    $nightboundText
                """,
                pt = "3/3",
                colorIndicator = "RG",
            ) to abilities(static(pt(1, 1), affects = Objects.Each(and(another, wolfOrWerewolf, you))), mana, Keyword.Nightbound),
        )
    }

    // CR 506.2: the attack trigger's "defending player" is the player this creature attacks
    @Test
    fun outlandLiberator() {
        val artifactOrEnchantment = or(artifact, enchantment)
        val sacrifice = activated(cost(mana("{1}"), sacrificeSelf), destroy(target("permanent")), targets = listOf(slot("permanent", artifactOrEnchantment)))
        cardFaces(Layout.Transform,
            card(
                name = "Outland Freer",
                cost = "{1}{G}",
                type = "Creature — Human Werewolf",
                text = """
                    {1}, Sacrifice this creature: Destroy target artifact or enchantment.
                    $dayboundText
                """,
                pt = "2/2",
            ) to abilities(sacrifice, Keyword.Daybound),
            card(
                name = "Frenzied Snarebreaker",
                cost = null,
                type = "Creature — Werewolf",
                text = """
                    {1}, Sacrifice this creature: Destroy target artifact or enchantment.
                    Whenever this creature attacks, destroy target artifact or enchantment defending player controls.
                    $nightboundText
                """,
                pt = "3/3",
                colorIndicator = "G",
            ) to abilities(
                sacrifice,
                triggered(attacksSelf, destroy(target("permanent")), targets = listOf(slot("permanent",
                    and(artifactOrEnchantment, ObjectFilter.ControlledBy(PlayerFilter.Is(Players.DefendingPlayerOf(Objects.Self))))))),
                Keyword.Nightbound,
            ),
        )
    }

    @Test
    fun recklessStormseeker() = cardFaces(Layout.Transform,
        card(
            name = "Reckless Stormchaser",
            cost = "{2}{R}",
            type = "Creature — Human Werewolf",
            text = """
                At the beginning of combat on your turn, target creature you control gets +1/+0 and gains haste until end of turn.
                $dayboundText
            """,
            pt = "2/3",
        ) to abilities(
            triggered(beginningOfCombatOnYourTurn, pump(target("creature"), 1, 0, has(Keyword.Haste)), targets = listOf(slot("creature", creatureYouControl))),
            Keyword.Daybound,
        ),
        card(
            name = "Storm-Charged Shredder",
            cost = null,
            type = "Creature — Werewolf",
            text = """
                At the beginning of combat on your turn, target creature you control gets +2/+0 and gains trample and haste until end of turn.
                $nightboundText
            """,
            pt = "3/4",
            colorIndicator = "R",
        ) to abilities(
            triggered(beginningOfCombatOnYourTurn, pump(target("creature"), 2, 0, has(Keyword.Trample, Keyword.Haste)), targets = listOf(slot("creature", creatureYouControl))),
            Keyword.Nightbound,
        ),
    )

    @Test
    fun shadyTraveler() = vanilla("Shady Wanderer", "{2}{B}", "Creature — Human Werewolf", "2/3", "Stalking Prowler", "4/4", "B",
        listOf("Menace (This creature can't be blocked except by two or more creatures.)" to Keyword.Menace))

    // CR 603.2: each instant or sorcery spell you cast pumps it, more by night
    @Test
    fun spellrunePainter() = cardFaces(Layout.Transform,
        card(
            name = "Spellrune Scribe",
            cost = "{2}{R}",
            type = "Creature — Human Shaman Werewolf",
            text = """
                Whenever you cast an instant or sorcery spell, this creature gets +1/+1 until end of turn.
                $dayboundText
            """,
            pt = "2/3",
        ) to abilities(triggered(youCast(or(instant, sorcery)), pump(Objects.Self, 1, 1)), Keyword.Daybound),
        card(
            name = "Spellrune Yowler",
            cost = null,
            type = "Creature — Werewolf",
            text = """
                Whenever you cast an instant or sorcery spell, this creature gets +2/+2 until end of turn.
                $nightboundText
            """,
            pt = "3/4",
            colorIndicator = "R",
        ) to abilities(triggered(youCast(or(instant, sorcery)), pump(Objects.Self, 2, 2)), Keyword.Nightbound),
    )

    // CR 509.1b: can't be blocked; CR 120.3: a combat damage trigger draws (and loots by day)
    @Test
    fun suspiciousStowaway() = cardFaces(Layout.Transform,
        card(
            name = "Suspicious Deckhand",
            cost = "{1}{U}",
            type = "Creature — Human Rogue Werewolf",
            text = """
                This creature can't be blocked.
                Whenever this creature deals combat damage to a player, draw a card, then discard a card.
                $dayboundText
            """,
            pt = "1/1",
        ) to abilities(static(Mechanic.CantBeBlocked), triggered(combatDamageToAPlayer, draw(1), discard(1)), Keyword.Daybound),
        card(
            name = "Seafaring Wolfman",
            cost = null,
            type = "Creature — Werewolf",
            text = """
                This creature can't be blocked.
                Whenever this creature deals combat damage to a player, draw a card.
                $nightboundText
            """,
            pt = "2/1",
            colorIndicator = "U",
        ) to abilities(static(Mechanic.CantBeBlocked), triggered(combatDamageToAPlayer, draw(1)), Keyword.Nightbound),
    )

    @Test
    fun tavernRuffian() = vanilla("Taproom Ruffian", "{3}{R}", "Creature — Human Warrior Werewolf", "2/5", "Taproom Smasher", "6/5", "R")

    @Test
    fun tirelessHauler() = vanilla("Tireless Porter", "{4}{G}", "Creature — Human Werewolf", "4/5", "Dire-Strain Mauler", "6/6", "G",
        listOf("Vigilance" to Keyword.Vigilance))

    // CR 613.1f: by night, Wolves and Werewolves you control (this one included) have haste
    @Test
    fun villageWatch() = cardFaces(Layout.Transform,
        card(
            name = "Hamlet Watch",
            cost = "{4}{R}",
            type = "Creature — Human Werewolf",
            text = """
                Haste
                $dayboundText
            """,
            pt = "4/3",
        ) to abilities(Keyword.Haste, Keyword.Daybound),
        card(
            name = "Hamlet Reavers",
            cost = null,
            type = "Creature — Werewolf",
            text = """
                Wolves and Werewolves you control have haste.
                $nightboundText
            """,
            pt = "5/4",
            colorIndicator = "R",
        ) to abilities(static(has(Keyword.Haste), affects = Objects.Each(and(wolfOrWerewolf, you))), Keyword.Nightbound),
    )
}
