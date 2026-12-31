-- Ajuste 29/12/2026 — M-19: direcionamento da etapa, operadores de comparação, devolver, liberar e suspender.
-- PROPOSTO: conferir no CASE antes de aplicar. Roda em qualquer cliente (psql, DBeaver), como proprietário dos schemas.
-- Pode rodar mais de uma vez. Nada é apagado; os dados existentes continuam válidos.
--   a) Condição (formulário e direcionamento): operadores = != > >= < <= por tipo de campo
--   b) PROTOCOLO_ETAPA_DESTINATARIOS.JS_CONDICAO: a regra de quem executa vale só quando a condição é verdadeira
--   c) Publicação: o campo de uma condição de direcionamento precisa ser preenchido, obrigatoriamente,
--      numa etapa que vem antes em todos os caminhos
--   d) PROCESSOS.TP_SITUACAO 'S' (suspenso) e PROCESSO_SUSPENSOES
--   e) PROCESSO_ETAPA_RESPONSAVEIS.TP_FIM 'V' (devolveu à etapa anterior, com motivo); 'D' passa a se chamar "liberou para a fila"
--   f) PROCESSO_ETAPA_ENCAMINHAMENTOS.TP_MOVIMENTO: E entrada pelo fluxo, V devolução, R retorno pelo gestor
BEGIN;

-- a) Avaliador único da condição -------------------------------------------------------------------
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

COMMENT ON COLUMN Processos.FORMULARIO_VARIAVEIS.JS_CONDICAO IS 'M-18/M-19: condição para mostrar o campo. {"modo":"T|Q","regras":[{"idVariavel":"<uuid>","operador":"E|N|C|>|>=|<|<=","valor":"...","moeda":"BRL só em Valor monetário"}]}. T todas, Q qualquer. E =, N !=, C contém (só Múltipla escolha); > >= < <= em número, valor monetário, data, hora e data e hora. Valores: S/N, código da opção, número com ponto, AAAA-MM-DD, HH:MM, AAAA-MM-DDTHH:MM. Nulo: sempre aparece. Validada por Processos.erro_condicao.';

-- b) Direcionamento da etapa -----------------------------------------------------------------------
ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS ADD COLUMN IF NOT EXISTS JS_CONDICAO JSONB NULL;
ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS DROP CONSTRAINT IF EXISTS ck_destinatario_condicao;
ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS ADD CONSTRAINT ck_destinatario_condicao CHECK (JS_CONDICAO IS NULL OR jsonb_typeof(JS_CONDICAO) = 'object');
COMMENT ON COLUMN Processos.PROTOCOLO_ETAPA_DESTINATARIOS.JS_CONDICAO IS 'M-19: direcionamento. A regra vale só quando a condição é verdadeira, avaliada a cada chegada do processo à etapa com os valores daquele momento. Regras verdadeiras se somam; nenhuma verdadeira: a etapa vai ao gestor do processo. Mesmo formato de FORMULARIO_VARIAVEIS.JS_CONDICAO. Nulo: vale sempre.';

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

-- c) Etapas que vêm antes em todos os caminhos ----------------------------------------------------------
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

-- d) Suspensão ------------------------------------------------------------------------------------
-- Troca o CHECK sem nome da situação (o nome varia conforme o gerador) por um com nome.
DO $$
DECLARE c record;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint
              WHERE conrelid = 'processos.processos'::regclass AND contype = 'c'
                AND conname NOT LIKE 'ck\_processo\_%'
                AND pg_get_constraintdef(oid) ILIKE '%tp_situacao%' LOOP
        EXECUTE format('ALTER TABLE Processos.PROCESSOS DROP CONSTRAINT %I', c.conname);
    END LOOP;
END $$;
ALTER TABLE Processos.PROCESSOS DROP CONSTRAINT IF EXISTS ck_processo_situacao;
ALTER TABLE Processos.PROCESSOS ADD CONSTRAINT ck_processo_situacao CHECK (TP_SITUACAO IN ('E', 'A', 'S', 'F', 'C'));
ALTER TABLE Processos.PROCESSOS DROP CONSTRAINT IF EXISTS ck_processo_resultado;
ALTER TABLE Processos.PROCESSOS ADD CONSTRAINT ck_processo_resultado CHECK (
     (TP_SITUACAO IN ('E', 'S') AND TP_RESULTADO IS NULL)
  OR (TP_SITUACAO = 'A' AND (TP_RESULTADO IS NULL OR TP_RESULTADO IN ('P', 'N')))
  OR (TP_SITUACAO = 'F' AND COALESCE(TP_RESULTADO, '-') IN ('P', 'N'))
  OR (TP_SITUACAO = 'C' AND COALESCE(TP_RESULTADO, '-') = 'C'));
COMMENT ON COLUMN Processos.PROCESSOS.TP_SITUACAO IS 'E em execução; A aguardando conclusão pelo gestor; S suspenso (M-19: um executor enviou ao gestor; ver PROCESSO_SUSPENSOES); F finalizado; C cancelado.';

CREATE TABLE IF NOT EXISTS Processos.PROCESSO_SUSPENSOES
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
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_suspensao_processo') THEN
        ALTER TABLE Processos.PROCESSO_SUSPENSOES ADD CONSTRAINT fk_suspensao_processo FOREIGN KEY (ID_PROCESSO) REFERENCES Processos.PROCESSOS (ID_PROCESSO) ON UPDATE RESTRICT ON DELETE RESTRICT;
        ALTER TABLE Processos.PROCESSO_SUSPENSOES ADD CONSTRAINT fk_suspensao_etapa FOREIGN KEY (ID_PROCESSO_ETAPA) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA) ON UPDATE RESTRICT ON DELETE RESTRICT;
        ALTER TABLE Processos.PROCESSO_SUSPENSOES ADD CONSTRAINT fk_suspensao_usuario FOREIGN KEY (ID_USUARIO_SUSPENDEU) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) ON UPDATE RESTRICT ON DELETE RESTRICT;
        ALTER TABLE Processos.PROCESSO_SUSPENSOES ADD CONSTRAINT fk_suspensao_gestor FOREIGN KEY (ID_USUARIO_GESTOR) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) ON UPDATE RESTRICT ON DELETE RESTRICT;
        ALTER TABLE Processos.PROCESSO_SUSPENSOES ADD CONSTRAINT fk_suspensao_etapa_retorno FOREIGN KEY (ID_PROTOCOLO_ETAPA_RETORNO) REFERENCES Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA) ON UPDATE RESTRICT ON DELETE RESTRICT;
    END IF;
END $$;
CREATE UNIQUE INDEX IF NOT EXISTS SuspensaoAbertaPorProcesso ON Processos.PROCESSO_SUSPENSOES (ID_PROCESSO) WHERE TP_DESFECHO IS NULL;
COMMENT ON TABLE Processos.PROCESSO_SUSPENSOES IS 'M-19: suspensão do processo por quem executa uma etapa (assumiu e não concluiu), com motivo, enviando-o ao gestor. Uma aberta por processo. Desfecho pelo gestor do processo, com motivo: R retomou onde estava; V retornou à etapa ID_PROTOCOLO_ETAPA_RETORNO (já percorrida); C cancelou. O banco põe o processo em S ao abrir e o tira ao fechar (E em R e V; C cancelado). Sem exclusão; fechada é imutável. Prazos parados durante a suspensão: a aplicação estende os prazos ao retomar.';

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
        NEW.DT_SUSPENSAO := CURRENT_TIMESTAMP;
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
    NEW.DT_DESFECHO := CURRENT_TIMESTAMP;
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

-- e) Devolver à etapa anterior (e liberar para a fila) ---------------------------------------------------
ALTER TABLE Processos.PROCESSO_ETAPA_RESPONSAVEIS DROP CONSTRAINT IF EXISTS ck_responsavel_fim;
ALTER TABLE Processos.PROCESSO_ETAPA_RESPONSAVEIS ADD CONSTRAINT ck_responsavel_fim CHECK (TP_FIM IN ('C', 'D', 'V', 'A', 'T'));
ALTER TABLE Processos.PROCESSO_ETAPA_RESPONSAVEIS DROP CONSTRAINT IF EXISTS ck_responsavel_devolucao;
ALTER TABLE Processos.PROCESSO_ETAPA_RESPONSAVEIS ADD CONSTRAINT ck_responsavel_devolucao CHECK (TP_FIM IS DISTINCT FROM 'V' OR BTRIM(COALESCE(DS_OBSERVACOES, '')) <> '');
COMMENT ON COLUMN Processos.PROCESSO_ETAPA_RESPONSAVEIS.TP_FIM IS 'M-05/M-19: C concluiu; D liberou para a fila (o que preencheu fica salvo); V devolveu à etapa anterior do caminho percorrido (motivo em DS_OBSERVACOES; na primeira etapa a devolução cancela o processo); A outra pessoa assumiu (substituto ou gestor); T o gestor do processo transferiu.';
COMMENT ON COLUMN Processos.PROCESSO_ETAPA_ACOES_GESTOR.TP_ACAO IS 'D liberou para a fila; P transferiu para pessoa (ID_USUARIO_DESTINO); G transferiu para grupo (ID_GRUPO); A assumiu ele mesmo.';

-- f) Tipo de movimento da passagem ------------------------------------------------------------------
ALTER TABLE Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS DROP CONSTRAINT IF EXISTS ck_movimento_tipo;
ALTER TABLE Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS ADD CONSTRAINT ck_movimento_tipo CHECK (TP_MOVIMENTO IN ('E', 'V', 'R'));
COMMENT ON COLUMN Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS.TP_MOVIMENTO IS 'M-19: E entrada pelo fluxo; V devolução (volta à etapa anterior do caminho percorrido); R retorno pelo gestor ao fechar uma suspensão. Em toda chegada (E, V ou R) o direcionamento é avaliado de novo e as regras que valeram ficam em PROCESSO_ETAPA_DESTINATARIOS.';

COMMIT;
