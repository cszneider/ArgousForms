'use client';

import { useCallback, useEffect, useState } from 'react';
import { Alert, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, TextField } from '@mui/material';
import { ArrowLeft, FileText, GitBranch, History, Image, LayoutTemplate, MoreHorizontal, Play, Plus, Settings2, Variable } from 'lucide-react';
import { useI18n } from '../../components/i18n/i18n.js';
import { executar } from '../login/autenticacao.js';
import FluxoNovo from './fluxo-novo.js';
import PainelBlocoNovo from './painel-bloco-novo.js';
import { BibliotecaCamposNovo, BibliotecaFormulariosNovo, EditorFormularioNovo } from './formulario-novo.js';

const secoes = [
  { id: 'fluxo', nome: 'Fluxo', Icone: GitBranch },
  { id: 'biblioteca', nome: 'Biblioteca', Icone: LayoutTemplate },
  { id: 'configuracoes', nome: 'Configurações', Icone: Settings2 },
  { id: 'versoes', nome: 'Versões', Icone: History },
];

const biblioteca = [
  { id: 'campos', nome: 'Campos', Icone: Variable, chave: 'variaveis' },
  { id: 'formularios', nome: 'Formulários', Icone: LayoutTemplate, chave: 'formularios' },
  { id: 'documentos', nome: 'Modelos de documento', Icone: FileText, chave: 'documentos' },
  { id: 'imagens', nome: 'Imagens', Icone: Image, chave: 'recursosAtuais' },
];

export default function ProtocolosNovo({ usuarioId, usuarioPapeis = [], aoEditorAlterado }) {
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
  const [listaPendencias, setListaPendencias] = useState(false);
  const [formularioAberto, setFormularioAberto] = useState(null);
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
      await executar('SALVAR_DADOS_PROTOCOLO', { idProtocolo: protocolo.id, titulo: titulo.trim(),
        descricao: protocolo.descricao, gestorFinaliza: protocolo.rascunho.gestorFinaliza });
      setProtocolo((atual) => ({ ...atual, titulo: titulo.trim() }));
      setLista((atual) => atual.map((item) => item.id === protocolo.id ? { ...item, titulo: titulo.trim() } : item));
      setEditandoTitulo(false);
    } catch (falha) {
      setErro(falha.message);
    } finally {
      setSalvando(false);
    }
  }

  async function salvarNumeracao() {
    if (prefixo && !/^[A-Z0-9]{2,6}$/.test(prefixo)) { setErro(t('Use de 2 a 6 letras maiúsculas ou dígitos no prefixo.')); return; }
    setSalvando(true);
    setErro('');
    try {
      const atualizado = await executar('SALVAR_DADOS_PROTOCOLO', { idProtocolo: protocolo.id,
        titulo: protocolo.titulo, descricao: protocolo.descricao, gestorFinaliza: protocolo.rascunho.gestorFinaliza,
        prefixo, sequencia });
      setProtocolo(atualizado);
    } catch (falha) { setErro(falha.message); }
    finally { setSalvando(false); }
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

  async function atualizarConclusao(gestorFinaliza) {
    try {
      const atualizado = await executar('SALVAR_DADOS_PROTOCOLO', { idProtocolo: protocolo.id,
        titulo: protocolo.titulo, descricao: protocolo.descricao, gestorFinaliza, prefixo, sequencia });
      setProtocolo(atualizado);
    } catch (falha) { setErro(falha.message); }
  }

  async function atualizarGestores(regras) {
    try {
      await executar('SALVAR_GESTORES_ELEGIVEIS_PROTOCOLO', { idProtocolo: protocolo.id, regras });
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

  function selecionarEtapa(id) {
    setFormularioAberto(null);
    setSecao('fluxo');
    setBlocoSelecionado(id);
  }

  return <div className={`protocolos-novo${protocolo ? ' protocolos-novo-editor' : ''}`}>
    {erro && <Alert severity="error" onClose={() => setErro('')}>{erro}</Alert>}
    {!protocolo ? <>
      <header className="protocolos-novo-lista-cabecalho">
        <div><span className="eyebrow">{t('ÁREA DO CRIADOR')}</span><h1>{t('Protocolos Novo')}</h1>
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
          {rascunho ? <><Button size="small" variant="outlined" startIcon={<Play size={15} />} disabled title={t('Chega no T15')}>{t('Simular')}</Button>
            {pendenciasFim.length > 0 && <div className="protocolos-novo-pendencias">
              <button type="button" aria-expanded={listaPendencias} onClick={() => setListaPendencias((atual) => !atual)}>
                {pendenciasFim.length} {pendenciasFim.length === 1 ? t('pendência') : t('pendências')}</button>
              {listaPendencias && <ul>{pendenciasFim.map((etapa) => <li key={etapa.id}><button type="button" onClick={() => { setBlocoSelecionado(etapa.id); setListaPendencias(false); }}>{etapa.titulo || t('Etapa')}</button></li>)}</ul>}
            </div>}
            <Button size="small" variant="contained" disabled title={pendenciasFim.length ? pendenciasFim.map((etapa) => etapa.titulo).join(', ') : t('A verificação das pendências será adicionada em uma próxima etapa.')}>{t('Publicar')}</Button></>
            : <><span className="protocolos-novo-somente-leitura">{t('Somente visualização')}</span>
              <Button size="small" variant="contained" onClick={editarPublicado} disabled={carregando}>{t('Editar')}</Button></>}
          <div className="protocolos-novo-menu">
            <button type="button" aria-label={t('Mais opções')} aria-expanded={menuAberto} onClick={() => setMenuAberto((atual) => !atual)}><MoreHorizontal size={20} /></button>
            {menuAberto && <div role="menu"><span role="menuitem" aria-disabled="true">{t('Descartar rascunho')} · {t('em construção')}</span></div>}
          </div>
        </div>
      </header>
      <div className="protocolos-novo-area">
        {secao === 'fluxo' && rascunho && <aside className="protocolos-novo-blocos" aria-label={t('Blocos e biblioteca')}>
          <h2>{t('ADICIONAR AO FLUXO')}</h2>
          {[['E', 'Etapa', 'Alguém preenche um formulário'], ['T', 'Decisão', 'Desvia conforme uma condição'], ['J', 'Em paralelo', 'Etapas ao mesmo tempo'], ['F', 'Fim', 'Encerra uma etapa sem saída']]
            .map(([tipo, nome, descricao]) => <button key={tipo} type="button" draggable
              className={blocoArmado === tipo ? 'pressionado' : ''} aria-pressed={blocoArmado === tipo}
              onDragStart={(evento) => evento.dataTransfer.setData('application/argousforms-bloco', tipo)}
              onClick={() => {
                if (tipo === 'E' || tipo === 'F' || tipo === 'J' || tipo === 'T') setBlocoArmado((atual) => atual === tipo ? null : tipo);
                else document.querySelector('.protocolos-novo-fluxo')?.dispatchEvent(new CustomEvent('adicionar-bloco', { detail: { tipo } }));
              }}>
              <span className={`protocolos-novo-bloco-icone tipo-${tipo}`}>{tipo === 'E' ? '●' : tipo === 'T' ? '◇' : tipo === 'F' ? 'Fim' : '⑂'}</span>
              <span><strong>{t(nome)}</strong><small>{t(descricao)}</small></span>
            </button>)}
          <h2 className="protocolos-novo-blocos-divisor">{t('BIBLIOTECA DO PROTOCOLO')}</h2>
          {biblioteca.map(({ id, nome, Icone, chave }) => <button key={id} type="button" className="protocolos-novo-bloco-biblioteca"
            onClick={() => { setItemBiblioteca(id); setSecao('biblioteca'); }}><Icone size={16} /><span>{t(nome)}</span><small>{dados?.[chave]?.length ?? 0}</small></button>)}
          <p>{t('Arraste um bloco para o fluxo ou clique em + numa conexão.')}</p>
        </aside>}
        {secao === 'biblioteca' && !formularioAberto && <aside className="protocolos-novo-biblioteca" aria-label={t('Seções da biblioteca')}>
          <h2>{t('Biblioteca')}</h2>
          {biblioteca.map(({ id, nome, Icone, chave }) => <button key={id} type="button" aria-current={itemBiblioteca === id ? 'page' : undefined}
            className={itemBiblioteca === id ? 'ativo' : ''} onClick={() => setItemBiblioteca(id)}><Icone size={17} /><span>{t(nome)}</span><small>{dados?.[chave]?.length ?? 0}</small></button>)}
        </aside>}
        <main className={`protocolos-novo-conteudo${secao === 'formulario' ? ' formulario-aberto' : ''}`}>
          {carregando && <p>{t('Carregando Protocolo...')}</p>}
          {secao === 'fluxo' && <FluxoNovo fluxo={fluxo} formularios={dados?.formularios || []} gestorFinaliza={dados?.gestorFinaliza} gestoresElegiveis={dados?.gestoresElegiveis?.length || 0}
            editavel={Boolean(rascunho)} selecionado={blocoSelecionado} aoSelecionar={setBlocoSelecionado}
            idProtocolo={protocolo.id} idVersao={rascunho?.id || fluxo?.idVersao} titulo={protocolo.titulo} aoErro={aoErroFluxo}
            blocoArmado={blocoArmado} aoBlocoPosicionado={() => setBlocoArmado(null)}
            aoPosicoesSalvas={setFluxoRascunho} aoFluxoSalvo={(salvo) => {
              setFluxoRascunho(salvo);
              if (salvo.formulariosCriados?.length) setProtocolo((atual) => ({ ...atual, rascunho: { ...atual.rascunho,
                formularios: [...(atual.rascunho?.formularios || []), ...salvo.formulariosCriados] } }));
            }} />}
          {secao === 'formulario' && <EditorFormularioNovo key={formularioAberto} dados={dados} fluxo={fluxo} idProtocolo={protocolo.id} idFormulario={formularioAberto}
            editavel={Boolean(rascunho)} aoVoltar={() => { setFormularioAberto(null); setSecao('fluxo'); }} aoAtualizar={atualizarDados} />}
          {secao === 'biblioteca' && <section>
            {itemBiblioteca === 'campos' && <BibliotecaCamposNovo dados={dados} fluxo={fluxo} idProtocolo={protocolo.id}
              editavel={Boolean(rascunho)} aoAtualizar={atualizarDados} aoAbrirFormulario={abrirFormulario} />}
            {itemBiblioteca === 'formularios' && <BibliotecaFormulariosNovo dados={dados} fluxo={fluxo}
              aoAbrirFormulario={abrirFormulario} aoSelecionarEtapa={selecionarEtapa} />}
            {itemBiblioteca === 'documentos' && (dados?.documentos || []).map((item) => <article key={item.id} className="protocolos-novo-linha"><strong>{item.titulo}</strong><small>{t('Código técnico')}: {item.codigo}</small></article>)}
            {itemBiblioteca === 'imagens' && (dados?.recursosAtuais || []).map((item) => <article key={item.id || item.codigo} className="protocolos-novo-linha"><strong>{item.codigo || item.nome}</strong></article>)}
            {!dados?.[biblioteca.find((item) => item.id === itemBiblioteca)?.chave]?.length && <div className="protocolos-novo-vazio">{t('Nenhum item cadastrado nesta seção.')}</div>}
          </section>}
          {secao === 'configuracoes' && <section><h2>{t('Configurações')}</h2>
            <article className="protocolos-novo-linha"><strong>{t('Nome apresentado')}</strong><span>{protocolo.titulo}</span></article>
            <article className="protocolos-novo-linha"><strong>{t('Observações')}</strong><span>{protocolo.descricao || '—'}</span></article>
            <article className="protocolos-novo-linha"><strong>{t('Pasta associada')}</strong><span>{rascunho?.pastaCaminho || t('Ainda não definida')}</span></article>
            <article className="protocolos-novo-linha"><strong>{t('Conclusão pelo gestor')}</strong><span>{dados?.gestorFinaliza ? t('Necessária') : t('Automática')}</span></article>
            {rascunho && <div className="protocolos-novo-numeracao">
              <TextField label={t('Prefixo do número')} value={prefixo} inputProps={{ maxLength: 6 }}
                error={!!prefixo && !/^[A-Z0-9]{2,6}$/.test(prefixo)}
                helperText={t('Use de 2 a 6 letras maiúsculas ou dígitos. Obrigatório para publicar.')}
                onChange={(evento) => setPrefixo(evento.target.value.toUpperCase())} />
              <TextField select label={t('Numeração')} value={sequencia} onChange={(evento) => setSequencia(evento.target.value)}>
                <MenuItem value="A">{t('Anual')}</MenuItem><MenuItem value="C">{t('Contínua')}</MenuItem>
              </TextField>
              {prefixo && /^[A-Z0-9]{2,6}$/.test(prefixo) && <p>{t('Exemplo de número')}: <code>{prefixo}-{sequencia === 'A' ? `${new Date().getFullYear()}-` : ''}000001</code></p>}
              <Button variant="contained" disabled={salvando} onClick={salvarNumeracao}>{t('Salvar numeração')}</Button>
            </div>}
          </section>}
          {secao === 'versoes' && <section><h2>{t('Versões')}</h2><p>{t('Cada Processo segue na versão em que foi iniciado.')}</p>
            {rascunho && <article className="protocolos-novo-linha"><strong>{t('Rascunho')} · {t('versão')} {versao}</strong><small>{t('Em preparação')}</small></article>}
            {versoesPublicadas.map((numero) => <article key={numero} className="protocolos-novo-linha"><strong>{t('Versão')} {numero}</strong><small>{t('Publicada')}</small></article>)}
            {!rascunho && !protocolo.versaoPublicada && <div className="protocolos-novo-vazio">{t('Nenhuma versão publicada.')}</div>}
          </section>}
        </main>
        {secao === 'fluxo' && <aside className={`protocolos-novo-inspetor${blocoSelecionado ? ' selecionado' : ''}`}
          aria-label={blocoSelecionado ? t('Bloco selecionado') : t('Resumo do Protocolo')}>
          {blocoSelecionado ? <PainelBlocoNovo selecionado={blocoSelecionado} fluxo={fluxoPainel} dados={dados} editavel={Boolean(rascunho)}
            erroSalvamento={erroFluxo}
            aoAtualizar={atualizarBloco} aoAtualizarLigacoes={atualizarLigacoes} aoAtualizarLados={atualizarLados} aoFechar={() => setBlocoSelecionado(null)}
            aoRemover={(id) => document.querySelector('.protocolos-novo-fluxo')?.dispatchEvent(new CustomEvent('remover-bloco', { detail: { id } }))}
            aoRemoverEstrutura={(tipo, origem) => document.querySelector('.protocolos-novo-fluxo')?.dispatchEvent(
              new CustomEvent('remover-estrutura', { detail: { tipo, origem } }))}
            aoAbrirFormulario={abrirFormulario}
            aoAtualizarConclusao={atualizarConclusao} aoAtualizarGestores={atualizarGestores} /> : <><span className="protocolos-novo-resumo-tipo">{t('RESUMO')}</span><h2>{protocolo.titulo}</h2>
            <p>{protocolo.descricao || t('Sem descrição.')}</p>
            <dl><dt>{t('Quem inicia')}</dt><dd>{t('Definido nas regras da primeira etapa')}</dd>
              <dt>{t('Prazo previsto')}</dt><dd>{t('Conforme as etapas')}</dd>
              <dt>{t('Quem conclui')}</dt><dd>{dados?.gestorFinaliza ? t('Gestor do Processo') : t('Automático')}</dd>
              <dt>{t('Versão em uso')}</dt><dd>{t(rascunho ? 'Rascunho' : 'Publicada')} · {versao}</dd></dl></>}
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
