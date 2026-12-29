'use client';

import { useEffect, useState } from 'react';
import { Alert, CircularProgress, Drawer, IconButton, MenuItem, TextField } from '@mui/material';
import { ExternalLink, X } from 'lucide-react';
import { useI18n } from '../../components/i18n/i18n.js';
import './previa-documento.css';

// T39: prévia do documento do processo (tela 32b). O back devolve o PDF com os valores atuais, em branco o que falta e marca d'água.
export default function PreviaDocumento({ aberto, idProcesso, numero, modelos = [], aoFechar }) {
  const { t } = useI18n();
  const [idModelo, setIdModelo] = useState('');
  const [url, setUrl] = useState('');
  const [erro, setErro] = useState('');
  const [carregando, setCarregando] = useState(false);
  const escolhido = modelos.find((modelo) => modelo.idModelo === idModelo) || modelos[0] || null;

  useEffect(() => {
    if (!aberto || !idProcesso || !escolhido) return undefined;
    let cancelado = false;
    let endereco = '';
    setCarregando(true);
    setErro('');
    setUrl('');
    fetch('/ArgousForms/processo-documento-previa', {
      method: 'POST', credentials: 'same-origin', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ idProcesso, idModelo: escolhido.idModelo }),
    }).then(async (resposta) => {
      if (!resposta.ok) {
        let mensagem = `${t('Não foi possível gerar a prévia')} (HTTP ${resposta.status}).`;
        try { const corpo = await resposta.json(); mensagem = corpo?.mensagem || corpo?.message || corpo?.erro?.mensagem || mensagem; } catch { /* corpo não é JSON */ }
        throw new Error(mensagem);
      }
      const arquivo = await resposta.blob();
      if (cancelado) return;
      endereco = URL.createObjectURL(arquivo);
      setUrl(endereco);
    }).catch((falha) => { if (!cancelado) setErro(falha.message); })
      .finally(() => { if (!cancelado) setCarregando(false); });
    return () => { cancelado = true; if (endereco) URL.revokeObjectURL(endereco); };
  }, [aberto, idProcesso, escolhido?.idModelo, t]);

  return <Drawer anchor="right" open={Boolean(aberto)} onClose={aoFechar} PaperProps={{ className: 'previa-doc' }} sx={{ zIndex: (tema) => tema.zIndex.modal + 1 }}>
    <header className="previa-doc-topo">
      <div>
        <span className="previa-doc-kicker">{t('Prévia')}{numero ? ` · ${numero}` : ''}</span>
        {modelos.length > 1
          ? <TextField select size="small" value={escolhido?.idModelo || ''} onChange={(evento) => setIdModelo(evento.target.value)} aria-label={t('Documento')}>
            {modelos.map((modelo) => <MenuItem key={modelo.idModelo} value={modelo.idModelo}>{modelo.titulo}</MenuItem>)}
          </TextField>
          : <h2>{escolhido?.titulo || t('Documento')}</h2>}
      </div>
      <div className="previa-doc-acoes">
        {url && <IconButton component="a" href={url} target="_blank" rel="noopener noreferrer" aria-label={t('Abrir em nova aba')} title={t('Abrir em nova aba')}><ExternalLink size={18} /></IconButton>}
        <IconButton onClick={aoFechar} aria-label={t('Fechar')}><X size={18} /></IconButton>
      </div>
    </header>
    <div className="previa-doc-aviso">
      <strong>{t('Documento em preenchimento.')}</strong> {t('Mostra o que já foi preenchido até agora; o que falta aparece em branco. Não é o documento oficial.')}
    </div>
    <div className="previa-doc-corpo">
      {!modelos.length && <p className="previa-doc-vazio">{t('Este processo não tem documento configurado.')}</p>}
      {carregando && <div className="previa-doc-vazio"><CircularProgress size={26} /><span>{t('Gerando a prévia…')}</span></div>}
      {erro && <Alert severity="error">{erro}</Alert>}
      {url && <iframe title={t('Prévia do documento')} src={url} />}
    </div>
  </Drawer>;
}
