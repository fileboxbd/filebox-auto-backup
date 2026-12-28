package shop.fileboxbd.autobackup.core.format

import org.junit.Assert.assertEquals
import org.junit.Test

class BanglaFormatTest {
    @Test fun count() = assertEquals("১২,৪৮০টি", BanglaFormat.count(12480))
    @Test fun smallNumber() = assertEquals("৩৮৬", BanglaFormat.number(386))
    @Test fun sizeWhole() = assertEquals("৪৩ GB", BanglaFormat.size(43L * 1024 * 1024 * 1024))
    @Test fun sizeDecimal() = assertEquals("২১.৬ GB", BanglaFormat.size((21.6 * 1024 * 1024 * 1024).toLong()))
    @Test fun megabytes() = assertEquals("৩৪ MB", BanglaFormat.size(34L * 1024 * 1024))
    @Test fun percent() = assertEquals("৬৭%", BanglaFormat.percent(67))
}
