package com.thiagotn.ondas.dominio

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Uma entrega do app: a entrada de `android/release/notas.json`, que vai dentro do APK. */
@Serializable
data class Nota(val versao: String, val data: String, val itens: List<Map<String, String>>) {
    /** As frases no idioma pedido; sem ele, em português, que toda nota tem. */
    fun itensEm(idioma: String): List<String> = itens.mapNotNull { it[idioma] ?: it["pt-BR"] }
}

private val leitor = Json { ignoreUnknownKeys = true }

/** As notas, da mais nova para a mais velha. Texto ilegível dá lista vazia: a folha abre sem nada, o app não cai. */
fun lerNotas(texto: String): List<Nota> = runCatching { leitor.decodeFromString<List<Nota>>(texto) }.getOrDefault(emptyList())
