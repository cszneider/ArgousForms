'use client';

import { useEffect, useState } from 'react';
import { Alert, Button, Checkbox, CircularProgress, Dialog, DialogActions, DialogContent, DialogTitle, FormControl, FormControlLabel, FormGroup, FormHelperText, InputLabel, MenuItem, Radio, RadioGroup, Select, Switch, TextField } from '@mui/material';
import { executar } from '../login/autenticacao.js';
import { useI18n } from '../../components/i18n/i18n.js';
import { formatarValorExemplo, normalizarValorTexto } from '../protocolos/variavel-texto.js';
import '../protocolos/formulario-container.css';
import PreviaDocumento from './previa-documento.js';
import AssinarConcluir from './assinar-concluir.js';
import { avaliarCondicao, avaliarRegra } from '../protocolos/condicao-regra.js';
import { AvisosEtapa, DialogoAcaoEtapa, MenuAcoesEtapa } from './acoes-etapa.js';

function textoNoCaminho(raiz, caminho) {
  const valor = String(caminho || '').split('.').reduce((atual, parte) => atual && typeof atual === 'object' ? atual[parte] : undefined, raiz);
  return valor == null || typeof valor === 'object' ? null : String(valor);
}

function valorInicial(campo) {
  if (campo.tipo === 'C') return Array.isArray(campo.valor) ? campo.valor : [];
  if (campo.tipo === 'V') return campo.valor == null ? { moeda: campo.moeda || '', valor: '' } : { moeda: campo.moeda || '', valor: String(campo.valor) };
  // T40: data automática ainda vazia vem proposta (Preenche); em Só exibe é só mostrada, o back grava ao salvar.
  if (campo.tipo === 'D' && campo.valor == null && campo.valorSugerido) return campo.valorSugerido;
  return campo.valor == null ? '' : campo.valor;
}

// T41: mesma regra do back (CondicaoCampoFormulario). Campo da regra fora desta etapa: o front não sabe o valor e mostra; o back decide ao gravar.
// T50: operadores > >= < <= e todos os tipos (condicao-regra.js).
function campoVisivel(campo, valores, campos) {
  return avaliarCondicao(campo.condicao, (regra) => {
    const controlador = campos.find((item) => item.id === regra.idVariavel);
    return controlador ? avaliarRegra(regra, controlador.tipo, valores[controlador.id]) : true;
  });
}

export default function FormularioEtapa({ idEtapa, idProcesso, numeroProcesso, modelosPrevia = [], aoFechar, aoSalvar }) {
  const { t } = useI18n();
  const [etapa, setEtapa] = useState(null);
  const [valores, setValores] = useState({});
  const [erro, setErro] = useState('');
  const [carregando, setCarregando] = useState(false);
  const [gravando, setGravando] = useState(false);
  const [campoEmEdicao, setCampoEmEdicao] = useState('');
  const [errosCampos, setErrosCampos] = useState({});
  const [alterado, setAlterado] = useState(false);
  const [confirmarFinalizacao, setConfirmarFinalizacao] = useState(false);
  const [erpFalhou, setErpFalhou] = useState({});
  const [previaAberta, setPreviaAberta] = useState(false);
  const [assinando, setAssinando] = useState(false);
  const [acao, setAcao] = useState('');

  async function carregar() {
    setCarregando(true);
    setErro('');
    try {
      const dados = await executar('CONSULTAR_ETAPA_PROCESSO', { idEtapa });
      setEtapa(dados);
      setValores(Object.fromEntries((dados.campos || []).map((campo) => [campo.id, valorInicial(campo)])));
      setAlterado(false);
    } catch (falha) { setErro(falha.message); }
    finally { setCarregando(false); }
  }

  useEffect(() => {
    if (!idEtapa) return;
    let cancelado = false;
    executar('CONSULTAR_ETAPA_PROCESSO', { idEtapa }).then((dados) => {
      if (!cancelado) {
        setEtapa(dados);
        setValores(Object.fromEntries((dados.campos || []).map((campo) => [campo.id, valorInicial(campo)])));
        setAlterado(false);
        setErro('');
      }
    }).catch((falha) => { if (!cancelado) setErro(falha.message); });
    return () => { cancelado = true; };
  }, [idEtapa]);

  async function assumir() {
    setGravando(true);
    setErro('');
    try { await executar('ASSUMIR_ETAPA_PROCESSO', { idEtapa }); await carregar(); aoSalvar?.(); }
    catch (falha) { setErro(falha.message); }
    finally { setGravando(false); }
  }

  async function salvar(completo = false) {
    setGravando(true);
    setErro('');
    try {
      const editaveis = {};
      const novosErros = {};
      for (const campo of etapa.campos || []) {
        if (campo.acesso !== 'E') continue;
        if (!campoVisivel(campo, valores, etapa.campos || [])) { editaveis[campo.id] = campo.tipo === 'C' ? [] : null; continue; }
        let valor = valores[campo.id];
        if (completo && campo.obrigatorio && (valor == null || valor === '' || campo.tipo === 'C' && !valor.length || campo.tipo === 'V' && (!valor.moeda || !valor.valor))) {
          novosErros[campo.id] = t('Campo obrigatório.');
        }
        if (campo.tipo === 'S' && valor && (completo || !errosCampos[campo.id])) {
          const resultado = normalizarValorTexto(valor, campo.definicao);
          if (resultado.erro && completo) novosErros[campo.id] = resultado.erro;
          else if (!resultado.erro) valor = resultado.valor;
        }
        editaveis[campo.id] = valor;
      }
      if (Object.keys(novosErros).length) { setErrosCampos(novosErros); return false; }
      await executar(completo ? 'SALVAR_ETAPA_COMPLETA' : 'SALVAR_ETAPA_PARCIAL', { idEtapa, valores: editaveis });
      await carregar();
      setErrosCampos({});
      aoSalvar?.();
      return true;
    } catch (falha) { setErro(falha.message); return false; }
    finally { setGravando(false); }
  }

  // T45: etapa que assina conclui pelo diálogo "Assinar e concluir"; o erro do back sobe para o diálogo.
  async function assinarEConcluir(extra) {
    if (!await salvar(true)) { setAssinando(false); return; }
    setGravando(true);
    try {
      await executar('FINALIZAR_ETAPA_PROCESSO', { idEtapa, ...extra });
      setAssinando(false);
      aoFechar();
      aoSalvar?.();
    } finally { setGravando(false); }
  }

  async function finalizar() {
    setConfirmarFinalizacao(false);
    if (!await salvar(true)) return;
    setGravando(true);
    try {
      await executar('FINALIZAR_ETAPA_PROCESSO', { idEtapa });
      aoFechar();
      aoSalvar?.();
    } catch (falha) { setErro(falha.message); }
    finally { setGravando(false); }
  }

  function marcarErp(itens, mensagem, falhou) {
    setErrosCampos((anteriores) => ({ ...anteriores, ...Object.fromEntries(itens.map((item) => [item.id, mensagem])) }));
    setErpFalhou((anteriores) => ({ ...anteriores, ...Object.fromEntries(itens.map((item) => [item.id, falhou])) }));
  }

  function limparValoresErp(itens) {
    if (!itens.length) return;
    setAlterado(true);
    setValores((anteriores) => ({ ...anteriores, ...Object.fromEntries(itens.map((item) => [item.id, valorInicial(item)])) }));
  }

  async function buscarErp(campoChave, chaveInformada) {
    const chave = String(chaveInformada ?? valores[campoChave.id] ?? '').trim();
    const dependentes = (etapa?.campos || []).filter((item) => item.definicao?.erp?.idVariavelChave === campoChave.id);
    if (!dependentes.length || !chave) return;
    const grupos = new Map();
    for (const item of dependentes) {
      const consulta = item.definicao.erp.consulta;
      if (!grupos.has(consulta)) grupos.set(consulta, []);
      grupos.get(consulta).push(item);
    }
    for (const [consulta, itens] of grupos) {
      try {
        const resposta = await executar('CONSULTAR_DADO_ERP', { idEtapa, codigo: consulta, parametros: { [campoChave.codigo]: chave } });
        if (resposta?.status === false || !resposta?.dados) {
          limparValoresErp(itens);
          marcarErp(itens, t('Não encontrado no ERP'), false);
          continue;
        }
        const atualizados = {};
        const erros = {};
        for (const item of itens) {
          const texto = textoNoCaminho(resposta.dados, item.definicao.erp.caminho);
          if (texto == null) {
            erros[item.id] = t('Não encontrado no ERP');
            atualizados[item.id] = valorInicial(item);
          } else atualizados[item.id] = texto;
        }
        setAlterado(true);
        setValores((anteriores) => ({ ...anteriores, ...atualizados }));
        setErrosCampos((anteriores) => ({ ...anteriores, ...erros, ...Object.fromEntries(itens.filter((item) => !erros[item.id]).map((item) => [item.id, ''])) }));
        setErpFalhou((anteriores) => ({ ...anteriores, ...Object.fromEntries(itens.map((item) => [item.id, false])) }));
      } catch (falha) {
        const naoEncontrado = falha.codigo === 'NAO_ENCONTRADO';
        if (naoEncontrado) limparValoresErp(itens);
        marcarErp(itens, t(naoEncontrado ? 'Não encontrado no ERP' : 'ERP indisponível, tente de novo'), !naoEncontrado);
      }
    }
  }

  function campoVisual(campo) {
    if (!campoVisivel(campo, valores, etapa.campos || [])) return null;
    const peloErp = Boolean(campo.definicao?.erp?.consulta);
    const editavel = etapa.podeEditar && campo.acesso === 'E' && !peloErp;
    const valor = valores[campo.id];
    const alterar = (novo) => {
      if (JSON.stringify(novo) !== JSON.stringify(valor)) setAlterado(true);
      setValores((anteriores) => ({ ...anteriores, [campo.id]: novo }));
      setErrosCampos((anteriores) => ({ ...anteriores, [campo.id]: '' }));
    };
    const dataAutomatica = campo.tipo === 'D' && campo.valor == null && campo.valorSugerido
      ? (campo.acesso === 'E' ? t('Data proposta automaticamente; pode trocar.') : t('Data automática: será gravada ao salvar.')) : '';
    const ajuda = errosCampos[campo.id] || (peloErp ? t('Preenchido pelo ERP') : '') || dataAutomatica || campo.textoAjuda || (campo.preenchidoEm ? `${t('Já preenchido em')} ${campo.preenchidoEm}` : '')
      || (campo.acesso === 'L' ? t('Somente leitura') : '');
    const repetirErp = erpFalhou[campo.id] ? <Button size="small" onClick={() => {
      const origem = etapa.campos?.find((item) => item.id === campo.definicao?.erp?.idVariavelChave);
      if (origem) buscarErp(origem);
    }}>{t('Tentar de novo')}</Button> : null;
    if (campo.tipo === 'O' || campo.tipo === 'C') {
      const opcoesDefinidas = campo.definicao?.opcoes || [];
      const codigosAnteriores = campo.tipo === 'O' ? [valor] : Array.isArray(valor) ? valor : [];
      const opcoes = [...opcoesDefinidas, ...codigosAnteriores.filter((codigo) => codigo && !opcoesDefinidas.some((opcao) => opcao.codigo === codigo))
        .map((codigo) => ({ codigo, rotulo: codigo, ativa: false }))].filter((opcao) => opcao.ativa !== false ||
        (campo.tipo === 'O' ? valor === opcao.codigo : Array.isArray(valor) && valor.includes(opcao.codigo)));
      const multiplas = Array.isArray(valor) ? valor : [];
      return <fieldset key={campo.id} style={{ border: '1px solid #ccd5dc', borderRadius: 8, padding: '8px 16px', margin: 0 }}>
        <legend>{campo.nome}{campo.obrigatorio ? ' *' : ''}</legend>
        {campo.tipo === 'O' && opcoes.filter((opcao) => opcao.ativa !== false).length > 5 ?
          <FormControl fullWidth size="small" error={Boolean(errosCampos[campo.id])}>
            <InputLabel id={`opcao-${campo.id}`}>{t('Escolha uma opção')}</InputLabel>
            <Select labelId={`opcao-${campo.id}`} label={t('Escolha uma opção')} value={valor || ''} disabled={!editavel}
              onChange={(evento) => alterar(evento.target.value)} onBlur={() => buscarErp(campo, valor)}>
              {!campo.obrigatorio && <MenuItem value="">{t('Nenhuma opção')}</MenuItem>}
              {opcoes.map((opcao) => <MenuItem key={opcao.codigo} value={opcao.codigo} disabled={opcao.ativa === false}>{opcao.rotulo}</MenuItem>)}
            </Select>
          </FormControl> : campo.tipo === 'O' ? <>
            <RadioGroup value={valor || ''} onChange={(evento) => alterar(evento.target.value)} onBlur={() => buscarErp(campo, valor)}>
              {!campo.obrigatorio && <FormControlLabel value="" control={<Radio disabled={!editavel} />} label={t('Nenhuma opção')} />}
              {opcoes.map((opcao) => <FormControlLabel key={opcao.codigo} value={opcao.codigo}
                control={<Radio disabled={!editavel || opcao.ativa === false} />} label={opcao.rotulo} />)}
            </RadioGroup>
          </> : <FormGroup onBlur={() => buscarErp(campo, valor)}>
            {opcoes.map((opcao) => <FormControlLabel key={opcao.codigo}
              control={<Checkbox checked={multiplas.includes(opcao.codigo)} disabled={!editavel}
                onChange={(evento) => alterar(evento.target.checked ? [...multiplas, opcao.codigo] : multiplas.filter((codigo) => codigo !== opcao.codigo))} />}
              label={opcao.rotulo} />)}
          </FormGroup>}
        {ajuda && <FormHelperText error={Boolean(errosCampos[campo.id])}>{ajuda}</FormHelperText>}
        {repetirErp}
      </fieldset>;
    }
    if (campo.tipo === 'B') return <div key={campo.id}>
      <FormControlLabel control={<Switch checked={valor === true} disabled={!editavel} onChange={(evento) => alterar(evento.target.checked)} onBlur={() => buscarErp(campo, valor)} />} label={campo.nome} />
      {ajuda && <FormHelperText error={Boolean(errosCampos[campo.id])}>{ajuda}</FormHelperText>}
      {repetirErp}
    </div>;
    if (campo.tipo === 'V') return <div key={campo.id} style={{ display: 'flex', gap: 12 }}>
      <TextField label={`${campo.nome} · ${t('Moeda')}`} value={valor?.moeda || ''} disabled={!editavel} onChange={(evento) => alterar({ ...valor, moeda: evento.target.value.toUpperCase() })} inputProps={{ maxLength: 3 }} sx={{ width: 120 }} />
      <TextField label={t('Valor')} value={valor?.valor || ''} disabled={!editavel} onChange={(evento) => alterar({ ...valor, valor: evento.target.value })}
        onBlur={() => buscarErp(campo, valor?.valor)} helperText={<>{ajuda}{repetirErp}</>} error={Boolean(errosCampos[campo.id])} fullWidth />
    </div>;
    const tipoHtml = { I: 'number', R: 'number', D: 'date' }[campo.tipo] || 'text';
    const mascara = campo.tipo === 'S' ? campo.definicao?.texto?.mascara || '' : '';
    const normalizado = mascara && valor && campoEmEdicao !== campo.id ? normalizarValorTexto(String(valor), campo.definicao) : null;
    const exibido = normalizado && !normalizado.erro ? formatarValorExemplo(normalizado.valor, mascara) : valor;
    return <TextField key={campo.id} label={campo.nome} value={exibido ?? ''} type={tipoHtml} disabled={!editavel} fullWidth
      onChange={(evento) => alterar(evento.target.value)} InputLabelProps={campo.tipo === 'D' ? { shrink: true } : undefined}
      onFocus={() => setCampoEmEdicao(campo.id)} onBlur={() => {
        setCampoEmEdicao('');
        if (campo.tipo === 'S' && valor) {
          const resultado = normalizarValorTexto(valor, campo.definicao);
          if (resultado.erro) { setErrosCampos((anteriores) => ({ ...anteriores, [campo.id]: resultado.erro })); return; }
          alterar(resultado.valor);
          buscarErp(campo, resultado.valor);
          return;
        }
        buscarErp(campo, valor);
      }}
      inputProps={campo.tipo === 'R' ? { step: 'any' } : undefined}
      error={Boolean(errosCampos[campo.id])}
      helperText={<>{ajuda || (campo.tipo === 'H' ? 'HH:mm:ss-03:00' : campo.tipo === 'T' ? 'AAAA-MM-DDTHH:mm:ss-03:00' : '')}{repetirErp}</>} />;
  }

  return <Dialog open={Boolean(idEtapa)} onClose={aoFechar} fullWidth maxWidth="md">
    <DialogTitle sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 2 }}>
      <span>{etapa?.titulo || t('Carregando formulário...')}</span>
      {modelosPrevia.length > 0 && (idProcesso || etapa?.idProcesso) && <Button size="small" variant="outlined" onClick={() => setPreviaAberta(true)}
        title={alterado ? t('A prévia mostra o que já está salvo.') : undefined}>{t('Ver documento')}</Button>}
    </DialogTitle>
    <DialogContent sx={{ display: 'grid', gap: 2, pt: '12px !important' }}>
      {erro && <Alert severity="error">{erro}</Alert>}
      {carregando && <CircularProgress size={24} />}
      {etapa && <>
        <AvisosEtapa etapa={etapa} t={t} />
        {etapa.situacao === 'S' && !alterado && <Alert severity="success">{t('Formulário salvo e validado.')}</Alert>}
        {etapa.situacao === 'S' && alterado && <Alert severity="warning">{t('O formulário foi alterado. Salve e valide novamente para confirmar os novos valores.')}</Alert>}
        {etapa.podeAssumir && <Alert severity="info">{t('Assuma esta etapa para preencher o formulário.')}</Alert>}
        {(etapa.itens?.length ? etapa.itens : (etapa.campos || []).map((campo) => ({ tipo: 'campo', idVariavel: campo.id }))).map((item, indice) => {
          if (item.tipo === 'S') return <h3 key={`item-${indice}`}>{item.titulo}</h3>;
          if (item.tipo === 'T') return <p key={`item-${indice}`} style={{ margin: 0 }}>{item.conteudo}</p>;
          if (item.tipo === 'D') return <hr key={`item-${indice}`} style={{ width: '100%', border: 0, borderTop: '1px solid #cbd5d0' }} />;
          if (item.tipo === 'C') {
            const colunas = item.divisao === '1' ? '1fr 2fr' : item.divisao === '3' ? '2fr 1fr' : '1fr 1fr';
            return <div key={`item-${indice}`} className="formulario-container-grade" style={{ display: 'grid', gridTemplateColumns: colunas, gap: 16, alignItems: 'start' }}>
              {[item.esquerda, item.direita].map((lado, posicao) => {
                const campo = lado ? etapa.campos?.find((entrada) => entrada.id === lado.idVariavel) : null;
                return <div key={posicao}>{campo ? campoVisual(campo) : null}</div>;
              })}
            </div>;
          }
          const campo = etapa.campos?.find((entrada) => entrada.id === item.idVariavel);
          return campo ? campoVisual(campo) : null;
        })}
      </>}
    </DialogContent>
    <DialogActions>
      <MenuAcoesEtapa etapa={etapa} desabilitado={gravando} t={t} aoEscolher={setAcao} />
      <span className="acoes-etapa-espaco" />
      <Button onClick={aoFechar}>{t('Fechar')}</Button>
      {etapa?.podeAssumir && <Button variant="contained" disabled={gravando} onClick={assumir}>{t('Assumir etapa')}</Button>}
      {etapa?.podeEditar && <Button variant="outlined" disabled={gravando} onClick={() => salvar(false)}>{t('Salvar')}</Button>}
      {etapa?.podeEditar && <Button variant="contained" disabled={gravando} onClick={() => salvar(true)}>{t('Salvar e validar')}</Button>}
      {etapa?.podeEditar && (etapa.assinaturas?.length
        ? <Button color="success" variant="contained" disabled={gravando} onClick={() => setAssinando(true)}>{t('Assinar e concluir')}</Button>
        : <Button color="success" variant="contained" disabled={gravando} onClick={() => setConfirmarFinalizacao(true)}>{t('Finalizar')}</Button>)}
    </DialogActions>
    <PreviaDocumento aberto={previaAberta} idProcesso={idProcesso || etapa?.idProcesso} numero={numeroProcesso} modelos={modelosPrevia} aoFechar={() => setPreviaAberta(false)} />
    <DialogoAcaoEtapa key={acao} acao={acao} etapa={etapa} idEtapa={idEtapa} alterado={alterado} t={t} aoFechar={() => setAcao('')}
      aoConcluir={() => { setAcao(''); aoFechar(); aoSalvar?.(); }} />
    <AssinarConcluir aberto={assinando} etapa={etapa} numeroProcesso={numeroProcesso} t={t} aoFechar={() => setAssinando(false)} aoConfirmar={assinarEConcluir} />
    <Dialog open={confirmarFinalizacao} onClose={() => setConfirmarFinalizacao(false)}>
      <DialogTitle>{t('Finalizar etapa?')}</DialogTitle>
      <DialogContent>{t('Os valores serão validados e a etapa será encaminhada. Esta ação não pode ser desfeita nesta tela.')}</DialogContent>
      <DialogActions>
        <Button onClick={() => setConfirmarFinalizacao(false)}>{t('Voltar')}</Button>
        <Button variant="contained" color="success" onClick={finalizar}>{t('Confirmar finalização')}</Button>
      </DialogActions>
    </Dialog>
  </Dialog>;
}
