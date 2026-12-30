package dev.rainxchzed.mobiledive.ui.pill

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import dev.rainxchzed.mobiledive.accessibility.AccessibilityConnection
import dev.rainxchzed.mobiledive.agent.AgentOutcome
import dev.rainxchzed.mobiledive.agent.Limit
import dev.rainxchzed.mobiledive.data.SettingsRepository
import dev.rainxchzed.mobiledive.ui.common.text
import dev.rainxchzed.mobiledive.voice.NotificationSounds
import dev.rainxchzed.mobiledive.voice.OwnerPhone
import dev.rainxchzed.mobiledive.voice.SpokenNames
import kotlinx.coroutines.flow.first

class AndroidOwnerPhone(
    private val context: Context,
    private val settings: SettingsRepository,
    private val connection: AccessibilityConnection,
    private val names: SpokenNames,
    private val sounds: NotificationSounds,
) : OwnerPhone {
    override fun onConversationStart() {
        names.refresh()
        sounds.mute()
    }

    override fun onConversationEnd() = sounds.restore()

    override suspend fun language(): String = settings.voice.first().locale().toLanguageTag()

    override fun now(): Long = SystemClock.uptimeMillis()

    override fun lastTouchAt(): Long = connection.lastTouchAt

    override fun isAwake(): Boolean = context.getSystemService(PowerManager::class.java).isInteractive &&
        !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    override fun textOf(outcome: AgentOutcome): String = outcome.text(context.resources)

    override fun textOf(limit: Limit): String = limit.text(context.resources)
}
