# ArgousDocs — Modelo de dados: avaliação e plano de evolução

**Versão 1.22 · 23/12/2026**
**Base analisada:** `estrutura-inicial.sql` (Cadastro), `estrutura-docs.sql` (Docs), `estrutura-processos.sql` (Processos), `estrutura-notificacoes.sql` (Notificacoes) e os scripts de validação listados em `tabela.txt`.
Também analisado: `ajuste-instituicao-processos-2026-10-29.sql` (recebido na versão 1.1).

Documento vivo: cada nova decisão de produto atualiza a seção 5 e o registro de mudanças (seção 8). Os tickets citam os itens pelo código (ex.: **M-07**).

> **Diretriz de desenvolvimento — KISS (Carlos, 23/11/2026):** manter simples. Entre duas soluções que atendem, escolher a mais simples de entender, usar e manter. Não criar opção, tabela, configuração ou automatismo para um caso que ainda não existe; quando houver dúvida, começar pela regra única e acrescentar depois, se a necessidade aparecer.

---

## 1. Visão geral do modelo atual

| Schema | O que guarda |
|---|---|
| **Cadastro** | Pessoas, usuários, login e sessões; programas, permissões, papéis e perfis; grupos, vínculos e tags; instituição (registro único), recursos e variáveis da instituição; integrações (webhooks). |
| **Docs** | Pastas (árvore com raiz única), arquivos, versões com SHA-256, permissões, gestores de pasta, atributos de arquivo, tags de arquivo, lixeira. |
| **Processos** | Protocolos, versões (rascunho `-1` e publicadas), formulários, etapas, encaminhamentos, destinatários, gestores elegíveis, variáveis versionadas, modelos de documento (HTML com partes e CSS, PDF com campos posicionados); processos, etapas executadas, valores por etapa, responsáveis, consultas (pareceres), fórum, anexos, convidados, documentos gerados, transferência de gestão. |
| **Notificacoes** | Eventos (com chave de idempotência) e notificações por usuário (de ação ou informativas). |

**Leitura geral:** o modelo é **maduro e cuidadoso**. A integridade fica no banco (*triggers* de imutabilidade, chaves compostas contra associações cruzadas, histórico em vez de exclusão), e boa parte do que desenhamos na UX **já existe na estrutura**. A maior parte do trabalho é **acrescentar**, não refazer. A exceção é o fluxo (seção 4.1), que precisa de uma decisão de arquitetura.

---

## 2. O que já está alinhado com o desenho (pontos fortes)

| Conceito da UX | Onde já existe | Observação |
|---|---|---|
| Campo definido uma vez, versionado | `PROTOCOLO_VARIAVEIS` (identidade + `CD_VARIAVEL` + `TP_DADO`) → `PROTOCOLO_VARIAVEL_VERSOES` (`DS_NOME`, `JS_DEFINICAO`) → `PROTOCOLO_VERSAO_VARIAVEIS` | Excelente. "Nome apresentado" = `DS_NOME`; regras, formato e exemplo cabem em `JS_DEFINICAO`. |
| Tipo do campo bloqueado após publicação | `trg_variavel_identidade_publicada` | Exatamente a regra da tela 07. |
| Comportamento do campo por etapa | `FORMULARIO_VARIAVEIS.TP_ACESSO`, `SN_OBRIGATORIA`, `NR_ORDEM`, `TP_APRESENTACAO` | Preenche / Só exibe / Pode corrigir cabe em `TP_ACESSO`. |
| "Pode corrigir" com histórico | `PROCESSO_VARIAVEL_VALORES` por **etapa** + `PROCESSO_VARIAVEIS_ATUAIS` (ponteiro) | Cada correção fica registrada com etapa, usuário e data. Atende à recomendação de auditoria. |
| Versões imutáveis, um rascunho por protocolo | `NR_VERSAO = -1` + índice único + `bloquear_definicao_publicada` | Muito bem feito, inclusive para os filhos indiretos. |
| Processo roda na versão em que começou | `PROCESSOS.ID_PROTOCOLO_VERSAO` + `validar_processo_protocolo` | ✓ |
| Gestores elegíveis obrigatórios para publicar | `exigir_gestor_elegivel_publicacao` | ✓ (validação T06). |
| Partes do documento HTML | `PROTOCOLO_DOCUMENTO_HTML_PARTES.TP_PARTE` (A, H, B, X, F; vários B) | Idêntico ao desenho da tela 15. |
| CSS importado com o HTML | `PROTOCOLO_DOCUMENTO_HTML_CSS` + `INSTITUICAO.DS_DOMINIOS_CSS_IMPORTACAO` | ✓ (camada 3, "ajustes do modelo"). |
| PDF com página por campo | `PROTOCOLO_DOCUMENTO_PDF_CAMPOS.NR_PAGINA` + X/Y/L/A + `JS_APRESENTACAO` | Confirma a decisão da tela 14. |
| Hash dos arquivos | `ARQUIVO_VERSOES.CD_HASH_SHA256` | Base pronta para o manifesto e o OpenTimestamps. |
| Pedido de parecer | `PROCESSO_CONSULTAS` (+ `ID_MENSAGEM_PARECER` no fórum) | ✓ |
| Visibilidade de quem é consultado ou convidado | `PROCESSO_CONVIDADOS.JS_VISIBILIDADE` + `ID_PROCESSO_CONSULTA` | Exatamente o "O que esta pessoa poderá ver" da tela 33. |
| Conversa com eventos do sistema | `PROCESSO_FORUM.TP_REGISTRO` | ✓ |
| Avisos sem repetição | `EVENTOS.CD_CHAVE_EVENTO UNIQUE` | Idempotência pronta para os avisos de vigência. |
| Recursos da empresa | `RECURSOS_INSTITUICAO` + `INSTITUICAO.ID_PASTA` | Base para a tela 18. |
| Papéis e perfis de sistema protegidos | `validar-papeis-perfis.sql` | Bom modelo para replicar nas tags de sistema. |

---

## 3. Problemas encontrados no modelo atual (corrigir independentemente das novidades)

| Cód. | Onde | Problema | Correção sugerida |
|---|---|---|---|
| **P-01** | `USUARIO_PERFIS` | Índice único `(ID_USUARIO_SISTEMA, ID_PERFIL)` + trigger que proíbe excluir: depois de **revogar** um perfil, não é possível **atribuí-lo de novo** à mesma pessoa. | Único parcial: `WHERE DT_REVOGACAO IS NULL`. |
| **P-02** | `ARQUIVO_TAGS` | Mesma situação: a PK `(ID_ARQUIVO, CD_TAG)` + `DT_REMOCAO` impede reassociar uma tag removida. | PK própria (UUID) + único parcial `WHERE DT_REMOCAO IS NULL`. |
| **P-03** | `PESSOA_IDENTIFICACOES` | Índice único `PessoaPais (ID_PESSOA, ID_PAIS)` permite **um único documento por país**: uma pessoa não pode ter CPF **e** RG. | Remover `PessoaPais` (a PK `(pessoa, tipo)` já basta). Confirmar se foi intencional. |
| **P-04** | `PROCESSO_ETAPAS` | `DT_ASSUMIU > DT_DISPONIBILIZACAO` e `DT_FINALIZACAO > DT_ASSUMIU` são **estritos**. Uma atribuição automática no mesmo instante viola a regra. | Usar `>=`. |
| **P-05** | Vários | Mistura de `Timestamp` **sem fuso** (PROTOCOLOS, PROTOCOLO_VERSOES, FORMULARIOS, Cadastro, `PASTAS.DT_EXCLUSAO`) com `Timestamp with time zone`. Para auditoria e para o registro de emissão ("13:20:05 UTC−3"), isso é risco real. | Padronizar `timestamptz` (migração com `AT TIME ZONE` usando `INSTITUICAO.CD_FUSO_HORARIO`). |
| **P-06** | `PESSOAS` × `USUARIOS_SISTEMA` | Nome, e-mail e nascimento **duplicados** nas duas tabelas, com risco de divergência. `DT_NASCIMENTO` como `Timestamp`. | Fonte única em `PESSOAS`; em `USUARIOS_SISTEMA`, só o e-mail de login. Nascimento como `Date`. Pela LGPD (minimização), avaliar se o nascimento é necessário. |
| **P-07** | `PASTA_PERMISSOES` | `TP_ACAO` e `TP_DESTINATARIO` sem `CHECK`; nenhuma regra garante coerência (tipo `U` ⇒ usuário preenchido, etc.). | `CHECK` de domínio + `CHECK` de coerência, como em `ARQUIVO_PERMISSOES`. |
| **P-08** | `ARQUIVO_PERMISSOES` | `ID_GRUPO` e `CD_TAG` **sem chave estrangeira** (`PASTA_PERMISSOES` tem). | Acrescentar as FKs. |
| **P-09** | Permissões × destinatários | Duas modelagens para o mesmo conceito: permissões usam **um** `CD_TAG` (sem dizer se é tag de pessoa, grupo ou vínculo); destinatários usam **três** colunas. | Unificar na "regra de pessoas" (M-05). |
| **P-10** | Tags | Dois catálogos: `Cadastro.TAGS` (30 caracteres, organização) e `Docs.TAGS_ARQUIVO` (60, arquivos). | Manter separados, mas renomear para deixar claro (`TAGS_ORGANIZACAO` × `TAGS_ARQUIVO`). Na interface, chamar as de arquivo de **"marcadores"**. |
| **P-11** | Vínculos | Inativar um vínculo, grupo ou usuário **não inativa** as tags do vínculo; as consultas de rota precisam filtrar todos os níveis. | *Trigger* de cascata lógica ou *view* `vw_vinculos_vigentes` usada por toda resolução de rota. |
| **P-12** | Domínios | Vários `TP_*` sem `CHECK`: `ARQUIVOS.TP_CLASSIFICACAO`, `ARQUIVO_VERSOES.TP_ORIGEM`, `FORMULARIO_VARIAVEIS.TP_ACESSO`, `PROCESSOS.TP_SITUACAO`, `PROCESSO_ETAPAS.TP_SITUACAO`, `PROCESSO_FORUM.TP_REGISTRO`, `PROCESSO_CONSULTAS.TP_SITUACAO`, `PROCESSO_DOCUMENTO.TP_SITUACAO` e outros. | Documentar os códigos (`COMMENT ON COLUMN`) e criar os `CHECK`. |
| **P-13** | `PASTAS`, `PASTA_GESTORES` | Nenhum impedimento a duas subpastas ativas com o mesmo nome nem a gestor duplicado ativo. | Únicos parciais, como em `ARQUIVOS`. |
| **P-14** | Nomes | "Atributo" significa duas coisas: `Docs.ATRIBUTOS` (metadados de arquivo, UUID) e `Cadastro.VARIAVEIS_INSTITUICAO.ID_ATRIBUTO` (variáveis da instituição, serial), referenciada como `PDF_CAMPOS.ID_ATRIBUTO`. | Renomear a coluna para `ID_VARIAVEL_INSTITUICAO` numa janela de migração. |
| **P-15** | `PROCESSO_FORUM` | Nada impede `UPDATE`/`DELETE` de mensagens, e a conversa é trilha de auditoria. | *Trigger* de imutabilidade + tabela `PROCESSO_FORUM_EDICOES` para as edições. |
| **P-16** | Papel do banco | O usuário da aplicação se chama `carlos`. | Papel técnico (`argous_app`), sem nome de pessoa. |
| **P-17** | Cabeçalho | "Database PostgreSQL 7" (gerado pela ferramenta). O código usa `EXECUTE FUNCTION` (PG ≥ 11). | Corrigir o comentário para a versão real. |
| **P-18** | `ajuste-instituicao-processos-2026-10-29.sql` | O script acrescenta `SN_PERMITIR_DESTINATARIOS_UNICOS` e uma *constraint* de lixeira que **já existem** no `estrutura-inicial.sql` atual. Numa instalação nova, ele **falha** (coluna duplicada) e, se rodar, cria um `CHECK` repetido. | Torná-lo idempotente (`ADD COLUMN IF NOT EXISTS`; criar a *constraint* só se não existir) ou marcá-lo como "somente para bases anteriores a 29/10/2026" e retirá-lo da sequência de instalação nova. |

---

## 4. Decisões de arquitetura necessárias

### 4.1 Como o fluxo é guardado — DECIDIDO (v1.2)

**Decisão:** o fluxo continua guardado em **etapas + cadeias de `ENCAMINHAMENTOS`**. Não haverá tabela de conexões nem blocos de tipo Decisão, Paralelo, Gerar documento, Notificar ou Fim. A única novidade estrutural é o **concentrador** (`TP_BLOCO = 'J'`, ver M-01).

**Como a cadeia funciona (regra do motor):**
- Cada etapa aponta para o **primeiro** encaminhamento da sua cadeia (`PROTOCOLOS_ETAPAS.ID_ENCAMINHAMENTO`). Os demais seguem por `ID_PROXIMO_ENCAMINHAMENTO`.
- **`TP_ENCAMINHAMENTO = 'E'` (direto):** dispara para `ID_PROXIMA_ETAPA` e **continua** a cadeia.
- **`TP_ENCAMINHAMENTO = 'T'` (teste):** executa `TX_TESTE`, uma função JavaScript que devolve verdadeiro ou falso. Verdadeiro → dispara para `ID_PROXIMA_ETAPA` e **para** a cadeia. Falso → segue para `ID_PROXIMO_ENCAMINHAMENTO`.
- **`TP_ENCAMINHAMENTO = 'C'` (condicional, decidido em 20/11/2026):** executa `TX_TESTE`. Verdadeiro → dispara para `ID_PROXIMA_ETAPA` e **continua** a cadeia. Falso → continua sem disparar.
- `TX_TESTE` é obrigatório em `T` e `C` e proibido em `E`.
- `ID_PROXIMA_ETAPA` aponta tanto para uma etapa (`'E'`) quanto para um concentrador (`'J'`).

**Tipos de cadeia permitidos na v1 (sem mistura):**

| Tipo | Forma da cadeia | Como aparece no editor |
|---|---|---|
| Direta | um único `E` | uma seta |
| Paralela | dois ou mais `E`, só `E` | bloco visual "Em paralelo" |
| Paralela condicional | dois ou mais encaminhamentos, só `E` e `C`, com **pelo menos um `E`** (garante que algum ramo sempre dispara) | bloco "Em paralelo" com condição nos ramos |
| Decisão | um ou mais `T`, terminando obrigatoriamente em um `E` ("caso contrário") | bloco visual "Decisão" |

- **Decisão sem "caso contrário" é proibida.** Garante que o processo nunca fica parado sem destino.
- **`T` não se mistura com `E`/`C` na mesma cadeia** na v1. Ramos que não disparam não ficam ativos, e o concentrador dinâmico não os espera.
- **O fim é implícito:** a etapa sem encaminhamento (`ID_ENCAMINHAMENTO IS NULL`) é uma etapa final. O editor desenha o ícone de fim ao lado dela.
- **Liberdade de modelagem:** um fluxo pode se dividir e não se juntar, ter vários concentradores e vários finais. Quem garante que não há beco sem saída é o modelador. O sistema ajuda com **avisos na publicação** e com a **simulação**.
- Os blocos "Decisão", "Em paralelo" e o ícone de fim são **apenas representação visual** da cadeia. O banco não os guarda como nós.
- Geração de documento e notificação são **atividades da etapa** (documento: M-02; notificação: função disponível nos scripts).

> Histórico: a v1.1 recomendava generalizar a etapa em "bloco" com uma tabela de conexões (opção A). Descartada na v1.2: a cadeia de encaminhamentos já resolve direta, paralela e decisão, e a mudança seria muito maior.

### 4.2 Uma instituição por banco

`INSTITUICAO` tem registro único (`ID_INSTITUICAO = 1`). Ou seja, **cada cliente tem um banco (ou schema) próprio**. Isso é bom para isolamento e LGPD, mas tem consequências para o SaaS: atualização de N bancos, catálogo da loja de modelos e estilos da coleção (que precisam viver **fora** do banco do cliente), e métricas consolidadas.

> **Pergunta:** o "multiempresa" é um banco por cliente? Se sim, os itens globais (estilos da coleção, loja, tags de sistema) devem vir de um **catálogo central** sincronizado.

---

## 5. Mudanças propostas, por tema

Os nomes seguem a convenção do projeto (`ID_`, `DS_`, `CD_`, `TP_`, `SN_`, `DT_`, `NR_`, `VL_`, `JS_`, `TX_`). As referências a tickets (T02…T18) nesta seção são do primeiro conjunto, **descartado na v1.2**; serão refeitas quando a discussão da modelagem terminar. Só o T01 (navegação e vocabulário) foi implementado. O DDL é um esboço, a ser refinado na migração.

### M-01 · Concentrador, prazo da etapa e resultado do processo — DECIDIDO (v1.2), exceto onde indicado

**a) Tipo do nó: etapa ou concentrador**

```sql
ALTER TABLE Processos.PROTOCOLOS_ETAPAS
  ADD COLUMN TP_BLOCO Char(1) NOT NULL DEFAULT 'E'
    CHECK (TP_BLOCO IN ('E','J')),          -- E etapa · J concentrador (junção)
  ALTER COLUMN ID_FORMULARIO DROP NOT NULL,
  ADD CONSTRAINT ck_etapa_formulario
    CHECK ((TP_BLOCO = 'E') = (ID_FORMULARIO IS NOT NULL)),
  ADD CONSTRAINT ck_concentrador_sem_documento
    CHECK (TP_BLOCO = 'E' OR JS_GERACAO_DOCUMENTOS IS NULL);
```

Regras do concentrador (`'J'`):
- Não tem formulário, não gera documento e **não tem ação humana** (sem destinatários, sem prazo).
- Pode ter `TX_SCRIPT_INICIALIZACAO` e `TX_SCRIPT_FINALIZACAO`.
- **Liberação dinâmica (decidido em 20/11/2026):** o concentrador libera o fluxo pelo seu próprio encaminhamento quando **nenhuma etapa ativa do processo ainda consegue alcançá-lo** pelo desenho da versão publicada. Não espera entradas que não podem mais chegar (ramo desviado por uma decisão, ramo encerrado em outro fim). Não exige tabela nova: as chegadas já ficam em `PROCESSO_ETAPA_ENCAMINHAMENTOS`, e a alcançabilidade é calculada sobre `ENCAMINHAMENTOS` da versão.
- **Aviso ao gestor:** quando o concentrador libera sem a chegada de algum ramo que aponta para ele, o sistema notifica o gestor do processo ("o ramo X terminou sem passar por J; o processo segue"). Nada fica parado; o gestor pode cancelar o processo a qualquer momento. Se os ramos terminarem com resultados diferentes, vale a regra dos finais conflitantes (finalização obrigatória pelo gestor).
- Se um desvio deve encerrar o processo inteiro, isso deve ser **desenhado** no fluxo pelo modelador.
- Não pode ser a etapa inicial nem uma etapa final.

Ajustes na trigger de publicação:
- "Exatamente uma inicial" passa a contar só `TP_BLOCO = 'E'`, e o concentrador nunca pode ficar sem entrada.
- "Ao menos uma regra de destinatário por etapa" passa a valer só para `TP_BLOCO = 'E'`.
- Cadeias validadas pelos três tipos permitidos (seção 4.1), incluindo o "caso contrário" obrigatório na decisão.
- Avisos (não bloqueiam): ramos paralelos que terminam sem passar por um concentrador; concentrador alcançável por um único caminho.

**a2) Decisão sem nome e rótulo do ramo — DECIDIDO (Carlos, 24/11/2026).** A decisão não é um registro: é a cadeia ordenada de saídas de uma etapa (`ENCAMINHAMENTOS` T/C/E), por isso **não tem nome**. Cada ramo pode ter um **rótulo curto**, que pertence a um único encaminhamento:

```sql
-- ENCAMINHAMENTOS
DS_ROTULO Varchar(40) NULL  CHECK (DS_ROTULO IS NULL OR BTRIM(DS_ROTULO) <> '')
  -- ex.: "Sim", "Não", "Acima de R$ 10 mil", "caso contrário"; sem rótulo, a tela mostra a condição encurtada
```
No fluxo (revisto em 04/12/2026, ver a3): **cada teste `T` da cadeia é um losango**, sem título, com uma entrada e duas saídas, **Sim** e **Não**. O Sim leva à etapa do teste. O Não leva ao losango do teste seguinte; no último losango, leva ao destino do "caso contrário" (o `E` que fecha a cadeia). Mais condições = losangos encadeados; a regra de execução da cadeia não muda. Rótulos: o Sim usa o `DS_ROTULO` do seu `T`; o Não do último losango usa o `DS_ROTULO` do `E`; o Não que leva a outro losango não tem rótulo. Padrões "Sim" e "Não", editáveis. Clicar no losango mostra no painel a sua condição e os rótulos. Saídas só `E` (ou `E` e `C`) aparecem como um símbolo "Em paralelo" até o concentrador. "Decisão" e "Em paralelo" na coluna de blocos são atalhos que criam o padrão de saídas.

**a3) Posição e tamanho no fluxo — DECIDIDO (Carlos, 24/11/2026; revisto em 04/12/2026).** **Nada se move sozinho:** cada elemento fica onde o modelador o deixou. A posição só muda quando ele arrasta o elemento ou usa o botão "Organizar", que reposiciona todo o fluxo uma vez; depois ele volta a mover livremente. Os elementos do fluxo são: **Etapa** (e concentrador), **Decisão** (losango), **Em paralelo** e **Fim**. Losango e Fim não são registros próprios, mas têm posição própria; mover uma etapa não move nenhum deles. **Em paralelo** é a moldura tracejada que envolve os ramos: é calculada a partir das etapas que contém e não tem posição própria. O antigo cartão "Conclusão" ("Gestor confirma", quando `SN_GESTOR_FINALIZA`) deixa de ser um elemento: o Fim passa a mostrar "Gestor confirma" quando for o caso. (A versão anterior dizia que losango, Conclusão e Fim acompanhavam a etapa, o que causava movimentos automáticos indesejados.)

```sql
-- PROTOCOLO_VERSOES: tamanho de todos os losangos do fluxo (nulo = padrão do editor, 72)
VL_TAMANHO_DECISAO Integer NULL  CHECK (VL_TAMANHO_DECISAO IS NULL OR VL_TAMANHO_DECISAO >= 48)

-- PROTOCOLOS_ETAPAS: tamanho da etapa (nulo = padrão do editor); o concentrador tem tamanho fixo
VL_LARGURA Integer NULL  CHECK (VL_LARGURA IS NULL OR VL_LARGURA >= 120)
VL_ALTURA  Integer NULL  CHECK (VL_ALTURA IS NULL OR VL_ALTURA >= 48)
  CHECK ((VL_LARGURA IS NULL) = (VL_ALTURA IS NULL))
-- PROTOCOLOS_ETAPAS: posição do Fim (só em etapa final)
NR_POSICAO_FIM_X Integer NULL
NR_POSICAO_FIM_Y Integer NULL
  CHECK ((NR_POSICAO_FIM_X IS NULL) = (NR_POSICAO_FIM_Y IS NULL))

-- ENCAMINHAMENTOS: posição do losango (só testes T)
NR_POSICAO_X Integer NULL
NR_POSICAO_Y Integer NULL
  CHECK ((NR_POSICAO_X IS NULL) = (NR_POSICAO_Y IS NULL))
  CHECK (TP_ENCAMINHAMENTO = 'T' OR NR_POSICAO_X IS NULL)
```

- **Tamanho:** o modelador redimensiona cada etapa. O losango tem um tamanho único por fluxo: redimensionar qualquer losango muda todos. O Fim tem tamanho fixo; a moldura Em paralelo segue as etapas que contém.
- **Posição nula** (fluxo antigo, elemento recém-criado): o editor sugere uma posição uma vez e grava; a partir daí vale a regra acima.
- **"Organizar"** respeita o tamanho de cada etapa.
- Situação: nos scripts oficiais e em `ajustes/2026-12-04-adequar-posicao-livre.sql` (pendente de aplicação), conferido com o DDL do CASE de 04/12; testes em `testes/testar-posicao-livre.sql`.

**b) Prazo da etapa — DECIDIDO (20/11/2026).** Unidades: `U` dias úteis (segunda a sexta, por enquanto sem feriados), `C` dias corridos, `H` horas. `U` e `C` vencem no fim do dia (23:59:59) no fuso da instituição; `H` é exato. O banco grava `PROCESSO_ETAPAS.DT_LIMITE` ao disponibilizar a etapa, para mudanças no protocolo não alterarem processos em andamento. Feriados ficam para um cadastro próprio. `SN_AVISAR_GESTOR_VENCIDA` não entrou (avisos serão tratados com as notificações).

```sql
-- PROTOCOLOS_ETAPAS: NR_PRAZO Smallint (> 0), TP_UNIDADE_PRAZO Char(1) ('U','C','H'), ck_etapa_prazo
-- PROCESSO_ETAPAS:   DT_LIMITE timestamptz, calculado por Processos.definir_limite_etapa()
```

**c) Resultado do processo**

Domínio universal, igual em todos os protocolos:

| `TP_RESULTADO` | Significado |
|---|---|
| `P` | Positivo: atingiu o objetivo (aprovado, concluído, contratado) |
| `N` | Negativo: terminou sem atingir o objetivo (reprovado, indeferido) |
| `C` | Cancelado: interrompido antes do fim |

```sql
-- Resultado padrão de cada etapa final (definido pelo modelador)
ALTER TABLE Processos.PROTOCOLOS_ETAPAS
  ADD COLUMN TP_RESULTADO_PADRAO Char(1) NULL CHECK (TP_RESULTADO_PADRAO IN ('P','N')),
  ADD CONSTRAINT ck_resultado_padrao_so_final
    CHECK (TP_RESULTADO_PADRAO IS NULL OR (TP_BLOCO = 'E' AND ID_ENCAMINHAMENTO IS NULL));

-- Resultado gravado no processo
ALTER TABLE Processos.PROCESSOS
  ADD COLUMN TP_RESULTADO Char(1) NULL CHECK (TP_RESULTADO IN ('P','N','C')),
  ADD COLUMN DS_RESULTADO Text NULL,
  ADD CONSTRAINT ck_processo_resultado
    CHECK ((DT_ENCERRAMENTO IS NULL) = (TP_RESULTADO IS NULL)),
  ADD CONSTRAINT ck_processo_resultado_motivo
    CHECK (TP_RESULTADO NOT IN ('N','C') OR NULLIF(btrim(DS_RESULTADO), '') IS NOT NULL);
```

Quem preenche:
- **Protocolo com `SN_GESTOR_FINALIZA = true`:** ao chegar ao fim, o processo aguarda o gestor. Ele escolhe P ou N e escreve `DS_RESULTADO` (obrigatório se N).
- **Protocolo sem finalização pelo gestor:** vale o `TP_RESULTADO_PADRAO` da etapa final alcançada. O script de finalização pode sobrescrever. Na publicação, toda etapa final deve ter resultado padrão. Uma decisão pode levar a dois finais, um P e outro N.
- **Cancelamento:** feito pelo gestor a qualquer momento; resultado `C`, com `DS_RESULTADO` obrigatório.
- **Motivo do negativo automático (decisão do Carlos, 20/11/2026):** quando o processo encerra sozinho numa etapa final com resultado padrão `N`, `DS_RESULTADO` recebe o texto fixo do sistema: "Resultado negativo definido pelo Protocolo para esta etapa final."
- **Dois ou mais finais alcançados com resultados diferentes** (só possível com ramos paralelos que não se juntam): o processo passa obrigatoriamente pela finalização do gestor, mesmo que o protocolo não a exija. Caso raro na prática; costuma indicar concentrador esquecido, por isso também gera aviso na publicação.
- O processo só encerra quando **nenhum ramo estiver ativo**.

> Verificar: qual valor de `PROCESSOS.TP_SITUACAO` representa "aguardando finalização do gestor"? O domínio de `TP_SITUACAO` não tem `CHECK` (ver P-12).

### M-02 · Geração de documento: atividade da etapa — formato PROPOSTO (a discutir); sem bloco no fluxo DECIDIDO

**Confirmado pelo Carlos (24/11/2026):** o fluxo **não tem** blocos "Gerar documento" nem "Notificar". Gerar documento é atividade da etapa; enviar notificação será uma função JavaScript disponível nos scripts da etapa (a oferecer no futuro). As telas do canvas que ainda mostram esses blocos (01, 08, 09, 22) serão corrigidas.

A geração continua sendo **uma atividade da etapa** (não é bloco do fluxo). O ponto em aberto é só o formato: hoje é um JSON (`JS_GERACAO_DOCUMENTOS`), sem integridade com o modelo de documento. Proposta: trocar por uma tabela filha, uma linha por documento gerado na etapa.

```sql
CREATE TABLE Processos.PROTOCOLO_ETAPA_DOCUMENTOS (
  ID_PROTOCOLO_ETAPA_DOCUMENTO UUID PRIMARY KEY,
  ID_PROTOCOLO_ETAPA UUID NOT NULL,                    -- só TP_BLOCO = 'E'
  ID_PROTOCOLO_DOCUMENTO UUID NOT NULL,                -- com FK: o JSON atual não tem integridade
  NR_ORDEM Smallint NOT NULL,
  TP_FINALIDADE Char(1) NOT NULL CHECK (TP_FINALIDADE IN ('I','F')),   -- intermediário | final
  SN_MOSTRAR_PROXIMA_ETAPA Boolean NOT NULL DEFAULT false,
  SN_ENVIAR_SOLICITANTE Boolean NOT NULL DEFAULT false,
  TX_PADRAO_NOME_ARQUIVO Varchar(255) NOT NULL,        -- "Resumo_{{numeroProcesso}}_{{dsNomeCandidato}}.pdf"
  JS_VIGENCIA JSONB NULL                               -- M-12: vigência do documento emitido
);
```

### M-03 · Número do processo — DECIDIDO (20/11/2026)

- Formato: `PREFIXO-AAAA-NNNNNN` na sequência anual (padrão) e `PREFIXO-NNNNNN` na contínua. O modelador escolhe por protocolo (`PROTOCOLOS.TP_SEQUENCIA` A/C); a troca vale a partir do próximo processo e os formatos não colidem.
- `PROTOCOLOS.CD_PREFIXO`: 2 a 6 letras maiúsculas ou dígitos, único entre todos os protocolos (ativos ou não), obrigatório para publicar.
- Sequência por protocolo (`PROTOCOLO_SEQUENCIAS`, `NR_ANO = 0` na contínua), incremento atômico.
- `PROCESSOS.CD_NUMERO` gerado pelo banco no início do processo; imutável; nunca reutilizado, nem em cancelamento.
- Fora por enquanto: `ID_GRUPO_ORIGEM` (depende da discussão de organização, M-06).

### M-04 · Formulário: itens visuais, acesso e condição — DECIDIDO (Carlos, 05/12/2026)

Diretriz: poucos elementos de organização, inseridos por um botão e reordenados na lista; nada de editor gráfico.

```sql
CREATE TABLE Processos.FORMULARIO_ELEMENTOS (           -- itens visuais do formulário da etapa
  ID_ELEMENTO UUID PRIMARY KEY, ID_FORMULARIO UUID NOT NULL REFERENCES Processos.FORMULARIOS,
  TP_ELEMENTO Char(1) NOT NULL CHECK (TP_ELEMENTO IN ('S','T','D','C')),   -- S painel · T texto · D divisor · C container
  NR_ORDEM Smallint NOT NULL CHECK (NR_ORDEM > 0),
  DS_TITULO Varchar(120) NULL,                          -- só em S
  TX_CONTEUDO Text NULL,                                -- só em T (texto simples, sem formatação)
  TP_DIVISAO Char(1) NULL);                             -- só em C: 1 = 1/3+2/3 · 2 = 1/2+1/2 · 3 = 2/3+1/3
-- FORMULARIO_VARIAVEIS: TP_ACESSO IN ('E','L');
--   campo solto: NR_ORDEM > 0, ID_ELEMENTO_PAI e TP_LADO nulos;
--   campo no container: ID_ELEMENTO_PAI (container C do mesmo formulário), TP_LADO E/D, NR_ORDEM nulo; um campo por lado.
```
- **Itens visuais:** título de seção, texto de orientação e divisor. A **imagem** fica para quando houver a Biblioteca › Imagens (tela 13), pois depende dos recursos do protocolo.
- **Container (Carlos, 15/12/2026):** uma linha com dois campos lado a lado, em três divisões (1/3+2/3, 1/2+1/2, 2/3+1/3). Ex.: Matrícula/Nome, CPF/RG, Logradouro/Nº. O container ocupa uma posição na ordem; os campos dentro dele não têm ordem própria, só o lado. Uma metade pode ficar vazia. A divisão só aparece no modo de edição; no preenchimento e no celular é trabalho do front (no celular, as metades empilham). Container com campos não pode ser excluído nem mudar de tipo: a tela tira os campos antes.
- **Ordem compartilhada:** campos e itens visuais dividem uma só sequência de `NR_ORDEM` por formulário, sem repetição. Garantida por trigger conferida ao fim da transação (`validar_ordem_formulario`), para a aplicação poder reordenar linha a linha; por isso não há índice único na ordem.
- **Acesso do campo na etapa:** só `E` (preenche; se o campo já tinha valor de etapa anterior, a tela indica que pode ser corrigido) e `L` (só exibe). "Pode corrigir" não é código próprio.
- **Condição de exibição ("Mostrar somente se…"):** continua no script "ao mudar" do campo no formulário (`TX_SCRIPT_ON_CHANGE`, decidido em 23/11). Montador visual só com o motor de scripts, como na decisão. `JS_CONDICAO_EXIBICAO` e `ID_SECAO` da proposta antiga não entram.
- **Scripts do campo** (ao entrar, ao mudar, ao sair) são **por formulário** (`FORMULARIO_VARIAVEIS`), não da definição do campo.
- **Origem do valor** (calculado, do usuário, integração): fora do editor por ora; todo campo é preenchido em formulário. A integração será priorizada (Carlos, 05/12/2026), em item próprio.
- Itens visuais de versões publicadas são imutáveis (mesma trava das demais definições). A cópia para uma nova versão é da aplicação.
- Situação: nos scripts oficiais e em `ajustes/2026-12-05-adequar-formulario-elementos.sql` (pendente de aplicação); testes em `testes/testar-formulario-elementos.sql`.

### M-05 · Regra de pessoas: "quem executa" — T03, T04 e visão de equipe

**DECIDIDO (24/11/2026).** Acrescenta a `PROTOCOLO_ETAPA_DESTINATARIOS` a **referência** (a quem a regra se aplica) e o **papel** (responsável ou substituto). As colunas atuais (`ID_USUARIO_SISTEMA`, `ID_GRUPO`, `CD_TAG_GRUPO`, `CD_TAG_USUARIO`, `CD_TAG_VINCULO`) continuam e passam a ser lidas junto com a referência. `PROTOCOLO_GESTORES_ELEGIVEIS` fica como está.

```sql
-- PROTOCOLO_ETAPA_DESTINATARIOS
TP_REFERENCIA Char(1) NOT NULL DEFAULT 'F'
  CHECK (TP_REFERENCIA IN ('F','O','I','E')),
  -- F fixo: como hoje (pessoa, grupo e/ou tags)
  -- O grupo de origem do processo (PROCESSOS.ID_GRUPO_ORIGEM); sem tag = todas as pessoas do grupo, ou filtrado por tag de pessoa/vínculo (ex.: CD_TAG_VINCULO 'gestor')
  -- I quem iniciou o processo
  -- E quem executou a etapa ID_ETAPA_REFERENCIA (última passagem concluída)
ID_ETAPA_REFERENCIA UUID NULL,   -- FK PROTOCOLOS_ETAPAS; só para 'E', etapa da mesma versão
TP_PAPEL Char(1) NOT NULL DEFAULT 'R'
  CHECK (TP_PAPEL IN ('R','S'))  -- R responsável · S substituto (escada por tempo)

-- PROCESSO_ETAPAS
DT_LIMITE_SUBSTITUTO Timestamp with time zone NULL  -- GERADO_NO_BANCO: DT_LIMITE + o mesmo prazo
```
- **Combinações válidas (regra no banco):** `F` exige ao menos uma das colunas atuais; `O` aceita só tag de pessoa ou de vínculo, opcional (sem tag = todas as pessoas do grupo de origem), e não aceita `ID_USUARIO_SISTEMA`, `ID_GRUPO` nem `CD_TAG_GRUPO`; `I` não aceita nenhuma outra coluna; `E` exige `ID_ETAPA_REFERENCIA` (da mesma versão do protocolo) e não aceita as outras. `ID_ETAPA_REFERENCIA` só com `E`.
- **Publicação:** cada etapa precisa de ao menos uma regra de **responsável** (substituto não basta). A política `SN_PERMITIR_DESTINATARIOS_UNICOS = false` aceita como não nominais as regras `O`, `I` e `E` (não apontam uma pessoa fixa). `DT_LIMITE_SUBSTITUTO` é nulo quando a etapa não tem prazo ou não tem regra de substituto.
- **Escrito nos scripts oficiais (24/11/2026)** a partir do DDL do CASE: `estrutura-processos.sql`, `regras/validar-processos.sql` (`validar_referencia_destinatario`, `definir_limite_substituto`, `registrar_acao_gestor`), `ajustes/2026-11-24-adequar-quem-executa.sql`, `testes/testar-quem-executa.sql` (40 casos).
- **Etapa inicial (03/12/2026):** define quem pode abrir o processo; aceita só regras fixas (`F`) de responsável (`R`). "Grupo de quem iniciou", "quem iniciou", "quem executou" e substitutos não fazem sentido antes de o processo existir. Verificado na publicação.
- **Processo sem grupo de origem** (quem iniciou não tem lotação): a regra `O` não encontra ninguém e segue a política de etapa sem ninguém (abaixo). Etapa de referência ainda não executada (`E`): idem.
- **Uma pessoa por vez, sempre fila:** quando a regra encontra várias pessoas, todas veem a etapa em "Para assumir" e **a primeira que assume vira a responsável**. Não há "todos concluem" nem "basta um": a política `TP_MULTIPLOS` sai (KISS). Trabalho que precisa de várias pessoas é modelado em etapas.
- **Devolver à fila — DECIDIDO:** o próprio responsável pode devolver a etapa (ex.: começou o orçamento e o turno acabou). O que ele preencheu fica salvo, a etapa volta para "Para assumir" das mesmas pessoas e quem assumir continua de onde parou. Registro: `PROCESSO_ETAPA_RESPONSAVEIS.TP_FIM = 'D'`.
- **`PROCESSO_ETAPA_RESPONSAVEIS.TP_FIM`** passa a ter domínio: `C` concluiu · `D` devolveu à fila · `A` outra pessoa assumiu (substituto ou gestor) · `T` o gestor transferiu.
- **Ações do gestor do processo — DECIDIDO (24/11/2026):** por ser o último recurso, o gestor **não fica preso às regras da etapa**. A qualquer momento ele pode:
  1. **devolver à fila** (as pessoas das regras da etapa);
  2. **transferir para uma pessoa** qualquer (ela passa a ser a responsável);
  3. **transferir para um grupo** qualquer (a etapa vai para "Para assumir" das pessoas vinculadas ao grupo, no lugar das regras da etapa);
  4. **assumir ele mesmo**.
  Motivo obrigatório. Cada ação fica numa tabela própria, que também diz para onde a etapa foi:

```sql
-- Nova: PROCESSO_ETAPA_ACOES_GESTOR
ID_ACAO_GESTOR UUID NOT NULL,           -- PK
ID_PROCESSO_ETAPA UUID NOT NULL,        -- FK PROCESSO_ETAPAS
ID_USUARIO_GESTOR UUID NOT NULL,        -- FK USUARIOS_SISTEMA; precisa ser o gestor do processo
TP_ACAO Char(1) NOT NULL CHECK (TP_ACAO IN ('D','P','G','A')),
  -- D devolveu à fila · P transferiu para pessoa · G transferiu para grupo · A assumiu
ID_USUARIO_DESTINO UUID NULL,           -- FK USUARIOS_SISTEMA; só para 'P'
ID_GRUPO Integer NULL,                  -- FK GRUPOS; só para 'G' (nome do DDL do CASE)
DS_MOTIVO Text NOT NULL,
DT_INCLUSAO Timestamp with time zone NOT NULL   -- GERADO_NO_BANCO
```
  - Quem pode assumir a etapa agora sai da **última ação** do gestor: `G` → pessoas do grupo; `D` → regras da etapa; `P` e `A` → a pessoa já é a responsável.
  - Grupo ou pessoa de destino precisa estar ativo. Ação do gestor fecha a linha do responsável atual (`TP_FIM 'T'`, ou `'A'` quando ele assume).
- **Gestores elegíveis com "grupo de origem":** fora, por ora. Como o gestor do processo pode mandar a etapa para qualquer pessoa ou grupo, a lista fixa de gestores resolve o começo. Se fizer falta, as mesmas colunas `TP_REFERENCIA` entram em `PROTOCOLO_GESTORES_ELEGIVEIS`.

- **Política da instituição já existente:** `INSTITUICAO.SN_PERMITIR_DESTINATARIOS_UNICOS = false` obriga cada etapa a ter ao menos uma regra **não nominal** (grupo ou tag). Manter a política e refleti-la na UX: ao escolher uma pessoa específica em "Quem executa", o painel avisa e a validação da publicação (T06) aponta a pendência.
- **Fotografia da resolução:** `PROCESSO_ETAPA_CANDIDATOS (ID_PROCESSO_ETAPA, ID_USUARIO_SISTEMA, DT_RESOLUCAO, CD_REGRA)`. Grava quem era elegível no momento em que a etapa ficou disponível. Mudanças futuras nos vínculos não reescrevem a história.

- **Escada por tempo: responsável → substituto → gestor — DECIDIDO (23/11/2026).** Substitui o cadastro de ausências (M-07, descartado): o sistema não depende de alguém avisar que vai faltar, e cobre também quem está presente mas não faz.
  1. O modelador pode definir, em cada etapa, **substitutos** além dos responsáveis, com as mesmas formas de regra (pessoa, grupo ou tag). As regras de destinatário ganham um **papel**: responsável ou substituto. A tag de sistema `substituto` permite dizer "o substituto do grupo X" sem nomear ninguém.
  2. **Quando o prazo da etapa vence, o substituto é acionado e recebe o mesmo prazo de novo**, contado a partir do vencimento. Se também vencer, a etapa sobe para o **gestor do processo**. Ex.: 2 dias úteis → substituto no fim do 2º dia útil, gestor no fim do 4º. Não há coluna de prazo nova no protocolo.
  3. Sem prazo na etapa: sem escalada automática. Sem substituto definido: no vencimento a etapa vai direto para o gestor.
  4. **Acionar acrescenta, não move:** o substituto (ou o gestor) passa a ver a etapa em "Para assumir"; o responsável continua podendo concluí-la. Quem assumir fica com a etapa, e o anterior é avisado.
  5. O **gestor pode agir a qualquer momento**, sem esperar a escada: **devolver à fila**, **transferir** para outro elegível ou **assumir ele mesmo**, mesmo sem ser elegível. Motivo obrigatório; tudo no histórico do processo.
  6. **Notificações** em cada degrau: substituto acionado, etapa chegou ao gestor, tarefa assumida por outro.
  - Escolha do modelador: **vários responsáveis** (todos veem desde o início, sem atraso) servem a trabalho que qualquer um faz; **responsável + substituto** serve a etapa com dono. O painel da etapa mostra o custo ("com substituto, o gestor é acionado em até 2× o prazo") e avisa quando só uma pessoa é nomeada.
  - Impacto: `PROCESSO_ETAPAS.DT_LIMITE_SUBSTITUTO` (calculado pelo banco com `calcular_limite` a partir de `DT_LIMITE`, mesmo prazo; nulo sem prazo). O degrau atual **não é gravado**: sai da comparação de agora com `DT_LIMITE` e `DT_LIMITE_SUBSTITUTO` (sem substituto na etapa, o gestor entra em `DT_LIMITE`). Na aplicação, uma **rotina agendada** que verifica vencimentos e envia as notificações (peça nova).
  - **Autoaprovação — DECIDIDO (24/11/2026):** o sistema não fiscaliza o gestor nem o modelador. Se a regra (ou a transferência do gestor) cai em quem iniciou o processo, essa pessoa executa a etapa normalmente. Quem quiser outra coisa modela outra regra. A política `TP_AUTOAPROVACAO` sai; o histórico mostra quem executou cada etapa.
- **Etapa sem ninguém para executar — DECIDIDO (23/11/2026).** Quando a resolução das regras de uma etapa não encontra nenhum usuário (grupo desfalcado, sem gestor, sem lotados etc.):
  1. a etapa vai **direto para o gestor do processo**, que fica com ela em "Para fazer";
  2. o sistema gera **alerta para o gestor do processo e para os administradores do sistema**, dizendo qual etapa, qual regra e qual grupo ficou sem ninguém.
  - Regra única da instituição: substitui a política por etapa `TP_SEM_DESTINATARIO` proposta acima (as opções "sobe um nível" e "bloqueia" saem).
  - Não há subida automática na hierarquia de grupos para achar alguém.
  - **Indicador preventivo — DECIDIDO (23/11/2026):** as telas de cadastro mostram antes do problema: selo "Sem gestor" no departamento sem gestor (no organograma) e um painel de **pendências de cadastro** que lista, entre outras, os grupos usados por protocolos publicados que não têm ninguém para a regra que os usa. Indicador calculado em consulta; não é restrição do banco (a empresa cria o grupo antes de vincular as pessoas).

### M-06 · Organização: hierarquia de grupos e tags de sistema

> **Diretriz de produto (Carlos, 20/11/2026):** toda decisão de modelo precisa fazer sentido para qualquer tipo de empresa; exemplos de saúde servem para testar, não para definir.

**a) Hierarquia — DECIDIDO (20/11/2026)**

```sql
ALTER TABLE Cadastro.GRUPOS
  ADD COLUMN ID_GRUPO_SUPERIOR Integer NULL REFERENCES Cadastro.GRUPOS (ID_GRUPO),
  ADD CONSTRAINT ck_grupo_superior CHECK (ID_GRUPO_SUPERIOR IS NULL OR ID_GRUPO_SUPERIOR <> ID_GRUPO);
```
- **Regra do ArgousForms:** cada grupo responde a **no máximo um** grupo. O superior é **opcional** (topo da organização, comissões, grupos de projeto).
- **Só departamentos têm superior — DECIDIDO (23/11/2026):** `ID_GRUPO_SUPERIOR` só em grupo com a tag `departamento`, e o superior também precisa ser `departamento`. Comitês, projetos, brigadas e afins ficam no mesmo cadastro, sem superior (na tela, numa faixa "fora da hierarquia" abaixo do organograma); sua coordenação é o vínculo `gestor` no próprio grupo. Tirar a tag `departamento` de um grupo com superior ou subordinados é bloqueado.
- Por trigger: **sem ciclos**; o superior precisa estar ativo; **não se desativa um grupo com subordinados ativos** — a tela lista os subordinados para serem movidos ou desligados da hierarquia.
- É a hierarquia usada para "subir níveis", "gestor do grupo acima" e alçada.
- **Sem tabela de relações entre grupos** (`GRUPO_RELACOES` descartada): as demais características de um grupo são **tags de grupo** (`GRUPO_TAGS`, já existente). Consequência aceita na v1: não há relação dirigida entre dois grupos ("X apoia Y"); se surgir a necessidade, a tabela entra depois sem afetar a hierarquia.
- Mudanças de hierarquia não reescrevem a história: quem era elegível em cada etapa fica gravado (M-05, fotografia da resolução).

**b) Tags de sistema**

```sql
ALTER TABLE Cadastro.TAGS
  ADD COLUMN SN_SISTEMA Boolean NOT NULL DEFAULT false,
  ADD COLUMN DS_NOME_EXIBICAO Varchar(60) NULL,        -- apelido por empresa ("Coordenador" para gestor)
  ADD COLUMN SN_RESTRITA Boolean NOT NULL DEFAULT false;        -- etiqueta de pessoa com dado sensível
```
- **Tags de sistema — DECIDIDO (20/11/2026)** (carga inicial, protegidas como os papéis):

  | Código | Aplica-se a | Comportamento no sistema |
  |---|---|---|
  | `departamento` | grupo | marca os grupos que são setores da estrutura |
  | `lotacao` | vínculo | setor **oficial** da pessoa; só em grupo `departamento`; **no máximo uma lotação ativa por pessoa** (índice único); define o grupo de origem do processo |
  | `gestor` | vínculo | gestor do grupo ("gestor do setor de origem", subida na hierarquia) |
  | `substituto` | vínculo | substituto designado no grupo; usado na escada por tempo (M-05) para "o substituto do grupo X" |
  | `supervisor` | vínculo | nível intermediário entre gestor e equipe |

- **Grupo de origem do processo:** `PROCESSOS.ID_GRUPO_ORIGEM Integer NULL` = lotação de quem inicia, gravada no início e imutável. Sem lotação → nulo; regras que dependem da origem seguem a política de etapa sem destinatário (M-05). Pessoa cedida a outro setor abre processos em nome da lotação (escolha de setor fica para depois, se necessária).
- O nome exibido de cada tag de sistema é editável por instituição (`DS_NOME_EXIBICAO`); o código não muda.
- **Tag sensível — DECIDIDO (20/11/2026):** `TAGS.SN_RESTRITA` existe **apenas como aviso de cuidado**. Quando marcada, as telas que aplicam ou mostram a tag exibem um alerta de dado sensível (LGPD). **Não há controle de visibilidade na v1.** O cadastro de tags orienta a não criar tags que revelem dados pessoais sensíveis (saúde, deficiência, religião, filiação sindical etc.). Controle de visibilidade e auditoria de quem aplica fica para versão futura, se necessário.
- Proteção: as tags de sistema não podem ser excluídas nem desativadas, e o código e as aplicações não mudam; só `DS_NOME_EXIBICAO` é editável. Mesmo padrão de `validar_papel`.

### M-07 · Ausências e delegação — DESCARTADO (23/11/2026)

Sem tabela `AUSENCIAS` e sem cadastro de ausências. A cobertura de quem falta é feita pela **escada por tempo** do M-05 (responsável → substituto → gestor).

### M-08 · Partes condicionais e estilos — T11, T12

```sql
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_HTML_PARTES
  ADD COLUMN DS_ROTULO Varchar(80) NULL,               -- "Cláusula de dados sensíveis"
  ADD COLUMN JS_CONDICAO JSONB NULL,                   -- nulo = sempre
  ADD COLUMN SN_NOVA_PAGINA Boolean NOT NULL DEFAULT false;

CREATE TABLE Cadastro.ESTILOS_DOCUMENTO (              -- estilos da empresa (camadas 1 e 2)
  ID_ESTILO UUID PRIMARY KEY, DS_NOME Varchar(60) NOT NULL, ID_ARQUIVO_VERSAO UUID NOT NULL,
  SN_BASE Boolean NOT NULL DEFAULT false,              -- único estilo base (índice único parcial)
  CD_ESTILO_COLECAO Varchar(40) NULL,                  -- se veio da coleção ArgousDocs (catálogo central)
  SN_DISPONIVEL Boolean NOT NULL DEFAULT true);
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_HTML ADD COLUMN ID_ESTILO UUID NULL;   -- camada 2
-- Camada 3 continua em PROTOCOLO_DOCUMENTO_HTML_CSS.
```
- No documento emitido, o CSS das três camadas já está "embutido" no PDF, então mudanças futuras não afetam o que foi emitido.

### M-09 · PDF: unidade, origem e ajuste de texto — T13

- `COMMENT ON COLUMN` deixando explícito: **unidade = ponto tipográfico (1/72")** e **origem = canto superior esquerdo da página** (a conversão para a origem inferior do PDF é feita na renderização).
- `JS_APRESENTACAO` passa a incluir `ajuste: "reduzir" | "quebrar" | "cortar"`.

### M-10 · Emissão: registro, manifesto e OpenTimestamps — T16, T17

```sql
ALTER TABLE Processos.PROTOCOLO_VERSOES
  ADD COLUMN SN_HISTORICO_NO_REGISTRO Boolean NOT NULL DEFAULT true,
  ADD COLUMN SN_CARIMBO_TEMPO Boolean NOT NULL DEFAULT false;
ALTER TABLE Processos.PROCESSO_DOCUMENTO
  ADD COLUMN TP_FINALIDADE Char(1) NOT NULL DEFAULT 'F' CHECK (TP_FINALIDADE IN ('I','F'));

CREATE TABLE Processos.PROCESSO_DOCUMENTO_PROVAS (
  ID_PROCESSO_DOCUMENTO UUID PRIMARY KEY,
  ID_PASTA_PACOTE UUID NOT NULL,                       -- a "pasta do documento"
  ID_ARQUIVO_VERSAO_REGISTRO UUID NOT NULL,            -- Registro_de_emissao.pdf
  ID_ARQUIVO_VERSAO_MANIFESTO UUID NOT NULL,           -- manifesto.json
  CD_HASH_MANIFESTO Char(64) NOT NULL,
  TP_SITUACAO_CARIMBO Char(1) NOT NULL CHECK (TP_SITUACAO_CARIMBO IN ('N','E','P','C','F')),
    -- N não se aplica · E aguardando envio · P pendente no calendário · C confirmado no Bitcoin · F falha
  ID_ARQUIVO_VERSAO_OTS UUID NULL,                     -- versão do .ots (nova versão a cada upgrade)
  NR_BLOCO_BITCOIN Integer NULL, DT_CONFIRMACAO timestamptz NULL,
  DT_ULTIMA_TENTATIVA timestamptz NULL, NR_TENTATIVAS Smallint NOT NULL DEFAULT 0);
CREATE INDEX ix_provas_pendentes ON Processos.PROCESSO_DOCUMENTO_PROVAS (DT_ULTIMA_TENTATIVA)
  WHERE TP_SITUACAO_CARIMBO IN ('E','P');               -- fila da rotina de upgrade
```
- *Trigger:* depois de criada, só as colunas de situação e prova mudam; os arquivos da pasta do pacote não aceitam nova versão.

### M-11 · Simulação — T18

- **Preferência: não persistir.** O motor roda em memória e devolve o percurso.
- Se o motor exigir persistência: `PROCESSOS.SN_SIMULACAO`. Processos simulados não consomem `CD_NUMERO`, não geram `EVENTOS`, não gravam em `Docs` e são excluídos ao fim da sessão. É o único caso em que excluir é permitido.

### M-12 · Vigência de documentos — T21, T22, T23

`ARQUIVOS.DT_VENCIMENTO` e `PROTOCOLO_DOCUMENTO_VERSOES.NR_DIAS_VENCIMENTO` já são o começo; o módulo pede mais:

```sql
CREATE TABLE Docs.TIPOS_DOCUMENTO (                    -- Contrato, Política, Licença, Procuração…
  ID_TIPO_DOCUMENTO UUID PRIMARY KEY, DS_NOME Varchar(60) NOT NULL,
  JS_PADROES JSONB NOT NULL,                           -- avisos e protocolo de renovação sugeridos
  SN_ATIVO Boolean NOT NULL);
CREATE TABLE Docs.ARQUIVO_VIGENCIAS (
  ID_ARQUIVO UUID PRIMARY KEY,
  ID_TIPO_DOCUMENTO UUID NULL,
  DT_INICIO Date NULL, DT_TERMINO Date NULL,           -- substitui ARQUIVOS.DT_VENCIMENTO
  TP_AO_TERMINO Char(1) NOT NULL CHECK (TP_AO_TERMINO IN ('M','A','X')),   -- manual | automática | arquivar
  NR_MESES_REVISAO Smallint NULL, DT_PROXIMA_REVISAO Date NULL,
  JS_AVISOS JSONB NOT NULL,                            -- [60, 30, 7, 0]
  TP_RESPONSAVEL Char(1) NOT NULL, ID_USUARIO_RESPONSAVEL UUID NULL, ID_GRUPO_RESPONSAVEL Integer NULL,
  SN_AVISAR_GESTOR Boolean NOT NULL DEFAULT false,
  ID_PROTOCOLO_RENOVACAO UUID NULL, NR_DIAS_INICIO_AUTOMATICO Smallint NULL,
  ID_PROCESSO_RENOVACAO UUID NULL,                     -- processo em andamento ("Em revisão")
  ID_ARQUIVO_SUBSTITUTO UUID NULL,                     -- preenchido quando o novo documento é emitido
  ID_PROCESSO_ORIGEM UUID NULL);                       -- se a vigência veio de um processo
ALTER TABLE Notificacoes.EVENTOS ADD COLUMN ID_ARQUIVO UUID NULL;   -- avisos de vigência não têm processo
-- CD_CHAVE_EVENTO = 'vigencia:{arquivo}:{antecedencia}:{data}' garante aviso único.
ALTER TABLE Cadastro.INSTITUICAO ADD COLUMN SN_MODULO_VIGENCIA Boolean NOT NULL DEFAULT false;
```

### M-13 · Consultas (pareceres): prazo — DECIDIDO (20/11/2026)

- `PROCESSO_CONSULTAS.DT_LIMITE` opcional, informado por quem pede; a tela sugere 2 dias.
- **Pergunta ainda aberta:** o que é `ID_USUARIO_APROVADOR` na consulta? Existe aprovação para pedir parecer?

### M-14 · Tipos de valor que faltam

- **Opção única (O) — DECIDIDO:** `PROCESSO_VARIAVEL_VALORES.CD_OPCAO` guarda a chave escolhida; `VL_OPCAO` removido em 23/11/2026.
- **Múltipla escolha (C) — DECIDIDO (23/11/2026):** uma linha por opção marcada em `PROCESSO_VARIAVEL_OPCOES (ID_PROCESSO_ETAPA, ID_VARIAVEL, CD_OPCAO)`, ligada à linha de `PROCESSO_VARIAVEL_VALORES` da passagem, que fica com `CD_OPCAO` nulo. Seleção vazia = linha em `VALORES` sem opções; obrigatoriedade validada pela aplicação. Validar que a chave existe na definição da variável fica com a aplicação.
- **Anexo como campo:** `VL_ARQUIVO_VERSAO UUID` com FK para `Docs.ARQUIVO_VERSOES`.
- **Pessoa/perfil como campo:** `VL_USUARIO UUID`.
- Documentar os códigos de `TP_DADO` (`S, I, R, M, V, B, O, D, H, T`) e mapear para os tipos da tela 06.

### M-15 · Atendimento externo (formulário público) — TEMA NOVO, a desenhar

Casos: pedido de orçamento, pedido de compra, denúncia a comitê de conduta. Quem preenche **não tem cadastro** nem é Pessoa.
- Protocolo marcado como **de início público**: gera link ou página; a identificação vem **nos campos do próprio formulário**.
- Ao enviar, o externo recebe o **número do processo e uma chave de acompanhamento**; com eles vê a situação e as **mensagens que a equipe publicar** para ele (nunca campos internos).
- Processo iniciado por externo: sem usuário iniciador; `ID_GRUPO_ORIGEM` nulo.
- Propostas a decidir: identificação opcional (anonimato, típico de canal de conduta); formulário de complemento enviado pela equipe; limite de envios e verificação anti-robô; **o mesmo mecanismo de link com chave** para parecerista externo e signatário.

### M-16 · Pessoas, usuários e convite — DECIDIDO e escrito nos scripts (23/11/2026)

- **Pessoa não age no sistema.** `PESSOAS` é um contato com identificação (nome, CPF, e-mail, telefone): quem assina um documento, parecerista externo etc. Não tem lotação, vínculos nem tags. Responde à antiga pergunta aberta 2.
- **Usuário é quem age:** organograma, lotação, vínculos, tags, execução de etapas.
- **Todo usuário tem cadastro nas duas tabelas** (`USUARIOS_SISTEMA.ID_PESSOA`, já existente e único). Pessoa cadastrada não vira usuário por isso. Reforça a correção P-06 (fonte única dos dados pessoais em `PESSOAS`).
- **Convite:** a instituição insere colaboradores numa tela (ou pela API, por exemplo a partir do RH) informando e-mail ou celular; o sistema gera e envia um link. O pré-cadastro pode ser mínimo (nome e e-mail) ou completo, inclusive lotação e grupos.
- **Ao aceitar**, o usuário cria a senha, configura os dois fatores e pode corrigir nome, data de nascimento e seus dados cadastrais.
- **E-mail e celular institucionais:** cada um tem, por usuário, uma marca "institucional" (gerenciado pela empresa). Institucional: só a empresa altera (tela ou API). Particular (ex.: terceirizado com e-mail próprio, celular pessoal): o usuário altera.
- **Troca de e-mail ou celular feita pelo usuário** só vale depois de **confirmada por código** enviado ao novo endereço ou número; o antigo recebe aviso.
- **Webhook:** toda alteração feita pelo usuário gera aviso à instituição informando o que mudou. Usa o contrato proposto de `EVENTO` (`WEBHOOK_EXEMPLO.md`: mesma assinatura HMAC, entrega assíncrona por *outbox*, ao menos uma vez, deduplicação por `idEvento`), com um tipo de evento de usuário alterado e somente os campos alterados.
- **E-mail obrigatório — DECIDIDO (23/11/2026):** o login continua pelo e-mail; o celular é canal adicional (convite e códigos). Sem usuário só com celular na v1.
- **P-06 corrigido agora — DECIDIDO (23/11/2026):** nome e data de nascimento ficam só em `PESSOAS`; saem de `USUARIOS_SISTEMA`. A aplicação passa a ler o nome do usuário pela pessoa.
- **Estrutura proposta para o CASE (23/11/2026):** `USUARIOS_SISTEMA` + `DS_CELULAR Varchar(30) NULL` (único quando preenchido), `SN_EMAIL_INSTITUCIONAL Boolean NOT NULL DEFAULT true`, `SN_CELULAR_INSTITUCIONAL Boolean NOT NULL DEFAULT false`; `CONFIRMACOES_EMAIL` + `TP_CANAL Char(1) NOT NULL DEFAULT 'E'` (`E`/`C`) e `DS_EMAIL` → `DS_DESTINO`. Situação do usuário derivada, sem coluna: convidado = sem senha; ativo = com senha e sem `DT_EXCLUSAO`; inativo = com `DT_EXCLUSAO`.
- **Meu perfil (telas 41–43 do canvas) — DECIDIDO (23/11/2026):**
  - **Foto** em `PESSOAS.ID_FOTO UUID NULL`, **sem FK**: `_id` da imagem no GridFS (mesmo mecanismo dos documentos), **fora da árvore de Documentos**, com metadados `tipo: FOTO_PESSOA`, `idPessoa`, `contentType` e data. Sem histórico: trocar grava um UUID novo e apaga a imagem antiga; remover apaga e deixa nulo. Antes de gravar: só JPEG, PNG ou WebP, com limite de tamanho, reduzida (cerca de 512×512) e **sem metadados EXIF** (fotos de celular podem trazer a localização GPS).
  - **Celular particular sem SMS — DECIDIDO (23/11/2026):** até existir provedor de SMS, a troca feita pelo usuário é confirmada por código enviado ao **e-mail atual** dele; com SMS, o código vai ao número novo.
  - **Trocar a senha encerra as demais conexões** do usuário.
  - **Encerrar uma conexão desfaz a confiança naquele dispositivo**: o próximo acesso por ele pede o código de novo.
  - O menu da conta mantém Dados cadastrais, Trocar senha, Conexões ativas e Sair; "Dados cadastrais" abre o perfil.
- Ciclo de vida a mostrar na tela: **convidado** (reenviar, cancelar), **ativo**, **inativo** (histórico preservado). Convite em lote pela tela, equivalente à API.
- **Situação atual do banco (verificada em 23/11/2026):** `USUARIOS_SISTEMA` não tem celular nem marcas de institucional; não há tabela de convite (existe `CONFIRMACOES_EMAIL`, só para e-mail); nome e nascimento continuam duplicados (P-06). A estrutura será proposta junto com o desenho das telas de cadastro.

---

### M-17 · Documentos a partir de modelos existentes: PDF com campos, PDF chapado e Word — DECIDIDO (Carlos, 12/12/2026); no banco pelo ajuste de 12/12

**Problema (Carlos, 12/12):** empresas que já têm formulários prontos (em geral PDF, muitas vezes Word) querem só automatizar o preenchimento. O protocolo deve partir desses documentos.

**Princípio:** o **campo** (`PROTOCOLO_VARIAVEIS`) é a fonte. Formulário é onde o campo é preenchido; documento é onde ele é impresso. A ordem de criação não importa: o usuário começa pelo que tiver (documento pronto → campos → formulários; ou formulários → campos → documento). Um campo pode ser criado na Biblioteca, no editor do formulário ou no mapeamento do documento.

**Marcador único:** `{{CD_VARIAVEL}}` (mesma forma já usada no nome do arquivo, M-02). Vale no editor HTML, que é base em evolução e pode ser aperfeiçoado, e no Word. Copiar texto entre os dois continua funcionando.

**Os três tipos de modelo**

| Tipo | Onde nasce | Como o campo entra | Ligação marca → campo |
|---|---|---|---|
| HTML | no nosso editor | inserido da Biblioteca como `{{CD_VARIAVEL}}` | dentro do texto |
| PDF | importado | campo preenchível do PDF (lido automaticamente) ou retângulo desenhado sobre página chapada | `PROTOCOLO_DOCUMENTO_PDF_CAMPOS` (já existe) |
| Word (.docx) | importado | campo de mala direta, controle de conteúdo ou `{{marcador}}` | tabela nova, só nome → campo |

**Importação (PDF e Word):** o sistema lista os espaços encontrados e, para cada um, oferece "ligar a campo existente" ou "criar campo" (nome e tipo sugeridos pelo documento). Botão **"gerar formulário a partir do documento"**: rascunho de formulário com os campos na ordem em que aparecem; o usuário distribui entre as etapas.

**Geração:** PDF com campos → preenche os campos nativos (mantém a aparência); PDF chapado → escreve o texto na posição; Word → preenche e entrega em PDF (opção de baixar o .docx). A conversão Word → PDF no servidor deve ser testada com documentos reais (fontes).

**Mudanças propostas no banco**

1. `PROTOCOLO_DOCUMENTO_PDF_CAMPOS`:
   - `DS_CAMPO_PDF Varchar(255) NULL`: nome do campo preenchível de origem; preenchido = preencher o campo nativo; nulo = escrever sobre a página.
   - `ck_pdf_campo_origem` passa a aceitar campo ainda não ligado no rascunho (`ID_VARIAVEL` e `ID_ATRIBUTO` nulos); a publicação recusa espaço sem campo.
2. Novo tipo de modelo **Word** em `PROTOCOLO_DOCUMENTO_VERSOES.TP_MODELO`, com:
   - `PROTOCOLO_DOCUMENTO_DOCX (ID_PROTOCOLO_DOCUMENTO_VERSAO PK, ID_ARQUIVO_MODELO_DOCX → Docs.ARQUIVO_VERSOES, DT_INCLUSAO)`;
   - `PROTOCOLO_DOCUMENTO_DOCX_CAMPOS (ID_DOCX_CAMPO PK, ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_MARCA Varchar(255) NOT NULL, TP_MARCA Char(1) M mala direta / C controle de conteúdo / T marcador no texto, ID_VARIAVEL NULL, ID_ATRIBUTO NULL)`; marca única por versão; no máximo um entre variável e atributo; sem nenhum só no rascunho.

**Publicação recusa, para os três tipos:** espaço ou marca sem campo; marcador `{{...}}` que não corresponde a campo; campo usado no documento que nenhum formulário preenche e nenhum script calcula; campo preenchido só em etapa posterior à que gera o documento (M-02).

**No banco (12/12):** colunas e tabelas acima; Word valida arquivo .docx numa subpasta do Protocolo e campo do mesmo Protocolo; trava de versão publicada nas tabelas do Word; a publicação recusa espaço do PDF ou marca do Word sem campo. Proteção do arquivo .docx contra lixeira, exclusão e mudança de pasta: ajuste `2026-12-12-proteger-modelo-word.sql`. **Ainda não no banco:** as verificações de campo inexistente, não preenchido ou preenchido depois da etapa que gera o documento (ficam com o back até o motor de geração).

**Versão 2:** tabelas que repetem linhas no Word; leitura do texto ao lado do retângulo em PDF escaneado para sugerir o nome do campo.

### M-18 · Primeiro documento real (FORM 1173 — Solicitação de Desligamento) — APROVADO (Carlos, 23/12/2026, conferido no CASE); `ajustes/2026-12-23-adequar-form1173.sql` aplicado na base (25/12/2026)

**Revisão de 23/12 (CASE):** a assinatura do perfil é por **pessoa**: `Cadastro.PESSOAS_ASSINATURAS` (chave `ID_PESSOA`, rubrica `Varchar(12)`, com `DT_INCLUSAO`), para no futuro aceitar quem não é usuário. `PROCESSO_ASSINATURAS` guarda `ID_PESSOA` (obrigatório) e `ID_USUARIO_SISTEMA` (opcional, a pessoa do usuário tem de ser a mesma), `DS_AGENTE` obrigatório e a cópia de `DS_EXTENSO` e `DS_RUBRICA` (no lugar de `DS_TEXTO_ASSINATURA`). `CD_ETAPA` é `NOT NULL`; quando a aplicação não envia o código, o banco gera pelo título. Os blocos abaixo mostram a proposta de 22/12; o que vale é `estrutura/` e o ajuste. O que fica só nos scripts está em `DDL.md`.

**Confirmado pelo Carlos (25/12/2026):** (1) o banco gera `CD_ETAPA` pelo título quando o back não envia; o back copia o código ao criar nova versão; (2) a gravação da assinatura confere etapa do processo, etapa que assina e usuário = pessoa; (3) registro de assinatura sem exclusão, imutável salvo carimbo e invalidação, invalidação definitiva; (4) `NR_ORDEM > 0` também no CASE; (5) condição: Sim/Não e Lista com é/não é, Múltipla escolha só com contém ("não contém" só se fizer falta).

**Decidido pelo Carlos (28/12/2026), sem mudança no banco:** (1) invalidação: ao voltar a uma etapa que já assinou, `PROCESSO_ASSINATURAS.DT_INVALIDACAO` na assinatura dessa etapa **e em todas as dadas depois dela**; notificação informativa (`Notificacoes.EVENTOS` / `Notificacoes.NOTIFICACOES`, `TP_NATUREZA = 'I'`) a quem assinou e a quem executou as etapas afetadas, v1.0 só no sistema; (2) via provisória durante o processo, sem página de registro nem QR; página de registro e `PROCESSO_DOCUMENTO.CD_VERIFICACAO` só no documento final (`DT_PUBLICACAO`), guardado como arquivo (`Docs.ARQUIVO_VERSOES.CD_HASH_SHA256`); (3) LGPD: CPF mascarado, sem e-mail, `DS_IP`/`DS_AGENTE` só na trilha interna; (4) verificação pública: sem login mostra assinaturas e permite validar uma cópia pelo SHA-256 do arquivo; baixar exige login e, na v1.0, só gestores do Protocolo. Permissão explícita do gestor a outros usuários (concessão, retirada, período): a modelar depois.

Decisões tomadas com o Carlos em 22/12/2026. Itens **sem banco** ficam anotados ao final.

**a) Condição simples para mostrar um campo do formulário** (revê a decisão de 05/12 em M-04: a condição simples é ferramenta permanente; o script, quando houver motor, soma-se a ela — o campo aparece só se a condição permitir **e** o script não esconder).

```sql
ALTER TABLE Processos.FORMULARIO_VARIAVEIS ADD JS_CONDICAO JSONB NULL;
-- {"modo":"T","regras":[{"idVariavel":"<uuid>","operador":"E|N|C","valor":"S|N|<CD_OPCAO>"}]}
-- modo: T = todas, Q = qualquer uma (a tela oferece uma regra só, por enquanto)
-- operador: E = é, N = não é, C = contém (múltipla escolha). valor: S/N para Sim/Não; código da opção para Lista e Múltipla escolha
CONSTRAINT ck_formulario_condicao CHECK (JS_CONDICAO IS NULL OR jsonb_typeof(JS_CONDICAO) = 'object')
```
Regra (trigger): a variável da regra está na mesma versão do Protocolo, é do tipo B, O ou C, não é o próprio campo, e o valor existe (S/N ou opção da definição). Na gravação do processo, o back confere: campo escondido não é exigido e tem o valor apagado.

**b) Formato de data da empresa** (digitação e impressão)

```sql
ALTER TABLE Cadastro.INSTITUICAO ADD TP_FORMATO_DATA Char(1) NOT NULL DEFAULT 'B'
  CONSTRAINT ck_instituicao_formato_data CHECK (TP_FORMATO_DATA IN ('B', 'U', 'I'));
-- B dd/mm/aaaa · U mm/dd/aaaa · I aaaa-mm-dd
```

**c) Anexos do fórum juntados ao documento** (`PROCESSO_ANEXOS` já existe; arquivos na subpasta "Anexos" do processo)

```sql
CREATE TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS
(
  ID_PROCESSO_ANEXO UUID NOT NULL,          -- anexo do fórum (só PDF e imagem; conferido pela aplicação)
  ID_PROTOCOLO_DOCUMENTO UUID NOT NULL,     -- documento ao qual será juntado na emissão
  NR_ORDEM Smallint NOT NULL CHECK (NR_ORDEM > 0),
  ID_USUARIO_INCLUSAO UUID NOT NULL,
  DT_INCLUSAO Timestamp with time zone NOT NULL,
  PRIMARY KEY (ID_PROCESSO_ANEXO, ID_PROTOCOLO_DOCUMENTO)
);
ALTER TABLE Processos.PROCESSO_DOCUMENTO ADD JS_ANEXOS_JUNTADOS JSONB NULL;  -- o que entrou de fato na emissão (id do anexo, ordem, hash do arquivo)
```
Regras (trigger): o anexo é do mesmo processo do documento; a ordem não repete por processo e documento (conferida ao fim da transação, como a ordem do formulário).

**d) Assinatura (níveis 2.1 simples e 2.2 carimbo de tempo OpenTimestamps; 2.3 ICP-Brasil depois)**

Camadas: o **modelo do documento** declara as assinaturas ("Gerente", "Direção"…); o **fluxo** diz qual etapa assina cada uma; o **espaço** do PDF mostra a assinatura; o **processo** guarda o registro de cada assinatura.

```sql
-- Assinatura do usuário (perfil pessoal)
CREATE TABLE Cadastro.USUARIO_ASSINATURAS
(
  ID_USUARIO_SISTEMA UUID NOT NULL,
  DS_EXTENSO Varchar(120) NOT NULL CHECK (BTRIM(DS_EXTENSO) <> ''),
  DS_RUBRICA Varchar(40) NOT NULL CHECK (BTRIM(DS_RUBRICA) <> ''),
  CD_FONTE Varchar(40) NOT NULL,                 -- fonte manuscrita do catálogo do sistema
  DT_ALTERACAO Timestamp with time zone NOT NULL,
  DT_ULTIMA_SENHA Timestamp with time zone NULL, -- para a confirmação "senha uma vez por dia"
  PRIMARY KEY (ID_USUARIO_SISTEMA)
);

-- Assinaturas previstas no modelo do documento
CREATE TABLE Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS
(
  ID_ASSINATURA UUID NOT NULL,
  ID_PROTOCOLO_DOCUMENTO_VERSAO UUID NOT NULL,
  DS_ROTULO Varchar(60) NOT NULL CHECK (BTRIM(DS_ROTULO) <> ''),   -- "Gerente"
  NR_ORDEM Smallint NOT NULL CHECK (NR_ORDEM > 0),                -- ordem na página de registro
  TP_NIVEL Char(1) NOT NULL CHECK (TP_NIVEL IN ('S', 'T')),       -- S simples; T carimbo de tempo (Q qualificada, no futuro)
  TP_CONFIRMACAO Char(1) NOT NULL CHECK (TP_CONFIRMACAO IN ('L', 'S', 'D')), -- L vale o login; S senha sempre; D senha uma vez por dia
  PRIMARY KEY (ID_ASSINATURA)
);

-- Qual etapa assina cada assinatura (por versão do Protocolo)
CREATE TABLE Processos.PROTOCOLO_ETAPA_ASSINATURAS
(
  ID_PROTOCOLO_ETAPA UUID NOT NULL,
  ID_ASSINATURA UUID NOT NULL,
  PRIMARY KEY (ID_PROTOCOLO_ETAPA, ID_ASSINATURA)
);
-- Publicação: cada assinatura dos documentos da versão é atribuída a exatamente uma etapa E.

-- O espaço do PDF pode mostrar uma assinatura
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS ADD ID_ASSINATURA UUID NULL;
-- ck_pdf_campo_origem passa a: no máximo um entre ID_VARIAVEL, ID_ATRIBUTO e ID_ASSINATURA
-- JS_APRESENTACAO do espaço de assinatura: {"forma":"extenso|rubrica","data":true,"nome":true}

-- Registro de cada assinatura no processo (imutável, salvo o carimbo e a invalidação)
CREATE TABLE Processos.PROCESSO_ASSINATURAS
(
  ID_PROCESSO_ASSINATURA UUID NOT NULL,
  ID_PROCESSO UUID NOT NULL,
  ID_PROCESSO_ETAPA UUID NOT NULL,
  ID_ASSINATURA UUID NOT NULL,
  ID_USUARIO_SISTEMA UUID NOT NULL,
  DT_ASSINATURA Timestamp with time zone NOT NULL,
  DS_IP Varchar(45) NOT NULL,
  DS_AGENTE Text NULL,
  TP_NIVEL Char(1) NOT NULL CHECK (TP_NIVEL IN ('S', 'T')),
  TP_CONFIRMACAO Char(1) NOT NULL CHECK (TP_CONFIRMACAO IN ('L', 'S', 'D')),
  DS_NOME_ASSINANTE Varchar(200) NOT NULL,      -- cópia do momento
  DS_TEXTO_ASSINATURA Varchar(120) NOT NULL,    -- extenso ou rubrica usado
  CD_FONTE Varchar(40) NOT NULL,
  JS_DADOS JSONB NOT NULL,                      -- campos e valores DAQUELE documento, forma canônica
  CD_HASH Char(64) NOT NULL,                    -- SHA-256 de JS_DADOS canônico + assinante + data
  BL_CARIMBO Bytea NULL,                        -- prova OpenTimestamps (.ots)
  TP_SITUACAO_CARIMBO Char(1) NULL CHECK (TP_SITUACAO_CARIMBO IS NULL OR TP_SITUACAO_CARIMBO IN ('P', 'C', 'E')), -- pendente, confirmado, erro
  DT_CONFIRMACAO_CARIMBO Timestamp with time zone NULL,
  DT_INVALIDACAO Timestamp with time zone NULL, -- p. ex. a etapa voltou e foi refeita
  PRIMARY KEY (ID_PROCESSO_ASSINATURA),
  CONSTRAINT ck_assinatura_carimbo CHECK ((TP_NIVEL = 'S' AND TP_SITUACAO_CARIMBO IS NULL) OR (TP_NIVEL = 'T' AND TP_SITUACAO_CARIMBO IS NOT NULL))
);
CREATE UNIQUE INDEX AssinaturaValidaPorProcesso ON Processos.PROCESSO_ASSINATURAS (ID_PROCESSO, ID_ASSINATURA) WHERE DT_INVALIDACAO IS NULL;

-- Verificação pública do documento emitido (QR code da página de registro)
ALTER TABLE Processos.PROCESSO_DOCUMENTO ADD CD_VERIFICACAO Varchar(32) NULL UNIQUE;
```

**Sem banco (JSON ou aplicação):** regra do X no espaço (`JS_APRESENTACAO`: mostrar valor ou marcar X quando é/contém opção; função única no back para PDF, HTML e Word); fundo opaco do espaço (`JS_APRESENTACAO`); tipo Data liberado na tela do PDF; data automática na definição da variável (`JS_DEFINICAO`); prévia do processo com marca d'água "PRÉVIA — documento em preenchimento" (não grava); fontes manuscritas embutidas no PDF.

**Regra fixada (Carlos, 22/12/2026):** o acesso aos processos vem só de participar (iniciar, executar, gestor, convidado) e o documento emitido, das permissões da pasta. **Ser autor do Protocolo não dá acesso aos dados dos processos.** O modelador decide o que é sensível; o sistema dá as ferramentas.

**Depois (fora do FORM 1173):** etapa reservada (sem prévia, fórum e anexos); pasta por documento; juntar um documento a outro; visibilidade de anexos; "Substituir PDF" mantendo os espaços; código e revisão no modelo do documento; nível 2.3 (ICP-Brasil).

**e) Código estável da etapa** (Carlos, 22/12/2026) — permite à data automática apontar para "a conclusão da etapa `gerente`" através das versões, e liga as versões entre si para relatórios por etapa.

```sql
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD CD_ETAPA Varchar(40) NULL;   -- o ajuste preenche e depois torna NOT NULL
-- mesmo padrão que a tela usa para o código das variáveis (minúsculas, dígitos e _), começando por letra
CONSTRAINT ck_etapa_codigo CHECK (CD_ETAPA ~ '^[a-z][a-z0-9_]{0,39}$')
CREATE UNIQUE INDEX EtapaPorCodigo ON Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_VERSAO, CD_ETAPA);
```
- Preenchimento das etapas existentes: a partir do título, sem acento, em minúsculas, com `_`. Se repetir na mesma versão, numera (`gerente_2`).
- Gerado ao criar a etapa e **copiado** ao criar uma nova versão. **Não muda** quando a etapa é renomeada; o modelador pode editá-lo no rascunho.
- Data automática: bases "data atual", "abertura do processo" e "conclusão da etapa `<CD_ETAPA>`", mais N dias corridos (em `JS_DEFINICAO`). Na execução, a etapa é procurada pelo código dentro da versão do processo. Se não existir nessa versão, o campo fica vazio. Se a etapa ainda não foi concluída, também.
- Publicação: uma data automática que aponta para um código inexistente na versão é recusada.

### M-19 · Direcionamento da etapa, operadores de comparação, devolver, liberar e suspender — APROVADO (Carlos, 30/12/2026, conferido no CASE); `ajustes/2026-12-29-adequar-direcionamento-devolucao.sql` aplicado na base (30/12/2026)

Decisões tomadas com o Carlos em 29/12/2026. Origem: no FORM 1173, o campo "Unidade" (Hospital/Operadora) define **quem** aprova como Gestor Administrativo. A escolha não muda o caminho do processo; muda quem executa a etapa. A decisão no fluxo (losango) fica para depois.

**a) Operadores de comparação** (valem para a condição do formulário — M-18 a — e para o direcionamento). Sem mudança de estrutura: só a regra do banco (`Processos.erro_condicao`, que `erro_condicao_campo` passa a chamar).

| Tipo do campo | Operadores | Valor |
|---|---|---|
| Inteiro (I), Decimal (R) | `E` (=), `N` (!=), `>`, `>=`, `<`, `<=` | número com ponto decimal |
| Valor monetário (V) | idem | número com ponto; a regra informa também `"moeda":"BRL"` |
| Data (D), Hora (H), Data e hora (T) | idem | `AAAA-MM-DD`, `HH:MM`, `AAAA-MM-DDTHH:MM` |
| Texto (S), Moeda (M), Sim/Não (B), Lista (O) | `E`, `N` | texto; código de 3 letras; `S`/`N`; código da opção |
| Múltipla escolha (C) | `C` (contém) | código da opção |

**b) Direcionamento da etapa** — condição na regra de quem executa.

```sql
ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS ADD JS_CONDICAO JSONB NULL
  CONSTRAINT ck_destinatario_condicao CHECK (JS_CONDICAO IS NULL OR jsonb_typeof(JS_CONDICAO) = 'object');
-- mesmo formato de FORMULARIO_VARIAVEIS.JS_CONDICAO; nulo = a regra vale sempre
```
- A regra vale só quando a condição é verdadeira. Regras verdadeiras **se somam** (como hoje).
- Avaliada **a cada chegada** do processo à etapa (entrada pelo fluxo, devolução ou retorno pelo gestor), com os valores daquele momento. As regras que valeram ficam em `PROCESSO_ETAPA_DESTINATARIOS` (a fotografia que já existe).
- Nenhuma regra verdadeira (inclusive campo vazio): a etapa vai ao **gestor do processo**, com alerta (política do M-05).
- **Publicação:** recusa se a condição usa campo que não é preenchido **obrigatoriamente** (`TP_ACESSO = 'E'`, `SN_OBRIGATORIA`, sem condição própria) numa etapa que vem **antes em todos os caminhos** (`Processos.etapas_sempre_antes`). Não se aplica à condição de mostrar campo do formulário.

**c) Devolver e liberar** (nomes decididos pelo Carlos: **devolver** volta no fluxo; **liberar** volta para os usuários elegíveis)

```sql
-- PROCESSO_ETAPA_RESPONSAVEIS.TP_FIM ganha 'V'; motivo obrigatório em DS_OBSERVACOES
CONSTRAINT ck_responsavel_fim CHECK (TP_FIM IN ('C', 'D', 'V', 'A', 'T'))
CONSTRAINT ck_responsavel_devolucao CHECK (TP_FIM IS DISTINCT FROM 'V' OR BTRIM(COALESCE(DS_OBSERVACOES, '')) <> '')
-- PROCESSO_ETAPA_ENCAMINHAMENTOS.TP_MOVIMENTO ganha domínio
CONSTRAINT ck_movimento_tipo CHECK (TP_MOVIMENTO IN ('E', 'V', 'R'))   -- E fluxo; V devolução; R retorno pelo gestor
```
- `D` (que já existia) passa a se chamar **liberou para a fila** em `PROCESSO_ETAPA_RESPONSAVEIS.TP_FIM` e `PROCESSO_ETAPA_ACOES_GESTOR.TP_ACAO`. Sem mudança de dado.
- **Devolver:** quem assumiu a etapa devolve à **etapa anterior do caminho percorrido**, com motivo (também no fórum). Volta para **todo o grupo elegível** daquela etapa, com o direcionamento avaliado de novo; os valores ficam salvos. Na **primeira etapa**, devolver **cancela** o processo (resultado C, motivo obrigatório). Depois de um concentrador (paralelo), a devolução fica para depois (a ideia é perguntar a quais ramos voltar).
- Ao voltar, invalidam-se as assinaturas da etapa de destino e as dadas depois dela, com notificação (M-18, 28/12).

**d) Suspender e enviar ao gestor**

```sql
-- PROCESSOS.TP_SITUACAO ganha 'S' (suspenso)
CONSTRAINT ck_processo_situacao CHECK (TP_SITUACAO IN ('E', 'A', 'S', 'F', 'C'))
-- ck_processo_resultado: (TP_SITUACAO IN ('E', 'S') AND TP_RESULTADO IS NULL) OR ... (demais como hoje)

CREATE TABLE Processos.PROCESSO_SUSPENSOES
(
  ID_SUSPENSAO UUID NOT NULL PRIMARY KEY,
  ID_PROCESSO UUID NOT NULL,                 -- FK PROCESSOS
  ID_PROCESSO_ETAPA UUID NOT NULL,           -- FK PROCESSO_ETAPAS: a etapa que quem suspendeu estava executando
  ID_USUARIO_SUSPENDEU UUID NOT NULL,        -- FK USUARIOS_SISTEMA
  DS_MOTIVO Text NOT NULL,                   -- não vazio
  DT_SUSPENSAO Timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
  TP_DESFECHO Char(1) NULL,                  -- R retomou; V retornou a uma etapa; C cancelou
  ID_USUARIO_GESTOR UUID NULL,               -- FK USUARIOS_SISTEMA: o gestor do processo, no desfecho
  DS_MOTIVO_DESFECHO Text NULL,
  ID_PROTOCOLO_ETAPA_RETORNO UUID NULL,      -- FK PROTOCOLOS_ETAPAS: só em V
  DT_DESFECHO Timestamp with time zone NULL
  -- ck_suspensao_fechamento: desfecho, gestor, motivo e data juntos; etapa de retorno só em V
);
CREATE UNIQUE INDEX SuspensaoAbertaPorProcesso ON Processos.PROCESSO_SUSPENSOES (ID_PROCESSO) WHERE TP_DESFECHO IS NULL;
```
- **Quem suspende:** só quem está **executando** uma etapa (assumiu e não concluiu). Participantes de etapas concluídas, convidados e consultores, não.
- A suspensão vale para o **processo inteiro**; os **prazos param** (a aplicação os estende ao retomar).
- **Desfecho**, só pelo gestor do processo, com motivo: **R** retomar onde estava (cada etapa volta a quem estava com ela); **V** retornar a uma etapa **já percorrida** (invalidações e notificações como na devolução); **C** cancelar.
- O banco põe o processo em `S` ao abrir a suspensão e o tira ao fechar (`E` em R e V; `C` com resultado C e o motivo em C). Fora disso, o processo não entra nem sai de `S`. Suspensão sem exclusão; fechada é imutável.

**Notificações (só no sistema, v1.0):** devolver avisa o grupo elegível da etapa anterior; suspender avisa o gestor do processo; retomar, retornar e cancelar avisam os afetados.

Testes: `testes/testar-direcionamento-devolucao.sql` (56 itens); `testar-form1173.sql` ajustado (texto passou a aceitar `=`; mensagens novas), 57/57.

## 6. Ordem sugerida das migrações

| Etapa | Mudanças | Por quê nesta ordem |
|---|---|---|
| 1 | P-01 a P-18 | Correções independentes, de baixo risco e sem mudar comportamento. |
| 2 | M-06, M-16 | A organização e o cadastro de usuários são a base das regras de rota. |
| 3 | M-01 (concentrador, prazo, resultado), M-03, M-05 | O núcleo do fluxo. |
| 4 | M-02, M-04, M-13, M-14 | Documentos da etapa e formulários. |
| 5 | M-08, M-09 | Modelos e estilos. |
| 6 | M-10, M-11 | Emissão e simulação. |
| 7 | M-12 | Módulo Vigência. |

Em todas: scripts **idempotentes**, com `BEGIN`/`COMMIT`, sem apagar dados, e com um passo de verificação antes (como já fazem `validar-aplicacoes-tags.sql` e `validar-vinculos-organizacao.sql`).

---

## 7. Perguntas abertas

1. **Multiempresa:** um banco (ou schema) por cliente? Como serão atualizadas as estruturas e o catálogo central (coleção de estilos, loja, tags de sistema)?
2. **`PessoaPais` (P-03):** uma identificação por país foi intencional?
3. **Consultas:** para que serve `ID_USUARIO_APROVADOR`?
4. **`VARIAVEIS_INSTITUICAO`:** são os "campos da empresa" (razão social, CNPJ…)? Se forem, entram na Biblioteca › Campos como origem **"Da empresa"**. A UX ainda não os mostrava.
5. **Códigos de domínio:** posso receber (ou você confirma) a lista dos `TP_*` sem `CHECK` (P-12)?

---

## 8. Registro de mudanças deste documento

| Versão | Data | Mudança |
|---|---|---|
| 1 | 20/11/2026 | Primeira avaliação a partir dos scripts de Cadastro, Docs, Processos e Notificacoes. |
| 1.1 | 20/11/2026 | Incluído `ajuste-instituicao-processos-2026-10-29.sql`: novo P-18 (script não idempotente) e nota sobre a política de destinatários únicos em M-05. Arquivo passa a ter nome fixo (`ArgousDocs-modelo-de-dados.md`); a versão fica no cabeçalho e no registro de mudanças. |
| 1.2 | 20/11/2026 | Fluxo decidido (4.1): mantém etapas + cadeias de encaminhamentos com tipos Direta, Paralela e Decisão (com "caso contrário" obrigatório); fim implícito. M-01 reescrito: `TP_BLOCO` só `E`/`J` (concentrador), prazo da etapa, `TP_RESULTADO_PADRAO` na etapa final e `TP_RESULTADO`/`DS_RESULTADO` em `PROCESSOS` (P/N/C; finais conflitantes → gestor finaliza). Removidos a tabela de conexões e os blocos G/N/F/D/P. M-02 passa a ser atividade da etapa (tabela filha, a discutir). Novas perguntas: paralelo condicional e contagem do concentrador. Tickets T02–T18 descartados. |
| 1.2.1 | 20/11/2026 | Gestor confirmou que as decisões desta revisão prevalecem sobre as notas do antigo T02 (`Tickets/_arquivo/T02-NOTAS-MODELAGEM-2026-11-20.md`) onde houver conflito: (1) etapa `E` sempre tem formulário (`ck_etapa_formulario`), inclusive no rascunho; (2) o processo tem resultado geral (`TP_RESULTADO`/`DS_RESULTADO`). Demais itens das notas serão avaliados na revisão. Documento passa a morar em `ArgousForms/banco/modelo-de-dados.md`. |
| 1.2.2 | 20/11/2026 | Contagem do concentrador decidida: liberação dinâmica (libera quando nenhuma etapa ativa ainda o alcança), com aviso ao gestor quando um ramo não chega. Pergunta removida da seção 7. |
| 1.2.3 | 20/11/2026 | Paralelo condicional decidido: novo `TP_ENCAMINHAMENTO = 'C'` (dispara se verdadeiro e continua a cadeia). Nova cadeia "Paralela condicional" (só `E` e `C`, ao menos um `E`). `TX_TESTE` obrigatório em `T`/`C`, proibido em `E`. Pergunta removida da seção 7. |
| 1.2.4 | 20/11/2026 | M-01 (a) e (c) e as regras de 4.1 escritos nos scripts oficiais (`estrutura/estrutura-processos.sql`, `regras/validar-processos.sql`) e em `ajustes/2026-11-20-adequar-fluxo-concentrador-resultado.sql`; testes em `testes/testar-fluxo-resultado.sql`. `TP_BLOCO` com `DEFAULT 'E'`. M-01 (b), prazo da etapa, ainda não entrou no CASE nem nos scripts. A liberação dinâmica do concentrador e o aviso ao gestor são do motor (aplicação), não do banco. |
| 1.2.5 | 20/11/2026 | Dúvidas do T02: (D2) texto fixo no motivo do negativo automático; (D3) `CD_OPCAO` em `PROCESSO_VARIAVEL_VALORES`, `VL_OPCAO` obsoleto (`estrutura` e `ajustes/2026-11-20-adequar-cd-opcao.sql`). |
| 1.3 | 20/11/2026 | M-03 (número do processo), M-01 (b) (prazo da etapa) e M-13 (prazo do parecer) decididos e escritos nos scripts oficiais e em `ajustes/2026-11-20-adequar-numero-prazo.sql`; testes em `testes/testar-numero-prazo.sql`. |
| 1.3.1 | 20/11/2026 | M-06 (a) decidido: hierarquia por `GRUPOS.ID_GRUPO_SUPERIOR` opcional (no máximo um superior, sem ciclos, sem desativar grupo com subordinados ativos); `GRUPO_RELACOES` descartada, características de grupo como tags. M-06 (b) tags de sistema em discussão. |
| 1.3.2 | 20/11/2026 | M-06 (b): tags de sistema decididas (`departamento`, `lotacao`, `gestor`, `substituto`, `supervisor`); lotação única por pessoa define `PROCESSOS.ID_GRUPO_ORIGEM`. Diretriz: o modelo deve servir a qualquer tipo de empresa. `SN_RESTRITA` só como aviso de cuidado (sem controle de visibilidade na v1). |
| 1.4 | 23/11/2026 | Base real sincronizada com os scripts oficiais (`ajustes/2026-11-23-sincronizar-base-com-oficial.sql`). `VL_OPCAO` removido. Formulários: scripts ao abrir/fechar; por campo no formulário: scripts on focus/change/blur, nome alternativo e texto de ajuda. Múltipla escolha (C) com `PROCESSO_VARIAVEL_OPCOES`; `CD_OPCAO` só em opção única. |
| 1.5 | 23/11/2026 | M-05: etapa sem ninguém para executar vai para o gestor do processo, com alerta ao gestor e aos administradores (substitui `TP_SEM_DESTINATARIO`), com indicador preventivo nas telas de cadastro; diretriz KISS; escada por tempo responsável → substituto → gestor (substituto recebe o mesmo prazo; acionar acrescenta, não move; ações do gestor; notificações). M-06: tag `substituto` mantida com novo significado. M-07 descartado (sem cadastro de ausências). Novo M-15 (atendimento externo, a desenhar). Novo M-16 (pessoas × usuários, convite, e-mail e celular institucionais, confirmação de troca, aviso por webhook). Pergunta aberta 2 respondida. |
| 1.5.1 | 23/11/2026 | M-06 (a): só departamentos têm superior (e o superior também é departamento); demais grupos ficam sem superior. Telas de cadastro desenhadas no canvas (página 7 · Organização e acessos). |
| 1.5.2 | 23/11/2026 | M-16: e-mail obrigatório (celular é canal adicional); P-06 corrigido (nome e nascimento só em `PESSOAS`); estrutura proposta para o CASE. |
| 1.5.3 | 23/11/2026 | M-16: meu perfil — foto em `PESSOAS.ID_FOTO` (armazenamento de arquivos, fora de Documentos); trocar a senha encerra as outras conexões; encerrar conexão desfaz a confiança no dispositivo. |
| 1.6 | 23/11/2026 | M-06 e M-16 escritos nos scripts oficiais a partir do DDL do CASE: `estrutura-inicial.sql` e `estrutura-processos.sql` (colunas, `LotacaoUnicaPorUsuario`), `regras/validar-organizacao.sql` (novo), tags de sistema em `regras/validar-alteracao-tags.sql`, `definir_grupo_origem` em `regras/validar-processos.sql`, `cargas/carga-tags-sistema.sql` (novo), `ajustes/2026-11-23-adequar-organizacao-usuarios.sql` e `testes/testar-organizacao.sql` (24 casos). Foto: `PESSOAS.ID_FOTO`, sem FK. `PESSOAS.DT_NASCIMENTO` passa a `Date`. |
| 1.7 | 24/11/2026 | M-05 "quem executa" decidido: `TP_REFERENCIA` (F fixo, O grupo de origem, I quem iniciou, E executor de etapa) com `ID_ETAPA_REFERENCIA`, `TP_PAPEL` (responsável/substituto), `PROCESSO_ETAPAS.DT_LIMITE_SUBSTITUTO`; sempre fila, primeiro que assume é o responsável (`TP_MULTIPLOS` sai); devolver à fila pelo próprio responsável; domínio de `TP_FIM`; ações do gestor do processo sem restrição (devolver, transferir para pessoa ou grupo, assumir) na nova `PROCESSO_ETAPA_ACOES_GESTOR`; gestores elegíveis sem grupo de origem por ora. Autoaprovação permitida (`TP_AUTOAPROVACAO` sai). |
| 1.8 | 24/11/2026 | M-05 escrito nos scripts oficiais a partir do DDL do CASE (estrutura, regras, ajuste `2026-11-24-adequar-quem-executa.sql`, 40 testes). Ajustes: "grupo de origem" sem tag vale para todo o grupo; coluna do grupo na ação do gestor é `ID_GRUPO`; publicação exige responsável em cada etapa; política de destinatários não nominais aceita O, I e E. |
| 1.9 | 24/11/2026 | M-01 (a2): decisão sem nome; rótulo opcional por ramo em `ENCAMINHAMENTOS.DS_ROTULO` (a modelar no CASE). M-02: sem blocos "Gerar documento" e "Notificar" no fluxo (confirmado pelo Carlos). |
| 1.10 | 04/12/2026 | M-01 (a2/a3) revisto (Carlos): nada se move sozinho; losango e Fim com posição própria (Em paralelo é moldura calculada); "Conclusão" incorporada ao Fim; um losango por teste `T`, com saídas Sim e Não, encadeados; tamanho da etapa e tamanho único do losango por fluxo. Sete colunas novas (aguardando o DDL do CASE). |
| 1.11 | 05/12/2026 | M-04 decidido: `FORMULARIO_ELEMENTOS` (seção, texto de orientação, divisor) com ordem compartilhada com os campos; `TP_ACESSO` só E/L; condição de exibição por script; scripts do campo por formulário; origem do valor fora do editor por ora (integração a priorizar). |
| 1.12 | 06/12/2026 | M-01: rótulo Início (`PROTOCOLO_VERSOES.ID_ETAPA_INICIAL`, posição própria); rascunho aceita etapas soltas e condição vazia; publicação exige Início ligado, todas as etapas alcançáveis e condições preenchidas; a regra de quem abre o processo (M-05) usa a etapa do Início. |
| 1.13 | 07/12/2026 | M-01: Fim é um marcador colocado pelo modelador (posição de Fim na etapa; vazia = sem Fim); Fins na mesma posição aparecem como um só; publicação recusa etapa sem saída e sem Fim. Exclusão de elementos (T16). |
| 1.14 | 09/12/2026 | M-01: ligação sem destino no rascunho (`ENCAMINHAMENTOS.ID_PROXIMA_ETAPA` opcional), para o losango existir sem saídas; publicação exige destino. Excluir ligação nunca cria outra. |
| 1.15 | 10/12/2026 | M-01: cantos do losango (`TP_LADO_ENTRADA`, `TP_LADO_SIM`, `TP_LADO_NAO` em `ENCAMINHAMENTOS`; C, D, B, E; juntos e distintos, só em T; nulos = padrão entrada C, Sim E, Não D). |
| 1.16 | 10/12/2026 | M-01: visão do fluxo gravada no modelo (`VL_ZOOM`, `NR_VISAO_X/Y`; gravável também na versão publicada) e tipo de ligação do modelo (`TP_LIGACAO`: O ângulos retos, R reta, C curva). |
| 1.17 | 12/12/2026 | M-17 proposto: documentos a partir de modelos existentes (PDF com campos, PDF chapado, Word); marcador único `{{CD_VARIAVEL}}`; verificações de publicação comuns aos três tipos. |
| 1.18 | 12/12/2026 | M-17 decidido e no banco (PDF: `DS_CAMPO_PDF`, espaço sem campo no rascunho; Word: `PROTOCOLO_DOCUMENTO_DOCX`, `PROTOCOLO_DOCUMENTO_DOCX_CAMPOS`; `TP_MODELO` H/P/W). M-01: lados da etapa (`PROTOCOLOS_ETAPAS.TP_LADO_ENTRADA`, `TP_LADO_SAIDA`). |
| 1.19 | 14/12/2026 | Integração com o ERP (MVP): consulta = código + uma chave → JSON; cache em `Cadastro.INTEGRACAO_CACHE` (PostgreSQL, antes MongoDB), validade definida pelo ERP; campo preenchido pelo ERP configurado em `JS_DEFINICAO`. |
| 1.20 | 15/12/2026 | M-04: container no formulário (`FORMULARIO_ELEMENTOS` tipo C com `TP_DIVISAO`; `FORMULARIO_VARIAVEIS.ID_ELEMENTO_PAI` e `TP_LADO`, `NR_ORDEM` nulo no container). Painel e Texto são os nomes na tela para S e T. |
| 1.21 | 22/12/2026 | M-18 proposto: condição simples no campo do formulário, formato de data da empresa, anexos juntados ao documento, assinatura (perfil, previstas no modelo, etapa que assina, espaço, registro com hash e carimbo OpenTimestamps), código de verificação do documento, código estável da etapa (`CD_ETAPA`). Regra: autor do Protocolo não acessa dados dos processos. |
| 1.22 | 23/12/2026 | M-18 aprovado e conferido com o CASE: `PESSOAS_ASSINATURAS` por pessoa; `PROCESSO_ASSINATURAS` com `ID_PESSOA`, extenso e rubrica; `CD_ETAPA` NOT NULL com geração pelo título. Scripts oficiais, `ajustes/2026-12-23-adequar-form1173.sql` e `testes/testar-form1173.sql` (57/57). |
| 1.23 | 28/12/2026 | M-18 / T45: decisões de invalidação (etapa e posteriores) com notificação, via provisória, documento final guardado, LGPD na página de registro e verificação pública (validar cópia; baixar só gestores). Sem mudança no banco. |
| 1.24 | 29/12/2026 | M-19 proposto: direcionamento da etapa (`PROTOCOLO_ETAPA_DESTINATARIOS.JS_CONDICAO`, publicação exige campo obrigatório antes em todos os caminhos), operadores = != > >= < <= na condição, devolver (`TP_FIM` V, `TP_MOVIMENTO` E/V/R), liberar (nome do antigo "devolver à fila"), suspender (`PROCESSOS.TP_SITUACAO` S, `PROCESSO_SUSPENSOES`). Ajuste `2026-12-29-adequar-direcionamento-devolucao.sql`; testes 56/56. |
| 1.25 | 30/12/2026 | M-19 aprovado e conferido com o CASE (correções: `PROCESSOS.TP_RESULTADO` aceita S; check de `DS_OBSERVACOES` só em V). Ajuste aplicado na base; `testar-direcionamento-devolucao.sql` 56/56 e `testar-form1173.sql` 57/57 na base do Carlos. |
| 1.26 | 31/12/2026 | M-19, dúvidas D1/D2 do Charlie (T50), sem mudança de tabela: prorrogação mantém `PROCESSO_ETAPAS.DT_LIMITE_SUBSTITUTO` quando os dois prazos andam o mesmo intervalo; datas de `PROCESSO_SUSPENSOES` (`DT_SUSPENSAO`, `DT_DESFECHO`) gravadas em milissegundos. Ajuste `2026-12-31-prorrogacao-e-datas-suspensao.sql`, aplicado na base em 31/12/2026. |
