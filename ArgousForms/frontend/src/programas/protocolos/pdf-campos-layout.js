export const APRESENTACAO_PADRAO = Object.freeze({
  fonte: 'HELVETICA',
  cor: '#000000',
  tamanho: 12,
  negrito: false,
  italico: false,
  sublinhado: false,
  alinhamento: 'E',
  vertical: 'B',
  excesso: 'REDUZIR',
});

export function apresentacaoCampo(campo) {
  return { ...APRESENTACAO_PADRAO, ...campo.apresentacao };
}

const arredondar = (valor) => Math.round(valor * 100) / 100;
export const MM_PARA_PT = 72 / 25.4;

function dentroDosLimites(campos, ids, limites) {
  if (!limites) return true;
  return campos.filter((campo) => ids.has(campo.id)).every((campo) => campo.x >= -0.01 && campo.y >= -0.01
    && campo.x + campo.largura <= limites.largura + 0.01 && campo.y + campo.altura <= limites.altura + 0.01);
}

export function alinharCampos(campos, selecionados, direcao, limites) {
  const ids = new Set(selecionados);
  const grupo = campos.filter((campo) => ids.has(campo.id));
  if (grupo.length < 2 || grupo.some((campo) => campo.pagina !== grupo[0].pagina)) return campos;
  const referencia = grupo.find((campo) => campo.id === selecionados[0]);
  if (!referencia) return campos;

  const alterados = campos.map((campo) => {
    if (!ids.has(campo.id)) return campo;
    if (direcao === 'topo') return { ...campo, y: referencia.y };
    if (direcao === 'baixo') return { ...campo, y: arredondar(referencia.y + referencia.altura - campo.altura) };
    if (direcao === 'esquerda') return { ...campo, x: referencia.x };
    if (direcao === 'centro') return { ...campo, x: arredondar(referencia.x + (referencia.largura - campo.largura) / 2) };
    if (direcao === 'direita') return { ...campo, x: arredondar(referencia.x + referencia.largura - campo.largura) };
    return campo;
  });
  if (dentroDosLimites(alterados, ids, limites)) return alterados;
  return campos;
}

export function igualarCampos(campos, selecionados, dimensao, limites) {
  const ids = new Set(selecionados);
  const grupo = campos.filter((campo) => ids.has(campo.id));
  if (grupo.length < 2 || grupo.some((campo) => campo.pagina !== grupo[0].pagina)) return campos;
  const referencia = grupo.find((campo) => campo.id === selecionados[0]);
  if (!referencia) return campos;
  const alterados = campos.map((campo) => {
    if (!ids.has(campo.id)) return campo;
    if (dimensao === 'largura') return { ...campo, largura: arredondar(referencia.largura) };
    if (dimensao === 'altura') return { ...campo, altura: arredondar(referencia.altura) };
    return campo;
  });
  if (dentroDosLimites(alterados, ids, limites)) return alterados;
  return campos;
}

export function distribuirCampos(campos, selecionados, eixo, limites) {
  if (selecionados.length < 3) return campos;
  const ids = new Set(selecionados);
  const ordenados = selecionados.map((id) => campos.find((campo) => campo.id === id)).filter(Boolean);
  if (ordenados.length < 3 || ordenados.some((campo) => campo.pagina !== ordenados[0].pagina)) return campos;
  const primeiro = ordenados[0];
  const ultimo = ordenados[ordenados.length - 1];
  const meio = ordenados.slice(1, -1).sort((a, b) => (eixo === 'horizontal' ? a.x - b.x : a.y - b.y));
  let alterados = [...campos];
  if (eixo === 'horizontal') {
    const inicio = primeiro.x + primeiro.largura;
    const fim = ultimo.x;
    const larguraMeio = meio.reduce((soma, campo) => soma + campo.largura, 0);
    const espaco = fim - inicio - larguraMeio;
    if (espaco <= 0 || meio.length === 0) return campos;
    const gap = espaco / (meio.length + 1);
    const posicoes = new Map();
    let x = inicio + gap;
    for (const item of meio) {
      posicoes.set(item.id, arredondar(x));
      x += item.largura + gap;
    }
    alterados = alterados.map((campo) => (posicoes.has(campo.id) ? { ...campo, x: posicoes.get(campo.id) } : campo));
  } else {
    const inicio = primeiro.y + primeiro.altura;
    const fim = ultimo.y;
    const alturaMeio = meio.reduce((soma, campo) => soma + campo.altura, 0);
    const espaco = fim - inicio - alturaMeio;
    if (espaco <= 0 || meio.length === 0) return campos;
    const gap = espaco / (meio.length + 1);
    const posicoes = new Map();
    let y = inicio + gap;
    for (const item of meio) {
      posicoes.set(item.id, arredondar(y));
      y += item.altura + gap;
    }
    alterados = alterados.map((campo) => (posicoes.has(campo.id) ? { ...campo, y: posicoes.get(campo.id) } : campo));
  }
  if (dentroDosLimites(alterados, ids, limites)) return alterados;
  return campos;
}

export function moverCamposComSetas(campos, selecionados, direcao, limites, passo = 1) {
  const ids = new Set(selecionados);
  const grupo = campos.filter((campo) => ids.has(campo.id));
  if (!grupo.length || !limites || grupo.some((campo) => campo.pagina !== grupo[0].pagina)) return campos;
  let dx = 0;
  let dy = 0;
  const deslocamento = Math.max(0, passo);
  if (direcao === 'ArrowLeft') dx = -Math.min(deslocamento, Math.min(...grupo.map((campo) => campo.x)));
  if (direcao === 'ArrowRight') dx = Math.min(deslocamento, Math.min(...grupo.map((campo) => limites.largura - campo.x - campo.largura)));
  if (direcao === 'ArrowUp') dy = -Math.min(deslocamento, Math.min(...grupo.map((campo) => campo.y)));
  if (direcao === 'ArrowDown') dy = Math.min(deslocamento, Math.min(...grupo.map((campo) => limites.altura - campo.y - campo.altura)));
  if (!dx && !dy) return campos;
  return campos.map((campo) => ids.has(campo.id)
    ? { ...campo, x: arredondar(campo.x + dx), y: arredondar(campo.y + dy) } : campo);
}

export function estiloCombinado(campos, selecionados) {
  const grupo = campos.filter((campo) => selecionados.includes(campo.id) && !campo.campoPdf);
  if (!grupo.length) return null;
  const estilos = grupo.map(apresentacaoCampo);
  const combinar = (chave, padrao) => {
    const valores = new Set(estilos.map((item) => item[chave] ?? padrao));
    return valores.size === 1 ? [...valores][0] : undefined;
  };
  return {
    fonte: combinar('fonte', 'HELVETICA'),
    tamanho: combinar('tamanho', 12),
    cor: combinar('cor', '#000000'),
    negrito: combinar('negrito', false),
    italico: combinar('italico', false),
    sublinhado: combinar('sublinhado', false),
    alinhamento: combinar('alinhamento', 'E'),
    vertical: combinar('vertical', 'B'),
    excesso: combinar('excesso', 'REDUZIR'),
    fundo: combinar('fundo', 'T'),
  };
}
