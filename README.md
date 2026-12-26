# RonecaPlayTV

Player Android para playlists M3U fornecidas pelo usuário. O aplicativo não inclui canais, filmes ou outros conteúdos: use somente playlists e transmissões que você tem autorização para acessar.

## Recursos

- Carregamento de playlists por URL HTTP/HTTPS ou arquivo local, com várias fontes salvas e atualização manual/automática.
- Catálogo organizado em canais ao vivo, filmes, séries, doramas, favoritos, continuar assistindo, histórico e outros.
- Classificação baseada em `group-title`, `tvg-name`, `tvg-logo`, nome e caminho da URL; itens sem indicadores confiáveis ficam em “Outros”.
- Pesquisa, filtros de gênero quando disponíveis, cartazes/logos fornecidos pela playlist e ordenação de episódios identificados.
- Player em tela cheia Media3 ExoPlayer, com retomada de posição, histórico e controles de áudio/legendas oferecidos pela transmissão.
- Modo TV, navegação com foco para controle remoto, favoritos persistentes e proteção parental por PIN.
- Mensagens de rede com novas tentativas limitadas; erros do servidor externo (incluindo HTTP 522) não podem ser corrigidos pelo player.

## Build

Com Android SDK configurado, Java 17 e Gradle 8.9:

```sh
gradle assembleDebug
```

O APK de depuração é gerado em `app/build/outputs/apk/debug/app-debug.apk`.
