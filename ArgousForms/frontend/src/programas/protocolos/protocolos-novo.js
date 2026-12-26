'use client';

import { useCallback, useEffect, useState } from 'react';
import { Alert, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, TextField } from '@mui/material';
import { ArrowLeft, ChevronLeft, ChevronRight, FileText, GitBranch, History, Image, LayoutTemplate, MoreHorizontal, Play, Plus, Settings2, Variable } from 'lucide-react';
import { useI18n } from '../../components/i18n/i18n.js';
import { executar } from '../login/autenticacao.js';
import FluxoNovo from './fluxo-novo.js';
import PainelBlocoNovo from './painel-bloco-novo.js';
import { BibliotecaCamposNovo, BibliotecaFormulariosNovo, EditorFormularioNovo } from './formulario-novo.js';
import ModelosDocumentoNovo from './modelos-documento-novo.js';
import ConfiguracoesProtocoloNovo from './configuracoes-protocolo-novo.js';
import { regrasGestoresParaApi } from './regras-gestores-api.js';

const secoes = [
  { id: 'fluxo', nome: 'Fluxo', Icone: GitBranch },
  { id: 'biblioteca', nome: 'Biblioteca', Icone: LayoutTemplate },
  { id: 'configuracoes', nome: 'Configurações', Icone: Settings2 },
  { id: 'versoes', nome: 'Versões', Icone: History },
];

const CHAVE_PAINEL_ESQUERDO = 'argousforms.fluxo.painel-esquerdo';
const CHAVE_PAINEL_DIREITO = 'argousforms.fluxo.painel-direito';

function lerPainelRecolhido(chave) {
  try { return localStorage.getItem(chave) === 'recolhido'; } catch { return false; }
}

function gravarPainelRecolhido(chave, recolhido) {
  try { localStorage.setItem(chave, recolhido ? 'recolhido' : 'aberto'); } catch { /* o navegador bloqueou o armazenamento local */ }
}

function mesclarAlteracoesProtocolo(atual, alteracoes) {
  if (!atual || !alteracoes) return atual;
  const proximo = { ...atual };
  if (alteracoes.titulo != null) proximo.titulo = alteracoes.titulo;
  if (alteracoes.descricao != null) proximo.descricao = alteracoes.descricao;
  if (alteracoes.prefixo != null) proximo.prefixo = alteracoes.prefixo;
  if (alteracoes.sequencia != null) proximo.sequencia = alteracoes.sequencia;
  if (proximo.rascunho) {
    const rascunho = { ...proximo.rascunho };
    if (alteracoes.gestorFinaliza != null) rascunho.gestorFinaliza = alteracoes.gestorFinaliza;
    if (alteracoes.permiteConvidados != null) rascunho.permiteConvidados = alteracoes.permiteConvidados;
    proximo.rascunho = rascunho;
  }
  return proximo;
}

const biblioteca = [
  { id: 'campos', nome: 'Campos', Icone: Variable, chave: 'variaveis' },
  { id: 'formularios', nome: 'Formulários', Icone: LayoutTemplate, chave: 'formularios' },
  { id: 'documentos', nome: 'Modelos de documento', Icone: FileText, chave: 'documentos' },
  { id: 'imagens', nome: 'Imagens', Icone: Image, chave: 'recursosAtuais' },
];

export default function ProtocolosNovo({ usuarioId, usuarioPapeis = [], aoEditorAlterado, aoAbrirGestaoDocumentos }) {
  const { t } = useI18n();
  const [lista, setLista] = useState([]);
  const [protocolo, setProtocolo] = useState(null);
  const [publicado, setPublicado] = useState(null);
  const [versoesPublicadas, setVersoesPublicadas] = useState([]);
  const [fluxoRascunho, setFluxoRascunho] = useState(null);
  const [secao, setSecao] = useState('fluxo');
  const [itemBiblioteca, setItemBiblioteca] = useState('campos');
  const [carregando, setCarregando] = useState(true);
  const [erro, setErro] = useState('');
  const [novo, setNovo] = useState(false);
  const [tituloNovo, setTituloNovo] = useState('');
  const [descricaoNova, setDescricaoNova] = useState('');
  const [salvando, setSalvando] = useState(false);
  const [editandoTitulo, setEditandoTitulo] = useState(false);
  const [titulo, setTitulo] = useState('');
  const [menuAberto, setMenuAberto] = useState(false);
  const [prefixo, setPrefixo] = useState('');
  const [sequencia, setSequencia] = useState('A');
  const [blocoSelecionado, setBlocoSelecionado] = useState(null);
  const [erroFluxo, setErroFluxo] = useState('');
  const [blocoArmado, setBlocoArmado] = useState(null);
  const [painelEsquerdoRecolhido, setPainelEsquerdoRecolhido] = useState(() => lerPainelRecolhido(CHAVE_PAINEL_ESQUERDO));
  const [painelDireitoRecolhido, setPainelDireitoRecolhido] = useState(() => lerPainelRecolhido(CHAVE_PAINEL_DIREITO));
  const [listaPendencias, setListaPendencias] = useState(false);
  const [formularioAberto, setFormularioAberto] = useState(null);
  const [documentoAberto, setDocumentoAberto] = useState(null);
  const [salvamentoConfig, setSalvamentoConfig] = useState('');
  const aoErroFluxo = useCallback((mensagem) => setErroFluxo(mensagem), []);

  useEffect(() => {
    aoEditorAlterado?.(Boolean(protocolo));
    return () => aoEditorAlterado?.(false);
  }, [protocolo, aoEditorAlterado]);

  useEffect(() => {
    let ativo = true;
    executar('LISTAR_PROTOCOLOS').then((dados) => {
      if (ativo) setLista(dados.protocolos || []);
    }).catch((falha) => {
      if (ativo) setErro(falha.message);
    }).finally(() => {
      if (ativo) setCarregando(false);
    });
    return () => { ativo = false; };
  }, [usuarioId]);

  async function abrir(item) {
    setCarregando(true);
    setErro('');
    setSecao('fluxo');
    setItemBiblioteca('campos');
    setMenuAberto(false);
    setBlocoSelecionado(null);
    setFormularioAberto(null);
    try {
      if (item.temRascunho && item.proprio !== false) {
        const [dados, fluxoAtual, versaoAtual] = await Promise.all([
          executar('CONSULTAR_PROTOCOLO', { idProtocolo: item.id }),
          executar('CONSULTAR_FLUXO_PROTOCOLO', { idProtocolo: item.id }),
          item.versaoPublicada > 0
            ? executar('CONSULTAR_PROTOCOLO_PUBLICADO', { idProtocolo: item.id, numeroVersao: item.versaoPublicada })
            : Promise.resolve(null),
        ]);
        setProtocolo(dados);
        setFluxoRascunho(fluxoAtual);
        setVersoesPublicadas(versaoAtual?.versoes || []);
        setPublicado(null);
        setTitulo(dados.titulo);
        setPrefixo(dados.prefixo || '');
        setSequencia(dados.sequencia || 'A');
      } else if (item.versaoPublicada > 0) {
        const dados = await executar('CONSULTAR_PROTOCOLO_PUBLICADO', { idProtocolo: item.id, numeroVersao: item.versaoPublicada });
        setProtocolo({ ...item, titulo: dados.titulo, descricao: dados.descricao });
        setPublicado(dados);
        setVersoesPublicadas(dados.versoes || []);
        setFluxoRascunho(null);
        setTitulo(dados.titulo);
      } else {
        setErro(t('Este Protocolo não está disponível para consulta.'));
      }
    } catch (falha) {
      setErro(falha.message);
    } finally {
      setCarregando(false);
    }
  }

  async function criar() {
    if (!tituloNovo.trim()) return;
    setSalvando(true);
    setErro('');
    try {
      const criado = await executar('CRIAR_PROTOCOLO', { titulo: tituloNovo.trim(), descricao: descricaoNova.trim() });
      const dados = await executar('CONSULTAR_PROTOCOLO', { idProtocolo: criado.id });
      setLista((atual) => [{ id: dados.id, titulo: dados.titulo, descricao: dados.descricao, temRascunho: true, proprio: true, versaoPublicada: 0 }, ...atual]);
      setProtocolo(dados);
      setPublicado(null);
      setVersoesPublicadas([]);
      setFluxoRascunho(null);
      setSecao('fluxo');
      setTitulo(dados.titulo);
      setPrefixo(dados.prefixo || '');
      setSequencia(dados.sequencia || 'A');
      setNovo(false);
      setTituloNovo('');
      setDescricaoNova('');
    } catch (falha) {
      setErro(falha.message);
    } finally {
      setSalvando(false);
    }
  }

  async function salvarTitulo() {
    if (!titulo.trim() || titulo.trim() === protocolo.titulo) {
      setTitulo(protocolo.titulo);
      setEditandoTitulo(false);
      return;
    }
    setSalvando(true);
    setErro('');
    try {
      await executar('SALVAR_DADOS_PROTOCOLO', { idProtocolo: protocolo.id, titulo: titulo.trim() });
      setProtocolo((atual) => ({ ...atual, titulo: titulo.trim() }));
      setLista((atual) => atual.map((item) => item.id === protocolo.id ? { ...item, titulo: titulo.trim() } : item));
      setEditandoTitulo(false);
    } catch (falha) {
      setErro(falha.message);
    } finally {
      setSalvando(false);
    }
  }

  const rascunho = protocolo?.rascunho;
  const dados = rascunho || publicado;
  const versao = rascunho ? (protocolo.versaoPublicada || 0) + 1 : publicado?.numero || protocolo?.versaoPublicada;
  const podeCriar = usuarioPapeis.includes('CRIADOR_DE_PROTOCOLOS') || usuarioPapeis.includes('MODELADOR');
  const fluxo = rascunho ? fluxoRascunho : publicado?.fluxo;
  const fluxoPainel = fluxo;
  const temEtapas = Boolean(fluxo?.etapas?.length);
  const pendenciasFim = (fluxo?.etapas || []).filter((etapa) => etapa.tipoBloco === 'E'
    && !(fluxo?.ligacoes || []).some((ligacao) => ligacao.origem === etapa.id)
    && (etapa.fimX == null || etapa.fimY == null));
  const pendenciasDocumento = (dados?.documentos || []).flatMap((documento) => {
    if (documento.tipo !== 'P' && documento.tipo !== 'W') return [];
    return (documento.campos || []).filter((campo) => campo.idVariavel == null && campo.idAtributo == null).map((campo) => ({
      id: `${documento.id}:${campo.id}`,
      documentoId: documento.id,
      texto: `${documento.titulo}: ${campo.campoPdf || campo.marca || t('Retângulo')}`,
    }));
  });
  const prefixoPendente = Boolean(rascunho) && !/^[A-Z0-9]{2,6}$/.test(prefixo || '');
  const pastaPendente = Boolean(rascunho) && !(rascunho?.pasta || rascunho?.pastaCaminho);
  const pendencias = [
    ...pendenciasFim.map((etapa) => ({ id: etapa.id, texto: etapa.titulo || t('Etapa'), aoAbrir: () => { setSecao('fluxo'); setBlocoSelecionado(etapa.id); } })),
    ...pendenciasDocumento.map((item) => ({ id: item.id, texto: item.texto, aoAbrir: () => { setItemBiblioteca('documentos'); setSecao('biblioteca'); setDocumentoAberto(item.documentoId); } })),
    ...(prefixoPendente ? [{ id: 'config-prefixo', texto: t('Prefixo do número'), aoAbrir: () => setSecao('configuracoes') }] : []),
    ...(pastaPendente ? [{ id: 'config-pasta', texto: t('Pasta dos documentos'), aoAbrir: () => setSecao('configuracoes') }] : []),
  ];

  async function aposDescartarRascunho() {
    setProtocolo(null);
    setPublicado(null);
    setFluxoRascunho(null);
    setSalvamentoConfig('');
    try {
      const dadosLista = await executar('LISTAR_PROTOCOLOS');
      setLista(dadosLista.protocolos || []);
    } catch { /* lista atualizada na próxima visita */ }
  }
  function receberProtocolo(proximo) {
    setProtocolo((atual) => {
      const dadosProtocolo = typeof proximo === 'function' ? proximo(atual) : proximo;
      if (!dadosProtocolo) return atual;
      if (dadosProtocolo.alteracoes && !dadosProtocolo.rascunho) {
        return mesclarAlteracoesProtocolo(atual, dadosProtocolo.alteracoes);
      }
      if (!dadosProtocolo.rascunho) return atual;
      return { ...atual, ...dadosProtocolo, rascunho: { ...atual?.rascunho, ...dadosProtocolo.rascunho,
        recursosAtuais: dadosProtocolo.rascunho.recursosAtuais?.length ? dadosProtocolo.rascunho.recursosAtuais : (atual?.rascunho?.recursosAtuais || []) } };
    });
  }

  const refletirAlteracoesSalvas = useCallback((alteracoes) => {
    if (!alteracoes || !protocolo) return;
    if (alteracoes.titulo != null) {
      setTitulo(alteracoes.titulo);
      setLista((atual) => atual.map((item) => item.id === protocolo.id ? {
        ...item, titulo: alteracoes.titulo, ...(alteracoes.descricao != null ? { descricao: alteracoes.descricao } : {}),
      } : item));
    } else if (alteracoes.descricao != null) {
      setLista((atual) => atual.map((item) => item.id === protocolo.id ? { ...item, descricao: alteracoes.descricao } : item));
    }
    if (alteracoes.prefixo != null) setPrefixo(alteracoes.prefixo);
    if (alteracoes.sequencia != null) setSequencia(alteracoes.sequencia);
  }, [protocolo]);
  const abasVisiveis = rascunho ? temEtapas ? secoes : secoes.filter((item) => ['fluxo', 'configuracoes'].includes(item.id))
    : secoes.filter((item) => ['fluxo', 'versoes'].includes(item.id));
  function atualizarBloco(id, alteracoes) {
    document.querySelector('.protocolos-novo-fluxo')?.dispatchEvent(new CustomEvent('atualizar-bloco', { detail: { id, alteracoes } }));
  }

  function atualizarLigacoes(origem, ligacoes) {
    document.querySelector('.protocolos-novo-fluxo')?.dispatchEvent(new CustomEvent('atualizar-ligacoes', { detail: { origem, ligacoes } }));
  }

  function atualizarLados(idDecisao, lados) {
    document.querySelector('.protocolos-novo-fluxo')?.dispatchEvent(new CustomEvent('atualizar-lados', { detail: { idDecisao, lados } }));
  }

  function atualizarLadosEtapa(idEtapa, lados) {
    document.querySelector('.protocolos-novo-fluxo')?.dispatchEvent(new CustomEvent('atualizar-lados-etapa', { detail: { idEtapa, lados } }));
  }

  async function atualizarConclusao(gestorFinaliza) {
    try {
      const resposta = await executar('SALVAR_DADOS_PROTOCOLO', { idProtocolo: protocolo.id, gestorFinaliza });
      receberProtocolo(resposta);
    } catch (falha) { setErro(falha.message); }
  }

  async function atualizarGestores(regras) {
    try {
      await executar('SALVAR_GESTORES_ELEGIVEIS_PROTOCOLO', { idProtocolo: protocolo.id, regras: regrasGestoresParaApi(regras) });
      setProtocolo(await executar('CONSULTAR_PROTOCOLO', { idProtocolo: protocolo.id }));
    } catch (falha) { setErro(falha.message); }
  }

  async function editarPublicado() {
    setCarregando(true);
    setErro('');
    try {
      await executar('CRIAR_NOVA_VERSAO_PROTOCOLO', { idProtocolo: protocolo.id });
      await abrir({ id: protocolo.id, temRascunho: true, proprio: true, versaoPublicada: protocolo.versaoPublicada });
    } catch (falha) { setErro(falha.message); }
    finally { setCarregando(false); }
  }

  function abrirFormulario(idFormulario) {
    setFormularioAberto(idFormulario);
    setSecao('formulario');
  }

  async function atualizarDados() {
    const atualizado = await executar('CONSULTAR_PROTOCOLO', { idProtocolo: protocolo.id });
    setProtocolo(atualizado);
    return atualizado;
  }

  function mesclarFormularioGravado(idFormulario, salvo) {
    if (!idFormulario || !salvo) return;
    setProtocolo((atual) => {
      if (!atual?.rascunho) return atual;
      const formularios = (atual.rascunho.formularios || []).map((formulario) => formulario.id !== idFormulario ? formulario
        : { ...formulario, titulo: salvo.titulo, descricao: salvo.descricao, itens: salvo.itens });
      return { ...atual, rascunho: { ...atual.rascunho, formularios } };
    });
  }

  function selecionarEtapa(id) {
    setFormularioAberto(null);
    setSecao('fluxo');
    setBlocoSelecionado(id);
  }

  return <div className={`protocolos-novo${protocolo ? ' protocolos-novo-editor' : ''}`}>
    {erro && <Alert severity="error" onClose={() => setErro('')}>{erro}</Alert>}
    {!protocolo ? <>
      <header className="protocolos-novo-lista-cabecalho">
        <div><span className="eyebrow">{t('ÁREA DO CRIADOR')}</span><h1>{t('Protocolos')}</h1>
          <p>{t('Escolha um Protocolo para acompanhar sua estrutura.')}</p></div>
        {podeCriar && <Button variant="contained" startIcon={<Plus size={18} />} onClick={() => setNovo(true)}>{t('Criar Protocolo')}</Button>}
      </header>
      {carregando ? <p>{t('Carregando Protocolos...')}</p> : lista.length ? <div className="protocolos-novo-lista">
        {lista.map((item) => <button key={item.id} type="button" onClick={() => abrir(item)}
          disabled={item.temRascunho && item.proprio === false && !item.versaoPublicada}>
          <GitBranch size={22} /><span><strong>{item.titulo}</strong><small>{item.descricao || t('Sem descrição')}</small></span>
          <Chip size="small" label={t(item.temRascunho ? 'Rascunho' : 'Publicado')} color={item.temRascunho ? 'warning' : 'success'} />
        </button>)}
      </div> : <p>{t('Nenhum Protocolo disponível.')}</p>}
    </> : <>
      <header className="protocolos-novo-cabecalho">
        <div className="protocolos-novo-identidade">
          <button type="button" className="protocolos-novo-voltar" onClick={() => { setProtocolo(null); setPublicado(null); setEditandoTitulo(false); }}>
            <ArrowLeft size={17} />{t('Protocolos')}
          </button>
          <span className="protocolos-novo-separador" aria-hidden="true">/</span>
          {editandoTitulo ? <><TextField size="small" value={titulo} onChange={(evento) => setTitulo(evento.target.value)}
            onKeyDown={(evento) => { if (evento.key === 'Enter') salvarTitulo(); if (evento.key === 'Escape') setEditandoTitulo(false); }}
            slotProps={{ htmlInput: { 'aria-label': t('Nome apresentado do Protocolo') } }} />
            <Button size="small" onClick={salvarTitulo} disabled={salvando}>{t('Salvar')}</Button>
            <Button size="small" onClick={() => { setTitulo(protocolo.titulo); setEditandoTitulo(false); }} disabled={salvando}>{t('Cancelar')}</Button></>
            : <button type="button" className="protocolos-novo-titulo" disabled={!rascunho || salvando}
              title={rascunho ? t('Editar nome do Protocolo') : undefined} onClick={() => setEditandoTitulo(true)}>{protocolo.titulo}</button>}
          <span className={`protocolos-novo-versao ${rascunho ? 'rascunho' : 'publicada'}`}>{t(rascunho ? 'Rascunho' : 'Publicado')} · {t('versão')} {versao}</span>
        </div>
        <nav className="protocolos-novo-abas" aria-label={t('Seções do Protocolo')}>
          {abasVisiveis.map(({ id, nome }) => <button key={id} type="button" aria-current={secao === id ? 'page' : undefined}
            className={secao === id ? 'ativo' : ''} onClick={() => { setSecao(id); setFormularioAberto(null); }}>{t(nome)}</button>)}
        </nav>
        <div className="protocolos-novo-acoes">
          {secao === 'configuracoes' && salvamentoConfig && <span className="protocolos-novo-salvamento-auto">{salvamentoConfig}</span>}
          {rascunho ? <><Button size="small" variant="outlined" startIcon={<Play size={15} />} disabled title={t('Chega no T15')}>{t('Simular')}</Button>
            {pendencias.length > 0 && <div className="protocolos-novo-pendencias">
              <button type="button" aria-expanded={listaPendencias} onClick={() => setListaPendencias((atual) => !atual)}>
                {pendencias.length} {pendencias.length === 1 ? t('pendência') : t('pendências')}</button>
              {listaPendencias && <ul>{pendencias.map((item) => <li key={item.id}><button type="button" onClick={() => { item.aoAbrir(); setListaPendencias(false); }}>{item.texto}</button></li>)}</ul>}
            </div>}
            <Button size="small" variant="contained" disabled title={pendencias.length ? pendencias.map((item) => item.texto).join(', ') : t('A verificação das pendências será adicionada em uma próxima etapa.')}>{t('Publicar')}</Button></>
            : <><span className="protocolos-novo-somente-leitura">{t('Somente visualização')}</span>
              <Button size="small" variant="contained" onClick={editarPublicado} disabled={carregando}>{t('Editar')}</Button></>}
          <div className="protocolos-novo-menu">
            <button type="button" aria-label={t('Mais opções')} aria-expanded={menuAberto} onClick={() => setMenuAberto((atual) => !atual)}><MoreHorizontal size={20} /></button>
            {menuAberto && <div role="menu">
              {(protocolo?.versaoPublicada || 0) > 0 && rascunho && <button type="button" role="menuitem" onClick={() => { setMenuAberto(false); setSecao('configuracoes'); }}>
                {t('Descartar rascunho')}</button>}
            </div>}
          </div>
        </div>
      </header>
      <div className="protocolos-novo-area">
        {(secao === 'fluxo' || secao === 'biblioteca') && rascunho && <aside className={`protocolos-novo-blocos${painelEsquerdoRecolhido ? ' recolhido' : ''}`} aria-label={t('Blocos e biblioteca')}>
          <div className="protocolos-novo-painel-topo">
            {secao === 'fluxo' && !painelEsquerdoRecolhido && <h2>{t('ADICIONAR AO FLUXO')}</h2>}
            <button type="button" className="protocolos-novo-painel-recolher" aria-expanded={!painelEsquerdoRecolhido}
              aria-label={t(painelEsquerdoRecolhido ? 'Abrir painel' : 'Recolher painel')}
              onClick={() => { const proximo = !painelEsquerdoRecolhido; setPainelEsquerdoRecolhido(proximo); gravarPainelRecolhido(CHAVE_PAINEL_ESQUERDO, proximo); }}>
              {painelEsquerdoRecolhido ? <ChevronRight size={18} /> : <ChevronLeft size={18} />}
            </button>
          </div>
          {secao === 'fluxo' && [['E', 'Etapa', 'Alguém preenche um formulário'], ['T', 'Decisão', 'Desvia conforme uma condição'], ['J', 'Em paralelo', 'Etapas ao mesmo tempo'], ['F', 'Fim', 'Encerra uma etapa sem saída']]
            .map(([tipo, nome, descricao]) => <button key={tipo} type="button" draggable
              className={blocoArmado === tipo ? 'pressionado' : ''} aria-pressed={blocoArmado === tipo}
              title={painelEsquerdoRecolhido ? t(nome) : undefined} aria-label={painelEsquerdoRecolhido ? t(nome) : undefined}
              onDragStart={(evento) => evento.dataTransfer.setData('application/argousforms-bloco', tipo)}
              onClick={() => {
                if (tipo === 'E' || tipo === 'F' || tipo === 'J' || tipo === 'T') setBlocoArmado((atual) => atual === tipo ? null : tipo);
                else document.querySelector('.protocolos-novo-fluxo')?.dispatchEvent(new CustomEvent('adicionar-bloco', { detail: { tipo } }));
              }}>
              <span className={`protocolos-novo-bloco-icone tipo-${tipo}`}>{tipo === 'E' ? '●' : tipo === 'T' ? '◇' : tipo === 'F' ? 'Fim' : '⑂'}</span>
              {!painelEsquerdoRecolhido && <span><strong>{t(nome)}</strong><small>{t(descricao)}</small></span>}
            </button>)}
          {secao === 'fluxo' && <hr className="protocolos-novo-blocos-divisor" />}
          <button type="button" className={`protocolos-novo-bloco-biblioteca protocolos-novo-bloco-fluxo${secao === 'fluxo' ? ' ativo' : ''}`}
            aria-current={secao === 'fluxo' ? 'page' : undefined}
            title={painelEsquerdoRecolhido ? t('Fluxo') : undefined} aria-label={painelEsquerdoRecolhido ? t('Fluxo') : undefined}
            onClick={() => setSecao('fluxo')}>
            <GitBranch size={16} />{!painelEsquerdoRecolhido && <span>{t('Fluxo')}</span>}
          </button>
          {!painelEsquerdoRecolhido && <h2 className="protocolos-novo-biblioteca-titulo">{t('BIBLIOTECA DO PROTOCOLO')}</h2>}
          {biblioteca.map(({ id, nome, Icone, chave }) => <button key={id} type="button"
            className={`protocolos-novo-bloco-biblioteca${secao === 'biblioteca' && itemBiblioteca === id ? ' ativo' : ''}`}
            aria-current={secao === 'biblioteca' && itemBiblioteca === id ? 'page' : undefined}
            title={painelEsquerdoRecolhido ? t(nome) : undefined} aria-label={painelEsquerdoRecolhido ? t(nome) : undefined}
            onClick={() => { setItemBiblioteca(id); setSecao('biblioteca'); if (id !== 'documentos') setDocumentoAberto(null); }}><Icone size={16} />
            {!painelEsquerdoRecolhido && <><span>{t(nome)}</span><small>{dados?.[chave]?.length ?? 0}</small></>}</button>)}
          {secao === 'fluxo' && !painelEsquerdoRecolhido && <p>{t('Arraste um bloco para o fluxo ou clique em + numa conexão.')}</p>}
        </aside>}
        <main className={`protocolos-novo-conteudo${secao === 'formulario' ? ' formulario-aberto' : ''}${secao === 'fluxo' ? ' fluxo-visivel' : ''}`}>
          {carregando && <p>{t('Carregando Protocolo...')}</p>}
          {(secao === 'fluxo' || secao === 'biblioteca') && <div className={`protocolos-novo-fluxo-guarda${secao === 'fluxo' ? '' : ' oculto'}`}>
            <FluxoNovo fluxo={fluxo} formularios={dados?.formularios || []} gestorFinaliza={dados?.gestorFinaliza} gestoresElegiveis={dados?.gestoresElegiveis?.length || 0}
              editavel={Boolean(rascunho)} visivel={secao === 'fluxo'} selecionado={blocoSelecionado} aoSelecionar={setBlocoSelecionado}
              idProtocolo={protocolo.id} idVersao={rascunho?.id || fluxo?.idVersao} titulo={protocolo.titulo} aoErro={aoErroFluxo}
              blocoArmado={blocoArmado} aoBlocoPosicionado={() => setBlocoArmado(null)}
              aoAbrirDocumentos={() => { setItemBiblioteca('documentos'); setSecao('biblioteca'); setDocumentoAberto(null); }}
              aoPosicoesSalvas={setFluxoRascunho} aoFluxoSalvo={(salvo) => {
                const { idFormularioRemovido, ...fluxoSalvo } = salvo || {};
                setFluxoRascunho(fluxoSalvo);
                if (salvo?.formulariosCriados?.length || idFormularioRemovido) setProtocolo((atual) => {
                  if (!atual?.rascunho) return atual;
                  let formularios = atual.rascunho.formularios || [];
                  if (salvo.formulariosCriados?.length) formularios = [...formularios, ...salvo.formulariosCriados];
                  if (idFormularioRemovido) formularios = formularios.filter((item) => item.id !== idFormularioRemovido);
                  return { ...atual, rascunho: { ...atual.rascunho, formularios } };
                });
              }} />
          </div>}
          {secao === 'formulario' && <EditorFormularioNovo key={formularioAberto} dados={dados} fluxo={fluxo} idProtocolo={protocolo.id} idFormulario={formularioAberto}
            editavel={Boolean(rascunho)} aoVoltar={() => { setFormularioAberto(null); setSecao('fluxo'); }} aoAtualizar={atualizarDados}
            aoFormularioGravado={(salvo) => mesclarFormularioGravado(formularioAberto, salvo)} />}
          {secao === 'biblioteca' && <section>
            {itemBiblioteca === 'campos' && <BibliotecaCamposNovo dados={dados} fluxo={fluxo} idProtocolo={protocolo.id}
              editavel={Boolean(rascunho)} aoAtualizar={atualizarDados} aoAbrirFormulario={abrirFormulario} />}
            {itemBiblioteca === 'formularios' && <BibliotecaFormulariosNovo dados={dados} fluxo={fluxo} idProtocolo={protocolo.id}
              editavel={Boolean(rascunho)} aoAbrirFormulario={abrirFormulario} aoSelecionarEtapa={selecionarEtapa} aoAtualizar={atualizarDados} />}
            {itemBiblioteca === 'documentos' && <ModelosDocumentoNovo idProtocolo={protocolo.id} idVersao={rascunho?.id} documentos={dados?.documentos || []}
              variaveis={dados?.variaveis || []} formularios={dados?.formularios || []} etapas={(fluxo?.etapas || []).filter((etapa) => etapa.tipoBloco === 'E')}
              editavel={Boolean(rascunho)} abertoId={documentoAberto} aoAbrir={setDocumentoAberto}
              aoProtocolo={receberProtocolo} aoFluxo={setFluxoRascunho} aoAbrirFormulario={abrirFormulario}
              pastaDefinida={Boolean(dados?.pasta || dados?.pastaCaminho)} aoConfigurarPasta={() => setSecao('configuracoes')} />}
            {itemBiblioteca === 'imagens' && (dados?.recursosAtuais || []).map((item) => <article key={item.id || item.codigo} className="protocolos-novo-linha"><strong>{item.codigo || item.nome}</strong></article>)}
            {itemBiblioteca !== 'documentos' && !dados?.[biblioteca.find((item) => item.id === itemBiblioteca)?.chave]?.length && <div className="protocolos-novo-vazio">{t('Nenhum item cadastrado nesta seção.')}</div>}
          </section>}
          {secao === 'configuracoes' && <ConfiguracoesProtocoloNovo protocolo={protocolo} dados={dados} fluxo={fluxo}
            editavel={Boolean(rascunho)} prefixo={prefixo} sequencia={sequencia} aoPrefixo={setPrefixo} aoSequencia={setSequencia}
            aoProtocoloAtualizado={(proximo) => {
              receberProtocolo(proximo);
              if (proximo?.alteracoes) refletirAlteracoesSalvas(proximo.alteracoes);
              else if (proximo?.rascunho) {
                if (proximo.titulo) setTitulo(proximo.titulo);
                setLista((atual) => atual.map((item) => item.id === proximo.id ? { ...item, titulo: proximo.titulo, descricao: proximo.descricao } : item));
                setPrefixo(proximo.prefixo || '');
                setSequencia(proximo.sequencia || 'A');
              }
            }}
            aoErro={setErro} aoSalvamento={setSalvamentoConfig} aoDescartarRascunho={aposDescartarRascunho}
            aoAbrirGestaoDocumentos={aoAbrirGestaoDocumentos} />}
          {secao === 'versoes' && <section><h2>{t('Versões')}</h2><p>{t('Cada Processo segue na versão em que foi iniciado.')}</p>
            {rascunho && <article className="protocolos-novo-linha"><strong>{t('Rascunho')} · {t('versão')} {versao}</strong><small>{t('Em preparação')}</small></article>}
            {versoesPublicadas.map((numero) => <article key={numero} className="protocolos-novo-linha"><strong>{t('Versão')} {numero}</strong><small>{t('Publicada')}</small></article>)}
            {!rascunho && !protocolo.versaoPublicada && <div className="protocolos-novo-vazio">{t('Nenhuma versão publicada.')}</div>}
          </section>}
        </main>
        {secao === 'fluxo' && <aside className={`protocolos-novo-inspetor${blocoSelecionado ? ' selecionado' : ''}${painelDireitoRecolhido ? ' recolhido' : ''}`}
          aria-label={blocoSelecionado ? t('Bloco selecionado') : t('Resumo do Protocolo')}>
          <div className="protocolos-novo-painel-topo direita">
            <button type="button" className="protocolos-novo-painel-recolher" aria-expanded={!painelDireitoRecolhido}
              aria-label={t(painelDireitoRecolhido ? 'Abrir painel' : 'Recolher painel')}
              onClick={() => { const proximo = !painelDireitoRecolhido; setPainelDireitoRecolhido(proximo); gravarPainelRecolhido(CHAVE_PAINEL_DIREITO, proximo); }}>
              {painelDireitoRecolhido ? <ChevronLeft size={18} /> : <ChevronRight size={18} />}
            </button>
          </div>
          {!painelDireitoRecolhido && (blocoSelecionado ? <PainelBlocoNovo selecionado={blocoSelecionado} fluxo={fluxoPainel} dados={dados} editavel={Boolean(rascunho)}
            erroSalvamento={erroFluxo}
            aoAtualizar={atualizarBloco} aoAtualizarLigacoes={atualizarLigacoes} aoAtualizarLados={atualizarLados} aoAtualizarLadosEtapa={atualizarLadosEtapa} aoFechar={() => setBlocoSelecionado(null)}
            aoRemover={(id) => document.querySelector('.protocolos-novo-fluxo')?.dispatchEvent(new CustomEvent('remover-bloco', { detail: { id } }))}
            aoRemoverEstrutura={(tipo, origem) => document.querySelector('.protocolos-novo-fluxo')?.dispatchEvent(
              new CustomEvent('remover-estrutura', { detail: { tipo, origem } }))}
            aoAbrirFormulario={abrirFormulario}
            aoAtualizarConclusao={atualizarConclusao} aoAtualizarGestores={atualizarGestores} /> : <><span className="protocolos-novo-resumo-tipo">{t('RESUMO')}</span><h2>{protocolo.titulo}</h2>
            <p>{protocolo.descricao || t('Sem descrição.')}</p>
            <dl><dt>{t('Quem inicia')}</dt><dd>{t('Definido nas regras da primeira etapa')}</dd>
              <dt>{t('Prazo previsto')}</dt><dd>{t('Conforme as etapas')}</dd>
              <dt>{t('Quem conclui')}</dt><dd>{dados?.gestorFinaliza ? t('Gestor do Processo') : t('Automático')}</dd>
              <dt>{t('Versão em uso')}</dt><dd>{t(rascunho ? 'Rascunho' : 'Publicada')} · {versao}</dd></dl></>)}
        </aside>}
      </div>
    </>}
    <Dialog open={novo} onClose={() => !salvando && setNovo(false)} fullWidth maxWidth="sm">
      <DialogTitle>{t('Criar Protocolo')}</DialogTitle><DialogContent className="protocolos-novo-dialogo">
        <TextField fullWidth required label={t('Título')} value={tituloNovo} onChange={(evento) => setTituloNovo(evento.target.value)} />
        <TextField fullWidth multiline minRows={3} label={t('Descrição (opcional)')} value={descricaoNova} onChange={(evento) => setDescricaoNova(evento.target.value)} />
      </DialogContent><DialogActions><Button onClick={() => setNovo(false)} disabled={salvando}>{t('Cancelar')}</Button>
        <Button variant="contained" onClick={criar} disabled={salvando || !tituloNovo.trim()}>{t('Criar Protocolo')}</Button></DialogActions>
    </Dialog>
  </div>;
}
