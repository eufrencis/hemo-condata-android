package br.com.hemocondata.condata;

import java.util.ArrayList;
import java.util.List;

import br.com.hemocondata.model.Hemograma;

/**
 * Monta a ordem exata de teclas da tela "Digitação de Resultado dos Exames - Inclusão"
 * do Comdata para um hemograma. A digitação começa com o cursor no campo Pedido
 * e termina com o cursor de volta no campo Pedido, pronto para o próximo exame.
 *
 * Fluxo:
 *  Pedido (7 dígitos; o Comdata pula sozinho para Exame, sem TAB) -> Exame 34 -> TAB
 *  Leucócitos Abs -> TAB
 *  Mielócitos (TAB) -> Metamielócitos (TAB) -> Bastonetes -> TAB
 *  Segmentados -> TAB (Neutr. Totais é preenchido pelo Comdata e pulado)
 *  Linfócitos, Monócitos, Eosinófilos, Basófilos (cada um com TAB)
 *  Plasmócitos (TAB) -> Linfócitos Atípicos (TAB)
 *  Hemácias, Hemoglobinas, Hematócritos, RDW (cada um com TAB; VCM/HCM/CHCM não são campos)
 *  Eritoblastos (TAB) -> Plaquetas -> TAB -> Observação (TAB) -> Incluir (ENTER)
 *  Depois de salvar: 3 TABs até Cancelar -> ENTER -> volta ao Pedido
 *
 * Com voltarAoPedido = false ("Enviar só este exame") a digitação aperta o Incluir e para,
 * sem ir até o Cancelar.
 */
public final class SequenciaCondata {

    public static final String CODIGO_EXAME_HEMOGRAMA = "34";
    /** Depois do Incluir, 3 TABs levam ao botão Cancelar. */
    public static final int TABS_APOS_INCLUIR_ATE_CANCELAR = 3;

    /** O Comdata só pula sozinho para o Exame quando o pedido está completo. */
    public static final int DIGITOS_DO_PEDIDO = 7;

    /** Caracteres que o teclado Bluetooth do app sabe digitar. */
    private static final String CARACTERES_PERMITIDOS = "0123456789.,-";

    private SequenciaCondata() {
    }

    /**
     * Lista os problemas que impedem o envio do exame. Lista vazia = pode enviar.
     */
    public static List<String> validar(Hemograma h, String prefixo) {
        List<String> problemas = new ArrayList<>();
        if (!h.temFinalPedido()) {
            problemas.add("Falta o final do pedido.");
        } else if (!somenteDigitos(h.getPedidoCompleto(prefixo))) {
            problemas.add("O número do pedido deve ter só números.");
        } else if (h.getPedidoCompleto(prefixo).length() != DIGITOS_DO_PEDIDO) {
            problemas.add("O pedido " + h.getPedidoCompleto(prefixo) + " deve ter "
                    + DIGITOS_DO_PEDIDO + " dígitos.");
        }
        if (h.leucocitosAbs <= 0) {
            problemas.add("Leucócitos sem valor.");
        }
        if (h.getSomaDiferencial() != 100) {
            problemas.add("Diferencial soma " + h.getSomaDiferencial() + "%, precisa ser 100%.");
        }
        validarDecimal(problemas, h.hemacias, "Hemácias");
        validarDecimal(problemas, h.hemoglobina, "Hemoglobina");
        validarDecimal(problemas, h.hematocrito, "Hematócrito");
        validarDecimal(problemas, h.rdw, "RDW");
        if (h.plaquetas <= 0) {
            problemas.add("Plaquetas sem valor.");
        }
        return problemas;
    }

    /** Sequência da fila: inclui o exame e volta ao Pedido. */
    public static List<PassoTeclado> montar(Hemograma h, String prefixo, TemposCondata tempos) {
        return montar(h, prefixo, tempos, true);
    }

    /**
     * Monta os passos de digitação. Chame {@link #validar} antes.
     *
     * @param voltarAoPedido true = depois do Incluir vai ao Cancelar e volta ao Pedido (fila);
     *                       false = aperta o Incluir e para (envio avulso)
     * @throws IllegalArgumentException se algum valor tiver caractere que o teclado não digita
     */
    public static List<PassoTeclado> montar(Hemograma h, String prefixo, TemposCondata tempos,
                                            boolean voltarAoPedido) {
        List<PassoTeclado> p = new ArrayList<>();

        // Cabeçalho: pedido e exame
        // Pedido: sem TAB, o Comdata pula sozinho para o Exame ao completar os 7 dígitos
        String pedido = h.getPedidoCompleto(prefixo);
        verificarCaracteres(pedido, "Pedido");
        p.add(PassoTeclado.texto(pedido, "Pedido"));
        p.add(PassoTeclado.pausa(tempos.aposPedidoMs, "Comdata busca o paciente"));
        campo(p, CODIGO_EXAME_HEMOGRAMA, "Exame", tempos);
        p.add(PassoTeclado.pausa(tempos.aposExameMs, "Comdata abre a aba Hemograma"));

        // Leucograma
        campo(p, String.valueOf(h.leucocitosAbs), "Leucócitos Absolutos", tempos);
        soTab(p, "Mielócitos", tempos);
        soTab(p, "Metamielócitos", tempos);
        campo(p, String.valueOf(h.bastonetes), "Bastonetes", tempos);
        campo(p, String.valueOf(h.segmentados), "Segmentados", tempos);
        campo(p, String.valueOf(h.linfocitos), "Linfócitos", tempos);
        campo(p, String.valueOf(h.monocitos), "Monócitos", tempos);
        campo(p, String.valueOf(h.eosinofilos), "Eosinófilos", tempos);
        campo(p, String.valueOf(h.basofilos), "Basófilos", tempos);
        soTab(p, "Plasmócitos", tempos);
        soTab(p, "Linfócitos Atípicos", tempos);

        // Eritrograma (com ponto)
        campo(p, comPonto(h.hemacias), "Hemácias", tempos);
        campo(p, comPonto(h.hemoglobina), "Hemoglobinas", tempos);
        campo(p, comPonto(h.hematocrito), "Hematócritos", tempos);
        campo(p, comPonto(h.rdw), "RDW", tempos);
        soTab(p, "Eritoblastos", tempos);

        // Plaquetas e fechamento
        campo(p, String.valueOf(h.plaquetas), "Plaquetas", tempos);
        soTab(p, "Observação", tempos);
        p.add(PassoTeclado.enter("Incluir"));

        if (!voltarAoPedido) {
            return p; // envio avulso: incluiu e para
        }

        p.add(PassoTeclado.pausa(tempos.aposIncluirMs, "Comdata salva o resultado"));

        // Volta para o Pedido pelo botão Cancelar
        for (int i = 1; i <= TABS_APOS_INCLUIR_ATE_CANCELAR; i++) {
            soTab(p, "Até Cancelar " + i + "/" + TABS_APOS_INCLUIR_ATE_CANCELAR, tempos);
        }
        p.add(PassoTeclado.enter("Cancelar"));
        p.add(PassoTeclado.pausa(tempos.aposCancelarMs, "Comdata volta ao campo Pedido"));

        return p;
    }

    /** Digita o valor, espera o Comdata processar e dá TAB. */
    private static void campo(List<PassoTeclado> p, String valor, String nome, TemposCondata t) {
        verificarCaracteres(valor, nome);
        p.add(PassoTeclado.texto(valor, nome));
        if (t.entreCamposMs > 0) {
            p.add(PassoTeclado.pausa(t.entreCamposMs, "Antes do TAB"));
        }
        soTab(p, nome, t);
    }

    /** Só dá TAB, mantendo o valor que já está no campo (ex: o 0 dos Plasmócitos). */
    private static void soTab(List<PassoTeclado> p, String nome, TemposCondata t) {
        p.add(PassoTeclado.tab(nome));
        if (t.entreCamposMs > 0) {
            p.add(PassoTeclado.pausa(t.entreCamposMs, "Depois do TAB"));
        }
    }

    private static String comPonto(String valor) {
        return valor == null ? "" : valor.trim().replace(",", ".");
    }

    private static void verificarCaracteres(String valor, String nome) {
        for (int i = 0; i < valor.length(); i++) {
            if (CARACTERES_PERMITIDOS.indexOf(valor.charAt(i)) < 0) {
                throw new IllegalArgumentException(
                        "O campo " + nome + " tem um caractere que o app não digita: \"" + valor + "\"");
            }
        }
    }

    private static void validarDecimal(List<String> problemas, String valor, String nome) {
        String v = comPonto(valor);
        if (v.isEmpty()) {
            problemas.add(nome + " sem valor.");
            return;
        }
        try {
            Double.parseDouble(v);
        } catch (NumberFormatException e) {
            problemas.add(nome + " com valor inválido: " + valor);
        }
    }

    private static boolean somenteDigitos(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) return false;
        }
        return true;
    }
}
