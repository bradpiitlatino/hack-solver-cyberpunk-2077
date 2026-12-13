# Guia Completo de Publicação — Hack Solver for Cyberpunk 2077

Todos os arquivos necessários para publicar o aplicativo estão nesta pasta (`release-package/`):

- **App Bundle para a Google Play Store:** `HackSolver2077-release.aab` (21,6 MB — assinado com sua Upload Key)
- **APK assinado para instalação direta / Samsung Galaxy Store / GitHub:** `HackSolver2077-release.apk` (44,6 MB)
- **Ícone da Loja (512×512 PNG):** `store-assets/icon_512x512.png`
- **Banner / Recurso Gráfico (1024×500 PNG):** `store-assets/feature_graphic_1024x500.png`
- **Política de Privacidade (HTML):** `privacy-policy.html`

> **BACKUP OBRIGATÓRIO DA CHAVE DE ASSINATURA:**
> Guarde uma cópia segura (ex.: Google Drive privado ou pendrive) da pasta `release/cyberbreach-upload.jks` e do arquivo `keystore.properties` (que ficam fora de `release-package/`, na raiz do projeto). Se você perder essa chave, não conseguirá publicar atualizações futuras deste mesmo app na Play Store sem redefinir a Upload Key junto ao suporte do Google.

---

## 1. Textos Prontos para a Ficha da Loja (Copiar e Colar)

### Português (Brasil) — Padrão (`pt-BR`)
- **Nome do app (máx. 30 caracteres):**
  `Hack Solver: Cyberpunk 2077` *(27 caracteres)*
- **Descrição curta (máx. 80 caracteres):**
  `Resolva o hacking (Breach Protocol) do Cyberpunk 2077 tirando uma foto da tela.` *(79 caracteres)*
- **Descrição completa:**
```text
Tire uma foto da tela do minigame Breach Protocol (Protocolo de Invasão) de Cyberpunk 2077 e descubra na hora a sequência exata de cliques para completar os Daemons!

COMO FUNCIONA:
1. Abra o minigame de hacking no jogo (o cronômetro só começa após o 1º clique!).
2. Aponte a câmera do celular ou importe um print da galeria.
3. O aplicativo lê a matriz e as sequências alvo 100% offline no próprio aparelho.
4. Veja o caminho numerado (1, 2, 3...) sobre a matriz e siga passo a passo.

RECURSOS:
• Reconhecimento de imagem 100% offline (não precisa de internet e não envia fotos).
• Suporte completo às regras do jogo: alternância Linha ↔ Coluna, sobreposição de sequências e códigos-ponte (fillers).
• Seletor de Buffer (4 a 9 slots) e matrizes 4x4 até 7x7.
• Zoom por pinça + atalhos 1x / 2x / 3x para fotografar a TV ou monitor de longe.
• Modo passo-a-passo e edição rápida com 1 toque em qualquer célula ou daemon.

AVISO LEGAL (FERRAMENTA NÃO OFICIAL):
Este é um aplicativo utilitário independente feito por fã para auxiliar no minigame Breach Protocol. Não é afiliado, patrocinado ou endossado pela CD PROJEKT RED.
```

### Inglês (`en-US`) — Recomendado adicionar também
- **App name (max 30 chars):**
  `Hack Solver for Cyberpunk 2077` *(30 caracteres)*
- **Short description (max 80 chars):**
  `Solve Cyberpunk 2077 Breach Protocol hacking puzzles fast using your camera.` *(76 caracteres)*
- **Full description:**
```text
Snap a photo of the Breach Protocol hacking screen in Cyberpunk 2077 and instantly get the optimal click path to upload as many Daemons as possible!

HOW IT WORKS:
1. Open the Breach Protocol screen in-game (the timer only starts after your first click!).
2. Point your camera or pick a screenshot from your gallery.
3. On-device OCR reads the code matrix and target Daemon sequences 100% offline.
4. Follow the numbered path (1, 2, 3...) directly on the grid or step-by-step.

FEATURES:
• 100% offline on-device OCR & solver — no internet, no ads, no tracking.
• Exact Breach Protocol rules: alternating Row ↔ Column selection, sequence overlaps, and filler bridges.
• Supports 4x4 to 7x7 matrices and Buffer sizes from 4 to 9.
• Pinch-to-zoom and quick 1x / 2x / 3x zoom presets for TV or monitor photos.
• Step-by-step navigator and instant tap-to-edit correction on any cell or daemon.

DISCLAIMER (UNOFFICIAL COMPANION):
This is an independent, fan-made companion utility for the Breach Protocol minigame in Cyberpunk 2077. It is not affiliated with, endorsed, or sponsored by CD PROJEKT RED.
```

---

## 2. Formulários Obrigatórios do Google Play Console

### A) Política de Privacidade
1. Suba o arquivo `privacy-policy.html` gratuitamente para o **GitHub Pages**, **Cloudflare Pages** ou **Google Sites**.
2. Cole a URL pública no campo **Política de Privacidade** (*Conteúdo do app → Política de Privacidade*).

### B) Segurança dos Dados (Data Safety)
- **Seu app coleta ou compartilha algum tipo de dado de usuário obrigatório?** → **Não**
- **Todas as informações coletadas são criptografadas em trânsito?** → *(Não aplicável / Não coleta dados)*
- Tudo roda localmente no dispositivo via ML Kit offline, sem anúncios, sem login e sem servidores.

### C) Declaração de Permissões
- **`android.permission.CAMERA`:** usada exclusivamente pelo usuário para fotografar a tela do minigame *Breach Protocol* e extrair a matriz/códigos localmente. Nenhuma imagem sai do dispositivo.

### D) Anúncios, Público-alvo e Categoria
- **Contém anúncios?** → **Não, meu app não contém anúncios.**
- **Categoria:** Ferramentas (`Tools`) ou Entretenimento (`Entertainment`).
- **Público-alvo:** `18+` (ou `13+`, recomendado `16+`/`18+` por ser utilitário complementar a um jogo classificado para adultos — evita revisão rígida de apps infantis).
- **Classificação de conteúdo (IARC):** utilitário sem violência, sem interação social, sem compras, sem conteúdo sexual → classificação livre / `L` / `Everyone`.

---

## 3. Passo a Passo para Publicar na Google Play Store

1. **Conta de Desenvolvedor:** acesse [play.google.com/console](https://play.google.com/console) e crie uma conta de desenvolvedor (taxa única de **US$ 25** + verificação de identidade/documento).
2. **Criar App:** clique em **Criar app**, informe o nome (`Hack Solver: Cyberpunk 2077`), idioma padrão (`Português (Brasil)`), tipo **App**, **Gratuito**.
3. **Painel Inicial ("Configurar seu app"):** preencha todos os itens de *Conteúdo do app* (Privacidade, Anúncios, Acesso ao app = sem restrição/sem login, Classificação de conteúdo, Público-alvo, Segurança dos dados) e *Ficha da loja principal* (use os textos acima, o `icon_512x512.png`, `feature_graphic_1024x500.png` e **pelo menos 2 screenshots** do app no celular — tire 2 prints no seu S23 Ultra com a tela da Câmera e a tela de Solução!).
4. **Teste Fechado Obrigatório (para contas pessoais criadas após nov/2023):**
   - Contas pessoais novas exigem **Teste fechado** com **pelo menos 12 testadores** que aceitem o convite e permaneçam inscritos por **14 dias consecutivos** antes de liberar o botão **Produção**.
   - Vá em **Testes → Teste fechado**, crie uma faixa, faça upload do arquivo **`HackSolver2077-release.aab`** e envie para revisão.
   - Após os 14 dias com os 12 testadores ativos, solicite acesso à Produção e envie a mesma versão para publicação pública.

---

## 4. Alternativas Gratuitas (Sem Taxa de US$ 25 e Sem 12 Testadores)

1. **GitHub Releases (Grátis, imediato):** crie um repositório público no GitHub e suba o **`HackSolver2077-release.apk`** em *Releases* — qualquer pessoa baixa e instala no Android na hora.
2. **Samsung Galaxy Store (Grátis para publicar):** conta de desenvolvedor gratuita em [seller.samsungapps.com](https://seller.samsungapps.com), aceita upload direto do **`HackSolver2077-release.apk`**.
