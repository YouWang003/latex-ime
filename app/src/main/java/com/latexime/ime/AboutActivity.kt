package com.latexime.ime

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Outline
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView

/** Miuix 风格「关于」页面：展示应用版本、完全离线声明，以及「协议与声明」「开源许可证」入口。 */
class AboutActivity : Activity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_about)

        findViewById<ImageView>(R.id.btnBack).setOnClickListener { finish() }

        val iconContainer = findViewById<View>(R.id.aboutIconContainer)
        applyRoundedOutline(iconContainer, 20f)

        val entriesCard = findViewById<View>(R.id.cardAboutEntries)
        applyRoundedOutline(entriesCard, 18f)

        findViewById<TextView>(R.id.txtAboutVersion).text =
            "v${resolveVersionName()} · MIT License"

        findViewById<View>(R.id.rowLegal).setOnClickListener {
            AboutDetailActivity.openLegalList(this)
        }
        findViewById<View>(R.id.rowLicenses).setOnClickListener {
            AboutDetailActivity.openLicensesList(this)
        }
    }

    private fun resolveVersionName(): String {
        return try {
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
}
