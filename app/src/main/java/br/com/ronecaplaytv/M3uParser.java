package br.com.ronecaplaytv;

import java.net.URLDecoder;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class M3uParser {
    enum Type { LIVE, MOVIE, SERIES, OTHER }

    static final class Entry {
        final String name;
        final String url;
        final String group;
        final String logo;
        final String tvgName;
        final String genre;
        final Type type;
        final int season;
        final int episode;
        final boolean twentyFourHours;

        Entry(String name, String url, String group, String logo, String tvgName,
              String genre, Type type, int season, int episode, boolean twentyFourHours) {
            this.name = name;
            this.url = url;
            this.group = group;
            this.logo = logo;
            this.tvgName = tvgName;
            this.genre = genre;
            this.type = type;
            this.season = season;
            this.episode = episode;
            this.twentyFourHours = twentyFourHours;
        }

        String stableId() {
            return url;
        }
    }

    private static final Pattern ATTRIBUTE = Pattern.compile(
            "([\\w-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");
    private static final Pattern SEASON_EPISODE = Pattern.compile(
            "(?i)(?:\\bS(\\d{1,2})\\s*E(\\d{1,3})\\b|\\b(\\d{1,2})\\s*[xX]\\s*(\\d{1,3})\\b|temporada\\s*(\\d{1,2}).*?epis[oó]dio\\s*(\\d{1,3})|season\\s*(\\d{1,2}).*?episode\\s*(\\d{1,3})|(?:episode|epis[oó]dio)\\s*(\\d{1,3}))");
    private static final Pattern EPISODE_SUFFIX = Pattern.compile(
            "(?i)\\s*(?:S\\d{1,2}\\s*E\\d{1,3}|\\d{1,2}\\s*[xX]\\s*\\d{1,3}|temporada\\s*\\d{1,2}.*|season\\s*\\d{1,2}.*|epis[oó]dio\\s*\\d{1,3}|episode\\s*\\d{1,3})$");
    private static final Pattern GENRE = Pattern.compile(
            "(?i)\\b(action|a[cç][aã]o|adventure|aventura|animation|anima[cç][aã]o|biography|biografia|comedy|com[eé]dia|crime|documentary|document[aá]rio|drama|family|fam[ií]lia|fantasy|fantasia|history|hist[oó]ria|horror|terror|music|m[uú]sica|mystery|mist[eé]rio|romance|sci[ -]?fi|fic[cç][aã]o cient[ií]fica|sports?|esportes?|thriller|war|guerra|western|infantil|kids)\\b");

    private M3uParser() {}

    static List<Entry> parse(String text) {
        if (text == null || text.trim().isEmpty()) return Collections.emptyList();
        try {
            return parse(new StringReader(text));
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static List<Entry> parse(Reader input) throws IOException {
        ArrayList<Entry> entries = new ArrayList<>();
        String name = null;
        String group = "";
        String logo = "";
        String tvgName = "";

        BufferedReader reader = input instanceof BufferedReader
                ? (BufferedReader) input : new BufferedReader(input);
        String raw;
        while ((raw = reader.readLine()) != null) {
            String line = raw.trim();
            if (line.startsWith("#EXTINF")) {
                MapAttributes attrs = attributes(line);
                int comma = line.lastIndexOf(',');
                String displayName = comma >= 0 ? line.substring(comma + 1).trim() : "";
                tvgName = attrs.get("tvg-name");
                name = !displayName.isEmpty() ? displayName : !tvgName.isEmpty() ? tvgName : "Sem título";
                group = attrs.get("group-title");
                logo = attrs.get("tvg-logo");
            } else if (line.startsWith("#EXTGRP:")) {
                group = line.substring(8).trim();
            } else if (!line.isEmpty() && !line.startsWith("#") && name != null) {
                entries.add(createEntry(name, line, group, logo, tvgName));
                name = null;
                group = "";
                logo = "";
                tvgName = "";
            }
        }

        Collections.sort(entries, new Comparator<Entry>() {
            @Override
            public int compare(Entry left, Entry right) {
                int byType = Integer.compare(left.type.ordinal(), right.type.ordinal());
                if (byType != 0) return byType;
                String leftTitle = left.type == Type.SERIES ? seriesTitle(left.name) : left.name;
                String rightTitle = right.type == Type.SERIES ? seriesTitle(right.name) : right.name;
                int byName = normalized(leftTitle).compareTo(normalized(rightTitle));
                if (byName != 0) return byName;
                int bySeason = Integer.compare(left.season, right.season);
                if (bySeason != 0) return bySeason;
                int byEpisode = Integer.compare(left.episode, right.episode);
                return byEpisode != 0 ? byEpisode : normalized(left.name).compareTo(normalized(right.name));
            }
        });
        return entries;
    }

    private static Entry createEntry(String name, String url, String group, String logo, String tvgName) {
        String searchable = (group + " " + tvgName + " " + name).toLowerCase(Locale.ROOT);
        String decodedUrl = decode(url).toLowerCase(Locale.ROOT);
        String lowerGroup = group.toLowerCase(Locale.ROOT);
        String[] seasonEpisode = seasonEpisode(name + " " + group + " " + url);
        Type type;

        if (hasPath(decodedUrl, "/live/")) {
            type = Type.LIVE;
        } else if (hasPath(decodedUrl, "/movie/")) {
            type = Type.MOVIE;
        } else if (hasPath(decodedUrl, "/series/")) {
            type = Type.SERIES;
        } else if (seasonEpisode[0] != null || isSeriesLabel(searchable)) {
            type = Type.SERIES;
        } else if (isMovieLabel(searchable)) {
            type = Type.MOVIE;
        } else if (isLiveLabel(searchable)) {
            type = Type.LIVE;
        } else if (hasKnownGenre(group)) {
            type = Type.MOVIE;
        } else {
            type = Type.OTHER;
        }

        String genre = extractGenre(group, type);
        boolean twentyFourHours = searchable.matches("(?s).*\\b(24\\s*h|24h|24/7|24\\s*horas)\\b.*")
                || lowerGroup.contains("24/7") || lowerGroup.contains("24h");
        int season = seasonEpisode[0] == null ? 0 : Integer.parseInt(seasonEpisode[0]);
        int episode = seasonEpisode[1] == null ? 0 : Integer.parseInt(seasonEpisode[1]);
        return new Entry(name, url, group, logo, tvgName, genre, type, season, episode, twentyFourHours);
    }

    private static String[] seasonEpisode(String text) {
        Matcher matcher = SEASON_EPISODE.matcher(text);
        if (!matcher.find()) return new String[] { null, null };
        if (matcher.group(1) != null) return new String[] { matcher.group(1), matcher.group(2) };
        if (matcher.group(3) != null) return new String[] { matcher.group(3), matcher.group(4) };
        if (matcher.group(5) != null) return new String[] { matcher.group(5), matcher.group(6) };
        if (matcher.group(7) != null) return new String[] { matcher.group(7), matcher.group(8) };
        return new String[] { null, matcher.group(9) };
    }

    private static boolean isLiveLabel(String text) {
        return text.matches("(?s).*(\\b(tv|iptv|ao vivo|live|canais|canal|channels?|televis[aã]o|television|24\\s*h|24h|24/7)\\b).*");
    }

    private static boolean isMovieLabel(String text) {
        return text.matches("(?s).*(\\b(filme|filmes|movie|movies|cinema|vod)\\b).*");
    }

    private static boolean isSeriesLabel(String text) {
        return text.matches("(?s).*(\\b(s[eé]rie|series|seriado|seriados|dorama|temporada|season|epis[oó]dio|episode)\\b).*");
    }

    private static boolean hasPath(String url, String path) {
        return url.contains(path);
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value.replace("+", "%2B"), "UTF-8");
        } catch (java.io.UnsupportedEncodingException ignored) {
            return value;
        }
    }

    private static String normalized(String value) {
        return value.toLowerCase(Locale.ROOT);
    }

    private static String seriesTitle(String name) {
        return EPISODE_SUFFIX.matcher(name).replaceFirst("").trim();
    }

    private static String extractGenre(String group, Type type) {
        if (type != Type.MOVIE && type != Type.SERIES) return "";
        if (group == null || group.trim().isEmpty()) return "";
        Matcher matcher = GENRE.matcher(group);
        if (matcher.find()) return matcher.group(1);
        return "";
    }

    private static boolean hasKnownGenre(String group) {
        return group != null && GENRE.matcher(group).find();
    }

    private static MapAttributes attributes(String line) {
        MapAttributes result = new MapAttributes();
        Matcher matcher = ATTRIBUTE.matcher(line);
        while (matcher.find()) {
            String value = matcher.group(2) != null ? matcher.group(2) : matcher.group(3);
            result.put(matcher.group(1).toLowerCase(Locale.ROOT), value == null ? "" : value);
        }
        return result;
    }

    private static final class MapAttributes {
        private final java.util.HashMap<String, String> values = new java.util.HashMap<>();
        void put(String key, String value) { values.put(key, value); }
        String get(String key) { return values.containsKey(key) ? values.get(key) : ""; }
    }
}
