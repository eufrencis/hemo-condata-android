package br.com.hemocondata.model;

import java.util.Arrays;
import java.util.List;

/**
 * Representa os campos exatos de um hemograma para envio ao Condata.
 */
public class Hemograma {
    public String numeroAmostra = "";

    // Leucograma (todos inteiros; diferencial deve somar exatamente 100)
    public int leucocitosAbs;      // WBC * 1000 (ex: 8350)
    public int bastonetes = 0;     // padrão 0
    public int segmentados;        // NEUT% inteiro
    public int linfocitos;         // LYMPH% inteiro
    public int monocitos;          // MONO% inteiro
    public int eosinofilos;        // EO% inteiro
    public int basofilos;          // BASO% inteiro

    // Eritrograma (aceita ponto, igual ao Sysmex XN-550)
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

    /**
     * Retorna os 15 passos exatos de digitação no Condata começando em Leucócitos Absolutos.
     * String vazia ("") indica que o campo recebe apenas TAB (sem sobrescrever o 0 original).
     */
    public List<String> toSequenciaCondata() {
        return Arrays.asList(
                String.valueOf(leucocitosAbs), // 1. Leucócitos Absolutos (pula Mielócitos e Metamielócitos)
                String.valueOf(bastonetes),    // 2. Bastonetes
                String.valueOf(segmentados),   // 3. Segmentados (pula Neutr. Totais)
                String.valueOf(linfocitos),    // 4. Linfócitos
                String.valueOf(monocitos),     // 5. Monócitos
                String.valueOf(eosinofilos),   // 6. Eosinófilos
                String.valueOf(basofilos),     // 7. Basófilos
                "",                            // 8. Plasmócitos -> apenas TAB (mantém 0)
                "",                            // 9. Linfócitos Atípicos -> apenas TAB (mantém 0)
                hemacias,                      // 10. Hemácias
                hemoglobina,                   // 11. Hemoglobinas
                hematocrito,                   // 12. Hematócritos (pula VCM, HCM, CHCM)
                rdw,                           // 13. RDW
                "",                            // 14. Eritoblastos -> apenas TAB (mantém 0)
                String.valueOf(plaquetas)      // 15. Plaquetas -> PARA
        );
    }

    public static Hemograma exemplo8276() {
        Hemograma h = new Hemograma();
        h.numeroAmostra = "65 (final 8276)";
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
        h.alertaLamina = true;
        h.avisoAjuste = "Exemplo real da folha 8276 (NEUT 56.7->57, MONO 8.5->9, BASO 0.5->0).";
        return h;
    }
}
