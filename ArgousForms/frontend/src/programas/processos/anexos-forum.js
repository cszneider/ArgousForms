'use client';

import { useState } from 'react';
import { Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, TextField } from '@mui/material';
import { FilePlus2, Paperclip } from 'lucide-react';
import { executar } from '../login/autenticacao.js';

// T44: anexos do fórum e "juntar ao documento". Só PDF, PNG e JPEG podem ser juntados.
const TIPOS_JUNTAVEIS = ['application/pdf', 'image/png', 'image/jpeg'];
export function podeSerJuntado(anexo) {
  const tipo = String(anexo?.tipo || '').toLowerCase();
  return TIPOS_JUNTAVEIS.includes(tipo) || /\.(pdf|png|jpe?g)$/i.test(anexo?.nome || '');
}

function linkAnexo(anexo) {
  if (!anexo.idArquivo) return null;
  return `/ArgousForms/arquivo-conteudo?idArquivo=${encodeURIComponent(anexo.idArquivo)}&idArquivoVersao=${encodeURIComponent(anexo.idArquivoVersao)}&modo=visualizar`;
}

export function AnexosMensagem({ anexos = [], vinculos = [], modelos = [], podeJuntar, t, aoJuntar }) {
  if (!anexos.length) return null;
  return <ul className="processo-anexos">{anexos.map((anexo) => {
    const href = linkAnexo(anexo);
    const juntados = vinculos.filter((vinculo) => vinculo.idAnexo === anexo.idAnexo);
    return <li key={anexo.idAnexo}>
      <Paperclip size={14} aria-hidden="true" />
      {href ? <a href={href} target="_blank" rel="noopener noreferrer">{anexo.nome}</a> : <span>{anexo.nome}</span>}
      {juntados.map((vinculo) => {
        const modelo = modelos.find((item) => item.idDocumento === vinculo.idDocumento);
        return <span className="processo-anexos-juntado" key={vinculo.idDocumento}>{t('Juntado a')} {modelo?.titulo || t('documento')} · {vinculo.ordem}º</span>;
      })}
      {podeJuntar && podeSerJuntado(anexo) && modelos.some((modelo) => modelo.idDocumento) &&
        <button type="button" className="processo-anexos-acao" onClick={() => aoJuntar(anexo)}><FilePlus2 size={14} />{juntados.length ? t('Alterar') : t('Juntar ao documento…')}</button>}
    </li>;
  })}</ul>;
}

// Monta a lista do documento com o anexo na posição escolhida (ou fora dela) e renumera 1..n.
function listaComAnexo(vinculos, idDocumento, idAnexo, posicao) {
  const atuais = vinculos.filter((vinculo) => vinculo.idDocumento === idDocumento && vinculo.idAnexo !== idAnexo)
    .sort((a, b) => a.ordem - b.ordem).map((vinculo) => vinculo.idAnexo);
  if (posicao) atuais.splice(Math.min(posicao - 1, atuais.length), 0, idAnexo);
  return atuais.map((id, indice) => ({ idAnexo: id, ordem: indice + 1 }));
}

export function DialogoJuntar({ anexo, idProcesso, modelos = [], vinculos = [], anexosPorId = {}, t, aoFechar, aoGravado }) {
  const documentos = modelos.filter((modelo) => modelo.idDocumento);
  const atual = vinculos.find((vinculo) => vinculo.idAnexo === anexo?.idAnexo);
  const [idDocumento, setIdDocumento] = useState(atual?.idDocumento || documentos[0]?.idDocumento || '');
  const outros = vinculos.filter((vinculo) => vinculo.idDocumento === idDocumento && vinculo.idAnexo !== anexo?.idAnexo).sort((a, b) => a.ordem - b.ordem);
  const [posicao, setPosicao] = useState(atual && atual.idDocumento === idDocumento ? atual.ordem : outros.length + 1);
  const [gravando, setGravando] = useState(false);
  const [erro, setErro] = useState('');

  async function gravar(retirar = false) {
    setGravando(true); setErro('');
    try {
      const pedidos = [];
      if (atual && atual.idDocumento !== idDocumento) {
        pedidos.push({ idDocumento: atual.idDocumento, anexos: listaComAnexo(vinculos, atual.idDocumento, anexo.idAnexo, null) });
      }
      const alvo = retirar ? atual?.idDocumento : idDocumento;
      if (alvo) pedidos.push({ idDocumento: alvo, anexos: listaComAnexo(vinculos, alvo, anexo.idAnexo, retirar ? null : posicao) });
      for (const pedido of pedidos) await executar('CONFIGURAR_ANEXOS_DOCUMENTO', { idProcesso, ...pedido });
      aoGravado();
    } catch (falha) { setErro(falha.message); }
    finally { setGravando(false); }
  }

  if (!anexo) return null;
  return <Dialog open onClose={() => !gravando && aoFechar()} fullWidth maxWidth="xs">
    <DialogTitle>{t('Juntar ao documento')}</DialogTitle>
    <DialogContent sx={{ display: 'grid', gap: 2, pt: '8px !important' }}>
      <p className="processo-juntar-texto">{t('As páginas de')} <strong>{anexo.nome}</strong> {t('entram no fim do documento, na ordem escolhida. O original continua no fórum.')}</p>
      {erro && <Alert severity="error">{erro}</Alert>}
      <TextField select size="small" label={t('Documento')} value={idDocumento} onChange={(evento) => {
        const novo = evento.target.value;
        setIdDocumento(novo);
        setPosicao(vinculos.filter((vinculo) => vinculo.idDocumento === novo && vinculo.idAnexo !== anexo.idAnexo).length + 1);
      }}>
        {documentos.map((modelo) => <MenuItem key={modelo.idDocumento} value={modelo.idDocumento}>{modelo.titulo}</MenuItem>)}
      </TextField>
      <TextField select size="small" label={t('Posição entre os anexos juntados')} value={posicao} onChange={(evento) => setPosicao(Number(evento.target.value))}>
        {Array.from({ length: outros.length + 1 }, (_, indice) => indice + 1).map((numero) =>
          <MenuItem key={numero} value={numero}>{numero}º{numero <= outros.length ? ` — ${t('antes de')} ${anexosPorId[outros[numero - 1].idAnexo]?.nome || t('outro anexo')}` : outros.length ? ` — ${t('no fim')}` : ''}</MenuItem>)}
      </TextField>
    </DialogContent>
    <DialogActions>
      {atual && <Button color="error" disabled={gravando} onClick={() => gravar(true)} sx={{ mr: 'auto' }}>{t('Retirar do documento')}</Button>}
      <Button disabled={gravando} onClick={aoFechar}>{t('Cancelar')}</Button>
      <Button variant="contained" disabled={gravando || !idDocumento} onClick={() => gravar(false)}>{t('Juntar')}</Button>
    </DialogActions>
  </Dialog>;
}
