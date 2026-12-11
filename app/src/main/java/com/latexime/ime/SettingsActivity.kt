package com.latexime.ime

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Outline
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import android.view.ViewOutlineProvider
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import kotlin.math.roundToInt

/** 设置页：也是「输入法已安装」的入口，方便从桌面点进去启用与调试选项。 */
class SettingsActivity : Activity() {

    private lateinit var rgDelimiter: RadioGroup
    private lateinit var swDisplayPreview: Switch
    private lateinit var swHaptic: Switch
    private lateinit var swTransparent: Switch
    private lateinit var swKeepGallery: Switch
    private lateinit var seekScale: SeekBar
    private lateinit var txtScaleValue: TextView
    private lateinit var txtLanguageValue: TextView

    private var syncing = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        rgDelimiter = findViewById(R.id.rgDelimiter)
        swDisplayPreview = findViewById(R.id.swDisplayPreview)
        swHaptic = findViewById(R.id.swHaptic)
        swTransparent = findViewById(R.id.swTransparent)
        swKeepGallery = findViewById(R.id.swKeepGallery)
        seekScale = findViewById(R.id.seekScale)
        txtScaleValue = findViewById(R.id.txtScaleValue)
        txtLanguageValue = findViewById(R.id.txtLanguageValue)

        bindControls()
        bindImeButtons()
        bindLanguageRow()
        bindAboutRow()
        syncFromPrefs()
    }

    override fun onResume() {
        super.onResume()
        syncFromPrefs()
    }

    private fun syncFromPrefs() {
        syncing = true
        try {
            val modeId = when (Prefs.delimiterMode(this)) {
                Prefs.DelimiterMode.INLINE -> R.id.rbDelimiterInline
                Prefs.DelimiterMode.DISPLAY -> R.id.rbDelimiterDisplay
                Prefs.DelimiterMode.RAW -> R.id.rbDelimiterRaw
            }
            rgDelimiter.check(modeId)
            swDisplayPreview.isChecked = Prefs.displayModePreview(this)
            swHaptic.isChecked = Prefs.haptic(this)
            swTransparent.isChecked = Prefs.transparentBackground(this)
            swKeepGallery.isChecked = Prefs.keepGalleryHistory(this)

            val scale = Prefs.exportScale(this)
            val progress = ((scale - Prefs.MIN_SCALE) * 4f).roundToInt().coerceIn(0, 28)
            seekScale.progress = progress
            txtScaleValue.text = formatScale(Prefs.MIN_SCALE + progress / 4f)
            txtLanguageValue.text = languageLabel(Prefs.appLanguage(this))
        } finally {
            syncing = false
        }
    }

    private fun bindControls() {
        rgDelimiter.setOnCheckedChangeListener { _, checkedId ->
            if (syncing) return@setOnCheckedChangeListener
            val mode = when (checkedId) {
                R.id.rbDelimiterDisplay -> Prefs.DelimiterMode.DISPLAY
                R.id.rbDelimiterRaw -> Prefs.DelimiterMode.RAW
                else -> Prefs.DelimiterMode.INLINE
            }
            Prefs.setDelimiterMode(this, mode)
        }

        swDisplayPreview.setOnCheckedChangeListener { _, checked ->
            if (!syncing) Prefs.setDisplayModePreview(this, checked)
        }

        swHaptic.setOnCheckedChangeListener { _, checked ->
            if (!syncing) Prefs.setHaptic(this, checked)
        }

        swTransparent.setOnCheckedChangeListener { _, checked ->
            if (!syncing) Prefs.setTransparentBackground(this, checked)
        }

        swKeepGallery.setOnCheckedChangeListener { _, checked ->
            if (!syncing) Prefs.setKeepGalleryHistory(this, checked)
        }

        seekScale.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                val scale = Prefs.MIN_SCALE + progress / 4f
                txtScaleValue.text = formatScale(scale)
                if (!syncing && fromUser) {
                    Prefs.setExportScale(this@SettingsActivity, scale)
                }
            }

            override fun onStartTrackingTouch(bar: SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
    }

    private fun formatScale(scale: Float): String =
        String.format(Locale.US, "%.2fx", scale)

    private fun bindImeButtons() {
        findViewById<Button>(R.id.btnOpenImeSettings).setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            } catch (_: Throwable) {
                toast(getString(R.string.settings_enable_hint))
            }
        }

        findViewById<Button>(R.id.btnPickIme).setOnClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            if (imm == null) {
                toast(getString(R.string.settings_enable_hint))
                return@setOnClickListener
            }
            @Suppress("DEPRECATION")
            imm.showInputMethodPicker()
        }
    }

    private fun bindLanguageRow() {
        applyRoundedOutline(findViewById(R.id.cardLanguage), 18f)
        findViewById<View>(R.id.rowLanguage).setOnClickListener {
            val options = Prefs.AppLanguage.entries
            val labels = options.map { languageLabel(it) }.toTypedArray()
            val current = Prefs.appLanguage(this)
            val checkedIndex = options.indexOf(current).coerceAtLeast(0)
            AlertDialog.Builder(this)
                .setTitle(R.string.settings_language_dialog_title)
                .setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                    val chosen = options[which]
                    dialog.dismiss()
                    if (chosen != current) {
                        Prefs.setAppLanguage(this, chosen)
                        recreate()
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun languageLabel(language: Prefs.AppLanguage): String = when (language) {
        Prefs.AppLanguage.SYSTEM -> getString(R.string.lang_system)
        Prefs.AppLanguage.ZH -> getString(R.string.lang_zh)
        Prefs.AppLanguage.EN -> getString(R.string.lang_en)
    }

    private fun bindAboutRow() {
        applyRoundedOutline(findViewById(R.id.cardAbout), 18f)

        val versionName = try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            info.versionName ?: "1.0"
        } catch (_: Throwable) {
            "1.0"
        }
        findViewById<TextView>(R.id.txtSettingsVersion).text = "v$versionName"
        findViewById<View>(R.id.rowAbout).setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
    }

    private fun applyRoundedOutline(view: View, radiusDp: Float) {
        val radiusPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            radiusDp,
            resources.displayMetrics
        )
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radiusPx)
            }
        }
        view.clipToOutline = true
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
