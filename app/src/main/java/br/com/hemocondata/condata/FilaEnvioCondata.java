package br.com.hemocondata.condata;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import br.com.hemocondata.model.Hemograma;
import br.com.hemocondata.model.StatusExame;

/**
 * Digita no Comdata, em sequência, todos os exames recebidos, numa thread própria.
 *
 * Paradas:
 *  - pararAposAtual(): termina o exame em andamento (até voltar ao Pedido) e para.
 *  - pararAgora(): para na hora; o exame em andamento fica INTERROMPIDO e o usuário
 *    precisa cancelar no Comdata o que ficou preenchido pela metade.
 *
 * Os status dos exames e os avisos são entregues pelo callbackExecutor
 * (no app, a thread principal), para a tela poder atualizar com segurança.
 */
public class FilaEnvioCondata {

    public interface Listener {
        void onStatusExame(Hemograma exame);

        /** A fila terminou ou parou. concluida = todos os exames foram enviados. */
        void onFilaParada(boolean concluida, String mensagem);
    }

    /** Um exame com os passos já montados (montados antes de iniciar a fila). */
    public static final class Item {
        public final Hemograma exame;
        public final List<PassoTeclado> passos;
        /** Status quando a digitação termina: ENVIADO na fila, FALTA_INCLUIR no envio avulso. */
        public final StatusExame statusAoTerminar;

        public Item(Hemograma exame, List<PassoTeclado> passos) {
            this(exame, passos, StatusExame.ENVIADO);
        }

        public Item(Hemograma exame, List<PassoTeclado> passos, StatusExame statusAoTerminar) {
            this.exame = exame;
            this.passos = passos;
            this.statusAoTerminar = statusAoTerminar;
        }
    }

    private final TecladoHid teclado;
    private final Executor callbackExecutor;
    private final Listener listener;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private volatile boolean rodando = false;
    private volatile boolean pararAposAtual = false;
    private Future<?> tarefa;

    public FilaEnvioCondata(TecladoHid teclado, Executor callbackExecutor, Listener listener) {
        this.teclado = teclado;
        this.callbackExecutor = callbackExecutor;
        this.listener = listener;
    }

    public boolean isRodando() {
        return rodando;
    }

    /** Inicia a fila. Retorna false se já estiver rodando ou se a lista estiver vazia. */
    public synchronized boolean iniciar(List<Item> itens) {
        if (rodando || itens == null || itens.isEmpty()) {
            return false;
        }
        rodando = true;
        pararAposAtual = false;
        final List<Item> copia = new ArrayList<>(itens);
        tarefa = executor.submit(() -> executarFila(copia));
        return true;
    }

    public void pararAposAtual() {
        if (rodando) {
            pararAposAtual = true;
        }
    }

    public synchronized void pararAgora() {
        if (rodando && tarefa != null) {
            tarefa.cancel(true); // interrompe a thread no próximo passo ou pausa
        }
    }

    public void encerrar() {
        pararAgora();
        executor.shutdownNow();
    }

    private void executarFila(List<Item> itens) {
        int enviados = 0;
        for (Item item : itens) {
            // "Parar agora" chegou entre dois exames: nada ficou pela metade
            if (pararAposAtual || Thread.currentThread().isInterrupted()) {
                finalizar(false, "Fila parada. " + enviados + " exame(s) enviado(s); o cursor está no Pedido.");
                return;
            }
            if (!teclado.isConectado()) {
                finalizar(false, "Sem conexão com o PC. A fila parou antes do próximo exame.");
                return;
            }

            atualizarStatus(item.exame, StatusExame.ENVIANDO);
            try {
                executarPassos(item.passos);
                atualizarStatus(item.exame, item.statusAoTerminar);
                enviados++;
            } catch (InterruptedException e) {
                atualizarStatus(item.exame, StatusExame.INTERROMPIDO);
                finalizar(false, "Fila parada no meio de um exame. Clique em Cancelar no Comdata "
                        + "e deixe o cursor no Pedido antes de continuar.");
                return;
            } catch (Exception e) {
                atualizarStatus(item.exame, StatusExame.INTERROMPIDO);
                finalizar(false, "Erro ao digitar: " + e.getMessage()
                        + " Confira a tela do Comdata antes de continuar.");
                return;
            }
        }
        if (itens.size() == 1 && itens.get(0).statusAoTerminar == StatusExame.FALTA_INCLUIR) {
            finalizar(true, "Exame digitado. Confira no Comdata e aperte Incluir. "
                    + "Depois clique em Cancelar para voltar ao Pedido.");
        } else {
            finalizar(true, "Fila concluída: " + enviados + " exame(s) enviado(s).");
        }
    }

    private void executarPassos(List<PassoTeclado> passos) throws InterruptedException {
        for (PassoTeclado passo : passos) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException();
            }
            switch (passo.tipo) {
                case TEXTO:
                    if (!passo.texto.isEmpty()) {
                        teclado.digitarTexto(passo.texto);
                    }
                    break;
                case TAB:
                    teclado.pressionarTab();
                    break;
                case ENTER:
                    teclado.pressionarEnter();
                    break;
                case PAUSA:
                    if (passo.pausaMs > 0) {
                        Thread.sleep(passo.pausaMs);
                    }
                    break;
            }
        }
    }

    private void atualizarStatus(Hemograma exame, StatusExame status) {
        callbackExecutor.execute(() -> {
            exame.status = status;
            listener.onStatusExame(exame);
        });
    }

    private void finalizar(boolean concluida, String mensagem) {
        rodando = false;
        pararAposAtual = false;
        callbackExecutor.execute(() -> listener.onFilaParada(concluida, mensagem));
    }
}
