package br.com.argousForms.processos;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

import br.com.argousForms.api.ArgousFormsApiException;
import br.com.argousForms.documentos.MongoArmazenamento;
import quatro.sql.Conexao;

/** Converte um DOCX preenchido em PDF com um perfil isolado do LibreOffice. */
public final class WordPdfConversor {

	public byte[] converter( byte[] word ) throws Exception {

		return converter( word, null, null );
	}

	public byte[] converter( byte[] word, Conexao conexao, MongoArmazenamento mongo ) throws Exception {

		Path pasta = Files.createTempDirectory( "argous-word-" );
		try {
			Path origem = pasta.resolve( "documento.docx" );
			Files.write( origem, word );
			Path perfil = pasta.resolve( "perfil" );
			Path saida = pasta.resolve( "saida" );
			Files.createDirectory( saida );
			String executavel = System.getenv( "ARGOUSFORMS_LIBREOFFICE_EXECUTAVEL" );
			if( executavel == null || executavel.isBlank() ) executavel = "soffice";
			Path configuracaoFontes = null;
			if( conexao != null && mongo != null ) {
				Path fontes = pasta.resolve( "fontes" );
				new FontesWord().preparar( conexao, mongo, fontes );
				try ( var arquivos = Files.list( fontes ) ) {
					if( arquivos.findAny().isPresent() ) {
						configuracaoFontes = pasta.resolve( "fonts.conf" );
						String sistema = Files.isRegularFile( Path.of( "/etc/fonts/fonts.conf" ) ) ? "<include ignore_missing=\"yes\">/etc/fonts/fonts.conf</include>" : "<dir>/System/Library/Fonts</dir><dir>/Library/Fonts</dir>";
						String xml = "<?xml version=\"1.0\"?><!DOCTYPE fontconfig SYSTEM \"fonts.dtd\"><fontconfig>" + sistema + "<dir>" + fontes.toAbsolutePath().toString().replace( "&", "&amp;" ) + "</dir></fontconfig>";
						Files.writeString( configuracaoFontes, xml, StandardCharsets.UTF_8 );
					}
				}
			}
			Process processo;
			try {
				ProcessBuilder comando = new ProcessBuilder( executavel, "-env:UserInstallation=" + perfil.toUri(), "--headless", "--convert-to", "pdf:writer_pdf_Export", "--outdir", saida.toString(), origem.toString() )
					.directory( pasta.toFile() ).redirectErrorStream( true ).redirectOutput( pasta.resolve( "conversao.log" ).toFile() );
				if( configuracaoFontes != null ) comando.environment().put( "FONTCONFIG_FILE", configuracaoFontes.toString() );
				processo = comando.start();
			} catch ( java.io.IOException e ) { throw new ArgousFormsApiException( 503, "LIBREOFFICE_INDISPONIVEL", "O conversor de documentos Word não está disponível no servidor." ); }
			if( !processo.waitFor( 90, TimeUnit.SECONDS ) ) {
				processo.destroyForcibly();
				throw new ArgousFormsApiException( 503, "CONVERSAO_WORD_TEMPO", "A conversão do Word excedeu o tempo limite." );
			}
			Path pdf = saida.resolve( "documento.pdf" );
			if( processo.exitValue() != 0 || !Files.isRegularFile( pdf ) ) throw new ArgousFormsApiException( 409, "CONVERSAO_WORD_FALHOU", "Não foi possível converter o Word em PDF." );
			return Files.readAllBytes( pdf );
		} finally {
			try ( var arquivos = Files.walk( pasta ) ) {
				for( Path arquivo : arquivos.sorted( Comparator.reverseOrder() ).toList() ) Files.deleteIfExists( arquivo );
			}
		}
	}
}
