-- Ajuste 31/12/2026 — M-19, dúvidas D1 e D2 do Charlie no T50.
-- Só funções e um comentário; nenhuma tabela ou coluna nova. Pode rodar mais de uma vez.
--
-- D1: Processos.definir_limite_substituto() (tabela Processos.PROCESSO_ETAPAS, coluna DT_LIMITE_SUBSTITUTO)
--     passa a aceitar a prorrogação: no UPDATE, se DT_LIMITE e DT_LIMITE_SUBSTITUTO andam exatamente o mesmo
--     intervalo (comparado em milissegundos), o valor informado é mantido. Fora disso, calcula como antes.
-- D2: Processos.validar_suspensao() (tabela Processos.PROCESSO_SUSPENSOES, colunas DT_SUSPENSAO e DT_DESFECHO)
--     grava as datas cortadas em milissegundos, a precisão do Java; regravar a linha lida não muda a data.
--
-- Testes: testes/testar-quem-executa.sql (seção 3b) e testes/testar-direcionamento-devolucao.sql (54 a 56).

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

COMMENT ON COLUMN Processos.PROCESSO_ETAPAS.DT_LIMITE_SUBSTITUTO IS 'M-05: prazo do substituto, calculado pelo banco (Processos.definir_limite_substituto): DT_LIMITE + o mesmo prazo da etapa. Nulo sem prazo ou sem regra de substituto; aí o gestor do processo é acionado em DT_LIMITE. M-19: na prorrogação (os dois prazos andam o mesmo intervalo) o valor informado é mantido.';
