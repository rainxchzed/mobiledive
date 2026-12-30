package dev.rainxchzed.mobiledev.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.rainxchzed.mobiledev.accessibility.ScreenReader
import dev.rainxchzed.mobiledev.data.DebugLog
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

// Guarded by the DUMP permission, which adb holds and ordinary apps cannot get.
class DebugCommandReceiver : BroadcastReceiver(), KoinComponent {
    private val reader: ScreenReader by inject()

    override fun onReceive(context: Context, intent: Intent) {
        DebugLog.write(reader.capture()?.text ?: "Service is off")
    }
}
