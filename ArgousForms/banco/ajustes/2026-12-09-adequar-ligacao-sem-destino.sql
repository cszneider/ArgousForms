-- Ajuste da base atual: ligação sem destino no rascunho (M-01, 09/12/2026; T16).
-- Roda em qualquer cliente (psql, DBeaver). Idempotente. Não altera dados.
-- ENCAMINHAMENTOS.ID_PROXIMA_ETAPA passa a ser opcional: o losango pode ficar sem saídas no rascunho.
-- A publicação recusa ligação sem destino.
BEGIN;

ALTER TABLE Processos.ENCAMINHAMENTOS ALTER COLUMN ID_PROXIMA_ETAPA DROP NOT NULL;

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

COMMIT;
