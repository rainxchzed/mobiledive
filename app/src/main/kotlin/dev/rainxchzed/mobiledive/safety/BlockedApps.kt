package dev.rainxchzed.mobiledive.safety

object BlockedApps {
    // Permission dialogs and accessibility pages could hand the agent more power, so nobody can unblock them.
    private val always = setOf(
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.samsung.android.permissioncontroller",
        "com.samsung.accessibility",
        "com.miui.securitycenter",
        "com.lbe.security.miui",
        "com.coloros.safecenter",
        "com.huawei.systemmanager",
    )

    private val known = setOf(
        "com.google.android.apps.walletnfcrel",
        "com.google.android.apps.authenticator2",
        "com.azure.authenticator",
        "com.authy.authy",
        "com.samsung.android.spay",
        "com.samsung.android.spaymini",
        "com.samsung.android.samsungpass",
        "com.samsung.android.samsungpassautofill",
        "com.paypal.android.p2pmobile",
        "com.venmo",
        "com.squareup.cash",
        "com.zellepay.zelle",
        "com.revolut.revolut",
        "com.transferwise.android",
        "co.uk.getmondo",
        "de.number26.android",
        "com.eg.android.AlipayGphone",
        "com.chase.sig.android",
        "com.wf.wellsfargomobile",
        "com.infonow.bofa",
        "com.konylabs.capitalone",
        "com.citi.citimobile",
        "ru.sberbankmobile",
        "com.idamob.tinkoff.android",
        "ru.vtb24.mobilebanking.android",
        "ru.alfabank.mobile.android",
        "ru.nspk.mirpay",
        "ru.yoo.money",
        "ru.mw",
        "kz.kaspi.mobile",
        "uz.dida.payme",
        "com.tune.milliy",
        "air.com.ssdsoftwaresolutions.clickuz",
        "com.x8bit.bitwarden",
        "com.lastpass.lpandroid",
        "com.dashlane",
        "com.agilebits.onepassword",
        "com.onepassword.android",
        "keepass2android.keepass2android",
        "com.kunzisoft.keepass.libre",
        "proton.android.pass",
        "com.binance.dev",
        "com.coinbase.android",
        "org.toshi",
        "com.wallet.crypto.trustapp",
        "io.metamask",
    )

    private val packageHints = listOf("bank", "wallet", "authenticator", "passwordmanager", "keepass")
    private val labelHints = RiskyWords(
        listOf("bank", "banking", "wallet", "authenticator", "password*", "банк", "кошелек", "парол*", "аутентификатор"),
    )

    fun isAlwaysBlocked(packageName: String, ownPackage: String) = packageName == ownPackage || packageName in always

    // Best guess for banking, payment and password apps. The owner can change it for every app.
    fun isBlockedByDefault(packageName: String, label: String): Boolean =
        packageName in known ||
            packageHints.any { it in packageName.lowercase() } ||
            labelHints.find(label).isNotEmpty()
}
