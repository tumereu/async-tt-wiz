package org.asyncttwiz.android

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The test tag of every [LoadingSpinner] (unless the caller gives its own). */
const val LOADING_SPINNER_TAG = "loading-spinner"

/**
 * SYS-211 (owner, 2026-12-01, on gallery 939: "animated loader/spinner would be nicer instead of static text"): what a screen, panel
 * or list shows while it loads, in place of a "Loading…" text: Material's animated circular indicator, read aloud as "Loading".
 * Words beside it only where they say more than that it loads (the caller's).
 */
@Composable
fun LoadingSpinner(modifier: Modifier = Modifier, size: Dp = 32.dp, color: Color = MaterialTheme.colorScheme.primary,
    tag: String = LOADING_SPINNER_TAG) {
    CircularProgressIndicator(modifier.size(size).testTag(tag).semantics { contentDescription = "Loading" }, color = color,
        strokeWidth = if (size < 28.dp) 2.5.dp else 4.dp)
}
