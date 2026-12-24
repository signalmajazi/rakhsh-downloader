package ir.rakhsh.dl

/**
 * Features that need a server or a store account. They are switched off by default until
 * their services are set up; the values come from build properties so they can be turned
 * back on for a build without touching the source.
 *
 * WebDAV backup to the user's own server is not listed here: it needs no service of ours
 * and stays available.
 */
object Features {
    /** Cafe Bazaar Plus subscription (Poolakey checkout, entitlement checks). */
    val subscription: Boolean get() = BuildConfig.ENABLE_SUBSCRIPTION

    /** Upload to the companion host (server/rakhsh_host.py) and one-time 24h links. */
    val cloudHost: Boolean get() = BuildConfig.ENABLE_CLOUD_HOST

    /** Google Drive backup (OAuth sign-in + Drive redirect intent). */
    val driveBackup: Boolean get() = BuildConfig.ENABLE_DRIVE_BACKUP

    /** In-app check against the store page that asks the user to update. */
    val autoUpdate: Boolean get() = BuildConfig.ENABLE_AUTO_UPDATE
}
