package br.com.hemocondata.condata;

/**
 * Pausas usadas durante a digitação, para dar tempo do Comdata reagir.
 * Os quatro primeiros tempos podem ser ajustados na tela do app;
 * o objetivo é ser confiável, não rápido.
 */
public final class TemposCondata {

    /** Padrões (em ms) usados na primeira vez que o app abre. */
    public static final long PADRAO_APOS_PEDIDO_MS = 2000;
    public static final long PADRAO_APOS_EXAME_MS = 1500;
    public static final long PADRAO_ENTRE_CAMPOS_MS = 300;
    public static final long PADRAO_APOS_INCLUIR_MS = 2000;
    public static final long PADRAO_APOS_CANCELAR_MS = 1000;

    /** Depois de digitar o pedido (o Comdata busca o paciente e vai sozinho para o Exame). */
    public final long aposPedidoMs;

    /** Depois do TAB do exame 34 (o Comdata abre a aba Hemograma). */
    public final long aposExameMs;

    /** Antes e depois de cada TAB, para o Comdata processar o campo. */
    public final long entreCamposMs;

    /** Depois do ENTER no Incluir (o Comdata salva o resultado). */
    public final long aposIncluirMs;

    /** Depois do ENTER no Cancelar (volta para o campo Pedido). */
    public final long aposCancelarMs;

    public TemposCondata(long aposPedidoMs, long aposExameMs, long entreCamposMs,
                         long aposIncluirMs, long aposCancelarMs) {
        this.aposPedidoMs = aposPedidoMs;
        this.aposExameMs = aposExameMs;
        this.entreCamposMs = entreCamposMs;
        this.aposIncluirMs = aposIncluirMs;
        this.aposCancelarMs = aposCancelarMs;
    }

    public static TemposCondata padrao() {
        return new TemposCondata(PADRAO_APOS_PEDIDO_MS, PADRAO_APOS_EXAME_MS, PADRAO_ENTRE_CAMPOS_MS,
                PADRAO_APOS_INCLUIR_MS, PADRAO_APOS_CANCELAR_MS);
    }

    /** Sem pausas, para os testes. */
    public static TemposCondata semPausas() {
        return new TemposCondata(0, 0, 0, 0, 0);
    }
}
