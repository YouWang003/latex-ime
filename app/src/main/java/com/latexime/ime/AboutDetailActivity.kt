package com.latexime.ime

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Outline
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * 复用 Activity：承载「协议与声明」列表、「开源许可证」列表，以及正文/许可证阅读页。
 */
class AboutDetailActivity : Activity() {

    companion object {
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_DOC_ID = "doc_id"
        private const val EXTRA_LICENSE_ID = "license_id"

        private const val MODE_LEGAL_LIST = "legal_list"
        private const val MODE_LICENSES_LIST = "licenses_list"
        private const val MODE_LEGAL_DOC = "legal_doc"
        private const val MODE_LICENSE_DETAIL = "license_detail"

        fun openLegalList(context: Context) {
            context.startActivity(
                Intent(context, AboutDetailActivity::class.java)
                    .putExtra(EXTRA_MODE, MODE_LEGAL_LIST)
            )
        }

        fun openLicensesList(context: Context) {
            context.startActivity(
                Intent(context, AboutDetailActivity::class.java)
                    .putExtra(EXTRA_MODE, MODE_LICENSES_LIST)
            )
        }

        fun openLegalDoc(context: Context, docId: String) {
            context.startActivity(
                Intent(context, AboutDetailActivity::class.java)
                    .putExtra(EXTRA_MODE, MODE_LEGAL_DOC)
                    .putExtra(EXTRA_DOC_ID, docId)
            )
        }

        fun openLicenseDetail(context: Context, licenseId: String) {
            context.startActivity(
                Intent(context, AboutDetailActivity::class.java)
                    .putExtra(EXTRA_MODE, MODE_LICENSE_DETAIL)
                    .putExtra(EXTRA_LICENSE_ID, licenseId)
            )
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        when (intent.getStringExtra(EXTRA_MODE)) {
            MODE_LEGAL_LIST -> showLegalList()
            MODE_LICENSES_LIST -> showLicensesList()
            MODE_LEGAL_DOC -> showLegalDoc(intent.getStringExtra(EXTRA_DOC_ID))
            MODE_LICENSE_DETAIL -> showLicenseDetail(intent.getStringExtra(EXTRA_LICENSE_ID))
            else -> finish()
        }
    }

    private fun showLegalList() {
        setContentView(R.layout.activity_about_list)
        findViewById<ImageView>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.txtListTitle).setText(R.string.about_legal_title)
        findViewById<TextView>(R.id.txtListSubtitle).setText(R.string.about_legal_subtitle)

        val listCard = findViewById<LinearLayout>(R.id.listCard)
        applyCardOutline(listCard)
        val inflater = LayoutInflater.from(this)

        val english = LocaleHelper.isEnglish(this)
        AboutContent.legalDocs(english).forEachIndexed { index, doc ->
            if (index > 0) {
                listCard.addView(createHairlineDivider(startDp = 56f, endDp = 20f))
            }
            val row = inflater.inflate(R.layout.item_legal_row, listCard, false)
            row.findViewById<ImageView>(R.id.imgLegalIcon).setImageResource(doc.iconRes)
            row.findViewById<TextView>(R.id.txtLegalTitle).text = doc.title
            row.setOnClickListener { openLegalDoc(this, doc.id) }
            listCard.addView(row)
        }
    }

    private fun showLicensesList() {
        setContentView(R.layout.activity_about_list)
        findViewById<ImageView>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.txtListTitle).setText(R.string.about_licenses_title)
        findViewById<TextView>(R.id.txtListSubtitle).setText(R.string.about_licenses_subtitle)

        val listCard = findViewById<LinearLayout>(R.id.listCard)
        applyCardOutline(listCard)
        val inflater = LayoutInflater.from(this)

        val english = LocaleHelper.isEnglish(this)
        AboutContent.licenseItems(english).forEachIndexed { index, item ->
            if (index > 0) {
                listCard.addView(createHairlineDivider(startDp = 20f, endDp = 20f))
            }
            val row = inflater.inflate(R.layout.item_license_row, listCard, false)
            row.findViewById<TextView>(R.id.txtLicenseName).text = item.name
            row.findViewById<TextView>(R.id.txtLicenseSummary).text = item.subtitle
            row.setOnClickListener { openLicenseDetail(this, item.id) }
            listCard.addView(row)
        }
    }

    private fun showLegalDoc(docId: String?) {
        val english = LocaleHelper.isEnglish(this)
        val doc = AboutContent.findLegalDoc(docId, english) ?: run {
            finish()
            return
        }
        setContentView(R.layout.activity_about_reader)
        findViewById<ImageView>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.txtReaderTitle).text = doc.title
        findViewById<View>(R.id.readerMetaCard).visibility = View.GONE
        findViewById<TextView>(R.id.txtReaderSubtitle).text =
            "${doc.subtitle}\n${getString(R.string.about_updated_date_fmt, doc.updatedDate)}"
        findViewById<TextView>(R.id.txtReaderBody).text = doc.body
    }

    private fun showLicenseDetail(licenseId: String?) {
        val english = LocaleHelper.isEnglish(this)
        val item = AboutContent.findLicense(licenseId, english) ?: run {
            finish()
            return
        }
        setContentView(R.layout.activity_about_reader)
        findViewById<ImageView>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.txtReaderTitle).text = item.name

        findViewById<View>(R.id.readerMetaCard).visibility = View.VISIBLE
        findViewById<TextView>(R.id.txtReaderBadge).text = item.licenseSpdx
        findViewById<TextView>(R.id.txtReaderUrl).text = item.url

        findViewById<Button>(R.id.btnCopyUrl).setOnClickListener {
            val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(item.name, item.url))
            Toast.makeText(this, R.string.about_url_copied, Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnOpenUrl).setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)))
            } catch (_: Throwable) {
                Toast.makeText(this, R.string.about_open_url_failed, Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<TextView>(R.id.txtReaderSubtitle).text = item.summary
        findViewById<TextView>(R.id.txtReaderBody).text = item.licenseText
    }

    private fun applyCardOutline(view: View) {
        val radiusPx = dp(18f).toFloat()
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radiusPx)
            }
        }
        view.clipToOutline = true
    }

    private fun createHairlineDivider(startDp: Float, endDp: Float): View {
        val divider = View(this)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(0.5f).coerceAtLeast(1)
        )
        lp.marginStart = dp(startDp)
        lp.marginEnd = dp(endDp)
        divider.layoutParams = lp
        divider.setBackgroundColor(resources.getColor(R.color.divider, theme))
        return divider
    }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            resources.displayMetrics
        ).toInt()
}
