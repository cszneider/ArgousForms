'use client';

// T50 (tela 50b): liberar para a fila, devolver à etapa anterior e suspender o processo, no formulário da etapa.
import { useState } from 'react';
import { Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, ListItemText, Menu, MenuItem, TextField } from '@mui/material';
import { executar } from '../login/autenticacao.js';
import './acoes-etapa.css';

function dataHora(iso) {
  if (!iso) return '';
  const data = new Date(iso);
  return Number.isNaN(data.getTime()) ? '' : data.toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' });
}

export function AvisosEtapa({ etapa, t }) {
  if (!etapa) return null;
  return <>
    {etapa.situacaoProcesso === 'S' && <Alert severity="warning">{t('Processo suspenso. Nada pode ser feito nas etapas até o gestor do processo decidir.')}</Alert>}
    {etapa.devolucao && <Alert severity="warning" className="acoes-etapa-devolucao">
      <strong>{t('Devolvida por')} {etapa.devolucao.por}</strong>{etapa.devolucao.data ? ` · ${dataHora(etapa.devolucao.data)}` : ''}
      <span>{etapa.devolucao.motivo}</span>
      {etapa.executadaAntesPor && <small>{t('Executada antes por')} {etapa.executadaAntesPor}</small>}
    </Alert>}
    {!etapa.devolucao && etapa.executadaAntesPor && <Alert severity="info">{t('Executada antes por')} {etapa.executadaAntesPor}</Alert>}
  </>;
}

export function MenuAcoesEtapa({ etapa, desabilitado, t, aoEscolher }) {
  const [ancora, setAncora] = useState(null);
  if (!etapa) return null;
  const itens = [
    etapa.podeLiberar && ['liberar', t('Liberar para a fila'), t('Outra pessoa do grupo assume. O que você preencheu fica salvo.')],
    etapa.podeDevolver && (etapa.primeiraEtapa
      ? ['devolver', t('Cancelar o processo'), t('Esta é a primeira etapa: devolver encerra o processo.')]
      : ['devolver', t('Devolver à etapa anterior'), etapa.etapaAnterior?.titulo ? `${t('Volta para')} “${etapa.etapaAnterior.titulo}”, ${t('para corrigir.')}` : t('Volta para a etapa anterior, para corrigir.')]),
    etapa.podeSuspender && ['suspender', t('Suspender e enviar ao gestor'), t('Para o processo inteiro e chama o gestor.')],
  ].filter(Boolean);
  if (!itens.length) return null;
  return <>
    <Button variant="outlined" disabled={desabilitado} aria-haspopup="menu" onClick={(evento) => setAncora(evento.currentTarget)}>{t('Mais ações')} ▾</Button>
    <Menu anchorEl={ancora} open={Boolean(ancora)} onClose={() => setAncora(null)} className="acoes-etapa-menu">
      {itens.map(([acao, titulo, descricao]) => <MenuItem key={acao} onClick={() => { setAncora(null); aoEscolher(acao); }}>
        <ListItemText primary={titulo} secondary={descricao} />
      </MenuItem>)}
    </Menu>
  </>;
}

export function DialogoAcaoEtapa({ acao, etapa, idEtapa, alterado, t, aoFechar, aoConcluir }) {
  const [motivo, setMotivo] = useState('');
  const [erro, setErro] = useState('');
  const [gravando, setGravando] = useState(false);
  if (!acao || !etapa) return null;
  const cancela = acao === 'devolver' && etapa.primeiraEtapa;
  const anterior = etapa.etapaAnterior?.titulo;
  const textos = {
    liberar: { titulo: t('Liberar para a fila'), botao: t('Liberar'), cor: 'primary',
      texto: t('A etapa volta para “Para assumir”, para todo o grupo que pode executá-la. O que você preencheu fica salvo.') },
    devolver: cancela
      ? { titulo: t('Cancelar o processo'), botao: t('Cancelar o processo'), cor: 'error',
        texto: t('Esta é a primeira etapa. Devolver encerra o processo com resultado Cancelado.') }
      : { titulo: t('Devolver à etapa anterior'), botao: t('Devolver'), cor: 'primary',
        texto: anterior ? `${t('O processo volta para')} “${anterior}”, ${t('para todo o grupo que pode executá-la. O que já foi preenchido fica salvo.')}`
          : t('O processo volta para a etapa anterior, para todo o grupo que pode executá-la. O que já foi preenchido fica salvo.') },
    suspender: { titulo: t('Suspender e enviar ao gestor'), botao: t('Suspender'), cor: 'warning',
      texto: t('O processo inteiro para e os prazos ficam parados. O gestor do processo decide: retomar, retornar a uma etapa ou cancelar.') },
  }[acao];
  const pedeMotivo = acao !== 'liberar';

  async function confirmar() {
    if (pedeMotivo && !motivo.trim()) { setErro(t('Informe o motivo.')); return; }
    setGravando(true);
    setErro('');
    try {
      const operacao = { liberar: 'LIBERAR_ETAPA_PROCESSO', devolver: 'DEVOLVER_ETAPA_PROCESSO', suspender: 'SUSPENDER_PROCESSO' }[acao];
      await executar(operacao, pedeMotivo ? { idEtapa, motivo: motivo.trim() } : { idEtapa });
      aoConcluir();
    } catch (falha) { setErro(falha.message); }
    finally { setGravando(false); }
  }

  return <Dialog open onClose={gravando ? undefined : aoFechar} fullWidth maxWidth="xs">
    <DialogTitle>{textos.titulo}</DialogTitle>
    <DialogContent className="acoes-etapa-dialogo">
      <p>{textos.texto}</p>
      {pedeMotivo && <TextField label={t('Motivo')} value={motivo} onChange={(evento) => { setMotivo(evento.target.value); setErro(''); }}
        multiline minRows={3} fullWidth autoFocus helperText={t('Vai para o fórum e para o aviso de quem recebe.')} />}
      {acao === 'devolver' && !cancela && <Alert severity="warning">{anterior
        ? `${t('As assinaturas dadas a partir de')} “${anterior}” ${t('serão canceladas e pedidas de novo.')}`
        : t('As assinaturas dadas a partir da etapa anterior serão canceladas e pedidas de novo.')}</Alert>}
      {alterado && <Alert severity="info">{t('O formulário tem alterações não salvas; elas não serão gravadas.')}</Alert>}
      {erro && <Alert severity="error">{erro}</Alert>}
    </DialogContent>
    <DialogActions>
      <Button onClick={aoFechar} disabled={gravando}>{t('Voltar')}</Button>
      <Button variant="contained" color={textos.cor} disabled={gravando} onClick={confirmar}>{textos.botao}</Button>
    </DialogActions>
  </Dialog>;
}
