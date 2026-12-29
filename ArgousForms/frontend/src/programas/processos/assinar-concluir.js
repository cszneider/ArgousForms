'use client';

import { useEffect, useState } from 'react';
import { Alert, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, TextField } from '@mui/material';
import { executar } from '../login/autenticacao.js';
import { carregarFontes, familiaFonte, TracoAssinatura } from '../plataforma/assinatura-perfil.js';
import './assinar-concluir.css';

// T45 (tela 49c): confirmação de "Assinar e concluir" com o aviso legal, "Li e aceito" e senha quando exigida.
// aoConfirmar({ aceiteAviso, senha }) deve lançar o erro do back; SENHA_ASSINATURA_INVALIDA faz o campo de senha aparecer.
export default function AssinarConcluir({ aberto, etapa, numeroProcesso, t, aoFechar, aoConfirmar }) {
  const [perfil, setPerfil] = useState(null);
  const [aceito, setAceito] = useState(false);
  const [senha, setSenha] = useState('');
  const [pedirSenha, setPedirSenha] = useState(false);
  const [erro, setErro] = useState('');
  const [enviando, setEnviando] = useState(false);
  const assinaturas = etapa?.assinaturas || [];
  const exigeSenhaSempre = assinaturas.some((item) => item.confirmacao === 'S');
  const comCarimbo = assinaturas.some((item) => item.nivel === 'T');

  useEffect(() => {
    if (!aberto) return undefined;
    let ativo = true;
    setAceito(false); setSenha(''); setErro(''); setPedirSenha(exigeSenhaSempre);
    executar('CONSULTAR_MINHA_ASSINATURA', {}).then((dados) => { carregarFontes(dados.fontes); if (ativo) setPerfil(dados); })
      .catch((falha) => { if (ativo) setErro(falha.message); });
    return () => { ativo = false; };
  }, [aberto, exigeSenhaSempre]);

  async function confirmar() {
    setEnviando(true); setErro('');
    try { await aoConfirmar({ aceiteAviso: true, ...(pedirSenha ? { senha } : {}) }); }
    catch (falha) {
      if (falha.codigo === 'SENHA_ASSINATURA_INVALIDA') { setPedirSenha(true); setSenha(''); }
      setErro(falha.message);
    } finally { setEnviando(false); }
  }

  const semPerfil = perfil && !perfil.cadastrada;
  const paragrafos = String(etapa?.avisoAssinatura || '').split(/\n\s*\n/).map((texto) => texto.trim()).filter(Boolean);
  const hoje = new Date().toLocaleDateString('pt-BR');

  return <Dialog open={Boolean(aberto)} onClose={() => !enviando && aoFechar()} fullWidth maxWidth="sm">
    <DialogTitle className="assinar-titulo">
      <span>{numeroProcesso ? `${numeroProcesso} · ` : ''}{t('etapa')} {etapa?.titulo}</span>
      {t('Assinar e concluir')}
    </DialogTitle>
    <DialogContent className="assinar-corpo">
      <p className="assinar-texto">{t('Você assina')} <strong>{assinaturas.map((item) => item.rotulo).join(', ')}</strong> {t('com os valores salvos agora. Depois de concluir, a etapa segue no fluxo.')}</p>
      {erro && <Alert severity="error">{erro}</Alert>}
      {semPerfil && <Alert severity="warning">{t('Cadastre sua assinatura em Meu perfil › Minha assinatura antes de assinar.')}</Alert>}
      {perfil?.cadastrada && <div className="assinar-previa">
        <div>
          <TracoAssinatura className="assinar-traco" texto={perfil.extenso} familia={familiaFonte(perfil.fonte)} tamanho={30} />
          <small>{perfil.extenso} · {hoje}</small>
        </div>
        <ul>
          <li><b>{t('Nível')}:</b> {comCarimbo ? t('com carimbo de tempo') : t('simples')}</li>
          <li><b>{t('Data e hora')}:</b> {t('registradas ao assinar')}</li>
        </ul>
      </div>}
      <section className="assinar-aviso" aria-label={t('Aviso')}>
        <strong>{t('Antes de assinar')}</strong>
        {paragrafos.map((texto, indice) => <p key={indice}>{texto}</p>)}
        <FormControlLabel control={<Checkbox checked={aceito} onChange={(evento) => setAceito(evento.target.checked)} />} label={t('Li e aceito')} />
      </section>
      {pedirSenha && <TextField type="password" label={t('Sua senha do ArgousForms')} value={senha} autoComplete="current-password"
        onChange={(evento) => setSenha(evento.target.value)}
        helperText={exigeSenhaSempre ? t('Pedida em toda assinatura desta etapa.') : t('Pedida na primeira assinatura do dia.')} />}
    </DialogContent>
    <DialogActions>
      <Button disabled={enviando} onClick={aoFechar}>{t('Voltar')}</Button>
      <Button variant="contained" color="success" disabled={enviando || !aceito || semPerfil || !perfil || (pedirSenha && !senha)} onClick={confirmar}>{t('Assinar e concluir')}</Button>
    </DialogActions>
  </Dialog>;
}
