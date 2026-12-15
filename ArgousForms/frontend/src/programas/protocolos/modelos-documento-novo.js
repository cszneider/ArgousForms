'use client';

import { useEffect, useRef, useState } from 'react';
import { Button, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Radio, RadioGroup, TextField } from '@mui/material';
import { Bold, ChevronLeft, ChevronRight, Italic, Plus, Underline } from 'lucide-react';
import { apresentacaoCampo } from './pdf-campos-layout.js';
import { useI18n } from '../../components/i18n/i18n.js';
import { confirmar } from '../../components/confirmacao.js';
import { executar } from '../login/autenticacao.js';
import { enviarArquivo } from '../gestor-documentos/upload-arquivo.js';
import { openPdf } from '../editor/import-model.js';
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
const semLigacao = (campo) => campo.idVariavel == null && campo.idAtributo == null;
const nomeEspaco = (campo) => campo.campoPdf || campo.marca || 'Retângulo';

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
    apresentacao: campo.apresentacao || {},
  }));
}

export default function ModelosDocumentoNovo({ idProtocolo, documentos, variaveis, formularios = [], etapas, editavel, abertoId, aoAbrir, aoProtocolo, aoFluxo, aoAbrirFormulario }) {
  const { t } = useI18n();
  const [menu, setMenu] = useState(false);
  const [envio, setEnvio] = useState(null);
  const modelo = documentos.find((item) => item.id === abertoId) || null;

  return <div className="modelos-doc">
    {modelo && (tipoDocumento(modelo) === 'P' || tipoDocumento(modelo) === 'W')
      ? <EditorModelo key={`${modelo.id}:${modelo.idVersao || ''}`} modelo={modelo} idProtocolo={idProtocolo} variaveis={variaveis} formularios={formularios} etapas={etapas} editavel={editavel}
        aoVoltar={() => aoAbrir(null)} aoProtocolo={aoProtocolo} aoFluxo={aoFluxo} aoAbrirFormulario={aoAbrirFormulario} />
      : <>
        <header className="modelos-doc-topo">
          <div><h2>{t('Modelos de documento')}</h2><p>{t('Importe um PDF ou um Word e ligue cada espaço a um campo.')}</p></div>
          {editavel && <div className="modelos-doc-menu">
            <Button variant="contained" startIcon={<Plus size={16} />} aria-expanded={menu} onClick={() => setMenu((atual) => !atual)}>{t('Novo modelo')}</Button>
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

function EditorModelo({ modelo, idProtocolo, variaveis, formularios, etapas, editavel, aoVoltar, aoProtocolo, aoFluxo, aoAbrirFormulario }) {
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
        <fieldset className="modelos-doc-modo">
          <legend className="modelos-doc-oculto">{t('Modo do modelo')}</legend>
          <button type="button" aria-pressed={modo === 'ligar'} onClick={() => setModo('ligar')}>{t('Ligar campos')}</button>
          <button type="button" aria-pressed={modo === 'ver'} disabled={salvando} onClick={() => { setModo('ver'); if (!word) abrirPrevia(); }}>{t(word ? 'Ver PDF com valores de exemplo' : 'Ver com valores de exemplo')}</button>
        </fieldset>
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
      : <EditorPdf modelo={modelo} campos={campos} variaveis={variaveis} atributos={atributos} editavel={editavel} salvando={salvando} modo={modo} previa={previa}
        idProtocolo={idProtocolo} aoCampos={setCampos} aoProtocolo={aoProtocolo} aoErro={setErro} aoSalvando={setSalvando}
        selecionado={campoSelecionado} aoSelecionar={setSelecionado} aoEscolher={escolher} aoCriar={criarCampo} aoCriarTodos={() => criarCampo({ todos: true })} />}
    {gerar && <DialogoGerar modelo={modelo} campos={campos} word={word} variaveis={variaveis} formularios={formularios} idProtocolo={idProtocolo} etapas={etapas}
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
        {TIPOS_CAMPO.filter(([valor]) => word || valor !== 'D').map(([valor, rotulo]) => <MenuItem key={valor} value={valor}>{t(rotulo)}</MenuItem>)}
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

function EditorPdf({ modelo, campos, variaveis, atributos, editavel, salvando, modo, previa, idProtocolo, aoCampos, aoProtocolo, aoErro, aoSalvando, selecionado, aoSelecionar, aoEscolher, aoCriar, aoCriarTodos }) {
  const { t } = useI18n();
  const canvas = useRef(null);
  const pdf = useRef(null);
  const desenho = useRef(null);
  const [pagina, setPagina] = useState(1);
  const [total, setTotal] = useState(0);
  const [tamanho, setTamanho] = useState(null);
  const [armar, setArmar] = useState(false);
  const [traco, setTraco] = useState(null);
  const [carregando, setCarregando] = useState(true);
  const camposRef = useRef(campos);
  const ocupado = useRef(false);
  useEffect(() => { camposRef.current = campos; }, [campos]);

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
      const escala = Math.min(1.4, 720 / base.width);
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
  }, [pagina, total, aoErro, modo]);

  async function gravar(proximos) {
    if (ocupado.current) return;
    ocupado.current = true;
    aoSalvando(true);
    aoErro('');
    try {
      const protocolo = await executar('SALVAR_CAMPOS_MODELO_PDF', { idProtocolo, idModelo: modelo.id, campos: payloadPdf(proximos) });
      aoProtocolo(protocolo);
      const atual = protocolo.rascunho?.documentos?.find((item) => item.id === modelo.id);
      aoCampos(atual?.campos || []);
    } catch (falha) {
      aoErro(falha.message);
      aoCampos(modelo.campos || []);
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
    if (!armar || !editavel || salvando || ocupado.current || !tamanho) return;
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
      if (largura < 8 || altura < 8) return;
      setArmar(false);
      await gravar([...camposRef.current, {
        idVariavel: null, idAtributo: null, pagina, x, y, largura, altura, campoPdf: null, apresentacao: {},
      }]);
    };
    window.addEventListener('pointermove', mover);
    window.addEventListener('pointerup', soltar);
  }

  function iniciarAjuste(evento, campo, tipo) {
    aoSelecionar(campo.id);
    if (!editavel || salvando || ocupado.current || campo.campoPdf || !tamanho) return;
    evento.stopPropagation();
    evento.preventDefault();
    const limite = evento.currentTarget.closest('.modelos-doc-pagina').getBoundingClientRect();
    const gesto = { id: campo.id, tipo, inicioX: evento.clientX, inicioY: evento.clientY, origem: campo,
      fatorX: tamanho.largura / limite.width, fatorY: tamanho.altura / limite.height };
    desenho.current = gesto;
    const mover = (atual) => {
      const dx = (atual.clientX - gesto.inicioX) * gesto.fatorX;
      const dy = (atual.clientY - gesto.inicioY) * gesto.fatorY;
      aoCampos((anteriores) => {
        const proximos = anteriores.map((item) => {
          if (item.id !== gesto.id) return item;
          if (gesto.tipo === 'redimensionar') {
            return { ...item,
              largura: arredondar(limitar(Number(gesto.origem.largura) + dx, 8, tamanho.largura - Number(item.x))),
              altura: arredondar(limitar(Number(gesto.origem.altura) + dy, 8, tamanho.altura - Number(item.y))) };
          }
          return { ...item,
            x: arredondar(limitar(Number(gesto.origem.x) + dx, 0, tamanho.largura - Number(item.largura))),
            y: arredondar(limitar(Number(gesto.origem.y) + dy, 0, tamanho.altura - Number(item.altura))) };
        });
        camposRef.current = proximos;
        return proximos;
      });
    };
    const soltar = async () => {
      window.removeEventListener('pointermove', mover);
      window.removeEventListener('pointerup', soltar);
      desenho.current = null;
      await gravar(camposRef.current);
    };
    window.addEventListener('pointermove', mover);
    window.addEventListener('pointerup', soltar);
  }

  async function apresentar(chave, valor) {
    if (!selecionado || selecionado.campoPdf) return;
    await gravar(camposRef.current.map((item) => item.id === selecionado.id
      ? { ...item, apresentacao: { ...item.apresentacao, [chave]: valor } } : item));
  }

  async function excluir(campo) {
    if (!campo || campo.campoPdf) return;
    const aceitou = await confirmar({ titulo: t('Ignorar este espaço'), mensagem: t('Ignorar retira o espaço da lista; ele fica em branco no documento gerado.'), textoConfirmar: t('Ignorar'), perigo: true });
    if (aceitou) {
      aoSelecionar(null);
      await gravar(campos.filter((item) => item.id !== campo.id));
    }
  }

  return <div className={`modelos-doc-grade${modo === 'ver' ? ' previa' : ''}`}>
    {modo === 'ligar' && <ColunaEspacos campos={campos} editavel={editavel} salvando={salvando || carregando} selecionado={selecionado?.id}
      desenhando={armar} aoDesenhar={() => setArmar((atual) => !atual)} aoCriarTodos={aoCriarTodos}
      aoSelecionar={(id) => { aoSelecionar(id); const campo = campos.find((item) => item.id === id); if (campo) setPagina(Number(campo.pagina) || 1); }} />}
    <div className="modelos-doc-centro">
      {modo === 'ver' ? (previa ? <iframe className="modelos-doc-previa" src={previa} title={t('Prévia do PDF')} /> : <p>{t('Gerando a prévia em PDF…')}</p>) : <>
        <div className="modelos-doc-legenda">
          <span className="ligado">{t('Ligado')}</span>
          <span className="pendente">{t('Sem campo')}</span>
          <span className="nativo">{t('Campo do PDF')}</span>
          <span className="desenhado">{t('Desenhado')}</span>
        </div>
        <div className="modelos-doc-pagina-barra">
          <button type="button" disabled={pagina <= 1} onClick={() => setPagina(pagina - 1)} aria-label={t('Página anterior')}><ChevronLeft size={16} /></button>
          <span>{t('Página')} {pagina} {t('de')} {total || '…'}</span>
          <button type="button" disabled={!total || pagina >= total} onClick={() => setPagina(pagina + 1)} aria-label={t('Próxima página')}><ChevronRight size={16} /></button>
        </div>
        <div className="modelos-doc-rolagem">
          <div className="modelos-doc-pagina" style={{ width: tamanho ? tamanho.largura * tamanho.escala : undefined }}>
            <canvas ref={canvas} />
            {armar && <div className="modelos-doc-superficie" onPointerDown={iniciarDesenho} />}
            {traco && tamanho && <div className="modelos-doc-retangulo pendente desenhado" style={{ left: traco.x * tamanho.escala, top: traco.y * tamanho.escala, width: traco.largura * tamanho.escala, height: traco.altura * tamanho.escala }} />}
            {tamanho && campos.filter((campo) => Number(campo.pagina) === pagina).map((campo) => {
              const estilo = {
                left: Number(campo.x) * tamanho.escala, top: Number(campo.y) * tamanho.escala,
                width: Number(campo.largura) * tamanho.escala, height: Number(campo.altura) * tamanho.escala,
              };
              return <div key={campo.id || `${campo.x}-${campo.y}`} className={`modelos-doc-retangulo${semLigacao(campo) ? ' pendente' : ' ligado'}${selecionado?.id === campo.id ? ' selecionado' : ''}${campo.campoPdf ? ' nativo' : ' desenhado'}`}
                style={estilo} onPointerDown={(evento) => iniciarAjuste(evento, campo, 'mover')}>
                <span>{nomeEspaco(campo)}</span>
                {!campo.campoPdf && editavel && <button type="button" className="modelos-doc-alca" aria-label={t('Redimensionar')}
                  onPointerDown={(evento) => iniciarAjuste(evento, campo, 'redimensionar')} />}
              </div>;
            })}
          </div>
        </div>
      </>}
    </div>
    {modo === 'ligar' && <InspetorEspaco key={selecionado?.id || 'vazio'} campo={selecionado} variaveis={variaveis} atributos={atributos}
      editavel={editavel} salvando={salvando} aoEscolher={aoEscolher} aoCriar={aoCriar} aoIgnorar={excluir} aoApresentacao={apresentar} />}
  </div>;
}

function DialogoGerar({ modelo, campos, word, variaveis, formularios, idProtocolo, etapas, aoFechar, aoProtocolo, aoFluxo, aoAbrir }) {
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
