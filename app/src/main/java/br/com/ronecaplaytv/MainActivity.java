package br.com.ronecaplaytv;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Typeface;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.text.InputType;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

public class MainActivity extends Activity {

    private final int BG = Color.rgb(12, 14, 20);
    private final int PANEL = Color.rgb(25, 28, 38);
    private final int RED = Color.rgb(220, 35, 55);
    private final int WHITE = Color.WHITE;
    private final int GRAY = Color.rgb(170, 175, 190);

    private LinearLayout root, content, tabs;
    private EditText urlInput;
    private TextView status, title;
    private ListView listView;
    private PlayerView playerView;
    private ExoPlayer player;

    private final ArrayList<Channel> all = new ArrayList<>();
    private final ArrayList<Channel> live = new ArrayList<>();
    private final ArrayList<Channel> movies = new ArrayList<>();
    private final ArrayList<Channel> series = new ArrayList<>();
    private final ArrayList<Channel> favorites = new ArrayList<>();
    private ArrayList<Channel> displayed = new ArrayList<>();

    private String currentSection = "Canais ao vivo";
    private SharedPreferences prefs;
    private boolean tvMode = false;
    private ExecutorService executor;

    private static class Channel {
        String name, url, group, logo;
        Channel(String n, String u, String g, String l) {
            name = n;
            url = u;
            group = g;
            logo = l;
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        prefs = getSharedPreferences("roneca_settings", MODE_PRIVATE);
        tvMode = prefs.getBoolean("tv_mode", false);
        executor = Executors.newSingleThreadExecutor();

        applyOrientation();
        createInterface();
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private LinearLayout vertical() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout horizontal() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private void createInterface() {
        root = vertical();
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));

        setContentView(root);

        LinearLayout header = horizontal();
        TextView logo = text("RONECA", 25, WHITE);
        logo.setTypeface(null, Typeface.BOLD);

        TextView suffix = text("PLAY TV", 25, RED);
        suffix.setTypeface(null, Typeface.BOLD);

        header.addView(logo);
        header.addView(suffix);

        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));

        TextView settingsButton = text("⚙", 27, WHITE);
        settingsButton.setGravity(Gravity.CENTER);
        settingsButton.setPadding(dp(12), dp(5), dp(12), dp(5));
        settingsButton.setOnClickListener(v -> showSettings());
        header.addView(settingsButton);

        root.addView(header);

        TextView subtitle = text("Seu entretenimento em um só lugar", 13, GRAY);
        subtitle.setPadding(0, dp(3), 0, dp(14));
        root.addView(subtitle);

        LinearLayout urlBox = vertical();
        urlBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        urlBox.setBackground(background(PANEL, 14));

        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setTextColor(WHITE);
        urlInput.setHintTextColor(GRAY);
        urlInput.setHint("Cole aqui o endereço da sua lista M3U");
        urlInput.setText(prefs.getString("playlist_url", ""));
        urlInput.setTextSize(14);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlBox.addView(urlInput);

        LinearLayout loadButtons = horizontal();

        Button loadUrl = makeButton("CARREGAR LISTA", RED);
        loadUrl.setOnClickListener(v -> loadFromUrl());

        Button loadFile = makeButton("ABRIR ARQUIVO", PANEL);
        loadFile.setOnClickListener(v -> openFile());

        loadButtons.addView(loadUrl, new LinearLayout.LayoutParams(0, dp(45), 1));
        loadButtons.addView(loadFile, new LinearLayout.LayoutParams(0, dp(45), 1));
        loadButtons.setPadding(0, dp(8), 0, 0);
        urlBox.addView(loadButtons);

        root.addView(urlBox);

        status = text("Carregue sua lista M3U para começar.", 12, GRAY);
        status.setPadding(dp(3), dp(10), dp(3), dp(10));
        root.addView(status);

        playerView = new PlayerView(this);
        playerView.setUseController(true);
        playerView.setBackgroundColor(Color.BLACK);
        playerView.setVisibility(View.GONE);

        root.addView(playerView, new LinearLayout.LayoutParams(
                -1, dp(210)));

        title = text("Explore seu conteúdo", 19, WHITE);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(0, dp(12), 0, dp(10));
        root.addView(title);

        tabs = horizontal();
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(tabs);

        listView = new ListView(this);
        listView.setDivider(new android.graphics.drawable.ColorDrawable(
                Color.rgb(45, 48, 60)));
        listView.setDividerHeight(dp(1));
        listView.setBackgroundColor(BG);
        root.addView(listView, new LinearLayout.LayoutParams(
                -1, 0, 1));

        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < displayed.size()) {
                play(displayed.get(position));
            }
        });

        refreshTabs();
        showSection("Canais ao vivo");
    }

    private Button makeButton(String label, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(11);
        b.setTextColor(WHITE);
        b.setAllCaps(false);
        b.setBackground(background(color, 10));
        return b;
    }

    private void refreshTabs() {
        tabs.removeAllViews();

        String[] names = {
                "Canais ao vivo", "Filmes", "Séries", "Favoritos"
        };

        for (String name : names) {
            Button b = makeButton(name, name.equals(currentSection) ? RED : PANEL);
            b.setTextSize(11);
            LinearLayout.LayoutParams p =
                    new LinearLayout.LayoutParams(0, dp(43), 1);
            p.setMargins(dp(2), 0, dp(2), 0);
            tabs.addView(b, p);
            b.setOnClickListener(v -> showSection(name));
        }
    }

    private void showSection(String section) {
        currentSection = section;
        refreshTabs();

        title.setText(section);

        displayed.clear();

        if (section.equals("Canais ao vivo")) displayed.addAll(live);
        else if (section.equals("Filmes")) displayed.addAll(movies);
        else if (section.equals("Séries")) displayed.addAll(series);
        else if (section.equals("Favoritos")) displayed.addAll(favorites);

        ArrayList<String> names = new ArrayList<>();
        for (Channel c : displayed) {
            names.add("▶   " + c.name);
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_list_item_1,
                names
        );

        listView.setAdapter(adapter);

        if (displayed.isEmpty()) {
            status.setText("Nenhum conteúdo encontrado nesta categoria.");
        } else {
            status.setText(displayed.size() + " itens disponíveis");
        }
    }

    private void loadFromUrl() {
        String address = urlInput.getText().toString().trim();

        if (address.isEmpty()) {
            urlInput.setError("Informe o endereço da lista M3U");
            return;
        }

        if (!address.startsWith("http://") &&
                !address.startsWith("https://")) {
            urlInput.setError("Endereço inválido");
            return;
        }

        prefs.edit().putString("playlist_url", address).apply();
        hideKeyboard();

        status.setText("Conectando e carregando sua lista...");
        executor.execute(() -> {
            String result = null;
            Exception error = null;

            for (int attempt = 0; attempt < 2; attempt++) {
                HttpURLConnection connection = null;
                try {
                    URL url = new URL(address);
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(30000);
                    connection.setReadTimeout(60000);
                    connection.setInstanceFollowRedirects(true);
                    connection.setRequestProperty("User-Agent",
                            "Mozilla/5.0 (Android) AppleWebKit/537.36 Chrome/120 Safari/537.36");
                    connection.setRequestProperty("Accept", "*/*");
                    connection.setRequestProperty("Accept-Encoding", "identity");

                    int code = connection.getResponseCode();

                    if (code >= 200 && code < 300) {
                        InputStream input = connection.getInputStream();
                        result = readStream(input);
                        input.close();
                        break;
                    } else {
                        throw new IOException("HTTP " + code);
                    }

                } catch (Exception e) {
                    error = e;
                    try {
                        Thread.sleep(1500);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                } finally {
                    if (connection != null) connection.disconnect();
                }
            }

            final String data = result;
            final Exception failure = error;

            runOnUiThread(() -> {
                if (data != null && !data.trim().isEmpty()) {
                    parsePlaylist(data);
                } else {
                    String message = failure == null ?
                            "Não foi possível baixar a lista." :
                            failure.getMessage();

                    if (message != null && message.contains("522")) {
                        status.setText("Erro HTTP 522: o servidor da lista não respondeu. Tente novamente mais tarde.");
                    } else {
                        status.setText("Falha ao carregar: " + message);
                    }
                }
            });
        });
    }

    private String readStream(InputStream input) throws IOException {
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, "UTF-8"));
        StringBuilder builder = new StringBuilder();
        String line;

        while ((line = reader.readLine()) != null) {
            builder.append(line).append('\n');
        }

        reader.close();
        return builder.toString();
    }

    private void openFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, 100);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode,
                                    Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == 100 && resultCode == RESULT_OK &&
                data != null && data.getData() != null) {
            try {
                InputStream input = getContentResolver()
                        .openInputStream(data.getData());
                String content = readStream(input);
                input.close();
                parsePlaylist(content);
            } catch (Exception e) {
                status.setText("Erro ao abrir arquivo: " + e.getMessage());
            }
        }
    }

    private void parsePlaylist(String data) {
        all.clear();
        live.clear();
        movies.clear();
        series.clear();

        String name = null;
        String group = "";
        String logo = "";

        String[] lines = data.split("\\r?\\n");

        for (String raw : lines) {
            String line = raw.trim();

            if (line.startsWith("#EXTINF")) {
                int comma = line.lastIndexOf(',');
                name = comma >= 0 ?
                        line.substring(comma + 1).trim() : "Conteúdo";

                group = extractAttribute(line, "group-title");
                logo = extractAttribute(line, "tvg-logo");

            } else if (line.startsWith("#EXTGRP:")) {
                group = line.substring(8).trim();

            } else if (!line.isEmpty() && !line.startsWith("#")
                    && name != null) {

                Channel channel = new Channel(name, line, group, logo);
                all.add(channel);

                String category = (group + " " + name).toLowerCase(
                        Locale.ROOT);

                if (category.matches(".*(série|series|seriados|dorama|temporada|season|epis[oó]dio|episode).*")) {
                    series.add(channel);
                } else if (category.matches(".*(filme|filmes|movie|movies|vod|cinema|lançamento).*")) {
                    movies.add(channel);
                } else {
                    live.add(channel);
                }

                name = null;
                group = "";
                logo = "";
            }
        }

        showSection("Canais ao vivo");
        status.setText("Lista carregada: " + all.size() + " conteúdos.");
    }

    private String extractAttribute(String line, String attribute) {
        try {
            String key = attribute + "=\"";
            int start = line.indexOf(key);
            if (start < 0) return "";

            start += key.length();
            int end = line.indexOf('"', start);
            if (end < 0) return "";

            return line.substring(start, end);
        } catch (Exception e) {
            return "";
        }
    }

    private void play(Channel channel) {
        try {
            if (player == null) {
                player = new ExoPlayer.Builder(this).build();
                playerView.setPlayer(player);
            }

            playerView.setVisibility(View.VISIBLE);
            player.setMediaItem(MediaItem.fromUri(channel.url));
            player.prepare();
            player.play();

            status.setText("Reproduzindo: " + channel.name);

            title.setText(channel.name);

        } catch (Exception e) {
            status.setText("Não foi possível reproduzir este conteúdo.");
        }
    }

    private void showSettings() {
        LinearLayout layout = vertical();
        layout.setPadding(dp(20), dp(15), dp(20), dp(15));
        layout.setBackgroundColor(PANEL);

        TextView heading = text("Configurações", 21, WHITE);
        heading.setTypeface(null, Typeface.BOLD);
        layout.addView(heading);

        TextView description = text(
                "Personalize a experiência do RonecaPlayTV.",
                13, GRAY);
        description.setPadding(0, dp(8), 0, dp(18));
        layout.addView(description);

        Switch tvSwitch = new Switch(this);
        tvSwitch.setText("Ativar modo TV");
        tvSwitch.setTextColor(WHITE);
        tvSwitch.setTextSize(16);
        tvSwitch.setChecked(tvMode);
        layout.addView(tvSwitch);

        TextView info = text(
                "Modo Mobile: interface adaptada para celular.\nModo TV: orientação horizontal e navegação ampliada.",
                13, GRAY);
        info.setPadding(0, dp(15), 0, dp(10));
        layout.addView(info);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(layout)
                .setPositiveButton("Fechar", null)
                .create();

        tvSwitch.setOnCheckedChangeListener((button, checked) -> {
            tvMode = checked;
            prefs.edit().putBoolean("tv_mode", checked).apply();
            applyOrientation();
            Toast.makeText(this,
                    checked ? "Modo TV ativado" : "Modo Mobile ativado",
                    Toast.LENGTH_SHORT).show();
        });

        dialog.show();
    }

    private void applyOrientation() {
        setRequestedOrientation(tvMode ?
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE :
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager)
                    getSystemService(INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(urlInput.getWindowToken(), 0);
        } catch (Exception ignored) {}
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (player != null) {
            player.release();
            player = null;
        }

        if (executor != null) {
            executor.shutdownNow();
        }
    }
}
