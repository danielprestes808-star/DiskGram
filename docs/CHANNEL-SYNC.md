# Catálogo de canais

Na versão 5.0 a indexação segue independente da [cópia opcional por canal e do resumo diário](MEDIA-CENTER.md). As restrições do Telegram continuam valendo para cópias.

## Primeiros passos

1. Abra **Canais**, confira a unidade e marque os canais ou grupos desejados. O DiskGram salva a seleção por conta e unidade.
2. O app começa a indexar automaticamente. Na primeira execução após a atualização, ele percorre o histórico para preencher os novos filtros. Pode demorar em contas com muitos canais. O progresso é salvo por página.
3. Em **Galeria → Canais**, escolha um canal, um tipo de mídia ou uma coleção. Role para carregar mais itens. Use dois dedos ou **Filtros → Colunas** para mudar a grade.
4. Abra uma mídia para ver fotos, ouvir áudio ou reproduzir vídeos. Deslize a barra de ações na horizontal para encontrar **Favoritar**, **Ver depois**, **Álbum**, **Ocultar**, **Capa do canal** e **Telegram**. Outros documentos abrem no Telegram.
5. Selecione um canal e toque em **Fixar canal** para destacá-lo em **Início**. As capas personalizadas aparecem ali. Para definir uma capa de pasta, selecione uma imagem dentro da pasta em **Arquivos**.
6. Em **Ajustes → Aparência**, escolha a tela inicial e a ordem de Galeria e Arquivos. No Windows é possível recolher o menu e fixar pastas em abas durante a sessão.

## Busca e reprodução

A busca principal acrescenta resultados dos canais e de outras unidades indexadas da conta. A galeria pesquisa por nome, legenda e álbum. Os filtros de tamanho, duração e altura dependem das informações do Telegram. Duplicados são identificados pelo identificador estável do arquivo no Telegram. Nada é excluído automaticamente.

Em **Filtros**, escolha se deseja reproduzir a próxima mídia do mesmo tipo entre os itens carregados. No Windows, a prévia silenciosa ao passar o mouse é opcional e usa dados. A reprodução usa o cache local. Abrir uma foto pode baixar a imagem completa. O histórico e a posição de reprodução ficam na unidade local.

## Privacidade

O banco local `channel-library.db` guarda metadados, incluindo nome, legenda para busca, miniatura, identificador, tamanho e duração quando disponíveis. Por padrão, somente os metadados são indexados. Desmarcar um canal tira seus resultados da galeria e mantém o catálogo local.

Para ocultar um álbum inteiro, abra um item já adicionado a ele e escolha **Ocultar álbum**. A operação vale para os itens atuais com o mesmo nome de álbum na unidade. Para desfocar as miniaturas, use **Filtros**.

O PIN de 6 a 16 dígitos restringe a visualização dos itens ocultos nesta unidade. Guarde-o em local seguro, pois não existe recuperação. A ocultação não criptografa o banco, o cache ou os arquivos, nem oculta uma cópia presente em outra unidade ou no Telegram. O bloqueio do aplicativo no Android é uma configuração separada.

## Sincronização

Enquanto conectado, o app processa eventos dos canais selecionados e mantém as verificações periódicas. O Android controla o agendamento em segundo plano. No computador, mantenha o aplicativo em execução. A leitura de histórico alterna páginas com até dois canais em paralelo. **Parar** interrompe a verificação atual. **Sincronizar agora** antecipa a próxima execução. Consulte **Logs** para investigar falhas.

## Histórico das versões anteriores

- **Todos os canais e grupos aparecem na seleção.** Antes só canais de transmissão eram listados; supergrupos e grupos ficavam de fora.
- É possível indexar metadados de canais com restrição de salvamento. A restrição impede a cópia de mídias protegidas.
- **Todas as mídias são indexadas**, incluindo documentos, PDFs, arquivos compactados e GIFs. Antes só fotos, vídeos e áudios entravam.
- **Filtros por tipo corrigidos.** Os GIFs eram gravados como vídeo e o filtro "GIFs" nunca encontrava nada; agora o catálogo guarda o tipo (`image`, `video`, `audio`, `gif`, `file`) e a Galeria tem o filtro **Arquivos**.
- **Indexação muito mais rápida.** O checkpoint passou a ser gravado por página em vez de por mídia, sem perder a retomada: reindexar uma página só reconta entradas existentes. Antes cada mídia gerava uma gravação completa da seleção no armazenamento.
- **Interrupção responsiva.** Parar, perder conexão, desmarcar o canal ou trocar de unidade/conta continua sendo detectado durante a página, com o progresso preservado.
- **Reindexar** no painel de sincronização zera os cursores dos canais marcados para varrer o histórico inteiro de novo. É o caminho para catálogos criados antes de 1.8.1 receberem documentos e GIFs; entradas repetidas são reconhecidas, não duplicadas.
- A navegação **Sincronização** deixou de abrir Arquivos e **Log** deixou de abrir Transferências. Arquivos continua disponível no menu.
- Seleção em lote passa a ser uma única gravação: uma falha não deixa a tela fingindo que os canais foram salvos.
- O estado ocupado cobre também a descoberta dos canais. Execuções simultâneas não iniciam indexações concorrentes.
- Falhas em um canal são registradas e os demais continuam.
- O Android pede nova tentativa ao agendador quando a execução falha.
- A continuação do histórico consulta estritamente antes do último ID processado. A [TDLib inclui a mensagem de referência e pode retornar menos mensagens que o limite](https://core.telegram.org/tdlib/docs/classtd_1_1td__api_1_1get_chat_history.html); remover essa mensagem da resposta podia fazer uma página curta parecer o fim do histórico.
- Páginas sem mídia mantêm o cursor e páginas que não avançam geram erro, evitando ciclos infinitos.

## Validação

Os testes de regressão cobrem parada/retomada sem duplicação, troca de unidade, isolamento dos logs por conta/unidade, limite do histórico, concorrência, falha parcial, seleção atômica, canais protegidos, indexação de documentos, falha de escrita no catálogo, cancelamento, paginação e os filtros por tipo do catálogo. Os testes Compose exercitam a aba Logs, seu filtro e a apresentação de erro ao salvar a seleção. A Galeria é testada com mídias de canais fora das consultas pessoais.

Esses testes usam clientes Telegram simulados. Uma indexação real depende das permissões, do conteúdo e da conectividade da conta; esta atualização não inicia cópias na conta do usuário durante a verificação.
