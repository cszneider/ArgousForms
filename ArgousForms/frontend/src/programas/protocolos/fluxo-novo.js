'use client';

import { useCallback, useEffect, useRef, useState } from 'react';
import { Alert } from '@mui/material';
import { Background, BaseEdge, EdgeLabelRenderer, Handle, NodeResizer, Position, ReactFlow, ReactFlowProvider, getSmoothStepPath, getStraightPath, useEdgesState, useNodesState, useReactFlow } from '@xyflow/react';
import '@xyflow/react/dist/style.css';
import { confirmar } from '../../components/confirmacao.js';
import { useI18n } from '../../components/i18n/i18n.js';
import { createId } from '../../utils/uid.js';
import { executar } from '../login/autenticacao.js';
import './fluxo-novo.css';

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
    if (etapa.tipoBloco === 'E' && !saidas.length && (etapa.fimX == null || etapa.fimY == null)) {
      ausentes.push({ tipo: 'fim', id: etapa.id, ...livre(Number(etapa.x ?? 280) + 28,
        Number(etapa.y ?? 160) + 190, 180, 48) });
    }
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
      if (item.tipo === 'fim') { proxima.fimX = item.x; proxima.fimY = item.y; }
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
  const tamanho = alteradas.find((item) => item.tipo === 'tamanhoDecisao');
  if (tamanho) tamanhoDecisao = tamanho.tamanho;
  return { ...dados, etapas, ligacoes, tamanhoDecisao };
}

function CartaoEtapa({ data, selected }) {
  const responsaveis = data.destinatarios?.filter((item) => (item.tpPapel || 'R') === 'R') || [];
  const pendente = !responsaveis.length || data.politicaUnicos && responsaveis.every((item) => (item.tpReferencia || 'F') === 'F' && item.idUsuarioSistema);
  const resumo = responsaveis.length ? resumoRegra(responsaveis[0], data.catalogo) + (responsaveis.length > 1 ? ` +${responsaveis.length - 1}` : '') : 'Sem responsável';
  return <button type="button" className={`fluxo-novo-cartao${selected ? ' selecionado' : ''}${pendente ? ' pendente' : ''}${data.altura && data.altura < 75 ? ' compacto' : ''}`}
    style={{ width: data.largura || 232, height: data.altura || undefined }}
    tabIndex={0} onKeyDown={(evento) => {
      if (evento.key === 'Enter') data.aoSelecionar?.(data.id);
      if (evento.key === 'Delete' && data.editavel) data.aoRemover?.(data.id);
    }} aria-label={`Etapa ${data.titulo}`}>
    {data.editavel && <NodeResizer minWidth={120} minHeight={48} isVisible={selected} handleClassName="fluxo-novo-alca"
      onResizeEnd={(_, tamanho) => data.aoRedimensionarEtapa?.(data.id, tamanho)} />}
    <Handle type="target" position={Position.Top} isConnectable={false} />
    <span className="fluxo-novo-tipo">● ETAPA</span>
    <strong>{data.titulo}</strong>
    <small>{resumo} · {data.formularioNome || 'Formulário pendente'}</small>
    {data.prazo > 0 && <small>Prazo: {data.prazo} {data.unidadePrazo === 'U' ? 'dias úteis' : data.unidadePrazo === 'H' ? 'horas' : 'dias corridos'}</small>}
    {!responsaveis.length && <em>Sem responsável</em>}
    {responsaveis.length > 0 && pendente && <em>Inclua uma regra alternativa</em>}
    <Handle type="source" position={Position.Bottom} isConnectable={false} />
  </button>;
}

function CartaoInicio({ data, selected }) {
  return <button type="button" className={`fluxo-novo-cartao fluxo-novo-inicio${selected ? ' selecionado' : ''}${data.pendente ? ' pendente' : ''}${data.altura && data.altura < 75 ? ' compacto' : ''}`}
    style={{ width: data.largura || 232, height: data.altura || undefined }} aria-label={`Início ${data.titulo}`}>
    {data.editavel && <NodeResizer minWidth={120} minHeight={48} isVisible={selected} handleClassName="fluxo-novo-alca"
      onResizeEnd={(_, tamanho) => data.aoRedimensionarEtapa?.(data.id, tamanho)} />}
    <span className="fluxo-novo-tipo">INÍCIO</span><strong>{data.titulo}</strong>
    <small className={data.pendente ? 'fluxo-novo-aviso' : ''}>Abre: {data.abre}</small><Handle type="source" position={Position.Bottom} isConnectable={false} /></button>;
}

function CartaoConcentrador({ data, selected }) {
  return <button type="button" className={`fluxo-novo-cartao fluxo-novo-concentrador${selected ? ' selecionado' : ''}`} tabIndex={0}
    onKeyDown={(evento) => { if (evento.key === 'Enter') data.aoSelecionar?.(data.id); if (evento.key === 'Delete' && data.editavel) data.aoRemover?.(data.id); }}>
    <Handle type="target" position={Position.Top} isConnectable={false} /><span className="fluxo-novo-tipo">⑂ CONCENTRADOR</span>
    <strong>{data.titulo || 'Junção'}</strong><small>Aguarda os ramos ativos</small>
    <Handle type="source" position={Position.Bottom} isConnectable={false} /></button>;
}

function Losango({ selected, data }) {
  return <div className={`fluxo-novo-losango${selected ? ' selecionado' : ''}${data?.pendente ? ' pendente' : ''}`}
    style={{ width: data.tamanho, height: data.tamanho }} title={data?.pendente ? 'Condição ainda não definida' : data.teste}
    aria-label={data?.pendente ? 'Decisão sem condição' : `Decisão: ${data.teste}`}>
    <Handle type="target" position={Position.Top} isConnectable={false} />
    <span>?</span>
    <Handle id="sim" type="source" position={Position.Left} isConnectable={false} />
    <Handle id="nao" type="source" position={Position.Right} isConnectable={false} />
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
    <Handle type="target" position={Position.Top} isConnectable={false} />{data.pendente && <span title="Defina o resultado padrão" className="fluxo-novo-fim-aviso">!</span>}
    <strong>{data.resultado === 'N' ? '✕ ' : data.resultado === 'P' ? '✓ ' : ''}{data.titulo}</strong>
    {data.gestorFinaliza && <small>Gestor confirma · {data.gestoresElegiveis || 0} regras</small>}</button>;
}

const tiposDeNo = { etapa: CartaoEtapa, inicio: CartaoInicio, concentrador: CartaoConcentrador, decisao: Losango, paralelo: Paralelo, fim: Final };

function Ligacao({ id, data, ...coordenadas }) {
  const [caminho, x, y] = data?.vertical ? getStraightPath(coordenadas) : getSmoothStepPath({ ...coordenadas, borderRadius: 0 });
  return <><BaseEdge id={id} path={caminho} style={{ stroke: '#9db0a8', strokeWidth: 2 }} />
    {data?.rotulo && <EdgeLabelRenderer><span className="fluxo-novo-rotulo" style={{ left: x, top: y - 24 }}>{data.rotulo}</span></EdgeLabelRenderer>}
    {data?.editavel && !data?.ocultarMais && <EdgeLabelRenderer><button type="button" className="fluxo-novo-mais-ligacao"
      style={{ left: x, top: y }} aria-label="Adicionar bloco nesta ligação" onClick={(evento) => { evento.stopPropagation(); data.aoAdicionar?.(id); }}>+</button></EdgeLabelRenderer>}
  </>;
}

const tiposDeLigacao = { fluxo: Ligacao };

function montarGrafo(dados, formularios, gestorFinaliza, gestoresElegiveis, catalogo, editavel, aoSelecionar, aoAdicionar, aoRemover, aoRedimensionar, aoRedimensionarEtapa, titulo) {
  const etapas = dados?.etapas || [];
  const ligacoes = dados?.ligacoes || [];
  const posicoesIniciais = new Map(calcularPosicoesIniciais(dados).map((item) => [`${item.tipo}:${item.id}`, item]));
  const primeira = etapas.find((etapa) => etapa.id === dados?.inicio) || etapas.find((etapa) => etapa.tipoBloco !== 'J');
  const nos = etapas.map((etapa) => ({ id: etapa.id, type: etapa.id === primeira?.id ? 'inicio' : etapa.tipoBloco === 'J' ? 'concentrador' : 'etapa',
    position: { x: Number(etapa.x ?? posicoesIniciais.get(`etapa:${etapa.id}`)?.x ?? 280),
      y: Number(etapa.y ?? posicoesIniciais.get(`etapa:${etapa.id}`)?.y ?? 160) },
    style: etapa.tipoBloco === 'E' ? { width: etapa.largura || 232, height: etapa.altura || (etapa.id === primeira?.id ? 76 : 92) } : undefined,
    data: { ...etapa, catalogo, politicaUnicos: dados?.permitirDestinatariosUnicos === false,
      formularioNome: formularios.find((formulario) => formulario.id === etapa.formularioId)?.titulo,
      abre: etapa.destinatarios?.length ? resumoRegra(etapa.destinatarios[0], catalogo) : 'Defina quem pode abrir',
      pendente: !etapa.destinatarios?.length, editavel, aoSelecionar, aoRemover, aoRedimensionarEtapa }, draggable: editavel, selected: false }));
  const arestas = [];
  const adicionarAresta = (id, origem, destino, rotulo = '', ocultarMais = false, vertical = false, sourceHandle) => arestas.push({ id, source: origem, target: destino, sourceHandle,
    type: 'fluxo', data: { rotulo, editavel, aoAdicionar, ocultarMais, vertical } });

  if (!primeira) {
    nos.push({ id: 'inicio-visual', type: 'inicio', position: { x: 280, y: 32 }, data: { titulo: titulo || 'Novo Protocolo', abre: 'Defina quem pode abrir', pendente: true }, draggable: false });
    nos.push({ id: 'fim-vazio', type: 'fim', position: { x: 320, y: 480 }, data: { titulo: 'Fim', gestorFinaliza, gestoresElegiveis }, draggable: false });
    return { nodes: nos, edges: arestas };
  }

  for (const etapa of etapas) {
    const saidas = ligacoes.filter((ligacao) => ligacao.origem === etapa.id);
    const decisao = saidas.some((ligacao) => ligacao.tipo === 'T');
    const paralelo = saidas.length > 1 && !decisao;
    if (decisao) {
      const testes = saidas.filter((ligacao) => ligacao.tipo === 'T');
      const alternativa = saidas.at(-1);
      testes.forEach((ligacao, indice) => {
        const id = `decisao-${etapa.id}-${indice}`;
        const proximo = indice + 1 < testes.length ? `decisao-${etapa.id}-${indice + 1}` : alternativa?.destino;
        const tamanho = Math.max(48, Number(dados.tamanhoDecisao) || 72);
        nos.push({ id, type: 'decisao', position: { x: Number(ligacao.x ?? posicoesIniciais.get(`decisao:${ligacao.id}`)?.x ?? (Number(etapa.x ?? 280) + 80 + indice * 180)),
          y: Number(ligacao.y ?? posicoesIniciais.get(`decisao:${ligacao.id}`)?.y ?? (Number(etapa.y ?? 160) + 140 + indice * 130)) },
          data: { pendente: !ligacao.teste || ligacao.teste === 'false', teste: ligacao.teste, tamanho, editavel, aoRedimensionar },
          style: { width: tamanho, height: tamanho }, draggable: editavel });
        if (!indice) adicionarAresta(`entrada-${id}`, etapa.id, id, '', true);
        adicionarAresta(`sim-${id}`, id, ligacao.destino, ligacao.rotulo || 'Sim', true, false, 'sim');
        if (proximo) adicionarAresta(`nao-${id}`, id, proximo, indice + 1 < testes.length ? '' : alternativa?.rotulo || 'Não', true, false, 'nao');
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
    if (etapa.tipoBloco === 'J' || saidas.length) continue;
    nos.push({ id: `fim-${etapa.id}`, type: 'fim', position: { x: Number(etapa.fimX ?? posicoesIniciais.get(`fim:${etapa.id}`)?.x ?? (Number(etapa.x ?? 280) + 28)),
      y: Number(etapa.fimY ?? posicoesIniciais.get(`fim:${etapa.id}`)?.y ?? (Number(etapa.y ?? 160) + 190)) },
      data: { titulo: etapa.resultadoPadrao === 'N' ? 'Fim · Reprovado' : etapa.resultadoPadrao === 'P' ? 'Fim · Concluído' : 'Fim',
        resultado: etapa.resultadoPadrao, pendente: !etapa.resultadoPadrao, gestorFinaliza, gestoresElegiveis }, draggable: editavel });
    adicionarAresta(`saida-${etapa.id}`, etapa.id, `fim-${etapa.id}`, '', true, true);
  }
  return { nodes: nos, edges: arestas };
}

function Controles({ editavel, aoOrganizar }) {
  const { t } = useI18n();
  const fluxo = useReactFlow();
  const [zoom, setZoom] = useState(100);
  return <div className="fluxo-novo-controles">
    <button type="button" aria-label={t('Diminuir zoom')} onClick={() => { fluxo.zoomOut(); setZoom(Math.round(fluxo.getZoom() * 100 / 1.2)); }}>−</button>
    <span>{zoom}%</span>
    <button type="button" aria-label={t('Aumentar zoom')} onClick={() => { fluxo.zoomIn(); setZoom(Math.round(fluxo.getZoom() * 100 * 1.2)); }}>+</button>
    <i aria-hidden="true" />
    <button type="button" onClick={() => { fluxo.fitView({ padding: 0.22, maxZoom: 1, duration: 250 }); setTimeout(() => setZoom(Math.round(fluxo.getZoom() * 100)), 280); }}>{t('Ajustar à tela')}</button>
    {editavel && <button type="button" onClick={aoOrganizar}>{t('Organizar')}</button>}
  </div>;
}

function FluxoNovoInterno({ fluxo, formularios, gestorFinaliza, gestoresElegiveis, editavel, selecionado, aoSelecionar, idProtocolo, idVersao, aoFluxoSalvo, aoPosicoesSalvas, aoSoltosAlterados, aoErro, titulo }) {
  const { t } = useI18n();
  const [dados, setDados] = useState(fluxo || { etapas: [], ligacoes: [], inicio: null });
  const [soltos, setSoltos] = useState([]);
  const [nodes, setNodes, onNodesChange] = useNodesState([]);
  const [edges, setEdges, onEdgesChange] = useEdgesState([]);
  const [menu, setMenu] = useState(null);
  const [erro, setErro] = useState('');
  const [salvando, setSalvando] = useState(false);
  const [catalogo, setCatalogo] = useState({ usuarios: [], grupos: [], tags: [] });
  const [arrastoDecisao, setArrastoDecisao] = useState(null);
  const bloqueado = useRef(false);
  const salvarPosicoesRef = useRef(null);
  const geometriaTentada = useRef(new Set());
  const reactFlow = useReactFlow();

  useEffect(() => { const timer = setTimeout(() => setDados(fluxo || { etapas: [], ligacoes: [], inicio: null }), 0); return () => clearTimeout(timer); }, [fluxo]);
  useEffect(() => { aoSoltosAlterados?.(soltos); }, [soltos, aoSoltosAlterados]);
  useEffect(() => { geometriaTentada.current.clear(); const timer = setTimeout(() => setSoltos([]), 0); return () => clearTimeout(timer); }, [idProtocolo]);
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
    const grafo = montarGrafo({ ...dados, etapas: [...dados.etapas, ...soltos] }, formularios, gestorFinaliza,
      gestoresElegiveis, catalogo, editavel, selecionar, abrirMenu, remover, redimensionarDecisao, redimensionarEtapa, titulo);
    setNodes(grafo.nodes.map((node) => ({ ...node, selected: node.id === selecionado })));
    setEdges(grafo.edges);
  }, 0); return () => clearTimeout(timer); }, [dados, soltos, formularios, gestorFinaliza, gestoresElegiveis, catalogo,
    editavel, selecionar, abrirMenu, remover, redimensionarDecisao, redimensionarEtapa, titulo, selecionado, setNodes, setEdges]);
  useEffect(() => { const timer = setTimeout(() => reactFlow.fitView({ padding: 0.22, maxZoom: 1 }), 60); return () => clearTimeout(timer); }, [reactFlow, dados.etapas.length]);

  const salvar = useCallback(async (proximo) => {
    if (bloqueado.current) { setErro(t('Aguarde o salvamento anterior terminar.')); return false; }
    bloqueado.current = true;
    setSalvando(true);
    setErro('');
    aoErro?.('');
    try {
      const resposta = await executar('SALVAR_FLUXO_PROTOCOLO', { idProtocolo, ...proximo });
      const ids = resposta.idsEtapas || {};
      const salvo = { ...dados, ...proximo,
        etapas: proximo.etapas.map((etapa) => ({ ...etapa, id: ids[etapa.id] || etapa.id,
          formularioId: resposta.formulariosPorEtapa?.[etapa.id] || etapa.formularioId,
          criarFormulario: undefined,
          destinatarios: etapa.destinatarios?.map((regra) => ({ ...regra,
            idEtapaReferencia: ids[regra.idEtapaReferencia] || regra.idEtapaReferencia })) })),
        ligacoes: proximo.ligacoes.map((ligacao, indice) => ({ ...ligacao,
          id: resposta.idsLigacoes?.[indice] || ligacao.id,
          origem: ids[ligacao.origem] || ligacao.origem, destino: ids[ligacao.destino] || ligacao.destino })),
        inicio: ids[proximo.inicio] || proximo.inicio,
        formulariosCriados: resposta.formulariosCriados || [] };
      const prefixo = selecionado?.match(/^(decisao|paralelo|fim)-/)?.[0] || '';
      const idAntigo = prefixo === 'decisao-' ? selecionado.slice(prefixo.length).replace(/-\d+$/, '')
        : prefixo ? selecionado.slice(prefixo.length) : selecionado === 'inicio-visual' ? dados.inicio : selecionado;
      const sufixo = selecionado?.startsWith('decisao-') ? `-${selecionado.split('-').at(-1)}` : '';
      const novoId = ids[idAntigo];
      aoSelecionar?.(selecionado === 'inicio-visual' ? selecionado : novoId ? `${prefixo}${novoId}${sufixo}` : null);
      setDados(salvo);
      aoFluxoSalvo?.(salvo);
      return true;
    } catch (falha) { setErro(falha.message); aoErro?.(falha.message); setDados({ ...dados }); return false; }
    finally { bloqueado.current = false; setSalvando(false); }
  }, [dados, idProtocolo, aoFluxoSalvo, aoSelecionar, aoErro, selecionado, t]);

  async function salvarPosicoes(alteradas) {
    if (!dados.geometriaLivre) { setErro(t('Atualize o servidor para salvar posições e tamanhos do fluxo.')); return; }
    if (!idVersao) { setErro(t('A versão do rascunho não está disponível. Atualize o Protocolo.')); return; }
    if (bloqueado.current) { setErro(t('Aguarde o salvamento anterior terminar.')); return; }
    bloqueado.current = true;
    setSalvando(true);
    setErro('');
    const inicioGravacao = performance.now();
    try {
      await executar('SALVAR_POSICOES_FLUXO_PROTOCOLO', { idProtocolo, idVersao, posicoes: alteradas });
      const respostaRecebida = performance.now();
      const atualizado = aplicarGeometria(dados, alteradas);
      setDados(atualizado);
      aoPosicoesSalvas?.(atualizado);
      if (import.meta.env.DEV) requestAnimationFrame(() => console.info('SALVAR_POSICOES_FLUXO_PROTOCOLO navegador:',
        `requisicao=${Math.round(respostaRecebida - inicioGravacao)} ms,`,
        `estado_e_pintura=${Math.round(performance.now() - respostaRecebida)} ms`));
    } catch (falha) { setErro(falha.message); setDados({ ...dados }); }
    finally { bloqueado.current = false; setSalvando(false); }
  }
  useEffect(() => { salvarPosicoesRef.current = salvarPosicoes; });

  useEffect(() => {
    if (!editavel || !dados.geometriaLivre || !dados.etapas.length || bloqueado.current) return;
    const ausentes = calcularPosicoesIniciais(dados);
    if (ausentes.length) {
      const chave = ausentes.map((item) => `${item.tipo}:${item.id}`).join('|');
      if (geometriaTentada.current.has(chave)) return;
      const timer = setTimeout(() => { geometriaTentada.current.add(chave); salvarPosicoesRef.current?.(ausentes); }, 0);
      return () => clearTimeout(timer);
    }
  }, [dados, editavel]);

  const salvarDestinatarios = useCallback(async (idEtapa, destinatarios) => {
    if (bloqueado.current) { setErro(t('Aguarde o salvamento anterior terminar.')); return; }
    bloqueado.current = true;
    setSalvando(true);
    setErro('');
    aoErro?.('');
    try {
      const salvo = await executar('SALVAR_DESTINATARIOS_ETAPA', { idProtocolo, idEtapa, destinatarios });
      setDados(salvo);
      aoFluxoSalvo?.(salvo);
    } catch (falha) { setErro(falha.message); aoErro?.(falha.message); }
    finally { bloqueado.current = false; setSalvando(false); }
  }, [idProtocolo, aoFluxoSalvo, aoErro, t]);

  async function organizar() {
    if (!await confirmar({ titulo: t('Organizar fluxo'), mensagem: t('Reorganizar todas as posições do fluxo?') })) return;
    const niveis = new Map();
    if (dados.inicio) niveis.set(dados.inicio, 0);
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
      if (etapa.tipoBloco === 'E' && !saidas.length) geometria.push({ tipo: 'fim', id: etapa.id,
        x: etapa.x + 28, y: etapa.y + 190 });
    }
    await salvarPosicoes(geometria);
  }

  function mover(_, no) {
    const x = Math.round(no.position.x);
    const y = Math.round(no.position.y);
    if (no.id.startsWith('decisao-')) {
      const partes = no.id.match(/^decisao-(.+)-(\d+)$/);
      const teste = dados.ligacoes.filter((ligacao) => ligacao.origem === partes?.[1] && ligacao.tipo === 'T')[Number(partes?.[2])];
      if (teste?.id) salvarPosicoes([{ tipo: 'decisao', id: teste.id, x, y }]);
      else { setErro(t('Não foi possível identificar a decisão para salvar sua posição.')); setDados({ ...dados }); }
      return;
    }
    if (no.id.startsWith('fim-')) {
      const id = no.id.slice(4);
      salvarPosicoes([{ tipo: 'fim', id, x, y }]);
      return;
    }
    if (soltos.some((etapa) => etapa.id === no.id)) {
      setSoltos((atuais) => atuais.map((etapa) => etapa.id === no.id ? { ...etapa,
        x: Math.round(no.position.x / 20) * 20, y: Math.round(no.position.y / 20) * 20 } : etapa));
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
    const adicionar = (evento) => setMenu(evento.detail?.ligacao || 'nova');
    const atualizar = (evento) => {
      const { id, alteracoes } = evento.detail || {};
      if (!id || !alteracoes) return;
      if (soltos.some((etapa) => etapa.id === id)) {
        setSoltos((atuais) => atuais.map((etapa) => etapa.id === id ? { ...etapa, ...alteracoes } : etapa));
        return;
      }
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
      if (soltos.some((etapa) => etapa.id === id)) {
        setSoltos((atuais) => atuais.filter((etapa) => etapa.id !== id));
        aoSelecionar?.(null);
        return;
      }
      const nomeBloco = dados.etapas.find((etapa) => etapa.id === id)?.titulo || 'este bloco';
      confirmar({ titulo: t('Remover do fluxo'), mensagem: `Remover “${nomeBloco}” do fluxo?`, perigo: true }).then((aceito) => {
        if (!aceito) return;
        const entradas = dados.ligacoes.filter((ligacao) => ligacao.destino === id);
        const saidas = dados.ligacoes.filter((ligacao) => ligacao.origem === id);
        const ligacoes = dados.ligacoes.filter((ligacao) => ligacao.origem !== id && ligacao.destino !== id);
        if (entradas.length === 1 && saidas.length === 1) ligacoes.push({ ...entradas[0], destino: saidas[0].destino });
        const etapas = dados.etapas.filter((etapa) => etapa.id !== id);
        aoSelecionar?.(null);
        setDados({ ...dados, etapas, ligacoes });
        if (etapas.every((etapa) => etapa.tipoBloco === 'J' || etapa.formularioId)) salvar({ ...dados, etapas, ligacoes,
          inicio: dados.inicio === id ? saidas[0]?.destino || null : dados.inicio });
      });
    };
    elemento.addEventListener('adicionar-bloco', adicionar);
    elemento.addEventListener('atualizar-bloco', atualizar);
    elemento.addEventListener('atualizar-ligacoes', atualizarLigacoes);
    elemento.addEventListener('remover-estrutura', removerEstrutura);
    elemento.addEventListener('remover-bloco', excluir);
    return () => { elemento.removeEventListener('adicionar-bloco', adicionar); elemento.removeEventListener('atualizar-bloco', atualizar);
      elemento.removeEventListener('atualizar-ligacoes', atualizarLigacoes);
      elemento.removeEventListener('remover-estrutura', removerEstrutura);
      elemento.removeEventListener('remover-bloco', excluir); };
  }, [dados, soltos, t, aoSelecionar, salvar, salvarDestinatarios]);

  async function adicionarEtapa(tipo, posicao, alvo = menu) {
    const ligacaoMenu = alvo;
    setMenu(null);
    if (tipo === 'T' || tipo === 'J') {
      const aresta = edges.find((item) => item.id === ligacaoMenu);
      if (!aresta || aresta.source === 'inicio-visual' || aresta.source.startsWith('decisao-')
        || aresta.source.startsWith('paralelo-')) {
        setErro(t('Escolha uma ligação que sai diretamente de uma etapa.'));
        return;
      }
      const origem = aresta.source;
      const etapaOrigem = dados.etapas.find((item) => item.id === origem);
      const baseX = Number(etapaOrigem?.x) || 280;
      const baseY = Number(etapaOrigem?.y) || 160;
      const destino = dados.etapas.some((item) => item.id === aresta.target) ? aresta.target : null;
      const ligacoesBase = dados.ligacoes.filter((item) => item.origem !== origem || item.destino !== destino);
      if (tipo === 'T') {
        const caminhos = [{ origem, destino: destino || createId(), tipo: 'T', teste: 'false', rotulo: '' },
          { origem, destino: destino || createId(), tipo: 'E', rotulo: '' }];
        const novas = destino ? [] : caminhos.map((item, indice) => ({ id: item.destino, tipoBloco: 'E', titulo: indice ? 'Outro caminho' : 'Novo caminho',
          criarFormulario: true, destinatarios: [], documentos: [], x: baseX + (indice ? 155 : -155), y: baseY + 230 }));
        await salvar({ ...dados, etapas: [...dados.etapas, ...novas], ligacoes: [...ligacoesBase, ...caminhos] });
        return;
      }
      const primeira = createId();
      const segunda = createId();
      const juncao = createId();
      const ultima = destino || createId();
      const novos = [
        { id: primeira, tipoBloco: 'E', titulo: 'Ramo 1', criarFormulario: true, destinatarios: [], documentos: [], x: baseX - 155, y: baseY + 230 },
        { id: segunda, tipoBloco: 'E', titulo: 'Ramo 2', criarFormulario: true, destinatarios: [], documentos: [], x: baseX + 155, y: baseY + 230 },
        { id: juncao, tipoBloco: 'J', titulo: 'Junção', destinatarios: [], documentos: [], x: baseX, y: baseY + 450 },
        ...destino ? [] : [{ id: ultima, tipoBloco: 'E', titulo: 'Próxima etapa', criarFormulario: true,
          destinatarios: [], documentos: [], x: baseX, y: baseY + 670 }],
      ];
      await salvar({ ...dados, etapas: [...dados.etapas, ...novos], ligacoes: [...ligacoesBase,
        { origem, destino: primeira, tipo: 'E' }, { origem, destino: segunda, tipo: 'E' },
        { origem: primeira, destino: juncao, tipo: 'E' }, { origem: segunda, destino: juncao, tipo: 'E' },
        { origem: juncao, destino: ultima, tipo: 'E' }] });
      return;
    }
    if (tipo !== 'E') return;
    const id = createId();
    const etapa = { id, tipoBloco: 'E', titulo: 'Nova etapa', descricao: '', criarFormulario: true,
      destinatarios: [], documentos: [], x: posicao?.x ?? 280, y: posicao?.y ?? 160 + dados.etapas.length * 200 };
    const etapas = [...dados.etapas, etapa];
    let ligacoes = dados.ligacoes;
    let inicio = dados.inicio;
    if (!inicio) inicio = id;
    else if (ligacaoMenu && ligacaoMenu !== 'nova') {
      const origem = edges.find((aresta) => aresta.id === ligacaoMenu)?.source;
      const destino = edges.find((aresta) => aresta.id === ligacaoMenu)?.target;
      if (origem === 'inicio-visual' && destino) {
        inicio = id;
        ligacoes = [...ligacoes, { origem: id, destino, tipo: 'E' }];
      } else if (origem && destino && destino.startsWith('fim-'))
        ligacoes = [...ligacoes, { origem, destino: id, tipo: 'E' }];
      else if (origem && destino && origem !== 'inicio-visual') ligacoes = [...ligacoes.filter((ligacao) => ligacao.origem !== origem || ligacao.destino !== destino),
        { origem, destino: id, tipo: 'E' }, { origem: id, destino, tipo: 'E' }];
    }
    if (dados.etapas.length && ( !ligacaoMenu || ligacaoMenu === 'nova' )) {
      setSoltos((atuais) => [...atuais, { ...etapa, solto: true }]);
      aoSelecionar?.(id);
      return;
    }
    setDados({ etapas, ligacoes, inicio });
    aoSelecionar?.(id);
    if (inicio === id || ligacoes.some((ligacao) => ligacao.destino === id)) await salvar({ etapas, ligacoes, inicio });
  }

  async function conectarSolto(id, alvo = menu) {
    const etapa = soltos.find((item) => item.id === id);
    const aresta = edges.find((item) => item.id === alvo);
    if (!etapa || !aresta) return;
    const origem = aresta.source;
    const destino = aresta.target;
    if (origem.startsWith('decisao-') || origem.startsWith('paralelo-')) {
      setErro(t('Insira esta etapa numa ligação direta do fluxo.'));
      return;
    }
    let inicio = dados.inicio;
    let ligacoes = dados.ligacoes;
    if (origem === 'inicio-visual') {
      inicio = id;
      ligacoes = [...ligacoes, { origem: id, destino, tipo: 'E' }];
    } else if (destino.startsWith('fim-')) {
      ligacoes = [...ligacoes, { origem, destino: id, tipo: 'E' }];
    } else {
      ligacoes = [...ligacoes.filter((item) => item.origem !== origem || item.destino !== destino),
        { origem, destino: id, tipo: 'E' }, { origem: id, destino, tipo: 'E' }];
    }
    if (await salvar({ ...dados, etapas: [...dados.etapas, etapa], ligacoes, inicio })) {
      setSoltos((atuais) => atuais.filter((item) => item.id !== id));
      setMenu(null);
    }
  }

  return <div className="protocolos-novo-fluxo" onDragOver={(evento) => editavel && evento.preventDefault()}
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
      adicionarEtapa(evento.dataTransfer.getData('application/argousforms-bloco'),
        { x: Math.round(posicao.x / 20) * 20, y: Math.round(posicao.y / 20) * 20 }, alvo || 'nova');
    } }}>
    {erro && <Alert severity="error" className="fluxo-novo-erro" onClose={() => setErro('')}>{erro}</Alert>}
    {salvando && <span className="fluxo-novo-salvando">{t('Salvando…')}</span>}
    <ReactFlow nodes={nodes} edges={edges} nodeTypes={tiposDeNo} edgeTypes={tiposDeLigacao}
      onNodesChange={onNodesChange} onEdgesChange={onEdgesChange} onNodeDragStop={editavel ? mover : undefined}
      onNodeClick={(_, node) => aoSelecionar?.(node.id)}
      onPaneClick={() => aoSelecionar?.(null)} nodesDraggable={editavel} nodesConnectable={false}
      fitView fitViewOptions={{ padding: 0.22, maxZoom: 1 }} proOptions={{ hideAttribution: true }} deleteKeyCode={null}>
      <Background gap={20} size={1} color="#d5dcd8" />
    </ReactFlow>
    {!dados.etapas.length && <div className="fluxo-novo-primeira">
      <button type="button" disabled={!editavel} onClick={() => { setMenu('nova'); adicionarEtapa('E'); }}>
        <strong>+</strong>{t('Adicione a primeira etapa')}<small>{t('Clique aqui ou arraste um bloco da esquerda')}</small>
      </button>
      <div className="fluxo-novo-passos"><button type="button" aria-label={t('Fechar dica')} onClick={(evento) => evento.currentTarget.parentElement.remove()}>×</button>
        <strong>{t('Seu protocolo em 3 passos')}</strong><span>1. {t('Adicione etapas')}</span><span>2. {t('Configure formulários e responsáveis')}</span><span>3. {t('Revise e publique')}</span></div>
    </div>}
    {editavel && menu && <div className="fluxo-novo-menu">
      <strong>{t('Adicionar ao fluxo')}</strong>
      {soltos.map((etapa) => <button key={etapa.id} type="button" onClick={() => conectarSolto(etapa.id)}>
        {t('Conectar')} {etapa.titulo}</button>)}
      <button type="button" onClick={() => adicionarEtapa('E')}>{t('Etapa')}</button>
      <button type="button" onClick={() => adicionarEtapa('T')}>{t('Decisão')}</button>
      <button type="button" onClick={() => adicionarEtapa('J')}>{t('Em paralelo')}</button>
      <button type="button" onClick={() => setMenu(null)}>{t('Cancelar')}</button>
    </div>}
    <Controles editavel={editavel} aoOrganizar={organizar} />
  </div>;
}

export default function FluxoNovo(props) {
  return <ReactFlowProvider><FluxoNovoInterno {...props} /></ReactFlowProvider>;
}
