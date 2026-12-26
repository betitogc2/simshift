package com.simshift.autosim.switcher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import com.simshift.autosim.domain.SimSlotInfo

class SimInspector(private val context: Context) {

    private val subscriptionManager: SubscriptionManager? =
        context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager

    fun hasPhoneStatePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    fun getDefaultDataSubId(): Int {
        val standard = try {
            SubscriptionManager.getDefaultDataSubscriptionId()
        } catch (_: Exception) {
            SubscriptionManager.INVALID_SUBSCRIPTION_ID
        }
        if (standard != SubscriptionManager.INVALID_SUBSCRIPTION_ID && standard > 0) {
            return standard
        }
        // Fallback via Shizuku if available
        return ShizukuSimSwitcher.readDefaultDataSubIdOrNull(context)
            ?: SubscriptionManager.INVALID_SUBSCRIPTION_ID
    }

    @SuppressLint("MissingPermission")
    fun getActiveSims(): List<SimSlotInfo> {
        val defaultDataId = getDefaultDataSubId()

        // Prefer standard API when READ_PHONE_STATE is granted
        val sm = subscriptionManager
        if (hasPhoneStatePermission() && sm != null) {
            try {
                val infos = sm.activeSubscriptionInfoList.orEmpty()
                if (infos.isNotEmpty()) {
                    return infos
                        .sortedWith(compareBy({ it.simSlotIndex }, { it.subscriptionId }))
                        .map { info ->
                            val number = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                runCatching { sm.getPhoneNumber(info.subscriptionId) }
                                    .getOrNull()
                                    ?.takeIf { it.isNotBlank() }
                            } else {
                                @Suppress("DEPRECATION")
                                info.number?.takeIf { it.isNotBlank() }
                            }
                            SimSlotInfo(
                                subscriptionId = info.subscriptionId,
                                slotIndex = info.simSlotIndex,
                                displayName = info.displayName?.toString().orEmpty().trim(),
                                carrierName = info.carrierName?.toString().orEmpty().trim(),
                                isEmbedded = info.isEmbedded,
                                isDefaultData = info.subscriptionId == defaultDataId,
                                phoneNumber = number
                            )
                        }
                }
            } catch (_: Exception) {
                // Fall through to Shizuku inspection if available
            }
        }

        // Fallback via Shizuku if READ_PHONE_STATE isn't granted yet or returned empty
        val privileged = ShizukuSimSwitcher.readActiveSimsOrEmpty(context)
        if (privileged.isNotEmpty()) {
            return privileged.map { it.copy(isDefaultData = it.subscriptionId == defaultDataId) }
        }
        return emptyList()
    }
}
