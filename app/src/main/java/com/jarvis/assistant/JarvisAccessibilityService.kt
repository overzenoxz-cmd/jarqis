package com.jarvis.assistant

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Dipakai hanya saat ada perintah suara: tombol navigasi (beranda, kembali, terbaru, notifikasi, kunci layar,
 * tangkapan layar) dan mengetik/mengedit di kolom teks yang sedang aktif.
 * Layanan ini tidak menyimpan atau mengirim isi layar ke mana pun.
 */
class JarvisAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: JarvisAccessibilityService? = null
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    fun global(action: Int): Boolean = performGlobalAction(action)

    fun goHome() {
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    // ---------------- Kolom teks ----------------

    private fun input(): AccessibilityNodeInfo? =
        rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)

    private fun textOf(n: AccessibilityNodeInfo): String =
        if (n.isShowingHintText) "" else n.text?.toString().orEmpty()

    private fun setText(n: AccessibilityNodeInfo, text: String, cursor: Int): Boolean {
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        select(n, cursor, cursor)
        return true
    }

    private fun select(n: AccessibilityNodeInfo, start: Int, end: Int): Boolean {
        val args = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
        }
        return n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
    }

    private fun cursorOf(n: AccessibilityNodeInfo, len: Int): Pair<Int, Int> {
        val s = n.textSelectionStart
        val e = n.textSelectionEnd
        return if (s in 0..len && e in 0..len) Pair(minOf(s, e), maxOf(s, e)) else Pair(len, len)
    }

    /** Menyisipkan [text] di posisi kursor (atau di akhir jika [atEnd]). */
    fun insert(text: String, atEnd: Boolean): Boolean {
        val n = input() ?: return false
        val cur = textOf(n)
        val (s, e) = if (atEnd) Pair(cur.length, cur.length) else cursorOf(n, cur.length)
        return setText(n, cur.substring(0, s) + text + cur.substring(e), s + text.length)
    }

    /** Menghapus ke belakang dari kursor: "char", "word", atau "line". */
    fun deleteBack(unit: String): Boolean {
        val n = input() ?: return false
        val cur = textOf(n)
        val (s, e) = cursorOf(n, cur.length)
        if (e > s) return setText(n, cur.substring(0, s) + cur.substring(e), s)
        if (s == 0) return true
        val before = cur.substring(0, s)
        val cut = when (unit) {
            "word" -> {
                val trimmed = before.trimEnd()
                trimmed.lastIndexOf(' ') + 1
            }
            "line" -> before.lastIndexOf('\n') + 1
            else -> s - 1
        }
        return setText(n, cur.substring(0, cut) + cur.substring(s), cut)
    }

    fun clearField(): Boolean {
        val n = input() ?: return false
        return setText(n, "", 0)
    }

    fun selectAll(): Boolean {
        val n = input() ?: return false
        return select(n, 0, textOf(n).length)
    }

    fun cursorTo(start: Boolean): Boolean {
        val n = input() ?: return false
        val p = if (start) 0 else textOf(n).length
        return select(n, p, p)
    }

    /** Salin / potong / tempel memakai papan klip sistem. */
    fun clipboard(action: Int): Boolean = input()?.performAction(action) ?: false

    fun replace(old: String, new: String): Boolean {
        val n = input() ?: return false
        val cur = textOf(n)
        val idx = cur.indexOf(old, ignoreCase = true)
        if (idx < 0) return false
        val out = cur.substring(0, idx) + new + cur.substring(idx + old.length)
        return setText(n, out, idx + new.length)
    }

    fun selectedText(): String? {
        val n = input() ?: return null
        val cur = textOf(n)
        val (s, e) = cursorOf(n, cur.length)
        return if (e > s) cur.substring(s, e) else null
    }

    fun hasInputField(): Boolean = input() != null
}
