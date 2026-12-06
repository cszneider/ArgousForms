'use client';

import { useEffect, useRef, useState } from 'react';
import { Button, Dialog, DialogActions, DialogContent, DialogContentText, DialogTitle } from '@mui/material';

let solicitarConfirmacao = null;

export function confirmar({ titulo, mensagem, textoConfirmar = 'Confirmar', textoCancelar = 'Cancelar', perigo = false }) {
  return new Promise((resolve) => {
    if (!solicitarConfirmacao) return resolve(false);
    solicitarConfirmacao({ titulo, mensagem, textoConfirmar, textoCancelar, perigo, resolve,
      origem: document.activeElement });
  });
}

export function ProvedorConfirmacao({ children }) {
  const [pedido, setPedido] = useState(null);
  const fila = useRef([]);
  const aberto = useRef(false);
  const cancelarRef = useRef(null);
  const temporizador = useRef(null);

  useEffect(() => {
    solicitarConfirmacao = (novoPedido) => {
      fila.current.push(novoPedido);
      if (!aberto.current) {
        aberto.current = true;
        setPedido(fila.current.shift());
      }
    };
    return () => {
      solicitarConfirmacao = null;
      clearTimeout(temporizador.current);
      fila.current.forEach((pendente) => pendente.resolve(false));
      fila.current = [];
    };
  }, []);

  useEffect(() => {
    if (!pedido) return;
    const quadro = requestAnimationFrame(() => cancelarRef.current?.focus());
    return () => cancelAnimationFrame(quadro);
  }, [pedido]);

  function concluir(aceito) {
    if (!pedido) return;
    pedido.resolve(aceito);
    setPedido(null);
    temporizador.current = setTimeout(() => {
      pedido.origem?.focus?.();
      const proximo = fila.current.shift();
      if (proximo) setPedido(proximo);
      else aberto.current = false;
    }, 250);
  }

  return <>
    {children}
    <Dialog open={Boolean(pedido)} onClose={() => concluir(false)} aria-labelledby="confirmacao-titulo"
      aria-describedby="confirmacao-mensagem" maxWidth="xs" fullWidth>
      <DialogTitle id="confirmacao-titulo">{pedido?.titulo}</DialogTitle>
      <DialogContent><DialogContentText id="confirmacao-mensagem">{pedido?.mensagem}</DialogContentText></DialogContent>
      <DialogActions>
        <Button ref={cancelarRef} type="button" onClick={() => concluir(false)}>{pedido?.textoCancelar}</Button>
        <Button type="button" variant="contained" color={pedido?.perigo ? 'error' : 'primary'} onClick={() => concluir(true)}>{pedido?.textoConfirmar}</Button>
      </DialogActions>
    </Dialog>
  </>;
}
