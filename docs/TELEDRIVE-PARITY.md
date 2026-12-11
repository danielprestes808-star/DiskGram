# DiskGram e TeleDrive: diagnóstico de 11/12/2026

Referência: [TeleDrive, commit ce2692e](https://github.com/Mahmud0808/TeleDrive/commit/ce2692edaa9d21b44f0699c2e3e49ef3ea4e4198).
DiskGram analisado: `ef8e0a1`. Ancestral comum: `d77d65e`.
Esta comparação é de código e testes; não comprova funcionamento com uma conta real do Telegram.

## Regressões corrigidas

- **Tela inicial:** a última reformulação removeu controles funcionais e introduziu referências inexistentes, impedindo compilar o código atual. Também mostrava contagens fixas (18/36), abria IDs de pastas fictícios (`pc`/`celular`) e anunciava sincronização ativa sem consultar seu estado. Restaurada a implementação de `ae33f8d`, idêntica à tela do primeiro commit de renomeação do DiskGram (`102828c`). Voltaram os dados reais de armazenamento, pastas e arquivos recentes, estado de conexão, permissões, avisos de segurança, sincronização e controles de backup (iniciar, pausar, retomar e cancelar).
- **Filtros de arquivos:** selecionar Galeria depois de PC/Canais mantinha a origem anterior. Agora a troca limpa esse filtro; selecionar uma origem explicitamente também limpa o seletor de mídia anterior.
- **Sincronização:** incorporada a atualização dos identificadores remotos do TeleDrive `ce2692e`. Arquivos sem mudanças de conteúdo passam a receber o identificador retornado pela sessão atual, sem incrementar indevidamente a contagem de arquivos alterados. O teste de sincronização repetida verifica os identificadores persistidos.

## O que já existe na base

O DiskGram conserva implementações de login Telegram, múltiplos drives, upload/download, divisão de arquivos grandes, criptografia, backup automático, filas de transferências, pastas, favoritos, arquivos ocultos/arquivados, lixeira, busca, galeria e visualização de mídia/documentos. A remoção dos controles da Home escondia parte dessas funções; não significava que todo o motor tivesse sido perdido.

## Diferenças que permanecem

| Área | Diferença em relação ao TeleDrive de referência |
| --- | --- |
| Navegação e aparência | DiskGram mantém paleta, estrutura de navegação e telas personalizadas. Não é uma cópia visual exata. |
| Origens | PC/celular/canais e o filtro de pastas `Galeria_*` são personalizações do DiskGram. O seletor Galeria da tela Arquivos filtra nomes de pastas; não equivale à galeria completa de fotos e vídeos. |
| Canais e supergrupos | Importação por tópicos e backup de canais têm implementação própria. Não foram removidos para igualar o upstream. |
| Windows Explorer e atualizações | Integração WebDAV/rclone e instaladores de atualização são extensões locais. |
| Miniaturas criptografadas | Faltam as melhorias recentes do upstream para mais formatos, incluindo áudio/PDF, envio e limpeza das miniaturas (`e325c14`, `d515c10`). |
| Integridade de downloads | Falta incorporar a verificação recente de tamanho/SHA-256 de downloads simples e limpeza de cópias parciais (`34c7e7d`, `ecd9d2d`). |
| Backup da chave | Falta a correção que preserva o backup anterior até concluir o novo envio (`ebc288a`). É prioridade antes de alterar uma senha de recuperação. |
| Limpeza e links | Faltam ajustes recentes de limpeza no logout/cache, restrição dos esquemas de links externos e tratamento de previews de notas criptografadas. |
| Preview e reprodução | Faltam a limitação de nomes de cache longos (`dbdf565`) e melhorias de diagnóstico de reprodução/streaming (`a10c763`). |
| Preferências e armazenamento | Faltam opção de preto puro, ajustes de idioma/cores e navegação por categoria no resumo de armazenamento. |

Essas diferenças foram identificadas no histórico e nos arquivos; não são todas regressões introduzidas pelo DiskGram. Parte são melhorias publicadas no TeleDrive depois da base utilizada. A migração dessas mudanças precisa preservar os campos de origem, tópicos e banco do DiskGram.

## Validação

Os comandos de verificação desta recuperação são:

```powershell
.\gradlew.bat :shared:desktopTest :ui:desktopTest :desktop:test :android:testDebugUnitTest :android:assembleDebug --console=plain
git diff --check
```

Antes das correções, os 270 testes do núcleo passaram, mas a compilação da UI falhou em `HomeScreen.kt`.

Após as correções, o comando completo terminou com `BUILD SUCCESSFUL`: 270 testes do núcleo, 20 da interface, 10 do desktop e 28 do Android (328 ao todo), sem falhas ou erros. A compilação do desktop e a geração dos APKs de depuração Android também passaram. A versão de recuperação é 1.7.18 (código 30). Os relatórios estão em `shared/build/reports/tests/desktopTest`, `ui/build/reports/tests/desktopTest`, `desktop/build/reports/tests/test` e `android/build/reports/tests/testDebugUnitTest`.

Para confirmar equivalência de uso ainda é necessário testar, com a conta do usuário, upload/download com comparação de conteúdo, pausa/retomada de backup, sincronização entre dispositivos, reprodução com busca, restauração de arquivos criptografados e navegação por tópicos. Não foram alterados canais, sessão, credenciais ou arquivos pessoais durante esta recuperação.
