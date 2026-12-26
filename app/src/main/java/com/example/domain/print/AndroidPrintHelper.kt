package com.example.domain.print

import android.content.Context
import android.content.Intent
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Native offline Android printing and sharing helper using PrintManager + WebView HTML adapter.
 * Supports thermal printers (58mm / 80mm) and standard A4 PDF/printer output.
 */
object AndroidPrintHelper {

    fun printDocument(
        context: Context,
        doc: PrintableDocumentData,
        size: PaperSize,
        onError: (String) -> Unit,
    ) {
        try {
            val html = InvoiceHtmlGenerator.generateHtml(doc, size)
            val webView = WebView(context)
            webView.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false

                override fun onPageFinished(view: WebView?, url: String?) {
                    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                    if (printManager == null) {
                        onError("خدمة الطباعة غير متوفرة على هذا الجهاز.")
                        return
                    }
                    val jobName = "SPIDERNET_${doc.template.name}_${doc.documentNumber}_${size.name}"
                    val adapter = webView.createPrintDocumentAdapter(jobName)
                    val mediaSize = when (size) {
                        PaperSize.MM_58 -> PrintAttributes.MediaSize("THERMAL_58", "58mm", 2283, 8000)
                        PaperSize.MM_80 -> PrintAttributes.MediaSize("THERMAL_80", "80mm", 3150, 11000)
                        PaperSize.A4 -> PrintAttributes.MediaSize.ISO_A4
                    }
                    val attrs = PrintAttributes.Builder()
                        .setMediaSize(mediaSize)
                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                        .build()
                    printManager.print(jobName, adapter, attrs)
                }
            }
            webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
        } catch (e: Exception) {
            onError("تعذّر فتح الطباعة: ${e.message}")
        }
    }

    fun shareDocumentText(context: Context, doc: PrintableDocumentData) {
        val text = InvoiceHtmlGenerator.generateShareText(doc)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${doc.template.labelAr} - ${doc.documentNumber}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "مشاركة المستند عبر..."))
    }
}
