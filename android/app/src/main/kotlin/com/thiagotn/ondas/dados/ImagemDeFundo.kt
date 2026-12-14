package com.thiagotn.ondas.dados

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** O lado maior da imagem guardada: ela fica atrás de um véu e desfocada, não precisa de mais. */
private const val LADO_MAXIMO = 1280

/**
 * A imagem de fundo que a pessoa escolheu. É deste aparelho: não sobe para a conta, e outro aparelho
 * com o modo `imagem` e sem arquivo mostra a capa.
 */
class ImagemDeFundo(val arquivo: File, private val resolver: ContentResolver) {
    private val _versao = MutableStateFlow(if (arquivo.isFile) arquivo.lastModified() else 0L)

    /** `0` = não há imagem. Muda a cada troca, para a tela não mostrar a anterior guardada em memória. */
    val versao: StateFlow<Long> = _versao.asStateFlow()

    /** Reduz e guarda. `false` se não deu para ler a imagem. */
    suspend fun guardar(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, medidas) }
            var reducao = 1
            while (maxOf(medidas.outWidth, medidas.outHeight) / (reducao * 2) >= LADO_MAXIMO) reducao *= 2
            val imagem = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = reducao }) }!!
            val parcial = File(arquivo.parentFile, arquivo.name + ".part")
            parcial.outputStream().use { check(imagem.compress(Bitmap.CompressFormat.JPEG, 85, it)) }
            imagem.recycle()
            check(parcial.renameTo(arquivo))
            _versao.value = System.currentTimeMillis()
        }.isSuccess
    }
}
