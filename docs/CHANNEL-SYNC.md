# Sincronização de canais — 1.7.20

## Como usar

1. Selecione a unidade de destino em **Início** ou pelo botão **Unidades** da tela de sincronização. Ela deve ser um supergrupo em que sua conta possa criar tópicos.
2. Abra **Sincronização** no menu. No celular, essa opção fica na navegação inferior.
3. Busque e marque os canais de origem. **Selecionar visíveis** considera a busca atual; a seleção é salva automaticamente.
4. Clique em **Sincronizar agora**. A tela permanece aberta e mostra quantas mídias foram copiadas, reconhecidas como existentes ou restringidas pelo Telegram.
5. Use a aba **Logs** para acompanhar cada canal, avisos, erros e o resultado da execução. No desktop, **Log** também abre essa tela diretamente.

São copiadas fotos, vídeos e áudios, sem baixar todo o conteúdo para o dispositivo. Os canais de origem não são apagados. Desmarcar um canal não apaga o que já foi copiado para a unidade.

**Parar** encerra a execução após a cópia atual. O ponto de continuação fica salvo. **Sincronizar agora** retoma o trabalho; o agendamento automático também pode iniciar uma nova execução. No desktop, a verificação periódica ocorre com o aplicativo em execução; no Android, o sistema controla o agendamento em segundo plano.

Os logs guardam os últimos 200 eventos por conta e unidade, inclusive entre reinicializações. Há busca e filtro de avisos/erros, e o texto dos registros pode ser selecionado para copiar. Não são registrados corpos de mensagens, legendas de arquivos ou credenciais.

## Correções desta versão

- A navegação **Sincronização** deixou de abrir Arquivos e **Log** deixou de abrir Transferências. Arquivos continua disponível no menu.
- Seleção em lote passa a ser uma única gravação: uma falha não deixa a tela fingindo que os canais foram salvos.
- O estado ocupado cobre também a descoberta dos canais. Execuções simultâneas não iniciam cópias concorrentes.
- Interrupções, troca de unidade/conta e perda de autenticação deixam de ser anunciadas como conclusão bem-sucedida.
- Falhas em um canal são registradas e os demais continuam. Falhas na indexação final também são informadas.
- O Android pede nova tentativa ao agendador quando a execução falha.
- A continuação do histórico consulta estritamente antes do último ID processado. A [TDLib inclui a mensagem de referência e pode retornar menos mensagens que o limite](https://core.telegram.org/tdlib/docs/classtd_1_1td__api_1_1get_chat_history.html); remover essa mensagem da resposta podia fazer uma página curta parecer o fim do histórico.
- Páginas sem mídia mantêm o cursor e páginas que não avançam geram erro, evitando ciclos infinitos.
- Os avisos de restrição são contados por execução, e os logs identificam o canal correspondente.

## Validação

Os testes de regressão cobrem parada/retomada sem duplicação, troca de unidade, isolamento dos logs por conta/unidade, limite do histórico, concorrência, falha parcial, seleção atômica, restrições de mídia, falha de indexação, cancelamento e paginação. Os testes Compose exercitam a aba Logs, seu filtro e a apresentação de erro ao salvar a seleção.

Esses testes usam clientes Telegram simulados. Uma sincronização real depende das permissões, do conteúdo e da conectividade da conta; esta atualização não inicia cópias na conta do usuário durante a verificação.
