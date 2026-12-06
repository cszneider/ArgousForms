'use client';

import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Alert, Avatar, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle,
  Drawer, FormControlLabel, IconButton, MenuItem, Paper, Stack, Switch, Tab,
  Tabs, TextField, Tooltip, Typography, useMediaQuery,
} from '@mui/material';
import { AlertTriangle, ArrowRight, ChevronRight, LockKeyhole, Pencil, Plus, Search, Users, X, ZoomIn, ZoomOut } from 'lucide-react';
import { executar } from '../login/autenticacao.js';
import CadastroPessoaForm from '../../interface/argous/cadastro-pessoa-form.js';
import { confirmar } from '../../components/confirmacao.js';
import './organizacao-acessos.css';

const nomeTag = (tags, codigo) => tags.find((tag) => tag.codigo === codigo)?.nomeExibicao || codigo;
const departamento = (grupo) => grupo.tags?.includes('departamento');
const departamentoAtivo = (grupo) => grupo.ativo && departamento(grupo);
const entradaInterruptor = { input: { role: 'switch' } };
const situacoes = ['todos', 'ativo', 'convidado', 'inativo'];
const nomeExibido = (registro) => registro.nomeSocial || registro.nome;
const iniciais = (nome) => (nome || '?').trim().split(/\s+/).slice(0, 2).map((parte) => parte[0]).join('').toUpperCase();

export default function OrganizacaoAcessos({ podeOrganizar, podeAdministrar, abrirConfiguracoes }) {
  const [aba, setAba] = useState(podeOrganizar ? 'organograma' : 'usuarios');
  const [organizacao, setOrganizacao] = useState({ grupos: [], tags: [], vinculos: [], tagsVinculo: [], tagsUsuario: [], usuarios: [] });
  const [pendencias, setPendencias] = useState([]);
  const [cadastro, setCadastro] = useState({ pessoas: [], usuarios: [] });
  const [erro, setErro] = useState('');
  const [aviso, setAviso] = useState('');
  const [carregando, setCarregando] = useState(true);
  const [salvando, setSalvando] = useState(false);
  const [busca, setBusca] = useState('');
  const [situacao, setSituacao] = useState('todos');
  const [grupoEditado, setGrupoEditado] = useState(null);
  const [novoVinculoUsuario, setNovoVinculoUsuario] = useState('');
  const [novaTagVinculo, setNovaTagVinculo] = useState('');
  const [tagEditada, setTagEditada] = useState(null);
  const [cadastroEditado, setCadastroEditado] = useState(null);
  const [pendenciasAbertas, setPendenciasAbertas] = useState(false);
  const [mostrarUsuarios, setMostrarUsuarios] = useState(false);
  const [zoom, setZoom] = useState(100);
  const [idGrupoArrastado, setIdGrupoArrastado] = useState(null);
  const [idDestinoSobCursor, setIdDestinoSobCursor] = useState(null);
  const [edicaoPainel, setEdicaoPainel] = useState(null);
  const [renomeando, setRenomeando] = useState(false);
  const [nomeEmEdicao, setNomeEmEdicao] = useState('');
  const [idGrupoFiltroUsuarios, setIdGrupoFiltroUsuarios] = useState(null);
  const viewportRef = useRef(null);
  const telaEstreita = useMediaQuery('(max-width:899px)');

  function centralizarArvore() {
    setZoom(100);
    requestAnimationFrame(() => {
      const viewport = viewportRef.current;
      if (viewport) {
        viewport.scrollLeft = (viewport.scrollWidth - viewport.clientWidth) / 2;
        viewport.scrollTop = 0;
      }
    });
  }

  const carregar = useCallback(async () => {
    setErro('');
    setCarregando(true);
    try {
      const [grupos, vinculos, pessoas, avisos] = await Promise.all([
        podeOrganizar ? executar('LISTAR_ORGANIZACAO') : Promise.resolve({ grupos: [], tags: [] }),
        podeOrganizar ? executar('LISTAR_VINCULOS_ORGANIZACAO') : Promise.resolve({ vinculos: [], tagsVinculo: [], tagsUsuario: [], usuarios: [] }),
        podeAdministrar ? executar('LISTAR_PESSOAS_USUARIOS') : Promise.resolve({ pessoas: [], usuarios: [] }),
        podeOrganizar ? executar('LISTAR_PENDENCIAS_ORGANIZACAO') : Promise.resolve({ pendencias: [] }),
      ]);
      setOrganizacao({ ...grupos, ...vinculos });
      setCadastro(pessoas);
      setPendencias(avisos.pendencias || []);
    } catch (falha) {
      setErro(falha.message);
    } finally {
      setCarregando(false);
    }
  }, [podeOrganizar, podeAdministrar]);

  useEffect(() => { queueMicrotask(carregar); }, [carregar]);

  const tagsDisponiveisVinculo = organizacao.tags.filter((tag) => tag.vinculo && tag.ativo);
  const departamentos = organizacao.grupos.filter(departamentoAtivo);
  const gruposPorId = new Map(organizacao.grupos.map((grupo) => [grupo.idGrupo, grupo]));
  const filhosPorSuperior = new Map();
  for (const grupo of departamentos) {
    const superior = grupo.idGrupoSuperior ?? null;
    if (!filhosPorSuperior.has(superior)) filhosPorSuperior.set(superior, []);
    filhosPorSuperior.get(superior).push(grupo);
  }
  const raizes = filhosPorSuperior.get(null) || [];
  const alcancados = new Set();
  const fila = [...raizes];
  for (let indice = 0; indice < fila.length; indice++) {
    const grupo = fila[indice];
    alcancados.add(grupo.idGrupo);
    fila.push(...(filhosPorSuperior.get(grupo.idGrupo) || []));
  }
  const inconsistentes = departamentos.filter((grupo) => !alcancados.has(grupo.idGrupo));
  const outrosGrupos = organizacao.grupos.filter((grupo) => !departamentoAtivo(grupo));

  function superiorPermitido(idGrupo, pai) {
    if (!departamentoAtivo(pai)) return false;
    const visitados = new Set();
    let atual = pai;
    while (atual && !visitados.has(atual.idGrupo)) {
      if (atual.idGrupo === idGrupo) return false;
      visitados.add(atual.idGrupo);
      atual = gruposPorId.get(atual.idGrupoSuperior);
    }
    return true;
  }

  const superiores = grupoEditado ? departamentos.filter((pai) => superiorPermitido(grupoEditado.idGrupo, pai)) : [];
  const superiorInvalido = grupoEditado?.idGrupoSuperior != null
    && !superiores.some((pai) => pai.idGrupo === grupoEditado.idGrupoSuperior);
  const gruposFiltrados = organizacao.grupos.filter((grupo) => `${grupo.nome} ${(organizacao.vinculos || []).filter((vinculo) => vinculo.idGrupo === grupo.idGrupo && vinculo.ativo).map((vinculo) => organizacao.usuarios.find((usuario) => usuario.idUsuario === vinculo.idUsuario)?.nome).join(' ')}`.toLocaleLowerCase('pt-BR').includes(busca.toLocaleLowerCase('pt-BR')));
  const gruposVisiveis = new Set();
  if (busca) {
    for (const grupo of gruposFiltrados) {
      let atual = grupo;
      while (atual && !gruposVisiveis.has(atual.idGrupo)) {
        gruposVisiveis.add(atual.idGrupo);
        atual = gruposPorId.get(atual.idGrupoSuperior);
      }
    }
  }
  const contagens = useMemo(() => Object.fromEntries(situacoes.map((status) => [status, status === 'todos' ? cadastro.usuarios.length : cadastro.usuarios.filter((usuario) => usuario.situacao === status).length])), [cadastro.usuarios]);

  async function executarAcao(operacao, dados, mensagem) {
    setAviso('');
    setSalvando(true);
    setErro('');
    try {
      await executar(operacao, dados);
      await carregar();
      setAviso(mensagem);
      return true;
    } catch (falha) {
      setErro(falha.message);
      return false;
    } finally {
      setSalvando(false);
    }
  }

  function editarGrupo(grupo) {
    setErro('');
    setAviso('');
    setNovoVinculoUsuario('');
    setNovaTagVinculo(tagsDisponiveisVinculo.find((tag) => tag.codigo === 'gestor')?.codigo || '');
    setEdicaoPainel(null);
    setRenomeando(false);
    setNomeEmEdicao('');
    setGrupoEditado(grupo ? { ...grupo, tags: [...(grupo.tags || [])] } : { idGrupo: null, idGrupoSuperior: null, nome: '', ativo: true, tags: ['departamento'] });
  }

  async function alterarGrupo(alteracoes, mensagem = 'Grupo atualizado.') {
    if (!grupoEditado?.idGrupo) return false;
    const atualizado = { ...grupoEditado, ...alteracoes };
    if (!atualizado.nome.trim()) {
      setErro('Informe o nome do grupo.');
      return false;
    }
    const ok = await executarAcao('SALVAR_GRUPO', atualizado, mensagem);
    if (ok) setGrupoEditado(atualizado);
    return ok;
  }

  async function salvarGrupo() {
    setAviso('');
    setErro('');
    if (superiorInvalido) return setErro('Selecione um superior válido ou Nenhum (topo).');
    if (!grupoEditado?.nome.trim()) return setErro('Informe o nome do grupo.');
    if (!grupoEditado.tags.includes('departamento') && grupoEditado.idGrupoSuperior) return setErro('Somente departamentos podem ter superior.');
    const ok = await executarAcao('SALVAR_GRUPO', { ...grupoEditado, nome: grupoEditado.nome.trim(), idGrupoSuperior: grupoEditado.idGrupoSuperior || null }, 'Grupo salvo.');
    if (ok) setGrupoEditado(null);
  }

  async function adicionarPessoaAoGrupo() {
    if (!grupoEditado?.idGrupo || !novoVinculoUsuario || !novaTagVinculo) return;
    if (novaTagVinculo === 'lotacao') {
      const lotacaoAtual = organizacao.tagsVinculo.find((tag) => tag.idUsuario === novoVinculoUsuario && tag.codigo === 'lotacao' && tag.ativo);
      if (lotacaoAtual && lotacaoAtual.idGrupo !== grupoEditado.idGrupo) {
        const pessoa = organizacao.usuarios.find((item) => item.idUsuario === novoVinculoUsuario)?.nome || 'Esta pessoa';
        const grupoAtual = organizacao.grupos.find((item) => item.idGrupo === lotacaoAtual.idGrupo)?.nome || 'outro departamento';
        if (!await confirmar({ titulo: 'Mudar a lotação?', mensagem: `${pessoa} está lotado em ${grupoAtual}. Mudar a lotação para ${grupoEditado.nome}?` })) return;
      }
    }
    const ok = await executarAcao('ATRIBUIR_TAG_NO_GRUPO', { idUsuario: novoVinculoUsuario, idGrupo: grupoEditado.idGrupo, codigo: novaTagVinculo }, 'Vínculo atualizado.');
    if (ok) setNovoVinculoUsuario('');
  }

  function encerrarArrasto() {
    setIdGrupoArrastado(null);
    setIdDestinoSobCursor(null);
  }

  async function mudarSuperior(grupo, pai) {
    if (salvando) return;
    if (!departamentoAtivo(grupo) || !superiorPermitido(grupo.idGrupo, pai)) {
      setAviso('');
      setErro('O superior deve ser um departamento ativo e não pode ser o próprio grupo nem um subordinado dele.');
      return;
    }
    if (!await confirmar({ titulo: 'Mudar superior?', mensagem: `${grupo.nome} passará a responder a ${pai.nome}. Confirmar?` })) return;
    await executarAcao('SALVAR_GRUPO', { ...grupo, idGrupoSuperior: pai.idGrupo, tags: grupo.tags || [] }, 'Superior alterado.');
  }

  async function salvarTag() {
    if (!tagEditada) return;
    const operacao = tagEditada.nova ? 'CRIAR_TAG' : 'ALTERAR_TAG';
    const ok = await executarAcao(operacao, {
      codigo: tagEditada.codigo, descricao: tagEditada.descricao || '', nomeExibicao: tagEditada.nomeExibicao || '',
      restrita: Boolean(tagEditada.restrita), grupo: Boolean(tagEditada.grupo), usuario: Boolean(tagEditada.usuario),
      vinculo: Boolean(tagEditada.vinculo), ativa: Boolean(tagEditada.ativo),
    }, 'Tag salva.');
    if (ok) setTagEditada(null);
  }

  function grupoCaixa(grupo, exibirRamo = false, raiz = false) {
    if (busca && !exibirRamo && !gruposVisiveis.has(grupo.idGrupo)) return null;
    const mostrarSubordinados = exibirRamo || gruposFiltrados.includes(grupo);
    const origem = gruposPorId.get(idGrupoArrastado);
    const destinoValido = Boolean(origem && !salvando && superiorPermitido(origem.idGrupo, grupo));
    const destinoInvalidoSobCursor = Boolean(origem && !destinoValido && idDestinoSobCursor === grupo.idGrupo);
    const gestores = organizacao.tagsVinculo.filter((tag) => tag.idGrupo === grupo.idGrupo && tag.codigo === 'gestor' && tag.ativo)
      .map((tag) => organizacao.usuarios.find((usuario) => usuario.idUsuario === tag.idUsuario)?.nome).filter(Boolean);
    const lotados = organizacao.tagsVinculo.filter((tag) => tag.idGrupo === grupo.idGrupo && tag.codigo === 'lotacao' && tag.ativo).length;
    const filhosVisiveis = (filhosPorSuperior.get(grupo.idGrupo) || []).filter((subordinado) => !busca || mostrarSubordinados || gruposVisiveis.has(subordinado.idGrupo));
    return <li key={grupo.idGrupo} className={raiz ? 'organograma-raiz' : undefined}>
      <Box sx={{ position: 'relative' }}>
        <Paper component="button" type="button" aria-label={`Abrir ${grupo.nome}`}
          draggable onDragStart={(evento) => {
            evento.dataTransfer.effectAllowed = 'move';
            evento.dataTransfer.setData('text/plain', String(grupo.idGrupo));
            setIdGrupoArrastado(grupo.idGrupo);
          }}
          onDragEnd={encerrarArrasto}
          onDragOver={(evento) => {
            if (!origem) return;
            setIdDestinoSobCursor(grupo.idGrupo);
            evento.dataTransfer.dropEffect = destinoValido ? 'move' : 'none';
            if (destinoValido) evento.preventDefault();
          }}
          onDragLeave={(evento) => {
            const proximo = evento.relatedTarget;
            if (proximo instanceof Node && evento.currentTarget.contains(proximo)) return;
            setIdDestinoSobCursor((atual) => atual === grupo.idGrupo ? null : atual);
          }}
          onDrop={(evento) => {
            if (!origem) return;
            evento.preventDefault();
            encerrarArrasto();
            if (destinoValido) mudarSuperior(origem, grupo);
          }}
          onClick={() => editarGrupo(grupo)}
          sx={{
            p: 2, width: 220, minHeight: 92, textAlign: 'left', cursor: destinoInvalidoSobCursor ? 'not-allowed' : 'pointer',
            border: '1px solid', borderColor: gestores.length ? 'divider' : 'error.main',
            borderStyle: gestores.length ? 'solid' : 'dashed',
            ...(grupoEditado?.idGrupo === grupo.idGrupo && { outline: '2px solid', outlineColor: 'primary.dark', outlineOffset: 2 }),
            ...(destinoValido && { outline: '2px solid', outlineColor: 'primary.main', outlineOffset: 2 }),
            '&:focus-visible': { outline: '3px solid', outlineColor: 'primary.main' },
          }}>
          <Typography fontWeight={700}>{grupo.nome}</Typography>
          {gestores.length ? <Stack direction="row" alignItems="center" gap={0.875} sx={{ mt: 0.75 }}><Avatar sx={{ width: 23, height: 23, fontSize: 9, fontWeight: 600, bgcolor: '#E6F0EC', color: '#1F5C4A' }}>{iniciais(gestores[0])}</Avatar><Typography variant="body2" color="text.secondary" noWrap>{gestores.join(', ')}</Typography></Stack>
            : <Stack direction="row" alignItems="center" gap={0.5} sx={{ mt: 0.75, color: 'error.main' }}><AlertTriangle size={15} style={{ flexShrink: 0, marginRight: 4 }} /><Typography variant="body2">Sem gestor</Typography></Stack>}
          <Typography variant="caption">{lotados} {lotados === 1 ? 'pessoa lotada' : 'pessoas lotadas'}</Typography>
        </Paper>
        {destinoInvalidoSobCursor && <Alert severity="warning" icon={false}
          sx={{ position: 'absolute', top: '100%', left: 0, zIndex: 1, pointerEvents: 'none', width: 'max-content', maxWidth: 'min(320px, 70vw)', py: 0 }}>
          {salvando ? 'Aguarde a gravação.' : origem.idGrupo === grupo.idGrupo
            ? 'Um departamento não pode ser seu próprio superior.'
            : `Não é possível: ${grupo.nome} é subordinado de ${origem.nome}.`}
        </Alert>}
      </Box>
      {filhosVisiveis.length > 0 && <ul>{filhosVisiveis.map((subordinado) => grupoCaixa(subordinado, mostrarSubordinados))}</ul>}
    </li>;
  }

  function painelGrupo() {
    if (!grupoEditado) return null;

    if (!grupoEditado.idGrupo) return <Box sx={{ p: 2, display: 'grid', gap: 2, overflowY: 'auto' }}>
      <Stack direction="row" alignItems="center"><Typography variant="h5" sx={{ flex: 1 }}>Novo grupo</Typography><IconButton aria-label="Fechar painel" onClick={() => setGrupoEditado(null)}><X size={20} /></IconButton></Stack>
      {erro && <Alert severity="error" onClose={() => setErro('')}>{erro}</Alert>}
      <TextField label="Nome" value={grupoEditado.nome} onChange={(evento) => setGrupoEditado({ ...grupoEditado, nome: evento.target.value })} />
      <FormControlLabel control={<Switch slotProps={entradaInterruptor} checked={departamento(grupoEditado)} onChange={(evento) => setGrupoEditado({ ...grupoEditado, tags: evento.target.checked ? [...grupoEditado.tags, 'departamento'] : grupoEditado.tags.filter((tag) => tag !== 'departamento'), idGrupoSuperior: evento.target.checked ? grupoEditado.idGrupoSuperior : null })} />} label="É departamento" />
      {departamento(grupoEditado) && <TextField select label="Superior" value={grupoEditado.idGrupoSuperior ?? ''} onChange={(evento) => setGrupoEditado({ ...grupoEditado, idGrupoSuperior: evento.target.value ? Number(evento.target.value) : null })} slotProps={{ inputLabel: { shrink: true }, select: { displayEmpty: true } }}><MenuItem value="">Nenhum (topo)</MenuItem>{superiores.map((item) => <MenuItem key={item.idGrupo} value={item.idGrupo}>{item.nome}</MenuItem>)}</TextField>}
      <Button variant="contained" disabled={salvando} onClick={salvarGrupo}>Criar grupo</Button>
    </Box>;

    const vinculados = organizacao.tagsVinculo.filter((tag) => tag.idGrupo === grupoEditado.idGrupo && tag.ativo);
    const gestao = vinculados.filter((tag) => ['gestor', 'substituto', 'supervisor'].includes(tag.codigo));
    const lotados = vinculados.filter((tag) => tag.codigo === 'lotacao');
    const participantes = organizacao.vinculos.filter((item) => item.idGrupo === grupoEditado.idGrupo && item.ativo && !lotados.some((tag) => tag.idUsuario === item.idUsuario) && !gestao.some((tag) => tag.idUsuario === item.idUsuario));
    const usuario = (id) => organizacao.usuarios.find((item) => item.idUsuario === id);
    const linhaPessoa = (id, legenda, papel = null) => {
      const pessoa = usuario(id);
      return <Stack key={`${id}-${papel || legenda}`} direction="row" alignItems="center" gap={1} sx={{ minWidth: 0 }}>
        <Avatar sx={{ width: 30, height: 30, fontSize: 11, fontWeight: 600, bgcolor: '#E6F0EC', color: '#1F5C4A' }}>{iniciais(pessoa?.nome)}</Avatar>
        <Box sx={{ flex: 1, minWidth: 0 }}><Typography variant="body2" fontWeight={600} noWrap>{pessoa?.nome || id}</Typography><Typography variant="caption" color="text.secondary" noWrap sx={{ display: 'block' }}>{pessoa?.cargo || legenda || pessoa?.email || 'Cargo não informado'}</Typography></Box>
        {papel && <Chip label={nomeTag(organizacao.tags, papel).toLowerCase()} size="small" sx={{ bgcolor: papel === 'substituto' ? '#E8F0FD' : '#E6F0EC', color: papel === 'substituto' ? '#315F9E' : '#1F5C4A', fontWeight: 600 }} />}
        {papel && ((edicaoPainel === 'gestao' && ['gestor', 'substituto', 'supervisor'].includes(papel)) || (edicaoPainel === 'lotados' && papel === 'lotacao') || (edicaoPainel === 'participantes' && !['gestor', 'substituto', 'supervisor', 'lotacao'].includes(papel))) && <IconButton size="small" aria-label={`Remover ${papel} de ${pessoa?.nome || id}`} disabled={salvando} onClick={() => executarAcao('SALVAR_TAG_VINCULO', { idUsuario: id, idGrupo: grupoEditado.idGrupo, codigo: papel, ativo: false }, 'Vínculo atualizado.')}><X size={15} /></IconButton>}
      </Stack>;
    };
    const tituloSecao = (titulo, acao = null, onClick = null) => <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 1, width: '100%' }}>
      <Typography variant="overline" noWrap sx={{ fontWeight: 700, lineHeight: 1.3, color: 'text.secondary' }}>{titulo}</Typography>
      {acao && <Button size="small" onClick={onClick} sx={{ flexShrink: 0, minWidth: 0 }}>{acao}</Button>}
    </Box>;
    const abrirEdicao = (secao, codigo) => {
      setEdicaoPainel(edicaoPainel === secao ? null : secao);
      setNovoVinculoUsuario('');
      setNovaTagVinculo(codigo || '');
    };
    const seletorPessoa = (papeis) => <Stack gap={1} sx={{ pt: 1 }}>
      <Stack direction="row" gap={1}>
        <TextField select size="small" label="Pessoa" value={novoVinculoUsuario} onChange={(evento) => setNovoVinculoUsuario(evento.target.value)} sx={{ flex: 1, minWidth: 0 }}><MenuItem value="">Selecione</MenuItem>{organizacao.usuarios.map((item) => <MenuItem key={item.idUsuario} value={item.idUsuario}>{item.nome}</MenuItem>)}</TextField>
        <TextField select size="small" label="Papel" value={novaTagVinculo} onChange={(evento) => setNovaTagVinculo(evento.target.value)} sx={{ flex: 1, minWidth: 0 }}><MenuItem value="">Selecione</MenuItem>{papeis.map((tag) => <MenuItem key={tag.codigo} value={tag.codigo}>{tag.nomeExibicao}</MenuItem>)}</TextField>
      </Stack>
      <Button disabled={!novoVinculoUsuario || !novaTagVinculo || salvando} onClick={adicionarPessoaAoGrupo}>Adicionar pessoa</Button>
    </Stack>;
    const secao = (titulo, acao, onClick, conteudo) => <Box sx={{ px: 2, py: 1.5, borderTop: '1px solid', borderColor: 'divider', display: 'grid', gap: 1 }}>
      {tituloSecao(titulo, acao, onClick)}{conteudo}
    </Box>;
    const papeisGestao = tagsDisponiveisVinculo.filter((tag) => ['gestor', 'substituto', 'supervisor'].includes(tag.codigo));
    const papeisParticipantes = tagsDisponiveisVinculo.filter((tag) => !['gestor', 'substituto', 'supervisor', 'lotacao'].includes(tag.codigo));
    const tagsGrupo = organizacao.tags.filter((tag) => tag.grupo && tag.ativo);

    return <Box sx={{ display: 'flex', flexDirection: 'column', height: '100%', minHeight: 0, overflow: 'hidden' }}>
      <Box sx={{ px: 2, py: 1.5, bgcolor: 'background.paper', borderBottom: '1px solid', borderColor: 'divider', zIndex: 2 }}>
        <Box sx={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1fr) auto auto', alignItems: 'start', gap: 0.5 }}>
          {renomeando ? <TextField size="small" aria-label="Nome do grupo" value={nomeEmEdicao} onChange={(evento) => setNomeEmEdicao(evento.target.value)} onKeyDown={(evento) => { if (evento.key === 'Enter') evento.currentTarget.blur(); if (evento.key === 'Escape') setRenomeando(false); }} onBlur={async () => { if (renomeando && nomeEmEdicao !== grupoEditado.nome) await alterarGrupo({ nome: nomeEmEdicao }, 'Nome atualizado.'); setRenomeando(false); }} />
            : <Stack direction="row" alignItems="center" gap={0.5} sx={{ flexWrap: 'wrap', minWidth: 0 }}><Typography variant="h6" sx={{ minWidth: 0, overflowWrap: 'anywhere' }}>{grupoEditado.nome}</Typography><Chip size="small" label={departamento(grupoEditado) ? 'Departamento' : 'Grupo'} color="primary" /></Stack>}
          <Tooltip title="Renomear grupo"><IconButton size="small" aria-label="Renomear grupo" onClick={() => { setNomeEmEdicao(grupoEditado.nome); setRenomeando(true); }}><Pencil size={16} /></IconButton></Tooltip>
          <IconButton aria-label="Fechar painel" onClick={() => setGrupoEditado(null)}><X size={20} /></IconButton>
        </Box>
        <TextField select size="small" label="Superior" value={superiorInvalido ? 'invalido' : grupoEditado.idGrupoSuperior ?? ''} disabled={salvando || !departamento(grupoEditado)} onChange={(evento) => alterarGrupo({ idGrupoSuperior: evento.target.value ? Number(evento.target.value) : null }, 'Superior atualizado.')} slotProps={{ inputLabel: { shrink: true }, select: { displayEmpty: true } }} sx={{ mt: 1.5 }}><MenuItem value="">Nenhum (topo)</MenuItem>{superiorInvalido && <MenuItem value="invalido" disabled>Superior atual inválido</MenuItem>}{superiores.map((item) => <MenuItem key={item.idGrupo} value={item.idGrupo}>{item.nome}</MenuItem>)}</TextField>
      </Box>
      <Box sx={{ flex: 1, minHeight: 0, overflowY: 'auto' }}>
        {erro && <Alert severity="error" onClose={() => setErro('')} sx={{ m: 1.5 }}>{erro}</Alert>}
        {secao('GESTÃO', 'Editar', () => abrirEdicao('gestao', 'gestor'), <>
          {gestao.filter((tag) => tag.codigo !== 'supervisor').map((tag) => linhaPessoa(tag.idUsuario, nomeTag(organizacao.tags, tag.codigo), tag.codigo))}
          {gestao.filter((tag) => tag.codigo === 'supervisor').map((tag) => linhaPessoa(tag.idUsuario, 'Supervisor', tag.codigo))}
          {!gestao.length && <Typography variant="body2" color="text.secondary">Nenhum gestor ou substituto</Typography>}
          {!gestao.some((tag) => tag.codigo === 'supervisor') && <Typography variant="caption" color="text.secondary">Supervisor: ninguém</Typography>}
          {edicaoPainel === 'gestao' && seletorPessoa(papeisGestao)}
        </>)}
        {secao(`LOTADOS (${lotados.length})`, '+ Adicionar', () => abrirEdicao('lotados', 'lotacao'), <>
          {lotados.slice(0, 4).map((tag) => linhaPessoa(tag.idUsuario, usuario(tag.idUsuario)?.email || 'Cargo não informado', edicaoPainel === 'lotados' ? 'lotacao' : null))}
          {!lotados.length && <Typography variant="body2" color="text.secondary">Nenhum lotado</Typography>}
          {lotados.length > 0 && podeAdministrar && <Button size="small" sx={{ justifySelf: 'start' }} onClick={() => { setIdGrupoFiltroUsuarios(grupoEditado.idGrupo); setAba('usuarios'); setSituacao('todos'); setGrupoEditado(null); setBusca(''); }}>{lotados.length === 1 ? 'Ver em Usuários' : `Ver os ${lotados.length} em Usuários`}</Button>}
          {edicaoPainel === 'lotados' && seletorPessoa(tagsDisponiveisVinculo.filter((tag) => tag.codigo === 'lotacao'))}
        </>)}
        {secao(`TAMBÉM PARTICIPAM (${participantes.length})`, '+ Adicionar', () => abrirEdicao('participantes', papeisParticipantes[0]?.codigo), <>
          {participantes.map((item) => linhaPessoa(item.idUsuario, usuario(item.idUsuario)?.email || 'Vínculo de apoio', edicaoPainel === 'participantes' ? vinculados.find((tag) => tag.idUsuario === item.idUsuario && !['gestor', 'substituto', 'supervisor', 'lotacao'].includes(tag.codigo))?.codigo : null))}
          {!participantes.length && <Typography variant="body2" color="text.secondary">Nenhum participante adicional</Typography>}
          {edicaoPainel === 'participantes' && (papeisParticipantes.length ? seletorPessoa(papeisParticipantes) : <Typography variant="body2" color="text.secondary">Não há papéis de vínculo disponíveis para adicionar participantes.</Typography>)}
        </>)}
        {secao('TAGS DO GRUPO', 'Editar', () => abrirEdicao('tags'), <>
          <Stack direction="row" gap={0.5} sx={{ flexWrap: 'wrap' }}>{grupoEditado.tags.map((codigo) => <Chip key={codigo} label={nomeTag(organizacao.tags, codigo)} size="small" />)}</Stack>
          {edicaoPainel === 'tags' && <Stack gap={0.5}>{tagsGrupo.map((tag) => <FormControlLabel key={tag.codigo} control={<Switch slotProps={entradaInterruptor} size="small" disabled={salvando} checked={grupoEditado.tags.includes(tag.codigo)} onChange={(evento) => alterarGrupo({ tags: evento.target.checked ? [...grupoEditado.tags, tag.codigo] : grupoEditado.tags.filter((codigo) => codigo !== tag.codigo), ...(tag.codigo === 'departamento' && !evento.target.checked ? { idGrupoSuperior: null } : {}) }, 'Tag do grupo atualizada.')} />} label={tag.nomeExibicao} />)}</Stack>}
        </>)}
        {secao('USADO EM PROTOCOLOS', null, null, grupoEditado.protocolos?.length ? grupoEditado.protocolos.map((protocolo) => <Typography key={protocolo} variant="body2">{protocolo}</Typography>) : <Typography variant="body2" color="text.secondary">Nenhum protocolo publicado vigente.</Typography>)}
      </Box>
      <Box sx={{ p: 2, borderTop: '1px solid', borderColor: 'divider', bgcolor: 'background.paper' }}><Button color="error" variant="outlined" disabled={salvando} onClick={async () => {
        if (grupoEditado.ativo && !await confirmar({ titulo: 'Desativar grupo?', mensagem: `Desativar ${grupoEditado.nome}?`, textoConfirmar: 'Desativar', perigo: true })) return;
        await alterarGrupo({ ativo: !grupoEditado.ativo }, grupoEditado.ativo ? 'Grupo desativado.' : 'Grupo reativado.');
      }}>{grupoEditado.ativo ? 'Desativar grupo' : 'Reativar grupo'}</Button></Box>
    </Box>;
  }

  return <Box sx={{ display: 'grid', gap: 2 }}>
    <Stack direction={{ xs: 'column', lg: 'row' }} sx={{ alignItems: { lg: 'center' } }} gap={2}>
      <Box sx={{ flexShrink: 0 }}><Typography variant="overline">ADMINISTRAÇÃO DA INSTITUIÇÃO</Typography><Typography variant="h4" component="h1">Organização e acessos</Typography>
        <Typography color="text.secondary">Equipes, pessoas e permissões em um só lugar.</Typography></Box>
      <Tabs value={aba} onChange={(_, valor) => { setAba(valor); setBusca(''); setErro(''); setAviso(''); setIdGrupoFiltroUsuarios(null); }} variant="scrollable" scrollButtons="auto" aria-label="Organização e acessos"
        sx={{ minHeight: 38, bgcolor: 'action.hover', borderRadius: 2, p: 0.5, '& .MuiTabs-indicator': { display: 'none' }, '& .MuiTab-root': { minHeight: 32, textTransform: 'none', borderRadius: 1.5, px: 1.5, py: 0.5 }, '& .Mui-selected': { bgcolor: 'background.paper', boxShadow: 1 } }}>
        {podeOrganizar && <Tab value="organograma" label="Organograma" />}
        {podeAdministrar && <Tab value="usuarios" label="Usuários" />}
        {podeAdministrar && <Tab value="pessoas" label="Pessoas" />}
        {podeOrganizar && <Tab value="tags" label="Tags" />}
      </Tabs>
      <Stack direction="row" gap={1} sx={{ flex: 1, justifyContent: { lg: 'flex-end' }, flexWrap: 'wrap' }}>
        {podeOrganizar && !carregando && <Button variant="outlined" startIcon={<AlertTriangle size={16} />} onClick={() => setPendenciasAbertas(true)} sx={{ color: '#8A4A0B', borderColor: '#F2D3A6', bgcolor: '#FDF1E1', whiteSpace: 'nowrap', '&:hover': { bgcolor: '#FBE7CB', borderColor: '#E8BF86' } }}>{pendencias.length} pendência{pendencias.length === 1 ? '' : 's'} de cadastro</Button>}
        {abrirConfiguracoes && <Button variant="text" onClick={abrirConfiguracoes}>Papéis e instituição <ArrowRight size={16} /></Button>}
      </Stack>
    </Stack>
    {erro && !grupoEditado && !tagEditada && <Alert severity="error" onClose={() => setErro('')}>{erro}</Alert>}
    {aviso && <Alert severity="success" onClose={() => setAviso('')}>{aviso}</Alert>}
    {carregando && <Typography>Carregando organização…</Typography>}
    {!carregando && aba === 'organograma' && podeOrganizar && <Box sx={{ display: 'flex', minWidth: 0, height: 'min(760px, calc(100vh - 210px))', minHeight: 480, gap: 2 }}>
      <Paper variant="outlined" sx={{ display: 'flex', flexDirection: 'column', flex: 1, minWidth: 0, overflow: 'hidden' }}>
      <Stack direction={{ xs: 'column', sm: 'row' }} gap={1} sx={{ alignItems: 'center', p: 1.5, borderBottom: '1px solid', borderColor: 'divider' }}>
        <TextField size="small" label="Buscar grupo ou pessoa" value={busca} onChange={(evento) => setBusca(evento.target.value)} slotProps={{ input: { startAdornment: <Search size={17} /> } }} sx={{ flex: 1, minWidth: 120 }} />
        <Tooltip title="Reduzir"><IconButton aria-label="Reduzir" onClick={() => setZoom(Math.max(70, zoom - 10))}><ZoomOut /></IconButton></Tooltip>
        <Typography variant="body2">{zoom}%</Typography>
        <Tooltip title="Ampliar"><IconButton aria-label="Ampliar" onClick={() => setZoom(Math.min(130, zoom + 10))}><ZoomIn /></IconButton></Tooltip>
        <Button onClick={centralizarArvore}>Centralizar</Button>
        <Button variant="contained" startIcon={<Plus size={18} />} onClick={() => editarGrupo(null)} sx={{ flexShrink: 0, whiteSpace: 'nowrap' }}>Novo grupo</Button>
      </Stack>
      <Box ref={viewportRef} className="organograma-viewport">
        <Box className="organograma-arvore" sx={{ transform: `scale(${zoom / 100})`, transformOrigin: 'top center' }}>
        <ul>{raizes.map((grupo) => grupoCaixa(grupo, false, true))}</ul>
        {!departamentos.length && <Alert severity="info">Ainda não há departamentos ativos.</Alert>}
        </Box>
        <Typography variant="caption" color="text.secondary" sx={{ display: 'block', textAlign: 'center', mt: 2 }}>Arraste uma caixa sobre outra para mudar o superior · clique para ver e editar</Typography>
      </Box>
      <Box sx={{ p: 1.5, borderTop: '1px solid', borderColor: 'divider' }}>
      <Typography variant="subtitle2">Grupos fora da hierarquia</Typography>
      {inconsistentes.length > 0 && <Alert severity="warning">
        Hierarquia inconsistente
        <Stack direction="row" gap={1} sx={{ flexWrap: 'wrap', mt: 1 }}>
          {inconsistentes.map((grupo) => <Button key={grupo.idGrupo} variant="outlined" onClick={() => editarGrupo(grupo)}>{grupo.nome}</Button>)}
        </Stack>
      </Alert>}
      <Stack direction="row" sx={{ flexWrap: 'wrap' }} gap={1}>{outrosGrupos.filter((grupo) => gruposFiltrados.includes(grupo)).map((grupo) => <Button key={grupo.idGrupo} variant="outlined" onClick={() => editarGrupo(grupo)}>{grupo.nome}{!grupo.ativo && ' (inativo)'}</Button>)}</Stack>
      </Box>
      </Paper>
      {grupoEditado && !telaEstreita && <Paper component="aside" aria-label="Grupo selecionado" variant="outlined" sx={{ width: 410, flexShrink: 0, display: 'flex', flexDirection: 'column', overflow: 'hidden', borderLeft: '1px solid', borderColor: 'divider' }}>
        {painelGrupo()}
      </Paper>}
    </Box>}
    {aba === 'usuarios' && podeAdministrar && <>
      <Stack direction={{ xs: 'column', sm: 'row' }} gap={1}>
        <TextField size="small" label="Buscar nome ou e-mail" value={busca} onChange={(evento) => setBusca(evento.target.value)} />
        <Button variant="contained" startIcon={<Plus size={18} />} onClick={() => setCadastroEditado({ modo: 'usuario' })}>Convidar colaborador</Button>
      </Stack>
      {idGrupoFiltroUsuarios && <Chip label={`Lotados em ${organizacao.grupos.find((grupo) => grupo.idGrupo === idGrupoFiltroUsuarios)?.nome || 'grupo'}`} onDelete={() => setIdGrupoFiltroUsuarios(null)} sx={{ justifySelf: 'start' }} />}
      <Stack direction="row" gap={1} sx={{ flexWrap: 'wrap' }}>{situacoes.map((status) => <Chip key={status} clickable color={situacao === status ? 'primary' : 'default'} label={`${status === 'todos' ? 'Todos' : status[0].toUpperCase() + status.slice(1)} ${contagens[status]}`} onClick={() => setSituacao(status)} />)}</Stack>
      <Stack gap={1}>{cadastro.usuarios.filter((item) => (situacao === 'todos' || item.situacao === situacao) && (!idGrupoFiltroUsuarios || organizacao.tagsVinculo.some((tag) => tag.idGrupo === idGrupoFiltroUsuarios && tag.idUsuario === item.idUsuario && tag.codigo === 'lotacao' && tag.ativo)) && `${item.nome} ${item.email}`.toLocaleLowerCase('pt-BR').includes(busca.toLocaleLowerCase('pt-BR'))).map((item) => <Paper key={item.idUsuario} variant="outlined" sx={{ p: 2, display: 'flex', alignItems: 'center', gap: 2, flexWrap: 'wrap' }}>
        <Avatar>{item.nome?.slice(0, 1)}</Avatar><Box sx={{ flex: 1, minWidth: 180 }}><Typography fontWeight={700}>{item.nome}</Typography><Typography variant="body2" color="text.secondary">{item.emailInstitucional && <LockKeyhole size={13} aria-label="E-mail institucional" />} {item.email}</Typography></Box>
        <Chip size="small" label={item.situacao} color={item.situacao === 'ativo' ? 'success' : 'default'} />
        {organizacao.tagsVinculo.filter((tag) => tag.idUsuario === item.idUsuario && tag.codigo === 'lotacao' && tag.ativo).map((tag) => <Chip key={tag.idGrupo} size="small" variant="outlined" label={organizacao.grupos.find((grupo) => grupo.idGrupo === tag.idGrupo)?.nome || 'Lotação'} />)}
        <Typography variant="body2">{item.perfis?.join(', ') || 'Sem perfil'}</Typography>
        {item.situacao === 'convidado' && <Button onClick={() => executarAcao('REENVIAR_CONVITE_USUARIO', { idUsuario: item.idUsuario }, 'Convite reenviado.')}>Reenviar convite</Button>}
        {item.situacao === 'convidado' && <Button color="error" onClick={async () => {
          if (await confirmar({ titulo: 'Cancelar convite?', mensagem: `Cancelar o convite de ${item.nome}?`, textoConfirmar: 'Cancelar convite', perigo: true }))
            await executarAcao('REMOVER_USUARIO', { idUsuario: item.idUsuario }, 'Convite cancelado.');
        }}>Cancelar convite</Button>}
        <Button onClick={() => setCadastroEditado({ modo: 'usuario', idUsuario: item.idUsuario })}>{item.situacao === 'inativo' ? 'Reativar' : 'Abrir'}</Button>
      </Paper>)}</Stack>
    </>}
    {aba === 'pessoas' && podeAdministrar && <>
      <Alert severity="info">Pessoas não entram no sistema. Para permitir acesso, convide-as em Usuários.</Alert>
      <Stack direction="row" gap={1} sx={{ alignItems: 'center', flexWrap: 'wrap' }}><TextField size="small" label="Buscar pessoa" value={busca} onChange={(evento) => setBusca(evento.target.value)} />
        <FormControlLabel control={<Switch slotProps={entradaInterruptor} checked={mostrarUsuarios} onChange={(evento) => setMostrarUsuarios(evento.target.checked)} />} label="Mostrar fichas dos usuários" />
        <Button variant="contained" startIcon={<Plus size={18} />} onClick={() => setCadastroEditado({ modo: 'pessoa' })}>Nova pessoa</Button></Stack>
      <Stack gap={1}>{[...cadastro.pessoas, ...(mostrarUsuarios ? cadastro.usuarios : [])].filter((item) => `${nomeExibido(item)} ${item.email || ''}`.toLocaleLowerCase('pt-BR').includes(busca.toLocaleLowerCase('pt-BR'))).map((item) => <Paper key={item.idPessoa} variant="outlined" sx={{ p: 2, display: 'flex', gap: 2, alignItems: 'center' }}><Users size={20} /><Box sx={{ flex: 1 }}><Typography fontWeight={700}>{nomeExibido(item)}</Typography><Typography variant="body2">{item.cpfMascarado ? `${item.cpfMascarado} · ` : ''}{item.email || 'Sem e-mail'} · {item.telefone || 'Sem telefone'}</Typography></Box><Button onClick={() => setCadastroEditado({ modo: 'pessoa', idPessoa: item.idPessoa })}>Abrir</Button></Paper>)}</Stack>
    </>}
    {aba === 'tags' && podeOrganizar && <>
      <Alert severity="warning">Evite criar tags que revelem dados pessoais sensíveis.</Alert>
      <Stack direction="row" gap={1}><TextField size="small" label="Buscar tag" value={busca} onChange={(evento) => setBusca(evento.target.value)} /><Button variant="contained" startIcon={<Plus size={18} />} onClick={() => { setErro(''); setAviso(''); setTagEditada({ nova: true, codigo: '', nomeExibicao: '', descricao: '', grupo: false, usuario: true, vinculo: false, restrita: false, ativo: true }); }}>Nova tag</Button></Stack>
      {['sistema', 'empresa'].map((tipo) => <Box key={tipo}><Typography variant="h6" sx={{ mb: 1 }}>Tags {tipo === 'sistema' ? 'do sistema' : 'da empresa'}</Typography><Stack gap={1}>
        {organizacao.tags.filter((tag) => Boolean(tag.sistema) === (tipo === 'sistema') && `${tag.codigo} ${tag.nomeExibicao}`.toLocaleLowerCase('pt-BR').includes(busca.toLocaleLowerCase('pt-BR'))).map((tag) => <Paper key={tag.codigo} variant="outlined" sx={{ p: 2, display: 'flex', alignItems: 'center', gap: 2, flexWrap: 'wrap' }}>
          <Box sx={{ flex: 1 }}><Typography fontWeight={700}>{tag.sistema && <LockKeyhole size={15} aria-label="Tag do sistema" />} {tag.nomeExibicao}</Typography><Typography variant="caption" color="text.secondary">{tag.codigo} · {[tag.grupo && 'Grupo', tag.usuario && 'Usuário', tag.vinculo && 'Vínculo'].filter(Boolean).join(', ')}</Typography></Box>
          {!tag.sistema && <Chip size="small" variant="outlined" label={`${tag.uso || 0} em uso`} />}{tag.restrita && <Chip size="small" color="warning" label="Sensível" />}{!tag.ativo && <Chip size="small" label="Inativa" />}
          <Button onClick={() => { setErro(''); setAviso(''); setTagEditada({ ...tag, nova: false }); }}>Editar</Button>
        </Paper>)}</Stack></Box>)}
    </>}

    {telaEstreita && <Drawer anchor="right" open={Boolean(grupoEditado)} onClose={() => setGrupoEditado(null)} slotProps={{ paper: { sx: { width: '100vw' } } }}>{grupoEditado && painelGrupo()}</Drawer>}
    <Drawer anchor="right" open={Boolean(cadastroEditado)} onClose={() => setCadastroEditado(null)}><Box sx={{ width: { xs: '100vw', sm: 600 }, p: 3 }}><Typography variant="h5">{cadastroEditado?.modo === 'pessoa' ? 'Pessoa' : 'Colaborador'}</Typography>
      {cadastroEditado && <CadastroPessoaForm {...cadastroEditado} onSaved={() => { carregar(); setCadastroEditado(null); }} onCancel={() => setCadastroEditado(null)} />}</Box></Drawer>
    <Dialog open={Boolean(tagEditada)} onClose={() => setTagEditada(null)} fullWidth><DialogTitle>{tagEditada?.nova ? 'Nova tag' : 'Editar tag'}</DialogTitle><DialogContent sx={{ display: 'grid', gap: 2, pt: '16px !important' }}>
      {erro && <Alert severity="error" onClose={() => setErro('')}>{erro}</Alert>}
      <TextField label="Código técnico" value={tagEditada?.codigo || ''} disabled={!tagEditada?.nova} onChange={(evento) => setTagEditada({ ...tagEditada, codigo: evento.target.value })} />
      <TextField label="Nome exibido" value={tagEditada?.nomeExibicao || ''} onChange={(evento) => setTagEditada({ ...tagEditada, nomeExibicao: evento.target.value })} />
      {!tagEditada?.sistema && <><TextField label="Descrição" value={tagEditada?.descricao || ''} onChange={(evento) => setTagEditada({ ...tagEditada, descricao: evento.target.value })} />
        <Stack direction="row" sx={{ flexWrap: 'wrap' }}>{[['grupo', 'Grupo'], ['usuario', 'Usuário'], ['vinculo', 'Vínculo'], ['restrita', 'Sensível'], ['ativo', 'Ativa']].map(([chave, label]) => <FormControlLabel key={chave} control={<Switch slotProps={entradaInterruptor} checked={Boolean(tagEditada?.[chave])} onChange={(evento) => setTagEditada({ ...tagEditada, [chave]: evento.target.checked })} />} label={label} />)}</Stack></>}
    </DialogContent><DialogActions><Button onClick={() => setTagEditada(null)}>Cancelar</Button><Button variant="contained" disabled={salvando} onClick={salvarTag}>Salvar</Button></DialogActions></Dialog>
    <Drawer anchor="right" open={pendenciasAbertas} onClose={() => setPendenciasAbertas(false)}><Box sx={{ p: 3, width: { xs: '100vw', sm: 430 }, display: 'grid', gap: 2 }}><Typography variant="h5">Pendências de cadastro</Typography>
      {!pendencias.length && <Alert severity="success">Nenhuma pendência encontrada.</Alert>}
      {pendencias.map((pendencia, indice) => <Paper key={`${pendencia.tipo}-${pendencia.idGrupo || indice}`} variant="outlined" sx={{ p: 2 }}><Typography fontWeight={700}>{pendencia.titulo}</Typography><Typography variant="body2">{pendencia.etapa && `${pendencia.etapa} · `}{pendencia.descricao}</Typography>{pendencia.tipo === 'departamento' && <Button onClick={() => { setPendenciasAbertas(false); editarGrupo(organizacao.grupos.find((grupo) => grupo.idGrupo === pendencia.idGrupo)); }}>Abrir grupo <ChevronRight size={16} /></Button>}</Paper>)}
    </Box></Drawer>
  </Box>;
}
