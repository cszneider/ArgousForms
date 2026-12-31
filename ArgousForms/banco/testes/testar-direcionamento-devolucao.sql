-- Testes do M-19: operadores da condição, direcionamento da etapa (validação e publicação), suspensão,
-- devolução à etapa anterior e tipo de movimento. 29/12/2026. Datas da suspensão em milissegundos: 31/12/2026.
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

-- Fluxo: A (inicial) -> decisão: [unidade é hospital] B1 / caso contrário B2 -> C (final).
CREATE TEMP TABLE t AS SELECT
  u.ID_USUARIO_SISTEMA u,
  (SELECT ID_PASTA FROM Docs.PASTAS WHERE ID_PASTA_PAI IS NULL AND DT_LIXEIRA IS NULL AND DT_EXCLUSAO IS NULL LIMIT 1) raiz,
  gen_random_uuid() prot, gen_random_uuid() ver, gen_random_uuid() fa, gen_random_uuid() fb1, gen_random_uuid() fb2, gen_random_uuid() fc,
  gen_random_uuid() ea, gen_random_uuid() eb1, gen_random_uuid() eb2, gen_random_uuid() ec,
  gen_random_uuid() enc_t, gen_random_uuid() enc_senao, gen_random_uuid() enc_b1, gen_random_uuid() enc_b2,
  gen_random_uuid() unidade, gen_random_uuid() so_b1, gen_random_uuid() opcional, gen_random_uuid() condicionado,
  gen_random_uuid() v_i, gen_random_uuid() v_r, gen_random_uuid() v_v, gen_random_uuid() v_d, gen_random_uuid() v_h,
  gen_random_uuid() v_t, gen_random_uuid() v_m, gen_random_uuid() v_s, gen_random_uuid() v_b, gen_random_uuid() v_c,
  gen_random_uuid() regra_hosp, gen_random_uuid() proc, gen_random_uuid() pa, gen_random_uuid() pb1, gen_random_uuid() susp, gen_random_uuid() susp2
FROM Cadastro.USUARIOS_SISTEMA u WHERE u.DT_EXCLUSAO IS NULL ORDER BY u.DT_INCLUSAO LIMIT 1;

INSERT INTO Processos.PROTOCOLOS (ID_PROTOCOLO, ID_USUARIO_CRIADOR, DS_TITULO, DT_INCLUSAO, SN_ATIVO, CD_PREFIXO, ID_PASTA)
SELECT prot, u, 'Teste M-19', now(), true, 'D' || upper(substr(md5(prot::text), 1, 5)), raiz FROM t;
INSERT INTO Processos.PROTOCOLO_VERSOES (ID_PROTOCOLO_VERSAO, ID_PROTOCOLO, NR_VERSAO, TP_SITUACAO, ID_USUARIO_ABRIU, ID_USUARIO_RESPONSAVEL, DT_INCLUSAO, DT_ALTERACAO, SN_PERMITE_CONVIDADOS, DS_TITULO, SN_GESTOR_FINALIZA)
SELECT ver, prot, -1, 'R', u, u, now(), now(), false, 'Teste M-19', false FROM t;
INSERT INTO Processos.PROTOCOLO_GESTORES_ELEGIVEIS (ID_GESTOR_ELEGIVEL, ID_PROTOCOLO_VERSAO, ID_USUARIO_SISTEMA) SELECT gen_random_uuid(), ver, u FROM t;
INSERT INTO Processos.FORMULARIOS (ID_FORMULARIO, ID_PROTOCOLO_VERSAO, DS_TITULO, DT_INCLUSAO)
SELECT f, ver, 'F', now() FROM t, unnest(ARRAY[fa, fb1, fb2, fc]) f;
INSERT INTO Processos.PROTOCOLOS_ETAPAS (ID_PROTOCOLO_ETAPA, ID_PROTOCOLO_VERSAO, TP_BLOCO, ID_FORMULARIO, DS_TITULO, NR_POSICAO_X, NR_POSICAO_Y, TP_RESULTADO_PADRAO)
SELECT ea, ver, 'E', fa, 'Solicitação', 0, 0, NULL FROM t
UNION ALL SELECT eb1, ver, 'E', fb1, 'Hospital', 0, 100, NULL FROM t
UNION ALL SELECT eb2, ver, 'E', fb2, 'Operadora', 200, 100, NULL FROM t
UNION ALL SELECT ec, ver, 'E', fc, 'Gestor Administrativo', 0, 200, 'P' FROM t;
INSERT INTO Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA, ID_USUARIO_SISTEMA)
SELECT gen_random_uuid(), e, u FROM t, unnest(ARRAY[ea, eb1, eb2, ec]) e;
INSERT INTO Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO, ID_PROTOCOLO_VERSAO, TP_ENCAMINHAMENTO, TX_TESTE, ID_PROXIMA_ETAPA)
SELECT enc_senao, ver, 'E', NULL, eb2 FROM t
UNION ALL SELECT enc_b1, ver, 'E', NULL, ec FROM t
UNION ALL SELECT enc_b2, ver, 'E', NULL, ec FROM t;
INSERT INTO Processos.ENCAMINHAMENTOS (ID_ENCAMINHAMENTO, ID_PROTOCOLO_VERSAO, TP_ENCAMINHAMENTO, TX_TESTE, ID_PROXIMA_ETAPA, ID_PROXIMO_ENCAMINHAMENTO)
SELECT enc_t, ver, 'T', 'unidade == hospital', eb1, enc_senao FROM t;
UPDATE Processos.PROTOCOLOS_ETAPAS SET ID_ENCAMINHAMENTO = (SELECT enc_t FROM t) WHERE ID_PROTOCOLO_ETAPA = (SELECT ea FROM t);
UPDATE Processos.PROTOCOLOS_ETAPAS SET ID_ENCAMINHAMENTO = (SELECT enc_b1 FROM t) WHERE ID_PROTOCOLO_ETAPA = (SELECT eb1 FROM t);
UPDATE Processos.PROTOCOLOS_ETAPAS SET ID_ENCAMINHAMENTO = (SELECT enc_b2 FROM t) WHERE ID_PROTOCOLO_ETAPA = (SELECT eb2 FROM t);
UPDATE Processos.PROTOCOLOS_ETAPAS SET NR_POSICAO_FIM_X = 500, NR_POSICAO_FIM_Y = 0 WHERE ID_PROTOCOLO_ETAPA = (SELECT ec FROM t);
UPDATE Processos.PROTOCOLO_VERSOES SET ID_ETAPA_INICIAL = (SELECT ea FROM t) WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t);

INSERT INTO Processos.PROTOCOLO_VARIAVEIS (ID_VARIAVEL, ID_PROTOCOLO, CD_VARIAVEL, TP_DADO, DT_INCLUSAO)
SELECT v, prot, c, d, now() FROM t, (VALUES ('unidade', 'O'), ('so_b1', 'O'), ('opcional', 'O'), ('condicionado', 'O'),
  ('v_i', 'I'), ('v_r', 'R'), ('v_v', 'V'), ('v_d', 'D'), ('v_h', 'H'), ('v_t', 'T'), ('v_m', 'M'), ('v_s', 'S'), ('v_b', 'B'), ('v_c', 'C')) x(c, d),
  LATERAL (SELECT CASE c WHEN 'unidade' THEN unidade WHEN 'so_b1' THEN so_b1 WHEN 'opcional' THEN opcional WHEN 'condicionado' THEN condicionado
    WHEN 'v_i' THEN v_i WHEN 'v_r' THEN v_r WHEN 'v_v' THEN v_v WHEN 'v_d' THEN v_d WHEN 'v_h' THEN v_h WHEN 'v_t' THEN v_t
    WHEN 'v_m' THEN v_m WHEN 'v_s' THEN v_s WHEN 'v_b' THEN v_b ELSE v_c END v) y;
INSERT INTO Processos.PROTOCOLO_VARIAVEL_VERSOES (ID_VARIAVEL_VERSAO, ID_VARIAVEL, NR_VERSAO, DS_NOME, JS_DEFINICAO, DT_INCLUSAO)
SELECT gen_random_uuid(), v.ID_VARIAVEL, 1, v.CD_VARIAVEL,
       CASE WHEN v.TP_DADO IN ('O', 'C') THEN '{"opcoes":[{"codigo":"hospital","rotulo":"Hospital"},{"codigo":"operadora","rotulo":"Operadora"}]}'::jsonb ELSE '{}'::jsonb END, now()
  FROM Processos.PROTOCOLO_VARIAVEIS v WHERE v.ID_PROTOCOLO = (SELECT prot FROM t);
INSERT INTO Processos.PROTOCOLO_VERSAO_VARIAVEIS (ID_PROTOCOLO_VERSAO, ID_VARIAVEL, NR_VERSAO)
SELECT (SELECT ver FROM t), ID_VARIAVEL, 1 FROM Processos.PROTOCOLO_VARIAVEIS WHERE ID_PROTOCOLO = (SELECT prot FROM t);
-- Na etapa A: unidade (obrigatória), opcional (não obrigatória), condicionado (obrigatório, mas com condição). Só em B1: so_b1.
INSERT INTO Processos.FORMULARIO_VARIAVEIS (ID_FORMULARIO, ID_VARIAVEL, TP_ACESSO, NR_ORDEM, SN_OBRIGATORIA, TP_APRESENTACAO)
SELECT fa, unidade, 'E', 1, true, '1' FROM t UNION ALL SELECT fa, opcional, 'E', 2, false, '1' FROM t
UNION ALL SELECT fa, condicionado, 'E', 3, true, '1' FROM t UNION ALL SELECT fb1, so_b1, 'E', 1, true, '1' FROM t;
UPDATE Processos.FORMULARIO_VARIAVEIS SET JS_CONDICAO = jsonb_build_object('modo', 'T', 'regras', jsonb_build_array(jsonb_build_object('idVariavel', (SELECT unidade FROM t), 'operador', 'E', 'valor', 'hospital')))
 WHERE ID_FORMULARIO = (SELECT fa FROM t) AND ID_VARIAVEL = (SELECT condicionado FROM t);

-- Regra condicionada na etapa C (texto da condição com o nome do campo trocado pelo id).
CREATE FUNCTION pg_temp.regra(js text) RETURNS text LANGUAGE sql AS $f$
  SELECT format('INSERT INTO Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA, ID_USUARIO_SISTEMA, JS_CONDICAO) SELECT gen_random_uuid(), ec, u, %L::jsonb FROM t',
    (SELECT string_agg(x, '') FROM (SELECT 1) z, LATERAL (SELECT
      replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(replace(js,
        'UNIDADE', unidade::text), 'SO_B1', so_b1::text), 'OPCIONAL', opcional::text), 'CONDICIONADO', condicionado::text),
        'V_I', v_i::text), 'V_R', v_r::text), 'V_V', v_v::text), 'V_D', v_d::text), 'V_H', v_h::text), 'V_T', v_t::text),
        'V_M', v_m::text), 'V_S', v_s::text), 'V_B', v_b::text), 'V_C', v_c::text) x FROM t) y));
$f$;
CREATE FUNCTION pg_temp.c(campo text, op text, valor text, extra text DEFAULT '') RETURNS text LANGUAGE sql AS $f$
  SELECT pg_temp.regra(format('{"modo":"T","regras":[{"idVariavel":"%s","operador":"%s","valor":"%s"%s}]}', campo, op, valor, extra));
$f$;
CREATE FUNCTION pg_temp.publica() RETURNS text LANGUAGE sql AS $f$
  SELECT 'UPDATE Processos.PROTOCOLO_VERSOES SET NR_VERSAO = 1, TP_SITUACAO = ''P'', ID_USUARIO_PUBLICOU = (SELECT u FROM t), DT_PUBLICACAO = now() WHERE ID_PROTOCOLO_VERSAO = (SELECT ver FROM t)';
$f$;

-- a) Operadores por tipo
SELECT r FROM (VALUES
 (1,  pg_temp.tenta('Lista =', 'ACEITOU', pg_temp.c('UNIDADE', 'E', 'hospital'))),
 (2,  pg_temp.tenta('Lista !=', 'ACEITOU', pg_temp.c('UNIDADE', 'N', 'operadora'))),
 (3,  pg_temp.tenta('Lista >', 'RECUSOU: Operador da condição não serve', pg_temp.c('UNIDADE', '>', 'hospital'))),
 (4,  pg_temp.tenta('Lista opção inexistente', 'RECUSOU: A opção "x" não existe', pg_temp.c('UNIDADE', 'E', 'x'))),
 (5,  pg_temp.tenta('Inteiro >=', 'ACEITOU', pg_temp.c('V_I', '>=', '10'))),
 (6,  pg_temp.tenta('Inteiro com decimal', 'RECUSOU: Em campo Inteiro', pg_temp.c('V_I', '>', '1.5'))),
 (7,  pg_temp.tenta('Decimal <', 'ACEITOU', pg_temp.c('V_R', '<', '-3.25'))),
 (8,  pg_temp.tenta('Decimal com vírgula', 'RECUSOU: Em campo numérico', pg_temp.c('V_R', '<', '3,25'))),
 (9,  pg_temp.tenta('Valor monetário > com moeda', 'ACEITOU', pg_temp.c('V_V', '>', '10000.00', ',"moeda":"BRL"'))),
 (10, pg_temp.tenta('Valor monetário sem moeda', 'RECUSOU: Em Valor monetário a condição informa também a moeda', pg_temp.c('V_V', '>', '10000'))),
 (11, pg_temp.tenta('Data <=', 'ACEITOU', pg_temp.c('V_D', '<=', '2026-12-31'))),
 (12, pg_temp.tenta('Data inválida', 'RECUSOU: Em campo Data', pg_temp.c('V_D', '<=', '2026-02-30'))),
 (13, pg_temp.tenta('Hora >', 'ACEITOU', pg_temp.c('V_H', '>', '08:30'))),
 (14, pg_temp.tenta('Data e hora =', 'ACEITOU', pg_temp.c('V_T', 'E', '2026-12-29T10:00-03:00'))),
 (15, pg_temp.tenta('Moeda =', 'ACEITOU', pg_temp.c('V_M', 'E', 'BRL'))),
 (16, pg_temp.tenta('Moeda >', 'RECUSOU: Operador da condição não serve', pg_temp.c('V_M', '>', 'BRL'))),
 (17, pg_temp.tenta('Texto =', 'ACEITOU', pg_temp.c('V_S', 'E', 'Lajeado'))),
 (18, pg_temp.tenta('Texto vazio', 'RECUSOU: Informe o texto', pg_temp.c('V_S', 'E', ' '))),
 (19, pg_temp.tenta('Sim/Não != S', 'ACEITOU', pg_temp.c('V_B', 'N', 'S'))),
 (20, pg_temp.tenta('Múltipla escolha contém', 'ACEITOU', pg_temp.c('V_C', 'C', 'operadora'))),
 (21, pg_temp.tenta('Múltipla escolha =', 'RECUSOU: Em Múltipla escolha', pg_temp.c('V_C', 'E', 'operadora'))),
 (22, pg_temp.tenta('operador desconhecido', 'RECUSOU: Operador', pg_temp.c('V_I', '<>', '1'))),
 (23, pg_temp.tenta('condição mal formada', 'RECUSOU: Condição mal formada', pg_temp.regra('{"modo":"T","regras":[]}'))),
 (24, pg_temp.tenta('condição que não é objeto', 'RECUSOU', pg_temp.regra('[1]'))),
 (25, pg_temp.tenta('condição do formulário com >', 'ACEITOU', format('UPDATE Processos.FORMULARIO_VARIAVEIS SET JS_CONDICAO = %L::jsonb WHERE ID_FORMULARIO = (SELECT fa FROM t) AND ID_VARIAVEL = (SELECT opcional FROM t)',
        (SELECT format('{"modo":"T","regras":[{"idVariavel":"%s","operador":">","valor":"5"}]}', v_i) FROM t))))
) AS x(n, r) ORDER BY n;

-- c) Publicação com direcionamento
SELECT r FROM (VALUES
 (26, pg_temp.tenta('sem direcionamento: publica', 'ACEITOU', pg_temp.publica())),
 (27, pg_temp.tenta('campo obrigatório na etapa inicial (antes em todos os caminhos)', 'ACEITOU', pg_temp.c('UNIDADE', 'E', 'hospital') || '; ' || pg_temp.publica())),
 (28, pg_temp.tenta('campo preenchido só num ramo', 'RECUSOU: O direcionamento da etapa "Gestor Administrativo" depende de campo que não é preenchido obrigatoriamente numa etapa anterior em todos os caminhos: so_b1',
        pg_temp.c('SO_B1', 'E', 'hospital') || '; ' || pg_temp.publica())),
 (29, pg_temp.tenta('campo não obrigatório', 'RECUSOU: O direcionamento da etapa "Gestor Administrativo" depende', pg_temp.c('OPCIONAL', 'E', 'hospital') || '; ' || pg_temp.publica())),
 (30, pg_temp.tenta('campo obrigatório mas condicionado', 'RECUSOU: O direcionamento da etapa "Gestor Administrativo" depende', pg_temp.c('CONDICIONADO', 'E', 'hospital') || '; ' || pg_temp.publica())),
 (31, pg_temp.tenta('campo que não aparece em formulário', 'RECUSOU: O direcionamento', pg_temp.c('V_I', '>', '1') || '; ' || pg_temp.publica())),
 (32, pg_temp.tenta('direcionamento na etapa inicial', 'RECUSOU', format('INSERT INTO Processos.PROTOCOLO_ETAPA_DESTINATARIOS (ID_ETAPA_DESTINATARIO, ID_PROTOCOLO_ETAPA, ID_USUARIO_SISTEMA, JS_CONDICAO) SELECT gen_random_uuid(), ea, u, %L::jsonb FROM t; ',
        (SELECT format('{"modo":"T","regras":[{"idVariavel":"%s","operador":"E","valor":"hospital"}]}', unidade) FROM t)) || pg_temp.publica())),
 (33, pg_temp.tenta('opção removida depois da regra', 'RECUSOU: Direcionamento da etapa "Gestor Administrativo": A opção "hospital" não existe',
        'UPDATE Processos.FORMULARIO_VARIAVEIS SET JS_CONDICAO = NULL WHERE ID_VARIAVEL = (SELECT condicionado FROM t); ' || pg_temp.c('UNIDADE', 'E', 'hospital') || '; UPDATE Processos.PROTOCOLO_VARIAVEL_VERSOES SET JS_DEFINICAO = ''{"opcoes":[{"codigo":"operadora","rotulo":"Operadora"}]}'' WHERE ID_VARIAVEL = (SELECT unidade FROM t); ' || pg_temp.publica()))
) AS x(n, r) ORDER BY n;

SELECT pg_temp.confere('etapas sempre antes de C = {A}',
  (SELECT Processos.etapas_sempre_antes(ver, ec) = ARRAY[ea] FROM t), (SELECT Processos.etapas_sempre_antes(ver, ec)::text FROM t));
SELECT pg_temp.confere('etapas sempre antes de B1 = {A}',
  (SELECT Processos.etapas_sempre_antes(ver, eb1) = ARRAY[ea] FROM t), (SELECT Processos.etapas_sempre_antes(ver, eb1)::text FROM t));
SELECT pg_temp.confere('etapa inicial não tem anteriores',
  (SELECT cardinality(Processos.etapas_sempre_antes(ver, ea)) = 0 FROM t), (SELECT Processos.etapas_sempre_antes(ver, ea)::text FROM t));

-- Publica de fato, com o direcionamento por unidade.
DO $$ BEGIN EXECUTE pg_temp.c('UNIDADE', 'E', 'hospital'); EXECUTE pg_temp.publica(); END $$;

-- d) Suspensão. Processo: A concluída; B1 aberta, assumida pelo usuário; gestor = usuário.
INSERT INTO Processos.PROCESSOS (ID_PROCESSO, ID_PROTOCOLO_VERSAO, ID_USUARIO_INICIOU, ID_USUARIO_GESTOR, TP_SITUACAO, DT_INICIO)
SELECT proc, ver, u, u, 'E', now() - interval '3 hours' FROM t;
INSERT INTO Processos.PROCESSO_ETAPAS (ID_PROCESSO_ETAPA, ID_PROCESSO, ID_PROTOCOLO_ETAPA, NR_PASSAGEM, TP_SITUACAO, ID_USUARIO_RESPONSAVEL, DT_DISPONIBILIZACAO, DT_ASSUMIU, DT_FINALIZACAO)
SELECT pa, proc, ea, 1, 'F', NULL, now() - interval '3 hours', now() - interval '170 minutes', now() - interval '2 hours' FROM t
UNION ALL SELECT pb1, proc, eb1, 1, 'I', u, now() - interval '2 hours', now() - interval '1 hour', NULL FROM t;
INSERT INTO Processos.PROCESSO_ETAPA_RESPONSAVEIS (ID_ETAPA_RESPONSAVEL, ID_PROCESSO_ETAPA, ID_USUARIO_SISTEMA, DT_INICIO, DT_FIM, TP_FIM)
SELECT gen_random_uuid(), pa, u, now() - interval '170 minutes', now() - interval '2 hours', 'C' FROM t
UNION ALL SELECT gen_random_uuid(), pb1, u, now() - interval '1 hour', NULL, NULL FROM t;

CREATE FUNCTION pg_temp.suspende(id text, etapa text) RETURNS text LANGUAGE sql AS $f$
  SELECT format('INSERT INTO Processos.PROCESSO_SUSPENSOES (ID_SUSPENSAO, ID_PROCESSO, ID_PROCESSO_ETAPA, ID_USUARIO_SUSPENDEU, DS_MOTIVO) SELECT %s, proc, %s, u, ''Unidade errada'' FROM t', id, etapa);
$f$;
CREATE FUNCTION pg_temp.fecha(desfecho text, retorno text DEFAULT 'NULL::uuid', gestor text DEFAULT 'u') RETURNS text LANGUAGE sql AS $f$
  SELECT format('UPDATE Processos.PROCESSO_SUSPENSOES SET TP_DESFECHO = %L, ID_USUARIO_GESTOR = (SELECT %s FROM t), DS_MOTIVO_DESFECHO = ''Corrigir'', ID_PROTOCOLO_ETAPA_RETORNO = (SELECT %s FROM t), DT_DESFECHO = now() WHERE ID_SUSPENSAO = (SELECT susp FROM t)', desfecho, gestor, retorno);
$f$;

SELECT r FROM (VALUES
 (34, pg_temp.tenta('suspender por quem não executa (etapa concluída)', 'RECUSOU: Só quem executa', pg_temp.suspende('susp', 'pa'))),
 (35, pg_temp.tenta('suspender sem motivo', 'RECUSOU', 'INSERT INTO Processos.PROCESSO_SUSPENSOES (ID_SUSPENSAO, ID_PROCESSO, ID_PROCESSO_ETAPA, ID_USUARIO_SUSPENDEU, DS_MOTIVO) SELECT susp, proc, pb1, u, '' '' FROM t')),
 (36, pg_temp.tenta('pôr em S direto', 'RECUSOU: Para suspender o processo', 'UPDATE Processos.PROCESSOS SET TP_SITUACAO = ''S'' WHERE ID_PROCESSO = (SELECT proc FROM t)')),
 (37, pg_temp.tenta('suspender e o processo fica S', 'ACEITOU', pg_temp.suspende('susp', 'pb1') || '; DO $x$BEGIN IF (SELECT TP_SITUACAO FROM Processos.PROCESSOS WHERE ID_PROCESSO = (SELECT proc FROM t)) <> ''S'' THEN RAISE EXCEPTION ''não ficou S''; END IF; END$x$'))
) AS x(n, r) ORDER BY n;

DO $$ BEGIN EXECUTE pg_temp.suspende('susp', 'pb1'); END $$;
SELECT r FROM (VALUES
 (38, pg_temp.tenta('segunda suspensão aberta', 'RECUSOU', pg_temp.suspende('susp2', 'pb1'))),
 (39, pg_temp.tenta('sair de S sem fechar a suspensão', 'RECUSOU: Processo suspenso', 'UPDATE Processos.PROCESSOS SET TP_SITUACAO = ''E'' WHERE ID_PROCESSO = (SELECT proc FROM t)')),
 (40, pg_temp.tenta('desfecho por quem não é gestor', 'RECUSOU: O desfecho da suspensão é do gestor', 'UPDATE Processos.PROCESSOS SET ID_USUARIO_GESTOR = NULL WHERE ID_PROCESSO = (SELECT proc FROM t); ' || pg_temp.fecha('R'))),
 (41, pg_temp.tenta('desfecho sem motivo', 'RECUSOU', 'UPDATE Processos.PROCESSO_SUSPENSOES SET TP_DESFECHO = ''R'', ID_USUARIO_GESTOR = (SELECT u FROM t), DT_DESFECHO = now() WHERE ID_SUSPENSAO = (SELECT susp FROM t)')),
 (42, pg_temp.tenta('retornar a etapa não percorrida', 'RECUSOU: O processo só pode retornar', pg_temp.fecha('V', 'ec'))),
 (43, pg_temp.tenta('retornar sem etapa', 'RECUSOU', pg_temp.fecha('V'))),
 (44, pg_temp.tenta('retomar: volta a E', 'ACEITOU', pg_temp.fecha('R') || '; DO $x$BEGIN IF (SELECT TP_SITUACAO FROM Processos.PROCESSOS WHERE ID_PROCESSO = (SELECT proc FROM t)) <> ''E'' THEN RAISE EXCEPTION ''não voltou a E''; END IF; END$x$')),
 (45, pg_temp.tenta('retornar à etapa percorrida: volta a E', 'ACEITOU', pg_temp.fecha('V', 'ea') || '; DO $x$BEGIN IF (SELECT TP_SITUACAO FROM Processos.PROCESSOS WHERE ID_PROCESSO = (SELECT proc FROM t)) <> ''E'' THEN RAISE EXCEPTION ''não voltou a E''; END IF; END$x$')),
 (46, pg_temp.tenta('cancelar: processo C com motivo', 'ACEITOU', pg_temp.fecha('C') || '; DO $x$BEGIN IF (SELECT TP_SITUACAO || TP_RESULTADO || DS_RESULTADO FROM Processos.PROCESSOS WHERE ID_PROCESSO = (SELECT proc FROM t)) <> ''CCCorrigir'' THEN RAISE EXCEPTION ''não cancelou''; END IF; END$x$')),
 (47, pg_temp.tenta('excluir suspensão', 'RECUSOU: Suspensão não pode ser excluída', 'DELETE FROM Processos.PROCESSO_SUSPENSOES WHERE ID_SUSPENSAO = (SELECT susp FROM t)')),
 (48, pg_temp.tenta('mudar o motivo da suspensão', 'RECUSOU: Na suspensão só o desfecho', 'UPDATE Processos.PROCESSO_SUSPENSOES SET DS_MOTIVO = ''outro'' WHERE ID_SUSPENSAO = (SELECT susp FROM t)')),
 (49, pg_temp.tenta('suspensão fechada é imutável', 'RECUSOU: Suspensão encerrada é imutável', pg_temp.fecha('R') || '; ' || pg_temp.fecha('C')))
) AS x(n, r) ORDER BY n;

-- d2) Datas da suspensão em milissegundos (precisão do Java): regravar a linha lida não muda nada. 31/12/2026.
SELECT r FROM (VALUES
 (54, pg_temp.confere('data da suspensão gravada em milissegundos',
        (SELECT DT_SUSPENSAO = date_trunc('milliseconds', DT_SUSPENSAO) FROM Processos.PROCESSO_SUSPENSOES WHERE ID_SUSPENSAO = (SELECT susp FROM t)),
        (SELECT DT_SUSPENSAO::text FROM Processos.PROCESSO_SUSPENSOES WHERE ID_SUSPENSAO = (SELECT susp FROM t)))),
 (55, pg_temp.tenta('desfecho regravando todas as colunas, como o Java', 'ACEITOU',
        'UPDATE Processos.PROCESSO_SUSPENSOES SET DT_SUSPENSAO = date_trunc(''milliseconds'', DT_SUSPENSAO), DS_MOTIVO = DS_MOTIVO WHERE ID_SUSPENSAO = (SELECT susp FROM t); ' || pg_temp.fecha('R'))),
 (56, pg_temp.tenta('data do desfecho gravada em milissegundos', 'ACEITOU',
        pg_temp.fecha('R') || '; DO $x$BEGIN IF (SELECT DT_DESFECHO <> date_trunc(''milliseconds'', DT_DESFECHO) FROM Processos.PROCESSO_SUSPENSOES WHERE ID_SUSPENSAO = (SELECT susp FROM t)) THEN RAISE EXCEPTION ''com microssegundos''; END IF; END$x$'))
) AS x(n, r) ORDER BY n;

-- e/f) Devolução e movimento
SELECT r FROM (VALUES
 (50, pg_temp.tenta('devolver sem motivo', 'RECUSOU', 'UPDATE Processos.PROCESSO_ETAPA_RESPONSAVEIS SET DT_FIM = now(), TP_FIM = ''V'' WHERE ID_PROCESSO_ETAPA = (SELECT pb1 FROM t) AND DT_FIM IS NULL')),
 (51, pg_temp.tenta('devolver com motivo', 'ACEITOU', 'SET CONSTRAINTS ALL DEFERRED; UPDATE Processos.PROCESSO_ETAPA_RESPONSAVEIS SET DT_FIM = now(), TP_FIM = ''V'', DS_OBSERVACOES = ''Unidade errada'' WHERE ID_PROCESSO_ETAPA = (SELECT pb1 FROM t) AND DT_FIM IS NULL; UPDATE Processos.PROCESSO_ETAPAS SET ID_USUARIO_RESPONSAVEL = NULL WHERE ID_PROCESSO_ETAPA = (SELECT pb1 FROM t); SET CONSTRAINTS ALL IMMEDIATE')),
 (52, pg_temp.tenta('movimento desconhecido', 'RECUSOU', 'INSERT INTO Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS (ID_PROCESSO_ETAPA_ENCAMINHAMENTO, ID_PROCESSO, ID_PROCESSO_ETAPA_ORIGEM, ID_PROTOCOLO_ETAPA_DESTINO, NR_PASSAGEM_DESTINO, TP_MOVIMENTO, DT_INCLUSAO) SELECT gen_random_uuid(), proc, pb1, ea, 2, ''X'', now() FROM t')),
 (53, pg_temp.tenta('movimento de devolução', 'ACEITOU', 'INSERT INTO Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS (ID_PROCESSO_ETAPA_ENCAMINHAMENTO, ID_PROCESSO, ID_PROCESSO_ETAPA_ORIGEM, ID_PROTOCOLO_ETAPA_DESTINO, NR_PASSAGEM_DESTINO, TP_MOVIMENTO, DT_INCLUSAO) SELECT gen_random_uuid(), proc, pb1, ea, 2, ''V'', now() FROM t'))
) AS x(n, r) ORDER BY n;

ROLLBACK;
