package arcanum.engine.view

import arcanum.api.CardType
import arcanum.api.Color
import arcanum.api.Subtype

/** The set a subtype belongs to (CR 205.3g–m): it corresponds to card types (CR 205.3d). */
sealed interface SubtypeKind {
    /** The card types this kind of subtype goes with. */
    val types: List<CardType>

    data object Creature : SubtypeKind { override val types: List<CardType> = listOf(CardType.Creature, CardType.Kindred) }
    data object Land : SubtypeKind { override val types: List<CardType> = listOf(CardType.Land) }
    data object Artifact : SubtypeKind { override val types: List<CardType> = listOf(CardType.Artifact) }
    data object Enchantment : SubtypeKind { override val types: List<CardType> = listOf(CardType.Enchantment) }
    data object Planeswalker : SubtypeKind { override val types: List<CardType> = listOf(CardType.Planeswalker) }
    data object Spell : SubtypeKind { override val types: List<CardType> = listOf(CardType.Instant, CardType.Sorcery) }
    data object Battle : SubtypeKind { override val types: List<CardType> = listOf(CardType.Battle) }
    data object Dungeon : SubtypeKind { override val types: List<CardType> = listOf(CardType.Dungeon) }
}

/** The subtype lists of the pinned rules (CR 205.3g–m). [kindOf] takes every subtype not in another list as a creature type. */
object Subtypes {
    /** CR 205.3g */
    private val ARTIFACT = setOf(
        "Attraction", "Blood", "Bobblehead", "Book", "Clue", "Communicator", "Contraption", "Equipment", "Food", "Fortification",
        "Gold", "Heartwood", "Incubator", "Infinity", "Junk", "Lander", "Map", "Mutagen", "Powerstone", "Spacecraft", "Stone",
        "Treasure", "Vehicle", "Vibranium",
    )
    /** CR 205.3h */
    private val ENCHANTMENT = setOf(
        "Aura", "Background", "Cartouche", "Case", "Class", "Curse", "Plan", "Role", "Room", "Rune", "Saga", "Shard", "Shrine",
    )
    /** CR 205.3i */
    private val LAND = setOf(
        "Cave", "Desert", "Forest", "Gate", "Island", "Lair", "Locus", "Mine", "Mountain", "Plains", "Planet", "Power-Plant",
        "Sphere", "Swamp", "Tower", "Town", "Urza's",
    )
    /** CR 205.3k */
    private val SPELL = setOf("Adventure", "Arcane", "Lesson", "Omen", "Trap")
    /** CR 205.3j */
    private val PLANESWALKER = setOf(
        "Ajani", "Aminatou", "Angrath", "Arlinn", "Arzakon", "Ashiok", "Bahamut", "Basri", "Bolas", "Calix", "Chandra",
        "Comet", "Dack", "Dakkon", "Daretti", "Davriel", "Dellian", "Dihada", "Domri", "Dovin", "Dyfed", "Ellywick",
        "Elminster", "Elspeth", "Estrid", "Feroz", "Freyalise", "Garruk", "Gideon", "Greensleeves", "Grist", "Guff",
        "Huatli", "Jace", "Jared", "Jaya", "Jeska", "Kaito", "Karn", "Kasmina", "Kaya", "Kiora", "Koth", "Liliana", "Lolth",
        "Lukka", "Minsc", "Mordenkainen", "Nahiri", "Narset", "Niko", "Nissa", "Nixilis", "Oko", "Quintorius", "Ral",
        "Rowan", "Saheeli", "Samut", "Sarkhan", "Serra", "Sifa", "Sivitri", "Sorin", "Szat", "Tamiyo", "Tasha", "Teferi",
        "Teyo", "Tezzeret", "Thomil", "Tibalt", "Tyvar", "Ugin", "Urza", "Venser", "Vivien", "Vraska", "Vronos", "Will",
        "Windgrace", "Worzel", "Wrenn", "Xenagos", "Yanggu", "Yanling", "Zariel",
    )
    // cr 38
    /** CR 205.3m */
    private val CREATURE = setOf(
        "Advisor", "Aenar", "Aetherborn", "Alien", "Ally", "Andorian", "Android", "Angel", "Antelope", "Ape", "Archer",
        "Archon", "Armadillo", "Army", "Artificer", "Assassin", "Assembly-Worker", "Astartes", "Atog", "Aurochs", "Avatar",
        "Azra", "Badger", "Bajoran", "Balloon", "Barbarian", "Bard", "Basilisk", "Bat", "Bear", "Beast", "Beaver", "Beeble",
        "Beholder", "Berserker", "Betazoid", "Bird", "Bison", "Blinkmoth", "Boar", "Bolian", "Borg", "Brikar", "Bringer",
        "Brushwagg", "C'tan", "Caitian", "Camarid", "Camel", "Capybara", "Cardassian", "Caribou", "Carrier", "Cat", "Centaur",
        "Child", "Chimera", "Citizen", "Cleric", "Clown", "Cockatrice", "Construct", "Coward", "Coyote", "Crab", "Crocodile",
        "Custodes", "Cyberman", "Cyclops", "Dalek", "Dauthi", "Demigod", "Demon", "Denobulan", "Deserter", "Detective",
        "Devil", "Dinosaur", "Djinn", "Doctor", "Dog", "Dragon", "Drake", "Dreadnought", "Drix", "Drone", "Druid", "Dryad",
        "Dwarf", "Echidna", "Edosian", "Efreet", "Egg", "El-Aurian", "Elder", "Eldrazi", "Elemental", "Elephant", "Elf",
        "Elk", "Employee", "Eternal", "Excalbian", "Eye", "Faerie", "Ferengi", "Ferret", "Fish", "Flagbearer", "Fox",
        "Fractal", "Frog", "Fungus", "Gamer", "Gamma", "Gargoyle", "Germ", "Giant", "Giraffe", "Gith", "Glimmer", "Gnoll",
        "Gnome", "Goat", "Goblin", "God", "Golem", "Gorgon", "Gorn", "Graveborn", "Gremlin", "Griffin", "Guest", "Hag",
        "Halfling", "Hamster", "Harpy", "Hedgehog", "Hellion", "Hero", "Hippo", "Hippogriff", "Hirogen", "Homarid",
        "Homunculus", "Horror", "Horse", "Human", "Hydra", "Hyena", "Illusion", "Illyrian", "Imp", "Incarnation", "Inhuman",
        "Inkling", "Inquisitor", "Insect", "Jackal", "Jellyfish", "Jem'Hadar", "Juggernaut", "Kangaroo", "Kavu", "Kelpien",
        "Kirin", "Kithkin", "Klingon", "Knight", "Kobold", "Kor", "Kraken", "Kree", "Kwejian", "Lamia", "Lammasu",
        "Lanthanite", "Leech", "Lemur", "Leviathan", "Lhurgoyf", "Licid", "Lizard", "Llama", "Lobster", "Manticore",
        "Masticore", "Medusan", "Melkotian", "Mercenary", "Merfolk", "Metathran", "Minion", "Minotaur", "Mite", "Mole",
        "Monger", "Mongoose", "Monk", "Monkey", "Moogle", "Moonfolk", "Mount", "Mouse", "Mutant", "Myr", "Mystic", "Na'kuhl",
        "Nautilus", "Necron", "Nephilim", "Nightmare", "Nightstalker", "Ninja", "Noble", "Noggle", "Nomad", "Nymph", "Ocampa",
        "Octopus", "Officer", "Ogre", "Ooze", "Orb", "Orc", "Orgg", "Orion", "Otter", "Ouphe", "Ox", "Oyster", "Pangolin",
        "Peasant", "Pegasus", "Pentavite", "Performer", "Pest", "Phelddagrif", "Phoenix", "Phyrexian", "Pilot", "Pincher",
        "Pirate", "Plant", "Platypus", "Porcupine", "Possum", "Praetor", "Primarch", "Prism", "Processor", "Q", "Qu",
        "Rabbit", "Raccoon", "Ranger", "Rat", "Rebel", "Reflection", "Rhino", "Rigger", "Robot", "Rogue", "Romulan", "Sable",
        "Salamander", "Samurai", "Sand", "Saproling", "Satyr", "Scarecrow", "Scientist", "Scion", "Scorpion", "Scout",
        "Sculpture", "Seal", "Serf", "Serpent", "Servo", "Shade", "Shaman", "Shapeshifter", "Shark", "Sheep", "Shi'ar",
        "Siren", "Skeleton", "Skrull", "Skunk", "Slith", "Sliver", "Sloth", "Slug", "Snail", "Snake", "Soldier", "Soltari",
        "Sorcerer", "Spawn", "Specter", "Spellshaper", "Sphinx", "Spider", "Spike", "Spirit", "Splinter", "Sponge", "Spy",
        "Squid", "Squirrel", "Starfish", "Surrakar", "Survivor", "Symbiote", "Synth", "Talaxian", "Talosian", "Tamarian",
        "Tellarite", "Tentacle", "Tetravite", "Thalakos", "Tholian", "Thopter", "Thrull", "Tiefling", "Time Lord", "Tosk",
        "Toy", "Treefolk", "Tribble", "Trill", "Trilobite", "Triskelavite", "Troll", "Turtle", "Tyranid", "Unicorn", "Utrom",
        "Vampire", "Varmint", "Vau-N'Akat", "Vedalken", "Villain", "Volver", "Vorta", "Vulcan", "Wall", "Walrus", "Warlock",
        "Warrior", "Weasel", "Weird", "Werewolf", "Whale", "Wizard", "Wolf", "Wolverine", "Wombat", "Worm", "Wraith", "Wurm",
        "Xindi", "Yeti", "Zombie", "Zubera",
    )
    /** Battle types (CR 205.3q). */
    private val BATTLE = setOf("Siege")
    /** Dungeon types (CR 205.3p). */
    private val DUNGEON = setOf("Undercity")

    /** The basic land types and the mana their intrinsic ability adds (CR 305.6). */
    val basicLandTypes: Map<Subtype, Color> = mapOf(
        Subtype("Plains") to Color.White, Subtype("Island") to Color.Blue, Subtype("Swamp") to Color.Black,
        Subtype("Mountain") to Color.Red, Subtype("Forest") to Color.Green,
    )

    /** tla: how many creature types a changeling counts as having: all of them (CR 702.73a, 205.3m; cr 40: counted, not a round number). */
    val creatureTypeCount: Int get() = creatureTypes.size

    // cr 38
    /** Whether [subtype] is an existing creature type, one a player may choose when told to choose a creature type (CR 205.3e, 205.3m). */
    fun isCreatureType(subtype: Subtype): Boolean = subtype in creatureTypes

    /** Every creature type (CR 205.3m). */
    val creatureTypes: Set<Subtype> = CREATURE.mapTo(LinkedHashSet()) { Subtype(it) }

    fun kindOf(subtype: Subtype): SubtypeKind = when (subtype.name) {
        in LAND -> SubtypeKind.Land
        in ARTIFACT -> SubtypeKind.Artifact
        in ENCHANTMENT -> SubtypeKind.Enchantment
        in SPELL -> SubtypeKind.Spell
        in PLANESWALKER -> SubtypeKind.Planeswalker
        in BATTLE -> SubtypeKind.Battle
        in DUNGEON -> SubtypeKind.Dungeon
        else -> SubtypeKind.Creature
    }
}
