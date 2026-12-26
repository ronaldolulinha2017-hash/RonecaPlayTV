
package br.com.ronecaplaytv;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import android.text.TextUtils;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;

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
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {

    private static final int PICK_FILE = 100;

    private final int BG = Color.rgb(10,12,18);
    private final int PANEL = Color.rgb(24,27,38);
    private final int RED = Color.rgb(230,30,50);
    private final int WHITE = Color.WHITE;
    private final int GRAY = Color.rgb(160,165,180);

    private ExoPlayer player;
    private PlayerView playerView;

    private LinearLayout root;
    private LinearLayout nav;
    private LinearLayout content;

    private TextView status;
    private EditText urlInput;

    private SharedPreferences prefs;

    private String currentPage = "Início";

    private final ArrayList<Item> all = new ArrayList<>();
    private final ArrayList<Item> live = new ArrayList<>();
    private final ArrayList<Item> movies = new ArrayList<>();
    private final ArrayList<Item> series = new ArrayList<>();

    private static class Item {
        String name;
        String url;
        String group;
        String logo;
        String type;

        Item(String n, String u, String g, String l, String t) {
            name=n;
            url=u;
            group=g;
            logo=l;
            type=t;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        prefs = getSharedPreferences("roneca", MODE_PRIVATE);

        player = new ExoPlayer.Builder(this).build();

        createLayout();

        showHome();
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private TextView makeText(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);

        if (bold) {
            t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        }

        return t;
    }

    private Button button(String value, boolean primary) {
        Button b = new Button(this);
        b.setText(value);
        b.setTextColor(WHITE);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setBackground(shape(primary ? RED : PANEL, 22));
        return b;
    }

    private void createLayout() {

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(16,10,16,10);
        root.setBackgroundColor(BG);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView logo = makeText("R",30,RED,true);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(shape(PANEL,15));

        header.addView(logo,
            new LinearLayout.LayoutParams(48,48));

        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        brand.setPadding(12,0,0,0);

        brand.addView(makeText("RONECA",19,WHITE,true));
        brand.addView(makeText("PLAY TV",11,RED,true));

        header.addView(brand,
            new LinearLayout.LayoutParams(0,-2,1));

        Button config = button("⚙",false);
        config.setOnClickListener(v -> showSettings());

        header.addView(config,
            new LinearLayout.LayoutParams(55,45));

        root.addView(header);

        HorizontalScrollView horizontal =
            new HorizontalScrollView(this);

        horizontal.setHorizontalScrollBarEnabled(false);

        nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setPadding(0,12,0,12);

        horizontal.addView(nav);
        root.addView(horizontal);

        status = makeText(
            "Seu entretenimento em um só lugar",
            12,GRAY,false);

        root.addView(status);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0,12,0,15);

        scroll.addView(content);

        root.addView(scroll,
            new LinearLayout.LayoutParams(-1,0,1));

        setContentView(root);

        refreshNavigation();
    }

    private void refreshNavigation() {

        nav.removeAllViews();

        String[] pages = {
            "Início",
            "TV ao vivo",
            "Filmes",
            "Séries",
            "Favoritos"
        };

        for (String page : pages) {

            Button b = button(
                page,
                currentPage.equals(page));

            LinearLayout.LayoutParams p =
                new LinearLayout.LayoutParams(-2,44);

            p.setMargins(0,0,8,0);

            nav.addView(b,p);

            b.setOnClickListener(v -> openPage(page));
        }
    }

    private void openPage(String page) {

        currentPage = page;

        refreshNavigation();

        if (page.equals("Início")) {
            showHome();
        } else if (page.equals("TV ao vivo")) {
            showCatalog(live,page);
        } else if (page.equals("Filmes")) {
            showCatalog(movies,page);
        } else if (page.equals("Séries")) {
            showCatalog(series,page);
        } else {
            showFavorites();
        }
    }

    private void clearPage(String title) {

        content.removeAllViews();

        status.setText(
            all.size() + " conteúdos carregados");

        TextView heading = makeText(
            title,23,WHITE,true);

        content.addView(heading);
    }

    private void showHome() {

        clearPage("Explore");

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(20,25,20,25);
        hero.setBackground(shape(PANEL,20));

        hero.addView(makeText(
            "RONECAPLAYTV",26,RED,true));

        hero.addView(makeText(
            "Filmes, séries e televisão ao vivo.",
            14,WHITE,false));

        Button start = button(
            "ASSISTIR TV AO VIVO",true);

        start.setOnClickListener(v ->
            openPage("TV ao vivo"));

        hero.addView(start);

        content.addView(hero);

        addSpace(20);

        if (all.isEmpty()) {

            content.addView(makeText(
                "Comece carregando sua lista M3U.",
                15,WHITE,true));

            Button load = button(
                "CARREGAR MINHA LISTA",true);

            load.setOnClickListener(v -> showSettings());

            content.addView(load);

        } else {

            addHomeSection("TV AO VIVO",live,"TV ao vivo");
            addHomeSection("FILMES",movies,"Filmes");
            addHomeSection("SÉRIES",series,"Séries");

            addSpace(15);

            content.addView(makeText(
                all.size()+" conteúdos na sua lista",
                12,GRAY,false));
        }
    }

    private void addHomeSection(
        String title, ArrayList<Item> items, String page) {

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView name = makeText(
            title,16,WHITE,true);

        row.addView(name,
            new LinearLayout.LayoutParams(0,-2,1));

        TextView more = makeText(
            "VER TODOS  ›",11,RED,true);

        row.addView(more);

        row.setPadding(0,20,0,10);

        row.setOnClickListener(v -> openPage(page));

        content.addView(row);

        if (items.isEmpty()) {
            content.addView(makeText(
                "Nenhum item identificado.",
                12,GRAY,false));
            return;
        }

        int limit = Math.min(items.size(),4);

        for (int i=0;i<limit;i++) {
            addItemRow(items.get(i));
        }
    }

    private void addSpace(int size) {
        View v = new View(this);
        content.addView(v,
            new LinearLayout.LayoutParams(1,size));
    }

    private void showCatalog(
        ArrayList<Item> items, String title) {

        clearPage(title);

        if (title.equals("TV ao vivo") && player != null) {

            playerView = new PlayerView(this);
            playerView.setPlayer(player);

            content.addView(playerView,
                new LinearLayout.LayoutParams(-1,210));
        }

        addSpace(10);

        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setTextColor(WHITE);
        search.setHintTextColor(GRAY);
        search.setHint("⌕  Pesquisar conteúdo");
        search.setPadding(15,5,15,5);
        search.setBackground(shape(PANEL,15));

        content.addView(search,
            new LinearLayout.LayoutParams(-1,50));

        addSpace(10);

        LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);

        content.addView(results);

        Runnable update = () -> {

            results.removeAllViews();

            String query = search.getText()
                .toString().toLowerCase(Locale.ROOT);

            for (Item item : items) {

                if (item.name.toLowerCase(Locale.ROOT)
                    .contains(query) ||
                    item.group.toLowerCase(Locale.ROOT)
                    .contains(query)) {

                    addItemRowTo(results,item);
                }
            }
        };

        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(
                CharSequence s,int start,int count,int after) {}

            public void onTextChanged(
                CharSequence s,int start,int before,int count) {
                update.run();
            }

            public void afterTextChanged(Editable e) {}
        });

        update.run();
    }

    private void addItemRow(Item item) {
        addItemRowTo(content,item);
    }

    private void addItemRowTo(
        LinearLayout parent, Item item) {

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(12,10,12,10);
        row.setBackground(shape(PANEL,15));

        LinearLayout.LayoutParams p =
            new LinearLayout.LayoutParams(-1,-2);

        p.setMargins(0,4,0,5);

        TextView icon = makeText(
            item.type.equals("FILME") ? "▶" :
            item.type.equals("SÉRIE") ? "▣" : "TV",
            18,RED,true);

        icon.setGravity(Gravity.CENTER);
        icon.setBackground(shape(BG,12));

        row.addView(icon,
            new LinearLayout.LayoutParams(55,52));

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(12,0,5,0);

        details.addView(makeText(
            item.name,14,WHITE,true));

        details.addView(makeText(
            item.group.isEmpty() ? item.type : item.group,
            10,GRAY,false));

        row.addView(details,
            new LinearLayout.LayoutParams(0,-2,1));

        TextView star = makeText(
            isFavorite(item) ? "★" : "☆",
            23,RED,true);

        row.addView(star);

        star.setOnClickListener(v -> {
            toggleFavorite(item);
            star.setText(
                isFavorite(item) ? "★" : "☆");
        });

        row.setOnClickListener(v -> playItem(item));

        parent.addView(row,p);
    }

    private void showFavorites() {

        clearPage("Meus favoritos");

        int total = 0;

        for (Item item : all) {
            if (isFavorite(item)) {
                addItemRow(item);
                total++;
            }
        }

        if (total == 0) {
            content.addView(makeText(
                "Seus favoritos aparecerão aqui. Toque na estrela para salvar um conteúdo.",
                14,GRAY,false));
        }
    }

    private boolean isFavorite(Item item) {
        return prefs.getBoolean(item.url,false);
    }

    private void toggleFavorite(Item item) {
        prefs.edit().putBoolean(
            item.url,!isFavorite(item)).apply();
    }

    private void playItem(Item item) {

        try {

            player.setMediaItem(
                MediaItem.fromUri(item.url));

            player.prepare();
            player.play();

            showPlayer(item);

        } catch(Exception e) {
            showMessage("Erro ao iniciar reprodução.");
        }
    }

    private void showPlayer(Item item) {

        content.removeAllViews();

        content.addView(makeText(
            "REPRODUZINDO",12,RED,true));

        content.addView(makeText(
            item.name,18,WHITE,true));

        playerView = new PlayerView(this);
        playerView.setPlayer(player);

        content.addView(playerView,
            new LinearLayout.LayoutParams(-1,230));

        Button back = button(
            "VOLTAR AO CATÁLOGO",false);

        back.setOnClickListener(v ->
            openPage(currentPage));

        content.addView(back);
    }

    private void showSettings() {

        content.removeAllViews();
        status.setText("Gerencie sua lista e aplicativo");

        content.addView(makeText(
            "CONFIGURAÇÕES",23,WHITE,true));

        addSpace(15);

        content.addView(makeText(
            "MINHA LISTA M3U",15,RED,true));

        urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setTextColor(WHITE);
        urlInput.setHintTextColor(GRAY);
        urlInput.setHint("Cole a URL da sua lista");
        urlInput.setInputType(
            InputType.TYPE_CLASS_TEXT |
            InputType.TYPE_TEXT_VARIATION_URI);

        urlInput.setText(
            prefs.getString("last_url",""));

        urlInput.setPadding(14,5,14,5);
        urlInput.setBackground(shape(PANEL,15));

        content.addView(urlInput,
            new LinearLayout.LayoutParams(-1,52));

        addSpace(8);

        Button load = button(
            "CARREGAR LISTA POR URL",true);

        content.addView(load);

        load.setOnClickListener(v -> {

            String address = urlInput.getText()
                .toString().trim();

            prefs.edit().putString(
                "last_url",address).apply();

            loadFromUrl(address);
        });

        Button file = button(
            "ABRIR ARQUIVO M3U",false);

        content.addView(file);
        file.setOnClickListener(v -> chooseFile());

        addSpace(20);

        content.addView(makeText(
            "SOBRE O RONECAPLAYTV",
            15,RED,true));

        addSpace(8);

        content.addView(makeText(
            "O RonecaPlayTV é um aplicativo player. Não fornece canais, filmes ou séries. O usuário carrega sua própria lista M3U.",
            12,GRAY,false));

        addSpace(15);

        Button home = button(
            "VOLTAR AO INÍCIO",false);

        content.addView(home);

        home.setOnClickListener(v -> openPage("Início"));
    }

    private void chooseFile() {

        Intent intent = new Intent(
            Intent.ACTION_OPEN_DOCUMENT);

        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION);

        try {
            startActivityForResult(intent,PICK_FILE);
        } catch(Exception e) {
            showMessage("Não foi possível abrir os arquivos.");
        }
    }

    @Override
    protected void onActivityResult(
        int requestCode,int resultCode,Intent data) {

        super.onActivityResult(
            requestCode,resultCode,data);

        if(requestCode == PICK_FILE &&
            resultCode == RESULT_OK &&
            data != null &&
            data.getData() != null) {

            status.setText("Lendo arquivo...");

            new Thread(() -> {

                try {

                    InputStream input =
                        getContentResolver().openInputStream(
                            data.getData());

                    if(input == null) {
                        throw new Exception("Arquivo não encontrado");
                    }

                    BufferedReader reader =
                        new BufferedReader(
                            new InputStreamReader(
                                input,StandardCharsets.UTF_8));

                    parsePlaylist(reader);

                } catch(Exception e) {
                    showMessage("Erro ao abrir arquivo: "+e.getMessage());
                }

            }).start();
        }
    }

    private void loadFromUrl(String address) {

        if(TextUtils.isEmpty(address)) {
            showMessage("Informe uma URL M3U.");
            return;
        }

        status.setText("Conectando ao servidor...");

        new Thread(() -> {

            HttpURLConnection connection = null;

            try {

                connection = (HttpURLConnection)
                    new URL(address).openConnection();

                connection.setRequestMethod("GET");
                connection.setConnectTimeout(30000);
                connection.setReadTimeout(60000);
                connection.setInstanceFollowRedirects(true);

                connection.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36");

                connection.setRequestProperty(
                    "Accept",
                    "text/plain, application/x-mpegURL, */*");

                connection.setRequestProperty(
                    "Accept-Encoding","identity");

                int response = connection.getResponseCode();

                if(response < 200 || response >= 300) {
                    throw new Exception("HTTP "+response);
                }

                BufferedReader reader =
                    new BufferedReader(
                        new InputStreamReader(
                            connection.getInputStream(),
                            StandardCharsets.UTF_8));

                parsePlaylist(reader);

            } catch(Exception e) {

                showMessage("Falha ao carregar: "+
                    (e.getMessage()==null ?
                    "Erro desconhecido" : e.getMessage()));

            } finally {

                if(connection != null) {
                    connection.disconnect();
                }
            }

        }).start();
    }

    private String getAttribute(String line,String key) {

        Pattern pattern = Pattern.compile(
            key+"=\"([^\"]*)\"");

        Matcher matcher = pattern.matcher(line);

        return matcher.find() ? matcher.group(1) : "";
    }

    private void parsePlaylist(BufferedReader reader)
        throws Exception {

        ArrayList<Item> parsed = new ArrayList<>();

        try(BufferedReader input = reader) {

            String line;
            String name = "Conteúdo";
            String group = "";
            String logo = "";

            while((line = input.readLine()) != null) {

                line = line.trim();

                if(line.startsWith("#EXTINF")) {

                    int comma = line.lastIndexOf(',');

                    name = comma >= 0 ?
                        line.substring(comma+1).trim() :
                        "Conteúdo";

                    group = getAttribute(
                        line,"group-title");

                    logo = getAttribute(
                        line,"tvg-logo");

                } else if(!line.isEmpty() &&
                          !line.startsWith("#")) {

                    String info = (
                        name+" "+group+" "+line
                    ).toLowerCase(Locale.ROOT);

                    String type;

                    if(info.matches(
                        ".*(série|series|seriado|temporada|epis[oó]dio|dorama).*")) {

                        type = "SÉRIE";

                    } else if(info.matches(
                        ".*(filme|movie|vod|cinema|film).*") ||
                        line.matches(
                        "(?i).*\\.(mp4|mkv|avi|mov)(\\?.*)?$")) {

                        type = "FILME";

                    } else {

                        type = "TV";
                    }

                    parsed.add(new Item(
                        name,line,group,logo,type));

                    name = "Conteúdo";
                    group = "";
                    logo = "";
                }
            }
        }

        if(parsed.isEmpty()) {
            showMessage("Nenhum conteúdo encontrado.");
            return;
        }

        runOnUiThread(() -> {

            all.clear();
            live.clear();
            movies.clear();
            series.clear();

            all.addAll(parsed);

            for(Item item : all) {

                if(item.type.equals("FILME")) {
                    movies.add(item);

                } else if(item.type.equals("SÉRIE")) {
                    series.add(item);

                } else {
                    live.add(item);
                }
            }

            currentPage = "Início";
            refreshNavigation();
            showHome();

            status.setText(
                all.size()+" conteúdos carregados");

            Toast.makeText(
                this,
                "Lista organizada com sucesso!",
                Toast.LENGTH_LONG).show();
        });
    }

    private void showMessage(String message) {

        runOnUiThread(() -> {

            if(!isFinishing()) {

                status.setText(message);

                Toast.makeText(
                    this,message,
                    Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    protected void onDestroy() {

        if(player != null) {
            player.release();
            player = null;
        }

        super.onDestroy();
    }
}
