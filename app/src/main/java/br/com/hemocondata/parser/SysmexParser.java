package br.com.hemocondata.parser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import br.com.hemocondata.model.Hemograma;

/**
 * Extrai os parâmetros do laudo impresso do Sysmex XN-550 e aplica as regras do Comdata:
 * - WBC e PLT multiplicados por 1000 (inteiros)
 * - Diferencial arredondado para inteiros fechando exatamente em 100% (Método do Maior Resto)
 * - Eritrograma mantido com ponto decimal
 * - Alerta de lâmina se detectar "Positivo" ou IG > 0
 *
 * Tolera o que o OCR costuma fazer: marcadores "+", "-" e "*" ao lado dos valores,
 * colchetes faltando em "[%]", a letra O no lugar do zero (O.01) e linhas do diferencial
 * deslocadas em relação aos nomes (foto em perspectiva).
 *
 * Travas de segurança (o laudo é recusado em vez de entrar errado):
 * - a soma do diferencial precisa fechar perto de 100%;
 * - na leitura pela ordem, cada % precisa bater com absoluto / WBC x 100;
 * - RBC, HGB e HCT precisam bater com o VCM, HCM e CHCM impressos no laudo.
 */
public class SysmexParser {

    private static final String[] DIFERENCIAL = {"NEUT", "LYMPH", "MONO", "EO", "BASO"};

    /** Diferença máxima aceita entre a soma do diferencial e 100%. */
    private static final double TOLERANCIA_SOMA = 2.5;

    /** Diferença máxima entre o % lido e o % calculado pelos absolutos. */
    private static final double TOLERANCIA_PERCENTUAL = 1.0;

    // Diferença máxima entre o índice impresso e o calculado (arredondamento do laudo)
    private static final double TOLERANCIA_VCM = 1.0;
    private static final double TOLERANCIA_HCM = 0.5;
    private static final double TOLERANCIA_CHCM = 0.6;

    // Marcador opcional que o XN-550 imprime ao lado do valor
    private static final String MARCADOR = "\\s*[*+\\-]?\\s*";
    private static final String DECIMAL = "(\\d+[.,]\\d+)";

    /** Número decimal; o grupo 2 só existe se ele vier seguido da unidade 10^3 (valor absoluto). */
    private static final Pattern NUMERO_COM_UNIDADE = Pattern.compile(
            DECIMAL + "(" + MARCADOR + "[\\[(|{]?\\s*10\\s*\\^)?");

    public static Hemograma parse(String textoOcr) {
        if (textoOcr == null || textoOcr.trim().isEmpty()) {
            throw new IllegalArgumentException("Nenhum texto foi reconhecido na imagem.");
        }
        String texto = normalizar(textoOcr);
        Hemograma h = new Hemograma();
        List<String> avisos = new ArrayList<>();

        // Nº amostra (ex: "Nº amostra: 65")
        h.numeroAmostra = extrairGrupo(texto, "amostra\\s*[:.]?\\s*(\\d+)");

        // Parâmetros principais (o número vem logo depois do nome)
        double wbc = Double.parseDouble(obrigatorio(texto, "WBC", DECIMAL));
        double plt = Double.parseDouble(obrigatorio(texto, "PLT", "(\\d+(?:[.,]\\d+)?)"));
        h.leucocitosAbs = (int) Math.round(wbc * 1000.0);
        h.plaquetas = (int) Math.round(plt * 1000.0);

        h.hemacias = obrigatorio(texto, "RBC", DECIMAL);
        h.hemoglobina = obrigatorio(texto, "HGB", DECIMAL);
        h.hematocrito = obrigatorio(texto, "HCT", DECIMAL);
        h.rdw = obrigatorio(texto, "RDW-CV", DECIMAL);
        conferirEritrograma(texto, h, avisos);

        // Diferencial
        Diferencial dif = lerDiferencial(texto, wbc);
        if (dif.aviso != null) avisos.add(dif.aviso);

        h.alertaLamina = texto.toLowerCase(Locale.ROOT).contains("positivo") || dif.temIg;

        int[] fechados = fecharEm100(dif.percentuais);
        h.bastonetes = 0;
        h.segmentados = fechados[0];
        h.linfocitos = fechados[1];
        h.monocitos = fechados[2];
        h.eosinofilos = fechados[3];
        h.basofilos = fechados[4];

        double[] p = dif.percentuais;
        avisos.add(String.format(Locale.US,
                "Original XN-550: NEUT %.1f | LYMPH %.1f | MONO %.1f | EO %.1f | BASO %.1f, fechado em 100%%.",
                p[0], p[1], p[2], p[3], p[4]));
        h.avisoAjuste = String.join(" ", avisos);

        return h;
    }

    // ------------------------------------------------------------------
    // Eritrograma
    // ------------------------------------------------------------------

    /**
     * Confere RBC, HGB e HCT com os índices que o próprio laudo imprime.
     * Se o OCR trocou duas linhas (ex: HGB com o valor do HCT), os índices não batem.
     */
    private static void conferirEritrograma(String texto, Hemograma h, List<String> avisos) {
        double rbc = Double.parseDouble(h.hemacias);
        double hgb = Double.parseDouble(h.hemoglobina);
        double hct = Double.parseDouble(h.hematocrito);
        if (rbc <= 0 || hct <= 0) {
            throw new IllegalArgumentException("RBC ou HCT lido como zero. Tire a foto de novo.");
        }

        Double vcm = opcional(texto, "MCV");
        Double hcm = opcional(texto, "MCH");
        Double chcm = opcional(texto, "MCHC");

        int conferidos = 0;
        List<String> divergentes = new ArrayList<>();
        if (vcm != null) {
            conferidos++;
            if (Math.abs(hct / rbc * 10.0 - vcm) > TOLERANCIA_VCM) divergentes.add("VCM");
        }
        if (hcm != null) {
            conferidos++;
            if (Math.abs(hgb / rbc * 10.0 - hcm) > TOLERANCIA_HCM) divergentes.add("HCM");
        }
        if (chcm != null) {
            conferidos++;
            if (Math.abs(hgb / hct * 100.0 - chcm) > TOLERANCIA_CHCM) divergentes.add("CHCM");
        }

        if (!divergentes.isEmpty()) {
            throw new IllegalArgumentException("Os valores lidos de RBC " + h.hemacias + ", HGB " + h.hemoglobina
                    + " e HCT " + h.hematocrito + " não batem com o " + String.join(", ", divergentes)
                    + " do laudo. A leitura pode ter trocado linhas. Tire a foto de novo, de cima.");
        }
        if (conferidos < 2) {
            avisos.add("Confira hemácias, hemoglobina e hematócrito: o VCM, HCM e CHCM não foram lidos.");
        }
    }

    // ------------------------------------------------------------------
    // Diferencial
    // ------------------------------------------------------------------

    /** Resultado da leitura do diferencial. */
    private static final class Diferencial {
        final double[] percentuais;
        final String aviso;     // null se os % são os do aparelho, conferidos
        final boolean temIg;

        Diferencial(double[] percentuais, String aviso, boolean temIg) {
            this.percentuais = percentuais;
            this.aviso = aviso;
            this.temIg = temIg;
        }
    }

    /**
     * Tenta, em ordem:
     *  1. pelo nome de cada linha (NEUT 7.24 [10^3/uL] 74.9 [%]);
     *  2. pela ordem dos números depois do MPV, conferindo cada % com absoluto / WBC;
     *  3. pelo valor absoluto de cada linha (calcula o %), avisando para conferir.
     */
    private static Diferencial lerDiferencial(String texto, double wbc) {
        boolean igPorNome = temIgPorNome(texto);

        double[] porNome = lerPorNome(texto);
        if (porNome != null) {
            return new Diferencial(porNome, null, igPorNome);
        }

        Diferencial porOrdem = lerPorOrdem(texto, wbc);
        if (porOrdem != null) {
            return new Diferencial(porOrdem.percentuais, porOrdem.aviso, igPorNome || porOrdem.temIg);
        }

        return lerPorAbsolutoDeCadaLinha(texto, wbc, igPorNome);
    }

    /** 1. Pelo nome: só vale se os 5 % forem lidos e a soma fechar perto de 100. */
    private static double[] lerPorNome(String texto) {
        double[] p = new double[DIFERENCIAL.length];
        double soma = 0;
        for (int i = 0; i < DIFERENCIAL.length; i++) {
            Double v = extrairPercentual(texto, DIFERENCIAL[i]);
            if (v == null) return null;
            p[i] = v;
            soma += v;
        }
        return Math.abs(soma - 100.0) <= TOLERANCIA_SOMA ? p : null;
    }

    /**
     * 2. Pela ordem. O laudo sempre traz NEUT, LYMPH, MONO, EO, BASO e IG nessa ordem.
     * Mesmo que as linhas fiquem deslocadas, a sequência de números se mantém:
     * cada número seguido de "10^3" é um absoluto; os outros são percentuais.
     */
    private static Diferencial lerPorOrdem(String texto, double wbc) {
        String secao = secaoDoDiferencial(texto);
        if (secao == null || wbc <= 0) return null;

        List<Double> absolutos = new ArrayList<>();
        List<Double> percentuais = new ArrayList<>();
        Matcher m = NUMERO_COM_UNIDADE.matcher(secao);
        while (m.find()) {
            double v = Double.parseDouble(m.group(1).replace(",", "."));
            if (m.group(2) != null) absolutos.add(v); else percentuais.add(v);
        }
        if (absolutos.size() < DIFERENCIAL.length) return null;

        // Usa o % do aparelho quando ele bate com o absoluto da mesma posição;
        // senão (ou se os % não vieram completos) calcula pelo absoluto.
        boolean temPercentuais = percentuais.size() >= DIFERENCIAL.length;
        List<String> calculados = new ArrayList<>();
        double[] p = new double[DIFERENCIAL.length];
        double soma = 0;
        for (int i = 0; i < DIFERENCIAL.length; i++) {
            double calculado = absolutos.get(i) / wbc * 100.0;
            if (temPercentuais && Math.abs(percentuais.get(i) - calculado) <= TOLERANCIA_PERCENTUAL) {
                p[i] = percentuais.get(i);
            } else {
                p[i] = umaCasa(calculado);
                calculados.add(DIFERENCIAL[i]);
            }
            soma += p[i];
        }
        if (Math.abs(soma - 100.0) > TOLERANCIA_SOMA) return null;

        String aviso = calculados.isEmpty() ? null
                : "Confira no laudo: " + String.join(", ", calculados)
                  + " calculado pelo valor absoluto, porque o % não foi lido.";
        return new Diferencial(p, aviso, igPelaOrdem(absolutos, percentuais));
    }

    /** 3. Pelo absoluto da linha de cada nome. */
    private static Diferencial lerPorAbsolutoDeCadaLinha(String texto, double wbc, boolean temIg) {
        List<String> calculados = new ArrayList<>();
        double[] p = new double[DIFERENCIAL.length];
        double soma = 0;
        for (int i = 0; i < DIFERENCIAL.length; i++) {
            Double lido = extrairPercentual(texto, DIFERENCIAL[i]);
            Double abs = extrairAbsoluto(texto, DIFERENCIAL[i]);
            Double calculado = (abs != null && wbc > 0) ? abs / wbc * 100.0 : null;

            if (lido != null && (calculado == null || Math.abs(lido - calculado) <= TOLERANCIA_PERCENTUAL)) {
                p[i] = lido;
            } else if (calculado != null) {
                p[i] = umaCasa(calculado);
                calculados.add(DIFERENCIAL[i]);
            } else {
                throw new IllegalArgumentException("Não foi possível ler o " + DIFERENCIAL[i]
                        + " (nem o % nem o valor absoluto). Tire a foto de novo, de cima e com a folha reta.");
            }
            soma += p[i];
        }
        if (Math.abs(soma - 100.0) > TOLERANCIA_SOMA) {
            throw new IllegalArgumentException(String.format(Locale.US,
                    "Diferencial fora de 100%% (soma lida = %.1f%%). Tire a foto de novo, de cima, ou digite os valores.",
                    soma));
        }
        String aviso = calculados.isEmpty() ? null
                : "Confira no laudo: " + String.join(", ", calculados)
                  + " calculado pelo valor absoluto, porque o % não foi lido.";
        return new Diferencial(p, aviso, temIg);
    }

    /** Texto depois da linha do MPV (ou do RDW-CV), onde começa o diferencial. */
    private static String secaoDoDiferencial(String texto) {
        for (String marco : new String[]{"MPV", "RDW-CV"}) {
            Matcher m = Pattern.compile("(?im)^\\s*" + Pattern.quote(marco) + "\\b[^\\n]*\\n").matcher(texto);
            if (m.find()) return texto.substring(m.end());
        }
        return null;
    }

    private static boolean igPelaOrdem(List<Double> absolutos, List<Double> percentuais) {
        int ig = DIFERENCIAL.length; // 6º item
        return (absolutos.size() > ig && absolutos.get(ig) > 0)
                || (percentuais.size() > ig && percentuais.get(ig) > 0);
    }

    private static boolean temIgPorNome(String texto) {
        Double pct = extrairPercentual(texto, "IG");
        Double abs = extrairAbsoluto(texto, "IG");
        return (pct != null && pct > 0) || (abs != null && abs > 0);
    }

    private static double umaCasa(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    /**
     * Arredondamento pelo Método do Maior Resto (Hamilton) garantindo soma exata = 100.
     */
    public static int[] fecharEm100(double[] valores) {
        int[] inteiros = new int[valores.length];
        double[] restos = new double[valores.length];
        int soma = 0;

        for (int i = 0; i < valores.length; i++) {
            inteiros[i] = (int) Math.floor(valores[i]);
            restos[i] = valores[i] - inteiros[i];
            soma += inteiros[i];
        }

        int faltam = 100 - soma;
        while (faltam > 0) {
            int idxMaior = 0;
            for (int i = 1; i < restos.length; i++) {
                if (restos[i] > restos[idxMaior]) {
                    idxMaior = i;
                }
            }
            inteiros[idxMaior]++;
            restos[idxMaior] = -1.0;
            faltam--;
        }

        // Caso raro de soma > 100 (ex: OCR leu 100.8)
        while (faltam < 0) {
            int idxMaiorValor = 0;
            for (int i = 1; i < inteiros.length; i++) {
                if (inteiros[i] > inteiros[idxMaiorValor]) {
                    idxMaiorValor = i;
                }
            }
            inteiros[idxMaiorValor]--;
            faltam++;
        }

        return inteiros;
    }

    // ------------------------------------------------------------------
    // Extração
    // ------------------------------------------------------------------

    /**
     * Percentual da linha da sigla: o número decimal seguido de "%"
     * (aceita "[%]", "[%", "%]", "%" e marcador antes). Ex: "NEUT 7.24 + [10^3/uL] 74.9 + [%]".
     */
    static Double extrairPercentual(String texto, String sigla) {
        Pattern p = Pattern.compile("(?im)^\\s*" + sigla + "\\b[^\\n]*?" + DECIMAL
                + MARCADOR + "[\\[(|{]?\\s*%");
        Matcher m = p.matcher(texto);
        return m.find() ? Double.parseDouble(m.group(1).replace(",", ".")) : null;
    }

    /** Valor absoluto: o primeiro decimal logo depois da sigla. Ex: "NEUT 7.24 + [10^3/uL]". */
    static Double extrairAbsoluto(String texto, String sigla) {
        Pattern p = Pattern.compile("(?im)^\\s*" + sigla + "\\b" + MARCADOR + DECIMAL);
        Matcher m = p.matcher(texto);
        return m.find() ? Double.parseDouble(m.group(1).replace(",", ".")) : null;
    }

    /** Campo obrigatório: o número logo depois do nome (com marcador opcional entre eles). */
    private static String obrigatorio(String texto, String nome, String numero) {
        String valor = extrairGrupo(texto, "\\b" + Pattern.quote(nome) + "\\b" + MARCADOR + numero);
        if (valor.isEmpty()) {
            throw new IllegalArgumentException("Não foi possível ler o campo " + nome + " na foto.");
        }
        return valor.replace(",", ".");
    }

    /** Campo usado só para conferência; null se não foi lido. */
    private static Double opcional(String texto, String nome) {
        String valor = extrairGrupo(texto, "\\b" + Pattern.quote(nome) + "\\b" + MARCADOR + DECIMAL);
        return valor.isEmpty() ? null : Double.parseDouble(valor.replace(",", "."));
    }

    private static String extrairGrupo(String texto, String regex) {
        Pattern p = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(texto);
        return m.find() ? m.group(1).trim() : "";
    }

    /** Corrige a letra O lida no lugar do zero dentro de números (O.01, 0.O1, 1O.5). */
    static String normalizar(String texto) {
        String t = texto.replaceAll("(?<![A-Za-z])[Oo](?=[.,]\\d)", "0");
        t = t.replaceAll("(?<=\\d[.,])[Oo]", "0");
        t = t.replaceAll("(?<=[.,]\\d)[Oo]", "0");
        t = t.replaceAll("(?<=\\d)[Oo](?=[.,]\\d)", "0");
        return t;
    }
}
