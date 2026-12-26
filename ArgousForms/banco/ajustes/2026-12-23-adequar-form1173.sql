-- Ajuste 23/12/2026 — M-18: primeiro documento real (FORM 1173 — Solicitação de Desligamento).
-- Conferido com o DDL do CASE de 23/12/2026. Roda em qualquer cliente (psql, DBeaver), como proprietário dos schemas.
-- Pode rodar mais de uma vez.
--   a) FORMULARIO_VARIAVEIS.JS_CONDICAO (condição simples para mostrar o campo) + validação
--   b) INSTITUICAO.TP_FORMATO_DATA
--   c) PROCESSO_DOCUMENTO_ANEXOS, PROCESSO_DOCUMENTO.JS_ANEXOS_JUNTADOS
--   d) assinatura: PESSOAS_ASSINATURAS, PROTOCOLO_DOCUMENTO_ASSINATURAS, PROTOCOLO_ETAPA_ASSINATURAS,
--      PROTOCOLO_DOCUMENTO_PDF_CAMPOS.ID_ASSINATURA, PROCESSO_ASSINATURAS, PROCESSO_DOCUMENTO.CD_VERIFICACAO
--   e) PROTOCOLOS_ETAPAS.CD_ETAPA: preenche as etapas existentes pelo título e passa a NOT NULL
-- Dados existentes: só CD_ETAPA é preenchido. Nada é apagado.
BEGIN;

-- a) Condição simples ------------------------------------------------------------------------------
ALTER TABLE Processos.FORMULARIO_VARIAVEIS ADD COLUMN IF NOT EXISTS JS_CONDICAO JSONB NULL;
ALTER TABLE Processos.FORMULARIO_VARIAVEIS DROP CONSTRAINT IF EXISTS ck_formulario_condicao;
ALTER TABLE Processos.FORMULARIO_VARIAVEIS ADD CONSTRAINT ck_formulario_condicao CHECK (JS_CONDICAO IS NULL OR jsonb_typeof(JS_CONDICAO) = 'object');
COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.JS_CONDICAO IS 'M-18: condição para mostrar o campo. {"modo":"T|Q","regras":[{"idVariavel":"<uuid>","operador":"E|N|C","valor":"S|N|<código da opção>"}]}. T todas, Q qualquer. E é, N não é (Sim/Não e Lista); C contém (Múltipla escolha). Nulo: sempre aparece. Ferramenta permanente; o script, quando houver motor, soma-se a ela.';

-- b) Formato de data da empresa --------------------------------------------------------------------
ALTER TABLE Cadastro.INSTITUICAO ADD COLUMN IF NOT EXISTS TP_FORMATO_DATA Char(1) NOT NULL DEFAULT 'B';
ALTER TABLE Cadastro.INSTITUICAO DROP CONSTRAINT IF EXISTS ck_instituicao_formato_data;
ALTER TABLE Cadastro.INSTITUICAO ADD CONSTRAINT ck_instituicao_formato_data CHECK (TP_FORMATO_DATA IN ('B', 'U', 'I'));
COMMENT ON COLUMN Cadastro.INSTITUICAO.TP_FORMATO_DATA IS 'M-18: formato de data na digitação e na impressão. B dd/mm/aaaa; U mm/dd/aaaa; I aaaa-mm-dd.';

-- c) Anexos do fórum juntados ao documento ---------------------------------------------------------
CREATE TABLE IF NOT EXISTS Processos.PROCESSO_DOCUMENTO_ANEXOS
(
	ID_PROCESSO_ANEXO UUID NOT NULL,
	ID_PROTOCOLO_DOCUMENTO UUID NOT NULL,
	NR_ORDEM Smallint NOT NULL CONSTRAINT ck_documento_anexo_ordem CHECK (NR_ORDEM > 0),
	ID_USUARIO_INCLUSAO UUID NOT NULL,
	DT_INCLUSAO Timestamp with time zone NOT NULL,
 primary key (ID_PROCESSO_ANEXO, ID_PROTOCOLO_DOCUMENTO)
);
ALTER TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS DROP CONSTRAINT IF EXISTS fk_documento_anexo_anexo;
ALTER TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS ADD CONSTRAINT fk_documento_anexo_anexo FOREIGN KEY (ID_PROCESSO_ANEXO) REFERENCES Processos.PROCESSO_ANEXOS (ID_PROCESSO_ANEXO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS DROP CONSTRAINT IF EXISTS fk_documento_anexo_documento;
ALTER TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS ADD CONSTRAINT fk_documento_anexo_documento FOREIGN KEY (ID_PROTOCOLO_DOCUMENTO) REFERENCES Processos.PROTOCOLO_DOCUMENTOS (ID_PROTOCOLO_DOCUMENTO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS DROP CONSTRAINT IF EXISTS fk_documento_anexo_usuario;
ALTER TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS ADD CONSTRAINT fk_documento_anexo_usuario FOREIGN KEY (ID_USUARIO_INCLUSAO) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) ON UPDATE RESTRICT ON DELETE RESTRICT;
COMMENT ON TABLE Processos.PROCESSO_DOCUMENTO_ANEXOS IS 'M-18: anexo do fórum (PDF ou imagem, conferido pela aplicação) que será juntado ao fim do documento na emissão, na ordem NR_ORDEM. O original continua no fórum, na pasta Anexos.';

ALTER TABLE Processos.PROCESSO_DOCUMENTO ADD COLUMN IF NOT EXISTS JS_ANEXOS_JUNTADOS JSONB NULL;
COMMENT ON COLUMN Processos.PROCESSO_DOCUMENTO.JS_ANEXOS_JUNTADOS IS 'M-18: o que entrou de fato na emissão: [{"idAnexo","ordem","hash"}].';

-- d) Assinatura ------------------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS Cadastro.PESSOAS_ASSINATURAS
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
ALTER TABLE Cadastro.PESSOAS_ASSINATURAS DROP CONSTRAINT IF EXISTS fk_pessoa_assinatura_pessoa;
ALTER TABLE Cadastro.PESSOAS_ASSINATURAS ADD CONSTRAINT fk_pessoa_assinatura_pessoa FOREIGN KEY (ID_PESSOA) REFERENCES Cadastro.PESSOAS (ID_PESSOA) ON UPDATE RESTRICT ON DELETE RESTRICT;
COMMENT ON TABLE Cadastro.PESSOAS_ASSINATURAS IS 'M-18: assinatura da pessoa (perfil): extenso, rubrica e fonte manuscrita do catálogo do sistema. Por pessoa, para no futuro aceitar quem não é usuário.';
COMMENT ON COLUMN Cadastro.PESSOAS_ASSINATURAS.DT_ULTIMA_SENHA IS 'Última confirmação por senha, para "senha uma vez por dia". Só faz sentido para quem é usuário; nulo para os demais.';

CREATE TABLE IF NOT EXISTS Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS
(
	ID_ASSINATURA UUID NOT NULL,
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID NOT NULL,
	DS_ROTULO Varchar(60) NOT NULL CONSTRAINT ck_documento_assinatura_rotulo CHECK (BTRIM(DS_ROTULO) <> ''),
	NR_ORDEM Smallint NOT NULL CONSTRAINT ck_documento_assinatura_ordem CHECK (NR_ORDEM > 0),
	TP_NIVEL Char(1) NOT NULL CONSTRAINT ck_documento_assinatura_nivel CHECK (TP_NIVEL IN ('S', 'T')),
	TP_CONFIRMACAO Char(1) NOT NULL CONSTRAINT ck_documento_assinatura_confirmacao CHECK (TP_CONFIRMACAO IN ('L', 'S', 'D')),
 primary key (ID_ASSINATURA)
);
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS DROP CONSTRAINT IF EXISTS fk_documento_assinatura_versao;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS ADD CONSTRAINT fk_documento_assinatura_versao FOREIGN KEY (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO) ON UPDATE RESTRICT ON DELETE RESTRICT;
COMMENT ON TABLE Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS IS 'M-18: assinaturas previstas no modelo do documento ("Gerente", "Direção"). NR_ORDEM: ordem na página de registro. TP_NIVEL S simples, T carimbo de tempo (OpenTimestamps). TP_CONFIRMACAO L vale o login, S senha sempre, D senha uma vez por dia.';

CREATE TABLE IF NOT EXISTS Processos.PROTOCOLO_ETAPA_ASSINATURAS
(
	ID_PROTOCOLO_ETAPA UUID NOT NULL,
	ID_ASSINATURA UUID NOT NULL,
 primary key (ID_PROTOCOLO_ETAPA, ID_ASSINATURA)
);
ALTER TABLE Processos.PROTOCOLO_ETAPA_ASSINATURAS DROP CONSTRAINT IF EXISTS fk_etapa_assinatura_etapa;
ALTER TABLE Processos.PROTOCOLO_ETAPA_ASSINATURAS ADD CONSTRAINT fk_etapa_assinatura_etapa FOREIGN KEY (ID_PROTOCOLO_ETAPA) REFERENCES Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROTOCOLO_ETAPA_ASSINATURAS DROP CONSTRAINT IF EXISTS fk_etapa_assinatura_assinatura;
ALTER TABLE Processos.PROTOCOLO_ETAPA_ASSINATURAS ADD CONSTRAINT fk_etapa_assinatura_assinatura FOREIGN KEY (ID_ASSINATURA) REFERENCES Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS (ID_ASSINATURA) ON UPDATE RESTRICT ON DELETE RESTRICT;
COMMENT ON TABLE Processos.PROTOCOLO_ETAPA_ASSINATURAS IS 'M-18: qual etapa assina cada assinatura prevista. Assina quem conclui a etapa. A publicação exige exatamente uma etapa por assinatura dos documentos da versão.';

ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS ADD COLUMN IF NOT EXISTS ID_ASSINATURA UUID NULL;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS DROP CONSTRAINT IF EXISTS fk_pdf_campo_assinatura;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS ADD CONSTRAINT fk_pdf_campo_assinatura FOREIGN KEY (ID_ASSINATURA) REFERENCES Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS (ID_ASSINATURA) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS DROP CONSTRAINT IF EXISTS ck_pdf_campo_origem;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS ADD CONSTRAINT ck_pdf_campo_origem CHECK (num_nonnulls(ID_VARIAVEL, ID_ATRIBUTO, ID_ASSINATURA) <= 1);
COMMENT ON COLUMN Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS.ID_ASSINATURA IS 'M-18: o espaço mostra uma assinatura do mesmo modelo. No máximo uma origem: variável, dado da instituição ou assinatura. JS_APRESENTACAO: {"forma":"extenso|rubrica","data":true,"nome":true}.';

CREATE TABLE IF NOT EXISTS Processos.PROCESSO_ASSINATURAS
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
ALTER TABLE Processos.PROCESSO_ASSINATURAS DROP CONSTRAINT IF EXISTS ck_assinatura_carimbo;
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT ck_assinatura_carimbo CHECK ((TP_NIVEL = 'S' AND TP_SITUACAO_CARIMBO IS NULL) OR (TP_NIVEL = 'T' AND TP_SITUACAO_CARIMBO IS NOT NULL));
ALTER TABLE Processos.PROCESSO_ASSINATURAS DROP CONSTRAINT IF EXISTS fk_processo_assinatura_processo;
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT fk_processo_assinatura_processo FOREIGN KEY (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_ASSINATURAS DROP CONSTRAINT IF EXISTS fk_processo_assinatura_etapa;
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT fk_processo_assinatura_etapa FOREIGN KEY (ID_PROCESSO_ETAPA) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_ASSINATURAS DROP CONSTRAINT IF EXISTS fk_processo_assinatura_etapa_processo;
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT fk_processo_assinatura_etapa_processo FOREIGN KEY (ID_PROCESSO_ETAPA, ID_PROCESSO) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA, ID_PROCESSO) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_ASSINATURAS DROP CONSTRAINT IF EXISTS fk_processo_assinatura_pessoa;
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT fk_processo_assinatura_pessoa FOREIGN KEY (ID_PESSOA) REFERENCES Cadastro.PESSOAS (ID_PESSOA) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_ASSINATURAS DROP CONSTRAINT IF EXISTS fk_processo_assinatura_usuario;
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT fk_processo_assinatura_usuario FOREIGN KEY (ID_USUARIO_SISTEMA) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) ON UPDATE RESTRICT ON DELETE RESTRICT;
ALTER TABLE Processos.PROCESSO_ASSINATURAS DROP CONSTRAINT IF EXISTS fk_processo_assinatura_assinatura;
ALTER TABLE Processos.PROCESSO_ASSINATURAS ADD CONSTRAINT fk_processo_assinatura_assinatura FOREIGN KEY (ID_ASSINATURA) REFERENCES Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS (ID_ASSINATURA) ON UPDATE RESTRICT ON DELETE RESTRICT;
CREATE UNIQUE INDEX IF NOT EXISTS AssinaturaValidaPorProcesso ON Processos.PROCESSO_ASSINATURAS (ID_PROCESSO, ID_ASSINATURA) WHERE DT_INVALIDACAO IS NULL;
COMMENT ON TABLE Processos.PROCESSO_ASSINATURAS IS 'M-18: registro de cada assinatura no processo. Imutável, salvo o carimbo (BL_CARIMBO, TP_SITUACAO_CARIMBO, DT_CONFIRMACAO_CARIMBO) e a invalidação (DT_INVALIDACAO, p. ex. a etapa voltou). Uma válida por assinatura prevista e processo. Nome, extenso, rubrica e fonte: cópia do momento. JS_DADOS: campos e valores daquele documento, forma canônica; CD_HASH: SHA-256 de JS_DADOS + assinante + data.';
COMMENT ON COLUMN Processos.PROCESSO_ASSINATURAS.ID_USUARIO_SISTEMA IS 'Usuário que assinou, quando a pessoa é usuário (sempre, por enquanto). A pessoa do usuário é ID_PESSOA.';
COMMENT ON COLUMN Processos.PROCESSO_ASSINATURAS.TP_SITUACAO_CARIMBO IS 'Só no nível T: P pendente, C confirmado, E erro.';

ALTER TABLE Processos.PROCESSO_DOCUMENTO ADD COLUMN IF NOT EXISTS CD_VERIFICACAO Varchar(32) NULL;
CREATE UNIQUE INDEX IF NOT EXISTS DocumentoPorVerificacao ON Processos.PROCESSO_DOCUMENTO (CD_VERIFICACAO);
COMMENT ON COLUMN Processos.PROCESSO_DOCUMENTO.CD_VERIFICACAO IS 'M-18: código da verificação pública do documento emitido (QR code da página de registro).';

GRANT SELECT, INSERT, UPDATE, DELETE ON Cadastro.PESSOAS_ASSINATURAS, Processos.PROCESSO_DOCUMENTO_ANEXOS,
  Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS, Processos.PROTOCOLO_ETAPA_ASSINATURAS, Processos.PROCESSO_ASSINATURAS TO carlos;

-- e) Código estável da etapa -----------------------------------------------------------------------
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD COLUMN IF NOT EXISTS CD_ETAPA Varchar(40) NULL;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS DROP CONSTRAINT IF EXISTS ck_etapa_codigo;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD CONSTRAINT ck_etapa_codigo CHECK (CD_ETAPA ~ '^[a-z][a-z0-9_]{0,39}$');
COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.CD_ETAPA IS 'M-18: código estável da etapa, único na versão. Gerado do título ao criar (se a aplicação não enviar), copiado ao criar nova versão, não muda quando a etapa é renomeada. Usado pela data automática "conclusão da etapa" e para ligar as versões.';

-- Regras (copiadas de regras/validar-processos.sql) ------------------------------------------------
CREATE OR REPLACE FUNCTION Processos.gerar_codigo_etapa(titulo text, versao uuid, propria uuid) RETURNS varchar LANGUAGE plpgsql AS $$
DECLARE
    base text;
    codigo text;
    n integer := 1;
BEGIN
    base := lower(translate(COALESCE(titulo, ''),
        'ÁÀÂÃÄÉÈÊËÍÌÎÏÓÒÔÕÖÚÙÛÜÇÑáàâãäéèêëíìîïóòôõöúùûüçñ',
        'AAAAAEEEEIIIIOOOOOUUUUCNaaaaaeeeeiiiiooooouuuucn'));
    base := btrim(regexp_replace(base, '[^a-z0-9]+', '_', 'g'), '_');
    IF base = '' THEN
        base := 'etapa';
    ELSIF base !~ '^[a-z]' THEN
        base := 'etapa_' || base;
    END IF;
    base := rtrim(left(base, 34), '_');
    codigo := base;
    WHILE EXISTS (SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS
                   WHERE ID_PROTOCOLO_VERSAO = versao AND CD_ETAPA = codigo AND ID_PROTOCOLO_ETAPA IS DISTINCT FROM propria) LOOP
        n := n + 1;
        codigo := base || '_' || n;
    END LOOP;
    RETURN codigo;
END;
$$;

CREATE OR REPLACE FUNCTION Processos.definir_codigo_etapa() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.CD_ETAPA IS NULL THEN
        NEW.CD_ETAPA := Processos.gerar_codigo_etapa(NEW.DS_TITULO, NEW.ID_PROTOCOLO_VERSAO, NEW.ID_PROTOCOLO_ETAPA);
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_definir_codigo_etapa ON Processos.PROTOCOLOS_ETAPAS;
CREATE TRIGGER trg_definir_codigo_etapa BEFORE INSERT ON Processos.PROTOCOLOS_ETAPAS
FOR EACH ROW EXECUTE FUNCTION Processos.definir_codigo_etapa();

-- Preenche as etapas existentes (versões publicadas incluídas: suspende a proteção só aqui, na mesma transação).
ALTER TABLE Processos.PROTOCOLOS_ETAPAS DISABLE TRIGGER trg_etapas_publicadas;
DO $$
DECLARE etapa record;
BEGIN
    FOR etapa IN SELECT ID_PROTOCOLO_ETAPA, ID_PROTOCOLO_VERSAO, DS_TITULO FROM Processos.PROTOCOLOS_ETAPAS
                  WHERE CD_ETAPA IS NULL ORDER BY ID_PROTOCOLO_VERSAO, NR_POSICAO_Y, NR_POSICAO_X, ID_PROTOCOLO_ETAPA LOOP
        UPDATE Processos.PROTOCOLOS_ETAPAS
           SET CD_ETAPA = Processos.gerar_codigo_etapa(etapa.DS_TITULO, etapa.ID_PROTOCOLO_VERSAO, etapa.ID_PROTOCOLO_ETAPA)
         WHERE ID_PROTOCOLO_ETAPA = etapa.ID_PROTOCOLO_ETAPA;
    END LOOP;
END $$;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ENABLE TRIGGER trg_etapas_publicadas;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ALTER COLUMN CD_ETAPA SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS EtapaPorCodigo ON Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_VERSAO, CD_ETAPA);

-- a) Validação da condição (usada no campo e na publicação).
CREATE OR REPLACE FUNCTION Processos.erro_condicao_campo(formulario uuid, campo uuid, condicao jsonb) RETURNS text LANGUAGE plpgsql STABLE AS $$
DECLARE
    regra jsonb;
    alvo uuid;
    tipo char(1);
    definicao jsonb;
    operador text;
    valor text;
BEGIN
    IF condicao IS NULL THEN RETURN NULL; END IF;
    IF jsonb_typeof(condicao) <> 'object' OR COALESCE(condicao ->> 'modo', '') NOT IN ('T', 'Q')
       OR jsonb_typeof(condicao -> 'regras') IS DISTINCT FROM 'array' OR jsonb_array_length(condicao -> 'regras') = 0 THEN
        RETURN 'Condição do campo mal formada: esperado {"modo":"T|Q","regras":[...]} com ao menos uma regra.';
    END IF;
    FOR regra IN SELECT r FROM jsonb_array_elements(condicao -> 'regras') r LOOP
        IF jsonb_typeof(regra) <> 'object'
           OR COALESCE(regra ->> 'idVariavel', '') !~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' THEN
            RETURN 'Regra da condição sem idVariavel válido.';
        END IF;
        alvo := (regra ->> 'idVariavel')::uuid;
        operador := COALESCE(regra ->> 'operador', '');
        valor := COALESCE(regra ->> 'valor', '');
        IF alvo = campo THEN RETURN 'A condição não pode depender do próprio campo.'; END IF;
        SELECT v.TP_DADO, vv.JS_DEFINICAO INTO tipo, definicao
          FROM Processos.FORMULARIOS f
          JOIN Processos.PROTOCOLO_VERSAO_VARIAVEIS x ON x.ID_PROTOCOLO_VERSAO = f.ID_PROTOCOLO_VERSAO AND x.ID_VARIAVEL = alvo
          JOIN Processos.PROTOCOLO_VARIAVEIS v ON v.ID_VARIAVEL = alvo
          JOIN Processos.PROTOCOLO_VARIAVEL_VERSOES vv ON vv.ID_VARIAVEL = alvo AND vv.NR_VERSAO = x.NR_VERSAO
         WHERE f.ID_FORMULARIO = formulario;
        IF NOT FOUND THEN RETURN 'A condição usa um campo que não está nesta versão do Protocolo.'; END IF;
        IF tipo NOT IN ('B', 'O', 'C') THEN
            RETURN 'A condição só usa campos Sim/Não, Lista ou Múltipla escolha.';
        END IF;
        IF (tipo IN ('B', 'O') AND operador NOT IN ('E', 'N')) OR (tipo = 'C' AND operador <> 'C') THEN
            RETURN 'Operador da condição não serve para o tipo do campo (Sim/Não e Lista: E ou N; Múltipla escolha: C).';
        END IF;
        IF tipo = 'B' AND valor NOT IN ('S', 'N') THEN
            RETURN 'Em campo Sim/Não o valor da condição é S ou N.';
        END IF;
        IF tipo IN ('O', 'C') AND NOT EXISTS (
               SELECT 1 FROM jsonb_array_elements(CASE WHEN jsonb_typeof(definicao -> 'opcoes') = 'array'
                                                       THEN definicao -> 'opcoes' ELSE '[]'::jsonb END) o
                WHERE o ->> 'codigo' = valor) THEN
            RETURN format('A opção "%s" não existe no campo da condição.', valor);
        END IF;
    END LOOP;
    RETURN NULL;
END;
$$;

CREATE OR REPLACE FUNCTION Processos.validar_formulario_variavel() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    erro text;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Processos.FORMULARIOS f JOIN Processos.PROTOCOLO_VERSAO_VARIAVEIS v
                   ON v.ID_PROTOCOLO_VERSAO = f.ID_PROTOCOLO_VERSAO WHERE f.ID_FORMULARIO = NEW.ID_FORMULARIO
                   AND v.ID_VARIAVEL = NEW.ID_VARIAVEL) THEN
        RAISE EXCEPTION 'Variável do formulário não está selecionada na versão do Protocolo.';
    END IF;
    IF NEW.ID_ELEMENTO_PAI IS NOT NULL AND NOT EXISTS (SELECT 1 FROM Processos.FORMULARIO_ELEMENTOS e
                   WHERE e.ID_ELEMENTO = NEW.ID_ELEMENTO_PAI AND e.ID_FORMULARIO = NEW.ID_FORMULARIO AND e.TP_ELEMENTO = 'C') THEN
        RAISE EXCEPTION 'O campo só pode ficar num container do mesmo formulário.';
    END IF;
    -- M-18: condição simples.
    erro := Processos.erro_condicao_campo(NEW.ID_FORMULARIO, NEW.ID_VARIAVEL, NEW.JS_CONDICAO);
    IF erro IS NOT NULL THEN RAISE EXCEPTION '%', erro; END IF;
    RETURN NEW;
END;
$$;

-- c) O anexo é de um processo cujo Protocolo tem o documento; a ordem não repete por processo e documento.
CREATE OR REPLACE FUNCTION Processos.validar_documento_anexo() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Processos.PROCESSO_ANEXOS a
                     JOIN Processos.PROCESSO_FORUM f ON f.ID_MENSAGEM = a.ID_MENSAGEM
                     JOIN Processos.PROCESSOS p ON p.ID_PROCESSO = f.ID_PROCESSO
                     JOIN Processos.PROTOCOLO_VERSAO_DOCUMENTOS d ON d.ID_PROTOCOLO_VERSAO = p.ID_PROTOCOLO_VERSAO
                    WHERE a.ID_PROCESSO_ANEXO = NEW.ID_PROCESSO_ANEXO AND d.ID_PROTOCOLO_DOCUMENTO = NEW.ID_PROTOCOLO_DOCUMENTO) THEN
        RAISE EXCEPTION 'O anexo só pode ser juntado a um documento do Protocolo do mesmo processo.';
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_validar_documento_anexo ON Processos.PROCESSO_DOCUMENTO_ANEXOS;
CREATE TRIGGER trg_validar_documento_anexo BEFORE INSERT OR UPDATE ON Processos.PROCESSO_DOCUMENTO_ANEXOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_documento_anexo();

CREATE OR REPLACE FUNCTION Processos.validar_ordem_anexos() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    processo uuid;
    repetida smallint;
BEGIN
    SELECT f.ID_PROCESSO INTO processo FROM Processos.PROCESSO_ANEXOS a
      JOIN Processos.PROCESSO_FORUM f ON f.ID_MENSAGEM = a.ID_MENSAGEM WHERE a.ID_PROCESSO_ANEXO = NEW.ID_PROCESSO_ANEXO;
    SELECT x.NR_ORDEM INTO repetida FROM Processos.PROCESSO_DOCUMENTO_ANEXOS x
      JOIN Processos.PROCESSO_ANEXOS a ON a.ID_PROCESSO_ANEXO = x.ID_PROCESSO_ANEXO
      JOIN Processos.PROCESSO_FORUM f ON f.ID_MENSAGEM = a.ID_MENSAGEM
     WHERE f.ID_PROCESSO = processo AND x.ID_PROTOCOLO_DOCUMENTO = NEW.ID_PROTOCOLO_DOCUMENTO
     GROUP BY x.NR_ORDEM HAVING count(*) > 1 LIMIT 1;
    IF repetida IS NOT NULL THEN
        RAISE EXCEPTION 'Dois anexos do mesmo documento estão na mesma posição (%).', repetida;
    END IF;
    RETURN NULL;
END;
$$;
DROP TRIGGER IF EXISTS trg_validar_ordem_anexos ON Processos.PROCESSO_DOCUMENTO_ANEXOS;
CREATE CONSTRAINT TRIGGER trg_validar_ordem_anexos AFTER INSERT OR UPDATE ON Processos.PROCESSO_DOCUMENTO_ANEXOS
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION Processos.validar_ordem_anexos();

-- d) Etapa que assina: etapa (não concentrador) e assinatura de documento do mesmo Protocolo.
CREATE OR REPLACE FUNCTION Processos.validar_etapa_assinatura() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS e
                     JOIN Processos.PROTOCOLO_VERSOES v ON v.ID_PROTOCOLO_VERSAO = e.ID_PROTOCOLO_VERSAO
                     JOIN Processos.PROTOCOLO_DOCUMENTOS d ON d.ID_PROTOCOLO = v.ID_PROTOCOLO
                     JOIN Processos.PROTOCOLO_DOCUMENTO_VERSOES dv ON dv.ID_PROTOCOLO_DOCUMENTO = d.ID_PROTOCOLO_DOCUMENTO
                     JOIN Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS a ON a.ID_PROTOCOLO_DOCUMENTO_VERSAO = dv.ID_PROTOCOLO_DOCUMENTO_VERSAO
                    WHERE e.ID_PROTOCOLO_ETAPA = NEW.ID_PROTOCOLO_ETAPA AND e.TP_BLOCO = 'E' AND a.ID_ASSINATURA = NEW.ID_ASSINATURA) THEN
        RAISE EXCEPTION 'A assinatura só pode ser dada por uma etapa (não concentrador) do mesmo Protocolo do documento.';
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_validar_etapa_assinatura ON Processos.PROTOCOLO_ETAPA_ASSINATURAS;
CREATE TRIGGER trg_validar_etapa_assinatura BEFORE INSERT OR UPDATE ON Processos.PROTOCOLO_ETAPA_ASSINATURAS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_etapa_assinatura();

DROP TRIGGER IF EXISTS trg_documento_assinaturas_publicadas ON Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS;
CREATE TRIGGER trg_documento_assinaturas_publicadas BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('documento');
DROP TRIGGER IF EXISTS trg_etapa_assinaturas_publicadas ON Processos.PROTOCOLO_ETAPA_ASSINATURAS;
CREATE TRIGGER trg_etapa_assinaturas_publicadas BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_ETAPA_ASSINATURAS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('etapa');

-- d) Espaço do PDF: assinatura do mesmo modelo.
CREATE OR REPLACE FUNCTION Processos.validar_pdf_campo() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    -- M-18: espaço de assinatura: assinatura prevista no mesmo modelo.
    IF NEW.ID_ASSINATURA IS NOT NULL THEN
        IF NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS
                        WHERE ID_ASSINATURA = NEW.ID_ASSINATURA AND ID_PROTOCOLO_DOCUMENTO_VERSAO = NEW.ID_PROTOCOLO_DOCUMENTO_VERSAO) THEN
            RAISE EXCEPTION 'O espaço só mostra assinatura prevista no mesmo modelo do documento.';
        END IF;
        RETURN NEW;
    END IF;
    -- M-17: sem variável e sem atributo (ainda não ligado) só no rascunho; a publicação recusa.
    IF NEW.ID_ATRIBUTO IS NOT NULL OR NEW.ID_VARIAVEL IS NULL THEN
        RETURN NEW;
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM Processos.PROTOCOLO_DOCUMENTO_VERSOES dv
        JOIN Processos.PROTOCOLO_DOCUMENTOS d USING (ID_PROTOCOLO_DOCUMENTO)
        JOIN Processos.PROTOCOLO_VARIAVEIS v ON v.ID_PROTOCOLO = d.ID_PROTOCOLO
        WHERE dv.ID_PROTOCOLO_DOCUMENTO_VERSAO = NEW.ID_PROTOCOLO_DOCUMENTO_VERSAO
          AND v.ID_VARIAVEL = NEW.ID_VARIAVEL
    ) THEN
        RAISE EXCEPTION 'Campo do PDF deve usar variável do mesmo Protocolo.';
    END IF;
    RETURN NEW;
END;
$$;

-- d) Registro da assinatura no processo.
CREATE OR REPLACE FUNCTION Processos.validar_processo_assinatura() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Registro de assinatura não pode ser excluído; use DT_INVALIDACAO.';
    END IF;
    IF TG_OP = 'UPDATE' THEN
        IF to_jsonb(NEW) - ARRAY['bl_carimbo', 'tp_situacao_carimbo', 'dt_confirmacao_carimbo', 'dt_invalidacao']
           <> to_jsonb(OLD) - ARRAY['bl_carimbo', 'tp_situacao_carimbo', 'dt_confirmacao_carimbo', 'dt_invalidacao'] THEN
            RAISE EXCEPTION 'Registro de assinatura é imutável (só o carimbo e a invalidação mudam).';
        END IF;
        IF OLD.DT_INVALIDACAO IS NOT NULL AND NEW.DT_INVALIDACAO IS DISTINCT FROM OLD.DT_INVALIDACAO THEN
            RAISE EXCEPTION 'Assinatura invalidada não volta a valer.';
        END IF;
        RETURN NEW;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM Processos.PROCESSO_ETAPAS pe
                     JOIN Processos.PROTOCOLO_ETAPA_ASSINATURAS ea ON ea.ID_PROTOCOLO_ETAPA = pe.ID_PROTOCOLO_ETAPA
                    WHERE pe.ID_PROCESSO_ETAPA = NEW.ID_PROCESSO_ETAPA AND ea.ID_ASSINATURA = NEW.ID_ASSINATURA) THEN
        RAISE EXCEPTION 'Esta etapa não assina esta assinatura no modelo do Protocolo.';
    END IF;
    IF NEW.ID_USUARIO_SISTEMA IS NOT NULL AND NOT EXISTS (SELECT 1 FROM Cadastro.USUARIOS_SISTEMA
                    WHERE ID_USUARIO_SISTEMA = NEW.ID_USUARIO_SISTEMA AND ID_PESSOA = NEW.ID_PESSOA) THEN
        RAISE EXCEPTION 'O usuário que assinou não é a pessoa informada.';
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_validar_processo_assinatura ON Processos.PROCESSO_ASSINATURAS;
CREATE TRIGGER trg_validar_processo_assinatura BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROCESSO_ASSINATURAS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_processo_assinatura();

-- Publicação (M-18): condições válidas, uma etapa por assinatura, espaço de assinatura conta como ligado.
CREATE OR REPLACE FUNCTION Processos.validar_versao_protocolo() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    iniciais integer;
    finais integer;
    no_fluxo record;
    sem_fim text;
    atual uuid;
    tipos text[];
    passos integer;
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.NR_VERSAO > 0 THEN RAISE EXCEPTION 'Versão publicada do Protocolo não pode ser excluída.'; END IF;
        RETURN OLD;
    END IF;

    IF TG_OP = 'UPDATE' AND OLD.NR_VERSAO > 0 THEN
        -- T17: na versão publicada só a visão do fluxo (zoom e deslocamento) pode mudar.
        IF to_jsonb(NEW) - ARRAY['vl_zoom', 'nr_visao_x', 'nr_visao_y', 'dt_alteracao']
         = to_jsonb(OLD) - ARRAY['vl_zoom', 'nr_visao_x', 'nr_visao_y', 'dt_alteracao'] THEN
            RETURN NEW;
        END IF;
        RAISE EXCEPTION 'Versão publicada do Protocolo é imutável.';
    END IF;
    IF NEW.NR_VERSAO <> -1 AND NEW.NR_VERSAO <= 0 THEN
        RAISE EXCEPTION 'NR_VERSAO deve ser -1 no rascunho ou positivo na publicação.';
    END IF;
    IF NEW.NR_VERSAO = -1 AND (NEW.ID_USUARIO_PUBLICOU IS NOT NULL OR NEW.DT_PUBLICACAO IS NOT NULL) THEN
        RAISE EXCEPTION 'Rascunho não pode conter dados de publicação.';
    END IF;
    IF NEW.ID_ETAPA_INICIAL IS NOT NULL AND NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS
            WHERE ID_PROTOCOLO_ETAPA = NEW.ID_ETAPA_INICIAL AND ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND TP_BLOCO = 'E') THEN
        RAISE EXCEPTION 'O Início deve apontar para uma etapa (não concentrador) desta versão.';
    END IF;
    IF NEW.NR_VERSAO > 0 THEN
        IF NEW.ID_USUARIO_PUBLICOU IS NULL OR NEW.DT_PUBLICACAO IS NULL THEN
            RAISE EXCEPTION 'Versão publicada requer publicador e data de publicação.';
        END IF;
        IF TG_OP = 'INSERT' THEN RAISE EXCEPTION 'Crie o rascunho antes de publicar o Protocolo.'; END IF;
        IF EXISTS (SELECT 1 FROM Processos.PROTOCOLOS WHERE ID_PROTOCOLO = NEW.ID_PROTOCOLO AND CD_PREFIXO IS NULL) THEN
            RAISE EXCEPTION 'Defina o prefixo do número dos processos antes de publicar o Protocolo.';
        END IF;

        -- M-01: o rótulo Início aponta para a etapa inicial; ela não recebe ligações; há ao menos uma etapa final.
        IF NEW.ID_ETAPA_INICIAL IS NULL THEN
            RAISE EXCEPTION 'Ligue o Início a uma etapa antes de publicar.';
        END IF;
        IF EXISTS (SELECT 1 FROM Processos.ENCAMINHAMENTOS caminho
                    WHERE caminho.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND caminho.ID_PROXIMA_ETAPA = NEW.ID_ETAPA_INICIAL) THEN
            RAISE EXCEPTION 'A etapa inicial (apontada pelo Início) não pode receber ligações de outras etapas.';
        END IF;
        SELECT count(*) FILTER (WHERE etapa.TP_BLOCO = 'E' AND etapa.ID_ENCAMINHAMENTO IS NULL)
          INTO finais FROM Processos.PROTOCOLOS_ETAPAS etapa
         WHERE etapa.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO;
        IF finais < 1 THEN
            RAISE EXCEPTION 'Publicação requer pelo menos uma etapa que leve ao fim.';
        END IF;
        -- M-17: todo espaço do PDF e toda marca do Word dos documentos desta versão ligados a um campo.
        IF EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VERSAO_DOCUMENTOS x
                     JOIN Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS c USING (ID_PROTOCOLO_DOCUMENTO_VERSAO)
                    WHERE x.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND c.ID_VARIAVEL IS NULL AND c.ID_ATRIBUTO IS NULL
                      AND c.ID_ASSINATURA IS NULL)
           OR EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VERSAO_DOCUMENTOS x
                     JOIN Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS c USING (ID_PROTOCOLO_DOCUMENTO_VERSAO)
                    WHERE x.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND c.ID_VARIAVEL IS NULL AND c.ID_ATRIBUTO IS NULL) THEN
            RAISE EXCEPTION 'Há espaço de documento (PDF ou Word) sem campo ligado. Ligue antes de publicar.';
        END IF;

        -- M-18: condições dos campos válidas (o campo da condição pode ter mudado depois de ela ser gravada).
        FOR no_fluxo IN SELECT fv.ID_FORMULARIO, fv.ID_VARIAVEL, fv.JS_CONDICAO, v.CD_VARIAVEL
                          FROM Processos.FORMULARIO_VARIAVEIS fv
                          JOIN Processos.FORMULARIOS f ON f.ID_FORMULARIO = fv.ID_FORMULARIO
                          JOIN Processos.PROTOCOLO_VARIAVEIS v ON v.ID_VARIAVEL = fv.ID_VARIAVEL
                         WHERE f.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND fv.JS_CONDICAO IS NOT NULL LOOP
            sem_fim := Processos.erro_condicao_campo(no_fluxo.ID_FORMULARIO, no_fluxo.ID_VARIAVEL, no_fluxo.JS_CONDICAO);
            IF sem_fim IS NOT NULL THEN
                RAISE EXCEPTION 'Condição do campo "%": %', no_fluxo.CD_VARIAVEL, sem_fim;
            END IF;
        END LOOP;

        -- M-18: cada assinatura prevista nos documentos da versão é dada por exatamente uma etapa da versão;
        -- e as etapas só assinam assinaturas dos documentos selecionados na versão.
        SELECT string_agg(a.DS_ROTULO, ', ' ORDER BY a.DS_ROTULO) INTO sem_fim
          FROM Processos.PROTOCOLO_VERSAO_DOCUMENTOS x
          JOIN Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS a ON a.ID_PROTOCOLO_DOCUMENTO_VERSAO = x.ID_PROTOCOLO_DOCUMENTO_VERSAO
         WHERE x.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO
           AND (SELECT count(*) FROM Processos.PROTOCOLO_ETAPA_ASSINATURAS ea
                  JOIN Processos.PROTOCOLOS_ETAPAS e ON e.ID_PROTOCOLO_ETAPA = ea.ID_PROTOCOLO_ETAPA
                 WHERE ea.ID_ASSINATURA = a.ID_ASSINATURA AND e.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO) <> 1;
        IF sem_fim IS NOT NULL THEN
            RAISE EXCEPTION 'Cada assinatura precisa de exatamente uma etapa que assina: %.', sem_fim;
        END IF;
        IF EXISTS (SELECT 1 FROM Processos.PROTOCOLO_ETAPA_ASSINATURAS ea
                     JOIN Processos.PROTOCOLOS_ETAPAS e ON e.ID_PROTOCOLO_ETAPA = ea.ID_PROTOCOLO_ETAPA
                     JOIN Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS a ON a.ID_ASSINATURA = ea.ID_ASSINATURA
                    WHERE e.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO
                      AND NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VERSAO_DOCUMENTOS x
                                       WHERE x.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO
                                         AND x.ID_PROTOCOLO_DOCUMENTO_VERSAO = a.ID_PROTOCOLO_DOCUMENTO_VERSAO)) THEN
            RAISE EXCEPTION 'Há etapa assinando documento que não está nesta versão do Protocolo.';
        END IF;

        -- M-01 (T16): o Fim é um marcador colocado pelo modelador; etapa sem saída e sem Fim não leva a lugar nenhum.
        SELECT string_agg(etapa.DS_TITULO, ', ' ORDER BY etapa.DS_TITULO) INTO sem_fim
          FROM Processos.PROTOCOLOS_ETAPAS etapa
         WHERE etapa.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND etapa.TP_BLOCO = 'E'
           AND etapa.ID_ENCAMINHAMENTO IS NULL AND etapa.NR_POSICAO_FIM_X IS NULL;
        IF sem_fim IS NOT NULL THEN
            RAISE EXCEPTION 'Etapa sem saída e sem Fim (não leva a lugar nenhum): %.', sem_fim;
        END IF;

        -- T16: no rascunho uma ligação pode ficar sem destino (losango sem saída); a publicação exige destino.
        IF EXISTS (SELECT 1 FROM Processos.ENCAMINHAMENTOS caminho
                    WHERE caminho.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND caminho.ID_PROXIMA_ETAPA IS NULL) THEN
            RAISE EXCEPTION 'Há ligação sem destino (decisão ou ramo sem etapa ligada). Ligue ou exclua antes de publicar.';
        END IF;

        -- M-01: toda etapa e todo concentrador alcançáveis a partir do Início (rascunho aceita etapas soltas).
        WITH RECURSIVE cadeia AS (
                SELECT etapa.ID_PROTOCOLO_ETAPA AS origem, etapa.ID_ENCAMINHAMENTO AS enc
                  FROM Processos.PROTOCOLOS_ETAPAS etapa
                 WHERE etapa.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND etapa.ID_ENCAMINHAMENTO IS NOT NULL
                UNION
                SELECT c.origem, x.ID_PROXIMO_ENCAMINHAMENTO
                  FROM cadeia c JOIN Processos.ENCAMINHAMENTOS x ON x.ID_ENCAMINHAMENTO = c.enc
                 WHERE x.ID_PROXIMO_ENCAMINHAMENTO IS NOT NULL),
             arestas AS (
                SELECT c.origem, x.ID_PROXIMA_ETAPA AS destino
                  FROM cadeia c JOIN Processos.ENCAMINHAMENTOS x ON x.ID_ENCAMINHAMENTO = c.enc),
             alcancadas AS (
                SELECT NEW.ID_ETAPA_INICIAL AS id
                UNION
                SELECT a.destino FROM alcancadas JOIN arestas a ON a.origem = alcancadas.id)
        SELECT count(*) INTO iniciais FROM Processos.PROTOCOLOS_ETAPAS etapa
         WHERE etapa.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO
           AND etapa.ID_PROTOCOLO_ETAPA NOT IN (SELECT id FROM alcancadas);
        IF iniciais > 0 THEN
            RAISE EXCEPTION 'Há % etapa(s) não ligada(s) ao fluxo que sai do Início. Ligue ou exclua antes de publicar.', iniciais;
        END IF;

        -- M-01: decisão e paralelo condicional precisam de condição na publicação (no rascunho podem ficar vazios).
        IF EXISTS (SELECT 1 FROM Processos.ENCAMINHAMENTOS caminho
                    WHERE caminho.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND caminho.TP_ENCAMINHAMENTO IN ('T', 'C')
                      AND BTRIM(COALESCE(caminho.TX_TESTE, '')) = '') THEN
            RAISE EXCEPTION 'Há decisão ou ramo condicional sem condição. Preencha a condição antes de publicar.';
        END IF;

        -- M-05: a etapa inicial define quem pode abrir o processo: só regras fixas de responsável.
        IF EXISTS (SELECT 1 FROM Processos.PROTOCOLO_ETAPA_DESTINATARIOS d
                    WHERE d.ID_PROTOCOLO_ETAPA = NEW.ID_ETAPA_INICIAL
                      AND (d.TP_REFERENCIA <> 'F' OR d.TP_PAPEL <> 'R')) THEN
            RAISE EXCEPTION 'A etapa inicial define quem pode abrir o processo: aceita só regras fixas de responsável (sem substitutos e sem regras que dependem do processo).';
        END IF;

        -- M-01: regras do concentrador.
        IF EXISTS (SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS j
                    WHERE j.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND j.TP_BLOCO = 'J'
                      AND (j.ID_ENCAMINHAMENTO IS NULL
                           OR NOT EXISTS (SELECT 1 FROM Processos.ENCAMINHAMENTOS c
                                           WHERE c.ID_PROTOCOLO_VERSAO = j.ID_PROTOCOLO_VERSAO
                                             AND c.ID_PROXIMA_ETAPA = j.ID_PROTOCOLO_ETAPA))) THEN
            RAISE EXCEPTION 'Concentrador precisa receber ramos e ter um encaminhamento de saída; não pode iniciar nem encerrar o fluxo.';
        END IF;
        IF EXISTS (SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS j
                     JOIN Processos.PROTOCOLO_ETAPA_DESTINATARIOS d ON d.ID_PROTOCOLO_ETAPA = j.ID_PROTOCOLO_ETAPA
                    WHERE j.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND j.TP_BLOCO = 'J') THEN
            RAISE EXCEPTION 'Concentrador não tem destinatários.';
        END IF;

        -- M-01: resultado padrão obrigatório nas etapas finais e proibido nas demais.
        IF EXISTS (SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS e
                    WHERE e.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND e.TP_BLOCO = 'E'
                      AND (e.ID_ENCAMINHAMENTO IS NULL) <> (e.TP_RESULTADO_PADRAO IS NOT NULL)) THEN
            RAISE EXCEPTION 'Toda etapa final precisa de resultado padrão (P ou N), e só etapas finais o possuem.';
        END IF;

        -- 4.1: tipos de cadeia permitidos (direta, paralela, paralela condicional, decisão com "caso contrário").
        FOR no_fluxo IN SELECT ID_PROTOCOLO_ETAPA, DS_TITULO, ID_ENCAMINHAMENTO FROM Processos.PROTOCOLOS_ETAPAS
                         WHERE ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND ID_ENCAMINHAMENTO IS NOT NULL LOOP
            tipos := ARRAY[]::text[];
            atual := no_fluxo.ID_ENCAMINHAMENTO;
            passos := 0;
            WHILE atual IS NOT NULL LOOP
                passos := passos + 1;
                IF passos > 500 THEN
                    RAISE EXCEPTION 'Cadeia de encaminhamentos de "%" contém ciclo.', no_fluxo.DS_TITULO;
                END IF;
                SELECT tipos || TP_ENCAMINHAMENTO::text, ID_PROXIMO_ENCAMINHAMENTO INTO tipos, atual
                  FROM Processos.ENCAMINHAMENTOS WHERE ID_ENCAMINHAMENTO = atual;
            END LOOP;
            IF 'T' = ANY (tipos) THEN
                IF array_length(tipos, 1) < 2 OR tipos[array_length(tipos, 1)] <> 'E'
                   OR EXISTS (SELECT 1 FROM unnest(tipos[1:array_length(tipos, 1) - 1]) t WHERE t <> 'T') THEN
                    RAISE EXCEPTION 'Decisão em "%" deve ter só testes e terminar em um encaminhamento direto ("caso contrário").', no_fluxo.DS_TITULO;
                END IF;
            ELSIF 'C' = ANY (tipos) AND NOT 'E' = ANY (tipos) THEN
                RAISE EXCEPTION 'Paralelo condicional em "%" precisa de ao menos um ramo direto, que sempre dispara.', no_fluxo.DS_TITULO;
            END IF;
        END LOOP;

        IF EXISTS (SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS e
                    WHERE e.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND e.TP_BLOCO = 'E'
                      AND NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_ETAPA_DESTINATARIOS d
                                      WHERE d.ID_PROTOCOLO_ETAPA = e.ID_PROTOCOLO_ETAPA AND d.TP_PAPEL = 'R')) THEN
            RAISE EXCEPTION 'Cada etapa precisa ter pelo menos uma regra de responsáveis (substitutos não bastam).';
        END IF;
        IF EXISTS (SELECT 1 FROM Cadastro.INSTITUICAO WHERE ID_INSTITUICAO = 1 AND NOT SN_PERMITIR_DESTINATARIOS_UNICOS)
           AND EXISTS (
               SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS e
                WHERE e.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND e.TP_BLOCO = 'E'
                  AND NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_ETAPA_DESTINATARIOS d
                                   WHERE d.ID_PROTOCOLO_ETAPA = e.ID_PROTOCOLO_ETAPA
                                     AND (d.TP_REFERENCIA <> 'F' OR d.ID_GRUPO IS NOT NULL OR d.CD_TAG_GRUPO IS NOT NULL
                                          OR d.CD_TAG_USUARIO IS NOT NULL OR d.CD_TAG_VINCULO IS NOT NULL))
           ) THEN
            RAISE EXCEPTION 'Política institucional exige destinatário não nominal em cada etapa.';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;

COMMIT;
