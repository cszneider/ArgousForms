-- Ajuste da base atual: cache das consultas ao ERP no PostgreSQL (antes no MongoDB). 14/12/2026.
-- Roda em qualquer cliente (psql, DBeaver). Idempotente. Não migra o cache do Mongo: o cache se refaz nas próximas consultas.
BEGIN;

CREATE TABLE IF NOT EXISTS Cadastro.INTEGRACAO_CACHE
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
CREATE INDEX IF NOT EXISTS integracao_cache_por_consulta ON Cadastro.INTEGRACAO_CACHE (CD_CONSULTA, DS_CHAVE);
CREATE INDEX IF NOT EXISTS integracao_cache_validade ON Cadastro.INTEGRACAO_CACHE (DT_VALIDADE);
DO $$ BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'cadastro.integracao_cache'::regclass AND contype = 'f') THEN
    ALTER TABLE Cadastro.INTEGRACAO_CACHE ADD FOREIGN KEY (ID_PROTOCOLO) REFERENCES Processos.PROTOCOLOS (ID_PROTOCOLO) ON UPDATE RESTRICT ON DELETE RESTRICT;
  END IF;
END $$;
COMMENT ON TABLE Cadastro.INTEGRACAO_CACHE IS 'Cache das consultas ao ERP (GET_DATA): código da consulta + uma chave -> JSON. A validade vem do ERP na resposta; sem validade, a resposta não é guardada. ID_CACHE é o mesmo código de INTEGRACAO_CONSULTAS.ID_CACHE. ID_PROTOCOLO nulo: consulta fora de protocolo (tela de teste).';

COMMIT;
