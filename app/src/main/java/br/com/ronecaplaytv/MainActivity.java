package br.com.ronecaplaytv;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class MainActivity extends Activity {
    private static final int BG = Color.rgb(12, 14, 20);
    private static final int PANEL = Color.rgb(25, 28, 38);
    private static final int RED = Color.rgb(220, 35, 55);
    private static final int WHITE = Color.WHITE;
    private static final int GRAY = Color.rgb(170, 175, 190);
    private static final String HOME = "Início";
    private static final String[] CATEGORIES = {
            "Canais ao vivo", "Filmes", "Séries", "Doramas", "Favoritos",
            "Continuar assistindo", "Histórico", "Outros"
    };

    private LinearLayout root;
    private LinearLayout content;
    private LinearLayout bottomNavigation;
    private EditText searchInput;
    private TextView status;
    private TextView sourceTitle;
    private SharedPreferences prefs;
    private ExecutorService executor;
    private ThreadPoolExecutor imageExecutor;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AtomicInteger loadGeneration = new AtomicInteger();
    private final ArrayList<M3uParser.Entry> allEntries = new ArrayList<>();
    private final ArrayList<PlaylistSource> playlists = new ArrayList<>();
    private final Set<String> favoriteIds = new HashSet<>();
    private final Set<String> pendingLogoUrls = Collections.synchronizedSet(new HashSet<String>());
    private final LruCache<String, Bitmap> logoCache =
            new LruCache<String, Bitmap>(8 * 1024 * 1024) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };

    private String currentSection = HOME;
    private String searchQuery = "";
    private String selectedGenre = "Todos";
    private String liveFilter = "Todos";
    private String currentItemId;
    private PlaylistSource selectedPlaylist;
    private boolean tvMode;
    private boolean parentalEnabled;
    private boolean parentalUnlocked;
    private boolean restoringPosition;
    private long resumePosition;
    private Dialog playerDialog;
    private ExoPlayer player;
    private PlayerView activePlayerView;

    private static final class PlaylistSource {
        final String id;
        final String label;
        final String uri;
        final boolean file;

        PlaylistSource(String id, String label, String uri, boolean file) {
            this.id = id;
            this.label = label;
            this.uri = uri;
            this.file = file;
        }
    }

    private static final class HttpStatusException extends java.io.IOException {
        final int statusCode;

        HttpStatusException(int statusCode) {
            super("HTTP " + statusCode);
            this.statusCode = statusCode;
        }
    }

    private final Runnable progressSaver = new Runnable() {
        @Override
        public void run() {
            savePlaybackProgress();
            if (player != null && player.isPlaying()) handler.postDelayed(this, 8000);
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("roneca_settings", MODE_PRIVATE);
        tvMode = prefs.getBoolean("tv_mode", false);
        parentalEnabled = prefs.getBoolean("parental_enabled", false);
        executor = Executors.newFixedThreadPool(3);
        imageExecutor = new ThreadPoolExecutor(2, 2, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(48));
        favoriteIds.addAll(prefs.getStringSet("favorites", Collections.<String>emptySet()));
        loadPlaylists();
        applyOrientation();
        createInterface();

        String selectedId = prefs.getString("selected_playlist", "");
        for (PlaylistSource source : playlists) {
            if (source.id.equals(selectedId)) selectedPlaylist = source;
        }
        updateSourceTitle();
        if (selectedPlaylist != null) {
            if (allEntries.isEmpty() || shouldAutoRefresh()) loadPlaylist(selectedPlaylist, false);
            else updateStatus(allEntries.size() + " itens disponíveis");
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout horizontal() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private void createInterface() {
        root = vertical();
        root.setBackgroundColor(BG);
        setContentView(root);

        LinearLayout header = horizontal();
        header.setPadding(dp(18), dp(10), dp(12), dp(6));
        TextView brand = text("RONECA", 23, WHITE);
        brand.setTypeface(null, Typeface.BOLD);
        header.addView(brand);
        TextView suffix = text(" PLAY TV", 23, RED);
        suffix.setTypeface(null, Typeface.BOLD);
        header.addView(suffix);
        View spacer = new View(this);
        header.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));
        header.addView(iconButton("↻", "Atualizar playlist", v -> refreshPlaylist()));
        header.addView(iconButton("☷", "Playlists", v -> showPlaylistManager()));
        header.addView(iconButton("⚙", "Configurações", v -> showSettings()));
        root.addView(header);

        LinearLayout searchBox = horizontal();
        searchBox.setBackground(background(PANEL, 13));
        searchBox.setPadding(dp(12), 0, dp(12), 0);
        searchBox.setFocusable(true);
        TextView searchIcon = text("⌕", 23, GRAY);
        searchBox.addView(searchIcon);
        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setTextColor(WHITE);
        searchInput.setHintTextColor(GRAY);
        searchInput.setHint("Buscar canais, filmes e séries");
        searchInput.setTextSize(14);
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT);
        searchInput.setBackgroundColor(Color.TRANSPARENT);
        searchBox.addView(searchInput, new LinearLayout.LayoutParams(0, dp(48), 1));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s.toString().trim();
                if (!searchQuery.isEmpty()) currentSection = "Buscar";
                else if (currentSection.equals("Buscar")) currentSection = HOME;
                refreshContent();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        searchParams.setMargins(dp(16), dp(4), dp(16), dp(7));
        root.addView(searchBox, searchParams);

        LinearLayout sourceBar = horizontal();
        sourceBar.setPadding(dp(18), 0, dp(18), dp(4));
        sourceTitle = text("Nenhuma playlist selecionada", 12, GRAY);
        sourceTitle.setMaxLines(1);
        sourceTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sourceBar.addView(sourceTitle, new LinearLayout.LayoutParams(0, dp(32), 1));
        TextView manage = text("GERENCIAR", 11, RED);
        manage.setTypeface(null, Typeface.BOLD);
        manage.setPadding(dp(10), 0, 0, 0);
        manage.setFocusable(true);
        manage.setOnClickListener(v -> showPlaylistManager());
        sourceBar.addView(manage);
        root.addView(sourceBar);

        status = text("Adicione sua playlist M3U autorizada para começar.", 12, GRAY);
        status.setPadding(dp(18), 0, dp(18), dp(8));
        root.addView(status);

        content = vertical();
        root.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        bottomNavigation = horizontal();
        bottomNavigation.setGravity(Gravity.CENTER);
        bottomNavigation.setPadding(dp(6), dp(5), dp(6), dp(5));
        bottomNavigation.setBackgroundColor(Color.rgb(17, 19, 26));
        root.addView(bottomNavigation);
        refreshContent();
    }

    private TextView iconButton(String icon, String description, View.OnClickListener listener) {
        TextView button = text(icon, 24, WHITE);
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(description);
        button.setFocusable(true);
        button.setPadding(dp(10), dp(4), dp(10), dp(4));
        button.setOnFocusChangeListener((view, focused) ->
                button.setBackground(focused ? background(PANEL, 10) : null));
        button.setOnClickListener(listener);
        return button;
    }

    private Button makeButton(String label, boolean selected) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(12);
        button.setTextColor(WHITE);
        button.setAllCaps(false);
        button.setMinHeight(dp(40));
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setBackground(background(selected ? RED : PANEL, 12));
        button.setFocusable(true);
        button.setOnFocusChangeListener((view, focused) ->
                button.setBackground(background(focused ? Color.rgb(82, 35, 45)
                        : selected ? RED : PANEL, 12)));
        return button;
    }

    private void refreshBottomNavigation() {
        bottomNavigation.removeAllViews();
        String[] labels = { HOME, "Ao vivo", "Filmes", "Séries", "Mais" };
        String[] targets = { HOME, "Canais ao vivo", "Filmes", "Séries", "Mais" };
        for (int i = 0; i < labels.length; i++) {
            String label = labels[i];
            String target = targets[i];
            Button button = makeButton(label, currentSection.equals(target)
                    || (label.equals("Mais") && isMoreSection(currentSection)));
            button.setTextSize(tvMode ? 13 : 11);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(46), 1);
            params.setMargins(dp(2), 0, dp(2), 0);
            bottomNavigation.addView(button, params);
            button.setOnClickListener(v -> {
                if (target.equals("Mais")) showMoreMenu();
                else showSection(target);
            });
        }
        if (bottomNavigation.getParent() == root) root.removeView(bottomNavigation);
        if (tvMode) root.addView(bottomNavigation, root.indexOfChild(content));
        else root.addView(bottomNavigation);
    }

    private boolean isMoreSection(String section) {
        return section.equals("Doramas") || section.equals("Favoritos")
                || section.equals("Continuar assistindo") || section.equals("Histórico")
                || section.equals("Outros");
    }

    private void showSection(String section) {
        currentSection = section;
        if (searchInput != null && !section.equals("Buscar") && searchInput.length() > 0) {
            searchInput.setText("");
        }
        selectedGenre = "Todos";
        liveFilter = "Todos";
        refreshContent();
    }

    private void refreshContent() {
        if (content == null) return;
        content.removeAllViews();
        refreshBottomNavigation();
        if (currentSection.equals(HOME)) renderHome();
        else if (currentSection.equals("Buscar")) renderSearch();
        else renderCategory(currentSection);
    }

    private void renderHome() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        LinearLayout page = vertical();
        page.setPadding(dp(18), dp(8), dp(18), dp(20));
        scroll.addView(page);

        TextView welcome = text("Seu entretenimento, do seu jeito", 22, WHITE);
        welcome.setTypeface(null, Typeface.BOLD);
        welcome.setPadding(0, dp(5), 0, dp(5));
        page.addView(welcome);
        page.addView(text("Playlists próprias. Uma experiência simples e organizada.", 13, GRAY));

        M3uParser.Entry resume = getContinueEntry();
        addSectionHeading(page, "Continue assistindo", "Ver tudo", "Continuar assistindo");
        if (resume != null) {
            LinearLayout card = horizontal();
            card.setBackground(background(PANEL, 16));
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            card.setFocusable(true);
            TextView play = text("▶", 25, RED);
            card.addView(play, new LinearLayout.LayoutParams(dp(46), dp(56)));
            LinearLayout details = vertical();
            TextView name = text(resume.name, 16, WHITE);
            name.setTypeface(null, Typeface.BOLD);
            details.addView(name);
            details.addView(text("Retomar de " + formatTime(getProgress(resume.url)), 12, GRAY));
            card.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
            card.setOnClickListener(v -> play(resume));
            page.addView(card);
        } else {
            addEmptyCard(page, "Os conteúdos reproduzidos aparecerão aqui.");
        }

        addSectionHeading(page, "Explore categorias", "Ver todas", "Mais");
        HorizontalScrollView categoryScroll = new HorizontalScrollView(this);
        categoryScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout categories = horizontal();
        for (String category : CATEGORIES) {
            Button chip = makeButton(category, false);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(44));
            params.setMargins(0, 0, dp(8), 0);
            categories.addView(chip, params);
            chip.setOnClickListener(v -> showSection(category));
        }
        categoryScroll.addView(categories);
        page.addView(categoryScroll);

        addSectionHeading(page, "Acessados recentemente", "Ver tudo", "Histórico");
        List<M3uParser.Entry> recent = getRecentEntries(8);
        if (recent.isEmpty()) addEmptyCard(page, "Carregue uma playlist para descobrir seu catálogo.");
        else for (M3uParser.Entry item : recent) page.addView(makeEntryRow(item));

        if (allEntries.isEmpty()) {
            Button addPlaylist = makeButton("ADICIONAR PLAYLIST M3U", true);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(50));
            params.setMargins(0, dp(12), 0, 0);
            page.addView(addPlaylist, params);
            addPlaylist.setOnClickListener(v -> showPlaylistManager());
            TextView rights = text("Use somente playlists e conteúdos que você tem autorização para acessar.", 11, GRAY);
            rights.setPadding(dp(2), dp(8), dp(2), 0);
            page.addView(rights);
        }
        content.addView(scroll);
    }

    private void addSectionHeading(LinearLayout parent, String label, String action, String target) {
        LinearLayout row = horizontal();
        TextView heading = text(label, 17, WHITE);
        heading.setTypeface(null, Typeface.BOLD);
        row.addView(heading, new LinearLayout.LayoutParams(0, dp(48), 1));
        TextView more = text(action, 12, RED);
        more.setGravity(Gravity.CENTER);
        more.setFocusable(true);
        more.setOnClickListener(v -> {
            if (target.equals("Mais")) showMoreMenu();
            else showSection(target);
        });
        row.addView(more);
        parent.addView(row);
    }

    private void addEmptyCard(LinearLayout parent, String message) {
        TextView empty = text(message, 13, GRAY);
        empty.setPadding(dp(14), dp(16), dp(14), dp(16));
        empty.setBackground(background(PANEL, 14));
        parent.addView(empty);
    }

    private void renderCategory(String section) {
        ArrayList<M3uParser.Entry> allItems = getSectionEntries(section);
        if (allItems == null) {
            renderHome();
            return;
        }

        TextView heading = text(section, 21, WHITE);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setPadding(dp(18), dp(5), dp(18), dp(5));
        content.addView(heading);

        if (section.equals("Canais ao vivo")) addLiveFilters();
        else if (section.equals("Filmes") || section.equals("Séries") || section.equals("Doramas")) {
            addGenreFilters(allItems);
        }

        ArrayList<M3uParser.Entry> items = new ArrayList<>();
        for (M3uParser.Entry item : allItems) {
            if (selectedGenre.equals("Todos") || item.genre.equals(selectedGenre)) items.add(item);
        }
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setCacheColorHint(Color.TRANSPARENT);
        list.setBackgroundColor(BG);
        if (items.isEmpty()) {
            content.addView(emptyMessage(section), new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            list.setAdapter(new EntryAdapter(items));
            list.setOnItemClickListener((parent, view, position, id) -> {
                if (position >= 0 && position < items.size()) play(items.get(position));
            });
            content.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        }
        updateStatus(items.size() + " conteúdos");
    }

    private View emptyMessage(String section) {
        TextView empty = text("Nenhum conteúdo nesta categoria.", 14, GRAY);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(20), dp(24), dp(20), dp(24));
        return empty;
    }

    private void addLiveFilters() {
        LinearLayout filters = horizontal();
        filters.setPadding(dp(14), dp(2), dp(14), dp(8));
        for (String filter : new String[] { "Todos", "TV ao vivo", "24 horas" }) {
            Button chip = makeButton(filter, liveFilter.equals(filter));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(38));
            params.setMargins(dp(3), 0, dp(3), 0);
            filters.addView(chip, params);
            chip.setOnClickListener(v -> {
                liveFilter = filter;
                refreshContent();
            });
        }
        content.addView(filters);
    }

    private void addGenreFilters(List<M3uParser.Entry> items) {
        ArrayList<String> genres = new ArrayList<>();
        genres.add("Todos");
        for (M3uParser.Entry item : items) {
            if (!item.genre.isEmpty() && !genres.contains(item.genre)) genres.add(item.genre);
        }
        if (genres.size() == 1) return;
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = horizontal();
        row.setPadding(dp(14), dp(2), dp(14), dp(8));
        for (String genre : genres) {
            Button chip = makeButton(genre, selectedGenre.equals(genre));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(38));
            params.setMargins(dp(3), 0, dp(3), 0);
            row.addView(chip, params);
            chip.setOnClickListener(v -> {
                selectedGenre = genre;
                refreshContent();
            });
        }
        scroll.addView(row);
        content.addView(scroll);
    }

    private ArrayList<M3uParser.Entry> getSectionEntries(String section) {
        ArrayList<M3uParser.Entry> result = new ArrayList<>();
        for (M3uParser.Entry item : allEntries) {
            boolean include;
            if (section.equals("Canais ao vivo")) {
                include = item.type == M3uParser.Type.LIVE
                        && (liveFilter.equals("Todos")
                        || (liveFilter.equals("24 horas") && item.twentyFourHours)
                        || (liveFilter.equals("TV ao vivo") && !item.twentyFourHours));
            } else if (section.equals("Filmes")) {
                include = item.type == M3uParser.Type.MOVIE;
            } else if (section.equals("Séries")) {
                include = item.type == M3uParser.Type.SERIES && !isDorama(item);
            } else if (section.equals("Doramas")) {
                include = item.type == M3uParser.Type.SERIES && isDorama(item);
            } else if (section.equals("Outros")) {
                include = item.type == M3uParser.Type.OTHER;
            } else if (section.equals("Favoritos")) {
                include = favoriteIds.contains(item.stableId());
            } else if (section.equals("Continuar assistindo")) {
                include = getProgress(item.url) > 0;
            } else if (section.equals("Histórico")) {
                include = getHistory().contains(item.url);
            } else {
                return null;
            }
            if (include) result.add(item);
        }
        if (section.equals("Continuar assistindo")) {
            Collections.sort(result, new Comparator<M3uParser.Entry>() {
                @Override
                public int compare(M3uParser.Entry left, M3uParser.Entry right) {
                    return Long.compare(getProgress(right.url), getProgress(left.url));
                }
            });
        } else if (section.equals("Histórico")) {
            List<String> history = getHistory();
            Collections.sort(result, new Comparator<M3uParser.Entry>() {
                @Override
                public int compare(M3uParser.Entry left, M3uParser.Entry right) {
                    return Integer.compare(history.indexOf(left.url), history.indexOf(right.url));
                }
            });
        }
        return result;
    }

    private boolean isDorama(M3uParser.Entry item) {
        return (item.group + " " + item.name).toLowerCase(Locale.ROOT).contains("dorama");
    }

    private void renderSearch() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = vertical();
        page.setPadding(dp(18), dp(5), dp(18), dp(18));
        scroll.addView(page);
        String query = searchQuery.toLowerCase(Locale.ROOT);
        if (query.isEmpty()) {
            page.addView(text("Digite para pesquisar no catálogo.", 14, GRAY));
        } else {
            int total = 0;
            for (String category : new String[] { "Canais ao vivo", "Filmes", "Séries", "Doramas", "Outros" }) {
                ArrayList<M3uParser.Entry> matches = new ArrayList<>();
                for (M3uParser.Entry item : allEntries) {
                    if (matchesCategory(item, category) && matchesQuery(item, query)
                            && (!parentalEnabled || parentalUnlocked || !isAdult(item))) {
                        matches.add(item);
                        if (matches.size() >= 30) break;
                    }
                }
                if (!matches.isEmpty()) {
                    TextView heading = text(category + "  ·  " + matches.size(), 17, WHITE);
                    heading.setTypeface(null, Typeface.BOLD);
                    heading.setPadding(0, dp(9), 0, dp(4));
                    page.addView(heading);
                    for (M3uParser.Entry item : matches) {
                        page.addView(makeEntryRow(item));
                        total++;
                    }
                }
            }
            if (total == 0) page.addView(text("Nenhum resultado encontrado.", 14, GRAY));
        }
        content.addView(scroll);
    }

    private boolean matchesCategory(M3uParser.Entry item, String category) {
        if (category.equals("Canais ao vivo")) return item.type == M3uParser.Type.LIVE;
        if (category.equals("Filmes")) return item.type == M3uParser.Type.MOVIE;
        if (category.equals("Séries")) return item.type == M3uParser.Type.SERIES && !isDorama(item);
        if (category.equals("Doramas")) return item.type == M3uParser.Type.SERIES && isDorama(item);
        return item.type == M3uParser.Type.OTHER;
    }

    private boolean matchesQuery(M3uParser.Entry item, String query) {
        return (item.name + " " + item.group + " " + item.tvgName + " " + item.genre)
                .toLowerCase(Locale.ROOT).contains(query);
    }

    private View makeEntryRow(M3uParser.Entry item) {
        EntryRow row = new EntryRow();
        row.bind(item);
        LinearLayout.LayoutParams outer = new LinearLayout.LayoutParams(-1, -2);
        outer.setMargins(dp(14), dp(4), dp(14), dp(4));
        row.setLayoutParams(outer);
        return row;
    }

    private void loadLogo(String address, ImageView image, TextView placeholder) {
        Bitmap cached = logoCache.get(address);
        if (cached != null) {
            image.setImageBitmap(cached);
            placeholder.setVisibility(View.GONE);
            return;
        }
        if (!pendingLogoUrls.add(address)) return;
        image.setTag(address);
        try {
            imageExecutor.execute(() -> {
            HttpURLConnection connection = null;
            Bitmap bitmap = null;
            try {
                connection = (HttpURLConnection) new URL(address).openConnection();
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(7000);
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("User-Agent", "RonecaPlayTV/1.0");
                try (InputStream input = new BufferedInputStream(connection.getInputStream())) {
                    bitmap = BitmapFactory.decodeStream(input);
                }
            } catch (Exception ignored) {
                // A missing remote artwork should not interrupt playlist browsing.
            } finally {
                if (connection != null) connection.disconnect();
                pendingLogoUrls.remove(address);
            }
            if (bitmap != null) {
                logoCache.put(address, bitmap);
                Bitmap result = bitmap;
                runOnUiThread(() -> {
                    if (address.equals(image.getTag())) {
                        image.setImageBitmap(result);
                        placeholder.setVisibility(View.GONE);
                    }
                });
            }
            });
        } catch (RejectedExecutionException ignored) {
            pendingLogoUrls.remove(address);
        }
    }

    private String categoryName(M3uParser.Type type) {
        if (type == M3uParser.Type.LIVE) return "Canal ao vivo";
        if (type == M3uParser.Type.MOVIE) return "Filme";
        if (type == M3uParser.Type.SERIES) return "Série";
        return "Outros";
    }

    private String appendText(String first, String second) {
        return first == null || first.isEmpty() ? second : first + "  ·  " + second;
    }

    private void toggleFavorite(M3uParser.Entry item) {
        if (!favoriteIds.add(item.stableId())) favoriteIds.remove(item.stableId());
        prefs.edit().putStringSet("favorites", new HashSet<>(favoriteIds)).apply();
        refreshContent();
    }

    private void showMoreMenu() {
        new AlertDialog.Builder(this)
                .setTitle("Minha biblioteca")
                .setItems(new String[] { "Doramas", "Favoritos", "Continuar assistindo", "Histórico", "Outros" },
                        (dialog, which) -> showSection(new String[] {
                                "Doramas", "Favoritos", "Continuar assistindo", "Histórico", "Outros"
                        }[which]))
                .show();
    }

    private void showPlaylistManager() {
        LinearLayout panel = vertical();
        panel.setPadding(dp(18), dp(10), dp(18), dp(8));
        TextView note = text("Adicione fontes M3U autorizadas. URLs e arquivos podem ser salvos para atualizar depois.", 13, GRAY);
        note.setPadding(0, 0, 0, dp(12));
        panel.addView(note);
        if (playlists.isEmpty()) {
            TextView empty = text("Nenhuma playlist salva.", 14, WHITE);
            empty.setPadding(0, dp(7), 0, dp(12));
            panel.addView(empty);
        }
        for (PlaylistSource source : new ArrayList<>(playlists)) {
            LinearLayout row = horizontal();
            TextView label = text((selectedPlaylist != null && source.id.equals(selectedPlaylist.id) ? "●  " : "○  ")
                    + source.label, 14, WHITE);
            label.setMaxLines(2);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(label, new LinearLayout.LayoutParams(0, dp(46), 1));
            Button use = makeButton("Abrir", true);
            row.addView(use);
            use.setOnClickListener(v -> {
                loadPlaylist(source, true);
                ((Dialog) panel.getTag()).dismiss();
            });
            Button delete = makeButton("×", false);
            row.addView(delete);
            delete.setOnClickListener(v -> {
                new AlertDialog.Builder(this).setMessage("Remover esta playlist salva?")
                        .setNegativeButton("Cancelar", null)
                        .setPositiveButton("Remover", (dialog, which) -> {
                            removePlaylist(source);
                            ((Dialog) panel.getTag()).dismiss();
                            showPlaylistManager();
                        })
                        .show();
            });
            panel.addView(row);
        }
        LinearLayout actions = horizontal();
        Button addUrl = makeButton("Adicionar URL", true);
        Button addFile = makeButton("Abrir arquivo", false);
        actions.addView(addUrl, new LinearLayout.LayoutParams(0, dp(48), 1));
        actions.addView(addFile, new LinearLayout.LayoutParams(0, dp(48), 1));
        panel.addView(actions);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Suas playlists")
                .setView(panel).setNegativeButton("Fechar", null).create();
        panel.setTag(dialog);
        addUrl.setOnClickListener(v -> {
            dialog.dismiss();
            promptPlaylistUrl();
        });
        addFile.setOnClickListener(v -> {
            dialog.dismiss();
            openFile();
        });
        dialog.show();
    }

    private void promptPlaylistUrl() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("https://exemplo.com/lista.m3u");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this).setTitle("Adicionar playlist por URL")
                .setMessage("Informe o endereço da sua playlist M3U.")
                .setView(input).setNegativeButton("Cancelar", null)
                .setPositiveButton("Carregar", (dialog, which) -> {
                    String address = input.getText().toString().trim();
                    if (!address.startsWith("http://") && !address.startsWith("https://")) {
                        Toast.makeText(this, "Informe uma URL HTTP ou HTTPS válida.", Toast.LENGTH_LONG).show();
                    } else {
                        PlaylistSource source = new PlaylistSource("url:" + address,
                                sourceLabel(address), address, false);
                        savePlaylist(source);
                        loadPlaylist(source, true);
                    }
                }).show();
    }

    private void removePlaylist(PlaylistSource source) {
        for (int i = playlists.size() - 1; i >= 0; i--) {
            if (playlists.get(i).id.equals(source.id)) playlists.remove(i);
        }
        savePlaylists();
        if (selectedPlaylist != null && selectedPlaylist.id.equals(source.id)) {
            allEntries.clear();
            refreshContent();
            selectedPlaylist = playlists.isEmpty() ? null : playlists.get(0);
            prefs.edit().putString("selected_playlist",
                    selectedPlaylist == null ? "" : selectedPlaylist.id).apply();
            if (selectedPlaylist == null) {
                allEntries.clear();
                refreshContent();
            } else {
                loadPlaylist(selectedPlaylist, true);
            }
        }
        updateSourceTitle();
    }

    private void openFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, 100);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 100 && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // Some document providers do not offer persistent grants.
            }
            String label = uri.getLastPathSegment();
            if (label == null || label.isEmpty()) label = "Playlist local";
            PlaylistSource source = new PlaylistSource("file:" + uri, label, uri.toString(), true);
            savePlaylist(source);
            loadPlaylist(source, true);
        }
    }

    private void refreshPlaylist() {
        if (selectedPlaylist == null) {
            showPlaylistManager();
            return;
        }
        loadPlaylist(selectedPlaylist, true);
    }

    private void loadPlaylist(PlaylistSource source, boolean showLoading) {
        if (source == null || executor == null) return;
        int generation = loadGeneration.incrementAndGet();
        if (showLoading) updateStatus("Carregando playlist...");
        updateSourceTitle();
        executor.execute(() -> {
            List<M3uParser.Entry> parsed = null;
            String failure = null;
            if (source.file) {
                try (InputStream input = getContentResolver().openInputStream(Uri.parse(source.uri));
                     InputStreamReader reader = new InputStreamReader(requireStream(input), StandardCharsets.UTF_8)) {
                    parsed = M3uParser.parse(reader);
                } catch (java.io.IOException | SecurityException e) {
                    failure = "Não foi possível ler o arquivo: " + safeMessage(e);
                }
            } else {
                try {
                    parsed = fetchPlaylist(source.uri);
                } catch (java.io.IOException e) {
                    if (e instanceof HttpStatusException) {
                        failure = httpMessage(((HttpStatusException) e).statusCode);
                    } else {
                        failure = "Falha ao carregar a playlist: " + safeMessage(e);
                    }
                }
            }
            final List<M3uParser.Entry> result = parsed;
            final String error = failure;
            runOnUiThread(() -> {
                if (generation != loadGeneration.get()) return;
                if (error != null) {
                    updateStatus(error);
                    return;
                }
                if (result == null || result.isEmpty()) {
                    updateStatus("A playlist foi lida, mas nenhum item M3U válido foi encontrado.");
                    return;
                }
                allEntries.clear();
                allEntries.addAll(result);
                savePlaylist(source);
                selectedPlaylist = source;
                prefs.edit().putString("selected_playlist", source.id)
                        .putLong("last_refresh_" + source.id, System.currentTimeMillis()).apply();
                if (!source.file) prefs.edit().putString("playlist_url", source.uri).apply();
                updateSourceTitle();
                updateStatus("Playlist carregada: " + allEntries.size() + " conteúdos.");
                refreshContent();
            });
        });
    }

    private List<M3uParser.Entry> fetchPlaylist(String address) throws java.io.IOException {
        java.io.IOException lastError = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(address).openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(45000);
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("User-Agent", "RonecaPlayTV/1.0 (Android)");
                connection.setRequestProperty("Accept", "*/*");
                int responseCode = connection.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    try (InputStream input = connection.getInputStream();
                         InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                        return M3uParser.parse(reader);
                    }
                }
                HttpStatusException statusError = new HttpStatusException(responseCode);
                if (responseCode < 500 && responseCode != 408 && responseCode != 429) {
                    throw statusError;
                }
                lastError = statusError;
            } catch (java.io.IOException e) {
                if (e instanceof HttpStatusException
                        && ((HttpStatusException) e).statusCode < 500
                        && ((HttpStatusException) e).statusCode != 408
                        && ((HttpStatusException) e).statusCode != 429) {
                    throw e;
                }
                lastError = e;
            } finally {
                if (connection != null) connection.disconnect();
            }
            if (attempt == 0) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new java.io.IOException("Carregamento interrompido.", e);
                }
            }
        }
        if (lastError instanceof HttpStatusException) throw lastError;
        throw new java.io.IOException("Não foi possível acessar a playlist: "
                + (lastError == null ? "erro de rede desconhecido." : safeMessage(lastError)));
    }

    private String httpMessage(int code) {
        if (code == 522) {
            return "Erro HTTP 522: o servidor externo não respondeu a tempo. O aplicativo não controla esse servidor; tente novamente mais tarde ou contate o provedor da playlist.";
        }
        if (code == 401 || code == 403) return "Acesso negado (HTTP " + code + "). Verifique a autorização e o endereço da playlist.";
        if (code == 404) return "Playlist não encontrada (HTTP 404). Confira o endereço informado.";
        if (code == 429) return "Muitas tentativas (HTTP 429). Aguarde um pouco antes de atualizar novamente.";
        return "O servidor respondeu com HTTP " + code + ". Verifique a URL e tente novamente.";
    }

    private String safeMessage(Exception error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) return error.getClass().getSimpleName();
        return message;
    }

    private InputStream requireStream(InputStream input) throws java.io.IOException {
        if (input == null) throw new java.io.IOException("O arquivo não pôde ser aberto.");
        return input;
    }

    private void loadPlaylists() {
        playlists.clear();
        try {
            JSONArray saved = new JSONArray(prefs.getString("playlists", "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject object = saved.getJSONObject(i);
                playlists.add(new PlaylistSource(object.getString("id"), object.getString("label"),
                        object.getString("uri"), object.getBoolean("file")));
            }
        } catch (org.json.JSONException error) {
            android.util.Log.e("RonecaPlayTV", "Saved playlist list is invalid.", error);
        }
        if (playlists.isEmpty()) {
            String legacyUrl = prefs.getString("playlist_url", "").trim();
            if (legacyUrl.startsWith("http://") || legacyUrl.startsWith("https://")) {
                PlaylistSource legacy = new PlaylistSource("url:" + legacyUrl,
                        sourceLabel(legacyUrl), legacyUrl, false);
                playlists.add(legacy);
                savePlaylists();
                prefs.edit().putString("selected_playlist", legacy.id).apply();
            }
        }
    }

    private void savePlaylist(PlaylistSource source) {
        for (int i = 0; i < playlists.size(); i++) {
            if (playlists.get(i).id.equals(source.id)) {
                playlists.set(i, source);
                savePlaylists();
                return;
            }
        }
        playlists.add(source);
        savePlaylists();
    }

    private void savePlaylists() {
        JSONArray array = new JSONArray();
        for (PlaylistSource source : playlists) {
            JSONObject object = new JSONObject();
            try {
                object.put("id", source.id);
                object.put("label", source.label);
                object.put("uri", source.uri);
                object.put("file", source.file);
                array.put(object);
            } catch (org.json.JSONException error) {
                android.util.Log.e("RonecaPlayTV", "Unable to save playlist settings.", error);
                return;
            }
        }
        prefs.edit().putString("playlists", array.toString()).apply();
    }

    private void updateSourceTitle() {
        if (sourceTitle != null) {
            sourceTitle.setText(selectedPlaylist == null
                    ? "Nenhuma playlist selecionada" : selectedPlaylist.label);
        }
    }

    private String sourceLabel(String address) {
        try {
            String host = new URL(address).getHost();
            return host.isEmpty() ? "Playlist por URL" : host;
        } catch (java.net.MalformedURLException error) {
            return "Playlist por URL";
        }
    }

    private boolean shouldAutoRefresh() {
        if (!prefs.getBoolean("auto_refresh", false) || selectedPlaylist == null) return false;
        long last = prefs.getLong("last_refresh_" + selectedPlaylist.id, 0L);
        return last > 0 && System.currentTimeMillis() - last > 24L * 60 * 60 * 1000;
    }

    private void updateStatus(String message) {
        if (status != null) status.setText(message);
    }

    private void play(M3uParser.Entry item) {
        if (parentalEnabled && !parentalUnlocked && isAdult(item)) {
            promptParentalPin(item);
            return;
        }
        try {
            closePlayer();
            currentItemId = item.url;
            resumePosition = getProgress(item.url);
            restoringPosition = resumePosition > 0;
            player = new ExoPlayer.Builder(this).build();
            player.addListener(new Player.Listener() {
                @Override
                public void onPlaybackStateChanged(int playbackState) {
                    if (playbackState == Player.STATE_READY && restoringPosition) {
                        long duration = player.getDuration();
                        if (duration <= 0 || resumePosition < duration - 15000) {
                            player.seekTo(resumePosition);
                        }
                        restoringPosition = false;
                    }
                    if (playbackState == Player.STATE_READY) {
                        updateStatus("Reproduzindo: " + item.name);
                        handler.removeCallbacks(progressSaver);
                        handler.postDelayed(progressSaver, 8000);
                    } else if (playbackState == Player.STATE_ENDED) {
                        saveProgress(item.url, 0L);
                        handler.removeCallbacks(progressSaver);
                    }
                }

                @Override
                public void onPlayerError(PlaybackException error) {
                    updateStatus("Falha na reprodução: " + playbackMessage(error));
                    Toast.makeText(MainActivity.this,
                            "Não foi possível reproduzir este conteúdo: " + playbackMessage(error),
                            Toast.LENGTH_LONG).show();
                }

                @Override
                public void onIsPlayingChanged(boolean isPlaying) {
                    if (isPlaying) {
                        handler.removeCallbacks(progressSaver);
                        handler.postDelayed(progressSaver, 8000);
                    } else {
                        savePlaybackProgress();
                        handler.removeCallbacks(progressSaver);
                    }
                }
            });
            player.setMediaItem(MediaItem.fromUri(item.url));
            player.prepare();
            player.play();
            addToHistory(item.url);
            showPlayerDialog(item);
            parentalUnlocked = false;
        } catch (Exception e) {
            updateStatus("Não foi possível iniciar a reprodução: " + safeMessage(e));
        }
    }

    private void showPlayerDialog(M3uParser.Entry item) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        PlayerView view = new PlayerView(this);
        view.setUseController(true);
        view.setControllerAutoShow(true);
        view.setPlayer(player);
        activePlayerView = view;
        frame.addView(view, new FrameLayout.LayoutParams(-1, -1));
        TextView close = text("‹", 32, WHITE);
        close.setGravity(Gravity.CENTER);
        close.setBackground(background(Color.argb(150, 15, 17, 24), 30));
        close.setFocusable(true);
        close.setContentDescription("Fechar player");
        FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(dp(48), dp(48),
                Gravity.TOP | Gravity.START);
        closeParams.setMargins(dp(12), dp(12), 0, 0);
        frame.addView(close, closeParams);
        close.setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(frame);
        dialog.setOnDismissListener(ignored -> {
            savePlaybackProgress();
            handler.removeCallbacks(progressSaver);
            if (player != null) player.pause();
            if (activePlayerView != null) activePlayerView.setPlayer(null);
            activePlayerView = null;
            playerDialog = null;
            updateStatus("Reprodução pausada: " + item.name);
        });
        playerDialog = dialog;
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            window.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        updateStatus("Reproduzindo: " + item.name);
    }

    private String playbackMessage(PlaybackException error) {
        if (error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                || error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) {
            return "verifique sua conexão e a disponibilidade do servidor.";
        }
        if (error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                || error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED) {
            return "formato de mídia inválido ou não compatível.";
        }
        return error.getMessage() == null ? "formato ou endereço não suportado." : error.getMessage();
    }

    private void closePlayer() {
        if (playerDialog != null) {
            Dialog dialog = playerDialog;
            playerDialog = null;
            dialog.dismiss();
        }
        if (player != null) {
            savePlaybackProgress();
            player.release();
            player = null;
        }
        handler.removeCallbacks(progressSaver);
    }

    private void savePlaybackProgress() {
        if (player != null && currentItemId != null && player.getCurrentPosition() > 0) {
            saveProgress(currentItemId, player.getCurrentPosition());
        }
    }

    private void saveProgress(String id, long position) {
        try {
            JSONObject progress = new JSONObject(prefs.getString("progress", "{}"));
            if (position <= 0) progress.remove(id);
            else progress.put(id, position);
            prefs.edit().putString("progress", progress.toString()).apply();
        } catch (org.json.JSONException e) {
            updateStatus("Não foi possível salvar o progresso de reprodução.");
        }
    }

    private long getProgress(String id) {
        try {
            return new JSONObject(prefs.getString("progress", "{}")).optLong(id, 0);
        } catch (org.json.JSONException error) {
            android.util.Log.e("RonecaPlayTV", "Saved playback progress is invalid.", error);
            return 0;
        }
    }

    private String formatTime(long milliseconds) {
        long totalSeconds = Math.max(0, milliseconds / 1000);
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return hours > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.ROOT, "%d:%02d", minutes, seconds);
    }

    private void addToHistory(String id) {
        ArrayList<String> history = new ArrayList<>(getHistory());
        history.remove(id);
        history.add(0, id);
        while (history.size() > 300) history.remove(history.size() - 1);
        prefs.edit().putString("history", new JSONArray(history).toString()).apply();
    }

    private List<String> getHistory() {
        ArrayList<String> history = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(prefs.getString("history", "[]"));
            for (int i = 0; i < saved.length(); i++) history.add(saved.getString(i));
        } catch (org.json.JSONException error) {
            android.util.Log.e("RonecaPlayTV", "Saved playback history is invalid.", error);
        }
        return history;
    }

    private M3uParser.Entry getContinueEntry() {
        for (String id : getHistory()) {
            if (getProgress(id) <= 0) continue;
            for (M3uParser.Entry item : allEntries) if (item.url.equals(id)) return item;
        }
        return null;
    }

    private List<M3uParser.Entry> getRecentEntries(int limit) {
        ArrayList<M3uParser.Entry> result = new ArrayList<>();
        for (String id : getHistory()) {
            for (M3uParser.Entry item : allEntries) {
                if (item.url.equals(id)) {
                    result.add(item);
                    break;
                }
            }
            if (result.size() >= limit) break;
        }
        return result;
    }

    private boolean isAdult(M3uParser.Entry item) {
        String text = (item.name + " " + item.group).toLowerCase(Locale.ROOT);
        return text.matches("(?s).*(adult|xxx|18\\+|adultos|er[oó]tico|porn[oô]).*");
    }

    private void promptParentalPin(M3uParser.Entry item) {
        EditText pin = new EditText(this);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setHint("PIN parental");
        new AlertDialog.Builder(this).setTitle("Conteúdo protegido")
                .setMessage("Digite o PIN para acessar este conteúdo.")
                .setView(pin).setNegativeButton("Cancelar", null)
                .setPositiveButton("Desbloquear", (dialog, which) -> {
                    if (pin.getText().toString().equals(prefs.getString("parental_pin", ""))) {
                        parentalUnlocked = true;
                        play(item);
                    } else {
                        Toast.makeText(this, "PIN incorreto.", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    private void showSettings() {
        LinearLayout panel = vertical();
        panel.setPadding(dp(20), dp(12), dp(20), dp(8));
        Switch tvSwitch = new Switch(this);
        tvSwitch.setText("Modo TV (paisagem e controles ampliados)");
        tvSwitch.setTextColor(WHITE);
        tvSwitch.setChecked(tvMode);
        panel.addView(tvSwitch);
        Switch autoSwitch = new Switch(this);
        autoSwitch.setText("Atualizar playlist automaticamente (a cada 24 h)");
        autoSwitch.setTextColor(WHITE);
        autoSwitch.setChecked(prefs.getBoolean("auto_refresh", false));
        panel.addView(autoSwitch);
        Switch parentalSwitch = new Switch(this);
        parentalSwitch.setText("Proteção parental por PIN");
        parentalSwitch.setTextColor(WHITE);
        parentalSwitch.setChecked(parentalEnabled);
        panel.addView(parentalSwitch);

        TextView note = text("Os controles de áudio e legendas são exibidos quando disponíveis na transmissão.", 12, GRAY);
        note.setPadding(0, dp(10), 0, dp(10));
        panel.addView(note);
        Button clear = makeButton("Limpar cache de imagens e histórico", false);
        panel.addView(clear);
        Button about = makeButton("Sobre e uso responsável", false);
        panel.addView(about);

        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Configurações")
                .setView(panel).setPositiveButton("Fechar", null).create();
        tvSwitch.setOnCheckedChangeListener((button, checked) -> {
            tvMode = checked;
            prefs.edit().putBoolean("tv_mode", checked).apply();
            applyOrientation();
            refreshBottomNavigation();
        });
        autoSwitch.setOnCheckedChangeListener((button, checked) ->
                prefs.edit().putBoolean("auto_refresh", checked).apply());
        parentalSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (checked) promptSetPin(parentalSwitch);
            else {
                parentalEnabled = false;
                parentalUnlocked = false;
                prefs.edit().putBoolean("parental_enabled", false).apply();
            }
        });
        clear.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setMessage("Limpar o cache de imagens e todo o histórico/progresso?")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Limpar", (d, which) -> {
                    logoCache.evictAll();
                    prefs.edit().remove("history").remove("progress").apply();
                    refreshContent();
                    Toast.makeText(this, "Cache e histórico limpos.", Toast.LENGTH_SHORT).show();
                }).show());
        about.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("RonecaPlayTV")
                .setMessage("O RonecaPlayTV é apenas um player. Você deve fornecer suas próprias playlists e possuir autorização para acessar o conteúdo.")
                .setPositiveButton("OK", null).show());
        dialog.show();
    }

    private void promptSetPin(Switch parentalSwitch) {
        EditText pin = new EditText(this);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setHint("Crie um PIN com pelo menos 4 dígitos");
        new AlertDialog.Builder(this).setTitle("Definir PIN parental")
                .setView(pin).setNegativeButton("Cancelar", (dialog, which) -> {
                    parentalSwitch.setChecked(false);
                    parentalEnabled = false;
                }).setPositiveButton("Salvar", (dialog, which) -> {
                    String value = pin.getText().toString();
                    if (value.length() < 4) {
                        parentalSwitch.setChecked(false);
                        Toast.makeText(this, "O PIN deve ter pelo menos 4 dígitos.", Toast.LENGTH_LONG).show();
                    } else {
                        parentalEnabled = true;
                        parentalUnlocked = false;
                        prefs.edit().putString("parental_pin", value)
                                .putBoolean("parental_enabled", true).apply();
                    }
                }).show();
    }

    private void applyOrientation() {
        setRequestedOrientation(tvMode
                ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (hasResumed && selectedPlaylist != null && shouldAutoRefresh()) {
            loadPlaylist(selectedPlaylist, false);
        }
        hasResumed = true;
    }

    @Override
    protected void onPause() {
        savePlaybackProgress();
        if (player != null) player.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(progressSaver);
        if (playerDialog != null) playerDialog.dismiss();
        if (player != null) {
            player.release();
            player = null;
        }
        if (executor != null) executor.shutdownNow();
        if (imageExecutor != null) imageExecutor.shutdownNow();
        super.onDestroy();
    }

    private final class EntryAdapter extends BaseAdapter {
        private final List<M3uParser.Entry> items;

        EntryAdapter(List<M3uParser.Entry> items) {
            this.items = items;
        }

        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int position) { return items.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int position, View convertView, android.view.ViewGroup parent) {
            EntryRow row;
            if (convertView instanceof EntryRow) row = (EntryRow) convertView;
            else row = new EntryRow();
            row.bind(items.get(position));
            return row;
        }
    }

    private boolean hasResumed;

    private final class EntryRow extends LinearLayout {
        private final ImageView image;
        private final TextView placeholder;
        private final TextView title;
        private final TextView meta;
        private final TextView favorite;
        private M3uParser.Entry boundEntry;

        EntryRow() {
            super(MainActivity.this);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(dp(86));
            setPadding(dp(10), dp(8), dp(12), dp(8));
            setBackground(background(PANEL, 14));
            setFocusable(true);
            setOnFocusChangeListener((view, focused) ->
                    setBackground(background(focused ? Color.rgb(43, 37, 46) : PANEL, 14)));

            FrameLayout artwork = new FrameLayout(MainActivity.this);
            artwork.setBackground(background(Color.rgb(38, 41, 52), 10));
            image = new ImageView(MainActivity.this);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            artwork.addView(image, new FrameLayout.LayoutParams(-1, -1));
            placeholder = text("▶", 22, RED);
            placeholder.setGravity(Gravity.CENTER);
            artwork.addView(placeholder, new FrameLayout.LayoutParams(-1, -1));
            addView(artwork, new LinearLayout.LayoutParams(dp(66), dp(68)));

            LinearLayout details = vertical();
            details.setPadding(dp(11), 0, dp(5), 0);
            title = text("", 14, WHITE);
            title.setTypeface(null, Typeface.BOLD);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            details.addView(title);
            meta = text("", 11, GRAY);
            meta.setMaxLines(1);
            meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            details.addView(meta);
            addView(details, new LinearLayout.LayoutParams(0, -2, 1));

            favorite = text("♡", 24, GRAY);
            favorite.setGravity(Gravity.CENTER);
            favorite.setContentDescription("Alternar favorito");
            favorite.setFocusable(true);
            addView(favorite, new LinearLayout.LayoutParams(dp(42), dp(52)));
        }

        void bind(M3uParser.Entry item) {
            boundEntry = item;
            title.setText(item.name);
            String subtitle = item.group;
            if (item.type == M3uParser.Type.SERIES && item.season > 0 && item.episode > 0) {
                subtitle = appendText(subtitle,
                        String.format(Locale.ROOT, "T%02d · E%02d", item.season, item.episode));
            } else if (item.type == M3uParser.Type.SERIES && item.season > 0) {
                subtitle = appendText(subtitle, String.format(Locale.ROOT, "Temporada %02d", item.season));
            } else if (item.type == M3uParser.Type.SERIES && item.episode > 0) {
                subtitle = appendText(subtitle, String.format(Locale.ROOT, "E%02d", item.episode));
            }
            if (item.twentyFourHours) subtitle = appendText(subtitle, "24 horas");
            if (!item.genre.isEmpty()) subtitle = appendText(subtitle, item.genre);
            meta.setText(subtitle.isEmpty() ? categoryName(item.type) : subtitle);
            favorite.setText(favoriteIds.contains(item.stableId()) ? "♥" : "♡");
            favorite.setTextColor(favoriteIds.contains(item.stableId()) ? RED : GRAY);
            image.setImageBitmap(null);
            image.setTag(null);
            placeholder.setVisibility(View.VISIBLE);
            image.setContentDescription(item.name);
            if (!item.logo.isEmpty()) loadLogo(item.logo, image, placeholder);
            setOnClickListener(v -> play(boundEntry));
            favorite.setOnClickListener(v -> toggleFavorite(boundEntry));
        }
    }
}
