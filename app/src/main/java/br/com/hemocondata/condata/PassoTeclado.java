package br.com.hemocondata.condata;

/**
 * Um passo da digitação no Condata: um texto, uma tecla ou uma pausa.
 * A descrição serve para leitura do código e para os testes ("Leucócitos", "Incluir"...).
 */
public final class PassoTeclado {

    public enum Tipo { TEXTO, TAB, ENTER, PAUSA }

    public final Tipo tipo;
    public final String texto;      // usado só em TEXTO
    public final long pausaMs;      // usado só em PAUSA
    public final String descricao;

    private PassoTeclado(Tipo tipo, String texto, long pausaMs, String descricao) {
        this.tipo = tipo;
        this.texto = texto;
        this.pausaMs = pausaMs;
        this.descricao = descricao;
    }

    public static PassoTeclado texto(String texto, String descricao) {
        return new PassoTeclado(Tipo.TEXTO, texto != null ? texto : "", 0, descricao);
    }

    public static PassoTeclado tab(String descricao) {
        return new PassoTeclado(Tipo.TAB, null, 0, descricao);
    }

    public static PassoTeclado enter(String descricao) {
        return new PassoTeclado(Tipo.ENTER, null, 0, descricao);
    }

    public static PassoTeclado pausa(long ms, String descricao) {
        return new PassoTeclado(Tipo.PAUSA, null, Math.max(0, ms), descricao);
    }

    @Override
    public String toString() {
        switch (tipo) {
            case TEXTO: return "TEXTO(" + texto + ") " + descricao;
            case PAUSA: return "PAUSA(" + pausaMs + "ms) " + descricao;
            default:    return tipo + " " + descricao;
        }
    }
}
