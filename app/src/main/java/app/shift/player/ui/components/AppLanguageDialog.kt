package app.shift.player.ui.components

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import app.shift.player.R
import java.util.Locale

/** Language tag paired with its display-name string.
 *
 * Tags carry a region (`zh-CN` / `zh-TW`, not bare `zh-Hans` / `zh-Hant`):
 * Android Views understand script qualifiers (`values-b+zh+Hant`) but the
 * shared Compose resources only match language + region, so a region-less
 * script tag shows Traditional in Settings and Simplified on the player.
 * [LocaleTags.normalizeAppTag] maps both forms to the same script downstream.
 */
data class AppLanguage(val tag: String, val nameRes: Int)

val SUPPORTED_LANGUAGES = listOf(
    AppLanguage("en", R.string.english),
    AppLanguage("es", R.string.spanish),
    AppLanguage("fr", R.string.french),
    AppLanguage("de", R.string.german),
    AppLanguage("pl", R.string.polish),
    AppLanguage("pt", R.string.portuguese),
    AppLanguage("id", R.string.indonesian),
    AppLanguage("hi", R.string.hindi),
    AppLanguage("ja", R.string.japanese),
    AppLanguage("ru", R.string.russian),
    AppLanguage("zh-CN", R.string.chinese_simplified),
    AppLanguage("zh-TW", R.string.chinese_traditional),
    AppLanguage("he", R.string.hebrew),
    AppLanguage("it", R.string.italian),
    AppLanguage("tr", R.string.turkish),
    AppLanguage("th", R.string.thai),
    AppLanguage("vi", R.string.vietnamese),
    AppLanguage("ko", R.string.korean),
)

fun languageDisplayNameRes(languageTag: String): Int {
    val norm = app.shift.player.data.LocaleTags.normalizeAppTag(languageTag)
    return SUPPORTED_LANGUAGES.firstOrNull {
        app.shift.player.data.LocaleTags.normalizeAppTag(it.tag) == norm
    }?.nameRes ?: R.string.english
}

/** How much of the screen the list may take before it scrolls inside the card. */
private val LANGUAGE_LIST_MAX_HEIGHT = 340.dp

/**
 * The app's alert, single-select: one active language, so tapping a row ticks
 * it, the alert goes, and the language applies.
 */
@Composable
fun AppLanguageDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Full script tag (zh-Hant / zh-Hans preserved); legacy bare "zh" reads as Simplified.
    val currentLanguage = app.shift.player.data.LocaleTags.normalizeAppTag(
        AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            ?: Locale.getDefault().toLanguageTag(),
    )

    AlertScaffold(onDismiss = onDismiss, modifier = modifier, scrollable = false) {
        AlertHeader(
            title = stringResource(R.string.app_language),
            message = stringResource(R.string.app_language_description),
        )
        val exit = LocalAlertExit.current
        // Capped and scrolled so the card stays on screen on a short phone.
        val maxListHeight = minOf(
            LANGUAGE_LIST_MAX_HEIGHT,
            (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.48f).coerceAtLeast(120.dp),
        )
        LazyColumn(
            modifier = Modifier
                .heightIn(max = maxListHeight)
                .padding(horizontal = DIALOG_PADDING),
        ) {
            itemsIndexed(SUPPORTED_LANGUAGES, key = { _, language -> language.tag }) { index, language ->
                AlertChoiceRow(
                    label = stringResource(language.nameRes),
                    detail = null,
                    checked = app.shift.player.data.LocaleTags.normalizeAppTag(language.tag) == currentLanguage,
                    onClick = {
                        val apply = {
                            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))
                            onDismiss()
                        }
                        if (exit != null) exit(apply) else apply()
                    },
                    first = index == 0,
                    last = index == SUPPORTED_LANGUAGES.lastIndex,
                )
            }
        }
        AlertButtons {
            AlertAction(label = stringResource(R.string.cancel), emphasised = false, onClick = onDismiss, closes = true)
        }
    }
}
