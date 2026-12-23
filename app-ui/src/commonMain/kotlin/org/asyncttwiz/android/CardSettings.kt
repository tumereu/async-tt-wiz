package org.asyncttwiz.android

import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun CardSettings(preferences: CardAppearancePreferences = rememberCardAppearancePreferences()) {
    val appearance by preferences.state()
    Column(Modifier.fillMaxWidth().testTag("cards-settings")) {
        // One sample card shows both card size and text size; per-area sizes each show their own area's card.
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Card sizes are saved on this device. Card size also applies to the battlefield, independently of zoom. " +
                "Text sizes apply to all table cards.", Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CardSample(appearance, appearance.cardSize, "card-size-sample")
        }
        CardScaleSlider("Card size", "card-size", appearance.cardSize, { preferences.setSize(it) })
        CardCustomizeToggle("Customize per area", appearance.customizeAreas, preferences::customizeAreas)
        if (appearance.customizeAreas) for (area in CardArea.entries) {
            CardScaleSlider(area.label, "card-size-${area.name}", appearance.slider(area), { preferences.setSize(it, area) },
                appearance, appearance.slider(area))
        }
        CardScaleSlider("Card text size", "card-text-size", appearance.textSize, { preferences.setText(it) })
        CardCustomizeToggle("Customize per text", appearance.customizeText, preferences::customizeText)
        if (appearance.customizeText) for (part in CardTextScalePart.entries) {
            CardScaleSlider(part.label, "card-text-${part.name}", appearance.text(part), { preferences.setText(it, part) })
        }
        // TBL-139 (owner 2026-11-16): the whole printed card picture instead of the app's card frame, for each layout
        FullPictureSwitch("Hand cards: full picture", "Show your hand's cards as their printed card picture",
            FULL_PICTURE_HAND_TAG, appearance.handFullPicture) { preferences.fullPicture(hand = true, enabled = it) }
        FullPictureSwitch("Battlefield cards: full picture", "Show battlefield cards as their printed card picture",
            FULL_PICTURE_BATTLEFIELD_TAG, appearance.battlefieldFullPicture) { preferences.fullPicture(hand = false, enabled = it) }
        // TBL-247 (owner 2026-11-29; on by default since 2026-12-04): the mana cost symbols on hand, panel and picker cards, for
        // each layout
        FullPictureSwitch("Show mana costs", "Show the mana cost on your hand's cards and the cards of panels",
            MANA_COSTS_TAG, appearance.manaCosts) { preferences.manaCosts(it) }
        // CMB-104, CMB-105 (owner, 2026-12-23): how creatures show their keyword badges outside combat and in it, for each layout
        SettingsLabel("Keyword badges", "Creatures' keywords, such as flying, as violet badges above them; icons alone take less room",
            Modifier.padding(top = 12.dp))
        // Its two choices under it, indented
        SettingChoices("Outside combat", null, BADGES_OUTSIDE_COMBAT_TAG, OutsideCombatBadges.all, appearance.badgesOutsideCombat,
            { it.id }, { it.label }, preferences::badgesOutsideCombat, Modifier.padding(start = 16.dp))
        SettingChoices("In combat", "From the declaration of attackers until the combat ends", BADGES_IN_COMBAT_TAG, BadgeStyle.all,
            appearance.badgesInCombat, { it.id }, { it.label }, preferences::badgesInCombat, Modifier.padding(start = 16.dp))
    }
}

/** The test tags of the keyword badges' "Outside combat" choices (CMB-104), each choice's "$BADGES_OUTSIDE_COMBAT_TAG-<id>". */
const val BADGES_OUTSIDE_COMBAT_TAG = "keyword-badges-outside-combat"
/** The test tags of the keyword badges' "In combat" choices (CMB-104), each choice's "$BADGES_IN_COMBAT_TAG-<id>". */
const val BADGES_IN_COMBAT_TAG = "keyword-badges-in-combat"

/** A setting of a few choices: its label and one-line explanation ([detail], if any) over one radio row for each of [options]. */
@Composable
private fun <T> SettingChoices(label: String, detail: String?, tag: String, options: List<T>, current: T, id: (T) -> String,
    name: (T) -> String, change: (T) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().selectableGroup().testTag(tag)) {
        SettingsLabel(label, detail, Modifier.padding(top = 12.dp, bottom = 4.dp))
        for (option in options) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("$tag-${id(option)}")
                .selectable(option == current, role = Role.RadioButton) { change(option) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RadioButton(option == current, onClick = null)
                SettingsLabel(name(option), modifier = Modifier.weight(1f).padding(vertical = 4.dp))
            }
        }
    }
}

/** The test tags of the full picture switches (TBL-139). */
const val FULL_PICTURE_HAND_TAG = "full-picture-hand"
const val FULL_PICTURE_BATTLEFIELD_TAG = "full-picture-battlefield"
/** The test tag of the "Show mana costs" switch (TBL-247). */
const val MANA_COSTS_TAG = "show-mana-costs"

@Composable
private fun FullPictureSwitch(label: String, detail: String, tag: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag).toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        SettingsLabel(label, detail, Modifier.weight(1f).padding(end = 12.dp, top = 4.dp, bottom = 4.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun CardCustomizeToggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Checkbox(checked, null)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun CardScaleSlider(label: String, tag: String, value: Float, change: (Float) -> Unit,
    appearance: CardAppearance? = null, sampleScale: Float = 1f) {
    var exact by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f)) {
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                SettingsLabel(label, modifier = Modifier.weight(1f))
                TextButton({ exact = true }, Modifier.testTag("$tag-value"), contentPadding = SettingsValuePadding) { Text("${value}×") }
            }
            Slider(value, { change((it * 100).roundToInt() / 100f) }, valueRange = MIN_CARD_SCALE..MAX_CARD_SCALE,
                modifier = Modifier.testTag(tag))
        }
        if (appearance != null) CardSample(appearance, sampleScale, "$tag-sample")
    }
    if (exact) CardScaleInput(label, value, { exact = false }) { change(it); exact = false }
}

@Composable
private fun CardSample(appearance: CardAppearance, scale: Float, tag: String) {
    Column(Modifier.widthIn(min = 64.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Sample", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SampleTableCard(appearance, scale, Modifier.testTag(tag))
    }
}

@Composable
fun CardScaleInput(label: String, value: Float, dismiss: () -> Unit, save: (Float) -> Unit) {
    ScaleValueInput(label, value, MIN_CARD_SCALE..MAX_CARD_SCALE, dismiss, save)
}

/** Tap-to-type multiplier editor shared by card appearance and movement speed. */
@Composable
fun ScaleValueInput(label: String, value: Float, range: ClosedFloatingPointRange<Float>,
    dismiss: () -> Unit, save: (Float) -> Unit) {
    val input = rememberDialogField(value.toString())
    val parsed = input.text.trim().toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(range)
    ScreenDialog(dismiss, title = label, actions = {
        DialogCancelButton("Cancel", dismiss)
        DialogMainButton("Save", { parsed?.let(save) }, Modifier.testTag("card-scale-save"), enabled = parsed != null, icon = "save")
    }) {
        Text("Scale (${range.start}–${range.endInclusive}×)")
        ScreenTextField(input.value, { input.value = it }, modifier = Modifier.fillMaxWidth().testTag("card-scale-input").dialogField(input),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = submitKeyboardActions(parsed != null) { parsed?.let(save) })
        if (parsed == null) Text("Enter a finite number", color = MaterialTheme.colorScheme.error)
    }
}
