package com.jarvis.assistant

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatRadioButton
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat

class SettingsActivity : AppCompatActivity() {

    /** Satu baris izin: judul, penjelasan, cara memeriksa status, dan aksi tombol. */
    private class PermRow(
        val title: Int,
        val desc: Int,
        val granted: () -> Boolean,
        val action: () -> Unit
    ) {
        lateinit var status: TextView
    }

    private val rows = mutableListOf<PermRow>()

    private val contactsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshStatus() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val oldPassword = findViewById<EditText>(R.id.setOldPassword)
        val password = findViewById<EditText>(R.id.setPassword)
        val password2 = findViewById<EditText>(R.id.setPassword2)
        val swLock = findViewById<SwitchCompat>(R.id.swLockUi)
        val swBio = findViewById<SwitchCompat>(R.id.swBiometric)

        val greetName = findViewById<EditText>(R.id.setGreetName)
        greetName.setText(Prefs.greetName(this))
        swLock.isChecked = Prefs.lockUiEnabled(this)
        swBio.isChecked = Prefs.biometricEnabled(this)

        buildPermissionRows()
        val msgGroup = buildMsgAppGroup()

        findViewById<Button>(R.id.btnSave).setOnClickListener {
            val newPw = password.text.toString()
            if (newPw.isNotEmpty()) {
                if (SecurityManager.hasPassword(this) &&
                    !SecurityManager.verifyPassword(this, oldPassword.text.toString())
                ) {
                    oldPassword.error = getString(R.string.old_password_wrong)
                    oldPassword.requestFocus()
                    return@setOnClickListener
                }
                if (newPw.length < 6) {
                    password.error = getString(R.string.password_short)
                    password.requestFocus()
                    return@setOnClickListener
                }
                if (newPw != password2.text.toString()) {
                    password2.error = getString(R.string.password_mismatch)
                    password2.requestFocus()
                    return@setOnClickListener
                }
                SecurityManager.setPassword(this, newPw)
            }
            if (swLock.isChecked && !SecurityManager.hasPassword(this)) {
                swLock.isChecked = false
                password.error = getString(R.string.set_password_first)
                password.requestFocus()
                return@setOnClickListener
            }

            (msgGroup.findViewById<View>(msgGroup.checkedRadioButtonId)?.tag as? String)
                ?.let { Prefs.setMsgApp(this, it) }
            Prefs.setGreetName(this, greetName.text.toString())
            Prefs.setLockUiEnabled(this, swLock.isChecked)
            Prefs.setBiometricEnabled(this, swBio.isChecked)
            toast(getString(R.string.settings_saved))
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    /** Pilihan aplikasi kirim bawaan sebagai radio; nilai disimpan di tag tiap tombol. */
    private fun buildMsgAppGroup(): RadioGroup {
        val group = findViewById<RadioGroup>(R.id.msgAppGroup)
        val options = listOf(
            "wa" to R.string.app_wa, "wab" to R.string.app_wab, "messenger" to R.string.app_messenger,
            "discord" to R.string.app_discord, "sms" to R.string.app_sms
        )
        val current = Prefs.msgApp(this)
        val minH = (48 * resources.displayMetrics.density).toInt()
        for ((key, label) in options) {
            val rb = AppCompatRadioButton(this)
            rb.id = View.generateViewId()
            rb.tag = key
            rb.setText(label)
            rb.minHeight = minH
            rb.setTextAppearance(R.style.TextAppearance_Jarvis_Body)
            group.addView(rb)
            if (key == current) group.check(rb.id)
        }
        if (group.checkedRadioButtonId == View.NO_ID) group.check(group.getChildAt(0).id)
        return group
    }

    private fun buildPermissionRows() {
        rows.clear()
        rows.add(
            PermRow(R.string.perm_overlay, R.string.perm_overlay_desc, { Settings.canDrawOverlays(this) }) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        )
        rows.add(
            PermRow(R.string.perm_access, R.string.perm_access_desc, { JarvisAccessibilityService.instance != null }) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        )
        rows.add(
            PermRow(
                R.string.perm_contacts, R.string.perm_contacts_desc,
                { ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED }
            ) { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) }
        )
        rows.add(
            PermRow(R.string.perm_write, R.string.perm_write_desc, { Settings.System.canWrite(this) }) {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            }
        )
        rows.add(
            PermRow(
                R.string.perm_dnd, R.string.perm_dnd_desc,
                { getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted }
            ) { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        )

        val container = findViewById<LinearLayout>(R.id.permContainer)
        container.removeAllViews()
        for (r in rows) {
            val v: View = layoutInflater.inflate(R.layout.item_perm, container, false)
            v.findViewById<TextView>(R.id.permTitle).setText(r.title)
            v.findViewById<TextView>(R.id.permDesc).setText(r.desc)
            r.status = v.findViewById(R.id.permStatus)
            v.findViewById<Button>(R.id.permButton).setOnClickListener { r.action() }
            container.addView(v)
        }
    }

    /** Status izin ditulis dengan teks ("✓ Aktif" / "Belum aktif"), bukan hanya warna. */
    private fun refreshStatus() {
        for (r in rows) {
            val on = r.granted()
            r.status.text = getString(if (on) R.string.perm_on else R.string.perm_off)
            r.status.setTextColor(
                ContextCompat.getColor(this, if (on) R.color.jarvis_success else R.color.jarvis_text_muted)
            )
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
