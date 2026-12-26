'use client';

import { Fragment, useEffect, useRef, useState } from 'react';
import { Alert, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Radio, RadioGroup, TextField } from '@mui/material';
import { ChevronDown, LayoutTemplate, Plus, Search, Trash2 } from 'lucide-react';
import { useI18n } from '../../components/i18n/i18n.js';
import { confirmar } from '../../components/confirmacao.js';
import { executar } from '../login/autenticacao.js';
import { nomeTipo, TIPOS_DADO } from './protocolos-store.js';
import { normalizarValorExemplo, validarDefinicaoTexto } from './variavel-texto.js';
import './formulario-novo.css';
import './formulario-container.css';

function codigoDoNome(nome) {
  return nome.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '').slice(0, 100);
}

function copiarCampo(item) {
  return item ? { ...item, campo: item.campo ? { ...item.campo } : undefined } : null;
}

function itensDoFormulario(formulario) {
  return (formulario?.itens?.length ? formulario.itens : (formulario?.campos || []).map((campo, indice) =>
    ({ tipo: 'campo', idVariavel: campo.idVariavel, campo, ordem: indice + 1 }))).map((item) => ({ ...item,
    campo: item.campo ? { ...item.campo } : undefined, esquerda: copiarCampo(item.esquerda), direita: copiarCampo(item.direita) }))
    .sort((a, b) => (a.ordem || 0) - (b.ordem || 0));
}

function camposDoItem(item) {
  if (item?.tipo === 'campo') return [item];
  if (item?.tipo === 'C') return [item.esquerda, item.direita].filter(Boolean);
  return [];
}

function camposDaLista(lista) {
  return lista.flatMap(camposDoItem);
}

function acharItem(lista, id) {
  for (const item of lista) {
    if (item.idVariavel === id || item.id === id) return item;
    if (item.esquerda?.idVariavel === id) return item.esquerda;
    if (item.direita?.idVariavel === id) return item.direita;
  }
  return null;
}

function tirarCampo(lista, idVariavel) {
  let achado = null;
  const proximos = lista.flatMap((item) => {
    if (item.tipo === 'campo' && item.idVariavel === idVariavel) { achado = item; return []; }
    if (item.tipo !== 'C') return [item];
    const esquerda = item.esquerda?.idVariavel === idVariavel ? null : item.esquerda;
    const direita = item.direita?.idVariavel === idVariavel ? null : item.direita;
    if (item.esquerda?.idVariavel === idVariavel) achado = item.esquerda;
    if (item.direita?.idVariavel === idVariavel) achado = item.direita;
    return [{ ...item, esquerda, direita }];
  });
  return { lista: proximos, campo: achado };
}

function textoNoCaminho(raiz, caminho) {
  const valor = String(caminho || '').split('.').reduce((atual, parte) => atual && typeof atual === 'object' ? atual[parte] : undefined, raiz);
  return valor == null || typeof valor === 'object' ? null : String(valor);
}

function ArvoreErp({ valor, prefixo = '', aoEscolher }) {
  if (!valor || typeof valor !== 'object') return null;
  return <div className="campo-novo-arvore">{Object.entries(valor).map(([chave, item]) => {
    const caminho = prefixo ? `${prefixo}.${chave}` : chave;
    return <div key={caminho}>
      <button type="button" onClick={() => aoEscolher(caminho)}>{caminho}</button>
      {item && typeof item === 'object' && <ArvoreErp valor={item} prefixo={caminho} aoEscolher={aoEscolher} />}
    </div>;
  })}</div>;
}

function etapasDoCampo(campo, formularios, etapas) {
  return etapas.filter((etapa) => formularios.find((formulario) => formulario.id === etapa.formularioId)?.campos
    ?.some((item) => item.idVariavel === campo.id));
}

// T40/T43 (tela 48b): data automática a partir da data atual, da abertura do processo ou da conclusão de uma etapa, mais N dias corridos.
function DataAutomatica({ origem, etapas, editavel, aoMudar }) {
  const { t } = useI18n();
  const base = origem.base || 'ATUAL';
  const dias = origem.dias ?? 0;
  const comCodigo = etapas.filter((etapa) => etapa.codigo);
  const bases = [
    ['ATUAL', 'Data atual', 'O dia em que a pessoa preenche o formulário.'],
    ['ABERTURA', 'Abertura do processo', 'O dia em que o processo foi iniciado.'],
    ['CONCLUSAO', 'Conclusão de uma etapa', 'O dia em que a etapa escolhida foi concluída.'],
  ];
  const numero = Number(dias);
  const deslocamento = Number.isInteger(numero) && numero !== 0 ? ` ${numero > 0 ? '+' : '−'} ${Math.abs(numero)} ${t(Math.abs(numero) === 1 ? 'dia' : 'dias')}` : '';
  let exemplo = '';
  if (base === 'ATUAL' && Number.isInteger(numero)) {
    const data = new Date();
    data.setDate(data.getDate() + numero);
    exemplo = data.toLocaleDateString('pt-BR');
  } else if (base === 'ABERTURA') exemplo = `${t('abertura do processo')}${deslocamento}`;
  else if (base === 'CONCLUSAO') exemplo = `${t('conclusão da etapa')}${deslocamento}`;
  return <div className="campo-novo-data-auto">
    <span className="campo-novo-data-titulo">{t('A partir de')}</span>
    <div role="radiogroup" aria-label={t('Base da data')} className="campo-novo-data-bases">
      {bases.map(([valor, rotulo, ajuda]) => <label key={valor} className={base === valor ? 'marcado' : ''}>
        <input type="radio" name="base-data-automatica" checked={base === valor} disabled={!editavel}
          onChange={() => aoMudar(valor === 'CONCLUSAO' ? { base: valor } : { base: valor, etapa: undefined })} />
        <span><strong>{t(rotulo)}</strong><small>{t(ajuda)}</small>
          {valor === 'CONCLUSAO' && base === 'CONCLUSAO' && <>
            <span className="campo-novo-data-etapa">{t('Etapa')}
              <select aria-label={t('Etapa')} value={origem.etapa || ''} disabled={!editavel} onChange={(evento) => aoMudar({ etapa: evento.target.value || undefined })}>
                <option value="">{t('Esta etapa (a que preenche o campo)')}</option>
                {comCodigo.map((etapa) => <option key={etapa.id || etapa.codigo} value={etapa.codigo}>{etapa.titulo} · {etapa.codigo}</option>)}
              </select></span>
            <small>{t('Fica em branco até a etapa ser concluída.')}</small>
          </>}
        </span>
      </label>)}
    </div>
    <label className="campo-novo-data-dias">{t('Somar')}
      <input type="number" step="1" value={dias} disabled={!editavel}
        onChange={(evento) => aoMudar({ dias: evento.target.value === '' || evento.target.value === '-' ? evento.target.value : Number(evento.target.value) })} />
      {t('dias corridos')} <small>{t('(negativo para antes)')}</small></label>
    {exemplo && <small>{base === 'ATUAL' ? t('Exemplo hoje') : t('Valor')}: <strong>{exemplo}</strong></small>}
    <small className="campo-novo-data-nota">{t('No formulário de cada etapa: com Preenche, a data vem proposta e a pessoa pode trocar; com Só exibe, a data é fixa.')}</small>
  </div>;
}

// 26/12: opções da Lista e da Múltipla escolha — a lista vai se formando; embaixo, rótulo + código e "Adicionar".
function OpcoesLista({ opcoes, editavel, aoMudar }) {
  const { t } = useI18n();
  const [rotulo, setRotulo] = useState('');
  const [codigo, setCodigo] = useState('');
  const [codigoManual, setCodigoManual] = useState(false);
  const [erro, setErro] = useState('');
  const codigoFinal = codigoManual ? codigo : codigoDoNome(rotulo).slice(0, 40);
  function adicionar() {
    if (!rotulo.trim()) { setErro(t('Escreva o rótulo da opção.')); return; }
    if (!/^[A-Za-z0-9_-]{1,40}$/.test(codigoFinal)) { setErro(t('O código usa letras, números, _ ou -, sem espaços, até 40 caracteres.')); return; }
    if (opcoes.some((opcao) => opcao.codigo === codigoFinal)) { setErro(t('Já existe uma opção com este código.')); return; }
    aoMudar([...opcoes, { codigo: codigoFinal, rotulo: rotulo.trim(), ativa: true }]);
    setRotulo(''); setCodigo(''); setCodigoManual(false); setErro('');
  }
  const aoTecla = (evento) => { if (evento.key === 'Enter') { evento.preventDefault(); adicionar(); } };
  return <div className="campo-novo-regras campo-novo-opcoes">
    <strong>{t('Opções da lista')}</strong>
    {opcoes.length ? <ol className="campo-novo-opcoes-lista">
      {opcoes.map((opcao, indice) => <li key={`${opcao.codigo}-${indice}`} className={opcao.ativa === false ? 'inativa' : ''}>
        <span className="campo-novo-opcoes-rotulo">{opcao.rotulo}</span>
        <code>{opcao.codigo}</code>
        {editavel && <button type="button" aria-label={`${t('Remover opção')} ${opcao.rotulo}`} title={t('Remover opção')}
          onClick={() => aoMudar(opcoes.filter((_, i) => i !== indice))}>×</button>}
      </li>)}
    </ol> : <p className="campo-novo-aviso">{t('Nenhuma opção ainda. Escreva abaixo e clique em Adicionar (ou Enter).')}</p>}
    {editavel && <div className="campo-novo-opcoes-nova">
      <TextField label={t('Rótulo (o que a pessoa vê)')} size="small" value={rotulo} onKeyDown={aoTecla}
        onChange={(evento) => { setRotulo(evento.target.value); setErro(''); }} />
      <TextField label={t('Código')} size="small" value={codigoFinal} onKeyDown={aoTecla}
        onChange={(evento) => { setCodigo(evento.target.value); setCodigoManual(true); setErro(''); }}
        helperText={codigoManual ? ' ' : t('Gerado do rótulo')} />
      <Button variant="outlined" startIcon={<Plus size={16} />} onClick={adicionar} disabled={!rotulo.trim()}>{t('Adicionar')}</Button>
    </div>}
    {erro && <p className="campo-novo-opcoes-erro" role="alert">{erro}</p>}
  </div>;
}

// Valor de exemplo de Sim/Não (S/N), Lista (código) e Múltipla escolha (códigos separados por vírgula), como o back lê na prévia.
// Valor exemplo de Data: o back espera AAAA-MM-DD; aceita também DD/MM/AAAA já gravado.
function dataIsoDoExemplo(valor) {
  const texto = String(valor ?? '').trim();
  const br = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(texto);
  return br ? `${br[3]}-${br[2]}-${br[1]}` : texto;
}

export function opcoesDoExemplo(tipo, opcoes) {
  if (tipo === 'B') return [{ codigo: 'S', rotulo: 'Sim' }, { codigo: 'N', rotulo: 'Não' }];
  return (opcoes || []).filter((opcao) => opcao.codigo && opcao.ativa !== false);
}
export function codigosDoExemplo(tipo, valor) {
  const texto = String(valor ?? '').trim();
  if (!texto) return [];
  if (tipo === 'B') return [/^(s|sim|true)$/i.test(texto) ? 'S' : /^(n|n[aã]o|false)$/i.test(texto) ? 'N' : texto];
  if (tipo === 'C') {
    try { const lista = JSON.parse(texto); if (Array.isArray(lista)) return lista.map(String); } catch { /* lista separada por vírgulas */ }
    return texto.split(',').map((item) => item.trim()).filter(Boolean);
  }
  return [texto];
}

// T41: "Mostrar este campo" — sempre, ou quando outro campo (Sim/Não, Lista, Múltipla escolha) tem certo valor.
const OPERADORES_CONDICAO = { B: [['E', 'é'], ['N', 'não é']], O: [['E', 'é'], ['N', 'não é']], C: [['C', 'contém']] };
function CondicaoCampo({ condicao, campos, idProprio, editavel, aoMudar }) {
  const { t } = useI18n();
  const candidatos = campos.filter((campo) => campo.id !== idProprio && OPERADORES_CONDICAO[campo.tipo]);
  const regra = condicao?.regras?.[0] || null;
  const controlador = regra ? campos.find((campo) => campo.id === regra.idVariavel) : null;
  const montar = (campo, operador, valor) => {
    const opcoes = opcoesDoExemplo(campo.tipo, campo.definicao?.opcoes);
    const operadores = OPERADORES_CONDICAO[campo.tipo];
    const op = operadores.some(([codigo]) => codigo === operador) ? operador : operadores[0][0];
    const vl = opcoes.some((opcao) => opcao.codigo === valor) ? valor : opcoes[0]?.codigo || '';
    return { modo: 'T', regras: [{ idVariavel: campo.id, operador: op, valor: vl }] };
  };
  const quando = Boolean(regra);
  return <div className="formulario-novo-grupo formulario-novo-condicao"><h4>{t('Mostrar este campo')}</h4>
    <RadioGroup value={quando ? 'Q' : 'S'} onChange={(evento) => {
      if (evento.target.value === 'S') aoMudar(null);
      else if (candidatos.length) aoMudar(montar(candidatos[0]));
    }}>
      <FormControlLabel value="S" control={<Radio size="small" disabled={!editavel} />} label={t('Sempre')} />
      <FormControlLabel value="Q" control={<Radio size="small" disabled={!editavel || !candidatos.length} />} label={t('Somente quando…')} />
    </RadioGroup>
    {!candidatos.length && <p>{t('Para usar uma condição, o protocolo precisa de um campo Sim/Não, Lista ou Múltipla escolha.')}</p>}
    {quando && <div className="formulario-novo-condicao-regra">
      <TextField select size="small" label={t('Campo')} value={controlador ? regra.idVariavel : ''} disabled={!editavel} fullWidth
        onChange={(evento) => { const campo = candidatos.find((item) => item.id === evento.target.value); if (campo) aoMudar(montar(campo)); }}>
        {candidatos.map((campo) => <MenuItem key={campo.id} value={campo.id}>{campo.nome}</MenuItem>)}
      </TextField>
      {controlador && <div className="formulario-novo-condicao-linha">
        <TextField select size="small" label={t('Condição')} value={regra.operador} disabled={!editavel}
          onChange={(evento) => aoMudar(montar(controlador, evento.target.value, regra.valor))}>
          {OPERADORES_CONDICAO[controlador.tipo].map(([codigo, rotulo]) => <MenuItem key={codigo} value={codigo}>{t(rotulo)}</MenuItem>)}
        </TextField>
        <TextField select size="small" label={t('Valor')} value={regra.valor} disabled={!editavel} fullWidth
          onChange={(evento) => aoMudar(montar(controlador, regra.operador, evento.target.value))}>
          {opcoesDoExemplo(controlador.tipo, controlador.definicao?.opcoes).map((opcao) => <MenuItem key={opcao.codigo} value={opcao.codigo}>{opcao.rotulo}</MenuItem>)}
        </TextField>
      </div>}
      {!controlador && <Alert severity="warning">{t('O campo da condição não existe mais. Escolha outro.')}</Alert>}
      <p>{t('Escondido, o campo não é exigido e o valor digitado é apagado ao gravar.')}</p>
    </div>}
  </div>;
}

function ValorExemploOpcoes({ tipo, valor, opcoes, editavel, aoMudar }) {
  const { t } = useI18n();
  const disponiveis = opcoesDoExemplo(tipo, opcoes);
  const marcados = codigosDoExemplo(tipo, valor);
  if (tipo === 'C') return <div className="campo-novo-regras"><strong>{t('Valor exemplo')}</strong>
    {disponiveis.length ? <div className="campo-novo-exemplo-marcas">{disponiveis.map((opcao) => <FormControlLabel key={opcao.codigo} label={opcao.rotulo}
      control={<Checkbox size="small" checked={marcados.includes(opcao.codigo)} disabled={!editavel}
        onChange={(evento) => aoMudar((evento.target.checked ? [...marcados, opcao.codigo] : marcados.filter((item) => item !== opcao.codigo)).join(','))} />} />)}</div>
      : <p className="campo-novo-aviso">{t('Cadastre as opções acima para escolher o exemplo.')}</p>}
  </div>;
  return <TextField select label={t('Valor exemplo')} value={disponiveis.some((opcao) => opcao.codigo === marcados[0]) ? marcados[0] : ''} disabled={!editavel || (tipo === 'O' && !disponiveis.length)} fullWidth
    helperText={tipo === 'O' && !disponiveis.length ? t('Cadastre as opções acima para escolher o exemplo.') : t('Só para ver a prévia do documento.')}
    onChange={(evento) => aoMudar(evento.target.value)}>
    <MenuItem value=""><em>{t('Sem exemplo')}</em></MenuItem>
    {disponiveis.map((opcao) => <MenuItem key={opcao.codigo} value={opcao.codigo}>{opcao.rotulo}</MenuItem>)}
  </TextField>;
}

export function CampoDialogNovo(props) {
  if (!props.aberto) return null;
  return <CampoDialogConteudo key={props.campo?.id || 'novo'} {...props} />;
}

function CampoDialogConteudo({ campo, campos, idProtocolo, aberto, editavel = true, etapas = [], aoFechar, aoSalvar }) {
  const { t } = useI18n();
  const [nome, setNome] = useState(campo?.nome || '');
  const [tipo, setTipo] = useState(campo?.tipo || 'S');
  const [codigo, setCodigo] = useState(campo?.codigo || '');
  const [descricao, setDescricao] = useState(campo?.descricao || '');
  const [definicao, setDefinicao] = useState(campo?.definicao || {});
  const [avancado, setAvancado] = useState(Boolean(campo));
  const [erro, setErro] = useState('');
  const [salvando, setSalvando] = useState(false);
  const [chaveTeste, setChaveTeste] = useState('');
  const [testeErp, setTesteErp] = useState(null);
  const [testandoErp, setTestandoErp] = useState(false);
  const [fechado, setFechado] = useState(false);

  const similares = !campo && nome.trim().length >= 3 ? campos.filter((item) => item.nome.toLocaleLowerCase().includes(nome.trim().toLocaleLowerCase())
    || nome.trim().toLocaleLowerCase().includes(item.nome.toLocaleLowerCase())).slice(0, 4) : [];
  const codigoFinal = codigo || codigoDoNome(nome);
  function mudarTexto(chave, valor) { setDefinicao((atual) => ({ ...atual, texto: { ...atual.texto, [chave]: valor } })); }

  async function testarErp() {
    const consulta = definicao.erp?.consulta?.trim() || '';
    const campoChave = campos.find((item) => item.id === definicao.erp?.idVariavelChave);
    if (!/^[A-Za-z][A-Za-z0-9_.-]{0,99}$/.test(consulta) || !campoChave) {
      setTesteErp({ erro: t('Informe a consulta e o campo com a chave antes de testar.') });
      return;
    }
    setTestandoErp(true);
    setTesteErp(null);
    try {
      const resposta = await executar('TESTAR_GET_DATA', { idProtocolo, codigo: consulta, parametros: { [campoChave.codigo]: chaveTeste.trim() } });
      if (resposta?.status === false) setTesteErp({ erro: t('Não encontrado no ERP') });
      else setTesteErp({ dados: resposta?.dados || {}, validade: resposta?.validadeCacheEm || '' });
    } catch (falha) {
      setTesteErp({ erro: falha.codigo === 'ACESSO_NEGADO' ? t('O teste da consulta pede o papel de desenvolvedor.') : falha.message });
    } finally { setTestandoErp(false); }
  }

  async function salvar() {
    if (!nome.trim() || !codigoFinal || campos.some((item) => item.id !== campo?.id && item.codigo === codigoFinal)) {
      setErro(t('Informe um nome e um código técnico único.')); return;
    }
    const preparada = { ...definicao };
    if (tipo === 'S') {
      preparada.texto ||= {};
      const falha = validarDefinicaoTexto(preparada.texto);
      if (falha) { setErro(t(falha)); return; }
    } else delete preparada.texto;
    if (['O', 'C'].includes(tipo)) {
      const codigos = new Set();
      for (const opcao of preparada.opcoes || []) {
        if (!/^[A-Za-z0-9_-]{1,40}$/.test(opcao.codigo || '') || !opcao.rotulo?.trim() || codigos.has(opcao.codigo)) {
          setErro(t('Cada opção precisa de código único e rótulo.')); return;
        }
        codigos.add(opcao.codigo);
      }
    }
    if (tipo !== 'D' || preparada.erp) delete preparada.origem;
    if (preparada.origem) {
      const dias = Number(preparada.origem.dias ?? 0);
      if (!Number.isInteger(dias)) { setErro(t('Informe os dias como número inteiro (negativo para antes).')); return; }
      preparada.origem = { tipo: 'dataAutomatica', base: preparada.origem.base || 'ATUAL', dias,
        ...(preparada.origem.base === 'CONCLUSAO' && preparada.origem.etapa ? { etapa: preparada.origem.etapa } : {}) };
    }
    if (preparada.erp) {
      const consulta = preparada.erp.consulta?.trim() || '';
      const caminho = preparada.erp.caminho?.trim() || '';
      const campoChave = campos.find((item) => item.id === preparada.erp.idVariavelChave);
      if (!/^[A-Za-z][A-Za-z0-9_.-]{0,99}$/.test(consulta) || !campoChave || campoChave.id === campo?.id || !/^[A-Za-z0-9_]+(\.[A-Za-z0-9_]+)*$/.test(caminho)) {
        setErro(t('Informe a consulta, outro campo como chave e o dado da resposta.')); return;
      }
      preparada.erp = { consulta, idVariavelChave: campoChave.id, caminho };
    }
    if (preparada.valorExemplo !== undefined) {
      const exemplo = normalizarValorExemplo(preparada.valorExemplo, preparada, tipo);
      if (exemplo.erro) { setErro(t(exemplo.erro)); return; }
      preparada.valorExemplo = exemplo.valor;
      if (tipo === 'D' && preparada.valorExemplo) {
        preparada.valorExemplo = dataIsoDoExemplo(preparada.valorExemplo);
        if (!/^\d{4}-\d{2}-\d{2}$/.test(preparada.valorExemplo)) { setErro(t('Informe uma data válida como exemplo.')); return; }
      }
    }
    setSalvando(true); setErro('');
    try {
      const resposta = await executar('SALVAR_VARIAVEL_PROTOCOLO', { idProtocolo, idVariavel: campo?.id || null,
        nome: nome.trim(), codigo: codigoFinal, tipo, descricao: descricao.trim(), definicao: preparada });
      setFechado(true);
      aoFechar();
      void Promise.resolve(aoSalvar?.({ ...resposta, nome: nome.trim(), codigo: codigoFinal, tipo, descricao: descricao.trim(), definicao: preparada })).catch(() => {});
    } catch (falha) { setErro(falha.message || t('Não foi possível salvar o campo.')); }
    finally { setSalvando(false); }
  }

  return <Dialog open={aberto && !fechado} onClose={aoFechar} fullWidth maxWidth="sm" className="campo-novo-dialogo">
    <DialogTitle>{t(campo ? 'Editar campo' : 'Novo campo')}</DialogTitle>
    <DialogContent className="campo-novo-conteudo">
      {erro && <Alert severity="error">{erro}</Alert>}
      <TextField label={t('Nome apresentado')} value={nome} onChange={(evento) => setNome(evento.target.value)} fullWidth required disabled={!editavel} inputProps={{ maxLength: 255 }} />
      {similares.length > 0 && <div className="campo-novo-similares"><strong>{t('Campos parecidos já existentes')}</strong>
        {similares.map((item) => <button key={item.id} type="button" onClick={() => { aoSalvar?.({ idVariavel: item.id, usar: true }); aoFechar(); }}>
          {item.nome} <small>{item.codigo} · {t('Usar este campo')}</small></button>)}
        <small>{t('Se for outro dado, continue para criar campo novo.')}</small></div>}
      <TextField select label={t('Tipo de resposta')} value={tipo} onChange={(evento) => setTipo(evento.target.value)} disabled={!editavel || Boolean(campo?.publicada)} fullWidth>
        {TIPOS_DADO.map(([valor, nomeTipoDado]) => <MenuItem key={valor} value={valor}>{t(nomeTipoDado)}</MenuItem>)}
      </TextField>
      <TextField label={t('Descrição para quem monta o Protocolo')} value={descricao} onChange={(evento) => setDescricao(evento.target.value)} multiline minRows={2} fullWidth disabled={!editavel} />
      {tipo === 'S' && <div className="campo-novo-regras"><strong>{t('Regras de preenchimento')}</strong>
        <div><TextField label={t('Tamanho mínimo')} type="number" value={definicao.texto?.tamanhoMinimo ?? ''} disabled={!editavel} onChange={(evento) => mudarTexto('tamanhoMinimo', evento.target.value ? Number(evento.target.value) : 0)} />
          <TextField label={t('Tamanho máximo')} type="number" value={definicao.texto?.tamanhoMaximo ?? ''} disabled={!editavel} onChange={(evento) => mudarTexto('tamanhoMaximo', evento.target.value ? Number(evento.target.value) : 0)} /></div>
        <TextField label={t('Máscara')} value={definicao.texto?.mascara || ''} disabled={!editavel} onChange={(evento) => mudarTexto('mascara', evento.target.value)} fullWidth />
        <FormControlLabel control={<Checkbox checked={Boolean(definicao.texto?.preencherZerosEsquerda)} disabled={!editavel} onChange={(evento) => mudarTexto('preencherZerosEsquerda', evento.target.checked)} />}
          label={t('Completar com zeros à esquerda')} />
        <TextField label={t('Expressão regular')} value={definicao.texto?.regex || ''} disabled={!editavel} onChange={(evento) => mudarTexto('regex', evento.target.value)} fullWidth />
      </div>}
      {['O', 'C'].includes(tipo) && <OpcoesLista opcoes={definicao.opcoes || []} editavel={editavel}
        aoMudar={(opcoes) => setDefinicao((atual) => ({ ...atual, opcoes }))} />}
      {/* 26/12: valor de exemplo com o controle do tipo — Sim/Não e Lista escolhem; Múltipla escolha marca. */}
      {['B', 'O', 'C'].includes(tipo) ? <ValorExemploOpcoes tipo={tipo} valor={definicao.valorExemplo ?? ''} opcoes={definicao.opcoes || []} editavel={editavel}
        aoMudar={(valorExemplo) => setDefinicao((atual) => ({ ...atual, valorExemplo }))} />
        : tipo === 'D' ? <TextField type="date" label={t('Valor exemplo')} value={dataIsoDoExemplo(definicao.valorExemplo)} disabled={!editavel} InputLabelProps={{ shrink: true }}
          onChange={(evento) => setDefinicao((atual) => ({ ...atual, valorExemplo: evento.target.value }))} fullWidth />
        : <TextField label={t('Valor exemplo')} value={definicao.valorExemplo ?? ''} disabled={!editavel} onChange={(evento) => setDefinicao((atual) => ({ ...atual, valorExemplo: evento.target.value }))} fullWidth />}
      <div className="campo-novo-regras"><strong>{t('De onde vem o valor')}</strong>
        <RadioGroup value={definicao.erp ? 'erp' : (tipo === 'D' && definicao.origem?.tipo === 'dataAutomatica' ? 'auto' : 'digita')} onChange={(evento) => setDefinicao((atual) => {
          const seguinte = { ...atual };
          if (evento.target.value === 'digita') { delete seguinte.erp; delete seguinte.origem; return seguinte; }
          if (evento.target.value === 'auto') { delete seguinte.erp; seguinte.origem = atual.origem || { tipo: 'dataAutomatica', base: 'ATUAL', dias: 0 }; return seguinte; }
          delete seguinte.origem;
          return { ...seguinte, erp: atual.erp || { consulta: '', idVariavelChave: '', caminho: '' } };
        })}>
          <FormControlLabel value="digita" control={<Radio disabled={!editavel} />} label={t('Quem executa a etapa digita')} />
          {tipo === 'D' && <FormControlLabel value="auto" control={<Radio disabled={!editavel} />} label={t('Data automática')} />}
          <FormControlLabel value="erp" control={<Radio disabled={!editavel} />} label={t('Preenchido pelo ERP')} />
        </RadioGroup>
        {tipo === 'D' && !definicao.erp && definicao.origem?.tipo === 'dataAutomatica' && <DataAutomatica origem={definicao.origem} etapas={etapas} editavel={editavel}
          aoMudar={(mudanca) => setDefinicao((atual) => ({ ...atual, origem: { ...atual.origem, ...mudanca } }))} />}
        {definicao.erp && <>
          <TextField label={t('Consulta')} value={definicao.erp.consulta || ''} disabled={!editavel} fullWidth
            onChange={(evento) => setDefinicao((atual) => ({ ...atual, erp: { ...atual.erp, consulta: evento.target.value } }))} />
          <TextField select label={t('Campo com a chave')} value={definicao.erp.idVariavelChave || ''} disabled={!editavel} fullWidth
            onChange={(evento) => setDefinicao((atual) => ({ ...atual, erp: { ...atual.erp, idVariavelChave: evento.target.value } }))}>
            {campos.filter((item) => item.id !== campo?.id).map((item) => <MenuItem key={item.id} value={item.id}>{item.nome}</MenuItem>)}
          </TextField>
          <TextField label={t('Dado da resposta')} value={definicao.erp.caminho || ''} disabled={!editavel} fullWidth
            helperText={t('Use ponto para um dado dentro de outro, como lotacao.cidade.')}
            onChange={(evento) => setDefinicao((atual) => ({ ...atual, erp: { ...atual.erp, caminho: evento.target.value } }))} />
          <div className="campo-novo-opcao">
            <TextField label={t('Chave para o teste')} value={chaveTeste} disabled={!editavel || testandoErp} onChange={(evento) => setChaveTeste(evento.target.value)} />
            <Button variant="outlined" disabled={!editavel || testandoErp || !chaveTeste.trim()} onClick={testarErp}>{t('Testar com a chave')}</Button>
          </div>
          {testeErp?.erro && <Alert severity="warning">{testeErp.erro}</Alert>}
          {testeErp?.dados && <ArvoreErp valor={testeErp.dados} aoEscolher={(caminho) => setDefinicao((atual) => ({ ...atual, erp: { ...atual.erp, caminho } }))} />}
          {testeErp?.dados && <p className="campo-novo-aviso">{t('Resultado')}: {textoNoCaminho(testeErp.dados, definicao.erp.caminho) ?? t('Escolha um dado da resposta.')}
            {testeErp.validade ? ` · ${t('Validade')}: ${testeErp.validade}` : ''}</p>}
        </>}
      </div>
      <button type="button" className="campo-novo-avancado" onClick={() => setAvancado((atual) => !atual)}>{t('Avançado')} {avancado ? '⌃' : '⌄'}</button>
      {avancado && <TextField label={t('Código técnico')} value={codigoFinal} onChange={(evento) => setCodigo(evento.target.value)} fullWidth
        helperText={campo?.publicada ? t('O código técnico não pode ser alterado após a publicação.') : t('Gerado automaticamente a partir do nome.')} disabled={!editavel || Boolean(campo?.publicada)} />}
      {campo && <p className="campo-novo-aviso">{t('Alterações na definição aparecem em todos os formulários que usam este campo.')}</p>}
    </DialogContent>
    <DialogActions><Button onClick={aoFechar} disabled={salvando}>{t('Cancelar')}</Button>
      {editavel && <Button type="button" variant="contained" onClick={salvar} disabled={salvando || !nome.trim()}>{t('Salvar campo')}</Button>}</DialogActions>
  </Dialog>;
}

export function BibliotecaCamposNovo({ dados, fluxo, idProtocolo, editavel, aoAtualizar, aoAbrirFormulario }) {
  const { t } = useI18n();
  const [filtro, setFiltro] = useState('todos');
  const [busca, setBusca] = useState('');
  const [campoAberto, setCampoAberto] = useState(null);
  const [novoCampo, setNovoCampo] = useState(false);
  const campos = dados?.variaveis || [];
  const formularios = dados?.formularios || [];
  const etapas = fluxo?.etapas || [];
  function referencias(campo) {
    const forms = formularios.filter((formulario) => formulario.campos?.some((item) => item.idVariavel === campo.id));
    const decisoes = (fluxo?.ligacoes || []).filter((ligacao) => ligacao.tipo === 'T' && ligacao.teste?.includes(campo.codigo));
    const modelos = (dados?.documentos || []).filter((documento) => documento.campos?.some((item) => item.idVariavel === campo.id)
      || documento.partes?.some((parte) => parte.html?.includes(`{{${campo.codigo}}}`)));
    return { forms, decisoes, modelos };
  }
  const filtrados = campos.filter((campo) => {
    const usados = referencias(campo);
    const emUso = usados.forms.length + usados.decisoes.length + usados.modelos.length > 0;
    const preenchido = usados.forms.some((formulario) => formulario.campos.some((item) => item.idVariavel === campo.id && item.acesso === 'E'));
    return (filtro === 'todos' || filtro === 'nao-preenchidos' && emUso && !preenchido || filtro === 'nao-usados' && !emUso)
      && `${campo.nome} ${campo.codigo}`.toLocaleLowerCase().includes(busca.toLocaleLowerCase());
  });
  return <section className="biblioteca-nova"><header><div><h2>{t('Campos')}</h2><p>{t('Informações que o Processo utiliza nos formulários e documentos.')}</p></div>
    {editavel && <Button variant="contained" startIcon={<Plus size={16} />} onClick={() => setNovoCampo(true)}>{t('Novo campo')}</Button>}</header>
    <div className="biblioteca-nova-filtros"><TextField size="small" placeholder={t('Buscar por nome ou código')} value={busca} onChange={(evento) => setBusca(evento.target.value)}
      InputProps={{ startAdornment: <Search size={16} /> }} />
      {[['todos', 'Todos'], ['nao-preenchidos', 'Nunca preenchidos'], ['nao-usados', 'Não usados']].map(([id, nome]) =>
        <button key={id} type="button" aria-pressed={filtro === id} onClick={() => setFiltro(id)}>{t(nome)}</button>)}</div>
    <div className="biblioteca-nova-tabela"><div className="biblioteca-nova-cabecalho"><span>{t('Campo')}</span><span>{t('Tipo')}</span><span>{t('Preenchido em')}</span><span>{t('Usado em')}</span><span>{t('Situação')}</span></div>
      {filtrados.map((campo) => {
        const usados = referencias(campo);
        const preenchido = etapasDoCampo(campo, usados.forms.filter((formulario) => formulario.campos.some((item) => item.idVariavel === campo.id && item.acesso === 'E')), etapas);
        return <div className="biblioteca-nova-linha" key={campo.id}>
          <button type="button" onClick={() => setCampoAberto(campo)}><strong>{campo.nome}</strong><small>{campo.codigo}</small></button>
          <span>{t(nomeTipo(campo.tipo))}</span><span>{preenchido.length ? preenchido.map((etapa) => etapa.titulo).join(', ') : '—'}</span>
          <span>{usados.forms.map((formulario) => <button key={formulario.id} type="button" onClick={() => aoAbrirFormulario(formulario.id)}>{formulario.titulo}</button>)}
            {usados.decisoes.map((ligacao) => <small key={ligacao.id}>{t('Decisão')} · {etapas.find((etapa) => etapa.id === ligacao.origem)?.titulo || '—'}</small>)}
            {usados.modelos.map((modelo) => <small key={modelo.id}>{t('Modelo')} · {modelo.titulo}</small>)}
            {!usados.forms.length && !usados.decisoes.length && !usados.modelos.length && '—'}</span>
          <span>{usados.forms.length + usados.decisoes.length + usados.modelos.length ? t('Em uso') : t('Não usado')}</span>
        </div>;
      })}
      {!filtrados.length && <p className="biblioteca-nova-vazio">{t('Nenhum campo encontrado.')}</p>}
    </div>
    <CampoDialogNovo campo={campoAberto} campos={campos} idProtocolo={idProtocolo} editavel={editavel} etapas={etapas} aberto={Boolean(campoAberto || novoCampo)}
      aoFechar={() => { setCampoAberto(null); setNovoCampo(false); }} aoSalvar={aoAtualizar} />
  </section>;
}

export function BibliotecaFormulariosNovo({ dados, fluxo, idProtocolo, editavel, aoAbrirFormulario, aoSelecionarEtapa, aoAtualizar }) {
  const { t } = useI18n();
  const [excluindo, setExcluindo] = useState(false);
  const [erro, setErro] = useState('');
  const formularios = dados?.formularios || [];
  const etapas = fluxo?.etapas || [];
  const semEtapa = formularios.filter((formulario) => !etapas.some((etapa) => etapa.formularioId === formulario.id));

  async function excluir(idFormulario, mensagem) {
    if (!editavel || excluindo) return;
    if (!await confirmar({ titulo: t('Excluir formulário'), mensagem, textoConfirmar: t('Excluir'), perigo: true })) return;
    setExcluindo(true);
    setErro('');
    try {
      await executar('EXCLUIR_FORMULARIOS_PROTOCOLO', idFormulario ? { idProtocolo, idFormulario } : { idProtocolo });
      await aoAtualizar?.();
    } catch (falha) {
      setErro(falha.codigo === 'FORMULARIO_EM_USO' ? t('Em uso numa etapa: exclua a etapa ou troque o formulário dela antes.') : falha.message);
    } finally { setExcluindo(false); }
  }

  return <section className="biblioteca-nova"><header><div><h2>{t('Formulários')}</h2>
    <p>{t('Cada etapa do fluxo tem o seu formulário. Os campos são compartilhados; a montagem de cada tela é própria da etapa.')}</p></div></header>
    {erro && <Alert severity="error">{erro}</Alert>}
    {editavel && semEtapa.length > 0 && <div className="biblioteca-formularios-sobras">
      <p>{semEtapa.length} {semEtapa.length === 1 ? t('formulário não está em nenhuma etapa.') : t('formulários não estão em nenhuma etapa.')} {t('Sobraram de etapas excluídas. Podem ser excluídos sem afetar o fluxo.')}</p>
      <Button variant="outlined" color="error" disabled={excluindo} onClick={() => excluir(null,
        t('Excluir os formulários que não estão em nenhuma etapa? Os campos continuam no protocolo.'))}>{t('Excluir os')} {semEtapa.length} {t('sem etapa…')}</Button>
    </div>}
    <div className="biblioteca-formularios-grade">{formularios.map((formulario) => {
      const usadas = etapas.filter((item) => item.formularioId === formulario.id);
      const etapa = usadas[0];
      const itens = itensDoFormulario(formulario);
      return <article key={formulario.id}><LayoutTemplate size={22} />
        {!usadas.length && <span className="biblioteca-formularios-aviso">{t('Sem etapa')}</span>}
        <strong>{formulario.titulo}</strong>
        <small>{usadas.length ? `${t('Etapa')}: ${usadas.map((item) => item.titulo).join(', ')}` : t('Sem etapa')}</small>
        <p>{formulario.campos?.length || 0} {t('campos')} · {itens.length - (formulario.campos?.length || 0)} {t('itens visuais')}</p>
        {!formulario.campos?.length && <span className="biblioteca-formularios-aviso">{t('Sem campos')}</span>}
        <div><Button size="small" variant="contained" onClick={() => aoAbrirFormulario(formulario.id)}>{t('Abrir')}</Button>
          {etapa && <Button size="small" onClick={() => aoSelecionarEtapa(etapa.id)}>{t('Ver no fluxo')}</Button>}
          {editavel && (usadas.length
            ? <Button size="small" disabled>{t('Excluir')}</Button>
            : <Button size="small" color="error" disabled={excluindo} onClick={() => excluir(formulario.id,
              `${t('Excluir o formulário')} ${formulario.titulo}? ${t('Os campos continuam no protocolo.')}`)}>{t('Excluir')}</Button>)}
        </div>
        {editavel && usadas.length > 0 && <small>{t('Em uso numa etapa: exclua a etapa ou troque o formulário dela antes.')}</small>}
      </article>;
    })}</div>
  </section>;
}

function blocosDoFormulario(itens) {
  const grupos = [];
  let atual = { secao: null, itens: [] };
  itens.forEach((item) => {
    if (item.tipo === 'S') {
      if (atual.secao || atual.itens.length) grupos.push(atual);
      atual = { secao: item, itens: [] };
    } else atual.itens.push(item);
  });
  if (atual.secao || atual.itens.length || !grupos.length) grupos.push(atual);
  return grupos;
}

function indiceDoItem(itens, item) {
  return itens.findIndex((entrada) => (entrada.idVariavel || entrada.id) === (item.idVariavel || item.id));
}

function painelAntes(lista, indice) {
  for (let i = 0; i < indice; i += 1) if (lista[i].tipo === 'S') return true;
  return false;
}

function bordaDePainel(lista, indice) {
  if (indice === lista.length) return true;
  return lista[indice]?.tipo === 'S' && painelAntes(lista, indice);
}

function fimDoPainel(lista, secao) {
  const inicio = indiceDoItem(lista, secao);
  if (inicio < 0) return lista.length;
  let fim = inicio + 1;
  while (fim < lista.length && lista[fim].tipo !== 'S') fim += 1;
  return fim;
}

export function itensDaApi(lista) {
  return lista.map((item) => {
    if (item.tipo === 'campo') return { tipo: 'campo', idVariavel: item.idVariavel, campo: item.campo };
    if (item.tipo === 'H') return { tipo: 'T', conteudo: item.conteudo || '', titulo: '' };
    if (item.tipo === 'S') return { tipo: 'S', titulo: item.titulo || '', conteudo: '' };
    if (item.tipo === 'T') return { tipo: 'T', titulo: '', conteudo: item.conteudo || '' };
    if (item.tipo === 'D') return { tipo: 'D', titulo: '', conteudo: '' };
    if (item.tipo === 'C') return { tipo: 'C', divisao: String(item.divisao || '2'), campos: [['E', item.esquerda], ['D', item.direita]]
      .filter(([, lado]) => lado).map(([lado, campo]) => ({ lado, idVariavel: campo.idVariavel, campo: campo.campo })) };
    return item;
  });
}

function colunasContainer(divisao) {
  if (divisao === '1') return '1fr 2fr';
  if (divisao === '3') return '2fr 1fr';
  return '1fr 1fr';
}

function mencionaCodigo(texto, codigo) {
  if (!texto || !codigo) return false;
  const escapado = codigo.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  return new RegExp(`(^|[^A-Za-z0-9_])${escapado}([^A-Za-z0-9_]|$)`).test(texto);
}

export function EditorFormularioNovo({ dados, fluxo, idProtocolo, idFormulario, editavel, aoVoltar, aoAtualizar, aoFormularioGravado }) {
  const { t } = useI18n();
  const formulario = dados?.formularios?.find((item) => item.id === idFormulario);
  const etapa = fluxo?.etapas?.find((item) => item.formularioId === idFormulario);
  const [camposNovos, setCamposNovos] = useState([]);
  const campos = [...(dados?.variaveis || []), ...camposNovos.filter((item) => !(dados?.variaveis || []).some((campo) => campo.id === item.id))];
  const [itens, setItens] = useState(() => itensDoFormulario(formulario));
  const [tituloFormulario, setTituloFormulario] = useState(formulario?.titulo || '');
  const [descricaoFormulario, setDescricaoFormulario] = useState(formulario?.descricao || '');
  const [selecionado, setSelecionado] = useState(null);
  const [modo, setModo] = useState('editar');
  const [celular, setCelular] = useState(false);
  const [novoCampo, setNovoCampo] = useState(false);
  const [campoDefinicao, setCampoDefinicao] = useState(null);
  const [arrastandoPainel, setArrastandoPainel] = useState(false);
  const [linhaInsercao, setLinhaInsercao] = useState(null);
  const [ladoInsercao, setLadoInsercao] = useState(null);
  const arrasteRef = useRef('');
  const linhaRef = useRef(null);
  const campoArrasteRef = useRef('');
  const [recolhidas, setRecolhidas] = useState([]);
  const [erro, setErro] = useState('');
  const [salvando, setSalvando] = useState(false);
  const salvandoRef = useRef(false);
  const pendenteRef = useRef(null);
  const itensRef = useRef(itens);
  const gravadoRef = useRef({ lista: itens, titulo: tituloFormulario, descricao: descricaoFormulario });

  useEffect(() => {
    if (!editavel || modo !== 'editar') return;
    function tecla(evento) {
      if (evento.key !== 'Escape') return;
      if (novoCampo || campoDefinicao) return;
      setSelecionado(null);
    }
    window.addEventListener('keydown', tecla);
    return () => window.removeEventListener('keydown', tecla);
  }, [editavel, modo, novoCampo, campoDefinicao]);

  if (!formulario) return <p>{t('Formulário não encontrado.')}</p>;
  const ids = new Set(camposDaLista(itens).map((item) => item.idVariavel));
  const disponiveis = campos.filter((campo) => !ids.has(campo.id));
  const anteriores = new Set();
  const pendentes = etapa ? [etapa.id] : [];
  while (pendentes.length) {
    const destino = pendentes.pop();
    for (const ligacao of fluxo?.ligacoes || []) {
      if (ligacao.destino !== destino || anteriores.has(ligacao.origem) || ligacao.origem === etapa?.id) continue;
      anteriores.add(ligacao.origem);
      pendentes.push(ligacao.origem);
    }
  }
  const jaPreenchidos = new Set((fluxo?.etapas || []).filter((item) => anteriores.has(item.id) && item.formularioId)
    .flatMap((item) => dados.formularios.find((form) => form.id === item.formularioId)?.campos?.filter((campo) => campo.acesso === 'E').map((campo) => campo.idVariavel) || []));
  const atual = acharItem(itens, selecionado);
  const variavelAtual = atual?.tipo === 'campo' ? campos.find((campo) => campo.id === atual.idVariavel) : null;

  function restaurarGravado() {
    itensRef.current = gravadoRef.current.lista;
    setItens(gravadoRef.current.lista);
    setTituloFormulario(gravadoRef.current.titulo);
    setDescricaoFormulario(gravadoRef.current.descricao);
  }
  async function persistir(proximos, meta = {}) {
    if (!editavel) return;
    const lista = proximos || itensRef.current;
    const tituloSalvo = meta.titulo ?? tituloFormulario;
    const descricaoSalva = meta.descricao ?? descricaoFormulario;
    if (!String(tituloSalvo || '').trim()) { setErro(t('Informe um título de formulário.')); setTituloFormulario(gravadoRef.current.titulo); return; }
    if (lista.some((item) => (item.tipo === 'S' && !String(item.titulo || '').trim()) || ((item.tipo === 'T' || item.tipo === 'H') && !String(item.conteudo || '').trim()))) {
      setErro(t('Preencha o texto do item visual.'));
      restaurarGravado();
      return;
    }
    itensRef.current = lista;
    setItens(lista);
    if (salvandoRef.current) { pendenteRef.current = { lista, titulo: tituloSalvo, descricao: descricaoSalva }; return; }
    salvandoRef.current = true;
    setSalvando(true); setErro('');
    try {
      let pedido = { lista, titulo: tituloSalvo, descricao: descricaoSalva };
      while (pedido) {
        await executar('SALVAR_FORMULARIO_PROTOCOLO', { idProtocolo, idFormulario, titulo: pedido.titulo,
          descricao: pedido.descricao, campos: [], itens: itensDaApi(pedido.lista) });
        gravadoRef.current = pedido;
        aoFormularioGravado?.({ titulo: pedido.titulo, descricao: pedido.descricao, itens: itensDaApi(pedido.lista) });
        pedido = pendenteRef.current;
        pendenteRef.current = null;
      }
    } catch (falha) { pendenteRef.current = null; setErro(falha.message); restaurarGravado(); }
    finally { salvandoRef.current = false; setSalvando(false); }
  }
  function marcarArraste(tipo) {
    arrasteRef.current = tipo;
    setArrastandoPainel(tipo === 'painel');
  }
  function limparArraste() {
    arrasteRef.current = '';
    campoArrasteRef.current = '';
    linhaRef.current = null;
    setArrastandoPainel(false);
    setLinhaInsercao(null);
    setLadoInsercao(null);
  }
  function marcarLinha(indice) {
    const atualLinha = linhaRef.current;
    const igual = indice && typeof indice === 'object'
      ? atualLinha && atualLinha.id === indice.id && atualLinha.lado === indice.lado
      : atualLinha === indice;
    if (igual) return;
    linhaRef.current = indice;
    setLinhaInsercao(typeof indice === 'number' ? indice : null);
    setLadoInsercao(indice && typeof indice === 'object' ? indice : null);
  }
  function ladoContainerDisponivel(container, lado) {
    const ocupado = lado === 'D' ? container.direita : container.esquerda;
    return !ocupado || ocupado.idVariavel === campoArrasteRef.current;
  }
  function sobreLadoContainer(evento, container, lado) {
    if (arrasteRef.current !== 'campo') return;
    evento.preventDefault();
    evento.stopPropagation();
    if (ladoContainerDisponivel(container, lado)) marcarLinha({ id: container.id, lado });
    else marcarLinha(null);
  }
  function destinoDoCampo(evento) {
    const lista = itensRef.current;
    const meio = arrasteRef.current !== 'interno' ? evento.target.closest?.('[data-lado][data-container]') : null;
    if (meio) {
      const container = lista.find((item) => item.tipo === 'C' && item.id === meio.dataset.container);
      if (container && ladoContainerDisponivel(container, meio.dataset.lado)) return { id: container.id, lado: meio.dataset.lado };
      return null;
    }
    const cartao = evento.currentTarget.closest('.formulario-novo-cartao');
    if (!cartao?.dataset.secao) return null;
    const secao = lista.find((item) => item.tipo === 'S' && item.id === cartao.dataset.secao);
    if (!secao) return null;
    const fim = fimDoPainel(lista, secao);
    if (!painelAntes(lista, fim)) return null;
    const y = evento.clientY;
    for (const alvo of cartao.querySelectorAll(':scope > [data-indice], :scope > .formulario-novo-container')) {
      const rect = alvo.getBoundingClientRect();
      if (y < rect.top + rect.height / 2) return Number(alvo.dataset.indice);
    }
    return fim;
  }
  function campoNovo(campo) {
    return { tipo: 'campo', idVariavel: campo.id, campo: { idVariavel: campo.id, acesso: jaPreenchidos.has(campo.id) ? 'L' : 'E',
      obrigatorio: false, apresentacao: '1', nomeAlternativo: '', textoAjuda: '', scriptAoEntrar: '', scriptAoMudar: '', scriptAoSair: '' } };
  }
  function colocarCampo(campoItem, destino) {
    const id = campoItem.idVariavel;
    const antigo = itensRef.current.findIndex((item) => item.tipo === 'campo' && item.idVariavel === id);
    const retirado = camposDaLista(itensRef.current).some((item) => item.idVariavel === id) ? tirarCampo(itensRef.current, id) : { lista: itensRef.current, campo: null };
    const item = retirado.campo || campoItem;
    const lista = retirado.lista;
    if (destino && typeof destino === 'object') {
      const indice = lista.findIndex((entrada) => entrada.tipo === 'C' && entrada.id === destino.id);
      if (indice < 0) return;
      const container = lista[indice];
      const chave = destino.lado === 'D' ? 'direita' : 'esquerda';
      if (container[chave] && container[chave].idVariavel !== id) return;
      const proximos = lista.slice();
      proximos[indice] = { ...container, [chave]: item };
      setSelecionado(id);
      persistir(proximos);
      return;
    }
    let indice = destino;
    if (antigo >= 0 && antigo < indice) indice -= 1;
    if (!painelAntes(lista, indice)) return;
    setSelecionado(id);
    persistir([...lista.slice(0, indice), item, ...lista.slice(indice)]);
  }
  function incluirCampo(campo, indice) {
    if (camposDaLista(itensRef.current).some((item) => item.idVariavel === campo.id)) return;
    colocarCampo(campoNovo(campo), indice);
  }
  function incluirVisual(tipo, indice) {
    const lista = itensRef.current;
    const painel = tipo === 'S';
    const container = /^C[123]$/.test(tipo);
    if (painel ? !bordaDePainel(lista, indice) : !painelAntes(lista, indice)) return;
    const item = painel ? { id: crypto.randomUUID(), tipo: 'S', titulo: t('Painel'), conteudo: '' }
      : container ? { id: crypto.randomUUID(), tipo: 'C', divisao: tipo.slice(1), esquerda: null, direita: null }
      : { id: crypto.randomUUID(), tipo, titulo: '', conteudo: tipo === 'D' ? '' : t(tipo === 'H' ? 'Título' : 'Texto') };
    setSelecionado(item.id);
    persistir([...lista.slice(0, indice), item, ...lista.slice(indice)]);
  }
  function atualizarItem(changes, gravar = false) {
    const id = atual.idVariavel || atual.id;
    const aplicar = (item) => ({ ...item, ...changes, campo: changes.campo ? { ...item.campo, ...changes.campo } : item.campo });
    const proximos = itens.map((item) => {
      if ((item.idVariavel || item.id) === id) return aplicar(item);
      if (item.tipo !== 'C') return item;
      return { ...item, esquerda: item.esquerda && (item.esquerda.idVariavel === id) ? aplicar(item.esquerda) : item.esquerda,
        direita: item.direita && (item.direita.idVariavel === id) ? aplicar(item.direita) : item.direita };
    });
    itensRef.current = proximos;
    if (gravar) persistir(proximos); else setItens(proximos);
  }
  function moverBloco(secao, indiceAlvo) {
    const lista = itensRef.current;
    const inicio = indiceDoItem(lista, secao);
    if (inicio < 0) return;
    let fim = inicio + 1;
    while (fim < lista.length && lista[fim].tipo !== 'S') fim += 1;
    if (indiceAlvo >= inicio && indiceAlvo <= fim) return;
    const bloco = lista.slice(inicio, fim);
    const resto = [...lista.slice(0, inicio), ...lista.slice(fim)];
    resto.splice(indiceAlvo > fim ? indiceAlvo - bloco.length : indiceAlvo, 0, ...bloco);
    persistir(resto);
  }
  function moverSecao(secao, direcao) {
    const grupos = blocosDoFormulario(itensRef.current);
    const indice = grupos.findIndex((grupo) => grupo.secao && indiceDoItem([grupo.secao], secao) === 0);
    const destino = indice + (direcao === 'cima' ? -1 : 1);
    if (indice < 0 || destino < 0 || destino >= grupos.length) return;
    const ordem = [...grupos];
    const [bloco] = ordem.splice(indice, 1);
    ordem.splice(destino, 0, bloco);
    persistir(ordem.flatMap((grupo) => [...(grupo.secao ? [grupo.secao] : []), ...grupo.itens]));
  }
  async function excluirPainel(secao) {
    const lista = itensRef.current;
    const inicio = indiceDoItem(lista, secao);
    if (inicio < 0) return;
    const fim = fimDoPainel(lista, secao);
    const dentro = lista.slice(inicio + 1, fim);
    const aplicar = () => {
      persistir([...lista.slice(0, inicio), ...lista.slice(fim)]);
      setSelecionado(null);
    };
    if (!dentro.length) {
      aplicar();
      return;
    }
    const nome = secao.titulo || t('Painel');
    const quantidade = camposDaLista(dentro).length;
    const mensagem = quantidade > 0
      ? t('Excluir o painel “{nome}”? Os {n} campos e os textos, divisores e containers dentro dele saem do formulário. Os campos voltam para a lista de Variáveis, à esquerda, e continuam existindo no protocolo.', { nome, n: quantidade })
      : t('Excluir o painel “{nome}”? Os textos, divisores e containers dentro dele saem do formulário.', { nome });
    if (!await confirmar({ titulo: t('Excluir painel'), mensagem, textoConfirmar: t('Excluir'), perigo: true })) return;
    aplicar();
  }
  function moverInterno(origem, indice) {
    const lista = itensRef.current;
    if (!painelAntes(lista, indice) || !Number.isInteger(origem) || origem < 0 || origem >= lista.length || lista[origem]?.tipo === 'S') return;
    if (origem === indice || origem + 1 === indice) return;
    const proximos = [...lista];
    const [item] = proximos.splice(origem, 1);
    const destino = origem < indice ? indice - 1 : indice;
    if (!painelAntes(proximos, destino)) return;
    proximos.splice(destino, 0, item);
    persistir(proximos);
  }
  function soltarDentro(evento, indice) {
    evento.preventDefault();
    evento.stopPropagation();
    const tipo = arrasteRef.current;
    const destino = (tipo === 'campo' || tipo === 'interno') && linhaRef.current != null ? linhaRef.current : indice;
    const visual = evento.dataTransfer.getData('application/argousforms-visual');
    const idCampo = evento.dataTransfer.getData('application/argousforms-campo');
    const idOrigem = evento.dataTransfer.getData('application/argousforms-campo-origem');
    const indiceItem = Number(evento.dataTransfer.getData('application/argousforms-item'));
    limparArraste();
    if (/^C[123]$/.test(visual) || visual === 'H' || visual === 'T' || visual === 'D') {
      const alvo = typeof destino === 'number' ? destino : indice;
      if (painelAntes(itensRef.current, alvo)) incluirVisual(visual, alvo);
      return;
    }
    if (idCampo || (tipo === 'campo' && idOrigem)) {
      if (typeof destino === 'object' || (typeof destino === 'number' && painelAntes(itensRef.current, destino))) {
        const campo = idCampo ? campos.find((item) => item.id === idCampo) : null;
        const existente = idOrigem ? camposDaLista(itensRef.current).find((item) => item.idVariavel === idOrigem) : null;
        if (campo) colocarCampo(campoNovo(campo), destino);
        else if (existente) colocarCampo(existente, destino);
      }
      return;
    }
    if (typeof destino === 'number') moverInterno(indiceItem, destino);
  }
  function soltarEntre(evento, indice) {
    evento.preventDefault();
    evento.stopPropagation();
    const visual = evento.dataTransfer.getData('application/argousforms-visual');
    const origem = Number(evento.dataTransfer.getData('application/argousforms-item'));
    limparArraste();
    if (!bordaDePainel(itensRef.current, indice)) return;
    if (visual === 'P') { incluirVisual('S', indice); return; }
    if (itensRef.current[origem]?.tipo === 'S') moverBloco(itensRef.current[origem], indice);
  }
  function sobreDentro(evento) {
    if (arrasteRef.current === 'painel' || !arrasteRef.current) return;
    evento.preventDefault();
    evento.stopPropagation();
    const arraste = arrasteRef.current;
    if (arraste !== 'campo' && arraste !== 'interno') return;
    const indice = destinoDoCampo(evento);
    marcarLinha(indice == null ? null : indice);
  }
  function sobreEntre(evento, indice) {
    if (arrasteRef.current !== 'painel' || !bordaDePainel(itensRef.current, indice)) return;
    evento.preventDefault();
    evento.stopPropagation();
  }
  function iniciarItem(evento, indice, tipo) {
    evento.stopPropagation();
    marcarArraste(tipo);
    evento.dataTransfer.setData('application/argousforms-item', String(indice));
    evento.dataTransfer.effectAllowed = 'move';
  }
  function usosDocumento(campo) {
    return (dados?.documentos || []).filter((documento) => (documento.campos || []).some((item) => item.idVariavel === campo.id)
      || (documento.partes || []).some((parte) => parte.html?.includes(`{{${campo.codigo}}}`))).map((documento) => documento.titulo);
  }
  function etapaAnterior(campo) {
    return (fluxo?.etapas || []).find((item) => anteriores.has(item.id) && dados.formularios.find((form) => form.id === item.formularioId)
      ?.campos?.some((entrada) => entrada.idVariavel === campo.id && entrada.acesso === 'E'));
  }
  function decideCaminho(campo) {
    return (fluxo?.ligacoes || []).some((ligacao) => ligacao.tipo === 'T' && mencionaCodigo(ligacao.teste, campo.codigo));
  }
  function visibilidadePorScript(campo) {
    return camposDaLista(itens).some((item) => mencionaCodigo(item.campo?.scriptAoMudar, campo.codigo));
  }
  function leituras(campo) {
    const forms = (dados?.formularios || []).filter((form) => form.id !== idFormulario && form.campos?.some((item) => item.idVariavel === campo.id)).map((form) => form.titulo);
    return [...forms, ...usosDocumento(campo)];
  }
  const editando = editavel && modo === 'editar';
  const grupos = blocosDoFormulario(itens);
  function clicarCartaoPainel(evento, secao) {
    if (!editando) return;
    if (evento.target.closest('.formulario-novo-item, .formulario-novo-container, .formulario-novo-titulo, .formulario-novo-orientacao, .formulario-novo-divisor, .formulario-novo-secao-titulo, button[aria-expanded], .formulario-novo-alca')) return;
    setSelecionado(secao.id);
    evento.stopPropagation();
  }
  function clicarFundoCentro(evento) {
    if (!editando) return;
    if (evento.target.closest('.formulario-novo-cartao')) return;
    if (evento.target.closest('.formulario-novo-item, .formulario-novo-container, .formulario-novo-titulo, .formulario-novo-orientacao, .formulario-novo-divisor, .formulario-novo-capa')) return;
    setSelecionado(null);
  }
  function campoNoPapel(item, indice, encaixe) {
    const campo = campos.find((variavel) => variavel.id === item.idVariavel);
    const ativo = selecionado === item.idVariavel;
    const anterior = campo ? etapaAnterior(campo) : null;
    const nome = item.campo?.nomeAlternativo || campo?.nome || t('Campo');
    const exibe = item.campo?.acesso === 'L';
    const script = campo && visibilidadePorScript(campo);
    return <div key={item.idVariavel} data-indice={encaixe ? undefined : indice} className={`formulario-novo-item ${ativo ? 'ativo' : ''} ${script ? 'script' : ''}`} draggable={editando}
      onDragStart={(evento) => { evento.stopPropagation(); marcarArraste('campo'); campoArrasteRef.current = item.idVariavel;
        evento.dataTransfer.setData('application/argousforms-item', String(indice)); evento.dataTransfer.setData('application/argousforms-campo-origem', item.idVariavel);
        if (encaixe) evento.dataTransfer.setData('application/argousforms-lado', encaixe); evento.dataTransfer.effectAllowed = 'move'; }}
      onDragOver={sobreDentro} onDrop={(evento) => soltarDentro(evento, indice)}>
      {editando && <span className="formulario-novo-alca" aria-hidden="true">⋮⋮</span>}
      <button type="button" className="formulario-novo-item-selecionar" onClick={() => setSelecionado(item.idVariavel)}>
        <span className="formulario-novo-rotulo"><span>{nome}{item.campo?.obrigatorio ? <em> *</em> : ''}</span>
          {editando && <>
            <span className={exibe ? 'selo selo-exibe' : 'selo selo-preenche'}>{exibe && anterior ? `${t('Só exibe')} · ${t('vem do')} ${anterior.titulo}` : t(exibe ? 'Só exibe' : 'Preenche')}</span>
            {!exibe && anterior && <span className="selo selo-exibe">{t('já preenchido em')} {anterior.titulo}</span>}
            {campo && decideCaminho(campo) && <span className="selo selo-caminho">{t('Decide o caminho no fluxo')}</span>}
            {script && <span className="selo selo-script">{t('Visibilidade por script')}</span>}
          </>}
        </span>
        {exibe ? <span className="formulario-novo-entrada leitura">{anterior ? t('O texto preenchido na etapa anterior aparece aqui') : (campo?.definicao?.valorExemplo || t('Valor já preenchido'))}</span>
          : campo?.tipo === 'B' ? <span className="formulario-novo-escolha"><span>{t('Sim')}</span><span>{t('Não')}</span></span>
          : campo?.tipo === 'O' ? <span className="formulario-novo-entrada">{t('Selecione…')}</span>
          : campo?.tipo === 'C' ? <span className="formulario-novo-entrada">{t('Selecione uma ou mais…')}</span>
          : <span className="formulario-novo-entrada">{campo?.definicao?.valorExemplo || ''}</span>}
        {item.campo?.textoAjuda && <small>{item.campo.textoAjuda}</small>}
      </button>
    </div>;
  }

  return <div className={`formulario-novo${arrastandoPainel ? ' arrastando' : ''}${!editando ? ' formulario-novo-leitura' : ''}${modo === 'executor' ? ' formulario-novo-executor' : ''}`} onDragEnd={limparArraste}
    onDragOver={(evento) => { if (arrasteRef.current === 'campo' && !evento.target.closest?.('.formulario-novo-cartao')) marcarLinha(null); }}><header className="formulario-novo-topo">
    <button type="button" onClick={aoVoltar}>{t('Fluxo')}</button>
    <span aria-hidden="true">/</span>
    <span>{t('Etapa')}: {etapa?.titulo || t('Etapa')}</span>
    <span aria-hidden="true">/</span>
    <h1>{t('Formulário')} “{tituloFormulario}”</h1>
    <small>{salvando ? t('Salvando...') : t('Salvo automaticamente')}</small>
    <div>{editavel && <button type="button" aria-pressed={modo === 'editar'} onClick={() => setModo('editar')}>{t('Editar')}</button>}
      {editavel && <button type="button" aria-pressed={modo === 'executor'} onClick={() => setModo('executor')}>{t('Ver como executor')}</button>}
      {!editavel && <span>{t('Somente leitura')}</span>}
      <button type="button" aria-pressed={celular} onClick={() => setCelular((valor) => !valor)}>{t('Celular')}</button></div>
    <button type="button" className="formulario-novo-voltar" onClick={aoVoltar}>{t('Voltar ao fluxo')}</button></header>
    {erro && <Alert severity="error" onClose={() => setErro('')}>{erro}</Alert>}
    <div className="formulario-novo-grade">
      {editando && <aside className="formulario-novo-esquerda">
        <div className="formulario-novo-lado">
        <h4>{t('Conteúdo do formulário')}</h4>
        <div className="formulario-novo-conteudo">
          <button type="button" className="painel" draggable
            onDragStart={(evento) => { marcarArraste('painel'); evento.dataTransfer.setData('application/argousforms-visual', 'P'); }}>
            {t('Painel')}</button>
          {[['T', 'Texto'], ['D', 'Divisor']].map(([tipo, rotulo]) => <button key={tipo} type="button" draggable
            onDragStart={(evento) => { marcarArraste('interno'); evento.dataTransfer.setData('application/argousforms-visual', tipo); }}>
            {t(rotulo)}</button>)}
          {[['1', '1fr 2fr', '1/3 e 2/3'], ['2', '1fr 1fr', 'metades iguais'], ['3', '2fr 1fr', '2/3 e 1/3']].map(([divisao, colunas, nome]) => <button key={divisao} type="button" className="container" draggable
            aria-label={`${t('Container')}: ${t(nome)}`}
            onDragStart={(evento) => { marcarArraste('interno'); campoArrasteRef.current = ''; evento.dataTransfer.setData('application/argousforms-visual', `C${divisao}`); evento.dataTransfer.effectAllowed = 'copy'; }}>
            <span className="formulario-novo-container-amostra" style={{ gridTemplateColumns: colunas }} aria-hidden="true"><span /><span /></span></button>)}
        </div>
        <div className="formulario-novo-variaveis">
          <h4>{t('Variáveis')}</h4>
          <button type="button" className="formulario-novo-novo-campo" aria-label={t('Novo campo')} onClick={() => setNovoCampo(true)}>+</button>
        </div>
        {disponiveis.map((campo) => {
          const usos = usosDocumento(campo);
          const anterior = jaPreenchidos.has(campo.id) ? etapaAnterior(campo) : null;
          return <button key={campo.id} type="button" className={usos.length && !anterior ? 'coleta' : anterior ? 'anterior' : ''} draggable
            onDragStart={(evento) => { marcarArraste('campo'); campoArrasteRef.current = campo.id; evento.dataTransfer.setData('application/argousforms-campo', campo.id); evento.dataTransfer.effectAllowed = 'copy'; }}>
            {anterior ? <><span><strong>{campo.nome}</strong><small>{t(nomeTipo(campo.tipo))}</small></span><small>{anterior.titulo}</small></>
              : <><strong>{campo.nome}</strong><small>{usos.length ? `${t('Usado em')} ${usos.join(', ')} · ${t('ninguém preenche ainda')}` : t(nomeTipo(campo.tipo))}</small></>}</button>;
        })}
        </div>
      </aside>}
      <main className="formulario-novo-centro" onClick={clicarFundoCentro}><div className={`formulario-novo-papel ${celular ? 'celular' : ''}`}>
        <button type="button" className={`formulario-novo-capa ${selecionado === 'capa' ? 'ativo' : ''}`} onClick={() => editando && setSelecionado('capa')}>
          <span><strong>{tituloFormulario}</strong>{editando && <small>{t('Título e descrição do formulário')}</small>}</span>
          <p>{descricaoFormulario}</p>
        </button>
        {grupos.map((grupo) => {
          const recolhida = grupo.secao && recolhidas.includes(grupo.secao.id);
          const quantidade = grupo.itens.reduce((total, item) => total + camposDoItem(item).length, 0);
          if (!grupo.secao && !grupo.itens.length) return null;
          const indiceSecao = grupo.secao ? indiceDoItem(itens, grupo.secao) : -1;
          return <Fragment key={grupo.secao?.id || 'solta'}>
            {editando && grupo.secao && painelAntes(itens, indiceSecao) && <div className="formulario-novo-entre" onDragOver={(evento) => sobreEntre(evento, indiceSecao)} onDrop={(evento) => soltarEntre(evento, indiceSecao)} />}
            <section className="formulario-novo-cartao" data-secao={grupo.secao?.id || ''} onClick={(evento) => grupo.secao && clicarCartaoPainel(evento, grupo.secao)}
              onDragOver={sobreDentro} onDrop={(evento) => grupo.secao && soltarDentro(evento, fimDoPainel(itensRef.current, grupo.secao))}>
            {grupo.secao && <header className={selecionado === grupo.secao.id ? 'ativo' : ''} draggable={editando}
              onDragStart={(evento) => iniciarItem(evento, indiceSecao, 'painel')}
              onDragOver={(evento) => sobreEntre(evento, indiceSecao)} onDrop={(evento) => arrasteRef.current === 'painel' && soltarEntre(evento, indiceSecao)}>
              {editando && <span className="formulario-novo-alca" aria-hidden="true">⋮⋮</span>}
              {editando && <button type="button" className={recolhida ? 'recolhida' : ''} aria-expanded={!recolhida} onClick={() => setRecolhidas((lista) => lista.includes(grupo.secao.id) ? lista.filter((id) => id !== grupo.secao.id) : [...lista, grupo.secao.id])}><ChevronDown size={16} /></button>}
              <button type="button" className="formulario-novo-secao-titulo" onClick={() => setSelecionado(grupo.secao.id)}>{grupo.secao.titulo}</button>
              {editando && <small>{t('Painel')} · {quantidade} {t(quantidade === 1 ? 'campo' : 'campos')}</small>}
            </header>}
            {!recolhida && grupo.itens.map((item) => {
              const indice = indiceDoItem(itens, item);
              const linha = linhaInsercao === indice ? <div className="formulario-novo-linha" /> : null;
              if (item.tipo === 'campo') return <Fragment key={item.idVariavel}>{linha}{campoNoPapel(item, indice)}</Fragment>;
              if (item.tipo === 'C') return <Fragment key={item.id}>{linha}<div data-indice={indice} data-container-id={item.id} className={`formulario-novo-container${editando ? ' editando' : ''}${selecionado === item.id ? ' ativo' : ''}`} draggable={editando}
                onClick={(evento) => { if (!editando || evento.target.closest('.formulario-novo-item')) return; setSelecionado(item.id); }}
                onDragStart={(evento) => iniciarItem(evento, indice, 'interno')} onDragOver={sobreDentro} onDrop={(evento) => soltarDentro(evento, indice)}>
                {editando && <button type="button" className="formulario-novo-container-titulo" onClick={() => setSelecionado(item.id)}>{t('Container')}</button>}
                <div className="formulario-novo-container-grade formulario-container-grade" style={{ gridTemplateColumns: colunasContainer(item.divisao) }}>
                  {[['E', item.esquerda], ['D', item.direita]].map(([lado, conteudo]) => {
                    const destino = ladoInsercao?.id === item.id && ladoInsercao?.lado === lado;
                    return <div key={lado} className={`formulario-novo-lado-container${destino ? ' destino' : ''}`}
                      data-lado={lado} data-container={item.id}
                      onDragOver={(evento) => sobreLadoContainer(evento, item, lado)} onDrop={(evento) => soltarDentro(evento, indice)}>
                      {destino && <div className="formulario-novo-linha-lado" aria-hidden="true" />}
                      {conteudo ? campoNoPapel(conteudo, indice, lado) : editando && <span>{t('Solte um campo')}</span>}
                    </div>;
                  })}
                </div>
              </div></Fragment>;
              if (item.tipo === 'H') return <Fragment key={item.id}>{linha}<div data-indice={indice} className={`formulario-novo-titulo ${selecionado === item.id ? 'ativo' : ''}`} draggable={editando}
                onDragStart={(evento) => iniciarItem(evento, indice, 'interno')} onDragOver={sobreDentro} onDrop={(evento) => soltarDentro(evento, indice)}>
                <button type="button" onClick={() => setSelecionado(item.id)}>{item.conteudo}</button></div></Fragment>;
              if (item.tipo === 'T') return <Fragment key={item.id}>{linha}<div data-indice={indice} className={`formulario-novo-orientacao ${selecionado === item.id ? 'ativo' : ''}`} draggable={editando}
                onDragStart={(evento) => iniciarItem(evento, indice, 'interno')} onDragOver={sobreDentro} onDrop={(evento) => soltarDentro(evento, indice)}>
                <button type="button" onClick={() => setSelecionado(item.id)}><span>{t('Texto')}</span>{item.conteudo}</button></div></Fragment>;
              return <Fragment key={item.id}>{linha}<div data-indice={indice} className={`formulario-novo-divisor ${selecionado === item.id ? 'ativo' : ''}`} draggable={editando}
                onDragStart={(evento) => iniciarItem(evento, indice, 'interno')} onDragOver={sobreDentro} onDrop={(evento) => soltarDentro(evento, indice)}>
                <button type="button" onClick={() => setSelecionado(item.id)} aria-label={t('Divisor')}><hr /></button></div></Fragment>;
            })}
            {grupo.secao && linhaInsercao === fimDoPainel(itens, grupo.secao) && <div className="formulario-novo-linha" />}
            </section>
          </Fragment>;
        })}
        {editando && <div className="formulario-novo-entre final" onDragOver={(evento) => sobreEntre(evento, itens.length)} onDrop={(evento) => soltarEntre(evento, itens.length)} />}
      </div></main>
      {editando && <aside className="formulario-novo-direita">
        {selecionado === 'capa' && <div className="formulario-novo-grupo"><strong>{t('Título e descrição do formulário')}</strong>
          <TextField size="small" label={t('Título')} value={tituloFormulario} disabled={!editavel} fullWidth inputProps={{ maxLength: 255 }}
            onChange={(evento) => setTituloFormulario(evento.target.value)} onBlur={() => persistir(itensRef.current, { titulo: tituloFormulario })} />
          <TextField size="small" label={t('Descrição')} value={descricaoFormulario} disabled={!editavel} fullWidth multiline minRows={3}
            onChange={(evento) => setDescricaoFormulario(evento.target.value)} onBlur={() => persistir(itensRef.current, { descricao: descricaoFormulario })} />
        </div>}
        {atual?.tipo === 'campo' && <><div className="formulario-novo-inspetor-topo"><span className="formulario-novo-kicker">{t('Campo')} · {t(nomeTipo(variavelAtual?.tipo))}</span>
          <div className="formulario-novo-inspetor-nome"><strong>{variavelAtual?.nome}</strong>
            {editavel && <button type="button" className="formulario-novo-lixeira" aria-label={t('Remover do formulário')} title={t('O campo continua existindo no protocolo.')}
              onClick={() => { persistir(tirarCampo(itens, atual.idVariavel).lista); setSelecionado(null); }}><Trash2 size={16} /></button>}</div></div>
          <div className="formulario-novo-grupo"><h4>{t('Nesta etapa, o campo…')}</h4>
          <div className="formulario-novo-segmentado"><button type="button" aria-pressed={atual.campo.acesso === 'E'} disabled={!editavel}
            onClick={() => atualizarItem({ campo: { acesso: 'E' } }, true)}>{t('Preenche')}</button>
            <button type="button" aria-pressed={atual.campo.acesso === 'L'} disabled={!editavel}
              onClick={() => atualizarItem({ campo: { acesso: 'L', obrigatorio: false } }, true)}>{t('Só exibe')}</button></div>
          <p>{t('Se o campo já tiver valor de uma etapa anterior, quem executa vê “já preenchido em ‹etapa›” e pode corrigir.')}</p>
          <FormControlLabel control={<Checkbox checked={Boolean(atual.campo.obrigatorio)} disabled={!editavel || atual.campo.acesso === 'L'}
            onChange={(evento) => atualizarItem({ campo: { obrigatorio: evento.target.checked } }, true)} />} label={t('Obrigatório')} />
        </div>
        <CondicaoCampo condicao={atual.campo.condicao} campos={campos} idProprio={atual.idVariavel} editavel={editavel}
          aoMudar={(condicao) => atualizarItem({ campo: { condicao } }, true)} /><div className="formulario-novo-grupo"><h4>{t('Texto que o usuário vê')}</h4>
          <TextField size="small" label={t('Nome apresentado neste formulário')} disabled={!editavel} fullWidth
            value={atual.campo.nomeAlternativo || ''} onChange={(evento) => atualizarItem({ campo: { nomeAlternativo: evento.target.value } })}
            onBlur={() => persistir(itensRef.current)} />
          <TextField size="small" label={t('Texto de ajuda')} disabled={!editavel} fullWidth multiline minRows={2}
            value={atual.campo.textoAjuda || ''} onChange={(evento) => atualizarItem({ campo: { textoAjuda: evento.target.value } })}
            onBlur={() => persistir(itensRef.current)} /></div>
          <div className="formulario-novo-grupo"><h4>{t('Definição do campo')}</h4>
            <div className="formulario-novo-definicao"><span><strong>{variavelAtual?.nome}</strong><button type="button" onClick={() => setCampoDefinicao(variavelAtual)}>{t('Editar campo')}</button></span>
              <code>{variavelAtual?.codigo}</code>
              <small>{t('Também lido em:')} {variavelAtual ? (leituras(variavelAtual).join(' · ') || t('nenhum outro lugar')) : ''}</small></div>
            <p>{t('Tipo, regras, formato e opções da lista pertencem ao campo: alterar vale para todos os formulários.')}</p>
            {['O', 'C'].includes(variavelAtual?.tipo) && <div className="formulario-novo-opcoes">{(variavelAtual.definicao?.opcoes || []).map((opcao) => <span key={opcao.codigo}><i aria-hidden="true">⋮⋮</i>{opcao.rotulo}</span>)}
              <button type="button" onClick={() => setCampoDefinicao(variavelAtual)}>+ {t('Opção')}</button></div>}
          </div>
          <details className="formulario-novo-grupo"><summary>{t('Scripts deste campo')}</summary>
            <p>{t('Ao entrar, ao mudar (mostrar ou esconder outros campos), ao sair · só neste formulário')}</p>
            {[['scriptAoEntrar', 'Ao entrar'], ['scriptAoMudar', 'Ao mudar'], ['scriptAoSair', 'Ao sair']].map(([chave, rotulo]) =>
              <TextField key={chave} size="small" label={t(rotulo)} value={atual.campo[chave] || ''} fullWidth multiline minRows={2} disabled={!editavel}
                onChange={(evento) => atualizarItem({ campo: { [chave]: evento.target.value } })} onBlur={() => persistir(itensRef.current)} />)}</details>
        </>}
        {atual?.tipo === 'S' && <><div className="formulario-novo-inspetor-topo"><span className="formulario-novo-kicker">{t('Painel')}</span>
          <div className="formulario-novo-inspetor-nome"><strong>{atual.titulo}</strong>
            {editavel && <button type="button" className="formulario-novo-lixeira" aria-label={t('Excluir painel')} title={t('Excluir painel')}
              onClick={() => { excluirPainel(atual); }}><Trash2 size={16} /></button>}</div></div>
          <div className="formulario-novo-grupo"><label>{t('Nome do painel')}</label>
          <input className="formulario-novo-input" maxLength={120} disabled={!editavel} value={atual.titulo}
            onChange={(evento) => atualizarItem({ titulo: evento.target.value })} onBlur={() => persistir(itensRef.current)} />
          <p>{t('O painel agrupa o que está dentro dele. Título, texto e divisor só entram aqui.')}</p></div>
          <div className="formulario-novo-grupo"><h4>{t('Posição')}</h4>
          <div className="formulario-novo-mover"><button type="button" disabled={!editavel} onClick={() => moverSecao(atual, 'cima')}>↑ {t('Mover para cima')}</button>
            <button type="button" disabled={!editavel} onClick={() => moverSecao(atual, 'baixo')}>↓ {t('Mover para baixo')}</button></div>
          <p>{t('O painel vai junto com o que está dentro. Também dá para arrastar pela alça.')}</p></div>
          <div className="formulario-novo-depois"><p>{t('Mostrar ou esconder por script')}</p><small>{t('Depois do MVP.')}</small></div>
        </>}
        {atual?.tipo === 'H' && <><div className="formulario-novo-inspetor-topo"><span className="formulario-novo-kicker">{t('Título')}</span>
          <div className="formulario-novo-inspetor-nome"><strong>{atual.conteudo}</strong>
            {editavel && <button type="button" className="formulario-novo-lixeira" aria-label={t('Remover título')} title={t('Remover título')}
              onClick={() => { persistir(itens.filter((item) => item.id !== atual.id)); setSelecionado(null); }}><Trash2 size={16} /></button>}</div></div>
          <div className="formulario-novo-grupo"><label>{t('Texto do título')}</label>
          <input className="formulario-novo-input" maxLength={120} disabled={!editavel} value={atual.conteudo}
            onChange={(evento) => atualizarItem({ conteudo: evento.target.value })} onBlur={() => persistir(itensRef.current)} />
          </div>
        </>}
        {atual?.tipo === 'T' && <><div className="formulario-novo-inspetor-topo"><span className="formulario-novo-kicker">{t('Texto')}</span>
          <div className="formulario-novo-inspetor-nome"><strong>{t('Texto para quem preenche')}</strong>
            {editavel && <button type="button" className="formulario-novo-lixeira" aria-label={t('Remover texto')} title={t('Remover texto')}
              onClick={() => { persistir(itens.filter((item) => item.id !== atual.id)); setSelecionado(null); }}><Trash2 size={16} /></button>}</div></div>
          <div className="formulario-novo-grupo"><label>{t('Texto (sem formatação)')}</label>
          <textarea className="formulario-novo-input" rows={6} disabled={!editavel} value={atual.conteudo}
            onChange={(evento) => atualizarItem({ conteudo: evento.target.value })} onBlur={() => persistir(itensRef.current)} />
          <p>{t('Aparece em cinza, com uma barra à esquerda, no ponto em que foi inserida. Não tem título e não agrupa campos.')}</p></div>
        </>}
        {atual?.tipo === 'C' && <><div className="formulario-novo-inspetor-topo"><span className="formulario-novo-kicker">{t('Container')}</span>
          <div className="formulario-novo-inspetor-nome"><strong>{t('Dois campos na mesma linha')}</strong>
            {editavel && <button type="button" className="formulario-novo-lixeira" aria-label={t('Remover container')}
              onClick={() => { const soltos = [atual.esquerda, atual.direita].filter(Boolean); persistir(itens.flatMap((item) => item.id === atual.id ? soltos : [item])); setSelecionado(null); }}><Trash2 size={16} /></button>}</div></div>
          <div className="formulario-novo-grupo"><h4>{t('Divisão')}</h4>
            <div className="formulario-novo-divisoes">{[['1', '1fr 2fr', '1/3 e 2/3'], ['2', '1fr 1fr', 'metades iguais'], ['3', '2fr 1fr', '2/3 e 1/3']].map(([divisao, colunas, nome]) => <button key={divisao} type="button" aria-pressed={atual.divisao === divisao} aria-label={t(nome)} disabled={!editavel}
              onClick={() => atualizarItem({ divisao }, true)}><span className="formulario-novo-amostra" style={{ gridTemplateColumns: colunas }}><i /><i /></span></button>)}</div>
            <p>{t('A divisão aparece só na edição. Quem preenche vê os dois campos lado a lado.')}</p>
            <p>{t('Ao remover o container, os campos continuam no painel, um abaixo do outro.')}</p></div>
        </>}
        {atual?.tipo === 'D' && <><div className="formulario-novo-inspetor-topo"><span className="formulario-novo-kicker">{t('Divisor')}</span>
          <div className="formulario-novo-inspetor-nome"><strong>{t('Linha')}</strong>
            {editavel && <button type="button" className="formulario-novo-lixeira" aria-label={t('Remover divisor')} title={t('Remover divisor')}
              onClick={() => { persistir(itens.filter((item) => item.id !== atual.id)); setSelecionado(null); }}><Trash2 size={16} /></button>}</div></div>
        </>}
        {!atual && selecionado !== 'capa' && <p>{t('Selecione um item do formulário.')}</p>}
      </aside>}
    </div>
    <CampoDialogNovo campo={campoDefinicao} campos={campos} idProtocolo={idProtocolo} editavel={editavel} etapas={fluxo?.etapas || []} aberto={Boolean(campoDefinicao || novoCampo)}
      aoFechar={() => { setCampoDefinicao(null); setNovoCampo(false); }} aoSalvar={(resposta) => {
        setCampoDefinicao(null);
        setNovoCampo(false);
        if (!resposta?.usar && resposta?.idVariavel) setCamposNovos((lista) => [...lista.filter((item) => item.id !== resposta.idVariavel),
          { id: resposta.idVariavel, nome: resposta.nome, codigo: resposta.codigo, tipo: resposta.tipo, definicao: resposta.definicao || {} }]);
        if (resposta?.usar && resposta.idVariavel) return Promise.resolve(aoAtualizar?.()).then(() => incluirCampo({ id: resposta.idVariavel }));
        void aoAtualizar?.();
      }} />
  </div>;
}
