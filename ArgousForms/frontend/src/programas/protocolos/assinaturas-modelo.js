'use client';

import { useState } from 'react';
import { Alert, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Radio, RadioGroup, TextField } from '@mui/material';
import { ArrowDown, ArrowUp, Plus, Trash2 } from 'lucide-react';
import { useI18n } from '../../components/i18n/i18n.js';
import { executar } from '../login/autenticacao.js';
import './assinaturas-modelo.css';

// T45 (tela 49b): assinaturas previstas no modelo, etapa que assina e espaço de assinatura no PDF.
export const NIVEIS_ASSINATURA = [['S', 'Simples'], ['T', 'Com carimbo de tempo']];
export const CONFIRMACOES_ASSINATURA = [['L', 'Vale o login'], ['S', 'Senha sempre'], ['D', 'Senha 1 vez por dia']];
const rotuloDe = (lista, valor) => lista.find(([codigo]) => codigo === valor)?.[1] || valor;

export function resumoAssinatura(assinatura, t) {
  return `${t(rotuloDe(NIVEIS_ASSINATURA, assinatura.nivel))} · ${t(rotuloDe(CONFIRMACOES_ASSINATURA, assinatura.confirmacao))}`;
}

function FormAssinatura({ inicial, etapas, salvando, aoSalvar, aoCancelar }) {
  const { t } = useI18n();
  const [rotulo, setRotulo] = useState(inicial?.rotulo || '');
  const [nivel, setNivel] = useState(inicial?.nivel || 'S');
  const [confirmacao, setConfirmacao] = useState(inicial?.confirmacao || 'L');
  const [idEtapa, setIdEtapa] = useState(inicial?.idEtapa || '');
  return <div className="assin-form">
    <TextField size="small" label={t('Rótulo')} value={rotulo} autoFocus inputProps={{ maxLength: 120 }}
      helperText={t('Como aparece no documento, ex.: Gerente, Direção.')} onChange={(evento) => setRotulo(evento.target.value)} />
    <div className="assin-form-linha">
      <TextField select size="small" label={t('Nível')} value={nivel} onChange={(evento) => setNivel(evento.target.value)}>
        {NIVEIS_ASSINATURA.map(([codigo, nome]) => <MenuItem key={codigo} value={codigo}>{t(nome)}</MenuItem>)}
      </TextField>
      <TextField select size="small" label={t('Confirmação')} value={confirmacao} onChange={(evento) => setConfirmacao(evento.target.value)}>
        {CONFIRMACOES_ASSINATURA.map(([codigo, nome]) => <MenuItem key={codigo} value={codigo}>{t(nome)}</MenuItem>)}
      </TextField>
    </div>
    <TextField select size="small" label={t('Etapa que assina')} value={idEtapa} onChange={(evento) => setIdEtapa(evento.target.value)}
      helperText={t('Assina quem concluir esta etapa.')}>
      <MenuItem value="">{t('Nenhuma ainda')}</MenuItem>
      {etapas.map((etapa) => <MenuItem key={etapa.id} value={etapa.id}>{etapa.titulo || etapa.nome}</MenuItem>)}
    </TextField>
    <div className="assin-form-acoes">
      <Button size="small" disabled={salvando} onClick={aoCancelar}>{t('Cancelar')}</Button>
      <Button size="small" variant="contained" disabled={salvando || !rotulo.trim()}
        onClick={() => aoSalvar({ rotulo: rotulo.trim(), nivel, confirmacao, idEtapa: idEtapa || null })}>{t('Salvar')}</Button>
    </div>
  </div>;
}

export function DialogoAssinaturas({ idProtocolo, idModelo, etapas = [], editavel, assinaturas, aoRecarregar, aoFechar }) {
  const { t } = useI18n();
  const [editando, setEditando] = useState(null);
  const [salvando, setSalvando] = useState(false);
  const [erro, setErro] = useState('');
  const ordenadas = [...assinaturas].sort((a, b) => a.ordem - b.ordem);
  const nomeEtapa = (id) => { const etapa = etapas.find((item) => item.id === id); return etapa ? etapa.titulo || etapa.nome : null; };

  async function executarEtapas(passos) {
    setSalvando(true); setErro('');
    try { for (const passo of passos) await passo(); await aoRecarregar(); setEditando(null); }
    catch (falha) { setErro(falha.message); }
    finally { setSalvando(false); }
  }
  function salvar(base, dados) {
    return executarEtapas([async () => {
      const ordem = base?.ordem || (ordenadas.length ? Math.max(...ordenadas.map((item) => item.ordem)) + 1 : 1);
      const resposta = await executar('SALVAR_ASSINATURA_MODELO', { idProtocolo, idModelo, rotulo: dados.rotulo, ordem, nivel: dados.nivel,
        confirmacao: dados.confirmacao, ...(base?.idAssinatura ? { idAssinatura: base.idAssinatura } : {}) });
      const idAssinatura = base?.idAssinatura || resposta.idAssinatura;
      if ((base?.idEtapa || null) !== dados.idEtapa) await executar('VINCULAR_ASSINATURA_ETAPA', { idProtocolo, idModelo, idAssinatura, idEtapa: dados.idEtapa });
    }]);
  }
  function mover(assinatura, direcao) {
    const indice = ordenadas.indexOf(assinatura);
    const outra = ordenadas[indice + direcao];
    if (!outra) return;
    const gravar = (item, ordem) => () => executar('SALVAR_ASSINATURA_MODELO', { idProtocolo, idModelo, idAssinatura: item.idAssinatura,
      rotulo: item.rotulo, ordem, nivel: item.nivel, confirmacao: item.confirmacao });
    const livre = Math.max(...ordenadas.map((item) => item.ordem)) + 1;
    executarEtapas([gravar(assinatura, livre), gravar(outra, assinatura.ordem), gravar(assinatura, outra.ordem)]);
  }
  function remover(assinatura) {
    executarEtapas([() => executar('REMOVER_ASSINATURA_MODELO', { idProtocolo, idModelo, idAssinatura: assinatura.idAssinatura })]);
  }

  return <Dialog open onClose={() => !salvando && aoFechar()} fullWidth maxWidth="sm">
    <DialogTitle>{t('Assinaturas previstas')}</DialogTitle>
    <DialogContent className="assin-dialogo">
      <p className="assin-texto">{t('Quem precisa assinar este documento. A ordem é a da página de registro.')}</p>
      {erro && <Alert severity="error">{erro}</Alert>}
      <ol className="assin-lista">
        {ordenadas.map((assinatura, indice) => <li key={assinatura.idAssinatura} className={editando === assinatura.idAssinatura ? 'ativa' : ''}>
          {editando === assinatura.idAssinatura
            ? <FormAssinatura inicial={assinatura} etapas={etapas} salvando={salvando} aoCancelar={() => setEditando(null)} aoSalvar={(dados) => salvar(assinatura, dados)} />
            : <div className="assin-item">
              <span className="assin-numero">{indice + 1}</span>
              <button type="button" className="assin-corpo" disabled={!editavel} onClick={() => setEditando(assinatura.idAssinatura)}>
                <strong>{assinatura.rotulo}</strong>
                <small>{resumoAssinatura(assinatura, t)}</small>
                {nomeEtapa(assinatura.idEtapa)
                  ? <small>{t('Assina na etapa')} <b>{nomeEtapa(assinatura.idEtapa)}</b></small>
                  : <small className="assin-alerta">⚠ {t('Nenhuma etapa assina · a publicação recusa')}</small>}
              </button>
              {editavel && <span className="assin-acoes">
                <button type="button" aria-label={t('Subir')} disabled={salvando || indice === 0} onClick={() => mover(assinatura, -1)}><ArrowUp size={15} /></button>
                <button type="button" aria-label={t('Descer')} disabled={salvando || indice === ordenadas.length - 1} onClick={() => mover(assinatura, 1)}><ArrowDown size={15} /></button>
                <button type="button" aria-label={t('Remover')} disabled={salvando} onClick={() => remover(assinatura)}><Trash2 size={15} /></button>
              </span>}
            </div>}
        </li>)}
        {editando === 'nova' && <li className="ativa"><FormAssinatura etapas={etapas} salvando={salvando} aoCancelar={() => setEditando(null)} aoSalvar={(dados) => salvar(null, dados)} /></li>}
      </ol>
      {!ordenadas.length && editando !== 'nova' && <p className="assin-vazio">{t('Nenhuma assinatura prevista.')}</p>}
      {editavel && editando !== 'nova' && <button type="button" className="assin-nova" disabled={salvando} onClick={() => setEditando('nova')}><Plus size={15} />{t('Assinatura prevista')}</button>}
      <p className="assin-nota"><b>{t('Carimbo de tempo')}:</b> {t('data e hora registradas via OpenTimestamps.')} <b>{t('Senha 1 vez por dia')}:</b> {t('pede a senha na primeira assinatura do dia.')} {t('Para remover uma assinatura, desligue antes os espaços do PDF que a mostram.')}</p>
    </DialogContent>
    <DialogActions><Button onClick={aoFechar} disabled={salvando}>{t('Fechar')}</Button></DialogActions>
  </Dialog>;
}

// Inspetor do espaço do PDF ligado a uma assinatura.
export function SecaoAssinaturaEspaco({ campo, assinaturas, editavel, salvando, aoLigar, aoApresentacao }) {
  const { t } = useI18n();
  const estilo = campo.apresentacao || {};
  const forma = estilo.forma || 'extenso';
  return <section className="assin-espaco">
    <h4>{t('Assinatura que aparece aqui')}</h4>
    <TextField select size="small" label={t('Assinatura prevista')} value={campo.idAssinatura || ''} disabled={!editavel || salvando}
      onChange={(evento) => aoLigar(campo, evento.target.value)}>
      {assinaturas.map((item) => <MenuItem key={item.idAssinatura} value={item.idAssinatura}>{item.rotulo}</MenuItem>)}
    </TextField>
    <RadioGroup row value={forma} onChange={(evento) => aoApresentacao(campo.id, { forma: evento.target.value })}>
      <FormControlLabel value="extenso" control={<Radio size="small" disabled={!editavel || salvando} />} label={t('Por extenso')} />
      <FormControlLabel value="rubrica" control={<Radio size="small" disabled={!editavel || salvando} />} label={t('Rubrica')} />
    </RadioGroup>
    <FormControlLabel control={<Checkbox size="small" checked={estilo.nome !== false} disabled={!editavel || salvando}
      onChange={(evento) => aoApresentacao(campo.id, { nome: evento.target.checked })} />} label={t('Mostrar o nome')} />
    <FormControlLabel control={<Checkbox size="small" checked={estilo.data !== false} disabled={!editavel || salvando}
      onChange={(evento) => aoApresentacao(campo.id, { data: evento.target.checked })} />} label={t('Mostrar a data')} />
    <small>{t('A data segue o formato da instituição. Na via provisória o espaço fica em branco até a assinatura.')}</small>
    {editavel && <button type="button" className="mdp-link" disabled={salvando} onClick={() => aoLigar(campo, null)}>{t('Desligar assinatura')}</button>}
  </section>;
}

export function EscolherAssinaturaEspaco({ campo, assinaturas, editavel, salvando, aoLigar }) {
  const { t } = useI18n();
  if (!assinaturas.length) return null;
  return <div className="assin-escolher">
    <span>{t('Ou uma assinatura prevista')}</span>
    <TextField select size="small" value="" disabled={!editavel || salvando} SelectProps={{ displayEmpty: true }}
      onChange={(evento) => evento.target.value && aoLigar(campo, evento.target.value)}>
      <MenuItem value="" disabled>{t('Escolher assinatura…')}</MenuItem>
      {assinaturas.map((item) => <MenuItem key={item.idAssinatura} value={item.idAssinatura}>{item.rotulo}</MenuItem>)}
    </TextField>
  </div>;
}
