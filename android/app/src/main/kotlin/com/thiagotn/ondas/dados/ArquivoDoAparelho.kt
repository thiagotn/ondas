package com.thiagotn.ondas.dados

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import java.io.InputStream

/** Um documento que a pessoa escolheu no seletor do sistema: nome, tamanho e tipo vêm de quem o guarda. */
class ArquivoDoAparelho(private val contexto: Context, private val uri: Uri) : ArquivoParaEnviar {
    override val nome: String
    override val bytes: Long
    override val tipo: String = contexto.contentResolver.getType(uri) ?: "application/octet-stream"

    init {
        var n = uri.lastPathSegment ?: "arquivo"
        var b = 0L
        contexto.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !c.isNull(it) }?.let { n = c.getString(it) }
                c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { b = c.getLong(it) }
            }
        }
        nome = n
        bytes = b
    }

    override fun abrir(): InputStream = contexto.contentResolver.openInputStream(uri) ?: throw FileNotFoundException(nome)
}
