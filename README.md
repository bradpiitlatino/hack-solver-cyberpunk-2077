# Hack Solver 2077 — Breach Protocol Solver (Cyberpunk 2077)

![Hack Solver 2077 Banner](docs/banner.png)

Aplicativo Android nativo (**100% offline**) para resolver o minigame **Breach Protocol (Protocolo de Invasão)** de *Cyberpunk 2077* a partir de uma foto da tela da TV/monitor ou de um print da galeria.

> **100% Free & Offline • Sem anúncios • Sem coleta de dados • Sem internet necessária**

---

## Como funciona

1. Abra o minigame de hacking (*Breach Protocol*) no jogo — **o cronômetro só começa após o 1º clique na matriz**.
2. Abra o **Hack Solver 2077** no celular, escolha o tamanho do seu **Buffer** (`4` a `9`) e tire uma foto (use pinça ou `1x` / `2x` / `3x` se estiver longe da TV) ou importe pela **Galeria**.
3. O app lê a matriz (`4x4` até `7x7`) e os **Daemons** automaticamente usando **OCR on-device** (ML Kit offline + pré-processamento anti-moiré) e calcula em milissegundos a sequência exata de cliques.
4. Siga o caminho numerado (`1 → 2 → 3 → ...`) diretamente na grade ou use o modo **Passo-a-Passo**.

---

## Instalação no Android (GitHub Releases)

1. Acesse a aba **[Releases](../../releases/latest)** deste repositório.
2. Baixe o arquivo **`HackSolver2077-release.apk`** (assinado, Android 8.0+ / API 26+).
3. Abra o arquivo no celular e permita a instalação de fontes desconhecidas quando solicitado.

---

## Recursos Principais

- **Lógica exata do Breach Protocol:** alternância obrigatória `Linha ↔ Coluna` começando pela 1ª linha, sem repetição de células, com suporte a **sobreposição (overlap)** entre Daemons e **códigos-ponte (fillers)**.
- **Solver rápido:** autômato **KMP + DFS Branch-and-Bound** com priorização de Daemons e menor caminho.
- **Pipeline de visão robusto:** upscale automático por região (ROI), filtro de nitidez e remoção de textos decorativos/cronômetros (`30.00`, `22.56`).
- **Correção instantânea:** toque em qualquer célula ou Daemon para ajustar manualmente e recalcular na hora.
- **Privacidade total:** processamento 100% local no aparelho (veja [docs/privacy-policy.html](docs/privacy-policy.html)).

---

## Compilar localmente

Requisitos: JDK 17 e Android SDK (`compileSdk = 37`, `minSdk = 26`).

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

---

## English Summary

**Hack Solver 2077** is a 100% offline Android companion app for the **Breach Protocol** hacking minigame in *Cyberpunk 2077*. Point your phone camera at your TV/monitor (or pick a screenshot), and get the optimal click path with sequence overlaps and filler bridges calculated on-device in milliseconds. Download **`HackSolver2077-release.apk`** from **[Releases](../../releases/latest)**.

---

## Aviso Legal / Disclaimer

Este projeto é uma ferramenta independente feita por fã para auxiliar no minigame *Breach Protocol*. Não é afiliado, patrocinado ou endossado pela **CD PROJEKT RED**.
