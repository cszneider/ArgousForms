/** Formato aceito por SALVAR_GESTORES_ELEGIVEIS_PROTOCOLO (sem tpPapel/tpReferencia; ids como texto). */
export function regrasGestoresParaApi(regras) {
  return (regras || []).map((regra) => {
    const api = {};
    if (regra.idUsuarioSistema) api.idUsuarioSistema = String(regra.idUsuarioSistema);
    if (regra.idGrupo != null && regra.idGrupo !== '') api.idGrupo = String(regra.idGrupo);
    if (regra.cdTagGrupo) api.cdTagGrupo = String(regra.cdTagGrupo);
    if (regra.cdTagUsuario) api.cdTagUsuario = String(regra.cdTagUsuario);
    if (regra.cdTagVinculo) api.cdTagVinculo = String(regra.cdTagVinculo);
    return api;
  }).filter((item) => Object.keys(item).length > 0);
}