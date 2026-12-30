package dev.rainxchzed.mobiledive.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.ContactsContract.Contacts
import androidx.core.content.ContextCompat
import dev.rainxchzed.mobiledive.data.InstalledApps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

// Names the owner is likely to say. They go to the speech recognizer of the phone and nowhere else.
class SpokenNames(private val context: Context, private val apps: InstalledApps, private val scope: CoroutineScope) {
    @Volatile
    var current: List<String> = emptyList()
        private set

    fun refresh() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        scope.launch(Dispatchers.IO) {
            current = (apps.launchable().map { it.label } + contacts()).distinct().take(MAX_NAMES)
        }
    }

    private fun contacts(): List<String> {
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
        if (allowed != PackageManager.PERMISSION_GRANTED) return emptyList()
        val name = Contacts.DISPLAY_NAME_PRIMARY
        return context.contentResolver.query(Contacts.CONTENT_URI, arrayOf(name), null, null, "${Contacts.STARRED} DESC, $name")
            ?.use { rows -> buildList { while (rows.moveToNext()) rows.getString(0)?.let(::add) } }
            .orEmpty()
    }

    private companion object {
        // All names travel in one message to the recognizer, and Android limits its size.
        const val MAX_NAMES = 1_000
    }
}
