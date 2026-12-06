# Banco de dados do ArgousForms

## Organização da pasta (reorganizada em 20/11/2026)

**Manutenção:** os arquivos desta pasta são escritos e mantidos pelo Claude, em acordo com o gestor. Outros agentes leem, mas não alteram; pedidos de mudança no banco seguem por ticket (`/Tickets`).

| Pasta | Conteúdo | Executar? |
|---|---|---|
| `estrutura/` | Scripts executáveis que criam os schemas do zero: `estrutura-inicial` (Cadastro), `estrutura-docs` (Docs), `estrutura-processos` (Processos), `estrutura-notificacoes` (Notificacoes). | Sim, para banco novo |
| `regras/` | Funções, triggers e restrições que o CASE não guarda (`validar-*.sql`). | Sim, depois da estrutura |
| `cargas/` | Dados iniciais e de teste. | Sim, depois das regras |
| `testes/` | Testes de integridade; terminam em `ROLLBACK`. | Quando necessário |
| `ajustes/` | Scripts que levaram a base existente de uma versão a outra, nomeados `AAAA-MM-DD-objetivo.sql`. Índice e situação em `ajustes/LEIA-ME.md`. | Não, em banco novo |
| `exportados-case/` | DDLs originais exportados pelo CASE, preservados como histórico. | **Nunca** |
| `exportados-banco/` | `pg_dump --schema-only` da base real, datados, para comparar a base com os scripts oficiais. Só estrutura, sem dados. | **Nunca** |
| `ferramentas/` | `preprocessar_ddl.py`. | — |
| `DDL.md` | Diferenças a preservar em relação aos exports do CASE e pendências de regras. | — |
| `modelo-de-dados.md` | Avaliação do modelo e plano de evolução (decisões numeradas M-xx, P-xx). | — |

**Banco novo, ordem de execução** (proprietário dos schemas, distinto de `carlos`):
`estrutura/estrutura-inicial.sql` → `estrutura/estrutura-docs.sql` → `regras/validar-pais-identificacao.sql` → `regras/validar-aplicacoes-tags.sql` → `regras/validar-alteracao-tags.sql` → `cargas/carga-manual-teste.sql` → `cargas/carga-manual-tipos-identificacao.sql` → `regras/validar-papeis-perfis.sql` → `estrutura/estrutura-processos.sql` → `estrutura/estrutura-notificacoes.sql` → `regras/validar-processos.sql` → `regras/validar-vinculos-organizacao.sql` → `regras/validar-organizacao.sql` → `cargas/carga-tags-sistema.sql`. Depois da instituição e do primeiro administrador: `cargas/carga-manual-raiz-2026-10-15.sql`.
Essa sequência foi executada do zero em PostgreSQL 16 em 23/11/2026, seguida de `testes/testar-organizacao.sql`, `testes/testar-quem-executa.sql` (24/11), `testes/testar-opcoes.sql`, `testes/testar-fluxo-resultado.sql` e `testes/testar-numero-prazo.sql` (todos os casos "ok"). Os testes rodam em qualquer cliente (psql ou DBeaver, como script).

Este diretório reunirá os scripts SQL do ArgousForms, incluindo a criação das tabelas e as regras implementadas por restrições, funções e triggers. Os scripts deverão identificar claramente a versão da estrutura a que pertencem e a ordem em que devem ser executados.

`exportados-case/estrutura-exportada-2026-10-13.sql` e `exportados-case/estrutura-exportada-docs-2026-10-15.sql` preservam os DDLs recebidos do modelador e **não devem ser executados diretamente**. `ferramentas/preprocessar_ddl.py` qualifica os nomes pelos esquemas declarados nas classes `@Table` do JAR de fontes e reorganiza os `DROP TABLE` pelas chaves estrangeiras declaradas nos exports. Os resultados executáveis estão em `estrutura/estrutura-inicial.sql` (`Cadastro`) e `estrutura/estrutura-docs.sql` (`Docs`, resolvido como `docs` pelo PostgreSQL). A indicação "PostgreSQL 7" nos cabeçalhos veio do gerador; não expressa a versão mínima compatível com o DDL.

Os exports datados acima são anteriores a ajustes já feitos nos scripts executáveis. **Não rode novamente o pré-processador com esses exports antigos**, pois ele desfaria os ajustes. As diferenças a preservar e os complementos de futuros exports estão em [DDL.md](DDL.md). Quando houver um novo export do modelador, os comandos abaixo voltarão a gerar os scripts executáveis:

O DDL completo recebido em 05/11/2026 acrescentou `Cadastro.RECURSOS_INSTITUICAO`, `Processos.PROTOCOLO_RECURSOS` e `Cadastro.INSTITUICAO.ID_PASTA`. Os scripts de estrutura foram atualizados sem os marcadores `AUTO` do CASE. Na base existente, o gestor já aplicou `ajustes/2026-11-05-adequar-recursos.sql`. Depois da correção dos nomes da chave e do índice no CASE, aplicar `ajustes/2026-11-05-renomear-chave-recurso-protocolo.sql` para alinhar a base ao modelo novo, preservando os registros.

Para habilitar a manutenção dos recursos da instituição na base existente, aplicar `ajustes/2026-11-05-ajuste-administrador-instituicao.sql` como proprietário do esquema Cadastro. O papel passa a integrar o perfil `ADMINISTRADOR`. A aplicação não executa esses scripts automaticamente.

```sh
python3 banco/ferramentas/preprocessar_ddl.py banco/exportados-case/estrutura-exportada-docs-2026-10-15.sql banco/estrutura/estrutura-docs.sql --sources-jar ~/.m2/repository/br/com/quatro/argous-forms/0.0.1/argous-forms-0.0.1-sources.jar
python3 banco/ferramentas/preprocessar_ddl.py banco/exportados-case/estrutura-exportada-2026-10-13.sql banco/estrutura/estrutura-inicial.sql --sources-jar ~/.m2/repository/br/com/quatro/argous-forms/0.0.1/argous-forms-0.0.1-sources.jar --drop-before banco/estrutura/estrutura-docs.sql
```

Para criar um banco vazio manualmente, executar nesta ordem. Os scripts de estrutura não são migrações e não devem ser usados para atualizar a instalação existente, especialmente depois que `Processos` passa a referenciar `Cadastro` e `Docs`:

1. `estrutura/estrutura-inicial.sql`: remove primeiro as tabelas de `docs` que dependem de `Cadastro` e recria as 25 tabelas de `Cadastro`; apaga os dados anteriores. Ao final, concede a `carlos` acesso ao esquema, leitura e escrita nas tabelas e uso das sequências.
2. `estrutura/estrutura-docs.sql`: recria as 11 tabelas de `docs` e suas chaves estrangeiras para `Cadastro`; concede a `carlos` os mesmos privilégios de dados no novo esquema. Com `INSTITUICAO.ID_PASTA` e os recursos referenciando `Docs`, não deve ser reaplicado isoladamente à base existente; use os scripts de adequação.
3. `regras/validar-pais-identificacao.sql`: instala as triggers que impedem divergência entre o país da identificação e o país do tipo escolhido, inclusive em alterações posteriores do tipo.
4. `regras/validar-aplicacoes-tags.sql`: exige que uma tag seja aplicável a grupo, usuário ou vínculo, permitindo qualquer combinação dessas opções. Em um banco já criado, executar o script manualmente; tags existentes com as três opções falsas precisam ser corrigidas antes.
5. `regras/validar-alteracao-tags.sql`: impede a alteração do código da tag e a remoção de uma aplicação enquanto existirem vínculos ativos correspondentes. Também exige que vínculos de grupo criados ou reativados usem uma tag ativa e habilitada para grupos. Pode ser aplicado manualmente ao banco de desenvolvimento já criado; o script pode ser repetido para atualizar as funções e triggers.
6. `cargas/carga-manual-teste.sql`: carrega os 40 países definidos, a origem local de login e os papéis, perfis e vínculos padrão. É uma carga única para tabelas vazias; **não executar também** `perfis-papeis-iniciais.sql`.
7. `cargas/carga-manual-tipos-identificacao.sql`: carrega os tipos de identificação selecionados, inclusive SSN dos Estados Unidos, TFN da Austrália e SIN do Canadá. Exige `Cadastro.TIPOS_IDENTIFICACAO` vazia e os países previamente carregados. As expressões regulares verificam apenas o formato, não a emissão nem a validade do documento.
8. `regras/validar-papeis-perfis.sql`: depois de carregar os papéis e perfis padrão, protege seus códigos, situação, composição e exclusão. Preserva o histórico de atribuições e impede exclusão física de papéis e perfis já utilizados. Pode ser aplicado manualmente ao banco de desenvolvimento já carregado, pelo proprietário do esquema; não é executado pela aplicação.
9. Depois de criar o registro da instituição e o primeiro administrador, executar `cargas/carga-manual-raiz-2026-10-15.sql`, substituindo o UUID indicado se o responsável pela instalação for outro usuário. A carga cria a RAIZ e sua primeira nomeação de gestor; a instalação automática futura fará essas gravações na transação inicial.

No banco de desenvolvimento **já inicializado**, preservar os usuários. Se as tabelas `Docs` ainda não existirem, criar somente esse esquema com `estrutura/estrutura-docs.sql` antes dos ajustes; esse script recria as tabelas de `Docs` e apaga eventuais dados já existentes nelas. Com `Docs.PASTAS` disponível, executar, nesta ordem, como proprietário dos esquemas: `ajustes/2026-10-15-adequar-estrutura-documentos.sql` e `ajustes/2026-10-15-ajuste-gestao-documentos.sql`. O segundo script inclui `GESTAO_DOCUMENTOS` no perfil padrão `ADMINISTRADOR` e suspende a trigger de composição apenas durante essa alteração, na mesma transação. Depois, executar `cargas/carga-manual-raiz-2026-10-15.sql` para a carga da RAIZ. Nenhum desses scripts foi aplicado ao banco por esta tarefa.

O limite padrão do banco é 33.554.432 bytes, sempre positivo. Para uma instalação de produção, 104.857.600 bytes é um valor razoável; a escolha concreta deve ser gravada no registro da instituição. Não recarregar `cargas/carga-manual-teste.sql` em banco que já tenha os catálogos preenchidos.

O banco de desenvolvimento que recebeu a carga antiga e ainda não recebeu o ajuste de papéis deve executar somente `ajustes/2026-10-12-ajuste-papeis-perfis.sql` para esta atualização. Esse script não recria tabelas nem recarrega os países; preserva os registros existentes e atribui `ESSENCIAL` a todos os usuários já cadastrados. Sua execução permanece manual, com o papel proprietário do esquema. Se o ajuste anterior já tiver sido executado com o nome antigo, o gestor renomeará manualmente esse perfil no banco, preservando seus vínculos.

A carga de teste não cria a instituição nem o primeiro administrador. Os tipos de identificação são carregados pelo script separado, para execução manual; o procedimento para a instalação automática ainda precisa ser definido. `CD_IDIOMA`, `CD_MOEDA`, `CD_TELEFONE` e `DS_CAPITAL` registram um valor principal para teste, não todas as opções de países multilíngues, multimoeda ou com mais de uma capital. A lista dos países segue os [35 Estados independentes das Américas da OEA](https://www.oas.org/ext/en/main/oas/member-states) e os cinco países adicionais aprovados. Códigos de país, moeda e telefone podem ser conferidos, respectivamente, nas referências da [ISO](https://www.iso.org/iso-3166-country-codes.html), do [Unicode CLDR](https://unicode.org/cldr/charts/48/supplemental/detailed_territory_currency_information.html) e da [UIT](https://www.itu.int/ITU-T/inr/nnp/index.html).

Os scripts de validação das tags não foram executados nesta etapa.

O DDL deve ser executado por um papel proprietário distinto de `carlos`. Os `GRANT`s não removem os poderes de um proprietário nem de um superusuário. As permissões padrão no fim de cada estrutura só alcançam tabelas e sequências criadas futuramente pelo mesmo papel que executou o DDL; se outro papel criar objetos em uma atualização, ele deverá configurar suas próprias permissões padrão ou conceder acesso aos objetos novos. `carlos` não recebe `CREATE` nos esquemas, `TRIGGER` nas tabelas nem privilégios para modificar objetos de estrutura.

No futuro, instalações em produção precisarão aplicar alterações de estrutura e de regras automaticamente, em ordem, sem perder dados. O mecanismo de migração, seu controle de versões e sua integração à instalação ainda serão definidos; não estão implementados nesta etapa. Até lá, não tratar a recriação destrutiva como procedimento de atualização de uma instalação em produção.
