'use client';

import { useEffect, useState } from 'react';
import { Alert, Button, CircularProgress } from '@mui/material';
import { CheckCircle2, Download, Upload, XCircle } from 'lucide-react';
import './verificar.css';

// T45 (tela 49d): página pública aberta pelo QR, /verificar/{codigo}. Sem login mostra as assinaturas e confere uma cópia;
// baixar exige login de gestor do Protocolo (o back decide).
const API = '/ArgousForms/verificacao-publica';
const TEXTO_LEGAL = 'Assinado eletronicamente no ArgousForms, sem certificado ICP-Brasil, por meio aceito pelas partes (MP nº 2.200-2/2001, art. 10, § 2º). Integridade verificável pelo QR code ou URL. Data e hora registradas via OpenTimestamps, que não equivale ao carimbo do tempo da ICP-Brasil, não comprova autoria e depende da aceitação das partes.';

function codigoDaUrl() {
  const caminho = window.location.pathname.replace(/^\/ArgousForms(?=\/|$)/, '');
  const doCaminho = caminho.match(/^\/verificar\/([^/]+)/)?.[1];
  return decodeURIComponent(doCaminho || new URLSearchParams(window.location.search).get('codigo') || '').trim();
}

async function lerJson(resposta) {
  try { return await resposta.json(); } catch { return {}; }
}

function dataHora(valor) {
  if (!valor) return '';
  const data = new Date(valor);
  return Number.isNaN(data.getTime()) ? valor : data.toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' });
}

function SeloCarimbo({ assinatura }) {
  if (assinatura.nivel !== 'T') return <span className="vp-selo neutro">Assinatura simples</span>;
  if (assinatura.carimbo === 'C') return <span className="vp-selo ok">Carimbo confirmado{assinatura.confirmacaoCarimbo ? ` em ${dataHora(assinatura.confirmacaoCarimbo).split(' ')[0]}` : ''}</span>;
  if (assinatura.carimbo === 'E') return <span className="vp-selo erro">Carimbo com erro</span>;
  return <span className="vp-selo pendente">Carimbo pendente</span>;
}

export default function Verificar() {
  const [codigo] = useState(codigoDaUrl);
  const [dados, setDados] = useState(null);
  const [erro, setErro] = useState('');
  const [comparacao, setComparacao] = useState(null);
  const [comparando, setComparando] = useState(false);
  const [baixando, setBaixando] = useState(false);
  const [avisoBaixar, setAvisoBaixar] = useState('');

  useEffect(() => {
    if (!codigo) { setErro('Informe o código de verificação do documento.'); return undefined; }
    let ativo = true;
    fetch(`${API}?codigo=${encodeURIComponent(codigo)}`, { credentials: 'same-origin' })
      .then(async (resposta) => {
        const corpo = await lerJson(resposta);
        if (!ativo) return;
        if (resposta.status === 404) { setErro('Documento não encontrado ou não é mais válido. Confira o código; um documento invalidado deixa de aparecer aqui.'); return; }
        if (!resposta.ok) { setErro(corpo.mensagem || `Não foi possível consultar a verificação (HTTP ${resposta.status}).`); return; }
        setDados(corpo.dados || corpo);
      })
      .catch(() => { if (ativo) setErro('Não foi possível consultar a verificação. Tente de novo em instantes.'); });
    return () => { ativo = false; };
  }, [codigo]);

  async function comparar(arquivo) {
    if (!arquivo) return;
    setComparando(true); setComparacao(null);
    try {
      const corpo = new FormData();
      corpo.append('arquivo', arquivo);
      const resposta = await fetch(`${API}?codigo=${encodeURIComponent(codigo)}`, { method: 'POST', credentials: 'same-origin', body: corpo });
      const json = await lerJson(resposta);
      if (!resposta.ok) throw new Error(json.mensagem || `Não foi possível conferir o arquivo (HTTP ${resposta.status}).`);
      const resultado = json.dados || json;
      setComparacao({ identico: resultado.resultado === 'IDENTICO', nome: arquivo.name, mensagem: resultado.mensagem });
    } catch (falha) { setComparacao({ erro: falha.message, nome: arquivo.name }); }
    finally { setComparando(false); }
  }

  async function baixar() {
    setBaixando(true); setAvisoBaixar('');
    try {
      const resposta = await fetch(`${API}?codigo=${encodeURIComponent(codigo)}&modo=baixar`, { credentials: 'same-origin' });
      if (!resposta.ok) {
        const json = await lerJson(resposta);
        setAvisoBaixar(resposta.status === 401 ? 'entrar' : (json.mensagem || 'Download disponível apenas para os gestores do Protocolo.'));
        return;
      }
      const url = URL.createObjectURL(await resposta.blob());
      const link = document.createElement('a');
      link.href = url;
      link.download = `${dados?.numero || codigo}.pdf`;
      link.click();
      setTimeout(() => URL.revokeObjectURL(url), 10000);
    } catch { setAvisoBaixar('Não foi possível baixar agora. Tente de novo em instantes.'); }
    finally { setBaixando(false); }
  }

  const assinaturas = dados?.assinaturas || [];

  return <div className="vp">
    <header className="vp-topo"><div>
      <span className="vp-marca"><span aria-hidden="true">A</span>ArgousForms · Verificação de documento</span>
      {codigo && <code>Código {codigo}</code>}
    </div></header>
    <main className="vp-conteudo">
      {!dados && !erro && <div className="vp-carregando"><CircularProgress size={28} /><span>Consultando…</span></div>}
      {erro && <section className="vp-cartao vp-situacao"><XCircle size={40} color="#b42318" aria-hidden="true" />
        <div><h1>Não foi possível verificar</h1><p>{erro}</p></div></section>}
      {dados && <>
        <section className="vp-cartao vp-situacao">
          <CheckCircle2 size={44} color="#1f7a4d" aria-hidden="true" />
          <div>
            <h1>Documento válido</h1>
            <p><strong>{dados.titulo}</strong>{dados.numero ? ` · processo ${dados.numero}` : ''}</p>
            <p>{assinaturas.length} {assinaturas.length === 1 ? 'assinatura' : 'assinaturas'}</p>
          </div>
        </section>
        <div className="vp-grade">
          <section className="vp-cartao" aria-labelledby="vp-t-assinaturas">
            <h2 id="vp-t-assinaturas">Assinaturas</h2>
            <div className="vp-assinaturas">{assinaturas.map((assinatura, indice) => <article key={indice}>
              <strong>{assinatura.nome}</strong>
              <span>{assinatura.cpf ? `CPF ${assinatura.cpf} · ` : ''}{assinatura.rotulo}</span>
              <span>{dataHora(assinatura.data)}</span>
              <SeloCarimbo assinatura={assinatura} />
            </article>)}</div>
            {!assinaturas.length && <p className="vp-nota">Nenhuma assinatura registrada.</p>}
            <p className="vp-nota">Sem e-mail, IP ou dados do documento. O conteúdo fica com quem participa do processo.</p>
          </section>
          <div className="vp-coluna">
            <section className="vp-cartao" aria-labelledby="vp-t-conferir">
              <h2 id="vp-t-conferir">Conferir uma cópia</h2>
              <p>Envie o PDF que você recebeu para comparar com o documento original guardado.</p>
              <label className="vp-envio">
                <Upload size={24} aria-hidden="true" />
                <span>{comparando ? 'Conferindo…' : 'Escolher o PDF'}</span>
                <input type="file" accept="application/pdf" disabled={comparando} onChange={(evento) => { comparar(evento.target.files?.[0]); evento.target.value = ''; }} />
              </label>
              {comparacao && !comparacao.erro && <div role="status" className={`vp-resultado ${comparacao.identico ? 'ok' : 'diferente'}`}>
                <strong>{comparacao.identico ? 'Idêntica ao original' : 'Diferente do original'}</strong><span>{comparacao.nome}</span></div>}
              {comparacao?.erro && <Alert severity="error">{comparacao.erro}</Alert>}
              <p className="vp-nota">{dados.avisoCopia || 'Só confere o arquivo original. Uma via escaneada, impressa ou salva por outro programa aparece como diferente, mesmo com o mesmo conteúdo.'}</p>
            </section>
            <section className="vp-cartao" aria-labelledby="vp-t-baixar">
              <h2 id="vp-t-baixar">Baixar o documento</h2>
              <p>Disponível para os gestores do Protocolo, com o login do ArgousForms.</p>
              <Button variant="contained" startIcon={<Download size={16} />} disabled={baixando} onClick={baixar} sx={{ alignSelf: 'flex-start' }}>Baixar</Button>
              {avisoBaixar === 'entrar' && <Alert severity="info">Entre no ArgousForms para baixar. <a href="/ArgousForms/login" target="_blank" rel="noopener noreferrer">Entrar</a> e depois clique em Baixar de novo.</Alert>}
              {avisoBaixar && avisoBaixar !== 'entrar' && <Alert severity="warning">{avisoBaixar}</Alert>}
            </section>
            <p className="vp-cartao vp-legal">{TEXTO_LEGAL}</p>
          </div>
        </div>
      </>}
    </main>
  </div>;
}
