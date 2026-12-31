-- Estrutura inicial do schema Processos. Executar uma vez, após Cadastro e Docs.

-- Não remove nem altera os dados existentes desses schemas.

BEGIN;

CREATE SCHEMA IF NOT EXISTS Processos;



CREATE TABLE Processos.PROTOCOLOS
(
	ID_PROTOCOLO UUID   NOT NULL,
	ID_USUARIO_CRIADOR UUID   NOT NULL,
	DS_TITULO Varchar(255) NOT NULL,
	DS_DESCRICAO Text NULL ,
	DT_INCLUSAO Timestamp NOT NULL,
	SN_ATIVO Boolean NOT NULL,
	ID_PASTA UUID   NULL,
	CD_PREFIXO Varchar(6) NULL Check (CD_PREFIXO IS NULL OR CD_PREFIXO ~ '^[A-Z0-9]{2,6}$'),
	TP_SEQUENCIA Char(1) NOT NULL Default 'A' Check (TP_SEQUENCIA IN ('A', 'C')),
 primary key (ID_PROTOCOLO)
);

COMMENT ON COLUMN Processos.PROTOCOLOS.CD_PREFIXO IS 'Prefixo do número dos processos (ex.: AUT). Obrigatório para publicar; único entre todos os protocolos, ativos ou não.';
COMMENT ON COLUMN Processos.PROTOCOLOS.TP_SEQUENCIA IS 'A: anual (AUT-2026-000131); C: contínua (AUT-000131).';

-- M-03: último número emitido por protocolo e ano (NR_ANO = 0 na sequência contínua). Incremento atômico em Processos.numerar_processo().
CREATE TABLE Processos.PROTOCOLO_SEQUENCIAS
(
	ID_PROTOCOLO UUID   NOT NULL,
	NR_ANO Smallint NOT NULL Check (NR_ANO >= 0),
	NR_ULTIMO Integer NOT NULL Check (NR_ULTIMO > 0),
 primary key (ID_PROTOCOLO,NR_ANO)
);

CREATE TABLE Processos.PROTOCOLO_RECURSOS
(
	ID_PROTOCOLO_RECURSO UUID NOT NULL,
	ID_PROTOCOLO UUID NOT NULL,
	ID_ARQUIVO_VERSAO UUID NOT NULL,
	CD_RECURSO Varchar(40) NOT NULL,
 primary key (ID_PROTOCOLO_RECURSO)
);

CREATE UNIQUE INDEX CodigoDoRecursoNoProtocolo ON Processos.PROTOCOLO_RECURSOS (ID_PROTOCOLO, CD_RECURSO);

CREATE TABLE Processos.PROTOCOLO_VERSOES
(
	ID_PROTOCOLO_VERSAO UUID   NOT NULL,
	ID_PROTOCOLO UUID   NOT NULL,
	NR_VERSAO Smallint NOT NULL,
	TP_SITUACAO Char(1) NOT NULL,
	ID_USUARIO_ABRIU UUID   NOT NULL,
	ID_USUARIO_RESPONSAVEL UUID   NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_ALTERACAO Timestamp NOT NULL,
	SN_PERMITE_CONVIDADOS Boolean NOT NULL,
	ID_USUARIO_PUBLICOU UUID   NULL ,
	DT_PUBLICACAO Timestamp NULL ,
	DS_TITULO Varchar(255) NOT NULL,
	DS_DESCRICAO Text NULL ,
	SN_GESTOR_FINALIZA Boolean NOT NULL,
	TX_SCRIPT_INICIALIZACAO Text NULL ,
	TX_SCRIPT_FINALIZACAO Text NULL ,
	VL_TAMANHO_DECISAO Smallint NULL CONSTRAINT ck_versao_tamanho_decisao CHECK (VL_TAMANHO_DECISAO IS NULL OR VL_TAMANHO_DECISAO >= 48),
	ID_ETAPA_INICIAL UUID NULL ,
	NR_POSICAO_INICIO_X Integer NULL ,
	NR_POSICAO_INICIO_Y Integer NULL ,
	CONSTRAINT ck_versao_posicao_inicio CHECK ((NR_POSICAO_INICIO_X IS NULL) = (NR_POSICAO_INICIO_Y IS NULL)),
	VL_ZOOM Numeric(4,2) NULL ,
	NR_VISAO_X Integer NULL ,
	NR_VISAO_Y Integer NULL ,
	CONSTRAINT ck_versao_visao CHECK ((VL_ZOOM IS NULL AND NR_VISAO_X IS NULL AND NR_VISAO_Y IS NULL) OR (VL_ZOOM IS NOT NULL AND NR_VISAO_X IS NOT NULL AND NR_VISAO_Y IS NOT NULL AND VL_ZOOM > 0)),
	TP_LIGACAO Char(1) NOT NULL DEFAULT 'O' CONSTRAINT ck_versao_ligacao CHECK (TP_LIGACAO IN ('O', 'R', 'C')),
    CONSTRAINT ck_protocolo_versao_publicacao CHECK ((NR_VERSAO = -1 AND TP_SITUACAO = 'R' AND ID_USUARIO_PUBLICOU IS NULL AND DT_PUBLICACAO IS NULL) OR (NR_VERSAO > 0 AND TP_SITUACAO = 'P' AND ID_USUARIO_PUBLICOU IS NOT NULL AND DT_PUBLICACAO IS NOT NULL)),
 primary key (ID_PROTOCOLO_VERSAO)
);

CREATE TABLE Processos.FORMULARIOS
(
	ID_FORMULARIO UUID   NOT NULL,
	ID_PROTOCOLO_VERSAO UUID   NOT NULL,
	DS_TITULO Varchar(255) NOT NULL,
	DS_DESCRICAO Text NULL ,
	DT_INCLUSAO Timestamp NOT NULL,
	TX_SCRIPT_AO_ABRIR Text NULL ,
	TX_SCRIPT_AO_FECHAR Text NULL ,
 primary key (ID_FORMULARIO)
);

COMMENT ON COLUMN Processos.PROTOCOLO_VERSOES.ID_ETAPA_INICIAL IS 'M-01: etapa apontada pelo rótulo Início (onde o processo começa). Opcional no rascunho; obrigatória na publicação.';
COMMENT ON COLUMN Processos.PROTOCOLO_VERSOES.NR_POSICAO_INICIO_X IS 'M-01: posição do rótulo Início no fluxo.';
COMMENT ON COLUMN Processos.PROTOCOLO_VERSOES.VL_ZOOM IS 'M-01 (T17): visão do fluxo gravada no modelo: zoom (1,00 = 100%) e deslocamento NR_VISAO_X/Y. Os três juntos; nulos = ajustar à tela. Pode ser gravada também em versão publicada.';
COMMENT ON COLUMN Processos.PROTOCOLO_VERSOES.TP_LIGACAO IS 'M-01 (T17): desenho das ligações do modelo: O ângulos retos (padrão), R linha reta, C curva.';
COMMENT ON COLUMN Processos.PROTOCOLO_VERSOES.VL_TAMANHO_DECISAO IS 'M-01 (a3): tamanho, em px, de todos os losangos de decisão deste fluxo (mínimo 48). Nulo: padrão do editor (72).';

COMMENT ON COLUMN Processos.FORMULARIOS.TX_SCRIPT_AO_ABRIR IS 'Script executado a cada abertura do formulário (distinto do script de inicialização da etapa, que roda uma vez por passagem).';
COMMENT ON COLUMN Processos.FORMULARIOS.TX_SCRIPT_AO_FECHAR IS 'Script executado a cada fechamento do formulário.';

CREATE TABLE Processos.PROTOCOLOS_ETAPAS
(
	ID_PROTOCOLO_ETAPA UUID   NOT NULL,
	ID_PROTOCOLO_VERSAO UUID   NOT NULL,
	TP_BLOCO Char(1) NOT NULL Default 'E' Check (TP_BLOCO IN ('E', 'J')),
	ID_FORMULARIO UUID   NULL,
	DS_TITULO Varchar(255) NOT NULL,
	DS_OBSERVACOES Text NULL ,
	NR_POSICAO_X Integer NOT NULL,
	NR_POSICAO_Y Integer NOT NULL,
	TX_SCRIPT_INICIALIZACAO Text NULL ,
	TX_SCRIPT_FINALIZACAO Text NULL ,
	ID_ENCAMINHAMENTO UUID   NULL ,
	JS_GERACAO_DOCUMENTOS JSONB NULL ,
	TP_RESULTADO_PADRAO Char(1) NULL Check (TP_RESULTADO_PADRAO IS NULL OR TP_RESULTADO_PADRAO IN ('P', 'N')),
	NR_PRAZO Smallint NULL Check (NR_PRAZO IS NULL OR NR_PRAZO > 0),
	TP_UNIDADE_PRAZO Char(1) NULL Check (TP_UNIDADE_PRAZO IS NULL OR TP_UNIDADE_PRAZO IN ('U', 'C', 'H')),
	VL_LARGURA Smallint NULL CONSTRAINT ck_etapa_largura CHECK (VL_LARGURA IS NULL OR VL_LARGURA >= 120),
	VL_ALTURA Smallint NULL CONSTRAINT ck_etapa_altura CHECK (VL_ALTURA IS NULL OR VL_ALTURA >= 48),
	NR_POSICAO_FIM_X Integer NULL ,
	NR_POSICAO_FIM_Y Integer NULL ,
 primary key (ID_PROTOCOLO_ETAPA),
	-- M-01 (a3): largura e altura juntas; posição do Fim com X e Y juntos.
	CONSTRAINT ck_etapa_tamanho CHECK ((VL_LARGURA IS NULL) = (VL_ALTURA IS NULL)),
	CONSTRAINT ck_etapa_posicao_fim CHECK ((NR_POSICAO_FIM_X IS NULL) = (NR_POSICAO_FIM_Y IS NULL)),
	TP_LADO_ENTRADA Char(1) NULL ,
	TP_LADO_SAIDA Char(1) NULL ,
	CD_ETAPA Varchar(40) NOT NULL CONSTRAINT ck_etapa_codigo CHECK (CD_ETAPA ~ '^[a-z][a-z0-9_]{0,39}$'),
	CONSTRAINT ck_etapa_lados CHECK ((TP_LADO_ENTRADA IS NULL AND TP_LADO_SAIDA IS NULL) OR (TP_BLOCO = 'E' AND TP_LADO_ENTRADA IS NOT NULL AND TP_LADO_SAIDA IS NOT NULL AND TP_LADO_ENTRADA IN ('C','D','B','E') AND TP_LADO_SAIDA IN ('C','D','B','E') AND TP_LADO_ENTRADA <> TP_LADO_SAIDA)),
	-- M-01 (b): prazo e unidade juntos; concentrador não tem prazo.
	CONSTRAINT ck_etapa_prazo CHECK ((NR_PRAZO IS NULL) = (TP_UNIDADE_PRAZO IS NULL) AND (TP_BLOCO = 'E' OR NR_PRAZO IS NULL)),
	-- M-01: etapa (E) tem formulário; concentrador (J) não tem formulário, documento nem resultado padrão.
	CONSTRAINT ck_etapa_formulario CHECK ((TP_BLOCO = 'E') = (ID_FORMULARIO IS NOT NULL)),
	CONSTRAINT ck_concentrador CHECK (TP_BLOCO = 'E' OR (JS_GERACAO_DOCUMENTOS IS NULL AND TP_RESULTADO_PADRAO IS NULL))
);

COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.VL_LARGURA IS 'M-01 (a3): largura do bloco no fluxo, em px (mínimo 120). Nulo: tamanho padrão do editor. O concentrador tem tamanho fixo.';
COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.VL_ALTURA IS 'M-01 (a3): altura do bloco no fluxo, em px (mínimo 48). Preenchida junto com VL_LARGURA.';
COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.NR_POSICAO_FIM_X IS 'M-01 (a3): posição do ícone de Fim desta etapa final no fluxo. Nulo: o editor sugere uma posição uma vez e grava. Mover a etapa não move o Fim.';
COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.TP_BLOCO IS 'E: etapa (formulário e ação humana); J: concentrador (junção de ramos paralelos, sem formulário nem destinatários).';
COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.TP_UNIDADE_PRAZO IS 'U: dias úteis (segunda a sexta, ainda sem feriados), vence no fim do dia; C: dias corridos, vence no fim do dia; H: horas exatas. Fuso: Cadastro.INSTITUICAO.CD_FUSO_HORARIO.';
COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.TP_RESULTADO_PADRAO IS 'Resultado do Processo quando termina nesta etapa final: P positivo, N negativo. Obrigatório em toda etapa final na publicação.';

CREATE TABLE Processos.PROTOCOLO_VARIAVEIS
(
	ID_VARIAVEL UUID   NOT NULL,
	ID_PROTOCOLO UUID   NOT NULL,
	CD_VARIAVEL Varchar(100) NOT NULL,
	TP_DADO Char(1) NOT NULL,
	DS_DESCRICAO Text NULL ,
	DT_INCLUSAO Timestamp NOT NULL,
 primary key (ID_VARIAVEL)
);

CREATE TABLE Processos.PROTOCOLO_VARIAVEL_VERSOES
(
	ID_VARIAVEL_VERSAO UUID   NOT NULL,
	ID_VARIAVEL UUID   NOT NULL,
	NR_VERSAO Integer NOT NULL Check (NR_VERSAO > 0 ),
	DS_NOME Varchar(255) NOT NULL,
	JS_DEFINICAO JSONB NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
 primary key (ID_VARIAVEL_VERSAO)
);

CREATE TABLE Processos.PROTOCOLO_VERSAO_VARIAVEIS
(
	ID_PROTOCOLO_VERSAO UUID   NOT NULL,
	ID_VARIAVEL UUID NOT NULL,
	NR_VERSAO Integer NOT NULL,
 primary key (ID_PROTOCOLO_VERSAO,ID_VARIAVEL,NR_VERSAO)
);

CREATE TABLE Processos.FORMULARIO_VARIAVEIS
(
	ID_FORMULARIO UUID   NOT NULL,
	ID_VARIAVEL UUID   NOT NULL,
	TP_ACESSO Char(1) NOT NULL,
	NR_ORDEM Smallint NULL,
	SN_OBRIGATORIA Boolean NOT NULL,
	TP_APRESENTACAO Char(1) NOT NULL,
	TX_SCRIPT_ON_FOCUS Text NULL ,
	TX_SCRIPT_ON_CHANGE Text NULL ,
	TX_SCRIPT_ON_BLUR Text NULL ,
	DS_NOME_ALTERNATIVO Varchar(255) NULL ,
	DS_TEXTO_AJUDA Text NULL ,
	ID_ELEMENTO_PAI UUID NULL ,
	TP_LADO Char(1) NULL ,
	JS_CONDICAO JSONB NULL CONSTRAINT ck_formulario_condicao CHECK (JS_CONDICAO IS NULL OR jsonb_typeof(JS_CONDICAO) = 'object'),
 primary key (ID_FORMULARIO,ID_VARIAVEL),
	-- M-04 (15/12): campo solto tem ordem; campo num container (ID_ELEMENTO_PAI, FORMULARIO_ELEMENTOS tipo C) não tem ordem própria e diz o lado (E/D).
	CONSTRAINT ck_formulario_posicao CHECK ((ID_ELEMENTO_PAI IS NULL AND TP_LADO IS NULL AND NR_ORDEM IS NOT NULL)
	  OR (ID_ELEMENTO_PAI IS NOT NULL AND TP_LADO IS NOT NULL AND TP_LADO IN ('E', 'D') AND NR_ORDEM IS NULL)),
	-- M-04: E preenche (ou corrige) nesta etapa; L só exibe. Ordem compartilhada com FORMULARIO_ELEMENTOS.
	CONSTRAINT ck_formulario_acesso CHECK (TP_ACESSO IN ('E', 'L')),
	CONSTRAINT ck_formulario_ordem CHECK (NR_ORDEM > 0)
);

COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.TP_ACESSO IS 'M-04: E o campo é preenchido nesta etapa (se já tinha valor de etapa anterior, pode ser corrigido); L só exibe.';
COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.NR_ORDEM IS 'Posição no formulário, numa sequência única com FORMULARIO_ELEMENTOS (validada por trigger ao fim da transação).';

CREATE TABLE Processos.FORMULARIO_ELEMENTOS
(
	ID_ELEMENTO UUID NOT NULL,
	ID_FORMULARIO UUID NOT NULL,
	TP_ELEMENTO Char(1) NOT NULL CONSTRAINT ck_elemento_tipo CHECK (TP_ELEMENTO IN ('S', 'T', 'D', 'C')),
	NR_ORDEM Smallint NOT NULL CONSTRAINT ck_elemento_ordem CHECK (NR_ORDEM > 0),
	DS_TITULO Varchar(120) NULL ,
	TX_CONTEUDO Text NULL ,
	TP_DIVISAO Char(1) NULL ,
 primary key (ID_ELEMENTO),
	-- M-04: S painel (só título); T texto (só texto, sem formatação); D divisor (nada); C container (só a divisão: 1 = 1/3+2/3, 2 = 1/2+1/2, 3 = 2/3+1/3).
	CONSTRAINT ck_elemento_conteudo CHECK ((TP_ELEMENTO = 'S' AND BTRIM(COALESCE(DS_TITULO, '')) <> '' AND TX_CONTEUDO IS NULL AND TP_DIVISAO IS NULL)
	  OR (TP_ELEMENTO = 'T' AND BTRIM(COALESCE(TX_CONTEUDO, '')) <> '' AND DS_TITULO IS NULL AND TP_DIVISAO IS NULL)
	  OR (TP_ELEMENTO = 'D' AND DS_TITULO IS NULL AND TX_CONTEUDO IS NULL AND TP_DIVISAO IS NULL)
	  OR (TP_ELEMENTO = 'C' AND DS_TITULO IS NULL AND TX_CONTEUDO IS NULL AND TP_DIVISAO IS NOT NULL AND TP_DIVISAO IN ('1', '2', '3')))
);

CREATE INDEX ElementoPorOrdem ON Processos.FORMULARIO_ELEMENTOS (ID_FORMULARIO, NR_ORDEM);
CREATE UNIQUE INDEX CampoPorLadoContainer ON Processos.FORMULARIO_VARIAVEIS (ID_ELEMENTO_PAI, TP_LADO);

COMMENT ON TABLE Processos.FORMULARIO_ELEMENTOS IS 'M-04: itens visuais do formulário da etapa (título de seção, texto de orientação, divisor), intercalados com os campos pela ordem compartilhada com FORMULARIO_VARIAVEIS.';
COMMENT ON COLUMN Processos.FORMULARIO_ELEMENTOS.TP_ELEMENTO IS 'S painel (título de seção); T texto; D divisor; C container (uma linha com dois campos lado a lado).';
COMMENT ON COLUMN Processos.FORMULARIO_ELEMENTOS.TP_DIVISAO IS 'Só no container: 1 = 1/3 + 2/3; 2 = 1/2 + 1/2; 3 = 2/3 + 1/3.';
COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.ID_ELEMENTO_PAI IS 'Container (FORMULARIO_ELEMENTOS tipo C) em que o campo está; nulo = campo solto, com NR_ORDEM.';
COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.TP_LADO IS 'Lado do campo no container: E esquerda, D direita. Um campo por lado.';

COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.TX_SCRIPT_ON_CHANGE IS 'Script do campo neste formulário ao mudar o valor; pode controlar visibilidade e obrigatoriedade de outros campos. O backend reproduz o estado efetivo antes de aceitar os dados.';
COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.DS_NOME_ALTERNATIVO IS 'Rótulo do campo neste formulário, quando diferente do nome da variável.';

CREATE TABLE Processos.ENCAMINHAMENTOS
(
	ID_ENCAMINHAMENTO UUID   NOT NULL,
	ID_PROTOCOLO_VERSAO UUID   NOT NULL,
	TP_ENCAMINHAMENTO Char(1) NOT NULL,
	TX_TESTE Text NULL ,
	ID_PROXIMA_ETAPA UUID   NULL, -- vazio no rascunho = ligação sem destino; a publicação exige (T16)
	ID_PROXIMO_ENCAMINHAMENTO UUID   NULL ,
	DS_ROTULO Varchar(40) NULL CONSTRAINT ck_encaminhamento_rotulo CHECK (DS_ROTULO IS NULL OR BTRIM(DS_ROTULO) <> ''),
	NR_POSICAO_X Integer NULL ,
	NR_POSICAO_Y Integer NULL ,
	TP_LADO_ENTRADA Char(1) NULL ,
	TP_LADO_SIM Char(1) NULL ,
	TP_LADO_NAO Char(1) NULL ,
 primary key (ID_ENCAMINHAMENTO),
	-- T17: cantos da entrada e das saídas do losango; os três juntos e distintos, só em T.
	CONSTRAINT ck_encaminhamento_lados CHECK ((TP_LADO_ENTRADA IS NULL AND TP_LADO_SIM IS NULL AND TP_LADO_NAO IS NULL)
	  OR (TP_ENCAMINHAMENTO = 'T' AND TP_LADO_ENTRADA IS NOT NULL AND TP_LADO_SIM IS NOT NULL AND TP_LADO_NAO IS NOT NULL AND TP_LADO_ENTRADA IN ('C','D','B','E') AND TP_LADO_SIM IN ('C','D','B','E') AND TP_LADO_NAO IN ('C','D','B','E')
	      AND TP_LADO_ENTRADA <> TP_LADO_SIM AND TP_LADO_ENTRADA <> TP_LADO_NAO AND TP_LADO_SIM <> TP_LADO_NAO)),
	-- M-01 (a3): posição do losango, X e Y juntos, só em teste (T): cada T é um losango.
	CONSTRAINT ck_encaminhamento_posicao CHECK ((NR_POSICAO_X IS NULL) = (NR_POSICAO_Y IS NULL) AND (TP_ENCAMINHAMENTO = 'T' OR NR_POSICAO_X IS NULL)),
	-- E direto: sem teste. T teste (verdadeiro dispara e para a cadeia) e C condicional (verdadeiro dispara e continua): teste obrigatório.
	-- T/C: condição pode ficar vazia no rascunho; a publicação exige (validar_versao_protocolo).
	CONSTRAINT ck_encaminhamento_teste CHECK ((TP_ENCAMINHAMENTO = 'E' AND TX_TESTE IS NULL) OR TP_ENCAMINHAMENTO IN ('T', 'C'))
);

COMMENT ON COLUMN Processos.ENCAMINHAMENTOS.DS_ROTULO IS 'M-01 (a2): rótulo curto do ramo no fluxo ("Sim", "Não", "Acima de R$ 10 mil"). Opcional; sem rótulo, a tela mostra a condição encurtada. A decisão em si não tem nome.';
COMMENT ON COLUMN Processos.ENCAMINHAMENTOS.TP_LADO_ENTRADA IS 'M-01 (T17): canto do losango (C cima, D direita, B baixo, E esquerda) da entrada; TP_LADO_SIM e TP_LADO_NAO das saídas. Os três juntos, distintos, só em T. Nulos: padrão (entrada C, Sim E, Não D).';
COMMENT ON COLUMN Processos.ENCAMINHAMENTOS.NR_POSICAO_X IS 'M-01 (a3): posição do losango deste teste (T) no fluxo. Nulo: o editor sugere uma posição uma vez e grava. Só em T.';
COMMENT ON COLUMN Processos.ENCAMINHAMENTOS.TP_ENCAMINHAMENTO IS 'E direto (dispara e continua a cadeia); T teste (verdadeiro dispara e para; falso continua); C condicional (verdadeiro dispara e continua; falso continua sem disparar).';

CREATE TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS
(
	ID_ETAPA_DESTINATARIO UUID   NOT NULL,
	ID_PROTOCOLO_ETAPA UUID   NOT NULL,
	ID_USUARIO_SISTEMA UUID   NULL ,
	ID_GRUPO Integer NULL ,
	CD_TAG_GRUPO Varchar(30) NULL ,
	CD_TAG_USUARIO Varchar(30) NULL ,
	CD_TAG_VINCULO Varchar(30) NULL ,
	TP_REFERENCIA Char(1) NOT NULL DEFAULT 'F' CONSTRAINT ck_destinatario_referencia CHECK (TP_REFERENCIA IN ('F', 'O', 'I', 'E')),
	ID_ETAPA_REFERENCIA UUID NULL ,
	TP_PAPEL Char(1) NOT NULL DEFAULT 'R' CONSTRAINT ck_destinatario_papel CHECK (TP_PAPEL IN ('R', 'S')),
	JS_CONDICAO JSONB NULL CONSTRAINT ck_destinatario_condicao CHECK (JS_CONDICAO IS NULL OR jsonb_typeof(JS_CONDICAO) = 'object'),
 primary key (ID_ETAPA_DESTINATARIO)
);

COMMENT ON COLUMN Processos.PROTOCOLO_ETAPA_DESTINATARIOS.TP_REFERENCIA IS 'M-05: F fixo (pessoa, grupo e/ou tags); O grupo de origem do processo, opcionalmente filtrado por tag de usuário ou de vínculo; I quem iniciou o processo; E quem executou a etapa ID_ETAPA_REFERENCIA (última passagem concluída). Combinações validadas por Processos.validar_referencia_destinatario.';
COMMENT ON COLUMN Processos.PROTOCOLO_ETAPA_DESTINATARIOS.ID_ETAPA_REFERENCIA IS 'M-05: só para TP_REFERENCIA = E; etapa (de execução) da mesma versão do Protocolo.';
COMMENT ON COLUMN Processos.PROTOCOLO_ETAPA_DESTINATARIOS.JS_CONDICAO IS 'M-19: direcionamento. A regra vale só quando a condição é verdadeira, avaliada a cada chegada do processo à etapa com os valores daquele momento. Regras verdadeiras se somam; nenhuma verdadeira: a etapa vai ao gestor do processo. Mesmo formato de FORMULARIO_VARIAVEIS.JS_CONDICAO. Nulo: vale sempre.';
COMMENT ON COLUMN Processos.PROTOCOLO_ETAPA_DESTINATARIOS.TP_PAPEL IS 'M-05: R responsável (vê a etapa desde o início); S substituto (acionado quando DT_LIMITE vence). Cada etapa precisa de ao menos uma regra R para publicar.';

CREATE TABLE Processos.PROTOCOLO_GESTORES_ELEGIVEIS
(
	ID_GESTOR_ELEGIVEL UUID   NOT NULL,
	ID_PROTOCOLO_VERSAO UUID   NOT NULL,
	ID_USUARIO_SISTEMA UUID   NULL ,
	ID_GRUPO Integer NULL ,
	CD_TAG_GRUPO Varchar(30) NULL ,
	CD_TAG_USUARIO Varchar(30) NULL ,
	CD_TAG_VINCULO Varchar(30) NULL ,
 primary key (ID_GESTOR_ELEGIVEL)
);

CREATE TABLE Processos.PROTOCOLO_DOCUMENTOS
(
	ID_PROTOCOLO_DOCUMENTO UUID   NOT NULL,
	ID_PROTOCOLO UUID   NOT NULL,
	CD_DOCUMENTO Varchar(30) NOT NULL,
	DS_TITULO Varchar(70) NOT NULL,
	DS_OBSERVACOES Text NULL ,
	DT_INCLUSAO Timestamp NOT NULL,
 primary key (ID_PROTOCOLO_DOCUMENTO)
);

CREATE TABLE Processos.PROTOCOLO_DOCUMENTO_VERSOES
(
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID   NOT NULL,
	ID_PROTOCOLO_DOCUMENTO UUID   NOT NULL,
	NR_VERSAO Smallint NOT NULL,
	TP_MODELO Char(1) NOT NULL CONSTRAINT ck_documento_versao_modelo CHECK (TP_MODELO IN ('H', 'P', 'W')),
	DS_OBSERVACOES Text NULL ,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_PUBLICACAO Timestamp NULL ,
	NR_DIAS_VENCIMENTO Smallint NULL Check (NR_DIAS_VENCIMENTO IS NULL OR NR_DIAS_VENCIMENTO > 0),
 primary key (ID_PROTOCOLO_DOCUMENTO_VERSAO)
);

CREATE TABLE Processos.PROTOCOLO_VERSAO_DOCUMENTOS
(
	ID_PROTOCOLO_VERSAO UUID   NOT NULL,
	ID_PROTOCOLO_DOCUMENTO UUID   NOT NULL,
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID   NOT NULL,
 primary key (ID_PROTOCOLO_VERSAO,ID_PROTOCOLO_DOCUMENTO)
);

CREATE TABLE Processos.PROTOCOLO_DOCUMENTO_HTML
(
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID   NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
 primary key (ID_PROTOCOLO_DOCUMENTO_VERSAO)
);

COMMENT ON TABLE Processos.PROTOCOLO_DOCUMENTO_HTML IS 'Define a versão HTML de um modelo de documento do Protocolo. O conteúdo fica em PROTOCOLO_DOCUMENTO_HTML_PARTES e os arquivos de estilo em PROTOCOLO_DOCUMENTO_HTML_CSS. Uma versão HTML deve ter um registro nesta tabela e nenhum na tabela específica de PDF.';

CREATE TABLE Processos.PROTOCOLO_DOCUMENTO_HTML_PARTES
(
	ID_DOCUMENTO_HTML_PARTE UUID NOT NULL,
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID NOT NULL,
	TP_PARTE Char(1) NOT NULL CHECK (TP_PARTE IN ('H', 'A', 'B', 'X', 'F')),
	NR_ORDEM Smallint NOT NULL CHECK (NR_ORDEM > 0),
	TX_HTML Text NOT NULL CHECK (BTRIM(TX_HTML) <> ''),
	primary key (ID_DOCUMENTO_HTML_PARTE)
);

COMMENT ON COLUMN Processos.PROTOCOLO_DOCUMENTO_HTML_PARTES.TP_PARTE IS 'H: cabeçalho repetido nas páginas do corpo; A: conteúdo de apresentação, exibido uma vez antes do corpo, sem cabeçalho nem rodapé; B: corpo do documento, cujas partes são concatenadas na ordem definida; X: conteúdo de encerramento ou resumo, exibido uma vez após o corpo, sem cabeçalho nem rodapé; F: rodapé repetido nas páginas do corpo. A ordem de montagem é A, B, X. H e F são aplicados somente às páginas produzidas pelo corpo.';

CREATE UNIQUE INDEX uk_html_partes_ordem ON Processos.PROTOCOLO_DOCUMENTO_HTML_PARTES (ID_PROTOCOLO_DOCUMENTO_VERSAO, TP_PARTE, NR_ORDEM);
CREATE UNIQUE INDEX uk_html_partes_unicas ON Processos.PROTOCOLO_DOCUMENTO_HTML_PARTES (ID_PROTOCOLO_DOCUMENTO_VERSAO, TP_PARTE) WHERE TP_PARTE IN ('A', 'H', 'F', 'X');

CREATE TABLE Processos.PROTOCOLO_DOCUMENTO_HTML_CSS
(
	ID_DOCUMENTO_CSS UUID NOT NULL,
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID NOT NULL,
	DS_NOME_ARQUIVO Varchar(200) NOT NULL CHECK (BTRIM(DS_NOME_ARQUIVO) <> ''),
	NR_ORDEM Smallint NOT NULL CHECK (NR_ORDEM > 0),
	DS_CONTEUDO Text NULL,
 primary key (ID_DOCUMENTO_CSS)
);

CREATE UNIQUE INDEX NomeVersao ON Processos.PROTOCOLO_DOCUMENTO_HTML_CSS (ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_NOME_ARQUIVO);
CREATE UNIQUE INDEX OrdemVersao ON Processos.PROTOCOLO_DOCUMENTO_HTML_CSS (ID_PROTOCOLO_DOCUMENTO_VERSAO, NR_ORDEM);

CREATE TABLE Processos.PROTOCOLO_DOCUMENTO_PDF
(
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID   NOT NULL,
	ID_ARQUIVO_MODELO_PDF UUID   NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
 primary key (ID_PROTOCOLO_DOCUMENTO_VERSAO)
);

CREATE TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS
(
	ID_PDF_CAMPO UUID NOT NULL,
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID   NOT NULL,
	ID_VARIAVEL UUID   NULL,
	ID_ATRIBUTO Integer NULL,
	NR_PAGINA Smallint NOT NULL Check (NR_PAGINA > 0 ),
	VL_POS_X Numeric(10,2) NOT NULL,
	VL_POS_Y Numeric(10,2) NOT NULL,
	VL_LARGURA Numeric(10,2) NOT NULL,
	VL_ALTURA Numeric(10,2) NOT NULL,
	JS_APRESENTACAO JSONB NOT NULL,
	DS_CAMPO_PDF Varchar(255) NULL CONSTRAINT ck_pdf_campo_nome CHECK (DS_CAMPO_PDF IS NULL OR BTRIM(DS_CAMPO_PDF) <> ''),
	ID_ASSINATURA UUID NULL,
	-- M-18: no máximo uma origem: variável, dado da instituição ou assinatura.
	CONSTRAINT ck_pdf_campo_origem CHECK (num_nonnulls(ID_VARIAVEL, ID_ATRIBUTO, ID_ASSINATURA) <= 1),
 primary key (ID_PDF_CAMPO)
);

CREATE UNIQUE INDEX PdfCampoPorNome ON Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS (ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_CAMPO_PDF);

CREATE TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX
(
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID NOT NULL,
	ID_ARQUIVO_MODELO_DOCX UUID NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
 primary key (ID_PROTOCOLO_DOCUMENTO_VERSAO)
);

CREATE TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS
(
	ID_DOCX_CAMPO UUID NOT NULL,
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID NOT NULL,
	DS_MARCA Varchar(255) NOT NULL CONSTRAINT ck_docx_campo_marca CHECK (BTRIM(DS_MARCA) <> ''),
	TP_MARCA Char(1) NOT NULL CONSTRAINT ck_docx_campo_tipo CHECK (TP_MARCA IN ('M', 'C', 'T')),
	ID_VARIAVEL UUID NULL,
	ID_ATRIBUTO Integer NULL,
	CONSTRAINT ck_docx_campo_origem CHECK (ID_VARIAVEL IS NULL OR ID_ATRIBUTO IS NULL),
 primary key (ID_DOCX_CAMPO)
);

CREATE UNIQUE INDEX DocxCampoPorMarca ON Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS (ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_MARCA);

COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.TP_LADO_ENTRADA IS 'M-01 (12/12): lado da entrada (C cima, D direita, B baixo, E esquerda) e TP_LADO_SAIDA o da saída; juntos, diferentes, só em etapa (E). Nulos: entrada C, saída B.';
COMMENT ON COLUMN Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS.DS_CAMPO_PDF IS 'M-17: nome do campo preenchível do PDF de origem. Preenchido: preenche o campo nativo; nulo: escreve sobre a página. Sem variável e sem atributo só no rascunho.';
COMMENT ON COLUMN Processos.PROTOCOLO_DOCUMENTO_VERSOES.TP_MODELO IS 'H HTML (editor próprio); P PDF; W Word (.docx), M-17.';
COMMENT ON TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX IS 'M-17: versão Word de um modelo de documento: arquivo .docx de origem.';
COMMENT ON COLUMN Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS.TP_MARCA IS 'M-17: M campo de mala direta; C controle de conteúdo; T marcador {{...}} no texto. Sem variável e sem atributo só no rascunho.';

CREATE TABLE Processos.PROCESSOS
(
	ID_PROCESSO UUID   NOT NULL,
	ID_GRUPO_ORIGEM Integer NULL ,
	CD_NUMERO Varchar(30) NOT NULL,
	ID_PROTOCOLO_VERSAO UUID   NOT NULL,
	ID_USUARIO_INICIOU UUID   NOT NULL,
	ID_USUARIO_GESTOR UUID   NULL ,
	TP_SITUACAO Char(1) NOT NULL CONSTRAINT ck_processo_situacao Check (TP_SITUACAO IN ('E', 'A', 'S', 'F', 'C')),
	TP_RESULTADO Char(1) NULL,
	DS_RESULTADO Text NULL,
	DT_INICIO Timestamp with time zone NOT NULL,
	DT_ENCERRAMENTO Timestamp with time zone NULL  Check (DT_ENCERRAMENTO > DT_INICIO ),
 primary key (ID_PROCESSO),
	-- M-01: resultado coerente com a situação; motivo obrigatório em N e C; encerramento só em F e C.
	CONSTRAINT ck_processo_resultado CHECK (
	     (TP_SITUACAO IN ('E', 'S') AND TP_RESULTADO IS NULL)
	  OR (TP_SITUACAO = 'A' AND (TP_RESULTADO IS NULL OR TP_RESULTADO IN ('P', 'N')))
	  OR (TP_SITUACAO = 'F' AND COALESCE(TP_RESULTADO, '-') IN ('P', 'N'))
	  OR (TP_SITUACAO = 'C' AND COALESCE(TP_RESULTADO, '-') = 'C')),
	CONSTRAINT ck_processo_motivo CHECK (
	  TP_SITUACAO NOT IN ('F', 'C') OR TP_RESULTADO = 'P' OR BTRIM(COALESCE(DS_RESULTADO, '')) <> ''),
	CONSTRAINT ck_processo_encerramento CHECK ((TP_SITUACAO IN ('F', 'C')) = (DT_ENCERRAMENTO IS NOT NULL))
);

COMMENT ON COLUMN Processos.PROCESSOS.ID_GRUPO_ORIGEM IS 'M-06: lotação de quem iniciou, gravada pelo banco no INSERT (Processos.definir_grupo_origem); imutável. Nula se a pessoa não tinha lotação.';
COMMENT ON COLUMN Processos.PROCESSOS.CD_NUMERO IS 'Número do processo, gerado pelo banco no INSERT (Processos.numerar_processo); imutável e nunca reutilizado.';
COMMENT ON COLUMN Processos.PROCESSOS.TP_SITUACAO IS 'E: em execução; A: aguardando finalização pelo gestor; F: finalizado; C: cancelado.';
COMMENT ON COLUMN Processos.PROCESSOS.TP_RESULTADO IS 'P positivo; N negativo; C cancelado. Nulo em execução; em A pode vir pré-preenchido pelo resultado padrão da etapa final.';

CREATE TABLE Processos.PROCESSO_ETAPAS
(
	ID_PROCESSO_ETAPA UUID   NOT NULL,
	ID_PROCESSO UUID   NOT NULL,
	ID_PROTOCOLO_ETAPA UUID   NOT NULL,
	NR_PASSAGEM Smallint NOT NULL,
	TP_SITUACAO Char(1) NOT NULL,
	ID_USUARIO_RESPONSAVEL UUID   NULL ,
	DT_DISPONIBILIZACAO Timestamp with time zone NOT NULL,
	DT_ASSUMIU Timestamp with time zone NULL  Check (DT_ASSUMIU > DT_DISPONIBILIZACAO ),
	DT_FINALIZACAO Timestamp with time zone NULL  Check (DT_FINALIZACAO > DT_ASSUMIU ),
	DT_LIMITE Timestamp with time zone NULL Check (DT_LIMITE IS NULL OR DT_LIMITE > DT_DISPONIBILIZACAO),
	DT_LIMITE_SUBSTITUTO Timestamp with time zone NULL Check (DT_LIMITE_SUBSTITUTO IS NULL OR DT_LIMITE_SUBSTITUTO > DT_LIMITE),
 primary key (ID_PROCESSO_ETAPA)
);

COMMENT ON COLUMN Processos.PROCESSO_ETAPAS.DT_LIMITE_SUBSTITUTO IS 'M-05: prazo do substituto, calculado pelo banco (Processos.definir_limite_substituto): DT_LIMITE + o mesmo prazo da etapa. Nulo sem prazo ou sem regra de substituto; aí o gestor do processo é acionado em DT_LIMITE. M-19: na prorrogação (os dois prazos andam o mesmo intervalo) o valor informado é mantido.';
COMMENT ON COLUMN Processos.PROCESSO_ETAPAS.DT_LIMITE IS 'Prazo desta passagem, calculado pelo banco ao inserir (Processos.definir_limite_etapa) a partir do prazo da etapa do Protocolo.';

CREATE TABLE Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS
(
	ID_PROCESSO_ETAPA_ENCAMINHAMENTO UUID   NOT NULL,
	ID_PROCESSO UUID   NOT NULL,
	ID_PROCESSO_ETAPA_ORIGEM UUID   NULL ,
	ID_ENCAMINHAMENTO UUID   NULL ,
	ID_PROTOCOLO_ETAPA_DESTINO UUID   NOT NULL,
	ID_PROCESSO_ETAPA UUID   NULL ,
	NR_PASSAGEM_DESTINO Smallint NOT NULL,
	TP_MOVIMENTO Char(1) NOT NULL CONSTRAINT ck_movimento_tipo CHECK (TP_MOVIMENTO IN ('E', 'V', 'R')),
	DS_DECISAO Text NULL ,
	DT_INCLUSAO Timestamp with time zone NOT NULL,
 primary key (ID_PROCESSO_ETAPA_ENCAMINHAMENTO)
);

CREATE TABLE Processos.PROCESSO_VARIAVEL_VALORES
(
	ID_PROCESSO_ETAPA UUID NOT NULL,
	ID_VARIAVEL UUID NOT NULL,
	VL_TEXTO Text NULL ,
	VL_INTEIRO BigInt NULL ,
	VL_DECIMAL Numeric(30,6) NULL ,
	CD_MOEDA Char(3) NULL ,
	CD_VALOR_MONETARIO Numeric(20,2) NULL ,
	VL_BOOLEANO Boolean NULL ,
	CD_OPCAO Text NULL ,
	VL_DATA Date NULL ,
	VL_HORA Time with time zone NULL ,
	VL_DATA_HORA Timestamp with time zone NULL ,
	DT_ULTIMA_GRAVACAO Timestamp with time zone NOT NULL,
	ID_USUARIO_ULTIMA_GRAVACAO UUID NULL ,
 primary key (ID_PROCESSO_ETAPA,ID_VARIAVEL)
);

COMMENT ON COLUMN Processos.PROCESSO_VARIAVEL_VALORES.CD_OPCAO IS 'Chave da opção escolhida, só em campo de opção única (TP_DADO = O). Nulo nos demais tipos, inclusive múltipla escolha (C), cujas opções ficam em PROCESSO_VARIAVEL_OPCOES.';

-- Opções marcadas de um campo de múltipla escolha (TP_DADO = 'C'): uma linha por opção. A linha em PROCESSO_VARIAVEL_VALORES
-- registra a gravação (com CD_OPCAO nulo); seleção vazia = linha em VALORES sem linhas aqui.
CREATE TABLE Processos.PROCESSO_VARIAVEL_OPCOES
(
	ID_PROCESSO_ETAPA UUID NOT NULL,
	ID_VARIAVEL UUID NOT NULL,
	CD_OPCAO Text NOT NULL Check (BTRIM(CD_OPCAO) <> ''),
 primary key (ID_PROCESSO_ETAPA,ID_VARIAVEL,CD_OPCAO)
);

CREATE TABLE Processos.PROCESSO_VARIAVEIS_ATUAIS
(
	ID_PROCESSO UUID   NOT NULL,
	ID_VARIAVEL UUID   NOT NULL,
	ID_PROCESSO_ETAPA UUID   NOT NULL,
 primary key (ID_PROCESSO,ID_VARIAVEL)
);

CREATE TABLE Processos.PROCESSO_ETAPA_DESTINATARIOS
(
	ID_PROCESSO_ETAPA_ENCAMINHAMENTO UUID   NOT NULL,
	ID_ETAPA_DESTINATARIO UUID   NOT NULL,
 primary key (ID_PROCESSO_ETAPA_ENCAMINHAMENTO,ID_ETAPA_DESTINATARIO)
);

CREATE TABLE Processos.PROCESSO_ETAPA_RESPONSAVEIS
(
	ID_ETAPA_RESPONSAVEL UUID   NOT NULL,
	ID_PROCESSO_ETAPA UUID   NOT NULL,
	ID_USUARIO_SISTEMA UUID   NOT NULL,
	DT_INICIO Timestamp with time zone NOT NULL,
	DT_FIM Timestamp with time zone NULL ,
	TP_FIM Char(1) NULL CONSTRAINT ck_responsavel_fim CHECK (TP_FIM IN ('C', 'D', 'V', 'A', 'T')),
	DS_OBSERVACOES Text NULL ,
 primary key (ID_ETAPA_RESPONSAVEL),
	-- M-19: devolução à etapa anterior exige motivo.
	CONSTRAINT ck_responsavel_devolucao CHECK (TP_FIM IS DISTINCT FROM 'V' OR BTRIM(COALESCE(DS_OBSERVACOES, '')) <> '')
);

COMMENT ON COLUMN Processos.PROCESSO_ETAPA_RESPONSAVEIS.TP_FIM IS 'M-05/M-19: C concluiu; D liberou para a fila (o que preencheu fica salvo); V devolveu à etapa anterior do caminho percorrido (motivo em DS_OBSERVACOES; na primeira etapa a devolução cancela o processo); A outra pessoa assumiu (substituto ou gestor); T o gestor do processo transferiu.';

CREATE TABLE Processos.PROCESSO_ETAPA_ACOES_GESTOR
(
	ID_ACAO_GESTOR UUID NOT NULL,
	ID_PROCESSO_ETAPA UUID NOT NULL,
	ID_USUARIO_GESTOR UUID NOT NULL,
	TP_ACAO Char(1) NOT NULL CONSTRAINT ck_acao_gestor_tipo CHECK (TP_ACAO IN ('D', 'P', 'G', 'A')),
	ID_USUARIO_DESTINO UUID NULL ,
	ID_GRUPO Integer NULL ,
	DS_MOTIVO Text NOT NULL CONSTRAINT ck_acao_gestor_motivo CHECK (BTRIM(DS_MOTIVO) <> ''),
	DT_INCLUSAO Timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
 primary key (ID_ACAO_GESTOR),
	CONSTRAINT ck_acao_gestor_destino CHECK (
	     (TP_ACAO = 'P' AND ID_USUARIO_DESTINO IS NOT NULL AND ID_GRUPO IS NULL)
	  OR (TP_ACAO = 'G' AND ID_GRUPO IS NOT NULL AND ID_USUARIO_DESTINO IS NULL)
	  OR (TP_ACAO IN ('D', 'A') AND ID_USUARIO_DESTINO IS NULL AND ID_GRUPO IS NULL))
);

CREATE INDEX AcoesGestorPorEtapa ON Processos.PROCESSO_ETAPA_ACOES_GESTOR (ID_PROCESSO_ETAPA, DT_INCLUSAO);

COMMENT ON TABLE Processos.PROCESSO_ETAPA_ACOES_GESTOR IS 'M-05: ações do gestor do processo sobre uma etapa, com motivo. Histórico imutável. A última ação diz quem pode assumir: G pessoas vinculadas ao grupo; D regras da etapa; P e A a pessoa já é a responsável.';
COMMENT ON COLUMN Processos.PROCESSO_ETAPA_ACOES_GESTOR.TP_ACAO IS 'D liberou para a fila; P transferiu para pessoa (ID_USUARIO_DESTINO); G transferiu para grupo (ID_GRUPO); A assumiu ele mesmo.';
COMMENT ON COLUMN Processos.PROCESSO_ETAPA_ACOES_GESTOR.DT_INCLUSAO IS 'Gerado pelo banco (Processos.registrar_acao_gestor).';

COMMENT ON COLUMN Processos.PROCESSOS.TP_SITUACAO IS 'E em execução; A aguardando conclusão pelo gestor; S suspenso (M-19: um executor enviou ao gestor; ver PROCESSO_SUSPENSOES); F finalizado; C cancelado.';
COMMENT ON COLUMN Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS.TP_MOVIMENTO IS 'M-19: E entrada pelo fluxo; V devolução (volta à etapa anterior do caminho percorrido); R retorno pelo gestor ao fechar uma suspensão. Em toda chegada (E, V ou R) o direcionamento é avaliado de novo e as regras que valeram ficam em PROCESSO_ETAPA_DESTINATARIOS.';

CREATE TABLE Processos.PROCESSO_SUSPENSOES
(
	ID_SUSPENSAO UUID NOT NULL,
	ID_PROCESSO UUID NOT NULL,
	ID_PROCESSO_ETAPA UUID NOT NULL,
	ID_USUARIO_SUSPENDEU UUID NOT NULL,
	DS_MOTIVO Text NOT NULL CONSTRAINT ck_suspensao_motivo CHECK (BTRIM(DS_MOTIVO) <> ''),
	DT_SUSPENSAO Timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
	TP_DESFECHO Char(1) NULL CONSTRAINT ck_suspensao_desfecho CHECK (TP_DESFECHO IS NULL OR TP_DESFECHO IN ('R', 'V', 'C')),
	ID_USUARIO_GESTOR UUID NULL,
	DS_MOTIVO_DESFECHO Text NULL,
	ID_PROTOCOLO_ETAPA_RETORNO UUID NULL,
	DT_DESFECHO Timestamp with time zone NULL,
 primary key (ID_SUSPENSAO),
	-- Desfecho: tudo junto (quem, motivo, quando); etapa de retorno só em V.
	CONSTRAINT ck_suspensao_fechamento CHECK (
	     (TP_DESFECHO IS NULL AND ID_USUARIO_GESTOR IS NULL AND DS_MOTIVO_DESFECHO IS NULL AND ID_PROTOCOLO_ETAPA_RETORNO IS NULL AND DT_DESFECHO IS NULL)
	  OR (TP_DESFECHO IS NOT NULL AND ID_USUARIO_GESTOR IS NOT NULL AND BTRIM(COALESCE(DS_MOTIVO_DESFECHO, '')) <> '' AND DT_DESFECHO IS NOT NULL
	      AND DT_DESFECHO >= DT_SUSPENSAO AND (TP_DESFECHO = 'V') = (ID_PROTOCOLO_ETAPA_RETORNO IS NOT NULL)))
);

CREATE UNIQUE INDEX SuspensaoAbertaPorProcesso ON Processos.PROCESSO_SUSPENSOES (ID_PROCESSO) WHERE TP_DESFECHO IS NULL;

COMMENT ON TABLE Processos.PROCESSO_SUSPENSOES IS 'M-19: suspensão do processo por quem executa uma etapa (assumiu e não concluiu), com motivo, enviando-o ao gestor. Uma aberta por processo. Desfecho pelo gestor do processo, com motivo: R retomou onde estava; V retornou à etapa ID_PROTOCOLO_ETAPA_RETORNO (já percorrida); C cancelou. O banco põe o processo em S ao abrir e o tira ao fechar (E em R e V; C cancelado). Sem exclusão; fechada é imutável. Prazos parados durante a suspensão: a aplicação estende os prazos ao retomar.';

CREATE TABLE Processos.PROCESSO_CONSULTAS
(
	ID_PROCESSO_CONSULTA UUID   NOT NULL,
	ID_PROCESSO UUID   NOT NULL,
	ID_PROCESSO_ETAPA UUID   NOT NULL,
	ID_USUARIO_SOLICITANTE UUID   NOT NULL,
	ID_USUARIO_CONSULTOR UUID   NOT NULL,
	TX_SOLICITACAO Text NULL ,
	TP_SITUACAO Char(1) NOT NULL,
	ID_USUARIO_APROVADOR UUID   NULL ,
	DT_SOLICITACAO Timestamp with time zone NOT NULL,
	DT_DECISAO Timestamp with time zone NULL ,
	ID_MENSAGEM_PARECER UUID   NULL ,
	DT_ENCERRAMENTO Timestamp with time zone NULL ,
	ID_USUARIO_ENCERROU UUID   NULL ,
	DS_MOTIVO_ENCERRAMENTO Text NULL ,
	DT_LIMITE Timestamp with time zone NULL Check (DT_LIMITE IS NULL OR DT_LIMITE > DT_SOLICITACAO),
 primary key (ID_PROCESSO_CONSULTA)
);

COMMENT ON COLUMN Processos.PROCESSO_CONSULTAS.DT_LIMITE IS 'Prazo do parecer, opcional, informado por quem pede (a tela sugere 2 dias).';

CREATE TABLE Processos.PROCESSO_ANEXOS
(
	ID_PROCESSO_ANEXO UUID   NOT NULL,
	ID_MENSAGEM UUID   NOT NULL,
	ID_ARQUIVO_VERSAO UUID   NOT NULL,
 primary key (ID_PROCESSO_ANEXO)
);

CREATE TABLE Processos.PROCESSO_FORUM
(
	ID_MENSAGEM UUID   NOT NULL,
	ID_PROCESSO UUID   NOT NULL,
	ID_USUARIO_AUTOR UUID   NULL ,
	TP_REGISTRO Char(1) NOT NULL,
	TX_CONTEUDO Text NULL ,
	JS_DADOS JSONB NULL ,
	DT_INCLUSAO Timestamp with time zone NOT NULL,
 primary key (ID_MENSAGEM)
);

CREATE TABLE Processos.PROCESSO_DOCUMENTO
(
	ID_PROCESSO_DOCUMENTO UUID   NOT NULL,
	ID_PROCESSO UUID   NOT NULL,
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID   NOT NULL,
	ID_PROCESSO_ETAPA UUID   NULL ,
	ID_ARQUIVO_VERSAO UUID   NOT NULL UNIQUE ,
	NR_GERACAO Smallint NOT NULL Check (NR_GERACAO > 0 ),
	TP_SITUACAO Char(1) NOT NULL,
	DT_GERACAO Timestamp with time zone NOT NULL,
	DT_PUBLICACAO Timestamp with time zone NULL  Check (DT_PUBLICACAO IS NULL OR DT_PUBLICACAO >= DT_GERACAO ),
	DT_INVALIDACAO Timestamp with time zone NULL  Check (DT_INVALIDACAO IS NULL OR (DT_INVALIDACAO >= DT_GERACAO AND (DT_PUBLICACAO IS NULL OR DT_INVALIDACAO >= DT_PUBLICACAO )) ),
	JS_ANEXOS_JUNTADOS JSONB NULL,
	CD_VERIFICACAO Varchar(32) NULL,
 primary key (ID_PROCESSO_DOCUMENTO)
);

CREATE TABLE Processos.PROCESSO_TRANSFERENCIA_GESTAO
(
	ID_TRANSFERENCIA_GESTAO UUID   NOT NULL,
	ID_PROCESSO UUID   NOT NULL,
	ID_GESTOR_ORIGEM UUID   NOT NULL,
	ID_GESTOR_DESTINO UUID   NULL ,
	ID_PROCESSO_ETAPA_ENCAMINHAMENTO UUID   NULL ,
	TP_ORIGEM Char(1) NOT NULL Check (TP_ORIGEM in ( 'C', 'F', 'O' ) ),
	TP_SITUACAO Char(1) NOT NULL Check (TP_SITUACAO in ( 'P', 'E', 'R', 'C' ) ),
	ID_USUARIO_SOLICITOU UUID   NULL ,
	DT_SOLICITACAO Timestamp with time zone NOT NULL,
	DT_RESPOSTA Timestamp with time zone NULL  Check (DT_RESPOSTA IS NULL OR DT_RESPOSTA >= DT_SOLICITACAO ),
	DT_EFETIVACAO Timestamp with time zone NULL  Check (DT_EFETIVACAO IS NULL OR (DT_EFETIVACAO >= DT_SOLICITACAO AND (DT_RESPOSTA IS NULL OR DT_EFETIVACAO >= DT_RESPOSTA )) ),
	DS_OBSERVACAO Text NULL ,
 primary key (ID_TRANSFERENCIA_GESTAO)
);

CREATE TABLE Processos.PROCESSO_CONVIDADOS
(
	ID_PROCESSO_CONVIDADO UUID   NOT NULL,
	ID_PROCESSO UUID   NOT NULL,
	ID_USUARIO_CONVIDADO UUID   NOT NULL,
	ID_USUARIO_CONVIDOU UUID   NOT NULL,
	ID_USUARIO_DECIDIU UUID   NULL ,
	ID_USUARIO_ENCERROU UUID   NULL ,
	ID_PROCESSO_CONSULTA UUID   NULL ,
	TP_SITUACAO Char(1) NOT NULL Check (TP_SITUACAO in ( 'P', 'A', 'R', 'C', 'V' ) ),
	JS_VISIBILIDADE JSONB NOT NULL,
	DT_CONVITE Timestamp with time zone NOT NULL,
	DT_DECISAO Timestamp with time zone NULL  Check (DT_DECISAO IS NULL OR DT_DECISAO >= DT_CONVITE ),
	DT_ENCERRAMENTO Timestamp with time zone NULL  Check (DT_ENCERRAMENTO IS NULL OR DT_ENCERRAMENTO >= COALESCE( DT_DECISAO, DT_CONVITE ) ),
	DS_OBSERVACAO Text NULL ,
 primary key (ID_PROCESSO_CONVIDADO)
);

Create unique index ProtocoloPorVersao ON Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO,NR_VERSAO);

Create unique index VariavelPorProtocolo ON Processos.PROTOCOLO_VARIAVEIS (ID_PROTOCOLO,CD_VARIAVEL);

Create unique index VariaveisPorVersao ON Processos.PROTOCOLO_VARIAVEL_VERSOES (ID_VARIAVEL,NR_VERSAO);

Create unique index ProtocoloPorVariavel ON Processos.PROTOCOLO_VERSAO_VARIAVEIS (ID_PROTOCOLO_VERSAO,ID_VARIAVEL);

Create unique index DocumentoPorCodigo ON Processos.PROTOCOLO_DOCUMENTOS (ID_PROTOCOLO,CD_DOCUMENTO);

Create unique index ProtocoloPrefixo ON Processos.PROTOCOLOS (CD_PREFIXO);

Create unique index NumeroDeProcesso ON Processos.PROCESSOS (CD_NUMERO);

Create unique index ProcessoEtapaPorPassagem ON Processos.PROCESSO_ETAPAS (ID_PROCESSO,ID_PROTOCOLO_ETAPA,NR_PASSAGEM);

Create unique index EtapaDeProcesso ON Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA,ID_PROCESSO);

CREATE UNIQUE INDEX DocumentoPorVersao ON Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO, NR_VERSAO);

CREATE UNIQUE INDEX DocumentoVersaoPertenceDocumento ON Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_PROTOCOLO_DOCUMENTO);

CREATE INDEX ProtocoloVersaoPorDocumento ON Processos.PROTOCOLO_VERSAO_DOCUMENTOS (ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_PROTOCOLO_DOCUMENTO);

CREATE INDEX VariavelAtualEtapaProcesso ON Processos.PROCESSO_VARIAVEIS_ATUAIS (ID_PROCESSO_ETAPA, ID_PROCESSO);

CREATE INDEX VariavelAtualValor ON Processos.PROCESSO_VARIAVEIS_ATUAIS (ID_PROCESSO_ETAPA, ID_VARIAVEL);

CREATE UNIQUE INDEX ResponsavelVigentePorEtapa ON Processos.PROCESSO_ETAPA_RESPONSAVEIS (ID_PROCESSO_ETAPA) WHERE DT_FIM IS NULL;

CREATE UNIQUE INDEX ProcessoDocumentoGeracao ON Processos.PROCESSO_DOCUMENTO (ID_PROCESSO, ID_PROTOCOLO_DOCUMENTO_VERSAO, NR_GERACAO);

ALTER TABLE Processos.PROTOCOLOS add  foreign key (ID_USUARIO_CRIADOR) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_VERSOES add  foreign key (ID_USUARIO_ABRIU) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_VERSOES add  foreign key (ID_USUARIO_PUBLICOU) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_VERSOES add  foreign key (ID_USUARIO_RESPONSAVEL) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS add  foreign key (ID_USUARIO_SISTEMA) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_GESTORES_ELEGIVEIS add  foreign key (ID_USUARIO_SISTEMA) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSOS add  foreign key (ID_GRUPO_ORIGEM) REFERENCES Cadastro.GRUPOS (ID_GRUPO)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROCESSOS add  foreign key (ID_USUARIO_INICIOU) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSOS add  foreign key (ID_USUARIO_GESTOR) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPAS add  foreign key (ID_USUARIO_RESPONSAVEL) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_VARIAVEL_VALORES add  foreign key (ID_USUARIO_ULTIMA_GRAVACAO) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPA_RESPONSAVEIS add  foreign key (ID_USUARIO_SISTEMA) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONSULTAS add  foreign key (ID_USUARIO_SOLICITANTE) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONSULTAS add  foreign key (ID_USUARIO_CONSULTOR) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONSULTAS add  foreign key (ID_USUARIO_APROVADOR) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONSULTAS add  foreign key (ID_USUARIO_ENCERROU) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_FORUM add  foreign key (ID_USUARIO_AUTOR) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_TRANSFERENCIA_GESTAO add  foreign key (ID_GESTOR_ORIGEM) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_TRANSFERENCIA_GESTAO add  foreign key (ID_GESTOR_DESTINO) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_TRANSFERENCIA_GESTAO add  foreign key (ID_USUARIO_SOLICITOU) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONVIDADOS add  foreign key (ID_USUARIO_CONVIDADO) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONVIDADOS add  foreign key (ID_USUARIO_CONVIDOU) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONVIDADOS add  foreign key (ID_USUARIO_DECIDIU) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONVIDADOS add  foreign key (ID_USUARIO_ENCERROU) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS add  foreign key (ID_GRUPO) REFERENCES Cadastro.GRUPOS (ID_GRUPO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_GESTORES_ELEGIVEIS add  foreign key (ID_GRUPO) REFERENCES Cadastro.GRUPOS (ID_GRUPO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS add  foreign key (CD_TAG_GRUPO) REFERENCES Cadastro.TAGS (CD_TAG)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS add  foreign key (CD_TAG_USUARIO) REFERENCES Cadastro.TAGS (CD_TAG)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS add  foreign key (CD_TAG_VINCULO) REFERENCES Cadastro.TAGS (CD_TAG)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_GESTORES_ELEGIVEIS add  foreign key (CD_TAG_USUARIO) REFERENCES Cadastro.TAGS (CD_TAG)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_GESTORES_ELEGIVEIS add  foreign key (CD_TAG_GRUPO) REFERENCES Cadastro.TAGS (CD_TAG)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_GESTORES_ELEGIVEIS add  foreign key (CD_TAG_VINCULO) REFERENCES Cadastro.TAGS (CD_TAG)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLOS add  foreign key (ID_PASTA) REFERENCES Docs.PASTAS (ID_PASTA)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_SEQUENCIAS add foreign key (ID_PROTOCOLO) REFERENCES Processos.PROTOCOLOS (ID_PROTOCOLO) on update restrict on delete restrict;
ALTER TABLE Processos.PROTOCOLO_RECURSOS add foreign key (ID_PROTOCOLO) REFERENCES Processos.PROTOCOLOS (ID_PROTOCOLO) on update restrict on delete restrict;
ALTER TABLE Processos.PROTOCOLO_RECURSOS add foreign key (ID_ARQUIVO_VERSAO) REFERENCES Docs.ARQUIVO_VERSOES (ID_ARQUIVO_VERSAO) on update restrict on delete restrict;

ALTER TABLE Processos.PROCESSO_ANEXOS add  foreign key (ID_ARQUIVO_VERSAO) REFERENCES Docs.ARQUIVO_VERSOES (ID_ARQUIVO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF add  foreign key (ID_ARQUIVO_MODELO_PDF) REFERENCES Docs.ARQUIVO_VERSOES (ID_ARQUIVO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_DOCUMENTO add  foreign key (ID_ARQUIVO_VERSAO) REFERENCES Docs.ARQUIVO_VERSOES (ID_ARQUIVO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_VERSOES add  foreign key (ID_PROTOCOLO) REFERENCES Processos.PROTOCOLOS (ID_PROTOCOLO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_VARIAVEIS add  foreign key (ID_PROTOCOLO) REFERENCES Processos.PROTOCOLOS (ID_PROTOCOLO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_DOCUMENTOS add  foreign key (ID_PROTOCOLO) REFERENCES Processos.PROTOCOLOS (ID_PROTOCOLO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.FORMULARIOS add  foreign key (ID_PROTOCOLO_VERSAO) REFERENCES Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLOS_ETAPAS add  foreign key (ID_PROTOCOLO_VERSAO) REFERENCES Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_VERSAO_VARIAVEIS add  foreign key (ID_PROTOCOLO_VERSAO) REFERENCES Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.ENCAMINHAMENTOS add  foreign key (ID_PROTOCOLO_VERSAO) REFERENCES Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_GESTORES_ELEGIVEIS add  foreign key (ID_PROTOCOLO_VERSAO) REFERENCES Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_VERSAO_DOCUMENTOS add  foreign key (ID_PROTOCOLO_VERSAO) REFERENCES Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSOS add  foreign key (ID_PROTOCOLO_VERSAO) REFERENCES Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLOS_ETAPAS add  foreign key (ID_FORMULARIO) REFERENCES Processos.FORMULARIOS (ID_FORMULARIO)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_VERSOES add  foreign key (ID_ETAPA_INICIAL) REFERENCES Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA)  on update restrict  on delete restrict ;
ALTER TABLE Cadastro.INTEGRACAO_CACHE add  foreign key (ID_PROTOCOLO) REFERENCES Processos.PROTOCOLOS (ID_PROTOCOLO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.FORMULARIO_VARIAVEIS add  foreign key (ID_FORMULARIO) REFERENCES Processos.FORMULARIOS (ID_FORMULARIO)  on update restrict  on delete restrict ;
ALTER TABLE Processos.FORMULARIO_ELEMENTOS add  foreign key (ID_FORMULARIO) REFERENCES Processos.FORMULARIOS (ID_FORMULARIO)  on update restrict  on delete restrict ;
ALTER TABLE Processos.FORMULARIO_VARIAVEIS add  foreign key (ID_ELEMENTO_PAI) REFERENCES Processos.FORMULARIO_ELEMENTOS (ID_ELEMENTO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.ENCAMINHAMENTOS add  foreign key (ID_PROXIMA_ETAPA) REFERENCES Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS add  foreign key (ID_PROTOCOLO_ETAPA) REFERENCES Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPAS add  foreign key (ID_PROTOCOLO_ETAPA) REFERENCES Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS add  foreign key (ID_PROTOCOLO_ETAPA_DESTINO) REFERENCES Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_VARIAVEL_VERSOES add  foreign key (ID_VARIAVEL) REFERENCES Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL)  on update restrict  on delete restrict ;

ALTER TABLE Processos.FORMULARIO_VARIAVEIS add  foreign key (ID_VARIAVEL) REFERENCES Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS add  foreign key (ID_VARIAVEL) REFERENCES Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS ADD CONSTRAINT fk_pdf_campo_variavel_instituicao FOREIGN KEY (ID_ATRIBUTO) REFERENCES Cadastro.VARIAVEIS_INSTITUICAO (ID_ATRIBUTO) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE Processos.PROCESSO_VARIAVEL_VALORES add  foreign key (ID_VARIAVEL) REFERENCES Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_VARIAVEIS_ATUAIS add  foreign key (ID_VARIAVEL) REFERENCES Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_VERSAO_VARIAVEIS add  foreign key (ID_VARIAVEL,NR_VERSAO) REFERENCES Processos.PROTOCOLO_VARIAVEL_VERSOES (ID_VARIAVEL,NR_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.ENCAMINHAMENTOS add  foreign key (ID_PROXIMO_ENCAMINHAMENTO) REFERENCES Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLOS_ETAPAS add  foreign key (ID_ENCAMINHAMENTO) REFERENCES Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS add  foreign key (ID_ENCAMINHAMENTO) REFERENCES Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPA_DESTINATARIOS add  foreign key (ID_ETAPA_DESTINATARIO) REFERENCES Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_VERSOES add  foreign key (ID_PROTOCOLO_DOCUMENTO) REFERENCES Processos.PROTOCOLO_DOCUMENTOS (ID_PROTOCOLO_DOCUMENTO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_VERSAO_DOCUMENTOS add  foreign key (ID_PROTOCOLO_DOCUMENTO) REFERENCES Processos.PROTOCOLO_DOCUMENTOS (ID_PROTOCOLO_DOCUMENTO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_VERSAO_DOCUMENTOS add  foreign key (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_HTML add  foreign key (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_HTML_PARTES ADD CONSTRAINT fk_html_partes_documento FOREIGN KEY (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_HTML (ID_PROTOCOLO_DOCUMENTO_VERSAO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_HTML_CSS ADD CONSTRAINT fk_html_css_documento FOREIGN KEY (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_HTML (ID_PROTOCOLO_DOCUMENTO_VERSAO) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF add  foreign key (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_DOCUMENTO add  foreign key (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS add  foreign key (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_PDF (ID_PROTOCOLO_DOCUMENTO_VERSAO)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX add  foreign key (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX add  foreign key (ID_ARQUIVO_MODELO_DOCX) REFERENCES Docs.ARQUIVO_VERSOES (ID_ARQUIVO_VERSAO)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS add  foreign key (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_DOCX (ID_PROTOCOLO_DOCUMENTO_VERSAO)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS add  foreign key (ID_VARIAVEL) REFERENCES Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS add  foreign key (ID_ATRIBUTO) REFERENCES Cadastro.VARIAVEIS_INSTITUICAO (ID_ATRIBUTO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPAS add  foreign key (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS add  foreign key (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_VARIAVEIS_ATUAIS add  foreign key (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONSULTAS add  foreign key (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO)  on update restrict  on delete restrict ;
ALTER TABLE Cadastro.INTEGRACAO_CONSULTAS ADD CONSTRAINT fk_integracao_consulta_protocolo FOREIGN KEY (ID_PROTOCOLO) REFERENCES Processos.PROTOCOLOS (ID_PROTOCOLO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Cadastro.INTEGRACAO_CONSULTAS ADD CONSTRAINT fk_integracao_consulta_processo FOREIGN KEY (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE Processos.PROCESSO_FORUM add  foreign key (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_DOCUMENTO add  foreign key (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_TRANSFERENCIA_GESTAO add  foreign key (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONVIDADOS add  foreign key (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS add  foreign key (ID_PROCESSO_ETAPA_ORIGEM) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS add  foreign key (ID_PROCESSO_ETAPA) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_VARIAVEL_OPCOES add foreign key (ID_PROCESSO_ETAPA,ID_VARIAVEL) REFERENCES Processos.PROCESSO_VARIAVEL_VALORES (ID_PROCESSO_ETAPA,ID_VARIAVEL) on update restrict on delete restrict;

ALTER TABLE Processos.PROCESSO_VARIAVEL_VALORES add  foreign key (ID_PROCESSO_ETAPA) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_VARIAVEIS_ATUAIS add  foreign key (ID_PROCESSO_ETAPA) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS add  foreign key (ID_ETAPA_REFERENCIA) REFERENCES Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPA_ACOES_GESTOR add  foreign key (ID_PROCESSO_ETAPA) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPA_ACOES_GESTOR add  foreign key (ID_USUARIO_GESTOR) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPA_ACOES_GESTOR add  foreign key (ID_USUARIO_DESTINO) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPA_ACOES_GESTOR add  foreign key (ID_GRUPO) REFERENCES Cadastro.GRUPOS (ID_GRUPO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_SUSPENSOES ADD CONSTRAINT fk_suspensao_processo FOREIGN KEY (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_SUSPENSOES ADD CONSTRAINT fk_suspensao_etapa FOREIGN KEY (ID_PROCESSO_ETAPA) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_SUSPENSOES ADD CONSTRAINT fk_suspensao_usuario FOREIGN KEY (ID_USUARIO_SUSPENDEU) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_SUSPENSOES ADD CONSTRAINT fk_suspensao_gestor FOREIGN KEY (ID_USUARIO_GESTOR) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_SUSPENSOES ADD CONSTRAINT fk_suspensao_etapa_retorno FOREIGN KEY (ID_PROTOCOLO_ETAPA_RETORNO) REFERENCES Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE Processos.PROCESSO_ETAPA_RESPONSAVEIS add  foreign key (ID_PROCESSO_ETAPA) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONSULTAS add  foreign key (ID_PROCESSO_ETAPA) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_DOCUMENTO add  foreign key (ID_PROCESSO_ETAPA) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ETAPA_DESTINATARIOS add  foreign key (ID_PROCESSO_ETAPA_ENCAMINHAMENTO) REFERENCES Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS (ID_PROCESSO_ETAPA_ENCAMINHAMENTO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_TRANSFERENCIA_GESTAO add  foreign key (ID_PROCESSO_ETAPA_ENCAMINHAMENTO) REFERENCES Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS (ID_PROCESSO_ETAPA_ENCAMINHAMENTO)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONVIDADOS add  foreign key (ID_PROCESSO_CONSULTA) REFERENCES Processos.PROCESSO_CONSULTAS (ID_PROCESSO_CONSULTA)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_ANEXOS add  foreign key (ID_MENSAGEM) REFERENCES Processos.PROCESSO_FORUM (ID_MENSAGEM)  on update restrict  on delete restrict ;

ALTER TABLE Processos.PROCESSO_CONSULTAS add  foreign key (ID_MENSAGEM_PARECER) REFERENCES Processos.PROCESSO_FORUM (ID_MENSAGEM)  on update restrict  on delete restrict ;

-- Referências compostas que impedem associações cruzadas entre processos e documentos.
ALTER TABLE Processos.PROTOCOLO_VERSAO_DOCUMENTOS ADD CONSTRAINT fk_versao_documento_correspondente FOREIGN KEY (ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_PROTOCOLO_DOCUMENTO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_PROTOCOLO_DOCUMENTO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_VARIAVEIS_ATUAIS ADD CONSTRAINT fk_variavel_atual_valor FOREIGN KEY (ID_PROCESSO_ETAPA, ID_VARIAVEL) REFERENCES Processos.PROCESSO_VARIAVEL_VALORES (ID_PROCESSO_ETAPA, ID_VARIAVEL) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_VARIAVEIS_ATUAIS ADD CONSTRAINT fk_variavel_atual_etapa_processo FOREIGN KEY (ID_PROCESSO_ETAPA, ID_PROCESSO) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA, ID_PROCESSO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_DOCUMENTO ADD CONSTRAINT fk_pd_etapa_processo FOREIGN KEY (ID_PROCESSO_ETAPA, ID_PROCESSO) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA, ID_PROCESSO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS ADD CONSTRAINT fk_pe_caminho_origem_processo FOREIGN KEY (ID_PROCESSO_ETAPA_ORIGEM, ID_PROCESSO) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA, ID_PROCESSO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS ADD CONSTRAINT fk_pe_caminho_destino_processo FOREIGN KEY (ID_PROCESSO_ETAPA, ID_PROCESSO) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA, ID_PROCESSO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_CONSULTAS ADD CONSTRAINT fk_pc_etapa_processo FOREIGN KEY (ID_PROCESSO_ETAPA, ID_PROCESSO) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA, ID_PROCESSO) ON UPDATE RESTRICT ON DELETE RESTRICT;

-- Domínios fechados já definidos na modelagem funcional.
ALTER TABLE Processos.PROTOCOLO_VARIAVEIS ADD CONSTRAINT ck_protocolo_variavel_dado CHECK (TP_DADO IN ('S', 'I', 'R', 'M', 'V', 'B', 'O', 'C', 'D', 'H', 'T'));
ALTER TABLE Processos.FORMULARIO_VARIAVEIS ADD CONSTRAINT ck_formulario_apresentacao CHECK (TP_APRESENTACAO IN ('1', '2', '3', '4', '5', '6'));
ALTER TABLE Processos.ENCAMINHAMENTOS ADD CONSTRAINT ck_encaminhamento_tipo CHECK (TP_ENCAMINHAMENTO IN ('E', 'T', 'C'));
ALTER TABLE Processos.PROTOCOLO_VERSOES ADD CONSTRAINT ck_protocolo_versao_numero CHECK (NR_VERSAO = -1 OR NR_VERSAO > 0);
ALTER TABLE Processos.PROCESSO_ETAPAS ADD CONSTRAINT ck_processo_etapa_passagem CHECK (NR_PASSAGEM > 0);
ALTER TABLE Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS ADD CONSTRAINT ck_processo_encaminhamento_passagem CHECK (NR_PASSAGEM_DESTINO > 0);
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS ADD CONSTRAINT ck_pdf_campo_dimensoes CHECK (VL_LARGURA > 0 AND VL_ALTURA > 0);

-- M-18 (23/12/2026): FORM 1173 — anexos juntados ao documento, assinatura, código da etapa, condição do campo.
CREATE TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS
(
	ID_PROCESSO_ANEXO UUID NOT NULL,
	ID_PROTOCOLO_DOCUMENTO UUID NOT NULL,
	NR_ORDEM Smallint NOT NULL CONSTRAINT ck_documento_anexo_ordem CHECK (NR_ORDEM > 0),
	ID_USUARIO_INCLUSAO UUID NOT NULL,
	DT_INCLUSAO Timestamp with time zone NOT NULL,
 primary key (ID_PROCESSO_ANEXO, ID_PROTOCOLO_DOCUMENTO)
);
ALTER TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS ADD CONSTRAINT fk_documento_anexo_anexo FOREIGN KEY (ID_PROCESSO_ANEXO) REFERENCES Processos.PROCESSO_ANEXOS (ID_PROCESSO_ANEXO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS ADD CONSTRAINT fk_documento_anexo_documento FOREIGN KEY (ID_PROTOCOLO_DOCUMENTO) REFERENCES Processos.PROTOCOLO_DOCUMENTOS (ID_PROTOCOLO_DOCUMENTO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS ADD CONSTRAINT fk_documento_anexo_usuario FOREIGN KEY (ID_USUARIO_INCLUSAO) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) ON UPDATE RESTRICT ON DELETE RESTRICT;
COMMENT ON TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS IS 'M-18: anexo do fórum (PDF ou imagem, conferido pela aplicação) que será juntado ao fim do documento na emissão, na ordem NR_ORDEM. O original continua no fórum, na pasta Anexos.';
CREATE TABLE Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS
(
	ID_ASSINATURA UUID NOT NULL,
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID NOT NULL,
	DS_ROTULO Varchar(60) NOT NULL CONSTRAINT ck_documento_assinatura_rotulo CHECK (BTRIM(DS_ROTULO) <> ''),
	NR_ORDEM Smallint NOT NULL CONSTRAINT ck_documento_assinatura_ordem CHECK (NR_ORDEM > 0),
	TP_NIVEL Char(1) NOT NULL CONSTRAINT ck_documento_assinatura_nivel CHECK (TP_NIVEL IN ('S', 'T')),
	TP_CONFIRMACAO Char(1) NOT NULL CONSTRAINT ck_documento_assinatura_confirmacao CHECK (TP_CONFIRMACAO IN ('L', 'S', 'D')),
 primary key (ID_ASSINATURA)
);
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS ADD CONSTRAINT fk_documento_assinatura_versao FOREIGN KEY (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO) ON UPDATE RESTRICT ON DELETE RESTRICT;
COMMENT ON TABLE Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS IS 'M-18: assinaturas previstas no modelo do documento ("Gerente", "Direção"). NR_ORDEM: ordem na página de registro. TP_NIVEL S simples, T carimbo de tempo (OpenTimestamps). TP_CONFIRMACAO L vale o login, S senha sempre, D senha uma vez por dia.';

CREATE TABLE Processos.PROTOCOLO_ETAPA_ASSINATURAS
(
	ID_PROTOCOLO_ETAPA UUID NOT NULL,
	ID_ASSINATURA UUID NOT NULL,
 primary key (ID_PROTOCOLO_ETAPA, ID_ASSINATURA)
);
ALTER TABLE Processos.PROTOCOLO_ETAPA_ASSINATURAS ADD CONSTRAINT fk_etapa_assinatura_etapa FOREIGN KEY (ID_PROTOCOLO_ETAPA) REFERENCES Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROTOCOLO_ETAPA_ASSINATURAS ADD CONSTRAINT fk_etapa_assinatura_assinatura FOREIGN KEY (ID_ASSINATURA) REFERENCES Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS (ID_ASSINATURA) ON UPDATE RESTRICT ON DELETE RESTRICT;
COMMENT ON TABLE Processos.PROTOCOLO_ETAPA_ASSINATURAS IS 'M-18: qual etapa assina cada assinatura prevista. Assina quem conclui a etapa. A publicação exige exatamente uma etapa por assinatura dos documentos da versão.';
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS ADD CONSTRAINT fk_pdf_campo_assinatura FOREIGN KEY (ID_ASSINATURA) REFERENCES Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS (ID_ASSINATURA) ON UPDATE RESTRICT ON DELETE RESTRICT;
CREATE TABLE Processos.PROCESSO_ASSINATURAS
(
	ID_PROCESSO_ASSINATURA UUID NOT NULL,
	ID_PROCESSO UUID NOT NULL,
	ID_PROCESSO_ETAPA UUID NOT NULL,
	ID_PESSOA UUID NOT NULL,
	ID_USUARIO_SISTEMA UUID NULL,
	ID_ASSINATURA UUID NOT NULL,
	DT_ASSINATURA Timestamp with time zone NOT NULL,
	DS_IP Varchar(45) NOT NULL,
	DS_AGENTE Text NOT NULL,
	TP_NIVEL Char(1) NOT NULL CONSTRAINT ck_processo_assinatura_nivel CHECK (TP_NIVEL IN ('S', 'T')),
	TP_CONFIRMACAO Char(1) NOT NULL CONSTRAINT ck_processo_assinatura_confirmacao CHECK (TP_CONFIRMACAO IN ('L', 'S', 'D')),
	DS_NOME_ASSINANTE Varchar(200) NOT NULL,
	DS_EXTENSO Varchar(120) NOT NULL,
	DS_RUBRICA Varchar(12) NOT NULL,
	CD_FONTE Varchar(40) NOT NULL,
	JS_DADOS JSONB NOT NULL,
	CD_HASH Char(64) NOT NULL,
	BL_CARIMBO Bytea NULL,
	DT_CONFIRMACAO_CARIMBO Timestamp with time zone NULL,
	TP_SITUACAO_CARIMBO Char(1) NULL CONSTRAINT ck_processo_assinatura_situacao_carimbo CHECK (TP_SITUACAO_CARIMBO IS NULL OR TP_SITUACAO_CARIMBO IN ('P', 'C', 'E')),
	DT_INVALIDACAO Timestamp with time zone NULL,
 primary key (ID_PROCESSO_ASSINATURA)
);
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT ck_assinatura_carimbo CHECK ((TP_NIVEL = 'S' AND TP_SITUACAO_CARIMBO IS NULL) OR (TP_NIVEL = 'T' AND TP_SITUACAO_CARIMBO IS NOT NULL));
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT fk_processo_assinatura_processo FOREIGN KEY (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT fk_processo_assinatura_etapa FOREIGN KEY (ID_PROCESSO_ETAPA) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT fk_processo_assinatura_etapa_processo FOREIGN KEY (ID_PROCESSO_ETAPA, ID_PROCESSO) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA, ID_PROCESSO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT fk_processo_assinatura_pessoa FOREIGN KEY (ID_PESSOA) REFERENCES Cadastro.PESSOAS (ID_PESSOA) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT fk_processo_assinatura_usuario FOREIGN KEY (ID_USUARIO_SISTEMA) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT fk_processo_assinatura_assinatura FOREIGN KEY (ID_ASSINATURA) REFERENCES Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS (ID_ASSINATURA) ON UPDATE RESTRICT ON DELETE RESTRICT;
CREATE UNIQUE INDEX AssinaturaValidaPorProcesso ON Processos.PROCESSO_ASSINATURAS (ID_PROCESSO, ID_ASSINATURA) WHERE DT_INVALIDACAO IS NULL;
COMMENT ON TABLE Processos.PROCESSO_ASSINATURAS IS 'M-18: registro de cada assinatura no processo. Imutável, salvo o carimbo (BL_CARIMBO, TP_SITUACAO_CARIMBO, DT_CONFIRMACAO_CARIMBO) e a invalidação (DT_INVALIDACAO, p. ex. a etapa voltou). Uma válida por assinatura prevista e processo. Nome, extenso, rubrica e fonte: cópia do momento. JS_DADOS: campos e valores daquele documento, forma canônica; CD_HASH: SHA-256 de JS_DADOS + assinante + data.';
COMMENT ON COLUMN Processos.PROCESSO_ASSINATURAS.ID_USUARIO_SISTEMA IS 'Usuário que assinou, quando a pessoa é usuário (sempre, por enquanto). A pessoa do usuário é ID_PESSOA.';
COMMENT ON COLUMN Processos.PROCESSO_ASSINATURAS.TP_SITUACAO_CARIMBO IS 'Só no nível T: P pendente, C confirmado, E erro.';
CREATE UNIQUE INDEX DocumentoPorVerificacao ON Processos.PROCESSO_DOCUMENTO (CD_VERIFICACAO);
CREATE UNIQUE INDEX EtapaPorCodigo ON Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_VERSAO, CD_ETAPA);
COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.JS_CONDICAO IS 'M-18/M-19: condição para mostrar o campo. {"modo":"T|Q","regras":[{"idVariavel":"<uuid>","operador":"E|N|C|>|>=|<|<=","valor":"...","moeda":"BRL só em Valor monetário"}]}. T todas, Q qualquer. E =, N !=, C contém (só Múltipla escolha); > >= < <= em número, valor monetário, data, hora e data e hora. Valores: S/N, código da opção, número com ponto, AAAA-MM-DD, HH:MM, AAAA-MM-DDTHH:MM. Nulo: sempre aparece. Validada por Processos.erro_condicao.';
COMMENT ON COLUMN Processos.PROCESSO_DOCUMENTO.JS_ANEXOS_JUNTADOS IS 'M-18: o que entrou de fato na emissão: [{"idAnexo","ordem","hash"}].';
COMMENT ON COLUMN Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS.ID_ASSINATURA IS 'M-18: o espaço mostra uma assinatura do mesmo modelo. No máximo uma origem: variável, dado da instituição ou assinatura. JS_APRESENTACAO: {"forma":"extenso|rubrica","data":true,"nome":true}.';
COMMENT ON COLUMN Processos.PROCESSO_DOCUMENTO.CD_VERIFICACAO IS 'M-18: código da verificação pública do documento emitido (QR code da página de registro).';
COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.CD_ETAPA IS 'M-18: código estável da etapa, único na versão. Gerado do título ao criar (se a aplicação não enviar), copiado ao criar nova versão, não muda quando a etapa é renomeada. Usado pela data automática "conclusão da etapa" e para ligar as versões.';

-- O usuário da aplicação manipula dados; a estrutura pertence a outro papel.
REVOKE CREATE ON SCHEMA Processos FROM PUBLIC;
REVOKE CREATE ON SCHEMA Processos FROM carlos;
REVOKE TRIGGER ON ALL TABLES IN SCHEMA Processos FROM carlos;
GRANT USAGE ON SCHEMA Processos TO carlos;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA Processos TO carlos;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA Processos TO carlos;
ALTER DEFAULT PRIVILEGES IN SCHEMA Processos GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO carlos;
ALTER DEFAULT PRIVILEGES IN SCHEMA Processos GRANT USAGE, SELECT ON SEQUENCES TO carlos;

COMMIT;
