package app.duesup

import app.duesup.data.Balance
import app.duesup.data.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test fun parsesAmounts() {
        assertEquals(123450L, Money.parse("1,234.5"))
        assertEquals(100L, Money.parse("₹1"))
        assertEquals(5L, Money.parse("0.05"))
        assertNull(Money.parse(""))
        assertNull(Money.parse("0"))
        assertNull(Money.parse("-5"))
        assertNull(Money.parse("1.234"))
        assertNull(Money.parse("abc"))
    }

    @Test fun plainRoundTrips() {
        assertEquals("1234.5", Money.plain(123450))
        assertEquals("12", Money.plain(1200))
        assertEquals(123450L, Money.parse(Money.plain(123450)))
    }

    @Test fun balanceEffect() {
        // b owes a: a giving increases it, b giving decreases it
        assertEquals(500L, Balance.effect("a", 500))
        assertEquals(-500L, Balance.effect("b", 500))
        // edit 500 given by a into 300 given by b
        assertEquals(-800L, Balance.effect("b", 300) - Balance.effect("a", 500))
    }

    @Test fun halfSplit() {
        assertEquals(50000L, Money.half(100000))
        assertEquals(50L, Money.half(101))
    }
}
