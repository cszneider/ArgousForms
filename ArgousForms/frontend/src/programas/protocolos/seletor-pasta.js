'use client';

import { useEffect, useMemo, useState } from 'react';
import {
  Alert,
  Box,
  Breadcrumbs,
  Button,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  InputAdornment,
  Link,
  TextField,
  Typography,
} from '@mui/material';
import { Folder, Lock, Plus, Search } from 'lucide-react';
import { useI18n } from '../../components/i18n/i18n.js';
import { executar } from '../login/autenticacao.js';
import './seletor-pasta.css';

export default function SeletorPasta({ aberto, pastaAtual, permitirCriacao = false, titulo, aoFechar, aoEscolher, variante = 'simples' }) {
  const { t, system } = useI18n();
  const [idPasta, setIdPasta] = useState(pastaAtual || null);
  const [idSelecionada, setIdSelecionada] = useState(pastaAtual || null);
  const [dados, setDados] = useState(null);
  const [carregando, setCarregando] = useState(true);
  const [salvando, setSalvando] = useState(false);
  const [erro, setErro] = useState('');
  const [novaPasta, setNovaPasta] = useState(false);
  const [nome, setNome] = useState('');
  const [descricao, setDescricao] = useState('');
  const [busca, setBusca] = useState('');
  const protocolo = variante === 'protocolo';

  useEffect(() => {
    if (!aberto) return undefined;
    let cancelado = false;
    // oxlint-disable-next-line react/react-compiler
    setCarregando(true);
    executar('LISTAR_PASTA', idPasta ? { idPasta } : {})
      .then((resultado) => {
        if (!cancelado) {
          setDados(resultado);
          if (protocolo && resultado?.pasta?.podeIncluir) setIdSelecionada(resultado.pasta.idPasta);
        }
      })
      .catch((falha) => {
        if (!cancelado) {
          setDados(null);
          setErro(falha.message);
        }
      })
      .finally(() => {
        if (!cancelado) setCarregando(false);
      });
    return () => { cancelado = true; };
  }, [idPasta, aberto, protocolo]);

  function navegar(pasta) {
    setDados(null);
    setErro('');
    setCarregando(true);
    setIdPasta(pasta);
  }

  // 25/12: na variante do Protocolo, a nova pasta nasce dentro da pasta selecionada (ou da atual) e pode já ser usada.
  async function criarPasta(usar = false) {
    const pai = protocolo ? destinoNova : dados?.pasta;
    if (!pai || (!protocolo && !dados?.pasta?.gestor) || !nome.trim()) return;
    setSalvando(true);
    setErro('');
    try {
      const nomeNova = nome.trim();
      const criada = await executar('CRIAR_PASTA', {
        idPastaPai: pai.idPasta,
        nome: nomeNova,
        descricao: descricao.trim(),
      });
      setNovaPasta(false);
      setNome('');
      setDescricao('');
      if (usar) {
        aoEscolher({ idPasta: criada.idPasta, nome: nomeNova, caminho: `${pai.caminho || caminho} / ${nomeNova}` });
        return;
      }
      navegar(criada.idPasta);
    } catch (falha) {
      setErro(falha.message);
    } finally {
      setSalvando(false);
    }
  }

  const podeEscolherAtual = dados?.pasta?.podeLer && dados?.pasta?.podeIncluir;
  const caminho = dados?.caminho?.map((item) => item.nome).join(' / ') || '';

  const pastaSelecionadaMeta = useMemo(() => {
    if (!dados || !idSelecionada) return null;
    if (dados.pasta?.idPasta === idSelecionada) return { ...dados.pasta, caminho };
    const filha = dados.pastas?.find((item) => item.idPasta === idSelecionada);
    if (!filha) return null;
    return { ...filha, caminho: `${caminho} / ${filha.nome}` };
  }, [dados, idSelecionada, caminho]);

  const podeConfirmar = Boolean(pastaSelecionadaMeta?.podeIncluir);
  const destinoNova = pastaSelecionadaMeta || (dados?.pasta ? { ...dados.pasta, caminho } : null);

  const pastasFiltradas = useMemo(() => {
    const lista = dados?.pastas || [];
    const termo = busca.trim().toLowerCase();
    if (!termo) return lista;
    return lista.filter((item) => item.nome.toLowerCase().includes(termo));
  }, [dados?.pastas, busca]);

  function confirmarEscolha() {
    if (!pastaSelecionadaMeta) return;
    aoEscolher({ idPasta: pastaSelecionadaMeta.idPasta, nome: pastaSelecionadaMeta.nome, caminho: pastaSelecionadaMeta.caminho || caminho });
  }

  function selecionarPasta(pasta) {
    if (!pasta.podeIncluir && !pasta.podeLer) return;
    if (pasta.podeIncluir) setIdSelecionada(pasta.idPasta);
  }

  const conteudoSimples = <>
    <Typography variant="body2">{t('Escolha uma pasta onde você possa ler e incluir arquivos.')}</Typography>
    {carregando && <Box sx={{ display: 'flex', justifyContent: 'center', py: 3 }}><CircularProgress size={28} /></Box>}
    {erro && <Alert severity="error" action={idPasta
      ? <Button color="inherit" onClick={() => navegar(null)}>{t('Abrir raiz')}</Button>
      : null}>{system(erro)}</Alert>}
    {dados && <>
      <Breadcrumbs aria-label={t('Caminho da pasta')}>
        {dados.caminho.map((item, indice) => indice === dados.caminho.length - 1
          ? <Typography key={item.idPasta} color="text.primary">{item.nome}</Typography>
          : <Link key={item.idPasta} component="button" type="button" underline="hover"
              onClick={() => navegar(item.idPasta)}>{item.nome}</Link>)}
      </Breadcrumbs>
      <Box sx={{ display: 'grid', gap: 0.5, minHeight: 80 }}>
        {dados.pastas.map((pasta) => <Button key={pasta.idPasta} variant="text" startIcon={<Folder size={18} />}
          onClick={() => navegar(pasta.idPasta)} sx={{ justifyContent: 'flex-start', textTransform: 'none' }}>
          {pasta.nome}
        </Button>)}
        {!dados.pastas.length && <Typography variant="body2" color="text.secondary">{t('Nenhuma subpasta nesta pasta.')}</Typography>}
      </Box>
      {!podeEscolherAtual && <Alert severity="info">{t('Esta pasta não permite leitura e inclusão para sua conta.')}</Alert>}
      {permitirCriacao && dados.pasta.gestor && !novaPasta && <Button variant="outlined" startIcon={<Plus size={16} />}
        onClick={() => setNovaPasta(true)} sx={{ justifySelf: 'start' }}>{t('Nova pasta')}</Button>}
      {novaPasta && <Box sx={{ display: 'grid', gap: 1.5 }}>
        <TextField label={t('Nome da pasta')} value={nome} inputProps={{ maxLength: 255 }}
          onChange={(evento) => setNome(evento.target.value)} />
        <TextField label={t('Descrição')} value={descricao} multiline minRows={2}
          onChange={(evento) => setDescricao(evento.target.value)} />
        <Box sx={{ display: 'flex', gap: 1 }}>
          <Button onClick={() => setNovaPasta(false)} disabled={salvando}>{t('Cancelar')}</Button>
          <Button variant="contained" onClick={() => criarPasta(false)} disabled={salvando || !nome.trim()}>{t('Criar pasta')}</Button>
        </Box>
      </Box>}
    </>}
  </>;

  const conteudoProtocolo = <>
    {carregando && <Box className="seletor-pasta-carregando"><CircularProgress size={28} /></Box>}
    {erro && <Alert severity="error" action={idPasta
      ? <Button color="inherit" onClick={() => navegar(null)}>{t('Abrir raiz')}</Button>
      : null}>{system(erro)}</Alert>}
    {dados && <>
      <Breadcrumbs aria-label={t('Caminho da pasta')} className="seletor-pasta-caminho">
        {dados.caminho.map((item, indice) => indice === dados.caminho.length - 1
          ? <Typography key={item.idPasta} color="text.primary">{item.nome}</Typography>
          : <Link key={item.idPasta} component="button" type="button" underline="hover"
              onClick={() => navegar(item.idPasta)}>{item.nome}</Link>)}
      </Breadcrumbs>
      <TextField size="small" fullWidth placeholder={t('Buscar pasta neste nível')} value={busca}
        onChange={(evento) => setBusca(evento.target.value)}
        InputProps={{ startAdornment: <InputAdornment position="start"><Search size={16} /></InputAdornment> }} />
      <div className="seletor-pasta-grade">
        <aside className="seletor-pasta-arvore" aria-label={t('Árvore de pastas')}>
          {dados.caminho.map((item, indice) => <button key={item.idPasta} type="button"
            className={`seletor-pasta-no${item.idPasta === dados.pasta.idPasta ? ' atual' : ''}`}
            style={{ paddingLeft: `${8 + indice * 14}px` }}
            onClick={() => navegar(item.idPasta)}>
            <Folder size={16} />{item.nome}
          </button>)}
          {pastasFiltradas.map((pasta) => <button key={pasta.idPasta} type="button"
            className={`seletor-pasta-no${idSelecionada === pasta.idPasta ? ' selecionado' : ''}${!pasta.podeIncluir ? ' bloqueado' : ''}`}
            style={{ paddingLeft: `${8 + dados.caminho.length * 14}px` }}
            onClick={() => selecionarPasta(pasta)}
            onDoubleClick={() => navegar(pasta.idPasta)}>
            {!pasta.podeIncluir ? <Lock size={15} /> : <Folder size={16} />}{pasta.nome}
          </button>)}
        </aside>
        <table className="seletor-pasta-tabela" aria-label={t('Pastas')}>
          <thead><tr><th>{t('Nome')}</th><th>{t('Acesso')}</th></tr></thead>
          <tbody>
            <tr className={idSelecionada === dados.pasta.idPasta ? 'selecionado' : ''}
              onClick={() => selecionarPasta(dados.pasta)}>
              <td>{dados.pasta.nome}</td>
              <td>{dados.pasta.podeIncluir ? t('Pode gravar') : t('Só leitura')}</td>
            </tr>
            {pastasFiltradas.map((pasta) => <tr key={pasta.idPasta}
              className={`${idSelecionada === pasta.idPasta ? 'selecionado' : ''}${!pasta.podeIncluir ? ' bloqueado' : ''}`}
              onClick={() => selecionarPasta(pasta)} onDoubleClick={() => navegar(pasta.idPasta)}>
              <td>{!pasta.podeIncluir && <Lock size={14} style={{ verticalAlign: 'middle', marginRight: 6 }} />}{pasta.nome}</td>
              <td>{!pasta.podeIncluir ? t('Sem permissão de gravação') : pasta.podeLer ? t('Pode gravar') : t('Só leitura')}</td>
            </tr>)}
          </tbody>
        </table>
      </div>
      {permitirCriacao && (dados.pasta.gestor || destinoNova?.gestor) && !novaPasta && <Button variant="outlined" size="small" startIcon={<Plus size={16} />}
        onClick={() => setNovaPasta(true)}>{t('Nova pasta dentro de')} “{destinoNova?.nome}”</Button>}
      {novaPasta && <Box className="seletor-pasta-nova" sx={{ display: 'grid', gap: 1.5, mt: 1 }}>
        <Typography variant="body2"><strong>{t('Nova pasta dentro de')} “{destinoNova?.nome}”</strong></Typography>
        <TextField label={t('Nome da pasta')} value={nome} inputProps={{ maxLength: 255 }} autoFocus
          onChange={(evento) => setNome(evento.target.value)} />
        <TextField label={t('Descrição')} value={descricao} multiline minRows={2}
          onChange={(evento) => setDescricao(evento.target.value)} />
        <Box sx={{ display: 'flex', gap: 1 }}>
          <Button onClick={() => setNovaPasta(false)} disabled={salvando}>{t('Cancelar')}</Button>
          <Button variant="outlined" onClick={() => criarPasta(false)} disabled={salvando || !nome.trim()}>{t('Só criar')}</Button>
        </Box>
      </Box>}
    </>}
  </>;

  return (
    <Dialog open={aberto} onClose={aoFechar} fullWidth maxWidth={protocolo ? 'md' : 'sm'} className={protocolo ? 'seletor-pasta-dialogo-protocolo' : ''}>
      <DialogTitle>{titulo || t('Escolher pasta do Protocolo')}</DialogTitle>
      <DialogContent sx={{ display: 'grid', gap: 2, pt: '12px !important' }}>
        {protocolo ? conteudoProtocolo : conteudoSimples}
      </DialogContent>
      <DialogActions>
        {protocolo ? <>
          <Button onClick={aoFechar} disabled={salvando}>{t('Cancelar')}</Button>
          {novaPasta
            ? <Button variant="contained" disabled={salvando || !nome.trim()} onClick={() => criarPasta(true)}>{t('Criar e usar esta pasta')}</Button>
            : <Button variant="contained" disabled={!podeConfirmar || salvando} onClick={confirmarEscolha}>{t('Usar esta pasta')}</Button>}
        </> : <>
          <Button onClick={aoFechar} disabled={salvando}>{t('Fechar')}</Button>
          <Button variant="contained" disabled={!podeEscolherAtual || salvando}
            onClick={() => aoEscolher({ idPasta: dados.pasta.idPasta, nome: dados.pasta.nome, caminho })}>
            {t('Escolher esta pasta')}
          </Button>
        </>}
      </DialogActions>
    </Dialog>
  );
}