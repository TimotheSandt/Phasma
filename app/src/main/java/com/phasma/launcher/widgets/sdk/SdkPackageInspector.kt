package com.phasma.launcher.widgets.sdk

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.Signature
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.WorkerThread
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Reads what the bridge needs from PackageManager: signing certificates and the SDK service. */
@Singleton
class SdkPackageInspector @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val pm: PackageManager get() = context.packageManager

    /** Signers of [packageName], or null when it is not installed or not visible. */
    @WorkerThread
    fun readSigners(packageName: String): PackageSigners? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) readSignersV28(packageName)
        else readSignersLegacy(packageName)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    /** Exported service of [packageName] handling [SdkWidgetContract.ACTION_BIND_WIDGET], if any. */
    @WorkerThread
    fun resolveService(packageName: String): SdkServiceRef? {
        val intent = Intent(SdkWidgetContract.ACTION_BIND_WIDGET).setPackage(packageName)
        val matches: List<ResolveInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentServices(intent, 0)
        }
        val service = matches.firstNotNullOfOrNull { info ->
            info.serviceInfo?.takeIf { it.exported && it.packageName == packageName }
        } ?: return null
        return SdkServiceRef(service.packageName, service.name)
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun readSignersV28(packageName: String): PackageSigners? {
        val info = packageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val uid = info.applicationInfo?.uid ?: return null
        val signing = info.signingInfo ?: return PackageSigners(uid, emptySet())
        val current = signing.apkContentsSigners.fingerprints()
        return if (signing.hasMultipleSigners()) {
            PackageSigners(uid, current, hasMultipleSigners = true)
        } else {
            // History = current key + older keys of the lineage verified by Android (v3 rotation).
            val history = signing.signingCertificateHistory.fingerprints()
            PackageSigners(uid, current, pastSigners = history - current)
        }
    }

    // Only reached on API 26–27, where the "fake ID" flaw behind this lint check is long fixed
    // (Android 4.4); every signer returned is checked by SdkSignaturePolicy.
    @SuppressLint("PackageManagerGetSignatures")
    private fun readSignersLegacy(packageName: String): PackageSigners? {
        @Suppress("DEPRECATION")
        val info = packageInfo(packageName, PackageManager.GET_SIGNATURES)
        val uid = info.applicationInfo?.uid ?: return null
        @Suppress("DEPRECATION")
        val current = info.signatures.fingerprints()
        return PackageSigners(uid, current, hasMultipleSigners = current.size > 1)
    }

    private fun packageInfo(packageName: String, flags: Int): PackageInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, flags)
        }

    private fun Array<Signature>?.fingerprints(): Set<String> =
        orEmpty().mapTo(LinkedHashSet()) { SdkFingerprints.of(it.toByteArray()) }
}
