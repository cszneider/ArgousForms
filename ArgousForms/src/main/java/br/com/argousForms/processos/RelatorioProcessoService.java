package br.com.argousForms.processos;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.auth.AutenticacaoLocalService;
import quatro.sql.Conexao;
import quatro.sql.PoolDeConexoes;

/** Relatório de conferência gerado em memória a partir do histórico do Processo. */
public final class RelatorioProcessoService {

	public record Relatorio( String numero, byte[] pdf ) {}
	private record Devolucao( String por, String origem, String destino, String quando, String motivo ) {}

	public Relatorio gerar( AutenticacaoLocalService.Usuario usuario, UUID idProcesso ) throws Exception {

		new ProcessosService().exigirParticipante( usuario, idProcesso );
		try ( Conexao conexao = PoolDeConexoes.getConexao() ) {
			String formato = FormatoDataInstituicao.consultar( conexao );
			ZoneId fuso;
			try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( "select CD_FUSO_HORARIO from Cadastro.INSTITUICAO where ID_INSTITUICAO = 1" );
					ResultSet linha = consulta.executeQuery() ) {
				if( !linha.next() ) throw new ArgousFormsApiException( 409, "INSTITUICAO_AUSENTE", "A instituição não está configurada." );
				fuso = ZoneId.of( linha.getString( 1 ) );
			}
			Relogio relogio = new Relogio( formato, fuso );
			try ( TextoPdf texto = new TextoPdf() ) {
				String numero;
				UUID versao;
				String sql = "select p.CD_NUMERO, v.DS_TITULO, v.NR_VERSAO, p.TP_SITUACAO, p.TP_RESULTADO, p.DS_RESULTADO, p.DT_INICIO, p.DT_ENCERRAMENTO, "
					+ "p.ID_PROTOCOLO_VERSAO, coalesce(nullif(btrim(pi.DS_NOME_SOCIAL), ''), pi.DS_NOME_PESSOA) as INICIADOR, "
					+ "coalesce(nullif(btrim(pg.DS_NOME_SOCIAL), ''), pg.DS_NOME_PESSOA) as GESTOR "
					+ "from Processos.PROCESSOS p join Processos.PROTOCOLO_VERSOES v on v.ID_PROTOCOLO_VERSAO = p.ID_PROTOCOLO_VERSAO "
					+ "left join Cadastro.USUARIOS_SISTEMA ui on ui.ID_USUARIO_SISTEMA = p.ID_USUARIO_INICIOU left join Cadastro.PESSOAS pi on pi.ID_PESSOA = ui.ID_PESSOA "
					+ "left join Cadastro.USUARIOS_SISTEMA ug on ug.ID_USUARIO_SISTEMA = p.ID_USUARIO_GESTOR left join Cadastro.PESSOAS pg on pg.ID_PESSOA = ug.ID_PESSOA "
					+ "where p.ID_PROCESSO = ?";
				try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
					consulta.setObject( 1, idProcesso );
					try ( ResultSet linha = consulta.executeQuery() ) {
						if( !linha.next() ) throw new ArgousFormsApiException( 404, "PROCESSO_NAO_ENCONTRADO", "Processo não encontrado." );
						numero = linha.getString( "CD_NUMERO" );
						versao = linha.getObject( "ID_PROTOCOLO_VERSAO", UUID.class );
						texto.titulo( "RELATÓRIO DO PROCESSO" );
						texto.linha( linha.getString( "DS_TITULO" ) + " · versão " + linha.getInt( "NR_VERSAO" ) + " · " + numero );
						texto.linha( "Gerado em " + relogio.instante( Instant.now() ) + " por " + usuario.nome() );
						texto.secao( "Dados do processo" );
						texto.linha( "Iniciado por: " + mostrar( linha.getString( "INICIADOR" ) ) );
						texto.linha( "Início: " + relogio.dataHora( linha, "DT_INICIO" ) );
						texto.linha( "Gestor: " + mostrar( linha.getString( "GESTOR" ) ) );
						texto.linha( "Situação: " + situacao( linha.getString( "TP_SITUACAO" ) ) );
						texto.linha( "Resultado: " + resultado( linha.getString( "TP_RESULTADO" ) ) + ( linha.getString( "DS_RESULTADO" ) == null ? "" : " · " + linha.getString( "DS_RESULTADO" ) ) );
						if( linha.getTimestamp( "DT_ENCERRAMENTO" ) != null ) texto.linha( "Encerramento: " + relogio.dataHora( linha, "DT_ENCERRAMENTO" ) );
					}
				}

				Map<UUID, List<Devolucao>> devolucoes = devolucoes( conexao, idProcesso, relogio );
				texto.secao( "Etapas" );
				etapas( conexao, idProcesso, versao, relogio, texto, devolucoes );
				texto.secao( "Assinaturas" );
				assinaturas( conexao, idProcesso, relogio, texto );
				texto.secao( "Devoluções e suspensões" );
				for( List<Devolucao> lista : devolucoes.values() ) {
					for( Devolucao d : lista ) texto.linha( "Devolução: " + d.por() + " · " + d.origem() + " → " + d.destino() + " · " + d.quando() + " · " + d.motivo() );
				}
				suspensoes( conexao, idProcesso, relogio, texto );
				return new Relatorio( numero, texto.gerar() );
			}
		}
	}

	private void etapas( Conexao conexao, UUID processo, UUID versao, Relogio relogio, TextoPdf texto, Map<UUID, List<Devolucao>> devolucoes ) throws Exception {

		String sql = "select e.ID_PROCESSO_ETAPA, pe.ID_FORMULARIO, pe.DS_TITULO, e.NR_PASSAGEM, e.DT_ASSUMIU, e.DT_FINALIZACAO, "
			+ "coalesce(nullif(btrim(p.DS_NOME_SOCIAL), ''), p.DS_NOME_PESSOA) as EXECUTOR, r.DT_INICIO, r.DT_FIM "
			+ "from Processos.PROCESSO_ETAPAS e join Processos.PROTOCOLOS_ETAPAS pe on pe.ID_PROTOCOLO_ETAPA = e.ID_PROTOCOLO_ETAPA "
			+ "left join lateral (select x.ID_USUARIO_SISTEMA, x.DT_INICIO, x.DT_FIM from Processos.PROCESSO_ETAPA_RESPONSAVEIS x "
			+ "where x.ID_PROCESSO_ETAPA = e.ID_PROCESSO_ETAPA order by x.DT_INICIO desc, x.ID_ETAPA_RESPONSAVEL desc limit 1) r on true "
			+ "left join Cadastro.USUARIOS_SISTEMA u on u.ID_USUARIO_SISTEMA = r.ID_USUARIO_SISTEMA left join Cadastro.PESSOAS p on p.ID_PESSOA = u.ID_PESSOA "
			+ "where e.ID_PROCESSO = ? order by e.DT_DISPONIBILIZACAO, e.NR_PASSAGEM, e.ID_PROCESSO_ETAPA";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, processo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				while( linha.next() ) {
					UUID id = linha.getObject( "ID_PROCESSO_ETAPA", UUID.class );
					int passagem = linha.getInt( "NR_PASSAGEM" );
					texto.subtitulo( linha.getString( "DS_TITULO" ) + ( passagem > 1 ? " (" + passagem + "ª passagem)" : "" ) );
					texto.linha( "Executou: " + mostrar( linha.getString( "EXECUTOR" ) ) + " · " + relogio.dataHora( linha, "DT_INICIO" ) + " → " + relogio.dataHora( linha, "DT_FIM" ) );
					UUID formulario = linha.getObject( "ID_FORMULARIO", UUID.class );
					if( formulario != null ) {
						JSONArray campos = new ProcessosService().valoresFinalizados( conexao, id, formulario, versao, true );
						for( int i = 0; i < campos.length(); i++ ) {
							JSONObject campo = campos.getJSONObject( i );
							String valor = campo.optString( "valor", "" );
							if( "D".equals( campo.optString( "tipo" ) ) ) valor = FormatoDataInstituicao.formatar( valor, relogio.formato() );
							if( "T".equals( campo.optString( "tipo" ) ) ) valor = relogio.instante( Instant.parse( valor ) );
							texto.linha( "  " + campo.optString( "nome" ) + ": " + valor );
						}
					}
					for( Devolucao d : devolucoes.getOrDefault( id, List.of() ) ) texto.linha( "Devolução por " + d.por() + " para " + d.destino() + " em " + d.quando() + ": " + d.motivo() );
				}
			}
		}
	}

	private Map<UUID, List<Devolucao>> devolucoes( Conexao conexao, UUID processo, Relogio relogio ) throws Exception {

		Map<UUID, List<Devolucao>> eventos = new java.util.LinkedHashMap<>();
		String sql = "select e.ID_PROCESSO_ETAPA, pe.DS_TITULO as ORIGEM, destino.DS_TITULO as DESTINO, r.DT_FIM, r.DS_OBSERVACOES, "
			+ "coalesce(nullif(btrim(p.DS_NOME_SOCIAL), ''), p.DS_NOME_PESSOA) as POR "
			+ "from Processos.PROCESSO_ETAPA_RESPONSAVEIS r join Processos.PROCESSO_ETAPAS e on e.ID_PROCESSO_ETAPA = r.ID_PROCESSO_ETAPA "
			+ "join Processos.PROTOCOLOS_ETAPAS pe on pe.ID_PROTOCOLO_ETAPA = e.ID_PROTOCOLO_ETAPA "
			+ "left join lateral (select m.ID_PROTOCOLO_ETAPA_DESTINO from Processos.PROCESSO_ETAPA_ENCAMINHAMENTOS m "
			+ "where m.ID_PROCESSO_ETAPA_ORIGEM = e.ID_PROCESSO_ETAPA and m.TP_MOVIMENTO = 'V' order by m.DT_INCLUSAO desc limit 1) mov on true "
			+ "left join Processos.PROTOCOLOS_ETAPAS destino on destino.ID_PROTOCOLO_ETAPA = mov.ID_PROTOCOLO_ETAPA_DESTINO "
			+ "join Cadastro.USUARIOS_SISTEMA u on u.ID_USUARIO_SISTEMA = r.ID_USUARIO_SISTEMA join Cadastro.PESSOAS p on p.ID_PESSOA = u.ID_PESSOA "
			+ "where e.ID_PROCESSO = ? and r.TP_FIM = 'V' order by r.DT_FIM";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, processo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				while( linha.next() ) {
					UUID etapa = linha.getObject( "ID_PROCESSO_ETAPA", UUID.class );
					eventos.computeIfAbsent( etapa, chave -> new ArrayList<>() ).add( new Devolucao( mostrar( linha.getString( "POR" ) ),
						linha.getString( "ORIGEM" ), linha.getString( "DESTINO" ) == null ? "cancelamento" : linha.getString( "DESTINO" ),
						relogio.dataHora( linha, "DT_FIM" ), mostrar( linha.getString( "DS_OBSERVACOES" ) ) ) );
				}
			}
		}
		return eventos;
	}

	private void assinaturas( Conexao conexao, UUID processo, Relogio relogio, TextoPdf texto ) throws Exception {

		String sql = "select prevista.DS_ROTULO, a.DS_NOME_ASSINANTE, a.DT_ASSINATURA, a.DT_INVALIDACAO, doc.CD_VERIFICACAO "
			+ "from Processos.PROCESSO_ASSINATURAS a join Processos.PROTOCOLO_DOCUMENTO_ASSINATURAS prevista on prevista.ID_ASSINATURA = a.ID_ASSINATURA "
			+ "left join lateral (select d.CD_VERIFICACAO from Processos.PROCESSO_DOCUMENTO d where d.ID_PROCESSO = a.ID_PROCESSO "
			+ "and d.ID_PROTOCOLO_DOCUMENTO_VERSAO = prevista.ID_PROTOCOLO_DOCUMENTO_VERSAO and d.DT_GERACAO >= a.DT_ASSINATURA "
			+ "order by d.DT_GERACAO limit 1) doc on true where a.ID_PROCESSO = ? order by a.DT_ASSINATURA, prevista.NR_ORDEM";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, processo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				boolean encontrou = false;
				while( linha.next() ) {
					encontrou = true;
					texto.linha( linha.getString( "DS_ROTULO" ) + ": " + linha.getString( "DS_NOME_ASSINANTE" )
						+ ( linha.getTimestamp( "DT_INVALIDACAO" ) == null ? "" : " (cancelada)" ) + " · " + relogio.dataHora( linha, "DT_ASSINATURA" )
						+ " · código: " + mostrar( linha.getString( "CD_VERIFICACAO" ) ) );
				}
				if( !encontrou ) texto.linha( "Nenhuma assinatura registrada." );
			}
		}
	}

	private void suspensoes( Conexao conexao, UUID processo, Relogio relogio, TextoPdf texto ) throws Exception {

		String sql = "select s.DT_SUSPENSAO, s.DS_MOTIVO, s.TP_DESFECHO, s.DT_DESFECHO, s.DS_MOTIVO_DESFECHO, "
			+ "origem.DS_TITULO as ORIGEM, destino.DS_TITULO as DESTINO, "
			+ "coalesce(nullif(btrim(ps.DS_NOME_SOCIAL), ''), ps.DS_NOME_PESSOA) as SUSPENDEU, "
			+ "coalesce(nullif(btrim(pg.DS_NOME_SOCIAL), ''), pg.DS_NOME_PESSOA) as GESTOR "
			+ "from Processos.PROCESSO_SUSPENSOES s join Processos.PROCESSO_ETAPAS e on e.ID_PROCESSO_ETAPA = s.ID_PROCESSO_ETAPA "
			+ "join Processos.PROTOCOLOS_ETAPAS origem on origem.ID_PROTOCOLO_ETAPA = e.ID_PROTOCOLO_ETAPA "
			+ "left join Processos.PROTOCOLOS_ETAPAS destino on destino.ID_PROTOCOLO_ETAPA = s.ID_PROTOCOLO_ETAPA_RETORNO "
			+ "join Cadastro.USUARIOS_SISTEMA us on us.ID_USUARIO_SISTEMA = s.ID_USUARIO_SUSPENDEU join Cadastro.PESSOAS ps on ps.ID_PESSOA = us.ID_PESSOA "
			+ "left join Cadastro.USUARIOS_SISTEMA ug on ug.ID_USUARIO_SISTEMA = s.ID_USUARIO_GESTOR left join Cadastro.PESSOAS pg on pg.ID_PESSOA = ug.ID_PESSOA "
			+ "where s.ID_PROCESSO = ? order by s.DT_SUSPENSAO";
		try ( PreparedStatement consulta = conexao.getConnection().prepareStatement( sql ) ) {
			consulta.setObject( 1, processo );
			try ( ResultSet linha = consulta.executeQuery() ) {
				while( linha.next() ) {
					texto.linha( "Suspensão: " + linha.getString( "SUSPENDEU" ) + " · " + linha.getString( "ORIGEM" ) + " · "
						+ relogio.dataHora( linha, "DT_SUSPENSAO" ) + " · " + linha.getString( "DS_MOTIVO" ) );
					String desfecho = linha.getString( "TP_DESFECHO" );
					if( desfecho != null ) {
						String acao = switch ( desfecho ) {
							case "R" -> "retomada";
							case "V" -> "retorno a " + mostrar( linha.getString( "DESTINO" ) );
							default -> "cancelamento";
						};
						texto.linha( "Desfecho: " + acao + " · " + mostrar( linha.getString( "GESTOR" ) ) + " · "
							+ relogio.dataHora( linha, "DT_DESFECHO" ) + " · " + linha.getString( "DS_MOTIVO_DESFECHO" ) );
					}
				}
			}
		}
	}

	private static String mostrar( String valor ) { return valor == null || valor.isBlank() ? "—" : valor; }

	private static String situacao( String codigo ) {
		return switch ( codigo ) {
			case "E" -> "Em execução";
			case "A" -> "Aguardando conclusão";
			case "S" -> "Suspenso";
			case "F" -> "Finalizado";
			case "C" -> "Cancelado";
			default -> codigo;
		};
	}

	private static String resultado( String codigo ) {
		if( codigo == null ) return "—";
		return switch ( codigo ) {
			case "P" -> "Positivo";
			case "N" -> "Negativo";
			case "C" -> "Cancelado";
			default -> codigo;
		};
	}

	private record Relogio( String formato, ZoneId fuso ) {
		String instante( Instant instante ) throws Exception {
			if( instante == null ) return "—";
			return FormatoDataInstituicao.formatar( instante.atZone( fuso ).toLocalDate().toString(), formato )
				+ " " + instante.atZone( fuso ).format( DateTimeFormatter.ofPattern( "HH:mm" ) );
		}
		String dataHora( ResultSet linha, String coluna ) throws Exception {
			var data = linha.getTimestamp( coluna );
			return data == null ? "—" : instante( data.toInstant() );
		}
	}

	private static final class TextoPdf implements AutoCloseable {
		private record Linha( String texto, float tamanho, boolean negrito, float espaco ) {}
		private final List<List<Linha>> paginas = new ArrayList<>();
		private final PDDocument documento = new PDDocument();
		private final PDFont normal;
		private final PDFont negrito = new PDType1Font( Standard14Fonts.FontName.HELVETICA_BOLD );
		private float altura;

		TextoPdf() throws Exception {
			try ( InputStream arquivo = PDDocument.class.getResourceAsStream( "/org/apache/pdfbox/resources/ttf/LiberationSans-Regular.ttf" ) ) {
				if( arquivo == null ) throw new IllegalStateException( "Fonte do relatório indisponível." );
				normal = PDType0Font.load( documento, arquivo );
			}
			novaPagina();
		}
		private void novaPagina() { paginas.add( new ArrayList<>() ); altura = 0; }
		void titulo( String texto ) throws Exception { adicionar( texto, 17, true, 8 ); }
		void secao( String texto ) throws Exception { adicionar( texto, 13, true, 10 ); }
		void subtitulo( String texto ) throws Exception { adicionar( texto, 11, true, 5 ); }
		void linha( String texto ) throws Exception { adicionar( texto, 10, false, 2 ); }

		private String seguro( String texto, PDFont fonte ) throws Exception {
			StringBuilder saida = new StringBuilder();
			for( int ponto : texto.codePoints().toArray() ) {
				String caractere = new String( Character.toChars( ponto ) );
				try { fonte.getStringWidth( caractere ); saida.append( caractere ); }
				catch ( IllegalArgumentException e ) { saida.append( '?' ); }
			}
			return saida.toString();
		}

		private void adicionar( String texto, float tamanho, boolean forte, float espaco ) throws Exception {
			PDFont fonte = forte ? negrito : normal;
			for( String paragrafo : ( texto == null ? "" : texto ).split( "\\R", -1 ) ) {
				String restante = seguro( paragrafo.replace( '\t', ' ' ), fonte );
				do {
					int fim = restante.length();
					while( fim > 1 && fonte.getStringWidth( restante.substring( 0, fim ) ) * tamanho / 1000 > 487 ) fim--;
					if( fim < restante.length() ) {
						int espacoEm = restante.lastIndexOf( ' ', fim );
						if( espacoEm > 0 ) fim = espacoEm;
					}
					String parte = restante.substring( 0, fim );
					float passo = tamanho * 1.3f + espaco;
					if( altura + passo > 716 ) novaPagina();
					paginas.get( paginas.size() - 1 ).add( new Linha( parte, tamanho, forte, espaco ) );
					altura += passo;
					restante = restante.substring( fim ).stripLeading();
				} while( !restante.isEmpty() );
			}
		}

		@Override
		public void close() throws java.io.IOException { documento.close(); }

		byte[] gerar() throws Exception {
			try ( ByteArrayOutputStream saida = new ByteArrayOutputStream() ) {
				for( int i = 0; i < paginas.size(); i++ ) {
					PDPage pagina = new PDPage( PDRectangle.A4 );
					documento.addPage( pagina );
					try ( PDPageContentStream conteudo = new PDPageContentStream( documento, pagina ) ) {
						float y = 798;
						for( Linha linha : paginas.get( i ) ) {
							y -= linha.tamanho();
							escrever( conteudo, linha.texto(), linha.negrito() ? negrito : normal, linha.tamanho(), 54, y );
							y -= linha.tamanho() * .3f + linha.espaco();
						}
						escrever( conteudo, "ArgousForms · documento para conferência; contém dados pessoais (LGPD)", normal, 8, 54, 36 );
						escrever( conteudo, "Página " + ( i + 1 ) + " de " + paginas.size(), normal, 8, 454, 23 );
					}
				}
				documento.save( saida );
				return saida.toByteArray();
			}
		}

		private void escrever( PDPageContentStream conteudo, String texto, PDFont fonte, float tamanho, float x, float y ) throws Exception {
			conteudo.beginText();
			conteudo.setFont( fonte, tamanho );
			conteudo.newLineAtOffset( x, y );
			conteudo.showText( texto );
			conteudo.endText();
		}
	}
}
