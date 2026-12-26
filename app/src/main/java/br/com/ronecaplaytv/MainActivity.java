package br.com.ronecaplaytv;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import android.text.InputType;
import java.net.HttpURLConnection;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URL;
import java.util.ArrayList;

public class MainActivity extends Activity {

    private ExoPlayer player;
    private PlayerView playerView;
    private LinearLayout channelsLayout;
    private EditText urlInput;

    private final ArrayList<String> names = new ArrayList<>();
    private final ArrayList<String> links = new ArrayList<>();

    private static final int PICK_FILE = 100;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN |
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );

        player = new ExoPlayer.Builder(this).build();

        createInterface();
    }

    private void createInterface() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(20, 16, 20, 16);
        root.setBackgroundColor(Color.rgb(12, 12, 16));

        TextView title = new TextView(this);
        title.setText("RONECAPLAYTV");
        title.setTextColor(Color.RED);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        root.addView(title, new LinearLayout.LayoutParams(-1, 65));

        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setTextColor(Color.WHITE);
        urlInput.setHintTextColor(Color.LTGRAY);
        urlInput.setHint("Cole a URL da sua lista M3U");
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT |
                InputType.TYPE_TEXT_VARIATION_URI);

        root.addView(urlInput);

        Button loadUrl = new Button(this);
        loadUrl.setText("CARREGAR LISTA POR URL");
        loadUrl.setOnClickListener(v ->
            loadFromUrl(urlInput.getText().toString().trim())
        );
        root.addView(loadUrl);

        Button loadFile = new Button(this);
        loadFile.setText("ABRIR ARQUIVO M3U");
        loadFile.setOnClickListener(v -> chooseFile());
        root.addView(loadFile);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.HORIZONTAL);

        playerView = new PlayerView(this);
        playerView.setPlayer(player);

        content.addView(playerView,
            new LinearLayout.LayoutParams(0, 0, 2));

        ScrollView scroll = new ScrollView(this);
        channelsLayout = new LinearLayout(this);
        channelsLayout.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(channelsLayout);

        content.addView(scroll,
            new LinearLayout.LayoutParams(0, 0, 1));

        root.addView(content,
            new LinearLayout.LayoutParams(-1, 0, 1));

        setContentView(root);
    }

    private void chooseFile() {
    Intent intent = new Intent(Intent.ACTION_GET_CONTENT);

    intent.setType("*/*");

    intent.addCategory(Intent.CATEGORY_OPENABLE);

    intent.putExtra(
        Intent.EXTRA_MIME_TYPES,
        new String[]{
            "audio/x-mpegurl",
            "application/x-mpegURL",
            "application/vnd.apple.mpegurl",
            "text/plain",
            "application/octet-stream"
        }
    );

    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

    startActivityForResult(
        Intent.createChooser(intent, "Selecione sua lista M3U"),
        PICK_FILE
    );
}

    @Override
    protected void onActivityResult(int requestCode,
            int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == PICK_FILE && resultCode == RESULT_OK
                && data != null) {
            try {
                Uri uri = data.getData();
                BufferedReader reader = new BufferedReader(
                    new InputStreamReader(
                        getContentResolver().openInputStream(uri)
                    )
                );
                parsePlaylist(reader);
            } catch (Exception e) {
                showMessage("Erro ao abrir arquivo M3U.");
            }
        }
    }

    private void loadFromUrl(String address) {
    if (address.isEmpty()) {
        showMessage("Informe uma URL M3U.");
        return;
    }

    new Thread(() -> {
        HttpURLConnection connection = null;

        try {
            URL url = new URL(address);
            connection = (HttpURLConnection) url.openConnection();

            connection.setRequestMethod("GET");
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(true);

            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
            );

            connection.setRequestProperty("Accept", "*/*");

            int status = connection.getResponseCode();

            if (status < 200 || status >= 300) {
                throw new java.io.IOException(
                    "Erro HTTP: " + status
                );
            }

            BufferedReader reader = new BufferedReader(
                new InputStreamReader(
                    connection.getInputStream(), "UTF-8"
                )
            );

            parsePlaylist(reader);

        } catch (java.net.MalformedURLException e) {
            showMessage("URL inválida. Confira o endereço.");

        } catch (java.net.SocketTimeoutException e) {
            showMessage("Tempo de conexão esgotado.");

        } catch (java.net.UnknownHostException e) {
            showMessage("Servidor não encontrado.");

        } catch (Exception e) {
            String erro = e.getMessage();

            if (erro == null) {
                erro = e.getClass().getSimpleName();
            }

            showMessage("Falha ao carregar: " + erro);

        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }).start();
}

    private void parsePlaylist(BufferedReader reader) throws Exception {
        ArrayList<String> newNames = new ArrayList<>();
        ArrayList<String> newLinks = new ArrayList<>();

        String line;
        String name = "Canal";

        while ((line = reader.readLine()) != null) {
            line = line.trim();

            if (line.startsWith("#EXTINF")) {
                int comma = line.lastIndexOf(',');
                name = comma >= 0
                    ? line.substring(comma + 1).trim()
                    : "Canal";
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                newNames.add(name);
                newLinks.add(line);
                name = "Canal";
            }
        }

        reader.close();

        runOnUiThread(() -> displayChannels(newNames, newLinks));
    }

    private void displayChannels(ArrayList<String> newNames,
            ArrayList<String> newLinks) {

        names.clear();
        links.clear();
        names.addAll(newNames);
        links.addAll(newLinks);

        channelsLayout.removeAllViews();

        for (int i = 0; i < names.size(); i++) {
            final int index = i;

            Button channel = new Button(this);
            channel.setText(names.get(i));
            channel.setOnClickListener(v -> playChannel(index));

            channelsLayout.addView(channel);
        }

        showMessage(names.size() + " canais carregados.");
    }

    private void playChannel(int index) {
        player.setMediaItem(
            MediaItem.fromUri(links.get(index))
        );
        player.prepare();
        player.play();
    }

    private void showMessage(String message) {
        runOnUiThread(() ->
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        );
    }

    @Override
    protected void onDestroy() {
        if (player != null) {
            player.release();
        }
        super.onDestroy();
    }
}
