package br.com.hemocondata.condata;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import br.com.hemocondata.model.Hemograma;
import br.com.hemocondata.model.StatusExame;

import static org.junit.Assert.*;

public class SequenciaCondataTest {

    /** Laudo 8276 já arredondado, com o final do pedido digitado. */
    static Hemograma exame8276() {
        Hemograma h = new Hemograma();
        h.finalPedido = "8276";
        h.leucocitosAbs = 8350;
        h.bastonetes = 0;
        h.segmentados = 57;
        h.linfocitos = 33;
        h.monocitos = 9;
        h.eosinofilos = 1;
        h.basofilos = 0;
        h.hemacias = "4.86";
        h.hemoglobina = "14.8";
        h.hematocrito = "41.9";
        h.rdw = "12.5";
        h.plaquetas = 337000;
        h.atualizarStatusPeloPedido();
        return h;
    }

    /** Converte os passos em texto legível, sem as pausas. */
    private static List<String> teclas(List<PassoTeclado> passos) {
        List<String> r = new ArrayList<>();
        for (PassoTeclado p : passos) {
            switch (p.tipo) {
                case TEXTO: r.add(p.texto); break;
                case TAB:   r.add("TAB"); break;
                case ENTER: r.add("ENTER"); break;
                default: break;
            }
        }
        return r;
    }

    @Test
    public void deveMontarFluxoCompletoDoCondata() {
        List<PassoTeclado> passos = SequenciaCondata.montar(exame8276(), "433", TemposCondata.semPausas());

        List<String> esperado = List.of(
                "4338276", "TAB",          // Pedido
                "34", "TAB",               // Exame
                "8350", "TAB",             // Leucócitos Absolutos
                "TAB",                     // Mielócitos
                "TAB",                     // Metamielócitos
                "0", "TAB",                // Bastonetes
                "57", "TAB",               // Segmentados (Neutr. Totais pulado pelo Condata)
                "33", "TAB",               // Linfócitos
                "9", "TAB",                // Monócitos
                "1", "TAB",                // Eosinófilos
                "0", "TAB",                // Basófilos
                "TAB",                     // Plasmócitos
                "TAB",                     // Linfócitos Atípicos
                "4.86", "TAB",             // Hemácias
                "14.8", "TAB",             // Hemoglobinas
                "41.9", "TAB",             // Hematócritos
                "12.5", "TAB",             // RDW
                "TAB",                     // Eritoblastos
                "337000", "TAB",           // Plaquetas
                "TAB",                     // Observação
                "ENTER",                   // Incluir
                "TAB", "TAB", "TAB", "TAB", "TAB", "TAB", // do Exame até Cancelar
                "ENTER"                    // Cancelar -> volta ao Pedido
        );
        assertEquals(esperado, teclas(passos));
    }

    @Test
    public void deveTerPausaDepoisDoIncluir() {
        List<PassoTeclado> passos = SequenciaCondata.montar(exame8276(), "433", TemposCondata.padrao(2500));
        int idxIncluir = -1;
        for (int i = 0; i < passos.size(); i++) {
            if (passos.get(i).tipo == PassoTeclado.Tipo.ENTER && "Incluir".equals(passos.get(i).descricao)) {
                idxIncluir = i;
            }
        }
        assertTrue(idxIncluir >= 0);
        PassoTeclado seguinte = passos.get(idxIncluir + 1);
        assertEquals(PassoTeclado.Tipo.PAUSA, seguinte.tipo);
        assertEquals(2500, seguinte.pausaMs);
    }

    @Test
    public void exameCompletoNaoTemProblemas() {
        assertTrue(SequenciaCondata.validar(exame8276(), "433").isEmpty());
        assertEquals(StatusExame.PRONTO, exame8276().status);
    }

    @Test
    public void deveApontarPedidoVazioEDiferencialErrado() {
        Hemograma h = exame8276();
        h.finalPedido = "";
        h.segmentados = 50;
        h.atualizarStatusPeloPedido();

        List<String> problemas = SequenciaCondata.validar(h, "433");
        assertEquals(StatusExame.PEDIDO_A_DIGITAR, h.status);
        assertTrue(problemas.contains("Falta o final do pedido."));
        assertTrue(problemas.contains("Diferencial soma 93%, precisa ser 100%."));
    }

    @Test
    public void deveTrocarVirgulaPorPontoNoEritrograma() {
        Hemograma h = exame8276();
        h.hemoglobina = "14,8";
        assertTrue(teclas(SequenciaCondata.montar(h, "433", TemposCondata.semPausas())).contains("14.8"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void deveRecusarCaractereQueOTecladoNaoDigita() {
        Hemograma h = exame8276();
        h.rdw = "12.5%";
        SequenciaCondata.montar(h, "433", TemposCondata.semPausas());
    }
}
