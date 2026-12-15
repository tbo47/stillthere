package io.github.tbo47.stillthere.core.osm

/**
 * When the app suggests uploading the pending edits. They exist on this phone only until then:
 * a lost phone loses them, and the longer they wait, the likelier somebody else edits the same
 * POIs in the meantime. Uploading stays the user's decision, nothing is sent without a tap.
 */
object UploadReminder {
    /** More pending edits than this are suggested for upload, however young they are. */
    const val MAX_PENDING = 50

    /** Pending edits are suggested for upload once the oldest has waited longer than this. */
    const val MAX_AGE_MS = 2L * 60 * 60 * 1000

    /**
     * @param pending  how many POIs have changes that are not uploaded
     * @param oldestAt when the one that has waited longest was last changed, null when there is none
     * @param now      both in milliseconds since 1970
     */
    fun due(pending: Int, oldestAt: Long?, now: Long): Boolean {
        if (pending <= 0) return false
        return pending > MAX_PENDING || (oldestAt != null && now - oldestAt > MAX_AGE_MS)
    }
}
