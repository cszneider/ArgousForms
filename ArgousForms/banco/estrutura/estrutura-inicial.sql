/*
Created		01/07/2026
Modified		23/11/2026
Project		
Model		
Company		
Author		
Version		
Database		PostgreSQL 7 
*/

BEGIN;
CREATE SCHEMA IF NOT EXISTS Cadastro;
CREATE SCHEMA IF NOT EXISTS Docs;

DROP TABLE IF EXISTS Cadastro.RECURSOS_INSTITUICAO;
DROP TABLE IF EXISTS Cadastro.INTEGRACAO_CACHE;
DROP TABLE IF EXISTS Cadastro.INTEGRACAO_TENTATIVAS;
DROP TABLE IF EXISTS Cadastro.INTEGRACAO_CONSULTAS;
DROP TABLE IF EXISTS Cadastro.CHAVES_WEBHOOK;
DROP TABLE IF EXISTS Cadastro.INSTITUICAO;
DROP TABLE IF EXISTS Docs.ARQUIVO_TAGS;
DROP TABLE IF EXISTS Docs.TAGS_ARQUIVO;
DROP TABLE IF EXISTS Docs.ARQUIVOS_ATRIBUTOS;
DROP TABLE IF EXISTS Docs.ATRIBUTO_VALORES;
DROP TABLE IF EXISTS Docs.ATRIBUTOS;
DROP TABLE IF EXISTS Docs.ARQUIVO_PERMISSOES;
DROP TABLE IF EXISTS Docs.ARQUIVO_VERSOES;
DROP TABLE IF EXISTS Docs.ARQUIVOS;
DROP TABLE IF EXISTS Docs.PASTA_PERMISSOES;
DROP TABLE IF EXISTS Docs.PASTA_GESTORES;
DROP TABLE IF EXISTS Docs.PASTAS;
DROP TABLE IF EXISTS Cadastro.VINCULO_TAGS;
DROP TABLE IF EXISTS Cadastro.USUARIO_TAGS;
DROP TABLE IF EXISTS Cadastro.GRUPO_TAGS;
DROP TABLE IF EXISTS Cadastro.TAGS;
DROP TABLE IF EXISTS Cadastro.USUARIO_GRUPOS;
DROP TABLE IF EXISTS Cadastro.GRUPOS;
DROP TABLE IF EXISTS Cadastro.PESSOAS_ASSINATURAS;
DROP TABLE IF EXISTS Cadastro.PESSOA_IDENTIFICACOES;
DROP TABLE IF EXISTS Cadastro.TIPOS_IDENTIFICACAO;
DROP TABLE IF EXISTS Cadastro.PESSOA_NACIONALIDADES;
DROP TABLE IF EXISTS Cadastro.PAISES;
DROP TABLE IF EXISTS Cadastro.USUARIO_PERFIS;
DROP TABLE IF EXISTS Cadastro.HISTORICO_LOGINS;
DROP TABLE IF EXISTS Cadastro.USUARIO_ORIGENS_LOGIN;
DROP TABLE IF EXISTS Cadastro.CONFIRMACOES_EMAIL;
DROP TABLE IF EXISTS Cadastro.USUARIOS_SISTEMA;
DROP TABLE IF EXISTS Cadastro.PESSOAS;
DROP TABLE IF EXISTS Cadastro.VARIAVEIS_INSTITUICAO;
DROP TABLE IF EXISTS Cadastro.ORIGENS_LOGIN;
DROP TABLE IF EXISTS Cadastro.PERFIL_PERMISSOES;
DROP TABLE IF EXISTS Cadastro.PERFIL_PAPEIS;
DROP TABLE IF EXISTS Cadastro.PERFIS;
DROP TABLE IF EXISTS Cadastro.PAPEL_PERMISSOES;
DROP TABLE IF EXISTS Cadastro.PAPEIS;
DROP TABLE IF EXISTS Cadastro.PERMISSOES;
DROP TABLE IF EXISTS Cadastro.PROGRAMAS;

Create table  Cadastro.USUARIOS_SISTEMA
(
	ID_USUARIO_SISTEMA UUID NOT NULL,
	ID_PESSOA UUID NOT NULL UNIQUE ,
	DS_EMAIL Varchar(120) NOT NULL UNIQUE ,
	CD_HASH_SENHA Varchar(255) NULL ,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_EXCLUSAO Timestamp NULL ,
	DS_CELULAR Varchar(30) NULL Constraint uk_usuarios_celular UNIQUE ,
	SN_EMAIL_INSTITUCIONAL Boolean NOT NULL Default true,
	SN_CELULAR_INSTITUCIONAL Boolean NOT NULL Default false,
 primary key (ID_USUARIO_SISTEMA)
);

-- M-16: o usuário guarda só o acesso; nome, nascimento e demais dados pessoais ficam em PESSOAS.
COMMENT ON COLUMN Cadastro.USUARIOS_SISTEMA.DS_EMAIL IS 'E-mail de login (obrigatório e único).';
COMMENT ON COLUMN Cadastro.USUARIOS_SISTEMA.DS_CELULAR IS 'Celular para convite e códigos; único quando preenchido.';
COMMENT ON COLUMN Cadastro.USUARIOS_SISTEMA.SN_EMAIL_INSTITUCIONAL IS 'Verdadeiro: só a empresa altera o e-mail. Falso: o usuário altera, com confirmação por código.';
COMMENT ON COLUMN Cadastro.USUARIOS_SISTEMA.SN_CELULAR_INSTITUCIONAL IS 'Verdadeiro: só a empresa altera o celular. Falso: o usuário altera, com confirmação por código.';

Create table  Cadastro.HISTORICO_LOGINS
(
	ID_LOGIN UUID NOT NULL,
	ID_USUARIO_ORIGEM_LOGIN UUID NOT NULL,
	CD_BEARER_SHA256 Varchar(64) NOT NULL Constraint uk_historico_logins_bearer UNIQUE ,
	DT_LOGIN Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_VALIDADE Timestamp NOT NULL Default CURRENT_TIMESTAMP + INTERVAL '7 days',
	DT_ULTIMO_ACESSO Timestamp NULL ,
	DT_REVOGACAO Timestamp NULL ,
	DS_ENDERECO_IP Varchar(45) NOT NULL,
	DS_USER_AGENT Text NOT NULL,
	DS_DADOS_NAVEGADOR JSONB NULL ,
 primary key (ID_LOGIN)
);

Create table  Cadastro.PROGRAMAS
(
	ID_PROGRAMA UUID NOT NULL,
	ID_PROGRAMA_PAI UUID NULL ,
	CD_PROGRAMA Varchar(70) NOT NULL Constraint uk_programas_codigo UNIQUE ,
	DS_NOME Varchar(120) NOT NULL,
	DS_DESCRICAO Text NOT NULL,
	TP_PROGRAMA Char(1) NOT NULL,
	DS_ROTA_INTERFACE Varchar(200) NULL ,
	SN_ATIVO Boolean NOT NULL Default TRUE,
	DT_INCLUSAO Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_ALTERACAO Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_EXCLUSAO Timestamp NULL ,
 primary key (ID_PROGRAMA)
);

Create table  Cadastro.PERMISSOES
(
	ID_PERMISSAO UUID NOT NULL,
	ID_PROGRAMA UUID NOT NULL,
	CD_PERMISSAO Varchar(120) NOT NULL Constraint uk_permissoes_codigo UNIQUE ,
	DS_NOME Varchar(120) NOT NULL,
	DS_DESCRICAO Text NOT NULL,
	CD_ACAO Varchar(30) NOT NULL,
	SN_SENSIVEL Boolean NOT NULL Default FALSE,
	SN_REQUER_CONFIRMACAO Boolean NOT NULL Default FALSE,
	SN_ATIVA Boolean NOT NULL Default TRUE,
	DT_INCLUSAO Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_ALTERACAO Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_EXCLUSAO Timestamp NULL ,
 primary key (ID_PERMISSAO)
);

Create table  Cadastro.PAPEIS
(
	ID_PAPEL UUID NOT NULL,
	CD_PAPEL Varchar(70) NOT NULL Constraint uk_papeis_codigo UNIQUE ,
	DS_NOME Varchar(120) NOT NULL,
	DS_DESCRICAO Text NOT NULL,
	SN_SISTEMA Boolean NOT NULL Default FALSE,
	SN_ATIVO Boolean NOT NULL Default TRUE,
	DT_INCLUSAO Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_ALTERACAO Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_EXCLUSAO Timestamp NULL ,
 primary key (ID_PAPEL)
);

Create table  Cadastro.PAPEL_PERMISSOES
(
	ID_PAPEL_PERMISSAO UUID NOT NULL,
	ID_PAPEL UUID NOT NULL,
	ID_PERMISSAO UUID NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_EXCLUSAO Timestamp NULL ,
 primary key (ID_PAPEL_PERMISSAO)
);

Create table  Cadastro.PERFIS
(
	ID_PERFIL UUID NOT NULL,
	CD_PERFIL Varchar(70) NOT NULL Constraint uk_perfis_codigo UNIQUE ,
	DS_NOME Varchar(120) NOT NULL,
	DS_DESCRICAO Text NOT NULL,
	SN_SISTEMA Boolean NOT NULL Default FALSE,
	SN_ATIVO Boolean NOT NULL Default TRUE,
	DT_INCLUSAO Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_ALTERACAO Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_EXCLUSAO Timestamp NULL ,
 primary key (ID_PERFIL)
);

Create table  Cadastro.PERFIL_PAPEIS
(
	ID_PERFIL_PAPEL UUID NOT NULL,
	ID_PERFIL UUID NOT NULL,
	ID_PAPEL UUID NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_EXCLUSAO Timestamp NULL ,
 primary key (ID_PERFIL_PAPEL)
);

Create table  Cadastro.PERFIL_PERMISSOES
(
	ID_PERFIL_PERMISSAO UUID NOT NULL,
	ID_PERFIL UUID NOT NULL,
	ID_PERMISSAO UUID NOT NULL,
	TP_EFEITO Char(1) NOT NULL Constraint ck_perfil_permissoes_efeito Check (TP_EFEITO IN ('C','N') ),
	DS_JUSTIFICATIVA Text NULL ,
	DT_INCLUSAO Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_EXCLUSAO Timestamp NULL ,
 primary key (ID_PERFIL_PERMISSAO)
);

Create table  Cadastro.USUARIO_PERFIS
(
	ID_USUARIO_PERFIL UUID NOT NULL,
	ID_USUARIO_SISTEMA UUID NOT NULL,
	ID_PERFIL UUID NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL Default CURRENT_TIMESTAMP,
	DT_INICIO_VIGENCIA Timestamp NULL ,
	DT_FIM_VIGENCIA Timestamp NULL ,
	DT_REVOGACAO Timestamp NULL ,
 primary key (ID_USUARIO_PERFIL)
);

Create table  Cadastro.ORIGENS_LOGIN
(
	ID_ORIGEM_LOGIN UUID NOT NULL,
	CD_ORIGEM Smallint NOT NULL UNIQUE ,
	DS_NOME Varchar(120) NOT NULL,
	DS_DESCRICAO Text NOT NULL,
	TP_AUTENTICACAO Char(1) NOT NULL,
	SN_PERMITE_AUTOCADASTRO Boolean NOT NULL,
	SN_ATIVA Boolean NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_ALTERACAO Timestamp NOT NULL,
	DT_EXCLUSAO Timestamp NULL ,
 primary key (ID_ORIGEM_LOGIN)
);

Create table  Cadastro.USUARIO_ORIGENS_LOGIN
(
	ID_USUARIO_ORIGEM_LOGIN UUID NOT NULL,
	ID_USUARIO_SISTEMA UUID NOT NULL,
	ID_ORIGEM_LOGIN UUID NOT NULL,
	CD_USUARIO_NA_ORIGEM Varchar(255) NOT NULL,
	DS_EMAIL_ORIGEM Varchar(320) NULL ,
	SN_EMAIL_VERIFICADO Boolean NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_ULTIMO_LOGIN Timestamp NULL ,
	DT_REVOGACAO Timestamp NULL ,
 primary key (ID_USUARIO_ORIGEM_LOGIN)
);

Create table  Cadastro.INSTITUICAO
(
	ID_INSTITUICAO Smallint NOT NULL Default 1 Constraint ck_instituicoes_registro_unico Check (ID_INSTITUICAO = 1 ),
	DS_NOME Varchar(200) NOT NULL,
	NR_DIAS_PERMANENCIA_LIXEIRA Integer NOT NULL Default 30 Check (NR_DIAS_PERMANENCIA_LIXEIRA > 0),
	NR_DIAS_SESSAO_MOVEL Smallint NOT NULL Default 7 Check (NR_DIAS_SESSAO_MOVEL > 0),
	NR_DIAS_SESSAO_ABSOLUTA Smallint NOT NULL Default 60 Check (NR_DIAS_SESSAO_ABSOLUTA > 0),
	NR_DIAS_RETENCAO_LOG_INTEGRACAO Smallint NOT NULL Default 90 Check (NR_DIAS_RETENCAO_LOG_INTEGRACAO > 0),
	NR_TAMANHO_MAXIMO_ARQUIVO_BYTES BigInt NOT NULL Default 33554432 Check (NR_TAMANHO_MAXIMO_ARQUIVO_BYTES > 0),
	DT_INCLUSAO Timestamp NOT NULL,
	DT_ALTERACAO Timestamp NOT NULL,
	SN_PERMITIR_DESTINATARIOS_UNICOS Boolean NOT NULL Default true,
	CD_FUSO_HORARIO Varchar(64) NOT NULL Check (BTRIM(CD_FUSO_HORARIO) <> ''),
	DS_URL_WEBHOOK Text NULL Check (DS_URL_WEBHOOK IS NULL OR BTRIM(DS_URL_WEBHOOK) <> ''),
	DS_URL_WEBHOOK_ALTERNATIVO Text NULL Check (DS_URL_WEBHOOK_ALTERNATIVO IS NULL OR (DS_URL_WEBHOOK IS NOT NULL AND BTRIM(DS_URL_WEBHOOK_ALTERNATIVO) <> '')),
	DS_DOMINIOS_CSS_IMPORTACAO Text NULL Check (DS_DOMINIOS_CSS_IMPORTACAO IS NULL OR BTRIM(DS_DOMINIOS_CSS_IMPORTACAO) <> ''),
	ID_PASTA UUID NULL,
	TP_FORMATO_DATA Char(1) NOT NULL DEFAULT 'B' CONSTRAINT ck_instituicao_formato_data CHECK (TP_FORMATO_DATA IN ('B', 'U', 'I')),
 primary key (ID_INSTITUICAO)
);

COMMENT ON COLUMN Cadastro.INSTITUICAO.TP_FORMATO_DATA IS 'M-18: formato de data na digitação e na impressão. B dd/mm/aaaa; U mm/dd/aaaa; I aaaa-mm-dd.';

-- Chaves de integração: o segredo cifrado e seu nonce nunca são expostos em consultas.
Create table Cadastro.CHAVES_WEBHOOK
(
	ID_WEBHOOK UUID NOT NULL,
	DS_TITULO Varchar(50) NOT NULL Check (BTRIM(DS_TITULO) <> ''),
	VL_CHAVE_CIFRADA Bytea NOT NULL,
	VL_NONCE Bytea NOT NULL,
	ID_USUARIO_INCLUSAO UUID NOT NULL,
	DT_INCLUSAO Timestamp with time zone NOT NULL,
	DT_ATIVACAO Timestamp with time zone NULL,
	DT_VENCIMENTO Timestamp with time zone NULL Check (DT_VENCIMENTO IS NULL OR DT_VENCIMENTO > DT_INCLUSAO),
	ID_USUARIO_INVALIDACAO UUID NULL,
	DT_INVALIDACAO Timestamp with time zone NULL,
	primary key (ID_WEBHOOK),
	CONSTRAINT ck_chave_webhook_invalidacao CHECK ((DT_INVALIDACAO IS NULL AND ID_USUARIO_INVALIDACAO IS NULL) OR (DT_INVALIDACAO IS NOT NULL AND ID_USUARIO_INVALIDACAO IS NOT NULL AND DT_INVALIDACAO >= DT_INCLUSAO)),
	CONSTRAINT ck_chave_webhook_ativacao CHECK (DT_ATIVACAO IS NULL OR (DT_ATIVACAO >= DT_INCLUSAO AND (DT_VENCIMENTO IS NULL OR DT_ATIVACAO < DT_VENCIMENTO)))
);

Create table Cadastro.INTEGRACAO_CONSULTAS
(
	ID_REQUISICAO UUID NOT NULL,
	DT_INICIO Timestamp with time zone NOT NULL,
	DT_FIM Timestamp with time zone NULL,
	ID_USUARIO_ORIGEM UUID NULL,
	ID_PROTOCOLO UUID NULL,
	ID_PROCESSO UUID NULL,
	TP_ORIGEM Char(1) NOT NULL Check (TP_ORIGEM IN ('U', 'S')),
	CD_ACAO Varchar(30) NOT NULL Check (BTRIM(CD_ACAO) <> ''),
	CD_CONSULTA Varchar(100) NOT NULL Check (BTRIM(CD_CONSULTA) <> ''),
	TP_RESULTADO Char(1) NOT NULL Check (TP_RESULTADO IN ('P', 'S', 'N', 'C', 'E')),
	ID_CACHE Varchar(64) NULL,
	CD_ERRO Varchar(60) NULL,
	DS_ERRO Text NULL,
	primary key (ID_REQUISICAO),
	CONSTRAINT ck_integracao_consulta_usuario CHECK (TP_ORIGEM <> 'U' OR ID_USUARIO_ORIGEM IS NOT NULL),
	CONSTRAINT ck_integracao_consulta_periodo CHECK (DT_FIM IS NULL OR DT_FIM >= DT_INICIO),
	CONSTRAINT ck_integracao_consulta_pendente CHECK ((TP_RESULTADO = 'P') = (DT_FIM IS NULL))
);

Create table Cadastro.INTEGRACAO_TENTATIVAS
(
	ID_TENTATIVA UUID NOT NULL,
	ID_REQUISICAO UUID NOT NULL,
	ID_WEBHOOK UUID NOT NULL,
	TP_DESTINO Char(1) NOT NULL Check (TP_DESTINO IN ('P', 'A')),
	DT_INICIO Timestamp with time zone NOT NULL,
	DT_FIM Timestamp with time zone NULL,
	NR_STATUS_HTTP Smallint NULL Check (NR_STATUS_HTTP IS NULL OR NR_STATUS_HTTP BETWEEN 100 AND 599),
	TP_RESULTADO Char(1) NOT NULL Check (TP_RESULTADO IN ('P', 'S', 'N', 'H', 'T', 'R', 'V')),
	CD_ERRO Varchar(60) NULL,
	DS_ERRO Text NULL,
	primary key (ID_TENTATIVA),
	CONSTRAINT ck_integracao_tentativa_periodo CHECK (DT_FIM IS NULL OR DT_FIM >= DT_INICIO),
	CONSTRAINT ck_integracao_tentativa_pendente CHECK ((TP_RESULTADO = 'P') = (DT_FIM IS NULL))
);

Create unique index chave_webhook_unica_ativa on Cadastro.CHAVES_WEBHOOK ((1)) where DT_ATIVACAO IS NOT NULL AND DT_INVALIDACAO IS NULL;
Create index tentativa_integracao_por_destino on Cadastro.INTEGRACAO_TENTATIVAS (ID_REQUISICAO, TP_DESTINO);
Create index integracao_consultas_dt_fim on Cadastro.INTEGRACAO_CONSULTAS (DT_FIM);
Create index integracao_tentativas_requisicao on Cadastro.INTEGRACAO_TENTATIVAS (ID_REQUISICAO);

Create table Cadastro.INTEGRACAO_CACHE
(
	ID_CACHE Varchar(64) NOT NULL,
	ID_PROTOCOLO UUID NULL,
	CD_CONSULTA Varchar(100) NOT NULL Check (BTRIM(CD_CONSULTA) <> ''),
	DS_CHAVE Varchar(255) NOT NULL Check (BTRIM(DS_CHAVE) <> ''),
	JS_RESPOSTA JSONB NOT NULL,
	DT_CONSULTA Timestamp with time zone NOT NULL,
	DT_VALIDADE Timestamp with time zone NOT NULL,
	primary key (ID_CACHE),
	CONSTRAINT ck_integracao_cache_validade CHECK (DT_VALIDADE > DT_CONSULTA)
);

Create index integracao_cache_por_consulta on Cadastro.INTEGRACAO_CACHE (CD_CONSULTA, DS_CHAVE);
Create index integracao_cache_validade on Cadastro.INTEGRACAO_CACHE (DT_VALIDADE);
COMMENT ON TABLE Cadastro.INTEGRACAO_CACHE IS 'Cache das consultas ao ERP (GET_DATA): código da consulta + uma chave -> JSON. A validade vem do ERP na resposta; sem validade, a resposta não é guardada. ID_CACHE é o mesmo código de INTEGRACAO_CONSULTAS.ID_CACHE. ID_PROTOCOLO nulo: consulta fora de protocolo (tela de teste).';

Create table Cadastro.RECURSOS_INSTITUICAO
(
	ID_INSTITUICAO Smallint NOT NULL Default 1,
	ID_ARQUIVO_VERSAO UUID NOT NULL,
	CD_RECURSO Varchar(40) NOT NULL,
 primary key (ID_INSTITUICAO,ID_ARQUIVO_VERSAO)
);

Create unique index CodigoDoRecurso on Cadastro.RECURSOS_INSTITUICAO (CD_RECURSO);

Alter table Cadastro.RECURSOS_INSTITUICAO add foreign key (ID_INSTITUICAO) references Cadastro.INSTITUICAO (ID_INSTITUICAO) on update restrict on delete restrict;

Create table Cadastro.VARIAVEIS_INSTITUICAO
(
	ID_ATRIBUTO Serial NOT NULL,
	ID_ATRIBUTO_PAI Integer NULL,
	CD_NOME_TECNICO Varchar(21) NOT NULL,
	TP_ATRIBUTO Char(1) NOT NULL,
	VL_ATRIBUTO Varchar(255) NULL Check (TP_ATRIBUTO IS NOT NULL AND ((TP_ATRIBUTO = 'G' AND VL_ATRIBUTO IS NULL) OR (TP_ATRIBUTO = 'V' AND VL_ATRIBUTO IS NOT NULL AND BTRIM(VL_ATRIBUTO) <> ''))),
	DT_INCLUSAO Timestamp with time zone NOT NULL,
	DT_ALTERACAO Timestamp with time zone NOT NULL,
	DT_INVALIDACAO Timestamp with time zone NULL,
 primary key (ID_ATRIBUTO)
);

Comment on table Cadastro.VARIAVEIS_INSTITUICAO Is 'Variáveis globais da instituição cliente. Package: br.com.argousForms.model.persistencia.cadastro';
Comment on column Cadastro.VARIAVEIS_INSTITUICAO.ID_ATRIBUTO_PAI Is 'Identificador do atributo pai';
Comment on column Cadastro.VARIAVEIS_INSTITUICAO.CD_NOME_TECNICO Is 'Nome técnico do atributo';
Comment on column Cadastro.VARIAVEIS_INSTITUICAO.TP_ATRIBUTO Is 'G: grupo; V: valor';
Comment on column Cadastro.VARIAVEIS_INSTITUICAO.VL_ATRIBUTO Is 'Obrigatório para atributos de valor e nulo para grupos';

Create table  Cadastro.CONFIRMACOES_EMAIL
(
	ID_CONFIRMACAO_EMAIL UUID NOT NULL,
	ID_USUARIO_SISTEMA UUID NOT NULL,
	DS_DESTINO Varchar(120) NOT NULL,
	CD_HASH_TOKEN Varchar(64) NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_VALIDADE Timestamp NOT NULL,
	DT_CONFIRMACAO Timestamp NULL ,
	DT_REVOGACAO Timestamp NULL ,
	NR_TENTATIVAS_INVALIDAS Smallint NOT NULL Default 0,
	TP_CANAL Char(1) NOT NULL Default 'E' Constraint ck_confirmacoes_canal Check (TP_CANAL IN ('E', 'C')),
 primary key (ID_CONFIRMACAO_EMAIL)
);

COMMENT ON COLUMN Cadastro.CONFIRMACOES_EMAIL.DS_DESTINO IS 'E-mail (TP_CANAL E) ou celular (TP_CANAL C) que recebe o código.';

Create table  Cadastro.PESSOAS
(
	ID_PESSOA UUID NOT NULL,
	DS_NOME_PESSOA Varchar(255) NOT NULL,
	DS_NOME_SOCIAL Varchar(255) NULL ,
	TP_SEXO Char(1) NULL ,
	DS_END_EMAIL Varchar(120) NULL ,
	DS_TELEFONE Varchar(30) NULL ,
	DT_NASCIMENTO Date NULL ,
	DT_INCLUSAO Timestamp with time zone NOT NULL,
	DT_EXCLUSAO Timestamp with time zone NULL ,
	ID_FOTO UUID NULL ,
 primary key (ID_PESSOA)
);

-- M-18 (23/12/2026)
Create table  Cadastro.PESSOAS_ASSINATURAS
(
	ID_PESSOA UUID NOT NULL,
	DS_EXTENSO Varchar(120) NOT NULL CONSTRAINT ck_pessoa_assinatura_extenso CHECK (BTRIM(DS_EXTENSO) <> ''),
	DS_RUBRICA Varchar(12) NOT NULL CONSTRAINT ck_pessoa_assinatura_rubrica CHECK (BTRIM(DS_RUBRICA) <> ''),
	CD_FONTE Varchar(40) NOT NULL,
	DT_INCLUSAO Timestamp with time zone NOT NULL,
	DT_ALTERACAO Timestamp with time zone NOT NULL,
	DT_ULTIMA_SENHA Timestamp with time zone NULL,
 primary key (ID_PESSOA)
);
COMMENT ON TABLE Cadastro.PESSOAS_ASSINATURAS IS 'M-18: assinatura da pessoa (perfil): extenso, rubrica e fonte manuscrita do catálogo do sistema. Por pessoa, para no futuro aceitar quem não é usuário.';
COMMENT ON COLUMN Cadastro.PESSOAS_ASSINATURAS.DT_ULTIMA_SENHA IS 'Última confirmação por senha, para "senha uma vez por dia". Só faz sentido para quem é usuário; nulo para os demais.';

COMMENT ON COLUMN Cadastro.PESSOAS.ID_FOTO IS 'Foto: _id da imagem no armazenamento de arquivos (GridFS), fora da árvore de Documentos. Sem FK; a aplicação cuida da integridade.';

Create table  Cadastro.PAISES
(
	ID_PAIS Serial NOT NULL,
	CD_ISO_2 Char(2) NOT NULL,
	CD_ISO_3 Char(3) NOT NULL,
	DS_NOME Varchar(100) NOT NULL,
	DS_NOME_OFICIAL Varchar(150) NOT NULL,
	CD_TELEFONE Varchar(10) NOT NULL,
	CD_MOEDA Char(3) NOT NULL,
	CD_IDIOMA Varchar(20) NOT NULL,
	DS_CAPITAL Varchar(100) NOT NULL,
	SN_ATIVO Boolean NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
 primary key (ID_PAIS)
);

Create table  Cadastro.PESSOA_NACIONALIDADES
(
	ID_PESSOA UUID NOT NULL,
	ID_PAIS Integer NOT NULL,
 primary key (ID_PESSOA,ID_PAIS)
);

Create table  Cadastro.TIPOS_IDENTIFICACAO
(
	ID_TIPO_IDENTIFICACAO Serial NOT NULL,
	ID_PAIS Integer NOT NULL,
	CD_TIPO Varchar(10) NOT NULL,
	DS_NOME Varchar(70) NOT NULL,
	DS_DESCRICAO Varchar(255) NULL ,
	CD_REGEX Varchar(50) NOT NULL,
	DS_MASCARA Varchar(30) NULL ,
	SN_ATIVO Boolean NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_ALTERACAO Timestamp NOT NULL,
 primary key (ID_TIPO_IDENTIFICACAO)
);

Create table  Cadastro.PESSOA_IDENTIFICACOES
(
	ID_PESSOA UUID NOT NULL,
	ID_TIPO_IDENTIFICACAO Integer NOT NULL,
	ID_PAIS Integer NOT NULL,
	CD_IDENTIFICACAO Varchar(70) NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
 primary key (ID_PESSOA,ID_TIPO_IDENTIFICACAO)
);

Create table  Cadastro.GRUPOS
(
	ID_GRUPO Serial NOT NULL,
	ID_GRUPO_SUPERIOR Integer NULL Constraint ck_grupo_superior Check (ID_GRUPO_SUPERIOR IS NULL OR ID_GRUPO_SUPERIOR <> ID_GRUPO),
	DS_NOME_GRUPO Varchar(50) NOT NULL,
	SN_ATIVO Boolean NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_ALTERACAO Timestamp NOT NULL,
 primary key (ID_GRUPO)
);

Create table  Cadastro.USUARIO_GRUPOS
(
	ID_USUARIO_SISTEMA UUID NOT NULL,
	ID_GRUPO Integer NOT NULL,
	SN_ATIVO Boolean NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_ALTERACAO Timestamp NOT NULL,
 primary key (ID_USUARIO_SISTEMA,ID_GRUPO)
);

Create table  Cadastro.TAGS
(
	CD_TAG Varchar(30) NOT NULL,
	DS_TAG Varchar(255) NULL ,
	SN_GRUPO Boolean NOT NULL,
	SN_USUARIO Boolean NOT NULL,
	SN_VINCULO Boolean NOT NULL,
	SN_ATIVA Boolean NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_ALTERACAO Timestamp NOT NULL,
	SN_SISTEMA Boolean NOT NULL Default false,
	DS_NOME_EXIBICAO Varchar(60) NULL ,
	SN_RESTRITA Boolean NOT NULL Default false,
 primary key (CD_TAG)
);

COMMENT ON COLUMN Cadastro.GRUPOS.ID_GRUPO_SUPERIOR IS 'M-06: só em grupo departamento, e o superior também é departamento; sem ciclos (regras/validar-organizacao.sql).';
COMMENT ON COLUMN Cadastro.TAGS.SN_SISTEMA IS 'Tag usada pelo sistema (cargas/carga-tags-sistema.sql): não se exclui nem desativa; só DS_NOME_EXIBICAO muda.';
COMMENT ON COLUMN Cadastro.TAGS.DS_NOME_EXIBICAO IS 'Nome mostrado nas telas, no vocabulário da empresa (ex.: Coordenador para gestor).';
COMMENT ON COLUMN Cadastro.TAGS.SN_RESTRITA IS 'Aviso de dado sensível (LGPD) nas telas que aplicam ou mostram a tag; sem controle de visibilidade na v1.';

Create table  Cadastro.GRUPO_TAGS
(
	ID_GRUPO Integer NOT NULL,
	CD_TAG Varchar(30) NOT NULL,
	SN_ATIVA Boolean NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_ALTERACAO Timestamp NOT NULL,
 primary key (ID_GRUPO,CD_TAG)
);

Create table  Cadastro.USUARIO_TAGS
(
	ID_USUARIO_SISTEMA UUID NOT NULL,
	CD_TAG Varchar(30) NOT NULL,
	SN_ATIVA Boolean NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_ALTERACAO Timestamp NOT NULL,
 primary key (ID_USUARIO_SISTEMA,CD_TAG)
);

Create table  Cadastro.VINCULO_TAGS
(
	ID_USUARIO_SISTEMA UUID NOT NULL,
	ID_GRUPO Integer NOT NULL,
	CD_TAG Varchar(30) NOT NULL,
	SN_ATIVO Boolean NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
	DT_ALTERACAO Timestamp NOT NULL,
 primary key (ID_USUARIO_SISTEMA,ID_GRUPO,CD_TAG)
);


-- M-06: no máximo uma lotação ativa por usuário.
Create unique index LotacaoUnicaPorUsuario on Cadastro.VINCULO_TAGS (ID_USUARIO_SISTEMA) WHERE CD_TAG = 'lotacao' AND SN_ATIVO;

Create unique index PorPapelPermissao on Cadastro.PAPEL_PERMISSOES (ID_PAPEL,ID_PERMISSAO);

Create unique index porPerfilPapel on Cadastro.PERFIL_PAPEIS (ID_PERFIL,ID_PAPEL);

Create unique index PorPerfilPermissao on Cadastro.PERFIL_PERMISSOES (ID_PERFIL,ID_PERMISSAO);

Create unique index PorUsuarioPerfil on Cadastro.USUARIO_PERFIS (ID_USUARIO_SISTEMA,ID_PERFIL);

Create unique index porIDUsuarioOrigem on Cadastro.USUARIO_ORIGENS_LOGIN (CD_USUARIO_NA_ORIGEM,ID_ORIGEM_LOGIN);

Create unique index TipoNoPais on Cadastro.TIPOS_IDENTIFICACAO (ID_PAIS,CD_TIPO);

Create unique index PessoaPais on Cadastro.PESSOA_IDENTIFICACOES (ID_PESSOA,ID_PAIS);
Create unique index IdentificacaoPorPais on Cadastro.PESSOA_IDENTIFICACOES (ID_PAIS,CD_IDENTIFICACAO);

Alter table Cadastro.USUARIO_PERFIS add  foreign key (ID_USUARIO_SISTEMA) references Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;
Alter table Cadastro.USUARIO_ORIGENS_LOGIN add  foreign key (ID_USUARIO_SISTEMA) references Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;
Alter table Cadastro.CONFIRMACOES_EMAIL add  foreign key (ID_USUARIO_SISTEMA) references Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;
Alter table Cadastro.USUARIO_GRUPOS add  foreign key (ID_USUARIO_SISTEMA) references Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;
Alter table Cadastro.USUARIO_TAGS add  foreign key (ID_USUARIO_SISTEMA) references Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA)  on update restrict  on delete restrict ;
Alter table Cadastro.PROGRAMAS add  foreign key (ID_PROGRAMA_PAI) references Cadastro.PROGRAMAS (ID_PROGRAMA)  on update restrict  on delete restrict ;
Alter table Cadastro.PERMISSOES add  foreign key (ID_PROGRAMA) references Cadastro.PROGRAMAS (ID_PROGRAMA)  on update restrict  on delete restrict ;
Alter table Cadastro.PAPEL_PERMISSOES add  foreign key (ID_PERMISSAO) references Cadastro.PERMISSOES (ID_PERMISSAO)  on update restrict  on delete restrict ;
Alter table Cadastro.PERFIL_PERMISSOES add  foreign key (ID_PERMISSAO) references Cadastro.PERMISSOES (ID_PERMISSAO)  on update restrict  on delete restrict ;
Alter table Cadastro.PAPEL_PERMISSOES add  foreign key (ID_PAPEL) references Cadastro.PAPEIS (ID_PAPEL)  on update restrict  on delete restrict ;
Alter table Cadastro.PERFIL_PAPEIS add  foreign key (ID_PAPEL) references Cadastro.PAPEIS (ID_PAPEL)  on update restrict  on delete restrict ;
Alter table Cadastro.PERFIL_PAPEIS add  foreign key (ID_PERFIL) references Cadastro.PERFIS (ID_PERFIL)  on update restrict  on delete restrict ;
Alter table Cadastro.PERFIL_PERMISSOES add  foreign key (ID_PERFIL) references Cadastro.PERFIS (ID_PERFIL)  on update restrict  on delete restrict ;
Alter table Cadastro.USUARIO_PERFIS add  foreign key (ID_PERFIL) references Cadastro.PERFIS (ID_PERFIL)  on update restrict  on delete restrict ;
Alter table Cadastro.USUARIO_ORIGENS_LOGIN add  foreign key (ID_ORIGEM_LOGIN) references Cadastro.ORIGENS_LOGIN (ID_ORIGEM_LOGIN)  on update restrict  on delete restrict ;
Alter table Cadastro.HISTORICO_LOGINS add  foreign key (ID_USUARIO_ORIGEM_LOGIN) references Cadastro.USUARIO_ORIGENS_LOGIN (ID_USUARIO_ORIGEM_LOGIN)  on update restrict  on delete restrict ;
Alter table Cadastro.USUARIOS_SISTEMA add  foreign key (ID_PESSOA) references Cadastro.PESSOAS (ID_PESSOA)  on update restrict  on delete restrict ;
Alter table Cadastro.PESSOA_NACIONALIDADES add  foreign key (ID_PESSOA) references Cadastro.PESSOAS (ID_PESSOA)  on update restrict  on delete restrict ;
ALTER TABLE Cadastro.PESSOAS_ASSINATURAS ADD CONSTRAINT fk_pessoa_assinatura_pessoa FOREIGN KEY (ID_PESSOA) REFERENCES Cadastro.PESSOAS (ID_PESSOA) ON UPDATE RESTRICT ON DELETE RESTRICT;
Alter table Cadastro.PESSOA_IDENTIFICACOES add  foreign key (ID_PESSOA) references Cadastro.PESSOAS (ID_PESSOA)  on update restrict  on delete restrict ;
Alter table Cadastro.PESSOA_NACIONALIDADES add  foreign key (ID_PAIS) references Cadastro.PAISES (ID_PAIS)  on update restrict  on delete restrict ;
Alter table Cadastro.TIPOS_IDENTIFICACAO add  foreign key (ID_PAIS) references Cadastro.PAISES (ID_PAIS)  on update restrict  on delete restrict ;
Alter table Cadastro.PESSOA_IDENTIFICACOES add  foreign key (ID_PAIS) references Cadastro.PAISES (ID_PAIS)  on update restrict  on delete restrict ;
Alter table Cadastro.PESSOA_IDENTIFICACOES add  foreign key (ID_TIPO_IDENTIFICACAO) references Cadastro.TIPOS_IDENTIFICACAO (ID_TIPO_IDENTIFICACAO)  on update restrict  on delete restrict ;
Alter table Cadastro.GRUPOS add  foreign key (ID_GRUPO_SUPERIOR) references Cadastro.GRUPOS (ID_GRUPO)  on update restrict  on delete restrict ;
Alter table Cadastro.USUARIO_GRUPOS add  foreign key (ID_GRUPO) references Cadastro.GRUPOS (ID_GRUPO)  on update restrict  on delete restrict ;
Alter table Cadastro.GRUPO_TAGS add  foreign key (ID_GRUPO) references Cadastro.GRUPOS (ID_GRUPO)  on update restrict  on delete restrict ;
Alter table Cadastro.VINCULO_TAGS add  foreign key (ID_USUARIO_SISTEMA,ID_GRUPO) references Cadastro.USUARIO_GRUPOS (ID_USUARIO_SISTEMA,ID_GRUPO)  on update restrict  on delete restrict ;
Alter table Cadastro.GRUPO_TAGS add  foreign key (CD_TAG) references Cadastro.TAGS (CD_TAG)  on update restrict  on delete restrict ;
Alter table Cadastro.USUARIO_TAGS add  foreign key (CD_TAG) references Cadastro.TAGS (CD_TAG)  on update restrict  on delete restrict ;
Alter table Cadastro.VINCULO_TAGS add  foreign key (CD_TAG) references Cadastro.TAGS (CD_TAG)  on update restrict  on delete restrict ;
Alter table Cadastro.VARIAVEIS_INSTITUICAO add foreign key (ID_ATRIBUTO_PAI) references Cadastro.VARIAVEIS_INSTITUICAO (ID_ATRIBUTO) on update restrict on delete restrict;
Alter table Cadastro.CHAVES_WEBHOOK add constraint fk_chave_webhook_usuario_inclusao foreign key (ID_USUARIO_INCLUSAO) references Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) on update restrict on delete restrict;
Alter table Cadastro.CHAVES_WEBHOOK add constraint fk_chave_webhook_usuario_invalidacao foreign key (ID_USUARIO_INVALIDACAO) references Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) on update restrict on delete restrict;
Alter table Cadastro.INTEGRACAO_CONSULTAS add constraint fk_integracao_consulta_usuario foreign key (ID_USUARIO_ORIGEM) references Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) on update restrict on delete restrict;
Alter table Cadastro.INTEGRACAO_TENTATIVAS add constraint fk_integracao_tentativa_consulta foreign key (ID_REQUISICAO) references Cadastro.INTEGRACAO_CONSULTAS (ID_REQUISICAO) on update restrict on delete restrict;
Alter table Cadastro.INTEGRACAO_TENTATIVAS add constraint fk_integracao_tentativa_chave foreign key (ID_WEBHOOK) references Cadastro.CHAVES_WEBHOOK (ID_WEBHOOK) on update restrict on delete restrict;

Create or replace function Cadastro.validar_ciclo_chave_webhook() returns trigger language plpgsql as $$
begin
    if TG_OP = 'DELETE' then
        raise exception 'Chaves de webhook devem ser invalidadas, não excluídas.';
    end if;

    if TG_OP = 'UPDATE' then
        if NEW.ID_WEBHOOK IS DISTINCT FROM OLD.ID_WEBHOOK
            or NEW.VL_CHAVE_CIFRADA IS DISTINCT FROM OLD.VL_CHAVE_CIFRADA
            or NEW.VL_NONCE IS DISTINCT FROM OLD.VL_NONCE
            or NEW.ID_USUARIO_INCLUSAO IS DISTINCT FROM OLD.ID_USUARIO_INCLUSAO
            or NEW.DT_INCLUSAO IS DISTINCT FROM OLD.DT_INCLUSAO
            or NEW.DT_ATIVACAO IS DISTINCT FROM OLD.DT_ATIVACAO and OLD.DT_ATIVACAO IS NOT NULL
            or NEW.DT_INVALIDACAO IS DISTINCT FROM OLD.DT_INVALIDACAO and OLD.DT_INVALIDACAO IS NOT NULL then
            raise exception 'Identidade, segredo e eventos já registrados da chave são imutáveis.';
        end if;
        if OLD.DT_INVALIDACAO IS NOT NULL and NEW.ID_USUARIO_INVALIDACAO IS DISTINCT FROM OLD.ID_USUARIO_INVALIDACAO then
            raise exception 'A invalidação da chave é definitiva.';
        end if;
    end if;

    if NEW.DT_INVALIDACAO IS NOT NULL and NEW.DT_ATIVACAO IS NOT NULL and NEW.DT_INVALIDACAO < NEW.DT_ATIVACAO then
        raise exception 'A invalidação não pode anteceder a ativação.';
    end if;
    return NEW;
end;
$$;
Create trigger trg_validar_ciclo_chave_webhook before insert or update or delete on Cadastro.CHAVES_WEBHOOK for each row execute function Cadastro.validar_ciclo_chave_webhook();

-- A rotina não é agendada pelo banco; o serviço de manutenção deve chamá-la periodicamente.
Create or replace function Cadastro.limpar_historico_integracao() returns integer language plpgsql as $$
declare
    eliminadas integer;
begin
    delete from Cadastro.INTEGRACAO_TENTATIVAS t using Cadastro.INTEGRACAO_CONSULTAS c, Cadastro.INSTITUICAO i
     where t.ID_REQUISICAO = c.ID_REQUISICAO
       and c.DT_FIM < CURRENT_TIMESTAMP - make_interval(days => i.NR_DIAS_RETENCAO_LOG_INTEGRACAO);
    delete from Cadastro.INTEGRACAO_CONSULTAS c using Cadastro.INSTITUICAO i
     where c.DT_FIM < CURRENT_TIMESTAMP - make_interval(days => i.NR_DIAS_RETENCAO_LOG_INTEGRACAO);
    get diagnostics eliminadas = ROW_COUNT;
    return eliminadas;
end;
$$;

-- Executar a estrutura com um proprietário distinto do usuário da aplicação.
REVOKE CREATE ON SCHEMA Cadastro FROM PUBLIC;
REVOKE CREATE ON SCHEMA Cadastro FROM carlos;
REVOKE TRIGGER ON ALL TABLES IN SCHEMA Cadastro FROM carlos;
GRANT USAGE ON SCHEMA Cadastro TO carlos;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA Cadastro TO carlos;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA Cadastro TO carlos;

-- Aplica-se apenas aos objetos criados futuramente pelo papel que executa este DDL.
ALTER DEFAULT PRIVILEGES IN SCHEMA Cadastro
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO carlos;
ALTER DEFAULT PRIVILEGES IN SCHEMA Cadastro
    GRANT USAGE, SELECT ON SEQUENCES TO carlos;

COMMIT;
