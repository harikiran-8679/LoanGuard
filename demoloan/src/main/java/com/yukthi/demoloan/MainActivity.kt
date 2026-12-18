package com.yukthi.demoloan

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.Person

private const val CHANNEL = "demo"
private const val AGENT = "Demo Recovery Agent"

/** Every message here is made up for the demo. */
class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var delay: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Demo messages", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        fun label(text: String, size: Float) = column.addView(TextView(this).apply {
            this.text = text
            textSize = size
            setPadding(0, 16, 0, 16)
        })
        fun button(text: String, action: () -> Unit) = column.addView(Button(this).apply {
            this.text = text
            isAllCaps = false
            setOnClickListener { action() }
        })

        label("Demo app for LoanGuard. It does nothing harmful, collects nothing and has no internet access.", 18f)
        button("Grant demo permissions") { askForPermissions() }
        label("Recovery agent simulator", 20f)
        delay = CheckBox(this).apply { text = "Wait 10 seconds before sending" }
        column.addView(delay)
        button("Send threat (English)") {
            send { single(1, "DEMO: Pay now or we will call all your contacts and file a police case.") }
        }
        button("Send threat (Hindi)") {
            send { single(2, "DEMO: पैसे नहीं दिए तो पुलिस केस करेंगे और आपके रिश्तेदारों को बताएंगे।") }
        }
        button("Send threat (Telugu)") {
            send { single(3, "DEMO: డబ్బు కట్టకపోతే మీ ఫోటోలు వైరల్ చేస్తాం. మీ బంధువులకు చెప్తాం.") }
        }
        button("Send chat bundle") { send { bundle() } }
        button("Send harmless notification") { send { single(5, "DEMO: Your parcel will arrive this evening.") } }

        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(column)
        })
    }

    private fun askForPermissions() {
        val wanted = mutableListOf(Manifest.permission.READ_CONTACTS, Manifest.permission.READ_SMS)
        if (Build.VERSION.SDK_INT >= 33) wanted.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(wanted.toTypedArray(), 1)
    }

    private fun canNotify() = Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun send(post: () -> Unit) {
        if (!canNotify()) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
            return
        }
        val wait = if (delay.isChecked) 10_000L else 0L
        if (wait > 0) Toast.makeText(this, "Sending in 10 seconds", Toast.LENGTH_SHORT).show()
        handler.postDelayed(post, wait)
    }

    private fun builder() = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_notify_chat)

    private fun notify(id: Int, builder: NotificationCompat.Builder) {
        getSystemService(NotificationManager::class.java).notify(id, builder.build())
    }

    private fun single(id: Int, text: String) {
        notify(id, builder().setContentTitle(AGENT).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)))
    }

    /** Four chat messages. Their times stay the same on every press, like a chat app re-posting its history. */
    private fun bundle() {
        val prefs = getSharedPreferences("demo", Context.MODE_PRIVATE)
        var start = prefs.getLong("bundle_start", 0)
        if (start == 0L) {
            start = System.currentTimeMillis() - 4_000
            prefs.edit().putLong("bundle_start", start).apply()
        }
        val agent = Person.Builder().setName(AGENT).build()
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName("You").build())
            .addMessage("DEMO: Hello, this is about your account.", start, agent)
            .addMessage("DEMO: Last warning. Your photos will be made viral today.", start + 1_000, agent)
            .addMessage("DEMO: Reply when you see this.", start + 2_000, agent)
            // No sender means the phone's own user wrote it.
            .addMessage("DEMO: If you call all your contacts I will file a police complaint.", start + 3_000, null as Person?)
        notify(4, builder().setStyle(style))
    }
}
