'use client';

// T50 (tela 50b): processo suspenso na central do processo; o gestor retoma, retorna a uma etapa percorrida ou cancela.
import { useState } from 'react';
import { Alert, Button, MenuItem, TextField } from '@mui/material';
import { executar } from '../login/autenticacao.js';
import './suspensao-processo.css';

function dataHora(iso, locale) {
  if (!iso) return '';
  const data = new Date(iso);
  return Number.isNaN(data.getTime()) ? '' : data.toLocaleString(locale || 'pt-BR', { dateStyle: 'short', timeStyle: 'short' });
}

export default function SuspensaoProcesso({ detalhe, locale, t, aoDecidido }) {
  const percorridas = detalhe.etapasPercorridas || [];
  const [desfecho, setDesfecho] = useState('R');
  const [idEtapaRetorno, setIdEtapaRetorno] = useState(percorridas[0]?.idProtocoloEtapa || '');
  const [motivo, setMotivo] = useState('');
  const [erro, setErro] = useState('');
  const [gravando, setGravando] = useState(false);
  const suspensao = detalhe.suspensao;
  if (detalhe.situacao !== 'S' || !suspensao) return null;

  const opcoes = [
    ['R', t('Retomar'), t('Continua onde estava; cada etapa volta a quem estava com ela.')],
    ['V', t('Retornar a uma etapa'), t('Só etapas que o processo já percorreu. Assinaturas a partir dela serão pedidas de novo.')],
    ['C', t('Cancelar o processo'), t('Encerra com resultado Cancelado.')],
  ];

  async function confirmar() {
    if (!motivo.trim()) { setErro(t('Informe o motivo.')); return; }
    if (desfecho === 'V' && !idEtapaRetorno) { setErro(t('Escolha a etapa de retorno.')); return; }
    setGravando(true);
    setErro('');
    try {
      await executar('DECIDIR_SUSPENSAO_PROCESSO', { idProcesso: detalhe.id, desfecho, motivo: motivo.trim(),
        ...(desfecho === 'V' ? { idEtapaRetorno } : {}) });
      setMotivo('');
      aoDecidido?.();
    } catch (falha) { setErro(falha.message); }
    finally { setGravando(false); }
  }

  return <section className="suspensao-processo" role="alert">
    <div className="suspensao-processo-aviso">
      <strong>{t('Processo suspenso')}</strong>
      <span><b>{suspensao.por}</b>{suspensao.etapa ? `, ${t('na etapa')} ${suspensao.etapa}` : ''}{suspensao.data ? `, ${dataHora(suspensao.data, locale)}` : ''}: {suspensao.motivo}</span>
      <small>{t('Prazos parados desde a suspensão.')}</small>
    </div>
    {detalhe.podeDecidirSuspensao ? <div className="suspensao-processo-decisao">
      <fieldset>
        <legend>{t('O que fazer')}</legend>
        {opcoes.filter(([codigo]) => codigo !== 'V' || percorridas.length).map(([codigo, titulo, descricao]) =>
          <label key={codigo} className={`suspensao-processo-opcao${desfecho === codigo ? ' ativa' : ''}`}>
            <input type="radio" name="desfecho-suspensao" checked={desfecho === codigo} disabled={gravando} onChange={() => { setDesfecho(codigo); setErro(''); }} />
            <span><strong className={codigo === 'C' ? 'perigo' : ''}>{titulo}</strong>
              {codigo === 'V' && desfecho === 'V' && <TextField select size="small" label={t('Etapa de retorno')} value={idEtapaRetorno} disabled={gravando}
                onChange={(evento) => setIdEtapaRetorno(evento.target.value)}>
                {percorridas.map((etapa) => <MenuItem key={etapa.idProtocoloEtapa} value={etapa.idProtocoloEtapa}>{etapa.titulo}</MenuItem>)}
              </TextField>}
              <small>{descricao}</small></span>
          </label>)}
      </fieldset>
      <TextField label={t('Motivo')} value={motivo} onChange={(evento) => { setMotivo(evento.target.value); setErro(''); }} multiline minRows={3} fullWidth disabled={gravando} />
      {erro && <Alert severity="error">{erro}</Alert>}
      <div className="suspensao-processo-rodape">
        <small>{t('Os afetados recebem aviso no sistema.')}</small>
        <Button variant="contained" color={desfecho === 'C' ? 'error' : 'primary'} disabled={gravando} onClick={confirmar}>{t('Confirmar')}</Button>
      </div>
    </div> : <p className="suspensao-processo-espera">{t('Aguardando a decisão do gestor do processo.')}</p>}
  </section>;
}
