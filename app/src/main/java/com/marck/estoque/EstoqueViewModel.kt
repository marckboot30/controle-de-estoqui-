package com.marck.estoque

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import org.json.JSONObject
import java.io.File

sealed interface Tela {
    data object Estoque : Tela
    data object Escanear : Tela
    data class NovoPallet(val materialId: Long? = null) : Tela
    data object Historico : Tela
    data object Backup : Tela
    data class ListaPallets(val materialId: Long) : Tela
    data class DetalhePallet(val palletId: Long) : Tela
    data class Etiqueta(val palletId: Long, val nova: Boolean) : Tela
    data class Desconhecido(val lido: CodigoQR.Lido) : Tela
    data class ListaStatus(val status: Status) : Tela
    data class Feito(val palletId: Long, val mensagem: String) : Tela
}

class EstoqueViewModel(app: Application) : AndroidViewModel(app) {
    private val armazem = Armazem(File(app.filesDir, "estoque.json"))

    var dados by mutableStateOf(armazem.carregar())
        private set
    var pilha by mutableStateOf(listOf<Tela>(Tela.Estoque))
        private set
    var aviso by mutableStateOf<String?>(null)
    /** Área escolhida na tela de estoque (null = todas). */
    var filtroCategoria by mutableStateOf<Categoria?>(null)

    val tela: Tela get() = pilha.last()

    // ---------- Navegação ----------
    fun abrirAba(t: Tela) { pilha = listOf(t) }
    fun ir(t: Tela) { pilha = pilha + t }
    fun trocar(t: Tela) { pilha = pilha.dropLast(1) + t }
    fun voltar() { if (pilha.size > 1) pilha = pilha.dropLast(1) }

    // ---------- Consultas ----------
    fun material(id: Long) = dados.materiais.firstOrNull { it.id == id }
    fun pallet(id: Long) = dados.pallets.firstOrNull { it.id == id }
    fun movimentosDe(palletId: Long) =
        dados.movimentos.filter { it.palletId == palletId }.sortedByDescending { it.data }

    private fun salvar(novo: Dados) {
        dados = novo
        armazem.salvar(novo)
    }

    private fun agora() = System.currentTimeMillis()

    // ---------- Cadastro ----------
    fun criarMaterial(nome: String, fornecedor: String, codigoProduto: String = "", categoria: Categoria = Categoria.RECICLADO): Material {
        val n = siglasEmMaiusculo(nome.trim())
        val f = fornecedor.trim()
        val c = codigoProduto.trim()
        dados.materiais.firstOrNull { it.nome.equals(n, true) && it.fornecedor.equals(f, true) }?.let { existente ->
            if (c.isNotEmpty() && existente.codigoProduto.isBlank()) {
                val atualizado = existente.copy(codigoProduto = c)
                salvar(dados.copy(materiais = dados.materiais.map { if (it.id == existente.id) atualizado else it }))
                return atualizado
            }
            return existente
        }
        val m = Material(dados.proximoId, n, f, siglaPara(n, f, dados.materiais.map { it.sigla }), c, categoria)
        salvar(dados.copy(materiais = dados.materiais + m, proximoId = dados.proximoId + 1))
        return m
    }

    /** "Pp preto" -> "PP preto", "pead branco" -> "PEAD branco". */
    private fun siglasEmMaiusculo(t: String): String {
        val siglas = setOf("PP", "PE", "PEAD", "PEBD", "PET", "PS", "ABS", "PVC", "PA", "PC", "EVA", "TPE", "TPU", "HDPE", "LDPE")
        return t.split(" ").joinToString(" ") { w -> if (w.uppercase() in siglas) w.uppercase() else w }
    }

    fun mudarCategoria(materialId: Long, categoria: Categoria) {
        salvar(dados.copy(materiais = dados.materiais.map { if (it.id == materialId) it.copy(categoria = categoria) else it }))
    }

    fun criarPallet(materialId: Long, peso: Double, codigoFixo: String? = null): Pallet {
        // Cada material/fornecedor tem a sua contagem: 1, 2, 3…
        var numero = (dados.pallets.filter { it.materialId == materialId }.maxOfOrNull { it.numero } ?: 0) + 1
        val existentes = dados.pallets.map { it.codigo.uppercase() }.toSet()
        val sigla = material(materialId)?.sigla?.ifBlank { null } ?: "M$materialId"
        fun codigoDe(n: Int) = "$sigla-" + n.toString().padStart(3, '0')
        var codigo = codigoFixo ?: codigoDe(numero)
        if (codigoFixo == null) {
            while (codigo.uppercase() in existentes) codigo = codigoDe(++numero)
        }
        val id = dados.proximoId
        val p = Pallet(id, codigo, materialId, peso, peso, Status.ESTOQUE, agora(), numero = numero)
        val tipo = if (codigoFixo != null) TipoMov.IMPORTADO else TipoMov.ENTRADA
        val mov = Movimento(id + 1, id, tipo, peso, peso, agora())
        salvar(
            dados.copy(
                pallets = dados.pallets + p,
                movimentos = dados.movimentos + mov,
                proximoId = id + 2,
            )
        )
        return p
    }

    private fun registrar(p: Pallet, novo: Pallet, tipo: TipoMov, peso: Double, obs: String = "") {
        val mov = Movimento(dados.proximoId, p.id, tipo, peso, novo.pesoAtual, agora(), obs)
        salvar(
            dados.copy(
                pallets = dados.pallets.map { if (it.id == p.id) novo else it },
                movimentos = dados.movimentos + mov,
                proximoId = dados.proximoId + 1,
            )
        )
    }

    // ---------- Movimentos ----------
    /** Sai o pallet inteiro do estoque para a mistura. */
    fun retirar(id: Long) {
        val p = pallet(id) ?: return
        if (p.status != Status.ESTOQUE) return
        registrar(p, p.copy(status = Status.RETIRADO, pesoRetirado = p.pesoAtual), TipoMov.RETIRADA, p.pesoAtual)
        val m = material(p.materialId)
        aviso = "Removido p/ mistura: ${m?.titulo ?: ""} ${p.rotulo} (${kg(p.pesoAtual)})"
    }

    /** O pallet voltou da mistura: registra quanto sobrou. */
    fun retornar(id: Long, sobra: Double) {
        val p = pallet(id) ?: return
        if (p.status != Status.RETIRADO) return
        if (sobra <= 0.0) { acabou(id); return }
        val usado = (p.pesoRetirado - sobra).coerceAtLeast(0.0)
        registrar(
            p, p.copy(status = Status.ESTOQUE, pesoAtual = sobra), TipoMov.RETORNO, sobra,
            "Usado ${kg(usado)} dos ${kg(p.pesoRetirado)}",
        )
        aviso = "Voltou pro estoque: ${kg(sobra)} (usado ${kg(usado)})"
    }

    /** Usou tudo, não sobrou nada. */
    fun acabou(id: Long) {
        val p = pallet(id) ?: return
        val usado = if (p.status == Status.RETIRADO) p.pesoRetirado else p.pesoAtual
        registrar(p, p.copy(status = Status.ACABOU, pesoAtual = 0.0), TipoMov.ACABOU, usado, "Não sobrou nada")
        aviso = "${p.rotulo} finalizado: usado ${kg(usado)}"
    }

    /** Recontagem com o pallet no estoque. */
    fun ajustar(id: Long, novoPeso: Double) {
        val p = pallet(id) ?: return
        if (novoPeso <= 0.0) { acabou(id); return }
        registrar(p, p.copy(pesoAtual = novoPeso), TipoMov.AJUSTE, novoPeso, "Antes: ${kg(p.pesoAtual)}")
        aviso = "Peso atualizado: ${kg(novoPeso)}"
    }

    /** Última ação do pallet que pode ser desfeita (retirada, volta ou "usou tudo"). */
    fun ultimaDesfazivel(palletId: Long): Movimento? =
        movimentosDe(palletId).firstOrNull()?.takeIf { it.tipo in setOf(TipoMov.RETIRADA, TipoMov.RETORNO, TipoMov.ACABOU) }

    /** Desfaz a última ação do pallet (foi engano). */
    fun desfazer(palletId: Long) {
        val p = pallet(palletId) ?: return
        val mov = ultimaDesfazivel(palletId) ?: return
        val anterior = movimentosDe(palletId).drop(1).firstOrNull()
        val volta = when (mov.tipo) {
            TipoMov.RETIRADA -> p.copy(status = Status.ESTOQUE, pesoAtual = mov.peso, pesoRetirado = 0.0)
            TipoMov.RETORNO -> p.copy(status = Status.RETIRADO, pesoAtual = p.pesoRetirado)
            TipoMov.ACABOU ->
                if (anterior?.tipo == TipoMov.RETIRADA) p.copy(status = Status.RETIRADO, pesoAtual = p.pesoRetirado)
                else p.copy(status = Status.ESTOQUE, pesoAtual = anterior?.saldo ?: mov.peso)
            else -> return
        }
        salvar(
            dados.copy(
                pallets = dados.pallets.map { if (it.id == p.id) volta else it },
                movimentos = dados.movimentos.filter { it.id != mov.id },
            )
        )
        aviso = "Desfeito: ${mov.tipo.rotulo.lowercase()}"
    }

    fun excluir(id: Long) {
        salvar(
            dados.copy(
                pallets = dados.pallets.filter { it.id != id },
                movimentos = dados.movimentos.filter { it.palletId != id },
            )
        )
    }

    // ---------- Leitura do QR ----------
    /** Retorna false se o código não for de uma etiqueta do app (a câmera continua lendo). */
    fun processarLeitura(texto: String): Boolean {
        val lido = CodigoQR.ler(texto)
        val codigo = lido?.codigo ?: texto.trim()
        val p = dados.pallets.firstOrNull { it.codigo.equals(codigo, true) }
        return when {
            p != null -> { ir(Tela.DetalhePallet(p.id)); true }
            lido != null -> { ir(Tela.Desconhecido(lido)); true }
            else -> { aviso = "Esse código não é de uma etiqueta do Estoque"; false }
        }
    }

    fun cadastrarPelaEtiqueta(lido: CodigoQR.Lido) {
        dados.pallets.firstOrNull { it.codigo.equals(lido.codigo, true) }?.let {
            trocar(Tela.DetalhePallet(it.id)); return
        }
        val m = criarMaterial(lido.nome, lido.fornecedor)
        val p = criarPallet(m.id, lido.peso, lido.codigo.uppercase())
        aviso = "${m.titulo} ${p.rotulo} cadastrado"
        trocar(Tela.DetalhePallet(p.id))
    }

    // ---------- Backup ----------
    fun backupJson(): String = dados.paraJson().toString(2)

    fun restaurar(texto: String): Boolean = try {
        val d = Dados.deJson(JSONObject(texto))
        salvar(d)
        pilha = listOf(Tela.Estoque)
        aviso = "Backup restaurado: ${d.pallets.size} pallets"
        true
    } catch (e: Exception) {
        aviso = "Esse arquivo não é um backup válido do Estoque"
        false
    }
}
