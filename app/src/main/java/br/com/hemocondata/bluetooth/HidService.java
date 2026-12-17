package br.com.hemocondata.bluetooth;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

import java.util.ArrayList;
import java.util.List;

import br.com.hemocondata.MainActivity;
import br.com.hemocondata.R;
import br.com.hemocondata.condata.FilaEnvioCondata;
import br.com.hemocondata.model.Hemograma;

/**
 * Serviço em primeiro plano que mantém o teclado Bluetooth e a fila de envio vivos
 * com a tela apagada, com o tablet girado ou com o app em segundo plano.
 * Mostra uma notificação fixa com o estado da conexão e o botão Desconectar.
 *
 * A tela (MainActivity) se conecta a ele por bind e recebe os avisos pelo {@link Ouvinte}.
 */
public class HidService extends Service
        implements BluetoothKeyboardManager.Listener, FilaEnvioCondata.Listener {

    public static final String ACAO_INICIAR = "br.com.hemocondata.action.INICIAR";
    public static final String ACAO_DESCONECTAR = "br.com.hemocondata.action.DESCONECTAR";

    private static final String CANAL_NOTIFICACAO = "conexao_pc";
    private static final int ID_NOTIFICACAO = 1;
    private static final long LIMITE_WAKE_LOCK_MS = 2 * 60 * 60 * 1000L; // segurança: 2 horas

    /** Avisos para a tela. Sempre chamados na thread principal. */
    public interface Ouvinte {
        void onStatusBluetooth(boolean conectado, String mensagem);

        void onStatusExame(Hemograma exame);

        void onFilaParada(boolean concluida, String mensagem);
    }

    public class LocalBinder extends Binder {
        public HidService getServico() {
            return HidService.this;
        }
    }

    private final IBinder binder = new LocalBinder();
    private final List<Ouvinte> ouvintes = new ArrayList<>();

    private BluetoothKeyboardManager teclado;
    private FilaEnvioCondata fila;
    private PowerManager.WakeLock wakeLock;

    private boolean emPrimeiroPlano = false;
    private boolean conectado = false;
    private String ultimaMensagem = "Bluetooth: inicializando...";

    @Override
    public void onCreate() {
        super.onCreate();
        criarCanalNotificacao();

        teclado = new BluetoothKeyboardManager(this, this);
        Handler main = new Handler(Looper.getMainLooper());
        fila = new FilaEnvioCondata(teclado, main::post, this);

        // Mantém o processador ligado durante a fila, mesmo com a tela apagada
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HemoComdata:fila");
        wakeLock.setReferenceCounted(false);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACAO_DESCONECTAR.equals(intent.getAction())) {
            desconectar();
            return START_NOT_STICKY;
        }
        if (!entrarEmPrimeiroPlano()) {
            stopSelf();
            return START_NOT_STICKY;
        }
        teclado.inicializar();
        // Se o sistema matar o serviço, ele é recriado e reconecta ao último PC
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        fila.encerrar();
        teclado.liberar();
        liberarWakeLock();
        super.onDestroy();
    }

    // ------------------------------------------------------------------
    // API usada pela tela
    // ------------------------------------------------------------------

    public void adicionarOuvinte(Ouvinte ouvinte) {
        if (!ouvintes.contains(ouvinte)) {
            ouvintes.add(ouvinte);
        }
        ouvinte.onStatusBluetooth(conectado, ultimaMensagem);
    }

    public void removerOuvinte(Ouvinte ouvinte) {
        ouvintes.remove(ouvinte);
    }

    public boolean isConectado() {
        return teclado.isConectado();
    }

    public boolean isEmPrimeiroPlano() {
        return emPrimeiroPlano;
    }

    public List<BluetoothDevice> listarPcsPareados() {
        return teclado.listarDispositivosPareados();
    }

    public void conectar(BluetoothDevice pc) {
        teclado.conectar(pc);
    }

    /** Desconecta do PC, para a fila e encerra o serviço (some a notificação). */
    public void desconectar() {
        fila.pararAgora();
        teclado.desconectar();
        liberarWakeLock();
        if (emPrimeiroPlano) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
            emPrimeiroPlano = false;
        }
        stopSelf();
    }

    public boolean isFilaRodando() {
        return fila.isRodando();
    }

    public boolean iniciarFila(List<FilaEnvioCondata.Item> itens) {
        boolean iniciou = fila.iniciar(itens);
        if (iniciou) {
            wakeLock.acquire(LIMITE_WAKE_LOCK_MS);
        }
        return iniciou;
    }

    public void pararFilaAposAtual() {
        fila.pararAposAtual();
    }

    public void pararFilaAgora() {
        fila.pararAgora();
    }

    // ------------------------------------------------------------------
    // Avisos do teclado e da fila (thread principal)
    // ------------------------------------------------------------------

    @Override
    public void onStatusChanged(boolean conectado, String mensagem) {
        this.conectado = conectado;
        this.ultimaMensagem = mensagem;
        for (Ouvinte o : new ArrayList<>(ouvintes)) {
            o.onStatusBluetooth(conectado, mensagem);
        }
        atualizarNotificacao();
    }

    @Override
    public void onStatusExame(Hemograma exame) {
        for (Ouvinte o : new ArrayList<>(ouvintes)) {
            o.onStatusExame(exame);
        }
    }

    @Override
    public void onFilaParada(boolean concluida, String mensagem) {
        liberarWakeLock();
        for (Ouvinte o : new ArrayList<>(ouvintes)) {
            o.onFilaParada(concluida, mensagem);
        }
    }

    // ------------------------------------------------------------------
    // Primeiro plano e notificação
    // ------------------------------------------------------------------

    private boolean entrarEmPrimeiroPlano() {
        if (emPrimeiroPlano) return true;
        try {
            int tipo = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                    ? ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                    : 0;
            ServiceCompat.startForeground(this, ID_NOTIFICACAO, criarNotificacao(), tipo);
            emPrimeiroPlano = true;
            return true;
        } catch (Exception e) {
            // Ex: permissão de Bluetooth ainda não concedida no Android 14
            onStatusChanged(false, "Não foi possível manter a conexão ativa: " + e.getMessage());
            return false;
        }
    }

    private void criarCanalNotificacao() {
        NotificationChannel canal = new NotificationChannel(
                CANAL_NOTIFICACAO, "Conexão com o PC", NotificationManager.IMPORTANCE_LOW);
        canal.setDescription("Mantém o tablet conectado ao PC como teclado Bluetooth.");
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.createNotificationChannel(canal);
        }
    }

    private Notification criarNotificacao() {
        Intent abrirApp = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent piAbrir = PendingIntent.getActivity(this, 0, abrirApp,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        Intent desconectar = new Intent(this, HidService.class).setAction(ACAO_DESCONECTAR);
        PendingIntent piDesconectar = PendingIntent.getService(this, 1, desconectar,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        return new NotificationCompat.Builder(this, CANAL_NOTIFICACAO)
                .setSmallIcon(R.drawable.ic_stat_hemocondata)
                .setContentTitle("HemoComdata")
                .setContentText(ultimaMensagem)
                .setContentIntent(piAbrir)
                .addAction(0, "Desconectar", piDesconectar)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    private void atualizarNotificacao() {
        if (!emPrimeiroPlano) return;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.notify(ID_NOTIFICACAO, criarNotificacao());
        }
    }

    private void liberarWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
    }
}
