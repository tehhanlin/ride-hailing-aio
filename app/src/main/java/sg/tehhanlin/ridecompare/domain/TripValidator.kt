package sg.tehhanlin.ridecompare.domain

/** Why a trip form submission was rejected. Mapped to localised strings in the UI layer. */
enum class TripInputError {
    PICKUP_BLANK,
    PICKUP_TOO_SHORT,
    DROPOFF_BLANK,
    DROPOFF_TOO_SHORT,
    SAME_LOCATION,
}

data class TripValidation(
    val pickupError: TripInputError? = null,
    val dropoffError: TripInputError? = null,
) {
    val isValid: Boolean get() = pickupError == null && dropoffError == null
}

/**
 * Validates the Singapore trip form. Deliberately permissive about address shapes: users type
 * postal codes, mall names and MRT stations, and strict formatting would reject valid places.
 */
object TripValidator {
    private const val MIN_LENGTH = 3

    /** ~50 m, used only when both places were resolved to coordinates. */
    private const val SAME_POINT_METRES = 50.0

    fun validate(pickup: String, dropoff: String): TripValidation {
        val pickupError = when {
            pickup.isBlank() -> TripInputError.PICKUP_BLANK
            pickup.trim().length < MIN_LENGTH -> TripInputError.PICKUP_TOO_SHORT
            else -> null
        }
        val dropoffError = when {
            dropoff.isBlank() -> TripInputError.DROPOFF_BLANK
            dropoff.trim().length < MIN_LENGTH -> TripInputError.DROPOFF_TOO_SHORT
            else -> null
        }
        if (pickupError != null || dropoffError != null) {
            return TripValidation(pickupError, dropoffError)
        }
        val same = LocationText.normalize(pickup) == LocationText.normalize(dropoff)
        return TripValidation(dropoffError = if (same) TripInputError.SAME_LOCATION else null)
    }
}
