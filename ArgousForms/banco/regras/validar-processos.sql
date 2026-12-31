-- Regras estruturais dos Protocolos e Processos já aprovadas.
-- Executar após ajuste-instituicao-processos-2026-10-29.sql e estrutura-processos.sql.
-- As transições de situações ainda sem códigos definidos não são presumidas aqui.
BEGIN;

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

        -- M-19: direcionamento — condição válida e campo preenchido obrigatoriamente numa etapa que vem antes
        -- em todos os caminhos (campo obrigatório, que a etapa preenche e que não depende de outra condição).
        FOR no_fluxo IN SELECT d.ID_PROTOCOLO_ETAPA, d.JS_CONDICAO, e.DS_TITULO
                          FROM Processos.PROTOCOLO_ETAPA_DESTINATARIOS d
                          JOIN Processos.PROTOCOLOS_ETAPAS e ON e.ID_PROTOCOLO_ETAPA = d.ID_PROTOCOLO_ETAPA
                         WHERE e.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO AND d.JS_CONDICAO IS NOT NULL LOOP
            sem_fim := Processos.erro_condicao(NEW.ID_PROTOCOLO_VERSAO, NULL, no_fluxo.JS_CONDICAO);
            IF sem_fim IS NOT NULL THEN
                RAISE EXCEPTION 'Direcionamento da etapa "%": %', no_fluxo.DS_TITULO, sem_fim;
            END IF;
            SELECT string_agg(DISTINCT v.CD_VARIAVEL, ', ') INTO sem_fim
              FROM jsonb_array_elements(no_fluxo.JS_CONDICAO -> 'regras') r
              JOIN Processos.PROTOCOLO_VARIAVEIS v ON v.ID_VARIAVEL = (r ->> 'idVariavel')::uuid
             WHERE NOT EXISTS (
                   SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS antes
                     JOIN Processos.FORMULARIO_VARIAVEIS fv ON fv.ID_FORMULARIO = antes.ID_FORMULARIO
                    WHERE antes.ID_PROTOCOLO_ETAPA = ANY (Processos.etapas_sempre_antes(NEW.ID_PROTOCOLO_VERSAO, no_fluxo.ID_PROTOCOLO_ETAPA, NEW.ID_ETAPA_INICIAL))
                      AND fv.ID_VARIAVEL = v.ID_VARIAVEL AND fv.TP_ACESSO = 'E' AND fv.SN_OBRIGATORIA AND fv.JS_CONDICAO IS NULL);
            IF sem_fim IS NOT NULL THEN
                RAISE EXCEPTION 'O direcionamento da etapa "%" depende de campo que não é preenchido obrigatoriamente numa etapa anterior em todos os caminhos: %.', no_fluxo.DS_TITULO, sem_fim;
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

CREATE TRIGGER trg_validar_versao_protocolo BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_VERSOES
FOR EACH ROW EXECUTE FUNCTION Processos.validar_versao_protocolo();

CREATE OR REPLACE FUNCTION Processos.exigir_gestor_elegivel_publicacao() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.NR_VERSAO > 0 AND NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_GESTORES_ELEGIVEIS WHERE ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO) THEN
        RAISE EXCEPTION 'Defina ao menos uma regra de gestor elegível antes de publicar o Protocolo.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_exigir_gestor_elegivel_publicacao BEFORE INSERT OR UPDATE OF NR_VERSAO ON Processos.PROTOCOLO_VERSOES FOR EACH ROW EXECUTE FUNCTION Processos.exigir_gestor_elegivel_publicacao();

-- Impede alterações em definições de versões publicadas, inclusive filhos indiretos.
CREATE OR REPLACE FUNCTION Processos.bloquear_definicao_publicada() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    item jsonb;
    versao uuid;
    bloqueada boolean;
BEGIN
    FOR item IN SELECT valor FROM (VALUES
        (CASE WHEN TG_OP <> 'INSERT' THEN to_jsonb(OLD) END),
        (CASE WHEN TG_OP <> 'DELETE' THEN to_jsonb(NEW) END)
    ) AS dados(valor) WHERE valor IS NOT NULL LOOP
        IF TG_ARGV[0] = 'direta' THEN
            versao := (item ->> 'id_protocolo_versao')::uuid;
            SELECT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VERSOES
                           WHERE ID_PROTOCOLO_VERSAO = versao AND NR_VERSAO > 0) INTO bloqueada;
        ELSIF TG_ARGV[0] = 'formulario' THEN
            SELECT EXISTS (SELECT 1 FROM Processos.FORMULARIOS f JOIN Processos.PROTOCOLO_VERSOES v USING (ID_PROTOCOLO_VERSAO)
                           WHERE f.ID_FORMULARIO = (item ->> 'id_formulario')::uuid AND v.NR_VERSAO > 0) INTO bloqueada;
        ELSIF TG_ARGV[0] = 'etapa' THEN
            SELECT EXISTS (SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS e JOIN Processos.PROTOCOLO_VERSOES v USING (ID_PROTOCOLO_VERSAO)
                           WHERE e.ID_PROTOCOLO_ETAPA = (item ->> 'id_protocolo_etapa')::uuid AND v.NR_VERSAO > 0) INTO bloqueada;
        ELSIF TG_ARGV[0] = 'variavel' THEN
            SELECT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VERSAO_VARIAVEIS x JOIN Processos.PROTOCOLO_VERSOES v USING (ID_PROTOCOLO_VERSAO)
                           WHERE x.ID_VARIAVEL = (item ->> 'id_variavel')::uuid AND x.NR_VERSAO = (item ->> 'nr_versao')::integer
                             AND v.NR_VERSAO > 0) INTO bloqueada;
        ELSIF TG_ARGV[0] = 'documento' THEN
            SELECT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VERSAO_DOCUMENTOS x JOIN Processos.PROTOCOLO_VERSOES v USING (ID_PROTOCOLO_VERSAO)
                           WHERE x.ID_PROTOCOLO_DOCUMENTO_VERSAO = (item ->> 'id_protocolo_documento_versao')::uuid
                             AND v.NR_VERSAO > 0) INTO bloqueada;
        ELSE
            RAISE EXCEPTION 'Tipo de definição desconhecido: %', TG_ARGV[0];
        END IF;
        IF bloqueada THEN RAISE EXCEPTION 'Definição vinculada a uma versão publicada é imutável.'; END IF;
    END LOOP;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_formularios_publicados BEFORE INSERT OR UPDATE OR DELETE ON Processos.FORMULARIOS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('direta');
CREATE TRIGGER trg_etapas_publicadas BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLOS_ETAPAS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('direta');
CREATE TRIGGER trg_versao_variaveis_publicadas BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_VERSAO_VARIAVEIS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('direta');
CREATE TRIGGER trg_encaminhamentos_publicados BEFORE INSERT OR UPDATE OR DELETE ON Processos.ENCAMINHAMENTOS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('direta');
CREATE TRIGGER trg_gestores_elegiveis_publicados BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_GESTORES_ELEGIVEIS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('direta');
CREATE TRIGGER trg_versao_documentos_publicados BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_VERSAO_DOCUMENTOS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('direta');
CREATE TRIGGER trg_formulario_variaveis_publicadas BEFORE INSERT OR UPDATE OR DELETE ON Processos.FORMULARIO_VARIAVEIS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('formulario');
CREATE TRIGGER trg_formulario_elementos_publicados BEFORE INSERT OR UPDATE OR DELETE ON Processos.FORMULARIO_ELEMENTOS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('formulario');
CREATE TRIGGER trg_etapa_destinatarios_publicados BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_ETAPA_DESTINATARIOS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('etapa');
CREATE TRIGGER trg_variavel_versoes_publicadas BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_VARIAVEL_VERSOES FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('variavel');
CREATE TRIGGER trg_documento_versoes_publicadas BEFORE UPDATE OR DELETE ON Processos.PROTOCOLO_DOCUMENTO_VERSOES FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('documento');
CREATE TRIGGER trg_documento_html_publicado BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_DOCUMENTO_HTML FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('documento');
CREATE TRIGGER trg_documento_html_parte_publicada BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_DOCUMENTO_HTML_PARTES FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('documento');
CREATE TRIGGER trg_documento_html_css_publicado BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_DOCUMENTO_HTML_CSS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('documento');
CREATE TRIGGER trg_documento_pdf_publicado BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_DOCUMENTO_PDF FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('documento');
CREATE TRIGGER trg_documento_pdf_campo_publicado BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('documento');
CREATE TRIGGER trg_documento_docx_publicado BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_DOCUMENTO_DOCX FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('documento');
CREATE TRIGGER trg_documento_docx_campo_publicado BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_definicao_publicada('documento');

CREATE OR REPLACE FUNCTION Processos.bloquear_identidade_publicada() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    usada boolean;
BEGIN
    IF TG_ARGV[0] = 'variavel' THEN
        SELECT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VERSAO_VARIAVEIS x
                       JOIN Processos.PROTOCOLO_VERSOES v USING (ID_PROTOCOLO_VERSAO)
                       WHERE x.ID_VARIAVEL = OLD.ID_VARIAVEL AND v.NR_VERSAO > 0) INTO usada;
    ELSE
        SELECT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VERSAO_DOCUMENTOS x
                       JOIN Processos.PROTOCOLO_VERSOES v USING (ID_PROTOCOLO_VERSAO)
                       WHERE x.ID_PROTOCOLO_DOCUMENTO = OLD.ID_PROTOCOLO_DOCUMENTO AND v.NR_VERSAO > 0) INTO usada;
    END IF;
    IF usada THEN RAISE EXCEPTION 'Identidade usada por versão publicada não pode ser alterada ou excluída.'; END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_variavel_identidade_publicada BEFORE UPDATE OR DELETE ON Processos.PROTOCOLO_VARIAVEIS
FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_identidade_publicada('variavel');
CREATE TRIGGER trg_documento_identidade_publicada BEFORE UPDATE OR DELETE ON Processos.PROTOCOLO_DOCUMENTOS
FOR EACH ROW EXECUTE FUNCTION Processos.bloquear_identidade_publicada('documento');

-- Relações que devem permanecer dentro da mesma versão do Protocolo.
CREATE OR REPLACE FUNCTION Processos.validar_etapa_formulario() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    -- O concentrador (TP_BLOCO = 'J') não tem formulário; ck_etapa_formulario garante formulário nas etapas.
    IF NEW.ID_FORMULARIO IS NOT NULL AND NOT EXISTS
       (SELECT 1 FROM Processos.FORMULARIOS WHERE ID_FORMULARIO = NEW.ID_FORMULARIO
        AND ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO) THEN
        RAISE EXCEPTION 'Formulário e etapa devem pertencer à mesma versão do Protocolo.';
    END IF;
    IF NEW.ID_ENCAMINHAMENTO IS NOT NULL AND NOT EXISTS
       (SELECT 1 FROM Processos.ENCAMINHAMENTOS WHERE ID_ENCAMINHAMENTO = NEW.ID_ENCAMINHAMENTO
        AND ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO) THEN
        RAISE EXCEPTION 'Encaminhamento de saída pertence a outra versão do Protocolo.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_validar_etapa_formulario BEFORE INSERT OR UPDATE ON Processos.PROTOCOLOS_ETAPAS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_etapa_formulario();

CREATE OR REPLACE FUNCTION Processos.validar_encaminhamento() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.ID_PROXIMA_ETAPA IS NOT NULL AND NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_ETAPA = NEW.ID_PROXIMA_ETAPA
                   AND ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO) THEN
        RAISE EXCEPTION 'Destino do encaminhamento pertence a outra versão do Protocolo.';
    END IF;
    IF NEW.ID_PROXIMO_ENCAMINHAMENTO IS NOT NULL AND NOT EXISTS
       (SELECT 1 FROM Processos.ENCAMINHAMENTOS WHERE ID_ENCAMINHAMENTO = NEW.ID_PROXIMO_ENCAMINHAMENTO
        AND ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO) THEN
        RAISE EXCEPTION 'Próximo encaminhamento pertence a outra versão do Protocolo.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_validar_encaminhamento BEFORE INSERT OR UPDATE ON Processos.ENCAMINHAMENTOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_encaminhamento();

CREATE OR REPLACE FUNCTION Processos.validar_versao_variavel() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VERSOES pv JOIN Processos.PROTOCOLO_VARIAVEIS x
                   ON x.ID_PROTOCOLO = pv.ID_PROTOCOLO WHERE pv.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO
                   AND x.ID_VARIAVEL = NEW.ID_VARIAVEL) THEN
        RAISE EXCEPTION 'Variável não pertence ao Protocolo da versão.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_validar_versao_variavel BEFORE INSERT OR UPDATE ON Processos.PROTOCOLO_VERSAO_VARIAVEIS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_versao_variavel();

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
CREATE TRIGGER trg_validar_formulario_variavel BEFORE INSERT OR UPDATE ON Processos.FORMULARIO_VARIAVEIS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_formulario_variavel();

-- M-04: campos e itens visuais do formulário dividem uma só sequência de NR_ORDEM, sem repetição.
-- Conferido ao fim da transação, para a aplicação poder reordenar linha a linha.
CREATE OR REPLACE FUNCTION Processos.validar_ordem_formulario() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE repetida smallint;
BEGIN
    SELECT ordem INTO repetida FROM (
        SELECT NR_ORDEM AS ordem FROM Processos.FORMULARIO_VARIAVEIS WHERE ID_FORMULARIO = NEW.ID_FORMULARIO AND NR_ORDEM IS NOT NULL
        UNION ALL
        SELECT NR_ORDEM FROM Processos.FORMULARIO_ELEMENTOS WHERE ID_FORMULARIO = NEW.ID_FORMULARIO
    ) ordens GROUP BY ordem HAVING count(*) > 1 LIMIT 1;
    IF repetida IS NOT NULL THEN
        RAISE EXCEPTION 'Dois itens do formulário estão na mesma posição (%). Campos e itens visuais dividem a mesma ordem.', repetida;
    END IF;
    RETURN NULL;
END;
$$;

DROP TRIGGER IF EXISTS trg_ordem_formulario_variaveis ON Processos.FORMULARIO_VARIAVEIS;
CREATE CONSTRAINT TRIGGER trg_ordem_formulario_variaveis AFTER INSERT OR UPDATE OF ID_FORMULARIO, NR_ORDEM ON Processos.FORMULARIO_VARIAVEIS
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION Processos.validar_ordem_formulario();
DROP TRIGGER IF EXISTS trg_ordem_formulario_elementos ON Processos.FORMULARIO_ELEMENTOS;
CREATE CONSTRAINT TRIGGER trg_ordem_formulario_elementos AFTER INSERT OR UPDATE OF ID_FORMULARIO, NR_ORDEM ON Processos.FORMULARIO_ELEMENTOS
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION Processos.validar_ordem_formulario();

-- M-04 (15/12): um container com campos não pode mudar de tipo nem de formulário.
CREATE OR REPLACE FUNCTION Processos.validar_container_formulario() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.TP_ELEMENTO = 'C' AND (NEW.TP_ELEMENTO <> 'C' OR NEW.ID_FORMULARIO <> OLD.ID_FORMULARIO)
       AND EXISTS (SELECT 1 FROM Processos.FORMULARIO_VARIAVEIS WHERE ID_ELEMENTO_PAI = OLD.ID_ELEMENTO) THEN
        RAISE EXCEPTION 'O container tem campos: tire os campos antes de mudar o container.';
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_validar_container_formulario ON Processos.FORMULARIO_ELEMENTOS;
CREATE TRIGGER trg_validar_container_formulario BEFORE UPDATE ON Processos.FORMULARIO_ELEMENTOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_container_formulario();

CREATE OR REPLACE FUNCTION Processos.validar_versao_documento() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VERSOES v JOIN Processos.PROTOCOLO_DOCUMENTOS d
                   ON d.ID_PROTOCOLO = v.ID_PROTOCOLO WHERE v.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO
                   AND d.ID_PROTOCOLO_DOCUMENTO = NEW.ID_PROTOCOLO_DOCUMENTO) THEN
        RAISE EXCEPTION 'Documento não pertence ao Protocolo da versão.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_validar_versao_documento BEFORE INSERT OR UPDATE ON Processos.PROTOCOLO_VERSAO_DOCUMENTOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_versao_documento();

CREATE OR REPLACE FUNCTION Processos.validar_regra_participacao() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    -- Nos destinatários, o preenchimento depende de TP_REFERENCIA (Processos.validar_referencia_destinatario).
    IF TG_TABLE_NAME = 'protocolo_gestores_elegiveis' AND NEW.ID_USUARIO_SISTEMA IS NULL AND NEW.ID_GRUPO IS NULL
       AND NEW.CD_TAG_GRUPO IS NULL AND NEW.CD_TAG_USUARIO IS NULL AND NEW.CD_TAG_VINCULO IS NULL THEN
        RAISE EXCEPTION 'Regra de participação precisa indicar usuário, grupo ou tag.';
    END IF;
    IF NEW.CD_TAG_GRUPO IS NOT NULL AND NOT EXISTS
       (SELECT 1 FROM Cadastro.TAGS WHERE CD_TAG = NEW.CD_TAG_GRUPO AND SN_GRUPO AND SN_ATIVA) THEN
        RAISE EXCEPTION 'Tag de grupo não está ativa e habilitada para grupos.';
    END IF;
    IF NEW.CD_TAG_USUARIO IS NOT NULL AND NOT EXISTS
       (SELECT 1 FROM Cadastro.TAGS WHERE CD_TAG = NEW.CD_TAG_USUARIO AND SN_USUARIO AND SN_ATIVA) THEN
        RAISE EXCEPTION 'Tag de usuário não está ativa e habilitada para usuários.';
    END IF;
    IF NEW.CD_TAG_VINCULO IS NOT NULL AND NOT EXISTS
       (SELECT 1 FROM Cadastro.TAGS WHERE CD_TAG = NEW.CD_TAG_VINCULO AND SN_VINCULO AND SN_ATIVA) THEN
        RAISE EXCEPTION 'Tag de vínculo não está ativa e habilitada para vínculos.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_destinatario_tags BEFORE INSERT OR UPDATE ON Processos.PROTOCOLO_ETAPA_DESTINATARIOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_regra_participacao();
CREATE TRIGGER trg_gestor_elegivel_tags BEFORE INSERT OR UPDATE ON Processos.PROTOCOLO_GESTORES_ELEGIVEIS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_regra_participacao();

-- M-05: combinações válidas de TP_REFERENCIA nas regras de destinatário.
CREATE OR REPLACE FUNCTION Processos.validar_referencia_destinatario() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    versao uuid;
    erro text;
BEGIN
    IF NEW.TP_REFERENCIA <> 'E' AND NEW.ID_ETAPA_REFERENCIA IS NOT NULL THEN
        RAISE EXCEPTION 'Etapa de referência só se usa na regra "quem executou a etapa".';
    END IF;
    IF NEW.TP_REFERENCIA = 'F' THEN
        IF NEW.ID_USUARIO_SISTEMA IS NULL AND NEW.ID_GRUPO IS NULL
           AND NEW.CD_TAG_GRUPO IS NULL AND NEW.CD_TAG_USUARIO IS NULL AND NEW.CD_TAG_VINCULO IS NULL THEN
            RAISE EXCEPTION 'Regra de destinatário precisa indicar pessoa, grupo ou tag.';
        END IF;
    ELSIF NEW.TP_REFERENCIA = 'O' THEN
        IF NEW.ID_USUARIO_SISTEMA IS NOT NULL OR NEW.ID_GRUPO IS NOT NULL OR NEW.CD_TAG_GRUPO IS NOT NULL THEN
            RAISE EXCEPTION 'Regra "grupo de origem" aceita só tag de pessoa ou de vínculo (ex.: gestor), sem pessoa, grupo ou tag de grupo.';
        END IF;
    ELSIF NEW.TP_REFERENCIA = 'I' THEN
        IF NEW.ID_USUARIO_SISTEMA IS NOT NULL OR NEW.ID_GRUPO IS NOT NULL OR NEW.CD_TAG_GRUPO IS NOT NULL
           OR NEW.CD_TAG_USUARIO IS NOT NULL OR NEW.CD_TAG_VINCULO IS NOT NULL THEN
            RAISE EXCEPTION 'Regra "quem iniciou o processo" não aceita pessoa, grupo nem tag.';
        END IF;
    ELSIF NEW.TP_REFERENCIA = 'E' THEN
        IF NEW.ID_ETAPA_REFERENCIA IS NULL THEN
            RAISE EXCEPTION 'Regra "quem executou a etapa" precisa indicar a etapa.';
        END IF;
        IF NEW.ID_USUARIO_SISTEMA IS NOT NULL OR NEW.ID_GRUPO IS NOT NULL OR NEW.CD_TAG_GRUPO IS NOT NULL
           OR NEW.CD_TAG_USUARIO IS NOT NULL OR NEW.CD_TAG_VINCULO IS NOT NULL THEN
            RAISE EXCEPTION 'Regra "quem executou a etapa" não aceita pessoa, grupo nem tag.';
        END IF;
        SELECT ID_PROTOCOLO_VERSAO INTO versao FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_ETAPA = NEW.ID_PROTOCOLO_ETAPA;
        IF NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS
                        WHERE ID_PROTOCOLO_ETAPA = NEW.ID_ETAPA_REFERENCIA
                          AND ID_PROTOCOLO_VERSAO = versao AND TP_BLOCO = 'E') THEN
            RAISE EXCEPTION 'A etapa de referência precisa ser uma etapa de execução da mesma versão do Protocolo.';
        END IF;
    END IF;
    -- M-19: direcionamento (condição da regra).
    IF NEW.JS_CONDICAO IS NOT NULL THEN
        SELECT ID_PROTOCOLO_VERSAO INTO versao FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_ETAPA = NEW.ID_PROTOCOLO_ETAPA;
        erro := Processos.erro_condicao(versao, NULL, NEW.JS_CONDICAO);
        IF erro IS NOT NULL THEN RAISE EXCEPTION '%', erro; END IF;
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_destinatario_referencia ON Processos.PROTOCOLO_ETAPA_DESTINATARIOS;
CREATE TRIGGER trg_destinatario_referencia BEFORE INSERT OR UPDATE ON Processos.PROTOCOLO_ETAPA_DESTINATARIOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_referencia_destinatario();

-- M-19 Etapas que vêm antes em todos os caminhos ----------------------------------------------------------
-- Dominadores no grafo do fluxo, a partir da etapa inicial: etapas (e concentradores) por onde todo caminho do Início
-- até "alvo" passa, sem incluir o próprio alvo. Alvo inalcançável: lista vazia. etapa_inicial: a do Início
-- (informada na publicação, quando a linha da versão ainda está sendo gravada); nula: lida da versão.
CREATE OR REPLACE FUNCTION Processos.etapas_sempre_antes(versao uuid, alvo uuid, etapa_inicial uuid DEFAULT NULL) RETURNS uuid[] LANGUAGE plpgsql STABLE AS $$
DECLARE
    inicio uuid;
    nos uuid[];
    arestas uuid[][];
    dom jsonb := '{}'::jsonb;
    mudou boolean := true;
    voltas integer := 0;
    no uuid;
    novo text[];
    anterior text[];
    pred uuid;
    primeiro boolean;
BEGIN
    inicio := etapa_inicial;
    IF inicio IS NULL THEN
        SELECT ID_ETAPA_INICIAL INTO inicio FROM Processos.PROTOCOLO_VERSOES WHERE ID_PROTOCOLO_VERSAO = versao;
    END IF;
    IF inicio IS NULL THEN RETURN ARRAY[]::uuid[]; END IF;
    WITH RECURSIVE cadeia AS (
            SELECT etapa.ID_PROTOCOLO_ETAPA AS origem, etapa.ID_ENCAMINHAMENTO AS enc
              FROM Processos.PROTOCOLOS_ETAPAS etapa
             WHERE etapa.ID_PROTOCOLO_VERSAO = versao AND etapa.ID_ENCAMINHAMENTO IS NOT NULL
            UNION
            SELECT c.origem, x.ID_PROXIMO_ENCAMINHAMENTO
              FROM cadeia c JOIN Processos.ENCAMINHAMENTOS x ON x.ID_ENCAMINHAMENTO = c.enc
             WHERE x.ID_PROXIMO_ENCAMINHAMENTO IS NOT NULL),
         ligacoes AS (
            SELECT DISTINCT c.origem, x.ID_PROXIMA_ETAPA AS destino
              FROM cadeia c JOIN Processos.ENCAMINHAMENTOS x ON x.ID_ENCAMINHAMENTO = c.enc
             WHERE x.ID_PROXIMA_ETAPA IS NOT NULL),
         alcancadas AS (
            SELECT inicio AS id
            UNION
            SELECT l.destino FROM alcancadas a JOIN ligacoes l ON l.origem = a.id)
    SELECT (SELECT array_agg(id) FROM alcancadas),
           (SELECT array_agg(ARRAY[l.origem, l.destino]) FROM ligacoes l WHERE l.origem IN (SELECT id FROM alcancadas))
      INTO nos, arestas;
    IF NOT alvo = ANY (nos) THEN RETURN ARRAY[]::uuid[]; END IF;
    -- Início: só ele; os demais começam com todos os nós.
    FOREACH no IN ARRAY nos LOOP
        dom := dom || jsonb_build_object(no::text,
                 CASE WHEN no = inicio THEN to_jsonb(ARRAY[no::text]) ELSE to_jsonb(nos::text[]) END);
    END LOOP;
    WHILE mudou LOOP
        mudou := false;
        voltas := voltas + 1;
        IF voltas > 1000 THEN RAISE EXCEPTION 'Fluxo grande demais para calcular as etapas anteriores.'; END IF;
        FOREACH no IN ARRAY nos LOOP
            CONTINUE WHEN no = inicio;
            novo := NULL;
            primeiro := true;
            FOR pred IN SELECT DISTINCT arestas[i][1] FROM generate_subscripts(arestas, 1) i WHERE arestas[i][2] = no LOOP
                IF primeiro THEN
                    novo := ARRAY(SELECT jsonb_array_elements_text(dom -> pred::text));
                    primeiro := false;
                ELSE
                    novo := ARRAY(SELECT x FROM unnest(novo) x WHERE x IN (SELECT jsonb_array_elements_text(dom -> pred::text)));
                END IF;
            END LOOP;
            novo := ARRAY(SELECT DISTINCT x FROM unnest(COALESCE(novo, ARRAY[]::text[]) || no::text) x ORDER BY x);
            anterior := ARRAY(SELECT x FROM jsonb_array_elements_text(dom -> no::text) x ORDER BY x);
            IF novo IS DISTINCT FROM anterior THEN
                dom := jsonb_set(dom, ARRAY[no::text], to_jsonb(novo));
                mudou := true;
            END IF;
        END LOOP;
    END LOOP;
    RETURN ARRAY(SELECT x::uuid FROM jsonb_array_elements_text(dom -> alvo::text) x WHERE x <> alvo::text);
END;
$$;

-- A etapa executada e o documento gerado precisam pertencer à versão do Processo.
CREATE OR REPLACE FUNCTION Processos.validar_processo_protocolo() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VERSOES WHERE ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO
                   AND NR_VERSAO > 0) THEN
        RAISE EXCEPTION 'Processo só pode utilizar versão publicada de Protocolo.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_validar_processo_protocolo BEFORE INSERT OR UPDATE OF ID_PROTOCOLO_VERSAO ON Processos.PROCESSOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_processo_protocolo();

CREATE OR REPLACE FUNCTION Processos.validar_processo_etapa() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Processos.PROCESSOS p JOIN Processos.PROTOCOLOS_ETAPAS e
                   ON e.ID_PROTOCOLO_VERSAO = p.ID_PROTOCOLO_VERSAO
                   WHERE p.ID_PROCESSO = NEW.ID_PROCESSO AND e.ID_PROTOCOLO_ETAPA = NEW.ID_PROTOCOLO_ETAPA) THEN
        RAISE EXCEPTION 'Etapa não pertence à versão do Protocolo utilizada pelo Processo.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_validar_processo_etapa BEFORE INSERT OR UPDATE ON Processos.PROCESSO_ETAPAS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_processo_etapa();

CREATE OR REPLACE FUNCTION Processos.validar_passagem_encaminhamento() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    id_versao uuid;
BEGIN
    SELECT ID_PROTOCOLO_VERSAO INTO id_versao FROM Processos.PROCESSOS WHERE ID_PROCESSO = NEW.ID_PROCESSO;
    IF NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLOS_ETAPAS
                   WHERE ID_PROTOCOLO_ETAPA = NEW.ID_PROTOCOLO_ETAPA_DESTINO AND ID_PROTOCOLO_VERSAO = id_versao) THEN
        RAISE EXCEPTION 'Destino não pertence à versão do Protocolo deste Processo.';
    END IF;
    IF NEW.ID_ENCAMINHAMENTO IS NOT NULL AND NOT EXISTS
       (SELECT 1 FROM Processos.ENCAMINHAMENTOS
        WHERE ID_ENCAMINHAMENTO = NEW.ID_ENCAMINHAMENTO AND ID_PROTOCOLO_VERSAO = id_versao
          AND ID_PROXIMA_ETAPA = NEW.ID_PROTOCOLO_ETAPA_DESTINO) THEN
        RAISE EXCEPTION 'Encaminhamento não leva ao destino desta passagem.';
    END IF;
    IF NEW.ID_PROCESSO_ETAPA IS NOT NULL AND NOT EXISTS
       (SELECT 1 FROM Processos.PROCESSO_ETAPAS
        WHERE ID_PROCESSO_ETAPA = NEW.ID_PROCESSO_ETAPA AND ID_PROCESSO = NEW.ID_PROCESSO
          AND ID_PROTOCOLO_ETAPA = NEW.ID_PROTOCOLO_ETAPA_DESTINO
          AND NR_PASSAGEM = NEW.NR_PASSAGEM_DESTINO) THEN
        RAISE EXCEPTION 'Instância de destino não corresponde à etapa e passagem registradas.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_validar_passagem_encaminhamento BEFORE INSERT OR UPDATE ON Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_passagem_encaminhamento();

CREATE OR REPLACE FUNCTION Processos.validar_processo_documento() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Processos.PROCESSOS p JOIN Processos.PROTOCOLO_VERSAO_DOCUMENTOS d
                   ON d.ID_PROTOCOLO_VERSAO = p.ID_PROTOCOLO_VERSAO
                   WHERE p.ID_PROCESSO = NEW.ID_PROCESSO
                     AND d.ID_PROTOCOLO_DOCUMENTO_VERSAO = NEW.ID_PROTOCOLO_DOCUMENTO_VERSAO) THEN
        RAISE EXCEPTION 'Documento não foi selecionado pela versão do Protocolo deste Processo.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_validar_processo_documento BEFORE INSERT OR UPDATE ON Processos.PROCESSO_DOCUMENTO
FOR EACH ROW EXECUTE FUNCTION Processos.validar_processo_documento();

-- O PDF de origem deve estar em uma subpasta da pasta do Protocolo.
CREATE OR REPLACE FUNCTION Processos.validar_pdf_protocolo() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM Processos.PROTOCOLO_DOCUMENTO_VERSOES dv
        JOIN Processos.PROTOCOLO_DOCUMENTOS d USING (ID_PROTOCOLO_DOCUMENTO)
        JOIN Processos.PROTOCOLOS p USING (ID_PROTOCOLO)
        JOIN Docs.ARQUIVO_VERSOES av ON av.ID_ARQUIVO_VERSAO = NEW.ID_ARQUIVO_MODELO_PDF
        JOIN Docs.ARQUIVOS a ON a.ID_ARQUIVO = av.ID_ARQUIVO
        JOIN Docs.PASTAS pasta ON pasta.ID_PASTA = a.ID_PASTA
        WHERE dv.ID_PROTOCOLO_DOCUMENTO_VERSAO = NEW.ID_PROTOCOLO_DOCUMENTO_VERSAO
          AND lower(a.CD_CONTENT_TYPE) = 'application/pdf'
          AND a.DT_LIXEIRA IS NULL AND a.DT_EXCLUSAO IS NULL
          AND pasta.ID_PASTA_PAI = p.ID_PASTA
          AND pasta.DT_LIXEIRA IS NULL AND pasta.DT_EXCLUSAO IS NULL
    ) THEN
        RAISE EXCEPTION 'PDF de origem deve estar ativo em uma subpasta do Protocolo.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_validar_pdf_protocolo BEFORE INSERT OR UPDATE ON Processos.PROTOCOLO_DOCUMENTO_PDF
FOR EACH ROW EXECUTE FUNCTION Processos.validar_pdf_protocolo();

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
CREATE TRIGGER trg_validar_pdf_campo BEFORE INSERT OR UPDATE ON Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_pdf_campo();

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
CREATE TRIGGER trg_validar_docx_campo BEFORE INSERT OR UPDATE ON Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_docx_campo();

-- Impede que um PDF referenciado deixe de ser legível por lixeira, mudança de MIME ou pasta.
CREATE OR REPLACE FUNCTION Processos.proteger_arquivo_pdf_referenciado() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Docs.ARQUIVO_VERSOES av JOIN Processos.PROTOCOLO_DOCUMENTO_PDF pdf
                   ON pdf.ID_ARQUIVO_MODELO_PDF = av.ID_ARQUIVO_VERSAO WHERE av.ID_ARQUIVO = OLD.ID_ARQUIVO) THEN
        IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
        RETURN NEW;
    END IF;
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'Arquivo PDF ainda referenciado por um Protocolo.'; END IF;
    IF NEW.ID_PASTA IS DISTINCT FROM OLD.ID_PASTA OR NEW.CD_CONTENT_TYPE IS DISTINCT FROM OLD.CD_CONTENT_TYPE
       OR NEW.DT_LIXEIRA IS NOT NULL OR NEW.DT_EXCLUSAO IS NOT NULL THEN
        IF NEW.DT_LIXEIRA IS NOT NULL OR NEW.DT_EXCLUSAO IS NOT NULL
           OR lower(NEW.CD_CONTENT_TYPE) IS DISTINCT FROM 'application/pdf'
           OR EXISTS (
               SELECT 1 FROM Docs.ARQUIVO_VERSOES av
               JOIN Processos.PROTOCOLO_DOCUMENTO_PDF pdf ON pdf.ID_ARQUIVO_MODELO_PDF = av.ID_ARQUIVO_VERSAO
               JOIN Processos.PROTOCOLO_DOCUMENTO_VERSOES dv USING (ID_PROTOCOLO_DOCUMENTO_VERSAO)
               JOIN Processos.PROTOCOLO_DOCUMENTOS d USING (ID_PROTOCOLO_DOCUMENTO)
               JOIN Processos.PROTOCOLOS p USING (ID_PROTOCOLO)
               LEFT JOIN Docs.PASTAS pasta ON pasta.ID_PASTA = NEW.ID_PASTA
               WHERE av.ID_ARQUIVO = OLD.ID_ARQUIVO
                 AND (pasta.ID_PASTA IS NULL OR pasta.ID_PASTA_PAI IS DISTINCT FROM p.ID_PASTA
                      OR pasta.DT_LIXEIRA IS NOT NULL OR pasta.DT_EXCLUSAO IS NOT NULL)
           ) THEN
            RAISE EXCEPTION 'Alteração deixaria indisponível um PDF de Protocolo.';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_proteger_arquivo_pdf BEFORE UPDATE OF ID_PASTA, CD_CONTENT_TYPE, DT_LIXEIRA, DT_EXCLUSAO OR DELETE ON Docs.ARQUIVOS
FOR EACH ROW EXECUTE FUNCTION Processos.proteger_arquivo_pdf_referenciado();

CREATE OR REPLACE FUNCTION Processos.proteger_pasta_pdf_referenciado() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Docs.ARQUIVOS a JOIN Docs.ARQUIVO_VERSOES av USING (ID_ARQUIVO)
                   JOIN Processos.PROTOCOLO_DOCUMENTO_PDF pdf ON pdf.ID_ARQUIVO_MODELO_PDF = av.ID_ARQUIVO_VERSAO
                   WHERE a.ID_PASTA = OLD.ID_PASTA) THEN
        IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
        RETURN NEW;
    END IF;
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'Pasta contém PDF referenciado por um Protocolo.'; END IF;
    IF NEW.DT_LIXEIRA IS NOT NULL OR NEW.DT_EXCLUSAO IS NOT NULL OR EXISTS (
        SELECT 1 FROM Docs.ARQUIVOS a JOIN Docs.ARQUIVO_VERSOES av USING (ID_ARQUIVO)
        JOIN Processos.PROTOCOLO_DOCUMENTO_PDF pdf ON pdf.ID_ARQUIVO_MODELO_PDF = av.ID_ARQUIVO_VERSAO
        JOIN Processos.PROTOCOLO_DOCUMENTO_VERSOES dv USING (ID_PROTOCOLO_DOCUMENTO_VERSAO)
        JOIN Processos.PROTOCOLO_DOCUMENTOS d USING (ID_PROTOCOLO_DOCUMENTO)
        JOIN Processos.PROTOCOLOS p USING (ID_PROTOCOLO)
        WHERE a.ID_PASTA = OLD.ID_PASTA AND NEW.ID_PASTA_PAI IS DISTINCT FROM p.ID_PASTA
    ) THEN
        RAISE EXCEPTION 'Pasta de PDF referenciado deve permanecer ativa e sob o Protocolo.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_proteger_pasta_pdf BEFORE UPDATE OF ID_PASTA_PAI, DT_LIXEIRA, DT_EXCLUSAO OR DELETE ON Docs.PASTAS
FOR EACH ROW EXECUTE FUNCTION Processos.proteger_pasta_pdf_referenciado();

-- M-17: impede que um modelo Word referenciado deixe de ser legível por lixeira, mudança de MIME ou pasta.
CREATE OR REPLACE FUNCTION Processos.proteger_arquivo_docx_referenciado() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Docs.ARQUIVO_VERSOES av JOIN Processos.PROTOCOLO_DOCUMENTO_DOCX pdf
                   ON pdf.ID_ARQUIVO_MODELO_DOCX = av.ID_ARQUIVO_VERSAO WHERE av.ID_ARQUIVO = OLD.ID_ARQUIVO) THEN
        IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
        RETURN NEW;
    END IF;
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'Arquivo Word ainda referenciado por um Protocolo.'; END IF;
    IF NEW.ID_PASTA IS DISTINCT FROM OLD.ID_PASTA OR NEW.CD_CONTENT_TYPE IS DISTINCT FROM OLD.CD_CONTENT_TYPE
       OR NEW.DT_LIXEIRA IS NOT NULL OR NEW.DT_EXCLUSAO IS NOT NULL THEN
        IF NEW.DT_LIXEIRA IS NOT NULL OR NEW.DT_EXCLUSAO IS NOT NULL
           OR lower(NEW.CD_CONTENT_TYPE) IS DISTINCT FROM 'application/vnd.openxmlformats-officedocument.wordprocessingml.document'
           OR EXISTS (
               SELECT 1 FROM Docs.ARQUIVO_VERSOES av
               JOIN Processos.PROTOCOLO_DOCUMENTO_DOCX pdf ON pdf.ID_ARQUIVO_MODELO_DOCX = av.ID_ARQUIVO_VERSAO
               JOIN Processos.PROTOCOLO_DOCUMENTO_VERSOES dv USING (ID_PROTOCOLO_DOCUMENTO_VERSAO)
               JOIN Processos.PROTOCOLO_DOCUMENTOS d USING (ID_PROTOCOLO_DOCUMENTO)
               JOIN Processos.PROTOCOLOS p USING (ID_PROTOCOLO)
               LEFT JOIN Docs.PASTAS pasta ON pasta.ID_PASTA = NEW.ID_PASTA
               WHERE av.ID_ARQUIVO = OLD.ID_ARQUIVO
                 AND (pasta.ID_PASTA IS NULL OR pasta.ID_PASTA_PAI IS DISTINCT FROM p.ID_PASTA
                      OR pasta.DT_LIXEIRA IS NOT NULL OR pasta.DT_EXCLUSAO IS NOT NULL)
           ) THEN
            RAISE EXCEPTION 'Alteração deixaria indisponível um modelo Word de Protocolo.';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_proteger_arquivo_docx BEFORE UPDATE OF ID_PASTA, CD_CONTENT_TYPE, DT_LIXEIRA, DT_EXCLUSAO OR DELETE ON Docs.ARQUIVOS
FOR EACH ROW EXECUTE FUNCTION Processos.proteger_arquivo_docx_referenciado();

CREATE OR REPLACE FUNCTION Processos.proteger_pasta_docx_referenciado() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Docs.ARQUIVOS a JOIN Docs.ARQUIVO_VERSOES av USING (ID_ARQUIVO)
                   JOIN Processos.PROTOCOLO_DOCUMENTO_DOCX pdf ON pdf.ID_ARQUIVO_MODELO_DOCX = av.ID_ARQUIVO_VERSAO
                   WHERE a.ID_PASTA = OLD.ID_PASTA) THEN
        IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
        RETURN NEW;
    END IF;
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'Pasta contém modelo Word referenciado por um Protocolo.'; END IF;
    IF NEW.DT_LIXEIRA IS NOT NULL OR NEW.DT_EXCLUSAO IS NOT NULL OR EXISTS (
        SELECT 1 FROM Docs.ARQUIVOS a JOIN Docs.ARQUIVO_VERSOES av USING (ID_ARQUIVO)
        JOIN Processos.PROTOCOLO_DOCUMENTO_DOCX pdf ON pdf.ID_ARQUIVO_MODELO_DOCX = av.ID_ARQUIVO_VERSAO
        JOIN Processos.PROTOCOLO_DOCUMENTO_VERSOES dv USING (ID_PROTOCOLO_DOCUMENTO_VERSAO)
        JOIN Processos.PROTOCOLO_DOCUMENTOS d USING (ID_PROTOCOLO_DOCUMENTO)
        JOIN Processos.PROTOCOLOS p USING (ID_PROTOCOLO)
        WHERE a.ID_PASTA = OLD.ID_PASTA AND NEW.ID_PASTA_PAI IS DISTINCT FROM p.ID_PASTA
    ) THEN
        RAISE EXCEPTION 'Pasta de modelo Word referenciado deve permanecer ativa e sob o Protocolo.';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_proteger_pasta_docx BEFORE UPDATE OF ID_PASTA_PAI, DT_LIXEIRA, DT_EXCLUSAO OR DELETE ON Docs.PASTAS
FOR EACH ROW EXECUTE FUNCTION Processos.proteger_pasta_docx_referenciado();

-- O responsável atual da etapa deve ser o único vínculo de responsabilidade vigente.
-- A verificação é diferida para permitir inserir o histórico e atualizar a etapa na mesma transação.
CREATE OR REPLACE FUNCTION Processos.validar_responsavel_vigente() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    id_etapa uuid;
    id_atual uuid;
    id_historico uuid;
    quantidade integer;
BEGIN
    FOR id_etapa IN SELECT DISTINCT valor FROM (VALUES
        (CASE WHEN TG_OP <> 'INSERT' THEN OLD.ID_PROCESSO_ETAPA END),
        (CASE WHEN TG_OP <> 'DELETE' THEN NEW.ID_PROCESSO_ETAPA END)
    ) AS ids(valor) WHERE valor IS NOT NULL LOOP
        SELECT ID_USUARIO_RESPONSAVEL INTO id_atual FROM Processos.PROCESSO_ETAPAS
         WHERE ID_PROCESSO_ETAPA = id_etapa;
        IF NOT FOUND THEN CONTINUE; END IF;
        SELECT count(*) INTO quantidade
          FROM Processos.PROCESSO_ETAPA_RESPONSAVEIS
         WHERE ID_PROCESSO_ETAPA = id_etapa AND DT_FIM IS NULL;
        SELECT ID_USUARIO_SISTEMA INTO id_historico
          FROM Processos.PROCESSO_ETAPA_RESPONSAVEIS
         WHERE ID_PROCESSO_ETAPA = id_etapa AND DT_FIM IS NULL LIMIT 1;
        IF (id_atual IS NULL AND quantidade <> 0)
           OR (id_atual IS NOT NULL AND (quantidade <> 1 OR id_atual IS DISTINCT FROM id_historico)) THEN
            RAISE EXCEPTION 'Responsável atual diverge do histórico vigente da etapa %.', id_etapa;
        END IF;
    END LOOP;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER trg_responsavel_vigente_etapa AFTER INSERT OR UPDATE OR DELETE ON Processos.PROCESSO_ETAPAS
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION Processos.validar_responsavel_vigente();
CREATE CONSTRAINT TRIGGER trg_responsavel_vigente_historico AFTER INSERT OR UPDATE OR DELETE ON Processos.PROCESSO_ETAPA_RESPONSAVEIS
DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION Processos.validar_responsavel_vigente();

-- M-03: número do processo. Gerado no INSERT, com incremento atômico por protocolo e ano; imutável.
CREATE OR REPLACE FUNCTION Processos.numerar_processo() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    protocolo uuid;
    prefixo text;
    sequencia char(1);
    fuso text;
    ano smallint;
    numero integer;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        IF NEW.CD_NUMERO IS DISTINCT FROM OLD.CD_NUMERO THEN
            RAISE EXCEPTION 'O número do processo é imutável.';
        END IF;
        RETURN NEW;
    END IF;
    IF NEW.CD_NUMERO IS NOT NULL THEN RETURN NEW; END IF;

    SELECT p.ID_PROTOCOLO, p.CD_PREFIXO, p.TP_SEQUENCIA INTO protocolo, prefixo, sequencia
      FROM Processos.PROTOCOLO_VERSOES v JOIN Processos.PROTOCOLOS p USING (ID_PROTOCOLO)
     WHERE v.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO;
    IF prefixo IS NULL THEN
        RAISE EXCEPTION 'O Protocolo precisa de prefixo para numerar processos.';
    END IF;
    SELECT CD_FUSO_HORARIO INTO fuso FROM Cadastro.INSTITUICAO WHERE ID_INSTITUICAO = 1;
    ano := CASE WHEN sequencia = 'A'
                THEN extract(year FROM COALESCE(NEW.DT_INICIO, now()) AT TIME ZONE COALESCE(fuso, 'UTC'))::smallint
                ELSE 0 END;

    INSERT INTO Processos.PROTOCOLO_SEQUENCIAS AS s (ID_PROTOCOLO, NR_ANO, NR_ULTIMO)
    VALUES (protocolo, ano, 1)
    ON CONFLICT (ID_PROTOCOLO, NR_ANO) DO UPDATE SET NR_ULTIMO = s.NR_ULTIMO + 1
    RETURNING NR_ULTIMO INTO numero;

    NEW.CD_NUMERO := prefixo || '-' || CASE WHEN ano > 0 THEN ano::text || '-' ELSE '' END || lpad(numero::text, 6, '0');
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_numerar_processo BEFORE INSERT OR UPDATE OF CD_NUMERO ON Processos.PROCESSOS
FOR EACH ROW EXECUTE FUNCTION Processos.numerar_processo();

-- M-06: grupo de origem = lotação de quem iniciou, gravada no INSERT e imutável.
-- O valor enviado pela aplicação é ignorado; numa alteração, o valor anterior é mantido.
CREATE OR REPLACE FUNCTION Processos.definir_grupo_origem() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF TG_OP = 'UPDATE' THEN
    NEW.ID_GRUPO_ORIGEM := OLD.ID_GRUPO_ORIGEM;
    RETURN NEW;
  END IF;
  SELECT vt.ID_GRUPO INTO NEW.ID_GRUPO_ORIGEM
    FROM Cadastro.VINCULO_TAGS vt
   WHERE vt.ID_USUARIO_SISTEMA = NEW.ID_USUARIO_INICIOU AND vt.CD_TAG = 'lotacao' AND vt.SN_ATIVO;
  RETURN NEW;
END $$;
DROP TRIGGER IF EXISTS trg_definir_grupo_origem ON Processos.PROCESSOS;
CREATE TRIGGER trg_definir_grupo_origem BEFORE INSERT OR UPDATE OF ID_GRUPO_ORIGEM ON Processos.PROCESSOS
FOR EACH ROW EXECUTE FUNCTION Processos.definir_grupo_origem();

-- M-01 (b): data limite a partir do prazo. U dias úteis (seg-sex, sem feriados) e C corridos vencem no fim do dia; H horas exatas.
CREATE OR REPLACE FUNCTION Processos.calcular_limite(inicio timestamptz, prazo integer, unidade char) RETURNS timestamptz
LANGUAGE plpgsql STABLE AS $$
DECLARE
    fuso text;
    dia date;
    contados integer := 0;
BEGIN
    IF prazo IS NULL OR unidade IS NULL THEN RETURN NULL; END IF;
    IF unidade = 'H' THEN RETURN inicio + make_interval(hours => prazo); END IF;
    SELECT COALESCE(CD_FUSO_HORARIO, 'UTC') INTO fuso FROM Cadastro.INSTITUICAO WHERE ID_INSTITUICAO = 1;
    fuso := COALESCE(fuso, 'UTC');
    dia := (inicio AT TIME ZONE fuso)::date;
    IF unidade = 'C' THEN
        dia := dia + prazo;
    ELSE
        WHILE contados < prazo LOOP
            dia := dia + 1;
            IF extract(isodow FROM dia) < 6 THEN contados := contados + 1; END IF;
        END LOOP;
    END IF;
    RETURN ((dia + 1)::timestamp - interval '1 second') AT TIME ZONE fuso;
END;
$$;

CREATE OR REPLACE FUNCTION Processos.definir_limite_etapa() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.DT_LIMITE IS NULL THEN
        SELECT Processos.calcular_limite(NEW.DT_DISPONIBILIZACAO, NR_PRAZO, TP_UNIDADE_PRAZO) INTO NEW.DT_LIMITE
          FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_ETAPA = NEW.ID_PROTOCOLO_ETAPA;
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER trg_definir_limite_etapa BEFORE INSERT ON Processos.PROCESSO_ETAPAS
FOR EACH ROW EXECUTE FUNCTION Processos.definir_limite_etapa();

-- M-05: prazo do substituto = DT_LIMITE + o mesmo prazo da etapa. Sempre calculado pelo banco
-- (valor informado é ignorado); nulo sem prazo ou sem regra de substituto na etapa.
-- M-19 (31/12): exceção da prorrogação. No UPDATE, se DT_LIMITE e DT_LIMITE_SUBSTITUTO andam exatamente
-- o mesmo intervalo (comparado em milissegundos, precisão do Java), o valor informado é mantido.
CREATE OR REPLACE FUNCTION Processos.definir_limite_substituto() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'UPDATE' AND OLD.DT_LIMITE IS NOT NULL AND OLD.DT_LIMITE_SUBSTITUTO IS NOT NULL
       AND NEW.DT_LIMITE IS NOT NULL AND NEW.DT_LIMITE_SUBSTITUTO IS NOT NULL
       AND date_trunc('milliseconds', NEW.DT_LIMITE) - date_trunc('milliseconds', OLD.DT_LIMITE)
         = date_trunc('milliseconds', NEW.DT_LIMITE_SUBSTITUTO) - date_trunc('milliseconds', OLD.DT_LIMITE_SUBSTITUTO) THEN
        RETURN NEW;
    END IF;
    NEW.DT_LIMITE_SUBSTITUTO := NULL;
    IF NEW.DT_LIMITE IS NOT NULL AND EXISTS (SELECT 1 FROM Processos.PROTOCOLO_ETAPA_DESTINATARIOS
                                              WHERE ID_PROTOCOLO_ETAPA = NEW.ID_PROTOCOLO_ETAPA AND TP_PAPEL = 'S') THEN
        SELECT Processos.calcular_limite(NEW.DT_LIMITE, NR_PRAZO, TP_UNIDADE_PRAZO) INTO NEW.DT_LIMITE_SUBSTITUTO
          FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_ETAPA = NEW.ID_PROTOCOLO_ETAPA;
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_definir_limite_substituto ON Processos.PROCESSO_ETAPAS;
CREATE TRIGGER trg_definir_limite_substituto BEFORE INSERT OR UPDATE OF DT_LIMITE, DT_LIMITE_SUBSTITUTO ON Processos.PROCESSO_ETAPAS
FOR EACH ROW EXECUTE FUNCTION Processos.definir_limite_substituto();

-- M-05: ações do gestor do processo. Só o gestor do processo, em etapa aberta, com destino ativo.
-- DT_INCLUSAO gerado pelo banco; o histórico não se altera nem se apaga.
CREATE OR REPLACE FUNCTION Processos.registrar_acao_gestor() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    gestor uuid;
    finalizada timestamptz;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        RAISE EXCEPTION 'Ações do gestor são histórico: não podem ser alteradas nem apagadas.';
    END IF;
    SELECT p.ID_USUARIO_GESTOR, e.DT_FINALIZACAO INTO gestor, finalizada
      FROM Processos.PROCESSO_ETAPAS e JOIN Processos.PROCESSOS p ON p.ID_PROCESSO = e.ID_PROCESSO
     WHERE e.ID_PROCESSO_ETAPA = NEW.ID_PROCESSO_ETAPA;
    IF gestor IS DISTINCT FROM NEW.ID_USUARIO_GESTOR THEN
        RAISE EXCEPTION 'Só o gestor do processo pode devolver, transferir ou assumir a etapa.';
    END IF;
    IF finalizada IS NOT NULL THEN
        RAISE EXCEPTION 'A etapa já foi concluída.';
    END IF;
    IF NEW.ID_USUARIO_DESTINO IS NOT NULL AND NOT EXISTS
       (SELECT 1 FROM Cadastro.USUARIOS_SISTEMA WHERE ID_USUARIO_SISTEMA = NEW.ID_USUARIO_DESTINO AND DT_EXCLUSAO IS NULL) THEN
        RAISE EXCEPTION 'A pessoa de destino não está ativa.';
    END IF;
    IF NEW.ID_GRUPO IS NOT NULL AND NOT EXISTS
       (SELECT 1 FROM Cadastro.GRUPOS WHERE ID_GRUPO = NEW.ID_GRUPO AND SN_ATIVO) THEN
        RAISE EXCEPTION 'O grupo de destino não está ativo.';
    END IF;
    NEW.DT_INCLUSAO := CURRENT_TIMESTAMP;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_registrar_acao_gestor ON Processos.PROCESSO_ETAPA_ACOES_GESTOR;
CREATE TRIGGER trg_registrar_acao_gestor BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROCESSO_ETAPA_ACOES_GESTOR
FOR EACH ROW EXECUTE FUNCTION Processos.registrar_acao_gestor();

-- Opção única (O) usa PROCESSO_VARIAVEL_VALORES.CD_OPCAO; múltipla escolha (C) usa PROCESSO_VARIAVEL_OPCOES.
CREATE OR REPLACE FUNCTION Processos.validar_valor_opcao() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    tipo char(1);
BEGIN
    IF NEW.CD_OPCAO IS NULL THEN RETURN NEW; END IF;
    SELECT TP_DADO INTO tipo FROM Processos.PROTOCOLO_VARIAVEIS WHERE ID_VARIAVEL = NEW.ID_VARIAVEL;
    IF tipo IS DISTINCT FROM 'O' THEN
        RAISE EXCEPTION 'CD_OPCAO só é usado em campo de opção única (tipo O); múltipla escolha grava em PROCESSO_VARIAVEL_OPCOES.';
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_validar_valor_opcao ON Processos.PROCESSO_VARIAVEL_VALORES;
CREATE TRIGGER trg_validar_valor_opcao BEFORE INSERT OR UPDATE OF CD_OPCAO, ID_VARIAVEL ON Processos.PROCESSO_VARIAVEL_VALORES
FOR EACH ROW EXECUTE FUNCTION Processos.validar_valor_opcao();

CREATE OR REPLACE FUNCTION Processos.validar_opcao_multipla() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM Processos.PROTOCOLO_VARIAVEIS WHERE ID_VARIAVEL = NEW.ID_VARIAVEL AND TP_DADO = 'C') THEN
        RAISE EXCEPTION 'PROCESSO_VARIAVEL_OPCOES só aceita campos de múltipla escolha (tipo C).';
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_validar_opcao_multipla ON Processos.PROCESSO_VARIAVEL_OPCOES;
CREATE TRIGGER trg_validar_opcao_multipla BEFORE INSERT OR UPDATE ON Processos.PROCESSO_VARIAVEL_OPCOES
FOR EACH ROW EXECUTE FUNCTION Processos.validar_opcao_multipla();


-- M-18 (23/12/2026): FORM 1173 — código da etapa, condição simples, anexos juntados, assinatura.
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

-- a) Validação da condição (usada no campo e na publicação).
-- M-18/M-19: avaliador único da condição (formulário e direcionamento).
-- campo: o próprio campo (condição do formulário), para recusar a autorreferência; nulo no direcionamento.
CREATE OR REPLACE FUNCTION Processos.erro_condicao(versao uuid, campo uuid, condicao jsonb) RETURNS text LANGUAGE plpgsql STABLE AS $$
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
        RETURN 'Condição mal formada: esperado {"modo":"T|Q","regras":[...]} com ao menos uma regra.';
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
          FROM Processos.PROTOCOLO_VERSAO_VARIAVEIS x
          JOIN Processos.PROTOCOLO_VARIAVEIS v ON v.ID_VARIAVEL = x.ID_VARIAVEL
          JOIN Processos.PROTOCOLO_VARIAVEL_VERSOES vv ON vv.ID_VARIAVEL = x.ID_VARIAVEL AND vv.NR_VERSAO = x.NR_VERSAO
         WHERE x.ID_PROTOCOLO_VERSAO = versao AND x.ID_VARIAVEL = alvo;
        IF NOT FOUND THEN RETURN 'A condição usa um campo que não está nesta versão do Protocolo.'; END IF;
        -- Operadores por tipo: = (E) e != (N) em todos, menos Múltipla escolha; contém (C) só em Múltipla escolha;
        -- > >= < <= nos tipos que têm ordem (número, valor monetário, data, hora, data e hora).
        IF tipo = 'C' THEN
            IF operador <> 'C' THEN RETURN 'Em Múltipla escolha o operador da condição é C (contém).'; END IF;
        ELSIF tipo IN ('I', 'R', 'V', 'D', 'H', 'T') THEN
            IF operador NOT IN ('E', 'N', '>', '>=', '<', '<=') THEN
                RETURN 'Operador da condição não serve para o tipo do campo (use E, N, >, >=, < ou <=).';
            END IF;
        ELSIF operador NOT IN ('E', 'N') THEN
            RETURN 'Operador da condição não serve para o tipo do campo (Texto, Moeda, Sim/Não e Lista: E ou N).';
        END IF;
        -- Valor no formato do tipo.
        IF tipo = 'B' AND valor NOT IN ('S', 'N') THEN
            RETURN 'Em campo Sim/Não o valor da condição é S ou N.';
        ELSIF tipo IN ('O', 'C') AND NOT EXISTS (
               SELECT 1 FROM jsonb_array_elements(CASE WHEN jsonb_typeof(definicao -> 'opcoes') = 'array'
                                                       THEN definicao -> 'opcoes' ELSE '[]'::jsonb END) o
                WHERE o ->> 'codigo' = valor) THEN
            RETURN format('A opção "%s" não existe no campo da condição.', valor);
        ELSIF tipo = 'S' AND BTRIM(valor) = '' THEN
            RETURN 'Informe o texto da condição.';
        ELSIF tipo = 'M' AND valor !~ '^[A-Z]{3}$' THEN
            RETURN 'Em campo Moeda o valor da condição é o código de 3 letras (ex.: BRL).';
        ELSIF tipo = 'I' AND valor !~ '^-?[0-9]{1,18}$' THEN
            RETURN 'Em campo Inteiro o valor da condição é um número inteiro.';
        ELSIF tipo IN ('R', 'V') AND valor !~ '^-?[0-9]{1,24}(\.[0-9]{1,6})?$' THEN
            RETURN 'Em campo numérico o valor da condição é um número com ponto decimal (ex.: 10000.50).';
        ELSIF tipo = 'V' AND COALESCE(regra ->> 'moeda', '') !~ '^[A-Z]{3}$' THEN
            RETURN 'Em Valor monetário a condição informa também a moeda (ex.: "moeda":"BRL").';
        ELSIF tipo = 'D' AND (valor !~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}$' OR NOT Processos.texto_e_data(valor, 'date')) THEN
            RETURN 'Em campo Data o valor da condição é AAAA-MM-DD.';
        ELSIF tipo = 'H' AND (valor !~ '^[0-9]{2}:[0-9]{2}(:[0-9]{2})?$' OR NOT Processos.texto_e_data(valor, 'time')) THEN
            RETURN 'Em campo Hora o valor da condição é HH:MM ou HH:MM:SS.';
        ELSIF tipo = 'T' AND (valor !~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}' OR NOT Processos.texto_e_data(valor, 'timestamptz')) THEN
            RETURN 'Em campo Data e hora o valor da condição é AAAA-MM-DDTHH:MM (com fuso, se quiser).';
        END IF;
    END LOOP;
    RETURN NULL;
END;
$$;

-- Apoio: o texto converte para o tipo indicado (date, time ou timestamptz)?
CREATE OR REPLACE FUNCTION Processos.texto_e_data(valor text, tipo text) RETURNS boolean LANGUAGE plpgsql IMMUTABLE AS $$
BEGIN
    IF tipo = 'date' THEN PERFORM valor::date;
    ELSIF tipo = 'time' THEN PERFORM valor::time;
    ELSE PERFORM valor::timestamptz;
    END IF;
    RETURN true;
EXCEPTION WHEN others THEN
    RETURN false;
END;
$$;

-- Condição do campo do formulário: mesma regra, com a versão do formulário (mantém a assinatura usada pelo back).
CREATE OR REPLACE FUNCTION Processos.erro_condicao_campo(formulario uuid, campo uuid, condicao jsonb) RETURNS text LANGUAGE plpgsql STABLE AS $$
BEGIN
    RETURN Processos.erro_condicao((SELECT ID_PROTOCOLO_VERSAO FROM Processos.FORMULARIOS WHERE ID_FORMULARIO = formulario), campo, condicao);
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

-- M-19: suspensão do processo por quem executa uma etapa; desfecho pelo gestor.
CREATE OR REPLACE FUNCTION Processos.validar_suspensao() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    processo record;
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'Suspensão não pode ser excluída.'; END IF;
    SELECT * INTO processo FROM Processos.PROCESSOS WHERE ID_PROCESSO = NEW.ID_PROCESSO;
    IF TG_OP = 'INSERT' THEN
        IF NEW.TP_DESFECHO IS NOT NULL THEN RAISE EXCEPTION 'A suspensão nasce aberta; o desfecho é do gestor.'; END IF;
        IF processo.TP_SITUACAO <> 'E' THEN RAISE EXCEPTION 'Só um processo em execução pode ser suspenso.'; END IF;
        IF NOT EXISTS (SELECT 1 FROM Processos.PROCESSO_ETAPAS e
                        WHERE e.ID_PROCESSO_ETAPA = NEW.ID_PROCESSO_ETAPA AND e.ID_PROCESSO = NEW.ID_PROCESSO
                          AND e.DT_FINALIZACAO IS NULL AND e.ID_USUARIO_RESPONSAVEL = NEW.ID_USUARIO_SUSPENDEU) THEN
            RAISE EXCEPTION 'Só quem executa uma etapa aberta do processo (assumiu e não concluiu) pode suspendê-lo.';
        END IF;
        NEW.DT_SUSPENSAO := date_trunc('milliseconds', CURRENT_TIMESTAMP); -- precisão do Java (31/12)
        RETURN NEW;
    END IF;
    -- UPDATE: só o fechamento, uma vez.
    IF OLD.TP_DESFECHO IS NOT NULL THEN RAISE EXCEPTION 'Suspensão encerrada é imutável.'; END IF;
    IF (NEW.ID_SUSPENSAO, NEW.ID_PROCESSO, NEW.ID_PROCESSO_ETAPA, NEW.ID_USUARIO_SUSPENDEU, NEW.DS_MOTIVO, NEW.DT_SUSPENSAO)
       IS DISTINCT FROM (OLD.ID_SUSPENSAO, OLD.ID_PROCESSO, OLD.ID_PROCESSO_ETAPA, OLD.ID_USUARIO_SUSPENDEU, OLD.DS_MOTIVO, OLD.DT_SUSPENSAO) THEN
        RAISE EXCEPTION 'Na suspensão só o desfecho pode ser gravado.';
    END IF;
    IF NEW.TP_DESFECHO IS NULL THEN RETURN NEW; END IF;
    IF NEW.ID_USUARIO_GESTOR IS DISTINCT FROM processo.ID_USUARIO_GESTOR THEN
        RAISE EXCEPTION 'O desfecho da suspensão é do gestor do processo.';
    END IF;
    IF NEW.TP_DESFECHO = 'V' AND NOT EXISTS (
           SELECT 1 FROM Processos.PROCESSO_ETAPAS e
            WHERE e.ID_PROCESSO = NEW.ID_PROCESSO AND e.ID_PROTOCOLO_ETAPA = NEW.ID_PROTOCOLO_ETAPA_RETORNO AND e.DT_FINALIZACAO IS NOT NULL) THEN
        RAISE EXCEPTION 'O processo só pode retornar a uma etapa que ele já percorreu.';
    END IF;
    NEW.DT_DESFECHO := date_trunc('milliseconds', CURRENT_TIMESTAMP); -- precisão do Java (31/12)
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_validar_suspensao ON Processos.PROCESSO_SUSPENSOES;
CREATE TRIGGER trg_validar_suspensao BEFORE INSERT OR UPDATE OR DELETE ON Processos.PROCESSO_SUSPENSOES
FOR EACH ROW EXECUTE FUNCTION Processos.validar_suspensao();

-- Situação do processo acompanha a suspensão (depois de gravada, para a regra abaixo enxergar a linha).
CREATE OR REPLACE FUNCTION Processos.aplicar_suspensao() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        UPDATE Processos.PROCESSOS SET TP_SITUACAO = 'S' WHERE ID_PROCESSO = NEW.ID_PROCESSO;
    ELSIF OLD.TP_DESFECHO IS NULL AND NEW.TP_DESFECHO IN ('R', 'V') THEN
        UPDATE Processos.PROCESSOS SET TP_SITUACAO = 'E' WHERE ID_PROCESSO = NEW.ID_PROCESSO;
    ELSIF OLD.TP_DESFECHO IS NULL AND NEW.TP_DESFECHO = 'C' THEN
        UPDATE Processos.PROCESSOS SET TP_SITUACAO = 'C', TP_RESULTADO = 'C', DS_RESULTADO = NEW.DS_MOTIVO_DESFECHO,
               DT_ENCERRAMENTO = NEW.DT_DESFECHO
         WHERE ID_PROCESSO = NEW.ID_PROCESSO;
    END IF;
    RETURN NULL;
END;
$$;
DROP TRIGGER IF EXISTS trg_aplicar_suspensao ON Processos.PROCESSO_SUSPENSOES;
CREATE TRIGGER trg_aplicar_suspensao AFTER INSERT OR UPDATE ON Processos.PROCESSO_SUSPENSOES
FOR EACH ROW EXECUTE FUNCTION Processos.aplicar_suspensao();

-- O processo só entra em S com suspensão aberta e só sai de S quando ela é fechada.
CREATE OR REPLACE FUNCTION Processos.validar_situacao_suspensao() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    aberta boolean;
BEGIN
    IF (NEW.TP_SITUACAO = 'S') IS NOT DISTINCT FROM (OLD.TP_SITUACAO = 'S') THEN RETURN NEW; END IF;
    aberta := EXISTS (SELECT 1 FROM Processos.PROCESSO_SUSPENSOES WHERE ID_PROCESSO = NEW.ID_PROCESSO AND TP_DESFECHO IS NULL);
    IF NEW.TP_SITUACAO = 'S' AND NOT aberta THEN
        RAISE EXCEPTION 'Para suspender o processo, registre a suspensão (com motivo).';
    END IF;
    IF OLD.TP_SITUACAO = 'S' AND aberta THEN
        RAISE EXCEPTION 'Processo suspenso: o gestor precisa retomar, retornar ou cancelar pela suspensão.';
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_validar_situacao_suspensao ON Processos.PROCESSOS;
CREATE TRIGGER trg_validar_situacao_suspensao BEFORE UPDATE OF TP_SITUACAO ON Processos.PROCESSOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_situacao_suspensao();

COMMIT;
