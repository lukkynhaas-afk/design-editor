package com.example.designeditor

/**
 * Assistente local do Personal Editor.
 *
 * Não usa internet nem API externa: só interpreta comandos simples em português
 * e devolve uma ação para o ecrã executar. Sem chave de API, sem cadastro.
 */
object Assistant {

    sealed interface Action {
        data object AddText : Action
        data class AddTextWith(val text: String) : Action
        data class AddShape(val kind: ShapeKind) : Action
        data object PickImage : Action
        data class SetColor(val color: Long, val name: String) : Action
        data object ZoomIn : Action
        data object ZoomOut : Action
        data object ZoomFit : Action
        data object Undo : Action
        data object Redo : Action
        data object Delete : Action
        data object Center : Action
        data object Duplicate : Action
        data object BringForward : Action
        data object SendBackward : Action
        data object Export : Action
        data class SetPageSize(val w: Int, val h: Int, val name: String) : Action
        data object Help : Action
        data object Unknown : Action
    }

    private val COLORS = listOf(
        "vermelho" to 0xFFE53935,
        "vermelha" to 0xFFE53935,
        "azul" to 0xFF1E88E5,
        "verde" to 0xFF43A047,
        "amarelo" to 0xFFFDD835,
        "amarela" to 0xFFFDD835,
        "roxo" to 0xFF5E35B1,
        "roxa" to 0xFF5E35B1,
        "rosa" to 0xFFD81B60,
        "laranja" to 0xFFFB8C00,
        "preto" to 0xFF000000,
        "preta" to 0xFF000000,
        "branco" to 0xFFFFFFFF,
        "branca" to 0xFFFFFFFF,
        "cinza" to 0xFF607D8B,
        "ciano" to 0xFF00ACC1,
        "marrom" to 0xFF8D6E63,
    )

    const val HELP = "Posso: adicionar texto ou forma (retângulo, círculo, triângulo), mudar a cor (ex.: cor azul), zoom mais/menos, ajustar à tela, desfazer, refazer, apagar, centralizar, duplicar, trazer para frente, enviar para trás, mudar o tamanho (quadrado, post, story) e exportar o PNG. É só escrever!"

    fun parse(raw: String): Action {
        val t = raw.trim().lowercase()
        if (t.isEmpty()) return Action.Unknown
        if (t == "ajuda" || t.contains("o que voce faz") || t.contains("o que você faz") ||
            t.contains("comandos") || t == "help"
        ) return Action.Help

        // "escreve Olá mundo" / "adiciona texto Olá mundo"
        if (t.startsWith("escreve ")) {
            val txt = raw.trim().split(" ", limit = 2).getOrNull(1)?.trim().orEmpty()
            return Action.AddTextWith(txt.ifEmpty { "Texto" })
        }
        if (t.startsWith("adiciona texto ") || t.startsWith("adicionar texto ")) {
            val txt = raw.trim().split(" ", limit = 3).getOrNull(2)?.trim().orEmpty()
            return Action.AddTextWith(txt.ifEmpty { "Texto" })
        }
        if (t == "adiciona texto" || t == "adicionar texto" || t == "novo texto" ||
            t == "cria texto" || t == "criar texto"
        ) return Action.AddText

        // Cores: "cor azul" muda o elemento selecionado (ou o fundo, se nada estiver selecionado).
        if (t.contains("cor")) {
            COLORS.firstOrNull { (name, _) -> t.contains(name) }?.let { (name, value) ->
                return Action.SetColor(value, name)
            }
        }

        // Zoom
        if (t.contains("zoom mais") || t.contains("mais zoom") ||
            t.contains("aumentar o zoom") || t.contains("aumentar zoom")
        ) return Action.ZoomIn
        if (t.contains("zoom menos") || t.contains("menos zoom") ||
            t.contains("diminuir o zoom") || t.contains("diminuir zoom")
        ) return Action.ZoomOut
        if (t.contains("ajustar")) return Action.ZoomFit

        // Histórico
        if (t.contains("desfazer")) return Action.Undo
        if (t.contains("refazer")) return Action.Redo

        // Elemento selecionado
        if (t.contains("apagar") || t.contains("excluir") || t.contains("remover")) return Action.Delete
        if (t.contains("centralizar") || t.contains("centraliza")) return Action.Center
        if (t.contains("duplicar") || t.contains("duplica") || t.contains("copiar")) return Action.Duplicate
        if (t.contains("para frente") || t.contains("pra frente") || t == "frente") return Action.BringForward
        if (t.contains("para trás") || t.contains("para tras")) return Action.SendBackward

        // Exportar
        if (t.contains("exportar") || t.contains("exporta") ||
            t.contains("salvar png") || t.contains("baixar png")
        ) return Action.Export

        // Tamanho da página
        if (t.contains("quadrado")) return Action.SetPageSize(1080, 1080, "Quadrado")
        if (t.contains("story")) return Action.SetPageSize(1080, 1920, "Story")
        if (t.contains("post")) return Action.SetPageSize(1080, 1350, "Post")

        // Formas e texto
        if (t.contains("retângulo") || t.contains("retangulo")) return Action.AddShape(ShapeKind.RECT)
        if (t.contains("círculo") || t.contains("circulo") || t.contains("bola")) return Action.AddShape(ShapeKind.ELLIPSE)
        if (t.contains("triângulo") || t.contains("triangulo")) return Action.AddShape(ShapeKind.TRIANGLE)
        if (t.contains("forma")) return Action.AddShape(ShapeKind.RECT)
        if (t.contains("texto")) return Action.AddText
        if (t.contains("imagem") || t.contains("foto")) return Action.PickImage

        return Action.Unknown
    }
}
