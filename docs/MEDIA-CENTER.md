# Central de mídias - 1.7.20

A navegação Desktop oferece Início, Arquivos, Mídias, Sincronização, Offline e Lixeira, além de Logs e Opções. No Android, Mídias usa a mesma tela compartilhada, com seletores roláveis para caber em telas pequenas. Offline e Lixeira continuam acessíveis pelos atalhos existentes do celular.

## Uso

- Abra Mídias e selecione Todas, Celular, Computador ou Canais.
- Combine a origem com Tudo, Fotos, Vídeos ou Áudios. Álbuns organiza o conteúdo pelas pastas reais da origem selecionada.
- A origem aparece nas miniaturas e na lista. Abrir um álbum ou navegar no visualizador preserva a origem.
- A linha do tempo, os totais por dia e Selecionar tudo usam o mesmo filtro aplicado à paginação.
- A central mostra as mídias da unidade ativa. Arquivos sem origem conhecida aparecem em Todas, identificados como Não identificados.
- A seleção de canais e os logs permanecem em Sincronização. Novos áudios também são elegíveis para cópia; os pontos de continuação existentes são preservados.

## Armazenamento e alcance

As abas consultam o campo persistido FileOrigin. Não copiam arquivos e não mudam a origem ao visualizar ou baixar em outro dispositivo. Os metadados existentes incluem pasta, datas, hash, referências remotas e disponibilidade local. A capa do álbum também respeita a origem e a unidade ativa.

Esta entrega implementa a divisão da central e incorpora as correções de sincronização descritas em CHANNEL-SYNC.md. As configurações existentes de backup de pastas e seleção de canais continuam operacionais. Os controles detalhados propostos por aplicativo/pasta de celular, cadastro individual de dispositivos, deduplicação visual por hash e novos metadados de dispositivo não foram acrescentados nesta versão. O repositório não possui um aplicativo Web; website é o site de apresentação.

## Verificação

GalleryQueryTest verifica as quatro origens, áudios, paginação, seleção, contagens e capas, incluindo exclusão de outra unidade, ocultos e lixeira. MediaOriginSelectorTest exercita a troca entre os quatro seletores. ChannelSyncRecoveryTest inclui cópia de áudio, exclusão de documentos comuns e retomada sem repetir cópias.
