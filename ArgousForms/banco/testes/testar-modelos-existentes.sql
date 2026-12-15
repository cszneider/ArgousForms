-- Testes dos lados da etapa (M-01) e dos modelos existentes: PDF com campos e Word (M-17). 12/12/2026.
-- Executar como script; termina em ROLLBACK. Requer um usuário e uma pasta raiz. Cada linha começa com "ok" ou "FALHA".
BEGIN;
CREATE FUNCTION pg_temp.tenta(nome text, esperado text, comando text) RETURNS text LANGUAGE plpgsql AS $f$
DECLARE r text;
BEGIN
  BEGIN EXECUTE comando; RAISE EXCEPTION 'desfazer';
  EXCEPTION WHEN others THEN r := CASE WHEN SQLERRM = 'desfazer' THEN 'ACEITOU' ELSE 'RECUSOU: ' || SQLERRM END; END;
  RETURN CASE WHEN left(r, length(esperado)) = esperado THEN 'ok    ' ELSE 'FALHA ' END || nome || ' -> ' || r;
END $f$;

CREATE TEMP TABLE t AS SELECT
  (SELECT ID_USUARIO_SISTEMA FROM Cadastro.USUARIOS_SISTEMA WHERE DT_EXCLUSAO IS NULL ORDER BY DT_INCLUSAO LIMIT 1) u,
  (SELECT ID_PASTA FROM Docs.PASTAS WHERE ID_PASTA_PAI IS NULL AND DT_LIXEIRA IS NULL AND DT_EXCLUSAO IS NULL LIMIT 1) raiz,
  gen_random_uuid() prot, gen_random_uuid() ver, gen_random_uuid() etapa, gen_random_uuid() juncao,
  gen_random_uuid() var, gen_random_uuid() doc_pdf, gen_random_uuid() dv_pdf, gen_random_uuid() doc_w, gen_random_uuid() dv_w,
  gen_random_uuid() pasta, gen_random_uuid() arq_pdf, gen_random_uuid() av_pdf, gen_random_uuid() arq_w, gen_random_uuid() av_w;

INSERT INTO Processos.PROTOCOLOS (ID_PROTOCOLO, ID_USUARIO_CRIADOR, DS_TITULO, DT_INCLUSAO, SN_ATIVO, CD_PREFIXO, ID_PASTA)
SELECT prot, u, 'Teste modelos', now(), true, 'M' || upper(substr(md5(prot::text), 1, 5)), raiz FROM t;
INSERT INTO Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO, ID_PROTOCOLO, NR_VERSAO, TP_SITUACAO, ID_USUARIO_ABRIU, ID_USUARIO_RESPONSAVEL, DT_INCLUSAO, DT_ALTERACAO, SN_PERMITE_CONVIDADOS, DS_TITULO, SN_GESTOR_FINALIZA)
SELECT ver, prot, -1, 'R', u, u, now(), now(), false, 'Teste modelos', false FROM t;
INSERT INTO Processos.FORMULARIOS (ID_FORMULARIO, ID_PROTOCOLO_VERSAO, DS_TITULO, DT_INCLUSAO) SELECT etapa, ver, 'Formulário', now() FROM t;
INSERT INTO Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA, ID_PROTOCOLO_VERSAO, TP_BLOCO, ID_FORMULARIO, DS_TITULO, NR_POSICAO_X, NR_POSICAO_Y)
SELECT etapa, ver, 'E', etapa, 'Etapa', 0, 0 FROM t UNION ALL SELECT juncao, ver, 'J', NULL, 'Junção', 0, 0 FROM t;
INSERT INTO Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL, ID_PROTOCOLO, CD_VARIAVEL, TP_DADO, DT_INCLUSAO) SELECT var, prot, 'nome_paciente', 'S', now() FROM t;
INSERT INTO Processos.PROTOCOLO_DOCUMENTOS (ID_PROTOCOLO_DOCUMENTO, ID_PROTOCOLO, CD_DOCUMENTO, DS_TITULO, DT_INCLUSAO)
SELECT doc_pdf, prot, 'PDF_T', 'PDF', now() FROM t UNION ALL SELECT doc_w, prot, 'WORD_T', 'Word', now() FROM t;
INSERT INTO Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_PROTOCOLO_DOCUMENTO, NR_VERSAO, TP_MODELO, DT_INCLUSAO)
SELECT dv_pdf, doc_pdf, 1, 'P', now() FROM t UNION ALL SELECT dv_w, doc_w, 1, 'W', now() FROM t;
INSERT INTO Docs.PASTAS (ID_PASTA, ID_PASTA_PAI, DS_NOME, ID_USUARIO_CRIOU, DT_INCLUSAO, DT_ALTERACAO)
SELECT pasta, raiz, 'MODELOS-' || left(pasta::text, 8), u, now(), now() FROM t;
INSERT INTO Docs.ARQUIVOS (ID_ARQUIVO, ID_PASTA, DS_NOME_ARQUIVO, DS_TITULO, TP_CLASSIFICACAO, DT_INCLUSAO, CD_CONTENT_TYPE)
SELECT arq_pdf, pasta, 'modelo.pdf', 'PDF', 'L', now(), 'application/pdf' FROM t
UNION ALL SELECT arq_w, pasta, 'modelo.docx', 'Word', 'L', now(), 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' FROM t;
INSERT INTO Docs.ARQUIVO_VERSOES (ID_ARQUIVO_VERSAO, ID_ARQUIVO, ID_USUARIO_INCLUIU, NR_VERSAO, NR_TAMANHO_BYTES, CD_HASH_SHA256, TP_ORIGEM, DT_INCLUSAO)
SELECT av_pdf, arq_pdf, u, 1, 0, repeat('0', 64), 'U', now() FROM t UNION ALL SELECT av_w, arq_w, u, 1, 0, repeat('0', 64), 'U', now() FROM t;
INSERT INTO Processos.PROTOCOLO_DOCUMENTO_PDF (ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_ARQUIVO_MODELO_PDF, DT_INCLUSAO) SELECT dv_pdf, av_pdf, now() FROM t;

-- Um dado da instituição e um campo de outro Protocolo, para os casos de recusa.
INSERT INTO Cadastro.VARIAVEIS_INSTITUICAO (CD_NOME_TECNICO, TP_ATRIBUTO, VL_ATRIBUTO, DT_INCLUSAO, DT_ALTERACAO) VALUES ('teste_m17', 'V', 'x', now(), now());
CREATE TEMP TABLE o AS SELECT gen_random_uuid() prot, gen_random_uuid() var;
INSERT INTO Processos.PROTOCOLOS (ID_PROTOCOLO, ID_USUARIO_CRIADOR, DS_TITULO, DT_INCLUSAO, SN_ATIVO) SELECT o.prot, t.u, 'Outro', now(), true FROM o, t;
INSERT INTO Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL, ID_PROTOCOLO, CD_VARIAVEL, TP_DADO, DT_INCLUSAO) SELECT var, prot, 'outro_campo', 'S', now() FROM o;

CREATE FUNCTION pg_temp.pdf(origem text, nome text) RETURNS text LANGUAGE sql AS $f$
  SELECT format('INSERT INTO Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS (ID_PDF_CAMPO, ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_VARIAVEL, ID_ATRIBUTO, NR_PAGINA, VL_POS_X, VL_POS_Y, VL_LARGURA, VL_ALTURA, JS_APRESENTACAO, DS_CAMPO_PDF) SELECT gen_random_uuid(), dv_pdf, %s, 1, 10, 10, 100, 12, ''{}''::jsonb, %s FROM t', origem, nome);
$f$;
CREATE FUNCTION pg_temp.marca(marca text, tipo text, origem text) RETURNS text LANGUAGE sql AS $f$
  SELECT format('INSERT INTO Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS (ID_DOCX_CAMPO, ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_MARCA, TP_MARCA, ID_VARIAVEL, ID_ATRIBUTO) SELECT gen_random_uuid(), dv_w, %L, %L, %s FROM t', marca, tipo, origem);
$f$;

SELECT r FROM (VALUES
 (1,  pg_temp.tenta('etapa: lados padrão (nulos)', 'ACEITOU', 'UPDATE Processos.PROTOCOLOS_ETAPAS SET TP_LADO_ENTRADA = NULL WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t)')),
 (2,  pg_temp.tenta('etapa: entrada E, saída D', 'ACEITOU', 'UPDATE Processos.PROTOCOLOS_ETAPAS SET TP_LADO_ENTRADA = ''E'', TP_LADO_SAIDA = ''D'' WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t)')),
 (3,  pg_temp.tenta('etapa: entrada e saída no mesmo lado', 'RECUSOU', 'UPDATE Processos.PROTOCOLOS_ETAPAS SET TP_LADO_ENTRADA = ''B'', TP_LADO_SAIDA = ''B'' WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t)')),
 (4,  pg_temp.tenta('etapa: só um lado', 'RECUSOU', 'UPDATE Processos.PROTOCOLOS_ETAPAS SET TP_LADO_ENTRADA = ''E'' WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t)')),
 (5,  pg_temp.tenta('concentrador com lados', 'RECUSOU', 'UPDATE Processos.PROTOCOLOS_ETAPAS SET TP_LADO_ENTRADA = ''C'', TP_LADO_SAIDA = ''B'' WHERE ID_PROTOCOLO_ETAPA = (SELECT juncao FROM t)')),
 (6,  pg_temp.tenta('tipo de modelo inválido', 'RECUSOU', 'UPDATE Processos.PROTOCOLO_DOCUMENTO_VERSOES SET TP_MODELO = ''X'' WHERE ID_PROTOCOLO_DOCUMENTO_VERSAO = (SELECT dv_w FROM t)')),
 (7,  pg_temp.tenta('PDF: espaço ligado a campo, com nome do campo do PDF', 'ACEITOU', pg_temp.pdf('var, NULL', '''paciente'''))),
 (8,  pg_temp.tenta('PDF: espaço ainda sem campo (rascunho)', 'ACEITOU', pg_temp.pdf('NULL, NULL', '''paciente'''))),
 (9,  pg_temp.tenta('PDF: campo e atributo juntos', 'RECUSOU', pg_temp.pdf('var, (SELECT ID_ATRIBUTO FROM Cadastro.VARIAVEIS_INSTITUICAO WHERE CD_NOME_TECNICO = ''teste_m17'')', 'NULL'))),
 (10, pg_temp.tenta('PDF: nome do campo em branco', 'RECUSOU', pg_temp.pdf('var, NULL', ''' '''))),
 (11, pg_temp.tenta('Word: modelo .docx na subpasta do Protocolo', 'ACEITOU', 'INSERT INTO Processos.PROTOCOLO_DOCUMENTO_DOCX (ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_ARQUIVO_MODELO_DOCX, DT_INCLUSAO) SELECT dv_w, av_w, now() FROM t')),
 (12, pg_temp.tenta('Word: arquivo PDF como modelo Word', 'RECUSOU: Modelo Word', 'INSERT INTO Processos.PROTOCOLO_DOCUMENTO_DOCX (ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_ARQUIVO_MODELO_DOCX, DT_INCLUSAO) SELECT dv_w, av_pdf, now() FROM t'))
) AS x(n, r) ORDER BY n;

INSERT INTO Processos.PROTOCOLO_DOCUMENTO_DOCX (ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_ARQUIVO_MODELO_DOCX, DT_INCLUSAO) SELECT dv_w, av_w, now() FROM t;
INSERT INTO Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS (ID_DOCX_CAMPO, ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_MARCA, TP_MARCA, ID_VARIAVEL) SELECT gen_random_uuid(), dv_w, 'NomePaciente', 'M', var FROM t;

SELECT r FROM (VALUES
 (13, pg_temp.tenta('Word: marca de mala direta ligada', 'ACEITOU', pg_temp.marca('Data', 'M', 'var, NULL'))),
 (14, pg_temp.tenta('Word: marca ainda sem campo (rascunho)', 'ACEITOU', pg_temp.marca('{{cidade}}', 'T', 'NULL, NULL'))),
 (15, pg_temp.tenta('Word: marca repetida', 'RECUSOU', pg_temp.marca('NomePaciente', 'C', 'var, NULL'))),
 (16, pg_temp.tenta('Word: tipo de marca inválido', 'RECUSOU', pg_temp.marca('Outra', 'X', 'var, NULL'))),
 (17, pg_temp.tenta('Word: campo e atributo juntos', 'RECUSOU', pg_temp.marca('Outra', 'C', 'var, (SELECT ID_ATRIBUTO FROM Cadastro.VARIAVEIS_INSTITUICAO WHERE CD_NOME_TECNICO = ''teste_m17'')'))),
 (18, pg_temp.tenta('Word: campo de outro Protocolo', 'RECUSOU: Marca do Word', pg_temp.marca('Outra', 'C', '(SELECT var FROM o), NULL')))
) AS x(n, r) ORDER BY n;

-- Publicação: recusa marca do Word sem campo; aceita quando todas estão ligadas (fluxo mínimo válido montado abaixo).
UPDATE Processos.PROTOCOLOS_ETAPAS SET NR_POSICAO_FIM_X = 300, NR_POSICAO_FIM_Y = 0, TP_RESULTADO_PADRAO = 'P' WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t);
DELETE FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_ETAPA = (SELECT juncao FROM t);
INSERT INTO Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA, ID_USUARIO_SISTEMA) SELECT gen_random_uuid(), etapa, u FROM t;
INSERT INTO Processos.PROTOCOLO_GESTORES_ELEGIVEIS (ID_GESTOR_ELEGIVEL, ID_PROTOCOLO_VERSAO, ID_USUARIO_SISTEMA) SELECT gen_random_uuid(), ver, u FROM t;
UPDATE Processos.PROTOCOLO_VERSOES SET ID_ETAPA_INICIAL = (SELECT etapa FROM t) WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t);
INSERT INTO Processos.PROTOCOLO_VERSAO_DOCUMENTOS (ID_PROTOCOLO_VERSAO, ID_PROTOCOLO_DOCUMENTO, ID_PROTOCOLO_DOCUMENTO_VERSAO) SELECT ver, doc_w, dv_w FROM t;
INSERT INTO Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS (ID_DOCX_CAMPO, ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_MARCA, TP_MARCA) SELECT gen_random_uuid(), dv_w, '{{cidade}}', 'T' FROM t;
CREATE FUNCTION pg_temp.publicar() RETURNS text LANGUAGE sql AS $f$
  SELECT 'UPDATE Processos.PROTOCOLO_VERSOES SET NR_VERSAO = 1, TP_SITUACAO = ''P'', ID_USUARIO_PUBLICOU = ID_USUARIO_ABRIU, DT_PUBLICACAO = now() WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t)';
$f$;
SELECT r FROM (VALUES
 (19, pg_temp.tenta('publicar com marca do Word sem campo', 'RECUSOU: Há espaço de documento', pg_temp.publicar()))
) AS x(n, r);
UPDATE Processos.PROTOCOLO_DOCUMENTO_DOCX_CAMPOS SET ID_VARIAVEL = (SELECT var FROM t) WHERE DS_MARCA = '{{cidade}}';
SELECT r FROM (VALUES
 (20, pg_temp.tenta('publicar com todas as marcas ligadas', 'ACEITOU', pg_temp.publicar())),
 (21, pg_temp.tenta('Word referenciado para a lixeira', 'RECUSOU: Alteração deixaria indisponível um modelo Word', 'UPDATE Docs.ARQUIVOS SET DT_LIXEIRA = now() WHERE ID_ARQUIVO = (SELECT arq_w FROM t)')),
 (22, pg_temp.tenta('Word referenciado excluído', 'RECUSOU: Arquivo Word ainda referenciado', 'DELETE FROM Docs.ARQUIVOS WHERE ID_ARQUIVO = (SELECT arq_w FROM t)')),
 (23, pg_temp.tenta('pasta do Word para a lixeira', 'RECUSOU: Pasta de modelo Word referenciado', 'UPDATE Docs.PASTAS SET DT_LIXEIRA = now() WHERE ID_PASTA = (SELECT pasta FROM t)'))
) AS x(n, r) ORDER BY n;
ROLLBACK;
