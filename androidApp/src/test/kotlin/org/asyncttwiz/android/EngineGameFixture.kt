package org.asyncttwiz.android

import arcanum.api.Layout
import arcanum.engine.Engine
import arcanum.engine.setup.DeckCard
import arcanum.engine.setup.Seat
import arcanum.engine.setup.StartOptions
import arcanum.engine.state.CardId
import arcanum.engine.state.PlayerId
import arcanum.parser.OracleCard
import arcanum.parser.OracleParser
import arcanum.engine.input.Input
import org.asyncttwiz.protocol.*
import org.asyncttwiz.protocol.game.EngineJson
import org.asyncttwiz.protocol.game.EventBuilder
import org.asyncttwiz.protocol.game.GameDefinitions
import org.asyncttwiz.protocol.game.GameEvent
import org.asyncttwiz.protocol.game.GameModel
import org.asyncttwiz.protocol.game.LineRandom
import org.asyncttwiz.protocol.game.TableState

/**
 * I-D56 step C: a game on engine state as the server starts it, for the app's engine path: Alice's and Bob's decks of
 * invented Mountains and Storm Sparks (parsed from their oracle text, as on a device), the play's own base board
 * ([base], [TableStatesFixture]'s containers) and the server's first event ([start]: the game started, simultaneous
 * mulligans) with its [snapshot]. With [dungeons] (LOB-117) Alice's spells are Torch Maps ({0}: venture into the dungeon) and she
 * owns two invented dungeons outside the game, a plain one and an Undercity, as her device brings them. With [extraTurns]
 * (TRN-052) a third of each deck are Ember Strides ({R}, sorcery: take an extra turn after this one). With [declaring]
 * (CMB-028) a third of Alice's deck are Cinder Hounds (2/1 for {R} with "{R}: +1/+0") and of Bob's Ash Oracles (a
 * planeswalker for {R}, loyalty 3).
 */
internal class EngineGameFixture(val startingPlayer: String = TableStatesFixture.a, creatures: Boolean = false, dungeons: Boolean = false,
    heralds: Boolean = false, extraTurns: Boolean = false, declaring: Boolean = false,
    /** Alice's deck made of these cards in turn instead (by name: [Choices]), each free, for Automatum's choice panels. */
    aliceCards: List<String> = emptyList(),
    /** Bob's deck made of these cards in turn instead (by name: [Choices], "Mountain" or "Storm Spark"). */
    bobCards: List<String> = emptyList(),
    /** Alice's opening hand: these cards (by name: [Choices], up to seven), placed where the start's shuffle deals them to her. */
    aliceHand: List<String> = emptyList(),
    /** How many cards each deck has. */
    deckSize: Int = 30,
    /** Alice's chosen companion is an Ember Stowaway (CR 702.139a), revealed as the game starts. */
    companion: Boolean = false,
    /** False: she hasn't chosen it yet; the game asks her (LOB-297, a deck dealt at random as the game started). */
    companionChosen: Boolean = true,
    /** Alice's cards outside the game (LOB-141): these (by name: [Choices]). */
    aliceOutside: List<String> = emptyList(),
    /** What the companion's text says after its companion ability. */
    companionText: String = "Haste") {
    private val f = TableStatesFixture
    private class Invented(face: DefinitionFace, oracle: OracleCard) {
        val submitted = CardDefinition(face.name, listOf(face)).let { SubmittedDefinition(DeckJson.digest(it), it) }
        val definition = arcanum.api.CardDefinition(Layout.Normal, listOf(OracleParser.parse(oracle)))
    }
    private val spark = Invented(DefinitionFace("spark", "Storm Spark", typeLine = "Instant", manaCost = "{R}",
        rulesText = "Storm Spark deals 3 damage to any target."),
        OracleCard("Storm Spark", "{R}", "Instant", "Storm Spark deals 3 damage to any target."))
    private val mountain = Invented(DefinitionFace("mountain", "Mountain", typeLine = "Basic Land — Mountain"),
        OracleCard("Mountain", null, "Basic Land — Mountain"))
    private val cub = Invented(DefinitionFace("cub", "Ember Cub", typeLine = "Creature — Elemental Cat", manaCost = "{R}",
        power = "2", toughness = "1"), OracleCard("Ember Cub", "{R}", "Creature — Elemental Cat", "", "2", "1"))
    private val herald = Invented(DefinitionFace("herald", "Ember Herald", typeLine = "Creature — Elemental", manaCost = "{R}",
        rulesText = "When this creature enters, create a 1/1 red Elemental creature token.", power = "1", toughness = "1"),
        OracleCard("Ember Herald", "{R}", "Creature — Elemental", "When this creature enters, create a 1/1 red Elemental creature token.", "1", "1"))
    private val hound = Invented(DefinitionFace("hound", "Cinder Hound", typeLine = "Creature — Elemental Dog", manaCost = "{R}",
        rulesText = "{R}: This creature gets +1/+0 until end of turn.", power = "2", toughness = "1"),
        OracleCard("Cinder Hound", "{R}", "Creature — Elemental Dog", "{R}: This creature gets +1/+0 until end of turn.", "2", "1"))
    private val oracle = Invented(DefinitionFace("oracle", "Ash Oracle", typeLine = "Legendary Planeswalker — Chandra", manaCost = "{R}",
        rulesText = "[+1]: You gain 1 life.", loyalty = "3"),
        OracleCard("Ash Oracle", "{R}", "Legendary Planeswalker — Chandra", "[+1]: You gain 1 life.", loyalty = "3"))
    private val stride = Invented(DefinitionFace("stride", "Ember Stride", typeLine = "Sorcery", manaCost = "{R}",
        rulesText = "Take an extra turn after this one."), OracleCard("Ember Stride", "{R}", "Sorcery", "Take an extra turn after this one."))

    /** Free cards whose casting, resolving or triggers ask Automatum's choices (STK-030, STK-044), by name. */
    object Choices {
        const val DIVINATION = "Ember Divination"
        const val CHARM = "Cinder Charm"
        /** Its text as long as the longest supported modal spell's (about 350 characters; STK-142). */
        const val ORDINANCE = "Cinder Ordinance"
        const val SEER = "Spark Seer"
        const val QUENCH = "Quench Spark"
        const val TOTEM = "Spark Totem"
        /** {X}: X damage to any target (STK-023, STK-138: the X stepper, bounded by the mana). */
        const val BURST = "Ember Burst"
        /** {X}, convoke: returns a permanent of mana value X (STK-138: the values of X that leave nothing to target; STK-024: its payment is never made by itself). */
        const val REWIND = "Ember Rewind"
        /** {X}, convoke: gain X life (WEB-144: its X panel is an overlay on the desktop table, a creature can pay under it). */
        const val SWELL = "Ember Swell"
        /** {X}: X damage divided among any number of targets (STK-241: with X = 0 no target can be chosen). */
        const val SCATTER = "Ember Scatter"
        /** A fetch-style land: its ability searches its controller's library for a basic land card. */
        const val TRAIL = "Cinder Trail"
        /** A wish: a card from outside the game into the hand (STK-299). */
        const val WISH = "Ember Wish"
        /** Lets its caster play a card from outside the game this turn (STK-298). */
        const val RIFT = "Ember Rift"
        /** Offspring {R} and "When this creature enters, you may forage. If you do, put two +1/+1 counters on it." (owner
         * playtest 2026-11-06: worded as a real offspring-and-forage creature). */
        const val SENTRY = "Hollowroot Sentry"
        /** A free Food. */
        const val PIE = "Hedge Pie"
        /** A free "Draw a card." sorcery: casting it fills the graveyard. */
        const val STUDY = "Hedge Study"
        /** A free instant without targets: its holder can always respond. */
        const val GLINT = "Ember Glint"
        /** A free "Look at target player's hand." sorcery: its resolving shows its caster the target's hidden hand (TRN-067). */
        const val GLANCE = "Ember Glance"
        /** A free "Target player reveals their hand." sorcery: its resolving reveals the target's hand (LOB-135). */
        const val EXPOSURE = "Ember Exposure"
        /** ZON-144 (problem report PPNPF6): a free look at its caster's top card that asks about it only when it's a creature card. */
        const val AUGUR = "Ember Augur"
        /** ZON-145: a free manifest, a gift of that creature and a look at a face-down creature (Smoke Teller's wording). */
        const val SUMMONS = "Ember Summons"
        const val HANDOVER = "Ember Handover"
        const val SMOKE = "Ash Peek"
        /** TBL-255: its controller may look at the other player's face-down creatures at any time (Lens of Clarity's wording). */
        const val LENS = "Ember Lens"
        /** STK-286 (problem report 39RUB9): a free choice of a card of a revealed hand or of a graveyard. */
        const val REMORSE = "Ember Remorse"
        /** Mills each opponent three cards for free, to fill a graveyard. */
        const val EROSION = "Ember Erosion"
        /** A free "Target player reveals the top two cards of their library." sorcery (LOB-135). */
        const val AUGURY = "Ember Augury"
        /** A free instant milling fourteen with cycling {R} and "When you cycle this card, each opponent mills four cards."
         * (owner playtest 2026-11-07: worded as a real cycling card with a cycle trigger). */
        const val REASON = "Shattered Reason"
        /** A free sorcery that reveals its caster's top card (HIS-110: the other player's reveal panel). */
        const val INSIGHT = "Ember Insight"
        /** The Insight as a free instant: the other player's reveal in the viewer's own turn (HIS-110). */
        const val FORESIGHT = "Ember Foresight"
        /** A free creature with offspring {R} (ZON-080, ZON-108: "Cast" and "Cast with offspring {R}" chips). */
        const val KIT = "Ember Kit"
        /** A free mana rock: "{T}: Add {R}." (a second source beside a Mountain on turn one). */
        const val SHARD = "Ember Shard"
        /** A free artifact making mana with an ability that is no mana ability (CR 605.1a: it moves a card from a library): "{T}, Mill a card: Add {R}." */
        const val CENSER = "Ember Censer"
        /** {2}{R} with kicker {1}, offspring {R} and dash {R}: eight complete ways, one "Cast…" chip (ZON-080, ZON-110). */
        const val BROODRAIDER = "Ember Broodraider"
        /** A free artifact whose ability's cost sacrifices another creature (D1: the creature picked on the table). */
        const val ALTAR = "Ember Altar"
        /** Macros (owner 2026-12-06): an untapper on an artifact entering, with a sacrifice ability (the artifact loop). */
        const val STATION = "Ember Station"
        /** Macros: makes a Thopter whenever an artifact of yours goes to the graveyard. */
        const val RECYCLER = "Ember Recycler"
        /** Macros: returns an artifact card from the graveyard, for {1}. */
        const val CRANE = "Ember Crane"
        /** Macros: an artifact with nothing to do, recycled through the graveyard. */
        const val KNICKKNACK = "Ember Knickknack"
        /** Macros (owner 2026-12-23): makes a Thopter for nothing and sacrifices a creature for a life: a loop that costs nothing, with
         * several Thopters to choose from. */
        const val FOUNDRY = "Ember Foundry"
        /** A free 1/1 creature with nothing to do: identical ones lie in one stack (TBL-053). */
        const val PUP = "Ash Pup"
        /** Free Equipment whose equip cost sacrifices a creature (STK-047, STK-142: which pick is which, the target or the sacrifice). */
        const val HAUBERK = "Ember Hauberk"
        /** TBL-257 (CR 118.9b): a free creature that lets its player pay {0} for the first equip each turn, and a free Equipment with "Equip {2}". */
        const val FORGEHAND = "Ember Forgehand"
        const val SABRE = "Ember Sabre"
        /** TBL-252 (CR 116.2a): a free creature that lets its player play lands from their graveyard, one that keeps those cards from entering, and a land
         * that sacrifices itself and has a use in the graveyard. */
        const val DIGGER = "Ash Digger"
        const val TURNKEY = "Ash Turnkey"
        const val PASS = "Sunken Pass"
        // Castability's screens (castability spec §6)
        const val REBUKE = "Ember Rebuke"
        const val DROWSY = "Drowsy Pup"
        const val TOLL = "Ember Toll"
        const val GEODE = "Ember Geode"
        const val ELF_BEAR = "Elf Bear"
        const val OX_HUMAN = "Ox Human"
        const val GOAT = "Lone Goat"
        const val BLUE_NOTE = "Blue Note"
        /** STK-024, STK-161: a free source of two colours ({R} or {U}). */
        const val FORK = "Ember Fork"
        /** STK-160, STK-161: a free source whose own {R} life may pay (CR 107.4f): "{R/P}, {T}: Add {G}{G}." */
        const val ORCHID = "Ember Orchid"
        /** {2}{G}{G}: the Orchid's mana and two more. */
        const val ORCHID_VOW = "Orchid Vow"
        /** STK-049: "When this creature enters, you may pay {1}. If you do, draw a card." */
        const val TOLLKEEPER = "Ember Tollkeeper"
        const val SIGNET = "Ember Signet"
        const val BROOD = "Ember Brood"
        const val ELF = "Ember Elf"
        const val STONE = "Ember Stone"
        /** A free "Return target card from your graveyard to your hand." sorcery (HIS-114: a card leaving a public pile). */
        const val RECALL = "Hedge Recall"
        /** A free sorcery exiling the top two cards of its controller's library face up (HIS-233: shown as a reveal). */
        const val DELVE = "Hedge Delve"
        /** HIS-110, HIS-233 (problem report E9UCDK): a free sorcery exiling from every library, Etali's way: two reveal panels in one event. */
        const val SWEEP = "Rift Sweep"
        /** HIS-233 (E9UCDK): a free sorcery exiling the top card of every library with no choice among them: one panel per library. */
        const val GAMBLE = "Rift Gamble"
        /** STK-241..STK-244 (prod report 5HZ5J7, Dread Fugue's wording): the caster chooses a nonland card with mana value 2 or less from
         * the target opponent's revealed hand, which they discard. */
        const val INQUISITION = "Ember Inquisition"
        /** STK-245: a choice from the revealed hand, then a card discarded at random. */
        const val TORMENT = "Ember Torment"
        /** STK-242: a private look choosing two of the four cards (Quick answers two of four alike). */
        const val SORTING = "Ember Sorting"
        /** STK-245, HIS-252: a reveal and a card picked at random from among the cards, with no choice. */
        const val LOTTERY = "Ember Lottery"
        /** STK-211: a free artifact whose mana ability's cost exiles a card of its controller's choosing from their graveyard. */
        const val URN = "Ash Urn"
        /** CMB-044, CMB-074: a free enchantment whose cost to attack its controller has an X the board defines (their enchantments). */
        const val BULWARK = "Ember Bulwark"
        /** A free sorcery: its caster chooses how the other player's creatures block this turn, each if able (CMB-108). */
        const val DRILL = "Ember Drill"
        /** A free sorcery: its caster controls the other player's next turn (TRN-172). */
        const val SWAY = "Ember Sway"
        /** A free sorcery: its caster controls the other player's next combat, or their turn when its ten mana is paid (TRN-172, CR 724.2). */
        const val REINS = "Ember Reins"
        /** A free enchantment whose trigger begins its controller's upkeep (another enchantment beside a Bulwark). */
        const val CHIME = "Ember Chime"
        /** CMB-037 (CR 508.1g, 701.43d): a free 3/3 with haste and "You may exert this creature as it attacks. When you do, it gets
         * +1/+1 until end of turn.": its exert chosen in the costs panel (CMB-098) the turn it is cast. */
        const val CHARGER = "Ember Charger"
        /** CMB-098 (CR 509.1d): a free 2/3, "As long as this creature is attacking, creatures can't block unless their controller
         * pays {1} for each of those creatures.": a block cost for the costs panel. */
        const val TOLLWARD = "Ember Tollward"
        /** A free 2/2 with lifelink and haste: it attacks the turn it is cast, its controller gaining the damage (CMB-050, CMB-089). */
        const val LEECH = "Ember Leech"
        /** STK-183 (owner, 2026-12-23): a free enchantment whose one ability triggers once for each attacking creature, about that creature
         * ("Whenever a creature attacks, it gets -1/-0 until end of turn."): its triggers' order is asked (CR 603.3b). */
        const val GALE = "Wearying Gale"
        /** CMB-064: a free 1/1 with flying and deathtouch (the other player's creature whose badges show while you declare attackers). */
        const val SKYGUARD = "Ember Skyguard"
        /** CMB-064: a free 0/4 with reach, first strike and vigilance. */
        const val THORNWALL = "Ember Thornwall"
        /** ZON-079, ZON-105: a free "You gain 2 life." sorcery with flashback {R}: from the graveyard it is cast from the hand row. */
        const val FLARE = "Ember Flare"
        /** ZON-079, ZON-105: a free creature with "Sacrifice this creature: You gain 1 life." and unearth {R}: sacrificed, it is unearthed
         * from the hand row. */
        const val GHOUL = "Ember Ghoul"
        /** ZON-079, ZON-105: a free "You gain 2 life." sorcery with flashback {R}{R} and "{R}: Return this card from your graveyard to your
         * hand.": with one Mountain only its ability can be used from the graveyard. */
        const val REPRISE = "Ember Reprise"
        /** STK-024, STK-162: a free creature whose mana ability taps other creatures: "Tap two untapped creatures you control: Add one
         * mana of any color." (worded as a real such card). */
        const val ELDERS = "Hearth Elders"
        /** TBL-137: a free Vehicle with crew 2 (CR 702.122a). */
        const val CART = "Ember Cart"
        /** TBL-117: a free artifact with a mana ability and another one: "{T}: Add {R}." and "{2}: You gain 1 life." */
        const val LANTERN = "Ember Lantern"
        /** STK-254..STK-257 (problem report 6QKG9L, Killing Wave's wording): a free "For each creature, its controller sacrifices it unless
         * they pay 2 life." sorcery: one question per creature. */
        const val CULLING = "Ember Culling"
        /** STK-291 (Council's Judgment's wording): a free vote on the permanents its caster doesn't control, and two free sorceries that give the
         * other player something to vote for. */
        const val VERDICT = "Ember Verdict"
        const val GOAT_GIFT = "Goat for You"
        const val BEAR_GIFT = "Bear for You"
        /** STK-296 (Whims of the Fates' wording): each player's permanents into three piles, one of each sacrificed at random. */
        const val CAPRICE = "Ember Caprice"
        /** STK-292 (Doomsday's wording): a free search of one's library and graveyard for five cards, the rest exiled. */
        const val WINNOWING = "Ember Winnowing"
        /** TBL-254 (Painter's Servant's wording): a free creature whose chosen colour every card is in addition to its other colours. */
        const val TINTER = "Ember Tinter"
        /** STK-254 (owner, 2026-12-15; Remembered Ancient's wording on an enters trigger): a free creature entering with three +1/+1 counters
         * that may move any number of them onto the other creatures: how many is asked once per creature. */
        const val HOARDER = "Ember Hoarder"
        /** STK-260 (owner, 2026-12-15; Morwen's ultimate's wording): a free "Each player chooses a permanent they control of each permanent
         * type and sacrifices the rest." sorcery: one question per type, each naming it. */
        const val RECKONING = "Ember Reckoning"
        /** STK-260 (owner, 2026-12-17; Mythic Reckoning's wording, its condition "if you control an artifact"): a free sorcery where, with an
         * artifact, you choose for each player: "Choose a creature from among the nonland permanents they (Alice) control." */
        const val UPHEAVAL = "Ember Upheaval"
        /** STK-212 (problem report MDLPM7, Kirol, Attentive First-Year's wording): a free artifact copying a trigger of its controller's. */
        const val KINDLER = "Ember Kindler"
        /** HIS-112 (owner, 2026-11-20): a sorcery with plot {R} (CR 702.170a): plotting it is a special action, which doesn't use the
         * Stack. */
        const val PLOTTER = "Ember Plotter"
        /** HIS-112, HIS-238: a creature with morph {0} (CR 702.37a–b): cast face down for {3}; turning it face up, for nothing, is a
         * special action (CR 116.2b). */
        const val MASQUER = "Ember Masquer"
        /** STK-224: a free sorcery revealing its caster's top four cards, a creature card among them to choose. */
        const val UNVEILING = "Ember Unveiling"
        /** STK-224: a free sorcery looking at its caster's top four cards, a creature card among them to reveal. */
        const val GLIMPSE = "Ember Glimpse"
        /** STK-228: a free green mana rock, "{T}: Add {G}." (green pool mana beside a Shard's red). */
        const val MOSS = "Moss Shard"
        /** STK-228: a {2} "Draw a card." sorcery: any two mana of the pool pay it. */
        const val PENNY = "Hedge Penny"
        /** STK-228 (owner 2026-11-22): a free green mana rock whose mana carries a restriction, "{T}: Add {G}. Spend this mana only to cast
         * creature spells." */
        const val GILDLEAF = "Gildleaf Shard"
        /** STK-228: a {2} 2/2 creature: a creature spell the Gildleaf Shard's mana may pay for. */
        const val HEDGE_CUB = "Hedge Cub"
        // Trigger timing clips (owner, 2026-11-22): attack, enter, dies and targeted triggers at the app's real pace
        /** A free 2/2 with haste and "Whenever this creature attacks, it gets +1/+0 until end of turn." */
        const val RAIDER = "Ember Raider"
        /** A free 2/1 with haste and "Whenever this creature attacks, it deals 1 damage to target opponent." (its one target
         * chosen by itself in Quick, SYS-063). */
        const val HARRIER = "Spark Harrier"
        /** A free 1/1 with "When this creature enters, create a 1/1 red Elemental creature token." */
        const val KINDLE_HERALD = "Kindle Herald"
        /** A free 1/1 with "Whenever another creature you control enters, put a +1/+1 counter on this creature." */
        const val WARDEN = "Kindle Warden"
        /** A free 1/1 with "When this creature dies, you gain 1 life." */
        const val MOURNER = "Ash Mourner"
        /** Playtest Q (owner, 2026-11-29): a free 1/1 with "Whenever another creature you control enters, you gain 1 life." */
        const val CHAPLAIN = "Kindle Chaplain"
        /** A free "Destroy all creatures." sorcery. */
        const val UNMAKING = "Ember Unmaking"
        /** A free 1/1 with "When this creature enters, it deals 2 damage to target creature an opponent controls." */
        const val LANCER = "Spark Lancer"
        /** STK-229: a free sorcery whose caster separates their top three cards into a face-down and a face-up pile, an opponent
         * choosing the pile that goes to the caster's hand (worded as a real such card). */
        const val DESTINY = "Ember Destiny"
        /** STK-181: a free sorcery searching for a basic land card, then a sentence more (a channel ability's wording). */
        const val SEEKING = "Ember Seeking"
        /** STK-181: a free sorcery with a "you may" after a sentence of its own. */
        const val MUSING = "Ember Musing"
        /** STK-181: an {X} sorcery of two sentences, both naming X. */
        const val SURGE = "Ember Surge"
        /** STK-230: a free sorcery looking at an opponent's hand, then a "you may choose" from it (a real such card's wording). */
        const val PEEK = "Ember Peek"
        /** STK-230: a free sorcery scrying, then a sentence more: the scry's question has no words of the text. */
        const val PORTENT = "Ember Portent"
        /** ZON-108 (owner 2026-11-29): a free creature giving the red permanent spells its controller casts an optional cost, the
         * Defilers' wording: "As an additional cost to cast red permanent spells, you may pay 2 life. …" */
        const val DEFILER = "Vahor's Ember Defiler"
        /** A {1}{R} 2/2 creature: a red permanent spell the Defiler's cost may pay for. */
        const val WHELP = "Ember Whelp"
        /** Autoplay (owner 2026-12-06): a free 1/1 with two enter triggers, "you gain 1 life" and "you may draw a card": their order
         * to remember, then a "you may" to remember. */
        const val TWIN = "Opal Twin"
        /** HIS-282 (problem report SG6MC4): a free 1/1 that explores as it enters: its nonland top card revealed before "Put it into your
         * graveyard?". */
        const val SCOUT = "Ember Scout"
        /** Problem report YHQ8WZ: a free enchantment with triggers on the other player's cast, "you gain 1 life", "each opponent draws a
         * card" and "each opponent mills a card": their order is asked in that player's event (in Quick too: which card is drawn and which
         * milled depends on it, STK-185), and Autoplay may remember it. */
        const val SENTINEL = "Ember Sentinel"
        /** Problem report 6NTXY5: a free enchantment with landfall triggers, "you gain 1 life", "draw a card" and "mill a card": their
         * order is asked in the player's own land play's event (in Quick too: which card is drawn and which milled depends on it,
         * STK-185), and Autoplay may remember it. */
        const val WAYMARK = "Ember Waymark"
        /** Problem report 9RSRF5: a free 1/1 with multikicker {R} (ZON-082: its extra counts "×N" in the cast panel). */
        const val HATCHLING = "Ember Hatchling"
        /** Problem report 9RSRF5: a free 1/1 with kicker {R} and offspring {R}: with one red source, either extra but not both. */
        const val PAIRLING = "Ember Pairling"
        /** CR 702.94a (owner, 2026-12-23): a {3}{R} instant with miracle {R}: drawn first in a turn, "You may reveal this card as you draw
         * it." is a yes or no about it. */
        const val EPIPHANY = "Ember Epiphany"
        /** CR 701.20a (owner, 2026-12-23; God-Eternal Kefnet's wording): a free creature letting its controller reveal the first card they
         * draw each turn as they draw it: a yes or no about that card, asked by the creature. */
        const val PRIEST = "Ember Oracle-Priest"
        /** STK-034 (CR 509.1a, 510.1d): a free creature that can block two attackers, whose combat damage its controller then divides. */
        const val TWINGUARD = "Ember Twinguard"
        /** STK-283 (owner, 2026-12-24): a free 4/4 Vehicle with crew 3, which a loyalty counter of a planeswalker can pay instead. */
        const val GALLEY = "Ember Galley"
        /** STK-283, STK-284: free planeswalkers, loyalty 3, "[+1]: You gain 1 life." */
        const val REGENT = "Ember Regent"
        const val PROPHET = "Ash Prophet"
    }
    private val EPIPHANY_TEXT = "Ember Epiphany deals 3 damage to any target.\nMiracle {R} (You may cast this card for its miracle cost when you " +
        "draw it if it's the first card you drew this turn.)"
    private val PRIEST_TEXT = "You may reveal the first card you draw each turn as you draw it. Whenever you reveal an instant or sorcery " +
        "card this way, copy that card and you may cast the copy. That copy costs {2} less to cast."
    private val DEFILER_TEXT = "As an additional cost to cast red permanent spells, you may pay 2 life. Those spells cost {R} less to cast " +
        "if you paid life this way. This effect reduces only the amount of red mana you pay."
    private val REBUKE_TEXT = "This spell costs {2} less to cast if it targets a tapped creature.\nExile target creature."
    private val KIT_TEXT = "Offspring {R} (You may pay an additional {R} as you cast this spell. If you do, when this creature enters, create a 1/1 token copy of it.)"
    private val BROODRAIDER_TEXT = "Kicker {1} (You may pay an additional {1} as you cast this spell.)\nOffspring {R}\nDash {R}"
    private val REASON_TEXT = "Each opponent mills fourteen cards.\nCycling {R} ({R}, Discard this card: Draw a card.)\n" +
        "When you cycle this card, each opponent mills four cards."
    private val SENTRY_TEXT = "Offspring {R} (You may pay an additional {R} as you cast this spell. If you do, when this creature enters, create a 1/1 token copy of it.)\n" +
        "When this creature enters, you may forage. If you do, put two +1/+1 counters on it. (To forage, exile three cards from your graveyard or sacrifice a Food.)"
    private val REWIND_TEXT = "Convoke\nReturn target nonland permanent with mana value X to its owner's hand."
    private val PASS_TEXT = "{T}: Add {R}.\nSacrifice this land: You gain 1 life.\nExile this card from your graveyard: You gain 1 life."
    private val TRAIL_TEXT = "{T}, Pay 1 life, Sacrifice this land: Search your library for a basic land card, put it onto the battlefield, then shuffle."
    private fun free(id: String, name: String, typeLine: String, text: String, power: String = "", toughness: String = "", loyalty: String = "") =
        Invented(DefinitionFace(id, name, typeLine = typeLine, manaCost = "{0}", rulesText = text, power = power, toughness = toughness, loyalty = loyalty),
            OracleCard(name, "{0}", typeLine, text, power.ifEmpty { null }, toughness.ifEmpty { null }, loyalty.ifEmpty { null }))
    private val SCATTER_TEXT = "Ember Scatter deals X damage divided as you choose among any number of targets."
    private val choiceCards = listOf(
        free("wish", Choices.WISH, "Instant", "You may put a card you own from outside the game into your hand."),
        free("rift", Choices.RIFT, "Sorcery", "You may play a card you own from outside the game this turn."),
        free("divination", Choices.DIVINATION, "Sorcery", "Scry 2."),
        free("charm", Choices.CHARM, "Instant", "Choose one —\n• Cinder Charm deals 1 damage to any target.\n• You gain 2 life."),
        free("ordinance", Choices.ORDINANCE, "Instant", "Choose two —\n• Cinder Ordinance deals 4 damage to any target. You gain 2 life. Each opponent loses 1 life.\n" +
            "• Target player draws two cards, then discards two cards. You gain 1 life. Each opponent loses 1 life.\n" +
            "• Destroy target artifact. You gain 2 life. Each opponent discards a card. Draw a card.\n" +
            "• Target player creates a Treasure token. You gain 1 life. Each opponent loses 1 life."),
        free("seer", Choices.SEER, "Creature — Elemental", "When this creature enters, it deals 1 damage to any target.", "1", "1"),
        free("quench", Choices.QUENCH, "Instant", "Counter target spell."),
        free("totem", Choices.TOTEM, "Artifact", "{T}: This artifact deals 1 damage to any target."),
        Invented(DefinitionFace("burst", Choices.BURST, typeLine = "Sorcery", manaCost = "{X}", rulesText = "Ember Burst deals X damage to any target."),
            OracleCard(Choices.BURST, "{X}", "Sorcery", "Ember Burst deals X damage to any target.")),
        Invented(DefinitionFace("rewind", Choices.REWIND, typeLine = "Sorcery", manaCost = "{X}", rulesText = REWIND_TEXT),
            OracleCard(Choices.REWIND, "{X}", "Sorcery", REWIND_TEXT)),
        Invented(DefinitionFace("swell", Choices.SWELL, typeLine = "Sorcery", manaCost = "{X}", rulesText = "Convoke\nYou gain X life."),
            OracleCard(Choices.SWELL, "{X}", "Sorcery", "Convoke\nYou gain X life.")),
        Invented(DefinitionFace("scatter", Choices.SCATTER, typeLine = "Sorcery", manaCost = "{X}", rulesText = SCATTER_TEXT),
            OracleCard(Choices.SCATTER, "{X}", "Sorcery", SCATTER_TEXT)),
        Invented(DefinitionFace("trail", Choices.TRAIL, typeLine = "Land", rulesText = TRAIL_TEXT),
            OracleCard(Choices.TRAIL, null, "Land", TRAIL_TEXT)),
        free("sentry", Choices.SENTRY, "Creature — Squirrel Warrior", SENTRY_TEXT, "2", "2"),
        free("pie", Choices.PIE, "Artifact — Food", "{2}, {T}, Sacrifice this artifact: You gain 3 life."),
        free("study", Choices.STUDY, "Sorcery", "Draw a card."),
        free("glint", Choices.GLINT, "Instant", "You gain 2 life."),
        free("glance", Choices.GLANCE, "Sorcery", "Look at target player's hand."),
        free("exposure", Choices.EXPOSURE, "Sorcery", "Target player reveals their hand."),
        free("augur", Choices.AUGUR, "Sorcery", "Look at the top card of your library. If it's a creature card, you may reveal it and put it into your hand."),
        free("summons", Choices.SUMMONS, "Sorcery", "Manifest the top card of your library."),
        free("handover", Choices.HANDOVER, "Sorcery", "Target opponent gains control of target creature you control."),
        free("smoke", Choices.SMOKE, "Sorcery", "Look at target face-down creature."),
        free("lens", Choices.LENS, "Artifact", "You may look at the top card of your library and at face-down creatures you don't control any time."),
        free("remorse", Choices.REMORSE, "Sorcery", "Target opponent reveals their hand. You choose a nonland card from it or a card from their " +
            "graveyard. Exile that card. You lose 1 life."),
        free("erosion", Choices.EROSION, "Sorcery", "Each opponent mills three cards."),
        free("augury", Choices.AUGURY, "Sorcery", "Target player reveals the top two cards of their library."),
        free("reason", Choices.REASON, "Instant", REASON_TEXT),
        free("insight", Choices.INSIGHT, "Sorcery", "Reveal the top card of your library and put that card into your hand."),
        free("foresight", Choices.FORESIGHT, "Instant", "Reveal the top card of your library and put that card into your hand."),
        free("kit", Choices.KIT, "Creature — Elemental Fox", KIT_TEXT, "1", "1"),
        free("shard", Choices.SHARD, "Artifact", "{T}: Add {R}."),
        free("censer", Choices.CENSER, "Artifact", "{T}, Mill a card: Add {R}."),
        free("moss", Choices.MOSS, "Artifact", "{T}: Add {G}."),
        free("gildleaf", Choices.GILDLEAF, "Artifact", "{T}: Add {G}. Spend this mana only to cast creature spells."),
        Invented(DefinitionFace("hedgecub", Choices.HEDGE_CUB, typeLine = "Creature — Bear", manaCost = "{2}", power = "2", toughness = "2"),
            OracleCard(Choices.HEDGE_CUB, "{2}", "Creature — Bear", "", "2", "2")),
        Invented(DefinitionFace("penny", Choices.PENNY, typeLine = "Sorcery", manaCost = "{2}", rulesText = "Draw a card."),
            OracleCard(Choices.PENNY, "{2}", "Sorcery", "Draw a card.")),
        free("altar", Choices.ALTAR, "Artifact", "{T}, Sacrifice another creature: Each opponent loses 2 life and you gain 2 life."),
        free("station", Choices.STATION, "Artifact", "{T}, Sacrifice an artifact: You gain 1 life.\nWhenever an artifact you control enters, you may untap this artifact."),
        free("recycler", Choices.RECYCLER, "Artifact",
            "Whenever an artifact you control is put into a graveyard from the battlefield, create a 1/1 colorless Thopter artifact creature token with flying."),
        free("crane", Choices.CRANE, "Artifact", "{1}: Return target artifact card from your graveyard to the battlefield."),
        free("knickknack", Choices.KNICKKNACK, "Artifact", ""),
        free("foundry", Choices.FOUNDRY, "Artifact",
            "{0}: Create a 1/1 colorless Thopter artifact creature token with flying.\nSacrifice a creature: You gain 1 life."),
        free("pup", Choices.PUP, "Creature — Elemental Dog", "", "1", "1"),
        free("forgehand", Choices.FORGEHAND, "Creature — Elemental Artificer",
            "You may pay {0} rather than pay the equip cost of the first equip ability you activate each turn.", "2", "2"),
        free("sabre", Choices.SABRE, "Artifact — Equipment", "Equipped creature gets +1/+0.\nEquip {2}"),
        free("digger", Choices.DIGGER, "Creature — Badger", "You may play lands from your graveyard.", "2", "3"),
        free("turnkey", Choices.TURNKEY, "Artifact Creature — Golem", "Permanent cards in graveyards can't enter the battlefield.", "2", "1"),
        Invented(DefinitionFace("pass", Choices.PASS, typeLine = "Land", rulesText = PASS_TEXT), OracleCard(Choices.PASS, null, "Land", PASS_TEXT)),
        free("hauberk", Choices.HAUBERK, "Artifact — Equipment", "Equipped creature gets +4/+2.\nEquip—Sacrifice a creature."),
        Invented(DefinitionFace("rebuke", Choices.REBUKE, typeLine = "Sorcery", manaCost = "{3}{R}", rulesText = REBUKE_TEXT),
            OracleCard(Choices.REBUKE, "{3}{R}", "Sorcery", REBUKE_TEXT)),
        free("drowsy", Choices.DROWSY, "Creature — Dog", "This creature enters tapped.", "1", "1"),
        free("toll", Choices.TOLL, "Sorcery", "This spell costs {R}{R} more to cast for each creature type among target creatures.\nTap up to five target creatures."),
        free("geode", Choices.GEODE, "Artifact", "{T}: Add {R}{R}."),
        free("elfbear", Choices.ELF_BEAR, "Creature — Elf Bear", "", "1", "1"),
        free("oxhuman", Choices.OX_HUMAN, "Creature — Ox Human", "", "1", "1"),
        free("goat", Choices.GOAT, "Creature — Goat", "", "1", "1"),
        Invented(DefinitionFace("note", Choices.BLUE_NOTE, typeLine = "Sorcery", manaCost = "{U}", rulesText = "Draw a card."),
            OracleCard(Choices.BLUE_NOTE, "{U}", "Sorcery", "Draw a card.")),
        free("signet", Choices.SIGNET, "Artifact", "{1}, {T}: Add {R}{U}."),
        free("brood", Choices.BROOD, "Creature — Elemental", "Offspring {2}", "1", "1"),
        free("elf", Choices.ELF, "Creature — Elf", "Haste\n{T}: Add {R}.", "1", "1"),
        free("stone", Choices.STONE, "Artifact", "{T}: Add {C}."),
        free("recall", Choices.RECALL, "Sorcery", "Return target card from your graveyard to your hand."),
        free("delve", Choices.DELVE, "Sorcery", "Exile the top two cards of your library. Until the end of your next turn, you may play those cards."),
        free("sweep", Choices.SWEEP, "Sorcery", "Each player exiles cards from the top of their library until they exile a nonland card. You may " +
            "cast any number of spells from among the nonland cards exiled this way without paying their mana costs."),
        free("gamble", Choices.GAMBLE, "Sorcery", "Each player exiles the top card of their library. Until end of turn, you may play the card " +
            "you own exiled this way and each other card exiled this way with lesser mana value than it without paying their mana costs."),
        free("inquisition", Choices.INQUISITION, "Sorcery", "Target opponent reveals their hand. You choose a nonland card from it with mana " +
            "value 2 or less. That player discards that card."),
        free("torment", Choices.TORMENT, "Sorcery", "Target opponent reveals their hand. You choose a card from it. That player discards that " +
            "card, then discards a card at random."),
        free("sorting", Choices.SORTING, "Sorcery", "Look at the top four cards of your library. Put two of them into your hand and the rest " +
            "into your graveyard."),
        free("lottery", Choices.LOTTERY, "Sorcery", "Reveal the top four cards of your library. Put a random creature card from among them onto " +
            "the battlefield. Put the rest on the bottom of your library in a random order."),
        free("unveiling", Choices.UNVEILING, "Sorcery", "Reveal the top four cards of your library. You may put a creature card from among them " +
            "into your hand. Put the rest on the bottom of your library in a random order."),
        free("glimpse", Choices.GLIMPSE, "Sorcery", "Look at the top four cards of your library. You may reveal a creature card from among them " +
            "and put it into your hand. Put the rest on the bottom of your library in a random order."),
        free("urn", Choices.URN, "Artifact", "{T}, Exile a card from your graveyard: Add one mana of any color."),
        free("chime", Choices.CHIME, "Enchantment", "At the beginning of your upkeep, you gain 1 life."),
        free("leech", Choices.LEECH, "Creature — Elemental Leech", "Lifelink\nHaste", "2", "2"),
        free("skyguard", Choices.SKYGUARD, "Creature — Elemental Bird", "Flying\nDeathtouch", "1", "1"),
        free("thornwall", Choices.THORNWALL, "Creature — Plant Wall", "Reach, first strike, vigilance", "0", "4"),
        free("flare", Choices.FLARE, "Sorcery", "You gain 2 life.\nFlashback {R} (You may cast this card from your graveyard for its flashback cost. Then exile it.)"),
        free("ghoul", Choices.GHOUL, "Creature — Zombie", "Sacrifice this creature: You gain 1 life.\nUnearth {R}", "2", "2"),
        free("reprise", Choices.REPRISE, "Sorcery", "You gain 2 life.\nFlashback {R}{R}\n{R}: Return this card from your graveyard to your hand."),
        free("sway", Choices.SWAY, "Sorcery", "You control target opponent during their next turn."),
        free("reins", Choices.REINS, "Sorcery", "As an additional cost to cast this spell, you may waterbend {10}.\n" +
            "You control target opponent during their next combat phase. If this spell's additional cost was paid, you control that player during their next turn instead."),
        free("drill", Choices.DRILL, "Sorcery", "Creatures your opponents control block this turn if able, and you choose how those creatures block."),
        free("bulwark", Choices.BULWARK, "Enchantment", "Creatures can't attack you unless their controller pays {X} for each creature they control that's attacking you, where X is the number of enchantments you control."),
        free("charger", Choices.CHARGER, "Creature — Elemental Warrior",
            "Haste\nYou may exert this creature as it attacks. When you do, it gets +1/+1 until end of turn.", "3", "3"),
        free("tollward", Choices.TOLLWARD, "Creature — Elemental Angel",
            "As long as this creature is attacking, creatures can't block unless their controller pays {1} for each of those creatures.", "2", "3"),
        free("cart", Choices.CART, "Artifact — Vehicle", "Crew 2", "3", "3"),
        free("elders", Choices.ELDERS, "Creature — Human Citizen", "Tap two untapped creatures you control: Add one mana of any color.", "1", "1"),
        free("fork", Choices.FORK, "Artifact", "{T}: Add {R} or {U}."),
        free("orchid", Choices.ORCHID, "Artifact", "{R/P}, {T}: Add {G}{G}."),
        Invented(DefinitionFace("orchidvow", Choices.ORCHID_VOW, typeLine = "Sorcery", manaCost = "{2}{G}{G}", rulesText = "Draw a card."),
            OracleCard(Choices.ORCHID_VOW, "{2}{G}{G}", "Sorcery", "Draw a card.")),
        free("lantern", Choices.LANTERN, "Artifact", "{T}: Add {R}.\n{2}: You gain 1 life."),
        free("culling", Choices.CULLING, "Sorcery", "For each creature, its controller sacrifices it unless they pay 2 life."),
        free("verdict", Choices.VERDICT, "Sorcery", "Will of the council — Starting with you, each player votes for a nonland permanent you don't " +
            "control. Exile each permanent with the most votes or tied for most votes."),
        free("goat-gift", Choices.GOAT_GIFT, "Sorcery", "Target opponent creates a 1/1 white Goat creature token."),
        free("bear-gift", Choices.BEAR_GIFT, "Sorcery", "Target opponent creates a 2/2 green Bear creature token."),
        free("caprice", Choices.CAPRICE, "Sorcery", "Starting with you, each player separates all permanents they control into three piles. Then each " +
            "player chooses one of their piles at random and sacrifices those permanents. (Piles can be empty.)"),
        free("winnowing", Choices.WINNOWING, "Sorcery", "Search your library and graveyard for five cards and exile the rest. Put the chosen " +
            "cards on top of your library in any order. You lose half your life, rounded up."),
        free("tinter", Choices.TINTER, "Artifact Creature — Scarecrow", "As this creature enters, choose a color.\nAll cards that aren't on the " +
            "battlefield, spells, and permanents are the chosen color in addition to their other colors.", "1", "3"),
        free("hoarder", Choices.HOARDER, "Creature — Elemental", "This creature enters with three +1/+1 counters on it.\nWhen this creature " +
            "enters, you may move any number of +1/+1 counters from this creature onto other creatures.", "0", "1"),
        free("reckoning", Choices.RECKONING, "Sorcery", "Each player chooses a permanent they control of each permanent type and sacrifices the rest."),
        free("upheaval", Choices.UPHEAVAL, "Sorcery", "Each player chooses an artifact, a creature, an enchantment, and a planeswalker from " +
            "among the nonland permanents they control, then sacrifices the rest. If you control an artifact, you choose the permanents for each " +
            "player instead."),
        free("kindler", Choices.KINDLER, "Artifact", "{0}: Copy target triggered ability you control. You may choose new targets for the copy."),
        Invented(DefinitionFace("plotter", Choices.PLOTTER, typeLine = "Sorcery", manaCost = "{3}{R}",
            rulesText = "Ember Plotter deals 2 damage to any target.\nPlot {R}"),
            OracleCard(Choices.PLOTTER, "{3}{R}", "Sorcery", "Ember Plotter deals 2 damage to any target.\nPlot {R}")),
        Invented(DefinitionFace("masquer", Choices.MASQUER, typeLine = "Creature — Elemental Rogue", manaCost = "{2}{R}",
            rulesText = "Morph {0}", power = "3", toughness = "3"),
            OracleCard(Choices.MASQUER, "{2}{R}", "Creature — Elemental Rogue", "Morph {0}", "3", "3")),
        free("raider", Choices.RAIDER, "Creature — Elemental Warrior", "Haste\nWhenever this creature attacks, it gets +1/+0 until end of turn.", "2", "2"),
        free("harrier", Choices.HARRIER, "Creature — Elemental Warrior", "Haste\nWhenever this creature attacks, it deals 1 damage to target opponent.", "2", "1"),
        free("kindleherald", Choices.KINDLE_HERALD, "Creature — Elemental", "When this creature enters, create a 1/1 red Elemental creature token.", "1", "1"),
        free("warden", Choices.WARDEN, "Creature — Elemental Soldier", "Whenever another creature you control enters, put a +1/+1 counter on this creature.", "1", "1"),
        free("chaplain", Choices.CHAPLAIN, "Creature — Elemental Cleric", "Whenever another creature you control enters, you gain 1 life.", "1", "1"),
        free("mourner", Choices.MOURNER, "Creature — Spirit", "When this creature dies, you gain 1 life.", "1", "1"),
        free("unmaking", Choices.UNMAKING, "Sorcery", "Destroy all creatures."),
        free("destiny", Choices.DESTINY, "Sorcery", "Look at the top three cards of your library and separate them into a face-down pile " +
            "and a face-up pile. An opponent chooses one of the piles. Put that pile into your hand and the other into your graveyard."),
        free("seeking", Choices.SEEKING, "Sorcery", "Search your library for a basic land card, reveal it, put it into your hand, then shuffle. " +
            "You gain 2 life."),
        free("musing", Choices.MUSING, "Sorcery", "You gain 2 life. You may draw a card. If you do, discard a card."),
        Invented(DefinitionFace("surge", Choices.SURGE, typeLine = "Sorcery", manaCost = "{X}{R}",
            rulesText = "Ember Surge deals X damage to any target. You gain X life."),
            OracleCard(Choices.SURGE, "{X}{R}", "Sorcery", "Ember Surge deals X damage to any target. You gain X life.")),
        free("peek", Choices.PEEK, "Sorcery", "Look at target opponent's hand. You may choose a nonland card from it. If you do, that player " +
            "discards that card, then draws a card."),
        free("portent", Choices.PORTENT, "Sorcery", "Scry 2. You gain 1 life."),
        free("defiler", Choices.DEFILER, "Legendary Creature — Elemental", DEFILER_TEXT, "3", "3"),
        Invented(DefinitionFace("whelp", Choices.WHELP, typeLine = "Creature — Elemental Dragon", manaCost = "{1}{R}", power = "2", toughness = "2"),
            OracleCard(Choices.WHELP, "{1}{R}", "Creature — Elemental Dragon", "", "2", "2")),
        free("lancer", Choices.LANCER, "Creature — Elemental Soldier", "When this creature enters, it deals 2 damage to target creature an opponent controls.", "1", "1"),
        free("scout", Choices.SCOUT, "Creature — Merfolk Scout", "When this creature enters, it explores. (Reveal the top card of your library. " +
            "Put that card into your hand if it's a land. Otherwise, put a +1/+1 counter on this creature, then put the card back or put it into " +
            "your graveyard.)", "1", "1"),
        free("gale", Choices.GALE, "Enchantment", "Whenever a creature attacks, it gets -1/-0 until end of turn."),
        free("sentinel", Choices.SENTINEL, "Enchantment", "Whenever an opponent casts a spell, you gain 1 life.\nWhenever an opponent casts a spell, " +
            "each opponent draws a card.\nWhenever an opponent casts a spell, each opponent mills a card."),
        free("hatchling", Choices.HATCHLING, "Creature — Elemental", "Multikicker {R} (You may pay an additional {R} any number of times as " +
            "you cast this spell.)\nThis creature enters with a +1/+1 counter on it for each time it was kicked.", "1", "1"),
        free("pairling", Choices.PAIRLING, "Creature — Elemental", "Kicker {R} (You may pay an additional {R} as you cast this spell.)\n" +
            "Offspring {R} (You may pay an additional {R} as you cast this spell. If you do, when this creature enters, create a 1/1 token copy of it.)", "1", "1"),
        free("waymark", Choices.WAYMARK, "Enchantment", "Landfall — Whenever a land you control enters, you gain 1 life.\nWhenever a land you " +
            "control enters, draw a card.\nWhenever a land you control enters, mill a card."),
        Invented(DefinitionFace("epiphany", Choices.EPIPHANY, typeLine = "Instant", manaCost = "{3}{R}", rulesText = EPIPHANY_TEXT),
            OracleCard(Choices.EPIPHANY, "{3}{R}", "Instant", EPIPHANY_TEXT)),
        free("priest", Choices.PRIEST, "Creature — Human Cleric", PRIEST_TEXT, "1", "3"),
        free("twinguard", Choices.TWINGUARD, "Creature — Elemental Soldier", "This creature can block an additional creature each combat.", "2", "3"),
        free("twin", Choices.TWIN, "Creature — Elemental", "When this creature enters, you gain 1 life.\nWhen this creature enters, you may draw a card.", "1", "1"),
        free("tollkeeper", Choices.TOLLKEEPER, "Creature — Elemental", "When this creature enters, you may pay {1}. If you do, draw a card.", "1", "1"),
        Invented(DefinitionFace("broodraider", Choices.BROODRAIDER, typeLine = "Creature — Elemental Warrior", manaCost = "{2}{R}",
            rulesText = BROODRAIDER_TEXT, power = "2", toughness = "2"),
            OracleCard(Choices.BROODRAIDER, "{2}{R}", "Creature — Elemental Warrior", BROODRAIDER_TEXT, "2", "2")),
        free("galley", Choices.GALLEY, "Artifact — Vehicle", "Crew 3 (Tap any number of creatures you control with total power 3 or more: This Vehicle " +
            "becomes an artifact creature until end of turn.)\nYou may remove a loyalty counter from a planeswalker you control rather than pay this " +
            "Vehicle's crew cost.", "4", "4"),
        free("regent", Choices.REGENT, "Legendary Planeswalker — Chandra", "[+1]: You gain 1 life.", loyalty = "3"),
        free("prophet", Choices.PROPHET, "Legendary Planeswalker — Jace", "[+1]: You gain 1 life.", loyalty = "3"),
    ).associateBy { it.submitted.definition.name }
    private val aliceChoices = aliceCards.map { choiceCards[it] ?: if (it == "Mountain") mountain else error("no card $it") }
    private val bobChoices = bobCards.map { choiceCards[it] ?: when (it) { "Mountain" -> mountain; "Storm Spark" -> spark; else -> error("no card $it") } }

    private val map = Invented(DefinitionFace("map", "Torch Map", typeLine = "Sorcery", manaCost = "{0}",
        rulesText = "Venture into the dungeon."), OracleCard("Torch Map", "{0}", "Sorcery", "Venture into the dungeon."))
    /** The dungeons as Alice's device brings them (OutsideCards), parsed as the server parses them. */
    val outside: List<SubmittedDefinition> = if (companion) listOf(CardDefinition("Ember Stowaway", listOf(DefinitionFace("stowaway", "Ember Stowaway",
        typeLine = "Legendary Creature — Cat Nightmare", manaCost = "{1}{R}", rulesText = "Companion — Each permanent card in your starting deck has " +
            "mana value 2 or less. (If this card is your chosen companion, you may put it into your hand from outside the game for {3} as a sorcery.)\n$companionText",
        power = "3", toughness = "2")), provider = "test").let { SubmittedDefinition(DeckJson.digest(it), it) }) else if (!dungeons) aliceOutside.map { choiceCards.getValue(it).submitted } else listOf(
        CardDefinition("Lantern Crypt", listOf(DefinitionFace("00000000-0000-5000-8000-0000000000d1", "Lantern Crypt", typeLine = "Dungeon",
            rulesText = """
                Crypt Door — You gain 1 life. (Leads to: Bone Hall, Dark Well)
                Bone Hall — Each opponent loses 1 life. (Leads to: Final Vault)
                Dark Well — You gain 2 life. (Leads to: Final Vault)
                Final Vault — You gain 3 life.
            """.trimIndent())), provider = "test"),
        CardDefinition("Sunken City", listOf(DefinitionFace("00000000-0000-5000-8000-0000000000d2", "Sunken City", typeLine = "Dungeon — Undercity",
            rulesText = """
                You can't enter this dungeon unless you "venture into Undercity."
                Flooded Stair — You gain 4 life. (Leads to: Abyss Throne)
                Abyss Throne — You gain 5 life.
            """.trimIndent())), provider = "test"),
    ).map { requireNotNull(org.asyncttwiz.protocol.game.OutsideCards.dungeon(it)) }

    val a = f.a
    val b = f.b
    val game: GameSummary = f.game
    /** Mountains and Storm Sparks; with [creatures] also Ember Cubs (2/1 for {R}), a third each (with [heralds] Ember
     * Heralds instead: 1/1 for {R} whose enters trigger makes a 1/1 token); with [dungeons] Alice's are two
     * thirds Torch Maps. */
    /** The player who doesn't start. */
    val other: String = if (startingPlayer == a) b else a

    /** The deck places the start's shuffle deals Alice's opening hand from, by card. */
    private val handPlaces: Map<Int, Invented> = if (aliceHand.isEmpty()) emptyMap() else
        singleStreamOrder(LineRandom.secret(ByteArray(32) { 3 }), listOf(startingPlayer, if (startingPlayer == a) b else a).indexOf(a), deckSize)
            .take(aliceHand.size).zip(aliceHand.map { choiceCards[it] ?: error("no card $it") }).toMap()

    private val decks = listOf(a, b).associateWith { p -> List(deckSize) { i -> f.id("$p/card/$i") to when {
        p == a && i in handPlaces -> handPlaces.getValue(i)
        aliceChoices.isNotEmpty() && p == a -> aliceChoices[i % aliceChoices.size]
        bobChoices.isNotEmpty() && p == b -> bobChoices[i % bobChoices.size]
        dungeons && p == a -> if (i % 3 == 0) mountain else map
        i % 3 == 2 -> spark
        heralds && i % 3 == 1 -> herald
        extraTurns && i % 3 == 1 -> stride
        declaring && i % 3 == 1 -> if (p == a) hound else oracle
        creatures && i % 3 == 1 -> cub
        else -> mountain
    } } }

    /** The play as it started: the fixture's containers holding the decks' cards in the libraries. */
    val base: PlayState = f.initial.let { p ->
        val cards = decks.flatMap { (player, deck) -> deck.map { (id, card) ->
            PlayCard(id, card.submitted.digest, player, f.id("${if (player == a) "a" else "b"}/LIBRARY"), card.submitted.definition.faces.single().faceId)
        } }
        p.copy(definitions = (listOf(spark.submitted, mountain.submitted) + listOfNotNull(cub.submitted.takeIf { creatures }) +
            listOfNotNull(herald.submitted.takeIf { heralds }) + listOfNotNull(stride.submitted.takeIf { extraTurns }) +
            listOfNotNull(hound.submitted.takeIf { declaring }, oracle.submitted.takeIf { declaring }) +
            listOfNotNull(map.submitted.takeIf { dungeons }) + (aliceChoices + bobChoices + handPlaces.values).map { it.submitted } + outside)
            .distinctBy { it.digest }.sortedBy { it.digest },
            board = p.board.copy(cards = cards, stackEffects = emptyList(), combat = null, engineRecords = emptyList(),
                containers = p.board.containers.map { c ->
                    if (c.zone == PlayZone.LIBRARY && !c.temp) c.copy(cards = cards.filter { it.containerId == c.id }.map { it.id }, layers = emptyList())
                    else c.copy(cards = emptyList(), layers = emptyList())
                }))
    }

    private val secret = LineRandom.secret(ByteArray(32) { 3 })

    /**
     * Each deck in the order whose shuffle at the game's start deals what the fixture always dealt: the scenarios here were
     * written on the libraries the game's single stream gave (I-D56 §9 before each player had their own, HIS-042, HIS-192), so the
     * fixture orders each deck so that its owner's own stream shuffles it into that same order (same cards, same ids).
     */
    private val dealt = decks.mapValues { (p, deck) -> singleStreamDeal(secret, p, listOf(startingPlayer, other).indexOf(p), deck) }

    /** As the server starts it: every player's Skip when I have no choice off in the shared state (I-D56 §13). */
    val model: GameModel = GameModel(engineAsStarted(listOf(a, b).map { p ->
        Seat(PlayerId(p), dealt.getValue(p).map { (id, card) -> DeckCard(CardId(id), card.definition) },
            if (p != a) emptyList() else outside.mapIndexed { i, d ->
                DeckCard(CardId(f.id("$p/outside/$i")), checkNotNull(org.asyncttwiz.protocol.game.GameCards.parse(d.definition).definition) { "Unreadable outside card ${d.digest}" }) })
    }),
        TableState(secret = secret))
    /** STK-289: the players arrange their graveyards where a deck reads their order, as the server decides it. */
    private fun engineAsStarted(seats: List<Seat>) =
        Engine.newGame(seats, arrangeGraveyards = org.asyncttwiz.protocol.game.GraveyardOrder.judge(seats).arranged)
    val codec = EngineJson(GameDefinitions.of(model.engine))
    /** The state before the game's start (the root's checkpoint, as the server stores it). */
    val rootState: String = codec.encodeModel(model)

    /** The server's first event: the game started (Alice first), simultaneous mulligans. */
    val start: GameEvent = EventBuilder(model, f.id("start"), f.id("root"), "server").run {
        perform(Input.StartGame(StartOptions(startingPlayer = PlayerId(startingPlayer), simultaneousMulligans = true, freeFirstMulligan = true,
            companions = if (companion && companionChosen) mapOf(PlayerId(a) to CardId(f.id("$a/outside/0"))) else emptyMap())))
        answerRandoms()
        build()
    }


    /** The other player's keep, the server's next event after [start] (TRN-027: the starting player's device waits for
     * it; an opening keep is never assumed). */
    val keep: GameEvent = EventBuilder(model.copy(), f.id("keep/$other"), start.id, other).run {
        perform(Input.SetupAnswer(PlayerId(other), arcanum.engine.decision.Answer.Option("Keep")))
        answerRandoms()
        build()
    }

    /** The state after [keep]. */
    val kept: GameModel get() = model.copy().also { it.apply(keep) }

    /** The snapshot a device loads at the start (both local heads at the start event); with [otherKept], after the other
     * player's [keep] (both local heads there): the starting player's keep then begins the first turn. By default the
     * player plays on while the other is away: "Always assume resolves" on (HIS-096, HIS-181). */
    fun snapshot(settings: org.asyncttwiz.protocol.game.PlaySettings? = PLAYS_ON, otherKept: Boolean = false): EngineSnapshot =
        if (otherKept) EngineSnapshot(codec.encodeDefinitions(), f.id("root"), keep.id, codec.encodeModel(kept),
            localHeads = mapOf(a to keep.id, b to keep.id), settings = settings)
        else EngineSnapshot(codec.encodeDefinitions(), f.id("root"), start.id, codec.encodeModel(model),
            localHeads = mapOf(a to start.id, b to start.id), settings = settings)

    /** The snapshot the other player's device loads after [events] made on [snapshot] (otherKept) up to [state]: their
     * local head at [keep], the events past it buffered. */
    fun behind(events: List<GameEvent>, state: GameModel): EngineSnapshot =
        EngineSnapshot(codec.encodeDefinitions(), f.id("root"), events.last().id, codec.encodeModel(state),
            localHeads = mapOf(startingPlayer to events.last().id, other to keep.id),
            baseId = keep.id, base = codec.encodeModel(kept), events = events.map(codec::encodeEvent))

    /** The revision the server sends for [event] (accepted), with the local heads after it. */
    fun revision(event: GameEvent, n: Int, heads: Map<String, String>): GameRevision = GameRevision(game.id, "$n", "${n + 1}",
        DeviceRandom.uuid(), event.author, GameScope(game.id, playId = base.id), game, engineEvent = codec.encodeEvent(event),
        engine = EngineUpdate(localHeads = heads))
}

/** A player who plays on while the other is away (HIS-096, HIS-181: the other player's pauses assumed at once). */
internal val PLAYS_ON = org.asyncttwiz.protocol.game.PlaySettings(assume = org.asyncttwiz.protocol.game.AssumeResolves.Always)

/**
 * [deck] (of [player], whose shuffle was the [k]-th random answer of the game's start) in the order whose shuffle by its
 * owner's own stream (HIS-042, HIS-192, 2026-11-15) deals what the game's single stream dealt before each player had their own: test
 * scenarios written on those libraries keep the same cards in the same places (same ids).
 */
internal fun <T> singleStreamDeal(secret: String, player: String, k: Int, deck: List<T>): List<T> {
    val old = singleStreamOrder(secret, k, deck.size)
    val new = LineRandom.order(secret, 0, PlayerId(player), 0, deck.indices.toList())
    // The own stream's shuffle puts deck position new[j] at j; the single stream put old[j] there
    val order = IntArray(deck.size)
    for (j in deck.indices) order[new[j]] = old[j]
    return order.map { deck[it] }
}

/** The order the game's single stream (line 0, its [k]-th answer) shuffled [n] cards into: the deck positions, top first. */
private fun singleStreamOrder(secret: String, k: Int, n: Int): List<Int> {
    val prefix = ("async-tt-wiz/engine-line/v1\u0000" + secret + "\u0000" + 0 + "\u0000" + k + "\u0000").encodeToByteArray()
    var counter = 0L
    var block = ByteArray(0)
    var offset = 0
    fun next(): Long {
        if (offset == block.size) {
            block = java.security.MessageDigest.getInstance("SHA-256").digest(prefix + ByteArray(8) { (counter shr ((7 - it) * 8)).toByte() })
            counter++; offset = 0
        }
        var word = 0L
        repeat(4) { word = (word shl 8) or (block[offset++].toLong() and 255) }
        return word
    }
    val result = (0 until n).toMutableList()
    for (i in result.lastIndex downTo 1) {
        val j = org.asyncttwiz.protocol.RandomV1.sample(i + 1, ::next)
        val v = result[i]; result[i] = result[j]; result[j] = v
    }
    return result
}
