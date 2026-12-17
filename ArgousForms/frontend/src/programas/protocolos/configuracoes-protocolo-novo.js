'use client';

import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Alert, Button, TextField } from '@mui/material';
import { ExternalLink, FolderOpen } from 'lucide-react';
import { useI18n } from '../../components/i18n/i18n.js';
import { confirmar } from '../../components/confirmacao.js';
import { executar } from '../login/autenticacao.js';
import { EditorRegras } from './painel-bloco-novo.js';
import './painel-bloco-novo.css';
import './configuracoes-protocolo-novo.css';
import SeletorPasta from './seletor-pasta.js';
import { regrasGestoresParaApi } from './regras-gestores-api.js';

function prefixoValido(valor) {
  return /^[A-Z0-9]{2,6}$/.test(valor || '');
}

function useDebounce(callback, atraso) {
  const referencia = useRef(null);
  return useCallback((...argumentos) => {
    clearTimeout(referencia.current);
    referencia.current = setTimeout(() => callback(...argumentos), atraso);
  }, [callback, atraso]);
}

const secoesIndice = [
  { id: 'identificacao', rotulo: 'Identificação' },
  { id: 'numeracao', rotulo: 'Numeração' },
  { id: 'pasta', rotulo: 'Pasta dos documentos' },
  { id: 'conclusao', rotulo: 'Conclusão e gestores' },
  { id: 'perigo', rotulo: 'Zona de cuidado' },
];

export default function ConfiguracoesProtocoloNovo({
  protocolo,
  dados,
  fluxo,
  editavel,
  prefixo,
  sequencia,
  aoPrefixo,
  aoSequencia,
  aoProtocoloAtualizado,
  aoErro,
  aoSalvamento,
  aoDescartarRascunho,
  aoAbrirGestaoDocumentos,
}) {
  const { t } = useI18n();
  const [titulo, setTitulo] = useState(protocolo?.titulo || '');
  const [descricao, setDescricao] = useState(protocolo?.descricao || '');
  const [indiceAtivo, setIndiceAtivo] = useState('identificacao');
  const [seletorPasta, setSeletorPasta] = useState(false);
  const [catalogo, setCatalogo] = useState({ usuarios: [], grupos: [], tags: [] });
  const [gestoresLocais, setGestoresLocais] = useState(dados?.gestoresElegiveis || []);
  const referencias = useRef({});
  const salvandoRef = useRef(false);

  const numeracaoTravada = (protocolo?.versaoPublicada || 0) > 0;
  const pastaDefinida = Boolean(dados?.pasta || dados?.pastaCaminho);
  const prefixoPendente = editavel && !prefixoValido(prefixo);
  const pastaPendente = editavel && !pastaDefinida;
  const anoAtual = new Date().getFullYear();
  const exemploNumero = prefixoValido(prefixo)
    ? `${prefixo}-${sequencia === 'A' ? `${anoAtual}-` : ''}000001`
    : '';

  const pendenciasIndice = useMemo(() => ({
    numeracao: prefixoPendente,
    pasta: pastaPendente,
  }), [prefixoPendente, pastaPendente]);

  useEffect(() => {
    // oxlint-disable-next-line react/react-compiler -- Sincronizar após gravações externas.
    setTitulo(protocolo?.titulo || '');
    // oxlint-disable-next-line react/react-compiler
    setDescricao(protocolo?.descricao || '');
  }, [protocolo?.titulo, protocolo?.descricao]);

  useEffect(() => {
    // oxlint-disable-next-line react/react-compiler
    setGestoresLocais(dados?.gestoresElegiveis || []);
  }, [dados?.gestoresElegiveis]);

  useEffect(() => {
    if (!editavel) return undefined;
    let ativo = true;
    executar('CATALOGO_DESTINATARIOS_PROTOCOLO').then((resultado) => {
      if (ativo) setCatalogo(resultado || { usuarios: [], grupos: [], tags: [] });
    }).catch(() => { /* catálogo opcional para leitura */ });
    return () => { ativo = false; };
  }, [editavel]);

  const gravarDados = useCallback(async (extras) => {
    if (!editavel || salvandoRef.current || !extras || !Object.keys(extras).length) return;
    salvandoRef.current = true;
    aoSalvamento?.(t('Salvando…'));
    try {
      const resposta = await executar('SALVAR_DADOS_PROTOCOLO', { idProtocolo: protocolo.id, ...extras });
      aoProtocoloAtualizado(resposta);
      aoSalvamento?.(t('Salvo automaticamente'));
    } catch (falha) {
      aoErro(falha.message);
      aoSalvamento?.('');
    } finally {
      salvandoRef.current = false;
    }
  }, [editavel, protocolo.id, aoProtocoloAtualizado, aoErro, aoSalvamento, t]);

  const gravarDadosDebounced = useDebounce(gravarDados, 700);

  const gravarGestoresDebounced = useDebounce(async (regras) => {
    if (!editavel) return;
    aoSalvamento?.(t('Salvando…'));
    try {
      await executar('SALVAR_GESTORES_ELEGIVEIS_PROTOCOLO', { idProtocolo: protocolo.id, regras: regrasGestoresParaApi(regras) });
      aoProtocoloAtualizado(await executar('CONSULTAR_PROTOCOLO', { idProtocolo: protocolo.id }));
      aoSalvamento?.(t('Salvo automaticamente'));
    } catch (falha) {
      aoErro(falha.message);
      aoSalvamento?.('');
    }
  }, 500);

  async function associarPasta(escolha) {
    setSeletorPasta(false);
    if (!editavel) return;
    aoSalvamento?.(t('Salvando…'));
    try {
      await executar('ASSOCIAR_PASTA_PROTOCOLO', { idProtocolo: protocolo.id, idPasta: escolha.idPasta });
      aoProtocoloAtualizado(await executar('CONSULTAR_PROTOCOLO', { idProtocolo: protocolo.id }));
      aoSalvamento?.(t('Salvo automaticamente'));
    } catch (falha) {
      aoErro(falha.message);
      aoSalvamento?.('');
    }
  }

  async function descartarRascunho() {
    if (!editavel || (protocolo?.versaoPublicada || 0) < 1) return;
    const aceito = await confirmar({
      titulo: t('Descartar este rascunho?'),
      mensagem: t('As alterações desta versão em preparação serão apagadas. A versão publicada permanece intacta.'),
      textoConfirmar: t('Descartar rascunho'),
      perigo: true,
    });
    if (!aceito) return;
    aoSalvamento?.(t('Salvando…'));
    try {
      await executar('DESCARTAR_RASCUNHO_PROTOCOLO', { idProtocolo: protocolo.id });
      aoDescartarRascunho?.();
    } catch (falha) {
      aoErro(falha.message);
    } finally {
      aoSalvamento?.('');
    }
  }

  function rolarPara(id) {
    setIndiceAtivo(id);
    referencias.current[id]?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  }

  const etapasFluxo = fluxo?.etapas || [];

  return <>
    <div className="config-protocolo">
      <nav className="config-protocolo-indice" aria-label={t('Nesta página')}>
        <h2>{t('Nesta página')}</h2>
        {secoesIndice.map(({ id, rotulo }) => <button key={id} type="button" className={indiceAtivo === id ? 'ativo' : ''}
          onClick={() => rolarPara(id)}>
          {pendenciasIndice[id] && <span className="config-protocolo-ponto" aria-label={t('Pendência')} />}
          {t(rotulo)}
        </button>)}
      </nav>
      <div className="config-protocolo-cartoes">
        <article className="config-protocolo-cartao" id="config-identificacao" ref={(elemento) => { referencias.current.identificacao = elemento; }}>
          <h3>{t('Identificação')}</h3>
          <p>{t('Como o protocolo aparece para quem modela e inicia processos. A descrição também aparece na lista de protocolos.')}</p>
          <div className="config-protocolo-campo">
            {editavel ? <TextField fullWidth label={t('Nome apresentado')} value={titulo}
              onChange={(evento) => setTitulo(evento.target.value)}
              onBlur={() => { if (titulo.trim() && titulo.trim() !== protocolo.titulo) gravarDados({ titulo: titulo.trim() }); }}
              onKeyDown={(evento) => { if (evento.key === 'Enter') evento.target.blur(); }} />
              : <p><strong>{protocolo.titulo}</strong></p>}
            <small>{t('Título curto, sem abreviar demais.')}</small>
          </div>
          <div className="config-protocolo-campo">
            {editavel ? <TextField fullWidth multiline minRows={3} label={t('Descrição')}
              value={descricao}
              onChange={(evento) => setDescricao(evento.target.value)}
              onBlur={() => { if (descricao !== (protocolo.descricao || '')) gravarDados({ descricao }); }} />
              : <p>{protocolo.descricao || '—'}</p>}
            <small>{t('Explique o propósito do protocolo; ajuda na escolha na lista.')}</small>
          </div>
        </article>

        <article className="config-protocolo-cartao" id="config-numeracao" ref={(elemento) => { referencias.current.numeracao = elemento; }}>
          <h3>{t('Numeração dos processos')}</h3>
          <p>{t('Cada processo ganha um número único. O prefixo identifica o protocolo; a contagem define se o ano entra no número.')}</p>
          {numeracaoTravada && <p className="config-protocolo-travado">{t('Já há processos com este prefixo. O prefixo e a contagem não podem mais ser alterados.')}</p>}
          <div className="config-protocolo-campo">
            {editavel && !numeracaoTravada ? <TextField fullWidth label={t('Prefixo')} value={prefixo} inputProps={{ maxLength: 6 }}
              error={!!prefixo && !prefixoValido(prefixo)}
              onChange={(evento) => {
                const valor = evento.target.value.toUpperCase();
                aoPrefixo(valor);
                if (!valor || prefixoValido(valor)) gravarDadosDebounced({ prefixo: valor });
              }} />
              : <p><strong>{prefixo || '—'}</strong></p>}
            <small>{t('De 2 a 6 letras maiúsculas ou dígitos. Não pode repetir o prefixo de outro protocolo.')}</small>
          </div>
          <div className="config-protocolo-opcoes">
            {[['A', t('Recomeça a cada ano'), `${prefixo || 'CAD'}-${anoAtual}-000001`],
              ['C', t('Contínua'), `${prefixo || 'CAD'}-000001`]].map(([valor, nome, exemplo]) => <button key={valor} type="button"
              className={`config-protocolo-opcao${sequencia === valor ? ' ativo' : ''}`}
              disabled={!editavel || numeracaoTravada}
              onClick={() => { aoSequencia(valor); gravarDados({ sequencia: valor }); }}>
              <strong>{nome}</strong>
              <small>{t('Exemplo')}: <code>{exemplo}</code></small>
            </button>)}
          </div>
          {exemploNumero && <p className="config-protocolo-exemplo">{t('Próximo número neste protocolo')}: <code>{exemploNumero}</code></p>}
        </article>

        <article className="config-protocolo-cartao" id="config-pasta" ref={(elemento) => { referencias.current.pasta = elemento; }}>
          <h3>{t('Pasta dos documentos')}</h3>
          <p>{t('Os PDFs gerados pelos processos serão guardados nesta pasta do Gestor de documentos.')}</p>
          {!pastaDefinida && editavel && <div className="config-protocolo-alerta">
            <span>{t('Escolha uma pasta antes de publicar.')}</span>
            <Button variant="contained" size="small" startIcon={<FolderOpen size={16} />} onClick={() => setSeletorPasta(true)}>
              {t('Escolher pasta…')}
            </Button>
          </div>}
          {pastaDefinida && <>
            <p className="config-protocolo-pasta-caminho">{dados?.pastaCaminho || t('Pasta associada')}</p>
            <div className="config-protocolo-acoes">
              {editavel && <Button variant="outlined" size="small" onClick={() => setSeletorPasta(true)}>{t('Trocar pasta')}</Button>}
              <Button variant="text" size="small" startIcon={<ExternalLink size={16} />}
                onClick={() => aoAbrirGestaoDocumentos?.(dados?.pasta)}>{t('Abrir na Gestão de documentos')}</Button>
            </div>
          </>}
        </article>

        <article className="config-protocolo-cartao" id="config-conclusao" ref={(elemento) => { referencias.current.conclusao = elemento; }}>
          <h3>{t('Conclusão e gestores')}</h3>
          <p>{t('Define o que acontece no bloco Fim do fluxo: encerramento automático ou confirmação por um gestor.')}</p>
          <div className="config-protocolo-opcoes">
            {[ [false, t('Automática'), t('O processo encerra assim que a última etapa termina, sem etapa extra de confirmação.')],
              [true, t('Confirmada por um gestor'), t('Após o Fim, um gestor elegível precisa confirmar para encerrar o processo.')]].map(([valor, nome, explicacao]) => <button key={String(valor)} type="button"
              className={`config-protocolo-opcao${Boolean(dados?.gestorFinaliza) === valor ? ' ativo' : ''}`}
              disabled={!editavel}
              onClick={() => gravarDados({ gestorFinaliza: valor })}>
              <strong>{nome}</strong>
              <small>{explicacao}</small>
            </button>)}
          </div>
          <h3>{t('Gestores elegíveis')}</h3>
          <p>{t('Quem pode confirmar o encerramento quando a conclusão exige gestor.')}</p>
          {!dados?.gestorFinaliza && <Alert severity="info" sx={{ mb: 2 }}>{t('Com conclusão automática, a lista abaixo não é usada.')}</Alert>}
          <EditorRegras regras={gestoresLocais} papel="R" catalogo={catalogo} etapas={etapasFluxo}
            etapaAtual={null} inicial editavel={editavel && Boolean(dados?.gestorFinaliza)} semTitulo
            aoAlterar={(regras) => { setGestoresLocais(regras); gravarGestoresDebounced(regras); }} />
        </article>

        <article className="config-protocolo-cartao perigo" id="config-perigo" ref={(elemento) => { referencias.current.perigo = elemento; }}>
          <h3>{t('Zona de cuidado')}</h3>
          <p>{t('Ações irreversíveis ou que afetam quem pode iniciar processos.')}</p>
          {(protocolo?.versaoPublicada || 0) > 0 && <div className="config-protocolo-perigo-acao">
            <p>{t('Apaga somente este rascunho e volta a exibir a versão publicada.')}</p>
            <Button color="error" variant="outlined" disabled={!editavel} onClick={descartarRascunho}>{t('Descartar este rascunho')}</Button>
          </div>}
          <div className="config-protocolo-perigo-acao">
            <p>{t('Desativar o protocolo impedirá novos processos. Processos em andamento continuam até o fim.')}</p>
            <Button color="error" variant="outlined" disabled title={t('Aguardando operação no servidor')}>{t('Desativar protocolo')}</Button>
          </div>
        </article>
      </div>
    </div>
    {seletorPasta && <SeletorPasta key={dados?.pasta || 'sem-pasta'} aberto variante="protocolo" permitirCriacao pastaAtual={dados?.pasta || null}
      titulo={t('Escolher a pasta do protocolo')} aoFechar={() => setSeletorPasta(false)} aoEscolher={associarPasta} />}
  </>;
}