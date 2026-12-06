'use client';

import { useRef, useState } from 'react';
import { Alert, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, TextField } from '@mui/material';
import { ArrowLeft, GripVertical, LayoutTemplate, Plus, Search, Trash2, Variable } from 'lucide-react';
import { useI18n } from '../../components/i18n/i18n.js';
import { executar } from '../login/autenticacao.js';
import { nomeTipo, TIPOS_DADO } from './protocolos-store.js';
import { normalizarValorExemplo, validarDefinicaoTexto } from './variavel-texto.js';
import './formulario-novo.css';

function codigoDoNome(nome) {
  return nome.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '').slice(0, 100);
}

function itensDoFormulario(formulario) {
  return (formulario?.itens?.length ? formulario.itens : (formulario?.campos || []).map((campo, indice) =>
    ({ tipo: 'campo', idVariavel: campo.idVariavel, campo, ordem: indice + 1 }))).map((item) => ({ ...item,
    campo: item.campo ? { ...item.campo } : undefined })).sort((a, b) => a.ordem - b.ordem);
}

function etapasDoCampo(campo, formularios, etapas) {
  return etapas.filter((etapa) => formularios.find((formulario) => formulario.id === etapa.formularioId)?.campos
    ?.some((item) => item.idVariavel === campo.id));
}

export function CampoDialogNovo(props) {
  if (!props.aberto) return null;
  return <CampoDialogConteudo key={props.campo?.id || 'novo'} {...props} />;
}

function CampoDialogConteudo({ campo, campos, idProtocolo, aberto, editavel = true, aoFechar, aoSalvar }) {
  const { t } = useI18n();
  const [nome, setNome] = useState(campo?.nome || '');
  const [tipo, setTipo] = useState(campo?.tipo || 'S');
  const [codigo, setCodigo] = useState(campo?.codigo || '');
  const [descricao, setDescricao] = useState(campo?.descricao || '');
  const [definicao, setDefinicao] = useState(campo?.definicao || {});
  const [avancado, setAvancado] = useState(Boolean(campo));
  const [erro, setErro] = useState('');
  const [salvando, setSalvando] = useState(false);

  const similares = !campo && nome.trim().length >= 3 ? campos.filter((item) => item.nome.toLocaleLowerCase().includes(nome.trim().toLocaleLowerCase())
    || nome.trim().toLocaleLowerCase().includes(item.nome.toLocaleLowerCase())).slice(0, 4) : [];
  const codigoFinal = codigo || codigoDoNome(nome);
  function mudarTexto(chave, valor) { setDefinicao((atual) => ({ ...atual, texto: { ...atual.texto, [chave]: valor } })); }
  function mudarOpcao(indice, chave, valor) { setDefinicao((atual) => ({ ...atual, opcoes: (atual.opcoes || []).map((opcao, i) => i === indice ? { ...opcao, [chave]: valor } : opcao) })); }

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
    if (preparada.valorExemplo !== undefined) {
      const exemplo = normalizarValorExemplo(preparada.valorExemplo, preparada, tipo);
      if (exemplo.erro) { setErro(t(exemplo.erro)); return; }
      preparada.valorExemplo = exemplo.valor;
    }
    setSalvando(true); setErro('');
    try {
      const resposta = await executar('SALVAR_VARIAVEL_PROTOCOLO', { idProtocolo, idVariavel: campo?.id || null,
        nome: nome.trim(), codigo: codigoFinal, tipo, descricao: descricao.trim(), definicao: preparada });
      await aoSalvar?.(resposta);
      aoFechar();
    } catch (falha) { setErro(falha.message); }
    finally { setSalvando(false); }
  }

  return <Dialog open={aberto} onClose={aoFechar} fullWidth maxWidth="sm" className="campo-novo-dialogo">
    <DialogTitle>{t(campo ? 'Editar campo' : 'Novo campo')}</DialogTitle>
    <DialogContent className="campo-novo-conteudo">
      {erro && <Alert severity="error">{erro}</Alert>}
      <TextField label={t('Nome apresentado')} value={nome} onChange={(evento) => setNome(evento.target.value)} fullWidth required disabled={!editavel} inputProps={{ maxLength: 255 }} />
      {similares.length > 0 && <div className="campo-novo-similares"><strong>{t('Campos parecidos já existentes')}</strong>
        {similares.map((item) => <button key={item.id} type="button" onClick={() => { aoSalvar?.({ idVariavel: item.id }); aoFechar(); }}>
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
      {['O', 'C'].includes(tipo) && <div className="campo-novo-regras"><strong>{t('Opções da lista')}</strong>
        {(definicao.opcoes || []).map((opcao, indice) => <div key={indice} className="campo-novo-opcao">
          <TextField label={t('Código')} size="small" value={opcao.codigo || ''} disabled={!editavel} onChange={(evento) => mudarOpcao(indice, 'codigo', evento.target.value)} />
          <TextField label={t('Rótulo')} size="small" value={opcao.rotulo || ''} disabled={!editavel} onChange={(evento) => mudarOpcao(indice, 'rotulo', evento.target.value)} />
          {editavel && <Button onClick={() => setDefinicao((atual) => ({ ...atual, opcoes: atual.opcoes.filter((_, i) => i !== indice) }))}>×</Button>}
        </div>)}
        {editavel && <Button onClick={() => setDefinicao((atual) => ({ ...atual, opcoes: [...(atual.opcoes || []), { codigo: '', rotulo: '', ativa: true }] }))}>{t('Adicionar opção')}</Button>}
      </div>}
      <TextField label={t('Valor exemplo')} value={definicao.valorExemplo ?? ''} disabled={!editavel} onChange={(evento) => setDefinicao((atual) => ({ ...atual, valorExemplo: evento.target.value }))} fullWidth />
      <button type="button" className="campo-novo-avancado" onClick={() => setAvancado((atual) => !atual)}>{t('Avançado')} {avancado ? '⌃' : '⌄'}</button>
      {avancado && <TextField label={t('Código técnico')} value={codigoFinal} onChange={(evento) => setCodigo(evento.target.value)} fullWidth
        helperText={campo?.publicada ? t('O código técnico não pode ser alterado após a publicação.') : t('Gerado automaticamente a partir do nome.')} disabled={!editavel || Boolean(campo?.publicada)} />}
      {campo && <p className="campo-novo-aviso">{t('Alterações na definição aparecem em todos os formulários que usam este campo.')}</p>}
    </DialogContent>
    <DialogActions><Button onClick={aoFechar} disabled={salvando}>{t('Cancelar')}</Button>
      {editavel && <Button variant="contained" onClick={salvar} disabled={salvando || !nome.trim()}>{t('Salvar campo')}</Button>}</DialogActions>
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
    <CampoDialogNovo campo={campoAberto} campos={campos} idProtocolo={idProtocolo} editavel={editavel} aberto={Boolean(campoAberto || novoCampo)}
      aoFechar={() => { setCampoAberto(null); setNovoCampo(false); }} aoSalvar={aoAtualizar} />
  </section>;
}

export function BibliotecaFormulariosNovo({ dados, fluxo, aoAbrirFormulario, aoSelecionarEtapa }) {
  const { t } = useI18n();
  const formularios = dados?.formularios || [];
  const etapas = fluxo?.etapas || [];
  return <section className="biblioteca-nova"><header><div><h2>{t('Formulários')}</h2><p>{t('Cada etapa do fluxo possui seu formulário.')}</p></div></header>
    <div className="biblioteca-formularios-grade">{formularios.map((formulario) => {
      const etapa = etapas.find((item) => item.formularioId === formulario.id);
      const itens = itensDoFormulario(formulario);
      return <article key={formulario.id}><LayoutTemplate size={22} /><strong>{formulario.titulo}</strong><small>{t('Etapa')}: {etapa?.titulo || '—'}</small>
        <p>{formulario.campos?.length || 0} {t('campos')} · {itens.length - (formulario.campos?.length || 0)} {t('itens visuais')}</p>
        {!formulario.campos?.length && <span className="biblioteca-formularios-aviso">{t('Sem campos')}</span>}
        <div><Button size="small" variant="contained" onClick={() => aoAbrirFormulario(formulario.id)}>{t('Abrir')}</Button>
          {etapa && <Button size="small" onClick={() => aoSelecionarEtapa(etapa.id)}>{t('Ver no fluxo')}</Button>}</div>
      </article>;
    })}</div>
  </section>;
}

export function EditorFormularioNovo({ dados, fluxo, idProtocolo, idFormulario, editavel, aoVoltar, aoAtualizar }) {
  const { t } = useI18n();
  const formulario = dados?.formularios?.find((item) => item.id === idFormulario);
  const etapa = fluxo?.etapas?.find((item) => item.formularioId === idFormulario);
  const campos = dados?.variaveis || [];
  const [itens, setItens] = useState(() => itensDoFormulario(formulario));
  const [selecionado, setSelecionado] = useState(null);
  const [busca, setBusca] = useState('');
  const [modo, setModo] = useState('editar');
  const [celular, setCelular] = useState(false);
  const [novoCampo, setNovoCampo] = useState(false);
  const [campoDefinicao, setCampoDefinicao] = useState(null);
  const [inserirApos, setInserirApos] = useState(null);
  const [erro, setErro] = useState('');
  const [salvando, setSalvando] = useState(false);
  const salvandoRef = useRef(false);
  const pendenteRef = useRef(null);

  if (!formulario) return <p>{t('Formulário não encontrado.')}</p>;
  const ids = new Set(itens.filter((item) => item.tipo === 'campo').map((item) => item.idVariavel));
  const disponiveis = campos.filter((campo) => !ids.has(campo.id) && `${campo.nome} ${campo.codigo}`.toLocaleLowerCase().includes(busca.toLocaleLowerCase()));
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
  const atual = itens.find((item) => item.idVariavel === selecionado || item.id === selecionado);
  const variavelAtual = atual?.tipo === 'campo' ? campos.find((campo) => campo.id === atual.idVariavel) : null;

  async function persistir(proximos) {
    if (!editavel) return;
    setItens(proximos);
    if (salvandoRef.current) { pendenteRef.current = proximos; return; }
    salvandoRef.current = true;
    setSalvando(true); setErro('');
    try {
      let atual = proximos;
      while (atual) {
        await executar('SALVAR_FORMULARIO_PROTOCOLO', { idProtocolo, idFormulario, titulo: formulario.titulo,
          descricao: formulario.descricao || '', campos: [], itens: atual });
        await aoAtualizar();
        atual = pendenteRef.current;
        pendenteRef.current = null;
      }
    } catch (falha) { pendenteRef.current = null; setErro(falha.message); setItens(itensDoFormulario(formulario)); }
    finally { salvandoRef.current = false; setSalvando(false); }
  }
  function incluirCampo(campo, indice = inserirApos === null ? itens.length : inserirApos) {
    if (ids.has(campo.id)) return;
    const item = { tipo: 'campo', idVariavel: campo.id, campo: { idVariavel: campo.id, acesso: jaPreenchidos.has(campo.id) ? 'L' : 'E',
      obrigatorio: false, apresentacao: '1', nomeAlternativo: '', textoAjuda: '', scriptAoEntrar: '', scriptAoMudar: '', scriptAoSair: '' } };
    setSelecionado(campo.id);
    setInserirApos(null);
    persistir([...itens.slice(0, indice), item, ...itens.slice(indice)]);
  }
  function incluirVisual(tipo, indice = itens.length) {
    const item = { id: crypto.randomUUID(), tipo, titulo: tipo === 'S' ? t('Nova seção') : '', conteudo: tipo === 'T' ? t('Texto de orientação') : '' };
    setSelecionado(item.id);
    setInserirApos(null);
    persistir([...itens.slice(0, indice), item, ...itens.slice(indice)]);
  }
  function atualizarItem(changes, gravar = false) {
    const proximos = itens.map((item) => item === atual ? { ...item, ...changes, campo: changes.campo ? { ...item.campo, ...changes.campo } : item.campo } : item);
    if (gravar) persistir(proximos); else setItens(proximos);
  }
  function soltar(evento, indice) {
    evento.preventDefault();
    const id = evento.dataTransfer.getData('application/argousforms-campo');
    if (id) { const campo = campos.find((item) => item.id === id); if (campo) incluirCampo(campo, indice); return; }
    const origem = Number(evento.dataTransfer.getData('application/argousforms-item'));
    if (!Number.isInteger(origem) || origem < 0 || origem >= itens.length) return;
    const proximos = [...itens];
    const [item] = proximos.splice(origem, 1);
    proximos.splice(origem < indice ? indice - 1 : indice, 0, item);
    persistir(proximos);
  }
  function itemVisual(item, indice) {
    const campo = item.tipo === 'campo' ? campos.find((variavel) => variavel.id === item.idVariavel) : null;
    const ativo = selecionado === (item.idVariavel || item.id);
    return <div key={item.idVariavel || item.id} className={`formulario-novo-item ${ativo ? 'ativo' : ''}`} draggable={editavel && modo === 'editar'}
      onDragStart={(evento) => evento.dataTransfer.setData('application/argousforms-item', String(indice))}
      onDragOver={(evento) => evento.preventDefault()} onDrop={(evento) => soltar(evento, indice)}>
      {modo === 'editar' && <GripVertical size={16} className="formulario-novo-alca" />}
      <button type="button" aria-pressed={ativo} className="formulario-novo-item-selecionar" onClick={() => setSelecionado(item.idVariavel || item.id)}>
      {item.tipo === 'S' ? <h3>{item.titulo}</h3> : item.tipo === 'T' ? <p>{item.conteudo}</p> : item.tipo === 'D' ? <hr />
        : <div className="formulario-novo-campo"><label>{item.campo?.nomeAlternativo || campo?.nome || t('Campo')} {item.campo?.obrigatorio ? '*' : ''}</label>
          <span className="formulario-novo-entrada">{campo?.definicao?.valorExemplo || t('Resposta')}</span><small>{item.campo?.textoAjuda}</small></div>}
      </button>
      {ativo && editavel && modo === 'editar' && item.tipo === 'S' && <TextField size="small" fullWidth value={item.titulo} label={t('Título da seção')}
        inputProps={{ maxLength: 120 }} onChange={(evento) => atualizarItem({ titulo: evento.target.value })} onBlur={() => persistir(itens)} />}
      {ativo && editavel && modo === 'editar' && item.tipo === 'T' && <TextField size="small" fullWidth multiline minRows={2} value={item.conteudo}
        label={t('Texto de orientação')} onChange={(evento) => atualizarItem({ conteudo: evento.target.value })} onBlur={() => persistir(itens)} />}
      {modo === 'editar' && item.tipo === 'campo' && <span className="formulario-novo-acesso">{t(item.campo?.acesso === 'L' ? 'Só exibe' : 'Preenche')}</span>}
      {editavel && modo === 'editar' && <div className="formulario-novo-inserir-linha">
        <button type="button" onClick={() => setInserirApos(inserirApos === indice + 1 ? null : indice + 1)}><Plus size={13} /> {t('Adicionar campo ou seção')}</button>
        {inserirApos === indice + 1 && <div className="formulario-novo-inserir-menu">
          <span>{t('Escolha um campo à esquerda ou adicione:')}</span>
          <button type="button" onClick={() => incluirVisual('S', indice + 1)}>{t('Título de seção')}</button>
          <button type="button" onClick={() => incluirVisual('T', indice + 1)}>{t('Texto de orientação')}</button>
          <button type="button" onClick={() => incluirVisual('D', indice + 1)}>{t('Divisor')}</button>
        </div>}
      </div>}
    </div>;
  }

  return <div className="formulario-novo"><header className="formulario-novo-topo"><button type="button" onClick={aoVoltar}><ArrowLeft size={16} />{t('Voltar ao fluxo')}</button>
    <span>{t('Fluxo')} / {etapa?.titulo || t('Etapa')} / {t('Formulário')}</span>
    <div><button type="button" aria-pressed={modo === 'editar'} onClick={() => setModo('editar')}>{t('Editar')}</button>
      <button type="button" aria-pressed={modo === 'executor'} onClick={() => setModo('executor')}>{t('Ver como executor')}</button>
      <button type="button" aria-pressed={celular} onClick={() => setCelular((atual) => !atual)}>{t('Celular')}</button></div>
    <small>{salvando ? t('Salvando...') : t('Salvo automaticamente')}</small></header>
    {erro && <Alert severity="error" onClose={() => setErro('')}>{erro}</Alert>}
    <div className="formulario-novo-grade">
      <aside className="formulario-novo-esquerda"><div className="formulario-novo-lado-titulo"><Variable size={16} />{t('Campos do protocolo')}</div>
        <TextField size="small" placeholder={t('Buscar campo')} value={busca} onChange={(evento) => setBusca(evento.target.value)} fullWidth />
        <h4>{t('Precisa ser coletado')}</h4>
        {disponiveis.filter((campo) => !jaPreenchidos.has(campo.id)).map((campo) => <button key={campo.id} type="button" draggable={editavel}
          onDragStart={(evento) => evento.dataTransfer.setData('application/argousforms-campo', campo.id)} onClick={() => incluirCampo(campo)}>
          <strong>{campo.nome}</strong><small>{t(nomeTipo(campo.tipo))}</small></button>)}
        <h4>{t('Já preenchidos antes desta etapa')}</h4>
        {disponiveis.filter((campo) => jaPreenchidos.has(campo.id)).map((campo) => <button key={campo.id} type="button" draggable={editavel}
          onDragStart={(evento) => evento.dataTransfer.setData('application/argousforms-campo', campo.id)} onClick={() => incluirCampo(campo)}>
          <strong>{campo.nome}</strong><small>{t('Só exibe por padrão')}</small></button>)}
        {editavel && <Button startIcon={<Plus size={15} />} onClick={() => setNovoCampo(true)}>{t('Novo campo')}</Button>}
      </aside>
      <main className="formulario-novo-centro"><div className={`formulario-novo-papel ${celular ? 'celular' : ''}`}>
        <h2>{formulario.titulo}</h2>{formulario.descricao && <p>{formulario.descricao}</p>}
        {itens.map(itemVisual)}
        {editavel && modo === 'editar' && <div className="formulario-novo-adicionar" onDragOver={(evento) => evento.preventDefault()}
          onDrop={(evento) => soltar(evento, itens.length)}>
          <button type="button" onClick={() => incluirVisual('S')}>{t('Título de seção')}</button>
          <button type="button" onClick={() => incluirVisual('T')}>{t('Texto de orientação')}</button>
          <button type="button" onClick={() => incluirVisual('D')}>{t('Divisor')}</button></div>}
      </div></main>
      <aside className="formulario-novo-direita"><div className="formulario-novo-lado-titulo">{atual ? t('Propriedades') : t('Selecione um item')}</div>
        {atual?.tipo === 'campo' && <><div className="formulario-novo-grupo"><strong>{variavelAtual?.nome}</strong><small>{variavelAtual?.codigo}</small>
          <div className="formulario-novo-segmentado"><button type="button" aria-pressed={atual.campo.acesso === 'E'} disabled={!editavel}
            onClick={() => atualizarItem({ campo: { acesso: 'E' } }, true)}>{t('Preenche')}</button>
            <button type="button" aria-pressed={atual.campo.acesso === 'L'} disabled={!editavel}
              onClick={() => atualizarItem({ campo: { acesso: 'L', obrigatorio: false } }, true)}>{t('Só exibe')}</button></div>
          <FormControlLabel control={<Checkbox checked={Boolean(atual.campo.obrigatorio)} disabled={!editavel || atual.campo.acesso === 'L'}
            onChange={(evento) => atualizarItem({ campo: { obrigatorio: evento.target.checked } }, true)} />} label={t('Obrigatório')} />
        </div><div className="formulario-novo-grupo"><TextField size="small" label={t('Nome neste formulário')} disabled={!editavel} fullWidth
          value={atual.campo.nomeAlternativo || ''} onChange={(evento) => atualizarItem({ campo: { nomeAlternativo: evento.target.value } })}
          onBlur={() => persistir(itens)} />
          <TextField size="small" label={t('Texto de ajuda')} disabled={!editavel} fullWidth multiline minRows={2}
            value={atual.campo.textoAjuda || ''} onChange={(evento) => atualizarItem({ campo: { textoAjuda: evento.target.value } })}
            onBlur={() => persistir(itens)} /></div>
          <div className="formulario-novo-grupo"><strong>{t('Definição do campo')}</strong><small>{variavelAtual?.codigo} · {t(nomeTipo(variavelAtual?.tipo))}</small>
            <Button onClick={() => setCampoDefinicao(variavelAtual)}>{t('Editar campo')}</Button></div>
          {['O', 'C'].includes(variavelAtual?.tipo) && <div className="formulario-novo-grupo"><strong>{t('Opções')}</strong>
            {(variavelAtual.definicao?.opcoes || []).map((opcao) => <small key={opcao.codigo}>{opcao.rotulo}</small>)}</div>}
          <details className="formulario-novo-grupo"><summary>{t('Scripts deste campo')}</summary>
            {[['scriptAoEntrar', 'Ao entrar'], ['scriptAoMudar', 'Ao mudar'], ['scriptAoSair', 'Ao sair']].map(([chave, rotulo]) =>
              <TextField key={chave} size="small" label={t(rotulo)} value={atual.campo[chave] || ''} fullWidth multiline minRows={2} disabled={!editavel}
                onChange={(evento) => atualizarItem({ campo: { [chave]: evento.target.value } })} onBlur={() => persistir(itens)} />)}</details>
          {editavel && <Button color="error" startIcon={<Trash2 size={15} />} onClick={() => { persistir(itens.filter((item) => item !== atual)); setSelecionado(null); }}>
            {t('Remover do formulário')}</Button>}
        </>}
        {atual && atual.tipo !== 'campo' && <div className="formulario-novo-grupo">
          {atual.tipo === 'S' && <TextField label={t('Título da seção')} value={atual.titulo} inputProps={{ maxLength: 120 }} disabled={!editavel}
            onChange={(evento) => atualizarItem({ titulo: evento.target.value })} onBlur={() => persistir(itens)} fullWidth />}
          {atual.tipo === 'T' && <TextField label={t('Texto de orientação')} value={atual.conteudo} multiline minRows={4} disabled={!editavel}
            onChange={(evento) => atualizarItem({ conteudo: evento.target.value })} onBlur={() => persistir(itens)} fullWidth />}
          {atual.tipo === 'D' && <p>{t('Divisor visual')}</p>}
          {editavel && <Button color="error" startIcon={<Trash2 size={15} />} onClick={() => { persistir(itens.filter((item) => item !== atual)); setSelecionado(null); }}>
            {t('Remover')}</Button>}
        </div>}
      </aside>
    </div>
    <CampoDialogNovo campo={campoDefinicao} campos={campos} idProtocolo={idProtocolo} editavel={editavel} aberto={Boolean(campoDefinicao || novoCampo)}
      aoFechar={() => { setCampoDefinicao(null); setNovoCampo(false); }} aoSalvar={async (resposta) => {
        await aoAtualizar();
        const id = resposta?.idVariavel;
        if (novoCampo && id) incluirCampo({ id });
      }} />
  </div>;
}
