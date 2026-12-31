# Ajustes da base existente

Cada script desta pasta levou a base de desenvolvimento já existente de uma versão da estrutura à seguinte, sem recriá-la. Nome: `AAAA-MM-DD-objetivo.sql`.

**Banco novo não executa ajustes.** A estrutura e as regras atuais (`../estrutura/`, `../regras/`, `../cargas/`) já contêm o resultado de todos os ajustes marcados como *incorporado*.

Situações:
- **incorporado**: o efeito já está em `estrutura/`, `regras/` ou `cargas/`. Mantido só como histórico.
- **pendente**: ainda não está nos scripts oficiais; deve ser incorporado ou executado.
- **só base antiga**: corrigiu um estado intermediário da base antiga (renomeação, correção pontual); não tem efeito em banco novo.

**Correção de 23/11/2026:** a conferência de 20/11 comparou os ajustes com os scripts oficiais, não com a base real. O `pg_dump` da base atual (23/11) mostrou que parte do efeito de `2026-10-15-adequar-estrutura-documentos`, `2026-11-04-adequar-campos-pdf-variaveis-instituicao`, `2026-11-04-adequar-html-partes`, `2026-11-04-adequar-publicacao-protocolos`, `2026-11-06-ajuste-gestores-elegiveis` e das regras de tags (`regras/validar-alteracao-tags.sql`, `validar-vinculos-organizacao.sql`) não estava na base. `2026-11-23-sincronizar-base-com-oficial.sql` corrige isso. A partir de agora, a situação na base real é conferida pelo `pg_dump` em `../exportados-banco/`.

Conferência de 20/11/2026 (contra os scripts oficiais): cada coluna, tabela, índice, função, trigger, restrição e registro de carga citado nos scripts foi procurado nos scripts oficiais. Restrições que os ajustes nomeiam (`ck_*`, `fk_*`) aparecem na estrutura como `CHECK` ou `FOREIGN KEY` equivalentes, sem nome.

| Data | Script | Objetivo | Situação |
|---|---|---|---|
| 2026-10-12 | `2026-10-12-ajuste-papeis-perfis.sql` | Papéis e perfis padrão; perfil `ESSENCIAL` | incorporado (`cargas/carga-manual-teste.sql`) |
| 2026-10-15 | `2026-10-15-adequar-estrutura-documentos.sql` | Lixeira, tamanho máximo, índices únicos de Docs, RAIZ | incorporado |
| 2026-10-15 | `2026-10-15-ajuste-gestao-documentos.sql` | Papel `GESTAO_DOCUMENTOS` no perfil `ADMINISTRADOR` | incorporado (carga) |
| 2026-10-29 | `2026-10-29-ajuste-instituicao-processos.sql` | `SN_PERMITIR_DESTINATARIOS_UNICOS` e lixeira positiva | incorporado |
| 2026-10-29 | `2026-10-29-corrigir-responsavel-vigente.sql` | Corrige função (`max(uuid)` inexistente) | incorporado (`regras/validar-processos.sql`) |
| 2026-11-02 | `2026-11-02-adequar-protocolos.sql` | `PROTOCOLOS.ID_PASTA` opcional | incorporado |
| 2026-11-03 | `2026-11-03-ajuste-etapas-sem-tipo.sql` | Funções de validação após remover `TP_ETAPA` | incorporado (regras) |
| 2026-11-04 | `2026-11-04-adequar-campos-pdf-variaveis-instituicao.sql` | Campo de PDF com origem na instituição | incorporado |
| 2026-11-04 | `2026-11-04-adequar-html-partes.sql` | Partes do documento HTML | incorporado |
| 2026-11-04 | `2026-11-04-adequar-instituicao-webhook.sql` | Fuso, URLs de webhook e restrições da instituição | incorporado |
| 2026-11-04 | `2026-11-04-adequar-publicacao-protocolos.sql` | `ck_protocolo_versao_publicacao` | incorporado |
| 2026-11-04 | `2026-11-04-habilitar-publicacao-protocolos.sql` | Papel/perfil `GESTOR_DE_PROTOCOLOS` | incorporado (carga) |
| 2026-11-05 | `2026-11-05-adequar-recursos.sql` | Recursos da instituição e do Protocolo | incorporado |
| 2026-11-05 | `2026-11-05-ajuste-administrador-instituicao.sql` | Papel `ADMINISTRADOR_INSTITUICAO` no perfil `ADMINISTRADOR` | incorporado (carga) |
| 2026-11-05 | `2026-11-05-renomear-chave-recurso-protocolo.sql` | Renomeia chave e índice de recurso | só base antiga |
| 2026-11-06 | `2026-11-06-ajuste-gestores-elegiveis.sql` | Publicação exige gestor elegível | incorporado (regras) |
| 2026-11-09 | `2026-11-09-adequar-validade-sessoes.sql` | Dias de sessão móvel e absoluta | incorporado |
| 2026-11-11 | `2026-11-11-ajuste-desenvolvedor.sql` | Papel/perfil `DESENVOLVEDOR` | incorporado (carga) |
| 2026-11-13 | `2026-11-13-adequar-integracao.sql` | Chaves de webhook, consultas e tentativas de integração | incorporado |
| 2026-11-14 | `2026-11-14-adequar-finalizacao-vencimento-protocolos.sql` | `SN_GESTOR_FINALIZA` e dias de vencimento | incorporado |
| 2026-11-14 | `2026-11-14-adequar-notificacoes-documentos.sql` | Schema Notificacoes e `ARQUIVOS.DT_ALTERACAO` | incorporado |
| 2026-11-14 | `2026-11-14-renomear-eventos-notificacoes.sql` | Renomeia `Notificacoes_EVENTOS` para `EVENTOS` | só base antiga |
| 2026-11-16 | `2026-11-16-adequar-dominios-css-importacao.sql` | Domínios permitidos para importar CSS | incorporado |
| 2026-11-17 | `2026-11-17-adequar-html-css.sql` | CSS separado do documento HTML | incorporado |
| 2026-11-20 | `2026-11-20-adequar-fluxo-concentrador-resultado.sql` | Concentrador (`TP_BLOCO`), encaminhamento `C`, resultado do processo, regras de publicação das cadeias | aplicado na base atual pelo Carlos em 20/11/2026 |
| 2026-11-20 | `2026-11-20-adequar-cd-opcao.sql` | `PROCESSO_VARIAVEL_VALORES.CD_OPCAO` (substitui `VL_OPCAO`, que fica obsoleto) | aplicado na base atual em 20/11/2026 |
| 2026-11-20 | `2026-11-20-adequar-numero-prazo.sql` | Número do processo (prefixo, sequência, `CD_NUMERO`) e prazos de etapa e de parecer | aplicado na base atual em 20/11/2026 |
| 2026-11-23 | `2026-11-23-sincronizar-base-com-oficial.sql` | Leva a base atual ao que os scripts oficiais definem: triggers de tags e vínculos, gestor elegível na publicação, restrições de HTML e de publicação, índices únicos de Docs, `validar_pdf_campo` atual, `CD_FUSO_HORARIO` obrigatório; remove `Processos.RECURSOS_INSTITUICAO` (tabela indevida) | aplicado na base atual em 23/11/2026 (conferido pelo `pg_dump`) |
| 2026-11-23 | `2026-11-23-remover-vl-opcao.sql` | Remove a coluna obsoleta `PROCESSO_VARIAVEL_VALORES.VL_OPCAO` | aplicado na base atual em 23/11/2026 (conferido pelo `pg_dump`) |
| 2026-11-23 | `2026-11-23-adequar-formularios-multipla-escolha.sql` | Scripts de formulário e de campo, rótulo alternativo e ajuda por formulário, `TP_DADO = 'C'` e `PROCESSO_VARIAVEL_OPCOES` | aplicado em 23/11/2026; `testes/testar-opcoes.sql` 8/8 ok na base |
| 2026-11-23 | `2026-11-23-adequar-organizacao-usuarios.sql` | M-06 e M-16: superior do grupo, tags de sistema, lotação única, grupo de origem do processo; usuário só com dados de acesso (nome e nascimento ficam em `PESSOAS`), celular e marcas de institucional, confirmação por e-mail ou celular, foto da pessoa. Depois dele: `regras/validar-alteracao-tags.sql`, `regras/validar-organizacao.sql`, `cargas/carga-tags-sistema.sql` | aplicado na base atual (Carlos, 23–24/11/2026) |
| 2026-11-24 | `2026-11-24-migrar-tags-antigas.sql` | Migra as tags antigas da empresa para as de sistema (`GESTOR` → `gestor` nos vínculos; `SETOR DA EMPRESA` → `departamento` nos grupos) e exclui as antigas; se ainda usadas em regra de protocolo ou permissão, ficam inativas (aviso no NOTICE). Decisão do Carlos, 24/11/2026 | aplicado na base atual (24/11) |
| 2026-11-24 | `2026-11-24-adequar-quem-executa.sql` | M-05 "quem executa": `TP_REFERENCIA`, `ID_ETAPA_REFERENCIA`, `TP_PAPEL` nos destinatários; `DT_LIMITE_SUBSTITUTO`; domínio de `TP_FIM`; tabela `PROCESSO_ETAPA_ACOES_GESTOR`; funções e triggers de `regras/validar-processos.sql` | aplicado na base atual (24/11), com o T10 |
| 2026-11-24 | `2026-11-24-adequar-rotulo-ramo.sql` | `ENCAMINHAMENTOS.DS_ROTULO` (rótulo do ramo, M-01 a2); conferido com o DDL do CASE de 24/11 | aplicado na base atual (24/11) |
| 2026-12-03 | `2026-12-03-etapa-inicial-regras-fixas.sql` | Publicação recusa regra não fixa ou substituto na etapa inicial (quem abre o processo), M-05. Só recria a função de publicação | aplicado na base atual (03/12) |
| 2026-12-04 | `2026-12-04-adequar-posicao-livre.sql` | M-01 (a3) revisto: `VL_TAMANHO_DECISAO` na versão; `VL_LARGURA`, `VL_ALTURA`, `NR_POSICAO_FIM_X/Y` na etapa; `NR_POSICAO_X/Y` no encaminhamento (só em `T`). Não altera dados | aplicado na base atual (05/12) |
| 2026-12-05 | `2026-12-05-adequar-formulario-elementos.sql` | M-04: tabela `FORMULARIO_ELEMENTOS`, ordem compartilhada com os campos (trigger ao fim da transação), `TP_ACESSO` só E/L e `NR_ORDEM > 0`. Renumera rascunhos com ordem repetida; para se houver acesso fora de E/L | aplicado na base atual (05/12) |
| 2026-12-06 | `2026-12-06-adequar-inicio.sql` | M-01, T15: rótulo Início (`ID_ETAPA_INICIAL`, `NR_POSICAO_INICIO_X/Y`); condição vazia aceita no rascunho; publicação exige Início ligado, todas as etapas alcançáveis e condições preenchidas. Preenche a inicial onde ela é única | aplicado na base atual (06/12) |
| 2026-12-07 | `2026-12-07-adequar-fim-marcador.sql` | M-01, T16: Fim como marcador (posição de Fim preenchida = etapa tem Fim); publicação recusa etapa sem saída e sem Fim. Põe o Fim nas etapas finais que não tinham posição | aplicado na base atual (09/12) |
| 2026-12-09 | `2026-12-09-adequar-ligacao-sem-destino.sql` | M-01, T16: `ENCAMINHAMENTOS.ID_PROXIMA_ETAPA` opcional (losango sem saídas no rascunho); publicação recusa ligação sem destino. Não altera dados. Aplicar depois do de 07/12 | aplicado na base atual (09/12) |
| 2026-12-10 | `2026-12-10-adequar-lados-losango.sql` | M-01, T17: `TP_LADO_ENTRADA`, `TP_LADO_SIM`, `TP_LADO_NAO` em `ENCAMINHAMENTOS` (cantos do losango; juntos, distintos, só em T). Não altera dados | aplicado na base atual (10/12) |
| 2026-12-10 | `2026-12-10-adequar-visao-e-ligacao.sql` | M-01, T17: `VL_ZOOM`, `NR_VISAO_X/Y` (visão do fluxo, gravável também na versão publicada) e `TP_LIGACAO` (O, R, C; padrão O) em `PROTOCOLO_VERSOES` | aplicado na base atual (10/12) |
| 2026-12-12 | `2026-12-12-adequar-lados-etapa-e-modelos-existentes.sql` | M-01: lados da etapa. M-17: `DS_CAMPO_PDF` e espaço sem campo no rascunho; `TP_MODELO` H/P/W; tabelas do Word; publicação recusa espaço ou marca sem campo. Não altera dados | aplicado na base atual (12/12) |
| 2026-12-12 | `2026-12-12-proteger-modelo-word.sql` | M-17, T23: modelo Word referenciado não vai para a lixeira, não é excluído nem muda de MIME ou de pasta (como o PDF). Não altera dados | aplicado na base atual (12/12) |
| 2026-12-14 | `2026-12-14-adequar-cache-integracao.sql` | T29: `Cadastro.INTEGRACAO_CACHE` (cache das consultas ao ERP no PostgreSQL; validade do ERP). Não migra o cache do MongoDB | aplicado na base atual (14/12) |
| 2026-12-15 | `2026-12-15-adequar-container-formulario.sql` | M-04: container no formulário (dois campos lado a lado). `FORMULARIO_ELEMENTOS.TP_DIVISAO` e tipo C; `FORMULARIO_VARIAVEIS.ID_ELEMENTO_PAI`, `TP_LADO`, `NR_ORDEM` passa a aceitar nulo. Não altera dados | aplicado na base atual (15/12) |
| 2026-12-23 | `2026-12-23-adequar-form1173.sql` | M-18 (FORM 1173), conferido com o DDL do CASE de 23/12: `FORMULARIO_VARIAVEIS.JS_CONDICAO`; `INSTITUICAO.TP_FORMATO_DATA`; `PROCESSO_DOCUMENTO_ANEXOS`; `PESSOAS_ASSINATURAS`, `PROTOCOLO_DOCUMENTO_ASSINATURAS`, `PROTOCOLO_ETAPA_ASSINATURAS`, `PROCESSO_ASSINATURAS`; `PDF_CAMPOS.ID_ASSINATURA`; `PROCESSO_DOCUMENTO.JS_ANEXOS_JUNTADOS` e `CD_VERIFICACAO`; `PROTOCOLOS_ETAPAS.CD_ETAPA` (preenche as etapas existentes pelo título, inclusive publicadas, e passa a NOT NULL). Regras e publicação recriadas | aplicado na base atual (25/12); `testar-form1173.sql` 57/57 na base |
| 2026-12-29 | `2026-12-29-adequar-direcionamento-devolucao.sql` | M-19, conferido com o DDL do CASE de 30/12: `PROTOCOLO_ETAPA_DESTINATARIOS.JS_CONDICAO` (direcionamento) e regra de publicação; operadores = != > >= < <= (`Processos.erro_condicao`); `PROCESSOS.TP_SITUACAO` S e `PROCESSO_SUSPENSOES`; `PROCESSO_ETAPA_RESPONSAVEIS.TP_FIM` V com motivo; `PROCESSO_ETAPA_ENCAMINHAMENTOS.TP_MOVIMENTO` E/V/R | incorporado; aplicado na base em 30/12/2026 (testes 56/56 e 57/57) |
| 2026-12-31 | `2026-12-31-prorrogacao-e-datas-suspensao.sql` | M-19, dúvidas D1/D2 do T50: `Processos.definir_limite_substituto()` mantém `PROCESSO_ETAPAS.DT_LIMITE_SUBSTITUTO` na prorrogação (os dois prazos andam o mesmo intervalo); `Processos.validar_suspensao()` grava `PROCESSO_SUSPENSOES.DT_SUSPENSAO` e `DT_DESFECHO` em milissegundos. Só funções e um comentário | incorporado; aplicado na base em 31/12/2026 |

`2026-12-14-adequar-cache-integracao.sql`, testado: duas execuções sem erro, catálogo igual ao de um banco novo; `testes/testar-cache-integracao.sql` 6/6.

`2026-12-12-proteger-modelo-word.sql`, testado: duas execuções sem erro, catálogo idêntico ao de um banco novo; `testar-modelos-existentes.sql` 23/23 e os demais testes sem falha.

`2026-12-12-adequar-lados-etapa-e-modelos-existentes.sql`, testado sobre a estrutura de 10/12: duas execuções sem erro, catálogo idêntico ao de um banco novo (inclusive as chaves estrangeiras); `testes/testar-modelos-existentes.sql` 20/20 e os demais testes sem falha.

`2026-12-10-adequar-visao-e-ligacao.sql`, testado sobre a estrutura anterior com dados: duas execuções sem erro, catálogo idêntico ao de um banco novo, versões existentes com `TP_LIGACAO = 'O'`; `testar-lados-losango.sql` 15/15 e os demais testes sem falha.

`2026-12-10-adequar-lados-losango.sql`, testado sobre a estrutura de 09/12: duas execuções sem erro, catálogo idêntico ao de um banco novo; `testes/testar-lados-losango.sql` 6/6 e os demais testes sem falha.

`2026-12-09-adequar-ligacao-sem-destino.sql`, testado sobre a estrutura com o ajuste de 07/12: duas execuções sem erro, catálogo idêntico ao de um banco novo; `testar-inicio.sql` 19/19 e os demais testes sem falha.

`2026-12-07-adequar-fim-marcador.sql`, testado numa cópia da base de 06/12 com dados: duas execuções sem erro, posições de Fim conferidas, triggers religadas; `testar-inicio.sql` 17/17 e os demais testes sem falha.

`2026-12-06-adequar-inicio.sql`, testado numa cópia da estrutura anterior com dados: duas execuções sem erro, catálogo idêntico ao de um banco novo, preenchimento da inicial conferido; `testar-inicio.sql` 15/15 ok e os demais testes sem falha.

Aplicados em 05/12: `2026-12-05-adequar-formulario-elementos.sql`, testado numa cópia da estrutura anterior: duas execuções sem erro, catálogo idêntico ao de um banco criado pelos scripts oficiais, renumeração de rascunho com ordem repetida conferida,  `testes/testar-formulario-elementos.sql` 20/20 ok e os demais testes sem falha. `2026-12-04-adequar-posicao-livre.sql`, testado numa cópia da estrutura anterior: duas execuções sem erro; o catálogo das colunas e checks novos ficou igual ao de um banco criado pelos scripts oficiais; `testes/testar-posicao-livre.sql` 15/15 ok; `testar-quem-executa.sql` 42/42 e `testar-fluxo-resultado.sql` 29/29 sem falha. `2026-12-03-etapa-inicial-regras-fixas.sql` foi testado: duas execuções sem erro; `testar-quem-executa.sql` 42/42 ok. `2026-11-24-adequar-quem-executa.sql` foi testado numa cópia da estrutura anterior: duas execuções seguidas sem erro, depois `testes/testar-quem-executa.sql` 40/40 ok e os demais testes sem falha). O ajuste `2026-11-23-adequar-organizacao-usuarios.sql` foi testado numa cópia da estrutura anterior com dados: ao fim, o catálogo ficou idêntico ao de um banco criado pelos scripts oficiais, e `testes/testar-organizacao.sql` deu 24/24 ok. Antes dele, conferido pelo `pg_dump` da base (`../exportados-banco/estrutura-atual-2026-11-23-v1.sql`): a base é idêntica a um banco criado pelos scripts oficiais, exceto por um check equivalente em `Cadastro.VARIAVEIS_INSTITUICAO`. Os ajustes de 20/11 foram testados em cópia da estrutura anterior com dados e podem ser reexecutados.

## Dados inválidos (Carlos, 05/12/2026)

Não há ambiente de produção. Quando um ajuste encontrar dados que a nova regra não aceita, o caminho é o mais simples: **converter o valor inválido para um válido no próprio ajuste** ou, se não fizer sentido, **excluir o protocolo de teste e criá-lo de novo**. O ajuste não para para pedir correção manual.

## Próximos ajustes

Enquanto não houver banco de produção, o banco de desenvolvimento é recriado a partir de `estrutura/`, e as mudanças entram direto nos scripts oficiais. Quando existir um banco com dados a preservar, cada mudança passará a ter também um script nesta pasta, idempotente, entre `BEGIN` e `COMMIT`, e esta lista ganhará uma linha.

`2026-12-15-adequar-container-formulario.sql`, testado: duas execuções sem erro, catálogo igual ao de um banco novo; `testes/testar-container-formulario.sql` 18/18; `testar-formulario-elementos.sql` continua 20/20.

`2026-12-23-adequar-form1173.sql`, testado em PostgreSQL 16: duas execuções sem erro; catálogo igual ao de um banco novo (também numa base antiga com dados, versão publicada incluída); `testes/testar-form1173.sql` 57/57; os 13 testes anteriores sem mudança.

`2026-12-29-adequar-direcionamento-devolucao.sql`, testado em PostgreSQL 16: duas execuções sem erro; catálogo igual ao de um banco novo (também numa base antiga com dados); `testes/testar-direcionamento-devolucao.sql` 56/56; `testar-form1173.sql` 57/57 (texto passou a aceitar `=`, mensagens novas); os demais testes sem mudança.

`2026-12-31-prorrogacao-e-datas-suspensao.sql`, testado em PostgreSQL 16: duas execuções sem erro; catálogo igual ao de um banco novo; `testes/testar-quem-executa.sql` 45/45 (seção 3b nova); `testar-direcionamento-devolucao.sql` 59/59 (54 a 56 novos); `testar-form1173.sql` 57/57. Os testes novos falham nas funções antigas, como esperado.
