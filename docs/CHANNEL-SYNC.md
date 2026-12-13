# Catálogo de canais — 1.8.3

## Como usar

1. Selecione a unidade (perfil) em **Início** ou pelo botão **Unidades** da tela de sincronização.
2. Abra **Sincronização** no menu. No celular, essa opção fica na navegação inferior.
3. Busque e marque canais e grupos. **Selecionar visíveis** considera a busca atual; a seleção é salva automaticamente.
4. A sincronização começa automaticamente ao conectar a conta ou selecionar canais. **Sincronizar agora** permite antecipar a próxima verificação. A tela permanece aberta e mostra quantas mídias foram indexadas, reconhecidas como existentes ou restringidas pelo Telegram.
5. Abra **Galeria → Canais** para consultar o catálogo: filtre por canal, por tipo (fotos, vídeos, áudios, GIFs, arquivos) e busque por nome de arquivo. Cada item abre a mensagem original no Telegram.
6. Use a aba **Logs** para acompanhar cada canal, avisos, erros e o resultado da execução. No desktop, **Log** também abre essa tela diretamente.

O catálogo é local (`channel-library.db`) e guarda apenas metadados: canal, mensagem, nome, tipo MIME, tipo de mídia, data e miniatura. Nenhum tópico, pasta ou cópia é criada no supergrupo, e nada é baixado para o dispositivo durante a indexação. Os canais de origem não são apagados. Desmarcar um canal interrompe novas indexações, mas não remove o que já está no catálogo.

**Parar** encerra a execução após a mídia atual. O ponto de continuação é salvo por página, então retomar nunca duplica entradas. **Sincronizar agora** retoma o trabalho; o agendamento automático também pode iniciar uma nova execução. No desktop, a verificação periódica ocorre com o aplicativo em execução; no Android, o sistema controla o agendamento em segundo plano.

Os logs guardam os últimos 200 eventos por conta e unidade, inclusive entre reinicializações. Há busca e filtro de avisos/erros, e o texto dos registros pode ser selecionado para copiar. Não são registrados corpos de mensagens, legendas de arquivos ou credenciais.

## Mudanças desta versão

- **Todos os canais e grupos aparecem na seleção.** Antes só canais de transmissão eram listados; supergrupos e grupos ficavam de fora.
- **Conteúdo protegido deixou de ser bloqueado.** Como nada é copiado, apenas metadados são lidos; canais com "restrição de salvamento" agora podem ser indexados.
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
