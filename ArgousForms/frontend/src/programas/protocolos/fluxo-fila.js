/** Fila serial de gravações — ações do usuário não são descartadas (T15). */

export function criarFilaGravacao() {
  const fila = [];
  let executando = false;
  const ouvintes = new Set();

  function notificar() {
    const estado = { executando, pendente: fila.length };
    ouvintes.forEach( ( ouvinte ) => ouvinte( estado ) );
  }

  async function processar() {
    if( executando ) return;
    executando = true;
    notificar();
    while( fila.length ) {
      const tarefa = fila.shift();
      notificar();
      try {
        await tarefa();
      } catch {
        /* erro tratado dentro da tarefa */
      }
    }
    executando = false;
    notificar();
  }

  return {
    onEstado( ouvinte ) {
      ouvintes.add( ouvinte );
      ouvinte( { executando, pendente: fila.length } );
      return () => ouvintes.delete( ouvinte );
    },
    enfileirar( tarefa ) {
      fila.push( tarefa );
      notificar();
      processar();
    },
  };
}