package com.marck.estoque

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.print.PrintHelper
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File

object Etiquetas {

    fun qr(texto: String, tamanho: Int): Bitmap {
        val dicas = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8",
            // Nível Q: continua lendo mesmo com a etiqueta um pouco suja ou rasgada
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.Q,
        )
        val matriz = QRCodeWriter().encode(texto, BarcodeFormat.QR_CODE, tamanho, tamanho, dicas)
        val px = IntArray(tamanho * tamanho)
        for (y in 0 until tamanho) for (x in 0 until tamanho) {
            px[y * tamanho + x] = if (matriz[x, y]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(px, tamanho, tamanho, Bitmap.Config.ARGB_8888)
    }

    /** Etiqueta 10 x 6 (proporção), boa para impressora térmica de 60 x 40 mm ou maior. */
    fun etiqueta(p: Pallet, m: Material): Bitmap {
        val w = 1000
        val h = 600
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)

        val lado = 540
        c.drawBitmap(qr(CodigoQR.montar(p, m), lado), 24f, 30f, null)

        val x = 590f
        val largura = w - x - 24f
        val negrito = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val normal = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }

        var y = 80f
        negrito.textSize = 60f
        y = escrever(c, m.nome, x, y, largura, negrito, 3)
        normal.textSize = 44f
        y = escrever(c, m.fornecedor, x, y + 10f, largura, normal, 2)

        negrito.textSize = 72f
        y = escrever(c, kg(p.pesoAtual), x, y + 40f, largura, negrito, 1)

        negrito.textSize = 48f
        y = escrever(c, p.rotulo, x, y + 26f, largura, negrito, 1)
        normal.textSize = 32f
        y = escrever(c, p.codigo, x, y + 4f, largura, normal, 1)
        normal.textSize = 28f
        escrever(c, if (p.lote.isNotBlank()) "Lote ${p.lote}" else "Entrada " + dataCurta(p.criadoEm), x, y, largura, normal, 1)

        // Moldura para recortar
        val borda = Paint().apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 4f }
        c.drawRect(2f, 2f, w - 2f, h - 2f, borda)
        return bmp
    }

    /** Escreve quebrando linha por palavra. Devolve o y da próxima linha. */
    private fun escrever(c: Canvas, texto: String, x: Float, yInicio: Float, largura: Float, p: Paint, maxLinhas: Int): Float {
        val linhas = mutableListOf<String>()
        var atual = ""
        for (palavra in texto.split(" ").filter { it.isNotEmpty() }) {
            val teste = if (atual.isEmpty()) palavra else "$atual $palavra"
            if (p.measureText(teste) <= largura || atual.isEmpty()) atual = teste
            else { linhas += atual; atual = palavra }
        }
        if (atual.isNotEmpty()) linhas += atual
        var y = yInicio
        val altura = p.textSize * 1.15f
        linhas.take(maxLinhas).forEachIndexed { i, linha ->
            var l = linha
            if (i == maxLinhas - 1 && linhas.size > maxLinhas) l = "$l…"
            while (p.measureText(l) > largura && l.length > 1) l = l.dropLast(2) + "…"
            c.drawText(l, x, y, p)
            y += altura
        }
        return y
    }

    fun imprimir(ctx: Context, bmp: Bitmap, codigo: String) {
        PrintHelper(ctx).apply {
            scaleMode = PrintHelper.SCALE_MODE_FIT
            orientation = PrintHelper.ORIENTATION_LANDSCAPE
        }.printBitmap("Etiqueta $codigo", bmp)
    }

    /** Manda a imagem para o app da impressora térmica, WhatsApp etc. */
    fun compartilhar(ctx: Context, bmp: Bitmap, codigo: String) {
        val pasta = File(ctx.cacheDir, "etiquetas").apply { mkdirs() }
        val arq = File(pasta, "etiqueta-$codigo.png")
        arq.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        enviarArquivo(ctx, arq, "image/png", "Enviar etiqueta para…")
    }

    /** Gera um PDF com uma etiqueta por página (100 x 60 mm). */
    private fun pdfDeEtiquetas(ctx: Context, itens: List<Pair<Pallet, Material>>): File {
        val doc = android.graphics.pdf.PdfDocument()
        val w = 283 // 100 mm em pontos
        val h = 170 // 60 mm
        itens.forEachIndexed { i, (p, m) ->
            val pagina = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(w, h, i + 1).create())
            val bmp = etiqueta(p, m)
            pagina.canvas.drawBitmap(bmp, null, android.graphics.Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
            bmp.recycle()
            doc.finishPage(pagina)
        }
        val pasta = File(ctx.cacheDir, "etiquetas").apply { mkdirs() }
        val arq = File(pasta, "etiquetas-${System.currentTimeMillis()}.pdf")
        arq.outputStream().use { doc.writeTo(it) }
        doc.close()
        return arq
    }

    /** Imprime todas as etiquetas de uma vez (uma por página). */
    fun imprimirVarias(ctx: Context, itens: List<Pair<Pallet, Material>>) {
        val pdf = pdfDeEtiquetas(ctx, itens)
        val gerenciador = ctx.getSystemService(Context.PRINT_SERVICE) as android.print.PrintManager
        val adaptador = object : android.print.PrintDocumentAdapter() {
            override fun onLayout(
                antigo: android.print.PrintAttributes?, novo: android.print.PrintAttributes?,
                cancelar: android.os.CancellationSignal?, retorno: android.print.PrintDocumentAdapter.LayoutResultCallback?, extras: android.os.Bundle?,
            ) {
                if (cancelar?.isCanceled == true) { retorno?.onLayoutCancelled(); return }
                val info = android.print.PrintDocumentInfo.Builder("etiquetas.pdf")
                    .setContentType(android.print.PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(itens.size)
                    .build()
                retorno?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                paginas: Array<out android.print.PageRange>?, destino: android.os.ParcelFileDescriptor?,
                cancelar: android.os.CancellationSignal?, retorno: android.print.PrintDocumentAdapter.WriteResultCallback?,
            ) {
                try {
                    pdf.inputStream().use { entrada ->
                        java.io.FileOutputStream(destino!!.fileDescriptor).use { saida -> entrada.copyTo(saida) }
                    }
                    retorno?.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    retorno?.onWriteFailed(e.message)
                }
            }
        }
        val atributos = android.print.PrintAttributes.Builder()
            .setMediaSize(android.print.PrintAttributes.MediaSize("ETQ100x60", "Etiqueta 100x60", 3937, 2362))
            .setMinMargins(android.print.PrintAttributes.Margins.NO_MARGINS)
            .build()
        gerenciador.print("Etiquetas (${itens.size})", adaptador, atributos)
    }

    /** Manda todas as etiquetas: imagens (para o app da impressora) ou o PDF. */
    fun compartilharVarias(ctx: Context, itens: List<Pair<Pallet, Material>>, comoPdf: Boolean) {
        if (comoPdf) {
            enviarArquivo(ctx, pdfDeEtiquetas(ctx, itens), "application/pdf", "Enviar etiquetas (PDF)…")
            return
        }
        val pasta = File(ctx.cacheDir, "etiquetas").apply { mkdirs() }
        val uris = ArrayList<android.net.Uri>()
        itens.forEach { (p, m) ->
            val bmp = etiqueta(p, m)
            val arq = File(pasta, "etiqueta-${p.codigo}.png")
            arq.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            uris += FileProvider.getUriForFile(ctx, ctx.packageName + ".arquivos", arq)
        }
        val i = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/png"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, "Enviar etiquetas para…"))
    }

    fun enviarArquivo(ctx: Context, arq: File, tipo: String, titulo: String) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".arquivos", arq)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = tipo
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(i, titulo))
    }
}
