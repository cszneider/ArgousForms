'use client';

import { useCallback, useEffect, useRef, useState } from 'react';
import { Alert } from '@mui/material';
import { Background, BaseEdge, EdgeLabelRenderer, Handle, NodeResizer, Position, ReactFlow, ReactFlowProvider, getBezierPath, getSmoothStepPath, getStraightPath, useEdgesState, useNodesState, useReactFlow } from '@xyflow/react';
import '@xyflow/react/dist/style.css';
import { confirmar } from '../../components/confirmacao.js';
import { useI18n } from '../../components/i18n/i18n.js';
import { createId } from '../../utils/uid.js';
import { executar } from '../login/autenticacao.js';
import * as fluxoApi from './fluxo-api.js';
import { criarFilaGravacao } from './fluxo-fila.js';
import { idEtapaInicial, normalizarFluxoConsultado } from './fluxo-percurso.js';
import './fluxo-novo.css';

const ID_ROTULO_INICIO = 'rotulo-inicio';
const POSICAO_LADO = { C: Position.Top, D: Position.Right, B: Position.Bottom, E: Position.Left };

function ladosDecisao( item ) {
  return { ladoEntrada: item?.ladoEntrada || 'C', ladoSim: item?.ladoSim || 'E', ladoNao: item?.ladoNao || 'D' };
}

function visaoGuardada( dados ) {
  return dados?.zoom != null && dados?.visaoX != null && dados?.visaoY != null;
}

function condicaoPendente( teste ) {
  const valor = ( teste ?? '' ).trim();
  return !valor;
}

function resumoRegra(regra, catalogo) {
  if (regra.tpReferencia === 'I') return 'Quem iniciou o processo';
  if (regra.tpReferencia === 'O') return 'Grupo de quem iniciou';
  if (regra.tpReferencia === 'E') return 'Quem executou outra etapa';
  const usuario = catalogo.usuarios?.find((item) => item.id === regra.idUsuarioSistema)?.nome;
  const grupo = catalogo.grupos?.find((item) => item.id === Number(regra.idGrupo))?.nome;
  const tag = catalogo.tags?.find((item) => item.codigo === (regra.cdTagVinculo || regra.cdTagUsuario || regra.cdTagGrupo))?.descricao;
  return [usuario || grupo, tag].filter(Boolean).join(' · ') || 'Responsável pendente';
}

function calcularPosicoesIniciais(dados) {
  const etapas = dados?.etapas || [];
  const ligacoes = dados?.ligacoes || [];
  const ausentes = [];
  const ocupados = etapas.map((etapa, indice) => ({ x: Number(etapa.x ?? 280),
    y: Number(etapa.y ?? (160 + indice * 250)), largura: Number(etapa.largura ?? 232), altura: Number(etapa.altura ?? 92) }));
  for (const etapa of etapas) {
    if (etapa.fimX != null && etapa.fimY != null) ocupados.push({ x: etapa.fimX, y: etapa.fimY, largura: 180, altura: 48 });
  }
  for (const ligacao of ligacoes) {
    if (ligacao.tipo === 'T' && ligacao.x != null && ligacao.y != null) ocupados.push({ x: ligacao.x, y: ligacao.y,
      largura: dados.tamanhoDecisao || 72, altura: dados.tamanhoDecisao || 72 });
  }
  const livre = (x, y, largura, altura) => {
    let proximoX = x;
    let tentativas = 0;
    while (ocupados.some((item) => proximoX < item.x + item.largura + 20 && proximoX + largura + 20 > item.x
      && y < item.y + item.altura + 20 && y + altura + 20 > item.y) && tentativas++ < 100) proximoX += 180;
    ocupados.push({ x: proximoX, y, largura, altura });
    return { x: proximoX, y };
  };
  for (const etapa of etapas) {
    if (etapa.x == null || etapa.y == null) ausentes.push({ tipo: 'etapa', id: etapa.id,
      x: 280, y: 160 + etapas.indexOf(etapa) * 250 });
    const saidas = ligacoes.filter((ligacao) => ligacao.origem === etapa.id);
    saidas.filter((ligacao) => ligacao.tipo === 'T').forEach((ligacao, indice) => {
      if (ligacao.id && (ligacao.x == null || ligacao.y == null)) ausentes.push({ tipo: 'decisao', id: ligacao.id,
        ...livre(Number(etapa.x ?? 280) + 80 + indice * 180, Number(etapa.y ?? 160) + 140 + indice * 130,
          dados.tamanhoDecisao || 72, dados.tamanhoDecisao || 72) });
    });
  }
  return ausentes;
}

function aplicarGeometria(dados, alteradas) {
  let tamanhoDecisao = dados.tamanhoDecisao;
  const etapas = dados.etapas.map((etapa) => {
    const posicao = alteradas.find((item) => item.id === etapa.id && (item.tipo === 'etapa' || item.tipo === 'fim'));
    if (!posicao) return etapa;
    const proxima = { ...etapa };
    for (const item of alteradas.filter((alteracao) => alteracao.id === etapa.id)) {
      if (item.tipo === 'fim') {
        if (item.limpar) { proxima.fimX = null; proxima.fimY = null; }
        else { proxima.fimX = item.x; proxima.fimY = item.y; }
      }
      if (item.tipo === 'etapa') {
        if (item.x !== undefined) { proxima.x = item.x; proxima.y = item.y; }
        if (item.largura !== undefined) { proxima.largura = item.largura; proxima.altura = item.altura; }
      }
    }
    return proxima;
  });
  const ligacoes = dados.ligacoes.map((ligacao) => {
    const posicao = alteradas.find((item) => item.tipo === 'decisao' && item.id === ligacao.id);
    return posicao ? { ...ligacao, x: posicao.x, y: posicao.y } : ligacao;
  });
  const decisoesSoltas = (dados.decisoesSoltas || []).map((decisao) => {
    const posicao = alteradas.find((item) => item.tipo === 'decisao' && item.id === decisao.id);
    return posicao ? { ...decisao, x: posicao.x, y: posicao.y } : decisao;
  });
  const tamanho = alteradas.find((item) => item.tipo === 'tamanhoDecisao');
  if (tamanho) tamanhoDecisao = tamanho.tamanho;
  let inicioX = dados.inicioX;
  let inicioY = dados.inicioY;
  for (const item of alteradas.filter((alteracao) => alteracao.tipo === 'inicio')) {
    if (item.x !== undefined) { inicioX = item.x; inicioY = item.y; }
  }
  return { ...dados, etapas, ligacoes, decisoesSoltas, tamanhoDecisao, inicioX, inicioY };
}

function comPercurso( fluxo ) {
  return { ...fluxo, etapas: normalizarFluxoConsultado( fluxo ).etapas };
}

function CartaoEtapa({ data, selected }) {
  const responsaveis = data.destinatarios?.filter((item) => (item.tpPapel || 'R') === 'R') || [];
  const pendente = data.semFim || !responsaveis.length || data.politicaUnicos && responsaveis.every((item) => (item.tpReferencia || 'F') === 'F' && item.idUsuarioSistema);
  const resumo = responsaveis.length ? resumoRegra(responsaveis[0], data.catalogo) + (responsaveis.length > 1 ? ` +${responsaveis.length - 1}` : '') : 'Sem responsável';
  return <button type="button" className={`fluxo-novo-cartao${selected ? ' selecionado' : ''}${pendente ? ' pendente' : ''}${data.foraDoPercurso ? ' fora-percurso' : ''}${data.altura && data.altura < 75 ? ' compacto' : ''}`}
    style={{ width: data.largura || 232, minHeight: data.altura || undefined }}
    tabIndex={0} onKeyDown={(evento) => { if (evento.key === 'Enter') data.aoSelecionar?.(data.id); }} aria-label={`Etapa ${data.titulo}`}>
    {data.editavel && <NodeResizer minWidth={120} minHeight={48} isVisible={selected} handleClassName="fluxo-novo-alca"
      onResizeEnd={(_, tamanho) => data.aoRedimensionarEtapa?.(data.id, tamanho)} />}
    <Handle type="target" position={Position.Top} isConnectable={data.editavel} />
    <span className="fluxo-novo-tipo">● ETAPA</span>
    <strong>{data.titulo}</strong>
    <small>{resumo} · {data.formularioNome || 'Formulário pendente'}</small>
    {data.prazo > 0 && <small>Prazo: {data.prazo} {data.unidadePrazo === 'U' ? 'dias úteis' : data.unidadePrazo === 'H' ? 'horas' : 'dias corridos'}</small>}
    {data.semFim && <em>Sem Fim</em>}
    {!responsaveis.length && <em>Sem responsável</em>}
    {responsaveis.length > 0 && pendente && <em>Inclua uma regra alternativa</em>}
    <Handle type="source" position={Position.Bottom} id="saida" isConnectable={data.editavel} />
  </button>;
}

function RotuloInicio({ data, selected }) {
  return <div className={`fluxo-novo-rotulo-inicio${selected ? ' selecionado' : ''}${data.pendente ? ' pendente' : ''}`} role="button" tabIndex={0}
    aria-label="Início do processo">
    <Handle type="source" position={Position.Bottom} id="saida" isConnectable={data.editavel} />
  Início</div>;
}

function CartaoConcentrador({ data, selected }) {
  return <button type="button" className={`fluxo-novo-cartao fluxo-novo-concentrador${selected ? ' selecionado' : ''}`} tabIndex={0}
    onKeyDown={(evento) => { if (evento.key === 'Enter') data.aoSelecionar?.(data.id); }}>
    <Handle type="target" position={Position.Top} isConnectable={data.editavel} /><span className="fluxo-novo-tipo">⑂ CONCENTRADOR</span>
    <strong>{data.titulo || 'Junção'}</strong><small>Aguarda os ramos ativos</small>
    <Handle type="source" position={Position.Bottom} id="saida" isConnectable={data.editavel} /></button>;
}

function Losango({ selected, data }) {
  return <div className={`fluxo-novo-losango${selected ? ' selecionado' : ''}${data?.pendente ? ' pendente' : ''}`}
    style={{ width: data.tamanho, height: data.tamanho }} title={data?.pendente ? 'Condição ainda não definida' : data.teste}
    aria-label={data?.pendente ? 'Decisão sem condição' : `Decisão: ${data.teste}`}>
    <Handle key={`entrada-${data.ladoEntrada || 'C'}`} type="target" position={POSICAO_LADO[data.ladoEntrada] || Position.Top} isConnectable={data.editavel} />
    <span>?</span>
    <Handle key={`sim-${data.ladoSim || 'E'}`} id="sim" type="source" position={POSICAO_LADO[data.ladoSim] || Position.Left} isConnectable={data.editavel} />
    <Handle key={`nao-${data.ladoNao || 'D'}`} id="nao" type="source" position={POSICAO_LADO[data.ladoNao] || Position.Right} isConnectable={data.editavel} />
    {selected && data.editavel && <button type="button" className="fluxo-novo-alca-decisao nodrag" aria-label="Redimensionar decisões"
      onPointerDown={(evento) => { evento.stopPropagation(); data.aoRedimensionar?.(evento); }}>↘</button>}
  </div>;
}

function Paralelo({ data }) {
  return <div className="fluxo-novo-paralelo" style={{ width: data.largura, height: data.altura }}>
    <span>Em paralelo · aguarda as duas</span></div>;
}

function Final({ data }) {
  return <button type="button" className={`fluxo-novo-final ${data.resultado === 'N' ? 'negativo' : data.resultado === 'P' ? 'positivo' : ''}${data.pendente ? ' pendente' : ''}`}>
    <Handle type="target" position={Position.Top} isConnectable={data.editavel} />{data.pendente && <span title="Defina o resultado padrão" className="fluxo-novo-fim-aviso">!</span>}
    <strong>{data.resultado === 'N' ? '✕ ' : data.resultado === 'P' ? '✓ ' : ''}{data.titulo}</strong>
    {data.gestorFinaliza && <small>Gestor confirma · {data.gestoresElegiveis || 0} regras</small>}</button>;
}

const tiposDeNo = { etapa: CartaoEtapa, rotuloInicio: RotuloInicio, concentrador: CartaoConcentrador, decisao: Losango, paralelo: Paralelo, fim: Final };

function Ligacao({ id, data, selected, ...coordenadas }) {
  const tipo = data?.tipoLigacao || 'O';
  const [caminho, x, y] = tipo === 'R' ? getStraightPath(coordenadas) : tipo === 'C' ? getBezierPath(coordenadas) : getSmoothStepPath({ ...coordenadas, borderRadius: 0 });
  return <><BaseEdge id={id} path={caminho} style={{ stroke: selected ? '#1f5c4a' : '#9db0a8', strokeWidth: selected ? 3 : 2 }} />
    {data?.rotulo && <EdgeLabelRenderer><span className="fluxo-novo-rotulo" style={{ left: x, top: y - 24 }}>{data.rotulo}</span></EdgeLabelRenderer>}
  </>;
}

const tiposDeLigacao = { fluxo: Ligacao };

function temFim(etapa) {
  return etapa?.fimX != null && etapa?.fimY != null;
}

function semSaida(etapa, ligacoes) {
  return !(ligacoes || []).some((ligacao) => ligacao.origem === etapa.id);
}

function montarGrafo(dados, formularios, gestorFinaliza, gestoresElegiveis, catalogo, editavel, aoSelecionar, aoAdicionar, aoRemover, aoRedimensionar, aoRedimensionarEtapa, titulo, fimSolto) {
  const etapas = dados?.etapas || [];
  const ligacoes = dados?.ligacoes || [];
  const posicoesIniciais = new Map(calcularPosicoesIniciais(dados).map((item) => [`${item.tipo}:${item.id}`, item]));
  const idInicial = idEtapaInicial(dados);
  const arestas = [];
  const tipoLigacao = dados?.tipoLigacao || 'O';
  const adicionarAresta = (id, origem, destino, rotulo = '', ocultarMais = false, vertical = false, sourceHandle) => arestas.push({ id, source: origem, target: destino, sourceHandle,
    type: 'fluxo', data: { rotulo, editavel, aoAdicionar, ocultarMais, vertical, tipoLigacao } });
  const nos = [{ id: ID_ROTULO_INICIO, type: 'rotuloInicio', position: { x: Number(dados?.inicioX ?? 340), y: Number(dados?.inicioY ?? 40) },
    data: { pendente: !idInicial, editavel }, draggable: editavel, selectable: true }];
  nos.push(...etapas.map((etapa) => ({ id: etapa.id, type: etapa.tipoBloco === 'J' ? 'concentrador' : 'etapa',
    position: { x: Number(etapa.x ?? posicoesIniciais.get(`etapa:${etapa.id}`)?.x ?? 280),
      y: Number(etapa.y ?? posicoesIniciais.get(`etapa:${etapa.id}`)?.y ?? 160) },
    style: etapa.tipoBloco === 'E' ? { width: etapa.largura || 232, minHeight: etapa.altura || 92 } : undefined,
    data: { ...etapa, inicial: etapa.id === idInicial, foraDoPercurso: Boolean(etapa.foraDoPercurso),
      semFim: etapa.tipoBloco === 'E' && semSaida(etapa, ligacoes) && !temFim(etapa), catalogo, politicaUnicos: dados?.permitirDestinatariosUnicos === false,
      formularioNome: formularios.find((formulario) => formulario.id === etapa.formularioId)?.titulo,
      abre: etapa.destinatarios?.length ? resumoRegra(etapa.destinatarios[0], catalogo) : 'Defina quem pode abrir',
      pendente: !etapa.destinatarios?.length, editavel, aoSelecionar, aoRemover, aoRedimensionarEtapa }, draggable: editavel, selected: false })));
  if (idInicial) adicionarAresta('ligacao-inicio', ID_ROTULO_INICIO, idInicial, '', true);
  const gruposFim = new Map();
  for (const etapa of etapas) {
    if (etapa.tipoBloco !== 'E' || !semSaida(etapa, ligacoes) || !temFim(etapa)) continue;
    const chave = `${Number(etapa.fimX)}:${Number(etapa.fimY)}`;
    gruposFim.set(chave, [...(gruposFim.get(chave) || []), etapa]);
  }
  for (const [chave, lista] of gruposFim) {
    const [x, y] = chave.split(':').map(Number);
    const id = `fim@${chave}`;
    nos.push({ id, type: 'fim', position: { x, y }, draggable: editavel, data: { titulo: 'Fim', ids: lista.map((etapa) => etapa.id),
      gestorFinaliza, gestoresElegiveis, editavel, pendente: lista.some((etapa) => !etapa.resultadoPadrao) } });
    for (const etapa of lista) adicionarAresta(`saida-fim-${etapa.id}`, etapa.id, id, '', true, true);
  }
  if (fimSolto) nos.push({ id: 'fim-solto', type: 'fim', position: fimSolto, draggable: editavel,
    data: { titulo: 'Fim', ids: [], editavel, solto: true, gestorFinaliza, gestoresElegiveis } });
  for (const decisao of dados?.decisoesSoltas || []) {
    const tamanho = Math.max(48, Number(dados?.tamanhoDecisao) || 72);
    const id = String(decisao.id).startsWith('decisao-solta-') ? decisao.id : `decisao-solta-${decisao.id}`;
    nos.push({ id, type: 'decisao', position: { x: Number(decisao.x ?? 280), y: Number(decisao.y ?? 160) }, draggable: editavel,
      data: { pendente: condicaoPendente(decisao.teste), teste: decisao.teste, tamanho, editavel, aoRedimensionar, solta: true, ...ladosDecisao(decisao) },
      style: { width: tamanho, height: tamanho } });
  }
  if (!etapas.length) return { nodes: nos, edges: arestas };

  for (const etapa of etapas) {
    const saidas = ligacoes.filter((ligacao) => ligacao.origem === etapa.id);
    const decisao = saidas.some((ligacao) => ligacao.tipo === 'T');
    const paralelo = saidas.length > 1 && !decisao;
    if (decisao) {
      const testes = saidas.filter((ligacao) => ligacao.tipo === 'T');
      const alternativa = saidas.at(-1)?.tipo !== 'T' ? saidas.at(-1) : null;
      testes.forEach((ligacao, indice) => {
        const id = `decisao-${etapa.id}-${indice}`;
        const proximo = indice + 1 < testes.length ? `decisao-${etapa.id}-${indice + 1}` : alternativa?.destino;
        const tamanho = Math.max(48, Number(dados.tamanhoDecisao) || 72);
        nos.push({ id, type: 'decisao', position: { x: Number(ligacao.x ?? posicoesIniciais.get(`decisao:${ligacao.id}`)?.x ?? (Number(etapa.x ?? 280) + 80 + indice * 180)),
          y: Number(ligacao.y ?? posicoesIniciais.get(`decisao:${ligacao.id}`)?.y ?? (Number(etapa.y ?? 160) + 140 + indice * 130)) },
          data: { pendente: condicaoPendente(ligacao.teste), teste: ligacao.teste, tamanho, editavel, aoRedimensionar, ...ladosDecisao(ligacao) },
          style: { width: tamanho, height: tamanho }, draggable: editavel });
        if (!indice) adicionarAresta(`entrada-${id}`, etapa.id, id, '', true);
        if (ligacao.destino) adicionarAresta(`sim-${id}`, id, ligacao.destino, ligacao.rotulo || 'S', true, false, 'sim');
        if (proximo) adicionarAresta(`nao-${id}`, id, proximo, (indice + 1 < testes.length ? '' : alternativa?.rotulo) || 'N', true, false, 'nao');
      });
    }
    if (paralelo) {
      const ramos = saidas.map((ligacao) => etapas.find((item) => item.id === ligacao.destino)).filter(Boolean);
      const juncao = etapas.find((item) => item.tipoBloco === 'J' && ramos.every((ramo) => ligacoes.some((ligacao) => ligacao.origem === ramo.id && ligacao.destino === item.id)));
      const esquerda = Math.min(...ramos.map((ramo) => Number(ramo.x ?? 280))) - 20;
      const direita = Math.max(...ramos.map((ramo) => Number(ramo.x ?? 280) + Number(ramo.largura ?? 232))) + 20;
      const topo = Math.min(...ramos.map((ramo) => Number(ramo.y ?? 160))) - 42;
      const base = juncao ? Number(juncao.y ?? (topo + 190)) : Math.max(...ramos.map((ramo) => Number(ramo.y ?? 160) + Number(ramo.altura ?? 92))) + 40;
      nos.push({ id: `paralelo-${etapa.id}`, type: 'paralelo', position: { x: esquerda, y: topo },
        data: { largura: direita - esquerda, altura: Math.max(155, base - topo + 15) }, draggable: false, selectable: true, zIndex: -1 });
    }
    if (!decisao) saidas.forEach((ligacao, indice) => adicionarAresta(`${etapa.id}-${ligacao.destino}-${indice}`, etapa.id, ligacao.destino,
      ligacao.rotulo || ligacao.teste?.slice(0, 24) || ''));
  }
  return { nodes: nos, edges: arestas };
}

function Controles({ editavel, aoOrganizar, tipoLigacao, aoTipo, aoVisao }) {
  const { t } = useI18n();
  const fluxo = useReactFlow();
  const [zoom, setZoom] = useState(100);
  useEffect(() => { const timer = setTimeout(() => setZoom(Math.round(fluxo.getZoom() * 100)), 80); return () => clearTimeout(timer); }, [fluxo]);
  function publicarVisao() {
    const vista = fluxo.getViewport();
    setZoom(Math.round(vista.zoom * 100));
    aoVisao?.({ zoom: Math.round(vista.zoom * 100) / 100, x: Math.round(vista.x), y: Math.round(vista.y) });
  }
  return <div className="fluxo-novo-controles">
    <button type="button" aria-label={t('Diminuir zoom')} onClick={() => { fluxo.zoomOut(); setTimeout(publicarVisao, 200); }}>−</button>
    <span>{zoom}%</span>
    <button type="button" aria-label={t('Aumentar zoom')} onClick={() => { fluxo.zoomIn(); setTimeout(publicarVisao, 200); }}>+</button>
    <i aria-hidden="true" />
    <button type="button" onClick={() => { fluxo.fitView({ padding: 0.22, maxZoom: 1, duration: 250 }); setTimeout(publicarVisao, 280); }}>{t('Ajustar à tela')}</button>
    <i aria-hidden="true" />
    <select aria-label={t('Tipo de ligação')} value={tipoLigacao || 'O'} disabled={!editavel} onChange={(evento) => aoTipo?.(evento.target.value)}>
      <option value="O">{t('Ângulos retos')}</option>
      <option value="R">{t('Linha reta')}</option>
      <option value="C">{t('Curva')}</option>
    </select>
    {editavel && <button type="button" onClick={aoOrganizar}>{t('Organizar')}</button>}
  </div>;
}

function FluxoNovoInterno({ fluxo, formularios, gestorFinaliza, gestoresElegiveis, editavel, selecionado, aoSelecionar, idProtocolo, idVersao, aoFluxoSalvo, aoPosicoesSalvas, aoErro, titulo, blocoArmado, aoBlocoPosicionado }) {
  const { t } = useI18n();
  const [dados, setDados] = useState(() => normalizarFluxoConsultado(fluxo || { etapas: [], ligacoes: [], inicio: null }));
  const [nodes, setNodes, onNodesChange] = useNodesState([]);
  const [edges, setEdges, onEdgesChange] = useEdgesState([]);
  const [menu, setMenu] = useState(null);
  const [erro, setErro] = useState('');
  const [salvando, setSalvando] = useState(false);
  const [catalogo, setCatalogo] = useState({ usuarios: [], grupos: [], tags: [] });
  const [arrastoDecisao, setArrastoDecisao] = useState(null);
  const [fimSolto, setFimSolto] = useState(null);
  const [arestaSelecionada, setArestaSelecionada] = useState(null);
  const filaGravacao = useRef(null);
  const dadosRef = useRef(dados);
  const salvarPosicoesRef = useRef(null);
  const geometriaTentada = useRef(new Set());
  const reactFlow = useReactFlow();
  if (!filaGravacao.current) filaGravacao.current = criarFilaGravacao();

  useEffect(() => { dadosRef.current = dados; }, [dados]);
  useEffect(() => {
    const timer = setTimeout(() => setDados(normalizarFluxoConsultado(fluxo || { etapas: [], ligacoes: [], inicio: null })), 0);
    return () => clearTimeout(timer);
  }, [fluxo]);
  useEffect(() => {
    geometriaTentada.current.clear();
    return filaGravacao.current.onEstado(({ executando, pendente }) => setSalvando(executando || pendente > 0));
  }, [idProtocolo]);
  useEffect(() => { let ativo = true; executar('CATALOGO_DESTINATARIOS_PROTOCOLO').then((resultado) => { if (ativo) setCatalogo(resultado); }).catch(() => {}); return () => { ativo = false; }; }, []);
  const selecionar = useCallback((id) => aoSelecionar?.(id), [aoSelecionar]);
  const abrirMenu = useCallback((id) => setMenu(id), []);
  const remover = useCallback((id) => document.querySelector('.protocolos-novo-fluxo')?.dispatchEvent(new CustomEvent('remover-bloco', { detail: { id } })), []);
  const redimensionarDecisao = useCallback((evento) => {
    evento.stopPropagation();
    setArrastoDecisao({ x: evento.clientX, tamanho: Number(dados.tamanhoDecisao) || 72, id: dados.inicio });
  }, [dados.tamanhoDecisao, dados.inicio]);
  useEffect(() => {
    if (!arrastoDecisao) return undefined;
    const moverAlca = (evento) => {
      const tamanho = Math.max(48, Math.round(arrastoDecisao.tamanho + evento.clientX - arrastoDecisao.x));
      setNodes((atuais) => atuais.map((no) => no.type === 'decisao'
        ? { ...no, style: { ...no.style, width: tamanho, height: tamanho }, data: { ...no.data, tamanho } } : no));
    };
    const soltarAlca = (evento) => {
      const tamanho = Math.max(48, Math.round(arrastoDecisao.tamanho + evento.clientX - arrastoDecisao.x));
      salvarPosicoesRef.current?.([{ tipo: 'tamanhoDecisao', id: arrastoDecisao.id, tamanho }]);
      setArrastoDecisao(null);
    };
    window.addEventListener('pointermove', moverAlca);
    window.addEventListener('pointerup', soltarAlca);
    return () => { window.removeEventListener('pointermove', moverAlca); window.removeEventListener('pointerup', soltarAlca); };
  }, [arrastoDecisao, setNodes]);
  const redimensionarEtapa = useCallback((id, tamanho) => {
    salvarPosicoesRef.current?.([{ tipo: 'etapa', id, largura: Math.max(120, Math.round(tamanho.width)),
      altura: Math.max(48, Math.round(tamanho.height)) }]);
  }, []);
  useEffect(() => { const timer = setTimeout(() => {
    const grafo = montarGrafo(dados, formularios, gestorFinaliza, gestoresElegiveis, catalogo, editavel, selecionar,
      abrirMenu, remover, redimensionarDecisao, redimensionarEtapa, titulo, fimSolto);
    setNodes(grafo.nodes.map((node) => ({ ...node, selected: node.id === selecionado })));
    setEdges(grafo.edges.map((aresta) => ({ ...aresta, selected: aresta.id === arestaSelecionada })));
  }, 0); return () => clearTimeout(timer); }, [dados, fimSolto, formularios, gestorFinaliza, gestoresElegiveis, catalogo,
    editavel, selecionar, abrirMenu, remover, redimensionarDecisao, redimensionarEtapa, titulo, selecionado, arestaSelecionada, setNodes, setEdges]);
  useEffect(() => {
    if (visaoGuardada(dadosRef.current)) return undefined;
    const timer = setTimeout(() => reactFlow.fitView({ padding: 0.22, maxZoom: 1 }), 60);
    return () => clearTimeout(timer);
  }, [reactFlow, dados.etapas.length, dados.idVersao]);

  const salvar = useCallback((proximo) => new Promise((resolver) => {
    const anterior = dadosRef.current;
    const otimista = comPercurso({ ...anterior, ...proximo,
      etapas: proximo.etapas ?? anterior.etapas,
      ligacoes: proximo.ligacoes ?? anterior.ligacoes,
      inicio: proximo.inicio ?? proximo.idEtapaInicial ?? anterior.inicio,
      idEtapaInicial: proximo.idEtapaInicial ?? proximo.inicio ?? idEtapaInicial(anterior) });
    setDados(otimista);
    filaGravacao.current.enfileirar(async () => {
      setErro('');
      aoErro?.('');
      try {
        const resposta = await fluxoApi.salvarFluxoCompleto(idProtocolo, otimista);
        const ids = resposta.idsEtapas || {};
        const salvo = comPercurso({ ...anterior, ...proximo,
          etapas: (proximo.etapas ?? anterior.etapas).map((etapa) => ({ ...etapa, id: ids[etapa.id] || etapa.id,
            formularioId: resposta.formulariosPorEtapa?.[etapa.id] || etapa.formularioId,
            criarFormulario: undefined,
            destinatarios: etapa.destinatarios?.map((regra) => ({ ...regra,
              idEtapaReferencia: ids[regra.idEtapaReferencia] || regra.idEtapaReferencia })) })),
          ligacoes: (proximo.ligacoes ?? anterior.ligacoes).map((ligacao, indice) => ({ ...ligacao,
            id: resposta.idsLigacoes?.[indice] || ligacao.id,
            origem: ids[ligacao.origem] || ligacao.origem, destino: ids[ligacao.destino] || ligacao.destino })),
          inicio: ids[proximo.inicio ?? proximo.idEtapaInicial] || (proximo.inicio ?? proximo.idEtapaInicial),
          idEtapaInicial: ids[proximo.idEtapaInicial ?? proximo.inicio] || (proximo.idEtapaInicial ?? proximo.inicio),
          formulariosCriados: resposta.formulariosCriados || [] });
        const prefixo = selecionado?.match(/^(decisao|paralelo|fim)-/)?.[0] || '';
        const idAntigo = prefixo === 'decisao-' ? selecionado.slice(prefixo.length).replace(/-\d+$/, '')
          : prefixo ? selecionado.slice(prefixo.length) : selecionado === ID_ROTULO_INICIO ? idEtapaInicial(salvo) : selecionado;
        const sufixo = selecionado?.startsWith('decisao-') ? `-${selecionado.split('-').at(-1)}` : '';
        const novoId = ids[idAntigo];
        aoSelecionar?.(selecionado === ID_ROTULO_INICIO ? ID_ROTULO_INICIO : novoId ? `${prefixo}${novoId}${sufixo}` : null);
        setDados(normalizarFluxoConsultado(salvo));
        aoFluxoSalvo?.(salvo);
        resolver(true);
      } catch (falha) {
        setErro(falha.message);
        aoErro?.(falha.message);
        setDados(anterior);
        resolver(false);
      }
    });
  }), [idProtocolo, aoFluxoSalvo, aoSelecionar, aoErro, selecionado]);

  function gravarVisao(vista) {
    if (!idVersao || !vista) return;
    const zoom = Math.round(Number(vista.zoom) * 100) / 100;
    const x = Math.round(Number(vista.x));
    const y = Math.round(Number(vista.y));
    if (!(zoom > 0)) return;
    const anterior = dadosRef.current;
    if (Number(anterior.zoom) === zoom && Number(anterior.visaoX) === x && Number(anterior.visaoY) === y) return;
    const proximo = { ...anterior, zoom, visaoX: x, visaoY: y };
    setDados(proximo);
    aoFluxoSalvo?.(proximo);
    filaGravacao.current.enfileirar(async () => {
      try {
        const resposta = await fluxoApi.salvarVisao(idProtocolo, idVersao, { zoom, x, y });
        if (!resposta.persistido) { setErro(t('Não foi possível gravar a visão.')); setDados(anterior); aoFluxoSalvo?.(anterior); }
      } catch (falha) { setErro(falha.message); setDados(anterior); aoFluxoSalvo?.(anterior); }
    });
  }

  function trocarTipoLigacao(tipo) {
    if (!editavel || !['O', 'R', 'C'].includes(tipo)) return;
    const anterior = dadosRef.current;
    if ((anterior.tipoLigacao || 'O') === tipo) return;
    const proximo = { ...anterior, tipoLigacao: tipo };
    setDados(proximo);
    aoFluxoSalvo?.(proximo);
    filaGravacao.current.enfileirar(async () => {
      try {
        const resposta = await fluxoApi.salvarTipoLigacao(idProtocolo, tipo);
        if (!resposta.persistido) { setErro(t('Não foi possível gravar o tipo de ligação.')); setDados(anterior); aoFluxoSalvo?.(anterior); }
      } catch (falha) { setErro(falha.message); setDados(anterior); aoFluxoSalvo?.(anterior); }
    });
  }

  function salvarPosicoes(alteradas) {
    if (!dadosRef.current.geometriaLivre) { setErro(t('Atualize o servidor para salvar posições e tamanhos do fluxo.')); return; }
    if (!idVersao) { setErro(t('A versão do rascunho não está disponível. Atualize o Protocolo.')); return; }
    const anterior = dadosRef.current;
    const atualizado = aplicarGeometria(anterior, alteradas);
    setDados(comPercurso(atualizado));
    filaGravacao.current.enfileirar(async () => {
      setErro('');
      const inicioGravacao = performance.now();
      try {
        await fluxoApi.salvarPosicoes(idProtocolo, idVersao, alteradas);
        const respostaRecebida = performance.now();
        aoPosicoesSalvas?.(comPercurso(atualizado));
        if (import.meta.env.DEV) requestAnimationFrame(() => console.info('SALVAR_POSICOES_FLUXO_PROTOCOLO navegador:',
          `requisicao=${Math.round(respostaRecebida - inicioGravacao)} ms,`,
          `estado_e_pintura=${Math.round(performance.now() - respostaRecebida)} ms`));
      } catch (falha) { setErro(falha.message); setDados(anterior); }
    });
  }
  useEffect(() => { salvarPosicoesRef.current = salvarPosicoes; });

  useEffect(() => {
    if (!editavel || !dados.geometriaLivre || !dados.etapas.length) return;
    const ausentes = calcularPosicoesIniciais(dados);
    if (ausentes.length) {
      const chave = ausentes.map((item) => `${item.tipo}:${item.id}`).join('|');
      if (geometriaTentada.current.has(chave)) return;
      const timer = setTimeout(() => { geometriaTentada.current.add(chave); salvarPosicoesRef.current?.(ausentes); }, 0);
      return () => clearTimeout(timer);
    }
  }, [dados, editavel]);

  const salvarDestinatarios = useCallback((idEtapa, destinatarios) => {
    const anterior = dadosRef.current;
    const etapas = anterior.etapas.map((etapa) => etapa.id === idEtapa ? { ...etapa, destinatarios } : etapa);
    const otimista = comPercurso({ ...anterior, etapas });
    setDados(otimista);
    filaGravacao.current.enfileirar(async () => {
      setErro('');
      aoErro?.('');
      try {
        const salvo = await executar('SALVAR_DESTINATARIOS_ETAPA', { idProtocolo, idEtapa, destinatarios });
        const normalizado = normalizarFluxoConsultado(typeof salvo?.etapas !== 'undefined' ? salvo : otimista);
        setDados(normalizado);
        aoFluxoSalvo?.(normalizado);
      } catch (falha) { setErro(falha.message); aoErro?.(falha.message); setDados(anterior); }
    });
  }, [idProtocolo, aoFluxoSalvo, aoErro]);

  async function organizar() {
    if (!await confirmar({ titulo: t('Organizar fluxo'), mensagem: t('Reorganizar todas as posições do fluxo?') })) return;
    const niveis = new Map();
    const inicioOrganizar = idEtapaInicial(dados);
    if (inicioOrganizar) niveis.set(inicioOrganizar, 0);
    for (let i = 0; i < dados.etapas.length; i++) for (const ligacao of dados.ligacoes) {
      if (niveis.has(ligacao.origem) && !niveis.has(ligacao.destino)) niveis.set(ligacao.destino, niveis.get(ligacao.origem) + 1);
    }
    const posicoesY = new Map([[0, 160]]);
    const maiorNivel = Math.max(0, ...niveis.values());
    for (let nivel = 1; nivel <= maiorNivel; nivel++) {
      const anteriores = dados.etapas.filter((etapa) => niveis.get(etapa.id) === nivel - 1);
      const finalNesteNivel = anteriores.some((etapa) => etapa.tipoBloco !== 'J' && !dados.ligacoes.some((ligacao) => ligacao.origem === etapa.id));
      const ramificacao = anteriores.some((etapa) => dados.ligacoes.filter((ligacao) => ligacao.origem === etapa.id).length > 1);
      const testes = Math.max(0, ...anteriores.map((etapa) => dados.ligacoes.filter((ligacao) => ligacao.origem === etapa.id && ligacao.tipo === 'T').length));
      posicoesY.set(nivel, posicoesY.get(nivel - 1) + (finalNesteNivel ? 500 : testes ? 180 + testes * 130 : ramificacao ? 260 : 190));
    }
    const porNivel = new Map();
    const continuacoes = new Map();
    for (const etapa of dados.etapas) {
      const nivel = niveis.get(etapa.id);
      if (nivel === undefined || !dados.ligacoes.some((ligacao) => ligacao.origem === etapa.id)) continue;
      continuacoes.set(nivel, (continuacoes.get(nivel) || 0) + 1);
    }
    const etapas = dados.etapas.map((etapa) => {
      const nivel = niveis.get(etapa.id) ?? porNivel.size;
      const ordem = porNivel.get(nivel) || 0;
      porNivel.set(nivel, ordem + 1);
      const terminal = !dados.ligacoes.some((ligacao) => ligacao.origem === etapa.id);
      const espacoLateral = terminal && continuacoes.get(nivel) ? 310 : 0;
      return { ...etapa, x: 280 + ordem * 310 + espacoLateral, y: posicoesY.get(nivel) ?? 160 + nivel * 260 };
    });
    const geometria = etapas.map((etapa) => ({ tipo: 'etapa', id: etapa.id, x: etapa.x, y: etapa.y }));
    for (const etapa of etapas) {
      const saidas = dados.ligacoes.filter((ligacao) => ligacao.origem === etapa.id);
      saidas.filter((ligacao) => ligacao.tipo === 'T').forEach((ligacao, indice) => {
        if (ligacao.id) geometria.push({ tipo: 'decisao', id: ligacao.id,
          x: etapa.x + 80 + indice * 180, y: etapa.y + 140 + indice * 130 });
      });
    }
    await salvarPosicoes(geometria);
  }

  const onConnect = useCallback((conexao) => {
    if (!editavel) return;
    const { source, target } = conexao;
    if (!source || !target || source.startsWith('paralelo-')) return;
    if (source.startsWith('decisao-solta-')) { setErro(t('Ligue este losango a uma etapa antes de continuar a cadeia.')); return; }
    const atual = dadosRef.current;
    if (target.startsWith('decisao-')) {
      const idDecisao = target.startsWith('decisao-solta-') ? target.slice('decisao-solta-'.length) : null;
      const decisao = idDecisao ? (atual.decisoesSoltas || []).find((item) => item.id === idDecisao) : null;
      if (!decisao) { setErro(t('A entrada deste losango já está ligada.')); return; }
      let tipoOrigem;
      let idOrigem;
      let idEtapaDono;
      if (source.startsWith('decisao-')) {
        if (conexao.sourceHandle !== 'nao') { setErro(t('A saída Sim liga a uma etapa.')); return; }
        const partes = source.match(/^decisao-(.+)-(\d+)$/);
        const origem = partes?.[1];
        const indice = Number(partes?.[2]);
        const saidas = atual.ligacoes.filter((item) => item.origem === origem);
        const testes = saidas.filter((item) => item.tipo === 'T');
        const teste = testes[indice];
        const alternativa = saidas.at(-1)?.tipo !== 'T' ? saidas.at(-1) : null;
        if (!teste?.id || indice !== testes.length - 1 || alternativa) { setErro(t('A saída Não já possui ligação.')); return; }
        tipoOrigem = 'decisaoNao';
        idOrigem = teste.id;
        idEtapaDono = origem;
      } else {
        const etapa = atual.etapas.find((item) => item.id === source);
        if (!etapa || etapa.tipoBloco !== 'E') return;
        if (!semSaida(etapa, atual.ligacoes)) { setErro(t('A etapa já possui saída.')); return; }
        tipoOrigem = 'etapa';
        idOrigem = source;
        idEtapaDono = source;
      }
      const ligacao = { id: decisao.id, origem: idEtapaDono, destino: null, tipo: 'T', teste: decisao.teste || '', rotulo: '',
        x: decisao.x, y: decisao.y, ladoEntrada: decisao.ladoEntrada ?? null, ladoSim: decisao.ladoSim ?? null, ladoNao: decisao.ladoNao ?? null };
      const indiceItem = tipoOrigem === 'etapa' ? -1 : atual.ligacoes.findIndex((item) => item.id === idOrigem);
      const ligacoes = indiceItem < 0 ? [...atual.ligacoes, ligacao]
        : [...atual.ligacoes.slice(0, indiceItem + 1), ligacao, ...atual.ligacoes.slice(indiceItem + 1)];
      const decisoesSoltas = (atual.decisoesSoltas || []).filter((item) => item.id !== decisao.id);
      const proximo = comPercurso({ ...atual, ligacoes, decisoesSoltas });
      setDados(proximo);
      aoFluxoSalvo?.(proximo);
      const indiceNovo = ligacoes.filter((item) => item.origem === idEtapaDono && item.tipo === 'T').findIndex((item) => item.id === decisao.id);
      aoSelecionar?.(`decisao-${idEtapaDono}-${indiceNovo}`);
      filaGravacao.current.enfileirar(async () => {
        try {
          const resposta = await fluxoApi.ligarEntradaDecisao(idProtocolo, tipoOrigem, idOrigem, decisao.id);
          if (!resposta.persistido) { setErro(t('Não foi possível gravar a ligação.')); setDados(atual); aoFluxoSalvo?.(atual); }
        } catch (falha) { setErro(falha.message); setDados(atual); aoFluxoSalvo?.(atual); }
      });
      return;
    }
    if (source.startsWith('decisao-')) {
      const partes = source.match(/^decisao-(.+)-(\d+)$/);
      const origem = partes?.[1];
      const indice = Number(partes?.[2]);
      const saidas = atual.ligacoes.filter((item) => item.origem === origem);
      const testes = saidas.filter((item) => item.tipo === 'T');
      const teste = testes[indice];
      if (!origem || !teste || target.startsWith('fim')) return;
      const alternativa = saidas.at(-1)?.tipo !== 'T' ? saidas.at(-1) : null;
      const ligacoes = conexao.sourceHandle === 'nao'
        ? (indice < testes.length - 1 ? null
          : alternativa ? atual.ligacoes.map((item) => item === alternativa ? { ...item, destino: target } : item)
            : [...atual.ligacoes, { origem, destino: target, tipo: 'E', rotulo: '' }])
        : atual.ligacoes.map((item) => item === teste ? { ...item, destino: target } : item);
      if (!ligacoes) return;
      const proximo = comPercurso({ ...atual, ligacoes });
      setDados(proximo);
      filaGravacao.current.enfileirar(async () => {
        try {
          const gravadas = ligacoes.filter((item) => item.origem === origem).map((item) => ({
            id: item.id, destino: item.destino ?? null, tipo: item.tipo || 'E', teste: item.teste || '', rotulo: item.rotulo || '' }));
          await fluxoApi.definirSaidasEtapa(idProtocolo, origem, gravadas);
        } catch (falha) { setErro(falha.message); setDados(atual); }
      });
      return;
    }
    if (target.startsWith('fim@') || target === 'fim-solto') {
      const etapa = atual.etapas.find((item) => item.id === source);
      if (!etapa || etapa.tipoBloco !== 'E' || !semSaida(etapa, atual.ligacoes)) {
        setErro(t('Só uma etapa sem saída pode ter Fim.'));
        return;
      }
      const no = reactFlow.getNodes().find((item) => item.id === target);
      const x = Math.round(no?.position.x ?? 0);
      const y = Math.round(no?.position.y ?? 0);
      const proximo = comPercurso({ ...atual, etapas: atual.etapas.map((item) => item.id === source ? { ...item, fimX: x, fimY: y } : item) });
      setDados(proximo);
      setFimSolto(null);
      filaGravacao.current.enfileirar(async () => {
        try { await fluxoApi.salvarPosicoes(idProtocolo, idVersao, [{ tipo: 'fim', id: source, x, y }]); }
        catch (falha) { setErro(falha.message); setDados(atual); }
      });
      return;
    }
    if (source === ID_ROTULO_INICIO) {
      const proximo = comPercurso({ ...atual, inicio: target, idEtapaInicial: target });
      setDados(proximo);
      filaGravacao.current.enfileirar(async () => {
        try { await fluxoApi.definirEtapaInicial(idProtocolo, target); }
        catch (falha) { setErro(falha.message); setDados(atual); }
      });
      return;
    }
    const ligacoes = [...atual.ligacoes.filter((item) => item.origem !== source || item.destino !== target),
      { origem: source, destino: target, tipo: 'E' }];
    const proximo = comPercurso({ ...atual, ligacoes });
    setDados(proximo);
    filaGravacao.current.enfileirar(async () => {
      try {
        const saidas = ligacoes.filter((item) => item.origem === source).map((item) => ({
          destino: item.destino, tipo: item.tipo || 'E', teste: item.teste, rotulo: item.rotulo || '' }));
        await fluxoApi.definirSaidasEtapa(idProtocolo, source, saidas);
      } catch (falha) { setErro(falha.message); setDados(atual); }
    });
  }, [editavel, idProtocolo, idVersao, reactFlow, t, aoSelecionar, aoFluxoSalvo]);

  const onEdgesDelete = useCallback((arestasRemovidas) => {
    if (!editavel || !arestasRemovidas.length) return;
    const atual = dadosRef.current;
    let ligacoes = atual.ligacoes;
    let inicio = idEtapaInicial(atual);
    for (const aresta of arestasRemovidas) {
      if (aresta.id === 'ligacao-inicio' || (aresta.source === ID_ROTULO_INICIO && aresta.target)) {
        inicio = null;
        continue;
      }
      ligacoes = ligacoes.filter((item) => !(item.origem === aresta.source && item.destino === aresta.target));
    }
    const proximo = comPercurso({ ...atual, ligacoes, inicio, idEtapaInicial: inicio });
    setDados(proximo);
    filaGravacao.current.enfileirar(async () => {
      try {
        if (arestasRemovidas.some((aresta) => aresta.source === ID_ROTULO_INICIO)) await fluxoApi.definirEtapaInicial(idProtocolo, inicio);
        const origens = [...new Set(arestasRemovidas.map((aresta) => aresta.source).filter((id) => id && id !== ID_ROTULO_INICIO))];
        for (const origem of origens) {
          const saidas = proximo.ligacoes.filter((item) => item.origem === origem).map((item) => ({
            destino: item.destino, tipo: item.tipo || 'E', teste: item.teste, rotulo: item.rotulo || '' }));
          await fluxoApi.definirSaidasEtapa(idProtocolo, origem, saidas);
        }
      } catch (falha) { setErro(falha.message); setDados(atual); }
    });
  }, [editavel, idProtocolo]);

  function mover(_, no) {
    const x = Math.round(no.position.x);
    const y = Math.round(no.position.y);
    if (no.id === ID_ROTULO_INICIO) {
      salvarPosicoes([{ tipo: 'inicio', id: idVersao, x, y }]);
      return;
    }
    if (no.id.startsWith('decisao-solta-')) {
      salvarPosicoes([{ tipo: 'decisao', id: no.id.slice('decisao-solta-'.length), x, y }]);
      return;
    }
    if (no.id.startsWith('decisao-')) {
      const partes = no.id.match(/^decisao-(.+)-(\d+)$/);
      const teste = dados.ligacoes.filter((ligacao) => ligacao.origem === partes?.[1] && ligacao.tipo === 'T')[Number(partes?.[2])];
      if (teste?.id) salvarPosicoes([{ tipo: 'decisao', id: teste.id, x, y }]);
      else { setErro(t('Não foi possível identificar a decisão para salvar sua posição.')); setDados({ ...dados }); }
      return;
    }
    if (no.id === 'fim-solto') { setFimSolto({ x, y }); return; }
    if (no.id.startsWith('fim@')) {
      const ids = no.data?.ids || [];
      if (ids.length) salvarPosicoes(ids.map((id) => ({ tipo: 'fim', id, x, y })));
      return;
    }
    const etapas = dados.etapas.map((etapa) => etapa.id === no.id
      ? { ...etapa, x: Math.round(no.position.x / 20) * 20, y: Math.round(no.position.y / 20) * 20 } : etapa);
    setDados({ ...dados, etapas });
    salvarPosicoes([{ tipo: 'etapa', id: no.id, x: etapas.find((etapa) => etapa.id === no.id).x,
      y: etapas.find((etapa) => etapa.id === no.id).y }]);
  }

  useEffect(() => {
    const elemento = document.querySelector('.protocolos-novo-fluxo');
    if (!elemento) return;
    const adicionar = (evento) => {
      const tipo = evento.detail?.tipo;
      if (tipo) adicionarEtapa(tipo, undefined, 'nova');
      else setMenu(evento.detail?.ligacao || 'nova');
    };
    const atualizar = (evento) => {
      const { id, alteracoes } = evento.detail || {};
      if (!id || !alteracoes) return;
      if (!dados.etapas.some((etapa) => etapa.id === id)) return;
      if (Object.keys(alteracoes).length === 1 && Array.isArray(alteracoes.destinatarios)) {
        salvarDestinatarios(id, alteracoes.destinatarios);
        return;
      }
      salvar({ ...dados, etapas: dados.etapas.map((etapa) => etapa.id === id ? { ...etapa, ...alteracoes } : etapa) });
    };
    const atualizarLigacoes = (evento) => {
      const { origem, ligacoes } = evento.detail || {};
      if (!origem || !Array.isArray(ligacoes)) return;
      salvar({ ...dados, ligacoes: [...dados.ligacoes.filter((item) => item.origem !== origem), ...ligacoes] });
    };
    const removerEstrutura = (evento) => {
      const { tipo, origem } = evento.detail || {};
      if (!origem || !['decisao', 'paralelo'].includes(tipo)) return;
      confirmar({ titulo: t('Remover do fluxo'), mensagem: t('Remover esta estrutura e refazer as ligações?'), perigo: true })
        .then((aceito) => {
          if (!aceito) return;
          const saidas = dados.ligacoes.filter((item) => item.origem === origem);
          if (tipo === 'decisao') {
            const alternativa = saidas.find((item) => item.tipo === 'E');
            salvar({ ...dados, ligacoes: [...dados.ligacoes.filter((item) => item.origem !== origem),
              ...alternativa ? [{ origem, destino: alternativa.destino, tipo: 'E' }] : []] });
          } else {
            const ramos = saidas.map((item) => item.destino);
            const juncao = dados.ligacoes.find((item) => ramos.includes(item.origem) &&
              dados.etapas.find((etapa) => etapa.id === item.destino)?.tipoBloco === 'J')?.destino;
            if (!juncao || ramos.some((id) => dados.ligacoes.filter((item) => item.origem === id).length !== 1)) {
              setErro(t('Esta estrutura possui caminhos adicionais e não pode ser removida automaticamente.'));
              return;
            }
            const proximo = dados.ligacoes.find((item) => item.origem === juncao)?.destino;
            const removidos = new Set([...ramos, juncao]);
            salvar({ ...dados, etapas: dados.etapas.filter((item) => !removidos.has(item.id)),
              ligacoes: [...dados.ligacoes.filter((item) => item.origem !== origem && !removidos.has(item.origem)
                && !removidos.has(item.destino)), ...proximo ? [{ origem, destino: proximo, tipo: 'E' }] : []] });
          }
          aoSelecionar?.(null);
        });
    };
    const excluir = (evento) => {
      const id = evento.detail?.id;
      if (!id) return;
      const nomeBloco = dados.etapas.find((etapa) => etapa.id === id)?.titulo || 'este bloco';
      const quantidade = dados.ligacoes.filter((ligacao) => ligacao.origem === id || ligacao.destino === id).length;
      const mensagem = quantidade ? `Excluir '${nomeBloco}' e ${quantidade} ${quantidade === 1 ? 'ligação' : 'ligações'}?` : `Excluir '${nomeBloco}'?`;
      confirmar({ titulo: t('Excluir'), mensagem, textoConfirmar: t('Excluir'), perigo: true }).then((aceito) => {
        if (!aceito) return;
        const ligacoes = dados.ligacoes.filter((ligacao) => ligacao.origem !== id && ligacao.destino !== id);
        const etapas = dados.etapas.filter((etapa) => etapa.id !== id);
        const inicioAtual = idEtapaInicial(dados);
        const proximo = comPercurso({ ...dados, etapas, ligacoes,
          inicio: inicioAtual === id ? null : inicioAtual, idEtapaInicial: inicioAtual === id ? null : inicioAtual });
        aoSelecionar?.(null);
        setDados(proximo);
        filaGravacao.current.enfileirar(async () => {
          try {
            const resultado = await fluxoApi.excluirEtapa(idProtocolo, id);
            if (!resultado.persistido) await salvar(proximo);
          } catch (falha) { setErro(falha.message); setDados(dados); }
        });
      });
    };
    const atualizarLados = (evento) => {
      const { idDecisao, lados } = evento.detail || {};
      if (!idDecisao || !lados) return;
      const anterior = dadosRef.current;
      const aplicar = (item) => item.id === idDecisao ? { ...item, ...lados } : item;
      const proximo = comPercurso({ ...anterior, ligacoes: (anterior.ligacoes || []).map(aplicar),
        decisoesSoltas: (anterior.decisoesSoltas || []).map(aplicar) });
      setDados(proximo);
      aoFluxoSalvo?.(proximo);
      filaGravacao.current.enfileirar(async () => {
        try {
          const resposta = await fluxoApi.salvarLadosDecisao(idProtocolo, idDecisao, lados);
          if (!resposta.persistido) { setErro(t('Não foi possível gravar os cantos.')); setDados(anterior); aoFluxoSalvo?.(anterior); }
        } catch (falha) { setErro(falha.message); setDados(anterior); aoFluxoSalvo?.(anterior); }
      });
    };
    elemento.addEventListener('adicionar-bloco', adicionar);
    elemento.addEventListener('atualizar-bloco', atualizar);
    elemento.addEventListener('atualizar-ligacoes', atualizarLigacoes);
    elemento.addEventListener('atualizar-lados', atualizarLados);
    elemento.addEventListener('remover-estrutura', removerEstrutura);
    elemento.addEventListener('remover-bloco', excluir);
    return () => { elemento.removeEventListener('adicionar-bloco', adicionar); elemento.removeEventListener('atualizar-bloco', atualizar);
      elemento.removeEventListener('atualizar-ligacoes', atualizarLigacoes);
      elemento.removeEventListener('atualizar-lados', atualizarLados);
      elemento.removeEventListener('remover-estrutura', removerEstrutura);
      elemento.removeEventListener('remover-bloco', excluir); };
  }, [dados, t, aoSelecionar, salvar, salvarDestinatarios, idProtocolo, aoFluxoSalvo]);

  function colocarDecisao(posicao) {
    const anterior = dadosRef.current;
    const id = createId();
    const x = posicao?.x ?? 280;
    const y = posicao?.y ?? 160 + anterior.etapas.length * 200;
    const decisao = { id, x, y, teste: '', destino: null };
    const colocado = comPercurso({ ...anterior, decisoesSoltas: [...(anterior.decisoesSoltas || []), decisao] });
    setDados(colocado);
    aoFluxoSalvo?.(colocado);
    aoSelecionar?.(`decisao-solta-${id}`);
    filaGravacao.current.enfileirar(async () => {
      try {
        const inclusao = await fluxoApi.incluirDecisaoSolta(idProtocolo, { idCliente: id, x, y });
        if (!inclusao.persistido) { setErro(t('Não foi possível gravar a decisão.')); setDados(anterior); aoFluxoSalvo?.(anterior); return; }
        const idServidor = inclusao.decisao?.id;
        if (idServidor && idServidor !== id) {
          const base = dadosRef.current;
          const ajustado = comPercurso({ ...base, decisoesSoltas: (base.decisoesSoltas || []).map((item) => item.id === id ? { ...item, id: idServidor } : item) });
          setDados(ajustado);
          aoFluxoSalvo?.(ajustado);
          aoSelecionar?.(`decisao-solta-${idServidor}`);
        }
      } catch (falha) { setErro(falha.message); setDados(anterior); aoFluxoSalvo?.(anterior); }
    });
  }

  function colocarParalelo(posicao) {
    const anterior = dadosRef.current;
    const id = createId();
    const etapa = { id, tipoBloco: 'J', titulo: 'Em paralelo', destinatarios: [], documentos: [],
      x: posicao?.x ?? 280, y: posicao?.y ?? 160 + anterior.etapas.length * 200 };
    setDados(comPercurso({ ...anterior, etapas: [...anterior.etapas, etapa] }));
    aoSelecionar?.(id);
    filaGravacao.current.enfileirar(async () => {
      try {
        const inclusao = await fluxoApi.incluirEtapa(idProtocolo, { idCliente: id, tipoBloco: 'J', titulo: etapa.titulo, x: etapa.x, y: etapa.y });
        if (!inclusao.persistido) { setErro(t('Não foi possível gravar o paralelo.')); setDados(anterior); return; }
        const idServidor = inclusao.idEtapa || inclusao.etapa?.id;
        if (idServidor && idServidor !== id) {
          setDados((atual) => comPercurso({ ...atual,
            etapas: atual.etapas.map((item) => item.id === id ? { ...item, id: idServidor } : item),
            inicio: atual.inicio === id ? idServidor : atual.inicio,
            idEtapaInicial: atual.idEtapaInicial === id ? idServidor : atual.idEtapaInicial }));
          aoSelecionar?.(idServidor);
        }
      } catch (falha) { setErro(falha.message); setDados(anterior); }
    });
  }

  async function adicionarEtapa(tipo, posicao, alvo = menu) {
    const ligacaoMenu = alvo;
    setMenu(null);
    if (tipo === 'J') { colocarParalelo(posicao); return; }
    if (tipo === 'T') { colocarDecisao(posicao); return; }
    if (tipo !== 'E') return;
    const id = createId();
    const etapa = { id, tipoBloco: 'E', titulo: 'Nova etapa', descricao: '', criarFormulario: true,
      destinatarios: [], documentos: [], x: posicao?.x ?? 280, y: posicao?.y ?? 160 + dados.etapas.length * 200 };
    const etapas = [...dados.etapas, etapa];
    let ligacoes = dados.ligacoes;
    let inicio = idEtapaInicial(dados);
    const definirInicial = !inicio;
    if (definirInicial) inicio = id;
    else if (ligacaoMenu && ligacaoMenu !== 'nova') {
      const origem = edges.find((aresta) => aresta.id === ligacaoMenu)?.source;
      const destino = edges.find((aresta) => aresta.id === ligacaoMenu)?.target;
      if (origem === ID_ROTULO_INICIO && destino) {
        inicio = id;
        ligacoes = [...ligacoes, { origem: id, destino, tipo: 'E' }];
      } else if (origem && destino && destino.startsWith('fim-'))
        ligacoes = [...ligacoes, { origem, destino: id, tipo: 'E' }];
      else if (origem && destino && origem !== ID_ROTULO_INICIO) ligacoes = [...ligacoes.filter((ligacao) => ligacao.origem !== origem || ligacao.destino !== destino),
        { origem, destino: id, tipo: 'E' }, { origem: id, destino, tipo: 'E' }];
    }
    const proximo = comPercurso({ ...dados, etapas, ligacoes, inicio, idEtapaInicial: inicio });
    setDados(proximo);
    aoSelecionar?.(id);
    filaGravacao.current.enfileirar(async () => {
      try {
        const inclusao = await fluxoApi.incluirEtapa(idProtocolo, { idCliente: id, tipoBloco: 'E', titulo: etapa.titulo,
          descricao: etapa.descricao, x: etapa.x, y: etapa.y, criarFormulario: true });
        if (definirInicial) await fluxoApi.definirEtapaInicial(idProtocolo, inclusao.idEtapa || id);
        else if (!inclusao.persistido) await salvar(proximo);
      } catch (falha) {
        setErro(falha.message);
        setDados(dados);
      }
    });
  }

  const excluirRef = useRef(null);
  excluirRef.current = async (evento) => {
    const aresta = arestaSelecionada ? edges.find((item) => item.id === arestaSelecionada) : null;
    const noId = aresta ? null : selecionado;
    if (!aresta && !noId) return;
    if (noId === ID_ROTULO_INICIO) return;
    evento.preventDefault();
    const atual = dadosRef.current;
    const nome = (id) => atual.etapas.find((etapa) => etapa.id === id)?.titulo || 'elemento';
    const perguntar = (mensagem) => confirmar({ titulo: t('Excluir'), mensagem, textoConfirmar: t('Excluir'), perigo: true });
    const gravarLigacoes = (ligacoes, origens) => {
      const proximo = comPercurso({ ...atual, ligacoes });
      setDados(proximo);
      aoSelecionar?.(null);
      setArestaSelecionada(null);
      filaGravacao.current.enfileirar(async () => {
        try {
          for (const origem of origens) {
            const saidas = ligacoes.filter((item) => item.origem === origem).map((item) => ({
              destino: item.destino ?? null, tipo: item.tipo || 'E', teste: item.teste || '', rotulo: item.rotulo || '', id: item.id }));
            await fluxoApi.definirSaidasEtapa(idProtocolo, origem, saidas);
          }
        } catch (falha) { setErro(falha.message); setDados(atual); }
      });
    };
    if (aresta?.id?.startsWith('saida-fim-')) {
      const id = aresta.id.slice('saida-fim-'.length);
      if (!await perguntar(`Excluir a ligação com o Fim de '${nome(id)}'?`)) return;
      salvarPosicoes([{ tipo: 'fim', id, limpar: true }]);
      setArestaSelecionada(null);
      return;
    }
    if (aresta?.source === ID_ROTULO_INICIO) {
      if (!await perguntar(`Excluir a ligação do Início com '${nome(aresta.target)}'?`)) return;
      const proximo = comPercurso({ ...atual, inicio: null, idEtapaInicial: null });
      setDados(proximo);
      setArestaSelecionada(null);
      filaGravacao.current.enfileirar(async () => {
        try { await fluxoApi.definirEtapaInicial(idProtocolo, null); }
        catch (falha) { setErro(falha.message); setDados(atual); }
      });
      return;
    }
    if (aresta) {
      if (!await perguntar('Excluir esta ligação?')) return;
      if (aresta.source.startsWith('decisao-')) {
        const partes = aresta.source.match(/^decisao-(.+)-(\d+)$/);
        const origem = partes?.[1];
        const indice = Number(partes?.[2]);
        const saidas = atual.ligacoes.filter((item) => item.origem === origem);
        const testes = saidas.filter((item) => item.tipo === 'T');
        const alternativa = saidas.at(-1)?.tipo !== 'T' ? saidas.at(-1) : null;
        if (!origem) return;
        if (aresta.id.startsWith('sim-') && testes[indice]) {
          gravarLigacoes(atual.ligacoes.map((item) => item === testes[indice] ? { ...item, destino: null } : item), [origem]);
          return;
        }
        const remover = indice === testes.length - 1 ? alternativa : testes[indice + 1];
        if (!remover) return;
        gravarLigacoes(atual.ligacoes.filter((item) => item !== remover), [origem]);
        return;
      }
      const ligacoes = atual.ligacoes.filter((item) => !(item.origem === aresta.source && item.destino === aresta.target));
      if (ligacoes.length === atual.ligacoes.length) return;
      gravarLigacoes(ligacoes, [aresta.source]);
      return;
    }
    if (noId === 'fim-solto' || noId.startsWith('fim@')) {
      const ids = noId === 'fim-solto' ? [] : (nodes.find((no) => no.id === noId)?.data?.ids || []);
      const mensagem = noId === 'fim-solto' ? 'Excluir o Fim?'
        : ids.length > 1 ? `Excluir o Fim ligado a ${ids.length} etapas?` : `Excluir o Fim de '${nome(ids[0])}'?`;
      if (!await perguntar(mensagem)) return;
      if (noId === 'fim-solto') setFimSolto(null);
      else if (ids.length) salvarPosicoes(ids.map((id) => ({ tipo: 'fim', id, limpar: true })));
      aoSelecionar?.(null);
      return;
    }
    if (noId.startsWith('decisao-solta-')) {
      const id = noId.slice('decisao-solta-'.length);
      if (!await perguntar('Excluir a decisão?')) return;
      setDados(comPercurso({ ...atual, decisoesSoltas: (atual.decisoesSoltas || []).filter((item) => item.id !== id) }));
      aoSelecionar?.(null);
      filaGravacao.current.enfileirar(async () => {
        try {
          const exclusao = await fluxoApi.excluirDecisaoSolta(idProtocolo, id);
          if (!exclusao.persistido) { setErro(t('Não foi possível excluir a decisão.')); setDados(atual); }
        } catch (falha) { setErro(falha.message); setDados(atual); }
      });
      return;
    }
    if (noId.startsWith('decisao-')) {
      const partes = noId.match(/^decisao-(.+)-(\d+)$/);
      const origem = partes?.[1];
      const indice = Number(partes?.[2]);
      const remover = atual.ligacoes.filter((item) => item.origem === origem && item.tipo === 'T')[indice];
      if (!origem || !remover) return;
      if (!await perguntar('Excluir a decisão e 1 ligação?')) return;
      gravarLigacoes(atual.ligacoes.filter((item) => item !== remover), [origem]);
      return;
    }
    if (noId.startsWith('paralelo-')) {
      const origem = noId.slice('paralelo-'.length);
      const saidas = atual.ligacoes.filter((item) => item.origem === origem && item.tipo !== 'T');
      const quantidade = saidas.length;
      if (!await perguntar(`Excluir o paralelo e ${quantidade} ${quantidade === 1 ? 'ligação' : 'ligações'}?`)) return;
      const removidas = new Set(saidas);
      gravarLigacoes(atual.ligacoes.filter((item) => !removidas.has(item)), [origem]);
      return;
    }
    document.querySelector('.protocolos-novo-fluxo')?.dispatchEvent(new CustomEvent('remover-bloco', { detail: { id: noId } }));
  };
  useEffect(() => {
    if (!editavel) return undefined;
    const aoTecla = (evento) => {
      if (evento.key !== 'Delete' && evento.key !== 'Backspace') return;
      if (evento.target?.closest?.('input, textarea, select, [contenteditable="true"]')) return;
      excluirRef.current?.(evento);
    };
    window.addEventListener('keydown', aoTecla);
    return () => window.removeEventListener('keydown', aoTecla);
  }, [editavel]);

  return <div className={`protocolos-novo-fluxo${editavel ? ' fluxo-novo-editavel' : ''}${blocoArmado ? ' fluxo-novo-posicionando' : ''}`} onDragOver={(evento) => editavel && evento.preventDefault()}
    onDrop={(evento) => { evento.preventDefault(); if (editavel) {
      const posicao = reactFlow.screenToFlowPosition({ x: evento.clientX, y: evento.clientY });
      const alvo = edges.find((aresta) => {
        const origem = nodes.find((no) => no.id === aresta.source);
        const destino = nodes.find((no) => no.id === aresta.target);
        if (!origem || !destino) return false;
        const meioX = (origem.position.x + destino.position.x) / 2 + 115;
        const meioY = (origem.position.y + destino.position.y) / 2 + 70;
        return Math.hypot(posicao.x - meioX, posicao.y - meioY) < 75;
      })?.id;
      const tipoBloco = evento.dataTransfer.getData('application/argousforms-bloco');
      const ponto = { x: Math.round(posicao.x / 20) * 20, y: Math.round(posicao.y / 20) * 20 };
      if (tipoBloco === 'F') { setFimSolto(ponto); aoBlocoPosicionado?.(); return; }
      if (tipoBloco === 'J' || tipoBloco === 'T') { adicionarEtapa(tipoBloco, ponto); aoBlocoPosicionado?.(); return; }
      adicionarEtapa(tipoBloco, ponto, alvo || 'nova');
    } }}>
    {erro && <Alert severity="error" className="fluxo-novo-erro" onClose={() => setErro('')}>{erro}</Alert>}
    {salvando && <span className="fluxo-novo-salvando">{t('Salvando…')}</span>}
    <ReactFlow nodes={nodes} edges={edges} nodeTypes={tiposDeNo} edgeTypes={tiposDeLigacao}
      onNodesChange={onNodesChange} onEdgesChange={onEdgesChange} onNodeDragStop={editavel ? mover : undefined}
      onNodeClick={(_, node) => { setArestaSelecionada(null); aoSelecionar?.(node.id); }}
      onEdgeClick={(_, aresta) => { setArestaSelecionada(aresta.id); aoSelecionar?.(null); }}
      onPaneClick={(evento) => {
        if (editavel && (blocoArmado === 'E' || blocoArmado === 'F' || blocoArmado === 'J' || blocoArmado === 'T')) {
          const posicao = reactFlow.screenToFlowPosition({ x: evento.clientX, y: evento.clientY });
          const ponto = { x: Math.round(posicao.x / 20) * 20, y: Math.round(posicao.y / 20) * 20 };
          if (blocoArmado === 'F') setFimSolto(ponto);
          else adicionarEtapa(blocoArmado, ponto, 'nova');
          aoBlocoPosicionado?.();
          return;
        }
        setArestaSelecionada(null);
        aoSelecionar?.(null);
      }} nodesDraggable={editavel} nodesConnectable={editavel} elementsSelectable={editavel}
      onConnect={editavel ? onConnect : undefined} onEdgesDelete={editavel ? onEdgesDelete : undefined} edgesReconnectable={editavel}
      onMoveEnd={(evento, vista) => { if (evento) gravarVisao(vista); }}
      defaultViewport={visaoGuardada(dados) ? { x: Number(dados.visaoX), y: Number(dados.visaoY), zoom: Number(dados.zoom) } : undefined}
      fitView={!visaoGuardada(dados)} fitViewOptions={{ padding: 0.22, maxZoom: 1 }} proOptions={{ hideAttribution: true }} deleteKeyCode={null}>
      <Background gap={20} size={1} color="#d5dcd8" />
    </ReactFlow>
    {!dados.etapas.length && <div className="fluxo-novo-primeira">
      <div className="fluxo-novo-primeira-dica">
        <strong>{t('Adicione a primeira etapa')}</strong><small>{t('Clique em Etapa à esquerda e depois no canvas')}</small>
      </div>
      <div className="fluxo-novo-passos"><button type="button" aria-label={t('Fechar dica')} onClick={(evento) => evento.currentTarget.parentElement.remove()}>×</button>
        <strong>{t('Seu protocolo em 3 passos')}</strong><span>1. {t('Adicione etapas')}</span><span>2. {t('Configure formulários e responsáveis')}</span><span>3. {t('Revise e publique')}</span></div>
    </div>}
    <Controles editavel={editavel} aoOrganizar={organizar} tipoLigacao={dados.tipoLigacao} aoTipo={trocarTipoLigacao} aoVisao={gravarVisao} />
  </div>;
}

export default function FluxoNovo(props) {
  return <ReactFlowProvider key={props.idVersao || 'fluxo'}><FluxoNovoInterno {...props} /></ReactFlowProvider>;
}
