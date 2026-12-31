'use client';

// T50: condição de uma regra ("Mostrar este campo" no formulário e direcionamento de quem executa).
// Formato: { modo: 'T'|'Q', regras: [{ idVariavel, operador: E|N|C|>|>=|<|<=, valor, moeda? }] }.
// Mesmos operadores por tipo que o banco aceita (Processos.erro_condicao).
import { Alert, FormControlLabel, MenuItem, Radio, RadioGroup, TextField } from '@mui/material';
import { useI18n } from '../../components/i18n/i18n.js';
import './condicao-regra.css';

const NUMERO = [['E', 'igual a'], ['N', 'diferente de'], ['>', 'maior que'], ['>=', 'maior ou igual a'], ['<', 'menor que'], ['<=', 'menor ou igual a']];
const TEMPO = [['E', 'é'], ['N', 'não é'], ['>', 'depois de'], ['>=', 'a partir de'], ['<', 'antes de'], ['<=', 'até']];
const IGUAL = [['E', 'é'], ['N', 'não é']];
export const OPERADORES_POR_TIPO = { I: NUMERO, R: NUMERO, V: NUMERO, D: TEMPO, H: TEMPO, T: TEMPO, S: IGUAL, M: IGUAL, B: IGUAL, O: IGUAL, C: [['C', 'contém']] };

export function opcoesDoCampo(tipo, opcoes) {
  if (tipo === 'B') return [{ codigo: 'S', rotulo: 'Sim' }, { codigo: 'N', rotulo: 'Não' }];
  return (opcoes || []).filter((opcao) => opcao.codigo && opcao.ativa !== false);
}

const comOpcoes = (campo) => ['B', 'O', 'C'].includes(campo.tipo) || (campo.tipo === 'M' && opcoesDoCampo(campo.tipo, campo.opcoes).length > 0);

function valorPadrao(campo) {
  return comOpcoes(campo) ? opcoesDoCampo(campo.tipo, campo.opcoes)[0]?.codigo || '' : '';
}

function deslocamentoLocal() {
  const minutos = -new Date().getTimezoneOffset();
  const sinal = minutos >= 0 ? '+' : '-';
  const abs = Math.abs(minutos);
  return `${sinal}${String(Math.floor(abs / 60)).padStart(2, '0')}:${String(abs % 60).padStart(2, '0')}`;
}

export function montarCondicao(campo, operador, valor, moeda) {
  const operadores = OPERADORES_POR_TIPO[campo.tipo] || IGUAL;
  const op = operadores.some(([codigo]) => codigo === operador) ? operador : operadores[0][0];
  let vl = valor ?? valorPadrao(campo);
  if (comOpcoes(campo) && !opcoesDoCampo(campo.tipo, campo.opcoes).some((opcao) => opcao.codigo === vl)) vl = valorPadrao(campo);
  const regra = { idVariavel: campo.id, operador: op, valor: vl };
  if (campo.tipo === 'V') regra.moeda = (moeda || campo.moeda || 'BRL').toUpperCase();
  return { modo: 'T', regras: [regra] };
}

function textoValor(campo, regra) {
  if (!campo) return regra.valor;
  if (comOpcoes(campo)) return opcoesDoCampo(campo.tipo, campo.opcoes).find((opcao) => opcao.codigo === regra.valor)?.rotulo || regra.valor;
  if (['I', 'R', 'V'].includes(campo.tipo) && regra.valor !== '' && !Number.isNaN(Number(regra.valor))) {
    const numero = Number(regra.valor).toLocaleString('pt-BR', campo.tipo === 'I' ? {} : { minimumFractionDigits: 2, maximumFractionDigits: 6 });
    return campo.tipo === 'V' ? `${regra.moeda || ''} ${numero}`.trim() : numero;
  }
  if (campo.tipo === 'D' && /^\d{4}-\d{2}-\d{2}$/.test(regra.valor)) return regra.valor.split('-').reverse().join('/');
  if (campo.tipo === 'T' && /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/.test(regra.valor)) return `${regra.valor.slice(0, 10).split('-').reverse().join('/')} ${regra.valor.slice(11, 16)}`;
  return regra.valor;
}

// "Unidade é Hospital"; nulo quando a condição está vazia (vale sempre).
export function resumoCondicao(condicao, campos) {
  const regras = condicao?.regras || [];
  if (!regras.length) return null;
  return regras.map((regra) => {
    const campo = campos.find((item) => item.id === regra.idVariavel);
    const operador = (OPERADORES_POR_TIPO[campo?.tipo] || [...NUMERO, ['C', 'contém']]).find(([codigo]) => codigo === regra.operador)?.[1] || regra.operador;
    return `${campo?.nome || 'Campo'} ${operador} ${textoValor(campo, regra)}`;
  }).join(condicao.modo === 'Q' ? ' ou ' : ' e ');
}

function numero(texto) {
  const valor = String(texto ?? '').trim();
  if (/^-?\d+(\.\d+)?$/.test(valor)) return Number(valor);
  if (/,/.test(valor)) return Number(valor.replace(/\./g, '').replace(',', '.'));
  return Number(valor);
}

function comparar(a, b, operador) {
  if (operador === 'E') return a === b;
  if (operador === 'N') return a !== b;
  if (operador === '>') return a > b;
  if (operador === '>=') return a >= b;
  if (operador === '<') return a < b;
  if (operador === '<=') return a <= b;
  return false;
}

// Mesma regra do back: campo vazio deixa a regra falsa.
export function avaliarRegra(regra, tipo, atual) {
  if (atual == null || atual === '') return false;
  if (tipo === 'C') return regra.operador === 'C' && Array.isArray(atual) && atual.includes(regra.valor);
  if (tipo === 'V') {
    if (atual.valor == null || atual.valor === '') return false;
    if (String(atual.moeda || '').toUpperCase() !== String(regra.moeda || '').toUpperCase()) return false;
    return comparar(numero(atual.valor), numero(regra.valor), regra.operador);
  }
  if (tipo === 'I' || tipo === 'R') return comparar(numero(atual), numero(regra.valor), regra.operador);
  if (tipo === 'H') {
    const segundos = (texto) => String(texto).trim().slice(0, 8).padEnd(8, ':00').slice(0, 8);
    return comparar(segundos(atual), segundos(regra.valor), regra.operador);
  }
  if (tipo === 'T') return comparar(new Date(atual).getTime(), new Date(regra.valor).getTime(), regra.operador);
  if (tipo === 'D') return comparar(String(atual).slice(0, 10), String(regra.valor), regra.operador);
  if (tipo === 'S') return comparar(String(atual).trim().toLocaleLowerCase('pt-BR'), String(regra.valor).trim().toLocaleLowerCase('pt-BR'), regra.operador);
  const codigo = tipo === 'B' && typeof atual === 'boolean' ? (atual ? 'S' : 'N') : String(atual);
  return comparar(codigo, String(regra.valor), regra.operador);
}

export function avaliarCondicao(condicao, valorDoCampo) {
  const regras = condicao?.regras;
  if (!regras?.length) return true;
  const qualquer = condicao.modo === 'Q';
  for (const regra of regras) {
    const atende = valorDoCampo(regra);
    if (qualquer && atende) return true;
    if (!qualquer && !atende) return false;
  }
  return !qualquer;
}

function CampoValor({ campo, regra, editavel, aoMudar }) {
  const { t } = useI18n();
  const comum = { size: 'small', label: t('Valor'), disabled: !editavel, fullWidth: true };
  if (comOpcoes(campo)) return <TextField select {...comum} value={regra.valor} onChange={(evento) => aoMudar(evento.target.value)}>
    {opcoesDoCampo(campo.tipo, campo.opcoes).map((opcao) => <MenuItem key={opcao.codigo} value={opcao.codigo}>{opcao.rotulo}</MenuItem>)}
  </TextField>;
  if (['I', 'R', 'V'].includes(campo.tipo)) return <TextField {...comum} type="number" value={regra.valor}
    slotProps={{ htmlInput: { step: campo.tipo === 'I' ? 1 : 'any' } }} onChange={(evento) => aoMudar(evento.target.value)} />;
  if (campo.tipo === 'D') return <TextField {...comum} type="date" value={regra.valor} slotProps={{ inputLabel: { shrink: true } }}
    onChange={(evento) => aoMudar(evento.target.value)} />;
  if (campo.tipo === 'H') return <TextField {...comum} type="time" value={regra.valor} slotProps={{ inputLabel: { shrink: true } }}
    onChange={(evento) => aoMudar(evento.target.value)} />;
  if (campo.tipo === 'T') return <TextField {...comum} type="datetime-local" value={String(regra.valor || '').slice(0, 16)} slotProps={{ inputLabel: { shrink: true } }}
    onChange={(evento) => aoMudar(evento.target.value ? evento.target.value + deslocamentoLocal() : '')} />;
  return <TextField {...comum} value={regra.valor} onChange={(evento) => aoMudar(evento.target.value)} />;
}

// Editor de uma condição: Sempre / Só quando [Campo][Condição][Valor].
// campos: [{ id, nome, tipo, opcoes?, moeda? }] já filtrados pelo chamador.
export function EditorCondicao({ condicao, campos, editavel, aoMudar, rotuloQuando = 'Só quando…', semCampos, ajuda, aviso }) {
  const { t } = useI18n();
  const regra = condicao?.regras?.[0] || null;
  const campo = regra ? campos.find((item) => item.id === regra.idVariavel) : null;
  const quando = Boolean(regra);
  return <div className="condicao-regra">
    <RadioGroup value={quando ? 'Q' : 'S'} onChange={(evento) => {
      if (evento.target.value === 'S') aoMudar(null);
      else if (campos.length) aoMudar(montarCondicao(campos[0]));
    }}>
      <FormControlLabel value="S" control={<Radio size="small" disabled={!editavel} />} label={t('Sempre')} />
      <FormControlLabel value="Q" control={<Radio size="small" disabled={!editavel || !campos.length} />} label={t(rotuloQuando)} />
    </RadioGroup>
    {!campos.length && semCampos && <p className="condicao-regra-nota">{semCampos}</p>}
    {quando && <div className="condicao-regra-corpo">
      <TextField select size="small" label={t('Campo')} value={campo ? regra.idVariavel : ''} disabled={!editavel} fullWidth
        onChange={(evento) => { const novo = campos.find((item) => item.id === evento.target.value); if (novo) aoMudar(montarCondicao(novo)); }}>
        {campos.map((item) => <MenuItem key={item.id} value={item.id}>{item.nome}</MenuItem>)}
      </TextField>
      {campo && <div className="condicao-regra-linha">
        <TextField select size="small" label={t('Condição')} value={regra.operador} disabled={!editavel}
          onChange={(evento) => aoMudar(montarCondicao(campo, evento.target.value, regra.valor, regra.moeda))}>
          {(OPERADORES_POR_TIPO[campo.tipo] || IGUAL).map(([codigo, rotulo]) => <MenuItem key={codigo} value={codigo}>{t(rotulo)}</MenuItem>)}
        </TextField>
        {campo.tipo === 'V' && <TextField size="small" label={t('Moeda')} value={regra.moeda || ''} disabled={!editavel} className="condicao-regra-moeda"
          slotProps={{ htmlInput: { maxLength: 3 } }}
          onChange={(evento) => aoMudar(montarCondicao(campo, regra.operador, regra.valor, evento.target.value.replace(/[^a-z]/gi, '')))} />}
        <CampoValor campo={campo} regra={regra} editavel={editavel}
          aoMudar={(valor) => aoMudar(montarCondicao(campo, regra.operador, valor, regra.moeda))} />
      </div>}
      {!campo && <Alert severity="warning">{aviso || t('O campo da condição não existe mais. Escolha outro.')}</Alert>}
      {ajuda}
    </div>}
  </div>;
}
