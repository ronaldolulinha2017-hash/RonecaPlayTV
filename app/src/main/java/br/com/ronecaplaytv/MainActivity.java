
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

import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

public class MainActivity extends Activity {

    private ExoPlayer player;
    private PlayerView playerView;
    private ListView channelsList;
    private EditText urlInput;
    private TextView statusText;

    private final ArrayList<String> names = new ArrayList<>();
    private final ArrayList<String> links = new ArrayList<>();

    private ArrayAdapter<String> adapter;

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
        root.setPadding(16, 12, 16, 12);
        root.setBackgroundColor(Color.rgb(12, 12, 16));

        TextView title = new TextView(this);
        title.setText("RONECAPLAYTV");
        title.setTextColor(Color.RED);
        title.setTextSize(26);
        title.setGravity(Gravity.CENTER);

        root.addView(title,
            new LinearLayout.LayoutParams(-1, 55));

        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setTextColor(Color.WHITE);
        urlInput.setHintTextColor(Color.LTGRAY);
        urlInput.setHint("Cole a URL da sua lista M3U");
        urlInput.setInputType(
            InputType.TYPE_CLASS_TEXT |
            InputType.TYPE_TEXT_VARIATION_URI
        );

        root.addView(urlInput,
            new LinearLayout.LayoutParams(-1, 55));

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

        statusText = new TextView(this);
        statusText.setText("Aguardando lista...");
        statusText.setTextColor(Color.WHITE);
        statusText.setGravity(Gravity.CENTER);

        root.addView(statusText,
            new LinearLayout.LayoutParams(-1, 35));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.HORIZONTAL);

        playerView = new PlayerView(this);
        playerView.setPlayer(player);

        content.addView(playerView,
            new LinearLayout.LayoutParams(0, -1, 2));

        channelsList = new ListView(this);

        adapter = new ArrayAdapter<>(
            this,
            android.R.layout.simple_list_item_1,
            names
        );

        channelsList.setAdapter(adapter);

        channelsList.setOnItemClickListener(
            (parent, view, position, id) ->
                playChannel(position)
        );

        content.addView(channelsList,
            new LinearLayout.LayoutParams(0, -1, 1));

        root.addView(content,
            new LinearLayout.LayoutParams(-1, 0, 1));

        setContentView(root);
    }

    private void chooseFile() {

        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);

        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        try {
            startActivityForResult(intent, PICK_FILE);
        } catch (Exception e) {
            showMessage("Não foi possível abrir os arquivos.");
        }
    }

    @Override
    protected void onActivityResult(
        int requestCode,
        int resultCode,
        Intent data
    ) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == PICK_FILE &&
            resultCode == RESULT_OK &&
            data != null &&
            data.getData() != null) {

            Uri uri = data.getData();

            statusText.setText("Lendo arquivo...");

            new Thread(() -> {
                try {
                    InputStream input =
                        getContentResolver().openInputStream(uri);

                    if (input == null) {
                        throw new Exception("Arquivo não encontrado.");
                    }

                    BufferedReader reader = new BufferedReader(
                        new InputStreamReader(
                            input,
                            StandardCharsets.UTF_8
                        )
                    );

                    parsePlaylist(reader);

                } catch (Exception e) {
                    showMessage("Erro ao abrir arquivo: " +
                        e.getMessage());
                }
            }).start();
        }
    }

    private void loadFromUrl(String address) {

        if (address.isEmpty()) {
            showMessage("Informe uma URL M3U.");
            return;
        }

        statusText.setText("Conectando ao servidor...");

        new Thread(() -> {

            HttpURLConnection connection = null;

            try {
                URL url = new URL(address);

                connection = (HttpURLConnection)
                    url.openConnection();

                connection.setRequestMethod("GET");
                connection.setConnectTimeout(30000);
                connection.setReadTimeout(60000);
                connection.setInstanceFollowRedirects(true);

                connection.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36"
                );

                connection.setRequestProperty(
                    "Accept",
                    "text/plain, application/x-mpegURL, */*"
                );

                connection.setRequestProperty(
                    "Accept-Encoding",
                    "identity"
                );

                int status = connection.getResponseCode();

                if (status < 200 || status >= 300) {
                    throw new Exception("HTTP " + status);
                }

                BufferedReader reader = new BufferedReader(
                    new InputStreamReader(
                        connection.getInputStream(),
                        StandardCharsets.UTF_8
                    )
                );

                parsePlaylist(reader);

            } catch (Exception e) {

                String error = e.getMessage();

                if (error == null) {
                    error = e.getClass().getSimpleName();
                }

                showMessage("Falha ao carregar: " + error);

            } finally {

                if (connection != null) {
                    connection.disconnect();
                }
            }

        }).start();
    }

    private void parsePlaylist(BufferedReader reader)
        throws Exception {

        ArrayList<String> newNames = new ArrayList<>();
        ArrayList<String> newLinks = new ArrayList<>();

        try (BufferedReader input = reader) {

            String line;
            String name = "Canal";

            while ((line = input.readLine()) != null) {

                line = line.trim();

                if (line.isEmpty()) {
                    continue;
                }

                if (line.startsWith("#EXTINF")) {

                    int comma = line.lastIndexOf(',');

                    name = comma >= 0
                        ? line.substring(comma + 1).trim()
                        : "Canal";

                } else if (!line.startsWith("#")) {

                    newNames.add(name);
                    newLinks.add(line);
                    name = "Canal";
                }
            }
        }

        if (newLinks.isEmpty()) {
            showMessage("Nenhum canal encontrado na lista M3U.");
            return;
        }

        runOnUiThread(() ->
            displayChannels(newNames, newLinks)
        );
    }

    private void displayChannels(
        ArrayList<String> newNames,
        ArrayList<String> newLinks
    ) {

        names.clear();
        links.clear();

        names.addAll(newNames);
        links.addAll(newLinks);

        adapter.notifyDataSetChanged();

        statusText.setText(
            names.size() + " canais carregados."
        );

        showMessage(names.size() + " canais carregados!");
    }

    private void playChannel(int index) {

        if (index < 0 || index >= links.size()) {
            return;
        }

        try {
            player.setMediaItem(
                MediaItem.fromUri(links.get(index))
            );

            player.prepare();
            player.play();

        } catch (Exception e) {
            showMessage("Erro ao reproduzir canal.");
        }
    }

    private void showMessage(String message) {

        runOnUiThread(() -> {

            if (!isFinishing()) {
                statusText.setText(message);

                Toast.makeText(
                    MainActivity.this,
                    message,
                    Toast.LENGTH_LONG
                ).show();
            }
        });
    }

    @Override
    protected void onDestroy() {

        if (player != null) {
            player.release();
            player = null;
        }

        super.onDestroy();
    }
}
