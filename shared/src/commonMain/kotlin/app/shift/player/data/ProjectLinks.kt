package app.shift.player.data

/** Where Shift's source and releases are. The one place to change if the repository moves. */
object ProjectLinks {
    private const val OWNER_AND_NAME = "isaiahscape/shift"

    const val REPOSITORY = "https://github.com/$OWNER_AND_NAME"
    const val LICENSE = "$REPOSITORY/blob/main/LICENSE"
    const val NOTICE = "$REPOSITORY/blob/main/NOTICE"
    const val MAINTAINERS = "$REPOSITORY/blob/main/MAINTAINERS.md"
    const val LATEST_RELEASE_API = "https://api.github.com/repos/$OWNER_AND_NAME/releases/latest"

    /** The rolling GitHub pre-release that Shift Preview checks for in-app updates. */
    const val PREVIEW_RELEASE_TAG = "preview"
    const val PREVIEW_RELEASE_API = "https://api.github.com/repos/$OWNER_AND_NAME/releases/tags/$PREVIEW_RELEASE_TAG"

    /** The last six releases, newest first, for the profile sheet's What's new. */
    const val RELEASES_API = "https://api.github.com/repos/$OWNER_AND_NAME/releases?per_page=6"
    const val RELEASES = "$REPOSITORY/releases"

    /** The app that draws the fluid lyrics background. */
    const val DIFFUSE_RELEASES = "https://github.com/isaiahscape/diffuse/releases"
}
