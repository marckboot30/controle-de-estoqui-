package com.marck.estoque

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore

/**
 * Backup automático em Documentos/Estoque/estoque-backup-automatico.json
 * (sobrescreve o mesmo arquivo todo dia). Além disso, o próprio Android guarda
 * os dados do app na conta Google (backup do Android), e restaura ao reinstalar.
 */
object BackupAuto {
    private const val NOME = "estoque-backup-automatico.json"
    private val PASTA = Environment.DIRECTORY_DOCUMENTS + "/Estoque/"

    fun salvar(ctx: Context, json: String): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return try {
            val cr = ctx.contentResolver
            val colecao = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            var uri = cr.query(
                colecao,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?",
                arrayOf(NOME, PASTA),
                null,
            )?.use { c -> if (c.moveToFirst()) android.content.ContentUris.withAppendedId(colecao, c.getLong(0)) else null }
            if (uri == null) {
                val v = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, NOME)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, PASTA)
                }
                uri = cr.insert(colecao, v) ?: return false
            }
            cr.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) } ?: return false
            true
        } catch (e: Exception) {
            false
        }
    }
}
