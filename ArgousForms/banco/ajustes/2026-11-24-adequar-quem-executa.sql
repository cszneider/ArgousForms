-- Ajuste da base atual: M-05 "quem executa". 24/11/2026.
-- Roda em qualquer cliente (psql, DBeaver): não usa comandos do psql. Executar como script, com o proprietário dos esquemas.
-- Idempotente: pode ser reexecutado. Não apaga dados. Única alteração de dados: os códigos antigos de TP_FIM
-- gravados pela aplicação passam ao novo domínio ('9' encerrou ao concluir -> 'C'; '5' gestor redisponibilizou -> 'T').
-- A aplicação precisa gravar os códigos novos (ticket T10): aplicar este ajuste junto com a versão corrigida.
--   PROTOCOLO_ETAPA_DESTINATARIOS: TP_REFERENCIA (F/O/I/E), ID_ETAPA_REFERENCIA, TP_PAPEL (R/S). Regras existentes ficam F e R.
--   PROCESSO_ETAPAS: DT_LIMITE_SUBSTITUTO (calculado pelo banco). Nenhuma etapa tem substituto ainda: fica nulo nas existentes.
--   PROCESSO_ETAPA_RESPONSAVEIS.TP_FIM: domínio C/D/A/T (para se houver valor fora do domínio, listando-o).
--   PROCESSO_ETAPA_ACOES_GESTOR: tabela nova.
--   Funções e triggers: as mesmas de regras/validar-processos.sql (versão de 24/11/2026).
BEGIN;

-- 1. Regras de destinatário: referência e papel.
ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS
  ADD COLUMN IF NOT EXISTS TP_REFERENCIA Char(1) NOT NULL DEFAULT 'F' CONSTRAINT ck_destinatario_referencia CHECK (TP_REFERENCIA IN ('F', 'O', 'I', 'E')),
  ADD COLUMN IF NOT EXISTS ID_ETAPA_REFERENCIA UUID NULL,
  ADD COLUMN IF NOT EXISTS TP_PAPEL Char(1) NOT NULL DEFAULT 'R' CONSTRAINT ck_destinatario_papel CHECK (TP_PAPEL IN ('R', 'S'));
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'processos.protocolo_etapa_destinatarios'::regclass AND contype = 'f'
                    AND conkey = ARRAY[(SELECT attnum FROM pg_attribute WHERE attrelid = 'processos.protocolo_etapa_destinatarios'::regclass AND attname = 'id_etapa_referencia')]) THEN
    ALTER TABLE Processos.PROTOCOLO_ETAPA_DESTINATARIOS ADD CONSTRAINT fk_destinatario_etapa_referencia
      FOREIGN KEY (ID_ETAPA_REFERENCIA) REFERENCES Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA) ON UPDATE RESTRICT ON DELETE RESTRICT;
  END IF;
END $$;

-- 2. Prazo do substituto.
ALTER TABLE Processos.PROCESSO_ETAPAS
  ADD COLUMN IF NOT EXISTS DT_LIMITE_SUBSTITUTO Timestamp with time zone NULL
  CONSTRAINT ck_processo_etapa_limite_substituto CHECK (DT_LIMITE_SUBSTITUTO IS NULL OR DT_LIMITE_SUBSTITUTO > DT_LIMITE);

-- 3. Domínio de TP_FIM (converte os códigos antigos da aplicação).
DO $$
DECLARE fora text;
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_responsavel_fim') THEN
    -- A conferência do responsável vigente é diferida; roda já, para a tabela poder receber a restrição em seguida.
    SET CONSTRAINTS ALL IMMEDIATE;
    UPDATE Processos.PROCESSO_ETAPA_RESPONSAVEIS SET TP_FIM = 'C' WHERE TP_FIM = '9';
    UPDATE Processos.PROCESSO_ETAPA_RESPONSAVEIS SET TP_FIM = 'T' WHERE TP_FIM = '5';
    SELECT string_agg(DISTINCT quote_literal(TP_FIM), ', ') INTO fora FROM Processos.PROCESSO_ETAPA_RESPONSAVEIS
     WHERE TP_FIM IS NOT NULL AND TP_FIM NOT IN ('C', 'D', 'A', 'T');
    IF fora IS NOT NULL THEN
      RAISE EXCEPTION 'PROCESSO_ETAPA_RESPONSAVEIS.TP_FIM tem valores fora do domínio C/D/A/T: %. Nada foi alterado; avise o Claude.', fora;
    END IF;
    ALTER TABLE Processos.PROCESSO_ETAPA_RESPONSAVEIS ADD CONSTRAINT ck_responsavel_fim CHECK (TP_FIM IN ('C', 'D', 'A', 'T'));
  END IF;
END $$;

-- 4. Ações do gestor do processo.
CREATE TABLE IF NOT EXISTS Processos.PROCESSO_ETAPA_ACOES_GESTOR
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
	  OR (TP_ACAO IN ('D', 'A') AND ID_USUARIO_DESTINO IS NULL AND ID_GRUPO IS NULL)),
	CONSTRAINT fk_acao_gestor_etapa FOREIGN KEY (ID_PROCESSO_ETAPA) REFERENCES Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA) ON UPDATE RESTRICT ON DELETE RESTRICT,
	CONSTRAINT fk_acao_gestor_gestor FOREIGN KEY (ID_USUARIO_GESTOR) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) ON UPDATE RESTRICT ON DELETE RESTRICT,
	CONSTRAINT fk_acao_gestor_destino FOREIGN KEY (ID_USUARIO_DESTINO) REFERENCES Cadastro.USUARIOS_SISTEMA (ID_USUARIO_SISTEMA) ON UPDATE RESTRICT ON DELETE RESTRICT,
	CONSTRAINT fk_acao_gestor_grupo FOREIGN KEY (ID_GRUPO) REFERENCES Cadastro.GRUPOS (ID_GRUPO) ON UPDATE RESTRICT ON DELETE RESTRICT
);
CREATE INDEX IF NOT EXISTS AcoesGestorPorEtapa ON Processos.PROCESSO_ETAPA_ACOES_GESTOR (ID_PROCESSO_ETAPA, DT_INCLUSAO);
GRANT SELECT, INSERT, UPDATE, DELETE ON Processos.PROCESSO_ETAPA_ACOES_GESTOR TO carlos;

-- 5. Funções e triggers.
CREATE OR REPLACE FUNCTION Processos.validar_versao_protocolo() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    iniciais integer;
    finais integer;
    no_fluxo record;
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
    IF NEW.NR_VERSAO > 0 THEN
        IF NEW.ID_USUARIO_PUBLICOU IS NULL OR NEW.DT_PUBLICACAO IS NULL THEN
            RAISE EXCEPTION 'Versão publicada requer publicador e data de publicação.';
        END IF;
        IF TG_OP = 'INSERT' THEN RAISE EXCEPTION 'Crie o rascunho antes de publicar o Protocolo.'; END IF;
        IF EXISTS (SELECT 1 FROM Processos.PROTOCOLOS WHERE ID_PROTOCOLO = NEW.ID_PROTOCOLO AND CD_PREFIXO IS NULL) THEN
            RAISE EXCEPTION 'Defina o prefixo do número dos processos antes de publicar o Protocolo.';
        END IF;

        -- Início: exatamente um nó sem entrada, e ele deve ser uma etapa. Fim: etapas sem encaminhamento.
        SELECT count(*) FILTER (WHERE NOT EXISTS (
                   SELECT 1 FROM Processos.ENCAMINHAMENTOS caminho
                    WHERE caminho.ID_PROTOCOLO_VERSAO = etapa.ID_PROTOCOLO_VERSAO
                      AND caminho.ID_PROXIMA_ETAPA = etapa.ID_PROTOCOLO_ETAPA)),
               count(*) FILTER (WHERE etapa.TP_BLOCO = 'E' AND etapa.ID_ENCAMINHAMENTO IS NULL)
          INTO iniciais, finais FROM Processos.PROTOCOLOS_ETAPAS etapa
         WHERE etapa.ID_PROTOCOLO_VERSAO = NEW.ID_PROTOCOLO_VERSAO;
        IF iniciais <> 1 OR finais < 1 THEN
            RAISE EXCEPTION 'Publicação requer uma etapa após o início e pelo menos uma etapa que leve ao fim.';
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

CREATE OR REPLACE FUNCTION Processos.validar_referencia_destinatario() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    versao uuid;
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
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_destinatario_referencia ON Processos.PROTOCOLO_ETAPA_DESTINATARIOS;
CREATE TRIGGER trg_destinatario_referencia BEFORE INSERT OR UPDATE ON Processos.PROTOCOLO_ETAPA_DESTINATARIOS
FOR EACH ROW EXECUTE FUNCTION Processos.validar_referencia_destinatario();

CREATE OR REPLACE FUNCTION Processos.definir_limite_substituto() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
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

-- 6. Comentários.
COMMENT ON COLUMN Processos.PROTOCOLO_ETAPA_DESTINATARIOS.TP_REFERENCIA IS 'M-05: F fixo (pessoa, grupo e/ou tags); O grupo de origem do processo, opcionalmente filtrado por tag de usuário ou de vínculo; I quem iniciou o processo; E quem executou a etapa ID_ETAPA_REFERENCIA (última passagem concluída). Combinações validadas por Processos.validar_referencia_destinatario.';
COMMENT ON COLUMN Processos.PROTOCOLO_ETAPA_DESTINATARIOS.ID_ETAPA_REFERENCIA IS 'M-05: só para TP_REFERENCIA = E; etapa (de execução) da mesma versão do Protocolo.';
COMMENT ON COLUMN Processos.PROTOCOLO_ETAPA_DESTINATARIOS.TP_PAPEL IS 'M-05: R responsável (vê a etapa desde o início); S substituto (acionado quando DT_LIMITE vence). Cada etapa precisa de ao menos uma regra R para publicar.';
COMMENT ON COLUMN Processos.PROCESSO_ETAPAS.DT_LIMITE_SUBSTITUTO IS 'M-05: prazo do substituto, calculado pelo banco (Processos.definir_limite_substituto): DT_LIMITE + o mesmo prazo da etapa. Nulo sem prazo ou sem regra de substituto; aí o gestor do processo é acionado em DT_LIMITE.';
COMMENT ON COLUMN Processos.PROCESSO_ETAPA_RESPONSAVEIS.TP_FIM IS 'M-05: C concluiu; D devolveu à fila (o que preencheu fica salvo); A outra pessoa assumiu (substituto ou gestor); T o gestor do processo transferiu.';
COMMENT ON TABLE Processos.PROCESSO_ETAPA_ACOES_GESTOR IS 'M-05: ações do gestor do processo sobre uma etapa, com motivo. Histórico imutável. A última ação diz quem pode assumir: G pessoas vinculadas ao grupo; D regras da etapa; P e A a pessoa já é a responsável.';
COMMENT ON COLUMN Processos.PROCESSO_ETAPA_ACOES_GESTOR.TP_ACAO IS 'D devolveu à fila; P transferiu para pessoa (ID_USUARIO_DESTINO); G transferiu para grupo (ID_GRUPO); A assumiu ele mesmo.';
COMMENT ON COLUMN Processos.PROCESSO_ETAPA_ACOES_GESTOR.DT_INCLUSAO IS 'Gerado pelo banco (Processos.registrar_acao_gestor).';

COMMIT;
