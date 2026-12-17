package io.github.tbo47.stillthere.data

/** What still keeps the app from getting an exact position. One thing at a time, in this order. */
enum class GpsNeed {
    /** The app may not use the position at all. */
    PERMISSION,

    /** Only the approximate position is allowed, which says nothing about the shop next door. */
    PRECISE,

    /** It is allowed, but the location is switched off for the whole phone. */
    SWITCH;

    companion object {
        /**
         * @param fine   the precise position is allowed
         * @param coarse the approximate one is
         * @param on     the phone's own location switch
         * @return null when nothing is missing
         */
        fun of(fine: Boolean, coarse: Boolean, on: Boolean): GpsNeed? = when {
            !fine && !coarse -> PERMISSION
            !fine -> PRECISE
            !on -> SWITCH
            else -> null
        }
    }
}
