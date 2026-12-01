package sg.tehhanlin.ridecompare.data.geo

import org.junit.Assert.assertEquals
import org.junit.Test

class SingaporeAddressQueryTest {

    @Test
    fun `appends Singapore when missing`() {
        assertEquals("Marina Bay Sands, Singapore", SingaporeAddressQuery.build("Marina Bay Sands"))
    }

    @Test
    fun `does not duplicate an existing Singapore suffix`() {
        assertEquals("10 Bayfront Ave, Singapore", SingaporeAddressQuery.build("10 Bayfront Ave, Singapore"))
    }

    @Test
    fun `keeps postal codes and trims trailing punctuation`() {
        assertEquals("018956, Singapore", SingaporeAddressQuery.build("018956,"))
    }
}
