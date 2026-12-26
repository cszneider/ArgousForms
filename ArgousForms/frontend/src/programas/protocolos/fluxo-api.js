import { createId } from '../../utils/uid.js';
import { executar } from '../login/autenticacao.js';

export function operacaoIndisponivel( erro ) {
  return erro?.codigo === 'OPERACAO_NAO_ENCONTRADA' || erro?.statusCode === 404;
}

async function tentar( operacao, dados ) {
  try {
    return { ok: true, dados: await executar( operacao, dados ) };
  } catch ( erro ) {
    if( operacaoIndisponivel( erro ) ) return { ok: false, pendenteBackend: true, erro };
    throw erro;
  }
}

export function salvarPosicoes( idProtocolo, idVersao, posicoes ) {
  return executar( 'SALVAR_POSICOES_FLUXO_PROTOCOLO', { idProtocolo, idVersao, posicoes } );
}

export async function incluirDecisaoSolta( idProtocolo, decisao ) {
  const resultado = await tentar( 'INCLUIR_DECISAO_SOLTA_FLUXO_PROTOCOLO', { idProtocolo, ...decisao } );
  if( resultado.ok ) return { persistido: true, ...resultado.dados };
  return { persistido: false, pendenteBackend: true };
}

export async function ligarEntradaDecisao( idProtocolo, tipoOrigem, idOrigem, idDecisao ) {
  const resultado = await tentar( 'LIGAR_ENTRADA_DECISAO_FLUXO_PROTOCOLO', { idProtocolo, tipoOrigem, idOrigem, idDecisao } );
  if( resultado.ok ) return { persistido: true, ...resultado.dados };
  return { persistido: false, pendenteBackend: true };
}

export async function salvarVisao( idProtocolo, idVersao, visao ) {
  const resultado = await tentar( 'SALVAR_VISAO_FLUXO_PROTOCOLO', { idProtocolo, idVersao, ...visao } );
  if( resultado.ok ) return { persistido: true, ...resultado.dados };
  return { persistido: false, pendenteBackend: true };
}

export async function salvarTipoLigacao( idProtocolo, tipoLigacao ) {
  const resultado = await tentar( 'SALVAR_TIPO_LIGACAO_FLUXO_PROTOCOLO', { idProtocolo, tipoLigacao } );
  if( resultado.ok ) return { persistido: true, ...resultado.dados };
  return { persistido: false, pendenteBackend: true };
}

export async function salvarLadosEtapa( idProtocolo, idVersao, idEtapa, lados ) {
  const resultado = await tentar( 'SALVAR_LADOS_ETAPA_FLUXO_PROTOCOLO', { idProtocolo, idVersao, idEtapa, ...lados } );
  if( resultado.ok ) return { persistido: true, ...resultado.dados };
  return { persistido: false, pendenteBackend: true };
}

export async function salvarLadosDecisao( idProtocolo, idDecisao, lados ) {
  const resultado = await tentar( 'SALVAR_LADOS_DECISAO_FLUXO_PROTOCOLO', { idProtocolo, idDecisao, ...lados } );
  if( resultado.ok ) return { persistido: true, ...resultado.dados };
  return { persistido: false, pendenteBackend: true };
}

export async function excluirDecisaoSolta( idProtocolo, idDecisao ) {
  const resultado = await tentar( 'EXCLUIR_DECISAO_SOLTA_FLUXO_PROTOCOLO', { idProtocolo, idDecisao } );
  return resultado.ok ? { persistido: true, ...resultado.dados } : { persistido: false, pendenteBackend: true };
}

export async function incluirEtapa( idProtocolo, etapa ) {
  const resultado = await tentar( 'INCLUIR_ETAPA_FLUXO_PROTOCOLO', { idProtocolo, ...etapa } );
  if( resultado.ok ) return { ...resultado.dados, persistido: true };
  const idEtapa = etapa.id || etapa.idCliente || createId();
  return { idEtapa, idCliente: etapa.idCliente, formularioId: null, persistido: false, pendenteBackend: true };
}

export async function alterarEtapa( idProtocolo, idEtapa, alteracoes ) {
  const resultado = await tentar( 'ALTERAR_ETAPA_FLUXO_PROTOCOLO', { idProtocolo, idEtapa, ...alteracoes } );
  return resultado.ok ? { persistido: true, ...resultado.dados } : { persistido: false, pendenteBackend: true };
}

export async function excluirEtapa( idProtocolo, idEtapa ) {
  const resultado = await tentar( 'EXCLUIR_ETAPA_FLUXO_PROTOCOLO', { idProtocolo, idEtapa } );
  return resultado.ok ? { persistido: true, ...resultado.dados } : { persistido: false, pendenteBackend: true };
}

export async function definirEtapaInicial( idProtocolo, idEtapa ) {
  const resultado = await tentar( 'DEFINIR_ETAPA_INICIAL_PROTOCOLO', { idProtocolo, idEtapa } );
  return resultado.ok ? { idEtapaInicial: resultado.dados?.idEtapaInicial ?? idEtapa, persistido: true }
    : { idEtapaInicial: idEtapa, persistido: false, pendenteBackend: true };
}

export async function definirSaidasEtapa( idProtocolo, idOrigem, saidas ) {
  const resultado = await tentar( 'DEFINIR_SAIDAS_ETAPA_FLUXO_PROTOCOLO', { idProtocolo, idOrigem, saidas } );
  if( resultado.ok ) return { persistido: true, idOrigem, saidas: resultado.dados?.saidas || saidas };
  return { persistido: false, pendenteBackend: true, idOrigem, saidas };
}

/** Compatibilidade até as operações incrementais existirem no resolver. */
export async function salvarFluxoCompleto( idProtocolo, fluxo ) {
  return executar( 'SALVAR_FLUXO_PROTOCOLO', { idProtocolo,
    etapas: fluxo.etapas,
    ligacoes: fluxo.ligacoes,
    inicio: fluxo.idEtapaInicial ?? fluxo.inicio ?? null } );
}

export function verificarRascunho( idProtocolo ) {
  return tentar( 'VERIFICAR_RASCUNHO_PROTOCOLO', { idProtocolo } ).then( ( resultado ) => ( resultado.ok ? resultado.dados : null ) );
}