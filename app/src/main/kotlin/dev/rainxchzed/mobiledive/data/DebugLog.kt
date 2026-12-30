package dev.rainxchzed.mobiledive.data

import android.util.Log
import dev.rainxchzed.mobiledive.BuildConfig

object DebugLog {
    private const val TAG = "Mobiledive"

    // Screen text reaches the log in debug builds only, and the lambda never runs in release.
    inline fun screen(text: () -> String) {
        if (BuildConfig.DEBUG) write(text())
    }

    fun write(text: String) {
        if (BuildConfig.DEBUG) text.lineSequence().forEach { Log.d(TAG, it) }
    }
}
