package cz.jbenak.zapperdbmanager.service;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Looks names up in Wikipedia: the Czech one first, the English one when the Czech one knows nothing.
 * The first sentences of the best matching article are returned. No account or key is needed.
 * <p>
 * Names in the frequency files are written without diacritics and sometimes carry a number or a note; the
 * search of Wikipedia copes with missing diacritics, numbers and notes are removed for a second attempt.
 * Abbreviations and device codes ("Strept. Haemolyt.", "0HC044") cannot be found this way.
 */
public final class WikipediaInfoProvider implements InfoProvider {

    /** One search result. */
    record Article(String title, String url, String extract, boolean disambiguation, int index) {
    }

    private static final String USER_AGENT = "ZapperDbManager/1.0 (https://github.com/jbenak8/zapper-manager)";
    private static final List<String> LANGUAGES = List.of("cs", "en");
    private static final int MIN_WORD_LENGTH = 4;
    /** Separates the words of a text normalised to lower case without diacritics. */
    private static final String NOT_LETTERS = "[^a-z]+";
    private static final int DISTINCTIVE_WORD_LENGTH = 7;
    private static final int MAX_SENTENCES = 2;
    private static final int MAX_SUMMARY_LENGTH = 700;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    @Override
    public Optional<InfoResult> lookup(String term, List<String> categories)
            throws IOException, InterruptedException {
        List<String> queries = queries(term);
        for (String language : LANGUAGES) {
            for (String query : queries) {
                Optional<Article> article = best(query, parse(fetch(language, query)));
                if (article.isPresent()) {
                    String label = "cs".equals(language) ? "Wikipedie" : "Wikipedia (" + language + ")";
                    return Optional.of(new InfoResult(summary(article.get().extract()),
                            label + ": " + article.get().title(), article.get().url(), null, null));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public String describe() {
        return "Hledá se ve Wikipedii, výraz se odesílá na wikipedia.org. Zkratky a kódy je vhodné rozepsat.";
    }

    /**
     * @return search phrases to try: the name as it is and the name without numbers, codes and notes in
     * brackets; empty when the name has no real word to search for (e.g. "B6" or "QM2")
     */
    static List<String> queries(String term) {
        Set<String> queries = new LinkedHashSet<>();
        String plain = term == null ? "" : term.strip().replaceAll("\\s+", " ");
        String simplified = simplify(plain);
        if (hasSearchableWord(plain)) {
            queries.add(plain);
        }
        if (hasSearchableWord(simplified)) {
            queries.add(simplified);
        }
        String abbreviated = abbreviationsAsPrefixes(plain);
        if (abbreviated != null) {
            queries.add(abbreviated);
        }
        String longest = longestWord(simplified);
        if (longest != null) {
            queries.add(longest);
        }
        return new ArrayList<>(queries);
    }

    /**
     * @return the phrase with abbreviated words ("aerugin.") turned to prefix searches ("aerugin*"),
     * {@code null} when there is no usable abbreviation
     */
    private static String abbreviationsAsPrefixes(String term) {
        StringBuilder result = new StringBuilder();
        boolean found = false;
        for (String word : term.split(" ")) {
            String letters = word.replaceAll("[^\\p{L}]", "");
            if (letters.isEmpty()) {
                continue;
            }
            boolean abbreviation = word.endsWith(".") && letters.length() >= MIN_WORD_LENGTH;
            found |= abbreviation;
            result.append(result.isEmpty() ? "" : " ").append(letters).append(abbreviation ? "*" : "");
        }
        return found ? result.toString() : null;
    }

    /**
     * @return the longest word of a phrase of several words when it is distinctive enough to be searched
     * alone ("OCISTA OD AFLATOXINU" → "AFLATOXINU"), otherwise {@code null}
     */
    private static String longestWord(String phrase) {
        String[] words = phrase.split(" ");
        String longest = "";
        for (String word : words) {
            if (word.length() > longest.length()) {
                longest = word;
            }
        }
        return words.length > 1 && longest.length() >= DISTINCTIVE_WORD_LENGTH ? longest : null;
    }

    private static String simplify(String term) {
        StringBuilder result = new StringBuilder();
        for (String word : term.replaceAll("\\([^)]*\\)", " ").split("[^\\p{L}\\p{N}]+")) {
            boolean hasDigit = word.chars().anyMatch(Character::isDigit);
            if (word.length() >= 2 && !hasDigit) {
                result.append(result.isEmpty() ? "" : " ").append(word);
            }
        }
        return result.toString();
    }

    private static boolean hasSearchableWord(String text) {
        for (String word : Formats.normalize(text).split(NOT_LETTERS)) {
            if (word.length() >= MIN_WORD_LENGTH) {
                return true;
            }
        }
        return false;
    }

    private String fetch(String language, String query) throws IOException, InterruptedException {
        String url = "https://" + language + ".wikipedia.org/w/api.php?action=query&format=xml&redirects=1"
                + "&generator=search&gsrnamespace=0&gsrlimit=3&gsrsearch=" + URLEncoder.encode(query, StandardCharsets.UTF_8)
                + "&prop=extracts%7Cinfo%7Cpageprops&inprop=url&ppprop=disambiguation"
                + "&exintro=1&explaintext=1&exchars=900&exlimit=3";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/xml")
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            throw new IOException("Wikipedie odpověděla chybou " + response.statusCode() + ".");
        }
        return response.body();
    }

    /**
     * Reads the answer of the MediaWiki API (XML format).
     *
     * @return found articles in the order of relevance
     */
    static List<Article> parse(String xml) throws IOException {
        Document document;
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setExpandEntityReferences(false);
            document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("Odpovědi Wikipedie nelze porozumět.", e);
        }
        List<Article> articles = new ArrayList<>();
        NodeList pages = document.getElementsByTagName("page");
        for (int i = 0; i < pages.getLength(); i++) {
            Element page = (Element) pages.item(i);
            NodeList extracts = page.getElementsByTagName("extract");
            String extract = extracts.getLength() > 0 ? extracts.item(0).getTextContent() : "";
            NodeList properties = page.getElementsByTagName("pageprops");
            boolean disambiguation = properties.getLength() > 0
                    && ((Element) properties.item(0)).hasAttribute("disambiguation");
            int index = Integer.MAX_VALUE;
            try {
                index = Integer.parseInt(page.getAttribute("index"));
            } catch (NumberFormatException e) {
                // keep the article at the end
            }
            articles.add(new Article(page.getAttribute("title"), page.getAttribute("fullurl"), extract,
                    disambiguation, index));
        }
        articles.sort(Comparator.comparingInt(Article::index));
        return articles;
    }

    /**
     * @return the first article which has a text, is not a disambiguation page and whose title or text
     * shares a word with the query (the search of Wikipedia otherwise happily returns anything)
     */
    static Optional<Article> best(String query, List<Article> articles) {
        for (Article article : articles) {
            // the title shares a word with the query, or (articles under a Czech name, e.g. "Bičenka poševní"
            // for Trichomonas vaginalis) the text mentions all words of the query
            if (!article.disambiguation() && !article.extract().isBlank()
                    && (related(query, article.title(), false) || related(query, article.extract(), true))) {
                return Optional.of(article);
            }
        }
        return Optional.empty();
    }

    /**
     * Compares the words of the query (of four and more letters) with the words of the text; two words match
     * when they start with the same four letters, ignoring case and diacritics.
     *
     * @param all true when every word of the query has to match, false when one is enough
     */
    static boolean related(String query, String text, boolean all) {
        String[] textWords = Formats.normalize(text).split(NOT_LETTERS);
        int compared = 0;
        int matched = 0;
        for (String queryWord : Formats.normalize(query).split(NOT_LETTERS)) {
            if (queryWord.length() < MIN_WORD_LENGTH) {
                continue;
            }
            compared++;
            String start = queryWord.substring(0, MIN_WORD_LENGTH);
            for (String textWord : textWords) {
                if (textWord.startsWith(start)) {
                    matched++;
                    break;
                }
            }
        }
        return compared > 0 && (all ? matched == compared : matched > 0);
    }

    /**
     * Keeps the first two sentences of the text. A period ends a sentence only outside of brackets, after
     * a word of four and more letters (not after "lat.", "syn." or "tzv.") and before a capital letter.
     */
    static String summary(String extract) {
        String text = extract.replaceAll("\\s+", " ").strip();
        int sentences = 0;
        int depth = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '(' || c == '[') {
                depth++;
            } else if ((c == ')' || c == ']') && depth > 0) {
                depth--;
            } else if (c == '.' && depth == 0 && endsSentence(text, i)) {
                sentences++;
                if (sentences == MAX_SENTENCES || i >= MAX_SUMMARY_LENGTH) {
                    return text.substring(0, i + 1);
                }
            }
        }
        return text.length() > MAX_SUMMARY_LENGTH ? text.substring(0, MAX_SUMMARY_LENGTH).strip() + "…" : text;
    }

    private static boolean endsSentence(String text, int period) {
        if (period + 1 >= text.length()) {
            return true;
        }
        if (text.charAt(period + 1) != ' ' || period + 2 >= text.length()
                || !Character.isUpperCase(text.charAt(period + 2))) {
            return false;
        }
        int wordStart = period;
        while (wordStart > 0 && Character.isLetterOrDigit(text.charAt(wordStart - 1))) {
            wordStart--;
        }
        return period - wordStart >= MIN_WORD_LENGTH || (period > 0 && text.charAt(period - 1) == ')');
    }
}
