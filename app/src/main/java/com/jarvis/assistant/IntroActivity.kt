package com.jarvis.assistant

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.VideoView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Muncul setelah "wake up Jarvis": memutar video intro berulang. Saat layar disentuh, video dan suaranya
 * memudar perlahan (outro), lalu layar ditutup dan JarvisService menyapa "Good day for you, Mr.".
 */
class IntroActivity : AppCompatActivity() {

    private lateinit var video: VideoView
    private lateinit var hint: TextView
    private var player: MediaPlayer? = null
    private var outro = false
    private var signalled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_intro)
        hideSystemBars()

        video = findViewById(R.id.introVideo)
        hint = findViewById(R.id.introHint)
        findViewById<View>(R.id.introRoot).setOnClickListener { startOutro() } // untuk TalkBack (ketuk dua kali)

        video.setVideoURI(Uri.parse("android.resource://$packageName/${R.raw.jarvis_intro}"))
        video.setOnPreparedListener { mp ->
            player = mp
            mp.isLooping = true
        }
        video.setOnErrorListener { _, _, _ ->
            startOutro()
            true
        }
        video.start()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                signal(JarvisService.ACTION_INTRO_CANCEL)
            }
        })
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_UP) startOutro()
        return true
    }

    /** Memudarkan gambar dan suara selama [OUTRO_MS], lalu memberi tahu service. */
    private fun startOutro() {
        if (outro) return
        outro = true
        ValueAnimator.ofFloat(1f, 0f).apply {
            duration = OUTRO_MS
            addUpdateListener {
                val f = it.animatedValue as Float
                video.alpha = f
                hint.alpha = f
                try {
                    player?.setVolume(f, f)
                } catch (_: Exception) {
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    signal(JarvisService.ACTION_INTRO_DONE)
                }
            })
            start()
        }
    }

    private fun signal(action: String) {
        if (signalled) return
        signalled = true
        try {
            startService(Intent(this, JarvisService::class.java).setAction(action))
        } catch (_: Exception) {
        }
        finish()
    }

    /** Pengguna menekan Home atau layar mati sebelum selesai: batalkan agar Jarvis kembali menunggu. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) signal(JarvisService.ACTION_INTRO_CANCEL)
    }

    override fun onDestroy() {
        video.stopPlayback()
        super.onDestroy()
    }

    companion object {
        private const val OUTRO_MS = 2000L
    }
}
