package dev.rainxchzed.mobiledive.safety

import android.content.Context
import android.content.Intent
import android.provider.Settings
import dev.rainxchzed.mobiledive.R

class PhoneFactsReader(private val context: Context) {
    // Page names come from the phone itself, so they match its language and its maker's wording.
    fun read(): PhoneFacts {
        val packages = context.packageManager
        val settings = Intent(Settings.ACTION_SETTINGS).resolveActivity(packages)?.packageName
        val pages = protectedActions.mapNotNull { packages.resolveActivity(Intent(it), 0)?.loadLabel(packages)?.toString()?.trim() }
        return PhoneFacts(
            ownPackage = context.packageName,
            ownLabel = context.getString(R.string.app_name),
            settingsPackages = setOfNotNull(settings, "com.android.settings"),
            protectedPages = (pages + commonNames).filter { it.isNotEmpty() }.toSet(),
        )
    }

    private companion object {
        val protectedActions = listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS, Settings.ACTION_SECURITY_SETTINGS)
        val commonNames = listOf(
            "Accessibility",
            "Security",
            "Security & privacy",
            "Security and privacy",
            "Biometrics and security",
            "Installed apps and services",
            "Installed services",
            "Специальные возможности",
            "Безопасность",
            "Безопасность и конфиденциальность",
            "Биометрия и безопасность",
        )
    }
}
