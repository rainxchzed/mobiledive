package dev.rainxchzed.mobiledive.safety

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockedAppsTest {
    private val own = "dev.rainxchzed.mobiledive"

    @Test
    fun `banking, payment and password apps start out blocked`() {
        val rules = SafetyRules()
        assertTrue(rules.blocks("com.x8bit.bitwarden", "Bitwarden"))
        assertTrue(rules.blocks("com.example.mybank", "Example"))
        assertTrue(rules.blocks("com.example.app", "Мой Банк"))
        assertTrue(rules.blocks("com.example.app", "Password Safe"))
        assertFalse(rules.blocks("org.telegram.messenger", "Telegram"))
        assertFalse(rules.blocks("com.android.settings", "Settings"))
    }

    @Test
    fun `the owner decides both ways`() {
        val rules = SafetyRules(blocked = setOf("org.telegram.messenger"), unblocked = setOf("com.x8bit.bitwarden"))
        assertTrue(rules.blocks("org.telegram.messenger", "Telegram"))
        assertFalse(rules.blocks("com.x8bit.bitwarden", "Bitwarden"))
    }

    @Test
    fun `nobody can unblock this app, permission dialogs or accessibility settings`() {
        listOf(own, "com.google.android.permissioncontroller", "com.samsung.accessibility")
            .forEach { assertTrue(it, BlockedApps.isAlwaysBlocked(it, own)) }
        assertFalse(BlockedApps.isAlwaysBlocked("com.android.settings", own))
    }
}
