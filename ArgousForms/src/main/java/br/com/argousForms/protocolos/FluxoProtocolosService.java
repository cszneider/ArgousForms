package br.com.argousForms.protocolos;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.model.negocio.processos.EncaminhamentoNegocio;
import br.com.argousForms.model.negocio.processos.FormularioNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloEtapaDestinatarioNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloEtapaNegocio;
import br.com.argousForms.model.negocio.processos.ProtocoloVersaoNegocio;
import br.com.argousForms.model.persistencia.processos.Encaminhamento;
import br.com.argousForms.model.persistencia.processos.EncaminhamentoLocalizador;
import br.com.argousForms.model.persistencia.processos.Formulario;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapa;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaDestinatario;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaDestinatarioLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloEtapaLocalizador;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersao;
import br.com.argousForms.model.persistencia.processos.ProtocoloVersaoLocalizador;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;
import quatro.util.QtData;

public final class FluxoProtocolosService {

	private static final Logger LOG = Logger.getLogger( FluxoProtocolosService.class.getName() );

	public JSONObject catalogo( AutenticacaoLocalService.Usuario usuario ) throws Exception {

		exigirCriador( usuario );
		JSONObject catalogo = new JSONObject().put( "usuarios", new JSONArray() ).put( "grupos", new JSONArray() ).put( "tags", new JSONArray() );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select u.ID_USUARIO_SISTEMA, coalesce(nullif(btrim(pessoa.DS_NOME_SOCIAL), ''), pessoa.DS_NOME_PESSOA) as DS_NOME, u.DS_EMAIL from Cadastro.USUARIOS_SISTEMA u join Cadastro.PESSOAS pessoa on pessoa.ID_PESSOA = u.ID_PESSOA where u.DT_EXCLUSAO is null order by DS_NOME" ); ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) catalogo.getJSONArray( "usuarios" ).put( new JSONObject().put( "id", linhas.getString( 1 ) ).put( "nome", linhas.getString( 2 ) ).put( "email", linhas.getString( 3 ) ) );
			}
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_GRUPO, DS_NOME_GRUPO from Cadastro.GRUPOS where SN_ATIVO = true order by DS_NOME_GRUPO" ); ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) catalogo.getJSONArray( "grupos" ).put( new JSONObject().put( "id", linhas.getInt( 1 ) ).put( "nome", linhas.getString( 2 ) ) );
			}
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_TAG, coalesce(nullif(btrim(DS_NOME_EXIBICAO), ''), DS_TAG, CD_TAG), SN_GRUPO, SN_USUARIO, SN_VINCULO from Cadastro.TAGS where SN_ATIVA = true order by CD_TAG" ); ResultSet linhas = consulta.executeQuery() ) {
				while( linhas.next() ) catalogo.getJSONArray( "tags" ).put( new JSONObject().put( "codigo", linhas.getString( 1 ) ).put( "descricao", linhas.getString( 2 ) )
					.put( "grupo", linhas.getBoolean( 3 ) ).put( "usuario", linhas.getBoolean( 4 ) ).put( "vinculo", linhas.getBoolean( 5 ) ) );
			}
		}
		return catalogo;
	}

	public JSONObject salvar( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, JSONArray etapasInformadas, JSONArray ligacoesInformadas, String inicio ) throws Exception {

		long inicioMedicao = System.nanoTime();
		JSONArray formulariosCriados = new JSONArray();
		JSONObject formulariosPorEtapa = new JSONObject();
		JSONObject retorno = new JSONObject();
		exigirCriador( usuario );
		if( etapasInformadas == null || ligacoesInformadas == null || etapasInformadas.length() > 0 && inicio == null
			|| etapasInformadas.length() == 0 && ( ligacoesInformadas.length() > 0 || inicio != null ) ) {
			throw invalido( "Informe as etapas, as ligações e a etapa inicial do fluxo." );
		}
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				try ( PreparedStatement bloqueio = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_VERSAO from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO_VERSAO = ? for update" ) ) {
					bloqueio.setObject( 1, idVersao );
					try ( ResultSet linha = bloqueio.executeQuery() ) { if( !linha.next() ) throw invalido( "Rascunho indisponível." ); }
				}
				Map<String, UUID> ids = new HashMap<>();
				Map<String, String> blocos = new HashMap<>();
				Set<UUID> formularios = selecionarUuids( conexao, "select ID_FORMULARIO from Processos.FORMULARIOS where ID_PROTOCOLO_VERSAO = ?", idVersao );
					Set<UUID> formulariosUsados = new HashSet<>();
				Set<UUID> modelos = selecionarUuids( conexao, "select ID_PROTOCOLO_DOCUMENTO_VERSAO from Processos.PROTOCOLO_VERSAO_DOCUMENTOS where ID_PROTOCOLO_VERSAO = ?", idVersao );
				List<JSONObject> etapas = new ArrayList<>();
				for( int i = 0; i < etapasInformadas.length(); i++ ) {
					JSONObject etapa = etapasInformadas.optJSONObject( i );
					if( etapa == null || etapa.optString( "id" ).isBlank() ) throw invalido( "Etapa sem identificador." );
					if( ids.putIfAbsent( etapa.getString( "id" ), uuidOuNovo( etapa.getString( "id" ) ) ) != null ) throw invalido( "Etapa repetida no fluxo." );
					String bloco = etapa.optString( "tipoBloco", "E" );
					if( !"E".equals( bloco ) && !"J".equals( bloco ) ) throw invalido( "Tipo de bloco inválido." );
					blocos.put( etapa.getString( "id" ), bloco );
					String titulo = etapa.optString( "titulo", "" ).strip();
					if( titulo.isEmpty() || titulo.length() > 255 ) throw invalido( "Informe um título válido para cada etapa." );
					if( temValor( etapa, "largura" ) != temValor( etapa, "altura" ) ) throw invalido( "Informe largura e altura juntas." );
					if( temValor( etapa, "largura" ) && ( etapa.getInt( "largura" ) < 120 || etapa.getInt( "altura" ) < 48
						|| etapa.getInt( "largura" ) > Short.MAX_VALUE || etapa.getInt( "altura" ) > Short.MAX_VALUE ) ) throw invalido( "Tamanho da etapa inválido." );
					if( temValor( etapa, "fimX" ) != temValor( etapa, "fimY" ) ) throw invalido( "Informe as duas coordenadas do Fim." );
					if( "E".equals( bloco ) ) {
						if( etapa.optBoolean( "criarFormulario", false ) ) {
							if( temValor( etapa, "formularioId" ) ) throw invalido( "Nova etapa não pode indicar dois formulários." );
							Formulario novo = new Formulario();
							novo.setIdProtocoloVersao( idVersao );
							String tituloFormulario = "Formulário de " + titulo;
							novo.setDsTitulo( tituloFormulario.substring( 0, Math.min( 255, tituloFormulario.length() ) ) );
							novo.setDtInclusao( new QtData( Instant.now().toEpochMilli() ) );
							new FormularioNegocio( conexao, novo ).insere();
							etapa.put( "formularioId", novo.getIdFormulario().toString() );
						formulariosPorEtapa.put( etapa.getString( "id" ), novo.getIdFormulario().toString() );
						formulariosCriados.put( new JSONObject().put( "id", novo.getIdFormulario().toString() )
							.put( "titulo", novo.getDsTitulo() ).put( "descricao", "" )
							.put( "campos", new JSONArray() ).put( "itens", new JSONArray() ) );
							formularios.add( novo.getIdFormulario() );
						}
						UUID formulario = uuidObrigatorio( etapa, "formularioId" );
						if( !formularios.contains( formulario ) ) throw invalido( "O formulário da etapa não pertence ao rascunho." );
						if( !formulariosUsados.add( formulario ) ) throw invalido( "Cada formulário pode pertencer a uma única etapa." );
					} else if( temValor( etapa, "formularioId" ) ) throw invalido( "Concentrador não possui formulário." );
					String resultado = etapa.isNull( "resultadoPadrao" ) ? "" : etapa.optString( "resultadoPadrao", "" );
					if( !resultado.isBlank() && !"P".equals( resultado ) && !"N".equals( resultado ) ) throw invalido( "Resultado padrão inválido na etapa." );
					if( "J".equals( bloco ) && !resultado.isBlank() ) throw invalido( "Concentrador não possui resultado padrão." );
					int prazo = etapa.optInt( "prazo", 0 );
					String unidade = etapa.optString( "unidadePrazo", "" );
					if( prazo < 0 || ( prazo == 0 ) != unidade.isBlank() || ( !unidade.isBlank() && !"U".equals( unidade ) && !"C".equals( unidade ) && !"H".equals( unidade ) ) ) throw invalido( "Informe prazo positivo e unidade juntos, ou deixe ambos vazios." );
					if( "J".equals( bloco ) && ( prazo != 0 || etapa.optJSONArray( "destinatarios" ) != null && etapa.getJSONArray( "destinatarios" ).length() > 0 ) ) throw invalido( "Concentrador não possui prazo nem destinatários." );
					JSONArray documentos = etapa.optJSONArray( "documentos" );
					if( documentos == null ) documentos = new JSONArray();
					Set<UUID> escolhidos = new HashSet<>();
					for( int j = 0; j < documentos.length(); j++ ) {
						UUID modelo = uuid( documentos.optString( j ) );
						if( !modelos.contains( modelo ) || !escolhidos.add( modelo ) ) throw invalido( "Modelo de documento inválido ou repetido na etapa." );
					}
					if( "J".equals( bloco ) && documentos.length() > 0 ) throw invalido( "Concentrador não gera documentos." );
					etapas.add( etapa );
				}
				if( !etapas.isEmpty() && !"E".equals( blocos.get( inicio ) ) ) throw invalido( "A etapa inicial precisa ser uma etapa de execução do fluxo." );
				Map<String, List<JSONObject>> saidas = new HashMap<>();
				Set<String> pares = new HashSet<>();
				for( int i = 0; i < ligacoesInformadas.length(); i++ ) {
					JSONObject ligacao = ligacoesInformadas.optJSONObject( i );
					if( ligacao == null ) throw invalido( "Ligação inválida." );
					String origem = ligacao.optString( "origem" );
					String destino = ligacao.optString( "destino" );
					if( !ids.containsKey( origem ) || !ids.containsKey( destino ) || origem.equals( destino ) ) throw invalido( "Ligação inválida." );
					String tipo = ligacao.optString( "tipo", "E" );
					String teste = ligacao.optString( "teste", "" ).strip();
					String rotulo = ligacao.optString( "rotulo", "" ).strip();
					if( !( "E".equals( tipo ) && teste.isEmpty() || ( "T".equals( tipo ) || "C".equals( tipo ) ) && !teste.isEmpty() ) ) throw invalido( "Tipo ou teste inválido na ligação." );
					if( !pares.add( origem + ":" + destino + ":" + tipo + ":" + teste ) ) throw invalido( "Ligação repetida." );
					if( rotulo.length() > 40 ) throw invalido( "Rótulo do ramo deve ter até 40 caracteres." );
					if( temValor( ligacao, "x" ) != temValor( ligacao, "y" ) ) throw invalido( "Informe as duas coordenadas da decisão." );
					saidas.computeIfAbsent( origem, chave -> new ArrayList<>() ).add( ligacao );
				}
				validarCadeias( saidas );
				if( !etapas.isEmpty() ) validarPercurso( ids.keySet(), saidas, inicio );
				atualizarFluxo( conexao, idVersao, etapas, ids, saidas );
				JSONObject idsEtapas = new JSONObject();
				for( Map.Entry<String, UUID> entrada : ids.entrySet() ) idsEtapas.put( entrada.getKey(), entrada.getValue().toString() );
				JSONArray idsLigacoes = new JSONArray();
				for( int i = 0; i < ligacoesInformadas.length(); i++ ) idsLigacoes.put( ligacoesInformadas.getJSONObject( i ).getString( "id" ) );
				retorno.put( "idsEtapas", idsEtapas ).put( "idsLigacoes", idsLigacoes )
					.put( "formulariosPorEtapa", formulariosPorEtapa ).put( "formulariosCriados", formulariosCriados );
				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idVersao );
				versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
				new ProtocoloVersaoNegocio( conexao, versao ).altera();
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		LOG.info( "SALVAR_FLUXO_PROTOCOLO: gravacao=" + ( System.nanoTime() - inicioMedicao ) / 1_000_000 + " ms" );
		return retorno;
	}

	public JSONObject consultar( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo ) throws Exception {

		exigirCriador( usuario );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
			return consultarVersao( conexao, idVersao );
		}
	}

	public JSONObject salvarDestinatarios( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, UUID idEtapa, JSONArray regras ) throws Exception {

		exigirCriador( usuario );
		if( regras == null ) throw invalido( "Informe as regras da etapa." );
		long inicio = System.nanoTime();
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			conexao.beginTransaction();
			try {
				UUID idVersao = exigirRascunho( conexao, usuario, idProtocolo );
				try ( PreparedStatement bloqueio = conexao.getConnection().prepareStatement( "select TP_BLOCO from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_ETAPA = ? and ID_PROTOCOLO_VERSAO = ? for update" ) ) {
					bloqueio.setObject( 1, idEtapa );
					bloqueio.setObject( 2, idVersao );
					try ( ResultSet linha = bloqueio.executeQuery() ) {
						if( !linha.next() || !"E".equals( linha.getString( 1 ) ) ) throw invalido( "Etapa indisponível para destinatários." );
					}
				}
				Map<String, UUID> ids = new HashMap<>();
				for( UUID id : selecionarUuids( conexao, "select ID_PROTOCOLO_ETAPA from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = ?", idVersao ) ) ids.put( id.toString(), id );
				boolean inicial = !existeAtivo( conexao, "select 1 from Processos.ENCAMINHAMENTOS where ID_PROXIMA_ETAPA = ?", idEtapa );
				if( inicial ) for( int i = 0; i < regras.length(); i++ ) {
					JSONObject regra = regras.optJSONObject( i );
					if( regra == null || !"F".equals( regra.optString( "tpReferencia", "F" ) ) || !"R".equals( regra.optString( "tpPapel", "R" ) ) ) throw invalido( "A etapa inicial aceita apenas destinatários fixos, sem substitutos." );
				}
				for( UUID id : selecionarUuids( conexao, "select ID_ETAPA_DESTINATARIO from Processos.PROTOCOLO_ETAPA_DESTINATARIOS where ID_PROTOCOLO_ETAPA = ?", idEtapa ) ) {
					new ProtocoloEtapaDestinatarioNegocio( conexao, ProtocoloEtapaDestinatarioLocalizador.buscaProtocoloEtapaDestinatario( conexao, id ) ).exclui();
				}
				for( int i = 0; i < regras.length(); i++ ) {
					JSONObject regra = regras.optJSONObject( i );
					if( regra == null ) throw invalido( "Regra de destinatário inválida." );
					inserirDestinatario( conexao, idEtapa, regra, ids );
				}
				ProtocoloVersao versao = ProtocoloVersaoLocalizador.buscaProtocoloVersao( conexao, idVersao );
				versao.setDtAlteracao( new QtData( Instant.now().toEpochMilli() ) );
				new ProtocoloVersaoNegocio( conexao, versao ).altera();
				conexao.commit();
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		long gravacao = System.nanoTime();
		JSONObject atualizado = consultar( usuario, idProtocolo );
		LOG.info( "SALVAR_DESTINATARIOS_ETAPA: gravacao=" + ( gravacao - inicio ) / 1_000_000 + " ms, consulta=" + ( System.nanoTime() - gravacao ) / 1_000_000 + " ms" );
		return atualizado;
	}

	public JSONObject salvarPosicoes( String hashSessao, UUID idProtocolo, UUID idVersao, JSONArray posicoes ) throws Exception {

		long inicio = System.nanoTime();
		if( posicoes == null || posicoes.length() == 0 ) throw invalido( "Informe as posições dos blocos." );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			long conexaoObtida = System.nanoTime();
			conexao.beginTransaction();
			try {
				String sql = "update Processos.PROTOCOLO_VERSOES v set DT_ALTERACAO = ? "
					+ "from Processos.PROTOCOLOS p, Cadastro.HISTORICO_LOGINS h "
					+ "join Cadastro.USUARIO_ORIGENS_LOGIN origem on origem.ID_USUARIO_ORIGEM_LOGIN = h.ID_USUARIO_ORIGEM_LOGIN "
					+ "join Cadastro.USUARIOS_SISTEMA usuario on usuario.ID_USUARIO_SISTEMA = origem.ID_USUARIO_SISTEMA "
					+ "join Cadastro.ORIGENS_LOGIN tipo on tipo.ID_ORIGEM_LOGIN = origem.ID_ORIGEM_LOGIN "
					+ "where v.ID_PROTOCOLO_VERSAO = ? and v.ID_PROTOCOLO = ? and p.ID_PROTOCOLO = v.ID_PROTOCOLO "
					+ "and p.ID_USUARIO_CRIADOR = usuario.ID_USUARIO_SISTEMA and v.ID_USUARIO_RESPONSAVEL = usuario.ID_USUARIO_SISTEMA "
					+ "and v.NR_VERSAO = -1 and v.TP_SITUACAO = 'R' "
					+ "and h.CD_BEARER_SHA256 = ? and h.DT_VALIDADE > CURRENT_TIMESTAMP and h.DT_REVOGACAO is null "
					+ "and origem.SN_EMAIL_VERIFICADO = true and origem.DT_REVOGACAO is null and usuario.DT_EXCLUSAO is null "
					+ "and tipo.CD_ORIGEM = 1 and tipo.SN_ATIVA = true and tipo.DT_EXCLUSAO is null";
				try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( sql ) ) {
					alteracao.setTimestamp( 1, Timestamp.from( Instant.now() ) );
					alteracao.setObject( 2, idVersao );
					alteracao.setObject( 3, idProtocolo );
					alteracao.setString( 4, hashSessao );
					if( alteracao.executeUpdate() != 1 ) throw new ArgousFormsApiException( 409, "GRAVACAO_INDISPONIVEL", "Sessão ou rascunho indisponível para edição." );
				}
				long rascunhoValidado = System.nanoTime();
				Set<String> recebidos = new HashSet<>();
				long gravacaoNanos = 0;
				for( int i = 0; i < posicoes.length(); i++ ) {
					JSONObject posicao = posicoes.optJSONObject( i );
					if( posicao == null ) throw invalido( "Posição de bloco inválida." );
					String tipo = posicao.optString( "tipo", "etapa" );
					UUID id = uuidObrigatorio( posicao, "id" );
					if( !recebidos.add( tipo + id ) ) throw invalido( "Elemento repetido nas posições." );
					if( "decisao".equals( tipo ) ) {
						long inicioGravacao = System.nanoTime();
						try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( "update Processos.ENCAMINHAMENTOS set NR_POSICAO_X = ?, NR_POSICAO_Y = ? where ID_ENCAMINHAMENTO = ? and ID_PROTOCOLO_VERSAO = ? and TP_ENCAMINHAMENTO = 'T'" ) ) {
							alteracao.setInt( 1, posicao.getInt( "x" ) );
							alteracao.setInt( 2, posicao.getInt( "y" ) );
							alteracao.setObject( 3, id );
							alteracao.setObject( 4, idVersao );
							if( alteracao.executeUpdate() != 1 ) throw invalido( "Decisão inválida." );
						}
						gravacaoNanos += System.nanoTime() - inicioGravacao;
					} else if( "tamanhoDecisao".equals( tipo ) ) {
						int tamanho = posicao.getInt( "tamanho" );
						if( tamanho < 48 || tamanho > Short.MAX_VALUE ) throw invalido( "Tamanho da decisão inválido." );
						long inicioGravacao = System.nanoTime();
						try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( "update Processos.PROTOCOLO_VERSOES set VL_TAMANHO_DECISAO = ? where ID_PROTOCOLO_VERSAO = ? and NR_VERSAO = -1 and TP_SITUACAO = 'R'" ) ) {
							alteracao.setInt( 1, tamanho );
							alteracao.setObject( 2, idVersao );
							if( alteracao.executeUpdate() != 1 ) throw invalido( "Versão inválida para a decisão." );
						}
						gravacaoNanos += System.nanoTime() - inicioGravacao;
					} else {
						long inicioGravacao = System.nanoTime();
						if( "fim".equals( tipo ) ) {
							try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( "update Processos.PROTOCOLOS_ETAPAS set NR_POSICAO_FIM_X = ?, NR_POSICAO_FIM_Y = ? where ID_PROTOCOLO_ETAPA = ? and ID_PROTOCOLO_VERSAO = ? and TP_BLOCO = 'E'" ) ) {
								alteracao.setInt( 1, posicao.getInt( "x" ) );
								alteracao.setInt( 2, posicao.getInt( "y" ) );
								alteracao.setObject( 3, id );
								alteracao.setObject( 4, idVersao );
								if( alteracao.executeUpdate() != 1 ) throw invalido( "Fim inválido nas posições." );
							}
						} else if( "etapa".equals( tipo ) ) {
							if( posicao.has( "x" ) != posicao.has( "y" ) ) throw invalido( "Informe as duas coordenadas da etapa." );
							if( posicao.has( "largura" ) != posicao.has( "altura" ) ) throw invalido( "Informe largura e altura juntas." );
							boolean temPosicao = posicao.has( "x" );
							boolean temTamanho = posicao.has( "largura" );
							if( !temPosicao && !temTamanho ) throw invalido( "Informe a posição ou o tamanho da etapa." );
							if( temTamanho ) {
								int largura = posicao.getInt( "largura" );
								int altura = posicao.getInt( "altura" );
								if( largura < 120 || altura < 48 || largura > Short.MAX_VALUE || altura > Short.MAX_VALUE ) throw invalido( "Tamanho da etapa inválido." );
							}
							String campos = temPosicao && temTamanho ? "NR_POSICAO_X = ?, NR_POSICAO_Y = ?, VL_LARGURA = ?, VL_ALTURA = ?"
								: temPosicao ? "NR_POSICAO_X = ?, NR_POSICAO_Y = ?" : "VL_LARGURA = ?, VL_ALTURA = ?";
							try ( PreparedStatement alteracao = conexao.getConnection().prepareStatement( "update Processos.PROTOCOLOS_ETAPAS set " + campos + " where ID_PROTOCOLO_ETAPA = ? and ID_PROTOCOLO_VERSAO = ?" ) ) {
								int parametro = 1;
								if( temPosicao ) { alteracao.setInt( parametro++, posicao.getInt( "x" ) ); alteracao.setInt( parametro++, posicao.getInt( "y" ) ); }
								if( temTamanho ) { alteracao.setInt( parametro++, posicao.getInt( "largura" ) ); alteracao.setInt( parametro++, posicao.getInt( "altura" ) ); }
								alteracao.setObject( parametro++, id );
								alteracao.setObject( parametro, idVersao );
								if( alteracao.executeUpdate() != 1 ) throw invalido( "Bloco inválido nas posições." );
							}
						} else throw invalido( "Tipo de elemento inválido." );
						gravacaoNanos += System.nanoTime() - inicioGravacao;
					}
				}
				long alteracoesConcluidas = System.nanoTime();
				conexao.commit();
				LOG.info( "SALVAR_POSICOES_FLUXO_PROTOCOLO: conexao=" + ( conexaoObtida - inicio ) / 1_000_000 + " ms, rascunho_e_versao=" + ( rascunhoValidado - conexaoObtida ) / 1_000_000 + " ms, gravacao=" + gravacaoNanos / 1_000_000 + " ms, commit=" + ( System.nanoTime() - alteracoesConcluidas ) / 1_000_000 + " ms, elementos=" + posicoes.length() );
			} catch ( Exception e ) {
				if( conexao.inTransaction() ) conexao.rollback();
				throw e;
			}
		}
		return new JSONObject().put( "gravadas", posicoes.length() );
	}

	public JSONObject consultarPublicado( AutenticacaoLocalService.Usuario usuario, UUID idProtocolo, int numeroVersao ) throws Exception {

		if( !usuario.papeis().contains( "GESTOR_DE_PROTOCOLOS" ) && !usuario.papeis().contains( "CRIADOR_DE_PROTOCOLOS" ) && !usuario.papeis().contains( "MODELADOR" ) ) throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Você não pode consultar este Protocolo." );
		try ( Conexao conexao = PoolDeConexoes.getConexao(); PreparedStatement consulta = conexao.getConnection().prepareStatement( "select v.ID_PROTOCOLO_VERSAO, p.ID_USUARIO_CRIADOR from Processos.PROTOCOLO_VERSOES v join Processos.PROTOCOLOS p on p.ID_PROTOCOLO = v.ID_PROTOCOLO where v.ID_PROTOCOLO = ? and v.NR_VERSAO = ? and v.TP_SITUACAO = 'P'" ) ) {
			consulta.setObject( 1, idProtocolo );
			consulta.setInt( 2, numeroVersao );
			try ( ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 404, "VERSAO_NAO_ENCONTRADA", "Versão publicada não encontrada." );
				if( !usuario.papeis().contains( "GESTOR_DE_PROTOCOLOS" ) && !usuario.idUsuario().toString().equals( linha.getString( 2 ) ) ) throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Você não pode consultar este Protocolo." );
				return consultarVersao( conexao, linha.getObject( 1, UUID.class ) );
			}
		}
	}

	private JSONObject consultarVersao( Conexao conexao, UUID idVersao ) throws Exception {

			JSONArray etapas = new JSONArray();
			JSONArray ligacoes = new JSONArray();
			String inicio = null;
			Map<UUID, UUID> encaminhamentos = new HashMap<>();
			Set<String> destinos = new HashSet<>();
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROTOCOLO_ETAPA, ID_FORMULARIO, DS_TITULO, DS_OBSERVACOES, NR_POSICAO_X, NR_POSICAO_Y, TX_SCRIPT_INICIALIZACAO, TX_SCRIPT_FINALIZACAO, ID_ENCAMINHAMENTO, JS_GERACAO_DOCUMENTOS, TP_RESULTADO_PADRAO, NR_PRAZO, TP_UNIDADE_PRAZO, TP_BLOCO, VL_LARGURA, VL_ALTURA, NR_POSICAO_FIM_X, NR_POSICAO_FIM_Y from Processos.PROTOCOLOS_ETAPAS where ID_PROTOCOLO_VERSAO = ? order by DS_TITULO" ) ) {
				consulta.setObject( 1, idVersao );
				try ( ResultSet linhas = consulta.executeQuery() ) {
					while( linhas.next() ) {
						UUID id = (UUID) linhas.getObject( 1 );
						JSONObject etapa = new JSONObject().put( "id", id.toString() ).put( "formularioId", linhas.getString( 2 ) ).put( "titulo", linhas.getString( 3 ) )
							.put( "descricao", linhas.getString( 4 ) == null ? "" : linhas.getString( 4 ) )
							.put( "x", linhas.getObject( 5 ) == null ? JSONObject.NULL : linhas.getInt( 5 ) )
							.put( "y", linhas.getObject( 6 ) == null ? JSONObject.NULL : linhas.getInt( 6 ) )
							.put( "scriptInicializacao", linhas.getString( 7 ) == null ? "" : linhas.getString( 7 ) ).put( "scriptFinalizacao", linhas.getString( 8 ) == null ? "" : linhas.getString( 8 ) )
							.put( "destinatarios", new JSONArray() ).put( "documentos", new JSONArray() )
							.put( "resultadoPadrao", linhas.getString( 11 ) == null ? JSONObject.NULL : linhas.getString( 11 ) )
							.put( "prazo", linhas.getObject( 12 ) == null ? JSONObject.NULL : linhas.getInt( 12 ) )
							.put( "unidadePrazo", linhas.getString( 13 ) == null ? JSONObject.NULL : linhas.getString( 13 ) )
							.put( "tipoBloco", linhas.getString( 14 ) )
							.put( "largura", linhas.getObject( 15 ) == null ? JSONObject.NULL : linhas.getInt( 15 ) )
							.put( "altura", linhas.getObject( 16 ) == null ? JSONObject.NULL : linhas.getInt( 16 ) )
							.put( "fimX", linhas.getObject( 17 ) == null ? JSONObject.NULL : linhas.getInt( 17 ) )
							.put( "fimY", linhas.getObject( 18 ) == null ? JSONObject.NULL : linhas.getInt( 18 ) );
						String js = linhas.getString( 10 );
						if( js != null ) {
							JSONArray automaticos = new JSONObject( js ).optJSONArray( "aoFinalizar" );
							if( automaticos != null ) etapa.put( "documentos", automaticos );
						}
						UUID encaminhamento = (UUID) linhas.getObject( 9 );
						if( encaminhamento != null ) encaminhamentos.put( id, encaminhamento );
						etapas.put( etapa );
					}
				}
			}
			for( int i = 0; i < etapas.length(); i++ ) {
				JSONObject etapa = etapas.getJSONObject( i );
				UUID id = uuid( etapa.getString( "id" ) );
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_USUARIO_SISTEMA, ID_GRUPO, CD_TAG_GRUPO, CD_TAG_USUARIO, CD_TAG_VINCULO, TP_REFERENCIA, ID_ETAPA_REFERENCIA, TP_PAPEL from Processos.PROTOCOLO_ETAPA_DESTINATARIOS where ID_PROTOCOLO_ETAPA = ?" ) ) {
					consulta.setObject( 1, id );
					try ( ResultSet linhas = consulta.executeQuery() ) {
						while( linhas.next() ) etapa.getJSONArray( "destinatarios" ).put( new JSONObject()
							.put( "idUsuarioSistema", linhas.getString( 1 ) == null ? JSONObject.NULL : linhas.getString( 1 ) )
							.put( "idGrupo", linhas.getObject( 2 ) == null ? JSONObject.NULL : linhas.getInt( 2 ) )
							.put( "cdTagGrupo", linhas.getString( 3 ) == null ? JSONObject.NULL : linhas.getString( 3 ) )
							.put( "cdTagUsuario", linhas.getString( 4 ) == null ? JSONObject.NULL : linhas.getString( 4 ) )
							.put( "cdTagVinculo", linhas.getString( 5 ) == null ? JSONObject.NULL : linhas.getString( 5 ) )
							.put( "tpReferencia", linhas.getString( 6 ) ).put( "idEtapaReferencia", linhas.getString( 7 ) == null ? JSONObject.NULL : linhas.getString( 7 ) )
							.put( "tpPapel", linhas.getString( 8 ) ) );
					}
				}
				UUID atual = encaminhamentos.get( id );
				Set<UUID> visitados = new HashSet<>();
				while( atual != null && visitados.add( atual ) ) {
					try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select ID_PROXIMA_ETAPA, ID_PROXIMO_ENCAMINHAMENTO, TP_ENCAMINHAMENTO, TX_TESTE, DS_ROTULO, NR_POSICAO_X, NR_POSICAO_Y from Processos.ENCAMINHAMENTOS where ID_ENCAMINHAMENTO = ? and ID_PROTOCOLO_VERSAO = ?" ) ) {
						consulta.setObject( 1, atual );
						consulta.setObject( 2, idVersao );
						try ( ResultSet linhas = consulta.executeQuery() ) {
							if( !linhas.next() ) throw invalido( "O fluxo contém um encaminhamento inexistente." );
							String destino = linhas.getString( 1 );
							ligacoes.put( new JSONObject().put( "id", atual.toString() ).put( "origem", id.toString() ).put( "destino", destino )
								.put( "tipo", linhas.getString( 3 ) ).put( "teste", linhas.getString( 4 ) == null ? "" : linhas.getString( 4 ) )
								.put( "rotulo", linhas.getString( 5 ) == null ? "" : linhas.getString( 5 ) )
								.put( "x", linhas.getObject( 6 ) == null ? JSONObject.NULL : linhas.getInt( 6 ) )
								.put( "y", linhas.getObject( 7 ) == null ? JSONObject.NULL : linhas.getInt( 7 ) ) );
							destinos.add( destino );
							atual = (UUID) linhas.getObject( 2 );
						}
					}
				}
			}
			for( int i = 0; i < etapas.length(); i++ ) {
				String id = etapas.getJSONObject( i ).getString( "id" );
				if( !destinos.contains( id ) && "E".equals( etapas.getJSONObject( i ).getString( "tipoBloco" ) ) ) { inicio = id; break; }
			}
			boolean permitirUnicos = true;
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select SN_PERMITIR_DESTINATARIOS_UNICOS from Cadastro.INSTITUICAO where ID_INSTITUICAO = 1" );
				ResultSet linha = consulta.executeQuery() ) { if( linha.next() ) permitirUnicos = linha.getBoolean( 1 ); }
			int tamanhoDecisao = 72;
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select VL_TAMANHO_DECISAO from Processos.PROTOCOLO_VERSOES where ID_PROTOCOLO_VERSAO = ?" ) ) {
				consulta.setObject( 1, idVersao );
				try ( ResultSet linha = consulta.executeQuery() ) { if( linha.next() && linha.getObject( 1 ) != null ) tamanhoDecisao = linha.getInt( 1 ); }
			}
			return new JSONObject().put( "etapas", etapas ).put( "ligacoes", ligacoes ).put( "inicio", inicio == null ? JSONObject.NULL : inicio )
				.put( "tamanhoDecisao", tamanhoDecisao ).put( "geometriaLivre", true )
				.put( "permitirDestinatariosUnicos", permitirUnicos );
	}

	private void validarCadeias( Map<String, List<JSONObject>> saidas ) throws ArgousFormsApiException {

		for( List<JSONObject> cadeia : saidas.values() ) {
			if( cadeia.isEmpty() ) continue;
			boolean decisao = "T".equals( cadeia.get( 0 ).optString( "tipo", "E" ) );
			if( decisao ) {
				if( cadeia.size() < 2 ) throw invalido( "Decisão precisa de teste e de um caso contrário." );
				for( int i = 0; i < cadeia.size() - 1; i++ ) if( !"T".equals( cadeia.get( i ).optString( "tipo", "E" ) ) ) throw invalido( "Decisão só aceita testes antes do caso contrário." );
				if( !"E".equals( cadeia.get( cadeia.size() - 1 ).optString( "tipo", "E" ) ) ) throw invalido( "Decisão deve terminar com caso contrário." );
			} else {
				if( cadeia.size() == 1 && !"E".equals( cadeia.get( 0 ).optString( "tipo", "E" ) ) ) throw invalido( "Uma saída única precisa ser direta." );
				boolean direta = false;
				for( JSONObject ligacao : cadeia ) {
					String tipo = ligacao.optString( "tipo", "E" );
					if( "T".equals( tipo ) ) throw invalido( "Teste de decisão não pode misturar-se com saídas paralelas." );
					if( "E".equals( tipo ) ) direta = true;
				}
				if( !direta ) throw invalido( "Saídas paralelas precisam de ao menos um ramo direto." );
			}
		}
	}

	private void validarPercurso( Set<String> etapas, Map<String, List<JSONObject>> saidas, String inicio ) throws ArgousFormsApiException {

		Map<String, Integer> entradas = new HashMap<>();
		for( String etapa : etapas ) entradas.put( etapa, 0 );
		for( List<JSONObject> destinos : saidas.values() ) for( JSONObject ligacao : destinos ) {
			String destino = ligacao.optString( "destino" );
			entradas.put( destino, entradas.get( destino ) + 1 );
		}
		if( entradas.get( inicio ) != 0 || entradas.values().stream().filter( quantidade -> quantidade == 0 ).count() != 1 ) {
			throw invalido( "O fluxo precisa ter uma única etapa inicial." );
		}
		List<String> fila = new ArrayList<>();
		fila.add( inicio );
		int visitadas = 0;
		for( int i = 0; i < fila.size(); i++ ) {
			visitadas++;
			for( JSONObject ligacao : saidas.getOrDefault( fila.get( i ), List.of() ) ) {
				String destino = ligacao.optString( "destino" );
				int restantes = entradas.get( destino ) - 1;
				entradas.put( destino, restantes );
				if( restantes == 0 ) fila.add( destino );
			}
		}
		if( visitadas != etapas.size() ) throw invalido( "Conecte todas as etapas sem criar ciclos." );
	}

	private void atualizarFluxo( Conexao conexao, UUID idVersao, List<JSONObject> etapas, Map<String, UUID> ids, Map<String, List<JSONObject>> saidas ) throws Exception {

		JSONObject anterior = consultarVersao( conexao, idVersao );
		Map<String, JSONObject> etapasAnteriores = new HashMap<>();
		Map<String, List<JSONObject>> saidasAnteriores = new HashMap<>();
		for( int i = 0; i < anterior.getJSONArray( "etapas" ).length(); i++ ) {
			JSONObject etapa = anterior.getJSONArray( "etapas" ).getJSONObject( i );
			etapasAnteriores.put( etapa.getString( "id" ), etapa );
		}
		for( int i = 0; i < anterior.getJSONArray( "ligacoes" ).length(); i++ ) {
			JSONObject ligacao = anterior.getJSONArray( "ligacoes" ).getJSONObject( i );
			saidasAnteriores.computeIfAbsent( ligacao.getString( "origem" ), chave -> new ArrayList<>() ).add( ligacao );
		}

		Set<String> mantidas = new HashSet<>();
		for( JSONObject etapa : etapas ) if( etapasAnteriores.containsKey( etapa.getString( "id" ) ) ) mantidas.add( etapa.getString( "id" ) );
		Set<String> alteradas = new HashSet<>();
		for( String origem : etapasAnteriores.keySet() ) {
			if( !mesmasLigacoes( saidasAnteriores.getOrDefault( origem, List.of() ), saidas.getOrDefault( origem, List.of() ) ) ) alteradas.add( origem );
		}
		for( String origem : saidas.keySet() ) if( !etapasAnteriores.containsKey( origem ) ) alteradas.add( origem );

		for( String origem : alteradas ) {
			JSONObject antiga = etapasAnteriores.get( origem );
			if( antiga == null ) continue;
			UUID id = UUID.fromString( origem );
			ProtocoloEtapa etapa = ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, id );
			if( etapa.getIdEncaminhamento() != null ) {
				etapa.setIdEncaminhamento( null );
				new ProtocoloEtapaNegocio( conexao, etapa ).altera();
			}
			List<JSONObject> caminhos = saidasAnteriores.getOrDefault( origem, List.of() );
			for( JSONObject caminhoAntigo : caminhos ) {
				Encaminhamento caminho = EncaminhamentoLocalizador.buscaEncaminhamento( conexao, UUID.fromString( caminhoAntigo.getString( "id" ) ) );
				if( caminho.getIdProximoEncaminhamento() != null ) {
					caminho.setIdProximoEncaminhamento( null );
					new EncaminhamentoNegocio( conexao, caminho ).altera();
				}
			}
			for( JSONObject caminhoAntigo : caminhos ) new EncaminhamentoNegocio( conexao,
				EncaminhamentoLocalizador.buscaEncaminhamento( conexao, UUID.fromString( caminhoAntigo.getString( "id" ) ) ) ).exclui();
		}

		for( String idAntigo : etapasAnteriores.keySet() ) {
			if( mantidas.contains( idAntigo ) ) continue;
			UUID id = UUID.fromString( idAntigo );
			for( UUID destinatario : selecionarUuids( conexao, "select ID_ETAPA_DESTINATARIO from Processos.PROTOCOLO_ETAPA_DESTINATARIOS where ID_PROTOCOLO_ETAPA = ?", id ) ) {
				new ProtocoloEtapaDestinatarioNegocio( conexao, ProtocoloEtapaDestinatarioLocalizador.buscaProtocoloEtapaDestinatario( conexao, destinatario ) ).exclui();
			}
			new ProtocoloEtapaNegocio( conexao, ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, id ) ).exclui();
		}

		for( JSONObject dados : etapas ) {
			String idCliente = dados.getString( "id" );
			boolean existente = etapasAnteriores.containsKey( idCliente );
			if( existente && mesmaEtapa( etapasAnteriores.get( idCliente ), dados, saidas.containsKey( idCliente ) ) ) {
				ids.put( idCliente, UUID.fromString( idCliente ) );
				continue;
			}
			ProtocoloEtapa etapa = existente ? ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, UUID.fromString( idCliente ) ) : new ProtocoloEtapa();
			if( !existente ) etapa.setIdProtocoloVersao( idVersao );
			preencherEtapa( etapa, dados, saidas.containsKey( idCliente ) );
			if( existente ) new ProtocoloEtapaNegocio( conexao, etapa ).altera();
			else new ProtocoloEtapaNegocio( conexao, etapa ).insere();
			ids.put( idCliente, etapa.getIdProtocoloEtapa() );
		}

		for( JSONObject dados : etapas ) {
			String origem = dados.getString( "id" );
			if( etapasAnteriores.containsKey( origem ) ) continue;
			JSONArray destinatarios = dados.optJSONArray( "destinatarios" );
			if( destinatarios != null ) for( int i = 0; i < destinatarios.length(); i++ ) inserirDestinatario( conexao,
				ids.get( origem ), destinatarios.getJSONObject( i ), ids );
		}

		for( JSONObject dados : etapas ) {
			String origem = dados.getString( "id" );
			if( !alteradas.contains( origem ) ) continue;
			List<JSONObject> destinos = saidas.getOrDefault( origem, List.of() );
			UUID proximo = null;
			for( int i = destinos.size() - 1; i >= 0; i-- ) {
				JSONObject ligacao = destinos.get( i );
				Encaminhamento caminho = new Encaminhamento();
				caminho.setIdEncaminhamento( UUID.randomUUID() );
				caminho.setIdProtocoloVersao( idVersao );
				caminho.setTpEncaminhamento( ligacao.optString( "tipo", "E" ) );
				caminho.setTxTeste( vazioParaNulo( ligacao.optString( "teste" ) ) );
				caminho.setDsRotulo( vazioParaNulo( ligacao.optString( "rotulo" ) ) );
				if( "T".equals( caminho.getTpEncaminhamento() ) && temValor( ligacao, "x" ) && temValor( ligacao, "y" ) ) {
					caminho.setNrPosicaoX( ligacao.getInt( "x" ) );
					caminho.setNrPosicaoY( ligacao.getInt( "y" ) );
				}
				caminho.setIdProximaEtapa( ids.get( ligacao.getString( "destino" ) ) );
				caminho.setIdProximoEncaminhamento( proximo );
				new EncaminhamentoNegocio( conexao, caminho ).insere();
				ligacao.put( "id", caminho.getIdEncaminhamento().toString() );
				proximo = caminho.getIdEncaminhamento();
			}
			if( proximo != null ) {
				ProtocoloEtapa etapa = ProtocoloEtapaLocalizador.buscaProtocoloEtapa( conexao, ids.get( origem ) );
				etapa.setIdEncaminhamento( proximo );
				new ProtocoloEtapaNegocio( conexao, etapa ).altera();
			}
		}
	}

	private boolean mesmasLigacoes( List<JSONObject> anteriores, List<JSONObject> atuais ) {

		if( anteriores.size() != atuais.size() ) return false;
		for( int i = 0; i < anteriores.size(); i++ ) {
			JSONObject antiga = anteriores.get( i );
			JSONObject atual = atuais.get( i );
			for( String chave : List.of( "id", "origem", "destino", "tipo", "teste", "rotulo", "x", "y" ) ) {
				if( !valorComparavel( antiga, chave ).equals( valorComparavel( atual, chave ) ) ) return false;
			}
		}
		return true;
	}

	private boolean mesmaEtapa( JSONObject antiga, JSONObject atual, boolean temSaida ) {

		for( String chave : List.of( "tipoBloco", "formularioId", "titulo", "descricao", "x", "y", "scriptInicializacao",
			"scriptFinalizacao", "prazo", "unidadePrazo", "largura", "altura", "fimX", "fimY" ) ) {
			if( !valorComparavel( antiga, chave ).equals( valorComparavel( atual, chave ) ) ) return false;
		}
		if( !valorComparavel( antiga, "resultadoPadrao" ).equals( temSaida ? "" : valorComparavel( atual, "resultadoPadrao" ) ) ) return false;
		JSONArray documentosAntigos = antiga.optJSONArray( "documentos" );
		JSONArray documentosAtuais = atual.optJSONArray( "documentos" );
		return Objects.equals( documentosAntigos == null ? "[]" : documentosAntigos.toString(), documentosAtuais == null ? "[]" : documentosAtuais.toString() );
	}

	private String valorComparavel( JSONObject dados, String chave ) {

		Object valor = dados.opt( chave );
		return valor == null || JSONObject.NULL.equals( valor ) ? "" : valor.toString();
	}

	private void preencherEtapa( ProtocoloEtapa etapa, JSONObject dados, boolean temSaida ) throws Exception {

		String bloco = dados.optString( "tipoBloco", "E" );
		etapa.setTpBloco( bloco );
		etapa.setIdFormulario( "E".equals( bloco ) ? uuidObrigatorio( dados, "formularioId" ) : null );
		String resultado = dados.isNull( "resultadoPadrao" ) ? "" : dados.optString( "resultadoPadrao", "" );
		etapa.setTpResultadoPadrao( "J".equals( bloco ) || temSaida || resultado.isBlank() ? null : resultado );
		int prazo = dados.optInt( "prazo", 0 );
		etapa.setNrPrazo( prazo > 0 ? prazo : null );
		etapa.setTpUnidadePrazo( prazo > 0 ? dados.optString( "unidadePrazo" ) : null );
		etapa.setDsTitulo( dados.getString( "titulo" ).strip() );
		etapa.setDsObservacoes( vazioParaNulo( dados.optString( "descricao" ) ) );
		etapa.setNrPosicaoX( dados.optInt( "x" ) );
		etapa.setNrPosicaoY( dados.optInt( "y" ) );
		etapa.setVlLargura( "E".equals( bloco ) && temValor( dados, "largura" ) ? dados.getInt( "largura" ) : null );
		etapa.setVlAltura( "E".equals( bloco ) && temValor( dados, "altura" ) ? dados.getInt( "altura" ) : null );
		etapa.setNrPosicaoFimX( "E".equals( bloco ) && !temSaida && temValor( dados, "fimX" ) ? dados.getInt( "fimX" ) : null );
		etapa.setNrPosicaoFimY( "E".equals( bloco ) && !temSaida && temValor( dados, "fimY" ) ? dados.getInt( "fimY" ) : null );
		etapa.setTxScriptInicializacao( vazioParaNulo( dados.optString( "scriptInicializacao" ) ) );
		etapa.setTxScriptFinalizacao( vazioParaNulo( dados.optString( "scriptFinalizacao" ) ) );
		JSONArray documentos = dados.optJSONArray( "documentos" );
		etapa.setJsGeracaoDocumentos( documentos == null || documentos.length() == 0 ? null : new JSONObject().put( "aoFinalizar", documentos ).toString() );
	}

	private void inserirDestinatario( Conexao conexao, UUID idEtapa, JSONObject dados, Map<String, UUID> ids ) throws Exception {

		ProtocoloEtapaDestinatario destinatario = new ProtocoloEtapaDestinatario();
		destinatario.setIdProtocoloEtapa( idEtapa );
		String referencia = dados.optString( "tpReferencia", "F" );
		String papel = dados.optString( "tpPapel", "R" );
		if( !Set.of( "F", "O", "I", "E" ).contains( referencia ) || !Set.of( "R", "S" ).contains( papel ) ) throw invalido( "Regra de destinatário inválida." );
		destinatario.setTpReferencia( referencia );
		destinatario.setTpPapel( papel );
		if( "E".equals( referencia ) ) {
			UUID referenciaEtapa = ids.get( dados.optString( "idEtapaReferencia" ) );
			if( referenciaEtapa == null ) throw invalido( "A etapa de referência não pertence ao fluxo." );
			destinatario.setIdEtapaReferencia( referenciaEtapa );
		}
		if( temValor( dados, "idUsuarioSistema" ) ) destinatario.setIdUsuarioSistema( uuid( dados.getString( "idUsuarioSistema" ) ) );
		if( temValor( dados, "idGrupo" ) ) {
			try { destinatario.setIdGrupo( Integer.parseInt( dados.get( "idGrupo" ).toString() ) ); }
			catch ( NumberFormatException e ) { throw invalido( "Grupo inválido na regra de destinatários." ); }
		}
		if( temValor( dados, "cdTagGrupo" ) ) destinatario.setCdTagGrupo( dados.getString( "cdTagGrupo" ) );
		if( temValor( dados, "cdTagUsuario" ) ) destinatario.setCdTagUsuario( dados.getString( "cdTagUsuario" ) );
		if( temValor( dados, "cdTagVinculo" ) ) destinatario.setCdTagVinculo( dados.getString( "cdTagVinculo" ) );
		if( "F".equals( referencia ) && destinatario.getIdUsuarioSistema() == null && destinatario.getIdGrupo() == null && destinatario.getCdTagGrupo() == null && destinatario.getCdTagUsuario() == null && destinatario.getCdTagVinculo() == null ) throw invalido( "Destinatário vazio." );
		if( destinatario.getIdUsuarioSistema() != null && !existeAtivo( conexao, "select 1 from Cadastro.USUARIOS_SISTEMA where ID_USUARIO_SISTEMA = ? and DT_EXCLUSAO is null", destinatario.getIdUsuarioSistema() ) ) throw invalido( "Usuário inativo na regra de destinatários." );
		if( destinatario.getIdGrupo() != null && !existeAtivo( conexao, "select 1 from Cadastro.GRUPOS where ID_GRUPO = ? and SN_ATIVO = true", destinatario.getIdGrupo() ) ) throw invalido( "Grupo inativo na regra de destinatários." );
		new ProtocoloEtapaDestinatarioNegocio( conexao, destinatario ).insere();
	}

	private boolean existeAtivo( Conexao conexao, String sql, Object id ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, id );
			try ( ResultSet linhas = consulta.executeQuery() ) { return linhas.next(); }
		}
	}

	private UUID exigirRascunho( Conexao conexao, AutenticacaoLocalService.Usuario usuario, UUID idProtocolo ) throws Exception {

		return exigirRascunho( conexao, usuario.idUsuario(), idProtocolo );
	}

	private UUID exigirRascunho( Conexao conexao, UUID idUsuario, UUID idProtocolo ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select v.ID_PROTOCOLO_VERSAO from Processos.PROTOCOLO_VERSOES v join Processos.PROTOCOLOS p on p.ID_PROTOCOLO = v.ID_PROTOCOLO where p.ID_PROTOCOLO = ? and p.ID_USUARIO_CRIADOR = ? and v.NR_VERSAO = -1 and v.ID_USUARIO_RESPONSAVEL = ?" ) ) {
			consulta.setObject( 1, idProtocolo );
			consulta.setObject( 2, idUsuario );
			consulta.setObject( 3, idUsuario );
			try ( ResultSet linhas = consulta.executeQuery() ) {
				if( !linhas.next() ) throw new ArgousFormsApiException( 404, "RASCUNHO_NAO_ENCONTRADO", "Rascunho não encontrado ou indisponível para edição." );
				return (UUID) linhas.getObject( 1 );
			}
		}
	}

	private Set<UUID> selecionarUuids( Conexao conexao, String sql, UUID parametro ) throws Exception {

		Set<UUID> valores = new HashSet<>();
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, parametro );
			try ( ResultSet linhas = consulta.executeQuery() ) { while( linhas.next() ) valores.add( (UUID) linhas.getObject( 1 ) ); }
		}
		return valores;
	}

	private UUID uuidObrigatorio( JSONObject dados, String chave ) throws ArgousFormsApiException { return uuid( dados.optString( chave ) ); }

	private UUID uuid( String valor ) throws ArgousFormsApiException {

		try { return UUID.fromString( valor ); }
		catch ( RuntimeException e ) { throw invalido( "Identificador inválido no fluxo." ); }
	}

	private UUID uuidOuNovo( String valor ) {

		try { return UUID.fromString( valor ); }
		catch ( IllegalArgumentException e ) { return UUID.randomUUID(); }
	}

	private String vazioParaNulo( String valor ) { return valor == null || valor.isBlank() ? null : valor; }

	private boolean temValor( JSONObject dados, String chave ) { return dados.has( chave ) && !dados.isNull( chave ) && !dados.optString( chave, "" ).isBlank(); }

	private ArgousFormsApiException invalido( String mensagem ) { return new ArgousFormsApiException( 400, "FLUXO_INVALIDO", mensagem ); }

	private void exigirCriador( AutenticacaoLocalService.Usuario usuario ) throws ArgousFormsApiException {

		if( !usuario.papeis().contains( "CRIADOR_DE_PROTOCOLOS" ) && !usuario.papeis().contains( "MODELADOR" ) ) {
			throw new ArgousFormsApiException( 403, "ACESSO_NEGADO", "Seu usuário não pode criar Protocolos." );
		}
	}
}
