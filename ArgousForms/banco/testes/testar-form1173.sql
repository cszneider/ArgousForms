-- Testes do M-18 (FORM 1173): código da etapa, condição do campo, formato de data, espaço de assinatura,
-- etapa que assina, publicação, registro da assinatura e anexos juntados ao documento. 23/12/2026.
-- Roda em qualquer cliente (psql, DBeaver), como script. Requer um usuário (com pessoa) e uma pasta raiz.
-- Termina em ROLLBACK. Cada linha do resultado começa com "ok" ou "FALHA".
BEGIN;

CREATE FUNCTION pg_temp.tenta(nome text, esperado text, comando text) RETURNS text LANGUAGE plpgsql AS $f$
DECLARE r text;
BEGIN
  BEGIN SET CONSTRAINTS ALL IMMEDIATE; EXECUTE comando; RAISE EXCEPTION 'desfazer';
  EXCEPTION WHEN others THEN r := CASE WHEN SQLERRM = 'desfazer' THEN 'ACEITOU' ELSE 'RECUSOU: ' || SQLERRM END; END;
  SET CONSTRAINTS ALL DEFERRED;
  RETURN CASE WHEN left(r, length(esperado)) = esperado THEN 'ok    ' ELSE 'FALHA ' END || nome || ' -> ' || r;
END $f$;
CREATE FUNCTION pg_temp.confere(nome text, certo boolean, obtido text) RETURNS text LANGUAGE sql AS $f$
  SELECT CASE WHEN certo THEN 'ok    ' ELSE 'FALHA ' END || nome || ' -> ' || COALESCE(obtido, '(nulo)');
$f$;

CREATE TEMP TABLE t AS SELECT
  u.ID_USUARIO_SISTEMA u, u.ID_PESSOA pessoa,
  (SELECT ID_PASTA FROM Docs.PASTAS WHERE ID_PASTA_PAI IS NULL AND DT_LIXEIRA IS NULL AND DT_EXCLUSAO IS NULL LIMIT 1) raiz,
  gen_random_uuid() prot, gen_random_uuid() ver, gen_random_uuid() form, gen_random_uuid() etapa, gen_random_uuid() etapa2,
  gen_random_uuid() v_sn, gen_random_uuid() v_lista, gen_random_uuid() v_multi, gen_random_uuid() v_texto, gen_random_uuid() v_fora,
  gen_random_uuid() doc, gen_random_uuid() dv, gen_random_uuid() a1, gen_random_uuid() a2,
  gen_random_uuid() pasta, gen_random_uuid() arq, gen_random_uuid() av,
  gen_random_uuid() prot2, gen_random_uuid() ver2, gen_random_uuid() form2, gen_random_uuid() juncao, gen_random_uuid() doc2, gen_random_uuid() dv2, gen_random_uuid() b1,
  gen_random_uuid() pessoa2, gen_random_uuid() proc, gen_random_uuid() pe1, gen_random_uuid() pe2, gen_random_uuid() msg, gen_random_uuid() anexo, gen_random_uuid() anexo2
FROM Cadastro.USUARIOS_SISTEMA u WHERE u.DT_EXCLUSAO IS NULL ORDER BY u.DT_INCLUSAO LIMIT 1;

-- Protocolo principal (rascunho): Gerente -> Direção; campos B, O, C, S; um modelo PDF com duas assinaturas.
INSERT INTO Processos.PROTOCOLOS (ID_PROTOCOLO, ID_USUARIO_CRIADOR, DS_TITULO, DT_INCLUSAO, SN_ATIVO, CD_PREFIXO, ID_PASTA)
SELECT prot, u, 'Teste FORM 1173', now(), true, 'F' || upper(substr(md5(prot::text), 1, 5)), raiz FROM t;
INSERT INTO Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO, ID_PROTOCOLO, NR_VERSAO, TP_SITUACAO, ID_USUARIO_ABRIU, ID_USUARIO_RESPONSAVEL, DT_INCLUSAO, DT_ALTERACAO, SN_PERMITE_CONVIDADOS, DS_TITULO, SN_GESTOR_FINALIZA)
SELECT ver, prot, -1, 'R', u, u, now(), now(), false, 'Teste FORM 1173', false FROM t;
INSERT INTO Processos.PROTOCOLO_GESTORES_ELEGIVEIS (ID_GESTOR_ELEGIVEL, ID_PROTOCOLO_VERSAO, ID_USUARIO_SISTEMA) SELECT gen_random_uuid(), ver, u FROM t;
INSERT INTO Processos.FORMULARIOS (ID_FORMULARIO, ID_PROTOCOLO_VERSAO, DS_TITULO, DT_INCLUSAO) SELECT form, ver, 'F', now() FROM t;
INSERT INTO Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA, ID_PROTOCOLO_VERSAO, TP_BLOCO, ID_FORMULARIO, DS_TITULO, NR_POSICAO_X, NR_POSICAO_Y, TP_RESULTADO_PADRAO)
SELECT etapa, ver, 'E', form, 'Gerente', 0, 0, NULL FROM t UNION ALL SELECT etapa2, ver, 'E', form, 'Direção', 0, 100, 'P' FROM t;
INSERT INTO Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA, ID_USUARIO_SISTEMA)
SELECT gen_random_uuid(), etapa, u FROM t UNION ALL SELECT gen_random_uuid(), etapa2, u FROM t;
INSERT INTO Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO, ID_PROTOCOLO_VERSAO, TP_ENCAMINHAMENTO, ID_PROXIMA_ETAPA) SELECT etapa, ver, 'E', etapa2 FROM t;
UPDATE Processos.PROTOCOLOS_ETAPAS SET ID_ENCAMINHAMENTO = (SELECT etapa FROM t) WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t);
UPDATE Processos.PROTOCOLOS_ETAPAS SET NR_POSICAO_FIM_X = 500, NR_POSICAO_FIM_Y = 0 WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa2 FROM t);
UPDATE Processos.PROTOCOLO_VERSOES SET ID_ETAPA_INICIAL = (SELECT etapa FROM t) WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t);

INSERT INTO Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL, ID_PROTOCOLO, CD_VARIAVEL, TP_DADO, DT_INCLUSAO)
SELECT v_sn, prot, 'tem_pendencia', 'B', now() FROM t UNION ALL SELECT v_lista, prot, 'tipo_desligamento', 'O', now() FROM t
UNION ALL SELECT v_multi, prot, 'motivos', 'C', now() FROM t UNION ALL SELECT v_texto, prot, 'outros_motivos', 'S', now() FROM t
UNION ALL SELECT v_fora, prot, 'fora_da_versao', 'O', now() FROM t;
INSERT INTO Processos.PROTOCOLO_VARIAVEL_VERSOES (ID_VARIAVEL_VERSAO, ID_VARIAVEL, NR_VERSAO, DS_NOME, JS_DEFINICAO, DT_INCLUSAO)
SELECT gen_random_uuid(), v_sn, 1, 'Pendência', '{}'::jsonb, now() FROM t
UNION ALL SELECT gen_random_uuid(), v_lista, 1, 'Tipo', '{"opcoes":[{"codigo":"a","rotulo":"A"},{"codigo":"b","rotulo":"B"}]}', now() FROM t
UNION ALL SELECT gen_random_uuid(), v_multi, 1, 'Motivos', '{"opcoes":[{"codigo":"x","rotulo":"X"},{"codigo":"outros","rotulo":"Outros"}]}', now() FROM t
UNION ALL SELECT gen_random_uuid(), v_texto, 1, 'Outros motivos', '{}', now() FROM t
UNION ALL SELECT gen_random_uuid(), v_fora, 1, 'Fora', '{"opcoes":[{"codigo":"a","rotulo":"A"}]}', now() FROM t;
INSERT INTO Processos.PROTOCOLO_VERSAO_VARIAVEIS (ID_PROTOCOLO_VERSAO, ID_VARIAVEL, NR_VERSAO)
SELECT ver, v, 1 FROM t, unnest(ARRAY[v_sn, v_lista, v_multi, v_texto]) v;
INSERT INTO Processos.FORMULARIO_VARIAVEIS (ID_FORMULARIO, ID_VARIAVEL, TP_ACESSO, NR_ORDEM, SN_OBRIGATORIA, TP_APRESENTACAO)
SELECT form, v, 'E', n, false, '1' FROM t, unnest(ARRAY[v_sn, v_lista, v_multi, v_texto]) WITH ORDINALITY x(v, n);

INSERT INTO Processos.PROTOCOLO_DOCUMENTOS (ID_PROTOCOLO_DOCUMENTO, ID_PROTOCOLO, CD_DOCUMENTO, DS_TITULO, DT_INCLUSAO) SELECT doc, prot, 'FORM1173', 'Desligamento', now() FROM t;
INSERT INTO Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_PROTOCOLO_DOCUMENTO, NR_VERSAO, TP_MODELO, DT_INCLUSAO) SELECT dv, doc, 1, 'P', now() FROM t;
INSERT INTO Docs.PASTAS (ID_PASTA, ID_PASTA_PAI, DS_NOME, ID_USUARIO_CRIOU, DT_INCLUSAO, DT_ALTERACAO) SELECT pasta, raiz, 'MODELOS-' || left(pasta::text, 8), u, now(), now() FROM t;
INSERT INTO Docs.ARQUIVOS (ID_ARQUIVO, ID_PASTA, DS_NOME_ARQUIVO, DS_TITULO, TP_CLASSIFICACAO, DT_INCLUSAO, DT_ALTERACAO, CD_CONTENT_TYPE) SELECT arq, pasta, 'form1173.pdf', 'FORM 1173', 'L', now(), now(), 'application/pdf' FROM t;
INSERT INTO Docs.ARQUIVO_VERSOES (ID_ARQUIVO_VERSAO, ID_ARQUIVO, ID_USUARIO_INCLUIU, NR_VERSAO, NR_TAMANHO_BYTES, CD_HASH_SHA256, TP_ORIGEM, DT_INCLUSAO) SELECT av, arq, u, 1, 0, repeat('0', 64), 'U', now() FROM t;
INSERT INTO Processos.PROTOCOLO_DOCUMENTO_PDF (ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_ARQUIVO_MODELO_PDF, DT_INCLUSAO) SELECT dv, av, now() FROM t;
INSERT INTO Processos.PROTOCOLO_VERSAO_DOCUMENTOS (ID_PROTOCOLO_VERSAO, ID_PROTOCOLO_DOCUMENTO, ID_PROTOCOLO_DOCUMENTO_VERSAO) SELECT ver, doc, dv FROM t;
INSERT INTO Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS (ID_ASSINATURA, ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_ROTULO, NR_ORDEM, TP_NIVEL, TP_CONFIRMACAO)
SELECT a1, dv, 'Gerente', 1, 'S', 'L' FROM t UNION ALL SELECT a2, dv, 'Direção', 2, 'T', 'D' FROM t;

-- Outro Protocolo (rascunho): duas etapas "Gerente", um concentrador e um modelo com uma assinatura.
INSERT INTO Processos.PROTOCOLOS (ID_PROTOCOLO, ID_USUARIO_CRIADOR, DS_TITULO, DT_INCLUSAO, SN_ATIVO) SELECT prot2, u, 'Outro', now(), true FROM t;
INSERT INTO Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO, ID_PROTOCOLO, NR_VERSAO, TP_SITUACAO, ID_USUARIO_ABRIU, ID_USUARIO_RESPONSAVEL, DT_INCLUSAO, DT_ALTERACAO, SN_PERMITE_CONVIDADOS, DS_TITULO, SN_GESTOR_FINALIZA)
SELECT ver2, prot2, -1, 'R', u, u, now(), now(), false, 'Outro', false FROM t;
INSERT INTO Processos.FORMULARIOS (ID_FORMULARIO, ID_PROTOCOLO_VERSAO, DS_TITULO, DT_INCLUSAO) SELECT form2, ver2, 'F', now() FROM t;
INSERT INTO Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA, ID_PROTOCOLO_VERSAO, TP_BLOCO, ID_FORMULARIO, DS_TITULO, NR_POSICAO_X, NR_POSICAO_Y)
SELECT gen_random_uuid(), ver2, 'E', form2, 'Gerente', 0, 0 FROM t UNION ALL SELECT gen_random_uuid(), ver2, 'E', form2, 'Gerente', 0, 100 FROM t
UNION ALL SELECT juncao, ver2, 'J', NULL, 'Junção', 0, 200 FROM t;
INSERT INTO Processos.PROTOCOLO_DOCUMENTOS (ID_PROTOCOLO_DOCUMENTO, ID_PROTOCOLO, CD_DOCUMENTO, DS_TITULO, DT_INCLUSAO) SELECT doc2, prot2, 'OUTRO', 'Outro', now() FROM t;
INSERT INTO Processos.PROTOCOLO_DOCUMENTO_VERSOES (ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_PROTOCOLO_DOCUMENTO, NR_VERSAO, TP_MODELO, DT_INCLUSAO) SELECT dv2, doc2, 1, 'H', now() FROM t;
INSERT INTO Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS (ID_ASSINATURA, ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_ROTULO, NR_ORDEM, TP_NIVEL, TP_CONFIRMACAO) SELECT b1, dv2, 'Outro', 1, 'S', 'L' FROM t;
INSERT INTO Cadastro.PESSOAS (ID_PESSOA, DS_NOME_PESSOA, DT_INCLUSAO) SELECT pessoa2, 'Outra pessoa', now() FROM t;

CREATE FUNCTION pg_temp.cond(campo text, js text) RETURNS text LANGUAGE sql AS $f$
  SELECT format('UPDATE Processos.FORMULARIO_VARIAVEIS SET JS_CONDICAO = %L::jsonb WHERE ID_FORMULARIO = (SELECT form FROM t) AND ID_VARIAVEL = (SELECT %s FROM t)',
                replace(replace(replace(replace(replace(js, 'SN', (SELECT v_sn::text FROM t)), 'LISTA', (SELECT v_lista::text FROM t)),
                        'MULTI', (SELECT v_multi::text FROM t)), 'TEXTO', (SELECT v_texto::text FROM t)), 'FORA', (SELECT v_fora::text FROM t)), campo);
$f$;
CREATE FUNCTION pg_temp.pdf(origem text) RETURNS text LANGUAGE sql AS $f$
  SELECT format('INSERT INTO Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS (ID_PDF_CAMPO, ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_VARIAVEL, ID_ATRIBUTO, ID_ASSINATURA, NR_PAGINA, VL_POS_X, VL_POS_Y, VL_LARGURA, VL_ALTURA, JS_APRESENTACAO) SELECT gen_random_uuid(), dv, %s, 1, 10, 10, 100, 12, ''{}''::jsonb FROM t', origem);
$f$;
CREATE FUNCTION pg_temp.assina(etapa text, assinatura text, pessoa text, usuario text, nivel text, carimbo text) RETURNS text LANGUAGE sql AS $f$
  SELECT format('INSERT INTO Processos.PROCESSO_ASSINATURAS (ID_PROCESSO_ASSINATURA, ID_PROCESSO, ID_PROCESSO_ETAPA, ID_PESSOA, ID_USUARIO_SISTEMA, ID_ASSINATURA, DT_ASSINATURA, DS_IP, DS_AGENTE, TP_NIVEL, TP_CONFIRMACAO, DS_NOME_ASSINANTE, DS_EXTENSO, DS_RUBRICA, CD_FONTE, JS_DADOS, CD_HASH, TP_SITUACAO_CARIMBO) SELECT gen_random_uuid(), proc, %s, %s, %s, %s, now(), ''127.0.0.1'', ''teste'', %L, ''L'', ''Carlos'', ''Carlos Teste'', ''CT'', ''caveat'', ''{}''::jsonb, repeat(''a'', 64), %s FROM t',
                etapa, pessoa, usuario, assinatura, nivel, carimbo);
$f$;

-- e) Código da etapa
SELECT r FROM (VALUES
 (1,  pg_temp.confere('código gerado do título', (SELECT CD_ETAPA FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t)) = 'gerente',
                      (SELECT CD_ETAPA FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t)))),
 (2,  pg_temp.confere('código sem acento', (SELECT CD_ETAPA FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa2 FROM t)) = 'direcao',
                      (SELECT CD_ETAPA FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa2 FROM t)))),
 (3,  pg_temp.confere('título repetido numera', (SELECT string_agg(CD_ETAPA, ',' ORDER BY NR_POSICAO_Y) FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_VERSAO = (SELECT ver2 FROM t)) = 'gerente,gerente_2,juncao',
                      (SELECT string_agg(CD_ETAPA, ',' ORDER BY NR_POSICAO_Y) FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_VERSAO = (SELECT ver2 FROM t)))),
 (4,  pg_temp.tenta('código informado pela aplicação é mantido', 'ACEITOU', 'INSERT INTO Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA, ID_PROTOCOLO_VERSAO, TP_BLOCO, ID_FORMULARIO, DS_TITULO, NR_POSICAO_X, NR_POSICAO_Y, CD_ETAPA) SELECT gen_random_uuid(), ver2, ''E'', form2, ''Qualquer'', 0, 0, ''rh_final'' FROM t')),
 (5,  pg_temp.tenta('código com maiúscula', 'RECUSOU', 'UPDATE Processos.PROTOCOLOS_ETAPAS SET CD_ETAPA = ''Gerente'' WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t)')),
 (6,  pg_temp.tenta('código começando por dígito', 'RECUSOU', 'UPDATE Processos.PROTOCOLOS_ETAPAS SET CD_ETAPA = ''1_gerente'' WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t)')),
 (7,  pg_temp.tenta('código repetido na versão', 'RECUSOU', 'UPDATE Processos.PROTOCOLOS_ETAPAS SET CD_ETAPA = ''direcao'' WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t)')),
 (8,  pg_temp.tenta('código apagado', 'RECUSOU', 'UPDATE Processos.PROTOCOLOS_ETAPAS SET CD_ETAPA = NULL WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t)')),
 (9,  pg_temp.tenta('renomear a etapa não muda o código', 'ACEITOU', 'UPDATE Processos.PROTOCOLOS_ETAPAS SET DS_TITULO = ''Gerência'' WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t); DO $$BEGIN IF (SELECT CD_ETAPA FROM Processos.PROTOCOLOS_ETAPAS WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t)) <> ''gerente'' THEN RAISE EXCEPTION ''mudou''; END IF; END$$'))
) AS x(n, r) ORDER BY n;

-- a) Condição do campo
SELECT r FROM (VALUES
 (10, pg_temp.tenta('Sim/Não é S', 'ACEITOU', pg_temp.cond('v_texto', '{"modo":"T","regras":[{"idVariavel":"SN","operador":"E","valor":"S"}]}'))),
 (11, pg_temp.tenta('Lista não é a', 'ACEITOU', pg_temp.cond('v_texto', '{"modo":"Q","regras":[{"idVariavel":"LISTA","operador":"N","valor":"a"}]}'))),
 (12, pg_temp.tenta('Múltipla escolha contém outros', 'ACEITOU', pg_temp.cond('v_texto', '{"modo":"T","regras":[{"idVariavel":"MULTI","operador":"C","valor":"outros"}]}'))),
 (13, pg_temp.tenta('duas regras', 'ACEITOU', pg_temp.cond('v_texto', '{"modo":"T","regras":[{"idVariavel":"SN","operador":"E","valor":"N"},{"idVariavel":"LISTA","operador":"E","valor":"b"}]}'))),
 (14, pg_temp.tenta('não é objeto', 'RECUSOU', pg_temp.cond('v_texto', '[]'))),
 (15, pg_temp.tenta('modo inválido', 'RECUSOU: Condição do campo mal formada', pg_temp.cond('v_texto', '{"modo":"X","regras":[{"idVariavel":"SN","operador":"E","valor":"S"}]}'))),
 (16, pg_temp.tenta('sem regras', 'RECUSOU: Condição do campo mal formada', pg_temp.cond('v_texto', '{"modo":"T","regras":[]}'))),
 (17, pg_temp.tenta('idVariavel inválido', 'RECUSOU: Regra da condição', pg_temp.cond('v_texto', '{"modo":"T","regras":[{"idVariavel":"abc","operador":"E","valor":"S"}]}'))),
 (18, pg_temp.tenta('depende do próprio campo', 'RECUSOU: A condição não pode', pg_temp.cond('v_sn', '{"modo":"T","regras":[{"idVariavel":"SN","operador":"E","valor":"S"}]}'))),
 (19, pg_temp.tenta('campo fora da versão', 'RECUSOU: A condição usa um campo', pg_temp.cond('v_texto', '{"modo":"T","regras":[{"idVariavel":"FORA","operador":"E","valor":"a"}]}'))),
 (20, pg_temp.tenta('campo de texto', 'RECUSOU: A condição só usa', pg_temp.cond('v_sn', '{"modo":"T","regras":[{"idVariavel":"TEXTO","operador":"E","valor":"x"}]}'))),
 (21, pg_temp.tenta('contém em Sim/Não', 'RECUSOU: Operador', pg_temp.cond('v_texto', '{"modo":"T","regras":[{"idVariavel":"SN","operador":"C","valor":"S"}]}'))),
 (22, pg_temp.tenta('é em Múltipla escolha', 'RECUSOU: Operador', pg_temp.cond('v_texto', '{"modo":"T","regras":[{"idVariavel":"MULTI","operador":"E","valor":"x"}]}'))),
 (23, pg_temp.tenta('Sim/Não com valor X', 'RECUSOU: Em campo Sim/Não', pg_temp.cond('v_texto', '{"modo":"T","regras":[{"idVariavel":"SN","operador":"E","valor":"X"}]}'))),
 (24, pg_temp.tenta('opção inexistente', 'RECUSOU: A opção "z"', pg_temp.cond('v_texto', '{"modo":"T","regras":[{"idVariavel":"LISTA","operador":"E","valor":"z"}]}')))
) AS x(n, r) ORDER BY n;

-- b) Formato de data
SELECT r FROM (VALUES
 (25, pg_temp.tenta('formato U', 'ACEITOU', 'UPDATE Cadastro.INSTITUICAO SET TP_FORMATO_DATA = ''U''')),
 (26, pg_temp.tenta('formato inválido', 'RECUSOU', 'UPDATE Cadastro.INSTITUICAO SET TP_FORMATO_DATA = ''X''')),
 (27, pg_temp.confere('padrão B', (SELECT bool_and(TP_FORMATO_DATA = 'B') FROM Cadastro.INSTITUICAO), (SELECT string_agg(TP_FORMATO_DATA, ',') FROM Cadastro.INSTITUICAO)))
) AS x(n, r) ORDER BY n;

-- d) Espaço de assinatura e etapa que assina
SELECT r FROM (VALUES
 (28, pg_temp.tenta('espaço com assinatura do modelo', 'ACEITOU', pg_temp.pdf('NULL, NULL, a1'))),
 (29, pg_temp.tenta('espaço com campo e assinatura', 'RECUSOU', pg_temp.pdf('v_sn, NULL, a1'))),
 (30, pg_temp.tenta('espaço com assinatura de outro modelo', 'RECUSOU: O espaço só mostra', pg_temp.pdf('NULL, NULL, b1'))),
 (31, pg_temp.tenta('assinatura com ordem 0', 'RECUSOU', 'INSERT INTO Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS (ID_ASSINATURA, ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_ROTULO, NR_ORDEM, TP_NIVEL, TP_CONFIRMACAO) SELECT gen_random_uuid(), dv, ''X'', 0, ''S'', ''L'' FROM t')),
 (32, pg_temp.tenta('assinatura com nível Q (ainda não existe)', 'RECUSOU', 'INSERT INTO Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS (ID_ASSINATURA, ID_PROTOCOLO_DOCUMENTO_VERSAO, DS_ROTULO, NR_ORDEM, TP_NIVEL, TP_CONFIRMACAO) SELECT gen_random_uuid(), dv, ''X'', 3, ''Q'', ''L'' FROM t')),
 (33, pg_temp.tenta('etapa assina assinatura do mesmo Protocolo', 'ACEITOU', 'INSERT INTO Processos.PROTOCOLO_ETAPA_ASSINATURAS (ID_PROTOCOLO_ETAPA, ID_ASSINATURA) SELECT etapa, a1 FROM t')),
 (34, pg_temp.tenta('etapa assina assinatura de outro Protocolo', 'RECUSOU: A assinatura só pode', 'INSERT INTO Processos.PROTOCOLO_ETAPA_ASSINATURAS (ID_PROTOCOLO_ETAPA, ID_ASSINATURA) SELECT etapa, b1 FROM t')),
 (35, pg_temp.tenta('concentrador assina', 'RECUSOU: A assinatura só pode', 'INSERT INTO Processos.PROTOCOLO_ETAPA_ASSINATURAS (ID_PROTOCOLO_ETAPA, ID_ASSINATURA) SELECT juncao, b1 FROM t'))
) AS x(n, r) ORDER BY n;

-- Publicação
INSERT INTO Processos.PROTOCOLO_DOCUMENTO_PDF_CAMPOS (ID_PDF_CAMPO, ID_PROTOCOLO_DOCUMENTO_VERSAO, ID_ASSINATURA, NR_PAGINA, VL_POS_X, VL_POS_Y, VL_LARGURA, VL_ALTURA, JS_APRESENTACAO)
SELECT gen_random_uuid(), dv, a1, 1, 10, 10, 100, 12, '{"forma":"extenso","data":true,"nome":true}' FROM t;
INSERT INTO Processos.PROTOCOLO_ETAPA_ASSINATURAS (ID_PROTOCOLO_ETAPA, ID_ASSINATURA) SELECT etapa, a1 FROM t;
UPDATE Processos.FORMULARIO_VARIAVEIS SET JS_CONDICAO = jsonb_build_object('modo', 'T', 'regras', jsonb_build_array(jsonb_build_object('idVariavel', (SELECT v_lista FROM t), 'operador', 'E', 'valor', 'b')))
 WHERE ID_FORMULARIO = (SELECT form FROM t) AND ID_VARIAVEL = (SELECT v_texto FROM t);
CREATE FUNCTION pg_temp.publica() RETURNS text LANGUAGE sql AS $f$
  SELECT 'UPDATE Processos.PROTOCOLO_VERSOES SET NR_VERSAO = 1, TP_SITUACAO = ''P'', ID_USUARIO_PUBLICOU = (SELECT u FROM t), DT_PUBLICACAO = now() WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t)';
$f$;
SELECT r FROM (VALUES
 (36, pg_temp.tenta('publicar com assinatura sem etapa', 'RECUSOU: Cada assinatura precisa de exatamente uma etapa que assina: Direção', pg_temp.publica())),
 (37, pg_temp.tenta('publicar com assinatura em duas etapas', 'RECUSOU: Cada assinatura precisa', 'INSERT INTO Processos.PROTOCOLO_ETAPA_ASSINATURAS (ID_PROTOCOLO_ETAPA, ID_ASSINATURA) SELECT etapa2, a1 FROM t UNION ALL SELECT etapa2, a2 FROM t; ' || pg_temp.publica())),
 (38, pg_temp.tenta('publicar com condição que ficou inválida', 'RECUSOU: Condição do campo "outros_motivos"',
       'INSERT INTO Processos.PROTOCOLO_ETAPA_ASSINATURAS (ID_PROTOCOLO_ETAPA, ID_ASSINATURA) SELECT etapa2, a2 FROM t; '
    || 'UPDATE Processos.PROTOCOLO_VARIAVEL_VERSOES SET JS_DEFINICAO = ''{"opcoes":[{"codigo":"a","rotulo":"A"}]}'' WHERE ID_VARIAVEL = (SELECT v_lista FROM t); ' || pg_temp.publica()))
) AS x(n, r) ORDER BY n;
INSERT INTO Processos.PROTOCOLO_ETAPA_ASSINATURAS (ID_PROTOCOLO_ETAPA, ID_ASSINATURA) SELECT etapa2, a2 FROM t;
SELECT pg_temp.tenta('publicação completa', 'ACEITOU', pg_temp.publica());
UPDATE Processos.PROTOCOLO_VERSOES SET NR_VERSAO = 1, TP_SITUACAO = 'P', ID_USUARIO_PUBLICOU = (SELECT u FROM t), DT_PUBLICACAO = now() WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t);
SELECT r FROM (VALUES
 (39, pg_temp.tenta('publicada: assinatura do modelo imutável', 'RECUSOU: Definição vinculada', 'UPDATE Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS SET DS_ROTULO = ''X'' WHERE ID_ASSINATURA = (SELECT a1 FROM t)')),
 (40, pg_temp.tenta('publicada: etapa que assina imutável', 'RECUSOU: Definição vinculada', 'DELETE FROM Processos.PROTOCOLO_ETAPA_ASSINATURAS WHERE ID_ASSINATURA = (SELECT a1 FROM t)')),
 (41, pg_temp.tenta('publicada: código da etapa imutável', 'RECUSOU: Definição vinculada', 'UPDATE Processos.PROTOCOLOS_ETAPAS SET CD_ETAPA = ''outro'' WHERE ID_PROTOCOLO_ETAPA = (SELECT etapa FROM t)'))
) AS x(n, r) ORDER BY n;

-- d) Registro da assinatura no processo
INSERT INTO Processos.PROCESSOS (ID_PROCESSO, ID_PROTOCOLO_VERSAO, ID_USUARIO_INICIOU, TP_SITUACAO, DT_INICIO) SELECT proc, ver, u, 'E', now() FROM t;
INSERT INTO Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA, ID_PROCESSO, ID_PROTOCOLO_ETAPA, NR_PASSAGEM, TP_SITUACAO, DT_DISPONIBILIZACAO)
SELECT pe1, proc, etapa, 1, 'D', now() FROM t UNION ALL SELECT pe2, proc, etapa2, 1, 'D', now() FROM t;
SELECT r FROM (VALUES
 (42, pg_temp.tenta('etapa que não assina esta assinatura', 'RECUSOU: Esta etapa não assina', pg_temp.assina('pe1', 'a2', 'pessoa', 'u', 'T', '''P'''))),
 (43, pg_temp.tenta('usuário de outra pessoa', 'RECUSOU: O usuário que assinou', pg_temp.assina('pe1', 'a1', 'pessoa2', 'u', 'S', 'NULL'))),
 (44, pg_temp.tenta('nível S com carimbo', 'RECUSOU', pg_temp.assina('pe1', 'a1', 'pessoa', 'u', 'S', '''P'''))),
 (45, pg_temp.tenta('nível T sem carimbo', 'RECUSOU', pg_temp.assina('pe2', 'a2', 'pessoa', 'u', 'T', 'NULL'))),
 (46, pg_temp.tenta('pessoa sem usuário', 'ACEITOU', pg_temp.assina('pe1', 'a1', 'pessoa2', 'NULL', 'S', 'NULL')))
) AS x(n, r) ORDER BY n;
DO $$ BEGIN
  EXECUTE pg_temp.assina('pe1', 'a1', 'pessoa', 'u', 'S', 'NULL');
  EXECUTE pg_temp.assina('pe2', 'a2', 'pessoa', 'u', 'T', '''P''');
END $$;
SELECT r FROM (VALUES
 (47, pg_temp.tenta('segunda assinatura válida da mesma assinatura', 'RECUSOU', pg_temp.assina('pe1', 'a1', 'pessoa', 'u', 'S', 'NULL'))),
 (48, pg_temp.tenta('alterar o registro', 'RECUSOU: Registro de assinatura é imutável', 'UPDATE Processos.PROCESSO_ASSINATURAS SET DS_NOME_ASSINANTE = ''Outro'' WHERE ID_ASSINATURA = (SELECT a1 FROM t)')),
 (49, pg_temp.tenta('excluir o registro', 'RECUSOU: Registro de assinatura não pode ser excluído', 'DELETE FROM Processos.PROCESSO_ASSINATURAS WHERE ID_ASSINATURA = (SELECT a1 FROM t)')),
 (50, pg_temp.tenta('carimbo confirmado', 'ACEITOU', 'UPDATE Processos.PROCESSO_ASSINATURAS SET BL_CARIMBO = ''\\x00''::bytea, TP_SITUACAO_CARIMBO = ''C'', DT_CONFIRMACAO_CARIMBO = now() WHERE ID_ASSINATURA = (SELECT a2 FROM t)')),
 (51, pg_temp.tenta('invalidar e assinar de novo', 'ACEITOU', 'UPDATE Processos.PROCESSO_ASSINATURAS SET DT_INVALIDACAO = now() WHERE ID_ASSINATURA = (SELECT a1 FROM t); ' || pg_temp.assina('pe1', 'a1', 'pessoa', 'u', 'S', 'NULL'))),
 (52, pg_temp.tenta('invalidada volta a valer', 'RECUSOU: Assinatura invalidada', 'UPDATE Processos.PROCESSO_ASSINATURAS SET DT_INVALIDACAO = now() WHERE ID_ASSINATURA = (SELECT a1 FROM t); UPDATE Processos.PROCESSO_ASSINATURAS SET DT_INVALIDACAO = NULL WHERE ID_ASSINATURA = (SELECT a1 FROM t)'))
) AS x(n, r) ORDER BY n;

-- c) Anexos juntados ao documento
INSERT INTO Processos.PROCESSO_FORUM (ID_MENSAGEM, ID_PROCESSO, ID_USUARIO_AUTOR, TP_REGISTRO, TX_CONTEUDO, DT_INCLUSAO) SELECT msg, proc, u, 'M', 'anexos', now() FROM t;
INSERT INTO Processos.PROCESSO_ANEXOS (ID_PROCESSO_ANEXO, ID_MENSAGEM, ID_ARQUIVO_VERSAO) SELECT anexo, msg, av FROM t UNION ALL SELECT anexo2, msg, av FROM t;
INSERT INTO Processos.PROCESSO_DOCUMENTO_ANEXOS (ID_PROCESSO_ANEXO, ID_PROTOCOLO_DOCUMENTO, NR_ORDEM, ID_USUARIO_INCLUSAO, DT_INCLUSAO) SELECT anexo, doc, 1, u, now() FROM t;
SELECT r FROM (VALUES
 (53, pg_temp.tenta('segundo anexo, ordem 2', 'ACEITOU', 'INSERT INTO Processos.PROCESSO_DOCUMENTO_ANEXOS (ID_PROCESSO_ANEXO, ID_PROTOCOLO_DOCUMENTO, NR_ORDEM, ID_USUARIO_INCLUSAO, DT_INCLUSAO) SELECT anexo2, doc, 2, u, now() FROM t')),
 (54, pg_temp.tenta('segundo anexo na mesma ordem', 'RECUSOU: Dois anexos', 'INSERT INTO Processos.PROCESSO_DOCUMENTO_ANEXOS (ID_PROCESSO_ANEXO, ID_PROTOCOLO_DOCUMENTO, NR_ORDEM, ID_USUARIO_INCLUSAO, DT_INCLUSAO) SELECT anexo2, doc, 1, u, now() FROM t')),
 (55, pg_temp.tenta('anexo juntado a documento de outro Protocolo', 'RECUSOU: O anexo só pode', 'INSERT INTO Processos.PROCESSO_DOCUMENTO_ANEXOS (ID_PROCESSO_ANEXO, ID_PROTOCOLO_DOCUMENTO, NR_ORDEM, ID_USUARIO_INCLUSAO, DT_INCLUSAO) SELECT anexo2, doc2, 1, u, now() FROM t')),
 (56, pg_temp.tenta('ordem 0', 'RECUSOU', 'INSERT INTO Processos.PROCESSO_DOCUMENTO_ANEXOS (ID_PROCESSO_ANEXO, ID_PROTOCOLO_DOCUMENTO, NR_ORDEM, ID_USUARIO_INCLUSAO, DT_INCLUSAO) SELECT anexo2, doc, 0, u, now() FROM t'))
) AS x(n, r) ORDER BY n;

ROLLBACK;
