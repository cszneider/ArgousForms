'use client';

import { useEffect, useRef, useState } from 'react';
import { Autocomplete, Button, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Radio, RadioGroup, TextField } from '@mui/material';
import { AlignCenter, AlignEndHorizontal, AlignEndVertical, AlignHorizontalDistributeCenter, AlignLeft, AlignRight, AlignStartHorizontal, AlignStartVertical,
  AlignVerticalDistributeCenter, AlignVerticalJustifyCenter, AlignVerticalJustifyEnd, AlignVerticalJustifyStart, Bold, ChevronLeft, ChevronRight, Italic, Lock,
  MoveHorizontal, MoveVertical, Plus, SquareDashed, Trash2, Underline, ZoomIn, ZoomOut } from 'lucide-react';
import { alinharCampos, apresentacaoCampo, distribuirCampos, estiloCombinado, igualarCampos, MM_PARA_PT, moverCamposComSetas } from './pdf-campos-layout.js';
import { useI18n } from '../../components/i18n/i18n.js';
import { confirmar } from '../../components/confirmacao.js';
import { executar } from '../login/autenticacao.js';
import { enviarArquivo } from '../gestor-documentos/upload-arquivo.js';
import { openPdf } from '../editor/import-model.js';
import { CampoDialogNovo, codigosDoExemplo, opcoesDoExemplo } from './formulario-novo.js';
import { DialogoAssinaturas, EscolherAssinaturaEspaco, SecaoAssinaturaEspaco } from './assinaturas-modelo.js';
import './modelos-documento-novo.css';

const TIPOS_CAMPO = [
  ['S', 'Texto'],
  ['B', 'Sim/não'],
  ['O', 'Lista'],
  ['D', 'Data'],
];
const TIPOS_MARCA = { M: 'Campo de mala direta', C: 'Controle de conteúdo', T: 'Marcador {{...}}' };

const arredondar = (valor) => Math.round(valor * 100) / 100;
const limitar = (valor, minimo, maximo) => Math.max(minimo, Math.min(maximo, valor));
const tipoDocumento = (documento) => documento.tipo || documento.tipoModelo || 'P';
const semLigacao = (campo) => campo.idVariavel == null && campo.idAtributo == null && campo.idAssinatura == null;
const nomeEspaco = (campo) => campo.campoPdf || campo.marca || 'Retângulo';
// T38: espaço que marca X quando o dado é / não é / contém uma opção (Sim/Não, Lista, Múltipla escolha).
const TIPOS_COM_MARCA = ['B', 'O', 'C'];
const opcoesMarca = (variavel) => (variavel?.tipo === 'B'
  ? [{ codigo: 'S', rotulo: 'Sim' }, { codigo: 'N', rotulo: 'Não' }]
  : (variavel?.definicao?.opcoes || []).filter((opcao) => opcao.ativa !== false && opcao.codigo));
const marcaDoCampo = (campo) => (campo?.apresentacao?.conteudo?.tipo === 'marca' ? campo.apresentacao.conteudo : null);
function rotuloMarca(campo, variaveis) {
  const marca = marcaDoCampo(campo);
  if (!marca) return '';
  const variavel = variaveis.find((item) => item.id === campo.idVariavel);
  const opcao = opcoesMarca(variavel).find((item) => item.codigo === marca.valor);
  const texto = opcao?.rotulo || marca.valor;
  if (marca.operador === 'N') return `✕ se não ${texto}`;
  if (marca.operador === 'C') return `✕ se contém ${texto}`;
  return `✕ se ${texto}`;
}

function tipoSugerido(campo, word) {
  if (word) return TIPOS_CAMPO.some(([tipo]) => tipo === campo.tipoSugerido) ? campo.tipoSugerido : 'S';
  if (campo.apresentacao?.tipoOrigem === 'SIM_NAO') return 'B';
  if (campo.apresentacao?.tipoOrigem === 'LISTA') return 'O';
  return 'S';
}

function valorLigacao(campo) {
  if (campo.idVariavel) return `v:${campo.idVariavel}`;
  if (campo.idAtributo != null) return `a:${campo.idAtributo}`;
  return '';
}

function assinaturaCampoPdf(campo) {
  if (!campo) return '';
  return [campo.pagina, campo.campoPdf || '', campo.x, campo.y, campo.largura, campo.altura].join('|');
}

function apresentacaoAlterou(anterior, proximo) {
  return JSON.stringify(anterior || {}) !== JSON.stringify(proximo || {});
}

function precisaGravacaoCompleta(antes, depois) {
  if (depois.some((campo) => !campo.id)) return true;
  const idsDepois = new Set(depois.map((campo) => campo.id));
  return antes.some((campo) => campo.id && !idsDepois.has(campo.id));
}

function montarAlteracoesEspacos(antes, depois) {
  const mapa = new Map(antes.map((campo) => [campo.id, campo]));
  const alteracoes = [];
  for (const campo of depois) {
    if (!campo.id || campo.campoPdf) continue;
    const ant = mapa.get(campo.id);
    if (!ant) continue;
    const alteracao = { idCampo: campo.id };
    let mudou = false;
    for (const chave of ['x', 'y', 'largura', 'altura']) {
      if (arredondar(Number(ant[chave])) !== arredondar(Number(campo[chave]))) {
        alteracao[chave] = Number(campo[chave]);
        mudou = true;
      }
    }
    if (apresentacaoAlterou(ant.apresentacao, campo.apresentacao)) {
      alteracao.apresentacao = campo.apresentacao || {};
      mudou = true;
    }
    if (mudou) alteracoes.push(alteracao);
  }
  return alteracoes;
}

function mesclarEspacosAtualizados(campos, retorno) {
  const mapa = new Map((retorno || []).map((campo) => [campo.id, campo]));
  return campos.map((campo) => {
    const atualizado = mapa.get(campo.id);
    if (!atualizado) return campo;
    return { ...campo, x: atualizado.x, y: atualizado.y, largura: atualizado.largura, altura: atualizado.altura,
      apresentacao: atualizado.apresentacao ?? campo.apresentacao };
  });
}

function payloadPdf(campos) {
  return campos.map((campo) => ({
    idVariavel: campo.idVariavel || null,
    idAtributo: campo.idAtributo ?? null,
    pagina: campo.pagina,
    x: Number(campo.x),
    y: Number(campo.y),
    largura: Number(campo.largura),
    altura: Number(campo.altura),
    campoPdf: campo.campoPdf || null,
    apresentacao: Object.fromEntries(Object.entries(campo.apresentacao || {}).filter(([, valor]) => valor !== null)),
  }));
}

export default function ModelosDocumentoNovo({ idProtocolo, idVersao, documentos, variaveis, formularios = [], etapas, editavel, abertoId, aoAbrir, aoProtocolo, aoFluxo, aoAbrirFormulario, pastaDefinida = true, aoConfigurarPasta }) {
  const { t } = useI18n();
  const [menu, setMenu] = useState(false);
  const [envio, setEnvio] = useState(null);
  const [avisoPasta, setAvisoPasta] = useState(false);
  const modelo = documentos.find((item) => item.id === abertoId) || null;

  return <div className="modelos-doc">
    {modelo && (tipoDocumento(modelo) === 'P' || tipoDocumento(modelo) === 'W')
      ? <EditorModelo key={`${modelo.id}:${modelo.idVersao || ''}`} modelo={modelo} idProtocolo={idProtocolo} idVersao={idVersao} variaveis={variaveis} formularios={formularios} etapas={etapas} editavel={editavel}
        aoVoltar={() => aoAbrir(null)} aoProtocolo={aoProtocolo} aoFluxo={aoFluxo} aoAbrirFormulario={aoAbrirFormulario} />
      : <>
        <header className="modelos-doc-topo">
          <div><h2>{t('Modelos de documento')}</h2><p>{t('Importe um PDF ou um Word e ligue cada espaço a um campo.')}</p></div>
          {editavel && <div className="modelos-doc-menu">
            <Button variant="contained" startIcon={<Plus size={16} />} aria-expanded={menu}
              onClick={() => { if (!pastaDefinida) { setAvisoPasta(true); return; } setMenu((atual) => !atual); }}>{t('Novo modelo')}</Button>
            {menu && <div role="menu">
              <button type="button" role="menuitem" onClick={() => { setMenu(false); setEnvio('P'); }}>{t('PDF')}</button>
              <button type="button" role="menuitem" onClick={() => { setMenu(false); setEnvio('W'); }}>{t('Word')}</button>
            </div>}
          </div>}
        </header>
        {documentos.map((item) => {
          const tipo = tipoDocumento(item);
          const abrev = tipo === 'W' ? 'Word' : tipo === 'H' ? 'HTML' : 'PDF';
          const faltam = (item.campos || []).filter(semLigacao).length;
          return <article key={item.id} className="protocolos-novo-linha modelos-doc-linha">
            <strong>{item.titulo}</strong>
            <small>{item.codigo} · {abrev}{item.arquivoNome ? ` · ${item.arquivoNome}` : ''}</small>
            {faltam > 0 && <em>{faltam} {faltam === 1 ? t('espaço sem campo') : t('espaços sem campo')}</em>}
            {(tipo === 'P' || tipo === 'W') && <Button size="small" onClick={() => aoAbrir(item.id)}>{t('Abrir')}</Button>}
          </article>;
        })}
        {!documentos.length && <div className="protocolos-novo-vazio">{t('Nenhum modelo de documento neste Protocolo.')}</div>}
      </>}
    <Dialog open={avisoPasta} onClose={() => setAvisoPasta(false)} maxWidth="xs" fullWidth>
      <DialogTitle>{t('Primeiro, a pasta do Protocolo')}</DialogTitle>
      <DialogContent className="modelos-doc-aviso-pasta">
        <p>{t('Antes de importar um PDF ou um Word, escolha a pasta do Protocolo no Gestor de documentos.')}</p>
        <p>{t('É nela que ficam guardados o arquivo do modelo e, depois, os documentos gerados pelos processos.')}</p>
        <p>{t('As permissões da pasta decidem quem pode ver esses documentos. Por isso a escolha é do modelador, e vale a pena escolher uma pasta com o acesso certo.')}</p>
      </DialogContent>
      <DialogActions>
        <Button onClick={() => setAvisoPasta(false)}>{t('Fechar')}</Button>
        {aoConfigurarPasta && <Button variant="contained" onClick={() => { setAvisoPasta(false); aoConfigurarPasta(); }}>{t('Configurar agora')}</Button>}
      </DialogActions>
    </Dialog>
    {envio && <DialogoEnvio tipo={envio} idProtocolo={idProtocolo} documentos={documentos} aoFechar={() => setEnvio(null)}
      aoCriado={(id) => { setEnvio(null); aoAbrir(id); }} aoProtocolo={aoProtocolo} />}
  </div>;
}

function DialogoEnvio({ tipo, idProtocolo, documentos, aoFechar, aoCriado, aoProtocolo }) {
  const { t } = useI18n();
  const [codigo, setCodigo] = useState('');
  const [titulo, setTitulo] = useState('');
  const [observacoes, setObservacoes] = useState('');
  const [arquivo, setArquivo] = useState(null);
  const [salvando, setSalvando] = useState(false);
  const [erro, setErro] = useState('');
  const word = tipo === 'W';

  async function enviar() {
    const codigoLimpo = codigo.trim();
    const tituloLimpo = titulo.trim();
    if (!codigoLimpo || codigoLimpo.length > 30 || !tituloLimpo || tituloLimpo.length > 70 || !arquivo) {
      setErro(t('Informe código, título e o arquivo.'));
      return;
    }
    if (documentos.some((item) => item.codigo === codigoLimpo)) {
      setErro(t('Já existe um modelo de documento com este código.'));
      return;
    }
    setSalvando(true);
    setErro('');
    try {
      const dados = new FormData();
      dados.append('idProtocoloModelo', idProtocolo);
      dados.append('tipoModelo', tipo);
      dados.append('codigoModelo', codigoLimpo);
      dados.append('titulo', tituloLimpo);
      dados.append('observacoesModelo', observacoes.trim());
      dados.append('arquivo', arquivo);
      const resposta = await enviarArquivo(dados, () => {});
      const protocolo = await executar('CONSULTAR_PROTOCOLO', { idProtocolo });
      aoProtocolo(protocolo);
      aoCriado(resposta.idModelo);
    } catch (falha) {
      setErro(falha.message);
    } finally {
      setSalvando(false);
    }
  }

  return <Dialog open onClose={() => !salvando && aoFechar()} fullWidth maxWidth="sm">
    <DialogTitle>{t(word ? 'Novo modelo Word' : 'Novo modelo PDF')}</DialogTitle>
    <DialogContent className="protocolos-novo-dialogo">
      {erro && <p className="modelos-doc-erro">{erro}</p>}
      <TextField label={t('Código técnico')} required fullWidth value={codigo} disabled={salvando} inputProps={{ maxLength: 30 }}
        onChange={(evento) => setCodigo(evento.target.value)} />
      <TextField label={t('Título')} required fullWidth value={titulo} disabled={salvando} inputProps={{ maxLength: 70 }}
        onChange={(evento) => setTitulo(evento.target.value)} />
      <TextField label={t('Observações')} fullWidth multiline minRows={2} value={observacoes} disabled={salvando}
        onChange={(evento) => setObservacoes(evento.target.value)} />
      <Button component="label" variant="outlined" disabled={salvando}>{arquivo?.name || t(word ? 'Escolher Word' : 'Escolher PDF')}
        <input hidden type="file" accept={word ? '.docx,application/vnd.openxmlformats-officedocument.wordprocessingml.document' : 'application/pdf,.pdf'}
          onChange={(evento) => setArquivo(evento.target.files?.[0] || null)} />
      </Button>
    </DialogContent>
    <DialogActions>
      <Button onClick={aoFechar} disabled={salvando}>{t('Cancelar')}</Button>
      <Button variant="contained" onClick={enviar} disabled={salvando}>{t('Importar')}</Button>
    </DialogActions>
  </Dialog>;
}

function EditorModelo({ modelo, idProtocolo, idVersao, variaveis, formularios, etapas, editavel, aoVoltar, aoProtocolo, aoFluxo, aoAbrirFormulario }) {
  const { t } = useI18n();
  const word = tipoDocumento(modelo) === 'W';
  const [campos, setCampos] = useState(modelo.campos || []);
  const [atributos, setAtributos] = useState([]);
  const [erro, setErro] = useState('');
  const [salvando, setSalvando] = useState(false);
  const [gerar, setGerar] = useState(false);
  const [previa, setPrevia] = useState(null);
  const [fontesAusentes, setFontesAusentes] = useState([]);
  const [envioFonte, setEnvioFonte] = useState(false);
  const [modo, setModo] = useState('ligar');
  const [selecionado, setSelecionado] = useState(null);
  const [variavelEdicao, setVariavelEdicao] = useState(null);
  const [assinaturas, setAssinaturas] = useState([]);
  const [dialogoAssinaturas, setDialogoAssinaturas] = useState(false);

  // T45: assinaturas previstas do modelo PDF.
  async function carregarAssinaturas() {
    if (word) return;
    try { setAssinaturas((await executar('LISTAR_ASSINATURAS_MODELO', { idProtocolo, idModelo: modelo.id })).assinaturas || []); }
    catch (falha) { setErro(falha.message); }
  }
  useEffect(() => {
    if (word) return undefined;
    let ativo = true;
    executar('LISTAR_ASSINATURAS_MODELO', { idProtocolo, idModelo: modelo.id })
      .then((dados) => { if (ativo) setAssinaturas(dados.assinaturas || []); })
      .catch((falha) => { if (ativo) setErro(falha.message); });
    return () => { ativo = false; };
  }, [word, idProtocolo, modelo.id]);

  // Liga (ou desliga, com null) uma assinatura num espaço; retira antes a origem atual, que o back exige.
  async function ligarAssinatura(campo, idAssinatura) {
    if (!editavel || salvando) return;
    setSalvando(true);
    setErro('');
    try {
      if (idAssinatura && (campo.idVariavel != null || campo.idAtributo != null)) {
        await executar('MAPEAR_CAMPOS_MODELO_PDF', { idProtocolo, idModelo: modelo.id, campos: [{ idCampo: campo.id }], criarTodos: false });
      }
      const alteracao = { idCampo: campo.id, idAssinatura: idAssinatura || null };
      if (idAssinatura && !campo.idAssinatura) alteracao.apresentacao = { forma: 'extenso', nome: true, data: true };
      const resposta = await executar('ATUALIZAR_ESPACOS_MODELO_PDF', { idProtocolo, idModelo: modelo.id, campos: [alteracao] });
      const devolvido = (resposta.campos || []).find((item) => item.id === campo.id) || {};
      const proximos = campos.map((item) => item.id === campo.id ? { ...item, idVariavel: null, idAtributo: null,
        idAssinatura: devolvido.idAssinatura ?? (idAssinatura || null), apresentacao: devolvido.apresentacao ?? item.apresentacao } : item);
      setCampos(proximos);
      aoProtocolo((atual) => mesclarCampos(atual, modelo.id, proximos));
    } catch (falha) { setErro(falha.message); }
    finally { setSalvando(false); }
  }

  async function recarregarVariaveis() {
    const protocolo = await executar('CONSULTAR_PROTOCOLO', { idProtocolo });
    aoProtocolo(protocolo);
  }

  function salvarVariavelEditada(resposta) {
    if (resposta?.usar) {
      void recarregarVariaveis();
      return;
    }
    const id = resposta?.idVariavel || variavelEdicao?.id;
    if (!id) return;
    aoProtocolo((atual) => {
      if (!atual?.rascunho) return atual;
      const lista = atual.rascunho.variaveis || [];
      const indice = lista.findIndex((item) => item.id === id);
      if (indice < 0) return atual;
      const anterior = lista[indice];
      const atualizada = {
        ...anterior,
        ...(resposta.nome != null ? { nome: resposta.nome } : {}),
        ...(resposta.codigo != null ? { codigo: resposta.codigo } : {}),
        ...(resposta.tipo != null ? { tipo: resposta.tipo } : {}),
        ...(resposta.descricao != null ? { descricao: resposta.descricao } : {}),
        ...(resposta.definicao != null ? { definicao: resposta.definicao } : {}),
      };
      const proximas = lista.slice();
      proximas[indice] = atualizada;
      return { ...atual, rascunho: { ...atual.rascunho, variaveis: proximas } };
    });
  }

  function guardarMarcas(dados) {
    setCampos(dados?.campos || []);
    setFontesAusentes(Array.isArray(dados?.fontesAusentes) ? dados.fontesAusentes : []);
  }

  useEffect(() => {
    if (!word) return undefined;
    let ativo = true;
    executar('CONSULTAR_MARCAS_MODELO_WORD', { idProtocolo, idModelo: modelo.id })
      .then((dados) => { if (ativo) guardarMarcas(dados); })
      .catch((falha) => { if (ativo) setErro(falha.message); });
    return () => { ativo = false; };
  }, [word, idProtocolo, modelo.id, modelo.idVersao]);

  useEffect(() => {
    let ativo = true;
    executar('LISTAR_VARIAVEIS_INSTITUICAO')
      .then((dados) => {
        if (!ativo) return;
        setAtributos((dados.variaveis || []).filter((item) => item.tipo === 'V' && item.ativo));
      })
      .catch((falha) => { if (ativo) setErro(falha.message); });
    return () => { ativo = false; };
  }, [modelo.id]);

  function aplicarAlterados(alterados, base = campos) {
    const porId = new Map((alterados || []).map((item) => [item.idCampo, item]));
    return base.map((campo) => {
      const alterado = porId.get(campo.id);
      if (!alterado) return campo;
      return { ...campo, idVariavel: alterado.idVariavel, idAtributo: alterado.idAtributo };
    });
  }

  async function mapear(pedido, criarTodos = false) {
    setSalvando(true);
    setErro('');
    try {
      const operacao = word ? 'MAPEAR_MARCAS_MODELO_WORD' : 'MAPEAR_CAMPOS_MODELO_PDF';
      const resposta = await executar(operacao, { idProtocolo, idModelo: modelo.id, campos: pedido, criarTodos });
      const cria = criarTodos || pedido.some((item) => item.criar);
      if (cria) {
        const protocolo = await executar('CONSULTAR_PROTOCOLO', { idProtocolo });
        aoProtocolo(protocolo);
        const atual = protocolo.rascunho?.documentos?.find((item) => item.id === modelo.id);
        if (word) {
          guardarMarcas(await executar('CONSULTAR_MARCAS_MODELO_WORD', { idProtocolo, idModelo: modelo.id }));
        } else {
          setCampos(atual?.campos || []);
        }
      } else {
        const proximos = aplicarAlterados(resposta.campos);
        setCampos(proximos);
        aoProtocolo((atual) => mesclarCampos(atual, modelo.id, proximos));
      }
    } catch (falha) {
      setErro(falha.message);
    } finally {
      setSalvando(false);
    }
  }

  function escolher(campo, valor) {
    if (!editavel || salvando) return;
    if (!valor) { mapear([{ idCampo: campo.id }]); return; }
    if (valor.startsWith('a:')) { mapear([{ idCampo: campo.id, idAtributo: Number(valor.slice(2)) }]); return; }
    mapear([{ idCampo: campo.id, idVariavel: valor.slice(2) }]);
  }

  async function criarCampo(pedido) {
    const nome = pedido.nome?.trim() || '';
    if (!pedido.todos && !nome) return;
    const criar = pedido.codigo?.trim() ? { nome, tipo: pedido.tipo, codigo: pedido.codigo.trim() } : { nome, tipo: pedido.tipo };
    await mapear(pedido.todos ? [] : [{ idCampo: pedido.idCampo, criar }], Boolean(pedido.todos));
  }

  async function substituirArquivo(arquivo, confirmarRemocao = false) {
    setSalvando(true);
    setErro('');
    try {
      const dados = new FormData();
      dados.append('idProtocoloModelo', idProtocolo);
      dados.append('idModeloSubstituir', modelo.id);
      dados.append('tipoModelo', 'W');
      dados.append('codigoModelo', modelo.codigo);
      dados.append('arquivo', arquivo);
      if (confirmarRemocao) dados.append('confirmarRemocaoMarcas', 'true');
      await enviarArquivo(dados, () => {});
      const protocolo = await executar('CONSULTAR_PROTOCOLO', { idProtocolo });
      aoProtocolo(protocolo);
      guardarMarcas(await executar('CONSULTAR_MARCAS_MODELO_WORD', { idProtocolo, idModelo: modelo.id }));
    } catch (falha) {
      if (falha.codigo === 'MARCAS_REMOVIDAS' && !confirmarRemocao) {
        setSalvando(false);
        const aceitou = await confirmar({ titulo: t('Marcas removidas'), mensagem: falha.message, textoConfirmar: t('Remover estas marcas'), perigo: true });
        if (aceitou) await substituirArquivo(arquivo, true);
        return;
      }
      setErro(falha.message);
    } finally {
      setSalvando(false);
    }
  }

  async function abrirPrevia() {
    setSalvando(true);
    setErro('');
    try {
      const resposta = await fetch('/ArgousForms/modelo-previa', {
        method: 'POST', credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json', Accept: 'application/pdf' },
        body: JSON.stringify({ idProtocolo, idModelo: modelo.id, exemplos: {} }),
      });
      if (!resposta.ok) {
        const json = await resposta.json().catch(() => null);
        throw new Error(json?.mensagem || t('Não foi possível gerar a prévia.'));
      }
      setPrevia(URL.createObjectURL(await resposta.blob()));
    } catch (falha) {
      setErro(falha.message);
    } finally {
      setSalvando(false);
    }
  }

  useEffect(() => {
    if (!word) return undefined;
    let ativo = true;
    fetch('/ArgousForms/modelo-previa', {
      method: 'POST', credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', Accept: 'application/pdf' },
      body: JSON.stringify({ idProtocolo, idModelo: modelo.id, exemplos: {} }),
    }).then(async (resposta) => {
      if (!ativo) return;
      if (!resposta.ok) {
        const json = await resposta.json().catch(() => null);
        setErro(json?.mensagem || t('Não foi possível gerar a prévia.'));
        return;
      }
      const blob = await resposta.blob();
      if (!ativo) return;
      setPrevia((atual) => { if (atual) URL.revokeObjectURL(atual); return URL.createObjectURL(blob); });
    }).catch((falha) => { if (ativo) setErro(falha.message); });
    return () => { ativo = false; };
  }, [word, idProtocolo, modelo.id, modelo.idVersao, t]);

  useEffect(() => () => { if (previa) URL.revokeObjectURL(previa); }, [previa]);

  const campoSelecionado = campos.find((campo) => campo.id === selecionado) || null;

  return <section className="modelos-doc-editor">
    <header className="modelos-doc-topo">
      <div>
        <button type="button" className="modelos-doc-voltar" onClick={aoVoltar}>{t('Modelos de documento')}</button>
        <h2><span className="modelos-doc-selo">{word ? 'WORD' : 'PDF'}</span>{modelo.titulo}</h2>
      </div>
      <div className="modelos-doc-acoes">
        {!word && campos.some(semLigacao) && <span className="mdp-pendencia">
          {campos.filter(semLigacao).length} {campos.filter(semLigacao).length === 1 ? t('espaço sem dado') : t('espaços sem dado')}</span>}
        <fieldset className="modelos-doc-modo">
          <legend className="modelos-doc-oculto">{t('Modo do modelo')}</legend>
          <button type="button" aria-pressed={modo === 'ligar'} onClick={() => setModo('ligar')}>{t('Ligar campos')}</button>
          <button type="button" aria-pressed={modo === 'ver'} disabled={salvando} onClick={() => { setModo('ver'); if (!word) abrirPrevia(); }}>{t(word ? 'Ver PDF com valores de exemplo' : 'Ver com valores de exemplo')}</button>
        </fieldset>
        {!word && <Button variant="outlined" disabled={salvando} onClick={() => setDialogoAssinaturas(true)}>{t('Assinaturas')}{assinaturas.length ? ` (${assinaturas.length})` : ''}</Button>}
        {editavel && <Button variant="outlined" disabled={salvando} onClick={() => setGerar(true)}>{t('Gerar formulário…')}</Button>}
        {editavel && word && <Button component="label" variant="outlined" disabled={salvando}>{t('Substituir arquivo')}
          <input hidden type="file" accept=".docx,application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            onChange={(evento) => { const arquivo = evento.target.files?.[0]; evento.target.value = ''; if (arquivo) substituirArquivo(arquivo); }} />
        </Button>}
        <Button variant="contained" onClick={aoVoltar}>{t('Concluir')}</Button>
      </div>
    </header>
    {erro && <p className="modelos-doc-erro">{erro}</p>}
    {word && fontesAusentes.length > 0 && <div className="modelos-doc-fontes">
      <p>{t('Fontes não encontradas no servidor')}: {fontesAusentes.join(', ')}. {t('O PDF gerado pode sair diferente do Word. Para formulário de layout rígido, outra saída é salvar o PDF pelo Word e usar um modelo PDF.')}</p>
      {editavel && <div className="modelos-doc-fontes-acoes">
        <Button size="small" variant="contained" disabled={salvando} onClick={() => setEnvioFonte(true)}>{t('Enviar fonte')}</Button>
        <Button size="small" component="label" variant="outlined" disabled={salvando}>{t('Substituir arquivo')}
          <input hidden type="file" accept=".docx,application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            onChange={(evento) => { const arquivo = evento.target.files?.[0]; evento.target.value = ''; if (arquivo) substituirArquivo(arquivo); }} />
        </Button>
      </div>}
    </div>}
    {word ? <EditorWord campos={campos} previa={previa} modo={modo} variaveis={variaveis} atributos={atributos} editavel={editavel} salvando={salvando}
      selecionado={campoSelecionado} aoSelecionar={setSelecionado} aoEscolher={escolher} aoCriar={criarCampo} aoCriarTodos={() => criarCampo({ todos: true })} />
      : <EditorPdf modelo={modelo} idVersao={idVersao} campos={campos} variaveis={variaveis} atributos={atributos} editavel={editavel} salvando={salvando} modo={modo} previa={previa}
        idProtocolo={idProtocolo} aoCampos={setCampos} aoProtocolo={aoProtocolo} aoErro={setErro} aoSalvando={setSalvando}
        selecionado={campoSelecionado} aoSelecionar={setSelecionado} aoEscolher={escolher} aoCriar={criarCampo} aoCriarTodos={() => criarCampo({ todos: true })} aoEditarDado={setVariavelEdicao}
        assinaturas={assinaturas} aoAssinatura={ligarAssinatura} />}
    {dialogoAssinaturas && <DialogoAssinaturas idProtocolo={idProtocolo} idModelo={modelo.id} etapas={etapas || []} editavel={editavel}
      assinaturas={assinaturas} aoRecarregar={carregarAssinaturas} aoFechar={() => setDialogoAssinaturas(false)} />}
    <CampoDialogNovo campo={variavelEdicao} campos={variaveis} idProtocolo={idProtocolo} editavel={editavel} etapas={etapas || []} aberto={Boolean(variavelEdicao)}
      aoFechar={() => setVariavelEdicao(null)} aoSalvar={salvarVariavelEditada} />
    {gerar && <DialogoGerar modelo={modelo} campos={campos} word={word} variaveis={variaveis} atributos={atributos} formularios={formularios} idProtocolo={idProtocolo} etapas={etapas}
      aoFechar={() => setGerar(false)} aoProtocolo={aoProtocolo} aoFluxo={aoFluxo} aoAbrir={aoAbrirFormulario} />}
    {envioFonte && <DialogoFonte aoFechar={() => setEnvioFonte(false)} aoEnviada={async () => {
      setEnvioFonte(false);
      try { guardarMarcas(await executar('CONSULTAR_MARCAS_MODELO_WORD', { idProtocolo, idModelo: modelo.id })); }
      catch (falha) { setErro(falha.message); }
    }} />}
  </section>;
}

function camposOrdenados(campos, word) {
  if (word) return campos;
  return [...campos].sort((a, b) => a.pagina - b.pagina || a.y - b.y || a.x - b.x);
}

function ColunaEspacos({ campos, word, editavel, salvando, selecionado, aoSelecionar, aoDesenhar, desenhando, aoCriarTodos }) {
  const { t } = useI18n();
  const ordenados = camposOrdenados(campos, word);
  const faltam = ordenados.filter(semLigacao);
  const ligados = ordenados.filter((campo) => !semLigacao(campo));
  const grupo = (titulo, itens) => <div className="modelos-doc-grupo">
    <h4>{titulo} ({itens.length})</h4>
    {itens.map((campo) => <button key={campo.id} type="button" className={selecionado === campo.id ? 'selecionado' : ''}
      onClick={() => aoSelecionar(campo.id)}>
      {word && <em>{campo.tipo || 'T'}</em>}
      <strong>{nomeEspaco(campo)}</strong>
      <small>{word ? t(TIPOS_MARCA[campo.tipo] || 'Marca') : `${t('Página')} ${campo.pagina}`}</small>
    </button>)}
  </div>;
  return <aside className="modelos-doc-coluna">
    <h3>{t(word ? 'Marcas encontradas' : 'Espaços a preencher')}</h3>
    <p>{word
      ? `${campos.length} ${t('marcas, na ordem em que aparecem no texto.')}`
      : `${campos.length} ${t('encontrados. Cada espaço precisa de um campo antes de publicar.')}`}</p>
    {editavel && faltam.length > 0 && <Button size="small" variant="outlined" disabled={salvando} onClick={aoCriarTodos}>{t('Criar todos os que faltam')} ({faltam.length})</Button>}
    {editavel && !word && <Button size="small" variant={desenhando ? 'contained' : 'outlined'} disabled={salvando} onClick={aoDesenhar}>{t('Desenhar espaço na página')}</Button>}
    {word && <p className="modelos-doc-tipos"><span>M</span> {t('mala direta')} <span>C</span> {t('controle de conteúdo')} <span>T</span> {t('marcador no texto')}</p>}
    {grupo(t('Sem campo'), faltam)}
    {grupo(t('Ligados'), ligados)}
  </aside>;
}

function InspetorEspaco({ campo, word, variaveis, atributos, editavel, salvando, aoEscolher, aoCriar, aoIgnorar, aoApresentacao }) {
  const { t } = useI18n();
  const ligado = campo ? valorLigacao(campo) : '';
  const [origem, setOrigem] = useState(ligado.startsWith('a:') ? 'instituicao' : 'existe');
  const [nome, setNome] = useState(campo ? nomeEspaco(campo) : '');
  const [codigo, setCodigo] = useState('');
  const [tipo, setTipo] = useState(campo ? tipoSugerido(campo, word) : 'S');
  if (!campo) return <aside className="modelos-doc-inspetor"><p>{t('Selecione um espaço.')}</p></aside>;
  const estilo = apresentacaoCampo(campo);
  const parecidos = nome.trim().length >= 3 ? variaveis.filter((item) => item.nome.toLocaleLowerCase().includes(nome.trim().toLocaleLowerCase())).slice(0, 3) : [];
  return <aside className="modelos-doc-inspetor">
    <h3>{t(word ? 'Marca selecionada' : 'Espaço selecionado')}</h3>
    <strong>{nomeEspaco(campo)}</strong>
    <p>{word ? t(TIPOS_MARCA[campo.tipo] || 'Marca') : `${campo.campoPdf ? t('Campo do PDF') : t('Desenhado')} · ${t('Página')} ${campo.pagina}`}</p>
    <span className="modelos-doc-estado">{semLigacao(campo) ? t('Sem campo') : t('Ligado')}</span>
    <h4>{t('Preencher com')}</h4>
    <RadioGroup value={origem} onChange={(evento) => setOrigem(evento.target.value)}>
      <FormControlLabel value="existe" control={<Radio size="small" disabled={!editavel} />} label={t('Um campo que já existe')} />
      <FormControlLabel value="novo" control={<Radio size="small" disabled={!editavel} />} label={t('Um campo novo')} />
      <FormControlLabel value="instituicao" control={<Radio size="small" disabled={!editavel} />} label={t('Um dado da instituição')} />
    </RadioGroup>
    {origem === 'existe' && <TextField select size="small" label={t('Campo')} value={ligado.startsWith('v:') ? ligado : ''} disabled={!editavel || salvando} fullWidth
      onChange={(evento) => aoEscolher(campo, evento.target.value)}>
      <MenuItem value="">{t('Sem campo')}</MenuItem>
      {variaveis.map((item) => <MenuItem key={item.id} value={`v:${item.id}`}>{item.nome}</MenuItem>)}
    </TextField>}
    {origem === 'novo' && <>
      <TextField size="small" label={t('Nome')} value={nome} disabled={!editavel || salvando} fullWidth onChange={(evento) => setNome(evento.target.value)} />
      <TextField size="small" label={t('Código')} value={codigo} disabled={!editavel || salvando} fullWidth onChange={(evento) => setCodigo(evento.target.value)} />
      <TextField select size="small" label={t('Tipo')} value={tipo} disabled={!editavel || salvando} fullWidth onChange={(evento) => setTipo(evento.target.value)}>
        {TIPOS_CAMPO.map(([valor, rotulo]) => <MenuItem key={valor} value={valor}>{t(rotulo)}</MenuItem>)}
      </TextField>
      {parecidos.length > 0 && <div className="modelos-doc-parecidos"><small>{t('Já existe um campo parecido.')}</small>
        {parecidos.map((item) => <button key={item.id} type="button" disabled={!editavel || salvando} onClick={() => aoEscolher(campo, `v:${item.id}`)}>{item.nome}</button>)}
      </div>}
      <Button size="small" variant="contained" disabled={!editavel || salvando || !nome.trim()} onClick={() => aoCriar({ idCampo: campo.id, nome, tipo, codigo })}>{t('Criar e ligar')}</Button>
    </>}
    {origem === 'instituicao' && <TextField select size="small" label={t('Dado da instituição')} value={ligado.startsWith('a:') ? ligado : ''} disabled={!editavel || salvando} fullWidth
      onChange={(evento) => aoEscolher(campo, evento.target.value)}>
      <MenuItem value="">{t('Sem campo')}</MenuItem>
      {atributos.map((item) => <MenuItem key={item.idAtributo} value={`a:${item.idAtributo}`}>{item.nome || item.codigo}</MenuItem>)}
    </TextField>}
    {!word && campo.campoPdf && <p>{t('Campo do PDF: usa a fonte e o tamanho definidos no próprio PDF.')}</p>}
    {!word && !campo.campoPdf && <div className="modelos-doc-texto">
      <h4>{t('Aparência do texto')}</h4>
      <TextField select size="small" label={t('Fonte')} value={estilo.fonte} disabled={!editavel || salvando}
        onChange={(evento) => aoApresentacao('fonte', evento.target.value)}>
        <MenuItem value="HELVETICA">Helvetica</MenuItem>
        <MenuItem value="TIMES">Times</MenuItem>
        <MenuItem value="COURIER">Courier</MenuItem>
      </TextField>
      <TextField size="small" type="number" label={t('Tamanho (pt)')} value={estilo.tamanho} disabled={!editavel || salvando}
        inputProps={{ min: 4, max: 72, step: 0.5 }}
        onChange={(evento) => { const tamanho = Number(evento.target.value); if (tamanho >= 4 && tamanho <= 72) aoApresentacao('tamanho', tamanho); }} />
      <label className="modelos-doc-cor">{t('Cor')}<input type="color" value={estilo.cor || '#000000'} disabled={!editavel || salvando}
        onChange={(evento) => aoApresentacao('cor', evento.target.value)} /></label>
      <div>
        {[['negrito', 'Negrito', Bold], ['italico', 'Itálico', Italic], ['sublinhado', 'Sublinhado', Underline]].map(([chave, rotulo, Icone]) =>
          <button key={chave} type="button" aria-pressed={!!estilo[chave]} aria-label={t(rotulo)} disabled={!editavel || salvando}
            onClick={() => aoApresentacao(chave, !estilo[chave])}><Icone size={16} /></button>)}
      </div>
    </div>}
    {!word && !campo.campoPdf && editavel && <Button size="small" color="error" disabled={salvando} onClick={() => aoIgnorar(campo)}>{t('Ignorar este espaço')}</Button>}
    {word && <>
      <p>{t('No Word, use um campo de mala direta, um controle de conteúdo ou um marcador digitado, como {{nome}}.')}</p>
      <p>{t('No processo, o Word é preenchido e convertido em PDF no servidor. O documento emitido é só o PDF.')}</p>
    </>}
  </aside>;
}

function EditorWord({ campos, previa, modo, variaveis, atributos, editavel, salvando, selecionado, aoSelecionar, aoEscolher, aoCriar, aoCriarTodos }) {
  const { t } = useI18n();
  return <div className={`modelos-doc-grade${modo === 'ver' ? ' previa' : ''}`}>
    {modo === 'ligar' && <ColunaEspacos campos={campos} word editavel={editavel} salvando={salvando} selecionado={selecionado?.id}
      aoSelecionar={(id) => aoSelecionar(campos.find((campo) => campo.id === id) ? id : null)} aoCriarTodos={aoCriarTodos} />}
    <div className="modelos-doc-centro">
      {previa ? <iframe className="modelos-doc-previa" src={previa} title={t('Prévia do PDF')} />
        : <p>{t('Gerando a prévia em PDF…')}</p>}
    </div>
    {modo === 'ligar' && <InspetorEspaco key={selecionado?.id || 'vazio'} campo={selecionado} word variaveis={variaveis} atributos={atributos}
      editavel={editavel} salvando={salvando} aoEscolher={aoEscolher} aoCriar={aoCriar} />}
  </div>;
}

function EditorPdf({ modelo, idVersao, campos, variaveis, atributos, editavel, salvando, modo, previa, idProtocolo, aoCampos, aoProtocolo, aoErro, aoSalvando, selecionado: _selecionado, aoSelecionar, aoEscolher, aoCriar, aoCriarTodos, aoEditarDado, assinaturas = [], aoAssinatura }) {
  const { t } = useI18n();
  const canvas = useRef(null);
  const pdf = useRef(null);
  const desenho = useRef(null);
  const [pagina, setPagina] = useState(1);
  const [total, setTotal] = useState(0);
  // 25/12: zoom da página para desenhar espaços com precisão (100% = página ajustada à largura padrão).
  const [zoom, setZoom] = useState(1);
  const [tamanho, setTamanho] = useState(null);
  const [armar, setArmar] = useState(false);
  const [traco, setTraco] = useState(null);
  const [carregando, setCarregando] = useState(true);
  const camposRef = useRef(campos);
  const ocupado = useRef(false);
  const caixaSelecao = useRef(null);
  const teclasPendentes = useRef(null);
  const teclasBase = useRef(null);
  const teclasTimer = useRef(null);
  const [selecionados, setSelecionados] = useState([]);
  const [retanguloSelecao, setRetanguloSelecao] = useState(null);
  useEffect(() => { camposRef.current = campos; }, [campos]);
  useEffect(() => {
    // oxlint-disable-next-line react/react-compiler
    setSelecionados((atual) => atual.filter((id) => campos.some((campo) => campo.id === id)));
  }, [campos]);

  const limitesPagina = tamanho ? { largura: tamanho.largura, altura: tamanho.altura } : null;

  function sincronizarSelecao(ids) {
    setSelecionados(ids);
    const primeiro = ids[0] ? camposRef.current.find((campo) => campo.id === ids[0]) : null;
    aoSelecionar(primeiro?.id || null);
  }

  function clicarSelecao(id, shift) {
    if (!id) return;
    if (shift) {
      setSelecionados((atual) => {
        const proximo = atual.includes(id) ? atual.filter((item) => item !== id) : [...atual, id];
        aoSelecionar(proximo[0] || null);
        return proximo;
      });
      return;
    }
    sincronizarSelecao([id]);
  }

  useEffect(() => {
    let cancelado = false;
    const url = `/ArgousForms/arquivo-conteudo?idArquivo=${encodeURIComponent(modelo.idArquivo)}&idArquivoVersao=${encodeURIComponent(modelo.idArquivoVersao)}&modo=visualizar`;
    fetch(url, { credentials: 'same-origin' })
      .then(async (resposta) => {
        if (!resposta.ok) throw new Error(t('Não foi possível abrir o PDF do modelo.'));
        return openPdf(await resposta.arrayBuffer());
      })
      .then((documento) => {
        if (cancelado) { documento.destroy(); return; }
        pdf.current = documento;
        setTotal(documento.numPages);
      })
      .catch((falha) => { if (!cancelado) { aoErro(falha.message); setCarregando(false); } });
    return () => {
      cancelado = true;
      if (pdf.current) { pdf.current.destroy(); pdf.current = null; }
    };
  }, [modelo.idArquivo, modelo.idArquivoVersao, t, aoErro]);

  useEffect(() => {
    if (!pdf.current || !canvas.current || !total || modo === 'ver') return undefined;
    let cancelado = false;
    let tarefa;
    setCarregando(true);
    pdf.current.getPage(pagina).then(async (paginaPdf) => {
      if (cancelado) return;
      const base = paginaPdf.getViewport({ scale: 1 });
      const escala = Math.min(1.4, 720 / base.width) * zoom;
      const viewport = paginaPdf.getViewport({ scale: escala });
      const elemento = canvas.current;
      elemento.width = Math.ceil(viewport.width);
      elemento.height = Math.ceil(viewport.height);
      setTamanho({ largura: base.width, altura: base.height, escala });
      tarefa = paginaPdf.render({ canvas: elemento, canvasContext: elemento.getContext('2d'), viewport });
      await tarefa.promise;
      if (!cancelado) setCarregando(false);
    }).catch((falha) => {
      if (!cancelado && falha?.name !== 'RenderingCancelledException') { aoErro(falha.message); setCarregando(false); }
    });
    return () => { cancelado = true; tarefa?.cancel(); };
  }, [pagina, total, aoErro, modo, zoom]);

  async function gravar(proximos, baseAntes = null) {
    if (ocupado.current) return;
    const antes = baseAntes ?? camposRef.current;
    const selecaoIds = [...selecionados];
    const selecaoAntes = selecaoIds.map((id) => assinaturaCampoPdf(proximos.find((item) => item.id === id))).filter(Boolean);
    ocupado.current = true;
    aoSalvando(true);
    aoErro('');
    try {
      if (!precisaGravacaoCompleta(antes, proximos)) {
        const alteracoes = montarAlteracoesEspacos(antes, proximos);
        if (!alteracoes.length) {
          aoCampos(proximos);
          return;
        }
        const resposta = await executar('ATUALIZAR_ESPACOS_MODELO_PDF', { idProtocolo, idModelo: modelo.id, campos: alteracoes });
        const novos = mesclarEspacosAtualizados(proximos, resposta.campos);
        aoCampos(novos);
        aoProtocolo((estado) => mesclarCampos(estado, modelo.id, novos));
        if (selecaoIds.length) sincronizarSelecao(selecaoIds.filter((id) => novos.some((item) => item.id === id)));
        return;
      }
      // Inclusão ou exclusão de um único espaço desenhado: operação pontual (contrato do T35), sem regravar a lista.
      const semId = proximos.filter((item) => !item.id);
      const removidos = antes.filter((ant) => ant.id && !proximos.some((item) => item.id === ant.id));
      const chaves = { idProtocolo, idVersao, idModelo: modelo.id, idModeloVersao: modelo.idVersao };
      const soEsse = !montarAlteracoesEspacos(antes, proximos.filter((item) => item.id)).length;
      if (idVersao && modelo.idVersao && soEsse && semId.length === 1 && !removidos.length && !semId[0].campoPdf) {
        const { pagina: pg, x, y, largura, altura, apresentacao, idVariavel, idAtributo } = semId[0];
        const campo = { pagina: pg, x, y, largura, altura, apresentacao };
        if (idVariavel) campo.idVariavel = idVariavel;
        else if (idAtributo) campo.idAtributo = idAtributo;
        const resposta = await executar('INCLUIR_ESPACO_PDF', { ...chaves, campo });
        const novos = proximos.map((item) => item === semId[0] ? resposta.campo : item);
        aoCampos(novos);
        aoProtocolo((estado) => mesclarCampos(estado, modelo.id, novos));
        sincronizarSelecao([resposta.campo.id]);
        return;
      }
      if (idVersao && modelo.idVersao && soEsse && !semId.length && removidos.length === 1 && !removidos[0].campoPdf) {
        await executar('EXCLUIR_ESPACO_PDF', { ...chaves, idCampo: removidos[0].id });
        aoCampos(proximos);
        aoProtocolo((estado) => mesclarCampos(estado, modelo.id, proximos));
        return;
      }
      const campoNovo = proximos.find((item) => !antes.some((ant) => ant.id && ant.id === item.id));
      const assinaturaNovo = campoNovo ? assinaturaCampoPdf(campoNovo) : null;
      const protocolo = await executar('SALVAR_CAMPOS_MODELO_PDF', { idProtocolo, idModelo: modelo.id, campos: payloadPdf(proximos) });
      const atual = protocolo.rascunho?.documentos?.find((item) => item.id === modelo.id);
      const novos = Array.isArray(atual?.campos) ? atual.campos : null;
      if (!novos) throw new Error(t('O espaço foi gravado, mas a lista não voltou do servidor. Atualize a página.'));
      aoCampos(novos);
      aoProtocolo((estado) => mesclarCampos(estado, modelo.id, novos));
      if (assinaturaNovo) {
        const criado = novos.find((item) => assinaturaCampoPdf(item) === assinaturaNovo);
        if (criado) sincronizarSelecao([criado.id]);
      } else if (selecaoAntes.length) {
        const chaves = new Set(selecaoAntes);
        const ids = novos.filter((item) => chaves.has(assinaturaCampoPdf(item))).map((item) => item.id);
        if (ids.length) sincronizarSelecao(ids);
      }
    } catch (falha) {
      aoErro(falha.message);
      aoCampos(camposRef.current);
    } finally {
      ocupado.current = false;
      aoSalvando(false);
    }
  }

  function ponto(evento, limite) {
    const x = (evento.clientX - limite.left) / limite.width * tamanho.largura;
    const y = (evento.clientY - limite.top) / limite.height * tamanho.altura;
    return { x, y };
  }

  function iniciarDesenho(evento) {
    if (!armar || !editavel || salvando || ocupado.current || carregando) return;
    if (!tamanho) { aoErro(t('Aguarde o PDF da página carregar para desenhar.')); return; }
    evento.preventDefault();
    evento.stopPropagation();
    const limite = evento.currentTarget.getBoundingClientRect();
    const inicio = ponto(evento, limite);
    desenho.current = { limite, inicio, atual: inicio };
    const mover = (atual) => {
      if (!desenho.current?.inicio) return;
      desenho.current.atual = ponto(atual, desenho.current.limite);
      const x = Math.min(desenho.current.inicio.x, desenho.current.atual.x);
      const y = Math.min(desenho.current.inicio.y, desenho.current.atual.y);
      setTraco({ x, y, largura: Math.abs(desenho.current.atual.x - desenho.current.inicio.x), altura: Math.abs(desenho.current.atual.y - desenho.current.inicio.y) });
    };
    const soltar = async () => {
      window.removeEventListener('pointermove', mover);
      window.removeEventListener('pointerup', soltar);
      setTraco(null);
      const gesto = desenho.current;
      desenho.current = null;
      if (!gesto?.inicio) return;
      const x = arredondar(Math.min(gesto.inicio.x, gesto.atual.x));
      const y = arredondar(Math.min(gesto.inicio.y, gesto.atual.y));
      const largura = arredondar(Math.abs(gesto.atual.x - gesto.inicio.x));
      const altura = arredondar(Math.abs(gesto.atual.y - gesto.inicio.y));
      if (largura < 8 || altura < 8) {
        aoErro(t('Arraste um retângulo um pouco maior (mínimo ~3 mm).'));
        return;
      }
      setArmar(false);
      await gravar([...camposRef.current, {
        idVariavel: null, idAtributo: null, pagina, x, y, largura, altura, campoPdf: null,
        apresentacao: { alinhamento: 'E', vertical: 'B' },
      }]);
    };
    window.addEventListener('pointermove', mover);
    window.addEventListener('pointerup', soltar);
  }

  function iniciarCaixaSelecao(evento) {
    if (!editavel || salvando || ocupado.current || armar || !tamanho) return;
    const limite = evento.currentTarget.getBoundingClientRect();
  evento.preventDefault();
    const inicio = ponto(evento, limite);
    caixaSelecao.current = { limite, inicio, shift: evento.shiftKey };
    const mover = (atual) => {
      const fim = ponto(atual, caixaSelecao.current.limite);
      const x = Math.min(caixaSelecao.current.inicio.x, fim.x);
      const y = Math.min(caixaSelecao.current.inicio.y, fim.y);
      const largura = Math.abs(fim.x - caixaSelecao.current.inicio.x);
      const altura = Math.abs(fim.y - caixaSelecao.current.inicio.y);
      setRetanguloSelecao({ x, y, largura, altura });
    };
    const soltar = (atual) => {
      window.removeEventListener('pointermove', mover);
      window.removeEventListener('pointerup', soltar);
      setRetanguloSelecao(null);
      const caixa = caixaSelecao.current;
      caixaSelecao.current = null;
      if (!caixa) return;
      const fim = ponto(atual, caixa.limite);
      const x1 = Math.min(caixa.inicio.x, fim.x);
      const y1 = Math.min(caixa.inicio.y, fim.y);
      const x2 = Math.max(caixa.inicio.x, fim.x);
      const y2 = Math.max(caixa.inicio.y, fim.y);
      if (x2 - x1 < 4 && y2 - y1 < 4) {
        if (!caixa.shift) sincronizarSelecao([]);
        return;
      }
      const ids = camposRef.current.filter((campo) => Number(campo.pagina) === pagina
        && campo.x < x2 && campo.x + campo.largura > x1 && campo.y < y2 && campo.y + campo.altura > y1).map((campo) => campo.id);
      if (!ids.length) {
        if (!caixa.shift) sincronizarSelecao([]);
        return;
      }
      if (caixa.shift) {
        setSelecionados((atual) => {
          const conjunto = new Set(atual);
          ids.forEach((id) => conjunto.add(id));
          const proximo = [...conjunto];
          aoSelecionar(proximo[0] || null);
          return proximo;
        });
      } else sincronizarSelecao(ids);
    };
    window.addEventListener('pointermove', mover);
    window.addEventListener('pointerup', soltar);
  }

  function iniciarAjuste(evento, campo, tipo) {
    if (armar) return;
    if (evento.shiftKey && tipo === 'mover') {
      evento.stopPropagation();
      clicarSelecao(campo.id, true);
      return;
    }
    let grupo = selecionados.includes(campo.id) && selecionados.length ? [...selecionados] : [campo.id];
    if (!selecionados.includes(campo.id)) sincronizarSelecao([campo.id]);
    if (!editavel || salvando || ocupado.current || campo.campoPdf || !tamanho) return;
    if (tipo === 'redimensionar') grupo = [campo.id];
    evento.stopPropagation();
    evento.preventDefault();
    const limite = evento.currentTarget.closest('.modelos-doc-pagina').getBoundingClientRect();
    const origens = new Map(grupo.map((id) => {
      const item = camposRef.current.find((campoAtual) => campoAtual.id === id);
      return [id, item];
    }));
    const snapshotGravar = camposRef.current;
    const gesto = { ids: grupo, tipo, inicioX: evento.clientX, inicioY: evento.clientY, origens, alterou: false, snapshotGravar,
      fatorX: tamanho.largura / limite.width, fatorY: tamanho.altura / limite.height };
    desenho.current = gesto;
    const mover = (atual) => {
      const dx = (atual.clientX - gesto.inicioX) * gesto.fatorX;
      const dy = (atual.clientY - gesto.inicioY) * gesto.fatorY;
      if (gesto.tipo === 'redimensionar') {
        if (Math.abs(dx) > 0.2 || Math.abs(dy) > 0.2) gesto.alterou = true;
      } else if (Math.abs(dx) > 0.2 || Math.abs(dy) > 0.2) gesto.alterou = true;
      aoCampos((anteriores) => {
        const proximos = anteriores.map((item) => {
          const origem = gesto.origens.get(item.id);
          if (!origem) return item;
          if (gesto.tipo === 'redimensionar') {
            return { ...item,
              largura: arredondar(limitar(Number(origem.largura) + dx, 8, tamanho.largura - Number(item.x))),
              altura: arredondar(limitar(Number(origem.altura) + dy, 8, tamanho.altura - Number(item.y))) };
          }
          return { ...item,
            x: arredondar(limitar(Number(origem.x) + dx, 0, tamanho.largura - Number(item.largura))),
            y: arredondar(limitar(Number(origem.y) + dy, 0, tamanho.altura - Number(item.altura))) };
        });
        camposRef.current = proximos;
        return proximos;
      });
    };
    const soltar = async () => {
      window.removeEventListener('pointermove', mover);
      window.removeEventListener('pointerup', soltar);
      const alterou = gesto.alterou;
      desenho.current = null;
      if (alterou) await gravar(camposRef.current, gesto.snapshotGravar);
    };
    window.addEventListener('pointermove', mover);
    window.addEventListener('pointerup', soltar);
  }

  async function apresentar(chave, valor) {
    const ids = new Set(selecionados.filter((id) => {
      const campoAtual = camposRef.current.find((item) => item.id === id);
      return campoAtual && !campoAtual.campoPdf;
    }));
    if (!ids.size) return;
    await gravar(camposRef.current.map((item) => ids.has(item.id)
      ? { ...item, apresentacao: { ...item.apresentacao, [chave]: valor } } : item));
  }

  // T38: altera a apresentação de um espaço só (o que aparece aqui).
  async function apresentarEspaco(campoId, alteracoes) {
    await gravar(camposRef.current.map((item) => item.id === campoId
      ? { ...item, apresentacao: { ...item.apresentacao, ...alteracoes } } : item));
  }

  async function organizar(acao) {
    if (!limitesPagina || selecionados.length < 2) return;
    let proximos = camposRef.current;
    if (acao === 'esquerda') proximos = alinharCampos(proximos, selecionados, 'esquerda', limitesPagina);
    else if (acao === 'direita') proximos = alinharCampos(proximos, selecionados, 'direita', limitesPagina);
    else if (acao === 'topo') proximos = alinharCampos(proximos, selecionados, 'topo', limitesPagina);
    else if (acao === 'baixo') proximos = alinharCampos(proximos, selecionados, 'baixo', limitesPagina);
    else if (acao === 'largura') proximos = igualarCampos(proximos, selecionados, 'largura', limitesPagina);
    else if (acao === 'altura') proximos = igualarCampos(proximos, selecionados, 'altura', limitesPagina);
    else if (acao === 'distribuir-h') proximos = distribuirCampos(proximos, selecionados, 'horizontal', limitesPagina);
    else if (acao === 'distribuir-v') proximos = distribuirCampos(proximos, selecionados, 'vertical', limitesPagina);
    if (proximos === camposRef.current) return;
    await gravar(proximos);
  }

  async function alterarGeometria(campoId, alteracoes) {
    if (!limitesPagina || !campoId) return;
    const proximos = camposRef.current.map((item) => {
      if (item.id !== campoId) return item;
      const x = alteracoes.x ?? item.x;
      const y = alteracoes.y ?? item.y;
      const largura = alteracoes.largura ?? item.largura;
      const altura = alteracoes.altura ?? item.altura;
      return { ...item,
        x: arredondar(limitar(x, 0, limitesPagina.largura - largura)),
        y: arredondar(limitar(y, 0, limitesPagina.altura - altura)),
        largura: arredondar(limitar(largura, 8, limitesPagina.largura - x)),
        altura: arredondar(limitar(altura, 8, limitesPagina.altura - y)) };
    });
    await gravar(proximos);
  }

  useEffect(() => {
    if (modo === 'ver') return undefined;
    function gravarTeclas() {
      if (teclasPendentes.current) {
        gravar(teclasPendentes.current, teclasBase.current);
        teclasPendentes.current = null;
        teclasBase.current = null;
      }
      clearTimeout(teclasTimer.current);
    }
    function aoTecla(evento) {
      if (evento.target.closest('input, textarea, select, [role="combobox"]')) return;
      if (evento.key === 'Escape') {
        if (armar) setArmar(false);
        else sincronizarSelecao([]);
        return;
      }
      if ((evento.key === 'r' || evento.key === 'R') && editavel && !salvando && !carregando) {
        evento.preventDefault();
        setArmar((atual) => !atual);
        return;
      }
      if (!['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].includes(evento.key)) return;
      if (!selecionados.length || !limitesPagina || !editavel || salvando || ocupado.current) return;
      evento.preventDefault();
      const passo = (evento.shiftKey ? 5 : 0.5) * MM_PARA_PT;
      if (!teclasBase.current) teclasBase.current = camposRef.current;
      const movidos = moverCamposComSetas(camposRef.current, selecionados, evento.key, limitesPagina, passo);
      if (movidos === camposRef.current) return;
      camposRef.current = movidos;
      teclasPendentes.current = movidos;
      aoCampos(movidos);
      clearTimeout(teclasTimer.current);
      teclasTimer.current = setTimeout(gravarTeclas, 350);
    }
    function aoSoltar(evento) {
      if (['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].includes(evento.key)) gravarTeclas();
    }
    window.addEventListener('keydown', aoTecla);
    window.addEventListener('keyup', aoSoltar);
    return () => {
      window.removeEventListener('keydown', aoTecla);
      window.removeEventListener('keyup', aoSoltar);
      gravarTeclas();
    };
  // oxlint-disable-next-line react-hooks/exhaustive-deps -- teclas usam refs e gravar estável no fluxo do editor.
  }, [modo, armar, editavel, salvando, selecionados, tamanho, pagina]);

  async function excluir(campo) {
    if (!campo || campo.campoPdf) return;
    const aceitou = await confirmar({ titulo: t('Remover este espaço?'), mensagem: t('O espaço sai do modelo; aquele ponto do documento fica em branco.'), textoConfirmar: t('Remover'), perigo: true });
    if (aceitou) {
      sincronizarSelecao([]);
      await gravar(campos.filter((item) => item.id !== campo.id));
    }
  }

  const ordem = new Map(camposOrdenados(campos, false).map((campo, indice) => [campo.id, indice + 1]));
  const estiloBarra = estiloCombinado(campos, selecionados);

  if (modo === 'ver') return <div className="mdp-previa">
    {previa ? <iframe className="modelos-doc-previa" src={previa} title={t('Prévia do PDF')} /> : <p>{t('Gerando a prévia em PDF…')}</p>}
  </div>;

  return <div className="mdp">
    <BarraEspacos estilo={estiloBarra} editavel={editavel} salvando={salvando || carregando} desenhando={armar}
      quantidade={selecionados.length} aoDesenhar={() => setArmar((atual) => !atual)} aoApresentacao={apresentar} aoOrganizar={organizar} />
    <div className="mdp-corpo">
      <ColunaEspacosPdf campos={campos} ordem={ordem} variaveis={variaveis} atributos={atributos} assinaturas={assinaturas} editavel={editavel} salvando={salvando || carregando}
        selecionados={selecionados} aoCriarTodos={aoCriarTodos}
        aoSelecionar={(id, shift) => {
          clicarSelecao(id, shift);
          const campoAtual = campos.find((item) => item.id === id);
          if (campoAtual) setPagina(Number(campoAtual.pagina) || 1);
        }} />
      <div className="mdp-centro">
        <div className="mdp-paginas">
          {total > 1 && <>
            <button type="button" disabled={pagina <= 1} onClick={() => setPagina(pagina - 1)} aria-label={t('Página anterior')}><ChevronLeft size={16} /></button>
            <span>{t('Página')} {pagina} {t('de')} {total}</span>
            <button type="button" disabled={pagina >= total} onClick={() => setPagina(pagina + 1)} aria-label={t('Próxima página')}><ChevronRight size={16} /></button>
            <span className="mdp-sep" />
          </>}
          <button type="button" disabled={zoom <= ZOOMS[0]} onClick={() => setZoom(ZOOMS[Math.max(0, ZOOMS.indexOf(zoom) - 1)])}
            aria-label={t('Diminuir zoom')} title={t('Diminuir zoom')}><ZoomOut size={16} /></button>
          <select className="mdp-zoom" aria-label={t('Zoom')} value={zoom} onChange={(evento) => setZoom(Number(evento.target.value))}>
            {ZOOMS.map((nivel) => <option key={nivel} value={nivel}>{Math.round(nivel * 100)}%</option>)}
          </select>
          <button type="button" disabled={zoom >= ZOOMS[ZOOMS.length - 1]} onClick={() => setZoom(ZOOMS[Math.min(ZOOMS.length - 1, ZOOMS.indexOf(zoom) + 1)])}
            aria-label={t('Aumentar zoom')} title={t('Aumentar zoom')}><ZoomIn size={16} /></button>
        </div>
        <div className="mdp-rolagem">
          <div className={`modelos-doc-pagina mdp-pagina${armar ? ' desenhando' : ''}`} style={{ width: tamanho ? tamanho.largura * tamanho.escala : undefined }}>
            <canvas ref={canvas} />
            {editavel && !armar && <div className="modelos-doc-superficie mdp-superficie-selecao" onPointerDown={iniciarCaixaSelecao} />}
            {armar && <div className="modelos-doc-superficie" onPointerDown={iniciarDesenho} />}
            {retanguloSelecao && tamanho && <div className="mdp-caixa-selecao" style={{
              left: retanguloSelecao.x * tamanho.escala, top: retanguloSelecao.y * tamanho.escala,
              width: retanguloSelecao.largura * tamanho.escala, height: retanguloSelecao.altura * tamanho.escala,
            }} />}
            {traco && tamanho && <div className="mdp-espaco pendente" style={{ left: traco.x * tamanho.escala, top: traco.y * tamanho.escala, width: traco.largura * tamanho.escala, height: traco.altura * tamanho.escala }} />}
            {tamanho && campos.filter((campo) => Number(campo.pagina) === pagina).map((campo) => {
              const estilo = {
                left: Number(campo.x) * tamanho.escala, top: Number(campo.y) * tamanho.escala,
                width: Number(campo.largura) * tamanho.escala, height: Number(campo.altura) * tamanho.escala,
              };
              const pendente = semLigacao(campo);
              const marcado = selecionados.includes(campo.id);
              const referencia = selecionados[0] === campo.id;
              return <div key={campo.id || `${campo.x}-${campo.y}`} className={`mdp-espaco${pendente ? ' pendente' : ' pronto'}${marcado ? ' selecionado' : ''}${referencia ? ' referencia' : ''}${campo.campoPdf ? ' nativo' : ''}`}
                style={estilo} onPointerDown={(evento) => iniciarAjuste(evento, campo, 'mover')}
                title={pendente ? t('Escolha o dado deste espaço') : nomeDado(campo, variaveis, atributos, assinaturas)}>
                <em>{ordem.get(campo.id)}</em>
                {referencia && selecionados.length > 0 && <small className="mdp-espaco-ref">{t('1º selecionado · referência')}</small>}
                <span>{pendente ? `⚠ ${t('Escolha o dado')}` : (marcaDoCampo(campo) ? rotuloMarca(campo, variaveis) : nomeDado(campo, variaveis, atributos, assinaturas))}</span>
                {campo.apresentacao?.fundo === 'O' && <b className="mdp-espaco-opaco">{t('Opaco')}</b>}
                {marcado && !campo.campoPdf && editavel && <>
                  <i className="mdp-alca no" aria-hidden="true" /><i className="mdp-alca ne" aria-hidden="true" /><i className="mdp-alca so" aria-hidden="true" />
                  <button type="button" className="mdp-alca se" aria-label={t('Redimensionar')}
                    onPointerDown={(evento) => iniciarAjuste(evento, campo, 'redimensionar')} />
                </>}
              </div>;
            })}
          </div>
        </div>
      </div>
      <InspetorEspacoPdf key={selecionados[0] || 'vazio'} campo={campos.find((item) => item.id === selecionados[0]) || null}
        numero={selecionados[0] ? ordem.get(selecionados[0]) : null}
        variaveis={variaveis} atributos={atributos} editavel={editavel} salvando={salvando}
        aoEscolher={aoEscolher} aoCriar={aoCriar} aoIgnorar={excluir} aoAlterarGeometria={alterarGeometria} aoEditarDado={aoEditarDado}
        aoApresentacaoEspaco={apresentarEspaco} assinaturas={assinaturas} aoAssinatura={aoAssinatura} />
    </div>
  </div>;
}

const PT_MM = 25.4 / 72;
const ZOOMS = [0.5, 0.75, 1, 1.25, 1.5, 2, 3, 4];

function nomeDado(campo, variaveis, atributos, assinaturas = []) {
  if (campo.idAssinatura) return `Assinatura · ${assinaturas.find((item) => item.idAssinatura === campo.idAssinatura)?.rotulo || ''}`;
  if (campo.idVariavel) return variaveis.find((item) => item.id === campo.idVariavel)?.nome || nomeEspaco(campo);
  if (campo.idAtributo != null) {
    const atributo = atributos.find((item) => item.idAtributo === campo.idAtributo);
    return atributo?.nome || atributo?.codigo || nomeEspaco(campo);
  }
  return '';
}

// T22 (16/12): barra no topo. Vale para os espaços selecionados; organizar exige 2 ou mais.
function BarraEspacos({ estilo, editavel, salvando, desenhando, quantidade, aoDesenhar, aoApresentacao, aoOrganizar }) {
  const { t } = useI18n();
  const texto = Boolean(estilo) && editavel && !salvando;
  const organizar = quantidade >= 2 && editavel && !salvando;
  const distribuir = quantidade >= 3 && editavel && !salvando;
  const botao = (rotulo, Icone, ativo, aoClicar, habilitado) => <button key={rotulo} type="button" title={t(rotulo)} aria-label={t(rotulo)}
    aria-pressed={ativo} disabled={!habilitado} onClick={aoClicar}><Icone size={16} /></button>;
  const valor = (chave) => (estilo && estilo[chave] !== undefined ? estilo[chave] : '');
  const numero = (chave, padrao) => {
    const item = valor(chave);
    return item === '' ? '' : item ?? padrao;
  };
  return <div role="toolbar" aria-label={t('Ferramentas dos espaços')} className="mdp-barra">
    {editavel && <button type="button" className={`mdp-desenhar${desenhando ? ' ativo' : ''}`} disabled={salvando} onClick={aoDesenhar}>
      <SquareDashed size={16} />{desenhando ? t('Clique e arraste na página…') : t('Desenhar espaço')}</button>}
    <span className="mdp-sep" />
    <span className="mdp-grupo">{t('Texto')}</span>
    <select aria-label={t('Fonte')} disabled={!texto} value={valor('fonte') || ''} onChange={(evento) => aoApresentacao('fonte', evento.target.value)}>
      <option value="">{t('Vários')}</option>
      <option value="HELVETICA">Helvetica</option><option value="TIMES">Times</option><option value="COURIER">Courier</option>
    </select>
    <select aria-label={t('Tamanho')} className="tamanho" disabled={!texto} value={numero('tamanho', 12) === '' ? '' : String(numero('tamanho', 12))}
      onChange={(evento) => aoApresentacao('tamanho', Number(evento.target.value))}>
      <option value="">{t('Vários')}</option>
      {[6, 7, 8, 9, 10, 11, 12, 14, 16, 18, 20, 24, 28, 36].map((item) => <option key={item} value={item}>{item}</option>)}
    </select>
    <label className={`mdp-cor${texto ? '' : ' desativado'}`} title={t('Cor do texto')}>
      <span>A</span><i style={{ background: valor('cor', '#000000') || '#000000' }} />
      <input type="color" aria-label={t('Cor do texto')} disabled={!texto || valor('cor') === ''}
        value={valor('cor') || '#000000'} onChange={(evento) => aoApresentacao('cor', evento.target.value)} />
    </label>
    {botao('Negrito', Bold, estilo?.negrito === true, () => aoApresentacao('negrito', !estilo?.negrito), texto && estilo?.negrito !== undefined)}
    {botao('Itálico', Italic, estilo?.italico === true, () => aoApresentacao('italico', !estilo?.italico), texto && estilo?.italico !== undefined)}
    {botao('Sublinhado', Underline, estilo?.sublinhado === true, () => aoApresentacao('sublinhado', !estilo?.sublinhado), texto && estilo?.sublinhado !== undefined)}
    <span className="mdp-sep" />
    {botao('Texto à esquerda', AlignLeft, valor('alinhamento') === 'E', () => aoApresentacao('alinhamento', 'E'), texto && valor('alinhamento') !== '')}
    {botao('Texto centralizado', AlignCenter, valor('alinhamento') === 'C', () => aoApresentacao('alinhamento', 'C'), texto && valor('alinhamento') !== '')}
    {botao('Texto à direita', AlignRight, valor('alinhamento') === 'D', () => aoApresentacao('alinhamento', 'D'), texto && valor('alinhamento') !== '')}
    <span className="mdp-sep" />
    {botao('Texto no topo do espaço', AlignVerticalJustifyStart, valor('vertical') === 'T', () => aoApresentacao('vertical', 'T'), texto && valor('vertical') !== '')}
    {botao('Texto no meio do espaço', AlignVerticalJustifyCenter, valor('vertical') === 'M', () => aoApresentacao('vertical', 'M'), texto && valor('vertical') !== '')}
    {botao('Texto embaixo do espaço', AlignVerticalJustifyEnd, valor('vertical') === 'B', () => aoApresentacao('vertical', 'B'), texto && valor('vertical') !== '')}
    <select aria-label={t('Se o texto não couber')} title={t('Se o texto não couber no espaço')} className="excesso" disabled={!texto || valor('excesso') === ''}
      value={valor('excesso') || 'REDUZIR'} onChange={(evento) => aoApresentacao('excesso', evento.target.value)}>
      <option value="">{t('Vários')}</option>
      <option value="REDUZIR">{t('Não cabe: reduzir')}</option>
      <option value="QUEBRAR">{t('Não cabe: quebrar linha')}</option>
      <option value="CORTAR">{t('Não cabe: cortar')}</option>
    </select>
    <span className="mdp-fundo" role="group" aria-label={t('Fundo do espaço')}>
      <button type="button" aria-pressed={valor('fundo') === 'T'} disabled={!texto} title={t('O que está impresso no papel aparece por trás do texto')}
        onClick={() => aoApresentacao('fundo', 'T')}><i className="transparente" aria-hidden="true" />{t('Transparente')}</button>
      <button type="button" aria-pressed={valor('fundo') === 'O'} disabled={!texto} title={t('Pinta de branco o espaço antes do texto: apaga linhas ______ e o que estiver embaixo')}
        onClick={() => aoApresentacao('fundo', 'O')}><i className="opaco" aria-hidden="true" />{t('Opaco')}</button>
    </span>
    <span className="mdp-sep" />
    <span className="mdp-grupo">{t('Organizar')}</span>
    {botao('Alinhar à esquerda', AlignStartVertical, false, () => aoOrganizar('esquerda'), organizar)}
    {botao('Alinhar à direita', AlignEndVertical, false, () => aoOrganizar('direita'), organizar)}
    {botao('Alinhar ao topo', AlignStartHorizontal, false, () => aoOrganizar('topo'), organizar)}
    {botao('Alinhar embaixo', AlignEndHorizontal, false, () => aoOrganizar('baixo'), organizar)}
    {botao('Mesma largura', MoveHorizontal, false, () => aoOrganizar('largura'), organizar)}
    {botao('Mesma altura', MoveVertical, false, () => aoOrganizar('altura'), organizar)}
    {botao('Distribuir na horizontal', AlignHorizontalDistributeCenter, false, () => aoOrganizar('distribuir-h'), distribuir)}
    {botao('Distribuir na vertical', AlignVerticalDistributeCenter, false, () => aoOrganizar('distribuir-v'), distribuir)}
    {quantidade >= 1 && <span className="mdp-selecao">{quantidade === 1 ? t('1 selecionado') : `${quantidade} ${t('selecionados')}`}</span>}
  </div>;
}

function ColunaEspacosPdf({ campos, ordem, variaveis, atributos, assinaturas = [], editavel, salvando, selecionados, aoSelecionar, aoCriarTodos }) {
  const { t } = useI18n();
  const ordenados = camposOrdenados(campos, false);
  const faltam = ordenados.filter(semLigacao);
  const prontos = ordenados.filter((campo) => !semLigacao(campo));
  const percentual = ordenados.length ? Math.round(prontos.length / ordenados.length * 100) : 0;
  const linha = (campo) => {
    const pendente = semLigacao(campo);
    const marcado = selecionados.includes(campo.id);
    const referencia = selecionados[0] === campo.id;
    return <button key={campo.id} type="button" className={`mdp-linha${pendente ? ' pendente' : ''}${marcado ? ' selecionado' : ''}`}
      onClick={(evento) => aoSelecionar(campo.id, evento.shiftKey)}>
      <em>{ordem.get(campo.id)}</em>
      {referencia && <b className="mdp-linha-ref" aria-hidden="true">REF.</b>}
      <span><strong>{pendente ? `⚠ ${t('Escolha o dado')}` : nomeDado(campo, variaveis, atributos, assinaturas)}</strong>
        <small>{t('Página')} {campo.pagina}{campo.campoPdf ? ` · ${t('campo do arquivo')}` : ''}</small></span>
    </button>;
  };
  return <aside className="mdp-lista" aria-label={t('Espaços do documento')}>
    <div className="mdp-lista-topo">
      <div><h3>{t('Espaços do documento')}</h3><span>{prontos.length} {t('de')} {ordenados.length} {t('prontos')}</span></div>
      <div className="mdp-progresso"><i style={{ width: `${percentual}%` }} /></div>
      <p>{ordenados.length
        ? t('Cada espaço recebe um dado do processo na hora de emitir o documento.')
        : t('Use “Desenhar espaço” na barra acima e arraste sobre a página onde o dado deve aparecer.')}</p>
    </div>
    <div className="mdp-lista-itens">
      {faltam.length > 0 && <>
        <h4 className="pendente">{t('Falta escolher o dado')} · {faltam.length}</h4>
        {faltam.map(linha)}
        {editavel && faltam.some((campo) => campo.campoPdf) && <button type="button" className="mdp-criar-todos" disabled={salvando} onClick={aoCriarTodos}>
          <Plus size={14} />{t('Criar dados novos para os campos do arquivo')}</button>}
      </>}
      {prontos.length > 0 && <><h4>{t('Prontos')} · {prontos.length}</h4>{prontos.map(linha)}</>}
    </div>
    {editavel && <div className="mdp-lista-dicas">
      <span><strong>{t('Shift + clique')}</strong> {t('seleciona vários')} · <strong>{t('arrastar')}</strong> {t('na página seleciona uma área')}</span>
      <span><strong>{t('Setas')}</strong> {t('movem 0,5 mm')} · {t('com')} <strong>Shift</strong>, 5 mm</span>
    </div>}
  </aside>;
}

function InspetorEspacoPdf({ campo, numero, variaveis, atributos, editavel, salvando, aoEscolher, aoCriar, aoIgnorar, aoAlterarGeometria, aoEditarDado, aoApresentacaoEspaco, assinaturas = [], aoAssinatura }) {
  const { t } = useI18n();
  const [criando, setCriando] = useState(false);
  const [trocando, setTrocando] = useState(false);
  const [nome, setNome] = useState('');
  const [tipo, setTipo] = useState(campo ? tipoSugerido(campo, false) : 'S');
  if (!campo) return <aside className="mdp-inspetor vazio" aria-label={t('Espaço selecionado')}>
    <p>{t('Clique num espaço da página ou da lista para escolher o dado que aparece nele.')}</p>
  </aside>;
  const pendente = semLigacao(campo);
  const opcoes = [
    ...variaveis.map((item) => ({ valor: `v:${item.id}`, nome: item.nome, grupo: t('Dados do processo') })),
    ...atributos.map((item) => ({ valor: `a:${item.idAtributo}`, nome: item.nome || item.codigo, grupo: t('Dados da instituição') })),
  ];
  const atual = opcoes.find((item) => item.valor === valorLigacao(campo)) || null;
  const estilo = apresentacaoCampo(campo);
  const fontes = { HELVETICA: 'Helvetica', TIMES: 'Times', COURIER: 'Courier' };
  const assinaturaLigada = campo.idAssinatura ? assinaturas.find((item) => item.idAssinatura === campo.idAssinatura) || { rotulo: t('assinatura') } : null;
  return <aside className="mdp-inspetor" aria-label={t('Espaço selecionado')}>
    <div className="mdp-inspetor-topo">
      {!campo.campoPdf && editavel && <button type="button" className="mdp-lixeira" disabled={salvando} onClick={() => aoIgnorar(campo)}
        title={t('Remover espaço')} aria-label={t('Remover espaço')}><Trash2 size={16} /></button>}
      <span>{t('Espaço')} {numero} · {t('página')} {campo.pagina}</span>
      <strong className={pendente ? 'pendente' : ''}>{pendente ? `⚠ ${t('Falta escolher o dado')}` : assinaturaLigada ? `${t('Assinatura')} · ${assinaturaLigada.rotulo}` : atual?.nome}</strong>
    </div>
    {campo.campoPdf && <p className="mdp-aviso"><Lock size={14} /> {t('Este espaço já veio no arquivo PDF')} ({campo.campoPdf}). {t('A posição e a fonte são as do arquivo; a barra no topo não se aplica.')}</p>}
    {atual && !trocando && (() => {
      const variavel = campo.idVariavel ? variaveis.find((item) => item.id === campo.idVariavel) : null;
      const atributo = campo.idAtributo != null ? atributos.find((item) => item.idAtributo === campo.idAtributo) : null;
      const exemploBruto = variavel ? variavel.definicao?.valorExemplo : (atributo?.valor ?? atributo?.valorAtual);
      const exemplo = variavel && ['B', 'O', 'C'].includes(variavel.tipo) && exemploBruto
        ? codigosDoExemplo(variavel.tipo, exemploBruto).map((codigo) => opcoesDoExemplo(variavel.tipo, variavel.definicao?.opcoes).find((opcao) => opcao.codigo === codigo)?.rotulo || codigo).join(', ')
        : exemploBruto;
      return <section>
        <h4>{t('Dado que aparece aqui')}</h4>
        <div className="mdp-dado">
          <div className="mdp-dado-nome">
            <strong>{atual.nome}</strong>
            <small>{variavel ? <><code>{variavel.codigo}</code> · {t('dado do processo')}</> : t('dado da instituição')}</small>
          </div>
          <div className={`mdp-dado-exemplo${exemplo ? '' : ' vazio'}`}>
            <span>{variavel ? t('Exemplo') : t('Valor atual')}</span>
            <strong>{exemplo || (variavel ? t('sem valor de exemplo') : t('sem valor cadastrado'))}</strong>
          </div>
          <div className="mdp-dado-acoes">
            {variavel && <button type="button" className="mdp-link" disabled={salvando} onClick={() => aoEditarDado?.(variavel)}>{t('Editar dado…')}</button>}
            {editavel && <button type="button" className="mdp-link" disabled={salvando} onClick={() => setTrocando(true)}>{t('Trocar dado')}</button>}
          </div>
        </div>
        {variavel && !exemplo && <small>{t('O valor de exemplo aparece em “Ver com valores de exemplo”. Use “Editar dado…” para defini-lo.')}</small>}
      </section>;
    })()}
    {campo.idAssinatura && !campo.campoPdf && <SecaoAssinaturaEspaco campo={campo} assinaturas={assinaturas} editavel={editavel} salvando={salvando}
      aoLigar={aoAssinatura} aoApresentacao={aoApresentacaoEspaco} />}
    {(!atual || trocando) && !campo.idAssinatura && <section>
      <h4>{t('Que dado aparece aqui?')}</h4>
      <Autocomplete size="small" options={opcoes} groupBy={(item) => item.grupo} getOptionLabel={(item) => item.nome || ''}
        isOptionEqualToValue={(a, b) => a.valor === b.valor} value={atual} disabled={!editavel || salvando}
        onChange={async (_, escolhido) => {
          if (marcaDoCampo(campo)) await aoApresentacaoEspaco?.(campo.id, { conteudo: null });
          aoEscolher(campo, escolhido?.valor || ''); setTrocando(false);
        }}
        renderInput={(params) => <TextField {...params} placeholder={t('Buscar dado…')} />} />
      {editavel && !criando && <button type="button" className="mdp-link" disabled={salvando} onClick={() => setCriando(true)}><Plus size={14} />{t('Criar um dado novo')}</button>}
      {criando && <div className="mdp-criar">
        <TextField size="small" label={t('Nome do dado')} value={nome} onChange={(evento) => setNome(evento.target.value)} />
        <TextField select size="small" label={t('Tipo')} value={tipo} onChange={(evento) => setTipo(evento.target.value)}>
          {TIPOS_CAMPO.map(([valor, rotulo]) => <MenuItem key={valor} value={valor}>{t(rotulo)}</MenuItem>)}
        </TextField>
        <div><Button size="small" onClick={() => setCriando(false)}>{t('Cancelar')}</Button>
          <Button size="small" variant="contained" disabled={salvando || !nome.trim()} onClick={() => { aoCriar({ idCampo: campo.id, nome, tipo }); setCriando(false); }}>{t('Criar e usar')}</Button></div>
      </div>}
      <small>{t('Dados do processo são preenchidos em alguma etapa. Dados da instituição são fixos, como o nome e o CNPJ da empresa.')}</small>
      {!campo.campoPdf && aoAssinatura && <EscolherAssinaturaEspaco campo={campo} assinaturas={assinaturas} editavel={editavel} salvando={salvando}
        aoLigar={(item, idAssinatura) => { setTrocando(false); aoAssinatura(item, idAssinatura); }} />}
      {trocando && <button type="button" className="mdp-link" onClick={() => setTrocando(false)}>{t('Cancelar troca')}</button>}
    </section>}
    {(() => {
      const variavel = campo.idVariavel ? variaveis.find((item) => item.id === campo.idVariavel) : null;
      if (campo.campoPdf || trocando || !variavel || !TIPOS_COM_MARCA.includes(variavel.tipo)) return null;
      const marca = marcaDoCampo(campo);
      const opcoesValor = opcoesMarca(variavel);
      const operadores = variavel.tipo === 'C' ? [['C', 'contém']] : [['E', 'é'], ['N', 'não é']];
      const bloqueado = !editavel || salvando;
      const valorTexto = variavel.tipo === 'B' ? t('Aqui sairia "Sim" ou "Não".') : t('Aqui sairia o nome da opção escolhida.');
      return <section>
        <h4>{t('O que aparece aqui')}</h4>
        <div className="mdp-conteudo" role="radiogroup" aria-label={t('O que aparece aqui')}>
          <label className={marca ? '' : 'marcado'}>
            <input type="radio" name={`conteudo-${campo.id}`} checked={!marca} disabled={bloqueado}
              onChange={() => aoApresentacaoEspaco?.(campo.id, { conteudo: null })} />
            <span><strong>{t('O valor do dado')}</strong><small>{valorTexto}</small></span>
          </label>
          <label className={marca ? 'marcado' : ''}>
            <input type="radio" name={`conteudo-${campo.id}`} checked={Boolean(marca)} disabled={bloqueado || !opcoesValor.length}
              onChange={() => aoApresentacaoEspaco?.(campo.id, {
                conteudo: { tipo: 'marca', operador: operadores[0][0], valor: opcoesValor[0]?.codigo, simbolo: 'X' },
                alinhamento: 'C', vertical: 'M',
              })} />
            <span><strong>{t('Um X, quando o dado…')}</strong>
              {marca && <span className="mdp-conteudo-regra">
                <select aria-label={t('Condição')} value={marca.operador} disabled={bloqueado || operadores.length < 2}
                  onChange={(evento) => aoApresentacaoEspaco?.(campo.id, { conteudo: { ...marca, operador: evento.target.value } })}>
                  {operadores.map(([codigo, rotulo]) => <option key={codigo} value={codigo}>{t(rotulo)}</option>)}
                </select>
                <select aria-label={t('Opção')} value={marca.valor} disabled={bloqueado}
                  onChange={(evento) => aoApresentacaoEspaco?.(campo.id, { conteudo: { ...marca, valor: evento.target.value } })}>
                  {opcoesValor.map((opcao) => <option key={opcao.codigo} value={opcao.codigo}>{t(opcao.rotulo || opcao.codigo)}</option>)}
                </select>
              </span>}
              <small>{marca ? t('Use um espaço para cada "( )" do papel, todos ligados ao mesmo dado.') : t('Para os "( )" do papel: marca X na opção escolhida.')}</small>
            </span>
          </label>
        </div>
      </section>;
    })()}
    {!campo.campoPdf && <section>
      <h4>{t('Posição e tamanho (mm)')}</h4>
      <div className="mdp-medidas">
        {[['Da esquerda', 'x'], ['Do topo', 'y'], ['Largura', 'largura'], ['Altura', 'altura']].map(([rotulo, chave]) =>
          <label key={`${campo.id}-${chave}`}>{t(rotulo)}
            <input type="number" step="0.1" min="0" disabled={!editavel || salvando}
              defaultValue={(Number(campo[chave]) * PT_MM).toFixed(1)}
              onBlur={(evento) => {
                const pt = arredondar(Number(String(evento.target.value).replace(',', '.')) * MM_PARA_PT);
                if (Number.isFinite(pt) && pt >= 0) aoAlterarGeometria?.(campo.id, { [chave]: pt });
              }} />
          </label>)}
      </div>
      <small>{t('Use vírgula ou ponto decimal. Valores em milímetros na página PDF.')}</small>
    </section>}
    {!campo.campoPdf && <section>
      <h4>{t('Margem interna (mm)')}</h4>
      <div className="mdp-medidas">
        {[['Superior', 'margemSuperior'], ['Inferior', 'margemInferior'], ['Esquerda', 'margemEsquerda'], ['Direita', 'margemDireita']].map(([rotulo, chave]) =>
          <label key={`${campo.id}-${chave}-${campo.apresentacao?.[chave] ?? 0}`}>{t(rotulo)}
            <input type="number" step="0.1" min="0" disabled={!editavel || salvando}
              defaultValue={(Number(campo.apresentacao?.[chave] || 0) * PT_MM).toFixed(1)}
              onBlur={(evento) => {
                const pt = arredondar(Number(String(evento.target.value).replace(',', '.')) * MM_PARA_PT);
                if (!Number.isFinite(pt) || pt < 0 || pt === arredondar(Number(campo.apresentacao?.[chave] || 0))) return;
                aoApresentacaoEspaco?.(campo.id, { [chave]: pt });
              }} />
          </label>)}
      </div>
      <small>{t('Distância entre a borda do espaço e o texto. Quase sempre zero; útil em áreas grandes e opacas.')}</small>
    </section>}
    {!campo.campoPdf && <section>
      <h4>{t('Texto')}</h4>
      <small>{fontes[estilo.fonte] || estilo.fonte} {estilo.tamanho}{estilo.negrito ? ` · ${t('negrito')}` : ''}{estilo.italico ? ` · ${t('itálico')}` : ''}{estilo.sublinhado ? ` · ${t('sublinhado')}` : ''}</small>
      <small>{t('Altere pela barra no topo.')}</small>
    </section>}
    <div className="mdp-inspetor-rodape">

    </div>
  </aside>;
}

function DialogoGerar({ modelo, campos, word, variaveis, atributos = [], formularios, idProtocolo, etapas, aoFechar, aoProtocolo, aoFluxo, aoAbrir }) {
  const { t } = useI18n();
  const [destino, setDestino] = useState(etapas[0]?.id || 'nova');
  const [titulo, setTitulo] = useState(modelo.titulo || '');
  const [salvando, setSalvando] = useState(false);
  const [erro, setErro] = useState('');
  const ligados = [];
  const vistos = new Set();
  for (const campo of camposOrdenados(campos, word)) {
    if (!campo.idVariavel || vistos.has(campo.idVariavel)) continue;
    vistos.add(campo.idVariavel);
    ligados.push(campo);
  }
  const instituicao = campos.filter((campo) => campo.idAtributo != null && !campo.idVariavel);
  const formulario = destino === 'nova' ? null : formularios.find((item) => item.id === etapas.find((etapa) => etapa.id === destino)?.formularioId);
  const jaIds = new Set((formulario?.campos || []).map((campo) => campo.idVariavel));
  const entram = destino === 'nova' ? ligados : ligados.filter((campo) => !jaIds.has(campo.idVariavel));
  const ja = destino === 'nova' ? [] : ligados.filter((campo) => jaIds.has(campo.idVariavel));
  const nomeVariavel = (id) => variaveis.find((item) => item.id === id)?.nome || id;

  async function gerar() {
    setSalvando(true);
    setErro('');
    try {
      const nova = destino === 'nova';
      if (nova && !titulo.trim()) { setErro(t('Informe o título da nova etapa.')); setSalvando(false); return; }
      const pedido = { idProtocolo, idModelo: modelo.id };
      if (nova) pedido.novaEtapa = { titulo: titulo.trim(), x: 300, y: 160 + etapas.length * 200 };
      else pedido.idEtapa = destino;
      const resposta = await executar('GERAR_FORMULARIO_DO_MODELO', pedido);
      const [protocolo, fluxo] = await Promise.all([
        executar('CONSULTAR_PROTOCOLO', { idProtocolo }),
        executar('CONSULTAR_FLUXO_PROTOCOLO', { idProtocolo }),
      ]);
      aoProtocolo(protocolo);
      aoFluxo(fluxo);
      aoFechar();
      aoAbrir?.(resposta.idFormulario);
    } catch (falha) {
      setErro(falha.message);
      setSalvando(false);
    }
  }

  return <Dialog open onClose={() => !salvando && aoFechar()} fullWidth maxWidth="sm">
    <DialogTitle>{t('Gerar formulário a partir do documento')}</DialogTitle>
    <DialogContent className="protocolos-novo-dialogo">
      {erro && <p className="modelos-doc-erro">{erro}</p>}
      <p>{modelo.titulo} ({word ? 'Word' : 'PDF'}). {t('Os campos do documento entram no formulário na ordem em que aparecem.')}</p>
      <h4>{t('Para qual etapa?')}</h4>
      <RadioGroup value={destino === 'nova' ? 'nova' : 'fluxo'} onChange={(evento) => setDestino(evento.target.value === 'nova' ? 'nova' : (etapas[0]?.id || 'nova'))}>
        <FormControlLabel value="fluxo" control={<Radio disabled={salvando || !etapas.length} />} label={t('Uma etapa do fluxo')} />
        <FormControlLabel value="nova" control={<Radio disabled={salvando} />} label={t('Uma etapa nova (entra solta no fluxo)')} />
      </RadioGroup>
      {destino !== 'nova' && <TextField select size="small" label={t('Etapa')} value={destino} disabled={salvando} fullWidth onChange={(evento) => setDestino(evento.target.value)}>
        {etapas.map((etapa) => <MenuItem key={etapa.id} value={etapa.id}>{etapa.titulo || t('Etapa')}</MenuItem>)}
      </TextField>}
      {destino === 'nova' && <TextField size="small" required label={t('Título da etapa')} value={titulo} disabled={salvando} fullWidth onChange={(evento) => setTitulo(evento.target.value)} />}
      {ja.length > 0 && <p>{t('A etapa já tem formulário com')} {ja.length} {t('destes campos. Eles ficam onde estão; os outros')} {entram.length} {t('entram no final.')}</p>}
      <h4>{t('Campos que vão entrar')} ({entram.length})</h4>
      <ul className="modelos-doc-gerar-lista">{entram.map((campo) => <li key={campo.id}>{nomeVariavel(campo.idVariavel)}</li>)}</ul>
      {!entram.length && <p>{t('Nenhum campo novo. Os que já estavam no formulário foram mantidos.')}</p>}
      <h4>{t('Não entram')}</h4>
      <p>{t('Já no formulário:')} {ja.length ? ja.map((campo) => nomeVariavel(campo.idVariavel)).join(', ') : t('nenhum')}.</p>
      <p>{t('Dados da instituição:')} {instituicao.length ? instituicao.map((campo) => atributos.find((item) => item.idAtributo === campo.idAtributo)?.nome || nomeEspaco(campo)).join(', ') : t('nenhum')}. {t('Ninguém preenche: vêm do cadastro da empresa.')}</p>
      <p>{t('Os campos entram como Preenche e não obrigatórios.')}</p>
    </DialogContent>
    <DialogActions>
      <Button onClick={aoFechar} disabled={salvando}>{t('Cancelar')}</Button>
      <Button variant="contained" onClick={gerar} disabled={salvando}>{t('Gerar e abrir o formulário')}</Button>
    </DialogActions>
  </Dialog>;
}

function DialogoFonte({ aoFechar, aoEnviada }) {
  const { t } = useI18n();
  const [codigo, setCodigo] = useState('');
  const [arquivo, setArquivo] = useState(null);
  const [salvando, setSalvando] = useState(false);
  const [erro, setErro] = useState('');

  async function enviar() {
    if (!codigo.trim() || codigo.trim().length > 40 || !arquivo) {
      setErro(t('Informe o código e o arquivo da fonte.'));
      return;
    }
    setSalvando(true);
    setErro('');
    try {
      const dados = new FormData();
      dados.append('recursoInstituicao', 'true');
      dados.append('codigoRecurso', codigo.trim());
      dados.append('arquivo', arquivo);
      await enviarArquivo(dados, () => {});
      await aoEnviada();
    } catch (falha) {
      setErro(falha.message);
      setSalvando(false);
    }
  }

  return <Dialog open onClose={() => !salvando && aoFechar()} fullWidth maxWidth="sm">
    <DialogTitle>{t('Enviar fonte')}</DialogTitle>
    <DialogContent className="protocolos-novo-dialogo">
      {erro && <p className="modelos-doc-erro">{erro}</p>}
      <p>{t('A fonte fica nos recursos da instituição e passa a valer para todos os Protocolos. A licença da fonte é responsabilidade da empresa.')}</p>
      <TextField label={t('Código do recurso')} required fullWidth value={codigo} disabled={salvando} inputProps={{ maxLength: 40 }}
        onChange={(evento) => setCodigo(evento.target.value)} />
      <Button component="label" variant="outlined" disabled={salvando}>{arquivo?.name || t('Escolher fonte')}
        <input hidden type="file" accept=".ttf,.otf,font/ttf,font/otf" onChange={(evento) => setArquivo(evento.target.files?.[0] || null)} />
      </Button>
    </DialogContent>
    <DialogActions>
      <Button onClick={aoFechar} disabled={salvando}>{t('Cancelar')}</Button>
      <Button variant="contained" onClick={enviar} disabled={salvando}>{t('Enviar')}</Button>
    </DialogActions>
  </Dialog>;
}

function mesclarCampos(atual, idModelo, campos) {
  if (!atual?.rascunho) return atual;
  return { ...atual, rascunho: { ...atual.rascunho, documentos: (atual.rascunho.documentos || []).map((item) => item.id === idModelo ? { ...item, campos } : item) } };
}
