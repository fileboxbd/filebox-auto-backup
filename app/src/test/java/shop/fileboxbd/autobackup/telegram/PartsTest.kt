package shop.fileboxbd.autobackup.telegram

import org.junit.Assert.assertEquals
import org.junit.Test

class PartsTest {
    private val mib = 1024L * 1024

    @Test fun smallFileIsOnePart() = assertEquals(1, Parts.count(10 * mib))
    @Test fun exactly512IsOnePart() = assertEquals(1, Parts.count(512 * mib))
    @Test fun file600IsTwoParts() = assertEquals(2, Parts.count(600 * mib))
    @Test fun threeGbIsSixParts() = assertEquals(6, Parts.count(3L * 1024 * mib))

    @Test fun secondPartRange() {
        val r = Parts.range(1, 600 * mib)
        assertEquals(512 * mib, r.first)
        assertEquals(600 * mib - 1, r.last)
    }
}
