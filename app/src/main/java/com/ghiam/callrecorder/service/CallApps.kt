package com.ghiam.callrecorder.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/** Các ứng dụng gọi điện phổ biến. */
object CallApps {
    private val KNOWN = mapOf(
        "com.zing.zalo" to "Zalo",
        "com.facebook.orca" to "Messenger",
        "com.facebook.mlite" to "Messenger Lite",
        "com.facebook.katana" to "Facebook",
        "com.whatsapp" to "WhatsApp",
        "com.whatsapp.w4b" to "WhatsApp Business",
        "org.telegram.messenger" to "Telegram",
        "org.thunderdog.challegram" to "Telegram X",
        "com.viber.voip" to "Viber",
        "com.skype.raider" to "Skype",
        "jp.naver.line.android" to "LINE",
        "com.google.android.apps.tachyon" to "Google Meet",
        "com.google.android.apps.meetings" to "Google Meet",
        "us.zoom.videomeetings" to "Zoom",
        "com.microsoft.teams" to "Teams",
        "com.discord" to "Discord",
        "com.instagram.android" to "Instagram",
        "com.kakao.talk" to "KakaoTalk",
        "com.tencent.mm" to "WeChat",
        "com.snapchat.android" to "Snapchat",
        "org.thoughtcrime.securesms" to "Signal",
    )

    fun isKnown(pkg: String) = pkg in KNOWN

    fun displayName(context: Context, pkg: String): String =
        KNOWN[pkg] ?: runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)

    /** Gói không phải ứng dụng gọi điện: bàn phím, launcher, systemui… */
    fun ignoredPackages(context: Context): Set<String> {
        val pm = context.packageManager
        val home = pm.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY,
        )?.activityInfo?.packageName
        return setOfNotNull(
            context.packageName,
            home,
            "android",
            "com.android.systemui",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard",
            "com.touchtype.swiftkey",
            "com.sec.android.inputmethod",
        )
    }
}
