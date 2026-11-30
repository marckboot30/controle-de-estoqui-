package com.marck.estoque

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Áreas do estoque, para não misturar. */
enum class Categoria(val rotulo: String) {
    RECICLADO("Reciclado"),
    VIRGEM("Virgem"),
    PIGMENTO("Pigmento"),
}

/** Material de um fornecedor, cadastrado só uma vez. Ex.: "PP preto" da "Vitaciclo". */
data class Material(
    val id: Long,
    val nome: String,
    val fornecedor: String,
    val sigla: String = "",
    /** Código do produto que vem na etiqueta do fornecedor (opcional). */
    val codigoProduto: String = "",
    val categoria: Categoria = Categoria.RECICLADO,
) {
    val titulo: String get() = "$nome – $fornecedor"
}

/**
 * Sigla do material para o código da etiqueta: fornecedor + material.
 * Ex.: "Vita Ciclo" + "PP preto" = VIT-PPP · "RG" + "Margarina" = RG-MAR
 */
fun siglaPara(nome: String, fornecedor: String, existentes: Collection<String>): String {
    fun limpar(t: String) = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "").uppercase()
    val f = limpar(fornecedor).filter { it.isLetterOrDigit() }.take(3).ifEmpty { "FOR" }
    val palavras = limpar(nome).split(Regex("[^A-Z0-9]+")).filter { it.isNotEmpty() }
    var m = ""
    palavras.forEachIndexed { i, w -> m += if (i == 0) (if (w.length <= 4) w else w.take(3)) else w.take(1) }
    m = m.take(5).ifEmpty { "MAT" }
    val base = "$f-$m"
    var sigla = base
    var n = 2
    val usadas = existentes.map { it.uppercase() }.toSet()
    while (sigla in usadas) sigla = base + n++
    return sigla
}

enum class Status(val rotulo: String) {
    ESTOQUE("No estoque"),
    RETIRADO("Na mistura"),
    ACABOU("Usado"),
}

/** Cada pallet tem a sua etiqueta (QR code) com um código único. */
data class Pallet(
    val id: Long,
    val codigo: String,
    val materialId: Long,
    val pesoEntrada: Double,
    val pesoAtual: Double,
    val status: Status,
    val criadoEm: Long,
    /** Quanto saiu do estoque na última retirada (para perguntar quanto sobrou na volta). */
    val pesoRetirado: Double = 0.0,
    /** Lote do fornecedor (muda a cada entrega). */
    val lote: String = "",
    /** Numeração própria de cada material/fornecedor: PP preto da RG nº 1, 2, 3… */
    val numero: Int = 0,
) {
    val rotulo: String get() = "Nº $numero"
}

enum class TipoMov(val rotulo: String) {
    ENTRADA("Entrada"),
    RETIRADA("Removido p/ mistura"),
    RETORNO("Voltou da mistura"),
    ACABOU("Usado tudo"),
    AJUSTE("Recontagem"),
    IMPORTADO("Cadastrado pela etiqueta"),
    CONSUMO("Baixa p/ mistura"),
}

data class Movimento(
    val id: Long,
    val palletId: Long,
    val tipo: TipoMov,
    val peso: Double,
    val saldo: Double,
    val data: Long,
    val obs: String = "",
)

data class Dados(
    val materiais: List<Material> = emptyList(),
    val pallets: List<Pallet> = emptyList(),
    val movimentos: List<Movimento> = emptyList(),
    val proximoId: Long = 1,
    val proximoPallet: Long = 1,
    /** Estoque mínimo por produto (nome em minúsculo -> kg). */
    val minimos: Map<String, Double> = emptyMap(),
    val ultimoBackupAuto: Long = 0,
) {
    fun paraJson(): JSONObject = JSONObject().apply {
        put("versao", 1)
        put("proximoId", proximoId)
        put("proximoPallet", proximoPallet)
        put("ultimoBackupAuto", ultimoBackupAuto)
        put("minimos", JSONObject().apply { minimos.forEach { (k, v) -> put(k, v) } })
        put("materiais", JSONArray().apply {
            materiais.forEach {
                put(JSONObject().put("id", it.id).put("nome", it.nome).put("fornecedor", it.fornecedor).put("sigla", it.sigla).put("codigoProduto", it.codigoProduto).put("categoria", it.categoria.name))
            }
        })
        put("pallets", JSONArray().apply {
            pallets.forEach {
                put(
                    JSONObject()
                        .put("id", it.id)
                        .put("codigo", it.codigo)
                        .put("materialId", it.materialId)
                        .put("pesoEntrada", it.pesoEntrada)
                        .put("pesoAtual", it.pesoAtual)
                        .put("status", it.status.name)
                        .put("criadoEm", it.criadoEm)
                        .put("pesoRetirado", it.pesoRetirado)
                        .put("numero", it.numero)
                        .put("lote", it.lote)
                )
            }
        })
        put("movimentos", JSONArray().apply {
            movimentos.forEach {
                put(
                    JSONObject()
                        .put("id", it.id)
                        .put("palletId", it.palletId)
                        .put("tipo", it.tipo.name)
                        .put("peso", it.peso)
                        .put("saldo", it.saldo)
                        .put("data", it.data)
                        .put("obs", it.obs)
                )
            }
        })
    }

    companion object {
        fun deJson(o: JSONObject): Dados {
            val mats = mutableListOf<Material>()
            o.getJSONArray("materiais").objetos().forEach {
                val nome = it.getString("nome")
                val forn = it.getString("fornecedor")
                val sigla = it.optString("sigla", "").ifBlank { siglaPara(nome, forn, mats.map { m -> m.sigla }) }
                val cat = Categoria.entries.firstOrNull { c -> c.name == it.optString("categoria") } ?: Categoria.RECICLADO
                mats += Material(it.getLong("id"), nome, forn, sigla, it.optString("codigoProduto", ""), cat)
            }
            val pals = o.getJSONArray("pallets").objetos().map {
                Pallet(
                    id = it.getLong("id"),
                    codigo = it.getString("codigo"),
                    materialId = it.getLong("materialId"),
                    pesoEntrada = it.getDouble("pesoEntrada"),
                    pesoAtual = it.getDouble("pesoAtual"),
                    status = Status.valueOf(it.getString("status")),
                    criadoEm = it.getLong("criadoEm"),
                    pesoRetirado = it.optDouble("pesoRetirado", 0.0),
                    numero = it.optInt("numero", 0),
                    lote = it.optString("lote", ""),
                )
            }.let(::numerar)
            val movs = o.getJSONArray("movimentos").objetos().map {
                Movimento(
                    id = it.getLong("id"),
                    palletId = it.getLong("palletId"),
                    tipo = TipoMov.valueOf(it.getString("tipo")),
                    peso = it.getDouble("peso"),
                    saldo = it.getDouble("saldo"),
                    data = it.getLong("data"),
                    obs = it.optString("obs", ""),
                )
            }
            return Dados(
                materiais = mats,
                pallets = pals,
                movimentos = movs,
                proximoId = o.optLong("proximoId", 1),
                proximoPallet = o.optLong("proximoPallet", 1),
                minimos = o.optJSONObject("minimos")?.let { j ->
                    j.keys().asSequence().associateWith { k -> j.getDouble(k) }
                } ?: emptyMap(),
                ultimoBackupAuto = o.optLong("ultimoBackupAuto", 0),
            )
        }

        /** Pallets antigos (sem número) ganham a numeração do seu material, na ordem de entrada. */
        private fun numerar(lista: List<Pallet>): List<Pallet> {
            if (lista.none { it.numero == 0 }) return lista
            val novos = mutableMapOf<Long, Pallet>()
            lista.groupBy { it.materialId }.forEach { (_, ps) ->
                var n = ps.maxOf { it.numero }
                ps.filter { it.numero == 0 }.sortedBy { it.criadoEm }.forEach { novos[it.id] = it.copy(numero = ++n) }
            }
            return lista.map { novos[it.id] ?: it }
        }

        private fun JSONArray.objetos(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
    }
}

/** Guarda tudo num arquivo dentro do app. Salva de forma segura (arquivo temporário + troca). */
class Armazem(private val arquivo: File) {
    fun carregar(): Dados {
        if (!arquivo.exists()) return Dados()
        return try {
            Dados.deJson(JSONObject(arquivo.readText()))
        } catch (e: Exception) {
            // Não apaga nada: guarda o arquivo com problema para dar pra recuperar depois
            arquivo.copyTo(File(arquivo.parentFile, "estoque-com-erro-${System.currentTimeMillis()}.json"), overwrite = true)
            Dados()
        }
    }

    fun salvar(d: Dados) {
        val tmp = File(arquivo.parentFile, arquivo.name + ".tmp")
        tmp.writeText(d.paraJson().toString())
        if (!tmp.renameTo(arquivo)) {
            arquivo.writeText(d.paraJson().toString())
            tmp.delete()
        }
    }
}

/**
 * Conteúdo do QR code: EST1|P00012|PP preto|Vitaciclo|805
 * O app usa o código (P00012) para achar o pallet. Material, fornecedor e peso vão juntos
 * para que outro celular consiga cadastrar o pallet só lendo a etiqueta.
 */
object CodigoQR {
    private const val PREFIXO = "EST1"

    data class Lido(val codigo: String, val nome: String, val fornecedor: String, val peso: Double)

    fun montar(p: Pallet, m: Material): String =
        listOf(PREFIXO, p.codigo, limpar(m.nome), limpar(m.fornecedor), numeroSimples(p.pesoAtual))
            .joinToString("|")

    fun ler(texto: String): Lido? {
        val partes = texto.trim().split("|")
        if (partes.size < 5 || partes[0] != PREFIXO) return null
        val peso = partes[4].toDoubleOrNull() ?: return null
        if (partes[1].isBlank()) return null
        return Lido(partes[1].trim(), partes[2].trim(), partes[3].trim(), peso)
    }

    private fun limpar(s: String) = s.replace("|", "/").trim()
    private fun numeroSimples(v: Double): String =
        if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale.US, "%.2f", v)
}

private val formatoNumero: NumberFormat
    get() = NumberFormat.getNumberInstance(Locale("pt", "BR")).apply { maximumFractionDigits = 2 }

fun kg(v: Double): String = formatoNumero.format(v) + " kg"

/** Aceita "805", "805,5", "805.5" e "1.250,5". */
fun lerNumero(s: String): Double? {
    var t = s.trim().replace(" ", "")
    if (t.isEmpty()) return null
    t = if (t.contains(",")) t.replace(".", "").replace(",", ".") else t
    return t.toDoubleOrNull()
}

fun dataHora(ms: Long): String = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date(ms))
fun dataCurta(ms: Long): String = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(ms))

/** Para comparar textos lidos da foto: maiúsculo, sem acento, só letras e números. */
fun normalizar(t: String): String = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{M}"), "").uppercase().filter { it.isLetterOrDigit() }

/** 500.0 -> "500" · 512.5 -> "512,5" (para preencher campos). */
fun numeroCampo(v: Double): String =
    if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale("pt", "BR"), "%.2f", v).trimEnd('0').trimEnd(',')
