package com.vyro.live

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.IBinder
import android.text.InputType
import android.widget.*
import com.pedro.common.ConnectChecker
import com.pedro.encoder.input.sources.audio.MixAudioSource
import com.pedro.encoder.input.sources.video.ScreenSource
import com.pedro.library.generic.GenericStream

class MainActivity : Activity() {
    private lateinit var key: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        key = EditText(this).apply {
            hint = "Stream key YouTube"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val start = Button(this).apply { text = "Mulai Live"; setOnClickListener { begin() } }
        val stop = Button(this).apply {
            text = "Stop"
            setOnClickListener { stopService(Intent(this@MainActivity, LiveService::class.java)) }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 160, 48, 48)
            addView(key); addView(start); addView(stop)
        })
    }

    private fun begin() {
        if (key.text.isBlank()) { key.error = "Isi dulu"; return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, "android.permission.POST_NOTIFICATIONS"), 1)
            return
        }
        val manager = getSystemService(MediaProjectionManager::class.java)
        startActivityForResult(manager.createScreenCaptureIntent(), 2)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != 2 || resultCode != RESULT_OK || data == null) return
        startForegroundService(Intent(this, LiveService::class.java)
            .putExtra("code", resultCode).putExtra("data", data)
            .putExtra("key", key.text.toString().trim()))
    }
}

class LiveService : Service(), ConnectChecker {
    private var stream: GenericStream? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || stream != null) return START_NOT_STICKY
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("live", "Live", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, Notification.Builder(this, "live")
            .setContentTitle("VYRO sedang live").setSmallIcon(android.R.drawable.presence_video_online).build())
        try {
            @Suppress("DEPRECATION")
            val data = intent.getParcelableExtra<Intent>("data")!!
            val projection = getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(intent.getIntExtra("code", 0), data)!!
            val s = GenericStream(applicationContext, this,
                ScreenSource(applicationContext, projection), MixAudioSource(projection))
            stream = s
            s.getGlInterface().setForceRender(true, 30)
            check(s.prepareVideo(1280, 720, 4_000_000, 30) &&
                s.prepareAudio(44100, true, 128_000, true, true)) { "Encoder tidak mendukung" }
            s.startStream("rtmps://a.rtmps.youtube.com:443/live2/" + intent.getStringExtra("key"))
        } catch (e: Exception) {
            say("Gagal: ${e.message}")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun say(text: String) = mainExecutor.execute {
        Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        stream?.release()
        stream = null
        super.onDestroy()
    }

    override fun onConnectionStarted(url: String) {}
    override fun onConnectionSuccess() { say("Tersambung ke YouTube") }
    override fun onConnectionFailed(reason: String) { say("Koneksi gagal: $reason"); stopSelf() }
    override fun onDisconnect() { say("Live berhenti") }
    override fun onAuthError() { say("Stream key ditolak") }
    override fun onAuthSuccess() {}
}
