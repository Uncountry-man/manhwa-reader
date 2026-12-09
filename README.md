# Komi (RunGo Studios)

**Baixar o app:** https://uncountry-man.github.io/manhwa-reader/

Leitor simples de manhwa para Android que usa as extensões do **Keiyoushi**
(`https://github.com/keiyoushi/extensions/raw/repo/index.pb`, formato do Mihon 0.20.1+).

## Fluxo do usuário
1. **Boas-vindas**: escolhe os idiomas (e, opcionalmente, "Incluir fontes +18").
2. **Fontes** (aba): o app baixa o índice do Keiyoushi e instala sozinho, em segundo plano,
   as extensões desses idiomas. A Home mostra "Preparando fontes… X/Y" e cada fonte aparece
   na grade (ícone + nome) assim que fica pronta — dá para abrir antes de terminar tudo.
   Filtro por nome. Enquanto instala, as novas entram no fim (a grade não pula); depois fica
   alfabética. Fontes repetidas da mesma extensão (ex.: "pt" e "pt-BR") aparecem uma vez.
   Sem internet → mensagem amigável com "Tentar de novo".
3. **Início** (aba padrão): obras em grade de capas por gênero (chips: Populares, Ação, Romance,
   Fantasia, Comédia, Drama, Isekai, Artes marciais, Aventura, Terror, Slice of Life…; rótulos pt/en
   conforme o idioma). Carrega ~15 por vez com rolagem infinita; tocar abre o Detalhe.
   A busca global só abre quando o usuário digita e confirma (Enter/seta).
   Implementação em `ui/FeedScreen.kt`: para cada gênero escolhe até 4 fontes instaladas (as
   focadas em manhwa primeiro) cujo filtro de gênero casa pelo nome (Group de CheckBox/TriState,
   Select ou CheckBox solto); "Populares" usa `getPopularManga`. Até 3 consultas simultâneas,
   timeout de 20 s por fonte (a que falha é trocada pela próxima), resultados intercalados e
   sem repetidos por título; cache em memória por gênero.
4. **Feed** (aba): "gostinho" estilo TikTok, em tela escura. Desliza para cima → próxima obra;
   para o lado → até 4 telas do começo do capítulo 1 (fatias de webtoon empilhadas até encher a
   tela; pula a 1ª página de capítulos longos, banners de créditos e páginas repetidas da mesma scan)
   e um cartão final "Continuar lendo". Ações: Ler (abre o leitor no cap. 1), Detalhes e favoritar.
   Implementação em `ui/ReelsScreen.kt`: "Populares" de até 4 fontes sorteadas (as de manhwa primeiro),
   intercaladas, sem repetidos; prepara a obra atual e as 3 seguintes (capítulos → páginas → imagens,
   no máximo 3 ao mesmo tempo, timeout de 30 s); a que falha some em silêncio. O estado fica em memória
   (trocar de aba mantém a posição). `ImageLoader.decodeTop` decodifica só o topo de cada página.
5. **Biblioteca**: favoritos e histórico.
6. **Engrenagem** (Home): "Idiomas" (reabre a boas-vindas; ao mudar, instala o que faltar) e
   "Extensões (avançado)" — instalar/remover/atualizar manualmente, filtros, +18, auto-update,
   "Remover todas" (pausa a instalação automática) e "Reinstalar fontes dos meus idiomas".

## O que faz
- Instala as extensões dentro do app (sem instalar APK no sistema), conferindo a assinatura
  do Keiyoushi (SHA-256 `9add655a…4da2`).
- Explorar: populares, recentes, busca por fonte e busca global.
- Detalhes, lista de capítulos, favoritos, histórico e progresso de leitura.
- Leitor vertical contínuo (webtoon), sem espaço entre páginas, tela cheia, pinça para zoom,
  pré-carregamento das próximas páginas, botão de próximo capítulo no fim.
- Páginas muito altas são fatiadas (sem estourar memória); suporte a AVIF/JXL/HEIF.
- WebView para passar por Cloudflare/login; os cookies são usados pelo app.

## Como funciona por dentro
As extensões (extensions-lib 1.6) esperam que o app forneça `eu.kanade.tachiyomi.source.*`,
`eu.kanade.tachiyomi.network.*`, OkHttp, Jsoup, kotlinx.serialization, Injekt, QuickJS e RxJava.
Essas classes vêm do Mihon (Apache 2.0) em `app/src/main/java/eu/kanade/...`.
O carregamento fica em `com/rungo/manhwa/data/ExtensionManager.kt`.

### Instalação automática (`data/AutoInstaller.kt`)
- Observa `ExtensionManager.ready` (extensões já baixadas carregadas do disco), `Settings.langs`,
  `Settings.allowNsfw`, `Settings.dismissed` e o índice; quando o conjunto-alvo muda, reexecuta.
- Alvo: extensões com alguma fonte cujo idioma casa com os escolhidos (`langMatches`).
  Extensões só "all"/"other" (Komga, Jellyfin, LANraragi, Cubari…) ficam de fora — geralmente
  exigem servidor próprio; só as de `ALL_WHITELIST` (hoje "Taddy INK (Webtoons)") entram.
  Multi-idioma com fonte no idioma (MangaDex, Webtoons.com) entram, e a Home/busca global
  mostram só as fontes do idioma (`ExtensionManager.visibleSources`).
- "Remover todas" liga `Settings.autoPaused`: nada é reinstalado até o usuário trocar idiomas
  ou tocar em "Reinstalar fontes dos meus idiomas" (que também limpa `Settings.dismissed`).
- +18 (`contentWarning == 3`) só com `Settings.allowNsfw` ligado (padrão: desligado).
- Pula instaladas/em instalação e as que o usuário removeu manualmente (`Settings.dismissed`).
- Downloads limitados a 4 simultâneos (semáforo em `ExtensionManager`, vale também para
  instalação manual e atualizações). Fila com as focadas em manhwa (`ManhwaFilter`) primeiro.
  Falhas são contadas ("N fontes não puderam ser preparadas" + tentar de novo) sem travar.
- Atualizações continuam pelo auto-update existente (`Settings.autoUpdate` → `updateAll()`).
- Ordem de grandeza (índice de dez/2026, sem +18): pt ≈ 118 extensões, en ≈ 400.

## Komi VIP (`data/Vip.kt`, `ui/VipScreen.kt`)
Três planos pagos por Pix, sem servidor. Ler, buscar, fontes e Feed continuam grátis.

| | Grátis | Plus | Pro | Ultra |
|---|---|---|---|---|
| Preço mensal / anual | – | R$ 3,90 / 39,00 | R$ 7,90 / 79,00 | R$ 14,90 / 149,00 |
| Paletas de cores | Dinâmico + Roxo (+ a que já usava) | todas | todas | todas |
| Capítulos baixados | 20 | 150 | ilimitado | ilimitado |
| Categorias | 3 | 10 | ilimitado | ilimitado |
| Migrar obra | – | – | ✓ | ✓ |
| AMOLED e ícones do app | – | – | – | ✓ |

Preços e limites ficam em `VipTier` e `VipLimits`.

**Lançamento: Ultra liberado para todos.** Enquanto `docs/vip.json` tiver `"ultraForAll": true`,
todo mundo tem o Ultra de graça e a tela de planos esconde o botão de comprar. Para o VIP
começar a valer, troque para `false` e faça push: cada app lê o arquivo ao abrir
(sem internet, vale o último valor lido) e volta ao grátis, com o ícone padrão restaurado.

**Como vender um plano**
1. No app, o usuário escolhe o plano e paga o Pix gerado (QR ou copia e cola, com o
   identificador `KOMI` + código do pedido).
2. Ele manda o comprovante com o **pedido** e o **ID do aparelho** (e-mail da chave Pix).
3. Confira no banco e gere o código: `python3 tools/vip.py pro anual A1B2-C3D4`
   (plano `plus|pro|ultra`, período `mensal|anual|vitalicio|<dias>`).
4. Mande o código `KOMI-…`; ele cola em Mais → Komi VIP → "Já tenho um código".

O código é assinado (ECDSA P-256) e só vale no aparelho daquele ID. A chave privada é
`vip-key.pem` (fora do git; backup em `~/komi-chave-backup`). **Sem ela não dá para gerar
códigos novos**, e se ela vazar qualquer um gera: guarde junto com a chave de assinatura.

## Compilar
Requer JDK 17+ e Android SDK (platform 37.2).
```
./gradlew assembleRelease
```
APK em `app/build/outputs/apk/release/app-release.apk`.
Assinatura: `app/release.jks` com as senhas em `keystore.properties` (os dois ficam fora do git).

## Créditos
Código de `source-api` e `network` adaptado do [Mihon](https://github.com/mihonapp/mihon) (Apache 2.0).
Extensões: [Keiyoushi](https://github.com/keiyoushi/extensions-source).
