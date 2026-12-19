package com.latexime.ime

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.view.View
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
        UiHelpers.applyRoundedOutline(iconContainer, 20f)

        val entriesCard = findViewById<View>(R.id.cardAboutEntries)
        UiHelpers.applyRoundedOutline(entriesCard, 18f)

        findViewById<TextView>(R.id.txtAboutVersion).text =
            "v${UiHelpers.resolveVersionName(this)} · MIT License"

        findViewById<View>(R.id.rowLegal).setOnClickListener {
            AboutDetailActivity.openLegalList(this)
        }
        findViewById<View>(R.id.rowLicenses).setOnClickListener {
            AboutDetailActivity.openLicensesList(this)
        }
    }
}
