package br.com.argousForms.processos;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import br.com.argousForms.model.negocio.cadastro.PessoaAssinaturaNegocio;
import br.com.argousForms.model.negocio.processos.ProcessoAssinaturaNegocio;
import br.com.argousForms.model.persistencia.cadastro.PessoaAssinatura;
import br.com.argousForms.model.persistencia.cadastro.PessoaAssinaturaLocalizador;
import br.com.argousForms.model.persistencia.processos.ProcessoAssinatura;
import br.com.argousForms.security.SenhaSegura;
import quatro.sql.Conexao;
import quatro.util.QtData;

public final class AssinaturaProcessoService {

	public static final String VERSAO_AVISO = "v1";
	public static final String AVISO = "A assinatura eletrônica realizada no ArgousForms e o registro temporal via OpenTimestamps não equivalem à assinatura com certificado digital nem ao carimbo do tempo da ICP-Brasil, e somente são válidos quando aceitos pelas partes, nos termos do art. 10, § 2º, da Medida Provisória nº 2.200-2/2001. Ao assinar, você declara estar ciente dessa condição e aceita esses mecanismos como válidos.";
	private record Prevista( UUID idAssinatura, UUID idModelo, String nivel, String confirmacao ) {}

	public boolean etapaAssina( Conexao conexao, UUID idEtapaModelo, UUID idVersao ) throws Exception {

		return !previstas( conexao, idEtapaModelo, idVersao ).isEmpty();
	}

	public void assinar( Conexao conexao, AutenticacaoLocalService.Usuario usuario, UUID idProcesso, UUID idEtapa,
		UUID idEtapaModelo, UUID idVersao, Instant momento, boolean aceiteAviso, String senha, String ip, String agente ) throws Exception {

		List<Prevista> previstas = previstas( conexao, idEtapaModelo, idVersao );
		if( previstas.isEmpty() ) return;
		if( !aceiteAviso ) throw new ArgousFormsApiException( 400, "ACEITE_ASSINATURA_OBRIGATORIO", "Leia e aceite o aviso antes de assinar." );
		UUID idPessoa = AssinaturaPerfilService.pessoa( conexao, usuario.idUsuario() );
		PessoaAssinatura perfil = PessoaAssinaturaLocalizador.buscaPessoaAssinatura( conexao, idPessoa );
		if( perfil == null ) throw new ArgousFormsApiException( 409, "PERFIL_ASSINATURA_AUSENTE", "Cadastre sua assinatura no perfil antes de concluir a etapa." );
		Instant instante = Instant.ofEpochMilli( momento.toEpochMilli() );
		ZoneId fuso = fusoInstituicao( conexao );
		boolean confirmarSenha = false;
		for( Prevista prevista : previstas ) {
			if( "S".equals( prevista.confirmacao() ) || "D".equals( prevista.confirmacao() ) && ( perfil.getDtUltimaSenha() == null
				|| !Instant.ofEpochMilli( perfil.getDtUltimaSenha().getTimeInMillis() ).atZone( fuso ).toLocalDate().equals( instante.atZone( fuso ).toLocalDate() ) ) ) {
				confirmarSenha = true;
			}
		}
		if( confirmarSenha ) {
			if( senha == null || senha.isBlank() || !senhaValida( conexao, usuario.idUsuario(), senha ) ) {
				throw new ArgousFormsApiException( 403, "SENHA_ASSINATURA_INVALIDA", "Informe sua senha atual para assinar." );
			}
			perfil.setDtUltimaSenha( new QtData( instante.toEpochMilli() ) );
			perfil.setDtAlteracao( new QtData( instante.toEpochMilli() ) );
			new PessoaAssinaturaNegocio( conexao, perfil ).altera();
		}
		DocumentoPdfProcessoService documentos = new DocumentoPdfProcessoService();
		for( Prevista prevista : previstas ) {
			String dados = documentos.dadosAssinatura( conexao, idProcesso, idVersao, prevista.idModelo() );
			String resumo = dados + "\n" + idPessoa + "\n" + instante;
			String hash = HexFormat.of().formatHex( MessageDigest.getInstance( "SHA-256" ).digest( resumo.getBytes( StandardCharsets.UTF_8 ) ) );
			ProcessoAssinatura assinatura = new ProcessoAssinatura();
			assinatura.setIdProcessoAssinatura( UUID.randomUUID() );
			assinatura.setIdProcesso( idProcesso );
			assinatura.setIdProcessoEtapa( idEtapa );
			assinatura.setIdPessoa( idPessoa );
			assinatura.setIdUsuarioSistema( usuario.idUsuario() );
			assinatura.setIdAssinatura( prevista.idAssinatura() );
			assinatura.setDtAssinatura( new QtData( instante.toEpochMilli() ) );
			assinatura.setDsIp( ip == null || ip.isBlank() ? "desconhecido" : ip.substring( 0, Math.min( 45, ip.length() ) ) );
			assinatura.setDsAgente( agente == null || agente.isBlank() ? "desconhecido" : agente.substring( 0, Math.min( 1024, agente.length() ) ) );
			assinatura.setTpNivel( prevista.nivel() );
			assinatura.setTpConfirmacao( prevista.confirmacao() );
			assinatura.setDsNomeAssinante( usuario.nome() );
			assinatura.setDsExtenso( perfil.getDsExtenso() );
			assinatura.setDsRubrica( perfil.getDsRubrica() );
			assinatura.setCdFonte( perfil.getCdFonte() );
			assinatura.setJsDados( dados );
			assinatura.setCdHash( hash );
			if( "T".equals( prevista.nivel() ) ) assinatura.setTpSituacaoCarimbo( "P" );
			new ProcessoAssinaturaNegocio( conexao, assinatura ).insere();
		}
	}

	private List<Prevista> previstas( Conexao conexao, UUID idEtapa, UUID idVersao ) throws Exception {

		List<Prevista> assinaturas = new ArrayList<>();
		String sql = "select a.ID_ASSINATURA, a.ID_PROTOCOLO_DOCUMENTO_VERSAO, a.TP_NIVEL, a.TP_CONFIRMACAO "
			+ "from Processos.PROTOCOLO_ETAPA_ASSINATURAS ea join Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS a on a.ID_ASSINATURA = ea.ID_ASSINATURA "
			+ "join Processos.PROTOCOLO_VERSAO_DOCUMENTOS vd on vd.ID_PROTOCOLO_DOCUMENTO_VERSAO = a.ID_PROTOCOLO_DOCUMENTO_VERSAO "
			+ "where ea.ID_PROTOCOLO_ETAPA = ? and vd.ID_PROTOCOLO_VERSAO = ? order by a.ID_PROTOCOLO_DOCUMENTO_VERSAO, a.NR_ORDEM";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, idEtapa );
			consulta.setObject( 2, idVersao );
			try ( ResultSet linha = consulta.executeQuery() ) {
				while( linha.next() ) assinaturas.add( new Prevista( linha.getObject( 1, UUID.class ), linha.getObject( 2, UUID.class ), linha.getString( 3 ), linha.getString( 4 ) ) );
			}
		}
		return assinaturas;
	}

	private boolean senhaValida( Conexao conexao, UUID idUsuario, String senha ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_HASH_SENHA from Cadastro.USUARIOS_SISTEMA where ID_USUARIO_SISTEMA = ? and DT_EXCLUSAO is null" ) ) {
			consulta.setObject( 1, idUsuario );
			try ( ResultSet linha = consulta.executeQuery() ) {
				return linha.next() && linha.getString( 1 ) != null && SenhaSegura.confere( senha, linha.getString( 1 ) );
			}
		}
	}

	private ZoneId fusoInstituicao( Conexao conexao ) throws Exception {

		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_FUSO_HORARIO from Cadastro.INSTITUICAO where ID_INSTITUICAO = 1" ); ResultSet linha = consulta.executeQuery() ) {
			if( !linha.next() ) throw new ArgousFormsApiException( 409, "INSTITUICAO_AUSENTE", "Instituição não configurada." );
			return ZoneId.of( linha.getString( 1 ) );
		}
	}
}
