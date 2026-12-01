package com.marck.estoque

/**
 * Entende o que foi falado e transforma em uma ação do estoque.
 * Não usa internet nem IA paga: os comandos de estoque seguem sempre o mesmo padrão
 * (o que fazer + produto + fornecedor + peso/número do pallet).
 *
 * Exemplos:
 *  "entrada de 800 quilos de PP preto da RG"
 *  "chegaram 32 sacos de margarina da Vitaciclo"
 *  "tira o pallet 3 do PP preto da RG pra mistura OP 45"
 *  "sobrou 500"  (com o pallet aberto)
 *  "usou tudo" · "recontagem 780" · "desfaz"
 *  "quanto tem de PP preto?" · "o que está faltando?" · "o que tem na mistura?"
 */

enum class Destino { ESTOQUE, ESCANEAR, NOVO, HISTORICO, RELATORIO, CONFERENCIA, AJUDA }

sealed interface Acao {
    val descricao: String

    data class Responder(override val descricao: String) : Acao
    data class Navegar(val destino: Destino, override val descricao: String) : Acao
    data class Entrada(val materialId: Long, val peso: Double, override val descricao: String) : Acao
    data class Retirar(val palletId: Long, val mistura: String, override val descricao: String) : Acao
    data class Retornar(val palletId: Long, val sobra: Double, override val descricao: String) : Acao
    /** Pigmento: baixa só dos quilos que saíram (o pallet continua no estoque). */
    data class Consumir(val palletId: Long, val kg: Double, val mistura: String, override val descricao: String) : Acao
    data class Acabou(val palletId: Long, override val descricao: String) : Acao
    data class Ajustar(val palletId: Long, val peso: Double, override val descricao: String) : Acao
    data class Desfazer(val palletId: Long, override val descricao: String) : Acao
}

sealed interface Resultado {
    data class Ok(val acao: Acao) : Resultado
    data class Duvida(val mensagem: String) : Resultado
    /** Falta um dado: pergunta e a próxima fala é juntada no fim de [prefixo]. */
    data class Pergunta(val mensagem: String, val prefixo: String) : Resultado
    data object NaoEntendi : Resultado
}

object Interprete {

    /** O reconhecimento devolve várias opções do que ouviu; usa a primeira que fizer sentido. */
    fun interpretar(
        alternativas: List<String>, d: Dados, palletAtual: Long?, ultimaMistura: String, kgSaco: Double = 25.0,
        /** Resposta a uma pergunta do app ("De qual material?"): junta com o que já tinha sido falado. */
        prefixo: String? = null,
    ): Resultado {
        // Primeiro a resposta junto com a pergunta; só se nada fizer sentido, a fala sozinha
        if (prefixo != null) {
            val r = melhor(alternativas.map { "$prefixo $it" }, d, palletAtual, ultimaMistura, kgSaco)
            if (r != Resultado.NaoEntendi) return r
        }
        return melhor(alternativas, d, palletAtual, ultimaMistura, kgSaco)
    }

    private fun melhor(frases: List<String>, d: Dados, palletAtual: Long?, ultimaMistura: String, kgSaco: Double): Resultado {
        var duvida: Resultado? = null
        for (a in frases) {
            when (val r = interpretar(a, d, palletAtual, ultimaMistura, kgSaco)) {
                is Resultado.Ok -> return r
                is Resultado.Duvida, is Resultado.Pergunta -> if (duvida == null) duvida = r
                Resultado.NaoEntendi -> {}
            }
        }
        return duvida ?: Resultado.NaoEntendi
    }

    /** "não", "nenhum", "deixa pra lá" como resposta a uma pergunta. */
    fun recusou(alternativas: List<String>): Boolean = alternativas.any {
        val t = preparar(it)
        t.matches(Regex("""(nao|nenhum|nenhuma|nada|deixa|deixa pra la|cancela|esquece|nao precisa|nao obrigado)( .*)?""")) &&
            !Regex("""\d""").containsMatchIn(t)
    }

    fun interpretar(frase: String, d: Dados, palletAtual: Long?, ultimaMistura: String, kgSaco: Double = 25.0): Resultado {
        val t = preparar(frase)
        if (t.isBlank()) return Resultado.NaoEntendi
        val c = Ctx(t, d, palletAtual?.let { id -> d.pallets.firstOrNull { it.id == id } }, ultimaMistura, kgSaco)
        return when {
            tem(t, R_AJUDA) -> ok(Acao.Navegar(Destino.AJUDA, "Esses são os comandos de voz"))
            tem(t, R_NAVEGAR) -> navegar(t)
            tem(t, R_DESFAZER) -> desfazer(c)
            tem(t, R_ACABOU) && !tem(t, R_PERGUNTA) -> acabou(c)
            tem(t, R_RESUMO) -> ok(Acao.Responder(resumoGeral(d)))
            tem(t, R_PERGUNTA) -> consulta(c)
            tem(t, R_RETORNO) -> retorno(c)
            tem(t, R_AJUSTE) -> ajuste(c)
            tem(t, R_ENTRADA) -> entrada(c)
            tem(t, R_MINIMO) -> faltando(d)
            tem(t, R_RETIRADA) -> retirada(c)
            // Com o pallet aberto e só um número falado: na mistura = quanto sobrou
            c.atual?.status == Status.RETIRADO && c.pesoFalado() != null -> retorno(c)
            c.materiais().isNotEmpty() -> consulta(c)
            else -> Resultado.NaoEntendi
        }
    }

    /** Resposta para "Confirma?": true = sim, false = não, null = não entendi. */
    fun simOuNao(alternativas: List<String>): Boolean? {
        for (a in alternativas) {
            val t = preparar(a)
            if (tem(t, R_NAO)) return false
            if (tem(t, R_SIM)) return true
        }
        return null
    }

    // ------------------------------------------------------------------
    // Ações
    // ------------------------------------------------------------------

    private fun entrada(c: Ctx): Resultado {
        val alvo = c.materiais()
        if (alvo.isEmpty()) {
            return duvida(
                "Não achei esse produto no estoque. Fale o nome e o fornecedor como está cadastrado, " +
                    "ex.: \"entrada de 800 quilos de PP preto da RG\". Produto novo é cadastrado pela tela Novo pallet."
            )
        }
        if (alvo.size > 1) return escolher(c, alvo)
        val m = alvo.first()
        val peso = c.pesoFalado() ?: return pergunta("Quantos quilos chegaram de ${m.titulo}?", c.t)
        if (peso.valor <= 0) return duvida("O peso precisa ser maior que zero.")
        val prox = (c.d.pallets.filter { it.materialId == m.id }.maxOfOrNull { it.numero } ?: 0) + 1
        val sacos = if (peso.sacos != null) " (${numeroCampo(peso.sacos)} sacos de ${numeroCampo(c.kgSaco)} kg)" else ""
        return ok(
            Acao.Entrada(
                m.id, peso.valor,
                "Entrada de ${kg(peso.valor)}$sacos de ${m.nome} da ${m.fornecedor}. Vai ser o pallet nº $prox",
            )
        )
    }

    private fun retirada(c: Ctx): Resultado {
        val (p, erro) = c.pallet(setOf(Status.ESTOQUE), "no estoque", fifo = true)
        if (p == null) return erro!!
        if (p.status != Status.ESTOQUE) {
            return duvida("O ${nome(c, p)} não está no estoque (${p.status.rotulo.lowercase()}).")
        }
        val falada = c.mistura()
        val mistura = falada ?: c.ultimaMistura
        val txtMistura = if (mistura.isNotBlank()) ", mistura ${mistura}" else ""
        val antigo = c.d.pallets.filter {
            it.materialId == p.materialId && it.status == Status.ESTOQUE && it.id != p.id && it.criadoEm < p.criadoEm
        }.minByOrNull { it.criadoEm }
        val aviso = if (antigo != null) ". Atenção: o ${antigo.rotulo.lowercase()} é mais antigo" else ""
        // Pigmento sai aos poucos e não volta: pergunta quantos quilos saíram
        val mat = c.d.materiais.firstOrNull { it.id == p.materialId }
        if (mat?.categoria == Categoria.PIGMENTO) {
            val temPeso = c.temPesoComUnidade() || R_SAIU.containsMatchIn(c.t)
            val peso = if (temPeso) c.pesoFalado(depoisDe = R_SAIU) else null
            if (peso == null || peso.valor <= 0.0) {
                return pergunta("Quantos quilos saíram do ${nome(c, p)}? Ele tem ${kg(p.pesoAtual)}.", c.t + " saiu")
            }
            if (peso.valor > p.pesoAtual + 0.001) return duvida("O ${nome(c, p)} só tem ${kg(p.pesoAtual)}.")
            return ok(Acao.Consumir(
                p.id, peso.valor, mistura,
                "Dar baixa de ${kg(peso.valor)} do ${nome(c, p)}$txtMistura. Fica ${kg(p.pesoAtual - peso.valor)}",
            ))
        }
        return ok(Acao.Retirar(p.id, mistura, "Tirar pra mistura o ${nome(c, p)}, ${kg(p.pesoAtual)}$txtMistura$aviso"))
    }

    private fun retorno(c: Ctx): Resultado {
        val (p, erro) = c.pallet(setOf(Status.RETIRADO), "na mistura", fifo = false)
        if (p == null) return erro!!
        if (p.status != Status.RETIRADO) return duvida("O ${nome(c, p)} não está na mistura.")
        val peso = c.pesoFalado(depoisDe = R_RETORNO)
            ?: return pergunta("Quanto sobrou do ${nome(c, p)}? Saíram ${kg(p.pesoRetirado)}.", "${c.t} sobrou")
        if (peso.valor <= 0.0) return acabou(c)
        if (peso.valor > p.pesoRetirado) {
            return duvida("Sobrou ${kg(peso.valor)}? É mais do que saiu (${kg(p.pesoRetirado)}). Confira o peso.")
        }
        val usado = p.pesoRetirado - peso.valor
        return ok(
            Acao.Retornar(p.id, peso.valor, "O ${nome(c, p)} volta pro estoque com ${kg(peso.valor)}. Foi usado ${kg(usado)}")
        )
    }

    private fun acabou(c: Ctx): Resultado {
        val (p, erro) = c.pallet(setOf(Status.RETIRADO), "na mistura", fifo = false)
        if (p == null) return erro!!
        if (p.status == Status.ACABOU) return duvida("O ${nome(c, p)} já foi todo usado.")
        val usado = if (p.status == Status.RETIRADO) p.pesoRetirado else p.pesoAtual
        return ok(Acao.Acabou(p.id, "O ${nome(c, p)} foi todo usado (${kg(usado)}) e sai do estoque"))
    }

    private fun ajuste(c: Ctx): Resultado {
        val (p, erro) = c.pallet(emptySet(), "", fifo = false)
        if (p == null) return erro!!
        if (p.status != Status.ESTOQUE) {
            return duvida("O ${nome(c, p)} está ${p.status.rotulo.lowercase()}. Recontagem só com o pallet no estoque.")
        }
        val peso = c.pesoFalado(depoisDe = R_AJUSTE)
            ?: return pergunta("Qual o peso certo do ${nome(c, p)}?", "${c.t} recontagem")
        return ok(Acao.Ajustar(p.id, peso.valor, "Recontagem do ${nome(c, p)}: de ${kg(p.pesoAtual)} pra ${kg(peso.valor)}"))
    }

    private fun desfazer(c: Ctx): Resultado {
        val desfaziveis = setOf(TipoMov.RETIRADA, TipoMov.RETORNO, TipoMov.ACABOU)
        fun ultimoDe(pid: Long) = c.d.movimentos.filter { it.palletId == pid }.maxByOrNull { it.data }
        val explicito = c.palletExplicito()
        val pid = when {
            explicito.first != null -> explicito.first!!.id
            explicito.second != null -> return explicito.second!!
            c.atual != null -> c.atual.id
            else -> c.d.movimentos.filter { it.tipo in desfaziveis && ultimoDe(it.palletId)?.id == it.id }
                .maxByOrNull { it.data }?.palletId ?: return duvida("Não tem nada para desfazer.")
        }
        val p = c.d.pallets.firstOrNull { it.id == pid } ?: return duvida("Não achei esse pallet.")
        val mov = ultimoDe(pid)?.takeIf { it.tipo in desfaziveis }
            ?: return duvida("O ${nome(c, p)} não tem retirada, volta ou finalização para desfazer.")
        return ok(Acao.Desfazer(pid, "Desfazer \"${mov.tipo.rotulo.lowercase()}\" do ${nome(c, p)}, feito em ${dataHora(mov.data)}"))
    }

    // ------------------------------------------------------------------
    // Consultas (só respondem, não mudam nada)
    // ------------------------------------------------------------------

    private fun consulta(c: Ctx): Resultado {
        val t = c.t
        val d = c.d
        if (tem(t, R_MINIMO)) return faltando(d)
        val mats = c.materiais()
        if (mats.isEmpty() && tem(t, R_NA_MISTURA)) {
            val fora = d.pallets.filter { it.status == Status.RETIRADO }
            if (fora.isEmpty()) return ok(Acao.Responder("Não tem nenhum pallet na mistura agora."))
            val grupos = fora.groupBy { it.materialId }.entries.toList()
            val maisGrupos = if (grupos.size > LIMITE) ". E mais ${grupos.size - LIMITE} produtos, veja na tela" else ""
            val lista = grupos.take(LIMITE).joinToString(". ") { (mid, ps) ->
                val m = d.materiais.firstOrNull { it.id == mid }
                "${m?.titulo ?: "?"}: ${ps.sortedBy { it.numero }.joinToString(", ") { it.rotulo.lowercase() }}"
            }
            return ok(Acao.Responder("Na mistura agora: ${qtdPallets(fora.size)}. $lista$maisGrupos."))
        }
        if (mats.isEmpty()) {
            c.atual?.let { p ->
                val st = when (p.status) {
                    Status.ESTOQUE -> "está no estoque com ${kg(p.pesoAtual)}"
                    Status.RETIRADO -> "está na mistura, saíram ${kg(p.pesoRetirado)}"
                    Status.ACABOU -> "já foi todo usado"
                }
                return ok(Acao.Responder("O ${nome(c, p)} $st."))
            }
            // Falou o nome de algo que não está cadastrado? Responde que não tem.
            val falado = restoDaFrase(t)
            if (falado.isNotBlank()) return naoTem(d, falado)
            return perguntarFornecedor(d)
        }
        // Falou mais do que o cadastro tem ("PEAD azul" e só existe "Azul"): não é o mesmo material
        val falado = restoDaFrase(t)
        var sobra = compacto(falado)
        mats.forEach { m -> listOf(m.nome, m.fornecedor, m.sigla).forEach { if (it.isNotBlank()) sobra = sobra.replace(compacto(it), "") } }
        if (sobra.length >= 3) {
            val m = mats.first()
            return pergunta(
                "Não tem \"$falado\" no estoque. Você quis dizer ${m.nome} da ${m.fornecedor}?",
                "quanto tem de ${m.nome} da ${m.fornecedor}",
            )
        }
        if (mats.size > 1) {
            // Vários fornecedores (ou produtos): fala só o total e pergunta qual
            val ids = mats.map { it.id }.toSet()
            val soma = d.pallets.filter { it.materialId in ids && it.status == Status.ESTOQUE }.sumOf { it.pesoAtual }
            val mesmoNome = mats.map { it.nome.lowercase() }.distinct().size == 1
            val mesmoForn = mats.map { it.fornecedor.lowercase() }.distinct().size == 1
            return when {
                mesmoNome -> pergunta(
                    "${mats.first().nome}: ${kg(soma)} no total, de ${mats.size} fornecedores. Quer de algum? ${mats.joinToString(", ") { it.fornecedor }}.",
                    "quanto tem de ${mats.first().nome} da",
                )
                mesmoForn -> pergunta(
                    "A ${mats.first().fornecedor} tem ${kg(soma)} no total, em ${qtdProdutos(mats.size)}: " +
                        "${lista(mats.map { it.nome })}. Qual material?",
                    "quanto tem da ${mats.first().fornecedor} de",
                )
                else -> pergunta("${kg(soma)} no total. De qual material e fornecedor?", "quanto tem de")
            }
        }
        val partes = mats.map { m ->
            val ps = d.pallets.filter { it.materialId == m.id }
            val est = ps.filter { it.status == Status.ESTOQUE }
            val mis = ps.count { it.status == Status.RETIRADO }
            val txtMis = if (mis > 0) ", e ${qtdPallets(mis)} na mistura" else ""
            if (est.isEmpty()) "${m.titulo}: nada no estoque$txtMis"
            else "${m.titulo}: ${kg(est.sumOf { it.pesoAtual })} no estoque, em ${qtdPallets(est.size)}$txtMis"
        }
        val total = if (mats.size > 1) {
            val soma = d.pallets.filter { p -> p.status == Status.ESTOQUE && mats.any { it.id == p.materialId } }.sumOf { it.pesoAtual }
            "No total, ${kg(soma)}. "
        } else ""
        return ok(Acao.Responder(total + partes.joinToString(". ") + "."))
    }

    /** Sem material na pergunta: primeiro pergunta o fornecedor (ou o material, se só tem um fornecedor). */
    private fun perguntarFornecedor(d: Dados): Resultado {
        if (d.materiais.isEmpty()) return ok(Acao.Responder("O estoque ainda não tem nenhum material cadastrado."))
        val forns = d.materiais.map { it.fornecedor.trim() }.distinctBy { it.lowercase() }
        return if (forns.size > 1) {
            pergunta("De qual fornecedor? ${lista(forns)}.", "quanto tem da")
        } else {
            pergunta("Qual material? ${lista(d.materiais.map { it.nome })}.", "quanto tem de")
        }
    }

    /** Responde que não tem o que foi falado; se parecer com algo cadastrado, pergunta se é isso. */
    private fun naoTem(d: Dados, falado: String): Resultado {
        val opcoes = d.materiais.flatMap { listOf(it.nome, it.fornecedor, "${it.nome} ${it.fornecedor}") }.distinct()
        val parecido = opcoes.map { it to parecenca(falado, it) }.filter { it.second >= 0.6 }.maxByOrNull { it.second }?.first
        return if (parecido != null) {
            pergunta("Não tem \"$falado\" no estoque. Você quis dizer $parecido?", "quanto tem de $parecido")
        } else {
            ok(Acao.Responder("Não tem \"$falado\" no estoque. Esse material não está cadastrado."))
        }
    }

    /** O que sobra da pergunta tirando as palavras de pergunta: "quanto tem de pead azul?" -> "pead azul". */
    private fun restoDaFrase(t: String): String =
        t.split(" ").filter { it.isNotBlank() && it !in PALAVRAS_DE_PERGUNTA && !it.all(Char::isDigit) }.joinToString(" ")

    /** 0 a 1: quanto dois nomes se parecem (letras trocadas, faltando ou sobrando). */
    private fun parecenca(a: String, b: String): Double {
        val x = compacto(a)
        val y = compacto(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        val dp = IntArray(y.length + 1) { it }
        for (i in 1..x.length) {
            var anterior = dp[0]
            dp[0] = i
            for (j in 1..y.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, anterior + if (x[i - 1] == y[j - 1]) 0 else 1)
                anterior = tmp
            }
        }
        return 1.0 - dp[y.length].toDouble() / maxOf(x.length, y.length)
    }

    /** "A, B e C" (até 5, e avisa quantos sobram). */
    private fun lista(itens: List<String>): String {
        val u = itens.distinctBy { it.lowercase() }
        val mostrar = u.take(LIMITE)
        val base = if (mostrar.size <= 1) mostrar.joinToString("") else mostrar.dropLast(1).joinToString(", ") + " e " + mostrar.last()
        return if (u.size > LIMITE) "$base, e mais ${u.size - LIMITE}" else base
    }

    private val PALAVRAS_DE_PERGUNTA = setOf(
        "quanto", "quantos", "quantas", "tem", "temos", "ter", "de", "da", "do", "das", "dos", "no", "na", "nos", "nas",
        "o", "a", "os", "as", "um", "uma", "e", "estoque", "material", "materiais", "produto", "produtos", "qual", "quais",
        "que", "me", "fala", "diz", "como", "esta", "ta", "sobre", "kg", "quilo", "quilos", "ainda", "hoje", "agora", "ai",
        "la", "aqui", "cadastrado", "cadastrada", "sistema", "ver", "saber", "quero", "desse", "dessa", "deste", "desta",
        "esse", "essa", "isso", "ha", "existe", "sobrando", "sobrou", "disponivel", "pallet", "pallets", "fornecedor",
        "cade", "onde", "algum", "alguma", "mais", "ja", "voce", "vc", "por", "favor", "mim", "pra", "para", "bot", "oi",
    )

    private fun faltando(d: Dados): Resultado {
        if (d.minimos.isEmpty()) {
            return ok(Acao.Responder("Nenhum estoque mínimo foi definido ainda. Defina na tela do produto."))
        }
        val faltas = d.minimos.mapNotNull { (chave, min) ->
            val ids = d.materiais.filter { it.nome.trim().lowercase() == chave }.map { it.id }.toSet()
            val nome = d.materiais.firstOrNull { it.id in ids }?.nome ?: chave
            val tem = d.pallets.filter { it.materialId in ids && it.status == Status.ESTOQUE }.sumOf { it.pesoAtual }
            if (tem < min) "$nome: tem ${kg(tem)}, o mínimo é ${kg(min)}" else null
        }
        if (faltas.isEmpty()) return ok(Acao.Responder("Nada abaixo do mínimo. Está tudo certo."))
        val mais = if (faltas.size > LIMITE) ". E mais ${faltas.size - LIMITE}, veja na tela" else ""
        return ok(Acao.Responder("${qtdProdutos(faltas.size)} abaixo do mínimo. ${faltas.take(LIMITE).joinToString(". ")}$mais."))
    }

    private fun resumoGeral(d: Dados): String {
        val est = d.pallets.filter { it.status == Status.ESTOQUE }
        if (est.isEmpty() && d.pallets.none { it.status == Status.RETIRADO }) return "O estoque está vazio."
        val catDe = d.materiais.associate { it.id to it.categoria }
        val porArea = Categoria.entries.mapNotNull { cat ->
            val ps = est.filter { catDe[it.materialId] == cat }
            if (ps.isEmpty()) null else "${cat.rotulo}: ${kg(ps.sumOf { it.pesoAtual })}"
        }
        val mis = d.pallets.count { it.status == Status.RETIRADO }
        val txtMis = if (mis > 0) " E ${qtdPallets(mis)} na mistura." else ""
        return "No estoque: ${kg(est.sumOf { it.pesoAtual })} em ${qtdPallets(est.size)}. ${porArea.joinToString(". ")}.$txtMis"
    }

    private fun navegar(t: String): Resultado {
        val (dest, txt) = when {
            tem(t, Regex("""\b(escane\w*|camera|ler (o )?qr|ler (a )?etiqueta)\b""")) -> Destino.ESCANEAR to "Abrindo a câmera"
            tem(t, Regex("""\bhistorico\b""")) -> Destino.HISTORICO to "Abrindo o histórico"
            tem(t, Regex("""\b(relatorio|consumo)\b""")) -> Destino.RELATORIO to "Abrindo o relatório de consumo"
            tem(t, Regex("""\b(conferencia|conferir)\b""")) -> Destino.CONFERENCIA to "Abrindo a conferência"
            else -> Destino.ESTOQUE to "Abrindo o estoque"
        }
        return ok(Acao.Navegar(dest, txt))
    }

    // ------------------------------------------------------------------
    // Contexto da frase: produto, pallet, peso, mistura
    // ------------------------------------------------------------------

    data class Peso(val valor: Double, val sacos: Double? = null)

    private class Ctx(val t: String, val d: Dados, val atual: Pallet?, val ultimaMistura: String, val kgSaco: Double) {

        private var materiaisCache: List<Material>? = null

        /** Materiais citados na frase (pelo nome e/ou fornecedor). */
        fun materiais(): List<Material> = materiaisCache ?: acharMateriais().also { materiaisCache = it }

        private fun acharMateriais(): List<Material> {
            val porNome = d.materiais.filter { contem(t, it.nome) || (it.sigla.isNotBlank() && contem(t, it.sigla)) }
            // "PP" e "PP preto" batem em "pp preto": fica só o mais completo
            val especificos = porNome.filter { a ->
                porNome.none { b -> b !== a && compacto(b.nome).length > compacto(a.nome).length && compacto(b.nome).contains(compacto(a.nome)) }
            }
            val comFornecedor = especificos.filter { contem(t, it.fornecedor) }
            return when {
                comFornecedor.isNotEmpty() -> comFornecedor
                especificos.isNotEmpty() -> especificos
                else -> d.materiais.filter { contem(t, it.fornecedor) }
            }
        }

        /** Trechos que não são peso: "pallet 3", "OP 45", o código da etiqueta. */
        private val trechosIgnorados: List<IntRange> by lazy {
            val r = mutableListOf<IntRange>()
            R_PALLET_NUM.findAll(t).forEach { r += it.range }
            R_MISTURA_NUM.findAll(t).forEach { r += it.range }
            R_O_NUM.findAll(t).forEach { r += it.range }
            d.pallets.forEach { p -> regexDe(p.codigo)?.find(t)?.let { r += it.range } }
            r
        }

        private data class Num(val valor: Double, val unidade: String?, val inicio: Int)

        fun temPesoComUnidade(): Boolean = numeros().any { it.unidade != null }

        private fun numeros(): List<Num> = R_NUMERO.findAll(t)
            .filter { m -> trechosIgnorados.none { it.first <= m.range.first && m.range.first <= it.last } }
            .mapNotNull { m -> paraNumero(m.groupValues[1])?.let { Num(it, m.groupValues[2].ifBlank { null }, m.range.first) } }
            .toList()

        /** Peso falado: o número com "quilos/sacos/toneladas", ou o que vem depois da palavra-chave, ou o maior. */
        fun pesoFalado(depoisDe: Regex? = null): Peso? {
            val nums = numeros()
            if (nums.isEmpty()) return null
            val escolhido = nums.firstOrNull { it.unidade != null }
                ?: depoisDe?.find(t)?.let { k -> nums.firstOrNull { it.inicio > k.range.first } }
                ?: nums.maxByOrNull { it.valor }!!
            val u = escolhido.unidade ?: ""
            return when {
                u.startsWith("sac") -> Peso(escolhido.valor * kgSaco, escolhido.valor)
                u.startsWith("ton") -> Peso(escolhido.valor * 1000)
                else -> Peso(escolhido.valor)
            }
        }

        /** Número/código da mistura ou OP, se foi falado. */
        fun mistura(): String? {
            val m = R_MISTURA_NUM.find(t) ?: return null
            val prefixo = if (m.groupValues[1].startsWith("o")) "OP " else ""
            return prefixo + m.groupValues[3].uppercase()
        }

        /** Pallet citado diretamente: pelo código da etiqueta ou pelo número. (pallet, erro) */
        fun palletExplicito(): Pair<Pallet?, Resultado?> {
            d.pallets.firstOrNull { p -> regexDe(p.codigo)?.containsMatchIn(t) == true }?.let { return it to null }
            val num = R_PALLET_NUM.find(t)?.groupValues?.get(2)?.toIntOrNull()
                // "tira o 3 do PP preto": número solto, sem a palavra "pallet"
                ?: R_O_NUM.find(t)?.groupValues?.get(2)?.toIntOrNull()
            if (num == null) return null to null
            val mats = materiais()
            val ids = mats.map { it.id }.toSet()
            val base = when {
                mats.isNotEmpty() -> d.pallets.filter { it.materialId in ids }
                atual != null -> d.pallets.filter { it.materialId == atual.materialId }
                else -> d.pallets
            }
            val porNumero = base.filter { it.numero == num }
            if (porNumero.size == 1) return porNumero.first() to null
            if (porNumero.size > 1) {
                val nomes = porNumero.mapNotNull { p -> d.materiais.firstOrNull { it.id == p.materialId }?.titulo }.distinct()
                return null to pergunta("Tem pallet nº $num em mais de um produto: ${nomes.joinToString(" e ")}. De qual?", "$t de")
            }
            // Talvez falou o peso do pallet ("tira o de 800")
            val porPeso = base.filter { it.status != Status.ACABOU && it.pesoAtual == num.toDouble() }
            if (porPeso.size == 1) return porPeso.first() to null
            val de = if (mats.size == 1) " de ${mats.first().titulo}" else ""
            return null to duvida("Não achei o pallet nº $num$de.")
        }

        /**
         * Qual pallet a frase quer dizer. Ordem: código/número falado → pallet aberto na tela →
         * pallets do produto falado com o status certo (na retirada, o mais antigo primeiro).
         */
        fun pallet(status: Set<Status>, ondeTxt: String, fifo: Boolean): Pair<Pallet?, Resultado?> {
            val (exp, erro) = palletExplicito()
            if (exp != null || erro != null) return exp to erro
            val mats = materiais()
            if (atual != null && (mats.isEmpty() || mats.any { it.id == atual.materialId })) return atual to null
            if (mats.isEmpty()) {
                return null to pergunta("Qual material e fornecedor?", "$t de")
            }
            if (mats.size > 1 && mats.map { it.nome.lowercase() }.distinct().size == 1) return null to escolher(this, mats)
            if (status.isEmpty()) return null to pergunta("Qual o número do pallet de ${mats.joinToString(" ou ") { it.titulo }}?", "$t pallet")
            val ids = mats.map { it.id }.toSet()
            val cand = d.pallets.filter { it.materialId in ids && it.status in status }.sortedBy { it.criadoEm }
            if (cand.isEmpty()) return null to duvida("Não tem pallet de ${mats.joinToString(" nem ") { it.titulo }} $ondeTxt.")
            if (cand.map { it.materialId }.distinct().size > 1) {
                return null to escolher(this, mats.filter { m -> cand.any { it.materialId == m.id } })
            }
            if (cand.size == 1 || fifo) return cand.first() to null
            return null to pergunta(
                "Tem ${qtdPallets(cand.size)} de ${mats.first().titulo} $ondeTxt: " +
                    "${cand.sortedBy { it.numero }.take(6).joinToString(", ") { it.rotulo.lowercase() }}. Qual é o número?",
                "$t pallet",
            )
        }
    }

    /** Pergunta qual fornecedor (mesmo produto) ou qual produto. */
    private fun escolher(c: Ctx, mats: List<Material>): Resultado {
        val mesmoNome = mats.map { it.nome.lowercase() }.distinct().size == 1
        return if (mesmoNome) {
            pergunta("${mats.first().nome} de qual fornecedor? ${mats.joinToString(" ou ") { it.fornecedor }}?", "${c.t} da")
        } else {
            pergunta("Qual deles? ${mats.take(LIMITE).joinToString(" ou ") { it.titulo }}?", "${c.t} de")
        }
    }

    private fun nome(c: Ctx, p: Pallet): String {
        val m = c.d.materiais.firstOrNull { it.id == p.materialId }
        return "pallet nº ${p.numero}" + (m?.let { " de ${it.nome} da ${it.fornecedor}" } ?: "")
    }

    // ------------------------------------------------------------------
    // Texto
    // ------------------------------------------------------------------

    private val NUMEROS_ESCRITOS = mapOf(
        "dois" to 2, "duas" to 2, "tres" to 3, "quatro" to 4, "cinco" to 5, "seis" to 6, "sete" to 7,
        "oito" to 8, "nove" to 9, "dez" to 10, "onze" to 11, "doze" to 12, "treze" to 13, "catorze" to 14,
        "quatorze" to 14, "quinze" to 15, "dezesseis" to 16, "dezessete" to 17, "dezoito" to 18,
        "dezenove" to 19, "vinte" to 20, "trinta" to 30, "quarenta" to 40, "cinquenta" to 50,
        "sessenta" to 60, "setenta" to 70, "oitenta" to 80, "noventa" to 90, "cem" to 100, "cento" to 100,
        "duzentos" to 200, "duzentas" to 200, "trezentos" to 300, "trezentas" to 300, "quatrocentos" to 400,
        "quatrocentas" to 400, "quinhentos" to 500, "quinhentas" to 500, "seiscentos" to 600, "seiscentas" to 600,
        "setecentos" to 700, "setecentas" to 700, "oitocentos" to 800, "oitocentas" to 800,
        "novecentos" to 900, "novecentas" to 900,
    )

    /** minúsculo, sem acento, sem pontuação, números escritos viram dígitos. */
    fun preparar(frase: String): String {
        var t = java.text.Normalizer.normalize(frase.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
            .replace(Regex("[-_/]"), " ")
            .replace(Regex("[^a-z0-9 ,.]"), " ")
            .replace(Regex("(?<=\\D)[,.]|[,.](?=\\D|$)"), " ")
            .replace(Regex("\\s+"), " ").trim()
        t = t.replace(Regex("""\b(paletes?|palets?|pallets|paletes|pale)\b"""), "pallet")
            .replace(Regex("""\bpolipropileno\b"""), "pp")
            .replace(Regex("""\b(kgs|kilogramas?)\b"""), "kg")
            .replace(Regex("""\b(numero|nro|num)\b"""), "numero")
            .replace(Regex("""\bmeia tonelada\b"""), "500 kg")
        // "pallet um", "numero um" -> 1 (o "um" solto pode ser artigo, então só depois dessas palavras)
        t = t.replace(Regex("""\b(pallet|numero|n|op)( numero)? (um|uma|primeiro)\b""")) { "${it.groupValues[1]}${it.groupValues[2]} 1" }
        NUMEROS_ESCRITOS.forEach { (p, n) -> t = t.replace(Regex("\\b$p\\b"), n.toString()) }
        // "2 mil" -> 2000 · "mil" -> 1000
        t = t.replace(Regex("""\b(\d+) mil\b""")) { (it.groupValues[1].toLong() * 1000).toString() }
        t = t.replace(Regex("""\bmil\b"""), "1000")
        // Junta as partes: "1000 e 200 e 50" -> 1250 · "100 e 5" -> 105 (não junta "800 e 500")
        val r = Regex("""\b(\d+) e (\d+)\b""")
        while (true) {
            val m = r.findAll(t).firstOrNull { m ->
                val a = m.groupValues[1].toLong()
                val b = m.groupValues[2].toLong()
                val zeros = m.groupValues[1].length - m.groupValues[1].trimEnd('0').length
                a > 0 && zeros > 0 && b < Math.pow(10.0, zeros.toDouble()).toLong()
            } ?: break
            t = t.replaceRange(m.range, (m.groupValues[1].toLong() + m.groupValues[2].toLong()).toString())
        }
        return t
    }

    /** "1.250" (milhar) -> 1250 · "805,5" -> 805.5 · "805.5" -> 805.5 */
    private fun paraNumero(s: String): Double? {
        if (Regex("""\d{1,3}(\.\d{3})+(,\d+)?""").matches(s)) return s.replace(".", "").replace(",", ".").toDoubleOrNull()
        return s.replace(",", ".").toDoubleOrNull()
    }

    private fun compacto(s: String) = preparar(s).replace(" ", "")

    /** Regex que acha o nome mesmo com espaços diferentes: "Vitaciclo" acha "vita ciclo", "RG" acha "r g". */
    private fun regexDe(s: String): Regex? {
        val c = compacto(s)
        if (c.isEmpty()) return null
        return Regex("\\b" + c.map { Regex.escape(it.toString()) }.joinToString("\\s?") + "\\b")
    }

    private fun contem(t: String, alvo: String): Boolean = regexDe(alvo)?.containsMatchIn(t) == true

    private fun tem(t: String, r: Regex) = r.containsMatchIn(t)
    private fun ok(a: Acao) = Resultado.Ok(a)
    private fun duvida(m: String) = Resultado.Duvida(m)
    private fun pergunta(m: String, prefixo: String) = Resultado.Pergunta(m, prefixo)
    private fun qtdProdutos(n: Int) = "$n produto" + if (n == 1) "" else "s"
    private const val LIMITE = 5
    private fun qtdPallets(n: Int) = "$n pallet" + if (n == 1) "" else "s"

    private val R_NUMERO = Regex(
        """(\d{1,3}(?:\.\d{3})+(?:,\d+)?|\d+(?:[.,]\d+)?)\s*(kg|quilos?|kilos?|quilogramas?|k|toneladas?|ton|sacos?|sacas?|sacarias?)?\b"""
    )
    private val R_PALLET_NUM = Regex("""\b(pallet|numero|n)\s+(?:numero\s+)?(\d+)\b""")
    private val R_O_NUM = Regex("""\b(o|do) (\d{1,3})\b(?!\s*(kg|quilo|kilo|saco|saca|ton))""")
    private val R_MISTURA_NUM = Regex("""\b(op|o p|ordem de producao|ordem|mistura|lote)\s+(numero\s+)?(\d+[a-z]?)\b""")

    private val R_RESUMO = Regex("""\b(resumo|tudo que tem|tudo o que tem|estoque todo|estoque inteiro|geral)\b""")
    private val R_AJUDA = Regex("""\b(ajuda|comandos|o que (eu )?posso falar|como (eu )?falo)\b""")
    private val R_NAVEGAR = Regex("""\b(abr\w+|mostra\w*|vai para|vai pra|ir para|ir pra)\b.*\b(escane\w*|camera|historico|relatorio|consumo|conferencia|estoque)\b|^(escanear|camera|historico|relatorio|conferencia)$""")
    private val R_DESFAZER = Regex("""\b(desfaz\w*|desfac\w*|foi engano|cancela\w* (a |o )?ultim\w*)\b""")
    private val R_ACABOU = Regex("""\b(acabou|acabaram|usou tudo|usei tudo|usamos tudo|usaram tudo|foi tudo|nao sobrou|sobrou nada|zerou|terminou|finaliza\w*)\b""")
    private val R_PERGUNTA = Regex("""^(quanto|quantos|quantas|qual|quais|o que|que|tem|temos|como|cade|onde|me fala|me diz|fala|e (o|a|do|da|de))\b""")
    private val R_SAIU = Regex("""\b(saiu|sairam|saíram|consumi|consumiu|usei|usou|gastei|gastou)\b""")
    private val R_RETORNO = Regex("""\b(sobrou|sobraram|sobra|voltou|voltaram|volta|voltando|retorn\w*|restou|restaram|ficou|ficaram)\b""")
    private val R_AJUSTE = Regex("""\b(recontagem|recont\w*|corrig\w*|corrij\w*|peso certo|ajust\w*)\b""")
    private val R_ENTRADA = Regex("""\b(entrada|entrou|entraram|cheg\w*|cadastr\w*|novo pallet|receb\w*|adicion\w*|lanc\w*)\b""")
    private val R_MINIMO = Regex("""\b(falta\w*|minimo|acabando|comprar|pedir|baixo|abaixo)\b""")
    private val R_RETIRADA = Regex("""\b(tira|tirar|tirei|tiramos|tirando|tirou|retir\w*|remov\w*|saida|sai|saiu|baixa|manda|mandar|mandei|leva|levar|levei|pega|pegar|peguei|usar|mistura)\b""")
    private val R_NA_MISTURA = Regex("""\b(na mistura|em uso|fora)\b""")
    private val R_SIM = Regex("""\b(sim|confirm\w*|pode|isso|ok|okay|certo|positivo|beleza|manda|faz|fechou|correto|claro|bora)\b""")
    private val R_NAO = Regex("""\b(nao|cancel\w*|errado|negativo|para|deixa|espera)\b""")
}
