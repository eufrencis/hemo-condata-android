package br.com.hemocondata.condata;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import br.com.hemocondata.model.Hemograma;
import br.com.hemocondata.model.StatusExame;

import static org.junit.Assert.*;

public class FilaEnvioCondataTest {

    /** Teclado falso: anota as teclas e pode esperar um pouco em cada uma. */
    static class TecladoFalso implements TecladoHid {
        final List<String> teclas = Collections.synchronizedList(new ArrayList<>());
        volatile boolean conectado = true;
        volatile long atrasoMs = 0;

        @Override public boolean isConectado() { return conectado; }
        @Override public void digitarTexto(String t) throws InterruptedException { esperar(); teclas.add(t); }
        @Override public void pressionarTab() throws InterruptedException { esperar(); teclas.add("TAB"); }
        @Override public void pressionarEnter() throws InterruptedException { esperar(); teclas.add("ENTER"); }

        private void esperar() throws InterruptedException {
            if (atrasoMs > 0) Thread.sleep(atrasoMs);
        }
    }

    /** Guarda o resultado final da fila. */
    static class Resultado implements FilaEnvioCondata.Listener {
        final CountDownLatch fim = new CountDownLatch(1);
        volatile boolean concluida;
        volatile String mensagem;

        @Override public void onStatusExame(Hemograma exame) { }
        @Override public void onFilaParada(boolean c, String m) { concluida = c; mensagem = m; fim.countDown(); }
    }

    private static List<FilaEnvioCondata.Item> itens(Hemograma... exames) {
        List<FilaEnvioCondata.Item> lista = new ArrayList<>();
        for (Hemograma h : exames) {
            lista.add(new FilaEnvioCondata.Item(h,
                    SequenciaCondata.montar(h, "433", TemposCondata.semPausas())));
        }
        return lista;
    }

    private static Hemograma exame(String finalPedido) {
        Hemograma h = SequenciaCondataTest.exame8276();
        h.finalPedido = finalPedido;
        return h;
    }

    @Test
    public void deveEnviarTodosOsExamesEmOrdem() throws Exception {
        TecladoFalso teclado = new TecladoFalso();
        Resultado r = new Resultado();
        FilaEnvioCondata fila = new FilaEnvioCondata(teclado, Runnable::run, r);

        Hemograma a = exame("1111"), b = exame("2222");
        assertTrue(fila.iniciar(itens(a, b)));
        assertTrue(r.fim.await(5, TimeUnit.SECONDS));

        assertTrue(r.concluida);
        assertEquals(StatusExame.ENVIADO, a.status);
        assertEquals(StatusExame.ENVIADO, b.status);
        assertEquals("4331111", teclado.teclas.get(0));
        assertTrue(teclado.teclas.indexOf("4332222") > teclado.teclas.indexOf("4331111"));
        fila.encerrar();
    }

    @Test
    public void pararAposAtualTerminaOExameEmAndamento() throws Exception {
        TecladoFalso teclado = new TecladoFalso();
        teclado.atrasoMs = 5;
        Resultado r = new Resultado();
        FilaEnvioCondata fila = new FilaEnvioCondata(teclado, Runnable::run, r);

        Hemograma a = exame("1111"), b = exame("2222");
        fila.iniciar(itens(a, b));
        Thread.sleep(30);
        fila.pararAposAtual();
        assertTrue(r.fim.await(5, TimeUnit.SECONDS));

        assertFalse(r.concluida);
        assertEquals(StatusExame.ENVIADO, a.status);
        assertNotEquals(StatusExame.ENVIADO, b.status);
        assertFalse(teclado.teclas.contains("4332222"));
        // o último passo enviado foi o ENTER do Cancelar (cursor de volta no Pedido)
        assertEquals("ENTER", teclado.teclas.get(teclado.teclas.size() - 1));
        fila.encerrar();
    }

    @Test
    public void pararAgoraMarcaExameComoInterrompido() throws Exception {
        TecladoFalso teclado = new TecladoFalso();
        teclado.atrasoMs = 20;
        Resultado r = new Resultado();
        FilaEnvioCondata fila = new FilaEnvioCondata(teclado, Runnable::run, r);

        Hemograma a = exame("1111");
        fila.iniciar(itens(a));
        Thread.sleep(100);
        fila.pararAgora();
        assertTrue(r.fim.await(5, TimeUnit.SECONDS));

        assertFalse(r.concluida);
        assertEquals(StatusExame.INTERROMPIDO, a.status);
        assertFalse(fila.isRodando());
        fila.encerrar();
    }

    @Test
    public void envioAvulsoIncluiEPara() throws Exception {
        TecladoFalso teclado = new TecladoFalso();
        Resultado r = new Resultado();
        FilaEnvioCondata fila = new FilaEnvioCondata(teclado, Runnable::run, r);

        Hemograma a = exame("1111");
        fila.iniciar(List.of(new FilaEnvioCondata.Item(a,
                SequenciaCondata.montar(a, "433", TemposCondata.semPausas(), false),
                false)));
        assertTrue(r.fim.await(5, TimeUnit.SECONDS));

        assertTrue(r.concluida);
        assertEquals(StatusExame.ENVIADO, a.status);
        assertEquals("ENTER", teclado.teclas.get(teclado.teclas.size() - 1)); // Incluir
        assertFalse(a.status.aguardandoEnvio()); // a fila não digita de novo
        assertTrue(r.mensagem.startsWith("Exame incluído"));
        fila.encerrar();
    }

    @Test
    public void naoComecaSemConexao() throws Exception {
        TecladoFalso teclado = new TecladoFalso();
        teclado.conectado = false;
        Resultado r = new Resultado();
        FilaEnvioCondata fila = new FilaEnvioCondata(teclado, Runnable::run, r);

        Hemograma a = exame("1111");
        fila.iniciar(itens(a));
        assertTrue(r.fim.await(5, TimeUnit.SECONDS));

        assertFalse(r.concluida);
        assertTrue(teclado.teclas.isEmpty());
        assertEquals(StatusExame.PRONTO, a.status);
        fila.encerrar();
    }
}
