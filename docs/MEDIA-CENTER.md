# Central de mídias do DiskGram 5.1

## Continuidade entre aparelhos

1. Entre com a mesma conta e selecione a mesma unidade no celular e no computador. Em **Ajustes → Segurança**, configure a recuperação da chave e restaure a mesma chave nos demais aparelhos.
2. Abra **Dispositivos → DiskGram Connect** em cada aparelho e confirme a sincronização. Ela vem desativada. O DiskGram salva na unidade do Telegram um documento criptografado por instalação. A legenda contém um identificador aleatório. Outros participantes da unidade podem ver o documento.
3. Abra os mesmos canais nos dois aparelhos e aguarde a indexação. A cada dois minutos com o aplicativo ativo, o DiskGram tenta combinar leituras, posições, favoritos, álbuns e a lista Ver depois. Use **Atualizar histórico** para antecipar a consulta. O horário do registro indica quando houve alterações.
4. O histórico cobre até 2.000 itens de canais, 1.000 posições de arquivos e 10.000 marcações de leitura por registro. A leitura consulta até 20 registros. Sincronize antes de trocar de aparelho. Desativar mantém os registros existentes.
5. **Dispositivos → Aparelhos conectados** consulta as sessões do Telegram com o mesmo identificador de aplicativo. Confira o modelo e a hora antes de desvincular. Encerrar uma sessão não apaga arquivos locais ou registros anteriores.

## Reprodução e organização

- Abra um vídeo ou áudio de canal e toque em **Mini** para navegar enquanto ele toca. **Expandir** restaura o player. **Fila** permite saltar para outro item da seleção.
- Em **Novidades**, deslize os filtros até **Memórias** ou **Duplicados**. Memórias usa a data de criação. Duplicados compara hashes já disponíveis na unidade e permite revisar até 500 arquivos sem excluir cópias automaticamente.
- **Dispositivos → Saúde do DiskGram** exibe pendências, falhas, cache e o estado da sincronização. **Conferir e atualizar catálogo** solicita uma sincronização incremental e atualiza as estatísticas.

## Novidades

Abra **Início → Adicionados recentemente → Ver tudo**, **Galeria → Novidades** ou **Canais → Novidades**. A seção inicial acompanha a preferência de arquivos recentes. A opção de ocultar canais do Início também vale para essa seção.

O histórico separa a data de criação da mídia da chegada à unidade. O primeiro backup de um arquivo local atualiza sua data de entrada. Ao recuperar arquivos remotos, o DiskGram usa a data da mensagem. Para canais, vale o instante da primeira indexação registrada neste aparelho. Itens já catalogados antes da atualização continuam na Galeria e ficam fora das novidades quando não há data de indexação confiável.

- Combine origens e filtre por período, tipo ou situação do backup. Use **Carregar mais** para ampliar o conjunto antes de filtrar. A tela começa com até 120 registros de cada catálogo e pode chegar a 5.000 por catálogo.
- Cada grupo mostra o horário do item mais recente naquele dia, origem e situação. Os totais consideram os registros carregados. Uma publicação e sua cópia na unidade podem aparecer separadamente.
- **Catalogada** indica que a publicação depende do canal. **Backup confirmado** indica um arquivo da unidade com referência remota e estado de backup concluído. **Offline** indica a opção de manter o arquivo disponível no aparelho.
- Os indicadores de novidade começam na primeira abertura da seção por conta e unidade. As leituras são locais. **Marcar exibidas como vistas** só afeta a seleção carregada.
- Em **Backup e resumo**, habilite o resumo opcional a partir das 19h locais. O aplicativo precisa estar ativo, conectado e com notificações de backup permitidas. O aviso contém contagens, sem nomes ou miniaturas.

## Cópia de publicações

Em **Canais**, selecione uma fonte. Depois abra **Novidades → Backup e resumo** e ative a chave do canal desejado. A sincronização tentará copiar as novas mídias permitidas para um tópico na unidade atual. A opção é local, por conta, unidade e fonte. Ative em apenas um aparelho para reduzir o risco de cópias simultâneas. Desmarcar a fonte desativa a cópia.

O Telegram recebe a mídia com legenda e marcador de origem quando o formato permite. Todos os participantes da unidade podem acessar o conteúdo. A cópia usa o Telegram diretamente e fica indisponível com a criptografia de arquivos do DiskGram habilitada. Restrições da fonte são respeitadas. Confira os registros em **Canais**.

## Dispositivos

Consulte a conexão deste aparelho, a unidade ativa, o último backup, as pastas e transferências. No Windows, o controle da unidade virtual aparece quando disponível. No celular, abra os ajustes pela engrenagem no Início ou pelo botão na aba Dispositivos.

## Uso da Galeria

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

### Revisão e histórico

Em Parecidas, o DiskGram compara localmente até 180 fotos do filtro atual com miniatura disponível. Os grupos são sugestões por cor e contraste. A análise não exclui arquivos.

Em Dispositivos, o Histórico de atividade reúne os últimos 100 registros de canais da unidade e até 30 transferências por estado do perfil. Use Só falhas para investigar problemas e Transferências para gerenciar a fila.

### Histórico de canais e legendas

A versão 5.1.1 revisa uma vez o índice das fontes selecionadas e retoma o trabalho por página. Os filtros Canais avulsos e Supergrupos usam o tipo da conversa no Telegram. Tópicos de fórum permanecem vinculados ao respectivo supergrupo.

Na galeria, abra Backup e resumo diário. Ative a cópia nas fontes desejadas e selecione Incluir anteriores individualmente ou para todas as cópias ativas. A seleção para indexação por si só não autoriza o envio de conteúdo a uma unidade compartilhada. As cópias exigem conteúdo permitido e criptografia de arquivos do DiskGram desativada. Desligar a opção interrompe novas cópias e mantém as anteriores.

Durante a reprodução use Legenda SRT/VTT para abrir um arquivo local UTF-8 com até 4 MiB. A legenda vale para o vídeo atual e pode ser removida nos controles.

### Recuperação da biblioteca pelo Connect

Use a mesma conta Telegram, unidade e chave de recuperação nos dois aparelhos. Em Dispositivos, ative DiskGram Connect e Recuperar canais e supergrupos nas duas instalações. O Connect inclui até 2.000 identificadores de fontes e o layout da galeria no registro criptografado. Uma fonte nova precisa estar acessível, sem proteção de conteúdo, e ser um canal ou supergrupo. Exclusões locais são preservadas. A importação inicia a indexação sem habilitar cópia de mídias.

Use a ação de aparência do aparelho de origem para substituir colunas, agrupamento e fixados. Permissões, PIN, pastas locais e preferências de exclusão permanecem locais. Desativar a recuperação mantém fontes já importadas. Desligar o Connect não apaga registros enviados anteriormente. A data de um aparelho indica a última alteração publicada.

### Tópicos, Cinema e dispositivos na versão 5.3

Em Canais, abra Supergrupos, selecione um grupo e use Tópicos. Uma lista vazia inclui todos os tópicos, inclusive futuros. Uma seleção explícita inclui somente as mensagens identificadas com os tópicos escolhidos. A mudança reinicia a leitura do grupo, preserva as cópias existentes e mantém o histórico no catálogo local. Configure seleções parciais em cada dispositivo. O Connect omite essas fontes da recuperação automática para evitar importar o grupo inteiro.

Em Galeria, Canais, Cinema, as coleções mostram até 24 vídeos por seção e respeitam a seleção de origem e o desfoque. No Connect, a restauração opcional inclui tema, ordenação, grades e idiomas do player. Credenciais, permissões, segurança e políticas de exclusão permanecem locais.

Em Dispositivos, consulte o código DG da conta Telegram e nomeie o aparelho. O recado substitui o recado anterior do remetente. O aparelho de destino o exibe por até 24 horas após sincronizar. O registro usa a chave compartilhada da unidade, portanto outros aparelhos com a chave também conseguem lê-lo. O prazo limita a exibição e não garante exclusão de todas as cópias.

As ferramentas Web trabalham com arquivos escolhidos no navegador. O cofre gera arquivos .dgv individuais, mantendo o nome visível. Ele não substitui a criptografia de arquivos do aplicativo. O scanner gera uma imagem em tons de cinza e oferece impressão pelo navegador. A detecção de duplicados compara conteúdos de até 64 MiB e não exclui originais.

### Pareamento e pedidos de sincronização na versão 5.4

Entre na mesma conta Telegram e unidade nos dois aparelhos, restaure a chave de recuperação e ative o Connect. Em Dispositivos, selecione Gerar QR em um dos aparelhos. No outro, escolha Ler ou digitar código. O Android pode fotografar o código pela câmera do sistema. Qualquer aparelho pode digitar os 12 caracteres. O convite vence em cinco minutos. Mantenha os relógios sincronizados e a tela do convite aberta até confirmar o vínculo. Para atualizar o outro aparelho antes da próxima consulta automática, use Sincronizar agora.

O QR contém um código temporário. Não contém credenciais nem a chave da unidade. O pareamento associa duas instalações já autorizadas para trocar pedidos. Ele não substitui o login do Telegram ou a restauração da chave. Os recursos existentes do Connect continuam disponíveis independentemente do pareamento.

Em um aparelho pareado, use Pedir sincronização. No destino, escolha Aceitar e iniciar ou Recusar. A aceitação inicia a sincronização dos canais selecionados localmente, respeitando tópicos, cópias e restrições. O retorno informa se o pedido foi aceito ou recusado. Consulte o histórico no destino para acompanhar a conclusão. Os pedidos expiram após 24 horas. Remover vínculo encerra os pedidos entre as duas instalações, sem encerrar sessões do Telegram. Use Aparelhos conectados para gerenciar as sessões.

### Origem dos backups antigos e navegação na versão 5.4.1

O filtro Computador mostra mídias identificadas como backup do PC na unidade ativa. Ele não espelha o disco local. A recuperação usa a correspondência entre o registro local de backup, transferência concluída, unidade, tamanho e arquivo do catálogo. A unidade recebe apenas os identificadores das mensagens recuperadas nos metadados de pastas. Atualize os dois aparelhos e use Atualizar catálogo para buscar esses dados. Transferências com falha não são repetidas por essa recuperação.

Em Galeria, Canais, use o título para trocar de origem ou atualizar. A lupa busca nome, legenda ou álbum. Em Filtros, escolha tipo, coleção e origem, procure um canal e use Ver mídias. Limpar restaura a exibição inicial.

## Revisão de canais e reprodução na versão 5.5

Em Canais, abra os detalhes de uma fonte selecionada para conferir quantidades, período e progresso. Revisar histórico percorre aquela fonte novamente. É possível sair da tela durante a revisão enquanto o aplicativo continua em execução. Se a cópia automática estiver ativa, as mídias elegíveis também podem ser copiadas. Ao retomar uma leitura interrompida, o aplicativo consulta as mensagens recentes e continua o histórico pendente.

O player permite adiantar ou atrasar legendas externas em passos de 100 ms até 10 segundos e zerar o ajuste.

No Android, abra uma imagem disponível localmente e escolha “Ler texto e identificar objetos” no menu. A análise usa os modelos locais do ML Kit por solicitação. O texto latino pode ser selecionado. Os rótulos podem aparecer em inglês e não entram no índice de pesquisa.

No DiskGram Web, a primeira visita online prepara a interface para uso offline em navegadores compatíveis. O cache contém recursos públicos da interface. Selecione novamente os arquivos locais após recarregar. O site não acessa o catálogo do Telegram.

## Dispositivos e prévias na versão 5.6

Em Dispositivos, habilite Acompanhar aparelhos nas duas telas pareadas. A consulta ocorre a cada 20 segundos enquanto a tela está ativa. O aplicativo atualiza o documento criptografado do aparelho por volta de uma vez por minuto se não houver mudanças. A atividade recente também inclui atualizações normais. A ausência de um sinal recente não comprova desconexão. Pedidos de sincronização continuam exigindo confirmação no destino.

No Android, arraste a barra de um vídeo local para ver o quadro de referência próximo. No computador, a prévia cobre até 120 intervalos de cinco segundos já reproduzidos por vídeo aberto. Na Web, use a barra sob o vídeo. A biblioteca Web cria grupos mensais pela data de modificação dos arquivos selecionados.

A análise local de fotos no Android estima a quantidade de rostos sem identificar pessoas. Se houver GPS no arquivo, o botão de mapa envia as coordenadas ao aplicativo escolhido somente ao tocar nele.

## Conexão e privacidade na versão 5.7

Em Dispositivos, use Pedir atualização em aparelhos pareados. A opção de catálogo exige a versão 5.7 ou mais recente no destino. O outro aparelho pode aceitar ou recusar. O aceite confirma o pedido e a execução é informada localmente. Cancelar retira o pedido pendente e não interrompe uma tarefa já iniciada.

A biblioteca Web agrupa automaticamente até 150 fotos escolhidas por semelhança de rostos. A primeira análise carrega modelos locais do site. Use somente com consentimento. Dê nomes a grupos para buscá-los. As sugestões podem errar. Limpar sessão remove nomes, grupos e arquivos da página. Os arquivos originais permanecem no aparelho.

O cofre Web mantém o formato DGV1 por senha e oferece DGH1 com um autenticador de plataforma WebAuthn PRF. O formato DGH1 depende da credencial e do domínio usado na criação. Preserve o original e teste a reabertura antes de confiar na cópia. Não há recuperação se perder a credencial. O Windows Hello depende da disponibilidade de PRF no navegador e autenticador.

O acesso ao Telegram em telegram.html usa um cliente independente em memória. Use as credenciais de aplicativo de my.telegram.org e aprove o QR pelo celular. Consulte as Mensagens Salvas em páginas e baixe individualmente anexos de até 64 MiB. O cliente não interpreta o catálogo DiskGram criptografado. Antes de fechar, encerre a sessão e confirme no Telegram em Dispositivos.

Para compilar os módulos Web, use Node 24 em web-tools, execute npm ci --ignore-scripts e node build.mjs. Sirva website por HTTPS ou localhost. Os módulos gerados e suas licenças ficam em website/modules. O fluxo Pages executa esses passos a cada publicação.

## Conferência do catálogo na versão 5.8

Em Dispositivos, abra Conferir mídias por origem na unidade desejada. A contagem inclui registros com backup concluído, mesmo ocultos e arquivados, e exclui itens da lixeira. A mídia que só foi indexada em um canal fica fora dessa contagem. Para comparar aparelhos, use a mesma conta, unidade e chave. Confira os filtros da galeria.

A conferência completa lê o histórico da unidade, inclusive edições antigas. Uma página que não avança interrompe a conferência antes da remoção de vínculos ausentes. A reconexão em primeiro plano solicita uma leitura incremental. A leitura completa também pode ser solicitada ao outro aparelho pareado.

Em Comparar com backups posteriores, o aplicativo procura backups concluídos na mesma unidade com o mesmo nome e tamanho e verifica a consistência do registro posterior com o catálogo. A comparação não comprova que o conteúdo original era idêntico. Ela não envia arquivos, altera o histórico nem marca falhas como resolvidas.

## Transferência local na versão 5.9

Em Dispositivos, ative o Connect na mesma unidade e pareie os dois aparelhos. Abra Transferir pela rede local nos dois. No Android 17 ou superior, autorize a rede local. Use a mesma rede Wi-Fi privada e permita a comunicação entre aparelhos no roteador. O envio funciona com IPv4 privado e um arquivo local de até 4 GiB. Redes de convidados, adaptadores virtuais e firewalls podem impedir a conexão.

No remetente, escolha Enviar arquivo ao lado do aparelho. O convite vale por cinco minutos. O destinatário confere nome e tamanho antes de aceitar. Mantenha as janelas abertas até a confirmação. Fechar a janela cancela a transferência local. O convite usa o registro criptografado do Connect no Telegram, portanto é necessária internet para negociar o envio. O conteúdo é transmitido pela rede local e gravado no armazenamento do aplicativo na unidade de destino.

As cópias recebidas permanecem locais. Toque no nome para compartilhar no Android ou abrir a pasta no computador. Excluir remove apenas a cópia recebida. Arquivos homônimos ficam separados. Salve cópias importantes fora do aplicativo antes de remover o perfil ou desinstalar.

## DiskGram 6.5 · Catálogo e aparelhos

No DiskGram Web, a página Telegram agora inclui Minhas unidades. Entre pelo QR, busque a conversa da unidade e, se houver criptografia, use a senha criada para o backup da chave. O catálogo é somente leitura. A consulta percorre o histórico, o que pode demorar em unidades grandes. A sessão lê os registros td1 e tde1 e o estado de pastas TDFS, incluindo arquivos divididos em partes. Arquivos ocultos ou na lixeira não aparecem. Use Bloquear e limpar para fechar a consulta. Encerre a sessão do Telegram ao sair. Arquivos já salvos no computador permanecem nele.

O salvamento direto requer um navegador com seletor de destino compatível. Nos demais, o limite de download é de 64 MiB. Conversas indexadas apenas na galeria de canais não fazem parte da unidade. A senha não é enviada ao Telegram. A chave é usada durante a sessão da aba.

Em Dispositivos, ative o compartilhamento de biblioteca nos dois aparelhos pareados para seguir os ajustes de um deles. A escolha é opcional e local. Evite configurar dois aparelhos para seguir um ao outro. Os parâmetros compartilhados excluem permissões, pastas e segurança. A presença em segundo plano é opcional e periódica. No Android, depende do sistema, conexão e nível de bateria. Use Notificações e atividade para filtrar o histórico e consultar pedidos.

Na Galeria, Comparar avalia até 150 imagens escolhidas manualmente, agrupando imagens com proporções e cores parecidas. Revise as sugestões. Nenhuma exclusão ocorre. No Windows, a ação Analisar da foto local usa OCR e detecção de rostos disponíveis no sistema. Isso não identifica a pessoa. Os álbuns por pessoa continuam na Web.

Nos players Android e desktop, abra o menu de velocidade e marque A. Avance pelo menos meio segundo e indique o final B. Limpe a marcação para sair da repetição. No desktop, mantenha o controle de posição sobre um ponto do vídeo local para solicitar uma prévia ao VLC. Nos fluxos remotos, a prévia depende das cenas já exibidas.
