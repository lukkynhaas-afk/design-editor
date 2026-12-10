package com.example.designeditor

object Templates {

    private fun text(
        t: String, x: Float, y: Float, w: Float, size: Float, color: Long,
        bold: Boolean = false, align: Int = 0, family: String = "sans",
    ): TextElement {
        val e = TextElement(newId(), x, y, w, 100f, text = t, fontSize = size, color = color,
            bold = bold, align = align, family = family)
        return e.copy(h = Renderer.fitHeight(e))
    }

    private fun shape(kind: ShapeKind, x: Float, y: Float, w: Float, h: Float, color: Long, corner: Float = 0f) =
        ShapeElement(newId(), x, y, w, h, kind = kind, color = color, corner = corner)

    val all: List<Pair<String, () -> Design>> = listOf(
        "Em branco" to { Design() },

        "Título" to {
            Design(
                background = 0xFF1A237E,
                elements = listOf(
                    shape(ShapeKind.ELLIPSE, 640f, -120f, 640f, 640f, 0xFFFFC107),
                    shape(ShapeKind.RECT, 80f, 330f, 140f, 12f, 0xFFFFC107),
                    text("TÍTULO\nIMPACTANTE", 80f, 380f, 920f, 110f, 0xFFFFFFFF, bold = true),
                    text("Seu subtítulo aqui", 80f, 740f, 920f, 48f, 0xFFFFC107),
                ),
            )
        },

        "Promoção (story)" to {
            Design(
                width = 1080, height = 1920, background = 0xFFFFEBEE,
                elements = listOf(
                    shape(ShapeKind.RECT, 0f, 0f, 1080f, 520f, 0xFFE53935),
                    text("SUPER\nPROMOÇÃO", 40f, 130f, 1000f, 140f, 0xFFFFFFFF, bold = true, align = 1),
                    shape(ShapeKind.ELLIPSE, 240f, 700f, 600f, 600f, 0xFFFDD835),
                    text("50%", 240f, 830f, 600f, 240f, 0xFF000000, bold = true, align = 1),
                    text("OFF", 240f, 1090f, 600f, 90f, 0xFF000000, bold = true, align = 1),
                    shape(ShapeKind.RECT, 190f, 1500f, 700f, 150f, 0xFF43A047, corner = 75f),
                    text("COMPRE AGORA", 190f, 1540f, 700f, 64f, 0xFFFFFFFF, bold = true, align = 1),
                ),
            )
        },

        "Citação (post)" to {
            Design(
                width = 1080, height = 1350, background = 0xFFFFF8E1,
                elements = listOf(
                    text("“", 80f, 100f, 300f, 360f, 0xFFFB8C00, bold = true, family = "serif"),
                    text("A criatividade é a inteligência se divertindo.", 90f, 480f, 900f, 80f,
                        0xFF3E2723, family = "serif"),
                    shape(ShapeKind.RECT, 90f, 900f, 120f, 8f, 0xFFFB8C00),
                    text("Autor da frase", 90f, 940f, 900f, 44f, 0xFF8D6E63),
                ),
            )
        },
    )

}