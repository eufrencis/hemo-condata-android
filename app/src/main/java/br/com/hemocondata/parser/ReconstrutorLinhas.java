package br.com.hemocondata.parser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Junta os pedaços de texto do OCR que estão na mesma linha da folha.
 *
 * O OCR costuma devolver "NEUT 14.89 + [10^3/uL]" e "88.9 + [%]" como pedaços separados.
 * Para juntar os dois mesmo com a foto inclinada:
 *  1. mede a inclinação média dos pedaços e "desgira" as posições;
 *  2. usa uma tolerância proporcional à altura da letra (e não um valor fixo em pixels),
 *     o que funciona tanto em foto da câmera quanto em foto compactada pelo WhatsApp.
 *
 * Não depende do Android, para poder ser testada no computador.
 */
public final class ReconstrutorLinhas {

    /** Fração da altura da letra aceita como "mesma linha". */
    private static final double TOLERANCIA_EM_ALTURAS = 0.6;

    /** Um pedaço de texto com os 4 cantos: superior esquerdo, superior direito, inferior direito, inferior esquerdo. */
    public static final class Trecho {
        final String texto;
        final double[] xs;
        final double[] ys;

        public Trecho(String texto, double[] xs, double[] ys) {
            this.texto = texto;
            this.xs = xs;
            this.ys = ys;
        }

        double centroX() { return (xs[0] + xs[1] + xs[2] + xs[3]) / 4.0; }
        double centroY() { return (ys[0] + ys[1] + ys[2] + ys[3]) / 4.0; }

        /** Inclinação da borda de cima, em radianos. */
        double angulo() { return Math.atan2(ys[1] - ys[0], xs[1] - xs[0]); }

        double largura() { return Math.hypot(xs[1] - xs[0], ys[1] - ys[0]); }

        double altura() { return Math.hypot(xs[3] - xs[0], ys[3] - ys[0]); }
    }

    private ReconstrutorLinhas() {
    }

    public static String reconstruir(List<Trecho> trechos) {
        if (trechos.isEmpty()) return "";

        double angulo = anguloMediano(trechos);
        double cos = Math.cos(angulo);
        double sin = Math.sin(angulo);
        double tolerancia = Math.max(1.0, alturaMediana(trechos) * TOLERANCIA_EM_ALTURAS);

        // Posições já "desgiradas"
        List<double[]> pos = new ArrayList<>(); // {x, y, índice}
        for (int i = 0; i < trechos.size(); i++) {
            Trecho t = trechos.get(i);
            double x = t.centroX(), y = t.centroY();
            pos.add(new double[]{x * cos + y * sin, -x * sin + y * cos, i});
        }
        pos.sort((a, b) -> Double.compare(a[1], b[1]));

        // Agrupa de cima para baixo comparando com a média da linha atual
        List<List<double[]>> linhas = new ArrayList<>();
        List<double[]> atual = null;
        double somaY = 0;
        for (double[] p : pos) {
            if (atual != null && Math.abs(p[1] - somaY / atual.size()) <= tolerancia) {
                atual.add(p);
                somaY += p[1];
            } else {
                atual = new ArrayList<>();
                atual.add(p);
                somaY = p[1];
                linhas.add(atual);
            }
        }

        StringBuilder sb = new StringBuilder();
        for (List<double[]> linha : linhas) {
            linha.sort((a, b) -> Double.compare(a[0], b[0]));
            for (int i = 0; i < linha.size(); i++) {
                if (i > 0) sb.append(' ');
                sb.append(trechos.get((int) linha.get(i)[2]).texto);
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    /** Mediana da inclinação, usando só pedaços mais largos que altos (os mais confiáveis). */
    private static double anguloMediano(List<Trecho> trechos) {
        List<Double> angulos = new ArrayList<>();
        for (Trecho t : trechos) {
            if (t.largura() > 2 * t.altura()) angulos.add(t.angulo());
        }
        if (angulos.isEmpty()) {
            for (Trecho t : trechos) angulos.add(t.angulo());
        }
        return mediana(angulos);
    }

    private static double alturaMediana(List<Trecho> trechos) {
        List<Double> alturas = new ArrayList<>();
        for (Trecho t : trechos) alturas.add(t.altura());
        return mediana(alturas);
    }

    private static double mediana(List<Double> valores) {
        Collections.sort(valores);
        return valores.get(valores.size() / 2);
    }
}
