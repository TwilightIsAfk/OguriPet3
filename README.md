# OguriPet

Mascote flutuante com IA local (llama.cpp b6000 + Qwen3-1.7B Q4_K_M incluído no APK). Android 12+, arm64. Projeto de fã para uso pessoal; personagem e imagens pertencem à Cygames.

**Estado: ainda não compilado nem testado.** Se o Actions falhar, o log mostra o erro.

## Gerar o APK
1. Extraia o ZIP e envie o conteúdo para a raiz de um repositório, **incluindo a pasta oculta `.github`** (GitHub Desktop ou `git push` preservam; o upload pelo navegador pode ignorá-la).
2. Aba **Actions** > **Build APK** > **Run workflow**.
3. Abra **Releases** no repositório, baixe e instale o `app-debug.apk` (cerca de 1,3 GB).

A compilação baixa as duas imagens (sem alterações) e o llama.cpp. O `gradle-wrapper.jar` (binário) não está no ZIP; o workflow o gera. Cada build usa uma chave de depuração nova: para atualizar, desinstale a versão anterior (isso apaga histórico e modelo copiado).

## Primeiro uso
1. A IA já vem incluída. No primeiro carregamento ela é copiada para a área privada (reserve ~4 GB livres para instalar). **Selecionar modelo GGUF** é opcional, para trocar de modelo.
2. **Carregar e ver informações do modelo**.
3. **Mostrar Oguri flutuante** > conceda "Sobrepor a outros apps" e toque no botão de novo. Toque duplo abre o chat; arraste para mover.
4. Voz: instale a voz japonesa offline em Ajustes do Android > Conversão de texto em voz.
5. Microfone: ative em Ajustes do app; baixe o idioma offline de reconhecimento de voz no Android.

## Limitações
- Recomendado 6 GB de RAM ou mais; respostas podem levar dezenas de segundos (somente CPU).
- O modelo pode errar fatos sobre Umamusume. A tradução japonesa é gerada pelo próprio modelo.
- Análise de tela: OCR (ML Kit, offline, alfabeto latino) de um print que você escolhe. Não há captura ao vivo (MediaProjection) e o modelo não enxerga imagens. O print não é copiado nem salvo; a resposta sobre ele fica no histórico. Evite prints com senhas ou dados sensíveis.
- A internet só é usada para baixar a personalidade por link em **Adicionar personagem**.
- Personagens extras têm histórico e memória próprios. A voz é a japonesa do aparelho, com tom e velocidade ajustáveis.
- A overlay depende da permissão; alguns fabricantes encerram serviços para poupar bateria.

## Controles atuais
Toque duplo: escrever (envie pela tecla do teclado). Segurar: falar. O chat não abre em tela separada.
