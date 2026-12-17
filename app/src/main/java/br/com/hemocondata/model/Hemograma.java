package br.com.hemocondata.model;

import java.util.UUID;

/**
 * Representa os campos de um hemograma que são lançados no Condata.
 * A ordem de digitação fica em {@link br.com.hemocondata.condata.SequenciaCondata}.
 */
public class Hemograma {
    public final String id = UUID.randomUUID().toString();
    public String numeroAmostra = "";

    // Final do pedido digitado no app (o prefixo, ex. "433", fica salvo na tela)
    public String finalPedido = "";

    public StatusExame status = StatusExame.PEDIDO_A_DIGITAR;

    // Leucograma (todos inteiros; diferencial deve somar exatamente 100)
    public int leucocitosAbs;      // WBC * 1000 (ex: 8350)
    public int bastonetes = 0;     // sempre 0 por padrão
    public int segmentados;        // NEUT% inteiro
    public int linfocitos;         // LYMPH% inteiro
    public int monocitos;          // MONO% inteiro
    public int eosinofilos;        // EO% inteiro
    public int basofilos;          // BASO% inteiro

    // Eritrograma (com ponto, igual ao Sysmex XN-550)
    public String hemacias = "";    // RBC (ex: "4.86")
    public String hemoglobina = ""; // HGB (ex: "14.8")
    public String hematocrito = ""; // HCT (ex: "41.9")
    public String rdw = "";         // RDW-CV (ex: "12.5")

    // Plaquetas (inteiro * 1000)
    public int plaquetas;           // PLT * 1000 (ex: 337000)

    // Avisos clínicos / conferência
    public boolean alertaLamina;    // true se "Positivo" ou IG > 0
    public String avisoAjuste = "";

    public int getSomaDiferencial() {
        return bastonetes + segmentados + linfocitos + monocitos + eosinofilos + basofilos;
    }

    public boolean temFinalPedido() {
        return finalPedido != null && !finalPedido.trim().isEmpty();
    }

    /** Junta o prefixo salvo na tela com o final digitado (ex: "433" + "8276"). */
    public String getPedidoCompleto(String prefixo) {
        String p = (prefixo != null) ? prefixo.trim() : "";
        String f = (finalPedido != null) ? finalPedido.trim() : "";
        return p + f;
    }

    /**
     * Ajusta o status conforme o final do pedido, mas só enquanto o exame
     * ainda não começou a ser enviado.
     */
    public void atualizarStatusPeloPedido() {
        if (status == StatusExame.PEDIDO_A_DIGITAR || status == StatusExame.PRONTO) {
            status = temFinalPedido() ? StatusExame.PRONTO : StatusExame.PEDIDO_A_DIGITAR;
        }
    }

    public String getTituloExibicao(String prefixo) {
        if (temFinalPedido()) {
            return "Pedido " + getPedidoCompleto(prefixo);
        }
        if (numeroAmostra != null && !numeroAmostra.isEmpty()) {
            return "Amostra " + numeroAmostra;
        }
        return "Hemograma (" + leucocitosAbs + " / " + hemoglobina + ")";
    }
}
