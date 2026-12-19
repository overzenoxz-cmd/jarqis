package com.jarvis.assistant

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat

/**
 * Layar verifikasi: sidik jari / wajah (biometrik sistem Android) dengan cadangan password.
 * Jika dibuka dengan [EXTRA_TARGET], aplikasi tujuan dibuka setelah verifikasi berhasil.
 */
class LockActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TARGET = "target_package"
    }

    private lateinit var input: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_lock)

        if (!SecurityManager.hasPassword(this)) {
            success()
            return
        }

        input = findViewById(R.id.lockPassword)
        findViewById<Button>(R.id.lockSubmit).setOnClickListener {
            if (SecurityManager.verifyPassword(this, input.text.toString())) {
                success()
            } else {
                input.error = getString(R.string.wrong_password)
                input.text.clear()
            }
        }
        findViewById<Button>(R.id.lockBiometric).setOnClickListener { showBiometric() }

        if (Prefs.biometricEnabled(this)) showBiometric()
    }

    private fun showBiometric() {
        val allowed = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK
        if (BiometricManager.from(this).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) return

        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    success()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.verify_title))
            .setNegativeButtonText(getString(R.string.use_password))
            .setAllowedAuthenticators(allowed)
            .build()
        prompt.authenticate(info)
    }

    private fun success() {
        Session.unlock()
        intent.getStringExtra(EXTRA_TARGET)?.let { pkg ->
            packageManager.getLaunchIntentForPackage(pkg)?.let {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(it)
            }
        }
        setResult(RESULT_OK)
        finish()
    }
}
