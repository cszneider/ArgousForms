-- Ajuste da base atual: proteção do modelo Word (.docx) contra lixeira, exclusão, mudança de MIME ou de pasta (M-17, 12/12/2026; T23).
-- Roda em qualquer cliente (psql, DBeaver). Idempotente. Não altera dados. Avisos "does not exist, skipping" na primeira execução são normais.
BEGIN;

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
DROP TRIGGER IF EXISTS trg_proteger_arquivo_docx ON Docs.ARQUIVOS;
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
DROP TRIGGER IF EXISTS trg_proteger_pasta_docx ON Docs.PASTAS;
CREATE TRIGGER trg_proteger_pasta_docx BEFORE UPDATE OF ID_PASTA_PAI, DT_LIXEIRA, DT_EXCLUSAO OR DELETE ON Docs.PASTAS
FOR EACH ROW EXECUTE FUNCTION Processos.proteger_pasta_docx_referenciado();

COMMIT;
