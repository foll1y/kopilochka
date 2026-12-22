package com.kopilochka.app.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.kopilochka.app.data.local.dao.AccountDao
import com.kopilochka.app.data.preferences.UserPreferencesRepository
import com.kopilochka.app.domain.parser.KnownPackages
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class KopilochkaNotificationListenerService : NotificationListenerService() {

    @Inject lateinit var notificationProcessor: NotificationProcessor
    @Inject lateinit var accountDao: AccountDao
    @Inject lateinit var prefsRepo: UserPreferencesRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        // Scan active notifications once upon connect so pushes arrived just before connect aren't missed
        serviceScope.launch {
            runCatching { activeNotifications?.toList().orEmpty() }
                .getOrDefault(emptyList())
                .forEach { handleStatusBarNotification(it) }
        }
    }

    override fun onListenerDisconnected() {
        _isConnected.value = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusBar = sbn ?: return
        serviceScope.launch {
            handleStatusBarNotification(statusBar)
        }
    }

    private suspend fun handleStatusBarNotification(statusBar: StatusBarNotification) {
        val pkg = statusBar.packageName ?: return
        if (pkg == applicationContext.packageName) return

        val notification = statusBar.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val trackedPackages = buildTrackedPackageSet()
        if (!isPackageTracked(pkg, trackedPackages)) return

        val extras = notification.extras ?: return
        val titleBig = extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim()
        val normalTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
        val title = titleBig?.takeIf { it.isNotEmpty() } ?: normalTitle.orEmpty()

        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .orEmpty()

        val appLabel = resolveAppLabel(pkg)

        if (textLines.isNotEmpty()) {
            // InboxStyle grouped push: process each line independently with a 24h dedup window
            // so Android re-emitting older lines in the group doesn't duplicate transactions
            textLines.forEachIndexed { idx, line ->
                notificationProcessor.process(
                    packageName = pkg,
                    appLabel = appLabel,
                    title = title,
                    text = line,
                    postTime = statusBar.postTime + idx,
                    dedupWindowMs = NotificationProcessor.INBOX_STYLE_DEDUP_WINDOW_MS
                )
            }
            return
        }

        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()
        val summaryText = extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()?.trim()

        val primaryBody = bigText?.takeIf { it.isNotEmpty() } ?: normalText.orEmpty()
        val text = buildString {
            append(primaryBody)
            if (!subText.isNullOrEmpty() && !primaryBody.contains(subText)) {
                if (isNotEmpty()) append('\n')
                append(subText)
            }
            if (!summaryText.isNullOrEmpty() && !primaryBody.contains(summaryText) && summaryText != subText) {
                if (isNotEmpty()) append('\n')
                append(summaryText)
            }
        }.trim()

        if (title.isEmpty() && text.isEmpty()) return

        notificationProcessor.process(
            packageName = pkg,
            appLabel = appLabel,
            title = title,
            text = text,
            postTime = statusBar.postTime
        )
    }

    private suspend fun buildTrackedPackageSet(): Set<String> = buildSet {
        accountDao.getActive()
            .filter { it.isEnabled }
            .forEach { acc ->
                acc.packageName?.takeIf { it.isNotBlank() }?.let { add(it.lowercase()) }
                KnownPackages.allKnownAliasesFor(acc.id).forEach { add(it.lowercase()) }
            }
        prefsRepo.current().extraTrackedPackages.forEach { add(it.lowercase()) }
    }

    private fun isPackageTracked(packageName: String, trackedSet: Set<String>): Boolean {
        val lower = packageName.lowercase()
        if (lower in trackedSet) return true
        val group = KnownPackages.groupForPackage(lower) ?: return false
        return group.aliases.any { it.lowercase() in trackedSet }
    }

    private fun resolveAppLabel(packageName: String): String {
        return runCatching {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrDefault(packageName)
    }

    override fun onDestroy() {
        _isConnected.value = false
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun isNotificationAccessEnabled(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val component = ComponentName(context, KopilochkaNotificationListenerService::class.java)
            return enabledListeners.contains(component.flattenToString()) ||
                enabledListeners.contains(component.flattenToShortString())
        }
    }
}
