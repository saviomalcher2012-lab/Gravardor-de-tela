package com.example.gravador

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import android.widget.*

class RecorderService : Service() {
    private var projection: MediaProjection? = null
    private var recorder: MediaRecorder? = null
    private var wm: WindowManager? = null
    private var box: LinearLayout? = null
    private var timeView: TextView? = null
    private var seconds = 0
    private var paused = false
    private var stopped = false
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (!paused) seconds++
            timeView?.text = String.format("%02d:%02d", seconds / 60, seconds % 60)
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ch = NotificationChannel("rec", "Gravacao", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        val n = Notification.Builder(this, "rec")
            .setContentTitle("Gravando a tela")
            .setSmallIcon(android.R.drawable.ic_media_play).build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        val code = intent!!.getIntExtra("code", 0)
        val data = intent.getParcelableExtra<Intent>("data")!!
        val m = getSystemService(MediaProjectionManager::class.java)
        projection = m.getMediaProjection(code, data)
        projection!!.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopAll() }
        }, handler)
        startRecording()
        showOverlay()
        return START_NOT_STICKY
    }

    private fun startRecording() {
        val dm = resources.displayMetrics
        val w = dm.widthPixels and 1.inv()
        val h = dm.heightPixels and 1.inv()
        val file = java.io.File(getExternalFilesDir(Environment.DIRECTORY_MOVIES),
            "gravacao_${System.currentTimeMillis()}.mp4")
        recorder = MediaRecorder(this).apply {
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setVideoSize(w, h)
            setVideoFrameRate(30)
            setVideoEncodingBitRate(8_000_000)
            setOutputFile(file.absolutePath)
            prepare()
        }
        projection!!.createVirtualDisplay("rec", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            recorder!!.surface, null, null)
        recorder!!.start()
    }

    private fun showOverlay() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xCC000000.toInt())
            setPadding(16, 8, 16, 8)
        }
        timeView = TextView(this).apply { text = "00:00"; setTextColor(0xFFFFFFFF.toInt()) }
        val pause = Button(this).apply { text = "II" }
        pause.setOnClickListener {
            if (paused){
                recorder?.resume(); paused = false; pause.text = "II"
            } else {
                recorder?.pause(); paused = true; pause.text = ">"
            }
        }
        val stop = Button(this).apply { text = "X" }
        stop.setOnClickListener { stopAll() }
        box!!.addView(timeView); box!!.addView(pause); box!!.addView(stop)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.END
        wm!!.addView(box, lp)
        handler.postDelayed(tick, 1000)
    }

    private fun stopAll() {
        if (stopped) return
        stopped = true
        handler.removeCallbacks(tick)
        try { recorder?.stop() } catch (e: Exception) {}
        recorder?.release()
        projection?.stop()
        try { wm?.removeView(box) } catch (e: Exception) {}
        stopSelf()
    }

    override fun onDestroy() { stopAll(); super.onDestroy() }
}
