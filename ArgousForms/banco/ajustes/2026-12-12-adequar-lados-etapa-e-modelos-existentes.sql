-- Ajuste da base atual: lados da etapa (M-01) e documentos a partir de modelos existentes: PDF com campos e Word (M-17). 12/12/2026.
-- Roda em qualquer cliente (psql, DBeaver). Idempotente. Não altera dados (TP_MODELO fora de H/P/W, se houver, vira H).
BEGIN;

-- Lados da etapa
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD COLUMN IF NOT EXISTS TP_LADO_ENTRADA Char(1) NULL;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD COLUMN IF NOT EXISTS TP_LADO_SAIDA Char(1) NULL;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS DROP CONSTRAINT IF EXISTS ck_etapa_lados;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD CONSTRAINT ck_etapa_lados CHECK ((TP_LADO_ENTRADA IS NULL AND TP_LADO_SAIDA IS NULL) OR (TP_BLOCO = 'E' AND TP_LADO_ENTRADA IS NOT NULL AND TP_LADO_SAIDA IS NOT NULL AND TP_LADO_ENTRADA IN ('C','D','B','E') AND TP_LADO_SAIDA IN ('C','D','B','E') AND TP_LADO_ENTRADA <> TP_LADO_SAIDA));

-- Tipo de modelo
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_VERSOES DISABLE TRIGGER USER;
UPDATE Processos.PROTOCOLO_DOCUMENTO_VERSOES SET TP_MODELO = 'H' WHERE TP_MODELO NOT IN ('H', 'P', 'W');
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_VERSOES ENABLE TRIGGER USER;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_VERSOES DROP CONSTRAINT IF EXISTS ck_documento_versao_modelo;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_VERSOES ADD CONSTRAINT ck_documento_versao_modelo CHECK (TP_MODELO IN ('H', 'P', 'W'));

-- PDF: nome do campo preenchível e espaço ainda sem campo no rascunho
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS ADD COLUMN IF NOT EXISTS DS_CAMPO_PDF Varchar(255) NULL;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS DROP CONSTRAINT IF EXISTS ck_pdf_campo_nome;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS ADD CONSTRAINT ck_pdf_campo_nome CHECK (DS_CAMPO_PDF IS NULL OR BTRIM(DS_CAMPO_PDF) <> '');
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS DROP CONSTRAINT IF EXISTS ck_pdf_campo_origem;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS ADD CONSTRAINT ck_pdf_campo_origem CHECK (ID_VARIAVEL IS NULL OR ID_ATRIBUTO IS NULL);
CREATE UNIQUE INDEX IF NOT EXISTS PdfCampoPorNome ON Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS (ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_CAMPO_PDF);

-- Word
CREATE TABLE IF NOT EXISTS Processos.PROTOCOLO_DOCUMENTO_DOCX
(
	ID_PROTOCOLO_DOCUMENTO_VERSAO UUID NOT NULL,
	ID_ARQUIVO_MODELO_DOCX UUID NOT NULL,
	DT_INCLUSAO Timestamp NOT NULL,
 primary key (ID_PROTOCOLO_DOCUMENTO_VERSAO)
);

CREATE TABLE IF NOT EXISTS Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS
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

CREATE UNIQUE INDEX IF NOT EXISTS DocxCampoPorMarca ON Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS (ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_MARCA);

DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'processos.protocolo_documento_docx'::regclass AND contype = 'f') THEN
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX add  foreign key (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX add  foreign key (ID_ARQUIVO_MODELO_DOCX) REFERENCES Docs.ARQUIVO_VERSOES (ID_ARQUIVO_VERSAO)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS add  foreign key (ID_PROTOCOLO_DOCUMENTO_VERSAO) REFERENCES Processos.PROTOCOLO_DOCUMENTO_DOCX (ID_PROTOCOLO_DOCUMENTO_VERSAO)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS add  foreign key (ID_VARIAVEL) REFERENCES Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL)  on update restrict  on delete restrict ;
ALTER TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS add  foreign key (ID_ATRIBUTO) REFERENCES Cadastro.VARIAVEIS_INSTITUICAO (ID_ATRIBUTO)  on update restrict  on delete restrict ;
  END IF;
END $$;
COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.TP_LADO_ENTRADA IS 'M-01 (12/12): lado da entrada (C cima, D direita, B baixo, E esquerda) e TP_LADO_SAIDA o da saída; juntos, diferentes, só em etapa (E). Nulos: entrada C, saída B.';
COMMENT ON COLUMN Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS.DS_CAMPO_PDF IS 'M-17: nome do campo preenchível do PDF de origem. Preenchido: preenche o campo nativo; nulo: escreve sobre a página. Sem variável e sem atributo só no rascunho.';
COMMENT ON COLUMN Processos.PROTOCOLO_DOCUMENTO_VERSOES.TP_MODELO IS 'H HTML (editor próprio); P PDF; W Word (.docx), M-17.';
COMMENT ON TABLE Processos.PROTOCOLO_DOCUMENTO_DOCX IS 'M-17: versão Word de um modelo de documento: arquivo .docx de origem.';
COMMENT ON COLUMN Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS.TP_MARCA IS 'M-17: M campo de mala direta; C controle de conteúdo; T marcador {{...}} no texto. Sem variável e sem atributo só no rascunho.';

CREATE OR REPLACE FUNCTION Processos.validar_pdf_campo() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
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

-- M-17: modelo Word: arquivo .docx ativo numa subpasta do Protocolo; marca ligada a campo do mesmo Protocolo.
CREATE OR REPLACE FUNCTION Processos.validar_docx_protocolo() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM Processos.PROTOCOLO_DOCUMENTO_VERSOES dv
        JOIN Processos.PROTOCOLO_DOCUMENTOS d USING (ID_PROTOCOLO_DOCUMENTO)
        JOIN Processos.PROTOCOLOS p USING (ID_PROTOCOLO)
        JOIN Docs.ARQUIVO_VERSOES av ON av.ID_ARQUIVO_VERSAO = NEW.ID_ARQUIVO_MODELO_DOCX
        JOIN Docs.ARQUIVOS a ON a.ID_ARQUIVO = av.ID_ARQUIVO
        JOIN Docs.PASTAS pasta ON pasta.ID_PASTA = a.ID_PASTA
        WHERE dv.ID_PROTOCOLO_DOCUMENTO_VERSAO = NEW.ID_PROTOCOLO_DOCUMENTO_VERSAO
          AND dv.TP_MODELO = 'W'
          AND lower(a.CD_CONTENT_TYPE) = 'application/vnd.openxmlformats-officedocument.wordprocessingml.document'
          AND a.DT_LIXEIRA IS NULL AND a.DT_EXCLUSAO IS NULL
          AND pasta.ID_PASTA_PAI = p.ID_PASTA
          AND pasta.DT_LIXEIRA IS NULL AND pasta.DT_EXCLUSAO IS NULL
    ) THEN
        RAISE EXCEPTION 'Modelo Word deve ser um arquivo .docx ativo em uma subpasta do Protocolo, numa versão de documento do tipo Word.';
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_validar_docx_protocolo ON Processos.PROTOCOLO_DOCUMENTO_DOCX;
CREATE TRIGGER trg_validar_docx_protocolo BEFORE INSERT OR UPDATE ON Processos.PROTOCOLO_DOCUMENTO_DOCX
FOR EACH ROW EXECUTE FUNCTION Processos.validar_docx_protocolo();

CREATE OR REPLACE FUNCTION Processos.validar_docx_campo() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.ID_VARIAVEL IS NOT NULL AND NOT EXISTS (
        SELECT 1 FROM Processos.PROTOCOLO_DOCUMENTO_VERSOES dv
        JOIN Processos.PROTOCOLO_DOCUMENTOS d USING (ID_PROTOCOLO_DOCUMENTO)
        JOIN Processos.PROTOCOLO_VARIAVEIS v ON v.ID_PROTOCOLO = d.ID_PROTOCOLO
        WHERE dv.ID_PROTOCOLO_DOCUMENTO_VERSAO = NEW.ID_PROTOCOLO_DOCUMENTO_VERSAO
          AND v.ID_VARIAVEL = NEW.ID_VARIAVEL
    ) THEN
        RAISE EXCEPTION 'Marca do Word deve usar variável do mesmo Protocolo.';
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_validar_docx_campo ON Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS;
CREATE TRIGGER trg_validar_docx_campo BEFORE INSERT OR UPDATE ON Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_docx_campo();


DROP TRIGGER IF EXISTS trg_documento_docx_publicado ON Processos.PROTOCOLO_DOCUMENTO_DOCX;
CREATE TRIGGER trg_documento_docx_publicado BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_DOCUMENTO_DOCX FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('documento');
DROP TRIGGER IF EXISTS trg_documento_docx_campo_publicado ON Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS;
CREATE TRIGGER trg_documento_docx_campo_publicado BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('documento');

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
                    WHERE x.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND c.ID_VARIAVEL IS NULL AND c.ID_ATRIBUTO IS NULL)
           OR EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VERSAO_DOCUMENTOS x
                     JOIN Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS c USING (ID_PROTOCOLO_DOCUMENTO_VERSAO)
                    WHERE x.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND c.ID_VARIAVEL IS NULL AND c.ID_ATRIBUTO IS NULL) THEN
            RAISE EXCEPTION 'Há espaço de documento (PDF ou Word) sem campo ligado. Ligue antes de publicar.';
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
