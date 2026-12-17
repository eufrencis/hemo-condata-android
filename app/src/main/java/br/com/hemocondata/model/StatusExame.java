package br.com.hemocondata.model;

/**
 * Situação de um exame dentro da fila de envio ao Condata.
 */
public enum StatusExame {

    /** Laudo lido, mas o final do pedido ainda não foi digitado no app. */
    PEDIDO_A_DIGITAR("Pedido a digitar"),

    /** Pedido preenchido; o exame entra na próxima execução da fila. */
    PRONTO("Pronto"),

    /** O app está digitando este exame no Condata agora. */
    ENVIANDO("Enviando..."),

    /** Digitado e incluído no Condata. */
    ENVIADO("Enviado"),

    /** "Enviar só este exame": tudo digitado, falta o usuário apertar Incluir no Condata. */
    FALTA_INCLUIR("Digitado, falta Incluir"),

    /** O envio foi parado no meio; é preciso cancelar no Condata e enviar de novo. */
    INTERROMPIDO("Interrompido");

    private final String rotulo;

    StatusExame(String rotulo) {
        this.rotulo = rotulo;
    }

    public String getRotulo() {
        return rotulo;
    }

    /** Indica se o exame ainda precisa ser enviado numa próxima execução da fila. */
    public boolean aguardandoEnvio() {
        return this == PRONTO || this == INTERROMPIDO;
    }
}
