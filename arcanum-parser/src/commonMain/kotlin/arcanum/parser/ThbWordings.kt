package arcanum.parser

/** Regular expressions of Theros Beyond Death (thb) wordings read in [Sentences]. */
internal object Thb {
    // thb chunk 01: Heliod's Punishment: 'Enchanted creature can't attack or block. It loses all abilities and has "{T}: Remove a task counter from
    // Heliod's Punishment. Then if it has no task counters on it, destroy Heliod's Punishment."'
    val ATTACHED_CANT_THEN_LOSES_ABILITIES_HAS_QUOTED = Regex("""(?:Enchanted|Equipped) creature (can't .+?)\. It loses all abilities and has "(.+)"""")
    // thb chunk 01: the same ability: "Remove a task counter from Heliod's Punishment. Then if it has no task counters on it, destroy Heliod's
    // Punishment." (the Aura that grants it, [Objects.Granter]: "it" is the object last named)
    val REMOVE_COUNTER_THEN_IF_NONE_DESTROY = Regex("""Remove an? (\S+) counter from (.+?)\. Then if it has no (\S+) counters on it, destroy (.+?)\.""")
    // thb chunk 02: Kroxa: "each opponent who didn't discard a nonland card this way loses 3 life." (after "each opponent discards a card, then")
    val EACH_OPPONENT_WHO_DIDNT_DISCARD_LOSES_LIFE = Regex("""[Ee]ach opponent who didn't discard an? (.+?) this way loses (\d+) life\.""")
    // thb chunk 02: Pharika's Spawn: "This creature escapes with two +1/+1 counters on it. When it enters this way, each opponent sacrifices a non-Gorgon creature of their choice."
    val ESCAPES_WITH_THEN_WHEN_ENTERS_THIS_WAY = Regex("""(.+? escapes with \S+ \S+ counters? on it\.) When it enters this way, (.+)""")
    // thb chunk 02: Polukranos: "Polukranos enters with six +1/+1 counters on it. It escapes with twelve +1/+1 counters on it instead."
    val ENTERS_WITH_ESCAPES_WITH_INSTEAD = Regex("""(.+? enters with \S+ \S+ counters? on it\.) It escapes with (\S+ \S+ counters? on it) instead\.""")
    // thb chunk 02: Polukranos: "prevent that damage and remove that many +1/+1 counters from it" (the tail of the prevention shield)
    // war chunk 03: also "… from this creature" (Ugin's Conjurant)
    val REMOVE_THAT_MANY_COUNTERS_FROM_IT = Regex("""remove that many (\S+) counters from (it|.+)""")
    // thb chunk 03: Medomai's Prophecy: "When you cast a spell with the chosen name for the first time this turn, draw two cards."
    val WHEN_CAST_CHOSEN_NAME_FIRST_TIME = Regex("""When you cast a spell with the chosen name for the first time this turn, (.+)""")
    // thb chunk 03: Inspire Awe: "Prevent all combat damage that would be dealt this turn except combat damage that would be dealt by enchanted creatures and enchantment creatures."
    val PREVENT_COMBAT_DAMAGE_EXCEPT_BY = Regex("""Prevent all combat damage that would be dealt this turn except combat damage that would be dealt by (.+)\.""")
    // thb chunk 06: Mirror Shield: "a creature with deathtouch blocks or becomes blocked by this creature" (the named creature last)
    val A_BLOCKS_OR_BECOMES_BLOCKED_BY = Regex("""an? (.+?) blocks or becomes blocked by (.+)""")
    // thb chunk 06: Wings of Hubris: "Equipped creature can't be blocked this turn." (in an ability of the Equipment)
    val ATTACHED_CANT_BE_BLOCKED_THIS_TURN = Regex("""(Equipped|Enchanted) creature can't be blocked this turn\.""")
    // thb chunk 06: Skophos Maze-Warden: "another creature becomes the target of an ability of a land you control named Labyrinth of Skophos"
    val BECOMES_TARGET_OF_ABILITY_OF = Regex("""(.+?) becomes the target of an ability of an? (.+?)(?: named (.+))?""")
    // thb chunk 06: Skophos Maze-Warden: "you may have this creature fight that creature."
    val MAY_HAVE_FIGHT_THAT_CREATURE = Regex("""[Yy]ou may have (.+?) fight that creature\.""")
    // thb chunk 06: Lagonna-Band Storyteller: "you gain life equal to its mana value" after "you may put target … card … on top of your library"
    val ITS_NUMBER = Regex("""\bits (?:mana value|power|toughness)\b""")
    // thb chunk 04: Protean Thaumaturge: "you may have this creature become a copy of another target creature, except it has this ability."
    val MAY_BECOME_COPY_OF_ANOTHER_TARGET_EXCEPT = Regex("""[Yy]ou may have (.+?) become a copy of another target (\w+), except it (has .+)\.""")
    // thb chunk 06b: the Gods: "your devotion to white and black is less than seven"
    val DEVOTION_IS_LESS_THAN = Regex("""(your devotion to [a-z]+(?: and [a-z]+)?) is less than (\w+)""")
    // thb chunk 06b: the Gods: "Athreos isn't a creature." (under "As long as …")
    val SELF_ISNT_A_CREATURE = Regex("""(.+) isn't a creature\.""")
    // thb chunk 06b: Karametra's Blessing: "If it's an enchanted creature or enchantment creature": "an enchanted creature" is any creature with an
    // Aura attached, not the one this object enchants
    val IS_AN_ATTACHED = Regex("""(?:'s|\bis|\bwas|\bisn't|\bwasn't) an (?:enchanted|equipped) """)
    val ATTACHED_ADJECTIVE = Regex("""(enchanted|equipped) (.+)""")
    // thb chunk 07a: Dawn Evangel: "if an Aura you controlled was attached to it" (a dies trigger's object as it last existed)
    val A_YOU_CONTROLLED_WAS_ATTACHED_TO_IT = Regex("""an? (.+?) you controlled was attached to it""")
    // thb chunk 07a: Flummoxed Cyclops: "this creature can't block this combat."
    val CANT_THIS_COMBAT = Regex("""(.+?) can't (block|attack|attack or block) this combat\.""")
    // thb chunk 07a: Ashiok's Erasure: "Your opponents can't cast spells with the same name as the exiled card."
    val CANT_CAST_SAME_NAME_AS_EXILED = Regex("""(Your opponents|Players) can't cast spells with the same name as (?:the exiled card|a card exiled with (.+))\.""")
    // thb chunk 07a: Elspeth Conquers Death: "Noncreature spells your opponents cast cost {2} more to cast until your next turn."
    // rna chunk 07b: Forbidding Spirit: also "Creatures can't attack you or planeswalkers you control unless their controller pays {2} for each of
    // those creatures" (an attack cost)
    val SPELLS_COST_UNTIL_YOUR_NEXT_TURN = Regex("""(.+? cost \{\d+\} (?:more|less) to cast|.+? can't attack .+? unless their controller pays .+) until your next turn\.""")
    // thb chunk 07a: Elspeth Conquers Death: "Put a +1/+1 counter or a loyalty counter on it."
    val PUT_A_COUNTER_OR_A_COUNTER = Regex("""Put an? (\S+) counter or an? (\S+) counter on (.+)\.""")
    // thb chunk 07a: Thryx: "Spells you cast with mana value 5 or greater cost {1} less to cast and can't be countered."
    val SPELLS_COST_AND_CANT_BE_COUNTERED = Regex("""(.+? spells(?: .+?)?|Spells(?: .+?)?) (cost \{\d+\} (?:more|less) to cast) and can't be countered\.""")
    // thb chunk 07a: Agonizing Remorse: "You choose a nonland card from it or a card from their graveyard." (after "Target opponent reveals their hand.")
    val YOU_CHOOSE_FROM_IT_OR_GRAVEYARD = Regex("""You choose (an? .+?) from it or (an? .+?) from their graveyard\.""")
    // thb chunk 07b: Haktos: "As Haktos enters, choose 2, 3, or 4 at random."
    val AS_ENTERS_CHOOSE_AT_RANDOM = Regex("""As (.+) enters, choose ((?:\d+, )+)or (\d+) at random\.""")
    // thb chunk 07b: Ashiok's Nightmare token: "each opponent exiles the top two cards of their library."
    val EACH_EXILES_TOP_OF_LIBRARY = Regex("""(?:[Ee]ach (opponent|player)|[Tt]hat player|[Dd]efending player) exiles the top (?:card|(\w+) cards?) of their library( face down)?\.""") // bfz chunk 01: the top card; ths chunk 06b: face down
    // thb chunk 07b: Ashiok: "You may cast up to three spells from among face-up cards your opponents own from exile without paying their mana costs."
    val MAY_CAST_UP_TO_FROM_AMONG_EXILE_FREE = Regex("""You may cast up to (\w+) spells from among (face-up )?cards (.+?) owns? from exile without paying their mana costs\.""")
    // thb chunk 07b: Ashiok: "then that player exiles a card from their hand." after a return to its owner's hand
    val THAT_PLAYER = Regex("""^[Tt]hat player """)
    // thb chunk 08a: Wrap in Flames: "Those creatures can't block this turn." after damage to each of up to three target creatures
    val THOSE_CREATURES_THIS_TURN = Regex("""Those creatures (can't .+?) this turn\.""")
    // thb chunk 08a: Altar of the Pantheon: "Your devotion to each color and each combination of colors is increased by one."
    val DEVOTION_INCREASED = Regex("""Your devotion to each color and each combination of colors is increased by (\w+)\.""")
    // thb chunk 08a: Altar of the Pantheon: "If you control a God, a Demigod, or a legendary enchantment, you gain 1 life." (a list of three or more)
    val IF_YOU_CONTROL_LIST = Regex("""If (you control an? [^,]+(?:, an? [^,]+)+,? or an? [^,]+), (.+)\.""")
    // thb chunk 08a: Nessian Boar: "that creature's controller draws a card." (in a block trigger)
    val THAT_CREATURES_CONTROLLER_DRAWS = Regex("""[Tt]hat creature's controller draws (a|\w+) cards?\.""")
    // thb chunk 08a: Allure of the Unknown: "Reveal the top six cards of your library. An opponent exiles a nonland card from among them, then you put the rest
    // into your hand. That opponent may cast the exiled card without paying its mana cost."
    val REVEAL_OPPONENT_EXILES_REST_TO_HAND_MAY_CAST = Regex("""Reveal the top (\w+) cards of your library\. An opponent exiles (an? .+?) from among them, then you put the rest into your hand\. That opponent may cast the exiled card without paying its mana cost\.""")
    // thb chunk 09a: Storm Herald: "return any number of Aura cards from your graveyard to the battlefield attached to creatures you control. Exile those
    // Auras at the beginning of your next end step. If those Auras would leave the battlefield, exile them instead of putting them anywhere else."
    val RETURN_ANY_NUMBER_ATTACHED_EXILE_AT_END = Regex("""[Rr]eturn any number of (.+?) cards from your graveyard to the battlefield attached to (.+?)\. Exile those \w+ at the beginning of (your next end step|the next end step)\. If those \w+ would leave the battlefield, exile them instead of putting them anywhere else\.""")
    // thb chunk 09a: Whirlwind Denial: "For each spell and ability your opponents control, counter it unless its controller pays {4}."
    val FOR_EACH_SPELL_AND_ABILITY_COUNTER_UNLESS = Regex("""For each spell and ability (your opponents control|an opponent controls), counter it unless its controller pays (\{[^.]+\})\.""")
    // thb chunk 09b: Hateful Eidolon: "draw a card for each Aura you controlled that was attached to it."
    val DRAW_FOR_EACH_THAT_WAS_ATTACHED_TO_IT = Regex("""[Dd]raw a card for each (.+?) that (?:was|were) attached to it\.""")
    // thb chunk 09b: Entrancing Lyre: "It doesn't untap during its controller's untap step for as long as this artifact remains tapped."
    val IT_DOESNT_UNTAP_AS_LONG_AS_REMAINS_TAPPED = Regex("""It doesn't untap during its controller's untap step for as long as (.+) remains tapped\.""")
    // thb chunk 09b: Alirios: "Alirios doesn't untap during your untap step if you control a Reflection."
    val SELF_DOESNT_UNTAP_IF = Regex("""(.+?) doesn't untap during your untap step if (.+)\.""")
}
