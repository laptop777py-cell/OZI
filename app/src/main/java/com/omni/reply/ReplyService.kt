package com.omni.reply

import android.app.*
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*

private val APPS = setOf(
    "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.instagram.android",
    "com.facebook.orca", "com.google.android.apps.messaging", "com.discord", "com.snapchat.android"
)
private val SENSITIVE = Regex("""\b(otp|urgent|emergency|password|pin|money|upi|bank)\b""", RegexOption.IGNORE_CASE)

class ReplyService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val jobs = mutableMapOf<String, Job>()
    private val batch = mutableMapOf<String, MutableList<String>>()
    private val history = mutableMapOf<String, MutableList<Pair<String, String>>>()
    private val sentAt = mutableMapOf<String, MutableList<Long>>()
    private val seen = LinkedHashSet<String>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val s = Store(this)
        if (!s.enabled || sbn.packageName !in APPS) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        if (style?.isGroupConversation == true || n.extras.getBoolean("android.isGroupConversation")) return
        val last = style?.messages?.lastOrNull()
        if (last != null && last.person == null) return // our own message
        val name = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = (last?.text ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: return
        val action = (n.actions?.toList().orEmpty() + Notification.WearableExtender(n).actions)
            .firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true } ?: return
        val key = sbn.key
        if (history[key]?.lastOrNull() == ("assistant" to text)) return
        if (!seen.add("$key|${last?.timestamp ?: n.`when`}|$text")) return
        if (seen.size > 200) seen.remove(seen.first())

        jobs[key]?.cancel()
        if (SENSITIVE.containsMatchIn(text)) {
            batch.remove(key)
            alert(name, text)
            s.log("Skipped, needs you: $name: $text")
            return
        }
        batch.getOrPut(key) { mutableListOf() }.add(text)
        jobs[key] = scope.launch {
            delay(4000) // merge rapid messages
            val times = sentAt.getOrPut(key) { mutableListOf() }
            times.removeAll { it < System.currentTimeMillis() - 3_600_000 }
            if (times.size >= 5) { s.log("Blocked (5 per hour): $name"); return@launch }
            val incoming = batch[key]?.joinToString("\n") ?: return@launch
            val chat = history[key].orEmpty() + ("user" to incoming)
            val reply = withContext(Dispatchers.IO) { Brain.reply(s, chat) }
            delay((2000L..6000L).random() + minOf(reply.length * 40L, 6000L))
            if (!s.enabled) return@launch
            val inputs = action.remoteInputs ?: return@launch
            val fill = Intent()
            val results = Bundle()
            inputs.forEach { results.putCharSequence(it.resultKey, reply) }
            RemoteInput.addResultsToIntent(inputs, fill, results)
            runCatching { action.actionIntent.send(this@ReplyService, 0, fill) }
                .onSuccess {
                    times.add(System.currentTimeMillis())
                    history[key] = (chat + ("assistant" to reply)).takeLast(15).toMutableList()
                    batch.remove(key)
                    s.log("Sent to $name: $reply")
                }
                .onFailure { s.log("Failed for $name: ${it.message}") }
        }
    }

    private fun alert(name: String, text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("urgent", "Needs you", NotificationManager.IMPORTANCE_HIGH))
        manager.notify(name.hashCode(), Notification.Builder(this, "urgent")
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("Reply to $name yourself").setContentText(text).build())
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}

class ToggleTile : TileService() {
    override fun onStartListening() { paint() }
    override fun onClick() { val s = Store(this); s.enabled = !s.enabled; paint() }
    private fun paint() {
        val tile = qsTile ?: return
        tile.state = if (Store(this).enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
