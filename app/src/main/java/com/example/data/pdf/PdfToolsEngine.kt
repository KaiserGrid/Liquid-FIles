package com.example.data.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class SignaturePosition(val label: String) {
    BOTTOM_LEFT("Bottom Left"),
    BOTTOM_CENTER("Bottom Center"),
    BOTTOM_RIGHT("Bottom Right")
}

class PdfToolsEngine(private val context: Context) {

    val pdfWorkDir: File
        get() = File(context.filesDir, "pdfs").apply { mkdirs() }

    /**
     * Returns a readable local PDF file for the given FileItem.
     * If the item is a cloud/sample descriptor with no local file bytes yet, creates a clean
     * real multi-page PDF document inside app storage so viewing, merging, splitting, and signing
     * all operate on genuine PDF bytes.
     */
    suspend fun ensureReadablePdf(item: FileItem): File = withContext(Dispatchers.IO) {
        val disk = if (!item.isCloud) File(item.path) else null
        if (disk != null && disk.exists() && disk.isFile && disk.canRead() && disk.length() > 0L) {
            return@withContext disk
        }
        val safeName = sanitizeName(item.name).let { if (it.endsWith(".pdf", true)) it else "$it.pdf" }
        val generated = File(pdfWorkDir, safeName)
        if (!generated.exists() || generated.length() == 0L) {
            createDocumentPdf(
                outputFile = generated,
                title = item.name,
                subtitle = "Liquid Files Document · ${item.path}",
                pageCount = 3
            )
        }
        generated
    }

    private fun createDocumentPdf(
        outputFile: File,
        title: String,
        subtitle: String,
        pageCount: Int
    ) {
        val doc = PdfDocument()
        val pageWidth = 595 // A4 pt
        val pageHeight = 842

        val bgPaint = Paint().apply { color = Color.WHITE }
        val headerBarPaint = Paint().apply { color = Color.rgb(18, 28, 48) }
        val accentPaint = Paint().apply { color = Color.rgb(0, 184, 212) }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(180, 215, 255)
            textSize = 11f
        }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(51, 65, 85)
            textSize = 12f
        }
        val linePaint = Paint().apply {
            color = Color.rgb(226, 232, 240)
            strokeWidth = 1f
        }

        val sections = listOf(
            "Executive Summary" to listOf(
                "This document is opened inside Liquid Files built-in PDF suite.",
                "Use the toolbar actions above to Merge, Split, or Sign pages.",
                "All edits produce a new valid PDF file saved safely to storage.",
                "Page content renders crisply using Android's native PdfRenderer."
            ),
            "Key Details & Milestones" to listOf(
                "Section 2.1 — Architecture Overview and Modularity",
                "Section 2.2 — Performance Benchmarks and Caching Metrics",
                "Section 2.3 — Security & Wireless TLS Transfer Protocol",
                "Review each item before applying your digital signature."
            ),
            "Approval & Signature Block" to listOf(
                "By signing this page, you confirm review of all preceding pages.",
                "Use the Sign tool to draw a handwritten signature and choose placement.",
                "Signature stamps are embedded directly onto the PDF page layer.",
                "",
                "Authorized Signature: _______________________________",
                "Date: 2026-12-16"
            )
        )

        for (i in 0 until pageCount) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, i + 1).create()
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas

            canvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), bgPaint)
            canvas.drawRect(0f, 0f, pageWidth.toFloat(), 110f, headerBarPaint)
            canvas.drawRect(0f, 110f, pageWidth.toFloat(), 115f, accentPaint)

            canvas.drawText(title.take(36), 40f, 58f, titlePaint)
            canvas.drawText(subtitle.take(72), 40f, 84f, subPaint)

            val (heading, lines) = sections[i % sections.size]
            canvas.drawText("Page ${i + 1} · $heading", 40f, 165f, headingPaint)
            canvas.drawLine(40f, 178f, (pageWidth - 40).toFloat(), 178f, linePaint)

            var y = 218f
            lines.forEach { line ->
                canvas.drawText(line, 40f, y, bodyPaint)
                y += 28f
            }

            // Decorative subtle box on last page for signature preview
            if (i == pageCount - 1) {
                val boxPaint = Paint().apply {
                    color = Color.rgb(241, 245, 249)
                    style = Paint.Style.FILL
                }
                val borderPaint = Paint().apply {
                    color = Color.rgb(148, 163, 184)
                    style = Paint.Style.STROKE
                    strokeWidth = 1.5f
                }
                canvas.drawRoundRect(40f, 650f, (pageWidth - 40).toFloat(), 760f, 12f, 12f, boxPaint)
                canvas.drawRoundRect(40f, 650f, (pageWidth - 40).toFloat(), 760f, 12f, 12f, borderPaint)
                canvas.drawText("Signature Area (Use Sign PDF tool)", 56f, 680f, bodyPaint)
            }

            canvas.drawText("Liquid Files PDF Suite · Page ${i + 1} of $pageCount", 40f, (pageHeight - 36).toFloat(), bodyPaint)
            doc.finishPage(page)
        }

        FileOutputStream(outputFile).use { fos -> doc.writeTo(fos) }
        doc.close()
    }

    suspend fun getPageCount(pdfFile: File): Int = withContext(Dispatchers.IO) {
        runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            }
        }.getOrDefault(0)
    }

    suspend fun renderPage(pdfFile: File, pageIndex: Int, targetWidth: Int = 1080): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (pageIndex !in 0 until renderer.pageCount) return@withContext null
                        renderer.openPage(pageIndex).use { page ->
                            val scale = (targetWidth.toFloat() / page.width.coerceAtLeast(1)).coerceIn(1f, 2.5f)
                            val bmpWidth = (page.width * scale).toInt().coerceAtLeast(1)
                            val bmpHeight = (page.height * scale).toInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap
                        }
                    }
                }
            }.getOrNull()
        }

    suspend fun splitPdf(
        sourcePdf: File,
        fromPageOneBased: Int,
        toPageOneBased: Int,
        outputBaseName: String
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val outFile = uniquePdfFile(outputBaseName.ifBlank { "${sourcePdf.nameWithoutExtension}_split" })
            val outputDoc = PdfDocument()
            try {
                ParcelFileDescriptor.open(sourcePdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val total = renderer.pageCount
                        require(total > 0) { "Source PDF has no pages." }
                        val startIdx = (fromPageOneBased - 1).coerceIn(0, total - 1)
                        val endIdx = (toPageOneBased - 1).coerceIn(startIdx, total - 1)

                        var outPageNum = 1
                        for (idx in startIdx..endIdx) {
                            renderer.openPage(idx).use { srcPage ->
                                copyPageIntoDocument(srcPage, outputDoc, outPageNum++)
                            }
                        }
                    }
                }
                FileOutputStream(outFile).use { fos -> outputDoc.writeTo(fos) }
            } finally {
                outputDoc.close()
            }
            outFile.toFileItem()
        }
    }

    suspend fun mergePdfs(
        sourceFiles: List<File>,
        outputBaseName: String
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceFiles.size >= 2) { "Select at least 2 PDF files to merge." }
            val outFile = uniquePdfFile(outputBaseName.ifBlank { "Merged_${System.currentTimeMillis() % 10000}" })
            val outputDoc = PdfDocument()
            var outPageNum = 1
            try {
                sourceFiles.forEach { pdf ->
                    ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            for (idx in 0 until renderer.pageCount) {
                                renderer.openPage(idx).use { srcPage ->
                                    copyPageIntoDocument(srcPage, outputDoc, outPageNum++)
                                }
                            }
                        }
                    }
                }
                require(outPageNum > 1) { "No pages could be read from the selected PDFs." }
                FileOutputStream(outFile).use { fos -> outputDoc.writeTo(fos) }
            } finally {
                outputDoc.close()
            }
            outFile.toFileItem()
        }
    }

    suspend fun signPdfPage(
        sourcePdf: File,
        targetPageIndex: Int,
        signatureBitmap: Bitmap,
        position: SignaturePosition
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val outFile = uniquePdfFile("${sourcePdf.nameWithoutExtension}_signed")
            val outputDoc = PdfDocument()
            try {
                ParcelFileDescriptor.open(sourcePdf, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val total = renderer.pageCount
                        require(total > 0) { "Source PDF has no pages." }
                        val safeTarget = targetPageIndex.coerceIn(0, total - 1)

                        for (idx in 0 until total) {
                            renderer.openPage(idx).use { srcPage ->
                                val w = srcPage.width
                                val h = srcPage.height
                                val pageInfo = PdfDocument.PageInfo.Builder(w, h, idx + 1).create()
                                val outPage = outputDoc.startPage(pageInfo)

                                val rendered = renderPageForPrint(srcPage)
                                val canvas = outPage.canvas
                                canvas.drawColor(Color.WHITE)
                                canvas.drawBitmap(rendered, null, Rect(0, 0, w, h), null)
                                rendered.recycle()

                                if (idx == safeTarget) {
                                    stampSignature(canvas, w, h, signatureBitmap, position)
                                }

                                outputDoc.finishPage(outPage)
                            }
                        }
                    }
                }
                FileOutputStream(outFile).use { fos -> outputDoc.writeTo(fos) }
            } finally {
                outputDoc.close()
            }
            outFile.toFileItem()
        }
    }

    private fun stampSignature(
        canvas: Canvas,
        pageWidth: Int,
        pageHeight: Int,
        sigBitmap: Bitmap,
        position: SignaturePosition
    ) {
        val sigWidth = (pageWidth * 0.34f).toInt().coerceAtLeast(100)
        val aspect = sigBitmap.height.toFloat() / sigBitmap.width.coerceAtLeast(1)
        val sigHeight = (sigWidth * aspect).toInt().coerceAtLeast(40)
        val marginX = 40
        val marginBottom = 72

        val left = when (position) {
            SignaturePosition.BOTTOM_LEFT -> marginX
            SignaturePosition.BOTTOM_CENTER -> (pageWidth - sigWidth) / 2
            SignaturePosition.BOTTOM_RIGHT -> pageWidth - sigWidth - marginX
        }
        val top = (pageHeight - sigHeight - marginBottom).coerceAtLeast(40)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(sigBitmap, null, Rect(left, top, left + sigWidth, top + sigHeight), paint)

        val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(100, 116, 139)
            textSize = 9f
        }
        canvas.drawText("Signed in Liquid Files", left.toFloat(), (top + sigHeight + 12).toFloat(), captionPaint)
    }

    private fun copyPageIntoDocument(srcPage: PdfRenderer.Page, outDoc: PdfDocument, outPageNum: Int) {
        val w = srcPage.width
        val h = srcPage.height
        val info = PdfDocument.PageInfo.Builder(w, h, outPageNum).create()
        val page = outDoc.startPage(info)
        val bmp = renderPageForPrint(srcPage)
        page.canvas.drawColor(Color.WHITE)
        page.canvas.drawBitmap(bmp, null, Rect(0, 0, w, h), null)
        bmp.recycle()
        outDoc.finishPage(page)
    }

    private fun renderPageForPrint(srcPage: PdfRenderer.Page): Bitmap {
        val scale = 2
        val bmp = Bitmap.createBitmap(
            (srcPage.width * scale).coerceAtLeast(1),
            (srcPage.height * scale).coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        bmp.eraseColor(Color.WHITE)
        srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
        return bmp
    }

    private fun uniquePdfFile(baseName: String): File {
        val clean = sanitizeName(baseName).removeSuffix(".pdf").ifBlank { "document" }
        var candidate = File(pdfWorkDir, "$clean.pdf")
        var idx = 1
        while (candidate.exists()) {
            candidate = File(pdfWorkDir, "${clean}_$idx.pdf")
            idx++
        }
        return candidate
    }

    private fun sanitizeName(name: String): String {
        return name
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\r\\n\\t:*?\"<>|]"), "_")
            .trim('.')
            .trim()
            .ifBlank { "document" }
    }

    private fun File.toFileItem(): FileItem = FileItem(
        id = absolutePath,
        name = name,
        path = absolutePath,
        size = length(),
        lastModified = lastModified(),
        mimeType = "application/pdf",
        isDirectory = false,
        category = FileCategory.DOCUMENTS
    )
}
