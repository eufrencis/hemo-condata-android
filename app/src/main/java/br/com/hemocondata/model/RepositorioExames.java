package br.com.hemocondata.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Guarda a fila de exames em memória enquanto o app estiver vivo.
 * Fica fora da tela para a fila não sumir se a tela for recriada.
 * O serviço Bluetooth em primeiro plano mantém o processo do app vivo.
 *
 * Usado apenas pela thread principal.
 */
public final class RepositorioExames {

    private static final RepositorioExames INSTANCIA = new RepositorioExames();

    private final List<Hemograma> exames = new ArrayList<>();

    private RepositorioExames() {
    }

    public static RepositorioExames get() {
        return INSTANCIA;
    }

    /** Lista na ordem de envio: o mais antigo primeiro. */
    public List<Hemograma> getExames() {
        return exames;
    }

    public void adicionar(Hemograma h) {
        exames.add(h);
    }

    public void remover(Hemograma h) {
        exames.remove(h);
    }

    public void limpar() {
        exames.clear();
    }

    public Hemograma buscar(String id) {
        if (id == null) return null;
        for (Hemograma h : exames) {
            if (h.id.equals(id)) return h;
        }
        return null;
    }
}
