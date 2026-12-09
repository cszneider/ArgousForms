/** Cálculo de percurso no cliente (T15); o back será fonte da verdade quando expuser `foraDoPercurso`. */

export function idEtapaInicial( fluxo ) {
  const valor = fluxo?.idEtapaInicial ?? fluxo?.inicio;
  return valor === null || valor === undefined ? null : valor;
}

export function etapasAlcancaveis( fluxo ) {
  const inicio = idEtapaInicial( fluxo );
  const ligacoes = fluxo?.ligacoes || [];
  if( !inicio ) return new Set();
  const alcancaveis = new Set( [ inicio ] );
  const fila = [ inicio ];
  for( let indice = 0; indice < fila.length; indice++ ) {
    for( const ligacao of ligacoes.filter( ( item ) => item.origem === fila[ indice ] ) ) {
      if( !alcancaveis.has( ligacao.destino ) ) {
        alcancaveis.add( ligacao.destino );
        fila.push( ligacao.destino );
      }
    }
  }
  return alcancaveis;
}

export function etapasComPercurso( fluxo ) {
  const inicio = idEtapaInicial( fluxo );
  const alcancaveis = etapasAlcancaveis( fluxo );
  return ( fluxo?.etapas || [] ).map( ( etapa ) => {
    const foraDoPercurso = fluxo?.etapas?.length
      ? ( inicio ? !alcancaveis.has( etapa.id ) : true )
      : false;
    const foraDoPercursoServidor = etapa.foraDoPercurso;
    return { ...etapa,
      foraDoPercurso: foraDoPercursoServidor === undefined ? foraDoPercurso : Boolean( foraDoPercursoServidor ) };
  } );
}

export function normalizarFluxoConsultado( fluxo ) {
  if( !fluxo ) return fluxo;
  const inicio = idEtapaInicial( fluxo );
  const inicioX = fluxo.inicioX ?? 340;
  const inicioY = fluxo.inicioY ?? 40;
  return { ...fluxo, idEtapaInicial: inicio, inicio,
    inicioX: inicioX === null ? 340 : Number( inicioX ),
    inicioY: inicioY === null ? 40 : Number( inicioY ),
    etapas: etapasComPercurso( fluxo ) };
}