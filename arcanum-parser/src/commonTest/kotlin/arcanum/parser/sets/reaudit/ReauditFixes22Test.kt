package arcanum.parser.sets.reaudit

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/**
 * Re-audit fixes, batch 22 (push 2026-12-22): a permission to cast "[kind] spells" from a zone is about the spell, judged on the face or
 * half cast as it would be on the Stack (CR 601.3e, 709.3a, 712.8c, 716.3a): the kind is the permission's resulting spell, and the
 * permission is on every card of the zone (the engine judges each way of casting it). Each test fails before the fix.
 */
class ReauditFixes22Test {
    private val owned = ObjectFilter.OwnedBy(PlayerFilter.You)
    private fun cardsIn(zone: Zone, vararg more: ObjectFilter) = Objects.Each(ObjectFilter.And(listOf(inZone(zone), owned) + more))
    private val battle = ObjectFilter.Type(CardType.Battle)
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val permanentSpell = or(artifact, battle, creature, enchantment, planeswalker)
    private fun cast(from: Zone, resultingSpell: ObjectFilter?, perTurn: Int? = null, topOnly: Boolean = from == Zone.Library, withoutPaying: Boolean = false) =
        Mechanic.MayPlay(from, PlayKind.Cast, resultingSpell = resultingSpell, perTurn = perTurn, topOnly = topOnly, withoutPaying = withoutPaying,
            holder = PlayerFilter.You)
    private fun finality() = Mechanic.Replacement(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Affected), to = Zone.Battlefield),
        modify = listOf(Modification.EntersWithCounters(CounterKind.Finality, n(1))))

    // Lurrus of the Dream-Den: "a permanent spell with mana value 2 or less" is the spell (CR 601.3e)
    @Test
    fun onceEachTurnPermanentSpellFromGraveyard() = card(
        name = "Dreamgate Warden", cost = "{1}{W}{B}", type = "Legendary Creature — Cat Nightmare", pt = "3/2",
        text = "Once during each of your turns, you may cast a permanent spell with mana value 2 or less from your graveyard.",
    ) parsesTo abilities(
        static(cast(Zone.Graveyard, and(permanentSpell, manaValue(Comparison.AtMost, 2)), perTurn = 1), affects = cardsIn(Zone.Graveyard),
            condition = Condition.YourTurn),
    )

    // Johann, Apprentice Sorcerer: "an instant or sorcery spell from the top of your library", any turn (CR 601.3e example)
    @Test
    fun onceEachTurnInstantOrSorceryFromTheTop() = card(
        name = "Apprentice of Tides", cost = "{2}{U}{R}", type = "Legendary Creature — Human Wizard", pt = "2/4",
        text = "Once each turn, you may cast an instant or sorcery spell from the top of your library.",
    ) parsesTo abilities(
        static(cast(Zone.Library, or(instant, sorcery), perTurn = 1), affects = cardsIn(Zone.Library)),
    )

    // Cemetery Illuminator: "if it shares a card type with a card exiled with this creature": "it" is the spell (CR 601.3e, 607.2a)
    @Test
    fun onceEachTurnSpellSharingACardTypeFromTheTop() = card(
        name = "Gravelight Seer", cost = "{1}{U}{U}", type = "Creature — Spirit", pt = "3/2",
        text = "Once each turn, you may cast a spell from the top of your library if it shares a card type with a card exiled with this creature.",
    ) parsesTo abilities(
        static(cast(Zone.Library, ObjectFilter.Shares(SharedQuality.CardType, Objects.Remembered("exiled")), perTurn = 1), affects = cardsIn(Zone.Library)),
    )

    // Maestros Ascendancy: the kind is the spell's; the additional cost and the exile as the permission's (CR 601.2f, 614.1a)
    @Test
    fun onceEachTurnFromGraveyardByAnAdditionalCost() = card(
        name = "Ascendant Pact", cost = "{U}{B}{R}", type = "Enchantment",
        text = "Once during each of your turns, you may cast an instant or sorcery spell from your graveyard by sacrificing a creature in addition to " +
            "paying its other costs. If a spell cast this way would be put into your graveyard, exile it instead.",
    ) parsesTo abilities(
        static(cast(Zone.Graveyard, or(instant, sorcery), perTurn = 1).copy(additionalCost = cost(sacrificeA(creature)), then = Destination(Zone.Exile),
            thenInsteadOf = Zone.Graveyard), affects = cardsIn(Zone.Graveyard), condition = Condition.YourTurn),
    )

    // Zaffai and the Tempests: "an instant or sorcery spell from your hand without paying its mana cost" (CR 601.3e, 712.8c)
    @Test
    fun onceEachTurnFreeInstantOrSorceryFromHand() = card(
        name = "Tempest Duo", cost = "{5}{U}{R}", type = "Legendary Creature — Human Bard Sorcerer", pt = "5/7",
        text = "Once during each of your turns, you may cast an instant or sorcery spell from your hand without paying its mana cost.",
    ) parsesTo abilities(
        static(cast(Zone.Hand, or(instant, sorcery), perTurn = 1, withoutPaying = true), affects = cardsIn(Zone.Hand), condition = Condition.YourTurn),
    )

    // Vizier of the Menagerie, Garruk's Horde: "creature spells from the top of your library" (the CR 601.3e example)
    @Test
    fun creatureSpellsFromTheTop() = card(
        name = "Herdcaller of the Wilds", cost = "{3}{G}{G}", type = "Creature — Elf Druid", pt = "4/4",
        text = "You may cast creature spells from the top of your library.",
    ) parsesTo abilities(
        static(cast(Zone.Library, creature), affects = cardsIn(Zone.Library)),
    )

    // Errant and Giada: "spells with flash or flying": the spell's keywords (CR 601.3e)
    @Test
    fun spellsWithFlashOrFlyingFromTheTop() = card(
        name = "Skyward Duo", cost = "{1}{G}{U}", type = "Legendary Creature — Human Scout", pt = "2/3",
        text = "You may cast spells with flash or flying from the top of your library.",
    ) parsesTo abilities(
        static(cast(Zone.Library, or(kw(Keyword.Flash), kw(Keyword.Flying))), affects = cardsIn(Zone.Library)),
    )

    // Mystic Forge: "artifact spells and colorless spells": a spell of either kind (CR 601.3e)
    @Test
    fun twoKindsOfSpellsFromTheTop() = card(
        name = "Clockwork Anvil", cost = "{4}", type = "Artifact",
        text = "You may cast artifact spells and colorless spells from the top of your library.",
    ) parsesTo abilities(
        static(cast(Zone.Library, or(artifact, ObjectFilter.Colorless)), affects = cardsIn(Zone.Library)),
    )

    // Traveling Chocobo: lands are played from the top, "Bird spells" cast (CR 305.1, 601.3e)
    @Test
    fun landsAndBirdSpellsFromTheTop() = card(
        name = "Wandering Roc Rider", cost = "{2}{G}", type = "Creature — Bird", pt = "3/2",
        text = "You may play lands and cast Bird spells from the top of your library.",
    ) parsesTo abilities(
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Play, topOnly = true, holder = PlayerFilter.You), affects = Objects.Each(and(land, inZone(Zone.Library), owned))),
        static(cast(Zone.Library, sub("Bird")), affects = cardsIn(Zone.Library)),
    )

    // Glarb, Calamity's Augur: "spells with mana value 4 or greater": the spell's mana value (CR 601.3e)
    @Test
    fun landsAndSpellsByManaValueFromTheTop() = card(
        name = "Bogwise Augur", cost = "{B}{G}{U}", type = "Legendary Creature — Frog Wizard Noble", pt = "2/4",
        text = "You may play lands and cast spells with mana value 4 or greater from the top of your library.",
    ) parsesTo abilities(
        static(Mechanic.MayPlay(Zone.Library, PlayKind.Play, topOnly = true, holder = PlayerFilter.You), affects = Objects.Each(and(land, inZone(Zone.Library), owned))),
        static(cast(Zone.Library, manaValue(Comparison.AtLeast, 4)), affects = cardsIn(Zone.Library)),
    )

    // Wrenn and Realmbreaker's emblem: one permission to play lands and cast permanent spells, the spell judged as the face cast (CR 305.1,
    // 601.3e)
    @Test
    fun landsAndPermanentSpellsFromGraveyard() = card(
        name = "Realmbreaker Shrine", cost = "{3}{G}", type = "Enchantment",
        text = "You may play lands and cast permanent spells from your graveyard.",
    ) parsesTo abilities(
        static(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Play, resultingSpell = permanentSpell, holder = PlayerFilter.You), affects = cardsIn(Zone.Graveyard)),
    )

    // Serra Paragon: a land played or a permanent spell with mana value 3 or less cast, once each turn (CR 305.1, 601.3e)
    @Test
    fun onceEachTurnLandOrPermanentSpellFromGraveyard() = card(
        name = "Gravewing Paragon", cost = "{2}{W}{W}", type = "Creature — Angel", pt = "3/4",
        text = "Once during each of your turns, you may play a land from your graveyard or cast a permanent spell with mana value 3 or less from your " +
            "graveyard. If you do, it gains \"When this permanent is put into a graveyard from the battlefield, exile it and you gain 2 life.\"",
    ) parsesTo abilities(
        static(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Play, perTurn = 1, holder = PlayerFilter.You, resultingSpell = and(permanentSpell, manaValue(Comparison.AtMost, 3)),
            spellGets = listOf(Mechanic.GainAbilities(listOf(triggered(on(EventPattern.ZoneChange(ObjectFilter.Is(Objects.Self), from = Zone.Battlefield, to = Zone.Graveyard)),
                move(Objects.EventObject(EventRole.After), Zone.Exile, postBind = "exiled"), gainLife(2)))))),
            affects = cardsIn(Zone.Graveyard), condition = Condition.YourTurn),
    )

    // Muldrotha, the Gravetide: one permission for a land card and one for a spell of each permanent type, the type the spell's (CR 601.3e)
    @Test
    fun aPermanentSpellOfEachTypeFromGraveyard() = card(
        name = "Gravetide Colossus", cost = "{3}{B}{G}{U}", type = "Legendary Creature — Elemental Avatar", pt = "6/6",
        text = "During each of your turns, you may play a land and cast a permanent spell of each permanent type from your graveyard.",
    ) parsesTo abilities(
        static(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Play, perTurn = 1, holder = PlayerFilter.You), affects = Objects.Each(and(land, *yourGraveyard.toTypedArray())),
            condition = Condition.YourTurn),
        *listOf(artifact, battle, creature, enchantment, planeswalker).map { type ->
            static(cast(Zone.Graveyard, type, perTurn = 1), affects = cardsIn(Zone.Graveyard), condition = Condition.YourTurn)
        }.toTypedArray(),
    )

    // Omnipresence's wording: the mana value is the spell's, a split card's half (CR 709.3a, 601.3e)
    @Test
    fun freeSpellsByManaValueFromHand() = card(
        name = "Omnipotent Presence", cost = "{5}{W}{W}", type = "Enchantment",
        text = "You may cast spells with mana value less than or equal to the number of creatures you control from your hand without paying their mana costs.",
    ) parsesTo abilities(
        static(cast(Zone.Hand, ObjectFilter.ManaValue(Comparison.AtMost, count(creatureYouControl)), withoutPaying = true), affects = cardsIn(Zone.Hand)),
    )

    // Dracogenesis: "Dragon spells" cast from the hand for free (CR 601.3e)
    @Test
    fun freeDragonSpells() = card(
        name = "Wyrmgenesis Rite", cost = "{6}{R}{R}", type = "Enchantment",
        text = "You may cast Dragon spells without paying their mana costs.",
    ) parsesTo abilities(
        static(cast(Zone.Hand, sub("Dragon"), withoutPaying = true), affects = cardsIn(Zone.Hand)),
    )

    // Leonardo, Sewer Samurai: "creature spells with power or toughness 1 or less" (CR 601.3e), a finality counter on what they become
    @Test
    fun smallCreatureSpellsFromGraveyardDuringYourTurn() = card(
        name = "Sewerblade Sensei", cost = "{3}{W}", type = "Legendary Creature — Mutant Ninja Turtle", pt = "3/3",
        text = "During your turn, you may cast creature spells with power or toughness 1 or less from your graveyard. If you cast a spell this way, " +
            "that creature enters with a finality counter on it.",
    ) parsesTo abilities(
        static(cast(Zone.Graveyard, and(creature, or(power(Comparison.AtMost, 1), ObjectFilter.Toughness(Comparison.AtMost, n(1))))).copy(spellGets = listOf(finality())),
            affects = cardsIn(Zone.Graveyard), condition = Condition.YourTurn),
    )

    // Intrepid Paleontologist: "Dinosaur creature spells from among cards you own exiled with this creature" (CR 601.3e, 607.2a)
    @Test
    fun dinosaurSpellsFromAmongExiledWith() = card(
        name = "Fossil Dig Savant", cost = "{1}{G}", type = "Creature — Human Druid", pt = "2/2",
        text = "You may cast Dinosaur creature spells from among cards you own exiled with this creature. If you cast a spell this way, that creature " +
            "enters with a finality counter on it.",
    ) parsesTo abilities(
        static(cast(Zone.Exile, and(sub("Dinosaur"), creature)).copy(spellGets = listOf(finality())),
            affects = cardsIn(Zone.Exile, ObjectFilter.Is(Objects.Remembered("exiled")))),
    )

    // Noctis, Prince of Lucis: "artifact spells from your graveyard by paying 3 life" (CR 601.3e, 601.2f)
    @Test
    fun artifactSpellsFromGraveyardPayingLife() = card(
        name = "Crownless Heir", cost = "{1}{W}{U}{B}", type = "Legendary Creature — Human Noble", pt = "4/3",
        text = "You may cast artifact spells from your graveyard by paying 3 life in addition to paying their other costs. If you cast a spell this way, " +
            "that artifact enters with a finality counter on it.",
    ) parsesTo abilities(
        static(cast(Zone.Graveyard, artifact).copy(additionalCost = cost(CostPart.PayLife(n(3))), spellGets = listOf(finality())), affects = cardsIn(Zone.Graveyard)),
    )

    // The Great Work's chapter: "instant and sorcery spells from any graveyard" until end of turn (CR 601.3e, 611.2c)
    @Test
    fun instantAndSorcerySpellsFromAnyGraveyard() = card(
        name = "Great Unmaking R22", cost = "{2}{R}", type = "Sorcery",
        text = "Until end of turn, you may cast instant and sorcery spells from any graveyard.",
    ) parsesTo abilities(
        spell(doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, resultingSpell = or(instant, sorcery), holder = PlayerFilter.You)),
            Affected.Objects(Objects.Each(inZone(Zone.Graveyard))), Duration.EndOfTurn))),
    )

    // Chainer, Nightmare Adept: "a creature spell from your graveyard this turn" (CR 601.3e)
    @Test
    fun aCreatureSpellFromGraveyardThisTurn() = card(
        name = "Nightmare Binder", cost = "{2}{B}{R}", type = "Legendary Creature — Human Minion", pt = "3/2",
        text = "Discard a card: You may cast a creature spell from your graveyard this turn. Activate only once each turn.",
    ) parsesTo abilities(
        activated(cost(CostPart.Discard(CostObjects.Choose(cardFilter, count = n(1)))), doing(Effect.ApplyMechanics(listOf(Mechanic.MayPlay(Zone.Graveyard, PlayKind.Cast, perTurn = 1,
            resultingSpell = creature, holder = PlayerFilter.You)), Affected.Objects(cardsIn(Zone.Graveyard)), Duration.EndOfTurn)),
            rules = anyTime.copy(perTurn = 1)),
    )
}
