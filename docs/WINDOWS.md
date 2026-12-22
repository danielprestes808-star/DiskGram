# DiskGram no Explorador do Windows

## Atualizações a partir da versão 5.0.1

Quando o download e a verificação terminarem, o DiskGram oferece duas opções no Windows.

- **Atualizar e reabrir** inicia o instalador, encerra o DiskGram e volta ao mesmo perfil. O botão aguarda a fila de transferências e a sincronização de canais. Salve o trabalho e feche arquivos abertos na unidade virtual antes de reiniciar.
- **Ao sair** permite continuar usando o programa. A atualização será instalada quando o processo terminar. Fechar a janela pode manter o DiskGram na bandeja.

Para rever a escolha, use **Ajustes → Sobre → Ver atualização pronta** ou **Atualização pronta** no menu da bandeja. A versão instalada recebe o MSI e a portátil recebe o ZIP. O instalador confere o SHA-256 do pacote antes de substituir os arquivos. O registro fica em `updates/install.log` no cache do perfil.

## Transferência pelo QR Code

Abra a unidade no DiskGram, selecione **Drop** e escolha uma pasta. Habilite a rede local somente em uma rede privada. Inicie a sessão e leia o QR Code no outro aparelho. Confira a impressão digital do certificado antes de acessar. O código permite acessar os arquivos compartilhados por até 30 minutos. Encerre a sessão ao terminar. Esse acesso temporário é independente do login da conta.

## Primeira configuração

1. Em Sincronização de canais, escolha as fontes automáticas. Revise canais, grupos, Mensagens Salvas e conversas privadas separadamente. Fontes protegidas são ignoradas. A indexação registra o catálogo e pode levar vários ciclos.
2. Abra Explorador no DiskGram. Escolha uma letra livre e as mídias que devem aparecer. Use uma segunda letra para separar a biblioteca em modo de leitura com WinFsp.
3. Para abrir arquivos sob demanda, ative Windows Cloud Files e escolha uma pasta vazia em NTFS, fora de outras nuvens. Monte a unidade e abra a pasta nativa. No Explorador do Windows, use Fixar no Acesso rápido para ter um atalho lateral.
4. Mantenha o DiskGram em execução na bandeja para acessar conteúdo online. Use Baixar tudo para disponibilizar os arquivos atuais da pasta nativa sem internet. Isso inclui os arquivos pessoais e a seleção de mídias. O cálculo de espaço considera o tamanho total e reserva 512 MB. Para baixar também as próximas entradas, marque o modo contínuo antes de montar. Desative-o antes de liberar espaço. A reserva de 512 MB é verificada por arquivo e depende do uso simultâneo do disco.
5. Use Liberar espaço enquanto a seleção ainda estiver ativa. Desmontar, trocar de perfil, ocultar ou desmarcar uma fonte preserva arquivos locais. Prefira uma pasta privada por perfil. Arquivos já baixados podem permanecer legíveis mesmo com o aplicativo bloqueado.

## Vínculos

Comece com uma pasta de teste. Cada vínculo usa uma pasta local e uma pasta na raiz da unidade montada. Escolha envio, recebimento ou ambos. Os vínculos são verificados periodicamente enquanto a unidade está montada, dentro do horário escolhido. Horas iguais liberam o dia inteiro. O intervalo pode atravessar a meia-noite.

- Uma exclusão não apaga a outra cópia. Arquivos ausentes podem voltar.
- Se as duas cópias divergem sem histórico ou ambas mudaram, compare-as manualmente. Guarde uma cópia de cada uma antes de igualar os conteúdos.
- Versões anteriores ficam ao lado do destino com o prefixo `.dg-previous-` e ocupam espaço.
- A pasta nativa é de leitura. Mantenha os vínculos fora dela e das unidades virtuais.

## Compilação no Windows

A tarefa Gradle `:desktop:prepareCloud` usa Visual Studio Build Tools com C++ x64 e Windows SDK. O executável DiskGramCloud.exe é distribuído em cloud nos recursos da aplicação.

## Perfis e integração

Em Unidade, use Outro perfil deste PC para abrir uma janela separada. Entre na segunda conta e configure outra letra. Guarde o nome do perfil para reabri-lo. Cada janela mantém o próprio banco de dados, cache de sessão e configuração de montagem.

Em Pasta nativa, ative o atalho no Acesso rápido e o menu de contexto conforme necessário. No Windows 11 os comandos podem ficar em Mostrar mais opções. O atalho pode permanecer após desmontar. O comando de disponibilidade mostra o estado de um arquivo. A pasta NTFS é registrada como raiz de sincronização do Windows. Os estados de disponibilidade aparecem conforme a configuração de exibição do Explorador. O comando Gerar miniatura solicita uma prévia ao cache do sistema e pode baixar conteúdo. A prévia depende do formato e dos codecs instalados. Se o Windows recusar o registro visual, o aplicativo ainda tenta disponibilizar arquivos sob demanda pelo Cloud Files.

Em Revisar, compare os caminhos e selecione a versão a manter. O histórico registra as substituições feitas pelos vínculos a partir desta versão. Restaurar gera uma cópia com nome novo na pasta local. A busca de duplicados lê arquivos locais de mesmo tamanho e compara SHA-256. Não há remoção automática.

## DiskGram Connect

1. Monte a unidade e abra Connect. Selecione uma pasta. A sessão mostra os arquivos diretamente nela, sem percorrer subpastas. Use uma pasta dedicada e não inclua segredos.
2. Para conectar o celular, habilite a rede local privada. O acesso padrão fica neste PC. Para receber arquivos, habilite também o recebimento antes de iniciar.
3. Abra o link temporário em um navegador. O certificado é gerado para a sessão. Confira a impressão SHA-256 exibida no PC antes de aceitar. Se o navegador não permitir verificar, interrompa. Quem tiver o link poderá acessar os arquivos durante a sessão. Não publique o link nem abra portas no roteador.
4. Use a busca, as prévias opcionais e o reprodutor. Prévias podem gerar tráfego. A posição é compartilhada ao reabrir a mídia em outro navegador na mesma sessão. Transmitir vídeo depende da função de reprodução remota do navegador e do receptor.
5. Os envios chegam em Downloads/DiskGram dentro de uma pasta por sessão, com sufixo .download. Confira a origem e o conteúdo antes de remover o sufixo. O limite é de 1 GiB por arquivo e 2 GiB por sessão.
6. Encerre no PC. A sessão expira em 30 minutos e é fechada ao desmontar. Arquivos já transferidos permanecem nos aparelhos.

### DiskGram Web em uma sessão Drop

No Explorador do DiskGram, escolha Drop e selecione uma pasta. Ative a rede local apenas em rede privada. A sessão HTTPS dura 30 minutos e depende do PC ligado. Confira a impressão digital do certificado antes de abrir o endereço em outro aparelho. Qualquer pessoa com o link pode acessar os arquivos diretamente nessa pasta durante a sessão.

Use as categorias, a pesquisa e a ordenação para localizar arquivos. Anterior e Próximo respeitam a categoria e a pesquisa atuais. O navegador precisa ser compatível com o formato da mídia. A recepção opcional aceita seleção múltipla ou arrastar e soltar, com limite de 1 GiB por arquivo e 2 GiB por sessão.

## Recuperação e unidade na versão 5.5

Em Dispositivos, confira as pastas de backup e as falhas sem registro de arquivo. Quando o vínculo original se perde, a tentativa individual fica indisponível. Antes de confirmar uma nova varredura, confira as pastas ativas. A operação pode enviar todos os arquivos pendentes permitidos nessas pastas. Arquivos ausentes precisam ser recuperados na origem.

O limite de velocidade da unidade também vale para leituras e gravações pelo servidor WebDAV. As operações simultâneas compartilham esse limite.

## Atualização 6.5

Em Explorador, Preparar acesso sob demanda preenche uma pasta nativa e habilita atalho e montagem automática no formulário. O download integral permanece desligado nesse modo. Confira o caminho da pasta, a letra e os vínculos existentes antes de salvar.

Quando uma atualização portátil com reinício termina com código de erro nos primeiros 12 segundos da nova execução, o atualizador restaura os componentes anteriores e tenta abrir a versão anterior. Uma saída normal ou abertura lenta não aciona a reversão. O MSI usa a recuperação do Windows Installer. A reversão portátil não desfaz mudanças no banco de dados.
