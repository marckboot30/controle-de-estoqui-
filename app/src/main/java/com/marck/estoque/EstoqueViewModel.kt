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
    data object Mais : Tela
    data object SaidasPigmento : Tela
    data class EtiquetasLote(val palletIds: List<Long>) : Tela
    data object Relatorio : Tela
    data object Conferencia : Tela
    data object AjudaVoz : Tela
    data object ConfigBot : Tela
}

class EstoqueViewModel(app: Application) : AndroidViewModel(app) {
    init { Banco.iniciar(app) }

    /** Os dados ficam num lugar só, para o app, o botão da tela inicial e o Bot verem o mesmo estoque. */
    val dados: Dados get() = Banco.dados
    var pilha by mutableStateOf(listOf<Tela>(Tela.Estoque))
        private set
    var aviso by mutableStateOf<String?>(null)
    /** Área escolhida na tela de estoque (null = todas). */
    var filtroCategoria by mutableStateOf<Categoria?>(null)

    val tela: Tela get() = pilha.last()

    /** Última mistura/OP digitada, para não ter que digitar de novo em cada pallet. */
    var ultimaMistura by mutableStateOf("")

    /** Códigos lidos na conferência em andamento. */
    var conferidos by mutableStateOf(setOf<String>())

    /** Texto da busca na tela inicial (fica guardado ao voltar de um produto). */
    var buscaEstoque by mutableStateOf("")

    /** Produtos/fornecedores abertos na lista "No estoque" / "Removido p/ mistura". */
    var expandidos by mutableStateOf(setOf<String>())
    fun alternar(chave: String) { expandidos = if (chave in expandidos) expandidos - chave else expandidos + chave }

    // ---------- Voz ----------
    val fala = Fala.de(app)
    /** Ação entendida pela voz, esperando o "Confirma?". */
    var vozPendente by mutableStateOf<Acao?>(null)
        private set
    /** Resposta de uma pergunta ou dúvida, mostrada numa janela. */
    var vozResposta by mutableStateOf<String?>(null)
        private set
    var vozOuvido by mutableStateOf("")
        private set
    /** Pede para a tela abrir o microfone (depois de perguntar "Confirma?"). */
    var pedirEscuta by mutableStateOf(false)
    private var tentativasSimNao = 0
    /** O app fez uma pergunta ("De qual material?"): a próxima fala completa o comando. */
    var prefixoPergunta by mutableStateOf<String?>(null)
        private set
    private var repeticoesPergunta = 0
    /** true quando usado pelo botão da tela inicial ou pelo Bot (sem as telas do app). */
    var semTela = false
    /** Pedido para abrir o app numa tela (vindo do botão da tela inicial). */
    var destinoExterno by mutableStateOf<Destino?>(null)

    init {
        fazerBackupAutomatico()
    }

    private fun perguntar(texto: String) {
        fala.falar(texto) { if (vozPendente != null) pedirEscuta = true }
    }

    fun ouviu(alternativas: List<String>) {
        val pendente = vozPendente
        if (pendente != null) {
            when (Interprete.simOuNao(alternativas)) {
                true -> executarVoz(pendente)
                false -> cancelarVoz()
                null -> if (++tentativasSimNao < 2) perguntar("Não entendi. Fale sim ou não.")
                        else fala.falar("Toque em confirmar ou cancelar.")
            }
            return
        }
        vozOuvido = alternativas.first()
        vozResposta = null
        val prefixo = prefixoPergunta
        prefixoPergunta = null
        if (prefixo != null && Interprete.recusou(alternativas)) {
            responder("Tá bom.")
            return
        }
        val palletAberto = (tela as? Tela.DetalhePallet)?.palletId
        when (val r = Interprete.interpretar(alternativas, dados, palletAberto, ultimaMistura, prefixo = prefixo)) {
            is Resultado.Ok -> when (val a = r.acao) {
                is Acao.Responder -> responder(a.descricao)
                is Acao.Navegar -> {
                    if (semTela) destinoExterno = a.destino else irPara(a.destino)
                    fala.falar(a.descricao)
                }
                else -> {
                    tentativasSimNao = 0
                    vozPendente = a
                    perguntar(a.descricao + ". Confirma?")
                }
            }
            is Resultado.Duvida -> responder(r.mensagem)
            is Resultado.Pergunta -> {
                if (prefixo != null && r.prefixo == prefixo && ++repeticoesPergunta >= 2) {
                    repeticoesPergunta = 0
                    responder("Não entendi. Tente de novo, falando o comando inteiro.")
                } else {
                    if (prefixo == null) repeticoesPergunta = 0
                    prefixoPergunta = r.prefixo
                    vozResposta = r.mensagem
                    // Já abre o microfone para a resposta
                    fala.falar(r.mensagem) { if (prefixoPergunta != null && vozPendente == null) pedirEscuta = true }
                }
            }
            Resultado.NaoEntendi -> {
                vozResposta = "Não entendi esse comando. Veja exemplos em Mais opções → Comandos de voz."
                fala.falar("Não entendi. Tente de novo.")
            }
        }
    }

    private fun responder(texto: String) {
        vozResposta = texto
        fala.falar(texto)
    }

    fun fecharResposta() {
        vozResposta = null
        prefixoPergunta = null
        fala.parar()
    }

    fun cancelarVoz() {
        vozPendente = null
        pedirEscuta = false
        fala.falar("Cancelado.")
    }

    fun irPara(d: Destino) {
        when (d) {
            Destino.ESTOQUE -> abrirAba(Tela.Estoque)
            Destino.ESCANEAR -> abrirAba(Tela.Escanear)
            Destino.NOVO -> abrirAba(Tela.NovoPallet())
            Destino.HISTORICO -> abrirAba(Tela.Historico)
            Destino.RELATORIO -> ir(Tela.Relatorio)
            Destino.CONFERENCIA -> ir(Tela.Conferencia)
            Destino.AJUDA -> ir(Tela.AjudaVoz)
        }
    }

    /** Mostra a tela de "feito": troca a tela do pallet se ela estiver aberta. */
    private fun mostrarFeito(palletId: Long, mensagem: String) {
        val t = Tela.Feito(palletId, mensagem)
        if ((tela as? Tela.DetalhePallet)?.palletId == palletId) trocar(t) else ir(t)
    }

    /** Faz a ação confirmada e fala o resultado. [aoTerminar] é chamado quando acabar de falar. */
    fun executarVoz(a: Acao, aoTerminar: (() -> Unit)? = null) {
        vozPendente = null
        pedirEscuta = false
        val dentroDoPallet = { id: Long -> (tela as? Tela.DetalhePallet)?.palletId == id }
        val msg: String = when (a) {
            is Acao.Entrada -> {
                val p = criarPallet(a.materialId, a.peso)
                val m = material(a.materialId)
                aviso = "${m?.titulo ?: ""} ${p.rotulo} cadastrado"
                if (!semTela) ir(Tela.Etiqueta(p.id, nova = true))
                "Pronto. ${m?.nome ?: ""} pallet número ${p.numero} cadastrado com ${kg(p.pesoAtual)}. " +
                    if (semTela) "Abra o app pra imprimir a etiqueta." else "Imprima a etiqueta."
            }
            is Acao.Retirar -> {
                retirar(a.palletId, a.mistura)
                if (!semTela) mostrarFeito(a.palletId, "Removido para a mistura")
                "Pronto. " + (aviso ?: "Removido para a mistura.")
            }
            is Acao.Retornar -> {
                retornar(a.palletId, a.sobra)
                if (!semTela) mostrarFeito(a.palletId, "Voltou pro estoque")
                "Pronto. " + (aviso ?: "Voltou pro estoque.")
            }
            is Acao.Consumir -> {
                consumir(a.palletId, a.kg, a.mistura)
                val resta = pallet(a.palletId)?.pesoAtual ?: 0.0
                if (!semTela) mostrarFeito(a.palletId, if (resta > 0) "Baixa de ${kg(a.kg)} — restam" else "Baixa de ${kg(a.kg)} — pallet acabou")
                "Pronto. " + (aviso ?: "Baixa feita.")
            }
            is Acao.Acabou -> {
                acabou(a.palletId)
                if (!semTela) mostrarFeito(a.palletId, "Pallet finalizado (usou tudo)")
                "Pronto. " + (aviso ?: "Pallet finalizado.")
            }
            is Acao.Ajustar -> {
                ajustar(a.palletId, a.peso)
                if (!semTela && !dentroDoPallet(a.palletId)) ir(Tela.DetalhePallet(a.palletId))
                "Pronto. " + (aviso ?: "Peso atualizado.")
            }
            is Acao.Desfazer -> {
                desfazer(a.palletId)
                if (!semTela && !dentroDoPallet(a.palletId)) ir(Tela.DetalhePallet(a.palletId))
                "Pronto. " + (aviso ?: "Desfeito.")
            }
            is Acao.Responder -> a.descricao
            is Acao.Navegar -> { if (!semTela) irPara(a.destino); a.descricao }
        }
        fala.falar(msg, aoTerminar)
    }

    /** Uma vez por dia salva uma cópia em Documentos/Estoque (fica no celular mesmo se desinstalar o app). */
    fun fazerBackupAutomatico(forcar: Boolean = false) {
        val agora = System.currentTimeMillis()
        if (!forcar && agora - dados.ultimoBackupAuto < 20 * 60 * 60 * 1000L) return
        if (dados.pallets.isEmpty() && !forcar) return
        val ok = BackupAuto.salvar(getApplication(), backupJson())
        if (ok) salvar(dados.copy(ultimoBackupAuto = agora))
        if (forcar) aviso = if (ok) "Backup salvo em Documentos/Estoque" else "Não consegui salvar o backup"
    }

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
        Banco.salvar(novo)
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

    /** Vários pallets iguais de uma vez (mesmo produto, fornecedor e peso), cada um com seu Nº e etiqueta. */
    fun criarPallets(materialId: Long, peso: Double, quantidade: Int, lote: String = ""): List<Pallet> =
        (1..quantidade.coerceIn(1, 500)).map { criarPallet(materialId, peso, lote = lote) }

    /** Informa ou corrige o lote de um pallet. */
    fun editarLote(palletId: Long, lote: String) {
        salvar(dados.copy(pallets = dados.pallets.map { if (it.id == palletId) it.copy(lote = lote.trim()) else it }))
        aviso = if (lote.isBlank()) "Lote apagado" else "Lote salvo: ${lote.trim()}"
    }

    /** Corrige nome, fornecedor ou código de um produto (as etiquetas já impressas continuam valendo). */
    fun editarMaterial(id: Long, nome: String, fornecedor: String, codigoProduto: String) {
        if (nome.isBlank() || fornecedor.isBlank()) return
        // Se já existe outro produto com o mesmo nome e fornecedor, junta os dois
        val igual = dados.materiais.firstOrNull {
            it.id != id && it.nome.trim().equals(nome.trim(), true) && it.fornecedor.trim().equals(fornecedor.trim(), true)
        }
        if (igual != null) {
            var n = dados.pallets.filter { it.materialId == igual.id }.maxOfOrNull { it.numero } ?: 0
            val movidos = dados.pallets.filter { it.materialId == id }.sortedBy { it.criadoEm }
                .associate { it.id to it.copy(materialId = igual.id, numero = ++n) }
            val cod = codigoProduto.trim().ifBlank { igual.codigoProduto }
            salvar(dados.copy(
                materiais = dados.materiais.filter { it.id != id }.map { if (it.id == igual.id) it.copy(codigoProduto = cod) else it },
                pallets = dados.pallets.map { movidos[it.id] ?: it },
            ))
            aviso = "Juntado com ${igual.titulo}: ${movidos.size} pallets (renumerados)"
            if (tela is Tela.ListaPallets) trocar(Tela.ListaPallets(igual.id))
            return
        }
        salvar(dados.copy(materiais = dados.materiais.map {
            if (it.id == id) {
                // Sigla nova só para os próximos pallets (os já etiquetados mantêm o código)
                val sigla = siglaPara(nome.trim(), fornecedor.trim(), dados.materiais.filter { o -> o.id != id }.map { o -> o.sigla })
                it.copy(nome = nome.trim(), fornecedor = fornecedor.trim(), codigoProduto = codigoProduto.trim(), sigla = sigla)
            } else it
        }))
        aviso = "Produto atualizado"
    }

    fun criarPallet(materialId: Long, peso: Double, codigoFixo: String? = null, lote: String = ""): Pallet {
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
        val p = Pallet(id, codigo, materialId, peso, peso, Status.ESTOQUE, agora(), numero = numero, lote = lote.trim())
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
    fun retirar(id: Long, mistura: String = "") {
        val p = pallet(id) ?: return
        if (p.status != Status.ESTOQUE) return
        val mis = mistura.trim()
        ultimaMistura = mis
        registrar(
            p, p.copy(status = Status.RETIRADO, pesoRetirado = p.pesoAtual), TipoMov.RETIRADA, p.pesoAtual,
            if (mis.isNotEmpty()) "Mistura: $mis" else "",
        )
        val m = material(p.materialId)
        aviso = "Removido p/ mistura: ${m?.titulo ?: ""} ${p.rotulo} (${kg(p.pesoAtual)})"
    }

    /**
     * Pigmento: sai só um pouco (7, 10, 25 kg) e não volta. Desconta do pallet, que fica no estoque
     * com o saldo; quando chega a zero, o pallet é finalizado.
     */
    fun consumir(id: Long, kgSaiu: Double, mistura: String = ""): Boolean {
        val p = pallet(id) ?: return false
        if (p.status != Status.ESTOQUE || kgSaiu <= 0.0 || kgSaiu > p.pesoAtual + 0.001) return false
        val mis = mistura.trim()
        ultimaMistura = mis
        val resta = (p.pesoAtual - kgSaiu).coerceAtLeast(0.0)
        val novo = if (resta < 0.001) p.copy(pesoAtual = 0.0, status = Status.ACABOU) else p.copy(pesoAtual = resta)
        registrar(p, novo, TipoMov.CONSUMO, kgSaiu, if (mis.isNotEmpty()) "Mistura: $mis" else "")
        val m = material(p.materialId)
        aviso = "Baixa de ${kg(kgSaiu)} de ${m?.nome ?: ""}: restam ${kg(novo.pesoAtual)}"
        return true
    }

    /**
     * Pigmento: chegou mais do mesmo produto (25, 100 kg…). Soma no pallet que já existe,
     * em vez de criar um pallet novo para cada entrega. Também reativa um pallet que tinha acabado.
     */
    fun somar(id: Long, kgEntrou: Double, lote: String = ""): Boolean {
        val p = pallet(id) ?: return false
        if (kgEntrou <= 0.0 || p.status == Status.RETIRADO) return false
        val base = if (p.status == Status.ACABOU) 0.0 else p.pesoAtual
        val l = lote.trim()
        val novo = p.copy(
            pesoAtual = base + kgEntrou,
            pesoEntrada = p.pesoEntrada + kgEntrou,
            status = Status.ESTOQUE,
            lote = if (l.isNotEmpty()) l else p.lote,
        )
        registrar(p, novo, TipoMov.ENTRADA, kgEntrou, OBS_SOMADO + if (l.isNotEmpty()) " · lote $l" else "")
        val m = material(p.materialId)
        aviso = "Entrada de ${kg(kgEntrou)} em ${m?.nome ?: ""}: agora tem ${kg(novo.pesoAtual)}"
        return true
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
        movimentosDe(palletId).firstOrNull()?.takeIf {
            it.tipo in setOf(TipoMov.RETIRADA, TipoMov.RETORNO, TipoMov.ACABOU, TipoMov.CONSUMO) ||
                (it.tipo == TipoMov.ENTRADA && it.obs.startsWith(OBS_SOMADO))
        }

    /** Desfaz a última ação do pallet (foi engano). */
    fun desfazer(palletId: Long) {
        val p = pallet(palletId) ?: return
        val mov = ultimaDesfazivel(palletId) ?: return
        val anterior = movimentosDe(palletId).drop(1).firstOrNull()
        val volta = when (mov.tipo) {
            TipoMov.RETIRADA -> p.copy(status = Status.ESTOQUE, pesoAtual = mov.peso, pesoRetirado = 0.0)
            TipoMov.RETORNO -> p.copy(status = Status.RETIRADO, pesoAtual = p.pesoRetirado)
            TipoMov.CONSUMO -> p.copy(status = Status.ESTOQUE, pesoAtual = p.pesoAtual + mov.peso)
            TipoMov.ENTRADA -> {
                val resta = (p.pesoAtual - mov.peso).coerceAtLeast(0.0)
                p.copy(
                    pesoAtual = resta,
                    pesoEntrada = (p.pesoEntrada - mov.peso).coerceAtLeast(0.0),
                    status = if (resta < 0.001) Status.ACABOU else Status.ESTOQUE,
                )
            }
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

    // ---------- Estoque mínimo ----------
    fun minimoDe(nome: String): Double = dados.minimos[nome.trim().lowercase()] ?: 0.0

    fun definirMinimo(nome: String, kgMin: Double) {
        val chave = nome.trim().lowercase()
        val novo = if (kgMin <= 0) dados.minimos - chave else dados.minimos + (chave to kgMin)
        salvar(dados.copy(minimos = novo))
    }

    data class Falta(val nome: String, val temKg: Double, val minimoKg: Double)

    /** Produtos com estoque abaixo do mínimo (somando todos os fornecedores). */
    fun abaixoDoMinimo(): List<Falta> = dados.minimos.mapNotNull { (chave, min) ->
        val mats = dados.materiais.filter { it.nome.trim().lowercase() == chave }
        val ids = mats.map { it.id }.toSet()
        val tem = dados.pallets.filter { it.materialId in ids && it.status == Status.ESTOQUE }.sumOf { it.pesoAtual }
        if (tem < min) Falta(mats.firstOrNull()?.nome ?: chave, tem, min) else null
    }.sortedBy { it.nome.lowercase() }

    // ---------- Usar o mais antigo primeiro ----------
    /** Pallet mais antigo do mesmo produto e fornecedor que ainda está no estoque. */
    fun maisAntigoQue(p: Pallet): Pallet? = dados.pallets
        .filter { it.materialId == p.materialId && it.status == Status.ESTOQUE && it.id != p.id && it.criadoEm < p.criadoEm }
        .minByOrNull { it.criadoEm }

    // ---------- Relatório ----------
    data class Uso(val palletId: Long, val materialId: Long, val kg: Double, val data: Long, val mistura: String)

    /** Quanto foi usado de verdade na mistura (saiu − sobrou), por volta/finalização. */
    fun usos(): List<Uso> {
        val lista = mutableListOf<Uso>()
        dados.movimentos.groupBy { it.palletId }.forEach { (pid, movs) ->
            val p = pallet(pid) ?: return@forEach
            var saiu = 0.0
            var mistura = ""
            movs.sortedBy { it.data }.forEach { mv ->
                when (mv.tipo) {
                    TipoMov.RETIRADA -> { saiu = mv.peso; mistura = mv.obs.removePrefix("Mistura: ").takeIf { mv.obs.startsWith("Mistura: ") } ?: "" }
                    TipoMov.RETORNO -> { lista += Uso(pid, p.materialId, (saiu - mv.peso).coerceAtLeast(0.0), mv.data, mistura); saiu = 0.0 }
                    TipoMov.ACABOU -> { lista += Uso(pid, p.materialId, mv.peso, mv.data, mistura); saiu = 0.0 }
                    TipoMov.CONSUMO -> lista += Uso(
                        pid, p.materialId, mv.peso, mv.data,
                        if (mv.obs.startsWith("Mistura: ")) mv.obs.removePrefix("Mistura: ") else "",
                    )
                    else -> {}
                }
            }
        }
        return lista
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


/** Marca no histórico as entradas somadas a um pallet que já existia. */
const val OBS_SOMADO = "Somado ao pallet"
