package br.com.argousForms.processos;

import java.io.InputStream;
import java.util.List;
import java.util.UUID;

import org.json.JSONArray;
import org.json.JSONObject;

import br.com.argousForms.api.ArgousFormsApiException;

public final class FontesAssinatura {

	public record Fonte( String codigo, String nome, String arquivo ) {}

	private static final List<Fonte> FONTES = List.of(
		new Fonte( "BIRTHSTONE", "Birthstone", "BIRTHSTONE.ttf" ),
		new Fonte( "CAVEAT_BRUSH", "Caveat Brush", "CaveatBrush.ttf" ),
		new Fonte( "CHERISH", "Cherish", "CHERISH.ttf" ),
		new Fonte( "COMING_SOON", "Coming Soon", "COMING_SOON.ttf" ),
		new Fonte( "CORINTHIA", "Corinthia", "CORINTHIA.ttf" ),
		new Fonte( "EUPHORIA_SCRIPT", "Euphoria Script", "EUPHORIA_SCRIPT.ttf" ),
		new Fonte( "FUZZY_BUBBLES", "Fuzzy Bubbles", "FUZZY_BUBBLES.ttf" ),
		new Fonte( "GIVE_YOU_GLORY", "Give You Glory", "GIVE_YOU_GLORY.ttf" ),
		new Fonte( "HOMEMADE_APPLE", "Homemade Apple", "HOMEMADE_APPLE.ttf" ),
		new Fonte( "INSPIRATION", "Inspiration", "INSPIRATION.ttf" ),
		new Fonte( "MS_MADI", "Ms Madi", "MS_MADI.ttf" ),
		new Fonte( "SASSY_FRASS", "Sassy Frass", "SASSY_FRASS.ttf" ),
		new Fonte( "SHADOWS_INTO_LIGHT", "Shadows Into Light", "SHADOWS_INTO_LIGHT.ttf" ),
		new Fonte( "SHALIMAR", "Shalimar", "SHALIMAR.ttf" ),
		new Fonte( "SPLASH", "Splash", "SPLASH.ttf" ),
		new Fonte( "WHISPER", "Whisper", "WHISPER.ttf" )
	);

	private FontesAssinatura() {}

	public static String codigoPara( UUID idAssinatura ) {
		return FONTES.get( Math.floorMod( idAssinatura.hashCode(), FONTES.size() ) ).codigo();
	}

	public static boolean contem( String codigo ) {

		return FONTES.stream().anyMatch( fonte -> fonte.codigo().equals( codigo ) );
	}

	public static Fonte exigir( String codigo ) throws ArgousFormsApiException {

		return FONTES.stream().filter( fonte -> fonte.codigo().equals( codigo ) ).findFirst()
			.orElseThrow( () -> new ArgousFormsApiException( 400, "FONTE_ASSINATURA_INVALIDA", "Escolha uma fonte do catálogo de assinaturas." ) );
	}

	public static InputStream abrir( String codigo ) throws ArgousFormsApiException {

		Fonte fonte = exigir( codigo );
		InputStream arquivo = FontesAssinatura.class.getResourceAsStream( "/fontes/assinatura/" + fonte.arquivo() );
		if( arquivo == null ) throw new ArgousFormsApiException( 500, "FONTE_ASSINATURA_AUSENTE", "A fonte de assinatura não foi instalada." );
		return arquivo;
	}

	public static JSONArray catalogo() throws Exception {

		JSONArray itens = new JSONArray();
		for( Fonte fonte : FONTES ) itens.put( new JSONObject().put( "codigo", fonte.codigo() ).put( "nome", fonte.nome() )
			.put( "url", "/ArgousForms/fonte-assinatura?codigo=" + fonte.codigo() ) );
		return itens;
	}
}
