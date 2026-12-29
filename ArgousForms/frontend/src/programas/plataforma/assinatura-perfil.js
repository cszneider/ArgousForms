'use client';

import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { Alert, Button, Card, CardContent, Dialog, DialogActions, DialogContent, DialogTitle, TextField, Typography } from '@mui/material';
import { executar } from '../login/autenticacao.js';
import './assinatura-perfil.css';

// Cada fonte do catálogo vira a família CSS "assinatura-<código>", carregada pela url que o back devolve (T48).
// Sem url, a Caveat Brush vem da cópia em public/fontes (assinatura-perfil.css).
const carregadas = new Set();
export function carregarFontes(fontes = []) {
  if (typeof document === 'undefined' || typeof FontFace === 'undefined') return;
  for (const fonte of fontes) {
    if (!fonte?.url || carregadas.has(fonte.codigo)) continue;
    carregadas.add(fonte.codigo);
    new FontFace(`assinatura-${fonte.codigo}`, `url(${fonte.url})`).load()
      .then((face) => document.fonts.add(face)).catch(() => carregadas.delete(fonte.codigo));
  }
}
export const familiaFonte = (codigo) => (codigo === 'CAVEAT_BRUSH' && !carregadas.has(codigo)
  ? "'Caveat Brush', cursive" : `'assinatura-${codigo}', cursive`);

// Texto da assinatura que diminui até caber na largura, como o PDF faz ("reduzir"), em vez de cortar com reticências.
export function TracoAssinatura({ texto, familia, tamanho = 32, minimo = 14, className = 'assinatura-perfil-traco' }) {
  const ref = useRef(null);
  const [fonte, setFonte] = useState(tamanho);
  useLayoutEffect(() => { setFonte(tamanho); }, [texto, familia, tamanho]);
  useLayoutEffect(() => {
    const elemento = ref.current;
    if (elemento && fonte > minimo && elemento.scrollWidth > elemento.clientWidth + 1) setFonte((atual) => Math.max(minimo, atual - 2));
  }, [fonte, minimo, texto, familia]);
  useEffect(() => {
    if (typeof document === 'undefined' || !document.fonts?.ready) return undefined;
    let ativo = true;
    document.fonts.ready.then(() => { if (ativo) setFonte(tamanho); });
    return () => { ativo = false; };
  }, [familia, tamanho]);
  return <span ref={ref} className={className} style={{ fontFamily: familia, fontSize: `${fonte}px` }}>{texto}</span>;
}

// Escolha da letra em diálogo próprio: a lista pode crescer (T48), o cartão mostra só o resultado.
function EscolherLetra({ aberto, fontes, atual, nome, aoFechar, aoEscolher }) {
  const [busca, setBusca] = useState('');
  const [marcada, setMarcada] = useState(atual);
  useEffect(() => { if (aberto) { setMarcada(atual); setBusca(''); } }, [aberto, atual]);
  const filtradas = fontes.filter((item) => item.nome.toLowerCase().includes(busca.trim().toLowerCase()));
  return <Dialog open={aberto} onClose={aoFechar} fullWidth maxWidth="md">
    <DialogTitle>Letra da assinatura</DialogTitle>
    <DialogContent className="assinatura-letras">
      {fontes.length > 8 && <TextField size="small" placeholder="Buscar pelo nome da letra" value={busca} onChange={(evento) => setBusca(evento.target.value)} />}
      <div className="assinatura-letras-grade" role="radiogroup" aria-label="Letras disponíveis">
        {filtradas.map((item) => <button key={item.codigo} type="button" role="radio" aria-checked={marcada === item.codigo}
          className={marcada === item.codigo ? 'escolhida' : ''} onClick={() => setMarcada(item.codigo)} onDoubleClick={() => aoEscolher(item.codigo)}>
          <TracoAssinatura className="assinatura-letras-amostra" texto={nome} familia={familiaFonte(item.codigo)} tamanho={28} />
          <small>{item.nome}</small>
        </button>)}
      </div>
      {!filtradas.length && <Typography variant="body2" color="text.secondary">Nenhuma letra com esse nome.</Typography>}
    </DialogContent>
    <DialogActions>
      <Button onClick={aoFechar}>Cancelar</Button>
      <Button variant="contained" disabled={!marcada} onClick={() => aoEscolher(marcada)}>Usar esta letra</Button>
    </DialogActions>
  </Dialog>;
}

export default function AssinaturaPerfil() {
  const [dados, setDados] = useState(null);
  const [extenso, setExtenso] = useState('');
  const [rubrica, setRubrica] = useState('');
  const [fonte, setFonte] = useState('');
  const [erro, setErro] = useState('');
  const [aviso, setAviso] = useState('');
  const [salvando, setSalvando] = useState(false);
  const [escolhendo, setEscolhendo] = useState(false);

  function receber(resposta) {
    carregarFontes(resposta.fontes);
    setDados(resposta);
    setExtenso(resposta.extenso || '');
    setRubrica(resposta.rubrica || '');
    setFonte(resposta.fonte || resposta.fontes?.[0]?.codigo || '');
  }

  useEffect(() => {
    let ativo = true;
    executar('CONSULTAR_MINHA_ASSINATURA', {}).then((resposta) => { if (ativo) receber(resposta); })
      .catch((falha) => { if (ativo) setErro(falha.message); });
    return () => { ativo = false; };
  }, []);

  async function salvar() {
    setSalvando(true); setErro(''); setAviso('');
    try {
      receber(await executar('SALVAR_MINHA_ASSINATURA', { extenso: extenso.trim(), rubrica: rubrica.trim(), fonte }));
      setAviso('Assinatura salva.');
    } catch (falha) { setErro(falha.message); }
    finally { setSalvando(false); }
  }

  const fontes = dados?.fontes || [];
  const nomeFonte = fontes.find((item) => item.codigo === fonte)?.nome || '';
  const familia = familiaFonte(fonte);
  const nome = extenso.trim() || 'Seu nome';
  const hoje = new Date().toLocaleDateString('pt-BR');
  const mudou = dados && (extenso.trim() !== (dados.extenso || '') || rubrica.trim() !== (dados.rubrica || '') || fonte !== (dados.fonte || ''));

  return <Card variant="outlined" className="assinatura-perfil"><CardContent>
    <Typography variant="h6">Minha assinatura</Typography>
    <Typography variant="body2" color="text.secondary">É como seu nome aparece nos documentos que você assina. Ao assinar, o sistema guarda uma cópia; mudar depois não altera documentos já assinados.</Typography>
    {erro && <Alert severity="error" sx={{ mt: 2 }} onClose={() => setErro('')}>{erro}</Alert>}
    {aviso && <Alert severity="success" sx={{ mt: 2 }} onClose={() => setAviso('')}>{aviso}</Alert>}
    {dados && !dados.cadastrada && <Alert severity="info" sx={{ mt: 2 }}>Você ainda não tem assinatura. Ela é pedida antes de concluir uma etapa que assina.</Alert>}
    {dados && <>
      <div className="assinatura-perfil-campos">
        <TextField label="Nome por extenso" value={extenso} onChange={(evento) => setExtenso(evento.target.value)} inputProps={{ maxLength: 120 }}
          helperText="Até 120 caracteres. Pode ser diferente do nome do cadastro." fullWidth />
        <TextField label="Rubrica" value={rubrica} onChange={(evento) => setRubrica(evento.target.value)} inputProps={{ maxLength: 12 }}
          helperText="Até 12 caracteres." fullWidth />
      </div>
      <div className="assinatura-perfil-previa" aria-label="Como aparece no documento">
        <div>
          <TracoAssinatura texto={nome} familia={familia} />
          <small>{nome} · {hoje}</small>
          <em>Por extenso, com nome e data</em>
        </div>
        <div>
          <TracoAssinatura texto={rubrica.trim() || 'Rubrica'} familia={familia} />
          <em>Rubrica</em>
        </div>
      </div>
      <div className="assinatura-perfil-rodape">
        <span>Letra: <strong>{nomeFonte || 'não escolhida'}</strong>
          {fontes.length > 0 && <Button size="small" onClick={() => setEscolhendo(true)}>Trocar letra</Button>}</span>
        <Button variant="contained" disabled={salvando || !extenso.trim() || !rubrica.trim() || !fonte || !mudou} onClick={salvar}>Salvar assinatura</Button>
      </div>
      <EscolherLetra aberto={escolhendo} fontes={fontes} atual={fonte} nome={nome} aoFechar={() => setEscolhendo(false)}
        aoEscolher={(codigo) => { setFonte(codigo); setEscolhendo(false); }} />
    </>}
  </CardContent></Card>;
}
