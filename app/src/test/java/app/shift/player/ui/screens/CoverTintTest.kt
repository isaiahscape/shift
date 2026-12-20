package app.shift.player.ui.screens

import app.shift.player.data.model.BrowseType
import app.shift.player.data.model.DetailPage
import app.shift.player.data.model.UiState
import app.shift.player.data.settings.AppBackground
import org.junit.Assert.assertEquals
import org.junit.Test

class CoverTintTest {

    private fun page(type: BrowseType) = DetailPage(
        browseId = "page",
        title = "",
        subtitle = "",
        thumbnailUrl = null,
        songs = UiState.Success(emptyList()),
        type = type,
    )

    @Test
    fun `on a black and white background albums and artists take their cover's colour`() {
        for (type in BrowseType.entries) {
            assertEquals(type.name, true, coverTintsPage(AppBackground.COLOURFUL, page(type)))
            assertEquals(
                type.name,
                type == BrowseType.ALBUM || type == BrowseType.ARTIST,
                coverTintsPage(AppBackground.BLACK_AND_WHITE, page(type)),
            )
        }
    }
}
