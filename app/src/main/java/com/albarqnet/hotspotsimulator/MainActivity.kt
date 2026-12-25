package com.albarqnet.hotspotsimulator

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.documentfile.provider.DocumentFile
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var statusText: TextView
    private lateinit var folderButton: Button
    private lateinit var zipButton: Button
    private lateinit var previewButton: Button
    private lateinit var libraryButton: Button
    private val prefs by lazy { getSharedPreferences("albarq_simulator", MODE_PRIVATE) }

    companion object {
        private const val PICK_FOLDER = 4101
        private const val PICK_ZIP = 4102
        const val EXTRA_TEMPLATE_ROOT = "template_root"
        private const val MAX_IMPORT_BYTES = 180L * 1024L * 1024L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(7, 19, 38)
        window.navigationBarColor = Color.rgb(7, 19, 38)
        if (savedInstanceState == null) clearPreviousProjects()
        buildScreen()
        refreshImportedState()
    }

    private fun clearPreviousProjects() {
        File(filesDir, "templates").deleteRecursively()
        prefs.edit().remove("template_root").remove("template_roots").apply()
    }
    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(16))
            setBackgroundColor(Color.rgb(7, 19, 38))
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)

        content.addView(TextView(this).apply {
            text = "⚡"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(255, 214, 120))
        }, matchWrap())
        content.addView(TextView(this).apply {
            text = "AL-BARQ NET"
            textSize = 25f
            gravity = Gravity.CENTER
            typeface = Typeface.create(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }, matchWrap())
        content.addView(TextView(this).apply {
            text = "HOTSPOT SIMULATOR"
            textSize = 12f
            letterSpacing = 0.18f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(56, 213, 255))
        }, LinearLayout.LayoutParams(-1, dp(28)))
        content.addView(TextView(this).apply {
            text = "مختبر محلي لاستيراد وتشغيل قوالب MikroTik Hotspot واختبار تسجيل الدخول والخروج دون الاتصال براوتر حقيقي."
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(194, 207, 228))
            setPadding(dp(12), dp(12), dp(12), dp(18))
        }, matchWrap())

        val importCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(Color.rgb(15, 34, 61), 18)
        }
        importCard.addView(label("استيراد قالب الهوتسبوت", 17f, Color.WHITE, true), matchWrap())
        importCard.addView(label(
            "اختر مجلد القالب كاملاً أو ملف ZIP يحتوي على index.html وملفات CSS وJavaScript والصور.",
            13f, Color.rgb(181, 198, 222)
        ).apply { setPadding(0, dp(8), 0, dp(14)) }, matchWrap())

        folderButton = actionButton("اختيار مجلد القالب", Color.rgb(36, 91, 166))
        folderButton.setOnClickListener { pickFolder() }
        importCard.addView(folderButton, buttonParams())

        zipButton = actionButton("استيراد ملف ZIP", Color.rgb(36, 91, 166))
        zipButton.setOnClickListener { pickZip() }
        importCard.addView(zipButton, buttonParams().apply { topMargin = dp(9) })
        content.addView(importCard, cardParams())

        val stateCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(15))
            background = rounded(Color.rgb(11, 27, 49), 16)
        }
        stateCard.addView(label("حالة القالب", 15f, Color.WHITE, true), matchWrap())
        statusText = label("لم يتم استيراد قالب بعد.", 13f, Color.rgb(178, 194, 219))
        statusText.setPadding(0, dp(8), 0, 0)
        stateCard.addView(statusText, matchWrap())
        libraryButton = actionButton("فتح مكتبة القوالب", Color.rgb(36, 91, 166))
        libraryButton.setOnClickListener { showTemplateLibrary() }
        stateCard.addView(libraryButton, buttonParams().apply { topMargin = dp(12) })
        content.addView(stateCard, cardParams().apply { topMargin = dp(14) })

        val features = label(
            "المحاكاة تشمل:\n• /login — قبول ورفض بيانات البطاقات\n• /status — بيانات الجلسة والوقت والاستهلاك\n• /logout — إنهاء الجلسة\n• GET وPOST وملفات HTML/CSS/JS المحلية",
            13f, Color.rgb(190, 205, 227)
        ).apply { setPadding(dp(4), dp(16), dp(4), dp(12)) }
        content.addView(features, matchWrap())

        previewButton = actionButton("▶  تشغيل القالب في WebView", Color.rgb(0, 139, 168))
        previewButton.setOnClickListener { openSimulator() }
        previewButton.isEnabled = false
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        page.addView(previewButton, LinearLayout.LayoutParams(-1, dp(54)))
        setContentView(page)
    }

    private fun refreshImportedState() {
        val root = prefs.getString("template_root", null)?.let { File(it) }
        val roots = (prefs.getStringSet("template_roots", emptySet()) ?: emptySet()).filter { path -> val dir = File(path); dir.isDirectory && hasEntryPage(dir) }.toSet()
        prefs.edit().putStringSet("template_roots", roots).apply()
        libraryButton.isEnabled = roots.isNotEmpty()
        val activeRoot = if (root != null && root.isDirectory && hasEntryPage(root)) root else roots.firstOrNull()?.let { File(it) }
        if (activeRoot != null && hasEntryPage(activeRoot)) {
            if (activeRoot.absolutePath != prefs.getString("template_root", null)) prefs.edit().putString("template_root", activeRoot.absolutePath).apply()
            val root = activeRoot
            val files = root.walkTopDown().filter { it.isFile }.toList()
            val html = files.count { it.extension.equals("html", true) }
            val scripts = files.count { it.extension.equals("js", true) }
            val styles = files.count { it.extension.equals("css", true) }
            statusText.text = "القالب النشط: ${root.name}\nالقوالب في المكتبة: ${roots.size} | الملفات: ${files.size} | HTML: $html | JS: $scripts | CSS: $styles"
            previewButton.isEnabled = true
        } else {
            statusText.text = "لم يتم استيراد قالب بعد. اختر مجلد Hotspot أو ملف ZIP."
            previewButton.isEnabled = false
        }
    }

    private fun pickFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, PICK_FOLDER)
    }

    private fun pickZip() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
        }
        startActivityForResult(intent, PICK_ZIP)
    }

    @Deprecated("Using the document picker keeps compatibility with Android API 24+")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        val uri = data.data!!
        if (requestCode == PICK_FOLDER) {
            val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            try { contentResolver.takePersistableUriPermission(uri, flags) } catch (_: Exception) {}
            importInBackground("جارٍ نسخ ملفات المجلد...") { destination -> copyTree(uri, destination) }
        } else if (requestCode == PICK_ZIP) {
            importInBackground("جارٍ فك ضغط القالب...") { destination -> unzip(uri, destination) }
        }
    }

    private fun importInBackground(message: String, importer: (File) -> Unit) {
        setImportEnabled(false)
        statusText.text = message
        thread(name = "template-import") {
            try {
                val destination = File(filesDir, "templates/template-${System.currentTimeMillis()}")
                if (!destination.mkdirs()) throw IllegalStateException("تعذر إنشاء مجلد الاستيراد")
                importer(destination)
                val template = locateTemplateRoot(destination)
                    ?: throw IllegalArgumentException("لم أجد index.html أو login.html أو redirect.html في القالب.")
                val roots = (prefs.getStringSet("template_roots", emptySet()) ?: emptySet()).toMutableSet()
                roots.add(template.absolutePath)
                prefs.edit().putString("template_root", template.absolutePath).putStringSet("template_roots", roots).apply()
                runOnUiThread {
                    setImportEnabled(true)
                    refreshImportedState()
                    Toast.makeText(this, "تم استيراد القالب بنجاح", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setImportEnabled(true)
                    statusText.text = "فشل الاستيراد: ${e.message ?: "خطأ غير معروف"}"
                    val saved = prefs.getString("template_root", null)?.let { File(it) }
                    if (saved == null || !File(saved, "index.html").isFile) previewButton.isEnabled = false
                    Toast.makeText(this, "تعذر استيراد القالب", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun setImportEnabled(enabled: Boolean) {
        runOnUiThread {
            folderButton.isEnabled = enabled
            zipButton.isEnabled = enabled
        }
    }

    private fun copyTree(uri: Uri, destination: File) {
        val tree = DocumentFile.fromTreeUri(this, uri) ?: throw IllegalArgumentException("مجلد غير صالح")
        var total = 0L
        var count = 0
        fun copyNode(node: DocumentFile, target: File) {
            val name = node.name ?: return
            if (name == "." || name == "..") return
            val output = File(target, name)
            if (node.isDirectory) {
                if (!output.exists() && !output.mkdirs()) throw IllegalStateException("تعذر إنشاء $name")
                node.listFiles().forEach { copyNode(it, output) }
            } else if (node.isFile) {
                if (++count > 6000) throw IllegalArgumentException("القالب يحتوي على عدد ملفات كبير جداً")
                contentResolver.openInputStream(node.uri)?.use { input ->
                    FileOutputStream(output).use { out ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            total += n
                            if (total > MAX_IMPORT_BYTES) throw IllegalArgumentException("حجم القالب أكبر من 180MB")
                            out.write(buffer, 0, n)
                        }
                    }
                } ?: throw IllegalStateException("تعذر قراءة الملف $name")
            }
        }
        tree.listFiles().forEach { copyNode(it, destination) }
    }

    private fun unzip(uri: Uri, destination: File) {
        var total = 0L
        var count = 0
        contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(BufferedInputStream(raw)).use { zip ->
                val buffer = ByteArray(8192)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val output = File(destination, entry.name).canonicalFile
                    val base = destination.canonicalPath + File.separator
                    if (!output.path.startsWith(base) && output.path != destination.canonicalPath) {
                        throw IllegalArgumentException("ملف ZIP يحتوي على مسار غير آمن")
                    }
                    if (entry.isDirectory) output.mkdirs() else {
                        if (++count > 6000) throw IllegalArgumentException("الأرشيف يحتوي على ملفات كثيرة جداً")
                        output.parentFile?.mkdirs()
                        FileOutputStream(output).use { out ->
                            while (true) {
                                val n = zip.read(buffer)
                                if (n < 0) break
                                total += n
                                if (total > MAX_IMPORT_BYTES) throw IllegalArgumentException("الحجم بعد فك الضغط أكبر من 180MB")
                                out.write(buffer, 0, n)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
        } ?: throw IllegalArgumentException("تعذر فتح ملف ZIP")
    }

    private fun locateTemplateRoot(base: File): File? {
        fun search(directory: File, depth: Int): File? {
            if (hasEntryPage(directory)) return directory
            if (depth <= 0) return null
            return directory.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name}
                ?.firstNotNullOfOrNull { search(it, depth - 1) }
        }
        return search(base, 4)
    }

    private fun hasEntryPage(root: File): Boolean =
        File(root, "index.html").isFile || File(root, "login.html").isFile || File(root, "redirect.html").isFile

    private fun showTemplateLibrary() {
        val roots = (prefs.getStringSet("template_roots", emptySet()) ?: emptySet())
            .filter { path -> val dir = File(path); dir.isDirectory && hasEntryPage(dir) }
            .sortedBy { File(it).name.lowercase() }
        if (roots.isEmpty()) {
            Toast.makeText(this, "مكتبة القوالب فارغة", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = roots.map { path ->
            val dir = File(path)
            (if (path == prefs.getString("template_root", null)) "✓ " else "") + dir.name
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("مكتبة القوالب")
            .setItems(labels) { _, which ->
                val chosen = roots[which]
                prefs.edit().putString("template_root", chosen).apply()
                refreshImportedState()
                Toast.makeText(this, "تم تفعيل القالب: ${File(chosen).name}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun openSimulator() {
        val path = prefs.getString("template_root", null) ?: return
        val root = File(path)
        if (!hasEntryPage(root)) {
            Toast.makeText(this, "القالب لا يحتوي على صفحة دخول أو فهرس صالح", Toast.LENGTH_LONG).show()
            return
        }
        startActivity(Intent(this, SimulatorActivity::class.java).putExtra(EXTRA_TEMPLATE_ROOT, path))
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create(typeface, Typeface.BOLD)
        }

    private fun actionButton(value: String, color: Int) = Button(this).apply {
        text = value
        textSize = 14f
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = rounded(color, 13)
        stateListAnimator = null
        minHeight = dp(50)
    }

    private fun rounded(color: Int, radius: Int) =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)
    private fun buttonParams() = LinearLayout.LayoutParams(-1, dp(48))
    private fun cardParams() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
