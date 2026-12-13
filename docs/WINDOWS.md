# DiskGram no Explorador do Windows

## Primeira configuração

1. Em Sincronização de canais, escolha as fontes automáticas. Revise canais, grupos, Mensagens Salvas e conversas privadas separadamente. Fontes protegidas são ignoradas. A indexação registra o catálogo e pode levar vários ciclos.
2. Abra Explorador no DiskGram. Escolha uma letra livre e as mídias que devem aparecer. Use uma segunda letra para separar a biblioteca em modo de leitura com WinFsp.
3. Para abrir arquivos sob demanda, ative Windows Cloud Files e escolha uma pasta vazia em NTFS, fora de outras nuvens. Monte a unidade e abra a pasta nativa. No Explorador do Windows, use Fixar no Acesso rápido para ter um atalho lateral.
4. Mantenha o DiskGram em execução na bandeja para acessar conteúdo online. Use Baixar tudo para disponibilizar os arquivos atuais da pasta nativa sem internet. Isso inclui os arquivos pessoais e a seleção de mídias. O cálculo de espaço considera o tamanho total e reserva 512 MB. Novas entradas continuam sob demanda.
5. Use Liberar espaço enquanto a seleção ainda estiver ativa. Desmontar, trocar de perfil, ocultar ou desmarcar uma fonte preserva arquivos locais. Prefira uma pasta privada por perfil. Arquivos já baixados podem permanecer legíveis mesmo com o aplicativo bloqueado.

## Vínculos

Comece com uma pasta de teste. Cada vínculo usa uma pasta local e uma pasta na raiz da unidade montada. Escolha envio, recebimento ou ambos. Os vínculos são verificados periodicamente enquanto a unidade está montada, dentro do horário escolhido. Horas iguais liberam o dia inteiro. O intervalo pode atravessar a meia-noite.

- Uma exclusão não apaga a outra cópia. Arquivos ausentes podem voltar.
- Se as duas cópias divergem sem histórico ou ambas mudaram, compare-as manualmente. Guarde uma cópia de cada uma antes de igualar os conteúdos.
- Versões anteriores ficam ao lado do destino com o prefixo `.dg-previous-` e ocupam espaço.
- A pasta nativa é de leitura. Mantenha os vínculos fora dela e das unidades virtuais.

## Compilação no Windows

A tarefa Gradle `:desktop:prepareCloud` usa Visual Studio Build Tools com C++ x64 e Windows SDK. O executável DiskGramCloud.exe é distribuído em cloud nos recursos da aplicação.
