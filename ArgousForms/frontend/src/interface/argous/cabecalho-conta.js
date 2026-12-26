import { useEffect, useState } from 'react';
import { Avatar } from '@mui/material';
import { Camera } from 'lucide-react';
import { executar } from '../../programas/login/autenticacao.js';

const iniciais = (nome) => (nome || '').trim().split(/\s+/).slice(0, 2).map((parte) => parte[0]).join('').toUpperCase();

export default function CabecalhoConta({ usuario, dados, organizacao, aba, aoPerfil, aoSeguranca, aoFoto }) {
  const [perfil, setPerfil] = useState(null);
  const [contexto, setContexto] = useState(null);
  const [fotoVersao, setFotoVersao] = useState(0);
  const [fotoFalhou, setFotoFalhou] = useState(false);

  useEffect(() => {
    if (dados && organizacao) return;
    let ativo = true;
    Promise.all([executar('CONSULTAR_CADASTRO'), executar('MEU_CONTEXTO_ORGANIZACAO')])
      .then(([cadastro, organizacaoAtual]) => { if (ativo) { setPerfil(cadastro); setContexto(organizacaoAtual); } })
      .catch(() => {});
    return () => { ativo = false; };
  }, [dados, organizacao]);
  useEffect(() => {
    const atualizar = () => { setFotoVersao(Date.now()); setFotoFalhou(false); };
    window.addEventListener('foto-perfil-alterada', atualizar);
    return () => window.removeEventListener('foto-perfil-alterada', atualizar);
  }, []);

  const cadastro = dados || perfil;
  const vinculos = organizacao || contexto;
  const nome = cadastro?.nomeSocial || cadastro?.nome || usuario?.nome || '';
  const lotacoes = (vinculos?.grupos || []).filter((grupo) => grupo.lotacao);
  const lotacao = lotacoes.map((grupo) => grupo.nome).join(', ');
  const inclusao = cadastro?.inclusao ? new Date(cadastro.inclusao) : null;
  const desde = inclusao && !Number.isNaN(inclusao.getTime()) ? inclusao.toLocaleDateString('pt-BR', { month: 'long', year: 'numeric' }) : null;

  return <header className="seguranca-conta-cabecalho">
    <div className="seguranca-conta-capa" />
    <div className="seguranca-conta-identidade">
      <div className="seguranca-conta-foto">
        <Avatar className="seguranca-conta-avatar" src={fotoFalhou ? undefined : `/ArgousForms/foto-pessoa?v=${fotoVersao}`} onError={() => setFotoFalhou(true)}>{iniciais(nome)}</Avatar>
        <button type="button" className="seguranca-conta-camera" aria-label="Alterar foto" onClick={aoFoto || aoPerfil}><Camera size={17} /></button>
      </div>
      <div className="seguranca-conta-identificacao"><h1>{nome}</h1><p>{[lotacao, cadastro?.email || usuario?.email].filter(Boolean).join(' · ')}</p>
        <div className="seguranca-conta-vinculos">{(vinculos?.grupos || []).slice(0, 4).map((grupo) => <span key={grupo.idGrupo || grupo.nome}>{grupo.nome}{grupo.substituto ? ' · substituto' : ''}</span>)}</div>
      </div>
      {desde && <small className="seguranca-conta-desde">No ArgousDocs desde {desde}</small>}
    </div>
    <nav className="seguranca-conta-abas" aria-label="Seções da conta">
      <button type="button" aria-current={aba === 'perfil' ? 'page' : undefined} onClick={aoPerfil}>Perfil</button>
      <button type="button" aria-current={aba === 'seguranca' ? 'page' : undefined} onClick={aoSeguranca}>Segurança</button>
    </nav>
  </header>;
}
