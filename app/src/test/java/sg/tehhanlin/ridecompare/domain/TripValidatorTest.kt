package sg.tehhanlin.ridecompare.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripValidatorTest {

    @Test
    fun `blank pickup is rejected`() {
        val result = TripValidator.validate("   ", "Changi Airport")

        assertEquals(TripInputError.PICKUP_BLANK, result.pickupError)
        assertNull(result.dropoffError)
        assertFalse(result.isValid)
    }

    @Test
    fun `blank destination is rejected`() {
        val result = TripValidator.validate("Marina Bay Sands", "")

        assertNull(result.pickupError)
        assertEquals(TripInputError.DROPOFF_BLANK, result.dropoffError)
    }

    @Test
    fun `too short input is rejected`() {
        val result = TripValidator.validate("MB", "Changi Airport")

        assertEquals(TripInputError.PICKUP_TOO_SHORT, result.pickupError)
    }

    @Test
    fun `identical places are rejected regardless of case and Singapore suffix`() {
        val result = TripValidator.validate("Marina Bay Sands", "  marina bay sands, SINGAPORE ")

        assertEquals(TripInputError.SAME_LOCATION, result.dropoffError)
        assertFalse(result.isValid)
    }

    @Test
    fun `different places are accepted`() {
        val result = TripValidator.validate("Marina Bay Sands", "Changi Airport")

        assertTrue(result.isValid)
        assertNull(result.pickupError)
        assertNull(result.dropoffError)
    }

    @Test
    fun `postal code destination is accepted`() {
        val result = TripValidator.validate("10 Bayfront Ave", "018956")

        assertTrue(result.isValid)
    }

    @Test
    fun `location normalisation collapses whitespace and punctuation`() {
        assertEquals("orchard road", LocationText.normalize("  Orchard   Road, Singapore "))
        assertEquals("10 bayfront ave", LocationText.normalize("10 Bayfront Ave."))
    }
}
