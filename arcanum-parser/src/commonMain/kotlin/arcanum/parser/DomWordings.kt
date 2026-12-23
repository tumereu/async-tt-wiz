package arcanum.parser

import arcanum.api.Condition
import arcanum.api.ObjectFilter
import arcanum.api.Objects
import arcanum.api.Zone

/** DOM (Dominaria) wordings, read by the dom rules in [Sentences] and [DomPhrases]. */
internal object Dom {
    // dom chunk 03: Two-Headed Giant, "If both coins come up heads, this creature gains double strike until end of turn." after "flip two coins"
    val IF_BOTH_COINS_COME_UP = Regex("""If both coins come up (heads|tails), (.+)""")
    // dom chunk 03: Demonlord Belzenlok, "exile cards from the top of your library until you exile a nonland card, then put that card into your
    // hand. If the card's mana value is 4 or greater, repeat this process. Demonlord Belzenlok deals 1 damage to you for each card put into your
    // hand this way."
    val EXILE_UNTIL_TO_HAND_REPEAT_IF_DAMAGE_FOR_EACH = Regex(
        """((?:[Ee]xile|[Rr]eveal) cards from the top of your library until you (?:exile|reveal) an? .+?, then put that card into your hand\.) If the card's mana value is (\d+) or greater, repeat this process\. (.+?) deals (\d+) damage to you for each card put into your hand this way\.""")

    // dom chunk 03: Rampaging Cyclops, "two or more creatures are blocking it" (blocking this creature, CR 509.1h)
    val N_OR_MORE_ARE_BLOCKING = Regex("""(\w+) or more (.+?) are blocking (it|this creature)""")
    // dom chunk 03: Darigaaz Reincarnated, "this card is exiled with an egg counter on it"
    val IS_EXILED_WITH_COUNTER = Regex("""(.+?) is exiled with an? (\S+) counter on it""")

    // dom chunk 04: Jaya Ballard's emblem, "You may cast instant and sorcery spells from your graveyard. If a spell cast this way would be put into
    // your graveyard, exile it instead."
    val MAY_CAST_FROM_GRAVEYARD_EXILE_INSTEAD = Regex("""(You may cast .+? spells from your graveyard\.) If a spell cast this way would be put into your graveyard, exile it instead\.""")
    // dom chunk 04: Haphazard Bombardment, "choose four nonenchantment permanents you don't control and put an aim counter on each of them."
    val CHOOSE_N_AND_PUT_COUNTER_ON_EACH = Regex("""[Cc]hoose (\w+) (.+?) and put an? (\S+) counter on each of them\.""")
    // dom chunk 04: Haphazard Bombardment, "destroy one of those permanents at random." after "if two or more permanents … have …"
    val ONE_OF_THOSE_AT_RANDOM = Regex("""([Dd]estroy|[Ee]xile) one of those (\w+) at random\.""")
    // dom chunk 04: Haphazard Bombardment, "two or more permanents you don't control have an aim counter on them"
    val N_OR_MORE_HAVE_COUNTER_ON_THEM = Regex("""(\w+) or more (.+?) have an? (\S+) counters? on them""")
    // dom chunk 04: Lich's Mastery, "for each 1 life you lost, exile a permanent you control or a card from your hand or graveyard."
    val FOR_EACH_LIFE_LOST_EXILE = Regex("""[Ff]or each 1 life you lost, exile an? (.+?)(?: or an? (card from your hand or graveyard))?\.""")
    // dom chunk 04: Karn, Scion of Urza, "Put a card you own with a silver counter on it from exile into your hand."
    val PUT_FROM_EXILE_INTO_HAND = Regex("""Put an? (.+?) from exile into your hand\.""")
    // dom chunk 04: Karn, Scion of Urza, "Reveal the top two cards of your library. An opponent chooses one of them. Put that card into your hand and
    // exile the other with a silver counter on it."
    val REVEAL_OPPONENT_CHOOSES_HAND_EXILE_OTHER = Regex(
        """Reveal the top (\w+) cards of your library\. An opponent chooses one of them\. Put that card into your hand and exile the other with an? (\S+) counter on it\.""")

    // dom chunk 05: Fall of the Thran, "Each player returns two land cards from their graveyard to the battlefield."
    val EACH_PLAYER_RETURNS_N_FROM_GRAVEYARD = Regex("""[Ee]ach player returns (\w+) (.+? cards?) from their graveyard to the battlefield\.""")
    // dom chunk 05: Shanna, Sisay's Legacy, "Shanna can't be the target of abilities your opponents control."
    val CANT_BE_TARGET_OF_ABILITIES_OPPONENTS_CONTROL = Regex("""(.+?) can't be the target of abilities your opponents control\.""")
    // dom chunk 05: Bloodstone Goblin, Hallar, "if that spell was kicked" in a cast trigger
    val THAT_SPELL_WAS_KICKED = Regex("""that spell (was|wasn't) kicked""")
    // dom chunk 05: Dauntless Bodyguard, "As this creature enters, choose another creature you control." (an object kept on the permanent: a creature,
    // permanent or artifact, not a creature type)
    val AS_ENTERS_CHOOSE_OBJECT = Regex("""As [^.]+ enters, (?:you may )?choose (?:another|an?) [^.]*?\b(?:creature|permanent|artifact)\b(?! type)""")
    // dom chunk 05: Corrosive Ooze, "an equipped creature" after "blocks or becomes blocked by" (any creature with an Equipment attached)
    val ATTACHED_INDEFINITE = Regex("""(equipped|enchanted) (creature|permanent)""")
    // dom chunk 05: Firesong and Sunspeaker, "a white instant or sorcery spell causes you to gain life"
    val SPELL_CAUSES_YOU_TO_GAIN_LIFE = Regex("""an? (.+? spell) causes you to gain life""")
}

/** dom: condition phrases; regexes in [Dom]. */
internal object DomPhrases {
    fun condition(text: String, self: Set<String>): Condition? {
        fun isSelf(t: String) = t in self || t.replaceFirstChar { it.lowercase() } in self || t == "this card"
        // dom chunk 03: Rampaging Cyclops, "two or more creatures are blocking it" (the creatures blocking this one, CR 509.1h)
        Dom.N_OR_MORE_ARE_BLOCKING.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            // "it" only where the caller names this object so ("This creature gets -2/-0 as long as …")
            if (!isSelf(m.groupValues[3])) return null
            return Condition.Exists(Filters.all(Filters.noun(m.groupValues[2]) ?: return null, ObjectFilter.Blocking(Objects.Self)), atLeast = n)
        }
        // dom chunk 04: Haphazard Bombardment, "two or more permanents you don't control have an aim counter on them" (CR 122.1)
        Dom.N_OR_MORE_HAVE_COUNTER_ON_THEM.matchEntire(text)?.let { m ->
            val n = Numbers.count(m.groupValues[1]) ?: return null
            val kind = Counters.kind(m.groupValues[3]) ?: return null
            return Condition.Exists(Filters.all(Filters.noun(m.groupValues[2]) ?: return null, ObjectFilter.HasCounter(kind, atLeast = 1)), atLeast = n)
        }
        // dom chunk 03: Darigaaz Reincarnated, "if this card is exiled with an egg counter on it" (this card in exile, so the ability functions
        // there, CR 113.6, 603.4)
        Dom.IS_EXILED_WITH_COUNTER.matchEntire(text)?.let { m ->
            if (!isSelf(m.groupValues[1])) return null
            return Condition.ObjectMatches(Objects.Self, Filters.all(ObjectFilter.InZone(Zone.Exile),
                ObjectFilter.HasCounter(Counters.kind(m.groupValues[2]) ?: return null, atLeast = 1)))
        }
        return null
    }

    /** dom chunk 05: Corrosive Ooze, "equipped creature" after an indefinite article ("becomes blocked by an equipped creature"): any creature with an
     * Equipment attached (CR 301.5a), an Aura for "enchanted" (CR 303.4), not the one this object is attached to. */
    fun attachedIndefinite(phrase: String): ObjectFilter? {
        val m = Dom.ATTACHED_INDEFINITE.matchEntire(phrase) ?: return null
        return Filters.all(Filters.noun(m.groupValues[2]) ?: return null,
            ObjectFilter.Attached(attachments = ObjectFilter.Sub(arcanum.api.Subtype(if (m.groupValues[1] == "equipped") "Equipment" else "Aura"))))
    }

    /** dom: trigger events; regexes in [Dom]. */
    fun event(text: String): arcanum.api.EventPattern? {
        // dom chunk 05: Firesong and Sunspeaker, "a white instant or sorcery spell causes you to gain life": each gain of life such a spell makes, by
        // its effect or by damage it deals with lifelink (CR 119.9, 702.15b)
        Dom.SPELL_CAUSES_YOU_TO_GAIN_LIFE.matchEntire(text)?.let { m ->
            return arcanum.api.EventPattern.GainLife(arcanum.api.PlayerFilter.You, causedBy = Filters.noun(m.groupValues[1]) ?: return null)
        }
        return null
    }
}
