package br.com.hemocondata.condata;

/**
 * Pausas usadas durante a digitação, para dar tempo do Condata reagir.
 * O Condata não avisa quando terminou de salvar, por isso a pausa depois
 * do Incluir pode ser ajustada na tela do app.
 */
public final class TemposCondata {

    /** Depois de digitar o pedido e dar TAB (o Condata busca o paciente). */
    public final long aposPedidoMs;

    /** Depois de digitar o exame 34 e dar TAB (abre a aba Hemograma). */
    public final long aposExameMs;

    /** Depois do ENTER no Incluir (o Condata salva o resultado). */
    public final long aposIncluirMs;

    /** Depois do ENTER no Cancelar (volta para o campo Pedido). */
    public final long aposCancelarMs;

    /** Pequena pausa depois de cada TAB, para o foco trocar de campo. */
    public final long entreCamposMs;

    public TemposCondata(long aposPedidoMs, long aposExameMs, long aposIncluirMs,
                         long aposCancelarMs, long entreCamposMs) {
        this.aposPedidoMs = aposPedidoMs;
        this.aposExameMs = aposExameMs;
        this.aposIncluirMs = aposIncluirMs;
        this.aposCancelarMs = aposCancelarMs;
        this.entreCamposMs = entreCamposMs;
    }

    /** Valores iniciais; só a pausa do Incluir vem da tela. */
    public static TemposCondata padrao(long aposIncluirMs) {
        return new TemposCondata(800, 1000, aposIncluirMs, 1000, 120);
    }

    /** Sem pausas, para os testes. */
    public static TemposCondata semPausas() {
        return new TemposCondata(0, 0, 0, 0, 0);
    }
}
