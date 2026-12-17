package br.com.hemocondata;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import br.com.hemocondata.bluetooth.HidService;
import br.com.hemocondata.condata.FilaEnvioCondata;
import br.com.hemocondata.condata.SequenciaCondata;
import br.com.hemocondata.condata.TemposCondata;
import br.com.hemocondata.model.Hemograma;
import br.com.hemocondata.model.RepositorioExames;
import br.com.hemocondata.model.StatusExame;
import br.com.hemocondata.parser.SysmexParser;

public class MainActivity extends AppCompatActivity implements HidService.Ouvinte {

    private static final String ESTADO_FOTO_URI = "foto_uri";
    private static final String ESTADO_SELECIONADO = "exame_selecionado";

    // Limites dos tempos ajustáveis na tela (ms)
    private static final long TEMPO_MINIMO_MS = 500;
    private static final long TEMPO_MAXIMO_MS = 15000;
    private static final long TEMPO_CAMPOS_MINIMO_MS = 50;
    private static final long TEMPO_CAMPOS_MAXIMO_MS = 3000;

    // Views
    private TextView txtStatusBluetooth, txtAlertaLamina, txtAvisoAjuste, txtSomaDiferencial;
    private TextView txtTituloFila, txtFilaVazia, txtStatusFila;
    private LinearLayout containerFila;
    private Button btnConectarBluetooth, btnPararAposAtual, btnLimparFila;
    // Durante a digitação estes dois viram "Cancelar digitação"
    private MaterialButton btnIniciarFila, btnDigitarCondata;
    private ColorStateList corOriginalIniciar, corOriginalDigitar, corTextoOriginalDigitar;
    private static final ColorStateList COR_CANCELAR = ColorStateList.valueOf(Color.parseColor("#B71C1C"));

    private EditText edtPrefixoPedido, edtFinalPedido;
    private EditText edtTempoPedido, edtTempoExame, edtTempoCampos, edtTempoIncluir;
    private EditText edtLeucocitos, edtBastonetes, edtSegmentados, edtLinfocitos,
            edtMonocitos, edtEosinofilos, edtBasofilos;
    private EditText edtHemacias, edtHemoglobina, edtHematocrito, edtRdw, edtPlaquetas;

    // Estado
    private final RepositorioExames repositorio = RepositorioExames.get();
    private PreferenciasApp preferencias;
    private TextRecognizer textRecognizer;
    private Uri fotoAtualUri;
    private Hemograma exameSelecionado = null;
    private boolean preenchendoFormulario = false; // evita salvar no exame enquanto o app preenche
    private boolean conectadoAoPc = false;
    private boolean pediuPararAposAtual = false;

    // Serviço Bluetooth
    private HidService servico;
    private boolean vinculado = false;

    private final ServiceConnection conexaoServico = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            servico = ((HidService.LocalBinder) binder).getServico();
            servico.adicionarOuvinte(MainActivity.this);
            atualizarListaFila(); // a fila pode ter andado com o app em segundo plano
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            servico = null;
            atualizarControlesFila();
        }
    };

    private final ActivityResultLauncher<String[]> permissaoLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                iniciarServicoBluetooth();
                pedirSemRestricaoDeBateria();
            });

    private final ActivityResultLauncher<Uri> cameraLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), sucesso -> {
                if (sucesso && fotoAtualUri != null) {
                    processarImagens(Collections.singletonList(fotoAtualUri));
                }
            });

    // Galeria: permite escolher várias fotos de uma vez
    private final ActivityResultLauncher<String> galeriaLauncher =
            registerForActivityResult(new ActivityResultContracts.GetMultipleContents(), uris -> {
                if (uris != null && !uris.isEmpty()) {
                    processarImagens(uris);
                }
            });

    // ------------------------------------------------------------------
    // Ciclo de vida
    // ------------------------------------------------------------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Com o app aberto a tela não apaga sozinha
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        preferencias = new PreferenciasApp(this);
        textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

        inicializarViews();
        carregarPreferencias();
        configurarBotoes();
        configurarObservadoresFormulario();

        if (savedInstanceState != null) {
            String uri = savedInstanceState.getString(ESTADO_FOTO_URI);
            fotoAtualUri = (uri != null) ? Uri.parse(uri) : null;
            Hemograma h = repositorio.buscar(savedInstanceState.getString(ESTADO_SELECIONADO));
            if (h != null) {
                exameSelecionado = h;
                preencherFormulario(h);
            }
        }

        solicitarPermissoes();
        atualizarSomaDiferencial();
        atualizarListaFila();
    }

    @Override
    protected void onStart() {
        super.onStart();
        vinculado = bindService(new Intent(this, HidService.class), conexaoServico, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (servico != null) {
            servico.removerOuvinte(this);
        }
        if (vinculado) {
            unbindService(conexaoServico);
            vinculado = false;
        }
        servico = null;
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (fotoAtualUri != null) {
            outState.putString(ESTADO_FOTO_URI, fotoAtualUri.toString());
        }
        if (exameSelecionado != null) {
            outState.putString(ESTADO_SELECIONADO, exameSelecionado.id);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // O serviço Bluetooth continua rodando; ele só para em "Desconectar"
        if (textRecognizer != null) {
            textRecognizer.close();
        }
    }

    // ------------------------------------------------------------------
    // Montagem da tela
    // ------------------------------------------------------------------

    private void inicializarViews() {
        txtStatusBluetooth = findViewById(R.id.txtStatusBluetooth);
        txtAlertaLamina = findViewById(R.id.txtAlertaLamina);
        txtAvisoAjuste = findViewById(R.id.txtAvisoAjuste);
        txtSomaDiferencial = findViewById(R.id.txtSomaDiferencial);

        txtTituloFila = findViewById(R.id.txtTituloFila);
        txtFilaVazia = findViewById(R.id.txtFilaVazia);
        txtStatusFila = findViewById(R.id.txtStatusFila);
        containerFila = findViewById(R.id.containerFila);

        btnConectarBluetooth = findViewById(R.id.btnConectarBluetooth);
        btnIniciarFila = findViewById(R.id.btnIniciarFila);
        btnPararAposAtual = findViewById(R.id.btnPararAposAtual);
        btnLimparFila = findViewById(R.id.btnLimparFila);
        btnDigitarCondata = findViewById(R.id.btnDigitarCondata);
        corOriginalIniciar = btnIniciarFila.getBackgroundTintList();
        corOriginalDigitar = btnDigitarCondata.getBackgroundTintList();
        corTextoOriginalDigitar = btnDigitarCondata.getTextColors();

        edtPrefixoPedido = findViewById(R.id.edtPrefixoPedido);
        edtFinalPedido = findViewById(R.id.edtFinalPedido);
        edtTempoPedido = findViewById(R.id.edtTempoPedido);
        edtTempoExame = findViewById(R.id.edtTempoExame);
        edtTempoCampos = findViewById(R.id.edtTempoCampos);
        edtTempoIncluir = findViewById(R.id.edtTempoIncluir);

        edtLeucocitos = findViewById(R.id.edtLeucocitos);
        edtBastonetes = findViewById(R.id.edtBastonetes);
        edtSegmentados = findViewById(R.id.edtSegmentados);
        edtLinfocitos = findViewById(R.id.edtLinfocitos);
        edtMonocitos = findViewById(R.id.edtMonocitos);
        edtEosinofilos = findViewById(R.id.edtEosinofilos);
        edtBasofilos = findViewById(R.id.edtBasofilos);

        edtHemacias = findViewById(R.id.edtHemacias);
        edtHemoglobina = findViewById(R.id.edtHemoglobina);
        edtHematocrito = findViewById(R.id.edtHematocrito);
        edtRdw = findViewById(R.id.edtRdw);
        edtPlaquetas = findViewById(R.id.edtPlaquetas);
    }

    private void carregarPreferencias() {
        edtPrefixoPedido.setText(preferencias.getPrefixo());
        edtTempoPedido.setText(formatarSegundos(preferencias.getTempoMs(PreferenciasApp.TEMPO_APOS_PEDIDO)));
        edtTempoExame.setText(formatarSegundos(preferencias.getTempoMs(PreferenciasApp.TEMPO_APOS_EXAME)));
        edtTempoCampos.setText(formatarSegundos(preferencias.getTempoMs(PreferenciasApp.TEMPO_ENTRE_CAMPOS)));
        edtTempoIncluir.setText(formatarSegundos(preferencias.getTempoMs(PreferenciasApp.TEMPO_APOS_INCLUIR)));
    }

    private void configurarBotoes() {
        findViewById(R.id.btnTornarVisivel).setOnClickListener(v -> tornarVisivelParaPareamento());
        btnConectarBluetooth.setOnClickListener(v -> alternarConexao());
        findViewById(R.id.btnCamera).setOnClickListener(v -> abrirCamera());
        findViewById(R.id.btnGaleria).setOnClickListener(v -> galeriaLauncher.launch("image/*"));

        findViewById(R.id.btnLimparCampos).setOnClickListener(v -> {
            limparFormulario();
            Toast.makeText(this, "Campos limpos.", Toast.LENGTH_SHORT).show();
        });

        btnLimparFila.setOnClickListener(v -> confirmarLimparFila());
        btnIniciarFila.setOnClickListener(v -> {
            if (digitando()) cancelarDigitacao(); else iniciarFila();
        });
        btnPararAposAtual.setOnClickListener(v -> {
            if (servico != null) {
                servico.pararFilaAposAtual();
                pediuPararAposAtual = true;
                txtStatusFila.setText("A fila vai parar depois do exame atual.");
                atualizarControlesFila();
            }
        });
        btnDigitarCondata.setOnClickListener(v -> {
            if (digitando()) cancelarDigitacao(); else enviarSoEsteExame();
        });
    }

    private boolean digitando() {
        return servico != null && servico.isFilaRodando();
    }

    /** Para a digitação na hora (fila ou exame avulso). */
    private void cancelarDigitacao() {
        if (servico != null) {
            servico.pararFilaAgora();
            txtStatusFila.setText("Cancelando a digitação...");
        }
    }

    /**
     * Tudo o que é digitado no formulário vai direto para o exame selecionado,
     * sem precisar de botão "salvar".
     */
    private void configurarObservadoresFormulario() {
        TextWatcher salvarNoExame = new TextWatcherSimples(() -> {
            atualizarSomaDiferencial();
            if (!preenchendoFormulario && exameSelecionado != null) {
                lerFormularioPara(exameSelecionado);
                atualizarListaFila();
            }
        });
        EditText[] campos = {edtFinalPedido, edtLeucocitos, edtBastonetes, edtSegmentados, edtLinfocitos,
                edtMonocitos, edtEosinofilos, edtBasofilos, edtHemacias, edtHemoglobina,
                edtHematocrito, edtRdw, edtPlaquetas};
        for (EditText campo : campos) {
            campo.addTextChangedListener(salvarNoExame);
        }

        // O prefixo vale para todos os exames e fica salvo no aparelho
        edtPrefixoPedido.addTextChangedListener(new TextWatcherSimples(() -> {
            preferencias.setPrefixo(edtPrefixoPedido.getText().toString().trim());
            atualizarListaFila();
        }));

        salvarTempoAoDigitar(edtTempoPedido, PreferenciasApp.TEMPO_APOS_PEDIDO, TEMPO_MINIMO_MS, TEMPO_MAXIMO_MS);
        salvarTempoAoDigitar(edtTempoExame, PreferenciasApp.TEMPO_APOS_EXAME, TEMPO_MINIMO_MS, TEMPO_MAXIMO_MS);
        salvarTempoAoDigitar(edtTempoCampos, PreferenciasApp.TEMPO_ENTRE_CAMPOS,
                TEMPO_CAMPOS_MINIMO_MS, TEMPO_CAMPOS_MAXIMO_MS);
        salvarTempoAoDigitar(edtTempoIncluir, PreferenciasApp.TEMPO_APOS_INCLUIR, TEMPO_MINIMO_MS, TEMPO_MAXIMO_MS);
    }

    /** Salva o tempo no aparelho a cada alteração; valores fora dos limites são ajustados. */
    private void salvarTempoAoDigitar(EditText campo, String chave, long minMs, long maxMs) {
        campo.addTextChangedListener(new TextWatcherSimples(() -> {
            Long ms = lerSegundosEmMs(campo.getText().toString(), minMs, maxMs);
            if (ms != null) {
                preferencias.setTempoMs(chave, ms);
            }
        }));
    }

    // ------------------------------------------------------------------
    // Permissões, serviço e bateria
    // ------------------------------------------------------------------

    private void solicitarPermissoes() {
        List<String> faltantes = new ArrayList<>();
        adicionarSeFaltar(faltantes, Manifest.permission.CAMERA);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            adicionarSeFaltar(faltantes, Manifest.permission.BLUETOOTH_CONNECT);
            adicionarSeFaltar(faltantes, Manifest.permission.BLUETOOTH_SCAN);
            adicionarSeFaltar(faltantes, Manifest.permission.BLUETOOTH_ADVERTISE);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            adicionarSeFaltar(faltantes, Manifest.permission.POST_NOTIFICATIONS);
        }
        if (faltantes.isEmpty()) {
            iniciarServicoBluetooth();
            pedirSemRestricaoDeBateria();
        } else {
            permissaoLauncher.launch(faltantes.toArray(new String[0]));
        }
    }

    private void adicionarSeFaltar(List<String> lista, String permissao) {
        if (ContextCompat.checkSelfPermission(this, permissao) != PackageManager.PERMISSION_GRANTED) {
            lista.add(permissao);
        }
    }

    /** Liga o serviço em primeiro plano, que registra o teclado e reconecta ao último PC. */
    private void iniciarServicoBluetooth() {
        Intent intent = new Intent(this, HidService.class).setAction(HidService.ACAO_INICIAR);
        try {
            ContextCompat.startForegroundService(this, intent);
        } catch (Exception e) {
            txtStatusBluetooth.setText("Não foi possível iniciar o Bluetooth: " + e.getMessage());
        }
    }

    /**
     * Pede uma vez para o Android não restringir o app na bateria.
     * Sem isso, alguns tablets Samsung derrubam a conexão com a tela apagada.
     */
    private void pedirSemRestricaoDeBateria() {
        if (preferencias.jaPediuBateria()) return;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm == null || pm.isIgnoringBatteryOptimizations(getPackageName())) return;

        preferencias.marcarPediuBateria();
        new AlertDialog.Builder(this)
                .setTitle("Manter conexão com a tela apagada")
                .setMessage("Para o tablet não desconectar do PC quando a tela apagar, "
                        + "permita que o HemoComdata rode sem restrições de bateria.")
                .setPositiveButton("Permitir", (d, w) -> abrirConfiguracaoBateria())
                .setNegativeButton("Agora não", null)
                .show();
    }

    @SuppressLint("BatteryLife")
    private void abrirConfiguracaoBateria() {
        try {
            Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Exception ignored) {
                Toast.makeText(this, "Abra Configurações > Bateria e deixe o HemoComdata sem restrições.",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    // ------------------------------------------------------------------
    // Bluetooth
    // ------------------------------------------------------------------

    @SuppressLint("MissingPermission")
    private void tornarVisivelParaPareamento() {
        Intent intent = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
        intent.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300);
        try {
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "Não foi possível deixar o tablet visível: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void alternarConexao() {
        if (servico == null) {
            Toast.makeText(this, "Aguarde, preparando o Bluetooth...", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!conectadoAoPc) {
            abrirSeletorDispositivoBluetooth();
            return;
        }
        if (servico.isFilaRodando()) {
            new AlertDialog.Builder(this)
                    .setTitle("Desconectar do PC")
                    .setMessage("A fila está sendo enviada. Desconectar agora para a fila no meio do exame atual.")
                    .setPositiveButton("Desconectar", (d, w) -> servico.desconectar())
                    .setNegativeButton("Cancelar", null)
                    .show();
        } else {
            servico.desconectar();
        }
    }

    @SuppressLint("MissingPermission")
    private void abrirSeletorDispositivoBluetooth() {
        if (!servico.isEmPrimeiroPlano()) {
            iniciarServicoBluetooth();
        }
        List<BluetoothDevice> pareados = servico.listarPcsPareados();
        if (pareados.isEmpty()) {
            Toast.makeText(this, "Nenhum PC pareado. Pareie o PC nas configurações de Bluetooth primeiro.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        String[] nomes = new String[pareados.size()];
        for (int i = 0; i < pareados.size(); i++) {
            BluetoothDevice d = pareados.get(i);
            nomes[i] = (d.getName() != null ? d.getName() : "Sem nome") + " (" + d.getAddress() + ")";
        }

        new AlertDialog.Builder(this)
                .setTitle("Selecione o PC")
                .setItems(nomes, (dialog, which) -> {
                    if (servico != null) {
                        servico.conectar(pareados.get(which));
                    }
                })
                .show();
    }

    // Avisos do serviço (thread principal)

    @Override
    public void onStatusBluetooth(boolean conectado, String mensagem) {
        conectadoAoPc = conectado;
        txtStatusBluetooth.setText(mensagem);
        txtStatusBluetooth.setTextColor(conectado ? Color.parseColor("#1B5E20") : Color.parseColor("#333333"));
        btnConectarBluetooth.setText(conectado ? "Desconectar" : "Conectar PC");
    }

    @Override
    public void onStatusExame(Hemograma exame) {
        atualizarListaFila();
    }

    @Override
    public void onFilaParada(boolean concluida, String mensagem) {
        pediuPararAposAtual = false;
        txtStatusFila.setText(mensagem);
        atualizarListaFila();
        if (concluida) {
            Toast.makeText(this, mensagem, Toast.LENGTH_LONG).show();
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("Fila parada")
                    .setMessage(mensagem)
                    .setPositiveButton("OK", null)
                    .show();
        }
    }

    // ------------------------------------------------------------------
    // Fila de envio
    // ------------------------------------------------------------------

    private void iniciarFila() {
        if (!podeEnviar()) return;

        String prefixo = getPrefixo();
        List<Hemograma> prontos = new ArrayList<>();
        StringBuilder problemas = new StringBuilder();
        int semPedido = 0;

        for (Hemograma h : repositorio.getExames()) {
            if (h.status == StatusExame.PEDIDO_A_DIGITAR) {
                semPedido++;
            } else if (h.status.aguardandoEnvio()) {
                List<String> erros = SequenciaCondata.validar(h, prefixo);
                if (erros.isEmpty()) {
                    prontos.add(h);
                } else {
                    problemas.append(h.getTituloExibicao(prefixo)).append(": ")
                            .append(String.join(" ", erros)).append("\n\n");
                }
            }
        }

        if (problemas.length() > 0) {
            new AlertDialog.Builder(this)
                    .setTitle("Corrija antes de iniciar")
                    .setMessage(problemas.toString().trim())
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        if (prontos.isEmpty()) {
            Toast.makeText(this, semPedido > 0
                            ? "Digite o final do pedido dos exames da fila."
                            : "Nenhum exame pronto para enviar.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        confirmarEEnviar(prontos, semPedido, true);
    }

    /**
     * Digita só o exame do formulário, aperta Incluir e para
     * (não volta ao Pedido).
     */
    private void enviarSoEsteExame() {
        if (!podeEnviar()) return;

        Hemograma h = exameSelecionado;
        if (h == null) {
            // Digitado à mão, sem foto: entra na fila agora
            h = new Hemograma();
            lerFormularioPara(h);
            repositorio.adicionar(h);
            exameSelecionado = h;
            atualizarListaFila();
        }

        List<String> erros = SequenciaCondata.validar(h, getPrefixo());
        if (!erros.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Corrija antes de enviar")
                    .setMessage(String.join("\n", erros))
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        confirmarEEnviar(Collections.singletonList(h), 0, false);
    }

    private boolean podeEnviar() {
        if (servico == null || !servico.isConectado()) {
            Toast.makeText(this, "Conecte ao PC primeiro.", Toast.LENGTH_LONG).show();
            return false;
        }
        if (servico.isFilaRodando()) {
            Toast.makeText(this, "A fila já está sendo enviada.", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private void confirmarEEnviar(List<Hemograma> exames, int semPedido, boolean incluir) {
        StringBuilder msg = new StringBuilder();
        msg.append("Clique no campo Pedido do Comdata e não mexa no PC até terminar.\n\n");
        if (incluir) {
            msg.append(exames.size() == 1 ? "1 exame será enviado." : exames.size() + " exames serão enviados.");
        } else {
            msg.append("O app vai digitar e incluir este exame, e parar depois do Incluir.");
        }

        boolean temInterrompido = false;
        boolean temEnviado = false;
        for (Hemograma h : exames) {
            if (h.status == StatusExame.INTERROMPIDO) temInterrompido = true;
            if (h.status == StatusExame.ENVIADO) temEnviado = true;
        }
        if (temInterrompido) {
            msg.append("\n\nHá exame interrompido: confirme que ele foi cancelado no Comdata.");
        }
        if (temEnviado) {
            msg.append("\n\nEste exame já foi enviado antes e será digitado de novo.");
        }
        if (semPedido > 0) {
            msg.append("\n\n").append(semPedido).append(" exame(s) sem pedido ficam para depois.");
        }

        new AlertDialog.Builder(this)
                .setTitle("Enviar ao Comdata")
                .setMessage(msg.toString())
                .setPositiveButton("Enviar", (d, w) -> executarEnvio(exames, incluir))
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /**
     * @param incluir true = fila (inclui e volta ao Pedido); false = avulso (inclui e para)
     */
    private void executarEnvio(List<Hemograma> exames, boolean incluir) {
        if (servico == null) return;

        // Os passos são montados agora; mudanças feitas durante o envio não entram
        String prefixo = getPrefixo();
        TemposCondata tempos = preferencias.getTempos();
        List<FilaEnvioCondata.Item> itens = new ArrayList<>();
        try {
            for (Hemograma h : exames) {
                itens.add(new FilaEnvioCondata.Item(h,
                        SequenciaCondata.montar(h, prefixo, tempos, incluir), incluir));
            }
        } catch (IllegalArgumentException e) {
            new AlertDialog.Builder(this)
                    .setTitle("Valor inválido")
                    .setMessage(e.getMessage())
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }

        if (servico.iniciarFila(itens)) {
            pediuPararAposAtual = false;
            txtStatusFila.setText("Enviando ao Comdata...");
            atualizarControlesFila();
        }
    }

    private void confirmarLimparFila() {
        if (repositorio.getExames().isEmpty()) {
            Toast.makeText(this, "A fila já está vazia.", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Limpar fila de exames")
                .setMessage("Deseja excluir todos os " + repositorio.getExames().size() + " exames da fila?")
                .setPositiveButton("Excluir tudo", (dialog, which) -> {
                    repositorio.limpar();
                    limparFormulario();
                    Toast.makeText(this, "Fila limpa.", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void atualizarControlesFila() {
        boolean rodando = servico != null && servico.isFilaRodando();

        int prontos = 0;
        for (Hemograma h : repositorio.getExames()) {
            if (h.status.aguardandoEnvio()) prontos++;
        }
        if (rodando) {
            // Os dois botões principais viram "Cancelar digitação" em vermelho
            btnIniciarFila.setText("Cancelar digitação");
            btnIniciarFila.setBackgroundTintList(COR_CANCELAR);
            btnDigitarCondata.setText("Cancelar digitação");
            btnDigitarCondata.setBackgroundTintList(COR_CANCELAR);
            btnDigitarCondata.setTextColor(Color.WHITE);
        } else {
            btnIniciarFila.setText(prontos > 0
                    ? "Iniciar fila (" + prontos + (prontos == 1 ? " pronto)" : " prontos)")
                    : "Iniciar fila");
            btnIniciarFila.setBackgroundTintList(corOriginalIniciar);
            btnDigitarCondata.setText("Enviar só este exame");
            btnDigitarCondata.setBackgroundTintList(corOriginalDigitar);
            btnDigitarCondata.setTextColor(corTextoOriginalDigitar);
        }

        btnLimparFila.setEnabled(!rodando);
        btnPararAposAtual.setEnabled(rodando && !pediuPararAposAtual);
    }

    private void atualizarListaFila() {
        List<Hemograma> exames = repositorio.getExames();
        boolean rodando = servico != null && servico.isFilaRodando();

        txtTituloFila.setText("Fila de exames (" + exames.size() + ")");
        txtFilaVazia.setVisibility(exames.isEmpty() ? View.VISIBLE : View.GONE);
        containerFila.removeAllViews();

        String prefixo = getPrefixo();
        LayoutInflater inflater = LayoutInflater.from(this);

        for (Hemograma item : exames) {
            View row = inflater.inflate(R.layout.item_exame_fila, containerFila, false);
            MaterialCardView card = row.findViewById(R.id.cardItemFila);
            TextView txtTitulo = row.findViewById(R.id.txtTituloItem);
            TextView txtResumo = row.findViewById(R.id.txtResumoItem);
            TextView txtStatus = row.findViewById(R.id.txtStatusItem);
            Button btnExcluir = row.findViewById(R.id.btnExcluirItem);

            txtTitulo.setText(item.getTituloExibicao(prefixo));
            txtResumo.setText("Leuco: " + item.leucocitosAbs + " | HGB: " + item.hemoglobina
                    + " | PLT: " + item.plaquetas);
            txtStatus.setText(item.status.getRotulo());
            txtStatus.setTextColor(corDoStatus(item.status));

            boolean selecionado = (exameSelecionado != null && exameSelecionado.id.equals(item.id));
            card.setStrokeColor(selecionado ? Color.parseColor("#1565C0") : Color.parseColor("#D0D7DE"));
            card.setStrokeWidth(selecionado ? 4 : 2);

            card.setOnClickListener(v -> {
                exameSelecionado = item;
                preencherFormulario(item);
                atualizarListaFila();
            });

            btnExcluir.setEnabled(!rodando);
            btnExcluir.setOnClickListener(v -> {
                repositorio.remover(item);
                if (exameSelecionado != null && exameSelecionado.id.equals(item.id)) {
                    limparFormulario();
                } else {
                    atualizarListaFila();
                }
            });

            containerFila.addView(row);
        }
        atualizarControlesFila();
    }

    private int corDoStatus(StatusExame status) {
        switch (status) {
            case PRONTO:       return Color.parseColor("#1565C0");
            case ENVIANDO:     return Color.parseColor("#6A1B9A");
            case ENVIADO:      return Color.parseColor("#1B5E20");
            case INTERROMPIDO: return Color.parseColor("#B71C1C");
            default:           return Color.parseColor("#E65100"); // pedido a digitar
        }
    }

    // ------------------------------------------------------------------
    // Câmera e OCR
    // ------------------------------------------------------------------

    private void abrirCamera() {
        try {
            File fotoFile = File.createTempFile("laudo_xn550_", ".jpg", getCacheDir());
            fotoAtualUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", fotoFile);
            cameraLauncher.launch(fotoAtualUri);
        } catch (IOException e) {
            Toast.makeText(this, "Erro ao preparar câmera: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Lê as fotos uma de cada vez, na ordem escolhida, para a fila seguir essa ordem.
     * No fim mostra um resumo; se só uma foto falhar, mostra também o texto lido.
     */
    private void processarImagens(List<Uri> uris) {
        Toast.makeText(this, uris.size() == 1 ? "Lendo o laudo..." : "Lendo " + uris.size() + " laudos...",
                Toast.LENGTH_SHORT).show();
        processarProximaImagem(new ArrayList<>(uris), 0, new ArrayList<>(), new ArrayList<>(), null);
    }

    private void processarProximaImagem(List<Uri> uris, int indice, List<Hemograma> lidos,
                                        List<String> falhas, String textoUltimaFalha) {
        if (indice >= uris.size()) {
            finalizarLeitura(uris.size(), lidos, falhas, textoUltimaFalha);
            return;
        }
        int numeroFoto = indice + 1;
        InputImage image;
        try {
            image = InputImage.fromFilePath(this, uris.get(indice));
        } catch (IOException e) {
            falhas.add("Foto " + numeroFoto + ": não foi possível abrir a imagem.");
            processarProximaImagem(uris, indice + 1, lidos, falhas, textoUltimaFalha);
            return;
        }

        textRecognizer.process(image)
                .addOnSuccessListener(visionText -> {
                    String textoOrdenado = reconstruirLinhasHorizontais(visionText);
                    String textoFalha = textoUltimaFalha;
                    try {
                        Hemograma h = SysmexParser.parse(textoOrdenado);
                        repositorio.adicionar(h); // entra no fim: a fila segue a ordem das fotos
                        lidos.add(h);
                    } catch (Exception ex) {
                        falhas.add("Foto " + numeroFoto + ": " + ex.getMessage());
                        textoFalha = textoOrdenado;
                    }
                    processarProximaImagem(uris, indice + 1, lidos, falhas, textoFalha);
                })
                .addOnFailureListener(e -> {
                    falhas.add("Foto " + numeroFoto + ": erro no OCR (" + e.getMessage() + ").");
                    processarProximaImagem(uris, indice + 1, lidos, falhas, textoUltimaFalha);
                });
    }

    private void finalizarLeitura(int total, List<Hemograma> lidos, List<String> falhas, String textoFalha) {
        if (!lidos.isEmpty()) {
            // Seleciona o primeiro laudo novo para digitar o final do pedido
            exameSelecionado = lidos.get(0);
            preencherFormulario(exameSelecionado);
            atualizarListaFila();
            edtFinalPedido.requestFocus();
        }

        if (falhas.isEmpty()) {
            Toast.makeText(this, lidos.size() == 1
                            ? "Laudo adicionado. Digite o final do pedido e confira os valores."
                            : lidos.size() + " laudos adicionados. Digite o final do pedido de cada um.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        StringBuilder msg = new StringBuilder();
        if (total > 1) {
            msg.append(lidos.size()).append(" de ").append(total).append(" laudos foram adicionados.\n\n");
        }
        msg.append(String.join("\n", falhas));
        if (falhas.size() == 1 && textoFalha != null) {
            msg.append("\n\nTexto lido:\n").append(textoFalha);
        }
        new AlertDialog.Builder(this)
                .setTitle(total == 1 ? "Falha na leitura do laudo" : "Alguns laudos não foram lidos")
                .setMessage(msg.toString())
                .setPositiveButton("OK", null)
                .show();
    }

    /** Junta os pedaços de texto do OCR que estão na mesma altura da folha. */
    private String reconstruirLinhasHorizontais(Text visionText) {
        List<Text.Line> todasLinhas = new ArrayList<>();
        for (Text.TextBlock block : visionText.getTextBlocks()) {
            todasLinhas.addAll(block.getLines());
        }
        todasLinhas.sort(Comparator.comparingInt(line -> {
            Rect box = line.getBoundingBox();
            return box != null ? box.centerY() : 0;
        }));

        List<List<Text.Line>> linhasAgrupadas = new ArrayList<>();
        int toleranciaY = 28;

        for (Text.Line line : todasLinhas) {
            Rect box = line.getBoundingBox();
            if (box == null) continue;
            int y = box.centerY();

            boolean agrupado = false;
            for (List<Text.Line> grupo : linhasAgrupadas) {
                Rect ref = grupo.get(0).getBoundingBox();
                if (ref != null && Math.abs(ref.centerY() - y) <= toleranciaY) {
                    grupo.add(line);
                    agrupado = true;
                    break;
                }
            }
            if (!agrupado) {
                List<Text.Line> novoGrupo = new ArrayList<>();
                novoGrupo.add(line);
                linhasAgrupadas.add(novoGrupo);
            }
        }

        StringBuilder sb = new StringBuilder();
        for (List<Text.Line> grupo : linhasAgrupadas) {
            grupo.sort(Comparator.comparingInt(l -> l.getBoundingBox() != null ? l.getBoundingBox().left : 0));
            for (int i = 0; i < grupo.size(); i++) {
                if (i > 0) sb.append(" ");
                sb.append(grupo.get(i).getText());
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------
    // Formulário
    // ------------------------------------------------------------------

    private void preencherFormulario(Hemograma h) {
        preenchendoFormulario = true;
        edtFinalPedido.setText(h.finalPedido != null ? h.finalPedido : "");
        edtLeucocitos.setText(String.valueOf(h.leucocitosAbs));
        edtBastonetes.setText(String.valueOf(h.bastonetes));
        edtSegmentados.setText(String.valueOf(h.segmentados));
        edtLinfocitos.setText(String.valueOf(h.linfocitos));
        edtMonocitos.setText(String.valueOf(h.monocitos));
        edtEosinofilos.setText(String.valueOf(h.eosinofilos));
        edtBasofilos.setText(String.valueOf(h.basofilos));

        edtHemacias.setText(h.hemacias);
        edtHemoglobina.setText(h.hemoglobina);
        edtHematocrito.setText(h.hematocrito);
        edtRdw.setText(h.rdw);
        edtPlaquetas.setText(String.valueOf(h.plaquetas));
        preenchendoFormulario = false;

        txtAlertaLamina.setVisibility(h.alertaLamina ? View.VISIBLE : View.GONE);
        txtAvisoAjuste.setText(h.avisoAjuste);
        atualizarSomaDiferencial();
    }

    /** Copia os valores da tela para o exame. */
    private void lerFormularioPara(Hemograma h) {
        h.finalPedido = edtFinalPedido.getText().toString().trim();
        h.leucocitosAbs = lerInt(edtLeucocitos);
        h.bastonetes = lerInt(edtBastonetes);
        h.segmentados = lerInt(edtSegmentados);
        h.linfocitos = lerInt(edtLinfocitos);
        h.monocitos = lerInt(edtMonocitos);
        h.eosinofilos = lerInt(edtEosinofilos);
        h.basofilos = lerInt(edtBasofilos);
        h.hemacias = lerDecimal(edtHemacias);
        h.hemoglobina = lerDecimal(edtHemoglobina);
        h.hematocrito = lerDecimal(edtHematocrito);
        h.rdw = lerDecimal(edtRdw);
        h.plaquetas = lerInt(edtPlaquetas);
        h.atualizarStatusPeloPedido();
    }

    private void limparFormulario() {
        exameSelecionado = null;
        preenchendoFormulario = true;
        edtFinalPedido.setText("");
        edtLeucocitos.setText("");
        edtBastonetes.setText("0");
        edtSegmentados.setText("");
        edtLinfocitos.setText("");
        edtMonocitos.setText("");
        edtEosinofilos.setText("");
        edtBasofilos.setText("");
        edtHemacias.setText("");
        edtHemoglobina.setText("");
        edtHematocrito.setText("");
        edtRdw.setText("");
        edtPlaquetas.setText("");
        preenchendoFormulario = false;

        txtAlertaLamina.setVisibility(View.GONE);
        txtAvisoAjuste.setText("");
        atualizarSomaDiferencial();
        atualizarListaFila();
    }

    private int atualizarSomaDiferencial() {
        int soma = lerInt(edtBastonetes)
                + lerInt(edtSegmentados)
                + lerInt(edtLinfocitos)
                + lerInt(edtMonocitos)
                + lerInt(edtEosinofilos)
                + lerInt(edtBasofilos);

        txtSomaDiferencial.setText("Soma diferencial: " + soma + "%");
        txtSomaDiferencial.setTextColor(soma == 100 ? Color.parseColor("#1B5E20") : Color.parseColor("#B71C1C"));
        return soma;
    }

    // ------------------------------------------------------------------
    // Utilitários
    // ------------------------------------------------------------------

    private String getPrefixo() {
        return edtPrefixoPedido.getText().toString().trim();
    }

    private int lerInt(EditText edt) {
        String s = edt.getText().toString().trim();
        if (s.isEmpty()) return 0;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private String lerDecimal(EditText edt) {
        return edt.getText().toString().trim().replace(",", ".");
    }

    /** Converte "2" ou "1,5" segundos em milissegundos, dentro dos limites. Null se inválido. */
    private Long lerSegundosEmMs(String texto, long minMs, long maxMs) {
        try {
            double s = Double.parseDouble(texto.trim().replace(",", "."));
            long ms = Math.round(s * 1000);
            return Math.max(minMs, Math.min(maxMs, ms));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 2000 -> "2", 1500 -> "1.5", 300 -> "0.3", 50 -> "0.05". */
    private String formatarSegundos(long ms) {
        String s = String.format(Locale.US, "%.2f", ms / 1000.0);
        s = s.replaceAll("0+$", "");
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    /** TextWatcher que só precisa do "depois que o texto mudou". */
    private static class TextWatcherSimples implements TextWatcher {
        private final Runnable acao;

        TextWatcherSimples(Runnable acao) {
            this.acao = acao;
        }

        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
        @Override public void onTextChanged(CharSequence s, int start, int count, int after) { }
        @Override public void afterTextChanged(Editable s) { acao.run(); }
    }
}
