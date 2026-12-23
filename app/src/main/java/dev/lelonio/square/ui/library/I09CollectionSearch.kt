package dev.lelonio.square.ui.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidExpandableSearch
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.lelonio.square.R

/**
 * Always mounted while the results change, and never opens the keyboard on entry.
 *
 * Salto Estetico (engine R35, F8.142b): the bar is the engine's expandable search, one body of
 * glass that opens downwards while something is typed. What opens is the search's own answer —
 * how many collections are left, or that none are — while the collections themselves stay the
 * page's tiles and rows below, with their covers, pins and menus. Moving them inside the glass
 * would have shown each one twice and taken those actions away.
 *
 * @param matches how many collections the query leaves on the page.
 * @param matchesLabel the page's own words for [matches] ("3 playlists"); shown only above zero.
 */
@Composable
internal fun I09CollectionSearch(
    query: String,
    onQueryChange: (String) -> Unit,
    matches: Int,
    matchesLabel: String,
    modifier: Modifier = Modifier,
    /** What is looked for, where it is one thing only: the library holds albums and artists too. */
    searchLabel: String = stringResource(R.string.wf_i09_search),
    noResults: String = stringResource(R.string.wf_i09_no_results),
) {
    FluidExpandableSearch(
        query = query, onQueryChange = onQueryChange, modifier = modifier,
        expanded = query.isNotBlank(),
        autoFocus = false, placeholder = searchLabel,
        // The app's own words for the rest of the search (F8.98), with the collection's on top.
        labels = LocalFluidLabels.current.search.copy(
            search = searchLabel,
            clear = stringResource(R.string.wf_i09_clear),
            close = stringResource(R.string.wf_i09_close),
            noResults = noResults,
        ),
    ) {
        I09SearchSummary(if (matches > 0) matchesLabel else noResults)
    }
}

/**
 * The one line inside the glass that opens: polite, so a screen reader hears the count settle
 * after typing without being interrupted on every letter.
 */
@Composable
internal fun I09SearchSummary(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}
