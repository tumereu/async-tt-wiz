package org.asyncttwiz.e2e

import org.asyncttwiz.catalog.CardCatalog
import org.asyncttwiz.catalog.CardCatalogFiles
import org.asyncttwiz.catalog.CatalogCards
import org.asyncttwiz.protocol.CardDefinition
import org.asyncttwiz.protocol.DeckJson
import java.io.File
import java.util.UUID

/** One printed face of a [TestCard], as its record in the test cards' catalog holds it. */
data class TestFace(val name: String, val typeLine: String, val manaCost: String = "", val rulesText: String = "",
    val power: String = "", val toughness: String = "", val loyalty: String = "", val defense: String = "") {
    /** Its printing id: made from its name, so it stays the same however the cards are ordered. */
    val id: String get() = UUID.nameUUIDFromBytes("e2e/$name".encodeToByteArray()).toString()
}

/**
 * An invented card (AGENTS.md: our own names and costs, wording from real oracle templates) of the test cards' catalog
 * (tests/fixtures/card-catalog), in set [set]: the catalog's records of these cards are generated from them
 * ([TestCardsFixture], kept the same by TestCardsFixtureTest), so the server and the phones read them from their catalog
 * like any card. [name] the card's name ("A // B" for a card of two faces), [faces] its printed faces in order, [layout]
 * MTGJSON's, [scryfallId] a picture id of its own (invented) or none, [token] a token record (as dungeons are, CR 309),
 * [flavorName] the name its printing gives it instead of its own (MTGJSON's `flavorName`, LOB-150), for a card of one face;
 * [originalText] the text its printing prints where it isn't its Oracle text (MTGJSON's `originalText`, TBL-209), for a card
 * of one face; [borderColor] and [frameEffects] its printing's frame (MTGJSON's), none given for the regular frame.
 */
class TestCard(val name: String, val faces: List<TestFace>, val layout: String = "normal", val set: String = TestCards.SET,
    val scryfallId: String? = null, val token: Boolean = false, val flavorName: String? = null, val originalText: String? = null,
    val borderColor: String? = null, val frameEffects: List<String> = emptyList()) {
    /** The printing a deck or cube names it by (its first face's). */
    val printingId: String get() = faces.first().id
    /** Its card data, exactly as the server builds it from the catalog (CatalogCards.definition). */
    val definition: CardDefinition get() = TestCatalog.definition(printingId)
    val digest: String get() = DeckJson.digest(definition)
    override fun toString() = name
}

/** The test cards' catalog the e2e server serves (:catalog:testCardsCatalog), read once. */
object TestCatalog {
    private val catalog: CardCatalog by lazy {
        val directory = File(requireNotNull(System.getProperty("atw.e2e.catalogDir")) { "Run the e2e tests with ./scripts/gradle.sh :e2e:test" })
        CardCatalogFiles.read(File(directory, File(directory, "current").readText().trim() + CardCatalogFiles.SUFFIX))
    }
    private val definitions = java.util.concurrent.ConcurrentHashMap<String, CardDefinition>()

    /** The test cards' catalog's build, as a phone's installed card records name it. */
    val metadata: org.asyncttwiz.storage.CatalogMetadata by lazy {
        org.asyncttwiz.storage.CatalogMetadata(catalog.header.mtgjsonDate, catalog.header.mtgjsonVersion)
    }

    /** The faces of the card printing [printingId] is a face of, front first, as a phone's card records hold them (the
     * records the app indexes the catalog into); null for a printing the catalog doesn't have. */
    fun faces(printingId: String): List<org.asyncttwiz.storage.CatalogPrinting>? = catalog.printing[printingId]?.let { printing ->
        CatalogCards.linked(catalog, printing).map { side -> val face = catalog.faces[side.face]
            org.asyncttwiz.storage.CatalogPrinting(side.id, face.name, side.set, side.number, "English", face.side, side.scryfall, side.token,
                side.others, CatalogCards.sourceRecord(side, face).toString()) }
    }

    /** The card data of the physical card printing [printingId] is a face of. */
    fun definition(printingId: String): CardDefinition = definitions.getOrPut(printingId) {
        // As a deck or cube holds it (the server's ServerCatalog.card)
        org.asyncttwiz.protocol.PhysicalCardFaces.normalize(
            CatalogCards.definition(catalog, requireNotNull(catalog.printing[printingId]) { "No printing $printingId in the test cards' catalog" }))
    }
}

/**
 * Invented cards for the e2e games (AGENTS.md: our own names and costs, wording from real oracle templates), in the test
 * cards' catalog: the card data the server and both devices parse. The interim app tests' cards (EngineGameFixture) have
 * the same names and texts. Every card has a name of its own (the catalog knows a card by its name).
 */
object TestCards {
    /** The set of the e2e cards in the test cards' catalog. */
    const val SET = "E2E"
    /** The set of the basic lands the server supplies with pod decks (M21, as in the real catalog; LOB-052). */
    const val BASICS = "M21"

    private fun card(name: String, typeLine: String, manaCost: String = "", rulesText: String = "", power: String = "",
        toughness: String = "", loyalty: String = "", scryfallId: String? = null, set: String = SET, flavorName: String? = null,
        originalText: String? = null, borderColor: String? = null, frameEffects: List<String> = emptyList()) =
        TestCard(name, listOf(TestFace(name, typeLine, manaCost, rulesText, power, toughness, loyalty)), set = set, scryfallId = scryfallId,
            flavorName = flavorName, originalText = originalText, borderColor = borderColor, frameEffects = frameEffects)

    private const val LEARN = "Learn. (You may reveal a Lesson card you own from outside the game and put it into your hand, or discard a card to draw a card.)"

    // The basic lands (M21): pod decks get them from the server (LOB-052), decks use the Mountain
    val plains = card("Plains", "Basic Land — Plains", set = BASICS)
    val island = card("Island", "Basic Land — Island", set = BASICS)
    val swamp = card("Swamp", "Basic Land — Swamp", set = BASICS)
    val mountain = card("Mountain", "Basic Land — Mountain", set = BASICS)
    val forest = card("Forest", "Basic Land — Forest", set = BASICS)
    val spark = card("Storm Spark", "Instant", "{R}", "Storm Spark deals 3 damage to any target.")
    val cub = card("Ember Cub", "Creature — Elemental Cat", "{R}", power = "2", toughness = "1")
    val herald = card("Ember Herald", "Creature — Elemental", "{R}", "When this creature enters, create a 1/1 red Elemental creature token.",
        power = "1", toughness = "1")
    val hound = card("Cinder Hound", "Creature — Elemental Dog", "{R}", "{R}: This creature gets +1/+0 until end of turn.", "2", "1")
    val stride = card("Ember Stride", "Sorcery", "{R}", "Take an extra turn after this one.")
    /** A free instant: casting it gives the other player a pause (their answer may be assumed) without using mana. */
    val glimmer = card("Idle Glimmer", "Instant", "{0}", "Draw a card.")
    /** Another free instant, telling itself apart from the Glimmer by what it does. */
    val glint = card("Ember Glint", "Instant", "{0}", "You gain 2 life.")
    /** A free single-target counterspell. */
    val quench = card("Quench Spark", "Instant", "{0}", "Counter target spell.")
    /** Report KX8GYS: a spell that costs far less on a tapped creature, payable only with that target. */
    val banishing = card("Ember Banishing", "Sorcery", "{3}{R}", "This spell costs {3} less to cast if it targets a tapped creature.\nExile target creature.")
    /** A free sweeper that also hurts both players (HIS-246: a resolution that kills and changes life). */
    val quake = card("Ember Quake", "Sorcery", "{0}", "Ember Quake deals 1 damage to each creature and each player.")
    /** A free creature that enters tapped. */
    val drowsy = card("Drowsy Pup", "Creature — Dog", "{0}", "This creature enters tapped.", "1", "1")
    /** A loop of mandatory actions on its own (CR 104.4b): it enters and is sacrificed, dies and comes back, again and again. */
    val wisp = card("Restless Wisp", "Creature — Spirit", "{0}",
        "When this creature enters, sacrifice a creature.\nWhen this creature dies, return it to the battlefield under its owner's control.",
        "1", "1")
    /** Makes a token copy of itself as it enters (when cast), drawn with a picture of its own (an invented art id). */
    val twin = card("Ember Twin", "Creature — Elemental", "{R}", "When this creature enters, if you cast it, create a token that's a copy of it.",
        "2", "1", scryfallId = UUID.nameUUIDFromBytes("e2e/art/Ember Twin".encodeToByteArray()).toString())
    /** Two different enters triggers (STK-030, STK-185: their order is asked in Normal and Control; Quick puts them on unasked, either
     * order ending the same, owner 2026-12-23). */
    val twinherald = card("Ember Twinherald", "Creature — Elemental", "{R}",
        "When this creature enters, you gain 1 life.\nWhen this creature enters, draw a card.", "1", "1")
    /** An X spell (STK-023, STK-138): X damage to any target, X paid by its caster's mana. */
    val burst = card("Ember Burst", "Sorcery", "{X}", "Ember Burst deals X damage to any target.")
    /** A spell whose text is taller than half the table in a target bar (STK-047, STK-144; the bar shows the text without reminder text,
     * so it is long by its own sentences). */
    val cascade = card("Ember Cascade", "Instant", "{R}", "Ember Cascade deals 3 damage to any target." + " You gain 1 life.".repeat(160))
    /** A bestow creature whose bestow needs collect evidence (owner playtest 2026-11-05 evening: its Bestow chip was missing
     * while the evidence couldn't be collected). */
    val lark = card("Cinder Lark", "Enchantment Creature — Elemental Bird", "{R}",
        "Bestow—{R}, Collect evidence 6. (To pay this bestow cost, pay {R} and exile cards with total mana value 6 or greater from your graveyard.)\n" +
            "Flying, haste\nEnchanted creature gets +1/+1 and has flying and haste.", "1", "1")
    /** TBL-209 (owner 2026-11-21, E6): a retro printing: it prints "Ward {1}" without the reminder text its Oracle text has, so
     * its Inspect reminds Ward as well as Flying. */
    val gloamWisp = card("Gloam Wisp", "Creature — Spirit", "{1}{R}",
        "Flying\nWard {1} (Whenever this creature becomes the target of a spell or ability an opponent controls, counter it unless that player pays {1}.)",
        "1", "1", originalText = "Flying\nWard {1}")
    /** TBL-209 (playtest 2026-11-30: a showcase printing had no Sneak chip): a borderless showcase printing, which leaves out the
     * reminder text its Oracle text gives Sneak, and MTGJSON gives no `originalText` for it, so its Inspect reminds Sneak. */
    val moonlitTechnique = card("Moonlit Technique", "Sorcery", "{2}{R}",
        "Sneak {1}{R} (You may cast this spell for {1}{R} if you also return an unblocked attacker you control to hand during the declare blockers step.)\n" +
            "Draw two cards.", borderColor = "borderless", frameEffects = listOf("inverted", "showcase"))
    /** Empties its caster's hand for free. */
    val thoughts = card("Empty Thoughts", "Sorcery", "{0}", "Discard your hand.")
    // Castability (castability spec §6): free permanents, so a board is out on the first turn
    /** Costs {1}{R} on a tapped creature, {3}{R} on another. */
    val rebuke = card("Ember Rebuke", "Sorcery", "{3}{R}", "This spell costs {2} less to cast if it targets a tapped creature.\nExile target creature.")
    /** A free rock making two mana. */
    val geode = card("Ember Geode", "Artifact", "{0}", "{T}: Add {R}{R}.")
    /** The owner's example: {R}{R} for each creature type among its targets. */
    val typeToll = card("Ember Toll", "Sorcery", "{0}", "This spell costs {R}{R} more to cast for each creature type among target creatures.\nTap up to five target creatures.")
    val quadBeast = card("Quad Beast", "Creature — Elf Bear Ox Human", "{0}", power = "1", toughness = "1")
    val twoTypes = card("Elf Bear", "Creature — Elf Bear", "{0}", power = "1", toughness = "1")
    val otherTwoTypes = card("Ox Human", "Creature — Ox Human", "{0}", power = "1", toughness = "1")
    val sameTwoTypes = card("Bear Elf", "Creature — Elf Bear", "{0}", power = "1", toughness = "1")
    val oneType = card("Lone Goat", "Creature — Goat", "{0}", power = "1", toughness = "1")
    /** HIS-289 (problem report 6QKG9L, Killing Wave's wording with a fixed amount): a free sorcery asking each creature's controller
     * about each creature in turn. */
    val culling = card("Ember Culling", "Sorcery", "{0}", "For each creature, its controller sacrifices it unless they pay 2 life.")
    /** STK-291 (Council's Judgment's wording): a free vote, and a free sorcery giving the other player two different permanents to vote for. */
    val verdict = card("Ember Verdict", "Sorcery", "{0}", "Will of the council — Starting with you, each player votes for a nonland permanent " +
        "you don't control. Exile each permanent with the most votes or tied for most votes.")
    val goatGift = card("Goat for You", "Sorcery", "{0}", "Target opponent creates a 1/1 white Goat creature token.")
    val bearGift = card("Bear for You", "Sorcery", "{0}", "Target opponent creates a 2/2 green Bear creature token.")
    /** STK-296 (Whims of the Fates' wording): free; each player's permanents into three piles, one of each sacrificed at random. */
    val caprice = card("Ember Caprice", "Sorcery", "{0}", "Starting with you, each player separates all permanents they control into three piles. " +
        "Then each player chooses one of their piles at random and sacrifices those permanents. (Piles can be empty.)")
    /** STK-254 (owner, 2026-12-15; Remembered Ancient's wording on an enters trigger): a free creature entering with three +1/+1 counters
     * that may move any number of them onto other creatures, how many asked once per creature. */
    val hoarder = card("Ember Hoarder", "Creature — Elemental", "{0}", "This creature enters with three +1/+1 counters on it.\nWhen this " +
        "creature enters, you may move any number of +1/+1 counters from this creature onto other creatures.", "0", "1")
    /** {5}, {1} less for each target. */
    val hush = card("Ember Hush", "Sorcery", "{5}", "This spell costs {1} less to cast for each target creature.\nTap up to five target creatures.")
    /** A rising cost per target, strive's template. */
    val striving = card("Ember Striving", "Sorcery", "{R}", "This spell costs {1}{R} more to cast for each target creature beyond the first.\nTap up to five target creatures.")
    /** Spells that target it cost more, on the other side. */
    val wardedPup = card("Warded Pup", "Creature — Dog", "{0}", "Spells your opponents cast that target this creature cost {2} more to cast.", "1", "1")
    /** X and a reduction read from its target. */
    val cleave = card("Ember Cleave", "Sorcery", "{X}{3}{R}", "This spell costs {3} less to cast if it targets a tapped creature.\nThis spell deals X damage to target creature.")
    /** A hasty mana creature, tappable at once. */
    val sprite = card("Ember Sprite", "Creature — Elemental", "{0}", "Haste\n{T}: Add {R}.", "1", "1")
    /** A second hasty mana creature, told apart from the Sprite by its name. */
    val whisp = card("Ember Whisp", "Creature — Elemental", "{0}", "Haste\n{T}: Add {R}.", "1", "1")
    /** Pays {1} again and again: every payment for an ability is a payment. */
    val engineRock = card("Ember Engine", "Artifact", "{0}", "{1}: You gain 1 life.")
    val painStone = card("Pain Stone", "Artifact", "{0}", "{T}: Add {C}.\n{T}: Add {R}. This artifact deals 1 damage to you.")
    val tomb = card("Tomb Stone", "Artifact", "{0}", "{T}: Add {C}{C}. This artifact deals 2 damage to you.")
    val doom = card("Doom Stone", "Artifact", "{0}", "{T}: Add {R}. This artifact deals 40 damage to you.")
    val chargeStone = card("Charge Stone", "Artifact", "{0}", "This artifact enters with a charge counter on it.\n{T}, Remove a charge counter from this artifact: Add {R}.")
    val bloodAltar = card("Blood Altar", "Artifact", "{0}", "Sacrifice a creature: Add {R}.")
    val signet = card("Ember Signet", "Artifact", "{0}", "{1}, {T}: Add {R}{U}.")
    val filter = card("Filter Stone", "Artifact", "{0}", "{R/U}, {T}: Add two mana in any combination of {R} and/or {U}.")
    val prism = card("Ember Prism", "Artifact", "{0}", "{T}: Add one mana of any color.")
    /** STK-263: two different colours chosen at once (CR 106.1a). */
    val pairstone = card("Ember Pairstone", "Artifact", "{0}", "{T}: Add two mana of different colors.")
    /** STK-287: one mana of any type a land could produce, colourless among them beside the [ashFlats]' red (CR 106.7). */
    val mirrorstone = card("Ember Mirrorstone", "Artifact", "{0}", "{T}: Add one mana of any type that a land you control could produce.")
    /** STK-287: a land that makes {C} or {R}. */
    val ashFlats = card("Ashen Flats", "Land", rulesText = "{T}: Add {C}.\n{T}: Add {R}.")
    /** STK-300: a land with an ability usable only during the end of combat step (CR 511.1, 602.5b). */
    val cinderDunes = card("Cinder Dunes", "Land — Desert",
        rulesText = "{T}: Add {C}.\n{T}: This land deals 1 damage to target attacking creature. Activate only during the end of combat step.")
    /** STK-263: one colour or more chosen at once as its ability resolves (CR 105.1). */
    val dyestone = card("Ember Dyestone", "Artifact", "{0}", "{T}: Target creature becomes the color or colors of your choice until end of turn.")
    val boost = card("Mountain Hymn", "Enchantment", "{0}", "Whenever you tap a Mountain for mana, add an additional {R}.")
    /** A way Autotap can't find (an announced amount): {U} through it. */
    val xStone = card("Measure Stone", "Artifact", "{0}", "{X}, {T}: Add X mana of any one color.")
    val blueNote = card("Blue Note", "Sorcery", "{U}", "Draw a card.")
    val twoPence = card("Two Pence", "Sorcery", "{2}", "Draw a card.")
    /** STK-154: a generic {1}, for Autotap to pay with the source a coloured card in hand doesn't need. */
    val onePence = card("One Pence", "Sorcery", "{1}", "Draw a card.")
    /** STK-154: a free blue mana rock beside the Ember Shard. */
    val blueShard = card("Blue Shard", "Artifact", "{0}", "{T}: Add {U}.")
    /** Its additional cost is a land: tapped for its mana first, then sacrificed (CR 601.2g before 601.2h). */
    val landEater = card("Land Eater", "Sorcery", "{R}", "As an additional cost to cast this spell, sacrifice a land.\nDraw a card.")
    val tapPact = card("Tap Pact", "Sorcery", "{R}", "As an additional cost to cast this spell, tap an untapped creature you control.\nDraw a card.")
    val bloodPact = card("Blood Pact", "Sorcery", "{R}", "As an additional cost to cast this spell, pay 2 life.\nDraw a card.")
    val offering = card("Altar Offering", "Sorcery", "{R}", "As an additional cost to cast this spell, sacrifice a creature.\nDraw a card.")
    /** Problem report 9HBW6Y: an additional cost of two alternatives, one of them mana: its option is "Pay {1}{R}" (STK-030). */
    val feast = card("Ember Feast", "Sorcery", "{0}", "As an additional cost to cast this spell, sacrifice a creature or pay {1}{R}.\nDraw a card.")
    /** An instant castable only through a pain source, for Quick mode's windows. */
    val redFlash = card("Red Flash", "Instant", "{R}", "Draw a card.")
    /** An instant castable only on a tapped creature with this mana. */
    val tappedFlash = card("Tapped Flash", "Instant", "{1}{R}", "This spell costs {1} less to cast if it targets a tapped creature.\nTap target creature.")
    /** Counters unless paid, for free. */
    val freeTax = card("Free Tax", "Instant", "{0}", "Counter target spell unless its controller pays {1}.")
    val emberStone = card("Ember Stone", "Artifact", "{0}", "{T}: Add {C}.")
    /** A free source with a second ability it can't use early on (TBL-124, TBL-153): its chips open even with only the mana usable. */
    /** A spell with convoke and something to do (STK-024: its panel always opens). */
    val rally = card("Ember Rally", "Sorcery", "{2}{R}", "Convoke\nDraw a card.")
    /** STK-160: a free source of two mana at once. */
    val voidGeode = card("Void Geode", "Artifact", "{0}", "{T}: Add {C}{C}.")
    /** STK-154: a land that becomes a creature by its own ability, and pays for it last. */
    val stirringCrag = card("Stirring Crag", "Land", "", "{T}: Add {R}.\n{2}: This land becomes a 3/3 red Elemental creature until end of turn. It's still a land.")
    /** STK-293: a free creature with devour, and a free one whose own ability would have it enter tapped. */
    val devourer = card("Ember Glutton", "Creature — Dragon", "{0}", "Devour 1 (As this creature enters, you may sacrifice any number of creatures. " +
        "It enters with that many +1/+1 counters on it.)", "3", "3")
    val dozer = card("Ember Dozer", "Creature — Bear", "{0}", "Creatures you control enter tapped.", "2", "2")
    /** WEB-144: convoke with an X, whose panel is an overlay on the desktop table. */
    val swell = card("Ember Swell", "Sorcery", "{X}", "Convoke\nYou gain X life.")
    val cairn = card("Ember Cairn", "Artifact", "{0}", "{T}: Add {R}.\n{5}: You gain 1 life.")
    val study = card("Ember Reading", "Sorcery", "{0}", "Draw a card.")
    /** A triggered mana ability of a colour chosen as it resolves (CR 605.1b, 605.4a). */
    val bounty = card("Ember Bounty", "Enchantment — Aura", "{0}", "Enchant land\nWhenever enchanted land is tapped for mana, its controller adds an additional one mana of any color.")
    val redBlue = card("Red Blue", "Sorcery", "{R}{U}", "Draw a card.")
    val oneTap = card("One Tap", "Sorcery", "{1}", "As an additional cost to cast this spell, tap an untapped creature you control.\nDraw a card.")
    /** A cost a panel can change: kicker adds to it. */
    val clan = card("Ember Clan", "Creature — Elemental", "{1}", "Kicker {1}", "1", "1")
    /** Two ways, offspring dearer: for a panel paying several sources. */
    val brood = card("Ember Brood", "Creature — Elemental", "{0}", "Offspring {2}", "1", "1")
    /** A free mana rock: identical ones lie in one stack (TBL-053). */
    val shard = card("Ember Shard", "Artifact", "{0}", "{T}: Add {R}.")
    /** An artifact sacrificed for its mana, and a spell whose cost exiles a card from the graveyard, that artifact too (CR 601.2g, 601.2h). */
    val pearl = card("Ember Pearl", "Artifact", "{0}", "{T}, Sacrifice this artifact: Add {R}.")
    val graveToll = card("Ember Grave Toll", "Sorcery", "{R}", "As an additional cost to cast this spell, exile a card from your graveyard.\nYou gain 3 life.")
    /** STK-228: a land whose mana carries a restriction (CR 106.6), and a creature spell it may pay for. */
    val gildleaf = card("Gildleaf Grove", "Land", rulesText = "{T}: Add {G}. Spend this mana only to cast creature spells.")
    val hedgeCub = card("Hedge Cub", "Creature — Bear", "{1}", "", "1", "1")
    /** Problem report JN5UQN: a free creature that connives as it enters (CR 701.50a: draw a card, then discard a card). */
    val conniver = card("Ember Schemer", "Creature — Human Rogue", "{0}",
        "When this creature enters, it connives. (Draw a card, then discard a card. If you discarded a nonland card, put a +1/+1 counter on this creature.)",
        "1", "1")
    /** ZON-143 (problem report 22C24A, Traveling Chocobo's wording): a free Bird whose controller may look at the top card of their
     * library any time, conniving as it enters (draw, then discard: a new top card while a choice is pending). */
    val lookout = card("Ember Lookout", "Creature — Bird", "{0}",
        "You may look at the top card of your library any time.\nWhen this creature enters, it connives. (Draw a card, then discard a card. " +
            "If you discarded a nonland card, put a +1/+1 counter on this creature.)", "1", "1")
    /** A free creature with start your engines! (CR 702.179): its controller gets speed, which a sourceless trigger raises. */
    val racer = card("Ember Racer", "Creature — Goblin Pilot", "{0}",
        "Start your engines! (If you have no speed, it starts at 1. It increases once on each of your turns when an opponent loses life. Max speed is 4.)",
        "1", "1")
    /** A free creature with offspring {R} (ZON-080, ZON-108: its "Cast" and "Cast with offspring {R}" chips). */
    val kit = card("Ember Kit", "Creature — Elemental Fox", "{0}",
        "Offspring {R} (You may pay an additional {R} as you cast this spell. If you do, when this creature enters, create a 1/1 token copy of it.)",
        "1", "1")
    /** A free creature with a pump ability. */
    val ashHound = card("Ash Hound", "Creature — Elemental Dog", "{0}", "{R}: This creature gets +1/+0 until end of turn.", "1", "1")
    /** LOB-150, TBL-138, TBL-197: a free creature printed under another name (as Secret Lair and Universes Within printings are):
     * the table and Inspect show "Sparkfang the Kitten", Automatum plays it as Ember Pyreling. */
    val pyreling = card("Ember Pyreling", "Creature — Elemental Cat", "{0}", power = "1", toughness = "1",
        flavorName = "Sparkfang the Kitten")
    /** A free creature with nothing to do. */
    val pup = card("Ash Pup", "Creature — Elemental Dog", "{0}", power = "1", toughness = "1")
    /** A free creature exiling an opponent's creature until it leaves (TBL-241, TBL-242; Banisher Priest's template, CR 610.3). */
    val banisher = card("Banisher Cub", "Creature — Cat Cleric", "{0}", "When this creature enters, exile target creature an " +
        "opponent controls until this creature leaves the battlefield.", "2", "2")
    /** A free creature with trample (CMB-033: its damage divides among its blockers and the defender). */
    val brute = card("Cinder Brute", "Creature — Elemental Ox", "{0}", "Trample", "2", "2")
    /** Problem report JVPJ8Y: a free 4/3 without trample: blocked by two Ash Pups, its damage divides order-free (STK-033). */
    val hauler = card("Zinc Hauler", "Artifact Creature — Construct", "{0}", power = "4", toughness = "3")
    /** Free Equipment with a free equip. */
    val blade = card("Ember Blade", "Artifact — Equipment", "{0}", "Equipped creature gets +1/+0.\nEquip {0}")
    /** A sorcery too dear for one Mountain that cycles for {R} (ZON-080, ZON-108: its Cycling chip). */
    val musing = card("Ember Musing", "Sorcery", "{3}{R}", "Draw two cards.\nCycling {R} ({R}, Discard this card: Draw a card.)")
    /** An instant milling fourteen that cycles for {R} with a "when you cycle" trigger (owner playtest 2026-11-07: worded
     * as a real cycling card with a cycle trigger, STK-057, STK-129). */
    val reason = card("Shattered Reason", "Instant", "{1}{U}{U}",
        "Each opponent mills fourteen cards.\nCycling {R} ({R}, Discard this card: Draw a card.)\nWhen you cycle this card, each opponent mills four cards.")
    /** A free instant dealing 1 damage to any target (a targeted spell that needs no mana). */
    val flick = card("Ember Flick", "Instant", "{0}", "Ember Flick deals 1 damage to any target.")
    /** Owner, 2027-01-01 (HIS-182, HIS-187): a free creature with flash, cast in the other player's main phase. */
    val ambusher = card("Ember Ambusher", "Creature — Elemental", "{0}", "Flash", "1", "1")
    /** Problem report JNS5SC: a free creature giving an instant or sorcery card in its controller's graveyard flashback. */
    val recaller = card("Ember Recaller", "Creature — Elemental", "{0}", "When this creature enters, target instant or sorcery card in your graveyard " +
        "gains flashback until end of turn. The flashback cost is equal to its mana cost. (You may cast that card from your graveyard for its " +
        "flashback cost. Then exile it.)", "1", "1")
    /** ZON-108 (owner 2026-11-29): a free creature giving its controller's red permanent spells an optional cost, the Defilers' wording. */
    val defiler = card("Vahor's Ember Defiler", "Legendary Creature — Elemental", "{0}", "As an additional cost to cast red permanent spells, " +
        "you may pay 2 life. Those spells cost {R} less to cast if you paid life this way. This effect reduces only the amount of red mana you pay.", "3", "3")
    /** A {1}{R} 2/2: a red permanent spell the Defiler's cost may pay for. */
    val whelp = card("Ember Whelp", "Creature — Elemental Dragon", "{1}{R}", "", "2", "2")
    /** STK-231 (owner playtest 2026-11-29, Postmortem Professor's wording): a free 1/1 whose ability from the graveyard exiles one of
     * its owner's instant or sorcery cards there as a cost. */
    val lecturer = card("Grave Lecturer", "Creature — Zombie Warlock", "{0}",
        "{R}, Exile an instant or sorcery card from your graveyard: Return this card from your graveyard to the battlefield.", "1", "1")
    /** Owner playtest 2026-11-15 (a cast that makes a trigger, Firebrand Archer style): each noncreature spell its controller
     * casts puts its trigger on the Stack above that spell. */
    val archer = card("Ember Archer", "Creature — Human Archer", "{0}",
        "Whenever you cast a noncreature spell, this creature deals 1 damage to each opponent.", "1", "1")
    /** A fetch-style land (owner playtest 2026-11-05 evening): its ability searches its controller's library for a basic land. */
    val cinderTrail = card("Cinder Trail", "Land",
        rulesText = "{T}, Pay 1 life, Sacrifice this land: Search your library for a basic land card, put it onto the battlefield, then shuffle.")

    /** A free sorcery that gives its caster an emblem (TRN-053: the emblem's round chip by the life square). */
    val sigil = card("Ember Sigil", "Sorcery", "{0}", "You get an emblem with \"Creatures you control get +1/+1.\"")
    /** A free sorcery: the Ring tempts its caster (TBL-133, TRN-072: a Ring-bearer's chip and the Ring's chip by the life square). */
    val beckoning = card("Ember Beckoning", "Sorcery", "{0}", "The Ring tempts you.")
    /** A free creature whose enters trigger asks to pay {1} or not (STK-049: Pay or Don't pay). */
    val tollkeeper = card("Ember Tollkeeper", "Creature — Elemental", "{0}", "When this creature enters, you may pay {1}. If you do, draw a card.", "1", "1")
    /** SYS-209 (owner 2026-11-26): a free creature whose "you may pay" costs mana and life, so its yes and its payment are two steps. */
    val levy = card("Ember Levy", "Creature — Elemental", "{0}", "When this creature enters, you may pay {1} and 2 life. If you do, draw a card.", "1", "1")
    /** A free legendary creature: a second one makes its controller keep one (CR 704.5j). */
    val sovereign = card("Ember Sovereign", "Legendary Creature — Elemental Noble", "{0}", power = "1", toughness = "1")
    /** A free creature that names a nonland card as it enters (STK-041, CR 201.4). */
    val muzzle = card("Ember Muzzle", "Artifact Creature — Construct", "{0}",
        "As this creature enters, choose a nonland card name.\nActivated abilities of sources with the chosen name can't be activated.", "1", "1")
    /** A free enchantment doubling its controller's damage (a replacement effect, CR 614.1a). */
    val amplifier = card("Ember Amplifier", "Enchantment", "{0}",
        "If a source you control would deal damage to a permanent or player, it deals double that damage instead.")
    /** A free enchantment preventing its controller's damage to an opponent, who mills that many cards instead (a prevention
     * effect with an additional effect, CR 615.5). */
    val mindtrap = card("Ember Mindtrap", "Enchantment", "{0}",
        "If a source you control would deal damage to an opponent, prevent that damage and each opponent mills that many cards.")
    /** A free sorcery whose resolving shows its caster the target player's hidden hand (TRN-067). */
    val glance = card("Ember Glance", "Sorcery", "{0}", "Look at target player's hand.")
    /** ZON-144 (problem report PPNPF6, Frost Augur's wording): a look at the caster's own top card that asks about it only when it's a creature card. */
    val augur = card("Ember Augur", "Sorcery", "{0}",
        "Look at the top card of your library. If it's a creature card, you may reveal it and put it into your hand.")
    /** STK-286 (problem report 39RUB9, Agonizing Remorse's wording): a choice from a revealed hand or a graveyard. */
    val remorse = card("Ember Remorse", "Sorcery", "{0}", "Target opponent reveals their hand. You choose a nonland card from it or a card " +
        "from their graveyard. Exile that card. You lose 1 life.")
    /** Fills the opponent's graveyard before an Ember Remorse. */
    val erosion = card("Ember Erosion", "Sorcery", "{0}", "Each opponent mills three cards.")
    /** Fault report N9V6GN: a spell whose own trigger goes on the Stack above it (CR 702.40a). */
    val tempest = card("Ember Tempest", "Sorcery", "{0}",
        "You gain 1 life.\nStorm (When you cast this spell, copy it for each spell cast before it this turn.)")
    /** A free sorcery revealing the target player's hand (LOB-135: held back unless "Allow assumes that reveal hands"). */
    val exposure = card("Ember Exposure", "Sorcery", "{0}", "Target player reveals their hand.")
    /** A free sorcery whose caster chooses a card from the other player's revealed hand for them to discard (STK-030, ZON-001, ZON-127). */
    val extraction = card("Ember Extraction", "Sorcery", "{0}",
        "Target opponent reveals their hand. You choose a nonland card from it. That player discards that card.")
    /** Prod 2026-12-24 (Tidehollow Sculler's wording, free): its enter trigger has the target opponent reveal their hand, resolved on that
     * player's device, and its controller choose a nonland card from it to exile. */
    val sexton = card("Hollow Sexton", "Artifact Creature — Zombie", "{0}",
        "When this creature enters, target opponent reveals their hand and you choose a nonland card from it. Exile that card.\n" +
            "When this creature leaves the battlefield, return the exiled card to its owner's hand.", "2", "2")
    /** Prod 2026-12-24 (March of Otherworldly Light's wording): an X spell whose own cost may exile cards from the hand to cost less. */
    val procession = card("Procession of Ashen Dawn", "Instant", "{X}{W}",
        "As an additional cost to cast this spell, you may exile any number of white cards from your hand. This spell costs {2} less to cast for each card exiled this way.\n" +
            "Exile target artifact, creature, or enchantment with mana value X or less.")
    /** STK-241..STK-244 (prod report 5HZ5J7, Dread Fugue's wording, free): the caster chooses a nonland card with mana value 2 or less
     * from the target opponent's revealed hand, which they discard. */
    val inquisition = card("Ember Inquisition", "Sorcery", "{0}",
        "Target opponent reveals their hand. You choose a nonland card from it with mana value 2 or less. That player discards that card.")
    /** HIS-233 (problem report E9UCDK): a free sorcery exiling the top card of every library with no choice among them, one panel per
     * library in one event. */
    val riftGamble = card("Rift Gamble", "Sorcery", "{0}", "Each player exiles the top card of their library. Until end of turn, you may " +
        "play the card you own exiled this way and each other card exiled this way with lesser mana value than it without paying their mana costs.")
    /** A free sorcery revealing the target player's top two library cards (LOB-135: let through by default). */
    val augury = card("Ember Augury", "Sorcery", "{0}", "Target player reveals the top two cards of their library.")
    /** A free sorcery whose damage counts the target player's hand (HIS-116: it stands through a mulligan only while the
     * count does). */
    val echo = card("Ember Echo", "Sorcery", "{0}", "Ember Echo deals damage to target player equal to the number of cards in that player's hand.")
    /** A creature that may begin the game on the battlefield (CR 103.6a: an opening-hand action, HIS-115). */
    val vanguard = card("Ember Vanguard", "Creature — Human Soldier", "{3}{R}",
        "If this card is in your opening hand, you may begin the game with it on the battlefield.", "3", "3")
    /** A free enchantment whose trigger its controller gets on the other player's cheap spell (their spell puts it on top). */
    val warden = card("Ember Warden", "Enchantment", "{0}", "Whenever an opponent casts a spell with mana value 2 or less, you gain 2 life.")
    /** A free sorcery that reveals its caster's top card and puts it into their hand (HIS-110: the other player's reveal
     * panel). */
    val insight = card("Ember Insight", "Sorcery", "{0}", "Reveal the top card of your library and put that card into your hand.")
    /** A free sorcery with a reveal until a land (HIS-110: House Cartographer's wording). */
    val scouting = card("Ember Scouting", "Sorcery", "{0}", "Reveal cards from the top of your library until you reveal a land card. Put that card into your hand and the rest on the bottom of your library in a random order.")
    /** A free sorcery whose resolution stops on the top two library cards: which one is manifested (report DH3QX6). */
    val dread = card("Ember Dread", "Sorcery", "{0}", "Manifest dread.")
    /** TBL-231: a free sorcery that manifests the top card of its caster's library (nothing to choose). */
    val summons = card("Ember Summons", "Sorcery", "{0}", "Manifest the top card of your library.")
    /** ZON-145: gives that creature to the other player, and looks at it (Smoke Teller's wording). */
    val handover = card("Ember Handover", "Sorcery", "{0}", "Target opponent gains control of target creature you control.")
    val peek = card("Ash Peek", "Sorcery", "{0}", "Look at target face-down creature.")
    /** TBL-255: its controller may look at the other player's face-down creatures (Lens of Clarity's wording). */
    val lens = card("Ember Lens", "Artifact", "{0}",
        "You may look at the top card of your library and at face-down creatures you don't control any time.")
    /** TBL-231: a free sorcery putting a +1/+1 counter on a creature. */
    val boon = card("Ember Boon", "Sorcery", "{0}", "Put a +1/+1 counter on target creature.")
    /** A free creature with haste: it attacks the turn it is cast. */
    val dasher = card("Ember Dasher", "Creature — Elemental", "{0}", "Haste", "1", "1")
    /** Problem report R37TFU: a free hasty first striker asking nothing: its attack beside a creature without first strike makes two
     * combat damage steps in one event (CR 510.4), each with its combat hold (HIS-113). */
    val fencer = card("Ember Fencer", "Creature — Human Warrior", "{0}", "Haste\nFirst strike", "1", "1")
    /** A free creature with haste whose attack trigger targets (owner playtest 2026-11-21: its target picked on its combat copy). */
    val raider = card("Ember Raider", "Creature — Elemental", "{0}", "Haste\nWhenever this creature attacks, it deals 1 damage to any target.", "1", "3")
    /** An instant with kicker, so its cast panel opens on its way before its target (ZON-113; owner playtest 2026-11-21). */
    val jab = card("Ember Jab", "Instant", "{R}", "Kicker {1}\nEmber Jab deals 1 damage to any target.")
    /** Problem report N6J6XR: a free creature copying its controller's instants and sorceries on a won coin flip, with new targets, a sorcery
     * whose targets are the cards of its caster's graveyard its X allows, and a second instant for it to target beside an Ember Jab. */
    val gambler = card("Ember Gambler", "Legendary Creature — Goblin Wizard", "{0}", "Whenever you cast an instant or sorcery spell, flip a coin. " +
        "If you lose the flip, return that spell to its owner's hand. If you win the flip, copy that spell, and you may choose new targets for the copy.", "2", "2")
    val finale = card("Ember Finale", "Sorcery", "{X}{R}", "You may cast up to one target instant card and/or up to one target sorcery card from your " +
        "graveyard each with mana value X or less without paying their mana costs. If a spell cast this way would be put into your graveyard, exile it " +
        "instead. If X is 10 or more, copy each of those spells twice. You may choose new targets for the copies.")
    val tonic = card("Ember Tonic", "Instant", "{R}", "You gain 3 life.")
    /** A free creature whose own trigger goes on the Stack when it dies (no target: nothing to choose). */
    val martyr = card("Ember Martyr", "Creature — Elemental", "{0}", "When this creature dies, you gain 2 life.", "1", "1")
    /** A free board wipe (HIS-112: several Ember Martyrs dying at once, their triggers shown one after another). */
    val reckoning = card("Ember Reckoning", "Sorcery", "{0}", "Destroy all creatures.")
    /** STK-289 (VCUBE chunk 09): a free instant that reads a graveyard's order. */
    val exhumation = card("Ember Exhumation", "Instant", "{0}", "Return the top creature card of your graveyard to the battlefield. That " +
        "creature gains haste until end of turn. Exile it at the beginning of the next end step.")
    /** STK-289 (owner, 2026-12-27): a free surveil, its Graveyard area ordered where a deck reads a graveyard's order; and a free spell whose cost
     * discards two cards. */
    val survey = card("Ember Survey", "Sorcery", "{0}", "Surveil 3.")
    val tithe = card("Ember Tithe", "Sorcery", "{0}", "As an additional cost to cast this spell, discard two cards.\nYou gain 3 life.")
    /** STK-292 (VCUBE chunk 10): a free search of one's library and graveyard for five cards, the rest exiled. */
    val winnowing = card("Ember Winnowing", "Sorcery", "{0}", "Search your library and graveyard for five cards and exile the rest. Put the " +
        "chosen cards on top of your library in any order. You lose half your life, rounded up.")
    /** TBL-254 (VCUBE chunk 10): a free creature whose chosen colour every card is in addition to its other colours. */
    val tinter = card("Ember Tinter", "Artifact Creature — Scarecrow", "{0}", "As this creature enters, choose a color.\nAll cards that aren't on " +
        "the battlefield, spells, and permanents are the chosen color in addition to their other colors.", "1", "3")
    /** STK-023 (problem report JHP5PK): a land whose one choice, a colour, is made as it is played. */
    val refuge = card("Ember Refuge", "Land", "", "This land enters tapped. As it enters, choose a color.\n{T}: Add one mana of the chosen color.")
    /** STK-023 (problem report JHP5PK): a spell of one mana with a mode to choose and no targets. */
    val respite = card("Ember Respite", "Sorcery", "{R}", "Choose one —\n• You gain 2 life.\n• Draw a card.")
    /** A free creature with a trigger of its own when another of its controller's creatures dies (with an Ember Martyr
     * dying: two different triggers, one of a source that has left the battlefield; problem report 3UE2NW). */
    val mourner = card("Ember Mourner", "Creature — Elemental", "{0}", "Whenever another creature you control dies, you gain 1 life.", "1", "1")
    /** A free artifact whose ability's cost sacrifices a creature (an Ember Martyr's trigger then goes on the Stack above
     * the ability: two of its controller's own items there). */
    val altar = card("Ember Altar", "Artifact", "{0}", "{T}, Sacrifice another creature: Each opponent loses 2 life and you gain 2 life.")
    /** A free creature whose death trigger targets a player when it or another creature dies (owner playtest 2026-11-11: the
     * trigger's target bar showed no sentence when the creature was sacrificed). */
    val vigil = card("Ember Vigil", "Creature — Vampire", "{0}", "Whenever this creature or another creature dies, target player loses 1 life and you gain 1 life.", "0", "1")
    /** Free Equipment whose equip cost sacrifices a creature (owner, 2026-11-11: which pick is which, the target or the sacrifice). */
    val hauberk = card("Ember Hauberk", "Artifact — Equipment", "{0}", "Equipped creature gets +4/+2.\nEquip—Sacrifice a creature.")
    /** Equipment granting a quoted ability (owner playtest 2026-11-29: a creature equipped with a card of this wording showed it
     * gains "Ability"; HIS-112: the other player didn't see how the Equip happened), with an equip of {1}. */
    val mourningEdge = card("Mourning Edge", "Artifact — Equipment", "{0}", "Equipped creature has \"If a creature dying causes a " +
        "triggered ability of this creature or an emblem you own to trigger, that ability triggers an additional time.\"\nEquip {1}")
    /** A free gift sorcery with two targets in one sentence (owner, prod 0.2.0: picking its targets highlighted no phrase, STK-047, STK-142). */
    val quarrel = card("Ember Quarrel", "Sorcery", "{0}", "Gift a tapped Fish (You may promise an opponent a gift as you cast this spell. " +
        "If you do, they create a tapped 1/1 blue Fish creature token before its other effects.)\nChoose target creature you control and " +
        "target creature you don't control. Put a +1/+1 counter on the creature you control if the gift was promised. Then those " +
        "creatures fight each other.")
    /** A free enchantment whose trigger begins its controller's upkeep (no input before it in the step). */
    val chime = card("Ember Chime", "Enchantment", "{0}", "At the beginning of your upkeep, you gain 1 life.")
    /** Owner playtest 2026-11-15 ("you may pay" asked before its trigger reached the Stack): its trigger goes on the Stack in its
     * controller's upkeep, which the other player's End turn may reach, and asks them to pay as it resolves. */
    val bell = card("Ember Toll Bell", "Enchantment", "{0}", "At the beginning of your upkeep, you may pay {1}. If you do, draw a card.")
    /** Owner report 2026-12-05 (Mana Crypt's wording): a free artifact whose upkeep trigger flips a coin, a random result
     * either player may assume past (TRN-067). */
    val reliquary = card("Ember Reliquary", "Artifact", "{0}",
        "At the beginning of your upkeep, flip a coin. If you lose the flip, this artifact deals 3 damage to you.\n{T}: Add {C}{C}.")
    /** CMB-044, CMB-074: a free enchantment whose cost to attack its controller has an X the board defines (their enchantments). */
    val bulwark = card("Ember Bulwark", "Enchantment", "{0}",
        "Creatures can't attack you unless their controller pays {X} for each creature they control that's attacking you, where X is the number of enchantments you control.")
    /** CMB-098 (CR 508.1g, 701.43d): a free 3/3 with haste and an optional cost to attack, chosen in the costs panel. */
    val charger = card("Ember Charger", "Creature — Elemental Warrior", "{0}",
        "Haste\nYou may exert this creature as it attacks. When you do, it gets +1/+1 until end of turn.", "3", "3")
    /** CMB-098 (CR 509.1d): a free 2/3 with haste whose attack makes each blocker cost {1}, paid in the costs panel. */
    val tollward = card("Ember Tollward", "Creature — Elemental Angel", "{0}",
        "Haste\nAs long as this creature is attacking, creatures can't block unless their controller pays {1} for each of those creatures.", "2", "3")
    /** CMB-108 (CR 509.1a): a free sorcery whose caster chooses the other player's blocks this turn, each creature if able. */
    val drill = card("Ember Drill", "Sorcery", "{0}",
        "Creatures your opponents control block this turn if able, and you choose how those creatures block.")
    /** TRN-172 (CR 724.1): a free sorcery whose caster controls the other player during their next turn. */
    val sway = card("Ember Sway", "Sorcery", "{0}", "You control target opponent during their next turn.")
    /** A free Aura (D1: an enchanted creature beside an identical one, told apart on the table). */
    val mantle = card("Ember Mantle", "Enchantment — Aura", "{0}", "Enchant creature\nEnchanted creature gets +1/+1.")
    /** A free edict (D1: the other player picks their creature to sacrifice on the table). */
    val edict = card("Ember Edict", "Sorcery", "{0}", "Each opponent sacrifices a creature of their choice.")
    /** STK-230 (problem report PKSNR3, Debt to the Kami's wording): a free modal instant whose chosen mode makes the target
     * opponent choose what to exile. */
    val grudge = card("Ember Grudge", "Instant", "{0}", "Choose one —\n• Target opponent exiles a creature they control.\n" +
        "• Target opponent exiles an enchantment they control.")
    /** A free instant with two targets (TBL-130, TBL-166: targets picked from one battlefield group). */
    /** A free sorcery that ends a game by the rules (TRN-065: the other player's life reaches 0). */
    val ruin = card("Ember Ruin", "Sorcery", "{0}", "Each opponent loses 20 life.")
    val snare = card("Frost Snare", "Instant", "{0}", "Tap up to two target creatures.")
    /** A free wish (LOB-141): its caster may put a card they own from outside the game (their Side and Maybe) into their hand. */
    val wish = card("Ember Wish", "Instant", "{0}", "You may put a card you own from outside the game into your hand.")

    /** A free sorcery letting its caster play one card from outside the game this turn (CR 400.11a, STK-298). */
    val rift = card("Ember Rift", "Sorcery", "{0}", "You may play a card you own from outside the game this turn.")
    /** A free spell with a picture of its own (an invented art id), for outside the game. */
    val comet = card("Ember Comet", "Sorcery", "{0}", "Draw a card.", scryfallId = UUID.nameUUIDFromBytes("e2e/art/Ember Comet".encodeToByteArray()).toString())

    /** Learn (CR 701.48a, LOB-141), for free. */
    val learner = card("Ember Study", "Sorcery", "{0}", LEARN)
    /** Lessons, what learn takes from outside the game. */
    val primer = card("Ember Primer", "Sorcery — Lesson", "{R}", "Draw a card.")
    val treatise = card("Ember Treatise", "Sorcery — Lesson", "{1}{R}", "Draw two cards.")
    /** A free Lesson that learns: a pod of only this card has a Lesson in every hand and outside the game (LOB-141). */
    val lecture = card("Ember Lecture", "Sorcery — Lesson", "{0}", LEARN)

    /** Collects evidence as its trigger resolves (CR 701.59a). */
    val witness = card("Ember Witness", "Creature — Human Detective", "{0}", "When this creature enters, you may collect evidence 2. If you do, draw a card.", "1", "1")
    /** A free permanent, so what it mills is all that is in the graveyard. */
    val sifter = card("Ember Sifter", "Artifact", "{0}", "When this artifact enters, mill two cards.")

    /** STK-056 (owner, 2026-11-12: Recruiter of the Guard): a free creature whose trigger may search its controller's library
     * for a small creature, the search inside its sentence. */
    val recruiter = card("Ember Recruiter", "Creature — Human Soldier", "{0}",
        "When this creature enters, you may search your library for a creature card with toughness 2 or less, reveal it, put it into your hand, then shuffle.",
        "1", "1")

    /** STK-190, STK-242 (owner, 2026-12-24): a free sorcery searching the other player's library (CR 701.23a), worded as real such cards. */
    val raid = card("Zinc Raid", "Sorcery", "{0}", "Search target opponent's library for a creature card and put that card onto the battlefield " +
        "under your control. Then that player shuffles.")

    /** A free source of two colours (STK-024, STK-161: its ways to pay). */
    val fork = card("Ember Fork", "Artifact", "{0}", "{T}: Add {R} or {U}.")
    /** STK-160: a free source whose own {R} life may pay (CR 107.4f). */
    val orchid = card("Ember Orchid", "Artifact", "{0}", "{R/P}, {T}: Add {G}{G}.")
    val orchidVow = card("Orchid Vow", "Sorcery", "{G}{G}", "Draw a card.")
    /** STK-024, STK-162 (owner, 2026-11-14): a free creature whose mana ability taps other creatures (worded as a real such card). */
    val elders = card("Hearth Elders", "Creature — Human Citizen", "{0}", "Tap two untapped creatures you control: Add one mana of any color.", "1", "1")
    /** A free Vehicle with crew 2 (CR 702.122a). */
    val cart = card("Ember Cart", "Artifact — Vehicle", "{0}", "Crew 2", "3", "3")
    /** CMB-050, CMB-089: a free creature with lifelink and haste: it attacks the turn it is cast, its controller gaining the damage. */
    val leech = card("Ember Leech", "Creature — Elemental Leech", "{0}", "Lifelink\nHaste", "2", "2")
    /** TBL-124, TBL-157 (owner, 2026-11-12): a dual land with only reminder text: its two mana abilities come from its land types (CR 305.6). */
    val ridge = card("Ember Ridge", "Land — Mountain Forest", rulesText = "({T}: Add {R} or {G}.)")
    /** TBL-134 (owner, 2026-12-01): a free sorcery whose requirement names its caster ("Attacks a player other than Alice if able"). */
    val warcry = card("Ember Warcry", "Sorcery", "{0}",
        "Until your next turn, creatures your opponents control attack each combat if able and attack a player other than you if able.")
    /** TBL-104, TBL-183 (owner, 2026-11-12: Scheming Fence): a free creature that has the activated abilities of a permanent chosen as it
     * enters. */
    val schemer = card("Scheming Warden", "Creature — Human Rogue", "{0}", "As this creature enters, you may choose a nonland permanent.\n" +
        "Activated abilities of the chosen permanent can't be activated.\n" +
        "This creature has all activated abilities of the chosen permanent except for loyalty abilities. You may spend mana as though it were mana of any color to activate those abilities.",
        "1", "1")
    /** TBL-021, TBL-135: a free planeswalker, its loyalty the number in its corner. */
    val sage = card("Ember Sage", "Legendary Planeswalker — Chandra", "{0}", "[+1]: You gain 1 life.", loyalty = "3")
    /** TBL-123 (prod faults BQHYNK, YNLNTX): a free planeswalker with 2 loyalty and a [−3] it can't pay yet (CR 606.6). */
    val professor = card("Ember Professor", "Legendary Planeswalker — Chandra", "{0}", "[+1]: You gain 1 life.\n[−3]: Destroy target creature.",
        loyalty = "2")
    /** TBL-234, TBL-237: free Lizards and Goblins and a lord of each, whose subtype shows as a tag while a card you can see refers to it. */
    val basker = card("Sunbaked Basker", "Creature — Lizard", "{0}", power = "1", toughness = "1")
    val scaleChief = card("Dunescale Chief", "Creature — Lizard Warrior", "{0}", "Other Lizards you control get +1/+1.", "2", "2")
    val cinderGoblin = card("Cinder Goblin", "Creature — Goblin", "{0}", power = "1", toughness = "1")
    val warcaller = card("Goblin Warcaller", "Creature — Goblin", "{0}", "Other Goblins you control get +1/+1.", "2", "2")

    /** HIS-114: a free permanent that puts itself into its graveyard, and free spells moving a card out of it: to the hand
     * (a hidden zone) and to the battlefield. */
    val trinket = card("Ember Trinket", "Artifact", "{0}", "Sacrifice this artifact: Draw a card.")
    val recall = card("Ember Recall", "Sorcery", "{0}", "Return target card from your graveyard to your hand.")
    val revival = card("Ember Revival", "Sorcery", "{0}", "Return target artifact card from your graveyard to the battlefield.")
    /** SYS-206: a free sorcery whose "unless" asks each opponent a question their hand decides (one answer with only lands: no). */
    val prod = card("Ember Prod", "Sorcery", "{0}", "Each opponent discards two cards unless they discard a nonland card.")
    /** Problem report DH9MW5 (CR 118.12a): a free instant that draws three, then asks "discard two cards unless you discard an artifact
     * card": its caster picks the cards either way. */
    val reverie = card("Cog Reverie", "Instant", "{0}", "Draw three cards. Then discard two cards unless you discard an artifact card.")
    /** STK-214: a free artifact whose mana ability's cost exiles a card of its controller's choosing from their graveyard. */
    val urn = card("Ash Urn", "Artifact", "{0}", "{T}, Exile a card from your graveyard: Add one mana of any color.")
    /** HIS-233: a free sorcery exiling the top two cards of its controller's library face up (shown as a reveal). */
    val delve = card("Ember Delve", "Sorcery", "{0}", "Exile the top two cards of your library. Until the end of your next turn, you may play those cards.")
    /** Problem report SQNUTD (Avatar's Wrath's wording): a free sorcery after which the other player still casts from their hand. */
    val wardcall = card("Ember Wardcall", "Sorcery", "{0}",
        "Until your next turn, your opponents can't cast spells from anywhere other than their hands.")
    /** ZON-079, ZON-105: a free sorcery with flashback {R}: from the graveyard it is cast from its owner's hand row. */
    val flare = card("Ember Flare", "Sorcery", "{0}",
        "You gain 2 life.\nFlashback {R} (You may cast this card from your graveyard for its flashback cost. Then exile it.)")
    /** ZON-079, ZON-105: a free creature that sacrifices itself, with unearth {R}: from the graveyard it is unearthed from its owner's
     * hand row. */
    val ghoul = card("Ember Ghoul", "Creature — Zombie", "{0}", "Sacrifice this creature: You gain 1 life.\n" +
        "Unearth {R} ({R}: Return this card from your graveyard to the battlefield. It gains haste. Exile it at the beginning of the next end step or if it would leave the battlefield. Unearth only as a sorcery.)",
        "2", "2")
    /** ZON-079, ZON-105: a free sorcery with flashback {R}{R} and "{R}: Return this card from your graveyard to your hand.": with one
     * Mountain only its ability can be used from the graveyard. */
    val reprise = card("Ember Reprise", "Sorcery", "{0}",
        "You gain 2 life.\nFlashback {R}{R}\n{R}: Return this card from your graveyard to your hand.")

    /** ZON-105, ZON-108 (owner playtest 2026-11-19, N9): an adventurer card whose free Adventure exiles it, from where its creature is
     * cast (CR 716.3d) through its owner's hand row. */
    val roamer = TestCard("Ember Roamer // Roaming Errand", listOf(
        TestFace("Ember Roamer", "Creature — Elemental Scout", "{R}", power = "2", toughness = "1"),
        TestFace("Roaming Errand", "Sorcery — Adventure", "{0}", "You gain 2 life.")),
        layout = "adventure")

    /** STK-030 (problem report MDLPM7, Bre of Clan Stoutarm's wording): a free sorcery whose "you may cast that card" concerns
     * the card it exiled. */
    val unearthing = card("Ember Unearthing", "Sorcery", "{0}",
        "Exile cards from the top of your library until you exile a nonland card. You may cast that card without paying its mana cost.")

    /** STK-212, HIS-231 (problem report MDLPM7, Kirol, Attentive First-Year's wording): a free artifact copying a trigger of yours. */
    val kindler = card("Ember Kindler", "Artifact", "{0}",
        "{0}: Copy target triggered ability you control. You may choose new targets for the copy.")

    /** STK-212, STK-030 (problem report MDLPM7, Bre of Clan Stoutarm's wording): a free creature whose enters trigger exiles cards until a
     * nonland card and offers to cast it, drawn with a picture of its own. */
    val forager = card("Ember Forager", "Creature — Elemental", "{0}",
        "When this creature enters, exile cards from the top of your library until you exile a nonland card. You may cast that card " +
            "without paying its mana cost.", "1", "1", scryfallId = UUID.nameUUIDFromBytes("e2e/art/Ember Forager".encodeToByteArray()).toString())

    /** STK-121, HIS-231 (problem report MDLPM7): a free enchantment copying every artifact spell its controller casts. */
    val echoer = card("Ember Echoer", "Enchantment", "{0}",
        "Whenever you cast an artifact spell, copy that spell. (A copy of a permanent spell becomes a token.)")

    /** STK-121: a free artifact with a picture of its own, for its spell's copy. */
    val bauble = card("Ember Bauble", "Artifact", "{0}", "{1}, {T}: You gain 1 life.",
        scryfallId = UUID.nameUUIDFromBytes("e2e/art/Ember Bauble".encodeToByteArray()).toString())

    /** CMB-046 (fault report GL2H6A): a free sorcery making a Jace planeswalker token with 1 loyalty (CR 701.71a). */
    val lesson = card("Ember Lesson", "Sorcery", "{0}", "Empower Jace 1. (Put a loyalty counter on a Jace token you control. If you " +
        "don't control one, first create a blue Jace planeswalker token with \"[−1]: Surveil 1\" and \"[−3]: Draw a card.\")")

    /** SYS-207 (owner playtest 2026-11-19, N24): a free creature with a free prepare spell (CR 723), which it prepares itself for {0}. */
    val adept = TestCard("Ember Adept // Ember Mending", listOf(
        TestFace("Ember Adept", "Creature — Elemental Wizard", "{0}", "{0}: This creature becomes prepared.", "1", "1"),
        TestFace("Ember Mending", "Sorcery", "{0}", "You gain 2 life.")),
        layout = "prepare")

    /** A modal double-faced card, an instant with a land for a back (STK-041). */
    val pathCrag = TestCard("Ember Path // Ember Crag", listOf(
        TestFace("Ember Path", "Instant", "{1}{R}", "Draw a card."),
        TestFace("Ember Crag", "Land", rulesText = "{T}: Add {R}.")), layout = "modal_dfc")

    /** A split card ({2}{G} // {1}{R}{R}): the catalog keeps it as one face holding both halves (PhysicalCardFaces). */
    val trailBlaze = TestCard("Trail // Blaze", listOf(
        TestFace("Trail", "Instant", "{2}{G}", "Draw a card."),
        TestFace("Blaze", "Instant", "{1}{R}{R}", "Blaze deals 3 damage to any target.")), layout = "split")

    /** A Room (CR 709.5): a door cast for {R}, the other unlocked for nothing (prod faults 9SF97R, P86WUK: the unlock read "Special action"). */
    val foyer = TestCard("Ember Foyer // Ember Vault", listOf(
        TestFace("Ember Foyer", "Enchantment — Room", "{R}", "When you unlock this door, you gain 1 life."),
        TestFace("Ember Vault", "Enchantment — Room", "{0}", "When you unlock this door, you gain 2 life.")), layout = "split")

    /** SYS-086 (owner fault 2PTQG5): a free sorcery making three tokens the rules define (CR 111.10a, b, f). */
    val pantry = card("Ember Pantry", "Sorcery", "{0}", "Create a Food token, a Treasure token, and a Clue token.")

    /** Owner gallery review, 2026-11-06: rules text Automatum can't do (UnsupportedPodSourceTest). */
    val relic = card("Odd Relic", "Artifact", "{1}", "Whenever the moon is full, this artifact hums a slow tune.")

    /** LOB-117: a free sorcery that ventures into the dungeon, and the dungeons the server brings with its player's Ready
     * (CR 309.2): a plain one and an Undercity (CR 701.49d), token records as the catalog keeps dungeons. */
    val torchMap = card("Dungeon Torch Map", "Sorcery", "{0}", "Venture into the dungeon.")
    val crypt = TestCard("Dungeon Test Crypt", listOf(TestFace("Dungeon Test Crypt", "Dungeon", rulesText = """
        Crypt Door — You gain 1 life. (Leads to: Bone Hall, Dark Well)
        Bone Hall — Each opponent loses 1 life. (Leads to: Final Vault)
        Dark Well — You gain 2 life. (Leads to: Final Vault)
        Final Vault — You gain 3 life.
    """.trimIndent())), layout = "token", token = true)
    val sunkenCity = TestCard("Dungeon Test Sunken City", listOf(TestFace("Dungeon Test Sunken City", "Dungeon — Undercity", rulesText = """
        You can't enter this dungeon unless you "venture into Undercity."
        Flooded Stair — You gain 4 life. (Leads to: Abyss Throne)
        Abyss Throne — You gain 5 life.
    """.trimIndent())), layout = "token", token = true)

    /** DRF-051: the card the server gives each player of a pod with Librarians (it looks it up by this name), a stand-in of
     * our own: its printed values only, no draft text. */
    val librarian = card("Cogwork Librarian", "Artifact Creature — Construct", "{4}", power = "3", toughness = "3")

    /** TBL-133, TBL-193, HIS-091, HIS-124: a free enchantment whose enters trigger makes three tokens and secretly chooses one of their creature
     * types, revealed by its sacrifice ability's cost (A Killer Among Us's wording). */
    val lineup = card("Ember Lineup", "Enchantment", "{0}",
        "When this enchantment enters, create a 1/1 white Human creature token, a 1/1 blue Merfolk creature token, and a 1/1 red Goblin " +
            "creature token. Then secretly choose Human, Merfolk, or Goblin.\nSacrifice this enchantment, Reveal the creature type you chose: " +
            "If target attacking creature token is the chosen type, put three +1/+1 counters on it and it gains deathtouch until end of turn.")

    /** Problem report WGEG3N: double strike while its controller has committed a crime this turn (haste added, to attack at once). */
    val vigilante = card("Harborgate Vigilante", "Creature — Human Mercenary", "{0}", "Haste\nThis creature has double strike as long as " +
        "you've committed a crime this turn. (Targeting opponents, anything they control, and/or cards in their graveyards is a crime.)", "2", "2")
    /** Problem report WGEG3N: a free creature whose ability destroys the crime's target. */
    val gnawer = card("Hungry Gnawer", "Creature — Varmint", "{0}", "Sacrifice this creature: Destroy target artifact or enchantment.", "1", "1")

    /** Problem report KZBKLR: looks at the top five as it enters, may put a Plains into its controller's hand and puts the rest on the
     * bottom in a random order. */
    val seeker = card("Trailhead Seeker", "Creature — Human Scout", "{0}", "When this creature enters, look at the top five cards of your " +
        "library. You may reveal a Mount creature card or a Plains card from among them and put it into your hand. Put the rest on the " +
        "bottom of your library in a random order.", "2", "1")

    /** STK-224, STK-225: a free sorcery revealing its caster's top four cards, a creature card among them to choose (Squad Rallier's look as
     * a reveal). */
    val unveiling = card("Ember Unveiling", "Sorcery", "{0}", "Reveal the top four cards of your library. You may put a creature card " +
        "from among them into your hand. Put the rest on the bottom of your library in a random order.")
    /** STK-224, STK-225: a free sorcery looking at its caster's top four cards, a creature card among them to reveal (Squad Rallier's look). */
    val glimpse = card("Ember Glimpse", "Sorcery", "{0}", "Look at the top four cards of your library. You may reveal a creature card " +
        "from among them and put it into your hand. Put the rest on the bottom of your library in a random order.")
    /** Problem report QJL33K: a free sorcery looking at its caster's top four cards, a land card among them to reveal and put
     * into their hand (Commune with Spirits' look). */
    val communion = card("Ember Communion", "Sorcery", "{0}", "Look at the top four cards of your library. You may reveal a land card " +
        "from among them and put it into your hand. Put the rest on the bottom of your library in a random order.")
    /** STK-225, HIS-233: a free sorcery exiling its caster's top three cards face up, one of them to choose (Light Up the Stage's kin). */
    val excavation = card("Ember Excavation", "Sorcery", "{0}", "Exile the top three cards of your library. Choose one of them. You may " +
        "play that card this turn.")

    /** HIS-282 (problem report SG6MC4): a free creature that explores as it enters: a nonland top card revealed before "Put it into your
     * graveyard?". */
    val scout = card("Ember Scout", "Creature — Merfolk Scout", "{0}", "When this creature enters, it explores. (Reveal the top card of your " +
        "library. Put that card into your hand if it's a land. Otherwise, put a +1/+1 counter on this creature, then put the card back or put " +
        "it into your graveyard.)", "1", "1")

    /** STK-229: a free sorcery separating its caster's top three cards into a face-down and a face-up pile, an opponent choosing the pile
     * that goes to the caster's hand (Curator of Destinies' wording as a sorcery). */
    val destiny = card("Ember Destiny", "Sorcery", "{0}", "Look at the top three cards of your library and separate them into a face-down " +
        "pile and a face-up pile. An opponent chooses one of the piles. Put that pile into your hand and the other into your graveyard.")

    /** Problem report PTJWHZ: a free Valiant creature (Veteran Guardmouse's wording, its effect a scry): its trigger's choice is
     * about the spell or ability that targeted it. */
    val squire = card("Ember Squire", "Creature — Mouse Soldier", "{0}",
        "Valiant — Whenever this creature becomes the target of a spell or ability you control for the first time each turn, scry 1.",
        "1", "1")
    /** Problem report PTJWHZ: a free creature whose enters trigger targets a creature of yours. */
    val cheerer = card("Ember Cheerer", "Creature — Mouse", "{0}",
        "When this creature enters, target creature you control gets +1/+1 until end of turn.", "1", "1")

    /** STK-130 (playtest 2026-12-04: chapter III read "ill"): a free Saga whose chapter I makes each opponent lose 1 life. */
    val chronicle = card("Ember Chronicle", "Enchantment — Saga", "{0}", "(As this Saga enters and after your draw step, add a lore " +
        "counter. Sacrifice after III.)\nI — Each opponent loses 1 life.\nII — You gain 2 life.\nIII — Each opponent loses 2 life.")

    /** Problem report ZR9X6H: a free sorcery making a token copy of a permanent: a copy of a Saga enters with its lore counter (CR 715.3a,
     * 111.6). */
    val reflection = card("Ember Reflection", "Sorcery", "{0}", "Create a token that's a copy of target permanent.")

    /** CMB-046 (fault reports 2LK8Q4, 47JVMQ): a free Siege with 1 defense (the Siege reminder as printed), cast transformed when
     * it's defeated (CR 310.12b). */
    val siege = TestCard("Siege of Emberfall // Emberfall Warden", listOf(
        TestFace("Siege of Emberfall", "Battle — Siege", "{0}", "(As a Siege enters, choose an opponent to protect it. You and others " +
            "can attack it. When it's defeated, exile it, then cast it transformed.)", defense = "1"),
        TestFace("Emberfall Warden", "Creature — Elemental", rulesText = "", power = "2", toughness = "2")), layout = "transform")

    /** SYS-072, LOB-283 (problem reports U93P7L, YVXYVD): a free sorcery that incubates (CR 701.53), and the double-faced Incubator
     * token record it is drawn with (rules-defined names, CR 111.10; a picture id of our own, the same for both sides). */
    val incubation = card("Ember Incubation", "Sorcery", "{0}", "Incubate 2. (Create an Incubator token with two +1/+1 counters on it and " +
        "\"{2}: Transform this artifact.\" It transforms into a 0/0 Phyrexian artifact creature.)")
    val incubator = TestCard("Incubator // Phyrexian", listOf(
        TestFace("Incubator", "Token Artifact — Incubator", rulesText = "{2}: Transform this token."),
        TestFace("Phyrexian", "Token Artifact Creature — Phyrexian", power = "0", toughness = "0")),
        layout = "double_faced_token", token = true, scryfallId = UUID.nameUUIDFromBytes("e2e/art/Incubator".encodeToByteArray()).toString())

    /** Problem reports GNSKNT, 8BQ8T5: a sorcery with foretell (CR 702.143a), foretold for {2} and cast from exile for its foretell cost. */
    val forewarning = card("Ember Forewarning", "Sorcery", "{3}{R}", "You gain 3 life.\nForetell {2} (During your turn, you may pay {2} and exile " +
        "this card from your hand face down. Cast it on a later turn for its foretell cost.)")

    /** SYS-072 (problem reports YGBZ39, X9232L, Z88YNY, G7ME9B): a free sorcery making a Young Hero Role (CR 111.10r), and the token record
     * of two Roles it is drawn with, as Role tokens are printed (one picture, a Role at each end, the second upside down: MTGJSON's "flip"
     * layout), the Young Hero its second half only (rules-defined names, CR 111.10j, 111.10r; a picture id of our own). */
    val heroics = card("Ember Heroics", "Sorcery", "{0}", "Create a Young Hero Role token attached to target creature you control. (If you " +
        "control another Role on it, put that one into the graveyard. Enchanted creature has \"Whenever this creature attacks, if its " +
        "toughness is 3 or less, put a +1/+1 counter on it.\")")
    val roles = TestCard("Cursed // Young Hero", listOf(
        TestFace("Cursed", "Token Enchantment — Aura Role", rulesText = "Enchant creature\nEnchanted creature has base power and toughness 1/1."),
        TestFace("Young Hero", "Token Enchantment — Aura Role", rulesText = "Enchant creature\nEnchanted creature has \"Whenever this " +
            "creature attacks, if its toughness is 3 or less, put a +1/+1 counter on it.\"")),
        layout = "flip", token = true, scryfallId = UUID.nameUUIDFromBytes("e2e/art/Roles".encodeToByteArray()).toString())

    /** SYS-072 (problem reports U93P7L, YVXYVD): a free artifact making {C}{C}, to transform an Incubator at once. */
    val strongbox = card("Ember Strongbox", "Artifact", "{0}", "{T}: Add {C}{C}.")

    /** CMB-102 (problem report EZZ6PF): a free hasty first striker whose combat damage to a player offers a draw. */
    val duelist = card("Ember Duelist", "Creature — Human Warrior", "{0}",
        "Haste\nFirst strike\nWhenever this creature deals combat damage to a player, you may draw a card.", "1", "1")
    /** STK-040 (CR 700.2d, 608.2c): a free sorcery whose two modes' order matters: the life mode counts the hand before the draw. */
    val twinning = card("Ember Twinning", "Sorcery", "{0}", "Choose two —\n• You gain life equal to the number of cards in your hand.\n" +
        "• Draw two cards.")

    /** STK-142 (problem report 883YZA, Prismari Command's wording): a free instant whose third mode comes late in its text. */
    val directive = card("Cinder Directive", "Instant", "{0}", "Choose two —\n• Cinder Directive deals 2 damage to any target.\n" +
        "• Target player draws two cards, then discards two cards.\n• Target player creates a Treasure token.\n• Destroy target artifact.")
    /** HIS-248, HIS-254 (fault reports XHRUM5, 2CYVZ5; Mana Drain's delayed trigger): a free sorcery whose ability adds {C}{C} in the
     * next main phase, after the spell has left. */
    val prelude = card("Ember Prelude", "Sorcery", "{0}", "You gain 1 life. Add {C}{C} at the beginning of your next main phase this turn.")

    /** TBL-123 (problem report S9FE4U, Reckoner Bankbuster): a free artifact whose draw ability removes a charge counter it never gets. */
    val coffer = card("Ember Coffer", "Artifact", "{0}", "{T}: You gain 1 life.\n{2}, {T}, Remove a charge counter from this artifact: Draw a card.")

    /** CR 115.3 (worded like Cybernetica Datasmith): a free artifact whose ability targets a player, then another target player. */
    val datalink = card("Ember Datalink", "Artifact", "{0}", "{T}: Target player draws a card. Another target player creates a 4/4 " +
        "colorless Robot artifact creature token with \"This token can't block.\"")

    /** Autoplay (owner 2026-12-06): a free enchantment whose "you may" its owner answers in the other player's turn. */
    val watcher = card("Ember Watcher", "Enchantment", "{0}", "Whenever an opponent casts a spell, you may gain 1 life.")
    /** Problem report YHQ8WZ: a free enchantment with triggers on the other player's cast, their order asked in that player's event (in
     * Quick too: which card that player draws and which they mill depends on it, STK-185). */
    val sentinel = card("Ember Sentinel", "Enchantment", "{0}", "Whenever an opponent casts a spell, you gain 1 life.\n" +
        "Whenever an opponent casts a spell, each opponent draws a card.\nWhenever an opponent casts a spell, each opponent mills a card.")
    /** Problem report 6NTXY5: a free enchantment with landfall triggers, their order asked in its player's own land play's event (in
     * Quick too: which card that player draws and which they mill depends on it, STK-185). */
    val waymark = card("Ember Waymark", "Enchantment", "{0}", "Landfall — Whenever a land you control enters, you gain 1 life.\n" +
        "Whenever a land you control enters, draw a card.\nWhenever a land you control enters, mill a card.")
    /** Autoplay: a free creature with two different enter triggers to order (in Quick too: which card is drawn and which milled depends
     * on it, STK-185). */
    val twinkin = card("Ember Twinkin", "Creature — Elemental", "{0}", "When this creature enters, draw a card.\nWhen this creature enters, mill a card.", "1", "1")
    /** Autoplay: a free creature whose trigger joins another creature's enter triggers (a group's superset). */
    val greeter = card("Ember Greeter", "Creature — Elemental", "{0}", "Whenever another creature you control enters, you gain 1 life.", "1", "1")

    /** Every test card, by name (the catalog's collector numbers follow this order). */
    // Macros (owner, 2026-12-06): the loops of the owner's synergy cube, invented
    /** A persist creature: sacrificed it comes back with a -1/-1 counter (the persist loop's creature). */
    val revenant = card("Ember Revenant", "Creature — Spirit", "{0}",
        "Persist (When this creature dies, if it had no -1/-1 counters on it, return it to the battlefield under its owner's control with a -1/-1 counter on it.)",
        "2", "2")
    /** A free sacrifice outlet using the Stack. */
    val offerstone = card("Ember Offerstone", "Artifact", "{0}", "Sacrifice a creature: You gain 1 life.")
    /** Removes the persist creature's counter, for {1}. */
    val mender = card("Ember Mender", "Artifact", "{0}", "{1}: Remove a -1/-1 counter from target creature.")
    /** A land sacrificed and returned from the graveyard (the land loop's land). */
    val ruins = card("Ember Ruins", "Land", rulesText = "{T}: Add {R}.")
    /** The land loop's sacrifice outlet. */
    val pit = card("Ember Pit", "Artifact", "{0}", "Sacrifice a land: You gain 1 life.")
    /** Returns the land from the graveyard, for {1}. */
    val excavator = card("Ember Excavator", "Artifact", "{0}", "{1}: Return target land card from your graveyard to the battlefield.")
    /** An untapper on an artifact entering (a Blasting Station-like engine). */
    val station = card("Ember Station", "Artifact", "{0}",
        "{T}, Sacrifice an artifact: You gain 1 life.\nWhenever an artifact you control enters, you may untap this artifact.")
    /** Makes a Thopter whenever an artifact of yours goes to the graveyard. */
    val recycler = card("Ember Recycler", "Artifact", "{0}",
        "Whenever an artifact you control is put into a graveyard from the battlefield, create a 1/1 colorless Thopter artifact creature token with flying.")
    /** Returns an artifact card from the graveyard, for {1}. */
    val crane = card("Ember Crane", "Artifact", "{0}", "{1}: Return target artifact card from your graveyard to the battlefield.")
    /** An artifact with nothing to do, recycled through the graveyard. */
    val knickknack = card("Ember Knickknack", "Artifact", "{0}")
    /** The other player's "you may" whenever a creature enters (their autoplay inside the loop). */
    val onlooker = card("Ember Onlooker", "Enchantment", "{0}", "Whenever a creature enters, you may gain 1 life.")
    /** The other player's "you may" whenever a land enters. */
    val surveyor = card("Ember Surveyor", "Enchantment", "{0}", "Whenever a land enters, you may gain 1 life.")
    /** STK-183 (owner, 2026-12-23): a free enchantment whose one ability triggers once for each attacking creature, about that creature:
     * their order is asked (CR 603.3b), in Normal and Control. */
    val gale = card("Wearying Gale", "Enchantment", "{0}", "Whenever a creature attacks, it gets -1/-0 until end of turn.")
    /** STK-283 (owner, 2026-12-24): a free Vehicle whose crew cost a loyalty counter of a planeswalker (the Sage's) can pay instead. */
    val galley = card("Ember Galley", "Artifact — Vehicle", "{0}", "Crew 3 (Tap any number of creatures you control with total power 3 or more: This " +
        "Vehicle becomes an artifact creature until end of turn.)\nYou may remove a loyalty counter from a planeswalker you control rather than pay this " +
        "Vehicle's crew cost.", "4", "4")

    /** Problem report MAAHAX (Orcish Bowmasters' wording): a free creature that pings as it enters and on each card an opponent draws but the first
     * of each of their draw steps (CR 504.1). */
    val harrier = card("Ember Harrier", "Creature — Elemental Archer", "{0}", "When this creature enters and whenever an opponent draws a card except " +
        "the first one they draw in each of their draw steps, this creature deals 1 damage to any target.", "1", "1")

    /** TRN-170 (CR 702.139a): a companion whose condition a deck of Mountains and cheap cards meets, castable from hand for {1}{R}. */
    val stowaway = card("Ember Stowaway", "Legendary Creature — Cat Nightmare", "{1}{R}",
        "Companion — Each permanent card in your starting deck has mana value 2 or less. (If this card is your chosen companion, you may put it into " +
            "your hand from outside the game for {3} as a sorcery.)\nHaste", "3", "2")

    /** TBL-257, ZON-108 (CR 118.9b): a free creature that lets its player pay {0} for the first equip each turn, a free Equipment with "Equip {2}", and a
     * free enchantment that lets its player cycle for {0}. */
    val forgehand = card("Ember Forgehand", "Creature — Elemental Artificer", "{0}",
        "You may pay {0} rather than pay the equip cost of the first equip ability you activate each turn.", "2", "2")
    val sabre = card("Ember Sabre", "Artifact — Equipment", "{0}", "Equipped creature gets +1/+0.\nEquip {2}")
    val vantage = card("Ember Vantage", "Enchantment", "{0}", "You may pay {0} rather than pay cycling costs.")

    /** TBL-252 (CR 116.2a): a free creature that lets its player play lands from their graveyard, one that keeps those cards from entering, and a land that
     * sacrifices itself and has a use in the graveyard. */
    val digger = card("Ash Digger", "Creature — Badger", "{0}", "You may play lands from your graveyard.", "2", "3")
    val turnkey = card("Ash Turnkey", "Artifact Creature — Golem", "{0}", "Permanent cards in graveyards can't enter the battlefield.", "2", "1")
    val sunkenPass = card("Sunken Pass", "Land",
        rulesText = "{T}: Add {R}.\nSacrifice this land: You gain 1 life.\nExile this card from your graveyard: You gain 1 life.")

    val all: List<TestCard> by lazy {
        TestCards::class.java.declaredFields.filter { TestCard::class.java.isAssignableFrom(it.type) }
            .onEach { it.isAccessible = true }.map { it.get(this) as TestCard }.sortedBy { it.name }
    }
}

/** A deck: [entries] of cards, in this order (the library's order before the opening shuffle); [side] and [maybe] its Side
 * and Maybe, the cards outside the game (LOB-141); [companion] the one of them its player chooses as their companion (LOB-293). */
data class TestDeck(val name: String, val entries: List<Pair<TestCard, Int>>,
    val side: List<Pair<TestCard, Int>> = emptyList(), val maybe: List<Pair<TestCard, Int>> = emptyList(), val companion: TestCard? = null) {
    val size get() = entries.sumOf { it.second }

    companion object {
        /** 40 cards, a third each of Mountains, [creature]s and Storm Sparks (as the interim fixture's decks). */
        fun thirds(creature: TestCard = TestCards.cub) =
            TestDeck("Thirds", listOf(TestCards.mountain to 14, creature to 13, TestCards.spark to 13))

        /** 40 cards, Mountains and Ember Wishes, with a Cinder Hound in Side and an Ember Herald in Maybe (LOB-141). */
        fun wishes() = TestDeck("Wishes", listOf(TestCards.mountain to 20, TestCards.wish to 20),
            side = listOf(TestCards.hound to 1), maybe = listOf(TestCards.herald to 1))

        /** 40 cards, Mountains and Ember Studies, with an Ember Primer and a Cinder Hound in Side and an Ember Treatise in Maybe (LOB-141). */
        fun studies() = TestDeck("Studies", listOf(TestCards.mountain to 20, TestCards.learner to 20),
            side = listOf(TestCards.primer to 1, TestCards.hound to 1), maybe = listOf(TestCards.treatise to 1))

        /** 40 cards: Ember Witnesses and Ember Sifters, and Storm Sparks ({R}) to mill. */
        fun witnesses() = TestDeck("Witnesses", listOf(TestCards.witness to 8, TestCards.sifter to 8, TestCards.spark to 24))

        /** 40 cards: Mountains and Idle Glimmers (a free instant: its holder can always respond). */
        fun glimmers() = TestDeck("Glimmers", listOf(TestCards.mountain to 20, TestCards.glimmer to 20))

        /** 40 cards: Mountains and Ember Bursts (an X spell). */
        fun bursts() = TestDeck("Bursts", listOf(TestCards.mountain to 20, TestCards.burst to 20))

        /** 40 cards: Mountains and Cinder Larks (bestow with collect evidence). */
        fun larks() = TestDeck("Larks", listOf(TestCards.mountain to 20, TestCards.lark to 20))

        /** 40 cards: Mountains and Ember Sigils (a free emblem). */
        fun sigils() = TestDeck("Sigils", listOf(TestCards.mountain to 20, TestCards.sigil to 20))

        /** 40 cards: Mountains and Storm Sparks. */
        fun sparks() = TestDeck("Sparks", listOf(TestCards.mountain to 20, TestCards.spark to 20))

        /** 40 cards: Mountains and Ember Insights (a free reveal). */
        fun insights() = TestDeck("Insights", listOf(TestCards.mountain to 20, TestCards.insight to 20))

        /** 40 cards: Mountains and Ember Dreads (a free manifest dread). */
        fun dreads() = TestDeck("Dreads", listOf(TestCards.mountain to 20, TestCards.dread to 20))

        /** 40 cards: Mountains and Ember Musings (cycling). */
        fun musings() = TestDeck("Musings", listOf(TestCards.mountain to 20, TestCards.musing to 20))

        /** 40 cards: Mountains, Ember Shards (a free mana rock) and Ember Kits (offspring {R}). */
        fun kits() = TestDeck("Kits", listOf(TestCards.mountain to 14, TestCards.shard to 13, TestCards.kit to 13))

        /** 40 cards: Mountains and Ember Schemers (connive as they enter). */
        fun schemers() = TestDeck("Schemers", listOf(TestCards.mountain to 20, TestCards.conniver to 20))

        /** 40 cards: Mountains and Ember Lookouts (ZON-143: look at the top card of your library any time). */
        fun lookouts() = TestDeck("Lookouts", listOf(TestCards.mountain to 20, TestCards.lookout to 20))

        /** 40 cards: Mountains, Ember Racers (start your engines!) and Storm Sparks. */
        fun racers() = TestDeck("Racers", listOf(TestCards.mountain to 14, TestCards.racer to 13, TestCards.spark to 13))

        /** 40 cards: Mountains, Cinder Trails (a fetch-style land) and Storm Sparks. */
        fun trails() = TestDeck("Trails", listOf(TestCards.mountain to 14, TestCards.cinderTrail to 13, TestCards.spark to 13))

        /** Two of each of the [TestCards] (21 different cards): a deck with as many different cards as a real one has. */
        fun everyCard() = TestDeck("Every card", with(TestCards) {
            listOf(mountain, spark, cub, herald, hound, stride, glimmer, glint, quench, wisp, twin, burst, lark, thoughts, shard,
                ashHound, pup, brute, blade, musing, cinderTrail).map { it to 2 }
        })
    }
}
