package app.shift.player.ui.components

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.R
import app.shift.player.data.lyrics.TRANSLATION_LANGUAGES
import app.shift.player.data.lyrics.translationLanguageName
import app.shift.player.data.settings.AppSettings
import app.shift.player.ui.theme.PlayerTheme
import java.util.Locale

/** How much of the screen the list may take before it scrolls inside the card. */
private val LIST_MAX_HEIGHT = 340.dp

/**
 * Which language the lyrics translate button translates into.
 *
 * The same frosted alert as [AppLanguageDialog], with two differences that a
 * hundred and thirty rows force. It scrolls, because the app's alerts are laid
 * out as a plain Column and this list is longer than any phone; and it has a
 * filter field, because scrolling to Vietnamese is not a reasonable way to pick
 * Vietnamese. Selecting a row applies it and closes, same as the app-language
 * picker — one active language, nothing to confirm.
 *
 * The first row is the default and is deliberately not a language: blank means
 * "follow the app", which is a different answer from naming today's app
 * language and having it stick when the app changes.
 */
@Composable
fun TranslationLanguageDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) = PlayerTheme {
    TranslationLanguageDialogContent(onDismiss, modifier)
}

@Composable
private fun TranslationLanguageDialogContent(
    onDismiss: () -> Unit,
    modifier: Modifier,
) {
    val selected by AppSettings.translationLanguage.collectAsStateWithLifecycle()

    val appLocale = AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault()
    var query by remember { mutableStateOf("") }

    // Names are resolved once per locale rather than per row per frame: the
    // list is long, the platform lookup is not free, and the filter below reads
    // every one of them on every keystroke.
    val named = remember(appLocale) {
        TRANSLATION_LANGUAGES.map { it to translationLanguageName(it.code, appLocale) }
    }
    val shown = remember(named, query) {
        val needle = query.trim()
        if (needle.isEmpty()) {
            named
        } else {
            // Matched against the English name as well as the localised one, so
            // someone reading the app in Hindi can still type "Japanese".
            named.filter { (language, name) ->
                name.contains(needle, ignoreCase = true) ||
                    language.fallbackName.contains(needle, ignoreCase = true)
            }
        }
    }

    AlertScaffold(onDismiss = onDismiss, modifier = modifier, scrollable = false) {
        AlertHeader(
            title = stringResource(R.string.translation_language),
            message = stringResource(R.string.translation_language_description),
        )
        val exit = LocalAlertExit.current
        val pick: (String) -> Unit = { code ->
            val apply = {
                AppSettings.setTranslationLanguage(code)
                onDismiss()
            }
            if (exit != null) exit(apply) else apply()
        }
        AlertBody {
            SearchField(query = query, onQueryChange = { query = it })
            Spacer(Modifier.height(12.dp))
        }

        val maxListHeight = minOf(
            LIST_MAX_HEIGHT,
            (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.42f).coerceAtLeast(110.dp),
        )
        val showDefault = query.isBlank()
        LazyColumn(
            modifier = Modifier
                .heightIn(max = maxListHeight)
                .padding(horizontal = DIALOG_PADDING),
        ) {
            // Only with an empty field: it is the default rather than a
            // language, so it has no name to match and filtering it in on a
            // near-miss would be noise.
            if (showDefault) {
                item {
                    AlertChoiceRow(
                        label = stringResource(R.string.translation_language_app_default),
                        detail = stringResource(R.string.translation_language_subtitle),
                        checked = selected.isBlank(),
                        onClick = { pick("") },
                        first = true,
                        last = shown.isEmpty(),
                        labelMaxLines = 1,
                    )
                }
            }
            itemsIndexed(shown, key = { _, entry -> entry.first.code }) { index, (language, name) ->
                AlertChoiceRow(
                    label = name,
                    // The English name under the localised one: reading the app
                    // in German, "Japanisch" is the row you want but "Japanese"
                    // is what you were going to type.
                    detail = language.fallbackName.takeIf { !it.equals(name, ignoreCase = true) }
                        ?: language.code,
                    checked = selected.equals(language.code, ignoreCase = true),
                    onClick = { pick(language.code) },
                    first = index == 0 && !showDefault,
                    last = index == shown.lastIndex,
                    labelMaxLines = 1,
                )
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.no_languages_match),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                    )
                }
            }
        }

        // Pinned under the list rather than scrolling away with it: on a
        // list this long the way out has to stay where it was put.
        AlertButtons {
            AlertAction(label = stringResource(R.string.done), emphasised = true, onClick = onDismiss, closes = true)
        }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_languages),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
