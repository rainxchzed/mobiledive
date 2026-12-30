package dev.rainxchzed.mobiledive.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenTextTest {
    private fun check(expected: String, raw: String) = assertEquals(expected, SpokenText.plain(raw))

    @Test
    fun `removes emphasis and code marks`() {
        check("I turned on dark mode.", "I turned on **dark mode**.")
        check("Opening Telegram now", "_Opening_ *Telegram* `now`")
        check("old new", "~~old~~ __new__")
    }

    @Test
    fun `removes headings, lists, quotes and fences`() {
        check("Result Battery is at 80% Wi-Fi is on done", "# Result\n- Battery is at 80%\n2. Wi-Fi is on\n> done")
        check("adb devices", "```bash\nadb devices\n```")
    }

    @Test
    fun `keeps the text of links`() = check("See the docs.", "See [the docs](https://example.com/a_b).")

    @Test
    fun `leaves plain text alone`() {
        check("5 * 3 is 15, and 2*3*4 is 24", "5 * 3 is 15, and 2*3*4 is 24")
        check("Saved as my_long_name.txt", "Saved as my_long_name.txt")
        check("It is -5 degrees", "It is -5 degrees")
    }
}
