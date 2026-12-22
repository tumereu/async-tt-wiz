package arcanum.parser.sets.mh1

import arcanum.api.*
import arcanum.parser.cube.abilities
import arcanum.parser.cube.card
import arcanum.parser.cube.parsesTo
import kotlin.test.Test

/** The MH1 sweep's parser probes: siblings of the set's parser fixes, with invented cards on real cards' wordings. */
class Mh1SweepTest {
    private val enterCreatureYouControl = enters(and(another, creature, you))
    private val hellbent = Condition.Not(Condition.Exists(and(inZone(Zone.Hand), ObjectFilter.OwnedBy(PlayerFilter.You)), atLeast = 1))
    private val planeswalker = ObjectFilter.Type(CardType.Planeswalker)
    private val playerOrPlaneswalker = TargetSlot("player or planeswalker", TargetKind.Either(planeswalker, PlayerFilter.Any),
        min = Value.Fixed(1), max = Value.Fixed(1))

    // ---- "the chosen type" after a card-type choice worded as a list (chunk 14: Winding Way's "Choose creature or land. … of the chosen
    // type" read as a creature type). Its sibling: a list chosen as the permanent enters ("choose artifact, creature, … or sorcery"), read
    // as a choice of an object and its "chosen type" as a creature type (Cloud Key's wording)

    // CR 205.2a, 614.12, 607.2d, 601.2f: a card type chosen as it enters, and spells of that card type cost less
    @Test
    fun aCardTypeListChosenAsItEntersIsACardType() = card(name = "Keystone of Cloudsong", cost = "{3}", type = "Artifact",
        text = """
            As this artifact enters, choose artifact, creature, enchantment, instant, or sorcery.
            Spells you cast of the chosen type cost {1} less to cast.
        """.trimIndent(),
    ) parsesTo abilities(
        static(Mechanic.Replacement(EventPattern.ZoneChange(isSelf, to = Zone.Battlefield), modify = listOf(Modification.AsEnters(listOf(
            Step.Choose(Choice.CardType(listOf(CardType.Artifact, CardType.Creature, CardType.Enchantment, CardType.Instant, CardType.Sorcery)),
                bind = "type", chooser = Players.You, remember = true)))))),
        static(Mechanic.CostChange(and(spellFilter, you, ObjectFilter.Type(CardTypeRef.Remembered("type"))), CostChange.Less(ManaCost.parse("{1}")!!, n(1)))),
    )

    // ---- "it" after a condition about this object is this object (chunk 13: Answered Prayers' "If this enchantment isn't a creature, it
    // becomes …" in a trigger about another creature). Its siblings: other verbs ("it deals", Mana Vault's wording, "untap it"), as a sentence
    // of its own and after an intervening "if", in a trigger about another creature

    // CR 603.4, 608.2c: the intervening "if" names this artifact: it untaps, not the creature that entered
    @Test
    fun anInterveningIfAboutThisArtifactNamesItForUntapIt() = card(name = "Watchful Reliquary", cost = "{2}", type = "Artifact",
        text = "Whenever another creature you control enters, if this artifact is tapped, untap it.",
    ) parsesTo abilities(
        triggered(enterCreatureYouControl, untapIt(Objects.Self), interveningIf = Condition.ObjectMatches(Objects.Self, tapped)),
    )

    // CR 603.4, 608.2c: also in a trigger about another creature attacking: this artifact untaps, not the attacking creature
    @Test
    fun anInterveningIfAboutThisArtifactNamesItInAnAttackTrigger() = card(name = "Vigilant Reliquary", cost = "{2}", type = "Artifact",
        text = "Whenever another creature you control attacks, if this artifact is tapped, untap it.",
    ) parsesTo abilities(
        triggered(on(EventPattern.Attack(and(another, creature, you))), untapIt(Objects.Self), interveningIf = Condition.ObjectMatches(Objects.Self, tapped)),
    )

    // CR 603.4, 608.2c: "its" names no object of its own: the condition and "it" are the attacking enchanted creature (Writ of Passage's wording)
    @Test
    fun itsPowerInAnAttackTriggerIsTheAttackersAndSoIsIt() = card(name = "Pathfinder's Charm", cost = "{U}", type = "Enchantment — Aura",
        text = "Enchant creature\nWhenever enchanted creature attacks, if its power is 2 or less, it can't be blocked this turn.",
    ) parsesTo abilities(
        enchant(creature),
        triggered(on(EventPattern.Attack(ObjectFilter.Is(enchanted))), untilEndOfTurn(Objects.EventObject(EventRole.Object), Mechanic.CantBeBlocked),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.Object), ObjectFilter.Power(Comparison.AtMost, n(2)))),
    )

    // CR 603.4, 608.2c: likewise "its power" when another creature enters: the creature that entered gains haste, not this artifact
    @Test
    fun itsPowerInAnEntersTriggerIsTheEnteringCreaturesAndSoIsIt() = card(name = "Swiftblood Totem", cost = "{2}", type = "Artifact",
        text = "Whenever another creature you control enters, if its power is 4 or greater, it gains haste until end of turn.",
    ) parsesTo abilities(
        triggered(enterCreatureYouControl, gains(Objects.EventObject(EventRole.After), Keyword.Haste),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.After), ObjectFilter.Power(Comparison.AtLeast, n(4)))),
    )

    // CR 603.4, 608.2c: and the creature that entered deals the damage
    @Test
    fun itsPowerInAnEntersTriggerMakesItTheDamageSource() = card(name = "Bloodrush Totem", cost = "{2}", type = "Artifact",
        text = "Whenever another creature you control enters, if its power is 4 or greater, it deals 1 damage to you.",
    ) parsesTo abilities(
        triggered(enterCreatureYouControl, damage(1, Recipients(players = Players.You), source = Objects.EventObject(EventRole.After)),
            interveningIf = Condition.ObjectMatches(Objects.EventObject(EventRole.After), ObjectFilter.Power(Comparison.AtLeast, n(4)))),
    )

    // CR 608.2c: and as a sentence of its own: "its" and "it" are the creature that entered
    @Test
    fun itsPowerAsASentenceOfItsOwnIsTheEnteringCreatures() = card(name = "Quickblood Totem", cost = "{2}", type = "Artifact",
        text = "Whenever another creature you control enters, you gain 1 life. If its power is 4 or greater, it gains haste until end of turn.",
    ) parsesTo abilities(
        triggered(enterCreatureYouControl, gainLife(1), ifThen(Condition.ObjectMatches(Objects.EventObject(EventRole.After), ObjectFilter.Power(Comparison.AtLeast, n(4))),
            gains(Objects.EventObject(EventRole.After), Keyword.Haste))),
    )

    // CR 603.4, 608.2c: this artifact deals the damage, not the creature that entered
    @Test
    fun anInterveningIfAboutThisArtifactNamesItForItDeals() = card(name = "Grudging Reliquary", cost = "{2}", type = "Artifact",
        text = "Whenever another creature you control enters, if this artifact is tapped, it deals 1 damage to you.",
    ) parsesTo abilities(
        triggered(enterCreatureYouControl, damage(1, Recipients(players = Players.You)), interveningIf = Condition.ObjectMatches(Objects.Self, tapped)),
    )

    // CR 608.2c: the same as a sentence of its own after another instruction
    @Test
    fun aConditionAboutThisArtifactNamesItForItDeals() = card(name = "Wary Reliquary", cost = "{2}", type = "Artifact",
        text = "Whenever another creature you control enters, you gain 1 life. If this artifact is tapped, it deals 1 damage to you.",
    ) parsesTo abilities(
        triggered(enterCreatureYouControl, gainLife(1), ifThen(Condition.ObjectMatches(Objects.Self, tapped), damage(1, Recipients(players = Players.You)))),
    )

    // CR 608.2c: "untap it" untaps this artifact
    @Test
    fun aConditionAboutThisArtifactNamesItForUntapIt() = card(name = "Restless Reliquary", cost = "{2}", type = "Artifact",
        text = "Whenever another creature you control enters, you gain 1 life. If this artifact is tapped, untap it.",
    ) parsesTo abilities(
        triggered(enterCreatureYouControl, gainLife(1), ifThen(Condition.ObjectMatches(Objects.Self, tapped), untapIt(Objects.Self))),
    )

    // ---- a leading word before an or-list describes every alternative (the MH1 fix step: a status, "token", "snow", a colour). Its sibling:
    // "legendary" ("a legendary creature or planeswalker", Nicol Bolas, Dragon-God's wording; CR 205.4e words it "a legendary creature or a
    // legendary planeswalker")

    // CR 205.4e, 115.1: a legendary creature or a legendary planeswalker, never a nonlegendary planeswalker
    @Test
    fun legendaryBeforeAnOrListDescribesEachCardType() = card(name = "Humble the Exalted", cost = "{1}{B}", type = "Instant",
        text = "Destroy target legendary creature or planeswalker.",
    ) parsesTo abilities(
        spell(destroy(target("permanent")), targets = listOf(slot("permanent", and(or(creature, planeswalker), legendary)))),
    )

    // ---- "[A], then [B]" after a token with keywords (chunk 06b: the token rule took ", then …" as its keywords and refused the sentence).
    // Its sibling: another instruction after the "then"

    // CR 111.1, 608.2c: the token is created, then two cards are milled
    @Test
    fun aTokenWithAKeywordThenAnotherInstruction() = card(name = "Gravecaller's Summons", cost = "{2}{B}", type = "Sorcery",
        text = "Create a 2/2 black Zombie creature token with menace, then mill two cards.",
    ) parsesTo abilities(
        spell(create(creatureToken("Zombie", listOf(Color.Black), 2, 2, abilities = listOf(Keyword.Menace))), mill(2)),
    )

    // ---- 'As long as …, X have "…"' reads with its condition (chunk 04: the broad 'X have "…"' rule refused it). Its siblings: this
    // object's "has", and keywords before the quoted ability

    // CR 613.1f, 611.3a: this creature has the ability only while you have no cards in hand
    @Test
    fun asLongAsThisCreatureHasAQuotedAbility() = card(name = "Emptyhand Duelist", cost = "{1}{R}", type = "Creature — Human Warrior", pt = "2/2",
        text = "As long as you have no cards in hand, this creature has \"{T}: This creature deals 1 damage to target player or planeswalker.\"",
    ) parsesTo abilities(
        static(has(activated(cost(tap), damage(1, Recipients(target = "player or planeswalker")), targets = listOf(playerOrPlaneswalker))), condition = hellbent),
    )

    // CR 613.1f, 611.3a: a keyword and a quoted ability, both only while you have no cards in hand
    @Test
    fun asLongAsCreaturesHaveAKeywordAndAQuotedAbility() = card(name = "Emptyhand Warchief", cost = "{2}{R}", type = "Creature — Goblin Warrior", pt = "2/2",
        text = "As long as you have no cards in hand, Goblin creatures you control have haste and \"{T}: This creature deals 1 damage to target player or planeswalker.\"",
    ) parsesTo abilities(
        static(has(Keyword.Haste, activated(cost(tap), damage(1, Recipients(target = "player or planeswalker")), targets = listOf(playerOrPlaneswalker))),
            affects = Objects.Each(and(sub("Goblin"), creature, you)), condition = hellbent),
    )
}
