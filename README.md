# Personal Editor — LC

Editor de designs estilo canvas, feito para Android com Jetpack Compose.
Um editor pessoal, inspirado na ideia de um canvas simples — sem copiar
nome ou marca de ninguém.

## Funções

- Canvas com formas (retângulo, círculo, triângulo), textos e imagens da galeria
- Arrastar, redimensionar com alças, rodar (com ímã de 45°), zoom por pinça
  e também por botões **+ / −**, com a porcentagem do zoom e **Ajustar à tela**
- Desfazer / refazer, duplicar, camadas (para frente / para trás), centralizar
- Paleta de cores para formas, textos e fundo; opacidade, cantos arredondados,
  negrito / itálico, alinhamento e fontes
- Tamanhos de página: Quadrado 1080×1080, Post 1080×1350, Story 1080×1920
  e Paisagem 1920×1080
- Modelos prontos
- **Assistente local**: escreva "adiciona texto", "cor azul", "zoom mais",
  "centralizar", "duplicar", "exportar" ou "ajuda". Funciona sem internet
  e sem API — não precisa de chave nenhuma.
- Exportar PNG para a galeria (pasta Imagens/DesignEditor)
- Salvamento automático do design no aparelho

## Baixar o app

Na aba **Actions** do repositório, abra a execução mais recente do workflow
"Build APK" e baixe o artifact **app-debug-apk**. Depois é só instalar o APK
no celular.

## Compilar

O workflow `.github/workflows/build.yml` compila o APK a cada push na branch
`main` (Java 17 + Gradle 8.9). O projeto fica na pasta `DesignEditor/`.
