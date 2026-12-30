package dev.rainxchzed.mobiledive.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.rainxchzed.mobiledive.agent.AgentAction
import dev.rainxchzed.mobiledive.agent.AgentRunner
import dev.rainxchzed.mobiledive.agent.GlobalKey
import dev.rainxchzed.mobiledive.agent.ScrollDirection
import dev.rainxchzed.mobiledive.ui.debug.DebugRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

// Guarded by the DUMP permission, which adb holds and ordinary apps cannot get.
class DebugCommandReceiver : BroadcastReceiver(), KoinComponent {
    private val runner: DebugRunner by inject()
    private val agent: AgentRunner by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                run(intent)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun run(intent: Intent) {
        val on = intent.getStringExtra("on").orEmpty()
        val text = intent.getStringExtra("text").orEmpty()
        val command = intent.getStringExtra("do") ?: "snapshot"
        when (command) {
            "snapshot" -> runner.snapshot()
            "run" -> agent.start(text)
            "correct" -> agent.correct(text)
            "tap" -> runner.run(on) { AgentAction.Tap(it) }
            "long_press" -> runner.run(on) { AgentAction.LongPress(it) }
            "type" -> runner.run(on) { AgentAction.Type(it, text) }
            "submit" -> runner.run(on) { AgentAction.Type(it, text, submit = true) }
            "scroll" -> runner.run(on) { AgentAction.Scroll(it, ScrollDirection.valueOf(text.uppercase())) }
            "open_app" -> runner.run(on) { AgentAction.OpenApp(on) }
            else -> runner.run(on) { AgentAction.Press(GlobalKey.valueOf(command.uppercase())) }
        }
    }
}
