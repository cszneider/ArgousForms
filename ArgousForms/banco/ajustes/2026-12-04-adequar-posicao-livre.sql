-- Ajuste da base atual: posição livre e tamanho dos blocos do fluxo (M-01 a3, revisto em 04/12/2026).
-- Roda em qualquer cliente (psql, DBeaver): não usa comandos do psql. Executar como script, com o proprietário dos esquemas.
-- Idempotente: pode ser reexecutado. Não altera dados: as colunas nascem vazias (o editor sugere posições e tamanhos padrão).
BEGIN;

ALTER TABLE Processos.PROTOCOLO_VERSOES ADD COLUMN IF NOT EXISTS VL_TAMANHO_DECISAO Smallint NULL;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD COLUMN IF NOT EXISTS VL_LARGURA Smallint NULL;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD COLUMN IF NOT EXISTS VL_ALTURA Smallint NULL;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD COLUMN IF NOT EXISTS NR_POSICAO_FIM_X Integer NULL;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD COLUMN IF NOT EXISTS NR_POSICAO_FIM_Y Integer NULL;
ALTER TABLE Processos.ENCAMINHAMENTOS ADD COLUMN IF NOT EXISTS NR_POSICAO_X Integer NULL;
ALTER TABLE Processos.ENCAMINHAMENTOS ADD COLUMN IF NOT EXISTS NR_POSICAO_Y Integer NULL;

ALTER TABLE Processos.PROTOCOLO_VERSOES DROP CONSTRAINT IF EXISTS ck_versao_tamanho_decisao;
ALTER TABLE Processos.PROTOCOLO_VERSOES ADD CONSTRAINT ck_versao_tamanho_decisao CHECK (VL_TAMANHO_DECISAO IS NULL OR VL_TAMANHO_DECISAO >= 48);
ALTER TABLE Processos.PROTOCOLOS_ETAPAS DROP CONSTRAINT IF EXISTS ck_etapa_largura;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD CONSTRAINT ck_etapa_largura CHECK (VL_LARGURA IS NULL OR VL_LARGURA >= 120);
ALTER TABLE Processos.PROTOCOLOS_ETAPAS DROP CONSTRAINT IF EXISTS ck_etapa_altura;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD CONSTRAINT ck_etapa_altura CHECK (VL_ALTURA IS NULL OR VL_ALTURA >= 48);
ALTER TABLE Processos.PROTOCOLOS_ETAPAS DROP CONSTRAINT IF EXISTS ck_etapa_tamanho;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD CONSTRAINT ck_etapa_tamanho CHECK ((VL_LARGURA IS NULL) = (VL_ALTURA IS NULL));
ALTER TABLE Processos.PROTOCOLOS_ETAPAS DROP CONSTRAINT IF EXISTS ck_etapa_posicao_fim;
ALTER TABLE Processos.PROTOCOLOS_ETAPAS ADD CONSTRAINT ck_etapa_posicao_fim CHECK ((NR_POSICAO_FIM_X IS NULL) = (NR_POSICAO_FIM_Y IS NULL));
ALTER TABLE Processos.ENCAMINHAMENTOS DROP CONSTRAINT IF EXISTS ck_encaminhamento_posicao;
ALTER TABLE Processos.ENCAMINHAMENTOS ADD CONSTRAINT ck_encaminhamento_posicao CHECK ((NR_POSICAO_X IS NULL) = (NR_POSICAO_Y IS NULL) AND (TP_ENCAMINHAMENTO = 'T' OR NR_POSICAO_X IS NULL));

COMMENT ON COLUMN Processos.PROTOCOLO_VERSOES.VL_TAMANHO_DECISAO IS 'M-01 (a3): tamanho, em px, de todos os losangos de decisão deste fluxo (mínimo 48). Nulo: padrão do editor (72).';
COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.VL_LARGURA IS 'M-01 (a3): largura do bloco no fluxo, em px (mínimo 120). Nulo: tamanho padrão do editor. O concentrador tem tamanho fixo.';
COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.VL_ALTURA IS 'M-01 (a3): altura do bloco no fluxo, em px (mínimo 48). Preenchida junto com VL_LARGURA.';
COMMENT ON COLUMN Processos.PROTOCOLOS_ETAPAS.NR_POSICAO_FIM_X IS 'M-01 (a3): posição do ícone de Fim desta etapa final no fluxo. Nulo: o editor sugere uma posição uma vez e grava. Mover a etapa não move o Fim.';
COMMENT ON COLUMN Processos.ENCAMINHAMENTOS.NR_POSICAO_X IS 'M-01 (a3): posição do losango deste teste (T) no fluxo. Nulo: o editor sugere uma posição uma vez e grava. Só em T.';

COMMIT;
