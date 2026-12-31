'use client';

import { Fragment, useEffect, useState } from 'react';
import { Alert, MenuItem, Switch, TextField } from '@mui/material';
import { Building2, CircleUserRound, GitBranch, Tags, Users } from 'lucide-react';
import { executar } from '../login/autenticacao.js';
import { EditorCondicao, resumoCondicao } from './condicao-regra.js';
import './painel-bloco-novo.css';

const vazio = { tipo: '', usuario: '', grupo: '', tag: '', etapa: '' };

function nomeRegra(regra, catalogo, etapas) {
  const usuario = catalogo.usuarios.find((item) => item.id === regra.idUsuarioSistema)?.nome;
  const grupo = catalogo.grupos.find((item) => item.id === Number(regra.idGrupo))?.nome;
  const tag = catalogo.tags.find((item) => item.codigo === (regra.cdTagVinculo || regra.cdTagUsuario));
  if (regra.tpReferencia === 'I') return 'Quem iniciou o processo';
  if (regra.tpReferencia === 'O') return `Grupo de quem iniciou${tag ? ` · ${tag.descricao}` : ''}`;
  if (regra.tpReferencia === 'E') return `Quem executou ${etapas.find((item) => item.id === regra.idEtapaReferencia)?.titulo || 'outra etapa'}`;
  if (usuario) return usuario;
  if (grupo && regra.cdTagVinculo && tag) return `${tag.descricao} de ${grupo}`;
  if (grupo && tag) return `${grupo} · ${tag.descricao}`;
  if (grupo) return `Integrantes de ${grupo}`;
  if (tag) return `Pessoas com a tag ${tag.descricao}`;
  return 'Regra de destinatários';
}

function descricaoRegra(regra, catalogo) {
  if (regra.tpReferencia === 'I') return 'A pessoa que iniciou este processo';
  if (regra.tpReferencia === 'O') return 'De acordo com o grupo do iniciador';
  if (regra.tpReferencia === 'E') return 'Responsável pela etapa indicada';
  if (regra.idUsuarioSistema) return 'Pessoa específica';
  if (regra.idGrupo && regra.cdTagVinculo) {
    const grupo = catalogo.grupos.find((item) => item.id === Number(regra.idGrupo))?.nome || 'grupo';
    const papel = catalogo.tags.find((item) => item.codigo === regra.cdTagVinculo)?.descricao?.toLocaleLowerCase('pt-BR') || 'papel indicado';
    return `Grupo ${grupo} · só quem tem o papel ${papel}`;
  }
  if (regra.idGrupo) return 'Grupo';
  return 'Tag de pessoa';
}

function iconeRegra(regra) {
  if (regra.tpReferencia === 'E') return <GitBranch size={16} />;
  if (regra.tpReferencia === 'O' || regra.idGrupo) return <Building2 size={16} />;
  if (regra.cdTagUsuario) return <Tags size={16} />;
  return regra.idUsuarioSistema ? <CircleUserRound size={16} /> : <Users size={16} />;
}

const CANTOS = [{ value: 'C', label: 'Cima' }, { value: 'D', label: 'Direita' }, { value: 'B', label: 'Baixo' }, { value: 'E', label: 'Esquerda' }];

function ladosAtuais(item) {
  return { ladoEntrada: item?.ladoEntrada || 'C', ladoSim: item?.ladoSim || 'E', ladoNao: item?.ladoNao || 'D' };
}

function CantosDecisao({ item, editavel, aoAtualizarLados }) {
  if (!item?.id) return null;
  const lados = ladosAtuais(item);
  function escolher(papel, novo) {
    const proximo = { ...lados, [papel]: novo };
    const ocupado = Object.keys(lados).find((chave) => chave !== papel && lados[chave] === novo);
    if (ocupado) proximo[ocupado] = lados[papel];
    aoAtualizarLados?.(item.id, proximo);
  }
  return <section className="painel-bloco-secao"><h3>Cantos</h3>
    {[['ladoEntrada', 'Entrada'], ['ladoSim', 'Sim'], ['ladoNao', 'Não']].map(([papel, rotulo]) => <TextField key={papel} select size="small" fullWidth
      label={rotulo} value={lados[papel]} disabled={!editavel} onChange={(evento) => escolher(papel, evento.target.value)}>
      {CANTOS.map((canto) => <MenuItem key={canto.value} value={canto.value}>{canto.label}</MenuItem>)}
    </TextField>)}
    <small>Um canto ocupado troca de lugar com o que estava nele.</small>
  </section>;
}

function CampoSelect({ label, value, onChange, options, empty = 'Selecione', disabled = false }) {
  return <TextField select size="small" fullWidth label={label} value={value} disabled={disabled} onChange={(evento) => onChange(evento.target.value)}>
    <MenuItem value="">{empty}</MenuItem>
    {options.map((item) => <MenuItem key={item.value} value={item.value}>{item.label}</MenuItem>)}
  </TextField>;
}

// T50: campos que podem entrar na condição de uma regra (CONSULTAR fluxo → etapa.camposCondicao).
function camposDaCondicao(camposCondicao) {
  return (camposCondicao || []).map((campo) => ({ id: campo.idVariavel, nome: campo.nome, tipo: campo.tipo, opcoes: campo.opcoes, moeda: campo.moeda }));
}

export function EditorRegras({ regras, papel, catalogo, etapas, etapaAtual, inicial, editavel, aoAlterar, semTitulo = false, camposCondicao }) {
  const [nova, setNova] = useState(vazio);
  const [aberto, setAberto] = useState(false);
  const [condicaoAberta, setCondicaoAberta] = useState(null);
  const comCondicao = Array.isArray(camposCondicao) && !inicial;
  const campos = camposDaCondicao(camposCondicao);
  const mudarCondicao = (indice, condicao) => aoAlterar(regras.map((regra, posicao) => posicao === indice ? { ...regra, condicao } : regra));
  const presentes = regras.map((regra, indice) => ({ regra, indice })).filter(({ regra }) => (regra.tpPapel || 'R') === papel);
  const tipos = [
    ['pessoa', 'Uma pessoa', 'Escolha alguém pelo nome', CircleUserRound], ['grupo', 'Um grupo', 'Todos os integrantes do grupo', Building2],
    ['papel', 'Um papel num grupo', 'Ex.: gestor do Financeiro', Building2], ['tag', 'Quem tem uma tag', 'Pessoas com a tag escolhida', Tags],
    ...(inicial ? [] : [['origem', 'Grupo de quem iniciou', 'Grupo do iniciador', Building2], ['iniciador', 'Quem iniciou o processo', 'A própria pessoa', CircleUserRound], ['etapa', 'Quem executou outra etapa', 'Responsável por etapa anterior', GitBranch]]),
  ];

  function adicionar() {
    let regra = { tpPapel: papel, tpReferencia: 'F' };
    if (nova.tipo === 'pessoa' && nova.usuario) regra.idUsuarioSistema = nova.usuario;
    else if (nova.tipo === 'grupo' && nova.grupo) regra.idGrupo = Number(nova.grupo);
    else if (nova.tipo === 'papel' && nova.grupo && nova.tag) regra = { ...regra, idGrupo: Number(nova.grupo), cdTagVinculo: nova.tag };
    else if (nova.tipo === 'tag' && nova.tag) regra.cdTagUsuario = nova.tag;
    else if (nova.tipo === 'origem') regra = { ...regra, tpReferencia: 'O', ...nova.tag ? { cdTagVinculo: nova.tag } : {} };
    else if (nova.tipo === 'iniciador') regra.tpReferencia = 'I';
    else if (nova.tipo === 'etapa' && nova.etapa) regra = { ...regra, tpReferencia: 'E', idEtapaReferencia: nova.etapa };
    else return;
    aoAlterar([...regras, regra]);
    setNova(vazio);
    setAberto(false);
  }

  function escolherTipo(tipo) {
    if (tipo === 'iniciador' || tipo === 'origem') {
      aoAlterar([...regras, { tpPapel: papel, tpReferencia: tipo === 'iniciador' ? 'I' : 'O' }]);
      setNova(vazio);
      setAberto(false);
      return;
    }
    setNova({ ...vazio, tipo });
  }

  return <section className="painel-bloco-secao">
    {!semTitulo && <h3>{papel === 'R' ? 'RESPONSÁVEIS' : 'SUBSTITUTOS · opcional'}</h3>}
    <div className="painel-bloco-lista">
      {presentes.map(({ regra, indice }) => {
        const resumo = resumoCondicao(regra.condicao, campos);
        return <Fragment key={indice}><div className="painel-bloco-regra">
          <span className="painel-bloco-regra-icone">{iconeRegra(regra)}</span>
          <div><strong>{nomeRegra(regra, catalogo, etapas)}</strong><small>{descricaoRegra(regra, catalogo)}</small>
            {comCondicao && resumo && <span className="painel-bloco-condicao">Só quando {resumo}</span>}
            {comCondicao && editavel && <button type="button" className="painel-bloco-link painel-bloco-condicao-link"
              onClick={() => setCondicaoAberta(condicaoAberta === indice ? null : indice)}>
              {condicaoAberta === indice ? 'Fechar condição' : resumo ? 'Editar condição' : 'Vale sempre · pôr condição'}</button>}</div>
          {editavel && <button type="button" aria-label="Remover regra" onClick={() => { setCondicaoAberta(null); aoAlterar(regras.filter((_, posicao) => posicao !== indice)); }}>×</button>}
        </div>
        {comCondicao && condicaoAberta === indice && <div className="painel-bloco-condicao-editor"><strong>Esta regra vale</strong>
          <EditorCondicao condicao={regra.condicao} campos={campos} editavel={editavel} aoMudar={(condicao) => mudarCondicao(indice, condicao)}
            semCampos="Nenhum campo pode ser usado ainda: a condição precisa de um campo obrigatório numa etapa anterior, em todos os caminhos."
            aviso="Este campo não está entre os que podem ser usados aqui. A publicação será recusada; escolha outro."
            ajuda={<p className="condicao-regra-orientacao"><strong>Não achou o campo?</strong> Aqui só aparecem os campos que com certeza já estarão preenchidos quando o processo chegar a esta etapa: obrigatórios numa etapa anterior, em todos os caminhos, e sem regra própria de “Mostrar este campo”. Para usar outro campo, ajuste-o no formulário dessa etapa.</p>} />
        </div>}</Fragment>;
      })}
      {!presentes.length && <small>Nenhuma regra cadastrada.</small>}
    </div>
    {comCondicao && presentes.some(({ regra }) => regra.condicao?.regras?.length) && <p className="painel-bloco-condicao-nota">
      Valem as regras sem condição e as de condição verdadeira, somadas. Se nenhuma valer, a etapa vai para o gestor do processo, com alerta.</p>}
    {editavel && <><button type="button" className="painel-bloco-link" onClick={() => setAberto(!aberto)}>
      + Adicionar {papel === 'R' ? 'responsável' : 'substituto'}</button>
      {aberto && <div className="painel-bloco-regra-nova">
        {!nova.tipo && <div className="painel-bloco-tipos">{tipos.map(([tipo, nome, exemplo, Icone], indice) => <Fragment key={tipo}>
          {indice === 0 && <p>Sempre as mesmas pessoas</p>}{indice === 4 && <p>Conforme o processo</p>}
          <button type="button" onClick={() => escolherTipo(tipo)}>
            <Icone size={17} /><span><strong>{nome}</strong><small>{exemplo}</small></span></button></Fragment>)}</div>}
        {nova.tipo && <button type="button" className="painel-bloco-link" onClick={() => setNova(vazio)}>‹ Trocar tipo de regra</button>}
        {nova.tipo === 'pessoa' && <CampoSelect label="Pessoa" value={nova.usuario} onChange={(usuario) => setNova({ ...nova, usuario })}
          options={catalogo.usuarios.map((item) => ({ value: item.id, label: item.nome }))} />}
        {['grupo', 'papel'].includes(nova.tipo) && <CampoSelect label="Grupo" value={nova.grupo} onChange={(grupo) => setNova({ ...nova, grupo })}
          options={catalogo.grupos.map((item) => ({ value: String(item.id), label: item.nome }))} />}
        {['papel', 'origem'].includes(nova.tipo) && <CampoSelect label="Papel no grupo" value={nova.tag} onChange={(tag) => setNova({ ...nova, tag })}
          options={catalogo.tags.filter((item) => item.vinculo).map((item) => ({ value: item.codigo, label: item.descricao }))}
          empty={nova.tipo === 'origem' ? 'Todos do grupo' : 'Selecione'} />}
        {nova.tipo === 'tag' && <CampoSelect label="Tag de pessoa" value={nova.tag} onChange={(tag) => setNova({ ...nova, tag })}
          options={catalogo.tags.filter((item) => item.usuario).map((item) => ({ value: item.codigo, label: item.descricao }))} />}
        {nova.tipo === 'etapa' && <CampoSelect label="Etapa" value={nova.etapa} onChange={(etapa) => setNova({ ...nova, etapa })}
          options={etapas.filter((item) => item.tipoBloco !== 'J' && item.id !== etapaAtual).map((item) => ({ value: item.id, label: item.titulo }))} />}
        {nova.tipo && <button type="button" className="painel-bloco-acao" onClick={adicionar}>Adicionar regra</button>}
      </div>}</>}
  </section>;
}

function ladosDaEtapa(etapa) {
  return { ladoEntrada: etapa?.ladoEntrada || 'C', ladoSaida: etapa?.ladoSaida || 'B' };
}

function LadosEtapa({ etapa, editavel, aoAtualizar }) {
  const lados = ladosDaEtapa(etapa);
  function escolher(papel, novo) {
    const proximo = { ...lados, [papel]: novo };
    const outro = papel === 'ladoEntrada' ? 'ladoSaida' : 'ladoEntrada';
    if (proximo[outro] === novo) proximo[outro] = lados[papel];
    aoAtualizar?.(etapa.id, proximo);
  }
  return <section className="painel-bloco-secao"><h3>Lados</h3>
    {[['ladoEntrada', 'Entrada'], ['ladoSaida', 'Saída']].map(([papel, rotulo]) => <TextField key={papel} select size="small" fullWidth
      label={rotulo} value={lados[papel]} disabled={!editavel} onChange={(evento) => escolher(papel, evento.target.value)}>
      {CANTOS.map((canto) => <MenuItem key={canto.value} value={canto.value}>{canto.label}</MenuItem>)}
    </TextField>)}
    <small>Entrada e saída ficam em lados diferentes. O lado ocupado troca de lugar.</small>
  </section>;
}

function PainelEtapa({ etapa, inicial, dados, editavel, catalogo, permitirUnicos, aoAtualizar, aoAtualizarLados, aoAbrirFormulario, aoRemover }) {
  const [titulo, setTitulo] = useState(etapa.titulo);
  const [codigo, setCodigo] = useState(etapa.codigo || '');
  const codigoValido = /^[a-z][a-z0-9_]{0,39}$/.test(codigo);
  const [prazoDigitado, setPrazoDigitado] = useState(etapa.prazo || '');
  const [scriptsAbertos, setScriptsAbertos] = useState(false);
  const regras = etapa.destinatarios || [];
  const responsaveis = regras.filter((item) => (item.tpPapel || 'R') === 'R');
  const substitutos = regras.some((item) => item.tpPapel === 'S');
  const formulario = dados?.formularios?.find((item) => item.id === etapa.formularioId);
  const prazo = Number(etapa.prazo) || 0;
  const unidade = etapa.unidadePrazo || 'U';
  const unidadeNome = unidade === 'H' ? 'horas' : unidade === 'C' ? 'dias corridos' : 'dias úteis';
  return <>
    <div className="painel-bloco-topo"><span>{inicial ? 'INÍCIO' : 'ETAPA'}</span></div>
    <TextField className="painel-bloco-titulo" size="small" fullWidth value={titulo} disabled={!editavel} slotProps={{ htmlInput: { 'aria-label': 'Título da etapa' } }}
      onChange={(evento) => setTitulo(evento.target.value)} onBlur={() => { if (titulo.trim() && titulo !== etapa.titulo) aoAtualizar(etapa.id, { titulo: titulo.trim() }); }} />
    {/* T43: código estável da etapa; gerado pelo banco a partir do título, não muda ao renomear. */}
    {(etapa.codigo || editavel) && <div className="painel-bloco-codigo">
      <label>Código
        <input value={codigo} disabled={!editavel} spellCheck={false} aria-invalid={!codigoValido} maxLength={40}
          onChange={(evento) => setCodigo(evento.target.value.toLowerCase().replace(/[^a-z0-9_]/g, '_'))}
          onBlur={() => { if (codigoValido && codigo !== (etapa.codigo || '')) aoAtualizar(etapa.id, { codigo }); else if (!codigoValido) setCodigo(etapa.codigo || ''); }} />
      </label>
      <small>{codigoValido || !codigo ? 'Usado por datas automáticas e relatórios; não muda se renomear a etapa.' : 'Letras minúsculas, números e _, começando por letra.'}</small>
    </div>}
    <section className="painel-bloco-secao"><h3>{inicial ? 'Quem pode abrir este processo?' : 'Quem executa'}</h3>
      {!inicial && <p>Todos nas regras veem a etapa em “Para assumir”; quem assumir primeiro fica com ela.</p>}
      {!responsaveis.length && <Alert severity="warning">Sem responsável.</Alert>}
      {!permitirUnicos && responsaveis.length > 0 && responsaveis.every((item) => (item.tpReferencia || 'F') === 'F' && item.idUsuarioSistema)
        && <Alert severity="warning">A política da instituição exige uma regra alternativa que não dependa só de pessoas específicas.</Alert>}</section>
    <EditorRegras regras={regras} papel="R" catalogo={catalogo} etapas={dados?.etapasFluxo || []} etapaAtual={etapa.id}
      inicial={inicial} editavel={editavel} camposCondicao={etapa.camposCondicao || []}
      aoAlterar={(destinatarios) => aoAtualizar(etapa.id, { destinatarios })} />
    {!inicial && <EditorRegras regras={regras} papel="S" catalogo={catalogo} etapas={dados?.etapasFluxo || []} etapaAtual={etapa.id} editavel={editavel}
      camposCondicao={etapa.camposCondicao || []}
      aoAlterar={(destinatarios) => aoAtualizar(etapa.id, { destinatarios })} />}
    <section className="painel-bloco-secao"><div className="painel-bloco-secao-topo"><h3>{inicial ? 'O que é informado na abertura?' : 'Formulário desta etapa'}</h3>
      {editavel && !etapa.solto && <button type="button" className="painel-bloco-link" onClick={() => aoAbrirFormulario?.(etapa.formularioId)}>Abrir editor</button>}</div>
      <div className="painel-bloco-cartao"><strong>{formulario?.titulo || (etapa.solto ? 'Formulário criado ao conectar' : 'Formulário da etapa')}</strong>
        <small>{formulario?.campos?.length || 0} campos</small>
        {!!formulario?.campos?.length && <div className="painel-bloco-campos">{formulario.campos.map((campo, indice) =>
          <div key={campo.idVariavel || indice}><span>{campo.nomeAlternativo || dados?.variaveis?.find((variavel) => variavel.id === campo.idVariavel)?.nome || 'Campo'}</span>
            <small>{campo.somenteLeitura ? 'Somente leitura' : campo.decideCaminho ? 'Decide caminho' : 'Campo'}</small></div>)}</div>}</div>
    </section>
    {!inicial && <><section className="painel-bloco-secao"><h3>Prazo</h3>
      <div className="painel-bloco-prazo"><TextField size="small" label="Quantidade" type="number" value={prazoDigitado} disabled={!editavel}
        onChange={(evento) => setPrazoDigitado(evento.target.value)}
        onBlur={() => { if (Number(prazoDigitado) !== prazo) aoAtualizar(etapa.id, { prazo: Number(prazoDigitado) || 0,
          unidadePrazo: Number(prazoDigitado) > 0 ? unidade : null }); }} />
        <CampoSelect label="Unidade" value={unidade} disabled={!editavel || !Number(prazoDigitado)}
          onChange={(valor) => aoAtualizar(etapa.id, { unidadePrazo: valor })}
          options={[{ value: 'U', label: 'Dias úteis' }, { value: 'C', label: 'Dias corridos' }, { value: 'H', label: 'Horas' }]} /></div>
      <div className="painel-bloco-escada"><strong>Se ninguém concluir no prazo</strong>
        {!prazo ? <p>Sem prazo, não há escalada automática.</p> : substitutos ? <>
          <p>1. Os substitutos passam a ver a etapa, com mais {prazo} {unidadeNome}.</p>
          <p>2. Vencido de novo, a etapa chega ao gestor do processo.</p>
          <small>Com substituto, o gestor é acionado em até {prazo * 2} {unidadeNome}.</small></>
          : <p>Vencido, a etapa chega ao gestor do processo.</p>}
        {!prazo && substitutos && <small>Substitutos só são acionados quando há prazo.</small>}
      </div></section>
      <section className="painel-bloco-secao"><h3>Documentos gerados</h3>
        {(etapa.documentos || []).map((id) => <div className="painel-bloco-cartao" key={id}>
          {dados?.documentos?.find((item) => item.idVersao === id)?.titulo || 'Modelo de documento'}</div>)}
        {!etapa.documentos?.length && <p>Nenhum documento configurado.</p>}
      </section>
      <section className="painel-bloco-secao"><button type="button" className="painel-bloco-link" onClick={() => setScriptsAbertos(!scriptsAbertos)}>
        {scriptsAbertos ? '⌄' : '›'} Opções avançadas</button>
        {scriptsAbertos && <><TextField fullWidth multiline minRows={3} label="Script de inicialização" defaultValue={etapa.scriptInicializacao || ''}
          disabled={!editavel} onBlur={(evento) => aoAtualizar(etapa.id, { scriptInicializacao: evento.target.value })} />
          <TextField fullWidth multiline minRows={3} label="Script de finalização" defaultValue={etapa.scriptFinalizacao || ''}
            disabled={!editavel} onBlur={(evento) => aoAtualizar(etapa.id, { scriptFinalizacao: evento.target.value })} /></>}
      </section></>}
    <LadosEtapa etapa={etapa} editavel={editavel} aoAtualizar={aoAtualizarLados} />
    {editavel && <button type="button" className="painel-bloco-remover" onClick={() => aoRemover(etapa.id)}>Remover etapa do fluxo</button>}
  </>;
}

export default function PainelBlocoNovo({ selecionado, fluxo, dados, editavel, aoAtualizar, aoAtualizarLigacoes, aoAtualizarLados, aoAtualizarLadosEtapa,
  aoRemover, aoRemoverEstrutura, aoFechar, aoAbrirFormulario, aoAtualizarConclusao, aoAtualizarGestores, erroSalvamento }) {
  const [catalogo, setCatalogo] = useState({ usuarios: [], grupos: [], tags: [] });
  const [erro, setErro] = useState('');
  useEffect(() => { if (!editavel) return undefined; let ativo = true; executar('CATALOGO_DESTINATARIOS_PROTOCOLO').then((resultado) => {
    if (ativo) setCatalogo(resultado);
  }).catch((falha) => { if (ativo) setErro(falha.message); }); return () => { ativo = false; }; }, [editavel]);
  const etapas = fluxo?.etapas || [];
  const origem = selecionado?.startsWith('decisao-') ? selecionado.slice(8).replace(/-\d+$/, '')
    : selecionado?.replace(/^(paralelo|fim)-/, '');
  const idInicial = fluxo?.idEtapaInicial ?? fluxo?.inicio;
  const fimAgrupado = selecionado === 'fim-solto' || selecionado?.startsWith('fim@');
  const coordsFim = selecionado?.startsWith('fim@') ? selecionado.slice(4).split(':').map(Number) : null;
  const etapasDoFim = coordsFim ? etapas.filter((item) => item.tipoBloco === 'E' && Number(item.fimX) === coordsFim[0] && Number(item.fimY) === coordsFim[1]
    && !(fluxo?.ligacoes || []).some((ligacao) => ligacao.origem === item.id)) : [];
  const etapa = etapasDoFim.length === 1 ? etapasDoFim[0] : etapas.find((item) => item.id === (selecionado === 'rotulo-inicio' ? idInicial : origem));
  const decisaoSolta = selecionado?.startsWith('decisao-solta-');
  const tipo = fimAgrupado ? 'fim' : decisaoSolta ? 'decisao' : selecionado === 'rotulo-inicio' ? 'inicio' : selecionado === idInicial ? 'inicio' : selecionado?.startsWith('decisao-') ? 'decisao'
    : selecionado?.startsWith('paralelo-') ? 'paralelo'
      : selecionado?.startsWith('fim-') ? 'fim' : etapa?.tipoBloco === 'J' ? 'concentrador' : 'etapa';
  const saidas = fluxo?.ligacoes?.filter((item) => item.origem === etapa?.id) || [];
  const indiceDecisao = Number(selecionado?.match(/^decisao-.+-(\d+)$/)?.[1] || 0);
  const testes = saidas.filter((item) => item.tipo === 'T');
  const testeAtual = testes[indiceDecisao];
  const alternativa = indiceDecisao === testes.length - 1 ? saidas.at(-1) : null;
  const anteriores = new Set(etapa ? [etapa.id] : []);
  for (let indice = 0; indice < etapas.length; indice++) for (const ligacao of fluxo?.ligacoes || []) {
    if (anteriores.has(ligacao.destino)) anteriores.add(ligacao.origem);
  }
  const documentosCaminho = etapas.filter((item) => anteriores.has(item.id)).flatMap((item) => item.documentos || []);
  if (!selecionado) return null;
  return <div className="painel-bloco-novo" key={selecionado}>
    <button type="button" className="painel-bloco-fechar" aria-label="Fechar painel" onClick={aoFechar}>×</button>
    {erro && <Alert severity="error">{erro}</Alert>}
    {erroSalvamento && <Alert severity="error">{erroSalvamento}</Alert>}
    {tipo === 'inicio' && selecionado === 'rotulo-inicio' && !etapa && <><div className="painel-bloco-topo"><span>INÍCIO</span></div>
      <h2>Início do processo</h2><p className="painel-bloco-aviso">Ainda não ligado — arraste uma ligação do rótulo Início até a primeira etapa.</p>
      <p>O protocolo começa na etapa ligada ao Início. Adicione uma etapa no canvas e conecte-a ao rótulo.</p>
      {editavel && <button type="button" className="painel-bloco-link" onClick={() => document.querySelector('.fluxo-novo-primeira button')?.click()}>
        + Adicionar primeira etapa</button>}</>}
    {etapa && ['inicio', 'etapa'].includes(tipo) && <PainelEtapa etapa={etapa} inicial={tipo === 'inicio'} dados={{ ...dados, etapasFluxo: etapas }}
      permitirUnicos={fluxo?.permitirDestinatariosUnicos !== false}
      editavel={editavel} catalogo={catalogo} aoAtualizar={aoAtualizar} aoAtualizarLados={aoAtualizarLadosEtapa} aoRemover={aoRemover} aoAbrirFormulario={aoAbrirFormulario} />}
    {tipo === 'concentrador' && <><div className="painel-bloco-topo"><span>EM PARALELO · AGUARDA</span></div>
      <h2>{etapa?.titulo || 'Em paralelo'}</h2>
      <p>A faixa aguarda os ramos ativos. Cada ligação tem um ponto; o ponto livre recebe a próxima. Um ramo que só dispara com condição aparece com a marca “se”.</p></>}
    {decisaoSolta && <><div className="painel-bloco-topo decisao"><span>DECISÃO</span></div>
      <h2>Decisão</h2><p className="painel-bloco-aviso">Condição ainda não definida</p>
      <p>Ligue uma etapa a este losango e depois ligue as saídas. Nada é criado automaticamente.</p>
      <CantosDecisao item={(fluxo?.decisoesSoltas || []).find((item) => item.id === selecionado.slice('decisao-solta-'.length))}
        editavel={editavel} aoAtualizarLados={aoAtualizarLados} /></>}
    {tipo === 'decisao' && !decisaoSolta && testeAtual && <><div className="painel-bloco-topo decisao"><span>◆ DECISÃO · APÓS “{etapa?.titulo}”</span></div>
      <h2>{testeAtual.teste && testeAtual.teste !== 'false' ? testeAtual.teste : `Condição ${indiceDecisao + 1}`}</h2>
      <p>Se a condição for verdadeira, o processo segue pelo Sim. Se não, segue pelo Não.</p>
      <section className="painel-bloco-secao"><h3>Condição</h3>
        {(!testeAtual.teste || !String(testeAtual.teste).trim()) && <small className="painel-bloco-aviso">Condição ainda não definida</small>}
        <TextField size="small" fullWidth multiline minRows={2} label="Fórmula da condição"
          defaultValue={testeAtual.teste && String(testeAtual.teste).trim() !== 'false' ? testeAtual.teste : ''} disabled={!editavel}
          placeholder="Não"
          onBlur={(evento) => { const teste = evento.target.value.trim() || 'false'; if (teste !== testeAtual.teste) aoAtualizarLigacoes(etapa.id,
            saidas.map((item) => item === testeAtual ? { ...item, teste } : item)); }} />
        <small>Use o código técnico dos campos. O montador de condições chegará com o motor de scripts.</small>
      </section>
      <section className="painel-bloco-secao"><h3>Saídas</h3><div className="painel-bloco-saida"><strong>SIM</strong>
        <TextField size="small" label="Rótulo" defaultValue={testeAtual.rotulo || ''} placeholder="Sim" disabled={!editavel}
          onBlur={(evento) => { if (evento.target.value !== (testeAtual.rotulo || '')) aoAtualizarLigacoes(etapa.id,
            saidas.map((item) => item === testeAtual ? { ...item, rotulo: evento.target.value } : item)); }} />
        <CampoSelect label="Vai para" value={testeAtual.destino} disabled={!editavel} onChange={(destino) => aoAtualizarLigacoes(etapa.id,
          saidas.map((item) => item === testeAtual ? { ...item, destino } : item))}
          options={etapas.filter((item) => item.id !== etapa?.id).map((item) => ({ value: item.id, label: item.titulo }))} /></div>
        <div className="painel-bloco-saida"><strong>NÃO</strong>{alternativa ? <><TextField size="small" label="Rótulo" defaultValue={alternativa.rotulo || ''} placeholder="Não" disabled={!editavel}
          onBlur={(evento) => { if (evento.target.value !== (alternativa.rotulo || '')) aoAtualizarLigacoes(etapa.id,
            saidas.map((item) => item === alternativa ? { ...item, rotulo: evento.target.value } : item)); }} />
          <CampoSelect label="Vai para" value={alternativa.destino} disabled={!editavel} onChange={(destino) => aoAtualizarLigacoes(etapa.id,
            saidas.map((item) => item === alternativa ? { ...item, destino } : item))}
            options={etapas.filter((item) => item.id !== etapa?.id).map((item) => ({ value: item.id, label: item.titulo }))} /></>
          : <p>Vai para a próxima decisão.</p>}</div>
        {editavel && <button type="button" className="painel-bloco-link" onClick={() => aoAtualizarLigacoes(etapa.id,
          [...saidas.slice(0, indiceDecisao + 1), { origem: etapa.id, destino: alternativa?.destino || testeAtual.destino,
            tipo: 'T', teste: '', rotulo: '', x: Number(testeAtual.x ?? etapa.x ?? 280) + 180,
            y: Number(testeAtual.y ?? etapa.y ?? 160) + 130 }, ...saidas.slice(indiceDecisao + 1)])}>
          + Outra condição no Não</button>}
        <small>Cria um novo losango na saída Não. Para mais saídas, encadeie losangos.</small>
      </section>
      <CantosDecisao item={testeAtual} editavel={editavel} aoAtualizarLados={aoAtualizarLados} /></>}
    {tipo === 'decisao' && !decisaoSolta && editavel && <button type="button" className="painel-bloco-remover"
      onClick={() => aoRemoverEstrutura('decisao', etapa.id)}>Remover decisão do fluxo</button>}
    {fimAgrupado && etapasDoFim.length !== 1 && <><div className="painel-bloco-topo"><span>FIM</span></div>
      <h2>Fim</h2>
      {selecionado === 'fim-solto' ? <p>Ligue uma etapa sem saída a este marcador. Cada etapa guarda o próprio Fim; se ficarem na mesma posição, a tela mostra um só.</p>
        : <><p>Estas etapas encerram neste Fim. Mover o marcador move todas.</p>
          {etapasDoFim.map((item) => <p key={item.id}>{item.titulo}</p>)}</>}
    </>}
    {tipo === 'fim' && !fimAgrupado && !etapa && <><div className="painel-bloco-topo"><span>FIM</span></div>
      <h2>Fim do processo</h2><p>Adicione uma etapa para configurar o resultado e a confirmação do gestor.</p></>}
    {tipo === 'fim' && etapa && <><div className="painel-bloco-topo"><span>FIM</span></div><h2>Depois de “{etapa.titulo}”</h2>
      <section className="painel-bloco-secao"><h3>Resultado do processo</h3>
        {!etapa?.resultadoPadrao && <Alert severity="warning">Escolha o resultado antes de publicar o Protocolo.</Alert>}
        {[['P', '✓ Concluído'], ['N', '✕ Reprovado']].map(([valor, rotulo]) => <button key={valor} type="button"
          className={`painel-bloco-resultado${etapa?.resultadoPadrao === valor ? ' ativo' : ''}`} disabled={!editavel}
          onClick={() => aoAtualizar(etapa.id, { resultadoPadrao: valor })}><span className="painel-bloco-ponto" />{rotulo}<small>{valor === 'P' ? 'O processo terminou com êxito.' : 'O processo terminou sem aprovação.'}</small></button>)}
      </section><section className="painel-bloco-secao"><h3>Documentos deste caminho</h3>
        {documentosCaminho.length ? documentosCaminho.map((id, indice) => <div className="painel-bloco-cartao" key={`${id}-${indice}`}>
          {dados?.documentos?.find((item) => item.idVersao === id)?.titulo || 'Modelo de documento'}</div>) : <p>Nenhum documento configurado.</p>}
      </section></>}
    {tipo === 'fim' && etapa && <><div className="painel-bloco-topo"><span>GESTOR CONFIRMA</span></div>
      <section className="painel-bloco-secao"><h3>Confirmação do gestor</h3><label className="painel-bloco-switch" htmlFor="gestor-confirma-processo">
        <Switch id="gestor-confirma-processo" checked={Boolean(dados?.gestorFinaliza)} disabled={!editavel}
          onChange={(evento) => aoAtualizarConclusao?.(evento.target.checked)} /> Exigir confirmação para encerrar o processo</label></section>
      <section className="painel-bloco-secao"><h3>Gestores elegíveis</h3>
        <EditorRegras regras={dados?.gestoresElegiveis || []} papel="R" catalogo={catalogo} etapas={etapas}
          inicial editavel={editavel} aoAlterar={aoAtualizarGestores} />
      </section></>}
  </div>;
}
